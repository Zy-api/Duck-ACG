package com.duck.acg.data

import android.content.Context
import com.duck.acg.data.kazumi.KazumiEngine
import com.duck.acg.data.kazumi.KazumiRules
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

// 追番更新检查器。
//
// ## 判定「更新了」的口径
// 用 DM84 的详情页 → 剧集列表 → 所有线路拍平取最大集号，与上次记录的
// [FollowedAnime.lastEpisode] 比较。比记录大就是有新集。
//
// 为什么用最大集号而不是「总集数」：番剧是逐周更新的，站点的剧集列表
// 只列已播出的集，所以「列表里最大的那个集号」就等于「更新到第几集」。
//
// ## 首次检查不报警
// [FollowedAnime.lastEpisode] == 0 表示这条追番还没被检查过。此时只把当前
// 集号记录下来、不发通知 —— 否则用户刚点下星标，下一刻就被推一屏
// 「更新至第 12 集」（其实是他追之前就有的集），体验非常糟。
//
// ## 容错
// 单条检查失败（搜索无结果 / 站点超时 / 网络抖动）静默跳过，不影响其余条目，
// 也不会把 [FollowedAnime.lastEpisode] 改成 0 —— 失败和「没有新集」必须区分开，
// 否则一次网络抖动就会让下一轮把所有集重新报一遍。
object AnimeUpdateChecker {

    // 单条检查的超时（搜索 25s + 详情 30s 各自有超时，这里再兜一层总限）。
    private const val PER_ITEM_TIMEOUT_MS = 60_000L

    // 全量检查的总超时封顶，避免后台任务被几十条追番拖到系统掐断。
    private const val TOTAL_TIMEOUT_MS = 180_000L

    // 条目之间的间隔，轻量限速，避免被 DM84 判定为爬虫。
    private const val THROTTLE_MS = 800L

    // 进程级互斥 + 节流 —— 修"已经通知了又提示我"。
    //
    // 检查有 5 个入口：启动检查（AppViewModel）、后台 Worker（每 6 小时）、
    // 进追番页自动刷新、下拉刷新。它们可能并发跑：
    // 启动检查刚把《xxx》判为"有新集"并发出通知，页面自动刷新几乎同时
    // 也把同一集判为"有新集"，用户就在短时间内收到两次提醒。
    //
    // 现在用 Mutex 保证同一时刻只有一轮检查在跑；且两轮开始间隔不足
    // 120 秒时，后到的直接返回空（上一轮刚查完、结果已回写，重复跑
    // 不会再发现新集，只会浪费网络并制造重复提示的竞态窗口）。
    private val mutex = Mutex()
    @Volatile private var lastRunAt = 0L
    private const val MIN_RUN_INTERVAL_MS = 120_000L

    // 检查全部追番。
    //
    // @return 有新集的条目（已带上新的 [FollowedAnime.lastEpisode] / [FollowedAnime.lastEpisodeName]）。
    // 没有新集、全部失败、或距上轮检查不足 120 秒被节流时返回空列表。
    suspend fun checkAll(context: Context): List<FollowedAnime> = withContext(Dispatchers.IO) {
        val result = mutex.withLock {
            val now = System.currentTimeMillis()
            if (now - lastRunAt < MIN_RUN_INTERVAL_MS) return@withLock emptyList()
            lastRunAt = now
            checkAllLocked(context)
        }
        // 双重保险：本轮判定为"有新集"的条目，在返回给调用方
        // （它要去发通知）之前，再把已通知水位线确认落盘一次。
        // 内部 checkAllLocked 已经写过一次，这里再兜一层 —— 修用户反馈的
        // "一斩苍穹都提示几十次了"：宁可多写一次盘，也不能让同一集反复提醒。
        result.forEach { item ->
            runCatching { FollowedAnimeStore.markNotified(context, item.key, item.lastEpisode) }
        }
        result
    }

    private suspend fun checkAllLocked(context: Context): List<FollowedAnime> = withContext(Dispatchers.IO) {
        val list = runCatching { FollowedAnimeStore.all(context) }.getOrDefault(emptyList())
        if (list.isEmpty()) return@withContext emptyList()

        val rule = KazumiRules.all.firstOrNull { it.name == "ZEY" }
            ?: return@withContext emptyList()

        val updated = ArrayList<FollowedAnime>()
        val untouched = ArrayList<String>()

        withTimeoutOrNull(TOTAL_TIMEOUT_MS) {
            list.forEachIndexed { index, item ->
                if (index > 0) delay(THROTTLE_MS)
                val latest = runCatching { latestEpisode(rule, item) }.getOrNull()
                if (latest == null) {
                    // 查不到：既不算「有新集」也不改动记录，等下一轮再试
                    untouched += item.key
                    return@forEachIndexed
                }
                val (episode, episodeName, cover, url) = latest
                when {
                    // 首次检查：只记当前集号，不发通知，但把水位线也抬到当前集号
                    // —— 否则首次检查留下的 0 水位线会让下一轮把同一集再报一遍。
                    item.lastEpisode <= 0 -> {
                        FollowedAnimeStore.updateEpisode(
                            context = context,
                            key = item.key,
                            episode = episode,
                            episodeName = episodeName,
                            cover = cover,
                            url = url,
                            notifiedEpisode = episode
                        )
                    }
                    // 有新集：判定标准是「比已通知水位线高」而不是
                    // 「比上次记录高」。这是修"重复提示几十次"的关键 ——
                    // 站点数据会抖动（同一部番这轮报第 12 集、下轮报回第 13 集），
                    // 只看 lastEpisode 会让同一集被反复判为新集。
                    // 水位线是单调只增的，报过的集绝不会再报。
                    episode > maxOf(item.lastEpisode, item.notifiedEpisode) -> {
                        // 关键先落盘水位线，再返回给调用方去发通知。
                        // 顺序反了的话：调用方发完通知、还没来得及写水位线，
                        // 下一轮检查正好读进来 → 又判为新集 → 又发一次。
                        FollowedAnimeStore.updateEpisode(
                            context = context,
                            key = item.key,
                            episode = episode,
                            episodeName = episodeName,
                            cover = cover,
                            url = url,
                            notifiedEpisode = episode
                        )
                        updated += item.copy(
                            lastEpisode = episode,
                            lastEpisodeName = episodeName,
                            cover = cover.ifBlank { item.cover },
                            url = url.ifBlank { item.url },
                            notifiedEpisode = episode,
                            checkedAt = System.currentTimeMillis()
                        )
                    }
                    // 没有新集：只刷新检查时间
                    else -> {
                        if (cover.isNotBlank() || url.isNotBlank()) {
                            FollowedAnimeStore.updateEpisode(
                                context = context,
                                key = item.key,
                                episode = item.lastEpisode,
                                episodeName = item.lastEpisodeName,
                                cover = cover,
                                url = url
                            )
                        } else {
                            untouched += item.key
                        }
                    }
                }
            }
        }

        if (untouched.isNotEmpty()) {
            runCatching { FollowedAnimeStore.touchChecked(context, untouched) }
        }
        updated
    }

    // 检查单条，返回 (最新集号, 最新集名, 封面, 详情页URL)；查不到返回 null。
    //
    // 优先用已存的 [FollowedAnime.url] 直接开详情页 —— 省掉一次搜索请求，
    // 也避免「同名不同季」被搜到别的条目上。URL 失效（站点改版/条目被删）时
    // 再退回搜索，并把新 URL 一并带回去让调用方更新。
    private suspend fun latestEpisode(
        rule: com.duck.acg.data.kazumi.KazumiRule,
        item: FollowedAnime
    ): Latest? {
        // 1. 优先直接用存下来的详情页
        if (item.url.isNotBlank()) {
            val roads = runCatching {
                withTimeoutOrNull(PER_ITEM_TIMEOUT_MS) { KazumiEngine.chapters(rule, item.url) }
            }.getOrNull().orEmpty()
            pickLatest(roads)?.let { return it }
        }

        // 2. 详细页没结果 → 用番名重新搜索
        val hit = runCatching {
            withTimeoutOrNull(PER_ITEM_TIMEOUT_MS) { KazumiEngine.bestHit(rule, item.title) }
        }.getOrNull() ?: return null
        if (hit.url.isBlank()) return null

        val roads = runCatching {
            withTimeoutOrNull(PER_ITEM_TIMEOUT_MS) { KazumiEngine.chapters(rule, hit.url) }
        }.getOrNull().orEmpty()
        return pickLatest(roads)?.copy(cover = hit.cover, url = hit.url)
    }

    // 所有线路拍平，取集号最大的那一集。
    private fun pickLatest(
        roads: List<com.duck.acg.data.kazumi.PlayRoad>
    ): Latest? {
        var best: Latest? = null
        for (road in roads) {
            for (ep in road.episodes) {
                val n = KazumiEngine.episodeNumber(ep.name)
                // episodeNumber 解析不出数字时返回 Int.MAX_VALUE（排序用），
                // 这里不能把它当成「第 21 亿集」，必须显式排除。
                if (n <= 0 || n == Int.MAX_VALUE) continue
                if (best == null || n > best.episode) {
                    best = Latest(n, ep.name.trim(), "", "")
                }
            }
        }
        return best
    }

    private data class Latest(
        val episode: Int,
        val episodeName: String,
        val cover: String,
        val url: String
    )
}
