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

// 一条追番记录。
//
// @param key             去重主键 = [SkipMarkerStore.showKeyOf] 归一化后的剧名。
// 刻意用剧名而不是 URL：DM84 换线路/换源后 URL 会变，
// 但「这是不是同一部番」是内容属性，和 URL 无关。
// @param title           展示用标题（取搜索命中的标题，可能与用户输入的略有出入）。
// @param cover           封面 URL，列表页直接复用。
// @param url             DM84 详情页地址，检查更新时给 [KazumiEngine.chapters] 用。
// @param lastEpisode     上次已知的最新集号。0 表示还没检查过 ——
// 首轮检查只记录、不报警（否则刚追番就会被推一屏旧集）。
// @param lastEpisodeName 最新一集的名称（如「第12话」），用于通知文案。
// @param notifiedEpisode 已经通知过的最高集号 —— 持久化去重水位线。
// 通知只在 `最新集号 > notifiedEpisode` 时发出；
// 发完立刻把水位线抬到该集号。这样即使站点数据抖动
// （同一部番这轮报第 12 集、下轮又报回第 13 集）也不会
// 反复提醒同一集 —— 修用户反馈的"一斩苍穹都提示几十次了"。
// @param followedAt      加入追番的时间。
// @param checkedAt       最后一次检查时间，列表页展示「x 分钟前检查」。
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

// 追番列表存储（独立 DataStore 文件，不与主仓库混存）。
//
// 整张表序列化成一段 JSON 放在单个 key 里 —— 追番量级很小（上限 300），
// 一次读写整表比拆字段更简单，也天然避免半写状态。
private val Context.followedStore: DataStore<Preferences> by preferencesDataStore(name = "followed_anime")

object FollowedAnimeStore {

    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(FollowedAnime.serializer())
    private val KEY = stringPreferencesKey("list")
    private const val MAX = 300

    // 追番列表流：最新追的在前。
    fun flow(context: Context): Flow<List<FollowedAnime>> =
        context.followedStore.data.map { prefs -> decode(prefs[KEY]) }

    // 一次性读取（检查器/Worker 用，不走 Flow）。
    suspend fun all(context: Context): List<FollowedAnime> =
        context.followedStore.data.first().let { decode(it[KEY]) }

    // 同步用别名。
    suspend fun getAll(context: Context): List<FollowedAnime> = all(context)

    // 用服务器数据覆盖本地追番列表（同步拉取用）。
    //
    // 保留本地更高的"已通知水位线"：
    // 服务端数据里没有 notifiedEpisode 字段（旧客户端上传的更是完全没有），
    // 若直接覆盖就会被清成 0 → 下一次检查把已经提醒过的集再报一遍
    // （用户反馈的"提示了几十次"里有一部分就是这么来的）。
    // 所以这里按 key 取本地/服务端的 max，水位线只升不降。
    // 同样取 max，避免服务端的旧进度把本地倒退回去。
    suspend fun replaceAll(context: Context, list: List<FollowedAnime>) {
        context.followedStore.edit { prefs ->
            val local = decode(prefs[KEY]).associateBy { it.key }
            val merged = list.take(MAX).map { remote ->
                val mine = local[remote.key] ?: return@map remote
                remote.copy(
                    lastEpisode = maxOf(remote.lastEpisode, mine.lastEpisode),
                    lastEpisodeName = if (remote.lastEpisode >= mine.lastEpisode) {
                        remote.lastEpisodeName
                    } else {
                        mine.lastEpisodeName
                    },
                    notifiedEpisode = maxOf(remote.notifiedEpisode, mine.notifiedEpisode),
                    checkedAt = maxOf(remote.checkedAt, mine.checkedAt)
                )
            }
            prefs[KEY] = json.encodeToString(serializer, merged)
        }
    }

    // 是否已追。
    suspend fun contains(context: Context, title: String): Boolean {
        val key = keyOf(title)
        if (key.isBlank()) return false
        return all(context).any { it.key == key }
    }

    // 加入追番（已存在则更新封面/URL，不动 lastEpisode）。
    //
    // 已存在时保留原 [FollowedAnime.lastEpisode]：用户可能已经看过第 5 集，
    // 重新点一次星不该把进度清空、导致下一次检查把 1~5 集全当新集推一遍。
    suspend fun upsert(
        context: Context,
        title: String,
        cover: String = "",
        url: String = "",
        now: Long = System.currentTimeMillis()
    ) {
        val key = keyOf(title)
        if (key.isBlank()) return
        context.followedStore.edit { prefs ->
            val current = decode(prefs[KEY])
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
            prefs[KEY] = json.encodeToString(serializer, next)
        }
        SyncManager.pushFollowed(context)
    }

    // 取消追番。
    suspend fun remove(context: Context, title: String) {
        val key = keyOf(title)
        if (key.isBlank()) return
        context.followedStore.edit { prefs ->
            val next = decode(prefs[KEY]).filter { it.key != key }
            prefs[KEY] = json.encodeToString(serializer, next)
        }
        SyncManager.pushFollowed(context)
    }

    // 按 key 取消（列表页长按删除用，避免二次归一化算出不同的键）。
    suspend fun removeByKey(context: Context, key: String) {
        if (key.isBlank()) return
        context.followedStore.edit { prefs ->
            val next = decode(prefs[KEY]).filter { it.key != key }
            prefs[KEY] = json.encodeToString(serializer, next)
        }
        SyncManager.pushFollowed(context)
    }

    // 检查器回写最新集号。
    //
    // 只更新集号/集名/检查时间，其它字段原样保留；
    // 记录已被用户删掉（key 不存在）时什么都不做 —— 这是正常的竞态
    // （检查在跑的过程中用户取消了追番），不是错误。
    suspend fun updateEpisode(
        context: Context,
        key: String,
        episode: Int,
        episodeName: String,
        cover: String = "",
        url: String = "",
        // 要一起写入的"已通知水位线"。默认 null = 不动水位线。
        // 通知发出后由调用方传新集号，把水位线抬上去。
        notifiedEpisode: Int? = null,
        now: Long = System.currentTimeMillis()
    ) {
        if (key.isBlank()) return
        context.followedStore.edit { prefs ->
            val current = decode(prefs[KEY])
            if (current.none { it.key == key }) return@edit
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
            prefs[KEY] = json.encodeToString(serializer, next)
        }
    }

    // 抬高"已通知水位线"。
    //
    // 通知发出后调用。用 `max` 而不是直接赋值：并发/乱序时水位线只能上升、
    // 绝不能下降 —— 下降就意味着已经把报过的集又变回"没报过"，重复提醒又来了。
    suspend fun markNotified(context: Context, key: String, episode: Int) {
        if (key.isBlank() || episode <= 0) return
        context.followedStore.edit { prefs ->
            val current = decode(prefs[KEY])
            val next = current.map {
                if (it.key != key) it
                else it.copy(notifiedEpisode = maxOf(it.notifiedEpisode, episode))
            }
            prefs[KEY] = json.encodeToString(serializer, next)
        }
    }

    // 只更新检查时间（本轮没查到新集时也要记，否则列表页「上次检查」永远是空的）。
    suspend fun touchChecked(
        context: Context,
        keys: List<String>,
        now: Long = System.currentTimeMillis()
    ) {
        if (keys.isEmpty()) return
        val set = keys.toSet()
        context.followedStore.edit { prefs ->
            val current = decode(prefs[KEY])
            val next = current.map { if (it.key in set) it.copy(checkedAt = now) else it }
            prefs[KEY] = json.encodeToString(serializer, next)
        }
    }

    // 统一走 [SkipMarkerStore.showKeyOf]，保证与播放器的剧名归一化规则完全一致。
    fun keyOf(title: String): String = SkipMarkerStore.showKeyOf(title)

    private fun decode(raw: String?): List<FollowedAnime> =
        if (raw.isNullOrBlank()) {
            emptyList()
        } else {
            runCatching { json.decodeFromString(serializer, raw) }.getOrDefault(emptyList())
        }
}
