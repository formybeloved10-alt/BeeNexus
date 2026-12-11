package com.eclipse.core.repo

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import com.eclipse.core.db.LogDao
import com.eclipse.core.db.LogEntity
import com.eclipse.core.db.ScriptDao
import com.eclipse.core.db.ScriptEntity
import com.eclipse.core.prefs.SettingsRepository
import com.eclipse.core.runtime.LuauRuntime
import com.eclipse.core.runtime.RunConfig
import com.eclipse.core.runtime.RunOutcome
import com.eclipse.core.runtime.RunStatus
import com.eclipse.domain.ScriptNames
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentLinkedQueue

val DEFAULT_CATEGORIES = listOf("Утилиты", "Игровые", "Тесты", "Библиотеки", "Другое")

object Templates {
    val EMPTY = "-- Новый скрипт ECLIPSE\n\n"
    val HELLO = """
        -- Добро пожаловать в ECLIPSE
        -- Скрипты выполняются локально во встроенном Luau, без связи с играми.

        local function greet(name: string): string
            return `Привет, {name}!`
        end

        print(greet("ECLIPSE"))

        local squares = {}
        for i = 1, 5 do
            squares[i] = i * i
        end
        print("Квадраты:", table.concat(squares, ", "))

        warn("Это предупреждение — оно будет жёлтым в консоли")
    """.trimIndent() + "\n"
    val TIMER = """
        -- Пример с ожиданием: wait() учитывается в лимите времени
        for i = 3, 1, -1 do
            print("Старт через", i)
            task.wait(0.5)
        end
        print("Готово! os.clock() =", os.clock())
    """.trimIndent() + "\n"
}

class ScriptRepository(private val dao: ScriptDao) {
    val all: Flow<List<ScriptEntity>> = dao.observeAll()
    fun observe(id: Long): Flow<ScriptEntity?> = dao.observe(id)
    suspend fun get(id: Long) = dao.get(id)
    suspend fun count() = dao.count()

    suspend fun create(name: String, content: String = Templates.EMPTY, category: String = "Другое", source: String = "Создан в ECLIPSE"): Long {
        val unique = ScriptNames.unique(ScriptNames.sanitize(name), dao.names())
        return dao.insert(ScriptEntity(name = unique, content = content, category = category, source = source))
    }

    suspend fun saveContent(id: Long, content: String) = dao.saveContent(id, content, System.currentTimeMillis())

    /** Переименование: имя очищается и делается уникальным. Возвращает итоговое имя. */
    suspend fun rename(script: ScriptEntity, newName: String): String {
        val clean = ScriptNames.sanitize(newName)
        if (clean.equals(script.name, ignoreCase = false)) return clean
        val unique = ScriptNames.unique(clean, dao.names().filter { it != script.name })
        dao.update(script.copy(name = unique, updatedAt = System.currentTimeMillis()))
        return unique
    }

    suspend fun setCategory(script: ScriptEntity, category: String) =
        dao.update(script.copy(category = category.trim().ifBlank { "Другое" }.take(24)))

    suspend fun setFavorite(id: Long, favorite: Boolean) = dao.setFavorite(id, favorite)
    suspend fun delete(script: ScriptEntity) = dao.delete(script)
    suspend fun duplicate(script: ScriptEntity): Long =
        create(script.name, script.content, script.category, "Копия «${script.name}»")
    suspend fun markRun(id: Long, status: RunStatus) = dao.setRun(id, status.code, System.currentTimeMillis())

    /**
     * Импорт .lua / .luau через системный выбор файлов. Возвращает (импортировано, пропущено с причинами).
     */
    suspend fun import(resolver: ContentResolver, uris: List<Uri>): Pair<List<Long>, List<String>> = withContext(Dispatchers.IO) {
        val ok = mutableListOf<Long>()
        val skipped = mutableListOf<String>()
        for (uri in uris) {
            val name = displayName(resolver, uri) ?: uri.lastPathSegment ?: "script.luau"
            if (!ScriptNames.isScriptFile(name)) { skipped += "$name — не .lua/.luau"; continue }
            val bytes = runCatching { resolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
            when {
                bytes == null -> skipped += "$name — не удалось прочитать"
                bytes.size > MAX_IMPORT_BYTES -> skipped += "$name — больше 2 МБ"
                else -> ok += create(name, String(bytes, Charsets.UTF_8).replace("\r\n", "\n"), "Другое", "Импортирован из файла")
            }
        }
        ok to skipped
    }

    private fun displayName(resolver: ContentResolver, uri: Uri): String? = runCatching {
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    companion object {
        const val MAX_IMPORT_BYTES = 2 * 1024 * 1024
    }
}

enum class LogLevel(val code: Int, val title: String) {
    INFO(0, "Инфо"), WARN(1, "Предупреждения"), ERROR(2, "Ошибки"), SYSTEM(3, "Система");

    companion object {
        fun of(code: Int) = entries.firstOrNull { it.code == code } ?: INFO
    }
}

/** Консоль: вывод копится в очереди и пишется в базу пачками, чтобы print в цикле не тормозил UI. */
class ConsoleRepository(private val dao: LogDao, private val scope: CoroutineScope) {
    val logs: Flow<List<LogEntity>> = dao.observe(MAX_LOGS)
    private val queue = ConcurrentLinkedQueue<LogEntity>()
    private var flushJob: Job? = null

    fun log(level: LogLevel, message: String, source: String = "") {
        queue += LogEntity(level = level.code, message = message.take(MAX_MESSAGE), source = source)
        scheduleFlush()
    }

    @Synchronized
    private fun scheduleFlush() {
        if (flushJob?.isActive == true) return
        flushJob = scope.launch(Dispatchers.IO) {
            delay(120)
            flush()
        }
    }

    suspend fun flush() {
        val batch = ArrayList<LogEntity>()
        while (true) batch += queue.poll() ?: break
        if (batch.isNotEmpty()) {
            dao.insertAll(batch)
            dao.trim(MAX_LOGS)
        }
    }

    suspend fun clear() {
        queue.clear()
        dao.clear()
    }

    companion object {
        const val MAX_LOGS = 3000
        const val MAX_MESSAGE = 4000
    }
}

data class RunState(
    val running: Boolean = false,
    val scriptId: Long? = null,
    val scriptName: String = "",
    val startedAt: Long = 0,
    val last: RunOutcome? = null,
    val lastScriptName: String = ""
)

/** Запуск скриптов: вывод — в консоль, итог — в состояние и в карточку скрипта. */
class ScriptRunner(
    private val scripts: ScriptRepository,
    private val console: ConsoleRepository,
    private val settings: SettingsRepository,
    private val scope: CoroutineScope
) {
    private val _state = MutableStateFlow(RunState())
    val state: StateFlow<RunState> = _state.asStateFlow()
    private var job: Job? = null

    fun run(id: Long?, name: String, source: String) {
        if (_state.value.running) return
        job = scope.launch {
            val s = settings.settings.first()
            if (s.clearConsoleOnRun) console.clear()
            _state.update { it.copy(running = true, scriptId = id, scriptName = name, startedAt = System.currentTimeMillis()) }
            console.log(LogLevel.SYSTEM, "▶ Запуск $name", name)
            val config = RunConfig(
                timeLimitMs = s.timeLimitSec * 1000L,
                memoryLimitBytes = s.memoryLimitMb * 1024L * 1024L,
                allowOs = s.allowOs, allowDebug = s.allowDebug, allowWait = s.allowWait
            )
            val outcome = LuauRuntime.run(source, name, config) { level, text ->
                console.log(LogLevel.of(level), text, name)
            }
            when (outcome.status) {
                RunStatus.OK -> console.log(LogLevel.SYSTEM, "■ Готово за ${outcome.elapsedMs} мс · память до ${outcome.peakMemory / 1024} КБ", name)
                else -> console.log(LogLevel.ERROR, "${outcome.status.title}: ${outcome.message}", name)
            }
            if (id != null) scripts.markRun(id, outcome.status)
            console.flush()
            _state.update { it.copy(running = false, last = outcome, lastScriptName = name) }
        }
    }

    fun stop() {
        LuauRuntime.cancel()
    }
}
