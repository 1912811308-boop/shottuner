package com.shottuner.app.knowledge

import com.shottuner.app.model.SceneType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * iOS 兜底提示（[TechniqueTipFallback]）的测试。
 *
 * ## 这份测试在守什么
 *
 * 1.3.4 把 Android 的 R10 兜底池改成「从技法库取 + 按 48 秒窗口滑窗」之后，15 条新技巧
 * 在 Android 上真的会被推出来；但 iOS 的提示只取 `ScoreBoard` 的分数建议，于是同一批
 * 技巧在 iOS 上只进了图鉴、取景时一句都不出现。[TechniqueTipFallback] 补的就是这一段。
 *
 * ## 两个周期别搞混（这轮改动的由来）
 *
 * - **池子滑窗 = 48 秒**（`PromptEngine.FALLBACK_ROTATE_MS` = 6 × 8 秒）：决定"这一批能选的是哪 6 条"；
 * - **池内轮播 = 8 秒**（`SchedulerConfig.GUIDE_INTERVAL_MS`）：决定"这一批里现在轮到第几条"，
 *   也就是 Android R10 的换句节拍。
 *
 * 早先的实现把下标也按 48 秒取（`nowMs / FALLBACK_ROTATE_MS`），于是同一句口诀要挂 48 秒
 * 才换 —— 用户练 8 秒就够了，剩下 40 秒是死时间，并且与 Android 的 8 秒节拍不一致。
 * 本文件里所有采样都按 **8 秒步**进行，钉住的就是这条节拍。
 *
 * 而这四件事都是"错了不会报错、只会表现成'提示有点怪'"的类型，必须逐条钉住：
 *
 * - **相位**：同一 8 秒步内不许换句（换了就是文字在抖），跨一步必须换（不换就是"又看不见了"）；
 * - **不出精选话术**：那几句是 Android 的保底句，iOS 已经有分数建议，不该退化成它们；
 * - **不出空卡片**：每个能选出来的 id 都得解析出文案；
 * - **空池返回 null**：没有候选就说没有，不许编一条、也不许抛异常。
 */
class TechniqueTipFallbackTest {

    /** 池内轮播的步长（毫秒）—— 与 Android R10 共用同一个常量，不另立数。 */
    private val step = SchedulerConfig.GUIDE_INTERVAL_MS

    /** 池子滑窗的长度（毫秒）—— 只影响"这一批是哪 6 条"，与本文件的节拍断言无关。 */
    private val cycle = PromptEngine.FALLBACK_ROTATE_MS

    /** 一个滑窗周期里有几个 8 秒步（48 秒 = 6 拍）。 */
    private val stepsPerCycle = (cycle / step).toInt()

    /**
     * 精选话术的 id —— **故意写字面量**，不跟着 `PromptEngine` 的 private 常量走。
     *
     * 理由与 `PromptEngineTest.fallbackPoolIsBounded` 一致：常量被改名 / 被换内容而行为
     * 没变时，这里应当红，逼人回来看一眼"iOS 的兜底是不是也一起变了"。
     */
    private val curatedIds: Set<String> = setOf(
        "light_white_add_black_minus",
        "basic_protect_highlights",
        "night_handheld_static",
        "portrait_backlit_face_first",
        "portrait_eyes_thirds",
        "portrait_headroom",
        "landscape_horizon_level"
    )

    /** 第 [index] 个 8 秒步的起点时刻。 */
    private fun stepStart(index: Long): Long = index * step

    /** 第 [index] 个 48 秒滑窗周期的起点时刻。 */
    private fun cycleStart(index: Long): Long = index * cycle

    /**
     * iOS 兜底在 [nowMs] 这一刻的可选池 —— 就是 `PromptEngine` 的兜底池剔掉精选话术。
     *
     * ★ 这里的"剔掉"是**独立算一遍**（按上面那组字面量），不复用实现里的
     *   `isCuratedFallbackText`：若实现里的过滤条件写错（例如漏剔、或剔错了一批），
     *   测试照抄实现就永远发现不了。只有 id → 精选集合这条对应关系单独用一条断言对齐
     *   （见 [pickNeverReturnsCuratedIds] 的后半段）。
     */
    private fun pickablePoolAt(scene: SceneType, nowMs: Long): List<String> =
        PromptEngine.fallbackPool(scene, nowMs).filterNot { it in curatedIds }

    /**
     * 一个 8 秒步内的采样点（含首尾）。
     *
     * 步长 8000ms 除以 100 → 每 80ms 一个点，共 100+ 个点；取景浮层是每秒重算一次，
     * 这里比真实调用密度高出十几倍，是为了让"步内抖动"这种错法绝无可能蒙混过关。
     */
    private fun offsetsInStep(): List<Long> = buildList {
        add(0L)
        var t = 0L
        while (t < step) {
            add(t)
            t += step / 100L
        }
        add(step - 1L)
    }

    /**
     * ① 同一 8 秒步内连续 100 次调用必须是同一条。
     *
     * 取景浮层每秒重算一次；若按 `nowMs` 本身取下标，同一秒内就会换句，用户看到的是
     * 文字每秒抖一下 —— 那比没有提示更糟。相位只能跟 8 秒步走。
     *
     * 步永远不会横跨滑窗边界（48 秒 = 6 个整步），所以"步内"也必然"同池"，断言不掺别的影响。
     */
    @Test
    fun pickIsStableWithinOneStep() {
        var checked = 0
        for (scene in SceneType.values()) {
            for (stepIndex in 0L until 40L) {
                val base = stepStart(stepIndex)
                val first = TechniqueTipFallback.pick(scene, base)
                for (offset in offsetsInStep()) {
                    assertEquals(
                        first,
                        TechniqueTipFallback.pick(scene, base + offset),
                        "$scene 第 $stepIndex 步内偏移 ${offset}ms 时换了句 —— 同一 8 秒步内必须恒定"
                    )
                    checked++
                }
            }
        }
        assertTrue(checked > 500, "只检查了 $checked 次采样，覆盖不足，断言形同虚设")
    }

    /**
     * ② 每 8 秒换一句（这轮改动的**核心断言**）：相邻两步必须不同，且一个 48 秒周期内的
     * 6 拍要把整池走遍。
     *
     * 「相邻两步不同」守的是**节拍**在走（这是 Android R10 的 8 秒口径）；
     * 「6 拍走遍整池」守的是**轮换不重样**：池子（剔掉精选后）最多 6 条，6 拍正好一轮，
     * 于是"Android 能推出来的每条，iOS 在一个周期内必然都说一遍"——
     * 比"多跑几十个周期总能轮到"强得多，也更接近用户真实感受。
     *
     * 只断言前者的话，一条 2 条的池子（未来某天可能出现）也能通过，但那代表不了
     * "整池可达"；只断言后者的话，把下标写成常量（每 6 拍才轮一圈）也能通过，
     * 那正是这轮要修掉的旧 bug。两条一起才有意义。
     */
    @Test
    fun pickRotatesEveryStep() {
        // (a) 相邻两步不同 —— 只在**同一个滑窗周期内**比较：跨周期时池子整体滑了一格，
        //     前后两句来自不同的池子，它们的异同是池子内容决定的，不是节拍决定的。
        //     （周期内 5 对相邻步已覆盖整个周期的节拍，剩下的就是滑窗本身的旋进，
        //      由 (c) 那条"轮出第一批之外"兜住。）
        var rotatingScenes = 0
        for (scene in SceneType.values()) {
            var sceneRotates = false
            for (c in 0L until 40L) {
                val base = c * stepsPerCycle
                if (pickablePoolAt(scene, cycleStart(c)).size < 2) continue
                sceneRotates = true
                for (j in 0 until stepsPerCycle - 1) {
                    assertNotEquals(
                        TechniqueTipFallback.pick(scene, stepStart(base + j)),
                        TechniqueTipFallback.pick(scene, stepStart(base + j + 1)),
                        "$scene 第 $c 个周期内第 $j / ${j + 1} 步给了同一条 —— 8 秒节拍没在走"
                    )
                }
            }
            if (sceneRotates) rotatingScenes++
        }
        assertTrue(rotatingScenes >= 5, "只有 $rotatingScenes 个场景参与轮换断言，覆盖不足")

        // (b) 一个周期内的 6 拍 == 整池（池子是 curated + 至多 6 条库内候选，剔掉 curated 后 ≤ 6）
        for (scene in SceneType.values()) {
            for (c in 0L until 40L) {
                val poolAt = pickablePoolAt(scene, cycleStart(c))
                assertTrue(
                    poolAt.size <= stepsPerCycle,
                    "$scene 第 $c 个周期的可选池有 ${poolAt.size} 条，超过一个周期能轮到的拍数 —— 那样末尾几条用户永远等不到"
                )
                val picked = (0 until stepsPerCycle)
                    .mapNotNull { TechniqueTipFallback.pick(scene, stepStart(c * stepsPerCycle + it)) }
                    .toSet()
                assertEquals(
                    poolAt.toSet(),
                    picked,
                    "$scene 第 $c 个周期内 $stepsPerCycle 拍没有走遍整池：应=$poolAt 实=$picked"
                )
            }
        }

        // (c) 库内候选超过一个窗口（6 条）的场景：跑 60 个周期后必须轮出第一批周期之外的条目。
        //     名单来自 `PromptEngineTest.fallbackPoolRotatesAcrossCycles` 的同一组判断
        //     （ACTION 3 条 / GENERAL 6 条装得下一个窗口，池子本身不滑窗）。
        val wideScenes = listOf(
            SceneType.NIGHT, SceneType.BACKLIT, SceneType.PORTRAIT,
            SceneType.LANDSCAPE, SceneType.INDOOR
        )
        for (scene in wideScenes) {
            val firstCyclePool = pickablePoolAt(scene, cycleStart(0L)).toSet()
            val seen = (0L until 60L * stepsPerCycle)
                .mapNotNull { TechniqueTipFallback.pick(scene, stepStart(it)) }
                .toSet()
            val outside = seen - firstCyclePool
            assertTrue(
                outside.isNotEmpty(),
                "$scene 60 个周期里一次都没轮到第一批周期之外的技法，seen=$seen first=$firstCyclePool"
            )
        }
    }

    /**
     * ③ 精选话术永不被 iOS 兜底选中。
     *
     * 那几句（`白加黑减` / `先保高光` …）是 Android R10 在"连库内候选都没轮到"时的保底
     * 话术。iOS 的 `ScoreBoard` 已经在给分数相关的建议，兜底再退化成同样几句泛泛口诀，
     * 等于把这次补丁的意义抹掉。
     *
     * 顺带断言测试里的字面量集合与引擎的精选表**完全一致**（双向）：哪边改了而另一边
     * 没跟上，这里立刻红 —— 否则"剔掉精选"可能悄悄变成"剔掉了一批凑巧不在表里的 id"。
     */
    @Test
    fun pickNeverReturnsCuratedIds() {
        var picked = 0
        for (scene in SceneType.values()) {
            for (n in 0L until 60L * stepsPerCycle) {
                val id = TechniqueTipFallback.pick(scene, stepStart(n)) ?: continue
                picked++
                assertTrue(
                    id !in curatedIds,
                    "$scene 第 $n 步的 iOS 兜底选中了精选话术 $id —— 那是 Android 的保底句，不该在这里出现"
                )
            }
        }
        assertTrue(picked > 100, "只取到 $picked 条，覆盖不足")

        // 字面量集合 == 引擎的精选表（双向）。按步扫，把滑窗的每一种错位都覆盖到。
        for (scene in SceneType.values()) {
            for (n in 0L until 20L * stepsPerCycle) {
                for (id in PromptEngine.fallbackPool(scene, stepStart(n))) {
                    assertEquals(
                        id in curatedIds,
                        PromptEngine.isCuratedFallbackText(id),
                        "$scene 第 $n 步的池子条目 $id 在测试字面量集合与引擎精选表里判定不一致"
                    )
                }
            }
        }
    }

    /**
     * ④ 池子里没有可选条目时返回 null，而不是抛异常 / 编一条出来。
     *
     * 「没有候选」在 iOS 侧的正确表现是 `tipText` 留空、浮层不画提示卡 ——
     * 与 Android 的 R10「解析不出文案就这一拍不出牌」同一个口径。
     *
     * 断言做成**双向**（`pick == null` ⟺ 该步的可选池为空），并额外扫三个极端时刻：
     * 负数 / `Long.MIN_VALUE` 是 `mod` 的经典越界来源（写成 `%` 就会拿到负下标）。
     */
    @Test
    fun pickReturnsNullForEmptyPool() {
        val extremeTimes = listOf(
            Long.MIN_VALUE,
            -step,
            -1L,
            -PromptEngine.FALLBACK_ROTATE_MS,
            0L,
            cycleStart(7L) + cycle / 2L,
            Long.MAX_VALUE
        )

        var checked = 0
        for (scene in SceneType.values()) {
            // 先扫连续 60 步（真机上的常态），再补极端时刻。
            for (n in 0L until 60L) {
                val now = stepStart(n)
                val pool = pickablePoolAt(scene, now)
                val picked = TechniqueTipFallback.pick(scene, now)
                if (pool.isEmpty()) {
                    assertEquals(null, picked, "$scene 在 now=$now 没有可选条目，应当返回 null")
                } else {
                    assertNotNull(picked, "$scene 在 now=$now 有 ${pool.size} 条可选，却返回了 null")
                    assertTrue(picked in pool, "$scene 在 now=$now 选出的 $picked 不在这一拍的池子里：$pool")
                }
                checked++
            }
            for (now in extremeTimes) {
                val pool = pickablePoolAt(scene, now)
                val picked = TechniqueTipFallback.pick(scene, now)
                if (pool.isEmpty()) {
                    assertEquals(null, picked, "$scene 在 now=$now 没有可选条目，应当返回 null")
                } else {
                    assertNotNull(picked, "$scene 在 now=$now 有 ${pool.size} 条可选，却返回了 null")
                    assertTrue(
                        picked in pool,
                        "$scene 在 now=$now 选出的 $picked 不在这一拍的池子里：$pool"
                    )
                }
                checked++
            }
        }
        assertTrue(checked >= 400, "只检查了 $checked 组，覆盖不足")
    }

    /**
     * ⑥ 这次补丁的**验收口径**：批次 C 那 15 条必须真的能被 iOS 的兜底选中。
     *
     * 前五条守的是"机制正确"（相位 / 不退化 / 不出空卡片），这一条守的是**用户能看见**：
     * 15 条新技巧在 iOS 上本来就只进了图鉴、取景时一句都不出现，这次补丁的全部意义
     * 就是让它们出现。所以直接在"iOS 侧真正会显示的 id"这个口径上断言，
     * 而不是断言"它们进了池子"—— 进了池子但轮不到，对用户和不存在没有区别。
     *
     * 采样按 8 秒步、横跨 120 个滑窗周期（720 拍），把"哪一种池子错位 + 池内哪个下标"
     * 的组合都覆盖到 —— 8 秒步之后可达性只会更好（一个周期内 6 拍走遍整池），
     * 这条断言因此更硬，不是更松。
     *
     * 名单与 `PromptEngineTest.batchCIds` 一致（那是 Android 侧的可达性证明）。
     */
    @Test
    fun batchCEntriesAreReachableThroughTheIosFallback() {
        val batchC = listOf(
            "portrait_elbow_angle", "portrait_look_off_lens", "portrait_no_three_count",
            "night_tap_to_focus", "night_lock_exposure",
            "food_wipe_plate_edge", "food_show_the_cut",
            "landscape_vertical_for_tall", "landscape_human_scale",
            "indoor_kill_ceiling_light", "indoor_corner_ultrawide",
            "pitfall_check_edges", "pitfall_finger_on_lens",
            "params_portrait_mode_distance", "params_hdr_for_big_contrast"
        )

        val picked = HashSet<String>()
        for (scene in SceneType.values()) {
            for (n in 0L until 120L * stepsPerCycle) {
                TechniqueTipFallback.pick(scene, stepStart(n))?.let { picked.add(it) }
            }
        }

        val never = batchC.filter { it !in picked }
        assertTrue(
            never.isEmpty(),
            "这 ${never.size} 条批次 C 在 120 个周期（720 拍）里一次都没被 iOS 兜底选中：$never\n" +
                "（iOS 侧实际选到过 ${picked.size} 条）"
        )
    }

    /**
     * ⑤ 每一个可能被选出来的 id 都要解析出文案。
     *
     * 解析失败的表现是 `tipText` 为空、提示卡整块不画 —— 用户那一拍就白等了 8 秒，
     * 而日志里什么都没有。所以这里不只遍历 `pick` 的实际结果，连**整池**一起查：
     * 只要某一拍的池子里存在一条解析不出文案的候选，这条就红，不必等它真的被选中
     * （8 秒步之后整池在一个周期内都会被选中，只是没必要等到那一拍才发现）。
     */
    @Test
    fun textResolvesForEveryPickable() {
        var resolved = 0
        val broken = ArrayList<String>()
        for (scene in SceneType.values()) {
            for (c in 0L until 41L) {
                for (j in 0 until stepsPerCycle) {
                    val now = stepStart(c * stepsPerCycle + j)
                    for (id in pickablePoolAt(scene, now)) {
                        if (TechniqueTipFallback.text(id).isEmpty()) {
                            broken.add("$scene/周期$c/第${j}拍/$id")
                        }
                        resolved++
                    }
                    val picked = TechniqueTipFallback.pick(scene, now)
                    if (picked != null) {
                        assertTrue(
                            TechniqueTipFallback.text(picked).isNotEmpty(),
                            "$scene 第 $c 个周期第 $j 拍选出了 $picked，但解析不出文案（会推出空卡片）"
                        )
                    }
                }
            }
        }
        assertTrue(resolved > 200, "只解析了 $resolved 条，覆盖不足")
        assertTrue(broken.isEmpty(), "这些候选解析不出文案：$broken")
    }
}
