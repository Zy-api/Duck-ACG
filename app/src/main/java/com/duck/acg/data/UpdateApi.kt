package com.duck.acg.data

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection

// APP 更新：Gitee + 自建后端 双通道。
// - 检查：Gitee release API（APK 文件名解析 versionCode）与管理后台 /update/check 都查，
//   取版本号更高的那个；任一路有比当前更大的版本即提示更新。
// - 下载：优先 Gitee 永久直链，失败回退自建后端 /update/apk；校验大小后跳系统安装器。
object UpdateApi {

    // 一条待推送的更新。force = 强制更新（APP 端不可关闭、只有更新按钮）。
    // giteeUrl 非空 = 此更新来自静态 ver.json 源（GitHub / WorkBuddy 站点），下载时优先走该直链。
    data class UpdateInfo(
        val code: Long,
        val name: String,
        val notes: String,
        val size: Long,
        val force: Boolean,
        val giteeUrl: String? = null
    )

    // 检查更新：静态源（GitHub raw + WorkBuddy 站点双源）优先，拿不到更新才查后端。
    // - 静态源：GitHub 与 WorkBuddy 两处 ver.json 都读，取版本号更高的那个，互为容灾。
    // - 后端：管理后台「更新」Tab 推送的版本（POST /update/check），作兜底。
    // 任一路有比当前更大的版本即提示更新。
    suspend fun check(currentCode: Long): UpdateInfo? = withContext(Dispatchers.IO) {
        // 1. 静态源（GitHub + WorkBuddy 双源）
        val statics = GiteeUpdate.check(currentCode)
        if (statics != null) return@withContext statics
        // 2. 静态源没有更新 / 请求失败 → 查后端兜底
        checkBackend(currentCode)
    }

    // 自建后端 /update/check：后台推送的更新。
    private suspend fun checkBackend(currentCode: Long): UpdateInfo? = withContext(Dispatchers.IO) {
        try {
            val r = Backend.postRaw("/update/check", mapOf("code" to currentCode.toString()))
                ?: return@withContext null
            val (code, body) = r
            if (code != 200) return@withContext null
            val j = JSONObject(body)
            if (!j.optBoolean("need")) return@withContext null
            val c = j.optLong("code", 0L)
            val name = j.optString("name")
            val notes = j.optString("notes")
            if (c <= 0L || name.isBlank()) return@withContext null
            UpdateInfo(c, name, notes, j.optLong("size", 0L), j.optBoolean("force"))
        } catch (e: Exception) {
            null
        }
    }

    // 流式下载 APK 到应用外部缓存 Download 目录（FileProvider 已映射该路径）。
    // 优先 Gitee 直链（info.giteeUrl），失败回退自建后端 /update/apk。
    // @param onProgress IO 线程回调 0-100（用 StateFlow 接收即线程安全）
    // @return 下载完成的文件；失败返回 null（调用方提示重试）
    suspend fun downloadApk(
        ctx: Context,
        info: UpdateInfo,
        onProgress: (Int) -> Unit
    ): File? = withContext(Dispatchers.IO) {
        // 1. 来自 Gitee 的更新：优先走 Gitee 直链
        if (!info.giteeUrl.isNullOrBlank()) {
            val conn = GiteeUpdate.openDownload(info.giteeUrl)
            if (conn != null) {
                try {
                    downloadToFile(ctx, info, conn, onProgress)?.let { return@withContext it }
                } finally {
                    conn.disconnect()
                }
            }
            // Gitee 下载失败（反爬 / 限流 / 网络）→ 回退自建后端
        }
        // 2. 自建后端 /update/apk
        val conn = Backend.openGet("/update/apk") ?: return@withContext null
        try {
            downloadToFile(ctx, info, conn, onProgress)
        } finally {
            conn.disconnect()
        }
    }

    // 从已连接的连接流式写入 APK 文件。conn 由调用方负责 disconnect。
    private fun downloadToFile(
        ctx: Context,
        info: UpdateInfo,
        conn: HttpURLConnection,
        onProgress: (Int) -> Unit
    ): File? = try {
        if (conn.responseCode != 200) null
        else {
            // 优先用 info.size（后端 meta 拼装的总大小）；Gitee 来源 size=0，
            // 则用 content-length（Gitee 直链已验证准确）。
            val total = if (info.size > 0) info.size else conn.contentLengthLong
            val dir = ctx.getExternalFilesDir("Download") ?: ctx.filesDir
            dir?.mkdirs()
            val file = File(dir, "update-${info.code}-${info.name}.apk")
            if (file.exists()) file.delete()
            conn.inputStream.use { input ->
                FileOutputStream(file).use { out ->
                    val buf = ByteArray(64 * 1024)
                    var received = 0L
                    var lastPct = -1
                    while (true) {
                        val r = input.read(buf)
                        if (r == -1) break
                        out.write(buf, 0, r)
                        received += r
                        if (total > 0) {
                            val pct = (received * 100 / total).toInt().coerceIn(0, 100)
                            if (pct != lastPct) {
                                lastPct = pct
                                onProgress(pct)
                            }
                        }
                    }
                    out.flush()
                }
            }
            // 大小校验：不匹配视为损坏，删除防误装（用实际下载的 total 校验）
            if (total > 0 && file.length() != total) {
                file.delete()
                null
            } else {
                file
            }
        }
    } catch (e: Exception) {
        null
    }

    // 是否可静默安装（root）。UI 层据此决定：下载完是直接装，还是跳系统安装器。
    fun canInstallSilently(): Boolean = RootInstall.available()

    // 安装（root 专用）：静默 pm install，零界面全自动。
    // 非 root 不再走会话安装，统一由 [installBySystemInstaller] 跳系统内置安装器。
    fun install(ctx: Context, file: File): Boolean {
        if (RootInstall.available() && RootInstall.install(ctx, file)) return true
        return installBySession(ctx, file)
    }

    // 非 root：下载完成后直接调系统内置安装器（ACTION_VIEW + FileProvider），
    // 不再弹 App 内「立即安装」确认窗。FileProvider 已映射外部 files/Download 与内部 files。
    fun installBySystemInstaller(ctx: Context, file: File): Boolean = try {
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        ctx.startActivity(intent)
        true
    } catch (e: Exception) {
        false
    }

    // PackageInstaller 会话安装：在应用进程内把 APK 写进安装会话再提交，
    // 不跳全屏系统安装器页。提交后系统若需用户确认，会通过 [InstallReceiver]
    // 回传确认 Intent（系统级小确认框，不是内置安装器 Activity）。
    private fun installBySession(ctx: Context, file: File): Boolean = try {
        val installer = ctx.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(
            PackageInstaller.SessionParams.MODE_FULL_INSTALL
        ).apply {
            setSize(file.length())
        }
        val sessionId = installer.createSession(params)
        installer.openSession(sessionId).use { session ->
            session.openWrite("base.apk", 0, file.length()).use { out ->
                file.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            val intent = Intent(ctx, InstallReceiver::class.java)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            val pi = PendingIntent.getBroadcast(ctx, sessionId, intent, flags)
            session.commit(pi.intentSender)
        }
        true
    } catch (e: Exception) {
        false
    }
}
