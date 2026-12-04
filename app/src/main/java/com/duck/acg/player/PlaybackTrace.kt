package com.duck.acg.player

import com.duck.acg.data.AppLog
import java.util.concurrent.atomic.AtomicLong

// 起播耗时埋点（3.5.41 测量用，不改任何播放逻辑）。
//
// 把「从点某一集到第一帧出来」拆成阶段耗时，写进运行日志
// （关于我们 → 运行日志），用来确认瓶颈在
// 1.  解析直链（拉线路表 resolve / 逐条换直链 resolve-line）
// 2.  播放器装载缓冲（prepare → READY）
// 3.  源站 CDN 首包（READY → 首帧）
object PlaybackTrace {

    private val startNs = AtomicLong(0L)
    private val lastNs = AtomicLong(0L)

    @Volatile private var label: String = ""

    // 开始一轮计时（点击某一集的瞬间）。
    fun start(reason: String) {
        val now = System.nanoTime()
        startNs.set(now)
        lastNs.set(now)
        label = reason
        AppLog.i("耗时", "▶ 起播开始（$reason）")
    }

    // 打一个阶段点：输出距上一阶段、以及距起点的毫秒数。
    fun mark(stage: String) {
        val start = startNs.get()
        // 没开始计时（如续播直链秒播）就不写日志，避免「（未计时）」噪音
        if (start == 0L) return
        val now = System.nanoTime()
        val total = (now - start) / 1_000_000
        val delta = (now - lastNs.getAndSet(now)) / 1_000_000
        AppLog.i("耗时", "$stage：+${delta}ms ／ 累计 ${total}ms（$label）")
    }

    // 结束一轮（首帧输出 / 解析失败时）。
    fun end(stage: String = "首帧已出") {
        mark(stage)
        startNs.set(0L)
    }

    // 是否正在计时（避免自愈重连覆盖用户点击的起点）。
    fun running(): Boolean = startNs.get() != 0L
}
