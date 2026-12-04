package com.duck.acg.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

// App「消息管理」页的系统消息列表。
//
// 后台（普通后台 → 消息管理）可自定义每条消息的标题与内容、上移/下移排序、删除，
// 存到 Worker KV（messages:list），数组顺序即 App 展示顺序。
// App 进入消息管理页时调 GET /messages 拉取：
// - 先把上次成功拉取的列表缓存进 SharedPreferences（离线也能看，秒开）；
// - 网络刷新成功覆盖缓存；失败就用缓存，保证无网络时页面仍可用。
object MessageApi {

    private const val PREFS = "rh_messages"
    private const val KEY_CACHE = "cache_json"

    // 一条系统消息。
    // timeLabel 由 ts 生成（今天 / 昨天 / yyyy-MM-dd），与后台列表时间一致。
    data class AppMessage(val id: String, val title: String, val content: String, val ts: Long) {
        val timeLabel: String get() = formatTime(ts)
    }

    // 无网络 / 后台未发过任何消息时的兜底两条（与最初版本一致）。
    private val defaults: List<AppMessage>
        get() = listOf(
            AppMessage("default-welcome", "欢迎使用 Duck 动漫", "感谢你的支持，祝你观影愉快！", 0L),
            AppMessage("default-update", "更新提示", "当前版本 3.6.0，可在「关于我们」检查最新更新。", System.currentTimeMillis())
        )

    // 拉取消息列表：先返回缓存，再网络刷新（成功覆盖缓存）。
    // @param onResult 回调列表（IO 线程）。
    suspend fun resolve(ctx: Context, onResult: (List<AppMessage>) -> Unit) =
        withContext(Dispatchers.IO) {
            val sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            // 1. 缓存命中 → 立刻回调（秒开）
            val cached = parse(sp.getString(KEY_CACHE, ""))
            if (cached != null) onResult(cached)
            // 2. 网络刷新
            val net = fetchNet()
            if (net != null) {
                sp.edit().putString(KEY_CACHE, toJson(net)).apply()
                onResult(net)
            } else if (cached == null) {
                // 无缓存且无网络 → 用兜底两条
                onResult(defaults)
            }
        }

    // 仅读缓存（同步，供 UI 首帧直接用）。
    fun cached(ctx: Context): List<AppMessage> =
        parse(ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_CACHE, "")) ?: defaults

    private fun fetchNet(): List<AppMessage>? = try {
        val text = Backend.getAggregated("/messages") ?: return null
        val arr = JSONObject(text).optJSONArray("list") ?: return null
        parseArray(arr)
    } catch (e: Exception) {
        null
    }

    private fun parse(s: String?): List<AppMessage>? = try {
        if (s.isNullOrBlank()) null else parseArray(JSONArray(s))
    } catch (e: Exception) {
        null
    }

    private fun parseArray(arr: JSONArray): List<AppMessage> {
        val out = ArrayList<AppMessage>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val title = o.optString("title")
            val content = o.optString("content")
            if (title.isBlank() && content.isBlank()) continue
            out.add(
                AppMessage(
                    id = o.optString("id", "m$i"),
                    title = title,
                    content = content,
                    ts = o.optLong("ts", 0L)
                )
            )
        }
        return out
    }

    private fun toJson(list: List<AppMessage>): String {
        val arr = JSONArray()
        for (m in list) {
            val o = JSONObject()
            o.put("id", m.id)
            o.put("title", m.title)
            o.put("content", m.content)
            o.put("ts", m.ts)
            arr.put(o)
        }
        return arr.toString()
    }

    private fun formatTime(ts: Long): String {
        if (ts <= 0L) return "刚刚"
        val fmt = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault())
        val today = fmt.format(java.util.Date())
        val date = fmt.format(java.util.Date(ts))
        return when (date) {
            today -> "今天"
            else -> date
        }
    }
}
