package com.shottuner.app.model

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * `FrameStats.colorCastIndex` 的回归测试。
 *
 * ## 为什么要有这个文件
 *
 * 1.3.6 及以前它的护栏写成 `if (meanR < 1f) 1f else meanR` —— 但 `meanR/meanB` 是
 * 0..1 的归一化均值，于是两边永远被替换成 1，`log2(1/1)` **恒等于 0**。
 * 这个 bug 在代码里「看不出错」：结果是个合法的 0，不抛异常、不产生 NaN，
 * 下游 `SceneClassifier` 只是悄悄少加了两档室内暖色偏的分（暖光室内被判成风景）。
 * 所以把它钉成测试：符号方向、1 EV 标度、0/极小/非有限输入的护栏。
 */
class FrameStatsTest {

    private fun stats(meanR: Float = 0.5f, meanB: Float = 0.5f): FrameStats = FrameStats(
        histogram = FloatArray(256),
        meanLuma = 0.4f,
        p05 = 0.1f,
        p50 = 0.4f,
        p95 = 0.8f,
        highlightClip = 0f,
        shadowClip = 0f,
        meanR = meanR,
        meanG = 0.4f,
        meanB = meanB,
        saturation = 0.3f,
        centerLuma = 0.4f,
        edgeDensity = 0.2f,
        skinRatio = 0f,
        width = 640,
        height = 480
    )

    private fun assertClose(expected: Float, actual: Float, tol: Float = 1e-3f) {
        assertTrue(
            abs(expected - actual) <= tol,
            "期望 $expected，实际 $actual（容差 $tol）"
        )
    }

    @Test
    fun neutralFrameIsZero() {
        assertClose(0f, stats(0.5f, 0.5f).colorCastIndex)
    }

    @Test
    fun moreRedThanBlueIsPositiveWarm() {
        // R = 2B → log2(2) = 1.0
        assertClose(1f, stats(meanR = 0.50f, meanB = 0.25f).colorCastIndex)
    }

    @Test
    fun moreBlueThanRedIsNegativeCool() {
        // R = B/2 → log2(0.5) = -1.0
        assertClose(-1f, stats(meanR = 0.25f, meanB = 0.50f).colorCastIndex)
    }

    @Test
    fun realisticWarmIndoorLightCrossesClassifierThresholds() {
        // 钨丝灯/暖墙室内：R 比 B 多约 7 成 → log2(0.44/0.26) ≈ 0.759，越过 0.15 与 0.35 两档
        val cast = stats(meanR = 0.44f, meanB = 0.26f).colorCastIndex
        assertClose(0.759f, cast)
        assertTrue(cast > 0.15f, "0.44/0.26 应越过室内第一档（实际 $cast）")
        assertTrue(cast > 0.35f, "0.44/0.26 应越过室内第二档（实际 $cast）")
    }

    @Test
    fun zeroValuesClampToFloorAndStayZero() {
        // 两边都为 0（纯黑帧 / EMPTY）：都压到 1e-6，比值 1 → 0，不产生 NaN / ±Inf
        val both = stats(meanR = 0f, meanB = 0f).colorCastIndex
        assertClose(0f, both)
        // 只有一边为 0：压到 1e-6 后比值极大，但仍须是有限数（正=偏暖、负=偏冷）
        val onlyRed = stats(meanR = 0.5f, meanB = 0f).colorCastIndex
        assertTrue(onlyRed.isFinite() && onlyRed > 0f, "B=0 应得有限正值，实际 $onlyRed")
        val onlyBlue = stats(meanR = 0f, meanB = 0.5f).colorCastIndex
        assertTrue(onlyBlue.isFinite() && onlyBlue < 0f, "R=0 应得有限负值，实际 $onlyBlue")
    }

    @Test
    fun nonFiniteInputsFallBackToNeutral() {
        assertClose(0f, stats(meanR = Float.NaN, meanB = 0.5f).colorCastIndex)
        assertClose(0f, stats(meanR = 0.5f, meanB = Float.NaN).colorCastIndex)
        assertClose(0f, stats(meanR = Float.POSITIVE_INFINITY, meanB = 0.5f).colorCastIndex)
        assertClose(0f, stats(meanR = 0.5f, meanB = Float.NEGATIVE_INFINITY).colorCastIndex)
    }
}
