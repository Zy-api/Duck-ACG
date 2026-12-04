package com.duck.acg.data

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.widget.Toast
import androidx.core.content.IntentCompat

/**
 * 内置安装器（PackageInstaller 会话 API）的结果回调。
 *
 * 相比跳系统安装器 Activity，会话安装更快、不闪一个全屏页面：
 * 提交会话后系统若需用户确认，会通过这里把确认 Intent 回传，
 * 我们再把它拉起来（一个小确认弹窗而非完整安装页）；
 * 最终成功/失败也在这里 Toast 反馈。
 */
class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(
            PackageInstaller.EXTRA_STATUS,
            PackageInstaller.STATUS_FAILURE
        )
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                // 系统要求用户确认：拉起确认界面（小弹窗，不是完整安装页）
                val confirm = IntentCompat.getParcelableExtra(
                    intent, Intent.EXTRA_INTENT, Intent::class.java
                )
                if (confirm != null) {
                    runCatching {
                        confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        context.startActivity(confirm)
                    }.onFailure {
                        Toast.makeText(context, "请在设置中允许安装未知应用", Toast.LENGTH_LONG).show()
                    }
                }
            }
            PackageInstaller.STATUS_SUCCESS ->
                Toast.makeText(context, "安装成功", Toast.LENGTH_SHORT).show()
            else -> {
                val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                val detail = if (msg.isNullOrBlank()) "" else "：$msg"
                Toast.makeText(context, "安装失败$detail", Toast.LENGTH_LONG).show()
            }
        }
    }
}
