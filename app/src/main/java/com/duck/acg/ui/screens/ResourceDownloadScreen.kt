package com.duck.acg.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.duck.acg.data.kazumi.PlayEpisode
import com.duck.acg.ui.AppText
import com.duck.acg.ui.BackTopBar
import com.duck.acg.ui.pressScaleClickable

// 与播放页选集 EpisodeChip 完全同款配色，保证风格统一。
private val ResChipIdleBg = Color(0xFFEFF1F4)
private val ResChipIdleFg = Color(0xFF5A5A5E)
private val ResChipSelectInk = Color(0xFF1C1C1E)

/**
 * 资源下载页（独立全屏页面，替代原下载弹窗）。
 * - 顶部 BackTopBar「资源下载」：蓝色返回按钮，与 App 其它页面一致；statusBars padding 与消息管理页同款。
 * - 4 列集数网格（复用播放页选集同款配色），点集数**直接加入下载列表**并提示。
 * - 已在下载列表里的集显示右上角绿色小勾角标。
 * - 底部双按钮：左「缓存全部」（白底灰描边，照抄更新弹窗「暂不更新」）、
 *   右「查看缓存列表」（黑底白字圆角 5dp，照抄「立即更新」+ 推荐按钮圆角）。
 */
@Composable
fun ResourceDownloadScreen(
    episodes: List<PlayEpisode>,
    cachedEpisodes: Set<Int>,
    onAddEpisode: (Int) -> Unit,
    onCacheAll: () -> Unit,
    onBack: () -> Unit,
    onViewCacheList: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.White)
            .windowInsetsPadding(WindowInsets.statusBars)
    ) {
        BackTopBar(title = "资源下载", onBack = onBack, background = Color.White)

        // 集数网格（全部显示，可滚动）
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            val columns = 4
            val rows = (episodes.size + columns - 1) / columns
            repeat(rows) { r ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
                ) {
                    repeat(columns) { c ->
                        val i = r * columns + c
                        if (i < episodes.size) {
                            val ep = episodes[i]
                            ResourceEpisodeCell(
                                text = ep.name,
                                cached = i in cachedEpisodes,
                                modifier = Modifier.weight(1f),
                                onClick = { onAddEpisode(i) }
                            )
                            Spacer(Modifier.width(10.dp))
                        } else {
                            Spacer(Modifier.weight(1f))
                            Spacer(Modifier.width(10.dp))
                        }
                    }
                }
            }
        }

        // 底部双按钮（整体上移一点，避免贴底/被系统手势条挡住）
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.White)
                .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
        ) {
            // 缓存全部：白底 + 灰描边，圆角 5dp 与推荐按钮一致
            ResDialogButton(
                label = "缓存全部",
                filled = false,
                modifier = Modifier.weight(1f),
                onClick = onCacheAll
            )
            Spacer(Modifier.width(12.dp))
            // 缓存列表：黑底白字 + 5dp 圆角（与推荐按钮一致），照抄「立即更新」按钮
            ResDialogButton(
                label = "缓存列表",
                filled = true,
                modifier = Modifier.weight(1f),
                onClick = onViewCacheList
            )
        }
    }
}

// 照抄「发现新版本」弹窗 UpdateDialogButton：filled=黑底白字（圆角 5dp 与推荐按钮一致），
// 非 filled=白底灰描边。
@Composable
private fun ResDialogButton(
    label: String,
    filled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(5.dp)
    Box(
        modifier = modifier
            .height(46.dp)
            .then(
                if (filled) {
                    Modifier.background(Color(0xFF1C1C1E), shape)
                } else {
                    Modifier
                        .background(Color.White, shape)
                        .border(1.dp, Color(0xFFC7C7CC), shape)
                }
            )
            .pressScaleClickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            color = if (filled) Color.White else Color(0xFF3A3A3C)
        )
    }
}

@Composable
private fun ResourceEpisodeCell(
    text: String,
    cached: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    // 与播放页 EpisodeChip 同款：已加入缓存用白底 + 黑描边 + 黑字，未加入浅灰底灰字。
    val bg by animateColorAsState(
        targetValue = if (cached) Color.White else ResChipIdleBg,
        animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
        label = "resEpBg"
    )
    val fg by animateColorAsState(
        targetValue = if (cached) ResChipSelectInk else ResChipIdleFg,
        animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
        label = "resEpFg"
    )
    Box(
        modifier = modifier
            .height(46.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .then(
                if (cached) Modifier.border(1.2.dp, ResChipSelectInk, RoundedCornerShape(6.dp))
                else Modifier
            )
            .pressScaleClickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontSize = 12.sp,
            fontWeight = if (cached) FontWeight.SemiBold else FontWeight.Medium,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        // 已加入缓存列表：右上角绿色小勾角标，一眼辨认。
        if (cached) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 2.dp, end = 2.dp)
                    .size(16.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xFF34C759)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = "已加入缓存",
                    tint = Color.White,
                    modifier = Modifier.size(11.dp)
                )
            }
        }
    }
}
