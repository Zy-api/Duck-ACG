package com.duck.acg.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.RippleConfiguration
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.Image
import androidx.compose.ui.layout.ContentScale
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.duck.acg.ui.AppCard
import com.duck.acg.ui.AppDialog
import com.duck.acg.ui.AppText
import com.duck.acg.ui.BackTopBar
import com.duck.acg.ui.SectionLabel
import com.duck.acg.ui.SideSlideCover
import com.duck.acg.ui.pressScaleClickable
import com.duck.acg.ui.theme.EmphasizedWeight
import com.duck.acg.ui.theme.PageGray

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(
    onBack: () -> Unit,
    onOpenUpdate: () -> Unit,
    // 把"法律信息 overlay"注册到 SwipeBackBox 的分层返回槽位。
    //
    // 法律信息四页是 About 内部覆盖层，不是独立导航页。若侧滑返回直接交给
    // SwipeBackBox，它会把整个 About 弹栈 → 越过「关于我们」直接回到设置页
    // （用户反馈"返回到我的页面"）。
    //
    // 通过这个槽位：只要法律页还开着，返回就只关掉法律页（回到「关于我们」），
    // 退无可退时 SwipeBackBox 才会真正弹栈。侧滑手势与系统返回键两条路径都会
    // 查询它，所以两种返回方式都正确。
    layeredBack: MutableState<(() -> Boolean)?>,
    // 是否开启侧滑返回（来自设置）。关掉时法律页退化为 layeredBack 立即关页。
    swipeBackEnabled: Boolean = true
) {
    var dialog by remember { mutableStateOf<String?>(null) }
    // Telegram频道：自绘「打开方式」弹窗开关（检测本机 app 后弹出）
    var showTgChooser by remember { mutableStateOf(false) }
    // 开发者卡片点击复制联系方式（照抄「联系我们」弹窗 ContactCopyRow 的做法）
    val clipboard = LocalClipboardManager.current

    // 法律信息四项（用户协议/开源许可/隐私政策/收集清单）改为
    // 打开白底全屏新页面展示，不再用弹窗。
    var legalPage by remember { mutableStateOf<String?>(null) }

    // 法律页开关 → 注册/注销分层返回：返回先退这一层。
    LaunchedEffect(legalPage) {
        layeredBack.value = if (legalPage != null) {
            { legalPage = null; true }
        } else null
    }
    DisposableEffect(Unit) {
        onDispose { layeredBack.value = null }
    }

    // 显示真实版本号（读自 PackageManager）：之前写死"1.0.12"，
    // 用户无法确认手机上装的是哪个修复版本。
    val context = androidx.compose.ui.platform.LocalContext.current
    val realVersionName = remember {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull() ?: "未知"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            // 页面底色改浅灰：与白卡片拉开层次（同 ProfileScreen/设置页）
            .background(PageGray)
            .windowInsetsPadding(WindowInsets.statusBars)
            .verticalScroll(rememberScrollState())
    ) {
        // 顶栏底色跟随页面灰，去掉顶部白色横条（用户要求）。
        BackTopBar(title = "关于我们", onBack = onBack, background = PageGray)
        Spacer(Modifier.height(16.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // 头部图标：「通用设置」入口同款字形（AboutBadgeIcon = 实心圆角方块 +
            // 镂空 i），同一红色，从设置网格点进来 → 看到同款图标，视觉上是连续的。
            // 用户要求恢复原样：去掉白色圆角底板，直接显示 64dp 红色字形。
            Icon(
                imageVector = AboutBadgeIcon,
                contentDescription = null,
                tint = Color(0xFFFF3B30),
                modifier = Modifier.size(64.dp)
            )
            Spacer(Modifier.height(16.dp))
            AppText(
                text = "Duck 动漫",
                size = 20f,
                weight = EmphasizedWeight,
                color = MaterialTheme.colorScheme.onSurface
            )
            // 版本号：只显示版本号本身（去掉「版本」二字），改成与「开发者」标签同款
            // **浅灰底 #F2F3F5 + 灰字 #6B7280**，圆角 5dp，与推荐按钮一致。
            Box(
                modifier = Modifier
                    .background(color = Color(0xFFF2F3F5), shape = RoundedCornerShape(5.dp))
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            ) {
                AppText(
                    text = realVersionName,
                    size = 14f,
                    weight = EmphasizedWeight,
                    color = Color(0xFF6B7280)
                )
            }
            Spacer(Modifier.height(12.dp))
            AppText(
                // 按用户指定文案更新
                text = "支持多种清晰度切换，可选择高清画质，画面观感更好",
                size = 16f,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }

        SectionLabel("开发者")

        AppCard(
            modifier = Modifier.padding(horizontal = 16.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            // 开发者卡片：只展示开发者本人 —— **头像靠左**，**名称放在头像旁边**，
            // 名称后跟一个「开发者」标签；头像放在浅色圆角底上（角色图本身透明，
            // 没底会显得"悬空"）。不再放包名 / 更新日期 / 支持系统等信息，
            // 也不写「Duck 动漫 开发者」那行字。
            //
            // 【关键】用两层结构实现"涟漪在内容下层"：
            //   底层 Box（matchParentSize）承载点击 + 系统 ripple —— 涟漪从触点向外扩散；
            //   上层 Row 只放头像 / 文字，不拦截点击 —— 事件穿透到底层 Box。
            // 这样涟漪画在内容下面，头像、名称、标签、联系方式的颜色都不会被盖灰。
            // 涟漪颜色用比头像底 #F2F3F5 略深的浅灰 #E8E9ED，圆角 5dp 与推荐按钮一致。
            Box(modifier = Modifier.fillMaxWidth()) {
                // 底层：点击 + 涟漪（RippleAlpha 全 1 → 浅灰如实显示，不再被压暗成深灰）
                CompositionLocalProvider(
                    LocalRippleConfiguration provides RippleConfiguration(
                        color = Color(0xFFE8E9ED),
                        rippleAlpha = androidx.compose.material.ripple.RippleAlpha(
                            pressedAlpha = 1f, focusedAlpha = 1f,
                            draggedAlpha = 1f, hoveredAlpha = 1f
                        )
                    )
                ) {
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .clip(RoundedCornerShape(5.dp))
                            .clickable {
                                clipboard.setText(AnnotatedString("3935823763"))
                                android.widget.Toast.makeText(
                                    context, "已复制联系方式", android.widget.Toast.LENGTH_SHORT
                                ).show()
                            }
                    )
                }
                // 上层：内容（无 clickable，点击穿透到底层；文字/头像保持原色）
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 18.dp, horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                // 头像：浅灰圆角底 + 头像图
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFFF2F3F5)),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(com.duck.acg.R.drawable.dev_avatar_xiaobai),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(8.dp))
                    )
                }
                Spacer(Modifier.width(14.dp))
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.Center
                ) {
                    // 名称与「开发者」标签同一行，标签紧跟在名称后面
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AppText(
                            text = "小白",
                            size = 18f,
                            weight = EmphasizedWeight,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.width(8.dp))
                        // 「开发者」标签：浅灰胶囊底 + 灰字
                        Box(
                            modifier = Modifier
                                .background(color = Color(0xFFF2F3F5), shape = RoundedCornerShape(5.dp))
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            AppText(
                                text = "开发者",
                                size = 12f,
                                color = Color(0xFF6B7280)
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    // 联系方式：只显示数字
                    AppText(
                        text = "3935823763",
                        size = 13f,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            } // Box：涟漪层(底) + 内容层(顶)
        }

        // 版本更新入口：点进独立更新页，可手动检查 / 下载云端推送的新版本。
        SectionLabel("更新")

        AppCard(
            modifier = Modifier.padding(horizontal = 16.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(modifier = Modifier.padding(vertical = 8.dp)) {
                TextLinkRow(
                    label = "版本更新",
                    painter = painterResource(com.duck.acg.R.drawable.ic_update_download)
                ) {
                    onOpenUpdate()
                }
            }
        }

        // Telegram 频道：单独一组，不跟「版本更新」放一起。
        SectionLabel("社区")

        AppCard(
            modifier = Modifier.padding(horizontal = 16.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(modifier = Modifier.padding(vertical = 8.dp)) {
                // 自绘「打开方式」弹窗：检测本机已安装的相关 App 横排展示，
                // 勾选「不再提醒」后记住选择，下次直接打开。
                TextLinkRow(
                    label = "Telegram频道",
                    icon = Icons.Rounded.Send
                ) {
                    val remembered = TelegramOpener.remembered(context)
                    if (remembered != null && TelegramOpener.canHandle(context, remembered)) {
                        // 已记住且仍可用 → 直接打开，不再弹窗
                        runCatching { TelegramOpener.open(context, remembered) }
                    } else {
                        showTgChooser = true
                    }
                }
            }
        }

        // 运行日志：播放页不再显示解析过程，问题排查统一来这里。
        SectionLabel("诊断")

        AppCard(
            modifier = Modifier.padding(horizontal = 16.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(modifier = Modifier.padding(vertical = 8.dp)) {
                TextLinkRow(
                    label = "运行日志",
                    icon = Icons.Rounded.Description
                ) {
                    dialog = "log"
                }
            }
        }

        SectionLabel("法律信息")

        AppCard(
            modifier = Modifier.padding(horizontal = 16.dp),
            color = MaterialTheme.colorScheme.surface
        ) {
            Column(modifier = Modifier.padding(vertical = 8.dp)) {
                // 按用户指定排序：用户协议 → 开源许可 → 隐私政策 → 收集清单
                TextLinkRow("用户协议", Icons.Rounded.Gavel) { legalPage = "terms" }
                TextLinkRow("开源许可", Icons.Rounded.Code) { legalPage = "license" }
                TextLinkRow("隐私政策", Icons.Rounded.Lock) { legalPage = "privacy" }
                TextLinkRow("个人信息收集清单", Icons.Rounded.Security) { legalPage = "collect" }
            }
        }

        Spacer(Modifier.height(24.dp))
    }

    when (dialog) {
        "log" -> LogDialog(onDismiss = { dialog = null })
    }

    // Telegram频道：自绘「打开方式」弹窗（检测本机 app）
    if (showTgChooser) {
        TelegramChooserDialog(onDismiss = { showTgChooser = false })
    }

    // 法律信息四项改为用 SideSlideCover 覆盖层（与投屏/下载管理/问题反馈同套）：
    // 进入时从右侧滑入，返回时跟手右滑移走、露出「关于我们」—— 即有预侧滑返回动画，
    // 不再是"直接跳回"。侧滑由 SideSlideCover 内部 SwipeBackBox 接管（优先级高于 About
    // 外层），所以只移动法律页、不会把整个 About 弹栈。swipeBack 关闭时退化为
    // layeredBack 立即关页（无跟手动画，但也不弹整屏）。
    legalPage?.let { key ->
        val agreed = com.duck.acg.data.PrivacyConsent.isAgreed(context)
        com.duck.acg.ui.SideSlideCover(
            onClosed = { legalPage = null },
            swipeBackEnabled = swipeBackEnabled
        ) { close, _ ->
            LegalTextScreen(
                title = when (key) {
                    "terms" -> "用户协议"
                    "license" -> "开源许可"
                    "collect" -> "个人信息收集清单"
                    else -> "隐私政策"
                },
                body = when (key) {
                    "terms" -> TERMS_TEXT
                    "license" -> LICENSE_TEXT
                    "collect" -> COLLECT_LIST_TEXT
                    else -> PRIVACY_POLICY_TEXT
                },
                // 仅隐私政策页 + 未同意过 → 显示补同意按钮
                actionLabel = if (key == "privacy" && !agreed) "同意" else null,
                onAction = if (key == "privacy" && !agreed) {
                    {
                        com.duck.acg.data.PrivacyConsent.agree(context)
                        close()
                    }
                } else null,
                onBack = close
            )
        }
    }
}

// 法律信息全屏页面（白底）。
//
// 从「关于我们 → 法律信息」四项进入：用户协议 / 开源许可 / 隐私政策 /
// 个人信息收集清单。整页可滚动，顶部返回栏，底色纯白（用户要求）。
// 非空时底部显示一个黑色主按钮（隐私政策页的补同意入口）。
@Composable
private fun LegalTextScreen(
    title: String,
    body: String,
    actionLabel: String?,
    onAction: (() -> Unit)?,
    onBack: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.White)
            .windowInsetsPadding(WindowInsets.statusBars)
            .navigationBarsPadding()
    ) {
        BackTopBar(title = title, onBack = onBack, background = Color.White)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
        ) {
            Spacer(Modifier.height(8.dp))
            AppText(
                text = body,
                size = 15f,
                color = Color(0xFF333333),
                textAlign = TextAlign.Justify,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(16.dp))
        }
        if (actionLabel != null && onAction != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 16.dp)
                    .height(48.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(Color(0xFF1C1C1E))
                    .pressScaleClickable(onClick = onAction),
                contentAlignment = Alignment.Center
            ) {
                AppText(
                    text = actionLabel,
                    size = 16f,
                    weight = EmphasizedWeight,
                    color = Color.White
                )
            }
        }
    }
}

// 隐私政策完整文本（App 内展示版）。
internal const val PRIVACY_POLICY_TEXT = """《Duck 动漫隐私政策》

一、我们收集的信息
1. 账号信息：注册/登录时的邮箱、昵称，用于账号识别与数据同步。
2. 使用记录：追番列表、播放进度、下载记录，主要保存在本机；登录后同步至云端，用于多端续播。
3. 设备与日志信息：崩溃日志、机型与系统版本，仅用于故障排查与兼容适配。

二、第三方广告 SDK
本应用接入 Sigmob（WindAds）广告 SDK 用于展示激励视频广告。在您同意本政策后，该 SDK 可能收集：设备型号、系统版本号、OAID / AndroidId、IP 地址、网络类型、已安装应用列表、运营商信息、磁盘空间大小，用于广告投放、效果归因与反作弊。我们不会向该 SDK 提供您的邮箱、会员状态等账号信息。

三、信息的使用与保护
上述信息仅用于本政策所述目的。除法律法规要求或您另行授权外，我们不会向第三方共享您的账号信息。您可随时退出登录或清除本地数据。

四、拒绝同意的影响
若您拒绝同意，我们将不初始化广告 SDK，App 的浏览、播放、下载等基本功能不受影响，但「看视频领会员体验」等广告奖励不可用。您可后续在本页面重新同意。

五、联系我们
如对隐私政策有任何疑问，可通过「我的 → 问题反馈」联系我们。"""

// 个人信息收集清单（App 内展示版）。
private const val COLLECT_LIST_TEXT = """1. 邮箱、昵称 —— 注册登录、数据同步（必要信息）
2. 追番 / 播放 / 下载记录 —— 本机存储，登录后云端同步（必要信息）
3. 设备型号、系统版本、崩溃日志 —— 兼容适配与故障排查（必要信息）
4. OAID / AndroidId、IP 地址、网络类型、已安装应用列表、运营商信息、磁盘空间 —— 广告投放与效果归因（第三方广告 SDK：Sigmob，需您同意后才会初始化）"""

// 开源许可（App 内展示版）。
private const val LICENSE_TEXT = """本应用基于以下开源项目构建，在此向这些项目的作者与贡献者致谢：

· Kotlin —— JetBrains，Apache License 2.0
· Jetpack Compose（UI / Foundation / Material 3）—— Google，Apache License 2.0
· AndroidX Media3 / ExoPlayer —— Google，Apache License 2.0
· Coil —— Coil Contributors，Apache License 2.0
· OkHttp / Okio —— Square，Apache License 2.0
· kotlinx.coroutines / kotlinx.serialization —— JetBrains，Apache License 2.0
· libtorrent4j（BT 下载内核）—— libtorrent4j Contributors，Apache License 2.0
· miuix-blur / miuix-shader（玻璃模糊与着色器）—— yukonga，MIT License
· LiteRT（端侧推理运行时）—— Google，Apache License 2.0
· Sigmob WindAds（广告 SDK） —— 北京比特易联科技有限公司，商业许可

各项目的完整许可文本可在其官方仓库查阅。"""

// 用户协议完整文本（App 内展示版）。
internal const val TERMS_TEXT = """《Duck 动漫用户协议》

欢迎使用 Duck 动漫（以下简称「本应用」）。请您在使用本应用前仔细阅读本协议全部内容，特别是以粗体标注的免责条款与责任限制条款。当您注册、登录或以任何方式使用本应用时，即视为您已阅读、理解并同意接受本协议的全部约定；若您不同意本协议任何内容，请立即停止使用本应用。

一、协议的范围
1. 本协议是您与本应用运营方之间就使用本应用相关服务所订立的协议，包括本协议正文、基于本协议发布的各项规则（包括但不限于隐私政策、个人信息收集清单、各类公告与帮助说明），上述规则均为本协议不可分割的组成部分，与本协议正文具有同等法律效力。
2. 本协议内容如需变更，我们将以应用内公告、弹窗提示等合理方式通知您。变更后的协议自公布之日起满七日生效；若您不同意变更后的内容，可以停止使用本应用，若您在变更生效后继续使用，则视为您已接受变更后的协议。

二、账号的注册、使用与安全
1. 您需要使用邮箱注册账号并使用本应用的完整功能。您承诺提供真实、准确、完整的注册信息，并在信息发生变更时及时更新。因您提供信息不真实、不完整而造成的一切后果由您自行承担。
2. 账号所有权归本应用运营方所有，您仅获得账号的使用权。您不得以赠与、借用、租用、转让、售卖等方式处置账号，否则由此产生的一切责任由您自行承担。
3. 您应妥善保管账号与密码，对账号下发生的一切操作行为承担责任。如发现账号存在安全风险或未经授权使用的情况，请立即通过「我的 → 问题反馈」联系我们。

三、服务内容
1. 本应用为您提供影视资源检索、在线播放、离线下载、追番提醒、播放进度同步等服务。受网络环境、设备性能及第三方源稳定性等因素影响，部分功能可能存在延迟、卡顿或暂时不可用的情况，我们将尽力改进，但不对服务中断或瑕疵对您造成的损失承担责任。
2. 本应用的影视资源信息来源于互联网第三方站点公开索引，本应用自身不制作、不上传、不存储任何影视内容文件，仅作为检索与播放工具为您提供便利。资源的可用性、清晰度、更新时效以第三方源实际情况为准。

四、会员服务
1. 本应用提供付费会员服务，会员权益以购买页公示及应用内说明为准。激活码与账号绑定，登录同一账号即可恢复会员权益。
2. 为回馈用户，本应用提供「看视频领会员体验」活动：非会员用户完整观看一条激励视频广告，可获得 30 分钟会员体验时长，每日上限 5 次，多次领取时长累加。体验时长由本地发放，属于营销活动赠品，不涉及任何账号权益变更，不影响正式会员的购买与使用；我们保留调整活动规则、奖励额度或终止活动的权利，调整后将通过应用内公告告知。
3. 会员体验时长到期后相关权益自动失效，已下载至本地的文件不受影响。

五、广告与激励视频
1. 本应用接入第三方广告服务商（Sigmob）投放激励视频等广告。广告内容由广告主提供，其真实性、合法性由广告主负责。您通过广告与广告主产生的任何交易或纠纷，由您与广告主自行解决，本应用不承担任何责任。
2. 您通过完整观看激励视频获得的奖励，以应用到账为准。我们严禁以任何技术手段作弊、刷取奖励（包括但不限于使用模拟器、自动化脚本、篡改客户端等），一经发现有权收回奖励、冻结账号，并保留追究法律责任的权利。

六、下载与存储
1. 您通过本应用下载的任何内容，仅限您个人为非商业目的使用。请仅下载您有权获取的资源，并对链接来源与文件内容自行负责；请勿将下载内容用于传播、售卖或任何侵犯他人合法权益的用途。
2. 下载行为会占用您的设备存储与网络流量，请您合理使用。因下载文件本身引起的版权纠纷或法律责任，由您自行承担。

七、知识产权
1. 本应用及其客户端软件、界面设计、商标、文案等知识产权归本应用运营方或相关权利人所有，未经许可不得擅自使用。
2. 本应用展示的影视剧照、海报、简介等素材版权归原权利方所有，本应用仅基于搜索与展示目的合理使用。

八、免责声明
1. 因不可抗力、第三方源故障、网络攻击、政策调整等原因导致服务中断或数据丢失的，本应用不承担责任，但将尽力协助您减少损失。
2. 您使用本应用下载、播放第三方资源的行为，应遵守您所在地区适用的法律法规。如您所在地区法律法规禁止相关使用，请立即停止使用本应用。
3. 本应用按「现状」提供服务，我们对服务的可用性、及时性、安全性、准确性不作任何形式的明示或默示担保。

九、协议的终止
1. 您有权随时停止使用本应用并注销账号。注销后，除法律法规另有规定外，您账号内的数据（追番、播放进度、下载记录等）将被删除且无法恢复。
2. 若您违反本协议约定，我们有权采取警示、限制功能、封禁账号、删除内容等措施；情节严重的，我们将保留追究法律责任的权利。

十、争议解决与联系方式
1. 本协议的订立、执行与解释均适用中华人民共和国法律法规。因本协议引起的或与本协议有关的任何争议，双方应首先友好协商解决；协商不成的，任何一方均可向本应用运营方所在地有管辖权的人民法院提起诉讼。
2. 如您对本协议有任何疑问、意见或建议，可通过「我的 → 问题反馈」与我们联系。

（本协议最近更新日期：2026 年 10 月）"""

@Composable
private fun AboutInfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AppText(
            text = label,
            size = 16f,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(90.dp)
        )
        AppText(
            text = value,
            size = 16f,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun TextLinkRow(
    label: String,
    icon: ImageVector = Icons.Rounded.Security,
    painter: androidx.compose.ui.graphics.painter.Painter? = null,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .pressScaleClickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // 图标放进固定 24dp 宽的盒子里再跟文字：
        // 不同图标的固有宽度不同（Lock 窄、Code 宽），不套盒子时
        // 文字起点会左右漂移，看起来没对齐。Box 定宽后全部行文字严格对齐。
        androidx.compose.foundation.layout.Box(
            modifier = Modifier.width(24.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            if (painter != null) {
                // 彩色 vector 资源（自带黑/白分层），不 tint，否则分层会被染成纯黑
                Icon(
                    painter = painter,
                    contentDescription = null,
                    tint = androidx.compose.ui.graphics.Color.Unspecified
                )
            } else {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = androidx.compose.ui.graphics.Color.Black
                )
            }
        }
        Spacer(Modifier.width(16.dp))
        AppText(text = label, size = 17f, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
fun SimpleInfoDialog(title: String, message: String, onDismiss: () -> Unit) {
    AppDialog(
        onDismissRequest = onDismiss,
        title = title,
        confirmLabel = "知道了",
        onConfirm = onDismiss
    ) {
        AppText(
            text = message,
            size = 15f,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Justify,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

// 运行日志弹窗（）。
//
// 播放页不再显示「正在解析 / 解析失败」，这些记录都在 [com.duck.acg.data.AppLog]。
// 这里给两个动作：
// - 导出 TXT —— 写到 Android/data/<包名>/files/logs/，成功后在弹窗里提示完整路径；
// - 清空 —— 清掉内存缓冲与磁盘文件。
// 内容本身用一个小滚动框展示最近 30 条，避免弹窗被撑爆。
@Composable
private fun LogDialog(onDismiss: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var tip by remember { mutableStateOf("") }
    // 清空日志后让 crashText / lines 重新读取：
    // 原来两者都用 remember { } 只算一次，点「清空」数据已删但界面还显示旧内容，
    // 看起来就是「清不掉」。用一个 key 触发重算即可。
    var refreshKey by remember { mutableStateOf(0) }
    // 崩溃栈也搬进来展示：CrashLogger 把未捕获异常写到外部私有目录的
    // crash.log，Android 11 之后用户用文件管理器根本进不去 Android/data。
    // 这里直接读出来放在日志顶部 —— 用户反馈「点封面闪退」这类问题，
    // 打开这个页面截图就能把完整堆栈发回来，不用再猜。
    val crashText = remember(refreshKey) {
        runCatching {
            val f = java.io.File(
                ctx.getExternalFilesDir(null) ?: ctx.filesDir,
                "crash.log"
            )
            if (f.exists()) f.readText() else null
        }.getOrNull()
    }
    // 进程被闪退杀死后内存缓冲全丢，只看内存会显示「暂无日志」；
    // 改成优先读磁盘落盘文件（含上一个进程的最后日志），读不到再退回内存。
    val lines = remember(refreshKey) {
        val disk = com.duck.acg.data.AppLog.recentFromDisk(40)
        if (disk.isNotEmpty()) disk else com.duck.acg.data.AppLog.recent(30)
    }

    AppDialog(
        onDismissRequest = onDismiss,
        title = "运行日志",
        confirmLabel = "导出 TXT",
        onConfirm = {
            val f = com.duck.acg.data.AppLog.exportTxt(ctx)
            tip = if (f == null) "导出失败，请重试"
            else "已导出到：\n${f.absolutePath}"
        },
        dismissLabel = "清空",
        onDismiss = {
            com.duck.acg.data.AppLog.clear()
            tip = "日志已清空"
            refreshKey++   // 触发 crashText / lines 重新读取，界面立即清空
        }
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            androidx.compose.foundation.layout.Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(180.dp)
                    .background(androidx.compose.ui.graphics.Color(0xFFF5F6F8))
                    .padding(10.dp)
            ) {
                androidx.compose.foundation.layout.Column(
                    modifier = Modifier.verticalScroll(rememberScrollState())
                ) {
                    if (crashText != null) {
                        AppText(
                            text = "===== 最近一次崩溃 =====",
                            size = 11f,
                            color = androidx.compose.ui.graphics.Color(0xFFC62828)
                        )
                        crashText.lines().forEach { l ->
                            AppText(
                                text = l,
                                size = 11f,
                                color = androidx.compose.ui.graphics.Color(0xFFC62828)
                            )
                        }
                        AppText(
                            text = "===== 崩溃结束 =====",
                            size = 11f,
                            color = androidx.compose.ui.graphics.Color(0xFFC62828)
                        )
                    }
                    if (lines.isEmpty() && crashText == null) {
                        AppText(text = "暂无日志", size = 12f, color = androidx.compose.ui.graphics.Color(0xFF888888))
                    } else {
                        lines.forEach { l ->
                            AppText(
                                text = l,
                                size = 11f,
                                color = androidx.compose.ui.graphics.Color(0xFF444444)
                            )
                        }
                    }
                }
            }
            if (tip.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                AppText(text = tip, size = 12f, color = androidx.compose.ui.graphics.Color(0xFF2E7D32))
            }
        }
    }
}
