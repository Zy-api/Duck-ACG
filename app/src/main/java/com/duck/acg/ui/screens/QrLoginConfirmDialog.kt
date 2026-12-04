package com.duck.acg.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Tablet
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.duck.acg.R
import com.duck.acg.data.AuthQrApi
import com.duck.acg.data.DeviceInfo
import com.duck.acg.data.GeoCn
import com.duck.acg.ui.AppText

// 扫码登录确认登录弹窗 —— 微信模式，弹在扫码端（已登录的那台设备）。
//
// 交互：
// 出码方（登录页显示二维码）→ 扫码方用已登录设备扫码
// → 扫码方本机弹出本弹窗：「XX 设备在 XX 地点 请求登录你的账号」
// → 用户点「确认登录」→ 把本机登录态授权给那台设备
// → 出码方接管登录态并进入 App
//
// 与旧版（出码方弹确认页）的区别：授权动作发生在持有账号的人手边的设备上，
// 符合微信「手机确认登录电脑」的直觉，也让二维码被旁人拍走时无法静默交出账号。
//
// 样式：主按钮纯黑底白字（不用主题蓝），符合用户要求。
//
// 3.5.64 视觉修正
// - 登录地点改为中文（国家 → 省 → 市，如「中国 · 广东省 · 深圳市」），
// 不再显示 Cloudflare 返回的拼音；由客户端内置地名表还原，不额外发请求；
// - 信息行图标：账号蓝、地点红；设备行用矢量手机图（自带配色，不做单色 tint），
// 同色浅底圆角块保留；
// - 图标与文字垂直居中齐平，标签列固定宽度，值列左对齐，
// 各行数值起始位置完全对齐（不再有「标签 60dp 高度把文字顶到上方」的问题）。
@Composable
fun QrLoginConfirmDialog(
    // 出码方（要登录的那台设备）的信息。
    device: AuthQrApi.DeviceInfo?,
    // 出码方所在地点，如「中国 · 广东省 · 深圳市」。
    geo: AuthQrApi.Geo?,
    // 当前登录账号的昵称。
    nickname: String,
    confirming: Boolean,
    onConfirm: () -> Unit,
    onCancel: () -> Unit
) {
    // 登录地点：把 Cloudflare 的拼音/英文地名还原成中文，按「国家 → 省 → 市」排列
    val locationLabel = GeoCn.location(geo).ifBlank { "未知位置" }
    val deviceText = deviceLabel(device)
    val deviceType = device?.type
    // 设备主题色：手机蓝 / 平板紫 / 电脑青
    val deviceAccent = when (deviceType) {
        DeviceInfo.TYPE_TABLET -> Color(0xFF8B5CF6)
        DeviceInfo.TYPE_DESKTOP -> Color(0xFF0EA5E9)
        else -> Color(0xFF3B82F6)
    }

    Dialog(
        onDismissRequest = { if (!confirming) onCancel() },
        properties = DialogProperties(dismissOnClickOutside = true, dismissOnBackPress = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                // 圆角统一用户要求「弹窗圆角度要和推荐按钮圆角度一样」→ 5dp
                .clip(RoundedCornerShape(5.dp))
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 22.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // 顶部图标：设备类型（手机用矢量图原色，平板/电脑用 Material 图标）
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(deviceAccent.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = devicePainter(deviceType),
                    contentDescription = null,
                    modifier = Modifier.size(28.dp)
                )
            }

            Spacer(Modifier.height(14.dp))

            // 标题
            AppText(
                text = "确认登录",
                size = 19f,
                weight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )

            Spacer(Modifier.height(8.dp))

            // 说明
            AppText(
                text = "是否允许该设备登录你的账号",
                size = 14f,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )

            Spacer(Modifier.height(18.dp))

            // 信息区
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(5.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.5f))
                    .padding(horizontal = 14.dp, vertical = 4.dp)
            ) {
                InfoRow(
                    icon = rememberVectorPainter(Icons.Rounded.AccountCircle),
                    tint = Color(0xFF3B82F6),
                    label = "登录账号",
                    value = nickname.ifBlank { "当前账号" },
                    showDivider = true
                )
                InfoRow(
                    icon = rememberVectorPainter(Icons.Rounded.LocationOn),
                    tint = Color(0xFFEF4444),
                    label = "登录地点",
                    value = locationLabel,
                    showDivider = true
                )
                InfoRow(
                    icon = devicePainter(deviceType),
                    tint = deviceAccent,
                    label = "设备类型",
                    value = deviceText,
                    showDivider = false,
                    tintIcon = false
                )
            }

            Spacer(Modifier.height(22.dp))

            // 主按钮：纯黑底白字
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(if (confirming) Color(0xFF1C1C1E).copy(alpha = 0.4f) else Color(0xFF1C1C1E))
                    .clickable(enabled = !confirming) { onConfirm() },
                contentAlignment = Alignment.Center
            ) {
                AppText(
                    text = if (confirming) "确认中…" else "确认登录",
                    size = 16f,
                    weight = FontWeight.Bold,
                    color = Color.White
                )
            }

            Spacer(Modifier.height(4.dp))

            // 次按钮：取消
            TextButton(
                onClick = { if (!confirming) onCancel() },
                enabled = !confirming,
                modifier = Modifier.fillMaxWidth()
            ) {
                AppText(
                    text = "取消",
                    size = 15f,
                    color = Color(0xFF8E8E93)
                )
            }
        }
    }
}

// 一行「彩色图标 + 标签 + 值」。
//
// 对齐要点：
// - 图标固定 20dp，与文字行顶部齐平（长地址换行时图标仍跟首行对齐，
// 不会飘到中间去）；
// - 标签列固定 56dp 宽，值列左对齐 → 各行数值起始位置完全一致；
// - 标签用固定宽度（而不是 size），避免把文字顶到上方。
@Composable
private fun InfoRow(
    icon: Painter,
    tint: Color,
    label: String,
    value: String,
    showDivider: Boolean = false,
    // 彩色矢量图标（自带配色）不参与单色 tint，只保留同色浅底
    tintIcon: Boolean = true
) {
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 11.dp),
            verticalAlignment = Alignment.Top
        ) {
            // 彩色图标 + 同色浅底，让整行不再是一片灰
            // 方块边长 18dp ≈ 13sp 文字的行高（13 × 1.35），配合 Row 的 Top 对齐，
            // 图标中心正好落在第一行文字的视觉中线上 —— 真正「齐平」。
            Box(
                modifier = Modifier
                    .size(18.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(tint.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = icon,
                    contentDescription = null,
                    colorFilter = if (tintIcon) ColorFilter.tint(tint) else null,
                    modifier = Modifier.size(12.dp)
                )
            }
            Spacer(Modifier.width(10.dp))
            AppText(
                text = label,
                size = 13f,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .width(54.dp)
                    .padding(top = 1.dp),
                textAlign = TextAlign.Start
            )
            AppText(
                text = value,
                size = 14f,
                weight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
                textAlign = TextAlign.Start,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (showDivider) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f))
            )
        }
    }
}

// 设备类型对应的图标；手机用矢量图（深色机身 + 顶部胶囊）。
@Composable
private fun devicePainter(type: String?): Painter {
    return when (type) {
        DeviceInfo.TYPE_TABLET -> rememberVectorPainter(Icons.Rounded.Tablet)
        DeviceInfo.TYPE_DESKTOP -> rememberVectorPainter(Icons.Rounded.Computer)
        else -> painterResource(R.drawable.ic_device_phone)
    }
}

// 设备类型的中文文案（含型号）。
private fun deviceLabel(device: AuthQrApi.DeviceInfo?): String {
    if (device == null) return "未知设备"
    val kind = when (device.type) {
        DeviceInfo.TYPE_TABLET -> "平板"
        DeviceInfo.TYPE_DESKTOP -> "电脑"
        DeviceInfo.TYPE_PHONE -> "手机"
        else -> "设备"
    }
    val name = device.name.takeIf { it.isNotBlank() }
    return if (name != null) "$kind · $name" else kind
}
