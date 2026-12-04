package com.duck.acg.ui.screens

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.duck.acg.data.DownloadItem
import com.duck.acg.ui.AppDialog
import com.duck.acg.ui.AppText
import com.duck.acg.ui.formatFileSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

// 预览时文本文件最多读取的字节数，避免超大日志把内存吃满。
private const val MAX_TEXT_PREVIEW_BYTES = 256 * 1024

// 可应用内预览的文件类型分类。
enum class PreviewKind { IMAGE, VIDEO, AUDIO, TEXT, NONE }

fun previewKindOf(mimeType: String, fileName: String): PreviewKind {
    val mime = mimeType.lowercase()
    val ext = fileName.substringAfterLast('.', "").lowercase()
    return when {
        mime.startsWith("image/") -> PreviewKind.IMAGE
        mime.startsWith("video/") -> PreviewKind.VIDEO
        mime.startsWith("audio/") -> PreviewKind.AUDIO
        mime.startsWith("text/") -> PreviewKind.TEXT
        ext in setOf("txt", "md", "log", "json", "xml", "csv", "kt", "java", "js", "html") ->
            PreviewKind.TEXT
        else -> PreviewKind.NONE
    }
}

// 构造分享用的 Intent（FileProvider + ACTION_SEND）。
fun buildShareIntent(context: Context, item: DownloadItem, mimeType: String): Intent? {
    val path = item.localPath ?: return null
    val file = File(path)
    if (!file.exists()) return null
    val uri = runCatching {
        androidx.core.content.FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
    }.getOrNull() ?: return null
    return Intent(Intent.ACTION_SEND).apply {
        type = mimeType
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_SUBJECT, item.title)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
}

fun shareDownloadedFile(
    context: Context,
    item: DownloadItem,
    mimeType: String,
    onToast: ((String) -> Unit)? = null
) {
    val intent = buildShareIntent(context, item, mimeType)
    if (intent == null) {
        onToast?.invoke("本地文件不存在")
            ?: android.widget.Toast.makeText(context, "本地文件不存在", android.widget.Toast.LENGTH_SHORT).show()
        return
    }
    runCatching {
        context.startActivity(Intent.createChooser(intent, "分享到"))
    }.onFailure {
        onToast?.invoke("没有可用的分享目标")
            ?: android.widget.Toast.makeText(context, "没有可用的分享目标", android.widget.Toast.LENGTH_SHORT).show()
    }
}

// 应用内文件预览弹窗。
// 图片 / 文本走 Compose 原生渲染；视频交给 TextureView + MediaPlayer 承载 ——
// 不引入额外播放器依赖，保持包体积。
// （注意：不能用 VideoView——它内部是 SurfaceView，不参与 Compose 的
// 透明度动画，弹窗淡出时视频会原地消失，速度和弹窗对不上。）
//
// 交互（按用户要求）：
// - 弹窗内不放分享按钮（分享在下载列表卡片上）
// - 没有关闭按钮：点击弹窗外任意位置即可关闭
// - 唯一操作按钮是「用其他应用打开」：拉起系统选择面板，
// 可选文件管理器、MT 管理器等任意支持该类型的应用
// - 支持预览的类型直接展示预览内容，不支持就显示提示文案
// - 不放「用内置播放器打开」按钮（下载列表点卡片已直接进内置播放器）
//
// @param onPlayInApp 已废弃不再使用（内置播放器入口已按需求删除）
@Composable
fun FilePreviewDialog(
    item: DownloadItem,
    mimeType: String,
    onOpenWith: () -> Unit,
    onDismiss: () -> Unit,
    onPlayInApp: (() -> Unit)? = null
) {
    val kind = previewKindOf(mimeType, item.title)
    AppDialog(
        onDismissRequest = onDismiss,
        title = item.title,
        confirmLabel = "用其他应用打开",
        onConfirm = onOpenWith,
        confirmColor = MaterialTheme.colorScheme.primary,
        confirmCentered = true
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 100.dp, max = 320.dp),
                contentAlignment = Alignment.Center
            ) {
                when (kind) {
                    PreviewKind.IMAGE -> ImagePreview(item)
                    PreviewKind.VIDEO -> VideoPreview(item)
                    PreviewKind.AUDIO -> AudioPreview(item)
                    PreviewKind.TEXT -> TextPreview(item)
                    PreviewKind.NONE -> Text(
                        text = "该文件类型暂不支持应用内预览，\n可点击下方按钮用其他应用打开。",
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun ImagePreview(item: DownloadItem) {
    var bitmap by remember(item.id) { mutableStateOf<android.graphics.Bitmap?>(null) }
    var failed by remember(item.id) { mutableStateOf(false) }
    LaunchedEffect(item.id) {
        val path = item.localPath
        if (path.isNullOrBlank()) {
            failed = true
            return@LaunchedEffect
        }
        bitmap = withContext(Dispatchers.IO) {
            runCatching {
                // 先读尺寸，超过阈值就按 2 的幂降采样，避免大图 OOM
                val bounds = android.graphics.BitmapFactory.Options().apply {
                    inJustDecodeBounds = true
                }
                android.graphics.BitmapFactory.decodeFile(path, bounds)
                var sample = 1
                while (bounds.outWidth / sample > 2048 || bounds.outHeight / sample > 2048) {
                    sample *= 2
                }
                android.graphics.BitmapFactory.decodeFile(
                    path,
                    android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
                )
            }.getOrNull()
        }
        if (bitmap == null) failed = true
    }
    val bmp = bitmap
    when {
        failed -> Text("图片无法解码", fontSize = 14.sp, color = MaterialTheme.colorScheme.error)
        bmp == null -> CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.dp)
        else -> Image(
            bitmap = bmp.asImageBitmap(),
            contentDescription = item.title,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp)),
            contentScale = ContentScale.Fit
        )
    }
}

@Composable
private fun VideoPreview(item: DownloadItem) {
    val path = item.localPath
    if (path.isNullOrBlank() || !File(path).exists()) {
        Text("本地文件不存在", fontSize = 14.sp, color = MaterialTheme.colorScheme.error)
        return
    }
    // 视频宽高比：按实际视频调整容器高度（保持原 VideoView 的等比缩放行为）
    var aspect by remember(item.id) { mutableStateOf(16f / 9f) }
    // 用 TextureView 而非 VideoView（内部 SurfaceView）：TextureView 是普通
    // View 纹理渲染，参与 Compose 透明度/缩放动画 —— 弹窗淡出时视频跟着
    // 一起淡出，消失速度和弹窗一致。
    AndroidView(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(aspect)
            .clip(RoundedCornerShape(12.dp))
            .background(androidx.compose.ui.graphics.Color.Black),
        factory = { ctx ->
            android.view.TextureView(ctx).apply {
                var player: android.media.MediaPlayer? = null
                surfaceTextureListener =
                    object : android.view.TextureView.SurfaceTextureListener {
                        override fun onSurfaceTextureAvailable(
                            st: android.graphics.SurfaceTexture, width: Int, height: Int
                        ) {
                            player = android.media.MediaPlayer().apply {
                                runCatching {
                                    setDataSource(path)
                                    setSurface(android.view.Surface(st))
                                    isLooping = true
                                    // 静音自动播放，避免一打开就外放
                                    setVolume(0f, 0f)
                                    setOnPreparedListener { it.start() }
                                    setOnVideoSizeChangedListener { _, w, h ->
                                        if (w > 0 && h > 0) {
                                            aspect = w.toFloat() / h
                                        }
                                    }
                                    prepare()
                                }.onFailure {
                                    release()
                                }
                            }
                        }

                        override fun onSurfaceTextureSizeChanged(
                            st: android.graphics.SurfaceTexture, width: Int, height: Int
                        ) {
                        }

                        override fun onSurfaceTextureDestroyed(
                            st: android.graphics.SurfaceTexture
                        ): Boolean {
                            runCatching { player?.release() }
                            player = null
                            return true
                        }

                        override fun onSurfaceTextureUpdated(
                            st: android.graphics.SurfaceTexture
                        ) {
                        }
                    }
            }
        }
    )
}

@Composable
private fun AudioPreview(item: DownloadItem) {
    val path = item.localPath
    var playing by remember(item.id) { mutableStateOf(false) }
    var failed by remember(item.id) { mutableStateOf(false) }
    val player = remember(item.id) {
        if (path.isNullOrBlank() || !File(path).exists()) {
            failed = true
            null
        } else {
            runCatching {
                android.media.MediaPlayer().apply {
                    setDataSource(path)
                    prepare()
                }
            }.getOrElse {
                failed = true
                null
            }
        }
    }
    DisposableEffect(item.id) {
        onDispose { runCatching { player?.release() } }
    }
    if (failed || player == null) {
        Text("音频无法播放", fontSize = 14.sp, color = MaterialTheme.colorScheme.error)
        return
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(MaterialTheme.colorScheme.primary)
                .clickable {
                    if (playing) {
                        runCatching { player.pause() }
                        playing = false
                    } else {
                        runCatching {
                            if (!player.isPlaying) {
                                player.seekTo(0)
                                player.start()
                            }
                        }
                        playing = true
                    }
                }
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = if (playing) "暂停" else "播放",
                fontSize = 15.sp,
                color = MaterialTheme.colorScheme.onPrimary
            )
        }
    }
}

@Composable
private fun TextPreview(item: DownloadItem) {
    val path = item.localPath
    var content by remember(item.id) { mutableStateOf<String?>(null) }
    var truncated by remember(item.id) { mutableStateOf(false) }
    LaunchedEffect(item.id) {
        if (path.isNullOrBlank()) {
            content = ""
            return@LaunchedEffect
        }
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val file = File(path)
                if (file.length() > MAX_TEXT_PREVIEW_BYTES) truncated = true
                file.inputStream().use { input ->
                    val buffer = ByteArray(MAX_TEXT_PREVIEW_BYTES)
                    val read = input.read(buffer)
                    if (read > 0) String(buffer, 0, read, Charsets.UTF_8) else ""
                }
            }.getOrDefault("")
        }
        content = result
    }
    val text = content
    if (text == null) {
        CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.dp)
        return
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 260.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                .verticalScroll(rememberScrollState())
                .padding(10.dp)
        ) {
            Text(
                text = text.ifBlank { "(空文件)" },
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        if (truncated) {
            Spacer(Modifier.height(4.dp))
            AppText(
                text = "仅显示前 ${formatFileSize(MAX_TEXT_PREVIEW_BYTES.toLong())}，完整内容请到下载目录查看",
                size = 11f,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
