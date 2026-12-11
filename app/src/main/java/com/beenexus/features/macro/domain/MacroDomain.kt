package com.beenexus.features.macro.domain

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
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

/**
 * Действие в маршруте.
 * CANNON («C») — нажать кнопку действия у пушки и подождать; AT_CANNON («CANNON») — подойти от рампы к красной пушке
 * и убедиться, что она рядом; FIND_HIVE («HIVE») — идти влево вдоль ульев, пока не появится «Make Honey».
 */
enum class RouteAction(val code: String) { CANNON("C"), AT_CANNON("CANNON"), FIND_HIVE("HIVE") }

/**
 * Шаг движения: направление (null — стоять), длительность, действие.
 * [jumps] — сколько раз нажать прыжок в начале шага (2 — раскрыть парашют), [press] — нажать кнопку действия в начале шага.
 */
data class Move(
    val dir: Dir?,
    val ms: Long,
    val jump: Boolean = false,
    val action: RouteAction? = null,
    val jumps: Int = if (jump) 1 else 0,
    val press: Boolean = false
)

enum class GatherPattern(val title: String) {
    SNAKE("Змейка"), SQUARE("Квадрат"), CIRCLE("Круг"), LINES("Линии")
}

/**
 * Узоры сбора внутри поля. Каждый узор сбалансирован: сумма движений в противоположные стороны
 * одинакова, поэтому персонаж возвращается примерно в исходную точку и не уходит с поля.
 */
object Patterns {
    /**
     * Узор в плитках (как в Natro), время считается по скорости персонажа — при любой скорости
     * узор покрывает одну и ту же площадь поля. [size] 1.0 ≈ большая часть обычного поля.
     */
    fun build(p: GatherPattern, size: Float, speed: Double = RouteParser.DEFAULT_SPEED): List<Move> {
        val k = size.coerceIn(0.4f, 2.5f)
        fun ms(tiles: Double) = RouteParser.tilesToMs(tiles * k, speed)
        return when (p) {
            GatherPattern.SNAKE -> {
                // Змейка: 6 проходов поперёк поля со сдвигом, потом назад к началу — «вспахивает» полосу целиком.
                val w = ms(14.0); val s = ms(2.5)
                listOf(Move(Dir.RIGHT, w), Move(Dir.UP, s), Move(Dir.LEFT, w), Move(Dir.UP, s),
                    Move(Dir.RIGHT, w), Move(Dir.UP, s), Move(Dir.LEFT, w), Move(Dir.UP, s),
                    Move(Dir.RIGHT, w), Move(Dir.UP, s), Move(Dir.LEFT, w), Move(Dir.DOWN, s * 5))
            }
            GatherPattern.SQUARE -> {
                val a = ms(10.0)
                listOf(Move(Dir.UP, a), Move(Dir.RIGHT, a), Move(Dir.DOWN, a), Move(Dir.LEFT, a))
            }
            GatherPattern.CIRCLE -> {
                val a = ms(3.5)
                listOf(Dir.UP, Dir.UP_RIGHT, Dir.RIGHT, Dir.DOWN_RIGHT, Dir.DOWN, Dir.DOWN_LEFT, Dir.LEFT, Dir.UP_LEFT).map { Move(it, a) }
            }
            GatherPattern.LINES -> {
                val a = ms(12.0); val s = ms(3.0)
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
 * U/D/L/R/UL/UR/DL/DR — направление и секунды; «R@9.2» — направление и плитки (время по скорости персонажа);
 * J — прыжок, J2 — двойной прыжок (парашют), E — кнопка действия (добавляются к следующему шагу); W — ожидание;
 * C — выстрел из пушки; RAMP — от улья к рампе; CANNON — подойти к пушке; HIVE — найти свой улей.
 * Можно «J+U:1.5» — прыжок и движение вверх, «E+R:0.6» — выстрел и руление вправо.
 */
object RouteParser {
    data class Result(val moves: List<Move>, val errors: List<String>)

    /** Natro: одна плитка = 4 «стада»; время = плитки × 4000 / скорость (мс). */
    fun tilesToMs(tiles: Double, speed: Double): Long = (tiles * 4000.0 / speed.coerceIn(MIN_SPEED, MAX_SPEED)).roundToLong()

    /** От улья к рампе: прижаться к улью и пройти вправо мимо ульев с меньшими номерами. */
    fun ramp(hiveSlot: Int, speed: Double): List<Move> = listOf(
        Move(Dir.UP, tilesToMs(5.0, speed)),
        Move(Dir.RIGHT, tilesToMs(9.2 * hiveSlot.coerceIn(1, 6) - 4, speed))
    )

    fun parse(text: String, speed: Double = DEFAULT_SPEED, hiveSlot: Int = 1): Result {
        val moves = mutableListOf<Move>()
        val errors = mutableListOf<String>()
        var pendingJumps = 0
        var pendingPress = false
        fun add(m: Move) {
            moves += m.copy(jumps = m.jumps + pendingJumps, jump = m.jump || pendingJumps > 0, press = m.press || pendingPress)
            pendingJumps = 0; pendingPress = false
        }
        text.split(',', ';', '\n').map { it.trim() }.filter { it.isNotEmpty() }.forEach { raw ->
            val parts0 = raw.uppercase(Locale.ROOT).replace(" ", "").split('+')
            // Префиксы: J, J2, E
            for (p in parts0.dropLast(1)) {
                when {
                    p == "E" -> pendingPress = true
                    p.matches(Regex("J\\d?")) -> pendingJumps += p.drop(1).toIntOrNull() ?: 1
                    else -> { errors += raw; return@forEach }
                }
            }
            val token = parts0.last()
            when {
                token == "E" -> { pendingPress = true; return@forEach }
                token.matches(Regex("J\\d?")) -> { pendingJumps += token.drop(1).toIntOrNull() ?: 1; return@forEach }
                token == "RAMP" -> {
                    val r = ramp(hiveSlot, speed)
                    add(r[0]); moves += r[1]
                    return@forEach
                }
                token == RouteAction.AT_CANNON.code -> { add(Move(null, 0, action = RouteAction.AT_CANNON)); return@forEach }
                token == RouteAction.FIND_HIVE.code -> { add(Move(null, 0, action = RouteAction.FIND_HIVE)); return@forEach }
                token == "C" || token.startsWith("C:") -> {
                    val wait = token.substringAfter(':', "1.5").replace(',', '.').toDoubleOrNull()?.coerceIn(0.0, 10.0)
                    if (wait == null) { errors += raw; return@forEach }
                    add(Move(null, (wait * 1000).roundToLong(), action = RouteAction.CANNON))
                    return@forEach
                }
            }
            val tiles = token.contains('@')
            val parts = token.split(':', '@')
            val value = parts.getOrNull(1)?.replace(',', '.')?.toDoubleOrNull()
            val max = if (tiles) MAX_TILES else 30.0
            if (parts.size != 2 || value == null || value <= 0 || value > max) { errors += raw; return@forEach }
            val ms = if (tiles) tilesToMs(value, speed) else (value * 1000).roundToLong()
            when {
                parts[0] == "W" && !tiles -> add(Move(null, ms))
                Dir.fromCode(parts[0]) != null -> add(Move(Dir.fromCode(parts[0]), ms))
                else -> { errors += raw; return@forEach }
            }
        }
        if (pendingJumps > 0 || pendingPress) add(Move(null, 300))
        return Result(moves, errors)
    }

    fun format(moves: List<Move>): String = moves.joinToString(", ") { m ->
        val prefix = (if (m.press) "E+" else "") + when {
            m.jumps > 1 -> "J${m.jumps}+"
            m.jumps == 1 || m.jump -> "J+"
            else -> ""
        }
        when (m.action) {
            RouteAction.AT_CANNON, RouteAction.FIND_HIVE -> prefix + m.action.code
            else -> {
                val code = if (m.action == RouteAction.CANNON) "C" else m.dir?.code ?: "W"
                prefix + code + ":" + String.format(Locale.US, "%.1f", m.ms / 1000.0).removeSuffix(".0")
            }
        }
    }

    fun totalMs(moves: List<Move>): Long = moves.sumOf { it.ms }

    /** Обратный путь: шаги в обратном порядке и противоположных направлениях (без Reset). */
    fun reverse(moves: List<Move>): List<Move> = moves.reversed().map { m -> m.copy(dir = m.dir?.let { opposite(it) }) }

    /** Маршрут с пушкой или прыжками нельзя пройти задом наперёд — нужен отдельный путь к улью. */
    fun reversible(moves: List<Move>): Boolean = moves.none { it.action != null || it.press }

    const val DEFAULT_SPEED = 28.0
    const val MIN_SPEED = 10.0
    const val MAX_SPEED = 80.0
    const val MAX_TILES = 200.0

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
    JUMP("Прыжок", "Кнопка прыжка справа внизу (нужна для пушки и парашюта)", true),
    MAKE_HONEY("Кнопка действия", "Встань у улья, чтобы появилась кнопка Make Honey (сверху посередине), и нажми на неё", true),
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
    /** Свой маршрут «улей → поле» (если не задан — встроенный). */
    val routes: Map<String, String> = emptyMap(),
    /** Свой маршрут «поле → улей»; если пусто — обратный к своему маршруту на поле или встроенный. */
    val returnRoutes: Map<String, String> = emptyMap(),
    /** Номер улья: 1 — ближний к рампе и красной пушке. Уточняется автоматически на обратном пути. */
    val hiveSlot: Int = 1,
    /** Скорость персонажа (Movement Speed из статистики в игре, без бустов). */
    val speed: Double = RouteParser.DEFAULT_SPEED,
    /** Лететь из красной пушки, где можно (иначе пешком). */
    val useCannon: Boolean = true,
    /** Сколько пчёл в улье (от этого зависят доступные пушки на обратном пути). */
    val bees: Int = 25
) {
    val missingPoints: List<CalPoint>
        get() = (CalPoint.entries.filter { it.required && it !in points }
            .filter { mode == MacroMode.FULL || it == CalPoint.JOYSTICK || it == CalPoint.TAP_AREA } +
            listOfNotNull(CalPoint.SPRINKLER.takeIf { sprinklers > 0 && it !in points })).distinct()

    private fun parsed(text: String?): List<Move>? =
        text?.let { RouteParser.parse(it, speed, hiveSlot).moves.takeIf { m -> m.isNotEmpty() } }

    /** Маршрут на поле: свой, если задан, иначе встроенный. */
    fun route(fieldId: String): List<Move>? = parsed(routes[fieldId]) ?: parsed(BuiltInPaths.go(fieldId, useCannon))

    fun returnRoute(fieldId: String): List<Move>? =
        parsed(returnRoutes[fieldId])
            ?: parsed(routes[fieldId])?.takeIf { RouteParser.reversible(it) }?.let { RouteParser.reverse(it) }
            ?: parsed(BuiltInPaths.back(fieldId, useCannon, bees))

    fun hasRoute(fieldId: String): Boolean = routes.containsKey(fieldId) || BuiltInPaths.fields.containsKey(fieldId)

    /** Свой маршрут или встроенный — для подписи в интерфейсе. */
    fun routeSource(fieldId: String): String = when {
        routes.containsKey(fieldId) -> "свой"
        BuiltInPaths.fields.containsKey(fieldId) -> if (useCannon) "встроенный, пушка" else "встроенный, пешком"
        else -> "нет"
    }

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
        appendLine("slot=$hiveSlot")
        appendLine("speed=$speed")
        appendLine("cannon=$useCannon")
        appendLine("bees=$bees")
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
                returnRoutes = back,
                hiveSlot = kv["slot"]?.toIntOrNull()?.coerceIn(1, 6) ?: d.hiveSlot,
                speed = kv["speed"]?.toDoubleOrNull()?.coerceIn(RouteParser.MIN_SPEED, RouteParser.MAX_SPEED) ?: d.speed,
                useCannon = kv["cannon"]?.toBooleanStrictOrNull() ?: d.useCannon,
                bees = kv["bees"]?.toIntOrNull()?.coerceIn(0, 50) ?: d.bees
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

    /**
     * Номер улья по пройденному от рампы влево пути: улей N находится в 9.2·N − 4 плитках от рампы (как в Natro).
     * null — если путь не похож ни на один улей (персонаж, видимо, стоял не у рампы).
     */
    fun inferHiveSlot(tilesFromRamp: Double): Int? {
        val n = ((tilesFromRamp + 4) / 9.2).roundToInt()
        if (n !in 1..6) return null
        return n.takeIf { abs(9.2 * n - 4 - tilesFromRamp) <= 3.5 }
    }
}
