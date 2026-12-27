package com.shottuner.app.analysis

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * 斑马纹判定（[ZebraMap]）的边界测试。
 *
 * 阈值必须与 [FrameStatsCore] 的 `HIGHLIGHT_THRESHOLD = 250` / `SHADOW_THRESHOLD = 8`
 * 同口径 —— 界面上的「高光截断 / 死黑」百分比与斜纹区域必须说的是同一批像素。
 */
class ZebraMapTest {

    @Test
    fun thresholdsMatchFrameStatsCore() {
        assertEquals(FrameStatsCore.HIGHLIGHT_THRESHOLD.toFloat(), ZebraMap.HIGHLIGHT_LEVEL)
        assertEquals(FrameStatsCore.SHADOW_THRESHOLD.toFloat(), ZebraMap.SHADOW_LEVEL)
    }

    @Test
    fun highlightBoundaryIsInclusive() {
        val grid = floatArrayOf(250f, 249.9f, 255f)
        val mask = ZebraMap.build(grid, 3, 1)
        assertNotNull(mask)
        assertEquals(ZebraMap.HIGHLIGHT, mask[0], "正好 250 应算高光溢出")
        assertEquals(ZebraMap.NONE, mask[1], "249.9 不算溢出")
        assertEquals(ZebraMap.HIGHLIGHT, mask[2], "255 应算高光溢出")
        assertEquals(2, ZebraMap.highlightCount(mask))
        assertEquals(0, ZebraMap.shadowCount(mask))
    }

    @Test
    fun shadowBoundaryIsInclusive() {
        val grid = floatArrayOf(8f, 8.1f, 0f)
        val mask = ZebraMap.build(grid, 3, 1)
        assertNotNull(mask)
        assertEquals(ZebraMap.SHADOW, mask[0], "正好 8 应算死黑")
        assertEquals(ZebraMap.NONE, mask[1], "8.1 不算死黑")
        assertEquals(ZebraMap.SHADOW, mask[2], "0 应算死黑")
        assertEquals(2, ZebraMap.shadowCount(mask))
        assertEquals(0, ZebraMap.highlightCount(mask))
    }

    @Test
    fun middleValuesAndNaNAreNone() {
        val grid = floatArrayOf(128f, 9f, 249f, Float.NaN)
        val mask = ZebraMap.build(grid, 2, 2)
        assertNotNull(mask)
        for (v in mask) assertEquals(ZebraMap.NONE, v)
    }

    @Test
    fun maskIsRowMajor() {
        // 2 列 × 2 行：行优先 index = row*cols + col
        val grid = floatArrayOf(
            251f, 100f,
            8f, 254f
        )
        val mask = ZebraMap.build(grid, 2, 2)
        assertNotNull(mask)
        assertEquals(ZebraMap.HIGHLIGHT, mask[0])
        assertEquals(ZebraMap.NONE, mask[1])
        assertEquals(ZebraMap.SHADOW, mask[2])
        assertEquals(ZebraMap.HIGHLIGHT, mask[3])
    }

    @Test
    fun togglesDropOneKind() {
        val grid = floatArrayOf(255f, 0f)
        val noHi = ZebraMap.build(grid, 2, 1, showHighlights = false, showShadows = true)
        assertNotNull(noHi)
        assertEquals(ZebraMap.NONE, noHi[0])
        assertEquals(ZebraMap.SHADOW, noHi[1])

        val noSh = ZebraMap.build(grid, 2, 1, showHighlights = true, showShadows = false)
        assertNotNull(noSh)
        assertEquals(ZebraMap.HIGHLIGHT, noSh[0])
        assertEquals(ZebraMap.NONE, noSh[1])

        val none = ZebraMap.build(grid, 2, 1, showHighlights = false, showShadows = false)
        assertNotNull(none)
        assertEquals(0, ZebraMap.highlightCount(none))
        assertEquals(0, ZebraMap.shadowCount(none))
    }

    @Test
    fun badInputsReturnNull() {
        assertNull(ZebraMap.build(floatArrayOf(), 0, 0), "空网格 / 0 尺寸")
        assertNull(ZebraMap.build(floatArrayOf(255f), 2, 1), "网格长度不足 cols*rows")
        assertNull(ZebraMap.build(floatArrayOf(255f, 255f), -1, 1), "负列数")
        assertNull(ZebraMap.build(floatArrayOf(255f, 255f), 1, 0), "0 行数")
    }

    @Test
    fun largerGridUsesLeadingPrefixOnly() {
        val grid = floatArrayOf(255f, 0f, 255f, 255f, 255f)
        val mask = ZebraMap.build(grid, 2, 1)
        assertNotNull(mask)
        assertEquals(2, mask.size, "结果长度应严格等于 cols*rows")
        assertEquals(ZebraMap.HIGHLIGHT, mask[0])
        assertEquals(ZebraMap.SHADOW, mask[1])
    }
}
