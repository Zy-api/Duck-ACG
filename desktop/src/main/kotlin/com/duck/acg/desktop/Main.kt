package com.duck.acg.desktop

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.duck.acg.AppViewModel
import com.duck.acg.data.dongpian.DongpianEngine
import com.duck.acg.data.kazumi.KazumiEngine
import com.duck.acg.ui.DuckApp
import com.duck.acg.ui.theme.ResourceHubTheme

/**
 * Duck动漫 Linux 桌面版入口。
 *
 * 桌面壳阶段：
 *   · UI 全量复用移动端（MainScreen 四页 Pager + 底部导航）
 *   · 播放 / 下载 / 内置浏览器 / 会员等未适配模块走「适配中」占位
 *   · KazumiEngine / DongpianEngine 启动即初始化（恢复磁盘缓存 + 预热）
 */
fun main() = application {
    val vm = AppViewModel()

    // 引擎初始化：磁盘缓存恢复 + DNS 预热（失败不影响 UI 启动）
    runCatching { KazumiEngine.init() }
    runCatching { DongpianEngine.init() }
    runCatching { KazumiEngine.warmUpDns() }

    Window(
        onCloseRequest = ::exitApplication,
        title = "Duck 动漫 桌面版 v3.4.4",
        state = rememberWindowState(width = 480.dp, height = 860.dp)
    ) {
        // 主题/字体/弹窗/按钮色/导航栏样式跟随设置页（持久化在 ~/.duck-acg/settings.json）
        val settings by vm.settings.collectAsState()
        ResourceHubTheme(
            themeStyle = settings.theme,
            fontSize = settings.fontSize,
            dialogBlur = settings.dialogBlur,
            dialogStyle = settings.dialogStyle,
            accentColor = settings.accentColor,
            navStyle = settings.navStyle
        ) {
            DuckApp(vm = vm)
        }
    }
}
