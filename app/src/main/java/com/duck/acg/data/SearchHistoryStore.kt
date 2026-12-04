package com.duck.acg.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

// 内置浏览器搜索历史（独立 DataStore 文件，不与主仓库混存）。
// 记录浏览器里提交过的搜索词/网址，最新在前、自动去重、上限 20 条。
private val Context.searchHistoryStore: DataStore<Preferences> by preferencesDataStore(name = "search_history")

object SearchHistoryStore {

    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(String.serializer())
    private val KEY = stringPreferencesKey("queries")
    private const val MAX = 20

    // 历史记录流：最新在前。
    fun flow(context: Context): Flow<List<String>> =
        context.searchHistoryStore.data.map { prefs ->
            decode(prefs[KEY])
        }

    // 追加一条记录：去重后插到最前，超出上限裁掉尾部。
    suspend fun add(context: Context, query: String) {
        val q = query.trim()
        if (q.isEmpty()) return
        context.searchHistoryStore.edit { prefs ->
            val current = decode(prefs[KEY])
            val next = (listOf(q) + current.filter { it != q }).take(MAX)
            prefs[KEY] = json.encodeToString(serializer, next)
        }
    }

    // 删除单条记录。
    suspend fun removeOne(context: Context, query: String) {
        context.searchHistoryStore.edit { prefs ->
            prefs[KEY] = json.encodeToString(serializer, decode(prefs[KEY]).filter { it != query })
        }
    }

    // 清空全部历史。
    suspend fun clear(context: Context) {
        context.searchHistoryStore.edit { it.remove(KEY) }
    }

    private fun decode(raw: String?): List<String> =
        if (raw.isNullOrBlank()) {
            emptyList()
        } else {
            runCatching { json.decodeFromString(serializer, raw) }.getOrDefault(emptyList())
        }
}
