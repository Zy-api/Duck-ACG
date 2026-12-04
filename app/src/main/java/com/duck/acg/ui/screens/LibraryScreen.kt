package com.duck.acg.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.rounded.Theaters
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.duck.acg.AppViewModel
import com.duck.acg.data.AnimeFavorite
import com.duck.acg.data.AnimeFavoriteStore
import com.duck.acg.data.FollowedAnimeStore
import com.duck.acg.data.ResourceItem
import com.duck.acg.data.kazumi.AnimePlaySession
import com.duck.acg.ui.AppDialog
import com.duck.acg.ui.AppText
import com.duck.acg.ui.EmptyState
import com.duck.acg.ui.LoadFailedState
import com.duck.acg.ui.theme.EmphasizedWeight
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

// 「收藏」页（导航栏第 3 格）。
//
// 由原「资源」页改造。
// 删追番页签 / 删白色顶栏 / 整页纯白 / 图标换星星。
// 按用户要求：
// - 删掉「最近观看」横向滚动带；
// - 播放页星标已改为「追番 + 收藏」双写（见 AnimePlayScreen），
// 本页列表改为展示番剧收藏：白色卡片 + 左侧封面 + 片名 + 副标题
// + 右侧蓝色圆形播放按钮；
// - 有收藏就显示卡片列表，不再出现「暂无收藏」占位（只有真没有时才显示空态）。
//
// 资源库收藏（ResourceRow）保留：两类收藏都有时一起展示，
// 资源库默认为空，日常看到的就是番剧收藏卡片。
@Composable
fun LibraryScreen(
    vm: AppViewModel,
    onOpenResource: (ResourceItem) -> Unit,
    onOpenPlay: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // 实时网络状态：离线时收藏页显示「加载失败」而非白屏/假死。
    val net by vm.netState.collectAsState()

    val resources by vm.resources.collectAsState()
    val favorites by vm.favorites.collectAsState()
    val categories by vm.categories.collectAsState()
    val categoryNames = remember(categories) { categories.associate { it.id to it.name } }

    val favoriteFlow = remember { AnimeFavoriteStore.flow(context.applicationContext) }
    val animeFavorites by favoriteFlow.collectAsStateWithLifecycle(initialValue = emptyList())

    // 追番进度：收藏卡片副标题要显示「已更新至 第N话」，数据在追番表里。
    val followedFlow = remember { FollowedAnimeStore.flow(context.applicationContext) }
    val followedList by followedFlow.collectAsStateWithLifecycle(initialValue = emptyList())

    // 长按待取消收藏的条目
    var pendingRemove by remember { mutableStateOf<AnimeFavorite?>(null) }

    val libraryFavorites = remember(resources, favorites) {
        val ids = favorites.map { it.resourceId }.toSet()
        resources.filter { it.id in ids }
    }

    val hasAnyFavorite = animeFavorites.isNotEmpty() || libraryFavorites.isNotEmpty()

    Column(
        modifier = Modifier
            .fillMaxSize()
            // 整页纯白。
            .background(Color.White)
            .windowInsetsPadding(WindowInsets.statusBars)
    ) {
        // 顶部标题「收藏」恢复（位置同当初的「库」），
        // 但不带白色卡片底 —— fix151 用户要删的是那条白色横条，
        // 不是标题文字本身。这里直接用裸文字居中，不占卡片。
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp, bottom = 14.dp),
            contentAlignment = Alignment.Center
        ) {
            AppText(
                text = "收藏",
                size = 20f,
                weight = EmphasizedWeight,
                color = MaterialTheme.colorScheme.onSurface
            )
        }

        // 列表再往下让一点（标题下 14dp + 这里 6dp），
        // 之前内容紧贴状态栏显得「太靠上」。
        Spacer(Modifier.height(6.dp))

        if (!net.online) {
            // 收藏数据虽为本地存储，但按需求：离线时整页统一显示「加载失败」，
            // 联网后 net.online 变 true 自动重组、正常展示收藏列表。
            LoadFailedState(
                message = "网络未连接，请检查网络后重试",
                onRetry = { scope.launch { } }
            )
        } else if (!hasAnyFavorite) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                EmptyState(icon = Icons.Rounded.Star, title = "暂无收藏")
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 104.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // 番剧收藏在前：这是影视主场景，用户最常点的
                items(animeFavorites, key = { it.key }) { item ->
                    FavoriteRow(
                        item = item,
                        progressLine = progressLineOf(followedList, item.key),
                        onOpen = {
                            AnimePlaySession.open(
                                title = item.title,
                                cover = item.cover,
                                query = item.title,
                                startUrl = item.url,
                                ruleName = item.rule
                            )
                            onOpenPlay()
                        },
                        onLongPress = { pendingRemove = item }
                    )
                }
                // 资源库收藏（默认空，有才显示）
                items(libraryFavorites, key = { "res_" + it.id }) { item ->
                    ResourceRow(
                        resource = item,
                        categoryName = categoryNames[item.categoryId] ?: "未分类",
                        favorite = true,
                        onToggleFavorite = { vm.toggleFavorite(item.id) },
                        onDownload = { vm.enqueueDownload(item) },
                        onClick = { onOpenResource(item) }
                    )
                }
            }
        }
    }

    pendingRemove?.let { target ->
        AppDialog(
            onDismissRequest = { pendingRemove = null },
            title = "取消收藏",
            confirmLabel = "取消收藏",
            onConfirm = {
                pendingRemove = null
                scope.launch {
                    AnimeFavoriteStore.removeByKey(context.applicationContext, target.key)
                }
            },
            dismissLabel = "再想想",
            onDismiss = { pendingRemove = null },
            confirmColor = MaterialTheme.colorScheme.error
        ) {
            Text(
                text = "把《${target.title}》从收藏里移除？追番不受影响，仍会在「我的追番」里更新。",
                fontSize = 14.sp,
                lineHeight = 20.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

// 从追番表里找同一部（key 相同）的更新进度；没在追就返回一句引导文案。
private fun progressLineOf(
    followed: List<com.duck.acg.data.FollowedAnime>,
    key: String
): String {
    val f = followed.firstOrNull { it.key == key } ?: return "点右侧按钮继续观看"
    return when {
        f.lastEpisode <= 0 -> "等待检查更新…"
        f.lastEpisodeName.isNotBlank() -> "已更新至 ${f.lastEpisodeName}"
        else -> "已更新至 第${f.lastEpisode}集"
    }
}

// 收藏卡片（用户指定样式）：
// 白色卡片，左边封面，片名 + 副标题，右边一个蓝色圆形播放按钮。
// 页面本身也是白的，所以卡片加 1dp 浅灰描边来分界；圆角 5dp（与全项目一致）。
// 整卡可点 = 打开播放；长按 = 取消收藏。
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun FavoriteRow(
    item: AnimeFavorite,
    progressLine: String,
    onOpen: () -> Unit,
    onLongPress: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(5.dp))
            .background(Color.White)
            .border(1.dp, Color(0xFFECEDEF), RoundedCornerShape(5.dp))
            .combinedClickable(onClick = onOpen, onLongClick = onLongPress)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(width = 54.dp, height = 74.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            contentAlignment = Alignment.Center
        ) {
            if (item.cover.isNotBlank()) {
                com.duck.acg.ui.SkeletonCoverImage(
                    model = item.cover,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Theaters,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            AppText(
                text = item.title,
                size = 14.5f,
                weight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(5.dp))
            // 副标题第一行：更新进度（数据来自追番表）
            AppText(
                text = progressLine,
                size = 11.5f,
                color = if (progressLine.startsWith("已更新")) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
            Spacer(Modifier.height(3.dp))
            // 副标题第二行：收藏时间
            if (item.createdAt > 0) {
                AppText(
                    text = "收藏于 " + SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date(item.createdAt)),
                    size = 11f,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}
