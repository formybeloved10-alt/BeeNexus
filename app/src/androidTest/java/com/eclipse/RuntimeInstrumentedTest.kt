package com.eclipse

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.eclipse.core.runtime.LuauRuntime
import com.eclipse.core.runtime.RunConfig
import com.eclipse.core.runtime.RunStatus
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Проверка настоящей libeclipse.so на устройстве/эмуляторе: загрузка, вывод, лимиты, проверка синтаксиса. */
@RunWith(AndroidJUnit4::class)
class RuntimeInstrumentedTest {
    private val cfg = RunConfig(timeLimitMs = 800, memoryLimitBytes = 16L * 1024 * 1024, allowOs = true, allowDebug = false, allowWait = true)

    @Test
    fun nativeLibraryLoads() {
        assertTrue("libeclipse.so не загрузилась", LuauRuntime.available)
        assertEquals("0.700", LuauRuntime.version)
    }

    @Test
    fun printAndWarnReachKotlin() = runBlocking {
        val out = mutableListOf<Pair<Int, String>>()
        val r = LuauRuntime.run("print('привет', 2 + 3) warn('w') print(`x={1+1}`)", "t.luau", cfg) { l, s -> out += l to s }
        assertEquals(RunStatus.OK, r.status)
        assertEquals(listOf(0 to "привет\t5", 1 to "w", 0 to "x=2"), out)
    }

    @Test
    fun limitsWork() = runBlocking {
        assertEquals(RunStatus.TIMEOUT, LuauRuntime.run("while true do end", "loop.luau", cfg) { _, _ -> }.status)
        assertEquals(RunStatus.OUT_OF_MEMORY, LuauRuntime.run("local t = {} for i = 1, 1e8 do t[i] = tostring(i) .. string.rep('x', 64) end", "mem.luau", cfg) { _, _ -> }.status)
        val err = LuauRuntime.run("error('boom')", "e.luau", cfg) { _, _ -> }
        assertEquals(RunStatus.RUNTIME_ERROR, err.status)
        assertTrue(err.message.contains("boom"))
    }

    @Test
    fun syntaxCheck() = runBlocking {
        assertNull(LuauRuntime.check("local a: number = 1\nprint(a)", "ok.luau"))
        val e = LuauRuntime.check("if true then\nprint(1)\n", "bad.luau")
        assertNotNull(e)
        assertTrue(e!!.contains("Expected 'end'"))
    }
}
