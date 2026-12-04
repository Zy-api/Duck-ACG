package com.duck.acg.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

// 静态源更新：GitHub raw + WorkBuddy 静态站点双源，读各自仓库根目录的 ver.json。
// 两处内容格式一致：
// {"code":728,"name":"3.6.0","notes":"...","desc":"...","force":false,"url":"<apk直链>"}
// 两源互为容灾：都有更新取版本号高的；版本号相同优先 WorkBuddy（国内下载快）。
object GiteeUpdate {

    // 主源：GitHub 仓库 raw（用户可自行维护）
    private const val META_URL_GITHUB = "https://raw.githubusercontent.com/Zy-api/APK/main/ver.json"
    // 备源：WorkBuddy 静态托管（国内快，带 sharecode 访问凭证）
    private const val META_URL_WORKBUDDY = "https://a80d8136a74cdf9d8.app.workbuddy.host/ver.json?sharecode=5UT3E2NGEA"

    // 最近一次检查是否有任一源可达（HTTP 200）。供上层区分「无更新」与「请求失败」。
    @Volatile
    private var reachable = false

    fun isReachable(): Boolean = reachable

    // 双源检查：GitHub 与 WorkBuddy 都读，取版本号更高的更新。
    // 两处都失败 → reachable=false、返回 null；任一可达但无更新 → reachable=true、返回 null。
    suspend fun check(currentCode: Long): UpdateApi.UpdateInfo? = withContext(Dispatchers.IO) {
        val textA = fetch(META_URL_GITHUB)
        val textB = fetch(META_URL_WORKBUDDY)
        reachable = textA != null || textB != null
        val a = textA?.let { parse(it, currentCode) }
        val b = textB?.let { parse(it, currentCode) }
        // 版本号相同优先 WorkBuddy(b)，国内下载更快；谁版本高用谁。
        when {
            a != null && b != null -> if (a.code > b.code) a else b
            a != null -> a
            else -> b
        }
    }

    // 解析单个 ver.json → UpdateInfo（不比当前版本时返回 null）。
    // notes 兼容 desc / update_log 字段：历史 ver.json 用 desc 存更新说明，
    // 代码只读 notes 导致弹窗「更新内容」不显示 —— 这里统一兜底。
    private fun parse(text: String, currentCode: Long): UpdateApi.UpdateInfo? {
        return try {
            val j = JSONObject(text)
            val code = j.optLong("code", 0L)
            if (code <= 0L || code <= currentCode) return null
            val name = j.optString("name")
            val url = j.optString("url")
            if (name.isBlank() || url.isBlank()) return null
            var notes = j.optString("notes")
            if (notes.isBlank()) notes = j.optString("desc")
            if (notes.isBlank()) notes = j.optString("update_log")
            val force = j.optBoolean("force")
            notes = notes.replace("\\[force]".toRegex(RegexOption.IGNORE_CASE), "").trim()
            UpdateApi.UpdateInfo(
                code = code,
                name = name,
                notes = notes,
                size = 0L,
                force = force,
                giteeUrl = url
            )
        } catch (e: Exception) {
            null
        }
    }

    // 纯 fetch：成功返回正文，失败返回 null；不改 reachable（由 check 统一判定）。
    private fun fetch(url: String): String? {
        // 加一次重试与较长超时，抗手机网络抖动；时间戳绕开中间缓存。
        for (attempt in 0 until 2) {
            var conn: HttpURLConnection? = null
            try {
                val sep = if (url.contains("?")) "&" else "?"
                conn = (URL("$url${sep}_t=${System.currentTimeMillis()}").openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15000
                    readTimeout = 20000
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", Backend.BROWSER_UA)
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("Cache-Control", "no-cache")
                }
                if (conn.responseCode == 200) return conn.inputStream.bufferedReader().readText()
            } catch (e: Exception) {
                // 重试下一次
            } finally {
                conn?.disconnect()
            }
        }
        return null
    }

    // 打开更新 APK 直链（GitHub raw / WorkBuddy / Release 直链均跟随跳转）。失败返回 null。
    fun openDownload(url: String): HttpURLConnection? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15000
                readTimeout = 60000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", Backend.BROWSER_UA)
            }
            conn.connect()
            if (conn.responseCode == 200) conn else {
                conn.disconnect()
                null
            }
        } catch (e: Exception) {
            conn?.disconnect()
            null
        }
    }
}
