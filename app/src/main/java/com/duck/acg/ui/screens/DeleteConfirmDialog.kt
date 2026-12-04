package com.duck.acg.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch

// 删除确认弹窗（搜索历史长按删除用）。
//
// 交互按用户要求：
// - 只能点「取消」按钮关闭 —— 点弹窗外部 / 返回键都不关；
// - 点弹窗外部时，弹窗左右摇一下（拒绝反馈），提示"这里不能点"；
// - 点「删除」才真正删掉这条记录。
//
// 实现要点：
// - DialogProperties(dismissOnClickOutside = false, dismissOnBackPress = false)
// 关掉系统的"点外部关闭"；
// - 但自己在外层铺一个透明的全屏 Box 接收点击 → 触发摇一摇动画；
// - 摇一摇用 Animatable 驱动 translationX：0 → -14 → +14 → -8 → +8 → 0。
@Composable
fun DeleteConfirmDialog(
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
    // 可自定义文案：默认沿用「删除这条搜索记录？」；清空全部历史时传
    // 「确认删除全部历史记录吗？」复用同款弹窗样式。
    message: String = "删除这条搜索记录？",
    confirmText: String = "删除"
) {
    Dialog(
        onDismissRequest = { /* 只能点取消按钮关闭：外部点击与返回键都不关 */ },
        properties = DialogProperties(
            dismissOnClickOutside = false,
            dismissOnBackPress = false,
            usePlatformDefaultWidth = false
        )
    ) {
        // 摇一摇的位移量（px）
        val shake = remember { Animatable(0f) }
        val scope = rememberCoroutineScope()
        var shaking by remember { mutableStateOf(false) }

        fun doShake() {
            if (shaking) return
            scope.launch {
                shaking = true
                val seq = listOf(-16f, 16f, -10f, 10f, -5f, 5f, 0f)
                seq.forEach { target ->
                    shake.animateTo(target, tween(durationMillis = 45))
                }
                shaking = false
            }
        }

        // 外层透明全屏：接收"点弹窗外"的点击 → 摇一摇
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { doShake() },
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth(0.78f)
                    .graphicsLayer { translationX = shake.value }
                    .clip(RoundedCornerShape(5.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { /* 弹窗内部点击不关弹窗 */ }
                    .padding(horizontal = 22.dp, vertical = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = message,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(20.dp))
                // 主按钮：删除（黑底白字）
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(Color(0xFF1C1C1E))
                        .clickable { onConfirm() },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = confirmText,
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Spacer(Modifier.height(8.dp))
                // 次按钮：取消（唯一能关闭弹窗的方式）
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.6f))
                        .clickable { onCancel() },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "取消",
                        color = Color(0xFF8E8E93),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}
