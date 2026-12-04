package com.duck.acg.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// 平板 / 大屏自适应：手机（宽度 < 600dp）一律保持原样，
// 平板按当前窗口宽度分档放大「网格列数 / 横幅高度 / 卡片尺寸」，
// 避免宽屏上 3 列封面被拉得过大、横幅被压成扁条、卡片显得过小。
//
// 用 screenWidthDp（随横竖屏 / 分屏变化）而非 smallestScreenWidthDp，
// 这样横屏能放更多列。所有函数都是 @Composable，需在组合上下文调用。

// 封面网格列数：手机 3（不变），平板递增。
@Composable
fun gridColumns(): Int {
    val w = LocalConfiguration.current.screenWidthDp
    return when {
        w >= 1120 -> 6
        w >= 840 -> 5
        w >= 600 -> 4
        else -> 3
    }
}

// 轮播横幅高度：手机 176dp（不变），平板按宽度抬高，避免宽屏被压成扁条。
@Composable
fun bannerHeight(): Dp {
    val w = LocalConfiguration.current.screenWidthDp
    return when {
        w >= 1120 -> 264.dp
        w >= 840 -> 224.dp
        w >= 600 -> 196.dp
        else -> 176.dp
    }
}

// 历史观看横幅卡片宽 / 高（原 88×52），平板等比放大。
@Composable
fun historyCardWidth(): Dp =
    if (LocalConfiguration.current.screenWidthDp >= 600) 128.dp else 88.dp

@Composable
fun historyCardHeight(): Dp =
    if (LocalConfiguration.current.screenWidthDp >= 600) 76.dp else 52.dp

// 播放页详情左侧封面宽度（原 64dp），平板放大避免显小。
@Composable
fun detailCoverWidth(): Dp {
    val w = LocalConfiguration.current.screenWidthDp
    return when {
        w >= 1120 -> 104.dp
        w >= 840 -> 88.dp
        w >= 600 -> 76.dp
        else -> 64.dp
    }
}
