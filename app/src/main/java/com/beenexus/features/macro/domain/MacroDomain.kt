package com.beenexus.features.macro.domain

import java.util.Locale
import kotlin.math.roundToLong

/** Направление джойстика (относительно камеры в игре). */
enum class Dir(val code: String, val dx: Float, val dy: Float, val label: String) {
    UP("U", 0f, -1f, "↑"), DOWN("D", 0f, 1f, "↓"), LEFT("L", -1f, 0f, "←"), RIGHT("R", 1f, 0f, "→"),
    UP_LEFT("UL", -0.7071f, -0.7071f, "↖"), UP_RIGHT("UR", 0.7071f, -0.7071f, "↗"),
    DOWN_LEFT("DL", -0.7071f, 0.7071f, "↙"), DOWN_RIGHT("DR", 0.7071f, 0.7071f, "↘");

    companion object {
        fun fromCode(c: String): Dir? = entries.firstOrNull { it.code.equals(c, ignoreCase = true) }
    }
}

/** Действие в маршруте. CANNON — нажать кнопку действия у пушки и лететь (дальше шаги руления). */
enum class RouteAction(val code: String) { CANNON("C") }

/** Шаг движения: направление (null — стоять), длительность, прыжок в начале шага, действие. */
data class Move(val dir: Dir?, val ms: Long, val jump: Boolean = false, val action: RouteAction? = null)

enum class GatherPattern(val title: String) {
    SNAKE("Змейка"), SQUARE("Квадрат"), CIRCLE("Круг"), LINES("Линии")
}

/**
 * Узоры сбора внутри поля. Каждый узор сбалансирован: сумма движений в противоположные стороны
 * одинакова, поэтому персонаж возвращается примерно в исходную точку и не уходит с поля.
 */
object Patterns {
    fun build(p: GatherPattern, size: Float): List<Move> {
        val k = size.coerceIn(0.4f, 2.5f)
        fun ms(base: Int) = (base * k).roundToLong()
        return when (p) {
            GatherPattern.SNAKE -> {
                val w = ms(1500); val s = ms(350)
                listOf(Move(Dir.RIGHT, w), Move(Dir.UP, s), Move(Dir.LEFT, w), Move(Dir.UP, s),
                    Move(Dir.RIGHT, w), Move(Dir.UP, s), Move(Dir.LEFT, w), Move(Dir.DOWN, s * 3))
            }
            GatherPattern.SQUARE -> {
                val a = ms(1200)
                listOf(Move(Dir.UP, a), Move(Dir.RIGHT, a), Move(Dir.DOWN, a), Move(Dir.LEFT, a))
            }
            GatherPattern.CIRCLE -> {
                val a = ms(450)
                listOf(Dir.UP, Dir.UP_RIGHT, Dir.RIGHT, Dir.DOWN_RIGHT, Dir.DOWN, Dir.DOWN_LEFT, Dir.LEFT, Dir.UP_LEFT).map { Move(it, a) }
            }
            GatherPattern.LINES -> {
                val a = ms(1100); val s = ms(400)
                listOf(Move(Dir.UP, a), Move(Dir.DOWN, a), Move(Dir.RIGHT, s), Move(Dir.UP, a), Move(Dir.DOWN, a), Move(Dir.LEFT, s))
            }
        }
    }

    /**
     * Поиск улья по спирали: шаги растут (1, 1, 2, 2, 3, 3…) с поворотом направо.
     * После каждого шага макрос проверяет, видна ли надпись «Make Honey».
     */
    fun searchSpiral(stepMs: Long, steps: Int): List<Move> {
        val dirs = listOf(Dir.RIGHT, Dir.UP, Dir.LEFT, Dir.DOWN)
        return (0 until steps).map { i -> Move(dirs[i % 4], stepMs * (i / 2 + 1)) }
    }

    /**
     * Расстановка спринклеров: ставим первый, затем отходим и ставим следующие,
     * в конце возвращаемся в центр. null в списке — момент «поставить спринклер».
     */
    fun sprinklerLayout(count: Int, spacingMs: Long): List<Move?> {
        if (count <= 0) return emptyList()
        val out = mutableListOf<Move?>(null)
        val dirs = listOf(Dir.RIGHT, Dir.UP, Dir.LEFT)
        val back = mutableListOf<Move>()
        for (i in 1 until count.coerceAtMost(4)) {
            val d = dirs[i - 1]
            out += Move(d, spacingMs)
            out += null
            back += Move(RouteParser.opposite(d), spacingMs)
        }
        out.addAll(back.reversed())
        return out
    }

    /** Смещение узора (в «секундах движения» по осям) — для теста сбалансированности. */
    fun drift(moves: List<Move>): Pair<Double, Double> =
        moves.fold(0.0 to 0.0) { (x, y), m -> if (m.dir == null) x to y else (x + m.dir.dx * m.ms / 1000.0) to (y + m.dir.dy * m.ms / 1000.0) }
}

/**
 * Маршрут одной строкой: «U:2.5, UR:1.2, J, R:0.8, W:1».
 * U/D/L/R/UL/UR/DL/DR — направление и секунды; J — прыжок (добавляется к следующему шагу); W — ожидание.
 * Можно «J+U:1.5» — прыжок и движение вверх.
 */
object RouteParser {
    data class Result(val moves: List<Move>, val errors: List<String>)

    fun parse(text: String): Result {
        val moves = mutableListOf<Move>()
        val errors = mutableListOf<String>()
        var pendingJump = false
        text.split(',', ';', '\n').map { it.trim() }.filter { it.isNotEmpty() }.forEach { raw ->
            var token = raw.uppercase(Locale.ROOT).replace(" ", "")
            var jump = pendingJump
            if (token.startsWith("J+")) { jump = true; token = token.removePrefix("J+") }
            if (token == "J") { pendingJump = true; return@forEach }
            if (token == "C" || token.startsWith("C:")) {
                val wait = token.substringAfter(':', "1.5").replace(',', '.').toDoubleOrNull()?.coerceIn(0.0, 10.0)
                if (wait == null) { errors += raw; return@forEach }
                moves += Move(null, (wait * 1000).roundToLong(), jump, RouteAction.CANNON)
                pendingJump = false
                return@forEach
            }
            val parts = token.split(':')
            val secs = parts.getOrNull(1)?.replace(',', '.')?.toDoubleOrNull()
            if (parts.size != 2 || secs == null || secs <= 0 || secs > 30) { errors += raw; return@forEach }
            val ms = (secs * 1000).roundToLong()
            when {
                parts[0] == "W" -> moves += Move(null, ms, jump)
                Dir.fromCode(parts[0]) != null -> moves += Move(Dir.fromCode(parts[0]), ms, jump)
                else -> { errors += raw; return@forEach }
            }
            pendingJump = false
        }
        if (pendingJump) moves += Move(null, 300, true)
        return Result(moves, errors)
    }

    fun format(moves: List<Move>): String = moves.joinToString(", ") { m ->
        val code = if (m.action == RouteAction.CANNON) "C" else m.dir?.code ?: "W"
        (if (m.jump) "J+" else "") + code + ":" + String.format(Locale.US, "%.1f", m.ms / 1000.0).removeSuffix(".0")
    }

    fun totalMs(moves: List<Move>): Long = moves.sumOf { it.ms }

    /** Обратный путь: шаги в обратном порядке и противоположных направлениях (без Reset). */
    fun reverse(moves: List<Move>): List<Move> = moves.reversed().map { m -> m.copy(dir = m.dir?.let { opposite(it) }) }

    /** Маршрут с пушкой нельзя пройти задом наперёд — нужен отдельный путь к улью. */
    fun reversible(moves: List<Move>): Boolean = moves.none { it.action != null }

    fun opposite(d: Dir): Dir = when (d) {
        Dir.UP -> Dir.DOWN; Dir.DOWN -> Dir.UP; Dir.LEFT -> Dir.RIGHT; Dir.RIGHT -> Dir.LEFT
        Dir.UP_LEFT -> Dir.DOWN_RIGHT; Dir.DOWN_RIGHT -> Dir.UP_LEFT
        Dir.UP_RIGHT -> Dir.DOWN_LEFT; Dir.DOWN_LEFT -> Dir.UP_RIGHT
    }
}

/** Точки калибровки (доли ширины/высоты экрана в горизонтальной ориентации игры). */
enum class CalPoint(val title: String, val hint: String, val required: Boolean) {
    JOYSTICK("Джойстик", "Место слева внизу, где ты держишь палец для ходьбы", true),
    TAP_AREA("Зона взмахов", "Пустое место справа, тап по нему = взмах инструментом", true),
    JUMP("Прыжок", "Кнопка прыжка справа внизу", false),
    MAKE_HONEY("Кнопка действия", "Кнопка внизу по центру: Make Honey у улья, выстрел у пушки", true),
    SPRINKLER("Слот спринклера", "Слот хотбара, где лежит спринклер", false)
}

data class NPoint(val x: Float, val y: Float)

enum class MacroMode(val title: String) {
    FULL("Полный цикл"), GATHER_ONLY("Только сбор")
}

data class MacroConfig(
    val points: Map<CalPoint, NPoint> = emptyMap(),
    val pattern: GatherPattern = GatherPattern.SNAKE,
    val size: Float = 1f,
    val tapIntervalMs: Long = 300,
    val convertAt: Double = 0.95,
    val maxGatherMinutes: Int = 15,
    val respawnWaitMs: Long = 8_000,
    val convertTimeoutSec: Int = 240,
    val mode: MacroMode = MacroMode.FULL,
    /** null — поле выбирает Adaptive Smart Farm (если для него задан маршрут). */
    val fixedField: String? = null,
    /** Сколько спринклеров ставить по прибытии на поле (0 — не ставить). */
    val sprinklers: Int = 0,
    /** Маршрут «улей → поле». */
    val routes: Map<String, String> = emptyMap(),
    /** Необязательный маршрут «поле → улей»; если пусто — обратный к маршруту на поле. */
    val returnRoutes: Map<String, String> = emptyMap()
) {
    val missingPoints: List<CalPoint>
        get() = (CalPoint.entries.filter { it.required && it !in points }
            .filter { mode == MacroMode.FULL || it == CalPoint.JOYSTICK || it == CalPoint.TAP_AREA } +
            listOfNotNull(CalPoint.SPRINKLER.takeIf { sprinklers > 0 && it !in points })).distinct()

    fun route(fieldId: String): List<Move>? = routes[fieldId]?.let { RouteParser.parse(it).moves.takeIf { m -> m.isNotEmpty() } }

    fun returnRoute(fieldId: String): List<Move>? =
        returnRoutes[fieldId]?.let { RouteParser.parse(it).moves.takeIf { m -> m.isNotEmpty() } }
            ?: route(fieldId)?.takeIf { RouteParser.reversible(it) }?.let { RouteParser.reverse(it) }

    /** Компактное хранение в DataStore (строка «ключ=значение» по строкам). */
    fun encode(): String = buildString {
        points.forEach { (k, v) -> appendLine("p.${k.name}=${v.x},${v.y}") }
        appendLine("pattern=${pattern.name}")
        appendLine("size=$size")
        appendLine("tap=$tapIntervalMs")
        appendLine("convertAt=$convertAt")
        appendLine("maxGather=$maxGatherMinutes")
        appendLine("respawn=$respawnWaitMs")
        appendLine("convertTimeout=$convertTimeoutSec")
        appendLine("mode=${mode.name}")
        fixedField?.let { appendLine("field=$it") }
        appendLine("sprinklers=$sprinklers")
        routes.forEach { (f, r) -> appendLine("r.$f=${r.replace('\n', ',')}") }
        returnRoutes.forEach { (f, r) -> appendLine("b.$f=${r.replace('\n', ',')}") }
    }

    companion object {
        fun decode(text: String?): MacroConfig {
            if (text.isNullOrBlank()) return MacroConfig()
            val map = text.lines().mapNotNull { l -> l.indexOf('=').takeIf { it > 0 }?.let { l.substring(0, it) to l.substring(it + 1) } }
            val kv = map.toMap()
            val points = map.filter { it.first.startsWith("p.") }.mapNotNull { (k, v) ->
                val cp = CalPoint.entries.firstOrNull { it.name == k.removePrefix("p.") } ?: return@mapNotNull null
                val xy = v.split(',').mapNotNull { it.toFloatOrNull() }
                if (xy.size == 2) cp to NPoint(xy[0].coerceIn(0f, 1f), xy[1].coerceIn(0f, 1f)) else null
            }.toMap()
            val routes = map.filter { it.first.startsWith("r.") }.associate { (k, v) -> k.removePrefix("r.") to v }
            val back = map.filter { it.first.startsWith("b.") }.associate { (k, v) -> k.removePrefix("b.") to v }
            val d = MacroConfig()
            return MacroConfig(
                points = points,
                pattern = GatherPattern.entries.firstOrNull { it.name == kv["pattern"] } ?: d.pattern,
                size = kv["size"]?.toFloatOrNull() ?: d.size,
                tapIntervalMs = kv["tap"]?.toLongOrNull()?.coerceIn(120, 2_000) ?: d.tapIntervalMs,
                convertAt = kv["convertAt"]?.toDoubleOrNull()?.coerceIn(0.5, 1.0) ?: d.convertAt,
                maxGatherMinutes = kv["maxGather"]?.toIntOrNull()?.coerceIn(1, 120) ?: d.maxGatherMinutes,
                respawnWaitMs = kv["respawn"]?.toLongOrNull()?.coerceIn(3_000, 30_000) ?: d.respawnWaitMs,
                convertTimeoutSec = kv["convertTimeout"]?.toIntOrNull()?.coerceIn(30, 900) ?: d.convertTimeoutSec,
                mode = MacroMode.entries.firstOrNull { it.name == kv["mode"] } ?: d.mode,
                fixedField = kv["field"],
                sprinklers = kv["sprinklers"]?.toIntOrNull()?.coerceIn(0, 4) ?: 0,
                routes = routes,
                returnRoutes = back
            )
        }
    }
}

/** Решения макроса по прочитанному HUD. Чистая логика — покрыта тестами. */
object MacroBrain {
    sealed interface GatherDecision {
        data object Continue : GatherDecision
        data class Convert(val reason: String) : GatherDecision
        data class Stop(val reason: String) : GatherDecision
    }

    fun afterGatherStep(fill: Double?, missedReads: Int, gatherMs: Long, cfg: MacroConfig): GatherDecision = when {
        missedReads >= MAX_MISSED_READS ->
            GatherDecision.Stop("HUD игры не виден $missedReads раз подряд — возможно, открыто меню или игра закрыта")
        cfg.mode == MacroMode.GATHER_ONLY -> GatherDecision.Continue
        fill != null && fill >= cfg.convertAt -> GatherDecision.Convert("рюкзак ${(fill * 100).toInt()}%")
        gatherMs >= cfg.maxGatherMinutes * 60_000L -> GatherDecision.Convert("прошло ${cfg.maxGatherMinutes} мин сбора")
        else -> GatherDecision.Continue
    }

    /**
     * Дошёл ли персонаж до улья: после «Make Honey» пыльца должна начать уменьшаться.
     * Если за [HIVE_CHECK_MS] не уменьшилась — макрос останавливается, а не бродит вслепую.
     */
    fun reachedHive(fillBefore: Double?, fillNow: Double?): Boolean? {
        if (fillBefore == null || fillNow == null) return null
        return fillNow < fillBefore - 0.01 || fillNow <= 0.02
    }

    const val HIVE_CHECK_MS = 12_000L

    /** Конвертация закончена: пыльца почти на нуле (или вышло время ожидания). */
    fun convertFinished(fill: Double?, waitedMs: Long, cfg: MacroConfig): Boolean =
        (fill != null && fill <= 0.02) || waitedMs >= cfg.convertTimeoutSec * 1000L

    const val MAX_MISSED_READS = 8
}
