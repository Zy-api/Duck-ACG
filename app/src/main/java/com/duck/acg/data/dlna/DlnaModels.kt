package com.duck.acg.data.dlna

// DLNA 投屏的数据模型。
//
// 新增。整个 DLNA 数据层分四块：
// - [DlnaModels]        —— 本文件，纯数据类
// - [SsdpDiscovery]     —— SSDP 多播发现设备
// - [DlnaController]    —— SOAP AVTransport 控制电视播放
// - [LocalMediaServer]  —— 手机端 HTTP 服务器，把视频暴露给电视
// 由 [CastManager] 统一编排。

// 一台可投屏的 DLNA 渲染设备（电视 / 盒子 / 投屏接收端）。
//
// @param id          设备唯一标识（取自 UPnP 的 UDN，去 `uuid:` 前缀）
// @param friendlyName 设备显示名，如「客厅的小米电视」
// @param controlUrl  AVTransport 服务的 SOAP 控制地址（已解析为绝对地址）
// @param locationUrl 设备描述 XML 的地址
// @param manufacturer 厂商（可能为空）
// @param modelName    型号（可能为空）
data class DlnaDevice(
    val id: String,
    val friendlyName: String,
    val controlUrl: String,
    val locationUrl: String,
    val manufacturer: String = "",
    val modelName: String = ""
) {
    // 副标题：厂商 + 型号，都没有时用 LOCATION 的 host 兜底。
    val subtitle: String
        get() {
            val parts = listOf(manufacturer, modelName).filter { it.isNotBlank() }
            if (parts.isNotEmpty()) return parts.joinToString(" · ")
            return runCatching { java.net.URI(locationUrl).host ?: "" }.getOrDefault("")
        }
}

// 电视端 AVTransport 的即时状态。
//
// @param transportState UPnP 规范值：STOPPED / PLAYING / PAUSED_PLAYBACK /
// TRANSITIONING / NO_MEDIA_PRESENT
// @param positionMs     当前播放位置（毫秒），未知为 0
// @param durationMs     总时长（毫秒），未知为 0
data class AvTransportState(
    val transportState: String,
    val positionMs: Long,
    val durationMs: Long
) {
    val isPlaying: Boolean get() = transportState == "PLAYING"
    val isPaused: Boolean get() = transportState == "PAUSED_PLAYBACK"
    val hasMedia: Boolean get() = transportState != "NO_MEDIA_PRESENT" && transportState != "STOPPED"
}

// 对外暴露的投屏状态。
sealed interface CastState {
    // 未投屏。
    data object Idle : CastState

    // 正在连接 / 推送中。
    data class Connecting(val deviceName: String) : CastState

    // 投屏中。
    data class Casting(
        val device: DlnaDevice,
        val title: String,
        // 电视端返回的实时状态，用于「暂停/播放」按钮显隐。
        val transport: AvTransportState?
    ) : CastState

    // 投屏失败（已回退到 Idle，仅用于提示）。
    data class Failed(val message: String) : CastState
}

// 当前是否处于投屏中（供顶栏按钮变色判断）。
val CastState.isCasting: Boolean get() = this is CastState.Casting
