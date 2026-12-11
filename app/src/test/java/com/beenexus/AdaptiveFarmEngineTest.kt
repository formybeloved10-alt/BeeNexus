package com.beenexus

import com.beenexus.core.models.ActiveBoost
import com.beenexus.core.models.FarmSession
import com.beenexus.core.models.HiveBee
import com.beenexus.core.models.HiveSpec
import com.beenexus.core.models.MobKill
import com.beenexus.core.models.PlayerProfile
import com.beenexus.core.models.Quest
import com.beenexus.core.models.RouteEdge
import com.beenexus.core.models.Sticker
import com.beenexus.core.models.StickerRarity
import com.beenexus.data.catalog.GameCatalog
import com.beenexus.features.autoitems.domain.BoostMode
import com.beenexus.features.bosshunter.domain.MobTimerEngine
import com.beenexus.features.smartfarm.domain.AdaptiveChangeTracker
import com.beenexus.features.smartfarm.domain.AdaptiveFarmEngine
import com.beenexus.features.smartfarm.domain.AdaptiveInput
import com.beenexus.features.smartfarm.domain.AdaptiveSignature
import com.beenexus.features.smartfarm.domain.DataNeed
import com.beenexus.features.smartfarm.domain.FarmGoal
import com.beenexus.features.smartfarm.domain.ForecastQuality
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptiveFarmEngineTest {

    private val engine = AdaptiveFarmEngine()
    private val now = 10_000_000_000L
    private val hour = 3_600_000L

    private fun hive(n: Int, type: String, level: Int = 10) =
        (1..n).map { HiveBee(id = it.toLong(), slot = it, typeId = type, level = level) }

    private fun session(field: String, hours: Double, honey: Long, endedAgo: Long = hour) = FarmSession(
        id = field.hashCode().toLong() + honey, startedAt = now - endedAgo - (hours * hour).toLong(),
        endedAt = now - endedAgo, fieldId = field, honeyStart = 0, honeyEnd = honey
    )

    private fun input(
        hive: List<HiveBee> = hive(16, "cool"),
        profile: PlayerProfile = PlayerProfile(specialization = HiveSpec.BLUE),
        quests: List<Quest> = emptyList(),
        boosts: List<ActiveBoost> = emptyList(),
        kills: List<MobKill> = emptyList(),
        stickers: List<Sticker> = emptyList(),
        sessions: List<FarmSession> = emptyList(),
        edges: List<RouteEdge> = emptyList(),
        inventory: Map<String, Int> = emptyMap(),
        goal: FarmGoal = FarmGoal.HONEY,
        mode: BoostMode = BoostMode.BALANCED
    ) = AdaptiveInput(
        hive, profile, quests, boosts,
        MobTimerEngine().statuses(GameCatalog.mobs, kills, emptyMap(), now),
        stickers, sessions, edges, inventory, emptySet(), goal, mode, now
    )

    @Test
    fun noDataMeansNoHoneyNumbers() {
        val plan = engine.plan(input())
        assertFalse(plan.forecastsAvailable)
        assertTrue(plan.open.all { it.honey == null })
        val needs = plan.missing.map { it.need }
        assertTrue(DataNeed.HONEY_SESSION in needs)
        assertTrue(DataNeed.POLLEN_RATE in needs)
        assertNotNull(plan.best)
    }

    @Test
    fun measuredFieldUsesRealAverage() {
        val plan = engine.plan(input(sessions = listOf(session("pine_tree", 1.0, 50_000))))
        val pine = plan.open.first { it.field.id == "pine_tree" }
        assertEquals(ForecastQuality.MEASURED, pine.honey!!.quality)
        assertEquals(50_000.0, pine.honey!!.mid, 1.0)
        assertTrue(pine.honey!!.low < pine.honey!!.mid && pine.honey!!.mid < pine.honey!!.high)
    }

    @Test
    fun otherFieldsCalibratedFromMeasurement() {
        val plan = engine.plan(input(sessions = listOf(session("pine_tree", 1.0, 50_000))))
        assertTrue(plan.forecastsAvailable)
        val pine = plan.open.first { it.field.id == "pine_tree" }
        val bamboo = plan.open.first { it.field.id == "bamboo" }
        assertEquals(ForecastQuality.CALIBRATED, bamboo.honey!!.quality)
        val expected = 50_000.0 * bamboo.productivityIndex / pine.productivityIndex
        assertEquals(expected, bamboo.honey!!.mid, 1.0)
    }

    @Test
    fun shortSessionsAreIgnored() {
        val s = session("pine_tree", 0.05, 5_000)
        assertTrue(engine.measurements(listOf(s), now).isEmpty())
    }

    @Test
    fun cycleModelFormula() {
        val profile = PlayerProfile(specialization = HiveSpec.BLUE, pollenPerSec = 100.0, bagCapacity = 10_000, convertPerSec = 1_000.0)
        val edges = listOf(RouteEdge(from = "blue_flower", to = "hive", seconds = 10.0))
        val h = hive(4, "basic", 1) // нет конвертеров
        val plan = engine.plan(input(hive = h, profile = profile, edges = edges))
        val f = plan.open.first { it.field.id == "blue_flower" }
        assertEquals(ForecastQuality.MODEL, f.honey!!.quality)
        // Опорное поле = медиана индексов; проверяем формулу через скорость поля.
        val all = plan.open.map { it.productivityIndex }.sorted()
        val ref = all[all.size / 2]
        val rate = 100.0 * f.productivityIndex / ref
        val expected = 10_000 / (10_000 / rate + 2 * 10.0 + 10.0) * 3600
        assertEquals(expected, f.honey!!.mid, 1.0)
    }

    @Test
    fun activeBoostRaisesForecastAndIsLabeled() {
        val sessions = listOf(session("bamboo", 1.0, 40_000))
        val base = engine.plan(input(sessions = sessions)).open.first { it.field.id == "bamboo" }.honey!!.mid
        val boost = ActiveBoost(itemId = "blue_field_booster", startedAt = now - 60_000, durationMs = 15 * 60_000, fieldId = "bamboo")
        val boosted = engine.plan(input(sessions = sessions, boosts = listOf(boost))).open.first { it.field.id == "bamboo" }
        assertTrue(boosted.honey!!.mid > base)
        assertTrue(boosted.honey!!.basis.contains("оценка"))
    }

    @Test
    fun questGoalPicksQuestField() {
        val q = Quest(title = "Rose", fieldId = "rose", target = 100, priority = 3)
        val honeyPlan = engine.plan(input(quests = listOf(q), goal = FarmGoal.HONEY))
        val questPlan = engine.plan(input(quests = listOf(q), goal = FarmGoal.QUESTS))
        assertTrue(honeyPlan.best!!.field.id != "rose")
        assertEquals("rose", questPlan.best!!.field.id)
    }

    @Test
    fun bossGoalPicksBossField() {
        val kill = MobKill(mobId = "werewolf", killedAt = now - 2 * hour)
        val plan = engine.plan(input(kills = listOf(kill), goal = FarmGoal.BOSSES))
        assertEquals("pumpkin", plan.best!!.field.id)
        assertTrue(plan.best!!.activities.any { it.contains("Werewolf") })
    }

    @Test
    fun untrackedMobsDoNotCount() {
        val plan = engine.plan(input(goal = FarmGoal.BOSSES))
        assertEquals(1.0, plan.weights.honey, 1e-9) // нет отмеченных мобов → цель сводится к мёду
    }

    @Test
    fun stickerGoalUsesRouteNode() {
        val st = Sticker(name = "Test", rarity = StickerRarity.MYTHIC, routeNode = "spider")
        val plan = engine.plan(input(stickers = listOf(st), goal = FarmGoal.STICKERS))
        assertEquals("spider", plan.best!!.field.id)
    }

    @Test
    fun autoGoalBlendsActivities() {
        val q = Quest(title = "Q", fieldId = "rose", target = 10, priority = 2)
        val plan = engine.plan(input(quests = listOf(q), goal = FarmGoal.AUTO))
        assertTrue(plan.weights.quests > 0)
        assertEquals(1.0, plan.weights.honey + plan.weights.quests + plan.weights.bosses + plan.weights.stickers, 1e-9)
    }

    @Test
    fun ecoPenalisesFarFieldsMoreThanMax() {
        val edges = listOf(RouteEdge(from = "pine_tree", to = "hive", seconds = 300.0), RouteEdge(from = "bamboo", to = "hive", seconds = 20.0))
        val eco = engine.plan(input(edges = edges, mode = BoostMode.ECO))
        val max = engine.plan(input(edges = edges, mode = BoostMode.MAX_FARM))
        val ecoPine = eco.open.first { it.field.id == "pine_tree" }.rank
        val maxPine = max.open.first { it.field.id == "pine_tree" }.rank
        assertTrue(ecoPine >= maxPine)
        assertEquals(0.3, engine.travelPenalty(BoostMode.ECO, 300.0), 1e-9)
        assertEquals(0.0, engine.travelPenalty(BoostMode.MAX_FARM, 300.0), 1e-9)
    }

    @Test
    fun lockedFieldsNotRanked() {
        val plan = engine.plan(input(hive = hive(6, "cool")))
        assertTrue(plan.ranking.filter { it.locked }.all { it.rank == 0 && it.field.beeRequirement > 6 })
        assertEquals((1..plan.open.size).toList(), plan.open.map { it.rank })
        assertEquals(100, plan.best!!.scorePercent)
    }

    @Test
    fun explanationComparesBestAndRunnerUp() {
        val plan = engine.plan(input())
        assertTrue(plan.explanation.any { it.contains("опережает") })
        assertTrue(plan.best!!.reasons.isNotEmpty())
    }

    @Test
    fun boostSuggestionsDependOnMode() {
        val sessions = listOf(session("bamboo", 1.0, 40_000))
        val inv = mapOf("blue_extract" to 2, "super_smoothie" to 1, "glue" to 3)
        assertTrue(engine.plan(input(sessions = sessions, inventory = inv, mode = BoostMode.ECO)).boostSuggestions.isEmpty())
        val balanced = engine.plan(input(sessions = sessions, inventory = inv, mode = BoostMode.BALANCED)).boostSuggestions
        assertTrue(balanced.none { it.contains("Super Smoothie") })
        val max = engine.plan(input(sessions = sessions, inventory = inv, mode = BoostMode.MAX_FARM)).boostSuggestions
        assertTrue(max.any { it.contains("Super Smoothie") })
    }

    @Test
    fun amuletsRaiseMatchingFields() {
        val plain = engine.plan(input()).open.first { it.field.id == "rose" }.productivityIndex
        val withAmulet = engine.plan(input(profile = PlayerProfile(specialization = HiveSpec.BLUE, amuletRed = 50.0, amuletsEntered = true)))
            .open.first { it.field.id == "rose" }.productivityIndex
        assertTrue(withAmulet > plain)
    }

    @Test
    fun recentSessionsWeighMore() {
        val old = session("bamboo", 1.0, 10_000, endedAgo = 60L * 24 * hour)
        val fresh = session("bamboo", 1.0, 30_000)
        val m = engine.measurements(listOf(old, fresh), now).getValue("bamboo")
        assertTrue(m.perHour > 20_000)
        assertEquals(2, m.sessions)
    }

    @Test
    fun trackerExplainsChange() {
        val t = AdaptiveChangeTracker()
        fun sig(best: String, boosts: Set<Long>) = AdaptiveSignature(best, boosts, 0, emptySet(), FarmGoal.AUTO, BoostMode.BALANCED, 0, 0, emptySet(), 0)
        assertNull(t.update(sig("bamboo", setOf(1L)), now) { it ?: "-" })
        assertNull(t.update(sig("bamboo", setOf(1L)), now) { it ?: "-" })
        val change = t.update(sig("pine_tree", emptySet()), now) { it ?: "-" }
        assertNotNull(change)
        assertTrue(change!!.reason.contains("истёк буст"))
        assertEquals("pine_tree", t.lastChange!!.toFieldId)
    }
}
