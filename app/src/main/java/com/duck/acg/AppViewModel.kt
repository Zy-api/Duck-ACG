package com.duck.acg

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.duck.acg.data.AnimeNotifier
import com.duck.acg.data.AnimeUpdateChecker
import com.duck.acg.data.AnimeUpdateWorker
import com.duck.acg.data.AppRepository
import com.duck.acg.data.Backend
import com.duck.acg.data.MemberShip
import com.duck.acg.data.PlaybackSettingsStore
import com.duck.acg.data.AppSettings
import com.duck.acg.data.accentColorOf
import com.duck.acg.data.navStyleOf
import com.duck.acg.data.Category
import com.duck.acg.data.DownloadItem
import com.duck.acg.data.DownloadExporter
import com.duck.acg.data.EmailOtpSender
import com.duck.acg.data.FastDownloader
import com.duck.acg.data.FileCategory
import com.duck.acg.data.MediaKind
import com.duck.acg.data.MediaSourceKind
import com.duck.acg.data.NetKind
import com.duck.acg.data.NetState
import com.duck.acg.data.NetworkMonitor
import com.duck.acg.data.ResourceItem
import com.duck.acg.data.STATUS_COMPLETED
import com.duck.acg.data.STATUS_FAILED
import com.duck.acg.data.STATUS_PAUSED
import com.duck.acg.data.STATUS_QUEUED
import com.duck.acg.data.STATUS_RUNNING
import com.duck.acg.data.SpeedSchedule
import com.duck.acg.data.UploadTask
import com.duck.acg.data.UpdateApi
import com.duck.acg.data.User
import com.duck.acg.data.DownloadProgress
import com.duck.acg.data.bt.BtEngine
import com.duck.acg.data.bt.BtMeta
import com.duck.acg.data.hls.HlsDownloader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File

// 静态快捷方式触发后需要 AppRoot 做的导航动作。
// None 表示动作已在 VM 内完成（如「粘贴链接下载」直接建了任务），界面不需要动。
enum class ShortcutAction { None, OpenHome, OpenStorage }

class AppViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = AppRepository(application)

    // 启动检查的「只跑一次」守卫：见 [checkAnimeUpdatesOnLaunch]。
    private val launchCheckGuard = java.util.concurrent.atomic.AtomicBoolean(false)
    private val network = NetworkMonitor(application)
    private val http by lazy { FastDownloader.sharedClient() }
    private val downloader by lazy { FastDownloader(http, network) }
    private val hlsDownloader by lazy { HlsDownloader(http, network) }
    private val btEngine by lazy { BtEngine.get() }

    // BT/磁力下载入口（首页卡片）：磁力解析状态。
    private val _btResolve = MutableStateFlow<BtResolveState>(BtResolveState.Idle)
    val btResolve: StateFlow<BtResolveState> = _btResolve.asStateFlow()

    // 实时网络状态（在线/离线/网络类型）；离线时各列表页据此显示「加载失败」。
    val netState: StateFlow<NetState> = network.changes.stateIn(
        viewModelScope, SharingStarted.Eagerly, NetState(NetKind.NONE, false)
    )

    // 从剪贴板选择「用浏览器打开」时，暂存待加载地址。

    // 静态快捷方式（长按图标）待处理的动作 id。
    //
    // 取值：paste_link / new_bt / browser / storage。
    // MainActivity 从启动 Intent 里读出后写进来，AppRoot 消费一次即清空
    // （清空是为了避免 Activity 重建时重复触发同一个动作）。
    val pendingShortcut = MutableStateFlow<String?>(null)

    // 首页输入框的预填内容（快捷方式「新建 BT 任务」用）。
    val pendingHomeInput = MutableStateFlow<String?>(null)

    // 处理快捷方式动作。
    //
    // 「粘贴链接下载」在这里直接把剪贴板内容建成任务，不进首页 ——
    // 用户点这个快捷方式就是要立刻开始下载，多一次页面跳转是多余的。
    // 其余三个动作返回需要跳转的目标，由 AppRoot 决定导航。
    fun consumeShortcut(id: String): ShortcutAction {
        return when (id) {
            "storage" -> ShortcutAction.OpenStorage
            "new_bt" -> {
                pendingHomeInput.value = ""
                ShortcutAction.OpenHome
            }
            "paste_link" -> {
                val text = runCatching { currentClipboardText() }.getOrNull()?.trim()
                if (text.isNullOrBlank()) {
                    notify("剪贴板里没有链接")
                } else {
                    enqueueDirectLink(text)
                }
                ShortcutAction.None
            }
            else -> ShortcutAction.None
        }
    }

    private fun currentClipboardText(): String? {
        val app = getApplication<Application>()
        val cm = app.getSystemService(android.content.Context.CLIPBOARD_SERVICE)
            as? android.content.ClipboardManager ?: return null
        val clip = cm.primaryClip ?: return null
        if (clip.itemCount == 0) return null
        return clip.getItemAt(0).coerceToText(app)?.toString()
    }


    private val activeDownloads = mutableSetOf<String>()
    private val downloadQueue = ArrayDeque<DownloadItem>()
    private val queueMutex = Mutex()
    private val downloadJobs = mutableMapOf<String, Job>()
    private val _liveProgress = MutableStateFlow<Map<String, DownloadProgress>>(emptyMap())
    val liveProgress: StateFlow<Map<String, DownloadProgress>> = _liveProgress.asStateFlow()

    val users: StateFlow<List<User>> = repo.users.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val resources: StateFlow<List<ResourceItem>> = repo.resources.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val categories: StateFlow<List<Category>> = repo.categories.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val favorites = repo.favorites.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val downloads: StateFlow<List<DownloadItem>> = repo.downloads.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val uploads: StateFlow<List<UploadTask>> = repo.uploads.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val settings: StateFlow<AppSettings> = repo.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())
    val lastAccount: StateFlow<String> = repo.lastAccount.stateIn(viewModelScope, SharingStarted.Eagerly, "")

    val session: StateFlow<Pair<Boolean, User?>> =
        combine(repo.storeReady, repo.users, repo.currentUserId) { ready, list, id ->
            ready to list.firstOrNull { it.id == id }
        }.stateIn(viewModelScope, SharingStarted.Eagerly, false to null)

    val currentUser: StateFlow<User?> =
        session.map { it.second }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val sessionReady: StateFlow<Boolean> =
        session.map { it.first }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val events = _events.asSharedFlow()

    init {
        viewModelScope.launch { runCatching { repo.ensureSeeded() } }
        // 启动时验证登录态：用缓存的 token 调 Worker /auth/verify，
        // 失败（业务侧 invalid_token）则清登录态；网络异常走 7 天宽限期。
        viewModelScope.launch { runCatching { repo.bootstrapSession() } }
        // 播放设置镜像：让独立 Activity 的播放器能同步读到硬解/画质档位。
        syncPlaybackSettings()
        viewModelScope.launch {
            runCatching {
                network.changes.collect { state ->
                    if (state.online && activeDownloads.isNotEmpty()) {
                        notify(
                            when (state.kind) {
                                NetKind.WIFI, NetKind.ETHERNET -> "已切到 Wi-Fi，继续全速下载"
                                NetKind.CELLULAR -> "已切到移动网络"
                                NetKind.NONE -> "网络已断开"
                            }
                        )
                    }
                }
            }
        }
        // 订阅通知栏操作按钮（暂停 / 继续 / 取消）
        viewModelScope.launch {
            DownloadControlBus.events.collect { action ->
                runCatching { handleControlAction(action) }
            }
        }
        // 追番更新：启动时检查一次（后台每 6 小时的周期任务见 AnimeUpdateWorker）
        checkAnimeUpdatesOnLaunch()
    }

    // 处理通知栏操作按钮。
    // 作用对象：当前所有进行中/暂停中的任务。
    // - PAUSE  暂停所有运行中的任务
    // - RESUME 继续所有暂停/失败的任务
    // - CANCEL 取消所有任务（含排队中的）
    private fun handleControlAction(action: ControlAction) {
        when (action) {
            ControlAction.PAUSE -> {
                val running = downloads.value.filter {
                    it.status == STATUS_RUNNING || it.status == STATUS_QUEUED
                }
                if (running.isEmpty()) {
                    notify("没有正在下载的任务")
                    return
                }
                running.forEach { pauseDownload(it.id) }
                notify("已暂停 ${running.size} 个任务")
                DownloadService.update(getApplication(), "已暂停", -1)
            }

            ControlAction.RESUME -> {
                val paused = downloads.value.filter {
                    it.status == STATUS_PAUSED || it.status == STATUS_FAILED
                }
                if (paused.isEmpty()) {
                    notify("没有可继续的任务")
                    return
                }
                paused.forEach { resumeDownload(it.id) }
                notify("已继续 ${paused.size} 个任务")
            }

            ControlAction.CANCEL -> {
                val active = downloads.value.filter {
                    it.status == STATUS_RUNNING || it.status == STATUS_QUEUED || it.status == STATUS_PAUSED
                }
                if (active.isEmpty()) {
                    DownloadService.stop(getApplication())
                    return
                }
                active.forEach { removeDownload(it.id) }
                notify("已取消 ${active.size} 个任务")
                cancelProgressNotification()
                DownloadService.stop(getApplication())
            }
        }
    }

    private fun keepAlive(on: Boolean, text: String = "正在下载") {
        val ctx = getApplication<Application>()
        runCatching {
            if (on) {
                DownloadService.start(ctx, text)
            } else if (!on) {
                DownloadService.stop(ctx)
            }
        }
    }

    private fun notify(message: String) {
        _events.tryEmit(message)
    }

    // 下载进行中的系统通知（前台服务由 keepAlive 驱动，这里额外维护一条常驻进度通知）
    private fun ensureDoneChannel() {
        if (Build.VERSION.SDK_INT < 26) return
        val ctx = getApplication<Application>()
        val manager = ctx.getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            DONE_CHANNEL_ID,
            "下载完成提醒",
            NotificationManager.IMPORTANCE_DEFAULT
        )
        manager.createNotificationChannel(channel)
    }

    private fun notificationsDenied(): Boolean =
        Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(
                getApplication(),
                android.Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED

    // 下载进行中的系统通知（常驻，带进度文案，完成后取消）
    private fun ensureProgressChannel() {
        if (Build.VERSION.SDK_INT < 26) return
        val ctx = getApplication<Application>()
        val manager = ctx.getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            PROGRESS_CHANNEL_ID,
            "下载进度",
            NotificationManager.IMPORTANCE_LOW
        )
        manager.createNotificationChannel(channel)
    }

    private fun postProgressNotification(title: String, text: String) {
        if (notificationsDenied()) return
        ensureProgressChannel()
        val ctx = getApplication<Application>()
        val notification = NotificationCompat.Builder(ctx, PROGRESS_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        runCatching { NotificationManagerCompat.from(ctx).notify(PROGRESS_NOTIFY_ID, notification) }
    }

    private fun cancelProgressNotification() {
        if (notificationsDenied()) return
        val ctx = getApplication<Application>()
        runCatching { NotificationManagerCompat.from(ctx).cancel(PROGRESS_NOTIFY_ID) }
    }

    // 下载完成的真实系统通知
    // 文案按用户要求：标题固定「已下载完成」，正文只显示文件名，不暴露本地路径。
    private fun postDoneNotification(fileName: String) {
        if (notificationsDenied()) return
        ensureDoneChannel()
        val ctx = getApplication<Application>()
        val intent = Intent(ctx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            ctx,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(ctx, DONE_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("已下载完成")
            .setContentText(fileName)
            .setStyle(NotificationCompat.BigTextStyle().bigText(fileName))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()
        runCatching { NotificationManagerCompat.from(ctx).notify(DONE_NOTIFY_ID, notification) }
    }

    // 失败也走真实系统通知
    private fun postFailedNotification(title: String, text: String) {
        if (notificationsDenied()) return
        ensureDoneChannel()
        val ctx = getApplication<Application>()
        val notification = NotificationCompat.Builder(ctx, DONE_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_error)
            .setContentTitle(title)
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(ctx).notify(DONE_NOTIFY_ID, notification) }
    }

    fun showMessage(message: String) {
        notify(message)
    }

    // --- Authentication ---

    fun register(email: String, password: String, confirm: String, onDone: (Boolean) -> Unit) {
        if (password != confirm) {
            notify("两次输入的密码不一致")
            onDone(false)
            return
        }
        if (!isEmailVerified(email)) {
            notify("请先完成邮箱验证码校验")
            onDone(false)
            return
        }
        viewModelScope.launch {
            repo.register(email, email, password)
                .onSuccess {
                    verifiedEmails.remove(email.trim().lowercase())
                    otpCodes.remove(email.trim().lowercase())
                    notify("注册成功")
                    onDone(true)
                }
                .onFailure { notify(it.message ?: "注册失败"); onDone(false) }
        }
    }

    private val otpCodes = mutableMapOf<String, String>()
    private val verifiedEmails = mutableSetOf<String>()

    fun isEmailRegistered(email: String): Boolean {
        val key = email.trim().lowercase()
        return users.value.any {
            it.email.equals(key, ignoreCase = true) || it.username.equals(key, ignoreCase = true)
        }
    }

    fun sendOtp(rawEmail: String, onDone: (Boolean) -> Unit) {
        val email = rawEmail.trim().lowercase()
        if (!repo.isValidEmail(email)) {
            notify("请先输入有效的邮箱地址")
            onDone(false)
            return
        }
        // 不再做本地 isEmailRegistered 拦截：
        // 本地 users 列表可能与 Worker KV 不一致（旧版本残留 / KV 数据丢失），
        // 本地有 ≠ Worker 有，会让用户陷入「已注册→登录→未注册」死循环。
        // 改为放行发码，最终以 Worker /auth/register 返回的 email_exists 为准。
        viewModelScope.launch {
            val code = (100000..999999).random().toString()
            EmailOtpSender.send(email, code)
                .onSuccess {
                    otpCodes[email] = code
                    verifiedEmails.remove(email)
                    notify("验证码已发送至 $email")
                    onDone(true)
                }
                .onFailure { notify(it.message ?: "验证码发送失败"); onDone(false) }
        }
    }

    fun verifyOtp(rawEmail: String, rawCode: String): Boolean {
        val email = rawEmail.trim().lowercase()
        val code = rawCode.trim()
        val expected = otpCodes[email]
        if (expected == null) {
            notify("请先获取邮箱验证码")
            return false
        }
        if (expected != code) {
            notify("验证码不正确，请重新输入")
            return false
        }
        verifiedEmails.add(email)
        return true
    }

    fun isEmailVerified(rawEmail: String): Boolean =
        verifiedEmails.contains(rawEmail.trim().lowercase())

    fun login(account: String, password: String, onDone: (Boolean) -> Unit) {
        viewModelScope.launch {
            repo.login(account, password)
                .onSuccess { notify("欢迎回来，${it.nickname}"); onDone(true) }
                .onFailure { notify(it.message ?: "登录失败"); onDone(false) }
        }
    }

    // 扫码登录扫码确认后由登录页调用：用下发的 token 接管会话。
    fun loginByQrToken(email: String, token: String, nickname: String, onDone: (Boolean) -> Unit) {
        viewModelScope.launch {
            repo.loginByQrToken(email, token, nickname)
                .onSuccess { notify("欢迎回来，${it.nickname}"); onDone(true) }
                .onFailure { notify(it.message ?: "扫码登录失败"); onDone(false) }
        }
    }

    fun adminLogin(account: String, password: String, onDone: (Boolean) -> Unit) {
        viewModelScope.launch {
            val result = repo.login(account, password)
            result.onSuccess { user ->
                if (user.isAdmin) {
                    notify("管理员登录成功")
                    onDone(true)
                } else {
                    notify("该账号没有管理员权限")
                    onDone(false)
                }
            }.onFailure { notify(it.message ?: "登录失败"); onDone(false) }
        }
    }

    fun logout() {
        viewModelScope.launch {
            repo.logout()
            notify("已退出登录")
        }
    }

    fun updateProfile(
        nickname: String,
        avatarUri: String?,
        email: String? = null,
        username: String? = null
    ) {
        val user = currentUser.value ?: return
        viewModelScope.launch {
            repo.updateProfile(user.id, nickname, avatarUri, email, username)
                .onSuccess { notify("资料已更新") }
                .onFailure { notify(it.message ?: "资料更新失败") }
        }
    }

    fun changePassword(old: String, new: String, confirm: String, onDone: (Boolean) -> Unit) {
        val user = currentUser.value ?: return
        if (new != confirm) {
            notify("两次输入的新密码不一致")
            onDone(false)
            return
        }
        viewModelScope.launch {
            repo.changePassword(user.id, old, new)
                .onSuccess { notify("密码已修改"); onDone(true) }
                .onFailure { notify(it.message ?: "修改失败"); onDone(false) }
        }
    }

    // 更改邮箱：验证码已在弹窗里校验通过（verifyOtp）。
    // 1) 本地立即生效；2) 服务端 /auth/email 迁移账号/会员/同步数据并
    // 换发新 token。Worker 未部署新接口时本地已生效，明确提示。
    fun changeEmail(newEmail: String, onDone: (Boolean) -> Unit) {
        val user = currentUser.value ?: return
        val email = newEmail.trim().lowercase()
        if (!repo.isValidEmail(email)) {
            notify("请输入有效的新邮箱地址")
            onDone(false)
            return
        }
        viewModelScope.launch {
            val local = repo.updateProfile(user.id, user.nickname, user.avatarUri, email)
            if (local.isFailure) {
                notify(local.exceptionOrNull()?.message ?: "修改失败")
                onDone(false)
                return@launch
            }
            repo.changeEmail(email)
                .onSuccess { notify("邮箱已更新"); onDone(true) }
                .onFailure { e ->
                    notify(e.message ?: "服务器暂未开通更改邮箱，本地已保存")
                    onDone(true)
                }
        }
    }

    // --- Resources ---

    fun toggleFavorite(resourceId: String) {
        val user = currentUser.value ?: return
        viewModelScope.launch { repo.toggleFavorite(resourceId, user.id) }
    }

    fun isFavorite(resourceId: String): Boolean {
        val user = currentUser.value
        return favorites.value.any { it.resourceId == resourceId && (user == null || it.userId == user.id) }
    }

    fun deleteResource(id: String) {
        viewModelScope.launch {
            repo.deleteResource(id)
            notify("资源已删除")
        }
    }

    fun updateResource(
        resource: ResourceItem,
        title: String,
        description: String,
        categoryId: String
    ) {
        viewModelScope.launch {
            repo.updateResource(
                resource.copy(
                    title = title.trim().ifEmpty { resource.fileName },
                    description = description.trim(),
                    categoryId = categoryId
                )
            )
            notify("资源已更新")
        }
    }

    fun addCategory(name: String, kind: String, onDone: (Boolean) -> Unit) {
        viewModelScope.launch {
            repo.addCategory(name, kind)
                .onSuccess { notify("分类已添加"); onDone(true) }
                .onFailure { notify(it.message ?: "添加失败"); onDone(false) }
        }
    }

    fun deleteCategory(id: String) {
        viewModelScope.launch {
            repo.deleteCategory(id)
            notify("分类已删除")
        }
    }

    // --- Downloads ---

    fun enqueueDownload(resource: ResourceItem) {
        enqueueUrl(
            url = resource.uri.orEmpty(),
            title = resource.fileName.ifBlank { resource.title },
            resourceId = resource.id,
            totalBytes = resource.fileSize
        )
    }

    fun enqueueDirectLink(raw: String) {
        enqueueMedia(raw)
    }

    // 通用媒体入队（首页直链框、嗅探面板、剪贴板共用）。
    // 自动判定 HLS / 直链 / 本地，并把防盗链请求头一并带下去。
    //
    // @param referer 防盗链用的来源页地址（嗅探下载时传当前网页 URL）
    // @param extraHeaders 额外请求头（如 Cookie / Origin / UA）
    // @param silent 静默入队：不弹「已加入队列 / 重复任务」提示（批量场景用，避免刷屏）
    fun enqueueMedia(
        raw: String,
        referer: String? = null,
        extraHeaders: Map<String, String> = emptyMap(),
        silent: Boolean = false
    ) {
        val url = raw.trim()
        // 磁力链接：任何入口（含剪贴板）进来都走「解析 → 文件选择面板」流程
        if (MediaSourceKind.isMagnet(url)) {
            resolveBt(url)
            return
        }
        if (url.isBlank() || !FastDownloader.isDirectLink(url)) {
            if (!silent) notify("请粘贴链接")
            return
        }
        val kind = MediaSourceKind.of(url)
        val headers = buildMap {
            referer?.takeIf { it.isNotBlank() }?.let { put("Referer", it) }
            putAll(extraHeaders)
        }
        val title = if (kind == MediaKind.HLS) {
            HlsDownloader.suggestFileName(url)
        } else {
            FastDownloader.fileNameFromUrl(url)
        }
        enqueueUrl(
            url = url,
            title = title,
            resourceId = "link:" + url.hashCode(),
            totalBytes = 0L,
            kind = kind,
            headers = headers,
            silent = silent
        )
    }

    // 追番单集下载：与 [enqueueMedia] 的区别是多带剧集元数据
    // （剧名 / 集序号 / 集名 / 封面），下载管理页据此把同一部剧折叠成一张分类卡片。
    //
    // @param seriesTitle 剧名，如「仙逆」
    // @param episodeIndex 第几集（1 起），决定分类页内排序
    // @param coverUrl 剧封面（dongpian poster 优先）
    fun enqueueEpisode(
        url: String,
        seriesTitle: String,
        episodeIndex: Int,
        episodeName: String,
        coverUrl: String? = null,
        extraHeaders: Map<String, String> = emptyMap()
    ) {
        val link = url.trim()
        if (link.isBlank() || !FastDownloader.isDirectLink(link)) {
            notify("没有可用的下载地址")
            return
        }
        val ep = episodeName.ifBlank { "第${episodeIndex}集" }
        val kind = MediaSourceKind.of(link)
        enqueueUrl(
            url = link,
            title = "$seriesTitle $ep",
            resourceId = "ep:" + seriesTitle + "#" + episodeIndex + "#" + link.hashCode(),
            totalBytes = 0L,
            kind = kind,
            headers = extraHeaders,
            seriesTitle = seriesTitle,
            episodeIndex = episodeIndex,
            episodeName = ep,
            coverUrl = coverUrl
        )
    }

    // ---------------- BT / 磁力下载（阶段 3） ----------------

    // 解析磁力链接（首页 BT 卡片「解析文件」按钮）。
    // 成功后 [_btResolve] 变为 Ok，UI 弹出文件选择面板。
    fun resolveBt(magnet: String) {
        val uri = magnet.trim()
        if (!MediaSourceKind.isMagnet(uri)) {
            notify("请粘贴磁力链接（magnet:?xt=... 开头）")
            return
        }
        viewModelScope.launch {
            _btResolve.value = BtResolveState.Loading
            try {
                val btRoot = BtEngine.defaultRoot(repo.downloadDirectory(settings.value.downloadDirectory))
                val meta = btEngine.resolveMagnet(uri, btRoot)
                _btResolve.value = BtResolveState.Ok(meta, uri)
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                _btResolve.value = BtResolveState.Error(t.message ?: "解析失败")
            }
        }
    }

    // 关闭 BT 文件选择面板。
    fun dismissBtPanel() {
        _btResolve.value = BtResolveState.Idle
    }

    // 加入 BT 任务。selectedIndexes 为 null = 全部文件下载。
    // 元数据已在解析阶段拿到（面板展示的就是它），标题/大小直接可用。
    fun enqueueBt(magnet: String, meta: BtMeta, selectedIndexes: Set<Int>?) {
        val uri = magnet.trim()
        _btResolve.value = BtResolveState.Idle
        viewModelScope.launch {
            val completed = downloads.value.firstOrNull {
                it.sourceUrl == uri && it.status == STATUS_COMPLETED
            }
            if (completed != null) {
                notify("该磁力任务已下载完成")
                return@launch
            }
            val active = downloads.value.firstOrNull {
                it.sourceUrl == uri && (it.status == STATUS_QUEUED || it.status == STATUS_RUNNING)
            }
            if (active != null) {
                notify("该磁力任务正在下载中")
                return@launch
            }
            val item = DownloadItem(
                resourceId = "bt:" + meta.infoHash.ifBlank { uri.hashCode().toString() },
                title = meta.name,
                totalBytes = meta.totalSize,
                status = STATUS_QUEUED,
                sourceUrl = uri,
                kind = MediaKind.BT.name,
                segTotal = meta.fileCount,
                btFilesJson = selectedIndexes?.sorted()?.let {
                    runCatching { Json.encodeToString(it) }.getOrNull()
                }
            )
            repo.upsertDownload(item)
            queueMutex.withLock { downloadQueue.add(item) }
            notify("BT 任务已加入队列")
            pumpQueue()
        }
    }

    // 系统分享面板进来的文本（其他 App「分享到」本应用）。
    // 提取第一个 http(s) 直链 → 直接入队下载；整段是磁力链接 → 进入解析；
    // 纯文字分享静默忽略。
    fun handleSharedText(text: String?) {
        if (text.isNullOrBlank()) return
        val link = Regex("https?://\\S+").find(text)?.value
            ?.trimEnd('。', '，', '！', '？', '、', '）', '》', ']', '】', ')', '>', '"', '\'', ',', '!', '?')
        when {
            link != null && FastDownloader.isDirectLink(link) -> enqueueMedia(link)
            link == null && MediaSourceKind.isMagnet(text.trim()) -> resolveBt(text.trim())
        }
    }

    private fun enqueueUrl(
        url: String,
        title: String,
        resourceId: String,
        totalBytes: Long,
        kind: MediaKind = MediaSourceKind.of(url),
        headers: Map<String, String> = emptyMap(),
        silent: Boolean = false,
        seriesTitle: String? = null,
        episodeIndex: Int = 0,
        episodeName: String? = null,
        coverUrl: String? = null
    ) {
        viewModelScope.launch {
            if (url.isBlank() || (!FastDownloader.isDirectLink(url) && !url.startsWith("content:", true) && !url.startsWith("file:", true) && !MediaSourceKind.isMagnet(url))) {
                if (!silent) notify("没有可用的下载地址")
                return@launch
            }
            val existing = downloads.value.firstOrNull {
                (it.resourceId == resourceId || it.sourceUrl == url) && it.status == STATUS_COMPLETED
            }
            if (existing != null) {
                if (!silent) notify("该资源已下载完成")
                return@launch
            }
            val queued = downloads.value.firstOrNull {
                (it.resourceId == resourceId || it.sourceUrl == url) &&
                    (it.status == STATUS_QUEUED || it.status == STATUS_RUNNING)
            }
            if (queued != null) {
                if (!silent) notify("该资源正在下载中")
                return@launch
            }
            val net = network.current()
            if (net.kind == NetKind.CELLULAR && settings.value.warnCellular) {
                notify("当前是移动网络")
            }
            val item = DownloadItem(
                resourceId = resourceId,
                title = title,
                totalBytes = totalBytes,
                status = STATUS_QUEUED,
                sourceUrl = url,
                kind = kind.name,
                seriesTitle = seriesTitle,
                episodeIndex = episodeIndex,
                episodeName = episodeName,
                coverUrl = coverUrl,
                headersJson = headers.takeIf { it.isNotEmpty() }?.let {
                    runCatching { Json.encodeToString(it) }.getOrNull()
                }
            )
            repo.upsertDownload(item)
            queueMutex.withLock { downloadQueue.add(item) }
            if (!silent) {
                notify(if (kind == MediaKind.HLS) "已加入 HLS 下载队列" else "已加入下载队列")
            }
            // 只有普通直链才值得预热探测；HLS 要先拉 playlist，预热无意义且浪费流量
            if (kind == MediaKind.DIRECT && FastDownloader.isDirectLink(url)) {
                viewModelScope.launch(Dispatchers.IO) {
                    runCatching { downloader.warmup(url, headers) }
                }
            }
            pumpQueue()
        }
    }

    private fun pumpQueue() {
        viewModelScope.launch {
            while (true) {
                // 档位封顶：无会员同时 1 个任务 / VIP 3 个 / SVIP 5 个，
                // 与用户自设并发数取小（用户设 1 就 1，不会因档位提高）。
                val tierLimit = MemberShip.effectiveTier().downloadConcurrency
                val limit = minOf(settings.value.simultaneousTasks.coerceIn(1, 7), tierLimit)
                val next = queueMutex.withLock {
                    // 优先级高的先出队；同优先级按入队先后（ArrayDeque 前插后取）。
                    // 不用 sort 而是线性找最大值：队列通常很短，避免每次调度都重排。
                    val cand = downloadQueue.maxByOrNull { it.priority }
                    // 同一个 id 已在跑就跳过：否则用户连点「继续」、或通知栏
                    // 批量续传 + 手动续传会在队列里塞进两份同一任务，两份下载并行写
                    // 同一个文件 → 进度互相覆盖、一个取消另一个 → 百分比来回跳、甚至
                    // 整段重下。
                    if (cand == null || activeDownloads.size >= limit || activeDownloads.contains(cand.id)) {
                        null
                    } else {
                        downloadQueue.remove(cand)
                        activeDownloads.add(cand.id)
                        cand
                    }
                } ?: break
                val job = viewModelScope.launch { runDownload(next) }
                downloadJobs[next.id] = job
            }
        }
    }

    // 重排等待队列。[orderedIds] 是用户拖拽后的目标顺序（从前往后）。
    //
    // 实现方式是把列表倒序写入 priority —— 因为出队取的是 priority 最大值，
    // 排在前面的要拿到更大的值。只影响 QUEUED 状态的任务。
    fun reorderQueue(orderedIds: List<String>) {
        viewModelScope.launch {
            val total = orderedIds.size
            orderedIds.forEachIndexed { index, id ->
                val newPriority = total - index
                queueMutex.withLock {
                    val idx = downloadQueue.indexOfFirst { it.id == id }
                    if (idx >= 0) downloadQueue[idx] = downloadQueue[idx].copy(priority = newPriority)
                }
                downloads.value.firstOrNull { it.id == id && it.status == STATUS_QUEUED }
                    ?.let { repo.upsertDownload(it.copy(priority = newPriority)) }
            }
            notify("已更新下载顺序")
        }
    }

    // 把某个等待中的任务置顶（优先级设为当前队列最大值 +1）。
    fun bumpPriority(id: String) {
        viewModelScope.launch {
            val item = downloads.value.firstOrNull { it.id == id } ?: return@launch
            if (item.status != STATUS_QUEUED && item.status != STATUS_PAUSED) return@launch
            val top = queueMutex.withLock { downloadQueue.maxOfOrNull { it.priority } ?: 0 }
            val newPriority = top + 1
            queueMutex.withLock {
                val idx = downloadQueue.indexOfFirst { it.id == id }
                if (idx >= 0) downloadQueue[idx] = downloadQueue[idx].copy(priority = newPriority)
            }
            repo.upsertDownload(item.copy(priority = newPriority))
            notify("已置顶：${item.title}")
        }
    }

    // 推送更新 APK 下载：改走 FastDownloader 多线程引擎。
    //
    // 背景：deno 后端 /update/apk 是 302 跳到外部直链（GitHub Releases 等），
    // 旧实现 UpdateApi.downloadApk 用 HttpURLConnection 单连接串行读，
    // 「设置里的多线程」对更新推送完全无效 —— 慢源站单流限速直接吃满。
    //
    // 流程：
    // 1.  预检各后端 /update/apk（不跟随重定向）：谁是 302（外链模式）用谁；
    // 2.  交给 FastDownloader：手动跟随 302 到最终地址 → 探测 Range →
    // 按用户设置（默认 128）线程分片并发 + 断点续传 + 失败重试；
    // 3.  没有 302 后端（flym/xyt KV 拼接流，服务器本身不支持 Range 多线程）
    // → 退回旧单线程实现，行为与旧版一致。
    //
    // @return 下载完成的文件（已做大小校验）；失败返回 null（调用方提示重试）
    suspend fun downloadUpdateApk(
        info: UpdateApi.UpdateInfo,
        onProgress: (Int) -> Unit
    ): File? = withContext(Dispatchers.IO) {
        val app = getApplication<Application>()
        val dir = app.getExternalFilesDir("Download") ?: app.filesDir
        dir?.mkdirs()
        val dest = File(dir, "update-${info.code}-${info.name}.apk")
        if (dest.exists()) dest.delete()

        // 1.  预检：找 302 外链模式的后端
        val base = pickRedirectBase()

        // 2.  302 模式 → FastDownloader 多线程
        if (base != null) {
            val result = downloader.download(
                url = base + "/update/apk",
                dest = dest,
                requestedThreads = settings.value.downloadThreads.coerceIn(8, 512),
                speedLimitBps = 0L,
                onProgress = { p ->
                    if (p.total > 0) {
                        onProgress((p.transferred * 100 / p.total).toInt().coerceIn(0, 100))
                    }
                }
            )
            result.getOrNull()?.let { r ->
                // 大小校验（沿用原逻辑）：后台 meta 的 size 可信且不匹配 → 视为损坏删除
                if (info.size > 0 && r.total > 0 && r.total != info.size) {
                    r.file.delete()
                    null
                } else {
                    r.file
                }
            }
        } else {
            // 3.  KV 拼接模式（或预检全挂）→ 旧单线程兜底
            UpdateApi.downloadApk(app, info, onProgress)
        }
    }

    // 预检各后端 /update/apk，返回第一个「302 外链模式」的后端。
    // 用不跟随重定向的 client 发 Range 0-1 探测：302 = 外链模式（可多线程），
    // 200 = KV 拼接流，404 = 该后端没有待推更新。全都不满足返回 null。
    private fun pickRedirectBase(): String? {
        val noRedirect = http.newBuilder().followRedirects(false).build()
        for (base in Backend.baseUrls()) {
            runCatching {
                noRedirect.newCall(
                    okhttp3.Request.Builder()
                        .url(base + "/update/apk")
                        .header("Range", "bytes=0-1")
                        .header("User-Agent", FastDownloader.userAgent())
                        .build()
                ).execute().use { resp ->
                    if (resp.code == 302) return base
                }
            }
        }
        return null
    }

    // 设置单任务线程数覆盖（0 = 恢复跟随全局设置）。
    fun setTaskThreads(id: String, threads: Int) {
        viewModelScope.launch {
            val item = downloads.value.firstOrNull { it.id == id } ?: return@launch
            repo.upsertDownload(item.copy(perTaskThreads = threads.coerceIn(0, 512)))
        }
    }

    // 导出下载记录到下载目录。
    // @param format "csv" 或 "json"
    fun exportDownloads(format: String): Result<File> {
        val items = downloads.value
        if (items.isEmpty()) return Result.failure(IllegalStateException("暂无下载记录"))
        return runCatching {
            val dir = repo.downloadDirectorySync(settings.value.downloadDirectory)
            if (!dir.exists()) dir.mkdirs()
            val stamp = java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.getDefault())
                .format(java.util.Date())
            val isCsv = format.equals("csv", true)
            val file = File(dir, "downloads_$stamp.${if (isCsv) "csv" else "json"}")
            file.writeText(if (isCsv) DownloadExporter.toCsv(items) else DownloadExporter.toJson(items))
            file
        }.onSuccess { notify("已导出 ${items.size} 条记录到 ${it.name}") }
            .onFailure { notify("导出失败：${it.message ?: "未知错误"}") }
    }

    // 下载完成的统一收尾。
    //
    // 原先直链 / HLS / BT / 本地复制四个分支各自重复「落库 + 计数 + 关进度通知 + 发完成通知」，
    // 改一处功能要同步改四遍且极易漏改。这里收敛成单一入口：
    // 自动归类、断点校验字段、通知文案等后续功能都只在这里处理一次。
    //
    // @param item     完成的任务（各分支独有字段通过 [extra] 补充）
    // @param localPath 落盘位置：直链/HLS/复制 = 文件；BT = 目录
    // @param extra    分支独有字段的补充变换（如 HLS 的 mediaUrl、直链的 sha256）
    private suspend fun finalizeSuccess(
        item: DownloadItem,
        localPath: File,
        extra: DownloadItem.() -> DownloadItem = { this }
    ) {
        // 1.  自动归类（设置关闭 / BT / HLS 时原样返回）
        val finalFile = maybeCategorize(item, localPath)
        val category = if (finalFile.absolutePath != localPath.absolutePath) {
            finalFile.parentFile?.name
        } else {
            item.categoryName
        }
        // 2.  落库：localPath 必须写归类后的路径，
        // 否则 removeDownload 按 localPath 删文件会找不到目标。
        repo.upsertDownload(
            item.copy(
                status = STATUS_COMPLETED,
                progress = 100,
                localPath = finalFile.absolutePath,
                categoryName = category,
                error = null
            ).extra()
        )
        // 3.  资源下载计数（link: / bt: 这类临时条目不计）
        if (!item.resourceId.startsWith("link:") && !item.resourceId.startsWith("bt:")) {
            repo.incrementDownloadCount(item.resourceId)
        }
        // 4.  通知收尾
        cancelProgressNotification()
        if (settings.value.downloadNotifications) {
            postDoneNotification(item.title)
            notify("下载完成：${item.title}")
        }
    }

    // 按文件类型把下载完成的文件移进子目录。
    //
    // 跳过情形：
    // - 设置里没开自动归类
    // - BT：落盘是 `<下载目录>/BT/<种子名>/` 整个目录
    // - HLS：旁边有 `.名字.hls/` 临时分片目录，挪动会破坏断点续传
    // - 移动失败（跨存储卷等）：保持原位置，不阻断下载流程
    private suspend fun maybeCategorize(item: DownloadItem, file: File): File {
        if (!settings.value.autoCategorize) return file
        val kind = MediaSourceKind.parse(item.kind)
        if (kind == MediaKind.BT || kind == MediaKind.HLS) return file
        if (file.isDirectory) return file
        return withContext(Dispatchers.IO) {
            runCatching {
                val parent = file.parentFile ?: return@runCatching file
                val category = FileCategory.of(file.name)
                val categoryDir = File(parent, category.dirName)
                // 视频类：再按动漫名建一层子目录 → 视频/仙逆/仙逆 第1集.mp4
                // 其它类型（音乐/图片/文档…）保持原来的一层分类不变。
                val targetDir = if (category == FileCategory.VIDEO) {
                    val animeName = FileCategory.animeFolderName(item.seriesTitle, file.name)
                    File(categoryDir, animeName)
                } else {
                    categoryDir
                }
                // 已经在目标目录里（如重复归类）则不重复移动
                if (file.parentFile?.absolutePath == targetDir.absolutePath) return@runCatching file
                if (!targetDir.exists() && !targetDir.mkdirs()) return@runCatching file
                val moved = repo.uniqueTarget(targetDir, file.name)
                if (file.renameTo(moved)) moved else file
            }.getOrDefault(file)
        }
    }

    private suspend fun runDownload(item: DownloadItem) {
        val resource = resources.value.firstOrNull { it.id == item.resourceId }
        val source = item.sourceUrl ?: resource?.uri
        // 耗时埋点：用来判断「只下了一集」到底是没入队，还是入队没跑起来。
        val startedAt = System.currentTimeMillis()
        // 通知节流用：上次推送的百分比，避免每个分片回调都刷一次通知
        var lastNotifiedPercent = -1
        try {
            if (source.isNullOrBlank()) {
                repo.upsertDownload(item.copy(status = STATUS_FAILED, error = "源文件不可用"))
                notify("下载失败：源文件不可用")
                return
            }
            keepAlive(true, "正在下载 ${item.title}")
            postProgressNotification("正在下载", item.title)
            repo.upsertDownload(item.copy(status = STATUS_RUNNING, sourceUrl = source))
            val dir = repo.downloadDirectory(settings.value.downloadDirectory)
            // 番剧单集用「剧名 第N集.mp4」做文件名：
            // item.title 已是「仙逆 第1集」，但普通下载的 title 里常带 .mp4，
            // 两者都可能被 uniqueTarget 撞名成「(1)」。这里统一补扩展名并按
            // 剧名+集序号去重，保证同一部剧的多集不会互相覆盖。
            val epName = item.episodeName?.takeIf { it.isNotBlank() }
            val baseName = if (!item.seriesTitle.isNullOrBlank() && epName != null) {
                val raw = "${item.seriesTitle} $epName"
                if (raw.substringAfterLast('.', "").lowercase() in
                    setOf("mp4", "mkv", "ts", "m3u8", "flv", "avi")) raw else "$raw.mp4"
            } else item.title
            val dest = if (!item.localPath.isNullOrBlank()) File(item.localPath)
            else repo.uniqueTarget(dir, baseName)
            // 立刻把落盘路径写回任务。
            //
            // 这是「暂停 → 继续 又跳回 0%」的真凶：暂停时只记了状态/百分比，
            // 没记文件路径；继续时 item.localPath 仍是空 → 重新走 uniqueTarget，
            // 而上次那个半截文件还在 → 被判重名 → 另起「仙逆 第1集 (1).mp4」
            // 从 0 开始下。现在起跑就把路径入库，继续时复用同一个文件，
            // FastDownloader 的 .parts 断点元数据自然接着上次的进度走。
            if (item.localPath.isNullOrBlank() || item.localPath != dest.absolutePath) {
                repo.upsertDownload(
                    item.copy(
                        status = STATUS_RUNNING,
                        sourceUrl = source,
                        localPath = dest.absolutePath
                    )
                )
            }

            when {
                MediaSourceKind.parse(item.kind) == MediaKind.BT -> {
                    runBtDownload(item, source)
                }

                MediaSourceKind.parse(item.kind) == MediaKind.HLS && FastDownloader.isDirectLink(source) -> {
                    runHlsDownload(item, source, dest)
                }

                FastDownloader.isDirectLink(source) -> {
                    // 防盗链头反序列化（数据在入库时已随 headersJson 存下），
                    // 再用 WebView Cookie 兜底：浏览器访问过的域名自动带上登录态/CDN 令牌
                    val headers = item.headersJson?.let {
                        runCatching { Json.decodeFromString<Map<String, String>>(it) }.getOrNull()
                    }.orEmpty().toMutableMap()
                    if (headers.keys.none { it.equals("Cookie", true) }) {
                        runCatching {
                            android.webkit.CookieManager.getInstance()
                                .getCookie(source)
                                ?.takeIf { c -> c.isNotBlank() }
                                ?.let { c -> headers["Cookie"] = c }
                        }
                    }
                    downloader.download(
                        url = source,
                        dest = dest,
                        requestedThreads = threadsFor(item, 8, 512, settings.value.downloadThreads),
                        speedLimitBps = cellularLimitBps(),
                        headers = headers,
                        downloadId = item.id
                    ) { progress ->
                        _liveProgress.update { it + (item.id to progress) }
                        val percent = if (progress.total > 0) {
                            ((progress.transferred * 100) / progress.total).toInt().coerceIn(0, 100)
                        } else 0
                        // 通知栏进度条 + 文案（节流：进度未跨 1% 就不刷通知，减少系统 IPC）
                        if (percent != lastNotifiedPercent) {
                            lastNotifiedPercent = percent
                            DownloadService.update(
                                getApplication(),
                                "${item.title}  ${percent}%  ${formatSpeedShort(progress.speedBps)}",
                                percent
                            )
                        }
                    }.onSuccess { result ->
                        // SAF 导出用原始文件名，需在自动归类之前完成
                        val tree = settings.value.downloadDirectory
                        if (tree.startsWith("content:")) {
                            runCatching { repo.exportToPickedTree(result.file, tree) }
                        }
                        finalizeSuccess(item, result.file) {
                            copy(
                                transferredBytes = result.total,
                                totalBytes = result.total,
                                sourceUrl = source,
                                sha256 = result.sha256,
                                etag = result.etag,
                                lastModified = result.lastModified
                            )
                        }
                    }.onFailure {
                        repo.upsertDownload(item.copy(status = STATUS_FAILED, error = it.message ?: "下载失败", sourceUrl = source, localPath = dest.absolutePath))
                        cancelProgressNotification()
                        postFailedNotification("下载失败：${item.title}", it.message ?: "未知错误")
                        notify("下载失败：${it.message ?: "未知错误"}")
                    }
                }

                else -> copyLocal(item, source, dest)
            }
        } finally {
            com.duck.acg.data.AppLog.i(
                "下载",
                "任务结束 ${item.title} 状态=${downloads.value.firstOrNull { it.id == item.id }?.status}" +
                    " 耗时=${(System.currentTimeMillis() - startedAt) / 1000}s"
            )
            downloadJobs.remove(item.id)
            _liveProgress.update { it - item.id }
            queueMutex.withLock { activeDownloads.remove(item.id) }
            if (activeDownloads.isEmpty()) keepAlive(false)
        }
        pumpQueue()
    }

    // HLS（m3u8）下载分支。
    //
    // 与直链的区别：
    // - 总大小事先未知，进度条走「已传字节 + 不确定进度」
    // - 断点续传靠磁盘上的临时分片目录（暂停后继续能接着下）
    // - 防盗链头从 [DownloadItem.headersJson] 反序列化后透传
    private suspend fun runHlsDownload(item: DownloadItem, source: String, dest: File) {
        val headers = item.headersJson?.let {
            runCatching { Json.decodeFromString<Map<String, String>>(it) }.getOrNull()
        }.orEmpty().toMutableMap()
        // 兜底防盗链：没带 Referer 时用 m3u8 自身地址的 origin 顶上
        if (!headers.containsKey("Referer")) {
            runCatching {
                val uri = java.net.URI(source)
                headers["Referer"] = "${uri.scheme}://${uri.authority}/"
            }
        }
        // 兜底 Cookie：WebView 访问过的域名带上会话 Cookie，很多 HLS CDN 校验这个
        if (headers.keys.none { it.equals("Cookie", true) }) {
            runCatching {
                android.webkit.CookieManager.getInstance()
                    .getCookie(source)
                    ?.takeIf { c -> c.isNotBlank() }
                    ?.let { c -> headers["Cookie"] = c }
            }
        }

        var lastPercent = -1
        hlsDownloader.download(
            url = source,
            dest = dest,
            headers = headers,
            requestedThreads = threadsFor(item, 4, 32, settings.value.downloadThreads)
        ) { progress ->
            _liveProgress.update { it + (item.id to progress) }
            // HLS 用「已传字节」估算展示；进度条走不确定模式（系统会画横条滚动）
            val percent = if (progress.total > 0) {
                ((progress.transferred * 100) / progress.total).toInt().coerceIn(0, 100)
            } else -1
            if (percent != lastPercent) {
                lastPercent = percent
                DownloadService.update(
                    getApplication(),
                    "${item.title}  ${percent.coerceAtLeast(0)}%  ${formatSpeedShort(progress.speedBps)}",
                    percent
                )
            }
        }.onSuccess { result ->
            val tree = settings.value.downloadDirectory
            if (tree.startsWith("content:")) {
                runCatching { repo.exportToPickedTree(result.file, tree) }
            }
            finalizeSuccess(item, result.file) {
                copy(
                    transferredBytes = result.total,
                    totalBytes = result.total,
                    sourceUrl = source,
                    mediaUrl = result.mediaUrl,
                    segTotal = result.segmentCount,
                    segDone = result.segmentCount,
                    sha256 = ""
                )
            }
        }.onFailure { error ->
            repo.upsertDownload(
                item.copy(
                    status = STATUS_FAILED,
                    error = error.message ?: "下载失败",
                    sourceUrl = source,
                    localPath = dest.absolutePath
                )
            )
            cancelProgressNotification()
            postFailedNotification("下载失败：${item.title}", error.message ?: "未知错误")
            notify("下载失败：${error.message ?: "未知错误"}")
        }
    }

    // 当前生效的下载限速（字节/秒），0 = 不限速。
    //
    // 移动网络限速功能已删除。现在只剩：
    // 1. 分时段限速：按当前小时在「白天限速 / 夜间限速」之间切换
    // 2. 会员档位限速（见下方 cap）
    private fun cellularLimitBps(): Long {
        val base = SpeedSchedule.effectiveLimitBps(
            daySpeedKbps = settings.value.daySpeedKbps,
            nightSpeedKbps = settings.value.nightSpeedKbps,
            nightStartHour = settings.value.nightStartHour,
            nightEndHour = settings.value.nightEndHour
        )
        // 档位限速：无会员 500KB/s、VIP 3.5MB/s 硬顶（用户设置再低也不会抬高，
        // 设 0=不限时同样压到档位上限）；SVIP 不限速。
        val cap = MemberShip.effectiveTier().downloadSpeedCapBps
        return if (cap > 0L) {
            if (base <= 0L) cap else minOf(base, cap)
        } else base
    }

    // 单任务的线程数：任务级覆盖优先，否则跟随全局设置。
    private fun threadsFor(item: DownloadItem, min: Int, max: Int, fallback: Int): Int {
        val value = item.perTaskThreads.takeIf { it > 0 } ?: fallback
        return value.coerceIn(min, max)
    }

    // BT（磁力）下载分支。
    //
    // 与直链/HLS 的区别：
    // - 真实下载由 libtorrent session 驱动，本协程只做「解析元数据 → 应用文件选择 →
    // 500ms 轮询上报进度」；协程取消（暂停）不影响 session 内的句柄
    // - 暂停 = handle.pause()（pauseDownload 里调 engine.pause），继续 = runBtDownload
    // 开头 handle.resume()（resumeDownload 走通用 QUEUED 重入队，无需特殊处理）
    // - 文件落在 <下载目录>/BT/<种子名>/，localPath 记录该目录
    // - segDone/segTotal 复用为「已完成文件数/总文件数」之外的展示位：
    // segTotal = 种子文件数，进度走 totalWantedDone/totalWanted
    private suspend fun runBtDownload(item: DownloadItem, magnet: String) {
        val btRoot = BtEngine.defaultRoot(repo.downloadDirectory(settings.value.downloadDirectory))
        // 上一次暂停/失败留下的句柄恢复运行（新任务 resume 无副作用）
        runCatching { btEngine.resume(magnet) }

        val meta = try {
            btEngine.resolveMagnet(magnet, btRoot)
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            repo.upsertDownload(
                item.copy(status = STATUS_FAILED, error = t.message ?: "磁力解析失败", sourceUrl = magnet)
            )
            cancelProgressNotification()
            postFailedNotification("下载失败：${item.title}", t.message ?: "未知错误")
            notify("下载失败：${t.message ?: "未知错误"}")
            return
        }

        // 元数据到手：回写标题/总大小/文件数，并应用文件选择
        val selected: Set<Int>? = item.btFilesJson?.let {
            runCatching { Json.decodeFromString<List<Int>>(it).toSet() }.getOrNull()
        }
        runCatching { btEngine.applyFileSelection(magnet, selected) }
        val targetDir = File(btRoot, meta.name)
        val enriched = item.copy(
            title = item.title.ifBlank { meta.name },
            totalBytes = meta.totalSize,
            segTotal = meta.fileCount,
            sourceUrl = magnet
        )
        repo.upsertDownload(enriched.copy(status = STATUS_RUNNING))

        var lastPercent = -1
        while (true) {
            coroutineContext.ensureActive()
            val st = btEngine.statusOf(magnet)
            if (st != null) {
                val progress = DownloadProgress(
                    transferred = st.totalDone,
                    total = st.totalWanted,
                    speedBps = st.speedBps,
                    activeThreads = st.peers
                )
                _liveProgress.update { it + (item.id to progress) }
                val percent = if (st.totalWanted > 0) {
                    ((st.totalDone * 100) / st.totalWanted).toInt().coerceIn(0, 100)
                } else 0
                if (percent != lastPercent) {
                    lastPercent = percent
                    DownloadService.update(
                        getApplication(),
                        "${enriched.title}  ${percent}%  ${formatSpeedShort(st.speedBps)}",
                        percent
                    )
                }
                if (st.finished) break
            }
            delay(500)
        }

        val finalSt = btEngine.statusOf(magnet)
        // BT 的 localPath 是目录（<下载目录>/BT/<种子名>/），maybeCategorize 会自动跳过
        finalizeSuccess(enriched, targetDir) {
            copy(
                transferredBytes = finalSt?.totalDone ?: meta.totalSize,
                totalBytes = if (meta.totalSize > 0) meta.totalSize else (finalSt?.totalWanted ?: 0L),
                sourceUrl = magnet,
                sha256 = ""
            )
        }
    }

    private suspend fun copyLocal(item: DownloadItem, source: String, dest: File) {
        withContext(Dispatchers.IO) {
            val resolver = getApplication<Application>().contentResolver
            val input = resolver.openInputStream(Uri.parse(source))
                ?: error("无法读取源文件")
            input.use { stream ->
                dest.outputStream().use { out ->
                    val buffer = ByteArray(256 * 1024)
                    var total = item.transferredBytes
                    var lastPercent = -1
                    while (true) {
                        val n = stream.read(buffer)
                        if (n <= 0) break
                        out.write(buffer, 0, n)
                        total += n
                        val percent = if (item.totalBytes > 0) ((total * 100) / item.totalBytes).toInt() else 0
                        if (percent != lastPercent) {
                            lastPercent = percent
                            repo.upsertDownload(
                                item.copy(
                                    status = STATUS_RUNNING,
                                    progress = percent.coerceIn(0, 100),
                                    transferredBytes = total,
                                    localPath = dest.absolutePath,
                                    sourceUrl = source
                                )
                            )
                        }
                    }
                }
            }
        }
        finalizeSuccess(item, dest) { copy(sourceUrl = source) }
    }

    fun pauseDownload(id: String) {
        viewModelScope.launch {
            val item = downloads.value.firstOrNull { it.id == id } ?: return@launch
            if (item.status != STATUS_RUNNING && item.status != STATUS_QUEUED) return@launch
            // BT：先暂停 libtorrent 句柄再取消轮询协程（数据与 resume data 保留）
            if (MediaSourceKind.parse(item.kind) == MediaKind.BT) {
                item.sourceUrl?.let { runCatching { btEngine.pause(it) } }
            }
            downloadJobs.remove(id)?.cancel()
            // 协程取消压根打不断阻塞在 socket 读上的 OkHttp 连接，
            // 得显式 cancel 在飞请求，否则旧下载任务一直挂着、继续时又拉起第二个
            // 任务抢同一文件 → 卡住不下载。
            runCatching { downloader.cancelTag(id) }
            val live = _liveProgress.value[id]
            _liveProgress.update { it - id }
            queueMutex.withLock {
                activeDownloads.remove(id)
                downloadQueue.removeAll { it.id == id }
            }
            val percent = if (live != null && live.total > 0) {
                ((live.transferred * 100) / live.total).toInt().coerceIn(0, 100)
            } else item.progress
            repo.upsertDownload(
                item.copy(
                    status = STATUS_PAUSED,
                    progress = percent,
                    transferredBytes = live?.transferred ?: item.transferredBytes,
                    totalBytes = live?.total?.takeIf { it > 0 } ?: item.totalBytes
                )
            )
            notify("已暂停：${item.title}")
        }
    }

    fun resumeDownload(id: String) {
        viewModelScope.launch {
            val item = downloads.value.firstOrNull { it.id == id } ?: return@launch
            if (item.status != STATUS_PAUSED && item.status != STATUS_FAILED) return@launch
            // 已经在队列里就不重复入队（连点「继续」只算一次）。
            if (item.status == STATUS_QUEUED || item.status == STATUS_RUNNING) return@launch
            // 兜底：万一上次暂停的协程还没走完 finally（极端时序），
            // 这里清掉残留的在飞请求与活跃登记，保证这次续传是「干净的第二次」，
            // 不会和没死的旧任务抢同一个文件。
            runCatching { downloader.cancelTag(id) }
            queueMutex.withLock { activeDownloads.remove(id) }
            val queued = item.copy(status = STATUS_QUEUED, error = null)
            repo.upsertDownload(queued)
            queueMutex.withLock { downloadQueue.add(queued) }
            pumpQueue()
        }
    }

    // 删除单个下载任务。
    //
    // @param deleteLocalFile 是否连磁盘上的已下载文件一起删掉（默认只删任务记录，
    // 与「删除全部」的语义保持一致）。
    // 删除一个任务的本地落盘（多级兜底，结果可观测）。
    //
    // 背景：旧实现 `File.delete()` 返回 false 时被 runCatching 静默吞掉，
    // 用户勾了「同时删除本地文件」，文件还在、App 却提示成功，无从排查。
    // 现在每一级都有结果检查，删不干净会给出明确失败原因。
    //
    // 各级动作：
    // 1.  localPath 直删（文件/目录递归）+ 顺手清同名 `.parts` 断点元数据
    // 2.  File API 失败 → MediaStore 兜底（处理公共目录里归属异常、FUSE 拦截的文件）
    // 3.  localPath 为空/不存在时按 title 在下载目录及归类子目录兜底找一次
    // （处理老版本 localPath 与实际位置不符的遗留数据）
    //
    // @return null = 删干净（或本来就没有本地文件）；否则返回可展示的失败原因
    private suspend fun deleteLocalFileThorough(item: DownloadItem): String? = withContext(Dispatchers.IO) {
        val mainPath = item.localPath?.takeIf { it.isNotBlank() }

        // 3.  的兜底扫描：下载目录一层 + 归类子目录一层，按 title 精确匹配
        fun sweepByTitle(): Boolean {
            val dir = repo.downloadDirectorySync(settings.value.downloadDirectory)
            val spots = buildList {
                add(File(dir, item.title))
                FileCategory.entries.forEach { cat ->
                    val catDir = File(dir, cat.dirName)
                    add(File(catDir, item.title))
                    // 视频是两级归类（视频/动漫名/文件）：再扫每个动漫子目录一层
                    if (cat == FileCategory.VIDEO && catDir.isDirectory) {
                        catDir.listFiles()?.filter { it.isDirectory }?.forEach { animeDir ->
                            add(File(animeDir, item.title))
                        }
                    }
                }
            }
            var found = false
            spots.forEach { f ->
                if (f.exists()) {
                    found = true
                    runCatching { if (f.isDirectory) f.deleteRecursively() else f.delete() }
                }
            }
            return found
        }

        if (mainPath == null) {
            // 没记录 localPath：扫一遍标题兜底，找到就删；找不到说明本来就没有本地文件
            sweepByTitle()
            return@withContext null
        }

        val f = File(mainPath)
        if (f.exists()) {
            val deleted = runCatching {
                if (f.isDirectory) f.deleteRecursively() else f.delete()
            }.getOrDefault(false) && !f.exists()
            if (!deleted) {
                // File API 删不掉（被系统存储层拦截 / 归属异常）→ MediaStore 兜底
                val viaStore = mediaStoreDelete(mainPath)
                if (!viaStore && f.exists()) {
                    return@withContext "本地文件删除失败（${f.name}），可能被系统存储权限拦截"
                }
            }
        }
        // 断点续传元数据顺手清（无论主文件是否存在）
        runCatching { File(mainPath + ".parts").delete() }
        null
    }

    // MediaStore 兜底删除：按「文件名 + 路径精确匹配」在公共媒体集合里找记录并删除。
    // 对应用专属目录无效（那里不在 MediaStore），只处理公共目录的历史遗留文件。
    // RecoverableSecurityException（需要用户授权确认的场景）按失败处理，不中断流程。
    private fun mediaStoreDelete(path: String): Boolean {
        if (Build.VERSION.SDK_INT < 29) return false
        val app = getApplication<Application>()
        return runCatching {
            val collections = listOf(
                android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            )
            var any = false
            for (uri in collections) {
                app.contentResolver.query(
                    uri,
                    arrayOf(android.provider.MediaStore.MediaColumns._ID, android.provider.MediaStore.MediaColumns.DATA),
                    "${android.provider.MediaStore.MediaColumns.DISPLAY_NAME} = ?",
                    arrayOf(File(path).name),
                    null
                )?.use { c ->
                    while (c.moveToNext()) {
                        val data = c.getString(1) ?: continue
                        if (data == path) {
                            val deleted = app.contentResolver.delete(
                                android.content.ContentUris.withAppendedId(uri, c.getLong(0)),
                                null, null
                            )
                            any = deleted > 0 || any
                        }
                    }
                }
            }
            any
        }.getOrDefault(false)
    }

    fun removeDownload(id: String, deleteLocalFile: Boolean = false) {
        viewModelScope.launch {
            val item = downloads.value.firstOrNull { it.id == id }
            downloadJobs.remove(id)?.cancel()
            queueMutex.withLock {
                activeDownloads.remove(id)
                downloadQueue.removeAll { it.id == id }
            }
            // HLS 任务：顺手清掉磁盘上的临时分片目录，避免残留占用空间
            cleanupHlsParts(item)
            // BT 任务：从 libtorrent session 移除句柄（按需删除已下载文件）
            if (item != null && MediaSourceKind.parse(item.kind) == MediaKind.BT) {
                item.sourceUrl?.let { runCatching { btEngine.remove(it, deleteFiles = deleteLocalFile) } }
            }
            var deleteFailure: String? = null
            // 直链 / HLS 任务：勾了就删本地文件（目录整体删，BT 落盘是个目录）
            if (deleteLocalFile && item != null) {
                deleteFailure = deleteLocalFileThorough(item)
            }
            repo.removeDownload(id)
            notify(
                when {
                    deleteFailure != null -> deleteFailure
                    deleteLocalFile -> "已删除任务与本地文件"
                    else -> "已移除下载记录"
                }
            )
        }
    }

    fun removeAllDownloads(deleteLocalFiles: Boolean) {
        viewModelScope.launch {
            val snapshot = downloads.value
            downloadJobs.values.forEach { it.cancel() }
            downloadJobs.clear()
            queueMutex.withLock {
                activeDownloads.clear()
                downloadQueue.clear()
            }
            snapshot.forEach { cleanupHlsParts(it) }
            snapshot.forEach {
                if (MediaSourceKind.parse(it.kind) == MediaKind.BT) {
                    // BT 交给内核删（跟随用户勾选），比 File 递归更可靠
                    it.sourceUrl?.let { u -> runCatching { btEngine.remove(u, deleteFiles = deleteLocalFiles) } }
                }
            }
            // 文件删除统一走 VM 侧的彻底删除（多级兜底 + 失败可观测），
            // repo 侧只负责清记录，避免两套删除逻辑不一致
            var firstFailure: String? = null
            if (deleteLocalFiles) {
                snapshot.forEach { item ->
                    val fail = deleteLocalFileThorough(item)
                    if (fail != null && firstFailure == null) firstFailure = fail
                }
            }
            repo.removeAllDownloads(deleteLocalFiles = false)
            notify(
                when {
                    firstFailure != null -> firstFailure!!
                    deleteLocalFiles -> "已删除全部下载及本地文件"
                    else -> "已删除全部下载记录"
                }
            )
        }
    }

    // 删除 HLS 任务时清理其临时分片目录（`.xxx.hls/`）。
    private fun cleanupHlsParts(item: DownloadItem?) {
        if (item == null) return
        if (MediaSourceKind.parse(item.kind) != MediaKind.HLS) return
        runCatching {
            val target = item.localPath?.takeIf { it.isNotBlank() }?.let { File(it) }
                ?: File(repo.downloadDirectorySync(settings.value.downloadDirectory), item.title)
            HlsDownloader.cleanupParts(target)
        }
    }

    // 清理"失效记录"：状态为已完成、但本地文件已不存在（被外部删除/清理软件清理）的条目。
    // 只删数据库记录，绝不触碰任何真实文件 —— 由存储分析页调用。
    fun removeOrphanedDownloads() {
        viewModelScope.launch {
            val orphans = downloads.value.filter { item ->
                item.status == STATUS_COMPLETED &&
                    (item.localPath.isNullOrBlank() ||
                        runCatching { !File(item.localPath!!).exists() }.getOrDefault(true))
            }
            orphans.forEach { repo.removeDownload(it.id) }
        }
    }

    // 存储分析用：返回所有已完成任务中本地文件的真实磁盘占用总和。
    suspend fun localFilesTotalBytes(): Long = withContext(Dispatchers.IO) {
        downloads.value
            .filter { it.status == STATUS_COMPLETED && !it.localPath.isNullOrBlank() }
            .sumOf { item ->
                runCatching { File(item.localPath!!).takeIf { it.exists() }?.length() ?: 0L }
                    .getOrDefault(0L)
            }
    }

    // --- Uploads ---

    fun createUpload(uri: Uri, displayName: String, size: Long, mimeType: String, categoryId: String, title: String, onDone: (Boolean) -> Unit) {
        val user = currentUser.value
        viewModelScope.launch {
            val task = UploadTask(
                fileName = displayName,
                fileSize = size,
                categoryId = categoryId,
                uri = uri.toString(),
                status = STATUS_QUEUED
            )
            repo.upsertUpload(task)
            val resource = ResourceItem(
                title = title.ifBlank { displayName },
                categoryId = categoryId,
                fileName = displayName,
                fileSize = size,
                mimeType = mimeType,
                uri = uri.toString(),
                uploaderId = user?.id ?: "",
                uploaderName = user?.nickname ?: "未知用户"
            )
            repo.addResource(resource)
            notify("已开始上传：$displayName")
            onDone(true)
            simulateUpload(task)
        }
    }

    private suspend fun simulateUpload(task: UploadTask) {
        repo.upsertUpload(task.copy(status = STATUS_RUNNING, progress = 5))
        val application = getApplication<Application>()
        try {
            application.contentResolver.openInputStream(Uri.parse(task.uri))?.use { input ->
                val buffer = ByteArray(64 * 1024)
                var read: Int
                var total = 0L
                var lastPercent = 5
                while (input.read(buffer).also { read = it } > 0) {
                    total += read
                    val percent = if (task.fileSize > 0) ((total * 100) / task.fileSize).toInt() else 100
                    if (percent - lastPercent >= 5) {
                        lastPercent = percent
                        repo.upsertUpload(task.copy(status = STATUS_RUNNING, progress = percent.coerceIn(0, 100)))
                    }
                }
            }
            repo.upsertUpload(task.copy(status = STATUS_COMPLETED, progress = 100))
            notify("上传完成：${task.fileName}")
        } catch (t: Throwable) {
            repo.upsertUpload(task.copy(status = STATUS_FAILED))
            notify("上传失败：${t.message ?: "未知错误"}")
        }
    }

    fun removeUpload(id: String) {
        viewModelScope.launch { repo.removeUpload(id) }
    }

    // --- Settings ---

    fun setTheme(theme: String) = viewModelScope.launch { repo.updateSettings { it.copy(theme = theme) } }
    fun setFontSize(size: String) = viewModelScope.launch { repo.updateSettings { it.copy(fontSize = size) } }
    // 弹窗模糊效果开关。
    fun setDialogBlur(enabled: Boolean) = viewModelScope.launch { repo.updateSettings { it.copy(dialogBlur = enabled) } }
    // 弹窗样式：默认（白卡）/ 高斯模糊（玻璃）。
    fun setDialogStyle(style: String) = viewModelScope.launch { repo.updateSettings { it.copy(dialogStyle = style) } }
    // 按钮颜色：黑色（默认）/ 蓝色（恢复跟随主题）。
    fun setAccentColor(color: String) = viewModelScope.launch { repo.updateSettings { it.copy(accentColor = accentColorOf(color)) } }
    // 导航栏样式：默认（白色卡片、不悬浮、不显示文字）/ 悬浮底栏。
    fun setNavStyle(style: String) = viewModelScope.launch { repo.updateSettings { it.copy(navStyle = navStyleOf(style)) } }
    fun setNotifications(enabled: Boolean) = viewModelScope.launch { repo.updateSettings { it.copy(downloadNotifications = enabled) } }
    fun setDownloadDirectory(path: String) = viewModelScope.launch { repo.updateSettings { it.copy(downloadDirectory = path) } }
    fun setDownloadThreads(value: Int) = viewModelScope.launch { repo.updateSettings { it.copy(downloadThreads = value) } }
    fun setSimultaneousTasks(value: Int) = viewModelScope.launch { repo.updateSettings { it.copy(simultaneousTasks = value) } }
    fun setBackgroundManager(enabled: Boolean) = viewModelScope.launch { repo.updateSettings { it.copy(backgroundManager = enabled) } }
    fun setWarnCellular(enabled: Boolean) = viewModelScope.launch { repo.updateSettings { it.copy(warnCellular = enabled) } }
    fun setAutoCategorize(enabled: Boolean) = viewModelScope.launch { repo.updateSettings { it.copy(autoCategorize = enabled) } }
    fun setDaySpeedLimit(kbps: Int) = viewModelScope.launch { repo.updateSettings { it.copy(daySpeedKbps = kbps) } }
    fun setNightSpeedLimit(kbps: Int) = viewModelScope.launch { repo.updateSettings { it.copy(nightSpeedKbps = kbps) } }
    fun setNightWindow(startHour: Int, endHour: Int) = viewModelScope.launch {
        repo.updateSettings { it.copy(nightStartHour = startHour, nightEndHour = endHour) }
    }
    fun setWebDavConfig(url: String, user: String, pass: String, remoteDir: String) = viewModelScope.launch {
        repo.updateSettings {
            it.copy(webdavUrl = url, webdavUser = user, webdavPass = pass, webdavRemoteDir = remoteDir)
        }
    }
    fun setAllowSelfSignedCert(enabled: Boolean) = viewModelScope.launch {
        repo.updateSettings { it.copy(allowSelfSignedCert = enabled) }
    }

    // 硬件解码开关：true=优先硬解并可自动回退软解；false=强制软解。
    fun setHardwareDecoding(enabled: Boolean) = viewModelScope.launch {
        repo.updateSettings { it.copy(hardwareDecoding = enabled) }
        // 镜像到播放器侧存储：PlayerActivity 拿不到 ViewModel，只能从那里同步读。
        // 其余档位沿用当前值，避免覆盖。
        PlaybackSettingsStore.mirror(
            getApplication(),
            hardwareDecoding = enabled,
            videoEnhance = settings.value.videoEnhance,
            skipIntroOutro = settings.value.skipIntroOutro,
            autoPip = settings.value.autoPip
        )
    }

    // 画质增强档位，取值见 VIDEO_ENHANCE_* 常量。
    fun setVideoEnhance(level: String) = viewModelScope.launch {
        repo.updateSettings { it.copy(videoEnhance = level) }
        PlaybackSettingsStore.mirror(
            getApplication(),
            hardwareDecoding = settings.value.hardwareDecoding,
            videoEnhance = level,
            skipIntroOutro = settings.value.skipIntroOutro,
            autoPip = settings.value.autoPip
        )
    }

    // 自动跳过片头/片尾开关。标记数据与开关分离：标记永久保留，开关只控自动跳。
    fun setSkipIntroOutro(enabled: Boolean) = viewModelScope.launch {
        repo.updateSettings { it.copy(skipIntroOutro = enabled) }
        PlaybackSettingsStore.mirror(
            getApplication(),
            hardwareDecoding = settings.value.hardwareDecoding,
            videoEnhance = settings.value.videoEnhance,
            skipIntroOutro = enabled,
            autoPip = settings.value.autoPip
        )
    }

    // 自动进入画中画开关。切到后台时若正在播放，自动进入系统画中画小窗。
    fun setAutoPip(enabled: Boolean) = viewModelScope.launch {
        repo.updateSettings { it.copy(autoPip = enabled) }
        PlaybackSettingsStore.mirror(
            getApplication(),
            hardwareDecoding = settings.value.hardwareDecoding,
            videoEnhance = settings.value.videoEnhance,
            skipIntroOutro = settings.value.skipIntroOutro,
            autoPip = enabled
        )
    }

    // 追番更新提醒开关。
    //
    // 关掉时同时取消后台周期任务：只改一个布尔值的话，Worker 每 6 小时
    // 照样会被系统唤醒、启动进程、读设置、发现关着再退出 —— 纯浪费电。
    fun setAnimeUpdateNotify(enabled: Boolean) = viewModelScope.launch {
        repo.updateSettings { it.copy(animeUpdateNotify = enabled) }
        val app = getApplication<Application>()
        if (enabled) AnimeUpdateWorker.schedule(app) else AnimeUpdateWorker.cancel(app)
    }

    // 侧滑返回开关。默认关。
    //
    // 开启后所有可返回的页面支持从屏幕右缘左拖跟手返回，
    // 拖动热区按本机屏幕圆角做弧形适配。纯 UI 行为，不需要调度任何后台任务。
    fun setSwipeBack(enabled: Boolean) = viewModelScope.launch {
        repo.updateSettings { it.copy(swipeBack = enabled) }
    }

    // 启动时的追番检查（每次进程只跑一次）。
    //
    // 与后台周期任务互补：周期任务最快也要 6 小时才第一次跑，用户刚打开 App
    // 时想要的立刻反馈就靠这里。用 CAS 守卫是因为 ViewModel 可能被多次创建
    // （配置变更等），没有守卫会重复检查、重复发通知。
    private fun checkAnimeUpdatesOnLaunch() {
        if (!launchCheckGuard.compareAndSet(false, true)) return
        // 用 getApplication<Application>() 而不是 this.application：
        // 当前 AndroidX Lifecycle 版本把 AndroidViewModel.application 收成了 private。
        val app: Application = getApplication()
        viewModelScope.launch {
            val enabled = runCatching { repo.settings.first().animeUpdateNotify }.getOrDefault(false)
            if (!enabled) return@launch
            val updated = runCatching { AnimeUpdateChecker.checkAll(app) }
                .getOrDefault(emptyList())
            if (updated.isNotEmpty()) {
                runCatching { AnimeNotifier.notifyUpdates(app, updated) }
            }
        }
    }

    // 启动时把主设置里的播放相关字段镜像一次。
    //
    // 场景：用户升级 App 后首次启动，或曾经在旧版本改过设置——
    // 此时 `playback_settings` 还是空的，播放器会读到默认值。
    // 这里在 VM 初始化时同步一次，保证两侧一致。
    private fun syncPlaybackSettings() = viewModelScope.launch {
        val s = settings.first()
        PlaybackSettingsStore.mirror(
            getApplication(),
            hardwareDecoding = s.hardwareDecoding,
            videoEnhance = s.videoEnhance,
            skipIntroOutro = s.skipIntroOutro,
            autoPip = s.autoPip
        )
    }

    // --- WebDAV 双向传输（批次 B） ---

    // 文件选择请求通道。
    //
    // Compose 里的 launcher 只能挂在 Activity/Composable 上，VM 拿不到，
    // 所以用「计数器 + 回调」的方式：UI 请求选择时计数 +1（触发 UI 的
    // LaunchedEffect 去拉起系统面板），面板选完后把 uri 交回 deliverPickedUri。
    private val _uploadPickRequest = kotlinx.coroutines.flow.MutableStateFlow(0)
    val uploadPickRequest: kotlinx.coroutines.flow.StateFlow<Int> = _uploadPickRequest

    private var uploadPickCallback: ((Uri?) -> Unit)? = null

    fun requestUploadPick(onPicked: (Uri?) -> Unit) {
        // 丢弃上一个未完成的请求，避免回调错位到旧的上传流程
        uploadPickCallback = onPicked
        _uploadPickRequest.value += 1
    }

    // 由 UI 的选择器回调调用，把选中的 uri 交回给等待者。
    fun deliverPickedUri(uri: Uri?) {
        val cb = uploadPickCallback
        uploadPickCallback = null
        cb?.invoke(uri)
    }



    // 相对目录 + 文件名 → 远程路径。
    private fun remotePathOf(dir: String, name: String): String {
        val d = dir.trim('/')
        return if (d.isEmpty()) name else "$d/$name"
    }

    // 从 content uri 查显示名。
    private fun queryDisplayName(uri: Uri): String? = runCatching {
        val app = getApplication<Application>()
        app.contentResolver.query(uri, null, null, null, null)?.use { c ->
            val idx = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && c.moveToFirst()) c.getString(idx) else null
        }
    }.getOrNull()

    companion object {
        private const val DONE_CHANNEL_ID = "download_done"
        private const val DONE_NOTIFY_ID = 1001
        private const val PROGRESS_CHANNEL_ID = "download_progress"
        private const val PROGRESS_NOTIFY_ID = 1002

        // 通知栏文案用的紧凑速率格式（如 "12.4 MB/s"）。
        fun formatSpeedShort(bps: Long): String {
            if (bps <= 0L) return ""
            val units = listOf("B/s", "KB/s", "MB/s", "GB/s")
            var value = bps.toDouble()
            var idx = 0
            while (value >= 1024 && idx < units.lastIndex) {
                value /= 1024
                idx++
            }
            return if (idx == 0) "$bps ${units[0]}" else String.format("%.1f %s", value, units[idx])
        }

        // 通知栏文案用的紧凑体积格式（如 "48.2 MB"）。
        fun formatBytes(bytes: Long): String {
            if (bytes <= 0L) return "0 B"
            val units = listOf("B", "KB", "MB", "GB", "TB")
            var value = bytes.toDouble()
            var idx = 0
            while (value >= 1024 && idx < units.lastIndex) {
                value /= 1024
                idx++
            }
            return if (idx == 0) "$bytes B" else String.format("%.1f %s", value, units[idx])
        }
    }
}

// BT/磁力解析流程的 UI 状态（首页 BT 卡片 → 文件选择面板）。
sealed interface BtResolveState {
    data object Idle : BtResolveState
    data object Loading : BtResolveState
    data class Ok(val meta: com.duck.acg.data.bt.BtMeta, val magnet: String) : BtResolveState
    data class Error(val message: String) : BtResolveState
}
