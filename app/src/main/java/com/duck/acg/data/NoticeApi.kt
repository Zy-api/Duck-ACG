package com.duck.acg.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

// APP 公告。
//
// 后台（会员管理面板「公告」Tab）发送公告 → 存 Worker KV（notice:current）。
// APP 冷启动调 GET /notice（公开、无签名，与 /ban/check 同一鉴权级别）：
// - 无公告 / 后台已关闭 / 已删除 → {"on":false} → 不弹
// - 启用中 → {"on":true, id, content, ts} → id 与本地「已看过」记录不同才弹
//
// fix191 提速弹出不再等网络：
// 1.  每次拉到的最新公告缓存进 SharedPreferences；
// 2.  启动时先读缓存 → 有未看过的公告立刻回调（0 网络延迟，秒弹）；
// 3.  同时后台刷新网络 → 有更新（新 id 未看过）再回调一次覆盖。
// 后台关闭/删除后，下一次刷新会把缓存标记为 off，不再误弹。
object NoticeApi {

    private const val PREFS = "rh_notice"
    private const val KEY_LAST_ID = "last_shown_id"
    private const val KEY_CACHE = "cache_json"
    private const val KEY_FREQ = "last_freq"

    // 一条待展示的公告。
    data class Notice(val id: Long, val content: String)

    // 启动解析公告（缓存秒弹 + 网络刷新）。
    // @param onNotice 每发现一条「未看过」的公告就回调一次（IO 线程）；
    // 缓存与网络是同一条时只回调一次（data class 相等，UI 无感）。
    suspend fun resolvePending(ctx: Context, onNotice: (Notice) -> Unit) =
        withContext(Dispatchers.IO) {
            val sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

            // 1.  缓存命中 → 立刻回调（秒弹）
            val cached = readJson(sp.getString(KEY_CACHE, ""))
            maybeEmit(sp, cached, lastId = sp.getLong(KEY_LAST_ID, 0L), onNotice = onNotice)

            // 2.  网络刷新
            pollPending(ctx, onNotice)
        }

    // 拉取一次公告并回调未看过的（供常驻轮询「实时推送」使用）。
    // 每次都会把最新状态写入本地缓存（供下次启动秒弹 / 后台关闭后停止误弹）。
    // frequency = every → 跳过「已看过」判断，每次打开都弹。
    suspend fun pollPending(ctx: Context, onNotice: (Notice) -> Unit) =
        withContext(Dispatchers.IO) {
            val sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val net = fetchNet()
            sp.edit().putString(KEY_CACHE, net?.toString() ?: "{\"on\":false}").apply()
            maybeEmit(sp, net, lastId = sp.getLong(KEY_LAST_ID, 0L), onNotice = onNotice)
        }

    // 解析公告 JSON；frequency = every 或 id 未看过 → 回调。
    private fun maybeEmit(
        sp: android.content.SharedPreferences,
        json: JSONObject?,
        lastId: Long,
        onNotice: (Notice) -> Unit
    ) {
        if (json == null || !json.optBoolean("on")) return
        val id = json.optLong("id", 0L)
        val content = json.optString("content")
        if (id <= 0L || content.isBlank()) return
        // 把本条公告的频率存本地：「每次」模式下先清「已看过」记录，
        // 保证本次会话弹；后台改回「单次」后该 id 又会恢复「只弹一次」判定。
        val every = json.optString("frequency") == "every"
        val prevFreq = sp.getString(KEY_FREQ, "once")
        if (every && prevFreq != "every") {
            sp.edit().putLong(KEY_LAST_ID, 0L).putString(KEY_FREQ, "every").apply()
        } else if (!every) {
            sp.edit().putString(KEY_FREQ, "once").apply()
        }
        val shown = sp.getLong(KEY_LAST_ID, 0L)
        if (every || id != shown) onNotice(Notice(id, content))
    }

    // 处理 /sync 聚合响应里的 notice 对象（供 SyncApi 常驻轮询调用）。
    // 与 pollPending 等价：写缓存 + 判重回调，只是不再自己发网络请求。
    fun handleNoticeJson(ctx: Context, json: JSONObject?, onNotice: (Notice) -> Unit) {
        val sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        sp.edit().putString(KEY_CACHE, json?.toString() ?: "{\"on\":false}").apply()
        maybeEmit(sp, json, lastId = sp.getLong(KEY_LAST_ID, 0L), onNotice = onNotice)
    }

    // 弹窗关闭后调用：记住这条公告 id，之后不再弹同一条（「每次」模式不受影响）。
    fun markShown(ctx: Context, id: Long) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putLong(KEY_LAST_ID, id).apply()
    }

    // 安全解析 JSON 字符串，失败返回 null。
    private fun readJson(s: String?): JSONObject? = try {
        if (s.isNullOrBlank()) null else JSONObject(s)
    } catch (e: Exception) {
        null
    }

    // 拉取网络公告。启用中返回 JSON（{on:true,id,content,ts}）；关闭/无公告/失败返回 {on:false} 或 null。
    private fun fetchNet(): JSONObject? = try {
        val text = Backend.getAggregated("/notice") ?: return null
        JSONObject(text)
    } catch (e: Exception) {
        null
    }
}
