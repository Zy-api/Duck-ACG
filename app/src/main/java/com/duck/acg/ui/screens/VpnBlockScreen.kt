package com.duck.acg.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.duck.acg.ui.AppText

// VPN / 代理拦截页。
//
// ## 设计意图
// 用户要求「检测到 VPN 开启弹出一个纯白页面，纯白页面中间加上一个图标、
// 大一点的图标黑色，下面写一行小字，防抓包」。
//
// 所以这里刻意做得极简、不发散：
// - 整页纯白，没有顶栏、没有返回按钮 —— 不给用户绕过的入口；
// - 屏幕正中一枚放大的黑色盾牌图标（96dp）；
// - 图标下方一行灰色小字说明原因。
//
// 不写「关闭 VPN」之类的具体操作指引，是因为抓包工具五花八门，
// 统一提示「关闭代理工具」比列一堆 App 名字更准确。
@Composable
fun VpnBlockScreen() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            // 纯白到底：任何主题下都不跟随肤色，这是拦截页
            .background(Color.White)
            .windowInsetsPadding(WindowInsets.systemBars),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 48.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            // 放大的黑色盾牌：这是整页唯一的视觉主体
            Icon(
                imageVector = Icons.Rounded.Security,
                contentDescription = null,
                tint = Color(0xFF1C1C1E),
                modifier = Modifier.size(96.dp)
            )

            Spacer(Modifier.height(28.dp))

            AppText(
                text = "检测到网络代理已开启，请关闭后重试",
                size = 13.5f,
                weight = FontWeight.Normal,
                color = Color(0xFF8A8A8E),
                textAlign = TextAlign.Center
            )
        }
    }
}
