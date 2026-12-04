package com.duck.acg.player

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Rational
import androidx.compose.runtime.mutableStateOf
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.duck.acg.MainActivity

// 全局「当前正在播放的视频」登记处。
//
// 两个职责：
// 1. 画中画：把当前播放的 ExoPlayer 暴露给 Activity，用户按 Home / 切出 App 时
// 由 MainActivity / PlayerActivity 的 onUserLeaveHint 调 [enterPip] 进小窗；
// 是 Compose 可观察状态，AnimePlayScreen 据此只渲染视频画面。
// 2. 媒体通知：以系统 [MediaSession] 标准通道发布播放状态，通知中心（含
// ColorOS / 一加「流体云 - 媒体」卡片）可显示剧名与播放/暂停控制。
// 说明：ColorOS/一加会把有效的媒体会话显示在流体云「媒体」卡片中；
// 完整胶囊形态需 OPPO 泛在服务 SDK，这里走系统媒体会话标准通道。
//
// 本任务不做前台服务、不做后台播放：媒体通知只在播放页/小窗存活期间显示，
// 时立即取消通知并释放 MediaSession。
object PlaybackHub {

    data class Snapshot(val player: ExoPlayer?, val title: String)

    private const val CHANNEL_ID = "playback"
    private const val CHANNEL_NAME = "播放控制"
    const val NOTIFICATION_ID = 0x0D0C

    // PlaybackActionReceiver 收到的「播放/暂停」动作。
    const val ACTION_TOGGLE = "com.duck.acg.player.TOGGLE"

    private val mainHandler = Handler(Looper.getMainLooper())

    private var appContext: Context? = null
    private var mediaSession: MediaSession? = null
    private var currentPlayer: ExoPlayer? = null
    private var currentTitle: String = ""
    private var currentCoverUrl: String = ""

    // 媒体卡片左侧封面：从剧集封面 URL 下载；失败/为空时退回 App 图标。
    private var artBitmap: Bitmap? = null
    private var artFetchedFor: String = ""
    private val artExecutor = java.util.concurrent.Executors.newSingleThreadExecutor()

    // 上次推给系统的媒体元数据指纹。
    //
    // 之前 ticker 每秒都 setMetadata + putBitmap，
    // 封面原图动辄 1~3MB，连着三个 KEY 就是 3~9MB 的 binder 事务，
    // 每秒一次会把 binder 打爆（表现为播着播着直接闪退）。
    // 现在：封面先缩到 256px，元数据只在「标题/时长/封面」变化时才重推，
    // 每秒只推体积很小的播放进度。
    private var lastMetaKey: String = ""

    // 通知去重/节流用：上次通知的内容指纹与时间。
    private var lastNotifyKey: String = ""
    private var lastNotifyAt: Long = 0L

    // Compose 侧观察：true = 当前处于系统画中画小窗。
    val pipMode = mutableStateOf(false)

    // 只读快照，供宿主判断「这个 player 是不是当前挂着的那个」。
    val snapshot: Snapshot
        get() = Snapshot(currentPlayer, currentTitle)

    // 进程启动时注入 Application Context（MediaSession / Notification 需要）。
    fun init(context: Context) {
        appContext = context.applicationContext
    }

    // 当前是否有正在播放的视频（暂停 / 空闲 / 播完都不算）。
    val isPlaying: Boolean
        get() {
            val player = currentPlayer ?: return false
            return player.isPlaying &&
                player.playbackState != Player.STATE_IDLE &&
                player.playbackState != Player.STATE_ENDED
        }

    // 登记当前播放器。同一实例重复调用只刷新标题，不重复挂监听。
    fun attach(player: ExoPlayer, title: String, coverUrl: String = "") {
        if (currentPlayer === player) {
            currentTitle = title
            setCover(coverUrl)
            refreshNotification()
            return
        }
        currentPlayer?.let { runCatching { it.removeListener(playerListener) } }
        currentPlayer = player
        currentTitle = title
        setCover(coverUrl)
        player.addListener(playerListener)
        ensureSession()
        refreshNotification()
        // 保活服务延后到「真的开始播放」时再拉起：
        // 打开播放页就起前台服务会多一次通知构建 + 服务启动，
        // 起播瞬间的额外开销对弱机很明显。暂停/未出画面时不需要保活。
        // 先推一次（暂停态也要让系统知道总时长），播放中由 ticker 每秒续推
        startTicker()
    }

    // 供 [PlaybackKeepAliveService] 取常驻通知（同一个 ID，Hub 刷新即更新前台通知）。
    fun foregroundNotification(): Notification? = runCatching { buildNotification() }.getOrNull()

    // 前台服务兜底通知。
    //
    // API 33+ 没授予通知权限时 [buildNotification] 会返回 null，但
    // startForegroundService 之后必须尽快 startForeground，否则系统抛
    // ForegroundServiceDidNotStartInTimeException 直接闪退。这里给一个
    // 极简通知占位（用户看不到也不影响服务的存活资格）。
    fun foregroundStubNotification(): Notification? {
        val ctx = appContext ?: return null
        ensureChannel(ctx)
        return runCatching {
            Notification.Builder(ctx, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_media_play)
                .setContentTitle("正在播放")
                .setOngoing(true)
                .build()
        }.getOrNull()
    }

    // 拉起前台保活服务：锁屏/后台不被回收。必须在前台时调用（页面里 attach 即满足）。
    private fun startKeepAlive() {
        val ctx = appContext ?: return
        runCatching {
            val intent = Intent(ctx, PlaybackKeepAliveService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ctx.startForegroundService(intent)
            } else {
                ctx.startService(intent)
            }
        }
    }

    private fun stopKeepAlive() {
        val ctx = appContext ?: return
        runCatching { ctx.stopService(Intent(ctx, PlaybackKeepAliveService::class.java)) }
    }

    // 只清空「就是当前记录」的播放器，避免旧实例销毁时误清新实例。
    fun detach(player: ExoPlayer) {
        if (currentPlayer !== player) return
        runCatching { player.removeListener(playerListener) }
        currentPlayer = null
        currentTitle = ""
        currentCoverUrl = ""
        artFetchedFor = ""
        mainHandler.removeCallbacks(ticker)
        stopKeepAlive()
        cancelNotification()
        releaseSession()
    }

    fun updateTitle(title: String, coverUrl: String = currentCoverUrl) {
        currentTitle = title
        setCover(coverUrl)
        refreshNotification()
    }

    // 记录封面地址；换了剧才重新下载，避免每秒刷新都触发网络请求。
    private fun setCover(url: String) {
        if (url == currentCoverUrl && artBitmap != null) return
        currentCoverUrl = url
        if (url.isBlank()) {
            artBitmap = appIconBitmap()
            artFetchedFor = ""
            return
        }
        if (artFetchedFor == url && artBitmap != null) return
        ensureArt(url)
    }

    // 后台下载封面为 Bitmap（媒体卡片 / 通知 largeIcon 都吃 Bitmap）。
    private fun ensureArt(url: String) {
        artExecutor.execute {
            val bmp = runCatching {
                val conn = (java.net.URL(url).openConnection() as java.net.HttpURLConnection).apply {
                    connectTimeout = 8_000
                    readTimeout = 8_000
                    setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android)")
                }
                val bytes = conn.inputStream.use { it.readBytes() }
                // 先量尺寸再按 256px 采样解码：直接 decodeStream 解一张
                // 大图（几千像素的横版海报）会一次性吃掉几十上百 MB，
                // 后台线程 OOM 会直接把整个进程带崩，表现为「进播放页就闪退」。
                decodeArtSafely(bytes)
            }.getOrNull()
            mainHandler.post {
                if (currentCoverUrl != url) return@post
                artBitmap = bmp?.let { scaleArt(it) } ?: appIconBitmap()
                artFetchedFor = url
                lastMetaKey = ""   // 封面变了，强制重推一次元数据
                pushSessionState()
                refreshNotification()
            }
        }
    }

    // 按 256px 目标采样解码，避免大图 OOM。
    private fun decodeArtSafely(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        val longSide = maxOf(bounds.outWidth, bounds.outHeight)
        while (longSide / sample > 256) sample *= 2
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        return runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts) }.getOrNull()
    }

    // 媒体卡片/通知只需要缩略图，256px 足够；原图直传会超出 binder 限制导致闪退。
    private fun scaleArt(src: Bitmap): Bitmap {
        val max = 256
        val longSide = maxOf(src.width, src.height)
        if (longSide <= max) return src
        val scale = max.toFloat() / longSide
        val w = (src.width * scale).toInt().coerceAtLeast(1)
        val h = (src.height * scale).toInt().coerceAtLeast(1)
        return runCatching { Bitmap.createScaledBitmap(src, w, h, true) }.getOrDefault(src)
    }

    // App 图标位图：拿不到剧集封面时的兜底（避免卡片左侧是音符占位）。
    private fun appIconBitmap(): Bitmap? {
        val ctx = appContext ?: return null
        val raw = runCatching {
            val d = ctx.packageManager.getApplicationIcon(ctx.packageName)
            if (d is BitmapDrawable) {
                d.bitmap
            } else {
                val w = d.intrinsicWidth.coerceAtLeast(192)
                val h = d.intrinsicHeight.coerceAtLeast(192)
                Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { bmp ->
                    val canvas = Canvas(bmp)
                    d.setBounds(0, 0, w, h)
                    d.draw(canvas)
                }
            }
        }.getOrNull()
        return raw?.let { scaleArt(it) }
    }

    // 通知栏按钮走这里（同进程直接控制 ExoPlayer）。
    fun togglePlayPause() {
        // ExoPlayer 只能在创建它的线程（主线程）上调用，广播/会话回调都先切回主线程
        mainHandler.post {
            val player = currentPlayer ?: return@post
            runCatching { if (player.isPlaying) player.pause() else player.play() }
            refreshNotification()
        }
    }

    // 尝试进入系统画中画。只有真正在播放时才进，避免在详情页停着也弹小窗。
    // 返回是否成功调用系统 API（已在小窗 / 设备不支持时为 false）。
    fun enterPip(activity: Activity): Boolean {
        if (!isPlaying) return false
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                activity.enterPictureInPictureMode(
                    PictureInPictureParams.Builder()
                        .setAspectRatio(Rational(16, 9))
                        .build()
                )
            } else {
                false
            }
        }.getOrDefault(false)
    }

    // ---------------------------------------------------------------- 通知 / 会话

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) {
                startTicker()
                // 真正开始播放才拉起保活服务（见 attach 注释）
                startKeepAlive()
            } else {
                mainHandler.removeCallbacks(ticker)
            }
            refreshNotification()
            pushSessionState()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            refreshNotification()
            pushSessionState()
            if (playbackState == Player.STATE_READY) startTicker()
        }
    }

    // 每秒推一次播放进度。
    //
    // 流体云/媒体卡片上的「当前时间 / 总时长 / 进度条」全靠
    // [MediaSession.setPlaybackState] + [MediaMetadata.METADATA_KEY_DURATION]：
    // 只设一次的话系统不知道总时长，两端就显示 `--:--`。
    private val ticker = object : Runnable {
        override fun run() {
            if (currentPlayer == null) return
            pushSessionState()
            if (currentPlayer?.isPlaying == true) mainHandler.postDelayed(this, 1_000)
        }
    }

    private fun startTicker() {
        mainHandler.removeCallbacks(ticker)
        mainHandler.post(ticker)
    }

    private fun ensureSession() {
        val context = appContext ?: return
        if (mediaSession != null) return
        val session = MediaSession(context, "DuckPlayback")
        session.setCallback(object : MediaSession.Callback() {
            // 系统/耳机/锁屏回调可能来自 binder 线程，ExoPlayer 必须回主线程操作
            override fun onPlay() {
                mainHandler.post {
                    runCatching { currentPlayer?.play() }
                    refreshNotification()
                }
            }

            override fun onPause() {
                mainHandler.post {
                    runCatching { currentPlayer?.pause() }
                    refreshNotification()
                }
            }

            override fun onSeekTo(pos: Long) {
                mainHandler.post {
                    runCatching { currentPlayer?.seekTo(pos) }
                    refreshNotification()
                }
            }
        })
        session.setSessionActivity(mainActivityIntent(context))
        // 让系统/ROM 把音量键、锁屏、耳机按键都路由到本会话
        @Suppress("DEPRECATION")
        session.setFlags(
            MediaSession.FLAG_HANDLES_MEDIA_BUTTONS or
                MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS
        )
        session.isActive = true
        mediaSession = session
    }

    private fun releaseSession() {
        runCatching {
            mediaSession?.isActive = false
            mediaSession?.release()
        }
        mediaSession = null
    }

    private fun mainActivityIntent(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun pushSessionState() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { pushSessionState() }
            return
        }
        val session = mediaSession ?: return
        val player = currentPlayer
        val state = when {
            player == null -> PlaybackState.STATE_STOPPED
            runCatching { player.isPlaying }.getOrDefault(false) -> PlaybackState.STATE_PLAYING
            else -> PlaybackState.STATE_PAUSED
        }
        val position = runCatching { player?.currentPosition ?: 0L }.getOrDefault(0L)
        val duration = runCatching { player?.duration ?: 0L }.getOrDefault(0L)
            .takeIf { it > 0L } ?: 0L
        val speed = if (state == PlaybackState.STATE_PLAYING) 1f else 0f
        runCatching {
            session.setPlaybackState(
                PlaybackState.Builder()
                    .setActions(
                        PlaybackState.ACTION_PLAY or
                            PlaybackState.ACTION_PAUSE or
                            PlaybackState.ACTION_PLAY_PAUSE or
                            PlaybackState.ACTION_SEEK_TO
                    )
                    // 带 elapsedRealtime：播放中系统按速度自己推进进度条，
                    // 配合每秒 ticker，流体云的时间/进度条才不是 `--:--`。
                    .setState(state, position, speed, SystemClock.elapsedRealtime())
                    .build()
            )
            // 元数据（标题/时长/封面）体积大，只在变化时推；每秒只推上面的进度
            val metaKey = "$currentTitle|$duration|${artBitmap?.let { System.identityHashCode(it) } ?: 0}"
            if (metaKey != lastMetaKey) {
                lastMetaKey = metaKey
                val meta = MediaMetadata.Builder()
                    .putString(MediaMetadata.METADATA_KEY_TITLE, currentTitle)
                    .putString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE, currentTitle)
                    .putString(MediaMetadata.METADATA_KEY_ARTIST, "duck360")
                    .putLong(MediaMetadata.METADATA_KEY_DURATION, duration)
                artBitmap?.let { bmp ->
                    // 只塞两个最常用字段：每多塞一个 KEY，binder 事务就多一份像素，
                    // 三个 KEY 叠起来容易超限（闪退根因之一）。
                    meta.putBitmap(MediaMetadata.METADATA_KEY_ART, bmp)
                    meta.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, bmp)
                }
                session.setMetadata(meta.build())
            }
        }
    }

    private fun refreshNotification() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { refreshNotification() }
            return
        }
        // 通知/会话属于「锦上添花」，任何异常都不能把播放页带崩
        runCatching {
            val player = currentPlayer
            // 播放器空闲/播完：没有可展示的内容，直接撤掉通知
            if (player == null ||
                player.playbackState == Player.STATE_IDLE ||
                player.playbackState == Player.STATE_ENDED
            ) {
                stopKeepAlive()
                cancelNotification()
                return
            }
            pushSessionState()
            // 通知去重 + 节流：HLS 播放时状态会在 BUFFERING/READY 之间
            // 反复跳，每次都重建通知（带封面 Bitmap）会让主线程和系统 UI 一起抖，
            // 观感就是「越更新越卡」。同状态 1.5 秒内只发一次。
            val key = "$currentTitle|${player.isPlaying}|${player.playbackState}"
            val now = SystemClock.elapsedRealtime()
            if (key == lastNotifyKey && now - lastNotifyAt < 1_500L) return
            lastNotifyKey = key
            lastNotifyAt = now
            val notification = buildNotification() ?: return
            val context = appContext ?: return
            notificationManager(context)?.notify(NOTIFICATION_ID, notification)
        }
    }

    private fun buildNotification(): Notification? {
        val context = appContext ?: return null
        val session = mediaSession ?: return null
        // API 33+ 没给通知权限：直接跳过，绝不能因为 notify 抛异常闪退
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return null
        }
        ensureChannel(context)

        val toggleIntent = PendingIntent.getBroadcast(
            context,
            1,
            Intent(context, PlaybackActionReceiver::class.java).setAction(ACTION_TOGGLE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val playing = currentPlayer?.isPlaying == true
        val actionIcon = if (playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
        val actionLabel = if (playing) "暂停" else "播放"

        return Notification.Builder(context, CHANNEL_ID)
            // smallIcon：项目里没有专用的单色通知图标，用系统媒体图标兜底
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(currentTitle)
            .setContentText("正在播放")
            .setContentIntent(mainActivityIntent(context))
            .setLargeIcon(artBitmap)
            .setStyle(
                Notification.MediaStyle()
                    .setMediaSession(session.sessionToken)
                    .setShowActionsInCompactView(0)
            )
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(context, actionIcon),
                    actionLabel,
                    toggleIntent
                ).build()
            )
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .build()
    }

    private fun ensureChannel(context: Context) {
        val manager = notificationManager(context) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            CHANNEL_NAME,
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "正在播放的视频与控制按钮"
            setShowBadge(false)
            setSound(null, null)
        }
        runCatching { manager.createNotificationChannel(channel) }
    }

    private fun cancelNotification() {
        val context = appContext ?: return
        runCatching { notificationManager(context)?.cancel(NOTIFICATION_ID) }
    }

    private fun notificationManager(context: Context): NotificationManager? =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
}
