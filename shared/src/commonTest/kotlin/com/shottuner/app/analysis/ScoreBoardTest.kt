package com.shottuner.app.analysis

import com.shottuner.app.growth.TechniqueDex
import com.shottuner.app.knowledge.PhotographyBook
import com.shottuner.app.model.CompositionHint
import com.shottuner.app.model.FrameStats
import com.shottuner.app.model.SceneType
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.test.Test

/**
 * 四维参考分测试。
 *
 * 每个用例只验一件事：分项边界、阈值口径、未测降级、建议数量。
 * 数值断言尽量用区间而不是精确值 —— 标定常数未来会被真机样张微调，
 * 用例不该因为把 0.12 调成 0.11 就全红。
 */
class ScoreBoardTest {

    private fun stats(
        meanLuma: Float = 0.5f,
        highlightClip: Float = 0f,
        shadowClip: Float = 0f,
        centerLuma: Float = 0.5f,
        focusVar: Float = 0f,
        edgeDensity: Float = 0.2f,
        skinRatio: Float = 0f,
        saturation: Float = 0.3f,
        meanR: Float = 0.35f,
        meanB: Float = 0.35f
    ): FrameStats = FrameStats(
        histogram = FloatArray(256),
        meanLuma = meanLuma,
        p05 = 0.1f,
        p50 = 0.5f,
        p95 = 0.9f,
        highlightClip = highlightClip,
        shadowClip = shadowClip,
        meanR = meanR,
        meanG = 0.35f,
        meanB = meanB,
        saturation = saturation,
        centerLuma = centerLuma,
        edgeDensity = edgeDensity,
        skinRatio = skinRatio,
        width = 1920,
        height = 1080,
        focusVar = focusVar
    )

    private fun hint(
        score: Int = 100,
        tiltDeg: Float = 0f,
        horizonDetected: Boolean = false,
        subjectX: Float = 0.5f,
        subjectY: Float = 0.5f,
        suggestMove: Boolean = false,
        scoreNoTilt: Int = score,
        horizonY: Float = 0.5f
    ): CompositionHint = CompositionHint(
        score = score,
        tiltDeg = tiltDeg,
        horizonDetected = horizonDetected,
        horizonY = horizonY,
        subjectX = subjectX,
        subjectY = subjectY,
        subjectConfidence = 0.8f,
        subjectSize = 0.25f,
        subjectLeft = (subjectX - 0.125f).coerceIn(0f, 1f),
        subjectTop = (subjectY - 0.125f).coerceIn(0f, 1f),
        subjectRight = (subjectX + 0.125f).coerceIn(0f, 1f),
        subjectBottom = (subjectY + 0.125f).coerceIn(0f, 1f),
        targetX = 0.3333f,
        targetY = 0.3333f,
        suggestMove = suggestMove,
        tips = emptyList(),
        scoreNoTilt = scoreNoTilt
    )

    // ── 满分与总分 ─────────────────────────────────────────────────────────────

    @Test
    fun perfectScores100() {
        val result = ScoreBoard.score(
            stats = stats(meanLuma = 0.5f, focusVar = 5_000f),
            hint = hint(score = 100, tiltDeg = 0f, horizonDetected = true),
            roll = 0f,
            scene = SceneType.LANDSCAPE
        )
        assertEquals(100, result.total, "四个维度都满分应得 100")
        assertEquals("优秀", result.grade)
        assertEquals(4, result.dimensions.size)
        assertEquals(
            listOf(
                ScoreDimension.LEVEL,
                ScoreDimension.EXPOSURE,
                ScoreDimension.COMPOSITION,
                ScoreDimension.CLARITY
            ),
            result.dimensions.map { it.dimension }
        )
    }

    @Test
    fun totalIsSumOfDimensions() {
        val result = ScoreBoard.score(
            stats = stats(meanLuma = 0.2f, shadowClip = 0.2f, focusVar = 41f),
            hint = hint(score = 60, tiltDeg = 4f, horizonDetected = true),
            roll = null,
            scene = SceneType.LANDSCAPE
        )
        assertEquals(result.dimensions.sumOf { it.score }, result.total)
        assertEquals(ScoreBoard.gradeOf(result.total), result.grade)
        for (dimension in result.dimensions) {
            assertTrue(dimension.score >= 0, "${dimension.label} 不能是负数")
            assertTrue(dimension.score <= dimension.max, "${dimension.label} 不能超过上限")
        }
    }

    // ── 水平度 ─────────────────────────────────────────────────────────────────

    @Test
    fun levelBoundaries() {
        // 有地平线时用 tiltDeg
        assertEquals(25, ScoreBoard.level(null, hint(tiltDeg = 0f, horizonDetected = true)).score)
        assertEquals(25, ScoreBoard.level(null, hint(tiltDeg = 1f, horizonDetected = true)).score)
        // 3° → 25*(1-0.5) = 12.5，四舍五入 13，允许 ±1
        val three = ScoreBoard.level(null, hint(tiltDeg = 3f, horizonDetected = true)).score
        assertTrue(three in 11..13, "3° 应落在 11..13，实际 $three")
        assertEquals(0, ScoreBoard.level(null, hint(tiltDeg = 5f, horizonDetected = true)).score)
        assertEquals(0, ScoreBoard.level(null, hint(tiltDeg = 6f, horizonDetected = true)).score)
    }

    @Test
    fun levelUnmeasuredGivesFull() {
        val dimension = ScoreBoard.level(null, hint(horizonDetected = false))
        assertEquals(25, dimension.score, "两个数据源都没有 → 记满分")
        assertFalse(dimension.measured, "必须标未测，UI 不能显示 0")
    }

    @Test
    fun gravityRollOnlyPenalizesBeyondThreeDegrees() {
        // 没有地平线时，手机歪 2° 不代表画面歪 → 不扣分
        val mild = ScoreBoard.level(2f, hint(horizonDetected = false))
        assertEquals(25, mild.score)
        assertTrue(mild.measured)

        // 超过 3° 才按公式扣
        val severe = ScoreBoard.level(6f, hint(horizonDetected = false))
        assertEquals(0, severe.score)
    }

    // ── 曝光 ───────────────────────────────────────────────────────────────────

    @Test
    fun exposureStrictVsRelaxed() {
        // 同一张暗调画面：风景按严格档扣光，夜景走宽松档少扣
        val dim = stats(meanLuma = 0.20f, shadowClip = 0.10f)
        val strict = ScoreBoard.exposure(dim, SceneType.LANDSCAPE).score
        val relaxed = ScoreBoard.exposure(dim, SceneType.NIGHT).score
        assertEquals(10, strict)
        assertEquals(30, relaxed)
        assertTrue(relaxed > strict, "夜间必须比白天宽容")
    }

    @Test
    fun exposureHardCap() {
        val blown = ScoreBoard.exposure(stats(meanLuma = 0.7f, highlightClip = 0.5f), SceneType.LANDSCAPE)
        assertTrue(blown.score <= 10, "严重过曝必须落 10 分以内，实际 ${blown.score}")

        val pitchBlack = ScoreBoard.exposure(stats(meanLuma = 0.05f, shadowClip = 0.9f), SceneType.LANDSCAPE)
        assertTrue(pitchBlack.score <= 10, "严重欠曝必须落 10 分以内")
    }

    @Test
    fun exposureThresholdsAreConvertedFromPrd() {
        // PRD 口径 → shottuner 口径的换算结果必须写死在常量里（§6.3）
        assertEquals(0.20f, ScoreBoard.CLIP_HIGH_PRD, 0.0001f)
        assertEquals(0.12f, ScoreBoard.CLIP_HIGH_CONVERTED, 0.0001f)
        assertEquals(0.35f, ScoreBoard.CLIP_LOW_PRD, 0.0001f)
        assertEquals(0.245f, ScoreBoard.CLIP_LOW_CONVERTED, 0.0001f)
        assertTrue(ScoreBoard.CLIP_HIGH_CONVERTED < ScoreBoard.CLIP_HIGH_PRD, "换算后的过曝阈值必须比 PRD 更敏感")
        assertTrue(ScoreBoard.CLIP_LOW_CONVERTED < ScoreBoard.CLIP_LOW_PRD, "换算后的欠曝阈值必须比 PRD 更敏感")
    }

    // ── 构图 ───────────────────────────────────────────────────────────────────

    @Test
    fun compositionScalesByQuarter() {
        assertEquals(25, ScoreBoard.composition(hint(scoreNoTilt = 100)).score)
        assertEquals(20, ScoreBoard.composition(hint(scoreNoTilt = 80)).score)
        assertEquals(0, ScoreBoard.composition(hint(scoreNoTilt = 0)).score)
    }

    @Test
    fun compositionIgnoresTiltPenalty() {
        // score 已经被倾斜扣过，scoreNoTilt 才是给四维分用的
        val tilted = hint(score = 70, tiltDeg = 5f, horizonDetected = true, scoreNoTilt = 90)
        // 90 * 0.25 = 22.5，四舍五入取 23（与水平度 12.5 → 13 同一套口径）
        assertEquals(23, ScoreBoard.composition(tilted).score)
    }

    // ── 清晰度 ─────────────────────────────────────────────────────────────────

    @Test
    fun clarityFromSharpness() {
        val unmeasured = ScoreBoard.clarity(stats(focusVar = 0f))
        assertEquals(0, unmeasured.score, "没算过就是 0 分")
        assertFalse(unmeasured.measured, "但必须标未测")

        val mid = ScoreBoard.clarity(stats(focusVar = 41f))
        assertTrue(mid.score in 5..15, "中等清晰度应落在 5..15，实际 ${mid.score}")
        assertTrue(mid.measured)

        val sharp = ScoreBoard.clarity(stats(focusVar = 5_000f))
        assertEquals(20, sharp.score)
    }

    @Test
    fun sharpnessFlatVsCheckerboard() {
        val flat = FloatArray(16 * 16) { 128f }
        assertEquals(0f, SharpnessMeter.laplacianVariance(flat, 16, 16), 0.0001f)
        assertEquals(0f, SharpnessMeter.normalize(0f, 0.5f), 0.0001f)

        val checker = FloatArray(16 * 16) { index ->
            val x = index % 16
            val y = index / 16
            if ((x + y) % 2 == 0) 255f else 0f
        }
        val checkerVar = SharpnessMeter.laplacianVariance(checker, 16, 16)
        assertTrue(checkerVar > 1_000f, "棋盘格的拉普拉斯方差必须显著更大，实际 $checkerVar")
        assertTrue(SharpnessMeter.normalize(checkerVar, 0.5f) > 0.5f, "棋盘格应判为足够锐利")
    }

    @Test
    fun sharpnessCompareNormalizesByLuma() {
        // 同一块纹理的原始方差与亮度无关，但归一化分母 `meanLuma*255+8` 更小
        // → 暗画面的归一化值更大，因此"暗"不会被误判成"糊"。
        // 注意要断言归一化前的中间量：`normalize()` 在 HIGH_BREAK 处封顶，
        // 这块棋盘纹理两档都会顶到 1.0，封顶后就看不出差异了。
        val pattern = FloatArray(16 * 16) { index ->
            val x = index % 16
            if (x % 2 == 0) 60f else 20f
        }
        val variance = SharpnessMeter.laplacianVariance(pattern, 16, 16)
        val dark = SharpnessMeter.normalizedVariance(variance, 0.15f)
        val bright = SharpnessMeter.normalizedVariance(variance, 0.60f)
        assertTrue(dark > bright, "对比度归一化后，暗画面的归一化方差必须更大，dark=$dark bright=$bright")

        // 落到 0..1 判级时，暗画面也不能比亮画面更容易判糊（含封顶后相等）
        assertTrue(
            SharpnessMeter.normalize(variance, 0.15f) >= SharpnessMeter.normalize(variance, 0.60f),
            "暗画面不能被判得更糊"
        )
    }

    // ── 建议 ───────────────────────────────────────────────────────────────────

    @Test
    fun recommendationsAtMostThree() {
        val result = ScoreBoard.score(
            stats = stats(meanLuma = 0.15f, shadowClip = 0.2f, highlightClip = 0.2f, focusVar = 0f),
            hint = hint(score = 40, tiltDeg = 6f, horizonDetected = true, subjectX = 0.02f, suggestMove = true),
            roll = 6f,
            scene = SceneType.LANDSCAPE
        )
        assertTrue(result.recommendations.size <= 3, "最多 3 条，实际 ${result.recommendations.size}")
        assertEquals(3, result.recommendations.size, "三个维度都扣分 → 3 条")
        val dimensions = result.recommendations.map { it.dimension }
        assertEquals(dimensions.size, dimensions.distinct().size, "每维度最多 1 条")
        for (recommendation in result.recommendations) {
            assertTrue(recommendation.text.isNotEmpty(), "建议文案不能为空")
        }
    }

    @Test
    fun recommendationsAllPerfect() {
        val result = ScoreBoard.score(
            stats = stats(meanLuma = 0.5f, focusVar = 5_000f),
            hint = hint(score = 100, tiltDeg = 0f, horizonDetected = true),
            roll = 0f,
            scene = SceneType.LANDSCAPE
        )
        assertEquals(1, result.recommendations.size, "满分只给一句话")
        assertEquals(ScoreBoard.ALL_PERFECT_TEXT, result.recommendations[0].text)
    }

    @Test
    fun recommendationPointsToRealTipId() {
        val result = ScoreBoard.score(
            stats = stats(meanLuma = 0.5f, highlightClip = 0.3f, focusVar = 5_000f),
            hint = hint(score = 100, horizonDetected = false),
            roll = null,
            scene = SceneType.LANDSCAPE
        )
        val exposure = result.recommendations.firstOrNull { it.dimension == ScoreDimension.EXPOSURE }
        assertNotNull(exposure, "过曝必须给一条曝光建议")
        assertEquals("basic_protect_highlights", exposure!!.tipId)
    }

    @Test
    fun levelRecommendationCarriesDirection() {
        val result = ScoreBoard.score(
            stats = stats(meanLuma = 0.5f, focusVar = 5_000f),
            hint = hint(score = 100, tiltDeg = 4f, horizonDetected = true),
            roll = null,
            scene = SceneType.LANDSCAPE
        )
        val level = result.recommendations.firstOrNull { it.dimension == ScoreDimension.LEVEL }
        assertNotNull(level)
        assertTrue(level!!.text.contains("4°"), "建议要带角度")
        assertTrue(
            level.text.contains("顺时针") || level.text.contains("逆时针"),
            "建议要带方向"
        )
        assertEquals("landscape_horizon_level", level.tipId)
    }

    // ── 等级 ───────────────────────────────────────────────────────────────────

    @Test
    fun gradeBoundaries() {
        assertEquals("优秀", ScoreBoard.gradeOf(100))
        assertEquals("优秀", ScoreBoard.gradeOf(85))
        assertEquals("良好", ScoreBoard.gradeOf(84))
        assertEquals("良好", ScoreBoard.gradeOf(70))
        assertEquals("及格", ScoreBoard.gradeOf(69))
        assertEquals("及格", ScoreBoard.gradeOf(60))
        assertEquals("待改进", ScoreBoard.gradeOf(59))
        assertEquals("待改进", ScoreBoard.gradeOf(0))
    }

    // ── 词表：可解锁的 tipId 不再只有 7 条 ─────────────────────────────────────
    //
    // 图鉴的解锁要「照做 + 达标」，"照做"靠任务派发，任务的 tipId 全部来自这里。
    // 所以**建议词表多长，图鉴最多就能解锁几条**（见 TechniqueDex 文件头）。
    // 本节锁两件事：
    //   ① 词表规模 ≥ 15，且每条都能在技法库里查到、都绑了维度；
    //   ② 每条不是"写在常量里好看"，而是真有触发条件能产出它。

    /** 一个「应当产出某条 tipId」的场景。规模断言与可达性断言都从这张表推导。 */
    private data class TipCase(
        val expected: String,
        val dimension: ScoreDimension,
        val scene: SceneType,
        val stats: FrameStats,
        val hint: CompositionHint,
        val roll: Float?
    )

    private fun recommendationsOf(
        scene: SceneType,
        stats: FrameStats,
        hint: CompositionHint,
        roll: Float?
    ): List<Recommendation> = ScoreBoard.score(
        stats = stats,
        hint = hint,
        roll = roll,
        scene = scene
    ).recommendations

    private fun tipIdOf(case: TipCase): String? = recommendationsOf(
        scene = case.scene,
        stats = case.stats,
        hint = case.hint,
        roll = case.roll
    ).firstOrNull { it.dimension == case.dimension }?.tipId

    /**
     * 20 个场景，一场景一条 tipId，覆盖 `ScoreBoard.MISSION_TIP_IDS` 全表。
     *
     * 每个场景都刻意让**目标维度是唯一扣分项**（除少数必须同时扣的）——
     * 这样建议一定落在 top 3 里，断言不会因为排序而抖动。
     */
    private fun tipCases(): List<TipCase> = listOf(
        // ── 原有 7 条（老条件下仍产出老 tipId）───────────────────────────────
        TipCase(
            "landscape_horizon_level", ScoreDimension.LEVEL, SceneType.LANDSCAPE,
            stats(meanLuma = 0.5f, focusVar = 5_000f),
            hint(tiltDeg = 4f, horizonDetected = true), null
        ),
        TipCase(
            "basic_protect_highlights", ScoreDimension.EXPOSURE, SceneType.LANDSCAPE,
            stats(meanLuma = 0.5f, highlightClip = 0.3f, focusVar = 5_000f),
            hint(), null
        ),
        TipCase(
            "light_white_add_black_minus", ScoreDimension.EXPOSURE, SceneType.LANDSCAPE,
            stats(meanLuma = 0.20f, shadowClip = 0.10f, focusVar = 5_000f),
            hint(), null
        ),
        TipCase(
            "portrait_backlit_face_first", ScoreDimension.EXPOSURE, SceneType.PORTRAIT,
            stats(meanLuma = 0.5f, centerLuma = 0.3f, highlightClip = 0.05f, focusVar = 5_000f),
            hint(), null
        ),
        TipCase(
            "portrait_eyes_thirds", ScoreDimension.COMPOSITION, SceneType.LANDSCAPE,
            stats(meanLuma = 0.5f, focusVar = 5_000f),
            hint(scoreNoTilt = 60, suggestMove = true), null
        ),
        TipCase(
            "portrait_headroom", ScoreDimension.COMPOSITION, SceneType.LANDSCAPE,
            stats(meanLuma = 0.5f, focusVar = 5_000f),
            hint(scoreNoTilt = 60, subjectX = 0.02f), null
        ),
        TipCase(
            "move_elbow_tucked", ScoreDimension.CLARITY, SceneType.LANDSCAPE,
            stats(meanLuma = 0.5f, focusVar = 4f), hint(), null
        ),

        // ── LEVEL：没有地平线时看竖边 ─────────────────────────────────────────
        TipCase(
            "street_vertical_lines", ScoreDimension.LEVEL, SceneType.LANDSCAPE,
            stats(meanLuma = 0.5f, focusVar = 5_000f), hint(), 6f
        ),

        // ── EXPOSURE：按场景分派 ──────────────────────────────────────────────
        TipCase(
            "night_protect_highlights", ScoreDimension.EXPOSURE, SceneType.NIGHT,
            stats(meanLuma = 0.5f, highlightClip = 0.3f, focusVar = 5_000f), hint(), null
        ),
        TipCase(
            "silhouette_meter_sky", ScoreDimension.EXPOSURE, SceneType.BACKLIT,
            stats(meanLuma = 0.5f, highlightClip = 0.3f, focusVar = 5_000f), hint(), null
        ),
        TipCase(
            "indoor_one_color_temp", ScoreDimension.EXPOSURE, SceneType.INDOOR,
            stats(meanLuma = 0.5f, highlightClip = 0.05f, focusVar = 5_000f, meanR = 0.40f, meanB = 0.30f),
            hint(), null
        ),
        TipCase(
            "indoor_lock_white_balance", ScoreDimension.EXPOSURE, SceneType.INDOOR,
            stats(meanLuma = 0.5f, highlightClip = 0.05f, focusVar = 5_000f),
            hint(), null
        ),
        TipCase(
            "landscape_golden_blue_hour", ScoreDimension.EXPOSURE, SceneType.LANDSCAPE,
            stats(meanLuma = 0.5f, highlightClip = 0.05f, focusVar = 5_000f), hint(), null
        ),

        // ── COMPOSITION：按场景分派 ───────────────────────────────────────────
        TipCase(
            "landscape_horizon_thirds", ScoreDimension.COMPOSITION, SceneType.LANDSCAPE,
            stats(meanLuma = 0.5f, focusVar = 5_000f),
            hint(scoreNoTilt = 60, horizonDetected = true, horizonY = 0.5f), null
        ),
        TipCase(
            "landscape_leading_lines", ScoreDimension.COMPOSITION, SceneType.LANDSCAPE,
            stats(meanLuma = 0.5f, focusVar = 5_000f), hint(scoreNoTilt = 60), null
        ),
        TipCase(
            "street_compose_then_wait", ScoreDimension.COMPOSITION, SceneType.NIGHT,
            stats(meanLuma = 0.5f, focusVar = 5_000f), hint(scoreNoTilt = 60), null
        ),
        TipCase(
            "silhouette_clean_shape", ScoreDimension.COMPOSITION, SceneType.BACKLIT,
            stats(meanLuma = 0.5f, focusVar = 5_000f), hint(scoreNoTilt = 60), null
        ),

        // ── CLARITY：按场景分派 ───────────────────────────────────────────────
        TipCase(
            "night_handheld_static", ScoreDimension.CLARITY, SceneType.NIGHT,
            stats(meanLuma = 0.5f, focusVar = 4f), hint(), null
        ),
        TipCase(
            "night_iso_ceiling", ScoreDimension.CLARITY, SceneType.NIGHT,
            stats(meanLuma = 0.20f, focusVar = 4f), hint(), null
        ),
        TipCase(
            "action_freeze_250", ScoreDimension.CLARITY, SceneType.ACTION,
            stats(meanLuma = 0.5f, focusVar = 4f), hint(), null
        )
    )

    @Test
    fun missionVocabularyIsAtLeastFifteenTips() {
        val vocabulary = ScoreBoard.MISSION_TIP_IDS
        assertTrue(
            vocabulary.size >= 15,
            "可解锁的 tipId 词表必须 ≥ 15（原来只有 7 条），实际 ${vocabulary.size}"
        )
        assertEquals(
            vocabulary.size,
            vocabulary.toSet().size,
            "词表里不能有重复 tipId"
        )
        // 场景表里能真的产出的 distinct tipId 也要够数 —— 常量写得多不代表分派写得全
        val produced = tipCases().map { it.expected }.toSet()
        assertTrue(produced.size >= 15, "能落地的 tipId 至少 15 条，实际 ${produced.size}")
    }

    @Test
    fun missionVocabularyEqualsReachableSet() {
        val declared = ScoreBoard.MISSION_TIP_IDS.toSet()
        val reachable = tipCases().map { it.expected }.toSet()
        assertEquals(
            declared,
            reachable,
            "声明了却产不出（或产出了却没登记）的 tipId：" +
                "多=${declared - reachable} 少=${reachable - declared}"
        )
    }

    @Test
    fun missionTipsAreAllUnlockableInTheBook() {
        for (id in ScoreBoard.MISSION_TIP_IDS) {
            val entry = TechniqueDex.byId(id)
            assertNotNull(entry, "$id 必须在图鉴（PhotographyBook.all）里，否则解锁判定会直接 return false")
            assertTrue(
                PhotographyBook.all.any { it.id == id },
                "$id 必须存在于技法库里"
            )
            val dimension = entry!!.dimension
            assertNotNull(dimension, "$id 必须绑了维度，否则拿了 id 也永远解锁不了（图鉴退回 7 条封顶）")
            assertTrue(
                TechniqueDex.byDimension(dimension!!).any { it.id == id },
                "$id 必须出现在 byDimension($dimension) 里"
            )
        }
    }

    @Test
    fun everyTipCaseProducesItsTipIdWithMatchingDimension() {
        for (case in tipCases()) {
            val recs = recommendationsOf(case.scene, case.stats, case.hint, case.roll)
            val rec = recs.firstOrNull { it.dimension == case.dimension }
            assertNotNull(rec, "${case.expected}：${case.scene} 场景必须给出 ${case.dimension} 的建议，实际 ${recs.map { it.tipId }}")
            assertEquals(case.expected, rec!!.tipId, "场景 → tipId 分派走样")
            assertTrue(rec.text.isNotEmpty(), "${case.expected} 的文案不能为空")
            // 建议声明的维度必须与图鉴里登记的维度一致：解锁按图鉴维度取满分线
            assertEquals(
                case.dimension,
                TechniqueDex.byId(rec.tipId)?.dimension,
                "${case.expected} 的维度必须与图鉴登记一致"
            )
        }
    }

    // ── 新分支逐条：每个触发条件各一条用例 ────────────────────────────────────

    @Test
    fun noHorizonTiltFallsBackToVerticalLines() {
        // 没有地平线、只有重力在报歪 → 判断依据换成竖边（street_vertical_lines）
        val rec = recommendationsOf(
            SceneType.LANDSCAPE,
            stats(meanLuma = 0.5f, focusVar = 5_000f),
            hint(horizonDetected = false),
            6f
        ).first { it.dimension == ScoreDimension.LEVEL }
        assertEquals("street_vertical_lines", rec.tipId)
        assertTrue(rec.text.contains("6°"), "建议要带角度，实际 ${rec.text}")
        assertTrue(rec.text.contains("顺时针") || rec.text.contains("逆时针"), "建议要带方向")
        assertTrue(rec.text.contains("竖"), "文案要讲竖边 / 竖网格线，不能还说地平线：${rec.text}")
        assertFalse(rec.text.contains("地平线"), "画面里没有地平线，文案不能提地平线：${rec.text}")
    }

    @Test
    fun nightHighlightPointsToNightProtectHighlights() {
        val rec = recommendationsOf(
            SceneType.NIGHT,
            stats(meanLuma = 0.5f, highlightClip = 0.3f, focusVar = 5_000f),
            hint(),
            null
        ).first { it.dimension == ScoreDimension.EXPOSURE }
        assertEquals("night_protect_highlights", rec.tipId, "夜景的亮部溢出用夜景那条")
        assertTrue(rec.text.contains("EV"), "夜景压高光要讲 EV 往下拉：${rec.text}")
    }

    @Test
    fun backlitHighlightPointsToSilhouetteMeterSky() {
        val rec = recommendationsOf(
            SceneType.BACKLIT,
            stats(meanLuma = 0.5f, highlightClip = 0.3f, focusVar = 5_000f),
            hint(),
            null
        ).first { it.dimension == ScoreDimension.EXPOSURE }
        assertEquals("silhouette_meter_sky", rec.tipId, "逆光的亮部溢出 → 对天空测光")
        assertTrue(rec.text.contains("测光"), "文案要讲测光：${rec.text}")
    }

    @Test
    fun landscapeHighlightStillKeepsTheOldTip() {
        // 老条件老 id：普通场景的亮部溢出仍是 basic_protect_highlights
        val rec = recommendationsOf(
            SceneType.LANDSCAPE,
            stats(meanLuma = 0.5f, highlightClip = 0.3f, focusVar = 5_000f),
            hint(),
            null
        ).first { it.dimension == ScoreDimension.EXPOSURE }
        assertEquals("basic_protect_highlights", rec.tipId)
    }

    @Test
    fun indoorWarmCastPointsToOneColorTemp() {
        val rec = recommendationsOf(
            SceneType.INDOOR,
            stats(meanLuma = 0.5f, highlightClip = 0.05f, focusVar = 5_000f, meanR = 0.40f, meanB = 0.30f),
            hint(),
            null
        ).first { it.dimension == ScoreDimension.EXPOSURE }
        assertEquals("indoor_one_color_temp", rec.tipId, "室内偏暖 / 混色 → 只留一种色温")
        assertTrue(rec.text.contains("灯") || rec.text.contains("色温"), "文案要讲光源：${rec.text}")
    }

    @Test
    fun indoorNeutralCastPointsToLockWhiteBalance() {
        val rec = recommendationsOf(
            SceneType.INDOOR,
            stats(meanLuma = 0.5f, highlightClip = 0.05f, focusVar = 5_000f),
            hint(),
            null
        ).first { it.dimension == ScoreDimension.EXPOSURE }
        assertEquals("indoor_lock_white_balance", rec.tipId)
        assertTrue(rec.text.contains("白平衡") || rec.text.contains("白墙"), "文案要讲白平衡：${rec.text}")
    }

    @Test
    fun landscapeElseBranchPointsToGoldenBlueHour() {
        val rec = recommendationsOf(
            SceneType.LANDSCAPE,
            stats(meanLuma = 0.5f, highlightClip = 0.05f, focusVar = 5_000f),
            hint(),
            null
        ).first { it.dimension == ScoreDimension.EXPOSURE }
        assertEquals("landscape_golden_blue_hour", rec.tipId)
        assertTrue(rec.text.contains("小时") || rec.text.contains("蓝调"), "文案要讲黄金 / 蓝调时刻：${rec.text}")
    }

    @Test
    fun landscapeHorizonOnCenterPointsToHorizonThirds() {
        val rec = recommendationsOf(
            SceneType.LANDSCAPE,
            stats(meanLuma = 0.5f, focusVar = 5_000f),
            hint(scoreNoTilt = 60, horizonDetected = true, horizonY = 0.5f),
            null
        ).first { it.dimension == ScoreDimension.COMPOSITION }
        assertEquals("landscape_horizon_thirds", rec.tipId, "地平线切在中间 → 让到三分线")
        assertTrue(rec.text.contains("三分线"), "文案要讲三分线：${rec.text}")
    }

    @Test
    fun landscapeWithoutHorizonPointsToLeadingLines() {
        val rec = recommendationsOf(
            SceneType.LANDSCAPE,
            stats(meanLuma = 0.5f, focusVar = 5_000f),
            hint(scoreNoTilt = 60),
            null
        ).first { it.dimension == ScoreDimension.COMPOSITION }
        assertEquals("landscape_leading_lines", rec.tipId)
        assertTrue(rec.text.contains("引向") || rec.text.contains("栏杆"), "文案要讲引导线：${rec.text}")
    }

    @Test
    fun nightCompositionPointsToComposeThenWait() {
        val rec = recommendationsOf(
            SceneType.NIGHT,
            stats(meanLuma = 0.5f, focusVar = 5_000f),
            hint(scoreNoTilt = 60),
            null
        ).first { it.dimension == ScoreDimension.COMPOSITION }
        assertEquals("street_compose_then_wait", rec.tipId)
        assertTrue(rec.text.contains("背"), "文案要讲先找背景：${rec.text}")
    }

    @Test
    fun backlitCompositionPointsToCleanShape() {
        val rec = recommendationsOf(
            SceneType.BACKLIT,
            stats(meanLuma = 0.5f, focusVar = 5_000f),
            hint(scoreNoTilt = 60),
            null
        ).first { it.dimension == ScoreDimension.COMPOSITION }
        assertEquals("silhouette_clean_shape", rec.tipId)
        assertTrue(rec.text.contains("剪影") || rec.text.contains("轮廓"), "文案要讲剪影形状：${rec.text}")
    }

    @Test
    fun nightBlurWithEnoughLightPointsToHandheldStatic() {
        val rec = recommendationsOf(
            SceneType.NIGHT,
            stats(meanLuma = 0.5f, focusVar = 4f),
            hint(),
            null
        ).first { it.dimension == ScoreDimension.CLARITY }
        assertEquals("night_handheld_static", rec.tipId, "夜里糊了先想手抖")
        assertTrue(rec.text.contains("静止") || rec.text.contains("撑"), "文案要讲静止 / 撑住：${rec.text}")
    }

    @Test
    fun nightBlurWhenVeryDarkPointsToIsoCeiling() {
        val rec = recommendationsOf(
            SceneType.NIGHT,
            stats(meanLuma = 0.20f, focusVar = 4f),
            hint(),
            null
        ).first { it.dimension == ScoreDimension.CLARITY }
        assertEquals("night_iso_ceiling", rec.tipId, "夜里又暗又糊 → ISO 顶太高，先压 ISO")
        assertTrue(rec.text.contains("ISO") || rec.text.contains("1600"), "文案要讲 ISO 上限：${rec.text}")
    }

    @Test
    fun actionBlurPointsToFreeze250() {
        val rec = recommendationsOf(
            SceneType.ACTION,
            stats(meanLuma = 0.5f, focusVar = 4f),
            hint(),
            null
        ).first { it.dimension == ScoreDimension.CLARITY }
        assertEquals("action_freeze_250", rec.tipId)
        assertTrue(rec.text.contains("1/250"), "文案要讲快门 1/250：${rec.text}")
    }

    @Test
    fun nonNightBlurStillUsesElbowTucked() {
        // 老分支不变：非夜景 / 非动态的糊，还是 move_elbow_tucked
        val rec = recommendationsOf(
            SceneType.LANDSCAPE,
            stats(meanLuma = 0.5f, focusVar = 4f),
            hint(),
            null
        ).first { it.dimension == ScoreDimension.CLARITY }
        assertEquals("move_elbow_tucked", rec.tipId)
        assertTrue(rec.text.contains("手肘"), "文案要讲手肘：${rec.text}")
    }
}
