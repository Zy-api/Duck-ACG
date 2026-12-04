package com.duck.acg.ui.screens

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
// 封面重试计数跨页面重建保留（修复"切页回来封面变白"）
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.duck.acg.AppViewModel
import com.duck.acg.data.kazumi.AnimeCard
import com.duck.acg.data.kazumi.AnimePlaySession
import com.duck.acg.data.kazumi.BrowseSession
import com.duck.acg.data.kazumi.KazumiEngine
import com.duck.acg.data.kazumi.KazumiRules
import com.duck.acg.data.kazumi.SearchHit
import com.duck.acg.data.dongpian.DongpianCard
import com.duck.acg.data.SearchHistoryStore
import com.duck.acg.data.dongpian.DongpianEngine
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.duck.acg.ui.AppText
import com.duck.acg.ui.EmptyState
import com.duck.acg.ui.BackTopBar
import com.duck.acg.ui.LoadFailedState
import com.duck.acg.ui.theme.SearchFieldGray
import com.duck.acg.ui.theme.TabSelectedGray
import com.duck.acg.ui.pressScaleClickable
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.launch
// 页面级加载兜底超时
import kotlinx.coroutines.withTimeoutOrNull

// 标准按钮按压反馈（首页「筛选」/ 搜索落地页「搜索」/ 结果页「取消」共用）。
//
// 幅度 0.96、临界阻尼无过冲、按下 instant / 释放略缓，沿用查到的业界规范。
// 这版修「短按点了不触发、长按才触发」：
// - 584 用 animateFloatAsState 的目标值驱动，下压要约 100ms 才到 0.96，
// 而快速点击只持续几十毫秒，手指抬起时还没压下去就开始回弹 → 短按
// 几乎看不见动画；长按能压到位并保持，才看得见，于是像「长按才触发」。
// - 现在下压改用 StiffnessHigh（约 50ms 到位，符合 Apple「按压 instant」），
// 并在点击回调里用 tapTick 补一次「压到位」，保证每次点击都有一轮
// 完整可感知的反馈；松手统一走 StiffnessMediumLow 略缓回弹（约 200ms）。
// - 单一 LaunchedEffect 驱动 Animatable：pressed / tapTick 变化都从当前
// scale 值接管，不跳变、不抢协程；interacted 闸门避免首次组合自己抖一下。
// - graphicsLayer 放在 clickable 之后：缩放只作用于绘制，不改变
// clickable 的命中区域，短按与边缘点击的 onClick 不受动画影响。
@Composable
private fun Modifier.pressFeedbackClickable(onClick: () -> Unit): Modifier {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    var interacted by remember { mutableStateOf(false) }
    var tapTick by remember { mutableIntStateOf(0) }
    val scale = remember { Animatable(1f) }

    LaunchedEffect(pressed, tapTick) {
        if (pressed) {
            interacted = true
            // 按下：临界阻尼 + 高刚度，约 50ms 压到位（instant 反馈）
            scale.animateTo(
                0.96f,
                spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessHigh)
            )
        } else if (interacted) {
            // 松手 / 点击：短按时下压动画可能被中断，先补压到位再回弹，
            // 保证每次点击都是一轮完整、可感知的反馈。
            if (scale.value > 0.965f) {
                scale.animateTo(
                    0.96f,
                    spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessHigh)
                )
            }
            scale.animateTo(
                1f,
                spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
            )
        }
    }
    return this
        .clickable(
            interactionSource = interaction,
            indication = null,
            onClick = {
                interacted = true
                tapTick++
                onClick()
            }
        )
        .graphicsLayer {
            scaleX = scale.value
            scaleY = scale.value
        }
}

// 首页搜索框（自绘）。
//
// 为什么不用 [com.duck.acg.ui.AppTextField]：
// Material3 的 OutlinedTextField 内部用 defaultMinSize 锁了 56dp 的 MinHeight，
// 外层用 Modifier.height(40.dp) 压下去会把文本区一起压扁，框里的字/placeholder
// 就会被垂直截断（用户反馈「搜索框里面的字被挡住了」）。
//
// 这里用 BasicTextField 自绘一行，高度、左右内边距、圆角全部显式控制：
// - 高 40dp、圆角 8dp、浅灰填充 [SearchFieldGray]、无描边
// - 左放大镜 16dp，文本区左右各留 8/6dp，绝不与图标重叠
// - 有内容时右侧出现清空圆钮
// 交互（IME 搜索键、点击外部收起）与原 OutlinedTextField 版完全一致。
@Composable
private fun SearchBarField(
    value: String,
    onValueChange: (String) -> Unit,
    hint: String,
    onSearch: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
    onBoxClick: () -> Unit = {}
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .height(40.dp)
            .clip(RoundedCornerShape(5.dp))
            .background(SearchFieldGray)
            .clickable { onBoxClick() }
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
                enabled = false,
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

// 搜索着陆页点击搜索框进入的全屏页。
// 顶部可输入搜索框 + 搜索；内容区展示「搜索历史」与「热搜榜」。
// 点历史词 / 热搜词 / 回车搜索 → onConfirmSearch（外部执行真正搜索并关闭本页）。
//
// 进出场与返回：本页由调用方包进 SideSlideCover —— 从右侧滑入、
// 向右滑出，系统返回键/预侧滑手势跟手返回（与下载管理/投屏页同一套动画）。
// 热搜榜加封面：每个关键词异步用 dongpian 源检索一次，
// 取第一条带封面的结果；结果缓存在 [HotSearchCovers]（进程级），
// 第二次打开不重复请求。排名配色与排行榜一致（1 金 2 红 3 铜）。
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SearchLandingScreen(
    hint: String,
    // 实时网络状态：离线时搜索页内容区（热搜榜/搜索结果）显示
    // 「加载失败」页面，点击「重试」重新拉取。
    online: Boolean,
    onOpenPlay: () -> Unit,
    // 分层返回注册（由 SideSlideCover 提供）。
    // 结果页打开时，返回键/侧滑只回到着陆页（不关整个搜索页）；
    // 着陆页再返回才退出搜索页。页面内部不注册 BackHandler ——
    // 那会抢走预侧滑手势的进度事件（见 SwipeBackBox 注释）。
    registerBackAction: ((() -> Boolean) -> Unit)? = null
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val scheme = MaterialTheme.colorScheme
    val focusManager = LocalFocusManager.current
    var text by remember { mutableStateOf("") }
    val history by SearchHistoryStore.flow(context)
        .collectAsState(initial = emptyList())
    // 列表滚动状态：搜索历史是异步从 DataStore 读出来的，
    // 首帧时列表里还没有历史项（只有热搜榜），历史到达后 LazyColumn 会把
    // 视口锚定在原位置 → 用户看到的是"一打开就停在热搜榜"，
    // 以为没显示历史记录。历史到位后主动滚回顶部即可。
    val landingListState = rememberLazyListState()
    LaunchedEffect(history.isNotEmpty()) {
        if (history.isNotEmpty()) landingListState.scrollToItem(0)
    }

    // 搜索结果页状态：resultQuery 非 null = 已搜索、显示结果页。
    // 取消（或系统返回）→ 回到着陆页。分类筛选沿用播放页「讨论/详情」同款
    // 文字+下划线选中效果，默认「全部」。
    var resultQuery by remember { mutableStateOf<String?>(null) }
    // 结果页侧滑返回动画：slide=0 原位，slide=1 完全滑到右侧屏外。
    // 结果页是覆盖着陆页的一层，返回时自己跟手右滑、播完动画再 resultQuery=null，
    // 露出下面的着陆页 —— 与其它页面的预侧滑返回观感一致（原来是瞬间硬切）。
    val resultSlide = remember { Animatable(0f) }
    var resultClosing by remember { mutableStateOf(false) }
    val resultScreenW = with(LocalDensity.current) { LocalConfiguration.current.screenWidthDp.dp.toPx() }
    val resultBackEase = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)

    // 待删除的搜索历史词（长按 chip 触发确认弹窗）
    var pendingDelete by remember { mutableStateOf<String?>(null) }
    // 点「清空」时弹「确认删除全部历史记录吗？」确认框
    var showClearHistoryConfirm by remember { mutableStateOf(false) }
    // 结果页顶部搜索框的编辑内容（可删可改，改完回车重新搜）
    var resultDraft by remember { mutableStateOf("") }
    var resultKind by remember { mutableStateOf("all") } // all/movie/anime/series
    var results by remember { mutableStateOf<List<DongpianCard>>(emptyList()) }
    var resultsLoading by remember { mutableStateOf(false) }
    // 「加载失败」页的重试计数：点重试 → ++ → 触发下面两处 LaunchedEffect 重新拉取
    var retryKey by remember { mutableIntStateOf(0) }

    // 关闭结果页（返回键/侧滑/取消按钮共用）：播完右滑动画再真正置 null。
    fun closeResult() {
        if (resultClosing) return
        resultClosing = true
        scope.launch {
            withTimeoutOrNull(1200L) {
                resultSlide.animateTo(1f, tween(340, easing = resultBackEase))
            }
            resultQuery = null
            resultDraft = ""
            text = ""
            resultSlide.snapTo(0f)
            resultClosing = false
        }
    }

    // 分层返回：结果页 → 着陆页（消费掉，不关搜索页）；着陆页 → 退出搜索页
    LaunchedEffect(resultQuery, registerBackAction) {
        registerBackAction?.invoke {
            if (resultQuery != null) {
                // 与「取消」按钮一致：先播右滑动画再回搜索页（不是硬切）
                closeResult()
                true
            } else {
                false
            }
        }
    }

    // 结果检索：按当前分类过滤，dongpian 三路（全部=动漫+电影+电视剧并发）。
    LaunchedEffect(resultQuery, resultKind, retryKey) {
        val q = resultQuery ?: return@LaunchedEffect
        resultsLoading = true
        val kinds = when (resultKind) {
            "movie" -> listOf("movie")
            "anime" -> listOf("anime")
            "series" -> listOf("series")
            else -> listOf("anime", "movie", "series")
        }
        val deferred = kotlinx.coroutines.coroutineScope {
            kinds.map { kind ->
                async {
                    runCatching { DongpianEngine.browse(kind, q = q, limit = 24) }
                        .getOrDefault(emptyList())
                }
            }.flatMap { it.await() }
        }
        results = deferred.distinctBy { it.id.ifBlank { it.title } }
            // 同名作品很多（搜「仙逆」会出来剧场版/合集篇/电影版…），
            // 把标题与搜索词完全一致的那部顶到最前，正片永远排第一。
            .sortedByDescending { it.title.trim() == q.trim() }
        resultsLoading = false
    }

    // 提交：记录历史 → 进入结果页（不跳出搜索页：取消可回到这里）
    fun submit() {
        val k = text.trim()
        if (k.isBlank()) return
        scope.launch { SearchHistoryStore.add(context, k) }
        focusManager.clearFocus()
        resultKind = "all"
        resultDraft = k
        resultQuery = k
    }

    // 点热搜/历史词 → 直接进结果页
    fun searchWord(w: String) {
        scope.launch { SearchHistoryStore.add(context, w) }
        focusManager.clearFocus()
        text = w
        resultKind = "all"
        resultDraft = w
        resultQuery = w
    }

    // 结果条目点击 → 打开播放页。
    // 统一走 dongpian 官方系线路：用卡片自带的 variantId 直达作品，
    // 不再给动漫改走 ZEY4K（那条链路要按标题二次搜索，常常搜不到 → 「点不动」）。
    fun openResult(card: DongpianCard) {
        AnimePlaySession.open(
            title = card.title,
            cover = card.poster.ifBlank { card.backdrop },
            query = card.id.ifBlank { card.title },
            startUrl = "",
            ruleName = "DONGPIAN:1080P-官方S",
            kind = card.kind,
            year = card.year,
            area = card.area,
            genre = card.genre,
            rating = card.score,
            hot = card.hits
        )
        onOpenPlay()
    }

    // 热搜榜数据：直接用 dongpian 真实 trending 榜单（热度万级、
    // 封面/年份/导演齐全）。搜索接口的 heat_value 只有几百（那是「每季热度」），
    // 万级真热度在 trending 目录里。
    //
    // fix 限流之前一次并发打 6 个请求（3 分类 × 2 页），源站直接限流，
    // 整页数据全空（封面一片灰）。现在：只拉 3 个分类的第 1 页，并发上限 2，
    // 每个请求失败自动重试一次（间隔 400ms）；三路都失败才走关键词兜底路径
    // （兜底同样限流并发 2，避免再被限流）。
    // 按标题去重：同名作品（动漫版/电影版/电视剧版封面各不相同）只保留
    // 热度最高的那版，保证封面/年份/导演与热度同源一致。按热度降序取前 12。
    LaunchedEffect(retryKey) {
        if (HotSearchBoard.list.isEmpty()) {
            val kinds = listOf("anime", "movie", "series")
            val all = kotlinx.coroutines.coroutineScope {
                val gate = kotlinx.coroutines.sync.Semaphore(2)
                val perKind = kinds.map { kind ->
                    async {
                        gate.withPermit {
                            var got: List<DongpianCard> = emptyList()
                            repeat(2) { attempt ->
                                if (got.isNotEmpty()) return@repeat
                                got = runCatching {
                                    DongpianEngine.browse(kind, page = 1, limit = 50)
                                }.getOrDefault(emptyList())
                                if (got.isEmpty() && attempt == 0) {
                                    kotlinx.coroutines.delay(400)
                                }
                            }
                            got
                        }
                    }
                }
                perKind.flatMap { it.await() }
            }.filter { it.title.isNotBlank() && it.hits.isNotBlank() }
            val pool = LinkedHashMap<String, DongpianCard>()
            for (c in all) {
                val old = pool[c.title]
                if (old == null ||
                    (c.hits.toDoubleOrNull() ?: 0.0) > (old.hits.toDoubleOrNull() ?: 0.0)
                ) {
                    pool[c.title] = c
                }
            }
            val top = pool.values.sortedByDescending { it.hits.toDoubleOrNull() ?: 0.0 }.take(12)
            if (top.isNotEmpty()) HotSearchBoard.list = top
        }
        // 兜底：trending 拉失败时才走旧的关键词检索路径（封面+热度+年份+导演）
        // 同样限流并发 2 —— 一次打 12 个请求会被源站限流，全空。
        val pending = if (HotSearchBoard.list.isEmpty()) {
            HOT_SEARCH_KEYWORDS.filter { !HotSearchCovers.map.containsKey(it) }
        } else {
            emptyList()
        }
        if (pending.isNotEmpty()) {
            kotlinx.coroutines.coroutineScope {
                val gate = kotlinx.coroutines.sync.Semaphore(2)
                pending.forEach { kw ->
                    launch {
                        gate.withPermit {
                            var card: DongpianCard? = null
                            for (kind in listOf("anime", "series", "movie")) {
                                if (card != null) break
                                val list = runCatching {
                                    DongpianEngine.browse(kind, q = kw, limit = 3)
                                }.getOrDefault(emptyList())
                                card = list.firstOrNull { it.poster.isNotBlank() }
                            }
                            card?.let { HotSearchCovers.map[kw] = it }
                        }
                    }
                }
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.White)
            .windowInsetsPadding(WindowInsets.statusBars)
    ) {
        // ===== 着陆页（热搜榜 + 搜索历史）；搜索后整页被结果页覆盖 =====
        Column(modifier = Modifier.fillMaxSize()) {
        // 顶部搜索行：搜索框 + 取消
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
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
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (text.isEmpty()) {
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
                        value = text,
                        onValueChange = { text = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        textStyle = LocalTextStyle.current.copy(
                            fontSize = 14.sp,
                            lineHeight = TextUnit.Unspecified,
                            color = scheme.onSurface
                        ),
                        cursorBrush = SolidColor(scheme.onSurface),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { submit() })
                    )
                }
                if (text.isNotEmpty()) {
                    Spacer(Modifier.width(4.dp))
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(scheme.onSurfaceVariant.copy(alpha = 0.22f))
                            .clickable { text = "" },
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
            Spacer(Modifier.width(8.dp))
            // 「搜索」按钮：沿用首页同款黑底白字（40dp 高、5dp 圆角、
            // 14sp 半粗白字），不再单独自绘蓝色文字。点击执行搜索 → 进入结果页。
            Box(
                modifier = Modifier
                    .height(40.dp)
                    // 标准按压反馈（短按/长按都保证有一轮完整可感知的反馈）
                    .pressFeedbackClickable { submit() }
                    .clip(RoundedCornerShape(5.dp))
                    .background(Color.Black)
                    .padding(horizontal = 14.dp),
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

        Spacer(Modifier.height(8.dp))

        // 无网络：内容区（搜索历史 + 热搜榜）显示「加载失败」页，
        // 点「重试」重新拉取热搜榜。
        if (!online) {
            LoadFailedState(
                onRetry = { retryKey++ },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            )
        } else {
        LazyColumn(
            state = landingListState,
            modifier = Modifier
                // fix 关键weight(1f) 而不是 fillMaxSize()：在 Column 里
                // fillMaxSize 会请求满高 → 列表溢出盖住顶部搜索框，点击全被拦
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            // 搜索页整屏盖住底部导航栏 → 只需避开系统手势条
            contentPadding = PaddingValues(bottom = 28.dp)
        ) {
            if (text.isEmpty()) {
                // ===== 搜索历史 =====
                if (history.isNotEmpty()) {
                    item(key = "hist_header") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "搜索历史",
                                color = scheme.onSurface,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "清空",
                                color = scheme.onSurfaceVariant,
                                fontSize = 13.sp,
                                modifier = Modifier
                                    .clickable { showClearHistoryConfirm = true }
                                    .padding(4.dp)
                            )
                        }
                    }
                    // 历史改成长方形灰色标签（chip）流式排列，
                    // 一个词一个灰底圆角块；长按某个词 → 弹出确认删除弹窗。
                    item(key = "hist_chips") {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            history.distinct().forEach { kw ->
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(Color(0xFFF0F0F2))
                                        .combinedClickable(
                                            onClick = { searchWord(kw) },
                                            onLongClick = { pendingDelete = kw }
                                        )
                                        .padding(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        text = kw,
                                        color = Color(0xFF1C1C1E),
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                    item(key = "hist_bottom") { Spacer(Modifier.height(16.dp)) }
                }
            }

                // ===== 热搜榜 =====
                item(key = "hot_header") {
                    Text(
                        text = "热搜榜",
                        color = scheme.onSurface,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(vertical = 10.dp)
                    )
                }
                // 热搜榜条目：优先真实 trending 榜单（万级热度+封面+
                // 年份/类型/导演信息行），trending 未就绪时退回关键词兜底。
                val hotEntries: List<Pair<String, DongpianCard?>> =
                    if (HotSearchBoard.list.isNotEmpty()) {
                        HotSearchBoard.list.map { it.title to it }
                    } else {
                        HOT_SEARCH_KEYWORDS.map { it to HotSearchCovers.map[it] }
                    }
                // fix 闪退key 全局唯一：标题可能重复（不同版本同名）→ 加下标兜底
                itemsIndexed(hotEntries, key = { index, e -> "${e.first}|$index" }) { idx, (name, card) ->
                    val rank = idx + 1
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .pressScaleClickable(rippleEnabled = false) { searchWord(name) }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // 排名数字：与排行榜（RankingScreen fix189）同一套配色 ——
                        // 第 1 名金色、第 2 名红橙、第 3 名铜色，其余灰色。
                        Box(
                            modifier = Modifier.width(34.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "$rank",
                                color = when {
                                    rank == 1 -> Color(0xFFFFB300) // 金色
                                    rank == 3 -> Color(0xFFCD7F32) // 铜色
                                    rank <= 3 -> Color(0xFFFF3B30) // 第 2 名红橙
                                    else -> Color(0xFFB0B0B5)
                                },
                                fontSize = if (rank <= 3) 20.sp else 17.sp,
                                fontWeight = if (rank <= 3) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                        // 竖版封面（3:4.2，与排行榜条目一致）。
                        Box(
                            modifier = Modifier
                                .width(58.dp)
                                .height(58.dp / 3f * 4.2f)
                                .clip(RoundedCornerShape(5.dp))
                                .background(Color(0xFFEFF1F4))
                        ) {
                            val poster = card?.poster.orEmpty()
                            if (poster.isNotBlank()) {
                                com.duck.acg.ui.SkeletonCoverImage(
                                    model = poster,
                                    contentDescription = name,
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Crop
                                )
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            // 标题行：片名（用户要求删掉「热」字和红色圆徽章）
                            Text(
                                text = name,
                                color = scheme.onSurface,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            // 热度标签：灰色圆角长方形底，万级真热度（5.0万）
                            val hotRaw = card?.hits.orEmpty()
                            if (hotRaw.isNotBlank()) {
                                Spacer(Modifier.height(4.dp))
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(Color(0xFFF2F2F4))
                                        .padding(horizontal = 6.dp, vertical = 1.dp)
                                ) {
                                    Text(
                                        text = "热度 ${formatHotCount(hotRaw)}",
                                        color = Color(0xFF8A8A8E),
                                        fontSize = 11.sp,
                                        lineHeight = TextUnit.Unspecified
                                    )
                                }
                            }
                            // 信息行：年份 · 类型 · 导演（例：2022 · 动漫 · 赵丙乐）
                            val kindLabel = when (card?.kind) {
                                "anime" -> "动漫"
                                "movie" -> "电影"
                                "series" -> "电视剧"
                                else -> ""
                            }
                            val infoLine = listOfNotNull(
                                card?.year?.takeIf { it.isNotBlank() },
                                kindLabel.takeIf { it.isNotBlank() },
                                card?.director?.takeIf { it.isNotBlank() }
                            ).joinToString(" · ")
                            if (infoLine.isNotBlank()) {
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    text = infoLine,
                                    color = Color(0xFF9A9AA0),
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
        }
        }
        }

        // ===== 搜索结果页（覆盖着陆页）=====
        // 顶部搜索框显示已搜索的词 + 右侧黑底白字「取消」（点取消回到着陆页）；
        // 下方 全部 / 电影 / 动漫 / 电视剧 分类筛选，选中效果与播放页
        // 「讨论」按钮一致（文字加粗 + 短下划线，200ms 颜色动画）。
        val query = resultQuery
        if (query != null) {
            // 结果页自己的预侧滑返回：它在覆盖层内部、比外层 SwipeBackBox 后注册，
            // 会优先拿到返回手势。跟手把结果页右滑，松手提交则播完滑出再关闭，
            // 露出下面的着陆页；中途取消则回弹。返回键（空流）同样走提交关闭。
            PredictiveBackHandler(enabled = !resultClosing) { progress ->
                var committed = false
                try {
                    val finished = withTimeoutOrNull(1500L) {
                        progress.collect { ev ->
                            resultSlide.snapTo(ev.progress.coerceIn(0f, 1f))
                        }
                        true
                    } ?: false
                    committed = finished
                } finally {
                    if (!committed) {
                        runCatching { resultSlide.animateTo(0f, tween(300, easing = resultBackEase)) }
                    }
                }
                if (committed) closeResult()
            }
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationX = resultSlide.value * resultScreenW
                        val f = resultSlide.value.coerceIn(0f, 1f)
                        val s = 1f - 0.03f * f
                        scaleX = s
                        scaleY = s
                        shape = RoundedCornerShape(
                            topStart = 20.dp, bottomStart = 20.dp,
                            topEnd = 0.dp, bottomEnd = 0.dp
                        )
                        clip = f > 0.001f
                        shadowElevation = f * 20f
                    }
                    .background(Color.White)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(SearchFieldGray)
                            .padding(start = 10.dp, end = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Rounded.Search,
                            contentDescription = null,
                            tint = scheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        // 结果页搜索框改成可编辑：能改词后直接回车重新搜索
                        // （之前是只读 Text，点不动、也删不掉）。
                        // 右侧不放 X 清空按钮 —— 已有「取消」按钮，X 冗余（用户要求删）。
                        BasicTextField(
                            value = resultDraft,
                            onValueChange = { resultDraft = it },
                            modifier = Modifier.weight(1f),
                            singleLine = true,
                            textStyle = LocalTextStyle.current.copy(
                                fontSize = 14.sp,
                                lineHeight = TextUnit.Unspecified,
                                color = scheme.onSurface
                            ),
                            cursorBrush = SolidColor(scheme.onSurface),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(
                                onSearch = {
                                    val k = resultDraft.trim()
                                    if (k.isNotBlank()) {
                                        scope.launch { SearchHistoryStore.add(context, k) }
                                        resultKind = "all"
                                        resultQuery = k
                                    }
                                }
                            )
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .height(40.dp)
                            // 标准按压反馈（短按/长按都保证有一轮完整可感知的反馈）
                            .pressFeedbackClickable {
                                // 取消 → 播右滑动画再回搜索页，并清空残留的词
                                closeResult()
                            }
                            .clip(RoundedCornerShape(5.dp))
                            .background(Color.Black)
                            .padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "取消",
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
                // 分类筛选：全部 / 电影 / 动漫 / 电视剧（默认全部）
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    listOf(
                        "全部" to "all",
                        "电影" to "movie",
                        "动漫" to "anime",
                        "电视剧" to "series"
                    ).forEach { (label, key) ->
                        SearchFilterTab(label, selected = resultKind == key) {
                            resultKind = key
                        }
                    }
                }
                Spacer(Modifier.height(4.dp))
                when {
                    // 无网络：结果区显示「加载失败」，点重试重新搜索
                    !online -> {
                        LoadFailedState(
                            onRetry = { retryKey++ },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        )
                    }
                    resultsLoading -> {
                        Box(
                            // weight(1f)：fillMaxSize 会盖住顶部搜索框/取消按钮
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            com.duck.acg.ui.WaveBarsLoading()
                        }
                    }
                    results.isEmpty() -> {
                        Box(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "没有搜到「$query」",
                                color = scheme.onSurfaceVariant,
                                fontSize = 14.sp
                            )
                        }
                    }
                    else -> {
                        LazyColumn(
                            modifier = Modifier
                                // fix 关键必须用 weight(1f)，不能用 fillMaxSize()：
                                // 在 Column 里 fillMaxSize 会请求满高 → 列表溢出并
                                // 盖住顶部搜索框/取消按钮，所有点击都被列表拦截
                                // （用户反馈"点击搜索框删不了字、什么都点不动"）。
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            contentPadding = PaddingValues(bottom = 28.dp)
                        ) {
                            itemsIndexed(
                                results,
                                // fix 闪退key 必须全局唯一：id 可能为空或重复，
                                // 用「id+标题+下标」兜底，避免 LazyColumn key 冲突崩溃。
                                key = { index, c -> "${c.id}|${c.title}|$index" }
                            ) { _, card ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        // 用 pressScaleClickable：按下有轻微缩放，
                                        // 但不画灰色涟漪/长按背景（用户要求删掉）。
                                        .pressScaleClickable(rippleEnabled = false) { openResult(card) }
                                        .padding(vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .width(58.dp)
                                            .height(58.dp / 3f * 4.2f)
                                            .clip(RoundedCornerShape(5.dp))
                                            .background(Color(0xFFEFF1F4))
                                    ) {
                                        if (card.poster.isNotBlank()) {
                                            com.duck.acg.ui.SkeletonCoverImage(
                                                model = card.poster,
                                                contentDescription = card.title,
                                                modifier = Modifier.fillMaxSize(),
                                                contentScale = ContentScale.Crop
                                            )
                                        }
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = card.title,
                                            color = scheme.onSurface,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val infoLine = listOfNotNull(
                                            card.year.takeIf { it.isNotBlank() },
                                            dpKindLabel(card.kind).takeIf { it.isNotBlank() },
                                            card.director.takeIf { it.isNotBlank() }
                                        ).joinToString(" · ")
                                        if (infoLine.isNotBlank()) {
                                            Spacer(Modifier.height(4.dp))
                                            Text(
                                                text = infoLine,
                                                color = Color(0xFF9A9AA0),
                                                fontSize = 11.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        if (card.remarks.isNotBlank()) {
                                            Spacer(Modifier.height(3.dp))
                                            Text(
                                                text = card.remarks,
                                                color = Color(0xFF9A9AA0),
                                                fontSize = 11.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
    }
    }

    // 长按搜索历史 → 删除确认弹窗
    // 只能点「取消」关闭；点弹窗外会摇一下。
    pendingDelete?.let {
        DeleteConfirmDialog(
            onConfirm = {
                scope.launch { SearchHistoryStore.removeOne(context, it) }
                pendingDelete = null
            },
            onCancel = { pendingDelete = null }
        )
    }

    // 点「清空」→ 确认删除全部历史记录（复用同款确认弹窗）
    if (showClearHistoryConfirm) {
        DeleteConfirmDialog(
            message = "确认删除全部历史记录吗？",
            confirmText = "删除",
            onConfirm = {
                scope.launch { SearchHistoryStore.clear(context) }
                showClearHistoryConfirm = false
            },
            onCancel = { showClearHistoryConfirm = false }
        )
    }
}

// 搜索结果页分类筛选按钮：与播放页「讨论/详情」同款选中效果。
@Composable
private fun SearchFilterTab(
    text: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val color by animateColorAsState(
        targetValue = if (selected) Color(0xFF1C1C1E) else Color(0xFF8A8A8E),
        animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
        label = "searchFilterColor"
    )
    Column(
        // 不画涟漪（灰色遮罩）—— 用户要求搜索页不要长按灰块
        modifier = Modifier.pressScaleClickable(rippleEnabled = false, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = text,
            fontSize = 15.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = color
        )
        Spacer(Modifier.height(4.dp))
        Box(
            modifier = Modifier
                .height(2.dp)
                .width(20.dp)
                .background(if (selected) Color(0xFF1C1C1E) else Color.Transparent)
        )
    }
}

// dongpian content_kind → 中文类型名。
private fun dpKindLabel(kind: String): String = when (kind) {
    "anime" -> "动漫"
    "movie" -> "电影"
    "series" -> "电视剧"
    else -> ""
}

@Composable
fun MovieScreen(
    vm: AppViewModel,
    onOpenPlay: () -> Unit,
    // 页面是否处于前台可见。Pager 让本页常驻，不可见时应停掉周期定时器，
    // 避免后台整页重组抢主线程导致其它页面滑动掉帧。默认 true 保证其它调用点不受影响。
    active: Boolean = true
) {
    val scope = rememberCoroutineScope()
    // 实时网络状态：离线时各列表 Tab 显示「加载失败」而非死循环转圈。
    val net by vm.netState.collectAsState()
    // fix86 返回错页修复浏览状态（分类 Tab / 搜索词 / 搜索结果视图）存到
    // BrowseSession 单例，不再用 remember —— 从播放页返回时本页会被重建，
    // remember 会丢，用户就会「从电视剧进去、退回推荐页」。详见解 BrowseSession 注释。
    var draft by remember { mutableStateOf(BrowseSession.draft) }
    // 目录与封面全部提升到 BrowseSession（会话级）：
    // 从播放页返回时本页会重建，remember 会丢 → 封面先白一下、目录重新加载。
    var catalog by remember { mutableStateOf(BrowseSession.catalog) }
    // 追剧日历：本地硬编码真实国漫更新日历（WEEK_CALENDAR），不再走 bgm.tv。
    // 直接按星期构建 AnimeCard，秒出、不依赖外网。
    var calendarCards by remember {
        mutableStateOf(WEEK_CALENDAR.map { (title, wd) ->
            AnimeCard(
                title = title,
                cover = "",
                weekday = when (wd) {
                    1 -> "星期一"; 2 -> "星期二"; 3 -> "星期三"; 4 -> "星期四"
                    5 -> "星期五"; 6 -> "星期六"; else -> "星期日"
                },
                airDate = ""
            )
        })
    }
    var loading by remember { mutableStateOf(true) }
    var searching by remember { mutableStateOf(BrowseSession.inSearch) }
    var hits by remember { mutableStateOf<List<SearchHit>>(emptyList()) }
    var inSearch by remember { mutableStateOf(BrowseSession.inSearch) }
    // 搜索着陆页改由 MainScreen 根层渲染（见 openSearchLanding）。
    var error by remember { mutableStateOf<String?>(null) }
    // 搜索补拉到的封面（title → cover），与目录封面合并显示
    var coverOverrides by remember { mutableStateOf(BrowseSession.coverOverrides.toMap()) }
    // 横屏海报（title → banner），从 ZEY4K 的 vod_pic 拉取
    var bannerOverrides by remember { mutableStateOf(BrowseSession.bannerOverrides.toMap()) }
    // 分类 Tab：0=推荐 1=动漫 2=电影 3=电视剧。
    // ⚠️ 语义变更：fix88 起是「0=推荐 1=电影 2=电视剧」，现在在推荐与电影之间插入了
    // 「动漫」，旧的 1/2 整体后移到 2/3。BrowseSession.tab 里可能残留旧索引，
    // 这里只做范围钳制不做语义迁移：老索引最多让用户落在相邻 Tab 上（无崩溃），
    // 而一旦擅自 +1 迁移，新装的用户首次进入就会被顶到错的页签，得不偿失。
    var tab by remember { mutableIntStateOf(BrowseSession.tab.coerceIn(0, 3)) }
    // 搜索框占位改为轮播剧名：每 3 秒换一部，不再显示「搜索动漫」等分类提示。
    val hintPool = remember {
        (CAROUSEL + TODAY_PICK + RECENT_JP + HOT_BOARD)
            .filter { it.isNotBlank() }
            .distinct()
    }
    var hintIndex by remember { mutableIntStateOf(0) }
    LaunchedEffect(hintPool, active) {
        if (hintPool.isEmpty() || !active) return@LaunchedEffect
        while (true) {
            delay(3_000)
            hintIndex = (hintIndex + 1) % hintPool.size
        }
    }
    val searchHint = hintPool.getOrElse(hintIndex) { "搜索影视" }
    // dongpian 电影/电视剧目录与搜索结果
    var movieCatalog by remember { mutableStateOf(BrowseSession.movieCatalog) }
    var seriesCatalog by remember { mutableStateOf(BrowseSession.seriesCatalog) }
    // 封面预取要用（dpResolved watcher 里 enqueue Coil 请求）
    val context = androidx.compose.ui.platform.LocalContext.current
    // 今日推荐：dongpian 那几部的真实条目（title → DongpianCard），
    // 拿到用 dongpian 播放链路打开，没拿到才退回 ZEY4K 检索。
    // 改名为 dpResolved —— 现在轮播也共用这一份解析结果。
    // 首帧即把磁盘里已缓存的 dongpian 卡片合并进来：冷启动无需等网络就能
    // 直接显示正确封面（poster/backdrop），不再先显示目录旧封面再跳变。
    // 顺序：磁盘兜底 + 在线 session 覆盖（session 是本次启动联网拉到的最新值）。
    val dpSeed = remember {
        val wanted = (CAROUSEL + HOT_BOARD + TODAY_PICK + CN_ANIME_24 + ANIME_BANNER_POOL + RECENT_JP).distinct()
        // 回验磁盘缓存：旧版本曾把「另一部作品」的封面写进某个标题的 key
        // （如 key=「仙逆」却存了「仙逆剧场版 神临之战」的电影卡）。升级 APK 不清应用
        // 数据，这份错误映射会一直被灌进 dpResolved，而主解析/预取器都因「已在
        // dpResolved」而跳过纠正 → 错误封面永驻。这里用与解析同口径的 matchDpCard
        // 回验：缓存卡必须真是该标题的作品，否则丢弃、让其重新联网解析（并覆写磁盘）。
        val fromDisk = KazumiEngine.cachedDpCards(wanted)
            .filter { (title, card) ->
                val expect = CAROUSEL_DP_ALIAS[title]?.second
                    ?: if (title == JIANLAI_PICK) JIANLAI_DP_TITLE else title
                matchDpCard(listOf(card), expect) != null
            }
        val fromSession = BrowseSession.dpResolved.toMap()
        fromDisk + fromSession
    }
    var dpResolved by remember { mutableStateOf(dpSeed) }
    // 动漫 Tab：CN_ANIME_24 的封面 / 横版海报（走 ZEY4K 检索）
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
    // 注意这是页内会话级状态（remember，不跨页面保留）—— 属于有意的设计：
    // 目录封面失效多半是图床临时限流，下次进来应该重新给目录来源一次机会，
    // 而不是把它永久判死刑（永久判死会让该标题只剩搜索封面一条腿，
    // 一旦搜索也拉不到就彻底没图，正是「一时显示一时不显示」的另一半成因）。
    var badCatalogTitles by remember { mutableStateOf(BrowseSession.badCatalogTitles.toSet()) }
    // 正在重拉封面的标题（防抖：同标题进行中不重复发起）
    val retryingCovers = remember { androidx.compose.runtime.mutableStateListOf<String>() }

    // 状态回写：把页内状态同步进 BrowseSession（会话级单例）。
    //
    // 为什么要回写：下面这些状态在页内仍然是普通 `var`（方便既有代码
    // `coverOverrides = coverOverrides + (t to c)` 的写法不动），但要跨
    // 「进播放页 → 退出」的销毁重建存活，就必须让单例始终持有最新值。
    // 每个 LaunchedEffect 的 key 就是它观察的状态，值一变就同步一次。
    //
    // 只增不减：封面类状态按「并入」写（不删 key），避免某个来源临时为空
    // 时把已经拿到的封面抹掉（与 coverMemo 同一个防闪思路）。
    LaunchedEffect(coverOverrides) {
        for ((k, v) in coverOverrides) if (v.isNotBlank()) BrowseSession.coverOverrides[k] = v
    }
    LaunchedEffect(bannerOverrides) {
        for ((k, v) in bannerOverrides) if (v.isNotBlank()) BrowseSession.bannerOverrides[k] = v
    }
    LaunchedEffect(dpResolved) {
        for ((k, v) in dpResolved) BrowseSession.dpResolved[k] = v
        // 拿到 dongpian 条目（启动预拉 or 现场检索）后，立刻把封面/横版
        // 海报预取进 Coil 磁盘+内存缓存。这几部原图不小（实测兰香如故 385KB、
        // 交锋 904KB），「URL 在手」到「图能显示」中间还有一次完整下载 —— 电视剧页
        // 显得快只是因为那边用户先看过、图早已进缓存。这里后台预取后，用户还没滑到
        // 今日推荐，图就已经在缓存里了：滑到即秒出，与电视剧页同速。
        val loader = coil.Coil.imageLoader(context)
        val fresh = dpResolved.values
            .flatMap { listOf(it.poster, it.backdrop) }
            .filter { it.isNotBlank() }
        for (u in fresh) {
            val req = coil.request.ImageRequest.Builder(context)
                .data(u)
                .memoryCachePolicy(coil.request.CachePolicy.ENABLED)
                .diskCachePolicy(coil.request.CachePolicy.ENABLED)
                .build()
            loader.enqueue(req)
        }
    }
    LaunchedEffect(animeCovers) {
        for ((k, v) in animeCovers) if (v.isNotBlank()) BrowseSession.animeCovers[k] = v
    }
    LaunchedEffect(badCatalogTitles) {
        for (t in badCatalogTitles) if (t !in BrowseSession.badCatalogTitles) BrowseSession.badCatalogTitles.add(t)
    }
    LaunchedEffect(catalog) { if (catalog.isNotEmpty()) BrowseSession.catalog = catalog }
    LaunchedEffect(calendarCards) { if (calendarCards.isNotEmpty()) BrowseSession.calendarCards = calendarCards }
    LaunchedEffect(movieCatalog) { if (movieCatalog.isNotEmpty()) BrowseSession.movieCatalog = movieCatalog }
    LaunchedEffect(seriesCatalog) { if (seriesCatalog.isNotEmpty()) BrowseSession.seriesCatalog = seriesCatalog }
    LaunchedEffect(loadedKinds.value) {
        for (k in loadedKinds.value) if (k !in BrowseSession.loadedKinds) BrowseSession.loadedKinds.add(k)
    }

    // 封面加载失败 → 换搜索链路重新拉。
    //
    // 「一时显示一时不显示」修复这里有两个必须遵守的约束，否则封面会反复闪：
    // 1. 不要先把 coverOverrides 清掉再异步去拉。原来的写法是
    // `coverOverrides = coverOverrides - t` 立刻生效，而新封面要等
    // search() 往返之后才回来 —— 中间这段时间该标题的封面是空的，
    // 用户看到的就是「刚才还有图，现在变占位图了」。
    // 正确做法：拿到新封面后再原子覆盖，旧的留到最后一刻。
    // 2. 搜索要网络往返（数秒），期间 `merged` 里它的封面从有变无再变有，
    // 就是那个「闪」。所以失败时不清空，直接保持原样更好。
    fun retryCover(title: String) {
        val t = title.trim()
        if (t.isBlank() || t in retryingCovers) return
        retryingCovers.add(t)
        scope.launch {
            val dm84 = KazumiRules.all.firstOrNull { it.name == "ZEY" }
            val cover = dm84?.let {
                // 清掉该标题的旧搜索缓存，强制真正重查（否则会被旧结果短路）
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
        // 兜底：从目录（非搜索结果）点进播放页时，主动清掉 session 里
        // 可能残留的搜索态。正常路径上搜索框清空已会同步清理；这里再兜一层，
        // 防止任何遗漏路径让用户「退出播放页后被扔回旧搜索结果」。
        if (!inSearch) {
            BrowseSession.inSearch = false
            BrowseSession.searchKey = ""
        }
        AnimePlaySession.open(title, cover, query, startUrl, ruleName)
        onOpenPlay()
    }

    // 打开 souju6 的影片（电影/电视剧）：用官方系线路播放。
    fun openDongpian(card: DongpianCard, lineLabel: String = "1080P-官方S") {
        // 同上兜底。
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
            kind = card.kind,
            year = card.year,
            area = card.area,
            genre = card.genre,
            rating = card.score,
            hot = card.hits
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
        // Tab 顺序改为 推荐(0) 动漫(1) 电影(2) 电视剧(3)。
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
            // 推荐页原来只能搜到动漫，用户要求电影/电视剧也能搜。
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

    // 搜索着陆页不再渲染在本页（本页受导航栏预留高度挤压、底部撑不满），
    // 改由 MainScreen 在根层用 SideSlideCover 渲染（与下载管理/投屏覆盖页同一层）。
    // 这里只负责打开闸门：带上当前 Tab 的占位符。
    // 搜索逻辑已搬进搜索页内部（顶部搜索框 → 结果页 → 取消回来），
    // 不再回调本页的 runSearch。
    fun openSearchLanding() {
        SearchLandingGate.hint = searchHint
        SearchLandingGate.visible = true
    }

    // fix86 返回错页修复从播放页返回时本页被重建，若用户此前正在看搜索结果，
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
    // Tab 2=电影 3=电视剧。
    LaunchedEffect(tab) {
        if (tab != 2 && tab != 3) return@LaunchedEffect
        val kind = if (tab == 2) "movie" else "series"
        if (kind in loadedKinds.value) return@LaunchedEffect
        loadedKinds.value = loadedKinds.value + kind
        dpLoading = true
        dpError = null
        // 电影再多拉 9 部（33 → 42）；顺便剔除完全没有封面的条目
        // 电影多拉 6 部冗余：引擎会屏蔽个别条目（如「色戒」），
        // 多要几条保证网格数量不变，屏蔽后由其它热门电影顶上。
        val cards = runCatching { DongpianEngine.browse(kind, limit = if (kind == "movie") 48 else 33) }
            .onFailure { dpError = "目录加载失败" }
            .getOrDefault(emptyList())
            .withUsableCover()
        if (kind == "movie") movieCatalog = cards else seriesCatalog = cards
        // 修复：拉到空目录时把 kind 从 loadedKinds 撤掉 —— 否则这次偶发失败
        // （souju6 偶发限流返回空 cards）会被永久记住，之后切回该页签
        // 直接跳过不再拉，「电视剧页永远暂时没有内容」。空了就允许下次重拉。
        if (cards.isEmpty()) loadedKinds.value = loadedKinds.value - kind
        dpLoading = false
    }

    LaunchedEffect(Unit) {
        // 首屏引导只跑一次（跨页保留在 BrowseSession.bootstrapped）。
        //
        // 从播放页返回 / 切 Tab 回来时页面会重建，这个 LaunchedEffect 会再执行一次。
        // 之前没做门控 → 每次回来都重新 loadCatalog + 重拉所有封面，既是
        // 「封面先白一下」的成因，也是用户抱怨的"为啥还加载"。
        // 现在：已经引导过就直接进入（不再转圈、不再重拉），状态从 BrowseSession 恢复。
        if (BrowseSession.bootstrapped) {
            loading = false
            // 修复：上次 bootstrap 时目录偶发拉空（dmbus/souju6 偶发失败）
            // 会被「已引导」标记永久记住 —— 推荐页从此一直「暂时没有番剧」。
            // 目录为空时这里补拉一次，让空目录有机会自愈。
            if (catalog.isEmpty()) {
                runCatching { KazumiEngine.loadCatalog() }.getOrNull()?.let { catalog = it }
            }
            return@LaunchedEffect
        }
        loading = true
        error = null
        // 页面级兜底超时：即使底层因为任何原因没能及时返回，
        // 也保证这个转圈最多转 12 秒就结束 —— 要么显示内容，要么显示空态。
        // 旧行为是 loading 只由 loadCatalog() 的返回驱动，一旦它慢，
        // 页面就一直停在转圈（用户截图里的现象）。
        val job = async { runCatching { KazumiEngine.loadCatalog() }.getOrDefault(emptyList()) }
        // 追剧日历改用本地 WEEK_CALENDAR，无需网络加载，calJob 移除。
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
        // 追剧日历已用本地 WEEK_CALENDAR 初始化，无需等待网络结果。

        // fix142 抢时间轮播 + 热播榜封面 + 今日推荐条目，必须立刻并发发起，
        // 不能排在下面那段带 delay(6_000) 的封面补拉后面。
        //
        // 原来的顺序是：目录 → 封面补拉（含 6 秒 delay）→ 才轮到轮播/今日推荐。
        // 结果：首屏轮播要 6 秒后才开始拉图，今日推荐同理 ——
        // 用户的原话「怎么拉得这么慢，刷新了才显示」就是这么来的。
        // 现在把它提到最前面，与其他工作并行，互不阻塞。
        //
        // 这里统一成一个 dongpian 解析任务（[dpJob]）+ 一个 ZEY 封面任务（[hotJob]），
        // 两条清单（轮播 CAROUSEL / 今日推荐 TODAY_PICK）共用同一份结果，避免重复请求。
        val dpJob = async {
            // ── dongpian 解析 ──
            runCatching {
                // 优先用启动预拉好的动漫热门目录（BrowseSession.animeCatalog，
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
                // 启动预拉（MovieCatalogPrefetcher）可能已经从
                // seriesCatalog / movieCatalog 里把其中几部挑出来写进 dpResolved 了。
                // 这些直接用现成结果，不再发起任何网络请求。
                // 用户要求动漫封面全走 dongpian，同时防止
                // 短标题反向抢长标题封面（如"仙逆"抢"仙逆弑仙之战"）。
                val wanted = (CAROUSEL + HOT_BOARD + TODAY_PICK + CN_ANIME_24 + ANIME_BANNER_POOL + RECENT_JP + WEEK_CALENDAR_TITLES)
                    .distinct()
                    .filter { it !in dpResolved }
                // OkHttp 单 host 并发已放宽到 16（见 KazumiEngine.http），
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
                                // 仙逆剧场版 弑仙之战只存在于 movie 类目，按 movie 检索才能命中自身封面
                                title in MOVIE_DP_TITLES -> "movie"
                                // 这三部实测按电视剧（series）类目检索/目录匹配，保持原类目
                                title in SERIES_DP_TITLES -> "series"
                                // 其余全部按动漫类目（排行榜动漫同款）
                                else -> "anime"
                            }
                            val query = alias?.first ?: if (isJianlai) JIANLAI_QUERY else title
                            val expect = alias?.second ?: if (isJianlai) JIANLAI_DP_TITLE else title
                            var hit: DongpianCard? = null
                            // 1.  anime 类目：先扫刚拉的动漫热门目录
                            if (kind == "anime") {
                                hit = matchDpCard(animeCat, expect)
                            }
                            // 2.  series/movie：从预拉目录直取（fix227，与电视剧页同速）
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
                            // 3.  目录没有才逐条 q= 检索（云端爬虫检索慢，限并发）
                            if (hit == null) {
                                val hits = withTimeoutOrNull(4000) {
                                    runCatching { DongpianEngine.browse(kind, q = query, limit = 24) }
                                        .getOrDefault(emptyList())
                                } ?: emptyList()
                                hit = matchDpCard(hits, expect)
                            }
                            // 4.  series 最后扫一遍热门目录（服务端两个接口结果集不同）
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
                    // 落盘：下次冷启动首帧即可直接显示这些正确封面
                    KazumiEngine.saveDpCards(resolved)
                }
            }
        }
        // 删除原 hotJob（ZEY 旧封面预取）与 DM84 自动补拉：
        // 精选位已不再使用 ZEY/目录旧图，这两批请求纯属浪费，
        // 还会和 dongpian 检索抢并发，拖慢新封面到位速度。
        // ── 动漫 Tab：ZEY4K（日漫/国漫语境下它命中率更高）──
        // 与热播榜/今日推荐并行，不再受上面那段 delay(6_000) 影响。
        runCatching {
            val nivii = KazumiRules.all.firstOrNull { it.name == "ZEY4K" } ?: return@runCatching
            // 轮播候选取自身名单 ANIME_BANNER_POOL（竖版封面仍走 ZEY4K 兜底）；
            // 横版海报一律由 dongpian 动漫目录直配（见下方 dpResolved），不再用竖版图凑。
            val animeMissing = CN_ANIME_24
            if (animeMissing.isNotEmpty()) {
                KazumiEngine.ensureCovers(nivii, animeMissing) { t, c ->
                    animeCovers = animeCovers + (t to c)
                }
            }
        }

        // 等 dongpian 解析收尾（失败也不影响主流程）
        // dpJob 用总超时兜底：即使 dongpian 后端慢/异常，最多 15s 必定继续，
        // 绝不拖住主流程导致"一直卡住"。
        // 原 hotJob 已删（旧封面不再使用）。
        withTimeoutOrNull(15_000) { dpJob.await() }

        // 打标记：首屏引导完成。之后再进本页（从播放页返回、切 Tab 回来）
        // 直接走上面的快速返回分支，不再重拉。
        BrowseSession.bootstrapped = true
    }

    // 下拉刷新：首页目录重新拉一遍（番剧目录 + 电影/电视剧目录）。
    // 指示器/画面下沉/振动时序统一走 WaveBarsPullRefresh。
    // 把刷新逻辑抽成 refreshAction，下拉刷新与「加载失败」后的重试按钮共用。
    val refreshAction: suspend () -> Unit = {
        // 整体 12s 超时封顶：此前 DongpianEngine.browse 没有超时，
        // 网络挂死时 onRefresh 一直不返回 → WaveBarsPullRefresh 的 refreshing
        // 卡在 true → 顶部 4 根呼吸条「一直卡在那里跳动」几分钟。
        // withTimeoutOrNull 超时后放行（内部挂起点会抛取消），呼吸条最多跳 12s。
        val got = kotlinx.coroutines.withTimeoutOrNull(12_000) {
            // 1) 番剧目录
            // 下拉刷新必须强制走网络 —— 否则会直接命中
            // 刚加的磁盘/内存缓存，"刷新"变成什么都不做。
            runCatching { KazumiEngine.loadCatalog(forceRefresh = true) }.getOrNull()?.let { catalog = it }
            // 2) 电影/电视剧目录（当前 Tab 对应那个）
            // Tab 2=电影 3=电视剧。
            val kind = if (tab == 3) "series" else "movie"
            if (tab == 2 || tab == 3) {
                val cards = runCatching { DongpianEngine.browse(kind, limit = if (kind == "movie") 42 else 33) }
                    .getOrDefault(emptyList())
                    .withUsableCover()
                if (kind == "movie") movieCatalog = cards else seriesCatalog = cards
            }
            Unit
        }
        // 刷新后清掉错误文案：拿到数据时 when 分支自然离开 EmptyState；
        // 就算还是空，也让用户看到的是中性的「暂时没有番剧」而不是残留的失败提示。
        if (got != null && catalog.isNotEmpty()) error = null
    }
    Box(Modifier.fillMaxSize()) {
        com.duck.acg.ui.WaveBarsPullRefresh(
        onRefresh = { scope.launch { refreshAction() } }
    ) {

    Column(
        modifier = Modifier
            .fillMaxSize()
            // 首页大背景改为纯白（原来是 surfaceContainerLow 浅灰）。
            .background(Color.White)
            .windowInsetsPadding(WindowInsets.statusBars)
    ) {
        // 删掉顶部「首页」标题条，首屏直接从搜索行开始。
        // 顶部只留一点状态栏下的呼吸间距，避免搜索框贴着状态栏。
        Spacer(Modifier.height(12.dp))
        // placeholder 跟随 Tab：推荐可搜「动漫/电影/电视剧」，其余对应分类
        // Tab 1=动漫 2=电影 3=电视剧。
        // 搜索行：左边圆角方形输入框 + 右边独立的长方形圆角搜索按钮。
        // 输入框去掉描边、填浅灰；两者高度都调低；搜索按钮底色改灰。
        // 改用自绘搜索框（不用 AppTextField）：OutlinedTextField 内部有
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
                    // 清空/删空时必须同步清 BrowseSession：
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
                modifier = Modifier.weight(1f),
                onBoxClick = { openSearchLanding() }
            )
            Spacer(Modifier.width(8.dp))
            // —— 右：「筛选」按钮（黑色底、点击/长按都慢回弹）——
            // 按压反馈统一走 pressFeedbackClickable（标准临界阻尼、无过冲），
            // 与搜索落地页「搜索」、结果页「取消」共用同一套，手感完全一致。
            Box(
                modifier = Modifier
                    .height(40.dp)
                    // 首页右侧按钮改为「筛选」：打开筛选页。
                    .pressFeedbackClickable { FilterGate.visible = true }
                    .clip(RoundedCornerShape(5.dp))
                    .background(Color.Black)
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "筛选",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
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
            // 离线时统一显示「加载失败」，不白屏/不卡死转圈。
            if (!net.online) {
                LoadFailedState(
                    message = "网络未连接，请检查网络后重试",
                    onRetry = { scope.launch { refreshAction() } }
                )
            } else if (tab == 2 || tab == 3) {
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
                            // 同上：空态可滚 → 下拉刷新在任何状态下可用。
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                        ) {
                            EmptyState(
                                icon = Icons.Rounded.Theaters,
                                title = dpError ?: "暂时没有内容",
                                showIcon = false,
                                modifier = Modifier.align(Alignment.Center)
                            )
                        } else DongpianCatalogBody(
                            cards = list,
                            onOpen = { openDongpian(it) }
                        )
                    }
                }
            } else if (tab == 1) {
                // 动漫 Tab：热门国漫 24 部（轮播 + 3 列网格），走 ZEY4K。
                // 封面/横版海报全部优先排行榜（dongpian）素材：
                // dpResolved 的 poster/backdrop 覆盖 animeCovers / animeBanners。
                // 轮播海报改为与「推荐」页同一份数据管线（CAROUSEL + dpResolved）。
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
                    // 推荐页搜索现在同时覆盖动漫 + 电影 + 电视剧。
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
                        // 空态/失败态包一层可滚容器：让下拉刷新在任何状态下都能拉。
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                    ) {
                        EmptyState(
                            icon = Icons.Rounded.Theaters,
                            title = error ?: "暂时没有番剧",
                            showIcon = false,
                            modifier = Modifier.align(Alignment.Center)
                        )
                    }
                    else -> CatalogBody(
                        catalog = catalog,
                        calendarCards = calendarCards,
                        coverOverrides = coverOverrides,
                        bannerOverrides = bannerOverrides,
                        // startUrl 只对 DM84 有效（那串是 DM84 自己的详情页地址），
                        // 其它规则靠 title 重新检索；query 传 title 而非 URL。
                        onOpen = { openAnime(it.title, it.cover, it.title, it.airDate, "ZEY4K") },
                        badCatalogTitles = badCatalogTitles,
                        onCoverError = { retryCover(it) },
                        dpResolved = dpResolved,
                        // 猜你喜欢 + 封面直配读 BrowseSession 实时 State：启动预拉即使晚于本页组合，
                        // 电影/电视剧榜到位后也会自动重组刷新，不依赖用户手动切 tab。
                        dpCatalog = BrowseSession.seriesCatalog + BrowseSession.movieCatalog,
                        // 直接读 BrowseSession 的 Compose State：启动预拉即使晚于本页组合，
                        // 电影榜到位后也会自动重组刷新热播电影横排。
                        hotMovies = BrowseSession.movieCatalog.ifEmpty { movieCatalog },
                        onOpenDongpian = { openDongpian(it) }
                    )
                }
            }
        }
    }

    } // WaveBarsPullRefresh 内容结束

    } // Box 闭合

}

// 分类 Tab 行：推荐 | 动漫 | 电影 | 电视剧。
// （fix88 曾删除「动漫」，按要求加回，位置在推荐与电影之间。）
//
// fix128：选中态底色由「主色 12% 透明」改为灰色圆角方块；四个按钮统一固定宽度
// （原来的横向 padding 让文字多长按钮就多长，「电视剧」明显比「推荐」宽），
// 圆角从 18dp 降到 12dp，且四者共用同一个 shape 常量，保证圆角完全一致。
// fix129：圆角再降到 8dp（用户反馈「圆角度降低一点」）。
// fix131：去掉点击涟漪（indication = null）；选中态底色/文字色/字重走动画过渡。
// fix132：底色不再做渐变动画——之前从 Transparent 渐变到灰色，动画中途会经过
// 半透明中间态（看着像"中灰"），且新旧两个按钮在过渡期内同时带灰，切走的那一项
// 会留下"残影"。现在底色直接切换（干净利落），只保留文字颜色与字重的轻微过渡。
// 底色同时调浅到 #EFF0F3。
// 圆角统一到 5dp（与搜索框一致）。
// 四个固定宽度按钮整体左对齐时，「电视剧」右侧会空出一大块
// （72×4 + 6×3 = 306dp，屏宽扣掉左右 16dp 后还有富余）——用户反馈
// 「电视剧按钮右边留白这么多，左右两边要等边」。改为 `weight(1f)` 均分：
// 四个按钮等宽撑满整行，左右两端各自正好留 16dp，左右对称。
@Composable
private fun CategoryTabRow(tab: Int, onTab: (Int) -> Unit) {
    // 加了「动漫」，四个页签。
    // 不再用固定宽度，改为 weight 均分（见上面注释）。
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
            // 改名 fontWeightInt：原来叫 weight，与下面 Modifier.weight(1f)
            // 同名，虽然作用域不同不会真冲突，但读起来极容易误解。
            val fontWeightInt by animateIntAsState(
                targetValue = if (selected) 600 else 400,
                animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
                label = "tabWeight"
            )
            Box(
                modifier = Modifier
                    // weight 均分：四个按钮等宽、共同撑满整行，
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

// 接口里这些条目 poster_url 有值、但图片资源实际打不开（表现为灰块）：
// 直接不出现在列表里。
private val NO_COVER_TITLES = listOf("色戒", "色·戒", "现在就出发")

// 清洗 dongpian 卡片封面：接口里有些条目 poster / backdrop 都是空的
// （如电影「色戒」），列表里只会显示灰色胶片占位。统一处理：
// - 没有竖版封面但有横版海报 → 用横版顶上；
// - 两样都没有 → 直接从列表剔除，不出现灰块；
// - 已知图片资源失效的标题 → 直接剔除。
private fun List<DongpianCard>.withUsableCover(): List<DongpianCard> = mapNotNull { c ->
    val titleKey = c.title.replace(" ", "").replace("　", "").replace("·", "")
    if (NO_COVER_TITLES.any { titleKey.startsWith(it.replace("·", "")) }) return@mapNotNull null
    val cover = c.poster.ifBlank { c.backdrop }
    if (cover.isBlank()) null else c.copy(poster = cover)
}

// dongpian 电影/电视剧目录页：顶部轮播（横版海报）+ 网格列表（竖版封面）。
@Composable
private fun DongpianCatalogBody(
    cards: List<DongpianCard>,
    onOpen: (DongpianCard) -> Unit
) {
    val cols = gridColumns()
    // 封面加载失败不再移除条目：统一保留卡片、显示浅灰纯色块 + 文字（用户要求）。
    val shown = cards
    val banners = remember(shown) { shown.filter { it.backdrop.isNotBlank() }.take(5) }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (banners.isNotEmpty()) {
            item(key = "dp_banner") {
                DongpianBannerCarousel(items = banners, onOpen = onOpen)
            }
        }
        item(key = "dp_title") {
            // 电影/电视剧页这个标题保持「热播推荐」（用户只要求改推荐页那个）。
            AppText(text = "热播推荐", size = 16f, weight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp))
        }
        val rows = shown.chunked(cols)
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
                        onClick = { onOpen(card) },
                        // 封面失败不移除、不显示图标：只留浅灰块 + 文字
                        onCoverError = null
                    )
                }
                repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

// 电影/电视剧卡片里剧名下面那行小字。
//
// 用户要求：
// - 电视剧——去掉「更新至第 N 集」（集数详情在播放页的选集里就能看到，
// 列表上占一行反而显得乱）；
// - 电影——去掉「高清」两个字（souju6 的 remarks 常常就是「高清」「HD」这类空话，
// 对选片没信息量，留着只是噪音）。
//
// 补漏（用户截图圈了封面下的「全78集」）：「更新至第N集」的写法
// duck.13 就清掉了，但完结剧的「全78集 / 共78集 / 78集全」这类完结写法
// 一直漏网 —— 同属集数噪音，一并清掉，清完为空就整行不显示。
// 电影/电视剧的噪音模式其实一样，不再按 isSeries 分支。
private fun posterSubtitle(card: com.duck.acg.data.dongpian.DongpianCard): String {
    val raw = card.remarks.trim()
    val cleaned = raw
        // 「更新至第12集」「更新至012集」「已更新至第3集」等
        .replace(Regex("(已)?更新(至|到)\\s*第?\\s*\\d+\\s*集(全)?"), "")
        // 「更新至12集」「更新12集」
        .replace(Regex("(已)?更新(至|到)\\s*\\d+\\s*集(全)?"), "")
        .replace(Regex("(已)?更新(至|到)?\\s*\\d+\\s*[集话話]"), "")
        // 完结写法：「全78集」「全 78 集」「共78集」「78集全」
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

// dongpian 轮播：横版海报，自动翻页。
// 切换动画用淡入淡出：当前海报淡出、下一张淡入，不做横向平滑滑动。
@Composable
private fun DongpianBannerCarousel(
    items: List<DongpianCard>,
    onOpen: (DongpianCard) -> Unit
) {
    if (items.isEmpty()) return
    val realCount = items.size
    var currentPage by remember { mutableStateOf(0) }
    LaunchedEffect(items) {
        while (realCount > 1) {
            delay(3800)
            currentPage = (currentPage + 1) % realCount
        }
    }
    Column {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(bannerHeight())
                // 轮播圆角与搜索框一致（5dp）。
                .clip(RoundedCornerShape(5.dp))
                // 左右滑动切换海报：切页仍走 Crossfade 淡入淡出，滑动只负责改 currentPage。
                .pointerInput(realCount) {
                    var totalDrag = 0f
                    var switched = false
                    detectHorizontalDragGestures(
                        onDragStart = { totalDrag = 0f; switched = false },
                        onDragEnd = { },
                        onDragCancel = { }
                    ) { _, dragAmount ->
                        totalDrag += dragAmount
                        // 滑动超过 48px 切一页，一次拖动只切一次：
                        // 手指向左滑（dragAmount<0）看下一张，向右滑看上一张，循环。
                        if (!switched && kotlin.math.abs(totalDrag) > 48f) {
                            switched = true
                            currentPage = if (totalDrag < 0f) {
                                (currentPage + 1) % realCount
                            } else {
                                (currentPage - 1 + realCount) % realCount
                            }
                        }
                    }
                }
        ) {
            Crossfade(
                targetState = currentPage,
                animationSpec = tween(durationMillis = 650, easing = FastOutSlowInEasing),
                label = "dpBannerFade"
            ) { page ->
                val item = items[page % maxOf(realCount, 1)]
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        // 长按缩放不把圆角拉直：clip 放在缩放层内部裁剪。
                        .pressScaleClickable(clipShape = RoundedCornerShape(5.dp)) { onOpen(item) }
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
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center
        ) {
            items.forEachIndexed { i, _ ->
                // 淡入淡出轮播：圆点按 currentPage 高亮，宽度/颜色走动画。
                val active = currentPage == i
                val dotWidth by animateDpAsState(
                    targetValue = if (active) 14.dp else 6.dp,
                    animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
                    label = "dpDotW$i"
                )
                val dotColor by animateColorAsState(
                    targetValue = if (active) Color(0xFF1C1C1E)
                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.28f),
                    animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
                    label = "dpDotC$i"
                )
                Box(
                    modifier = Modifier
                        .padding(horizontal = 3.dp)
                        .size(dotWidth, 6.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                )
            }
        }
    }
}
// dongpian 搜索结果网格。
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
    val rows = items.chunked(gridColumns())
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
                repeat(gridColumns() - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

// 首页「筛选」页：类型 / 地区 / 题材 / 年份 / 排序。
//
// 数据来自 dongpian trending 目录（动漫 + 电影 + 电视剧各 50 条），
// 选中条件后在本地过滤（接口本身不支持地区/年份参数），点「确定筛选」看结果。
// 与搜索页互不影响：搜索页里的按钮仍然是「搜索」。
// 筛选池进程级缓存。
//
// 筛选页由 `if (FilterGate.visible)` 控制，每次关闭都会离开组合、丢掉 remember 的
// pool —— 于是每次打开都要重新赌 15 个并发请求全部成功，这就是「进入筛选页面
// 有时候没有剧」的主因之一。缓存上次成功结果后，进页面先秒出，再后台刷新。
private object FilterPoolCache {
    @Volatile var items: List<DongpianCard> = emptyList()
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FilterScreen(
    online: Boolean,
    onBack: () -> Unit,
    onOpenPlay: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    var kind by remember { mutableStateOf("全部") }
    var area by remember { mutableStateOf("全部") }
    var genre by remember { mutableStateOf("全部") }
    var year by remember { mutableStateOf("全部") }
    var sort by remember { mutableStateOf("热度") }
    // 先用缓存秒出，避免每次打开都白屏等一轮网络
    var pool by remember { mutableStateOf(FilterPoolCache.items) }
    var loading by remember { mutableStateOf(FilterPoolCache.items.isEmpty()) }
    var retryKey by remember { mutableIntStateOf(0) }
    // 区分「筛选条件太严」和「这次真没加载到」，后者给重试入口
    var loadFailed by remember { mutableStateOf(false) }

    // 拉一次三分类 trending 作为筛选池。
    // online 纳入 key：网络状态初始为 false，若进页面那一刻还没就绪，
    // 原来会直接 return 留下空池，且网络恢复后不会重拉 —— 表现为「有时没剧」。
    LaunchedEffect(retryKey, online) {
        if (!online) {
            loading = false
            if (pool.isEmpty()) loadFailed = true
            return@LaunchedEffect
        }
        loading = true
        loadFailed = false
        // 筛选池大幅扩容：目标每个类型 ≥100 部、总量 ≥500 部，且每个国家都有动漫/电影/电视剧。
        // souju6 的 trending 每个类目每页仅 ~20-50 条、page3+ 恒空，单靠 trending 拉不够；
        // 但它支持按 q 关键词搜索，且「国家名 × 类型」能精准命中（实测 中国150/美国117/日本135/韩国57）。
        // 所以：trending 多时间窗 + 按国家×类型搜索 并发拉取，合并去重。
        // 并发限流 6，既拉得多又不打满 OkHttp 单 host 上限（16）。
        val gate = Semaphore(6)
        val kinds = listOf("anime", "movie", "series")
        val fetched = kotlinx.coroutines.coroutineScope {
            val jobs = ArrayList<kotlinx.coroutines.Deferred<List<DongpianCard>>>()
            // 1) trending：三类 × 三个时间窗 × 2 页，尽量多收热门条目
            for (kindKey in kinds) {
                for (window in listOf("all", "month", "week")) {
                    for (p in 1..2) {
                        jobs += async {
                            gate.withPermit {
                                runCatching {
                                    DongpianEngine.browseTrending(kindKey, window, p, 50)
                                }.getOrDefault(emptyList())
                            }
                        }
                    }
                }
            }
            // 2) 按国家×类型搜索：保证每个国家在每个类型下都有片（修复「选美国只有电影」）
            // 词用实测能命中的：中国（覆盖大陆国产日韩以外）、美国、日本、韩国、泰国、欧洲
            // 每个词拉 2 页，把每个国家每个类型收得更全（用户反馈「选日本才几部」）。
            for (word in listOf("中国", "美国", "日本", "韩国", "泰国", "欧洲")) {
                for (kindKey in kinds) {
                    for (p in 1..2) {
                        jobs += async {
                            gate.withPermit {
                                runCatching {
                                    DongpianEngine.browse(kindKey, q = word, page = p, limit = 50)
                                }.getOrDefault(emptyList())
                            }
                        }
                    }
                }
            }
            // 3) 宽泛动漫词补充：实测「动漫/动画」稳定返回 50 条/页，
            // 能补进大量按国家名搜不到、但确实是日漫的番剧。
            for (word in listOf("动漫", "动画")) {
                for (p in 1..2) {
                    jobs += async {
                        gate.withPermit {
                            runCatching {
                                DongpianEngine.browse("anime", q = word, page = p, limit = 50)
                            }.getOrDefault(emptyList())
                        }
                    }
                }
            }
            jobs.flatMap { it.await() }
        }
        // 已删除「83 部日漫逐部联网检索」慢路径（每部 4s、是进页面卡的主因）。
        // 上面按国家搜索已覆盖日本动漫，无需再逐部检索。
        val fresh = fetched
            .distinctBy { it.id.ifBlank { it.title } }
            // 筛选结果里不再出现「拉不到封面」的灰块
            .withUsableCover()

        if (fresh.isNotEmpty()) {
            // 与旧缓存合并去重：本次某些请求失败也不会丢失之前收录的片，
            // 多次进入筛选页会越积越全，避免「每次只有几部」。
            val merged = (FilterPoolCache.items + fresh)
                .distinctBy { it.id.ifBlank { it.title } }
            pool = merged
            FilterPoolCache.items = merged
        } else if (pool.isEmpty()) {
            // 本次全部落空且没有缓存：如实标记失败并给重试按钮，不再伪装成「没有符合条件的作品」
            loadFailed = true
        }
        // 本次落空但已有缓存：保留旧列表，不闪白、不误报
        loading = false
    }

    val results = remember(pool, kind, area, genre, year, sort) {
        val areaKeys = listOf("中国", "大陆", "国产", "日本", "美国", "韩国", "香港", "台湾")
        val yearNum = { c: DongpianCard -> c.year.take(4).toIntOrNull() ?: 0 }
        pool.asSequence()
            .filter { c ->
                when (kind) {
                    "动漫" -> c.kind == "anime"
                    "电影" -> c.kind == "movie"
                    "电视剧" -> c.kind == "series"
                    else -> true
                }
            }
            .filter { c ->
                when (area) {
                    "全部" -> true
                    "国产" -> areaKeys.take(5).any { c.area.contains(it) } ||
                        c.area.contains("香港") || c.area.contains("台湾")
                    "其他" -> c.area.isNotBlank() && areaKeys.none { c.area.contains(it) }
                    else -> c.area.contains(area)
                }
            }
            .filter { c -> genre == "全部" || c.genre.contains(genre) }
            .filter { c ->
                when (year) {
                    "全部" -> true
                    else -> c.year.contains(year)
                }
            }
            .sortedWith(
                when (sort) {
                    "评分" -> compareByDescending<DongpianCard> { it.score.toDoubleOrNull() ?: 0.0 }
                    "最新" -> compareByDescending<DongpianCard> { yearNum(it) }
                    else -> compareByDescending<DongpianCard> { it.hits.toDoubleOrNull() ?: 0.0 }
                }
            )
            .toList()
    }
    // 封面加载失败不再移除条目：统一保留卡片、显示浅灰纯色块（只显示文字）。
    val rows = results.chunked(gridColumns())

    fun openCard(card: DongpianCard) {
        AnimePlaySession.open(
            title = card.title,
            cover = card.poster.ifBlank { card.backdrop },
            query = card.id.ifBlank { card.title },
            startUrl = "",
            ruleName = "DONGPIAN:1080P-官方S",
            kind = card.kind,
            year = card.year,
            area = card.area,
            genre = card.genre,
            rating = card.score,
            hot = card.hits
        )
        onOpenPlay()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.White)
            .windowInsetsPadding(WindowInsets.statusBars)
    ) {
        // 顶栏与其他页面完全同款（BackTopBar）：同高度（52dp）、同返回按钮
        // 位置（左右 8+10dp）、同标题样式 —— 之前自绘的 48dp 顶栏返回按钮
        // 位置和粗细都与其他页面对不上（用户反馈）。
        BackTopBar(title = "筛选", onBack = onBack, background = Color.White)

        // 筛选条件 + 结果同页：条件下面直接铺剧集网格
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp)
        ) {
            item(key = "f_kind") {
                FilterOptionRow("类型", listOf("全部", "动漫", "电影", "电视剧"), kind) { kind = it }
            }
            item(key = "f_area") {
                FilterOptionRow("地区", listOf("全部", "国产", "日本", "美国", "韩国", "其他"), area) { area = it }
            }
            item(key = "f_genre") {
                FilterOptionRow(
                    "题材",
                    listOf("全部", "热血", "玄幻", "科幻", "悬疑", "喜剧", "爱情", "动作"),
                    genre
                ) { genre = it }
            }
            item(key = "f_year") {
                FilterOptionRow(
                    "年份",
                    listOf("全部", "2026", "2025", "2024", "2023", "2022", "2021"),
                    year
                ) { year = it }
            }
            item(key = "f_sort") {
                FilterOptionRow("排序", listOf("热度", "评分", "最新"), sort) { sort = it }
            }

            // 结果区：紧跟筛选条件
            item(key = "f_gap") {
                Spacer(Modifier.height(16.dp))
            }

            when {
                !online -> item(key = "f_offline") {
                    Box(Modifier.fillMaxWidth().height(280.dp)) {
                        LoadFailedState(onRetry = { retryKey++ })
                    }
                }
                loading -> item(key = "f_loading") {
                    // 与推荐/电影/电视剧页同一个加载动画：黑色圆形
                    Box(Modifier.fillMaxWidth().height(180.dp)) {
                        CenterLoading()
                    }
                }
                // 加载确实失败时给明确提示 + 重试，不再伪装成「筛不到」
                results.isEmpty() && loadFailed -> item(key = "f_failed") {
                    Column(
                        modifier = Modifier.fillMaxWidth().height(180.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text("剧集加载失败，请重试", color = Color(0xFF8A8A8E), fontSize = 13.sp)
                        Spacer(Modifier.height(8.dp))
                        TextButton(onClick = { retryKey++ }) {
                            Text("重新加载", color = MaterialTheme.colorScheme.primary, fontSize = 14.sp)
                        }
                    }
                }
                results.isEmpty() -> item(key = "f_empty") {
                    Box(Modifier.fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) {
                        Text("没有符合条件的作品", color = Color(0xFF8A8A8E), fontSize = 13.sp)
                    }
                }
                else -> items(rows, key = { row -> "fr_" + row.joinToString { it.id } }) { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        row.forEach { card ->
                            AnimePoster(
                                title = card.title,
                                cover = card.poster,
                                subtitle = posterSubtitle(card),
                                modifier = Modifier.weight(1f),
                                onClick = { openCard(card) },
                                // 封面失败不移除、不显示图标：只留浅灰块 + 文字
                                onCoverError = null
                            )
                        }
                        repeat(gridColumns() - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

// 筛选条件行：左侧灰色小标签 + 右侧单行选项（放不下就横向滑出屏幕，不换行）。
// 选中效果与播放页「详情 / 讨论」页签一致：文字加深 + 底部胶囊短横条，无点击水波纹。
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FilterOptionRow(
    title: String,
    options: List<String>,
    selected: String,
    onSelect: (String) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = title,
            color = Color(0xFF8A8A8E),
            fontSize = 13.sp,
            modifier = Modifier
                .width(42.dp)
                .padding(top = 5.dp)
        )
        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            options.forEach { option ->
                val on = option == selected
                // 切换选中项时颜色/胶囊渐入渐出，和播放页页签同名过渡
                val textColor by animateColorAsState(
                    targetValue = if (on) Color(0xFF1C1C1E) else Color(0xFF6B6B70),
                    animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
                    label = "filterOptionColor"
                )
                val pillAlpha by animateFloatAsState(
                    targetValue = if (on) 1f else 0f,
                    animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
                    label = "filterOptionPill"
                )
                Column(
                    modifier = Modifier
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { onSelect(option) }
                        .padding(horizontal = 1.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = option,
                        color = textColor,
                        fontSize = 14.sp,
                        fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal,
                        modifier = Modifier.padding(top = 4.dp, bottom = 1.dp)
                    )
                    Box(
                        modifier = Modifier
                            .height(2.dp)
                            .width(18.dp)
                            .clip(RoundedCornerShape(percent = 50))
                            .background(Color(0xFF1C1C1E).copy(alpha = pillAlpha))
                    )
                }
            }
        }
    }
}

// 「热播榜」——用户点名的三部，顺序固定，只要这三部。
//
// 轮播 + 下方网格都用这一份（轮播=这 3 部，网格=这 3 部）。
// 素材走 ZEY4K（jiong 源）检索，banner 用横版 vod_pic。
internal val HOT_BOARD: List<String> = listOf(
    "仙逆",
    "仙逆剧场版 弑仙之战",
    "光阴之外",
    "斗破苍穹",
    "凡人修仙传",
    "吞噬星空",
    "完美世界"
)

// 搜索着陆页热搜词（本地预置，后续可换后端接口）。
// 展示在搜索页「热搜榜」区，带排名序号。
internal val HOT_SEARCH_KEYWORDS: List<String> = listOf(
    "斗破苍穹",
    "完美世界",
    "吞噬星空",
    "斗罗大陆",
    "遮天",
    "凡人修仙传",
    "庆余年",
    "甄嬛传",
    "狂飙",
    "鬼吹灯",
    "时光代理人",
    "伍六七"
)

// 热搜榜条目缓存（进程级）：keyword → dongpian 卡片（封面 + 热度）。
// 搜索着陆页首次打开时异步填充，之后不再重复请求。
object HotSearchCovers {
    val map = mutableStateMapOf<String, DongpianCard>()
}

// 热搜榜真实榜单缓存（进程级）：dongpian trending 目录按热度
// 降序取前 12 的卡片。热度是万级真热度（搜索接口的 heat_value 只有几百），
// 封面 / 年份 / 类型 / 导演齐全。空 = 尚未拉取或失败（走关键词兜底路径）。
object HotSearchBoard {
    var list by mutableStateOf<List<DongpianCard>>(emptyList())
}

// 搜索着陆页闸门：着陆页由 MainScreen 在根层渲染
// （用户反馈：着陆页放在 Pager 内容层时底部被导航栏预留高度顶起来、
// 撑不满整屏）。MovieScreen 打开闸门并带上占位符与搜索回调；
// MainScreen 读 visible 渲染 SideSlideCover 并隐藏底部导航栏。
object SearchLandingGate {
    var visible by mutableStateOf(false)
    var hint by mutableStateOf("搜索影视")
}

// 首页「筛选」页闸门：与搜索页一样由 MainScreen 根层渲染
// （SideSlideCover 侧滑进出），MovieScreen 只负责打开。
object FilterGate {
    var visible by mutableStateOf(false)
}

// 热度格式化：56678.87 → 「5.7万」；不足 1 万显示整数原值。
// 用于热搜榜条目名称下方的灰色热度小标签。
internal fun formatHotCount(raw: String): String {
    val n = raw.toDoubleOrNull() ?: return raw
    if (n < 10000) return n.toInt().toString()
    val w = n / 10000
    val s = if (w >= 100) {
        String.format(java.util.Locale.US, "%.0f", w)
    } else {
        String.format(java.util.Locale.US, "%.1f", w).removeSuffix(".0")
    }
    return "${s}万"
}

// 推荐页顶部轮播——用户点名的五部，顺序固定。
//
// 与 [HOT_BOARD]（下方「热播榜」网格）是两份独立清单：
// 轮播现在额外多了「交锋」「我不是大师」「生化危机：暴发夜」，
// 而下方热播榜仍只展示原三部。
//
// 素材来源逐条实测后确定（见 [CAROUSEL_DONGPIAN]）：
// 仙逆 / 光阴之外          → ZEY4K（回退 ZEY / dongpian）
// 交锋                      → 1080P-官方Z（dongpian series）★ 用户指定
// 我不是大师                → dongpian（ZEY/ZEY4K 均搜不到，用户确认改源）
// 生化危机：暴发夜           → dongpian（ZEY 只有「无尽黑暗」等且封面 403，用户确认改源）
internal val CAROUSEL: List<String> = listOf(
    "仙逆",
    "交锋",
    "光阴之外",
    "我不是大师",
    "生化危机：暴发夜"
)

// 轮播里必须走 dongpian 源的标题。
// 其余走 ZEY4K（拉不到时引擎内部再退回 ZEY）。
//
// ⚠️ 这三部是实测后才归到 dongpian 的，不是随手写的：
// - 交锋        —— ZEY(dmbus) 搜索 0 条，dongpian `[series] 交锋` poster=True
// - 我不是大师  —— ZEY(dmbus) 搜索 0 条，dongpian `[series] 我不是大师` poster=True
// - 生化危机：暴发夜 —— ZEY 只搜到「无尽黑暗/复仇/诅咒/恶化」且多数封面 403；
// dongpian `[movie] 生化危机:爆发夜` poster=True
private val CAROUSEL_DONGPIAN: List<String> = listOf(
    "交锋", "我不是大师", "生化危机：暴发夜"
)

// 轮播里这几个标题在 dongpian 站内的检索词 / 实际条目名不同，单独映射。
// key = 展示标题，value = q= 检索词 to 期望在结果里匹配的标题。
internal val CAROUSEL_DP_ALIAS: Map<String, Pair<String, String>> = mapOf(
    // 站内用的是半角冒号「生化危机:爆发夜」，展示名保留用户写法的全角冒号
    "生化危机：暴发夜" to ("生化危机" to "生化危机:爆发夜"),
    // 仙逆电影有「弑仙之战」「神临之战」两部完全不同的作品，封面各不相同，必须分开匹配、绝不能串台。
    // - 「仙逆剧场版 弑仙之战」—— 站内 movie 类目条目即此名（poster 26/26bb…），
    // 只能按 movie 类目检索命中；anime 类目查不到它，会被回退/误抓到神临之战封面。
    // - 「仙逆剧场版 神临之战」—— 另一部独立电影（anime/movie 同名、封面不同）。
    // 这里展示名与站内条目名完全一致，expect 直接用自身，避免误抓神临之战。
    "仙逆剧场版 弑仙之战" to ("仙逆剧场版 弑仙之战" to "仙逆剧场版 弑仙之战")
)

// 「今日推荐」——用户点名的六部。
//
// 数据来源分两路（已在真机接口上逐条验证）：
// - [TODAY_DONGPIAN] 里的 4 部走 dongpian（1080P-官方Z）：
// 兰香如故 / 我不是大师 / 交锋  → kind=series 检索；
// 剑来第二季                      → kind=anime  检索，站内条目名为「剑来 第2季」。
// ⚠️「交锋」用 q= 检索拿不到，必须扫描 series 的热门目录（trending）才命中 ——
// 这不是"没有"，而是两个接口返回的是不同结果集。
// - 剩下 2 部（牧神记 / 大夏守墓人）走 ZEY4K 检索。
internal val TODAY_PICK: List<String> = listOf(
    "兰香如故", "我不是大师", "交锋", "剑来第二季", "牧神记", "大夏守墓人"
)

// 今日推荐里走 dongpian 源的标题（其余走 ZEY4K）。
private val TODAY_DONGPIAN: Set<String> = setOf(
    "兰香如故", "我不是大师", "交锋", "剑来第二季"
)

// dongpian 解析里保持走电视剧（series）类目的三部（实测匹配依据都在 series）。
internal val SERIES_DP_TITLES: Set<String> = setOf(
    "兰香如故", "我不是大师", "交锋"
)

// dongpian 解析里保持走电影（movie）类目的作品。
// 「仙逆剧场版 弑仙之战」只存在于 movie 类目（anime 类目查不到），必须按 movie 检索，
// 否则会回退/误抓到「神临之战」封面。
internal val MOVIE_DP_TITLES: Set<String> = setOf(
    "仙逆剧场版 弑仙之战"
)

// 「剑来第二季」在 dongpian 站内的实际条目名 / 检索词不同，单独映射。
// 检索词用于 q=，期望标题用于在返回列表里精确取条。
internal const val JIANLAI_PICK = "剑来第二季"
internal const val JIANLAI_QUERY = "剑来"
internal const val JIANLAI_DP_TITLE = "剑来 第2季"

// 「动漫」Tab 的热门国漫 24 部（顺序即展示顺序）。
//
// ## 为什么硬编码而不是取站方目录
// 实测 ZEY4K 的 category 接口按「动漫」取回来的 24 条几乎全是动态漫 / AI漫剧
// （如「时停千年，我的循环系统·动态漫」），不是正经国漫；按 tid=1 取又是日漫。
// 拿不到一份可用的国漫目录，所以改为固定名单 + 逐条检索（实测 23/24 命中，封面齐全）。
//
// 顶部轮播取前 5 部（横版海报），网格展示全部 24 部（竖版封面）。
internal val CN_ANIME_24: List<String> = listOf(
    "斗破苍穹", "凡人修仙传", "吞噬星空", "完美世界", "仙逆", "遮天",
    "沧元图", "斗罗大陆", "神印王座", "武动乾坤", "剑来", "师兄啊师兄",
    "大夏守墓人", "牧神记", "诛仙", "仙逆剧场版 弑仙之战", "光阴之外",
    "炼气十万年", "百炼成神", "绝世唐门", "西行纪", "一念永恒", "灵笼", "仙武传",
    // 底部再加 9 部热门国漫
    "画江湖之不良人", "秦时明月", "星辰变", "神墓", "镇魂街",
    "时光代理人", "雾山五行", "斩神", "眷思量"
)

// 「今日推荐」每天 7:30 自动轮换 —— 轮换池复用 [CN_ANIME_24]。
// 这些剧名全部在封面解析的 wanted 列表（prefetchWanted / dpJob / diskCovers）里，
// 无论轮换到哪一部，dpResolved / dpCatalog / 磁盘缓存都有它的封面，不会出现空图。
// 每批 6 部，按"天序号"顺序前进，循环往复。
private val TODAY_ROTATE_POOL: List<String> = CN_ANIME_24

// 当天批次序号：以本地时间每天 07:30 为分界（7:30 之前算前一天）。
private fun todayBatchKey(cal: java.util.Calendar = java.util.Calendar.getInstance()): Int {
    val c = cal.clone() as java.util.Calendar
    val h = c.get(java.util.Calendar.HOUR_OF_DAY)
    val m = c.get(java.util.Calendar.MINUTE)
    if (h < 7 || (h == 7 && m < 30)) c.add(java.util.Calendar.DATE, -1)
    return c.get(java.util.Calendar.YEAR) * 1000 + c.get(java.util.Calendar.DAY_OF_YEAR)
}

// 取当天要展示的 6 部剧（顺序随批次循环推进）。
private fun todayPickFor(now: java.util.Calendar = java.util.Calendar.getInstance()): List<String> {
    val pool = TODAY_ROTATE_POOL
    if (pool.isEmpty()) return TODAY_PICK
    val batches = (pool.size + 5) / 6
    val batch = java.lang.Math.floorMod(todayBatchKey(now), batches)
    val start = batch * 6
    return (0 until 6).map { pool[(start + it) % pool.size] }
}

// 「动漫」Tab 顶部轮播的动漫候选项（只放国漫/日漫，绝不混电影电视剧）。
//
// ## 为什么单独一份名单
// 之前借用了「推荐」页的 [CAROUSEL]，里面「交锋 / 我不是大师 / 生化危机：暴发夜」
// 是电视剧/电影 —— 动漫页拉这三部的海报属于串台，用户明确指出来了。
//
// ## 选片依据（逐条联网核验，2026-10）
// 名单全部取自 souju6 `kind=anime` 的热门榜（同一次请求，非逐条搜索），
// 且每条都确认 `backdrop_url` 返回 200 / image/webp，
// 保证轮播图不会出现"有名字没图"的空档。顺序即展示顺序。
//
// 与 [CN_ANIME_24]（下方 24 部网格）刻意错开：手机竖屏一次只露出 1 张，
// 5 张里放 5 部不同的热门国漫，观感更像"换了一批"而不是重复网格里的前 5 部。
internal val ANIME_BANNER_POOL: List<String> = listOf(
    "凡人修仙传", "斗破苍穹", "吞噬星空", "完美世界", "遮天",
    "牧神记", "沧元图", "师兄啊师兄", "大主宰年番", "灵笼",
    "斩神之凡尘神域 第2季", "剑来 第2季", "一念永恒 完结季 第4季",
    "时光代理人 第3季", "诛仙 第4季", "灵境行者", "大夏守墓人", "武动乾坤"
)

// 动漫 Tab 顶部轮播实际展示几部（从 [ANIME_BANNER_POOL] 顺序取到图的前 N 部）。
private const val ANIME_BANNER_COUNT = 5

// 「近期更新」的固定片单：24 部高人气 / 高评分的日本动漫。
//
// ## 为什么不再直接从 DM84 目录里取
// 旧实现是「拿 DM84 首页目录的前 24 条」，但目录是站方的更新流，
// 里面混了大量国产动漫，日漫比例不可控，也无法保证每次都稳定。
// 用户明确要求换成热门高分日漫，所以改为固定片单 + 检索匹配：
// 每次进页面都是这 24 部、顺序固定，只把缺封面/缺条目的现补。
//
// 顺序即展示顺序（大致按人气/口碑排列），改动这里就等于改推荐位。
internal val RECENT_JP: List<String> = listOf(
    "咒术回战", "鬼灭之刃", "进击的巨人", "间谍过家家",
    "葬送的芙莉莲", "我推的孩子", "孤独摇滚", "药屋少女的呢喃",
    "地狱乐", "链锯人", "赛马娘", "辉夜大小姐想让我告白",
    // 注：原来这里是「Re:从零开始的异世界生活」，实测 DM84 搜不到该站条目
    // （搜索 0 结果，封面永远拉不到），用户要求换成别的 —— 换为紫罗兰永恒花园
    // （同样高人气高评分，且已实测站内有条目、封面齐全）。
    "紫罗兰永恒花园", "关于我转生变成史莱姆这档事",
    "盾之勇者成名录", "刀剑神域", "排球少年", "蓝色监狱",
    "胆大党", "夏日重现", "文豪野犬", "天官赐福",
    "名侦探柯南", "海贼王",
    // 按要求在底部再加 9 部
    // 「无职转生」实测拉不到封面，换成站内有封面的「死神」
    "我独自升级", "死神", "国王排名", "灵能百分百", "东京复仇者",
    "火影忍者", "妖精的尾巴", "一拳超人", "黑子的篮球"
)

// 筛选页「动漫 + 日本」专项日漫名单：在 RECENT_JP 基础上再扩充一批热门高评分、
// 观众耳熟能详的日漫，保证筛选结果足够丰富。逐部联网检索、只留有封面的条目，
// 因此即使个别在站内搜不到也不会显示灰块；能搜到的都能正常观看。
internal val FILTER_JP_ANIME: List<String> = (RECENT_JP + listOf(
    "进击的巨人 最终季", "鬼灭之刃 柱训练篇", "咒术回战 第二季",
    "死神 千年血战篇", "名侦探柯南", "毛利小五郎", "柯南 绀碧之棺",
    "攻壳机动队", "银魂", "钢之炼金术师", "全职猎人", "东京喰种",
    "进击的巨人", "你的名字", "铃芽之旅", "天气之子", "秒速五厘米",
    "千与千寻", "龙猫", "天空之城", "幽灵公主", "哈尔的移动城堡",
    "咒术回战 怀玉·玉折", "电锯人", "间谍过家家 第二季", "葬送的芙莉莲 第二季",
    "药屋少女的呢喃 第二季", "忍者之家", "迷宫饭", "魔都精兵的奴隶",
    "摇曳露营", "紫罗兰永恒花园", "四月是你的谎言", "未闻花名",
    "clannad", "air", "kanon", "青春猪头少年", "我的青春恋爱物语果然有问题",
    "路人女主的养成方法", "辉夜大小姐想让我告白 初恋篇"
)).distinct()

// 追剧日历：当前在更的热门国产动漫，按真实更新日（星期）分组。
//
// 数据来源：用户提供的会员（SVIP）更新日程（2026-11），一部动漫只归到它真实更新的那一天，
// 不做跨天轮询。只保留实测能拉到封面 + 剧集的热门国漫（冷门的几个源都搜不到，已剔除）。
// 每天 5 部，一行放得下右侧多出的部分靠横滑。
//
// weekday 用数字 1~7（周一到周日），在构建 AnimeCard 时转成「星期一」..「星期日」。
internal val WEEK_CALENDAR: List<Pair<String, Int>> = listOf(
    // 周一
    "吞噬星空" to 1, "百炼成神" to 1, "牧神记" to 1, "神印王座" to 1,
    "武动乾坤" to 1,
    // 周二
    "遮天" to 2, "剑来" to 2, "诛仙" to 2, "大主宰" to 2,
    "师兄啊师兄" to 2,
    // 周三
    "一念永恒" to 3, "灵境行者" to 3, "时光代理人" to 3, "大夏守墓人" to 3,
    "仙武传" to 3,
    // 周四
    "完美世界" to 4, "大理寺日志" to 4, "星辰变" to 4, "灵剑尊" to 4,
    "九天玄帝诀" to 4,
    // 周五
    "沧元图" to 5, "斗罗大陆" to 5, "斩神之凡尘神域" to 5, "狂神" to 5,
    "盖世帝尊" to 5,
    // 周六
    "光阴之外" to 6, "斗破苍穹" to 6, "凡人修仙传" to 6, "修罗武神" to 6,
    "万界独尊" to 6,
    // 周日
    "仙逆" to 7, "丹道至尊" to 7, "西行纪" to 7, "灵笼" to 7,
    "绝世唐门" to 7
)

// 追剧日历用到的标题集合（供封面解析/磁盘缓存复用）。
internal val WEEK_CALENDAR_TITLES: List<String> = WEEK_CALENDAR.map { it.first }

// 精选标题与目录（DM84 首页）匹配封面：精确优先，其次更长的包含关系（"斗破苍穹 年番"→"斗破苍穹"）。
private fun matchCover(c: AnimeCard, catalogMap: Map<String, AnimeCard>): String {
    catalogMap[c.title]?.let { if (it.cover.isNotBlank()) return it.cover }
    val hit = catalogMap.keys.firstOrNull { k ->
        k.length >= c.title.length && (k.contains(c.title) || c.title.contains(k))
    }?.let { catalogMap[it] }
    return hit?.cover?.takeIf { it.isNotBlank() } ?: ""
}

// 从 dongpian 搜索结果里挑一张最匹配的封面。
//
// 关键修复：主系列标题不再误抓「XX剧场版 / 弑仙之战 / 神临之战」这类
// 完全不同的电影/番外封面。例：搜「仙逆」时目录里同时有「仙逆剧场版 神临之战」，
// 旧逻辑用宽松 contains 取最短候选，会把电影封面安到主系列头上（用户实测：首页
// 仙逆动漫显示成仙逆弑仙之战封面）。
//
// 新匹配顺序：
// 1) 精确匹配（title == expect）
// 2) expect 是前缀 && 余下部分只是季/部/篇等档期后缀（"仙逆 第1季" / "仙逆 年番"）
// 3) 反向：expect 更长、余下是档期后缀（"剑来第二季" ↔ "剑来"）
// 4) 兜底：仅当候选与 expect 只差「≤4 字修饰」且不含换片关键词时，取最短，
// 否则宁可不要封面，也不让不同作品的封面串台。
private val SEASON_SUFFIX = Regex(
    """^\s*([(（]?\s*(第\s*[0-9]+\s*|第\s*[一二三四五六七八九十百零]+\s*)[季部篇话集][)）]?|年番|番外|OVA|OAD|ova|oad|剧场版|特别篇|总集篇|Part\s*\d+|SP|sp|特典|先行版|完结篇|最终季)$"""
)
// 与 expect 相比「多出来的那段」长度（用于兜底判定相似度）。
private fun extraLen(title: String, expect: String): Int =
    if (title.contains(expect)) title.length - expect.length
    else if (expect.contains(title)) expect.length - title.length
    else Int.MAX_VALUE
// 一眼能看出是「另一部作品」的副标题关键词（绝不许当作主系列匹配）。
private val DIFF_WORK_KW = listOf(
    "弑仙之战", "神临之战", "剧场版", "合集", "番外传", "外传", "前传", "后传",
    "重制版", "新篇", "真人版", "电影版", "ova", "oad", "剧场"
)

internal fun matchDpCard(cards: List<DongpianCard>, expect: String): DongpianCard? {
    if (expect.isBlank()) return null
    // 1) 精确匹配
    cards.firstOrNull { it.title == expect }?.let { return it }
    // 2) expect 是前缀 && 余下只是档期后缀（同系列的不同季/部）
    // ⚠️ 候选标题若含换片关键词（剧场版/弑仙之战/神临之战…）一律排除，
    // 否则「仙逆」会误抓「仙逆剧场版」这类完全不同的电影封面。
    cards.filter { it.title.startsWith(expect) }
        .filter { !DIFF_WORK_KW.any { kw -> it.title.contains(kw, true) } }
        .filter { SEASON_SUFFIX.matches(it.title.removePrefix(expect).trim()) }
        .minByOrNull { it.title.length }?.let { return it }
    // 3) 反向：expect 更长、余下是档期后缀（展示名是更具体的季/部）
    cards.filter { expect.startsWith(it.title) && it.title.length >= 3 }
        .filter { !DIFF_WORK_KW.any { kw -> it.title.contains(kw, true) } }
        .filter { SEASON_SUFFIX.matches(expect.removePrefix(it.title).trim()) }
        .minByOrNull { it.title.length }?.let { return it }
    // 4) 兜底：仅差很短修饰、且不含换片关键词时取最短，避免不同作品串台
    cards.filter {
        (it.title.contains(expect) || expect.contains(it.title)) &&
            extraLen(it.title, expect) <= 4 &&
            !DIFF_WORK_KW.any { kw -> it.title.contains(kw, true) || expect.contains(kw, true) }
    }.minByOrNull { it.title.length }?.let { return it }
    return null
}

// 按标题解析 dongpian 卡片（与首页解析完全同口径）。
//
// 历史观看 / 继续观看等处的封面是播放当时的快照，旧版本可能已把串台封面
// （如「仙逆」存了「仙逆剧场版」的电影图）持久化，首页修好后它们也不会自动变。
// 这里统一自愈：1.  优先取启动预拉的 BrowseSession.dpResolved（零请求、首页同源）；
// 2.  没有才按别名/类目（movie/series/anime）检索并用 matchDpCard 精配。
internal suspend fun resolveDpCardForTitle(title: String): DongpianCard? {
    BrowseSession.dpResolved[title]?.let { if (it.poster.isNotBlank()) return it }
    val alias = CAROUSEL_DP_ALIAS[title]
    val expect = alias?.second ?: title
    val kind = when {
        title == "生化危机：暴发夜" || title in MOVIE_DP_TITLES -> "movie"
        title in SERIES_DP_TITLES -> "series"
        else -> "anime"
    }
    return withTimeoutOrNull(5000) {
        runCatching {
            val hits = DongpianEngine.browse(kind, q = alias?.first ?: title, limit = 24)
            matchDpCard(hits, expect)
        }.getOrNull()
    }
}

// 追剧日历选中色：与播放页「详情/讨论」页签的高亮色一致（近黑）。
private val CalendarSelectInk = Color(0xFF1C1C1E)

// 把 weekday 字段（"星期一"/"周一"/"一" 等）归一化成 1~7（周一到周日）。
// 无法识别时返回 0，调用方据此过滤掉。
private fun weekdayIndex(w: String): Int {
    val t = w.trim()
    return when {
        t.contains("一") -> 1
        t.contains("二") -> 2
        t.contains("三") -> 3
        t.contains("四") -> 4
        t.contains("五") -> 5
        t.contains("六") -> 6
        t.contains("日") || t.contains("天") -> 7
        else -> 0
    }
}

@Composable
private fun CatalogBody(
    catalog: List<AnimeCard>,
    calendarCards: List<AnimeCard> = emptyList(),
    coverOverrides: Map<String, String>,
    bannerOverrides: Map<String, String> = emptyMap(),
    onOpen: (AnimeCard) -> Unit,
    badCatalogTitles: Set<String> = emptySet(),
    onCoverError: (String) -> Unit = {},
    // 今日推荐里已落到 dongpian 的条目（title → DongpianCard）。
    // 轮播也共用这一份，故改名 dpResolved。
    dpResolved: Map<String, DongpianCard> = emptyMap(),
    // 已到手的 dongpian 电影/电视剧目录（电视剧页同源数据）：
    // dpResolved 还没解析到某部时，先从这里按标题直配封面，不再干等逐部检索。
    dpCatalog: List<DongpianCard> = emptyList(),
    // 热播电影：启动预拉的 dongpian 电影热播榜（ BrowseSession.movieCatalog），取前 7 部横排展示。
    hotMovies: List<DongpianCard> = emptyList(),
    onOpenDongpian: (DongpianCard) -> Unit = {}
) {
    val cols = gridColumns()
    // Match curated titles with catalog covers, then search-fetched covers
    val catalogMap = remember(catalog) { catalog.associateBy { it.title } }
    // 抗闪烁磁盘封面缓存也作为一级来源。
    // coverOverrides 是 remember 的页内状态，离开页面就没了；而 persistCovers
    // 落地的那份是持久的。以前只有 ensureCovers 的网络回调会填 coverOverrides，
    // 重新进页面时会退回到「目录封面坏 → 无 override → 空」的闪烁态，
    // 直到那一轮 ensureCovers 跑完才有图。把持久缓存并进来，二次进入瞬间就有图。
    //
    // fix72 两处修正
    // 1. 覆盖范围从 CURATED 扩到全清单（fix141 后 = 热播榜 + 今日推荐 + 动漫24 + 近期更新）
    // —— 原来只查 12 部精选，24 部近期更新压根不在查询范围内，
    // 它们永远拿不到磁盘缓存，只能等网络，所以每次进来都是先空一片再慢慢出图。
    // 2. 依赖里去掉 coverOverrides。原来带着它 → ensureCovers 每回调一张封面
    // 就改一次 coverOverrides → 这个 remember 重算 → merged/recent 整块重算
    // → 列表被反复重建，正在加载的图被打断，「一时显示一时不显示」就是这么来的。
    // 磁盘缓存与页内 override 无关，本来就不该依赖它。
    val allWanted = remember { (CAROUSEL + HOT_BOARD + TODAY_PICK + CN_ANIME_24 + ANIME_BANNER_POOL + RECENT_JP + WEEK_CALENDAR_TITLES).distinct() }
    val diskCovers = remember(catalog) {
        KazumiEngine.cachedCovers(allWanted)
    }
    // fix72 抗闪烁封面「只增不减」累计表。
    //
    // 为什么需要：coverOverrides 是异步逐张填进来的，中途任何一次重组/重算
    // 都可能让某个标题的封面来源短暂为空（比如目录封面那次 match 没命中、
    // 而搜索封面还没回来）。配合 LazyColumn 的项重建 = 图闪一下变灰再回来。
    //
    // 做法：把「曾经拿到过的封面」沉淀到一个只增不删的表里，
    // 后面每一帧都以它兜底。图一旦出现过，就不会再消失。
    // （列表整体切走/进城池时不适用，但那时用户也看不到这一屏。）
    //
    // ⚠️ 声明必须排在 merged / today / recent 之前 —— 它们都会拿它兜底。
    val coverMemo = remember { mutableStateMapOf<String, String>() }
    LaunchedEffect(coverOverrides, diskCovers) {
        for ((k, v) in diskCovers) if (!v.isNullOrBlank()) coverMemo[k] = v
        for ((k, v) in coverOverrides) if (!v.isNullOrBlank()) coverMemo[k] = v
    }
    // 追剧日历补封面：dongpian 没收录的冷门国漫（dpResolved 里没有），
    // 依次用 ZEY4K / ZEY4K2 / ZEY 三个源逐个搜索补封面，命中即进 coverMemo 并落盘。
    LaunchedEffect(dpResolved.size) {
        val rules = listOfNotNull(
            KazumiRules.all.firstOrNull { it.name == "ZEY4K" },
            KazumiRules.all.firstOrNull { it.name == "ZEY4K2" },
            KazumiRules.all.firstOrNull { it.name == "ZEY" }
        )
        for (rule in rules) {
            val missing = WEEK_CALENDAR_TITLES.filter { t ->
                dpResolved[t]?.poster.isNullOrBlank() && coverMemo[t].isNullOrBlank()
            }
            if (missing.isEmpty()) break
            KazumiEngine.ensureCovers(rule, missing) { t, c -> coverMemo[t] = c }
        }
    }
    val merged = remember(catalog, coverOverrides, bannerOverrides, badCatalogTitles, diskCovers, dpResolved, coverMemo.size) {
        // 热播榜 = 固定 3 部。封面来源优先级（顺序很关键）：
        // 1. coverOverrides —— ensureCovers 拉来的、已逐张探活的封面（最可靠）
        // 2. dpResolved 海报 —— 有 dongpian 条目时（更准的官方图）
        // 3. 目录封面       —— 快但可能是坏 URL（故排后）
        // 4. 磁盘缓存 / coverMemo —— 只增不减的历史兜底
        //
        // ⚠️ 这里踩过坑：原来把「目录封面」排在 coverOverrides 之前。
        // 仙逆 / 仙逆剧场版 在 ZEY 目录里有条目，于是 matchCover 立刻返回一张
        // 目录图；但那张图的 URL 常常是失效的（403 私有图床），
        // 于是「一直不拉封面」。要等 onCoverError 把标题记进 badCatalogTitles 才
        // 才肯用 override —— 而 override 才是探活过的好图。顺序反了，所以一直灰。
        HOT_BOARD.map { t ->
            val c = AnimeCard(t, "", "", "")
            // 优先级：dpCatalog（browse 动漫目录，与排行榜同源）精确匹配 →
            // dpResolved（搜索匹配，可能被长标题抢走如"仙逆 弑仙之战"抢"仙逆"）。
            val dpExact = dpCatalog.firstOrNull {
                it.poster.isNotBlank() && it.title == t
            }
            val dp = dpExact ?: dpResolved[t]
            // 用户要求：精选位只用 dongpian 新封面，不再回落旧目录/ZEY 图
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

    // 推荐页顶部轮播 = 用户指定的 5 部（顺序固定）。
    // 与下面「热播榜」网格是两份独立清单 —— 轮播多了交锋/我不是大师/生化危机：暴发夜。
    //
    // 素材来源混用（逐条实测确定）：轮播图片优先取 dpResolved 的 backdrop（dongpian 有横版
    // carousel_url，最清晰），没有才退回 ZEY 的 bannerOverrides / coverOverrides。
    // 这样「交锋 / 我不是大师 / 生化危机：暴发夜」这三部只有 dongpian 有的，也能出图。
    val banners = remember(catalog, coverOverrides, bannerOverrides, badCatalogTitles, diskCovers, dpResolved, coverMemo.size) {
        CAROUSEL.map { t ->
            val dp = dpResolved[t]
            // 同热播榜：轮播横版/封面只认 dongpian，不再回落 ZEY 旧图。
            val banner = dp?.backdrop.orEmpty()
            val cover = dp?.poster.orEmpty()
            AnimeCard(title = t, cover = cover, weekday = "", airDate = "", banner = banner)
        }
    }

    // 全量预取（用户明确要求：打开 App 把所有剧集都加载好）。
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

    // 今日推荐：每天 7:30 自动换一批 6 部（轮换池 = CN_ANIME_24，封面链路全覆盖）。
    // todayBatch 每分钟校验一次：跨过 7:30 时批次变号 → 列表自动刷新，无需重启 App。
    var todayBatch by remember { mutableIntStateOf(todayBatchKey()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000L)
            val key = todayBatchKey()
            if (key != todayBatch) todayBatch = key
        }
    }
    // 封面来源：dongpian 海报 → 已到手的电影/电视剧目录直配（与电视剧页同源同速）
    // → catalog 匹配 → 页内 override → 磁盘缓存 → coverMemo。
    // 点击时若 dpResolved 里有对应条目 → 走 dongpian 播放链路，否则退回 ZEY4K 检索。
    val today = remember(todayBatch, catalog, coverOverrides, dpResolved, dpCatalog, diskCovers, coverMemo.size) {
        todayPickFor().map { name ->
            val dp = dpResolved[name]
            // dpResolved（启动预拉/逐部检索）还没到时，先从已到手的
            // trending 目录里按标题直配 —— 电视剧页能秒出，正是因为它用的就是
            // 这份目录；今日推荐同样借它的图，速度自然拉平。
            val fromDpCatalog = dpCatalog.firstOrNull {
                it.poster.isNotBlank() && it.title == name
            } ?: dpCatalog.firstOrNull {
                it.poster.isNotBlank() &&
                    (it.title.contains(name) || name.contains(it.title))
            }
            // 只认 dongpian（dpResolved 实时解析 / dpCatalog 目录直配），
            // 不再回落旧目录图 —— 宁可占位，也不要「先旧后新」的假跳变。
            // 末级兜底接 coverMemo（磁盘缓存 + ZEY 三源探活补拉），与追剧日历同源。
            // 「绝世唐门 / 一念永恒」这类 dongpian 未收录、仅 ZEY 有图的剧，日历能显示
            // 正是靠 coverMemo；今日推荐以前只认 dongpian 两级来源，故这两部是灰块。
            val cover = dp?.poster.orEmpty()
                .ifBlank { fromDpCatalog?.poster.orEmpty() }
                .ifBlank { coverMemo[name].orEmpty() }
            AnimeCard(title = name, cover = cover, weekday = "", airDate = "")
        }
    }

    // 猜你喜欢（原「近期更新」）：热门高评分的电影 + 电视剧，不再放日本动漫。
    // 数据直接取启动预拉的电影/电视剧热播目录（dpCatalog，自带封面、真实可观看），
    // 按评分降序取前 24 部；评分缺失的按原目录热度顺序兜底。
    val recent = remember(dpCatalog) {
        dpCatalog.asSequence()
            .filter { it.kind == "movie" || it.kind == "series" }
            .filter { (it.poster.ifBlank { it.backdrop }).isNotBlank() }
            .sortedByDescending { it.score.toDoubleOrNull() ?: 0.0 }
            .take(24)
            .map { dp ->
                AnimeCard(
                    title = dp.title,
                    cover = dp.poster.ifBlank { dp.backdrop },
                    weekday = "",
                    airDate = dp.year
                )
            }
            .toList()
    }

    // 追剧日历：本地 WEEK_CALENDAR，按真实更新日（星期一..星期日）分组。
    // 封面走 dpResolved（dongpian 目录直配，标题已加入 wanted 解析）→ coverMemo 兜底，
    // 与热播榜同源，保证有图不灰。
    val calendarMap = remember(calendarCards, dpResolved, coverMemo.size) {
        val map = HashMap<Int, ArrayList<AnimeCard>>()
        for (c in calendarCards) {
            val idx = weekdayIndex(c.weekday)
            if (idx <= 0) continue
            val cover = dpResolved[c.title]?.poster.orEmpty()
                .ifBlank { coverMemo[c.title].orEmpty() }
            map.getOrPut(idx) { ArrayList() }.add(c.copy(cover = cover))
        }
        map
    }
    // 今天是星期几（1=周一 ... 7=周日），作为日历的默认选中。
    val todayWeekday = remember {
        when (java.util.Calendar.getInstance().get(java.util.Calendar.DAY_OF_WEEK)) {
            java.util.Calendar.MONDAY -> 1
            java.util.Calendar.TUESDAY -> 2
            java.util.Calendar.WEDNESDAY -> 3
            java.util.Calendar.THURSDAY -> 4
            java.util.Calendar.FRIDAY -> 5
            java.util.Calendar.SATURDAY -> 6
            else -> 7
        }
    }
    var selectedWeekday by remember { mutableIntStateOf(todayWeekday) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (banners.isNotEmpty()) {
            // 轮播 5 部：命中 dongpian 的那几部（交锋/我不是大师/生化危机：暴发夜）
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
        // 「近期热播」：横向滚动一排，封面尺寸与追剧日历一致（78dp）。
        item(key = "hot_title") {
            AppText(text = "近期热播", size = 16f, weight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp))
        }
        item(key = "hot_list") {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(end = 16.dp)
            ) {
                items(hotRec, key = { "hot_${it.title}" }) { card ->
                    AnimePoster(
                        title = shortTitle(card.title),
                        cover = card.cover,
                        subtitle = "",
                        modifier = Modifier.width(78.dp),
                        onClick = { onOpen(card) },
                        onCoverError = { onCoverError(card.title) },
                        cnBadge = true
                    )
                }
            }
        }
        // 追剧日历：周一~周日切换。
        item(key = "calendar_title") {
            AppText(text = "追剧日历", size = 16f, weight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp))
        }
        item(key = "calendar_tabs") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val labels = listOf("一", "二", "三", "四", "五", "六", "日")
                labels.forEachIndexed { i, label ->
                    val day = i + 1
                    val selected = selectedWeekday == day
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(32.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(
                                if (selected) MaterialTheme.colorScheme.surfaceContainerHighest
                                else Color.Transparent
                            )
                            .pressScaleClickable { selectedWeekday = day },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            fontSize = 14.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (selected) MaterialTheme.colorScheme.onSurface
                                else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
        val calList = calendarMap[selectedWeekday] ?: emptyList()
        item(key = "cal_list_$selectedWeekday") {
            if (calList.isNotEmpty()) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(end = 16.dp)
                ) {
                    items(calList, key = { "cal_${selectedWeekday}_${it.title}" }) { card ->
                        val dp = dpResolved[card.title]
                        AnimePoster(
                            title = shortTitle(card.title),
                            cover = card.cover,
                            subtitle = "",
                            modifier = Modifier.width(78.dp),
                            onClick = {
                                if (dp != null) onOpenDongpian(dp) else onOpen(card)
                            },
                            onCoverError = { onCoverError(card.title) },
                            cnBadge = true
                        )
                    }
                }
            } else {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "暂无更新",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        // 「热播电影」：dongpian 电影热播榜前 7 部，横向一排（多的滑出屏幕外），样式同近期热播。
        // 数据来自启动预拉的 BrowseSession.movieCatalog，封面/点击都走 dongpian 真实条目。
        if (hotMovies.isNotEmpty()) {
            item(key = "hot_movie_title") {
                AppText(text = "热播电影", size = 16f, weight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp))
            }
            item(key = "hot_movie_list") {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(end = 16.dp)
                ) {
                    val movies = hotMovies.take(7)
                    items(movies, key = { "hot_movie_${it.id}" }) { dp ->
                        AnimePoster(
                            title = shortTitle(dp.title),
                            cover = dp.poster,
                            subtitle = "",
                            modifier = Modifier.width(78.dp),
                            onClick = { onOpenDongpian(dp) },
                            cnBadge = false
                        )
                    }
                }
            }
        }
        // 今日推荐：每天 7:30 自动换一批 6 部，3 列 ×2 行。
        // 点击优先走 dongpian（dpResolved 里命中就打开真实条目），否则退回 ZEY4K 检索。
        item(key = "today_title") {
            AppText(text = "今日推荐", size = 16f, weight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp))
        }
        val todayRows = today.chunked(cols)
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
            AppText(text = "猜你喜欢", size = 16f, weight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp))
        }
        val recentRows = recent.chunked(cols)
        items(recentRows, key = { row -> "rec_" + row.joinToString { it.title } }) { row ->
            // 猜你喜欢来自 dongpian 电影/电视剧目录：点击走 dongpian 播放链路，
            // 拿不到对应条目时（极少）再退回 ZEY4K 检索。
            AnimeRow(row = row, onOpen = { card ->
                val dp = dpResolved[card.title]
                    ?: dpCatalog.firstOrNull { it.title == card.title }
                if (dp != null) onOpenDongpian(dp) else onOpen(card)
            }, onCoverError = onCoverError)
        }
    }
}

// 「动漫」Tab 页体：热门国漫 24 部。
//
// 结构 = 顶部轮播（[ANIME_BANNER_COUNT] 部横版海报）+ 3 列网格（全部 24 部竖版封面）。
// 素材全部走 ZEY4K 检索（[CN_ANIME_24] 是硬编码名单的原因见该常量注释）。
//
// 封面四级来源：页内 override（[coverOverrides]）→ [covers]（本轮 24 部专用）
// → 磁盘缓存 → 占位。都缺时仍然占位展示标题 —— 用户要的是"这 24 部"。
// 去掉条目名里的季数后缀（"剑来 第2季" → "剑来"）。
// 用于轮播没命中 dongpian、退回 ZEY4K 检索时提高命中率（ZEY 侧一般只收主名）。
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
    val cols = gridColumns()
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
    // 轮播 = ANIME_BANNER_POOL 里"最先拿到横版海报"的前 ANIME_BANNER_COUNT 部。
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
        verticalArrangement = Arrangement.spacedBy(8.dp)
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
            AppText(text = "热门国漫", size = 16f, weight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp))
        }
        val rows = list.chunked(cols)
        items(rows, key = { row -> "cn_" + row.joinToString { it.title } }) { row ->
            AnimeRow(row = row, onOpen = onOpen, onCoverError = onCoverError, cnBadge = true)
        }
    }
}

@Composable
private fun BannerCarousel(
    items: List<AnimeCard>,
    onOpen: (AnimeCard) -> Unit,
    onCoverError: (String) -> Unit = {}
) {
    if (items.isEmpty()) return
    val realCount = items.size
    // 淡入淡出轮播：当前海报淡出、下一张淡入，不做横向平滑滑动。
    var currentPage by remember { mutableStateOf(0) }
    LaunchedEffect(items) {
        while (realCount > 1) {
            delay(3800)
            currentPage = (currentPage + 1) % realCount
        }
    }
    Column {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(bannerHeight())
                // 轮播圆角与搜索框一致（5dp）。
                .clip(RoundedCornerShape(5.dp))
                // 左右滑动切换海报：切页仍走 Crossfade 淡入淡出，滑动只负责改 currentPage。
                .pointerInput(realCount) {
                    var totalDrag = 0f
                    var switched = false
                    detectHorizontalDragGestures(
                        onDragStart = { totalDrag = 0f; switched = false },
                        onDragEnd = { },
                        onDragCancel = { }
                    ) { _, dragAmount ->
                        totalDrag += dragAmount
                        // 滑动超过 48px 切一页，一次拖动只切一次：
                        // 手指向左滑（dragAmount<0）看下一张，向右滑看上一张，循环。
                        if (!switched && kotlin.math.abs(totalDrag) > 48f) {
                            switched = true
                            currentPage = if (totalDrag < 0f) {
                                (currentPage + 1) % realCount
                            } else {
                                (currentPage - 1 + realCount) % realCount
                            }
                        }
                    }
                }
        ) {
            Crossfade(
                targetState = currentPage,
                animationSpec = tween(durationMillis = 650, easing = FastOutSlowInEasing),
                label = "bannerFade"
            ) { page ->
                val item = items[page % maxOf(realCount, 1)]
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        // 长按缩放不把圆角拉直：clip 放在缩放层内部裁剪。
                        .pressScaleClickable(clipShape = RoundedCornerShape(5.dp)) { onOpen(item) }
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
        }
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center
        ) {
            items.forEachIndexed { i, _ ->
                // 淡入淡出轮播：圆点按 currentPage 高亮，宽度/颜色走动画。
                val active = currentPage == i
                val dotWidth by animateDpAsState(
                    targetValue = if (active) 14.dp else 6.dp,
                    animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
                    label = "dotW$i"
                )
                val dotColor by animateColorAsState(
                    targetValue = if (active) Color(0xFF1C1C1E)
                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.28f),
                    animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
                    label = "dotC$i"
                )
                Box(
                    modifier = Modifier
                        .padding(horizontal = 3.dp)
                        .size(dotWidth, 6.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                )
            }
        }
    }
}
// 推荐页合并搜索结果：上方动漫（Kazumi 规则），下方电影/电视剧（dongpian）。
//
// 为什么合成一个 LazyColumn：SearchGrid 与 DongpianGrid 各自都是 LazyColumn，
// LazyColumn 之间不能嵌套（会触发无限高度约束崩溃），所以这里用单列表把
// 「动漫行 / 分区标题 / 电影电视剧行」按顺序混排。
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
    val cols = gridColumns()
    val animeRows = hits.chunked(cols)
    val dpRows = dongpianHits.chunked(cols)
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
                    repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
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
                    repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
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
    val cols = gridColumns()
    val rows = hits.chunked(cols)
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
                repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

// 部分标题展示时用短名（卡片宽度有限），但 MatchCover / 按标题打开仍用全名。
private val SHORT_TITLE = mapOf(
    // 去掉空格让 6 个字在 78dp 卡片里一行放得下，"战"不再单独掉到第二行。
    "仙逆剧场版 弑仙之战" to "仙逆弑仙之战"
)

private fun shortTitle(t: String): String = SHORT_TITLE[t] ?: t

@Composable
private fun AnimeRow(
    row: List<AnimeCard>,
    onOpen: (AnimeCard) -> Unit,
    onCoverError: (String) -> Unit = {},
    cnBadge: Boolean = false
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
                onCoverError = { onCoverError(card.title) },
                cnBadge = cnBadge
            )
        }
        repeat(gridColumns() - row.size) { Spacer(Modifier.weight(1f)) }
    }
}

@Composable
fun AnimePoster(
    title: String,
    cover: String,
    subtitle: String = "",
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onCoverError: (() -> Unit)? = null,
    cnBadge: Boolean = false
) {
    Column(
        modifier = modifier.pressScaleClickable(
            clipShape = RoundedCornerShape(5.dp),
            onClick = onClick
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(3f / 4.2f)
                // 封面圆角与搜索框一致（5dp）。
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
            }
            // 封面为空/加载失败：不再画灰色胶片图标，只保留外层浅灰纯色块（用户要求）。
            // 国漫标签：左上角 4K，右上角 国产动漫。
            // 半透明浅黑底（能透出一点封面），白字。
            if (cnBadge && cover.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(4.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(Color(0xAA000000))
                        .padding(horizontal = 3.dp, vertical = 1.6.dp)
                ) {
                    Text(
                        text = "4K",
                        fontSize = 8.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color.White,
                        lineHeight = 10.sp
                    )
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(Color(0xAA000000))
                        .padding(horizontal = 3.dp, vertical = 1.6.dp)
                ) {
                    Text(
                        text = "国产动漫",
                        fontSize = 8.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color.White,
                        lineHeight = 10.sp
                    )
                }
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
    // fix146 修复「切页回来封面变白」
    // 旧写法有两个叠加的坑：
    // 1. `remember(url)` —— 页面被 Pager 回收再重建时这段状态从 0 重来；
    // 2. `.memoryCacheKey("$url#r$attempt")` —— 每次 attempt 自增都换一个
    // 全新的缓存 key，等于把 Coil 的内存缓存彻底旁路掉。
    // 两者合起来 = 切走一次再回来，已经加载过的图必须重新走一遍网络，
    // 期间就是一片空白（用户看到的"变白、不显示封面"）。
    //
    // 现在改为：
    // - attempt 用 `rememberSaveable`（可跨页面重建保留）；
    // - 只在真的失败过（attempt > 0）时才给 key 加后缀，
    // 正常路径直接用裸 URL → 命中 Coil 内存/磁盘缓存，秒出图、不闪白。
    var attempt by rememberSaveable(url) { mutableIntStateOf(0) }
    var ready by remember(url, attempt) { mutableStateOf(false) }
    Box(modifier = modifier) {
        AsyncImage(
            model = coil.request.ImageRequest.Builder(androidx.compose.ui.platform.LocalContext.current)
                .data(url)
                // attempt == 0 时用裸 URL，正常命中缓存；重试时才换 key 绕开失败缓存。
                .memoryCacheKey(if (attempt == 0) url else "$url#r$attempt")
                // 流畅度优化：关闭封面淡入。此前这里 .crossfade(300) 覆盖了全局关闭的
                // 设置，滑动时每张新封面仍逐帧 alpha 动画 → 掉帧。骨架屏已承担加载态，
                // 图片加载完直接显示，滑动满帧。
                .crossfade(false)
                .build(),
            contentDescription = contentDescription,
            contentScale = contentScale,
            modifier = Modifier.fillMaxSize(),
            onLoading = { ready = false },
            onSuccess = { ready = true },
            onError = {
                ready = false
                if (attempt < 1) attempt++ else onError?.invoke()
            }
        )
        // 图片未加载出来：显示流光骨架屏（所有剧封面统一体验）
        if (!ready) {
            com.duck.acg.ui.CoverSkeleton(modifier = Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun CenterLoading() {
    // 只保留加载动画，不再显示「正在拉取电影…／正在拉取电视剧…／
    // 正在拉取番剧…／正在搜索…」这类文字（用户要求：删除正在*****拉取剧集，
    // 只保留加载动画，且不要后面的三个点）。
    // 根容器加 verticalScroll：M3 PullToRefreshBox 依赖嵌套滚动派发，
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
            // 推荐/动漫/电影/电视剧页的圆形加载动画：蓝色改黑色
            color = Color(0xFF1C1C1E)
        )
    }
}
