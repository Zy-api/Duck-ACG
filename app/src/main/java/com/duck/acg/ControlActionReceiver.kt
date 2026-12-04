package com.duck.acg

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

// 通知栏「暂停 / 继续 / 取消」按钮的落点。
//
// 为什么需要它：通知按钮的 PendingIntent 只能指向 Activity / Service / BroadcastReceiver，
// 而真正持有下载队列的是 AppViewModel。这里收到广播后转交给
// （一个进程内单例事件总线），AppViewModel 在初始化时订阅它。
class ControlActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != DownloadService.CONTROL_ACTION) return
        val raw = intent.getStringExtra(DownloadService.EXTRA_CONTROL) ?: return
        val action = runCatching { ControlAction.valueOf(raw) }.getOrNull() ?: return
        DownloadControlBus.emit(action)
    }
}

// 进程内控制事件总线。
// 用 [kotlinx.coroutines.flow.MutableSharedFlow] 而不是普通回调，
// 是为了让事件在 ViewModel 尚未订阅时也不会丢失（replay = 1）。
object DownloadControlBus {

    private val _events = kotlinx.coroutines.flow.MutableSharedFlow<ControlAction>(
        replay = 1,
        extraBufferCapacity = 8
    )
    val events: kotlinx.coroutines.flow.SharedFlow<ControlAction> = _events

    fun emit(action: ControlAction) {
        _events.tryEmit(action)
    }
}
