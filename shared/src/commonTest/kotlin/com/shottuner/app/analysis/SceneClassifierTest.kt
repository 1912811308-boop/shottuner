package com.shottuner.app.analysis

import com.shottuner.app.model.FrameStats
import com.shottuner.app.model.SceneType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 场景融合判定的回归测试。
 *
 * ## 为什么要有这个文件
 *
 * 2026-11-09 用户反馈「识别人像还是风景的精确度不高」。查下来不是模型不行，
 * 是**两条规则把最常见的户外人像判成了风景**（详见下面 `outdoorPortrait…` 的注释）。
 * 这类错在代码里完全看不出来 —— 两个分支单独看都对，只有「人 + 天空」同时出现时才错，
 * 而它恰恰是最常见的拍法。所以把它钉成测试。
 *
 * ## 为什么测 `SceneClassifier` 而不是 `AiVision`
 *
 * `AiVision` 判的是「AI 看到什么」（依赖 ML Kit，真机才能跑），
 * `SceneClassifier` 判的是「AI 与规则的证据怎么融合」——**后者才是决策点**，
 * 且是纯函数（只吃 FrameStats + AiVisionResult），可以在 `commonTest` 里直接跑。
 */
class SceneClassifierTest {

    // ── 素材构造 ──────────────────────────────────────────────────────────────

    /**
     * 构造一份「风景倾向」的统计量：饱和度高、动态范围大、纹理密度中等、亮度居中。
     *
     * ★ 刻意避开逆光的判据（`highlightClip > 0.03` 与 `p05 < 0.20`），
     *   否则会先命中 `SceneClassifier` 里那条「逆光规则自信就不让 AI 改判」，
     *   把要测的分支挡住 —— 那样测试会因为不相干的原因变红/变绿。
     */
    private fun landscapeStats(): FrameStats = FrameStats(
        histogram = FloatArray(256),
        meanLuma = 0.50f,
        p05 = 0.35f,
        p50 = 0.50f,
        p95 = 0.95f,
        highlightClip = 0.0f,
        shadowClip = 0.0f,
        meanR = 0.5f,
        meanG = 0.5f,
        meanB = 0.5f,
        saturation = 0.45f,
        centerLuma = 0.50f,
        edgeDensity = 0.20f,
        skinRatio = 0.02f,
        width = 640,
        height = 480
    )

    /** 一份「什么都测不出」的统计量，用来让 AI 侧成为唯一证据。 */
    private fun neutralStats(): FrameStats = FrameStats(
        histogram = FloatArray(256),
        meanLuma = 0.45f,
        p05 = 0.30f,
        p50 = 0.45f,
        p95 = 0.60f,
        highlightClip = 0.0f,
        shadowClip = 0.0f,
        meanR = 0.5f,
        meanG = 0.5f,
        meanB = 0.5f,
        saturation = 0.20f,
        centerLuma = 0.45f,
        edgeDensity = 0.02f,
        skinRatio = 0.0f,
        width = 640,
        height = 480
    )

    private fun ai(
        scene: AiScene,
        confidence: Float,
        faceCount: Int = 0,
        faceArea: Float = 0f
    ): AiVisionResult = AiVisionResult(
        scene = scene,
        confidence = confidence,
        faceCount = faceCount,
        faceArea = faceArea,
        tags = emptyList(),
        ok = true
    )

    // ── 核心回归 ──────────────────────────────────────────────────────────────

    /**
     * ★ 这一条就是用户报的那个 bug。
     *
     * 场景：户外人像 —— 画面里有人，背景有天空/山。
     * 旧行为：`AiVision` 因为「有人 + 有天空」判成风景 0.93，规则侧也偏风景，
     * 于是 `SceneClassifier` 返回 **风景** —— 用户举着人拍，App 却在教他拍风光。
     * 新行为：标签级人像（≥0.70）直接覆盖规则。
     */
    @Test
    fun outdoorPortraitBeatsLandscapeRules() {
        val result = SceneClassifier.classify(
            landscapeStats(),
            ai(AiScene.PORTRAIT, confidence = 0.76f)
        )
        assertEquals(
            SceneType.PORTRAIT,
            result.scene,
            "户外人像被规则判成了 ${result.scene}（来源 ${result.source}）—— 人像必须压过风景"
        )
    }

    /** 没有人、AI 也说是风景 → 就该是风景。别把修复做过头，风景判成人像同样是错的。 */
    @Test
    fun landscapeWithoutPeopleStaysLandscape() {
        val result = SceneClassifier.classify(
            landscapeStats(),
            ai(AiScene.LANDSCAPE, confidence = 0.93f)
        )
        assertEquals(SceneType.LANDSCAPE, result.scene)
    }

    /** 人脸够大是硬证据：哪怕规则偏风景，也必须是人像。 */
    @Test
    fun bigFaceBeatsEverything() {
        val result = SceneClassifier.classify(
            landscapeStats(),
            ai(AiScene.LANDSCAPE, confidence = 0.93f, faceCount = 1, faceArea = 0.05f)
        )
        assertEquals(SceneType.PORTRAIT, result.scene)
        assertEquals("AI·人脸", result.source)
    }

    /** AI 最弱那一档（0.30，UNKNOWN）不该左右判定 —— 此时应当完全听规则的。 */
    @Test
    fun weakAiDoesNotOverrideRules() {
        val result = SceneClassifier.classify(
            landscapeStats(),
            ai(AiScene.UNKNOWN, confidence = 0.30f)
        )
        assertEquals(SceneType.LANDSCAPE, result.scene)
    }

    /** 没有 AI 结果（首帧、ML Kit 还没回来）时，规则必须能独立工作。 */
    @Test
    fun nullAiFallsBackToRules() {
        val result = SceneClassifier.classify(landscapeStats(), null)
        assertEquals(SceneType.LANDSCAPE, result.scene)
    }

    /** 标签级人像的置信度被抬到 0.55 以上，界面才敢显示「人像 xx%」。 */
    @Test
    fun labelPortraitConfidenceIsUsable() {
        val result = SceneClassifier.classify(
            neutralStats(),
            ai(AiScene.PORTRAIT, confidence = 0.72f)
        )
        assertEquals(SceneType.PORTRAIT, result.scene)
        assertTrue(
            result.confidence >= 0.55f,
            "置信度 ${result.confidence} 太低，界面会显示成不确定"
        )
    }

    // ── 食物：必须落 INDOOR，不能落 GENERAL ────────────────────────────────────

    /**
     * ★ AI 认出「食物」→ 场景必须是 `INDOOR`。
     *
     * 为什么这条值得钉死：`SceneType` 里**没有** FOOD，`food_*` 那几条技法的
     * `trigger.scenes` 写的是 `INDOOR`，`PromptEngine.sceneCategories` 也只有 INDOOR
     * 那一支收 `TechCategory.FOOD`。落 GENERAL 的表现是「AI 明明看出是一盘菜，
     * 兜底池里一条美食技法都挑不出来」—— 拍菜时美食建议全丢，而且不报任何错。
     */
    @Test
    fun aiFoodMapsToIndoor() {
        val result = SceneClassifier.classify(
            neutralStats(),
            ai(AiScene.FOOD, confidence = 0.90f)
        )
        assertEquals(
            SceneType.INDOOR,
            result.scene,
            "AI 判成食物却落到 ${result.scene}（来源 ${result.source}）—— " +
                "GENERAL 的池子里没有美食技法，拍菜时一条都出不来"
        )
    }

    /**
     * 食物这条只改 FOOD 一个分支：宠物 / 花草没有对应池子（技法库里没有 PET/FLOWER 分类，
     * 也没有哪条技法声明自己拍宠物或花草），落 INDOOR 只会把它们顶到「室内暖光」上。
     */
    @Test
    fun aiPetAndFlowerStayGeneral() {
        val pet = SceneClassifier.classify(
            neutralStats(),
            ai(AiScene.PET, confidence = 0.88f)
        )
        assertEquals(SceneType.GENERAL, pet.scene, "宠物不该跟着食物一起改判成室内")
        assertEquals("AI·标签", pet.source)

        // FLOWER 在 AiVision 里是 0.80 那一档（低于 0.85 的「高置信」线），
        // 所以这里还依赖 neutralStats 让规则侧拿不准（conf < 0.60）才轮得到 AI 改判。
        val flower = SceneClassifier.classify(
            neutralStats(),
            ai(AiScene.FLOWER, confidence = 0.80f)
        )
        assertEquals(SceneType.GENERAL, flower.scene, "花草不该跟着食物一起改判成室内")
        assertEquals("AI·标签", flower.source, "没走到 AI 改判这条路，测的就不是映射表")
    }

    /** 人脸仍是最高优先级：拍菜时画面里有大脸，照样是人像（别让食物修复盖掉这条）。 */
    @Test
    fun faceStillBeatsFoodLabel() {
        val result = SceneClassifier.classify(
            neutralStats(),
            ai(AiScene.FOOD, confidence = 0.90f, faceCount = 1, faceArea = 0.05f)
        )
        assertEquals(SceneType.PORTRAIT, result.scene)
        assertEquals("AI·人脸", result.source)
    }

    /**
     * 室内暖光：亮部不溢出（p95 ≤ 0.90）、亮度居中偏暗、R 明显多于 B。
     *
     * 1.3.6 及以前 `FrameStats.colorCastIndex` 恒为 0 → 室内那两档暖色偏加分（+0.40 / +0.20）
     * 永远加不上，室内只有 0.30 分，反而输给风景的 0.60 ⇒ 暖光室内被教成拍风景。
     * 1.3.7 修好后室内 = 0.90 > 风景 0.60，必须判成 INDOOR。
     */
    private fun warmIndoorStats(meanR: Float = 0.44f, meanB: Float = 0.26f): FrameStats = FrameStats(
        histogram = FloatArray(256),
        meanLuma = 0.32f,
        p05 = 0.08f,
        p50 = 0.28f,
        p95 = 0.62f,
        highlightClip = 0.0f,
        shadowClip = 0.20f,
        meanR = meanR,
        meanG = 0.30f,
        meanB = meanB,
        saturation = 0.42f,
        centerLuma = 0.34f,
        edgeDensity = 0.18f,
        skinRatio = 0.02f,
        width = 640,
        height = 480
    )

    @Test
    fun warmCastReachesIndoorBoost() {
        val result = SceneClassifier.classify(warmIndoorStats())
        assertEquals(
            SceneType.INDOOR,
            result.scene,
            "暖光室内被判成 ${result.scene} —— 色偏加分没生效（colorCastIndex 又是 0？）"
        )
    }

    /** 同一构图换成偏冷色（R 少 B 多）：不该靠色偏硬加室内分，此消彼长下归风景。 */
    @Test
    fun coolCastDoesNotAddIndoorBoost() {
        val result = SceneClassifier.classify(warmIndoorStats(meanR = 0.26f, meanB = 0.44f))
        assertEquals(SceneType.LANDSCAPE, result.scene)
    }
}
