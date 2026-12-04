package com.duck.acg.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.duck.acg.data.AuthApi
import com.duck.acg.data.AuthQrApi
import com.duck.acg.data.DeviceInfo
import com.duck.acg.ui.AppText
import com.journeyapps.barcodescanner.BarcodeCallback
import com.journeyapps.barcodescanner.BarcodeResult
import com.journeyapps.barcodescanner.BarcodeView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// 扫码登录扫码端：在已登录设备上扫描登录页二维码，确认后把本机 auth token 下发，
// 授权另一台设备登录同一账号。
//
// 微信模式扫到码后在本机弹出「确认登录」弹窗（不是让对方确认）：
// 1. 扫到码 → 查 status 拿到「出码方」的设备类型 + 登录地点；
// 2. 弹窗显示「XX 设备在 XX 地点 请求登录你的账号」，用户点「确认登录」；
// 3. 点确认 → /qr/confirm 下发本机 token → 出码方接管登录态。
//
// 相机权限运行时申请；zxing 的 [DecoratedBarcodeView] 通过 [AndroidView] 内嵌，
// 不离开 App（无需跳转 CaptureActivity）。
@Composable
fun QrScanScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var permissionGranted by remember { mutableStateOf(false) }
    // idle | scanning | confirming | waiting | success | error
    var phase by remember { mutableStateOf("idle") }
    // 轻提示：「二维码已过期」/「二维码无效」
    var toast by remember { mutableStateOf<String?>(null) }
    // 改用裸 BarcodeView：DecoratedBarcodeView 自带的 ViewFinderView
    // 会画中间那条红色激光线 + 四周暗色遮罩，用户要求删掉红线、只留一个四角白框
    // （取景框改由下方 Compose 自绘）。
    val barcodeView = remember { mutableStateOf<BarcodeView?>(null) }
    // 只在视图首次就绪时启动一次扫描（update 每次重组都会回调）
    var scanStarted by remember { mutableStateOf(false) }

    // ---- 确认登录弹窗状态（扫码端本地弹） ----
    // pendingTicket：待确认的票据；peerDevice/peerGeo：出码方（要登录的那台）的信息
    var pendingTicket by remember { mutableStateOf<String?>(null) }
    var peerDevice by remember { mutableStateOf<AuthQrApi.DeviceInfo?>(null) }
    var peerGeo by remember { mutableStateOf<AuthQrApi.Geo?>(null) }
    var confirming by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> permissionGranted = granted }

    // ---- 启动扫描 ----
    //
    // zxing 的 callback 在下方才声明（局部函数不能前向引用），
    // 所以这里用一个可变引用中转：callback 创建后写进 zxingCallback，
    // 本函数只在真正开始扫描时读它。
    val zxingCallback = remember { arrayOfNulls<BarcodeCallback>(1) }
    fun startScan() {
        phase = "scanning"
        val cb = zxingCallback[0]
        if (cb != null) {
            barcodeView.value?.let { view ->
                view.resume()
                view.decodeSingle(cb)
            }
        }
    }

    // ---- 处理扫码结果（先声明，供 callback / 相册解码引用） ----
    //
    // 微信模式扫到码后立刻在本机弹「确认登录」弹窗：
    // 1. 先查 status —— 拿到出码方的设备类型与登录地点（要显示给用户看）；
    // 2. 弹窗 → 用户点「确认登录」→ 才真正提交 token。
    fun handleResult(raw: String) {
        // 只有本 App 的登录二维码才继续流程：
        // - 不是我们的码 → 轻提示「二维码无效」，继续扫描；
        // - 是我们的码但超过 30 秒有效期 → 轻提示「二维码已过期」，继续扫描。
        val parsed = AuthQrApi.parseQr(raw)
        val t = parsed.token
        if (t == null) {
            toast = "二维码无效"
            scope.launch {
                kotlinx.coroutines.delay(1200)
                if (phase == "scanning") startScan()
            }
            return
        }
        if (parsed.expired) {
            toast = "二维码已过期"
            scope.launch {
                kotlinx.coroutines.delay(1200)
                if (phase == "scanning") startScan()
            }
            return
        }
        phase = "confirming"
        barcodeView.value?.pause()
        scope.launch {
            val at = AuthApi.token(context)
            val email = AuthApi.currentEmail(context)
            val nickname = AuthApi.currentNickname(context)
            if (at.isNullOrBlank() || email.isNullOrBlank()) {
                phase = "error"
                toast = "请先登录后再扫码授权"
                scope.launch {
                    kotlinx.coroutines.delay(1500)
                    if (phase == "error") startScan()
                }
                return@launch
            }
            // 查一次 status，拿到出码方（要登录的那台）的设备与地点
            val info = AuthQrApi.status(t).getOrElse { AuthQrApi.Status("pending") }
            // 服务端查不到这张票据（expired）→ 轻提示「二维码已过期」，
            // 不弹确认框，继续扫描（这是"乱触发"的最后一道闸）。
            if (info.status == "expired") {
                toast = "二维码已过期"
                scope.launch {
                    kotlinx.coroutines.delay(1200)
                    if (phase == "scanning") startScan()
                }
                return@launch
            }
            peerDevice = info.device
            peerGeo = info.geo
            pendingTicket = t
            confirming = false
            // 顺便通知服务端「已扫描」，让出码方把提示改成「已扫描，等待确认」
            scope.launch { AuthQrApi.seen(t) }
            phase = "waiting"
        }
    }

    // ---- 用户点「确认登录」：下发本机 token ----
    fun doConfirm() {
        val t = pendingTicket
        if (t == null || confirming) return
        confirming = true
        scope.launch {
            val at = AuthApi.token(context)
            val email = AuthApi.currentEmail(context)
            val nickname = AuthApi.currentNickname(context)
            if (at.isNullOrBlank() || email.isNullOrBlank()) {
                confirming = false
                phase = "error"
                toast = "登录态已失效，请重新登录"
                scope.launch {
                    kotlinx.coroutines.delay(1500)
                    if (phase == "error") startScan()
                }
                return@launch
            }
            val device = DeviceInfo.collect(context)
            AuthQrApi.confirm(t, at, nickname ?: "", device).fold(
                onSuccess = {
                    confirming = false
                    pendingTicket = null
                    phase = "success"
                    toast = "已确认登录，另一台设备即将登录"
                },
                onFailure = { e ->
                    confirming = false
                    pendingTicket = null
                    phase = "error"
                    toast = e.message ?: "确认失败"
                    scope.launch {
                        kotlinx.coroutines.delay(1500)
                        if (phase == "error") startScan()
                    }
                }
            )
        }
    }

    // ---- 用户点「取消」：撤销票据，出码方会看到「对方已取消」 ----
    fun doCancel() {
        val t = pendingTicket
        pendingTicket = null
        confirming = false
        if (t != null) scope.launch { AuthQrApi.cancel(t) }
        phase = "scanning"
        toast = "已取消本次登录"
        startScan()
    }

    // ---- 从相册选图并解码二维码（相机没权限 / 二维码在相册里时也能用） ----
    // 不用系统的 PhotoPicker，改用自绘底部抽屉
    // （顶部灰色拖动条、可上下拖动调高度、初始高度 85%）。
    var showAlbumSheet by remember { mutableStateOf(false) }

    // 返回键/侧滑返回：确认弹窗打开时先取消确认，不直接退出扫码页。
    // 相册抽屉的返回拦截交给 AlbumPickerSheet 内部处理——它要播放向下滑出动画
    // 之后再回调关闭，这里直接置 false 会让弹窗"瞬间消失"没有动画。
    BackHandler(enabled = pendingTicket != null) {
        doCancel()
    }

    // 选中一张图片 → 解码其中的二维码
    fun handlePickedImage(uri: android.net.Uri) {
        showAlbumSheet = false
        scope.launch {
            val text = withContext(Dispatchers.IO) {
                val bmp = try {
                    context.contentResolver.openInputStream(uri)?.use {
                        BitmapFactory.decodeStream(it)
                    }
                } catch (e: Exception) {
                    null
                }
                bmp?.let { AuthQrApi.decodeBitmap(it) }
            }
            if (text.isNullOrBlank()) {
                toast = "图片里没有找到二维码"
            } else {
                handleResult(text)
            }
        }
    }

    // ---- zxing 回调 ----
    // 加防抖：同一张码在 1.5 秒内只处理一次，防止 zxing 连续回调
    // 重复弹窗。
    val lastScanAt = remember { arrayOf(0L) }
    val callback = remember {
        object : BarcodeCallback {
            override fun barcodeResult(result: BarcodeResult?) {
                val now = System.currentTimeMillis()
                if (now - lastScanAt[0] < 1500L) return
                lastScanAt[0] = now
                result?.text?.let { text -> handleResult(text) }
            }

            override fun possibleResultPoints(points: List<com.google.zxing.ResultPoint?>?) {}
        }
    }
    // 把 callback 交给 startScan（它声明在前面）
    zxingCallback[0] = callback

    LaunchedEffect(Unit) {
        val perm = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA)
        if (perm == PackageManager.PERMISSION_GRANTED) permissionGranted = true
        else permissionLauncher.launch(Manifest.permission.CAMERA)
    }

    DisposableEffect(Unit) {
        onDispose { barcodeView.value?.pause() }
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        if (permissionGranted) {
            AndroidView(
                factory = { ctx ->
                    BarcodeView(ctx)
                },
                modifier = Modifier.fillMaxSize(),
                update = { view ->
                    barcodeView.value = view
                    if (!scanStarted) {
                        scanStarted = true
                        startScan()
                    }
                }
            )

            // 取景框：只画四个白色圆角括号（对齐 Telegram 扫码样式），
            // 没有红线、没有暗色遮罩。裸 BarcodeView 是全屏预览，直接叠在上面。
            // 取景框外围加一层遮罩，颜色与顶部栏一致（黑色半透明），
            // 框内相机画面保持清晰。
            Box(
                modifier = Modifier
                    .fillMaxSize()
            ) {
                Canvas(Modifier.fillMaxSize()) {
                    // 遮罩：整屏减去中间的取景框（even-odd 挖洞）
                    val frame = 250.dp.toPx()
                    val left = (size.width - frame) / 2f
                    val top = (size.height - frame) / 2f
                    val path = androidx.compose.ui.graphics.Path().apply {
                        fillType = androidx.compose.ui.graphics.PathFillType.EvenOdd
                        addRect(androidx.compose.ui.geometry.Rect(0f, 0f, size.width, size.height))
                        addRect(
                            androidx.compose.ui.geometry.Rect(
                                left, top, left + frame, top + frame
                            )
                        )
                    }
                    // 与顶部返回栏同一档的黑色半透明
                    drawPath(path, Color.Black.copy(alpha = 0.35f))
                }
            }
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(250.dp)
            ) {
                Canvas(Modifier.fillMaxSize()) {
                    val stroke = 5.dp.toPx()
                    val len = 26.dp.toPx()
                    val p = stroke / 2
                    val cap = StrokeCap.Round
                    val W = Color.White
                    // 左上
                    drawLine(W, Offset(p, p), Offset(p + len, p), stroke, cap)
                    drawLine(W, Offset(p, p), Offset(p, p + len), stroke, cap)
                    // 右上
                    drawLine(W, Offset(size.width - p, p), Offset(size.width - p - len, p), stroke, cap)
                    drawLine(W, Offset(size.width - p, p), Offset(size.width - p, p + len), stroke, cap)
                    // 左下
                    drawLine(W, Offset(p, size.height - p), Offset(p + len, size.height - p), stroke, cap)
                    drawLine(W, Offset(p, size.height - p), Offset(p, size.height - p - len), stroke, cap)
                    // 右下
                    drawLine(W, Offset(size.width - p, size.height - p), Offset(size.width - p - len, size.height - p), stroke, cap)
                    drawLine(W, Offset(size.width - p, size.height - p), Offset(size.width - p, size.height - p - len), stroke, cap)
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                AppText(text = "需要相机权限才能扫码", size = 16f, color = Color.White)
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TextButton(onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }) {
                        Text("授予权限", color = Color.White)
                    }
                    // 没有相机权限也能用：直接选相册里的二维码图
                    TextButton(onClick = { showAlbumSheet = true }) {
                        Text("从相册选择", color = Color.White)
                    }
                }
            }
        }

        // 顶部返回栏（避开状态栏 / 刘海，避免标题贴到屏幕最上沿）
        // 不再自带背景遮罩：取景框那层遮罩是整屏画的（顶部也在内），
        // 顶栏再叠一层黑会变成双重遮罩（实际约 58% 暗），和下面的亮度不一致。
        // 去掉后整屏亮度统一，标题白字依旧清晰。
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(horizontal = 4.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.Rounded.ArrowBack,
                    contentDescription = "返回",
                    tint = Color.White
                )
            }
            Text(
                text = "扫码登录",
                fontSize = 18.sp,
                fontWeight = FontWeight.Medium,
                color = Color.White
            )
            Spacer(Modifier.weight(1f))
        }

        // 从相册选二维码：移到右下角，按钮放大成标准尺寸
        // （48dp 高的圆角方块 + 图标），不再挤在顶栏的小图标位。
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 20.dp, bottom = 32.dp)
                .size(52.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Color.Black.copy(alpha = 0.45f))
                .clickable { showAlbumSheet = true },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.PhotoLibrary,
                contentDescription = "从相册选择",
                tint = Color.White,
                modifier = Modifier.size(26.dp)
            )
        }
    }

    // ---- 轻提示：统一走系统原生 Toast（动画/圆角/阴影/图标与版本更新页一致） ----
    LaunchedEffect(toast) {
        if (!toast.isNullOrBlank()) {
            Toast.makeText(context, toast, Toast.LENGTH_SHORT).show()
            toast = null
        }
    }

    // ---- 自绘相册选择抽屉（顶部灰色拖动条，可拖拽调高度） ----
    if (showAlbumSheet) {
        AlbumPickerSheet(
            onDismiss = { showAlbumSheet = false },
            onPick = { uri -> handlePickedImage(uri) }
        )
    }

    // ---- 确认登录弹窗（微信模式：弹在扫码端） ----
    pendingTicket?.let {
        QrLoginConfirmDialog(
            device = peerDevice,
            geo = peerGeo,
            nickname = AuthApi.currentNickname(context).orEmpty(),
            confirming = confirming,
            onConfirm = { doConfirm() },
            onCancel = { doCancel() }
        )
    }
}
