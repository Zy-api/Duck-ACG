package com.duck.acg.data.dlna

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

// 投屏编排层：把「发现设备 → 起本地服务 → 推送地址 → 控制播放」串成一条链路。
//
// 新增。
//
// 之所以做成进程级单例：投屏页在 MainActivity，播放页在独立的 PlayerActivity，
// 两个界面都要读同一份投屏状态（顶栏按钮要不要变色、当前投给了谁）。
// 用 StateFlow 做单一数据源，跨 Activity 自然同步。
object CastManager {

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    private val _state = MutableStateFlow<CastState>(CastState.Idle)
    val state: StateFlow<CastState> = _state.asStateFlow()

    private var controller: DlnaController? = null
    private var pollJob: Job? = null

    // 投屏成功后回调：让宿主暂停手机端播放，避免双端同时出声。
    var onCastStarted: (() -> Unit)? = null

    // 投屏结束后回调：宿主可选择恢复手机端播放。
    var onCastStopped: (() -> Unit)? = null

    // 开始投屏。
    //
    // @param source 视频源。调用方根据 URL 形态决定是本地文件还是远程流
    // @param title  视频标题，会显示在电视上
    fun startCast(context: Context, device: DlnaDevice, source: LocalMediaServer.MediaSource, title: String) {
        scope.launch {
            _state.value = CastState.Connecting(device.friendlyName)

            // 1) 起本地服务（已在跑就直接复用）
            val app = context.applicationContext
            if (!LocalMediaServer.isRunning) {
                val ok = withContext(Dispatchers.IO) { LocalMediaServer.start(app) }
                if (!ok) {
                    fail("无法启动本地投屏服务，请确认已连接 WiFi")
                    return@launch
                }
            }

            // 2) 注册资源，拿到电视能访问的地址
            val name = displayName(source, title)
            val localUrl = LocalMediaServer.register(name, source)
            if (localUrl.isBlank()) {
                fail("投屏地址生成失败")
                return@launch
            }

            // 3) 指挥电视播放
            val mime = LocalMediaServer.mimeOf(name)
            val ctl = DlnaController(device)
            val ok = withContext(Dispatchers.IO) { ctl.playUrl(localUrl, title, mime) }
            if (!ok) {
                stopLocalServer()
                fail("电视拒绝了播放请求，可尝试重启电视或换一台设备")
                return@launch
            }

            controller = ctl
            _state.value = CastState.Casting(device, title, null)
            onCastStarted?.invoke()
            startPolling(ctl)
        }
    }

    // 暂停 / 继续（电视端）。
    fun togglePlayPause() {
        val ctl = controller ?: return
        val cur = _state.value as? CastState.Casting ?: return
        scope.launch {
            if (cur.transport?.isPlaying == true) {
                withContext(Dispatchers.IO) { ctl.pause() }
            } else {
                withContext(Dispatchers.IO) { ctl.play() }
            }
        }
    }

    // 拖动电视端进度。
    fun seekTo(positionMs: Long) {
        val ctl = controller ?: return
        scope.launch { withContext(Dispatchers.IO) { ctl.seek(positionMs) } }
    }

    // 结束投屏：停电视、关本地服务、恢复状态。
    fun stop(context: Context? = null) {
        val ctl = controller
        controller = null
        pollJob?.cancel()
        pollJob = null
        _state.value = CastState.Idle

        scope.launch {
            ctl?.let { withContext(Dispatchers.IO) { runCatching { it.stop() } } }
            stopLocalServer()
            onCastStopped?.invoke()
        }
    }

    // 清掉失败提示，回到 Idle（避免提示一直挂着）。
    fun clearError() {
        if (_state.value is CastState.Failed) _state.value = CastState.Idle
    }


    // 每 2 秒问一次电视的状态，用于 UI 上「暂停/播放」按钮的显隐与进度显示。
    private fun startPolling(ctl: DlnaController) {
        pollJob?.cancel()
        pollJob = scope.launch {
            while (isActive) {
                delay(2000)
                val cur = _state.value as? CastState.Casting ?: break
                val transport = runCatching {
                    withContext(Dispatchers.IO) { ctl.getPositionInfo() }
                }.getOrNull() ?: continue

                // 电视自己播完了 / 被遥控器停了：同步结束投屏
                if (transport.transportState == "STOPPED" && cur.transport != null) {
                    stop()
                    break
                }
                _state.value = cur.copy(transport = transport)
            }
        }
    }

    private fun stopLocalServer() {
        runCatching { LocalMediaServer.stop() }
    }

    private fun fail(message: String) {
        _state.value = CastState.Failed(message)
    }

    // 根据 URL 形态挑一个带合适扩展名的名字。
    //
    // 不少电视靠 URL 后缀猜容器格式，名字里没有 `.mp4/.m3u8` 会拒播。
    private fun displayName(source: LocalMediaServer.MediaSource, title: String): String {
        val safeTitle = title.replace(Regex("[\\\\/:*?\"<>|]"), "_").take(60).ifBlank { "video" }
        return when (source) {
            is LocalMediaServer.MediaSource.LocalFile -> {
                val ext = source.file.extension.ifBlank { "mp4" }
                // 已经是标准扩展名就沿用，否则统一按 mp4 处理
                "$safeTitle.${ext.lowercase()}"
            }
            is LocalMediaServer.MediaSource.Remote -> {
                val ext = source.url.substringBefore('?').substringAfterLast('.', "")
                    .takeIf { it.length in 2..5 && it.all(Char::isLetterOrDigit) }
                    ?: if (source.isHls) "m3u8" else "mp4"
                "$safeTitle.$ext"
            }
        }
    }

    // 把播放器的 path/URL + 请求头包装成 [LocalMediaServer.MediaSource]。
    //
    // 这个判断放在这里而不是各调用点，是为了让「本地文件 / 远程直链」的分流只写一次。
    fun sourceOf(path: String, headers: Map<String, String>): LocalMediaServer.MediaSource? {
        if (path.isBlank()) return null

        // 本地文件：绝对路径 / file:// / content://
        if (!path.startsWith("http://", true) && !path.startsWith("https://", true)) {
            val file = when {
                path.startsWith("content://") -> return null // SAF 文件暂不支持（需流式转发，且无法 Range）
                path.startsWith("file://") -> runCatching { File(Uri.parse(path).path ?: "") }.getOrNull()
                else -> File(path)
            }
            return file?.takeIf { it.exists() }?.let { LocalMediaServer.MediaSource.LocalFile(it) }
        }

        val isHls = path.contains(".m3u8", true)
        return LocalMediaServer.MediaSource.Remote(path, headers, isHls)
    }
}
