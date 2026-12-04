package com.duck.acg.data.hls

import java.net.URI

// m3u8（HLS playlist）纯文本解析器。
//
// 全部为纯函数、无 Android 依赖，便于单独验证解析逻辑。
// 只实现下载所必需的子集：master 选流 + media 分片列表 + `#EXT-X-KEY` 加密信息。
// 不处理 `#EXT-X-BYTERANGE`（分片内再切片）与 `#EXT-X-MAP`（fMP4 初始化段）——
// 前者极少见，后者属于后续阶段。
object HlsParser {

    // master playlist：含 `#EXT-X-STREAM-INF`，描述多个码率变体。
    fun isMaster(text: String): Boolean = text.contains("#EXT-X-STREAM-INF")

    // media playlist：含分片时长或目标时长。
    fun isMedia(text: String): Boolean =
        text.contains("#EXTINF") || text.contains("#EXT-X-TARGETDURATION")

    // 解析 master playlist，返回按 BANDWIDTH 降序（最高码率在前）的变体列表。
    // `#EXT-X-STREAM-INF` 的下一行非 `#` 行即为该变体的 URI。
    fun parseMaster(text: String, baseUrl: String): List<HlsVariant> {
        val lines = text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        val out = mutableListOf<HlsVariant>()
        var pendingBandwidth = -1L
        var pendingResolution: String? = null

        for (line in lines) {
            when {
                line.startsWith("#EXT-X-STREAM-INF:") -> {
                    val attrs = parseAttrs(line.substringAfter(':'))
                    pendingBandwidth = attrs["BANDWIDTH"]?.toLongOrNull()
                        ?: attrs["AVERAGE-BANDWIDTH"]?.toLongOrNull()
                        ?: 0L
                    pendingResolution = attrs["RESOLUTION"]
                }
                line.startsWith("#") -> Unit // 其他标签忽略
                pendingBandwidth >= 0 -> {
                    // 这是某个 STREAM-INF 对应的实际地址
                    out += HlsVariant(
                        bandwidth = pendingBandwidth,
                        uri = resolveUri(baseUrl, line),
                        resolution = pendingResolution
                    )
                    pendingBandwidth = -1L
                    pendingResolution = null
                }
            }
        }
        return out.sortedByDescending { it.bandwidth }
    }

    // 解析 media playlist，返回按出现顺序排列的分片列表。
    //
    // `#EXT-X-KEY` 作用域为「其后出现的所有分片」，直到下一个 `#EXT-X-KEY` 覆盖。
    // `#EXTINF` 的下一行非 `#` 行即为该分片的 URI。
    fun parseMedia(text: String, baseUrl: String): List<HlsSegment> {
        val lines = text.lineSequence().map { it.trim() }.toList()
        val segments = mutableListOf<HlsSegment>()
        var currentKey: HlsKey? = null
        var mediaSequence = 0L
        var index = 0

        for (i in lines.indices) {
            val line = lines[i]
            if (line.isEmpty()) continue
            when {
                line.startsWith("#EXT-X-MEDIA-SEQUENCE:") -> {
                    mediaSequence = line.substringAfter(':').trim().toLongOrNull() ?: 0L
                }

                line.startsWith("#EXT-X-KEY:") -> {
                    val attrs = parseAttrs(line.substringAfter(':'))
                    val method = attrs["METHOD"]?.trim('"').orEmpty()
                    currentKey = when {
                        method.isBlank() || method.equals("NONE", true) -> null
                        else -> HlsKey(
                            method = method,
                            uri = attrs["URI"]?.trim('"')?.let { resolveUri(baseUrl, it) },
                            ivHex = attrs["IV"]?.trim('"')?.removePrefix("0x")?.removePrefix("0X")
                        )
                    }
                }

                line.startsWith("#EXTINF:") -> {
                    val next = lines.getOrNull(i + 1)?.trim().orEmpty()
                    if (next.isNotEmpty() && !next.startsWith("#")) {
                        segments += HlsSegment(
                            index = index,
                            uri = resolveUri(baseUrl, next),
                            key = currentKey,
                            mediaSequence = mediaSequence
                        )
                        index++
                    }
                }
            }
        }
        return segments
    }

    // 解析 `KEY=VALUE,KEY="VALUE"` 形式的属性列表。
    // 值可能带引号，也可能不带；引号内的逗号属于值本身。
    fun parseAttrs(raw: String): Map<String, String> {
        val map = linkedMapOf<String, String>()
        var i = 0
        while (i < raw.length) {
            // 跳过前导逗号与空白
            while (i < raw.length && (raw[i] == ',' || raw[i].isWhitespace())) i++
            if (i >= raw.length) break

            val eq = raw.indexOf('=', i)
            if (eq < 0) break
            val key = raw.substring(i, eq).trim()
            if (key.isEmpty()) { i = eq + 1; continue }

            var j = eq + 1
            while (j < raw.length && raw[j] == ' ') j++

            val value: String
            if (j < raw.length && raw[j] == '"') {
                val end = raw.indexOf('"', j + 1)
                if (end < 0) {
                    value = raw.substring(j + 1)
                    i = raw.length
                } else {
                    value = raw.substring(j + 1, end)
                    i = end + 1
                }
            } else {
                var end = raw.indexOf(',', j)
                if (end < 0) end = raw.length
                value = raw.substring(j, end).trim()
                i = end
            }
            if (key.isNotEmpty()) map[key] = value
        }
        return map
    }

    // 把 playlist 里的相对地址解析为绝对地址。
    // 已经是 http/https 的原样返回；解析失败时退回原串。
    fun resolveUri(baseUrl: String, ref: String): String {
        val r = ref.trim()
        if (r.isEmpty()) return r
        if (r.startsWith("http://", true) ||
            r.startsWith("https://", true) ||
            r.startsWith("data:", true)
        ) return r
        return runCatching { URI(baseUrl).resolve(r).toString() }.getOrDefault(r)
    }

    // 推导某个分片的 AES-128 IV。
    //
    // 规则优先级：
    // 1. `#EXT-X-KEY` 里显式给出的 `IV=0x...`（取低 16 字节）
    // 2. 无显式 IV 时，按 HLS 规范用 `媒体序号`（media sequence + 分片下标）的
    // 16 字节大端表示 —— 高 8 字节为 0，低 8 字节为大端整数。
    fun deriveIv(key: HlsKey, mediaSequence: Long, segmentIndex: Int): ByteArray {
        parseIvHex(key.ivHex)?.let { return it }

        val seq = mediaSequence + segmentIndex
        val iv = ByteArray(16)
        for (i in 0 until 8) {
            iv[15 - i] = ((seq ushr (8 * i)) and 0xFF).toByte()
        }
        return iv
    }

    // 十六进制串 → 16 字节 IV。长度不足 32 个 hex 字符（16 字节）时返回 null。
    fun parseIvHex(hex: String?): ByteArray? {
        val cleaned = hex?.removePrefix("0x")?.removePrefix("0X")?.trim().orEmpty()
        if (cleaned.length < 32) return null
        // 取低 16 字节（末尾 32 个字符）
        val tail = cleaned.takeLast(32)
        return runCatching {
            ByteArray(16) { idx -> tail.substring(idx * 2, idx * 2 + 2).toInt(16).toByte() }
        }.getOrNull()
    }
}
