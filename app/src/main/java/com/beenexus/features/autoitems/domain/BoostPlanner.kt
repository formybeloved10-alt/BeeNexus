package com.beenexus.features.autoitems.domain

import com.beenexus.core.models.ActiveBoost
import com.beenexus.core.models.Item
import com.beenexus.core.models.ItemKind
import com.beenexus.core.models.ItemRarity
import com.beenexus.data.catalog.GameCatalog

enum class BoostMode(val title: String, val description: String) {
    ECO("ECO", "Только обычные предметы, редкие копятся"),
    BALANCED("BALANCED", "Редкие — только в комбо с другими бустами"),
    MAX_FARM("MAX FARM", "Всё в дело во время активной сессии");

    companion object {
        fun fromName(name: String?): BoostMode = entries.firstOrNull { it.name == name } ?: BALANCED
    }
}

enum class Advice { USE_NOW, HOLD }

data class BoostSuggestion(val item: Item, val count: Int, val advice: Advice, val reason: String)

data class BoostContext(
    val inventory: Map<String, Int>,
    val activeBoosts: List<ActiveBoost>,
    val sessionActive: Boolean,
    val mode: BoostMode,
    val now: Long
)

/** AUTO ITEMS & BOOSTS: подсказывает, когда выгодно тратить предметы. Ничего не использует сам. */
class BoostPlanner(private val catalog: List<Item> = GameCatalog.items) {

    fun suggest(ctx: BoostContext): List<BoostSuggestion> {
        val active = ctx.activeBoosts.filter { it.isActive(ctx.now) }
        val activeCount = active.size
        return catalog.mapNotNull { item ->
            val count = ctx.inventory[item.id] ?: 0
            if (count <= 0 || item.kind == ItemKind.CONSUMABLE) return@mapNotNull null
            val alreadyActive = active.any { it.itemId == item.id }
            val (advice, reason) = decide(item, count, ctx, activeCount, alreadyActive)
            BoostSuggestion(item, count, advice, reason)
        }.sortedWith(compareBy<BoostSuggestion> { it.advice }.thenByDescending { it.item.effectPercent })
    }

    private fun decide(item: Item, count: Int, ctx: BoostContext, activeCount: Int, alreadyActive: Boolean): Pair<Advice, String> {
        if (!ctx.sessionActive) return Advice.HOLD to "Нет активной фарм-сессии — буст сгорит впустую."
        if (alreadyActive) return Advice.HOLD to "Уже активен — дождитесь окончания."
        val rare = item.rarity.weight >= ItemRarity.RARE.weight
        return when (ctx.mode) {
            BoostMode.ECO ->
                if (rare) Advice.HOLD to "ECO: редкие предметы копятся."
                else Advice.USE_NOW to "ECO: обычный предмет, сессия идёт."
            BoostMode.BALANCED -> when {
                item.rarity == ItemRarity.VERY_RARE && activeCount < 2 ->
                    Advice.HOLD to "BALANCED: очень редкий — нужно ≥2 активных буста для комбо (сейчас $activeCount)."
                rare && activeCount < 1 -> Advice.HOLD to "BALANCED: редкий — сначала активируйте обычный буст."
                else -> Advice.USE_NOW to "BALANCED: подходит к текущему набору бустов."
            }
            BoostMode.MAX_FARM ->
                if (item.rarity == ItemRarity.VERY_RARE && count <= 1)
                    Advice.USE_NOW to "MAX FARM: последний экземпляр — используйте только в лучшем поле."
                else Advice.USE_NOW to "MAX FARM: максимальный сбор во время сессии."
        }
    }

    /** Предупреждения перед запуском предмета (невыгодный расход редких). */
    fun warnings(item: Item, ctx: BoostContext): List<String> = buildList {
        val count = ctx.inventory[item.id] ?: 0
        val rare = item.rarity.weight >= ItemRarity.RARE.weight
        if (!ctx.sessionActive && item.defaultMinutes > 0) add("Фарм-сессия не запущена: время буста может пропасть.")
        if (ctx.activeBoosts.any { it.itemId == item.id && it.isActive(ctx.now) }) add("${item.name} уже активен.")
        if (rare && count in 0..2) add("Осталось мало (${count} шт.) редкого предмета «${item.name}».")
        if (item.rarity == ItemRarity.VERY_RARE && ctx.mode == BoostMode.ECO) add("Режим ECO: очень редкие предметы обычно копят.")
        if (item.rarity == ItemRarity.VERY_RARE && ctx.activeBoosts.count { it.isActive(ctx.now) } < 2)
            add("Очень редкий предмет выгоднее в комбо минимум с двумя бустами.")
    }
}
