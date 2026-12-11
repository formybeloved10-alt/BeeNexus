package com.beenexus

import com.beenexus.core.models.ActiveBoost
import com.beenexus.core.models.HiveBee
import com.beenexus.core.models.HiveSpec
import com.beenexus.core.models.ModuleId
import com.beenexus.core.models.PollenColor
import com.beenexus.core.models.Quest
import com.beenexus.features.smartfarm.domain.BossReady
import com.beenexus.features.smartfarm.domain.FarmContext
import com.beenexus.features.smartfarm.domain.PriorityInput
import com.beenexus.features.smartfarm.domain.SmartFarmEngine
import com.beenexus.features.smartfarm.domain.SmartPriorityEngine
import com.beenexus.features.smartfarm.domain.TaskKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SmartFarmEngineTest {

    private val engine = SmartFarmEngine()
    private val now = 1_000_000_000L

    private fun hiveOf(n: Int, typeId: String, level: Int = 10) =
        (1..n).map { HiveBee(id = it.toLong(), slot = it, typeId = typeId, level = level) }

    private fun ctx(hive: List<HiveBee>, spec: HiveSpec? = null, quests: List<Quest> = emptyList(),
                    boosts: List<ActiveBoost> = emptyList(), unavailable: Set<String> = emptySet()) =
        FarmContext(hive, spec, quests, boosts, unavailable, now)

    @Test
    fun fieldsLockedByBeeCount() {
        val recs = engine.recommend(ctx(hiveOf(4, "cool")))
        val spider = recs.first { it.field.id == "spider" }
        assertTrue(spider.locked)
        assertTrue(spider.lockReason!!.contains("5"))
        assertFalse(recs.first { it.field.id == "blue_flower" }.locked)
    }

    @Test
    fun blueHiveGetsBlueField() {
        val recs = engine.recommend(ctx(hiveOf(16, "cool", 12), HiveSpec.BLUE))
        assertEquals(PollenColor.BLUE, recs.first().field.dominantColor)
    }

    @Test
    fun redHiveGetsRedField() {
        val recs = engine.recommend(ctx(hiveOf(16, "rad", 12), HiveSpec.RED))
        assertEquals(PollenColor.RED, recs.first().field.dominantColor)
    }

    @Test
    fun lockedFieldsAreSortedLast() {
        val recs = engine.recommend(ctx(hiveOf(6, "cool")))
        val firstLocked = recs.indexOfFirst { it.locked }
        assertTrue(recs.drop(firstLocked).all { it.locked })
    }

    @Test
    fun unavailableFieldIsExcluded() {
        val recs = engine.recommend(ctx(hiveOf(16, "cool", 12), HiveSpec.BLUE, unavailable = setOf("pine_tree")))
        val pine = recs.first { it.field.id == "pine_tree" }
        assertTrue(pine.locked)
    }

    @Test
    fun fieldBoostRaisesScore() {
        val hive = hiveOf(10, "basic", 5)
        val base = engine.recommend(ctx(hive)).first { it.field.id == "dandelion" }.score
        val boost = ActiveBoost(itemId = "field_booster", startedAt = now - 60_000, durationMs = 15 * 60_000, fieldId = "dandelion")
        val boosted = engine.recommend(ctx(hive, boosts = listOf(boost))).first { it.field.id == "dandelion" }
        assertTrue(boosted.score > base)
        assertTrue(boosted.reasons.any { it.contains("Field Booster") })
    }

    @Test
    fun expiredBoostIgnored() {
        val hive = hiveOf(10, "basic", 5)
        val base = engine.recommend(ctx(hive)).first { it.field.id == "dandelion" }.score
        val expired = ActiveBoost(itemId = "field_booster", startedAt = now - 60 * 60_000, durationMs = 15 * 60_000, fieldId = "dandelion")
        val after = engine.recommend(ctx(hive, boosts = listOf(expired))).first { it.field.id == "dandelion" }.score
        assertEquals(base, after, 1e-9)
    }

    @Test
    fun questForFieldRaisesScore() {
        val hive = hiveOf(10, "basic", 5)
        val base = engine.recommend(ctx(hive)).first { it.field.id == "mushroom" }.score
        val q = Quest(title = "Mushroom", fieldId = "mushroom", target = 100, priority = 3)
        val withQuest = engine.recommend(ctx(hive, quests = listOf(q))).first { it.field.id == "mushroom" }
        assertTrue(withQuest.score > base)
        assertTrue(withQuest.reasons.any { it.contains("Mushroom") })
    }

    @Test
    fun everyOpenRecommendationHasExplanation() {
        engine.recommend(ctx(hiveOf(20, "bumble", 10), HiveSpec.BLUE))
            .filter { !it.locked }
            .forEach { assertTrue(it.reasons.isNotEmpty()) }
    }

    @Test
    fun topEfficiencyIs100() {
        val recs = engine.recommend(ctx(hiveOf(12, "rad", 8)))
        assertEquals(100, recs.first().efficiencyPercent)
    }

    @Test
    fun lowLevelPenalisesHighTierFields() {
        val low = engine.recommend(ctx(hiveOf(36, "basic", 1))).first { it.field.id == "coconut" }
        assertTrue(low.reasons.any { it.contains("ниже рекомендуемого") })
    }

    // --- SMART PRIORITY ---

    private val priority = SmartPriorityEngine()
    private val allModules = ModuleId.entries.toSet()

    private fun pInput(
        bag: Double? = 0.3, boosts: List<ActiveBoost> = emptyList(), quests: List<Quest> = emptyList(),
        bosses: List<BossReady> = emptyList(), modules: Set<ModuleId> = allModules, spec: HiveSpec? = null
    ): PriorityInput {
        val recs = engine.recommend(ctx(hiveOf(10, "cool")))
        return PriorityInput(bag, 0.95, boosts, quests, bosses, 0, spec, recs.first(), recs, modules, now)
    }

    @Test
    fun fullBagIsTopPriority() {
        val tasks = priority.prioritize(pInput(bag = 0.97, bosses = listOf(BossReady("King Beetle", 1440))))
        assertEquals(TaskKind.CONVERT, tasks.first().kind)
        assertEquals(100, tasks.first().score)
    }

    @Test
    fun activeBoostBeatsQuest() {
        val boost = ActiveBoost(itemId = "glue", startedAt = now, durationMs = 600_000)
        val q = Quest(title = "Q", target = 10, progress = 1, priority = 3)
        val tasks = priority.prioritize(pInput(boosts = listOf(boost), quests = listOf(q)))
        assertTrue(tasks.indexOfFirst { it.kind == TaskKind.BOOST } < tasks.indexOfFirst { it.kind == TaskKind.QUEST })
    }

    @Test
    fun disabledModulesProduceNoTasks() {
        val tasks = priority.prioritize(pInput(bag = 0.99, modules = emptySet()))
        assertTrue(tasks.none { it.kind == TaskKind.CONVERT })
    }

    @Test
    fun unknownBagAsksForData() {
        val tasks = priority.prioritize(pInput(bag = null))
        assertTrue(tasks.any { it.kind == TaskKind.DATA })
    }

    @Test
    fun nearlyDoneQuestRanksHigher() {
        val a = Quest(id = 1, title = "Почти", target = 100, progress = 90, priority = 1)
        val b = Quest(id = 2, title = "Начато", target = 100, progress = 5, priority = 1)
        val tasks = priority.prioritize(pInput(quests = listOf(a, b))).filter { it.kind == TaskKind.QUEST }
        assertTrue(tasks.first().title.contains("Почти"))
    }

    @Test
    fun compareExplainsDifference() {
        val tasks = priority.prioritize(pInput(bag = 0.97))
        val text = priority.compare(tasks[0], tasks[1])
        assertTrue(text.contains("важнее"))
    }
}
