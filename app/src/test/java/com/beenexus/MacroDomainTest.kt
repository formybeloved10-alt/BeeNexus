package com.beenexus

import com.beenexus.features.macro.domain.CalPoint
import com.beenexus.features.macro.domain.Dir
import com.beenexus.features.macro.domain.GatherPattern
import com.beenexus.features.macro.domain.MacroBrain
import com.beenexus.features.macro.domain.MacroConfig
import com.beenexus.features.macro.domain.MacroMode
import com.beenexus.features.macro.domain.Move
import com.beenexus.features.macro.domain.NPoint
import com.beenexus.features.macro.domain.Patterns
import com.beenexus.features.macro.domain.RouteParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MacroDomainTest {

    @Test
    fun patternsAreBalanced() {
        GatherPattern.entries.forEach { p ->
            val (x, y) = Patterns.drift(Patterns.build(p, 1f))
            assertEquals("$p x", 0.0, x, 0.01)
            assertEquals("$p y", 0.0, y, 0.01)
        }
    }

    @Test
    fun sizeScalesDurations() {
        val small = Patterns.build(GatherPattern.SQUARE, 0.5f).sumOf { it.ms }
        val big = Patterns.build(GatherPattern.SQUARE, 2f).sumOf { it.ms }
        assertEquals(4.0, big.toDouble() / small, 0.01)
    }

    @Test
    fun parsesRoute() {
        val r = RouteParser.parse("U:2.5, UR:1,2; J, R:0.8\nW:1, J+L:1.5")
        // «UR:1,2» разделено запятой → «UR:1» и ошибочный «2»
        assertEquals(listOf("2"), r.errors)
        assertEquals(listOf(Dir.UP, Dir.UP_RIGHT, Dir.RIGHT, null, Dir.LEFT), r.moves.map { it.dir })
        assertEquals(2500L, r.moves[0].ms)
        assertTrue(r.moves[2].jump)          // J перед R:0.8
        assertTrue(r.moves[4].jump)          // J+L
        assertFalse(r.moves[3].jump)
    }

    @Test
    fun formatRoundTrip() {
        val moves = listOf(Move(Dir.UP, 2500), Move(null, 1000), Move(Dir.DOWN_LEFT, 800, jump = true))
        assertEquals(moves, RouteParser.parse(RouteParser.format(moves)).moves)
    }

    @Test
    fun reverseRouteGoesBack() {
        val to = RouteParser.parse("U:2, R:1, J+UL:0.5").moves
        val back = RouteParser.reverse(to)
        assertEquals(listOf(Dir.DOWN_RIGHT, Dir.LEFT, Dir.DOWN), back.map { it.dir })
        val (x, y) = Patterns.drift(to + back)
        assertEquals(0.0, x, 1e-9); assertEquals(0.0, y, 1e-9)
    }

    @Test
    fun configRoundTrip() {
        val cfg = MacroConfig(
            points = mapOf(CalPoint.JOYSTICK to NPoint(0.15f, 0.8f), CalPoint.MAKE_HONEY to NPoint(0.5f, 0.85f)),
            pattern = GatherPattern.CIRCLE, size = 1.4f, tapIntervalMs = 250, convertAt = 0.9, maxGatherMinutes = 20,
            mode = MacroMode.GATHER_ONLY, fixedField = "pine_tree",
            routes = mapOf("pine_tree" to "U:3, R:1.5"), returnRoutes = mapOf("pine_tree" to "L:1.5, D:3")
        )
        assertEquals(cfg, MacroConfig.decode(cfg.encode()))
    }

    @Test
    fun returnRouteDefaultsToReverse() {
        val cfg = MacroConfig(routes = mapOf("bamboo" to "U:2, R:1"))
        assertEquals(listOf(Dir.LEFT, Dir.DOWN), cfg.returnRoute("bamboo")!!.map { it.dir })
        assertNull(cfg.returnRoute("rose"))
    }

    @Test
    fun missingPointsDependOnMode() {
        val cfg = MacroConfig(points = mapOf(CalPoint.JOYSTICK to NPoint(0.1f, 0.8f), CalPoint.TAP_AREA to NPoint(0.7f, 0.5f)))
        assertEquals(listOf(CalPoint.MAKE_HONEY), cfg.missingPoints)
        assertTrue(cfg.copy(mode = MacroMode.GATHER_ONLY).missingPoints.isEmpty())
    }

    @Test
    fun brainDecisions() {
        val cfg = MacroConfig(convertAt = 0.95, maxGatherMinutes = 10)
        assertTrue(MacroBrain.afterGatherStep(0.5, 0, 60_000, cfg) is MacroBrain.GatherDecision.Continue)
        assertTrue(MacroBrain.afterGatherStep(0.96, 0, 60_000, cfg) is MacroBrain.GatherDecision.Convert)
        assertTrue(MacroBrain.afterGatherStep(null, 0, 11 * 60_000L, cfg) is MacroBrain.GatherDecision.Convert)
        assertTrue(MacroBrain.afterGatherStep(0.5, MacroBrain.MAX_MISSED_READS, 0, cfg) is MacroBrain.GatherDecision.Stop)
        assertTrue(MacroBrain.afterGatherStep(0.99, 0, 0, cfg.copy(mode = MacroMode.GATHER_ONLY)) is MacroBrain.GatherDecision.Continue)
    }

    @Test
    fun hiveAndConvertChecks() {
        assertEquals(true, MacroBrain.reachedHive(0.97, 0.80))
        assertEquals(false, MacroBrain.reachedHive(0.97, 0.97))
        assertNull(MacroBrain.reachedHive(null, 0.5))
        val cfg = MacroConfig(convertTimeoutSec = 60)
        assertTrue(MacroBrain.convertFinished(0.01, 5_000, cfg))
        assertTrue(MacroBrain.convertFinished(0.5, 61_000, cfg))
        assertFalse(MacroBrain.convertFinished(0.5, 5_000, cfg))
    }
}
