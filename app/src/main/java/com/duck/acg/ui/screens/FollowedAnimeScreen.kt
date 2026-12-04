package com.duck.acg.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.duck.acg.data.AnimeUpdateChecker
import com.duck.acg.data.FollowedAnime
import com.duck.acg.data.FollowedAnimeStore
import com.duck.acg.data.NetworkMonitor
import com.duck.acg.data.kazumi.AnimePlaySession
import com.duck.acg.ui.AppDialog
import com.duck.acg.ui.AppText
import com.duck.acg.ui.BackTopBar
import com.duck.acg.ui.LoadFailedState
import com.duck.acg.ui.theme.PageGray
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// 「我的追番」页。
//
// 四个动作：
// - 点条目 → 打开该番剧的播放页（走 AnimePlaySession，和影视页点卡片同一条路径）
// - 进页面自动刷新 → 打开就算一次检查（，见下）
// - 下拉刷新 / 右上角刷新 → 立即检查一次更新（结果走应用内 toast 而非系统通知）
// - 长按条目 → 取消追番
//
// 自动刷新为什么放在这里而不是 AnimeUpdateChecker 里：
// 用户只在"想看更新没"的时候才进这个页面，进页面那一刻就是检查的最佳时机；
// 后台定时检查由 AnimeUpdateChecker 自己的调度负责，两者互不替代。
// 但自动刷新不弹 toast—— 用户没主动要求，静默刷新即可，
// 结果直接体现在每行的「已更新至 …」和「刚刚检查」上。
@Composable
fun FollowedAnimeScreen(
    onBack: () -> Unit,
    onOpenPlay: () -> Unit,
    onMessage: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var autoRefreshing by remember { mutableStateOf(false) }
    var pendingRemove by remember { mutableStateOf<FollowedAnime?>(null) }

    val flow = remember { FollowedAnimeStore.flow(context.applicationContext) }
    val list by flow.collectAsStateWithLifecycle(initialValue = emptyList())

    // 追番封面改用「近期热播」同款链路：按剧名走 resolveDpCardForTitle
    // （先查启动预拉的 BrowseSession.dpResolved 缓存，miss 才 dongpian 检索），
    // 取到的 poster 覆盖加入追番时缓存的旧封面。解析结果按 key 缓存在页内状态，
    // 列表不变就不重复请求。
    var dpCovers by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    // 解析完成前先不显示任何封面（走占位图标），避免首帧闪出加入追番时缓存的旧封面、
    // 解析完又跳成新封面 —— 用户要「一直新封面」，宁可短暂占位也不给旧封面露脸。
    var coversReady by remember { mutableStateOf(false) }
    LaunchedEffect(list.map { "${it.key}|${it.title}" }.hashCode()) {
        if (list.isEmpty()) {
            coversReady = true
            return@LaunchedEffect
        }
        coversReady = false
        val resolved = withContext(Dispatchers.IO) {
            list.map { anime ->
                async {
                    anime.key to (resolveDpCardForTitle(anime.title)?.poster.orEmpty())
                }
            }.awaitAll().toMap()
        }
        dpCovers = resolved.filterValues { it.isNotBlank() }
        coversReady = true
    }

    // 实时网络状态：离线时整页显示「加载失败」占位，
    // 不再展示本地缓存列表（用户要求统一行为）。
    val net by remember { NetworkMonitor(context.applicationContext).changes }
        .collectAsStateWithLifecycle(initialValue = NetworkMonitor(context.applicationContext).current())

    // 进页面自动刷新一次：静默，不弹 toast，走波浪条动画。
    // 用 LaunchedEffect(Unit) 保证只在首次进入时跑一次（重组不会重复触发）；
    // 列表为空时不跑 —— 没有追番，检查没有意义，还白费一轮网络。
    LaunchedEffect(net.online) {
        // 没网直接不刷新
        if (!net.online) return@LaunchedEffect
        // 稍微让位给首帧渲染：进页面瞬间就打几十个请求会跟入场动画抢资源
        delay(260)
        if (list.isEmpty()) return@LaunchedEffect
        // 距上次检查不到 60 秒就不重复跑：来回切页面时避免连环请求
        val lastChecked = list.maxOfOrNull { it.checkedAt } ?: 0L
        if (System.currentTimeMillis() - lastChecked < 60_000L) return@LaunchedEffect
        autoRefreshing = true
        runCatching { AnimeUpdateChecker.checkAll(context.applicationContext) }
        // 给「波浪条」一点展示时间，否则秒回时动画一闪而过像闪屏
        delay(650)
        autoRefreshing = false
    }

    // 下拉刷新：复用全局 WaveBarsPullRefresh（4 根黑条 + 碎裂）。
    // 与「我的」页同一套视觉，用户不用学两遍。刷新内容 = 检查全部追番更新。
    com.duck.acg.ui.WaveBarsPullRefresh(
        backgroundColor = PageGray,
        autoLoading = autoRefreshing,
        onRefresh = {
            runCatching { AnimeUpdateChecker.checkAll(context.applicationContext) }
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars)
        ) {
        // 删除顶部白色横条（用户要求）：顶栏底色跟随页面灰，
        // 不再用主题 surface（部分主题为纯白，在灰底页顶部成一条白横条）。
        BackTopBar(
            title = "我的追番",
            onBack = onBack,
            background = PageGray
            // 删掉右上角刷新按钮（含检查中的转圈）：
            // 已有"进页面自动刷新 + 下拉刷新"两个入口，右上角那个是多余的，
            // 检查时的转圈还被用户圈出来要求删除。检查状态改由下拉的波浪条表达。
        )

            // 没网时直接显示「加载失败」占位，不展示缓存列表
            if (!net.online) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    LoadFailedState(onRetry = { /* 网回来自动恢复 */ })
                }
                return@Column
            }

            if (list.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Rounded.Star,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(36.dp)
                        )
                        Spacer(Modifier.height(10.dp))
                        AppText(
                            text = "还没有追番",
                            size = 15f,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(6.dp))
                        AppText(
                            text = "在番剧播放页点右上角的星标即可加入追番",
                            size = 12f,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(list, key = { it.key }) { item ->
                        FollowedRow(
                            item = item,
                            // 封面用 dongpian 实时解析的 poster（与近期热播同源）。
                            // 解析没完成前给空串（占位图标），不露旧封面；解析完成后
                            // 有新封面用新的，实在没解析到才回退旧封面兜底。
                            cover = if (coversReady) {
                                dpCovers[item.key]?.takeIf { it.isNotBlank() } ?: item.cover
                            } else "",
                            onOpen = {
                                AnimePlaySession.open(
                                    title = item.title,
                                    // 与排行榜动漫页同源：传 dongpian 实时解析的海报，
                                    // 不再用加入追番时缓存的旧封面 —— 保证同一部剧
                                    // 从追番页 / 排行榜进播放页封面一致。
                                    cover = dpCovers[item.key]?.takeIf { it.isNotBlank() }
                                        ?: item.cover,
                                    query = item.title,
                                    // 带上收藏时缓存的剧集页地址（url 在
                                    // 播放页解析成功后写入）。有值则播放页直连 detail，
                                    // 不再按剧名重新搜索 —— 这是「已对接还要搜一遍」的根因。
                                    startUrl = item.url,
                                    ruleName = "ZEY"
                                )
                                onOpenPlay()
                            },
                            onLongPress = { pendingRemove = item }
                        )
                    }
                }
            }
        }
    }

    pendingRemove?.let { target ->
        AppDialog(
            onDismissRequest = { pendingRemove = null },
            title = "取消追番",
            confirmLabel = "取消追番",
            onConfirm = {
                pendingRemove = null
                scope.launch {
                    FollowedAnimeStore.removeByKey(context.applicationContext, target.key)
                }
            },
            dismissLabel = "再想想",
            onDismiss = { pendingRemove = null },
            confirmColor = MaterialTheme.colorScheme.error
        ) {
            Text(
                text = "不再提醒《${target.title}》的更新。已有的记录会一并删除，不影响已下载的文件。",
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun FollowedRow(
    item: FollowedAnime,
    cover: String,
    onOpen: () -> Unit,
    onLongPress: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surface)
            .combinedClickable(onClick = onOpen, onLongClick = onLongPress)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(width = 54.dp, height = 74.dp)
                // 封面圆角与搜索框一致（5dp）。
                .clip(RoundedCornerShape(5.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            contentAlignment = Alignment.Center
        ) {
            if (cover.isNotBlank()) {
                com.duck.acg.ui.SkeletonCoverImage(
                    model = cover,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                // 空封面/解析未完成：显示流光骨架，不再画胶片占位图标。
                com.duck.acg.ui.CoverSkeleton(modifier = Modifier.fillMaxSize(), corner = 5.dp)
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            AppText(
                text = item.title,
                size = 14f,
                weight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(5.dp))
            AppText(
                text = progressLine(item),
                size = 11.5f,
                color = if (item.lastEpisode > 0) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
            Spacer(Modifier.height(3.dp))
            AppText(
                text = checkedLine(item.checkedAt),
                size = 11f,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
        Icon(
            imageVector = Icons.Rounded.Star,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp)
        )
    }
}

// 「已更新至 第12话」；还没检查过时给一句明确的引导，而不是显示「第0集」。
private fun progressLine(item: FollowedAnime): String = when {
    item.lastEpisode <= 0 -> "等待首次检查…"
    item.lastEpisodeName.isNotBlank() -> "已更新至 ${item.lastEpisodeName}"
    else -> "已更新至 第${item.lastEpisode}集"
}

private fun checkedLine(ts: Long): String {
    if (ts <= 0) return "尚未检查"
    val diff = System.currentTimeMillis() - ts
    val minute = 60_000L
    val hour = 60 * minute
    val day = 24 * hour
    return when {
        diff < minute -> "刚刚检查"
        diff < hour -> "${diff / minute} 分钟前检查"
        diff < day -> "${diff / hour} 小时前检查"
        diff < 7 * day -> "${diff / day} 天前检查"
        else -> SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(ts)) + " 检查"
    }
}
