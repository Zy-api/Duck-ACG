package com.duck.acg.player

import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.view.ViewGroup
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.duck.acg.data.PlaybackSettingsStore
import com.duck.acg.data.SkipMarker
import com.duck.acg.data.SkipMarkerStore
import com.duck.acg.data.PlaybackStore
import com.duck.acg.data.VideoEnhance
import com.duck.acg.data.kazumi.KazumiEngine
import com.duck.acg.data.dongpian.DongpianPrefetcher
import com.duck.acg.data.dlna.CastManager
import com.duck.acg.data.dlna.CastState
import com.duck.acg.data.dlna.DlnaDevice
import com.duck.acg.data.dlna.SsdpDiscovery
import com.duck.acg.data.dlna.isCasting
import com.duck.acg.ui.AppRowCard
import com.duck.acg.ui.AppText
import com.duck.acg.ui.lens
import com.duck.acg.ui.screens.CastScreenIcon
import com.duck.acg.ui.screens.PlayerSeekBar
import androidx.compose.runtime.collectAsState
// 投屏相关图标。
// 注意：这几个是 Icons.Rounded 上的扩展属性，必须按「包.属性名」导入并
// 以 Icons.Rounded.Cast 形式使用；用 `as CastIcon` 别名会只导入属性而丢掉
// 接收者 Icons.Rounded，编译器直接报 receiver type mismatch。
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.CircularProgressIndicator
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.blur
import top.yukonga.miuix.kmp.blur.drawBackdrop
import top.yukonga.miuix.kmp.blur.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File

// 可选倍速档位。
private val SPEED_STEPS = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)

// 长按期间的临时倍速。
private const val TEMP_SPEED = 2.0f

// 单击暂停/播放后，控制层自动隐藏的延时。
private const val HIDE_DELAY_MS = 3_500L

// 播放器主界面。
//
// 手势约定（对齐主流播放器，用户不需要学）：
// - 单击画面：切换控制层显隐
// - 双击画面：暂停/播放
// - 左半屏上下拖：调音量
// - 右半屏上下拖：调亮度
// - 双击左/右半边（在控制层已显示时）：退 10s / 进 10s —— 这里改为按钮，避免与双击暂停冲突
//
// 进度：每 5 秒落一次盘到 [PlaybackStore]，退出时再强制落一次。
// 落盘频率刻意压低 —— DataStore 是整文件重写，每秒写会明显拖慢播放器。
//
// 两种信源：
// - 本地文件：[path] 为绝对路径 / content://，无请求头；
// - 在线直链（嗅探即播 / 连播）：[playlistUrls] 非空，按序组成 ExoPlayer playlist，
// （Referer / Cookie / UA）挂在 HttpDataSource 上过防盗链，
// 分片请求同样生效。进度按「当前集的 URL」为键落盘，切集后各记各的。
@Composable
fun PlayerScreen(
    path: String,
    title: String,
    resumeRecord: com.duck.acg.data.PlaybackRecord?,
    headers: Map<String, String> = emptyMap(),
    playlistUrls: List<String>? = null,
    playlistTitles: List<String>? = null,
    startIndex: Int = 0,
    onBack: () -> Unit,
    // 把「当前条目 path/title + 当前播放位置 / 总时长」的读取能力交给宿主（Activity），
    // 供其在 onStop 时兜底落盘。页面销毁前传 null 撤销。
    onPlayerReady: ((() -> Triple<String, String, Pair<Long, Long>>?)?) -> Unit = {},
    // 播放器实例创建后回调一次。画中画 / 媒体通知需要拿到 ExoPlayer 本体
    // （宿主 Activity 用它登记到 [PlaybackHub]）。
    onPlayerInstance: ((ExoPlayer) -> Unit)? = null
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    // 长按进入 2x 时给一下振动触感（与在线播放器一致）
    val hapticFeedback = LocalHapticFeedback.current

    // 播放页全屏：隐藏系统状态栏（时间/电量）与导航栏，边缘下滑可临时唤出。
    // 与在线播放器（AnimePlayScreen）一致；横竖屏切换时重新隐藏。
    val localView = LocalView.current
    DisposableEffect(localView, isLandscape) {
        val window = (context as? Activity)?.window
        if (window == null) return@DisposableEffect onDispose { }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        val controller = WindowCompat.getInsetsController(window, localView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
        onDispose { controller.show(WindowInsetsCompat.Type.systemBars()) }
    }

    // ---- 播放列表：本地单条退化为 size=1；连播时按嗅探面板勾选顺序排列 ----
    val urls = remember(path, playlistUrls) {
        playlistUrls?.takeIf { it.isNotEmpty() } ?: listOf(path)
    }
    val titles = remember(title, playlistTitles) {
        val list = playlistTitles.orEmpty()
        List(urls.size) { i -> list.getOrNull(i)?.takeIf { it.isNotBlank() } ?: title }
    }

    // ---- 播放器实例：remember 保证重组不重建 ----
    val player = remember {
        val httpFactory = PlaybackTuning.httpDataSourceFactory()
        if (headers.isNotEmpty()) {
            // 防盗链三件套：UA 单独走 setUserAgent，其余（Referer/Cookie 等）走默认请求头。
            // 工厂级默认头对主视频与 HLS 分片请求都生效，这是嗅探场景能不能播的关键。
            headers.entries.firstOrNull { it.key.equals("User-Agent", ignoreCase = true) }
                ?.let { httpFactory.setUserAgent(it.value) }
            val rest = headers.filterKeys { !it.equals("User-Agent", ignoreCase = true) }
            if (rest.isNotEmpty()) httpFactory.setDefaultRequestProperties(rest)
        } else {
            // 在线流无嗅探头时也要伪装浏览器 UA：不少 CDN 直接拒绝 ExoPlayerLib 默认 UA
            httpFactory.setUserAgent(
                "Mozilla/5.0 (Linux; Android 13; Pixel 7) AppleWebKit/537.36 " +
                    "(KHTML, like Gecko) Chrome/128.0.0.0 Mobile Safari/537.36"
            )
        }
        // DefaultDataSource 处理 file:// content:// 等 scheme，http(s) 才转发给 HttpDataSource ——
        // 本地播放与在线播放共用这一套工厂。
        val dataSourceFactory = DefaultDataSource.Factory(context, httpFactory)
        // 播放增强硬件解码开关 + 画质增强效果链。
        // 设置从 Application 的 DataStore 同步读取（本页是独立 Activity，拿不到 ViewModel）。
        val settings = PlaybackSettingsStore.current(context)
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .setRenderersFactory(
                VideoEnhance.renderersFactory(context, settings.hardwareDecoding)
            )
            // 性能与动漫播放页共用同一套起播/卡顿恢复门槛，避免同一个
            // 在线片源在这里比番剧页多等 1.5~2.5 秒。
            .setLoadControl(PlaybackTuning.loadControl())
            .build()
            .apply {
                // 官方约束setVideoEffects 必须在 prepare() 之前至少调用一次，
                // 否则效果管线不会被建立。下面的 setMediaItems/prepare 紧随其后。
                // 性能关闭画质增强时不要传空列表：Media3 只要收到过
                // setVideoEffects 就会按「有后处理」的路径渲染，额外多一次
                // GL 合成/纹理拷贝，低端机表现为掉帧、起播变慢。
                // 只有确实有滤镜时才建立效果管线。
                val effects = VideoEnhance.effectsFor(settings.videoEnhance, context)
                if (effects.isNotEmpty()) setVideoEffects(effects)
                val items = urls.mapIndexed { i, u ->
                    MediaItem.Builder()
                        .setUri(uriOf(u))
                        .setMediaMetadata(
                            MediaMetadata.Builder().setTitle(titles.getOrNull(i).orEmpty()).build()
                        )
                        .build()
                }
                val start = startIndex.coerceIn(0, items.lastIndex)
                setMediaItems(items, start, 0L)
                // 恢复上次的倍速（默认 1.0x）。必须在 setMediaItems/prepare 之后设置，
                // 早于 prepare 时 ExoPlayer 内部的播放参数对象尚未就绪。
                if (settings.playbackSpeed != 1f) setPlaybackSpeed(settings.playbackSpeed)
                prepare()
                playWhenReady = true
            }
    }

    // ---- 当前条目：连播切集后，标题展示与进度落盘都要跟着换键 ----
    var currentPath by remember { mutableStateOf(urls[startIndex.coerceIn(0, urls.lastIndex)]) }
    var currentTitle by remember { mutableStateOf(titles[startIndex.coerceIn(0, titles.lastIndex)]) }
    // 剩余集数信息：控制条上的上一集/下一集按钮仅在连播（>1 条）时出现
    var hasNextItem by remember { mutableStateOf(false) }
    var hasPrevItem by remember { mutableStateOf(false) }
    var currentIndex by remember { mutableStateOf(startIndex.coerceIn(0, urls.lastIndex)) }

    // 媒体通知标题跟随连播切集刷新（只有当前挂着的播放器才更新，避免误改别的实例）
    LaunchedEffect(currentTitle) {
        if (PlaybackHub.snapshot.player === player) PlaybackHub.updateTitle(currentTitle)
    }

    fun refreshNavState() {
        hasNextItem = player.hasNextMediaItem()
        hasPrevItem = player.hasPreviousMediaItem()
        currentIndex = player.currentMediaItemIndex
    }

    // 把位置读取能力交给宿主（Activity 的 onStop 兜底落盘用）。
    // 用 rememberUpdatedState 的思路：每次重组都刷新 lambda，确保它始终指向同一个活的 player。
    DisposableEffect(player) {
        onPlayerReady {
            val pos = player.currentPosition
            val dur = player.duration.coerceAtLeast(0L)
            Triple(currentPath, currentTitle, pos to dur)
        }
        onDispose { onPlayerReady(null) }
    }

    // 把播放器实例交给宿主（画中画 / 媒体通知用），只在创建后回调一次
    DisposableEffect(player) {
        onPlayerInstance?.invoke(player)
        onDispose { }
    }

    // 播放优先播放期间暂停后台剧集预载，避免预载请求与视频分片抢带宽。
    // 播放页是独立 Activity，主界面虽然退到后台但它的 Compose 预载协程仍在跑，
    // 因此必须在这里显式让预载让路。
    DisposableEffect(player) {
        KazumiEngine.setPlaybackActive(true)
        DongpianPrefetcher.setPlaybackActive(true)
        onDispose {
            KazumiEngine.setPlaybackActive(false)
            DongpianPrefetcher.setPlaybackActive(false)
        }
    }

    // ---- 播放状态 ----
    var isPlaying by remember { mutableStateOf(true) }
    var controlsVisible by remember { mutableStateOf(true) }
    // 画中画小窗里只要画面：控制层（顶栏/底部条/提示）全部隐藏
    val inPip = PlaybackHub.pipMode.value
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var bufferedMs by remember { mutableLongStateOf(0L) }
    // 倍速：初值取持久化设置 —— 看过一次 1.5x 的人，以后每次进来都该是 1.5x
    val savedSpeed = remember { PlaybackSettingsStore.current(context).playbackSpeed }
    var speed by remember { mutableFloatStateOf(savedSpeed) }
    // 长按临时倍速：按下期间用 2x，松开还原。不写回持久值（临时行为不该改习惯）
    var tempSpeedHold by remember { mutableStateOf(false) }
    var showSpeedMenu by remember { mutableStateOf(false) }
    var ended by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }

    // 拖动进度条时用独立状态，避免与播放器回调打架
    var scrubbing by remember { mutableStateOf(false) }
    var scrubPos by remember { mutableFloatStateOf(0f) }
    // 实时预览节流：拖动中每 100ms 真正 seek 一次，画面跟着手走；
    // 每帧都 seek 会造成缓冲风暴，节流后视觉上已是「实时」
    var lastScrubSeekAt by remember { mutableLongStateOf(0L) }

    // ---- 丝滑进度条 ----
    // 轮询每 100ms 才更新一次 positionMs，直接绑到 Slider 上会「一格一格」跳。
    // 这里用 Animatable 把两次采样之间线性插值，进度条逐帧推进；
    // 拖动时 snapTo 直接跟手（不走动画），松手后无缝衔接回轮询值。
    val posAnim = remember { Animatable(0f) }
    val uiScope = rememberCoroutineScope()
    // Application Context：切集续播要读磁盘记录，用 application 避免持有 Activity
    val app = remember { context.applicationContext }
    // 切集续播任务：连续快速换集时，取消上一个还没跑完的读取，避免旧结果把新集带偏
    var resumeJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }

    // ---- 投屏 ----
    // 全局投屏状态：正在投哪台设备、电视端播放/暂停。
    // CastManager 是进程级单例，所以从 MainActivity 那边发起的投屏在这里也读得到。
    val castState by CastManager.state.collectAsState()
    // 设备选择面板：null = 关闭；非 null = 打开并把当时的扫描结果放进去
    var castPickerOpen by remember { mutableStateOf(false) }
    var castScanning by remember { mutableStateOf(false) }
    var castDevices by remember { mutableStateOf<List<DlnaDevice>>(emptyList()) }
    var castScanTick by remember { mutableStateOf(0) }
    val castCasting = castState as? CastState.Casting

    // 打开面板时扫一次；每次点「重新扫描」靠 castScanTick 重启
    LaunchedEffect(castPickerOpen, castScanTick) {
        if (!castPickerOpen) return@LaunchedEffect
        castScanning = true
        val startedAt = System.currentTimeMillis()
        val found = runCatching { SsdpDiscovery.discover(context) }.getOrElse { emptyList() }
        val elapsed = System.currentTimeMillis() - startedAt
        if (elapsed < 500) delay(500 - elapsed)
        castDevices = found
        castScanning = false
    }

    // 投屏成功后把手机端静音，避免电视和手机同时出声（画面不停，方便随时切回来）。
    DisposableEffect(Unit) {
        CastManager.onCastStarted = {
            runCatching { player.volume = 0f }
        }
        CastManager.onCastStopped = {
            runCatching { player.volume = 1f }
        }
        onDispose {
            CastManager.onCastStarted = null
            CastManager.onCastStopped = null
        }
    }

    // 音量/亮度手势的实时提示（拖动中显示百分比，松手 1 秒后消失）
    var volumeOverlay by remember { mutableStateOf<Float?>(null) }
    var brightnessOverlay by remember { mutableStateOf<Float?>(null) }

    val audioManager = remember {
        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    }
    val maxVolume = remember { audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC) }

    // ---- 续播 ----
    LaunchedEffect(Unit) {
        val rec = resumeRecord
        if (PlaybackStore.shouldResume(rec)) {
            player.seekTo(rec!!.positionMs)
        }
    }

    // ---- 片头/片尾跳过 ----
    // 按「剧名」记忆（归一化后），不是按 URL —— 换线路/换源时 URL 会变，
    // 但片头位置是内容属性，同一部剧不管从哪个源播都一样。
    val showKey = remember(currentTitle, title) {
        SkipMarkerStore.showKeyOf(currentTitle.ifBlank { title })
    }
    // 是否开启自动跳过（设置项，默认关）
    val skipEnabled = remember { PlaybackSettingsStore.current(context).skipIntroOutro }
    var skipMarker by remember { mutableStateOf<SkipMarker?>(null) }
    var showSkipMenu by remember { mutableStateOf(false) }
    // 本集是否已经做过「跳片头」。必须按集重置 —— 否则连播时第二集就再也不跳了。
    var introSkippedForItem by remember { mutableIntStateOf(-1) }
    // 已提示过「已跳过片头」的集号，避免同一集反复弹提示
    var outroFiredForItem by remember { mutableIntStateOf(-1) }
    var skipToast by remember { mutableStateOf<String?>(null) }

    // 片头/片尾卡片玻璃的采样源：只录播放器画面子树。
    // 卡片是它的兄弟节点，采样源里没有卡片自己 —— 不会自引用崩溃。
    val playerBackdrop = rememberLayerBackdrop()

    // 读取该剧的标记（切集/切剧时重读）
    LaunchedEffect(showKey) {
        skipMarker = runCatching { SkipMarkerStore.markerOf(app, showKey) }.getOrNull()
    }

    // ---- 播放器事件监听 ----
    LaunchedEffect(player) { refreshNavState() } // 首帧同步一次上/下集可用性
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
                // 成功起播即清掉旧错误（如失效集被自动跳过后恢复播放）
                if (playing && errorText != null) errorText = null
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                // 连播切集（自动接续 / 手动上下集）：同步当前条目的标题与进度键
                val idx = player.currentMediaItemIndex
                currentPath = urls.getOrNull(idx) ?: currentPath
                currentTitle = titles.getOrNull(idx) ?: currentTitle
                refreshNavState()
                // 换了集：片头/片尾的「本集已处理」标记必须重置，
                // 否则第二集起就再也不跳了（标记还停在上一个 idx 上）。
                outroFiredForItem = -1
                // 续播修复切到新的一集时，如果这一集之前看过一半，自动跳回那个位置。
                //
                // 以前只有进入播放器的那一集会读续播记录（上面那个一次性的
                // LaunchedEffect），所以「连看到第 5 集退出、下次从第 1 集进」时，
                // 第 5 集的进度白存了。改成每次切集都查一次。
                //
                // 注意只在用户主动换集/自动接续时生效，且用 isPlaying 无关的
                // 独立协程读取磁盘；读不到（没看过）就是 0，等于不跳，无副作用。
                if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) {
                    resumeJob?.cancel()
                    resumeJob = uiScope.launch {
                        val p = currentPath
                        val rec = runCatching { PlaybackStore.recordOf(app, p) }.getOrNull()
                        // 用户可能在这一集已经播了一会儿，别把新位置又拽回去：
                        // 只有当播放头还停在片头附近（<15s）时才认为「刚切过来，需要续播」。
                        if (PlaybackStore.shouldResume(rec) && player.currentPosition < 15_000L) {
                            player.seekTo(rec!!.positionMs)
                        }
                    }
                }
            }

            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) {
                    ended = true
                    controlsVisible = true
                }
                if (state == Player.STATE_READY) {
                    durationMs = player.duration.coerceAtLeast(0L)
                }
                refreshNavState()
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                // 连播中某集失效：自动跳下一集，不中断整次观看
                val hasNext = player.currentMediaItemIndex < player.mediaItemCount - 1
                if (player.mediaItemCount > 1 && hasNext) {
                    errorText = "本集链接已失效，自动跳下一集…"
                    player.seekToNextMediaItem()
                    player.prepare()
                    return
                }
                errorText = when (error.errorCode) {
                    androidx.media3.common.PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND ->
                        "链接已失效：站点播放地址有时效，回到网页重新点开这一集，嗅探面板会出现新链接"
                    androidx.media3.common.PlaybackException.ERROR_CODE_IO_NO_PERMISSION ->
                        "站点拒绝了请求（403）：可能需要先在网页里登录，或该资源有地区限制"
                    androidx.media3.common.PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                    androidx.media3.common.PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
                        "网络连接失败，检查网络后重试"
                    androidx.media3.common.PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED ->
                        "不支持该音视频格式"
                    else -> "播放失败：${error.errorCodeName}"
                }
                controlsVisible = true
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            // 资源释放Activity 销毁时必须 release，否则音频/解码器会泄漏
            player.release()
        }
    }

    // ---- 进度轮询（每 100ms 刷新 UI，每 5s 落一次盘）----
    LaunchedEffect(player) {
        var saveTick = 0
        while (true) {
            delay(100)
            if (!scrubbing) {
                positionMs = player.currentPosition
                durationMs = player.duration.coerceAtLeast(0L)
                bufferedMs = player.bufferedPosition
            }
            // ---- 自动跳过片头/片尾 ----
            // 只在「开关开 + 这部剧标过」时才介入，任一不满足就完全不动播放位置。
            val marker = skipMarker
            if (skipEnabled && marker != null && !scrubbing) {
                val idx = player.currentMediaItemIndex
                val pos = player.currentPosition

                // 跳片头：本集只做一次。用 idx 记忆已处理的集，
                // 否则 seek 之后位置仍 < introEnd 时会反复 seek → 死循环。
                val intro = marker.introEndMs
                if (intro > 0L && pos < intro && introSkippedForItem != idx) {
                    introSkippedForItem = idx
                    player.seekTo(intro)
                    skipToast = "已跳过片头"
                }

                // 跳片尾：到点直接下一集（没有下一集就不动，让它自然播完）
                val outro = marker.outroStartMs
                if (outro > 0L && pos >= outro && outroFiredForItem != idx) {
                    if (player.hasNextMediaItem()) {
                        outroFiredForItem = idx
                        player.seekToNextMediaItem()
                        skipToast = "已跳过片尾"
                    }
                }
            }
            // 仅在真正播放中才累计进度，暂停时不写，避免无意义的 IO
            if (player.isPlaying) {
                saveTick++
                if (saveTick >= 50) { // 50 × 100ms = 5s
                    saveTick = 0
                    savePosition(context, currentPath, currentTitle, player)
                }
            }
        }
    }

    // 跳过提示自动消失
    LaunchedEffect(skipToast) {
        if (skipToast != null) {
            delay(1_600)
            skipToast = null
        }
    }

    // 进度条插值动画：轮询值变化时 100ms 线性推进到目标，逐帧连续
    LaunchedEffect(positionMs, scrubbing) {
        if (!scrubbing) {
            posAnim.animateTo(positionMs.toFloat(), tween(100, easing = LinearEasing))
        }
    }

    // ---- 退出时落一次盘 ----
    // 说明：Composition 的 onDispose 不能挂起，而 PlaybackStore.save 是 suspend。
    // 借 Activity 的 lifecycleScope 发一个「脱离当前 Composition」的协程即可 ——
    // 它绑定的是 Activity 生命周期而非 Composition，所以不会随页面销毁被取消。
    DisposableEffect(Unit) {
        onDispose {
            val pos = player.currentPosition
            val dur = player.duration.coerceAtLeast(0L)
            val finalPos = if (dur > 0 && pos > dur - 10_000L) 0L else pos
            PlayerActivityHolder.scope.launch {
                runCatching { PlaybackStore.save(app, currentPath, currentTitle, finalPos, dur) }
            }
        }
    }

    // 控制层自动隐藏
    LaunchedEffect(controlsVisible, isPlaying, showSpeedMenu) {
        if (controlsVisible && isPlaying && !showSpeedMenu && !scrubbing) {
            delay(HIDE_DELAY_MS)
            controlsVisible = false
        }
    }

    // 手势提示自动消失
    LaunchedEffect(volumeOverlay, brightnessOverlay) {
        if (volumeOverlay != null || brightnessOverlay != null) {
            delay(900)
            volumeOverlay = null
            brightnessOverlay = null
        }
    }

    BackHandler { onBack() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        // ---------- 视频画面 ----------
        AndroidView(
            modifier = Modifier
                .fillMaxSize()
                // 把播放器画面写进离屏图层，供片头/片尾卡片 + 倍速卡片做玻璃采样。
                .layerBackdrop(playerBackdrop),
            factory = { ctx ->
                // fix101·关键必须用 texture_view 渲染。
                // 原来用的是 PlayerView(ctx) 默认构造 —— 默认 surface_type=surface_view，
                // 视频帧走独立硬件合成层，不参与 View 层级绘制，
                // Compose 的 layerBackdrop 只能录到一块黑底 →
                // 倍速卡片/片头片尾卡片玻璃后面永远是黑的，看不出弹窗那种效果。
                // texture_view 的帧参与 View 绘制，玻璃才能透出模糊的实时画面。
                // （与 AnimePlayScreen 的 fix49 同一套方案）
                (android.view.LayoutInflater.from(ctx).inflate(
                    com.duck.acg.R.layout.player_texture_view, null, false
                ) as PlayerView).apply {
                    this.player = player
                    useController = false
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                }
            },
            update = { it.player = player }
        )

        // ---------- 手势层 ----------
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInputGestures(
                    onTap = { controlsVisible = !controlsVisible },
                    onDoubleTap = {
                        if (player.isPlaying) player.pause() else player.play()
                    },
                    // 长按临时 2x：松开还原。用「按住不放快速看完」是看番的高频操作，
                    // 比每次去点倍速菜单省事得多。生效瞬间振动一下，
                    // 给「已进入 2x」一个明确触感（与在线播放器一致）。
                    onLongPressStart = {
                        tempSpeedHold = true
                        hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                        player.setPlaybackSpeed(TEMP_SPEED)
                    },
                    onLongPressEnd = {
                        tempSpeedHold = false
                        // 还原到用户选的倍速（不是硬编码 1x）
                        player.setPlaybackSpeed(speed)
                    },
                    onLeftDrag = { deltaY ->
                        val cur = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                        // 屏幕竖直方向约 2/3 高度对应满量程，手感比较接近系统
                        val step = -deltaY / 600f * maxVolume
                        val next = (cur + step).coerceIn(0f, maxVolume.toFloat())
                        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, next.toInt(), 0)
                        // 秒切换：拖音量立刻清掉亮度残留，气泡内容即时换成音量
                        // （之前不清，从亮度切回音量时会盯着旧亮度值直到超时消失）
                        volumeOverlay = next / maxVolume
                        brightnessOverlay = null
                    },
                    onRightDrag = { deltaY ->
                        val attrs = (context as? Activity)?.window?.attributes
                        val cur = attrs?.screenBrightness?.takeIf { it >= 0f } ?: 0.5f
                        val step = -deltaY / 600f
                        val next = (cur + step).coerceIn(0.02f, 1f)
                        (context as? Activity)?.window?.let { w ->
                            w.attributes = w.attributes.apply { screenBrightness = next }
                        }
                        // 秒切换：拖亮度立刻清掉音量残留，气泡内容即时换成亮度
                        brightnessOverlay = next
                        volumeOverlay = null
                    }
                )
        )

        // ---------- 音量/亮度提示 ----------
        // 常驻组合：visible=false 时播放退场动画（音量气泡缩没、亮度气泡弹出）
        GuardOverlay(
            visible = volumeOverlay != null || brightnessOverlay != null,
            label = if (volumeOverlay != null) "音量" else "亮度",
            value = volumeOverlay ?: brightnessOverlay ?: 0f,
            modifier = Modifier
                .align(Alignment.Center)
        )

        // ---------- 长按临时倍速提示 ----------
        // 加速期间必须给一个明确反馈：否则画面变快但没有任何提示，
        // 用户会以为是卡顿或跳帧。放在顶部中间，避开音量/亮度的中央气泡。
        AnimatedVisibility(
            visible = tempSpeedHold,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 72.dp)
        ) {
            Surface(
                color = Color.Black.copy(alpha = 0.68f),
                shape = RoundedCornerShape(50)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FastForward,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "${TEMP_SPEED}x 快进中",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        // ---------- 顶部栏 ----------
        AnimatedVisibility(
            visible = controlsVisible && !inPip,
            enter = fadeIn() + slideInVertically { -it },
            exit = fadeOut() + slideOutVertically { -it },
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            TopBar(
                title = currentTitle,
                episodeLabel = if (urls.size > 1) "${currentIndex + 1}/${urls.size}" else null,
                onBack = onBack,
                castActive = castState.isCasting,
                onCastClick = {
                    if (castState.isCasting) {
                        // 已在投屏：点一下直接结束并恢复手机音量
                        CastManager.stop(context)
                    } else {
                        castScanTick++
                        castPickerOpen = true
                    }
                },
                skipMarked = skipMarker?.let { it.introEndMs > 0L || it.outroStartMs > 0L } ?: false,
                onSkipClick = { showSkipMenu = true }
            )
        }

        // ---------- 底部控制 ----------
        AnimatedVisibility(
            visible = controlsVisible && !inPip,
            enter = fadeIn() + slideInVertically { it },
            exit = fadeOut() + slideOutVertically { it },
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            BottomControls(
                isPlaying = isPlaying,
                positionMs = posAnim.value.toLong().coerceAtLeast(0L),
                durationMs = durationMs,
                bufferedMs = bufferedMs,
                speed = speed,
                showSpeedMenu = showSpeedMenu,
                ended = ended,
                isLandscape = isLandscape,
                showEpisodeNav = urls.size > 1,
                hasPrev = hasPrevItem,
                hasNext = hasNextItem,
                onPrev = { player.seekToPreviousMediaItem() },
                onNext = { player.seekToNextMediaItem() },
                onTogglePlay = {
                    // 记下这次点击是否会进入播放态（重播 or 继续播放）
                    val willPlay = ended || !player.isPlaying
                    if (ended) {
                        ended = false
                        player.seekTo(0)
                        player.play()
                    } else if (player.isPlaying) {
                        player.pause()
                    } else {
                        player.play()
                    }
                    // 点播放自动横屏：竖屏下手动点播放/重播，
                    // 直接切到横屏（与点击「横竖屏切换」按钮同效果）。
                    if (willPlay && !isLandscape) {
                        (context as? Activity)?.requestedOrientation =
                            ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                    }
                },
                onScrubStart = {
                    scrubbing = true
                    scrubPos = positionMs.toFloat()
                    uiScope.launch { posAnim.snapTo(scrubPos) }
                },
                onScrubChange = {
                    scrubPos = it
                    // 进度条直接跟手（snap，不走动画）；画面按节流实时 seek
                    uiScope.launch { posAnim.snapTo(it) }
                    val now = System.currentTimeMillis()
                    if (now - lastScrubSeekAt > 100) {
                        lastScrubSeekAt = now
                        player.seekTo(scrubPos.toLong())
                    }
                },
                onScrubEnd = {
                    // 松手精确落点；同步轮询值并 snap，避免进度条回跳
                    player.seekTo(scrubPos.toLong())
                    positionMs = scrubPos.toLong()
                    uiScope.launch { posAnim.snapTo(scrubPos) }
                    scrubbing = false
                },
                onSpeedClick = { showSpeedMenu = !showSpeedMenu },
                skipMarked = skipMarker?.let { it.introEndMs > 0L || it.outroStartMs > 0L } ?: false,
                onSkipClick = { showSkipMenu = true },
                onRotate = {
                    val activity = context as? Activity ?: return@BottomControls
                    activity.requestedOrientation =
                        if (isLandscape) ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                        else ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                }
            )
        }

        // ---------- 投屏设备选择面板 ----------
        // 放在播放页而不是跳去投屏页，是因为发起投屏时必须带上「此刻正在看的这一条」。
        // 面板里选完设备就直接推流，一步到位。
        if (castPickerOpen) {
            CastDeviceSheet(
                scanning = castScanning,
                devices = castDevices,
                castingTo = castCasting?.device?.friendlyName,
                onDismiss = { castPickerOpen = false },
                onRetry = { castScanTick++ },
                onStopCast = {
                    CastManager.stop(context)
                    castPickerOpen = false
                },
                onPick = { device ->
                    val src = CastManager.sourceOf(currentPath, headers)
                    if (src == null) {
                        errorText = "这条片源不支持投屏（仅支持网络链接与本地文件）"
                    } else {
                        CastManager.startCast(context, device, src, currentTitle)
                        castPickerOpen = false
                    }
                }
            )
        }

        // ---------- 倍速选择（小卡片从底部控制条上方弹出，spring 回弹） ----------
        // 不用 AnimatedVisibility：进出场动画改由 SpeedMenu 内部的
        // Animatable 进度驱动（graphicsLayer 逐帧绘制，不触发重组），
        // 玻璃层全程稳定采样、不掉帧。visible 只控制它的挂载与收起。
        SpeedMenu(
            visible = showSpeedMenu,
            anchorBackdrop = playerBackdrop,
            current = speed,
            onPick = { s ->
                speed = s
                player.setPlaybackSpeed(s)
                showSpeedMenu = false
                // 持久化：下次进播放器直接沿用，不用重设
                PlayerActivityHolder.scope.launch {
                    PlaybackSettingsStore.saveSpeed(context.applicationContext, s)
                }
            },
            onDismiss = { showSpeedMenu = false }
        )

        // ---------- 片头/片尾标记 ----------
        // visible 驱动进场/退场动画：弹窗常驻（if 包裹交给内部 mounted 控制），
        // 收起时播完退出动画再真正移出组合。
        SkipMenu(
            visible = showSkipMenu,
            showKey = showKey,
                marker = skipMarker,
                currentMs = positionMs,
                enabled = skipEnabled,
                onSetIntro = { ms ->
                    uiScope.launch {
                        SkipMarkerStore.update(
                            app, showKey, introEndMs = ms,
                            outroStartMs = skipMarker?.outroStartMs ?: 0L
                        )
                        skipMarker = SkipMarkerStore.markerOf(app, showKey)
                        // 刚标完就把本集的「已跳过」标记清掉，立即生效
                        introSkippedForItem = -1
                        showSkipMenu = false
                        skipToast = "已记住片头结束点"
                    }
                },
                onSetOutro = { ms ->
                    uiScope.launch {
                        SkipMarkerStore.update(
                            app, showKey, introEndMs = skipMarker?.introEndMs ?: 0L,
                            outroStartMs = ms
                        )
                        skipMarker = SkipMarkerStore.markerOf(app, showKey)
                        outroFiredForItem = -1
                        showSkipMenu = false
                        skipToast = "已记住片尾起点"
                    }
                },
                onClear = {
                    uiScope.launch {
                        SkipMarkerStore.clear(app, showKey)
                        skipMarker = null
                        showSkipMenu = false
                        skipToast = "已清除本剧标记"
                    }
                },
                onDismiss = { showSkipMenu = false }
        )

        // ---------- 跳过提示 ----------
        AnimatedVisibility(
            visible = skipToast != null,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(200)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 116.dp)
        ) {
            Surface(color = Color.Black.copy(alpha = 0.68f), shape = RoundedCornerShape(50)) {
                Text(
                    text = skipToast.orEmpty(),
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                )
            }
        }

        // ---------- 错误提示 ----------
        errorText?.let { msg ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.72f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { errorText = null },
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = msg,
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "点击任意处关闭",
                        color = Color.White.copy(alpha = 0.6f),
                        fontSize = 13.sp
                    )
                }
            }
        }
    }
}

// 把路径转成 ExoPlayer 能吃的 Uri：
// - http(s) 在线直链：直接 parse
// - content:// / file://：原样透传
// - 绝对路径：补 file://
private fun uriOf(path: String): Uri =
    if (path.startsWith("http://") || path.startsWith("https://") ||
        path.startsWith("content://") || path.startsWith("file://")
    ) {
        Uri.parse(path)
    } else {
        Uri.fromFile(File(path))
    }

// 落盘播放进度（suspend 版）。
private suspend fun savePosition(
    context: Context,
    path: String,
    title: String,
    player: ExoPlayer
) {
    val pos = player.currentPosition
    val dur = player.duration.coerceAtLeast(0L)
    // 重看处理已播到结尾 10 秒内，视为看完，把进度归零 —— 下次从头播
    val finalPos = if (dur > 0 && pos > dur - 10_000L) 0L else pos
    runCatching {
        PlaybackStore.save(context, path, title, finalPos, dur)
    }
}

// 顶部返回 + 标题（连播时附带「x/N」集数角标），顶部渐变遮罩保证白字可读。
@Composable
private fun TopBar(
    title: String,
    episodeLabel: String?,
    onBack: () -> Unit,
    // 投屏按钮。null = 不显示（如本地不支持投的片源）。
    // 传进来一个「是否正在投屏」的布尔值决定图标形态与颜色。
    castActive: Boolean,
    onCastClick: () -> Unit,
    // 片头/片尾标记入口；非 null 时显示右上角「三个点」菜单按钮。值为「是否已标记」用于高亮。
    skipMarked: Boolean? = null,
    onSkipClick: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color.Black.copy(alpha = 0.62f), Color.Transparent)
                )
            )
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // 返回（最左，尺寸对齐在线播放器）
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .clickable(onClick = onBack),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "返回",
                tint = Color.White,
                modifier = Modifier.size(22.dp)
            )
        }
        Spacer(Modifier.width(4.dp))
        // 标题 + 集数角标：整组占满剩余宽度（内容左对齐），
        // 这样右侧的投屏 / 三个点才会真正贴到右边缘，
        // 不会再出现「两个 weight 各占一半、按钮停在屏幕中间」的问题。
        Row(
            modifier = Modifier
                .weight(1f)
                .padding(end = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            if (episodeLabel != null) {
                Spacer(Modifier.width(6.dp))
                Text(
                    text = episodeLabel,
                    color = Color.White.copy(alpha = 0.85f),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color.White.copy(alpha = 0.16f))
                        .padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }
        }

        // ── 投屏按钮（位于三个点左侧一点点，无圆形背景）──
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .clickable(onClick = onCastClick),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (castActive) Icons.Rounded.CastConnected else Icons.Rounded.Cast,
                contentDescription = if (castActive) "投屏中，点击管理" else "投屏",
                tint = if (castActive) Color(0xFF0A84FF) else Color.White,
                modifier = Modifier.size(22.dp)
            )
        }

        // ── 三个点（片头/片尾标记入口，占据右上角最右）──
        if (onSkipClick != null && skipMarked != null) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onSkipClick),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.MoreVert,
                    contentDescription = "片头片尾",
                    tint = if (skipMarked) Color.White else Color.White.copy(alpha = 0.7f),
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

// 底部控制条：进度条 + 播放/暂停 + 快进快退 + 倍速 + 旋转。
@Composable
private fun BottomControls(
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    bufferedMs: Long,
    speed: Float,
    showSpeedMenu: Boolean,
    ended: Boolean,
    isLandscape: Boolean,
    showEpisodeNav: Boolean,
    hasPrev: Boolean,
    hasNext: Boolean,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onTogglePlay: () -> Unit,
    onScrubStart: () -> Unit,
    onScrubChange: (Float) -> Unit,
    onScrubEnd: () -> Unit,
    onSpeedClick: () -> Unit,
    onRotate: () -> Unit,
    // 已迁移到顶部三个点，保留参数以兼容调用方。
    skipMarked: Boolean? = null,
    onSkipClick: (() -> Unit)? = null
) {
    val total = durationMs.coerceAtLeast(1L)
    val fraction = (positionMs.toFloat() / total).coerceIn(0f, 1f)
    val bufferedFraction = (bufferedMs.toFloat() / total).coerceIn(0f, 1f)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f))
                )
            )
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(
                start = if (isLandscape) 20.dp else 12.dp,
                end = if (isLandscape) 20.dp else 12.dp,
                top = 8.dp,
                bottom = 8.dp
            )
    ) {
        // 尺寸/间距完全对齐在线播放器（AnimePlayScreen）：
        // - 进度条改为 6dp 细条（PlayerSeekBar），不再是 Material3 Slider 的粗轨道 + 大圆点；
        // - 按钮统一 36dp，图标 26~28dp，间隙 2~6dp；
        // - 横屏左右留白 20dp、竖屏 12dp，与在线播放器一致。
        if (isLandscape) {
            // —— 横屏：两行（上行 时间 + 进度条 + 时间；下行 按钮）——
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = fmt(positionMs), color = Color.White, fontSize = 12.sp,
                    // 等宽数字（tnum）：数字宽度固定，时间跳动不会把进度条挤得一长一短
                    style = TextStyle(fontFeatureSettings = "tnum"),
                    maxLines = 1, softWrap = false
                )
                Spacer(Modifier.width(8.dp))
                PlayerSeekBar(
                    fraction = fraction,
                    bufferedFraction = bufferedFraction,
                    onSeekPreview = { f -> onScrubChange(f * total) },
                    onSeek = { f -> onScrubChange(f * total); onScrubEnd() },
                    onScrubStart = onScrubStart,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = fmt(durationMs), color = Color.White, fontSize = 12.sp,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                    maxLines = 1, softWrap = false
                )
            }
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // 主按钮：播放/暂停（左，纯图标无浅灰圆形背景）
                // 横屏与在线播放器（AnimePlayScreen）完全一致：
                // 左侧只有暂停，不放「上一集」（在线横屏也没有）。
                Box(
                    modifier = Modifier.size(36.dp).clickable(onClick = onTogglePlay),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(imageVector = if (ended) Icons.Rounded.Replay10 else if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, contentDescription = if (isPlaying) "暂停" else "播放", tint = Color.White, modifier = Modifier.size(28.dp))
                }
                Spacer(Modifier.width(6.dp))
                Spacer(Modifier.weight(1f))
                // 倍速（右）
                Box(
                    modifier = Modifier.height(36.dp).clip(RoundedCornerShape(6.dp)).clickable(onClick = onSpeedClick).padding(horizontal = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(text = if (speed == speed.toInt().toFloat()) "${speed.toInt()}x" else "${speed}x", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.width(4.dp))
                if (showEpisodeNav) {
                    CircleIconButton(onClick = onNext, size = 36.dp) {
                        Icon(Icons.Rounded.SkipNext, contentDescription = "下一集", tint = Color.White.copy(alpha = if (hasNext) 1f else 0.32f), modifier = Modifier.size(26.dp))
                    }
                    Spacer(Modifier.width(4.dp))
                }
                // 横竖屏切换（最右）——图标改成与在线播放器一致的
                // 全屏/退出全屏（横屏时显示 FullscreenExit，点击回竖屏）
                CircleIconButton(onClick = onRotate, size = 36.dp) {
                    Icon(Icons.Rounded.FullscreenExit, contentDescription = "退出横屏", tint = Color.White, modifier = Modifier.size(22.dp))
                }
            }
        } else {
            // —— 竖屏：单行，与在线播放器一致 ——
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (showEpisodeNav) {
                    CircleIconButton(onClick = onPrev, size = 36.dp) {
                        Icon(Icons.Rounded.SkipPrevious, contentDescription = "上一集", tint = Color.White.copy(alpha = if (hasPrev) 1f else 0.32f), modifier = Modifier.size(26.dp))
                    }
                    Spacer(Modifier.width(2.dp))
                }
                if (showEpisodeNav) {
                    CircleIconButton(onClick = onNext, size = 36.dp) {
                        Icon(Icons.Rounded.SkipNext, contentDescription = "下一集", tint = Color.White.copy(alpha = if (hasNext) 1f else 0.32f), modifier = Modifier.size(26.dp))
                    }
                    Spacer(Modifier.width(2.dp))
                }
                // 主按钮：播放/暂停（紧贴时间左侧，纯图标无浅灰圆形背景）
                Box(
                    modifier = Modifier.size(36.dp).clickable(onClick = onTogglePlay),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(imageVector = if (ended) Icons.Rounded.Replay10 else if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, contentDescription = if (isPlaying) "暂停" else "播放", tint = Color.White, modifier = Modifier.size(28.dp))
                }
                Spacer(Modifier.width(2.dp))
                // 当前时间（紧贴暂停右侧）
                Text(
                    text = fmt(positionMs), color = Color.White, fontSize = 12.sp,
                    // 等宽数字（tnum）：数字宽度固定，时间跳动不会把进度条挤得一长一短
                    style = TextStyle(fontFeatureSettings = "tnum"),
                    maxLines = 1, softWrap = false
                )
                Spacer(Modifier.width(6.dp))
                // 进度条（弹性占满中间，两侧时间不会被挤出）
                PlayerSeekBar(
                    fraction = fraction,
                    bufferedFraction = bufferedFraction,
                    onSeekPreview = { f -> onScrubChange(f * total) },
                    onSeek = { f -> onScrubChange(f * total); onScrubEnd() },
                    onScrubStart = onScrubStart,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(6.dp))
                // 总时长
                Text(
                    text = fmt(durationMs), color = Color.White, fontSize = 12.sp,
                    style = TextStyle(fontFeatureSettings = "tnum"),
                    maxLines = 1, softWrap = false
                )
                Spacer(Modifier.width(2.dp))
                // 倍速（靠右）
                Box(
                    modifier = Modifier.height(36.dp).clip(RoundedCornerShape(6.dp)).clickable(onClick = onSpeedClick).padding(horizontal = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(text = if (speed == speed.toInt().toFloat()) "${speed.toInt()}x" else "${speed}x", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.width(2.dp))
                // 横竖屏切换（最右）——竖屏显示 Fullscreen，与在线播放器一致
                CircleIconButton(onClick = onRotate, size = 36.dp) {
                    Icon(Icons.Rounded.Fullscreen, contentDescription = "进入横屏", tint = Color.White, modifier = Modifier.size(22.dp))
                }
            }
        }
    }
}

// 倍速选择：贴着底部控制条上方右侧弹出的小卡片，竖排 2 列 × 3 行胶囊。
// （倍速按钮就在控制条右端，从按钮正上方弹出最顺手）
//
// 两项改动：
// 1. 卡片改成 AppDialog 同款白色毛玻璃（与片头/片尾卡片一致）。
// 2. 进出场改为 spring 驱动的 progress，动画从「整块淡入淡出」变成
// 「从锚点弹出 + 轻微回弹」，丝滑且与玻璃渲染同步。
//
// 为什么不用 AnimatedVisibility
// AnimatedVisibility 的进入动画期间子树是「逐帧插入」的，玻璃层在动画过程中
// 会被反复重建，容易掉帧、也拿不到稳定的采样源。这里改为：自己持有
// mounted 状态 + Animatable 进度，进度驱动缩放/透明度/位移（全在
// graphicsLayer 里，不触发重组），动画播完才卸载 —— 全程一帧不落。
@Composable
private fun SpeedMenu(
    visible: Boolean,
    anchorBackdrop: Backdrop?,
    current: Float,
    onPick: (Float) -> Unit,
    onDismiss: () -> Unit
) {
    val rows = SPEED_STEPS.chunked(2)
    // 按用户要求：圆角与搜索框一致（5dp），纯白卡片、黑色字体
    val cardShape = RoundedCornerShape(5.dp)

    // 进出场进度：0 = 收起（缩小+透明+下移），1 = 展开
    val progress = remember { Animatable(0f) }
    var mounted by remember { mutableStateOf(false) }

    // iOS 招牌缓动：进场快、收尾柔（与播放页转场同一条曲线）
    val iosEasing = remember { CubicBezierEasing(0.32f, 0.72f, 0f, 1f) }

    LaunchedEffect(visible) {
        if (visible) {
            mounted = true
            // 进场用 spring：轻微过冲 → 有"弹出来"的手感，不是生硬的位移
            progress.animateTo(1f, spring(dampingRatio = 0.72f, stiffness = 380f))
        } else if (mounted) {
            // 出场用 tween：收得干净利落，不要弹
            progress.animateTo(0f, tween(durationMillis = 180, easing = iosEasing))
            mounted = false
        }
    }
    if (!mounted) return

    val p = progress.value

    Box(
        modifier = Modifier
            .fillMaxSize()
            // 遮罩：跟随进度淡入淡出（对齐弹窗的 0.10 轻微压暗）
            .background(Color.Black.copy(alpha = 0.10f * p))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onDismiss() },
        contentAlignment = Alignment.CenterEnd
    ) {
        // 变换层与玻璃层分离：
        // graphicsLayer 会创建独立渲染图层，若直接套在 drawBackdrop 的节点上，
        // 缩放/alpha 会作用到玻璃的采样结果上 —— 动画期间玻璃被压暗、采样错位。
        // 正确做法：外层 Box 只负责动画变换，内层 Box 专做玻璃绘制，
        // 采样发生在自己的坐标系里，不受父层变换干扰。
        // 位置/尺寸与在线播放器倍速弹窗完全一致：垂直居中、右侧 24dp。
        Box(
            modifier = Modifier
                .padding(end = 24.dp)
                .graphicsLayer {
                    // 从 0.86 弹到 1 —— 缩放中心放在右下角（贴着倍速按钮的方向）
                    transformOrigin = TransformOrigin(1f, 1f)
                    scaleX = 0.86f + 0.14f * p
                    scaleY = 0.86f + 0.14f * p
                    // 从下方 12dp 处上浮，形成"从按钮里冒出来"的位移
                    translationY = (1f - p) * 12.dp.toPx()
                    alpha = p.coerceIn(0f, 1f)
                }
        ) {
            Box(
                modifier = Modifier
                    // 纯白卡片 + 5dp 圆角（与搜索框、片头片尾卡片一致），
                    // 去掉毛玻璃与高光描边 —— 用户明确要纯白底、黑字
                    .shadow(16.dp, cardShape, clip = false)
                    .clip(cardShape)
                    .background(Color.White)
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { }
            ) {
            // ---- 内容层 ----
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "播放速度",
                    color = Color(0xFF1C1C1E),
                    fontSize = 11.sp,
                    letterSpacing = 1.sp
                )
                Spacer(Modifier.height(10.dp))
                rows.forEachIndexed { rowIndex, rowItems ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        rowItems.forEach { s ->
                            val active = kotlin.math.abs(s - current) < 0.01f
                            Box(
                                modifier = Modifier
                                    .width(52.dp)
                                    // 选项灰底圆角与搜索框一致（5dp）
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(
                                        if (active) Color(0xFF0A84FF)
                                        else Color.Black.copy(alpha = 0.06f)
                                    )
                                    .clickable { onPick(s) }
                                    .padding(vertical = 9.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (s == s.toInt().toFloat()) "${s.toInt()}.0x" else "${s}x",
                                    color = if (active) Color.White else Color(0xFF1C1C1E),
                                    fontSize = 13.sp,
                                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
                                )
                            }
                        }
                    }
                    if (rowIndex < rows.lastIndex) Spacer(Modifier.height(8.dp))
                }
                }
            }
        }
    }
}

// 片头/片尾标记卡片。
//
// 交互设计取舍：不做「自动识别 OP/ED」—— 音频指纹方案体积大、番剧覆盖差，
// 启发式（黑场/静音）误判率高，跳过正片会非常恼人。改成用户标一次、
// 整部剧永久生效：同一部剧的 OP 时长是固定的，这个方案准确率 100% 且零误伤。
@Composable
internal fun SkipMenu(
    visible: Boolean,
    showKey: String,
    marker: SkipMarker?,
    currentMs: Long,
    enabled: Boolean,
    onSetIntro: (Long) -> Unit,
    onSetOutro: (Long) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit
) {
    // 按用户要求改成「纯白卡片 + 5dp 圆角」（与「推荐」按钮圆角一致）：
    // 卡片底 Color.White（不透明，去掉原先的白纱/毛玻璃）
    // 圆角 28dp → 5dp
    // 描边去掉（纯白卡不需要高光边）
    // 之前那套毛玻璃是 fix99 的做法，用户明确要纯白，这里整体换掉。
    val cardShape = RoundedCornerShape(5.dp)

    // 进出场动画（用户要求：流畅丝滑、节奏不能快）：
    // 进场 spring（近临界阻尼 0.85 / 260，丝滑收敛、不炸不跳）；
    // 收场 tween 240ms + App 统一的 iOS 缓动，播完才卸载。
    // 卡片：缩放 0.9→1 + 上浮 8dp + 淡入；遮罩透明度同步跟进。
    val progress = remember { Animatable(0f) }
    var mounted by remember { mutableStateOf(false) }
    val iosEasing = remember { CubicBezierEasing(0.32f, 0.72f, 0f, 1f) }

    LaunchedEffect(visible) {
        if (visible) {
            mounted = true
            progress.animateTo(1f, spring(dampingRatio = 0.85f, stiffness = 260f))
        } else if (mounted) {
            progress.animateTo(0f, tween(durationMillis = 240, easing = iosEasing))
            mounted = false
        }
    }
    if (!mounted) return
    val p = progress.value

    Box(
        modifier = Modifier
            .fillMaxSize()
            // 遮罩：对齐弹窗的 0.10 轻微压暗（原来是 0.28，压得太黑），随动画淡入淡出
            .background(Color.Black.copy(alpha = 0.10f * p))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onDismiss() },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .width(272.dp)
                .graphicsLayer {
                    // 缩放中心在卡片中央；从下方 8dp 处上浮，与倍速弹窗同一家族的手感
                    scaleX = 0.9f + 0.1f * p
                    scaleY = 0.9f + 0.1f * p
                    translationY = (1f - p) * 8.dp.toPx()
                    alpha = p.coerceIn(0f, 1f)
                }
                .shadow(16.dp, cardShape, clip = false)
                .clip(cardShape)
                .background(Color.White)
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { }
        ) {
            // ---- 内容层 ----
            // 垂直padding 16→12、标题区间距 12→8：卡片整体再收 8dp，
            // 横屏小屏上不会再上下溢出屏幕。
            Column(
                modifier = Modifier
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "片头 / 片尾",
                    color = Color(0xFF1C1C1E),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = showKey.ifBlank { "本剧" },
                    color = Color(0xFF1C1C1E).copy(alpha = 0.5f),
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(8.dp))

                if (!enabled) {
                    // 开关关着时也要能标记（标记是持久数据，开关只是控制自不自动跳），
                    // 但要明确告诉用户怎么让它生效，否则会以为功能坏了。
                    Text(
                        text = "自动跳过当前为关闭状态，可先标记，再到设置里开启",
                        color = Color(0xFFB26A00),
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        modifier = Modifier.padding(bottom = 6.dp)
                    )
                }

                SkipActionRow(
                    label = "记住片头结束点",
                    valueMs = marker?.introEndMs ?: 0L,
                    hint = "播放到片头刚结束时点这里",
                    accent = Color(0xFF0A84FF),
                    onClick = { onSetIntro(currentMs) }
                )
                Spacer(Modifier.height(6.dp))
                SkipActionRow(
                    label = "记住片尾起点",
                    valueMs = marker?.outroStartMs ?: 0L,
                    hint = "播放到片尾曲开始时点这里",
                    accent = Color(0xFF30D158),
                    onClick = { onSetOutro(currentMs) }
                )

                if ((marker?.introEndMs ?: 0L) > 0L || (marker?.outroStartMs ?: 0L) > 0L) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "清除本剧标记",
                        color = Color(0xFFFF453A),
                        fontSize = 13.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(5.dp))
                            .clickable(onClick = onClear)
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }

                Spacer(Modifier.height(6.dp))
                Text(
                    text = "当前进度 ${fmt(currentMs)}",
                    color = Color(0xFF1C1C1E).copy(alpha = 0.42f),
                    fontSize = 11.sp
                )
            }
        }
    }
}

// 片头/片尾卡片里的一行操作（左侧说明 + 右侧已记时间）。
@Composable
private fun SkipActionRow(
    label: String,
    valueMs: Long,
    hint: String,
    accent: Color,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            // 行圆角同步改成 5dp，与整卡一致（原 12dp）
            .clip(RoundedCornerShape(5.dp))
            .background(if (valueMs > 0L) accent.copy(alpha = 0.18f) else Color.Black.copy(alpha = 0.06f))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                color = Color(0xFF1C1C1E),
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = hint,
                color = Color(0xFF1C1C1E).copy(alpha = 0.45f),
                fontSize = 10.sp
            )
        }
        Text(
            text = if (valueMs > 0L) fmt(valueMs) else "未设置",
            color = if (valueMs > 0L) accent else Color(0xFF1C1C1E).copy(alpha = 0.4f),
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

// 音量/亮度拖动时居中的提示气泡。
// 用户要求：调音量弹出弹窗后调亮度，音量弹窗消失、亮度弹窗出现，
// 都要有进场/出厂动画。用 AnimatedVisibility 驱动：
// 进场淡入 + 轻微放大，退场淡出 + 轻微缩小（节奏 140/200ms，快而不突兀）。
// 退场期间记住最后的内容，避免气泡闪回「0%」。
@Composable
internal fun GuardOverlay(
    label: String,
    value: Float,
    visible: Boolean,
    modifier: Modifier = Modifier
) {
    var lastLabel by remember { mutableStateOf(label) }
    var lastValue by remember { mutableStateOf(value) }
    SideEffect {
        if (visible) {
            lastLabel = label
            lastValue = value
        }
    }
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(animationSpec = tween(140, easing = FastOutSlowInEasing)) +
            scaleIn(animationSpec = tween(200, easing = FastOutSlowInEasing), initialScale = 0.92f),
        exit = fadeOut(animationSpec = tween(140, easing = FastOutSlowInEasing)) +
            scaleOut(animationSpec = tween(200, easing = FastOutSlowInEasing), targetScale = 0.92f),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(Color.Black.copy(alpha = 0.62f))
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(text = lastLabel, color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp)
            Spacer(Modifier.height(6.dp))
            Text(
                text = "${(lastValue.coerceIn(0f, 1f) * 100).toInt()}%",
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.Medium
            )
            Spacer(Modifier.height(6.dp))
            // 简易进度条
            Box(
                modifier = Modifier
                    .width(110.dp)
                    .height(3.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.25f))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(lastValue.coerceIn(0f, 1f))
                        .fillMaxHeight()
                        .background(Color.White)
                )
            }
        }
    }
}

// 半透明圆形图标按钮。
@Composable
private fun CircleIconButton(
    onClick: () -> Unit,
    size: Dp = 40.dp,
    content: @Composable () -> Unit
) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

// 时长格式化：mm:ss（超过 1 小时给 h:mm:ss）。
private fun fmt(ms: Long): String {
    if (ms <= 0) return "00:00"
    val total = ms / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) {
        "%d:%02d:%02d".format(h, m, s)
    } else {
        "%02d:%02d".format(m, s)
    }
}

// 投屏设备选择面板。
//
// 从底部弹出的白色圆角面板（不用 Dialog，避免盖住播放画面时还要处理窗口层级）。
// 三种形态：正在投屏（显示当前设备 + 停止按钮）/ 扫描中 / 设备列表（含空态）。
@Composable
internal fun CastDeviceSheet(
    scanning: Boolean,
    devices: List<DlnaDevice>,
    castingTo: String?,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
    onStopCast: () -> Unit,
    onPick: (DlnaDevice) -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.55f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onDismiss() },
        contentAlignment = Alignment.BottomCenter
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                // 弹窗加高：占屏幕约 55%，底部对齐 → 面板顶部到「详情」按钮下方一点点
                .fillMaxHeight(0.55f)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { },
            color = Color.White,
            shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(horizontal = 18.dp, vertical = 16.dp)
            ) {
                // 标题行：只保留标题（右上角「重新扫描」图标已删除，改到空态中间放黑色重新加载按钮）
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AppText(
                        text = if (castingTo != null) "正在投屏" else "选择投屏设备",
                        size = 16f,
                        weight = FontWeight.SemiBold,
                        color = Color(0xFF1C1C1E),
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(Modifier.height(12.dp))

                when {
                    // 已在投屏：只显示当前设备与「停止投屏」
                    castingTo != null -> {
                        AppRowCard(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color(0xFF0A84FF).copy(alpha = 0.12f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = CastScreenIcon,
                                        contentDescription = null,
                                        tint = Color(0xFF0A84FF),
                                        modifier = Modifier.size(21.dp)
                                    )
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    AppText(
                                        text = castingTo,
                                        size = 15f,
                                        weight = FontWeight.Medium,
                                        color = Color(0xFF1C1C1E),
                                        maxLines = 1
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    AppText(
                                        text = "手机已静音，声音从电视播出",
                                        size = 12f,
                                        color = Color(0xFF8A8A8E),
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp)
                                .clip(RoundedCornerShape(5.dp))
                                .background(Color(0xFFF2F2F7))
                                .clickable(onClick = onStopCast),
                            contentAlignment = Alignment.Center
                        ) {
                            AppText(
                                text = "停止投屏",
                                size = 15f,
                                weight = FontWeight.Medium,
                                color = Color(0xFFFF3B30)
                            )
                        }
                    }

                    // 扫描中：弹窗加高后，加载圈与文案在剩余空间中垂直居中
                    scanning -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            CircularProgressIndicator(
                                // 与投屏页统一：加载圈用黑色
                                color = Color(0xFF1C1C1E),
                                strokeWidth = 2.5.dp,
                                modifier = Modifier.size(30.dp)
                            )
                            Spacer(Modifier.height(14.dp))
                            AppText(
                                text = "正在搜索同一 WiFi 下的设备…",
                                size = 13.5f,
                                color = Color(0xFF8A8A8E),
                                textAlign = TextAlign.Center
                            )
                        }
                    }

                    // 扫到了设备
                    devices.isNotEmpty() -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 320.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            devices.forEach { device ->
                                AppRowCard(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onPick(device) }
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 13.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(38.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(Color(0xFF0A84FF).copy(alpha = 0.12f)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = CastScreenIcon,
                                                contentDescription = null,
                                                tint = Color(0xFF0A84FF),
                                                modifier = Modifier.size(21.dp)
                                            )
                                        }
                                        Spacer(Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            AppText(
                                                text = device.friendlyName,
                                                size = 15f,
                                                weight = FontWeight.Medium,
                                                color = Color(0xFF1C1C1E),
                                                maxLines = 1
                                            )
                                            if (device.subtitle.isNotBlank()) {
                                                Spacer(Modifier.height(2.dp))
                                                AppText(
                                                    text = device.subtitle,
                                                    size = 12f,
                                                    color = Color(0xFF8A8A8E),
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 空态：文案居中，中间放黑色「重新加载」按钮（替代原右上角图标）
                    else -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            AppText(
                                text = "没有找到可投屏的设备",
                                size = 14.5f,
                                weight = FontWeight.Medium,
                                color = Color(0xFF1C1C1E),
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(8.dp))
                            AppText(
                                text = "请确认电视已开机，并与手机连接同一 WiFi",
                                size = 12.5f,
                                color = Color(0xFF8A8A8E),
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(24.dp))
                            // 黑色背景「重新加载」按钮，圆角与推荐按钮一致（5dp）
                            Box(
                                modifier = Modifier
                                    .width(160.dp)
                                    .height(44.dp)
                                    .clip(RoundedCornerShape(5.dp))
                                    .background(Color(0xFF1C1C1E))
                                    .clickable(onClick = onRetry),
                                contentAlignment = Alignment.Center
                            ) {
                                AppText(
                                    text = "重新加载",
                                    size = 15f,
                                    weight = FontWeight.Medium,
                                    color = Color.White
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
