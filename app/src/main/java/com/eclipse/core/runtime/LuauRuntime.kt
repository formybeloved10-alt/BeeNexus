package com.eclipse.core.runtime

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Слушатель вывода из нативного кода (байты UTF-8). */
fun interface OutputListener {
    fun onOutput(level: Int, text: ByteArray)
}

/** Результат из нативного кода. Поля читаются JNI — не переименовывать конструктор. */
class NativeResult(
    val status: Int,
    val message: ByteArray,
    val elapsedMs: Long,
    val peakMemory: Long,
    val outputLines: Int
)

/** Прямые вызовы libeclipse.so. */
object LuauNative {
    external fun compileCheck(source: ByteArray, chunk: ByteArray): ByteArray
    external fun run(
        source: ByteArray, chunk: ByteArray, timeLimitMs: Long, memoryLimit: Long, maxLines: Int,
        allowOs: Boolean, allowDebug: Boolean, allowWait: Boolean, listener: OutputListener
    ): NativeResult
    external fun cancel()
    external fun version(): String
}

enum class RunStatus(val code: Int, val title: String) {
    OK(0, "Успешно"),
    RUNTIME_ERROR(1, "Ошибка выполнения"),
    TIMEOUT(2, "Превышен лимит времени"),
    CANCELLED(3, "Остановлено"),
    OUT_OF_MEMORY(4, "Превышен лимит памяти"),
    COMPILE_ERROR(5, "Синтаксическая ошибка"),
    OUTPUT_LIMIT(6, "Слишком много вывода"),
    UNAVAILABLE(-1, "Рантайм недоступен");

    companion object {
        fun of(code: Int?): RunStatus? = entries.firstOrNull { it.code == code }
    }
}

data class RunConfig(
    val timeLimitMs: Long,
    val memoryLimitBytes: Long,
    val maxOutputLines: Int = 5000,
    val allowOs: Boolean,
    val allowDebug: Boolean,
    val allowWait: Boolean
)

data class RunOutcome(
    val status: RunStatus,
    val message: String,
    val elapsedMs: Long,
    val peakMemory: Long,
    val outputLines: Int
)

/**
 * Изолированный рантайм Luau. Скрипт выполняется в отдельном состоянии VM с песочницей,
 * лимитами времени и памяти. Одновременно — один запуск (остальные ждут).
 */
object LuauRuntime {
    val available: Boolean = runCatching { System.loadLibrary("eclipse") }.isSuccess
    private val mutex = Mutex()

    val version: String get() = if (available) runCatching { LuauNative.version() }.getOrDefault("?") else "—"

    /** null — синтаксис в порядке, иначе текст ошибки «:строка: сообщение». */
    suspend fun check(source: String, chunk: String): String? = withContext(Dispatchers.Default) {
        if (!available) return@withContext "рантайм не загружен"
        val err = LuauNative.compileCheck(source.toByteArray(), chunk.toByteArray())
        if (err.isEmpty()) null else String(err, Charsets.UTF_8)
    }

    suspend fun run(source: String, chunk: String, config: RunConfig, output: (Int, String) -> Unit): RunOutcome =
        mutex.withLock {
            withContext(Dispatchers.IO) {
                if (!available) return@withContext RunOutcome(RunStatus.UNAVAILABLE, "Библиотека рантайма не загрузилась на этом устройстве", 0, 0, 0)
                val r = LuauNative.run(
                    source.toByteArray(), chunk.toByteArray(), config.timeLimitMs, config.memoryLimitBytes,
                    config.maxOutputLines, config.allowOs, config.allowDebug, config.allowWait
                ) { level, bytes -> output(level, String(bytes, Charsets.UTF_8)) }
                RunOutcome(
                    RunStatus.of(r.status) ?: RunStatus.RUNTIME_ERROR,
                    String(r.message, Charsets.UTF_8), r.elapsedMs, r.peakMemory, r.outputLines
                )
            }
        }

    fun cancel() {
        if (available) LuauNative.cancel()
    }
}
