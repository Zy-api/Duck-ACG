package com.duck.acg.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.duck.acg.AppViewModel
import com.duck.acg.data.MessageApi
import com.duck.acg.ui.AppText
import com.duck.acg.ui.BackTopBar

/**
 * 消息管理页（全屏）。
 * 由「我的 → 消息管理」进入，替代原来的「联系我们」弹窗。
 * - 消息列表：App 内系统通知（占位数据，随后续服务端接入扩展）。
 */
@Composable
fun MessageManageScreen(
    vm: AppViewModel,
    onBack: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    // 首帧先用缓存（离线秒开），随后网络刷新；后台发的消息与排序会同步到 App。
    var messages by remember {
        mutableStateOf(
            MessageApi.cached(context).map {
                MessageItem(it.title, it.content, it.timeLabel)
            }
        )
    }
    LaunchedEffect(Unit) {
        MessageApi.resolve(context) { list ->
            messages = list.map { MessageItem(it.title, it.content, it.timeLabel) }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.White)
            .windowInsetsPadding(WindowInsets.statusBars)
    ) {
        BackTopBar(title = "消息管理", onBack = onBack, background = Color.White)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
        ) {
            Spacer(Modifier.height(8.dp))

            // ── 系统消息 ──
            AppText(
                text = "系统消息",
                size = 13f,
                weight = FontWeight.Medium,
                color = Color(0xFF8A8A8E)
            )
            Spacer(Modifier.height(8.dp))
            // 每条消息独立卡片，卡片之间留白分隔，不再用灰色横线。
            // 列表顺序由后台决定（后台上移/下移即改这里）。
            messages.forEach { msg ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFFF7F8FA))
                ) {
                    MessageRow(msg)
                }
                Spacer(Modifier.height(10.dp))
            }

            Spacer(Modifier.height(14.dp))
        }
    }
}

private data class MessageItem(val title: String, val body: String, val time: String)

@Composable
private fun MessageRow(item: MessageItem) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { }
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppText(
                text = item.title,
                size = 15f,
                weight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            AppText(text = item.time, size = 11f, color = Color(0xFF8A8A8E))
        }
        Spacer(Modifier.height(5.dp))
        AppText(
            text = item.body,
            size = 13f,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
