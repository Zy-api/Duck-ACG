package com.duck.acg.ui

import androidx.compose.runtime.Composable
import com.duck.acg.AppViewModel
import com.duck.acg.ui.screens.MainScreen

/**
 * 【桌面版】应用根容器（薄壳）。
 *
 * 原 Android 版 Navigation.kt 是一个完整的 NavHost：账号登录/注册、播放页、
 * 内置浏览器、WebDAV、下载设置、存储分析、追番页、反馈/投屏覆盖页、
 * 快捷方式（ShortcutAction）、风控（BanChecker）/ VPN 检测（VpnDetector）等
 * 一路编排。桌面壳阶段这些页面均未适配，统一由入口回调给出「适配中」提示。
 *
 * MainScreen 自身已包含 4 页 Pager + 底部导航，桌面壳直接把它作为根内容，
 * 子页面入口全部占位 —— 与用户确认的「先出桌面壳，后续迭代」一致。
 */
@Composable
fun DuckApp(vm: AppViewModel) {
    MainScreen(
        vm = vm,
        selectedTab = 0,
        onTabSelected = {},
        onOpenProfile = { vm.showMessage("个人中心适配中") },
        onOpenDownloadSettings = { vm.showMessage("下载设置适配中") },
        onOpenAbout = { vm.showMessage("关于适配中") },
        onOpenStorage = { vm.showMessage("存储分析适配中") },
        onOpenBrowser = { vm.showMessage("内置浏览器适配中") },
        onOpenFollowed = { vm.showMessage("我的追番适配中") },
        onOpenAnimePlay = { vm.showMessage("播放页适配中") },
        onLogout = { vm.showMessage("已退出登录（桌面版占位）") }
    )
}
