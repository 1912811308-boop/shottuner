package com.shottuner.app.analysis

/**
 * 取景器「斑马纹」判定：把降采样亮度网格 [com.shottuner.app.model.FrameStats.grid]
 * 逐格分类成 **高光溢出 / 暗部死黑 / 无**，供取景器叠加层只在这些格子画斜纹。
 *
 * ## 为什么是纯函数放 commonMain
 *
 * 画斜纹是 Android `Canvas` 的事（`GuideOverlayView`），但**哪些格子该画**是纯粹的
 * 阈值判断 —— 放在这里可以用 `commonTest` 直接覆盖边界值（正好 250、正好 8、
 * 尺寸不匹配、空网格），不依赖真机或截图。
 *
 * ## 阈值与 FrameStats 同一口径
 *
 * `FrameStatsCore.HIGHLIGHT_THRESHOLD = 250`、`SHADOW_THRESHOLD = 8`：
 * 高光溢出 = 亮度 ≥ 250，死黑 = 亮度 ≤ 8（和界面上的「高光截断 / 死黑」百分比同源）。
 * 这里刻意复用 `FrameStatsCore` 的常量，不另写一份数字。
 *
 * ## 输入
 *
 * `grid` 是 0..255 的亮度降采样网格（`FrameStatsCore` 已按传感器方向旋正为
 * 「所见画面」朝向，行列数分别为 `FrameStats.gridCols` / `gridRows`）。
 * 尺寸不符（如旋转后的旧帧）或空网格一律返回 `null` —— 宁可不画，也不按错位网格乱画。
 */
object ZebraMap {

    /** 无提示 */
    const val NONE: Byte = 0

    /** 高光溢出（亮到没细节，橙/暖色斜纹） */
    const val HIGHLIGHT: Byte = 1

    /** 暗部死黑（压到没细节，蓝/冷色斜纹） */
    const val SHADOW: Byte = 2

    /** 高光阈值，与 FrameStatsCore.HIGHLIGHT_THRESHOLD 一致 */
    val HIGHLIGHT_LEVEL: Float = FrameStatsCore.HIGHLIGHT_THRESHOLD.toFloat()

    /** 死黑阈值，与 FrameStatsCore.SHADOW_THRESHOLD 一致 */
    val SHADOW_LEVEL: Float = FrameStatsCore.SHADOW_THRESHOLD.toFloat()

    /**
     * 逐格分类。
     *
     * @param grid 亮度网格 0..255
     * @param cols 列数
     * @param rows 行数
     * @param showHighlights 是否标出高光溢出
     * @param showShadows 是否标出暗部死黑
     * @return 长度为 `cols * rows` 的掩码（行优先：`index = row * cols + col`），
     *         值为 [NONE] / [HIGHLIGHT] / [SHADOW]；输入不可用时返回 `null`。
     *         高光与死黑不可能同时命中（250 > 8），NaN 格归 [NONE]。
     */
    fun build(
        grid: FloatArray,
        cols: Int,
        rows: Int,
        showHighlights: Boolean = true,
        showShadows: Boolean = true
    ): ByteArray? {
        if (cols <= 0 || rows <= 0) return null
        val expected = cols * rows
        if (grid.size < expected) return null
        val mask = ByteArray(expected)
        for (i in 0 until expected) {
            val v = grid[i]
            if (!v.isFinite()) continue
            mask[i] = when {
                showHighlights && v >= HIGHLIGHT_LEVEL -> HIGHLIGHT
                showShadows && v <= SHADOW_LEVEL -> SHADOW
                else -> NONE
            }
        }
        return mask
    }

    /** 掩码里高光溢出格数 */
    fun highlightCount(mask: ByteArray): Int = mask.count { it == HIGHLIGHT }

    /** 掩码里死黑格数 */
    fun shadowCount(mask: ByteArray): Int = mask.count { it == SHADOW }
}
