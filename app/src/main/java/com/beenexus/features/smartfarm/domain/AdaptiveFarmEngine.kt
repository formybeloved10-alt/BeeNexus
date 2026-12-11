package com.beenexus.features.smartfarm.domain

import com.beenexus.core.models.ActiveBoost
import com.beenexus.core.models.BeeRole
import com.beenexus.core.models.BeeType
import com.beenexus.core.models.FarmSession
import com.beenexus.core.models.Field
import com.beenexus.core.models.HiveBee
import com.beenexus.core.models.Item
import com.beenexus.core.models.ItemKind
import com.beenexus.core.models.ItemRarity
import com.beenexus.core.models.PlayerProfile
import com.beenexus.core.models.PollenColor
import com.beenexus.core.models.Quest
import com.beenexus.core.models.RouteEdge
import com.beenexus.core.models.Sticker
import com.beenexus.data.catalog.GameCatalog
import com.beenexus.features.autofly.domain.RouteFinder
import com.beenexus.features.autoitems.domain.BoostMode
import com.beenexus.features.bosshunter.domain.MobStatus
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Цель фарма, под которую выбирается поле. */
enum class FarmGoal(val title: String, val description: String) {
    AUTO("Авто", "Цель подбирается по текущей ситуации: задания, боссы, наклейки и мёд"),
    HONEY("Мёд", "Максимум мёда в час"),
    QUESTS("Задания", "Поля, которые быстрее закрывают активные задания"),
    BOSSES("Боссы", "Поля рядом с доступными мобами и боссами"),
    STICKERS("Наклейки", "Поля, где можно получить нужные наклейки");

    companion object {
        fun fromName(name: String?): FarmGoal = entries.firstOrNull { it.name == name } ?: AUTO
    }
}

/** Откуда взят прогноз. Порядок — от самого надёжного к отсутствию данных. */
enum class ForecastQuality(val title: String, val short: String) {
    MEASURED("Ваш замер на этом поле", "ЗАМЕР"),
    CALIBRATED("Оценка по вашим замерам с других полей", "ОЦЕНКА"),
    MODEL("Модель по скорости сбора и рюкзаку", "МОДЕЛЬ"),
    NONE("Недостаточно данных", "НЕТ ДАННЫХ")
}

data class HoneyForecast(
    val low: Double,
    val mid: Double,
    val high: Double,
    val quality: ForecastQuality,
    val basis: String
)

enum class DataNeed(val title: String) {
    HIVE("Состав улья"),
    HONEY_SESSION("Замер мёда за сессию"),
    POLLEN_RATE("Скорость сбора"),
    BAG_CAPACITY("Вместимость рюкзака"),
    CONVERT_RATE("Скорость конвертации"),
    TRAVEL("Время полёта до улья"),
    AMULETS("Амулеты"),
    SPECIALIZATION("Специализация улья")
}

data class DataRequest(val need: DataNeed, val text: String, val fieldId: String? = null)

/** Нормированные (0..1) компоненты итоговой оценки поля. */
data class GoalComponents(val honey: Double, val quests: Double, val bosses: Double, val stickers: Double)

data class GoalWeights(val honey: Double, val quests: Double, val bosses: Double, val stickers: Double) {
    fun describe(): String = buildList {
        add("мёд ${(honey * 100).roundToInt()}%")
        if (quests > 0) add("задания ${(quests * 100).roundToInt()}%")
        if (bosses > 0) add("боссы ${(bosses * 100).roundToInt()}%")
        if (stickers > 0) add("наклейки ${(stickers * 100).roundToInt()}%")
    }.joinToString(", ")
}

data class FieldForecast(
    val field: Field,
    val rank: Int,
    val score: Double,
    val scorePercent: Int,
    val honey: HoneyForecast?,
    /** Относительная продуктивность поля для улья (без заданий и бустов), с амулетами. */
    val productivityIndex: Double,
    val boostMultiplier: Double,
    val travelSeconds: Double?,
    val components: GoalComponents,
    val activities: List<String>,
    val reasons: List<String>,
    val locked: Boolean,
    val lockReason: String? = null
)

data class AdaptivePlan(
    val goal: FarmGoal,
    val weights: GoalWeights,
    val mode: BoostMode,
    val ranking: List<FieldForecast>,
    val missing: List<DataRequest>,
    val explanation: List<String>,
    val boostSuggestions: List<String>,
    val forecastsAvailable: Boolean,
    val measuredSessions: Int,
    val generatedAt: Long
) {
    val open: List<FieldForecast> get() = ranking.filter { !it.locked }
    val best: FieldForecast? get() = open.firstOrNull()
    val runnerUp: FieldForecast? get() = open.getOrNull(1)
}

data class AdaptiveInput(
    val hive: List<HiveBee>,
    val profile: PlayerProfile,
    val quests: List<Quest>,
    val activeBoosts: List<ActiveBoost>,
    val mobStatuses: List<MobStatus>,
    val stickers: List<Sticker>,
    val sessions: List<FarmSession>,
    val edges: List<RouteEdge>,
    val inventory: Map<String, Int>,
    val unavailableFields: Set<String>,
    val goal: FarmGoal,
    val mode: BoostMode,
    val now: Long
)

/** Агрегированный замер мёда/час на одном поле по сессиям игрока. */
data class FieldMeasurement(val perHour: Double, val hours: Double, val sessions: Int)

/**
 * ADAPTIVE SMART FARM AI.
 *
 * 1. Индекс продуктивности каждого поля под конкретный улей ([SmartFarmEngine]: цвета, уровни,
 *    специализация, доступ по числу пчёл) × амулеты.
 * 2. Прогноз мёда/час с явным источником: замер → калибровка по замерам → модель цикла
 *    «сбор → полёт → конвертация» → нет данных (числа не выдумываются).
 * 3. Итоговая оценка = взвешенная сумма мёда, заданий, боссов и наклеек под цель × штраф
 *    режима за полёт × надёжность данных (ECO).
 * 4. Объяснение лучшего выбора и список данных, которые повысят точность.
 *
 * Движок только считает. Игра не читается и не управляется.
 */
class AdaptiveFarmEngine(
    private val smartFarm: SmartFarmEngine = SmartFarmEngine(),
    private val beeLookup: (String) -> BeeType? = GameCatalog::bee,
    private val itemLookup: (String) -> Item? = GameCatalog::item,
    private val catalogItems: List<Item> = GameCatalog.items
) {

    data class Abilities(val converters: Int, val support: Int, val tokens: Int) {
        /** Условное ускорение конвертации: +5% за пчелу-конвертер, максимум +25% (оценка). */
        val convertSpeed: Double get() = 1.0 + min(converters * 0.05, 0.25)
    }

    fun abilities(hive: List<HiveBee>): Abilities {
        val types = hive.mapNotNull { beeLookup(it.typeId) }
        return Abilities(
            converters = types.count { BeeRole.CONVERT in it.roles },
            support = types.count { BeeRole.SUPPORT in it.roles },
            tokens = types.count { BeeRole.TOKEN in it.roles }
        )
    }

    fun amuletMultiplier(field: Field, profile: PlayerProfile): Double =
        1.0 + PollenColor.entries.sumOf { field.share(it) * profile.amulet(it).coerceIn(0.0, 200.0) } / 100.0

    /** Замеры по полям: только закрытые сессии ≥ 5 минут с мёдом в начале и в конце. Свежие весят больше. */
    fun measurements(sessions: List<FarmSession>, now: Long): Map<String, FieldMeasurement> =
        sessions.asSequence()
            .filter { !it.isOpen && it.fieldId != null && it.honeyGained != null }
            .filter { it.durationMs(it.endedAt ?: now) >= MIN_SESSION_MS }
            .groupBy { it.fieldId!! }
            .mapValues { (_, list) ->
                var weighted = 0.0
                var weights = 0.0
                var hours = 0.0
                list.forEach { s ->
                    val h = s.durationMs(s.endedAt ?: now) / 3_600_000.0
                    val ageDays = ((now - (s.endedAt ?: now)).coerceAtLeast(0)) / 86_400_000.0
                    val w = h * 0.5.pow(ageDays / HALF_LIFE_DAYS)
                    weighted += (s.honeyGained ?: 0) / h * w
                    weights += w
                    hours += h
                }
                FieldMeasurement(if (weights > 0) weighted / weights else 0.0, hours, list.size)
            }

    fun plan(input: AdaptiveInput): AdaptivePlan {
        val now = input.now
        val profile = input.profile
        val base = smartFarm.recommend(
            FarmContext(input.hive, profile.specialization, emptyList(), emptyList(), input.unavailableFields, now)
        )
        val open = base.filter { !it.locked }
        val finder = RouteFinder(input.edges)
        val ability = abilities(input.hive)
        val measured = measurements(input.sessions, now)
        val measuredSessions = measured.values.sumOf { it.sessions }

        val index = open.associate { it.field.id to it.score * amuletMultiplier(it.field, profile) }
        val boosts = open.associate { it.field.id to smartFarm.boostEffect(it.field, input.activeBoosts, now) }
        val travel = open.associate { it.field.id to finder.shortest(it.field.id, GameCatalog.HIVE_NODE)?.seconds }

        // Калибровка: сколько мёда/ч даёт единица индекса по вашим реальным замерам.
        val calib = measured.filter { (id, m) -> index[id] != null && index.getValue(id) > 0 && m.perHour > 0 }
        val kHours = calib.values.sumOf { it.hours }
        val k = if (kHours > 0) calib.entries.sumOf { (id, m) -> m.perHour / index.getValue(id) * m.hours } / kHours else null
        val kSessions = calib.values.sumOf { it.sessions }

        // Опорное поле для модели: где игрок, вероятно, мерил скорость сбора.
        val refId = input.sessions.firstOrNull { it.isOpen }?.fieldId
            ?: input.sessions.filter { !it.isOpen }.maxByOrNull { it.startedAt }?.fieldId
        val refIndex = refId?.let { index[it] } ?: index.values.sorted().let { if (it.isEmpty()) null else it[it.size / 2] }

        val forecasts: Map<String, HoneyForecast?> = open.associate { rec ->
            val id = rec.field.id
            rec.field.id to forecast(
                index.getValue(id), boosts.getValue(id).first, travel[id], measured[id], k, kSessions,
                refIndex, profile, ability
            )
        }
        val forecastsAvailable = open.isNotEmpty() && open.all { forecasts[it.field.id] != null }

        // ---- компоненты цели ----
        val honeyRaw = open.associate { rec ->
            val id = rec.field.id
            id to (forecasts[id]?.mid ?: (index.getValue(id) * boosts.getValue(id).first))
        }
        val questRaw = open.associate { it.field.id to questRelevance(it.field, input.quests) }
        val bossRaw = open.associate { it.field.id to bossRelevance(it.field, input.mobStatuses) }
        val stickerRaw = open.associate { it.field.id to stickerRelevance(it.field, input.stickers) }
        val hN = normalize(honeyRaw)
        val qN = normalize(questRaw)
        val bN = normalize(bossRaw)
        val sN = normalize(stickerRaw)
        val weights = weightsFor(input.goal, qN.values.any { it > 0 }, bN.values.any { it > 0 }, sN.values.any { it > 0 })

        val scored = open.map { rec ->
            val id = rec.field.id
            val comp = GoalComponents(hN.getValue(id), qN.getValue(id), bN.getValue(id), sN.getValue(id))
            var score = weights.honey * comp.honey + weights.quests * comp.quests +
                weights.bosses * comp.bosses + weights.stickers * comp.stickers
            val reasons = mutableListOf<String>()
            reasons += rec.reasons
            val am = amuletMultiplier(rec.field, profile)
            if (am > 1.0001) reasons += "Амулеты под цвета поля: ×${fmt(am)}"
            reasons += boosts.getValue(id).second
            val t = travel[id]
            val penalty = travelPenalty(input.mode, t)
            reasons += if (t != null) "Полёт до улья: ${t.roundToInt()} с (ваш замер)" else "Полёт до улья не замерен"
            if (penalty > 0) {
                score *= (1 - penalty)
                reasons += "Режим ${input.mode.title}: штраф за дальний полёт −${(penalty * 100).roundToInt()}%"
            }
            val f = forecasts[id]
            if (input.mode == BoostMode.ECO && f?.quality == ForecastQuality.MEASURED) {
                score *= 1.05
                reasons += "Режим ECO: проверенное вашими замерами поле +5%"
            }
            reasons += f?.basis ?: "Прогноз мёда невозможен — показан относительный индекс"
            Triple(rec, comp, score) to reasons
        }

        val topScore = scored.maxOfOrNull { it.first.third }?.takeIf { it > 0 } ?: 1.0
        val ranked = scored.sortedByDescending { it.first.third }.mapIndexed { i, (triple, reasons) ->
            val (rec, comp, score) = triple
            val id = rec.field.id
            FieldForecast(
                field = rec.field,
                rank = i + 1,
                score = score,
                scorePercent = (score / topScore * 100).roundToInt(),
                honey = forecasts[id],
                productivityIndex = index.getValue(id),
                boostMultiplier = boosts.getValue(id).first,
                travelSeconds = travel[id],
                components = comp,
                activities = activities(rec.field, input),
                reasons = reasons,
                locked = false
            )
        }
        val locked = base.filter { it.locked }.map {
            FieldForecast(it.field, 0, 0.0, 0, null, 0.0, 1.0, null, GoalComponents(0.0, 0.0, 0.0, 0.0),
                emptyList(), emptyList(), true, it.lockReason)
        }
        val ranking = ranked + locked.sortedBy { it.field.beeRequirement }

        val missing = missingData(input, measured, ranked)
        val suggestions = boostSuggestions(ranked.firstOrNull(), input)
        val explanation = explain(input, weights, ranked, forecastsAvailable, measured, ability, missing)

        return AdaptivePlan(
            goal = input.goal,
            weights = weights,
            mode = input.mode,
            ranking = ranking,
            missing = missing,
            explanation = explanation,
            boostSuggestions = suggestions,
            forecastsAvailable = forecastsAvailable,
            measuredSessions = measuredSessions,
            generatedAt = now
        )
    }

    // ---------------- прогноз ----------------

    private fun forecast(
        index: Double,
        boost: Double,
        travel: Double?,
        m: FieldMeasurement?,
        k: Double?,
        kSessions: Int,
        refIndex: Double?,
        profile: PlayerProfile,
        ability: Abilities
    ): HoneyForecast? {
        val boostNote = if (boost > 1.0001) " × активные бусты ×${fmt(boost)} (эффект — оценка)" else ""
        if (m != null && m.hours >= MIN_MEASURED_HOURS && m.perHour > 0) {
            val spread = max(0.10, 0.30 / sqrt(m.sessions.toDouble()))
            val mid = m.perHour * boost
            return HoneyForecast(mid * (1 - spread), mid, mid * (1 + spread), ForecastQuality.MEASURED,
                "Прогноз: среднее по ${m.sessions} сесс. (${fmt(m.hours)} ч) на этом поле$boostNote")
        }
        if (k != null && index > 0) {
            val spread = if (kSessions >= 3) 0.35 else 0.5
            val mid = k * index * boost
            return HoneyForecast(mid * (1 - spread), mid, mid * (1 + spread), ForecastQuality.CALIBRATED,
                "Прогноз: ваши замеры с других полей, пересчитанные по индексу продуктивности$boostNote")
        }
        val rate = profile.pollenPerSec?.takeIf { it > 0 }
        val cap = profile.bagCapacity?.takeIf { it > 0 }?.toDouble()
        if (rate != null && cap != null && index > 0 && refIndex != null && refIndex > 0) {
            val fieldRate = rate * index / refIndex
            val fill = cap / fieldRate
            val tr = travel ?: 0.0
            val conv = profile.convertPerSec?.takeIf { it > 0 }?.let { cap / (it * ability.convertSpeed) } ?: 0.0
            val mid = cap / (fill + 2 * tr + conv) * 3600 * boost
            var spread = 0.4
            val assumptions = mutableListOf("1 пыльца ≈ 1 мёд без бонусов конвертации")
            if (travel == null) { spread += 0.1; assumptions += "полёт не учтён" }
            if (profile.convertPerSec == null) { spread += 0.1; assumptions += "время конвертации не учтено" }
            return HoneyForecast(mid * (1 - spread), mid, mid * (1 + spread), ForecastQuality.MODEL,
                "Прогноз: модель цикла сбор → полёт → конвертация (${assumptions.joinToString(", ")})$boostNote")
        }
        return null
    }

    // ---------------- компоненты цели ----------------

    private fun questRelevance(field: Field, quests: List<Quest>): Double = quests.filter { !it.done }.sumOf { q ->
        val left = 1.0 - q.ratio
        val match = when {
            q.fieldId == field.id -> 1.0
            q.fieldId == null && q.colorRequirement != null -> field.share(q.colorRequirement)
            else -> 0.0
        }
        q.priority * left * match
    }

    private fun bossRelevance(field: Field, statuses: List<MobStatus>): Double = statuses
        .filter { it.ready && it.lastKill != null && it.mob.fieldId == field.id }
        .sumOf { 1.0 + min(it.respawnMinutes / 60.0, 48.0) / 12.0 }

    private fun stickerRelevance(field: Field, stickers: List<Sticker>): Double = stickers
        .filter { it.wanted && it.owned == 0 && it.routeNode == field.id }
        .sumOf { it.rarity.weight.toDouble() }

    private fun activities(field: Field, input: AdaptiveInput): List<String> = buildList {
        input.quests.filter { !it.done }.forEach { q ->
            if (q.fieldId == field.id) add("Задание «${q.title}» на этом поле")
            else if (q.fieldId == null && q.colorRequirement != null && field.dominantColor == q.colorRequirement)
                add("Задание «${q.title}»: ${q.colorRequirement.title.lowercase()} пыльца")
        }
        input.mobStatuses.filter { it.ready && it.lastKill != null && it.mob.fieldId == field.id }
            .forEach { add("${it.mob.name} доступен (по вашей отметке)") }
        input.stickers.filter { it.wanted && it.owned == 0 && it.routeNode == field.id }
            .forEach { add("Наклейка «${it.name}» (${it.rarity.title})") }
    }

    fun weightsFor(goal: FarmGoal, hasQuests: Boolean, hasBosses: Boolean, hasStickers: Boolean): GoalWeights = when (goal) {
        FarmGoal.HONEY -> GoalWeights(1.0, 0.0, 0.0, 0.0)
        FarmGoal.QUESTS -> if (hasQuests) GoalWeights(0.35, 0.65, 0.0, 0.0) else GoalWeights(1.0, 0.0, 0.0, 0.0)
        FarmGoal.BOSSES -> if (hasBosses) GoalWeights(0.35, 0.0, 0.65, 0.0) else GoalWeights(1.0, 0.0, 0.0, 0.0)
        FarmGoal.STICKERS -> if (hasStickers) GoalWeights(0.45, 0.0, 0.0, 0.55) else GoalWeights(1.0, 0.0, 0.0, 0.0)
        FarmGoal.AUTO -> {
            val q = if (hasQuests) 0.25 else 0.0
            val b = if (hasBosses) 0.2 else 0.0
            val s = if (hasStickers) 0.1 else 0.0
            GoalWeights(1.0 - q - b - s, q, b, s)
        }
    }

    fun travelPenalty(mode: BoostMode, travelSeconds: Double?): Double {
        val t = travelSeconds ?: return 0.0
        return when (mode) {
            BoostMode.ECO -> min(0.30, t / 600.0)
            BoostMode.BALANCED -> min(0.15, t / 1200.0)
            BoostMode.MAX_FARM -> 0.0
        }
    }

    private fun normalize(raw: Map<String, Double>): Map<String, Double> {
        val mx = raw.values.maxOrNull() ?: 0.0
        return raw.mapValues { (_, v) -> if (mx > 0) v / mx else 0.0 }
    }

    // ---------------- данные, бусты, объяснения ----------------

    private fun missingData(input: AdaptiveInput, measured: Map<String, FieldMeasurement>, ranked: List<FieldForecast>): List<DataRequest> = buildList {
        val p = input.profile
        if (input.hive.isEmpty()) add(DataRequest(DataNeed.HIVE, "Добавьте пчёл в Best Hive AI — без состава улья рейтинг полей условный."))
        if (measured.isEmpty()) add(DataRequest(DataNeed.HONEY_SESSION,
            "Запустите фарм-сессию и укажите мёд в начале и в конце (вручную или скриншотом) — это даст реальный мёд/ч."))
        if (p.specialization == null) add(DataRequest(DataNeed.SPECIALIZATION, "Выберите специализацию или подтвердите план Best Hive."))
        if (measured.isEmpty() && p.pollenPerSec == null) add(DataRequest(DataNeed.POLLEN_RATE, "Укажите скорость сбора пыльцы (ед./с) для модельного прогноза."))
        if (measured.isEmpty() && p.bagCapacity == null) add(DataRequest(DataNeed.BAG_CAPACITY, "Укажите вместимость рюкзака или импортируйте скриншот."))
        if (measured.isEmpty() && p.convertPerSec == null) add(DataRequest(DataNeed.CONVERT_RATE, "Укажите скорость конвертации у улья."))
        ranked.take(3).filter { it.travelSeconds == null }.forEach {
            add(DataRequest(DataNeed.TRAVEL, "Замерьте полёт ${it.field.name} → улей в AUTO FLY.", it.field.id))
        }
        if (!p.amuletsEntered) add(DataRequest(DataNeed.AMULETS, "Укажите бонусы амулетов по цветам (можно 0)."))
    }

    private fun boostSuggestions(best: FieldForecast?, input: AdaptiveInput): List<String> {
        if (best == null || input.mode == BoostMode.ECO) return emptyList()
        val active = input.activeBoosts.filter { it.isActive(input.now) }.map { it.itemId }.toSet()
        return catalogItems.asSequence()
            .filter { (input.inventory[it.id] ?: 0) > 0 && it.id !in active && it.effectPercent > 0 }
            .filter { input.mode == BoostMode.MAX_FARM || it.rarity.weight <= ItemRarity.UNCOMMON.weight }
            .filter { item ->
                when (item.kind) {
                    ItemKind.FIELD_BOOST -> item.color == null || item.id == "field_booster" || item.color == best.field.dominantColor
                    ItemKind.COLOR_BOOST -> item.color == best.field.dominantColor
                    ItemKind.GENERAL_BOOST -> true
                    ItemKind.CONSUMABLE -> false
                }
            }
            .sortedByDescending { it.effectPercent }
            .take(4)
            .map { item ->
                val count = input.inventory[item.id] ?: 0
                val projected = best.honey?.let { " → ~${compact(it.mid * (1 + item.effectPercent / 100.0))}/ч" } ?: ""
                "${item.name} (×$count): условно +${item.effectPercent}% на ${best.field.name}$projected"
            }
            .toList()
    }

    private fun explain(
        input: AdaptiveInput,
        weights: GoalWeights,
        ranked: List<FieldForecast>,
        forecastsAvailable: Boolean,
        measured: Map<String, FieldMeasurement>,
        ability: Abilities,
        missing: List<DataRequest>
    ): List<String> = buildList {
        val best = ranked.firstOrNull()
        if (best == null) {
            add("Нет доступных полей: проверьте число пчёл и поля, отмеченные недоступными.")
            return@buildList
        }
        add("Цель «${input.goal.title}»: веса — ${weights.describe()}.")
        add("Режим ${input.mode.title}: " + when (input.mode) {
            BoostMode.ECO -> "сильный штраф за дальний полёт, приоритет полям с вашими замерами, без трат бустов."
            BoostMode.BALANCED -> "умеренный штраф за полёт, подсказки только по обычным бустам."
            BoostMode.MAX_FARM -> "максимум мёда в час, полёт учитывается только в прогнозе, подсказки по всем бустам."
        })
        val runner = ranked.getOrNull(1)
        if (runner != null) {
            val diff = ((best.score - runner.score) / best.score.coerceAtLeast(1e-9) * 100).roundToInt()
            val why = buildList {
                if (best.components.honey > runner.components.honey + 0.02) add("больше мёда в час")
                if (best.components.quests > runner.components.quests + 0.02) add("полезнее для заданий")
                if (best.components.bosses > runner.components.bosses + 0.02) add("рядом доступный моб/босс")
                if (best.components.stickers > runner.components.stickers + 0.02) add("есть нужная наклейка")
                val bt = best.travelSeconds; val rt = runner.travelSeconds
                if (bt != null && rt != null && bt + 5 < rt) add("ближе к улью (${bt.roundToInt()} с против ${rt.roundToInt()} с)")
                if (best.boostMultiplier > runner.boostMultiplier + 0.01) add("действуют бусты")
            }
            val lead = if (diff < 1) "${best.field.name} и ${runner.field.name} практически равны, ${best.field.name} опережает менее чем на 1%"
            else "${best.field.name} опережает ${runner.field.name} на $diff%"
            add(lead + (if (why.isNotEmpty()) ": ${why.joinToString(", ")}." else " — решают мелкие факторы."))
            val bq = best.honey?.quality
            val rq = runner.honey?.quality
            if (diff < 10 && bq != null && bq != ForecastQuality.MEASURED && rq == ForecastQuality.MEASURED) {
                add("Разница в пределах погрешности оценки: ${runner.field.name} подтверждено замером, ${best.field.name} — нет. " +
                    "Проведите сессию на ${best.field.name}, чтобы проверить.")
            }
        }
        best.honey?.let {
            add("Прогноз для ${best.field.name}: ${compact(it.low)}–${compact(it.high)} мёда/ч (${it.quality.title.lowercase()}).")
        }
        add(when {
            measured.isNotEmpty() && forecastsAvailable ->
                "Замеры есть на ${measured.size} пол(ях); для остальных — пересчёт ваших замеров, а не игровые данные."
            forecastsAvailable -> "Прогноз модельный: построен по введённым скорости сбора и рюкзаку, реальный результат может отличаться."
            else -> "Данных для прогноза мёда/ч нет — рейтинг по относительной продуктивности. Добавьте замер сессии."
        })
        if (ability.converters + ability.support + ability.tokens > 0) {
            add("Способности улья: конвертеров ${ability.converters}, поддержки ${ability.support}, жетонов ${ability.tokens}" +
                if (ability.converters > 0) " (конвертация условно быстрее на ${((ability.convertSpeed - 1) * 100).roundToInt()}%)." else ".")
        }
        if (missing.isNotEmpty()) add("Точность повысят: ${missing.map { it.need.title.lowercase() }.distinct().take(4).joinToString(", ")}.")
    }

    private fun fmt(v: Double) = String.format(Locale.US, "%.2f", v)

    private fun compact(v: Double): String = when {
        v >= 1e9 -> String.format(Locale.US, "%.1fB", v / 1e9)
        v >= 1e6 -> String.format(Locale.US, "%.1fM", v / 1e6)
        v >= 1e3 -> String.format(Locale.US, "%.1fK", v / 1e3)
        else -> v.roundToInt().toString()
    }

    companion object {
        const val MIN_SESSION_MS = 5 * 60_000L
        const val MIN_MEASURED_HOURS = 0.25
        const val HALF_LIFE_DAYS = 14.0
    }
}

/** Изменение рекомендации и его причина. */
data class AdaptiveChange(val fromFieldId: String?, val toFieldId: String, val reason: String, val at: Long)

/** Отпечаток входных условий — чтобы назвать причину смены лучшего поля. */
data class AdaptiveSignature(
    val bestFieldId: String?,
    val boosts: Set<Long>,
    val quests: Int,
    val readyMobs: Set<String>,
    val goal: FarmGoal,
    val mode: BoostMode,
    val measuredSessions: Int,
    val hive: Int,
    val unavailable: Set<String>,
    val profile: Int
)

/** Следит за сменой лучшего поля между пересчётами. Чистая логика — покрыта тестами. */
class AdaptiveChangeTracker {
    private var last: AdaptiveSignature? = null
    var lastChange: AdaptiveChange? = null
        private set

    fun update(sig: AdaptiveSignature, now: Long, name: (String?) -> String): AdaptiveChange? {
        val prev = last
        last = sig
        if (prev == null || prev.bestFieldId == sig.bestFieldId || sig.bestFieldId == null) return null
        val reasons = buildList {
            if (prev.goal != sig.goal) add("изменилась цель")
            if (prev.mode != sig.mode) add("изменился режим")
            if (prev.boosts != sig.boosts) add(if (sig.boosts.size < prev.boosts.size) "истёк буст" else "начался буст")
            if (prev.quests != sig.quests) add("изменились задания")
            if (prev.readyMobs != sig.readyMobs) add(if (sig.readyMobs.size > prev.readyMobs.size) "стал доступен моб/босс" else "моб/босс побеждён")
            if (prev.measuredSessions != sig.measuredSessions) add("появился новый замер")
            if (prev.hive != sig.hive) add("изменился улей")
            if (prev.unavailable != sig.unavailable) add("изменилась доступность полей")
            if (prev.profile != sig.profile) add("обновлены данные игрока")
        }.ifEmpty { listOf("пересчёт таймеров") }
        val change = AdaptiveChange(prev.bestFieldId, sig.bestFieldId,
            "${name(prev.bestFieldId)} → ${name(sig.bestFieldId)}: ${reasons.joinToString(", ")}", now)
        lastChange = change
        return change
    }
}
