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
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.duck.acg.data.InviteApi
import com.duck.acg.data.InviteStore
import kotlinx.coroutines.launch
import com.duck.acg.ui.AppCard
import com.duck.acg.ui.AppTextField
import com.duck.acg.ui.BackTopBar
import com.duck.acg.ui.SectionLabel

// 邀请好友页。
//
// - 顶部展示本机专属 6 位邀请码（大写字母+数字），可「复制邀请码」也可「复制链接」；
// - 中部可填写好友邀请码，验证通过即本人 +200 积分（每码仅一次、不能填自己）；
// - 底部「邀请记录」列出已成功邀请的明细（邀请码 / 时间 / 奖励）。
private val InvitePageGray = Color(0xFFF5F5F7)

@Composable
fun InviteScreen(vm: com.duck.acg.AppViewModel, onBack: () -> Unit) {
    val version = InviteStore.stateVersion.value
    val myCode = remember { InviteStore.myCode() }
    val link = remember { InviteStore.inviteLink() }
    val records = remember(version) { InviteStore.records() }

    val clipboardManager = LocalClipboardManager.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var codeInput by remember { mutableStateOf("") }

    // 从服务器拉取本人邀请码的真实有效邀请数 + 邀请人累计积分；
    // 有新积分则自动发放到本机余额（delta 发放，避免重复）。
    var serverStats by remember { mutableStateOf<InviteApi.InviteStats?>(null) }
    LaunchedEffect(Unit) {
        InviteApi.stats(myCode)?.let { st ->
            serverStats = st
            val got = InviteStore.claimInviterPoints(st.points)
            if (got > 0) vm.showMessage("好友成功注册，你获得 $got 积分")
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(InvitePageGray)
            .windowInsetsPadding(WindowInsets.statusBars)
    ) {
        // 删除顶部白色横条（用户要求）：
        // 页面底色是浅灰，顶栏若仍是白底，灰页顶部就会横着一条突兀的白条。
        // 这里让顶栏跟随页面底色，白条消失，只留标题与「返回」。
        BackTopBar(title = "邀请好友", onBack = onBack, background = InvitePageGray)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
        ) {
            Spacer(Modifier.height(14.dp))

            // 我的专属邀请码（金渐变卡）
            Box(
                modifier = Modifier
                    // 圆角与「推荐」按钮一致（5dp）
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(5.dp))
                    .background(
                        brush = Brush.linearGradient(
                            colors = listOf(Color(0xFF2B2110), Color(0xFF1A1408))
                        )
                    )
                    .border(1.dp, Color(0x55D4AF37), RoundedCornerShape(5.dp))
                    .padding(horizontal = 18.dp, vertical = 18.dp)
            ) {
                Column {
                    Text(
                        "我的专属邀请码",
                        fontSize = 13.sp,
                        color = Color(0xFFE8C46A)
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = myCode,
                        fontSize = 34.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        letterSpacing = 4.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(16.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // 复制邀请码
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp)
                                .clip(RoundedCornerShape(5.dp))
                                .background(Color.White)
                                .clickable {
                                    clipboardManager.setText(AnnotatedString(myCode))
                                    vm.showMessage("邀请码已复制：$myCode")
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Rounded.ContentCopy,
                                    contentDescription = null,
                                    tint = Color(0xFF1C1C1E),
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    "复制邀请码",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF1C1C1E)
                                )
                            }
                        }
                        // 复制链接
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp)
                                .clip(RoundedCornerShape(5.dp))
                                .background(Color.White)
                                .clickable {
                                    clipboardManager.setText(AnnotatedString(link))
                                    vm.showMessage("邀请链接已复制")
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Rounded.Link,
                                    contentDescription = null,
                                    tint = Color(0xFF1C1C1E),
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    "复制链接",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF1C1C1E)
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(18.dp))

            // 填写好友邀请码
            AppCard(
                modifier = Modifier.fillMaxWidth(),
                color = Color.White,
                // 圆角与「推荐」按钮一致（5dp）
                cornerRadius = 5.dp
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        "填写好友邀请码",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF1C1C1E)
                    )
                    Spacer(Modifier.height(12.dp))
                    AppTextField(
                        value = codeInput,
                        onValueChange = { codeInput = it.uppercase() },
                        label = "输入 6 位邀请码",
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(12.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(
                                Brush.linearGradient(
                                    listOf(Color(0xFF1C1C1E), Color(0xFF3A3A3C))
                                )
                            )
                            .clickable {
                                // 无网络时邀请不可用，给出明确提示
                                if (!vm.netState.value.online) {
                                    vm.showMessage("无互联网连接")
                                    return@clickable
                                }
                                when (InviteStore.fillCode(codeInput)) {
                                    0 -> {
                                        vm.showMessage("邀请成功，获得 ${InviteStore.rewardPerInvite()} 积分")
                                        // 上报服务器给邀请人注册记账（count+1、邀请人积分+200）
                                        val inv = codeInput.uppercase()
                                        scope.launch {
                                            InviteApi.register(myCode, inv)
                                            InviteApi.stats(myCode)?.let { serverStats = it }
                                        }
                                    }
                                    1 -> vm.showMessage("请输入邀请码")
                                    2 -> vm.showMessage("邀请码错误")
                                    3 -> vm.showMessage("不能填写自己的邀请码")
                                    4 -> vm.showMessage("该邀请码已使用过")
                                }
                                codeInput = ""
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "立即邀请",
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "每成功邀请一位好友得 ${InviteStore.rewardPerInvite()} 积分，同一邀请码仅可领取一次。",
                        fontSize = 12.sp,
                        color = Color(0xFF8E8E93)
                    )
                }
            }

            Spacer(Modifier.height(20.dp))

            // 邀请记录
            SectionLabel("已邀请(${serverStats?.count ?: 0})人")
            AppCard(
                modifier = Modifier.fillMaxWidth(),
                color = Color.White,
                // 圆角与「推荐」按钮一致（5dp）
                cornerRadius = 5.dp
            ) {
                if (records.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 28.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "还没有邀请记录，快去邀请好友吧～",
                            fontSize = 13.sp,
                            color = Color(0xFF8E8E93)
                        )
                    }
                } else {
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                        records.forEachIndexed { idx, rec ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        rec.code,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF1C1C1E),
                                        letterSpacing = 2.sp
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        InviteStore.formatTime(rec.time),
                                        fontSize = 12.sp,
                                        color = Color(0xFF8E8E93)
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = Color(0xFF34C759),
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        "+${rec.reward}",
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF34C759)
                                    )
                                }
                            }
                            if (idx < records.lastIndex) {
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
            }

            Spacer(Modifier.height(24.dp))
            // 顺带提示邀请人累计获得积分
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "你通过邀请获得积分：${serverStats?.points ?: 0}",
                    fontSize = 12.sp,
                    color = Color(0xFF8E8E93)
                )
            }

            Spacer(Modifier.height(20.dp))
        }
    }
}
