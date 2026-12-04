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

// 一条番剧收藏记录。
//
// 收藏页改造的配套存储。此前收藏（Favorite 表）只覆盖资源库条目，
// 而影视主场景里的「番剧」并不是资源库条目，播放页星标只写追番不写收藏，
// 收藏页因此常年「暂无收藏」。
//
// @param key       去重主键 = [FollowedAnimeStore.keyOf] 归一化后的剧名，
// 与追番列表共用同一把归一化钥匙，保证「第5集 / 第6集」是同一部。
// @param title     展示用标题。
// @param cover     封面 URL，收藏页卡片直接复用。
// @param url       播放会话起始地址（AnimePlaySession.startUrl），点卡片续播用。
// @param rule      来源规则名（如 ZEY4K），续播时传给播放会话。
// @param createdAt 加入收藏的时间。
@Serializable
data class AnimeFavorite(
    val key: String,
    val title: String,
    val cover: String = "",
    val url: String = "",
    val rule: String = "",
    val createdAt: Long = 0L
)

// 番剧收藏存储（独立 DataStore 文件，不与主仓库混存）。
//
// 与 [FollowedAnimeStore] 同构：整表 JSON 存单个 key，上限 300。
// 刻意不做账号同步 —— 追番同步走 SyncManager.pushFollowed，
// 收藏目前只是本地书签，等后续有需要再接云端。
private val Context.animeFavoriteStore: DataStore<Preferences> by preferencesDataStore(name = "anime_favorite")

object AnimeFavoriteStore {

    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(AnimeFavorite.serializer())
    private val KEY = stringPreferencesKey("list")
    private const val MAX = 300

    // 收藏列表流：最新收藏的在前。
    fun flow(context: Context): Flow<List<AnimeFavorite>> =
        context.animeFavoriteStore.data.map { prefs -> decode(prefs[KEY]) }

    // 是否已收藏（按标题归一化判断）。
    suspend fun contains(context: Context, title: String): Boolean {
        val key = FollowedAnimeStore.keyOf(title)
        if (key.isBlank()) return false
        return all(context).any { it.key == key }
    }

    // 一次性读取。
    suspend fun all(context: Context): List<AnimeFavorite> =
        context.animeFavoriteStore.data.first().let { decode(it[KEY]) }

    // 加入收藏（已存在则更新封面/URL/规则，不动 createdAt）。
    // 与 [FollowedAnimeStore.upsert] 一起在播放页星标处成对调用。
    suspend fun upsert(
        context: Context,
        title: String,
        cover: String = "",
        url: String = "",
        rule: String = "",
        now: Long = System.currentTimeMillis()
    ) {
        val key = FollowedAnimeStore.keyOf(title)
        if (key.isBlank()) return
        context.animeFavoriteStore.edit { prefs ->
            val current = decode(prefs[KEY])
            val old = current.firstOrNull { it.key == key }
            val entry = AnimeFavorite(
                key = key,
                title = title.trim().ifBlank { old?.title.orEmpty() },
                cover = cover.ifBlank { old?.cover.orEmpty() },
                url = url.ifBlank { old?.url.orEmpty() },
                rule = rule.ifBlank { old?.rule.orEmpty() },
                createdAt = old?.createdAt ?: now
            )
            val next = (listOf(entry) + current.filter { it.key != key }).take(MAX)
            prefs[KEY] = json.encodeToString(serializer, next)
        }
    }

    // 取消收藏（按标题归一化）。
    suspend fun remove(context: Context, title: String) {
        removeByKey(context, FollowedAnimeStore.keyOf(title))
    }

    // 按 key 取消（列表页长按删除用，避免二次归一化算出不同的键）。
    suspend fun removeByKey(context: Context, key: String) {
        if (key.isBlank()) return
        context.animeFavoriteStore.edit { prefs ->
            val next = decode(prefs[KEY]).filter { it.key != key }
            prefs[KEY] = json.encodeToString(serializer, next)
        }
    }

    private fun decode(raw: String?): List<AnimeFavorite> =
        if (raw.isNullOrBlank()) emptyList()
        else runCatching { json.decodeFromString(serializer, raw) }.getOrDefault(emptyList())
}
