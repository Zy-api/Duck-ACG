package com.duck.acg.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.duck.acg.ui.AppToastCapsule
import com.duck.acg.ui.AppToastEnter
import com.duck.acg.ui.AppToastExit
import kotlinx.coroutines.delay

// 扫码页轻提示（白色胶囊 + 左侧 App 图标）。
//
// 位置、外观、进出场动画与 App 全局提示完全一致，底部居中显示，2 秒后自动消失。
@Composable
fun QrScanToast(message: String?) {
    var shown by remember { mutableStateOf(false) }

    LaunchedEffect(message) {
        if (message.isNullOrBlank()) {
            shown = false
            return@LaunchedEffect
        }
        shown = true
        delay(2000L)
        shown = false
    }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.BottomCenter
    ) {
        AnimatedVisibility(
            visible = shown && !message.isNullOrBlank(),
            enter = AppToastEnter,
            exit = AppToastExit
        ) {
            AppToastCapsule(
                message = message.orEmpty(),
                modifier = Modifier
                    .padding(horizontal = 40.dp)
                    .padding(bottom = 120.dp)
            )
        }
    }
}
