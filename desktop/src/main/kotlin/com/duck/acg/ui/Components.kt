package com.duck.acg.ui


import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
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
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.TextStyle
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
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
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
// 【fix145】导航栏样式（默认白色卡片 / 悬浮底栏）
import com.duck.acg.data.NAV_STYLE_DEFAULT
import com.duck.acg.ui.theme.LocalNavStyle
import com.duck.acg.ui.theme.LocalThemeStyle

val ScreenCorner = 12.dp
val CardCorner = 10.dp
val ChipCorner = 8.dp
val FieldCorner = 14.dp
val ImageCorner = 8.dp
val ButtonCorner = 10.dp

/**
 * 【3.2.12】验证码输入框 + 验证码按钮共用的高度常量（= M3 单行 OutlinedTextField 的**边框可见高度**）。
 *
 * 实测依据（对用户截图逐像素测量，2.75px/dp）：
 *   - App 内所有单行 OutlinedTextField 的**边框可见高度** = 71.0px ≈ 56dp（邮箱/验证码/密码三框一致）
 *   - 带浮动 label 的 M3 OutlinedTextField，**布局盒**比边框高约 8dp（顶部 label 预留区）
 *     所以布局盒高度（≈64dp）≠ 边框高度（≈56dp）
 *
 * 因此：
 *   - 输入框**不做任何高度硬约束**（否则 label 被挤出、边框被压矮，反而显得按钮更高 —— 3.2.11 的坑）
 *   - 按钮高度固定为 56dp，并用 Alignment.Bottom 让按钮底边与输入框边框底边对齐，
 *     于是按钮顶边恰好落在输入框边框顶边 → 视觉上严丝合缝、不会超出。
 */
val OtpFieldHeight = 56.dp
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
fun appFieldShape(): Shape = RoundedCornerShape(5.dp) // 【3.2.8】所有输入框圆角统一为 5dp，与「推荐」按钮一致

@Composable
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
    // 【3.2.12】不再对输入框做任何高度硬约束。
    // 原因：M3 OutlinedTextField 带浮动 label 时，布局盒高度 = 边框高(56dp) + 顶部 label 预留(~8dp)。
    // 一旦用 Modifier.height() 锁死，label 会被挤到与上边框重叠、边框被压矮，
    // 反而让旁边的按钮显得更高（3.2.11 的问题）。
    // 现在改为：输入框保持 M3 自然布局，由 OtpFieldWithButton 用「底部对齐 + 固定高度按钮」来对齐。
    focusedLabelColor: Color? = null
) {
    val style = LocalThemeStyle.current
    val scheme = MaterialTheme.colorScheme
    // 【光标手柄错位修复】继承的 LocalTextStyle 带 lineHeight(24sp)，大于字体自然行高；
    // Compose 默认 LineHeightStyle(Proportional) 会把差值摊进 ascent/descent，
    // 换 Inter（ascent 0.969em > Roboto 0.927em）后 ascent 被撑得更大，
    // 拖动光标的"水滴手柄"锚点随之越过文本区、贴到输入框顶部边框。
    // 显式清掉 lineHeight，让输入框用字体自然行高，光标/手柄/文本回归同一套度量。
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        // 【3.2.12】保持 M3 自然布局（不再 height 硬约束），避免压坏浮动 label
        modifier = modifier,
        textStyle = LocalTextStyle.current.copy(lineHeight = TextUnit.Unspecified),
        enabled = enabled,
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
        isError = isError,
        visualTransformation = visualTransformation,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        singleLine = singleLine,
        minLines = minLines,
        shape = appFieldShape(),
        colors = OutlinedTextFieldDefaults.colors(
            // 【3.2.5】聚焦描边/标签/光标统一改黑色（用户要求：输入框聚焦描边原来是蓝，全部改黑）。
            // 用 onSurface：浅色主题即近黑、深色主题自动转白，深浅模式都清晰可见。
            focusedBorderColor = focusedBorderColor ?: scheme.onSurface,
            unfocusedBorderColor = if (style == THEME_MIUIX) scheme.outline else scheme.outline.copy(alpha = 0.8f),
            errorBorderColor = scheme.error,
            focusedLabelColor = focusedLabelColor ?: focusedBorderColor ?: scheme.onSurface,
            cursorColor = (focusedBorderColor ?: scheme.onSurface),
            focusedContainerColor = Color.Transparent,
            unfocusedContainerColor = Color.Transparent,
            disabledContainerColor = Color.Transparent,
            errorContainerColor = Color.Transparent
        )
    )
}

fun Modifier.scaledClickable(
    onClick: () -> Unit,
    enabled: Boolean = true
): Modifier = this.clickable(enabled = enabled, onClick = onClick)

@Composable
fun Modifier.pressScaleClickable(
    enabled: Boolean = true,
    scaleDown: Float = 0.97f,
    onClick: () -> Unit
): Modifier {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val style = LocalThemeStyle.current
    val material = style == THEME_MATERIAL3
    val ios = style == THEME_IOS
    // M3 交互规范：按压缩放不属于 M3，按压反馈由 ripple（涟漪）承担，M3 下保持原始尺寸
    // iOS 27 液态玻璃：按压使用弹性缩放（spring）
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
        .clickable(
            interactionSource = interaction,
            indication = if (ios) null else ripple(),
            enabled = enabled,
            onClick = onClick
        )
}

/** iOS 风格材质表面：实色/半透明填充 + 微妙高光 + 阴影 + 细边框（无模糊，前景内容绝对清晰） */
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
    // 【字体全局落地】style 参数默认已是 MaterialTheme.typography.bodyLarge（iOS 主题下自带 Inter），
    // 但调用方一旦传入自定义 style 就可能丢失字体族。这里显式再挂一次 fontFamily：
    // iOS 主题 → Inter；其它主题 → 沿用 style 原字体族（null = 不覆盖）。
    val themedFamily =
        if (LocalThemeStyle.current == THEME_IOS) IosFontFamily else style.fontFamily
    Text(
        text = text,
        modifier = modifier,
        color = color,
        fontSize = (size * scale).sp,
        fontWeight = weight,
        textAlign = textAlign,
        maxLines = maxLines,
        overflow = overflow,
        lineHeight = (size * scale * 1.35f).sp,
        style = style.copy(fontFamily = themedFamily)
    )
}

@Composable
fun CaptchaBox(
    verified: Boolean,
    verifying: Boolean,
    error: Boolean,
    onVerify: () -> Unit,
    modifier: Modifier = Modifier
) {
    val border = when {
        error -> MaterialTheme.colorScheme.error
        verified -> MaterialTheme.colorScheme.primary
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
                        color = MaterialTheme.colorScheme.primary
                    )

                    verified -> Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = "已验证",
                        tint = MaterialTheme.colorScheme.primary,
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
        // 【duck.10】iOS 风格也要吃调用方指定的背景，否则灰底页顶部仍是白条。
        IosNavBar(title = title, onBack = null, trailing = actions,
            background = background ?: Color.White.copy(alpha = 0.72f))
        return
    }
    // 【fix166】调用方显式指定背景时优先。排行榜页底色是纯白，顶栏也要纯白，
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
        // 【duck.10】iOS 风格也要吃调用方指定的背景。
        IosNavBar(title = title, onBack = onBack, trailing = actions,
            background = background ?: Color.White.copy(alpha = 0.72f))
        return
    }
    // 【fix148】调用方显式指定背景时优先（如「软件设置」页底图改灰后，顶栏同色，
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

/** iOS 导航栏 */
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
    // 【fix146】显式指定圆角。传 null（默认）时沿用各主题的既有圆角，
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
    if (LocalThemeStyle.current == THEME_IOS) {
        Surface(
            modifier = modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            color = Color.White,
            shadowElevation = 0.dp
        ) {
            content()
        }
        return
    }
    val corner = when (LocalThemeStyle.current) {
        // M3 卡片规范：容器圆角 medium（12dp）
        THEME_MATERIAL3 -> MaterialTheme.shapes.medium
        THEME_MIUIX -> MaterialTheme.shapes.large
        else -> RoundedCornerShape(CardCorner)
    }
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

/**
 * 列表行卡片容器：iOS 主题下为液态玻璃行卡片（白玻璃 + 模糊 + 高光），
 * 其余主题保持原白色圆角卡片（与调用处原有 Surface 视觉一致）。
 */
@Composable
fun AppRowCard(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.surface,
    shape: Shape = RoundedCornerShape(10.dp),
    content: @Composable () -> Unit
) {
    if (LocalThemeStyle.current == THEME_IOS) {
        // 【fix272】iOS 分支原来把圆角写死 10dp、忽略 shape 入参：
        // 调用方传了 8dp，卡片实际还是 10dp，与底下同尺寸的淡红底条对不齐，
        // 左滑时四个角就会露出红边。现在与 M3 分支一致，尊重 shape。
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

/** iOS 27 玻璃 FAB；其余主题保持原 ExtendedFloatingActionButton 外观 */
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

/**
 * 底部导航项。**顺序即位置**，与 [com.duck.acg.ui.screens.MainScreen]
 * 的 pager 页序一一对应，改这里必须同步改那边。
 *
 * 当前布局（用户指定）：
 *   1 首页 —— 番剧（原「影视」页）。开着原来的房子图标，但内容已是番剧目录。
 *   2 下载 —— 下载管理，无变化。
 *   3 收藏 —— 收藏列表（【fix151】原「库」页再改：去掉追番页签，纯收藏，
 *            图标换星星，与「我的追番」入口同语义）。
 *   4 设置 —— 设置，无变化。
 */
val BottomNavItems = listOf(
    NavDestination("首页", Icons.Rounded.Home),
    // 【fix166】「下载」→「排行榜」：图标同步换成奖杯（排行榜语义最直观）。
    NavDestination("排行榜", Icons.Rounded.EmojiEvents),
    // 【fix151】「库」→「收藏」，图标 BookmarkBorder → Star（用户指定星星）。
    NavDestination("收藏", Icons.Rounded.Star),
    NavDestination("我的", Icons.Rounded.Person)
)

/**
 * 底部导航栏占用的【垂直总高度】（不含系统导航栏 inset）：
 *   面板高度 64dp + 上下各 8dp 外边距 = 80dp。
 *
 * 单一数据源：底栏面板高度、内容区预留高度都引用这里，
 * 改一处即可保持两边同步，避免页面内容被底栏挡住。
 */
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

/** iOS 风格开关：轨道灰/绿 + 白色圆形滑块 + 阴影 + 弹簧滑动 */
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
// [打包修复] 补齐 iOS 分支：作者将 BottomNavBar 重命名为 ThemedBottomNav 时，
// 漏掉了原实现中通往 IosLiquidNavBar 的主题分支，此处按原设计补回。
//
// 【fix145】新增「导航栏设置」：
//   · NAV_STYLE_DEFAULT（默认）= 白色卡片底栏，**不悬浮**、**不显示文字标签**，
//     选中态的底色是灰色圆角方块。这是用户要的"白色卡片"效果。
//   · NAV_STYLE_FLOATING（悬浮底栏）= 原来的效果：iOS 主题走液态玻璃胶囊，
//     其它主题走 Material3 NavigationBar（带文字标签）。
//
// 注意：默认模式下**无论什么主题**都走同一套白色卡片实现 —— 用户要的是
// "默认就是白色卡片"，不应该被主题风格影响。
@Composable
fun ThemedBottomNav(
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    // 【fix145】默认样式：白色卡片、不悬浮、无文字。主题无关，直接返回。
    if (LocalNavStyle.current == NAV_STYLE_DEFAULT) {
        FlatWhiteNavBar(
            selectedIndex = selectedIndex,
            onSelect = onSelect,
            modifier = modifier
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

/**
 * 【fix145】「默认」导航栏：白色卡片底栏。
 *
 * 与悬浮底栏的区别（用户明确要求）：
 *   · **不悬浮** —— 是一条贴底的白色实心卡片，不覆盖内容（内容区会预留它的高度）；
 *   · **不显示文字** —— 只有图标，"首页/下载/资源/我的"四个字不显示；
 *   · 选中项的**背景是灰色圆角方块**，圆角 5dp（与「推荐」页签的圆角一致）。
 *
 * 高度沿用 [BottomNavReservedHeight]（80dp）保持与内容预留一致，
 * 其中上下各 8dp 外边距让白色卡片与屏幕边缘留出呼吸感。
 */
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
                    // 【3.4.3】治"四个按钮都延迟"：灰底必须跟手，不能陪页面慢滑。
                    //
                    // 3.4.2 把灰底绑到页面切换的 500ms，用户实测四个按钮点击后
                    // 灰色都"爬"得很慢 → 全延迟。方向纠正：灰色是【点击反馈】，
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
                            // 【fix146】灰色方块高度调矮：原来上下各 8dp（方块高 48dp），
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
                        // 【关键】不渲染 label —— 用户要求"不显示首页/下载/资源/我的这几个字"。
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

/** 【fix145】默认导航栏选中项的灰色底（与 TabSelectedGray 同一色值）。 */
private val BottomNavSelectedGray = Color(0xFFEFF0F3)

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
        // 【文字被裁切修正】调用方常用 Modifier.height(34.dp) 指定矮按钮，
        // 而按钮自身的默认上下 contentPadding 共 24dp，内容区只剩 10dp，
        // 15sp 的文字（约 20dp 行高）会被裁掉/挤出 —— 表现就是「编辑按钮被挡住」。
        // 这里把竖直内边距压到 0：高度完全交给调用方，内容在可用高度内自然居中。
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 0.dp),
        content = content
    )
}

/**
 * iOS 27 液态玻璃主按钮（照抄星辞 btn）：
 * 胶囊形 + 半透明系统蓝 tint 玻璃 + 模糊 + 白色高光描边 + 阴影；
 * 按压时在手指位置出现径向白色光斑（InteractiveHighlight），并伴随弹簧缩放。
 */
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
                    // [iOS 26 玻璃感] ① 顶部受光面：光从上方来，上半部一层渐隐高光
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
                    // ② 底部轻收暗：让胶囊有"厚度"，不再是死板的纯色块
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
                // ③ 按压光斑：手指位置径向亮起（液态玻璃的按压反馈）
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
            // ④ 镜面高光描边：上亮下淡的白描边，iOS 26 玻璃控件标配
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
        // [布局修复] 内容不再强制 fillMaxWidth：否则按钮会被父容器剩余宽度拉伸，
        // 个人信息页的“编辑”小按钮因此排版错乱。需要全宽的调用方自行传 fillMaxWidth。
        // [裁剪修复] 外层固定高度 < 44dp 时（如 34dp 的“编辑”小按钮）自动收缩垂直内边距，
        // 否则 12dp padding + 文字行高会超出按钮被胶囊 clip 裁掉上下笔画
        BoxWithConstraints(contentAlignment = Alignment.Center) {
            val vPad = if (maxHeight == Dp.Infinity || maxHeight >= 44.dp) 12.dp else 0.dp
            // [配色修复] 主按钮为蓝底白字：内容（含图标）强制白色，避免图标继承外部黑色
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

/** iOS 27 液态玻璃次级按钮：白玻璃胶囊 + 系统蓝文字（对应 index.html 的 iOS 次级按钮） */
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
        // [布局修复] 同 IosGlassButton：内容 wrap，按钮不再被剩余宽度拉伸
        // [裁剪修复] 外层固定高度 < 44dp 时自动收缩垂直内边距，避免内容被胶囊 clip 裁剪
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
    /** 卡片最大宽度（默认跟随各主题内置值；横屏窄内容弹窗可收紧）。 */
    maxWidth: Dp? = null,
    /** 紧凑模式：取消左右 40dp 大留白与 17sp 大标题，用于只放少量选项的小弹窗。 */
    compact: Boolean = false,
    /** 【fix194】false = 点外部/返回键一律不响应（只能点按钮）。公告、强制更新用。 */
    cancelable: Boolean = true,
    content: @Composable () -> Unit
) {
    // 每个主题用自己风格的弹窗，不互相串：
    // MIUIX → 小米风白卡片（Surface + 双平铺按钮）
    // iOS  → 玻璃模糊弹窗（iOS 26 观感，不支持着色器的设备自动走降级路径）
    // 默认 / Material3 → M3 风格卡片（版式对齐 material3 AlertDialog）
    // 【3.2.6】三条路径的进出场动画已统一走 DialogPopupShell（Popup + Compose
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
                compact = compact,
                content = content
            )
        }
    }
}

/**
 * iOS 27 弹窗（对应 index.html 效果）：白玻璃卡片 + 模糊 + 大圆角 28 + 阴影；
 * 标题 17sp SemiBold 居中；确认按钮系统蓝 #007AFF；
 * 入场使用弹簧缩放 + 淡入（星辞 dialog 的 spring 动画语义）。
 */
/**
 * 全局"页面图层"登记点：AppRoot 把承载页面内容的 LayerBackdrop 注册到这里，
 * 供弹窗（Popup 同窗口）与底部导航栏采样做【真·高斯模糊】。
 */
// 【桌面版】无玻璃采样，PageBackdrop 恒 null（保留占位以最小化改动）
val LocalPageBackdrop = staticCompositionLocalOf<Any?> { null }

/**
 * 【fix217】"这是侧滑返回时垫在下面的副本层"标记。
 *
 * 背景：侧滑返回要在左边露出真实的上一级页面，实现上把上一页**重新渲染了一份
 * 副本**垫在下面。副本里的 AsyncImage 会重新走一遍 Coil 的 crossfade 淡入
 * （全局开了 crossfade(true)）——观感就是"历史记录会闪一下"。
 *
 * 解决方案：副本层把本标记置为 true，其中的图片组件据此**关闭 crossfade**、
 * 强制走内存缓存同步命中。图片首次加载后常驻内存，副本渲染首帧就有内容，
 * 不再出现"空 → 淡入"的闪烁。
 *
 * 为什么用 CompositionLocal 而不是全局关掉 crossfade：
 * 正常页面的图片保留淡入是好看的（首次加载时更柔和），只有副本层才需要
 * 瞬时命中。全局关会让所有封面加载变生硬，得不偿失。
 */
val LocalIsSideSwipeShadow = staticCompositionLocalOf { false }

/**
 * 【3.2.6】弹窗统一动画外壳 —— MiuixDialog / M3 分支 / IosDialog / 更新进度弹窗共用。
 *
 * 背景（用户反馈）：「弹窗进厂和出厂动画不够流畅，要 120hz，看不到过程」。
 *
 * 根因：MiuixDialog 与 M3 分支走的是平台 `Dialog`（系统窗口动画）——
 *   · Compose 不参与帧生成：动画由系统窗口动画器播放，时长与插值曲线不可控，
 *     帧率也不会因高刷屏而细化；
 *   · 受系统「动画时长缩放」设置影响：被缩到最短时弹窗就是"瞬间出现"，
 *     即用户说的「看不到过程」。
 * iOS 路径虽是 Popup 自控动画，但 spring 用 0.72 欠阻尼会过冲回弹，
 * 配合模糊双渲染，掉帧时观感"一顿一顿"。
 *
 * 方案：三条路径全部收敛到本外壳（Popup + Compose 帧时钟驱动动画）：
 *   · Compose 动画由 withFrameNanos 帧时钟逐帧推进：120Hz 屏自动按物理时间
 *     细化插值，且不受系统动画时长缩放影响，该播多久就播多久；
 *   · 进场：alpha tween 220ms + scale 0.9→1 spring（阻尼比 0.9 近临界阻尼、
 *     无过冲；刚度 500 约 230ms 收敛，前 150ms 完成九成视觉位移）——
 *     快而稳，不像欠阻尼弹簧那样在掉帧时"抖"；
 *   · 出场：alpha→0 / scale→0.94 均 tween 180ms，干净利落不拖尾；
 *   · 返回键 / 点遮罩 / 按钮关闭统一走 animateOutThen：先播退场再执行动作，
 *     dismissing 布尔防重入；动作执行后弹窗仍未卸载（校验失败、清空选择等）
 *     自动淡回原状，绝不留下"看不见但挡住一切"的幽灵弹窗。
 *
 * 遮罩：M3 / MIUIX 传 scrimAlpha 保留原平台 Dialog 的压暗观感；
 * iOS 主题按用户要求（【2.8.2】去掉灰色压暗遮罩）传 0f。
 */
@Composable
internal fun DialogPopupShell(
    onDismissRequest: () -> Unit,
    cancelable: Boolean = true,
    scrimAlpha: Float = 0.4f,
    content: @Composable (
        cardModifier: Modifier,
        animateOutThen: (() -> Unit) -> Unit,
    ) -> Unit,
) {
    val scale = remember { Animatable(0.9f) }
    val alpha = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var dismissing by remember { mutableStateOf(false) }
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

    // Popup 铺满全屏（默认 Popup 是 wrapContent 的）。
    Popup(
        popupPositionProvider = rememberFullScreenPopupPositionProvider(),
        // 【fix194】cancelable=false：返回键/点外部都不走退场回调（弹窗纹丝不动）
        onDismissRequest = if (cancelable) ({ animateOutThen(currentOnDismissRequest) }) else ({ }),
        properties = PopupProperties(focusable = true),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // ① 遮罩层：独立一层单独吃 alpha，不波及卡片（scrimAlpha=0 时不渲染）
            if (scrimAlpha > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = scrimAlpha))
                        .graphicsLayer { this.alpha = alpha.value }
                )
            }
            // ② 内容层：全屏点击捕获（点外部关闭）+ 扣系统栏后垂直居中
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        enabled = cancelable,
                        onClick = { animateOutThen(currentOnDismissRequest) },
                    )
                    // 【垂直居中修正】targetSdk 35 edge-to-edge：Popup 的
                    // fillMaxSize() 拿到的是【含状态栏/导航栏的整屏高度】，直接居中
                    // 会比页面视觉中心偏上；扣掉系统栏内边距后再居中，弹窗才在正中。
                    .windowInsetsPadding(WindowInsets.systemBars),
                contentAlignment = Alignment.Center
            ) {
                content(
                    Modifier.graphicsLayer {
                        scaleX = scale.value
                        scaleY = scale.value
                        this.alpha = alpha.value
                    },
                    animateOutThen
                )
            }
        }
    }
}

/**
 * 【3.2.6】Material3 风格弹窗卡片（AppDialog 默认分支 / 播放器下载选集弹窗共用）。
 * 版式对齐 material3 AlertDialog：24dp 内边距与屏幕留白、标题 headlineSmall
 * （compact 时 titleMedium）、内容区、右下角文字按钮；容器 surface + 6dp
 * 色调层高、最大宽度 560dp（可用 maxWidth 收紧）。
 */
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
    compact: Boolean = false,
    content: @Composable () -> Unit,
) {
    Surface(
        shape = appDialogShape(),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 6.dp,
        shadowElevation = 0.dp,
        modifier = cardModifier
            // 屏幕左右留白 24dp（对齐 M3 规范）
            .padding(horizontal = 24.dp)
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
                        Text(text = dismissLabel, fontWeight = FontWeight.Medium)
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
    /** 【fix194】false = 点外部/返回键不播淡出、不回调（弹窗纹丝不动）。 */
    cancelable: Boolean = true,
    content: @Composable () -> Unit
) {
    // 【3.2.6】进出场动画统一交给 DialogPopupShell（Popup + Compose 帧时钟驱动：
    // 120Hz 自适应逐帧细化、不受系统动画时长缩放影响）；本函数只保留卡片内容。
    // 遮罩：iOS 主题按用户要求（【2.8.2】去掉灰色压暗遮罩）传 0f 不压暗。
    //
    // 【fix137/138】弹窗背景两层开关：
    //   · 弹窗设置（LocalDialogStyle）：「默认」= 白卡+阴影，不做任何采样/模糊；
    //     「高斯模糊」= 走玻璃路径。
    //   · 模糊开关（LocalDialogBlur）：总闸，关掉后即使选了高斯模糊也退白卡。
    @Suppress("UNUSED_VARIABLE")
    val pageBackdrop = LocalPageBackdrop.current
    val blurWanted = LocalDialogStyle.current == DIALOG_STYLE_BLUR && LocalDialogBlur.current
    // 【桌面版】无 RuntimeShader 玻璃路径，恒走白卡
    val blurEnabled = false
    // 【fix139】弹窗设置=「默认」时整卡改版：白卡、标题左上、内容左对齐、
    // 确认按钮右下、圆角与搜索框一致（5dp）——不再沿用 iOS 居中大圆角样式。
    val plainStyle = !blurWanted
    val glassShape = if (plainStyle) RoundedCornerShape(5.dp) else RoundedCornerShape(28.dp)

    // 降级路径的高斯模糊：RenderEffect（API 31+），radius 以像素为单位，
    // 60px ≈ 3x 屏的 20dp，柔化足够又不至于糊成一团。API < 31 时为 null（不模糊）。
    // 【桌面版】无 RenderEffect 降级模糊
    val dialogBlurRenderEffect: RenderEffect? = null

    DialogPopupShell(
        onDismissRequest = onDismissRequest,
        cancelable = cancelable,
        scrimAlpha = 0f,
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
                // 【fix139】「默认」样式无描边（用户要求「没有灰色横线」，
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
                // 【fix138】弹窗设置=「默认」（或模糊总闸关闭）→ 纯白卡片，
                // 不采样页面、不做模糊。【2.8.4】阴影已按用户要求删除，
                // 白卡靠 5dp 圆角 + 白色底与页面区分。
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(Color.White)
                )
            }

            // ---- 内容层 ----
            // 【fix139】「默认」样式 = 全新版式（标题左上 / 内容左对齐 / 右下黑按钮 /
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
                            horizontalArrangement = Arrangement.End,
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
                                        color = Color(0xFF8A8A6E),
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
                                        // 【3.2.6】确认按钮先播退场动画再回调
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
                            // 【隐藏水滴拖动柄】弹窗内的输入框把手柄颜色设为透明：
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
                                        color = Color(0xFF007AFF),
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
                                        // 【3.2.6】确认按钮先播退场动画（淡出+收缩）再执行业务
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

/** 让 Popup 铺满整屏（默认 Popup 是 wrapContent 的）。 */
@Composable
internal fun rememberFullScreenPopupPositionProvider(): PopupPositionProvider =
    remember {
        object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: IntRect,
                windowSize: IntSize,
                layoutDirection: LayoutDirection,
                popupContentSize: IntSize,
            ): IntOffset = IntOffset.Zero
        }
    }

/**
 * 【3.2.6】MIUIX 主题弹窗：小米风白卡片（Surface + 16dp 圆角 + 投影 + 双平铺按钮）。
 *
 * 进出场动画走 DialogPopupShell（与另两条路径统一）：原平台 Dialog 的系统窗口
 * 动画不可控（受系统动画时长缩放影响、高刷屏不细化），已换 Popup + Compose
 * 帧时钟驱动弹簧，详见 DialogPopupShell 注释。
 */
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
    /** 【fix194】false = 点外部/返回键不触发关闭回调。 */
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
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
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
    IconButton(
        onClick = onClick,
        modifier = modifier.size(48.dp),
        colors = if (filled) {
            IconButtonDefaults.filledIconButtonColors()
        } else {
            IconButtonDefaults.iconButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    ) {
        Icon(imageVector = icon, contentDescription = contentDescription)
    }
}

/**
 * 【3.2.5】下载管理空态专属图标：无背景 · iOS 描边风。
 *
 * 无背景纯描边下载图标，取 iOS SF Symbol 的描边观感——
 * 均匀圆头的细线条、圆润对称、笔触干净（近黑主色，深色模式自动转白），
 * 比平台默认 Download 图标更精致。
 * 箭头带 ±3dp 轻微浮动（无限往复），Compose 帧时钟驱动、120Hz 自适应。
 */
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
        val ink = MaterialTheme.colorScheme.onSurface
        val float by rememberInfiniteTransition(label = "dlEmpty").animateFloat(
            initialValue = -3f,
            targetValue = 3f,
            animationSpec = infiniteRepeatable(
                animation = tween(1200, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "dlEmptyFloat"
        )
        Canvas(modifier = Modifier.size(92.dp)) {
            val cx = size.width / 2f
            val strokeW = 5.5.dp.toPx() // iOS 描边偏细、精致
            val oy = float.dp.toPx() // 箭头浮动偏移（托盘不动）
            val tip = 52.dp.toPx() + oy
            val line = ink.copy(alpha = 0.9f)
            // 箭杆
            drawLine(
                line,
                start = Offset(cx, 26.dp.toPx() + oy),
                end = Offset(cx, tip),
                strokeWidth = strokeW,
                cap = StrokeCap.Round
            )
            // 双翼（45°，圆头收于杆端）
            val wing = 12.dp.toPx()
            drawLine(line, Offset(cx - wing, tip - wing), Offset(cx, tip), strokeW, StrokeCap.Round)
            drawLine(line, Offset(cx + wing, tip - wing), Offset(cx, tip), strokeW, StrokeCap.Round)
            // 托盘：水平圆头横线（不随箭头浮动）
            drawLine(
                line,
                start = Offset(cx - 19.dp.toPx(), 70.dp.toPx()),
                end = Offset(cx + 19.dp.toPx(), 70.dp.toPx()),
                strokeWidth = strokeW,
                cap = StrokeCap.Round
            )
        }
        Spacer(Modifier.height(14.dp))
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
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.28f),
            modifier = Modifier.size(64.dp)
        )
        Spacer(Modifier.height(12.dp))
        AppText(
            text = title,
            size = 15f,
            weight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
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
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(ImageCorner)
    // 【fix180】data: URI 要先解码成字节再交给 Coil。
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
        // 【fix217】侧滑副本层里关闭 crossfade：头像在侧滑返回时会跟着"闪一下"，
        // 原因是副本重渲染让 Coil 又走了一遍淡入。副本层强制缓存同步命中。
        val shadowLayer = LocalIsSideSwipeShadow.current
        coil3.compose.AsyncImage(
            model = model,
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

/**
 * 【fix180】把 `data:<mime>;base64,<payload>` 解成原始字节。
 *
 * 解析失败返回 null，调用方会退回把原字符串交给 Coil（至少不会崩）。
 */
private fun decodeDataUriToBytes(dataUri: String): ByteArray? = try {
    val comma = dataUri.indexOf(',')
    if (comma <= 0 || !dataUri.substring(0, comma).contains("base64")) {
        null
    } else {
        java.util.Base64.getDecoder().decode(dataUri.substring(comma + 1))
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


/**
 * 【3.2.10】验证码输入框 + 右侧「发送/获取验证码」按钮的统一组合。
 *
 * 为什么需要这个组件（用户连续反馈「按钮超出输入框」「一高一低」）：
 * M3 的 OutlinedTextField 在带浮动 label 时，实际渲染高度由内容+label 预留共同决定，
 * 既不等于写死的 56dp，也不等于 IntrinsicSize.Min 取到的固有高度（含 label 预留，偏大）。
 * 所以任何「手写 dp」或「手取 intrinsic」的做法都会在某些主题/字号下错位，
 * 导致按钮比输入框高、往下溢出、视觉上「拆出输入框」。
 *
 * 这里改成：运行时用 onGloballyPositioned 实测输入框的真实高度，
 * 再把该高度原样套给按钮 —— 两者永远像素级等高，且不会超出。
 *
 * @param field 输入框内容（调用方自行传入 AppTextField / IosAuthField 等）
 * @param buttonLabel 按钮文字
 * @param buttonEnabled 按钮可用状态（不可用时显示为灰色半透明）
 * @param onButtonClick 点击回调
 * @param cornerRadius 按钮圆角，默认 5dp（与「推荐」按钮 CategoryTabRow 一致）
 */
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
    Row(
        modifier = modifier.fillMaxWidth(),
        // 【3.2.12】底部对齐：
        // M3 带浮动 label 的输入框，其布局盒比边框高出的那部分（顶部 label 预留区）位于**上方**，
        // 边框底边始终与布局盒底边重合。因此用 Bottom 对齐 + 按钮固定 56dp，
        // 按钮顶边恰好落在输入框边框顶边 → 严丝合缝，既不超出也不一高一低。
        verticalAlignment = Alignment.Bottom
    ) {
        // 输入框：weight 占左侧剩余宽度；不做任何高度硬约束（保护浮动 label）
        field(Modifier.weight(1f))
        Spacer(Modifier.width(10.dp))
        // 按钮：与输入框使用**同一个**高度常量，二者必然像素级等高
        if (customButton != null) {
            customButton(OtpFieldHeight)
        } else {
            Box(
                modifier = Modifier
                    .height(OtpFieldHeight)
                    .clip(RoundedCornerShape(cornerRadius))
                    .background(Color(0xFF1C1C1E).copy(alpha = if (buttonEnabled) 1f else disabledAlpha))
                    .clickable(enabled = buttonEnabled) { onButtonClick() }
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.Center
            ) {
                // 【3.3.6】定宽占位（幽灵文本）：按钮文案在「获取验证码 /
                // 发送中 / 重新发送(60s)」间切换，逐秒变化的数字会让按钮
                // 宽一点窄一点（用户明确要求全程固定）。用最宽状态的同式样
                // 文本（13.sp Medium）透明占位，容器宽度恒等于最宽文案。
                Text(
                    text = "重新发送(60s)",
                    color = Color.Transparent,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1
                )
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
