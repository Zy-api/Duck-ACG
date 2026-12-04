package com.duck.acg.ui.screens

import android.graphics.Bitmap
import android.content.ContentValues
import android.os.Build
import android.provider.MediaStore
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.duck.acg.AppViewModel
import com.duck.acg.data.AuthQrApi
import com.duck.acg.data.DeviceInfo
import com.duck.acg.ui.AppText
import com.duck.acg.ui.ThemedButton
import com.duck.acg.ui.WaveBarsLoading
import kotlinx.coroutines.launch

// 扫码登录抽屉圆角。
//
// 与原始实现保持一致：5dp（用户此前要求「弹窗圆角度要和推荐按钮圆角度一样」）。
// 本次未改动圆角、未改动灰色横条关闭手势、未改动 ModalBottomSheet 默认动画。
private val QrSheetCorner = 5.dp

// 扫码登录说明文字区固定高度。
//
// 「加载中 / 已生成 / 已扫码 / 确认中」四种状态共用同一块固定高度说明区，
// 保证各状态下弹窗总高度完全一致（统一为图一的高度，不再随文字行数伸缩）。
private val QrCaptionHeight = 70.dp

// 扫码登录登录页底部抽屉：展示二维码、等待对方扫码确认。
//
// 流程（微信模式 —— 确认发生在已登录的那台设备上）：
// 创建票据 t（上报本机设备 + 地点）→ 生成二维码 → 轮询 /qr/status
// - 看到 seen     → 提示「对方已扫码，请在对方设备上确认」
// - 看到 confirmed → 接管 token 登录（本机进入 App）
// - 看到 rejected → 提示「对方已取消登录」
//
// 展示策略（用户要求「边弹边加载」）：
// - 二维码展示区固定 220dp，弹窗一打开就是完整高度，不会「只弹出一小半」；
// - 二维码后台生成，没好之前在固定区域显示黑色波浪加载动画，好了直接显示。
//
// 关闭（取消 / 超时 / 成功）会尽力清理票据（[AuthQrApi.cancel]）。
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QrLoginModal(
    show: Boolean,
    onDismiss: () -> Unit,
    vm: AppViewModel,
    onSuccess: () -> Unit
) {
    if (!show) return
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    // LocalContext 必须在 Composable 作用域内取（不能进协程），先缓存下来
    val ctx = LocalContext.current
    var token by remember { mutableStateOf<String?>(null) }
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    // loading | ready | seen | confirmed | rejected | expired | error
    var phase by remember { mutableStateOf("loading") }
    var errMsg by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    fun refresh() {
        phase = "loading"
        token = null
        bitmap = null
        errMsg = ""
        scope.launch {
            // 上报本机设备信息与地点 —— 扫码端弹确认框时要用它显示
            // 「XX 设备在 XX 地点 请求登录你的账号」
            val device = DeviceInfo.collect(ctx)
            AuthQrApi.create(device).fold(
                onSuccess = { t ->
                    token = t
                    val issuedAt = System.currentTimeMillis()
                    bitmap = AuthQrApi.generateQrBitmap(AuthQrApi.qrPayload(t, issuedAt), 640)
                    phase = "ready"
                    // 二维码有效期 30 秒：到期后本地直接判过期并作废票据，
                    // 同时服务端轮询也会因票据被删而返回 expired。
                    scope.launch {
                        val remain = AuthQrApi.QR_TTL_MS - (System.currentTimeMillis() - issuedAt)
                        if (remain > 0) kotlinx.coroutines.delay(remain)
                        if (phase == "ready" || phase == "seen") {
                            phase = "expired"
                            AuthQrApi.cancel(t)
                        }
                    }
                    // 第一段：等对方扫过码（看到 seen 就把提示改成「对方已扫码」）
                    val seen = AuthQrApi.pollUntilSeen(t)
                    if (seen.status == "seen") phase = "seen"
                    // 第二段：等对方在它自己设备上点确认登录
                    val st = AuthQrApi.pollUntilDone(t)
                    when (st.status) {
                        "confirmed" -> {
                            phase = "confirmed"
                            val at = st.at
                            if (at != null) {
                                vm.loginByQrToken(
                                    st.email ?: "",
                                    at,
                                    st.nickname ?: ""
                                ) { ok ->
                                    if (ok) onSuccess() else {
                                        phase = "error"
                                        errMsg = "登录失败，请重试"
                                    }
                                }
                            } else {
                                phase = "error"
                                errMsg = "服务端未下发登录凭证"
                            }
                        }
                        "rejected" -> phase = "rejected"
                        "seen" -> phase = "seen"
                        else -> phase = "expired"
                    }
                },
                onFailure = { e ->
                    phase = "error"
                    errMsg = e.message ?: "创建失败"
                }
            )
        }
    }

    // 抽屉关闭时清理票据（DisposableEffect 在 show 变 false、内容卸载时触发）
    DisposableEffect(show) {
        onDispose {
            token?.let { t -> scope.launch { AuthQrApi.cancel(t) } }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        // 纯白背景用户要求弹窗背景改成纯白色
        containerColor = Color.White,
        // 圆角保持与原实现一致：5dp（未改动）
        shape = RoundedCornerShape(QrSheetCorner),
        // 去掉灰色遮罩反馈material3 1.5.0-alpha12 会把手柄包进一层
        // `Modifier.clickable` 包装（点击切展开/收起、长按弹 tooltip，自带涟漪），
        // 这就是点/长按灰色横条时出现的灰色遮罩。传 null 关掉该包装，
        // 手柄改在下方自行绘制 —— 外观不变，整面抽屉仍可按住下拉关闭。
        dragHandle = null,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 8.dp)
                // 避开底部导航栏 / 手势条，别让内容贴到屏幕下沿
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(bottom = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // 灰色拖动手柄：外观与原 dragHandle 完全一致，仅静态绘制，
            // 没有点击/长按涟漪反馈；按住抽屉任意位置下拉即可关闭
            Box(
                modifier = Modifier
                    .padding(top = 10.dp, bottom = 4.dp)
                    .size(width = 36.dp, height = 4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f))
            )

            // 顶部标题：居中（用户要求「扫码登录四个字居中」），
            // 同时删掉了原来的右上角 X 关闭按钮 —— 下拉手势 / 点外部即可关闭。
            AppText(
                text = "扫码登录",
                size = 18f,
                weight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(16.dp))

            when (phase) {
                // 加载中 / 已就绪 / 被扫码 / 确认中：共用固定高度的二维码展示区 +
                // 固定高度的说明文字区，弹窗一开就是完整高度且各状态总高度一致
                // （统一为图一的高度，不会因文字行数不同而伸缩）。
                "loading", "ready", "seen", "confirmed" -> {
                    QrPanel(bitmap = bitmap)
                    // 二维码生成好后，可在下方「保存二维码」到相册
                    val qr = bitmap
                    if (qr != null) {
                        Spacer(Modifier.height(14.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(40.dp)
                                // 圆角与「推荐」按钮一致：5dp
                                .clip(RoundedCornerShape(QrSheetCorner))
                                .background(Color.Black)
                                .clickable {
                                    val ok = saveQrToGallery(ctx, qr)
                                    vm.showMessage(if (ok) "已保存到相册" else "保存失败，请检查存储权限")
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            AppText(
                                text = "保存二维码",
                                size = 14f,
                                weight = FontWeight.SemiBold,
                                color = Color.White
                            )
                        }
                    }
                    Spacer(Modifier.height(18.dp))
                    Box(
                        modifier = Modifier.height(QrCaptionHeight),
                        contentAlignment = Alignment.Center
                    ) {
                        when (phase) {
                            "loading" -> AppText(
                                text = "正在生成二维码…",
                                size = 14f,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            "ready" -> Column(
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                AppText(
                                    text = "请用另一台已登录的手机或平板，\n在「设置 → 扫码」中扫描此码",
                                    size = 14f,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(Modifier.height(10.dp))
                                AppText(
                                    text = "扫码后请在对方设备上确认登录",
                                    size = 12f,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                    textAlign = TextAlign.Center
                                )
                                Spacer(Modifier.height(8.dp))
                                // 有效期提示：二维码 30 秒后失效
                                AppText(
                                    text = "二维码 30 秒后失效",
                                    size = 11f,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                                    textAlign = TextAlign.Center
                                )
                            }

                            "seen" -> AppText(
                                text = "对方已扫码\n请在对方设备上确认登录",
                                size = 14f,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )

                            "confirmed" -> AppText(
                                text = "已确认，正在登录…",
                                size = 14f,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                "rejected" -> {
                    AppText(
                        text = "对方已取消本次登录",
                        size = 15f,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(12.dp))
                    ThemedButton(onClick = { refresh() }) {
                        Text("重新生成", color = Color.White)
                    }
                }

                "expired" -> {
                    AppText(
                        text = "二维码已过期",
                        size = 15f,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(12.dp))
                    QrBlackButton(text = "刷新二维码", onClick = { refresh() })
                }

                "error" -> {
                    AppText(
                        text = errMsg.ifBlank { "出错了" },
                        size = 14f,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(12.dp))
                    QrBlackButton(text = "重试", onClick = { refresh() })
                }
            }
        }

        // 首次进入即尝试创建票据
        LaunchedEffect(Unit) { refresh() }
    }
}

// 弹窗内的黑色长方形按钮：黑底白字，圆角 5dp（与「推荐」按钮一致）。
@Composable
private fun QrBlackButton(text: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(40.dp)
            .clip(RoundedCornerShape(QrSheetCorner))
            .background(Color.Black)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        AppText(
            text = text,
            size = 14f,
            weight = FontWeight.SemiBold,
            color = Color.White
        )
    }
}

// 扫码登录二维码展示区（固定高度）。
//
// 固定 220dp（含内边距），保证弹窗一打开就是完整高度，不会因加载/就绪切换而
// 反复伸缩。未生成好时显示黑色波浪加载动画（复用 App 内下拉刷新那组
// [com.duck.acg.ui.WaveBarsLoading]），生成好后显示二维码。
@Composable
private fun QrPanel(bitmap: Bitmap?) {
    Box(
        modifier = Modifier
            .size(220.dp)
            // 与「推荐」按钮同款 5dp 方形圆角
            .clip(RoundedCornerShape(QrSheetCorner))
            .background(Color.White)
            .padding(12.dp),
        contentAlignment = Alignment.Center
    ) {
        if (bitmap == null) {
            // 黑色波浪加载动画（与 App 内下拉刷新同款）
            WaveBarsLoading()
        } else {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = "登录二维码",
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

// 把二维码位图保存到系统相册（Pictures/Duck）。
//
// Android 10+ 走 MediaStore 的 RELATIVE_PATH，无需权限；
// Android 9 及以下沿用 MediaStore 插入（需要存储权限，失败时返回 false）。
private fun saveQrToGallery(ctx: android.content.Context, bmp: Bitmap): Boolean {
    val name = "duck_qr_${System.currentTimeMillis()}.png"
    return runCatching {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Duck")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val resolver = ctx.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: return false
        resolver.openOutputStream(uri)?.use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val done = ContentValues().apply {
                put(MediaStore.Images.Media.IS_PENDING, 0)
            }
            resolver.update(uri, done, null, null)
        }
        true
    }.getOrDefault(false)
}
