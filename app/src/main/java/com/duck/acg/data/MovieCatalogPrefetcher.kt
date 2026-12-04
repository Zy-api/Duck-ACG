package com.duck.acg.data

import com.duck.acg.data.dongpian.DongpianEngine
import com.duck.acg.data.kazumi.BrowseSession
import com.duck.acg.data.kazumi.KazumiEngine
import com.duck.acg.data.kazumi.KazumiRules
import com.duck.acg.ui.screens.CAROUSEL
import com.duck.acg.ui.screens.CAROUSEL_DP_ALIAS
import com.duck.acg.ui.screens.CN_ANIME_24
import com.duck.acg.ui.screens.HOT_BOARD
import com.duck.acg.ui.screens.JIANLAI_DP_TITLE
import com.duck.acg.ui.screens.JIANLAI_PICK
import com.duck.acg.ui.screens.RECENT_JP
import com.duck.acg.ui.screens.TODAY_PICK
import com.duck.acg.ui.screens.matchDpCard
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicBoolean

// 「动漫 / 电影 / 电视剧」三个页签的目录预加载。
//
// ## 解决什么问题
// 用户原话：「我到动漫 电影 电视剧页面，为啥还加载，一打开软件就加载好那些不就行了吗」。
//
// 旧行为：三个页签都是首次点进去才开始拉目录（`LaunchedEffect(tab)`），
// 于是每次第一次点都要看一遍加载动画。而且从播放页退回来、页面重建时，
// 页内的 `remember` 状态还会丢，又要重来一遍。
//
// ## 做法
// 在 `Application.onCreate` 就并行发起三件事，结果直接写进会话级的
// ，`MovieScreen` 首次进入时直接命中，不再显示加载态：
// 1. 番剧主页目录（ZEY/dmbus）—— 与 MovieScreen 的 loadCatalog 共用磁盘缓存；
// 2. 电影目录（dongpian `kind=movie`）；
// 3. 电视剧目录（dongpian `kind=series`）。
//
// ## 注意
// - 整个流程跑在独立 IO 作用域，不阻塞启动，失败静默（页面自己会兜底重拉）；
// - 每一步都有超时，避免网络挂起把预加载任务永久占住；
// - 用 [AtomicBoolean] 保证幂等：切 Tab / 重建 Activity 不会重复翻页。
object MovieCatalogPrefetcher {

    private val started = AtomicBoolean(false)

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    // 幂等入口：重复调用只有第一次真正执行。
    fun prefetchAll() {
        if (!started.compareAndSet(false, true)) return
        scope.launch {
            // 四件事互不依赖，并行发起。
            // anime：dongpian 动漫热门目录 —— 首页精选封面「目录直配」的数据源，
            // 与排行榜页同一条秒出路径。放在启动阶段，进首页时基本已就绪。
            val anime = async { prefetchAnimeCatalog() }
            val movie = async { prefetchDongpian("movie") }
            val series = async { prefetchDongpian("series") }
            val animeDp = async { prefetchDongpian("anime") }
            runCatching { anime.await() }
            runCatching { movie.await() }
            runCatching { series.await() }
            runCatching { animeDp.await() }
        }
    }

    // 番剧主页目录（写入 BrowseSession.catalog）。
    private suspend fun prefetchAnimeCatalog() {
        val list = runCatching {
            withTimeoutOrNull(20_000) { KazumiEngine.loadCatalog() }.orEmpty()
        }.getOrDefault(emptyList())
        if (list.isNotEmpty()) BrowseSession.catalog = list
    }

    // dongpian 目录（movie / series）。
    //
    // 成功时同时写 `movieCatalog` / `seriesCatalog` 和 `loadedKinds` ——
    // 后者是 MovieScreen 里「这个分类已经加载过」的标记，提前打上，
    // 用户第一次点进该 Tab 时就不会再触发一次加载。
    //
    // 目录到手后，立刻从这两份列表里给「推荐页」的轮播 / 今日推荐
    // 标题匹配 DongpianCard 写进 [BrowseSession.dpResolved]。
    //
    // 为什么：推荐页那几个封面（兰香如故 / 我不是大师 / 交锋 …）以前是在
    // MovieScreen 进页时才由 dpJob 逐部 `DongpianEngine.browse(q=…)` 现搜的，
    // 而 dongpian 没有任何缓存 → 进页面才开始联网，用户看到的就是长时间空白。
    // 电视剧页之所以快，正是因为它直接用这份启动时就拉好的 seriesCatalog。
    //
    // 现在把「从已拉好的目录里按标题挑出来」这一步也提到启动阶段（纯内存匹配、
    // 零额外请求），进推荐页时 dpResolved 已经有值 → 和电视剧页一样秒出图。
    private suspend fun prefetchDongpian(kind: String) {
        // 动漫目录一次拉 100 条：首页精选（轮播/热播榜/今日推荐/动漫24/近期更新）
        // 的绝大多数都能在这一份目录里直接命中 —— 和排行榜/电视剧页「一次请求、内存直配」
        // 的秒出路径完全一致，不再逐部现搜。
        val limit = if (kind == "anime") 100 else 24
        val cards = runCatching {
            withTimeoutOrNull(20_000) { DongpianEngine.browse(kind, limit = limit) }.orEmpty()
        }.getOrDefault(emptyList())
        if (cards.isEmpty()) return
        when (kind) {
            "movie" -> BrowseSession.movieCatalog = cards
            "series" -> BrowseSession.seriesCatalog = cards
            "anime" -> BrowseSession.animeCatalog = cards
        }
        // anime 目录仅供首页封面直配，不属于 dongpian 页的分类加载标记
        if (kind != "anime" && kind !in BrowseSession.loadedKinds) BrowseSession.loadedKinds.add(kind)

        // 从刚拿到的目录里匹配全部推荐页精选清单（原来只有 5 部），
        // 命中即写入 dpResolved（见上方注释）。
        for (title in prefetchWanted()) {
            if (BrowseSession.dpResolved.containsKey(title)) continue
            // 站内条目名可能与展示名不同（如「剑来第二季」→「剑来 第2季」）；
            // matchDpCard 与 MovieScreen dpJob 完全同口径：精确 → 包含 → 反向（防
            // 短标题抢长标题封面，如「仙逆」抢「仙逆弑仙之战」）。
            val expect = CAROUSEL_DP_ALIAS[title]?.second
                ?: if (title == JIANLAI_PICK) JIANLAI_DP_TITLE else title
            val hit = matchDpCard(cards, expect)
            if (hit != null && hit.poster.isNotBlank()) {
                BrowseSession.dpResolved[title] = hit
                // 落盘：启动期匹配到的 dongpian 卡片下次冷启动直接命中，
                // 首帧即显示正确封面，不必再联网。
                KazumiEngine.saveDpCards(mapOf(title to hit))
            }
        }
    }

    // 推荐页全部精选片单（与 MovieScreen 的 dpJob 想解析的清单一致）。
    private fun prefetchWanted(): List<String> =
        (CAROUSEL + HOT_BOARD + TODAY_PICK + CN_ANIME_24 + RECENT_JP).distinct()
}
