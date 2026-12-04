package com.duck.acg.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.DataUsage
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.duck.acg.AppViewModel
import com.duck.acg.data.DownloadItem
import com.duck.acg.data.STATUS_COMPLETED
import com.duck.acg.ui.AppCard
import com.duck.acg.ui.AppDialog
import com.duck.acg.ui.AppText
import com.duck.acg.ui.BackTopBar
import com.duck.acg.ui.EmptyState
import com.duck.acg.ui.ThemedOutlinedButton
import com.duck.acg.ui.formatFileSize
import com.duck.acg.ui.pressScaleClickable
import com.duck.acg.ui.theme.PageGray
import java.io.File

// 单个文件分类的统计结果。
private data class TypeStat(
    val label: String,
    val icon: ImageVector,
    val bytes: Long,
    val count: Int,
    val color: Color      // 分类主色（Telegram 风格饱和色块）
)

// 各分类配色：Telegram 风格饱和色（圆角方块底 + 白色图标）。
private val TypeColors = listOf(
    Color(0xFF5B9BF8), // 图片-蓝
    Color(0xFF8B7CF0), // 视频-紫
    Color(0xFFEC6FA8), // 音频-粉
    Color(0xFFF0A13C), // 压缩包-橙
    Color(0xFF3FB6A8), // 文档-青
    Color(0xFF62B94C), // 安装包-绿
    Color(0xFF9AA0A6)  // 其他-灰
)

// 已落盘的大文件条目（带真实磁盘占用）。
private data class FileEntry(
    val item: DownloadItem,
    val actualBytes: Long
)

@Composable
fun StorageAnalysisScreen(
    vm: AppViewModel,
    onBack: () -> Unit
) {
    val downloads by vm.downloads.collectAsState()
    var showCleanOrphans by remember { mutableStateOf(false) }

    // 只统计已完成且本地文件仍存在的任务
    val completed = remember(downloads) {
        downloads.filter { it.status == STATUS_COMPLETED && !it.localPath.isNullOrBlank() }
    }

    // 读取真实磁盘大小（DB 里的 totalBytes 可能不准，实际文件才是准的）
    val entries = remember(completed) {
        completed.map { item ->
            val actual = item.localPath?.let { path ->
                runCatching { File(path).takeIf { it.exists() }?.length() }.getOrNull()
            } ?: 0L
            FileEntry(item, actual)
        }.filter { it.actualBytes > 0L }
    }

    val totalBytes = entries.sumOf { it.actualBytes }

    val typeStats = remember(entries) {
        val buckets = linkedMapOf(
            "图片" to (Icons.Rounded.Image to "image"),
            "视频" to (Icons.Rounded.Movie to "video"),
            "音频" to (Icons.Rounded.MusicNote to "audio"),
            "压缩包" to (Icons.Rounded.FolderZip to "zip"),
            "文档" to (Icons.Rounded.Description to "text"),
            "安装包" to (Icons.Rounded.Android to "apk"),
            "其他" to (Icons.Rounded.InsertDriveFile to "other")
        )
        buckets.entries.mapIndexed { index, entry ->
            val label = entry.key
            val pair = entry.value
            val (icon, key) = pair
            val matched = entries.filter { bucketOf(it.item.title, key) }
            TypeStat(label, icon, matched.sumOf { it.actualBytes }, matched.size, TypeColors[index % TypeColors.size])
        }.filter { it.count > 0 }
            .sortedByDescending { it.bytes }
    }

    // 找出数据库中标记完成、但文件已被外部删除的"幽灵记录"
    val orphanCount = remember(downloads) {
        downloads.count { item ->
            item.status == STATUS_COMPLETED &&
                (item.localPath.isNullOrBlank() ||
                    runCatching { !File(item.localPath!!).exists() }.getOrDefault(true))
        }
    }

    val largest = remember(entries) { entries.sortedByDescending { it.actualBytes }.take(20) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            // 页面底色用 App 统一的浅灰 PageGray（设置/我的/下载等页同款），
            // 卡片保持白色，层次靠白卡 + 圆角拉开。
            .background(PageGray)
            .windowInsetsPadding(WindowInsets.statusBars)
    ) {
        // 顶栏同页面底色，消除标题下方那条白色横条（其余灰底页同样传 PageGray）
        BackTopBar(title = "存储分析", onBack = onBack, background = PageGray)

        if (entries.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                EmptyState(icon = Icons.Rounded.DataUsage, title = "暂无已下载文件")
            }
            if (orphanCount > 0) {
                OrphanCleanupCard(orphanCount) { showCleanOrphans = true }
            }
            return@Column
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 总览卡片：容量大字 + 多色分段横条 + 彩色图例
            item {
                AppCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                        AppText(
                            text = "已占用空间",
                            size = 13f,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(3.dp))
                        AppText(
                            text = formatFileSize(totalBytes),
                            size = 30f,
                            weight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.height(3.dp))
                        AppText(
                            text = "共 ${entries.size} 个文件",
                            size = 12f,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(14.dp))
                        // 多色分段横条：各分类按体积占比分段着色
                        if (totalBytes > 0L && typeStats.isNotEmpty()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(10.dp)
                                    .clip(RoundedCornerShape(5.dp))
                            ) {
                                typeStats.forEach { stat ->
                                    Box(
                                        modifier = Modifier
                                            .fillMaxHeight()
                                            .weight(stat.bytes.toFloat() / totalBytes.toFloat())
                                            .background(stat.color)
                                    )
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            // 彩色图例：每 4 个一行
                            typeStats.chunked(4).forEach { group ->
                                Row(modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
                                    group.forEach { stat ->
                                        Row(
                                            modifier = Modifier.weight(1f),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Box(
                                                Modifier
                                                    .size(8.dp)
                                                    .background(stat.color, RoundedCornerShape(4.dp))
                                            )
                                            Spacer(Modifier.width(5.dp))
                                            AppText(
                                                text = stat.label,
                                                size = 12f,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 分类占比
            item {
                AppCard(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        AppText(
                            text = "按类型统计",
                            size = 16f,
                            weight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.height(12.dp))
                        typeStats.forEach { stat ->
                            TypeStatRow(stat = stat, total = totalBytes)
                            Spacer(Modifier.height(12.dp))
                        }
                    }
                }
            }

            // 大文件排行
            item {
                AppText(
                    text = "占用最多",
                    size = 14f,
                    weight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp, top = 4.dp)
                )
            }
            items(largest, key = { it.item.id }) { entry ->
                AppCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val entryColor = fileTypeColor(guessMime(entry.item.title), entry.item.title)
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .background(entryColor, RoundedCornerShape(11.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = fileTypeIcon(guessMime(entry.item.title), entry.item.title),
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            AppText(
                                text = entry.item.title,
                                size = 15f,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1
                            )
                            Spacer(Modifier.height(2.dp))
                            AppText(
                                text = formatFileSize(entry.actualBytes),
                                size = 12f,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // 清理入口
            if (orphanCount > 0) {
                item { OrphanCleanupCard(orphanCount) { showCleanOrphans = true } }
            }

            item { Spacer(Modifier.height(8.dp)) }
        }
    }

    if (showCleanOrphans) {
        AppDialog(
            onDismissRequest = { showCleanOrphans = false },
            title = "清理失效记录",
            confirmLabel = "清理",
            onConfirm = {
                vm.removeOrphanedDownloads()
                vm.showMessage("已清理 $orphanCount 条失效记录")
                showCleanOrphans = false
            },
            dismissLabel = "取消",
            onDismiss = { showCleanOrphans = false },
            confirmColor = androidx.compose.ui.graphics.Color(0xFF8E8E93)
        ) {
            Text(
                "有 $orphanCount 条下载记录对应的本地文件已不存在（可能被手动删除或清理软件清理）。" +
                    "清理只会移除这些失效记录，不会影响任何真实文件。"
            )
        }
    }
}

@Composable
private fun OrphanCleanupCard(count: Int, onClick: () -> Unit) {
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .pressScaleClickable(onClick = onClick)
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(Color(0xFFF0544B), RoundedCornerShape(11.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteSweep,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                AppText(
                    text = "清理失效记录",
                    size = 16f,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(2.dp))
                AppText(
                    text = "$count 条记录对应的文件已不存在",
                    size = 12f,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            ThemedOutlinedButton(onClick = onClick) {
                AppText(text = "清理", size = 14f, color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun TypeStatRow(stat: TypeStat, total: Long) {
    val ratio = if (total > 0L) (stat.bytes.toFloat() / total.toFloat()) else 0f
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .background(stat.color, RoundedCornerShape(11.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = stat.icon,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(22.dp)
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppText(
                    text = stat.label,
                    size = 15f,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                AppText(
                    text = formatFileSize(stat.bytes),
                    size = 14f,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Spacer(Modifier.height(6.dp))
            LinearProgressIndicator(
                progress = { ratio },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp),
                color = stat.color,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
            )
            Spacer(Modifier.height(4.dp))
            AppText(
                text = "${stat.count} 个文件 · ${(ratio * 100).toInt()}%",
                size = 12f,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

// 按 mime/文件名取分类主色（Telegram 风格饱和色），与统计图标风格一致。
private fun fileTypeColor(mime: String, fileName: String): Color {
    val ext = fileName.substringAfterLast('.', "").lowercase()
    return when {
        mime.startsWith("image/") || ext in setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic") -> TypeColors[0]
        mime.startsWith("video/") || ext in setOf("mp4", "mkv", "avi", "mov", "webm", "flv", "ts") -> TypeColors[1]
        mime.startsWith("audio/") || ext in setOf("mp3", "wav", "flac", "aac", "m4a", "ogg") -> TypeColors[2]
        mime.contains("zip") || mime.contains("compressed") || mime.contains("rar") ||
            ext in setOf("zip", "rar", "7z", "tar", "gz", "bz2") -> TypeColors[3]
        mime.startsWith("text/") || ext in setOf("txt", "md", "log", "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "json", "xml", "csv") -> TypeColors[4]
        mime == APK_MIME || ext in setOf("apk", "exe", "msi", "dmg", "deb", "xapk") -> TypeColors[5]
        else -> TypeColors[6]
    }
}

// 按扩展名把文件归入统计桶。
private fun bucketOf(fileName: String, key: String): Boolean {
    val ext = fileName.substringAfterLast('.', "").lowercase()
    return when (key) {
        "image" -> ext in setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic")
        "video" -> ext in setOf("mp4", "mkv", "avi", "mov", "webm", "flv", "ts")
        "audio" -> ext in setOf("mp3", "wav", "flac", "aac", "m4a", "ogg")
        "zip" -> ext in setOf("zip", "rar", "7z", "tar", "gz", "bz2")
        "text" -> ext in setOf("txt", "md", "log", "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "json", "xml", "csv")
        "apk" -> ext in setOf("apk", "exe", "msi", "dmg", "deb", "xapk")
        else -> true
    }.let { matched ->
        if (key == "other") {
            // "其他"桶要排除已被前六类命中的
            val known = setOf(
                "jpg", "jpeg", "png", "gif", "webp", "bmp", "heic",
                "mp4", "mkv", "avi", "mov", "webm", "flv", "ts",
                "mp3", "wav", "flac", "aac", "m4a", "ogg",
                "zip", "rar", "7z", "tar", "gz", "bz2",
                "txt", "md", "log", "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "json", "xml", "csv",
                "apk", "exe", "msi", "dmg", "deb", "xapk"
            )
            ext !in known
        } else {
            matched
        }
    }
}
