package com.beenexus

import com.beenexus.features.besthive.domain.HiveTextParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HiveTextParserTest {

    @Test
    fun parsesCountsLevelsAndGifted() {
        val r = HiveTextParser.parse("cool x5 10, bubble 12 g, rad 3шт ур9, Diamond Bee lvl 15 gifted")
        assertTrue(r.unknown.isEmpty())
        val cool = r.bees.first { it.typeId == "cool" }
        assertEquals(5, cool.count); assertEquals(10, cool.level)
        val bubble = r.bees.first { it.typeId == "bubble" }
        assertEquals(12, bubble.level); assertTrue(bubble.gifted)
        val rad = r.bees.first { it.typeId == "rad" }
        assertEquals(3, rad.count); assertEquals(9, rad.level)
        val diamond = r.bees.first { it.typeId == "diamond" }
        assertEquals(15, diamond.level); assertTrue(diamond.gifted)
        assertEquals(10, r.total)
    }

    @Test
    fun russianNamesAndNewlines() {
        val r = HiveTextParser.parse("кул 8\nбабл пчела 9\nниндзя x2", defaultLevel = 5)
        assertEquals(listOf("cool", "bubble", "ninja"), r.bees.map { it.typeId })
        assertEquals(2, r.bees.last().count)
        assertEquals(5, r.bees.last().level)
    }

    @Test
    fun prefixMatchingAndUnknown() {
        val r = HiveTextParser.parse("tadp 20, qwerty 5, bu 3")
        assertEquals("tadpole", r.bees.single().typeId)
        assertEquals(2, r.unknown.size) // «bu» неоднозначно, «qwerty» неизвестно
    }

    @Test
    fun levelsAreClamped() {
        val r = HiveTextParser.parse("cool 99")
        assertEquals(25, r.bees.single().level)
    }
}
