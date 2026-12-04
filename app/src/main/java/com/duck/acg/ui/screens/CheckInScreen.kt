package com.duck.acg.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.ui.platform.LocalContext
import com.duck.acg.data.PointStore
import com.duck.acg.data.NetworkMonitor
import com.duck.acg.ui.AppCard
import com.duck.acg.ui.BackTopBar
import com.duck.acg.ui.SectionLabel

// 每日签到 + 积分兑换页。
//
// 签到：第 1~3 天 50 积分，第 4~7 天 100 积分，7 天循环。
// 兑换：VIP 1天=500 / SVIP 1天=1000 / VIP 30天=5000 / SVIP 30天=10000。
@Composable
fun CheckInScreen(onBack: () -> Unit, onToast: (String) -> Unit = {}) {
    val version = PointStore.stateVersion.value
    val points = remember(version) { PointStore.getPoints() }
    // 积分变化时平滑过渡，避免瞬间跳变
    val animatedPoints by animateIntAsState(
        targetValue = points,
        animationSpec = tween(durationMillis = 900)
    )
    val context = LocalContext.current
    val growth = remember(version) { PointStore.getGrowth() }
    val level = remember(version) { PointStore.growthLevel() }
    val streak = remember(version) { PointStore.getStreakDays() }
    val canCheckIn = remember(version) { PointStore.canCheckInToday() }
    val currentDay = remember(version) { PointStore.currentCheckInDay() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFF5F5F7))
            .windowInsetsPadding(WindowInsets.statusBars)
    ) {
        // 顶栏底色与页面底色（浅灰 0xFFF5F5F7）一致，去掉突兀的白色横条
        BackTopBar(title = "每日签到", onBack = onBack, background = Color(0xFFF5F5F7))

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
        ) {
            Spacer(Modifier.height(14.dp))

            // 顶部积分概览（金渐变卡）
            Box(
                modifier = Modifier
                    .fillMaxWidth()
            // 圆角与「推荐」按钮一致（5dp）
            .clip(RoundedCornerShape(5.dp))
            .background(
                brush = Brush.linearGradient(
                    colors = listOf(Color(0xFF2B2110), Color(0xFF1A1408))
                )
            )
            .border(1.dp, Color(0x55D4AF37), RoundedCornerShape(5.dp))
                    .padding(horizontal = 18.dp, vertical = 18.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("我的积分", fontSize = 12.sp, color = Color(0xFFE8C46A))
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = animatedPoints.toString(),
                            fontSize = 32.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "成长值 ${growth.toInt()} · V$level",
                            fontSize = 12.sp,
                            color = Color(0xFFC9B07A)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                        // 圆角与「推荐」按钮一致（5dp）
                        .clip(RoundedCornerShape(5.dp))
                        .background(Color(0x33D4AF37))
                        .border(1.dp, Color(0x66D4AF37), RoundedCornerShape(5.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "V$level",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFE8C46A)
                        )
                    }
                }
            }

            Spacer(Modifier.height(18.dp))

            // 签到区
            AppCard(
                modifier = Modifier.fillMaxWidth(),
                color = Color.White,
                // 圆角与「推荐」按钮一致（5dp）
                cornerRadius = 5.dp
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "每日签到",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF1C1C1E)
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            "已连续 $streak 天",
                            fontSize = 12.sp,
                            color = Color(0xFF8E8E93)
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        (1..7).forEach { day ->
                            CheckInDayCell(
                                day = day,
                                points = if (day <= 3) 50 else 100,
                                checked = day < currentDay || (!canCheckIn && day == currentDay),
                                isToday = canCheckIn && day == currentDay,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(
                                if (canCheckIn) Brush.linearGradient(
                                    listOf(Color(0xFF1C1C1E), Color(0xFF3A3A3C))
                                ) else Brush.linearGradient(listOf(Color(0xFFE5E5EA), Color(0xFFD8D8DD)))
                            )
                            .clickable(enabled = canCheckIn) {
                                // 无网络时不允许签到，给出浮层提示（全局 toast）
                                if (!NetworkMonitor(context.applicationContext).current().online) {
                                    onToast("无互联网连接")
                                    return@clickable
                                }
                                vibrate(context)
                                val earned = PointStore.checkIn()
                                if (earned > 0) onToast("签到成功，获得 $earned 积分")
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (canCheckIn) "立即签到" else "今日已签到",
                            color = if (canCheckIn) Color.White else Color(0xFF8E8E93),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Spacer(Modifier.height(20.dp))

            // 积分兑换
            SectionLabel("积分兑换会员")
            AppCard(
                modifier = Modifier.fillMaxWidth(),
                color = Color.White,
                // 圆角与「推荐」按钮一致（5dp）
                cornerRadius = 5.dp
            ) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                    PointStore.exchangeOptions.forEachIndexed { idx, opt ->
                        ExchangeRow(
                            option = opt,
                            enough = points >= opt.cost,
                            onExchange = {
                                // 无网络时不允许兑换，给出浮层提示（全局 toast）
                                if (!NetworkMonitor(context.applicationContext).current().online) {
                                    onToast("无互联网连接")
                                } else if (PointStore.exchange(opt)) {
                                    onToast("兑换成功：${opt.label}")
                                } else {
                                    onToast("积分不足")
                                }
                            }
                        )
                        if (idx < PointStore.exchangeOptions.lastIndex) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(0.5.dp)
                                    .background(Color(0xFFF0F0F3))
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(24.dp))
        }
    }
}

// 签到日历里的单天格子。
@Composable
private fun CheckInDayCell(
    day: Int,
    points: Int,
    checked: Boolean,
    isToday: Boolean,
    modifier: Modifier = Modifier
) {
    val bg = when {
        checked -> Color(0xFF1C1C1E)
        isToday -> Color(0xFFF0F0F3)
        else -> Color(0xFFF7F7FA)
    }
    val borderColor = when {
        checked -> Color(0xFF1C1C1E)
        isToday -> Color(0xFF1C1C1E)
        else -> Color.Transparent
    }
    Box(
        modifier = modifier
            .height(72.dp)
            // 圆角与「推荐」按钮一致（5dp）
            .clip(RoundedCornerShape(5.dp))
            .background(bg)
            .border(1.dp, borderColor, RoundedCornerShape(5.dp)),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (checked) {
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .background(Color.White),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Rounded.Check,
                        contentDescription = null,
                        tint = Color(0xFF1C1C1E),
                        modifier = Modifier.size(13.dp)
                    )
                }
            } else {
                Text(
                    "第${day}天",
                    fontSize = 11.sp,
                    color = if (isToday) Color(0xFF1C1C1E) else Color(0xFF8E8E93)
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                "$points",
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                color = if (checked) Color.White else if (isToday) Color(0xFF1C1C1E) else Color(0xFF8E8E93)
            )
        }
    }
}

// 单条兑换行。
@Composable
private fun ExchangeRow(
    option: PointStore.ExchangeOption,
    enough: Boolean,
    onExchange: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                option.label,
                fontSize = 15.sp,
                color = Color(0xFF1C1C1E),
                fontWeight = FontWeight.Medium
            )
            Spacer(Modifier.height(2.dp))
            Text(
                "${option.cost} 积分",
                fontSize = 12.sp,
                color = if (enough) Color(0xFFB8860B) else Color(0xFFC7C7CC)
            )
        }
        Box(
            modifier = Modifier
                .width(72.dp)
                .height(32.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(
                    if (enough) Brush.linearGradient(
                        listOf(Color(0xFF1C1C1E), Color(0xFF3A3A3C))
                    ) else Brush.linearGradient(listOf(Color(0xFFE5E5EA), Color(0xFFD8D8DD)))
                )
                .clickable(enabled = enough) { onExchange() },
            contentAlignment = Alignment.Center
        ) {
            Text(
                "兑换",
                fontSize = 13.sp,
                color = if (enough) Color.White else Color(0xFF8E8E93),
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center
            )
        }
    }
}

// 签到触感反馈：点击「立即签到」时轻振动一下。
// 兼容 Android 8.0（API 26+ 用 VibrationEffect）及更早版本；
// 无振动器的设备静默忽略。
private fun vibrate(context: Context) {
    val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator ?: return
    try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrator.vibrate(VibrationEffect.createOneShot(30, VibrationEffect.DEFAULT_AMPLITUDE))
        } else {
            @Suppress("DEPRECATION")
            vibrator.vibrate(30)
        }
    } catch (_: Exception) {
        // 设备无振动器等异常，忽略
    }
}
