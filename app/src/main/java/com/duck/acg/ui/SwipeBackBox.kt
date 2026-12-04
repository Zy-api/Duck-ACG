package com.duck.acg.ui

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

// 跟手侧滑返回容器 —— 系统预测性返回驱动。
//
// ## 布局结构必须单一分支
// 不管开关开不开，Box 结构都一样 —— enabled 只控制 PredictiveBackHandler
// 的注册与否。上一版用 if(!enabled) early-return 两个不同分支，用户在设置里
// 点开「侧滑返回」的瞬间，分支切换导致整个 content 重组、滚动位置全部丢失
// —— 这就是"点开启按钮页面回到顶部"的原因。
//
// ## 侧滑方向fix207 修正：向右
// 返回是"回到上一页"，上一页在左边，所以当前页要向右滑走（+x），
// 左边露出下一层 —— 和系统预侧滑、iOS 侧滑方向一致。上一版往左推是反的。
//
// ## 下一层显示什么
// - 覆盖页（下载管理/问题反馈/投屏）：调用方传 [scrim] = Transparent，
// 且外层 Box 不铺底色 —— 页面右移时直接露出真实的上一个页面（主页面）。
// - 导航二级页：下层页面此刻已被导航层卸载，拿不到真实内容，
// 用「模拟上一层」底衬（深灰渐变 + 左缘高光线 + 阴影）示意，观感接近 iOS。
//
// ## 手势源
// 系统预测性返回（PredictiveBackHandler）：系统把手势进度（0→1）实时发给
// App，App 驱动页面跟手。系统设置里的「预测性返回/预侧滑」开启时才有
// 实时跟手；未开启时手势结束才收到回调，页面直接播放滑出动画（仍正确返回）。
@Composable
fun SwipeBackBox(
    enabled: Boolean,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    // 页面滑走后露出的"下一层"底色。
    // 覆盖页传 Color.Transparent（露出真实的上一个页面）；
    // 导航二级页用默认的模拟层底衬。
    scrim: Color = SimulatedLayerColor,
    // 页面的"分层返回"函数（由调用方传入的共享槽位）。
    //
    // 为什么要有它：投屏页这类页面内部有多层状态（待机 → 扫描中 → 结果），
    // 返回键要先退一层而不是直接关页。但页面不能自己注册 BackHandler
    // —— 那会抢走预侧滑的进度事件（见上方说明）。
    //
    // 契约：函数返回 Boolean：true = 这次返回已被页面消化（只退了一层，
    // 页面还在，容器滑回原位）；false = 退无可退，容器真正关页。
    layeredBack: MutableState<(() -> Boolean)?>? = null,
    // 手势开始回调 —— 在系统第一次下发 progress 时触发。
    //
    // 现在承担关键职责：调用方在这里立刻弹栈，
    // 让上一页成为导航层的真实当前页；被弹掉的页交给浮层继续滑。
    onGestureStart: (() -> Unit)? = null,
    // 提交返回后的回调（动画播完、[onBack] 之前）。
    onGestureEnd: (() -> Unit)? = null,
    // 手势取消（中途松手回弹）回调。
    //
    // 因为 [onGestureStart] 已经弹了栈，取消时必须把页推回去，
    // 否则用户会"滑一半又缩回来，但页面已经回退"了。
    onGestureCancel: (() -> Unit)? = null,
    // 下一层的真实内容。
    //
    // 用户反馈："左边显示上一级页面的问题，不显示，它显示纯白色"。
    // 之前 [scrim] 只能铺一层纯色 —— 覆盖页场景下透出来的是白底，
    // 导航二级页场景下是一块浅灰，都不是"上一级页面"。
    //
    // 现在由调用方把"上一级页面长什么样"以 Composable 形式传进来：
    // - 导航层：传 [previous] 那一屏的渲染结果；
    // - 覆盖页：主界面内容本来就在同层，传 null 即可（天然可见）。
    //
    // 传了就优先渲染它，[scrim] 退化为"等内容还没准备好的占位底色"。
    below: (@Composable () -> Unit)? = null,
    // "即将从返回按钮/返回键退出"的待处理标记。
    //
    // 用户反馈："软件设置、存储分析、关于我们的返回按钮为什么没有动画，
    // 侧滑返回就有"。原因：返回按钮直接 `nav.pop()` 弹栈，绕过了本组件的
    // 退场动画。
    //
    // 现在页面返回按钮改成 `nav.back()`：只把这个标记置 true，由本组件
    // 播放与侧滑一致的滑出动画，动画结束才真正弹栈。
    //
    // ## 为什么是布尔而不是递增整数
    // 上一版用整数令牌 + `if (isTop) token else 0`，页面从栈顶变成非栈顶
    // 时值会从 N 掉回 0（反向变化），被 LaunchedEffect 误判成"又收到一次
    // 返回"，导致下层页也跟着滑走 → 白屏。布尔标记只有 true→false 单向
    // 消费，不会误触发。
    pendingBack: Boolean = false,
    // 消费掉上面的标记（由本组件在开始播放动画时调用）。
    onConsumeBack: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val cornerRadius: Dp = rememberScreenCornerRadius()

    // 手势进度驱动的位移（px）：0 = 原位，正数 = 已向右滑出多少
    val offsetPx = remember { Animatable(0f) }
    var screenWidth by remember { mutableFloatStateOf(0f) }
    val closing = remember { booleanArrayOf(false) }
    val backState = rememberUpdatedState(onBack)

    // 页面的分层返回函数槽位。调用方没传就自建一份（导航二级页
    // 等不需要分层的场景用不到，保持 API 简单）。
    val ownLayeredBack = remember { mutableStateOf<(() -> Boolean)?>(null) }
    val layeredBackState = layeredBack ?: ownLayeredBack

    fun commitToBack() {
        if (closing[0]) return
        closing[0] = true
        scope.launch {
            // 滑出动画加墙钟兜底：帧时钟一旦停摆（切后台瞬间、ROM 冻结渲染、
            // 协程异常），animateTo 会永远挂起 —— 页面冻在半路、closing 已置位、
            // 所有返回入口全部失效，只能杀进程。最多等 1.2 秒就强制继续走
            // 返回逻辑，宁可瞬间跳变也绝不卡死。
            runCatching {
                withTimeoutOrNull(EXIT_MS + 800L) {
                    offsetPx.animateTo(screenWidth, tween(EXIT_MS, easing = IOS_EXIT_EASING))
                }
                offsetPx.snapTo(screenWidth)
            }
            // 优先走页面的分层返回（投屏页：结果页→待机页）。
            // 页面消化掉了就打住、把 closing 复位并滑回原位；否则才真正关页。
            val layered = layeredBackState.value
            val consumed = if (layered != null) {
                runCatching { layered() }.getOrDefault(false)
            } else false
            if (consumed) {
                offsetPx.snapTo(0f)
                closing[0] = false
                // 只是退了一层，页面还在 → 立刻解冻（下层无需再保持）
                runCatching { onGestureEnd?.invoke() }
            } else {
                backState.value()
                // 解冻必须晚于导航切换完成。
                // 现在保持冻结，等 80ms 让 AnimatedContent 把新页就位，
                // 之后再把 below 交还给实时值 —— 这样切换过程中下层始终不变。
                delay(80L)
                runCatching { onGestureEnd?.invoke() }
            }
        }
    }

    fun bounceBack() {
        scope.launch {
            // 同样加墙钟兜底：回弹动画挂起时直接归位，保证页面恢复可用
            runCatching {
                withTimeoutOrNull(RESET_MS + 600L) {
                    offsetPx.animateTo(0f, tween(RESET_MS, easing = IOS_EXIT_EASING))
                }
                offsetPx.snapTo(0f)
            }
        }
    }

    // 返回按钮触发的滑出：与侧滑提交走同一条路径（commitToBack），
    // 只是起点不同 —— 侧滑时页面已经跟手位移了一部分，按钮返回时从 0 开始，
    // 由 animateTo 自己补完整段滑动，观感一致。
    //
    // 用布尔标记而不是递增令牌：标记只有 true→false 单向消费，
    // 不会出现"页面从栈顶降为下层时值回退 → 误触发"的问题。
    //
    // ⚠️ 执行顺序（上一版白屏的教训）：
    // `onConsumeBack` 会修改导航层的状态。如果在组合期间同步调用，
    // Compose 会在同一帧内重组；若把 LaunchedEffect 包在 `if (pendingBack)`
    // 里，标记一变 false 该 effect 就被取消 → 动画根本没跑，页面停在
    // "待返回"状态 → 白屏且点不动。
    // 所以：LaunchedEffect 常驻（不包 if），只监听 pendingBack 变成 true 的那次。
    LaunchedEffect(pendingBack) {
        if (!pendingBack) return@LaunchedEffect
        // 让出一帧，确保本次组合提交完成（避免在组合中写状态）
        kotlinx.coroutines.yield()
        runCatching { onConsumeBack?.invoke() }
        commitToBack()
    }

    // ── 容器兜底层 ──
    // 预侧滑时页面右移，左边露出这一层。
    // 优先渲染调用方给的真实下层内容（below）—— 这才是"显示上一级"；
    // 没有 below 时退回 scrim 纯色（覆盖页传 Transparent → 直接透出同层的
    // 主界面内容，天然就是上一级）。
    Box(modifier = modifier.fillMaxSize()) {
        if (below != null) {
            // 真实下一层：铺满整屏，不参与任何位移/缩放
            Box(modifier = Modifier.fillMaxSize()) { below() }
        } else if (scrim != Color.Transparent) {
            // 模拟层：拿不到真实下层时的纯色占位
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(scrim)
            )
        }
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val wPx = with(density) { maxWidth.toPx() }
            SideEffect { if (screenWidth != wPx) screenWidth = wPx }

            // 跟手映射上限：progress=1 时页面滑出的距离（屏宽的 45%）
            val maxPullPx = wPx * MAX_PULL_FRACTION

            PredictiveBackHandler(enabled = enabled && !closing[0]) { progress ->
                // 先问页面能不能自己消化这次返回，再决定要不要动容器。
                //
                // 上一版的顺序是反的：commitToBack 先把整页滑出屏幕（露出下面的
                // 主界面/「我的」），滑完才调用 layered() 问"这一下该你处理吗"，
                // 得到 true 再 snapTo(0) 滑回来。
                // 用户看到的就是：在下载管理的剧集页按返回 → 先整屏滑到「我的」
                // → 又弹回下载管理列表。反馈原话："怎么又返回到我的页面再到下载
                // 管理页面"。逻辑"对"，观感完全错。
                //
                // 现在把判断放到最前面：页面能消化（剧集详情 → 列表、投屏结果页
                // → 待机页）就立刻处理并 return，容器位移始终为 0，一帧都不外露。
                val layeredNow = layeredBackState.value
                if (layeredNow != null && runCatching { layeredNow() }.getOrDefault(false)) {
                    // 系统已经把手势进度流递过来了，必须读干净，否则会被判定为
                    // 手势中途取消而触发回弹/取消态。
                    runCatching { progress.collect { } }
                    offsetPx.snapTo(0f)
                    closing[0] = false
                    return@PredictiveBackHandler
                }

                var committed = false
                var settled = false
                // 手势第一刻就通知调用方冻结下层。
                // 必须在这里（而不是 commitToBack）—— 那时栈已经弹了，
                // previous 已经变成"再上一层"，冻不到正确的内容。
                runCatching { onGestureStart?.invoke() }
                try {
                    // 收集手势进度驱动页面跟手。
                    //
                    // ⚠️ 事件流"正常结束"一律视为提交返回，这是关键语义：
                    // - 预测手势提交：系统关闭事件流 → collect 正常完成 → 提交；
                    // - 系统未开预测性返回 / 普通返回键：PredictiveBackHandler
                    //   收到的是空流，collect 立即完成 —— 此时也必须提交返回。
                    //   上一版用 firstOrNull 循环，空流第一次取值就是 null，
                    // 被当成"位移还很小"走了回弹分支，导致这些设备上二级页
                    // 侧滑/返回键永远不返回（用户反馈"改了跟没改一样"）。
                    //
                    // 超时兜底：有的 ROM 会把进行中的手势直接丢弃（既不提交
                    // 也不取消），collect 永远挂起 → 页面冻在半路。最多等
                    // 1.5 秒，超时按当前位移自行收尾（过 1/3 提交、否则回弹）。
                    val flowFinished = withTimeoutOrNull(GESTURE_DROP_TIMEOUT_MS) {
                        progress.collect { event ->
                            val p = event.progress.coerceIn(0f, 1f)
                            offsetPx.snapTo(p * maxPullPx)
                        }
                        true
                    } ?: false
                    settled = true
                    if (flowFinished) {
                        committed = true
                    } else if (offsetPx.value > wPx * GESTURE_DROP_COMMIT_FRACTION) {
                        // 手势被 ROM 丢弃且位移已过阈值：按提交收尾，符合手势意图
                        committed = true
                    } else {
                        // 手势被丢弃且位移很小：回弹归位，页面恢复可用
                        bounceBack()
                        runCatching { onGestureEnd?.invoke() }
                    }
                } finally {
                    if (!committed && !settled) {
                        // 手势取消（系统明确下发 cancel，协程被终止）：回弹，并解除冻结
                        bounceBack()
                        runCatching { onGestureEnd?.invoke() }
                    }
                }
                if (committed) commitToBack()
            }

            // 模拟层的左缘高光线：像一页纸的边缘，增强"底下还有一页"的层次。
            // 只在导航二级页（scrim != Transparent）时画；覆盖页露真实下层。
            if (scrim != Color.Transparent) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                0f to Color.White.copy(alpha = 0.18f),
                                0.004f to Color.Transparent
                            )
                        )
                )
            }

        // 页面本体：向右滑出 + 轻微缩小 + 左缘圆角裁切
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationX = offsetPx.value
                    val f = (offsetPx.value / wPx.coerceAtLeast(1f)).coerceIn(0f, 1f)
                    val s = 1f - 0.05f * f
                    scaleX = s
                    scaleY = s
                    // 圆角是固定值，不随滑动进度变化 —— 用户明确要求：
                    // "不能固定一个圆角吗"。上一版圆角 = cornerRadius * f（跟位移
                    // 缩放），起步时接近 0，左上/左下看起来就是直角白块。
                    // 一加预侧滑的卡片圆角是全程恒定的，这里对齐那个观感。
                    // cornerRadius 由 ScreenCorners 按机型自动检测给出（固定值）。
                    val cf = cornerRadius
                    // 右移时页面左缘会"离开屏幕左边"，给左缘加圆角更像一页浮起的卡片
                    shape = RoundedCornerShape(
                        topStart = cf,
                        topEnd = 0.dp,
                        bottomEnd = 0.dp,
                        bottomStart = cf
                    )
                    // clip 不再依赖阈值：只要发生位移就恒定裁切，
                    // 避免上一版 "offsetPx > 0.5f" 这类临界判断导致圆角时有时无。
                    clip = f > 0.001f
                    // 离屏方向加一点阴影感：页面背后垫一层渐变
                    shadowElevation = f * 24f
                }
        ) {
            content()
        }
        }
    }
}

// 模拟"上一层"的底衬色（导航二级页用；覆盖页传 Transparent 露真实下层）。
//
// 原来用的是深灰 #17171A —— 用户反馈"预侧滑左边那里有时显示黑色"，
// 就是它。App 整体是白/浅灰浅色主题（themes.xml 的 windowBackground 为白），
// 侧滑时左边突然出现一大片深灰，观感就是"黑"。改成浅灰，和页面底色同族，
// 只作为"底下还有一页"的暗示，不抢视觉。
private val SimulatedLayerColor = Color(0xFFF2F2F4)

// 跟手映射：progress=1 时页面位移占屏宽的比例。
private const val MAX_PULL_FRACTION = 0.45f

// 判定返回后，页面滑出屏幕的时长。
// 滑入/滑出统一缓动：iOS cubic-bezier(0.32,0.72,0,1)，
// 先快后缓、收尾柔顺——比 FastOutSlowIn 更"丝滑"（用户反馈原动画太快太生硬）。
private val IOS_EXIT_EASING = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)

// EXIT_MS 320 → 400：用户反馈返回动画"太快"，配合本轮
// 消除 layerBackdrop 双渲染卡顿后放慢不再掉帧。
private const val EXIT_MS = 400

// RESET_MS 260 → 300：回弹同步放缓。
private const val RESET_MS = 300

// 预测性返回手势中，两个进度事件之间允许的最大间隔。
// 超过它就认定手势被 ROM 丢弃（既不提交也不取消），按当前位移自行收尾。
private const val GESTURE_DROP_TIMEOUT_MS = 1500L

// 手势被丢弃时按位移决定收尾方式的阈值（占屏宽比例）。
// offset = progress * MAX_PULL_FRACTION，此值 ≈ progress 0.33：
// 滑过 1/3 就当作提交返回，没滑到就回弹归位。
private const val GESTURE_DROP_COMMIT_FRACTION = 0.15f

// 覆盖页的侧滑进出场动画（用户最早要求的那套）。
//
// 「视频投屏 / 问题反馈 / 下载管理」这三个页面：
// - 进场：从右侧整屏滑入（340ms）
// - 出场：向右滑出整屏（260ms），滑完才真正关闭
// - 系统返回键 / 侧滑返回手势 → 也走出场动画（丝滑不跳变）
//
// 与 [SwipeBackBox] 的分工：SwipeBackBox 管"跟手返回"（手势进度驱动），
// 本组件管"进出场"（状态驱动）。两者动画方向一致（都向右），叠加时
// 页面已经在屏外，视觉上无跳变。
//
// @param onClosed 出场动画播完后的真正关闭回调（把 showXxx 置 false）
// @param content  入参是 close()：页面顶栏的返回按钮应调它，
// 这样按钮返回也能播放出场动画。
@Composable
fun SideSlideCover(
    onClosed: () -> Unit,
    swipeBackEnabled: Boolean,
    modifier: Modifier = Modifier,
    scrim: Color = Color.Transparent,
    content: @Composable (close: () -> Unit, registerBackAction: ((() -> Boolean) -> Unit)?) -> Unit
) {
    // 0 = 页面在屏幕右侧外，1 = 页面原位。单一 Animatable 驱动进出两个方向。
    //
    // 为什么不用 animateFloatAsState 在组合层读值：那会让动画每帧重组整个
    // 覆盖层（连同下层真实页面一起），内容重的页面（法律信息全文、播放页）
    // 每帧重组一遍正文，掉帧严重时动画卡在中途。现在 slide.value 只在
    // graphicsLayer 内部读取（延迟读取），每帧只重绘、零重组。
    val slide = remember { Animatable(0f) }
    var leaving by remember { mutableStateOf(false) }
    val onClosedState = rememberUpdatedState(onClosed)

    // 进场：从右侧整屏滑入（480ms）。加墙钟上限：帧时钟一旦停摆
    // （切后台瞬间、ROM 冻结渲染），animateTo 会永远挂起 —— 页面停在
    // 半路点不动。超时直接就位，保证页面完整可见、可交互。
    LaunchedEffect(Unit) {
        withTimeoutOrNull(1600L) {
            slide.animateTo(1f, tween(480, easing = IOS_EXIT_EASING))
        }
        if (!leaving) slide.snapTo(1f)
    }

    fun close() {
        if (leaving) return
        leaving = true
    }

    // 出场：向右整屏滑出，动画播完才真正关闭。
    LaunchedEffect(leaving) {
        if (!leaving) return@LaunchedEffect
        withTimeoutOrNull(1200L) {
            slide.animateTo(0f, tween(400, easing = IOS_EXIT_EASING))
        }
        onClosedState.value()
    }

    // 出场兜底：无论动画因为什么原因没跑完（协程被取消、帧时钟停摆、
    // ROM 掉帧、状态竞态），最多 1.25 秒后强制关闭。老代码只有
    // "动画播完才 onClosed" 一条路，一旦卡住，返回按钮的 close() 因
    // leaving 已置位直接短路、系统返回也被 closing 挡住，用户只能杀进程。
    LaunchedEffect(leaving) {
        if (!leaving) return@LaunchedEffect
        delay(1250L)
        onClosedState.value()
    }

    // 页面注册进来的「分层返回」函数（投屏页：结果页→待机页）。
    // 页面通过我们放进 content 的注册函数把它交上来，我们原样转发给
    // SwipeBackBox —— 由 SwipeBackBox 在手势结束时优先调用。
    val layeredBack = remember { mutableStateOf<(() -> Boolean)?>(null) }
    val register: (() -> Boolean) -> Unit = remember {
        { handler -> layeredBack.value = handler }
    }

    // 层级顺序：SwipeBackBox 必须在最外层 —— Compose 的 BackHandler 是
    // 「后注册者优先」，SwipeBackBox 在最后组合，预测性返回的进度事件
    // 才能完整交给它；页面内部的分层返回不走自己的 BackHandler，
    // 而是通过 register 写进槽位，由 SwipeBackBox 统一调度。
    SwipeBackBox(
        enabled = swipeBackEnabled,
        onBack = { close() },
        scrim = scrim,
        modifier = modifier,
        layeredBack = layeredBack
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    // slide 在绘制层读取：0→1 从右侧滑入，1→0 向右滑出
                    translationX = (1f - slide.value) * size.width
                    alpha = 0.6f + 0.4f * slide.value
                }
        ) {
            content({ close() }, register)
        }
    }
}
