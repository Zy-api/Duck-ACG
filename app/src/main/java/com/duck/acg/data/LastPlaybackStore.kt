package com.duck.acg.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first

// 续播会话：记住「上次在看哪部片、哪个源、第几集、播放到哪」。
//
// 用户诉求（2026-10-24）：
// 1. 「上次播放到第几集，下次打开就是第几集」
// 2. 「退出播放页面再回来不要重新加载，都加载过了，直接续播」
// 3. 「切集秒切无延迟」
//
// 与 PlaybackProgressStore 的分工：
// - PlaybackProgressStore：按集 URL 记位置（seek 用，已有）
// - 本 Store：记「片 + 源 + 集 + 直链」的整会话，让重进页面时
// 能跳过「取剧集 + 解析直链」全链路，直接拿缓存直链起播 + seek
private val Context.lastPlaybackStore: DataStore<Preferences> by preferencesDataStore(name = "last_playback")

data class LastPlayback(
    val title: String,
    val ruleName: String,
    val epName: String,
    val epUrl: String,
    val directUrl: String,
    val referer: String,
    val positionMs: Long,
    val savedAt: Long,
    // 续播兜底第几集（1 起）。换线路后 epUrl 会变，靠它仍能定位到同一集。
    val epIndex: Int = 0
) {
    // 直链缓存是否还有效：20 分钟。
    // 对齐预解析缓存 TTL；MP4 签名链本身有效期 30~60 分钟，
    // 取 20 分钟是保守值（链失效时起播失败会自动回退正常解析）。
    fun directFresh(): Boolean =
        directUrl.isNotBlank() && System.currentTimeMillis() - savedAt < 20 * 60_000L
}

object LastPlaybackStore {

    private val K_TITLE = stringPreferencesKey("title")
    private val K_RULE = stringPreferencesKey("rule")
    private val K_EP_NAME = stringPreferencesKey("ep_name")
    private val K_EP_URL = stringPreferencesKey("ep_url")
    private val K_DIRECT = stringPreferencesKey("direct")
    private val K_REFERER = stringPreferencesKey("referer")
    private val K_POS = longPreferencesKey("pos")
    private val K_SAVED_AT = longPreferencesKey("saved_at")
    private val K_EP_INDEX = stringPreferencesKey("ep_index")

    // 内存镜像：save 时同步更新，读优先走它。
    //
    // 作用有两点：
    // 1. 播放页的续播恢复（applyResumeSession）不必再挂起等 DataStore
    // 落盘 —— 旧实现里这次挂起就是「选中第N集却播了第一集」的竞态
    // 窗口：读取期间初始 effect 因切源/刷新重跑，两条执行流交错，
    // 续播写下的 selectedEp 被后一轮的「自动选第一集」覆盖。
    // 2. onDispose（同步回调）里也能立刻读到刚保存的记录做比较。
    @Volatile
    private var mem: LastPlayback? = null

    // 同步读取内存镜像（进程内最近一次 save/get 的结果）；没有返回 null。
    fun peek(): LastPlayback? = mem

    // 保存续播会话（title/epUrl 为空的脏数据不存）。
    suspend fun save(context: Context, s: LastPlayback) {
        if (s.title.isBlank() || s.epUrl.isBlank() || s.positionMs < 0L) return
        context.lastPlaybackStore.edit { p ->
            p[K_TITLE] = s.title
            p[K_RULE] = s.ruleName
            p[K_EP_NAME] = s.epName
            p[K_EP_URL] = s.epUrl
            p[K_DIRECT] = s.directUrl
            p[K_REFERER] = s.referer
            p[K_POS] = s.positionMs
            p[K_SAVED_AT] = s.savedAt
            p[K_EP_INDEX] = s.epIndex.toString()
        }
        mem = s
    }

    // 读取续播会话；无记录返回 null。优先走内存镜像，miss 再读 DataStore。
    suspend fun get(context: Context): LastPlayback? {
        mem?.let { return it }
        val p = context.lastPlaybackStore.data.first()
        val title = p[K_TITLE] ?: return null
        val epUrl = p[K_EP_URL] ?: return null
        return LastPlayback(
            title = title,
            ruleName = p[K_RULE].orEmpty(),
            epName = p[K_EP_NAME].orEmpty(),
            epUrl = epUrl,
            directUrl = p[K_DIRECT].orEmpty(),
            referer = p[K_REFERER].orEmpty(),
            positionMs = p[K_POS] ?: 0L,
            savedAt = p[K_SAVED_AT] ?: 0L,
            epIndex = p[K_EP_INDEX]?.toIntOrNull() ?: 0
        ).also { mem = it }
    }

    suspend fun clear(context: Context) {
        context.lastPlaybackStore.edit { it.clear() }
        mem = null
    }
}
