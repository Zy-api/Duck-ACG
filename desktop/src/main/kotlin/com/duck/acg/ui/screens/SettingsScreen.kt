package com.duck.acg.ui.screens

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.duck.acg.AppViewModel
import com.duck.acg.data.ACCENT_BLACK
import com.duck.acg.data.ACCENT_BLUE
import com.duck.acg.data.NAV_STYLE_DEFAULT
import com.duck.acg.data.NAV_STYLE_FLOATING
import com.duck.acg.data.THEME_DEFAULT
import com.duck.acg.data.THEME_IOS
import com.duck.acg.data.THEME_MATERIAL3
import com.duck.acg.data.THEME_MIUIX
import com.duck.acg.ui.AppDialog
import com.duck.acg.ui.AppText
import com.duck.acg.ui.CenteredTopBar
import com.duck.acg.ui.theme.EmphasizedWeight
import java.io.File

/** 密钥订购链接（3.4.4 起换成 mlfaka 店铺短链）。 */
const val DESKTOP_BUY_URL = "https://www.mlfaka.com/shop/VMLX5F4D"

/** 桌面版版本号（与 deb 包保持一致）。 */
private const val DESKTOP_VERSION = "3.4.4"

/**
 * 【桌面版】「我的」设置页（重写版）。
 *
 * 原 Android 版 SettingsScreen 深度耦合会员体系（MemberShip/SyncManager）、
 * 观看历史（WatchHistoryStore）、WebDAV 同步、下载管理、投屏等桌面壳阶段
 * 未适配的模块。这里按桌面壳范围重写，只保留：
 *   · 主题样式 / 字体大小 / 弹窗模糊 / 按钮颜色 / 导航栏样式（均落 AppViewModel）
 *   · 清除本地缓存
 *   · 关于（版本 + 订购链接）
 * 其余入口统一给「适配中」占位提示，与主界面其他占位保持一致。
 *
 * 函数签名与 MainScreen 的调用点保持一致（全部具名参数）。
 */
@Composable
fun SettingsScreen(
    vm: AppViewModel,
    onOpenProfile: () -> Unit = {},
    onOpenDownloadSettings: () -> Unit = {},
    onOpenAbout: () -> Unit = {},
    onOpenStorage: () -> Unit = {},
    onOpenFollowed: () -> Unit = {},
    onOpenPlay: () -> Unit = {},
    onGoDownloads: () -> Unit = {},
    onOpenFeedback: () -> Unit = {},
    onOpenCast: () -> Unit = {},
    onLogout: () -> Unit = {}
) {
    val settings by vm.settings.collectAsState()
    var showAbout by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.White)
            .windowInsetsPadding(WindowInsets.statusBars)
    ) {
        CenteredTopBar(title = "我的", background = Color.White)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 110.dp)
        ) {
            // ---------- 外观 ----------
            SettingsGroup(title = "外观") {
                SettingsChoiceRow(
                    title = "主题样式",
                    options = listOf(
                        THEME_IOS to "iOS",
                        THEME_DEFAULT to "默认",
                        THEME_MATERIAL3 to "Material",
                        THEME_MIUIX to "MIUIX"
                    ),
                    selected = settings.theme,
                    onSelect = { t -> vm.updateSettings { it.copy(theme = t) } }
                )
                SettingsDivider()
                SettingsChoiceRow(
                    title = "字体大小",
                    options = listOf("small" to "小", "standard" to "标准", "large" to "大"),
                    selected = settings.fontSize,
                    onSelect = { f -> vm.updateSettings { it.copy(fontSize = f) } }
                )
                SettingsDivider()
                SettingsChoiceRow(
                    title = "按钮颜色",
                    options = listOf(ACCENT_BLACK to "黑色", ACCENT_BLUE to "蓝色"),
                    selected = settings.accentColor,
                    onSelect = { c -> vm.updateSettings { it.copy(accentColor = c) } }
                )
                SettingsDivider()
                SettingsChoiceRow(
                    title = "导航栏样式",
                    options = listOf(NAV_STYLE_DEFAULT to "默认", NAV_STYLE_FLOATING to "悬浮"),
                    selected = settings.navStyle,
                    onSelect = { n -> vm.updateSettings { it.copy(navStyle = n) } }
                )
                SettingsDivider()
                SettingsSwitchRow(
                    title = "弹窗模糊",
                    subtitle = "关闭后弹窗为纯白色卡片",
                    checked = settings.dialogBlur,
                    onCheckedChange = { b -> vm.updateSettings { it.copy(dialogBlur = b) } }
                )
            }

            Spacer(Modifier.height(12.dp))

            // ---------- 存储 ----------
            SettingsGroup(title = "存储") {
                SettingsActionRow(
                    title = "清除本地缓存",
                    subtitle = "删除封面/目录缓存文件（不影响收藏与设置）",
                    onClick = {
                        val cache = File(System.getProperty("user.home"), ".duck-acg/cache")
                        val n = cache.listFiles()?.size ?: 0
                        runCatching { cache.listFiles()?.forEach { it.deleteRecursively() } }
                        vm.showMessage(if (n > 0) "已清除 $n 个缓存文件" else "缓存已经是空的")
                    }
                )
            }

            Spacer(Modifier.height(12.dp))

            // ---------- 关于 ----------
            SettingsGroup(title = "关于") {
                SettingsActionRow(
                    title = "版本",
                    subtitle = "Duck动漫 桌面版 v$DESKTOP_VERSION（deb）",
                    onClick = { showAbout = true }
                )
                SettingsDivider()
                SettingsActionRow(
                    title = "密钥订购",
                    subtitle = DESKTOP_BUY_URL,
                    onClick = { vm.showMessage("订购链接：$DESKTOP_BUY_URL（可复制到浏览器打开）") }
                )
            }

            Spacer(Modifier.height(12.dp))

            // ---------- 适配中入口 ----------
            SettingsGroup(title = "更多功能") {
                SettingsActionRow(
                    title = "个人中心",
                    subtitle = "桌面版适配中",
                    onClick = { vm.showMessage("个人中心适配中") }
                )
                SettingsDivider()
                SettingsActionRow(
                    title = "我的追番",
                    subtitle = "桌面版适配中",
                    onClick = { vm.showMessage("我的追番适配中") }
                )
                SettingsDivider()
                SettingsActionRow(
                    title = "下载管理",
                    subtitle = "桌面版适配中",
                    onClick = { vm.showMessage("下载管理适配中") }
                )
                SettingsDivider()
                SettingsActionRow(
                    title = "问题反馈",
                    subtitle = "桌面版适配中",
                    onClick = { vm.showMessage("问题反馈适配中") }
                )
                SettingsDivider()
                SettingsActionRow(
                    title = "视频投屏",
                    subtitle = "桌面版适配中",
                    onClick = { vm.showMessage("视频投屏适配中") }
                )
                SettingsDivider()
                SettingsActionRow(
                    title = "内置浏览器",
                    subtitle = "桌面版适配中",
                    onClick = { vm.showMessage("内置浏览器适配中") }
                )
                SettingsDivider()
                SettingsActionRow(
                    title = "播放页",
                    subtitle = "桌面版适配中",
                    onClick = { vm.showMessage("播放页适配中") }
                )
            }

            Spacer(Modifier.height(24.dp))
        }
    }

    if (showAbout) {
        AppDialog(
            onDismissRequest = { showAbout = false },
            title = "关于 Duck动漫 桌面版",
            confirmLabel = "知道了",
            onConfirm = { showAbout = false }
        ) {
            Column {
                AppText(
                    text = "版本：v$DESKTOP_VERSION",
                    size = 14f,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(6.dp))
                AppText(
                    text = "Linux 桌面壳版本：UI 与移动端一致，播放/下载/浏览器等能力逐步适配中。",
                    size = 13f,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(6.dp))
                AppText(
                    text = "密钥订购：$DESKTOP_BUY_URL",
                    size = 13f,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

// ---------- 以下为桌面版设置页专用的小组件 ----------

@Composable
private fun SettingsGroup(title: String, content: @Composable () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth()) {
        AppText(
            text = title,
            size = 12.5f,
            weight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp, bottom = 6.dp)
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFFF7F8FA))
                .padding(horizontal = 14.dp)
        ) {
            content()
        }
    }
}

@Composable
private fun SettingsDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(Color(0xFFECEDEF))
    )
}

@Composable
private fun SettingsChoiceRow(
    title: String,
    options: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
        AppText(
            text = title,
            size = 14.5f,
            weight = EmphasizedWeight,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { (value, label) ->
                val active = value == selected
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (active) Color(0xFF1C1C1E) else Color.White)
                        .clickable { onSelect(value) }
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = label,
                        fontSize = 12.5.sp,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (active) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            AppText(
                text = title,
                size = 14.5f,
                weight = EmphasizedWeight,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(2.dp))
            AppText(
                text = subtitle,
                size = 11.5f,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.width(10.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = Color(0xFF1C1C1E)
            )
        )
    }
}

@Composable
private fun SettingsActionRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            AppText(
                text = title,
                size = 14.5f,
                weight = EmphasizedWeight,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (subtitle.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                AppText(
                    text = subtitle,
                    size = 11.5f,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
        // 右向箭头（自绘字符，避免引图标库）
        Box(
            modifier = Modifier
                .size(18.dp)
                .clip(CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "›",
                fontSize = 16.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
