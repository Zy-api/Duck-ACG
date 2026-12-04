package com.duck.acg.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.duck.acg.AppViewModel
import com.duck.acg.data.MemberShip
import com.duck.acg.data.MemberTier
import com.duck.acg.data.SyncManager
import com.duck.acg.ui.AppCard
import com.duck.acg.ui.BackTopBar
import com.duck.acg.ui.theme.PageGray

// 会员中心（设置页「立即开通」进入）。
//
// 内容（按用户 2026-10-25 要求）：
// 1. 顶部头像长方形卡片（档位配色 + 皇冠 + 居中按钮）
// 2. 「我的专属特权」：四项权益解锁状态，每个权益一个自绘图标（圆角方块框住）
// 3. 三档会员权益对比表（带框表格、无底色）
// 4. 测试：自由切换会员状态（无会员 / VIP / SVIP）
//
// 页面本身不做购买导流（按用户要求暂不跳转购买链接），
// 底部提示去「设置 → 密钥兑换」获取激活码。
@Composable
fun MemberCenterScreen(
    vm: AppViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val user by vm.currentUser.collectAsState()

    // 订阅会员状态：调试切换 / 激活 / 校验后立即刷新
    val memberState = rememberMemberUiState()
    val effTier = memberState.tier

    val now = System.currentTimeMillis()
    val expired = memberState.active && memberState.expiresAt != 0L && memberState.expiresAt < now
    // 到期后 active 会被置 false、tier 归 NONE，
    // 因此用历史上开通过的档位区分「从没开过」和「已到期」。
    val everTier = remember(MemberShip.stateVersion.value) { MemberShip.lastKnownTier(context) }
    val ctaLabel = when {
        memberState.active && expired -> "续费会员"
        !memberState.active && everTier != MemberTier.NONE -> "续费会员"
        !memberState.active -> "开通会员"
        memberState.tier == MemberTier.VIP -> "升级会员"
        else -> "续费会员"
    }
    var showTierPicker by remember { mutableStateOf(false) }

    // 续费/开通改为「看激励视频」：VIP 看 1 个、SVIP 看 2 个，
    // 全部完整看完后发放 30 天会员（已有会员则叠加时长）。
    val activity = remember(context) {
        (context as? android.app.Activity)
            ?: ((context as? android.content.ContextWrapper)?.baseContext as? android.app.Activity)
    }
    var renewBusy by remember { mutableStateOf(false) }
    var adsDone by remember { mutableStateOf(0) }

    fun startAdRenewal(tier: MemberTier) {
        val act = activity
        if (act == null) {
            vm.showMessage("当前页面无法展示广告")
            return
        }
        if (renewBusy) return
        if (!com.duck.acg.data.PrivacyConsent.isAgreed(context)) {
            vm.showMessage("请先在「我的 → 关于我们 → 隐私政策」中同意后再开通")
            return
        }
        val total = if (tier == MemberTier.SVIP) 2 else 1
        adsDone = 0
        renewBusy = true

        fun grantRenewal() {
            val dayMs = 30L * 24 * 60 * 60 * 1000
            val cur = System.currentTimeMillis()
            val currentExpire = MemberShip.effectiveExpiresAt()
            val base = if (currentExpire > cur) currentExpire else cur
            MemberShip.grantLocalMember(tier, base + dayMs)
            renewBusy = false
            vm.showMessage("已获得 30 天 ${tier.displayName}")
        }

        // 广告全部移除：开通/续费不再看广告，直接发放
        grantRenewal()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            // 删除顶部白色横条（用户要求）：
            // 原来整页纯白，顶部状态栏区 + 白色顶栏形成一整片孤立白带，
            // 和下方深色会员卡硬生生隔开；白色卡片在纯白底上也没有边界感。
            // 现在页面底色改为浅灰（与「我的 / 我的追番 / 下载管理」一致），
            // 顶栏跟随页面底色 → 顶部白条消失，白色卡片也能看出是卡片。
            .background(PageGray)
            .statusBarsPadding()
    ) {
        BackTopBar(title = "会员中心", onBack = onBack, background = PageGray)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
        ) {
            Spacer(Modifier.height(4.dp))

            // ---- 1. 头像 + 会员状态（不显示昵称，只显示档位 + 到期时间）----
            MemberCenterHeaderCard(
                avatarUri = user?.avatarUri ?: SyncManager.getSyncedAvatar(context),
                // 免登录未登录时点开通/续费只轻提示，不进购买页
                onOpenBuy = {
                    if (user == null) vm.showMessage("未登录") else openMemberBuyPage(context, vm::showMessage)
                }
            )

            Spacer(Modifier.height(12.dp))

            // ---- 2. 我的专属特权（四项权益解锁状态，线性图标）----
            PrivilegeCard(tier = effTier)

            Spacer(Modifier.height(14.dp))

            // ---- 2.1 开通 / 升级 / 续费 按钮（黑底白字长方形）----
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(46.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(Color(0xFF1C1C1E))
                    .clickable { if (user == null) vm.showMessage("未登录") else showTierPicker = true },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = ctaLabel,
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(Modifier.height(20.dp))

            // ---- 3. 会员权益对比（黑色标题靠上，表格紧贴标题）----
            Text(
                text = "会员权益对比",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF1C1C1E),
                modifier = Modifier.padding(start = 4.dp, bottom = 8.dp)
            )
            BenefitCompareTable(currentTier = effTier)

            Spacer(Modifier.height(18.dp))
            Spacer(Modifier.navigationBarsPadding())
        }
    }

    // 选择 VIP / SVIP 弹窗：选完档位后看激励视频（VIP 1 个 / SVIP 2 个）
    if (showTierPicker) {
        TierPickerDialog(
            onDismiss = { showTierPicker = false },
            onPick = { tier ->
                showTierPicker = false
                startAdRenewal(tier)
            }
        )
    }
}

// 单条权益解锁状态。
private data class BenefitState(
    val glyph: PrivilegeGlyph,
    val name: String,
    val value: String,
    val unlocked: Boolean
)

// 按当前档位生成四项权益状态（用户定稿口径）：
// 免广告   无会员=未解锁 / VIP=免开屏插屏 / SVIP=全部免除
// 清晰度   720P / 1080P / 4K（当前档位画质上限，无锁定概念）
// 专属路线 未解锁 / 已解锁（解锁后统一显示「已解锁」）
// 高速下载 无会员=未解锁 / VIP=3.5MB/s / SVIP=不限速
private fun benefitStates(tier: MemberTier): List<BenefitState> = when (tier) {
    MemberTier.NONE -> listOf(
        BenefitState(PrivilegeGlyph.AD_FREE, "免广告", "未解锁", false),
        BenefitState(PrivilegeGlyph.HD, "高清晰度", "最高720P", true),
        BenefitState(PrivilegeGlyph.ROUTE, "专属路线", "未解锁", false),
        BenefitState(PrivilegeGlyph.DOWNLOAD, "高速下载", "未解锁", false)
    )
    MemberTier.VIP -> listOf(
        BenefitState(PrivilegeGlyph.AD_FREE, "免广告", "免开屏 / 插屏", true),
        BenefitState(PrivilegeGlyph.HD, "高清晰度", "最高1080P", true),
        BenefitState(PrivilegeGlyph.ROUTE, "专属路线", "已解锁", true),
        BenefitState(PrivilegeGlyph.DOWNLOAD, "高速下载", "3.5MB/s", true)
    )
    MemberTier.SVIP -> listOf(
        BenefitState(PrivilegeGlyph.AD_FREE, "免广告", "全部免除", true),
        BenefitState(PrivilegeGlyph.HD, "高清晰度", "4K", true),
        BenefitState(PrivilegeGlyph.ROUTE, "专属路线", "已解锁", true),
        BenefitState(PrivilegeGlyph.DOWNLOAD, "高速下载", "不限速", true)
    )
}

// 「我的专属特权」卡：标题行 + 四个线性权益图标。
// 去掉浅蓝底横条外框，改纯白底 + 极细竖分隔线，整体更简洁。
@Composable
private fun PrivilegeCard(tier: MemberTier) {
    val items = benefitStates(tier)
    AppCard(
        modifier = Modifier.fillMaxWidth(),
        color = Color.White,
        cornerRadius = 5.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "我的专属特权",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF1C1C1E)
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = "兑换会员解锁更多权益",
                    fontSize = 11.sp,
                    color = Color(0xFF9C9CA3),
                    maxLines = 1
                )
            }
            Spacer(Modifier.height(16.dp))
            // 四个权益：无底框、无圆角底，靠极细竖线分隔
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                items.forEachIndexed { index, b ->
                    PrivilegeItem(b, modifier = Modifier.weight(1f))
                    if (index != items.lastIndex) {
                        Box(
                            modifier = Modifier
                                .width(0.5.dp)
                                .height(34.dp)
                                .background(Color(0xFFEFEFF2))
                        )
                    }
                }
            }
        }
    }
}

// 单个权益：线性图标 + 名称 + 状态文案。
@Composable
private fun PrivilegeItem(b: BenefitState, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        PrivilegeIconBox(glyph = b.glyph, unlocked = b.unlocked)
        Spacer(Modifier.height(8.dp))
        Text(
            text = b.name,
            fontSize = 12.sp,
            fontWeight = if (b.unlocked) FontWeight.Medium else FontWeight.Normal,
            color = if (b.unlocked) Color(0xFF1C1C1E) else Color(0xFF9C9CA3),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = b.value,
            fontSize = 10.5.sp,
            fontWeight = if (b.unlocked) FontWeight.Medium else FontWeight.Normal,
            color = if (b.unlocked) Color(0xFF1C1C1E) else Color(0xFFC0C0C5),
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            lineHeight = 13.sp
        )
    }
}

// 三档权益对比表（重做）。
//
// 去掉全框线网格（用户：框太难看），改为：
// - 无外框线、无竖线，仅保留极细的横向分隔线；
// - 表头下方用一条档位色短线标记「当前档位」；
// - 当前档位列文字加粗并染档位色。
@Composable
private fun BenefitCompareTable(currentTier: MemberTier) {
    val columns = listOf("权益", "无会员", "VIP", "SVIP")
    val weights = listOf(1.3f, 1f, 1f, 1f)
    val rows: List<List<String>> = listOf(
        listOf("免广告", "未解锁", "免开屏/插屏", "全部免除"),
        listOf("清晰度", "720P", "1080P", "4K"),
        listOf("专属路线", "未解锁", "已解锁", "已解锁"),
        listOf("高速下载", "500KB/s", "3.5MB/s", "不限速")
    )
    val dividerColor = Color(0xFFF0F0F2)
    val tierTextColor = when (currentTier) {
        MemberTier.NONE -> Color(0xFF3A3A3C)
        MemberTier.VIP -> Color(0xFFB08D2E)
        MemberTier.SVIP -> Color(0xFF9932CC)
    }

    fun isCurrentColumn(index: Int): Boolean =
        (index == 1 && currentTier == MemberTier.NONE) ||
            (index == 2 && currentTier == MemberTier.VIP) ||
            (index == 3 && currentTier == MemberTier.SVIP)

    AppCard(
        modifier = Modifier.fillMaxWidth(),
        color = Color.White,
        cornerRadius = 5.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp)
        ) {
            // ---- 表头 ----
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .padding(horizontal = 10.dp)
            ) {
                columns.forEachIndexed { i, name ->
                    Box(
                        modifier = Modifier.weight(weights[i]),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = name,
                                fontSize = 12.sp,
                                fontWeight = if (isCurrentColumn(i)) FontWeight.Bold else FontWeight.Medium,
                                color = when {
                                    i == 0 -> Color(0xFF1C1C1E)
                                    isCurrentColumn(i) -> tierTextColor
                                    else -> Color(0xFF8E8E93)
                                },
                                textAlign = TextAlign.Center,
                                maxLines = 1
                            )
                            if (isCurrentColumn(i)) {
                                Spacer(Modifier.height(4.dp))
                                Box(
                                    modifier = Modifier
                                        .width(16.dp)
                                        .height(2.5.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(tierTextColor)
                                )
                            }
                        }
                    }
                }
            }

            // ---- 数据行 ----
            rows.forEachIndexed { rowIndex, cells ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp)
                        .height(0.5.dp)
                        .background(dividerColor)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    cells.forEachIndexed { i, value ->
                        Box(
                            modifier = Modifier.weight(weights[i]),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = value,
                                fontSize = 11.5.sp,
                                lineHeight = 14.sp,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                fontWeight = if (isCurrentColumn(i)) FontWeight.SemiBold else FontWeight.Normal,
                                color = when {
                                    i == 0 -> Color(0xFF1C1C1E)
                                    value == "未解锁" -> Color(0xFFB8B8BD)
                                    isCurrentColumn(i) -> tierTextColor
                                    else -> Color(0xFF6E6E73)
                                }
                            )
                        }
                    }
                }
                // 最后一行不画分隔线
            }
        }
    }
}

// 选择 VIP / SVIP 档位弹窗：选完后看激励视频（VIP 1 个 / SVIP 2 个），
// 全部完整看完发放对应档位 30 天会员；已有有效会员时，时长叠加。
@Composable
private fun TierPickerDialog(
    onDismiss: () -> Unit,
    onPick: (MemberTier) -> Unit
) {
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        AppCard(
            modifier = Modifier.fillMaxWidth(),
            color = Color.White,
            cornerRadius = 5.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp)
            ) {
                Text(
                    text = "选择会员档位",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF1C1C1E)
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "VIP 看 1 个广告 / SVIP 看 2 个广告，看完立即生效 30 天",
                    fontSize = 12.sp,
                    color = Color(0xFF8E8E93)
                )
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TierOptionButton(
                        label = "VIP",
                        desc = "1080P · 专属路线",
                        bg = Color(0xFFB08D2E),
                        onClick = { onPick(MemberTier.VIP) },
                        modifier = Modifier.weight(1f)
                    )
                    TierOptionButton(
                        label = "SVIP",
                        desc = "4K · 不限速",
                        bg = Color(0xFF1A1610),
                        textColor = Color(0xFFE8C46A),
                        onClick = { onPick(MemberTier.SVIP) },
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(12.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(40.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onDismiss() },
                    contentAlignment = Alignment.Center
                ) {
                    Text("取消", fontSize = 14.sp, color = Color(0xFF8E8E93))
                }
            }
        }
    }
}

@Composable
private fun TierOptionButton(
    label: String,
    desc: String,
    bg: Color,
    textColor: Color = Color.White,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(5.dp))
            .background(bg)
            .clickable { onClick() }
            .padding(vertical = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = textColor)
            Spacer(Modifier.height(2.dp))
            Text(desc, fontSize = 11.sp, color = textColor.copy(alpha = 0.75f))
        }
    }
}