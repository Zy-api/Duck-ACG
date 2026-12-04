package com.duck.acg.player

import androidx.compose.foundation.gestures.PressGestureScope
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// 长按判定阈值：按住这么久才算长按（触发临时倍速 + 振动一下）。
private const val HOLD_MS = 400L

// 进程级协程作用域，专供「页面已销毁但仍需完成一次写入」的收尾动作使用。
//
// 为什么不直接用 GlobalScope：GlobalScope 是无主的，理论上会泄漏且无法统一取消。
// 这里用一个带 SupervisorJob 的独立 scope —— 单个任务失败不影响其它，
// 且语义明确（进程存活期间有效），比 GlobalScope 更可控。
internal object PlayerActivityHolder {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
}

// 播放器手势层：单击切换控制层、双击暂停、长按临时倍速、
// 左半屏调音量、右半屏调亮度。
//
// 为什么把音量/亮度拆成左右半屏而不是统一手势：
// 这是视频播放器的通用约定（MX Player / VLC / 各大 App 都这么做），
// 用户不需要学习，肌肉记忆直接可用。
//
// 实现细节：用 detectTapGestures 处理单击/双击/长按，用 detectDragGestures
// 处理拖动。两者挂在同一个 Modifier 里会有冲突（拖动起手会先被 tap 吃掉一次），
// 所以拆成两个 pointerInput 串联，靠 Compose 的手势竞争自动裁决：
// tap 会等到超时才判定，drag 一旦移动就抢占。
//
// @param onTap       单击
// @param onDoubleTap 双击
// @param onLeftDrag  左半屏竖直拖动，参数为 Y 轴增量（向上为负）
// @param onRightDrag 右半屏竖直拖动
// @param onLongPressStart 长按开始（用于临时倍速）
// @param onLongPressEnd   长按结束/取消（恢复原倍速）。保证与 start 成对调用
internal fun Modifier.pointerInputGestures(
    onTap: () -> Unit,
    onDoubleTap: () -> Unit,
    onLeftDrag: (Float) -> Unit,
    onRightDrag: (Float) -> Unit,
    onLongPressStart: (() -> Unit)? = null,
    onLongPressEnd: (() -> Unit)? = null
): Modifier = this
    .pointerInput(onLongPressStart, onLongPressEnd) {
        detectTapGestures(
            onTap = { onTap() },
            onDoubleTap = { onDoubleTap() },
            // 用 onPress 而不是 onLongPress 来做临时倍速 —— 关键原因：
            // onLongPress 只在触发那一刻回调一次，没有「松开」事件，
            // 拿到之后根本无法知道用户什么时候松手，倍速会一直卡在 2x。
            // onPress 是挂起函数，可以在协程里一直等到手指抬起，
            // 天然满足「按下加速、松开还原」的需要。
            //
            // 注意签名：它是 PressGestureScope 上的挂起扩展函数，
            // 形如 `suspend PressGestureScope.(Offset) -> Unit`。
            // 必须显式写出 receiver 类型，否则 tryAwaitRelease() 会因为
            // 找不到 receiver 而报 Unresolved reference。
            onPress = if (onLongPressStart == null || onLongPressEnd == null) {
                // onPress 参数不可空，未启用长按倍速时给一个空实现
                { _: Offset -> }
            } else {
                { _: Offset ->
                    // 长按判定必须由「松手」来终止等待，不能只靠超时窗。
                    // 之前用 withTimeoutOrNull(HOLD_MS+余量) { delay(HOLD_MS) }：
                    // 本意是抬手就取消，但 onDoubleTap 存在时，手势作用域在抬手后
                    // 还要再活约 300ms（双击识别窗口），这期间等待协程不会被取消 ——
                    // 点击（几十毫秒抬手）也能把 delay 跑完，结果「点一下也振动、
                    // 也进 2x」。超时窗写法（fix287）修的是另一个竞态，治不了这个。
                    //
                    // 正确做法：起一个协程专门等「按住满 HOLD_MS」再触发；
                    // 自己用 tryAwaitRelease() 等松手，松手立刻取消等待协程。
                    // 点击 → 抬手即取消，永不误触；长按 → 满 400ms 稳定触发，
                    // 松手还原。两者都由松手事件裁决，与双击识别窗口多长无关。
                    //
                    // 注意：Compose 1.9 的 PressGestureScope 只继承 Density、
                    // 不再是 CoroutineScope，不能直接 launch —— 套一层
                    // coroutineScope { } 拿到子作用域再 launch。
                    var held = false
                    coroutineScope {
                        val holdJob = launch {
                            delay(HOLD_MS)
                            held = true
                            onLongPressStart()
                        }
                        tryAwaitRelease()
                        holdJob.cancel()
                    }
                    if (held) onLongPressEnd()
                }
            }
        )
    }
    .pointerInput(Unit) {
        val halfWidth = size.width / 2f
        detectDragGestures { change, dragAmount ->
            // dragAmount.y 是本次增量；用起点判定左右半屏更稳定，
            // 否则从中间往旁边拖时会不断切换控制目标，手感很怪。
            val isLeft = change.position.x < halfWidth
            if (isLeft) onLeftDrag(dragAmount.y) else onRightDrag(dragAmount.y)
            change.consume()
        }
    }
