package com.duck.acg.data

import android.content.Context
import android.os.Build
import androidx.annotation.OptIn
import androidx.media3.common.Effect
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector

// 播放增强：硬件解码开关 + 画质增强效果链。
//
// ## 硬件解码
// ExoPlayer 默认就走硬解（MediaCodec）。这里额外打开
// `setEnableDecoderFallback(true)`：解码器初始化或运行失败时自动换下一个候选
// 解码器（含软解），这是「默认开启 + 自动回退」的实现方式，避免部分机型
// 遇到不支持的编码直接黑屏。
//
// 关闭开关时改用 [softwareOnlySelector]，把候选解码器过滤成纯软件实现。
//
// ## 画质增强
// 通过 `ExoPlayer.setVideoEffects(List<Effect>)` 挂 GPU 实时滤镜。
// 官方文档明确列出以下限制（全部已在本实现中规避）：
// - 需要 `androidx.media3:media3-effect` 在运行时类路径上（build.gradle 已引入）；
// - 仅对默认的 MediaCodecVideoRenderer 生效（本项目未替换视频渲染器）；
// - 必须在 `prepare()` 之前至少调用一次 `setVideoEffects`（见各播放器的调用点）；
// - 不支持 DRM 内容（本项目播放的都是普通在线/本地视频）；
// - 不支持会修改帧时间戳的效果（本实现全部是逐帧色彩/卷积效果，不碰时间戳）。
//
// 所有效果都在 GPU 片元着色器上逐帧处理，不占解码器算力。
@OptIn(UnstableApi::class)
object VideoEnhance {

    // 构建指定档位的效果链。返回空列表表示不启用画质增强。
    //
    // 设计原则只做清晰度，不做调色。
    // 早期版本混入了 Contrast 和 HslAdjustment，
    // 导致画面变暗、颜色过艳——那两个是调色效果，与"清晰度"无关。
    //
    // 两档都用 [GpuDetailEffect]（单 pass 片元着色器 + 小片源自动放大），
    // 差别在「采样半径 + 增强强度」：
    // - 效率档（[VIDEO_ENHANCE_STANDARD]）：3x3 邻域、强度 0.35，GPU 开销极低；
    // - 质量档（[VIDEO_ENHANCE_STRONG]）：5x5 邻域、强度 0.75，线条更锐利。
    //
    // 两条链都没有任何 AI 推理（之前 LiteRT 逐帧推理拖垮了 30fps 播放），
    // 全部在 GPU 上完成，所以不会卡顿、也不占 CPU 解码算力。
    //
    // @param level 档位常量（[VIDEO_ENHANCE_*]）
    // @param context 参数保留以兼容调用方；GPU 效果链不需要它
    fun effectsFor(level: String, context: Context? = null): List<Effect> = when (level) {
        VIDEO_ENHANCE_STANDARD -> listOf(
            GpuDetailEffect(strength = 0.35f, radius = 1f),
        )

        // 质量档；vivid（极致）/ sr（AI 超分）是旧版本档位，
        // 设置页已合并为两档，统一按质量档处理，避免旧设置跑出已删掉的效果。
        VIDEO_ENHANCE_STRONG, VIDEO_ENHANCE_VIVID, VIDEO_ENHANCE_SR -> listOf(
            GpuDetailEffect(strength = 0.75f, radius = 2f),
        )

        else -> emptyList()
    }

    // AI 超分在当前设备是否可用。
    //
    // 判据见 [SuperResolutionEngine.isDeviceCapable]：只要系统版本够、CPU 核心数
    // 达标就可用（GPU 只是加速项，不是门槛）。绝大多数机型都会返回 true。
    // 注意这里只做能力探测，不创建引擎；实际可用性由
    // 在首帧 `configure()` 时最终决定。
    fun isSuperResolutionUsable(): Boolean = runCatching {
        SuperResolutionEngine.isDeviceCapable()
    }.getOrDefault(false)

    // 超分是否跑在 GPU 上（false = 走 CPU，速度慢些但功能可用）。
    fun isSuperResolutionGpuAccelerated(): Boolean = runCatching {
        SuperResolutionEngine.isGpuAccelerated()
    }.getOrDefault(false)

    // 按设置构建 RenderersFactory。
    //
    // @param hardwareDecoding true=优先硬解并允许回退软解；false=强制软解。
    fun renderersFactory(context: Context, hardwareDecoding: Boolean): DefaultRenderersFactory =
        DefaultRenderersFactory(context)
            // 解码器失败自动回退，是「默认硬解但不会黑屏」的关键保障。
            .setEnableDecoderFallback(true)
            .apply {
                if (!hardwareDecoding) {
                    setMediaCodecSelector(softwareOnlySelector)
                }
            }

    // 强制软解的选择器：把候选解码器过滤成仅保留纯软件实现
    // （`MediaCodecInfo.softwareOnly == true`，即 `OMX.google.*` / `c2.android.*`）。
    //
    // 若设备上一个软件解码器都没有（极罕见），回退到全量列表，
    // 避免直接播不出来——此时行为等同硬解。
    private val softwareOnlySelector = MediaCodecSelector { mimeType, requiresSecureDecoder, requiresTunnelingDecoder ->
        val all = MediaCodecSelector.DEFAULT.getDecoderInfos(
            mimeType,
            requiresSecureDecoder,
            requiresTunnelingDecoder
        )
        val software = all.filter { it.softwareOnly }
        software.ifEmpty { all }
    }

    // 该设备的画质增强是否可用。
    //
    // media3-effect 的效果链建立在 OpenGL ES 2.0 上，API 21+ 即可用。
    // 这里仍做一次下限判断，保证在极端低版本设备上不启用效果链。
    fun isSupported(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP
}
