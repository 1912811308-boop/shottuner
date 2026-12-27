package com.shottuner.app.analysis

import com.shottuner.app.model.FrameStats
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * RGB 三通道直方图（v1.4.0）在 [FrameStatsCore] 里的回归测试。
 *
 * 用纯色合成 YUV 平面即可算出精确落点：
 * - 「红」：Y=76 U=85 V=255 → R≈254、G≈0、B=0（B 被夹到 0）；
 * - 灰：Y=U=V=128 → R=G=B=128。
 * 验证三通道各自归一化（总和 ≈ 1）、落点正确、且与亮度直方图各行其道。
 */
class FrameStatsCoreColorHistTest {

    private fun makePlanes(width: Int, height: Int, y: Int, u: Int, v: Int): Triple<ByteArray, ByteArray, ByteArray> {
        val yPlane = ByteArray(width * height) { y.toByte() }
        val uvSize = (width / 2) * (height / 2)
        val uPlane = ByteArray(uvSize) { u.toByte() }
        val vPlane = ByteArray(uvSize) { v.toByte() }
        return Triple(yPlane, uPlane, vPlane)
    }

    private fun computeSolid(width: Int, height: Int, y: Int, u: Int, v: Int): FrameStats {
        val (yP, uP, vP) = makePlanes(width, height, y, u, v)
        val result = FrameStatsCore.compute(
            yPlane = yP, uPlane = uP, vPlane = vP,
            yRowStride = width, yPixelStride = 1,
            uRowStride = width / 2, uPixelStride = 1,
            vRowStride = width / 2, vPixelStride = 1,
            width = width, height = height,
            rotationDegrees = 0,
            computeFocus = false,
            focusFallback = 0f,
            emitRgb = false
        )
        return assertNotNull(result).stats
    }

    private fun assertNormalized(hist: FloatArray, channel: String) {
        assertEquals(256, hist.size, "$channel 直方图应为 256 桶")
        var sum = 0f
        var maxV = 0f
        for (v in hist) { sum += v; if (v > maxV) maxV = v }
        assertTrue(abs(sum - 1f) < 1e-3f, "$channel 直方图总和应 ≈ 1，实际 $sum")
        assertTrue(maxV > 0f, "$channel 直方图不应全 0")
    }

    @Test
    fun redFrameBinsLandWhereExpected() {
        val s = computeSolid(64, 64, y = 76, u = 85, v = 255)
        assertNormalized(s.rHistogram, "R")
        assertNormalized(s.gHistogram, "G")
        assertNormalized(s.bHistogram, "B")

        assertTrue(s.rHistogram[254] > 0.9f, "红通道应集中在 254，实际最大在 ${s.rHistogram.indices.maxByOrNull { s.rHistogram[it] }}")
        assertTrue(s.gHistogram[0] > 0.9f, "绿通道应≈0（被夹到 0）")
        assertTrue(s.bHistogram[0] > 0.9f, "蓝通道应≈0（被夹到 0）")

        // 与 meanR/meanB 的方向一致：偏红
        assertTrue(s.meanR > 0.9f && s.meanB < 0.05f, "meanR=${s.meanR} meanB=${s.meanB}")
    }

    @Test
    fun neutralGrayBinsAt128ForAllChannels() {
        val s = computeSolid(64, 64, y = 128, u = 128, v = 128)
        assertNormalized(s.rHistogram, "R")
        assertNormalized(s.gHistogram, "G")
        assertNormalized(s.bHistogram, "B")
        for (hist in listOf(s.rHistogram, s.gHistogram, s.bHistogram)) {
            assertTrue(hist[128] > 0.99f, "灰帧三通道都应落在 128")
        }
        assertTrue(s.histogram[128] > 0.99f, "亮度直方图也落在 128")
    }

    @Test
    fun lumaAndRgbHistogramsStayIndependent() {
        val s = computeSolid(32, 32, y = 76, u = 85, v = 255)
        // 亮度统计的是 Y=76（亮度直方图落在 76），彩色统计的是转换后的 RGB（R≈254）
        assertTrue(s.histogram[76] > 0.99f, "亮度直方图应跟着 Y 走")
        assertTrue(s.rHistogram[254] > 0.9f, "R 直方图应跟着转换后的 R 走")
    }

    @Test
    fun oldDataDefaultsToEmptyRgbHistograms() {
        // 兼容：没带 RGB 直方图构造出来的 FrameStats（录屏统计 / 旧测试）应为空数组，
        // 直方图 View 据此退回只画亮度，而不是画三条全 0 的假曲线。
        val empty = FrameStats.EMPTY
        assertTrue(empty.rHistogram.isEmpty())
        assertTrue(empty.gHistogram.isEmpty())
        assertTrue(empty.bHistogram.isEmpty())
    }
}
