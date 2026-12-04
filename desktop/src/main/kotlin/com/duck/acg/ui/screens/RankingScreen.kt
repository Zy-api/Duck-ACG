package com.duck.acg.ui.screens

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Leaderboard
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.duck.acg.data.dongpian.DongpianCard
import com.duck.acg.data.dongpian.DongpianEngine
import com.duck.acg.ui.AppText
import com.duck.acg.ui.CenteredTopBar
import com.duck.acg.ui.EmptyState
import com.duck.acg.ui.pressScaleClickable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** 榜单三个分段：动漫 / 电影 / 电视剧（与按钮顺序一致）。 */
private val RANKING_KINDS = listOf("anime", "movie", "series")

/** 榜单缓存（会话级全局）：App 启动即预拉，页面秒出。 */
private val rankingData = mutableMapOf<Int, List<DongpianCard>>()
private val rankingStamp = mutableMapOf<Int, Long>()

/** 缓存有效期：5 分钟。超时后切回该分段会重拉。 */
private const val RANKING_TTL_MS = 5 * 60 * 1000L

/** 自动刷新间隔：30 秒（用户要求「30秒自动下拉刷新一次，实时更新」）。 */
private const val AUTO_REFRESH_MS = 30_000L

/**
 * 【fix167】App 启动即预拉三个分段的榜单。
 *
 * 修复「打开软件排行榜一部剧也没有，切到电影再切回来才有」：
 * 根因有两个 ——
 *   1. 缓存容器是普通 `mutableMapOf`（非 Compose 状态），网络回来后写入它
 *      **不会触发重组**，界面读到的仍是空列表；切分段因为 section 是状态，
 *      顺带触发了一次重组，才"看起来好了"。
 *   2. 页面首次进入才开始拉，没有预热。
 * 现在：容器改为 Compose 可观察状态，且启动即并发预拉三个分段。
 */
fun warmUpRanking() {
    if (rankingWarmStarted) return
    rankingWarmStarted = true
    RankingWarmScope.launchPrefetch()
}

private var rankingWarmStarted = false

/**
 * 预拉与页面共用的写入口。
 * 所有写入都经过这里 → 同时更新「可观察状态」与「普通缓存」。
 */
private object RankingStore {
    /** Compose 可观察的数据本体：写入即触发重组。 */
    val data = mutableStateMapOf<Int, List<DongpianCard>>()

    fun put(section: Int, list: List<DongpianCard>) {
        data[section] = list
        rankingData[section] = list
        rankingStamp[section] = System.currentTimeMillis()
    }

    fun get(section: Int): List<DongpianCard> = data[section].orEmpty()

    fun fresh(section: Int): List<DongpianCard>? {
        val list = data[section] ?: return null
        val t = rankingStamp[section] ?: return null
        return if (System.currentTimeMillis() - t < RANKING_TTL_MS) list else null
    }

    fun invalidate(section: Int) {
        rankingStamp.remove(section)
    }

    /** 拉一个分段并写入。返回是否成功。 */
    suspend fun fetch(section: Int): Boolean {
        val got = withContext(Dispatchers.IO) {
            runCatching {
                withTimeoutOrNull(20_000) {
                    DongpianEngine.browse(RANKING_KINDS[section], limit = 30)
                }.orEmpty()
            }.getOrDefault(emptyList())
        }
        if (got.isEmpty()) return false
        put(section, got)
        return true
    }
}

/** 启动预拉的作用域（独立 IO，不阻塞启动）。 */
private object RankingWarmScope {
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    fun launchPrefetch() {
        scope.launch {
            // 三个分段并发预拉，谁先回来谁先上屏
            RANKING_KINDS.indices.map { i ->
                async { runCatching { RankingStore.fetch(i) } }
            }.forEach { runCatching { it.await() } }
        }
    }
}

/**
 * 【fix166/167】排行榜页 —— 取代原底部导航第 2 格的「下载」页。
 *
 * ## 需求（用户原话）
 * 「下载页删除顶部白色横条。把：下载，这个字改成：排行榜。整体底色改成纯白色。
 *   加上三个按钮：动漫 电影 电视剧。底色浅灰色长方形圆角和，圆角度和推荐按钮一样。
 *   长方形背景连贯三个按钮，跟倒序正序按钮一样。再加上滑块，滑块白色，要流畅丝滑。
 *   根据热度排。要真实的。实实更新」
 *
 * 【fix167 追加】
 *   · 下拉刷新换成黑色波浪指示器（与首页/我的页同款 WaveBarsPullRefresh）；
 *   · 修复"打开软件一部剧都没有、切走再切回才有"（缓存非状态 + 无预热）；
 *   · 30 秒自动刷新一次，保持实时；
 *   · 列表显示「更新至第 N 集」。
 */
@Composable
fun RankingScreen(
    onOpenDongpian: (DongpianCard) -> Unit
) {
    // 0=动漫 1=电影 2=电视剧
    var section by remember { mutableIntStateOf(RankingLastSection) }
    var error by remember { mutableStateOf<String?>(null) }
    // 自增触发重新拉取（下拉刷新用）
    var manualTick by remember { mutableIntStateOf(0) }

    // 关键：读的是 RankingStore.data（可观察），网络写入后界面自动重组刷新。
    val list = RankingStore.data[section].orEmpty()
    // 完全没数据且刚进页面 → 显示居中转圈；已有数据时静默更新，不闪
    val loading = list.isEmpty() && error == null

    // 进页面立刻拉一次：命中新鲜缓存则跳过（启动预拉已填好的情况）。
    LaunchedEffect(section, manualTick) {
        if (manualTick == 0 && RankingStore.fresh(section) != null) return@LaunchedEffect
        error = null
        val ok = RankingStore.fetch(section)
        if (!ok && RankingStore.data[section].isNullOrEmpty()) {
            error = "榜单加载失败，下拉重试"
        }
    }

    // 30 秒自动刷新：只刷当前分段，静默更新（不清屏、不转圈）。
    LaunchedEffect(section) {
        while (true) {
            delay(AUTO_REFRESH_MS)
            runCatching { RankingStore.fetch(section) }
        }
    }

    val scope = rememberCoroutineScope()
    // 【桌面版】无下拉手势，改为普通容器 + 手动刷新按钮
    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                // 需求：整体底色改成纯白色
                .background(Color.White)
                .windowInsetsPadding(WindowInsets.statusBars)
        ) {
            // 需求：删掉顶部那条白色横条 —— 顶栏底色设纯白与页面同色，只剩标题。
            CenteredTopBar(title = "排行榜", background = Color.White)

            // 【桌面版】手动刷新按钮（替代原下拉刷新）
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.End
            ) {
                Text(
                    text = "刷新",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(5.dp))
                        .clickable {
                            scope.launch {
                                RankingStore.invalidate(section)
                                runCatching { RankingStore.fetch(section) }
                                error = if (RankingStore.data[section].isNullOrEmpty()) {
                                    "榜单加载失败，点刷新重试"
                                } else {
                                    null
                                }
                            }
                        }
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }

            // 需求：三个按钮 动漫 / 电影 / 电视剧，浅灰圆角长方形连通三段 +
            // 白色滑块（与「倒序/正序」同款），animateDpAsState 补间 → 丝滑。
            RankingSegmented(
                labels = listOf("动漫", "电影", "电视剧"),
                selected = section,
                onSelect = {
                    if (it != section) {
                        section = it
                        RankingLastSection = it
                    }
                }
            )

            Spacer(Modifier.height(8.dp))

            when {
                loading -> Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(28.dp),
                        strokeWidth = 2.5.dp,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                list.isEmpty() -> Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    EmptyState(icon = Icons.Rounded.Leaderboard, title = error ?: "暂无榜单")
                }
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 2.dp,
                        // 预留悬浮底栏高度，避免最后一行被挡住
                        bottom = 104.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    itemsIndexed(list, key = { _, it -> it.id.ifBlank { it.title } }) { index, card ->
                        RankingRow(
                            rank = index + 1,
                            card = card,
                            onClick = { onOpenDongpian(card) }
                        )
                    }
                }
            }
        }
    }
}

/** 上次停留的分段（跨页面重建保留，全局）。 */
private var RankingLastSection: Int = 0

/**
 * 分段控件：浅灰圆角长方形轨道（连贯三段）+ 白色滑块。
 * 与「倒序/正序」同款交互：滑块 animateDpAsState 补间平移，丝滑过渡。
 * 圆角 5dp 与「推荐」按钮一致。
 */
@Composable
private fun RankingSegmented(
    labels: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit
) {
    val segH = 34.dp
    // 用 BoxWithConstraints 拿到实际可用宽度，把滑块宽度算成 1/3（响应式，不写死像素）
    BoxWithConstraints(
        modifier = Modifier
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .fillMaxWidth()
            .height(segH + 4.dp)
            // 浅灰圆角长方形；圆角 5dp 与「推荐」按钮一致
            .clip(RoundedCornerShape(5.dp))
            .background(Color(0xFFEFF1F4))
            .padding(2.dp)
    ) {
        // 可用宽度 / 段数 = 单段宽（三段等宽，长方形背景连贯不断开）
        val segW = maxWidth / labels.size
        val sliderX by animateDpAsState(
            targetValue = segW * selected,
            animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
            label = "rankingSliderX"
        )
        // 白色滑块：先画（下层），文字随后叠加（上层），保证选中文字可见
        Box(
            modifier = Modifier
                .offset(x = sliderX)
                .width(segW)
                .height(segH)
                .clip(RoundedCornerShape(4.dp))
                .background(Color.White)
        )
        Row(modifier = Modifier.fillMaxSize()) {
            labels.forEachIndexed { i, label ->
                val active = i == selected
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .pressScaleClickable { onSelect(i) },
                    contentAlignment = Alignment.Center
                ) {
                    AppText(
                        text = label,
                        size = 14f,
                        weight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        // 滑块是白色，故选中态文字用深色（与倒序/正序相反：那边滑块是蓝色）
                        color = if (active) Color(0xFF1C1C1E) else Color(0xFF8A8A8E)
                    )
                }
            }
        }
    }
}

/** 榜单行：排名数字（前三名高亮）+ 竖版封面 + 片名 + 更新进度/年份。 */
@Composable
private fun RankingRow(
    rank: Int,
    card: DongpianCard,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(5.dp))
            .pressScaleClickable(onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // 排名数字：【fix189】第 1 名金色、第 3 名铜色；第 2 名保持原红橙高亮，其余灰色
        Box(
            modifier = Modifier.width(34.dp),
            contentAlignment = Alignment.Center
        ) {
            AppText(
                text = "$rank",
                size = if (rank <= 3) 20f else 17f,
                weight = if (rank <= 3) FontWeight.Bold else FontWeight.Medium,
                color = when {
                    rank == 1 -> Color(0xFFFFB300) // 【fix189】金色
                    rank == 3 -> Color(0xFFCD7F32) // 【fix189】铜色
                    rank <= 3 -> Color(0xFFFF3B30) // 第 2 名：沿用红橙高亮
                    else -> Color(0xFFB0B0B5)
                }
            )
        }
        Spacer(Modifier.width(6.dp))
        // 竖版封面（3:4.2，与其它页面海报比例一致）
        Box(
            modifier = Modifier
                .width(58.dp)
                .height(58.dp / 3f * 4.2f)
                .clip(RoundedCornerShape(5.dp))
                .background(Color(0xFFEFF1F4))
        ) {
            if (card.poster.isNotBlank()) {
                AsyncImage(
                    model = card.poster,
                    contentDescription = card.title,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            AppText(
                text = card.title,
                size = 15f,
                weight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2
            )
            // 【fix167】需求：实时显示更新到第几集。
            // dongpian 的 remarks 字段就是「更新至161集 / 更新至47集 / 高清」这类文案，
            // 它随榜单一起刷新 → 每次自动刷新都能反映最新集数。
            val progress = card.remarks.takeIf { it.isNotBlank() }
            val meta = card.year.takeIf { it.isNotBlank() }
            if (progress != null || meta != null) {
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (progress != null) {
                        // 集数/进度用主题色突出，一眼能看到更新到第几集
                        AppText(
                            text = progress,
                            size = 12f,
                            weight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1
                        )
                    }
                    if (progress != null && meta != null) {
                        AppText(text = "  ·  ", size = 12f, color = Color(0xFF8A8A8E))
                    }
                    if (meta != null) {
                        AppText(text = meta, size = 12f, color = Color(0xFF8A8A8E), maxLines = 1)
                    }
                }
            }
        }
    }
}
