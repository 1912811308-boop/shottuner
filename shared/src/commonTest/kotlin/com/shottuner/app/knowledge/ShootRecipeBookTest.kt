package com.shottuner.app.knowledge

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 题材方案库的结构与口径测试。
 *
 * 只钉「不会悄悄坏掉」的事实：条目数、分组对称、id 唯一、字段非空、步骤/废片条数在范围内、
 * 详情文本四段齐全。**不钉具体文案** —— 改一句建议不需要改测试。
 */
class ShootRecipeBookTest {

    private val recipes = ShootRecipeBook.all

    @Test
    fun hasTwelveRecipesFourGroupsOfThree() {
        assertEquals(12, recipes.size, "题材方案库应为 12 条（4 组 × 3）")
        val grouped = ShootRecipeBook.grouped()
        assertEquals(RecipeGroup.values().toList(), grouped.map { it.first }, "分组顺序应等于枚举声明顺序")
        for ((group, list) in grouped) {
            assertEquals(3, list.size, "${group.label} 应有 3 条题材")
            assertTrue(list.all { it.group == group }, "${group.label} 里混入了别的组")
        }
        assertEquals(recipes, grouped.flatMap { it.second }, "grouped() 展平后应与 all 完全一致")
    }

    @Test
    fun idsAreUniqueAndStable() {
        val ids = recipes.map { it.id }
        assertEquals(ids.size, ids.toSet().size, "题材 id 不能重复")
        assertTrue(ids.all { it.startsWith("recipe_") }, "id 统一 recipe_ 前缀")
        val expected = setOf(
            "recipe_fireworks", "recipe_moon", "recipe_milkyway",
            "recipe_cascade", "recipe_rain", "recipe_snow",
            "recipe_lighttrails", "recipe_stage", "recipe_lantern",
            "recipe_pet", "recipe_kids", "recipe_food"
        )
        assertEquals(expected, ids.toSet(), "12 个题材 id 集合不应变化（改名等于迁移）")
        assertEquals(recipes.size, recipes.map { it.title }.toSet().size, "题材标题不能重复")
    }

    @Test
    fun everyRecipeIsComplete() {
        for (r in recipes) {
            val where = "${r.id}（${r.title}）"
            assertTrue(r.oneLiner.isNotBlank(), "$where oneLiner 为空")
            assertTrue(r.bestTime.isNotBlank(), "$where bestTime 为空")
            assertTrue(r.gear.isNotBlank(), "$where gear 为空")
            assertTrue(r.iso.isNotBlank(), "$where iso 为空")
            assertTrue(r.shutter.isNotBlank(), "$where shutter 为空")
            assertTrue(r.kelvin.isNotBlank(), "$where kelvin 为空")
            assertTrue(r.focus.isNotBlank(), "$where focus 为空")
            assertTrue(r.why.isNotBlank(), "$where why 为空")
            assertTrue(r.noProFallback.isNotBlank(), "$where 缺少「没有专业模式时」的替代做法")
            assertTrue(r.steps.size in 3..5, "$where 步骤应为 3–5 步，实际 ${r.steps.size}")
            assertTrue(r.steps.none { it.isBlank() }, "$where 有空步骤")
            assertTrue(r.mistakes.size >= 2, "$where 常见废片原因至少 2 条，实际 ${r.mistakes.size}")
            assertTrue(r.mistakes.none { it.isBlank() }, "$where 有空废片原因")
        }
    }

    @Test
    fun parameterHintsStayInExpectedShape() {
        for (r in recipes) {
            val where = "${r.id}（${r.title}）"
            assertTrue(Regex(".*\\d.*").matches(r.iso), "$where ISO 应含数字：${r.iso}")
            assertTrue(r.shutter.contains("秒"), "$where 快门应写明秒数：${r.shutter}")
            assertTrue(Regex(".*\\d{4}K.*").matches(r.kelvin), "$where 色温应写成 NNNNK 形式：${r.kelvin}")
            val p = r.paramLine
            assertTrue(p.contains("ISO ${r.iso}"), "$where paramLine 缺 ISO")
            assertTrue(p.contains("快门 ${r.shutter}"), "$where paramLine 缺快门")
            assertTrue(p.contains("色温 ${r.kelvin}"), "$where paramLine 缺色温")
            assertTrue(p.contains("对焦 ${r.focus}"), "$where paramLine 缺对焦")
        }
    }

    @Test
    fun detailTextContainsAllSections() {
        for (r in recipes) {
            val text = ShootRecipeBook.detailText(r)
            val where = "${r.id}"
            assertTrue(text.contains("【时机】${r.bestTime}"), "$where 缺【时机】")
            assertTrue(text.contains("【机位与器材】${r.gear}"), "$where 缺【机位与器材】")
            assertTrue(text.contains("【起手参数】${r.paramLine}"), "$where 缺【起手参数】")
            assertTrue(text.contains("【怎么做】"), "$where 缺【怎么做】")
            for ((i, step) in r.steps.withIndex()) {
                assertTrue(text.contains("${i + 1}. $step"), "$where 缺第 ${i + 1} 步")
            }
            assertTrue(text.contains("【为什么】${r.why}"), "$where 缺【为什么】")
            assertTrue(text.contains("【常见废片】"), "$where 缺【常见废片】")
            for (m in r.mistakes) {
                assertTrue(text.contains("· $m"), "$where 缺废片条目：$m")
            }
            assertTrue(text.contains("【没有专业模式时】${r.noProFallback}"), "$where 缺替代做法")
        }
    }

    @Test
    fun lookupById() {
        val moon = ShootRecipeBook.byId("recipe_moon")
        assertNotNull(moon)
        assertEquals("月亮", moon.title)
        assertEquals(RecipeGroup.NIGHT_SKY, moon.group)
        assertNull(ShootRecipeBook.byId("recipe_does_not_exist"))
    }
}
