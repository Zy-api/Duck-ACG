package com.duck.acg.player

import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl

// 播放器的统一性能参数。
//
// 两个播放入口（[PlayerActivity] 的内置播放器、动漫播放页的内嵌播放器）
// 必须用同一套缓冲与网络参数，否则同一个片源在「嗅探面板播」和「番剧页播」
// 会出现明显不同的起播速度。
//
// ## 为什么单独抽出来
// 之前只有动漫播放页做了起播调优，嗅探面板进入的 [PlayerScreen] 仍然是
// Media3 默认值：起播要等 2.5s、卡顿后要重新等 5s。用户从浏览器/嗅探结果
// 点「在线观看」时感知到的「播放慢」就来自这里。
//
// ## 参数取舍
// - 起播门槛 1s：直链与 HLS 分片只要够 1 秒数据就出画面，首帧明显更快；
// - 卡顿恢复 2s：弱网抖动后不必再干等 5 秒；
// - 过程缓冲仍保持 50s：抗弱网、抗 CDN 抖动的能力不受影响；
// - 连接/读取超时收紧：遇到 CDN 的坏 IP 时尽快失败重连，而不是死等 15 秒。
internal object PlaybackTuning {

    // 过程缓冲目标：与 Media3 默认一致，保证长距离拖动与弱网下的余量。
    private const val MIN_BUFFER_MS = 50_000
    private const val MAX_BUFFER_MS = 50_000

    // 起播与卡顿恢复门槛。
    private const val BUFFER_FOR_PLAYBACK_MS = 1_000
    private const val BUFFER_FOR_REBUFFER_MS = 2_000

    private const val CONNECT_TIMEOUT_MS = 8_000
    private const val READ_TIMEOUT_MS = 12_000

    fun loadControl(): DefaultLoadControl =
        DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                MIN_BUFFER_MS,
                MAX_BUFFER_MS,
                BUFFER_FOR_PLAYBACK_MS,
                BUFFER_FOR_REBUFFER_MS
            )
            // 缓冲目标按时间而不是字节数截断：高码率片源不会因为
            // targetBufferBytes 被提前截断而减少可用缓冲。
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

    fun httpDataSourceFactory(
        connectTimeoutMs: Int = CONNECT_TIMEOUT_MS,
        readTimeoutMs: Int = READ_TIMEOUT_MS
    ): DefaultHttpDataSource.Factory =
        DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(connectTimeoutMs)
            .setReadTimeoutMs(readTimeoutMs)
}
