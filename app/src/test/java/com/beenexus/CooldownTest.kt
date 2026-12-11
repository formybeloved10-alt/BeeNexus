package com.beenexus

import com.beenexus.core.models.CooldownEngine
import com.beenexus.data.catalog.GameCatalog
import com.beenexus.features.smartfarm.domain.PriorityInput
import com.beenexus.features.smartfarm.domain.SmartPriorityEngine
import com.beenexus.features.smartfarm.domain.TaskKind
import com.beenexus.core.models.ModuleId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CooldownTest {
    private val min = 60_000L

    @Test
    fun timerAndReady() {
        val st = CooldownEngine.statuses(GameCatalog.dispensers, mapOf("wealth_clock" to 0L + 1), emptyMap(), 30 * min)
        val clock = st.first { it.dispenser.id == "wealth_clock" }
        assertTrue(clock.tracked); assertFalse(clock.ready)
        assertEquals(30 * min + 1, clock.remainingMs)
        val later = CooldownEngine.statuses(GameCatalog.dispensers, mapOf("wealth_clock" to 1L), emptyMap(), 61 * min)
        assertTrue(later.first().ready)   // готовые — первыми
    }

    @Test
    fun overrideAndUntracked() {
        val st = CooldownEngine.statuses(GameCatalog.dispensers, mapOf("glue_dispenser" to 1L), mapOf("glue_dispenser" to 10), 5 * min)
        assertEquals(10, st.first { it.dispenser.id == "glue_dispenser" }.minutes)
        assertFalse(st.first { it.dispenser.id == "honey_dispenser" }.tracked)
        assertFalse(st.first { it.dispenser.id == "honey_dispenser" }.ready)
    }

    @Test
    fun priorityTaskForReadyCooldowns() {
        val input = PriorityInput(0.3, 0.95, emptyList(), emptyList(), emptyList(), 0, null, null, emptyList(),
            setOf(ModuleId.AUTO_COLLECT), 0, readyCooldowns = listOf("Wealth Clock", "Treat Dispenser"))
        val t = SmartPriorityEngine().prioritize(input).first { it.kind == TaskKind.COOLDOWN }
        assertTrue(t.title.contains("Wealth Clock"))
    }
}
