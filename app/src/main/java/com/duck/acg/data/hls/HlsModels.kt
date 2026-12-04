package com.duck.acg.data.hls

import kotlinx.serialization.Serializable
import java.io.File

// HLS（m3u8）下载相关数据模型。
//
// 说明：这些模型只在 HLS 下载链路内部流转，不直接持久化到 DataStore，
// 标 [Serializable] 是为了将来做更精细的断点元数据时可直接复用。

// 一个媒体分片。
@Serializable
data class HlsSegment(
    // 在 playlist 中的序号（从 0 开始，用于临时文件名与排序）。
    val index: Int,
    // 分片的绝对地址。
    val uri: String,
    // 该分片生效的加密信息（为 null 表示明文）。
    val key: HlsKey? = null,
    // playlist 声明的媒体起始序号，用于推导默认 IV。
    val mediaSequence: Long = 0L
)

// `#EXT-X-KEY` 描述。
//
// @param method 加密方法，常见 `NONE` / `AES-128`；`SAMPLE-AES` 等高级加密不支持。
// @param uri    密钥地址（已解析为绝对路径）。
// @param ivHex  显式 IV 的十六进制串（可能为 null，此时按 media sequence 推导）。
@Serializable
data class HlsKey(
    val method: String,
    val uri: String? = null,
    val ivHex: String? = null
) {
    // 是否为不支持的加密方式（DRM / SAMPLE-AES 等）。
    val isUnsupported: Boolean
        get() = !method.equals("NONE", true) && !method.equals("AES-128", true)

    val isEncrypted: Boolean
        get() = method.equals("AES-128", true)
}

// master playlist 里的一个码率变体。
@Serializable
data class HlsVariant(
    val bandwidth: Long,
    val uri: String,
    val resolution: String? = null
)

// 下载结果。
data class HlsDownloadResult(
    val file: File,
    // 最终文件字节数。
    val total: Long,
    // 实际使用的 media playlist 地址（master 会下钻一层）。
    val mediaUrl: String,
    // 分片总数。
    val segmentCount: Int
)

// HLS 解析/下载过程中的可读错误。
class HlsException(message: String) : Exception(message)
