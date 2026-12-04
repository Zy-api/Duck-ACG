package com.duck.acg.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

// 「继续观看」启动弹窗的数据源。
//
// 与 [WatchHistoryStore]（纯历史清单）和 [PlaybackProgressStore]（按集 URL 记位置）不同，
// 这里只保留最近一条观看记录，并且带上播放恢复所需的完整信息：
// 集 URL、上次位置、总时长 —— 首页弹窗的进度条与「一键续播」都直接用它。
@Serializable
data class ContinueWatchingItem(
    val title: String,
    val cover: String = "",
    val rule: String = "",
    val episodeUrl: String = "",
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val updatedAt: Long = 0L
)

private val Context.continueWatchingStore: DataStore<Preferences> by preferencesDataStore(name = "continue_watching")

object ContinueWatchingStore {

    private val json = Json { ignoreUnknownKeys = true }
    private val KEY = stringPreferencesKey("item")

    // 读取最近一条观看记录（没有则 null）。
    suspend fun get(context: Context): ContinueWatchingItem? {
        val raw = context.continueWatchingStore.data.first()[KEY]
        if (raw.isNullOrBlank()) return null
        return runCatching { json.decodeFromString(ContinueWatchingItem.serializer(), raw) }.getOrNull()
    }

    // 记录/覆盖最近一条观看（播放中周期性调用）。
    suspend fun save(
        context: Context,
        title: String,
        cover: String,
        rule: String,
        episodeUrl: String,
        positionMs: Long,
        durationMs: Long
    ) {
        if (title.isBlank() || episodeUrl.isBlank() || positionMs <= 0L) return
        val entry = ContinueWatchingItem(
            title = title,
            cover = cover,
            rule = rule,
            episodeUrl = episodeUrl,
            positionMs = positionMs,
            durationMs = durationMs.coerceAtLeast(0L),
            updatedAt = System.currentTimeMillis()
        )
        context.continueWatchingStore.edit { prefs ->
            prefs[KEY] = json.encodeToString(ContinueWatchingItem.serializer(), entry)
        }
    }

    // 仅修正封面（封面自愈用，不动播放进度等其它字段）。
    suspend fun updateCover(context: Context, title: String, cover: String) {
        if (title.isBlank()) return
        context.continueWatchingStore.edit { prefs ->
            val raw = prefs[KEY]
            val cur = raw?.takeIf { it.isNotBlank() }?.let {
                runCatching { json.decodeFromString(ContinueWatchingItem.serializer(), it) }.getOrNull()
            } ?: return@edit
            if (cur.title != title) return@edit
            prefs[KEY] = json.encodeToString(
                ContinueWatchingItem.serializer(), cur.copy(cover = cover)
            )
        }
    }

    // 看完/手动清除。
    suspend fun clear(context: Context) {
        context.continueWatchingStore.edit { it.remove(KEY) }
    }
}
