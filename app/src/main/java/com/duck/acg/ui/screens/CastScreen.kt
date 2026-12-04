package com.duck.acg.ui.screens

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.duck.acg.AppViewModel
import com.duck.acg.data.dlna.DlnaDevice
import com.duck.acg.data.dlna.SsdpDiscovery
import com.duck.acg.ui.AppRowCard
import com.duck.acg.ui.AppText
import com.duck.acg.ui.BackTopBar
import com.duck.acg.ui.EmptyState
import com.duck.acg.ui.pressScaleClickable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// 投屏入口蓝：用于设备图标底衬（保留品牌色，与设置项格子一致）。
private val CastAccentBlue = Color(0xFF0A84FF)

// 主操作黑：加载圈、主按钮、刷新图标统一用这个色。
// 用户要求「加载动画用黑色那个」。
private val CastInkBlack = Color(0xFF1C1C1E)

// 次级文字灰。
private val CastSubText = Color(0xFF8A8A8E)

// 页面态：待机（还没开始搜）/ 扫描中 / 有设备 / 没扫到 / 出错。
private sealed interface CastUiState {
    // 待机：刚进页面，等用户点「开始搜索」。
    // 之前一进页面就自动扫描，用户看不到任何操作入口，不知道能干什么。
    data object Idle : CastUiState
    // 扫描中，携带「已发现」的设备（边搜边显示）。
    // 总时长拉到 30 秒后，必须让用户看见进度，否则就是在干等。
    data class Scanning(val found: List<DlnaDevice> = emptyList()) : CastUiState
    data class Devices(val list: List<DlnaDevice>) : CastUiState
    data object Empty : CastUiState
    data class Error(val message: String) : CastUiState
}

// 视频投屏页（全屏）。
//
// ## 为什么是 DLNA
// 用户要求「保持同一 WiFi 的那种」投屏 —— 这正是 DLNA/UPnP 的工作方式：
// 手机与电视连同一个路由器，手机通过 SSDP 多播发现电视，再用 HTTP 把
// 视频流推给电视播。不经过云端，不耗流量，画质不二次压缩。
//
// ## 这一页做什么
// 只负责「选设备」。真正的播放控制（暂停/进度）在播放页顶栏的投屏按钮里，
// 因为那时用户已经知道自己在看什么、要投什么。
//
// ## 生命周期
// 进页面自动扫描一次；离开时取消扫描（SSDP 的 MulticastLock 会随之释放）。
// 扫描 3 秒是「设备一般 1 秒内应答」与「用户不愿干等」的折中。
@Composable
fun CastScreen(
    vm: AppViewModel,
    onBack: () -> Unit,
    // 把页内的"分层返回"注册给外层，供侧滑返回调用。
    // 投屏页的返回有层次：结果页/空态/出错 → 退回待机页；待机页 → 退出页面。
    // 侧滑必须走同一套语义，不能一刀切直接关页。
    //
    // 签名改成返回 Boolean：true = 已消化（只退了一层，页面还在），
    // false = 退无可退（外层可以真正关页）。页面内部**不再自己注册
    // BackHandler** —— 那会抢走预侧滑的进度事件，导致跟手动画失效。
    registerBackAction: ((() -> Boolean) -> Unit)? = null
) {
    val context = LocalContext.current
    // 扫描回调在 IO 线程触发，需要切主线程刷新 uiState；
    // onFound 不是 suspend，所以借一个 Composable 作用域来 launch。
    val scope = rememberCoroutineScope()

    var uiState by remember { mutableStateOf<CastUiState>(CastUiState.Idle) }
    // 每次点「开始搜索 / 重新扫描」自增，用来启动一次扫描
    var scanTick by remember { mutableStateOf(0) }

    // ── 进出场动画：撤掉本地手写滑动，改由外层 SwipeBackBox 统一驱动
    // （设置里开启「侧滑返回」后，从右缘左拖跟手返回）。这里只保留
    // 「返回键/顶栏返回」的关闭状态机，不再自己做位移。
    var leaving by remember { mutableStateOf(false) }

    fun close() {
        if (leaving) return
        leaving = true
    }

    // 返回键的统一入口。
    //
    // 之前不管是结果页还是待机页，点返回都直接退出整个投屏页 —— 用户从
    // 结果页点返回被弹回「我的」，感觉像被踢出去，而不是「退回上一层」。
    //
    // 现在按层次退：
    // 结果页 / 错误态 / 扫描中 → 回到待机页（不退出）
    // 没搜到设备（空态）       → 直接退出投屏页
    // 待机页                  → 真正退出投屏页
    //
    // 空态直接退出是用户要求：之前空态侧滑/返回也会先跳回待机页，
    // 表现为"没有搜到设备时，页面莫名其妙回到开始搜索页"（用户当 bug 报）。
    // 空态想再扫，页面中间本来就有「重新扫描」按钮。
    fun layeredBack(): Boolean {
        return when (uiState) {
            is CastUiState.Empty -> false
            is CastUiState.Idle -> false
            else -> {
                // 回到待机态；顺手把扫描计数复位，避免残留状态影响下次进入
                uiState = CastUiState.Idle
                true
            }
        }
    }

    // 关闭：顶栏返回 / 返回键直接回调——位移动画由外层 SwipeBackBox 负责。
    LaunchedEffect(leaving) {
        if (leaving) onBack()
    }

    // 把分层返回注册给外层。
    // 注意：这里不能再用 BackHandler —— 页面内部的 BackHandler 注册得比
    // 外层 SwipeBackBox 的 PredictiveBackHandler 更晚，会抢走预侧滑的进度事件，
    // 结果就是"投屏页预侧滑没有跟手效果"。改由外层统一调度：手势结束时外层
    // 先调这里的分层返回，返回 false 时外层才真正关页。
    LaunchedEffect(registerBackAction) {
        registerBackAction?.invoke { layeredBack() }
    }

    // ── 扫描 ──
    // 改成「用户点了才开始」：scanTick 为 0（初始值）时不触发，
    // 页面停在 Idle 待机态，把「开始搜索」按钮交给用户。
    LaunchedEffect(scanTick) {
        if (scanTick == 0) return@LaunchedEffect
        uiState = CastUiState.Scanning()
        // 30 秒硬保证：不管底层扫描因任何原因提前返回（如 socket
        // 创建失败、蜂窝网络下多播不可达、异常被吞等），界面都必须等满
        // 30 秒窗口才显示「无结果」。做法：外层循环负责总时长，
        // 每轮用剩余时间调 discoverStreaming；扫到设备立即结束。
        val scanDeadline = System.currentTimeMillis() + 30_000L
        // 边扫边推：设备一解析出来就上屏，用户能看见"确实在搜"。
        // onFound 是普通回调（非 suspend），所以用 Composable 作用域切主线程。
        val live = java.util.Collections.synchronizedList(mutableListOf<DlnaDevice>())
        val found = runCatching {
            var result: List<DlnaDevice> = emptyList()
            while (isActive) {
                val remain = scanDeadline - System.currentTimeMillis()
                if (remain <= 2_000L) break
                val round = SsdpDiscovery.discoverStreaming(context, timeoutMs = remain) { dev ->
                    live += dev
                    val snapshot = live.sortedBy { it.friendlyName }
                    scope.launch(Dispatchers.Main) {
                        uiState = CastUiState.Scanning(snapshot)
                    }
                }
                if (round.isNotEmpty()) {
                    result = round
                    break
                }
            }
            result
        }.getOrElse {
            // CancellationException 必须重抛：runCatching 会吞掉协程取消，
            // 若不处理，用户在扫描中按返回回到待机页后，旧扫描协程仍会
            // 继续执行并在末尾把页面顶成「没有找到设备」空态（莫名跳变）。
            if (it is kotlinx.coroutines.CancellationException) throw it
            emptyList()
        }

        // 距 30 秒窗口结束不足的部分补齐：保证"无结果"只在等满 30 秒后出现
        val remainWait = scanDeadline - System.currentTimeMillis()
        if (found.isEmpty() && remainWait > 0) delay(remainWait)

        // 协程已被取消（用户中途返回复位了 scanTick）：不再改写界面状态
        if (!isActive) return@LaunchedEffect

        uiState = when {
            found.isNotEmpty() -> CastUiState.Devices(found)
            else -> CastUiState.Empty
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.White)
            .windowInsetsPadding(WindowInsets.statusBars)
    ) {
        BackTopBar(
            title = "视频投屏",
            onBack = { if (!layeredBack()) close() },
            background = Color.White
        )

        Box(modifier = Modifier.fillMaxSize()) {
            when (val s = uiState) {
                is CastUiState.Idle -> IdleView(onStart = { scanTick++ })
                is CastUiState.Scanning -> ScanningView(
                    found = s.found,
                    onPick = { device ->
                        // 扫描过程中也能直接选：已经扫到的设备没必要再等满 30 秒。
                        // 走和 DeviceList 完全一样的确认口径，避免两处行为不一致。
                        vm.showMessage("已选择「${device.friendlyName}」，请在播放页点投屏按钮开始")
                        close()
                    }
                )
                is CastUiState.Devices -> DeviceList(
                    devices = s.list,
                    onPick = { device ->
                        // 投屏页只选设备，不选片源。
                        // 之所以这样做：投屏页是从「设置」进来的，此刻没有正在播放的视频；
                        // 用户选完设备后会去播放页点投屏按钮，由那里带着片源发起。
                        vm.showMessage("已选择「${device.friendlyName}」，请在播放页点投屏按钮开始")
                        close()
                    }
                )
                is CastUiState.Empty -> EmptyView(onRetry = { scanTick++ })
                is CastUiState.Error -> ErrorView(s.message, onRetry = { scanTick++ })
            }
        }
    }
}

// 待机：还没开始搜索

// 待机态。
//
// 之前一进页面就自动扫描，用户看不到任何按钮，也不知道这页能干什么。
// 现在改成：先讲清楚投屏是怎么回事（两步说明），底部一个「开始搜索」大按钮，
// 由用户主动触发扫描。
@Composable
private fun IdleView(onStart: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 28.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // 上下各留一份对称弹性空白 —— 整块内容（图标/标题/说明/按钮）
        // 垂直居中。上一版只留了顶部一份，内容全被压到下半屏、按钮贴底。
        Spacer(Modifier.weight(1f))

        // 顶部图标：蓝底圆角方块 + 投屏图标
        Box(
            modifier = Modifier
                .size(76.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(CastAccentBlue.copy(alpha = 0.1f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = CastScreenIcon,
                contentDescription = null,
                tint = CastAccentBlue,
                modifier = Modifier.size(40.dp)
            )
        }

        Spacer(Modifier.height(22.dp))

        AppText(
            text = "投屏到电视",
            size = 19f,
            weight = FontWeight.SemiBold,
            color = CastInkBlack,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(8.dp))
        AppText(
            text = "搜到设备后可把手机上正在播放的视频\n投到电视大屏上观看",
            size = 13.5f,
            color = CastSubText,
            textAlign = TextAlign.Center
        )

        Spacer(Modifier.height(26.dp))

        // 三步说明
        StepRow(index = "1", text = "手机与电视连接同一个 WiFi")
        Spacer(Modifier.height(12.dp))
        StepRow(index = "2", text = "点下方按钮，自动搜索可投屏设备")
        Spacer(Modifier.height(12.dp))
        StepRow(index = "3", text = "在播放页点投屏按钮，选择设备开始播放")

        Spacer(Modifier.height(36.dp))

        // 主操作：开始搜索
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(CastInkBlack)
                .pressScaleClickable(onClick = onStart),
            contentAlignment = Alignment.Center
        ) {
            AppText(
                text = "开始搜索设备",
                size = 15f,
                weight = FontWeight.Medium,
                color = Color.White
            )
        }

        // 与顶部对称的弹性空白：内容块整体垂直居中
        Spacer(Modifier.weight(1f))
    }
}

// 说明条目的序号圆点 + 文字。
@Composable
private fun StepRow(index: String, text: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(RoundedCornerShape(50))
                .background(CastInkBlack),
            contentAlignment = Alignment.Center
        ) {
            AppText(
                text = index,
                size = 12f,
                weight = FontWeight.SemiBold,
                color = Color.White,
                textAlign = TextAlign.Center
            )
        }
        Spacer(Modifier.width(10.dp))
        AppText(
            text = text,
            size = 13.5f,
            color = CastSubText
        )
    }
}

// 扫描中

// 扫描中。
//
// 30 秒等待窗口内：头部保持原来的黑圈 + 原来那两行字（用户要求恢复原样，
// 不要"已搜索 Ns / 30s"计时）；下方是实时冒出来的设备列表，
// 每发现一台立刻上屏、可直接点选 —— 让用户看见"确实在搜"。
// 还没扫到设备时，整块内容垂直居中并略微下移
// （上一版被压在顶栏下面，用户圈出来要求居中、靠下）。
@Composable
private fun ScanningView(
    found: List<DlnaDevice> = emptyList(),
    onPick: (DlnaDevice) -> Unit = {}
) {
    if (found.isEmpty()) {
        // 还没扫到：内容垂直居中 + 下移 56dp（用户要求"居中，下面点"）
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(top = 56.dp)
            ) {
                // 加载圈改黑色（原来是投屏蓝）
                CircularProgressIndicator(
                    color = CastInkBlack,
                    strokeWidth = 2.5.dp,
                    modifier = Modifier.size(34.dp)
                )
                Spacer(Modifier.height(16.dp))
                AppText(
                    text = "正在搜索同一 WiFi 下的设备…",
                    size = 14f,
                    color = CastSubText,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(6.dp))
                AppText(
                    text = "请确保电视已开机并与手机连接同一网络",
                    size = 12.5f,
                    color = CastSubText.copy(alpha = 0.7f),
                    textAlign = TextAlign.Center
                )
            }
        }
    } else {
        // 已扫到设备：头部收成一条压在列表上方，列表实时增长、可点选
        Column(
            modifier = Modifier.fillMaxSize()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 14.dp, bottom = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                CircularProgressIndicator(
                    color = CastInkBlack,
                    strokeWidth = 2.5.dp,
                    modifier = Modifier.size(26.dp)
                )
                Spacer(Modifier.height(10.dp))
                AppText(
                    text = "正在搜索同一 WiFi 下的设备…",
                    size = 14f,
                    color = CastSubText,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(6.dp))
                AppText(
                    text = "已找到 ${found.size} 台，可直接点选",
                    size = 12.5f,
                    color = CastSubText.copy(alpha = 0.7f),
                    textAlign = TextAlign.Center
                )
            }
            Spacer(Modifier.height(14.dp))
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(found, key = { it.id }) { device ->
                    DeviceRow(device = device) { onPick(device) }
                }
            }
        }
    }
}

// 设备列表

@Composable
private fun DeviceList(devices: List<DlnaDevice>, onPick: (DlnaDevice) -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp, end = 16.dp, top = 12.dp, bottom = 32.dp
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            AppText(
                text = "共发现 ${devices.size} 台设备",
                size = 13f,
                weight = FontWeight.Medium,
                color = CastSubText,
                modifier = Modifier.padding(bottom = 2.dp)
            )
        }
        items(devices, key = { it.id }) { device ->
            DeviceRow(device = device) { onPick(device) }
        }
    }
}

@Composable
private fun DeviceRow(device: DlnaDevice, onClick: () -> Unit) {
    AppRowCard(
        modifier = Modifier
            .fillMaxWidth()
            .pressScaleClickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 左：蓝色投屏图标，带一层淡蓝底
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(CastAccentBlue.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = CastScreenIcon,
                    contentDescription = null,
                    tint = CastAccentBlue,
                    modifier = Modifier.size(22.dp)
                )
            }

            Spacer(Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                AppText(
                    text = device.friendlyName,
                    size = 15f,
                    weight = FontWeight.Medium,
                    maxLines = 1
                )
                val sub = device.subtitle
                if (sub.isNotBlank()) {
                    Spacer(Modifier.height(3.dp))
                    AppText(
                        text = sub,
                        size = 12f,
                        color = CastSubText,
                        maxLines = 1
                    )
                }
            }

            Spacer(Modifier.width(8.dp))

            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

// 空态 / 错误态

@Composable
private fun EmptyView(onRetry: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp, vertical = 80.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        EmptyState(
            icon = CastScreenIcon,
            title = "没有找到可投屏的设备",
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(20.dp))
        AppText(
            text = "排查一下：\n· 电视是否支持 DLNA / 投屏（多数安卓电视自带）\n· 手机与电视是否连的同一个 WiFi\n· 路由器是否开启了「AP 隔离」（开启了设备之间会互相看不见）",
            size = 12.5f,
            color = CastSubText,
            textAlign = TextAlign.Start
        )
        Spacer(Modifier.height(24.dp))
        CastActionButton(text = "重新扫描", onClick = onRetry)
    }
}

@Composable
private fun ErrorView(message: String, onRetry: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp, vertical = 80.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        EmptyState(
            icon = CastScreenIcon,
            title = message,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(24.dp))
        CastActionButton(text = "重新扫描", onClick = onRetry)
    }
}

// 方角黑底按钮：与待机页的「开始搜索设备」同一视觉（5dp 圆角 + 黑色）。
@Composable
private fun CastActionButton(text: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(5.dp))
            .background(CastInkBlack)
            .pressScaleClickable(onClick = onClick)
            .padding(horizontal = 28.dp, vertical = 11.dp),
        contentAlignment = Alignment.Center
    ) {
        AppText(
            text = text,
            size = 14f,
            weight = FontWeight.Medium,
            color = Color.White
        )
    }
}
