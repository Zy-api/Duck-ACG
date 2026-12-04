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
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

// 底部导航栏 4 个页签的切换动画。
//
// 原来用 PagerState.animateScrollToPage 的默认 spring（StiffnessMediumLow），
// 滑一页约 250~350ms 就到站 —— 用户反馈"切换太快了、不流畅"。
// 统一换成 500ms 的 iOS 缓动 tween（先快后缓、收尾柔顺），与页面推进
// 转场（480ms）同一套动画语言，观感整 App 一致。
private val TabSwitchSpec: AnimationSpec<Float> = tween(
    durationMillis = 500,
    easing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)
)

// 四个 Tab 的页序常量。必须与 [com.duck.acg.ui.BottomNavItems] 顺序一致
// —— 导航栏的选中态是按索引传给 pager 的，两者错位会导致「点 A 跳到 B」。
//
// 命名按内容而不是位置：TAB_ANIME 指番剧页（现在在第 1 格），
// TAB_RES 指资源库页（现在在第 3 格）。位置换了，名字不用跟着换。
const val TAB_ANIME = 0      // 首页：番剧目录 + 搜索（原「影视」页）
const val TAB_DOWNLOAD = 1   // 下载
const val TAB_RES = 2        // 库：收藏 + 追番 + 最近观看（原「资源」页改造）
const val TAB_SETTINGS = 3   // 设置

@Composable
fun MainScreen(
    vm: AppViewModel,
    selectedTab: Int,
    onTabSelected: (Int) -> Unit,
    onOpenProfile: () -> Unit,
    // 免登录未登录时点击「我的」头像卡片进入登录页
    onOpenLogin: () -> Unit = {},
    onOpenDownloadSettings: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenStorage: () -> Unit,
    onOpenFollowed: () -> Unit,
    onOpenAnimePlay: () -> Unit,
    // 「立即开通」→ 会员中心
    onOpenMemberCenter: () -> Unit,
    // 「每日签到」
    onOpenCheckIn: () -> Unit,
    // 「邀请好友」
    onOpenInvite: () -> Unit,
    // 扫码登录「扫码」入口（设置网格）
    onOpenQrScan: () -> Unit = {},
    onLogout: () -> Unit
) {
    val pagerState = rememberPagerState(initialPage = selectedTab) { 4 }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        runCatching { KazumiEngine.loadCatalog() }
    }

    // Tab 切换任务句柄：连点几个页签时取消上一次未播完的动画，
    // 从当前位置直接转向新目标，避免两个 scroll 动画互相抢 MutatorMutex
    // （旧代码并发 launch 时后一个会挂起等前一个自然结束，表现为"卡住"）。
    var tabSwitchJob by remember { mutableStateOf<Job?>(null) }

    // 导航栏选中态的唯一数据源 = 用户意图。
    //
    // 3.3.9 给灰底选中块加了渐变动画后，用户反馈"一闪一闪、上一个按钮还有
    // 残留动画"。根因：selectedIndex 之前取 `pagerState.targetPage ?: currentPage`，
    // 而 targetPage 不是 animateScrollToPage 的目标页，而是"滑动方向推断的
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
                // 默认 spring 约 250~350ms 到站 → 换 500ms iOS 缓动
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

    var detailResource by remember { mutableStateOf<ResourceItem?>(null) }
    // 下载页不再占底部导航格位，改由「我的 → 下载管理」进入。
    // 这里用一层覆盖页承载，返回即关闭（下载功能完整保留，只是换了入口）。
    var showDownloads by remember { mutableStateOf(false) }
    // 问题反馈覆盖页。必须在 MainScreen 这一层渲染：
    // 放在 SettingsScreen 内部会被 Pager 页面裁剪 + 本页无根容器 → 点击没反应。
    var showFeedback by remember { mutableStateOf(false) }
    // 视频投屏覆盖页。与反馈页同理，必须在 MainScreen 层承载。
    var showCast by remember { mutableStateOf(false) }
    // 消息管理覆盖页。与反馈页同理，必须在 MainScreen 层承载。
    var showMessageManage by remember { mutableStateOf(false) }

    // 导航栏样式：只有「悬浮底栏」才是悬浮覆盖在内容之上的玻璃胶囊；
    // 「默认」（白色卡片）是不悬浮的贴底实心条，任何主题下都必须预留出它的高度，
    // 否则内容会被白色卡片盖住最后一行。
    val settings by vm.settings.collectAsState()
    // 实时网络状态：搜索页离线时显示「加载失败」
    val net by vm.netState.collectAsState()
    val floatingNav = navStyleOf(settings.navStyle) == NAV_STYLE_FLOATING
    val navReserved = BottomNavReservedHeight +
        WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    // 液态玻璃采集源把 Pager 的页面内容写进离屏图层，
    // 供底部导航栏的玻璃面板/滑块采样 → 内容真的"穿过"玻璃被折射放大。
    // 采集层（这里）与采样层（导航栏内部）是两个独立节点，不会有循环引用。
    //
    // 性能：LayerBackdropNode 每帧 drawContent() + record 离屏图层
    // = Pager 四个页签内容每帧渲染两遍，滑动/切换时直接吃掉一半帧预算
    // （用户反馈"卡顿"的元凶）。只有「悬浮底栏」这一个消费者需要采样，
    // 默认白卡底栏不采样 → 不挂采集层，滑动立即恢复满帧。
    val contentBackdrop = if (floatingNav) rememberLayerBackdrop() else null

    // 关键改动导航栏不再放 Scaffold bottomBar —— bottomBar 会在屏幕底部
    // 圈出一条与页面同色的实心长条（灰色背板），把列表内容硬生生裁在条外。
    // 现改为：Pager 铺满整屏 + 导航栏悬浮覆盖在内容上方，
    // 封面等内容从白色胶囊后面穿过，玻璃折射采样到的也是真实内容。
    Box(
        modifier = Modifier
            .fillMaxSize()
            // 底层大背景改纯白：首页下拉时内容下沉会露出这一层，
            // 必须也是白的（原来 surfaceContainerLow 会露灰边）。
            // 四个 Tab 页各自都画了不透明底色，改这里不影响其它页观感。
            .background(Color.White)
    ) {
        HorizontalPager(
            state = pagerState,
            // 修复「切到别的 Tab 再切回来，推荐页封面变白」。
            //
            // 原因：Pager 默认只保留当前页，切走的页会被销毁（组合树丢弃）。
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
                // 垫一层与页面同色的底：让采集进 backdrop 的内容不透明。
                // 否则玻璃 blur 采样到透明像素（预乘黑）会让面板发灰发暗。
                .background(Color.White)
                .then(
                    // 预留逻辑改为看导航样式，而不是主题：
                    // - 悬浮底栏 → 内容全出血、直通底栏后面（iOS 玻璃折射效果）；
                    // - 默认白卡 → 不管什么主题都预留出导航栏高度。
                    if (floatingNav) Modifier else Modifier.padding(bottom = navReserved)
                )
                // 仅悬浮底栏需要玻璃采样时才挂采集层（layerBackdrop 参数
                // 非空，null 时不能调，用 then 条件挂载）；默认白卡底栏不采样。
                .then(contentBackdrop?.let { Modifier.layerBackdrop(it) } ?: Modifier)
        ) { page ->
            when (page) {
                // 第 1 格「首页」= 番剧页。用户要求影视页挪到首页位置，但沿用原首页
                // 的名字与房子图标，所以这里是 MovieScreen 而不是 HomeScreen。
                TAB_ANIME -> MovieScreen(
                    vm = vm,
                    onOpenPlay = onOpenAnimePlay,
                    // 流畅度优化：首页常驻（beyondViewportPageCount=4），但其顶层的
                    // hintIndex/轮播/todayBatch 定时器在页面不可见时仍会改状态→整页重组，
                    // 与用户当前滑动的页面抢主线程。传 active 让后台页停掉这些定时器。
                    active = pagerState.currentPage == TAB_ANIME
                )
                // 第 2 格由「下载」页换成「排行榜」页。
                // 点击榜单条目直接用 dongpian 源打开播放（与电影/电视剧页同一条链路）。
                TAB_DOWNLOAD -> RankingScreen(
                    online = net.online,
                    onOpenDongpian = { card ->
                        if (card.kind == "anime") {
                            // 排行榜「动漫」分段点开，与「动漫页面」走同一条
                            // ZEY4K 线路（ruleName=ZEY4K → useDongpian=false），播放源列表
                            // 与动漫页完全一致（少源：ZEY4K/ZEY4K2/官方A-C/ZEY/ZEY2/ZEY3），
                            // 不再用 dongpian 官方线路（按线路生成，源过多）。
                            // 电影/电视剧分段仍走 dongpian 官方线路，逻辑不变。
                            AnimePlaySession.open(
                                title = card.title,
                                cover = card.poster.ifBlank { card.backdrop },
                                query = card.title,
                                startUrl = "",
                                ruleName = "ZEY4K"
                            )
                        } else {
                            AnimePlaySession.open(
                                title = card.title,
                                cover = card.poster.ifBlank { card.backdrop },
                                query = card.id,
                                startUrl = "",
                                ruleName = "DONGPIAN:1080P-官方S",
                                // 带上片类型：只有动漫分段才允许切 ZEY4K/ZEY4K2
                                kind = card.kind,
                                // 详情块（封面右侧）用：年份 / 地区 / 题材 / 评分 / 真实热度
                                year = card.year,
                                area = card.area,
                                genre = card.genre,
                                rating = card.score,
                                hot = card.hits
                            )
                        }
                        onOpenAnimePlay()
                    }
                )
                // 第 3 格「收藏」= 纯收藏列表 + 最近观看（原「库」页去掉追番页签）。
                // 原「资源」页（HomeScreen）的两张输入卡按当前决定原地保留，
                // 只是不再挂在这一格上 —— 下载页/内置浏览器仍在用它的直链与
                // BT 能力入口，故 HomeScreen 整体保留但不再被本文件调用。
                TAB_RES -> LibraryScreen(
                    vm = vm,
                    onOpenResource = { detailResource = it },
                    onOpenPlay = onOpenAnimePlay,
                )
                TAB_SETTINGS -> SettingsScreen(
                    vm = vm,
                    onOpenProfile = onOpenProfile,
                    onOpenLogin = onOpenLogin,
                    onOpenDownloadSettings = onOpenDownloadSettings,
                    onOpenAbout = onOpenAbout,
                    onOpenMemberCenter = onOpenMemberCenter,
                    onOpenCheckIn = onOpenCheckIn,
                    onOpenInvite = onOpenInvite,
                    onOpenQrScan = onOpenQrScan,
                    onOpenStorage = onOpenStorage,
                    onOpenFollowed = onOpenFollowed,
                    onOpenPlay = onOpenAnimePlay,
                    // 「下载管理」入口：下载页已从底部导航移出，
                    // 这里改为打开覆盖式下载页（不再切 Tab）。
                    onGoDownloads = { showDownloads = true },
                    // 问题反馈入口（覆盖式全屏页）
                    onOpenFeedback = { showFeedback = true },
                    // 视频投屏入口（覆盖式全屏页）
                    onOpenCast = { showCast = true },
                    // 消息管理入口（覆盖式全屏页，替代原联系我们弹窗）
                    onOpenMessageManage = { showMessageManage = true },
                    onLogout = onLogout
                )
            }
        }

        // 悬浮导航栏：只有白色胶囊本体，四周全透出页面内容
        ThemedBottomNav(
            // 改用 navTarget（点击意图）：一步跳到目标按钮，
            // 不再用 pagerState.targetPage（那是滑动方向推断值，会让灰块
            // 在滑动途中"路过"中间按钮，渐变动画下表现为一闪一闪+残留）。
            selectedIndex = navTarget,
            onSelect = { index ->
                // 先把选中态切到目标：Pager 还在滑，灰块已经一步到位
                navTarget = index
                // 500ms iOS 缓动（原默认 spring 约 250~350ms，太快）；
                // 连点时取消上一次动画，从当前位置转向新目标。
                tabSwitchJob?.cancel()
                tabSwitchJob = scope.launch {
                    pagerState.animateScrollToPage(index, animationSpec = TabSwitchSpec)
                }
            },
            backdrop = contentBackdrop,
            modifier = Modifier.align(Alignment.BottomCenter)
        )

        // 「继续观看」启动弹窗：导航栏上方一点点，5 秒倒计时自动收起。
        // 冷启动进 App 弹一次（进程内不重复），点播放键直接回到上次进度继续看。
        ContinueWatchingPopup(
            bottomPad = navReserved,
            onOpenPlay = onOpenAnimePlay,
            modifier = Modifier.align(Alignment.BottomCenter)
        )

    // 覆盖页：侧滑进出场动画 + 跟手返回。
    //
    // 用户最早要求「视频投屏/问题反馈/下载管理 进出动画改成侧滑」——
    // 这就是 SideSlideCover：进场从右整屏滑入（340ms）、退场向右整屏滑出（260ms），
    // 顶栏返回按钮 / 系统返回键 / 侧滑返回手势都走出场动画，流畅不跳变。
    // SwipeBackBox 在里面继续负责跟手返回（设置里的「侧滑返回」开关控制）。
    if (showDownloads) {
        com.duck.acg.ui.SideSlideCover(
            onClosed = { showDownloads = false },
            swipeBackEnabled = settings.swipeBack
        ) { close, register ->
            // 分层返回：剧集详情页侧滑/返回键先回列表；侧滑手势走
            // SwipeBackBox 的 layeredBack 统一调度（跟手动画不受影响）。
            DownloadsScreen(
                vm = vm,
                onBack = close,
                registerBackAction = register,
                swipeBackEnabled = settings.swipeBack
            )
        }
    }

    // 问题反馈覆盖层：从「我的 → 问题反馈」进入。
    if (showFeedback) {
        com.duck.acg.ui.SideSlideCover(
            onClosed = { showFeedback = false },
            swipeBackEnabled = settings.swipeBack
        ) { close, _ ->
            FeedbackScreen(vm = vm, onBack = close)
        }
    }

    // 视频投屏覆盖层：从「我的 → 视频投屏」进入。
    // 投屏页内部有层次返回（结果页→待机页→退出），退到待机页再退才关页。
    // 分层返回通过 registerBackAction 注册给 SideSlideCover →
    // SwipeBackBox，页面内部不再自己注册 BackHandler（否则会抢走预侧滑事件）。
    if (showCast) {
        com.duck.acg.ui.SideSlideCover(
            onClosed = { showCast = false },
            swipeBackEnabled = settings.swipeBack
        ) { close, registerBackAction ->
            CastScreen(vm = vm, onBack = close, registerBackAction = registerBackAction)
        }
    }

    // 消息管理覆盖层：从「我的 → 消息管理」进入（替代原联系我们弹窗）。
    if (showMessageManage) {
        com.duck.acg.ui.SideSlideCover(
            onClosed = { showMessageManage = false },
            swipeBackEnabled = settings.swipeBack
        ) { close, _ ->
            com.duck.acg.ui.screens.MessageManageScreen(vm = vm, onBack = close)
        }
    }

    // 搜索页：热搜榜 + 搜索历史，点击首页搜索框进入。
    // 渲染在根层最后（下载管理/投屏之后）—— 它是整屏新页，直接盖住
    // 底部导航栏即可，不需要任何"进搜索页就隐藏导航栏"的自动隐藏逻辑
    // （用户反馈"搜索页面加导航栏干嘛…都新页面了，肯定会挡住啊"）。
    // 进出场 = SideSlideCover 侧滑动画；预侧滑返回。
    if (com.duck.acg.ui.screens.SearchLandingGate.visible) {
        com.duck.acg.ui.SideSlideCover(
            onClosed = { com.duck.acg.ui.screens.SearchLandingGate.visible = false },
            swipeBackEnabled = settings.swipeBack
        ) { close, registerBackAction ->
            SearchLandingScreen(
                hint = com.duck.acg.ui.screens.SearchLandingGate.hint,
                online = net.online,
                // 分层返回：结果页 → 着陆页 → 退出搜索页
                registerBackAction = registerBackAction,
                onOpenPlay = {
                    // 关掉搜索页再进播放页，返回时回到首页而不是搜索页
                    com.duck.acg.ui.screens.SearchLandingGate.visible = false
                    onOpenAnimePlay()
                }
            )
        }
    }

    // 首页「筛选」页：与搜索页同层级，在根层渲染。
    if (com.duck.acg.ui.screens.FilterGate.visible) {
        com.duck.acg.ui.SideSlideCover(
            onClosed = { com.duck.acg.ui.screens.FilterGate.visible = false },
            swipeBackEnabled = settings.swipeBack
        ) { close, registerBackAction ->
            com.duck.acg.ui.screens.FilterScreen(
                online = net.online,
                onBack = close,
                onOpenPlay = {
                    // 保留筛选页：从播放页返回时仍回到筛选结果，而不是首页
                    onOpenAnimePlay()
                }
            )
        }
    }
    }

    detailResource?.let { resource ->
        ResourceDetailDialog(
            vm = vm,
            resource = resource,
            onDismiss = { detailResource = null }
        )
    }

}