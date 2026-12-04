package com.duck.acg.data

import android.Manifest
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.duck.acg.MainActivity

// 追番更新通知。
//
// 与下载完成通知（[com.duck.acg.AppViewModel] 里的 DONE_CHANNEL_ID）
// 分开成独立通道：用户可以在系统设置里单独关掉追番提醒而保留下载完成提醒，
// 反之亦然。塞进同一个通道就没法各自控制了。
object AnimeNotifier {

    const val CHANNEL_ID = "anime_update"

    // 通知 id 固定 —— 多条更新合并成一条通知。
    // 追番可能一次更新好几部，每条一个通知会把通知栏刷屏；
    // 合并成一条 + BigTextStyle 展开列表是更克制的做法。
    private const val NOTIFY_ID = 1001

    // 权限被拒时不发（Android 13+）。
    private fun denied(context: Context): Boolean =
        Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "追番更新",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "关注的番剧有新集时提醒"
        }
        manager.createNotificationChannel(channel)
    }

    // 发一条更新通知。
    //
    // @param items 本次有新集的条目（[FollowedAnime.lastEpisode] 已是新集号）。
    fun notifyUpdates(context: Context, items: List<FollowedAnime>) {
        if (items.isEmpty() || denied(context)) return
        ensureChannel(context)

        val title: String
        val text: String
        val lines: List<String>
        if (items.size == 1) {
            val one = items.first()
            title = "《${one.title}》更新了"
            val ep = one.lastEpisodeName.ifBlank { "第${one.lastEpisode}集" }
            text = "更新至 $ep"
            lines = listOf(text)
        } else {
            title = "${items.size} 部追番有新集"
            lines = items.take(7).map { f ->
                val ep = f.lastEpisodeName.ifBlank { "第${f.lastEpisode}集" }
                "《${f.title}》 $ep"
            }
            text = lines.joinToString("　")
        }

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentTitle(title)
            .setContentText(if (items.size == 1) text else lines.firstOrNull().orEmpty())
            .setStyle(NotificationCompat.BigTextStyle().bigText(lines.joinToString("\n")))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(NOTIFY_ID, notification)
        }
    }

    // 手动检查（列表页刷新按钮）的结果提示：走应用内 toast，不发系统通知 ——
    // 用户此刻正看着屏幕，再弹一条通知是打扰。
    fun manualResultMessage(items: List<FollowedAnime>): String = when {
        items.isEmpty() -> "已是最新，没有新集"
        items.size == 1 -> {
            val one = items.first()
            val ep = one.lastEpisodeName.ifBlank { "第${one.lastEpisode}集" }
            "《${one.title}》更新至 $ep"
        }
        else -> "${items.size} 部追番有新集"
    }
}
