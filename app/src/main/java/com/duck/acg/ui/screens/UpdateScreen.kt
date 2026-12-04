package com.duck.acg.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import java.io.File
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateTo
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.duck.acg.data.GiteeUpdate
import com.duck.acg.data.UpdateApi
import com.duck.acg.ui.AppCard
import com.duck.acg.ui.AppDialog
import com.duck.acg.ui.AppText
import com.duck.acg.ui.BackTopBar
import com.duck.acg.ui.SectionLabel
import com.duck.acg.ui.theme.EmphasizedWeight
import com.duck.acg.ui.theme.PageGray
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 版本更新页（从「关于我们 → 版本更新」进入）。
 *
 * 与启动时的自动更新弹窗共用同一套云端接口（[UpdateApi]），
 * 但这里给用户一个手动入口：进入即自动查一次，也可点「检查更新」重查；
 * 发现新版本时高亮提示并展示当前 / 最新版本号，点「下载更新」流式下载 → 跳系统安装器。
 */
@Composable
fun UpdateScreen(onBack: () -> Unit, onToast: (String) -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val (currentCode, currentName) = remember {
        val pi = runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0)
        }.getOrNull()
        val code = if (pi != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) pi.longVersionCode
            else @Suppress("DEPRECATION") pi.versionCode.toLong()
        } else 0L
        code to (pi?.versionName ?: "未知")
    }

    var info by remember { mutableStateOf<UpdateApi.UpdateInfo?>(null) }
    var checking by remember { mutableStateOf(false) }
    var tip by remember { mutableStateOf("") }
    var downloading by remember { mutableStateOf(false) }
    var progress by remember { mutableIntStateOf(0) }

    // 是否真有更新：云端返回的 code 严格大于当前才算。
    val hasUpdate = info != null && info!!.code > currentCode

    suspend fun doCheck() {
        checking = true
        tip = ""
        // 让加载动画至少显示 2 秒，避免一点就立刻弹出结果（自动检查与手动检查统一 2 秒）。
        delay(2000)
        val result = UpdateApi.check(currentCode)
        info = result
        checking = false
        // 结果用全局轻提示反馈（与 App 内其他轻提示同一套外观与动画），不占页面正文。
        // gitee 可达但无更新时 check 返回 null，需与真正的网络失败区分开。
        when {
            result != null -> onToast("检查到新版本")
            GiteeUpdate.isReachable() -> onToast("已是最新版本")
            else -> onToast("检查失败，请稍后重试")
        }
    }

    // 进入页面自动查一次。
    LaunchedEffect(Unit) { doCheck() }

    fun startDownload() {
        val target = info ?: return
        if (downloading) return
        // root 走静默安装，不需要「安装未知应用」权限，直接放行。
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls() &&
            !UpdateApi.canInstallSilently()
        ) {
            onToast("请先允许「安装未知应用」，返回后重新点击下载")
            runCatching {
                context.startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:${context.packageName}")
                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
            return
        }
        downloading = true
        progress = 0
        tip = ""
        scope.launch {
            val file = UpdateApi.downloadApk(context, target) { pct -> progress = pct }
            downloading = false
            if (file != null) {
                if (UpdateApi.canInstallSilently()) {
                    // root：下载完直接静默装，零界面
                    UpdateApi.install(context, file)
                    progress = 100
                } else {
                    // 非 root：下载完直接跳系统内置安装器（不弹 App 内确认窗）
                    UpdateApi.installBySystemInstaller(context, file)
                }
            } else {
                tip = "下载失败，请稍后重试"
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PageGray)
            .windowInsetsPadding(WindowInsets.statusBars)
            .verticalScroll(rememberScrollState())
    ) {
        BackTopBar(title = "版本更新", onBack = onBack, background = PageGray)
        Spacer(Modifier.height(16.dp))

        // 版本信息卡
        AppCard(
            modifier = Modifier.padding(horizontal = 16.dp),
            color = Color.White,
            cornerRadius = 5.dp
        ) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                // 顶部状态横幅：进入页面即显示「暂无新版本」（灰字淡灰底），不等检查完成；
                // 检查出有更新后 → 红字淡红底「发现新版本」。背景 / 文字 / 文案带过渡动画。
                val bannerBg by animateColorAsState(
                    targetValue = if (hasUpdate) Color(0xFFFFF2F2) else Color(0xFFE5E9F0),
                    animationSpec = tween(280),
                    label = "updateBannerBg"
                )
                val bannerFg by animateColorAsState(
                    targetValue = if (hasUpdate) Color(0xFFFF3B30) else Color(0xFF1C1C1E),
                    animationSpec = tween(280),
                    label = "updateBannerFg"
                )
                Crossfade(
                    targetState = hasUpdate,
                    animationSpec = tween(280),
                    label = "updateBannerText"
                ) { upd ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(bannerBg)
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        AppText(
                            text = if (upd) "发现新版本" else "暂无新版本",
                            size = 14f,
                            weight = EmphasizedWeight,
                            color = bannerFg
                        )
                    }
                }
                // 版本区：照抄「发现新版本」弹窗——灰底圆角左右分栏，中间一条灰色竖线。
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFFF5F5F7))
                        .padding(vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    VersionColumn(
                        label = "当前版本",
                        value = currentName,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(
                        Modifier
                            .height(30.dp)
                            .width(1.dp)
                            .background(Color(0xFFD1D1D6))
                    )
                    VersionColumn(
                        label = "最新版本",
                        value = info?.name ?: "—",
                        highlight = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                if (info != null && info!!.size > 0) {
                    VersionRow("更新包大小", formatSize(info!!.size))
                }
            }
        }

        // 更新说明
        SectionLabel("更新说明")
        AppCard(
            modifier = Modifier.padding(horizontal = 16.dp),
            color = Color.White,
            cornerRadius = 5.dp
        ) {
            Box(modifier = Modifier.fillMaxWidth().padding(20.dp)) {
                val notes = info?.notes?.takeIf { it.isNotBlank() }
                AppText(
                    text = notes ?: "暂无更新说明",
                    size = 15f,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Justify,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        // 下载进度
        if (downloading || progress in 1..99) {
            AppCard(
                modifier = Modifier.padding(horizontal = 16.dp),
                color = Color.White,
                cornerRadius = 5.dp
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AppText(text = "正在下载", size = 15f, color = MaterialTheme.colorScheme.onSurface)
                        AppText(
                            text = "$progress%",
                            size = 15f,
                            weight = EmphasizedWeight,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    LinearProgressIndicator(
                        progress = { progress / 100f },
                        modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                        color = Color(0xFF1C1C1E),
                        trackColor = Color(0xFFEEEEEE)
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
        }

        if (tip.isNotBlank()) {
            AppText(
                text = tip,
                size = 13f,
                color = if (tip.startsWith("下载失败")) Color(0xFFEF5350) else MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp)
            )
            Spacer(Modifier.height(8.dp))
        }

        Spacer(Modifier.height(8.dp))

        // 操作按钮：有更新才显示「下载更新」，出现时展开并把「检查更新」平滑下推；
        // 无更新时「检查更新」独占顶部位置（即原下载更新按钮的位置）。
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        ) {
            AnimatedVisibility(
                visible = hasUpdate,
                enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
                exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut()
            ) {
                Column {
                    PrimaryButton(
                        label = "下载更新",
                        enabled = !downloading && !checking,
                        onClick = { startDownload() }
                    )
                    Spacer(Modifier.height(12.dp))
                }
            }
            PrimaryButton(
                label = if (checking) "正在检查更新" else "检查更新",
                enabled = !downloading && !checking,
                loading = checking,
                outlined = true,
                onClick = { scope.launch { doCheck() } }
            )
        }

        Spacer(Modifier.height(28.dp))
    }
}

@Composable
private fun VersionRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AppText(
            text = label,
            size = 15f,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(84.dp)
        )
        AppText(
            text = value,
            size = 15f,
            weight = EmphasizedWeight,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
    }
}

// 照抄「发现新版本」弹窗的版本列：上标签 + 下版本号，居中，等宽数字。
@Composable
private fun VersionColumn(
    label: String,
    value: String,
    highlight: Boolean = false,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            color = Color(0xFF8A8A8E)
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = value,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            // 等宽数字（tabular figures）：版本号各数字宽度一致，不抖动。
            style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
            color = if (highlight) Color(0xFF1C1C1E) else Color(0xFF3A3A3C)
        )
    }
}

@Composable
private fun PrimaryButton(
    label: String,
    enabled: Boolean = true,
    loading: Boolean = false,
    outlined: Boolean = false,
    onClick: () -> Unit
) {
    // outlined=true：浅灰底 #E5E9F0 + 深灰字、无描边；否则黑底白字。
    // 两个按钮的高度 / 圆角 / 字号统一；禁用态文字保持正常色，不变灰。
    val shape = RoundedCornerShape(5.dp)
    val fg = if (outlined) Color(0xFF3A3A3C) else Color.White
    // 标准按压反馈：手指按下→弹簧缩小并保持，松手→带回弹地弹回原样。
    // 用 pointerInput 自己驱动动画，不受 clickable(enabled=false) 重置按压状态打断；
    // 业务 onClick 在松手后触发，此时动画已完整播放。
    val scale = remember { Animatable(1f) }
    val shrinkSpec = spring<Float>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMedium
    )
    // 松手回弹：偏慢刚度 + 轻微回弹，弹回绵柔舒适（不快不慢）。
    val releaseSpec = spring<Float>(
        dampingRatio = Spring.DampingRatioMediumBouncy,
        stiffness = Spring.StiffnessMediumLow
    )
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            }
            .then(
                if (outlined) {
                    Modifier.background(Color(0xFFE5E9F0), shape)
                } else {
                    Modifier.background(Color(0xFF1C1C1E), shape)
                }
            )
            .pointerInput(enabled) {
                detectTapGestures(
                    onPress = {
                        if (!enabled) return@detectTapGestures
                        // 按下：平滑缩小到 0.96 并保持
                        scale.animateTo(0.96f, animationSpec = shrinkSpec)
                        // 等待松手（true=在按钮内松开，false=移出/取消）
                        val released = tryAwaitRelease()
                        // 松手：带轻微回弹地弹回原样
                        scale.animateTo(1f, animationSpec = releaseSpec)
                        if (released) onClick()
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (loading) {
                // 环形加载（中间空）：白色轨道在下、黑色弧在上转。
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    color = Color(0xFF1C1C1E),
                    trackColor = Color.White,
                    strokeWidth = 3.dp,
                    gapSize = 0.dp
                )
            }
            AppText(
                text = label,
                size = 16f,
                weight = EmphasizedWeight,
                color = fg
            )
        }
    }
}

private fun formatSize(bytes: Long): String {
    if (bytes <= 0) return "未知"
    val mb = bytes / 1024.0 / 1024.0
    return if (mb >= 1024) String.format("%.2f GB", mb / 1024.0)
    else String.format("%.1f MB", mb)
}
