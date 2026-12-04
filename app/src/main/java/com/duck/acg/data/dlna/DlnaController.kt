package com.duck.acg.data.dlna

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

// DLNA 播放控制：通过 UPnP AVTransport 服务的 SOAP 接口指挥电视播放。
//
// 新增。
//
// UPnP 的控制协议是 SOAP-over-HTTP：往设备的 controlURL POST 一段 XML，
// 动作名同时出现在 SOAPAction 头和 body 里。这里封装了投屏真正用得到的动作。
//
// 坑位备忘
// 1. SOAPAction 头的值必须带双引号，少了引号不少电视直接 500。
// 2. SOAP 1.1 要求用 SOAPAction 头；个别设备只认 SOAP 1.2 的
// Content-Type action 参数 —— 这里只做 1.1，主流设备都支持。
// 3. CurrentURIMetaData 是一段转义过的 XML，作为文本塞进 SOAP body 里，
// 所以里面的 `<` `>` `&` `"` 必须转义，否则 body 本身就不是合法 XML 了。
class DlnaController(private val device: DlnaDevice) {

    companion object {
        private const val AVT = "urn:schemas-upnp-org:service:AVTransport:1"
        private val XML_TYPE = "text/xml; charset=\"utf-8\"".toMediaType()
    }

    // 让电视开始播放指定地址（并自动起播）。
    //
    // @param url       电视能访问到的地址（一般是本地 HTTP 服务器的局域网地址）
    // @param title     显示在电视上的标题
    // @param mimeType  资源类型，影响 protocolInfo；HLS 用 application/vnd.apple.mpegurl，
    // mp4 用 video/mp4
    suspend fun playUrl(url: String, title: String, mimeType: String = "video/mp4"): Boolean {
        val metadata = didlLite(url, title, mimeType)
        val ok = soap(
            "SetAVTransportURI",
            """
            <InstanceID>0</InstanceID>
            <CurrentURI>${escape(url)}</CurrentURI>
            <CurrentURIMetaData>${escape(metadata)}</CurrentURIMetaData>
            """.trimIndent()
        )
        if (!ok) return false
        return play()
    }

    suspend fun play(): Boolean = soap("Play", "<InstanceID>0</InstanceID><Speed>1</Speed>")

    suspend fun pause(): Boolean = soap("Pause", "<InstanceID>0</InstanceID>")

    suspend fun stop(): Boolean = soap("Stop", "<InstanceID>0</InstanceID>")

    // 跳转到指定位置（电视端拖动进度条）。
    //
    // @param positionMs 目标位置（毫秒），内部转成 UPnP 要求的 HH:MM:SS
    suspend fun seek(positionMs: Long): Boolean = soap(
        "Seek",
        """
        <InstanceID>0</InstanceID>
        <Unit>REL_TIME</Unit>
        <Target>${fmtTime(positionMs)}</Target>
        """.trimIndent()
    )

    // 查询电视当前的播放状态（播放中/暂停/停止）。
    suspend fun getTransportInfo(): String {
        val body = soapRaw("GetTransportInfo", "<InstanceID>0</InstanceID>") ?: return ""
        return tagOf(body, "CurrentTransportState")
    }

    // 查询电视端的播放进度与总时长。
    suspend fun getPositionInfo(): AvTransportState {
        val body = soapRaw("GetPositionInfo", "<InstanceID>0</InstanceID>") ?: return AvTransportState("", 0, 0)
        return AvTransportState(
            transportState = tagOf(body, "CurrentTransportState"),
            positionMs = parseTime(tagOf(body, "RelTime")),
            durationMs = parseTime(tagOf(body, "TrackDuration"))
        )
    }

    // SOAP 底层

    private suspend fun soap(action: String, inner: String): Boolean =
        soapRaw(action, inner) != null

    private suspend fun soapRaw(action: String, inner: String): String? = withContext(Dispatchers.IO) {
        val envelope = """
            <?xml version="1.0" encoding="utf-8"?>
            <s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" s:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/">
            <s:Body>
            <u:$action xmlns:u="$AVT">$inner</u:$action>
            </s:Body>
            </s:Envelope>
        """.trimIndent()

        val req = Request.Builder()
            .url(device.controlUrl)
            .post(envelope.toRequestBody(XML_TYPE))
            // 值必须带双引号，否则很多电视返回 500
            .header("SOAPAction", "\"$AVT#$action\"")
            .header("User-Agent", "ResourceHub/1.0 UPnP/1.0 DLNADOC/1.50")
            .build()

        runCatching {
            com.duck.acg.data.kazumi.KazumiEngine.http.newCall(req).execute().use { resp ->
                // UPnP 出错时也返回 500 + 带 UPnPError 的 body，对调用方一律视作失败
                if (!resp.isSuccessful) return@use null
                resp.body?.string()
            }
        }.getOrNull()
    }

    // 构造 DIDL-Lite 元数据（描述「我要播的是个什么视频」）。
    private fun didlLite(url: String, title: String, mimeType: String): String = """
        <DIDL-Lite xmlns="urn:schemas-upnp-org:metadata-1-0/DIDL-Lite/" xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:upnp="urn:schemas-upnp-org:metadata-1-0/upnp/">
        <item id="0" parentID="-1" restricted="1">
        <dc:title>${escape(title)}</dc:title>
        <upnp:class>object.item.videoItem</upnp:class>
        <res protocolInfo="http-get:*:$mimeType:*">${escape(url)}</res>
        </item>
        </DIDL-Lite>
    """.trimIndent()

    // XML 文本转义：body 里嵌 XML 字符串时必需。
    private fun escape(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")

    // 从 SOAP 响应里抠出某个标签的文本（不去命名空间，够用且不依赖 XML 解析器）。
    private fun tagOf(xml: String, tag: String): String {
        val open = xml.indexOf(":$tag>").takeIf { it >= 0 }?.let { it + tag.length + 2 }
            ?: xml.indexOf("<$tag>").takeIf { it >= 0 }?.let { it + tag.length + 2 }
            ?: return ""
        val close = xml.indexOf('<', open).takeIf { it > open } ?: return ""
        return xml.substring(open, close).trim()
    }

    // 毫秒 → UPnP 的 HH:MM:SS。
    private fun fmtTime(ms: Long): String {
        val total = (ms / 1000).coerceAtLeast(0)
        return "%02d:%02d:%02d".format(total / 3600, (total % 3600) / 60, total % 60)
    }

    // UPnP 的 H:MM:SS / HH:MM:SS → 毫秒。
    private fun parseTime(s: String): Long {
        if (s.isBlank()) return 0
        val parts = s.split(":").mapNotNull { it.trim().toLongOrNull() }
        return when (parts.size) {
            3 -> (parts[0] * 3600 + parts[1] * 60 + parts[2]) * 1000
            2 -> (parts[0] * 60 + parts[1]) * 1000
            1 -> parts[0] * 1000
            else -> 0
        }
    }
}
