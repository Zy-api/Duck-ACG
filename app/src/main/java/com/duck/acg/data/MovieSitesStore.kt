package com.duck.acg.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

// 影视页自定义站点（独立 DataStore 文件）。
//
// 性质边界：App 只保存「名称 + 网址」两个字段，点击行为是在内置浏览器打开该网址，
// 不抓取、不解析、不代搜 —— 站点内容由该网站自身展示。
private val Context.movieSitesStore: DataStore<Preferences> by preferencesDataStore(name = "movie_sites")

// 一个自定义站点条目。
@Serializable
data class MovieSite(
    val name: String,
    val url: String
)

object MovieSitesStore {

    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(MovieSite.serializer())
    private val KEY = stringPreferencesKey("sites")
    private const val MAX = 30

    // 出厂预置站点（仅当用户从未改动过列表时展示）。
    private val DEFAULT_SITES = listOf(
        MovieSite(name = "zip0", url = "https://zip0.com/")
    )

    // 站点列表流：存储为空表示用户已清空，不再回填预置。
    fun flow(context: Context): Flow<List<MovieSite>> =
        context.movieSitesStore.data.map { prefs -> decode(prefs[KEY]) }

    // 新增站点：按网址去重，最新添加的在最前，超出上限裁掉尾部。
    suspend fun add(context: Context, name: String, url: String): Boolean {
        val site = MovieSite(
            name = name.trim().ifBlank { hostOf(url.trim()) },
            url = url.trim()
        )
        if (site.url.isBlank()) return false
        context.movieSitesStore.edit { prefs ->
            val current = decode(prefs[KEY])
            val next = (listOf(site) + current.filter { it.url != site.url }).take(MAX)
            prefs[KEY] = json.encodeToString(serializer, next)
        }
        return true
    }

    // 删除一个站点（按网址匹配）。
    suspend fun remove(context: Context, url: String) {
        context.movieSitesStore.edit { prefs ->
            val next = decode(prefs[KEY]).filter { it.url != url }
            prefs[KEY] = json.encodeToString(serializer, next)
        }
    }

    private fun decode(raw: String?): List<MovieSite> =
        when {
            raw.isNullOrBlank() -> DEFAULT_SITES // 从未存储 → 预置
            else -> runCatching { json.decodeFromString(serializer, raw) }.getOrDefault(emptyList())
        }

    // 从网址里取个默认名：zip0.com → zip0。
    private fun hostOf(url: String): String =
        runCatching { java.net.URI(url).host }.getOrNull()
            ?.removePrefix("www.")
            ?.substringBefore('.')
            ?.ifBlank { url.take(12) }
            ?: url.take(12)
}
