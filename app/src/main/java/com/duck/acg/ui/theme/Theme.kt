package com.duck.acg.ui.theme

import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.duck.acg.R
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import com.duck.acg.data.FONT_LARGE
import com.duck.acg.data.FONT_SMALL
import com.duck.acg.data.ACCENT_BLACK
import com.duck.acg.data.ACCENT_BLUE
import com.duck.acg.data.accentColorOf
import com.duck.acg.data.NAV_STYLE_DEFAULT
import com.duck.acg.data.navStyleOf
import com.duck.acg.data.THEME_DEFAULT
import com.duck.acg.data.THEME_IOS
import com.duck.acg.data.THEME_MATERIAL3
import com.duck.acg.data.THEME_MIUIX
import com.duck.acg.data.themeStyleOf
import com.materialkolor.PaletteStyle
import com.materialkolor.rememberDynamicColorScheme

val LocalFontScale = staticCompositionLocalOf { 1f }

// iOS 字体族：Inter（SF Pro 的开源等效替代）。
//
// iOS 用的是 Apple 的 SF Pro，属专有字体、不能打包进 APK；
// Inter 与 SF Pro 观感高度接近（中性无衬线、字怀开放、几何感强），
// 且是 SIL OFL 协议可免费商用。这里只内置 latin 子集，
// 中文会自动回落到系统字体（苹方/思源），中英混排观感自然。
val IosFontFamily = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
)

val LocalBackActionColor = staticCompositionLocalOf { LightBackAction }

val LocalThemeStyle = staticCompositionLocalOf { THEME_DEFAULT }

// 弹窗模糊效果开关（偏好设置 → 模糊）。
// true  → IosDialog 走原来的玻璃模糊采样（默认）。
// false → 弹窗背景纯白、不做任何模糊。
val LocalDialogBlur = staticCompositionLocalOf { true }

// 弹窗样式（偏好设置 → 弹窗设置）。
// DIALOG_STYLE_DEFAULT → 白卡 + 阴影（无模糊）；DIALOG_STYLE_BLUR → 高斯模糊玻璃。
// 注意：只有 style 选「高斯模糊」且上面的模糊开关打开时，才真正做模糊。
val LocalDialogStyle = staticCompositionLocalOf { "default" }

// 按钮颜色强调色（偏好设置 → 按钮颜色）。
// ACCENT_BLACK → 深黑 #1C1C1E（设置页左侧图标、弹窗选中态都变黑）；
// ACCENT_BLUE  → 跟随当前主题的 primary（恢复蓝色）。
val LocalAccentColor = staticCompositionLocalOf { Color(0xFF1C1C1E) }

// 导航栏样式（软件设置 → 导航设置）。
// NAV_STYLE_DEFAULT  → 默认：白色卡片底栏，不悬浮、不显示「首页/下载/资源/我的」文字；
// NAV_STYLE_FLOATING → 悬浮底栏：胶囊玻璃样式，悬浮在内容之上，带文字标签。
val LocalNavStyle = staticCompositionLocalOf { NAV_STYLE_DEFAULT }

private val DefaultScheme = lightColorScheme(
    primary = LightPrimary,
    onPrimary = LightOnPrimary,
    primaryContainer = LightPrimaryContainer,
    onPrimaryContainer = LightOnPrimaryContainer,
    secondary = LightSecondary,
    onSecondary = LightOnSecondary,
    secondaryContainer = LightSecondaryContainer,
    onSecondaryContainer = LightOnSecondaryContainer,
    tertiary = LightTertiary,
    onTertiary = LightOnTertiary,
    tertiaryContainer = LightTertiaryContainer,
    onTertiaryContainer = LightOnTertiaryContainer,
    surface = LightSurface,
    surfaceContainerLowest = LightSurface,
    surfaceContainerLow = LightSurfaceContainerLow,
    surfaceContainer = LightSurfaceContainer,
    surfaceContainerHigh = LightSurfaceContainerHigh,
    surfaceContainerHighest = LightSurfaceContainerHighest,
    onSurface = LightOnSurface,
    onSurfaceVariant = LightOnSurfaceVariant,
    outline = LightOutline,
    outlineVariant = LightOutlineVariant,
    inverseSurface = LightInverseSurface,
    inverseOnSurface = LightInverseOnSurface,
    inversePrimary = LightInversePrimary,
    error = LightError,
    onError = LightOnError,
    errorContainer = LightErrorContainer,
    onErrorContainer = LightOnErrorContainer
)

private val MiuixPrimary = Color(0xFF0D84FF)
private val MiuixOnPrimary = Color(0xFFFFFFFF)
private val MiuixPrimaryContainer = Color(0xFFD4E7FF)
private val MiuixOnPrimaryContainer = Color(0xFF001D3D)

private val MiuixScheme = lightColorScheme(
    primary = MiuixPrimary,
    onPrimary = MiuixOnPrimary,
    primaryContainer = MiuixPrimaryContainer,
    onPrimaryContainer = MiuixOnPrimaryContainer,
    secondary = Color(0xFF8A9199),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFF2F4F7),
    onSecondaryContainer = Color(0xFF0D84FF),
    tertiary = Color(0xFF1DB39A),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFC8F4EB),
    onTertiaryContainer = Color(0xFF04332C),
    surface = Color(0xFFFFFFFF),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF7F8FA),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFF2F3F5),
    surfaceContainerHighest = Color(0xFFEBEDF0),
    onSurface = Color(0xFF1A1A1A),
    onSurfaceVariant = Color(0xFF6E7380),
    outline = Color(0xFFB4B8BF),
    outlineVariant = Color(0xFFD8DBE0),
    inverseSurface = Color(0xFF2C3036),
    inverseOnSurface = Color(0xFFF3F4F6),
    inversePrimary = Color(0xFF9CCBFF),
    error = LightError,
    onError = LightOnError,
    errorContainer = LightErrorContainer,
    onErrorContainer = LightOnErrorContainer
)

private val DefaultShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(10.dp),
    large = RoundedCornerShape(12.dp),
    extraLarge = RoundedCornerShape(12.dp)
)

// Material 3 官方 shape scale 令牌（4/8/12/16/28dp），见 m3.material.io/styles/shape
private val MaterialShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

private val MiuixShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(16.dp)
)

// iOS 主题：大圆角、胶囊按钮。
// 底部等完整圆角仍由 Components.kt 中的 GlassSurface / 玻璃组件按需直接指定（50% 圆角胶囊），
// 这里只定义 Material 组件默认 shape scale。
private val IosScheme = lightColorScheme(
    primary = IosPrimary,
    onPrimary = IosOnPrimary,
    primaryContainer = IosPrimaryContainer,
    onPrimaryContainer = IosOnPrimaryContainer,
    secondary = IosSecondary,
    onSecondary = IosOnSecondary,
    secondaryContainer = IosSecondaryContainer,
    onSecondaryContainer = IosOnSecondaryContainer,
    tertiary = IosTertiary,
    onTertiary = IosOnTertiary,
    tertiaryContainer = IosTertiaryContainer,
    onTertiaryContainer = IosOnTertiaryContainer,
    surface = IosSurface,
    surfaceContainerLowest = IosSurfaceContainerLowest,
    surfaceContainerLow = IosSurfaceContainerLow,
    surfaceContainer = IosSurfaceContainer,
    surfaceContainerHigh = IosSurfaceContainerHigh,
    surfaceContainerHighest = IosSurfaceContainerHighest,
    onSurface = IosOnSurface,
    onSurfaceVariant = IosOnSurfaceVariant,
    outline = IosOutline,
    outlineVariant = IosOutlineVariant,
    inverseSurface = IosInverseSurface,
    inverseOnSurface = IosInverseOnSurface,
    inversePrimary = IosInversePrimary,
    error = IosError,
    onError = IosOnError,
    errorContainer = IosErrorContainer,
    onErrorContainer = IosOnErrorContainer
)

private val IosShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

private fun TextStyle.scaled(scale: Float): TextStyle = copy(
    fontSize = if (fontSize.isSpecified) fontSize * scale else fontSize,
    lineHeight = if (lineHeight.isSpecified) lineHeight * scale else lineHeight
)

private fun TextStyle.play(weight: FontWeight, size: Float, line: Float, tracking: Float = 0f): TextStyle = copy(
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = line.sp,
    letterSpacing = tracking.sp
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private fun appTypography(scale: Float, style: String): Typography {
    val base = Typography()
    return when (style) {
        THEME_MATERIAL3 -> Typography(
            displayLarge = base.displayLarge.play(FontWeight.Normal, 57f, 64f, -0.25f).scaled(scale),
            displayMedium = base.displayMedium.play(FontWeight.Normal, 45f, 52f).scaled(scale),
            displaySmall = base.displaySmall.play(FontWeight.Normal, 36f, 44f).scaled(scale),
            headlineLarge = base.headlineLarge.play(FontWeight.Normal, 32f, 40f).scaled(scale),
            headlineMedium = base.headlineMedium.play(FontWeight.Normal, 28f, 36f).scaled(scale),
            headlineSmall = base.headlineSmall.play(FontWeight.Medium, 24f, 32f).scaled(scale),
            titleLarge = base.titleLarge.play(FontWeight.Medium, 22f, 28f).scaled(scale),
            titleMedium = base.titleMedium.play(FontWeight.Medium, 16f, 24f, 0.15f).scaled(scale),
            titleSmall = base.titleSmall.play(FontWeight.Medium, 14f, 20f, 0.1f).scaled(scale),
            bodyLarge = base.bodyLarge.play(FontWeight.Normal, 16f, 24f, 0.15f).scaled(scale),
            bodyMedium = base.bodyMedium.play(FontWeight.Normal, 14f, 20f, 0.25f).scaled(scale),
            bodySmall = base.bodySmall.play(FontWeight.Normal, 12f, 16f, 0.4f).scaled(scale),
            labelLarge = base.labelLarge.play(FontWeight.Medium, 14f, 20f, 0.1f).scaled(scale),
            labelMedium = base.labelMedium.play(FontWeight.Medium, 12f, 16f, 0.5f).scaled(scale),
            labelSmall = base.labelSmall.play(FontWeight.Medium, 11f, 16f, 0.5f).scaled(scale)
        )
        // iOS 字规格：导航栏/按钮 17、正文 15、次级说明 13。
        // 字体族统一为 Inter（SF Pro 的开源等效替代，见 IosFontFamily 说明）。
        // 每项都显式指定 fontFamily，保证不被 Material3 默认字体族覆盖。
        THEME_IOS -> Typography(
            displayLarge = base.displayLarge.copy(fontFamily = IosFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 34.sp).scaled(scale),
            displayMedium = base.displayMedium.copy(fontFamily = IosFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 28.sp).scaled(scale),
            displaySmall = base.displaySmall.copy(fontFamily = IosFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 24.sp).scaled(scale),
            headlineLarge = base.headlineLarge.copy(fontFamily = IosFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 22.sp).scaled(scale),
            headlineMedium = base.headlineMedium.copy(fontFamily = IosFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 20.sp).scaled(scale),
            headlineSmall = base.headlineSmall.copy(fontFamily = IosFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 18.sp).scaled(scale),
            titleLarge = base.titleLarge.copy(fontFamily = IosFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 22.sp).scaled(scale),
            titleMedium = base.titleMedium.copy(fontFamily = IosFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 22.sp).scaled(scale),
            titleSmall = base.titleSmall.copy(fontFamily = IosFontFamily, fontWeight = FontWeight.SemiBold).scaled(scale),
            bodyLarge = base.bodyLarge.copy(fontFamily = IosFontFamily, fontSize = 17.sp).scaled(scale),
            bodyMedium = base.bodyMedium.copy(fontFamily = IosFontFamily, fontSize = 15.sp).scaled(scale),
            bodySmall = base.bodySmall.copy(fontFamily = IosFontFamily, fontSize = 13.sp).scaled(scale),
            labelLarge = base.labelLarge.copy(fontFamily = IosFontFamily, fontWeight = FontWeight.Medium, fontSize = 17.sp).scaled(scale),
            labelMedium = base.labelMedium.copy(fontFamily = IosFontFamily, fontWeight = FontWeight.Medium, fontSize = 15.sp).scaled(scale),
            labelSmall = base.labelSmall.copy(fontFamily = IosFontFamily, fontWeight = FontWeight.Medium, fontSize = 13.sp).scaled(scale)
        )
        else -> Typography(
            displayLarge = base.displayLarge.scaled(scale),
            displayMedium = base.displayMedium.scaled(scale),
            displaySmall = base.displaySmall.scaled(scale),
            headlineLarge = base.headlineLarge.scaled(scale),
            headlineMedium = base.headlineMedium.scaled(scale),
            headlineSmall = base.headlineSmall.copy(fontWeight = FontWeight.Medium).scaled(scale),
            titleLarge = base.titleLarge.copy(fontWeight = FontWeight.Medium, fontSize = 17.sp).scaled(scale),
            titleMedium = base.titleMedium.copy(fontWeight = FontWeight.Medium).scaled(scale),
            titleSmall = base.titleSmall.copy(fontWeight = FontWeight.Medium).scaled(scale),
            bodyLarge = base.bodyLarge.scaled(scale),
            bodyMedium = base.bodyMedium.scaled(scale),
            bodySmall = base.bodySmall.scaled(scale),
            labelLarge = base.labelLarge.copy(fontWeight = FontWeight.Medium).scaled(scale),
            labelMedium = base.labelMedium.scaled(scale),
            labelSmall = base.labelSmall.scaled(scale)
        )
    }
}

private fun fontScale(fontSize: String): Float = when (fontSize) {
    FONT_SMALL -> 0.92f
    FONT_LARGE -> 1.08f
    else -> 1f
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ResourceHubTheme(
    themeStyle: String = "default",
    fontSize: String = "standard",
    dialogBlur: Boolean = true,
    dialogStyle: String = "default",
    accentColor: String = ACCENT_BLACK,
    // 导航栏样式：默认（白色卡片、不悬浮、不显示文字）/ 悬浮底栏。
    navStyle: String = NAV_STYLE_DEFAULT,
    content: @Composable () -> Unit
) {
    val scale = fontScale(fontSize)
    val materialScheme = rememberDynamicColorScheme(
        seedColor = Color(0xFF0B57D0),
        isDark = false,
        style = PaletteStyle.TonalSpot
    )
    val style = themeStyleOf(themeStyle)
    val colorScheme = when (style) {
        THEME_MATERIAL3 -> materialScheme
        THEME_MIUIX -> MiuixScheme
        THEME_IOS -> IosScheme
        else -> DefaultScheme
    }.let {
        // 正文（AppText 默认色 = onSurface）统一为 #222222，四个主题一致。
        // 只覆盖正文色；次级说明文字（onSurfaceVariant）、标题强调色等保持各自主题原样。
        it.copy(onSurface = Color(0xFF222222))
    }
    val shapes = when (style) {
        THEME_MATERIAL3 -> MaterialShapes
        THEME_MIUIX -> MiuixShapes
        THEME_IOS -> IosShapes
        else -> DefaultShapes
    }
    val backAction = when (style) {
        THEME_MATERIAL3 -> materialScheme.primary
        THEME_MIUIX -> MiuixPrimary
        THEME_IOS -> IosBackAction
        else -> LightBackAction
    }
    // 按钮颜色：黑 = #1C1C1E；蓝 = 跟随当前主题 primary。
    val accent = if (accentColorOf(accentColor) == ACCENT_BLACK) Color(0xFF1C1C1E) else colorScheme.primary
    MaterialExpressiveTheme(
        colorScheme = colorScheme,
        motionScheme = if (style == THEME_MATERIAL3) MotionScheme.expressive() else MotionScheme.standard(),
        shapes = shapes,
        typography = appTypography(scale, style),
        content = {
            CompositionLocalProvider(
                LocalFontScale provides scale,
                LocalBackActionColor provides backAction,
                LocalThemeStyle provides style,
                // 弹窗模糊开关，供 IosDialog 读取
                LocalDialogBlur provides dialogBlur,
                // 弹窗样式（默认白卡 / 高斯模糊）
                LocalDialogStyle provides dialogStyle,
                // 按钮颜色强调色（设置页图标 + 弹窗选中态）
                LocalAccentColor provides accent,
                // 导航栏样式（默认白色卡片 / 悬浮底栏）
                LocalNavStyle provides navStyleOf(navStyle),
                // 全局关闭过度滚动（overscroll）的拉伸/发光效果：
                // Android 12+ 默认会把列表、Pager 拖到边缘时的画面做弹性拉伸，
                // 任何页面都会变形。置空后所有滚动容器只滚动、不拉伸。
                LocalOverscrollFactory provides null,
                content = content
            )
        }
    )
}

val EmphasizedWeight = FontWeight.Medium
