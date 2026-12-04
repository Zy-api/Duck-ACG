package com.duck.acg.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

// 单条在线观看记录。
//
// @param title   动漫标题（归一化前的展示标题）
// @param cover   竖版封面 URL
// @param banner  横版海报 URL（可能为空，展示时降级用 cover）
// @param rule    来源规则名（如 ZEY4K）
// @param updatedAt 最后观看时间戳
@Serializable
data class WatchHistoryItem(
    val title: String,
    val cover: String = "",
    val banner: String = "",
    val rule: String = "",
    val updatedAt: Long = 0L
)

// 在线观看历史（独立 DataStore 文件）。
// 上限 50 条，超出按 updatedAt 淘汰最旧的。
private val Context.watchHistoryStore: DataStore<Preferences> by preferencesDataStore(name = "watch_history")

object WatchHistoryStore {

    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(WatchHistoryItem.serializer())
    private val KEY = stringPreferencesKey("items")
    private const val MAX = 50

    // 观看历史流：最近观看的在前。
    fun flow(context: Context): Flow<List<WatchHistoryItem>> =
        context.watchHistoryStore.data.map { prefs -> decode(prefs[KEY]) }

    // 一次性读取全部。
    suspend fun getAll(context: Context): List<WatchHistoryItem> =
        context.watchHistoryStore.data.first().let { decode(it[KEY]) }

    // 用服务器数据覆盖本地观看记录（同步拉取用）。
    suspend fun replaceAll(context: Context, list: List<WatchHistoryItem>) {
        context.watchHistoryStore.edit { prefs ->
            prefs[KEY] = json.encodeToString(serializer, list.take(MAX))
        }
    }

    // 记录一次观看。同一标题重复观看只留最新一条（置顶）。
    suspend fun add(
        context: Context,
        title: String,
        cover: String = "",
        banner: String = "",
        rule: String = "",
        now: Long = System.currentTimeMillis()
    ) {
        if (title.isBlank()) return
        context.watchHistoryStore.edit { prefs ->
            val current = decode(prefs[KEY]).filter { it.title != title }
            val entry = WatchHistoryItem(
                title = title,
                cover = cover,
                banner = banner,
                rule = rule,
                updatedAt = now
            )
            val next = (listOf(entry) + current).take(MAX)
            prefs[KEY] = json.encodeToString(serializer, next)
        }
        SyncManager.pushHistory(context)
    }

    // 仅更新某条记录的封面/横图（不改变排序、不动 updatedAt）。
    //
    // 为什么要它：旧版本写入历史的封面可能是串台的（如「仙逆」存成了
    // 「仙逆剧场版」的电影图）。历史行渲染时按标题重新解析出正确封面后，
    // 用它回写持久化 —— 下次进页面秒出正确图，不再先闪一下旧错图。
    suspend fun updateCover(context: Context, title: String, cover: String, banner: String) {
        if (title.isBlank()) return
        context.watchHistoryStore.edit { prefs ->
            val current = decode(prefs[KEY])
            val next = if (current.any { it.title == title }) {
                current.map { if (it.title == title) it.copy(cover = cover, banner = banner) else it }
            } else {
                current
            }
            prefs[KEY] = json.encodeToString(serializer, next)
        }
        SyncManager.pushHistory(context)
    }

    // 清空全部。
    suspend fun clear(context: Context) {
        context.watchHistoryStore.edit { it.remove(KEY) }
    }

    private fun decode(raw: String?): List<WatchHistoryItem> =
        if (raw.isNullOrBlank()) {
            emptyList()
        } else {
            runCatching { json.decodeFromString(serializer, raw) }.getOrDefault(emptyList())
        }
}
