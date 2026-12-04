package com.duck.acg.data

import android.content.Context
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Root 静默安装：设备已 root 时，下载完直接用 `pm install` 装上，
 * 完全不弹系统安装器、不需用户点确认——这是普通 App 唯一能做到
 * 「无系统界面自动安装」的途径（非 root 设备绕不开系统确认）。
 */
object RootInstall {

    @Volatile private var rootChecked = false
    @Volatile private var hasRoot = false

    // 是否有 root 权限（探测一次后缓存，避免重复弹 su 授权框）。
    fun available(): Boolean {
        if (rootChecked) return hasRoot
        hasRoot = runCatching {
            val p = ProcessBuilder("su", "-c", "id")
                .redirectErrorStream(true)
                .start()
            val done = p.waitFor(3, TimeUnit.SECONDS)
            if (!done) {
                p.destroy()
                false
            } else {
                p.exitValue() == 0
            }
        }.getOrDefault(false)
        rootChecked = true
        return hasRoot
    }

    // 静默安装指定 APK：拷到 /data/local/tmp → pm install -r → 清理 → 拉起新版。
    // 返回 true = 安装成功；非 root 或失败返回 false，由调用方走其它安装方式。
    fun install(ctx: Context, apk: File): Boolean = runCatching {
        val pkg = ctx.packageName
        // 取桌面启动 Activity，装完直接拉起来（老进程会被系统杀掉，拉起的就是新版）
        val launchComp = runCatching {
            ctx.packageManager.getLaunchIntentForPackage(pkg)?.component?.flattenToShortString()
        }.getOrNull()
        val relaunch = if (launchComp != null) "am start -n $launchComp >/dev/null 2>&1" else ""
        val script = """
            cp "${apk.absolutePath}" /data/local/tmp/duck_update.apk && pm install -r /data/local/tmp/duck_update.apk
            EC=${'$'}?
            rm -f /data/local/tmp/duck_update.apk
            $relaunch
            exit ${'$'}EC
        """.trimIndent()
        val p = ProcessBuilder("su", "-c", script)
            .redirectErrorStream(true)
            .start()
        val done = p.waitFor(120, TimeUnit.SECONDS)
        if (!done) {
            p.destroy()
            false
        } else {
            p.exitValue() == 0
        }
    }.getOrDefault(false)
}
