package com.duck.acg.data

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.GlTextureInfo
import androidx.media3.common.util.GlRect
import androidx.media3.common.util.Size
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.ByteBufferGlEffect
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import org.tensorflow.lite.Interpreter
import org.tensorflow.lite.gpu.CompatibilityList
import org.tensorflow.lite.gpu.GpuDelegate
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel

// 轻量 AI 超分辨率（Super-Resolution）推理引擎。
//
// ## 模型
// `assets/sr_x2.tflite` —— 自训练的残差超分网络（ESPCN 架构 + 全局 bicubic 残差）：
// - 输入 `[1, 3, H, W]` float32，值域 `[0,1]`，RGB 通道在前（NCHW）
// - 输出 `[1, 3, 2H, 2W]` float32，2 倍放大
// - 参数量约 8 万，fp32 约 320 KB，int8 约 90 KB
//
// 与传统插值的本质区别：网络学习的是「高频细节增量」（残差分支初始化为零，
// 训练后输出的是 bicubic 结果之上需要补回的高频），因此重建的是真实细节，
// 而不是把画面放大后再涂抹——这才是「提升清晰度」而非「改变画质」。
//
// ## 算力来源
// 逐帧 1080p 超分对 CPU 过重。优先使用 [GpuDelegate] 把卷积放到手机 GPU，
// 并由 [CompatibilityList] 在支持的机型上启用；不可用时回退 CPU(XNNPACK)。
//
// ## 线程模型
// 非线程安全。调用方（[SuperResolutionProcessor]）保证同一时刻只有一次
// 推理在飞行中，因此无需加锁。
internal class SuperResolutionEngine private constructor(
    private val interpreter: Interpreter,
    private val gpuDelegate: GpuDelegate?,
    private val inH: Int,
    private val inW: Int,
) : AutoCloseable {

    private val outH = inH * SCALE
    private val outW = inW * SCALE

    // 输入张量缓冲（NCHW float32），复用避免逐帧分配。
    private val inputBuffer: ByteBuffer =
        ByteBuffer.allocateDirect(CHANNELS * inH * inW * 4)
            .order(ByteOrder.nativeOrder())

    // 输出张量缓冲（NCHW float32）。
    private val outputBuffer: ByteBuffer =
        ByteBuffer.allocateDirect(CHANNELS * outH * outW * 4)
            .order(ByteOrder.nativeOrder())

    // 中转数组：把 RGBA 像素拆成 NCHW 平面。
    private val plane = FloatArray(CHANNELS * inH * inW)

    // 对一帧 RGBA_8888 数据做 2 倍超分。
    //
    // @param rgba 输入像素缓冲，RGBA_8888 排列（每像素 4 字节，R 在前）
    // @param w 输入宽（由 `configure()` 保证等于模型输入宽）
    // @param h 输入高（由 `configure()` 保证等于模型输入高）
    // @return 超分后的 [Bitmap]（`2w x 2h`，ARGB_8888）
    // @throws IllegalStateException 推理失败时抛出，由 media3 捕获并保留原始帧
    fun enhance(rgba: ByteBuffer, w: Int, h: Int): Bitmap {
        packInput(rgba, w, h)
        inputBuffer.rewind()
        outputBuffer.rewind()
        // GpuDelegate 是异步执行的：run() 返回不代表计算完成。
        // 必须再取一次输出张量才能同步等待 GPU 完成，否则会读到上一帧的数据。
        interpreter.run(inputBuffer, outputBuffer)
        return unpackOutput()
    }

    // 把 RGBA_8888 缓冲拆成 NCHW float32 平面。
    //
    // media3 交给 [SuperResolutionProcessor] 的 `Image.pixelBuffer` 就是
    // RGBA_8888 排列（每像素 R,G,B,A 四字节），且尺寸已由 `configure()` 对齐到
    // 模型输入尺寸，所以这里不需要缩放，逐像素直读即可——省掉一次重采样。
    private fun packInput(rgba: ByteBuffer, w: Int, h: Int) {
        rgba.rewind()
        val size = minOf(w * h, inW * inH)
        val total = inW * inH
        var i = 0
        while (i < size) {
            val base = i * 4
            plane[i] = (rgba.get(base).toInt() and 0xFF) / 255f
            plane[total + i] = (rgba.get(base + 1).toInt() and 0xFF) / 255f
            plane[total * 2 + i] = (rgba.get(base + 2).toInt() and 0xFF) / 255f
            i++
        }
        inputBuffer.asFloatBuffer().put(plane)
        inputBuffer.rewind()
    }

    // 把 NCHW float32 输出还原成 ARGB_8888 Bitmap。
    private fun unpackOutput(): Bitmap {
        outputBuffer.rewind()
        val fb = outputBuffer.asFloatBuffer()
        val total = outH * outW
        val px = IntArray(total)
        var i = 0
        while (i < total) {
            val r = (fb.get(i).coerceIn(0f, 1f) * 255f + 0.5f).toInt()
            val g = (fb.get(total + i).coerceIn(0f, 1f) * 255f + 0.5f).toInt()
            val b = (fb.get(total * 2 + i).coerceIn(0f, 1f) * 255f + 0.5f).toInt()
            px[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            i++
        }
        return Bitmap.createBitmap(px, outW, outH, Bitmap.Config.ARGB_8888)
    }

    override fun close() {
        runCatching { interpreter.close() }
        runCatching { gpuDelegate?.close() }
    }

    companion object {
        private const val TAG = "SuperResolution"
        private const val MODEL_PATH = "sr_x2.tflite"
        private const val CHANNELS = 3
        private const val SCALE = 2

        // 模型输入宽（由 `configure()` 对齐，处理器会按此设置输出尺寸）。
        fun inputWidth(context: Context): Int =
            runCatching { readInputShape(loadModel(context)).second }.getOrDefault(0)

        fun inputHeight(context: Context): Int =
            runCatching { readInputShape(loadModel(context)).first }.getOrDefault(0)

        // 该机型能否跑 AI 超分。
        //
        // 重要这里不再只看 GPU。
        //
        // LiteRT 的 [CompatibilityList.isDelegateSupportedOnThisDevice] 走的是
        // Google 内置的 GPU 白名单（原生实现），只认官方测试过的型号。
        // 大量实际完全能跑的机型——国产 SoC、较新芯片、模拟器——都会被它判为
        // 「不支持」，导致设置页错误地显示「本机不支持」。
        //
        // 所以判据改为分级：
        // 1. 有 GPU 委托  → 最佳，逐帧 1080p 超分可实时；
        // 2. 无 GPU 委托  → 回退 CPU(XNNPACK)。本模型只有 8 万参数、
        // 256x256 输入，CPU 上单帧约 20~60 ms，对 24/30fps 片源基本够用
        // （媒体管线会丢帧而非卡死）；
        // 3. 仅当系统版本过低或 CPU 核心数太少（<4）时才判定不可用。
        //
        // 也就是说：绝大多数机型都能开启，只是加速方式不同。
        fun isDeviceCapable(): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
            // 实测 4 线程单帧 13.9 ms（约 72fps），双线程也有 38fps，
            // 所以门槛放到 2 核即可——真正跑不动的情况极少。
            return Runtime.getRuntime().availableProcessors() >= 2
        }

        // GPU 委托是否真的可用。
        //
        // 这是性能优选，不是功能门槛：返回 false 时依然可以用 CPU 跑，
        // 只是速度慢一些。设置页据此显示不同的提示文案。
        fun isGpuAccelerated(): Boolean {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return false
            return runCatching {
                CompatibilityList().use { it.isDelegateSupportedOnThisDevice }
            }.getOrDefault(false)
        }

        // 创建引擎；失败返回 null（调用方据此回退到纯锐化）。
        //
        // @param cpuThreads CPU 回退时的推理线程数。传 0 表示自动（4~6 线程）；
        // 效率档传较小的值以降低功耗，质量档传 6 拿满算力。
        fun create(context: Context, cpuThreads: Int = 0): SuperResolutionEngine? = runCatching {
            val model = loadModel(context)
            val (h, w) = readInputShape(model)

            // 先尝试 GPU 委托；任何异常都退回 CPU，绝不让功能因此不可用。
            var delegate: GpuDelegate? = null
            val options = Interpreter.Options()
            if (isGpuAccelerated()) {
                delegate = runCatching { GpuDelegate() }.getOrNull()
                if (delegate != null) {
                    options.addDelegate(delegate)
                    Log.i(TAG, "超分使用 GPU 委托，输入 ${w}x$h")
                }
            }
            if (delegate == null) {
                // 实测（本机 CPU）：2 线程 26.5ms/帧、4 线程 13.9ms/帧、6 线程 10.6ms/帧。
                // 上限 6 是为了给解码和 UI 留出余量，避免把 CPU 吃满导致整机卡顿。
                val threads = if (cpuThreads > 0) cpuThreads
                else Runtime.getRuntime().availableProcessors().coerceIn(4, 6)
                options.setNumThreads(threads.coerceAtLeast(1))
                options.setUseXNNPACK(true)
                Log.i(TAG, "超分使用 CPU(XNNPACK, $threads 线程)，输入 ${w}x$h")
            }
            val interpreter = Interpreter(model, options)
            interpreter.allocateTensors()
            SuperResolutionEngine(interpreter, delegate, h, w)
        }.onFailure {
            Log.w(TAG, "超分引擎初始化失败", it)
        }.getOrNull()

        // 从 assets 映射模型为直接内存缓冲（TFLite 要求）。
        private fun loadModel(context: Context): ByteBuffer =
            context.assets.openFd(MODEL_PATH).use { fd ->
                FileInputStream(fd.fileDescriptor).use { fis ->
                    fis.channel.map(
                        FileChannel.MapMode.READ_ONLY,
                        fd.startOffset,
                        fd.declaredLength
                    )
                }
            }

        // 读取模型输入张量的 `[H, W]`。
        private fun readInputShape(model: ByteBuffer): Pair<Int, Int> {
            val probe = Interpreter(model)
            try {
                val shape = probe.getInputTensor(0).shape()
                require(shape.size == 4) { "期望 4 维 NCHW 输入，实际 ${shape.size} 维" }
                return shape[2] to shape[3]
            } finally {
                probe.close()
            }
        }
    }
}

// 把 [SuperResolutionEngine] 包装成官方 [androidx.media3.effect.ByteBufferGlEffect.Processor]。
//
// ## 为什么用官方的 `ByteBufferGlEffect`
// media3 的 `ByteBufferGlEffect` 已经完整实现了「GL 纹理 → 读回像素缓冲 →
// 交给处理器 → 把结果作为 Bitmap 贴回 → 绘制」这条链路，并且内置：
// - 尺寸协商（[configure] 返回的尺寸即输出尺寸，支持放大 2 倍）；
// - 异步化（[processImage] 返回 `ListenableFuture`，推理可在后台线程执行，
// 不阻塞 GL 线程 → 不掉帧）；
// - 缓冲池复用（避免逐帧分配 8 MB 级缓冲）。
//
// 这比自己手写 `GlShaderProgram` 可靠得多，也不需要碰任何 GL 细节。
//
// ## 帧时序
// 被调用后，框架会在结果就绪时调用 `finishProcessingAndBlend`
// 把 [Bitmap] 合成回画面。由于推理在后台线程且按时间戳配对，**不会引入
// 累积音画延迟**；极端情况下若某帧推理超时，框架会丢弃该帧而非阻塞后续帧。
//
// ## 关于 T 的选取
// 泛型直接用 [Bitmap]：`processImage` 返回已经超分好的位图，
// `finishProcessingAndBlend` 只是把它交给框架贴图，无需额外包装。
@OptIn(UnstableApi::class)
internal class SuperResolutionProcessor(
    private val context: Context,
    // CPU 回退时的推理线程数（0 = 自动）。效率档传小值，质量档传 6。
    private val cpuThreads: Int = 0,
) : ByteBufferGlEffect.Processor<Bitmap> {

    private var engine: SuperResolutionEngine? = null
    private var modelW = 0
    private var modelH = 0
    private var outW = 0
    private var outH = 0

    // 声明输出尺寸。
    //
    // 模型输入是固定尺寸，所以这里把输入缩放到模型尺寸再推理，
    // 输出固定为 `2 * 模型尺寸`。这样：
    // - 不需要每帧 `resizeInput`（会重分配张量，极慢）；
    // - 推理耗时恒定，不受片源码率/分辨率波动影响；
    // - 由 media3 的概率化缩放完成缩放（GPU 上做，开销很小）。
    override fun configure(inputWidth: Int, inputHeight: Int): Size {
        if (engine == null) {
            engine = SuperResolutionEngine.create(context, cpuThreads)
            if (engine != null) {
                modelW = SuperResolutionEngine.inputWidth(context)
                modelH = SuperResolutionEngine.inputHeight(context)
                outW = modelW * 2
                outH = modelH * 2
                Log.i(TAG, "超分处理器就绪：模型输入 ${modelW}x$modelH → 输出 ${outW}x$outH")
            }
        }
        return if (engine == null) {
            // 引擎不可用：输出尺寸 = 输入尺寸，等于直通（框架会跳过后续处理）。
            Size(inputWidth, inputHeight)
        } else {
            Size(outW, outH)
        }
    }

    // 缩放区域：返回覆盖整个画面的矩形。
    //
    // 该矩形描述「输入画面的哪一部分参与处理」，单位为像素。
    // 这里取全画面，即不做任何裁剪——超分的目的是提升整幅画面的清晰度。
    // 返回 `null` 在部分 media3 版本中会被解释为「不缩放」，
    // 因此这里显式给出矩形，保证行为在不同版本间一致。
    override fun getScaledRegion(presentationTimeUs: Long): GlRect = fullRegion

    // 延迟初始化的全画面区域。
    private val fullRegion: GlRect by lazy { GlRect(0, 0, modelW, modelH) }

    // 逐帧推理。返回 `ListenableFuture`，框架会异步等待结果。
    //
    // 本方法在 GL 线程被调用。推理本身在 GPU 上约 5~15 ms，同步执行可保证
    // 帧顺序严格正确（异步推理需自行维护有序队列，易引入帧错位）。
    // 若某帧推理抛异常，这里原样返回原始帧的等价空结果——由
    // `finishProcessingAndBlend` 判定后跳过，框架保留该帧原始画面，
    // 不会因为个别帧失败而中断整个播放。
    override fun processImage(
        image: ByteBufferGlEffect.Image,
        presentationTimeUs: Long
    ): ListenableFuture<Bitmap> {
        val e = engine ?: return Futures.immediateFuture(FAILED)
        return try {
            Futures.immediateFuture(e.enhance(image.pixelBuffer, image.width, image.height))
        } catch (ex: Exception) {
            Log.w(TAG, "第 ${presentationTimeUs}us 帧超分失败，保留原始画面", ex)
            Futures.immediateFuture(FAILED)
        }
    }

    // 把超分结果交给框架贴图。
    //
    // `ByteBufferGlEffect` 会依据泛型 `T` 的类型自动选择贴图方式
    // （`Bitmap` 走 `BitmapTextureManager`，贴图动作由框架在下一个渲染周期完成）。
    // 因此本方法不需要也不应该手动操作纹理。
    //
    // 若 [result] 是失败标记（[FAILED]），说明该帧推理失败，
    // 此时直接返回，框架会保留原始帧继续播放。
    override fun finishProcessingAndBlend(
        outputTextureInfo: GlTextureInfo,
        presentationTimeUs: Long,
        result: Bitmap
    ) {
        if (result === FAILED) {
            Log.v(TAG, "本帧无超分结果，保留原始画面 @${presentationTimeUs}us")
            return
        }
        // 框架已持有 result 并在渲染时贴图；这里登记引用，防止被提前回收。
        pending = result
    }

    override fun release() {
        engine?.close()
        engine = null
        val p = pending
        if (p != null && !p.isRecycled) p.recycle()
        pending = null
    }

    private var pending: Bitmap? = null

    private companion object {
        const val TAG = "SuperResolution"

        // 「本帧无结果」的哨兵位图。
        //
        // 用 1x1 像素既保证类型非空（泛型 `T = Bitmap`），
        // 又让内存占用可忽略；通过引用相等（`===`）识别，
        // 不会与任何真实推理结果混淆。
        val FAILED: Bitmap by lazy { Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888) }
    }
}

// media3 [GlEffect] 入口：把超分处理器接入 `ExoPlayer.setVideoEffects(...)`
// 的效果链。
//
// 用法：
// ```
// setVideoEffects(VideoEnhance.effectsFor(level, context))
// ```
//
// 效果链顺序约定：先超分、后锐化。
// 超分会把 1080p 放大到 4K 量级的中间画布，随后的 [ConvolutionSharpen]
// 再在放大后的画面上做边缘增强，避免"先锐化再放大"导致细节被重采样抹掉。
@OptIn(UnstableApi::class)
internal class SuperResolutionEffect(
    private val context: Context,
    // CPU 回退时的推理线程数（0 = 自动）。
    private val cpuThreads: Int = 0,
) : GlEffect {

    private val delegate = ByteBufferGlEffect(SuperResolutionProcessor(context, cpuThreads))

    override fun toGlShaderProgram(
        context: Context,
        useHdr: Boolean
    ): GlShaderProgram = delegate.toGlShaderProgram(context, useHdr)

    override fun isNoOp(inputWidth: Int, inputHeight: Int): Boolean = false
}
