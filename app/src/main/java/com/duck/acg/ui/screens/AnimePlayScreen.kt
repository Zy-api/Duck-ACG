package com.duck.acg.ui.screens

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.view.WindowManager
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowBackIos
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Star
import com.duck.acg.R
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.blur.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.drawBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.blur.blur
import com.duck.acg.data.SkipMarker
import com.duck.acg.data.SkipMarkerStore
import com.duck.acg.data.PlaybackSettingsStore
import com.duck.acg.data.dlna.CastManager
import com.duck.acg.data.dlna.CastState
import com.duck.acg.data.dlna.DlnaDevice
import com.duck.acg.data.dlna.SsdpDiscovery
import com.duck.acg.data.dlna.isCasting
import com.duck.acg.player.CastDeviceSheet
import com.duck.acg.player.GuardOverlay
import com.duck.acg.player.SkipMenu
import com.duck.acg.player.pointerInputGestures
import com.duck.acg.ui.lens
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.duck.acg.AppViewModel
import com.duck.acg.data.MemberShip
import com.duck.acg.data.ResourceItem
import com.duck.acg.data.WatchHistoryStore
import com.duck.acg.data.PlaybackProgressStore
import com.duck.acg.data.LastPlaybackStore
import com.duck.acg.data.LastPlayback
import com.duck.acg.player.PlaybackHub
import com.duck.acg.player.PlaybackTuning
import com.duck.acg.player.PlaybackTrace
import com.duck.acg.data.ContinueWatchingStore
import com.duck.acg.data.kazumi.AnimePlaySession
import com.duck.acg.data.kazumi.BrowseSession
import coil.compose.AsyncImage
import com.duck.acg.data.kazumi.KazumiEngine
import com.duck.acg.data.kazumi.KazumiRule
import com.duck.acg.data.kazumi.KazumiRules
import com.duck.acg.data.kazumi.NiviiClient
import com.duck.acg.data.kazumi.PlayEpisode
import com.duck.acg.data.kazumi.PlayRoad
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import com.duck.acg.data.dongpian.DongpianEngine
import com.duck.acg.data.dongpian.DongpianCard
import com.duck.acg.data.dongpian.DongpianPrefetcher
import com.duck.acg.data.dongpian.buildDongpianRoads
import com.duck.acg.data.dongpian.cleanGenreTags
import com.duck.acg.data.dongpian.DEFAULT_LINE
import com.duck.acg.data.dongpian.TARGET_LINES
import com.duck.acg.ui.theme.LocalThemeStyle
import com.duck.acg.ui.theme.TabSelectedGray
import com.duck.acg.data.THEME_IOS
import com.duck.acg.data.THEME_MIUIX
import com.duck.acg.data.VideoEnhance
import com.duck.acg.ui.AppDialog
import com.duck.acg.ui.DialogScrimAlpha
import com.duck.acg.ui.AppText
import com.duck.acg.ui.LoadFailedState
import com.duck.acg.ui.ButtonCorner
import com.duck.acg.ui.DialogPopupShell
import com.duck.acg.ui.IosDialog
import com.duck.acg.ui.M3DialogCard
import com.duck.acg.ui.ThemedSwitch
import com.duck.acg.ui.BackTopBar
import com.duck.acg.data.AnimeFavoriteStore
import com.duck.acg.data.FollowedAnimeStore
import com.duck.acg.ui.pressScaleClickable
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.Image
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import com.duck.acg.data.Comment
import com.duck.acg.data.CommentApi
import com.duck.acg.ui.Avatar
import com.duck.acg.ui.AppTextField
import kotlinx.coroutines.withTimeoutOrNull

// 在播放页上下文里执行，抠出页面里已经出现的播放直链。
//
// baimao 这类站点不会把 m3u8 写进 HTML 源码，而是页面加载后由 JS 注入到
// `iframe[src]?...url=<m3u8>`，或挂在 JS 变量上。所以必须在页面里实时读 DOM。
// 返回 JSON 数组字符串（WebView 的 evaluateJavascript 只会回传字面量）。
private const val GRAB_DIRECT_JS = """
(function(){
  var out = [];
  var seen = {};
  function add(u){
    if(!u) return;
    if(u.indexOf('//') === 0) u = 'https:' + u;
    if(!/^https?:/i.test(u)) return;
    if(!/\.(m3u8|mp4|flv)(\?|#|$)/i.test(u)) return;
    if(seen[u]) return;
    seen[u] = 1; out.push(u);
  }
  // 1) iframe src 的 url= 参数（baimao 系的主要写法）
  var ifs = document.querySelectorAll('iframe');
  for (var i = 0; i < ifs.length; i++) {
    var s = ifs[i].getAttribute('src') || '';
    var m = s.match(/[?&]url=([^&]+)/);
    if (m) { try { add(decodeURIComponent(m[1])); } catch(e) { add(m[1]); } }
  }
  // 2) 视频元素
  var vs = document.querySelectorAll('video, video source');
  for (var j = 0; j < vs.length; j++) { add(vs[j].currentSrc || vs[j].src); }
  // 3) 整页 HTML 里裸露的 m3u8/mp4/flv
  var html = document.documentElement.outerHTML || '';
  var re = /(https?:)?\/\/[^"'\s<>\\]+?\.(?:m3u8|mp4|flv)[^"'\s<>\\]*/gi, mm;
  while ((mm = re.exec(html)) !== null) { add(mm[0]); }
  return JSON.stringify(out);
})()
"""

@OptIn(ExperimentalLayoutApi::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun AnimePlayScreen(
    vm: AppViewModel,
    onBack: () -> Unit,
    onOpenPlay: () -> Unit = {}
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val title = AnimePlaySession.title.ifBlank { "影视" }
    val cover = AnimePlaySession.cover
    val query = AnimePlaySession.query.ifBlank { title }
    // 全局网络状态：没网时直接显示「加载失败」占位，不再傻等解析超时
    val net by vm.netState.collectAsState()

    // 默认源一律选列表第一个（KazumiRules.all[0] = ZEY4K）。
    // 用户定稿：动漫 / 电影 / 电视剧统一「哪个排第一就选第一个」，
    // 不再按会员档位钳制、也不再记上次会话的源。
    // dongpian 路由（电影/电视剧）ruleIndex 仅占位 0 —— 那些走 DongpianEngine。
    var ruleIndex by remember { mutableIntStateOf(0) }
    // 默认播放引擎：动漫（含 dongpian 动漫）一律走 Kazumi 第一个源 ZEY4K，
    // 只有电影 / 电视剧才走 dongpian 官方线路。
    // 用户定稿「哪个排第一就选第一个」：动漫列表第一个是 ZEY4K，
    // 若 dongpian 动漫仍走官方线路，ZEY4K 就不会被选中 —— 故此处排除动漫。
    var useDongpian by remember {
        mutableStateOf(
            AnimePlaySession.isDongpian && !AnimePlaySession.isDongpianAnime &&
                !AnimePlaySession.isTheaterAnime
        )
    }
    // dongpian 打开时 query 是 variantId（av_…），Kazumi 规则搜不了它 ——
    // 切规则时改用片名检索（见下方 Chip.onClick 里的 effectiveQuery 回写）。
    // 剧场版动画按动漫走 Kazumi 源（ZEY4K 等），首帧就得用片名而非 variantId 搜，
    // 否则 ZEY4K 拿 av_… 去搜必然空 → 用户看到「没找到」。
    var effectiveQuery by remember {
        mutableStateOf(
            if (AnimePlaySession.isTheaterAnime && query.startsWith("av_")) title else query
        )
    }
    // 默认源线路一律从第 0 条开始（第一条播放源），不再按上次会话的线路初始化。
    var roadIndex by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()

    // ---- 会员状态 ----
    // 会员状态由登录/启动时设置，页面切换只读取，不重新 verify 覆盖
    var memberActive by remember { mutableStateOf(MemberShip.isActive()) }
    // 免登录未登录用户不能观看：播放区显示蓝底「未登录」，所有起播入口都拦下
    val user by vm.currentUser.collectAsState()
    var memberTick by remember { mutableStateOf(0) } // 手动刷新用
    // 看广告解锁：非会员点「看广告解锁」时记住想看的集，
    // 激励视频奖励到账后自动起播该集（null = 起播当前选中集/第一集）
    var pendingUnlockEp by remember { mutableStateOf<PlayEpisode?>(null) }

    // ---- 追番状态 ----
    // followKey 用归一化剧名（与播放器的剧名归一化、追番列表的去重键完全一致），
    // 这样「第5集」和「第6集」在追番判定上是同一部。title 会随当前集变化，
    // 所以 key 必须 remember 住 title 而不是每次现算（现算会在标题变化时抖动）。
    val followKey = remember(title) { FollowedAnimeStore.keyOf(title) }
    val followedList by remember { FollowedAnimeStore.flow(context.applicationContext) }
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val followed = remember(followedList, followKey) {
        followKey.isNotBlank() && followedList.any { it.key == followKey }
    }
    // 记住本次解析出的「剧集页地址」。
    // 旧逻辑：收藏/追番写入的是 AnimePlaySession.startUrl，而首页、追番页
    // 打开播放时 startUrl 都是空的 —— 结果每次进来都得按剧名重新 search，
    // 明明已经对接过却还要再搜一遍，非常慢。
    // 现在取到 usablePageUrl 后回写到这个 state，星标写入时用它；
    // 下次从收藏页进入 startUrl 就有值，直接走 detail，不再搜索。
    var resolvedPageUrl by remember { mutableStateOf(AnimePlaySession.startUrl) }
    var roads by remember { mutableStateOf<List<PlayRoad>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    // 下拉刷新计数：每次 +1 让下面的 LaunchedEffect 重跑，重新拉剧集。
    var refreshTick by remember { mutableIntStateOf(0) }
    var message by remember { mutableStateOf("正在匹配片源…") }
    var sniffing by remember { mutableStateOf(false) }
    var selectedEp by remember { mutableStateOf<PlayEpisode?>(null) }
    // 同集重复起播去重：日志显示「用户点击」与「自动起播」会在同一
    // 几十毫秒内各触发一次 playEpisode，后一次会取消前一次并重启 WebView 加载，
    // 等于把嗅探白做一遍。记录最近一次起播的集地址 + 时间，600ms 内同集直接忽略。
    var lastPlayEpUrl by remember { mutableStateOf("") }
    var lastPlayAtMs by remember { mutableLongStateOf(0L) }
    // 记住当前选中的集数序号：切换播放规则/线路后，用它在新 roads 里
    // 重新定位同一集，避免「换了线路选集就掉选中、背景变白」。
    var selectedEpIndex by remember { mutableIntStateOf(-1) }
    var sniffKey by remember { mutableIntStateOf(0) }
    // 命中预加载缓存的自动起播标记（playEpisode 声明在后面，需延后调用）。
    // 布尔改计数器：true→true 不会重新触发 LaunchedEffect，
    // 续播恢复与「自动选第一集」两条通道交错时会丢触发；单调递增的
    // tick 每次置待播都必定重新触发一次。
    var autoPlayTick by remember { mutableIntStateOf(0) }
    // 源自动回退标记：ZEY4K2 目标站限频(429209)时自动切 ZEY4K，只切一次。
    var sourceFallbackUsed by remember { mutableStateOf(false) }
    val pageRef = remember { AtomicReference("") }
    val pendingLoad = remember { AtomicReference("") }

    // 嵌入式播放器状态
    var playerMediaUrl by remember { mutableStateOf<String?>(null) }
    // 当前 playerMediaUrl 实际所属的集 URL（与地址同一帧赋值）。
    // 解析是异步的：用户点完新集到直链回来之间有窗口，这期间
    // selectedEp/currentEpUrl 已是新集而播放器还在播旧集。续播保存、
    // 进度落账都以它为准，杜绝「高亮第N集、播的是第1集」的错位快照。
    var mediaEpUrl by remember { mutableStateOf("") }
    var playerHeaders by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    // 直链片源的原始 master 地址（用于后台解析最高画质变体）
    var directUrl by remember { mutableStateOf("") }
    var directReferer by remember { mutableStateOf("") }
    // 变体切换时用于恢复播放位置（ms）
    val pendingResumeMs = remember { java.util.concurrent.atomic.AtomicLong(0L) }
    var sniffMode by remember { mutableStateOf("play") } // play | download
    // 服务端解析（抠明文直链）用的协程作用域与任务句柄：换集时取消上一单，
    // 避免旧解析结果把新选的集数覆盖掉。
    var resolveJob by remember { mutableStateOf<Job?>(null) }
    // WebView 页面加载完后用 JS 就地抠出的直链（见 WebViewClient.onPageFinished）。
    // 与 sniffer 互补：sniffer 抓的是网络请求，这里抓的是 DOM 里 JS 注入的地址。
    val grabbedUrls = remember { androidx.compose.runtime.mutableStateOf<List<String>>(emptyList()) }

    // 装填后连续几轮执行 GRAB_DIRECT_JS，直到抠到地址或轮次用尽。
    fun grabPoll(wv: android.webkit.WebView, round: Int = 0) {
        if (round > 16) return
        wv.evaluateJavascript(GRAB_DIRECT_JS) { raw ->
            val list = parseGrabbedUrls(raw)
            if (list.isNotEmpty()) {
                grabbedUrls.value = list
            } else if (round < 16) {
                wv.postDelayed({ grabPoll(wv, round + 1) }, 500)
            }
        }
    }
    // 播放器控制状态
    var episodesExpanded by remember { mutableStateOf(false) }
    var ascending by remember { mutableStateOf(true) }

    // 播放页改版：详情 / 讨论 页签 + 播放源底部抽屉
    var detailTab by remember { mutableStateOf("详情") }

    // 评论区状态（持久于整个播放页作用域，切换「详情/讨论」页签不丢失）
    var commentText by remember { mutableStateOf("") }
    var comments by remember { mutableStateOf<List<Comment>>(emptyList()) }
    var commentLoading by remember { mutableStateOf(false) }
    var commentPosting by remember { mutableStateOf(false) }
    val commentListState = rememberLazyListState()

    // 切到「讨论」页签时拉取该作品的评论；停留期间每 4 秒轮询一次，
    // 别人刚发的评论会像微信一样自动浮现（跨账号互相可见）。
    LaunchedEffect(detailTab) {
        if (detailTab != "讨论") return@LaunchedEffect
        val key = AnimePlaySession.commentKey
        commentLoading = true
        comments = CommentApi.listComments(context, key)
        commentLoading = false
        // 实时轮询：切走「讨论」时 LaunchedEffect 会取消本协程，while 循环随之停止。
        while (true) {
            delay(4000)
            val fresh = CommentApi.listComments(context, key)
            // 拉取失败时保留上次结果，避免空列表把已有评论刷没
            if (fresh.isNotEmpty() || comments.isEmpty()) comments = fresh
        }
    }

    // 发布评论：成功后清空输入框并滚动到底部。
    fun postCommentNow() {
        val text = commentText.trim()
        if (text.isBlank() || commentPosting) return
        commentPosting = true
        scope.launch {
            val res = CommentApi.postComment(context, AnimePlaySession.commentKey, text)
            commentPosting = false
            if (res.isSuccess) {
                val c = res.getOrNull()
                if (c != null) {
                    comments = comments + c
                    commentText = ""
                    commentListState.scrollToItem(maxOf(0, comments.size - 1))
                }
                vm.showMessage("评论已发布")
            } else {
                vm.showMessage(res.exceptionOrNull()?.message ?: "评论发布失败")
            }
        }
    }
    var showSourceDrawer by remember { mutableStateOf(false) }
    // 选集抽屉：页面上只留「展开选集」按钮，点击后底部弹出集数
    var showEpisodeDrawer by remember { mutableStateOf(false) }
    // 播放页改版：动漫元数据（年份/类型/评分/热度），从 Nivii 云端拉取后写入
    var metaYear by remember { mutableStateOf("") }
    var metaGenre by remember { mutableStateOf("") }
    var metaRating by remember { mutableStateOf("") }
    var metaHot by remember { mutableStateOf("") }
    var metaArea by remember { mutableStateOf("") }
    // 播放页改版进入播放页即尝试从 Nivii 云端拉动漫元数据（年份/类型/评分/热度）。
    // 仅当当前为 Nivii 源（sourceKey 非空，如 ZEY4K/ZEY4K2）时才拉；dongpian 官方线路
    // 不拉（其年份由 AnimePlaySession 带入）。拉不到或超时则保持空，详情块显示占位。
    LaunchedEffect(title, ruleIndex, useDongpian) {
        val rule = if (!useDongpian) KazumiRules.all.getOrNull(ruleIndex) else null
        val srcKey = rule?.sourceKey?.takeIf { it.isNotBlank() } ?: return@LaunchedEffect
        val metaRule = rule ?: return@LaunchedEffect
        // search 列表项字段不全（基本只有 id/name/pic），完整元数据（年份/类型/
        // 地区/热度/评分）在详情对象里：命中后立刻在同一流程里取详情再解析；
        // 详情失败则退回搜索列表项，能捞几个字段算几个。
        val (list, detail) = withTimeoutOrNull(15_000) {
            runCatching { KazumiEngine.searchWithDetailFast(metaRule, title) }.getOrNull()
        } ?: return@LaunchedEffect
        val searchItem = list.firstOrNull()
        // 字段合并：详情为主，搜索项兜底，两处都有才叫拉全
        fun field(vararg keys: String): String {
            detail?.let { pickMeta(it, *keys) }?.takeIf { it.isNotBlank() }?.let { return it }
            return searchItem?.let { pickMeta(it, *keys) }.orEmpty()
        }
        metaYear = field("vod_year", "year")
        metaGenre = field("vod_class", "vod_class_name", "type", "genre")
        metaRating = field("vod_score", "score", "rating")
        // 热度只取「总播放量」(vod_hits / hits)；不再回退 vod_hits_day / vod_hits_week，
        // 否则总播放量缺失时会显示成「日播放量（几百）」导致热度从几万乱跳到几百。
        metaHot = field("vod_hits", "hits")
        metaArea = field("vod_area", "area", "vod_area_name")
    }

    // 详情元数据兜底dongpian 播放页不论从哪个入口进来（排行榜 / 首页 /
    // 收藏 / 追番 / 继续观看），先同步查内存里已预拉的目录（零延迟，正常
    // 情况下第一帧就有数据）；只有内存没有时才走网络补一次。
    LaunchedEffect(title, useDongpian) {
        if (!useDongpian) return@LaunchedEffect
        // 1.  内存目录同步补齐（不发请求，进页面立刻可用）
        if (AnimePlaySession.fillMetaFromMemory()) return@LaunchedEffect
        if (metaHot.isNotBlank() && metaYear.isNotBlank() &&
            metaGenre.isNotBlank() && metaArea.isNotBlank()
        ) {
            return@LaunchedEffect
        }
        // 2.  内存确实没有（冷启动直接进播放页 / 冷门片）才联网
        val pool = withTimeoutOrNull(12_000) {
            runCatching {
                (DongpianEngine.browse("anime", q = title, limit = 10) +
                    DongpianEngine.browse("movie", q = title, limit = 10) +
                    DongpianEngine.browse("series", q = title, limit = 10))
                    .distinctBy { it.id }
            }.getOrDefault(emptyList())
        }.orEmpty()
        val want = stripTitle(title).lowercase()
        val hit = pool.firstOrNull { it.title == title }
            ?: pool.firstOrNull { stripTitle(it.title).lowercase() == want }
            ?: pool.firstOrNull {
                val a = stripTitle(it.title).lowercase()
                (a.contains(want) || want.contains(a)) &&
                    kotlin.math.abs(a.length - want.length) <= 6
            }
            ?: pool.firstOrNull {
                // 仅接受同名前缀（如「仙逆」↔「仙逆 第2季」）；不同片绝不借用，
                // 宁可少显示也不显示错的热度。
                val a = stripTitle(it.title).lowercase()
                a.take(2) == want.take(2) && it.hits.isNotBlank()
            }
            ?: return@LaunchedEffect
        if (metaHot.isBlank()) metaHot = hit.hits
        if (metaYear.isBlank()) metaYear = hit.year
        if (metaArea.isBlank()) metaArea = hit.area
        if (metaGenre.isBlank()) metaGenre = hit.genre
    }

    // 页内全屏（横屏）：true 时同一个 ExoPlayer 实例铺满整屏，
    // 不跳 PlayerActivity —— 那会新建第二个播放器造成双声音
    var isFullscreen by remember { mutableStateOf(false) }

    // 播放器控制状态
    var isPlaying by remember { mutableStateOf(false) }
    // 卡顿自愈播放器报错 / 长时间缓冲时的重连计数（见下方 LaunchedEffect）
    var stallTick by remember { mutableIntStateOf(0) }
    // ExoPlayer 真实播放状态：预览区圆形加载动画只在"解析中/缓冲中"显示，STATE_READY 消失
    var playerState by remember { mutableStateOf(Player.STATE_IDLE) }
    var currentPos by remember { mutableStateOf(0L) }
    var duration by remember { mutableStateOf(0L) }
    var bufferedPos by remember { mutableStateOf(0L) }

    // 播放记忆当前集的 URL（用于保存/恢复播放进度）
    var currentEpUrl by remember { mutableStateOf("") }
    // UI 自动隐藏控制栏是否可见；2.5s 无操作自动隐藏
    var controlsVisible by remember { mutableStateOf(true) }
    // 交互计数：每次操作控制栏自增，重置自动隐藏定时器
    var controlsTick by remember { mutableIntStateOf(0) }

    // 倍速 / 长按加速（倍速按钮仅横屏显示）
    var speed by remember { mutableStateOf(1.0f) }
    var boosting by remember { mutableStateOf(false) }   // 长按临时 2 倍速
    var showSpeedDialog by remember { mutableStateOf(false) }

    // 画面比例：0=适应（保持比例留黑边）/ 1=填充（裁切铺满不变形）
    // 对齐 AspectRatioFrameLayout.RESIZE_MODE_FIT / RESIZE_MODE_ZOOM
    var resizeMode by remember { mutableIntStateOf(AspectRatioFrameLayout.RESIZE_MODE_FIT) }
    var showRatioDialog by remember { mutableStateOf(false) }
    // 视频真实宽高比：容器按它自适应，保证画面贴住上下、不留黑边（见 onVideoSizeChanged）
    var videoAspect by remember { mutableFloatStateOf(16f / 9f) }
    // 右侧滑出的选集抽屉（横屏控制条「选集」按钮触发，一行 4 集）
    var showEpisodeSheet by remember { mutableStateOf(false) }
    // 播放锁定：锁住后隐藏所有控件、禁用手势，只留左侧中间的解锁键
    var locked by remember { mutableStateOf(false) }

    // 实际生效倍速：长按加速优先
    val effectiveSpeed = if (boosting) 2.0f else speed

    // 音量/亮度手势（与离线播放器一致）：
    // 左半屏上下拖调音量、右半屏上下拖调亮度，拖动中显示百分比气泡。
    var volumeOverlay by remember { mutableStateOf<Float?>(null) }
    var brightnessOverlay by remember { mutableStateOf<Float?>(null) }
    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    }
    // 长按进入 2x 时给一下振动触感（与离线播放器一致）
    val hapticFeedback = androidx.compose.ui.platform.LocalHapticFeedback.current
    val maxVolume = remember(audioManager) {
        audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
    }

    // 跳过片头片尾（改成与离线播放器一致：标记式 + SkipMenu 卡片）
    var showSkipMenu by remember { mutableStateOf(false) }
    var skipMarker by remember { mutableStateOf<SkipMarker?>(null) }
    var skipToast by remember { mutableStateOf<String?>(null) }
    val skipShowKey = remember(title) { SkipMarkerStore.showKeyOf(title) }
    // 跳过开关响应式读取。拆到 [rememberSkipEnabled]： AnimePlayScreen 是全
    // App 最大的组合函数，寄存器数曾被这段内联代码推过 256（D8 对 16-bit
    // 寄存器的编码在新版 ART 校验器上 VerifyError，点封面进播放页即闪退）。
    // 抽成独立函数后主方法不再承担这段的寄存器压力。
    val skipEnabled = rememberSkipEnabled(context)
    // 本集是否已跳过片头/片尾（按集 URL 记忆，换集重置）
    var introSkippedForUrl by remember { mutableStateOf<String?>(null) }
    var outroFiredForUrl by remember { mutableStateOf<String?>(null) }

    // 读取该剧的片头/片尾标记（换剧时重读）
    LaunchedEffect(skipShowKey) {
        skipMarker = runCatching {
            SkipMarkerStore.markerOf(context.applicationContext, skipShowKey)
        }.getOrNull()
    }

    // 跳过提示自动消失（与离线播放器一致）
    LaunchedEffect(skipToast) {
        if (skipToast != null) {
            delay(1_600)
            skipToast = null
        }
    }

    // 手势提示自动消失（与离线播放器一致）
    LaunchedEffect(volumeOverlay, brightnessOverlay) {
        if (volumeOverlay != null || brightnessOverlay != null) {
            delay(900)
            volumeOverlay = null
            brightnessOverlay = null
        }
    }

    // 资源下载页（原下载弹窗改为独立页面）+ 下载管理覆盖层
    var showDownloadDialog by remember { mutableStateOf(false) }
    var showDownloadManager by remember { mutableStateOf(false) }
    var selectedForDownload by remember { mutableStateOf<Set<Int>>(emptySet()) }

    // 本剧已加入缓存列表的集（按 seriesTitle 匹配下载任务，episodeIndex 1 起 → 索引 0 起）
    val downloadsForCache by vm.downloads.collectAsState()
    val seriesTitleForCache = AnimePlaySession.title.ifBlank { title }
    val cachedForDownload = remember(downloadsForCache, seriesTitleForCache) {
        downloadsForCache
            .filter { it.seriesTitle == seriesTitleForCache && it.episodeIndex > 0 }
            .map { it.episodeIndex - 1 }
            .toSet()
    }

    val rule: KazumiRule = KazumiRules.all.getOrElse(ruleIndex) { KazumiRules.all.first() }
    val currentRoad = roads.getOrNull(roadIndex)

    // 当前源名（继续观看弹窗恢复播放时用，与观看历史的 rule 口径一致）
    fun currentRuleName(): String =
        if (useDongpian) "DONGPIAN:${com.duck.acg.data.dongpian.lineRawBase(currentRoad?.name ?: DEFAULT_LINE)}"
        else KazumiRules.all.getOrNull(ruleIndex)?.name.orEmpty()

    // 播放增强读取硬件解码 / 画质增强设置。
    // key 上带 remember(player)，保证每次重建播放器都用最新设置。
    val playSettings by vm.settings.collectAsState()
    val player = remember {
        ExoPlayer.Builder(context)
            .setRenderersFactory(
                VideoEnhance.renderersFactory(context, playSettings.hardwareDecoding)
            )
            // 起播缓冲调优：Media3 默认要缓冲满 2.5s 才出画面、
            // 卡顿后要 5s —— 对高速直链（官方 S/Z 都是 5~13MB/s）完全没必要。
            // 起播门槛 1s、卡后恢复 2s，过程缓冲目标维持 50s 不变
            // （抗弱网波动的能力不受影响），整体「点开到出画面」明显变快。
            // 参数与内置播放器共用 PlaybackTuning，两个入口表现一致。
            .setLoadControl(PlaybackTuning.loadControl())
            .build()
            .apply {
                // setVideoEffects 必须在 prepare() 之前至少调用一次（官方约束），
                // 播放数据源在下面的 LaunchedEffect 里才设置，这里先挂好效果链。
                // 性能只有真正启用滤镜时才挂效果链。关闭画质增强时传空列表
                // 也会让 Media3 走带后处理的渲染路径，额外 GL 合成会拖慢低端机。
                val effects = VideoEnhance.effectsFor(playSettings.videoEnhance, context)
                if (effects.isNotEmpty()) setVideoEffects(effects)
            }
    }

    // ---- 画中画 / 媒体通知：把当前播放器登记到全局 PlaybackHub ----
    // 通知标题：剧名 + 当前集名（如「凡人修仙传 第 5 集」），切集时同步刷新。
    val hubTitle = selectedEp?.name?.takeIf { it.isNotBlank() }
        ?.let { "$title $it" } ?: title
    DisposableEffect(player, playerMediaUrl != null) {
        val hasMedia = playerMediaUrl != null
        if (hasMedia) {
            PlaybackHub.init(context.applicationContext)
            PlaybackHub.attach(player, hubTitle, cover)
        }
        onDispose { if (hasMedia) PlaybackHub.detach(player) }
    }
    LaunchedEffect(playerMediaUrl, hubTitle) {
        if (playerMediaUrl != null && PlaybackHub.snapshot.player === player) {
            PlaybackHub.updateTitle(hubTitle, cover)
        }
    }

    // 方向控制：本页默认锁竖屏（嵌入式 16:9 预览 + 选集列表布局）；
    // 点全屏按钮切 SENSOR_LANDSCAPE，同一个播放器直接铺满，退出恢复竖屏。
    DisposableEffect(isFullscreen) {
        activity?.requestedOrientation = if (isFullscreen) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
        onDispose { }
    }
    // 离开页面时还原 Activity 原方向设置
    DisposableEffect(Unit) {
        val act = activity
        val prev = act?.requestedOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        onDispose { act?.requestedOrientation = prev }
    }

    // 全屏时隐藏系统栏（状态栏/导航栏），退出恢复
    val localView = LocalView.current
    DisposableEffect(isFullscreen) {
        val window = activity?.window ?: return@DisposableEffect onDispose { }
        val controller = WindowCompat.getInsetsController(window, localView)
        if (isFullscreen) {
            // 双保险：横屏铺满时允许延伸进刘海区，避免系统窗口变动触发刘海避让导致画面跳位
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                window.attributes.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
        onDispose { }
    }

    // 播放中保持屏幕常亮
    DisposableEffect(playerMediaUrl) {
        val window = activity?.window
        if (playerMediaUrl != null) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }

    // 播放优先视频开始播放后暂停后台剧集预载：预载的 HTML/JSON 请求会与
    // 视频分片抢带宽，弱网/多 IP CDN 下表现为「播放一直缓冲」。退出播放页后
    // 首页重新组合会再次触发预载，秒出剧集的能力仍然保留。
    DisposableEffect(playerMediaUrl != null) {
        val playing = playerMediaUrl != null
        KazumiEngine.setPlaybackActive(playing)
        DongpianPrefetcher.setPlaybackActive(playing)
        onDispose {
            if (playing) {
                KazumiEngine.setPlaybackActive(false)
                DongpianPrefetcher.setPlaybackActive(false)
            }
        }
    }

    // 播放中后台预解析的放行门：缓冲余量 > 20s 才预取下一集，
    // 缓冲见底立即停 —— 连看时每集零等待，同时视频分片带宽永远优先
    // （fix260 的「播放即全停」改为「有余额才跑」，两个诉求都要）。
    DisposableEffect(player) {
        KazumiEngine.prefetchGate = {
            runCatching {
                player.bufferedPosition - player.currentPosition > 20_000L
            }.getOrDefault(false)
        }
        onDispose { KazumiEngine.prefetchGate = null }
    }

    // 退出播放页时保存续播会话：片名 + 源 + 集 + 直链 + 播放位置。
    // 身份一致性：只有「正在播的流」确实属于「选中的集」时才
    // 全量保存（直链 + 位置）。解析是异步的，用户点完新集立刻退出时
    // playerMediaUrl 还是上一集的直链 —— 旧实现把它配上新集号存下来，
    // 重进就是「高亮第N集、播的是第1集」。这种半 resolved 状态只记
    // 集号不记直链（满足「下次打开就是第几集」），且不覆盖已有记录。
    DisposableEffect(Unit) {
        onDispose {
            val ep = selectedEp
            val url = playerMediaUrl
            val pos = runCatching { player.currentPosition }.getOrDefault(0L).coerceAtLeast(0L)
            if (ep != null) {
                val sameMedia = mediaEpUrl == ep.url && !url.isNullOrBlank()
                val dur = runCatching { player.duration }.getOrDefault(0L).coerceAtLeast(0L)
                // 与进度轮询同一口径：接近末尾（剩 <5s）的位置不存，
                // 否则下次一进来就从结尾开始、连播下一集
                val nearEnd = dur > 0L && pos >= dur - 5_000L
                val curTitle = AnimePlaySession.title.ifBlank { title }
                when {
                    // 正在播的就是选中的集 → 全量保存
                    sameMedia && !nearEnd -> {
                        val session = LastPlayback(
                            title = curTitle,
                            ruleName = currentRuleName(),
                            epName = ep.name,
                            epUrl = ep.url,
                            directUrl = url.orEmpty(),
                            referer = directReferer,
                            positionMs = pos,
                            savedAt = System.currentTimeMillis(),
                            epIndex = selectedEpIndex + 1
                        )
                        // DataStore 写是挂起的，onDispose 是同步回调：
                        // runBlocking 落盘（内存缓存 + 异步写文件，无感）
                        runCatching {
                            kotlinx.coroutines.runBlocking {
                                LastPlaybackStore.save(context.applicationContext, session)
                            }
                        }
                        com.duck.acg.data.AppLog.i(
                            "续播", "退出保存 $curTitle ${ep.name} @${pos}ms"
                        )
                    }
                    // 选了某集但还没播上（解析中/失败即退出）→ 只记集号，
                    // 不带直链；已有同片同集的记录则不动，避免自毁秒播能力
                    mediaEpUrl.isBlank() -> {
                        val prev = LastPlaybackStore.peek()
                        if (prev == null || prev.title != curTitle || prev.epUrl != ep.url) {
                            val session = LastPlayback(
                                title = curTitle,
                                ruleName = currentRuleName(),
                                epName = ep.name,
                                epUrl = ep.url,
                                directUrl = "",
                                referer = "",
                                positionMs = 0L,
                                savedAt = System.currentTimeMillis(),
                                epIndex = selectedEpIndex + 1
                            )
                            runCatching {
                                kotlinx.coroutines.runBlocking {
                                    LastPlaybackStore.save(context.applicationContext, session)
                                }
                            }
                            com.duck.acg.data.AppLog.i(
                                "续播", "退出保存（仅集号）$curTitle ${ep.name}"
                            )
                        }
                    }
                    // 其余情况（选中新集、播放器还在播旧集）不写：
                    // 保留上一次完整记录，比错位快照强
                    else -> Unit
                }
            }
        }
    }

    // 全屏状态下系统返回键先退全屏，再退页面
    BackHandler(enabled = isFullscreen) { isFullscreen = false }
    // 抽屉打开时返回键先关抽屉（Popup focusable=false，返回键直达 Activity；写在后面以获得更高优先级）
    BackHandler(enabled = showSkipMenu) { showSkipMenu = false }
    // 播放源弹窗：系统返回键 / 侧滑返回只关闭弹窗，不退出播放页。
    // 写在最后以获得最高优先级，确保抽屉打开时返回键被这里消费。
    BackHandler(enabled = showSourceDrawer) { showSourceDrawer = false }
    // 选集弹窗：系统返回键 / 侧滑返回同样只关闭选集弹窗、回到播放页，不退出播放页。
    BackHandler(enabled = showEpisodeDrawer) { showEpisodeDrawer = false }

    // 监听播放器状态
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
                // 暂停时立即保存当前进度（避免 5s 轮询间隔内退出丢失进度）
                // 只记「播放器里的流真正属于当前集」时的位置：
                // 点了新集但旧流还在播（解析未回）时，旧流的位置不能记到新集账上
                if (!playing && currentEpUrl.isNotBlank() && mediaEpUrl == currentEpUrl) {
                    val pos = player.currentPosition.coerceAtLeast(0L)
                    val dur = player.duration.coerceAtLeast(0L)
                    if (pos > 0L && (dur <= 0L || pos < dur - 5000L)) {
                        scope.launch {
                            PlaybackProgressStore.save(context.applicationContext, currentEpUrl, pos)
                            // 同步喂给「继续观看」启动弹窗（最近一条）
                            ContinueWatchingStore.save(
                                context.applicationContext,
                                title = title, cover = cover, rule = currentRuleName(),
                                episodeUrl = currentEpUrl,
                                positionMs = pos, durationMs = dur
                            )
                        }
                    }
                }
            }
            override fun onPlaybackStateChanged(state: Int) {
                playerState = state
                if (state == Player.STATE_READY) {
                    duration = player.duration.coerceAtLeast(0L)
                    // 3.5.41 测量播放器就绪（数据够播，但画面还没渲染）
                    if (PlaybackTrace.running()) PlaybackTrace.mark("播放器 READY（数据够播）")
                }
            }
            // 3.5.41 测量首帧真正渲染 = 用户看到画面的时刻
            override fun onRenderedFirstFrame() {
                if (PlaybackTrace.running()) PlaybackTrace.end("首帧已出")
            }
            // 拿到视频真实宽高比（含像素宽高比校正），容器按它自适应：
            // 这样画面贴住上下、左右按比例留黑边、不超出屏幕，竖屏也不再有上下黑边。
            override fun onVideoSizeChanged(videoSize: androidx.media3.common.VideoSize) {
                val h = videoSize.height
                if (h > 0 && videoSize.width > 0) {
                    val a = videoSize.width * videoSize.pixelWidthHeightRatio / h
                    if (a > 0.3f && a < 6f) videoAspect = a
                }
            }
            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                // 最大等源的分片走多 IP CDN，某个 IP 抽风会直接抛错。
                // 默认行为是停在错误态（界面永远「加载中」），这里记录一次重连信号。
                stallTick++
            }
        }
        player.addListener(listener)
        onDispose {
            // 退出播放页时保存当前进度
            // 同上：流与集不一致（半 resolved）不写，避免错位
            if (currentEpUrl.isNotBlank() && mediaEpUrl == currentEpUrl) {
                val pos = player.currentPosition.coerceAtLeast(0L)
                val dur = player.duration.coerceAtLeast(0L)
                if (pos > 0L && (dur <= 0L || pos < dur - 5000L)) {
                    scope.launch {
                        PlaybackProgressStore.save(context.applicationContext, currentEpUrl, pos)
                        // 同步喂给「继续观看」启动弹窗（最近一条）
                        ContinueWatchingStore.save(
                            context.applicationContext,
                            title = title, cover = cover, rule = currentRuleName(),
                            episodeUrl = currentEpUrl,
                            positionMs = pos, durationMs = dur
                        )
                    }
                }
            }
            player.removeListener(listener)
            // 页面销毁：先撤销媒体通知/MediaSession，再释放播放器
            PlaybackHub.detach(player)
            player.release()
        }
    }

    // 卡顿自愈缓冲态持续过久 / 播放器报错 → 说明当前那条分片链的 IP 不通了。
    // 对同一条地址 stop+prepare 会让 ExoPlayer 重新建连（重新 DNS 解析），
    // 大概率落到该 CDN 的另一个可用 IP 上；最多自愈 4 次，避免死循环。
    LaunchedEffect(playerMediaUrl, stallTick) {
        val url = playerMediaUrl ?: return@LaunchedEffect
        if (url.isBlank()) return@LaunchedEffect
        if (stallTick > 4) return@LaunchedEffect
        // 首次判定 12s → 6s：直链正常 1~2 秒就该出画面，
        // 6 秒还没 READY 基本是这条分片链的 IP 不通，早重连早出画。
        delay(if (stallTick == 0) 6_000 else 5_000)
        if (playerMediaUrl != url) return@LaunchedEffect          // 已切走
        val ready = player.playbackState == Player.STATE_READY
        val buffered = player.bufferedPosition - player.currentPosition
        if (ready && buffered > 3_000L) return@LaunchedEffect      // 缓冲充足，正常播放
        // 自愈：递增计数（触发本 effect 重跑）后重连
        stallTick++
        val at = player.currentPosition
        player.stop()
        player.prepare()
        if (at > 0L) player.seekTo(at)
        player.playWhenReady = true
    }

    // 换集/换源时重置自愈计数
    LaunchedEffect(playerMediaUrl) { stallTick = 0 }

    // 倍速同步到 ExoPlayer
    LaunchedEffect(effectiveSpeed) {
        player.setPlaybackSpeed(effectiveSpeed)
    }

    // 切集 / 换源时重置倍速与跳过标记
    LaunchedEffect(playerMediaUrl) {
        player.setPlaybackSpeed(speed)
    }

    // 进度更新
    LaunchedEffect(playerMediaUrl) {
        val url = playerMediaUrl
        if (url.isNullOrBlank()) return@LaunchedEffect
        // 3.5.41 测量直链已到手，进入播放器装载阶段
        PlaybackTrace.mark("直链到手 → 开始装载播放器")
        // 3.5.42 起播提速观看历史是 DataStore 落盘写，原先在 prepare 之前
        // 串行 await —— 实测把 prepare 推迟了 0.25~4.0 秒（日志「直链到手」到
        // 「prepare() 调用」之间的空档）。历史晚一点写没有任何影响，移到旁路。
        val historyScope = context.applicationContext
        scope.launch(Dispatchers.IO) {
            runCatching {
                WatchHistoryStore.add(
                    context = historyScope,
                    title = title,
                    cover = cover,
                    rule = if (useDongpian) {
                        "DONGPIAN:${com.duck.acg.data.dongpian.lineRawBase(currentRoad?.name ?: DEFAULT_LINE)}"
                    } else {
                        KazumiRules.all.getOrNull(ruleIndex)?.name.orEmpty()
                    }
                )
            }
        }
        // 3.5.42 起播提速续播位置读取同样是 DataStore 读，提前并行发起，
        // prepare 是非阻塞调用，等它回来正好能和播放器建连重叠，不再白等。
        val savedPosDeferred = scope.async(Dispatchers.IO) {
            runCatching {
                if (currentEpUrl.isNotBlank()) {
                    PlaybackProgressStore.get(context.applicationContext, currentEpUrl)
                        .firstOrNull() ?: 0L
                } else 0L
            }.getOrDefault(0L)
        }
        // 缩短超时：个别源（最大）分片走 qwe132456.cc，该域名解析出二十多个 IP
        // 且质量参差（实测同一分片 455kbps ~ 2197kbps 不等）。超时放长会让播放器
        // 死磕一个慢 IP 卡在缓冲；这里 5s 连不上就断开重连，OkHttp 下次 DNS 会
        // 换一个 IP，等于把「换 IP」这件事交给连接重试来完成。
        val httpFactory = PlaybackTuning.httpDataSourceFactory(
            connectTimeoutMs = 5_000,
            readTimeoutMs = 10_000
        )
        if (playerHeaders.isNotEmpty()) {
            playerHeaders.entries.firstOrNull { it.key.equals("User-Agent", ignoreCase = true) }
                ?.let { httpFactory.setUserAgent(it.value) }
            val rest = playerHeaders.filterKeys { !it.equals("User-Agent", ignoreCase = true) }
            if (rest.isNotEmpty()) httpFactory.setDefaultRequestProperties(rest)
        } else {
            httpFactory.setUserAgent(KazumiEngine.UA)
        }
        val dataSourceFactory = DefaultDataSource.Factory(context, httpFactory)
        val mediaItem = MediaItem.Builder().setUri(url).build()
        val mediaSource = DefaultMediaSourceFactory(dataSourceFactory).createMediaSource(mediaItem)
        // 弱网自适应：不再强制最高码率轨道。
        // 用户实测（2026-10-24）：弑仙之战 ZEY4K2 在网速 115KB/s（≈0.9Mbps）下，
        // 旧版 setForceHighestSupportedBitrate(true) 锁死最高档（4K ≈8Mbps），
        // 缓冲耗尽后无限转圈——「时间都出来了还加载」的根因。
        // 交给 ExoPlayer ABR 按实测带宽动态选档：强网自动最高档，弱网自动降档，
        // 卡顿顶多是降档，不会卡死转圈。
        //
        // 撤销 565 的「起播先锁 1080p」：实测限制档位后部分 4K 源会先选中
        // 很低的分辨率，ABR 上切又慢，观感反而更慢；个别只有 4K 单档的源还会短暂
        // 选不到轨道。恢复为完全不限档，由 ABR 自己决定。
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setMaxVideoSize(Int.MAX_VALUE, Int.MAX_VALUE)   // 不限制分辨率
            .setMaxVideoBitrate(Int.MAX_VALUE)
            .setForceHighestSupportedBitrate(false)          // ABR 自适应（fix268）
            .build()
        // 变体切换（同一条 master → media playlist）时保持播放位置，避免跳回开头
        val resumeMs = pendingResumeMs.getAndSet(0L)
        player.setMediaSource(mediaSource)
        // 3.5.41 测量真正调用 prepare 的时刻
        PlaybackTrace.mark("prepare() 调用")
        player.prepare()
        // 播放记忆恢复上次看到的位置（3.5.42：并行读取，只等剩下的时间）
        val savedPos = savedPosDeferred.await()
        val seekTo = if (resumeMs > 0L) resumeMs else savedPos
        if (seekTo > 0L) {
            player.seekTo(seekTo)
        }
        player.playWhenReady = true
    }

    // bestVariant 只在「首次起播」时检查一次。
    // 切集/续播走缓存直链秒播，中途换地址 = 用户看到的「又加载一次」——
    // 切集时 playerMediaUrl 与 directUrl 是同一帧赋值的，原来的
    // 「playerMediaUrl != master」判断拦不住它，2.5 秒后照样替换。
    // 用 bestVariantDone 把替换限制为一次，之后切集再不折腾。
    var bestVariantDone by remember { mutableStateOf(false) }
    LaunchedEffect(directUrl) {
        val master = directUrl
        if (master.isBlank()) return@LaunchedEffect
        val better = runCatching {
            KazumiEngine.bestVariant(master, directReferer)
        }.getOrNull()
        // 解析完成后清空 directUrl，避免后续再次触发
        directUrl = ""
        if (bestVariantDone) return@LaunchedEffect  // 非首次起播：不碰
        if (better.isNullOrBlank() || better == master) {
            bestVariantDone = true
            return@LaunchedEffect
        }
        // 给 ABR 2.5 秒收敛（起播 + 带宽探测）
        kotlinx.coroutines.delay(2_500L)
        // 用户中途切了源/切了集 → 不抢，让新选择生效
        if (playerMediaUrl != null && playerMediaUrl != master) {
            bestVariantDone = true
            return@LaunchedEffect
        }
        val healthy = runCatching {
            player.isPlaying && player.bufferedPosition - player.currentPosition > 4_000L
        }.getOrDefault(false)
        if (!healthy) {
            bestVariantDone = true
            return@LaunchedEffect  // 弱网挣扎中：不锁最高档
        }
        // 记录当前播放位置，替换后恢复，避免画面跳回开头
        val pos = player.currentPosition
        if (pos > 0L) pendingResumeMs.set(pos)
        playerMediaUrl = better
        bestVariantDone = true
    }

    // 进度轮询：只刷新「由播放器推进」的数据。
    // 拖动中由 PlayerSeekBar 本地接管进度显示，这里不参与，避免一顿一顿。
    LaunchedEffect(playerMediaUrl) {
        while (playerMediaUrl != null) {
            delay(250)
            currentPos = player.currentPosition.coerceAtLeast(0L)
            duration = player.duration.coerceAtLeast(0L)
            bufferedPos = player.bufferedPosition.coerceAtLeast(0L)
            isPlaying = player.isPlaying
        }
    }

    // 播放记忆每 5 秒保存一次当前集的播放位置
    // mediaEpUrl == currentEpUrl 才记：解析未回时播放器里还是
    // 上一集的流，它的位置记到当前集账上会污染续播 seek。
    LaunchedEffect(playerMediaUrl, currentEpUrl) {
        if (playerMediaUrl == null || currentEpUrl.isBlank()) return@LaunchedEffect
        if (mediaEpUrl != currentEpUrl) return@LaunchedEffect
        while (playerMediaUrl != null && currentEpUrl.isNotBlank()) {
            delay(5000)
            val pos = player.currentPosition.coerceAtLeast(0L)
            val dur = player.duration.coerceAtLeast(0L)
            // 接近末尾（剩 <5s）不保存，避免下次从结尾开始
            if (pos > 0L && (dur <= 0L || pos < dur - 5000L)) {
                PlaybackProgressStore.save(context.applicationContext, currentEpUrl, pos)
                // 同步喂给「继续观看」启动弹窗（最近一条）
                ContinueWatchingStore.save(
                    context.applicationContext,
                    title = title, cover = cover, rule = currentRuleName(),
                    episodeUrl = currentEpUrl,
                    positionMs = pos, durationMs = dur
                )
                // 续播会话也随进度一起落盘。之前只在退出播放页（onDispose）时保存：
                // 用户直接杀 App / 后台被系统回收时 onDispose 不执行，会话丢失，
                // 下次打开这部片就只能从第一集开始 —— 「自动回到上次观看的集数」
                // 时灵时不灵的根本原因就在这。每 5 秒随进度一起写，杀进程也能续上。
                val ep = selectedEp
                if (ep != null && ep.url == currentEpUrl) {
                    runCatching {
                        LastPlaybackStore.save(
                            context.applicationContext,
                            LastPlayback(
                                title = AnimePlaySession.title.ifBlank { title },
                                ruleName = currentRuleName(),
                                epName = ep.name,
                                epUrl = ep.url,
                                directUrl = playerMediaUrl.orEmpty(),
                                referer = directReferer,
                                positionMs = pos,
                                savedAt = System.currentTimeMillis(),
                                epIndex = currentRoad?.episodes?.indexOf(ep)?.plus(1) ?: 0
                            )
                        )
                    }
                }
            }
        }
    }

    // UI 自动隐藏控制栏显示后 2.5 秒自动隐藏（仅在播放中）
    //
    // 只以 controlsTick 作为 key，不再把 controlsVisible 也放进来。
    // 原因：单击切换时 `controlsVisible = !controlsVisible` 和 `controlsTick++`
    // 会同时改两个 key，LaunchedEffect 因此被重启两次 —— 计时器在极短时间内
    // 重排，且原本那次 2.5 秒的延迟被取消，造成各浮层的隐藏时机对不齐
    // （用户感知就是「有的先没、有的还在」）。
    // controlsTick 是「用户刚操作过」的单调递增信号，用它单键驱动最稳：
    // 每次交互重置计时，所有 UI 走同一个 LaunchedEffect、同一次 delay、同一帧隐藏。
    LaunchedEffect(controlsTick, playerMediaUrl) {
        if (controlsVisible && playerMediaUrl != null && player.isPlaying) {
            delay(2500)
            // 长按临时 2x 进行中：控制栏不收起、加速不取消 ——
            // 「按住不放快速看完」必须持续到松手才还原（与离线播放器一致）。
            // 之前这里无条件 `boosting = false`，长按不到 2.5 秒就被打断，
            // 用户按住还没抬倍速就掉了。
            if (!boosting) {
                controlsVisible = false
            }
        }
    }

    // 自动跳过片头/片尾：改成与离线播放器一致的「标记式」——
    // 用户在 SkipMenu 卡片里记住「片头结束点 / 片尾起点」，起播后到点自动跳。
    // 只在「设置里开关打开 + 本剧标过」时才介入，任一不满足就完全不动播放位置。
    LaunchedEffect(playerMediaUrl, skipEnabled.value, skipMarker) {
        if (playerMediaUrl == null || !skipEnabled.value) return@LaunchedEffect
        val marker = skipMarker ?: return@LaunchedEffect
        val intro = marker.introEndMs
        val outro = marker.outroStartMs
        if (intro <= 0L && outro <= 0L) return@LaunchedEffect
        while (playerMediaUrl != null) {
            delay(250)
            val pos = player.currentPosition
            val epUrl = currentEpUrl
            // 跳片头：本集只做一次（按集 URL 记忆，换集重置）
            if (intro > 0L && pos < intro && introSkippedForUrl != epUrl) {
                introSkippedForUrl = epUrl
                player.seekTo(intro)
                skipToast = "已跳过片头"
            }
            // 跳片尾：到点直接结束本集（在线单集播放，没有下一集可跳， seek 到结尾）
            if (outro > 0L && pos >= outro && outroFiredForUrl != epUrl) {
                val d = player.duration
                if (d > outro) {
                    outroFiredForUrl = epUrl
                    player.seekTo(d)
                    skipToast = "已跳过片尾"
                }
            }
        }
    }

    LaunchedEffect(ruleIndex, effectiveQuery, refreshTick, useDongpian, net.online) {
        // 没网直接停：显示「加载失败」占位，等网回来自动重跑此 effect
        if (!net.online) {
            loading = false
            message = "网络未连接，请检查网络后重试"
            return@LaunchedEffect
        }
        sniffing = false
        // 续播恢复：上次在这部片看到某集 → 自动选中该集；
        // 直链缓存还有效 → 直接拿缓存直链起播，跳过「取剧集+解析」全链路
        // （用户诉求「退出再进来别重新加载，都加载过了」）；播放位置交给
        // 已有 savedPos 机制自动 seek。直链过期 → 选中该集走正常解析起播
        // （至少满足「下次打开就是第几集」）。只认同名同源的会话，不串片。
        // dongpian 官方线路共用同一批 episodeToken，换线路不算
        // 换源：集号照样续，但旧直链只在同一线路内复用（换线必须重新解析，
        // 否则拿 A 线的地址配 B 线的头，播出来是哪条线全凭运气）。
        suspend fun applyResumeSession(roadsList: List<PlayRoad>) {
            if (roadsList.isEmpty() || selectedEp != null) return
            // 先读内存镜像（save 时同步更新，进程内必定有值），
            // 没有镜像才挂起读 DataStore —— 把挂起窗口从「每次重进」缩小到
            // 「本进程第一次读」，续播写状态与自动选第一集交错的竞态随之消失
            val last = LastPlaybackStore.peek()
                ?: runCatching { LastPlaybackStore.get(context.applicationContext) }.getOrNull()
                ?: run {
                    com.duck.acg.data.AppLog.i("续播", "无记录，跳过")
                    return
                }
            val curTitle = AnimePlaySession.title.ifBlank { title }
            // 续播放宽片名用归一化比较（去空格/标点/全角符号），
            // 「仙逆剧场版 弑仙之战」和「仙逆剧场版：弑仙之战」算同一部。
            if (last.title.isNotBlank() && stripTitle(last.title) != stripTitle(curTitle)) {
                com.duck.acg.data.AppLog.i(
                    "续播", "片名不匹配（${last.title}≠$curTitle），跳过"
                )
                return
            }
            // 续播放宽不再要求「同一播放源」：默认源已经改成第一条，
            // 而记录可能是上次在别的线路上留下的。源不同只影响直链复用，
            // 集号照样恢复。
            val nowRule = currentRuleName()
            val sameLine = last.ruleName == nowRule
            val firstRoad = roadsList.firstOrNull() ?: return
            val episodes = firstRoad.episodes
            // 三级定位：集地址 → 集名 → 集序号（换线路后地址/集名都可能变）
            val ep = episodes.firstOrNull { it.url == last.epUrl }
                ?: episodes.firstOrNull { it.name == last.epName }
                ?: episodes.getOrNull(last.epIndex - 1)?.takeIf { last.epIndex in 1..episodes.size }
                ?: run {
                    com.duck.acg.data.AppLog.i(
                        "续播", "集定位失败（url=${last.epUrl} name=${last.epName} idx=${last.epIndex}），跳过"
                    )
                    return
                }
            selectedEp = ep
            selectedEpIndex = roadsList[0].episodes.indexOf(ep)
            currentEpUrl = ep.url
            // 非会员不自动播放：只选中该集（高亮），
            // 等用户点播放区的「看广告解锁」再起播。
            if (!memberActive) {
                com.duck.acg.data.AppLog.i(
                    "续播", "$curTitle ${ep.name} 非会员：仅选中，等看广告解锁"
                )
                return
            }
            // 同线路 + 直链新鲜 → 直接拿缓存直链秒播；换线路/直链过期 → 走解析
            if (sameLine && last.directFresh()) {
                playerMediaUrl = last.directUrl
                mediaEpUrl = ep.url
                playerHeaders = mapOf(
                    "User-Agent" to KazumiEngine.UA,
                    "Referer" to last.referer,
                    "Origin" to last.referer.trimEnd('/')
                )
                directUrl = last.directUrl
                directReferer = last.referer
                message = "继续播放 ${ep.name}"
                com.duck.acg.data.AppLog.i(
                    "续播", "$curTitle ${ep.name} 直链续播@${last.positionMs}ms（$nowRule）"
                )
            } else {
                // 直链过期/换线：选中该集，复用自动起播通道走正常解析
                pendingLoad.set(ep.url)
                autoPlayTick++
                com.duck.acg.data.AppLog.i(
                    "续播", "$curTitle ${ep.name} 选中续播（解析起播，$nowRule）"
                )
            }
        }
        // 切规则/线路时已在 Chip.onClick 里把 selectedEp 置空、
        // selectedEpIndex 置 -1（集数全变白，需重新选）。这里再兜一次：
        // 只要没有有效的集号，就确保不留旧选中，避免换源后旧高亮残留。
        if (selectedEpIndex < 0) selectedEp = null
                                                        grabbedUrls.value = emptyList()
        pendingLoad.set("")
        pageRef.set("")
        loading = true
        // dongpian 路由：query 是 variantId，直接拉集数 + 三条目标线路
        // 判断改用 useDongpian（切到 Kazumi 规则后走下面的普通链路）
        // dongpian 片名 → variantId。
        // 从电影/电视剧/动漫页进入时 query 就是 av_ 开头的 variantId；
        // 但从「继续观看」弹窗、追番、收藏进入时 query 是片名 —— 旧实现
        // 直接拿片名调 episodes()，拼出 /v1/catalog/<片名>/episodes 必然
        // 404，用户看到「没找到剧集」。这里统一先解析成 variantId。
        suspend fun dongpianVariantIdByName(name: String): String? {
            if (name.startsWith("av_")) return name
            // 原来三次 browse 用「+」串在一个 runCatching 里，任何一次
            // 瞬时失败都会让整个候选池变成空 → 直接报「没找到官方片库条目」。
            // 改为各自独立容错，部分失败仍能用另外两个类目的结果继续匹配。
            suspend fun search(kind: String) = runCatching {
                DongpianEngine.browse(kind, q = name, limit = 10)
            }.getOrDefault(emptyList())
            val candidates = (search("movie") + search("series") + search("anime"))
                .distinctBy { it.id }
            // 匹配优先级：完全相等 → 去空格后相等 → 互相包含（且标题长度差不过大）
            val pool = candidates.filter { it.title.isNotBlank() }
            val exact = pool.firstOrNull { it.title == title }
                ?: pool.firstOrNull { stripTitle(it.title) == stripTitle(title) }
                ?: pool.firstOrNull {
                    val a = stripTitle(it.title); val b = stripTitle(title)
                    (a.contains(b) || b.contains(a)) && kotlin.math.abs(a.length - b.length) <= 6
                }
            // 顺手补详情块元数据：从「继续观看 / 追番 / 收藏」进入时
            // AnimePlaySession 只有片名，没有热度/地区/年份/题材，这里用目录卡片的
            // 真实字段补上（有值才覆盖，不冲掉已带入的）。
            exact?.let { c ->
                if (metaHot.isBlank() && c.hits.isNotBlank()) metaHot = c.hits
                if (metaYear.isBlank() && c.year.isNotBlank()) metaYear = c.year
                if (metaArea.isBlank() && c.area.isNotBlank()) metaArea = c.area
                if (metaGenre.isBlank() && c.genre.isNotBlank()) metaGenre = c.genre
            }
            return exact?.id
        }

        // 默认源无论上次看的是哪条线路，进入播放页一律选中第一个播放源
        // （动漫 / 电影 / 电视剧一致）。之前这里会收敛到「会话记着的上次线路」，
        // 导致有时默认停在第二条、第三条线上。
        fun convergeDongpianRoadIndex(roadsList: List<PlayRoad>) {
            roadIndex = 0
            if (roadsList.isNotEmpty() && AnimePlaySession.isDongpian) {
                val raw = com.duck.acg.data.dongpian.lineRawBase(roadsList[0].name)
                if (raw.isNotBlank()) AnimePlaySession.ruleName = "DONGPIAN:$raw"
            }
        }

        if (useDongpian) {
            roads = emptyList()
            // 先把片名/variantId 归一成 variantId（见上方函数注释）
            val variantId = runCatching { dongpianVariantIdByName(effectiveQuery) }.getOrNull()
            if (variantId.isNullOrBlank()) {
                loading = false
                message = "没找到《$title》的官方片库条目"
                return@LaunchedEffect
            }
            // 优先命中启动时全量预加载的缓存 —— 命中就秒出剧集，
            // 连 resolveLines 那次探测都省了（预加载阶段已经探过并一起缓存）。
            // 未命中（用户点得太快，预加载还没轮到这部）就让它在后台插队，
            // 同时走下面的正常拉取流程，界面保持加载动画。
            val prefetched = DongpianPrefetcher.cached(variantId)
            if (prefetched != null) {
                roads = buildDongpianRoads(prefetched.episodes, prefetched.availableLabels)
                convergeDongpianRoadIndex(roads)
                loading = false
                message = if (roads.isEmpty()) "没找到剧集" else ""
                // 续播恢复：官方源路由原来两个 return 点都没接，
                // 用户实际就在这条路由上看片，「下次打开就是第几集」对它无效
                applyResumeSession(roads)
                return@LaunchedEffect
            }
            // 缓存没命中：插队优先拉这一部，尽量缩短本次等待
            DongpianPrefetcher.prefetchOne(variantId)
            val eps = runCatching { DongpianEngine.episodes(variantId) }
                .onFailure { message = "剧集加载失败：${it.message ?: "未知错误"}" }
                .getOrDefault(emptyList())
            // fix85：先探一次第 1 集实际提供的线路（电影常带「· 普通话」后缀，
            // 且可能不提供全部三条目标线路），据此只生成真实存在的线路，
            // 避免用户选中一条解析必然失败的空线路。
            val availableLabels = if (eps.isEmpty()) emptyList() else {
                runCatching { DongpianEngine.resolveLines(eps.first().token).map { it.label } }
                    .getOrDefault(emptyList())
            }
            roads = buildDongpianRoads(eps, availableLabels)
            convergeDongpianRoadIndex(roads)
            loading = false
            if (roads.isEmpty()) {
                message = if (eps.isEmpty()) "没找到剧集" else "该集没有可用的官方线路"
            } else {
                message = ""
            }
            // 续播恢复同上：现场拉到列表后也恢复上次的集
            applyResumeSession(roads)
            return@LaunchedEffect
        }
        // 不再设置「正在从 xxx 拉取剧集…」文案 —— 加载态只留转圈动画。
        roads = emptyList()
        roadIndex = 0
        // dongpian 线路规则（1080P-官方Z / 1080P-官方S / 高清-官方B）：
        // 拿到该片的 variantId → 取集数 → 只保留用户选中的这一条线路。
        //
        // 关键：这里要分清 query 到底是「片名」还是「variantId」——
        // - 从电影/电视剧页进入：query = card.id（av_ 开头的 variantId）
        // - 从动漫页/推荐页进入：query = 剧名，需要用片名去搜
        // 上一版把两者混为一谈，拿 variantId 当片名搜 → 搜不到 → 兜底
        // firstOrNull() 随便拿一部（比如《仙逆》161 集）→ 就是用户看到的
        // 「点开电影却拉到 161 集」「这一集没抓到播放地址」。
        if (rule.isDongpian) {
            // 1) 先确定 variantId（av_ 直接用；片名走搜索，取标题最匹配的那部。
            // 注意：搜不到就明确报「没搜到」，绝不用 firstOrNull() 兜底乱拿）
            val variantId = runCatching { dongpianVariantIdByName(query) }.getOrNull()
            if (variantId.isNullOrBlank()) {
                loading = false
                message = "${rule.name} 没搜到《$title》"
                return@LaunchedEffect
            }
            val eps = runCatching { DongpianEngine.episodes(variantId) }.getOrDefault(emptyList())
            if (eps.isEmpty()) {
                loading = false
                message = "${rule.name} 没有剧集"
                return@LaunchedEffect
            }
            // 2) 探该集实际提供的线路，只保留用户选中的那一条（这三条规则各绑一条线路）
            val availableLabels = runCatching {
                DongpianEngine.resolveLines(eps.first().token).map { it.label }
            }.getOrDefault(emptyList())
            val exists = availableLabels.isEmpty() ||
                availableLabels.any { it.startsWith(rule.dongpianLine) }
            // 3) 切规则必须把 roadIndex / selectedEp 一起重置，
            // 否则 UI 上的选集还停在上一条线路，看着像「换了但没换」。
            if (exists) {
                roads = listOf(
                    PlayRoad(
                        // 显示名（官方-A/B/C…），resolve 时再换回原始名
                        name = com.duck.acg.data.dongpian.lineDisplayName(rule.dongpianLine),
                        episodes = eps.map { PlayEpisode(name = it.name, url = it.token) }
                    )
                )
                message = ""
            } else {
                // 该片确实没有这条线路 → 用它真实可用的线路，并给用户一句提示
                roads = buildDongpianRoads(eps, availableLabels)
                message = "《$title》没有「${rule.dongpianLine}」线路，已自动切换"
            }
            roadIndex = 0
            // 不清 selectedEp：保留集号，交给上面的恢复 effect 在新线路里
            // 重新定位同一集，实现「换线路不丢选集」。
            loading = false
            if (roads.isEmpty()) message = "${rule.name} 没有剧集"
            return@LaunchedEffect
        }
        // 优先命中预加载缓存（打开 app 时已为所有规则拉好的剧集）
        // 过期缓存也先用：先秒出剧集列表，再后台静默刷新最新集数，
        // 不再因为 TTL 过期就白屏等一整个网络往返（用户原话「刷新太慢了」）。
        val fresh = KazumiEngine.cachedChapters(rule.name, effectiveQuery)
        val cached = fresh ?: KazumiEngine.staleChapters(rule.name, effectiveQuery)
        val staleRefreshUrl = if (fresh == null && cached != null) {
            (AnimePlaySession.startUrl.takeIf {
                it.isNotBlank() && rule.name == AnimePlaySession.ruleName
            }) ?: if (rule.isNivii) {
                val kw = if (effectiveQuery.isBlank() || effectiveQuery.startsWith("av_")) {
                    title
                } else {
                    effectiveQuery.trim()
                }
                "nivii://" + kw
            } else {
                null
            }
        } else {
            null
        }
        if (cached != null) {
            roads = cached
            loading = false
            message = if (cached.isNotEmpty()) "" else "${rule.name} 没有剧集"
            // 列表就绪即预解析直链：点集数零等待。
            if (rule.isNivii && cached.isNotEmpty()) {
                // 预热 token + 中转握手：第一个点击少两个 HTTPS 往返
                NiviiClient.warmUp()
                // 全集预解析（原来只 6+2 集）：起播后后台把整部片
                // 的直链都解析好，连续看剧越切越快，最终全程秒切。
                KazumiEngine.prefetchNiviiDirect(
                    rule,
                    cached.flatMap { r -> r.episodes.map { it.url } }
                )
            }
            // 续播优先：有续播记录就续播，不再自动选第一集
            applyResumeSession(cached)
            // stale 命中：后台静默补最新集数（只在集数变多时替换，不动当前选集）
            if (staleRefreshUrl != null) {
                val refreshUrl = staleRefreshUrl
                launch {
                    val latest = runCatching {
                        KazumiEngine.refreshChaptersQuiet(rule, refreshUrl)
                    }.getOrNull()
                    if (latest != null && latest.size > roads.size) {
                        roads = latest
                        message = ""
                    }
                }
            }
            // 命中预加载缓存时自动选中第一集并直接开播 ——
            // 用户诉求「进去就不用加载」，剧集已就绪却还要再点一次选集等于白等。
            // 注：playEpisode 定义在本函数之后（Kotlin 局部函数需先声明），
            // 所以这里只设置「待自动播放」标记，由下方 LaunchedEffect 统一执行。
            val firstEp: PlayEpisode? = if (cached.isNotEmpty() && selectedEp == null) {
                cached.first().episodes.firstOrNull()
            } else null
            if (firstEp != null) {
                selectedEp = firstEp
                selectedEpIndex = 0
                // 补上 currentEpUrl：续播通道（applyResumeSession）
                // 两处都会设它，这里不设会让「起播 effect 读 currentEpUrl 取
                // savedPos」在极端时序下读到空/旧值，串到别的集的观看位置
                currentEpUrl = firstEp.url
                // 非会员不自动播放：只选中第一集，
                // 等用户点播放区的「看广告解锁」再起播
                if (memberActive) {
                    pendingLoad.set(firstEp.url)
                    autoPlayTick++
                } else {
                    pendingLoad.set("")
                }
            }
            return@LaunchedEffect
        }
        val direct = AnimePlaySession.startUrl.takeIf {
            it.isNotBlank() && rule.name == AnimePlaySession.ruleName
        }
        // 接口模式（最大/魔都）：chapters 内部会拿关键词重新检索并按
        // 精确→前缀→包含匹配，不必先 search 一轮 —— 少一次网络往返，少一个故障点。
        val pageUrl = direct ?: if (rule.isApi) {
            effectiveQuery.takeIf { it.isNotBlank() }
        } else if (rule.isNivii) {
            // Nivii 源不先跑 bestHit：直接把剧名交给 chapters，
            // 内部 search+detail 二次合并，少一次完整的 WS 往返。
            // 检索词必须是真实片名：effectiveQuery 可能是 av_ 变体 id
            // 或别名，拿去 Nivii 搜必然空。元数据 effect 用的就是 title，
            // 统一成同一个词，两处才能共用同一次搜索的结果。
            val kw = if (effectiveQuery.isBlank() || effectiveQuery.startsWith("av_")) {
                title
            } else {
                effectiveQuery.trim()
            }
            "nivii://" + kw
        } else {
            runCatching { KazumiEngine.bestHit(rule, effectiveQuery) }.getOrNull()?.url
        }
        // 记下解析出的地址，供星标写入收藏/追番时复用。
        if (!pageUrl.isNullOrBlank()) resolvedPageUrl = pageUrl
        if (pageUrl.isNullOrBlank()) {
            val why = KazumiEngine.lastError
            message = if (why.isBlank()) "${rule.name} 没有这部" else "${rule.name} 搜索失败：$why"
            loading = false
            return@LaunchedEffect
        }
        // Canceled 自动重试：预载被播放优先逻辑砍断时会报
        // "WS 失败 IOException: Canceled"，这不是真失败 —— 等 1 秒重拉，
        // 最多 3 次，用户不再看到这个报错也不用手动下拉刷新。
        // 重试范围扩大到所有瞬发传输故障（WS 被服务端掐断 /
        // Socket closed / 超时 / 空响应）：弱网下一次 Socket closed 旧逻辑
        // 直接放弃，而源本身往往是好的（沙箱复现 ZEY4K 全程成功）——
        // 用户反馈「第一个播放源怎么不行」就是这么来的。搜索成功但
        // 真的没有这部片（如 ZEY4K2 无仙逆）不属于瞬发故障，不重试。
        var list = emptyList<PlayRoad>()
        var why = ""
        for (attempt in 1..3) {
            list = runCatching { KazumiEngine.chapters(rule, pageUrl) }.getOrDefault(emptyList())
            why = KazumiEngine.lastError
            if (list.isNotEmpty()) break
            val transient = why.contains("WS 失败") || why.contains("WS 关闭") ||
                why.contains("Socket") || why.contains("Canceled") || why.contains("取消") ||
                why.contains("超时") || why.contains("空响应")
            if (!transient || attempt == 3) break
            kotlinx.coroutines.delay(1_500L)
        }
        roads = list
        loading = false
        // 续播：现场拉到列表后同样尝试恢复上次的集（直链有效直接续播）
        applyResumeSession(list)
        // 现场拉到列表后同样预解析直链
        if (rule.isNivii && list.isNotEmpty()) {
            NiviiClient.warmUp()
            KazumiEngine.prefetchNiviiDirect(
                rule,
                list.flatMap { r -> r.episodes.map { it.url } }
            )
        }
        // Nivii 双源互备：ZEY4K / ZEY4K2 是同一套云端爬虫的两个实例，
        // 一个的 WS 断了另一个往往正常（用户实测 ZEY4K 报「代答回传失败」时
        // ZEY4K2 能播）。以前只有 ZEY4K2 → ZEY4K 单向回退，现在双向：当前源
        // 取剧集失败就自动换到另一个，不用用户手动点「换源」。
        if (list.isEmpty() && rule.isNivii && !sourceFallbackUsed) {
            // 互备切换同样受档位约束：ZEY4K/ZEY4K2 仅 SVIP 可用，
            // 非 SVIP 取剧集失败时不往未解锁的源上切。
            val allowed = if (memberActive) MemberShip.effectiveTier().allowedSourceNames
                         else com.duck.acg.data.MemberTier.NONE.allowedSourceNames
            val altIndex = KazumiRules.all.indexOfFirst {
                it.isNivii && it.sourceKey != rule.sourceKey && it.name in allowed
            }
            if (altIndex >= 0) {
                sourceFallbackUsed = true
                ruleIndex = altIndex
                effectiveQuery = if (query.startsWith("av_")) title else query
                selectedEp = null
                selectedEpIndex = -1
                roads = emptyList()
                roadIndex = 0
                if (AnimePlaySession.isDongpian) useDongpian = false
                message = "已自动切换到 ${KazumiRules.all[altIndex].name}"
                return@LaunchedEffect
            }
        }
        val why2 = if (list.isNotEmpty()) "" else why
        message = when {
            list.isNotEmpty() -> ""
            why2.contains("Canceled") || why2.contains("取消") -> "${rule.name} 线路忙，请稍后下拉重试"
            why2.isNotBlank() -> "${rule.name} 取剧集失败：$why2"
            else -> "${rule.name} 没有剧集"
        }
    }

    // 原 fix89 的「换规则/线路后按集号自动恢复选中」逻辑已移除。
    //
    // 用户明确要求：切换线路/规则后集数要回到白底（未选中）、重新选一集，
    // 这样才能确认「确实切过去了」。原 fix89 的自动恢复与此诉求相反 ——
    // 加上 dongpian 三条线路共用同一个 episodeToken（高亮判定靠 url 比较，
    // 切换后恒为 true），恢复与否视觉上都看不出变化，索性整段去掉。
    //
    // 选集清空统一在「线路」「播放规则」两行的 Chip.onClick 里完成
    // （见下方 UI 处），选中态由用户重新点集数建立。

    LaunchedEffect(sniffKey) {
        if (sniffKey == 0) return@LaunchedEffect
        val ep = selectedEp ?: return@LaunchedEffect
        sniffing = true
        // 3.5.43 测量WebView 已开始加载，进入轮询等待 DOM 抠出地址
        PlaybackTrace.mark("WebView 嗅探轮询开始")
        // 轮询间隔 500ms → 200ms：首地址就绪后最多少等 300ms。
        // 次数同步放大到 150 次，总超时仍是 30 秒，行为不变。
        repeat(150) {
            delay(200)
            // 页面加载后由 WebView 用 JS 从 DOM 里抠出的直链
            val g = grabbedUrls.value.lastOrNull() ?: return@repeat
            val url = g
            // 3.5.43 测量嗅探命中
            PlaybackTrace.mark("嗅探到直链（DOM 提取）")
            val cookies: String? = null
            val ua = KazumiEngine.UA
            sniffing = false
            val mediaOrigin = runCatching {
                val u = java.net.URI(url)
                "${u.scheme}://${u.host}/"
            }.getOrDefault(rule.baseUrl)
            val headers = buildMap {
                put("User-Agent", ua?.takeIf { it.isNotBlank() } ?: KazumiEngine.UA)
                put("Referer", mediaOrigin)
                cookies?.takeIf { it.isNotBlank() }?.let { put("Cookie", it) }
            }
            if (sniffMode == "download") {
                vm.enqueueEpisode(
                    url = url,
                    seriesTitle = AnimePlaySession.title.ifBlank { title },
                    episodeIndex = (currentRoad?.episodes?.indexOf(ep) ?: -1) + 1,
                    episodeName = ep.name,
                    coverUrl = AnimePlaySession.cover.takeIf { it.isNotBlank() }
                )
                vm.showMessage("已加入下载列表: $title ${ep.name}")
            } else {
                playerMediaUrl = url
                // 记录这条流所属的集（与 selectedEp 可能暂时不一致）
                mediaEpUrl = ep.url
                playerHeaders = headers
                // 嗅探到的也可能是 m3u8 master，同样解析最高画质变体
                if (KazumiEngine.isDirectMedia(url)) {
                    directReferer = mediaOrigin
                    directUrl = url
                }
            }
            return@LaunchedEffect
        }
        sniffing = false
        message = "这一集没抓到播放地址，换条线路试试"
    }

    // Nivii 播放地址解析：调云端爬虫 play action 拿真实直链，然后播放/下载。
    fun resolveNiviiAndPlay(ep: PlayEpisode, mode: String) {
        sniffing = true
        message = "正在解析 ${ep.name}…"
        com.duck.acg.data.AppLog.i("解析", "${rule.name} ${ep.name} 开始解析")
        resolveJob?.cancel()
        resolveJob = scope.launch {
            // 秒切：命中预解析缓存就直接起播，不再进重试循环。
            // 用户换源时最想要的是「立刻换过去」，缓存刚好覆盖这个场景。
            KazumiEngine.niviiResolveCache[ep.url]?.let { (ts, v) ->
                if (v.isNotBlank() && System.currentTimeMillis() - ts < 20 * 60_000L) {
                    sniffing = false
                    message = ""
                    val origin = runCatching {
                        val u = java.net.URI(v); "${u.scheme}://${u.host}/"
                    }.getOrDefault(rule.baseUrl)
                    if (mode == "download") {
                        vm.enqueueEpisode(
                            url = v,
                            seriesTitle = AnimePlaySession.title.ifBlank { title },
                            episodeIndex = (currentRoad?.episodes?.indexOf(ep) ?: -1) + 1,
                            episodeName = ep.name,
                            coverUrl = AnimePlaySession.cover.takeIf { it.isNotBlank() }
                        )
                        vm.showMessage("已加入下载列表: $title ${ep.name}")
                    } else {
                        playerMediaUrl = v
                        // 记录这条流所属的集
                        mediaEpUrl = ep.url
                        playerHeaders = mapOf(
                            "User-Agent" to KazumiEngine.UA,
                            "Referer" to origin,
                            "Origin" to origin.trimEnd('/')
                        )
                        directUrl = v
                        directReferer = origin
                    }
                    return@launch
                }
            }
            // 解析重试 1 次 → 2 次：云端桥偶发断连，多试一次
            // 能救回大部分"解析失败"，比让用户手动换源体验好。
            // 失败后自动换到另一个 Nivii 源、找同集号直接起播，
            // 不再只甩一句「解析失败」让用户自己点「换源」。
            var direct = ""
            var referer = ""
            suspend fun tryResolve(r: KazumiRule, e: PlayEpisode): Pair<String, String> {
                for (attempt in 1..2) {
                    val res = withContext(Dispatchers.IO) {
                        runCatching { KazumiEngine.resolveNivii(r, e.url) }.getOrDefault("" to "")
                    }
                    if (res.first.isNotBlank()) return res
                    if (attempt < 2) {
                        message = "正在重试解析 ${e.name}…（$attempt/1）"
                        com.duck.acg.data.AppLog.w("解析", "${r.name} ${e.name} 第 $attempt 次失败，重试中")
                        kotlinx.coroutines.delay(600L)
                    }
                }
                return "" to ""
            }
            val first = tryResolve(rule, ep)
            direct = first.first
            referer = first.second
            if (direct.isBlank() && rule.isNivii && !sourceFallbackUsed) {
                val allowed = if (memberActive) MemberShip.effectiveTier().allowedSourceNames
                             else com.duck.acg.data.MemberTier.NONE.allowedSourceNames
                val altIndex = KazumiRules.all.indexOfFirst {
                    it.isNivii && it.sourceKey != rule.sourceKey && it.name in allowed
                }
                if (altIndex >= 0) {
                    val altRule = KazumiRules.all[altIndex]
                    val kw = if (effectiveQuery.startsWith("av_")) title else effectiveQuery
                    message = "当前源解析失败，自动切换 ${altRule.name}…"
                    val altRoads = withContext(Dispatchers.IO) {
                        runCatching { KazumiEngine.chapters(altRule, "nivii://$kw") }
                            .getOrDefault(emptyList())
                    }
                    // 按集号对齐（第 5 集 → 第 5 集），对不上就取第一集
                    val epNum = Regex("\\d+").find(ep.name)?.value?.toIntOrNull()
                    var bestRi = 0
                    var altEp: PlayEpisode? = null
                    altRoads.forEachIndexed { ri, road ->
                        if (altEp == null) {
                            val hit = road.episodes.firstOrNull {
                                epNum != null &&
                                    Regex("\\d+").find(it.name)?.value?.toIntOrNull() == epNum
                            }
                            if (hit != null) {
                                bestRi = ri
                                altEp = hit
                            }
                        }
                    }
                    if (altEp == null && altRoads.isNotEmpty()) {
                        altEp = altRoads.first().episodes.firstOrNull()
                        bestRi = 0
                    }
                    val target = altEp
                    if (target != null) {
                        sourceFallbackUsed = true
                        val second = tryResolve(altRule, target)
                        if (second.first.isNotBlank()) {
                            direct = second.first
                            referer = second.second
                            ruleIndex = altIndex
                            roads = altRoads
                            roadIndex = bestRi
                            selectedEp = target
                            selectedEpIndex = altRoads.getOrNull(bestRi)
                                ?.episodes?.indexOf(target) ?: -1
                            currentEpUrl = target.url
                            mediaEpUrl = target.url
                            com.duck.acg.data.AppLog.i("解析", "已自动切换到 ${altRule.name} 并起播 ${target.name}")
                        }
                    }
                }
            }
            sniffing = false
            if (direct.isBlank()) {
                message = "解析失败，可点其它播放源试试"
                com.duck.acg.data.AppLog.e("解析", "${rule.name} ${ep.name} 两次解析均失败")
                return@launch
            }
            message = ""
            val origin = runCatching {
                val u = java.net.URI(direct)
                "${u.scheme}://${u.host}/"
            }.getOrDefault(rule.baseUrl)
            val headers = buildMap {
                put("User-Agent", KazumiEngine.UA)
                put("Referer", referer.ifBlank { origin })
                put("Origin", origin.trimEnd('/'))
            }
            if (mode == "download") {
                vm.enqueueEpisode(
                    url = direct,
                    seriesTitle = AnimePlaySession.title.ifBlank { title },
                    episodeIndex = (currentRoad?.episodes?.indexOf(ep) ?: -1) + 1,
                    episodeName = ep.name,
                    coverUrl = AnimePlaySession.cover.takeIf { it.isNotBlank() }
                )
                vm.showMessage("已加入下载列表: $title ${ep.name}")
            } else {
                playerMediaUrl = direct
                // 记录这条流所属的集
                mediaEpUrl = ep.url
                playerHeaders = headers
                directUrl = direct
                directReferer = referer.ifBlank { origin }
            }
        }
    }

    // 站点规则的服务端解析：拿集数页源码，正则抠出明文直链。
    //
    // 命中 → 直接播放；未命中 → 退回 WebView 嗅探（兜底，不能更差）。
    // 嗅探入口先用 resolveFinalUrl 把重定向链走完 —— baimao 的播放页
    // `www.baimaodm.com`（被污染）会 301 到 `bmmdmm.com`（正常），WebView
    // 自己跳不过被污染的第一步，必须先把最终 URL 拿到手再交给它。
    fun serviceResolve(ep: PlayEpisode, mode: String) {
        sniffing = true
        message = "正在解析 ${ep.name}…"
        resolveJob?.cancel()
        resolveJob = scope.launch {
            // 1) 先把 301 链走完，拿到 WebView 真正能打开的 URL
            val jumpUrl = withContext(Dispatchers.IO) {
                runCatching { KazumiEngine.resolveFinalUrl(ep.url) }.getOrNull() ?: ep.url
            }
            // 3.5.43 测量301 跳转链解析耗时
            PlaybackTrace.mark("跳转链解析完成")
            // 2) 页面明文写着直链的站点（directMark）才尝试正则抠取；
            // JS 注入型站点（如 baimao）源码里没有直链，跳过省一次请求
            val direct = if (rule.directMark.isNotBlank()) {
                withContext(Dispatchers.IO) {
                    runCatching { KazumiEngine.resolveDirect(jumpUrl, rule.baseUrl) }.getOrNull()
                }
            } else null
            // 2.5) DM84 番剧修复hhplayer 型播放页：直链由第三方解析器
            // 的 `POST /api/parse` 现场签发，藏在跨域 iframe 里 ——
            // 宿主 WebView 的嗅探永远看不到它，所以以前必然空转到超时。
            // 这里用 OkHttp 复刻它的三步握手直接换出 m3u8。
            // 成本很低（两次 GET + 一次 POST，实测 1 秒级），且失败即安静
            // 返回 null 退回原嗅探路径，不会比修复前更差。
            val resolved = direct?.takeIf { it.isNotBlank() }
                ?: withContext(Dispatchers.IO) {
                    runCatching { KazumiEngine.resolveHhplayer(jumpUrl, rule.baseUrl) }.getOrNull()
                }
            // 3.5.43 测量明文直链 / hhplayer 握手结果
            PlaybackTrace.mark(
                if (resolved.isNullOrBlank()) "直链未命中 → 转 WebView 嗅探" else "直链已抠出"
            )
            if (resolved.isNullOrBlank()) {
                // 没抠到明文直链 → WebView 嗅探（加载的是 jumpUrl，不是被污染的入口）
                sniffMode = mode
                grabbedUrls.value = emptyList()
                pageRef.set(jumpUrl)
                pendingLoad.set(jumpUrl)
                sniffKey++
                return@launch
            }
            val dir = resolved
            val origin = runCatching {
                val u = java.net.URI(dir)
                "${u.scheme}://${u.host}/"
            }.getOrDefault(rule.baseUrl)
            val headers = buildMap {
                put("User-Agent", KazumiEngine.UA)
                put("Referer", jumpUrl)
                put("Origin", origin.trimEnd('/'))
            }
            sniffing = false
            message = ""
            if (mode == "download") {
                vm.enqueueEpisode(
                    url = dir,
                    seriesTitle = AnimePlaySession.title.ifBlank { title },
                    episodeIndex = (currentRoad?.episodes?.indexOf(ep) ?: -1) + 1,
                    episodeName = ep.name,
                    coverUrl = AnimePlaySession.cover.takeIf { it.isNotBlank() }
                )
                vm.showMessage("已加入下载列表: $title ${ep.name}")
            } else {
                playerMediaUrl = dir
                // 记录这条流所属的集
                mediaEpUrl = ep.url
                playerHeaders = headers
                directUrl = dir
                directReferer = jumpUrl
            }
        }
    }

    // 直链片源：跳过嗅探直接播放/下载。headers 用源站 Origin 过防盗链。
    fun playDirect(ep: PlayEpisode, mode: String) {
        val origin = runCatching {
            val u = java.net.URI(ep.url)
            "${u.scheme}://${u.host}/"
        }.getOrDefault(rule.baseUrl)
        val headers = buildMap {
            put("User-Agent", KazumiEngine.UA)
            put("Referer", origin)
            put("Origin", origin.trimEnd('/'))
        }
        sniffing = false
        message = ""
        if (mode == "download") {
            vm.enqueueEpisode(
                    url = ep.url,
                    seriesTitle = AnimePlaySession.title.ifBlank { title },
                    episodeIndex = (currentRoad?.episodes?.indexOf(ep) ?: -1) + 1,
                    episodeName = ep.name,
                    coverUrl = AnimePlaySession.cover.takeIf { it.isNotBlank() }
                )
            vm.showMessage("已加入下载列表: $title ${ep.name}")
        } else {
            // 先出画面（master 地址），同时后台解析出最高码率变体再无缝替换，
            // 避免等解析造成的卡顿；解析失败就继续用 master。
            playerMediaUrl = ep.url
            // 记录这条流所属的集
            mediaEpUrl = ep.url
            playerHeaders = headers
            directUrl = ep.url
            directReferer = origin
        }
    }

    // dongpian 播放：用 (episodeToken, lineLabel) 调云端 resolve 拿真实直链。
    // 内部先 resolve 拿该集的 line_options，再 resolve-line 换地址。
    fun playDongpian(ep: PlayEpisode, mode: String) {
        // currentRoad.name 是显示名 → 解析要用原始线路名
        val lineLabel = com.duck.acg.data.dongpian.lineRawBase(currentRoad?.name ?: DEFAULT_LINE)
        sniffing = true
        message = "正在解析 ${ep.name}（$lineLabel）…"
        com.duck.acg.data.AppLog.i("解析", "官方线路 $lineLabel | ${ep.name}")
        resolveJob?.cancel()
        resolveJob = scope.launch {
            // 不再只试用户选中的那一条线路。
            // souju6 官方线路靠匿名会话解锁（引擎内自愈），但个别
            // 线路仍可能 playback_line_unavailable —— 所以这里逐条试（官方线
            // 在前、采集源直链兜底），全失败时按真实原因提示，而不是笼统地
            // 说「没抓到播放地址」。
            val outcome = withContext(Dispatchers.IO) {
                runCatching { DongpianEngine.resolvePlayUrlWithFallback(ep.url, lineLabel) }
                    .getOrElse { DongpianEngine.ResolveOutcome("", lineLabel, "error") }
            }
            // 3.5.41 测量解析直链这一段到底花了多久
            PlaybackTrace.mark(
                "解析完成（线路 ${outcome.lineLabel}，" +
                    if (outcome.ok) "成功）" else "失败:${outcome.reason}）"
            )
            sniffing = false
            val direct = outcome.url
            if (direct.isBlank()) {
                PlaybackTrace.end("解析失败，起播中止")
                com.duck.acg.data.AppLog.e(
                    "解析",
                    "官方线路 $lineLabel | ${ep.name} | reason=${outcome.reason} detail=${outcome.detail}"
                )
                message = when (outcome.reason) {
                    "no_line" -> "该集没有可用的官方线路"
                    "need_login" -> "该线路需要登录才能播放，请换一条线路或片源"
                    "expired" -> "播放标识已失效，请换一条线路或稍后再试"
                    "unavailable" -> "该集所有官方线路当前均不可用，请换其他片源"
                    // 拼上服务端错误码（如 invalid_request_signature /
                    // http_403 / network），用户反馈截图能直接定位问题
                    else -> if (outcome.detail.isBlank()) "这一集没抓到播放地址，换条线路试试"
                            else "解析失败（${outcome.detail}），已自动换新会话重试仍失败，请稍后再试"
                }
                return@launch
            }
            message = ""
            // Referer/Origin 必须用直链自身 origin，不能写死 souju6.ai：
            // 实测华为云 CDN（官方B 的 *.onewsvod.com）对 Referer=souju6.ai 直接 403，
            // 带自身 origin（或不带）都是 206；字节系 CDN 不校验，写自身 origin 均兼容。
            val origin = runCatching {
                val u = java.net.URI(direct)
                "${u.scheme}://${u.host}/"
            }.getOrDefault("https://souju6.ai/")
            val headers = buildMap {
                put("User-Agent", KazumiEngine.UA)
                put("Referer", origin.trimEnd('/') + "/")
                put("Origin", origin.trimEnd('/'))
            }
            if (mode == "download") {
                vm.enqueueEpisode(
                    url = direct,
                    seriesTitle = AnimePlaySession.title.ifBlank { title },
                    episodeIndex = (currentRoad?.episodes?.indexOf(ep) ?: -1) + 1,
                    episodeName = ep.name,
                    coverUrl = AnimePlaySession.cover.takeIf { it.isNotBlank() }
                )
                vm.showMessage("已加入下载列表: $title ${ep.name}")
            } else {
                playerMediaUrl = direct
                // 记录这条流所属的集
                mediaEpUrl = ep.url
                playerHeaders = headers
                directUrl = direct
                directReferer = origin
            }
        }
    }

    // 选中并播放指定剧集（封装三种片源的解析分发）。
    // 选集点击、自动播放下一集、下一集按钮都走这里，保证行为一致。
    fun playEpisode(ep: PlayEpisode) {
        // 同一集正在解析时，重复点击直接忽略。
        // 原来只有 600ms 去抖：用户性子急连点（日志里 4 秒点了 12 次），
        // 每次点击都会 cancel 上一轮的解析协程 → WS 被掐断、服务端白跑，
        // 最后一轮又等了十几秒，观感就是「点了没反应、一直播第一集」。
        // 现在的语义：同一集解析未完成 → 忽略；换别的集 → 正常切换。
        val nowMs = System.currentTimeMillis()
        if (ep.url == lastPlayEpUrl && (resolveJob?.isActive == true || nowMs - lastPlayAtMs < 600L)) {
            com.duck.acg.data.AppLog.i("耗时", "忽略重复起播（同集解析中）：${ep.name}")
            return
        }
        lastPlayEpUrl = ep.url
        lastPlayAtMs = nowMs
        // 3.5.41 测量以「用户点击这一集」为起播计时起点
        PlaybackTrace.start("点击 ${ep.name}")
        selectedEp = ep
        currentEpUrl = ep.url
        // 记下当前集在所属线路里的序号，切规则后据此恢复选中
        selectedEpIndex = currentRoad?.episodes?.indexOf(ep) ?: -1
        // 规则级 dongpian（1080P-官方Z 等）与页面级 dongpian 路由一样，
        // 集数里存的是 episodeToken，必须走 cloud resolve 换直链。
        if (useDongpian || KazumiRules.all.getOrNull(ruleIndex)?.isDongpian == true) {
            playDongpian(ep, "play")
            return
        }
        when {
            // Nivii 云端爬虫：地址是 nivii:// 编码，
            // 需调 play action 换出真实直链再播。
            KazumiEngine.isNiviiUrl(ep.url) ->
                resolveNiviiAndPlay(ep, "play")
            // 直链片源（maccms 接口模式）：地址本身就是 m3u8，
            // 直接喂播放器，不用 WebView 嗅探。
            KazumiEngine.isDirectMedia(ep.url) ->
                playDirect(ep, "play")
            else ->
                // 站点规则统一走 serviceResolve。
                serviceResolve(ep, "play")
        }
    }

    // 消费自动起播标记：等 playEpisode 已定义后触发一次，
    // 实现「剧集已缓存 → 进页直接开播」，无需用户再点选集。
    // 改用单调递增的 tick 做 key：布尔标记 true→true 不会重新
    // 触发 effect（续播恢复与自动选第一集两条通道交错时丢触发就是这么
    // 来的）。每次置待播 tick+1，必定重新触发；播放对象以当前 selectedEp
    // 为准（置待播与触发之间用户又点了别的集，就播用户选的那集）。
    LaunchedEffect(autoPlayTick) {
        if (autoPlayTick == 0) return@LaunchedEffect
        // 免登录未登录一律不起播（含续播自动恢复）；
        // 进入播放页本身不弹提示（用户要求），只有主动点播放才提示
        if (user == null) return@LaunchedEffect
        val ep = selectedEp ?: return@LaunchedEffect
        playEpisode(ep)
    }

    // ──广告全部移除：不再播放激励视频 ──
    // 这个入口保留只为兼容旧调用点：直接起播用户想看的集，不再拦截。
    fun watchAdUnlock(ep: PlayEpisode? = selectedEp) {
        val target = ep ?: selectedEp ?: currentRoad?.episodes?.firstOrNull() ?: return
        playEpisode(target)
    }

    // 是否还有下一集（用于自动续播与下一集按钮显隐）。
    fun hasNextEpisode(): Boolean {        val road = currentRoad ?: return false
        val ep = selectedEp ?: return false
        return road.episodes.indexOf(ep) < road.episodes.size - 1
    }

    // 播放下一集（正序意义下的下一集）。无下一集则什么也不做。
    fun playNextEpisode() {
        val road = currentRoad ?: return
        val ep = selectedEp ?: return
        val idx = road.episodes.indexOf(ep)
        if (idx < 0 || idx >= road.episodes.size - 1) return
        playEpisode(road.episodes[idx + 1])
    }

    // 播放结束 → 自动播放下一集
    LaunchedEffect(playerState) {
        if (playerState == Player.STATE_ENDED && hasNextEpisode()) {
            playNextEpisode()
        }
    }

    // 批量下载
    fun startDownloadBatch(indices: Set<Int>) {
        if (currentRoad == null) return
        val eps = currentRoad.episodes
        indices.forEach { idx ->
            val ep = eps.getOrNull(idx) ?: return@forEach
            selectedEp = ep
            // dongpian 路由：episodeToken 不是直链，统一走 playDongpian 解析
            // 规则级 dongpian（1080P-官方Z 等）同样要解析，不能走嗅探。
            if (useDongpian || KazumiRules.all.getOrNull(ruleIndex)?.isDongpian == true) {
                playDongpian(ep, "download")
                return@forEach
            }
            when {
                // Nivii：先解析直链再下载
                KazumiEngine.isNiviiUrl(ep.url) -> {
                    resolveNiviiAndPlay(ep, "download")
                    return@forEach
                }
                // 直链片源直接入队，不用嗅探
                KazumiEngine.isDirectMedia(ep.url) -> {
                    playDirect(ep, "download")
                    return@forEach
                }
            }
            sniffMode = "download"
            sniffing = true
                message = "正在解析 ${ep.name} 下载地址…"
                grabbedUrls.value = emptyList()
            pageRef.set(ep.url)
            pendingLoad.set(ep.url)
            sniffKey++
        }
    }

    // 抽屉玻璃采样源只录播放器画面（PlayerView 子树）。
    // 抽屉与本页控制栏都是它的兄弟节点 —— 采样源不含采样者，杜绝自引用崩溃；
    // 模糊透出的就是背后的视频画面本身，效果与退出登录弹窗一致。
    val videoBackdrop = rememberLayerBackdrop()

    // ---- 投屏（与离线播放器共用 CastManager / CastDeviceSheet）----
    // CastManager 是进程级单例，从别处发起的投屏在这里也读得到。
    val castState by CastManager.state.collectAsState()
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

    // ---- 画中画小窗：只渲染视频画面 ----
    // 目标：小窗里绝不能出现详情页 UI（标题栏 / 详情 tab / 按钮 / 遮罩）。
    // 因此这里直接分支出一个「只有 PlayerView」的整屏黑底画面并 return。
    // player 由上方 remember 持有，分支切换不会重建或释放 ExoPlayer。
    if (PlaybackHub.pipMode.value && playerMediaUrl != null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black),
            contentAlignment = Alignment.Center
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    (android.view.LayoutInflater.from(ctx).inflate(
                        com.duck.acg.R.layout.player_texture_view, null, false
                    ) as PlayerView).apply {
                        this.player = player
                        useController = false
                        // 小窗保持 16:9、黑边填充，不做裁剪
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    }
                },
                update = { it.player = player }
            )
        }
        return
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            // 页面底色（含状态栏那一条）也改纯白，顶部整条才是纯白
            .background(Color.White)
    ) {
        // 遮罩覆盖状态栏状态栏内边距下沉到内容列：根 Box 铺满整屏（含状态栏），
        // 抽屉遮罩作为根 Box 的兄弟节点就能盖住状态栏那一条，不再露出白条。
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(if (isFullscreen) WindowInsets(0) else WindowInsets.statusBars)
        ) {
            if (!isFullscreen) {
                BackTopBar(
                    title = title,
                    onBack = onBack,
                    // 播放页顶栏统一白色（用户要求：顶部不要跟随主题色）
                    background = Color.White,
                    actions = {
                        // 原顶栏右上角的追番星标已按用户要求删除；
                        // 收藏/追番入口保留在下方操作行的「收藏」文字按钮。
                    }
                )
            }

            // 嵌入式播放器区域：竖屏按视频真实比例（无黑边），全屏铺满整屏。
            BoxWithConstraints(
                modifier = if (isFullscreen) {
                    Modifier.fillMaxSize().background(Color.Black)
                } else {
                    Modifier.fillMaxWidth().aspectRatio(videoAspect).background(Color.Black)
                }
            ) {
                if (playerMediaUrl != null) {
                    // 画面尺寸按「视频真实比例」自适应，保证画面贴住上下、不超出屏幕：
                    // 横屏「适应」= 高度撑满、宽度按比例居中 → 左右黑边、上下无黑边；
                    // 竖屏 = 宽度撑满、高度按比例 → 画面填满容器、无黑边；
                    // 「填充」= 铺满整块容器由 PlayerView ZOOM 裁切。
                    // 控制条等仍相对外层铺满，不受影响。
                    // 横屏「适应」下画面显示区的宽高（按视频真实比例）：
                    // 高度优先按屏幕高撑满、宽度按比例；若宽度超出屏幕则改按宽度撑满。
                    val fitW = maxHeight * videoAspect
                    val displayW = fitW.coerceAtMost(maxWidth)
                    val displayH = (displayW / videoAspect).coerceAtMost(maxHeight)
                    val frameModifier = if (isFullscreen) {
                        if (resizeMode == AspectRatioFrameLayout.RESIZE_MODE_FIT) {
                            // 适应：用显式 width/height 把画面框锁成视频比例，
                            // 居中后两侧露出的黑底就是黑边（不依赖 aspectRatio 修饰符、
                            // 也不依赖播放器内部 FIT 缩放，那两条链在某些机型上不生效）。
                            Modifier.width(displayW).height(displayH)
                        } else {
                            // 填充：画面等比放大铺满整屏、裁切多余部分 → 无黑边
                            Modifier.fillMaxSize()
                        }
                    } else {
                        // 竖屏：容器按视频真实比例，画面填满容器、上下无黑边
                        Modifier.fillMaxWidth().aspectRatio(videoAspect)
                    }
                    AndroidView(
                        modifier = frameModifier
                            .align(Alignment.Center)
                            .layerBackdrop(videoBackdrop),
                        factory = { ctx ->
                            // 改用 texture_view 渲染：SurfaceView 的视频帧在独立硬件
                            // 合成层，layerBackdrop 录不到（玻璃采样只有黑底）；TextureView
                            // 的帧参与 View 绘制，玻璃才能透出模糊的视频画面（弹窗同款效果）。
                            val initialMode = resizeMode
                            (android.view.LayoutInflater.from(ctx).inflate(
                                com.duck.acg.R.layout.player_texture_view, null, false
                            ) as PlayerView).apply {
                                this.player = player
                                useController = false
                                this.resizeMode = initialMode
                            }
                        },
                        // 比例切换时同步到 PlayerView：FIT=适应（留黑边）、
                        // ZOOM=填充（裁切铺满、保持比例不变形）。
                        update = { view ->
                            view.resizeMode = resizeMode
                            // 显式把视频真实比例喂给 PlayerView 内部的画面框。
                            // FIT 必须拿到这个比例才知道该缩到多宽、两侧留多少黑边；
                            // 缺了它 FIT 会退化成铺满，正是「适应没黑边」的根因。
                            view.findViewById<AspectRatioFrameLayout>(
                                androidx.media3.ui.R.id.exo_content_frame
                            )?.setAspectRatio(videoAspect)
                        }
                    )
                    // 横屏「适应」黑边兜底：在画面左右两侧直接盖黑色竖条。
                    // 即使画面框尺寸计算或播放器缩放出现偏差，这两条黑边也一定可见，
                    // 保证 16:9 视频在更宽屏幕上左右有黑边、上下贴满。
                    if (isFullscreen && resizeMode == AspectRatioFrameLayout.RESIZE_MODE_FIT) {
                        val barW = (maxWidth - displayW) / 2f
                        if (barW > 0.dp) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterStart)
                                    .width(barW)
                                    .fillMaxHeight()
                                    .background(Color.Black)
                            )
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .width(barW)
                                    .fillMaxHeight()
                                    .background(Color.Black)
                            )
                        }
                    }

                    // 真实缓冲指示：ExoPlayer 处于缓冲态时显示圆形加载，就绪即消失
                    if (playerState == Player.STATE_BUFFERING) {
                        Box(
                            modifier = Modifier.matchParentSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(46.dp),
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = Color.White.copy(alpha = 0.22f),
                                strokeWidth = 4.dp
                            )
                        }
                    }
                } else {
                    // 黑底 + 中央状态：解析中显示圆形加载（与嗅探真实状态同步），否则显示按钮
                    Box(
                        modifier = Modifier.fillMaxSize().background(Color.Black),
                        contentAlignment = Alignment.Center
                    ) {
                        if (sniffing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(46.dp),
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = Color.White.copy(alpha = 0.22f),
                                strokeWidth = 4.dp
                            )
                        } else if (user == null) {
                            // 免登录未登录不能观看：长方形、蓝底、白字「未登录」（左侧锁图标）
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(MaterialTheme.colorScheme.primary)
                                    .pressScaleClickable { vm.showMessage("未登录") }
                                    .padding(horizontal = 26.dp, vertical = 13.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Rounded.Lock,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    "未登录",
                                    color = Color.White,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        } else {
                            // 广告全部移除：不再显示「看广告解锁」，
                            // 统一显示播放按钮，点集数直接起播。
                            Box(
                                modifier = Modifier.size(56.dp).clip(RoundedCornerShape(50))
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = "播放", tint = Color.White, modifier = Modifier.size(32.dp))
                            }
                        }
                    }
                }

                // 锁定态专用手势层：锁定后仍能点画面切暂停/播放，锁按钮也跟着显隐。
                // 其余手势（音量/亮度/长按/双击）一律禁用，防误触。
                if (playerMediaUrl != null && locked) {
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .pointerInputGestures(
                                onTap = {
                                    if (player.isPlaying) player.pause() else player.play()
                                    controlsVisible = !controlsVisible
                                    controlsTick++
                                },
                                onDoubleTap = {},
                                onLeftDrag = {},
                                onRightDrag = {}
                            )
                    )
                }

                // 手势层与离线播放器统一（覆盖整块播放区）：
                // 单击切换控制栏、双击暂停/继续、长按临时 2x、
                // 左半屏上下拖调音量、右半屏上下拖调亮度。
                if (playerMediaUrl != null && !locked) {
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .pointerInputGestures(
                                onTap = {
                                    controlsVisible = !controlsVisible
                                    controlsTick++
                                },
                                onDoubleTap = {
                                    if (player.isPlaying) player.pause() else player.play()
                                    controlsVisible = true
                                    controlsTick++
                                },
                                // 长按临时 2x：按住不放快速看完，松手还原。
                                // 生效瞬间振动一下，给「已进入 2x」一个明确触感
                                // （与离线播放器一致）。
                                onLongPressStart = {
                                    boosting = true
                                    hapticFeedback.performHapticFeedback(
                                        androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress
                                    )
                                    controlsVisible = true
                                    controlsTick++
                                },
                                onLongPressEnd = {
                                    boosting = false
                                },
                                // 左半屏上下拖：调音量
                                onLeftDrag = { deltaY ->
                                    val cur = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                                    // 屏幕竖直方向约 2/3 高度对应满量程，手感比较接近系统
                                    val step = -deltaY / 600f * maxVolume
                                    val next = (cur + step).coerceIn(0f, maxVolume.toFloat())
                                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, next.toInt(), 0)
                                    // 秒切换：拖音量立刻清掉亮度残留，气泡内容即时换成音量
                                    volumeOverlay = next / maxVolume
                                    brightnessOverlay = null
                                },
                                // 右半屏上下拖：调亮度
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

                    // ---------- 音量/亮度提示（与离线播放器一致） ----------
                    // 常驻组合：visible=false 时播放退场动画（音量气泡缩没、亮度气泡弹出）
                    GuardOverlay(
                        visible = volumeOverlay != null || brightnessOverlay != null,
                        label = if (volumeOverlay != null) "音量" else "亮度",
                        value = volumeOverlay ?: brightnessOverlay ?: 0f,
                        modifier = Modifier.align(Alignment.Center)
                    )
                    // 长按加速提示
                    // 长按加速提示：只由 boosting 管辖（与离线播放器一致）。
                    // 长按期间控制栏不会再被自动隐藏打断，所以两者同生共灭；
                    // 松手 boosting 立即归 false，浮层同帧消失，不会「别的都藏了它还在」。
                    if (boosting) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = 12.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color.Black.copy(alpha = 0.62f))
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text("2x 快进中", color = Color.White, fontSize = 12.sp)
                        }
                    }
                }

                // 左侧中间的播放锁：点击锁定/解锁。仅横屏显示。
                // 锁定后仍能点画面暂停/播放（见上方锁定态手势层），锁按钮本身
                // 跟随 controlsVisible 显隐——点画面收起控件时它也一起隐藏，
                // 再点一下画面即可唤出解锁。
                // 去掉方形背景，图标用灰色。
                if (isFullscreen && playerMediaUrl != null && controlsVisible) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .padding(start = 28.dp)
                            .size(40.dp)
                            .pressScaleClickable {
                                locked = !locked
                                controlsVisible = true
                                controlsTick++
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (locked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                            contentDescription = if (locked) "解锁" else "锁定",
                            tint = Color(0xFFC8CDD4),
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                // 横屏左上角：返回按钮（最左）+ 集数标签（左起第二）。
                //
                // 横屏铺满后原顶部栏被隐藏，没法返回选集页；这里补一个入口。
                // 返回按钮先退全屏（isFullscreen = false）而不是直接
                // onBack() —— 和系统返回键行为一致，避免"一下退出整个播放页"。
                // 集数标签显示「第 N 集」，N 按当前选中集在所属线路里的序号取，
                // 找不到序号时回退用集名，保证任何片源下都有东西可显示。
                if (isFullscreen && playerMediaUrl != null && controlsVisible && !locked) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .windowInsetsPadding(WindowInsets.statusBars)
                            .padding(top = 4.dp, start = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // 1.  返回按钮（最左）
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .pressScaleClickable {
                                    isFullscreen = false
                                    controlsTick++
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.ArrowBackIos,
                                contentDescription = "返回播放页面",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(Modifier.width(4.dp))
                        // 2.  集数标签（左起第二）
                        val epNo = selectedEp?.let { ep ->
                            roads.getOrNull(roadIndex)?.episodes?.indexOf(ep)?.takeIf { it >= 0 }?.plus(1)
                        }
                        val epLabel = when {
                            epNo != null -> "第 ${epNo} 集"
                            // 不能用 selectedEp!!.name：selectedEp 是可空状态，
                            // 两次读取之间被切规则/换源清空时 `!!` 直接 NPE 闪退。
                            // 用单次安全读取替代双读 + 强断言。
                            else -> selectedEp?.name?.takeIf { it.isNotBlank() } ?: "第 1 集"
                        }
                        Box(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 5.dp)
                        ) {
                            Text(
                                text = epLabel,
                                color = Color.White,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    }
                }

                // 横屏右上角：投屏 + 三个点（浮动在播放器右上，点开右侧抽屉）
                // 不要圆形背景，只保留图标（加一层淡阴影保证浅色画面上也看得清）
                // 投屏放在三个点左侧一点点，与离线播放器一致。
                if (isFullscreen && playerMediaUrl != null && controlsVisible && !locked) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .windowInsetsPadding(WindowInsets.statusBars)
                            .padding(top = 4.dp, end = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // ── 投屏按钮 ──
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .pressScaleClickable {
                                    if (castState.isCasting) {
                                        CastManager.stop(context)
                                    } else {
                                        castScanTick++
                                        castPickerOpen = true
                                    }
                                    controlsTick++
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (castState.isCasting) Icons.Rounded.CastConnected else Icons.Rounded.Cast,
                                contentDescription = if (castState.isCasting) "投屏中，点击管理" else "投屏",
                                tint = if (castState.isCasting) Color(0xFF0A84FF) else Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        // ── 三个点 ──
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .pressScaleClickable {
                                    // 打开片头/片尾标记卡片（与离线播放器同款）
                                    showSkipMenu = true
                                    controlsTick++
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Rounded.MoreVert,
                                contentDescription = "更多",
                                tint = Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }

                // 自定义控制栏（底部）
                // 竖屏：单行 [下一集][暂停][当前时间][进度条][总时长][全屏]
                // —— 暂停紧贴当前时间左侧、全屏紧贴总时长右侧（与时间齐平）
                // 横屏：两行
                // 上行 [当前时间][进度条][总时长]
                // 下行 [暂停]……[倍速][下一集][全屏]（暂停左对齐时间、全屏右对齐时长）
                if (playerMediaUrl != null && controlsVisible && !locked) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .background(Color.Transparent)
                            // 左右留够空隙，时间就不会被挤到下面（折行）。
                            // 横屏画面宽、时间最长到 "01:32:05"（8 字符 ≈ 60dp），
                            // 左右各留 20dp 让时间有充足立足空间；竖屏维持 12dp
                            // （竖屏控制条元素多，留白太大反而挤掉进度条）。
                            .padding(
                                start = if (isFullscreen) 20.dp else 12.dp,
                                end = if (isFullscreen) 20.dp else 12.dp,
                                top = 8.dp,
                                bottom = 8.dp
                            )
                    ) {
                        if (isFullscreen) {
                            // —— 横屏：两行布局 ——
                            Column(modifier = Modifier.fillMaxWidth()) {
                                // 上行：时间 + 进度条 + 时间
                                // 左右时间去掉 width(44.dp) 固定宽度：
                                // - 短视频时文字填不满 44dp，右边留出一段空白；
                                // - 超过 1 小时后 "01:32:05" 比 44dp 宽，直接折行。
                                // 改为自然宽度 + 禁止折行，并把横屏左右留白
                                // 提到 20dp —— 时间有足够立足空间，就不会被挤到下面。
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = formatTime(currentPos),
                                        color = Color.White,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        // 等宽数字（tnum）：数字宽度固定，时间跳动不会
                                        // 把进度条挤得一长一短
                                        style = TextStyle(fontFeatureSettings = "tnum"),
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    PlayerSeekBar(
                                        fraction = if (duration > 0) currentPos.toFloat() / duration else 0f,
                                        bufferedFraction = if (duration > 0) bufferedPos.toFloat() / duration else 0f,
                                        onSeekPreview = { frac ->
                                            if (duration > 0) player.seekTo((frac * duration).toLong())
                                            controlsTick++
                                        },
                                        onSeek = { frac ->
                                            if (duration > 0) player.seekTo((frac * duration).toLong())
                                            controlsTick++
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = formatTime(duration),
                                        color = Color.White,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        style = TextStyle(fontFeatureSettings = "tnum"),
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                                Spacer(Modifier.height(4.dp))
                                // 下行：下一集+暂停（左）+ 倍速/选集/比例/全屏（右）
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    // 下一集（左起第一个，紧邻暂停左侧）——始终显示。
                                    // 只有一集的影视/电影也显示，点了提示「已经是最后一集」。
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .pressScaleClickable {
                                                if (hasNextEpisode()) playNextEpisode()
                                                else skipToast = "已经是最后一集"
                                                controlsTick++
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            Icons.Rounded.SkipNext,
                                            contentDescription = "下一集",
                                            tint = Color.White,
                                            modifier = Modifier.size(28.dp)
                                        )
                                    }
                                    Spacer(Modifier.width(4.dp))
                                    // 暂停/播放（左）
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .pressScaleClickable {
                                                if (player.isPlaying) player.pause() else player.play()
                                                controlsTick++
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                            contentDescription = if (isPlaying) "暂停" else "播放",
                                            tint = Color.White,
                                            modifier = Modifier.size(32.dp)
                                        )
                                    }
                                    Spacer(Modifier.weight(1f))
                                    // 倍速：正常速度显示「倍速」两字，其它显示 x.x
                                    Box(
                                        modifier = Modifier
                                            .height(40.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .pressScaleClickable {
                                                showSpeedDialog = true
                                                controlsTick++
                                            }
                                            .padding(horizontal = 6.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = speedButtonLabel(speed, boosting),
                                            color = if (speed != 1.0f || boosting) MaterialTheme.colorScheme.primary else Color.White,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                    Spacer(Modifier.width(4.dp))
                                    // 选集：点击右侧滑出抽屉，一行 4 集
                                    Box(
                                        modifier = Modifier
                                            .height(40.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .pressScaleClickable {
                                                showEpisodeSheet = true
                                                controlsTick++
                                            }
                                            .padding(horizontal = 6.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "选集",
                                            color = Color.White,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                    Spacer(Modifier.width(4.dp))
                                    // 比例：弹出和倍速同款弹窗，适应/填充
                                    Box(
                                        modifier = Modifier
                                            .height(40.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .pressScaleClickable {
                                                showRatioDialog = true
                                                controlsTick++
                                            }
                                            .padding(horizontal = 6.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "比例",
                                            color = Color.White,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                    Spacer(Modifier.width(4.dp))
                                    // 全屏/缩小（最右）
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .pressScaleClickable {
                                                if (playerMediaUrl != null) {
                                                    isFullscreen = !isFullscreen
                                                    controlsTick++
                                                }
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            if (isFullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                                            contentDescription = if (isFullscreen) "退出全屏" else "全屏",
                                            tint = Color.White,
                                            modifier = Modifier.size(24.dp)
                                        )
                                    }
                                }
                            }
                        } else {
                            // —— 竖屏：单行布局 ——
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // 下一集按钮（最左，紧邻暂停左侧；不破坏"暂停紧贴当前时间"的齐平）
                                // 始终显示：只有一集的影视/电影点了提示「已经是最后一集」。
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .pressScaleClickable {
                                            if (hasNextEpisode()) playNextEpisode()
                                            else skipToast = "已经是最后一集"
                                            controlsTick++
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Rounded.SkipNext,
                                        contentDescription = "下一集",
                                        tint = Color.White,
                                        modifier = Modifier.size(26.dp)
                                    )
                                }
                                Spacer(Modifier.width(2.dp))
                                // 播放/暂停（紧贴当前时间左侧）
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .pressScaleClickable {
                                            if (player.isPlaying) player.pause() else player.play()
                                            controlsTick++
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                        contentDescription = if (isPlaying) "暂停" else "播放",
                                        tint = Color.White,
                                        modifier = Modifier.size(28.dp)
                                    )
                                }
                                Spacer(Modifier.width(2.dp))
                                // 当前时间（整体靠左）
                                Text(
                                    text = formatTime(currentPos),
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    // 等宽数字：时间变化不挤动进度条宽度
                                    style = TextStyle(fontFeatureSettings = "tnum")
                                )
                                Spacer(Modifier.width(6.dp))
                                // 进度条
                                PlayerSeekBar(
                                    fraction = if (duration > 0) currentPos.toFloat() / duration else 0f,
                                    bufferedFraction = if (duration > 0) bufferedPos.toFloat() / duration else 0f,
                                    onSeekPreview = { frac ->
                                        if (duration > 0) player.seekTo((frac * duration).toLong())
                                        controlsTick++
                                    },
                                    onSeek = { frac ->
                                        if (duration > 0) player.seekTo((frac * duration).toLong())
                                        controlsTick++
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = formatTime(duration),
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    style = TextStyle(fontFeatureSettings = "tnum")
                                )
                                Spacer(Modifier.width(2.dp))
                                // 全屏按钮（紧贴总时长右侧）
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .pressScaleClickable {
                                            if (playerMediaUrl != null) {
                                                isFullscreen = !isFullscreen
                                                controlsTick++
                                            }
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        if (isFullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                                        contentDescription = if (isFullscreen) "退出全屏" else "全屏",
                                        tint = Color.White,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // 跳过提示（已跳过片头/片尾、已记住…）：贴着进度条上方显示。
                // 原来挂在根布局 TopCenter(116dp)，离视频控制区太远；
                // 现在放进视频区内底部 —— 横屏在两行控制栏上方，竖屏在单行控制栏上方。
                androidx.compose.animation.AnimatedVisibility(
                    visible = skipToast != null,
                    enter = fadeIn(tween(150)),
                    exit = fadeOut(tween(200)),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = if (isFullscreen) 88.dp else 58.dp)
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
                }            }

            // 选集/规则/线路区（全屏时隐藏，只留播放器）
            if (!isFullscreen) {
                // 下拉刷新：重新拉一遍剧集（清掉预加载缓存 + 重查规则）。
                // weight(1f) 必须留在最外层，否则整块被压成 0 高度。
                // Box → BoxWithConstraints：捕获详情区可视高度 detailViewportH，
                // 供「讨论」评论区计算真实可用高度（外层 verticalScroll 高度无界，
                // 在里面用 BoxWithConstraints 拿到的 maxHeight 是无穷大，无法置底）。
                // 外层 Column：把「详情 / 讨论」页签放在滚动区之外，
                // 这样上下滑动详情内容时两个按钮始终置顶可见。
                Column(modifier = Modifier.weight(1f)) {
                    // 详情 / 讨论 页签：固定置顶不随内容滚动，整栏加白底；
                    // 按钮本身保持原样（靠左排列、间距 18dp，不拉伸、不居中）。
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color.White)
                            .padding(horizontal = 16.dp, vertical = 9.dp),
                        horizontalArrangement = Arrangement.spacedBy(18.dp)
                    ) {
                        DetailTabButton(text = "详情", selected = detailTab == "详情") { detailTab = "详情" }
                        DetailTabButton(text = "讨论", selected = detailTab == "讨论") { detailTab = "讨论" }
                    }
                BoxWithConstraints(modifier = Modifier.weight(1f)) {
                val detailViewportH = maxHeight
                com.duck.acg.ui.WaveBarsPullRefresh(
                    modifier = Modifier.fillMaxSize(),
                    // 讨论 tab 评论列表自己滚动，禁用下拉刷新的整体位移，
                    // 否则滑评论会触发 translationY、把整块连输入行一起上下平移。
                    enabled = detailTab != "讨论",
                    // 拉取剧集期间自动下沉 + 顶部黑条呼吸（与下拉刷新同款动效），
                    // 选集区不再重复显示任何加载动画。
                    autoLoading = loading,
                    onRefresh = {
                        // 失效该片的预加载缓存（否则下拉后直接命中旧数据，
                        // 看不出刷新效果），再递增 tick 让下面的 LaunchedEffect 重跑。
                        if (useDongpian) {
                            DongpianPrefetcher.invalidate(query)
                        }
                        refreshTick += 1
                    }
                ) {
                // 讨论 tab 由内部 LazyColumn 滚动，外层禁用 verticalScroll。
                // 左右 16dp 保留（官方公告卡片宽度依赖它）；底部不加 padding ——
                // 否则输入行背景板到系统横条之间会多出一段留白，显得太高。
                val detailOuterScroll = rememberScrollState()
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .then(
                            if (detailTab == "讨论") Modifier
                            else Modifier.verticalScroll(detailOuterScroll)
                        )
                        .then(
                            if (detailTab == "讨论")
                                Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp)
                            else Modifier.padding(16.dp)
                        )
                ) {
                    // dongpian 路由的官方线路（1080P-官方S / 1080P-官方Z /
                    // 1080P-官方D / 高清-官方B）本质是「播放源」，不是「线路」。
                    // 之前它们被塞进下面的「线路」行重复显示，用户明确指出
                    // 「线路怎么有官方那几个，那几个是播放源」。
                    // 现在：这一行统一显示所有播放源 —— Kazumi 规则 + dongpian 官方线路，
                    // 下面的「线路」行只留给 ZEY4K 这类真正一条源内有多线路的情况。
                    // 顺序固定：官方-A（S）→ 官方-B（Z）→ 官方-C（B）→
                    // 官方-D（D）→ 官方-E（R）→ 官方-F（海外C）→ 官方-G（4K海外C）。
                    // 片子实际没有的线路不显示；一条都没探到时才退回完整列表，
                    // 保证任何片子都有源可点。
                    val dongpianLineLabels: List<String> =
                        if (AnimePlaySession.isDongpian) {
                            val real = roads.map { it.name }.filter { it.isNotBlank() }
                            if (real.isNotEmpty()) real.distinct() else
                                TARGET_LINES.map { com.duck.acg.data.dongpian.lineDisplayName(it) }
                        } else emptyList()
                    // 当前选中的 dongpian 播放源（按正在使用的 road 名对位，找不到就用会
                    // 话里记住的目标线路）
                    val activeDongpianLabel: String =
                        roads.getOrNull(roadIndex)?.name
                            ?.takeIf { it in dongpianLineLabels }
                            ?: AnimePlaySession.dongpianLine
                    // 是否处于「dongpian 播放源」分支
                    val onDongpianSource = AnimePlaySession.isDongpian && useDongpian

                    // 播放源行不只给动漫：电影/电视剧的 dongpian 官方线路
                    // （1080P-官方S/Z/D、高清-官方B、海外-官方C…）这一排 chip 现在
                    // 并到这一行里显示。fix228 的「电影/电视剧不给 Kazumi 规则 chip」
                    // 仍然生效 —— 见下面 forEachIndexed 里的过滤条件。
                    if (detailTab == "详情") {
                        // 详情块抽成独立函数：AnimePlayScreen 是全 App 最大的组合
                        // 函数，巨型方法体曾触发 ART 校验器 VerifyError（点封面
                        // 即闪退），把大块 UI 拆出去给方法体减重。
                        PlayDetailBlock(
                            cover = cover,
                            title = title,
                            metaHot = metaHot,
                            metaYear = metaYear,
                            metaGenre = metaGenre,
                            metaArea = metaArea
                        )
                    } else {
                        // 讨论 / 评论区 UI 拆到 [DiscussSection]：
                        // AnimePlayScreen 方法体过大曾触发 ART VerifyError
                        // （寄存器类型混淆，点封面进播放页即闪退），把大块 UI
                        // 逐一拆出给方法体减重。
                        DiscussSection(
                            viewportH = detailViewportH,
                            comments = comments,
                            loading = commentLoading,
                            text = commentText,
                            onTextChange = { commentText = it },
                            posting = commentPosting,
                            listState = commentListState,
                            onSend = { postCommentNow() }
                        )
                    }
                    // 讨论页不额外留这段间距 —— 它会被算进
                    // 「输入框到键盘」的间隙里，导致下方留白明显大于上方。
                    // 详情页仍需要（下面接着是操作行）。
                    if (detailTab == "详情") {
                        Spacer(Modifier.height(16.dp))
                    // ===== 播放页操作行：收藏 / 下载 / 换源 / 投屏 =====
                    // 竖排「图标+文字」、统一黑色；四个按钮等分铺满一行
                    // （weight 1f），左右不留白，间距天然相等。
                    // ===== 播放页操作行：收藏 / 下载 / 换源 / 投屏 =====
                    // 竖排「图标+文字」、统一黑色；四个按钮等分铺满一行。
                    // UI 拆到 [PlayActionsRow]：主方法体过大曾触发 ART
                    // VerifyError（v267 寄存器混淆，点封面即闪退）。
                    PlayActionsRow(
                        followed = followed,
                        memberActive = memberActive,
                        isCasting = castState.isCasting,
                        onToggleFavorite = {
                            scope.launch {
                                if (followed) {
                                    FollowedAnimeStore.removeByKey(context.applicationContext, followKey)
                                    AnimeFavoriteStore.removeByKey(context.applicationContext, followKey)
                                    vm.showMessage("已取消追番")
                                } else {
                                    FollowedAnimeStore.upsert(
                                        context = context.applicationContext,
                                        title = title,
                                        cover = cover,
                                        url = resolvedPageUrl
                                    )
                                    AnimeFavoriteStore.upsert(
                                        context = context.applicationContext,
                                        title = title,
                                        cover = cover,
                                        url = resolvedPageUrl,
                                        rule = rule.name
                                    )
                                    vm.showMessage("已加入追番和收藏")
                                }
                            }
                        },
                        onDownload = {
                            if (!memberActive) watchAdUnlock()
                            else { selectedForDownload = emptySet(); showDownloadDialog = true }
                        },
                        onChangeSource = { showSourceDrawer = true },
                        onCast = {
                            if (castState.isCasting) CastManager.stop(context)
                            else { castScanTick++; castPickerOpen = true }
                        }
                    )

                    // 「线路」行只在真正的多线路源（如 ZEY4K）出现 ——
                    // dongpian 的官方线路已经在上面「播放源」里，不再重复列在这里。
                    if (roads.size > 1 && !useDongpian) {
                        Spacer(Modifier.height(8.dp))
                        AppText(text = "线路", size = 13f, weight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier
                                .horizontalScroll(rememberScrollState())
                                // 修复：chip 边框描边有一半画在自身边界外，首个 chip
                                // 左边缘贴着滚动容器的裁剪边，左边框会被裁掉一半。
                                // 在滚动内容首尾各留 2dp，让首尾按钮边框完整显示。
                                .padding(horizontal = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            roads.forEachIndexed { i, r ->
                                Chip(
                                    text = r.name,
                                    selected = i == roadIndex,
                                    onClick = {
                                        // 点线路立即切播当前集（反转 fix106 的
                                        // 「清空选集重选」）：旧行为点完线路还停在旧源，
                                        // 要再点一次集数才真正切换 —— 用户反馈
                                        // 「换源有时换不了还在播放上一个源的」就是它。
                                        // 现在点了线路立刻重播当前集：dongpian 各线路
                                        // 共用同一 episodeToken，正好无缝续播同一集；
                                        // 普通动漫则按记住的集号对位重播。
                                        // 权限语义与集数点击一致：非会员先看广告解锁。
                                        if (!memberActive) {
                                            watchAdUnlock()
                                            return@Chip
                                        }
                                        if (roadIndex == i) return@Chip
                                        roadIndex = i
                                        val road = roads.getOrNull(i)
                                        val ep = selectedEp?.takeIf { road?.episodes?.contains(it) == true }
                                            ?: road?.episodes?.getOrNull(
                                                if (selectedEpIndex >= 0) selectedEpIndex else 0
                                            )
                                        if (ep != null) {
                                            playEpisode(ep)
                                        } else {
                                            // 该线路确实没有可播的集（不该发生）→ 退回旧视觉行为
                                            selectedEp = null
                                            selectedEpIndex = -1
                                        }
                                    }
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(8.dp))
                    // 选集标题行 + 排序 + 下载 + 展开
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            AppText(text = "选集", size = 15f, weight = FontWeight.SemiBold, color = PlaySelectInk)
                            Spacer(Modifier.width(12.dp))
                            // 正序/倒序：iOS 分段控件样式 ——
                            // 灰色轨道 + 白色滑块，滑到哪段哪段文字变黑。
                            // 滑块位移用 animateDpAsState 补间，左右平移丝滑过渡。
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(episodeChipBg(false))
                                    .padding(2.dp)
                            ) {
                                // 滑块：宽 = 每段 44dp；未选中段滑块停在另一侧
                                val sliderX by androidx.compose.animation.core.animateDpAsState(
                                    targetValue = if (ascending) 0.dp else 44.dp,
                                    animationSpec = tween(durationMillis = 220, easing = androidx.compose.animation.core.FastOutSlowInEasing),
                                    label = "orderSliderX"
                                )
                                Box(
                                    modifier = Modifier
                                        .offset(x = sliderX)
                                        .width(44.dp)
                                        .height(24.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(Color.White)
                                )
                                Row {
                                    OrderSegment(
                                        text = "正序",
                                        active = ascending,
                                        onClick = { ascending = true }
                                    )
                                    OrderSegment(
                                        text = "倒序",
                                        active = !ascending,
                                        onClick = { ascending = false }
                                    )
                                }
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            // 播放页改版无背景「展开」按钮：点击底部抽屉看全部集数
                            Text(
                                text = "展开",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                color = PlaySelectInk,
                                modifier = Modifier
                                    .pressScaleClickable { showEpisodeDrawer = true }
                                    .padding(horizontal = 4.dp, vertical = 4.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))

                    when {
                        loading -> {
                            // 选集区不放任何加载动画：
                            // 加载态交给外层 WaveBarsPullRefresh 的自动下沉 + 顶部黑条呼吸。
                        }
                        currentRoad == null -> {
                            AppText(text = message.ifBlank { "这个规则暂时没有剧集" }, size = 13f, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                            else -> {
                            // 横向滚动选集：所有集数一行排开，可左右滑到屏幕外。
                            // UI 与自动滚动逻辑拆到 [EpisodeScrollRow]（主方法体
                            // 过大曾触发 ART VerifyError，点封面即闪退）。
                            EpisodeScrollRow(
                                episodes = if (ascending) currentRoad.episodes else currentRoad.episodes.reversed(),
                                selectedUrl = selectedEp?.url,
                                onSelect = { ep ->
                                    com.duck.acg.data.AppLog.i(
                                        "选集", "点击 ${ep.name} url=${ep.url.take(60)}"
                                    )
                                    playEpisode(ep)
                                }
                            )
                            }
                    }

                    // 播放页不再显示「正在解析…」「解析失败：…」。
                    // 这些都改写入运行日志（关于我们 → 运行日志 → 导出 txt），
                    // 页面上只在真正出错且没有画面时给一句极简提示，避免整页空着
                    // 让用户不知道发生了什么。
                    if (!loading && playerMediaUrl?.isBlank() != false && message.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        AppText(
                            text = "播放失败，可在上方切换播放源",
                            size = 13f,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    // 相关推荐：按当前剧所属类型拉 9 部同类型剧（动漫拉动漫 /
                    // 电影拉电影 / 电视剧拉电视剧），点击直达对应播放页。
                    // 单独抽成组件，避免主方法体过大触发 ART VerifyError。
                    val relatedKind = when {
                        AnimePlaySession.isTheaterAnime -> "anime"
                        AnimePlaySession.dongpianKind == "movie" -> "movie"
                        AnimePlaySession.dongpianKind == "series" -> "series"
                        AnimePlaySession.isDongpianAnime -> "anime"
                        AnimePlaySession.dongpianKind == "anime" -> "anime"
                        else -> if (useDongpian) "movie" else "anime"
                    }
                    RelatedRecommendations(
                        title = title,
                        kind = relatedKind,
                        onOpen = { card ->
                            AnimePlaySession.open(
                                title = card.title,
                                cover = card.poster.ifBlank { card.backdrop },
                                query = card.id.ifBlank { card.title },
                                startUrl = "",
                                ruleName = "DONGPIAN:1080P-官方S",
                                kind = card.kind.ifBlank { relatedKind },
                                year = card.year,
                                area = card.area,
                                genre = card.genre,
                                rating = card.score,
                                hot = card.hits
                            )
                            onOpenPlay()
                        }
                    )
                    } // end if (detailTab == "详情")
                }
                } // WaveBarsPullRefresh 内容结束
                } // BoxWithConstraints(weight) 结束
                } // 固定页签外层 Column(weight) 结束
            }
        }

        // 没网时整页覆盖「加载失败」占位（含返回按钮），
        // 网回来自动消失并恢复正常内容（LaunchedEffect 会重跑）。
        if (!net.online) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.White)
            ) {
                // 顶部返回按钮，方便没网时也能退出播放页
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .padding(start = 4.dp)
                        .align(Alignment.TopStart),
                    contentAlignment = Alignment.CenterStart
                ) {
                    TextButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "返回",
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(2.dp))
                        AppText("返回", size = 15f, color = MaterialTheme.colorScheme.primary)
                    }
                }
                LoadFailedState(
                    onRetry = { /* 网回来会自动恢复，这里无需操作 */ },
                    modifier = Modifier.align(Alignment.Center)
                )
            }
        }

        // 隐藏的 WebView 用于嗅探
        AndroidView(
            modifier = Modifier.size(1.dp).graphicsLayer { alpha = 0f; translationX = -4000f },
            factory = { ctx ->
                WebView(ctx).apply {
                    layoutParams = android.widget.FrameLayout.LayoutParams(
                        android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                        android.widget.FrameLayout.LayoutParams.MATCH_PARENT
                    )
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.mediaPlaybackRequiresUserGesture = false
                    settings.loadsImagesAutomatically = true
                    settings.userAgentString = KazumiEngine.UA
                    settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                    settings.cacheMode = android.webkit.WebSettings.LOAD_DEFAULT
                    android.webkit.CookieManager.getInstance().setAcceptCookie(true)
                    android.webkit.CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    webViewClient = object : WebViewClient() {
                        override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                            return null
                        }

                        // 关键页面加载完就地在页面上下文里抠直链。
                        //
                        // 为什么不用 shouldInterceptRequest 代抓：实测那样会丢 Set-Cookie，
                        // 站点的 ipchk 校验过不了，JS 干脆不再注入播放地址（反而更糟）。
                        // 让 WebView 自己正常加载（Cookie 链路完整），加载完再执行一段 JS
                        // 读 DOM —— baimao 的直链最终会以 `iframe[src]?...url=<m3u8>` 出现，
                        // 页面源码/JS 变量里也可能裸露着 m3u8。
                        override fun onPageFinished(view: WebView?, url: String?) {
                            super.onPageFinished(view, url)
                            if (view == null) return
                            // 直链是页面 JS 跑完 playinfo 之后才注入的，onPageFinished
                            // 有时早于它，所以多轮次轮询几秒，抓到就停。
                            grabPoll(view)
                        }
                    }
                }
            },
                update = { wv ->
                    val next = pendingLoad.getAndSet("")
                if (next.isNotBlank()) { wv.stopLoading(); wv.loadUrl(next) }
            },
            onRelease = { wv -> wv.stopLoading(); wv.destroy() }
        )

        // 下载集数选择弹窗
        // 播放页改版统一的「播放源」选择逻辑：底部抽屉与（保留的）线路 chip 共用。
        // 定义在下拉弹窗之前，确保 player / playEpisode / showSourceDrawer 等都已声明。
        fun pickSource(ruleIdx: Int? = null, dongpianLabel: String? = null) {
            if (ruleIdx != null) {
                if (!useDongpian && ruleIdx == ruleIndex) { showSourceDrawer = false; return }
                // 档位防护：未解锁的源不允许切入（换源抽屉里本就置灰，这里双保险）。
                // 点未解锁源 → 引导去购买页，而不是静默拒绝。
                val allowed = if (memberActive) MemberShip.effectiveTier().allowedSourceNames
                             else com.duck.acg.data.MemberTier.NONE.allowedSourceNames
                if (ruleIdx !in KazumiRules.all.indices ||
                    KazumiRules.all[ruleIdx].name !in allowed
                ) {
                    showSourceDrawer = false
                    openMemberBuyPage(context, vm::showMessage)
                    return
                }
                resolveJob?.cancel()
                sniffing = false
                player.stop()
                playerMediaUrl = null
                mediaEpUrl = ""
                directUrl = ""
                currentEpUrl = ""
                roads = emptyList()
                roadIndex = 0
                if (AnimePlaySession.isDongpian) useDongpian = false
                ruleIndex = ruleIdx
                effectiveQuery = if (query.startsWith("av_")) title else query
                selectedEp = null
                selectedEpIndex = -1
                showSourceDrawer = false
            } else if (dongpianLabel != null) {
                val onDp = AnimePlaySession.isDongpian && useDongpian
                val activeLbl = roads.getOrNull(roadIndex)?.name?.takeIf { it.isNotBlank() }
                    ?: AnimePlaySession.dongpianLine
                if (!memberActive) { watchAdUnlock(); return }
                if (onDp && dongpianLabel == activeLbl) { showSourceDrawer = false; return }
                resolveJob?.cancel()
                sniffing = false
                message = ""
                player.stop()
                playerMediaUrl = null
                mediaEpUrl = ""
                directUrl = ""
                currentEpUrl = ""
                useDongpian = true
                effectiveQuery = query
                val idx = roads.indexOfFirst { it.name == dongpianLabel }
                if (idx >= 0) {
                    roadIndex = idx
                    val road = roads[idx]
                    val ep = selectedEp?.takeIf { road.episodes.contains(it) }
                        ?: road.episodes.getOrNull(if (selectedEpIndex >= 0) selectedEpIndex else 0)
                    if (ep != null) playEpisode(ep) else { selectedEp = null; selectedEpIndex = -1 }
                } else {
                    val rawLine = com.duck.acg.data.dongpian.lineRawBase(dongpianLabel)
                    val at = TARGET_LINES.indexOf(rawLine)
                    if (at >= 0) { roadIndex = at; AnimePlaySession.ruleName = "DONGPIAN:$rawLine" }
                }
                showSourceDrawer = false
            }
        }

        // 资源下载页：从原下载弹窗改为独立全屏页面（侧滑进出场）。
        if (showDownloadDialog && currentRoad != null) {
            val roadForDownload = currentRoad
            com.duck.acg.ui.SideSlideCover(
                onClosed = { showDownloadDialog = false },
                swipeBackEnabled = true
            ) { close, _ ->
                ResourceDownloadScreen(
                    episodes = roadForDownload.episodes,
                    cachedEpisodes = cachedForDownload,
                    // 点集数：直接加入下载列表并提示，不再需要「缓存全部」确认
                    onAddEpisode = { idx ->
                        if (idx in cachedForDownload) {
                            vm.showMessage("该集已在缓存列表")
                        } else {
                            startDownloadBatch(setOf(idx))
                            vm.showMessage("已加入缓存列表")
                        }
                    },
                    onBack = close,
                    // 缓存全部 = 把全集加入下载队列并提示，不退出页面
                    onCacheAll = {
                        val allIndices = roadForDownload.episodes.indices.toSet()
                        val newOnes = allIndices - cachedForDownload
                        if (newOnes.isNotEmpty()) {
                            startDownloadBatch(newOnes)
                        }
                        vm.showMessage("已加入缓存列表")
                    },
                    // 查看缓存列表 = 打开下载管理页；资源下载页保持打开，返回可回到它
                    onViewCacheList = {
                        showDownloadManager = true
                    }
                )
            }
        }

        // 下载管理覆盖层（从资源下载页「查看缓存列表」进入）
        if (showDownloadManager) {
            com.duck.acg.ui.SideSlideCover(
                onClosed = { showDownloadManager = false },
                swipeBackEnabled = true
            ) { close, register ->
                DownloadsScreen(vm = vm, onBack = close, registerBackAction = register)
            }
        }

        // ===== 播放源底部抽屉 =====
        // 遮罩与其它弹窗统一：浅黑半透明（DialogScrimAlpha），能透出页面。
        // 单独一层淡入淡出，不跟面板一起上滑。
        SourceDrawerScrim(
            visible = showSourceDrawer,
            onClick = { showSourceDrawer = false }
        )
        // 抽屉动画进场 420ms 减速曲线（先快后极缓），出场 320ms，
        // 比原来的 260/220 更慢、尾巴更柔，滑动手感更丝滑。
        AnimatedVisibility(
            visible = showSourceDrawer,
            enter = fadeIn(tween(280)) +
                slideInVertically(tween(420, easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f))) { it },
            exit = fadeOut(tween(240)) +
                slideOutVertically(tween(320, easing = FastOutSlowInEasing)) { it }
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    // 无涟漪遮罩点击关闭时不出现灰色按压水波纹
                    .clickable(
                        indication = null,
                        interactionSource = remember { MutableInteractionSource() }
                    ) { showSourceDrawer = false },
                contentAlignment = Alignment.BottomCenter
            ) {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val maxH = maxHeight
                    val maxPx = with(LocalDensity.current) { maxH.toPx() }.coerceAtLeast(1f)
                    // 播放源抽屉：默认高度按内容来（8 个源），不挡住上方视频；
                    // 拖动条拖动时直接改高度——面板底部固定、顶部跟手，是正常的抽屉效果，
                    // 不再整体平移导致拖时露出下面的视频/页面。松手停在当前高度。
                    var heightRatio by remember { mutableFloatStateOf(0.62f) }
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height((maxH * heightRatio).coerceAtLeast(240.dp))
                            // 圆角与首页「推荐」按钮一致（5dp）
                            .clip(RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp))
                            .background(Color.White)
                            // 面板内点击不透传到遮罩；同样不要水波纹
                            .clickable(
                                indication = null,
                                interactionSource = remember { MutableInteractionSource() }
                            ) { }
                            .padding(horizontal = 16.dp)
                            .padding(top = 6.dp, bottom = 16.dp)
                    ) {
                        // 灰色拖动条（整行 28dp 可拖，热区更大）
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(28.dp)
                                .pointerInput(Unit) {
                                    detectVerticalDragGestures { change, dragAmount ->
                                        change.consume()
                                        // 直接改高度：向上拖(dragAmount<0)高度变大。
                                        // 面板底部固定，只有顶部随手指移动，始终正常显示，
                                        // 拖动过程中不会露出下面的视频/页面。
                                        heightRatio = (heightRatio - dragAmount / maxPx)
                                            .coerceIn(0.35f, 0.9f)
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(36.dp)
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(Color(0xFFD1D1D6))
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        // 标题：居中「播放源」，无关闭按钮
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            AppText(text = "播放源", size = 15f, weight = FontWeight.SemiBold, color = PlaySelectInk)
                        }
                        Spacer(Modifier.height(12.dp))
                        val drawerOnDp = AnimePlaySession.isDongpian && useDongpian
                        val drawerActiveLbl = roads.getOrNull(roadIndex)?.name?.takeIf { it.isNotBlank() } ?: AnimePlaySession.dongpianLine
                        // 动漫（含剧场版动画）播放源显示固定的 KazumiRules
                        // （ZEY4K/ZEY4K2/官方A-C/ZEY/ZEY2/ZEY3）。
                        // 剧场版动画在片库标成 movie，但按动漫处理：优先显示这几个 Kazumi 源。
                        // 只有纯电影 / 电视剧才只显示动态 dongpian 线路。
                        val isTheater = AnimePlaySession.isTheaterAnime
                        val drawerDpLabels = if (
                            AnimePlaySession.isDongpian && !AnimePlaySession.isDongpianAnime && !isTheater
                        ) {
                            val real = roads.map { it.name }.filter { it.isNotBlank() }
                            if (real.isNotEmpty()) real.distinct() else TARGET_LINES.map { com.duck.acg.data.dongpian.lineDisplayName(it) }
                        } else emptyList()
                        // 一行一个播放源（可滚动：面板缩小后也能看到全部源）
                        // 列表首尾加留白：顶部让出 8dp。
                        // 选中项有 1.02 的放大弹跳（graphicsLayer），放大后的
                        // 描边会超出自身边界，而滚动容器会裁掉视口外的部分 ——
                        // 第一项的顶部描边因此被削掉一圈。顶部留白后完整显示；
                        // 底部留 12dp，滚动到底时最后一项也不贴边。
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Spacer(Modifier.height(8.dp))
                            // 按会员档位过滤播放源：
                            // 无会员 → 仅 ZEY/ZEY2/ZEY3；VIP → +官方-A/B/C；SVIP → 全部。
                            // 未解锁的源置灰展示（升级引流），点击跳购买页。
                            // memberActive 是状态读取：激励视频体验到账/到期后列表实时刷新。
                            val drawerTier = if (memberActive) MemberShip.effectiveTier()
                                             else com.duck.acg.data.MemberTier.NONE
                            KazumiRules.all.forEachIndexed { i, r ->
                                if (AnimePlaySession.isDongpian && !AnimePlaySession.isDongpianAnime && !isTheater) return@forEachIndexed
                                val unlocked = r.name in drawerTier.allowedSourceNames
                                Chip(
                                    text = r.name,
                                    selected = !useDongpian && i == ruleIndex,
                                    locked = !unlocked,
                                    onClick = {
                                        if (unlocked) pickSource(ruleIdx = i)
                                        else openMemberBuyPage(context, vm::showMessage)
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            drawerDpLabels.forEach { label ->
                                Chip(
                                    text = label,
                                    selected = drawerOnDp && label == drawerActiveLbl,
                                    onClick = { pickSource(dongpianLabel = label) },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            Spacer(Modifier.height(12.dp))
                        }
                    }
                }
            }
        }

        // ===== 选集底部抽屉（一行 5 个，可滚动）=====
        // 遮罩同播放源抽屉：浅黑半透明，单独淡入淡出。
        SourceDrawerScrim(
            visible = showEpisodeDrawer,
            onClick = { showEpisodeDrawer = false }
        )
        // 抽屉动画与播放源抽屉统一：进场 420ms 减速曲线、出场 320ms。
        AnimatedVisibility(
            visible = showEpisodeDrawer,
            enter = fadeIn(tween(280)) +
                slideInVertically(tween(420, easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f))) { it },
            exit = fadeOut(tween(240)) +
                slideOutVertically(tween(320, easing = FastOutSlowInEasing)) { it }
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    // 无涟漪遮罩点击关闭不出现灰色按压水波纹
                    .clickable(
                        indication = null,
                        interactionSource = remember { MutableInteractionSource() }
                    ) { showEpisodeDrawer = false },
                contentAlignment = Alignment.BottomCenter
            ) {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val maxH = maxHeight
                    val maxPx = with(LocalDensity.current) { maxH.toPx() }.coerceAtLeast(1f)
                    // 与播放源抽屉统一：拖动条自由调整面板高度，松手停在当前位置。
                    var dragOffset by remember { mutableFloatStateOf(0f) }
                    var heightRatio by remember { mutableFloatStateOf(0.62f) }
                    val epDrawerScope = rememberCoroutineScope()
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height((maxH * heightRatio).coerceAtLeast(240.dp))
                            .graphicsLayer { translationY = dragOffset }
                            // 圆角与首页「推荐」按钮一致（5dp）
                            .clip(RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp))
                            .background(Color.White)
                            // 面板内点击不透传到遮罩；同样不要水波纹
                            .clickable(
                                indication = null,
                                interactionSource = remember { MutableInteractionSource() }
                            ) { }
                            .padding(horizontal = 16.dp)
                            .padding(top = 6.dp, bottom = 16.dp)
                    ) {
                        // 拖动只挂在「拖动条 + 标题」区域，不影响下面网格滚动
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .pointerInput(Unit) {
                                    var toRatio = heightRatio
                                    detectVerticalDragGestures(
                                        onDragStart = { toRatio = heightRatio },
                                        onDragEnd = {
                                            val startOffset = dragOffset
                                            val startRatio = heightRatio
                                            val endRatio = toRatio
                                            epDrawerScope.launch {
                                                val progress = Animatable(0f)
                                                progress.animateTo(
                                                    1f,
                                                    tween(360, easing = FastOutSlowInEasing)
                                                ) {
                                                    dragOffset = startOffset * (1f - value)
                                                    heightRatio = startRatio +
                                                        (endRatio - startRatio) * value
                                                }
                                                dragOffset = 0f
                                                heightRatio = endRatio
                                            }
                                        },
                                        onDragCancel = {
                                            val startOffset = dragOffset
                                            epDrawerScope.launch {
                                                val progress = Animatable(0f)
                                                progress.animateTo(
                                                    1f,
                                                    tween(220, easing = FastOutSlowInEasing)
                                                ) {
                                                    dragOffset = startOffset * (1f - value)
                                                }
                                                dragOffset = 0f
                                            }
                                        }
                                    ) { change, dragAmount ->
                                        change.consume()
                                        val upLimit = (heightRatio - 0.95f) * maxPx
                                        val downLimit = (heightRatio - 0.35f) * maxPx
                                        dragOffset = (dragOffset + dragAmount)
                                            .coerceIn(upLimit, downLimit)
                                        toRatio = (heightRatio - dragOffset / maxPx)
                                            .coerceIn(0.35f, 0.95f)
                                    }
                                }
                        ) {
                            // 灰色拖动条
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterHorizontally)
                                    .width(36.dp)
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(Color(0xFFD1D1D6))
                            )
                            Spacer(Modifier.height(10.dp))
                            Box(
                                modifier = Modifier.fillMaxWidth(),
                                contentAlignment = Alignment.Center
                            ) {
                                AppText(text = "选集", size = 15f, weight = FontWeight.SemiBold, color = PlaySelectInk)
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        val eps = currentRoad?.let { if (ascending) it.episodes else it.episodes.reversed() }.orEmpty()
                        val gap = 8.dp
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(gap)
                        ) {
                        // 按屏宽自适应列数；按钮等分铺满整行 + 1:1 正方形
                        // （长宽高统一、右侧不留白）。
                        // 固定一行 6 集；等分铺满 + 1:1 正方形，
                        // 按钮自动微缩到刚好 6 个、右侧不留白。
                        eps.chunked(6).forEach { rowItems ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(gap)
                            ) {
                                rowItems.forEach { ep ->
                                    EpisodeChip(
                                        text = formatEpisodeName(ep.name),
                                        selected = selectedEp?.url == ep.url,
                                        modifier = Modifier.weight(1f).aspectRatio(1f),
                                        onClick = {
                                            // 广告全部移除：点集直接起播
                                            com.duck.acg.data.AppLog.i(
                                                "选集", "抽屉点击 ${ep.name} url=${ep.url.take(60)}"
                                            )
                                            playEpisode(ep)
                                            run {
                                                showEpisodeDrawer = false
                                            }
                                        }
                                    )
                                }
                                // 末行补位，保持网格齐整
                                repeat(6 - rowItems.size) {
                                    Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    }
                    }
                }
            }
        }

        // 倍速选择弹窗（紧凑模式：靠右标准大小）
        // 改为常驻挂载 + visible 驱动：这样收场动画才播得出来
        SpeedDialog(
            visible = showSpeedDialog,
            current = speed,
            onPick = { speed = it; showSpeedDialog = false },
            onDismiss = { showSpeedDialog = false }
        )

        // 画面比例弹窗（与倍速弹窗同款动画）
        RatioDialog(
            visible = showRatioDialog,
            current = resizeMode,
            onPick = { resizeMode = it; showRatioDialog = false },
            onDismiss = { showRatioDialog = false }
        )

        // 右侧滑出的选集抽屉（横屏「选集」按钮，一行 4 集）
        EpisodeSheet(
            visible = showEpisodeSheet,
            episodes = currentRoad?.let { if (ascending) it.episodes else it.episodes.reversed() }.orEmpty(),
            currentUrl = selectedEp?.url,
            onPick = { ep -> playEpisode(ep); showEpisodeSheet = false },
            onDismiss = { showEpisodeSheet = false }
        )

        // 投屏设备选择面板（与离线播放器共用 CastDeviceSheet）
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
                    val url = playerMediaUrl
                    val src = if (url.isNullOrBlank()) null
                    else CastManager.sourceOf(url, playerHeaders)
                    if (src == null) {
                        vm.showMessage("这条片源不支持投屏")
                    } else {
                        CastManager.startCast(context, device, src, title)
                        castPickerOpen = false
                    }
                }
            )
        }

        // 原「激活码弹窗」已隐藏（用户要求）：
        // 非会员点播放/下载/选集/换源时统一走 watchAdUnlock() 看激励视频解锁。

        // 片头/片尾标记卡片：改成与离线播放器完全同款（SkipMenu）——
        // 纯白卡片 + 5dp 圆角，「记住片头结束点 / 记住片尾起点」标记式操作。
        // 页面内渲染（不用 Popup）：全屏视频画面不会重算 insets 跳布局。
        // visible 驱动进场/退场动画：常驻组合，收起时播完退出动画再移出。
        SkipMenu(
            visible = showSkipMenu,
            showKey = skipShowKey,
                marker = skipMarker,
                currentMs = player.currentPosition,
                enabled = skipEnabled.value,
                onSetIntro = { ms ->
                    scope.launch {
                        SkipMarkerStore.update(
                            context.applicationContext, skipShowKey, introEndMs = ms,
                            outroStartMs = skipMarker?.outroStartMs ?: 0L
                        )
                        skipMarker = SkipMarkerStore.markerOf(context.applicationContext, skipShowKey)
                        // 刚标完就把本集的「已跳过」标记清掉，立即生效
                        introSkippedForUrl = null
                        showSkipMenu = false
                        skipToast = "已记住片头结束点"
                    }
                },
                onSetOutro = { ms ->
                    scope.launch {
                        SkipMarkerStore.update(
                            context.applicationContext, skipShowKey, introEndMs = skipMarker?.introEndMs ?: 0L,
                            outroStartMs = ms
                        )
                        skipMarker = SkipMarkerStore.markerOf(context.applicationContext, skipShowKey)
                        outroFiredForUrl = null
                        showSkipMenu = false
                        skipToast = "已记住片尾起点"
                    }
                },
                onClear = {
                    scope.launch {
                        SkipMarkerStore.clear(context.applicationContext, skipShowKey)
                        skipMarker = null
                        showSkipMenu = false
                        skipToast = "已清除本剧标记"
                    }
                },
                onDismiss = { showSkipMenu = false }
        )

        // ---------- 跳过提示已移到视频区内底部（贴进度条上方） ----------
    }
}

// 相关推荐：剧集列表下方的一行标题 + 3 列剧集卡片（共 9 部）。
// 按当前剧所属类型拉同类型剧：动漫→anime、电影→movie、电视剧→series。
// 单独成组件，避免把 AnimePlayScreen 主方法体撑到触发 ART VerifyError。
@Composable
private fun RelatedRecommendations(
    title: String,
    kind: String,
    onOpen: (DongpianCard) -> Unit
) {
    // 内存目录优先（启动已预拉，秒出）；不足 9 部再后台补网络目录。
    // BrowseSession 的三个 catalog 本身是 mutableStateOf，直接读取即可订阅重组。
    val pool: List<DongpianCard> = when (kind) {
        "movie" -> BrowseSession.movieCatalog
        "series" -> BrowseSession.seriesCatalog
        else -> BrowseSession.animeCatalog
    }
    var cards by remember(kind, title) { mutableStateOf<List<DongpianCard>>(emptyList()) }
    // 每次进入播放页（title/kind 变化即重跑）都重新洗牌拉取，
    // 保证同一部剧两次进来看到的相关推荐不一样，不再固定前 9 部。
    LaunchedEffect(kind, title) {
        // 内存目录整体打乱（不再固定 take 前 9 部）
        val fromMemory = pool.filter { it.title.isNotBlank() && it.title != title }
            .distinctBy { it.id.ifBlank { it.title } }
            .shuffled()
        // 候选不足时扩大网络拉取量，再一起洗牌，候选池越大随机性越强
        val more = if (fromMemory.size >= 9) emptyList() else runCatching {
            DongpianEngine.browse(kind = kind, limit = 60)
        }.getOrDefault(emptyList())
            .filter { it.title.isNotBlank() && it.title != title && it.poster.isNotBlank() }
            .distinctBy { it.id.ifBlank { it.title } }
        val picked = (fromMemory + more)
            .distinctBy { it.id.ifBlank { it.title } }
            .shuffled()
            .take(9)
        if (picked.isNotEmpty()) cards = picked
    }
    if (cards.isEmpty()) return

    Spacer(Modifier.height(20.dp))
    AppText(
        text = "相关推荐",
        size = 16f,
        weight = FontWeight.SemiBold,
        color = PlaySelectInk
    )
    Spacer(Modifier.height(10.dp))
    cards.chunked(3).forEach { row ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            row.forEach { card ->
                AnimePoster(
                    title = card.title,
                    cover = card.poster.ifBlank { card.backdrop },
                    // 用户要求：相关推荐不显示年份
                    modifier = Modifier.weight(1f),
                    onClick = { onOpen(card) }
                )
            }
            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

// 跳过片头片尾抽屉（横屏右上角三个点唤出）—— 页面内渲染。
//
// 为什么不用 PopupPopup 是独立子窗口，挂载/卸载会让 Activity 窗口重新计算
// insets/刘海布局，全屏视频画面会"往右下角跳一下"。页面内渲染没有这个问题。
//
// 为什么不再自引用崩溃模糊采样源 [backdrop] 只录 PlayerView 画面
// （抽屉与视频是兄弟子树，采样源里没有抽屉自己），可以放心 drawBackdrop。
//
// 模糊强度blur 25dp —— 弹窗背后是浅色简单页面，16dp 就够糊；
// 抽屉背后是高清视频大色块，16dp 后轮廓仍然清楚，加大到 25dp
// 才是退出登录弹窗那种"看不清内容"的毛玻璃。
//
// 动画iOS 缓动 CubicBezierEasing(0.32, 0.72, 0, 1)：
// 进场面板从右外向左滑入 + 遮罩同步淡入；出场反向，播完才卸载。
// Animatable + graphicsLayer.translationX 每帧驱动绘制（不走重组），丝滑。
//
// fix179 外观用户明确要求「透明效果 → 纯白，圆角与推荐按钮一致」：
// 整块统一为纯白不透明卡片 + 5dp 左侧圆角（ButtonCorner），
// 不再随主题切换，也彻底移除了 iOS 液态毛玻璃采样。
// 参数保留仅为不动调用方签名，函数体已不再使用。
@Composable
private fun BoxScope.SkipDrawer(
    visible: Boolean,
    backdrop: Backdrop?,
    onClose: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    val theme = LocalThemeStyle.current
    // 按用户要求：整块改成「纯白卡片 + 5dp 圆角」（与「推荐」按钮同款）。
    // 之前是 iOS 液态毛玻璃 / MIUIX 白卡 / 其他主题实色三套外观，
    // 现在统一成一种，不再随主题变化 —— 用户要的就是纯白。
    val corner = ButtonCorner
    // 左侧两角大圆角，右边贴屏幕边缘保持直角（"左侧尽头圆角"）
    val panelShape = RoundedCornerShape(topStart = corner, bottomStart = corner)

    // 进出场进度：0 = 完全收起（面板在屏幕右外），1 = 完全展开
    val progress = remember { Animatable(0f) }
    var mounted by remember { mutableStateOf(false) }
    val iosEasing = remember { CubicBezierEasing(0.32f, 0.72f, 0f, 1f) }

    LaunchedEffect(visible) {
        if (visible) {
            mounted = true
            // 丝滑化：进场 320 → 400ms
            progress.animateTo(1f, tween(durationMillis = 400, easing = iosEasing))
        } else if (mounted) {
            // 丝滑化：出场 260 → 320ms
            progress.animateTo(0f, tween(durationMillis = 320, easing = iosEasing))
            mounted = false
        }
    }
    if (!mounted) return

    // 遮罩改为无压暗（用户要求）：只保留点击外部关闭的捕获层，
    // 不再像以前那样用 0.10 黑遮罩调暗背景
    Box(
        modifier = Modifier
            .matchParentSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClose,
            )
    )

    // 面板：translationX 由进度驱动 —— 1 时完全滑入，0 时在屏幕右外
    Box(
        modifier = Modifier
            .align(Alignment.CenterEnd)
            .fillMaxHeight()
            .fillMaxWidth(0.46f)
            .graphicsLayer {
                translationX = (1f - progress.value) * size.width
            }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .shadow(20.dp, panelShape, clip = false)
                .clip(panelShape)
                // 内容点击不穿透到遮罩
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                ),
        ) {
            // ---- 背景层 ----
            // 纯白不透明，去掉原先的毛玻璃 / 白纱 / 主题色三套分支。
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(Color.White)
            )

            // ---- 内容层 ----
            // 不再放右上角关闭按钮：点卡片外遮罩、系统返回键均可关闭。
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.systemBars)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp)
            ) {
                content()
            }
        }
    }
}


// 片头/片尾区间设置：开关 + 两条可拖动进度条（起、止），0~[max] 秒。
// 拖动实时更新数值、跟手不卡顿；松手后数值定格。
@Composable
private fun SkipRangeSection(
    label: String,
    enabled: Boolean,
    onEnabledChange: (Boolean) -> Unit,
    from: Float,
    to: Float,
    max: Float,
    onFromChange: (Float) -> Unit,
    onToChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
            ThemedSwitch(checked = enabled, onCheckedChange = onEnabledChange)
        }
        Spacer(Modifier.height(6.dp))
        SecondsSlider(
            title = "开始",
            value = from,
            max = max,
            enabled = enabled,
            onChange = onFromChange
        )
        Spacer(Modifier.height(8.dp))
        SecondsSlider(
            title = "结束",
            value = to,
            max = max,
            enabled = enabled,
            onChange = onToChange
        )
    }
}

// 秒数拖动条：0~[max] 秒，跟手丝滑。
// 拖动期间数值由本地状态直接驱动（不经外部回写），松手才提交 —— 避免抖动。
@Composable
private fun SecondsSlider(
    title: String,
    value: Float,
    max: Float,
    enabled: Boolean,
    onChange: (Float) -> Unit
) {
    // 防御：max 非法（0/NaN/负数）时退化为 1f，避免 fillMaxWidth(NaN) 崩溃
    val safeMax = if (max.isFinite() && max > 0f) max else 1f
    var local by remember { mutableStateOf<Float?>(null) }
    val shown = (local ?: value).takeIf { it.isFinite() }?.coerceIn(0f, safeMax) ?: 0f
    val shownFraction = (shown / safeMax).coerceIn(0f, 1f)
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = title,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "${shown.toInt()}s",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (enabled) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(4.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp)
                .pointerInput(safeMax) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        var f = (down.position.x / w).coerceIn(0f, 1f) * safeMax
                        local = f
                        onChange(f)
                        while (true) {
                            val ev = awaitPointerEvent()
                            val pressed = ev.changes.firstOrNull { it.pressed } ?: break
                            f = (pressed.position.x / w).coerceIn(0f, 1f) * safeMax
                            if (f != local) {
                                local = f
                                onChange(f)
                            }
                        }
                        local = null
                    }
                },
            contentAlignment = Alignment.CenterStart
        ) {
            Box(Modifier.fillMaxWidth().height(6.dp)) {
                // 轨道
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                )
                // 已选部分
                Box(
                    Modifier
                        .fillMaxWidth(shownFraction)
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(
                            if (enabled) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                        )
                )
            }
        }
    }
}

// 倍速选择弹窗。
// 尺寸与观感对齐内置播放器 [com.duck.acg.player.PlayerScreen] 的 SpeedMenu：
// 紧凑深色小卡片（2 列 × 3 行胶囊），靠屏幕右侧弹出，不做大弹窗。
// 点选即生效并关闭；点卡片外的遮罩退出。
@Composable
private fun SpeedDialog(
    visible: Boolean,
    current: Float,
    onPick: (Float) -> Unit,
    onDismiss: () -> Unit
) {
    val options = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
    val rows = options.chunked(2)

    // 进出场动画与离线播放器倍速菜单完全一致：
    // 进场 spring（轻微过冲，从 0.86 弹到 1）；收场 tween + iOS 缓动，播完才卸载。
    val progress = remember { Animatable(0f) }
    var mounted by remember { mutableStateOf(false) }
    val iosEasing = remember { CubicBezierEasing(0.32f, 0.72f, 0f, 1f) }

    LaunchedEffect(visible) {
        if (visible) {
            mounted = true
            // 丝滑化：spring 刚度 380 → 300、阻尼 0.72 → 0.75，弹出更柔
            progress.animateTo(1f, spring(dampingRatio = 0.75f, stiffness = 300f))
        } else if (mounted) {
            // 丝滑化：出场 180 → 240ms
            progress.animateTo(0f, tween(durationMillis = 240, easing = iosEasing))
            mounted = false
        }
    }
    if (!mounted) return

    val p = progress.value

    Box(
        modifier = Modifier
            .fillMaxSize()
            // 去掉灰色压暗遮罩（用户要求），保留点击外部关闭
            .pressScaleClickable(onClick = onDismiss),
        contentAlignment = Alignment.CenterEnd
    ) {
        Column(
            modifier = Modifier
                .padding(end = 24.dp)
                // 缩放中心放在右下角；从下方 12dp 处上浮，与离线播放器同一条曲线
                .graphicsLayer {
                    transformOrigin = TransformOrigin(1f, 1f)
                    scaleX = 0.86f + 0.14f * p
                    scaleY = 0.86f + 0.14f * p
                    translationY = (1f - p) * 12.dp.toPx()
                    alpha = p.coerceIn(0f, 1f)
                }
                .shadow(16.dp, RoundedCornerShape(5.dp))
                .clip(RoundedCornerShape(5.dp))
                // 纯白卡片、黑色字体，圆角与搜索框一致（5dp）
                .background(Color.White)
                .border(0.5.dp, Color.Black.copy(alpha = 0.08f), RoundedCornerShape(5.dp))
                .pressScaleClickable(onClick = {})
                .padding(horizontal = 12.dp, vertical = 12.dp),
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
                                .pressScaleClickable { onPick(s) }
                                .padding(vertical = 9.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = formatSpeed(s),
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

// 画面比例选择弹窗：动画与倍速弹窗完全一致（同一家族手感），
// 两个选项横排一行——适应（保持比例留黑边）/ 填充（裁切铺满、保持比例不变形）。
@Composable
private fun RatioDialog(
    visible: Boolean,
    current: Int,
    onPick: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val options = listOf(
        AspectRatioFrameLayout.RESIZE_MODE_FIT to "适应",
        AspectRatioFrameLayout.RESIZE_MODE_ZOOM to "填充"
    )
    val progress = remember { Animatable(0f) }
    var mounted by remember { mutableStateOf(false) }
    val iosEasing = remember { CubicBezierEasing(0.32f, 0.72f, 0f, 1f) }

    LaunchedEffect(visible) {
        if (visible) {
            mounted = true
            progress.animateTo(1f, spring(dampingRatio = 0.75f, stiffness = 300f))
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
            .pressScaleClickable(onClick = onDismiss),
        contentAlignment = Alignment.CenterEnd
    ) {
        Column(
            modifier = Modifier
                .padding(end = 24.dp)
                .graphicsLayer {
                    transformOrigin = TransformOrigin(1f, 1f)
                    scaleX = 0.86f + 0.14f * p
                    scaleY = 0.86f + 0.14f * p
                    translationY = (1f - p) * 12.dp.toPx()
                    alpha = p.coerceIn(0f, 1f)
                }
                .shadow(16.dp, RoundedCornerShape(5.dp))
                .clip(RoundedCornerShape(5.dp))
                .background(Color.White)
                .border(0.5.dp, Color.Black.copy(alpha = 0.08f), RoundedCornerShape(5.dp))
                .pressScaleClickable(onClick = {})
                .padding(horizontal = 12.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "画面比例",
                color = Color(0xFF1C1C1E),
                fontSize = 11.sp,
                letterSpacing = 1.sp
            )
            Spacer(Modifier.height(10.dp))
            // 一行一个：第一行「适应」，第二行「填充」。
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                options.forEach { (mode, label) ->
                    val active = mode == current
                    Box(
                        modifier = Modifier
                            .width(88.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(if (active) Color(0xFF0A84FF) else Color.Black.copy(alpha = 0.06f))
                            .pressScaleClickable { onPick(mode) }
                            .padding(vertical = 9.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            color = if (active) Color.White else Color(0xFF1C1C1E),
                            fontSize = 13.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
                        )
                    }
                }
            }
        }
    }
}

// 右侧滑出的选集抽屉：从屏幕右边缘滑入，一行 4 集。
// 独立组件（不复用底部抽屉），保证横屏控制条「选集」按钮一键直达。
@Composable
private fun EpisodeSheet(
    visible: Boolean,
    episodes: List<PlayEpisode>,
    currentUrl: String?,
    onPick: (PlayEpisode) -> Unit,
    onDismiss: () -> Unit
) {
    // 滑入滑出动画：照抄倍速/比例弹窗的 Animatable 进出场机制。
    // 进场 spring 从右侧滑入（translationX 320dp→0），出场 tween + iOS 缓动滑出后卸载。
    val progress = remember { Animatable(0f) }
    var mounted by remember { mutableStateOf(false) }
    val iosEasing = remember { CubicBezierEasing(0.32f, 0.72f, 0f, 1f) }

    LaunchedEffect(visible) {
        if (visible) {
            mounted = true
            progress.animateTo(1f, spring(dampingRatio = 0.75f, stiffness = 300f))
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
            .background(Color.Black.copy(alpha = 0.35f * p))
            .pressScaleClickable(onClick = onDismiss)
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .width(320.dp)
                .graphicsLayer {
                    translationX = (1f - p) * 320.dp.toPx()
                }
                // 圆角与「推荐」页签按钮一致（5.dp）。
                .clip(RoundedCornerShape(5.dp))
                .background(Color.White)
                .pressScaleClickable(onClick = {})
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(horizontal = 12.dp, vertical = 16.dp)
        ) {
            // 标题「选集」；按要求删除右侧返回/关闭按钮。
            AppText(text = "选集", size = 16f, weight = FontWeight.SemiBold, color = PlaySelectInk)
            Spacer(Modifier.height(12.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                episodes.chunked(4).forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowItems.forEach { ep ->
                            EpisodeChip(
                                text = formatEpisodeName(ep.name),
                                selected = currentUrl == ep.url,
                                // 长方形（固定高度 44dp），不再用 aspectRatio(1f) 的正方形大块。
                                modifier = Modifier.weight(1f).height(44.dp),
                                onClick = { onPick(ep) }
                            )
                        }
                        repeat(4 - rowItems.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun DownloadEpisodeDialog(
    episodes: List<PlayEpisode>,
    selected: Set<Int>,
    onToggle: (Int) -> Unit,
    onSelectAll: () -> Unit,
    // 「取消」按钮 = 取消全选（清空已选），不关闭弹窗。
    // 关闭只走点外部（onDismissRequest）。此前「取消」直接 onDismiss，
    // 用户清不掉已选的 161 集，只能一格格点掉。
    onClearSelection: () -> Unit,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    if (LocalThemeStyle.current == THEME_IOS) {
        // iOS：换用退出登录弹窗（IosDialog）的玻璃容器 —— 模糊 + 带点透明，
        // 弹窗背后（播放器画面 + 选集列表）透出来。内容与 M3 分支完全一致。
        IosDialog(
            onDismissRequest = onDismiss,
            title = "选择要下载的集数",
            confirmLabel = "下载选中",
            onConfirm = { if (selected.isNotEmpty()) onConfirm() },
            dismissLabel = "取消",
            onDismiss = onClearSelection,
            confirmColor = MaterialTheme.colorScheme.primary,
            content = {
                DownloadEpisodeGrid(
                    episodes = episodes,
                    selected = selected,
                    onToggle = onToggle,
                    onSelectAll = onSelectAll
                )
            }
        )
    } else {
        // 与 AppDialog 的 M3 分支统一：Popup + Compose 帧时钟驱动动画
        // （原平台 AlertDialog 的系统窗口动画不可控，详见 DialogPopupShell 注释）。
        DialogPopupShell(onDismissRequest = onDismiss) { cardModifier, animateOutThen ->
            M3DialogCard(
                cardModifier = cardModifier,
                animateOutThen = animateOutThen,
                title = "选择要下载的集数",
                titleFontWeight = FontWeight.SemiBold,
                confirmLabel = "下载选中",
                // 未选中任何集数时按钮置灰（点击有 guard，不会触发下载）
                confirmColor = if (selected.isNotEmpty()) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                onConfirm = { if (selected.isNotEmpty()) onConfirm() },
                dismissLabel = "取消",
                // 取消 = 取消全选（清空已选、弹窗保持打开）。
                onDismiss = onClearSelection,
                onDismissRequest = onDismiss,
                content = {
                    DownloadEpisodeGrid(
                        episodes = episodes,
                        selected = selected,
                        onToggle = onToggle,
                        onSelectAll = onSelectAll
                    )
                }
            )
        }
    }
}

// 未选中集数/规则/线路格子的背景色。
//
// 用户要求：未选中要有可见的灰色底，而不是白底或"没有背景"。
// 原实现 iOS 主题下未选中给 `Color.White` —— 播放页本身是白底，
// 白按钮叠白底等于看不见边界，观感就是"没有选中颜色/没有背景"。
//
// 现在统一给浅灰：`TabSelectedGray`（#EFF0F3），与导航栏选中灰、
// 「推荐」页签灰同色，保持全项目灰阶一致。深色模式用暗灰防刺眼。
// 播放页选中态专用墨色，与「问题反馈」分类选中一致：
// 选中 = 白底 + 1.2dp 黑描边 + 黑字；未选中 = 浅灰底 + 灰字。
private val PlaySelectInk = Color(0xFF1C1C1E)
private val PlayChipIdleBg = Color(0xFFEFF1F4)
private val PlayChipIdleFg = Color(0xFF5A5A5E)

@Composable
private fun episodeChipBg(selected: Boolean): Color =
    if (selected) MaterialTheme.colorScheme.primary
    else if (isSystemInDarkTheme()) Color(0xFF2C2C2E)
    else TabSelectedGray

// 选集的一行（4 格）。展开动画的常驻行与动画行共用，
// 保证两条路径的格子宽度、间距、点击行为完全一致。
@Composable
private fun EpisodeGridRow(
    row: List<PlayEpisode>,
    rowIndex: Int,
    selectedEp: PlayEpisode?,
    memberActive: Boolean,
    revealedCount: Int,
    onPlay: (PlayEpisode) -> Unit,
    onLocked: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        row.forEachIndexed { col, ep ->
            val active = selectedEp?.url == ep.url
            // 芯片始终占位（直接放 Row 里，无高度动画、
            // 不推挤内容），只是按 revealedCount 逐颗「原地浮出」。
            // 前两行常驻恒可见。
            val tailIndex = rowIndex * 4 + col - 8
            val chipVisible = rowIndex < 2 || tailIndex < revealedCount
            EpisodeChip(
                text = ep.name,
                selected = active,
                chipVisible = chipVisible,
                modifier = Modifier.weight(1f),
                onClick = {
                    if (!memberActive) onLocked() else onPlay(ep)
                }
            )
        }
        // 补齐空位，保证最后一行的格子宽度与上面一致
        repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
    }
}

// 正序/倒序分段控件的单段（）。
// 固定 44×24dp：与白色滑块同尺寸，滑块位移一格 = 一段宽，对齐严丝合缝。
// 选中段文字黑色加粗（叠在白滑块上），未选中段灰字。
@Composable
private fun OrderSegment(
    text: String,
    active: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .width(44.dp)
            .height(24.dp)
            .pressScaleClickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontSize = 11.sp,
            color = if (active) PlaySelectInk else MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1
        )
    }
}

// 「选择要下载的集数」弹窗内容：已选计数 + 全选 + 4 列固定网格（300dp 高可滚动）。
@Composable
private fun DownloadEpisodeGrid(
    episodes: List<PlayEpisode>,
    selected: Set<Int>,
    onToggle: (Int) -> Unit,
    onSelectAll: () -> Unit
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("已选 ${selected.size} / ${episodes.size}", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                text = "全选",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.pressScaleClickable { onSelectAll() }
            )
        }
        Spacer(Modifier.height(8.dp))
        // 整齐排列不用 FlowRow 按内容宽度自适应（集名长短不一会参差不齐，
        // 且选中时插入勾选图标会改变宽度导致整行重排）。
        // 改为固定 4 列网格：每格等宽等距，选中与否宽度不变，排列绝对整齐。
        val columns = 4
        val rows = (episodes.size + columns - 1) / columns
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(300.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            repeat(rows) { r ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    repeat(columns) { c ->
                        val i = r * columns + c
                        if (i < episodes.size) {
                            val ep = episodes[i]
                            val sel = i in selected
                            // 同播放页选集：选中变蓝走补间，不跳变
                            val cellBg by animateColorAsState(
                                targetValue = episodeChipBg(sel),
                                animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
                                label = "dlCellBg"
                            )
                            val cellFg by animateColorAsState(
                                targetValue = if (sel) Color.White
                                else MaterialTheme.colorScheme.onSurface,
                                animationSpec = tween(durationMillis = 190, easing = FastOutSlowInEasing),
                                label = "dlCellFg"
                            )
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(38.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(cellBg)
                                    .pressScaleClickable { onToggle(i) },
                                contentAlignment = Alignment.Center
                            ) {
                                // 去掉选中集数前面的 ✓（用户要求）：
                                // 蓝底白字本身已经是明确的选中态，不需要对勾。
                                Text(
                                    text = ep.name,
                                    fontSize = 12.sp,
                                    color = cellFg,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        } else {
                            // 补齐空位，保证最后一行的格子宽度与上面一致
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Chip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    // 未解锁源：置灰 + 「· 未解锁」后缀，不可选中
    locked: Boolean = false
) {
    // 未选中背景与集数格子统一：iOS 主题 = 白色长方形
    // 同 EpisodeChip：选中变蓝走补间 + 微弹，杜绝瞬间跳色
    val bg by animateColorAsState(
        targetValue = if (selected) Color.White else PlayChipIdleBg,
        animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
        label = "chipBg"
    )
    val fg by animateColorAsState(
        targetValue = if (selected) PlaySelectInk else PlayChipIdleFg,
        animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
        label = "chipFg"
    )
    val pop by animateFloatAsState(
        targetValue = if (selected) 1.02f else 1f,
        animationSpec = spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMediumLow),
        label = "chipPop"
    )
    Box(
        modifier = modifier
            .graphicsLayer { scaleX = pop; scaleY = pop }
            .clip(RoundedCornerShape(6.dp))
            .background(if (locked) Color(0xFFF2F2F7) else bg)
            .then(
                if (selected) Modifier.border(1.2.dp, PlaySelectInk, RoundedCornerShape(6.dp))
                else Modifier
            )
            .pressScaleClickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = if (locked) "$text · 未解锁" else text,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (locked) Color(0xFF9C9CA3) else fg,
            maxLines = 1
        )
    }
}

// 会员购买页（播放页内引导升级用，与设置页同一链接）。
// 去掉 private：会员中心头部卡「立即续费」复用同一入口。
// 开通会员改为本地引导，不再跳转第三方发卡站（mlfaka.com）。
// 会员激活统一走「设置 → 密钥兑换」输入激活码，符合「不跳转购买链接」的要求。
fun openMemberBuyPage(context: android.content.Context, onToast: ((String) -> Unit)? = null) {
    val msg = "请前往 设置 → 密钥兑换 开通会员"
    if (onToast != null) onToast(msg)
    else android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_LONG).show()
}

// 集名统一格式化为「第N集」：
// 「01」「01集」「第01集」→「第1集」；非数字名（OVA/特别篇等）保留原样。
private fun formatEpisodeName(raw: String): String {
    // 只显示集数里的数字（1、2、3…）；非数字名（OVA/特别篇）保留原样
    val n = Regex("""\d+""").find(raw)?.value?.toIntOrNull() ?: return raw
    return n.toString()
}

@Composable
private fun EpisodeChip(
    text: String,
    selected: Boolean,
    chipVisible: Boolean = true,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    // 未选中背景：iOS 主题改白色长方形（用户指定），深色模式用暗灰防止刺眼
    // 选中变蓝改补间动画：旧实现直接换色，「瞬间变蓝太生硬」。
    // 背景 260ms / 文字 200ms 快出慢入（FastOutSlowIn），再叠一个 2% 的
    // 弹性放大收尾 —— 整套是「丝滑流畅」，不是跳变。
    val bg by animateColorAsState(
        targetValue = if (selected) Color.White else PlayChipIdleBg,
        animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
        label = "epChipBg"
    )
    val fg by animateColorAsState(
        targetValue = if (selected) PlaySelectInk else PlayChipIdleFg,
        animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
        label = "epChipFg"
    )
    val pop by animateFloatAsState(
        // 不再放大：选中态若 scale>1，贴顶/贴边时放大部分会被外层
        // 滚动容器裁掉（用户反馈「第一集/第一行顶部被截断」）。改为恒 1，
        // 选中只用颜色 + 黑描边区分，不做缩放。
        targetValue = 1f,
        animationSpec = spring(dampingRatio = 0.45f, stiffness = Spring.StiffnessMediumLow),
        label = "epChipPop"
    )
    // 整块平滑：芯片不做逐颗级联，随容器整块淡入/淡出。
    // alpha 180ms + 轻放 0.96→1（200ms）与容器进出时长（淡入 220 /
    // 淡出 180）协调，只是给整块动作一点润滑。chipVisible=true
    // （常驻区）时目标值都是终态，不产生动画。
    val revealAlpha by animateFloatAsState(
        targetValue = if (chipVisible) 1f else 0f,
        animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
        label = "epRevealAlpha"
    )
    val revealScale by animateFloatAsState(
        targetValue = if (chipVisible) 1f else 0.96f,
        animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
        label = "epRevealScale"
    )
    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = pop * revealScale
                scaleY = pop * revealScale
                alpha = revealAlpha
            }
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .then(
                if (selected) Modifier.border(1.2.dp, PlaySelectInk, RoundedCornerShape(6.dp))
                else Modifier
            )
            .pressScaleClickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        // 去掉集数芯片里的小加载圈（用户反馈圈住了它）：
        // 只显示集名，居中即可。
        Text(text = text, fontSize = 12.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium, color = fg, maxLines = 1)
    }
}

// 详情 / 讨论 页签按钮（播放页改版）：选中态高亮 + 底部短下划线（恢复原样）。
@Composable
private fun DetailTabButton(text: String, selected: Boolean, onClick: () -> Unit) {
    val color by animateColorAsState(
        targetValue = if (selected) PlaySelectInk else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
        label = "detailTabColor"
    )
    // 选中胶囊随切换渐隐渐现
    val pillAlpha by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
        label = "detailTabPill"
    )
    Column(
        modifier = Modifier.pressScaleClickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = text,
            fontSize = 15.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = color
        )
        Spacer(Modifier.height(2.dp))
        Box(
            modifier = Modifier
                .height(2.dp)
                .width(20.dp)
                .clip(RoundedCornerShape(percent = 50))
                .background(PlaySelectInk.copy(alpha = pillAlpha))
        )
    }
}

// 单条评论：方形圆角头像（5dp，与推荐按钮一致）+ 昵称/时间 + 内容。
// 官方公告卡片：写死、不进评论数据，作为评论区固定置顶项。
// 头像用 App 图标，名称「Duck」+「官方」标签，带柔和背景色以区别于真实评论。
@Composable
private fun CommentAnnouncement() {
    val accent = MaterialTheme.colorScheme.primary
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.12f))
            .border(0.5.dp, accent.copy(alpha = 0.28f), RoundedCornerShape(8.dp))
            .padding(10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Image(
            painter = painterResource(com.duck.acg.R.mipmap.ic_launcher),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(5.dp))
        )
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppText(text = "Duck", size = 13f, color = accent)
                Spacer(Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(accent)
                        .padding(horizontal = 6.dp, vertical = 1.dp)
                ) {
                    AppText(text = "官方", size = 10f, color = MaterialTheme.colorScheme.onPrimary)
                }
            }
            Spacer(Modifier.height(3.dp))
            AppText(
                text = "播放失败，视频卡顿？试试切换线路/更换网络，下载观看更丝滑！" +
                    "发言时请遵守社区规范，拒绝违规内容，共同营造一个良好的动漫讨论氛围！",
                size = 14f,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.92f)
            )
        }
    }
}

@Composable
private fun CommentItem(c: Comment) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Avatar(
            uri = c.avatarUri,
            size = 36.dp,
            corner = 5.dp
        )
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppText(
                    text = c.nickname,
                    size = 13f,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.width(8.dp))
                AppText(
                    text = formatCommentTime(c.createdAt),
                    size = 11f,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(3.dp))
            AppText(
                text = c.content,
                size = 14f,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.92f)
            )
        }
    }
}

// 评论时间格式化：刚刚 / x分钟前 / x小时前 / yyyy-MM-dd HH:mm
private fun formatCommentTime(ts: Long): String {
    if (ts <= 0L) return ""
    val diff = System.currentTimeMillis() - ts
    return when {
        diff < 60_000 -> "刚刚"
        diff < 3_600_000 -> "${diff / 60_000}分钟前"
        diff < 86_400_000 -> "${diff / 3_600_000}小时前"
        else -> {
            val d = java.util.Date(ts)
            val sdf = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.CHINA)
            sdf.format(d)
        }
    }
}

// 元数据字段解析：按候选字段名依次取第一个非空值。
// 兼容 String / JSONArray（取首项），屏蔽源站字段名差异，尽量拉全信息。
private fun pickMeta(obj: JsonObject, vararg keys: String): String {
    for (k in keys) {
        val s = when (val el = obj[k]) {
            is JsonPrimitive -> el.contentOrNull
            is JsonArray -> (el.firstOrNull() as? JsonPrimitive)?.contentOrNull
            else -> null
        }?.trim()
        if (!s.isNullOrBlank()) return s
    }
    return ""
}

// 自绘火焰图标（不用 emoji）：外焰红色 + 内焰浅白。
// 尖顶、两瓣火舌、圆底，与 13f 的文字行高视觉居中。
@Composable
private fun FireIcon(size: Dp = 13.dp, color: Color = Color(0xFFFF4D4F)) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        // 外焰：顶点 → 右侧鼓起 → 底部圆弧 → 左侧回卷 → 中间内凹成两瓣火舌
        val outer = Path().apply {
            moveTo(w * 0.50f, h * 0.02f)
            cubicTo(w * 0.66f, h * 0.20f, w * 0.84f, h * 0.36f, w * 0.84f, h * 0.58f)
            cubicTo(w * 0.84f, h * 0.82f, w * 0.69f, h * 1.00f, w * 0.50f, h * 1.00f)
            cubicTo(w * 0.31f, h * 1.00f, w * 0.16f, h * 0.82f, w * 0.16f, h * 0.58f)
            cubicTo(w * 0.16f, h * 0.42f, w * 0.26f, h * 0.30f, w * 0.35f, h * 0.22f)
            cubicTo(w * 0.36f, h * 0.38f, w * 0.41f, h * 0.48f, w * 0.50f, h * 0.52f)
            cubicTo(w * 0.50f, h * 0.34f, w * 0.48f, h * 0.16f, w * 0.50f, h * 0.02f)
            close()
        }
        drawPath(outer, color)
        // 焰心：稍小的水滴，让火焰有层次（白 65% 不抢眼）
        val inner = Path().apply {
            moveTo(w * 0.50f, h * 0.44f)
            cubicTo(w * 0.60f, h * 0.56f, w * 0.65f, h * 0.64f, w * 0.65f, h * 0.73f)
            cubicTo(w * 0.65f, h * 0.86f, w * 0.58f, h * 0.94f, w * 0.50f, h * 0.94f)
            cubicTo(w * 0.42f, h * 0.94f, w * 0.35f, h * 0.86f, w * 0.35f, h * 0.73f)
            cubicTo(w * 0.35f, h * 0.64f, w * 0.40f, h * 0.56f, w * 0.50f, h * 0.44f)
            close()
        }
        drawPath(inner, Color.White.copy(alpha = 0.65f))
    }
}

// 热度值格式化：228000 → 22.8w，120000000 → 1.2亿；非数字原样返回。
// 注意：souju6 返回的 heat_value 是带小数的（如 56678.87），
// 所以按 Double 解析，不能只认整数。
private fun formatHotValue(raw: String): String {
    val n = raw.trim().toDoubleOrNull() ?: return raw
    return when {
        n >= 100_000_000 -> String.format("%.1f", n / 100_000_000.0).removeSuffix(".0") + "亿"
        n >= 10_000 -> String.format("%.1f", n / 10_000.0).removeSuffix(".0") + "w"
        else -> String.format("%.0f", n)
    }
}

// 取多个热度候选里数值更大的那一个（用于展示时合并「云端元数据」与「目录带入」）。
// 解析失败的当 0 处理，全部解析失败时回退到第一个非空候选。
// 这样加载成功后即便只拿到几百（播放次数），也不会盖掉初始的几万真实热度。
private fun pickHot(vararg candidates: String): String {
    val nums = candidates.map { it to (it.trim().toDoubleOrNull() ?: 0.0) }
    val max = nums.maxByOrNull { it.second }?.first.orEmpty()
    return if (max.isNotBlank()) max else candidates.firstOrNull { it.isNotBlank() }.orEmpty()
}

// 播放页操作行统一按钮：横排「图标 + 文字」。
// 统一样式与颜色（全黑 0xFF1C1C1E）、统一间距，保证一行里多个按钮整齐一致。
// 图标由调用方以 lambda 传入（支持 Material 图标，也支持 Canvas 自绘）。
@Composable
private fun PlayRowButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: @Composable () -> Unit
) {
    // 竖排：图标在上、文字在下；fillMaxWidth 让按钮在 weight 等分格内居中铺满。
    Column(
        modifier = modifier
            .fillMaxWidth()
            .pressScaleClickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        icon()
        Spacer(Modifier.height(4.dp))
        Text(text = text, fontSize = 12.sp, color = Color(0xFF1C1C1E))
    }
}

// 解析 GRAB_DIRECT_JS 的返回值（JSON 数组字面量）。
// evaluateJavascript 回传的是 JSON 字符串，失败时可能是 "null" 或空。
private fun parseGrabbedUrls(raw: String?): List<String> {
    if (raw.isNullOrBlank() || raw == "null") return emptyList()
    return runCatching {
        val txt = org.json.JSONTokener(raw).nextValue()
        when (txt) {
            is String -> org.json.JSONArray(txt)
            is org.json.JSONArray -> txt
            else -> return emptyList()
        }.let { arr ->
            (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }
        }
    }.getOrDefault(emptyList())
}

// 标题归一化：去掉空格与常见分隔符号，用于 dongpian 搜索结果的严格比对。
// 例：「仙逆剧场版 弑仙之战」→「仙逆剧场版弑仙之战」。
// 只做保守的字符清理，不做同义词/别名映射，避免把不同作品误判成同一部。
private fun stripTitle(s: String): String =
    s.filterNot { it.isWhitespace() || it in "·・:：-—_()（）[]【】《》.。!！?？,，、\"'“”‘’" }

private fun formatTime(ms: Long): String {
    if (ms <= 0) return "00:00"
    val totalSec = ms / 1000
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    return if (h > 0) String.format("%02d:%02d:%02d", h, m, s) else String.format("%02d:%02d", m, s)
}

// 倍速显示：1.0 → "1.0x"，1.25 → "1.25x"（去掉多余的 0）。
private fun formatSpeed(speed: Float): String {
    val s = if (speed == speed.toInt().toFloat()) {
        String.format("%.1f", speed)
    } else {
        String.format("%.2f", speed).trimEnd('0').trimEnd('.')
    }
    return "${s}x"
}

// 倍速按钮文案：正常速度（1.0x）显示「倍速」两字，其它显示 *.*x。
// 长按临时加速（boosting）期间显示 2.0x。
private fun speedButtonLabel(speed: Float, boosting: Boolean): String =
    if (boosting) "2.0x" else if (speed == 1.0f) "倍速" else formatSpeed(speed)

// 播放进度条：6dp 细条，已播放白色、剩余 24% 白透明度，右端方角与轨道接缝对齐
// （细圆角条、无滑块、无轨道端点半圆点），播放进度用主题色，缓冲进度用半透明白。
//
// 丝滑跟手的关键：
// - 拖动期间不再由外部 `fraction` 驱动，而是本地 [dragFraction] 直接跟手指走，
// 不经过 player 轮询（500ms）→ 不会一顿一顿；
// - `onSeekPreview` 在拖动中实时回调，画面即时跟手（预览 seek）；
// - 松手只发一次最终 `onSeek`，避免高频 seek 卡顿；
// - 轨道高度 6dp，命中区域外边包一层 26dp 透明 Box 保证好按。
// 「讨论」页签：评论列表 + 底部输入框。
// 从 AnimePlayScreen 主体抽出（ART VerifyError 减重，见 [PlayDetailBlock] 注释）。
@Composable
private fun DiscussSection(
    viewportH: Dp,
    comments: List<com.duck.acg.data.Comment>,
    loading: Boolean,
    text: String,
    onTextChange: (String) -> Unit,
    posting: Boolean,
    listState: LazyListState,
    onSend: () -> Unit
) {
    // 讨论 / 评论区（3.5.47）：列表可滚动 + 输入框置底。
    // 外层是 verticalScroll（高度无界），不能用 BoxWithConstraints 的
    // maxHeight（= 无穷大，weight 会塌陷导致输入框跑到页签下面）；
    // 改用外层视口传入的 viewportH 计算真实可视高度。
    // 键盘处理整体平移（graphicsLayer.translationY），不用 imePadding：
    // - targetSdk 35 + enableEdgeToEdge 下，adjustResize 不再压缩
    // 窗口 → 讨论区高度不会自己变 → 必须自己上移；
    // - imePadding 会逐帧改变布局高度 → 评论列表每帧重排 →
    // 滑动时表现为"顶上去又弹回原位"的闪跳；
    // - graphicsLayer 只做图形变换，不触发布局 → 列表高度恒定，
    // 滑动完全不抖，键盘动画也跟手。
    // 减去 84dp：滚动区上下 padding(32) + 页签行/间距(~52)。
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp)
            // 外层 Column 讨论 tab 只扣顶部 16dp（左右 padding 给公告卡片宽度，底部无 padding），
            // 这里扣掉 16dp 让评论区铺满内容区、输入行贴底；imePadding 管键盘。
            .height((viewportH - 16.dp).coerceAtLeast(160.dp))
            // 键盘弹出时由系统在底部让出键盘高度：imePadding 放在 height 之后，
            // 在固定高度内部扣减、把输入行顶到键盘上方。
            .imePadding()
    ) {
        // 内容区（占满除输入框外的空间）
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                // 底部额外留 48dp：键盘弹起时输入框会浮到列表上方
                // （只做图形位移），列表内容要让出空间，最后一条不会被压住。
                contentPadding = PaddingValues(
                    top = 8.dp,
                    bottom = 56.dp,
                    start = 4.dp,
                    end = 4.dp
                ),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // 官方公告：写死、不进评论数据、每个动漫评论区都置顶显示。
                item(key = "announcement") {
                    CommentAnnouncement()
                }
                if (loading && comments.isEmpty()) {
                    item(key = "loading") {
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(
                                // 讨论区加载圈：黑色（原来是主题蓝，用户要求改黑）
                                color = Color(0xFF1C1C1E),
                                strokeWidth = 3.dp,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                } else if (comments.isEmpty()) {
                    item(key = "empty") {
                        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                            AppText(
                                text = "还没有评论，来抢沙发吧～",
                                size = 13f,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    items(comments, key = { it.id }) { c ->
                        CommentItem(c)
                    }
                }
            }
        }

        // 底部输入框（3.5.47）：40dp 高与搜索框一致、5dp 圆角，
        // 原生 BasicTextField 自绘边框（无灰色背景），文字不再被裁切。
        // 整条输入区是纯白背景板（无描边）：输入框和发送图标都坐在白板上，
        // 上下留白一致。输入框本身是浅灰填充的圆角胶囊。
        Row(
            modifier = Modifier
                .fillMaxWidth()
                // 底部避开系统手势横条，再多留 4dp —— 背景板底边比横条略高一点。
                .navigationBarsPadding()
                .padding(bottom = 4.dp)
                .background(Color.White)
                // 上下留白一致：各 12dp；左右各 12dp。
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val fieldInteraction = remember { MutableInteractionSource() }
            // 输入框：浅灰填充的圆角胶囊（无描边），与图二一致。
            val fieldShape = RoundedCornerShape(50)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
                    .clip(fieldShape)
                    .background(TabSelectedGray)
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (text.isEmpty()) {
                    // 占位文字与输入文字统一 lineHeight=Unspecified：
                    // 主题默认行高比 14sp 大得多，BasicTextField 的行盒被撑高后
                    // 文字贴着上边框、下面空一截。去掉继承的行高后文字真正居中。
                    Text(
                        text = "说点什么…",
                        fontSize = 14.sp,
                        lineHeight = TextUnit.Unspecified,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                BasicTextField(
                    value = text,
                    onValueChange = onTextChange,
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    textStyle = TextStyle(
                        fontSize = 14.sp,
                        lineHeight = TextUnit.Unspecified,
                        color = MaterialTheme.colorScheme.onSurface
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.onSurface),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { onSend() }),
                    interactionSource = fieldInteraction
                )
            }
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .pressScaleClickable(onClick = { onSend() }),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.Send,
                    contentDescription = "发送",
                    tint = if (text.isNotBlank() && !posting)
                        Color.Black
                    else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f),
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

// 播放页操作行：收藏 / 下载 / 换源 / 投屏。
// 从 AnimePlayScreen 主体抽出（ART VerifyError 减重，见 [PlayDetailBlock] 注释）。
@Composable
private fun PlayActionsRow(
    followed: Boolean,
    memberActive: Boolean,
    isCasting: Boolean,
    onToggleFavorite: () -> Unit,
    onDownload: () -> Unit,
    onChangeSource: () -> Unit,
    onCast: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // 收藏（文字固定「收藏」；已收藏用轻提示告知，不改成「已收藏」）
        PlayRowButton(
            text = "收藏",
            modifier = Modifier.weight(1f),
            onClick = onToggleFavorite
        ) {
            Icon(
                imageVector = if (followed) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                contentDescription = null,
                tint = Color(0xFF1C1C1E),
                modifier = Modifier.size(24.dp)
            )
        }
        // 下载
        PlayRowButton(
            text = "下载",
            modifier = Modifier.weight(1f),
            onClick = onDownload
        ) {
            // 黑色实心文件夹 + 中间白色向下箭头（自绘，与设计图一致）
            Canvas(modifier = Modifier.size(24.dp)) {
                val ink = Color(0xFF1C1C1E)
                val white = Color.White
                val s = size.width / 24f

                // 文件夹外形（实心圆角，带顶部小耳）
                val folder = Path().apply {
                    moveTo(10f * s, 4.5f * s)
                    lineTo(4.5f * s, 4.5f * s)
                    cubicTo(3.4f * s, 4.5f * s, 2.5f * s, 5.4f * s, 2.5f * s, 6.5f * s)
                    lineTo(2.5f * s, 17.5f * s)
                    cubicTo(2.5f * s, 18.6f * s, 3.4f * s, 19.5f * s, 4.5f * s, 19.5f * s)
                    lineTo(19.5f * s, 19.5f * s)
                    cubicTo(20.6f * s, 19.5f * s, 21.5f * s, 18.6f * s, 21.5f * s, 17.5f * s)
                    lineTo(21.5f * s, 8.5f * s)
                    cubicTo(21.5f * s, 7.4f * s, 20.6f * s, 6.5f * s, 19.5f * s, 6.5f * s)
                    lineTo(12f * s, 6.5f * s)
                    close()
                }
                drawPath(folder, ink)

                // 中间白色向下箭头：竖杆 + V 形箭头头
                val cx = 12f * s
                val sw = 2.1f * s
                val stemTop = 9.3f * s
                val stemBottom = 15.7f * s
                val headHalf = 2.7f * s
                drawLine(white, Offset(cx, stemTop), Offset(cx, stemBottom), strokeWidth = sw, cap = StrokeCap.Round)
                drawLine(white, Offset(cx - headHalf, stemBottom - headHalf), Offset(cx, stemBottom), strokeWidth = sw, cap = StrokeCap.Round)
                drawLine(white, Offset(cx, stemBottom), Offset(cx + headHalf, stemBottom - headHalf), strokeWidth = sw, cap = StrokeCap.Round)
            }
        }
        // 换源（自绘交换箭头 + 换源）
        PlayRowButton(
            text = "换源",
            modifier = Modifier.weight(1f),
            onClick = onChangeSource
        ) {
            // 换源图标：矢量路径手绘（两个圆角方框 + 右上/左下折线）。
            // 与设计图结构一致：左上框、右下框，右上「一横一竖」、左下「一竖一横」。
            // 折线两端与方框不连接，均留出一条缝，形成断开的循环感。
            // 24x24 正方形画布，圆头圆角、线条加粗，锐利不糊、尺寸与收藏/下载/投屏一致。
            Canvas(modifier = Modifier.size(24.dp)) {
                val s = size.width / 24f
                val ink = Color(0xFF1C1C1E)
                val sw = 2.0f * s
                val st = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)

                // 左上圆角方框
                drawRoundRect(
                    topLeft = Offset(2.6f * s, 2.6f * s),
                    size = Size(10.6f * s, 7.2f * s),
                    cornerRadius = CornerRadius(1.2f * s),
                    color = ink, style = st
                )
                // 右下圆角方框
                drawRoundRect(
                    topLeft = Offset(10.8f * s, 14.2f * s),
                    size = Size(10.6f * s, 7.2f * s),
                    cornerRadius = CornerRadius(1.2f * s),
                    color = ink, style = st
                )
                // 右上折线：横 → 竖，两端与方框断开留缝
                drawPath(Path().apply {
                    moveTo(16.0f * s, 6.2f * s)
                    lineTo(19.0f * s, 6.2f * s)
                    lineTo(19.0f * s, 11.4f * s)
                }, ink, style = st)
                // 左下折线：竖 → 横，两端与方框断开留缝
                drawPath(Path().apply {
                    moveTo(6.2f * s, 12.6f * s)
                    lineTo(6.2f * s, 17.8f * s)
                    lineTo(8.0f * s, 17.8f * s)
                }, ink, style = st)
            }
        }
        // 投屏
        PlayRowButton(
            text = "投屏",
            modifier = Modifier.weight(1f),
            onClick = onCast
        ) {
            Icon(
                imageVector = if (isCasting) Icons.Rounded.CastConnected else Icons.Rounded.Cast,
                contentDescription = null,
                tint = Color(0xFF1C1C1E),
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

// 横向滚动选集行 + 自动滚到选中集。
// 从 AnimePlayScreen 主体抽出（ART VerifyError 减重，见 [PlayDetailBlock] 注释）。
@Composable
private fun EpisodeScrollRow(
    episodes: List<com.duck.acg.data.kazumi.PlayEpisode>,
    selectedUrl: String?,
    onSelect: (com.duck.acg.data.kazumi.PlayEpisode) -> Unit
) {
    val epListScroll = rememberScrollState()
    // 选集横排始终从「列表第一项」开始显示，不再跟着选中项滚动定位：
    //   正序 → 第一项是第一集，从左往右 1 2 3…
    //   倒序 → 第一项是最后一集，从左往右 168 167 166…
    // 传入的 episodes 已按当前排序排好，滚到 0 即落到对应端点。
    // 用户要求：不管当前选中/播放的是第几集，都从这个端点开始显示。
    LaunchedEffect(episodes) {
        // 等一帧让 Row 完成布局（首帧 maxValue 还是 0）
        withFrameNanos { }
        runCatching { epListScroll.animateScrollTo(0) }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(epListScroll),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        episodes.forEach { ep ->
            EpisodeChip(
                text = formatEpisodeName(ep.name),
                selected = ep.url == selectedUrl,
                // 标准大小：统一宽度，数字居中（不再自适应变太窄）
                modifier = Modifier.width(52.dp),
                onClick = { onSelect(ep) }
            )
        }
    }
}

// 跳过片头片尾开关的响应式读取（独立函数给主方法减寄存器压力）。
// 返回 State 而不是用 `by` 委托，调用处用 .value 读。
@Composable
private fun rememberSkipEnabled(context: android.content.Context): androidx.compose.runtime.State<Boolean> {
    val skipInitial = remember { PlaybackSettingsStore.current(context).skipIntroOutro }
    val skipFlow = remember {
        runCatching {
            PlaybackSettingsStore.observe(context.applicationContext).map { it.skipIntroOutro }
        }.getOrDefault(kotlinx.coroutines.flow.flowOf(skipInitial))
    }
    return skipFlow.collectAsStateWithLifecycle(initialValue = skipInitial)
}

// 「详情」页签的内容块：左侧封面 + 右侧名称/元数据。
//
// 从 AnimePlayScreen 主体抽出来：那个组合函数是全 App 最大的方法体，
// 曾因体量过大触发 ART 校验器 VerifyError（类加载即闪退、点封面进不去
// 播放页）。把大块 UI 拆成独立函数给方法体减重，视觉与行为保持不变。
@Composable
private fun PlayDetailBlock(
    cover: String,
    title: String,
    metaHot: String,
    metaYear: String,
    metaGenre: String,
    metaArea: String
) {
    // 详情块：左侧封面，右侧顶部名称 + 下方元数据
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (cover.isNotBlank()) {
            com.duck.acg.ui.SkeletonCoverImage(
                model = cover,
                contentDescription = title,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier
                    .width(detailCoverWidth())
                    .aspectRatio(0.72f)
                    .clip(RoundedCornerShape(8.dp)),
                corner = 8.dp
            )
        } else {
            Box(
                modifier = Modifier
                    .width(detailCoverWidth())
                    .aspectRatio(0.72f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
            )
        }
        Column(modifier = Modifier.fillMaxWidth()) {
            AppText(
                text = title,
                size = 16f,
                weight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(10.dp))
            // 元数据：仿参考样式用「·」点号分隔，不写「年份/地区」等标签字
            // 热度取「元数据」与「目录带入」中数值更大的那个：
            // 防止加载成功后拿到的几百（播放次数）盖掉初始的几万真实热度，
            // 造成「几万跳几百」的跳动。
            val hotValue = pickHot(metaHot, AnimePlaySession.hot)
            val yearValue = if (metaYear.isBlank()) AnimePlaySession.year else metaYear
            // 题材清洗：去掉「动漫 / 国产动漫」这类泛化标签，只留玄幻/热血/武侠…
            val genreValue = cleanGenreTags(
                if (metaGenre.isBlank()) AnimePlaySession.genre else metaGenre
            )
            // 地区用真实值；接口没给就不显示（不再硬编码「中国大陆」）
            val rawArea = if (metaArea.isBlank()) AnimePlaySession.area else metaArea
            // 源站常写简写「大陆」，统一成「中国大陆」
            val areaValue = if (rawArea == "大陆") "中国大陆" else rawArea
            val line1 = listOf(hotValue, areaValue, yearValue).filter { it.isNotBlank() }
            if (line1.isEmpty() && genreValue.isBlank()) {
                AppText(
                    text = "暂无更多信息",
                    size = 13f,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                if (line1.isNotEmpty()) {
                    // 第一行：🔥 热度 · 地区 · 年份（热度红色，其余灰色）
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (hotValue.isNotBlank()) {
                            FireIcon(size = 13.dp, color = Color(0xFFFF4D4F))
                            Spacer(Modifier.width(4.dp))
                            AppText(
                                text = formatHotValue(hotValue),
                                size = 13f,
                                weight = FontWeight.SemiBold,
                                color = Color(0xFFFF4D4F)
                            )
                        }
                        // 分隔符只在「前面已有内容」时才加，
                        // 否则热度为空时行首会多出一个孤零零的「·」
                        listOf(areaValue, yearValue).filter { it.isNotBlank() }
                            .forEachIndexed { i, seg ->
                                if (hotValue.isNotBlank() || i > 0) {
                                    AppText(
                                        text = "  ·  ",
                                        size = 13f,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                AppText(
                                    text = seg,
                                    size = 13f,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                    }
                }
                if (genreValue.isNotBlank()) {
                    if (line1.isNotEmpty()) Spacer(Modifier.height(6.dp))
                    // 第二行：类型（如 搞笑,战斗）
                    AppText(
                        text = genreValue,
                        size = 13f,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
internal fun PlayerSeekBar(
    fraction: Float,
    bufferedFraction: Float,
    onSeekPreview: (Float) -> Unit,
    onSeek: (Float) -> Unit,
    modifier: Modifier = Modifier,
    // 按下瞬间回调（离线播放器用它暂停控制层自动隐藏）。
    onScrubStart: () -> Unit = {}
) {
    var dragFraction by remember { mutableStateOf<Float?>(null) }
    var trackWidthPx by remember { mutableFloatStateOf(1f) }
    val shown = (dragFraction ?: fraction).coerceIn(0f, 1f)

    Box(
        modifier = modifier
            .height(26.dp)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val w = size.width.toFloat().coerceAtLeast(1f)
                    val start = (down.position.x / w).coerceIn(0f, 1f)
                    dragFraction = start
                    onScrubStart()
                    onSeekPreview(start)
                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.firstOrNull { it.pressed } ?: break
                        val f = (pressed.position.x / w).coerceIn(0f, 1f)
                        if (f != dragFraction) {
                            dragFraction = f
                            onSeekPreview(f)   // 实时跟手
                        }
                    }
                    val final = dragFraction
                    dragFraction = null
                    if (final != null) {
                        onSeek(final)
                        trackWidthPx = w
                    }
                }
            },
        contentAlignment = Alignment.CenterStart
    ) {
        // 用一张 Canvas 同层绘制「轨道 + 已播放」，保证白色严格包在灰色轨道内：
        // - 轨道：整条圆角胶囊（半径 = 条高/2）
        // - 已播放：从「正圆点」起步（最小宽度 = 条高，直径=条高），进度增大后
        //   拉长为胶囊；往左滑到 0 也保持圆点、不会变空。统一半径 rounding，
        //   杜绝「竖线 / 探出轨道」。
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .onSizeChanged { trackWidthPx = it.width.toFloat().coerceAtLeast(1f) }
        ) {
            val h = size.height
            val w = size.width
            // 轨道：端点半径 = h/2 的胶囊
            drawRoundRect(
                color = Color.White.copy(alpha = 0.24f),
                size = Size(w, h),
                cornerRadius = CornerRadius(h / 2f, h / 2f)
            )
            // 已播放：宽度最小钳到条高 → 起点是正圆点；进度增大拉长为胶囊；
            // 往左拖到 0 仍是正圆点不消失。右端不超过轨道宽度。
            val fillW = (w * shown).coerceAtLeast(h).coerceAtMost(w)
            drawRoundRect(
                color = Color.White,
                size = Size(fillW, h),
                cornerRadius = CornerRadius(h / 2f, h / 2f)
            )
        }
    }
}

// 底部抽屉遮罩：与所有弹窗统一的浅黑半透明（DialogScrimAlpha）。
// 单独一层淡入淡出——不能塞进抽屉的 AnimatedVisibility 里，否则会跟着面板一起上滑。
@Composable
private fun SourceDrawerScrim(visible: Boolean, onClick: () -> Unit) {
    val alpha by animateFloatAsState(
        targetValue = if (visible) DialogScrimAlpha else 0f,
        animationSpec = tween(if (visible) 280 else 320),
        label = "drawerScrim"
    )
    if (alpha > 0.001f) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = alpha))
                // 无涟漪：点遮罩关闭不出现灰色按压水波纹
                .clickable(
                    indication = null,
                    interactionSource = remember { MutableInteractionSource() }
                ) { onClick() }
        )
    }
}


