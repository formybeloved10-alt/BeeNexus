package com.beenexus

import com.beenexus.core.common.ScreenshotParser
import com.beenexus.features.autoimport.domain.AutoMetrics
import com.beenexus.features.autoimport.domain.Sample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoImportTest {

    @Test
    fun parsesRealHudText() {
        // Текст в том виде, как его отдаёт OCR со скриншота игры.
        val text = "Honey\n797,588,557\nPollen\n1,270,994/3,168,750\nx22 x18 x236\nx1 x157 x0 x58"
        val r = ScreenshotParser.parseBss(text)
        assertEquals(797_588_557L, r.honey)
        assertEquals(1_270_994L, r.pollen)
        assertEquals(3_168_750L, r.capacity)
        assertTrue(r.honeyLabeled)
        assertTrue(r.reliable)
    }

    @Test
    fun randomPictureIsNotReliable() {
        assertFalse(ScreenshotParser.parseBss("Сегодня 12 декабря, 2026").reliable)
    }

    @Test
    fun pollenRateFromGathering() {
        val s = listOf(
            Sample(0, 100, 1_000, 10_000),
            Sample(60_000, 100, 4_000, 10_000),   // +3000 за 60 с = 50/с
            Sample(120_000, 100, 7_600, 10_000)   // +3600 за 60 с = 60/с
        )
        assertEquals(55.0, AutoMetrics.pollenRate(s)!!, 1e-9)
    }

    @Test
    fun pollenRateIgnoresHoneyChangeAndFullBag() {
        val s = listOf(
            Sample(0, 100, 1_000, 10_000),
            Sample(60_000, 200, 4_000, 10_000),   // мёд изменился — это не чистый фарм
            Sample(120_000, 200, 10_000, 10_000)  // полный рюкзак
        )
        assertNull(AutoMetrics.pollenRate(s))
    }

    @Test
    fun convertRateAtHive() {
        val s = listOf(Sample(0, 1_000, 9_000, 10_000), Sample(30_000, 4_000, 6_000, 10_000))
        assertEquals(100.0, AutoMetrics.convertRate(s)!!, 1e-9)
    }

    @Test
    fun tooCloseOrTooFarSamplesIgnored() {
        assertNull(AutoMetrics.pollenRate(listOf(Sample(0, 1, 1, 100), Sample(5_000, 1, 50, 100))))
        assertNull(AutoMetrics.pollenRate(listOf(Sample(0, 1, 1, 100), Sample(3_600_000, 1, 50, 100))))
    }

    @Test
    fun honeyPlausibility() {
        assertTrue(AutoMetrics.plausibleHoney(797_588_557, 801_000_000))
        assertFalse(AutoMetrics.plausibleHoney(797_588_557, 7_975_885))   // потерялись цифры
        assertTrue(AutoMetrics.plausibleHoney(null, 5))
    }
}
