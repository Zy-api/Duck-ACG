package com.duck.acg

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

// 下载前台服务。
// 职责：持有 WakeLock 防止下载中被系统休眠；维护一条带进度条和
// 「暂停 / 继续 / 取消」操作按钮的常驻通知（锁屏也能直接操作）。
//
// 注意：暂停/继续/取消三个 action 通过 [ACTION_CONTROL] 广播回 App，
// 由 AppViewModel 在 onStartCommand 侧统一处理 —— 这样服务本身不需要
// 持有下载队列的引用，保持单一职责。
class DownloadService : Service() {

    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
        acquireWakeLock()
        startInForeground(buildNotification("正在下载", null))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
            ACTION_UPDATE -> startInForeground(
                buildNotification(
                    text = intent.getStringExtra(EXTRA_TEXT) ?: "正在下载",
                    progress = intent.getIntExtra(EXTRA_PROGRESS, -1).takeIf { it >= 0 }
                )
            )
            else -> startInForeground(
                buildNotification(
                    intent?.getStringExtra(EXTRA_TEXT) ?: "正在下载",
                    null
                )
            )
        }
        return START_STICKY
    }

    override fun onDestroy() {
        releaseWakeLock()
        super.onDestroy()
    }

    private fun startInForeground(notification: Notification) {
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIFY_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIFY_ID, notification)
        }
    }

    private fun buildNotification(text: String, progress: Int?): Notification {
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Duck 动漫")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(openAppIntent())

        if (progress != null) {
            builder.setProgress(100, progress.coerceIn(0, 100), false)
        } else {
            builder.setProgress(0, 0, true)
        }

        // 三个操作按钮：暂停 / 继续 / 取消（全部直接在主 App 侧处理）
        builder.addAction(
            android.R.drawable.ic_media_pause,
            "暂停",
            controlIntent(ControlAction.PAUSE)
        )
        builder.addAction(
            android.R.drawable.ic_media_play,
            "继续",
            controlIntent(ControlAction.RESUME)
        )
        builder.addAction(
            android.R.drawable.ic_menu_close_clear_cancel,
            "取消",
            controlIntent(ControlAction.CANCEL)
        )
        return builder.build()
    }

    // 点击通知回到 App。
    private fun openAppIntent(): PendingIntent {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    // 通知操作按钮的 PendingIntent。
    // 用 [ControlActionReceiver] 这个广播接收器转发给 AppViewModel ——
    // 因为 Service 拿到 action 时无法直接调用 ViewModel（两者生命周期独立），
    // 走广播是最干净的桥接方式。
    private fun controlIntent(action: ControlAction): PendingIntent {
        val intent = Intent(this, ControlActionReceiver::class.java).apply {
            this.action = CONTROL_ACTION
            putExtra(EXTRA_CONTROL, action.name)
        }
        return PendingIntent.getBroadcast(
            this,
            action.ordinal + 100,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < 26) return
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            "下载任务",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "显示下载进度，可直接暂停或取消"
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun acquireWakeLock() {
        val pm = getSystemService(PowerManager::class.java)
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "resourcehub:download").apply {
            setReferenceCounted(false)
            acquire(6 * 60 * 60 * 1000L)
        }
    }

    private fun releaseWakeLock() {
        runCatching { wakeLock?.let { if (it.isHeld) it.release() } }
        wakeLock = null
    }

    companion object {
        private const val CHANNEL_ID = "download_keep_alive"
        private const val NOTIFY_ID = 42
        const val ACTION_STOP = "com.duck.acg.DOWNLOAD_STOP"
        const val ACTION_UPDATE = "com.duck.acg.DOWNLOAD_UPDATE"
        const val EXTRA_TEXT = "text"
        const val EXTRA_PROGRESS = "progress"

        // 通知操作按钮广播：Receiver → AppViewModel 的桥。
        const val CONTROL_ACTION = "com.duck.acg.DOWNLOAD_CONTROL"
        const val EXTRA_CONTROL = "control"

        fun start(context: Context, text: String = "正在下载") {
            val intent = Intent(context, DownloadService::class.java).putExtra(EXTRA_TEXT, text)
            ContextCompat.startForegroundService(context, intent)
        }

        // 更新通知文案与进度（progress 传 -1 表示不确定进度，显示转圈）。
        fun update(context: Context, text: String, progress: Int = -1) {
            val intent = Intent(context, DownloadService::class.java)
                .setAction(ACTION_UPDATE)
                .putExtra(EXTRA_TEXT, text)
                .putExtra(EXTRA_PROGRESS, progress)
            runCatching { ContextCompat.startForegroundService(context, intent) }
        }

        fun stop(context: Context) {
            runCatching {
                context.startService(Intent(context, DownloadService::class.java).setAction(ACTION_STOP))
            }
        }
    }
}

// 通知栏操作按钮的语义。
enum class ControlAction { PAUSE, RESUME, CANCEL }
