package com.duck.acg.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.duck.acg.data.ContinueWatchingItem
import com.duck.acg.data.ContinueWatchingStore
import com.duck.acg.data.kazumi.AnimePlaySession
import com.duck.acg.data.kazumi.BrowseSession
import kotlinx.coroutines.delay

// 「继续观看」启动弹窗。
//
// 每次冷启动 App 显示一次（进程内不重复弹）：
// - 长方形圆角卡片，悬在底部导航栏上方一点点；
// - 左侧蓝色圆形倒计时进度条（5 秒），圆心显示剩余秒数，走完自动收起；
// - 进度条右侧是上次观看的封面，封面底部一条真实播放进度的长条
// （上次看到的位置 / 总时长，播放页每 5 秒喂一次 [ContinueWatchingStore]）；
// - 最右是蓝色圆形播放按钮：一键回到播放页并自动 seek 到上次位置
// （seek 由播放页既有的 PlaybackProgressStore 逻辑完成，无需额外传参）。
//
// 出入场动画：底部滑入 + 淡入（spring 回弹），收起时滑出 + 淡出。
private const val POPUP_TOTAL_MS = 5_000L
private val CountdownBlue = Color(0xFF2F6BFF)
private val CountdownTrack = Color(0xFFE6EAF2)

@Composable
fun ContinueWatchingPopup(
    bottomPad: Dp,
    onOpenPlay: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var item by remember { mutableStateOf<ContinueWatchingItem?>(null) }
    var visible by remember { mutableStateOf(false) }

    // 每次冷启动（进程生命周期内）只弹一次
    LaunchedEffect(Unit) {
        if (BrowseSession.continuePopupShown) return@LaunchedEffect
        val got = runCatching { ContinueWatchingStore.get(context) }.getOrNull()
        if (got == null || got.positionMs <= 0L) return@LaunchedEffect
        item = got
        BrowseSession.continuePopupShown = true
        visible = true
        // 封面自愈：存储的封面是播放当时的快照，旧版本可能已把
        // 串台封面（如「仙逆」存成「仙逆剧场版」的电影图）持久化。这里按标题
        // 重新解析正确封面：页内立即替换 + 回写持久化，下次冷启动直接是对的。
        runCatching {
            val card = kotlinx.coroutines.withTimeoutOrNull(6000) { resolveDpCardForTitle(got.title) }
            val poster = card?.poster.orEmpty()
            if (poster.isNotBlank() && poster != got.cover) {
                item = item?.copy(cover = poster)
                ContinueWatchingStore.updateCover(context, got.title, poster)
            }
        }
    }

    // 5 秒倒计时：改用 Animatable 线性补间 —— 每一帧都由渲染时钟插值，
    // 代替原来「每 50ms 手动跳一格」的步进驱动（协程调度有抖动，观感一顿一顿）。
    val countdown = remember { Animatable(1f) }
    LaunchedEffect(item?.updatedAt) {
        if (item == null || !visible) return@LaunchedEffect
        countdown.snapTo(1f)
        countdown.animateTo(
            0f,
            animationSpec = tween(durationMillis = POPUP_TOTAL_MS.toInt(), easing = LinearEasing)
        )
        visible = false
    }

    val current = item ?: return
    val progress = countdown.value
    // 圆心秒数只在整数变化时重组文字（避免每帧重排）
    val remainSeconds by remember {
        derivedStateOf { kotlin.math.ceil(countdown.value * 5).toInt().coerceIn(0, 5) }
    }
    val watched = if (current.durationMs > 0L) {
        (current.positionMs.toFloat() / current.durationMs).coerceIn(0f, 1f)
    } else 0f

    AnimatedVisibility(
        visible = visible,
        // 出场：从底部（导航栏方向）带一点回弹滑入 + 淡入；进场：滑出 + 淡出
        // 丝滑化：淡入 180 → 260ms；出场滑出 230 → 300ms、
        // 淡出 170 → 220ms，缓动换 iOS cubic-bezier(0.32,0.72,0,1)
        // （原来是 FastOutLinearIn，收尾太"窜"，用户反馈不丝滑）
        enter = slideInVertically(
            animationSpec = spring(
                dampingRatio = 0.78f,
                stiffness = Spring.StiffnessMediumLow
            )
        ) { it + 40 } + fadeIn(tween(260, easing = androidx.compose.animation.core.CubicBezierEasing(0.32f, 0.72f, 0f, 1f))),
        exit = slideOutVertically(
            animationSpec = tween(300, easing = androidx.compose.animation.core.CubicBezierEasing(0.32f, 0.72f, 0f, 1f))
        ) { it + 40 } + fadeOut(tween(220, easing = androidx.compose.animation.core.CubicBezierEasing(0.32f, 0.72f, 0f, 1f))),
        modifier = modifier.padding(bottom = bottomPad + 10.dp)
    ) {
        Row(
            modifier = Modifier
                .padding(horizontal = 16.dp)
                .fillMaxWidth()
                .height(66.dp)
                // 圆角与「推荐」按钮一致（5dp）
                .shadow(12.dp, RoundedCornerShape(5.dp))
                .clip(RoundedCornerShape(5.dp))
                .background(Color.White),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Spacer(Modifier.width(12.dp))

            // ── 蓝色圆形倒计时进度条（5s，缩小版），圆心显示剩余秒数 ──
            Box(
                modifier = Modifier.size(34.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(Modifier.fillMaxSize()) {
                    val stroke = 3.5.dp.toPx()
                    val inset = stroke / 2f
                    val arcSize = Size(size.width - stroke, size.height - stroke)
                    drawArc(
                        color = CountdownTrack,
                        startAngle = -90f, sweepAngle = 360f, useCenter = false,
                        topLeft = Offset(inset, inset), size = arcSize,
                        style = Stroke(width = stroke, cap = StrokeCap.Round)
                    )
                    drawArc(
                        color = CountdownBlue,
                        startAngle = -90f, sweepAngle = 360f * progress, useCenter = false,
                        topLeft = Offset(inset, inset), size = arcSize,
                        style = Stroke(width = stroke, cap = StrokeCap.Round)
                    )
                }
                Text(
                    text = "$remainSeconds",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF1B2333)
                )
            }

            Spacer(Modifier.width(12.dp))

            // ── 上次观看封面（竖版海报，参考主流 App「继续观看」样式）──
            Box(
                modifier = Modifier
                    .width(40.dp)
                    .height(54.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
            ) {
                if (current.cover.isNotBlank()) {
                    com.duck.acg.ui.SkeletonCoverImage(
                        model = current.cover,
                        contentDescription = current.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    com.duck.acg.ui.CoverSkeleton(modifier = Modifier.fillMaxSize())
                }
            }

            Spacer(Modifier.width(11.dp))

            // ── 中间：动漫名称在上，5 秒倒计时长条进度条在名称正下方 ──
            Column(Modifier.weight(1f)) {
                Text(
                    text = "继续观看《${current.title}》",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color(0xFF1B2333),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(7.dp))
                // 5 秒倒计时进度条：圆角胶囊长条，与圆形倒计时同节奏递减
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(50))
                        .background(CountdownTrack)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progress)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(50))
                            .background(CountdownBlue)
                    )
                }
            }

            Spacer(Modifier.width(10.dp))

            // ── 长方形「播放」按钮：一键续播 ──
            Box(
                modifier = Modifier
                    .height(38.dp)
                    .width(64.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(CountdownBlue)
                    .clickable {
                        visible = false
                        AnimePlaySession.open(
                            title = current.title,
                            cover = current.cover,
                            query = current.title,
                            ruleName = current.rule
                        )
                        onOpenPlay()
                    },
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "播放",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color.White
                    )
                }
            }

            Spacer(Modifier.width(12.dp))
        }
    }
}
