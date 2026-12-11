package com.beenexus.overlay

import com.beenexus.AppContainer
import com.beenexus.core.models.Item
import com.beenexus.core.models.ItemKind
import com.beenexus.data.NexusSnapshot
import com.beenexus.data.catalog.GameCatalog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Действия в одно касание с плавающей панели. Меняют только данные BEE NEXUS
 * (сессии, рюкзак, таймеры бустов) — в игре ничего не нажимается.
 */
class OverlayActions(private val c: AppContainer, private val scope: CoroutineScope) {

    /** Старт/стоп фарм-сессии. Мёд подставляется из свежих данных (например, автоимпорта скриншотов). */
    fun toggleSession(s: NexusSnapshot, onDone: (String) -> Unit) = scope.launch {
        val open = s.openSession
        val p = c.profiles.current()
        if (open == null) {
            val freshHoney = p.honey.takeIf { System.currentTimeMillis() - p.updatedAt < FRESH_MS }
            val tool = c.tools.tools.first().firstOrNull { it.active }?.id
            c.sessions.start(s.topField?.field?.id, freshHoney, tool)
            onDone("Сессия: ${s.topField?.field?.name ?: "поле не указано"}" + if (freshHoney == null) " · сделай скрин для замера мёда" else "")
        } else {
            val honeyEnd = p.honey.takeIf { p.updatedAt > open.startedAt }
            c.sessions.stop(open.id, honeyEnd, null, "Остановлено с панели")
            onDone(if (honeyEnd != null) "Сессия сохранена с замером мёда" else "Сессия сохранена · мёд не замерян (сделай скрин перед стопом)")
        }
    }

    fun converted(onDone: (String) -> Unit) = scope.launch {
        c.profiles.update { it.copy(pollen = 0) }
        c.reminders.cancel("convert")
        onDone("Рюкзак отмечен пустым")
    }

    fun startBoost(item: Item, s: NexusSnapshot, onDone: (String) -> Unit) = scope.launch {
        val field = if (item.kind == ItemKind.FIELD_BOOST) pickField(item, s) else null
        val id = c.items.startBoost(item.id, item.defaultMinutes, field)
        c.reminders.schedule(
            "boost_$id", System.currentTimeMillis() + item.defaultMinutes * 60_000L,
            "${item.name} заканчивается", "Буст, отмеченный в BEE NEXUS, истёк."
        )
        onDone("${item.name}: таймер ${item.defaultMinutes} мин" + (field?.let { " · ${GameCatalog.field(it)?.name}" } ?: ""))
    }

    /** «Забрал» диспенсер прямо с панели: таймер + напоминание к готовности. */
    fun markCooldown(st: com.beenexus.core.models.CooldownStatus, onDone: (String) -> Unit) = scope.launch {
        c.cooldowns.markUsed(st.dispenser.id)
        c.reminders.schedule("cd_${st.dispenser.id}", System.currentTimeMillis() + st.minutes * 60_000L,
            "${st.dispenser.name} готов", "Перезарядка закончилась — можно забирать.")
        onDone("${st.dispenser.name}: таймер ${st.minutes} мин")
    }

    /** Поле для буста поля: лучшее подходящее по цвету из рекомендаций Adaptive AI. */
    private fun pickField(item: Item, s: NexusSnapshot): String? {
        val open = s.adaptive?.open?.map { it.field } ?: s.fieldRecs.filter { !it.locked }.map { it.field }
        val matching = if (item.color == null || item.id == "field_booster") open else open.filter { it.dominantColor == item.color }
        return (matching.firstOrNull() ?: open.firstOrNull())?.id
    }

    /** Предметы для быстрого запуска: есть в инвентаре и имеют длительность. */
    fun quickItems(s: NexusSnapshot): List<Pair<Item, Int>> =
        GameCatalog.items
            .filter { it.defaultMinutes > 0 && it.kind != ItemKind.CONSUMABLE && (s.inventory[it.id] ?: 0) > 0 }
            .sortedByDescending { it.effectPercent }
            .take(5)
            .map { it to (s.inventory[it.id] ?: 0) }

    /** Настройки макроса для вкладки «Макрос» на панели. */
    val macroConfig: kotlinx.coroutines.flow.Flow<com.beenexus.features.macro.domain.MacroConfig> get() = c.settings.macroConfig

    fun updateMacro(transform: (com.beenexus.features.macro.domain.MacroConfig) -> com.beenexus.features.macro.domain.MacroConfig) = scope.launch {
        c.settings.saveMacroConfig(transform(c.settings.macroConfig.first()))
    }

    companion object {
        private const val FRESH_MS = 10 * 60_000L
    }
}
