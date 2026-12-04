package com.duck.acg.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File

/**
 * 一条追番记录（桌面版，与 Android 版同构）。
 */
@Serializable
data class FollowedAnime(
    val key: String,
    val title: String,
    val cover: String = "",
    val url: String = "",
    val lastEpisode: Int = 0,
    val lastEpisodeName: String = "",
    val notifiedEpisode: Int = 0,
    val followedAt: Long = 0L,
    val checkedAt: Long = 0L
)

/**
 * 追番列表存储（桌面版）。
 *
 * 整张表序列化成一段 JSON 放在单个文件里 —— 追番量级很小（上限 300），
 * 一次读写整表比拆字段更简单，也天然避免半写状态。
 * 桌面版没有账号同步（SyncManager），去掉了 replaceAll/push 相关逻辑。
 */
object FollowedAnimeStore {

    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(FollowedAnime.serializer())
    private const val MAX = 300

    private val dir: File = File(System.getProperty("user.home"), ".duck-acg").apply { mkdirs() }
    private val file: File = File(dir, "followed_anime.json")

    private val _flow = MutableStateFlow(load())
    val flow: StateFlow<List<FollowedAnime>> = _flow.asStateFlow()

    private fun load(): List<FollowedAnime> {
        if (!file.exists()) return emptyList()
        return runCatching {
            json.decodeFromString(serializer, file.readText())
        }.getOrDefault(emptyList())
    }

    private fun persist(list: List<FollowedAnime>) {
        _flow.value = list
        runCatching { file.writeText(json.encodeToString(serializer, list)) }
    }

    /** 一次性读取。 */
    fun all(): List<FollowedAnime> = _flow.value

    /** 是否已追。 */
    fun contains(title: String): Boolean {
        val key = keyOf(title)
        if (key.isBlank()) return false
        return _flow.value.any { it.key == key }
    }

    /**
     * 加入追番（已存在则更新封面/URL，不动 lastEpisode）。
     *
     * 已存在时保留原 lastEpisode：用户可能已经看过第 5 集，
     * 重新点一次星不该把进度清空。
     */
    fun upsert(
        title: String,
        cover: String = "",
        url: String = "",
        now: Long = System.currentTimeMillis()
    ) {
        val key = keyOf(title)
        if (key.isBlank()) return
        val current = _flow.value
        val old = current.firstOrNull { it.key == key }
        val entry = FollowedAnime(
            key = key,
            title = title.trim().ifBlank { old?.title.orEmpty() },
            cover = cover.ifBlank { old?.cover.orEmpty() },
            url = url.ifBlank { old?.url.orEmpty() },
            lastEpisode = old?.lastEpisode ?: 0,
            lastEpisodeName = old?.lastEpisodeName.orEmpty(),
            notifiedEpisode = old?.notifiedEpisode ?: 0,
            followedAt = old?.followedAt ?: now,
            checkedAt = old?.checkedAt ?: 0L
        )
        val next = (listOf(entry) + current.filter { it.key != key }).take(MAX)
        persist(next)
    }

    /** 取消追番。 */
    fun remove(title: String) {
        val key = keyOf(title)
        if (key.isBlank()) return
        persist(_flow.value.filter { it.key != key })
    }

    /** 按 key 取消（列表页长按删除用，避免二次归一化算出不同的键）。 */
    fun removeByKey(key: String) {
        if (key.isBlank()) return
        persist(_flow.value.filter { it.key != key })
    }

    /**
     * 检查器回写最新集号。
     * 只更新集号/集名/检查时间，其它字段原样保留。
     */
    fun updateEpisode(
        key: String,
        episode: Int,
        episodeName: String,
        cover: String = "",
        url: String = "",
        notifiedEpisode: Int? = null,
        now: Long = System.currentTimeMillis()
    ) {
        if (key.isBlank()) return
        val current = _flow.value
        if (current.none { it.key == key }) return
        val next = current.map {
            if (it.key != key) {
                it
            } else {
                it.copy(
                    lastEpisode = episode,
                    lastEpisodeName = episodeName,
                    cover = cover.ifBlank { it.cover },
                    url = url.ifBlank { it.url },
                    notifiedEpisode = notifiedEpisode ?: it.notifiedEpisode,
                    checkedAt = now
                )
            }
        }
        persist(next)
    }

    /** 抬高"已通知水位线"（只升不降）。 */
    fun markNotified(key: String, episode: Int) {
        if (key.isBlank() || episode <= 0) return
        persist(
            _flow.value.map {
                if (it.key == key) it.copy(notifiedEpisode = maxOf(it.notifiedEpisode, episode)) else it
            }
        )
    }

    /** 只更新检查时间。 */
    fun touchChecked(keys: List<String>, now: Long = System.currentTimeMillis()) {
        if (keys.isEmpty()) return
        val set = keys.toSet()
        persist(_flow.value.map { if (it.key in set) it.copy(checkedAt = now) else it })
    }

    /** 统一归一化规则，与收藏列表共用同一把钥匙。 */
    fun keyOf(title: String): String = AnimeFavoriteStore.keyOf(title)
}
