package com.duck.acg.player

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.media3.exoplayer.ExoPlayer
import com.duck.acg.data.AppSettings
import com.duck.acg.data.AppRepository
import com.duck.acg.data.PlaybackRecord
import com.duck.acg.data.PlaybackStore
import com.duck.acg.data.PlaybackSettingsStore
import com.duck.acg.ui.theme.ResourceHubTheme
import kotlinx.coroutines.launch

// 内置播放器（独立 Activity）。
//
// 为什么不做成 Compose 页面塞进 AppNavController：
// 1. 播放页需要横屏全屏，主界面的四套主题 + 底部导航 + 弹窗玻璃采样在横屏下全是负担；
// 2. Activity 可以声明 configChanges，旋转时不重建，ExoPlayer 实例得以保留，
// 从竖屏切横屏不会重新缓冲（用 Compose 页面会走 Activity 重建 → 重新 prepare）。
// 3. 播放器天然是"一次性、可被系统随时回收"的界面，独立 Activity 的返回栈语义更自然。
//
// 注意：本 Activity 不做后台播放。理由是本 App 的定位是"下载器顺带能看"，
// 后台播放要配 MediaSession + 前台服务 + 音频焦点的完整链路，投入产出比低。
// 一旦 App 退到后台，ExoPlayer 会在 onStop 释放，音频随之停止。
//
// 两种入口：
// - [start]：本地文件（绝对路径 / content://），历史行为不变；
// - [startOnline]：网络直链（嗅探面板「在线观看」/「连播所选」），带防盗链请求头
// （Referer / Cookie / UA），支持多集 playlist 连播。
class PlayerActivity : ComponentActivity() {

    companion object {
        private const val EXTRA_PATH = "extra_path"
        private const val EXTRA_TITLE = "extra_title"

        // 在线播放：地址列表 + 标题列表 + 起始集下标 + 请求头（防盗链）。
        private const val EXTRA_URLS = "extra_urls"
        private const val EXTRA_TITLES = "extra_titles"
        private const val EXTRA_INDEX = "extra_index"
        private const val EXTRA_HEADERS = "extra_headers"
        private const val EXTRA_LANDSCAPE = "extra_landscape"

        // 启动播放器（本地文件）。
        //
        // @param path  本地文件绝对路径或 content:// uri 字符串
        // @param title 展示用标题，一般传文件名
        // @param landscape 是否以横屏启动（下载管理点播放固定传 true：
        // 用户要求「在下载管理点播放就横屏」）
        fun start(context: Context, path: String, title: String, landscape: Boolean = true) {
            val intent = Intent(context, PlayerActivity::class.java).apply {
                putExtra(EXTRA_PATH, path)
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_LANDSCAPE, landscape)
            }
            context.startActivity(intent)
        }

        // 启动播放器（在线直链 / 多集连播）。
        //
        // @param urls    各集直链（m3u8 / mp4），顺序即播放顺序
        // @param titles  各集展示标题（与 [urls] 等长）
        // @param index   从第几集开始播
        // @param headers 请求头（Referer / Cookie / User-Agent，取自嗅探时的页面上下文，
        // 用于过防盗链；多集来自同一站点，取首条的全局应用即可）
        fun startOnline(
            context: Context,
            urls: List<String>,
            titles: List<String>,
            index: Int = 0,
            headers: Map<String, String> = emptyMap()
        ) {
            if (urls.isEmpty()) return
            val intent = Intent(context, PlayerActivity::class.java).apply {
                putStringArrayListExtra(EXTRA_URLS, ArrayList(urls))
                putStringArrayListExtra(EXTRA_TITLES, ArrayList(titles))
                putExtra(EXTRA_INDEX, index)
                putExtra(EXTRA_HEADERS, Bundle().apply { headers.forEach { (k, v) -> putString(k, v) } })
            }
            context.startActivity(intent)
        }
    }

    // 当前播放位置的读取器。
    //
    // 用途：Activity 退到后台（onStop）时兜底落一次播放进度。
    // PlayerScreen 每次重组会更新这个 lambda 让它指向活的 player 实例；
    // 页面销毁后置为 null，onStop 自然跳过。
    //
    // 返回值带「当前条目的 path/title」：连播时切集后进度要落到新条目的键上，
    // 而不是一直写到第一条的键里。
    private var positionProvider: (() -> Triple<String, String, Pair<Long, Long>>?)? = null

    // 当前播放器实例：画中画 / 媒体通知期间登记到 [PlaybackHub]。
    private var hubPlayer: ExoPlayer? = null

    // 起始条目：进度恢复/展示标题都以它初始化。
    private lateinit var mediaPath: String
    private lateinit var mediaTitle: String

    // 在线模式参数（本地模式为 null）。
    private var onlineUrls: List<String>? = null
    private var onlineTitles: List<String>? = null
    private var onlineIndex: Int = 0
    private var onlineHeaders: Map<String, String> = emptyMap()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.setBackgroundDrawableResource(android.R.color.black)
        CrashLogger.install(applicationContext)

        // 下载管理点播放：直接以横屏启动（用户要求）。
        // 之后用户仍可用播放器里的全屏/退出按钮在横竖屏之间切换。
        if (intent.getBooleanExtra(EXTRA_LANDSCAPE, false)) {
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        }

        onlineUrls = intent.getStringArrayListExtra(EXTRA_URLS)
        onlineTitles = intent.getStringArrayListExtra(EXTRA_TITLES)
        onlineIndex = intent.getIntExtra(EXTRA_INDEX, 0)
        onlineHeaders = intent.getBundleExtra(EXTRA_HEADERS)
            ?.let { bundle -> bundle.keySet().mapNotNull { k -> bundle.getString(k)?.let { k to it } }.toMap() }
            ?: emptyMap()

        mediaPath = onlineUrls?.getOrNull(onlineIndex)
            ?: intent.getStringExtra(EXTRA_PATH).orEmpty()
        mediaTitle = onlineTitles?.getOrNull(onlineIndex)?.takeIf { it.isNotBlank() }
            ?: intent.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank {
                Uri.parse(mediaPath).lastPathSegment ?: "未知文件"
            }
        val path = mediaPath
        val title = mediaTitle
        val urls = onlineUrls
        val titles = onlineTitles

        // 主题/字号沿用主界面的设置，避免播放页与 App 其它部分割裂
        val repo = AppRepository(applicationContext)
        setContent {
            val settings by repo.settings.collectAsState(initial = AppSettings())

            // 读到播放记录后再建播放器：避免"先从头播、再跳转"造成的一闪
            var resumeRecord by remember { mutableStateOf<PlaybackRecord?>(null) }
            var recordLoaded by remember { mutableStateOf(false) }
            LaunchedEffect(path) {
                resumeRecord = PlaybackStore.recordOf(applicationContext, path)
                recordLoaded = true
            }

            ResourceHubTheme(
                themeStyle = settings.theme,
                fontSize = settings.fontSize,
                dialogBlur = settings.dialogBlur,
                dialogStyle = settings.dialogStyle,
                accentColor = settings.accentColor,
                // 导航栏样式（播放器内播放列表弹窗同样跟随）
                navStyle = settings.navStyle
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black)
                ) {
                    if (recordLoaded) {
                        PlayerScreen(
                            path = path,
                            title = title,
                            resumeRecord = resumeRecord,
                            headers = onlineHeaders,
                            playlistUrls = urls,
                            playlistTitles = titles,
                            startIndex = onlineIndex,
                            onBack = { finish() },
                            onPlayerReady = { provider -> positionProvider = provider },
                            onPlayerInstance = { player ->
                                hubPlayer = player
                                PlaybackHub.init(applicationContext)
                                PlaybackHub.attach(player, mediaTitle)
                            }
                        )
                    }
                }
            }
        }
    }

    // 用户按 Home / 切出 App 且正在播放时自动进入小窗；
    // 没在播（暂停 / 缓冲完 / 播完）就什么都不做，保持原有的返回行为。
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        // 只有用户在设置里开了「自动进入画动画」才进小窗；默认关闭时保持原状。
        if (PlaybackSettingsStore.current(this).autoPip) {
            PlaybackHub.enterPip(this)
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        PlaybackHub.pipMode.value = isInPictureInPictureMode
    }

    // 退到后台时落一次进度。
    //
    // 为什么放在 onStop 而不是 onDestroy：Android 不保证 onDestroy 一定被调用
    // （进程可能被直接杀掉），但 onStop 在前台→后台的转换中一定会走。
    // 这样用户切出去看个消息再回来、或从最近任务划掉，进度都保得住。
    override fun onStop() {
        super.onStop()
        val provider = positionProvider ?: return
        val triple = provider() ?: return
        val (p, t, pair) = triple
        val (pos, dur) = pair
        val finalPos = if (dur > 0 && pos > dur - 10_000L) 0L else pos
        val app = applicationContext
        PlayerActivityHolder.scope.launch {
            runCatching { PlaybackStore.save(app, p, t, finalPos, dur) }
        }
    }

    override fun onDestroy() {
        positionProvider = null
        // 播放器随 Compose 页面一起释放；这里同步撤销媒体通知与 MediaSession
        hubPlayer?.let { PlaybackHub.detach(it) }
        hubPlayer = null
        super.onDestroy()
    }
}
