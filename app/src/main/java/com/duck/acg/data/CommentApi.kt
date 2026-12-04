package com.duck.acg.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

// 评论区数据层。
//
// 评论按作品标题分桶存储在后端 KV（键 `cmt:<title>::<id>`），
// 这样每个动漫/电影/电视剧的「讨论」页只拉自己的评论。
//
// 后端接口（见部署在 flym.de5.net 的 worker）：
// - POST /comment/post  { token, title, nickname, avatarUri, content }
// - GET  /comment/list?title=...   返回该作品的评论列表（全局共享，所有人可见）
// - POST /admin/comment  { adminKey }   后台查看全部评论
//
// 3.5.52 修正 · 关键评论是“内容数据”，只部署在 flym 一个后端；deno 备后端
// 早已暂停（503）且从未部署评论接口。因此不能走 Backend 的双后端 fan-out
// （写会双写死后端、读可能命中无数据的节点，导致“互相看不到评论”）。
// 这里直接钉死 flym.de5.net，保证发布与拉取命中同一个 KV，所有人互相可见。
//
// 降级：列表/发布失败时返回空或异常，UI 端给出提示，不影响正常使用。
data class Comment(
    val id: String,
    val title: String,
    val nickname: String,
    val avatarUri: String?,
    val content: String,
    val createdAt: Long
)

object CommentApi {

    // 评论唯一权威后端（仅此处部署了评论接口与 cmt: 数据）。
    private const val BASE = "https://flym.de5.net"

    // 浏览器 UA，规避部分节点对 Dalvik UA 的机器人拦截（同 Backend）。
    private const val BROWSER_UA =
        "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"

    // data URI 头像（同步回来的 base64）可能很大，超过此上限只在发布时传空，
    // 避免单条评论把 KV 撑爆（免费额度仅 25MB）。
    private const val AVATAR_MAX_LEN = 80 * 1024

    // 拉取某作品的评论（按时间正序：旧的在上、新的在下）。所有人可见同一份。
    suspend fun listComments(ctx: Context, title: String): List<Comment> = withContext(Dispatchers.IO) {
        try {
            val enc = java.net.URLEncoder.encode(title, "UTF-8")
            val res = rawGet("$BASE/comment/list?title=$enc") ?: return@withContext emptyList()
            val json = JSONObject(res)
            if (!json.optBoolean("ok", false)) return@withContext emptyList()
            val arr = json.optJSONArray("comments") ?: return@withContext emptyList()
            val out = ArrayList<Comment>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                out.add(Comment(
                    id = o.optString("id"),
                    title = o.optString("title"),
                    nickname = o.optString("nickname").ifBlank { "游客" },
                    avatarUri = o.optString("avatarUri").takeIf { it.isNotBlank() },
                    content = o.optString("content"),
                    createdAt = o.optLong("createdAt", 0L)
                ))
            }
            out
        } catch (e: Exception) {
            emptyList()
        }
    }

    // 发布一条评论。成功返回新评论，失败抛异常（由调用方 toast）。
    suspend fun postComment(ctx: Context, title: String, content: String): Result<Comment> =
        withContext(Dispatchers.IO) {
            try {
                val nickname = AuthApi.currentNickname(ctx) ?: "游客"
                val rawAvatar = SyncManager.getSyncedAvatar(ctx)
                // 超大 data URI 头像不传，后台回退为昵称首字方块
                val avatarField = if (rawAvatar != null &&
                    rawAvatar.startsWith("data:") &&
                    rawAvatar.length > AVATAR_MAX_LEN
                ) null else rawAvatar
                val token = AuthApi.token(ctx) ?: ""
                val body = JSONObject().apply {
                    put("token", token)
                    put("title", title)
                    put("nickname", nickname)
                    put("avatarUri", avatarField ?: "")
                    put("content", content)
                }.toString()
                val res = rawPost("$BASE/comment/post", body)
                val json = JSONObject(res)
                if (json.optBoolean("ok", false)) {
                    val o = json.optJSONObject("comment") ?: JSONObject()
                    Result.success(Comment(
                        id = o.optString("id"),
                        title = o.optString("title"),
                        nickname = o.optString("nickname").ifBlank { nickname },
                        avatarUri = o.optString("avatarUri").takeIf { it.isNotBlank() } ?: avatarField,
                        content = o.optString("content").ifBlank { content },
                        createdAt = o.optLong("createdAt", 0L)
                    ))
                } else {
                    Result.failure(Exception(json.optString("msg", json.optString("error", "发布失败"))))
                }
            } catch (e: Exception) {
                Result.failure(Exception("网络异常，评论发布失败"))
            }
        }

    // ── 直连 flym 的轻量 HTTP（不进双后端 fan-out） ──

    private fun rawGet(url: String): String? {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 8000
            readTimeout = 8000
            setRequestProperty("User-Agent", BROWSER_UA)
        }
        try {
            if (conn.responseCode != 200) throw RuntimeException("HTTP ${conn.responseCode}")
            return conn.inputStream.bufferedReader().readText()
        } finally {
            conn.disconnect()
        }
    }

    private fun rawPost(url: String, json: String): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 8000
            readTimeout = 8000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("User-Agent", BROWSER_UA)
        }
        try {
            conn.outputStream.use { it.write(json.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            return stream.use { it.readBytes().toString(Charsets.UTF_8) }
        } finally {
            conn.disconnect()
        }
    }
}
