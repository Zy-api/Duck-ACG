package com.duck.acg.data

import android.content.Context
import android.opengl.GLES20
import androidx.annotation.OptIn
import androidx.media3.common.GlObjectsProvider
import androidx.media3.common.GlTextureInfo
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.GlEffect
import androidx.media3.effect.GlShaderProgram
import java.util.concurrent.Executor

// GPU 实时画质增强（Anime4K 思路的单 pass 实现）。
//
// ## 为什么不用 AI 推理
// 之前用 LiteRT 逐帧推理（`SuperResolutionEngine`），每帧要在 GL 线程上做
// 「缩放 → 推理 → 反量化 → 建 Bitmap → 上传纹理」，1080p 下光反量化就是
// 26 万像素的逐通道循环，实测直接拖垮 30fps 播放。
// Anime4K 在 mpv 里之所以流畅，是因为它全部跑在 GPU 着色器上，没有 CPU 往返。
//
// ## 算法
// 单 fragment pass，采样 3x3 邻域（质量档用 5x5），做三件事：
// 1. 高斯模糊作为基准，取 `原图 - 模糊` 得到亮度高频；
// 2. 用水平/垂直亮度梯度估计边缘强度，边缘处减弱增强，避免白边振铃；
// 3. 用 3x3 亮度 min/max 夹紧结果，保证不会出现溢出白边。
// 只改亮度、保持色度，所以不会出现"变暗/偏色"。
//
// ## 输出分辨率
// 小分辨率片源会放大到最多 2 倍（上限 1920x1080），
// 让 480p/720p 得到真实的细节补偿；1080p 及以上只做增强、不放大，
// 避免无意义的 4 倍像素开销。
@OptIn(UnstableApi::class)
class GpuDetailEffect(
    // 增强强度：0 关闭，建议 0.2 ~ 1.0。
    private val strength: Float,
    // 采样半径倍数：1 = 3x3 邻域（轻量），2 = 5x5 邻域（更强）。
    private val radius: Float,
) : GlEffect {

    override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram =
        GpuDetailProgram(strength, radius)
}

@OptIn(UnstableApi::class)
private class GpuDetailProgram(
    private val strength: Float,
    private val radius: Float,
) : GlShaderProgram {

    private var program: GlProgram? = null

    private var inputListener: GlShaderProgram.InputListener? = null
    private var outputListener: GlShaderProgram.OutputListener? = null
    private var errorListener: GlShaderProgram.ErrorListener? = null
    private var errorExecutor: Executor? = null

    private var inputWidth = 0
    private var inputHeight = 0
    private var outputWidth = 0
    private var outputHeight = 0

    private val textures = mutableListOf<GlTextureInfo>()
    private val freeTextures = ArrayDeque<GlTextureInfo>()

    override fun setInputListener(listener: GlShaderProgram.InputListener) {
        inputListener = listener
    }

    override fun setOutputListener(listener: GlShaderProgram.OutputListener) {
        outputListener = listener
    }

    override fun setErrorListener(executor: Executor, listener: GlShaderProgram.ErrorListener) {
        errorExecutor = executor
        errorListener = listener
    }

    override fun queueInputFrame(
        glObjectsProvider: GlObjectsProvider,
        inputTexture: GlTextureInfo,
        presentationTimeUs: Long,
    ) {
        try {
            configure(inputTexture.width, inputTexture.height)
            val output = obtainOutputTexture()
            render(inputTexture, output)
            outputListener?.onOutputFrameAvailable(output, presentationTimeUs)
            inputListener?.onInputFrameProcessed(inputTexture)
            inputListener?.onReadyToAcceptInputFrame()
        } catch (e: Exception) {
            reportError(e)
        }
    }

    override fun releaseOutputFrame(outputTexture: GlTextureInfo) {
        freeTextures.addLast(outputTexture)
    }

    override fun signalEndOfCurrentInputStream() {
        outputListener?.onCurrentOutputStreamEnded()
    }

    override fun flush() {
        // 无跨帧状态，无需重置
    }

    override fun release() {
        textures.forEach { runCatching { it.release() } }
        textures.clear()
        freeTextures.clear()
        runCatching { program?.delete() }
        program = null
    }

    private fun reportError(e: Exception) {
        val wrapped = if (e is VideoFrameProcessingException) e
        else VideoFrameProcessingException(e)
        errorExecutor?.execute { errorListener?.onError(wrapped) }
    }

    private fun configure(width: Int, height: Int) {
        if (width == inputWidth && height == inputHeight && program != null) return

        inputWidth = width
        inputHeight = height

        // 小片源放大补细节，1080p 及以上不放大（只增强），避免 4 倍像素白烧 GPU。
        val scale = minOf(MAX_SCALE, MAX_WIDTH / width.toFloat(), MAX_HEIGHT / height.toFloat())
            .coerceAtLeast(1f)
        outputWidth = ((width * scale).toInt() / 2) * 2
        outputHeight = ((height * scale).toInt() / 2) * 2

        program?.delete()
        program = GlProgram(VERTEX_SHADER, FRAGMENT_SHADER).apply {
            setBufferAttribute("aFramePosition", QUAD_POSITIONS, 4)
            setBufferAttribute("aTexSamplingCoord", QUAD_TEX_COORDS, 4)
        }

        textures.forEach { runCatching { it.release() } }
        textures.clear()
        freeTextures.clear()
    }

    private fun obtainOutputTexture(): GlTextureInfo {
        freeTextures.removeFirstOrNull()?.let { return it }
        // 最多保留 3 个纹理，防止下游积压时无限增长。
        if (textures.size >= 3) {
            val oldest = textures.removeAt(0)
            runCatching { oldest.release() }
        }
        val texId = GlUtil.createTexture(outputWidth, outputHeight, /* useHighPrecisionColorComponents= */ true)
        val fboId = createFramebuffer(texId)
        val info = GlTextureInfo(texId, fboId, /* rboId= */ -1, outputWidth, outputHeight)
        textures.add(info)
        return info
    }

    private fun createFramebuffer(texId: Int): Int {
        val ids = IntArray(1)
        GLES20.glGenFramebuffers(1, ids, 0)
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, ids[0])
        GLES20.glFramebufferTexture2D(
            GLES20.GL_FRAMEBUFFER,
            GLES20.GL_COLOR_ATTACHMENT0,
            GLES20.GL_TEXTURE_2D,
            texId,
            0
        )
        GlUtil.checkGlError()
        return ids[0]
    }

    private fun render(input: GlTextureInfo, output: GlTextureInfo) {
        val p = program ?: throw IllegalStateException("GlProgram 未初始化")
        GlUtil.focusFramebufferUsingCurrentContext(output.fboId, output.width, output.height)
        GLES20.glClearColor(0f, 0f, 0f, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)

        p.use()
        p.setSamplerTexIdUniform("uTexSampler", input.texId, 0)
        p.setFloatsUniform("uTexelSize", floatArrayOf(1f / input.width, 1f / input.height))
        p.setFloatUniform("uStrength", strength)
        p.setFloatUniform("uRadius", radius)
        p.bindAttributesAndUniforms()
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GlUtil.checkGlError()
    }

    private companion object {
        private const val MAX_SCALE = 2f
        private const val MAX_WIDTH = 1920f
        private const val MAX_HEIGHT = 1080f

        private val QUAD_POSITIONS = floatArrayOf(
            -1f, -1f, 0f, 1f,
            1f, -1f, 0f, 1f,
            -1f, 1f, 0f, 1f,
            1f, 1f, 0f, 1f,
        )

        private val QUAD_TEX_COORDS = floatArrayOf(
            0f, 0f, 0f, 1f,
            1f, 0f, 0f, 1f,
            0f, 1f, 0f, 1f,
            1f, 1f, 0f, 1f,
        )

        private const val VERTEX_SHADER = """
            attribute vec4 aFramePosition;
            attribute vec4 aTexSamplingCoord;
            varying vec2 vTexCoord;

            void main() {
                gl_Position = aFramePosition;
                vTexCoord = aTexSamplingCoord.xy;
            }
        """

        // 亮度域非锐化掩模 + 边缘自适应 + min/max 夹紧。
        // 纹理过滤用 GL_LINEAR（硬件双线性），放大由输出画布尺寸决定。
        private const val FRAGMENT_SHADER = """
            precision highp float;

            uniform sampler2D uTexSampler;
            uniform vec2 uTexelSize;
            uniform float uStrength;
            uniform float uRadius;

            varying vec2 vTexCoord;

            float luma(vec3 c) {
                return dot(c, vec3(0.299, 0.587, 0.114));
            }

            void main() {
                vec2 d = uTexelSize * uRadius;

                vec3 c  = texture2D(uTexSampler, vTexCoord).rgb;
                vec3 n  = texture2D(uTexSampler, vTexCoord + vec2(0.0, -d.y)).rgb;
                vec3 s  = texture2D(uTexSampler, vTexCoord + vec2(0.0,  d.y)).rgb;
                vec3 w  = texture2D(uTexSampler, vTexCoord + vec2(-d.x, 0.0)).rgb;
                vec3 e  = texture2D(uTexSampler, vTexCoord + vec2( d.x, 0.0)).rgb;
                vec3 nw = texture2D(uTexSampler, vTexCoord + vec2(-d.x, -d.y)).rgb;
                vec3 ne = texture2D(uTexSampler, vTexCoord + vec2( d.x, -d.y)).rgb;
                vec3 sw = texture2D(uTexSampler, vTexCoord + vec2(-d.x,  d.y)).rgb;
                vec3 se = texture2D(uTexSampler, vTexCoord + vec2( d.x,  d.y)).rgb;

                vec3 blur = c * 0.25 + (n + s + w + e) * 0.125 + (nw + ne + sw + se) * 0.0625;

                float lc = luma(c);
                float lb = luma(blur);

                float gx = abs(luma(e) - luma(w));
                float gy = abs(luma(n) - luma(s));
                float edge = clamp(sqrt(gx * gx + gy * gy) * 6.0, 0.0, 1.0);

                float detail = lc - lb;
                float gain = uStrength * (1.0 - 0.35 * edge);
                float target = lc + detail * gain;

                float mn = min(lc, min(min(luma(n), luma(s)), min(luma(w), luma(e))));
                float mx = max(lc, max(max(luma(n), luma(s)), max(luma(w), luma(e))));
                float outL = clamp(target, mn - 0.03, mx + 0.03);

                vec3 result = c + (outL - lc);
                gl_FragColor = vec4(clamp(result, 0.0, 1.0), 1.0);
            }
        """
    }
}
