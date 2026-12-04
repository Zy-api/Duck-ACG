package com.duck.acg.ui

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
// 下拉时顶部露出区域的背景色
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlin.math.exp
import kotlin.math.sqrt
import kotlin.random.Random

// 下拉刷新 —— 完全按参考 App 录屏（30fps 逐帧测量）+ 逆向
// com.video.drawable.ShatterAnimationView / RefreshHeaderView 得到的行为实现：
//
// 1. 下拉过程中：只有内容跟手下沉，没有指示器（录屏 f_022-033 上方是空的）；
// 2. 松手触发刷新：4 根黑色呼吸条瞬间出现，"骑"在内容上方
// （条底边与内容顶边的间距恒定 ~34dp，随内容起落），内容回落并停在 ~72dp；
// 3. 刷新期间：条持续呼吸（相位循环 len = |H − 2·p·H|，p 每帧递增、>1 回绕）；
// 4. 刷新完成：把条按当前相位快照成粒子 → 原位碎裂（蜜蜂 ShatterAnimationView
// 算法照抄）+ 振动 + 内容回落，三者同时开始（录屏 f_061-068：条先颗粒化，
// 再向外飞散、微缩、二次淡出；碎片不跟内容回落，留在原位消散）。
//
// 碎裂算法（逆向自 ShatterAnimationView.ir()/mp()/onDraw() + 录屏像素级尘化校准）：
// - 条按 1.1dp 行高 · 每行竖切 5 列切分；每格 85% 保留（15% 丢弃 → 蛀洞）；
// 保留格再以 30% 概率竖半切一刀 → ≈0.6dp 微尘；总量 ≈370 粒；
// - 粒子仅离心径向初速（上/下对称）+ 随机抖动；无向下偏置、无重力→ 不整体下坠，仅原地向外消散；
// 外扩 / 随机漂移集中在后半程（lp²）：前半程保持条形、快消失时才炸开散落；
// - 每粒子带总旋转角、最小缩放、启动延迟 se、随机横向漂移；
// - 局部进度 lp = (t − se)/(1 − se)：lp≤0 原位静止；否则
// 位移 = 离心初速 × (1 − e^(−K·lp)) + 水平外扩·lp² + 漂移·lp²，角度 = 总角 × lp，
// 缩放 = 1 − (1−tk)·lp，alpha = lp<½ ? 1 : (1−(lp−½)·2)² 。
//
// 几何（录屏实测 1080p/3x → dp）：条宽 6dp，中心间距 11dp，整组 39dp，
// 最长 25dp，最短=圆点，条组区域高 34dp。

private const val WAVE_COUNT = 4
private const val WAVE_PERIOD_MS = 1200f            // 相位循环周期
private const val AREA_HEIGHT_DP = 34               // 条组区域高
private const val GROUP_WIDTH_DP = 39f              // 条组区域宽（6 + 3×11）
private const val BAR_WIDTH_DP = 6f                 // 条宽
private const val BAR_SPACING_DP = 11f              // 条心间距
private const val MAX_BAR_LEN_DP = 25f              // 呼吸振幅（最长条）
private const val MAX_PULL_DP = 110f                // 下拉时内容最大下沉
private const val HOLD_DP = 60f                     // 刷新期间内容停留位置（≈触发点位移，松手不再额外下移）
private const val RIDER_GAP_DP = 9f                 // 条组区域底边 = 内容顶上移 9dp（实测 34dp 间距 - 区域内边距）
private const val REFRESH_MIN_MS = 780L             // 统一刷新展示时长：太快看不清、太慢又拖，取中间值
private const val SHATTER_AREA_H_DP = 200f          // 碎裂层高度（向下延伸，让碎片下落可见，不被裁剪）
private const val SHATTER_AREA_W_DP = 120f          // 碎裂层宽度（加宽，给水平散开留出空间，不再裁切）

// ---- 动画参数 ----
private const val HOLD_ANIM_MS = 520                 // 松手后内容滑到停留位时长（放慢，更顺滑）
private const val BARS_APPEAR_DP = 50f               // 内容下沉到此位移时条才出现（条高34+顶距10+留白6），
                                                     // 等卡片下沉到不再挡住条、且留出一点空白后才显形
private const val BOUNCE_DAMPING = 0.55f             // 回弹阻尼比：0.55≈过冲11%，0.4过冲25%太大

// ---- 碎裂参数（逆向 蜜蜂 ShatterAnimationView.ir()/mp()/onDraw()）----
// 蜜蜂 ShatterAnimationView 行为：
// - 位图按网格切分；每格按概率保留（蛀洞）；保留格按概率再三等分（上左/上右/下）；
// - 粒子初速 = 离心径向 + 随机抖动；带重力下落（dy += grav·GRAV_K·lp²）；
// - 位移 = 初速·(1−e^(−K·lp)) + 重力·lp²；角度线性、缩放线性、alpha 后半程二次淡出。
// 这里保持原有细尘网格（视觉更接近录屏），重新开启重力与向下初速偏置，
// 使碎片像蜜蜂一样"先保持条形 → 后半程炸开并微微下坠消散"。
private const val SHATTER_MS = 820                  // 碎裂总时长（放慢到 820ms，碎片能看清散开过程）
private const val DUST_CELL_DP = 0.75f              // 尘粒网格行高
private const val COLS_PER_BAR = 8                  // 每条竖切列数（6dp/8 ≈ 0.75dp）
private const val KEEP_PROB = 0.80f                 // 网格保留率（20% 丢弃 → 蛀洞）
private const val SPLIT_PROB = 0.5f                 // 竖半切概率
private const val MIN_PIECE_DP = 0.32f              // 最小粒子边长
private const val TINY_PX_DP = 1.6f                 // 小于此尺寸走快速绘制路径
private const val DECAY_K = 4.5f                    // e^(−K·lp) 爆炸缓出曲线
private const val VX_K = 18f                        // 水平初速系数（dp/s，按离心比）
private const val VX_JITTER = 4f                    // 水平抖动幅度（dp/s）
private const val VY_K = 14f                        // 垂直离心系数（dp/s）
private const val VY_DOWN_BIAS = 8f                 // 蜜蜂 vy 中的向下偏置（dp/s，所有粒子微向下）
private const val GRAV_K = 12f                      // 重力系数（dp·lp²，粒子后半程下坠）
private const val SPREAD_K = 1.1f                   // 水平持续外扩系数（dp·lp）
private const val DRIFT_K = 6f                     // 每粒随机横向漂移（dp·lp²）
private const val ROT_SPAN = 60f                    // 总旋转角范围（±30°）
private const val MIN_SCALE_MIN = 0.45f             // 最小缩放下限
private const val MIN_SCALE_RAND = 0.4f             // 最小缩放随机量
private const val DELAY_DIST = 0.2f                 // 启动延迟·离心距离系数
private const val DELAY_RND = 0.14f                 // 启动延迟·随机量

// 初始相位：4 根条均匀错开 0/¼/½/¾，对称伸缩下始终可见，形成连贯波浪呼吸。
private val INITIAL_PHASES = listOf(0f, 0.25f, 0.5f, 0.75f)

private val BAR_COLOR = Color(0xFF111111)

// 碎片粒子（逆向自 ShatterAnimationView$du；坐标/速度为条组局部像素）
private class ShatterPiece(
    val x: Float, val y: Float, val w: Float, val h: Float,   // 源矩形
    val vx: Float, val vy: Float,                             // 初速（dp/s）
    val grav: Float,                                          // 重力系数（gh）
    val rot: Float,                                           // 总旋转角（度，qt）
    val minScale: Float,                                      // 最小缩放（tk）
    val delay: Float,                                         // 启动延迟（se，0..1）
    val driftX: Float                                         // 随机横向漂移（dp·lp²，破条带）
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WaveBarsPullRefresh(
    onRefresh: suspend () -> Unit,
    modifier: Modifier = Modifier,
    // 外部驱动的加载态：true 时与下拉刷新同款动效——内容自动下沉到
    // HOLD 位、顶部 4 根黑条呼吸；变回 false 后内容回落。供播放页拉取剧集等
    // "自动加载"场景复用（不触发碎裂/振动，那两个只属于下拉完成瞬间）。
    autoLoading: Boolean = false,
    // 内容下沉时顶部露出的背景色。默认白（多数页面本身就是白底）；
    // 「我的」页传 PageGray，让下沉露出的区域与页面底色无缝衔接。
    backgroundColor: Color = Color.White,
    // 讨论 tab 传 false：评论区自身用 LazyColumn 滚动，不能再套一层
    // 下拉刷新位移（否则滑评论时 translationY 会把整块连输入行一起平移）。
    enabled: Boolean = true,
    content: @Composable () -> Unit
) {
    if (!enabled) {
        content()
        return
    }
    val context = LocalContext.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    var refreshing by remember { mutableStateOf(false) }
    var shattering by remember { mutableStateOf(false) }
    val state = rememberPullToRefreshState()

    // 下拉刷新与外部自动加载合并为同一"活跃态"，驱动下沉/呼吸条
    val active = refreshing || autoLoading

    var pieces by remember { mutableStateOf<List<ShatterPiece>>(emptyList()) }
    var shatterOffsetDp by remember { mutableStateOf(0f) }
    var shatterT by remember { mutableStateOf(0f) }

    // 先声明（trigger() 需要捕获）
    val offsetAnim = remember { Animatable(0f) }
    var phases by remember { mutableStateOf(INITIAL_PHASES) }

    fun trigger() {
        if (refreshing) return
        refreshing = true
        scope.launch {
            val start = System.currentTimeMillis()
            runCatching { onRefresh() }
            val remain = REFRESH_MIN_MS - (System.currentTimeMillis() - start)
            if (remain > 0) delay(remain)
            // —— 录屏 f_061：碎裂快照 + 振动 + 内容回落，同一时刻开始 ——
            runCatching {
                val snapPhases = phases.toList()
                pieces = buildShatterPieces(snapPhases, density.density, Random(System.nanoTime()))
                shatterOffsetDp = offsetAnim.value
                shatterT = 0f
                vibrateTick(context)
                shattering = true
                refreshing = false
            }
            delay(SHATTER_MS + 60L)
            shattering = false
        }
    }

    // ---- 内容偏移（dp）：下拉跟手 → 刷新停到 HOLD(减速) → 结束回落(spring 上移回弹) ----
    // 跟手位移：直接用 PullToRefreshState 的 distanceFraction（内部已带阻力），
    // 不再额外套 exp 阻尼——双重阻尼会导致严重不跟手。
    val dragDp = state.distanceFraction.coerceIn(0f, 1f) * MAX_PULL_DP

    // 刷新/自动加载刚结束时，PullToRefreshState 的 distanceFraction 会从 1 内部动画回 0，
    // 此期间若允许 snapshotFlow snapTo，会打断 spring 回弹（用户看到"回弹没了"）。
    // 用 wasRefreshing 把这段内部动画屏蔽掉，只让 spring 接管。
    var wasRefreshing by remember { mutableStateOf(false) }
    val dragging = !active && !wasRefreshing && state.distanceFraction > 0.01f

    // 下拉期间把 offsetAnim 实时对齐到 dragDp，保证松手切换到动画时不跳变。
    LaunchedEffect(dragging) {
        if (!dragging) return@LaunchedEffect
        snapshotFlow {
            state.distanceFraction.coerceIn(0f, 1f) * MAX_PULL_DP
        }.collect { dp -> offsetAnim.snapTo(dp) }
    }

    // 松手触发 / 自动加载 → 滑到停留位；刷新结束 → spring 上移回弹归 0
    LaunchedEffect(active) {
        if (active) {
            wasRefreshing = false
            offsetAnim.animateTo(HOLD_DP, tween(HOLD_ANIM_MS, easing = FastOutSlowInEasing))
        } else if (offsetAnim.value > 0.5f) {
            wasRefreshing = true
            offsetAnim.animateTo(0f, spring(dampingRatio = BOUNCE_DAMPING, stiffness = 120f))
            wasRefreshing = false
        } else {
            wasRefreshing = false
        }
    }

    // 下拉时直接用 dragDp（即时跟手），其余时候用 offsetAnim（HOLD 动画 / 回弹）
    val offsetDp = if (dragging) dragDp else offsetAnim.value

    // ---- 相位驱动（参考 t22.draw 的 du += dt 循环），刷新/自动加载期间跑 ----
    LaunchedEffect(active) {
        if (!active) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                val dtMs = (now - last) / 1_000_000f
                last = now
                val step = (dtMs / WAVE_PERIOD_MS).coerceAtMost(0.08f)
                phases = phases.map { p ->
                    var q = p + step
                    if (q > 1f) q -= 1f
                    q
                }
            }
        }
    }

    // ---- 碎裂进度驱动（0→1 线性，缓动在每粒子曲线上） ----
    LaunchedEffect(shattering) {
        if (!shattering) return@LaunchedEffect
        val start = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                shatterT = ((now - start) / 1_000_000f / SHATTER_MS).coerceIn(0f, 1f)
            }
            if (shatterT >= 1f) break
        }
    }

    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = { trigger() },
        state = state,
        modifier = modifier,
        indicator = { }
    ) {
        Box(
            // 内容下沉时露出的顶部区域不再是透明白（窗口底），
            // 而是调用方指定的背景色（「我的」页 = PageGray）。
            modifier = Modifier
                .fillMaxSize()
                .background(backgroundColor)
        ) {
            // 内容跟手下沉 / 停留 / 回落
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { translationY = offsetDp * density.density }
            ) {
                content()
            }

            // 4 根呼吸条：内容下沉到卡片不再挡住条、且留出一点空白后才出现
            // （offsetDp >= BARS_APPEAR_DP），固定在状态栏下方。
            if (active && offsetDp >= BARS_APPEAR_DP) {
                Canvas(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                        .padding(top = 10.dp)
                        .width(GROUP_WIDTH_DP.dp)
                        .height(AREA_HEIGHT_DP.dp)
                ) {
                    drawWaveBars(phases)
                }
            }

            // 碎裂层：完成瞬间的条快照，在原位向外飞散消散（与呼吸条同位置）
            if (shattering && pieces.isNotEmpty()) {
                Canvas(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                        .padding(top = 10.dp)
                        .width(SHATTER_AREA_W_DP.dp)
                        .height(SHATTER_AREA_H_DP.dp)
                ) {
                    drawShatter(pieces, shatterT, density.density)
                }
            }
        }
    }
}

// 4 根黑色呼吸条（对称伸缩）：
// len = maxLen · |1 − 2p|，p∈[0,1]。条从满长收缩到圆点再长回，
// 4 根相位均匀错开 → 连贯的波浪呼吸感。最短保持圆点（直径=条宽），
// 避免缩到 0 时的闪烁。
private fun DrawScope.drawWaveBars(phases: List<Float>) {
    val w = size.width
    val h = size.height
    if (w <= 0f || h <= 0f) return
    val density = w / GROUP_WIDTH_DP
    val barW = BAR_WIDTH_DP * density
    val axisY = h / 2f
    val maxLen = MAX_BAR_LEN_DP * density
    for (i in 0 until WAVE_COUNT) {
        val p = phases[i % phases.size]
        val len = kotlin.math.abs(maxLen * (1f - 2f * p))   // 对称伸缩：满→圆点→满
        val drawLen = len.coerceAtLeast(barW)               // 最短保持圆点，不闪烁
        val x = barW / 2f + i * BAR_SPACING_DP * density
        drawRoundRect(
            color = BAR_COLOR,
            topLeft = Offset(x - barW / 2f, axisY - drawLen / 2f),
            size = Size(barW, drawLen),
            cornerRadius = CornerRadius(barW / 2f, barW / 2f)
        )
    }
}

// 独立可复用的黑色波浪加载动画（与下拉刷新的 4 条呼吸条同款同色）。
// 自驱相位循环，常驻呼吸；用于替换各处的蓝色 CircularProgressIndicator。
@Composable
fun WaveBarsLoading(modifier: Modifier = Modifier) {
    var phases by remember { mutableStateOf(INITIAL_PHASES) }
    LaunchedEffect(Unit) {
        var last = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                val dtMs = (now - last) / 1_000_000f
                last = now
                val step = (dtMs / WAVE_PERIOD_MS).coerceAtMost(0.08f)
                phases = phases.map { p ->
                    var q = p + step
                    if (q > 1f) q -= 1f
                    q
                }
            }
        }
    }
    Canvas(
        modifier = modifier
            .width(GROUP_WIDTH_DP.dp)
            .height(AREA_HEIGHT_DP.dp)
    ) {
        drawWaveBars(phases)
    }
}

// 完成瞬间按当前相位构建细尘粒子（逆向 ShatterAnimationView.ir() 网格 + 录屏像素级尘化校准）：
// 每条竖切 COLS_PER_BAR 列、行高 DUST_CELL_DP；每格以 KEEP_PROB 保留（其余形成蛀洞）；
// 保留的格子若够大再以 SPLIT_PROB 竖半切一刀（→ ≈0.6dp 微尘）。
// 目标量级：4 条 × ~33 行 × 8 列 × 0.88 ≈ 930 粒（竖半切后再增，最终约 1200 粒）。
private fun buildShatterPieces(phases: List<Float>, pxPerDp: Float, rnd: Random): List<ShatterPiece> {
    val groupW = GROUP_WIDTH_DP * pxPerDp
    val groupH = AREA_HEIGHT_DP * pxPerDp
    val barW = BAR_WIDTH_DP * pxPerDp
    val cellH = DUST_CELL_DP * pxPerDp
    val axisY = groupH / 2f
    val maxLen = MAX_BAR_LEN_DP * pxPerDp
    val minPx = MIN_PIECE_DP * pxPerDp
    val out = ArrayList<ShatterPiece>(440)
    if (groupW <= 0f || groupH <= 0f || barW <= 0f || cellH <= 0f) return out
    if (phases.isEmpty() || COLS_PER_BAR <= 0) return out
    val colW = barW / COLS_PER_BAR
    if (colW <= 0f) return out
    for (i in 0 until WAVE_COUNT) {
        val p = phases[i % phases.size]
        // 与 drawWaveBars 一致：对称伸缩长度，最短为圆点（不跳过，否则碎裂时空一根）
        val len = kotlin.math.abs(maxLen * (1f - 2f * p)).coerceAtLeast(barW)
        val barLeft = barW / 2f + i * BAR_SPACING_DP * pxPerDp - barW / 2f
        val top = axisY - len / 2f
        val bottom = axisY + len / 2f
        var y = top
        var rowGuard = 0
        while (y < bottom - 0.5f && rowGuard++ < 512) {
            val h = minOf(cellH, bottom - y)
            if (h <= 0f) break
            for (c in 0 until COLS_PER_BAR) {
                // 蛀洞：按概率整格丢弃（录屏 f_064 的麻点感）
                if (rnd.nextFloat() >= KEEP_PROB) continue
                val x = barLeft + c * colW
                // 竖半切需要「列宽/格高」都 ≥ 2·minPx，否则 coerceIn 会出现空区间
                if (colW >= 2f * minPx && h >= 2f * minPx && rnd.nextFloat() < SPLIT_PROB) {
                    val sw = (colW * 0.5f + rnd.nextFloat() * colW * 0.25f)
                        .coerceIn(minPx, colW - minPx)
                    addPiece(out, x, y, sw, h, groupW, groupH, rnd)
                    addPiece(out, x + sw, y, colW - sw, h, groupW, groupH, rnd)
                } else {
                    addPiece(out, x, y, colW, h, groupW, groupH, rnd)
                }
            }
            y += h
        }
    }
    return out
}

// 单个粒子初速/旋转/延迟（逆向 ShatterAnimationView.mp() 的字段赋值）
private fun addPiece(
    out: MutableList<ShatterPiece>,
    x: Float, y: Float, w: Float, h: Float,
    groupW: Float, groupH: Float, rnd: Random
) {
    if (w <= 0f || h <= 0f) return
    // 单位离心坐标（相对条组中心，同 mp() 的 (cx/bmpW − 0.5)）
    val cx = (x + w / 2f - groupW / 2f) / groupW
    val cy = (y + h / 2f - groupH / 2f) / groupH
    val dist = sqrt(cx * cx + cy * cy)
    out += ShatterPiece(
        x = x, y = y, w = w, h = h,
        vx = cx * VX_K + (rnd.nextFloat() - 0.5f) * VX_JITTER,
        // 蜜蜂 mp(): mg = c2*VYK − DOWNBIAS*(BASE + rand*RAND)；其 DOWNBIAS 为负值，
        // 故 −DOWNBIAS*(...) 实为正向（向下）叠加。这里 VY_DOWN_BIAS 取正的幅值，直接相加 → 整体微向下。
        vy = cy * VY_K + VY_DOWN_BIAS * (0.5f + rnd.nextFloat() * 0.5f),
        grav = 0.6f + rnd.nextFloat() * 0.8f,
        rot = (rnd.nextFloat() - 0.5f) * ROT_SPAN,
        minScale = MIN_SCALE_MIN + rnd.nextFloat() * MIN_SCALE_RAND,
        delay = (dist * DELAY_DIST + rnd.nextFloat() * DELAY_RND).coerceAtMost(0.35f),
        driftX = (rnd.nextFloat() * 2f - 1f) * DRIFT_K
    )
}

// 碎片绘制（逆向 ShatterAnimationView.onDraw()）：
// lp = (t − se)/(1 − se)，未启动原位静止；飞散 = 初速×(1−e^(−K·lp)) + 外扩·lp² + 漂移·lp² + 重力·lp²，
// 角度线性、缩放线性、alpha 后半程二次淡出。实心黑条 → 直接画矩形（与
// drawBitmap(Rect,RectF) 逐像素等价）。外扩/漂移集中在 lp² 后段 → 快消失时才炸散。
private fun DrawScope.drawShatter(pieces: List<ShatterPiece>, t: Float, pxPerDp: Float) {
    if (t <= 0f || pxPerDp <= 0f || size.width <= 0f || size.height <= 0f) return
    val tinyPx = TINY_PX_DP * pxPerDp
    // 条组仅居中占 39dp，而 Canvas 宽 120dp → 整体右移居中，给水平散开留空间
    val ox = (SHATTER_AREA_W_DP - GROUP_WIDTH_DP) / 2f * pxPerDp
    for (pc in pieces) {
        val denom = 1f - pc.delay
        if (denom <= 0.01f) continue
        val lp = ((t - pc.delay) / denom).coerceIn(0f, 1f)
        if (lp <= 0f) {
            // 尚未启动：原位（同 onDraw 的静态分支，alpha=255）
            drawRect(BAR_COLOR, Offset(pc.x + ox, pc.y), Size(pc.w, pc.h))
            continue
        }
        if (lp >= 1f) continue
        val move = 1f - exp(-DECAY_K * lp)
        // 外扩 / 漂移集中在后段（lp²）：前半程保持条形、后半程（快消失时）才炸开散落
        val spread = SPREAD_K * lp * lp
        val drift = pc.driftX * lp * lp
        val dx = (pc.vx * (move + spread) + drift) * pxPerDp
        val dy = (pc.vy * move + pc.grav * GRAV_K * lp * lp) * pxPerDp
        val angle = pc.rot * lp
        val scale = 1f - (1f - pc.minScale) * lp
        val alpha = if (lp < 0.5f) 1f else {
            val a = 1f - (lp - 0.5f) * 2f
            a * a
        }
        if (alpha <= 0.01f) continue
        // 微尘快速路径：<1.6dp 的颗粒旋转/缩放视觉上不可辨，直接平移绘制，
        // 省掉每帧数百次矩阵栈（4 条 × 8 列 × 33 行 ≈ 1200 粒）
        if (pc.w <= tinyPx && pc.h <= tinyPx) {
            drawRect(
                BAR_COLOR.copy(alpha = alpha),
                Offset(pc.x + ox + dx, pc.y + dy),
                Size(pc.w, pc.h)
            )
            continue
        }
        val cx = pc.x + pc.w / 2f
        val cy = pc.y + pc.h / 2f
        withTransform({
            translate(ox + dx, dy)
            rotate(angle, pivot = Offset(cx, cy))
            scale(scale, scale, pivot = Offset(cx, cy))
        }) {
            drawRect(BAR_COLOR.copy(alpha = alpha), Offset(pc.x, pc.y), Size(pc.w, pc.h))
        }
    }
}

private fun vibrateTick(context: Context) {
    runCatching {
        val vib = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vib?.vibrate(VibrationEffect.createOneShot(40, VibrationEffect.DEFAULT_AMPLITUDE))
        } else {
            @Suppress("DEPRECATION")
            vib?.vibrate(40)
        }
    }
}
