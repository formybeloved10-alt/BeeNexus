package com.beenexus

import com.beenexus.core.models.HiveBee
import com.beenexus.core.models.HiveSpec
import com.beenexus.features.besthive.domain.BestHiveEngine
import com.beenexus.features.besthive.domain.BestHiveInput
import com.beenexus.features.besthive.domain.BestHiveOutcome
import com.beenexus.features.besthive.domain.HivePreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BestHiveEngineTest {

    private val engine = BestHiveEngine()

    private fun hive(vararg types: Pair<String, Int>): List<HiveBee> =
        types.mapIndexed { i, (id, lvl) -> HiveBee(id = i.toLong() + 1, slot = i + 1, typeId = id, level = lvl) }

    private fun success(input: BestHiveInput) =
        (engine.analyze(input) as BestHiveOutcome.Success).result

    @Test
    fun emptyHiveIsRejected() {
        val out = engine.analyze(BestHiveInput(hive = emptyList(), slots = 25, budgetJelly = 100))
        assertTrue(out is BestHiveOutcome.InvalidInput)
    }

    @Test
    fun moreBeesThanSlotsIsRejected() {
        val out = engine.analyze(BestHiveInput(hive = hive("cool" to 5, "bumble" to 5), slots = 1, budgetJelly = 0))
        assertTrue(out is BestHiveOutcome.InvalidInput)
    }

    @Test
    fun blueHeavyHiveRecommendsBlue() {
        val h = hive(
            "cool" to 10, "bumble" to 10, "bubble" to 11, "frosty" to 11, "bucko" to 10,
            "diamond" to 12, "ninja" to 12, "tadpole" to 12, "basic" to 8, "honey" to 9
        )
        val r = success(BestHiveInput(hive = h, slots = 10, budgetJelly = 0, budgetEntered = true))
        assertEquals(HiveSpec.BLUE, r.recommended)
    }

    @Test
    fun redHeavyHiveRecommendsRed() {
        val h = hive("rad" to 9, "rascal" to 9, "fire" to 10, "rage" to 10, "riley" to 10, "demon" to 11, "lion" to 11, "cool" to 5)
        val r = success(BestHiveInput(hive = h, slots = 8, budgetJelly = 0))
        assertEquals(HiveSpec.RED, r.recommended)
    }

    @Test
    fun synergyBeatsSingleRareBee() {
        // Один мифический красный не должен перевесить слаженный синий состав.
        val h = hive("precise" to 10, "cool" to 10, "bumble" to 10, "bubble" to 10, "frosty" to 10, "bucko" to 10, "demo" to 10)
        val r = success(BestHiveInput(hive = h, slots = 7, budgetJelly = 0))
        assertEquals(HiveSpec.BLUE, r.recommended)
    }

    @Test
    fun planNeverExceedsBudget() {
        val h = hive("basic" to 5, "basic" to 5, "basic" to 5, "cool" to 5)
        for (preset in listOf(HivePreset.LEVEL, HivePreset.BUDGET, HivePreset.HONEY, HivePreset.QUEST)) {
            val r = success(BestHiveInput(hive = h, slots = 6, budgetJelly = 120, preset = preset))
            r.analyses.forEach { a ->
                assertTrue("${preset}/${a.spec} cost ${a.planCost}", a.planCost <= 120)
                assertTrue(a.withinBudget)
            }
        }
    }

    @Test
    fun budgetPresetUsesAtMostHalf() {
        val h = hive("basic" to 5, "basic" to 5, "basic" to 5, "basic" to 5)
        val r = success(BestHiveInput(hive = h, slots = 4, budgetJelly = 100, preset = HivePreset.BUDGET))
        r.analyses.forEach { assertTrue(it.planCost <= 50) }
    }

    @Test
    fun zeroBudgetMeansNoChanges() {
        val h = hive("basic" to 5, "cool" to 5)
        val r = success(BestHiveInput(hive = h, slots = 2, budgetJelly = 0))
        assertTrue(r.replace.isEmpty())
        assertEquals(0, r.totalCost)
    }

    @Test
    fun lockedBeesAreNeverReplaced() {
        val h = hive("basic" to 5, "basic" to 5).map { it.copy(locked = true) }
        val r = success(BestHiveInput(hive = h, slots = 2, budgetJelly = 1000))
        assertTrue(r.replace.none { it.from != null })
    }

    @Test
    fun replacementKeepsSlotLevel() {
        val h = hive("basic" to 14, "cool" to 14)
        val r = success(BestHiveInput(hive = h, slots = 2, budgetJelly = 500))
        r.replace.filter { it.from != null }.forEach { assertEquals(it.from!!.level, it.level) }
    }

    @Test
    fun emptySlotsAreFilledWhenBudgetAllows() {
        val h = hive("cool" to 5)
        val r = success(BestHiveInput(hive = h, slots = 3, budgetJelly = 200))
        assertTrue(r.replace.any { it.from == null })
    }

    @Test
    fun projectedNeverBelowCurrent() {
        val h = hive("basic" to 3, "rad" to 4, "cool" to 6, "hasty" to 2)
        val r = success(BestHiveInput(hive = h, slots = 5, budgetJelly = 300))
        r.analyses.forEach { assertTrue(it.projectedScore >= it.currentScore) }
    }

    @Test
    fun endgameMayExceedBudgetButIsFlagged() {
        val h = hive("basic" to 10, "basic" to 10)
        val r = success(BestHiveInput(hive = h, slots = 2, budgetJelly = 10, preset = HivePreset.ENDGAME))
        assertTrue(r.analyses.any { !it.withinBudget })
        assertTrue(r.explanations.any { it.contains("ENDGAME") })
    }

    @Test
    fun confidenceInRangeAndGrowsWithCompleteness() {
        val h = hive("cool" to 5, "bumble" to 5)
        val low = success(BestHiveInput(hive = h, slots = 25, budgetJelly = 0, budgetEntered = false))
        val high = success(BestHiveInput(hive = h, slots = 2, budgetJelly = 50, amuletsEntered = true, amuletBlue = 10.0))
        assertTrue(low.confidence in 5..97)
        assertTrue(high.confidence in 5..97)
        assertTrue(high.confidence > low.confidence)
    }

    @Test
    fun amuletShiftsResult() {
        val h = hive("cool" to 8, "rad" to 8)
        val r = success(BestHiveInput(hive = h, slots = 2, budgetJelly = 0, amuletRed = 50.0, amuletsEntered = true))
        assertEquals(HiveSpec.RED, r.recommended)
    }

    @Test
    fun honeyPresetFavoursConverters() {
        val honey = engine.typeScore(com.beenexus.data.catalog.GameCatalog.bee("honey")!!, 5, false, HiveSpec.WHITE, HivePreset.HONEY)
        val plain = engine.typeScore(com.beenexus.data.catalog.GameCatalog.bee("honey")!!, 5, false, HiveSpec.WHITE, HivePreset.LEVEL)
        assertTrue(honey > plain)
    }

    @Test
    fun resultContainsExplanationsAndKeepList() {
        val h = hive("cool" to 7, "bumble" to 7, "basic" to 7)
        val r = success(BestHiveInput(hive = h, slots = 3, budgetJelly = 40))
        assertTrue(r.explanations.size >= 3)
        assertNotNull(r.keep.firstOrNull())
        assertFalse(r.keep.any { k -> r.replace.any { it.slot == k.bee.slot } })
    }
}
