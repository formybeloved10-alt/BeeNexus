package com.beenexus

import com.beenexus.core.common.Format
import com.beenexus.core.common.ScreenshotParser
import com.beenexus.core.models.ActiveBoost
import com.beenexus.core.models.MobKill
import com.beenexus.core.models.RouteEdge
import com.beenexus.data.catalog.GameCatalog
import com.beenexus.features.autoconvert.domain.ConvertCalculator
import com.beenexus.features.autoconvert.domain.ConvertInput
import com.beenexus.features.autofly.domain.RouteFinder
import com.beenexus.features.autoitems.domain.Advice
import com.beenexus.features.autoitems.domain.BoostContext
import com.beenexus.features.autoitems.domain.BoostMode
import com.beenexus.features.autoitems.domain.BoostPlanner
import com.beenexus.features.bosshunter.domain.MobTimerEngine
import com.beenexus.overlay.OverlayGeometry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolsLogicTest {

    @Test
    fun convertNowWhenAboveThreshold() {
        val p = ConvertCalculator.plan(ConvertInput(960, 1000, 10.0, 50.0, 20.0))
        assertTrue(p.convertNow)
    }

    @Test
    fun leaveTimeAccountsForTravel() {
        val p = ConvertCalculator.plan(ConvertInput(0, 1000, 10.0, null, 30.0, threshold = 1.0))
        assertEquals(100.0, p.secondsToFull!!, 1e-9)
        assertEquals(70.0, p.leaveInSeconds!!, 1e-9)
    }

    @Test
    fun noRateNoForecast() {
        val p = ConvertCalculator.plan(ConvertInput(100, 1000, null, null, null))
        assertNull(p.secondsToFull)
        assertNull(p.leaveInSeconds)
    }

    @Test
    fun dijkstraFindsShortcut() {
        val f = RouteFinder(listOf(
            RouteEdge(from = "hive", to = "a", seconds = 10.0),
            RouteEdge(from = "a", to = "b", seconds = 10.0),
            RouteEdge(from = "hive", to = "b", seconds = 50.0)
        ))
        val r = f.shortest("hive", "b")!!
        assertEquals(listOf("hive", "a", "b"), r.nodes)
        assertEquals(20.0, r.seconds, 1e-9)
    }

    @Test
    fun unconnectedReturnsNull() {
        val f = RouteFinder(listOf(RouteEdge(from = "hive", to = "a", seconds = 5.0)))
        assertNull(f.shortest("hive", "zzz"))
    }

    @Test
    fun multiStopPlanPicksBestOrder() {
        val f = RouteFinder(listOf(
            RouteEdge(from = "h", to = "a", seconds = 1.0),
            RouteEdge(from = "a", to = "b", seconds = 1.0),
            RouteEdge(from = "b", to = "c", seconds = 1.0),
            RouteEdge(from = "h", to = "c", seconds = 10.0)
        ))
        val r = f.plan("h", listOf("c", "a", "b"), returnToStart = false)!!
        assertEquals(3.0, r.seconds, 1e-9)
    }

    @Test
    fun mergeSampleAverages() {
        val e = RouteFinder.mergeSample(RouteEdge(from = "a", to = "b", seconds = 10.0, samples = 1), 20.0)
        assertEquals(15.0, e.seconds, 1e-9)
        assertEquals(2, e.samples)
    }

    @Test
    fun ecoHoldsRareItems() {
        val ctx = BoostContext(mapOf("super_smoothie" to 3, "glue" to 3), emptyList(), true, BoostMode.ECO, 0)
        val s = BoostPlanner().suggest(ctx)
        assertEquals(Advice.HOLD, s.first { it.item.id == "super_smoothie" }.advice)
        assertEquals(Advice.USE_NOW, s.first { it.item.id == "glue" }.advice)
    }

    @Test
    fun noSessionHoldsEverything() {
        val ctx = BoostContext(mapOf("glue" to 3), emptyList(), false, BoostMode.MAX_FARM, 0)
        assertTrue(BoostPlanner().suggest(ctx).all { it.advice == Advice.HOLD })
    }

    @Test
    fun warnsAboutLastRareItem() {
        val item = GameCatalog.item("purple_potion")!!
        val ctx = BoostContext(mapOf("purple_potion" to 1), emptyList(), true, BoostMode.BALANCED, 0)
        assertTrue(BoostPlanner().warnings(item, ctx).isNotEmpty())
    }

    @Test
    fun mobTimerCountsDown() {
        val engine = MobTimerEngine()
        val mob = GameCatalog.mob("spider")!!
        val kill = MobKill(mobId = "spider", killedAt = 0)
        val st = engine.statuses(listOf(mob), listOf(kill), emptyMap(), now = 10 * 60_000L).first()
        assertTrue(!st.ready)
        assertEquals(20 * 60_000L, st.remainingMs)
        val later = engine.statuses(listOf(mob), listOf(kill), emptyMap(), now = 31 * 60_000L).first()
        assertTrue(later.ready)
    }

    @Test
    fun mobTimerOverride() {
        val engine = MobTimerEngine()
        val mob = GameCatalog.mob("spider")!!
        val st = engine.statuses(listOf(mob), listOf(MobKill(mobId = "spider", killedAt = 0)), mapOf("spider" to 10), 5 * 60_000L).first()
        assertEquals(5 * 60_000L, st.remainingMs)
    }

    @Test
    fun screenshotParserFindsFraction() {
        val d = ScreenshotParser.parse("Honey 12,345,678\nPollen 45,000 / 100,000")
        assertEquals(45_000L to 100_000L, d.fraction)
        assertEquals(12_345_678L, d.honeyGuess)
    }

    @Test
    fun formatCompact() {
        assertEquals("—", Format.compact(null as Long?))
        assertEquals("1.5K", Format.compact(1500L))
        assertEquals("3.4M", Format.compact(3_400_000L))
        assertEquals("01:05", Format.duration(65_000))
    }

    @Test
    fun overlayClampAndSnap() {
        assertEquals(0 to 0, OverlayGeometry.clamp(-50, -10, 100, 100, 1080, 1920))
        assertEquals(980 to 1820, OverlayGeometry.clamp(5000, 5000, 100, 100, 1080, 1920))
        assertEquals(980, OverlayGeometry.snapToEdge(900, 100, 1080))
        assertEquals(0, OverlayGeometry.snapToEdge(100, 100, 1080))
    }

    @Test
    fun boostRemaining() {
        val b = ActiveBoost(itemId = "glue", startedAt = 0, durationMs = 1000)
        assertEquals(400, b.remainingMs(600))
        assertTrue(!b.isActive(1000))
    }
}
