package com.shottuner.app.tools

import com.shottuner.app.recommend.ParamRecommender
import com.shottuner.app.text.NumFmt
import kotlin.math.sqrt

/**
 * 拍摄工具箱的纯计算核心（v1.4.0）。
 *
 * ## 为什么单独放一个文件
 *
 * 这四类计算（ND 减光镜换算 / 延时摄影计划 / 星空 500 法则与星轨 / 景深与超焦距）
 * 全部是**纯数学 + 文案格式化**，不碰 Android、不碰相机会话，所以在 `commonTest`
 * 里可以逐条钉死边界；Android 与 iOS 将来展示同一份结果。
 *
 * ## 与主链路共用口径
 *
 * - 快门拨盘档位吸附直接用 [ParamRecommender.quantizeShutter] —— 工具箱说「拨盘选
 *   1/2 秒」和照片页推荐「1/2 秒」必须是同一套档位，不另写一份。
 * - 数字格式走 [NumFmt]，不直接 `String.format`（见 NumFmt 注释的 Locale 问题）。
 * - 景深的 CoC 按传感器对角线缩放（`0.03mm × 对角线 / 43.27mm`），而不是拿全画幅
 *   的 0.03mm 硬套手机小底 —— 那是手机景深计算器最常见的误导。
 */
object PhotoCalc {

    /** 晚于它就不该再按手持估，必须上三脚架（40ms ≈ 1/25 秒，与 ParamRecommender 同口径） */
    const val HANDHELD_LIMIT_NS: Long = 40_000_000L

    /** 专业模式拨盘通常能到的慢门上界（30 秒）；超过它要说明拨不到 */
    const val PRO_MAX_SHUTTER_NS: Long = 30_000_000_000L

    // ---------------- 一、ND 减光镜换算 ----------------

    /** 常见 ND 档位（光量减到 1/2^stops） */
    enum class NdFilter(val label: String, val stops: Int) {
        NONE("不限", 0),
        ND8("ND8 · 3档", 3),
        ND16("ND16 · 4档", 4),
        ND32("ND32 · 5档", 5),
        ND64("ND64 · 6档", 6),
        ND128("ND128 · 7档", 7),
        ND256("ND256 · 8档", 8),
        ND512("ND512 · 9档", 9),
        ND1024("ND1024 · 10档", 10)
    }

    /** 基准快门 chips（纳秒） */
    val BASE_SHUTTERS_NS: List<Long> = listOf(
        1_000_000L,        // 1/1000
        2_000_000L,        // 1/500
        4_000_000L,        // 1/250
        8_000_000L,        // 1/125
        16_666_667L,       // 1/60
        33_333_333L,       // 1/30
        66_666_667L,       // 1/15
        125_000_000L,      // 1/8
        250_000_000L,      // 1/4
        500_000_000L,      // 1/2
        1_000_000_000L     // 1s
    )

    /**
     * 加了 ND 后的理论快门：`基准 × 2^档数`。
     *
     * @return 纳秒；基准非法、档数越界或结果溢出返回 null。
     */
    fun shutterAfterNd(baseNs: Long, stops: Int): Long? {
        if (baseNs <= 0L || stops !in 0..16) return null
        val shifted = baseNs.toDouble() * (1L shl stops).toDouble()
        if (!shifted.isFinite() || shifted > 86_400_000_000_000.0) return null
        return shifted.toLong()
    }

    /**
     * 拨盘上的实际快门：≤30 秒时吸附到标准档位（1/3 档序列），超过 30 秒原样返回
     * （专业模式大多拨不到，由 UI 提示需要堆栈或其它模式）。
     */
    fun dialShutterNs(ns: Long): Long {
        if (ns <= 0L) return ns
        return if (ns <= PRO_MAX_SHUTTER_NS) {
            ParamRecommender.quantizeShutter(ns, 1_000L, PRO_MAX_SHUTTER_NS)
        } else {
            ns
        }
    }

    /**
     * 快门文案：`1/125 秒` / `0.5 秒` / `2 秒` / `1 分 5 秒`。
     * 与 `Recommendation.shutterLabel` 同一分界（≥0.5 秒按秒显示），单位写成中文「秒」。
     */
    fun formatShutter(ns: Long): String {
        if (ns <= 0L) return "--"
        val sec = ns / 1_000_000_000.0
        if (sec >= 60.0) return formatDuration(sec)
        if (sec >= 0.5) {
            val rounded = (sec * 10.0 + 0.5).toLong() / 10.0
            return if (rounded % 1.0 == 0.0) "${rounded.toLong()} 秒" else "${NumFmt.one(rounded)} 秒"
        }
        val denom = (1.0 / sec + 0.5).toLong().coerceAtLeast(1L)
        return "1/$denom 秒"
    }

    /** 换算结果的完整一句话：基准 + ND → 目标（含拨盘吸附与三脚架提醒） */
    fun ndSummary(baseNs: Long, filter: NdFilter): String {
        val baseText = formatShutter(dialShutterNs(baseNs))
        if (filter.stops == 0) {
            return "没加减光镜：快门仍是 $baseText。\n选一个 ND 档位，看快门要放慢到多少。"
        }
        val raw = shutterAfterNd(baseNs, filter.stops)
            ?: return "这个组合的曝光时间超出可计算范围了，换小一点的 ND 或快一点的基准快门。"
        val dial = dialShutterNs(raw)
        val dialText = formatShutter(dial)
        val sb = StringBuilder()
        sb.append("$baseText × 2^${filter.stops} 档（${filter.label.substringBefore(" ")}）→ 约 $dialText")
        if (raw > PRO_MAX_SHUTTER_NS) {
            sb.append("\n⚠ 超过 30 秒：多数手机专业模式拨不到，需要多张堆栈或换更小档位的 ND。")
        } else {
            sb.append("\n")
            if (raw >= HANDHELD_LIMIT_NS) {
                sb.append("慢于 1/25 秒，必须上三脚架或靠稳（手持必糊）。")
            } else {
                sb.append("仍在手持安全范围；手稳或靠着拍更保险。")
            }
        }
        return sb.toString()
    }

    // ---------------- 二、延时摄影计算 ----------------

    /**
     * 延时摄影计划。
     *
     * @param frames 需要拍的总张数 = round(成片秒数 × 成片帧率)
     * @param totalSeconds 拍摄要花的总时间 = 张数 × 间隔
     */
    class TimelapsePlan(
        val frames: Int,
        val totalSeconds: Double,
        val clipSeconds: Double,
        val fps: Int,
        val intervalSec: Float
    ) {
        val totalText: String get() = formatDuration(totalSeconds)
    }

    /**
     * 张数 / 总耗时计算。
     *
     * @return 入参非法（非正数 / 非有限）返回 null。
     */
    fun timelapsePlan(intervalSec: Float, clipSeconds: Float, fps: Int): TimelapsePlan? {
        if (!intervalSec.isFinite() || !clipSeconds.isFinite() || intervalSec <= 0f || clipSeconds <= 0f || fps <= 0) {
            return null
        }
        val frames = (clipSeconds * fps + 0.5f).toInt().coerceAtLeast(1)
        val total = frames.toDouble() * intervalSec.toDouble()
        if (!total.isFinite()) return null
        return TimelapsePlan(frames, total, clipSeconds.toDouble(), fps, intervalSec)
    }

    /** 延时结果文案（含典型间隔提示） */
    fun timelapseSummary(plan: TimelapsePlan?): String {
        if (plan == null) return "--"
        return "${plan.fps}fps 成片 ${trimNum(plan.clipSeconds)} 秒 → 需拍 ${plan.frames} 张\n" +
            "按 ${trimNum(plan.intervalSec.toDouble())} 秒间隔，拍摄要花约 ${plan.totalText}\n" +
            "间隔参考：云/车流 2–5 秒、日落 5–10 秒、人影穿梭 1–2 秒"
    }

    // ---------------- 三、星空：500 法则 + 星轨 ----------------

    /**
     * 星空最长快门（秒）：`法则数值 ÷ 等效焦距`。
     * 常用 500 法则（全画幅旧经验），手机高像素小底建议 300 法则更稳，所以 rule 可调。
     *
     * @return 非法入参返回 null。
     */
    fun starMaxShutterSec(equivFocalMm: Float, rule: Int = 500): Float? {
        if (!equivFocalMm.isFinite() || equivFocalMm <= 0f || rule <= 0) return null
        return rule / equivFocalMm
    }

    /**
     * 星轨转角（度）：地球自转 15°/小时，`时长(小时) × 15`。
     * 注意：这是**正东/正西方向**天区的拖线角度；靠近北极星的天区绕圈几乎不动（半径小）。
     */
    fun starTrailDegrees(hours: Float): Float? {
        if (!hours.isFinite() || hours <= 0f) return null
        return hours * 15f
    }

    // ---------------- 四、景深 / 超焦距 ----------------

    class DofResult(
        /** 超焦距（米），从镜头起算 */
        val hyperfocalM: Float,
        /** 前景深边界（米） */
        val nearM: Float,
        /** 后景深边界（米）；null = 无穷远 */
        val farM: Float?,
        /** 该传感器尺度下的容许弥散圆（毫米） */
        val cocMm: Float,
        /** 对焦距离（米） */
        val focusM: Float
    )

    /**
     * 景深 / 超焦距。全部用**物理参数**（不是等效焦距/等效光圈）：
     *
     * - `focalMm`：物理焦距（mm）  `aperture`：物理 f 值（如 1.7）
     * - `sensorWidthMm/HeightMm`：传感器物理尺寸，用来按对角线缩放容许弥散圆
     *   `coc = 0.03mm × 传感器对角线 / 43.27mm`
     * - 超焦距 `H = f² / (N × coc) + f`
     * - 对焦 s 时的近/远界：`near = s(H−f)/(H+s−2f)`、`far = s(H−f)/(H−s)`（s ≥ H 时远界为无穷远）
     *
     * 边界：任一参数非正 / 非有限、对焦距离 ≤ f 或 H 算不出来返回 null。
     * 说明：手机主摄固定光圈，微距/人像虚化多是算法合成，不在这个几何景深里。
     */
    fun depthOfField(
        focalMm: Float,
        aperture: Float,
        sensorWidthMm: Float,
        sensorHeightMm: Float,
        focusM: Float
    ): DofResult? {
        if (!focalMm.isFinite() || !aperture.isFinite() || !sensorWidthMm.isFinite() || !sensorHeightMm.isFinite() ||
            !focusM.isFinite()
        ) return null
        if (focalMm <= 0f || aperture <= 0f || sensorWidthMm <= 0f || sensorHeightMm <= 0f || focusM <= 0f) return null

        val diag = sqrt(sensorWidthMm * sensorWidthMm + sensorHeightMm * sensorHeightMm)
        if (!diag.isFinite() || diag <= 0f) return null
        val coc = 0.03f * (diag / 43.2666f)
        val h = focalMm * focalMm / (aperture * coc) + focalMm
        if (!h.isFinite() || h <= 0f) return null

        val s = focusM * 1000f
        if (s <= focalMm) return null
        val nearMm = s * (h - focalMm) / (h + s - 2f * focalMm)
        if (!nearMm.isFinite() || nearMm <= 0f) return null
        val farMm: Float? = if (s >= h) null else {
            val v = s * (h - focalMm) / (h - s)
            if (!v.isFinite() || v <= 0f) return null else v
        }
        val far = farMm?.let { it / 1000f }
        if (far != null && far < nearMm / 1000f) return null
        return DofResult(
            hyperfocalM = h / 1000f,
            nearM = nearMm / 1000f,
            farM = far,
            cocMm = coc,
            focusM = focusM
        )
    }

    // ---------------- 通用格式化 ----------------

    /**
     * 时长文案：`45 秒` / `12 分 30 秒` / `2 小时 5 分` / `3 天 4 小时`。
     * 秒数 < 60 保留整数秒；非有限或负数返回 "--"。
     */
    fun formatDuration(seconds: Double): String {
        if (!seconds.isFinite() || seconds < 0.0) return "--"
        // 用 floor(x + 0.5 + ε)：避免 45×1.3f（Float 1.3 实际是 1.29999995…）这类浮点误差被截成 58；
        // ε 取 1e-4 秒，远小于用户可感知的取整粒度
        val total = kotlin.math.floor(seconds + 0.5 + 1e-4).toLong()
        if (total < 60L) return "$total 秒"
        val mins = total / 60L
        if (mins < 60L) {
            val rem = total % 60L
            return if (rem == 0L) "$mins 分钟" else "$mins 分 $rem 秒"
        }
        val hours = mins / 60L
        if (hours < 24L) {
            val remMin = mins % 60L
            return if (remMin == 0L) "$hours 小时" else "$hours 小时 $remMin 分"
        }
        val days = hours / 24L
        val remHour = hours % 24L
        return if (remHour == 0L) "$days 天" else "$days 天 $remHour 小时"
    }

    /** 1 位小数但整数不拖 `.0`（文案里「3 秒」比「3.0 秒」自然） */
    fun trimNum(v: Double): String {
        if (!v.isFinite()) return NumFmt.UNDEFINED
        // 与 NumFmt 同规则：半值远离零（1.25 → 1.3），显式 floor 不用 round（round 是银行家舍入）
        val r = kotlin.math.floor(v * 10.0 + 0.5 + 1e-9) / 10.0
        return if (r % 1.0 == 0.0) r.toLong().toString() else NumFmt.one(r)
    }

    /** 距离文案：<1m 用厘米 / 1m 以上用米（1 位小数） */
    fun formatDistance(m: Float): String {
        if (!m.isFinite() || m <= 0f) return "--"
        return if (m < 1f) "${(m * 100f + 0.5f).toInt()}cm" else "${NumFmt.one(m)}m"
    }
}
