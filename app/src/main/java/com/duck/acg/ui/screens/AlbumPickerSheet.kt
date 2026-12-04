package com.duck.acg.ui.screens

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// 自绘相册选择抽屉（替代系统 PhotoPicker）。
//
// 用户要求：
// - 不要系统的选择图片弹窗，自己做一个底部抽屉；
// - 抽屉顶部有灰色拖动条；
// - 拖动条可以自由调整抽屉高度（上下拖动）；
// - 初始高度要高（默认屏幕 85%）。
//
// 实现要点：
// - 遮罩 + 底部圆角面板，拖动条用 detectVerticalDragGestures 改高度比例；
// - 图片来源 MediaStore（Android 13+ 要 READ_MEDIA_IMAGES，
// 更早要 READ_EXTERNAL_STORAGE），没权限时先申请；
// - 缩略图用 Coil 加载 content:// URI。
@Composable
fun AlbumPickerSheet(
    onDismiss: () -> Unit,
    // 选中一张图片。
    onPick: (Uri) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    // 相册权限：13+ 用 READ_MEDIA_IMAGES，之前用 READ_EXTERNAL_STORAGE
    val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_IMAGES
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }
    var granted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
        )
    }
    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted = it }
    LaunchedEffect(Unit) {
        if (!granted) permLauncher.launch(permission)
    }

    // 抽屉高度比例（可拖动调整）→ 见下方动画段落（heightRatio / dragOffset）
    var images by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }

    // 拉取相册图片（按时间倒序，最多 300 张）
    LaunchedEffect(granted) {
        if (!granted) return@LaunchedEffect
        val list = withContext(Dispatchers.IO) {
            val out = ArrayList<Uri>(300)
            runCatching {
                context.contentResolver.query(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    arrayOf(MediaStore.Images.Media._ID),
                    null,
                    null,
                    "${MediaStore.Images.Media.DATE_ADDED} DESC"
                )?.use { cursor ->
                    val idIdx = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                    while (cursor.moveToNext() && out.size < 300) {
                        val id = cursor.getLong(idIdx)
                        out.add(
                            Uri.parse(
                                "content://media/external/images/media/$id"
                            )
                        )
                    }
                }
            }.getOrDefault(emptyList<Uri>())
            out
        }
        images = list
        loaded = true
    }

    // =====动画重做 =====
    //
    // 之前的问题：
    // - 进出动画 280/220ms 太快，不丝滑；
    // - 拖动条直接改 heightRatio → 每帧触发一次重新布局（列表重排），
    // 表现为"往下一瞬、瞬到下面一点"而且很卡。
    //
    // 现在：
    // - 进出加长到 420/300ms，缓动更柔和；
    // - 拖动期间只改 graphicsLayer 的 translationY（纯位移，零布局），
    // 完全跟手；
    // - 松手后用一条动画同时把「位移归零」与「高度比例变化」插值到位
    // （减速缓动），像 iOS 那样有收尾的顺滑感。
    val animIn = remember { Animatable(0f) }
    var dismissed by remember { mutableStateOf(false) }

    // 拖动中的位移（像素）：只做视觉位移，不触发任何布局
    var dragOffset by remember { mutableFloatStateOf(0f) }
    // 目标高度比例（松手后动画到的值）
    var heightRatio by remember { mutableFloatStateOf(0.85f) }

    // 进场动画跑完前先挂轻量占位块，跑完才真正加载缩略图。
    // 原因：一进面板就让 Coil 同时解码 300 张大图 + 上传 GPU，会抢占动画帧时间，
    // 肉眼就是"只有 30 帧"的卡顿。动画与图片加载错开后，位移/透明度走纯图层变换，
    // 能跑满屏幕刷新率（120Hz 屏即 120 帧）。
    var animReady by remember { mutableStateOf(false) }

    // 进场：560ms，缓动柔顺
    LaunchedEffect(Unit) {
        animIn.animateTo(1f, tween(durationMillis = 560, easing = IOS_EASING))
        animReady = true
    }

    // 退出：播完向下滑出动画再通知外部关闭（420ms，明显看到滑出过程）
    fun dismiss() {
        if (dismissed) return
        dismissed = true
        scope.launch {
            animIn.animateTo(0f, tween(durationMillis = 420, easing = IOS_EASING))
            onDismiss()
        }
    }

    // 返回键/侧滑返回：走 dismiss()，先播向下滑出动画再关闭，不直接消失。
    BackHandler(enabled = !dismissed) { dismiss() }

    Box(modifier = Modifier.fillMaxSize()) {
        // 遮罩：点外面关闭（随动画淡入淡出）
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = animIn.value }
                .background(Color.Black.copy(alpha = 0.35f))
                .clickable { dismiss() }
        )

        BoxWithConstraints(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
        ) {
            val maxH = maxHeight
            // 结构：外层 = 可见区域（高度随比例变，只裁剪）；
            // 内层 = 固定满高内容（网格尺寸不变 → 动画期间不重排、不卡）。
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height((maxH * heightRatio).coerceIn(220.dp, maxH))
                    // 位移 = 进场动画位移 + 拖动跟手位移（纯 graphicsLayer，不重排）
                    .graphicsLayer {
                        translationY = (1f - animIn.value) * size.height + dragOffset
                    }
                    .clip(RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp))
                    .background(MaterialTheme.colorScheme.surface)
            ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(maxH)
            ) {
                // 顶部灰色拖动条：可上下拖动自由调整高度
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(26.dp)
                        .pointerInput(Unit) {
                            val maxPx = with(density) { maxH.toPx() }.coerceAtLeast(1f)
                            var toRatio = 0f
                            detectVerticalDragGestures(
                                onDragStart = {
                                    // 拖动过程中 heightRatio 不变，这里只作为计算基准
                                    toRatio = heightRatio
                                },
                                onDragEnd = {
                                    // 修复松手动画必须从"当前跟手位移"起步。
                                    // 之前用 fromOffset（按下时的值，通常为 0），
                                    // 会把整段拖动位移瞬间抹掉 → 面板先弹回原处再动画到目标位置。
                                    val startOffset = dragOffset
                                    val startRatio = heightRatio
                                    val endRatio = toRatio
                                    scope.launch {
                                        val progress = Animatable(0f)
                                        progress.animateTo(
                                            1f,
                                            tween(durationMillis = 380, easing = DecelerateCurve)
                                        ) {
                                            dragOffset = startOffset * (1f - value)
                                            heightRatio = startRatio + (endRatio - startRatio) * value
                                        }
                                        dragOffset = 0f
                                        heightRatio = endRatio
                                    }
                                },
                                onDragCancel = {
                                    val startOffset = dragOffset
                                    scope.launch {
                                        val progress = Animatable(0f)
                                        progress.animateTo(
                                            1f,
                                            tween(durationMillis = 220, easing = DecelerateCurve)
                                        ) {
                                            dragOffset = startOffset * (1f - value)
                                        }
                                        dragOffset = 0f
                                    }
                                }
                            ) { change, dragAmount ->
                                change.consume()
                                // 位移限制在可用高度区间内，避免越界后松手时"橡皮筋"长距离回弹
                                val upLimit = (heightRatio - 1f) * maxPx
                                val downLimit = (heightRatio - 0.35f) * maxPx
                                dragOffset = (dragOffset + dragAmount).coerceIn(upLimit, downLimit)
                                // 目标高度比例（向上拖 → 高度变大）
                                toRatio = (heightRatio - dragOffset / maxPx).coerceIn(0.35f, 1f)
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(width = 38.dp, height = 4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(Color(0xFFC7C7CC))
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .padding(bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "选择图片",
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "取消",
                        color = Color(0xFF8E8E93),
                        fontSize = 14.sp,
                        modifier = Modifier
                            .clickable { dismiss() }
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                    )
                }

                when {
                    !granted -> {
                        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Text(
                                text = "需要相册权限才能选图",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 14.sp
                            )
                        }
                    }
                    !loaded -> {
                        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Text(
                                text = "正在读取相册…",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 14.sp
                            )
                        }
                    }
                    images.isEmpty() -> {
                        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Text(
                                text = "相册里没有图片",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 14.sp
                            )
                        }
                    }
                    else -> {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(3),
                            // 内层 Column 固定满高 → 网格用 weight 占剩余空间
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                                start = 2.dp, end = 2.dp, bottom = 24.dp
                            ),
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            items(images, key = { it.toString() }) { uri ->
                                val cellMod = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(2.dp))
                                    // 选中：先播滑出动画，再通知外部（避免闪切）
                                    .clickable {
                                        if (!dismissed) {
                                            dismissed = true
                                            scope.launch {
                                                animIn.animateTo(
                                                    0f,
                                                    tween(durationMillis = 420, easing = IOS_EASING)
                                                )
                                                onPick(uri)
                                            }
                                        }
                                    }
                                if (animReady) {
                                    AsyncImage(
                                        model = ImageRequest.Builder(context)
                                            .data(uri)
                                            // 只按网格显示尺寸解码，不让 Coil 解全尺寸大图占帧
                                            .size(320)
                                            .memoryCachePolicy(CachePolicy.ENABLED)
                                            .diskCachePolicy(CachePolicy.ENABLED)
                                            // 流畅度优化：相册缩略图网格关闭淡入，避免滑动时逐帧重绘
                                            .crossfade(false)
                                            .build(),
                                        contentDescription = null,
                                        modifier = cellMod,
                                        contentScale = androidx.compose.ui.layout.ContentScale.Crop
                                    )
                                } else {
                                    // 进场动画期间：面板同色空白占位（不是灰色块），零解码开销、满帧
                                    Box(cellMod.background(MaterialTheme.colorScheme.surface))
                                }
                            }
                        }
                    }
                }
            }
            }
        }
    }
}

// iOS 风格缓动：先快后缓，收尾柔顺（与 App 内其它覆盖页一致）。
private val IOS_EASING = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)

// 减速缓动：拖动松手后的收尾动画用。
// 起步快、尾巴长（像被"吸"到位），Compose 1.9 没有 DecelerateEasing，
// 这里用同形状的 cubic-bezier 手写一条（0.05, 0.7, 0.1, 1）。
private val DecelerateCurve = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
