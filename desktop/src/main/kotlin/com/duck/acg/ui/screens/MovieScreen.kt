package com.duck.acg.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Theaters
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
// 【fix146】封面重试计数跨页面重建保留（修复"切页回来封面变白"）
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.duck.acg.AppViewModel
import com.duck.acg.data.kazumi.AnimeCard
import com.duck.acg.data.kazumi.AnimePlaySession
import com.duck.acg.data.kazumi.BrowseSession
import com.duck.acg.data.kazumi.KazumiEngine
import com.duck.acg.data.kazumi.KazumiRules
import com.duck.acg.data.kazumi.SearchHit
import com.duck.acg.data.dongpian.DongpianCard
import com.duck.acg.data.dongpian.DongpianEngine
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.duck.acg.ui.AppText
import com.duck.acg.ui.EmptyState
import com.duck.acg.ui.theme.SearchFieldGray
import com.duck.acg.ui.theme.TabSelectedGray
import com.duck.acg.ui.pressScaleClickable
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.launch
// 【fix147】页面级加载兜底超时
import kotlinx.coroutines.withTimeoutOrNull

/**
 * 【fix127】首页搜索框（自绘）。
 *
 * 为什么不用 [com.duck.acg.ui.AppTextField]：
 * Material3 的 OutlinedTextField 内部用 defaultMinSize 锁了 56dp 的 MinHeight，
 * 外层用 Modifier.height(40.dp) 压下去会把文本区一起压扁，框里的字/placeholder
 * 就会被垂直截断（用户反馈「搜索框里面的字被挡住了」）。
 *
 * 这里用 BasicTextField 自绘一行，高度、左右内边距、圆角全部显式控制：
 *   · 高 40dp、圆角 8dp、浅灰填充 [SearchFieldGray]、无描边
 *   · 左放大镜 16dp，文本区左右各留 8/6dp，绝不与图标重叠
 *   · 有内容时右侧出现清空圆钮
 * 交互（IME 搜索键、点击外部收起）与原 OutlinedTextField 版完全一致。
 */
@Composable
private fun SearchBarField(
    value: String,
    onValueChange: (String) -> Unit,
    hint: String,
    onSearch: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .height(40.dp)
            .clip(RoundedCornerShape(5.dp))
            .background(SearchFieldGray)
            .padding(start = 10.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            Icons.Rounded.Search,
            contentDescription = null,
            tint = scheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp)
        )
        Spacer(Modifier.width(8.dp))
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) {
                Text(
                    text = hint,
                    color = scheme.onSurfaceVariant,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 4.dp)
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                textStyle = LocalTextStyle.current.copy(
                    fontSize = 14.sp,
                    lineHeight = TextUnit.Unspecified,
                    color = scheme.onSurface
                ),
                cursorBrush = SolidColor(scheme.onSurface),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearch() })
            )
        }
        if (value.isNotEmpty()) {
            Spacer(Modifier.width(4.dp))
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(scheme.onSurfaceVariant.copy(alpha = 0.22f))
                    .pressScaleClickable { onClear() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Rounded.Close,
                    contentDescription = "清空",
                    tint = scheme.surface,
                    modifier = Modifier.size(13.dp)
                )
            }
        }
    }
}

@Composable
fun MovieScreen(
    vm: AppViewModel,
    onOpenPlay: () -> Unit
) {
    val scope = rememberCoroutineScope()
    // 【fix86 返回错页修复】浏览状态（分类 Tab / 搜索词 / 搜索结果视图）存到
    // BrowseSession 单例，不再用 remember —— 从播放页返回时本页会被重建，
    // remember 会丢，用户就会「从电视剧进去、退回推荐页」。详见解 BrowseSession 注释。
    var draft by remember { mutableStateOf(BrowseSession.draft) }
    // 【fix149】目录与封面全部提升到 BrowseSession（会话级）：
    // 从播放页返回时本页会重建，remember 会丢 → 封面先白一下、目录重新加载。
    var catalog by remember { mutableStateOf(BrowseSession.catalog) }
    var loading by remember { mutableStateOf(true) }
    var searching by remember { mutableStateOf(BrowseSession.inSearch) }
    var hits by remember { mutableStateOf<List<SearchHit>>(emptyList()) }
    var inSearch by remember { mutableStateOf(BrowseSession.inSearch) }
    var error by remember { mutableStateOf<String?>(null) }
    // 搜索补拉到的封面（title → cover），与目录封面合并显示
    var coverOverrides by remember { mutableStateOf(BrowseSession.coverOverrides.toMap()) }
    // 横屏海报（title → banner），从 ZEY4K 的 vod_pic 拉取
    var bannerOverrides by remember { mutableStateOf(BrowseSession.bannerOverrides.toMap()) }
    // 分类 Tab：【fix141】0=推荐 1=动漫 2=电影 3=电视剧。
    // ⚠️ 语义变更：fix88 起是「0=推荐 1=电影 2=电视剧」，现在在推荐与电影之间插入了
    // 「动漫」，旧的 1/2 整体后移到 2/3。BrowseSession.tab 里可能残留旧索引，
    // 这里**只做范围钳制不做语义迁移**：老索引最多让用户落在相邻 Tab 上（无崩溃），
    // 而一旦擅自 +1 迁移，新装的用户首次进入就会被顶到错的页签，得不偿失。
    var tab by remember { mutableIntStateOf(BrowseSession.tab.coerceIn(0, 3)) }
    // dongpian 电影/电视剧目录与搜索结果
    var movieCatalog by remember { mutableStateOf(BrowseSession.movieCatalog) }
    var seriesCatalog by remember { mutableStateOf(BrowseSession.seriesCatalog) }
    // 【fix141】今日推荐：dongpian 那几部的真实条目（title → DongpianCard），
    // 拿到用 dongpian 播放链路打开，没拿到才退回 ZEY4K 检索。
    // 【fix144】改名为 dpResolved —— 现在**轮播**也共用这一份解析结果。
    // 【fix234】首帧即把磁盘里已缓存的 dongpian 卡片合并进来：冷启动无需等网络就能
    // 直接显示正确封面（poster/backdrop），不再先显示目录旧封面再跳变。
    // 顺序：磁盘兜底 + 在线 session 覆盖（session 是本次启动联网拉到的最新值）。
    val dpSeed = remember {
        val wanted = (CAROUSEL + HOT_BOARD + TODAY_PICK + CN_ANIME_24 + ANIME_BANNER_POOL + RECENT_JP).distinct()
        val fromDisk = KazumiEngine.cachedDpCards(wanted)
        val fromSession = BrowseSession.dpResolved.toMap()
        fromDisk + fromSession
    }
    var dpResolved by remember { mutableStateOf(dpSeed) }
    // 【fix141】动漫 Tab：CN_ANIME_24 的封面 / 横版海报（走 ZEY4K 检索）
    var animeCovers by remember { mutableStateOf(BrowseSession.animeCovers.toMap()) }
    var animeBanners by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var dpLoading by remember { mutableStateOf(false) }
    var dpError by remember { mutableStateOf<String?>(null) }
    var dpHits by remember { mutableStateOf<List<DongpianCard>>(emptyList()) }
    var dpSearching by remember { mutableStateOf(false) }
    // 重建后若处于搜索态，先显示「正在搜索」占位，避免闪一帧空结果
    var restoring by remember { mutableStateOf(BrowseSession.inSearch && BrowseSession.searchKey.isNotBlank()) }
    // 已加载过的 kind，避免切回 Tab 重复请求
    val loadedKinds = remember { androidx.compose.runtime.mutableStateOf(BrowseSession.loadedKinds.toSet()) }
    // 目录（DM84 首页）封面已被证实加载失败的标题：跳过目录来源，避免坏 URL 死循环。
    // 注意这是**页内会话级**状态（remember，不跨页面保留）—— 属于有意的设计：
    // 目录封面失效多半是图床临时限流，下次进来应该重新给目录来源一次机会，
    // 而不是把它永久判死刑（永久判死会让该标题只剩搜索封面一条腿，
    // 一旦搜索也拉不到就彻底没图，正是「一时显示一时不显示」的另一半成因）。
    var badCatalogTitles by remember { mutableStateOf(BrowseSession.badCatalogTitles.toSet()) }
    // 正在重拉封面的标题（防抖：同标题进行中不重复发起）
    val retryingCovers = remember { androidx.compose.runtime.mutableStateListOf<String>() }

    // ========================================================================
    // 【fix149】状态回写：把页内状态同步进 BrowseSession（会话级单例）。
    //
    // 为什么要回写：下面这些状态在页内仍然是普通 `var`（方便既有代码
    // `coverOverrides = coverOverrides + (t to c)` 的写法不动），但要跨
    // 「进播放页 → 退出」的销毁重建存活，就必须让单例始终持有最新值。
    // 每个 LaunchedEffect 的 key 就是它观察的状态，值一变就同步一次。
    //
    // 只增不减：封面类状态按「并入」写（不删 key），避免某个来源临时为空
    // 时把已经拿到的封面抹掉（与 coverMemo 同一个防闪思路）。
    // ========================================================================
    LaunchedEffect(coverOverrides) {
        for ((k, v) in coverOverrides) if (v.isNotBlank()) BrowseSession.coverOverrides[k] = v
    }
    LaunchedEffect(bannerOverrides) {
        for ((k, v) in bannerOverrides) if (v.isNotBlank()) BrowseSession.bannerOverrides[k] = v
    }
    LaunchedEffect(dpResolved) {
        for ((k, v) in dpResolved) BrowseSession.dpResolved[k] = v
    }
    LaunchedEffect(animeCovers) {
        for ((k, v) in animeCovers) if (v.isNotBlank()) BrowseSession.animeCovers[k] = v
    }
    LaunchedEffect(badCatalogTitles) {
        for (t in badCatalogTitles) if (t !in BrowseSession.badCatalogTitles) BrowseSession.badCatalogTitles.add(t)
    }
    LaunchedEffect(catalog) { if (catalog.isNotEmpty()) BrowseSession.catalog = catalog }
    LaunchedEffect(movieCatalog) { if (movieCatalog.isNotEmpty()) BrowseSession.movieCatalog = movieCatalog }
    LaunchedEffect(seriesCatalog) { if (seriesCatalog.isNotEmpty()) BrowseSession.seriesCatalog = seriesCatalog }
    LaunchedEffect(loadedKinds.value) {
        for (k in loadedKinds.value) if (k !in BrowseSession.loadedKinds) BrowseSession.loadedKinds.add(k)
    }

    /**
     * 封面加载失败 → 换搜索链路重新拉。
     *
     * 【「一时显示一时不显示」修复】这里有两个必须遵守的约束，否则封面会反复闪：
     *   1. **不要先把 coverOverrides 清掉再异步去拉**。原来的写法是
     *      `coverOverrides = coverOverrides - t` 立刻生效，而新封面要等
     *      search() 往返之后才回来 —— 中间这段时间该标题的封面是**空的**，
     *      用户看到的就是「刚才还有图，现在变占位图了」。
     *      正确做法：拿到新封面后再**原子覆盖**，旧的留到最后一刻。
     *   2. **搜索要网络往返（数秒）**，期间 `merged` 里它的封面从有变无再变有，
     *      就是那个「闪」。所以失败时不清空，直接保持原样更好。
     */
    fun retryCover(title: String) {
        val t = title.trim()
        if (t.isBlank() || t in retryingCovers) return
        retryingCovers.add(t)
        scope.launch {
            val dm84 = KazumiRules.all.firstOrNull { it.name == "ZEY" }
            val cover = dm84?.let {
                // 清掉该标题的**旧搜索缓存**，强制真正重查（否则会被旧结果短路）
                runCatching { KazumiEngine.fetchCoverBySearch(it, t, forceRefresh = true) }
                    .getOrNull()
            }
            retryingCovers.remove(t)
            if (!cover.isNullOrBlank()) {
                // 原子覆盖：先写 override，再登记坏名单。
                // 顺序很重要 —— 先有替代封面，才敢把目录来源标坏，
                // 否则中间会出现「两条腿都断」的空窗。
                coverOverrides = coverOverrides + (t to cover)
                badCatalogTitles = badCatalogTitles + t
            }
            // 拉不到就什么都不做：宁可继续显示（可能失效的）原封面或占位图，
            // 也好过主动清空造成闪烁。
        }
    }

    fun openAnime(
        title: String,
        cover: String = "",
        query: String = title,
        startUrl: String = "",
        ruleName: String = ""
    ) {
        // 【fix154】兜底：从**目录**（非搜索结果）点进播放页时，主动清掉 session 里
        // 可能残留的搜索态。正常路径上搜索框清空已会同步清理；这里再兜一层，
        // 防止任何遗漏路径让用户「退出播放页后被扔回旧搜索结果」。
        if (!inSearch) {
            BrowseSession.inSearch = false
            BrowseSession.searchKey = ""
        }
        AnimePlaySession.open(title, cover, query, startUrl, ruleName)
        onOpenPlay()
    }

    /** 打开 souju6 的影片（电影/电视剧）：用官方系线路播放。 */
    fun openDongpian(card: DongpianCard, lineLabel: String = "1080P-官方S") {
        // 【fix154】同上兜底。
        if (!inSearch) {
            BrowseSession.inSearch = false
            BrowseSession.searchKey = ""
        }
        AnimePlaySession.open(
            title = card.title,
            cover = card.poster.ifBlank { card.backdrop },
            query = card.id,
            startUrl = "",
            ruleName = "DONGPIAN:$lineLabel",
            kind = card.kind
        )
        onOpenPlay()
    }

    fun runSearch(q: String) {
        val key = q.trim()
        if (key.isEmpty()) return
        // 记录到 session：从播放页返回时据此恢复搜索结果
        BrowseSession.searchKey = key
        BrowseSession.inSearch = true
        BrowseSession.draft = key
        draft = key
        // 电影/电视剧 Tab → dongpian 搜索（1080P-官方S 源）
        // 【fix141】Tab 顺序改为 推荐(0) 动漫(1) 电影(2) 电视剧(3)。
        if (tab == 2 || tab == 3) {
            val kind = if (tab == 2) "movie" else "series"
            dpSearching = true
            inSearch = true
            scope.launch {
                val results = runCatching { DongpianEngine.browse(kind, q = key, limit = 24) }
                    .getOrDefault(emptyList())
                dpHits = results
                dpSearching = false
                if (results.isEmpty()) vm.showMessage("没有搜到「$key」")
            }
            return
        }
        // 推荐 Tab → 动漫 + 电影 + 电视剧 三路并发搜索
        inSearch = true
        searching = true
        scope.launch {
            val dm84 = KazumiRules.all.first { it.name == "ZEY" }
            // 【fix87】推荐页原来只能搜到动漫，用户要求电影/电视剧也能搜。
            // 动漫走 Kazumi 规则，电影/电视剧走 dongpian，两路并发，谁先回谁先上屏。
            val animeDeferred = async {
                runCatching { KazumiEngine.search(dm84, key) }.getOrDefault(emptyList())
            }
            val movieDeferred = async {
                runCatching { DongpianEngine.browse("movie", q = key, limit = 24) }.getOrDefault(emptyList())
            }
            val seriesDeferred = async {
                runCatching { DongpianEngine.browse("series", q = key, limit = 24) }.getOrDefault(emptyList())
            }
            val allHits = animeDeferred.await().distinctBy { it.url.ifBlank { it.title } }
            hits = allHits
            dpHits = (movieDeferred.await() + seriesDeferred.await())
                .distinctBy { it.id.ifBlank { it.title } }
            searching = false
            if (hits.isEmpty() && dpHits.isEmpty()) vm.showMessage("没有搜到「$key」")
        }
    }

    // 【fix86 返回错页修复】从播放页返回时本页被重建，若用户此前正在看搜索结果，
    // 用 session 里记的搜索词重跑一次，回到原来的搜索结果页。
    LaunchedEffect(Unit) {
        val key = BrowseSession.searchKey
        if (BrowseSession.inSearch && key.isNotBlank()) {
            runSearch(key)
        }
    }
    // 恢复搜索 → 结果回来（searching/dpSearching 落回 false）时收起占位
    LaunchedEffect(searching, dpSearching) {
        if (!searching && !dpSearching) restoring = false
    }

    // 加载 dongpian 电影/电视剧目录（首次切到该 Tab 时触发）
    // 【fix141】Tab 2=电影 3=电视剧。
    LaunchedEffect(tab) {
        if (tab != 2 && tab != 3) return@LaunchedEffect
        val kind = if (tab == 2) "movie" else "series"
        if (kind in loadedKinds.value) return@LaunchedEffect
        loadedKinds.value = loadedKinds.value + kind
        dpLoading = true
        dpError = null
        val cards = runCatching { DongpianEngine.browse(kind, limit = 24) }
            .onFailure { dpError = "目录加载失败" }
            .getOrDefault(emptyList())
        if (kind == "movie") movieCatalog = cards else seriesCatalog = cards
        dpLoading = false
    }

    LaunchedEffect(Unit) {
        // 【fix149】首屏引导只跑一次（跨页保留在 BrowseSession.bootstrapped）。
        //
        // 从播放页返回 / 切 Tab 回来时页面会重建，这个 LaunchedEffect 会再执行一次。
        // 之前没做门控 → 每次回来都重新 loadCatalog + 重拉所有封面，既是
        // 「封面先白一下」的成因，也是用户抱怨的"为啥还加载"。
        // 现在：已经引导过就直接进入（不再转圈、不再重拉），状态从 BrowseSession 恢复。
        if (BrowseSession.bootstrapped) {
            loading = false
            return@LaunchedEffect
        }
        loading = true
        error = null
        // 【fix147】页面级兜底超时：即使底层因为任何原因没能及时返回，
        // 也保证这个转圈最多转 12 秒就结束 —— 要么显示内容，要么显示空态。
        // 旧行为是 loading 只由 loadCatalog() 的返回驱动，一旦它慢，
        // 页面就一直停在转圈（用户截图里的现象）。
        val job = async { runCatching { KazumiEngine.loadCatalog() }.getOrDefault(emptyList()) }
        val got = withTimeoutOrNull(12_000) { job.await() }
        if (got == null) {
            // 超时：不取消 job（让它继续在后台跑并自行落盘/填缓存），
            // 只是先解除转圈，把控制权还给界面。
            error = null
            loading = false
        } else {
            if (got.isEmpty() && error == null) error = "番剧列表加载失败"
            catalog = got
            loading = false
        }

        // 【fix142 抢时间】轮播 + 热播榜封面 + 今日推荐条目，必须**立刻并发发起**，
        // 不能排在下面那段带 delay(6_000) 的封面补拉后面。
        //
        // 原来的顺序是：目录 → 封面补拉（含 6 秒 delay）→ 才轮到轮播/今日推荐。
        // 结果：首屏轮播要 6 秒后才开始拉图，今日推荐同理 ——
        // 用户的原话「怎么拉得这么慢，刷新了才显示」就是这么来的。
        // 现在把它提到最前面，与其他工作并行，互不阻塞。
        //
        // 【fix144】这里统一成一个 dongpian 解析任务（[dpJob]）+ 一个 ZEY 封面任务（[hotJob]），
        // 两条清单（轮播 CAROUSEL / 今日推荐 TODAY_PICK）共用同一份结果，避免重复请求。
        val dpJob = async {
            // ── dongpian 解析 ──
            runCatching {
                // 【fix235】优先用启动预拉好的动漫热门目录（BrowseSession.animeCatalog，
                // 排行榜页同款「一次请求 + 内存直配」路径）→ 秒配。没有才现场拉，
                // 且一次拉 100 条覆盖更多片单，3s 超时兜底。
                val animeCat = BrowseSession.animeCatalog.ifEmpty {
                    withTimeoutOrNull(3000) {
                        runCatching { DongpianEngine.browse("anime", limit = 100) }
                            .getOrDefault(emptyList())
                    }.orEmpty()
                }
                if (animeCat.isNotEmpty() && BrowseSession.animeCatalog.isEmpty()) {
                    BrowseSession.animeCatalog = animeCat
                }
                if (animeCat.isEmpty()) return@runCatching
                // 【fix165】启动预拉（MovieCatalogPrefetcher）可能已经从
                // seriesCatalog / movieCatalog 里把其中几部挑出来写进 dpResolved 了。
                // 这些**直接用现成结果**，不再发起任何网络请求。
                // 【fix229/fit230/fit232】用户要求动漫封面全走 dongpian，同时防止
                // 短标题反向抢长标题封面（如"仙逆"抢"仙逆弑仙之战"）。
                val wanted = (CAROUSEL + HOT_BOARD + TODAY_PICK + CN_ANIME_24 + ANIME_BANNER_POOL + RECENT_JP)
                    .distinct()
                    .filter { it !in dpResolved }
                // 【fix235】OkHttp 单 host 并发已放宽到 16（见 KazumiEngine.http），
                // 这里同步提到 8：预拉目录未命中的少数标题逐条检索也快一倍以上。
                val sem = kotlinx.coroutines.sync.Semaphore(8)
                val tasks = wanted.map { title ->
                    async {
                        sem.withPermit {
                            // 别名：站内检索词 / 实际条目名可能和展示名不同
                            val alias = CAROUSEL_DP_ALIAS[title]
                            val isJianlai = title == JIANLAI_PICK
                            val kind = when {
                                title == "生化危机：暴发夜" -> "movie"
                                // 这三部实测按电视剧（series）类目检索/目录匹配，保持原类目
                                title in SERIES_DP_TITLES -> "series"
                                // 其余全部按动漫类目（排行榜动漫同款）
                                else -> "anime"
                            }
                            val query = alias?.first ?: if (isJianlai) JIANLAI_QUERY else title
                            val expect = alias?.second ?: if (isJianlai) JIANLAI_DP_TITLE else title
                            var hit: DongpianCard? = null
                            // ① anime 类目：先扫刚拉的动漫热门目录
                            if (kind == "anime") {
                                hit = matchDpCard(animeCat, expect)
                            }
                            // ② series/movie：从预拉目录直取（fix227，与电视剧页同速）
                            if (hit == null && (kind == "series" || kind == "movie")) {
                                val cat = (if (kind == "series") seriesCatalog else movieCatalog)
                                    .ifEmpty {
                                        withTimeoutOrNull(4000) {
                                            runCatching { DongpianEngine.browse(kind, limit = 24) }
                                                .getOrDefault(emptyList())
                                        }.orEmpty()
                                    }
                                hit = matchDpCard(cat, expect)
                            }
                            // ③ 目录没有才逐条 q= 检索（云端爬虫检索慢，限并发）
                            if (hit == null) {
                                val hits = withTimeoutOrNull(4000) {
                                    runCatching { DongpianEngine.browse(kind, q = query, limit = 24) }
                                        .getOrDefault(emptyList())
                                } ?: emptyList()
                                hit = matchDpCard(hits, expect)
                            }
                            // ④ series 最后扫一遍热门目录（服务端两个接口结果集不同）
                            if (hit == null && kind == "series") {
                                val trending = seriesCatalog.ifEmpty {
                                    withTimeoutOrNull(4000) {
                                        runCatching { DongpianEngine.browse("series", limit = 24) }
                                            .getOrDefault(emptyList())
                                    }.orEmpty()
                                }
                                hit = matchDpCard(trending, title)
                            }
                            title to hit?.takeIf { it.poster.isNotBlank() }
                        }
                    }
                }
                val resolved = mutableMapOf<String, DongpianCard>()
                for (t in tasks) {
                    val (title, card) = t.await()
                    if (card != null) resolved[title] = card
                }
                // 合并而不是覆盖：保留预拉 / 此前已解析过的条目
                if (resolved.isNotEmpty()) {
                    dpResolved = dpResolved + resolved
                    // 【fix234】落盘：下次冷启动首帧即可直接显示这些正确封面
                    KazumiEngine.saveDpCards(resolved)
                }
            }
        }
        // 【fix236】删除原 hotJob（ZEY 旧封面预取）与 DM84 自动补拉：
        // 精选位已不再使用 ZEY/目录旧图，这两批请求纯属浪费，
        // 还会和 dongpian 检索抢并发，拖慢新封面到位速度。
        // ── 动漫 Tab：ZEY4K（日漫/国漫语境下它命中率更高）──
        // 与热播榜/今日推荐并行，不再受上面那段 delay(6_000) 影响。
        runCatching {
            val nivii = KazumiRules.all.firstOrNull { it.name == "ZEY4K" } ?: return@runCatching
            // 【fix263】轮播候选取自身名单 ANIME_BANNER_POOL（竖版封面仍走 ZEY4K 兜底）；
            // 横版海报一律由 dongpian 动漫目录直配（见下方 dpResolved），不再用竖版图凑。
            val animeMissing = CN_ANIME_24
            if (animeMissing.isNotEmpty()) {
                KazumiEngine.ensureCovers(nivii, animeMissing) { t, c ->
                    animeCovers = animeCovers + (t to c)
                }
            }
        }

        // 等 dongpian 解析收尾（失败也不影响主流程）
        // 【fix231】dpJob 用总超时兜底：即使 dongpian 后端慢/异常，最多 15s 必定继续，
        // 绝不拖住主流程导致"一直卡住"。
        // 【fix236】原 hotJob 已删（旧封面不再使用）。
        withTimeoutOrNull(15_000) { dpJob.await() }

        // 【fix149】打标记：首屏引导完成。之后再进本页（从播放页返回、切 Tab 回来）
        // 直接走上面的快速返回分支，不再重拉。
        BrowseSession.bootstrapped = true
    }

    // 【桌面版】下拉刷新改为普通容器 + 手动刷新按钮
    Box(modifier = Modifier.fillMaxSize()) {
        val onRefresh: () -> Unit = {
            // 【桌面版】按钮回调不在协程里，包一层 launch 才能调用 suspend 的 withTimeoutOrNull
            scope.launch {
            // 【fix156】整体 12s 超时封顶：此前 DongpianEngine.browse 没有超时，
            // 网络挂死时 onRefresh 一直不返回 → WaveBarsPullRefresh 的 refreshing
            // 卡在 true → 顶部 4 根呼吸条「一直卡在那里跳动」几分钟。
            // withTimeoutOrNull 超时后放行（内部挂起点会抛取消），呼吸条最多跳 12s。
            val got = kotlinx.coroutines.withTimeoutOrNull(12_000) {
                // 1) 番剧目录
                // 【fix147】下拉刷新必须**强制**走网络 —— 否则会直接命中
                // 刚加的磁盘/内存缓存，"刷新"变成什么都不做。
                runCatching { KazumiEngine.loadCatalog(forceRefresh = true) }.getOrNull()?.let { catalog = it }
                // 2) 电影/电视剧目录（当前 Tab 对应那个）
                // 【fix141】Tab 2=电影 3=电视剧。
                val kind = if (tab == 3) "series" else "movie"
                if (tab == 2 || tab == 3) {
                    val cards = runCatching { DongpianEngine.browse(kind, limit = 24) }
                        .getOrDefault(emptyList())
                    if (kind == "movie") movieCatalog = cards else seriesCatalog = cards
                }
                Unit
            }
            // 【fix156】刷新后清掉错误文案：拿到数据时 when 分支自然离开 EmptyState；
            // 就算还是空，也让用户看到的是中性的「暂时没有番剧」而不是残留的失败提示。
            if (got != null && catalog.isNotEmpty()) error = null
            }
        }

    Column(
        modifier = Modifier
            .fillMaxSize()
            // 【fix123】首页大背景改为纯白（原来是 surfaceContainerLow 浅灰）。
            .background(Color.White)
            .windowInsetsPadding(WindowInsets.statusBars)
    ) {
        // 【fix125】删掉顶部「首页」标题条，首屏直接从搜索行开始。
        // 顶部只留一点状态栏下的呼吸间距，避免搜索框贴着状态栏。
        Spacer(Modifier.height(12.dp))
        // placeholder 跟随 Tab：推荐可搜「动漫/电影/电视剧」，其余对应分类
        // 【fix141】Tab 1=动漫 2=电影 3=电视剧。
        val searchHint = when (tab) {
            1 -> "搜索动漫"
            2 -> "搜索电影"
            3 -> "搜索电视剧"
            else -> "搜索影视"
        }
        // 【fix125】搜索行：左边圆角方形输入框 + 右边独立的长方形圆角搜索按钮。
        // 【fix126】输入框去掉描边、填浅灰；两者高度都调低；搜索按钮底色改灰。
        // 【fix127】改用自绘搜索框（不用 AppTextField）：OutlinedTextField 内部有
        // 56dp 的 MinHeight 硬约束，把高度压到 40dp 会挤压文本区导致字被截断；
        // 自绘版高度/内边距/圆角完全可控，且同样支持「无描边 + 浅灰填充」。
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SearchBarField(
                value = draft,
                onValueChange = {
                    draft = it
                    // 【fix154】清空/删空时必须同步清 BrowseSession：
                    // 之前这里只改页面内的 inSearch，session 里的 inSearch/searchKey
                    // 原封不动。于是「搜一次 → 清空搜索框 → 点进推荐页某部番 → 退出」
                    // 时，LaunchedEffect(Unit) 读到残留的 searchKey 又跑了一遍 runSearch，
                    // 用户被莫名扔回搜索结果页。
                    if (it.isBlank()) {
                        inSearch = false
                        hits = emptyList()
                        dpHits = emptyList()
                        BrowseSession.inSearch = false
                        BrowseSession.searchKey = ""
                    }
                },
                hint = searchHint,
                onSearch = { runSearch(draft) },
                onClear = {
                    draft = ""
                    inSearch = false
                    hits = emptyList()
                    dpHits = emptyList()
                    BrowseSession.draft = ""
                    BrowseSession.inSearch = false
                    BrowseSession.searchKey = ""
                },
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            // —— 右：独立搜索按钮（黑色底、点击/长按都慢回弹）——
            // 【3.3.8】用户要求：点击按钮要出现慢回弹，长按、点击都要有这个效果。
            //
            // 实现要点（为什么是「两段动画 + interacted 闸门」）：
            //   ① 快速点击时「按下」只持续几十毫秒，缩放根本来不及压下去，
            //      回弹就从 1.0 附近开始 —— 用户几乎看不到任何效果。
            //      所以点击回调里也推进动画：松手后先把按钮压到位(0.90)，
            //      再走慢回弹，保证每次点击都是完整可感知的一轮表演。
            //   ② 长按：按下期间保持缩小（hold），松手后走同一套慢回弹归位。
            //   ③ interacted 闸门：LaunchedEffect 首次组合也会执行一次，
            //      没有它页面刚打开按钮就会自己演一遍「下压+回弹」。
            //
            // 手感：下压 120ms（跟手）；回弹 spring 欠阻尼 0.40 / 低刚度 115，
            // 约 1 秒收敛，Q 弹但不晃头 —— 即「慢回弹、流畅丝滑」。
            val searchInteraction = remember { MutableInteractionSource() }
            val searchPressed by searchInteraction.collectIsPressedAsState()
            var searchInteracted by remember { mutableStateOf(false) }
            var searchTapTick by remember { mutableIntStateOf(0) }
            val searchScale = remember { Animatable(1f) }

            // ① 按住期间（点击或长按都一样）：快速压到 0.90 并保持
            LaunchedEffect(searchPressed) {
                if (searchPressed) {
                    searchInteracted = true
                    searchScale.animateTo(0.90f, tween(120, easing = FastOutSlowInEasing))
                }
            }

            // ② 松手 / 点击：先确保压到位，再慢回弹归位。
            //    快速点击时按下段没走完，这里补上下压，表演才完整；
            //    长按松手时已在 0.90，直接进回弹。两条路径同一套缓动。
            LaunchedEffect(searchPressed, searchTapTick) {
                if (!searchInteracted || searchPressed) return@LaunchedEffect
                searchScale.animateTo(0.90f, tween(120, easing = FastOutSlowInEasing))
                searchScale.animateTo(
                    1f,
                    spring(dampingRatio = 0.40f, stiffness = 115f)
                )
            }

            Box(
                modifier = Modifier
                    .height(40.dp)
                    .graphicsLayer {
                        scaleX = searchScale.value
                        scaleY = searchScale.value
                    }
                    .clip(RoundedCornerShape(5.dp))
                    .background(Color.Black)
                    .clickable(
                        interactionSource = searchInteraction,
                        indication = null,
                        onClick = {
                            searchInteracted = true
                            searchTapTick++
                            runSearch(draft)
                        }
                    )
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "搜索",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
        // 【桌面版】手动刷新按钮：桌面没有下拉手势，用按钮代替原 WaveBarsPullRefresh
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.End
        ) {
            Box(
                modifier = Modifier
                    .height(32.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(SearchFieldGray)
                    .clickable(onClick = onRefresh)
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "刷新",
                    color = Color.Black,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        // 分类 Tab：推荐 | 电影 | 电视剧（fix88 删除动漫）
        CategoryTabRow(tab = tab, onTab = {
            tab = it
            BrowseSession.tab = it
            // 切 Tab 清空搜索态，回到各自目录
            draft = ""
            inSearch = false
            hits = emptyList()
            dpHits = emptyList()
            BrowseSession.draft = ""
            BrowseSession.inSearch = false
            BrowseSession.searchKey = ""
        })
        Spacer(Modifier.height(6.dp))
        Box(Modifier.weight(1f).fillMaxWidth()) {
            // 【fix141】电影/电视剧 Tab（2/3）：dongpian 内容
            if (tab == 2 || tab == 3) {
                val kind = if (tab == 2) "movie" else "series"
                when {
                    inSearch && (dpSearching || restoring) -> CenterLoading()
                    inSearch -> DongpianGrid(
                        items = dpHits,
                        onOpen = { openDongpian(it) }
                    )
                    dpLoading -> CenterLoading()
                    else -> {
                        val list = if (tab == 2) movieCatalog else seriesCatalog
                        if (list.isEmpty()) Box(
                            // 【fix156】同上：空态可滚 → 下拉刷新在任何状态下可用。
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                        ) {
                            EmptyState(
                                icon = Icons.Rounded.Theaters,
                                title = dpError ?: "暂时没有内容",
                                modifier = Modifier.align(Alignment.Center)
                            )
                        } else DongpianCatalogBody(
                            cards = list,
                            onOpen = { openDongpian(it) }
                        )
                    }
                }
            } else if (tab == 1) {
                // 【fix141】动漫 Tab：热门国漫 24 部（轮播 + 3 列网格），走 ZEY4K。
                // 【fix230】封面/横版海报全部优先排行榜（dongpian）素材：
                // dpResolved 的 poster/backdrop 覆盖 animeCovers / animeBanners。
                // 【fix262】轮播海报改为与「推荐」页同一份数据管线（CAROUSEL + dpResolved）。
                AnimeCatalogBody(
                    covers = animeCovers + dpResolved.mapValues { it.value.poster }
                        .filterValues { it.isNotBlank() },
                    banners = animeBanners + dpResolved.mapValues { it.value.backdrop }
                        .filterValues { it.isNotBlank() },
                    coverOverrides = coverOverrides,
                    bannerOverrides = bannerOverrides,
                    dpResolved = dpResolved,
                    onOpen = { openAnime(it.title, it.cover, it.title, it.airDate, "ZEY4K") },
                    onOpenDongpian = { openDongpian(it) },
                    onCoverError = { retryCover(it) }
                )
            } else {
                // 推荐 Tab：目录首页（fix88 起这里就是原「动漫」内容）
                when {
                    inSearch && (searching || restoring) -> CenterLoading()
                    // 【fix87】推荐页搜索现在同时覆盖动漫 + 电影 + 电视剧。
                    // 注意：SearchGrid / DongpianGrid 内部都是 LazyColumn，不能相互嵌套，
                    // 也不能塞进 verticalScroll 的 Column（无限高度会崩），
                    // 所以这里用一个 LazyColumn 统一承载两段结果。
                    inSearch -> SearchResultList(
                        hits = hits,
                        dongpianHits = dpHits,
                        onOpenAnime = { openAnime(it.title, it.cover, it.title, it.url, "ZEY4K") },
                        onOpenDongpian = { openDongpian(it) }
                    )
                    loading -> CenterLoading()
                    catalog.isEmpty() -> Box(
                        // 【fix156】空态/失败态包一层可滚容器：让下拉刷新在任何状态下都能拉。
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                    ) {
                        EmptyState(
                            icon = Icons.Rounded.Theaters,
                            title = error ?: "暂时没有番剧",
                            modifier = Modifier.align(Alignment.Center)
                        )
                    }
                    else -> CatalogBody(
                        catalog = catalog,
                        coverOverrides = coverOverrides,
                        bannerOverrides = bannerOverrides,
                        // startUrl 只对 DM84 有效（那串是 DM84 自己的详情页地址），
                        // 其它规则靠 title 重新检索；query 传 title 而非 URL。
                        onOpen = { openAnime(it.title, it.cover, it.title, it.airDate, "ZEY4K") },
                        badCatalogTitles = badCatalogTitles,
                        onCoverError = { retryCover(it) },
                        dpResolved = dpResolved,
                        dpCatalog = seriesCatalog + movieCatalog,
                        onOpenDongpian = { openDongpian(it) }
                    )
                }
            }
        }
    }
    }

}

/**
 * 分类 Tab 行：推荐 | 动漫 | 电影 | 电视剧。
 * （fix88 曾删除「动漫」，【fix141】按要求加回，位置在推荐与电影之间。）
 *
 * fix128：选中态底色由「主色 12% 透明」改为灰色圆角方块；四个按钮统一固定宽度
 * （原来的横向 padding 让文字多长按钮就多长，「电视剧」明显比「推荐」宽），
 * 圆角从 18dp 降到 12dp，且四者共用同一个 shape 常量，保证圆角完全一致。
 * fix129：圆角再降到 8dp（用户反馈「圆角度降低一点」）。
 * fix131：去掉点击涟漪（indication = null）；选中态底色/文字色/字重走动画过渡。
 * fix132：底色**不再做渐变动画**——之前从 Transparent 渐变到灰色，动画中途会经过
 * 半透明中间态（看着像"中灰"），且新旧两个按钮在过渡期内同时带灰，切走的那一项
 * 会留下"残影"。现在底色直接切换（干净利落），只保留文字颜色与字重的轻微过渡。
 * 底色同时调浅到 #EFF0F3。
 * 【fix140】圆角统一到 5dp（与搜索框一致）。
 * 【fix143】四个固定宽度按钮整体左对齐时，「电视剧」右侧会空出一大块
 * （72×4 + 6×3 = 306dp，屏宽扣掉左右 16dp 后还有富余）——用户反馈
 * 「电视剧按钮右边留白这么多，左右两边要等边」。改为 `weight(1f)` 均分：
 * 四个按钮等宽撑满整行，左右两端各自正好留 16dp，左右对称。
 */
@Composable
private fun CategoryTabRow(tab: Int, onTab: (Int) -> Unit) {
    // 【fix141】加了「动漫」，四个页签。
    // 【fix143】不再用固定宽度，改为 weight 均分（见上面注释）。
    val labels = listOf("推荐", "动漫", "电影", "电视剧")
    val tabShape = RoundedCornerShape(5.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        labels.forEachIndexed { i, label ->
            val selected = tab == i
            // 文字颜色渐变 + 字重连续变化：让切换有一点"顺"的手感，
            // 但底色不做动画，避免中间色和残影。
            val textColor by animateColorAsState(
                targetValue = if (selected) MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
                label = "tabText"
            )
            // 【fix143】改名 fontWeightInt：原来叫 weight，与下面 Modifier.weight(1f)
            // 同名，虽然作用域不同不会真冲突，但读起来极容易误解。
            val fontWeightInt by animateIntAsState(
                targetValue = if (selected) 600 else 400,
                animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
                label = "tabWeight"
            )
            Box(
                modifier = Modifier
                    // 【fix143】weight 均分：四个按钮等宽、共同撑满整行，
                    // 左右两端自然各留 16dp（外层 padding），左右完全对称。
                    .weight(1f)
                    .height(34.dp)
                    .clip(tabShape)
                    // 底色直接切换，保证是干净的纯浅灰，不经过任何中间色
                    .background(if (selected) TabSelectedGray else Color.Transparent)
                    .clickable(
                        // 去掉点击涟漪：indication = null（必须显式传 interactionSource）
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { onTab(i) }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    fontSize = 15.sp,
                    fontWeight = FontWeight(fontWeightInt),
                    color = textColor,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

/**
 * dongpian 电影/电视剧目录页：顶部轮播（横版海报）+ 网格列表（竖版封面）。
 */
@Composable
private fun DongpianCatalogBody(
    cards: List<DongpianCard>,
    onOpen: (DongpianCard) -> Unit
) {
    val banners = remember(cards) { cards.filter { it.backdrop.isNotBlank() }.take(5) }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (banners.isNotEmpty()) {
            item(key = "dp_banner") {
                DongpianBannerCarousel(items = banners, onOpen = onOpen)
            }
        }
        item(key = "dp_title") {
            // 【fix141】电影/电视剧页这个标题保持「热播推荐」（用户只要求改推荐页那个）。
            AppText(text = "热播推荐", size = 18f, weight = FontWeight.Bold)
        }
        val rows = cards.chunked(3)
        items(rows, key = { row -> "dp_" + row.joinToString { it.id } }) { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                row.forEach { card ->
                    AnimePoster(
                        title = card.title,
                        cover = card.poster,
                        subtitle = posterSubtitle(card),
                        modifier = Modifier.weight(1f),
                        onClick = { onOpen(card) }
                    )
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/**
 * 【duck.13 / 3.2.5】电影/电视剧卡片里剧名下面那行小字。
 *
 * 用户要求：
 *   · 电视剧——去掉「更新至第 N 集」（集数详情在播放页的选集里就能看到，
 *     列表上占一行反而显得乱）；
 *   · 电影——去掉「高清」两个字（souju6 的 remarks 常常就是「高清」「HD」这类空话，
 *     对选片没信息量，留着只是噪音）。
 *
 * 【3.2.5】补漏（用户截图圈了封面下的「全78集」）：「更新至第N集」的写法
 * duck.13 就清掉了，但完结剧的「全78集 / 共78集 / 78集全」这类【完结写法】
 * 一直漏网 —— 同属集数噪音，一并清掉，清完为空就整行不显示。
 * 电影/电视剧的噪音模式其实一样，不再按 isSeries 分支。
 */
private fun posterSubtitle(card: com.duck.acg.data.dongpian.DongpianCard): String {
    val raw = card.remarks.trim()
    val cleaned = raw
        // 「更新至第12集」「更新至012集」「已更新至第3集」等
        .replace(Regex("(已)?更新(至|到)\\s*第?\\s*\\d+\\s*集(全)?"), "")
        // 「更新至12集」「更新12集」
        .replace(Regex("(已)?更新(至|到)\\s*\\d+\\s*集(全)?"), "")
        .replace(Regex("(已)?更新(至|到)?\\s*\\d+\\s*[集话話]"), "")
        // 【3.2.5】完结写法：「全78集」「全 78 集」「共78集」「78集全」
        .replace(Regex("(全|共)\\s*\\d+\\s*[集话話](全)?"), "")
        .replace(Regex("\\d+\\s*[集话話]\\s*全"), "")
        // 画质噪音：「超高清」「高清」「HD」
        .replace("超高清", "")
        .replace("高清", "")
        .replace("HD", "", ignoreCase = true)
        .trim()
    // 清理后可能只剩标点/分隔符（如「更新至第12集 ·」），一并去掉
    return cleaned.trim(' ', '·', '-', '|', '/', '：', ':', '，', ',')
}

/** dongpian 轮播：横版海报，自动翻页。 */
@Composable
private fun DongpianBannerCarousel(
    items: List<DongpianCard>,
    onOpen: (DongpianCard) -> Unit
) {
    if (items.isEmpty()) return
    val pager = rememberPagerState(pageCount = { items.size })
    LaunchedEffect(items) {
        while (items.size > 1) {
            delay(3800)
            val next = (pager.currentPage + 1) % items.size
            pager.animateScrollToPage(next)
        }
    }
    Column {
        HorizontalPager(
            state = pager,
            modifier = Modifier
                .fillMaxWidth()
                .height(176.dp)
                // 【fix140】轮播圆角与搜索框一致（5dp）。
                .clip(RoundedCornerShape(5.dp))
        ) { page ->
            val item = items[page]
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pressScaleClickable { onOpen(item) }
            ) {
                CoverImage(
                    url = item.backdrop,
                    contentDescription = item.title,
                    modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerHighest)
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f))
                            )
                        )
                )
                Text(
                    text = item.title,
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(14.dp)
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center
        ) {
            items.forEachIndexed { i, _ ->
                Box(
                    modifier = Modifier
                        .padding(horizontal = 3.dp)
                        .size(if (pager.currentPage == i) 14.dp else 6.dp, 6.dp)
                        .clip(CircleShape)
                        .background(
                            if (pager.currentPage == i) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.28f)
                        )
                )
            }
        }
    }
}

/** dongpian 搜索结果网格。 */
@Composable
private fun DongpianGrid(
    items: List<DongpianCard>,
    onOpen: (DongpianCard) -> Unit
) {
    if (items.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            EmptyState(icon = Icons.Rounded.Search, title = "没有结果")
        }
        return
    }
    val rows = items.chunked(3)
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(rows, key = { it.joinToString { h -> h.id } }) { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                row.forEach { card ->
                    AnimePoster(
                        title = card.title,
                        cover = card.poster,
                        subtitle = posterSubtitle(card),
                        modifier = Modifier.weight(1f),
                        onClick = { onOpen(card) }
                    )
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/**
 * 【fix141】「热播榜」——用户点名的三部，顺序固定，只要这三部。
 *
 * 轮播 + 下方网格都用这一份（轮播=这 3 部，网格=这 3 部）。
 * 素材走 ZEY4K（jiong 源）检索，banner 用横版 vod_pic。
 */
internal val HOT_BOARD: List<String> = listOf(
    "仙逆",
    "仙逆剧场版 弑仙之战",
    "光阴之外"
)

/**
 * 【fix144】推荐页顶部轮播——用户点名的五部，顺序固定。
 *
 * 与 [HOT_BOARD]（下方「热播榜」网格）是**两份独立清单**：
 * 轮播现在额外多了「交锋」「我不是大师」「生化危机：暴发夜」，
 * 而下方热播榜仍只展示原三部。
 *
 * 素材来源逐条实测后确定（见 [CAROUSEL_DONGPIAN]）：
 *   仙逆 / 光阴之外          → ZEY4K（回退 ZEY / dongpian）
 *   交锋                      → 1080P-官方Z（dongpian series）★ 用户指定
 *   我不是大师                → dongpian（ZEY/ZEY4K 均搜不到，用户确认改源）
 *   生化危机：暴发夜           → dongpian（ZEY 只有「无尽黑暗」等且封面 403，用户确认改源）
 */
internal val CAROUSEL: List<String> = listOf(
    "仙逆",
    "交锋",
    "光阴之外",
    "我不是大师",
    "生化危机：暴发夜"
)

/**
 * 【fix144】轮播里必须走 dongpian 源的标题。
 * 其余走 ZEY4K（拉不到时引擎内部再退回 ZEY）。
 *
 * ⚠️ 这三部是**实测后**才归到 dongpian 的，不是随手写的：
 *   · 交锋        —— ZEY(dmbus) 搜索 0 条，dongpian `[series] 交锋` poster=True
 *   · 我不是大师  —— ZEY(dmbus) 搜索 0 条，dongpian `[series] 我不是大师` poster=True
 *   · 生化危机：暴发夜 —— ZEY 只搜到「无尽黑暗/复仇/诅咒/恶化」且多数封面 403；
 *                        dongpian `[movie] 生化危机:爆发夜` poster=True
 */
private val CAROUSEL_DONGPIAN: List<String> = listOf(
    "交锋", "我不是大师", "生化危机：暴发夜"
)

/**
 * 【fix144】轮播里这几个标题在 dongpian 站内的检索词 / 实际条目名不同，单独映射。
 * key = 展示标题，value = q= 检索词 to 期望在结果里匹配的标题。
 */
internal val CAROUSEL_DP_ALIAS: Map<String, Pair<String, String>> = mapOf(
    // 站内用的是半角冒号「生化危机:爆发夜」，展示名保留用户写法的全角冒号
    "生化危机：暴发夜" to ("生化危机" to "生化危机:爆发夜")
)

/**
 * 【fix141】「今日推荐」——用户点名的六部。
 *
 * 数据来源分两路（已在真机接口上逐条验证）：
 *   - [TODAY_DONGPIAN] 里的 4 部走 dongpian（1080P-官方Z）：
 *       兰香如故 / 我不是大师 / 交锋  → kind=series 检索；
 *       剑来第二季                      → kind=anime  检索，站内条目名为「剑来 第2季」。
 *     ⚠️「交锋」用 q= 检索拿不到，必须扫描 series 的热门目录（trending）才命中 ——
 *        这不是"没有"，而是两个接口返回的是**不同结果集**。
 *   - 剩下 2 部（牧神记 / 大夏守墓人）走 ZEY4K 检索。
 */
internal val TODAY_PICK: List<String> = listOf(
    "兰香如故", "我不是大师", "交锋", "剑来第二季", "牧神记", "大夏守墓人"
)

/** 今日推荐里走 dongpian 源的标题（其余走 ZEY4K）。 */
private val TODAY_DONGPIAN: Set<String> = setOf(
    "兰香如故", "我不是大师", "交锋", "剑来第二季"
)

/** 【fix230】dongpian 解析里保持走电视剧（series）类目的三部（实测匹配依据都在 series）。 */
internal val SERIES_DP_TITLES: Set<String> = setOf(
    "兰香如故", "我不是大师", "交锋"
)

/**
 * 「剑来第二季」在 dongpian 站内的实际条目名 / 检索词不同，单独映射。
 * 检索词用于 q=，期望标题用于在返回列表里精确取条。
 */
internal const val JIANLAI_PICK = "剑来第二季"
internal const val JIANLAI_QUERY = "剑来"
internal const val JIANLAI_DP_TITLE = "剑来 第2季"

/**
 * 【fix141】「动漫」Tab 的热门国漫 24 部（顺序即展示顺序）。
 *
 * ## 为什么硬编码而不是取站方目录
 * 实测 ZEY4K 的 category 接口按「动漫」取回来的 24 条**几乎全是动态漫 / AI漫剧**
 * （如「时停千年，我的循环系统·动态漫」），不是正经国漫；按 tid=1 取又是日漫。
 * 拿不到一份可用的国漫目录，所以改为固定名单 + 逐条检索（实测 23/24 命中，封面齐全）。
 *
 * 顶部轮播取前 5 部（横版海报），网格展示全部 24 部（竖版封面）。
 */
internal val CN_ANIME_24: List<String> = listOf(
    "斗破苍穹", "凡人修仙传", "吞噬星空", "完美世界", "仙逆", "遮天",
    "沧元图", "斗罗大陆", "神印王座", "武动乾坤", "剑来", "师兄啊师兄",
    "大夏守墓人", "牧神记", "诛仙", "仙逆剧场版 弑仙之战", "光阴之外",
    "炼气十万年", "百炼成神", "绝世唐门", "西行纪", "一念永恒", "灵笼", "仙武传"
)

/**
 * 【fix263】「动漫」Tab 顶部轮播的**动漫**候选项（只放国漫/日漫，绝不混电影电视剧）。
 *
 * ## 为什么单独一份名单
 * 之前借用了「推荐」页的 [CAROUSEL]，里面「交锋 / 我不是大师 / 生化危机：暴发夜」
 * 是电视剧/电影 —— 动漫页拉这三部的海报属于串台，用户明确指出来了。
 *
 * ## 选片依据（逐条联网核验，2026-10）
 * 名单**全部**取自 souju6 `kind=anime` 的热门榜（同一次请求，非逐条搜索），
 * 且每条都确认 `backdrop_url` 返回 200 / image/webp，
 * 保证轮播图不会出现"有名字没图"的空档。顺序即展示顺序。
 *
 * 与 [CN_ANIME_24]（下方 24 部网格）刻意错开：手机竖屏一次只露出 1 张，
 * 5 张里放 5 部不同的热门国漫，观感更像"换了一批"而不是重复网格里的前 5 部。
 */
internal val ANIME_BANNER_POOL: List<String> = listOf(
    "凡人修仙传", "斗破苍穹", "吞噬星空", "完美世界", "遮天",
    "牧神记", "沧元图", "师兄啊师兄", "大主宰年番", "灵笼",
    "斩神之凡尘神域 第2季", "剑来 第2季", "一念永恒 完结季 第4季",
    "时光代理人 第3季", "诛仙 第4季", "灵境行者", "大夏守墓人", "武动乾坤"
)

/** 动漫 Tab 顶部轮播实际展示几部（从 [ANIME_BANNER_POOL] 顺序取到图的前 N 部）。 */
private const val ANIME_BANNER_COUNT = 5

/**
 * 「近期更新」的固定片单：24 部高人气 / 高评分的日本动漫。
 *
 * ## 为什么不再直接从 DM84 目录里取
 * 旧实现是「拿 DM84 首页目录的前 24 条」，但目录是站方的更新流，
 * 里面混了大量国产动漫，日漫比例不可控，也无法保证每次都稳定。
 * 用户明确要求换成热门高分日漫，所以改为**固定片单 + 检索匹配**：
 * 每次进页面都是这 24 部、顺序固定，只把缺封面/缺条目的现补。
 *
 * 顺序即展示顺序（大致按人气/口碑排列），改动这里就等于改推荐位。
 */
internal val RECENT_JP: List<String> = listOf(
    "咒术回战", "鬼灭之刃", "进击的巨人", "间谍过家家",
    "葬送的芙莉莲", "我推的孩子", "孤独摇滚", "药屋少女的呢喃",
    "地狱乐", "链锯人", "赛马娘", "辉夜大小姐想让我告白",
    // 注：原来这里是「Re:从零开始的异世界生活」，实测 DM84 搜不到该站条目
    //（搜索 0 结果，封面永远拉不到），用户要求换成别的 —— 换为紫罗兰永恒花园
    //（同样高人气高评分，且已实测站内有条目、封面齐全）。
    "紫罗兰永恒花园", "关于我转生变成史莱姆这档事",
    "盾之勇者成名录", "刀剑神域", "排球少年", "蓝色监狱",
    "胆大党", "夏日重现", "文豪野犬", "天官赐福",
    "名侦探柯南", "海贼王"
)

/** 精选标题与目录（DM84 首页）匹配封面：精确优先，其次更长的包含关系（"斗破苍穹 年番"→"斗破苍穹"）。 */
private fun matchCover(c: AnimeCard, catalogMap: Map<String, AnimeCard>): String {
    catalogMap[c.title]?.let { if (it.cover.isNotBlank()) return it.cover }
    val hit = catalogMap.keys.firstOrNull { k ->
        k.length >= c.title.length && (k.contains(c.title) || c.title.contains(k))
    }?.let { catalogMap[it] }
    return hit?.cover?.takeIf { it.isNotBlank() } ?: ""
}

/**
 * 在 dongpian 卡片里按展示名匹配条目，用于封面解析。
 * 匹配严格度（由紧到松）：
 *   1) 精确相等；
 *   2) dongpian 标题【包含】展示名（dongpian 是超集，安全，如"斗破苍穹 年番"→"斗破苍穹"）；
 *   3) 展示名【包含】dongpian 标题（反向）——仅当 dongpian 标题长度 ≥ 3 且 ≥ 展示名的 50% 时才允许。
 *      这样"仙逆"(2字) 无法抢走"仙逆弑仙之战"(6字)，但"斗破苍穹"(4字) 仍能命中"斗破苍穹 年番"(6字)。
 */
internal fun matchDpCard(cards: List<DongpianCard>, expect: String): DongpianCard? {
    if (expect.isBlank()) return null
    return cards.firstOrNull { it.title == expect }
        ?: cards.firstOrNull { it.title.contains(expect) }
        ?: cards.firstOrNull {
            expect.contains(it.title) && it.title.length >= 3 && it.title.length >= (expect.length * 0.5)
        }
}

@Composable
private fun CatalogBody(
    catalog: List<AnimeCard>,
    coverOverrides: Map<String, String>,
    bannerOverrides: Map<String, String> = emptyMap(),
    onOpen: (AnimeCard) -> Unit,
    badCatalogTitles: Set<String> = emptySet(),
    onCoverError: (String) -> Unit = {},
    // 【fix141】今日推荐里已落到 dongpian 的条目（title → DongpianCard）。
    // 【fix144】轮播也共用这一份，故改名 dpResolved。
    dpResolved: Map<String, DongpianCard> = emptyMap(),
    // 【fix188】已到手的 dongpian 电影/电视剧目录（电视剧页同源数据）：
    // dpResolved 还没解析到某部时，先从这里按标题直配封面，不再干等逐部检索。
    dpCatalog: List<DongpianCard> = emptyList(),
    onOpenDongpian: (DongpianCard) -> Unit = {}
) {
    // Match curated titles with catalog covers, then search-fetched covers
    val catalogMap = remember(catalog) { catalog.associateBy { it.title } }
    // 【抗闪烁】磁盘封面缓存也作为一级来源。
    // coverOverrides 是 remember 的页内状态，离开页面就没了；而 persistCovers
    // 落地的那份是持久的。以前只有 ensureCovers 的网络回调会填 coverOverrides，
    // 重新进页面时会退回到「目录封面坏 → 无 override → 空」的闪烁态，
    // 直到那一轮 ensureCovers 跑完才有图。把持久缓存并进来，二次进入瞬间就有图。
    //
    // 【fix72 两处修正】
    // 1. 覆盖范围从 CURATED 扩到全清单（fix141 后 = 热播榜 + 今日推荐 + 动漫24 + 近期更新）
    //    —— 原来只查 12 部精选，24 部近期更新压根不在查询范围内，
    //    它们**永远拿不到**磁盘缓存，只能等网络，所以每次进来都是先空一片再慢慢出图。
    // 2. 依赖里去掉 coverOverrides。原来带着它 → ensureCovers 每回调一张封面
    //    就改一次 coverOverrides → 这个 remember 重算 → merged/recent 整块重算
    //    → 列表被反复重建，正在加载的图被打断，「一时显示一时不显示」就是这么来的。
    //    磁盘缓存与页内 override 无关，本来就不该依赖它。
    val allWanted = remember { (CAROUSEL + HOT_BOARD + TODAY_PICK + CN_ANIME_24 + ANIME_BANNER_POOL + RECENT_JP).distinct() }
    val diskCovers = remember(catalog) {
        KazumiEngine.cachedCovers(allWanted)
    }
    // 【fix72 抗闪烁】封面「只增不减」累计表。
    //
    // 为什么需要：coverOverrides 是异步逐张填进来的，中途任何一次重组/重算
    // 都可能让某个标题的封面来源短暂为空（比如目录封面那次 match 没命中、
    // 而搜索封面还没回来）。配合 LazyColumn 的项重建 = 图闪一下变灰再回来。
    //
    // 做法：把「曾经拿到过的封面」沉淀到一个只增不删的表里，
    // 后面每一帧都以它兜底。图一旦出现过，就不会再消失。
    // （列表整体切走/进城池时不适用，但那时用户也看不到这一屏。）
    //
    // ⚠️ 声明必须排在 merged / today / recent **之前** —— 它们都会拿它兜底。
    val coverMemo = remember { mutableStateMapOf<String, String>() }
    LaunchedEffect(coverOverrides, diskCovers) {
        for ((k, v) in diskCovers) if (!v.isNullOrBlank()) coverMemo[k] = v
        for ((k, v) in coverOverrides) if (!v.isNullOrBlank()) coverMemo[k] = v
    }
    val merged = remember(catalog, coverOverrides, bannerOverrides, badCatalogTitles, diskCovers, dpResolved, coverMemo.size) {
        // 【fix141 / fix142】热播榜 = 固定 3 部。封面来源优先级（**顺序很关键**）：
        //   1. coverOverrides —— ensureCovers 拉来的、**已逐张探活**的封面（最可靠）
        //   2. dpResolved 海报 —— 有 dongpian 条目时（更准的官方图）
        //   3. 目录封面       —— 快但可能是坏 URL（故排后）
        //   4. 磁盘缓存 / coverMemo —— 只增不减的历史兜底
        //
        // ⚠️ 这里踩过坑：原来把「目录封面」排在 coverOverrides **之前**。
        // 仙逆 / 仙逆剧场版 在 ZEY 目录里**有条目**，于是 matchCover 立刻返回一张
        // 目录图；但那张图的 URL 常常是失效的（403 私有图床），
        // 于是「一直不拉封面」。要等 onCoverError 把标题记进 badCatalogTitles 才
        // 才肯用 override —— 而 override 才是探活过的好图。顺序反了，所以一直灰。
        HOT_BOARD.map { t ->
            val c = AnimeCard(t, "", "", "")
            val dp = dpResolved[t]
            // 【fix236】用户要求：精选位**只用 dongpian 新封面**，不再回落旧目录/ZEY 图
            // ——「先显示旧封面、等一会才变新版」的跳变就是这些兜底造成的。
            // 没拉到就先占位，dongpian 图到位（目录直配/磁盘缓存）后立即显示。
            val cover = dp?.poster.orEmpty()
            val banner = dp?.backdrop.orEmpty()
            val base = catalogMap[t] ?: catalogMap.keys.firstOrNull { k ->
                k.length >= t.length && (k.contains(t) || t.contains(k))
            }?.let { catalogMap[it] }
            c.copy(cover = cover, airDate = base?.airDate ?: "", banner = banner)
        }
    }
    val hotRec = remember(merged) { merged }

    // 【fix144】推荐页顶部轮播 = 用户指定的 5 部（顺序固定）。
    // 与下面「热播榜」网格是两份独立清单 —— 轮播多了交锋/我不是大师/生化危机：暴发夜。
    //
    // 素材来源混用（逐条实测确定）：轮播图片优先取 dpResolved 的 backdrop（dongpian 有横版
    // carousel_url，最清晰），没有才退回 ZEY 的 bannerOverrides / coverOverrides。
    // 这样「交锋 / 我不是大师 / 生化危机：暴发夜」这三部只有 dongpian 有的，也能出图。
    val banners = remember(catalog, coverOverrides, bannerOverrides, badCatalogTitles, diskCovers, dpResolved, coverMemo.size) {
        CAROUSEL.map { t ->
            val dp = dpResolved[t]
            // 【fix236】同热播榜：轮播横版/封面只认 dongpian，不再回落 ZEY 旧图。
            val banner = dp?.backdrop.orEmpty()
            val cover = dp?.poster.orEmpty()
            AnimeCard(title = t, cover = cover, weekday = "", airDate = "", banner = banner)
        }
    }

    // 【fix261】全量预取（用户明确要求：打开 App 把所有剧集都加载好）。
    // 预取列表 = 轮播 + 热播榜 + 今日推荐 + 动漫/电影/电视剧目录全量，
    // 上限 300 部。磁盘缓存会随使用越积越全，越用越快。
    LaunchedEffect(banners, hotRec, catalog, dpCatalog) {
        val titles = ArrayList<String>()
        (banners + hotRec + TODAY_PICK.map { AnimeCard(it, "", "", "") })
            .forEach { titles.add(it.title) }
        catalog.forEach { titles.add(it.title) }
        dpCatalog.forEach { titles.add(it.title) }
        titles.distinct()
            .filter { it.isNotBlank() }
            .take(300)
            .forEach { t -> KazumiEngine.preloadChapters(t) }
    }

    // 【fix141】今日推荐：按 TODAY_PICK 的固定顺序展示 6 部。
    // 封面来源：dongpian 海报 → 【fix188】已到手的电影/电视剧目录直配（与电视剧页同源同速）
    //   → catalog 匹配 → 页内 override → 磁盘缓存 → coverMemo。
    // 点击时若 dpResolved 里有对应条目 → 走 dongpian 播放链路，否则退回 ZEY4K 检索。
    val today = remember(catalog, coverOverrides, dpResolved, dpCatalog, diskCovers, coverMemo.size) {
        TODAY_PICK.map { name ->
            val dp = dpResolved[name]
            // 【fix188】dpResolved（启动预拉/逐部检索）还没到时，先从已到手的
            // trending 目录里按标题直配 —— 电视剧页能秒出，正是因为它用的就是
            // 这份目录；今日推荐同样借它的图，速度自然拉平。
            val fromDpCatalog = dpCatalog.firstOrNull {
                it.poster.isNotBlank() && it.title == name
            } ?: dpCatalog.firstOrNull {
                it.poster.isNotBlank() &&
                    (it.title.contains(name) || name.contains(it.title))
            }
            // 【fix236】只认 dongpian（dpResolved 实时解析 / dpCatalog 目录直配），
            // 不再回落旧目录图 —— 宁可占位，也不要「先旧后新」的假跳变。
            val cover = dp?.poster.orEmpty()
                .ifBlank { fromDpCatalog?.poster.orEmpty() }
            AnimeCard(title = name, cover = cover, weekday = "", airDate = "")
        }
    }

    // 近期更新：按 RECENT_JP 的**固定顺序**展示 24 部高分日漫。
    // 封面四级来源：目录匹配 → 页内 override → 磁盘缓存 → 只增不减的 coverMemo。
    // 都缺时仍然占位展示该标题 —— 用户要的是"这 24 部"，不是"有图的那些"。
    val recent = remember(catalog, coverOverrides, badCatalogTitles, diskCovers, dpResolved, coverMemo.size) {
        RECENT_JP.map { name ->
            // 【fix236】近期更新同样只认 dongpian 封面，不再回落旧目录/ZEY 图。
            val cover = dpResolved[name]?.poster.orEmpty()
            val base = catalogMap[name] ?: catalogMap.keys.firstOrNull { k ->
                k.length >= name.length && (k.contains(name) || name.contains(k))
            }?.let { catalogMap[it] }
            AnimeCard(
                title = name,
                cover = cover,
                weekday = base?.weekday.orEmpty(),
                airDate = base?.airDate.orEmpty()
            )
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (banners.isNotEmpty()) {
            // 【fix144】轮播 5 部：命中 dongpian 的那几部（交锋/我不是大师/生化危机：暴发夜）
            // 用 dongpian 播放链路打开，其余退回 ZEY4K 检索。
            item(key = "banner") {
                BannerCarousel(
                    items = banners,
                    onOpen = { card ->
                        val dp = dpResolved[card.title]
                        if (dp != null) onOpenDongpian(dp) else onOpen(card)
                    },
                    onCoverError = onCoverError
                )
            }
        }
        // 【fix141】「热播推荐」→「热播榜」，下面只挂用户指定的这 3 部（轮播也是这 3 部）。
        item(key = "hot_title") {
            AppText(text = "热播榜", size = 18f, weight = FontWeight.Bold)
        }
        val hotRows = hotRec.chunked(3)
        items(hotRows, key = { row -> "hot_" + row.joinToString { it.title } }) { row ->
            AnimeRow(row = row, onOpen = onOpen, onCoverError = onCoverError)
        }
        // 【fix141】新增「今日推荐」：固定 6 部，3 列 ×2 行。
        // 点击优先走 dongpian（dpResolved 里命中就打开真实条目），否则退回 ZEY4K 检索。
        item(key = "today_title") {
            AppText(text = "今日推荐", size = 18f, weight = FontWeight.Bold)
        }
        val todayRows = today.chunked(3)
        items(todayRows, key = { row -> "today_" + row.joinToString { it.title } }) { row ->
            AnimeRow(
                row = row,
                onOpen = { card ->
                    val dp = dpResolved[card.title]
                    if (dp != null) onOpenDongpian(dp)
                    else onOpen(card)
                },
                onCoverError = onCoverError
            )
        }
        item(key = "recent_title") {
            AppText(text = "近期更新", size = 18f, weight = FontWeight.Bold)
        }
        val recentRows = recent.chunked(3)
        items(recentRows, key = { row -> "rec_" + row.joinToString { it.title } }) { row ->
            // 同样接上 onCoverError：这 24 部是固定片单，标题恒定，
            // 某张图挂了不重拉的话会**永久**占位（不像目录流那样换一批就自愈）。
            AnimeRow(row = row, onOpen = onOpen, onCoverError = onCoverError)
        }
    }
}

/**
 * 【fix141】「动漫」Tab 页体：热门国漫 24 部。
 *
 * 结构 = 顶部轮播（[ANIME_BANNER_COUNT] 部横版海报）+ 3 列网格（全部 24 部竖版封面）。
 * 素材全部走 ZEY4K 检索（[CN_ANIME_24] 是硬编码名单的原因见该常量注释）。
 *
 * 封面四级来源：页内 override（[coverOverrides]）→ [covers]（本轮 24 部专用）
 * → 磁盘缓存 → 占位。都缺时仍然占位展示标题 —— 用户要的是"这 24 部"。
 */
/**
 * 【fix263】去掉条目名里的季数后缀（"剑来 第2季" → "剑来"）。
 * 用于轮播没命中 dongpian、退回 ZEY4K 检索时提高命中率（ZEY 侧一般只收主名）。
 */
private fun String.removeSeasonSuffix(): String {
    val t = trim()
    val cut = Regex("\\s*第\\s*[0-9一二三四五六七八九十]+\\s*季.*$").find(t)
        ?: Regex("\\s*完结季.*$").find(t)
    return cut?.let { t.substring(0, it.range.first).trim() }?.takeIf { it.isNotBlank() } ?: t
}

@Composable
private fun AnimeCatalogBody(
    covers: Map<String, String>,
    banners: Map<String, String>,
    coverOverrides: Map<String, String>,
    bannerOverrides: Map<String, String>,
    dpResolved: Map<String, DongpianCard> = emptyMap(),
    onOpen: (AnimeCard) -> Unit,
    onOpenDongpian: (DongpianCard) -> Unit = {},
    onCoverError: (String) -> Unit = {}
) {
    val list = remember(covers, coverOverrides, banners, bannerOverrides) {
        val disk = KazumiEngine.cachedCovers(CN_ANIME_24)
        CN_ANIME_24.map { t ->
            val cover = covers[t].orEmpty()
                .ifBlank { coverOverrides[t].orEmpty() }
                .ifBlank { disk[t].orEmpty() }
            // 横版海报优先取 bannerOverrides（进页面时拉到的 vod_pic），其次 covers
            val banner = bannerOverrides[t].orEmpty().ifBlank { banners[t].orEmpty() }
            AnimeCard(title = t, cover = cover, weekday = "", airDate = "", banner = banner)
        }
    }
    // 【fix263】轮播 = ANIME_BANNER_POOL 里"最先拿到横版海报"的前 ANIME_BANNER_COUNT 部。
    // 只认 dongpian 的 backdrop（kind=anime 目录直配），绝不拿电影/电视剧的图。
    // 一张都没有（网络异常）时退回池子首部，至少保证第一屏不空。
    val bannerItems = remember(dpResolved) {
        val pool = ANIME_BANNER_POOL.map { t ->
            val dp = dpResolved[t]
            AnimeCard(
                title = t,
                cover = dp?.poster.orEmpty(),
                weekday = "",
                airDate = "",
                banner = dp?.backdrop.orEmpty()
            )
        }
        val withPic = pool.filter { it.banner.isNotBlank() }
        when {
            withPic.size >= ANIME_BANNER_COUNT -> withPic.take(ANIME_BANNER_COUNT)
            withPic.isNotEmpty() -> withPic
            else -> pool.take(1)
        }
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (bannerItems.isNotEmpty()) {
            item(key = "anime_banner") {
                BannerCarousel(
                    items = bannerItems,
                    onOpen = { card ->
                        // 池子里的标题站内条目名可能带季数（"剑来 第2季"），
                        // dpResolved 按目录原样返回的名字存，直接命中即可；
                        // 没命中就走 ZEY4K 检索，不再二次打 dongpian 检索（慢且常空）。
                        val dp = dpResolved[card.title]
                        if (dp != null) onOpenDongpian(dp)
                        else onOpen(card.copy(title = card.title.removeSeasonSuffix()))
                    },
                    onCoverError = onCoverError
                )
            }
        }
        item(key = "anime_title") {
            AppText(text = "热门国漫", size = 18f, weight = FontWeight.Bold)
        }
        val rows = list.chunked(3)
        items(rows, key = { row -> "cn_" + row.joinToString { it.title } }) { row ->
            AnimeRow(row = row, onOpen = onOpen, onCoverError = onCoverError)
        }
    }
}

@Composable
private fun BannerCarousel(
    items: List<AnimeCard>,
    onOpen: (AnimeCard) -> Unit,
    onCoverError: (String) -> Unit = {}
) {
    val pager = rememberPagerState(pageCount = { items.size })
    LaunchedEffect(items) {
        while (items.size > 1) {
            delay(3800)
            val next = (pager.currentPage + 1) % items.size
            pager.animateScrollToPage(next)
        }
    }
    Column {
        HorizontalPager(
            state = pager,
            modifier = Modifier
                .fillMaxWidth()
                .height(176.dp)
                // 【fix140】轮播圆角与搜索框一致（5dp）。
                .clip(RoundedCornerShape(5.dp))
        ) { page ->
            val item = items[page]
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pressScaleClickable { onOpen(item) }
            ) {
                val bannerUrl = item.banner.ifBlank { item.cover }
                CoverImage(
                    url = bannerUrl,
                    contentDescription = item.title,
                    modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerHighest),
                    onError = { onCoverError(item.title) }
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f))
                            )
                        )
                )
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(14.dp)
                ) {
                    if (item.weekday.isNotBlank()) {
                        Text(
                            text = item.weekday,
                            color = Color.White.copy(alpha = 0.85f),
                            fontSize = 11.sp
                        )
                    }
                    Text(
                        text = item.title,
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center
        ) {
            items.forEachIndexed { i, _ ->
                Box(
                    modifier = Modifier
                        .padding(horizontal = 3.dp)
                        .size(if (pager.currentPage == i) 14.dp else 6.dp, 6.dp)
                        .clip(CircleShape)
                        .background(
                            if (pager.currentPage == i) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.28f)
                        )
                )
            }
        }
    }
}

/**
 * 【fix87】推荐页合并搜索结果：上方动漫（Kazumi 规则），下方电影/电视剧（dongpian）。
 *
 * 为什么合成一个 LazyColumn：SearchGrid 与 DongpianGrid 各自都是 LazyColumn，
 * LazyColumn 之间不能嵌套（会触发无限高度约束崩溃），所以这里用单列表把
 * 「动漫行 / 分区标题 / 电影电视剧行」按顺序混排。
 */
@Composable
private fun SearchResultList(
    hits: List<SearchHit>,
    dongpianHits: List<DongpianCard>,
    onOpenAnime: (SearchHit) -> Unit,
    onOpenDongpian: (DongpianCard) -> Unit
) {
    if (hits.isEmpty() && dongpianHits.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            EmptyState(icon = Icons.Rounded.Search, title = "没有结果")
        }
        return
    }
    val animeRows = hits.chunked(3)
    val dpRows = dongpianHits.chunked(3)
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // ---- 动漫区 ----
        if (animeRows.isNotEmpty()) {
            item(key = "anime-header") {
                AppText(
                    text = "动漫",
                    size = 13f,
                    weight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            items(animeRows, key = { row -> "a:" + row.joinToString { it.title } }) { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    row.forEach { hit ->
                        AnimePoster(
                            title = hit.title,
                            cover = hit.cover,
                            subtitle = "",
                            modifier = Modifier.weight(1f),
                            onClick = { onOpenAnime(hit) }
                        )
                    }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        // ---- 电影 / 电视剧区 ----
        if (dpRows.isNotEmpty()) {
            item(key = "dp-header") {
                AppText(
                    text = "电影 / 电视剧",
                    size = 13f,
                    weight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            items(dpRows, key = { row -> "d:" + row.joinToString { it.id } }) { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    row.forEach { card ->
                        AnimePoster(
                            title = card.title,
                            cover = card.poster,
                            subtitle = card.remarks.ifBlank { card.year },
                            modifier = Modifier.weight(1f),
                            onClick = { onOpenDongpian(card) }
                        )
                    }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun SearchGrid(
    hits: List<SearchHit>,
    onOpen: (SearchHit) -> Unit
) {
    if (hits.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            EmptyState(icon = Icons.Rounded.Search, title = "没有结果")
        }
        return
    }
    val rows = hits.chunked(3)
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(rows, key = { it.joinToString { h -> h.title } }) { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                row.forEach { hit ->
                    AnimePoster(
                        title = hit.title,
                        cover = hit.cover,
                        subtitle = "",
                        modifier = Modifier.weight(1f),
                        onClick = { onOpen(hit) }
                    )
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** 部分标题展示时用短名（卡片宽度有限），但 MatchCover / 按标题打开仍用全名。 */
private val SHORT_TITLE = mapOf(
    "仙逆剧场版 弑仙之战" to "仙逆 弑仙之战"
)

private fun shortTitle(t: String): String = SHORT_TITLE[t] ?: t

@Composable
private fun AnimeRow(
    row: List<AnimeCard>,
    onOpen: (AnimeCard) -> Unit,
    onCoverError: (String) -> Unit = {}
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        row.forEach { card ->
            AnimePoster(
                title = shortTitle(card.title),
                cover = card.cover,
                subtitle = "",
                modifier = Modifier.weight(1f),
                onClick = { onOpen(card) },
                onCoverError = { onCoverError(card.title) }
            )
        }
        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
    }
}

@Composable
fun AnimePoster(
    title: String,
    cover: String,
    subtitle: String = "",
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onCoverError: (() -> Unit)? = null
) {
    Column(
        modifier = modifier.pressScaleClickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(3f / 4.2f)
                // 【fix140】封面圆角与搜索框一致（5dp）。
                .clip(RoundedCornerShape(5.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
        ) {
            if (cover.isNotBlank()) {
                CoverImage(
                    url = cover,
                    contentDescription = title,
                    modifier = Modifier.fillMaxSize(),
                    onError = onCoverError
                )
            } else {
                Icon(
                    Icons.Rounded.Theaters,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.Center).size(28.dp)
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = title,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            lineHeight = 15.sp
        )
        if (subtitle.isNotBlank()) {
            Text(
                text = subtitle,
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}


@Composable
private fun CoverImage(
    url: String,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    onError: (() -> Unit)? = null
) {
    // 加载失败先静默重试一次（换 retry key 绕开失败的内存缓存），
    // 再失败才回调上层 —— 上层会清缓存换搜索链路重新拉封面。
    //
    // 【fix146 修复「切页回来封面变白」】
    // 旧写法有两个叠加的坑：
    //   1. `remember(url)` —— 页面被 Pager 回收再重建时这段状态从 0 重来；
    //   2. `.memoryCacheKey("$url#r$attempt")` —— 每次 attempt 自增都换一个
    //      全新的缓存 key，等于把 Coil 的内存缓存彻底旁路掉。
    // 两者合起来 = 切走一次再回来，已经加载过的图必须**重新走一遍网络**，
    // 期间就是一片空白（用户看到的"变白、不显示封面"）。
    //
    // 现在改为：
    //   · attempt 用 `rememberSaveable`（可跨页面重建保留）；
    //   · 只在**真的失败过**（attempt > 0）时才给 key 加后缀，
    //     正常路径直接用裸 URL → 命中 Coil 内存/磁盘缓存，秒出图、不闪白。
    var attempt by rememberSaveable(url) { mutableIntStateOf(0) }
    AsyncImage(
        // 【桌面版】coil3 直接用 URL 做 model（缓存由 coil3 统一管理）
        model = url,
        contentDescription = contentDescription,
        contentScale = contentScale,
        modifier = modifier,
        onError = {
            if (attempt < 1) attempt++ else onError?.invoke()
        }
    )
}

@Composable
private fun CenterLoading() {
    // 【fix107】只保留加载动画，不再显示「正在拉取电影…／正在拉取电视剧…／
    // 正在拉取番剧…／正在搜索…」这类文字（用户要求：删除正在*****拉取剧集，
    // 只保留加载动画，且不要后面的三个点）。
    // 【fix156】根容器加 verticalScroll：M3 PullToRefreshBox 依赖嵌套滚动派发，
    // 普通 Column 不派发 → 加载中下拉刷新完全拉不动。可滚动的容器（哪怕内容不满屏）
    // 会把 overscroll 传给下拉刷新，任何状态下都能拉起来重试。
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(28.dp),
            strokeWidth = 2.5.dp,
            color = MaterialTheme.colorScheme.primary
        )
    }
}
