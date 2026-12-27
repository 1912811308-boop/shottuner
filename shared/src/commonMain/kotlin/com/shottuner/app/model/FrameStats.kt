package com.shottuner.app.model

import kotlin.math.ln

/**
 * 一帧画面的统计特征。所有亮度值均为 0f..1f 的归一化值。
 * 这里刻意不使用 data class：包含 FloatArray，默认 equals/hashCode 无意义。
 */
class FrameStats(
    /** 256 桶归一化亮度直方图 */
    val histogram: FloatArray,
    /** 平均亮度 */
    val meanLuma: Float,
    /** 5% 分位亮度（暗部代表值） */
    val p05: Float,
    /** 50% 分位亮度（中位亮度） */
    val p50: Float,
    /** 95% 分位亮度（高光代表值） */
    val p95: Float,
    /** 亮度 >= 250 的像素占比（高光溢出） */
    val highlightClip: Float,
    /** 亮度 <= 8 的像素占比（暗部死黑） */
    val shadowClip: Float,
    val meanR: Float,
    val meanG: Float,
    val meanB: Float,
    /** 平均饱和度 0..1 */
    val saturation: Float,
    /** 画面中心区域平均亮度 */
    val centerLuma: Float,
    /** 边缘密度，表征纹理复杂度 0..1 */
    val edgeDensity: Float,
    /** 肤色像素占比 0..1 */
    val skinRatio: Float,
    val width: Int,
    val height: Int,
    /**
     * 降采样亮度网格（0..255），已按 sensor 方向旋正为「所见画面」朝向。
     * 构图分析需要空间信息，直方图给不了。
     */
    val grid: FloatArray = FloatArray(0),
    /** 与 grid 同尺寸的肤色占比网格，0..1 */
    val skinGrid: FloatArray = FloatArray(0),
    val gridCols: Int = 0,
    val gridRows: Int = 0,
    /**
     * 中心区拉普拉斯方差（灰度单位²），由 [com.shottuner.app.analysis.SharpnessMeter] 计算。
     * 0 = 本帧还没算过（约每 15 帧更新一次），此时清晰度维度标「未测」而不是 0 分。
     *
     * 注意：这里存的是**方差**，不是归一化后的 0..1 清晰度 —— 归一化必须知道全画面平均亮度，
     * 而不同曝光下的同一个方差含义完全不同，所以归一化放在评分阶段做。
     */
    val focusVar: Float = 0f,
    /**
     * RGB 三通道直方图（各 256 桶，按**色度采样点数**归一化到 0..1；与 meanR/G/B 同一批样本）。
     *
     * 空数组（默认）= 没有彩色统计（如录屏浮窗的 `ScreenStats` 或旧数据）——
     * 直方图 View 会退回只画亮度，不假装三通道为 0。
     * v1.4.0 起 FrameStatsCore 在色度循环里顺手累计，几乎不增加采样成本。
     */
    val rHistogram: FloatArray = FloatArray(0),
    val gHistogram: FloatArray = FloatArray(0),
    val bHistogram: FloatArray = FloatArray(0)
) {
    /** 动态范围（P95 - P05），成像层次的核心指标 */
    val dynamicRange: Float get() = (p95 - p05).coerceIn(0f, 1f)

    /** 中心与全图亮度差，用于判断主体是否欠曝 */
    val centerBias: Float get() = centerLuma - meanLuma

    /**
     * 灰世界色偏指数：正值偏暖（红多），负值偏冷（蓝多）；1.0 = R/B 差一倍（约 1 EV）。
     *
     * 与 `python/shottuner/stats.py::color_cast_index` 同口径：
     * `log2(max(R, 1e-6) / max(B, 1e-6))`。
     *
     * ★ 1.3.6 及以前这里是 `if (meanR < 1f) 1f else meanR` —— `meanR/meanB` 是 0..1 的
     *   归一化均值（不是 0..255），两边永远被替换成 1，结果**恒等于 0**，
     *   连锁让 `SceneClassifier` 的室内「暖色偏 +0.40 / +0.20」两档永远加不上。
     *   1.3.7 改回 1e-6 的下限，与 Python 参考实现逐位对齐。
     *   非有限输入（NaN / ±Inf）返回 0（中性），不让脏数据污染场景判定。
     */
    val colorCastIndex: Float
        get() {
            if (!meanR.isFinite() || !meanB.isFinite()) return 0f
            val r = if (meanR < 1e-6f) 1e-6f else meanR
            val b = if (meanB < 1e-6f) 1e-6f else meanB
            return log2(r / b)
        }

    /** 对比度偏低的粗略判断 */
    val isFlat: Boolean get() = dynamicRange < 0.35f

    // kotlin.math.ln 是自然对数，等价于 java.lang.Math.log。
    // 这里不用 java.lang.Math：commonMain 里没有 Math 类（java.lang 是自动导入，
    // 按 import 扫描查不出来，是 KMP 迁移最容易漏的一类依赖）。
    private fun log2(x: Float): Float = (ln(x.toDouble()) / ln(2.0)).toFloat()

    companion object {
        val EMPTY: FrameStats = FrameStats(
            histogram = FloatArray(256),
            meanLuma = 0f, p05 = 0f, p50 = 0f, p95 = 0f,
            highlightClip = 0f, shadowClip = 0f,
            meanR = 0f, meanG = 0f, meanB = 0f,
            saturation = 0f, centerLuma = 0f, edgeDensity = 0f, skinRatio = 0f,
            width = 0, height = 0
        )
    }
}
