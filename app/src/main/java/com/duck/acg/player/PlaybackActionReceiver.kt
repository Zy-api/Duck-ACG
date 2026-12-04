package com.duck.acg.player

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

// 媒体通知「播放 / 暂停」按钮的落点。
// 只在进程内使用（manifest 里 exported=false），动作统一交给 [PlaybackHub]，
// 由它直接控制当前挂着的 ExoPlayer。
class PlaybackActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == PlaybackHub.ACTION_TOGGLE) {
            PlaybackHub.togglePlayPause()
        }
    }
}
