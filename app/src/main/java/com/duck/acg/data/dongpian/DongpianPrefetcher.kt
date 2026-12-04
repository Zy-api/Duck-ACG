package com.duck.acg.data.dongpian

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

// 电影/电视剧（dongpian）全目录剧集预加载器。
//
// 用户诉求：打开 app 就把整个目录的剧集都拉好，进播放页不用等加载。
//
// 做法分两步：
// 1. 翻页把 movie / series 两个类目的所有分页翻完，收集全部
// variantId（卡片 ID）。站点是 `browse(kind, page, limit)` 分页接口，
// 每页返回的 cards 数 < limit 即认为最后一页。
// 2. 拉集数对每个 variantId 调 `episodes(id)`，把结果连同「实际可用
// 线路标签」一起塞进缓存。播放页 `AnimePlayScreen` 直接命中缓存，
// 连 `resolveLines` 那一次探测都能省掉。
//
// 并发与限速（关键取舍）：
// 目录整体上千部，若全速并发会对站点发起上千次请求 —— 轻则被限流、
// 重则封 IP，App 自身也会因为线程/连接池打满而卡顿。所以：
// - 用 Semaphore 把并发压在 [CONCURRENCY]（3 路），稳但慢；
// - 放在独立 IO 作用域（SupervisorJob），不随任何界面销毁，
// 启动后一直在后台跑，用户感知不到；
// - 已缓存 / 正在拉取的 ID 直接跳过，重复触发（切 Tab 回来）
// 不会重复请求。
//
// 缓存生命周期：纯内存，进程退出即失效。这与 KazumiEngine.chapterCache
// 的取舍一致 —— 剧集数据随更新变化，落盘反而容易拿到过期集数。
object DongpianPrefetcher {

    // 预加载并发路数。3→2：souju6 风控比 dongpian 严，压低并发。
    private const val CONCURRENCY = 2

    // 单类目翻页上限。100→3：原「整个目录上千部全拉」会打出
    // 数千个请求，高度疑似触发 souju6 风控限流用户 IP —— 表现为
    // 「浏览正常，一到解析就全部失败」。改为只预载前 3 页（72 部热门），
    // 用户点开的片子由 prefetchOne 插队拉取，体验基本无损。
    private const val MAX_PAGES = 3

    // 分页拉目录时每页条数。与 MovieScreen 目录首屏保持同一口径。
    private const val PAGE_SIZE = 24

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    // 一次预加载任务的完整结果（供播放页直接使用）。
    data class Cached(
        val episodes: List<DongpianEpisode>,
        val availableLabels: List<String>
    )

    // key = variantId，value = 该片的集数 + 可用线路标签
    private val cache = ConcurrentHashMap<String, Cached>()

    // 正在拉取的 variantId，避免重复请求
    private val inflight = ConcurrentHashMap.newKeySet<String>()

    // 是否已经启动过一次全量预加载（避免每次重组都重跑翻页）
    private val started = AtomicBoolean(false)

    // 播放优先播放视频期间暂停预载，避免后台请求与视频分片抢带宽。
    // 与 KazumiEngine.setPlaybackActive 同一套语义：暂停而不丢任务，
    // 播放结束后排队中的预载会自动继续。
    @Volatile
    private var playbackActive: Boolean = false

    fun setPlaybackActive(active: Boolean) {
        playbackActive = active
    }

    private suspend fun awaitPlaybackIdle() {
        while (playbackActive) delay(500)
    }

    // 已完成条目数 / 已知总数，供调试与「已加载 N/M」展示（暂未上屏）
    @Volatile
    var doneCount: Int = 0
        private set
    @Volatile
    var totalCount: Int = 0
        private set

    // 播放页取缓存：命中返回 Cached，未命中（还没拉到）返回 null。
    fun cached(variantId: String): Cached? = cache[variantId.trim()]

    // 失效某部的缓存，并立刻重拉一次。
    // 供「播放页下拉刷新」使用 —— 否则下拉后会直接命中旧缓存，看不出刷新效果。
    fun invalidate(variantId: String) {
        val id = variantId.trim()
        if (id.isBlank()) return
        cache.remove(id)
        prefetchOne(id)
    }

    // 单部影片的优先预加载：用户点开某部片子但缓存还没轮到它时调用，
    // 插队把它拉出来，尽量缩短这次等待。
    fun prefetchOne(variantId: String) {
        val id = variantId.trim()
        if (id.isBlank()) return
        if (cache.containsKey(id) || !inflight.add(id)) return
        scope.launch { fetchInto(id) }
    }

    // 全量预加载：翻完 movie / series 所有分页，再逐部拉集数。
    // 幂等 —— 重复调用只有第一次真正执行。
    fun prefetchAll() {
        if (!started.compareAndSet(false, true)) return
        scope.launch {
            val ids = ArrayList<String>(1024)
            for (kind in listOf("movie", "series")) {
                ids += collectAllIds(kind)
            }
            val unique = ids.filter { it.isNotBlank() }.distinct()
            totalCount = unique.size
            val sem = Semaphore(CONCURRENCY)
            for (id in unique) {
                launch {
                    sem.withPermit { fetchInto(id) }
                }
            }
        }
    }

    // 翻完某类目的所有分页，返回全部 variantId。
    private suspend fun collectAllIds(kind: String): List<String> {
        val out = ArrayList<String>(512)
        var page = 1
        while (page <= MAX_PAGES) {
            awaitPlaybackIdle()
            val cards = runCatching {
                DongpianEngine.browse(kind, page = page, limit = PAGE_SIZE)
            }.getOrDefault(emptyList())
            if (cards.isEmpty()) break
            out += cards.map { it.id }
            // 不足一页 = 最后一页，收工
            if (cards.size < PAGE_SIZE) break
            page++
        }
        return out
    }

    // 拉一部片子的集数 + 可用线路，写入缓存。
    private suspend fun fetchInto(variantId: String) {
        try {
            awaitPlaybackIdle()
            val eps = runCatching { DongpianEngine.episodes(variantId) }
                .getOrDefault(emptyList())
            if (eps.isEmpty()) return
            // 探第 1 集实际提供的线路（电影常带「· 普通话」后缀，且可能不提供
            // 全部目标线路）。失败就留空 —— 播放页拿到空列表会自己再探一次。
            // 请求间加 250ms 间隔：预加载整体限速，进一步避风控。
            val labels = runCatching {
                delay(250)
                DongpianEngine.resolveLines(eps.first().token).map { it.label }
            }.getOrDefault(emptyList())
            cache[variantId] = Cached(eps, labels)
            doneCount++
        } finally {
            inflight.remove(variantId)
        }
    }
}
