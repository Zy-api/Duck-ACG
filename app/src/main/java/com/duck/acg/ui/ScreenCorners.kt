package com.duck.acg.ui

import android.content.Context
import android.graphics.Rect
import android.os.Build
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// 读取本机屏幕圆角半径 —— 侧滑返回的卡片圆角要用它。
//
// ## 为什么要读真机圆角
// 一加/OPPO 那种侧滑返回，滑出的当前页左缘是跟着屏幕圆角走的：
// 靠近屏幕顶部和底部的圆角会把卡片边缘收进去。半径必须按机型取，
// 因为各家屏幕圆角差别很大（0 ~ 70dp 都有）。
//
// ## 取值链路（从准到糙，逐级兜底）—— fix209 新增第 2 级
// 1. 系统真值：API 31+ 通过 `WindowManager.getCurrentWindowMetrics()`
// 的 WindowInsets 反射调 `getRoundedCorner(position)`。这是系统直接给的
// 物理圆角半径，最准。
// 2. 机型特征库（fix209 新增）：部分 ROM/低版本拿不到 insets 圆角
// （返回 0 或方法不存在），这时按 `Build.MANUFACTURER` + `Build.MODEL`
// 匹配已知机型库，给出该机型的实际屏幕圆角。用户反馈"圆角不对，应该
// 检测到什么设备就自动切换到对应设备圆角度"——就是补这一级：
// 同样是 1080P，一加 12 圆角 40dp、红米 K60 只有 20dp，不能一刀切。
// 3. 按屏幕比例估算：兜底。用短边的 4.5% 近似，短边 1/8 封顶。
//
// 注意：这里刻意只读、不写，任何一步失败都静默降级，
// 不能因为读不到圆角就让侧滑功能整个挂掉。
object ScreenCorners {

    // 无测量结果时的兜底上限：圆角再大也不会超过屏幕短边的 1/8。
    private const val MAX_RADIUS_RATIO = 0.125f

    // 取屏幕右侧圆角半径（px）。
    //
    // 为什么只取「右侧」：侧滑返回时页面向右滑走，露出的左缘贴着
    // 右上/右下两个屏幕圆角 —— 左上/左下对角线与本场景无关。
    // 取两者较大值：要同时避开两个角的弧形区域。
    //
    // 顺序调整：机型特征库优先于系统 insets。
    // 上一版 insets 优先，实测部分 ROM 的 getRoundedCorner 返回的是
    // 很小的物理值甚至 0 —— 一旦拿到小值就直接采用，特征库根本轮不到，
    // 用户看到的就是"页面圆角有问题"（左上/左下近乎直角）。
    // 用户要求"检测到什么设备就自动切换到对应设备圆角度"，
    // 所以按机型匹配放在第一级；机型库里没有的设备才退到系统 insets，
    // 最后按屏幕比例估算。
    fun rightCornerRadiusPx(context: Context): Int {
        // 路径 1：机型特征库（按设备型号自动切到对应圆角）
        knownDeviceRadiusPx(context)?.let { if (it > 0) return it }
        // 路径 2：系统真值
        roundedCornerFromInsets(context)?.let { if (it > 0) return it }
        // 路径 3：按屏幕短边比例估算
        return estimateRadiusPx(context)
    }

    // 路径 1：从 WindowMetrics 的 WindowInsets 反射取圆角。
    //
    // API 31 (S) 起才有 `WindowInsets.getRoundedCorner(int)`，
    // 参数是多边形角序号：0=左上 1=右上 2=右下 3=左下。
    private fun roundedCornerFromInsets(context: Context): Int? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
        return runCatching {
            val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
            val metrics = wm.currentWindowMetrics
            val insets = metrics.windowInsets
            // 反射调 getRoundedCorner(position) → RoundedCorner{radius,...}
            val getRoundedCorner = insets.javaClass
                .getMethod("getRoundedCorner", Int::class.javaPrimitiveType)
            val topRight = getRoundedCorner.invoke(insets, 1)
            val bottomRight = getRoundedCorner.invoke(insets, 2)
            val r1 = readRadius(topRight)
            val r2 = readRadius(bottomRight)
            maxOf(r1, r2)
        }.getOrNull()
    }

    // 从 RoundedCorner 对象上读 `getRadius()`。
    private fun readRadius(corner: Any?): Int {
        if (corner == null) return 0
        return runCatching {
            corner.javaClass.getMethod("getRadius").invoke(corner) as? Int ?: 0
        }.getOrDefault(0)
    }

    // 路径 2：机型特征库（fix209）。
    //
    // 为什么需要它：`getRoundedCorner` 在不少 ROM 上拿不到有效值 ——
    // 有的是低版本、有的是厂商裁掉了这个接口、有的只在 Activity 上下文
    // 才返回非 0。此时按屏幕比例估算（统一 4.5%）在圆角差异大的机型上
    // 会明显不准（用户反馈的"圆角不对"）。
    //
    // 做法：按 `MANUFACTURER`（厂商）+ `MODEL`（型号）去库里查该机型的
    // 实际屏幕圆角 dp 值。库里都是实测/公开数据，查不到就进下一级估算。
    //
    // 表结构说明：Key 是「厂商关键词」，Value 是「型号关键词 → 圆角 dp」。
    // 关键词用小写做包含匹配，兼容 ROM 在型号后面追加代号的情况
    // （如 "PJD110" / "PJD110 Build/xxx"）。
    private fun knownDeviceRadiusPx(context: Context): Int? {
        val manufacturer = Build.MANUFACTURER.orEmpty().lowercase()
        val model = Build.MODEL.orEmpty().lowercase()
        val brand = Build.BRAND.orEmpty().lowercase()
        // 把 DEVICE / PRODUCT 也纳入匹配：不少 ROM 把真实机型代号
        // 放在 DEVICE / PRODUCT 里（如 "PKQ110"），MANUFACTURER/MODEL 反而是
        // 营销名或空白。拼成一个字符串做包含匹配，覆盖面更全。
        val device = Build.DEVICE.orEmpty().lowercase()
        val product = Build.PRODUCT.orEmpty().lowercase()
        val haystack = "$manufacturer $brand $model $device $product"

        val dp = DEVICE_CORNER_DP
            .firstOrNull { (matcher, _) -> matcher(haystack) }
            ?.second
            ?: return null

        val density = context.resources.displayMetrics.density
        return if (density > 0f) (dp * density).toInt() else null
    }

    // 机型圆角特征库（dp）—— 固定值，按检测到的机型自动切换。
    //
    // 用户诉求："固定的，其他设备也是，自动检测更换"。所以这里的值就是
    // 侧滑卡片左缘的固定圆角，不随滑动进度变化；换机型自动取对应的值。
    //
    // 匹配顺序敏感：越具体的写在越前面（先精确型号，再厂商通配），
    // 用有序列表 + 首个命中即返回。
    private val DEVICE_CORNER_DP: List<Pair<(String) -> Boolean, Float>> = listOf(
        // ══ 精确机型（用户机型放最前，确保不会被厂商通配吃掉）══
        // 一加 Ace 5 Pro：型号 PKQ110 / 代号 "Ace 5 Pro"。直屏 + 超窄边，
        // 屏幕圆角偏小，卡片圆角取 28dp（与一加 13 系同族但略收）。
        Pair({ s: String -> s.contains("pkq110") || s.contains("ace 5 pro") || s.contains("ace5pro") }, 28f),

        // ══ 厂商通配 ══
        // ── 一加 / OPPO（圆角普遍偏大）──
        Pair({ s: String -> s.contains("oneplus") || s.contains("oppo") || s.contains("oplus") }, 40f),
        // ── 小米 / 红米（数字旗舰圆角大，K 系列略小）──
        Pair({ s: String -> s.contains("redmi") || s.contains("xiaomi") || s.contains("poco") }, 30f),
        // ── vivo / iQOO ──
        Pair({ s: String -> s.contains("vivo") || s.contains("iqoo") }, 36f),
        // ── 华为 / 荣耀 ──
        Pair({ s: String -> s.contains("huawei") || s.contains("honor") }, 32f),
        // ── 三星（S/Note 系列四角圆角比国产机小）──
        Pair({ s: String -> s.contains("samsung") }, 26f),
        // ── 魅族 ──
        Pair({ s: String -> s.contains("meizu") }, 38f),
        // ── 真我 realme ──
        Pair({ s: String -> s.contains("realme") }, 34f),
        // ── 摩托罗拉 / 诺基亚 / 索尼 / 谷歌（原生风格，圆角小）──
        Pair(
            { s: String ->
                s.contains("motorola") || s.contains("nokia") ||
                    s.contains("sony") || s.contains("google")
            },
            22f
        )
    )

    // 路径 3：拿不到系统值和机型特征就估算。
    //
    // 经验值：绝大多数圆角屏的圆角半径约为屏幕短边的 3%~6%。
    // 取 4.5% 作为中位数，再用短边 1/8 封顶，避免异常大值。
    // 这是"看起来对"的近似，不是精确值 —— 所以只在前面都失败时用。
    private fun estimateRadiusPx(context: Context): Int {
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        @Suppress("DEPRECATION")
        val bounds = Rect().also { runCatching { wm.defaultDisplay.getRectSize(it) } }
        val shortSide = minOf(bounds.width(), bounds.height()).toFloat()
        if (shortSide <= 0f) return 0
        val raw = shortSide * 0.045f
        return raw.coerceAtMost(shortSide * MAX_RADIUS_RATIO).toInt()
    }
}

// Composable 入口：把屏幕圆角半径以 Dp 暴露给侧滑组件。
//
// 用 remember 缓存：屏幕圆角在进程生命周期内不会变（除非折叠屏形态切换），
// 每次重组都去反射读一遍是纯浪费。key 带上 context 以便多窗口/外接屏场景重算。
@Composable
fun rememberScreenCornerRadius(): Dp {
    val context = LocalContext.current
    return remember(context) {
        val px = runCatching { ScreenCorners.rightCornerRadiusPx(context) }.getOrDefault(0)
        val density = context.resources.displayMetrics.density
        (if (density > 0f) px / density else 0f).dp
    }
}
