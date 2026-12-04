package com.duck.acg.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

// 播放进度记忆：按「集 URL」记录上次看到的位置（毫秒）。
// 下次打开同一集时自动 seek 到该位置，无需手动拖进度条。
private val Context.playbackProgressStore: DataStore<Preferences> by preferencesDataStore(name = "playback_progress")

object PlaybackProgressStore {

    // 读取某一集的上次播放位置（ms），无记录返回 0。
    fun get(context: Context, episodeUrl: String): Flow<Long> {
        val key = longPreferencesKey("pos_${episodeUrl.hashCode()}")
        return context.playbackProgressStore.data.map { prefs -> prefs[key] ?: 0L }
    }

    // 保存某一集的播放位置（ms）。
    suspend fun save(context: Context, episodeUrl: String, positionMs: Long) {
        if (episodeUrl.isBlank() || positionMs < 0L) return
        val key = longPreferencesKey("pos_${episodeUrl.hashCode()}")
        context.playbackProgressStore.edit { prefs -> prefs[key] = positionMs }
    }

    // 清除某一集的进度。
    suspend fun clear(context: Context, episodeUrl: String) {
        val key = longPreferencesKey("pos_${episodeUrl.hashCode()}")
        context.playbackProgressStore.edit { it.remove(key) }
    }
}
