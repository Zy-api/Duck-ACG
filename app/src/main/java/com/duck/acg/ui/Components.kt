package com.duck.acg.ui

import android.os.Build

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import kotlin.math.roundToInt
import kotlin.math.abs
import kotlin.math.sign
import kotlin.math.sqrt
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Theaters
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Surface
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
// ---- LiquidGlass Backdrop（SukiSU-Ultra / Kyant0 同源）----
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.BackdropEffectScope
import top.yukonga.miuix.kmp.blur.blur
import top.yukonga.miuix.kmp.blur.colorControls
import top.yukonga.miuix.kmp.blur.drawBackdrop
import top.yukonga.miuix.kmp.blur.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.blur.runtimeShaderEffect
import top.yukonga.miuix.kmp.blur.highlight.BloomStroke
import top.yukonga.miuix.kmp.blur.highlight.Highlight
import top.yukonga.miuix.kmp.blur.highlight.LightPosition
import top.yukonga.miuix.kmp.blur.highlight.LightSource
import androidx.compose.runtime.State
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.runtime.Stable
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.util.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import com.duck.acg.R
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.VectorConverter
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.runtime.staticCompositionLocalOf
import com.duck.acg.data.THEME_IOS
import com.duck.acg.data.THEME_MATERIAL3
import com.duck.acg.data.THEME_MIUIX
import com.duck.acg.ui.theme.IosBackAction
import com.duck.acg.ui.theme.IosFontFamily
import com.duck.acg.ui.theme.IosPrimary
import com.duck.acg.ui.theme.LocalBackActionColor
import com.duck.acg.ui.theme.LocalFontScale
import com.duck.acg.data.DIALOG_STYLE_BLUR
import com.duck.acg.ui.theme.LocalDialogBlur
import com.duck.acg.ui.theme.LocalDialogStyle
// 导航栏样式（默认白色卡片 / 悬浮底栏）
import com.duck.acg.data.NAV_STYLE_DEFAULT
import com.duck.acg.ui.theme.LocalNavStyle
import com.duck.acg.ui.theme.LocalThemeStyle

val ScreenCorner = 12.dp
val CardCorner = 10.dp
val ChipCorner = 8.dp
val FieldCorner = 14.dp
val ImageCorner = 8.dp
val ButtonCorner = 10.dp

// 验证码输入框 + 验证码按钮共用的高度常量（= M3 单行 OutlinedTextField 的边框可见高度）。
//
// 实测依据（对用户截图逐像素测量，2.75px/dp）：
// - App 内所有单行 OutlinedTextField 的边框可见高度 = 71.0px ≈ 56dp（邮箱/验证码/密码三框一致）
// - 带浮动 label 的 M3 OutlinedTextField，布局盒比边框高约 8dp（顶部 label 预留区）
// 所以布局盒高度（≈64dp）≠ 边框高度（≈56dp）
//
// 因此：
// - 输入框不做任何高度硬约束（否则 label 被挤出、边框被压矮，反而显得按钮更高 —— 3.2.11 的坑）
// - 按钮高度固定为 56dp，并用 Alignment.Bottom 让按钮底边与输入框边框底边对齐，
// 于是按钮顶边恰好落在输入框边框顶边 → 视觉上严丝合缝、不会超出。
// 输入框改小：M3 OutlinedTextField 默认 56dp 太高，统一降到 48dp 标准尺寸
val OtpFieldHeight = 48.dp
val FabCorner = 16.dp

@Composable
fun appButtonShape(): Shape = when (LocalThemeStyle.current) {
    THEME_MATERIAL3 -> RoundedCornerShape(50)
    THEME_MIUIX -> RoundedCornerShape(16.dp)
    THEME_IOS -> RoundedCornerShape(50)
    else -> RoundedCornerShape(ButtonCorner)
}

@Composable
fun appDialogShape(): Shape = when (LocalThemeStyle.current) {
    THEME_MATERIAL3 -> MaterialTheme.shapes.extraLarge
    THEME_MIUIX -> RoundedCornerShape(16.dp)
    THEME_IOS -> RoundedCornerShape(28.dp)
    else -> RoundedCornerShape(12.dp)
}

@Composable
fun appFieldShape(): Shape = RoundedCornerShape(5.dp) // 所有输入框圆角统一为 5dp，与「推荐」按钮一致

@Composable
@OptIn(ExperimentalMaterial3Api::class) // ContainerBox 为实验性 API
fun AppTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    label: String? = null,
    placeholder: String? = null,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    isError: Boolean = false,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = true,
    minLines: Int = 1,
    // 聚焦描边/标签/光标颜色覆盖。不传时统一取 onSurface（浅色近黑、深色转白），
    // 即全部输入框聚焦态默认黑色描边（用户要求：原来蓝，全部改黑）。
    // 个别页可显式传其它色（如登录/注册页传 AuthAccentBlack）。
    focusedBorderColor: Color? = null,
    // 校验错误红覆盖。不传时用主题 error；登录/注册页传自己的柔和红
    // （AuthErrorRed），保证错误描边与文案同一色值。
    errorColor: Color? = null,
    // 不再对输入框做任何高度硬约束。
    // 原因：M3 OutlinedTextField 带浮动 label 时，布局盒高度 = 边框高(56dp) + 顶部 label 预留(~8dp)。
    // 一旦用 Modifier.height() 锁死，label 会被挤到与上边框重叠、边框被压矮，
    // 反而让旁边的按钮显得更高（3.2.11 的问题）。
    // 现在改为：输入框保持 M3 自然布局，由 OtpFieldWithButton 用「底部对齐 + 固定高度按钮」来对齐。
    focusedLabelColor: Color? = null
) {
    val style = LocalThemeStyle.current
    val scheme = MaterialTheme.colorScheme
    // 光标手柄错位修复继承的 LocalTextStyle 带 lineHeight(24sp)，大于字体自然行高；
    // Compose 默认 LineHeightStyle(Proportional) 会把差值摊进 ascent/descent，
    // 换 Inter（ascent 0.969em > Roboto 0.927em）后 ascent 被撑得更大，
    // 拖动光标的"水滴手柄"锚点随之越过文本区、贴到输入框顶部边框。
    // 显式清掉 lineHeight，让输入框用字体自然行高，光标/手柄/文本回归同一套度量。
    // 未聚焦描边加粗到与聚焦一致：M3 String 版 OutlinedTextField 粗细写死
    // （聚焦 2dp / 未聚焦 1dp），改用官方 DecorationBox + ContainerBox 自绘容器，
    // 粗细显式传 2dp（缺口轮廓由 DecorationBox 保留）。
    val interactionSource = remember { MutableInteractionSource() }
    val cursorColor = focusedBorderColor ?: scheme.onSurface
    val errorTint = errorColor ?: scheme.error
    val otfColors = OutlinedTextFieldDefaults.colors(
        // 聚焦描边/标签/光标统一改黑色（用户要求：输入框聚焦描边原来是蓝，全部改黑）。
        // 用 onSurface：浅色主题即近黑、深色主题自动转白，深浅模式都清晰可见。
        focusedBorderColor = cursorColor,
        unfocusedBorderColor = if (style == THEME_MIUIX) scheme.outline else scheme.outline.copy(alpha = 0.8f),
        errorBorderColor = errorTint,
        errorLabelColor = errorTint,
        focusedLabelColor = focusedLabelColor ?: cursorColor,
        cursorColor = cursorColor,
        focusedContainerColor = Color.Transparent,
        unfocusedContainerColor = Color.Transparent,
        disabledContainerColor = Color.Transparent,
        errorContainerColor = Color.Transparent
    )
    // DecorationBox 没有 modifier 参数，用 Box 承载调用方的
    // fillMaxWidth/weight 等布局约束；innerTextField 加 heightIn(min = 32dp)：
    // 12dp 上下 padding + 32dp 文本区 = 56dp，与原先 M3 OutlinedTextField
    // 的布局盒等高，避免 3.5.3 改造后输入框变矮引发的对齐问题。
    Box(modifier = modifier) {
    OutlinedTextFieldDefaults.DecorationBox(
        value = value,
        innerTextField = {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                // 保持 M3 自然布局（不再 height 硬约束），避免压坏浮动 label
                // 输入框改小：文本区 24dp + DecorationBox 上下 padding ≈ 48dp
                modifier = Modifier.fillMaxWidth().heightIn(min = 24.dp),
                enabled = enabled,
                textStyle = LocalTextStyle.current.copy(lineHeight = TextUnit.Unspecified),
                visualTransformation = visualTransformation,
                keyboardOptions = keyboardOptions,
                keyboardActions = keyboardActions,
                singleLine = singleLine,
                minLines = minLines,
                interactionSource = interactionSource,
                cursorBrush = SolidColor(cursorColor)
            )
        },
        enabled = enabled,
        singleLine = singleLine,
        visualTransformation = visualTransformation,
        interactionSource = interactionSource,
        isError = isError,
        label = label?.let {
            {
                Text(
                    text = it,
                    fontWeight = if (style == THEME_MATERIAL3) FontWeight.Normal else FontWeight.Medium
                )
            }
        },
        placeholder = placeholder?.let { { Text(it) } },
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
        colors = otfColors,
        container = {
            OutlinedTextFieldDefaults.ContainerBox(
                enabled = enabled,
                isError = isError,
                interactionSource = interactionSource,
                colors = otfColors,
                shape = appFieldShape(),
                // 聚焦 / 未聚焦统一 2dp：与选中态一样粗（用户要求）
                focusedBorderThickness = 2.dp,
                unfocusedBorderThickness = 2.dp
            )
        }
    )
    }
}

fun Modifier.scaledClickable(
    onClick: () -> Unit,
    enabled: Boolean = true
): Modifier = this.clickable(enabled = enabled, onClick = onClick)

@Composable
fun Modifier.pressScaleClickable(
    enabled: Boolean = true,
    scaleDown: Float = 0.97f,
    // 是否画按压涟漪（灰色遮罩）。
    // 用户反馈"长按列表项出现灰色背景"要删掉 → 搜索页列表传 false，
    // 只保留按压缩放反馈，不要那块灰色遮罩。
    rippleEnabled: Boolean = true,
    // 圆角裁剪形状（封面/轮播用）：graphicsLayer 缩放会把内容提升为独立绘制层，
    // 父级 .clip() 裁不到 → 长按时圆角变直角。传本参数后 clip 放在 graphicsLayer
    // 之后（同一层内裁剪），缩放时始终保持圆角。默认 null 不影响其它调用。
    clipShape: Shape? = null,
    onClick: () -> Unit
): Modifier {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val style = LocalThemeStyle.current
    val material = style == THEME_MATERIAL3
    val ios = style == THEME_IOS
    // M3 交互规范：按压缩放不属于 M3，按压反馈由 ripple（涟漪）承担，M3 下保持原始尺寸
    // iOS 主题：按压弹簧缩放、无涟漪
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled && !material) scaleDown else 1f,
        animationSpec = when {
            material -> spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMediumLow)
            ios -> spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMedium)
            else -> tween(120)
        },
        label = "pressScale"
    )
    return this
        .graphicsLayer { scaleX = scale; scaleY = scale }
        // clip 必须放在 graphicsLayer 之后：裁剪的是缩放层自身，
        // 长按缩放时圆角不会被拉直。
        .then(if (clipShape != null) Modifier.clip(clipShape) else Modifier)
        .clickable(
            interactionSource = interaction,
            indication = if (ios || !rippleEnabled) null else ripple(),
            enabled = enabled,
            onClick = onClick
        )
}

// iOS 风格材质表面：实色/半透明填充 + 微妙高光 + 阴影 + 细边框（无模糊，前景内容绝对清晰）
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(28.dp),
    fillAlpha: Float = 0.90f,
    fillColor: Color = Color.White,
    highlightStrength: Float = 0.08f,
    shadowElevation: Dp = 2.dp,
    borderAlpha: Float = 0.18f,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
            .shadow(shadowElevation, shape, clip = false)
            .clip(shape)
            .background(fillColor.copy(alpha = fillAlpha))
            .drawBehind {
                drawRect(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.White.copy(alpha = highlightStrength),
                            Color.White.copy(alpha = highlightStrength * 0.3f),
                            Color.Transparent
                        ),
                        start = Offset.Zero,
                        end = Offset(size.width, size.height)
                    )
                )
            }
            .border(0.5.dp, Color.White.copy(alpha = borderAlpha), shape),
        content = content
    )
}

@Composable
fun AppText(
    text: String,
    size: Float,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurface,
    weight: FontWeight? = null,
    textAlign: TextAlign? = null,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Ellipsis,
    style: TextStyle = MaterialTheme.typography.bodyLarge
) {
    val scale = LocalFontScale.current
    // 字体全局落地style 参数默认已是 MaterialTheme.typography.bodyLarge（iOS 主题下自带 Inter），
    // 但调用方一旦传入自定义 style 就可能丢失字体族。这里显式再挂一次 fontFamily：
    // iOS 主题 → Inter；其它主题 → 沿用 style 原字体族（null = 不覆盖）。
    //
    // 中文回退Inter 是纯拉丁字体，没有任何中文字形。
    // 一旦整段文字挂上 Inter，Android 只能 fallback 到系统中文字体；
    // 而系统字体没有 Medium / SemiBold 这种「非标准档位」的真实字重，
    // Compose 只能做「合成粗体」（fake bold）—— 笔画会相互粘连、
    // 粗细不匀，看起来就是「歪七扭八」（截图里 17sp SemiBold 的标题糊成一片，
    // 13sp Normal 的副标题却正常，正是这个原因）。
    //
    // 所以：只要文字里含中文，就整段改用系统字体（Noto Sans CJK），
    // 并把 Medium/SemiBold 降级到有真实字重的档位，避免合成粗体。
    // 纯英文 / 数字仍走 Inter，保持 iOS 主题的观感。
    val hasCjk = remember(text) { text.containsCjk() }
    val themedFamily = when {
        hasCjk -> FontFamily.Default
        LocalThemeStyle.current == THEME_IOS -> IosFontFamily
        else -> style.fontFamily
    }
    val effectiveWeight = if (hasCjk) weight?.toCjkWeight() else weight
    Text(
        text = text,
        modifier = modifier,
        color = color,
        fontSize = (size * scale).sp,
        fontWeight = effectiveWeight,
        textAlign = textAlign,
        maxLines = maxLines,
        overflow = overflow,
        lineHeight = (size * scale * 1.35f).sp,
        // 等宽数字（tabular figures）：版本号、进度、大小等所有数字宽度一致，
        // 不再出现「1」窄「8」宽导致的一长一短。
        style = style.copy(fontFamily = themedFamily, fontFeatureSettings = "tnum")
    )
}

// 是否包含中日韩字符（含常用标点、全角符号）。
private fun String.containsCjk(): Boolean = any { ch ->
    val c = ch.code
    c in 0x4E00..0x9FFF ||   // CJK 统一表意文字
        c in 0x3400..0x4DBF || // 扩展 A
        c in 0x3000..0x303F || // CJK 标点
        c in 0xFF00..0xFFEF || // 全角字符
        c in 0x3040..0x30FF || // 日文假名
        c in 0xAC00..0xD7AF    // 韩文音节
}

// 中文降级字重：系统 CJK 字体只有 Regular / Bold 两个真实字重档位，
// Medium / SemiBold 等会被合成导致笔画糊，把它们统一映射到 Regular / Bold。
private fun FontWeight.toCjkWeight(): FontWeight = when {
    this >= FontWeight.Bold -> FontWeight.Bold
    this >= FontWeight.Medium -> FontWeight.Bold
    else -> FontWeight.Normal
}

@Composable
fun CaptchaBox(
    verified: Boolean,
    verifying: Boolean,
    error: Boolean,
    onVerify: () -> Unit,
    modifier: Modifier = Modifier
) {
    // 人机验证通过：描边与打勾圆背景都由主题蓝改为黑色
    // （用户要求「人机验证通过描边改成黑色，那个打勾圆形背景改成黑色」）。
    // 取 #1C1C1E，与登录/注册页强调黑 AuthAccentBlack 同值，保持全站一致。
    val captchaOkBlack = Color(0xFF1C1C1E)
    val border = when {
        error -> MaterialTheme.colorScheme.error
        verified -> captchaOkBlack
        else -> MaterialTheme.colorScheme.outlineVariant
    }
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(ChipCorner),
        color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, border)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(60.dp)
                .pressScaleClickable(enabled = !verified && !verifying, onClick = onVerify)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(modifier = Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                when {
                    verifying -> CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        strokeWidth = 2.dp,
                        // 加载中进度条改为黑色（用户要求「长条也改成黑色」）
                        color = Color(0xFF1C1C1E)
                    )

                    verified -> Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = "已验证",
                        tint = captchaOkBlack,
                        modifier = Modifier.size(24.dp)
                    )

                    else -> Surface(
                        shape = RoundedCornerShape(3.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = androidx.compose.foundation.BorderStroke(
                            2.dp,
                            MaterialTheme.colorScheme.outline
                        ),
                        modifier = Modifier.size(22.dp)
                    ) {}
                }
            }
            Spacer(Modifier.width(12.dp))
            AppText(
                text = if (verified) "验证通过" else "我不是机器人",
                size = 15f,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.weight(1f))
            Column(horizontalAlignment = Alignment.End) {
                AppText(text = "reCAPTCHA", size = 11f, color = MaterialTheme.colorScheme.onSurfaceVariant)
                AppText(text = "隐私 - 条款", size = 9f, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
fun CenteredTopBar(
    title: String,
    actions: (@Composable () -> Unit)? = null,
    background: Color? = null
) {
    if (LocalThemeStyle.current == THEME_IOS) {
        // iOS 风格也要吃调用方指定的背景，否则灰底页顶部仍是白条。
        IosNavBar(title = title, onBack = null, trailing = actions,
            background = background ?: Color.White.copy(alpha = 0.72f))
        return
    }
    // 调用方显式指定背景时优先。排行榜页底色是纯白，顶栏也要纯白，
    // 否则主题 surface（部分主题下发灰）会在页面顶部留一条异色横条。
    val barColor = background ?: if (LocalThemeStyle.current == THEME_MIUIX) {
        MaterialTheme.colorScheme.surfaceContainerLow
    } else {
        MaterialTheme.colorScheme.surface
    }
    Surface(color = barColor, modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .padding(horizontal = 16.dp),
            contentAlignment = Alignment.Center
        ) {
            AppText(
                text = title,
                size = if (LocalThemeStyle.current == THEME_MATERIAL3) 22f else 17f,
                weight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
            if (actions != null) {
                Box(
                    modifier = Modifier.align(Alignment.CenterEnd),
                    contentAlignment = Alignment.CenterEnd
                ) {
                    actions()
                }
            }
        }
    }
}

@Composable
fun BackTopBar(title: String, onBack: () -> Unit, actions: (@Composable () -> Unit)? = null, background: Color? = null) {
    if (LocalThemeStyle.current == THEME_IOS) {
        // iOS 风格也要吃调用方指定的背景。
        IosNavBar(title = title, onBack = onBack, trailing = actions,
            background = background ?: Color.White.copy(alpha = 0.72f))
        return
    }
    // 调用方显式指定背景时优先（如「软件设置」页底图改灰后，顶栏同色，
    // 否则白顶栏在灰底页上又成一条白横条）。
    val barColor = background ?: if (LocalThemeStyle.current == THEME_MIUIX) {
        MaterialTheme.colorScheme.surfaceContainerLow
    } else {
        MaterialTheme.colorScheme.surface
    }
    Surface(color = barColor, modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .padding(horizontal = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            AppText(
                text = title,
                size = if (LocalThemeStyle.current == THEME_MATERIAL3) 22f else 17f,
                weight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                modifier = Modifier.padding(horizontal = 64.dp)
            )
            AppText(
                text = "返回",
                size = 15f,
                weight = FontWeight.Medium,
                color = LocalBackActionColor.current,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .pressScaleClickable(onClick = onBack)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                maxLines = 1
            )
            if (actions != null) {
                Box(
                    modifier = Modifier.align(Alignment.CenterEnd),
                    contentAlignment = Alignment.CenterEnd
                ) {
                    actions()
                }
            }
        }
    }
}

// iOS 导航栏
@Composable
private fun IosNavBar(
    title: String,
    onBack: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    background: Color = Color.White.copy(alpha = 0.72f)
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(background)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .padding(horizontal = 16.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = title,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFF1C1C1E),
                maxLines = 1,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
            if (onBack != null) {
                Text(
                    text = "返回",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color(0xFF007AFF),
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .pressScaleClickable(onClick = onBack)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    maxLines = 1
                )
            }
            if (trailing != null) {
                Box(
                    modifier = Modifier.align(Alignment.CenterEnd),
                    contentAlignment = Alignment.CenterEnd
                ) {
                    trailing()
                }
            }
        }
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    val style = LocalThemeStyle.current
    val color = when (style) {
        THEME_MATERIAL3 -> MaterialTheme.colorScheme.primary
        THEME_MIUIX -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    AppText(
        text = text,
        size = if (style == THEME_MATERIAL3) 14f else 14f,
        weight = if (style == THEME_MATERIAL3) FontWeight.Medium else FontWeight.SemiBold,
        color = color,
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 24.dp, end = 16.dp, top = 12.dp, bottom = 6.dp)
    )
}

@Composable
fun AppCard(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.surface,
    // 显式指定圆角。传 null（默认）时沿用各主题的既有圆角，
    // 传具体 Dp 则强制使用该圆角 —— 「我的」页要求所有卡片统一 5dp。
    cornerRadius: Dp? = null,
    content: @Composable () -> Unit
) {
    if (cornerRadius != null) {
        Surface(
            modifier = modifier.fillMaxWidth(),
            shape = RoundedCornerShape(cornerRadius),
            color = color
        ) {
            content()
        }
        return
    }
    // 全部卡片默认统一 5dp（含「关于我们」等未显式传圆角的页面）。
    if (LocalThemeStyle.current == THEME_IOS) {
        Surface(
            modifier = modifier.fillMaxWidth(),
            shape = RoundedCornerShape(5.dp),
            color = Color.White,
            shadowElevation = 0.dp
        ) {
            content()
        }
        return
    }
    val corner = RoundedCornerShape(5.dp)
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = corner,
        color = color
    ) {
        content()
    }
}

@Composable
fun AppDivider(modifier: Modifier = Modifier, inset: Dp = 16.dp) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = inset)
            .height(1.dp)
            .background(MaterialTheme.colorScheme.outlineVariant)
    )
}

// 列表行卡片容器。iOS 主题：固定白色 Surface、无阴影（忽略 color 入参）；
// 其余主题：按 color 入参渲染。两支都是实色卡片，没有玻璃模糊效果。
@Composable
fun AppRowCard(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.surface,
    shape: Shape = RoundedCornerShape(10.dp),
    content: @Composable () -> Unit
) {
    if (LocalThemeStyle.current == THEME_IOS) {
        // 尊重 shape 入参：圆角写死会与底下的底条对不齐，左滑露出红边。
        Surface(
            modifier = modifier,
            shape = shape,
            color = Color.White,
            shadowElevation = 0.dp
        ) {
            content()
        }
    } else {
        Surface(modifier = modifier, color = color, shape = shape) {
            content()
        }
    }
}

// iOS 风 FAB：纯色系统蓝胶囊底 + 按压缩放 + 按压点白色径向高光（无模糊）；
// 其余主题保持原 ExtendedFloatingActionButton 外观。
@Composable
fun ThemedFab(
    onClick: () -> Unit,
    icon: @Composable () -> Unit,
    text: @Composable () -> Unit,
    modifier: Modifier = Modifier
) {
    if (LocalThemeStyle.current == THEME_IOS) {
        var pressPosition by remember { mutableStateOf<Offset?>(null) }
        val pressed = pressPosition != null
        val scale by animateFloatAsState(
            targetValue = if (pressed) 0.96f else 1f,
            animationSpec = spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMedium),
            label = "iosFabScale"
        )
        val fabShape = RoundedCornerShape(28.dp)
        Box(
            modifier = modifier
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .pointerInput(Unit) {
                    detectTapGestures(
                        onPress = { offset ->
                            pressPosition = offset
                            try {
                                tryAwaitRelease()
                            } finally {
                                pressPosition = null
                            }
                        },
                        onTap = { onClick() }
                    )
                }
                .shadow(2.dp, fabShape, clip = false)
                .clip(fabShape)
                .background(Color(0xFF007AFF))
                .drawBehind {
                    val pos = pressPosition
                    if (pos != null) {
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(Color.White.copy(alpha = 0.15f), Color.Transparent),
                                center = pos,
                                radius = size.minDimension
                            )
                        )
                    }
                }
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                CompositionLocalProvider(
                    LocalContentColor provides Color.White
                ) {
                    icon()
                    Spacer(Modifier.width(8.dp))
                    text()
                }
            }
        }
    } else {
        ExtendedFloatingActionButton(
            onClick = onClick,
            icon = icon,
            text = text,
            shape = RoundedCornerShape(FabCorner),
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary
        )
    }
}

data class NavDestination(val label: String, val icon: ImageVector)

// 底部导航项。顺序即位置，与 [com.duck.acg.ui.screens.MainScreen]
// 的 pager 页序一一对应，改这里必须同步改那边。
//
// 当前布局（用户指定）：
// 1 首页 —— 番剧（原「影视」页）。开着原来的房子图标，但内容已是番剧目录。
// 2 下载 —— 下载管理，无变化。
// 3 收藏 —— 收藏列表（原「库」页再改：去掉追番页签，纯收藏，
// 图标换星星，与「我的追番」入口同语义）。
// 4 设置 —— 设置，无变化。
val BottomNavItems = listOf(
    NavDestination("首页", Icons.Rounded.Home),
    // 「下载」→「排行榜」：图标同步换成奖杯（排行榜语义最直观）。
    NavDestination("排行榜", Icons.Rounded.EmojiEvents),
    // 「库」→「收藏」，图标 BookmarkBorder → Star（用户指定星星）。
    NavDestination("收藏", Icons.Rounded.Star),
    NavDestination("我的", Icons.Rounded.Person)
)

// 底部导航栏占用的垂直总高度（不含系统导航栏 inset）：
// 面板高度 64dp + 上下各 8dp 外边距 = 80dp。
//
// 单一数据源：底栏面板高度、内容区预留高度都引用这里，
// 改一处即可保持两边同步，避免页面内容被底栏挡住。
val BottomNavReservedHeight: Dp = 80.dp

@Composable
fun ThemedSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    if (LocalThemeStyle.current == THEME_IOS) {
        IosSwitch(checked = checked, onCheckedChange = onCheckedChange, modifier = modifier, enabled = enabled)
    } else {
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = modifier,
            enabled = enabled
        )
    }
}

// iOS 风格开关：轨道灰/绿 + 白色圆形滑块 + 阴影 + 弹簧滑动
@Composable
private fun IosSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val trackWidth = 51.dp
    val trackHeight = 31.dp
    val thumbSize = 27.dp
    val thumbPadding = 2.dp
    val travelDistance = trackWidth - thumbSize - thumbPadding * 2

    val offset by animateDpAsState(
        targetValue = if (checked) travelDistance else 0.dp,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow),
        label = "iosSwitchThumb"
    )

    val trackColor = if (checked) Color(0xFF34C759) else Color(0xFFE9E9EB)

    Box(
        modifier = modifier
            .size(trackWidth, trackHeight)
            .clip(RoundedCornerShape(trackHeight / 2))
            .background(trackColor)
            .clickable(
                enabled = enabled,
                onClick = { onCheckedChange(!checked) }
            ),
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .padding(start = thumbPadding + offset, top = thumbPadding, bottom = thumbPadding)
                .size(thumbSize)
                .shadow(4.dp, RoundedCornerShape(50), clip = false)
                .clip(RoundedCornerShape(50))
                .background(Color.White)
        )
    }
}
// 补齐 iOS 分支：作者将 BottomNavBar 重命名为 ThemedBottomNav 时，
// 漏掉了原实现中通往 IosLiquidNavBar 的主题分支，此处按原设计补回。
//
// 新增「导航栏设置」：
// - NAV_STYLE_DEFAULT（默认）= 白色卡片底栏，不悬浮、不显示文字标签，
// 选中态的底色是灰色圆角方块。这是用户要的"白色卡片"效果。
// - NAV_STYLE_FLOATING（悬浮底栏）= 原来的效果：iOS 主题走液态玻璃胶囊，
// 其它主题走 Material3 NavigationBar（带文字标签）。
//
// 注意：默认模式下无论什么主题都走同一套白色卡片实现 —— 用户要的是
// "默认就是白色卡片"，不应该被主题风格影响。
@Composable
fun ThemedBottomNav(
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    backdrop: Backdrop? = null
) {
    // 默认样式：白色卡片、不悬浮、无文字。主题无关，直接返回。
    if (LocalNavStyle.current == NAV_STYLE_DEFAULT) {
        FlatWhiteNavBar(
            selectedIndex = selectedIndex,
            onSelect = onSelect,
            modifier = modifier
        )
        return
    }
    if (LocalThemeStyle.current == THEME_IOS) {
        IosLiquidNavBar(
            selectedIndex = selectedIndex,
            onSelect = onSelect,
            modifier = modifier,
            backdrop = backdrop
        )
        return
    }
    val miuix = LocalThemeStyle.current == THEME_MIUIX
    Surface(
        color = if (miuix) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.fillMaxWidth()
    ) {
        Box(modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)) {
            NavigationBar(
                containerColor = Color.Transparent,
                tonalElevation = 0.dp,
                windowInsets = WindowInsets(0, 0, 0, 0),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(80.dp)
            ) {
                BottomNavItems.forEachIndexed { index, item ->
                    val selected = index == selectedIndex
                    NavigationBarItem(
                        selected = selected,
                        onClick = { onSelect(index) },
                        icon = {
                            Icon(
                                imageVector = item.icon,
                                contentDescription = item.label,
                                modifier = Modifier.size(24.dp)
                            )
                        },
                        label = {
                            Text(
                                text = item.label,
                                fontSize = (12f * LocalFontScale.current).sp,
                                fontWeight = if (miuix) FontWeight.Medium else FontWeight.SemiBold
                            )
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = if (miuix) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSecondaryContainer,
                            selectedTextColor = if (miuix) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            indicatorColor = if (miuix) Color.Transparent else MaterialTheme.colorScheme.secondaryContainer,
                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            disabledIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            disabledTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    )
                }
            }
        }
    }
}

// 「默认」导航栏：白色卡片底栏。
//
// 与悬浮底栏的区别（用户明确要求）：
// - 不悬浮 —— 是一条贴底的白色实心卡片，不覆盖内容（内容区会预留它的高度）；
// - 不显示文字 —— 只有图标，"首页/下载/资源/我的"四个字不显示；
// - 选中项的背景是灰色圆角方块，圆角 5dp（与「推荐」页签的圆角一致）。
//
// 高度沿用 [BottomNavReservedHeight]（80dp）保持与内容预留一致，
// 其中上下各 8dp 外边距让白色卡片与屏幕边缘留出呼吸感。
@Composable
private fun FlatWhiteNavBar(
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    // 白色卡片本体高度 = 预留高度 - 上下各 8dp 外边距。
    val cardHeight = BottomNavReservedHeight - 16.dp
    Surface(
        color = Color.Transparent,
        modifier = modifier.fillMaxWidth()
    ) {
        Box(
            modifier = Modifier
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(cardHeight)
                    // 白色卡片 + 5dp 圆角（与页签/搜索框同一套圆角）
                    .clip(RoundedCornerShape(5.dp))
                    .background(Color.White),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BottomNavItems.forEachIndexed { index, item ->
                    val selected = index == selectedIndex
                    // 治"四个按钮都延迟"：灰底必须跟手，不能陪页面慢滑。
                    //
                    // 3.4.2 把灰底绑到页面切换的 500ms，用户实测四个按钮点击后
                    // 灰色都"爬"得很慢 → 全延迟。方向纠正：灰色是点击反馈，
                    // 必须短促跟手（~180ms 内到位）；页面滑动保持自己的 500ms，
                    // 两者解耦 —— 灰色先行到位，页面慢慢滑，不再谁等谁。
                    //
                    // 180ms + FastOutSlowInEasing：前 ~50ms 就走掉约三成，
                    // "点了就变色"的即时感有了，又比 if/else 瞬间切换柔滑。
                    // （3.4.1 的 240ms 用户嫌半拍，500ms 嫌延迟，180ms 是甜点。）
                    val itemBgAlpha by animateFloatAsState(
                        targetValue = if (selected) 1f else 0f,
                        animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
                        label = "navItemBgAlpha"
                    )
                    // 图标色同节奏（两态都是不透明实色，插值安全，无 Transparent 坑）
                    val iconTint by animateColorAsState(
                        targetValue = if (selected) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
                        label = "navIconTint"
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            // 灰色方块高度调矮：原来上下各 8dp（方块高 48dp），
                            // 用户觉得"太高了、低一点点"。改成上下各 14dp → 方块高 36dp，
                            // 与「推荐」页签 34dp 的观感基本一致。
                            .padding(vertical = 14.dp, horizontal = 6.dp)
                            .clip(RoundedCornerShape(5.dp))
                            // 选中项：灰色圆角方块底（与「推荐」页签同款灰），
                            // 只渐隐渐显 alpha，颜色不漂移
                            .background(BottomNavSelectedGray.copy(alpha = itemBgAlpha))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = { onSelect(index) }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        // 关键不渲染 label —— 用户要求"不显示首页/下载/资源/我的这几个字"。
                        Icon(
                            imageVector = item.icon,
                            contentDescription = item.label,
                            tint = iconTint,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }
        }
    }
}

// 默认导航栏选中项的灰色底（与 TabSelectedGray 同一色值）。
private val BottomNavSelectedGray = Color(0xFFEFF0F3)

// iOS 液态玻璃底部导航（逐项移植星辞 tabs + DampedDragAnimation）：
// - 白色玻璃胶囊面板 + 细描边 + 柔和阴影；
// - 白色玻璃滑块：四周间隙一致（距面板边缘 8dp、距格边 4dp），鹅卵石超椭圆轮廓；
// - 按住可拖动滑块松手吸附最近标签；长按等距外扩（每侧 10dp），
// 四边均匀溢出面板 2dp 且不被裁剪；拖动速度产生横向拉伸/纵向收缩形变；
// - 按压面板轻微放大，拖动时面板 4dp 弹性位移、松手弹回。
private fun glassEaseOut(x: Float): Float {
    val v = x.coerceIn(0f, 1f)
    return 1f - (1f - v) * (1f - v) * (1f - v)
}
// 液态玻璃「凸透镜折射」—— 直接复用 SukiSU-Ultra 同源实现
// SukiSU-Ultra 的 FloatingBottomBar 并非自己写 shader 驱动，而是建立在
// compose-miuix-ui 的 Backdrop 体系之上（其 Lens.kt 改自
// Kyant0/AndroidLiquidGlass，Apache 2.0）。因此这里放弃手搓 shader，
// 改为直接依赖 top.yukonga.miuix.kmp:miuix-blur，与参考实现完全同源：
//
// 1) rememberLayerBackdrop() 建一个离屏图层作背景采集源，
// layerBackdrop() 把「玻璃底 + 图标 + 文字」写进去（自动双写，既采集又上屏）；
// 2) 滑块节点 drawBackdrop(backdrop) { lens(...) } —— 库内部负责
// RuntimeShader 构造、RenderEffect 包装、坐标系换算、下采样；
// 3) lens() 的圆角矩形 SDF + 7 次色散采样 → 边缘吸入放大 + 彩虹描边；
// 4) 库对 API < 33 自动降级（isRuntimeShaderSupported），无需手写回退分支。
//
// 关键：滑块必须不在采集内容内，否则采样源包含自身 → 循环引用崩溃。

// 玻璃边缘镜面高光。
// 为什么不用开源的纯白 0.12f开源导航栏底色是 40% 半透明白，
// 白色描边叠上去能形成可见反光；而本 App 底色是近实心白，
// 白描边叠白底 = 完全看不见。这里改用浅灰描边 + 白色主光，
// 在白色面板上呈现出深浅过渡，就是 iOS 玻璃那圈"边缘色"。
private val iosIndicatorSpecular: Highlight = Highlight(
    width = 1.dp,
    alpha = 1f,
    style = BloomStroke(
        color = Color(0xFFB8BCC4).copy(alpha = 0.45f),
        innerBlurRadius = 2.0.dp,
        primaryLight = LightSource(
            position = LightPosition(0.5f, -0.3f, -0.05f),
            color = Color.White,
            intensity = 1f,
        ),
        secondaryLight = LightSource(
            position = LightPosition(0.5f, 0.8f, -0.5f),
            color = Color.White,
            intensity = 0.5f,
        ),
        dualPeak = true,
    ),
)

// Mirrors miuix-blur HighlightStyle's LIGHT_REF — keep in sync.
private const val LIGHT_REF_X = 0.5f
private const val LIGHT_REF_Y = 0.7f
private const val GRAVITY_DIR_THRESHOLD_SQ = 0.01f // |g_xy| > 0.1, ≈ 6° tilt
private const val GRAVITY_ANGLE_STEP_RAD = (3.0 * PI / 180.0).toFloat()

// 按重力方向量化角度（无重力传感器时固定 -90°，效果等同静态高光）。
@Composable
private fun rememberQuantizedGravityAngle(): State<Float> {
    return remember {
        derivedStateOf { (-PI / 2).toFloat() }
    }
}

// 按重力旋转高光主光源，并叠加一个额外的 UV 顺时针偏移。
@Composable
private fun rememberGravityRotatedHighlight(
    base: Highlight = iosIndicatorSpecular,
    extraDegrees: Float = 0f,
): State<Highlight> {
    val baseStyle = base.style as BloomStroke
    val angle = rememberQuantizedGravityAngle()
    return remember(angle, base, extraDegrees) {
        derivedStateOf {
            val basePrimary = baseStyle.primaryLight
            val rad = angle.value + (extraDegrees * PI / 180.0).toFloat()
            base.copy(
                style = baseStyle.copy(
                    primaryLight = basePrimary.copy(
                        position = LightPosition(
                            x = LIGHT_REF_X + cos(rad),
                            y = LIGHT_REF_Y + sin(rad),
                            z = basePrimary.position.z,
                        ),
                    ),
                ),
            )
        }
    }
}

// 纯色 Backdrop：垫在采样链最底层的"保底色"。
//
// 解决黑边滑块/面板的 lens 折射会向边缘外采 14~24dp 的内容，
// 而页面图层（contentBackdrop）只覆盖 Pager 区域、图标图层（tabsBackdrop）
// 只有 56dp 高 —— 采样出界处是"透明黑"（预乘 alpha），渲染出来就是
// 粗黑环，色散再把黑环分离出橙/蓝彩边。垫上这层纯色后，
// 出界采样永远落在页面背景色上，黑环消失。
private class SolidColorBackdrop(private val color: Color) : Backdrop {
    override val isCoordinatesDependent: Boolean = false
    override val offsetResidualX: Float get() = 0f
    override val offsetResidualY: Float get() = 0f

    override fun DrawScope.drawBackdrop(
        density: Density,
        coordinates: LayoutCoordinates?,
        layerBlock: (GraphicsLayerScope.() -> Unit)?,
        downscaleFactor: Int,
    ) {
        drawRect(color)
    }
}

// 把两个 Backdrop 串成一个采样源（逐行照抄 SukiSU CombinedBackdrop.kt）：
// 先采集页面内容图层，再叠加导航图标图层。
// 滑块折射时就能同时"透出页面内容 + 放大图标"，这正是开源的液体玻璃观感。
@Stable
private class CombinedBackdrop(
    private val first: Backdrop,
    private val second: Backdrop,
) : Backdrop {

    override val isCoordinatesDependent: Boolean =
        first.isCoordinatesDependent || second.isCoordinatesDependent

    // residual 取坐标相关的那一层（纯色层 residual 恒为 0，不能当代表），
    // 否则 LayerBackdrop 在后时会丢失像素对齐补偿，采样内容整体偏移。
    override val offsetResidualX: Float
        get() = if (first.isCoordinatesDependent) first.offsetResidualX else second.offsetResidualX
    override val offsetResidualY: Float
        get() = if (first.isCoordinatesDependent) first.offsetResidualY else second.offsetResidualY

    override fun DrawScope.drawBackdrop(
        density: Density,
        coordinates: LayoutCoordinates?,
        layerBlock: (GraphicsLayerScope.() -> Unit)?,
        downscaleFactor: Int,
    ) {
        with(first) { drawBackdrop(density, coordinates, layerBlock, downscaleFactor) }
        with(second) { drawBackdrop(density, coordinates, layerBlock, downscaleFactor) }
    }
}

// 色彩饱和度补偿（逐行照抄 SukiSU Vibrancy.kt）：
// 模糊会拉低色彩饱和，这里把 saturation 提到 1.5 补回来，
// 让玻璃下的内容保持通透鲜艳，而不是灰蒙蒙。
private fun BackdropEffectScope.vibrancy() {
    colorControls(
        brightness = 0f,
        contrast = 1f,
        saturation = 1.5f,
    )
}

// 液态玻璃凸透镜折射：把 `refractionHeight` 带内的采样坐标沿圆角矩形 SDF
// 梯度向内推 `refractionAmount`（库内取负）→ 边缘内容被吸入放大 = 凸透镜；
// `chromaticAberration > 0` 时启用 7 次色散采样 → 凸透镜边缘彩虹。
//
// 与 SukiSU-Ultra 的 `BackdropEffectScope.lens()` 行为一致，直接叠加在
// `drawBackdrop` 的 effects 块里使用。
internal fun BackdropEffectScope.lens(
    refractionHeight: Float,
    refractionAmount: Float,
    depthEffect: Boolean = false,
    chromaticAberration: Float = 0f,
) {
    if (!isRuntimeShaderSupported()) return
    if (refractionHeight <= 0f || refractionAmount <= 0f) return
    if (padding < refractionAmount) padding = refractionAmount

    val radii = roundedRectCornerRadii() ?: return
    val dispersionEnabled = chromaticAberration > 0f
    val shaderString =
        if (dispersionEnabled) ROUNDED_RECT_REFRACTION_WITH_DISPERSION_SHADER
        else ROUNDED_RECT_REFRACTION_SHADER
    val key = if (dispersionEnabled) "LiquidGlassLensDispersion" else "LiquidGlassLens"

    val sf = downscaleFactor.coerceAtLeast(1).toFloat()
    runtimeShaderEffect(
        key = key,
        shaderString = shaderString,
        uniformShaderName = "content",
    ) {
        setFloatUniform("size", size.width / sf, size.height / sf)
        setFloatUniform("offset", -(padding / sf), -(padding / sf))
        setFloatUniform("cornerRadii", FloatArray(radii.size) { radii[it] / sf })
        setFloatUniform("refractionHeight", refractionHeight / sf)
        setFloatUniform("refractionAmount", -(refractionAmount / sf))
        setFloatUniform("depthEffect", if (depthEffect) 1f else 0f)
        if (dispersionEnabled) {
            setFloatUniform("chromaticAberration", chromaticAberration)
        }
    }
}

// 取当前 shape 的四角半径（超采样上限为短边一半），非圆角形状返回 null。
private fun BackdropEffectScope.roundedRectCornerRadii(): FloatArray? {
    val cornerShape = shape as? androidx.compose.foundation.shape.CornerBasedShape ?: return null
    val sizePx = size
    val maxRadius = sizePx.minDimension / 2f
    val isLtr = layoutDirection == androidx.compose.ui.unit.LayoutDirection.Ltr
    val topLeft = if (isLtr) cornerShape.topStart.toPx(sizePx, this) else cornerShape.topEnd.toPx(sizePx, this)
    val topRight = if (isLtr) cornerShape.topEnd.toPx(sizePx, this) else cornerShape.topStart.toPx(sizePx, this)
    val bottomRight = if (isLtr) cornerShape.bottomEnd.toPx(sizePx, this) else cornerShape.bottomStart.toPx(sizePx, this)
    val bottomLeft = if (isLtr) cornerShape.bottomStart.toPx(sizePx, this) else cornerShape.bottomEnd.toPx(sizePx, this)
    return floatArrayOf(
        topLeft.coerceAtMost(maxRadius),
        topRight.coerceAtMost(maxRadius),
        bottomRight.coerceAtMost(maxRadius),
        bottomLeft.coerceAtMost(maxRadius),
    )
}

// 以下两段 AGSL 与 SukiSU-Ultra Lens.kt 逐字一致（Kyant0/AndroidLiquidGlass, Apache 2.0）
private const val ROUNDED_RECT_SDF = """
float radiusAt(float2 coord, float4 radii) {
    if (coord.x >= 0.0) {
        if (coord.y <= 0.0) return radii.y;
        else return radii.z;
    } else {
        if (coord.y <= 0.0) return radii.x;
        else return radii.w;
    }
}

float sdRoundedRect(float2 coord, float2 halfSize, float radius) {
    float2 cornerCoord = abs(coord) - (halfSize - float2(radius));
    float outside = length(max(cornerCoord, 0.0)) - radius;
    float inside = min(max(cornerCoord.x, cornerCoord.y), 0.0);
    return outside + inside;
}

float2 gradSdRoundedRect(float2 coord, float2 halfSize, float radius) {
    float2 cornerCoord = abs(coord) - (halfSize - float2(radius));
    if (cornerCoord.x >= 0.0 || cornerCoord.y >= 0.0) {
        return sign(coord) * normalize(max(cornerCoord, 0.0));
    } else {
        float gradX = step(cornerCoord.y, cornerCoord.x);
        return sign(coord) * float2(gradX, 1.0 - gradX);
    }
}
"""

private const val ROUNDED_RECT_REFRACTION_SHADER = """
uniform shader content;

uniform float2 size;
uniform float2 offset;
uniform float4 cornerRadii;
uniform float refractionHeight;
uniform float refractionAmount;
uniform float depthEffect;

$ROUNDED_RECT_SDF

float circleMap(float x) {
    return 1.0 - sqrt(1.0 - x * x);
}

half4 main(float2 coord) {
    float2 halfSize = size * 0.5;
    float2 centeredCoord = (coord + offset) - halfSize;
    float radius = radiusAt(centeredCoord, cornerRadii);

    float sd = sdRoundedRect(centeredCoord, halfSize, radius);
    if (-sd >= refractionHeight) {
        return content.eval(coord);
    }
    sd = min(sd, 0.0);

    float d = circleMap(1.0 - -sd / refractionHeight) * refractionAmount;
    float gradRadius = min(radius * 1.5, min(halfSize.x, halfSize.y));
    float2 grad = normalize(gradSdRoundedRect(centeredCoord, halfSize, gradRadius) + depthEffect * normalize(centeredCoord));

    float2 refractedCoord = coord + d * grad;
    return content.eval(refractedCoord);
}
"""

private const val ROUNDED_RECT_REFRACTION_WITH_DISPERSION_SHADER = """
uniform shader content;

uniform float2 size;
uniform float2 offset;
uniform float4 cornerRadii;
uniform float refractionHeight;
uniform float refractionAmount;
uniform float depthEffect;
uniform float chromaticAberration;

$ROUNDED_RECT_SDF

float circleMap(float x) {
    return 1.0 - sqrt(1.0 - x * x);
}

half4 main(float2 coord) {
    float2 halfSize = size * 0.5;
    float2 centeredCoord = (coord + offset) - halfSize;
    float radius = radiusAt(centeredCoord, cornerRadii);

    float sd = sdRoundedRect(centeredCoord, halfSize, radius);
    if (-sd >= refractionHeight) {
        return content.eval(coord);
    }
    sd = min(sd, 0.0);

    float d = circleMap(1.0 - -sd / refractionHeight) * refractionAmount;
    float gradRadius = min(radius * 1.5, min(halfSize.x, halfSize.y));
    float2 grad = normalize(gradSdRoundedRect(centeredCoord, halfSize, gradRadius) + depthEffect * normalize(centeredCoord));

    float2 refractedCoord = coord + d * grad;
    float dispersionIntensity = chromaticAberration * ((centeredCoord.x * centeredCoord.y) / (halfSize.x * halfSize.y));
    float2 dispersedCoord = d * grad * dispersionIntensity;

    half4 color = half4(0.0);

    half4 red = content.eval(refractedCoord + dispersedCoord);
    color.r += red.r / 3.5;
    color.a += red.a / 7.0;

    half4 orange = content.eval(refractedCoord + dispersedCoord * (2.0 / 3.0));
    color.r += orange.r / 3.5;
    color.g += orange.g / 7.0;
    color.a += orange.a / 7.0;

    half4 yellow = content.eval(refractedCoord + dispersedCoord * (1.0 / 3.0));
    color.r += yellow.r / 3.5;
    color.g += yellow.g / 3.5;
    color.a += yellow.a / 7.0;

    half4 green = content.eval(refractedCoord);
    color.g += green.g / 3.5;
    color.a += green.a / 7.0;

    half4 cyan = content.eval(refractedCoord - dispersedCoord * (1.0 / 3.0));
    color.g += cyan.g / 3.5;
    color.b += cyan.b / 3.0;
    color.a += cyan.a / 7.0;

    half4 blue = content.eval(refractedCoord - dispersedCoord * (2.0 / 3.0));
    color.b += blue.b / 3.0;
    color.a += blue.a / 7.0;

    half4 purple = content.eval(refractedCoord - dispersedCoord);
    color.r += purple.r / 7.0;
    color.b += purple.b / 3.0;
    color.a += purple.a / 7.0;

    return color;
}
"""

@Composable
private fun IosLiquidNavBar(
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    backdrop: Backdrop? = null
) {
    val pillShape = RoundedCornerShape(50)
    val n = BottomNavItems.size
    val latestSelect by rememberUpdatedState(onSelect)
    val density = LocalDensity.current
    val animationScope = rememberCoroutineScope()

    // 真着色器折射只在 API 33+ 可用（与 SukiSU 的 isBlurEnabled 一致）
    val blurEnabled = isRuntimeShaderSupported()

    // ---- 面板白纱（照抄 SukiSU FloatingBottomBar 原版）----------------------
    // 原版是 surfaceContainer 的 40% 透明度：模糊内容从玻璃下透出来，
    // 白纱只负责提亮。之前移植时误写成 0.98 近实心白，玻璃等于不透明，
    // "模糊带点透明"全被盖死 —— 这就是效果一直出不来的根源。
    //
    // 改成与 AppDialog 完全同款的白纱：surfaceContainer → 纯白。
    // 用户反馈"弹窗不是有那种效果吗白的，带点模糊的，就改成和弹窗一样的那种效果"。
    // 弹窗那层用的是 Color.White.copy(alpha = 0.55f)（纯白，不掺主题色），
    // 所以深色模式下弹窗依然透白；导航栏原来用 surfaceContainer（深色模式发灰），
    // 这就是两者观感不一致的根源。
    val containerColor = if (blurEnabled) {
        Color.White.copy(alpha = 0.55f)
    } else {
        MaterialTheme.colorScheme.surfaceContainer
    }

    var tabWidthPx by remember { mutableFloatStateOf(0f) }
    var totalWidthPx by remember { mutableFloatStateOf(0f) }

    val offsetAnimation = remember { Animatable(0f) }
    val rubberBandPx = with(density) { 4.dp.toPx() }
    val panelOffset by remember(rubberBandPx) {
        derivedStateOf {
            if (totalWidthPx == 0f) 0f
            else {
                val fraction = (offsetAnimation.value / totalWidthPx).coerceIn(-1f, 1f)
                rubberBandPx * sign(fraction) * glassEaseOut(abs(fraction))
            }
        }
    }

    var currentIndex by remember { mutableIntStateOf(selectedIndex) }

    fun indexAt(positionX: Float): Int {
        if (tabWidthPx == 0f) return currentIndex
        val horizontalPaddingPx = with(density) { 4.dp.toPx() }
        return ((positionX - horizontalPaddingPx) / tabWidthPx)
            .toInt()
            .coerceIn(0, n - 1)
    }

    val dampedDragAnimation = remember(animationScope, n, density) {
        DampedDragAnimation(
            animationScope = animationScope,
            initialValue = selectedIndex.toFloat(),
            valueRange = 0f..(n - 1).toFloat(),
            visibilityThreshold = 0.001f,
            initialScale = 1f,
            pressedScale = 78f / 56f,
            canDrag = { offset -> offset.x in 0f..totalWidthPx },
            onDragStarted = { position ->
                updateValue(indexAt(position.x).toFloat())
            },
            onDragStopped = {
                val targetIndex = targetValue.roundToInt().coerceIn(0, n - 1)
                if (currentIndex != targetIndex) {
                    currentIndex = targetIndex
                    latestSelect(targetIndex)
                }
                updateValue(targetIndex.toFloat())
                animationScope.launch {
                    offsetAnimation.animateTo(0f, spring(1f, 300f, 0.5f))
                }
            },
            onDragCancelled = {
                updateValue(currentIndex.toFloat())
                animationScope.launch {
                    offsetAnimation.animateTo(0f, spring(1f, 300f, 0.5f))
                }
            },
            onDrag = { _, dragAmount ->
                if (tabWidthPx > 0f && dragAmount.x != 0f) {
                    updateValue(
                        (targetValue + dragAmount.x / tabWidthPx)
                            .coerceIn(0f, (n - 1).toFloat()),
                    )
                    animationScope.launch {
                        offsetAnimation.snapTo(offsetAnimation.value + dragAmount.x)
                    }
                }
            }
        )
    }

    LaunchedEffect(selectedIndex) {
        if (currentIndex != selectedIndex) {
            currentIndex = selectedIndex
            // 滑块放慢到与 Pager Tab 切换同步：原 spring(1f, 1000f)
            // 约 150ms 就到站，页面还在滑滑块先停，观感脱节。换成 500ms iOS
            // 缓动 tween，滑块与页面一起到位。
            dampedDragAnimation.animateToValue(
                selectedIndex.toFloat(),
                tween(500, easing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f))
            )
        }
    }

    // 关键与开源一致的两个独立 backdrop：
    // tabsBackdrop   —— 采集图标/文字图层（由下方不可见的 Row 2 写入）
    // backdrop       —— 采集导航栏后面的页面内容（调用方传入）
    // 采样链（自下而上）：纯色保底层 → 页面内容 → 导航图标。
    // 纯色保底层让 lens 出界采样永远落在背景色上，杜绝黑环彩边。
    // 绝不能让某个节点同时 layerBackdrop(X) 并 drawBackdrop(X)，那会自引用崩溃。
    val tabsBackdrop = rememberLayerBackdrop()
    val fallbackBackdrop = rememberLayerBackdrop()
    val pageBaseColor = MaterialTheme.colorScheme.surfaceContainerLow
    // 环境层：保底纯色垫最底 + 页面内容盖上面（面板与滑块共用）。
    // fix48 修复之前顺序反了：(页面内容, 纯色) → CombinedBackdrop 是顺序绘制，
    // 不透明纯色后画，把页面内容整个盖死 —— 玻璃采样到的永远是纯背景色，
    // 折射/模糊全是纯色，导航栏自然"白白的"。弹窗没包这层所以一直正常。
    // 正确语义：纯色垫底（出界采样落背景色防黑环）→ 页面内容盖上面（真实透出）。
    val envBackdrop: Backdrop = remember(backdrop, fallbackBackdrop, pageBaseColor) {
        CombinedBackdrop(SolidColorBackdrop(pageBaseColor), backdrop ?: fallbackBackdrop)
    }
    val sampledBackdrop: Backdrop = remember(envBackdrop, tabsBackdrop) {
        CombinedBackdrop(envBackdrop, tabsBackdrop)
    }

    // ---- 玻璃边缘高光（照抄 SukiSU iosIndicatorSpecular 双光源）-------------
    // 面板常亮（alpha 0.75），滑块随按压进度点亮。
    val baseHighlight = rememberGravityRotatedHighlight(extraDegrees = -45f)
    val pillHighlight = rememberGravityRotatedHighlight(extraDegrees = 90f)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        // 纯容器（与开源一致：外层不做任何缩放/平移）。
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(BottomNavReservedHeight - 16.dp)
        ) {
            // ── 1.  面板前景层（可见）：玻璃底 + 图标 + 文字 ────────────────
            // 颜色模型与开源一致：前景层统一黑色（写死，不依赖主题色板，
            // 深色模式下也不会变色）。蓝色的"选中态"由采集层（2. ）提供，
            // 滑块折射时把蓝色透出来 —— 滑块盖住哪个格子哪个格子就变蓝。
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .onGloballyPositioned { coords ->
                        totalWidthPx = coords.size.width.toFloat()
                        val contentWidthPx = totalWidthPx - with(density) { 8.dp.toPx() }
                        tabWidthPx = (contentWidthPx / n).coerceAtLeast(0f)
                    }
                    .then(dampedDragAnimation.modifier)
                    .graphicsLayer { translationX = panelOffset }
                    // 照抄 SukiSU胶囊投影：10dp 半径 10% 黑，把玻璃从背景里托起来
                    .dropShadow(
                        shape = pillShape,
                        shadow = Shadow(
                            radius = 10.dp,
                            color = Color.Black,
                            alpha = 0.1f,
                        ),
                    )
                    .then(
                        if (blurEnabled) {
                            Modifier
                                // 整体换成 AppDialog 的同款玻璃配方（用户要求
                                // "改成和弹窗一样的那种效果"）。三处对齐：
                                // - padding 40dp → 0f：采样区与胶囊边界一致，
                                // 不再向外多吃一圈页面暗色（弹窗去灰的关键一步）；
                                // - 去掉 vibrancy()：提对比会把深色页面内容放大成灰调；
                                // - blur 10dp → 16dp：与弹窗口径完全一致。
                                // lens 折射与 0.75 边缘高光保留 —— 那是胶囊的立体感来源，
                                // 弹窗是平面卡片所以没有，但两者"白+模糊"的底子是同一套。
                                .drawBackdrop(
                                    backdrop = envBackdrop,
                                    shape = { pillShape },
                                    effects = {
                                        padding = 0f
                                        // 16dp → 14dp：弹窗 16dp 是平面大卡片，
                                        // 导航栏是细长胶囊，采样区小、又贴着屏幕底边，
                                        // 同样半径看着会更糊。14dp 让两者观感接近。
                                        blur(14.dp.toPx(), 14.dp.toPx())
                                        lens(
                                            refractionHeight = 24.dp.toPx(),
                                            refractionAmount = 24.dp.toPx(),
                                        )
                                    },
                                    highlight = { baseHighlight.value.copy(alpha = 0.75f) },
                                    layerBlock = {
                                        val width = size.width.coerceAtLeast(1f)
                                        val s = lerp(1f, 1f + 16.dp.toPx() / width, dampedDragAnimation.pressProgress)
                                        scaleX = s
                                        scaleY = s
                                    },
                                    onDrawSurface = { drawRect(containerColor) },
                                )
                        } else {
                            // SukiSU 原版降级：不透明底色胶囊
                            Modifier.background(containerColor, pillShape)
                        }
                    )
                    .padding(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BottomNavItems.forEachIndexed { index, item ->
                    val tabScale = lerp(1f, 1.02f, dampedDragAnimation.pressProgress)
                    NavTabContent(
                        item = item,
                        selected = index == selectedIndex,
                        tabScale = tabScale,
                        tint = Color.Black
                    )
                }
            }

            // ── 2.  图标采集层（不可见）：把"蓝色图标"写进 tabsBackdrop ────
            // 与 SukiSU 一致：这层用蓝色 accentColor+ alpha(0) 不上屏，
            // 材质与面板严格同款（padding归零 + 无 vibrancy + 16dp 模糊 + lens + 纯白白纱 0.55）。
            // 滑块折射采样时蓝色从玻璃里透出来 —— 颜色实时跟着滑块走。
            if (blurEnabled) {
                Row(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .fillMaxWidth()
                        .alpha(0f)
                        .layerBackdrop(tabsBackdrop)
                        .graphicsLayer { translationX = panelOffset }
                        .drawBackdrop(
                            backdrop = envBackdrop,
                            shape = { pillShape },
                            effects = {
                                // 与面板严格同款：padding归零 + 去 vibrancy +
                                // blur 14dp（与面板同步，否则能看出两层边界）。
                                padding = 0f
                                blur(14.dp.toPx(), 14.dp.toPx())
                                lens(
                                    refractionHeight = 24.dp.toPx(),
                                    refractionAmount = 24.dp.toPx(),
                                )
                            },
                            onDrawSurface = { drawRect(containerColor) },
                        )
                        .height(56.dp)
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BottomNavItems.forEachIndexed { _, item ->
                        val tabScale = lerp(1f, 1.02f, dampedDragAnimation.pressProgress)
                        NavTabContent(
                            item = item,
                            selected = true,
                            tabScale = tabScale,
                            tint = Color(0xFF007AFF)
                        )
                    }
                }
            }

            // ── 3.  滑块 ────────────────────────────────────────────────
            if (tabWidthPx > 0f) {
                val tabWidthDp = with(density) { tabWidthPx.toDp() }
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(horizontal = 4.dp)
                        .graphicsLayer {
                            translationX = dampedDragAnimation.value * tabWidthPx + panelOffset
                        }
                        .then(
                            if (blurEnabled) {
                                Modifier.drawBackdrop(
                                    backdrop = sampledBackdrop,
                                    shape = { pillShape },
                                    effects = {
                                        val progress = dampedDragAnimation.pressProgress
                                        lens(
                                            refractionHeight = 10.dp.toPx() * progress,
                                            refractionAmount = 14.dp.toPx() * progress,
                                            depthEffect = true,
                                            chromaticAberration = 0.5f,
                                        )
                                    },
                                    highlight = {
                                        pillHighlight.value.copy(alpha = dampedDragAnimation.pressProgress)
                                    },
                                    layerBlock = {
                                        scaleX = dampedDragAnimation.scaleX
                                        scaleY = dampedDragAnimation.scaleY
                                        val velocity = dampedDragAnimation.velocity / 10f
                                        scaleX /= 1f - (velocity * 0.75f).coerceIn(-0.2f, 0.2f)
                                        scaleY *= 1f - (velocity * 0.25f).coerceIn(-0.2f, 0.2f)
                                    },
                                    onDrawSurface = {
                                        val progress = dampedDragAnimation.pressProgress
                                        drawRect(
                                            color = Color.Black.copy(alpha = 0.1f),
                                            alpha = 1f - progress,
                                        )
                                        drawRect(Color.Black.copy(alpha = 0.03f * progress))
                                    },
                                )
                            } else {
                                Modifier
                            }
                        )
                        .innerShadow(shape = pillShape) {
                            // 内阴影只在按下时出现（松手 progress=0 → alpha=0 完全透明）。
                            // 边缘的白色反光由上面的 highlight(BloomStroke) 负责。
                            // 照抄 SukiSUradius 8dp*progress / 黑 15%。
                            InnerShadow(
                                radius = 8.dp * dampedDragAnimation.pressProgress,
                                color = Color.Black.copy(alpha = 0.15f),
                                alpha = dampedDragAnimation.pressProgress,
                            )
                        }
                        .height(56.dp)
                        .width(tabWidthDp)
                )
            }
        }
    }
}

// 单个导航项的图标 + 文字（前景层与采集层共用，保证两侧像素完全一致）
@Composable
private fun RowScope.NavTabContent(
    item: NavDestination,
    selected: Boolean,
    tabScale: Float,
    tint: Color
) {
    // 前景层传黑色、采集层传蓝色（选中态），由调用方显式指定。
    Column(
        modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .graphicsLayer {
                scaleX = tabScale
                scaleY = tabScale
            },
        verticalArrangement = Arrangement.spacedBy(1.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = item.icon,
            contentDescription = item.label,
            modifier = Modifier.size(22.dp),
            tint = tint
        )
        Text(
            text = item.label,
            fontSize = 11.sp,
            lineHeight = 13.sp,
            fontWeight = FontWeight.Medium,
            color = tint,
            maxLines = 1
        )
    }
}
@Composable
fun ThemedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit
) {
    if (LocalThemeStyle.current == THEME_IOS) {
        IosGlassButton(
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            content = content
        )
        return
    }
    Button(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        shape = appButtonShape(),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
        content = content
    )
}

@Composable
fun ThemedOutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit
) {
    if (LocalThemeStyle.current == THEME_IOS) {
        IosGlassSecondaryButton(
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            content = content
        )
        return
    }
    val style = LocalThemeStyle.current
    val scheme = MaterialTheme.colorScheme
    // 三套主题各自搭配的按钮底色：默认/MIUIX 用主题主色容器，M3 用规范的 tonal 次级容器
    val containerColor = when (style) {
        THEME_MATERIAL3 -> scheme.secondaryContainer
        else -> scheme.primaryContainer
    }
    val contentColor = when (style) {
        THEME_MATERIAL3 -> scheme.onSecondaryContainer
        else -> scheme.onPrimaryContainer
    }
    FilledTonalButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        shape = appButtonShape(),
        colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = containerColor,
            contentColor = contentColor
        ),
        // 文字被裁切修正调用方常用 Modifier.height(34.dp) 指定矮按钮，
        // 而按钮自身的默认上下 contentPadding 共 24dp，内容区只剩 10dp，
        // 15sp 的文字（约 20dp 行高）会被裁掉/挤出 —— 表现就是「编辑按钮被挡住」。
        // 这里把竖直内边距压到 0：高度完全交给调用方，内容在可用高度内自然居中。
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 0.dp),
        content = content
    )
}

// iOS 风主按钮：
// 胶囊形 + 实色系统蓝底 + 顶部受光高光 + 底部收暗 + 镜面高光描边
// （纯绘制模拟玻璃质感，无模糊、无投影）；
// 按压时在手指位置出现径向白色光斑，并伴随弹簧缩放。
@Composable
private fun IosGlassButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit
) {
    var pressPosition by remember { mutableStateOf<Offset?>(null) }
    val pressed = pressPosition != null && enabled
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMedium),
        label = "iosBtnScale"
    )
    val pillShape = RoundedCornerShape(50)
    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .pointerInput(enabled) {
                detectTapGestures(
                    onPress = { offset ->
                        if (enabled) {
                            pressPosition = offset
                            try {
                                tryAwaitRelease()
                            } finally {
                                pressPosition = null
                            }
                        }
                    },
                    onTap = { if (enabled) onClick() }
                )
            }
            .shadow(0.dp, pillShape, clip = false)
            .clip(pillShape)
            .background(
                if (enabled) IosPrimary else IosPrimary.copy(alpha = 0.3f),
                pillShape
            )
            .drawBehind {
                if (enabled) {
                    // 1.  顶部受光面：光从上方来，上半部一层渐隐高光
                    drawRect(
                        brush = Brush.verticalGradient(
                            colorStops = arrayOf(
                                0f to Color.White.copy(alpha = 0.20f),
                                0.55f to Color.Transparent,
                            ),
                            startY = 0f,
                            endY = size.height,
                        )
                    )
                    // 2.  底部轻收暗：让胶囊有"厚度"，不再是死板的纯色块
                    drawRect(
                        brush = Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.65f to Color.Transparent,
                                1f to Color.Black.copy(alpha = 0.08f),
                            ),
                            startY = 0f,
                            endY = size.height,
                        )
                    )
                }
                // 3.  按压光斑：手指位置径向亮起（液态玻璃的按压反馈）
                val pos = pressPosition
                if (pos != null && enabled) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color.White.copy(alpha = 0.15f), Color.Transparent),
                            center = pos,
                            radius = size.minDimension
                        )
                    )
                }
            }
            // 4.  镜面高光描边：上亮下淡的白描边，iOS 玻璃控件的标配画法
            .border(
                width = 0.75.dp,
                brush = Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = 0.55f),
                        Color.White.copy(alpha = 0.10f),
                    )
                ),
                shape = pillShape,
            ),
        contentAlignment = Alignment.Center
    ) {
        // 内容不再强制 fillMaxWidth：否则按钮会被父容器剩余宽度拉伸，
        // 个人信息页的“编辑”小按钮因此排版错乱。需要全宽的调用方自行传 fillMaxWidth。
        // 外层固定高度 < 44dp 时（如 34dp 的“编辑”小按钮）自动收缩垂直内边距，
        // 否则 12dp padding + 文字行高会超出按钮被胶囊 clip 裁掉上下笔画
        BoxWithConstraints(contentAlignment = Alignment.Center) {
            val vPad = if (maxHeight == Dp.Infinity || maxHeight >= 44.dp) 12.dp else 0.dp
            // 主按钮为蓝底白字：内容（含图标）强制白色，避免图标继承外部黑色
            CompositionLocalProvider(LocalContentColor provides Color.White) {
                Row(
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = vPad),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    content = content
                )
            }
        }
    }
}

// iOS 风次级按钮：半透明白胶囊底（无模糊）+ 高光描边 + 系统蓝文字；按压时出现径向光斑
@Composable
private fun IosGlassSecondaryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit
) {
    var pressPosition by remember { mutableStateOf<Offset?>(null) }
    val pressed = pressPosition != null && enabled
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.96f else 1f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMedium),
        label = "iosBtnScale"
    )
    val pillShape = RoundedCornerShape(50)
    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .pointerInput(enabled) {
                detectTapGestures(
                    onPress = { offset ->
                        if (enabled) {
                            pressPosition = offset
                            try {
                                tryAwaitRelease()
                            } finally {
                                pressPosition = null
                            }
                        }
                    },
                    onTap = { if (enabled) onClick() }
                )
            }
            .shadow(0.dp, pillShape, clip = false)
            .clip(pillShape)
            // 半透明白玻璃底（原来是纯白），透出弹窗背后的模糊内容
            .background(Color.White.copy(alpha = 0.55f))
            .drawBehind {
                val pos = pressPosition
                if (pos != null && enabled) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Color(0xFF007AFF).copy(alpha = 0.06f), Color.Transparent),
                            center = pos,
                            radius = size.minDimension
                        )
                    )
                }
            }
            // 玻璃边缘高光描边（同导航栏/弹窗做法）
            .border(
                width = 0.75.dp,
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.9f),
                        Color.White.copy(alpha = 0.35f),
                    ),
                ),
                shape = pillShape
            ),
        contentAlignment = Alignment.Center
    ) {
        // 同 IosGlassButton：内容 wrap，按钮不再被剩余宽度拉伸
        // 外层固定高度 < 44dp 时自动收缩垂直内边距，避免内容被胶囊 clip 裁剪
        BoxWithConstraints(contentAlignment = Alignment.Center) {
            val vPad = if (maxHeight == Dp.Infinity || maxHeight >= 44.dp) 12.dp else 0.dp
            Row(
                modifier = Modifier.padding(horizontal = 24.dp, vertical = vPad),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                CompositionLocalProvider(
                    LocalContentColor provides Color(0xFF007AFF)
                ) {
                    content()
                }
            }
        }
    }
}

// ---- 全局轻提示：统一外观与进出场动画 ----
//
// 进出场动画逐字照抄「版本更新」所用的 iOS 丝滑 toast（原 IosSilkToastHost）：
//   进场 = 淡入 + 上浮 + 0.92→1 微缩放（临界阻尼 spring，无过冲、顺滑收尾）；
//   出场 = 淡出 + 下潜 + 缩至 0.95（cubic-bezier(0.32, 0.72, 0, 1)）。
// 所有主题、所有页面共用同一套，外观为白色胶囊 + 左侧 App 图标。
private val IosSilkEnterSpring = spring<Float>(dampingRatio = 1f, stiffness = 380f)
private val IosSilkSlideSpring = spring<IntOffset>(dampingRatio = 1f, stiffness = 380f)
private val IosSilkExitSpec = tween<Float>(240, easing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f))
private val IosSilkExitOffset = tween<IntOffset>(240, easing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f))

internal val AppToastEnter: EnterTransition =
    fadeIn(IosSilkEnterSpring) +
        slideInVertically(IosSilkSlideSpring) { it / 2 } +
        scaleIn(IosSilkEnterSpring, initialScale = 0.92f)

internal val AppToastExit: ExitTransition =
    fadeOut(IosSilkExitSpec) +
        slideOutVertically(IosSilkExitOffset) { it / 3 } +
        scaleOut(IosSilkExitSpec, targetScale = 0.95f)

// 白色胶囊轻提示本体（外观照抄原 WhiteCapsuleToast，左侧追加 App 图标）：
// 圆角 50、纯白不透明底、elevation 10 柔和阴影；图标为方形圆角（照抄版本更新
// 轻提示），所有页面共用，与进出场动画统一。
@Composable
internal fun AppToastCapsule(message: String, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .shadow(elevation = 10.dp, shape = RoundedCornerShape(50), clip = false)
            .clip(RoundedCornerShape(50))
            .background(Color.White)
            .padding(start = 10.dp, end = 20.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Image(
            painter = painterResource(R.mipmap.ic_launcher),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(28.dp)
                .clip(RoundedCornerShape(8.dp))
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = message,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = Color(0xFF1C1C1E),
            maxLines = 2
        )
    }
}

// 弹窗「否定/取消」按钮统一灰色：取消 / 再想想 / 拒绝 / 算了 / 暂不 / 以后再说 等。
// 非否定语义（如「导出 JSON」「清空」）保持各自的原色，不受影响。
private val NEGATIVE_DISMISS_LABELS = setOf("取消", "再想想", "拒绝", "算了", "暂不", "以后再说", "不需要", "不了", "清空")
private fun dismissLabelColor(label: String?, fallback: Color): Color =
    if (label in NEGATIVE_DISMISS_LABELS) Color(0xFF8E8E93) else fallback

@Composable
fun AppDialog(
    onDismissRequest: () -> Unit,
    title: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    dismissLabel: String? = null,
    onDismiss: (() -> Unit)? = null,
    icon: (@Composable () -> Unit)? = null,
    confirmColor: Color = MaterialTheme.colorScheme.primary,
    // 卡片最大宽度（默认跟随各主题内置值；横屏窄内容弹窗可收紧）。
    maxWidth: Dp? = null,
    // 屏幕左右留白覆盖（默认跟随各主题内置值；公告弹窗传更小值以贴近屏幕两边）。
    horizontalPadding: Dp? = null,
    // 紧凑模式：取消左右 40dp 大留白与 17sp 大标题，用于只放少量选项的小弹窗。
    compact: Boolean = false,
    // false = 点外部/返回键一律不响应（只能点按钮）。公告、强制更新用。
    cancelable: Boolean = true,
    // 确认按钮水平居中（默认靠右）；仅内容型弹窗（如文件预览）需要。
    confirmCentered: Boolean = false,
    content: @Composable () -> Unit
) {
    // 每个主题用自己风格的弹窗，不互相串：
    // MIUIX → 小米风白卡片（Surface + 双平铺按钮）
    // iOS  → IosDialog 白卡弹窗（玻璃模糊已删，说明见 IosDialog 内部）
    // 默认 / Material3 → M3 风格卡片（版式对齐 material3 AlertDialog）
    // 三条路径的进出场动画已统一走 DialogPopupShell（Popup + Compose
    // 帧时钟驱动弹簧，120Hz 自适应、不受系统动画时长缩放影响）。
    when (LocalThemeStyle.current) {
        THEME_MIUIX -> MiuixDialog(
            onDismissRequest = onDismissRequest,
            title = title,
            confirmLabel = confirmLabel,
            onConfirm = onConfirm,
            dismissLabel = dismissLabel,
            onDismiss = onDismiss,
            confirmColor = confirmColor,
            maxWidth = maxWidth,
            compact = compact,
            cancelable = cancelable,
            content = content
        )
        THEME_IOS -> IosDialog(
            onDismissRequest = onDismissRequest,
            title = title,
            confirmLabel = confirmLabel,
            onConfirm = onConfirm,
            dismissLabel = dismissLabel,
            onDismiss = onDismiss,
            confirmColor = confirmColor,
            maxWidth = maxWidth,
            compact = compact,
            cancelable = cancelable,
            confirmCentered = confirmCentered,
            content = content
        )
        else -> DialogPopupShell(
            onDismissRequest = onDismissRequest,
            cancelable = cancelable,
        ) { cardModifier, animateOutThen ->
            M3DialogCard(
                cardModifier = cardModifier,
                animateOutThen = animateOutThen,
                title = title,
                confirmLabel = confirmLabel,
                onConfirm = onConfirm,
                dismissLabel = dismissLabel,
                onDismiss = onDismiss,
                onDismissRequest = onDismissRequest,
                icon = icon,
                confirmColor = confirmColor,
                maxWidth = maxWidth,
                horizontalPadding = horizontalPadding,
                compact = compact,
                content = content
            )
        }
    }
}

// iOS 弹窗：白色卡片 + 阴影（原「白玻璃 + 模糊」效果已删除）；
// 标题 17sp SemiBold 居中；确认按钮系统蓝 #007AFF；
// 入场使用弹簧缩放 + 淡入（星辞 dialog 的 spring 动画语义）。
// 全局"页面图层"登记点。弹窗已统一白卡、不再采样（glassDialogWanted=false），
// 当前恒为 null；底部导航栏的玻璃采样由 IosLiquidNavBar 内部自建采集源。
val LocalPageBackdrop = staticCompositionLocalOf<Backdrop?> { null }

// "这是侧滑返回时垫在下面的副本层"标记。
//
// 背景：侧滑返回要在左边露出真实的上一级页面，实现上把上一页**重新渲染了一份
// 副本**垫在下面。副本里的 AsyncImage 会重新走一遍 Coil 的 crossfade 淡入
// （全局开了 crossfade(true)）——观感就是"历史记录会闪一下"。
//
// 解决方案：副本层把本标记置为 true，其中的图片组件据此关闭 crossfade、
// 强制走内存缓存同步命中。图片首次加载后常驻内存，副本渲染首帧就有内容，
// 不再出现"空 → 淡入"的闪烁。
//
// 为什么用 CompositionLocal 而不是全局关掉 crossfade：
// 正常页面的图片保留淡入是好看的（首次加载时更柔和），只有副本层才需要
// 瞬时命中。全局关会让所有封面加载变生硬，得不偿失。
val LocalIsSideSwipeShadow = staticCompositionLocalOf { false }

// 弹窗统一动画外壳 —— MiuixDialog / M3 分支 / IosDialog / 更新进度弹窗共用。
//
// 背景（用户反馈）：「弹窗进厂和出厂动画不够流畅，要 120hz，看不到过程」。
//
// 根因：MiuixDialog 与 M3 分支走的是平台 `Dialog`（系统窗口动画）——
// - Compose 不参与帧生成：动画由系统窗口动画器播放，时长与插值曲线不可控，
// 帧率也不会因高刷屏而细化；
// - 受系统「动画时长缩放」设置影响：被缩到最短时弹窗就是"瞬间出现"，
// 即用户说的「看不到过程」。
// iOS 路径虽是 Popup 自控动画，但 spring 用 0.72 欠阻尼会过冲回弹，
// 配合模糊双渲染，掉帧时观感"一顿一顿"。
//
// 方案：三条路径全部收敛到本外壳（Popup + Compose 帧时钟驱动动画）：
// - Compose 动画由 withFrameNanos 帧时钟逐帧推进：120Hz 屏自动按物理时间
// 细化插值，且不受系统动画时长缩放影响，该播多久就播多久；
// - 进场：alpha tween 220ms + scale 0.9→1 spring（阻尼比 0.9 近临界阻尼、
// 无过冲；刚度 500 约 230ms 收敛，前 150ms 完成九成视觉位移）——
// 快而稳，不像欠阻尼弹簧那样在掉帧时"抖"；
// - 出场：alpha→0 / scale→0.94 均 tween 180ms，干净利落不拖尾；
// - 返回键 / 点遮罩 / 按钮关闭统一走 animateOutThen：先播退场再执行动作，
// dismissing 布尔防重入；动作执行后弹窗仍未卸载（校验失败、清空选择等）
// 自动淡回原状，绝不留下"看不见但挡住一切"的幽灵弹窗。
//
// 遮罩：全部主题统一用 DialogScrimAlpha（浅黑半透明，能透出页面），
// 与「密钥兑换」弹窗（平台 Dialog 默认压暗）观感一致。
internal const val DialogScrimAlpha = 0.32f

@Composable
internal fun DialogPopupShell(
    onDismissRequest: () -> Unit,
    cancelable: Boolean = true,
    // true = 点弹窗外不关闭，只左右摇一下（拒绝反馈，抄「删除搜索记录」弹窗）。
    // 供「发现新版本」弹窗用：只能点按钮关闭，点外部晃一下提示这里不能点。
    shakeOnOutside: Boolean = false,
    // true = 弹窗按整屏几何中心垂直居中（不扣系统栏），上下留白对称。
    // 供「发现新版本」弹窗用：横屏下扣系统栏会导致上下留白不等。
    centerFullScreen: Boolean = false,
    content: @Composable (
        cardModifier: Modifier,
        animateOutThen: (() -> Unit) -> Unit,
    ) -> Unit,
) {
    val scale = remember { Animatable(0.9f) }
    val alpha = remember { Animatable(0f) }
    // 摇一摇位移（px），抄 DeleteConfirmDialog 的左右摇序列
    val shake = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var dismissing by remember { mutableStateOf(false) }
    var shaking by remember { mutableStateOf(false) }
    // rememberUpdatedState 保证退场回调持有最新闭包，避免重组后拿到旧引用
    val currentOnDismissRequest by rememberUpdatedState(onDismissRequest)
    val animEasing = remember { CubicBezierEasing(0.32f, 0.72f, 0f, 1f) }

    // ---- 进场：帧时钟驱动，120Hz 自适应逐帧细化 ----
    LaunchedEffect(Unit) {
        launch { alpha.animateTo(1f, tween(220, easing = animEasing)) }
        launch { scale.animateTo(1f, spring(dampingRatio = 0.9f, stiffness = 500f)) }
    }

    // ---- 统一退场：先播 180ms 淡出+收缩，再执行动作；没关掉弹窗就淡回 ----
    val animateOutThen: (() -> Unit) -> Unit = { action ->
        if (!dismissing) {
            dismissing = true
            scope.launch {
                launch { alpha.animateTo(0f, tween(180, easing = animEasing)) }
                scale.animateTo(0.94f, tween(180, easing = animEasing))
                action()
                // 兜底淡回：能走到这里说明调用方没有卸载弹窗（校验失败 / 清空选择等）
                dismissing = false
                launch { alpha.animateTo(1f, tween(220, easing = animEasing)) }
                scale.animateTo(1f, spring(dampingRatio = 0.9f, stiffness = 500f))
            }
        }
    }

    // 左右摇一下：完全抄 DeleteConfirmDialog 的 shake 序列与时长。
    val doShake: () -> Unit = {
        if (!shaking) {
            scope.launch {
                shaking = true
                val seq = listOf(-16f, 16f, -10f, 10f, -5f, 5f, 0f)
                seq.forEach { target ->
                    shake.animateTo(target, tween(durationMillis = 45))
                }
                shaking = false
            }
        }
    }

    // 点弹窗外统一入口：shakeOnOutside 时只摇不关；否则按原逻辑关闭。
    val onOutsideClick: () -> Unit = {
        if (shakeOnOutside) doShake() else animateOutThen(currentOnDismissRequest)
    }

    // 弹窗改用独立 Dialog 窗口承载，遮罩不再自己画：
    // Popup 属于 Activity 的子窗口，位置被 getWindowVisibleDisplayFrame 限制在
    // 状态栏/导航栏之内，自绘遮罩永远盖不住顶部状态栏；Dialog 是独立窗口，
    // 直接沿用系统 Window 遮罩（backgroundDimEnabled），颜色/消失方式与
    // 「密钥兑换」弹窗完全一致（同一个系统机制，不再叠加自绘黑层）。
    Dialog(
        // shakeOnOutside：返回键也只摇一下不关；否则 cancelable=false 时纹丝不动。
        onDismissRequest = {
            if (shakeOnOutside) doShake()
            else if (cancelable) animateOutThen(currentOnDismissRequest)
        },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            // 返回键统一由上面的回调处理，保证 cancelable=false 时也不透传到页面
            dismissOnBackPress = true,
            // 点外部由下面自己的全屏层处理，才能播完退场动画再关
            dismissOnClickOutside = false,
        ),
    ) {
        // 内容层：全屏点击捕获（点外部关闭）+ 扣系统栏后垂直居中
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    enabled = cancelable || shakeOnOutside,
                    onClick = onOutsideClick,
                )
                // 垂直居中修正targetSdk 35 edge-to-edge：
                // 默认扣掉系统栏内边距后居中；centerFullScreen=true 时不扣，
                // 按整屏几何中心居中，让弹窗上下留白完全一致（横屏弹窗用）。
                .then(
                    if (centerFullScreen) Modifier
                    else Modifier.windowInsetsPadding(WindowInsets.systemBars)
                ),
            contentAlignment = Alignment.Center
        ) {
            content(
                Modifier.graphicsLayer {
                    scaleX = scale.value
                    scaleY = scale.value
                    this.alpha = alpha.value
                    translationX = shake.value
                },
                animateOutThen
            )
        }
    }
}

// Material3 风格弹窗卡片（AppDialog 默认分支 / 播放器下载选集弹窗共用）。
// 版式对齐 material3 AlertDialog：24dp 内边距与屏幕留白、标题 headlineSmall
// （compact 时 titleMedium）、内容区、右下角文字按钮；容器 surface + 6dp
// 色调层高、最大宽度 560dp（可用 maxWidth 收紧）。
@Composable
internal fun M3DialogCard(
    cardModifier: Modifier,
    animateOutThen: (() -> Unit) -> Unit,
    title: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    dismissLabel: String?,
    onDismiss: (() -> Unit)?,
    onDismissRequest: () -> Unit,
    icon: (@Composable () -> Unit)? = null,
    confirmColor: Color = MaterialTheme.colorScheme.primary,
    titleFontWeight: FontWeight = FontWeight.Normal,
    maxWidth: Dp? = null,
    horizontalPadding: Dp? = null,
    compact: Boolean = false,
    content: @Composable () -> Unit,
) {
    Surface(
        shape = appDialogShape(),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 6.dp,
        shadowElevation = 0.dp,
        modifier = cardModifier
            // 屏幕左右留白（默认 24dp 对齐 M3 规范；公告弹窗可覆盖为更小值以贴近屏幕两边）
            .padding(horizontal = horizontalPadding ?: 24.dp)
            // 卡片最大宽度 560dp（对齐 M3 规范；调用方可用 maxWidth 收紧）
            .then(maxWidth?.let { Modifier.widthIn(max = it) } ?: Modifier.widthIn(max = 560.dp))
            // 内容点击不穿透到遮罩（避免点卡片空白处就关闭）
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
            )
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(24.dp)) {
            if (icon != null) {
                Box(modifier = Modifier.align(Alignment.CenterHorizontally)) { icon() }
                Spacer(modifier = Modifier.height(16.dp))
            }
            Text(
                text = title,
                style = if (compact) MaterialTheme.typography.titleMedium
                else MaterialTheme.typography.headlineSmall,
                fontWeight = titleFontWeight,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(modifier = Modifier.height(16.dp))
            Box(modifier = Modifier.fillMaxWidth()) { content() }
            // confirmLabel 为空串且无 dismissLabel 时隐藏整行按钮区（选择类弹窗用，
            // 改由点弹窗外 / 返回键关闭）。与 IosDialog / MiuixDialog 的判断保持一致。
            if (confirmLabel.isNotBlank() || dismissLabel != null) {
                Spacer(modifier = Modifier.height(24.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (dismissLabel != null) {
                        androidx.compose.material3.TextButton(
                            onClick = { animateOutThen { onDismiss?.invoke() ?: onDismissRequest() } }
                        ) {
                            Text(
                                text = dismissLabel,
                                color = dismissLabelColor(dismissLabel, MaterialTheme.colorScheme.primary),
                                fontWeight = FontWeight.Medium
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    androidx.compose.material3.TextButton(onClick = { animateOutThen(onConfirm) }) {
                        Text(text = confirmLabel, color = confirmColor, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
    }
}

@Composable
internal fun IosDialog(
    onDismissRequest: () -> Unit,
    title: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    dismissLabel: String?,
    onDismiss: (() -> Unit)?,
    confirmColor: Color,
    maxWidth: Dp? = null,
    compact: Boolean = false,
    // false = 点外部/返回键不播淡出、不回调（弹窗纹丝不动）。
    cancelable: Boolean = true,
    // 确认按钮水平居中（默认靠右）
    confirmCentered: Boolean = false,
    content: @Composable () -> Unit
) {
    // 进出场动画统一交给 DialogPopupShell（Popup + Compose 帧时钟驱动：
    // 120Hz 自适应逐帧细化、不受系统动画时长缩放影响）；本函数只保留卡片内容。
    // 遮罩：与其它主题统一用 DialogScrimAlpha（浅黑半透明）。
    //
    // 弹窗精简「高斯模糊弹窗」已从设置里删除（用户要求），
    // 所有弹窗统一走白卡 + 阴影样式，不再有任何采样/模糊路径。
    val pageBackdrop = LocalPageBackdrop.current
    val blurWanted = false
    val blurEnabled = blurWanted && isRuntimeShaderSupported() && pageBackdrop != null
    val plainStyle = !blurWanted
    val glassShape = if (plainStyle) RoundedCornerShape(5.dp) else RoundedCornerShape(28.dp)

    // 降级路径的高斯模糊：RenderEffect（API 31+），radius 以像素为单位，
    // 60px ≈ 3x 屏的 20dp，柔化足够又不至于糊成一团。API < 31 时为 null（不模糊）。
    val dialogBlurRenderEffect: RenderEffect? = remember {
        if (Build.VERSION.SDK_INT >= 31) {
            BlurEffect(60f, 60f, TileMode.Decal)
        } else {
            null
        }
    }

    DialogPopupShell(
        onDismissRequest = onDismissRequest,
        cancelable = cancelable,
    ) { cardModifier, animateOutThen ->
        // 玻璃卡片：外层负责裁剪/描边，内层分「模糊背景层 + 内容层」。
        // 旧降级分支把 background 写在 clip 之前 → 直角白块，已修复。
        Box(
            modifier = cardModifier
                .fillMaxWidth()
                .padding(horizontal = if (compact) 24.dp else 40.dp)
                .then(maxWidth?.let { Modifier.widthIn(max = it) } ?: Modifier)
                .clip(glassShape)
                // 玻璃边缘高光描边（同导航栏做法）
                // 「默认」样式无描边（用户要求「没有灰色横线」，
                // 且白卡加白描边毫无意义），仅玻璃路径保留。
                .then(
                    if (plainStyle) Modifier
                    else Modifier.border(
                        width = 0.75.dp,
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.9f),
                                Color.White.copy(alpha = 0.3f),
                            ),
                        ),
                        shape = glassShape,
                    )
                )
                // 内容点击不穿透到遮罩（避免点内容就关闭）
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
        ) {
            // ---- 背景层：玻璃质感来源 ----
            if (!blurWanted) {
                // 弹窗设置=「默认」（或模糊总闸关闭）→ 纯白卡片，
                // 不采样页面、不做模糊。阴影已按用户要求删除，
                // 白卡靠 5dp 圆角 + 白色底与页面区分。
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(Color.White)
                )
            } else if (blurEnabled) {
                // 真着色器路径：blur + lens（与底部导航栏一致）。
                // 去灰之前开了 vibrancy() 并让采样区域向外扩 40dp：
                // - vibrancy 提对比，会把采样到的深色页面内容放大成灰调；
                // - 向外扩的采样区顶部正好落进状态栏/顶栏暗区，
                // 导致卡片上半部整体发灰（用户反馈的那块灰）。
                // 处理：padding 归零（采样区与卡片边界一致，不多吃外部暗色）、
                // 去掉 vibrancy、白纱提到 0.55 把底色统一压亮。
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .drawBackdrop(
                            backdrop = pageBackdrop!!,
                            shape = { glassShape },
                            effects = {
                                padding = 0f
                                blur(16.dp.toPx(), 16.dp.toPx())
                                lens(
                                    refractionHeight = 24.dp.toPx(),
                                    refractionAmount = 24.dp.toPx(),
                                )
                            },
                            onDrawSurface = { drawRect(Color.White.copy(alpha = 0.55f)) },
                        )
                )
            } else {
                // 降级路径（设备不支持 RuntimeShader）：
                // drawBackdrop 仍能把页面图层原样采样进来（不需要着色器），
                // 再用 RenderEffect 做高斯模糊（API 31+）→ 半透明模糊玻璃。
                // API < 31 时退化为浅色毛玻璃（半透明白 + 圆角），保持形状正确。
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .then(
                            if (pageBackdrop != null) {
                                Modifier
                                    .graphicsLayer { renderEffect = dialogBlurRenderEffect }
                                    .drawBackdrop(
                                        backdrop = pageBackdrop!!,
                                        shape = { glassShape },
                                        effects = { /* 无着色器：仅原样采样，模糊交给 RenderEffect */ },
                                    )
                            } else {
                                Modifier.background(Color(0xFFF2F2F7))
                            }
                        )
                )
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(Color.White.copy(alpha = 0.62f))
                )
            }

            // ---- 内容层 ----
            // 「默认」样式 = 全新版式（标题左上 / 内容左对齐 / 右下黑按钮 /
            // 无任何分隔线 / 圆角 5dp 与搜索框一致）；「高斯模糊」保留原 iOS 居中版式。
            if (plainStyle) {
                Column(modifier = Modifier.fillMaxWidth().padding(20.dp)) {
                    Text(
                        text = title,
                        fontSize = if (compact) 16.sp else 18.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFF1C1C1E),
                        textAlign = TextAlign.Start,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(16.dp))
                    Column(modifier = Modifier.fillMaxWidth()) {
                        CompositionLocalProvider(
                            LocalTextSelectionColors provides TextSelectionColors(
                                handleColor = Color.Transparent,
                                backgroundColor = Color(0xFF007AFF).copy(alpha = 0.18f),
                            )
                        ) {
                            content()
                        }
                    }
                    // 确认按钮：右下角深色实心小圆角按钮（与搜索按钮观感一致）。
                    if (confirmLabel.isNotBlank() || dismissLabel != null) {
                        Spacer(Modifier.height(20.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = if (confirmCentered) Arrangement.Center else Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (dismissLabel != null) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(5.dp))
                                        .pressScaleClickable(onClick = {
                                            animateOutThen { onDismiss?.invoke() ?: onDismissRequest() }
                                        })
                                        .padding(horizontal = 16.dp, vertical = 9.dp)
                                ) {
                                    Text(
                                        text = dismissLabel,
                                        color = dismissLabelColor(dismissLabel, Color(0xFF8A8A6E)),
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Normal
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                            }
                            if (confirmLabel.isNotBlank()) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(5.dp))
                                        .background(Color(0xFF1C1C1E))
                                        // 确认按钮先播退场动画再回调
                                        .pressScaleClickable(onClick = { animateOutThen(onConfirm) })
                                        .padding(horizontal = 18.dp, vertical = 9.dp)
                                ) {
                                    Text(
                                        text = confirmLabel,
                                        color = Color.White,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 24.dp, end = 24.dp, top = 22.dp, bottom = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = title,
                            fontSize = if (compact) 15.sp else 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Color(0xFF1C1C1E),
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))
                        Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                            // 隐藏水滴拖动柄弹窗内的输入框把手柄颜色设为透明：
                            // 嵌套 Popup 下 handle 坐标错位（画到边框上），
                            // 与其显示在错误位置，不如不显示（iOS 上拖动光标也不靠它）。
                            // 选区高亮保留淡蓝，主界面输入框不受影响。
                            CompositionLocalProvider(
                                LocalTextSelectionColors provides TextSelectionColors(
                                    handleColor = Color.Transparent,
                                    backgroundColor = Color(0xFF007AFF).copy(alpha = 0.18f),
                                )
                            ) {
                                content()
                            }
                        }
                    }
                    // 按钮区：confirmLabel 为空表示"无按钮弹窗"（点遮罩关闭）——
                    // 此时连分隔线一起不渲染，避免 iOS 上出现一个空按钮格子。
                    if (confirmLabel.isNotBlank() || dismissLabel != null) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(0.5.dp)
                                .background(Color(0xFF3C3C43).copy(alpha = 0.18f))
                        )
                        Row(modifier = Modifier.fillMaxWidth().height(48.dp)) {
                            if (dismissLabel != null) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .pressScaleClickable(onClick = {
                                            animateOutThen { onDismiss?.invoke() ?: onDismissRequest() }
                                        }),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = dismissLabel,
                                        color = dismissLabelColor(dismissLabel, Color(0xFF007AFF)),
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.Normal
                                    )
                                }
                            }
                            if (confirmLabel.isNotBlank()) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .width(0.5.dp)
                                        .background(Color(0xFF3C3C43).copy(alpha = 0.18f))
                                )
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        // 确认按钮先播退场动画（淡出+收缩）再执行业务
                                        // 回调；若回调未关闭弹窗（校验失败等），自动淡回原状，
                                        // 不会留下"看不见但挡住一切"的幽灵弹窗。
                                        .pressScaleClickable(onClick = { animateOutThen(onConfirm) }),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = confirmLabel,
                                        color = confirmColor,
                                        fontSize = 17.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// MIUIX 主题弹窗：小米风白卡片（Surface + 16dp 圆角 + 投影 + 双平铺按钮）。
//
// 进出场动画走 DialogPopupShell（与另两条路径统一）：原平台 Dialog 的系统窗口
// 动画不可控（受系统动画时长缩放影响、高刷屏不细化），已换 Popup + Compose
// 帧时钟驱动弹簧，详见 DialogPopupShell 注释。
@Composable
private fun MiuixDialog(
    onDismissRequest: () -> Unit,
    title: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    dismissLabel: String?,
    onDismiss: (() -> Unit)?,
    confirmColor: Color,
    maxWidth: Dp? = null,
    compact: Boolean = false,
    // false = 点外部/返回键不触发关闭回调。
    cancelable: Boolean = true,
    content: @Composable () -> Unit
) {
    DialogPopupShell(
        onDismissRequest = onDismissRequest,
        cancelable = cancelable,
    ) { cardModifier, animateOutThen ->
        // MIUIX 主题专属弹窗：实色 Surface 白卡片 + 16dp 圆角 + 投影，
        // 不掺玻璃效果（玻璃是 iOS 主题的专属风格）。
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 0.dp,
            shadowElevation = 8.dp,
            modifier = cardModifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .then(maxWidth?.let { Modifier.widthIn(max = it) } ?: Modifier)
                // 内容点击不穿透到遮罩（避免点卡片空白处就关闭）
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(10.dp))
                    Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        content()
                    }
                }
                Row(modifier = Modifier.fillMaxWidth().height(48.dp)) {
                    if (dismissLabel != null) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .pressScaleClickable(onClick = {
                                    animateOutThen { onDismiss?.invoke() ?: onDismissRequest() }
                                }),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = dismissLabel,
                                color = dismissLabelColor(dismissLabel, MaterialTheme.colorScheme.onSurfaceVariant),
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Normal
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .pressScaleClickable(onClick = { animateOutThen(onConfirm) }),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = confirmLabel,
                            color = confirmColor,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun CircleIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    filled: Boolean = false
) {
    // 无涟漪：M3 IconButton 按下自带灰色圆形涟漪（用户要求去掉，
    // 截图反馈是设置页行尾箭头按钮按下出现灰色圆）。M3 IconButton 没有
    // indication 参数关不掉涟漪，这里用 Box + clickable(indication = null)
    // 自绘等价实现：同样的 48dp 命中区与图标配色，按下不再出现灰色圆。
    Box(
        modifier = modifier
            .size(48.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            // 配色与原 IconButton 保持一致：filled 用 onPrimary，普通用 onSurfaceVariant
            tint = if (filled) {
                MaterialTheme.colorScheme.onPrimary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            }
        )
    }
}

// 下载管理空态：只显示居中的「暂无下载」文字，不放图标。
@Composable
fun DownloadEmptyState(
    title: String = "暂无下载",
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        AppText(
            text = title,
            size = 15f,
            weight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    modifier: Modifier = Modifier,
    showIcon: Boolean = true
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        if (showIcon) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.28f),
                modifier = Modifier.size(64.dp)
            )
            Spacer(Modifier.height(12.dp))
        }
        AppText(
            text = title,
            size = 15f,
            weight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

// 列表页「离线/加载失败」统一占位：云断开图标 + 「加载失败」+ 副文案 + 重试按钮。
// 无网络时推荐/动漫/电影/电视剧/收藏等列表页用它替代白屏或死循环转圈。
// 重试由调用方决定（联网后网络状态变化会自动触发页面重组、自动恢复正常内容）。
@Composable
fun LoadFailedState(
    message: String = "网络未连接，请检查网络后重试",
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Rounded.CloudOff,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.28f),
            modifier = Modifier.size(64.dp)
        )
        Spacer(Modifier.height(12.dp))
        AppText(
            text = "加载失败",
            size = 16f,
            weight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(6.dp))
        AppText(
            text = message,
            size = 13f,
            weight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 32.dp)
        )
        Spacer(Modifier.height(20.dp))
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.primary)
                .clickable { onRetry() }
                .padding(horizontal = 28.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            AppText(
                text = "重试",
                size = 14f,
                weight = FontWeight.Bold,
                color = Color.White
            )
        }
    }
}

fun formatFileSize(bytes: Long): String {
    if (bytes <= 0) return "未知大小"
    val units = listOf("B", "KB", "MB", "GB", "TB")
    var value = bytes.toDouble()
    var idx = 0
    while (value >= 1024 && idx < units.lastIndex) {
        value /= 1024
        idx++
    }
    return if (idx == 0) "${bytes} B" else String.format("%.1f %s", value, units[idx])
}

fun formatDate(millis: Long): String {
    val fmt = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault())
    return fmt.format(java.util.Date(millis))
}

@Composable
fun Avatar(
    uri: String?,
    size: Dp,
    modifier: Modifier = Modifier,
    // 评论头像要求方形圆角，与「推荐」按钮一致（5dp）。
    // 默认仍用 ImageCorner(8dp) 保持其它头像外观不变。
    corner: Dp = ImageCorner
) {
    val shape = RoundedCornerShape(corner)
    // data: URI 要先解码成字节再交给 Coil。
    //
    // 原因：同步回来的头像是 `data:image/jpeg;base64,...`，一张 200KB 的原图
    // base64 后约 27 万字符。Coil 2.x 把字符串 model 当 URL 处理时，
    // 对超长字符串会直接放弃（URL 长度上限），于是头像永远加载不出来、
    // 只剩灰底占位。改成传 ByteArray，Coil 走 byte 解码路径，与长度无关。
    val model: Any? = remember(uri) {
        if (uri.isNullOrBlank()) null
        else if (uri.startsWith("data:")) decodeDataUriToBytes(uri) ?: uri
        else uri
    }

    if (model != null) {
        // 侧滑副本层里关闭 crossfade：头像在侧滑返回时会跟着"闪一下"，
        // 原因是副本重渲染让 Coil 又走了一遍淡入。副本层强制缓存同步命中。
        // 流畅度优化：关闭头像淡入（全局已关）。头像多处复用且常在列表里，
        // 淡入动画会在滑动/重组时逐帧重绘，直接关掉；缓存策略保留即可。
        coil.compose.AsyncImage(
            model = coil.request.ImageRequest.Builder(LocalContext.current)
                .data(model)
                .crossfade(false)
                .memoryCachePolicy(coil.request.CachePolicy.ENABLED)
                .diskCachePolicy(coil.request.CachePolicy.ENABLED)
                .build(),
            contentDescription = null,
            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            modifier = modifier
                .size(size)
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
        )
    } else {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHighest,
            shape = shape,
            modifier = modifier.size(size)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.Person,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(size / 2)
                )
            }
        }
    }
}

// 把 `data:<mime>;base64,<payload>` 解成原始字节。
//
// 解析失败返回 null，调用方会退回把原字符串交给 Coil（至少不会崩）。
private fun decodeDataUriToBytes(dataUri: String): ByteArray? = try {
    val comma = dataUri.indexOf(',')
    if (comma <= 0 || !dataUri.substring(0, comma).contains("base64")) {
        null
    } else {
        android.util.Base64.decode(dataUri.substring(comma + 1), android.util.Base64.DEFAULT)
    }
} catch (e: Exception) {
    null
}

fun Modifier.onSwipeRight(threshold: Float = 120f, onSwipe: () -> Unit): Modifier = this
    .pointerInput(Unit) {
        var total = 0f
        detectHorizontalDragGestures(
            onDragStart = { total = 0f },
            onDragEnd = { if (total >= threshold) onSwipe() },
            onDragCancel = { total = 0f }
        ) { _, dragAmount ->
            total += dragAmount
        }
    }


// 验证码输入框 + 右侧「发送/获取验证码」按钮的统一组合。
//
// 为什么需要这个组件（用户连续反馈「按钮超出输入框」「一高一低」）：
// M3 的 OutlinedTextField 在带浮动 label 时，实际渲染高度由内容+label 预留共同决定，
// 既不等于写死的 56dp，也不等于 IntrinsicSize.Min 取到的固有高度（含 label 预留，偏大）。
// 所以任何「手写 dp」或「手取 intrinsic」的做法都会在某些主题/字号下错位，
// 导致按钮比输入框高、往下溢出、视觉上「拆出输入框」。
//
// 这里改成：运行时用 onGloballyPositioned 实测输入框的真实高度，
// 再把该高度原样套给按钮 —— 两者永远像素级等高，且不会超出。
//
// @param field 输入框内容（调用方自行传入 AppTextField / IosAuthField 等）
// @param buttonLabel 按钮文字
// @param buttonEnabled 按钮可用状态（不可用时显示为灰色半透明）
// @param onButtonClick 点击回调
// @param cornerRadius 按钮圆角，默认 5dp（与「推荐」按钮 CategoryTabRow 一致）
@Composable
fun OtpFieldWithButton(
    field: @Composable (Modifier) -> Unit,
    buttonLabel: String,
    buttonEnabled: Boolean,
    onButtonClick: () -> Unit,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 5.dp,
    buttonTextColor: Color = Color.White,
    disabledAlpha: Float = 0.35f,
    // 自定义按钮（可选）：拿到与输入框一致的高度后自行渲染。
    // iOS 分支的 IosOtpButton 有自己的按压缩放/高光效果，用它替换默认黑底按钮。
    customButton: (@Composable (height: Dp) -> Unit)? = null
) {
    // 不再硬编码 OtpFieldHeight。M3 OutlinedTextField 带浮动 label 的布局盒
    // 高度由系统决定（默认 56dp），直接量一次，让按钮与之像素级等高。
    val density = LocalDensity.current
    var fieldHeight by remember { mutableStateOf(OtpFieldHeight) }
    Row(
        modifier = modifier.fillMaxWidth(),
        // 底部对齐：M3 带浮动 label 的输入框，边框底边始终与布局盒底边重合。
        // 按钮 Bottom 对齐 + 高度 = 输入框真实高度 → 顶边恰好对齐。
        verticalAlignment = Alignment.Bottom
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .onSizeChanged { size ->
                    fieldHeight = with(density) { size.height.toDp() }
                }
        ) {
            field(Modifier.fillMaxWidth())
        }
        Spacer(Modifier.width(10.dp))
        if (customButton != null) {
            customButton(fieldHeight)
        } else {
            Box(
                modifier = Modifier
                    .height(fieldHeight)
                    .clip(RoundedCornerShape(cornerRadius))
                    .background(Color(0xFF1C1C1E).copy(alpha = if (buttonEnabled) 1f else disabledAlpha))
                    .clickable(enabled = buttonEnabled) { onButtonClick() }
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = buttonLabel,
                    color = if (buttonEnabled) buttonTextColor else Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * 封面加载骨架屏：一张带从左到右流光扫过的浅灰占位块。
 * 用于所有剧集封面（海报网格、榜单、追番页、搜索结果等）图片未加载出来时占位。
 * 纯 Canvas/drawBehind 绘制，跟手满帧，不触发布局。
 */
@Composable
fun CoverSkeleton(
    modifier: Modifier = Modifier,
    corner: androidx.compose.ui.unit.Dp = 5.dp
) {
    // 性能优化：原实现每张封面各跑一个 rememberInfiniteTransition，并在 drawBehind 里
    // 每帧 new 一个 Brush.linearGradient。首页榜单/热搜同屏几十张封面 → 几十个逐帧动画
    // 协程 + 每帧渐变对象分配，是滑动卡顿的主要来源。骨架只需占位，改为静态灰底：
    // 零动画、零逐帧分配，封面加载完成后随即移除，视觉上仍是「加载中骨架」。
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(corner))
            .background(Color(0xFFE9EBEF))
    )
}

/**
 * 带加载骨架的封面图：图片未加载出来时显示流光骨架，加载完成后骨架淡出、显示图片。
 * 所有剧集封面（海报网格、榜单、追番页、搜索结果、下载、详情等）统一走这里。
 *
 * @param model Coil 图片 model（通常是字符串 URL）
 * @param corner 骨架/裁剪圆角，需与调用点外层圆角一致
 */
@Composable
fun SkeletonCoverImage(
    model: Any?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    corner: androidx.compose.ui.unit.Dp = 5.dp,
    onError: (() -> Unit)? = null
) {
    var ready by remember(model) { mutableStateOf(false) }
    Box(modifier = modifier) {
        coil.compose.AsyncImage(
            model = model,
            contentDescription = contentDescription,
            contentScale = contentScale,
            modifier = Modifier.fillMaxSize(),
            onLoading = { ready = false },
            onSuccess = { ready = true },
            onError = {
                ready = false
                onError?.invoke()
            }
        )
        if (!ready) {
            CoverSkeleton(modifier = Modifier.fillMaxSize(), corner = corner)
        }
    }
}
