package com.duck.acg.ui.screens

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.duck.acg.AppViewModel
import com.duck.acg.data.ResourceItem
import com.duck.acg.data.NAV_STYLE_FLOATING
import com.duck.acg.data.kazumi.AnimePlaySession
import com.duck.acg.data.kazumi.KazumiEngine
import com.duck.acg.data.navStyleOf
import com.duck.acg.ui.BottomNavReservedHeight
import com.duck.acg.ui.ThemedBottomNav
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * 【2.8.5】底部导航栏 4 个页签的切换动画。
 *
 * 原来用 PagerState.animateScrollToPage 的默认 spring（StiffnessMediumLow），
 * 滑一页约 250~350ms 就到站 —— 用户反馈"切换太快了、不流畅"。
 * 统一换成 500ms 的 iOS 缓动 tween（先快后缓、收尾柔顺），与页面推进
 * 转场（480ms）同一套动画语言，观感整 App 一致。
 */
private val TabSwitchSpec: AnimationSpec<Float> = tween(
    durationMillis = 500,
    easing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)
)

/**
 * 四个 Tab 的页序常量。**必须与 [com.duck.acg.ui.BottomNavItems] 顺序一致**
 * —— 导航栏的选中态是按索引传给 pager 的，两者错位会导致「点 A 跳到 B」。
 *
 * 命名按**内容**而不是位置：TAB_ANIME 指番剧页（现在在第 1 格），
 * TAB_RES 指资源库页（现在在第 3 格）。位置换了，名字不用跟着换。
 */
const val TAB_ANIME = 0      // 首页：番剧目录 + 搜索（原「影视」页）
const val TAB_DOWNLOAD = 1   // 下载
const val TAB_RES = 2        // 库：【fix150】收藏 + 追番 + 最近观看（原「资源」页改造）
const val TAB_SETTINGS = 3   // 设置

@Composable
fun MainScreen(
    vm: AppViewModel,
    selectedTab: Int,
    onTabSelected: (Int) -> Unit,
    onOpenProfile: () -> Unit,
    onOpenDownloadSettings: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenStorage: () -> Unit,
    onOpenBrowser: () -> Unit,
    onOpenFollowed: () -> Unit,
    onOpenAnimePlay: () -> Unit,
    onLogout: () -> Unit
) {
    val pagerState = rememberPagerState(initialPage = selectedTab) { 4 }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        runCatching { KazumiEngine.loadCatalog() }
    }

    // 【2.8.5】Tab 切换任务句柄：连点几个页签时取消上一次未播完的动画，
    // 从当前位置直接转向新目标，避免两个 scroll 动画互相抢 MutatorMutex
    // （旧代码并发 launch 时后一个会挂起等前一个自然结束，表现为"卡住"）。
    var tabSwitchJob by remember { mutableStateOf<Job?>(null) }

    // 【3.4.0】导航栏选中态的唯一数据源 = 用户意图。
    //
    // 3.3.9 给灰底选中块加了渐变动画后，用户反馈"一闪一闪、上一个按钮还有
    // 残留动画"。根因：selectedIndex 之前取 `pagerState.targetPage ?: currentPage`，
    // 而 **targetPage 不是 animateScrollToPage 的目标页**，而是"滑动方向推断的
    // 下一页"（isScrollInProgress 时 = currentPage ± offset 方向）。点 tab3 时
    // 500ms 缓动要依次滑过 tab1/tab2，targetPage 会 1→2→3 逐页变 → 260ms 的
    // 灰底渐变动画把这条"串门"路径完整播放出来：tab1 淡入又淡出、tab2 淡入又
    // 淡出…… 瞬间切色的旧版看不出来，一加动画就全暴露了。
    //
    // 现在改成：点击立刻把目标记下来，灰块一步跳到目标按钮；只有 Pager
    // 真正停稳（settledPage，手势滑动停止/回弹结束）时才回填意图。
    // 中途页不再有任何停留，动画只播放"旧按钮淡出 + 新按钮淡入"一次。
    var navTarget by remember { mutableStateOf(selectedTab) }

    LaunchedEffect(selectedTab) {
        // 外部（Navigation 层）同步进来的 tab 也按同一套意图走
        if (navTarget != selectedTab) navTarget = selectedTab
        if (pagerState.settledPage != selectedTab && !pagerState.isScrollInProgress) {
            tabSwitchJob?.cancel()
            tabSwitchJob = scope.launch {
                // 【2.8.5】默认 spring 约 250~350ms 到站 → 换 500ms iOS 缓动
                pagerState.animateScrollToPage(selectedTab, animationSpec = TabSwitchSpec)
            }
        }
    }

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }
            .distinctUntilChanged()
            .collect { page ->
                // 停稳后才回填意图：滑动过程中 navTarget 不动，灰块不串门
                navTarget = page
                onTabSelected(page)
            }
    }

    // 【fix166】下载页不再占底部导航格位，改由「我的 → 下载管理」进入。
    // 这里用一层覆盖页承载，返回即关闭（下载功能完整保留，只是换了入口）。
    // 【fix169】问题反馈覆盖页。必须在 MainScreen 这一层渲染：
    // 放在 SettingsScreen 内部会被 Pager 页面裁剪 + 本页无根容器 → 点击没反应。
    // 【fix173】视频投屏覆盖页。与反馈页同理，必须在 MainScreen 层承载。

    // 【fix145】导航栏样式：只有「悬浮底栏」才是悬浮覆盖在内容之上的玻璃胶囊；
    // 「默认」（白色卡片）是**不悬浮**的贴底实心条，任何主题下都必须预留出它的高度，
    // 否则内容会被白色卡片盖住最后一行。
    val settings by vm.settings.collectAsState()
    val floatingNav = navStyleOf(settings.navStyle) == NAV_STYLE_FLOATING
    val navReserved = BottomNavReservedHeight +
        WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    // 【液态玻璃采集源】把 Pager 的页面内容写进离屏图层，
    // 供底部导航栏的玻璃面板/滑块采样 → 内容真的"穿过"玻璃被折射放大。
    // 采集层（这里）与采样层（导航栏内部）是两个独立节点，不会有循环引用。
    //
    // 【2.8.4】性能：LayerBackdropNode 每帧 drawContent() + record 离屏图层
    // = Pager 四个页签内容每帧渲染两遍，滑动/切换时直接吃掉一半帧预算
    // （用户反馈"卡顿"的元凶）。只有「悬浮底栏」这一个消费者需要采样，
    // 默认白卡底栏不采样 → 不挂采集层，滑动立即恢复满帧。
    // 【桌面版】无液态玻璃采样，采集层恒不挂载
    val contentBackdrop = null

    // 【关键改动】导航栏不再放 Scaffold bottomBar —— bottomBar 会在屏幕底部
    // 圈出一条与页面同色的实心长条（灰色背板），把列表内容硬生生裁在条外。
    // 现改为：Pager 铺满整屏 + 导航栏悬浮覆盖在内容上方，
    // 封面等内容从白色胶囊后面穿过，玻璃折射采样到的也是真实内容。
    Box(
        modifier = Modifier
            .fillMaxSize()
            // 【fix123】底层大背景改纯白：首页下拉时内容下沉会露出这一层，
            // 必须也是白的（原来 surfaceContainerLow 会露灰边）。
            // 四个 Tab 页各自都画了不透明底色，改这里不影响其它页观感。
            .background(Color.White)
    ) {
        HorizontalPager(
            state = pagerState,
            // 【fix146】修复「切到别的 Tab 再切回来，推荐页封面变白」。
            //
            // 原因：Pager 默认只保留当前页，切走的页会被**销毁**（组合树丢弃）。
            // 于是 MovieScreen 里 `remember` 的那一堆东西 —— coverOverrides /
            // bannerOverrides / dpResolved / coverMemo —— 全部清零，切回来时
            // 首帧没有任何封面来源，必须重新等一轮网络，中间就是一片空白。
            //
            // 做法：把页签数量设成「全部页常驻」（beyondViewportPageCount 大于
            // 总页数即可），四个 Tab 的组合状态不再被回收，封面内存状态原样保留，
            // 切回来立刻就是离开时的样子。
            //
            // 代价：四个页面同时在内存里。对只有 4 个简单页签的场景完全可接受，
            // 而且本来 Pager 也会预拼相邻页，实际增量很小。
            beyondViewportPageCount = 4,
            modifier = Modifier
                .fillMaxSize()
                // 垫一层与页面同色的底：让采集进 backdrop 的内容【不透明】。
                // 否则玻璃 blur 采样到透明像素（预乘黑）会让面板发灰发暗。
                .background(Color.White)
                .then(
                    // 【fix145】预留逻辑改为看**导航样式**，而不是主题：
                    //   · 悬浮底栏 → 内容全出血、直通底栏后面（iOS 玻璃折射效果）；
                    //   · 默认白卡 → 不管什么主题都预留出导航栏高度。
                    if (floatingNav) Modifier else Modifier.padding(bottom = navReserved)
                )
        ) { page ->
            when (page) {
                // 第 1 格「首页」= 番剧页。用户要求影视页挪到首页位置，但沿用原首页
                // 的名字与房子图标，所以这里是 MovieScreen 而不是 HomeScreen。
                TAB_ANIME -> MovieScreen(vm = vm, onOpenPlay = onOpenAnimePlay)
                // 【fix166】第 2 格由「下载」页换成「排行榜」页。
                // 点击榜单条目直接用 dongpian 源打开播放（与电影/电视剧页同一条链路）。
                TAB_DOWNLOAD -> RankingScreen(
                    onOpenDongpian = { card ->
                        AnimePlaySession.open(
                            title = card.title,
                            cover = card.poster.ifBlank { card.backdrop },
                            query = card.id,
                            startUrl = "",
                            ruleName = "DONGPIAN:1080P-官方S",
                            // 【fix228】带上片类型：只有动漫分段才允许切 ZEY4K/ZEY4K2
                            kind = card.kind
                        )
                        onOpenAnimePlay()
                    }
                )
                // 第 3 格「收藏」= 【fix151】纯收藏列表 + 最近观看（原「库」页去掉追番页签）。
                // 原「资源」页（HomeScreen）的两张输入卡按当前决定原地保留，
                // 只是不再挂在这一格上 —— 下载页/内置浏览器仍在用它的直链与
                // BT 能力入口，故 HomeScreen 整体保留但不再被本文件调用。
                TAB_RES -> LibraryScreen(
                    vm = vm,
                    onOpenResource = { vm.showMessage("资源详情页适配中") },
                    onOpenPlay = onOpenAnimePlay,
                    onOpenBrowser = onOpenBrowser
                )
                TAB_SETTINGS -> SettingsScreen(
                    vm = vm,
                    onOpenProfile = onOpenProfile,
                    onOpenDownloadSettings = onOpenDownloadSettings,
                    onOpenAbout = onOpenAbout,
                    onOpenStorage = onOpenStorage,
                    onOpenFollowed = onOpenFollowed,
                    onOpenPlay = onOpenAnimePlay,
                    // 【fix166】「下载管理」入口：下载页已从底部导航移出，
                    // 这里改为打开覆盖式下载页（不再切 Tab）。
                    onGoDownloads = { vm.showMessage("下载管理适配中") },
                    // 【fix169】问题反馈入口（覆盖式全屏页）
                    onOpenFeedback = { vm.showMessage("问题反馈适配中") },
                    // 【fix173】视频投屏入口（覆盖式全屏页）
                    onOpenCast = { vm.showMessage("视频投屏适配中") },
                    onLogout = onLogout
                )
            }
        }

        // 悬浮导航栏：只有白色胶囊本体，四周全透出页面内容
        ThemedBottomNav(
            // 【3.4.0】改用 navTarget（点击意图）：一步跳到目标按钮，
            // 不再用 pagerState.targetPage（那是滑动方向推断值，会让灰块
            // 在滑动途中"路过"中间按钮，渐变动画下表现为一闪一闪+残留）。
            selectedIndex = navTarget,
            onSelect = { index ->
                // 先把选中态切到目标：Pager 还在滑，灰块已经一步到位
                navTarget = index
                // 【2.8.5】500ms iOS 缓动（原默认 spring 约 250~350ms，太快）；
                // 连点时取消上一次动画，从当前位置转向新目标。
                tabSwitchJob?.cancel()
                tabSwitchJob = scope.launch {
                    pagerState.animateScrollToPage(index, animationSpec = TabSwitchSpec)
                }
            },
            modifier = Modifier.align(Alignment.BottomCenter)
        )


    // 【桌面版】下载管理/问题反馈/视频投屏/资源详情覆盖页暂未适配，
    // 入口统一给出占位提示（SettingsScreen 侧已屏蔽对应入口）。
    }
}