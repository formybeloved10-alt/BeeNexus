package com.beenexus.features.smartfarm.domain

import com.beenexus.core.models.ActiveBoost
import com.beenexus.core.models.HiveSpec
import com.beenexus.core.models.Item
import com.beenexus.core.models.ModuleId
import com.beenexus.core.models.Quest
import com.beenexus.data.catalog.GameCatalog
import kotlin.math.min
import kotlin.math.roundToInt

enum class TaskKind(val title: String) {
    CONVERT("Конвертация"),
    BOOST("Буст"),
    QUEST("Задание"),
    BOSS("Босс"),
    STICKER("Наклейки"),
    FIELD("Поле"),
    SPECIALIZATION("Специализация"),
    DATA("Данные"),
    COOLDOWN("Кулдаун")
}

data class PriorityTask(
    val kind: TaskKind,
    val title: String,
    val score: Int,
    val reason: String
)

data class BossReady(val name: String, val respawnMinutes: Int)

data class PriorityInput(
    val bagFill: Double?,
    val convertThreshold: Double,
    val activeBoosts: List<ActiveBoost>,
    val quests: List<Quest>,
    val readyBosses: List<BossReady>,
    val wantedStickers: Int,
    val specialization: HiveSpec?,
    val topField: FieldRecommendation?,
    val allFields: List<FieldRecommendation>,
    val enabledModules: Set<ModuleId>,
    val now: Long,
    /** Объяснение от Adaptive Smart Farm (прогноз мёда и причина выбора). */
    val topFieldNote: String? = null,
    /** Готовые к сбору диспенсеры (по отметкам игрока). */
    val readyCooldowns: List<String> = emptyList()
)

/**
 * SMART PRIORITY — единый диспетчер. Собирает задачи из всех включённых модулей,
 * присваивает каждой балл 0..100 и объяснение. Ничего не выполняет в игре.
 */
class SmartPriorityEngine(private val itemLookup: (String) -> Item? = GameCatalog::item) {

    fun prioritize(input: PriorityInput): List<PriorityTask> {
        val tasks = mutableListOf<PriorityTask>()
        val on = input.enabledModules

        if (ModuleId.AUTO_CONVERT in on) {
            val fill = input.bagFill
            when {
                fill == null -> tasks += PriorityTask(
                    TaskKind.DATA, "Обновите данные рюкзака", 15,
                    "Без текущей пыльцы и вместимости нельзя рассчитать момент конвертации."
                )
                fill >= input.convertThreshold -> tasks += PriorityTask(
                    TaskKind.CONVERT, "Вернуться к улью и конвертировать", 100,
                    "Рюкзак заполнен на ${(fill * 100).roundToInt()}% — при 100% пыльца перестаёт собираться."
                )
                fill >= input.convertThreshold - 0.15 -> tasks += PriorityTask(
                    TaskKind.CONVERT, "Скоро конвертация", (60 + fill * 20).roundToInt(),
                    "Рюкзак заполнен на ${(fill * 100).roundToInt()}%: заканчивайте круг и двигайтесь к улью."
                )
            }
        }

        if (ModuleId.AUTO_ITEMS in on) {
            input.activeBoosts.filter { it.isActive(input.now) }.forEach { boost ->
                val item = itemLookup(boost.itemId) ?: return@forEach
                val mins = boost.remainingMs(input.now) / 60_000.0
                val fieldName = GameCatalog.field(boost.fieldId)?.name
                val urgent = mins < 3
                tasks += PriorityTask(
                    TaskKind.BOOST,
                    if (fieldName != null) "Фармить в $fieldName под ${item.name}" else "Использовать время ${item.name}",
                    if (urgent) 92 else 85,
                    "Буст активен ещё ${mins.roundToInt()} мин — время буста сгорает, даже если вы не фармите" +
                        if (urgent) "; осталось меньше 3 минут." else "."
                )
            }
        }

        if (ModuleId.AUTO_QUEST in on) {
            input.quests.filter { !it.done }.forEach { q ->
                val ratio = q.ratio
                val score = if (ratio >= 0.75) (60 + ratio * 20).roundToInt() else 30 + 10 * q.priority
                val where = GameCatalog.field(q.fieldId)?.name
                    ?: q.colorRequirement?.let { "${it.title.lowercase()} пыльца" }
                tasks += PriorityTask(
                    TaskKind.QUEST, "Задание: ${q.title}", score,
                    "Прогресс ${(ratio * 100).roundToInt()}%, приоритет ${q.priority}/3" +
                        (where?.let { "; нужно: $it." } ?: ".") +
                        if (ratio >= 0.75) " Почти готово — быстрая награда." else ""
                )
            }
        }

        if (ModuleId.BOSS_HUNTER in on || ModuleId.AUTO_MOB in on) {
            input.readyBosses.forEach { boss ->
                val bonus = (boss.respawnMinutes / 60).coerceAtMost(20)
                tasks += PriorityTask(
                    TaskKind.BOSS, "${boss.name} доступен", 55 + bonus,
                    "Таймер возрождения истёк. Чем дольше перезарядка (${boss.respawnMinutes / 60} ч), тем ценнее не пропустить."
                )
            }
        }

        if (ModuleId.AUTO_COLLECT in on && input.readyCooldowns.isNotEmpty()) {
            tasks += PriorityTask(
                TaskKind.COOLDOWN, "Забрать: ${input.readyCooldowns.take(3).joinToString()}" +
                    if (input.readyCooldowns.size > 3) " и ещё ${input.readyCooldowns.size - 3}" else "",
                45 + min(input.readyCooldowns.size * 3, 15),
                "Перезарядка закончилась по вашим отметкам. Бесплатные ресурсы копятся только после сбора."
            )
        }

        if (ModuleId.AUTO_STICKER in on && input.wantedStickers > 0) {
            tasks += PriorityTask(
                TaskKind.STICKER, "Цели по наклейкам: ${input.wantedStickers}", 20,
                "Наклейки не влияют на сбор пыльцы, поэтому идут после фарма и заданий."
            )
        }

        val spec = input.specialization
        if (spec != null) {
            val specFieldOpen = input.allFields.any { !it.locked && it.field.dominantColor == spec.color }
            if (!specFieldOpen) {
                val next = input.allFields
                    .filter { it.locked && it.field.dominantColor == spec.color }
                    .minByOrNull { it.field.beeRequirement }
                tasks += PriorityTask(
                    TaskKind.SPECIALIZATION, "Откройте поле под ${spec.title}", 40,
                    next?.let { "Ближайшее: ${it.field.name} — ${it.lockReason}." }
                        ?: "Нет доступных полей цвета специализации."
                )
            }
        }

        if (ModuleId.AUTO_FARM in on) {
            input.topField?.let { top ->
                tasks += PriorityTask(
                    TaskKind.FIELD, "Фармить: ${top.field.name}", 50,
                    input.topFieldNote ?: "Лучшее поле по Smart Farm: ${top.reasons.take(2).joinToString("; ")}."
                )
            }
        }

        return tasks.sortedByDescending { it.score }
    }

    /** Объясняет, почему первая задача важнее второй. */
    fun compare(a: PriorityTask, b: PriorityTask): String =
        "«${a.title}» важнее «${b.title}» на ${a.score - b.score} балл(ов): ${a.reason}"
}
