package com.beenexus.features.smartfarm.domain

import com.beenexus.core.models.ActiveBoost
import com.beenexus.core.models.BeeType
import com.beenexus.core.models.Field
import com.beenexus.core.models.HiveBee
import com.beenexus.core.models.HiveSpec
import com.beenexus.core.models.Item
import com.beenexus.core.models.ItemKind
import com.beenexus.core.models.PollenColor
import com.beenexus.core.models.Quest
import com.beenexus.data.catalog.GameCatalog
import kotlin.math.roundToInt

/** Доли силы улья по цветам (сумма = 1). Бесцветные пчёлы учитываются как белые. */
data class ColorPower(val blue: Double, val red: Double, val white: Double) {
    fun of(color: PollenColor) = when (color) {
        PollenColor.BLUE -> blue
        PollenColor.RED -> red
        PollenColor.WHITE -> white
    }

    companion object {
        val EVEN = ColorPower(1.0 / 3, 1.0 / 3, 1.0 / 3)
    }
}

data class FarmContext(
    val hive: List<HiveBee>,
    val specialization: HiveSpec?,
    val quests: List<Quest>,
    val activeBoosts: List<ActiveBoost>,
    val unavailableFields: Set<String> = emptySet(),
    /** Бюджетный режим планировщика бустов влияет на то, учитывать ли бусты агрессивно. */
    val now: Long
)

data class FieldRecommendation(
    val field: Field,
    val score: Double,
    val efficiencyPercent: Int,
    val reasons: List<String>,
    val locked: Boolean,
    val lockReason: String? = null
)

/**
 * SMART FARM: ранжирует поля под конкретный улей игрока.
 * Учитывает: число пчёл (доступ к зонам), уровни, цвета/типы пчёл, специализацию,
 * активные бусты, текущие задания и вручную отмеченные недоступные поля.
 * Каждая рекомендация сопровождается объяснением всех множителей.
 */
class SmartFarmEngine(
    private val fields: List<Field> = GameCatalog.fields,
    private val beeLookup: (String) -> BeeType? = GameCatalog::bee,
    private val itemLookup: (String) -> Item? = GameCatalog::item
) {

    fun colorPower(hive: List<HiveBee>): ColorPower {
        if (hive.isEmpty()) return ColorPower.EVEN
        var b = 0.0; var r = 0.0; var w = 0.0
        hive.forEach { bee ->
            val type = beeLookup(bee.typeId) ?: return@forEach
            val power = type.rarity.basePower * (1 + 0.07 * (bee.level.coerceIn(1, 25) - 1))
            when (type.color) {
                PollenColor.BLUE -> b += power
                PollenColor.RED -> r += power
                PollenColor.WHITE -> w += power
            }
        }
        val total = b + r + w
        if (total <= 0) return ColorPower.EVEN
        return ColorPower(b / total, r / total, w / total)
    }

    fun averageLevel(hive: List<HiveBee>): Double =
        if (hive.isEmpty()) 0.0 else hive.map { it.level.coerceIn(1, 25) }.average()

    fun recommend(ctx: FarmContext): List<FieldRecommendation> {
        val beeCount = ctx.hive.size
        val power = colorPower(ctx.hive)
        val avgLevel = averageLevel(ctx.hive)
        val activeQuests = ctx.quests.filter { !it.done }
        val boosts = ctx.activeBoosts.filter { it.isActive(ctx.now) }

        val raw = fields.map { field ->
            when {
                beeCount < field.beeRequirement -> FieldRecommendation(
                    field, 0.0, 0, emptyList(), true,
                    "Нужно ${field.beeRequirement} пчёл (сейчас $beeCount)"
                )
                field.id in ctx.unavailableFields -> FieldRecommendation(
                    field, 0.0, 0, emptyList(), true, "Отмечено как недоступное"
                )
                else -> score(field, power, avgLevel, beeCount, ctx.specialization, activeQuests, boosts, ctx.now)
            }
        }
        val top = raw.filter { !it.locked }.maxOfOrNull { it.score }?.takeIf { it > 0 } ?: 1.0
        return raw
            .map { if (it.locked) it else it.copy(efficiencyPercent = (it.score / top * 100).roundToInt()) }
            .sortedWith(compareBy<FieldRecommendation> { it.locked }.thenByDescending { it.score })
    }

    private fun score(
        field: Field,
        power: ColorPower,
        avgLevel: Double,
        beeCount: Int,
        spec: HiveSpec?,
        quests: List<Quest>,
        boosts: List<ActiveBoost>,
        now: Long
    ): FieldRecommendation {
        val reasons = mutableListOf<String>()

        // Пчёлы собирают пыльцу любого цвета, но свой цвет — эффективнее: база 0.3 + бонус за совпадение.
        val colorMatch = 0.3 + 2.1 * PollenColor.entries.sumOf { field.share(it) * power.of(it) }
        reasons += "Совпадение цветов поля и улья: ×${fmt(colorMatch)}"

        var specMul = 1.0
        if (spec != null) {
            val share = field.share(spec.color)
            specMul = 1.0 + 0.3 * share
            if (field.dominantColor == spec.color) reasons += "Основной цвет поля = ${spec.title}: ×${fmt(specMul)}"
        }

        val tierMul = 1.0 + 0.18 * (field.tier - 1)
        reasons += "Ценность цветов (уровень поля ${field.tier}): ×${fmt(tierMul)}"

        val recommendedLevel = 2.0 + field.tier * 2
        var levelMul = 1.0
        if (avgLevel < recommendedLevel) {
            levelMul = (1.0 - 0.08 * (recommendedLevel - avgLevel)).coerceAtLeast(0.5)
            reasons += "Средний уровень пчёл ${fmt(avgLevel)} ниже рекомендуемого ${recommendedLevel.roundToInt()}: ×${fmt(levelMul)}"
        }

        var mobMul = 1.0
        if (field.hasMobs && beeCount < field.beeRequirement + 5) {
            mobMul = 0.9
            reasons += "Мобы на поле будут мешать при $beeCount пчёлах: ×0.9"
        }

        var boostMul = 1.0
        boosts.forEach { boost ->
            val item = itemLookup(boost.itemId) ?: return@forEach
            val applies = when (item.kind) {
                ItemKind.FIELD_BOOST -> boost.fieldId == field.id
                ItemKind.COLOR_BOOST -> item.color != null && field.dominantColor == item.color
                else -> false
            }
            if (applies) {
                val m = 1.0 + item.effectPercent / 100.0
                boostMul *= m
                val mins = (boost.remainingMs(now) / 60_000).toInt()
                reasons += "Активен ${item.name} (ещё $mins мин): ×${fmt(m)}"
            }
        }

        var questBonus = 0.0
        quests.forEach { q ->
            val left = 1.0 - q.ratio
            if (q.fieldId == field.id) {
                val b = 0.25 * q.priority * left
                questBonus += b
                reasons += "Задание «${q.title}» требует это поле: +${(b * 100).roundToInt()}%"
            } else if (q.fieldId == null && q.colorRequirement != null) {
                val b = 0.2 * field.share(q.colorRequirement) * q.priority * left
                if (b > 0.02) {
                    questBonus += b
                    reasons += "Задание «${q.title}» на ${q.colorRequirement.title.lowercase()} пыльцу: +${(b * 100).roundToInt()}%"
                }
            }
        }

        val total = colorMatch * specMul * tierMul * levelMul * mobMul * boostMul * (1.0 + questBonus)
        return FieldRecommendation(field, total, 0, reasons, false)
    }

    /**
     * Множитель активных бустов для поля и их описания (эффекты предметов — справочные оценки).
     * Используется Adaptive Smart Farm; логика совпадает с расчётом внутри [recommend].
     */
    fun boostEffect(field: Field, boosts: List<ActiveBoost>, now: Long): Pair<Double, List<String>> {
        var mul = 1.0
        val notes = mutableListOf<String>()
        boosts.filter { it.isActive(now) }.forEach { boost ->
            val item = itemLookup(boost.itemId) ?: return@forEach
            val applies = when (item.kind) {
                ItemKind.FIELD_BOOST -> boost.fieldId == field.id
                ItemKind.COLOR_BOOST -> item.color != null && field.dominantColor == item.color
                ItemKind.GENERAL_BOOST -> true
                ItemKind.CONSUMABLE -> false
            }
            if (applies && item.effectPercent > 0) {
                val m = 1.0 + item.effectPercent / 100.0
                mul *= m
                notes += "${item.name} (ещё ${boost.remainingMs(now) / 60_000} мин): ×${fmt(m)} — оценка эффекта"
            }
        }
        return mul to notes
    }

    private fun fmt(v: Double) = String.format(java.util.Locale.US, "%.2f", v)
}
