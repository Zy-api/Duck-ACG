package com.duck.acg.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import coil.compose.AsyncImage

private const val TG_URL = "https://t.me/DUCKACG"
private const val PREF_NAME = "tg_chooser"
private const val KEY_SAVED_PKG = "saved_pkg"

internal data class TgApp(
    val label: String,
    val pkg: String,
    val icon: android.graphics.drawable.Drawable
)

/** 检测/记住/打开 Telegram 客户端。 */
internal object TelegramOpener {
    // 允许展示的客户端包名：Telegram 官方/衍生版（org.telegram.* 及知名第三方
    // tg 客户端）+ 芒果客户端 app.mango.im。用「白名单」而非一刀切过滤，
    // 保证本机装了多个 tg（如图里两个）时能全部显示。
    private val TG_PACKAGE_KEYWORDS = listOf(
        "org.telegram",          // 官方 Telegram / Telegram X
        "tw.nekomimi.nekogram",  // NekoGram
        "org.thunderdog.challegram", // Challegram
        "app.mango.im"           // 芒果客户端
    )

    private fun isAllowed(pkg: String): Boolean =
        TG_PACKAGE_KEYWORDS.any { pkg.startsWith(it, ignoreCase = true) }

    /** 查询本机已安装、能打开频道链接的 Telegram 系客户端 + 芒果客户端（去重、排除自身）。 */
    fun queryApps(context: Context): List<TgApp> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(TG_URL))
        val seen = HashSet<String>()
        val out = ArrayList<TgApp>()
        for (ri in pm.queryIntentActivities(intent, 0)) {
            val pkg = ri.activityInfo.packageName
            if (!seen.add(pkg)) continue
            if (pkg == context.packageName) continue
            if (!isAllowed(pkg)) continue
            out += TgApp(
                label = ri.loadLabel(pm).toString(),
                pkg = pkg,
                icon = ri.loadIcon(pm)
            )
        }
        return out
    }

    fun remembered(context: Context): String? =
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_SAVED_PKG, null)?.takeIf { it.isNotBlank() }

    fun remember(context: Context, pkg: String) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_SAVED_PKG, pkg).apply()
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit().remove(KEY_SAVED_PKG).apply()
    }

    fun canHandle(context: Context, pkg: String): Boolean =
        queryApps(context).any { it.pkg == pkg }

    /** 用指定 app 精确打开频道链接。 */
    fun open(context: Context, pkg: String) {
        val i = Intent(Intent.ACTION_VIEW, Uri.parse(TG_URL)).apply { setPackage(pkg) }
        context.startActivity(i)
    }

    /** 没有 Telegram 时用浏览器兜底打开网页版。 */
    fun openFallback(context: Context) {
        val i = Intent(Intent.ACTION_VIEW, Uri.parse(TG_URL))
        context.startActivity(i)
    }
}

/**
 * 自绘「打开方式」弹窗：检测本机 Telegram 后从底部弹出。
 * - 遮罩沿用 Dialog 系统窗口遮罩（decorFitsSystemWindows=false + 不吃系统栏），
 *   顶/底/整体颜色完全一致，和 app 里其它弹窗同一套机制。
 * - 卡片浅灰（非纯白），勾选框复用登录页的黑底白勾动画样式。
 */
@Composable
fun TelegramChooserDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val apps = remember { TelegramOpener.queryApps(context) }
    var dontRemind by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        // 不自己画遮罩：用 Dialog 系统窗口遮罩，全屏（含状态栏/导航栏）颜色统一。
        // 底部卡片贴底显示，扣导航栏内边距避免被手势条遮挡。
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.navigationBars)
                // 点卡片外（遮罩区域）关闭弹窗，无灰色反馈。
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                ),
            contentAlignment = Alignment.BottomCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color(0xFFF2F2F5))
                    // 拦截点击，避免穿透到外层遮罩导致点卡片内也关闭。
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    )
                    .padding(vertical = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "打开方式",
                    color = Color(0xFF1C1C1E),
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.height(22.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (apps.isEmpty()) {
                        Text(
                            text = "未检测到 Telegram",
                            color = Color(0xFF8E8E93),
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                TelegramOpener.openFallback(context)
                                onDismiss()
                            }
                        )
                    } else {
                        apps.forEach { app ->
                            Column(
                                modifier = Modifier
                                    .width(84.dp)
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null
                                    ) {
                                        if (dontRemind) TelegramOpener.remember(context, app.pkg)
                                        runCatching { TelegramOpener.open(context, app.pkg) }
                                        onDismiss()
                                    },
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                AsyncImage(
                                    model = app.icon,
                                    contentDescription = app.label,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(56.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                )
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = app.label,
                                    color = Color(0xFF3C3C43),
                                    fontSize = 12.sp,
                                    maxLines = 2,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(20.dp))

                // 勾选框：复用登录页 AgreementCheckBox 的黑底白勾 + 平滑动画。
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 30.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val bgColor by animateColorAsState(
                        targetValue = if (dontRemind) Color(0xFF1C1C1E) else Color.Transparent,
                        animationSpec = tween(220, easing = FastOutSlowInEasing),
                        label = "tgChkBg"
                    )
                    val borderColor by animateColorAsState(
                        targetValue = if (dontRemind) Color(0xFF1C1C1E) else Color(0xFFC7C7CC),
                        animationSpec = tween(220, easing = FastOutSlowInEasing),
                        label = "tgChkBorder"
                    )
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(bgColor)
                            .border(width = 1.5.dp, color = borderColor, shape = RoundedCornerShape(4.dp))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { dontRemind = !dontRemind },
                        contentAlignment = Alignment.Center
                    ) {
                        androidx.compose.animation.AnimatedVisibility(
                            visible = dontRemind,
                            enter = fadeIn(tween(180)) + scaleIn(initialScale = 0.6f, animationSpec = tween(180)),
                            exit = fadeOut(tween(120)) + scaleOut(targetScale = 0.6f, animationSpec = tween(120))
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "不再提醒",
                        color = Color(0xFF3C3C43),
                        fontSize = 14.sp,
                        modifier = Modifier.clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { dontRemind = !dontRemind }
                    )
                }

                Spacer(Modifier.height(8.dp))

                Text(
                    text = "取消",
                    color = Color(0xFF3C3C43),
                    fontSize = 16.sp,
                    modifier = Modifier
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onDismiss
                        )
                        .padding(horizontal = 40.dp, vertical = 10.dp)
                )
            }
        }
    }
}
