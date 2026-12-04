package com.duck.acg.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.duck.acg.R
import com.duck.acg.ui.AppText
import com.duck.acg.ui.theme.EmphasizedWeight
import kotlinx.coroutines.launch
import kotlin.math.abs

// 首次启动引导页。
//
// 4 页横向滑动：欢迎 → 高清画质 → 追番下载 → 登录同步。
// 纯白背景，简约线性图标，底部指示器 + 固定宽度按钮。
@Composable
fun OnboardingScreen(onFinished: () -> Unit) {
    val pagerState = rememberPagerState(pageCount = { PAGES.size })
    val scope = rememberCoroutineScope()
    val currentPage = pagerState.currentPage
    val isLastPage = currentPage == PAGES.lastIndex

    // 退出动画：点击「开始使用」/「跳过」后整页上移淡出，再露出登录页
    var exiting by remember { mutableStateOf(false) }
    val exitY = remember { Animatable(0f) }
    val exitAlpha = remember { Animatable(1f) }

    val finish: () -> Unit = {
        if (!exiting) {
            exiting = true
            scope.launch {
                exitY.animateTo(
                    targetValue = -0.35f,
                    animationSpec = tween(
                        durationMillis = 520,
                        easing = androidx.compose.animation.core.CubicBezierEasing(0.32f, 0.72f, 0f, 1f)
                    )
                )
                onFinished()
            }
            scope.launch {
                exitAlpha.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(
                        durationMillis = 420,
                        easing = androidx.compose.animation.core.FastOutSlowInEasing
                    )
                )
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.White)
            .graphicsLayer {
                alpha = exitAlpha.value
                translationY = size.height * exitY.value
            }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars)
        ) {
            // ===== 内容区（Pager，纯白背景） =====
            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                beyondViewportPageCount = 1,
                userScrollEnabled = !exiting
            ) { page ->
                // 页面切换时做缩放 + 位移动画，让过渡更丝滑
                val pageOffset = (page - pagerState.currentPage) -
                    pagerState.currentPageOffsetFraction
                OnboardingPage(
                    index = page,
                    modifier = Modifier.graphicsLayer {
                        val off = pageOffset.coerceIn(-1f, 1f)
                        alpha = 1f - abs(off) * 0.22f
                        scaleX = 1f - abs(off) * 0.05f
                        scaleY = 1f - abs(off) * 0.05f
                        translationY = abs(off) * 16.dp.toPx()
                    }
                )
            }

            // ===== 底部控制区（白底，无黑色块） =====
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // 圆点指示器（宽度平滑过渡）
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PAGES.forEachIndexed { index, _ ->
                        val selected = index == currentPage
                        val dotWidth by animateDpAsState(
                            targetValue = if (selected) 26.dp else 8.dp,
                            animationSpec = tween(380),
                            label = "dotWidth"
                        )
                        Box(
                            modifier = Modifier
                                .height(8.dp)
                                .width(dotWidth)
                                .clip(CircleShape)
                                .background(
                                    if (selected) Color(0xFF1C1C1E)
                                    else Color(0xFF1C1C1E).copy(alpha = 0.18f)
                                )
                        )
                    }
                }

                Spacer(Modifier.height(26.dp))

                // 跳过 + 下一页 / 开始
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    // 跳过（最后一页不显示，留占位保持按钮右对齐）
                    if (!isLastPage) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(enabled = !exiting, onClick = finish)
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                        ) {
                            AppText(
                                text = "跳过",
                                size = 15f,
                                color = Color(0xFF8E8E93),
                                weight = FontWeight.Medium
                            )
                        }
                    } else {
                        Spacer(Modifier.width(1.dp))
                    }

                    // 下一页 / 开始使用（黑底白字，固定宽度不随文字变长）
                    // 慢回弹按压（与登录/注册按钮同款）：低刚度 + 欠阻尼
                    // spring，点击/长按都有柔和果冻感，节奏舒缓。
                    val obInteraction = remember { MutableInteractionSource() }
                    val obPressed by obInteraction.collectIsPressedAsState()
                    val obScale by animateFloatAsState(
                        targetValue = if (obPressed && !exiting) 0.95f else 1f,
                        animationSpec = androidx.compose.animation.core.spring(
                            dampingRatio = 0.6f,
                            stiffness = androidx.compose.animation.core.Spring.StiffnessLow
                        ),
                        label = "onboardingBtnScale"
                    )
                    Box(
                        modifier = Modifier
                            .height(50.dp)
                            .width(140.dp)
                            .graphicsLayer {
                                scaleX = obScale
                                scaleY = obScale
                            }
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF1C1C1E))
                            .clickable(
                                interactionSource = obInteraction,
                                indication = null,
                                enabled = !exiting,
                                onClick = {
                                    if (isLastPage) finish()
                                    else scope.launch {
                                        pagerState.animateScrollToPage(
                                            currentPage + 1,
                                            animationSpec = tween(
                                                durationMillis = 480,
                                                easing = androidx.compose.animation.core.CubicBezierEasing(0.32f, 0.72f, 0f, 1f)
                                            )
                                        )
                                    }
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        AppText(
                            text = if (isLastPage) "开始使用" else "下一页",
                            size = 16f,
                            weight = EmphasizedWeight,
                            color = Color.White
                        )
                    }
                }
            }
        }
    }
}

// 单页引导内容
@Composable
private fun OnboardingPage(index: Int, modifier: Modifier = Modifier) {
    val page = PAGES[index]
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        // 插图
        OnboardingIllustration(index)

        Spacer(Modifier.height(48.dp))

        // 标题
        AppText(
            text = page.title,
            size = 26f,
            weight = EmphasizedWeight,
            color = Color(0xFF1C1C1E),
            textAlign = TextAlign.Center,
            maxLines = 2
        )

        Spacer(Modifier.height(14.dp))

        // 副标题
        AppText(
            text = page.subtitle,
            size = 15f,
            color = Color(0xFF8E8E93),
            textAlign = TextAlign.Center,
            maxLines = 4,
            modifier = Modifier.padding(horizontal = 8.dp)
        )
    }
}

// 插图：
// - 第 0 页用应用品牌图标 auth_brand.png；
// - 其余页面用纯线性图标，不加任何圆圈/背景框，简约风格。
@Composable
private fun OnboardingIllustration(index: Int) {
    when (index) {
        0 -> {
            Image(
                painter = painterResource(R.drawable.auth_brand),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(112.dp)
                    .shadow(
                        elevation = 14.dp,
                        shape = RoundedCornerShape(28.dp),
                        clip = false
                    )
                    .clip(RoundedCornerShape(28.dp))
            )
        }
        else -> {
            val icon = when (index) {
                1 -> Icons.Outlined.AutoAwesome
                2 -> Icons.Outlined.Download
                else -> Icons.Outlined.Sync
            }
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = Color(0xFF1C1C1E),
                modifier = Modifier.size(72.dp)
            )
        }
    }
}

private data class OnboardingPage(
    val title: String,
    val subtitle: String
)

private val PAGES = listOf(
    OnboardingPage(
        title = "欢迎来到 Duck 动漫",
        subtitle = "海量动漫资源，随时随地畅快追番"
    ),
    OnboardingPage(
        title = "高清画质 · 智能增强",
        subtitle = "GPU 着色器实时增强画质，细节更清晰，播放流畅不卡顿"
    ),
    OnboardingPage(
        title = "追番提醒 · 离线缓存",
        subtitle = "新番更新第一时间通知，支持离线下载，无网也能看"
    ),
    OnboardingPage(
        title = "登录同步你的一切",
        subtitle = "登录后同步追番、下载与播放进度，多端无缝衔接"
    )
)
