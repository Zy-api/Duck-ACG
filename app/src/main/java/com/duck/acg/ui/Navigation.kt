package com.duck.acg.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.SizeTransform
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import androidx.compose.material3.Text
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.duck.acg.AppViewModel
import com.duck.acg.ShortcutAction
import com.duck.acg.data.DIALOG_STYLE_BLUR
import com.duck.acg.data.THEME_IOS
import com.duck.acg.data.VpnDetector
import com.duck.acg.ui.BottomNavReservedHeight
import com.duck.acg.ui.screens.AboutScreen
import com.duck.acg.ui.screens.AnimePlayScreen
import com.duck.acg.ui.screens.DownloadSettingsScreen
import com.duck.acg.ui.screens.FollowedAnimeScreen
import com.duck.acg.ui.screens.LoginScreen
import com.duck.acg.ui.screens.MainScreen
import com.duck.acg.ui.screens.MemberCenterScreen
import com.duck.acg.ui.screens.CheckInScreen
import com.duck.acg.ui.screens.InviteScreen
import com.duck.acg.ui.screens.OnboardingScreen
import com.duck.acg.ui.screens.PrivacyConsentDialog
import com.duck.acg.ui.screens.ProfileScreen
import com.duck.acg.ui.screens.LoginDevicesScreen
import com.duck.acg.ui.screens.QrScanScreen
import com.duck.acg.ui.screens.RegisterScreen
import com.duck.acg.ui.screens.StorageAnalysisScreen
import com.duck.acg.ui.screens.UpdateScreen
import com.duck.acg.ui.screens.VpnBlockScreen
import com.duck.acg.ui.theme.LocalThemeStyle

enum class Screen {
    Login, Register, Main, Profile, DownloadSettings, About, Update, Storage, AnimePlay, FollowedAnime, MemberCenter, CheckIn, Invite, LoginDevices, QrScan
}

class AppNavController {
    // 免登录未登录也能直接进主界面：启动即 Main，需要登录时从「我的」进入。
    val stack = mutableStateListOf(Screen.Main)
    var forward by mutableStateOf(true)
    var fade by mutableStateOf(true)

    // "瞬时/无过渡"标记。
    //
    // 历史上它用于让 AnimatedContent 走零时长过渡（修"返回上一级会闪一下"）。
    // 导航层改成栈式叠加后，返回不再经过任何过渡 —— 上层滑走、
    // 下层本来就在原位，这个字段现在仅作语义标记保留（新页进场由
    // / 栈顶层的进场动画决定）。
    var instant by mutableStateOf(false)

    val current: Screen get() = stack.last()

    // 当前页的上一页（栈里倒数第二个）。没有就返回 null。
    //
    // 侧滑返回时要把"上一级页面"真实渲染出来垫在当前页下面，
    // 而不是只铺一层纯色模拟底 —— 用户反馈"左边显示纯白色，不显示上一级"。
    val previous: Screen? get() = if (stack.size >= 2) stack[stack.size - 2] else null

    // 侧滑返回统一走 [popFromSwipe]。
    //
    // 原先 fix218 试过"手势一开始就弹栈 + 浮层渲染被弹页"，但浮层本身也是
    // 新建的组合实例，一样要重建 → 还是闪。根因修复见 [AppRoot] 里的
    // 「栈式叠加」实现：页面不再被 AnimatedContent 卸载，返回时下层一直在原位。
    //
    // 因此这里不再需要 beginSwipePop/cancelSwipePop/endSwipePop 那套，
    // 侧滑跟手完全由 SwipeBackBox 用 graphicsLayer 直接驱动栈顶层的位移。

    fun canPop(): Boolean = stack.size > 1

    fun reset(root: Screen) {
        stack.clear()
        stack.add(root)
        forward = true
        fade = true
    }

    fun resetSliding(root: Screen, forward: Boolean) {
        stack.clear()
        stack.add(root)
        this.forward = forward
        fade = false
    }

    fun push(screen: Screen) {
        stack.add(screen)
        forward = true
        fade = false
    }

    fun pop(): Boolean {
        if (!canPop()) return false
        stack.removeAt(stack.lastIndex)
        forward = false
        fade = false
        return true
    }

    // 页面内返回按钮的统一入口 —— 与侧滑返回播放同一套动画。
    //
    // ## 之前为什么按钮返回没有动画
    // 各页面顶栏的返回按钮直接调 `nav.pop()`，立刻弹栈；而侧滑是
    // `SwipeBackBox` 用 graphicsLayer 把整页滑出屏幕后才弹栈。
    // 两者走了完全不同的路径，所以只有侧滑有动画。
    //
    // ## 做法：一次性「待处理返回」标记
    // `back()` 只把 [pendingBack] 置 true，不弹栈。栈顶页的 SwipeBackBox
    // 看到它后播放滑出动画，动画结束再真正弹栈，并把标记清掉。
    //
    // ## fix224：为什么不用递增令牌（导致白屏的原因）
    // 上一版用 [backToken] 整数 + `backToken = if (isTop) nav.backToken else 0`。
    // 栈里每一页都有一个 SwipeBackBox，当某页从栈顶变成非栈顶时，
    // 它拿到的值会从 `nav.backToken` 突然掉回 `0` —— 这是一次反向变化，
    // `LaunchedEffect` 把它当成"又收到一次返回指令"，于是下层页也跟着滑走。
    // 结果：点一次返回，上层滑走、下层也滑走 → 白屏、什么都点不动。
    //
    // 一次性布尔标记没有"值回退"的问题：只有真正处于栈顶、且标记为 true
    // 的那一页会消费它，消费后立刻置回 false。
    // "待处理返回"标记 —— 一次性、单向消费。
    //
    // ## 为什么不用递增令牌（上一版白屏的原因）
    // 上一版是 `backToken: Int` + `if (isTop) nav.backToken else 0`。
    // 栈里每页都有一个 SwipeBackBox，某页从栈顶降为下层时，拿到的值会
    // 从 N 掉回 0 —— 这是一次反向变化，被当成"又来一次返回指令"，
    // 于是下层页也跟着滑走 → 白屏、点不动。
    // 布尔标记只有 false→true（请求）和 true→false（消费）两个方向，
    // 且只有栈顶页会看到 true，不会误伤下层。
    var pendingBack by mutableStateOf(false)
        private set

    // 页面返回按钮 / 系统返回键的统一入口。
    //
    // 只置标记，不弹栈 —— 由栈顶页的 SwipeBackBox 播放滑出动画，
    // 动画结束在 `onBack`（popFromSwipe）里真正弹栈。
    fun back(): Boolean {
        if (!canPop()) return false
        pendingBack = true
        return true
    }

    // 由栈顶页的 SwipeBackBox 在开始播放滑出动画时调用，消费掉这个指令。
    fun consumePendingBack(): Boolean {
        if (!pendingBack) return false
        pendingBack = false
        return true
    }

    // 兜底：标记置位后若长时间没人消费（动画没跑起来、页面异常等），
    // 直接弹栈 —— 宁可没动画，也绝不能卡在白屏。
    //
    // 由 AppRoot 的一个 LaunchedEffect 驱动，每 800ms 检查一次。
    fun forceSettlePendingBack(): Boolean {
        if (!pendingBack) return false
        pendingBack = false
        return popFromSwipe()
    }

    // 侧滑返回专用的 pop。
    //
    // 现在是唯一的侧滑返回入口。因为导航层改成了"栈式叠加"：
    // 上一页从 push 起就一直组合在树里、从未卸载，所以弹栈这一下只是把
    // 栈顶那一层从渲染列表里移除 —— 下层立刻露出，零重建、零过渡、不闪。
    //
    // forward/fade/instant 一并置位，是为了让"下一个被 push 的页面"仍能
    // 走正常的推入动画（这套字段现在只服务于新页进场）。
    fun popFromSwipe(): Boolean {
        if (!canPop()) return false
        stack.removeAt(stack.lastIndex)
        forward = false
        fade = false
        instant = true
        return true
    }
}

private const val TRANSITION_MS = 180

// 全局轻提示 host：所有主题共用同一套外观与进出场动画。
// 进出场与「版本更新」页的系统 Toast 对齐（淡入 + 轻微上浮 / 淡出），
// 左侧带 App 图标，位置在底部导航栏上方一点。
@Composable
private fun AppToastHost(hostState: SnackbarHostState) {
    val data = hostState.currentSnackbarData
    LaunchedEffect(data) {
        if (data != null) {
            when (data.visuals.duration) {
                SnackbarDuration.Long -> delay(10000L)
                SnackbarDuration.Indefinite -> Unit // 不自动消失，等待手动 dismiss
                else -> delay(4000L)
            }
            data.dismiss()
        }
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding(),
        contentAlignment = Alignment.BottomCenter
    ) {
        AnimatedContent(
            targetState = data,
            contentAlignment = Alignment.BottomCenter,
            transitionSpec = { AppToastEnter togetherWith AppToastExit },
            label = "appToast"
        ) { d ->
            if (d != null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                    AppToastCapsule(
                        message = d.visuals.message,
                        modifier = Modifier
                            .padding(horizontal = 40.dp)
                            .padding(bottom = 88.dp)
                    )
                }
            } else {
                Box(Modifier.fillMaxSize())
            }
        }
    }
}

@Composable
fun AppRoot(vm: AppViewModel) {
    val nav = remember { AppNavController() }
    var mainTab by remember { mutableIntStateOf(0) }
    val snackbarHostState = remember { SnackbarHostState() }
    var sessionRestored by remember { mutableStateOf(false) }

    // 「关于我们 → 法律信息」四页是 About 内部 overlay，而非独立导航页。
    // 这个共享槽位交给 About 注册"分层返回"：法律页开着时返回先关法律页
    // （回到「关于我们」），而不是把整屏 About 弹栈回到设置页。
    val aboutLayeredBack = remember { mutableStateOf<(() -> Boolean)?>(null) }

    // 「用户协议 / 隐私政策」协议正文页是登录/注册页内部的 overlay。
    // 这个共享槽位交给 LoginScreen / RegisterScreen 注册"分层返回"：
    // 协议页开着时侧滑/返回键先关协议页（回到登录/注册），而不是把整屏
    // 登录页弹栈直接回到「我的」。登录/注册不会同时是栈顶，共用一个槽位即可。
    val authLayeredBack = remember { mutableStateOf<(() -> Boolean)?>(null) }

    val session by vm.session.collectAsStateWithLifecycle()
    val sessionReady = session.first
    val currentUser = session.second

    // 设置：侧滑返回开关等
    val settings by vm.settings.collectAsStateWithLifecycle()

    // VPN / 代理实时检测。
    // 放在 AppRoot 最外层：无论用户在登录页、首页还是播放页，只要出现 VPN
    // 就立刻整页盖住 —— 这样任何走网络的功能都拦得住，不只是某个页面。
    val context = LocalContext.current
    val vpnActive by remember(context) {
        VpnDetector.observe(context)
    }.collectAsStateWithLifecycle(initialValue = VpnDetector.isVpnActive(context))



    LaunchedEffect(Unit) {
        vm.events.collect { message ->
            // 全局轻提示统一走系统原生 Toast：与「版本更新」页的 Toast 完全一致
            // （动画 / 圆角 / 阴影 / 方形圆角图标均由系统统一渲染），不再用应用内
            // 自定义 toast，避免各处表现与版本更新页不一致。
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }

    // 静态快捷方式：消费一次待处理动作，然后清空（避免 Activity 重建重复触发）
    LaunchedEffect(Unit) {
        vm.pendingShortcut.collect { id ->
            if (id.isNullOrBlank()) return@collect
            vm.pendingShortcut.value = null
            when (vm.consumeShortcut(id)) {
                ShortcutAction.OpenHome -> {
                    mainTab = 0
                    // 只回退到 Main，不要 pop 掉 Main 之外的栈（否则在设置页点快捷方式
                    // 会被退回登录页之类的意外位置）。已经在 Main 就什么都不做。
                    if (nav.current != Screen.Main) nav.reset(Screen.Main)
                }
                ShortcutAction.OpenStorage -> nav.push(Screen.Storage)
                ShortcutAction.None -> Unit
            }
        }
    }

    if (!sessionReady) {
        Box(modifier = Modifier.fillMaxSize())
        return
    }

    // =====隐私政策同意弹窗（首次启动，引导页之前） =====
    // 合规红线：第三方广告 SDK（Sigmob）必须在用户同意隐私政策后才允许
    // 初始化与采集设备信息。
    // - 同意 → 持久化 + 初始化广告 SDK（init 成功后 start，再预加载激励视频）
    // - 拒绝 → 不初始化 SDK；App 基本功能（浏览/播放/下载）照常可用，
    // 仅广告奖励不可用（《个人信息保护法》第十六条）
    // 弹窗期间不渲染引导页/主页；选定后写入 prefs，之后不再弹。
    var consentState by remember {
        mutableStateOf(com.duck.acg.data.PrivacyConsent.state(context))
    }
    if (consentState == com.duck.acg.data.PrivacyConsent.UNDECIDED) {
        PrivacyConsentDialog(
            onAgree = {
                com.duck.acg.data.PrivacyConsent.agree(context)
                consentState = com.duck.acg.data.PrivacyConsent.AGREED
            },
            onDecline = {
                com.duck.acg.data.PrivacyConsent.decline(context)
                consentState = com.duck.acg.data.PrivacyConsent.DECLINED
            }
        )
        return
    }

    // 引导页首次启动展示，完成后写入标记，之后不再出现。
    // 放在 sessionReady 之后：引导页盖住下面已就绪的登录页/主页，
    // 用户点「开始使用」后直接露出对应页面，不会出现白屏。
    val ctx = LocalContext.current
    var onboardingDone by remember {
        mutableStateOf(
            ctx.getSharedPreferences("duck_prefs", android.content.Context.MODE_PRIVATE)
                .getBoolean("onboarding_done", false)
        )
    }
    if (!onboardingDone) {
        OnboardingScreen(
            onFinished = {
                ctx.getSharedPreferences("duck_prefs", android.content.Context.MODE_PRIVATE)
                    .edit().putBoolean("onboarding_done", true).apply()
                onboardingDone = true
            }
        )
        return
    }

    LaunchedEffect(Unit) {
        if (!sessionRestored) {
            sessionRestored = true
            if (currentUser != null) nav.reset(Screen.Main)
        }
    }

    // 系统返回键也走滑出动画（与侧滑/按钮返回保持一致）。
    // 侧滑手势开启时，PredictiveBackHandler 会优先接管；这里覆盖的是
    // 未开预测性返回、或用户直接按返回键的情况。
    //
    // 根屏（只剩 Main，canPop=false）时不再直接退出：首次返回只轻提示
    // "再次侧滑退出"，2 秒内再次返回才真正 finish 退出应用；非根屏照常走
    // 页面返回动画。这样避免误触侧滑/返回键直接闪退出 App。
    var lastExitBackAt by remember { mutableLongStateOf(0L) }
    BackHandler(enabled = true) {
        if (nav.canPop()) {
            nav.back()
        } else {
            val now = System.currentTimeMillis()
            if (now - lastExitBackAt <= 2000L) {
                (context as? android.app.Activity)?.finish()
            } else {
                lastExitBackAt = now
                vm.showMessage("再次侧滑退出")
            }
        }
    }

    // 返回指令兜底：置位后若 900ms 内没有任何页面消费它
    // （例如页面动画因故没启动），直接弹栈。宁可少一段动画，
    // 也绝不能让用户卡在白屏上点不动。
    LaunchedEffect(nav.pendingBack) {
        if (!nav.pendingBack) return@LaunchedEffect
        delay(900L)
        nav.forceSettlePendingBack()
    }

    val spec = tween<IntOffset>(TRANSITION_MS, easing = FastOutSlowInEasing)
    // iOS 风转场：页面从右侧推入，缓动曲线 cubic-bezier(0.32, 0.72, 0, 1)
    val ios = LocalThemeStyle.current == THEME_IOS
    val iosSpec = tween<IntOffset>(350, easing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f))

    val containerColor = if (ios) Color(0xFFF2F2F7) else MaterialTheme.colorScheme.surfaceContainerLow

    // 弹窗玻璃采样源（已停用）：原先把整个 Scaffold 写进离屏图层供弹窗模糊，
    // 现在高斯模糊弹窗已删除、弹窗一律白卡，不再挂 LayerBackdrop，
    // 整页内容不用每帧渲染两遍，页面切换和弹窗动画都更顺。
    val glassDialogWanted = false
    val pageBackdrop = if (glassDialogWanted) rememberLayerBackdrop() else null

    CompositionLocalProvider(LocalPageBackdrop provides pageBackdrop) {
    Box(modifier = Modifier.fillMaxSize()) {
    Scaffold(
        containerColor = containerColor,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        modifier = Modifier
            .fillMaxSize()
            // layerBackdrop 参数非空：null（不需要玻璃采样）时不能调，
            // 用 then 条件挂载。默认白卡弹窗不走这条分支，Scaffold 内容不再
            // 每帧双渲染。
            .then(pageBackdrop?.let { Modifier.layerBackdrop(it) } ?: Modifier),
        snackbarHost = {
            // 所有主题统一：白色胶囊 + 左侧 App 图标 + 同一套进出场动画。
            AppToastHost(hostState = snackbarHostState)
        }
    ) { padding ->
        // 把"某一屏怎么渲染"提到 AnimatedContent 外面 —— 浮层
        // （被侧滑推走的页）和导航层都要用它，放在外层才能共用同一份实现。
        val renderScreen: @Composable (Screen) -> Unit = { sc ->
            when (sc) {
                Screen.Login -> LoginScreen(
                    vm = vm,
                    onLoginSuccess = { nav.reset(Screen.Main) },
                    onOpenRegister = { nav.push(Screen.Register) },
                    layeredBack = authLayeredBack
                )

                Screen.Register -> RegisterScreen(
                    vm = vm,
                    onRegistered = { nav.reset(Screen.Main) },
                    onBack = { nav.back() },
                    layeredBack = authLayeredBack
                )

                Screen.Main -> MainScreen(
                    vm = vm,
                    selectedTab = mainTab,
                    onTabSelected = { mainTab = it },
                    onOpenProfile = { nav.push(Screen.Profile) },
                    onOpenLogin = { nav.push(Screen.Login) },
                    onOpenDownloadSettings = { nav.push(Screen.DownloadSettings) },
                    onOpenAbout = { nav.push(Screen.About) },
                    onOpenMemberCenter = { nav.push(Screen.MemberCenter) },
                    onOpenCheckIn = {
                        if (currentUser == null) vm.showMessage("未登录")
                        else nav.push(Screen.CheckIn)
                    },
                    onOpenInvite = {
                        if (currentUser == null) vm.showMessage("未登录")
                        else nav.push(Screen.Invite)
                    },
                    onOpenQrScan = { nav.push(Screen.QrScan) },
                    onOpenStorage = { nav.push(Screen.Storage) },
                    onOpenFollowed = { nav.push(Screen.FollowedAnime) },
                    onOpenAnimePlay = { nav.push(Screen.AnimePlay) },
                    onLogout = {
                        vm.logout()
                        // 免登录退出登录后回到主界面继续游客浏览，而不是停在登录页
                        nav.reset(Screen.Main)
                    }
                )

                Screen.Profile -> ProfileScreen(
                    vm = vm,
                    onBack = { nav.back() },
                    onOpenLogin = { nav.push(Screen.Login) },
                    onOpenLoginDevices = { nav.push(Screen.LoginDevices) }
                )

                Screen.DownloadSettings -> DownloadSettingsScreen(
                    vm = vm,
                    onBack = { nav.back() },
                )

                Screen.About -> AboutScreen(
                    onBack = { nav.back() },
                    onOpenUpdate = { nav.push(Screen.Update) },
                    layeredBack = aboutLayeredBack,
                    swipeBackEnabled = settings.swipeBack
                )

                Screen.Update -> UpdateScreen(
                    onBack = { nav.back() },
                    onToast = { vm.showMessage(it) }
                )

                Screen.MemberCenter -> MemberCenterScreen(
                    vm = vm,
                    onBack = { nav.back() }
                )

                Screen.CheckIn -> CheckInScreen(
                    onBack = { nav.back() },
                    onToast = { vm.showMessage(it) }
                )

                Screen.Invite -> InviteScreen(
                    vm = vm,
                    onBack = { nav.back() }
                )

                Screen.Storage -> StorageAnalysisScreen(
                    vm = vm,
                    onBack = { nav.back() }
                )

                Screen.AnimePlay -> AnimePlayScreen(
                    vm = vm,
                    onBack = { nav.back() },
                    onOpenPlay = { nav.push(Screen.AnimePlay) }
                )

                Screen.FollowedAnime -> FollowedAnimeScreen(
                    onBack = { nav.back() },
                    onOpenPlay = { nav.push(Screen.AnimePlay) },
                    onMessage = { vm.showMessage(it) }
                )

                Screen.LoginDevices -> LoginDevicesScreen(
                    onBack = { nav.back() }
                )

                Screen.QrScan -> QrScanScreen(
                    onBack = { nav.back() }
                )
            }
        }

        // 栈式叠加（对齐视频投屏页；替换 AnimatedContent）。
        //
        // ## 为什么之前所有版本都闪
        // 之前用 AnimatedContent(targetState = nav.current) —— 这是替换式：
        // 新页进来时旧页被卸载（离开组合树）。等用户返回时，上一页要
        // 重新组合一遍 —— 图片重新加载、列表重新布局、滚动位置重算，
        // 于是就"跟刷新了一样"。前几版想靠 below（渲染副本）掩盖这段重建，
        // 但副本本身也要重建，只是把"闪"换了个位置，治不了根。
        //
        // 对比：投屏/反馈页不闪，是因为它们是覆盖页（SideSlideCover），
        // 下面垫的主界面从头到尾没被卸载过。
        //
        // ## fix220 的关键修正
        // fix219 虽然改成了叠加，但把"进场动画"和"是否栈顶"绑在了一起
        // （if (isTop) 一个分支、else 另一个分支）。返回时栈顶更换 →
        // 上一级页面走进另一个分支 → 组合实例被重建 → **它的进场动画
        // 又跑了一遍**，于是用户看到"上一级页面也从右边划入"。
        //
        // 现在改成：
        // - 单一分支渲染每一页（不再按 isTop 分叉），组合实例跨帧稳定；
        // - 进场动画只在"该页首次入栈"时跑一次（remember 记在 key(s) 内，
        // 只要不被销毁就不会重跑）；
        // - `enabled`（能否侧滑）由"是否栈顶"决定，但只控制手势开关，
        // 不影响布局与动画状态 → 切栈顶不会引发任何重建。
        //
        // 效果：返回时上层页滑走，下层页纹丝不动 —— 和投屏页一模一样。
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            nav.stack.forEachIndexed { index, s ->
                val isTop = index == nav.stack.lastIndex
                key(s) {
                    // 每页只在首次入栈时从右侧滑入一次。
                    // remember(s) 挂在 key(s) 内：页面在栈里待多久，它就保持多久；
                    // 只有被 pop 出栈（组合销毁）后再次入栈才会重跑。
                    val enter = remember(s) {
                        androidx.compose.animation.core.Animatable(1f)
                    }
                    LaunchedEffect(s) {
                        if (nav.fade) {
                            // 淡入场景（如登录页 / 重置到根）：不做滑入
                            enter.snapTo(0f)
                        } else {
                            // 再次放慢：iOS 420 → 480ms、其他 380 → 440ms。
                            // 2.8.3 拉到 420 后用户仍反馈"太快了"；配合本轮
                            // layerBackdrop 条件挂载（消除每帧双渲染卡顿），
                            // 放慢不会再掉帧，可以放心加时长。
                            enter.animateTo(
                                0f,
                                tween(
                                    if (ios) 480 else 440,
                                    easing = if (ios) {
                                        CubicBezierEasing(0.32f, 0.72f, 0f, 1f)
                                    } else FastOutSlowInEasing
                                )
                            )
                        }
                    }

                    com.duck.acg.ui.SwipeBackBox(
                        // 只有栈顶页响应侧滑；且返回时立即用 popFromSwipe 弹栈
                        enabled = isTop && settings.swipeBack && nav.canPop(),
                        onBack = { nav.popFromSwipe() },
                        // About 内有「法律信息」overlay 时，把分层返回槽位接到
                        // About 注册的 aboutLayeredBack（只在其为栈顶时生效）。
                        layeredBack = when (s) {
                            Screen.About -> aboutLayeredBack
                            Screen.Login, Screen.Register -> authLayeredBack
                            else -> null
                        },
                        // 返回按钮通过"一次性待处理标记"驱动同一套滑出动画。
                        // 只有栈顶页会拿到 true；消费后立即置回 false，不会误触发下层。
                        pendingBack = isTop && nav.pendingBack,
                        onConsumeBack = { if (isTop) nav.consumePendingBack() },
                        // 下层是栈里真实渲染的上一页（不是模拟层）→ 透明，
                        // 让真实内容直接透出来，不盖灰底、不画左缘高光线。
                        scrim = Color.Transparent
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    translationX = enter.value * size.width
                                    // 进场加淡入（0.65→1）：原来纯位移是"硬切"，
                                    // 低端机上尤其显得顿；加一段与位移同步的淡入后，
                                    // 页面像被"推"进来而不是"跳"进来，观感丝滑。
                                    alpha = 1f - enter.value * 0.35f
                                }
                        ) {
                            renderScreen(s)

                            // 非栈顶页：吃掉所有触摸事件。
                            //
                            // 用户反馈："我的页面的 8 个页面怎么可以隔着其他页面
                            // 点进个人信息页面"。原因就是栈式叠加：被盖住的下层页
                            // 仍在组合树里、仍在响应指针事件，只要上层页那个位置
                            // 没有可点击元素，点击就会穿透到下层（例如主页的
                            // 头像按钮），于是"隔着好几层点进了个人信息"。
                            //
                            // 这里在下层页面上盖一层透明拦截层：
                            // - pointerInput 消费 Press/Tap/滑动等全部手势，
                            // 事件不会继续传给下面的内容；
                            // - 不改变任何视觉（完全透明，无背景）。
                            // 栈顶页不盖，因为它本来就该响应交互。
                            if (!isTop) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .pointerInput(Unit) {
                                            awaitPointerEventScope {
                                                while (true) {
                                                    val event = awaitPointerEvent(
                                                        PointerEventPass.Initial
                                                    )
                                                    // 标记为已消费，后续所有 Pass 与下层节点都不会再处理
                                                    event.changes.forEach { it.consume() }
                                                }
                                            }
                                        }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
    }  // Box：弹窗玻璃采样容器
    }  // CompositionLocalProvider(LocalPageBackdrop)

    // VPN 拦截层：整树最外层，盖在所有页面与弹窗之上。
    // 放在这个位置（而不是塞进 Scaffold 里面）有两个原因：
    // 1. 弹窗用 Popup 渲染，在 Scaffold 内部是盖不住的；
    // 2. 拦截页必须无条件全屏，不能受页面 transition / padding 影响。
    // 封禁拦截层优先级更高：封禁是服务端下发的最终处罚，
    // 即使 VPN 已关闭也不该放行；两者同时命中时先看到封禁页。
    when {
        vpnActive -> VpnBlockScreen()
    }
}

// 封禁状态主动轮询间隔：60 秒 → 5 分钟。
//
// 背景：xyt 账户收到 Cloudflare「KV 操作数接近每日上限」告警。排查发现：
// - App 的公告轮询（10 秒）与封禁轮询（60 秒）都是常驻的，
// - 且每次都走 getAggregated 同时打两个后端（1 次轮询 = 2 个 HTTP 请求），
// - 单台设备前台 1 小时 = 840 个请求，直接吃满免费版每日 1000 次 KV 额度。
//
// 封禁检查属于「兜底」：用户发起任意请求时后端也会返回 403 立刻拦截，
// 定时轮询只是保证「用户停在页面不动」时也能被盖住。5 分钟已足够。
private const val BAN_CHECK_INTERVAL_MS = 5 * 60 * 1000L
