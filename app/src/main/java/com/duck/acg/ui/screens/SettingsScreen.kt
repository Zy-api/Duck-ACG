package com.duck.acg.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.DataUsage
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.SettingsSuggest
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.graphics.graphicsLayer
import coil.compose.AsyncImage
import com.duck.acg.AppViewModel
import com.duck.acg.data.WatchHistoryStore
import com.duck.acg.data.WatchHistoryItem
import kotlinx.coroutines.withTimeoutOrNull
import com.duck.acg.data.kazumi.AnimePlaySession
import com.duck.acg.ui.AppCard
import com.duck.acg.ui.AppTextField
import com.duck.acg.data.MemberShip
import com.duck.acg.data.ActivateException
import androidx.compose.ui.window.Dialog
import com.duck.acg.ui.AppDialog
import com.duck.acg.ui.AppText
import com.duck.acg.ui.Avatar
import com.duck.acg.ui.SectionLabel
import com.duck.acg.ui.ThemedOutlinedButton
import com.duck.acg.ui.pressScaleClickable
import com.duck.acg.ui.theme.EmphasizedWeight
import com.duck.acg.ui.theme.PageGray

// iOS 系统删除/危险操作的红色（同系统 #FF3B30）。
private val IosDestructiveRed = Color(0xFFFF3B30)

// 设置行（iOS 设置页风格）：整行可点 + 底部 1px 分隔线。
// 之前用白色胶囊按钮叠在白色卡片上，白底白按钮边界不清、显得"没有东西隔着"；
// 改为 iOS 原生做法：行与行之间用分隔线隔开。
// 最后一行不画线（由调用处传 showDivider=false）。
@Composable
private fun OutlinedSettingRow(
    label: String,
    onClick: () -> Unit,
    showDivider: Boolean = true
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .pressScaleClickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            AppText(
                text = label,
                size = 17f,
                weight = EmphasizedWeight,
                color = LocalContentColor.current,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (showDivider) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(0.5.dp)
                    .background(Color(0xFF3C3C43).copy(alpha = 0.18f))
            )
        }
    }
}

@Composable
fun SettingsScreen(
    vm: AppViewModel,
    onOpenProfile: () -> Unit,
    // 免登录未登录时点击头像卡片 → 登录页
    onOpenLogin: () -> Unit = {},
    onOpenDownloadSettings: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenStorage: () -> Unit = {},
    onOpenFollowed: () -> Unit = {},
    onOpenPlay: () -> Unit = {},
    // 「下载管理」入口：直接切到底部导航的「下载」Tab。
    onGoDownloads: () -> Unit = {},
    // 「问题反馈」入口：由 MainScreen 打开覆盖式反馈页。
    onOpenFeedback: () -> Unit = {},
    // 「视频投屏」入口：由 MainScreen 打开覆盖式投屏页。
    // 同样必须上移 —— 在设置页内部渲染会被 Pager 裁剪。
    onOpenCast: () -> Unit = {},
    // 「消息管理」入口：由 MainScreen 打开覆盖式消息管理页（替代原联系我们弹窗）。
    onOpenMessageManage: () -> Unit = {},
    // 「立即开通」入口：进会员中心（权益解锁状态 + 三档对比）。
    onOpenMemberCenter: () -> Unit = {},
    // 「每日签到」入口
    onOpenCheckIn: () -> Unit = {},
    // 「邀请好友」入口
    onOpenInvite: () -> Unit = {},
    // 扫码登录「扫码」入口（替换原邀请好友按钮）
    onOpenQrScan: () -> Unit = {},
    onLogout: () -> Unit = {}
) {
    val user by vm.currentUser.collectAsState()
    val context = androidx.compose.ui.platform.LocalContext.current
    // 「邀请好友」用：把邀请文案写进剪贴板
    val clipboardManager = LocalClipboardManager.current
    // 问题反馈独立状态。旧实现与「联系我们」共用 showContact，
    // 点进去只会看到那个只显示邮箱/TG 的弹窗 —— 反馈入口是坏的。
    // 改由 MainScreen 用覆盖层承载：在设置页内部渲染全屏覆盖层会被
    // Pager 裁剪、且本页无根容器，导致点击后「没反应」。这里只上报意图。
    // （onOpenFeedback 由 MainScreen 传入，见 MainScreen 的覆盖层实现）
    var showLogout by remember { mutableStateOf(false) }
    // 密钥兑换：弹窗输入兑换码，调用 MemberShip.activate 兑换会员
    var showKeyRedeem by remember { mutableStateOf(false) }
    var redeemCode by remember { mutableStateOf("") }
    var redeeming by remember { mutableStateOf(false) }
    val redeemScope = rememberCoroutineScope()
    // 激活码输入弹窗已按要求隐藏：非会员统一走「看广告解锁」激励视频，
    // 付费购买走设置网格里的「密钥兑换」（弹窗输入兑换码）。
    // 会员状态由登录/启动时的 adoptFromAuth 设置，页面切换只读取，
    // 不再调 verify 覆盖（避免网络抖动把 active 覆盖回 false）

    // ──下拉刷新：状态机与「画面下沉」都封装在 WaveBarsPullRefresh 里 ──
    // 刷新内容：云端拉取头像/追番/观看记录。
    // 刻意不调 MemberShip.verify —— 见上方注释（避免网络抖动覆盖 active）。
    // 振动紧贴消散前（不再是「振动后空等 1 秒」），由公共组件统一处理。

    com.duck.acg.ui.WaveBarsPullRefresh(
        // 内容下沉时顶部露出区域也用页面灰，不再透出白色窗口底。
        backgroundColor = PageGray,
        onRefresh = {
            runCatching { com.duck.acg.data.SyncManager.pullAll(context) }
        }
    ) {

    Column(
        modifier = Modifier
            .fillMaxSize()
            // 「我的」页底色 → 浅灰
            .background(PageGray)
            .windowInsetsPadding(WindowInsets.statusBars)
            .verticalScroll(rememberScrollState())
    ) {
        // 删除顶部「设置」标题与那条白色横条（用户要求）。
        // 只保留一点状态栏下的呼吸间距，首屏直接从头像卡开始。
        Spacer(Modifier.height(12.dp))

        ProfileHeaderCard(
            user = user,
            avatarUri = user?.avatarUri ?: com.duck.acg.data.SyncManager.getSyncedAvatar(context),
            onOpenProfile = onOpenProfile,
            onLogin = onOpenLogin,
            onOpenMemberCenter = onOpenMemberCenter,
            onOpenCheckIn = onOpenCheckIn,
            onInvite = onOpenInvite
        )

        // 删除深色 VIP 会员卡（MemberBannerCard），
        // 头像卡片里已经有「VIP会员」标识和「会员中心」入口，不需要重复。
        SectionLabel("通用设置")

        AppCard(
            modifier = Modifier.padding(horizontal = 16.dp),
            // 纯白：theme surface 在部分主题下发灰，这里显式指定白色。
            color = Color.White,
            // 「我的」页所有卡片圆角统一 5dp（与「推荐」按钮一致）。
            cornerRadius = 5.dp
        ) {
            SettingsGrid(
                items = listOf(
                    // 纯彩色图标（不要方块底色）。字形逐个挑：
                    // Tune=滑杆，「可调的设置」比齿轮精致；
                    // DataUsage=用量环，一眼看出存储占用；
                    // Star=追番星星，与播放页追番按钮同一语义；
                    // Forum=对话框气泡，比耳机更轻更常见；
                    // 新增六个入口（用户指定顺序：消息管理之后、关于我们收尾）：
                    // Download=下载管理（切到「下载」Tab）；
                    // Cast=投屏的标准字形（矩形+电波）；
                    // Feedback=反馈气泡（Bug+感叹号）；
                    // Key=密钥/激活码；
                    // PersonAdd=邀请好友（加人）；
                    // 关于我们保持自绘方块，按用户要求放到最后。
                    SettingsGridItem("软件设置", Color(0xFF007AFF), onOpenDownloadSettings, Icons.Rounded.Tune),
                    SettingsGridItem("存储分析", Color(0xFF34C759), onOpenStorage, Icons.Rounded.DataUsage),
                    SettingsGridItem("我的追番", Color(0xFFFF9500), onOpenFollowed, Icons.Rounded.Star),
                    SettingsGridItem("消息管理", Color(0xFFAF52DE), onOpenMessageManage, Icons.Rounded.Forum),
                    // 下载管理换自绘文件夹图标，颜色照参考图的绿色文件夹
                    SettingsGridItem("下载管理", Color(0xFF5AA46E), onGoDownloads, DownloadFolderIcon),
                    // 四个图标换自绘「实心彩块 + 白色镂空」风格（见图标定义处注释）
                    // 不再是占位提示，改打开真正的投屏页（DLNA 局域网发现）。
                    SettingsGridItem("视频投屏", Color(0xFF0A84FF), onOpenCast, CastScreenIcon),
                    // 问题反馈改为打开独立的全屏反馈页（不再复用联系我们弹窗）。
                    // 触发上移到 MainScreen 的覆盖层 —— 在设置页内部渲染会被
                    // Pager 裁剪导致「点了没反应」。
                    SettingsGridItem("问题反馈", Color(0xFFAF52DE), onOpenFeedback, FeedbackMailIcon),
                    SettingsGridItem("密钥兑换", Color(0xFFF5A623), {
                        // 改为弹窗输入兑换码兑换会员
                        redeemCode = ""
                        redeeming = false
                        showKeyRedeem = true
                    }, KeyOrderIcon),
                    SettingsGridItem("扫码", Color(0xFF34C759), {
                        // 扫码登录打开扫码页，扫描登录页二维码以授权另一台设备登录
                        onOpenQrScan()
                    }, Icons.Rounded.QrCodeScanner),
                    SettingsGridItem("关于我们", Color(0xFFFF3B30), onOpenAbout, AboutBadgeIcon)
                )
            )
        }

        Spacer(Modifier.height(16.dp))

        // 观看设置 - 历史观看卡片
        SectionLabel("观看设置")
        AppCard(
            modifier = Modifier.padding(horizontal = 16.dp),
            // 纯白：theme surface 在部分主题下发灰，这里显式指定白色。
            color = Color.White,
            // 「我的」页所有卡片圆角统一 5dp（与「推荐」按钮一致）。
            cornerRadius = 5.dp
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
                AppText(
                    text = "历史观看",
                    size = 15f,
                    weight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(12.dp))
                WatchHistoryRow(onOpen = { item ->
                    AnimePlaySession.open(
                        title = item.title,
                        cover = item.cover,
                        query = item.title,
                        ruleName = item.rule
                    )
                    onOpenPlay()
                })
            }
        }

        Spacer(Modifier.height(16.dp))

        // 列尾留出悬浮导航栏（80dp 胶囊区）+ 手势条的让位空间，
        // 保证最后一项能滚动到导航栏上方完整可见。
        Spacer(Modifier.height(112.dp))
    }

    } // PullToRefreshBox content 结束

    // 密钥兑换弹窗：输入兑换码 → 调用 MemberShip.activate 兑换会员
    if (showKeyRedeem) {
        Dialog(onDismissRequest = { if (!redeeming) showKeyRedeem = false }) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(Color.White)
                    .padding(20.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "密钥兑换",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF1C1C1E)
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "输入兑换码，一键激活会员",
                        fontSize = 12.sp,
                        color = Color(0xFF8E8E93)
                    )
                    Spacer(Modifier.height(16.dp))
                    AppTextField(
                        value = redeemCode,
                        onValueChange = { redeemCode = it },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !redeeming,
                        placeholder = "请输入兑换码",
                        singleLine = true
                    )
                    Spacer(Modifier.height(16.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(
                                if (redeeming || redeemCode.isBlank())
                                    Color(0xFFE5E5EA) else Color(0xFF1C1C1E)
                            )
                            .clickable(enabled = !redeeming && redeemCode.isNotBlank()) {
                                if (redeeming) return@clickable
                                val code = redeemCode.trim()
                                if (code.isBlank()) {
                                    vm.showMessage("请输入兑换码")
                                    return@clickable
                                }
                                redeeming = true
                                redeemScope.launch {
                                    runCatching { MemberShip.activate(context, code) }
                                        .onSuccess {
                                            redeeming = false
                                            showKeyRedeem = false
                                            redeemCode = ""
                                            vm.showMessage("兑换成功")
                                        }
                                        .onFailure { e ->
                                            redeeming = false
                                            val msg = (e as? ActivateException)?.msg
                                            vm.showMessage("兑换失败")
                                        }
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (redeeming) "兑换中…" else "兑换",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (redeeming || redeemCode.isBlank())
                                Color(0xFF8E8E93) else Color.White
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun SettingsActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    // 退出登录专用destructive 风格：图标紧贴文字、红字居中、去掉右侧箭头，
    // 并在行内嵌一层"胶囊玻璃底"（半透明白 + 高光描边），与 iOS 液态玻璃一致。
    destructive: Boolean = false
) {
    if (destructive) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 2.dp),
            contentAlignment = Alignment.Center
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    // 删掉原来的白色胶囊底 + 高光描边（用户要求），
                    // 只保留居中的红字红图标 + 按压缩放。
                    .pressScaleClickable(onClick = onClick),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = IosDestructiveRed
                )
                Spacer(Modifier.width(8.dp))
                AppText(
                    text = label,
                    size = 18f,
                    color = IosDestructiveRed,
                    textAlign = TextAlign.Center
                )
            }
        }
        return
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .pressScaleClickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start
    ) {
        val contentColor = MaterialTheme.colorScheme.onSurfaceVariant
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = contentColor
        )
        Spacer(Modifier.width(16.dp))
        AppText(
            text = label,
            size = 18f,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.ArrowForwardIos,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(16.dp)
        )
    }
}

// 通用设置网格项：纯彩色图标 + 文字标签。
//
// 既可以是 Material 图标库的字形，也可以是自绘的 ImageVector
// （「关于」的实心圆角方块 + 镂空 i 就是自绘的，见 [AboutBadgeIcon]）。
data class SettingsGridItem(
    val label: String,
    val color: Color,
    val onClick: () -> Unit,
    val icon: androidx.compose.ui.graphics.vector.ImageVector
)

// 通用设置网格：每行 5 列平分宽度，超出自动折到下一行。
//
// 原来是固定单行（注释还写着「5 项必须排成一行」）——
// 入口扩到 10 个后单行放不下，改为 chunked(5) 分行；
// 末行不足 5 项时用空白占位保持列宽一致（原逻辑保留）。
@Composable
private fun SettingsGrid(items: List<SettingsGridItem>) {
    val columns = 5
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        items.chunked(columns).forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                rowItems.forEach { item ->
                    SettingsGridCell(
                        item = item,
                        modifier = Modifier.weight(1f)
                    )
                }
                // 末行不足 5 项时用空白占位保持列宽一致
                repeat(columns - rowItems.size) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

// 「关于」专用图标：实心圆角方块 + 镂空 i（24×24 视图坐标）。
//
// 为什么自绘：Material 图标里的 Info 是「圆圈 + i」，Badge 是描边方形，
// 都没有「填色圆角方块里挖出一个 i」这种字形。做成 ImageVector 是纯矢量，
// 任何倍率都清晰，也不必新增 png/webp 资源。
//
// 镂空靠 PathFillType.EvenOdd：外圈圆角方块 + 内圈 i 的两个笔画，
// 奇偶填充会把内圈挖空 —— 于是 i 的位置透出底层卡片颜色（真正的镂空，
// 不是叠一层白漆）。tint 上色时整体跟随 item.color。
// 「关于」图标：设置网格与关于页头部共用（同包可见，AboutScreen 也引用）。
val AboutBadgeIcon: androidx.compose.ui.graphics.vector.ImageVector
    get() = androidx.compose.ui.graphics.vector.ImageVector.Builder(
        name = "AboutBadge",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        path(
            fill = androidx.compose.ui.graphics.SolidColor(Color.Black),
            // EvenOdd：方块轮廓与 i 的笔画做奇偶填充 → i 处被挖空
            pathFillType = androidx.compose.ui.graphics.PathFillType.EvenOdd
        ) {
            // 外圈：圆角方块（圆角半径 5.4 = 24 × 22.5%，iOS 图标观感）
            moveTo(5.4f, 0f)
            lineTo(18.6f, 0f)
            arcTo(5.4f, 5.4f, 0f, false, true, 24f, 5.4f)
            lineTo(24f, 18.6f)
            arcTo(5.4f, 5.4f, 0f, false, true, 18.6f, 24f)
            lineTo(5.4f, 24f)
            arcTo(5.4f, 5.4f, 0f, false, true, 0f, 18.6f)
            lineTo(0f, 5.4f)
            arcTo(5.4f, 5.4f, 0f, false, true, 5.4f, 0f)
            close()
            // 内圈 1：i 的圆点（r=2.4，圆心 (12, 6.7)），两个半圆拼整圆
            moveTo(12f, 4.3f)
            arcTo(2.4f, 2.4f, 0f, false, true, 12f, 9.1f)
            arcTo(2.4f, 2.4f, 0f, false, true, 12f, 4.3f)
            close()
            // 内圈 2：i 的竖笔（宽 3.9 的胶囊，y ∈ [12.1, 16.65]，两端半圆 r=1.95）
            moveTo(10.05f, 12.1f)
            arcTo(1.95f, 1.95f, 0f, false, true, 13.95f, 12.1f)
            lineTo(13.95f, 16.65f)
            arcTo(1.95f, 1.95f, 0f, false, true, 10.05f, 16.65f)
            close()
        }
    }.build()

// 四个「实心彩色形状 + 白色镂空图形」风格的自绘图标。
// 与 [AboutBadgeIcon] 同一工艺：24×24 视图坐标，单 path + EvenOdd 奇偶填充，
// 彩色 tint 上色后，被挖空的区域透出白色卡片底 = 白色图形。
//
// 重大修正：底座方块与挖空图形必须写在同一个 path() 块内。
// 之前 badgeBox() 是独立的 path() 调用 —— EvenOdd 只在单块内生效，
// 第二块（钥匙/人形）整体按奇偶填满，再被 Icon 的 tint 统一染色，
// 结果就是用户看到的「纯色方块，图形不见了」。

// 圆角方块外框（0→24，rx≈5.4，iOS 图标观感）的内联绘制指令。
private fun androidx.compose.ui.graphics.vector.PathBuilder.badgeBoxPath() {
    moveTo(5.4f, 0f)
    lineTo(18.6f, 0f)
    arcTo(5.4f, 5.4f, 0f, false, true, 24f, 5.4f)
    lineTo(24f, 18.6f)
    arcTo(5.4f, 5.4f, 0f, false, true, 18.6f, 24f)
    lineTo(5.4f, 24f)
    arcTo(5.4f, 5.4f, 0f, false, true, 0f, 18.6f)
    lineTo(0f, 5.4f)
    arcTo(5.4f, 5.4f, 0f, false, true, 5.4f, 0f)
    close()
}

// 视频投屏：实心屏幕 + 白色三角缺口 + 缺口里凸出屏幕的蓝色实心三角（严格照参考图）。
// 按参考图特写逐像素反推（原图 201×151 → 24×18 视口）：
// 屏幕 (1.5,4.2) → (22.5,19.9)，三角尖起于屏幕中线 (12,12.4)、
// 底边压到 y=23（越出屏幕下缘 3.1，即屏幕高的 50%），左右 (8.6,15.4)。
// EvenOdd 三层：屏幕(1) 实心 → 缺口三角(2) 挖成白 → 小三角(3) 回填为蓝。
val CastScreenIcon: androidx.compose.ui.graphics.vector.ImageVector
    get() = androidx.compose.ui.graphics.vector.ImageVector.Builder(
        name = "CastScreen",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        path(
            fill = androidx.compose.ui.graphics.SolidColor(Color.Black),
            pathFillType = androidx.compose.ui.graphics.PathFillType.EvenOdd
        ) {
            // 屏幕：圆角矩形 (1.5,4.2)→(22.5,19.9)，rx 3.4（四角全圆）
            moveTo(4.9f, 4.2f)
            lineTo(19.1f, 4.2f)
            arcTo(3.4f, 3.4f, 0f, false, true, 22.5f, 7.6f)
            lineTo(22.5f, 16.5f)
            arcTo(3.4f, 3.4f, 0f, false, true, 19.1f, 19.9f)
            lineTo(4.9f, 19.9f)
            arcTo(3.4f, 3.4f, 0f, false, true, 1.5f, 16.5f)
            lineTo(1.5f, 7.6f)
            arcTo(3.4f, 3.4f, 0f, false, true, 4.9f, 4.2f)
            close()
            // 挖空：三角缺口（尖 y=14.1，底边与屏幕下缘齐平），尖角 r=0.7 圆角（切点已按切线算）
            moveTo(11.47f, 14.73f)
            arcTo(0.7f, 0.7f, 0f, false, true, 12.53f, 14.73f)
            lineTo(16.9f, 19.9f)
            lineTo(7.1f, 19.9f)
            close()
            // 回填：蓝色实心三角（尖 y=15.4→切点 16.29，底 y=22.4，凸出屏幕 2.5）
            // 底角左右外扩 0.7：顶点 16.6/7.4 → 17.3/6.7（半宽 4.6→5.3）
            // 三个角保持 r=0.7 切线圆角：尖角切点 (11.42/12.58,16.29)，
            // 右底角切点 斜边(16.43,21.27)→底边(15.87,22.4)；左底角 (8.13,22.4)→(7.57,21.27)
            moveTo(11.42f, 16.29f)
            arcTo(0.7f, 0.7f, 0f, false, true, 12.58f, 16.29f)
            lineTo(16.43f, 21.27f)
            arcTo(0.7f, 0.7f, 0f, false, true, 15.87f, 22.4f)
            lineTo(8.13f, 22.4f)
            arcTo(0.7f, 0.7f, 0f, false, true, 7.57f, 21.27f)
            close()
        }
    }.build()

// 问题反馈：实心信封 + 白色 V 形封口折线（照抄参考图「反馈问题」）。
// 信封从 21×15 加高到 21×16，渲染尺寸 26dp → 28dp（用户要求再高一点点、大一点）。
val FeedbackMailIcon: androidx.compose.ui.graphics.vector.ImageVector
    get() = androidx.compose.ui.graphics.vector.ImageVector.Builder(
        name = "FeedbackMail",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        path(
            fill = androidx.compose.ui.graphics.SolidColor(Color.Black),
            pathFillType = androidx.compose.ui.graphics.PathFillType.EvenOdd
        ) {
            // 信封主体：圆角矩形 (1.5,4)→(22.5,20)，rx 3（21×16）
            moveTo(4.5f, 4f)
            lineTo(19.5f, 4f)
            arcTo(3f, 3f, 0f, false, true, 22.5f, 7f)
            lineTo(22.5f, 17f)
            arcTo(3f, 3f, 0f, false, true, 19.5f, 20f)
            lineTo(4.5f, 20f)
            arcTo(3f, 3f, 0f, false, true, 1.5f, 17f)
            lineTo(1.5f, 7f)
            arcTo(3f, 3f, 0f, false, true, 4.5f, 4f)
            close()
            // 挖空：V 形封口折线（带宽 2，随加高后的信封同步缩放）
            moveTo(3.2f, 6.7f)
            lineTo(12f, 13.2f)
            lineTo(20.8f, 6.7f)
            lineTo(20.8f, 8.7f)
            lineTo(12f, 15.2f)
            lineTo(3.2f, 8.7f)
            close()
        }
    }.build()

// 密钥兑换：实心圆角方块 + 白色钻石镂空（自设计）。
// 底座与图形合并进同一个 path 块，挖空才真正生效。
// 用户反馈旧钥匙图形「怪怪的」，整套换成经典刻面钻石（💎）：
// 台面 y=6.35 → 腰线 y=9.95 → 底尖 y=17.65（垂直居中于 24 视口），
// 腰部一条内收刻面缝（两端 4.5/19.5，落在轮廓内不外戳）。
// 轮廓与缝都是挖空（EvenOdd 2 层），缝里透出橙色底座 = 刻面线。
val KeyOrderIcon: androidx.compose.ui.graphics.vector.ImageVector
    get() = androidx.compose.ui.graphics.vector.ImageVector.Builder(
        name = "KeyOrder",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        path(
            fill = androidx.compose.ui.graphics.SolidColor(Color.Black),
            pathFillType = androidx.compose.ui.graphics.PathFillType.EvenOdd
        ) {
            // 底座方块
            badgeBoxPath()
            // 挖空：钻石外轮廓（台面 → 右腰 → 底尖 → 左腰）
            moveTo(7.6f, 6.35f)
            lineTo(16.4f, 6.35f)
            lineTo(20f, 9.95f)
            lineTo(12f, 17.65f)
            lineTo(4f, 9.95f)
            close()
            // 挖空：腰部刻面线（水平细缝，端点内收避免戳出斜边）
            moveTo(4.5f, 9.675f)
            lineTo(19.5f, 9.675f)
            lineTo(19.5f, 10.225f)
            lineTo(4.5f, 10.225f)
            close()
        }
    }.build()

// 邀请好友：实心圆角方块 + 白色「人形 + 加号」镂空（自设计）。
// 底座与图形合并进同一个 path 块，挖空才真正生效。
val InviteFriendIcon: androidx.compose.ui.graphics.vector.ImageVector
    get() = androidx.compose.ui.graphics.vector.ImageVector.Builder(
        name = "InviteFriend",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        path(
            fill = androidx.compose.ui.graphics.SolidColor(Color.Black),
            pathFillType = androidx.compose.ui.graphics.PathFillType.EvenOdd
        ) {
            // 底座方块
            badgeBoxPath()
            // 挖空：头圆
            moveTo(12.2f, 9.3f)
            arcTo(2.6f, 2.6f, 0f, true, true, 7f, 9.3f)
            arcTo(2.6f, 2.6f, 0f, true, true, 12.2f, 9.3f)
            close()
            // 挖空：肩部（上半圆，弦封底）
            moveTo(4.7f, 17.2f)
            arcTo(4.9f, 4.9f, 0f, false, true, 14.5f, 17.2f)
            close()
            // 挖空：加号（单一连续十字轮廓，12 顶点）
            moveTo(16.45f, 8.1f)
            lineTo(18.15f, 8.1f)
            lineTo(18.15f, 9.75f)
            lineTo(19.8f, 9.75f)
            lineTo(19.8f, 11.45f)
            lineTo(18.15f, 11.45f)
            lineTo(18.15f, 13.1f)
            lineTo(16.45f, 13.1f)
            lineTo(16.45f, 11.45f)
            lineTo(14.8f, 11.45f)
            lineTo(14.8f, 9.75f)
            lineTo(16.45f, 9.75f)
            close()
        }
    }.build()

// 下载管理：实心文件夹 + 白色描边式下箭头（严格照参考图）。
// 按参考图逐像素反推重画。之前「坑坑洼洼」的真正原因：
// 参考图的四个角不是普通圆角，而是「以角点为圆心、向内挖的四分之一圆缺口」
// （票券式内凹倒角）—— 我上几版画成了畸变的外凸圆弧，所以看着像被啃过。
// 本次同时确认：角圆心就在矩形角点上（(x0,y0) 为圆心 r=4.28 的弧，
// 弧心到角点距离 5.11 = r×1.195 ≈ √2·r/1.19，与像素扫描完全吻合）；
// 耳页右侧为 ~45° 斜边；箭头是描边轮廓（不是实心），内留白底。
val DownloadFolderIcon: androidx.compose.ui.graphics.vector.ImageVector
    get() = androidx.compose.ui.graphics.vector.ImageVector.Builder(
        name = "DownloadFolder",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        path(
            fill = androidx.compose.ui.graphics.SolidColor(Color.Black),
            pathFillType = androidx.compose.ui.graphics.PathFillType.EvenOdd
        ) {
            val r = 2.9f          // 内凹角半径（切线式：圆心在材料内，距两边各 r）
            // ---- 外轮廓：从耳页上边开始，顺时针一圈，四个角全是内凹圆弧 ----
            moveTo(5f, 4f)                     // 左上内凹结束点
            lineTo(10.3f, 4f)                  // 耳页上边
            lineTo(13.6f, 7.1f)                // 耳页右肩 ~45° 斜边
            lineTo(19f, 7.1f)                  // 主体上边（到右上内凹起点）
            arcTo(r, r, 0f, false, true, 21.9f, 10f)   // 右上内凹
            lineTo(21.9f, 16.9f)               // 右边
            arcTo(r, r, 0f, false, true, 19f, 19.8f)   // 右下内凹
            lineTo(5f, 19.8f)                  // 下边
            arcTo(r, r, 0f, false, true, 2.1f, 16.9f)  // 左下内凹
            lineTo(2.1f, 6.9f)                 // 左边
            arcTo(r, r, 0f, false, true, 5f, 4f)       // 左上内凹（耳页左肩）
            close()
            // ---- 挖空：实心白箭头（杆 2.6 宽 + 大三角头，居中 x=11.9）----
            moveTo(10.6f, 8.9f)
            lineTo(13.2f, 8.9f)
            lineTo(13.2f, 12.2f)
            lineTo(14.8f, 12.2f)
            lineTo(11.8f, 16.5f)
            lineTo(8.8f, 12.2f)
            lineTo(10.6f, 12.2f)
            close()
        }
    }.build()

@Composable
private fun SettingsGridCell(
    item: SettingsGridItem,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.pressScaleClickable(onClick = item.onClick),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // 尺寸逐图标定制（用户：星星/投屏/邮箱还要再大）：
        // 星星 Material 字形只占视口 ~20/24，给 32dp 才与实心图标齐平；
        // 投屏/邮箱/文件夹底座图形大（占满视口），28dp；
        // 方块类（关于/密钥/邀请）26dp；其余线性 Material 28dp。
        // 图标高度不统一会导致下方文字错位 → 用固定 32dp 高的盒子装载，整行齐平。
        val name = item.icon.name
        val glyphSize = when {
            name.endsWith("Star") -> 32.dp   // Material「Rounded.Star」（我的追番）
            name == "DownloadFolder" -> 30.dp // 文件夹放大，细节才不糊
            name in setOf("AboutBadge", "KeyOrder", "InviteFriend") -> 26.dp
            else -> 28.dp                    // 投屏 / 邮箱 / 其余线性
        }
        Box(
            modifier = Modifier.height(32.dp),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = item.icon,
                contentDescription = item.label,
                tint = item.color,
                modifier = Modifier.size(glyphSize)
            )
        }
        Spacer(Modifier.height(9.dp))
        AppText(
            text = item.label,
            size = 12f,
            weight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

// 历史观看横屏海报行：展示最近 3 部看过的动漫。
// 横屏海报优先用 banner，没有则降级用 cover（竖版裁剪为横版）。
// 高度收窄到 52dp，标准缩略图大小，一行 3 部。
@Composable
private fun WatchHistoryRow(onOpen: (com.duck.acg.data.WatchHistoryItem) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val items by remember { WatchHistoryStore.flow(context) }
        .collectAsState(initial = emptyList())
    val recent = items.take(3)
    // 历史封面自愈：旧版本写入历史的封面可能是串台的
    // （如「仙逆」存成了「仙逆剧场版 弑仙之战/神临之战」的电影图）。
    // 这里按标题用与首页完全同口径的 dongpian 匹配重新解析：
    // 1.  优先取启动预拉好的 BrowseSession.dpResolved（零请求、首页同源）；
    // 2.  没有才按别名/类目（movie/series/anime）逐条检索。
    // 解析出正确封面后：页内立即替换显示 + updateCover 回写持久化
    // （不动排序，下次进页面秒出正确图），并同步到云端历史。
    val fixedCovers = remember { mutableStateMapOf<String, WatchHistoryItem>() }
    LaunchedEffect(recent) {
        for (item in recent) {
            if (fixedCovers.containsKey(item.title)) continue
            val card = withTimeoutOrNull(6000) { resolveDpCardForTitle(item.title) }
            val poster = card?.poster.orEmpty()
            val backdrop = card?.backdrop.orEmpty()
            if (poster.isNotBlank() && (poster != item.cover || backdrop != item.banner)) {
                val fixedItem = item.copy(cover = poster, banner = backdrop)
                fixedCovers[item.title] = fixedItem
                WatchHistoryStore.updateCover(context, item.title, poster, backdrop)
            }
        }
    }
    // 是否处于"侧滑副本层"：是的话图片关闭淡入，走缓存同步命中。
    val shadowLayer = com.duck.acg.ui.LocalIsSideSwipeShadow.current

    if (recent.isEmpty()) {
        AppText(
            text = "还没有观看记录",
            size = 13f,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        return
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        recent.forEach { rawItem ->
            // 优先用自愈修正后的条目（封面/横图已按 dongpian 重新解析）
            val item = fixedCovers[rawItem.title] ?: rawItem
            Column(
                modifier = Modifier
                    .width(historyCardWidth())
                    .pressScaleClickable { onOpen(item) }
            ) {
                Box(
                    modifier = Modifier
                        .width(historyCardWidth())
                        .height(historyCardHeight())
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)),
                    contentAlignment = Alignment.Center
                ) {
                    val img = item.banner.ifBlank { item.cover }
                    if (img.isNotBlank()) {
                        // 历史记录行在侧滑返回时会"闪一下"——根因是 Coil
                        // 全局开了 crossfade(true)（见 ResourceHubApp）：
                        // 侧滑时下面那层是重新组合的副本，AsyncImage 会重新走一遍
                        // 淡入动画（从透明逐渐显示），观感就是闪。
                        //
                        // 处理：副本层（shadowLayer）里关掉 crossfade，
                        // 并要求走内存缓存 —— 图片首次加载后常驻内存，副本渲染
                        // 首帧就有内容，不再出现"空 → 淡入"的闪烁。
                        AsyncImage(
                            model = coil.request.ImageRequest.Builder(context)
                                .data(img)
                                // 流畅度优化：关闭淡入（全局已关，这里显式关保持一致）。
                                // 侧滑副本层也不再有"空→淡入"的闪烁，shadowLayer 无需再判断。
                                .crossfade(false)
                                .memoryCachePolicy(coil.request.CachePolicy.ENABLED)
                                .diskCachePolicy(coil.request.CachePolicy.ENABLED)
                                .build(),
                            contentDescription = item.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        AppText(
                            text = item.title.take(4),
                            size = 12f,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                AppText(
                    text = item.title,
                    size = 12f,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}


// 购买链接：「密钥订购」/「没有激活码？购买」点击跳转浏览器打开
private const val BUY_URL = "https://www.mlfaka.com/shop/VMLX5F4D"

// 打开购买链接（用系统浏览器/默认浏览器）
private fun openBuyUrl(context: android.content.Context) {
    try {
        context.startActivity(
            android.content.Intent(
                android.content.Intent.ACTION_VIEW,
                android.net.Uri.parse(BUY_URL)
            )
        )
    } catch (_: Exception) {
    }
}

