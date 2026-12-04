package com.duck.acg

import android.Manifest
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.material3.LocalTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.duck.acg.data.InviteApi
import com.duck.acg.data.MemberShip
import com.duck.acg.data.InviteStore
import com.duck.acg.data.PointStore
import com.duck.acg.data.NoticeApi
import com.duck.acg.data.PushApi
import com.duck.acg.data.UpdateApi
import com.duck.acg.player.PlaybackHub
import com.duck.acg.data.PlaybackSettingsStore
import com.duck.acg.ui.AppDialog
import com.duck.acg.ui.DialogPopupShell
import com.duck.acg.ui.AppRoot
import com.duck.acg.ui.pressScaleClickable
import com.duck.acg.ui.theme.ResourceHubTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    companion object {
        // 静态快捷方式传进来的动作 id，见 res/xml/shortcuts.xml。
        const val EXTRA_SHORTCUT = "com.duck.acg.SHORTCUT"

        // 公告/更新轮询间隔：10 秒 → 5 分钟。
        // 一次轮询会同时请求两个后端（getAggregated），10 秒间隔下单台设备
        // 前台 1 小时就是 720 个请求，是 KV 免费额度被打满的主因。
        // 公告/更新属于「准实时」信息，5 分钟延迟用户完全无感，
        // 但 KV 消耗降到约 3%。需要立即收到公告时，重开 App 会立刻拉取一次。
        private const val POLL_INTERVAL_MS = 5 * 60 * 1000L
    }

    // 持有 VM 引用，供 onNewIntent 投递快捷方式动作。
    private var viewModelRef: AppViewModel? = null

    // 待展示公告（后台发送 → APP 打开弹出）；null = 无待弹公告
    private val pendingNotice = MutableStateFlow<NoticeApi.Notice?>(null)

    // 待展示的更新推送；null = 无更新
    private val pendingUpdate = MutableStateFlow<UpdateApi.UpdateInfo?>(null)

    // 下载进度：-1 = 未在下载；0-100 = 下载中（进度弹窗不可关闭）
    private val downloadProgress = MutableStateFlow(-1)

    // 等待「安装未知应用」权限授予后继续的更新意图；
    // 非 null 时表示用户已点「更新」但因无权限跳转设置页，返回后需重新弹窗或继续下载。
    private var updateResumeInfo: UpdateApi.UpdateInfo? = null

    // 前台标记：只有 App 在前台才做 10 秒推送轮询。
    // 弹窗本来就只有前台可见，后台/锁屏轮询纯烧 KV 配额（Cloudflare 已发 50% 告警），
    // 停掉后空闲时段零消耗，实时性不受任何影响。
    private val appVisible = java.util.concurrent.atomic.AtomicBoolean(false)

    override fun onStart() {
        super.onStart()
        appVisible.set(true)
    }

    override fun onStop() {
        super.onStop()
        appVisible.set(false)
    }

    // 用户按 Home / 切出 App：如果 AnimePlayScreen 里的预览播放器正在播放，
    // 自动进入系统画中画小窗（[PlaybackHub.enterPip] 内部判断 isPlaying，
    // 没在播时什么也不做，不影响原有返回行为）。
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        // 只有用户在设置里开了「自动进入画动画」才进小窗；默认关闭时保持原状。
        if (PlaybackSettingsStore.current(this).autoPip) {
            PlaybackHub.enterPip(this)
        }
    }

    // 小窗状态同步给 Compose：AnimePlayScreen 据此只渲染视频画面。
    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        PlaybackHub.pipMode.value = isInPictureInPictureMode
    }

    override fun onResume() {
        super.onResume()
        // 从「安装未知应用」设置页返回：仍有待继续的更新时，
        // 权限已授予 → 直接继续下载；仍未授权 → 重新弹出更新窗，绝不悄无声息关掉。
        if (updateResumeInfo != null) {
            val info = updateResumeInfo!!
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O ||
                packageManager.canRequestPackageInstalls()
            ) {
                startUpdate(info)
            } else {
                pendingUpdate.value = info
            }
        }
    }

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            // 授权结果不需要额外处理；未授权时前台通知与完成通知由系统静默降级
        }

    // 首次启动（= 注册账号）：读取剪贴板里的邀请码（点链接时落地页已自动复制），
    // 向服务器注册本机账号并把邀请人一并记账（邀请人 count+1、积分+200）；
    // 若剪贴板里的确是他人邀请码，则自动 fillCode（本人 +200）。
    // 用 SharedPreferences 标记只跑一次，避免重复。
    private fun runInviteAutoAttribution(ctx: android.content.Context) {
        val flag = ctx.getSharedPreferences("rh_invite_attr", android.content.Context.MODE_PRIVATE)
        if (flag.getBoolean("done", false)) return
        flag.edit().putBoolean("done", true).apply()
        val myCode = InviteStore.myCode()
        val clip = readClipboardInviteCode(ctx)
        val usedRaw = ctx.getSharedPreferences("rh_invite", android.content.Context.MODE_PRIVATE)
            .getString("used_codes", "") ?: ""
        val inviter = if (clip != null && clip != myCode &&
            !usedRaw.split(",").map { it.trim() }.contains(clip)
        ) clip else null
        // 首次启动即注册账号（绑定本机邀请码）；若来自邀请链接则一并给邀请人计分
        InviteApi.register(myCode, inviter)
        if (inviter != null) {
            val r = InviteStore.fillCode(inviter)
            if (r == 0) {
                val c = inviter
                Handler(Looper.getMainLooper()).post {
                    viewModelRef?.showMessage("已自动识别邀请码 $c，获得 ${InviteStore.rewardPerInvite()} 积分")
                }
            }
        }
    }

    // 从系统剪贴板提取 6 位邀请码：支持纯码或 /i/CODE 链接；非 6 位纯码则忽略，避免误匹配。
    private fun readClipboardInviteCode(ctx: android.content.Context): String? = runCatching {
        val cm = ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? ClipboardManager
            ?: return@runCatching null
        val text = cm.primaryClip?.getItemAt(0)?.text?.toString()?.trim()?.uppercase()
            ?: return@runCatching null
        if (text.length == 6 && text.all { it in 'A'..'Z' || it in '0'..'9' }) return@runCatching text
        val m = Regex("/I/([A-Z0-9]{6})").find(text) ?: return@runCatching null
        m.groupValues[1]
    }.getOrNull()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestNotificationPermissionIfNeeded()
        // 崩溃日志落盘：闪退时把堆栈写到
        // Android/data/com.duck.acg/files/crash.log，方便定位
        com.duck.acg.player.CrashLogger.install(applicationContext)
        // 会员状态启动校验（异步，不阻塞 UI）
        CoroutineScope(Dispatchers.IO).launch {
            MemberShip.init(applicationContext)
        }
        // Nivii（ZEY4K / ZEY4K2）启动即预热：中转 TLS 握手 + token 在
        // 首页浏览期间就完成，用户点进播放页不再多吃两个 HTTPS 往返。
        if (com.duck.acg.data.PrivacyConsent.isAgreed(applicationContext)) {
            com.duck.acg.data.kazumi.NiviiClient.warmUp()
        }
        // 积分 / 成长值 / 签到本地存储
        PointStore.init(applicationContext)
        // 广告 SDK 已全部移除，不再初始化（省掉启动时的广告网络请求）
        // 邀请好友本地存储（邀请码 / 记录 / 已用集合）
        InviteStore.init(applicationContext)
        // 首次启动：尝试从剪贴板自动识别邀请码（同设备 点链接→安装→打开 场景），
        // 命中则自动填码 +200 并上报服务器给邀请人加分；仅执行一次。
        CoroutineScope(Dispatchers.IO).launch { runInviteAutoAttribution(applicationContext) }

        // 公告秒弹 + 常驻轮询：公告与更新都是「准实时」推送，
        // APP 前台运行中后台一发就能收到弹窗，不用重新打开。
        // 轮询改走 GET /sync 聚合接口（1 次 KV 读），且退到后台/锁屏即停止轮询。
        // 间隔 10 秒 → 5 分钟（POLL_INTERVAL_MS）。
        // 原因：App 走 getAggregated 会同时请求两个后端，一次轮询 = 2 个 HTTP 请求；
        // 10 秒间隔下单台设备前台 1 小时就要 720 个请求，是 Cloudflare 免费版
        // KV 每日 1000 次额度被打满的头号原因（xyt 账户已收到 50% 告警邮件）。
        // 降到 5 分钟后，同场景请求量降到 24 次/小时（约 3%）。
        // 配合后端 60 秒内存缓存，多数轮询直接命中缓存、0 次 KV 读。
        // 失败静默，绝不影响正常使用。
        CoroutineScope(Dispatchers.IO).launch {
            NoticeApi.resolvePending(applicationContext) { n -> pendingNotice.value = n }
            checkUpdateOnce()
            while (true) {
                delay(POLL_INTERVAL_MS)
                if (!appVisible.get()) continue // 后台/锁屏不轮询，省 KV 配额
                runCatching {
                    PushApi.poll(
                        applicationContext,
                        currentCode = currentVersionCode(),
                        onNotice = { n -> pendingNotice.value = n },
                        onUpdate = { u ->
                            if (u.code > currentVersionCode() && (u.force || u.code != dismissedCode())) {
                                pendingUpdate.value = u
                            }
                        }
                    )
                }
            }
        }
        setContent {
            val vm: AppViewModel = viewModel()
            viewModelRef = vm
            val settings by vm.settings.collectAsStateWithLifecycle()
            ResourceHubTheme(
                themeStyle = settings.theme,
                fontSize = settings.fontSize,
                dialogBlur = settings.dialogBlur,
                dialogStyle = settings.dialogStyle,
                accentColor = settings.accentColor,
                // 导航栏样式（默认白色卡片 / 悬浮底栏）
                navStyle = settings.navStyle
            ) {
                // ===== 开屏动画：图标弹性缩放 + 文字逐行浮入，1.5 秒后淡出 =====
                var splashVisible by remember { mutableStateOf(true) }
                var splashExit by remember { mutableStateOf(false) }
                LaunchedEffect(Unit) {
                    delay(1500)
                    splashExit = true
                    delay(400)
                    splashVisible = false
                }
                if (splashVisible) {
                    DuckSplashScreen(exiting = splashExit)
                } else {
                AppRoot(vm)
                // =====推送更新：更新窗（右下角第一「关闭」第二「更新」）+ 不可关闭的下载进度窗 =====
                val update by pendingUpdate.collectAsStateWithLifecycle()
                val progress by downloadProgress.collectAsStateWithLifecycle()
                // 公告弹窗（更新流程进行中时让位，结束后再弹）
                val updateBlocking = update != null || progress >= 0
                val notice by pendingNotice.collectAsStateWithLifecycle()
                if (!updateBlocking) {
                    notice?.let { n ->
                        AppDialog(
                            // 只能点「知道了」关闭：点外部/返回键一律不响应
                            onDismissRequest = { },
                            cancelable = false,
                            title = "公告",
                            confirmLabel = "知道了",
                            // 公告弹窗左右更宽：留白收紧到 6dp，贴近屏幕两边
                            horizontalPadding = 6.dp,
                            onConfirm = {
                                NoticeApi.markShown(applicationContext, n.id)
                                pendingNotice.value = null
                            }
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    // 固定高度：内容再多弹窗也不会继续纵向拉长，超出部分内部滚动
                                    .height(200.dp)
                                    .verticalScroll(rememberScrollState())
                            ) {
                                Text(text = n.content, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
                update?.let { info ->
                    // 强制更新：只能点「下载更新」，点外部/返回键纹丝不动；
                    // 普通更新：可点「暂不更新」或点外部关闭。
                    val dismissIt: () -> Unit = {
                        updateResumeInfo = null
                        markDismissed(info.code)
                        pendingUpdate.value = null
                    }
                    UpdateAvailableDialog(
                        info = info,
                        currentName = currentVersionName(),
                        onDismiss = dismissIt,
                        onUpdate = {
                            if (!info.force) markDismissed(info.code)
                            startUpdate(info)
                        }
                    )
                }
                if (progress >= 0) {
                    // 下载进度弹窗：与其余弹窗统一走 DialogPopupShell
                    // （Popup + Compose 帧时钟驱动动画，不再依赖平台窗口动画）；
                    // onDismissRequest 空实现 + cancelable=false → 点外部/返回键
                    // 都关不掉，直到下载结束。
                    DialogPopupShell(
                        onDismissRequest = { },
                        cancelable = false,
                    ) { cardModifier, _ ->
                        Surface(
                            shape = RoundedCornerShape(5.dp),
                            color = Color.White,
                            modifier = cardModifier
                                .fillMaxWidth()
                                .padding(horizontal = 40.dp)
                                // 内容点击不穿透到遮罩
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = {},
                                )
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(20.dp)
                            ) {
                                Text(
                                    "正在下载更新 $progress%",
                                    color = Color(0xFF1C1C1E),
                                    // 等宽数字（tnum）：百分比跳动时数字宽度不变，不左右抖动
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontFeatureSettings = "tnum"
                                    )
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                                LinearProgressIndicator(
                                    progress = { progress / 100f },
                                    modifier = Modifier.fillMaxWidth().height(6.dp),
                                    color = Color(0xFF1C1C1E),
                                    trackColor = Color(0xFFEFF1F4)
                                )
                                Text(
                                    text = "$progress% · 下载完成后将提示安装",
                                    color = Color(0xFF8A8A8E),
                                    // 等宽数字（tnum）：百分比跳动时数字宽度不变，不左右抖动
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontFeatureSettings = "tnum"
                                    ),
                                    modifier = Modifier.padding(top = 10.dp)
                                )
                            }
                        }
                    }
                }
                // 下载完成：root 静默安装；非 root 直接跳系统内置安装器（不再弹 App 内确认窗）。
                } // 开屏动画结束
            }
        }
        // 开屏广告（静态图片）已移除：只保留上面的开屏动画，不再有第二个开屏。
        // 会员状态仍在其他位置按需读取。
        // 冷启动：从启动 Intent 里读快捷方式动作 / 分享文本
        handleShortcutIntent(intent)
        handleSharedIntent(intent)
    }

    // 热启动：App 已在后台时点快捷方式，系统不会重建 Activity，
    // 而是走 onNewIntent。必须在这里再处理一次，否则第二次点快捷方式没反应。
    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleShortcutIntent(intent)
        handleSharedIntent(intent)
    }

    // 当前 App 的 versionCode。
    private fun currentVersionCode(): Long = runCatching {
        val pi = applicationContext.packageManager.getPackageInfo(applicationContext.packageName, 0)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) pi.longVersionCode
        else @Suppress("DEPRECATION") pi.versionCode.toLong()
    }.getOrDefault(0L)

    // 当前 App 的 versionName（如 3.5.1），更新弹窗的版本号展示用它（不显示 6 开头的 code）。
    private fun currentVersionName(): String = runCatching {
        applicationContext.packageManager.getPackageInfo(applicationContext.packageName, 0).versionName
            ?: "未知"
    }.getOrDefault("未知")

    // 用户点「关闭」忽略过的更新 code（同 code 不再骚扰；后台推更高 code 才再弹）。
    private fun dismissedCode(): Long =
        getSharedPreferences("rh_update", MODE_PRIVATE).getLong("dismissed_code", 0L)

    private fun markDismissed(code: Long) {
        getSharedPreferences("rh_update", MODE_PRIVATE).edit().putLong("dismissed_code", code).apply()
    }

    // 查一次更新：普通更新被忽略的 code 不再弹；强制更新永远弹。
    private suspend fun checkUpdateOnce() {
        val info = UpdateApi.check(currentVersionCode()) ?: return
        if (info.force || info.code != dismissedCode()) {
            pendingUpdate.value = info
        }
    }

    // 开始更新：先检查「安装未知应用」授权（API 26+ 必需），没有则引导去开；
    // 已授权 → 进度弹窗（不可关闭）流式下载 → 完成 / 失败都收起弹窗，成功直接跳安装器。
    private fun startUpdate(info: UpdateApi.UpdateInfo) {
        // root 设备走静默安装，不需要「安装未知应用」权限，直接放行。
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !packageManager.canRequestPackageInstalls() &&
            !com.duck.acg.data.RootInstall.available()
        ) {
            // 未授予「安装未知应用」权限：记住本次更新意图并跳转设置页，
            // 不关闭弹窗；返回 App 后 onResume 会重新弹出/继续，避免「去开权限后弹窗消失」。
            viewModelRef?.showMessage("请先允许「安装未知应用」，返回后自动继续")
            updateResumeInfo = info
            pendingUpdate.value = info
            runCatching {
                startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:$packageName")
                    )
                )
            }
            return
        }
        // 已授权：正式开始下载，收起更新弹窗（无论是普通还是强制更新都走到这里才关闭）
        updateResumeInfo = null
        pendingUpdate.value = null
        if (downloadProgress.value >= 0) return // 已在下载
        downloadProgress.value = 0
        CoroutineScope(Dispatchers.IO).launch {
            // 更新下载改走 VM 的 FastDownloader 多线程（后端 302 外链模式）；
            // 预检不到 302 后端时 VM 内部自动退回旧单线程实现
            val vm = viewModelRef
            val file = if (vm != null) {
                vm.downloadUpdateApk(info) { pct ->
                    downloadProgress.value = pct
                }
            } else {
                UpdateApi.downloadApk(applicationContext, info) { pct ->
                    downloadProgress.value = pct
                }
            }
            // 下载完成：root 直接静默装；非 root 直接跳系统内置安装器（不弹 App 内确认窗）
            val installFile = file
            kotlinx.coroutines.withContext(Dispatchers.Main) {
                downloadProgress.value = -1
                if (installFile != null) {
                    if (com.duck.acg.data.RootInstall.available()) {
                        UpdateApi.install(applicationContext, installFile) // 静默
                    } else {
                        UpdateApi.installBySystemInstaller(applicationContext, installFile)
                    }
                } else {
                    viewModelRef?.showMessage("下载失败，请稍后重试")
                }
            }
        }
    }

    private fun handleShortcutIntent(intent: android.content.Intent?) {
        val action = intent?.getStringExtra(EXTRA_SHORTCUT)?.takeIf { it.isNotBlank() } ?: return
        // 取出后立刻从 Intent 里移除，避免 Activity 重建时重复触发
        intent.removeExtra(EXTRA_SHORTCUT)
        viewModelRef?.pendingShortcut?.value = action
    }

    // 系统分享面板「分享到 ResourceHub」：提取文本交给 VM（同一条只处理一次）。
    private fun handleSharedIntent(intent: android.content.Intent?) {
        if (intent?.action != android.content.Intent.ACTION_SEND) return
        val text = intent.getStringExtra(android.content.Intent.EXTRA_TEXT) ?: return
        intent.removeExtra(android.content.Intent.EXTRA_TEXT)
        viewModelRef?.handleSharedText(text)
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}

// 开屏动画：图标弹性放大淡入，名称与标语自下向上浮入，整屏最后淡出。
// 纯 Compose 实现，不依赖任何外部资源，冷启动首帧即可见。
@androidx.compose.runtime.Composable
private fun DuckSplashScreen(exiting: Boolean) {
    val scale = remember { Animatable(0.72f) }
    val iconAlpha = remember { Animatable(0f) }
    val textProgress = remember { Animatable(0f) }
    val exitAlpha by animateFloatAsState(
        targetValue = if (exiting) 0f else 1f,
        animationSpec = tween(380, easing = FastOutSlowInEasing),
        label = "splashExit"
    )
    LaunchedEffect(Unit) {
        launch { iconAlpha.animateTo(1f, tween(340, easing = FastOutSlowInEasing)) }
        scale.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessLow))
        launch { textProgress.animateTo(1f, tween(640, easing = FastOutSlowInEasing)) }
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = exitAlpha }
            .background(Brush.verticalGradient(listOf(Color.White, Color(0xFFF5F6FA)))),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxWidth()
        ) {
            Image(
                painter = painterResource(id = R.mipmap.ic_launcher),
                contentDescription = null,
                modifier = Modifier
                    .size(92.dp)
                    .graphicsLayer {
                        scaleX = scale.value
                        scaleY = scale.value
                        alpha = iconAlpha.value
                    }
            )
            Spacer(modifier = Modifier.height(20.dp))
            val fadeTitle = ((textProgress.value - 0.05f) / 0.55f).coerceIn(0f, 1f)
            Text(
                text = "Duck 动漫",
                fontSize = 22.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFF1C1C1E),
                letterSpacing = (textProgress.value * 2f).sp,
                modifier = Modifier.graphicsLayer {
                    alpha = fadeTitle
                    translationY = (1f - fadeTitle) * 26f
                }
            )
            Spacer(modifier = Modifier.height(8.dp))
            val fadeSub = ((textProgress.value - 0.38f) / 0.62f).coerceIn(0f, 1f)
            Text(
                text = "海量国漫 · 追番日历",
                fontSize = 12.sp,
                color = Color(0xFF8A8A8E),
                letterSpacing = 1.sp,
                modifier = Modifier.graphicsLayer {
                    alpha = fadeSub
                    translationY = (1f - fadeSub) * 18f
                }
            )
        }
    }
}

// 「发现新版本」弹窗（自研布局）。
// 标题 + 副标题 → 版本区左右分栏（当前版本 / 最新版本，中间细分割线，无箭头）
// → 「更新内容」标题 + 更新说明 → 分割线 → 底部按钮：
//   普通更新：暂不更新（白底灰描边）+ 立即更新（黑底白字，带下载图标）；
//   强制更新：只保留「下载更新」（黑底白字，居中撑满）。
@androidx.compose.runtime.Composable
private fun UpdateAvailableDialog(
    info: UpdateApi.UpdateInfo,
    currentName: String,
    onDismiss: () -> Unit,
    onUpdate: () -> Unit
) {
    val cardShape = RoundedCornerShape(20.dp)
    DialogPopupShell(
        onDismissRequest = if (info.force) ({ }) else onDismiss,
        cancelable = !info.force,
        // 只能点按钮关闭：点弹窗外 / 返回键都只左右摇一下（抄删除搜索记录弹窗）
        shakeOnOutside = true,
        // 按整屏几何中心居中，上下留白一致（横屏下尤其明显）。
        centerFullScreen = true
    ) { cardModifier, animateOutThen ->
        // 横屏时可用高度很小：用 BoxWithConstraints 拿到可用高度，限制卡片不超过它，
        // 并让内容整体可滚动，保证底部按钮滚得到、点得到（不再溢出屏幕）。
        BoxWithConstraints(modifier = cardModifier) {
            val maxCardHeight = maxHeight
            Column(
                modifier = Modifier
                    .widthIn(max = 460.dp)
                    .fillMaxWidth()
                    .heightIn(max = maxCardHeight)
                    .padding(horizontal = 24.dp)
                    .clip(cardShape)
                    .background(Color.White)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
                    .padding(horizontal = 22.dp, vertical = 24.dp)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.Start
            ) {
            Text(
                text = "发现新版本",
                fontSize = 23.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF1C1C1E)
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = if (info.force) {
                    "新版本 ${info.name} 已发布，请立即更新"
                } else {
                    "新版本 ${info.name} 已发布，可以稍后再更新"
                },
                fontSize = 14.sp,
                lineHeight = 20.sp,
                color = Color(0xFF8E8E93)
            )

            Spacer(Modifier.height(18.dp))
            // 版本区：左右两栏 + 中间竖向细分割线，不用箭头
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFFF5F5F7))
                    .padding(vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                VersionColumn(
                    label = "当前版本",
                    value = currentName,
                    modifier = Modifier.weight(1f)
                )
                Spacer(
                    Modifier
                        .height(30.dp)
                        .width(1.dp)
                        .background(Color(0xFFD1D1D6))
                )
                VersionColumn(
                    label = "最新版本",
                    value = info.name,
                    highlight = true,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(Modifier.height(20.dp))
            Text(
                text = "更新内容",
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFF1C1C1E),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = info.notes.ifBlank { "暂无更新说明" },
                fontSize = 13.5.sp,
                lineHeight = 21.sp,
                color = Color(0xFF6E6E73),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(18.dp))
            Spacer(
                Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(Color(0xFFEBEBEE))
            )
            Spacer(Modifier.height(16.dp))

            if (info.force) {
                UpdateDialogButton(
                    label = "下载更新",
                    filled = true,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { animateOutThen(onUpdate) }
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    UpdateDialogButton(
                        label = "暂不更新",
                        filled = false,
                        modifier = Modifier.weight(1f),
                        onClick = { animateOutThen(onDismiss) }
                    )
                    UpdateDialogButton(
                        label = "立即更新",
                        filled = true,
                        modifier = Modifier.weight(1f),
                        onClick = { animateOutThen(onUpdate) }
                    )
                }
            }
            }
        }
    }
}

@androidx.compose.runtime.Composable
private fun VersionColumn(
    label: String,
    value: String,
    highlight: Boolean = false,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            color = Color(0xFF8A8A8E)
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = value,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            // 等宽数字（tabular figures）：版本号 642 / 643 各数字宽度一致，不抖动
            style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
            color = if (highlight) Color(0xFF1C1C1E) else Color(0xFF3A3A3C)
        )
    }
}

@androidx.compose.runtime.Composable
private fun UpdateDialogButton(
    label: String,
    filled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = modifier
            .height(46.dp)
            .then(
                if (filled) {
                    Modifier.background(Color(0xFF1C1C1E), shape)
                } else {
                    Modifier
                        .background(Color.White, shape)
                        .border(1.dp, Color(0xFFC7C7CC), shape)
                }
            )
            .pressScaleClickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (filled) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.FileDownload,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(17.dp)
                )
                Text(
                    text = label,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White
                )
            }
        } else {
            Text(
                text = label,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = Color(0xFF3A3A3C)
            )
        }
    }
}