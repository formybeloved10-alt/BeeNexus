package com.beenexus.features.modules

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.beenexus.AppContainer
import com.beenexus.core.common.Format
import com.beenexus.core.common.nexusViewModel
import com.beenexus.core.models.ModuleId
import com.beenexus.data.NexusSnapshot
import com.beenexus.data.catalog.GameCatalog
import com.beenexus.design.EmptyState
import com.beenexus.design.GlassCard
import com.beenexus.design.NexusColors
import com.beenexus.design.NexusSwitch
import com.beenexus.design.ScreenHeader
import com.beenexus.design.accent
import com.beenexus.design.icon
import com.beenexus.features.autocollect.CollectScreen
import com.beenexus.features.macro.MacroRuntime
import com.beenexus.features.autoconvert.ConvertScreen
import com.beenexus.features.autodig.DigScreen
import com.beenexus.features.autofarm.FarmPlannerScreen
import com.beenexus.features.autofly.FlightScreen
import com.beenexus.features.autoitems.ItemsScreen
import com.beenexus.features.automob.MobScreen
import com.beenexus.features.autoquest.QuestScreen
import com.beenexus.features.autosticker.StickerScreen
import com.beenexus.features.bosshunter.BossHunterScreen
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class ModulesViewModel(private val c: AppContainer) : ViewModel() {
    val snapshot: StateFlow<NexusSnapshot> = c.state.snapshot
    fun setEnabled(id: ModuleId, enabled: Boolean) = viewModelScope.launch { c.settings.setModuleEnabled(id, enabled) }
}

/** Короткий статус модуля для карточки и плавающей панели. Только реальные данные. */
fun moduleStatus(id: ModuleId, s: NexusSnapshot): String = when (id) {
    ModuleId.AUTO_FARM -> s.openSession?.let { "Сессия идёт" } ?: (s.topField?.field?.name ?: "Нет данных улья")
    ModuleId.AUTO_CONVERT -> s.profile.bagFill?.let { "Рюкзак ${Format.percent(it)}" } ?: "Нет данных рюкзака"
    ModuleId.AUTO_COLLECT -> if (s.readyCooldowns.isEmpty()) "Кулдауны и цели" else "Готово к сбору: ${s.readyCooldowns.size}"
    ModuleId.AUTO_QUEST -> s.quests.count { !it.done }.let { if (it == 0) "Нет активных" else "Активных: $it" }
    ModuleId.AUTO_MOB -> s.mobStatuses.count { !it.mob.isBoss && it.lastKill != null && !it.ready }.let { if (it == 0) "Таймеров нет" else "Таймеров: $it" }
    ModuleId.AUTO_DIG -> "Инструменты"
    ModuleId.AUTO_FLY -> "Маршруты"
    ModuleId.AUTO_ITEMS -> if (s.activeBoosts.isEmpty()) "Нет бустов" else "Активно: ${s.activeBoosts.size}"
    ModuleId.AUTO_STICKER -> "Коллекция"
    ModuleId.BOSS_HUNTER -> s.readyBosses.size.let { if (it == 0) "Нет готовых" else "Готово: $it" }
}

@Composable
fun ModulesScreen(onOpen: (ModuleId) -> Unit, onOpenMacro: () -> Unit = {}) {
    val vm = nexusViewModel { ModulesViewModel(it) }
    val s by vm.snapshot.collectAsStateWithLifecycle()
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 160.dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            ScreenHeader("Modules", "Ассистенты, таймеры и макрос для фарма")
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            val rt by MacroRuntime.state.collectAsStateWithLifecycle()
            GlassCard(onClick = onOpenMacro, accent = NexusColors.Gold) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("🤖", style = MaterialTheme.typography.headlineSmall)
                    Spacer(Modifier.size(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("BEE NEXUS MACRO", style = MaterialTheme.typography.titleMedium, color = NexusColors.TextPrimary)
                        Text("Сам фармит, конвертирует и возвращается на поле", style = MaterialTheme.typography.bodySmall, color = NexusColors.TextSecondary)
                    }
                    Text(if (rt.running) rt.phase.title else "Открыть", style = MaterialTheme.typography.labelMedium, color = NexusColors.Gold)
                }
            }
        }
        items(ModuleId.entries, key = { it.name }) { id ->
            val enabled = id in s.settings.enabledModules
            val accent = id.accent()
            GlassCard(onClick = { onOpen(id) }, accent = if (enabled) accent else null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(36.dp).clip(RoundedCornerShape(12.dp)).background(accent.copy(alpha = if (enabled) 0.22f else 0.08f)),
                        contentAlignment = Alignment.Center
                    ) { Icon(id.icon(), null, tint = if (enabled) accent else NexusColors.TextMuted) }
                    Spacer(Modifier.weight(1f))
                    NexusSwitch(enabled, { vm.setEnabled(id, it) })
                }
                Spacer(Modifier.height(10.dp))
                Text(id.title, style = MaterialTheme.typography.titleSmall, color = NexusColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(id.subtitle, style = MaterialTheme.typography.bodySmall, color = NexusColors.TextSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(6.dp))
                Text(
                    if (enabled) moduleStatus(id, s) else "Выключен",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (enabled) accent else NexusColors.TextMuted
                )
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            Text(
                "Выключенный модуль не участвует в Smart Priority и скрывается с плавающей панели. " +
                    "Справочник игры (${GameCatalog.bees.size} пчёл, ${GameCatalog.fields.size} полей) встроен и работает офлайн.",
                style = MaterialTheme.typography.bodySmall, color = NexusColors.TextMuted
            )
        }
    }
}

@Composable
fun ModuleHost(id: ModuleId?, onBack: () -> Unit, onOpenModule: (ModuleId) -> Unit) {
    when (id) {
        ModuleId.AUTO_FARM -> FarmPlannerScreen(onBack)
        ModuleId.AUTO_CONVERT -> ConvertScreen(onBack, onOpenModule)
        ModuleId.AUTO_COLLECT -> CollectScreen(onBack)
        ModuleId.AUTO_QUEST -> QuestScreen(onBack)
        ModuleId.AUTO_MOB -> MobScreen(onBack)
        ModuleId.AUTO_DIG -> DigScreen(onBack)
        ModuleId.AUTO_FLY -> FlightScreen(onBack)
        ModuleId.AUTO_ITEMS -> ItemsScreen(onBack)
        ModuleId.AUTO_STICKER -> StickerScreen(onBack, onOpenModule)
        ModuleId.BOSS_HUNTER -> BossHunterScreen(onBack, onOpenModule)
        null -> Column(Modifier.fillMaxSize()) {
            ScreenHeader("Модуль не найден", onBack = onBack)
            EmptyState(Icons.Rounded.ErrorOutline, "Неизвестный модуль", "Вернитесь к списку модулей.")
        }
    }
}
