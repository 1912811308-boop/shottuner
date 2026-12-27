package com.shottuner.app.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import com.shottuner.app.R
import kotlin.math.sqrt

/**
 * 实时直方图：亮度做渐变底，旁边叠 RGB 三通道曲线（v1.4.0）。
 *
 * - 亮度（Y）沿用原来的渐变填充 + 薄荷绿描边，判断整体曝光与动态范围；
 * - 三通道曲线（红/绿/蓝）只在 `FrameStats` 带 RGB 直方图时绘制 —— 用来判断「哪一
 *   通道先溢出 / 偏色是偏在哪」：红先贴右边 = 暖光过曝，蓝通道整体右移 = 画面偏冷。
 * - 没有 RGB 数据（录屏浮窗、旧数据）时自动退回只画亮度，不画三条假曲线。
 *
 * 每根像素列取该区间内的最大值，保证极窄的尖峰也能被看见；RGB 与亮度都用曲线下方
 * 开方压缩（`sqrt`）避免单一尖峰把其余部分压成一条直线。
 */
class HistogramView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var histogram: FloatArray = FloatArray(256)
    private var rHistogram: FloatArray = FloatArray(0)
    private var gHistogram: FloatArray = FloatArray(0)
    private var bHistogram: FloatArray = FloatArray(0)

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f
        color = ContextCompat.getColor(context, R.color.st_hist_stroke)
    }
    private val guidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f
        color = ContextCompat.getColor(context, R.color.st_hairline)
    }
    private val rPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.6f
        color = ContextCompat.getColor(context, R.color.st_hist_r)
    }
    private val gPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.6f
        color = ContextCompat.getColor(context, R.color.st_hist_g)
    }
    private val bPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.6f
        color = ContextCompat.getColor(context, R.color.st_hist_b)
    }
    private val path = Path()
    private val channelPath = Path()

    /** 只给亮度直方图（旧调用点）：RGB 曲线清空，退回纯亮度显示 */
    fun setHistogram(values: FloatArray) {
        if (values.size != 256) return
        histogram = values
        rHistogram = FloatArray(0)
        gHistogram = FloatArray(0)
        bHistogram = FloatArray(0)
        invalidate()
    }

    /**
     * 亮度 + RGB 三通道。任一通道数组不是 256 就忽略对应通道（不画半截曲线），
     * 亮度本身非法时保持原样不动。
     */
    fun setHistograms(luma: FloatArray, r: FloatArray, g: FloatArray, b: FloatArray) {
        if (luma.size != 256) return
        histogram = luma
        rHistogram = if (r.size == 256) r else FloatArray(0)
        gHistogram = if (g.size == 256) g else FloatArray(0)
        bHistogram = if (b.size == 256) b else FloatArray(0)
        invalidate()
    }

    fun clear() {
        histogram = FloatArray(256)
        rHistogram = FloatArray(0)
        gHistogram = FloatArray(0)
        bHistogram = FloatArray(0)
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        fillPaint.shader = LinearGradient(
            0f, 0f, 0f, h.toFloat(),
            intArrayOf(
                ContextCompat.getColor(context, R.color.st_hist_top),
                ContextCompat.getColor(context, R.color.st_hist_mid),
                ContextCompat.getColor(context, R.color.st_hist_bottom)
            ),
            floatArrayOf(0f, 0.65f, 1f),
            Shader.TileMode.CLAMP
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        // 竖向参考线：1/4、1/2、3/4 亮度
        for (i in 1..3) {
            val x = w * i / 4f
            canvas.drawLine(x, 0f, x, h, guidePaint)
        }

        var maxVal = 0f
        for (v in histogram) if (v > maxVal) maxVal = v

        val hasRgb = rHistogram.size == 256 && gHistogram.size == 256 && bHistogram.size == 256
        if (maxVal <= 0f && !hasRgb) return

        if (maxVal > 0f) {
            val columns = w.toInt().coerceAtLeast(32)
            path.reset()
            path.moveTo(0f, h)

            for (col in 0 until columns) {
                val from = col * 256 / columns
                val to = ((col + 1) * 256 / columns).coerceAtMost(256)
                var v = 0f
                for (i in from until to) if (histogram[i] > v) v = histogram[i]
                val normalized = (v / maxVal).coerceAtMost(1f)
                // 用开方压缩动态范围，暗部细节不会被高光尖峰吞掉
                val scaled = sqrt(normalized) * (h * 0.95f)
                val finalY = (h - scaled.coerceAtMost(h * 0.95f)).coerceAtLeast(h - h * 0.95f)
                path.lineTo(col.toFloat(), finalY)
            }

            path.lineTo(w, h)
            path.close()
            canvas.drawPath(path, fillPaint)

            // 叠一层描边，让曲线更清晰
            drawChannelCurve(canvas, histogram, maxVal, w, h, linePaint)
        }

        if (hasRgb) {
            // 三通道共用一个最大值，三条曲线的相对高低才有意义（各自归一化会看不出谁更亮）
            var rgbMax = 0f
            for (v in rHistogram) if (v > rgbMax) rgbMax = v
            for (v in gHistogram) if (v > rgbMax) rgbMax = v
            for (v in bHistogram) if (v > rgbMax) rgbMax = v
            if (rgbMax > 0f) {
                drawChannelCurve(canvas, rHistogram, rgbMax, w, h, rPaint)
                drawChannelCurve(canvas, gHistogram, rgbMax, w, h, gPaint)
                drawChannelCurve(canvas, bHistogram, rgbMax, w, h, bPaint)
            }
        }
    }

    /** 按列取区间最大值，开方缩放后描一条曲线（不闭合、不填充） */
    private fun drawChannelCurve(
        canvas: Canvas,
        values: FloatArray,
        maxValue: Float,
        w: Float,
        h: Float,
        paint: Paint
    ) {
        val columns = w.toInt().coerceAtLeast(32)
        channelPath.reset()
        channelPath.moveTo(0f, h)
        for (col in 0 until columns) {
            val from = col * 256 / columns
            val to = ((col + 1) * 256 / columns).coerceAtMost(256)
            var v = 0f
            for (i in from until to) if (values[i] > v) v = values[i]
            val normalized = (v / maxValue).coerceAtMost(1f)
            val scaled = sqrt(normalized) * (h * 0.95f)
            channelPath.lineTo(col.toFloat(), h - scaled)
        }
        canvas.drawPath(channelPath, paint)
    }
}
