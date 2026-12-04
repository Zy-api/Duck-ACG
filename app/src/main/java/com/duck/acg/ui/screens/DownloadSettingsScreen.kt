package com.duck.acg.ui.screens

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForwardIos
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Swipe
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.Update
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.duck.acg.ui.ThemedSwitch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.duck.acg.AppViewModel
import com.duck.acg.data.FONT_LARGE
import com.duck.acg.data.FONT_SMALL
import com.duck.acg.data.FONT_STANDARD
import com.duck.acg.data.THEME_DEFAULT
import com.duck.acg.data.DIALOG_STYLE_BLUR
import com.duck.acg.data.DIALOG_STYLE_DEFAULT
import com.duck.acg.data.ACCENT_BLACK
import com.duck.acg.data.ACCENT_BLUE
import com.duck.acg.data.accentColorOf
import com.duck.acg.data.NAV_STYLE_DEFAULT
import com.duck.acg.data.NAV_STYLE_FLOATING
import com.duck.acg.data.navStyleOf
import com.duck.acg.ui.theme.LocalAccentColor
import com.duck.acg.ui.theme.PageGray
import com.duck.acg.data.VIDEO_ENHANCE_OFF
import com.duck.acg.data.VIDEO_ENHANCE_STANDARD
import com.duck.acg.data.VIDEO_ENHANCE_STRONG
import com.duck.acg.data.effectiveVideoEnhance
import com.duck.acg.data.videoEnhanceHint
import com.duck.acg.data.videoEnhanceLabel
import com.duck.acg.ui.AppCard
import com.duck.acg.ui.AppDialog
import com.duck.acg.ui.AppDivider
import com.duck.acg.ui.AppText
import com.duck.acg.ui.BackTopBar
import com.duck.acg.ui.CircleIconButton
import com.duck.acg.ui.SectionLabel

// 紧凑单行列表选择弹窗：每项一条圆角卡片条 + 选中高亮，去掉单选圆点，
// 尺寸紧凑不占地方。设置页所有选择弹窗共用（下载线程数/同时下载任务数/
// 画质增强/颜色设置/导航栏设置/字体大小）。
@Composable
private fun CompactChoiceDialog(
    title: String,
    options: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val accent = LocalAccentColor.current
    // 选中态背景/文字走平滑颜色过渡（无过冲），切换更丝滑，不再瞬间跳变。
    val colorSpec = spring<Color>(dampingRatio = 1f, stiffness = Spring.StiffnessMedium)
    // 沿用上一版 AppDialog：背景色/圆角/标题/留白全部保持默认不变，
    // confirmLabel 传空字符串隐藏底部「关闭」按钮行，改由点弹窗外空白 / 返回键关闭。
    AppDialog(
        onDismissRequest = onDismiss,
        title = title,
        confirmLabel = "",
        onConfirm = {}
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            options.forEach { (value, label) ->
                val isSelected = value == selected
                val bg by animateColorAsState(
                    targetValue = if (isSelected) accent else Color(0xFFF2F2F7),
                    animationSpec = colorSpec,
                    label = "choiceBg"
                )
                val fg by animateColorAsState(
                    targetValue = if (isSelected) Color.White else Color(0xFF1C1C1E),
                    animationSpec = colorSpec,
                    label = "choiceFg"
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(bg)
                        // 点击不再用 pressScaleClickable：去掉整行（含字体）的按压缩放反馈，
                        // 选中态只靠平滑颜色过渡表达，点击时字体保持静止。
                        .clickable {
                            // 选中后保持弹窗打开，方便连续切换；点弹窗外 / 返回键退出。
                            onSelect(value)
                        }
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AppText(text = label, size = 14f, color = fg)
                }
            }
        }
    }
}

@Composable
private fun SettingRow(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    // 图标尺寸可覆盖：闪电 Bolt 字形偏小，单独放大到与其它图标视觉一致。
    iconSize: androidx.compose.ui.unit.Dp? = null,
    trailing: @Composable () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                // 设置页左侧图标颜色跟随「按钮颜色」设置（黑/蓝）。
                tint = LocalAccentColor.current,
                modifier = if (iconSize != null) Modifier.size(iconSize) else Modifier.width(22.dp)
            )
            Spacer(Modifier.width(12.dp))
        }
        AppText(
            text = label,
            size = 15f,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
            maxLines = 1
        )
        trailing()
    }
}

// 带说明文字的设置行：图标 + (标题 + 说明) + 右侧控件，整体垂直居中。
//
// 旧结构是 SettingRow(56dp) + 独立说明 Box，开关只对标题行居中，
// 说明文字把块撑高后开关看起来偏上（用户圈出的问题）。
// 这里改成单行 Row，右侧控件相对「标题+说明」整块垂直居中，
// 视觉上正好落在上下两条灰色分隔线的中间。
@Composable
private fun SettingRowBlock(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    description: (@Composable () -> Unit)? = null,
    trailing: @Composable () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            // end 由 4dp 放到 12dp，与 ToggleRow（下载完成通知）一致，
            // 右侧开关不再贴着卡片边缘（用户圈出的「没有空隙」）。
            .padding(start = 16.dp, end = 12.dp)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                // 设置页左侧图标颜色跟随「按钮颜色」设置（黑/蓝）。
                tint = LocalAccentColor.current,
                modifier = Modifier.width(22.dp)
            )
            Spacer(Modifier.width(12.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            AppText(
                text = label,
                size = 15f,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (description != null) {
                Spacer(Modifier.height(3.dp))
                description()
            }
        }
        Spacer(Modifier.width(12.dp))
        trailing()
    }
}

@Composable
private fun ToggleRow(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    checked: Boolean,
    onToggle: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .padding(start = 16.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                // 设置页左侧图标颜色跟随「按钮颜色」设置（黑/蓝）。
                tint = LocalAccentColor.current,
                modifier = Modifier.width(22.dp)
            )
            Spacer(Modifier.width(12.dp))
        }
        AppText(
            text = label,
            size = 15f,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        ThemedSwitch(
            checked = checked,
            onCheckedChange = { onToggle() }
        )
    }
}

private fun networkLabel(context: Context): String = runCatching {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        ?: return@runCatching "无法获取网络状态"
    val network = cm.activeNetwork ?: return@runCatching "未连接"
    val caps = cm.getNetworkCapabilities(network) ?: return@runCatching "未连接"
    when {
        caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "已连接 Wi-Fi"
        caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "已连接移动网络"
        caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "已连接有线网络"
        else -> "已连接"
    }
}.getOrDefault("未知")

private fun directoryLabel(raw: String): String {
    if (raw.isBlank()) return "应用专属目录"
    if (raw.startsWith("content://")) {
        val last = Uri.parse(raw).lastPathSegment?.substringAfter(':') ?: "已选择"
        return last.ifBlank { "已选择自定义目录" }
    }
    return raw.substringAfterLast('/').ifBlank { raw }
}

@Composable
fun DownloadSettingsScreen(
    vm: AppViewModel,
    onBack: () -> Unit,
    onLogout: () -> Unit = {}
) {
    val settings by vm.settings.collectAsState()
    val user by vm.currentUser.collectAsState()
    val context = LocalContext.current
    var showLogout by remember { mutableStateOf(false) }
    var connection by remember { mutableStateOf(networkLabel(context)) }
    var refreshTurns by remember { mutableIntStateOf(0) }
    val refreshRotation by animateFloatAsState(
        targetValue = refreshTurns * 360f,
        animationSpec = tween(600),
        label = "refreshRotation"
    )
    var showThreads by remember { mutableStateOf(false) }
    var showTasks by remember { mutableStateOf(false) }
    var showFont by remember { mutableStateOf(false) }
    // 按钮颜色选择
    var showAccent by remember { mutableStateOf(false) }
    // 导航栏样式选择（默认 / 悬浮底栏）
    var showNavStyle by remember { mutableStateOf(false) }
    var showConnection by remember { mutableStateOf(false) }
    var showEnhance by remember { mutableStateOf(false) }

    val dirPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        }
        vm.setDownloadDirectory(uri.toString())
        vm.showMessage("已选择下载目录")
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            // 底图改灰（PageGray，与「我的」页同款），不再用 surfaceContainerLow。
            .background(PageGray)
            .windowInsetsPadding(WindowInsets.statusBars)
            .verticalScroll(rememberScrollState())
    ) {
        // 顶栏底色跟页面同灰，不出现白色横条。
        BackTopBar(title = "软件设置", onBack = onBack, background = PageGray)

        SectionLabel("下载设置")

        AppCard(
            modifier = Modifier.padding(horizontal = 16.dp),
            // 显式白色 + 5dp：与「推荐」按钮圆角一致（iOS 主题的 surface 偏灰）。
            color = Color.White,
            cornerRadius = 5.dp
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                // 连接状态：只有右侧刷新按钮点击时旋转，左侧信号图标保持静止
                //（用户要求去掉左图标的同步旋转效果）
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .padding(start = 16.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Sensors,
                        contentDescription = null,
                        tint = LocalAccentColor.current,
                        modifier = Modifier.width(22.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    AppText(
                        text = "连接状态",
                        size = 15f,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                        maxLines = 1
                    )
                    AppText(
                        text = connection,
                        size = 13f,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    CircleIconButton(
                        icon = Icons.Rounded.Refresh,
                        contentDescription = "刷新连接状态",
                        onClick = {
                            refreshTurns += 1
                            connection = networkLabel(context)
                            showConnection = true
                        },
                        modifier = Modifier.graphicsLayer { rotationZ = refreshRotation }
                    )
                }
                AppDivider()
                SettingRow(label = "下载目录", icon = Icons.Rounded.Folder) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AppText(
                            text = directoryLabel(settings.downloadDirectory),
                            size = 13f,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                        CircleIconButton(
                            icon = Icons.AutoMirrored.Rounded.ArrowForwardIos,
                            contentDescription = "选择下载目录",
                            onClick = { dirPicker.launch(null) }
                        )
                    }
                }
                AppDivider()
                SettingRow(label = "下载线程数", icon = Icons.Rounded.Bolt, iconSize = 28.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AppText(
                            text = "${settings.downloadThreads}",
                            size = 14f,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        CircleIconButton(
                            icon = Icons.AutoMirrored.Rounded.ArrowForwardIos,
                            contentDescription = "下载线程数",
                            onClick = { showThreads = true }
                        )
                    }
                }
                AppDivider()
                SettingRow(label = "同时下载任务数", icon = Icons.Rounded.Speed) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AppText(
                            text = "${settings.simultaneousTasks}",
                            size = 14f,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        CircleIconButton(
                            icon = Icons.AutoMirrored.Rounded.ArrowForwardIos,
                            contentDescription = "同时下载任务数",
                            onClick = { showTasks = true }
                        )
                    }
                }
                AppDivider()
                ToggleRow(
                    label = "下载完成后自动归类",
                    icon = Icons.Rounded.CreateNewFolder,
                    checked = settings.autoCategorize,
                    onToggle = {
                        vm.setAutoCategorize(!settings.autoCategorize)
                        vm.showMessage(
                            if (!settings.autoCategorize) "已开启：文件将按类型分到子文件夹" else "已关闭自动归类"
                        )
                    }
                )
            }
        }

        SectionLabel("偏好设置")

        AppCard(
            modifier = Modifier.padding(horizontal = 16.dp),
            // 显式白色 + 5dp：与「推荐」按钮圆角一致（iOS 主题的 surface 偏灰）。
            color = Color.White,
            cornerRadius = 5.dp
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                SettingRow(label = "字体大小", icon = Icons.Rounded.FormatSize) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AppText(
                            text = when (settings.fontSize) {
                                FONT_SMALL -> "小"
                                FONT_LARGE -> "大"
                                else -> "中等"
                            },
                            size = 14f,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        CircleIconButton(
                            icon = Icons.AutoMirrored.Rounded.ArrowForwardIos,
                            contentDescription = "字体大小",
                            onClick = { showFont = true }
                        )
                    }
                }
                AppDivider()
                // 按钮颜色：设置页左侧图标 + 弹窗选中态的强调色（黑/蓝）。
                SettingRow(label = "按钮颜色", icon = Icons.Rounded.Palette) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AppText(
                            text = if (accentColorOf(settings.accentColor) == ACCENT_BLACK) "黑色" else "蓝色",
                            size = 14f,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        CircleIconButton(
                            icon = Icons.AutoMirrored.Rounded.ArrowForwardIos,
                            contentDescription = "按钮颜色",
                            onClick = { showAccent = true }
                        )
                    }
                }
                AppDivider()
                // 弹窗精简「弹窗设置（高斯模糊）」整项已删除，弹窗统一走白卡样式。
                // 原「模糊」开关已删除（用户要求）。
                // 改为「导航设置」：默认 / 悬浮底栏，右侧「〉」进入选择。
                SettingRow(label = "导航设置", icon = Icons.Rounded.Navigation) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AppText(
                            text = if (navStyleOf(settings.navStyle) == NAV_STYLE_FLOATING) "悬浮底栏" else "默认",
                            size = 14f,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        CircleIconButton(
                            icon = Icons.AutoMirrored.Rounded.ArrowForwardIos,
                            contentDescription = "导航设置",
                            onClick = { showNavStyle = true }
                        )
                    }
                }
                AppDivider()
                // 侧滑跟手：默认关。文案从一大段说明精简成一句。
                SettingRowBlock(
                    label = "侧滑跟手",
                    icon = Icons.Rounded.Swipe,
                    description = {
                        AppText(
                            text = "侧滑返回时页面跟手滑动",
                            size = 12f,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                ) {
                    ThemedSwitch(
                        checked = settings.swipeBack,
                        onCheckedChange = { vm.setSwipeBack(it) }
                    )
                }
            }
        }

        SectionLabel("播放器")

        AppCard(
            modifier = Modifier.padding(horizontal = 16.dp),
            // 显式白色 + 5dp：与「推荐」按钮圆角一致（iOS 主题的 surface 偏灰）。
            color = Color.White,
            cornerRadius = 5.dp
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                // 硬件解码：说明统一单行短文案，保证本组各项高度一致、灰线间距一致。
                SettingRowBlock(
                    label = "硬件解码",
                    icon = Icons.Rounded.Memory,
                    description = {
                        AppText(
                            text = "使用最佳解码器",
                            size = 12f,
                            maxLines = 1,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                ) {
                    ThemedSwitch(
                        checked = settings.hardwareDecoding,
                        onCheckedChange = { vm.setHardwareDecoding(it) }
                    )
                }
                AppDivider()
                // 画质增强：GPU 实时滤镜，效率档 / 质量档两档可调
                SettingRowBlock(
                    label = "画质增强",
                    icon = Icons.Rounded.AutoAwesome,
                    description = {
                        AppText(
                            text = videoEnhanceHint(settings.videoEnhance),
                            size = 12f,
                            maxLines = 1,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AppText(
                            text = videoEnhanceLabel(settings.videoEnhance),
                            size = 14f,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        CircleIconButton(
                            icon = Icons.AutoMirrored.Rounded.ArrowForwardIos,
                            contentDescription = "画质增强",
                            onClick = { showEnhance = true }
                        )
                    }
                }
                AppDivider()
                // 自动跳过片头/片尾：说明统一单行短文案，保证本组各项高度一致。
                SettingRowBlock(
                    label = "跳过片头片尾",
                    icon = Icons.Rounded.ContentCut,
                    description = {
                        AppText(
                            text = "开启后自动跳过片头片尾",
                            size = 12f,
                            maxLines = 1,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                ) {
                    ThemedSwitch(
                        checked = settings.skipIntroOutro,
                        onCheckedChange = { vm.setSkipIntroOutro(it) }
                    )
                }
                AppDivider()
                // 自动进入画中画：切到后台（按 Home / 切出 App）时若正在播放，
                // 自动进入系统画中画小窗。默认关闭。
                SettingRowBlock(
                    label = "自动进入画动画",
                    icon = Icons.Rounded.PictureInPictureAlt,
                    description = {
                        AppText(
                            text = "切到后台时，自动进入画中画",
                            size = 12f,
                            maxLines = 1,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                ) {
                    ThemedSwitch(
                        checked = settings.autoPip,
                        onCheckedChange = { vm.setAutoPip(it) }
                    )
                }
            }
        }

        SectionLabel("通知与网络")

        AppCard(
            modifier = Modifier.padding(horizontal = 16.dp),
            // 显式白色 + 5dp：与「推荐」按钮圆角一致（iOS 主题的 surface 偏灰）。
            color = Color.White,
            cornerRadius = 5.dp
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                ToggleRow(
                    label = "下载完成通知",
                    icon = Icons.Rounded.Notifications,
                    checked = settings.downloadNotifications,
                    onToggle = { vm.setNotifications(!settings.downloadNotifications) }
                )
                AppDivider()
                ToggleRow(
                    label = "移动网络流量提醒",
                    icon = Icons.Rounded.SignalCellularAlt,
                    checked = settings.warnCellular,
                    onToggle = { vm.setWarnCellular(!settings.warnCellular) }
                )
            }
        }

        SectionLabel("后台设置")

        AppCard(
            modifier = Modifier.padding(horizontal = 16.dp),
            // 显式白色 + 5dp：与「推荐」按钮圆角一致（iOS 主题的 surface 偏灰）。
            color = Color.White,
            cornerRadius = 5.dp
        ) {
            ToggleRow(
                label = "后台保活",
                icon = Icons.Rounded.Update,
                checked = settings.backgroundManager,
                onToggle = { vm.setBackgroundManager(!settings.backgroundManager) }
            )
        }

        // 退出登录：放到本页最底部（未登录时不显示）
        if (user != null) {
            // 与上方「后台保活」卡片保持距离，避免贴在一起
            Spacer(Modifier.height(16.dp))
            AppCard(
                modifier = Modifier.padding(horizontal = 16.dp),
                color = Color.White,
                cornerRadius = 5.dp
            ) {
                Column(modifier = Modifier.padding(vertical = 2.dp)) {
                    SettingsActionRow(
                        icon = Icons.AutoMirrored.Rounded.Logout,
                        label = "退出登录",
                        onClick = { showLogout = true },
                        destructive = true
                    )
                }
            }
        }

        Spacer(Modifier.height(24.dp))
    }

    if (showConnection) {
        AppDialog(
            onDismissRequest = { showConnection = false },
            title = "连接状态",
            confirmLabel = "知道了",
            onConfirm = { showConnection = false }
        ) {
            Text(connection)
        }
    }

    if (showThreads) {
        CompactChoiceDialog(
            title = "下载线程数",
            // 用户要求删掉 16 线程档位，只保留 32 起。
            options = listOf(32, 64, 128, 256, 512).map { it.toString() to "$it 线程" },
            selected = settings.downloadThreads.toString(),
            onSelect = { vm.setDownloadThreads(it.toIntOrNull() ?: 32) },
            onDismiss = { showThreads = false }
        )
    }

    if (showEnhance) {
        CompactChoiceDialog(
            title = "画质增强",
            options = listOf(
                VIDEO_ENHANCE_OFF to "关闭",
                VIDEO_ENHANCE_STANDARD to "效率档（AI 超分 · 省电）",
                VIDEO_ENHANCE_STRONG to "质量档（AI 超分 · 高画质）"
            ),
            selected = effectiveVideoEnhance(settings.videoEnhance),
            onSelect = { vm.setVideoEnhance(it) },
            onDismiss = { showEnhance = false }
        )
    }

    if (showTasks) {
        CompactChoiceDialog(
            title = "同时下载任务数",
            options = listOf(1, 3, 5, 7).map { it.toString() to "$it 个任务" },
            // selected 收敛到 [1,7]：旧设置里存着 10 的用户界面与并发一致（都按 7）。
            selected = settings.simultaneousTasks.coerceIn(1, 7).toString(),
            onSelect = { vm.setSimultaneousTasks(it.toIntOrNull() ?: 1) },
            onDismiss = { showTasks = false }
        )
    }

    // 弹窗精简「弹窗设置」选择弹窗已删除（高斯模糊选项取消）。

    // 颜色设置：黑 / 蓝，默认黑。改的是设置页左侧图标 + 弹窗选中态。
    if (showAccent) {
        CompactChoiceDialog(
            title = "颜色设置",
            options = listOf(
                ACCENT_BLACK to "黑色",
                ACCENT_BLUE to "蓝色"
            ),
            selected = settings.accentColor,
            onSelect = { vm.setAccentColor(it) },
            onDismiss = { showAccent = false }
        )
    }

    // 导航栏设置：默认（白色卡片、不悬浮、不显示文字）/ 悬浮底栏。
    if (showNavStyle) {
        CompactChoiceDialog(
            title = "导航栏设置",
            options = listOf(
                NAV_STYLE_DEFAULT to "默认",
                NAV_STYLE_FLOATING to "悬浮底栏"
            ),
            selected = navStyleOf(settings.navStyle),
            onSelect = { vm.setNavStyle(it) },
            onDismiss = { showNavStyle = false }
        )
    }

    if (showFont) {
        CompactChoiceDialog(
            title = "字体大小",
            options = listOf(
                FONT_SMALL to "小",
                FONT_STANDARD to "中等",
                FONT_LARGE to "大"
            ),
            selected = settings.fontSize,
            onSelect = { vm.setFontSize(it) },
            onDismiss = { showFont = false }
        )
    }

    if (showLogout) {
        AppDialog(
            onDismissRequest = { showLogout = false },
            title = "退出登录",
            confirmLabel = "退出",
            confirmColor = Color(0xFFFF3B30),
            onConfirm = {
                showLogout = false
                onLogout()
            },
            dismissLabel = "取消",
            onDismiss = { showLogout = false }
        ) {
            Text("确定要退出当前账号吗？")
        }
    }
}

