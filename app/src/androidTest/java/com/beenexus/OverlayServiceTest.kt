package com.beenexus

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.beenexus.overlay.OverlayController
import com.beenexus.overlay.OverlayService
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Проверка запуска Overlay Service на устройстве/эмуляторе.
 *
 * Без разрешения: сервис не должен стартовать.
 * С разрешением (выдать заранее: adb shell appops set com.beenexus.app.debug SYSTEM_ALERT_WINDOW allow):
 * сервис стартует, а затем полностью останавливается.
 */
@RunWith(AndroidJUnit4::class)
class OverlayServiceTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun overlayRespectsPermission() {
        if (!OverlayController.canDraw(context)) {
            assertFalse(OverlayController.start(context))
            Thread.sleep(500)
            assertFalse(OverlayService.running.value)
            return
        }
        assertTrue(OverlayController.start(context))
        waitFor { OverlayService.running.value }
        assertTrue(OverlayService.running.value)
        // Держим панель 8 секунд: за это время отрабатывают composition, анимации и автоимпорт.
        Thread.sleep(8_000)
        assertTrue("Панель упала после запуска", OverlayService.running.value)

        OverlayController.stop(context)
        waitFor { !OverlayService.running.value }
        assertFalse(OverlayService.running.value)
    }

    private fun waitFor(timeoutMs: Long = 5_000, condition: () -> Boolean) {
        val end = System.currentTimeMillis() + timeoutMs
        while (!condition() && System.currentTimeMillis() < end) Thread.sleep(100)
    }
}
