package com.duck.acg.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.material.icons.automirrored.rounded.ArrowForwardIos
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.InstallDesktop
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import com.duck.acg.data.DownloadProgress
import com.duck.acg.AppViewModel
import com.duck.acg.data.DownloadItem
import com.duck.acg.data.MediaKind
import com.duck.acg.data.MediaSourceKind
import com.duck.acg.data.ResourceItem
import com.duck.acg.data.STATUS_COMPLETED
import com.duck.acg.data.STATUS_FAILED
import com.duck.acg.data.STATUS_PAUSED
import com.duck.acg.data.STATUS_QUEUED
import com.duck.acg.data.STATUS_RUNNING
import com.duck.acg.ui.AppDialog
import com.duck.acg.ui.DownloadEmptyState
import com.duck.acg.ui.AppDivider
import com.duck.acg.ui.AppRowCard
import com.duck.acg.ui.AppText
import com.duck.acg.ui.BackTopBar
import com.duck.acg.ui.CenteredTopBar
import com.duck.acg.ui.EmptyState
import com.duck.acg.ui.ThemedOutlinedButton
import com.duck.acg.ui.formatFileSize
import com.duck.acg.ui.pressScaleClickable
import com.duck.acg.ui.theme.LocalAccentColor
import com.duck.acg.ui.theme.PageGray

// 下载卡片与其淡红删除底条共用的圆角，两边必须严格一致，否则左滑会露红角。
private val DownloadCardCorner = 8.dp

const val APK_MIME = "application/vnd.android.package-archive"

// BT 任务（目录）专用 mime，仅用于图标与徽章判定。
const val BT_MIME = "application/x-bittorrent"

fun guessMime(fileName: String): String {
    val ext = fileName.substringAfterLast('.', "").lowercase()
    return when (ext) {
        "apk" -> APK_MIME
        "jpg", "jpeg", "png", "gif", "webp", "bmp" -> "image/*"
        "mp4", "mkv", "avi", "mov", "webm" -> "video/*"
        "mp3", "wav", "flac", "aac", "m4a" -> "audio/*"
        "zip", "rar", "7z", "tar", "gz" -> "application/zip"
        "pdf" -> "application/pdf"
        "txt", "md", "log" -> "text/plain"
        else -> android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
            ?: "application/octet-stream"
    }
}

// 判定下载项类型：以磁盘上的真实文件名为准。
//
// 番剧单集的 title 是「光阴之外 第1集」这种不含扩展名的标题，
// 直接拿 title 猜 mime 只会得到 application/octet-stream，
// 于是下完的视频被判成「不支持应用内预览」，只能跳去别的 App 播。
// 落盘名却是「光阴之外 第1集.mp4」，扩展名一直都在，只是之前没用上。
fun mimeOfDownload(item: DownloadItem): String {
    // 1. 真实落盘文件名（唯一可靠来源）
    val stored = item.localPath
        ?.substringAfterLast('/')
        ?.substringAfterLast('\\')
        ?.takeIf { it.isNotBlank() }
    if (stored != null) {
        val m = guessMime(stored)
        if (m != "application/octet-stream") return m
    }
    // 2. 集名 / 标题兜底（有些条目 title 本身带 .mp4）
    listOfNotNull(item.episodeName, item.title).forEach { name ->
        val m = guessMime(name)
        if (m != "application/octet-stream") return m
    }
    // 3. 番剧单集必然是视频
    if (!item.seriesTitle.isNullOrBlank()) return "video/*"
    return "application/octet-stream"
}

fun fileTypeIcon(mimeType: String, fileName: String): androidx.compose.ui.graphics.vector.ImageVector = when {
    mimeType == BT_MIME -> Icons.Rounded.Folder
    mimeType == APK_MIME -> Icons.Rounded.Android
    mimeType.startsWith("image/") -> Icons.Rounded.Image
    mimeType.startsWith("video/") -> Icons.Rounded.Movie
    mimeType.startsWith("audio/") -> Icons.Rounded.MusicNote
    mimeType.contains("zip") || mimeType.contains("compressed") || mimeType.contains("rar") -> Icons.Rounded.FolderZip
    mimeType.startsWith("text/") -> Icons.Rounded.Description
    fileName.substringAfterLast('.', "").lowercase() in
        setOf("apk", "exe", "msi", "dmg", "deb") -> Icons.Rounded.InstallDesktop
    else -> Icons.AutoMirrored.Rounded.InsertDriveFile
}

// 用内置播放器打开（批次 A）。
//
// 判定：视频/音频类型且本地文件存在。不存在就退回系统打开流程 + 提示，
// 避免用户点了没反应也不知道为什么。
// 按真实文件解析出可播放的本地文件。
//
// 老任务的 localPath 可能是空的（fix271 之前入库的条目只记了状态没记路径），
// 但文件确实躺在下载目录里。这里按「剧名 集名」去几个候选目录里找，
// 避免明明下完了却提示「本地文件不存在」。
private fun resolvePlayableFile(
    context: android.content.Context,
    item: DownloadItem
): java.io.File? {
    item.localPath?.let { p ->
        val f = java.io.File(p)
        if (f.exists() && f.isFile) return f
    }
    val dirs = listOfNotNull(
        context.getExternalFilesDir(android.os.Environment.DIRECTORY_DOWNLOADS),
        java.io.File(context.filesDir, "downloads"),
        android.os.Environment.getExternalStoragePublicDirectory(
            android.os.Environment.DIRECTORY_DOWNLOADS
        )
    )
    val files = dirs.flatMap { d -> d.listFiles()?.toList().orEmpty() }
        .filter { it.isFile }
    if (files.isEmpty()) return null
    val stem = (item.episodeName?.takeIf { it.isNotBlank() }?.let { "${item.seriesTitle} $it" }
        ?: item.title).substringBeforeLast('.').trim()
    if (stem.isBlank()) return null
    return files.filter { it.name.substringBeforeLast('.').trim() == stem }
        .maxByOrNull { it.length() }
        ?: files.filter { it.name.startsWith(stem) }.maxByOrNull { it.length() }
}

fun playWithBuiltInPlayer(
    context: android.content.Context,
    item: DownloadItem,
    onToast: ((String) -> Unit)? = null
) {
    val file = resolvePlayableFile(context, item)
    if (file == null) {
        onToast?.invoke("本地文件不存在")
            ?: android.widget.Toast.makeText(context, "本地文件不存在", android.widget.Toast.LENGTH_SHORT).show()
        return
    }
    com.duck.acg.player.PlayerActivity.start(
        context = context,
        path = file.absolutePath,
        title = item.title
    )
}

// 该任务是否能用内置播放器打开（供 UI 决定按钮是否可点/可见）。
fun canPlayInApp(item: DownloadItem): Boolean {
    if (item.status != STATUS_COMPLETED) return false
    // 用真实落盘文件名判定类型，而不是无扩展名的 title。
    // 番剧单集标题是「光阴之外 第1集」，没有扩展名，旧逻辑会判成 octet-stream，
    // 于是下完的视频被当成「不支持预览」，只能跳去别的 App 播。
    val kind = previewKindOf(mimeOfDownload(item), item.localPath ?: item.title)
    if (kind != PreviewKind.VIDEO && kind != PreviewKind.AUDIO) return false
    val path = item.localPath
    // 有路径就必须真的存在（避免文件被清理后按钮仍可点）
    if (!path.isNullOrBlank()) return java.io.File(path).exists()
    // 无路径的老任务：番剧单集视为可播，真正播放时按剧名去下载目录找
    return !item.seriesTitle.isNullOrBlank() || !item.episodeName.isNullOrBlank()
}

fun openDownloadedFile(
    context: android.content.Context,
    item: DownloadItem,
    mimeType: String,
    onToast: ((String) -> Unit)? = null
) {
    val path = item.localPath
    if (path.isNullOrBlank()) {
        onToast?.invoke("本地文件不存在")
            ?: android.widget.Toast.makeText(context, "本地文件不存在", android.widget.Toast.LENGTH_SHORT).show()
        return
    }
    val file = java.io.File(path)
    if (!file.exists()) {
        onToast?.invoke("本地文件不存在")
            ?: android.widget.Toast.makeText(context, "本地文件不存在", android.widget.Toast.LENGTH_SHORT).show()
        return
    }
    runCatching {
        val uri = androidx.core.content.FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val intent = android.content.Intent(android.content.Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType)
            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(
            android.content.Intent.createChooser(intent, "打开文件")
        )
    }.onFailure {
        onToast?.invoke("没有可用的应用打开该文件")
            ?: android.widget.Toast.makeText(context, "没有可用的应用打开该文件", android.widget.Toast.LENGTH_SHORT).show()
    }
}

// 直接安装已下载的 APK（无需用户再选「打开方式」）。
//
// 走 PackageInstaller 的 ACTION_INSTALL_PACKAGE 意图，系统会拉起自家安装器，
// 不需要 REQUEST_INSTALL_PACKAGES 权限（那只有静默安装才要）。
// 失败则退回通用 ACTION_VIEW，并给出可读提示（多见于「未知来源」未放行）。
fun installApk(
    context: android.content.Context,
    item: DownloadItem,
    onToast: ((String) -> Unit)? = null
) {
    val path = item.localPath
    val file = if (path.isNullOrBlank()) null else java.io.File(path)
    if (file == null || !file.exists()) {
        onToast?.invoke("安装包不存在或已被删除")
            ?: android.widget.Toast.makeText(
                context, "安装包不存在或已被删除", android.widget.Toast.LENGTH_SHORT
            ).show()
        return
    }
    val uri = runCatching {
        androidx.core.content.FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
    }.getOrNull()
    if (uri == null) {
        onToast?.invoke("无法读取安装包")
            ?: android.widget.Toast.makeText(
                context, "无法读取安装包", android.widget.Toast.LENGTH_SHORT
            ).show()
        return
    }
    val ok = runCatching {
        val intent = android.content.Intent(android.content.Intent.ACTION_INSTALL_PACKAGE).apply {
            setData(uri)
            putExtra(android.content.Intent.EXTRA_NOT_UNKNOWN_SOURCE, true)
            putExtra(android.content.Intent.EXTRA_RETURN_RESULT, false)
            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }.isSuccess
    if (!ok) {
        // 个别 ROM 收不到 ACTION_INSTALL_PACKAGE，退回按 APK 类型通用打开
        runCatching {
            val intent = android.content.Intent(android.content.Intent.ACTION_VIEW).apply {
                setDataAndType(
                    uri,
                    "application/vnd.android.package-archive"
                )
                addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }.onFailure {
            onToast?.invoke("没有可用的安装器：请在系统设置里允许「安装未知应用」")
                ?: android.widget.Toast.makeText(
                    context,
                    "没有可用的安装器：请在系统设置里允许「安装未知应用」",
                    android.widget.Toast.LENGTH_LONG
                ).show()
        }
    }
}

private fun formatSpeed(bps: Long): String {
    if (bps <= 0L) return "0 B/s"
    val units = listOf("B/s", "KB/s", "MB/s", "GB/s")
    var value = bps.toDouble()
    var idx = 0
    while (value >= 1024 && idx < units.lastIndex) {
        value /= 1024
        idx++
    }
    return if (idx == 0) "${bps} B/s" else String.format("%.1f %s", value, units[idx])
}

private fun statusLabel(status: String): String = when (status) {
    STATUS_QUEUED -> "排队中"
    STATUS_RUNNING -> "下载中"
    STATUS_PAUSED -> "已暂停"
    STATUS_COMPLETED -> "已完成"
    STATUS_FAILED -> "下载失败"
    else -> status
}

@Composable
private fun DownloadActions(
    item: DownloadItem,
    mimeType: String,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onInstall: () -> Unit,
    onShare: () -> Unit
) {
    // 删除走「左滑卡片」；打开走「点卡片 → 预览弹窗 → 用其他应用打开」。
    // 完成态：APK = 分享 + 安装 竖排；其它类型 = 只有分享（居中）。
    when (item.status) {
        STATUS_RUNNING, STATUS_QUEUED -> IconButton(onClick = onPause) {
            Icon(
                imageVector = Icons.Rounded.Pause,
                contentDescription = "暂停",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }

        STATUS_PAUSED, STATUS_FAILED -> IconButton(onClick = onResume) {
            Icon(
                imageVector = Icons.Rounded.PlayArrow,
                contentDescription = "继续",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
        }

        STATUS_COMPLETED -> if (isApk(mimeType, item.title)) {
            Column(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                ShareButton(onClick = onShare)
                InstallButton(onClick = onInstall)
            }
        } else {
            ShareButton(onClick = onShare)
        }
    }
}

// 是否是可安装的 APK（按 MIME 或扩展名判定）。
fun isApk(mimeType: String, fileName: String): Boolean =
    mimeType == APK_MIME || fileName.substringAfterLast('.', "").equals("apk", true)

// 安装按钮：蓝色实心圆钮，只保留图标（文字去掉），与分享按钮同尺寸竖排。
@Composable
private fun InstallButton(onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(RoundedCornerShape(50))
            .background(MaterialTheme.colorScheme.primary)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Rounded.InstallMobile,
            contentDescription = "安装",
            tint = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.size(18.dp)
        )
    }
}

// 卡片上的圆形小按钮（34dp）：分享 / 删除共用，保证同高对齐成一排。
@Composable
private fun ShareButton(
    icon: ImageVector = Icons.Rounded.Share,
    contentDescription: String = "分享",
    tint: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurfaceVariant,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(RoundedCornerShape(50))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(17.dp)
        )
    }
}

// 一部剧的下载分组。
//
// @param title 剧名（= DownloadItem.seriesTitle）
// @param episodes 已按集序号升序（从小到大）排好
private data class EpisodeGroup(
    val title: String,
    val episodes: List<DownloadItem>
) {
    // 已完成集数。
    val doneCount: Int get() = episodes.count { it.status == STATUS_COMPLETED }
    // 正在下载/排队的集数。
    val activeCount: Int get() = episodes.count {
        it.status == STATUS_RUNNING || it.status == STATUS_QUEUED
    }
    // 失败集数。
    val failedCount: Int get() = episodes.count { it.status == STATUS_FAILED }
    // 分类卡片左侧封面：取第一集带封面的。
    val cover: String get() = episodes.firstOrNull { !it.coverUrl.isNullOrBlank() }?.coverUrl.orEmpty()
    // 总已下载字节 / 总字节（未知大小按 0 计）。
    val totalBytes: Long get() = episodes.sumOf { it.totalBytes }
    val transferredBytes: Long get() = episodes.sumOf { it.transferredBytes }
    // 整体进度 0f~1f（以集数为准，字节仅用于展示）。
    val progress: Float get() = if (episodes.isEmpty()) 0f else doneCount.toFloat() / episodes.size
}

// 下载管理页的分类卡片：长条圆角，左侧竖版封面，右侧剧名 + 已下几集 + 进度。
// 点进去是该剧的剧集列表（[EpisodeDetailList]）。
@Composable
private fun SeriesCard(
    group: EpisodeGroup,
    liveProgress: Map<String, DownloadProgress>,
    onClick: () -> Unit
) {
    AppRowCard(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(DownloadCardCorner)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .pressScaleClickable(onClick = onClick)
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 左侧：竖版封面（2:3 圆角矩形）
            // 封面尺寸 64x88 → 66x96（2:3 竖版比例），圆角与卡片一致 10dp。
            // 之前 AsyncImage 没 clip，图片按原始比例铺满盒子会被裁掉一截，
            // 圆角处还会露出直角 —— 这里 Surface 的 shape 兜住裁剪，图片严格 fillMaxSize。
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                shape = RoundedCornerShape(DownloadCardCorner),
                modifier = Modifier
                    .width(66.dp)
                    .height(96.dp)
                    .clip(RoundedCornerShape(DownloadCardCorner))
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (group.cover.isNotBlank()) {
                        com.duck.acg.ui.SkeletonCoverImage(
                            model = group.cover,
                            contentDescription = group.title,
                            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(DownloadCardCorner)),
                            corner = DownloadCardCorner
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Movie,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                AppText(
                    text = group.title,
                    size = 17f,
                    weight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1
                )
                Spacer(Modifier.height(6.dp))
                // 「共 N 集 · 已下载 M 集」+ 进行中/失败提示
                val summary = buildString {
                    append("共 ${group.episodes.size} 集")
                    append(" · 已下载 ${group.doneCount} 集")
                    if (group.activeCount > 0) append(" · ${group.activeCount} 集下载中")
                    if (group.failedCount > 0) append(" · ${group.failedCount} 集失败")
                }
                AppText(
                    text = summary,
                    size = 13f,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

// 剧集详情页：白色背景板，一行一集 —— 封面 + 剧名 + 第几集 + 播放按钮。
// 顺序由调用方保证（从小到大）。
@Composable
private fun EpisodeDetailList(
    group: EpisodeGroup,
    liveProgress: Map<String, DownloadProgress>,
    onPlay: (DownloadItem) -> Unit,
    onPause: (DownloadItem) -> Unit,
    onResume: (DownloadItem) -> Unit,
    onLongClick: (DownloadItem) -> Unit,
    onRequestDelete: (DownloadItem) -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items(group.episodes, key = { it.id }) { item ->
            EpisodeRow(
                item = item,
                live = liveProgress[item.id],
                onPlay = { onPlay(item) },
                onPause = { onPause(item) },
                onResume = { onResume(item) },
                onLongClick = { onLongClick(item) },
                onRequestDelete = { onRequestDelete(item) }
            )
        }
    }
}

// 单集行：白色长条卡片，左侧小封面，中间剧名 + 第几集，右侧播放/暂停按钮。
@Composable
private fun EpisodeRow(
    item: DownloadItem,
    live: DownloadProgress?,
    onPlay: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onLongClick: () -> Unit,
    onRequestDelete: () -> Unit
) {
    val transferred = live?.transferred ?: item.transferredBytes
    val total = live?.total?.takeIf { it > 0 } ?: item.totalBytes
    val rawFraction = when {
        item.status == STATUS_COMPLETED -> 1f
        total > 0L -> (transferred.toFloat() / total.toFloat()).coerceIn(0f, 1f)
        else -> (item.progress / 100f).coerceIn(0f, 1f)
    }
    // 进度只增不减：避免 live 闪烁 / 暂停回退导致百分比来回跳
    val progressAnim = remember(item.id) {
        Animatable(if (item.status == STATUS_COMPLETED) 1f else rawFraction)
    }
    LaunchedEffect(rawFraction) {
        if (rawFraction > progressAnim.value) progressAnim.animateTo(rawFraction, tween(220))
    }
    val shownFraction = if (item.status == STATUS_COMPLETED) 1f else progressAnim.value
    // 左滑删除，行为与 DownloadRow 一致
    val slideOffset = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val thresholdPx = with(LocalDensity.current) { 72.dp.toPx() }
    val maxPx = with(LocalDensity.current) { 96.dp.toPx() }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(DownloadCardCorner))
            .pointerInput(item.id) {
                detectHorizontalDragGestures(
                    onDragStart = { },
                    onDragEnd = {
                        val offset = slideOffset.value
                        scope.launch { slideOffset.animateTo(0f, tween(180)) }
                        if (offset < -thresholdPx) onRequestDelete()
                    },
                    onDragCancel = { scope.launch { slideOffset.animateTo(0f, tween(180)) } },
                    onHorizontalDrag = { _, dragAmount ->
                        val next = (slideOffset.value + dragAmount).coerceIn(-maxPx, 0f)
                        scope.launch { slideOffset.snapTo(next) }
                    }
                )
            }
    ) {
        // 淡红底条与卡片同圆角（8dp）：原来是直角 Box，
        // 滑动时会从白卡片圆角外露出一小截直角红边。
        Box(
            modifier = Modifier
                .matchParentSize()
                .clip(RoundedCornerShape(DownloadCardCorner))
                .background(MaterialTheme.colorScheme.error.copy(alpha = 0.12f)),
            contentAlignment = Alignment.CenterEnd
        ) {
            Row(
                modifier = Modifier.padding(end = 22.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Delete,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                AppText(text = "删除", size = 14f, color = MaterialTheme.colorScheme.error)
            }
        }

        AppRowCard(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { translationX = slideOffset.value },
            shape = RoundedCornerShape(DownloadCardCorner)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .combinedClickable(
                        onClick = { if (item.status == STATUS_COMPLETED) onPlay() },
                        onLongClick = onLongClick
                    )
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // 左侧封面：优先用剧封面，其次类型图标
                // 56x56 正方形裁竖版海报会切掉上下大半，看着像「显示不全」。
                // 圆角 16dp，与卡片一致。
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    shape = RoundedCornerShape(DownloadCardCorner),
                    modifier = Modifier
                        .width(56.dp)
                        .height(76.dp)
                        .clip(RoundedCornerShape(DownloadCardCorner))
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        if (!item.coverUrl.isNullOrBlank()) {
                            com.duck.acg.ui.SkeletonCoverImage(
                                model = item.coverUrl,
                                contentDescription = null,
                                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(DownloadCardCorner)),
                                corner = DownloadCardCorner
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Movie,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    AppText(
                        text = item.seriesTitle.orEmpty(),
                        size = 15f,
                        weight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                    Spacer(Modifier.height(3.dp))
                    AppText(
                        text = item.episodeName ?: item.title,
                        size = 14f,
                        weight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(3.dp))
                    val percent = (shownFraction * 100).toInt().coerceIn(0, 100)
                    AppText(
                        text = when (item.status) {
                            STATUS_RUNNING -> "下载中 $percent%"
                            STATUS_PAUSED -> "已暂停 $percent%"
                            STATUS_COMPLETED -> "已完成"
                            else -> statusLabel(item.status)
                        },
                        size = 12f,
                        color = when (item.status) {
                            STATUS_FAILED -> MaterialTheme.colorScheme.error
                            STATUS_RUNNING -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                    if (item.status == STATUS_RUNNING || item.status == STATUS_QUEUED || item.status == STATUS_PAUSED) {
                        Spacer(Modifier.height(6.dp))
                        LinearProgressIndicator(
                            progress = { shownFraction },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                // 右侧按钮：已完成 → 播放；下载中 → 暂停；暂停/失败 → 继续
                when (item.status) {
                    STATUS_COMPLETED -> IconButton(onClick = onPlay) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = "播放",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    STATUS_RUNNING, STATUS_QUEUED -> IconButton(onClick = onPause) {
                        Icon(
                            imageVector = Icons.Rounded.Pause,
                            contentDescription = "暂停",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    else -> IconButton(onClick = onResume) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = "继续",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DownloadRow(
    item: DownloadItem,
    mimeType: String,
    live: DownloadProgress?,
    onClick: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onInstall: () -> Unit,
    onShare: () -> Unit,
    onRequestDelete: () -> Unit,
    onLongClick: () -> Unit = {}
) {
    val transferred = live?.transferred ?: item.transferredBytes
    val total = live?.total?.takeIf { it > 0 } ?: item.totalBytes
    val isBt = MediaSourceKind.parse(item.kind) == MediaKind.BT
    val displaySpeed by animateFloatAsState(
        targetValue = (live?.speedBps ?: 0L).toFloat(),
        animationSpec = tween(durationMillis = 420),
        label = "downloadSpeed"
    )
    // 左滑删除：卡片跟着手指向左平移（最多 -96dp），松手过阈值就弹确认框并回弹
    val slideOffset = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val thresholdPx = with(LocalDensity.current) { 72.dp.toPx() }
    val maxPx = with(LocalDensity.current) { 96.dp.toPx() }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(DownloadCardCorner))
            .pointerInput(item.id) {
                detectHorizontalDragGestures(
                    onDragStart = { },
                    onDragEnd = {
                        // 松手：拖过阈值就弹删除确认，然后回弹归位
                        val offset = slideOffset.value
                        scope.launch { slideOffset.animateTo(0f, tween(180)) }
                        if (offset < -thresholdPx) onRequestDelete()
                    },
                    onDragCancel = {
                        scope.launch { slideOffset.animateTo(0f, tween(180)) }
                    },
                    onHorizontalDrag = { _, dragAmount ->
                        // 只允许向左拉（负方向），向右最多回到 0
                        val next = (slideOffset.value + dragAmount).coerceIn(-maxPx, 0f)
                        scope.launch { slideOffset.snapTo(next) }
                    }
                )
            }
    ) {
        // 底层：滑动时露出的红色「删除」提示条
        // 淡红底条与卡片同圆角（8dp）：原来是直角 Box，
        // 滑动时会从白卡片圆角外露出一小截直角红边。
        Box(
            modifier = Modifier
                .matchParentSize()
                .clip(RoundedCornerShape(DownloadCardCorner))
                .background(MaterialTheme.colorScheme.error.copy(alpha = 0.12f)),
            contentAlignment = Alignment.CenterEnd
        ) {
            Row(
                modifier = Modifier.padding(end = 22.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Delete,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                AppText(
                    text = "删除",
                    size = 14f,
                    weight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }

        AppRowCard(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { translationX = slideOffset.value },
            shape = RoundedCornerShape(DownloadCardCorner)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    // 点击：已完成项进入应用内预览（BT 是目录，不预览）；
                    // 长按：始终可用，打开任务操作菜单（置顶 / 单任务线程数）。
                    // 注意 enabled 不能只按「已完成」判定，否则排队中的任务长按无效，
                    // 而置顶恰恰只对排队中的任务有意义。
                    .combinedClickable(
                        onClick = { if (item.status == STATUS_COMPLETED && !isBt) onClick() },
                        onLongClick = { onLongClick() }
                    )
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                shape = RoundedCornerShape(DownloadCardCorner),
                modifier = Modifier.size(52.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = fileTypeIcon(mimeType, item.title),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                AppText(
                    text = item.title,
                    size = 17f,
                    weight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1
                )
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (isBt) {
                        // BT 徽章
                        Box(
                            modifier = Modifier
                                .background(
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                    RoundedCornerShape(5.dp)
                                )
                                .padding(horizontal = 5.dp, vertical = 1.dp)
                        ) {
                            AppText(
                                text = "BT",
                                size = 10f,
                                weight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Spacer(Modifier.width(6.dp))
                    }
                    AppText(
                        text = statusLabel(item.status),
                        size = 13f,
                        color = if (item.status == STATUS_FAILED) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                    Spacer(Modifier.width(8.dp))
                    AppText(
                        text = "${formatFileSize(transferred)} / ${formatFileSize(total)}",
                        size = 13f,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (item.status == STATUS_RUNNING) {
                    Spacer(Modifier.height(2.dp))
                    val peers = live?.activeThreads ?: 0
                    AppText(
                        text = if (isBt && peers > 0) {
                            "${formatSpeed(displaySpeed.toLong())} · ${peers} 个节点"
                        } else {
                            formatSpeed(displaySpeed.toLong())
                        },
                        size = 13f,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                item.error?.let { error ->
                    Spacer(Modifier.height(4.dp))
                    AppText(text = error, size = 12f, color = MaterialTheme.colorScheme.error)
                }
            }
            DownloadActions(
                item = item,
                mimeType = mimeType,
                onPause = onPause,
                onResume = onResume,
                onInstall = onInstall,
                onShare = onShare
            )
            }
        }
    }
}

@Composable
fun DownloadsScreen(
    vm: AppViewModel,
    onBack: (() -> Unit)? = null,
    // 分层返回注册器：剧集详情页按返回/侧滑时先回列表，再退整页。
    registerBackAction: ((() -> Boolean) -> Unit)? = null,
    // 侧滑返回开关（跟随设置）。关掉时由页内 BackHandler 接管系统返回。
    swipeBackEnabled: Boolean = true
) {
    val downloads by vm.downloads.collectAsState()
    val resources by vm.resources.collectAsState()
    val liveProgress by vm.liveProgress.collectAsState()
    val context = LocalContext.current

    var showClearAll by remember { mutableStateOf(false) }
    var deleteLocalFiles by remember { mutableStateOf(false) }

    // 待删除的单个任务（左滑或点删除按钮触发确认弹窗）
    var pendingDelete by remember { mutableStateOf<DownloadItem?>(null) }
    var deleteItemLocalFile by remember { mutableStateOf(false) }
    // 预览中的条目
    var previewItem by remember { mutableStateOf<DownloadItem?>(null) }
    var showExport by remember { mutableStateOf(false) }
    var menuItem by remember { mutableStateOf<DownloadItem?>(null) }
    var showThreadPicker by remember { mutableStateOf<DownloadItem?>(null) }
    // 当前打开的「追番」分类（null = 列表页）。点分类卡片进来后是剧集列表。
    var openSeries by remember { mutableStateOf<String?>(null) }

    // 分层返回：详情页时返回键/侧滑手势 = 回列表页（true 已消费）；
    // 列表页返回 false，由外层关闭整个下载页。走 registerBackAction 注入，
    // 不在页内自建 BackHandler（会抢走侧滑跟手动画的事件流）。
    // 注意 key 不能带 openSeries：否则每次开关详情都会重新注册，
    // 而重注册发生在组合期，切换瞬间容易和手势收尾撞车（表现为直接退出整页）。
    LaunchedEffect(registerBackAction) {
        registerBackAction?.invoke {
            if (openSeries != null) { openSeries = null; true } else false
        }
    }
    // 侧滑返回关闭时（默认就是关的），系统返回键没有别的入口会
    // 告诉覆盖页「先退一层」——导航层的 BackHandler 会去弹「我的」页面，
    // 表现就是：在分类详情按返回，整个下载页被甩在原地、底下页面被弹掉，
    // 再按一下又冒出别的页面。现在页内 BackHandler 在「侧滑关闭」时接管
    // 全部返回：详情 → 回列表；列表 → 关闭下载页（走滑出动画）。
    // 侧滑开启时不注册它，返回键/手势都走 SwipeBackBox 的分层返回，
    // 避免抢走预侧滑的跟手事件。
    // 只要剧集详情开着，页内 BackHandler 就必须生效 —— 不论侧滑开关。
    //
    // 上一版条件是 `enabled = !swipeBackEnabled`：用户把「侧滑返回」打开后，
    // 页内处理器被注销，返回键交给外层 SwipeBackBox；而 SwipeBackBox 当时
    // 是"先整页滑出、再问页面要不要消化"，于是先闪到「我的」再弹回来。
    // 现在：
    // - 详情页 → 页内处理器直接置空 openSeries（只播内层列表的滑回动画）；
    // - 列表页 + 侧滑关 → 页内处理器关掉整个下载页；
    // - 列表页 + 侧滑开 → 交给 SwipeBackBox 播跟手滑出。
    androidx.activity.compose.BackHandler(
        enabled = openSeries != null || !swipeBackEnabled
    ) {
        if (openSeries != null) openSeries = null else onBack?.invoke()
    }

    val mimeByResource = remember(resources) { resources.associate { it.id to it.mimeType } }

    // 把「从播放页下载的番剧任务」按剧名折叠成分类；
    // 其余任务（网页直链 / BT / APK 等）仍按原样平铺。
    val episodeGroups = remember(downloads) {
        downloads.filter { !it.seriesTitle.isNullOrBlank() }
            .groupBy { it.seriesTitle.orEmpty() }
            .map { (name, items) ->
                EpisodeGroup(
                    title = name,
                    // 「从小到大」：按集序号升序；序号缺失的排最后，再按创建时间兜底
                    episodes = items.sortedWith(
                        compareBy({ if (it.episodeIndex > 0) it.episodeIndex else Int.MAX_VALUE },
                            { it.createdAt })
                    )
                )
            }
            // 分类之间：最近有更新的排前面，方便找刚下的那部
            .sortedByDescending { g -> g.episodes.maxOf { it.createdAt } }
    }
    val plainDownloads = remember(downloads) {
        downloads.filter { it.seriesTitle.isNullOrBlank() }
    }

    fun mimeOf(item: DownloadItem): String =
        if (MediaSourceKind.parse(item.kind) == MediaKind.BT) BT_MIME
        else {
            // 先看真实文件扩展名；拿不到再看资源表登记的类型，最后才看标题
            val byFile = mimeOfDownload(item)
            if (byFile != "application/octet-stream") byFile
            else mimeByResource[item.resourceId] ?: byFile
        }

    Column(
        modifier = Modifier
            .fillMaxSize()
            // 下载页底色 → 浅灰
            .background(PageGray)
            // 防点透：覆盖页背景自己消费点击事件，
            // 空白处再怎么点也不会穿透到下面的「我的」页面。
            .clickable(
                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                indication = null
            ) {}
            .windowInsetsPadding(WindowInsets.statusBars)
    ) {
        // 下载页已从底部导航移出，改由「我的 → 下载管理」进入。
        // 作为覆盖页时必须给返回按钮，否则用户无法退出。
        // 顶栏底色跟随页面灰，去掉顶部白色横条（用户要求）。
        // 进入某个剧集分类时，返回键先回列表页，而不是直接退出下载管理。
        val openGroup = openSeries?.let { name -> episodeGroups.firstOrNull { it.title == name } }
        if (openSeries != null) {
            BackTopBar(title = openSeries!!, onBack = { openSeries = null }, background = PageGray)
        } else if (onBack != null) {
            BackTopBar(title = "下载管理", onBack = onBack, background = PageGray)
        } else {
            CenteredTopBar(title = "下载", background = PageGray)
        }

        // 列表页 ⇄ 剧集详情：左右滑动式进出场动画。
        // 进详情：新页面从右滑入；返回：详情页向右滑出（与系统返回方向一致）。
        androidx.compose.animation.AnimatedContent(
            targetState = openSeries,
            transitionSpec = {
                val forward = targetState != null
                val enter = androidx.compose.animation.slideInHorizontally(
                    animationSpec = tween(280, easing = androidx.compose.animation.core.FastOutSlowInEasing)
                ) { full -> if (forward) full else -full / 3 } +
                    androidx.compose.animation.fadeIn(tween(280))
                val exit = androidx.compose.animation.slideOutHorizontally(
                    animationSpec = tween(240, easing = androidx.compose.animation.core.FastOutSlowInEasing)
                ) { full -> if (forward) -full / 3 else full } +
                    androidx.compose.animation.fadeOut(tween(240))
                enter togetherWith exit
            },
            label = "downloadsDetail"
        ) { currentSeries ->
        // 用 AnimatedContent 给的 currentSeries 判断，不要用外部 openSeries：
        // 退场动画期间 openSeries 已变 null，外部变量会让旧内容立刻变空。
        val openGroup = currentSeries?.let { name -> episodeGroups.firstOrNull { it.title == name } }
        if (currentSeries != null && openGroup != null) {
            // ── 剧集详情：白色卡片一行一集，封面 + 剧名 + 第几集 + 播放 ──
            EpisodeDetailList(
                group = openGroup,
                liveProgress = liveProgress,
                onPlay = { item ->
                    if (canPlayInApp(item)) playWithBuiltInPlayer(context, item, vm::showMessage)
                    else previewItem = item
                },
                onPause = { vm.pauseDownload(it.id) },
                onResume = { vm.resumeDownload(it.id) },
                onLongClick = { menuItem = it },
                onRequestDelete = {
                    deleteItemLocalFile = false
                    pendingDelete = it
                }
            )
        } else if (downloads.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                // 空态图标重做：圆底 + 圆头下载箭头（近黑），替代淡灰 Download
                DownloadEmptyState(title = "暂无下载")
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AppText(
                    text = "${downloads.size} 个任务",
                    size = 14f,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                ThemedOutlinedButton(onClick = { showExport = true }) {
                    Icon(
                        imageVector = Icons.Rounded.Description,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    AppText(text = "导出", size = 14f)
                }
                Spacer(Modifier.width(8.dp))
                ThemedOutlinedButton(
                    onClick = { deleteLocalFiles = false; showClearAll = true }
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteSweep,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.error
                    )
                    Spacer(Modifier.width(6.dp))
                    AppText(text = "删除全部", size = 14f, color = MaterialTheme.colorScheme.error)
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 4.dp,
                    bottom = 104.dp
                ),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // 追番分类卡片（长条圆角，左侧封面 + 剧名 + 集数/进度）
                items(episodeGroups, key = { "grp_" + it.title }) { group ->
                    SeriesCard(
                        group = group,
                        liveProgress = liveProgress,
                        onClick = { openSeries = group.title }
                    )
                }
                if (episodeGroups.isNotEmpty() && plainDownloads.isNotEmpty()) {
                    item(key = "plain_title") {
                        AppText(
                            text = "其它下载",
                            size = 18f,
                            weight = FontWeight.Bold,
                            modifier = Modifier.padding(top = 6.dp, bottom = 2.dp)
                        )
                    }
                }
                items(plainDownloads, key = { it.id }) { item ->
                    val mime = mimeOf(item)
                    DownloadRow(
                        item = item,
                        mimeType = mime,
                        live = liveProgress[item.id],
                        // 点击行为可播放的音视频直接进内置播放器——这是最常用的意图。
                        // 其它类型仍旧走预览弹窗（图片/文本看一眼就够了）。
                        // 想用外部应用打开音视频，走长按菜单里的「预览」或卡片上的分享按钮。
                        onClick = {
                            if (canPlayInApp(item)) {
                                playWithBuiltInPlayer(context, item, vm::showMessage)
                            } else {
                                previewItem = item
                            }
                        },
                        onPause = { vm.pauseDownload(item.id) },
                        onResume = { vm.resumeDownload(item.id) },
                        onInstall = { installApk(context, item, vm::showMessage) },
                        onShare = { shareDownloadedFile(context, item, mime, vm::showMessage) },
                        onRequestDelete = {
                            deleteItemLocalFile = false
                            pendingDelete = item
                        },
                        onLongClick = { menuItem = item }
                    )
                }
            }
        }
        }
    }

    previewItem?.let { item ->
        val mime = mimeOf(item)
        FilePreviewDialog(
            item = item,
            mimeType = mime,
            onOpenWith = {
                previewItem = null
                openDownloadedFile(context, item, mime, vm::showMessage)
            },
            onDismiss = { previewItem = null }
        )
    }

    // 单个任务删除确认（左滑或点删除按钮触发）
    pendingDelete?.let { target ->
        AppDialog(
            onDismissRequest = { pendingDelete = null },
            title = "删除文件",
            confirmLabel = "删除",
            onConfirm = {
                pendingDelete = null
                // 删除下载视频时默认一并删除本地文件，不再提供勾选。
                vm.removeDownload(target.id, deleteLocalFile = true)
                vm.showMessage("已删除任务与本地文件")
            },
            dismissLabel = "取消",
            onDismiss = { pendingDelete = null },
            confirmColor = MaterialTheme.colorScheme.error
        ) {
            Text(
                text = "确定删除此文件吗？本地文件也会一并删除",
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }

    if (showClearAll) {
        AppDialog(
            onDismissRequest = { showClearAll = false },
            title = "删除全部下载",
            confirmLabel = "删除",
            onConfirm = {
                // 删除全部下载时默认一并删除本地文件，不再提供勾选。
                vm.removeAllDownloads(true)
                showClearAll = false
            },
            dismissLabel = "取消",
            onDismiss = { showClearAll = false },
            confirmColor = MaterialTheme.colorScheme.error
        ) {
            Text(
                text = "确定要删除全部下载任务吗？本地文件也会一并删除",
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }

    if (showExport) {
        AppDialog(
            onDismissRequest = { showExport = false },
            title = "导出下载记录",
            confirmLabel = "导出 CSV",
            onConfirm = {
                vm.exportDownloads("csv")
                showExport = false
            },
            dismissLabel = "导出 JSON",
            onDismiss = {
                vm.exportDownloads("json")
                showExport = false
            }
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "将 ${downloads.size} 条下载记录导出到下载目录",
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "CSV 可直接用 Excel 打开，JSON 便于程序处理。",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }

    // 长按任务弹出的操作菜单
    menuItem?.let { target ->
        val canBump = target.status == STATUS_QUEUED || target.status == STATUS_PAUSED
        val canThread = MediaSourceKind.parse(target.kind) != MediaKind.BT
        AppDialog(
            onDismissRequest = { menuItem = null },
            title = target.title,
            confirmLabel = "关闭",
            onConfirm = { menuItem = null }
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // 「播放 / 预览」：已完成的任务才有意义
                if (target.status == STATUS_COMPLETED) {
                    TaskMenuRow(
                        label = "播放",
                        hint = if (canPlayInApp(target)) "用内置播放器" else "该类型不支持内置播放",
                        enabled = canPlayInApp(target),
                        onClick = {
                            menuItem = null
                            playWithBuiltInPlayer(context, target, vm::showMessage)
                        }
                    )
                    AppDivider(inset = 0.dp)
                    TaskMenuRow(
                        label = "预览",
                        hint = "查看内容或用其他应用打开",
                        enabled = true,
                        onClick = {
                            menuItem = null
                            previewItem = target
                        }
                    )
                    AppDivider(inset = 0.dp)
                }
                TaskMenuRow(
                    label = "置顶任务",
                    hint = if (canBump) "优先开始下载" else "仅排队中/已暂停可用",
                    enabled = canBump,
                    onClick = {
                        vm.bumpPriority(target.id)
                        menuItem = null
                    }
                )
                AppDivider(inset = 0.dp)
                TaskMenuRow(
                    label = "下载线程数",
                    hint = when {
                        !canThread -> "BT 任务由内核调度"
                        target.perTaskThreads > 0 -> "${target.perTaskThreads}（单独设置）"
                        else -> "跟随全局"
                    },
                    enabled = canThread,
                    onClick = {
                        showThreadPicker = target
                        menuItem = null
                    }
                )
                AppDivider(inset = 0.dp)
                TaskMenuRow(
                    label = "删除任务",
                    hint = null,
                    enabled = true,
                    destructive = true,
                    onClick = {
                        deleteItemLocalFile = false
                        pendingDelete = target
                        menuItem = null
                    }
                )
            }
        }
    }

    // 单任务线程数选择
    showThreadPicker?.let { target ->
        val options = listOf(0, 8, 16, 32, 64, 128, 256)
        AppDialog(
            onDismissRequest = { showThreadPicker = null },
            title = "下载线程数",
            confirmLabel = "关闭",
            onConfirm = { showThreadPicker = null }
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                options.forEach { value ->
                    val selected = target.perTaskThreads == value
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .pressScaleClickable {
                                vm.setTaskThreads(target.id, value)
                                vm.showMessage(if (value == 0) "已恢复跟随全局线程数" else "已设为 $value 线程")
                                showThreadPicker = null
                            }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = selected,
                            onClick = null,
                            // 弹窗选中态跟随「按钮颜色」设置（黑/蓝）。
                            colors = RadioButtonDefaults.colors(selectedColor = LocalAccentColor.current)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(if (value == 0) "跟随全局设置" else "$value 线程")
                    }
                }
            }
        }
    }
}

@Composable
private fun TaskMenuRow(
    label: String,
    hint: String?,
    enabled: Boolean,
    destructive: Boolean = false,
    onClick: () -> Unit
) {
    val color = when {
        !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
        destructive -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurface
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .pressScaleClickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = label, fontSize = 15.sp, color = color)
            if (hint != null) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = hint,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (enabled) 0.8f else 0.45f)
                )
            }
        }
    }
}

@Composable
fun FavoritesScreen(
    vm: AppViewModel,
    onOpenResource: (ResourceItem) -> Unit
) {
    val resources by vm.resources.collectAsState()
    val favorites by vm.favorites.collectAsState()
    val categories by vm.categories.collectAsState()
    val categoryNames = androidx.compose.runtime.remember(categories) { categories.associate { it.id to it.name } }

    val favoriteResources = androidx.compose.runtime.remember(resources, favorites) {
        val ids = favorites.map { it.resourceId }.toSet()
        resources.filter { it.id in ids }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            // 收藏页（属于下载 Tab）底色 → 浅灰，与下载页保持一致
            .background(PageGray)
            .windowInsetsPadding(WindowInsets.statusBars)
    ) {
        // 同上下载页：顶栏底色跟随页面灰。
        CenteredTopBar(title = "收藏", background = PageGray)

        if (favoriteResources.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                EmptyState(icon = Icons.Rounded.Star, title = "暂无收藏")
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 104.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(favoriteResources, key = { it.id }) { item ->
                    ResourceRow(
                        resource = item,
                        categoryName = categoryNames[item.categoryId] ?: "未分类",
                        favorite = true,
                        onToggleFavorite = { vm.toggleFavorite(item.id) },
                        onDownload = { vm.enqueueDownload(item) },
                        onClick = { onOpenResource(item) }
                    )
                }
            }
        }
    }
}
