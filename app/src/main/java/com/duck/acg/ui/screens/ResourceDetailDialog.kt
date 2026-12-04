package com.duck.acg.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.duck.acg.AppViewModel
import com.duck.acg.data.ResourceItem
import com.duck.acg.ui.AppDialog
import com.duck.acg.ui.AppText
import com.duck.acg.ui.ThemedOutlinedButton
import com.duck.acg.ui.formatDate
import com.duck.acg.ui.formatFileSize

@Composable
fun ResourceDetailDialog(
    vm: AppViewModel,
    resource: ResourceItem,
    onDismiss: () -> Unit
) {
    val favorites by vm.favorites.collectAsState()
    val categories by vm.categories.collectAsState()

    val favorite = favorites.any { it.resourceId == resource.id }

    AppDialog(
        onDismissRequest = onDismiss,
        title = resource.title,
        confirmLabel = "关闭",
        onConfirm = onDismiss
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            DetailLine("文件名", resource.fileName)
            DetailLine("分类", categories.firstOrNull { it.id == resource.categoryId }?.name ?: "未分类")
            DetailLine("大小", formatFileSize(resource.fileSize))
            DetailLine("上传者", resource.uploaderName)
            DetailLine("上传时间", formatDate(resource.createdAt))
            DetailLine("下载次数", "${resource.downloadCount}")
            if (resource.description.isNotBlank()) {
                AppText(
                    text = resource.description,
                    size = 15f,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                ThemedOutlinedButton(onClick = { vm.enqueueDownload(resource) }) {
                    Icon(Icons.Rounded.Download, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("下载")
                }
                IconButton(onClick = { vm.toggleFavorite(resource.id) }) {
                    Icon(
                        imageVector = if (favorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                        contentDescription = if (favorite) "取消收藏" else "收藏",
                        tint = if (favorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun DetailLine(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth()) {
        AppText(
            text = label,
            size = 14f,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(80.dp)
        )
        AppText(
            text = value,
            size = 14f,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
    }
}
