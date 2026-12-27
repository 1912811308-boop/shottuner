package com.shottuner.app.feature

import com.shottuner.app.device.Brand
import com.shottuner.app.device.DeviceProfile
import com.shottuner.app.device.LensInfo
import com.shottuner.app.device.VideoCaps
import com.shottuner.app.model.CameraCaps
import com.shottuner.app.model.FrameStats
import com.shottuner.app.model.SceneType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * `FeatureAdvisor` 的镜头口径回归测试。
 *
 * ## 为什么要有这个文件
 *
 * `FeatureAdvisor` 里第 6 / 第 7 段与 `capabilitySheet` 的「主摄 …」全部读
 * `profile.main` / `profile.equivFocalMm`，而这两个是**后摄主摄**的口径。
 * 前置时 `main` 仍然是后摄那一颗（Android 的 `DeviceProfile` 压根只装后摄），
 * 于是冒出两条不可能执行的建议：
 * 1. 「弱光别切 56mm 长焦」—— 前置根本没有长焦；
 * 2. 「拍人切到 46mm 左右」—— 前置的 2 倍是纯数码裁切，画质塌方。
 *
 * 这两条和 `app/camera/LensSignals.kt` 挡掉的 R05 / R08 是同一类错，
 * 所以口径也按 `main?.isBack == false` 一处判定。
 *
 * ## 为什么测 `commonTest`
 *
 * `FeatureAdvisor` 是纯函数（只吃 `DeviceProfile` + `FrameStats` + `SceneType`），
 * 不需要真机、不需要 android.*，两端同一份实现，就该在同一处钉死。
 */
class FeatureAdvisorTest {

    // ── 素材构造 ──────────────────────────────────────────────────────────────

    /**
     * 造一颗镜头。
     *
     * @param equivFocalMm 等效焦距（决定它会不会被当成「长焦」）
     * @param sensorWidthMm / sensorHeightMm 传感器物理尺寸 → `sensorArea`（决定进光量档位）
     * @param isBack 后置 true / 前置 false
     */
    private fun lens(
        equivFocalMm: Int,
        sensorWidthMm: Float,
        sensorHeightMm: Float,
        isBack: Boolean = true
    ): LensInfo = LensInfo(
        id = if (isBack) "back_$equivFocalMm" else "front_$equivFocalMm",
        equivFocalMm = equivFocalMm,
        // 物理焦距只用来填满构造参数：规则读的是等效焦距与传感器面积，不读这个值
        focalMm = equivFocalMm / 8f,
        aperture = 1.8f,
        sensorWidthMm = sensorWidthMm,
        sensorHeightMm = sensorHeightMm,
        pixelWidth = 4000,
        pixelHeight = 3000,
        hasOis = isBack,
        isBack = isBack
    )

    /**
     * 一台**后摄**档案：主摄 23mm（9.6×7.2mm 传感器），另有一颗 69mm 长焦
     * （4.0×3.0mm，面积只有主摄的 17%）—— 正好能命中「弱光别切长焦」那条。
     */
    private fun backProfile(): DeviceProfile {
        val main = lens(23, 9.6f, 7.2f)
        val tele = lens(69, 4.0f, 3.0f)
        return DeviceProfile(
            brand = Brand.XIAOMI,
            modelName = "小米 15 Pro",
            rawModel = "24101PN24C",
            osLabel = Brand.XIAOMI.osHint,
            androidRelease = "15",
            androidSdk = 35,
            lenses = listOf(main, tele),
            main = main,
            caps = CameraCaps.UNKNOWN,
            video = VideoCaps.UNKNOWN,
            hasFlash = true,
            isMultiCamera = true,
            supportsManualPhoto = true,
            supportsManualVideo = true
        )
    }

    /**
     * 一台**前置**档案：`main` 就是前置那一颗，`isBack = false`
     * —— 与 iOS `CameraSession.currentDeviceProfile()` 前置时的真实形状一致
     * （Android 的档案永远是后摄，判不出来，见 `FeatureAdvisor.isFront` 的注释）。
     *
     * 刻意用 24mm：它落在「拍人切到 XXmm」那条的 `18..28` 区间里，
     * 所以「前置不发这条」只能是 `front` 守卫挡的，不可能是焦距没命中。
     */
    private fun frontProfile(): DeviceProfile {
        val front = lens(24, 5.6f, 4.2f, isBack = false)
        return DeviceProfile(
            brand = Brand.XIAOMI,
            modelName = "小米 15 Pro",
            rawModel = "24101PN24C",
            osLabel = Brand.XIAOMI.osHint,
            androidRelease = "15",
            androidSdk = 35,
            // 前端 CameraSelector.DEFAULT_FRONT_CAMERA 只给一颗前置，档案里也就一颗
            lenses = listOf(front),
            main = front,
            caps = CameraCaps.UNKNOWN,
            video = VideoCaps.UNKNOWN,
            hasFlash = false,
            isMultiCamera = false,
            supportsManualPhoto = true,
            supportsManualVideo = true
        )
    }

    /**
     * 一帧画面。
     *
     * @param meanLuma < 0.26 时触发「弱光」那几条
     * @param skinRatio > 0.03 时触发「拍人切到 XXmm」
     * @param edgeDensity 默认给低值：避开第 5 段「人像模式」（要求 > 0.28）
     */
    private fun stats(
        meanLuma: Float,
        skinRatio: Float = 0f,
        edgeDensity: Float = 0.10f
    ): FrameStats = FrameStats(
        histogram = FloatArray(256),
        meanLuma = meanLuma,
        p05 = 0.20f,
        p50 = meanLuma,
        p95 = 0.55f,
        highlightClip = 0f,
        shadowClip = 0f,
        meanR = 0.5f,
        meanG = 0.5f,
        meanB = 0.5f,
        saturation = 0.30f,
        centerLuma = meanLuma,
        edgeDensity = edgeDensity,
        skinRatio = skinRatio,
        width = 640,
        height = 480
    )

    /** 建议标题里的「切…长焦」类话术（第 6 段）。 */
    private fun List<FeatureSuggestion>.teleWarnings(): List<String> =
        filter { it.title.contains("长焦") }.map { it.title }

    /** 建议标题里的「拍人切到 XXmm」类话术（第 7 段）。 */
    private fun List<FeatureSuggestion>.portraitFocalAdvice(): List<String> =
        filter { it.title.startsWith("拍人切到") }.map { it.title }

    // ── 后摄：这些建议必须还在（别为了修前置把后摄一起砍掉） ────────────────────

    /** 后摄 + 弱光：长焦进光量那条照旧要出。「已把前置修好、后摄不出声了」是最容易犯的回归。 */
    @Test
    fun backCameraInLowLightStillWarnsAboutTele() {
        val list = FeatureAdvisor.advise(
            backProfile(),
            stats(meanLuma = 0.15f),
            SceneType.NIGHT
        )
        assertEquals(
            listOf("弱光别切 69mm 长焦"),
            list.teleWarnings(),
            "后摄弱光下必须照旧劝退长焦，实际标题：${list.map { it.title }}"
        )
    }

    /** 后摄 + 有肤色：广角拍人那条照旧要出，且用的是主摄等效焦距 ×2。 */
    @Test
    fun backCameraWithSkinStillAdvisesPortraitFocal() {
        val list = FeatureAdvisor.advise(
            backProfile(),
            stats(meanLuma = 0.50f, skinRatio = 0.04f),
            SceneType.GENERAL
        )
        assertEquals(
            listOf("拍人切到 46mm 左右"),
            list.portraitFocalAdvice(),
            "后摄拍人必须照旧给焦段建议，实际标题：${list.map { it.title }}"
        )
    }

    // ── 前置：这两条都不能出 ──────────────────────────────────────────────────

    /** 前置 + 有肤色：不能出现「切到 …mm」——前置的 2 倍是数码裁切。 */
    @Test
    fun frontCameraWarnsNothingAboutSwitchingFocalLength() {
        val list = FeatureAdvisor.advise(
            frontProfile(),
            stats(meanLuma = 0.50f, skinRatio = 0.04f),
            SceneType.GENERAL
        )
        assertTrue(
            list.portraitFocalAdvice().isEmpty(),
            "前置还在劝「切到 …mm」：${list.portraitFocalAdvice()}"
        )
        // 第二条断言同时钉住「不是靠别的条件偶然不命中」：整份建议里不该有焦段话术
        assertFalse(
            list.any { it.title.contains("mm") },
            "前置建议里不该出现任何焦段切换话术，实际：${list.map { it.title }}"
        )
    }

    /** 前置 + 弱光：不能出现「别切 …mm 长焦」——前置只有一颗镜头。 */
    @Test
    fun frontCameraWarnsNothingAboutTeleInLowLight() {
        val list = FeatureAdvisor.advise(
            frontProfile(),
            stats(meanLuma = 0.15f),
            SceneType.NIGHT
        )
        assertTrue(
            list.teleWarnings().isEmpty(),
            "前置还在劝「别切长焦」：${list.teleWarnings()}"
        )
        // 弱光该说的那条（手持夜景）不因为修前置而丢
        assertTrue(
            list.any { it.title == "开手持夜景" },
            "弱光下的互补建议不该被一起砍掉，实际：${list.map { it.title }}"
        )
    }

    /** 前置 + 弱光 + 需要三脚架：那条「按快门别用手指戳」与镜头口径无关，必须保留。 */
    @Test
    fun frontCameraKeepsShutterAdvice() {
        val list = FeatureAdvisor.advise(
            frontProfile(),
            stats(meanLuma = 0.15f),
            SceneType.NIGHT,
            needsTripod = true
        )
        assertTrue(
            list.any { it.title == "按快门别用手指戳" },
            "needsTripod 那条与镜头无关，前置也该说，实际：${list.map { it.title }}"
        )
        assertTrue(list.teleWarnings().isEmpty())
    }

    // ── capabilitySheet：前置要换成「前置镜头 …」 ──────────────────────────────

    /** 前置的能力清单首条口径必须是「前置镜头 …」，不能还写「主摄 …」。 */
    @Test
    fun capabilitySheetUsesFrontWordingForFrontCamera() {
        val list = FeatureAdvisor.capabilitySheet(frontProfile())
        val first = list.first()
        assertTrue(
            first.title.startsWith("前置镜头 "),
            "前置的能力清单首条应当写「前置镜头 …」，实际是：${first.title}"
        )
        assertFalse(
            first.reason.contains("主摄"),
            "前置的正文里还留着后摄口径：${first.reason}"
        )
        // 前置只有一颗镜头，那条「后置 N 颗镜头」不该出现
        assertTrue(
            list.none { it.title.startsWith("后置") },
            "前置档案不该发「后置 N 颗镜头」，实际：${list.map { it.title }}"
        )
    }

    /** 后摄的能力清单口径逐字不变（回归守卫）。 */
    @Test
    fun capabilitySheetKeepsBackWordingForBackCamera() {
        val list = FeatureAdvisor.capabilitySheet(backProfile())
        val first = list.first()
        assertTrue(
            first.title.startsWith("主摄 "),
            "后摄的能力清单首条应当仍是「主摄 …」，实际是：${first.title}"
        )
        assertTrue(
            list.any { it.title.startsWith("后置 2 颗镜头") },
            "后摄的镜头列表不该因为前置改动而消失，实际：${list.map { it.title }}"
        )
    }

    // ── 显式 isFront 入参（Android 的唯一通路：档案永远描述后摄） ─────────────────

    /**
     * ★ Android 的档案判不出前置：`HardwareProbe` 只把 `isBack` 的镜头塞进 `lenses`，
     * `main` 也只在 `isBack` 分支里赋值 ⇒ `main.isBack` 恒 true。
     * 所以 Android 必须靠调用方传 `isFront = engine?.isFront == true`。
     *
     * 这条用**后摄形状**的档案 + `isFront = true` 来钉「参数与档案判据取『或』」：
     * 若谁把 `front` 改回只看档案，这两条立刻红。
     */
    @Test
    fun explicitFrontFlagSuppressesTeleAndFocalAdviceOnBackShapedProfile() {
        // 档案是后摄形状（main.isBack = true），但调用方说"现在是前置"
        val lowLight = FeatureAdvisor.advise(
            backProfile(),
            stats(meanLuma = 0.15f),
            SceneType.NIGHT,
            isFront = true
        )
        assertTrue(
            lowLight.teleWarnings().isEmpty(),
            "显式 isFront=true 时不该劝退长焦：${lowLight.teleWarnings()}"
        )

        val withSkin = FeatureAdvisor.advise(
            backProfile(),
            stats(meanLuma = 0.50f, skinRatio = 0.04f),
            SceneType.GENERAL,
            isFront = true
        )
        assertTrue(
            withSkin.portraitFocalAdvice().isEmpty(),
            "显式 isFront=true 时不该给「拍人切到 XXmm」：${withSkin.portraitFocalAdvice()}"
        )
        assertFalse(
            withSkin.any { it.title.contains("mm") },
            "显式 isFront=true 时不该出现任何焦段话术：${withSkin.map { it.title }}"
        )
    }

    /** `capabilitySheet(profile, isFront = true)` 走前置口径，且不发「后置 N 颗镜头」。 */
    @Test
    fun capabilitySheetHonoursExplicitFrontFlag() {
        // 后摄档案（2 颗镜头）+ 显式前置：文案必须是前置口径，镜头列表那条也不该出
        val list = FeatureAdvisor.capabilitySheet(backProfile(), isFront = true)
        val first = list.first()
        assertTrue(
            first.title.startsWith("前置镜头 "),
            "显式 isFront=true 时首条应写「前置镜头 …」，实际：${first.title}"
        )
        assertFalse(
            first.reason.contains("主摄"),
            "显式 isFront=true 时正文不该留后摄口径：${first.reason}"
        )
        assertTrue(
            list.none { it.title.startsWith("后置") },
            "显式 isFront=true 时不该发「后置 N 颗镜头」，实际：${list.map { it.title }}"
        )
    }

    /** 显式传 `isFront = false` 不该改变任何东西（默认值语义 = 不知道）。 */
    @Test
    fun explicitBackFlagKeepsBackAdvice() {
        val list = FeatureAdvisor.advise(
            backProfile(),
            stats(meanLuma = 0.15f),
            SceneType.NIGHT,
            isFront = false
        )
        assertEquals(listOf("弱光别切 69mm 长焦"), list.teleWarnings())
        assertTrue(
            FeatureAdvisor.capabilitySheet(backProfile(), isFront = false)
                .first().title.startsWith("主摄 "),
            "isFront=false 时口径必须还是「主摄 …」"
        )
    }

    /** 档案缺失（`main == null`，探测失败 / 尚未探测）时按后摄处理，与改动前一致。 */
    @Test
    fun unknownProfileIsTreatedAsBackCamera() {
        val unknown = DeviceProfile(
            brand = Brand.XIAOMI,
            modelName = "未知机型",
            rawModel = "",
            osLabel = Brand.XIAOMI.osHint,
            androidRelease = "?",
            androidSdk = 0,
            lenses = emptyList(),
            main = null,
            caps = CameraCaps.UNKNOWN,
            video = VideoCaps.UNKNOWN,
            hasFlash = false,
            isMultiCamera = false,
            supportsManualPhoto = false,
            supportsManualVideo = false
        )
        val sheet = FeatureAdvisor.capabilitySheet(unknown)
        assertTrue(
            sheet.first().title.startsWith("主摄 "),
            "档案缺失时口径不该突然变成「前置」，实际：${sheet.first().title}"
        )
        // 没有 main 也照样不该崩、不该发长焦劝退
        val list = FeatureAdvisor.advise(unknown, stats(meanLuma = 0.15f), SceneType.NIGHT)
        assertTrue(list.teleWarnings().isEmpty())
    }
}
