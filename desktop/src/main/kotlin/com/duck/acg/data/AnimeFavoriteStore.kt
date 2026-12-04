package com.duck.acg.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File

/**
 * 一条番剧收藏记录（桌面版，与 Android 版同构）。
 */
@Serializable
data class AnimeFavorite(
    val key: String,
    val title: String,
    val cover: String = "",
    val url: String = "",
    val rule: String = "",
    val createdAt: Long = 0L
)

/**
 * 番剧收藏存储（桌面版）。
 *
 * 与 Android 版的差异：Android 用 DataStore（preferences），桌面版没有
 * DataStore，改为整表 JSON 落盘到 `~/.duck-acg/anime_favorite.json`，
 * 内存里持一份 StateFlow 供 UI 直接 collect —— 读多写少、量级 < 300，
 * 整表读写在桌面端完全够用。
 */
object AnimeFavoriteStore {

    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(AnimeFavorite.serializer())
    private const val MAX = 300

    private val dir: File = File(System.getProperty("user.home"), ".duck-acg").apply { mkdirs() }
    private val file: File = File(dir, "anime_favorite.json")

    private val _flow = MutableStateFlow(load())
    val flow: StateFlow<List<AnimeFavorite>> = _flow.asStateFlow()

    private fun load(): List<AnimeFavorite> {
        if (!file.exists()) return emptyList()
        return runCatching {
            json.decodeFromString(serializer, file.readText())
        }.getOrDefault(emptyList())
    }

    private fun persist(list: List<AnimeFavorite>) {
        _flow.value = list
        runCatching { file.writeText(json.encodeToString(serializer, list)) }
    }

    /** 是否已收藏（按标题归一化判断）。 */
    fun contains(title: String): Boolean {
        val key = keyOf(title)
        if (key.isBlank()) return false
        return _flow.value.any { it.key == key }
    }

    /** 一次性读取。 */
    fun all(): List<AnimeFavorite> = _flow.value

    /**
     * 加入收藏（已存在则更新封面/URL/规则，不动 createdAt）。
     */
    fun upsert(
        title: String,
        cover: String = "",
        url: String = "",
        rule: String = "",
        now: Long = System.currentTimeMillis()
    ) {
        val key = keyOf(title)
        if (key.isBlank()) return
        val current = _flow.value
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
        persist(next)
    }

    /** 取消收藏（按标题归一化）。 */
    fun remove(title: String) = removeByKey(keyOf(title))

    /** 按 key 取消（列表页长按删除用，避免二次归一化算出不同的键）。 */
    fun removeByKey(key: String) {
        if (key.isBlank()) return
        persist(_flow.value.filter { it.key != key })
    }

    /** 剧名归一化：与追番列表共用同一把钥匙，保证「第5集 / 第6集」是同一部。 */
    fun keyOf(title: String): String {
        var t = title.trim().lowercase()
        // 去季度/集数后缀
        t = t.replace(Regex("第\\s*[0-9一二三四五六七八九十]+\\s*[季部话集]"), "")
        t = t.replace(Regex("[\\s\\-_·・.，,。:：!！?？()（）\\[\\]【】]"), "")
        return t
    }
}
