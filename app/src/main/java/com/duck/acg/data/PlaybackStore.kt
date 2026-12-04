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

// 单条播放记录。
//
// @param path      媒体文件的绝对路径（作为唯一键，同一文件重复播放只留最新一条）
// @param title     展示用标题（通常是文件名）
// @param positionMs 上次退出时的播放位置
// @param durationMs 总时长；未知时为 0，此时不参与「接近结尾」判定
// @param updatedAt  最后播放时间戳，用于排序与清理
@Serializable
data class PlaybackRecord(
    val path: String,
    val title: String,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val updatedAt: Long = 0L
)

// 播放进度记忆（独立 DataStore 文件，不与主仓库混存）。
//
// 设计取舍：
// - 用文件路径而非 uri 作键。下载下来的文件路径稳定，且 App 重装后路径基本一致；
// 而 content:// uri 会因为授权变化而失效。
// - 列表整体序列化成一条 JSON 存在单个 key 里，而不是每个文件一个 key。
// 播放记录天然需要「最近播放」列表，整体存读一次 IO 就够，避免 N 个 key 的碎片化。
// - 上限 200 条，超出按 updatedAt 淘汰最旧的。
private val Context.playbackStore: DataStore<Preferences> by preferencesDataStore(name = "playback_history")

object PlaybackStore {

    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(PlaybackRecord.serializer())
    private val KEY = stringPreferencesKey("records")
    private const val MAX = 200

    // 播放历史流：最近播放的在前。
    fun flow(context: Context): Flow<List<PlaybackRecord>> =
        context.playbackStore.data.map { prefs -> decode(prefs[KEY]) }

    // 读取单条记录（供播放页在初始化时使用）。
    suspend fun recordOf(context: Context, path: String): PlaybackRecord? =
        context.playbackStore.data.first().let { prefs ->
            decode(prefs[KEY]).firstOrNull { it.path == path }
        }

    // 读取某个文件的播放进度；返回 0 表示从头播放。
    suspend fun positionOf(context: Context, path: String): Long =
        recordOf(context, path)?.positionMs ?: 0L

    // 写入/更新播放进度。
    // 位置小于 3 秒的视为「刚开始看」，直接不记录，避免历史里堆一堆 0 秒记录。
    suspend fun save(
        context: Context,
        path: String,
        title: String,
        positionMs: Long,
        durationMs: Long,
        now: Long = System.currentTimeMillis()
    ) {
        if (positionMs < 3_000L) {
            // 刚开始看：清掉旧记录即可（可能是重看）
            remove(context, path)
            return
        }
        context.playbackStore.edit { prefs ->
            val current = decode(prefs[KEY]).filter { it.path != path }
            val entry = PlaybackRecord(
                path = path,
                title = title,
                positionMs = positionMs,
                durationMs = durationMs,
                updatedAt = now
            )
            val next = (listOf(entry) + current).take(MAX)
            prefs[KEY] = json.encodeToString(serializer, next)
        }
    }

    // 删除某个文件的播放记录（文件被删除时调用）。
    suspend fun remove(context: Context, path: String) {
        context.playbackStore.edit { prefs ->
            val next = decode(prefs[KEY]).filter { it.path != path }
            prefs[KEY] = json.encodeToString(serializer, next)
        }
    }

    // 清空全部播放记录。
    suspend fun clear(context: Context) {
        context.playbackStore.edit { it.remove(KEY) }
    }

    // 判断是否应该询问「继续播放」。
    // 规则：有进度、进度超过 5 秒、且距离结尾还有 10 秒以上。
    // 最后一条很关键 —— 已经快看完的片子再问「继续播放」很烦人。
    fun shouldResume(rec: PlaybackRecord?): Boolean {
        rec ?: return false
        if (rec.positionMs < 5_000L) return false
        if (rec.durationMs > 0 && rec.positionMs > rec.durationMs - 10_000L) return false
        return true
    }

    private fun decode(raw: String?): List<PlaybackRecord> =
        if (raw.isNullOrBlank()) {
            emptyList()
        } else {
            runCatching { json.decodeFromString(serializer, raw) }.getOrDefault(emptyList())
        }
}
