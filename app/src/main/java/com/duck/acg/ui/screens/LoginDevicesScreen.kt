package com.duck.acg.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.duck.acg.R
import com.duck.acg.data.LoginDevice
import com.duck.acg.data.getLoginDevices
import com.duck.acg.data.refreshLoginDevices
import com.duck.acg.ui.AppCard
import com.duck.acg.ui.AppDivider
import com.duck.acg.ui.AppText
import com.duck.acg.ui.BackTopBar
import com.duck.acg.ui.SectionLabel
import com.duck.acg.ui.theme.PageGray

// 在线绿 / 离线灰（与全站强调色风格一致）。
private val OnlineGreen = Color(0xFF34C759)
private val OfflineGray = Color(0xFFC7C7CC)

// 「登录设备」页面（原「登录设备」弹窗改版）。
//
// 顶部展示登录设备数（含在线数），下方列表逐项展示：
// 手机型号（如「一加Ace6」，英文首字母大写）、登录地区（省 + 市）、在线状态。
@Composable
fun LoginDevicesScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var summary by remember { mutableStateOf(getLoginDevices(context)) }
    val onlineCount = summary.devices.count { it.online }

    // 进页面后按出口 IP 刷新真实省 / 市，拿到结果立即更新（失败则沿用缓存）
    LaunchedEffect(Unit) {
        summary = refreshLoginDevices(context)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PageGray)
            .windowInsetsPadding(WindowInsets.statusBars)
            .verticalScroll(rememberScrollState())
    ) {
        BackTopBar(title = "登录设备", onBack = onBack, background = PageGray)
        Spacer(Modifier.height(12.dp))

        // 概览：登录设备数 + 在线数
        AppCard(
            modifier = Modifier.padding(horizontal = 16.dp),
            // 显式白色 + 5dp：与「推荐」按钮圆角一致（iOS 主题的 surface 偏灰）。
            color = Color.White,
            cornerRadius = 5.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    AppText(
                        text = "登录设备数",
                        size = 14f,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AppText(
                            text = "${summary.total}",
                            size = 34f,
                            weight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        AppText(
                            text = " 台",
                            size = 15f,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 2.dp)
                        )
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    AppText(
                        text = "当前在线",
                        size = 14f,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(6.dp))
                    AppText(
                        text = "$onlineCount",
                        size = 34f,
                        weight = FontWeight.SemiBold,
                        color = OnlineGreen
                    )
                }
            }
        }

        SectionLabel("设备列表")

        Column(modifier = Modifier.padding(horizontal = 16.dp)) {
            summary.devices.forEachIndexed { index, device ->
                DeviceCard(device = device)
                if (index != summary.devices.lastIndex) Spacer(Modifier.height(12.dp))
            }
        }

        Spacer(Modifier.height(16.dp))
        AppText(
            text = "以下设备均登录了你的账号，如发现陌生设备，请尽快修改密码。",
            size = 12f,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp)
        )
        Spacer(Modifier.height(24.dp))
    }
}

// 单台设备卡片：机型 + 当前设备标记 + 地区（省/市）+ 在线状态 + 最近活跃。
@Composable
private fun DeviceCard(device: LoginDevice) {
    // 设备列表卡片：显式白色（iOS 主题 surface 是灰的）+ 5dp 圆角。
    AppCard(color = Color.White, cornerRadius = 5.dp) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            // 头部：机型 + 当前设备标记
            Row(verticalAlignment = Alignment.CenterVertically) {
                // 手机图标改为矢量图（SVG path）：深色机身 + 浅灰屏幕 + 顶部胶囊。
                // 用 Image 而非 Icon，避免单色 tint 把机身/屏幕/胶囊三层配色覆盖掉。
                Image(
                    painter = painterResource(R.drawable.ic_device_phone),
                    contentDescription = null,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(Modifier.width(8.dp))
                AppText(
                    text = device.displayName,
                    size = 16f,
                    weight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                if (device.isCurrent) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(4.dp)
                    ) {
                        AppText(
                            text = "当前设备",
                            size = 12f,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            AppDivider(inset = 0.dp)
            Spacer(Modifier.height(12.dp))

            // 地区（省 + 市）
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.LocationOn,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                AppText(text = "地区", size = 14f, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(8.dp))
                AppText(
                    text = listOf(device.province, device.city)
                        .filter { it.isNotBlank() && it != "—" }
                        .distinct()
                        .joinToString(" ")
                        .ifBlank { "—" },
                    size = 14f,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            Spacer(Modifier.height(10.dp))

            // 在线状态 + 最近活跃（绿点用 18dp 容器包裹，与上方地区图标左对齐）
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier.size(18.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(if (device.online) OnlineGreen else OfflineGray)
                    )
                }
                Spacer(Modifier.width(6.dp))
                AppText(
                    text = if (device.online) "在线" else "离线",
                    size = 14f,
                    color = if (device.online) OnlineGreen else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.weight(1f))
                AppText(
                    text = device.lastActive,
                    size = 13f,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
