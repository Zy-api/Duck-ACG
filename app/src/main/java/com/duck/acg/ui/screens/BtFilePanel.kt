package com.duck.acg.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.duck.acg.AppViewModel
import com.duck.acg.data.bt.BtFileInfo
import com.duck.acg.data.bt.BtMeta
import com.duck.acg.ui.AppText
import com.duck.acg.ui.ThemedButton

// BT 文件选择底部面板：磁力解析成功后弹出，
// 列出种子内的文件，勾选要下载的部分（默认全选），确认后入队。
@Composable
fun BtFilePanel(
    visible: Boolean,
    meta: BtMeta?,
    onDismiss: () -> Unit,
    onDownload: (Set<Int>?) -> Unit
) {
    // 遮罩淡入淡出 200/180 → 260/240ms，与面板滑动时长匹配，更柔
    val easing = tween<IntOffset>(280, easing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f))
    Box(modifier = Modifier.fillMaxWidth()) {
        // 半透明遮罩：点击关闭
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(260)),
            exit = fadeOut(tween(240))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp)
                    .background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.22f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss
                    )
            )
        }

        AnimatedVisibility(
            visible = visible,
            enter = slideInVertically(easing) { it },
            exit = slideOutVertically(easing) { it },
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            meta?.let { PanelContent(meta = it, onDismiss = onDismiss, onDownload = onDownload) }
        }
    }
}

@Composable
private fun PanelContent(
    meta: BtMeta,
    onDismiss: () -> Unit,
    onDownload: (Set<Int>?) -> Unit
) {
    // 选中集合：默认全选；null 语义与「全选」相同，这里统一用显式集合
    var selected by remember(meta.infoHash) {
        mutableStateOf(meta.files.map { it.index }.toSet())
    }
    val allIndexes = remember(meta.infoHash) { meta.files.map { it.index }.toSet() }
    val allSelected = selected.containsAll(allIndexes)
    val selectedBytes = meta.files.filter { it.index in selected }.sumOf { it.size }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 520.dp)
            .background(
                MaterialTheme.colorScheme.surface,
                RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)
            )
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        // 抓手条
        Box(
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .width(38.dp)
                .height(4.dp)
                .background(
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.28f),
                    RoundedCornerShape(50)
                )
        )
        Spacer(Modifier.height(12.dp))

        // 标题行：种子名 + 总大小/文件数
        AppText(
            text = meta.name,
            size = 16f,
            weight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(4.dp))
        AppText(
            text = "共 ${meta.fileCount} 个文件 · ${AppViewModel.formatBytes(meta.totalSize)}",
            size = 12f,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(6.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            AppText(
                text = if (allSelected) "已全选" else "已选 ${selected.size}/${meta.fileCount}",
                size = 13f,
                weight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f)
            )
            AppText(
                text = if (allSelected) "全不选" else "全选",
                size = 13f,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {
                            selected = if (allSelected) emptySet() else allIndexes
                        }
                    )
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
        Spacer(Modifier.height(6.dp))

        // 文件清单
        LazyColumn(
            modifier = Modifier.weight(1f, fill = false),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            items(meta.files, key = { it.index }) { file ->
                FileRow(
                    file = file,
                    checked = file.index in selected,
                    onToggle = {
                        selected = if (file.index in selected) {
                            selected - file.index
                        } else {
                            selected + file.index
                        }
                    }
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        // 确认下载
        ThemedButton(
            onClick = {
                onDismiss()
                onDownload(if (selected.containsAll(allIndexes)) null else selected)
            },
            enabled = selected.isNotEmpty(),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
        ) {
            AppText(
                text = if (selected.isEmpty()) {
                    "请至少选择一个文件"
                } else {
                    "开始下载（${selected.size}/${meta.fileCount} · ${AppViewModel.formatBytes(selectedBytes)}）"
                },
                size = 15f,
                color = MaterialTheme.colorScheme.onPrimary
            )
        }
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun FileRow(
    file: BtFileInfo,
    checked: Boolean,
    onToggle: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onToggle
            )
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = checked, onCheckedChange = { onToggle() })
        Icon(
            imageVector = Icons.Rounded.InsertDriveFile,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .size(20.dp)
                .padding(end = 2.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            AppText(
                text = file.path.substringAfterLast('/').ifBlank { file.path },
                size = 14f,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (file.path.contains('/')) {
                AppText(
                    text = file.path.substringBeforeLast('/'),
                    size = 11f,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        AppText(
            text = AppViewModel.formatBytes(file.size),
            size = 12f,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
