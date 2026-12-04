package com.duck.acg.data

/**
 * 下载源的种类。
 *
 * 在入队时（`enqueueUrl`）就判定好并写进 [DownloadItem.kind]，
 * 这样真正开始下载时无需再做网络探测，直接按类型分流。
 */
enum class MediaKind {
    /** 普通 http(s) 直链，交给 FastDownloader 走 Range 多线程。 */
    DIRECT,

    /** HLS 流（m3u8），交给 HlsDownloader 解析分片再拼接。 */
    HLS,

    /** 本地 content:// 或 file:// 资源，直接拷贝。 */
    LOCAL,

    /** BT / 磁力链接（magnet:?xt=...），交给 BtEngine（libtorrent4j）。 */
    BT,
    ;

    val hasM3u8Extension: Boolean get() = this == HLS
}

object MediaSourceKind {

    /** 根据 URL 判定下载源类型。 */
    fun of(url: String): MediaKind {
        val raw = url.trim()
        if (raw.startsWith("magnet:", true)) {
            return MediaKind.BT
        }
        if (raw.startsWith("content:", true) || raw.startsWith("file:", true)) {
            return MediaKind.LOCAL
        }
        val path = raw.substringBefore('#').substringBefore('?').lowercase()
        return when {
            path.endsWith(".m3u8") || path.endsWith(".m3u") -> MediaKind.HLS
            raw.startsWith("http://", true) || raw.startsWith("https://", true) -> MediaKind.DIRECT
            else -> MediaKind.LOCAL
        }
    }

    /** DownloadItem.kind 字符串 → 枚举（容错，未知按 DIRECT 处理）。 */
    fun parse(kind: String?): MediaKind = when (kind) {
        MediaKind.HLS.name -> MediaKind.HLS
        MediaKind.LOCAL.name -> MediaKind.LOCAL
        MediaKind.BT.name -> MediaKind.BT
        else -> MediaKind.DIRECT
    }

    /** 是否为合法磁力链接。 */
    fun isMagnet(url: String): Boolean = url.trim().startsWith("magnet:?", true)
}
