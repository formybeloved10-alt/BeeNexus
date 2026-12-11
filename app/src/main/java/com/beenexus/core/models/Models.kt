package com.beenexus.core.models

/**
 * Доменные модели BEE NEXUS. Чистый Kotlin без зависимостей от Android,
 * поэтому вся бизнес-логика покрывается обычными JVM unit-тестами.
 */

enum class PollenColor(val title: String) { BLUE("Синяя"), RED("Красная"), WHITE("Белая") }

enum class HiveSpec(val title: String, val color: PollenColor) {
    BLUE("BLUE HIVE", PollenColor.BLUE),
    RED("RED HIVE", PollenColor.RED),
    WHITE("WHITE HIVE", PollenColor.WHITE);

    companion object {
        fun fromName(name: String?): HiveSpec? = entries.firstOrNull { it.name == name }
    }
}

/**
 * [basePower] — относительная сила пчелы своей редкости (эвристика BEE NEXUS).
 * [jellyCost] — ожидаемое число Royal Jelly, чтобы получить КОНКРЕТНУЮ пчелу этой редкости.
 * Это оценка для планирования, а не игровые данные. null — пчелу нельзя получить через Royal Jelly.
 */
enum class Rarity(val title: String, val basePower: Double, val jellyCost: Int?) {
    COMMON("Common", 1.0, null),
    RARE("Rare", 2.0, 15),
    EPIC("Epic", 3.2, 37),
    LEGENDARY("Legendary", 4.6, 100),
    MYTHIC("Mythic", 6.5, 1500),
    EVENT("Event", 5.5, null)
}

enum class BeeRole(val title: String) {
    CORE("Пыльца своего цвета"),
    SUPPORT("Поддержка улья"),
    ATTACK("Атака по мобам"),
    CONVERT("Конвертация в мёд"),
    TOKEN("Жетоны и бафы")
}

data class BeeType(
    val id: String,
    val name: String,
    val rarity: Rarity,
    /** WHITE означает «бесцветная» пчела. */
    val color: PollenColor,
    val roles: Set<BeeRole>
) {
    val obtainableByJelly: Boolean get() = rarity.jellyCost != null
}

data class HiveBee(
    val id: Long = 0,
    val slot: Int,
    val typeId: String,
    val level: Int,
    val gifted: Boolean = false,
    val locked: Boolean = false
)

data class Field(
    val id: String,
    val name: String,
    /** Минимальное число пчёл для входа в зону поля. */
    val beeRequirement: Int,
    /** Примерная доля цветов пыльцы на поле (сумма = 1). */
    val white: Double,
    val red: Double,
    val blue: Double,
    /** Условный «уровень» поля 1..5: чем выше, тем ценнее цветы. */
    val tier: Int,
    val hasMobs: Boolean
) {
    fun share(color: PollenColor): Double = when (color) {
        PollenColor.WHITE -> white
        PollenColor.RED -> red
        PollenColor.BLUE -> blue
    }

    val dominantColor: PollenColor
        get() = PollenColor.entries.maxBy { share(it) }
}

enum class DataSource(val title: String) { MANUAL("Ручной ввод"), SCREENSHOT("Скриншот"), NONE("Нет данных") }

data class PlayerProfile(
    val honey: Long? = null,
    val pollen: Long? = null,
    val bagCapacity: Long? = null,
    val pollenPerSec: Double? = null,
    val convertPerSec: Double? = null,
    val slots: Int = 25,
    val budgetJelly: Int = 0,
    val tickets: Int = 0,
    val specialization: HiveSpec? = null,
    val amuletBlue: Double = 0.0,
    val amuletRed: Double = 0.0,
    val amuletWhite: Double = 0.0,
    val amuletsEntered: Boolean = false,
    val source: DataSource = DataSource.NONE,
    val updatedAt: Long = 0L
) {
    val bagFill: Double?
        get() {
            val p = pollen ?: return null
            val c = bagCapacity ?: return null
            if (c <= 0) return null
            return (p.toDouble() / c).coerceIn(0.0, 1.0)
        }

    fun amulet(color: PollenColor): Double = when (color) {
        PollenColor.BLUE -> amuletBlue
        PollenColor.RED -> amuletRed
        PollenColor.WHITE -> amuletWhite
    }
}

data class Quest(
    val id: Long = 0,
    val title: String,
    val giver: String = "",
    val colorRequirement: PollenColor? = null,
    val fieldId: String? = null,
    val target: Long,
    val progress: Long = 0,
    /** 1 — низкий, 2 — средний, 3 — высокий. */
    val priority: Int = 2,
    val done: Boolean = false
) {
    val ratio: Double get() = if (target <= 0) 0.0 else (progress.toDouble() / target).coerceIn(0.0, 1.0)
}

enum class GoalCategory(val title: String) { RESOURCE("Ресурс"), TOKEN("Жетоны"), ABILITY("Способности") }

data class CollectGoal(
    val id: Long = 0,
    val resource: String,
    val category: GoalCategory = GoalCategory.RESOURCE,
    val target: Long,
    val current: Long = 0
) {
    val ratio: Double get() = if (target <= 0) 0.0 else (current.toDouble() / target).coerceIn(0.0, 1.0)
}

enum class ItemKind(val title: String) {
    FIELD_BOOST("Буст поля"),
    COLOR_BOOST("Буст цвета"),
    GENERAL_BOOST("Общий буст"),
    CONSUMABLE("Расходник")
}

enum class ItemRarity(val title: String, val weight: Int) {
    COMMON("Обычный", 1), UNCOMMON("Необычный", 2), RARE("Редкий", 3), VERY_RARE("Очень редкий", 4)
}

data class Item(
    val id: String,
    val name: String,
    val kind: ItemKind,
    val rarity: ItemRarity,
    /** Длительность по умолчанию; при запуске буста пользователь может её изменить. */
    val defaultMinutes: Int,
    val color: PollenColor? = null,
    /** Условный эффект в процентах для планировщика (оценка). */
    val effectPercent: Int,
    val description: String
)

data class ActiveBoost(
    val id: Long = 0,
    val itemId: String,
    val startedAt: Long,
    val durationMs: Long,
    val fieldId: String? = null
) {
    fun endsAt(): Long = startedAt + durationMs
    fun remainingMs(now: Long): Long = (endsAt() - now).coerceAtLeast(0)
    fun isActive(now: Long): Boolean = now < endsAt()
}

data class Mob(
    val id: String,
    val name: String,
    val isBoss: Boolean,
    /** Время возрождения по умолчанию (справочно; можно переопределить). */
    val respawnMinutes: Int,
    val location: String,
    /** Рекомендуемый минимум пчёл для уверенной победы (эвристика). */
    val recommendedBees: Int,
    val rewards: String,
    /** Поле, где обитает моб (для Adaptive Smart Farm); null — вне полей. */
    val fieldId: String? = null
)

data class MobKill(val id: Long = 0, val mobId: String, val killedAt: Long, val reward: String = "")

enum class StickerRarity(val title: String, val weight: Int) {
    COMMON("Common", 1), RARE("Rare", 2), EPIC("Epic", 3), LEGENDARY("Legendary", 4), MYTHIC("Mythic", 5)
}

data class Sticker(
    val id: Long = 0,
    val name: String,
    val rarity: StickerRarity,
    val owned: Int = 0,
    val wanted: Boolean = true,
    val location: String = "",
    /** Узел графа маршрутов (поле или улей), если место известно. */
    val routeNode: String? = null
)

data class FarmSession(
    val id: Long = 0,
    val startedAt: Long,
    val endedAt: Long? = null,
    val fieldId: String? = null,
    val honeyStart: Long? = null,
    val honeyEnd: Long? = null,
    val pollenCollected: Long? = null,
    val toolId: Long? = null,
    val notes: String = ""
) {
    val isOpen: Boolean get() = endedAt == null
    fun durationMs(now: Long): Long = ((endedAt ?: now) - startedAt).coerceAtLeast(0)
    val honeyGained: Long?
        get() {
            val s = honeyStart ?: return null
            val e = honeyEnd ?: return null
            return (e - s).takeIf { it >= 0 }
        }

    /** Мёд в час — только если оба замера введены пользователем. */
    fun honeyPerHour(now: Long): Double? {
        val gained = honeyGained ?: return null
        val hours = durationMs(now) / 3_600_000.0
        if (hours <= 0.0) return null
        return gained / hours
    }
}

data class DigTool(
    val id: Long = 0,
    val name: String,
    val pollenPerSwing: Double,
    val swingsPerSecond: Double,
    val color: PollenColor? = null,
    val active: Boolean = false
) {
    val pollenPerSecond: Double get() = pollenPerSwing * swingsPerSecond
}

data class RouteEdge(val id: Long = 0, val from: String, val to: String, val seconds: Double, val samples: Int = 1)

enum class ModuleId(val title: String, val subtitle: String) {
    AUTO_FARM("AUTO FARM", "Планировщик фарма и история сессий"),
    AUTO_CONVERT("AUTO CONVERT", "Рюкзак и момент конвертации"),
    AUTO_COLLECT("AUTO COLLECT", "Кулдауны диспенсеров, цели, жетоны"),
    AUTO_QUEST("AUTO QUEST", "Задания, прогресс, приоритеты"),
    AUTO_MOB("AUTO MOB", "Таймеры мобов и история побед"),
    AUTO_DIG("AUTO DIG", "Инструменты и их эффективность"),
    AUTO_FLY("AUTO FLY", "Flight Assistant: маршруты и время"),
    AUTO_ITEMS("AUTO ITEMS & BOOSTS", "Каталог, таймеры бустов, планировщик"),
    AUTO_STICKER("AUTO STICKER", "Коллекция наклеек и цели"),
    BOSS_HUNTER("BOSS HUNTER", "Боссы, таймеры, подготовка улья");

    companion object {
        fun fromName(name: String): ModuleId? = entries.firstOrNull { it.name == name }
    }
}

/** Диспенсер / объект с перезарядкой (справочное время, можно переопределить). */
data class Dispenser(val id: String, val name: String, val cooldownMinutes: Int, val reward: String)

data class CooldownStatus(
    val dispenser: Dispenser,
    val minutes: Int,
    val lastUsed: Long?,
    val readyAt: Long?,
    val remainingMs: Long
) {
    val tracked: Boolean get() = lastUsed != null
    val ready: Boolean get() = tracked && remainingMs == 0L
}

object CooldownEngine {
    /** [used] — время последнего сбора по id, [overrides] — пользовательская перезарядка в минутах. */
    fun statuses(list: List<Dispenser>, used: Map<String, Long>, overrides: Map<String, Int>, now: Long): List<CooldownStatus> =
        list.map { d ->
            val minutes = overrides[d.id] ?: d.cooldownMinutes
            val last = used[d.id]?.takeIf { it > 0 }
            val at = last?.let { it + minutes * 60_000L }
            CooldownStatus(d, minutes, last, at, at?.let { (it - now).coerceAtLeast(0) } ?: 0L)
        }.sortedWith(compareByDescending<CooldownStatus> { it.ready }.thenBy { if (it.tracked) it.remainingMs else Long.MAX_VALUE })
}
