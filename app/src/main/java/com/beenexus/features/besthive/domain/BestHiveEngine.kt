package com.beenexus.features.besthive.domain

import com.beenexus.core.models.BeeRole
import com.beenexus.core.models.BeeType
import com.beenexus.core.models.HiveBee
import com.beenexus.core.models.HiveSpec
import com.beenexus.core.models.PollenColor
import com.beenexus.core.models.Rarity
import com.beenexus.data.catalog.GameCatalog
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class HivePreset(val title: String, val description: String) {
    LEVEL("Best Hive for Level", "Минимум изменений: только замены с заметной пользой"),
    BUDGET("Best Budget Hive", "Тратит не больше половины бюджета, ценит дешёвые замены"),
    ENDGAME("Best Endgame Hive", "Целевой состав без ограничения бюджета — ориентир"),
    HONEY("Best Honey Hive", "Ценит пчёл-конвертеров (больше мёда в час)"),
    QUEST("Best Quest Hive", "Сбалансированный улей с упором на атаку для заданий");

    companion object {
        fun fromName(name: String?): HivePreset = entries.firstOrNull { it.name == name } ?: LEVEL
    }
}

data class BestHiveInput(
    val hive: List<HiveBee>,
    val slots: Int,
    val budgetJelly: Int,
    val amuletBlue: Double = 0.0,
    val amuletRed: Double = 0.0,
    val amuletWhite: Double = 0.0,
    val amuletsEntered: Boolean = false,
    val budgetEntered: Boolean = true,
    val preset: HivePreset = HivePreset.LEVEL
) {
    fun amulet(spec: HiveSpec): Double = when (spec) {
        HiveSpec.BLUE -> amuletBlue
        HiveSpec.RED -> amuletRed
        HiveSpec.WHITE -> amuletWhite
    }
}

data class PlannedChange(
    val slot: Int,
    val from: HiveBee?,
    val toTypeId: String,
    val level: Int,
    val cost: Int,
    val gainPercent: Double,
    val reason: String
)

data class KeptBee(val bee: HiveBee, val reason: String)

data class SpecAnalysis(
    val spec: HiveSpec,
    val currentScore: Double,
    val projectedScore: Double,
    val planCost: Int,
    val withinBudget: Boolean,
    val coreBees: Int,
    val changes: List<PlannedChange>,
    val composition: List<HiveBee>
)

data class BestHiveResult(
    val recommended: HiveSpec,
    val confidence: Int,
    val analyses: List<SpecAnalysis>,
    val keep: List<KeptBee>,
    val replace: List<PlannedChange>,
    val missing: List<String>,
    val totalCost: Int,
    val explanations: List<String>,
    val issues: List<String>,
    val preset: HivePreset
) {
    val best: SpecAnalysis get() = analyses.first { it.spec == recommended }
}

sealed interface BestHiveOutcome {
    data class Success(val result: BestHiveResult) : BestHiveOutcome
    data class InvalidInput(val issues: List<String>) : BestHiveOutcome
}

/**
 * BEST HIVE AI.
 *
 * Оценивает не отдельных пчёл, а весь состав: сила пчелы зависит от редкости, уровня,
 * gifted-статуса, совпадения цвета со специализацией и роли под выбранный пресет; поверх
 * суммы применяется синергия (сколько пчёл работает на один цвет), разнообразие и амулеты.
 *
 * Алгоритм (п. 1–10 ТЗ):
 *  1–2. Принять данные и проверить полноту → [validate].
 *  3–6. Для BLUE/RED/WHITE посчитать текущую и достижимую эффективность → [analyzeSpec].
 *  7–8. План замен через Royal Jelly с жадным выбором «прирост / стоимость» в рамках бюджета.
 *  9–10. Выбрать лучшую специализацию и сформировать план с объяснениями.
 *
 * Royal Jelly в игре меняет тип пчелы, сохраняя уровень, поэтому замена наследует уровень слота.
 * Движок ничего не делает в игре — он только готовит план для подтверждения игроком.
 */
class BestHiveEngine(
    private val beeLookup: (String) -> BeeType? = GameCatalog::bee,
    private val candidates: List<BeeType> = GameCatalog.bees
) {

    fun analyze(input: BestHiveInput): BestHiveOutcome {
        val issues = validate(input)
        val blocking = issues.filter { it.startsWith(BLOCKING) }
        if (blocking.isNotEmpty()) {
            return BestHiveOutcome.InvalidInput(blocking.map { it.removePrefix(BLOCKING) })
        }
        val cleanHive = input.hive
            .filter { beeLookup(it.typeId) != null }
            .map { it.copy(level = it.level.coerceIn(1, MAX_LEVEL)) }
        val cleaned = input.copy(hive = cleanHive)

        val analyses = HiveSpec.entries.map { analyzeSpec(cleaned, it) }
        // Шаг 8: при пресетах с бюджетом план уже ограничен; ENDGAME помечается как «вне бюджета».
        val eligible = analyses.filter { it.withinBudget }.ifEmpty { analyses }
        val best = eligible.maxBy { it.projectedScore }
        val sorted = analyses.sortedByDescending { it.projectedScore }
        val second = sorted.firstOrNull { it.spec != best.spec }

        val confidence = confidence(cleaned, best, second)
        val owned = cleanHive.map { it.typeId }.toSet()
        val replacedSlots = best.changes.map { it.slot }.toSet()
        val keep = cleanHive
            .filter { it.slot !in replacedSlots }
            .sortedByDescending { beeScore(it, best.spec, input.preset) }
            .map { KeptBee(it, keepReason(it, best.spec, input.preset)) }
        val missing = best.changes.map { it.toTypeId }.filter { it !in owned }.distinct()

        val explanations = buildExplanations(cleaned, best, second, analyses)
        val result = BestHiveResult(
            recommended = best.spec,
            confidence = confidence,
            analyses = analyses,
            keep = keep,
            replace = best.changes,
            missing = missing,
            totalCost = best.planCost,
            explanations = explanations,
            issues = issues.filterNot { it.startsWith(BLOCKING) },
            preset = input.preset
        )
        return BestHiveOutcome.Success(result)
    }

    /** Шаг 2: проверка полноты и корректности данных. */
    fun validate(input: BestHiveInput): List<String> {
        val out = mutableListOf<String>()
        if (input.slots !in 1..MAX_SLOTS) out += BLOCKING + "Число слотов должно быть от 1 до $MAX_SLOTS."
        if (input.hive.isEmpty()) out += BLOCKING + "Улей пуст — добавьте пчёл вручную или через импорт."
        val unknown = input.hive.filter { beeLookup(it.typeId) == null }
        if (unknown.isNotEmpty()) out += "Неизвестные пчёлы пропущены: ${unknown.joinToString { it.typeId }}."
        if (input.hive.size > input.slots) out += BLOCKING + "Пчёл (${input.hive.size}) больше, чем слотов (${input.slots})."
        if (input.hive.any { it.level !in 1..MAX_LEVEL }) out += "Уровни вне 1..$MAX_LEVEL приведены к допустимым."
        val dupSlots = input.hive.groupBy { it.slot }.filter { it.value.size > 1 }.keys
        if (dupSlots.isNotEmpty()) out += BLOCKING + "Несколько пчёл в одном слоте: ${dupSlots.joinToString()}."
        if (!input.amuletsEntered) out += "Амулеты не указаны — бонусы цвета приняты за 0%."
        if (!input.budgetEntered || input.budgetJelly <= 0) out += "Бюджет Royal Jelly = 0: план покажет только то, что можно без затрат."
        if (input.hive.size < input.slots) out += "Свободных слотов: ${input.slots - input.hive.size}. Их заполнение учитывается в плане."
        return out
    }

    fun beeScore(bee: HiveBee, spec: HiveSpec, preset: HivePreset): Double {
        val type = beeLookup(bee.typeId) ?: return 0.0
        return typeScore(type, bee.level, bee.gifted, spec, preset)
    }

    fun typeScore(type: BeeType, level: Int, gifted: Boolean, spec: HiveSpec, preset: HivePreset): Double {
        val levelMul = 1.0 + 0.07 * (level.coerceIn(1, MAX_LEVEL) - 1)
        val giftedMul = if (gifted) 1.2 else 1.0
        var affinity = colorAffinity(type.color, spec)
        var roleBonus = 0.0
        if (BeeRole.SUPPORT in type.roles) roleBonus += 0.10
        if (BeeRole.TOKEN in type.roles) roleBonus += 0.05
        when (preset) {
            HivePreset.HONEY -> if (BeeRole.CONVERT in type.roles) roleBonus += 0.35
            HivePreset.QUEST -> {
                if (BeeRole.ATTACK in type.roles) roleBonus += 0.30
                affinity = max(affinity, 0.6)
            }
            HivePreset.ENDGAME -> if (type.rarity == Rarity.MYTHIC || type.rarity == Rarity.EVENT) roleBonus += 0.10
            else -> Unit
        }
        return type.rarity.basePower * levelMul * giftedMul * affinity * (1.0 + roleBonus)
    }

    fun colorAffinity(color: PollenColor, spec: HiveSpec): Double = when {
        color == spec.color -> 1.0
        spec == HiveSpec.WHITE -> 0.5          // цветная пчела в белом улье
        color == PollenColor.WHITE -> 0.7      // бесцветная пчела в цветном улье
        else -> 0.35                           // противоположный цвет
    }

    /** Эффективность всего улья, а не сумма самых редких пчёл. */
    fun hiveScore(hive: List<HiveBee>, slots: Int, spec: HiveSpec, preset: HivePreset, amuletPercent: Double): Double {
        if (hive.isEmpty()) return 0.0
        val scored = hive.map { it to beeScore(it, spec, preset) }
            .sortedByDescending { it.second }
            .take(slots)
        // Способности одинаковых пчёл частично перекрываются: каждая следующая копия
        // типа даёт на 10% меньше. Это заставляет алгоритм собирать разнообразный состав.
        val raw = scored.groupBy { it.first.typeId }.values.sumOf { copies ->
            copies.mapIndexed { k, (_, s) -> s * Math.pow(DUPLICATE_DECAY, k.toDouble()) }.sum()
        }
        val core = scored.count { (bee, _) -> beeLookup(bee.typeId)?.color == spec.color }
        val synergy = 1.0 + min(core, 30) * 0.012
        val unique = scored.map { it.first.typeId }.distinct().size
        val diversity = 1.0 + 0.08 * (unique.toDouble() / scored.size)
        val amulet = 1.0 + amuletPercent.coerceIn(0.0, 200.0) / 100.0
        return raw * synergy * diversity * amulet
    }

    private fun coreCount(hive: List<HiveBee>, spec: HiveSpec) =
        hive.count { beeLookup(it.typeId)?.color == spec.color }

    /** Шаги 3–8 для одной специализации. */
    fun analyzeSpec(input: BestHiveInput, spec: HiveSpec): SpecAnalysis {
        val preset = input.preset
        val amulet = input.amulet(spec)
        val current = hiveScore(input.hive, input.slots, spec, preset, amulet)

        val budget = when (preset) {
            HivePreset.BUDGET -> input.budgetJelly / 2
            HivePreset.ENDGAME -> Int.MAX_VALUE
            else -> input.budgetJelly
        }
        val minRelativeGain = when (preset) {
            HivePreset.LEVEL -> 0.03
            HivePreset.BUDGET -> 0.015
            else -> 0.01
        }

        val working = input.hive.toMutableList()
        val occupied = working.map { it.slot }.toMutableSet()
        val freeSlots = (1..input.slots).filter { it !in occupied }.toMutableList()
        var remaining = budget
        val changes = mutableListOf<PlannedChange>()
        val buyable = candidates.filter { it.obtainableByJelly }

        for (iteration in 0 until input.slots * 2) {
            val score = hiveScore(working, input.slots, spec, preset, amulet)
            // Кандидаты на замену: пустые слоты и самые слабые незаблокированные пчёлы.
            val targets = buildList<HiveBee?> {
                if (freeSlots.isNotEmpty()) add(null)
                addAll(
                    working.filter { !it.locked && changes.none { c -> c.slot == it.slot } }
                        .sortedBy { beeScore(it, spec, preset) }
                        .take(3)
                )
            }
            var bestMove: Triple<HiveBee?, BeeType, Double>? = null
            var bestRatio = 0.0
            for (target in targets) {
                for (cand in buyable) {
                    val cost = cand.rarity.jellyCost ?: continue
                    if (cost > remaining) continue
                    if (target != null && target.typeId == cand.id) continue
                    val level = target?.level ?: 1
                    val newBee = HiveBee(slot = target?.slot ?: freeSlots.first(), typeId = cand.id, level = level)
                    val trial = if (target == null) working + newBee
                    else working.map { if (it.slot == target.slot) newBee else it }
                    val gain = hiveScore(trial, input.slots, spec, preset, amulet) - score
                    if (score > 0 && gain / score < minRelativeGain) continue
                    if (gain <= 0) continue
                    val ratio = if (preset == HivePreset.ENDGAME) gain else gain / cost
                    if (ratio > bestRatio) {
                        bestRatio = ratio
                        bestMove = Triple(target, cand, gain)
                    }
                }
            }
            val move = bestMove ?: break
            val (target, cand, gain) = move
            val cost = cand.rarity.jellyCost ?: 0
            val slot = target?.slot ?: freeSlots.removeAt(0)
            val level = target?.level ?: 1
            val newBee = HiveBee(slot = slot, typeId = cand.id, level = level)
            if (target == null) working += newBee
            else working.replaceAll { if (it.slot == target.slot) newBee else it }
            remaining = if (remaining == Int.MAX_VALUE) remaining else remaining - cost
            changes += PlannedChange(
                slot = slot,
                from = target,
                toTypeId = cand.id,
                level = level,
                cost = cost,
                gainPercent = if (score > 0) gain / score * 100 else 100.0,
                reason = changeReason(target, cand, spec, preset, gain, score)
            )
        }

        val projected = hiveScore(working, input.slots, spec, preset, amulet)
        val cost = changes.sumOf { it.cost }
        return SpecAnalysis(
            spec = spec,
            currentScore = current,
            projectedScore = projected,
            planCost = cost,
            withinBudget = cost <= input.budgetJelly,
            coreBees = coreCount(working, spec),
            changes = changes.sortedBy { it.slot },
            composition = working.sortedBy { it.slot }
        )
    }

    private fun changeReason(
        target: HiveBee?, cand: BeeType, spec: HiveSpec, preset: HivePreset, gain: Double, score: Double
    ): String {
        val pct = if (score > 0) (gain / score * 100).roundToInt() else 100
        val what = if (target == null) "Заполнить свободный слот"
        else "Заменить ${beeLookup(target.typeId)?.name ?: target.typeId} (ур. ${target.level})"
        val why = buildList {
            if (cand.color == spec.color) add("${cand.color.title.lowercase()} пыльца совпадает со специализацией")
            if (preset == HivePreset.HONEY && BeeRole.CONVERT in cand.roles) add("конвертер для пресета Honey")
            if (preset == HivePreset.QUEST && BeeRole.ATTACK in cand.roles) add("атакующая пчела для заданий")
            if (BeeRole.SUPPORT in cand.roles) add("поддерживает весь улей")
            if (target != null) add("уровень слота сохраняется при Royal Jelly")
        }.joinToString("; ")
        return "$what на ${cand.name} (${cand.rarity.title}): +$pct% к улью" + if (why.isNotEmpty()) " — $why." else "."
    }

    private fun keepReason(bee: HiveBee, spec: HiveSpec, preset: HivePreset): String {
        val type = beeLookup(bee.typeId) ?: return "Неизвестная пчела"
        return when {
            bee.locked -> "Закреплена игроком"
            type.color == spec.color -> "Работает на ${spec.title}: ${type.rarity.title}, ур. ${bee.level}"
            BeeRole.SUPPORT in type.roles -> "Поддержка полезна в любом улье"
            preset == HivePreset.HONEY && BeeRole.CONVERT in type.roles -> "Конвертер — важен для мёда"
            preset == HivePreset.QUEST && BeeRole.ATTACK in type.roles -> "Атака для заданий"
            type.rarity == Rarity.EVENT -> "Event-пчелу нельзя вернуть через Royal Jelly"
            else -> "Замена не окупается в рамках бюджета"
        }
    }

    private fun confidence(input: BestHiveInput, best: SpecAnalysis, second: SpecAnalysis?): Int {
        val filled = (input.hive.size.toDouble() / input.slots).coerceIn(0.0, 1.0)
        val completeness = filled * 0.6 +
            (if (input.amuletsEntered) 0.2 else 0.0) +
            (if (input.budgetEntered) 0.2 else 0.0)
        val margin = if (second == null || best.projectedScore <= 0) 1.0
        else ((best.projectedScore - second.projectedScore) / best.projectedScore / 0.25).coerceIn(0.0, 1.0)
        return ((completeness * 0.6 + margin * 0.4) * 100).roundToInt().coerceIn(5, 97)
    }

    private fun buildExplanations(
        input: BestHiveInput, best: SpecAnalysis, second: SpecAnalysis?, all: List<SpecAnalysis>
    ): List<String> = buildList {
        val top = all.maxOf { it.projectedScore }.takeIf { it > 0 } ?: 1.0
        all.sortedByDescending { it.projectedScore }.forEach {
            add("${it.spec.title}: сейчас ${relative(it.currentScore, top)}%, после плана ${relative(it.projectedScore, top)}% " +
                "(пчёл своего цвета: ${it.coreBees}, стоимость ${it.planCost} RJ).")
        }
        if (second != null) {
            val diff = ((best.projectedScore - second.projectedScore) / best.projectedScore * 100).roundToInt()
            add("${best.spec.title} выигрывает у ${second.spec.title} на $diff% по итоговой эффективности состава.")
        }
        add("Синергия: каждая пчела цвета специализации даёт +1.2% ко всему улью (до 30 пчёл); повторные копии одного типа ценятся на 10% ниже.")
        if (best.changes.isEmpty()) add("Выгодных замен в рамках бюджета нет — текущий состав уже близок к оптимуму.")
        if (input.preset == HivePreset.ENDGAME) add("ENDGAME показывает цель без лимита бюджета; ${if (best.withinBudget) "она укладывается в бюджет" else "она превышает бюджет — копите Royal Jelly"}.")
        add("Стоимость — ожидаемое число Royal Jelly (оценка по редкости), а не точная цена.")
    }

    private fun relative(value: Double, top: Double) = (value / top * 100).roundToInt()

    companion object {
        const val MAX_SLOTS = 50
        const val MAX_LEVEL = 25
        const val DUPLICATE_DECAY = 0.9
        private const val BLOCKING = "!"
    }
}
