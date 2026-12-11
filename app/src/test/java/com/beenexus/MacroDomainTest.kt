package com.beenexus

import com.beenexus.features.macro.domain.BuiltInPaths
import com.beenexus.features.macro.domain.CalPoint
import com.beenexus.features.macro.domain.Dir
import com.beenexus.features.macro.domain.GatherPattern
import com.beenexus.features.macro.domain.MacroBrain
import com.beenexus.features.macro.domain.MacroConfig
import com.beenexus.features.macro.domain.MacroMode
import com.beenexus.features.macro.domain.Move
import com.beenexus.features.macro.domain.NPoint
import com.beenexus.features.macro.domain.Patterns
import com.beenexus.features.macro.domain.RouteAction
import com.beenexus.features.macro.domain.RouteParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
            routes = mapOf("pine_tree" to "U:3, R:1.5"), returnRoutes = mapOf("pine_tree" to "L:1.5, D:3"),
            hiveSlot = 4, speed = 33.0, useCannon = false, bees = 35
        )
        assertEquals(cfg, MacroConfig.decode(cfg.encode()))
    }

    @Test
    fun returnRouteDefaultsToReverse() {
        val cfg = MacroConfig(routes = mapOf("bamboo" to "U:2, R:1"))
        assertEquals(listOf(Dir.LEFT, Dir.DOWN), cfg.returnRoute("bamboo")!!.map { it.dir })
        assertNotNull(cfg.returnRoute("rose"))   // встроенный
        assertNull(cfg.returnRoute("no_such_field"))
    }

    @Test
    fun missingPointsDependOnMode() {
        val cfg = MacroConfig(points = mapOf(CalPoint.JOYSTICK to NPoint(0.1f, 0.8f), CalPoint.TAP_AREA to NPoint(0.7f, 0.5f)))
        assertEquals(listOf(CalPoint.JUMP, CalPoint.MAKE_HONEY), cfg.missingPoints)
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

    @Test
    fun cannonStepParsesAndBlocksReverse() {
        val r = RouteParser.parse("R:1.5, U:0.8, C:2, UR:3")
        assertTrue(r.errors.isEmpty())
        assertEquals(RouteAction.CANNON, r.moves[2].action)
        assertEquals(2000L, r.moves[2].ms)
        assertEquals(r.moves, RouteParser.parse(RouteParser.format(r.moves)).moves)
        assertFalse(RouteParser.reversible(r.moves))
        val cfg = MacroConfig(routes = mapOf("pine_tree" to "R:1.5, C, UR:3"))
        // свой путь с пушкой задом наперёд не проходится — обратно идёт встроенный маршрут
        assertEquals(RouteAction.FIND_HIVE, cfg.returnRoute("pine_tree")!!.last().action)
        assertEquals(1, cfg.copy(returnRoutes = mapOf("pine_tree" to "D:5")).returnRoute("pine_tree")!!.size)
    }

    @Test
    fun sprinklerLayoutReturnsToCenter() {
        val layout = Patterns.sprinklerLayout(4, 400)
        assertEquals(4, layout.count { it == null })
        val (x, y) = Patterns.drift(layout.filterNotNull())
        assertEquals(0.0, x, 1e-9); assertEquals(0.0, y, 1e-9)
        assertTrue(Patterns.sprinklerLayout(0, 400).isEmpty())
        assertEquals(listOf<Move?>(null), Patterns.sprinklerLayout(1, 400))
    }

    @Test
    fun searchSpiralGrows() {
        val sp = Patterns.searchSpiral(300, 6)
        assertEquals(listOf(300L, 300L, 600L, 600L, 900L, 900L), sp.map { it.ms })
        assertEquals(listOf(Dir.RIGHT, Dir.UP, Dir.LEFT, Dir.DOWN, Dir.RIGHT, Dir.UP), sp.map { it.dir })
    }

    @Test
    fun sprinklersRequireSlotCalibration() {
        val pts = mapOf(CalPoint.JOYSTICK to NPoint(0.1f, 0.8f), CalPoint.TAP_AREA to NPoint(0.7f, 0.5f), CalPoint.MAKE_HONEY to NPoint(0.5f, 0.8f),
            CalPoint.JUMP to NPoint(0.9f, 0.8f))
        assertTrue(MacroConfig(points = pts).missingPoints.isEmpty())
        assertEquals(listOf(CalPoint.SPRINKLER), MacroConfig(points = pts, sprinklers = 2).missingPoints)
        val cfg = MacroConfig(points = pts, sprinklers = 3)
        assertEquals(3, MacroConfig.decode(cfg.encode()).sprinklers)
    }

    @Test
    fun builtInPathsParseForAllFields() {
        assertEquals(17, BuiltInPaths.fields.size)
        BuiltInPaths.fields.forEach { (id, p) ->
            listOf(p.goCannon, p.goWalk, p.backBig, p.backMid, p.backSmall, p.backWalk).forEach { text ->
                val r = RouteParser.parse(text, 28.0, 2)
                assertTrue("$id: ${r.errors}", r.errors.isEmpty())
                assertTrue(id, r.moves.isNotEmpty())
            }
            // на поле — от улья: сначала прижаться к улью (вверх), потом вправо к рампе
            val go = RouteParser.parse(p.goWalk).moves
            assertEquals(Dir.UP, go[0].dir); assertEquals(Dir.RIGHT, go[1].dir)
            // к улью — в конце поиск своего улья
            listOf(p.backBig, p.backMid, p.backSmall, p.backWalk).forEach {
                assertEquals(id, RouteAction.FIND_HIVE, RouteParser.parse(it).moves.last().action)
            }
        }
        // Через пушку летим на поля «дальше» стартовых
        assertTrue(RouteParser.parse(BuiltInPaths.go("pine_tree", true)!!).moves.any { it.action == RouteAction.AT_CANNON })
        assertTrue(RouteParser.parse(BuiltInPaths.go("pine_tree", true)!!).moves.any { it.jumps == 2 })
        assertFalse(RouteParser.parse(BuiltInPaths.go("pine_tree", false)!!).moves.any { it.action == RouteAction.AT_CANNON })
    }

    @Test
    fun tilesUseSpeed() {
        assertEquals(1000L, RouteParser.tilesToMs(7.0, 28.0))
        assertEquals(500L, RouteParser.tilesToMs(7.0, 56.0))
        val slow = RouteParser.parse("R@14", speed = 28.0).moves.single().ms
        val fast = RouteParser.parse("R@14", speed = 40.0).moves.single().ms
        assertEquals(2000L, slow); assertEquals(1400L, fast)
    }

    @Test
    fun rampDependsOnHiveSlot() {
        val r1 = RouteParser.parse("RAMP", 28.0, 1).moves
        val r3 = RouteParser.parse("RAMP", 28.0, 3).moves
        assertEquals(RouteParser.tilesToMs(5.2, 28.0), r1[1].ms)
        assertEquals(RouteParser.tilesToMs(23.6, 28.0), r3[1].ms)
    }

    @Test
    fun prefixesJumpTwiceAndPress() {
        val r = RouteParser.parse("E+W:0.1, J2+L:1, J, J, U:0.5, E")
        assertTrue(r.errors.isEmpty())
        assertTrue(r.moves[0].press)
        assertEquals(2, r.moves[1].jumps)
        assertEquals(2, r.moves[2].jumps)      // два отдельных J
        assertTrue(r.moves[3].press)           // E в конце → короткое ожидание с нажатием
        assertEquals(r.moves, RouteParser.parse(RouteParser.format(r.moves)).moves)
        assertFalse(RouteParser.reversible(r.moves))
    }

    @Test
    fun hiveSlotInference() {
        assertEquals(1, MacroBrain.inferHiveSlot(5.2))
        assertEquals(2, MacroBrain.inferHiveSlot(15.0))
        assertEquals(6, MacroBrain.inferHiveSlot(51.0))
        assertNull(MacroBrain.inferHiveSlot(28.2))   // между ульями — не уверены
        assertNull(MacroBrain.inferHiveSlot(80.0))
    }

    @Test
    fun builtInBackDependsOnBees() {
        val p = BuiltInPaths.fields.getValue("stump")
        assertEquals(p.backBig, BuiltInPaths.back("stump", true, 30))
        assertEquals(p.backSmall, BuiltInPaths.back("stump", true, 8))
        assertEquals(p.backWalk, BuiltInPaths.back("stump", false, 30))
    }
}
