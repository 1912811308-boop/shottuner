package com.shottuner.app.knowledge

import com.shottuner.app.model.SceneType

/**
 * iOS 侧的**兜底提示**：`ScoreBoard` 没有建议时，从技法库按场景轮换拿一条。
 *
 * ## 为什么需要它（1.3.4 遗留的最后一公里）
 *
 * Android 的提示链路是「`PromptEngine` 11 条规则 + R10 兜底轮播」，1.3.4 已经把 R10
 * 的池子改成「精选两条 + 技法库同场景候选，按 48 秒窗口轮换」，于是 15 条新技巧
 * 在 Android 上真的会被推出来。
 *
 * iOS 走的是另一条路：`IosBridge.analyzeFrame` 只取
 * `scoreResult.recommendations.firstOrNull()` —— 那是 `ScoreBoard` **按分数维度**
 * 给的建议。它的覆盖面等于「四个维度里哪些没拿满」，画面没毛病时一条都没有。
 * 结果：15 条新技巧上了 iOS 的图鉴（98 条），但取景时一句都不会出现。
 *
 * 这个对象补的就是那一段：**`ScoreBoard` 没话说时，从同一个技法池里轮一条**。
 *
 * ## 四条铁律（改这里的代码之前先读）
 *
 * 1. **池子只有一份**：直接用 [PromptEngine.fallbackPool]，绝不另写一套。
 *    两套池子必然分叉 —— 分叉的表现是「Android 教 A、iOS 教 B」，而两边都"看起来正常"，
 *    没人会发现。池子的滑窗步进（[PromptEngine.FALLBACK_ROTATE_MS]）也同理，共用同一个常量。
 * 2. **精选话术不上 iOS**：池子的前两位是 R10 的「保底话术」（`白加黑减` / `先保高光` 那几句），
 *    它们是 Android 在"连一条库内候选都没轮到"时垫底用的。iOS 已经有 `ScoreBoard`
 *    的分数建议，不该退化成那几句泛泛的口诀，所以取之前把整张精选表剔掉。
 * 3. **轮播节拍要与 Android 一致（8 秒 = [SchedulerConfig.GUIDE_INTERVAL_MS]）**：
 *    Android 的 R10 用 `(now / GUIDE_INTERVAL_MS) mod pool.size` 取下标，也就是
 *    **每 8 秒换一句**；池子本身则按 48 秒（[PromptEngine.FALLBACK_ROTATE_MS] =
 *    6 × 8 秒）整体滑一格。两边是**两个不同周期的旋钮**，不能混用：
 *    - 池子滑窗 = 48 秒：决定"这一批能选的是哪 6 条"；
 *    - 池内轮播 = 8 秒：决定"这一批里现在轮到第几条"。
 *    早先这里错把下标也按 48 秒走（`now / FALLBACK_ROTATE_MS`），结果 iOS 同一句口诀
 *    要挂 48 秒才换 —— 用户跟着练一句口诀 8 秒就够了，剩下 40 秒是死时间；
 *    而 Android 那边 8 秒已经换下一句，两端体验不一致，截图对比也解释不清。
 *    所以**下标用 [SchedulerConfig.GUIDE_INTERVAL_MS]，池子窗口仍用
 *    [PromptEngine.FALLBACK_ROTATE_MS]**，各用各的常量，绝不互相顶替。
 * 4. **相位要稳**：同一个 8 秒步内多次调用必须返回**同一条**。
 *    取景浮层每秒重算一次，若每 tick 换一句，用户看到的是文字在抖 —— 那比没有提示更糟。
 *    所以索引按 `nowMs / GUIDE_INTERVAL_MS`（步序号）取，而不是按 `nowMs` 本身取。
 *
 * ## 纯函数
 *
 * 不 import 任何平台 API、不读时钟：`nowMs` 由调用方注入，同输入必得同输出。
 * 这样 `commonTest` 能逐条钉住轮换行为，两端也跑同一份实现。
 */
object TechniqueTipFallback {

    /**
     * 取这一拍该显示的技法 id。
     *
     * 命中规则（全部是确定性的，没有随机、没有哈希序）：
     * 1. `pool = PromptEngine.fallbackPool(scene, nowMs)` —— 与 Android R10 同一个池子
     *    （内部按 [PromptEngine.FALLBACK_ROTATE_MS] = 48 秒滑窗）；
     * 2. 剔掉精选话术（[PromptEngine.isCuratedFallbackText]），只留技法库条目；
     * 3. 下标 = `(nowMs / GUIDE_INTERVAL_MS) mod pool.size` —— **步序号**对池长取模，
     *    步长 8 秒，与 Android R10 同拍。
     *
     * 第 3 步的两个性质正是这个函数存在的理由：
     * - **同一步内恒定**：`nowMs / GUIDE_INTERVAL_MS` 在 8 秒步内是常数，100 次调用同一个 id；
     * - **跨步必换**：步序号 +1 ⇒ 下标 +1 ⇒ 换到下一条（池子 ≥ 2 条时必然不同）。
     *
     * 注意这里与 Android R10 的**唯一**差别是第 2 步的过滤（理由见类注释第 2 条）；
     * 池子、步长、取模方式三者与 R10 逐字一致，谁改了另一边必须跟着改。
     *
     * @param scene 当前场景（与 Android 同源的 [SceneType]，见 `SceneClassifier`）
     * @param nowMs 当前时刻（毫秒，单调时钟即可；负数也安全，[Long.mod] 是 floorMod）
     * @return 命中的技法 id；池子里一条技法都没有（只有精选话术）时返回 null，
     *   **调用方保持空串**，绝不编一条出来
     */
    fun pick(scene: SceneType, nowMs: Long): String? {
        val pool = PromptEngine.fallbackPool(scene, nowMs)
            .filterNot { PromptEngine.isCuratedFallbackText(it) }
        if (pool.isEmpty()) return null

        // 步长用 GUIDE_INTERVAL_MS（8 秒），不是 FALLBACK_ROTATE_MS（48 秒）：
        // 前者是 Android R10 的轮播节拍，后者只是池子滑窗周期（见类注释第 3 条）。
        val stepIndex = nowMs / SchedulerConfig.GUIDE_INTERVAL_MS
        // Long.mod 是 floorMod：nowMs 为负时下标仍然落在 0 until size，不会抛越界。
        return pool[stepIndex.mod(pool.size.toLong()).toInt()]
    }

    /**
     * 技法 id → 卡片主文案（该条技法自己的 `oneLiner` 口诀）。
     *
     * 复用 [PromptEngine.fallbackText]，**不在这里再写一份 id → 文案的映射**：
     * 那份映射已经包含「精选表优先、其次技法库 `oneLiner`」的取舍，重复实现必然漂移。
     *
     * @param id [pick] 返回的技法 id
     * @return 口诀文案；解析不出来时返回空串，调用方**必须保持空卡片**
     *   （宁可不说话，也不推一张没有动作的空卡片）
     */
    fun text(id: String): String = PromptEngine.fallbackText(id)
}
