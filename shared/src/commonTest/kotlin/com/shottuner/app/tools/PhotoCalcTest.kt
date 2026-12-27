package com.shottuner.app.tools

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 拍摄工具箱（[PhotoCalc]）的纯数学回归。
 *
 * 每个计算器都钉三件事：**正确值**、**拨盘吸附**（给用户的数必须能真的拨出来）、
 * **非法输入不造 NaN**。景深用全画幅 50mm f/8 对 5m 的教科书答案做金标准，
 * 另用一颗典型手机主摄参数验证「小底景深很深、对焦 1m 时 1m 在景深内」的量级正确。
 */
class PhotoCalcTest {

    private fun assertNear(expected: Float, actual: Float, tol: Float, msg: String = "") {
        assertTrue(abs(expected - actual) <= tol, "$msg 期望 $expected ± $tol，实际 $actual")
    }

    // ---------------- ND 换算 ----------------

    @Test
    fun ndShiftsShutterByPowersOfTwo() {
        assertEquals(8_000_000L, PhotoCalc.shutterAfterNd(8_000_000L, 0))
        assertEquals(64_000_000L, PhotoCalc.shutterAfterNd(8_000_000L, 3), "1/125 × 8 档 = 0.064s")
        assertEquals(512_000_000L, PhotoCalc.shutterAfterNd(8_000_000L, 6), "1/125 × 64 = 0.512s")
        assertEquals(64_000_000_000L, PhotoCalc.shutterAfterNd(1_000_000_000L, 6), "1s × 64 = 64s")
    }

    @Test
    fun ndResultIsSnappedToCameraDial() {
        // 0.064s 不是拨盘档位（1/15 ≈ 0.0667s），吸附后文案应为 1/15 秒
        val raw = PhotoCalc.shutterAfterNd(8_000_000L, 3)!!
        assertEquals("1/15 秒", PhotoCalc.formatShutter(PhotoCalc.dialShutterNs(raw)))

        // 0.512s → 0.5 秒（1/2 档）
        val raw2 = PhotoCalc.shutterAfterNd(8_000_000L, 6)!!
        assertEquals("0.5 秒", PhotoCalc.formatShutter(PhotoCalc.dialShutterNs(raw2)))

        // 1/250 × 8 → 0.032s → 吸附到 1/30 秒
        val raw3 = PhotoCalc.shutterAfterNd(4_000_000L, 3)!!
        assertEquals("1/30 秒", PhotoCalc.formatShutter(PhotoCalc.dialShutterNs(raw3)))
    }

    @Test
    fun shutterFormattingCases() {
        assertEquals("--", PhotoCalc.formatShutter(0L))
        assertEquals("--", PhotoCalc.formatShutter(-1L))
        assertEquals("1/8000 秒", PhotoCalc.formatShutter(125_000L))
        assertEquals("1/125 秒", PhotoCalc.formatShutter(8_000_000L))
        assertEquals("0.5 秒", PhotoCalc.formatShutter(500_000_000L))
        assertEquals("1 秒", PhotoCalc.formatShutter(1_000_000_000L))
        assertEquals("2.5 秒", PhotoCalc.formatShutter(2_500_000_000L))
        assertEquals("1 分 5 秒", PhotoCalc.formatShutter(65_000_000_000L))
    }

    @Test
    fun dialDoesNotTouchShuttersBeyond30Seconds() {
        assertEquals(60_000_000_000L, PhotoCalc.dialShutterNs(60_000_000_000L), "超 30 秒原样保留，不夹回 30 秒")
        assertEquals("31 秒", PhotoCalc.formatShutter(PhotoCalc.dialShutterNs(31_000_000_000L)))
        // 30 秒以内才吸附：29 秒不是拨盘档，吸附到 30 秒
        assertEquals("30 秒", PhotoCalc.formatShutter(PhotoCalc.dialShutterNs(29_000_000_000L)))
    }

    @Test
    fun ndSummaryExplainsAndWarns() {
        val noFilter = PhotoCalc.ndSummary(8_000_000L, PhotoCalc.NdFilter.NONE)
        assertTrue(noFilter.contains("没加减光镜"), noFilter)
        assertTrue(noFilter.contains("1/125 秒"), noFilter)

        val nd64 = PhotoCalc.ndSummary(8_000_000L, PhotoCalc.NdFilter.ND64)
        assertTrue(nd64.contains("ND64"), nd64)
        assertTrue(nd64.contains("0.5 秒"), nd64)
        assertTrue(nd64.contains("三脚架"), "0.5 秒慢于手持极限，必须提醒上架：$nd64")

        // 1/8 × 8 → 1s 仍在 30s 内但已需要三脚架
        val slow = PhotoCalc.ndSummary(125_000_000L, PhotoCalc.NdFilter.ND8)
        assertTrue(slow.contains("1 秒"), slow)
        assertTrue(slow.contains("三脚架"), slow)

        // 1s × ND64 → 64s，超过专业模式 30 秒上限
        val tooLong = PhotoCalc.ndSummary(1_000_000_000L, PhotoCalc.NdFilter.ND64)
        assertTrue(tooLong.contains("超过 30 秒"), tooLong)

        // 1/1000 不加镜 → 仍在手持安全范围（不带三脚架警告）
        val fast = PhotoCalc.ndSummary(1_000_000L, PhotoCalc.NdFilter.ND8)
        assertTrue(fast.contains("手持安全范围"), fast)
    }

    @Test
    fun ndRejectsInvalidInputs() {
        assertNull(PhotoCalc.shutterAfterNd(0L, 3))
        assertNull(PhotoCalc.shutterAfterNd(-5L, 3))
        assertNull(PhotoCalc.shutterAfterNd(8_000_000L, -1))
        assertNull(PhotoCalc.shutterAfterNd(8_000_000L, 17))
        assertNull(PhotoCalc.shutterAfterNd(Long.MAX_VALUE, 10), "溢出应返回 null 而不是回绕")
    }

    // ---------------- 延时摄影 ----------------

    @Test
    fun timelapsePlanBasics() {
        val plan = PhotoCalc.timelapsePlan(3f, 30f, 30)!!
        assertEquals(900, plan.frames)
        assertNear(2700f, plan.totalSeconds.toFloat(), 0.01f)
        assertEquals("45 分钟", plan.totalText)
        val text = PhotoCalc.timelapseSummary(plan)
        assertTrue(text.contains("900 张"), text)
        assertTrue(text.contains("45 分钟"), text)
        assertTrue(text.contains("30fps"), text)
    }

    @Test
    fun timelapseHandlesFractionalAndRounding() {
        // 10s @ 24fps = 240 张 × 2s = 480s = 8 分钟
        val plan = PhotoCalc.timelapsePlan(2f, 10f, 24)!!
        assertEquals(240, plan.frames)
        assertEquals("8 分钟", plan.totalText)

        // 1.5s @ 30fps 间隔 1.3s → 45 张，总 58.5s → 取整 59 秒
        val plan2 = PhotoCalc.timelapsePlan(1.3f, 1.5f, 30)!!
        assertEquals(45, plan2.frames)
        assertEquals("59 秒", plan2.totalText)
        assertTrue(PhotoCalc.timelapseSummary(plan2).contains("1.3 秒"), "间隔保留 1 位小数")
    }

    @Test
    fun timelapseRejectsInvalid() {
        assertNull(PhotoCalc.timelapsePlan(0f, 30f, 30))
        assertNull(PhotoCalc.timelapsePlan(3f, -1f, 30))
        assertNull(PhotoCalc.timelapsePlan(3f, 30f, 0))
        assertNull(PhotoCalc.timelapsePlan(Float.NaN, 30f, 30))
        assertNull(PhotoCalc.timelapsePlan(3f, Float.POSITIVE_INFINITY, 30))
        assertEquals("--", PhotoCalc.timelapseSummary(null))
    }

    // ---------------- 星空 / 星轨 ----------------

    @Test
    fun starRule500And300() {
        assertNear(500f / 23f, PhotoCalc.starMaxShutterSec(23f)!!, 0.01f)
        assertNear(300f / 23f, PhotoCalc.starMaxShutterSec(23f, 300)!!, 0.01f)
        assertNear(500f / 14f, PhotoCalc.starMaxShutterSec(14f)!!, 0.01f)
        assertNull(PhotoCalc.starMaxShutterSec(0f))
        assertNull(PhotoCalc.starMaxShutterSec(-23f))
        assertNull(PhotoCalc.starMaxShutterSec(Float.NaN))
        assertNull(PhotoCalc.starMaxShutterSec(23f, 0))
    }

    @Test
    fun starTrailAngleFollowsEarthRotation() {
        assertNear(15f, PhotoCalc.starTrailDegrees(1f)!!, 0.001f, "1 小时 15°")
        assertNear(30f, PhotoCalc.starTrailDegrees(2f)!!, 0.001f, "2 小时 30°")
        assertNear(60f, PhotoCalc.starTrailDegrees(4f)!!, 0.001f, "4 小时 60°")
        assertNull(PhotoCalc.starTrailDegrees(0f))
        assertNull(PhotoCalc.starTrailDegrees(-1f))
        assertNull(PhotoCalc.starTrailDegrees(Float.NaN))
    }

    // ---------------- 景深 / 超焦距 ----------------

    @Test
    fun fullFrame50mmAtF8Focus5mMatchesTextbook() {
        // 全画幅 36×24mm：CoC = 0.03mm，H = 50²/(8×0.03)+50 ≈ 10.47m
        // 对 5m：近界 ≈ 3.39m，远界 ≈ 9.53m（DOF master 同口径）
        val r = PhotoCalc.depthOfField(50f, 8f, 36f, 24f, 5f)!!
        assertNear(10.47f, r.hyperfocalM, 0.05f, "超焦距")
        assertNear(3.39f, r.nearM, 0.05f, "近界")
        assertNotNull(r.farM)
        assertNear(9.53f, r.farM!!, 0.05f, "远界")
        assertNear(0.03f, r.cocMm, 1e-4f, "CoC")
    }

    @Test
    fun focusingAtHyperfocalPutsFarAtInfinityAndNearAtHalf() {
        val r0 = PhotoCalc.depthOfField(50f, 8f, 36f, 24f, 5f)!!
        val atH = PhotoCalc.depthOfField(50f, 8f, 36f, 24f, r0.hyperfocalM)!!
        assertNull(atH.farM, "对在超焦距上远界是无穷远")
        assertNear(r0.hyperfocalM / 2f, atH.nearM, 0.06f, "近界约为 H/2")
    }

    @Test
    fun phoneMainSensorHasDeepDof() {
        // 典型 1/1.28″ 级主摄：物理焦距 6.7mm f/1.7，传感器约 9.6×7.2mm
        val r = PhotoCalc.depthOfField(6.7f, 1.7f, 9.6f, 7.2f, 1f)!!
        assertTrue(r.hyperfocalM in 1.5f..6f, "小底超焦距应在几米量级，实际 ${r.hyperfocalM}")
        assertTrue(r.nearM < 1f, "对 1m 时近界应小于 1m，实际 ${r.nearM}")
        assertNotNull(r.farM)
        assertTrue(r.farM!! > 1f, "对 1m 时远界应大于 1m，实际 ${r.farM}")
        assertTrue(r.cocMm < 0.03f, "小底 CoC 必须按对角线缩小，实际 ${r.cocMm}")
    }

    @Test
    fun dofRejectsBadInputs() {
        assertNull(PhotoCalc.depthOfField(0f, 8f, 36f, 24f, 5f))
        assertNull(PhotoCalc.depthOfField(50f, 0f, 36f, 24f, 5f))
        assertNull(PhotoCalc.depthOfField(50f, 8f, 0f, 24f, 5f))
        assertNull(PhotoCalc.depthOfField(50f, 8f, 36f, 24f, 0f))
        assertNull(PhotoCalc.depthOfField(50f, 8f, 36f, 24f, Float.NaN))
        assertNull(PhotoCalc.depthOfField(Float.POSITIVE_INFINITY, 8f, 36f, 24f, 5f))
        // 对焦距离比焦距还近 → 无物理意义
        assertNull(PhotoCalc.depthOfField(50f, 8f, 36f, 24f, 0.02f))
    }

    // ---------------- 格式化 ----------------

    @Test
    fun durationFormatting() {
        assertEquals("0 秒", PhotoCalc.formatDuration(0.0))
        assertEquals("45 秒", PhotoCalc.formatDuration(45.0))
        assertEquals("1 分钟", PhotoCalc.formatDuration(60.0))
        assertEquals("1 分 5 秒", PhotoCalc.formatDuration(65.0))
        assertEquals("1 小时", PhotoCalc.formatDuration(3600.0))
        assertEquals("1 小时 30 分", PhotoCalc.formatDuration(5400.0))
        assertEquals("1 天 1 小时", PhotoCalc.formatDuration(90000.0))
        assertEquals("--", PhotoCalc.formatDuration(-1.0))
        assertEquals("--", PhotoCalc.formatDuration(Double.NaN))
        assertEquals("--", PhotoCalc.formatDuration(Double.POSITIVE_INFINITY))
    }

    @Test
    fun numberAndDistanceFormatting() {
        assertEquals("30", PhotoCalc.trimNum(30.0))
        assertEquals("2.5", PhotoCalc.trimNum(2.5))
        assertEquals("1.3", PhotoCalc.trimNum(1.25), "1.25 四舍五入到 1 位 = 1.3")
        assertEquals("--", PhotoCalc.trimNum(Double.NaN))
        assertEquals("23cm", PhotoCalc.formatDistance(0.234f))
        assertEquals("1.2m", PhotoCalc.formatDistance(1.24f))
        assertEquals("--", PhotoCalc.formatDistance(0f))
        assertEquals("--", PhotoCalc.formatDistance(Float.POSITIVE_INFINITY))
    }
}
