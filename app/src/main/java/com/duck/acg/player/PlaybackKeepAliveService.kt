package com.duck.acg.player

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder

// 播放保活前台服务。
//
// 作用只有一个：用 mediaPlayback 类型的前台服务把进程钉住，
// 让锁屏 / 切后台 / 小窗期间的播放不被系统回收，同时常驻媒体通知
// （通知由 [PlaybackHub] 构建，ID 与 Hub 刷新时用的是同一个，
// 所以暂停/切集时直接 notify 更新即可，无需重启服务）。
//
// 不持有播放器：ExoPlayer 仍在播放页里，服务只提供存活与通知宿主。
// 播放结束 / 页面销毁时由 [PlaybackHub.detach] 调 stopService 关掉。
class PlaybackKeepAliveService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // 整个启动流程都要兜住：前台服务出任何差错都只影响保活，
        // 绝不能把正在播放的页面带崩。
        runCatching {
            // 没有可展示的播放内容：用极简通知占位，先满足前台服务启动约束再退出，
            // 否则 startForegroundService 后不 startForeground 会被系统判为超时闪退。
            val notification = PlaybackHub.foregroundNotification()
                ?: PlaybackHub.foregroundStubNotification()
            if (notification == null) {
                stopSelf()
                return START_NOT_STICKY
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    PlaybackHub.NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                )
            } else {
                startForeground(PlaybackHub.NOTIFICATION_ID, notification)
            }
        }.onFailure { runCatching { stopSelf() } }
        return START_NOT_STICKY
    }
}
