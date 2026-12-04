package com.duck.acg.data

import androidx.media3.effect.ConvolutionFunction1D
import androidx.media3.effect.SeparableConvolution
import kotlin.math.abs

// 锐化（清晰度增强）效果，只作用于亮度高频，不改变色彩。
//
// ## 圆为什么不用 Contrast / HslAdjustment
// 那两个是调色效果：`Contrast` 抬高对比度会让暗部更暗（用户反馈"变暗了"），
// `HslAdjustment` 抬饱和度会让颜色失真（"鲜艳过头了"）。
// 真正的"增加清晰度"是空间域高频增强——只放大边缘处的亮度差，
// 不碰任何色彩分量，所以这里只用卷积锐化。
//
// ## 与 media3 卷积管线的对接（关键）
// media3-effect 1.5.1 没有公开的 Sharpen 类，只有 [SeparableConvolution] 基类可继承。
// 反编译 `SeparableConvolutionShaderProgram` 后确认了它的采样约定：
// - 它在区间 `[domainStart, domainEnd]` 上按固定步长 0.2 采样，构建一维 LUT；
// - 每个采样点调用一次本类的 `value(x)`，x 是以像素为单位的距离；
// - 域外的抽头权重直接取 0（对应 [value] 在 |x| > radius 时返回 0）。
//
// 因此 `domainStart/domainEnd` 必须表达"参与卷积的像素半径"，
// 且 `value(x)` 要是在该像素尺度上连续可采样的核函数——
// 这正是官方 [androidx.media3.effect.GaussianBlur] 的做法
// （它的 domainStart = -numStdDev * sigma，sigma 即为像素尺度的标准差）。
//
// ## 核函数构造：非锐化掩模（Unsharp Mask）
// 经典锐化核为 `center = 1 + a`、`neighbors = -a/(2*radius)`，
// 等价于「原图 + a * (原图 - 邻域均值)」，即把原图减去自身模糊后再叠回去。
// 这里直接给出该一维核的连续形式：
//
// - 中心 |x| < 0.5：权重 `1 + a`
// - 两侧 0.5 <= |x| <= radius：均匀负权重 `-a / (2 * radius)`
//
// 一维核权重和 = (1 + a) - 2*radius*(a / (2*radius)) = 1，
// 所以整体亮度守恒（不会像 Contrast 那样压暗），只是边缘对比被放大。
//
// 水平、垂直各卷一次（可分离），等效 3x3 或 5x5 锐化核。
class ConvolutionSharpen(
    // 锐化强度 a，0 表示不处理。
    // 建议 0.2 ~ 1.2：过低看不出效果，过高会在高对比边缘产生白边（振铃）。
    private val amount: Float,
    // 参与卷积的像素半径。1 = 3x3 核（快），2 = 5x5 核（更强更平滑）。
    private val radius: Float = 1f
) : SeparableConvolution(/* scaleWidth= */ 1f, /* scaleHeight= */ 1f) {

    override fun getConvolution(presentationTimeUs: Long): ConvolutionFunction1D =
        SharpenKernel(amount, radius)

    private class SharpenKernel(
        private val a: Float,
        private val radius: Float
    ) : ConvolutionFunction1D {

        // 域覆盖 ±radius 像素，与采样步长 0.2 对齐后共约 (2*radius/0.2+1) 个抽头。
        override fun domainStart(): Float = -radius
        override fun domainEnd(): Float = radius

        override fun value(x: Float): Float {
            val d = abs(x)
            // 域外不参与卷积
            if (d > radius) return 0f
            // 中心像素：增强权重，保证总权重和为 1（亮度守恒）
            if (d < 0.5f) return 1f + a
            // 两侧邻域：均分负权重，份数为左右各 radius 个采样单位
            return -a / (2f * radius)
        }
    }
}
