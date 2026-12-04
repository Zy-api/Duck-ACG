package com.duck.acg.ui.screens

import android.util.Patterns
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.duck.acg.AppViewModel
import com.duck.acg.R
import com.duck.acg.data.THEME_IOS
import com.duck.acg.data.THEME_MATERIAL3
import com.duck.acg.ui.AppDialog
import com.duck.acg.ui.AppText
import com.duck.acg.ui.AppTextField
import com.duck.acg.ui.BackTopBar
import com.duck.acg.ui.OtpFieldHeight
import com.duck.acg.ui.OtpFieldWithButton
import com.duck.acg.ui.ThemedButton
import com.duck.acg.ui.theme.EmphasizedWeight
import com.duck.acg.ui.theme.IosFontFamily
import com.duck.acg.ui.theme.IosPrimary
import com.duck.acg.ui.theme.LocalFontScale
import com.duck.acg.ui.theme.LocalThemeStyle
import kotlinx.coroutines.delay

// 登录/注册页统一强调色。
//
// - [AuthAccentBlue] 取自「视频投屏」入口底色 `Color(0xFF0A84FF)`——
// 用户要求「登录注册按钮和发送验证码按钮颜色改成视频投屏按钮那种蓝色」。
// 注意它与默认主题主色 LightPrimary(#1A73E8)、MIUIX 主色(#0D84FF) 均不同，
// 是 iOS 系统蓝，故单独定义而不改主题令牌。
// - [AuthAccentBlack] 用户要求「点中输入框描边的蓝色改成黑色」且「字也要变成黑色」，
// 同时作用于聚焦描边与上浮标签。
// - [AuthButtonCorner] 与「推荐」按钮同款圆角（ButtonCorner = 5dp），
// 用户要求「改成方形圆角，圆角度要和推荐按钮圆角度一样」。
private val AuthAccentBlue = Color(0xFF0A84FF)
private val AuthAccentBlack = Color(0xFF1C1C1E)
private val AuthButtonCorner = RoundedCornerShape(5.dp)

// 登录/注册页校验错误红。
//
// 用户要求单独调整登录页的校验红：先 #E5484D 偏深、再 #FF5A5F 又像旧红，
// 最终取 Material 标准错误红 Red 400 #EF5350（正常、不荧光、不发暗）。
// 错误文案、输入框描边、密码强度「弱」档统一用它，
// 不牵动下载删除等其它页面的红色。
private val AuthErrorRed = Color(0xFFEF5350)

// 扫码登录入口行上下的留白高度（上下必须一致）。
//
// 用户要求：「扫码登录按钮太靠下了太挨着输入框了，扫码登录按钮上下间距要一样，
// 上面留白太多了」。
// - 原来上方 32dp、下方 0dp（直接贴着账号输入框）→ 视觉上这一行"掉"在输入框上；
// - 现在上下各 16dp，这一行正好居于两段留白之间。
private val QrEntryGap = 16.dp

/**
 * 登录/注册页密码显隐图标（用户定制）：
 * - 固定一个睁眼图标，不要斜杠；只靠颜色区分状态。
 * - 显示密码：黑色；隐藏密码：灰色，颜色渐变过渡。
 * - 点击区无涟漪、图标无缩放。
 */
@Composable
private fun PasswordVisibilityIcon(
    showPassword: Boolean,
    onClick: () -> Unit,
    grayTint: Color
) {
    val animatedTint by animateColorAsState(
        targetValue = if (showPassword) AuthAccentBlack else grayTint,
        animationSpec = tween(320, easing = FastOutSlowInEasing),
        label = "eyeTint"
    )
    Box(
        modifier = Modifier
            .size(40.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Rounded.Visibility,
            contentDescription = if (showPassword) "隐藏密码" else "显示密码",
            tint = animatedTint,
            modifier = Modifier.size(22.dp)
        )
    }
}

@Composable
private fun AuthField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    error: String?,
    modifier: Modifier = Modifier,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Next,
    isPassword: Boolean = false,
    showPassword: Boolean = false,
    onTogglePassword: (() -> Unit)? = null
) {
    if (LocalThemeStyle.current == THEME_IOS) {
        // iOS 风：浮动标签胶囊输入框（无描边、灰色填充、聚焦蓝色描边）
        IosAuthField(
            value = value,
            onValueChange = onValueChange,
            label = label,
            error = error,
            modifier = modifier,
            keyboardType = keyboardType,
            imeAction = imeAction,
            isPassword = isPassword,
            showPassword = showPassword,
            onTogglePassword = onTogglePassword
        )
        return
    }
    Column(modifier = modifier.fillMaxWidth()) {
        AppTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.fillMaxWidth(),
            label = label,
            singleLine = true,
            isError = error != null,
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = imeAction),
            visualTransformation = if (isPassword && !showPassword) {
                PasswordVisualTransformation()
            } else {
                VisualTransformation.None
            },
            // 聚焦时描边与上浮标签都由蓝转黑（用户要求）
            focusedBorderColor = AuthAccentBlack,
            focusedLabelColor = AuthAccentBlack,
            // 登录/注册页专属错误红（见 AuthErrorRed 说明）
            errorColor = AuthErrorRed,
            trailingIcon = if (isPassword && onTogglePassword != null) {
                {
                    PasswordVisibilityIcon(
                        showPassword = showPassword,
                        onClick = onTogglePassword,
                        grayTint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else null
        )
        if (error != null) {
            AppText(
                text = error,
                size = 12f,
                color = AuthErrorRed,
                // 左对齐输入框边缘、撑满宽度防止超出（用户要求）。
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
            )
        }
    }
}

// 密码强度指示器。
//
// 4 段横条 + 强度文案，弱(红) / 中(橙) / 较强(黄绿) / 强(绿)。
// 评分规则（满分 5 分，映射到 4 档）：
// - 长度 ≥ 6            +1
// - 长度 ≥ 10           +1
// - 同时含大小写字母     +1
// - 含数字              +1
// - 含特殊符号          +1
// 0 分不显示（空密码时隐藏），1~2 分为「弱」，3 分为「中」，4 分为「较强」，5 分为「强」。
//
// 动画（用户要求：进场出厂都要有、不能太快、要流畅丝滑，
// 由红变绿的过程——就是变颜色那个长条——要流畅）：
// - 显隐：空密码不再直接 return（那样就没有退场动画了），整块交给
// AnimatedVisibility —— 淡入 + 高度自顶部展开 / 淡出 + 高度收起，
// 240/280ms + FastOutSlowInEasing，节奏舒缓不抢戏。
// - 变色：主色用 animateColorAsState 在四档颜色间插值（400ms +
// FastOutSlowInEasing），等级变化时长条与文案是连续渐变过去的，
// 不再红绿硬跳。
@Composable
private fun PasswordStrengthMeter(
    password: String,
    modifier: Modifier = Modifier
) {
    var score = 0
    if (password.length >= 6) score++
    if (password.length >= 10) score++
    if (password.any { it.isLowerCase() } && password.any { it.isUpperCase() }) score++
    if (password.any { it.isDigit() }) score++
    if (password.any { !it.isLetterOrDigit() }) score++

    val level = when {
        score <= 2 -> 1
        score == 3 -> 2
        score == 4 -> 3
        else -> 4
    }
    val label = when (level) {
        1 -> "弱"
        2 -> "中"
        3 -> "较强"
        else -> "强"
    }
    val targetColor = when (level) {
        1 -> AuthErrorRed
        2 -> Color(0xFFF76B15)
        3 -> Color(0xFFB5CC18)
        else -> Color(0xFF30A46C)
    }

    AnimatedVisibility(
        visible = password.isNotEmpty(),
        enter = fadeIn(animationSpec = tween(240, easing = FastOutSlowInEasing)) +
            expandVertically(
                animationSpec = tween(280, easing = FastOutSlowInEasing),
                expandFrom = Alignment.Top
            ),
        exit = fadeOut(animationSpec = tween(200, easing = FastOutSlowInEasing)) +
            shrinkVertically(
                animationSpec = tween(240, easing = FastOutSlowInEasing),
                shrinkTowards = Alignment.Top
            ),
        modifier = modifier.fillMaxWidth()
    ) {
        // 主色平滑过渡：四档颜色间连续插值，长条与文案一起渐变
        val color by animateColorAsState(
            targetValue = targetColor,
            animationSpec = tween(durationMillis = 400, easing = FastOutSlowInEasing),
            label = "strengthColor"
        )
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                repeat(4) { i ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(if (i < level) color else color.copy(alpha = 0.18f))
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            AppText(
                text = "密码强度：$label",
                size = 12f,
                color = color
            )
        }
    }
}

// iOS 风格输入框：Material3 官方 [OutlinedTextField] 缺口轮廓（Notched Outline）。
//
// 为什么用官方组件上一版手搓缺口描边失败两次：
// 1.  描边只画在内层文字区，眼睛图标被甩到框外；
// 2.  浮动标签上浮量算错，标签飞出框外被裁。
// M3 的 OutlinedTextField 自带经过验证的缺口轮廓实现——
// 聚焦/有内容时，label 自动缩小并上浮骑在描边上，描边在文字处断开。
//
// iOS 风格皮肤参数：
// - 12dp 圆角、透明填充（透明才能看见缺口）
// - 聚焦边框 1.5dp 系统蓝 #007AFF、标签同色
// - 未聚焦边框系统灰、标签 systemGray
// - 眼睛图标通过 trailingIcon 传入（在框内，不会跑出去）
@OptIn(ExperimentalMaterial3Api::class) // ContainerBox 为实验性 API
@Composable
private fun IosAuthField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    error: String?,
    modifier: Modifier = Modifier,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Next,
    isPassword: Boolean = false,
    showPassword: Boolean = false,
    onTogglePassword: (() -> Unit)? = null,
    // 是否在输入框下方渲染错误文字。注册页验证码框传 false：
    // OtpFieldWithButton 实测的是本组件整个布局盒高度，若错误文字画在内部，
    // 错误一出现按钮就被拉高、底部延伸到错误文字位置（用户反馈「按钮太高」）。
    // 关掉后错误文字由调用方画在按钮行之外，按钮高度只跟描边盒走。
    showErrorText: Boolean = true
) {
    val scheme = MaterialTheme.colorScheme
    val dark = isSystemInDarkTheme()
    val hasError = error != null
    // iOS 系统灰阶
    val unfocusedBorder = if (dark) Color(0x66EBEBF5) else Color(0x663C3C43)
    val labelHint = if (dark) Color(0x99EBEBF5) else Color(0x993C3C43)
    // 聚焦态：描边与上浮标签统一转黑（用户要求），错误态仍保留红
    val focusAccent = if (hasError) AuthErrorRed else AuthAccentBlack
    // 三态边框颜色集中一处，DecorationBox 与 ContainerBox 共用
    val otfColors = OutlinedTextFieldDefaults.colors(
        focusedBorderColor = focusAccent,
        unfocusedBorderColor = unfocusedBorder,
        errorBorderColor = AuthErrorRed,
        focusedLabelColor = focusAccent,
        unfocusedLabelColor = labelHint,
        errorLabelColor = AuthErrorRed,
        cursorColor = focusAccent,
        // 透明容器：缺口轮廓必须透出底色才看得出「断开」
        focusedContainerColor = Color.Transparent,
        unfocusedContainerColor = Color.Transparent,
        errorContainerColor = Color.Transparent,
        disabledContainerColor = Color.Transparent
    )

    Column(modifier = modifier.fillMaxWidth()) {
        // 未聚焦描边加粗到与聚焦一致（用户要求「未选中输入框边框描边很细，
        // 改成和选中时的描边一样粗」）。
        // M3 String 版 OutlinedTextField 的描边粗细写死（聚焦 2dp / 未聚焦 1dp），
        // 无法从外部改；改用官方 DecorationBox + ContainerBox 自绘容器，
        // 粗细显式传参（官方文档推荐的自定义边框做法），缺口轮廓由 DecorationBox 保留。
        val interactionSource = remember { MutableInteractionSource() }
        // DecorationBox 没有 modifier 参数，用 Box 承载布局约束；
        // innerTextField 加 heightIn(min = 32dp)：12dp 上下 padding + 32dp 文本区
        // = 56dp，与原先 M3 OutlinedTextField 的布局盒等高 —— 修复 3.5.3 改造后
        // 输入框变矮、导致「获取验证码」按钮（OtpFieldWithButton 底部对齐）错位的问题。
        Box(modifier = Modifier.fillMaxWidth()) {
        OutlinedTextFieldDefaults.DecorationBox(
            value = value,
            innerTextField = {
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    // 输入框改小：与 AppTextField 统一 48dp
                    modifier = Modifier.fillMaxWidth().heightIn(min = 24.dp),
                    // 光标手柄错位修复清掉继承的 lineHeight，让文本用字体自然度量
                    textStyle = LocalTextStyle.current.copy(
                        fontSize = 17.sp,
                        lineHeight = TextUnit.Unspecified,
                        fontFamily = IosFontFamily,
                        color = scheme.onSurface
                    ),
                    singleLine = true,
                    visualTransformation = if (isPassword && !showPassword) {
                        PasswordVisualTransformation()
                    } else {
                        VisualTransformation.None
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = imeAction),
                    interactionSource = interactionSource,
                    cursorBrush = SolidColor(focusAccent)
                )
            },
            enabled = true,
            // 不做任何高度硬约束：带浮动 label 时锁高会挤坏 label。
            singleLine = true,
            visualTransformation = if (isPassword && !showPassword) {
                PasswordVisualTransformation()
            } else {
                VisualTransformation.None
            },
            interactionSource = interactionSource,
            isError = hasError,
            label = {
                Text(
                    text = label,
                    fontFamily = IosFontFamily,
                    fontWeight = FontWeight.Medium
                )
            },
            trailingIcon = if (isPassword && onTogglePassword != null) {
                {
                    // 密码显隐图标：灰↔黑渐变 + 斜杠慢速划过，点击无涟漪、图标无缩放
                    PasswordVisibilityIcon(
                        showPassword = showPassword,
                        onClick = onTogglePassword,
                        grayTint = labelHint
                    )
                }
            } else null,
            colors = otfColors,
            container = {
                OutlinedTextFieldDefaults.ContainerBox(
                    enabled = true,
                    isError = hasError,
                    interactionSource = interactionSource,
                    colors = otfColors,
                    shape = RoundedCornerShape(5.dp),
                    // 聚焦 / 未聚焦统一 2dp：与选中态一样粗
                    focusedBorderThickness = 2.dp,
                    unfocusedBorderThickness = 2.dp
                )
            }
        )
        }
        if (showErrorText && error != null) {
            AppText(
                text = error,
                size = 12f,
                color = AuthErrorRed,
                // 左对齐输入框边缘、撑满宽度防止超出（用户要求）。
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
            )
        }
    }
}

// 登录/注册页统一的按压回弹参数。
//
// 视觉目标：按下时缓缓压下去，松手后慢慢弹回来，避免一瞬间的机械感。
// - 按下：150ms 压到 0.94（80ms 太快，像闪一下；150ms 更接近标准按压节奏）。
// - 松手：如果短按没压到位，用 120ms 补压到位，再用欠阻尼 + 低刚度
//   spring 缓慢归位（约 1.1s，带轻微过冲）。
// - "按下/抬起"与"极快点击兜底"拆成两个 LaunchedEffect：一次点击里
//   pressed 和 onClick 会先后触发重组，如果放在同一个 effect，弹簧会被
//   重启两次（重启清零速度），看起来像卡一下再弹。
private const val AuthPressScale = 0.94f
private const val AuthPressDownMs = 150
private const val AuthPressCatchUpMs = 120

@Composable
private fun Modifier.authPressBounceClickable(
    enabled: Boolean = true,
    onClick: () -> Unit
): Modifier {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    var interacted by remember { mutableStateOf(false) }
    // 点击计数：极端快速点击可能在一帧内按下又抬起，pressed 收不到，
    // 靠 tapTick 兜底再补一次完整动画。
    var tapTick by remember { mutableIntStateOf(0) }
    val scale = remember { Animatable(1f) }

    LaunchedEffect(pressed) {
        if (pressed && enabled) {
            interacted = true
            scale.animateTo(
                AuthPressScale,
                tween(AuthPressDownMs, easing = FastOutSlowInEasing)
            )
        } else if (interacted) {
            // 短按补压：保证每次点击都有一轮完整、看得见的按压反馈。
            if (scale.value > AuthPressScale + 0.005f) {
                scale.animateTo(
                    AuthPressScale,
                    tween(AuthPressCatchUpMs, easing = FastOutSlowInEasing)
                )
            }
            // 慢回弹：欠阻尼（轻微过冲）+ 低刚度，弹簧式缓慢归位。
            scale.animateTo(
                1f,
                androidx.compose.animation.core.spring(
                    dampingRatio = 0.55f,
                    stiffness = 90f,
                    visibilityThreshold = 0.001f
                )
            )
        }
    }

    // 兜底：pressed 完全没被观察到时（极快点击），补一次按下 + 回弹。
    // 其它情况交给上面的 effect，避免同一轮动画被重复启动。
    LaunchedEffect(tapTick) {
        if (tapTick == 0 || !enabled) return@LaunchedEffect
        if (scale.value < 0.999f || scale.isRunning) return@LaunchedEffect
        interacted = true
        scale.animateTo(
            AuthPressScale,
            tween(AuthPressDownMs, easing = FastOutSlowInEasing)
        )
        scale.animateTo(
            1f,
            androidx.compose.animation.core.spring(
                dampingRatio = 0.55f,
                stiffness = 90f,
                visibilityThreshold = 0.001f
            )
        )
    }
    return this
        .clickable(
            interactionSource = interaction,
            // 去掉 ripple：用户要求「点击登录按钮背景不要变成浅灰色」。
            indication = null,
            enabled = enabled,
            onClick = {
                interacted = true
                tapTick++
                onClick()
            }
        )
        // 缩放只作用于绘制，不改变点击命中区域。
        .graphicsLayer {
            scaleX = scale.value
            scaleY = scale.value
        }
}

// 登录/注册页主按钮：方形圆角 + 蓝色 #0A84FF。
//
// 为什么不直接复用 [ThemedButton]：ThemedButton 的圆角来自 `appButtonShape()`，
// 在默认主题下是 5dp（符合要求），但底色走 MaterialTheme 的 primary（#1A73E8），
// 与「视频投屏」那种蓝不一致。这里自绘以精确控制底色，且不影响其它页面的按钮。
// 按压反馈：无涟漪，只保留慢速回弹的缩放。
@Composable
private fun AuthPrimaryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    background: Color = AuthAccentBlue,
    disabledBackground: Color? = null,
    content: @Composable RowScope.() -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .authPressBounceClickable(enabled = enabled, onClick = onClick)
            .clip(AuthButtonCorner)
            .background(if (enabled) background else (disabledBackground ?: scheme.surfaceContainerHigh))
            .padding(horizontal = 24.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
        content = content
    )
}

// 登录/注册按钮下方的「同意协议」勾选行。
// 勾选框：圆角方形、浅灰描边；勾选后黑色背景 + 白色对勾（带平滑过渡动画，不再瞬间跳变）。
// 协议名《用户协议》《隐私政策》为黑色且可点击，点开查看协议正文。
@Composable
private fun AgreementCheckBox(
    checked: Boolean,
    onToggle: () -> Unit,
    onOpenTerms: () -> Unit,
    onOpenPrivacy: () -> Unit
) {
    // 背景色 / 边框色用动画插值，勾选框由浅灰描边平滑过渡到黑底。
    val bgColor by animateColorAsState(
        targetValue = if (checked) Color(0xFF1C1C1E) else Color.Transparent,
        animationSpec = tween(220, easing = FastOutSlowInEasing),
        label = "agreementBoxBg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (checked) Color(0xFF1C1C1E) else Color(0xFFC7C7CC),
        animationSpec = tween(220, easing = FastOutSlowInEasing),
        label = "agreementBoxBorder"
    )
    val gray = MaterialTheme.colorScheme.onSurfaceVariant
    val black = Color(0xFF1C1C1E)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(17.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(bgColor)
                .border(
                    width = 1.5.dp,
                    color = borderColor,
                    shape = RoundedCornerShape(4.dp)
                )
                .clickable(onClick = onToggle),
            contentAlignment = Alignment.Center
        ) {
            androidx.compose.animation.AnimatedVisibility(
                visible = checked,
                enter = fadeIn(animationSpec = tween(180)) + scaleIn(
                    initialScale = 0.6f,
                    animationSpec = tween(180)
                ),
                exit = fadeOut(animationSpec = tween(120)) + scaleOut(
                    targetScale = 0.6f,
                    animationSpec = tween(120)
                )
            ) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(13.dp)
                )
            }
        }
        Spacer(Modifier.width(7.dp))
        AppText(text = "我已阅读并同意", size = 12f, color = gray,
            modifier = Modifier.clickable { onToggle() })
        AppText(text = "《用户协议》", size = 12f, color = black,
            modifier = Modifier.clickable { onOpenTerms() })
        AppText(text = "和", size = 12f, color = gray,
            modifier = Modifier.clickable { onToggle() })
        AppText(text = "《隐私政策》", size = 12f, color = black,
            modifier = Modifier.clickable { onOpenPrivacy() })
    }
}

// 未勾选协议就点登录/注册时的提示弹窗；确认按钮即「同意协议」。
@Composable
private fun AgreementTipDialog(
    onDismiss: () -> Unit,
    onAgree: () -> Unit
) {
    AppDialog(
        onDismissRequest = onDismiss,
        title = "请先同意协议",
        confirmLabel = "同意协议",
        onConfirm = onAgree,
        confirmColor = Color(0xFF1C1C1E),
        dismissLabel = "取消",
        onDismiss = onDismiss
    ) {
        AppText(
            text = "请阅读并同意《用户协议》和《隐私政策》后再继续。",
            size = 14f,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

// 协议正文查看页：顶部栏直接复用 App 通用 BackTopBar —— 返回按钮的颜色、
// 大小、字重、按压反馈与 App 内其它页面完全一致（用户要求"和之前一样"）。
// 顶部中间是协议名称，正文可滚动。供登录/注册页点击《用户协议》《隐私政策》后打开。
@Composable
private fun AgreementViewer(
    title: String,
    body: String,
    onBack: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .windowInsetsPadding(WindowInsets.statusBars)
    ) {
        BackTopBar(title = title, onBack = onBack, background = MaterialTheme.colorScheme.surface)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
        ) {
            Spacer(Modifier.height(12.dp))
            AppText(
                text = body,
                size = 15f,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Justify,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}

// 协议页进出场动画包装，与 App 页面转场一致：从右侧推入、向右滑出。
// name 为 null 时渲染空占位，保证关闭协议页时出场动画能完整播放。
@Composable
private fun AnimatedAgreementViewer(
    name: String?,
    onBack: () -> Unit
) {
    AnimatedContent(
        targetState = name,
        transitionSpec = {
            val spec = tween<IntOffset>(420, easing = CubicBezierEasing(0.32f, 0.72f, 0f, 1f))
            (slideInHorizontally(spec) { it } + fadeIn(tween(260)))
                .togetherWith(slideOutHorizontally(spec) { it } + fadeOut(tween(200)))
        },
        label = "agreementViewer"
    ) { title ->
        if (title != null) {
            AgreementViewer(
                title = title,
                body = if (title == "用户协议") TERMS_TEXT else PRIVACY_POLICY_TEXT,
                onBack = onBack
            )
        } else {
            Box(Modifier.fillMaxSize().background(Color.Transparent))
        }
    }
}

// iOS 风登录/注册页顶部品牌标识：圆角方形应用图标 + 应用名 + 副标题。
@Composable
private fun IosAuthHeader(title: String, subtitle: String) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // 品牌图标：直接使用应用图标原图（auth_brand.png，不做任何裁切）
        Image(
            painter = painterResource(R.drawable.auth_brand),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(84.dp)
                .shadow(
                    elevation = 14.dp,
                    shape = RoundedCornerShape(22.dp),
                    clip = false,
                    ambientColor = IosPrimary.copy(alpha = 0.28f),
                    spotColor = IosPrimary.copy(alpha = 0.28f)
                )
                .clip(RoundedCornerShape(22.dp))
        )
        Spacer(Modifier.height(16.dp))
        AppText(text = title, size = 26f, weight = EmphasizedWeight, color = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.height(6.dp))
        AppText(text = subtitle, size = 14f, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// iOS 风格「获取验证码」按钮：与输入框等高、与默认按钮同宽规格
// （padding 12dp + 13sp Medium），按压回弹与登录/注册主按钮同款。
@Composable
private fun IosOtpButton(
    label: String,
    enabled: Boolean = true,
    // 高度由 OtpFieldWithButton 传入（运行时实测输入框高度），保证像素级等高
    height: Dp = OtpFieldHeight,
    onClick: () -> Unit
) {
    val pill = AuthButtonCorner
    Box(
        modifier = Modifier
            .height(height)
            .authPressBounceClickable(enabled = enabled, onClick = onClick)
            .clip(pill)
            .background(if (enabled) AuthAccentBlack else AuthAccentBlack.copy(alpha = 0.35f))
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = Color.White,
            fontFamily = IosFontFamily,
            maxLines = 1
        )
    }
}

// 登录/注册页统一大背景：近白 → 浅雾蓝的柔和竖向渐变，顶部偏亮、底部略沉，
// 再叠两团几乎看不见的蓝色/紫蓝光晕，避免整屏一块纯色显得「脏」。
// iOS 主题与默认主题现在共用这一套底色，登录/注册观感一致。
private val AuthBgTop = Color(0xFFF9FBFF)
private val AuthBgBottom = Color(0xFFEAEFFA)

private fun Modifier.authSoftBackground(): Modifier = drawBehind {
    drawRect(Brush.verticalGradient(listOf(AuthBgTop, AuthBgBottom)))
    // 右上：淡蓝光晕
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color(0xFF4C8DFF).copy(alpha = 0.10f), Color.Transparent),
            center = Offset(size.width * 0.95f, size.height * 0.04f),
            radius = size.width * 0.95f
        )
    )
    // 左下：淡紫蓝光晕
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(Color(0xFF8E7CFF).copy(alpha = 0.07f), Color.Transparent),
            center = Offset(size.width * 0.02f, size.height * 0.98f),
            radius = size.width * 0.95f
        )
    )
}

@Composable
fun LoginScreen(
    vm: AppViewModel,
    onLoginSuccess: () -> Unit,
    onOpenRegister: () -> Unit,
    // 协议正文页开着时，返回只关协议页（不弹整屏回到「我的」）。
    layeredBack: MutableState<(() -> Boolean)?>? = null
) {
    val lastAccount by vm.lastAccount.collectAsState()
    var account by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }

    LaunchedEffect(lastAccount) {
        if (account.isBlank() && lastAccount.isNotBlank()) account = lastAccount
    }
    var showPassword by remember { mutableStateOf(false) }
    var accountError by remember { mutableStateOf<String?>(null) }
    var passwordError by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    var agreed by remember { mutableStateOf(false) }
    var showAgreeDialog by remember { mutableStateOf(false) }
    // 协议查看页：null=不显示，否则为协议名称（用户协议/隐私政策）
    var viewingAgreement by remember { mutableStateOf<String?>(null) }
    // 协议页开着时向 SwipeBackBox 注册"分层返回"：侧滑先关协议页。
    // 用 SideEffect 同步注册（不能用 LaunchedEffect——它延迟一帧，用户开页后
    // 立刻侧滑时槽位还没注册，会直接弹整屏回到「我的」）。
    SideEffect {
        layeredBack?.value = if (viewingAgreement != null) {
            { viewingAgreement = null; true }
        } else null
    }
    DisposableEffect(Unit) { onDispose { layeredBack?.value = null } }
    // 系统返回键兜底：协议页开着时先关协议页（侧滑走上面的 layeredBack）。
    BackHandler(enabled = viewingAgreement != null) { viewingAgreement = null }
    val ios = LocalThemeStyle.current == THEME_IOS
    var showQr by remember { mutableStateOf(false) }

    val pageBody: @Composable () -> Unit = {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 32.dp),
            verticalArrangement = Arrangement.Center
        ) {
            if (ios) {
                IosAuthHeader(title = "Duck 动漫", subtitle = "登录以同步你的追番与下载")
                // 扫码登录上下留白对称：原来这里留 32dp，下面却紧贴输入框。
                // 现在上下各留 16dp（见下方 QrEntryGap），扫码登录这一行居中于留白之间。
                Spacer(Modifier.height(QrEntryGap))
            } else {
                AppText(
                    text = "登录",
                    size = 32f,
                    weight = EmphasizedWeight,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(start = 8.dp),
                    maxLines = 1
                )
                Spacer(Modifier.height(QrEntryGap))
            }

            // 扫码登录账号/邮箱输入框上方入口：点击底部滑出抽屉展示二维码
            //
            // 无灰色遮罩反馈用户要求：按下时不要出现 Material 默认的灰色涟漪遮罩。
            // 这里 indication = null（完全不画遮罩），只保留 iOS 式的轻微缩放作为反馈。
            val qrInteraction = remember { MutableInteractionSource() }
            val qrPressed by qrInteraction.collectIsPressedAsState()
            val qrScale by animateFloatAsState(
                targetValue = if (qrPressed) 0.94f else 1f,
                animationSpec = tween(120),
                label = "qrEntryScale"
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        scaleX = qrScale
                        scaleY = qrScale
                    }
                    .clickable(
                        interactionSource = qrInteraction,
                        indication = null
                    ) { showQr = true }
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.QrCodeScanner,
                    contentDescription = null,
                    tint = AuthAccentBlack,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                AppText(
                    text = "扫码登录",
                    size = 14f,
                    weight = FontWeight.Medium,
                    color = AuthAccentBlack
                )
            }

            // 扫码登录下方留白：与上方完全对称，让这一行不贴输入框
            Spacer(Modifier.height(QrEntryGap))

            AuthField(
                value = account,
                onValueChange = { account = it; accountError = null },
                label = if (ios) "账号或邮箱" else "账号/邮箱",
                error = accountError,
                keyboardType = KeyboardType.Email,
                imeAction = ImeAction.Next
            )
            Spacer(Modifier.height(if (ios) 14.dp else 12.dp))

            AuthField(
                value = password,
                onValueChange = { v ->
                    // 仅保留 ASCII 可见字符，过滤中文/全角/Emoji
                    password = v.filter { ch -> ch.code in 33..126 }; passwordError = null
                },
                label = "密码",
                error = passwordError,
                imeAction = ImeAction.Done,
                isPassword = true,
                showPassword = showPassword,
                onTogglePassword = { showPassword = !showPassword }
            )
            // 登录按钮与上方输入框的间距改为和输入框之间一致（iOS 14dp / 默认 12dp）
            Spacer(Modifier.height(if (ios) 14.dp else 12.dp))

            AuthPrimaryButton(
                onClick = {
                    if (!agreed) {
                        showAgreeDialog = true
                        return@AuthPrimaryButton
                    }
                    accountError = if (account.isBlank()) "请输入账号" else null
                    passwordError = if (password.isBlank()) "请输入密码" else null
                    if (accountError == null && passwordError == null) {
                        loading = true
                        vm.login(account.trim(), password) { success ->
                            loading = false
                            if (success) onLoginSuccess()
                        }
                    }
                },
                enabled = !loading,
                // 登录请求进行中不要切灰色禁用底，保持黑色（用户要求
                // 「点登录的时候登录按钮背景不要变成灰色」），防重复点击由
                // enabled = !loading 承担，视觉不变。
                disabledBackground = AuthAccentBlack,
                background = AuthAccentBlack,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (ios) 50.dp else 56.dp)
            ) {
                if (loading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        color = Color.White,
                        strokeWidth = 2.5.dp
                    )
                } else {
                    AppText(
                        text = "登录",
                        size = if (ios) 17f else 18f,
                        weight = EmphasizedWeight,
                        color = Color.White
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            AgreementCheckBox(
                checked = agreed,
                onToggle = { agreed = !agreed },
                onOpenTerms = { viewingAgreement = "用户协议" },
                onOpenPrivacy = { viewingAgreement = "隐私政策" }
            )
            // 「还没有账户? 注册」到上方协议行的间距，与输入框间距保持一致
            Spacer(Modifier.height(if (ios) 14.dp else 12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                AppText(
                    text = "还没有账户? ",
                    size = 14f,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                AppText(
                    text = "注册",
                    size = 14f,
                    weight = EmphasizedWeight,
                    color = Color(0xFF1C1C1E),
                    modifier = Modifier.clickable { onOpenRegister() }
                )
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            // 状态栏 inset 区也染上页面底色，不再露出窗口白边
            .authSoftBackground()
            .windowInsetsPadding(WindowInsets.statusBars)
            .imePadding()
    ) {
        pageBody()
    }

    if (showAgreeDialog) {
        AgreementTipDialog(
            onDismiss = { showAgreeDialog = false },
            onAgree = {
                agreed = true
                showAgreeDialog = false
            }
        )
    }

    // 协议正文查看页：点《用户协议》《隐私政策》后进入，可返回上一级。
    AnimatedAgreementViewer(name = viewingAgreement, onBack = { viewingAgreement = null })

    // 扫码登录底部抽屉：展示二维码并轮询确认，成功即进入主页
    QrLoginModal(
        show = showQr,
        onDismiss = { showQr = false },
        vm = vm,
        onSuccess = onLoginSuccess
    )
}

@Composable
fun RegisterScreen(
    vm: AppViewModel,
    onRegistered: () -> Unit,
    onBack: () -> Unit,
    // 协议正文页开着时，返回只关协议页（不弹整屏回到「我的」）。
    layeredBack: MutableState<(() -> Boolean)?>? = null
) {
    var email by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var showConfirm by remember { mutableStateOf(false) }
    var emailError by remember { mutableStateOf<String?>(null) }
    var codeError by remember { mutableStateOf<String?>(null) }
    var passwordError by remember { mutableStateOf<String?>(null) }
    var confirmError by remember { mutableStateOf<String?>(null) }
    var sending by remember { mutableStateOf(false) }
    var countdown by remember { mutableIntStateOf(0) }
    var agreed by remember { mutableStateOf(false) }
    var showAgreeDialog by remember { mutableStateOf(false) }
    // 协议查看页：null=不显示，否则为协议名称（用户协议/隐私政策）
    var viewingAgreement by remember { mutableStateOf<String?>(null) }
    // 协议页开着时向 SwipeBackBox 注册"分层返回"：侧滑先关协议页。
    // 用 SideEffect 同步注册，避免 LaunchedEffect 延迟一帧导致开页后立即侧滑
    // 时槽位未注册、直接弹整屏回到「我的」。
    SideEffect {
        layeredBack?.value = if (viewingAgreement != null) {
            { viewingAgreement = null; true }
        } else null
    }
    DisposableEffect(Unit) { onDispose { layeredBack?.value = null } }
    // 系统返回键兜底：协议页开着时先关协议页。
    BackHandler(enabled = viewingAgreement != null) { viewingAgreement = null }

    LaunchedEffect(countdown) {
        if (countdown > 0) {
            delay(1000)
            countdown -= 1
        }
    }

    val ios = LocalThemeStyle.current == THEME_IOS

    val pageBody: @Composable () -> Unit = {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = if (ios) 24.dp else 16.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.Center
        ) {
            if (ios) {
                IosAuthHeader(title = "创建账户", subtitle = "注册后即可同步收藏与下载记录")
                Spacer(Modifier.height(28.dp))
            } else {
                AppText(
                    text = "注册",
                    size = 32f,
                    weight = EmphasizedWeight,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(start = 8.dp),
                    maxLines = 1
                )
                Spacer(Modifier.height(24.dp))
            }

            AuthField(
                value = email,
                onValueChange = { email = it; emailError = null; codeError = null },
                label = "邮箱",
                error = emailError,
                keyboardType = KeyboardType.Email,
                imeAction = ImeAction.Next
            )
            Spacer(Modifier.height(if (ios) 14.dp else 12.dp))

            Column(modifier = Modifier.fillMaxWidth()) {
                // 验证码输入框 + 获取验证码按钮，统一走 OtpFieldWithButton：
                // 运行时实测输入框真实高度并套给按钮，两者永远像素级等高、绝不超出。
                // 按钮圆角 5dp，与首页「推荐」按钮（CategoryTabRow）完全一致。
                val otpEnabled = email.isNotBlank() && !sending && countdown == 0
                val otpClick = {
                    emailError = when {
                        email.isBlank() -> "请输入邮箱"
                        !Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches() -> "邮箱格式不正确"
                        else -> null
                    }
                    if (emailError == null && countdown == 0) {
                        sending = true
                        vm.sendOtp(email.trim()) { ok ->
                            sending = false
                            if (ok) countdown = 60
                        }
                    }
                }
                // 倒计时中显示「重新发送(59s)」，与「我的邮箱」弹窗保持一致
                val otpLabel = when {
                    sending -> "发送中"
                    countdown > 0 -> "重新发送(${countdown}s)"
                    else -> "获取验证码"
                }
                if (ios) {
                    OtpFieldWithButton(
                        field = { m ->
                            IosAuthField(
                                value = code,
                                onValueChange = { input ->
                                    code = input.filter { it.isDigit() }.take(6)
                                    codeError = null
                                },
                                label = "验证码",
                                // 与其他输入框一致：校验失败（含未输入）时描边变红。
                                // 之前这里硬编码 error = null，导致 iOS 主题下验证码框
                                // 永远不会出现红色错误描边（用户反馈「描边不变红」）。
                                error = codeError,
                                keyboardType = KeyboardType.Number,
                                imeAction = ImeAction.Next,
                                modifier = m,
                                // 错误文字不在框内渲染：否则 OtpFieldWithButton 量到的
                                // 高度含错误文字，「获取验证码」按钮会被拉长到错误文字处。
                                // 错误文字统一由下方（OtpFieldWithButton 外）渲染。
                                showErrorText = false
                            )
                        },
                        buttonLabel = otpLabel,
                        buttonEnabled = otpEnabled,
                        onButtonClick = otpClick,
                        customButton = { h ->
                            IosOtpButton(
                                label = otpLabel,
                                enabled = otpEnabled,
                                height = h,
                                onClick = otpClick
                            )
                        }
                    )
                } else {
                    OtpFieldWithButton(
                        field = { m ->
                            AppTextField(
                                value = code,
                                onValueChange = { input ->
                                    code = input.filter { it.isDigit() }.take(6)
                                    codeError = null
                                },
                                modifier = m,
                                label = "邮箱验证码",
                                singleLine = true,
                                isError = codeError != null,
                                errorColor = AuthErrorRed,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Number,
                                    imeAction = ImeAction.Next
                                )
                            )
                        },
                        buttonLabel = otpLabel,
                        buttonEnabled = otpEnabled,
                        onButtonClick = otpClick
                    )
                }
                // 错误文字统一在这里渲染（两个主题都一样）：
                // iOS 分支的 IosAuthField 已传 showErrorText = false，不再内部渲染，
                // 否则 OtpFieldWithButton 实测高度含错误文字，按钮被拉长；
                // 非 iOS 分支的 AppTextField 自身不画错误文字。
                // 之前两个分支都显示，导致截图里「请输入邮箱验证码」出现两条。
                if (codeError != null) {
                    AppText(
                        text = codeError!!,
                        size = 12f,
                        color = AuthErrorRed,
                        // 左对齐输入框边缘、撑满宽度防止超出（用户要求）。
                        modifier = Modifier.fillMaxWidth().padding(top = if (ios) 6.dp else 4.dp)
                    )
                }
            }
            Spacer(Modifier.height(if (ios) 14.dp else 12.dp))

            AuthField(
                value = password,
                onValueChange = { v ->
                    password = v.filter { ch -> ch.code in 33..126 }; passwordError = null
                },
                label = "密码",
                error = passwordError,
                imeAction = ImeAction.Next,
                isPassword = true,
                showPassword = showPassword,
                onTogglePassword = { showPassword = !showPassword }
            )
            // 密码强度指示器（4 段进度条 + 强度文案），空密码时自动隐藏
            PasswordStrengthMeter(
                password = password,
                modifier = Modifier.padding(
                    start = if (ios) 4.dp else 16.dp,
                    top = 8.dp
                )
            )
            Spacer(Modifier.height(if (ios) 14.dp else 12.dp))

            AuthField(
                value = confirm,
                onValueChange = { v ->
                    confirm = v.filter { ch -> ch.code in 33..126 }; confirmError = null
                },
                label = "重复密码",
                error = confirmError,
                imeAction = ImeAction.Done,
                isPassword = true,
                showPassword = showConfirm,
                onTogglePassword = { showConfirm = !showConfirm }
            )
            // 注册按钮与上方输入框的间距改为和输入框之间一致（iOS 14dp / 默认 12dp）
            Spacer(Modifier.height(if (ios) 14.dp else 12.dp))

            AuthPrimaryButton(
                onClick = {
                    if (!agreed) {
                        showAgreeDialog = true
                        return@AuthPrimaryButton
                    }
                    emailError = when {
                        email.isBlank() -> "请输入邮箱"
                        !Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches() -> "邮箱格式不正确"
                        else -> null
                    }
                    passwordError = when {
                        password.length < 6 -> "密码至少需要 6 个字符"
                        !password.all { it.code in 33..126 } -> "密码不支持中文"
                        else -> null
                    }
                    confirmError = if (confirm != password) "两次输入的密码不一致" else null
                    codeError = when {
                        code.isBlank() -> "请输入邮箱验证码"
                        !vm.isEmailVerified(email) && !vm.verifyOtp(email, code) -> "验证码不正确或已失效"
                        else -> null
                    }
                    if (emailError == null && passwordError == null && confirmError == null &&
                        codeError == null
                    ) {
                        vm.register(email.trim(), password, confirm) { success ->
                            if (success) onRegistered()
                        }
                    }
                },
                background = AuthAccentBlack,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (ios) 50.dp else 56.dp)
            ) {
                AppText(
                    text = "注册",
                    size = if (ios) 17f else 18f,
                    weight = EmphasizedWeight,
                    color = Color.White
                )
            }
            Spacer(Modifier.height(10.dp))
            AgreementCheckBox(
                checked = agreed,
                onToggle = { agreed = !agreed },
                onOpenTerms = { viewingAgreement = "用户协议" },
                onOpenPrivacy = { viewingAgreement = "隐私政策" }
            )
            // 「已有账户? 登录」到上方协议行的间距，与输入框间距保持一致
            Spacer(Modifier.height(if (ios) 14.dp else 12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                AppText(
                    text = "已有账户? ",
                    size = 14f,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                AppText(
                    text = "登录",
                    size = 14f,
                    weight = EmphasizedWeight,
                    color = Color(0xFF1C1C1E),
                    modifier = Modifier.clickable { onBack() }
                )
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            // 状态栏 inset 区也染上页面底色，不再露出窗口白边
            .authSoftBackground()
            .windowInsetsPadding(WindowInsets.statusBars)
            .imePadding()
    ) {
        pageBody()
    }

    if (showAgreeDialog) {
        AgreementTipDialog(
            onDismiss = { showAgreeDialog = false },
            onAgree = {
                agreed = true
                showAgreeDialog = false
            }
        )
    }

    // 协议正文查看页：点《用户协议》《隐私政策》后进入，可返回上一级。
    AnimatedAgreementViewer(name = viewingAgreement, onBack = { viewingAgreement = null })
}
