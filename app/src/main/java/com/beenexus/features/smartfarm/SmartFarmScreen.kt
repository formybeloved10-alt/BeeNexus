package com.beenexus.features.smartfarm

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Grass
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.beenexus.AppContainer
import com.beenexus.core.common.nexusViewModel
import com.beenexus.core.models.ModuleId
import com.beenexus.data.NexusSnapshot
import com.beenexus.design.EmptyState
import com.beenexus.design.GlassCard
import com.beenexus.design.NexusChip
import com.beenexus.design.NexusColors
import com.beenexus.design.NexusProgress
import com.beenexus.design.NexusSwitch
import com.beenexus.design.Pill
import com.beenexus.design.ScreenHeader
import com.beenexus.design.SectionHeader
import com.beenexus.features.autoitems.domain.BoostMode
import com.beenexus.features.smartfarm.domain.FarmGoal
import com.beenexus.features.smartfarm.domain.FieldRecommendation
import com.beenexus.features.smartfarm.domain.SmartPriorityEngine
import com.beenexus.features.smartfarm.domain.TaskKind
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class SmartFarmViewModel(private val c: AppContainer) : ViewModel() {
    val snapshot: StateFlow<NexusSnapshot> = c.state.snapshot
    val priority: SmartPriorityEngine = c.priority
    fun setUnavailable(fieldId: String, unavailable: Boolean) =
        viewModelScope.launch { c.settings.setFieldUnavailable(fieldId, unavailable) }
    fun setGoal(goal: FarmGoal) = viewModelScope.launch { c.settings.setFarmGoal(goal) }
    fun setMode(mode: BoostMode) = viewModelScope.launch { c.settings.setBoostMode(mode) }
}

@Composable
fun SmartFarmScreen(onOpenModule: (ModuleId) -> Unit, onOpenRoute: (String) -> Unit = {}) {
    val vm = nexusViewModel { SmartFarmViewModel(it) }
    val s by vm.snapshot.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(0) }
    var expanded by rememberSaveable { mutableStateOf<String?>(null) }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item { ScreenHeader("Smart Farm", "Adaptive AI, поля под ваш улей и единый диспетчер задач") }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NexusChip("Adaptive AI", tab == 0, { tab = 0 }, accent = NexusColors.Gold)
                NexusChip("Smart Priority", tab == 1, { tab = 1 })
                NexusChip("Поля", tab == 2, { tab = 2 })
            }
        }

        if (tab == 0) {
            adaptiveItems(
                s = s,
                expandedId = expanded,
                onToggle = { id -> expanded = if (expanded == id) null else id },
                onGoal = vm::setGoal,
                onMode = vm::setMode,
                onOpenModule = onOpenModule,
                onOpenRoute = onOpenRoute
            )
        } else if (tab == 1) {
            if (s.priorities.isEmpty()) {
                item { EmptyState(Icons.Rounded.Grass, "Задач нет", "Включите модули и добавьте данные: рюкзак, задания, бусты, победы над боссами.") }
            }
            items(s.priorities.withIndex().toList(), key = { "${it.value.kind}-${it.value.title}-${it.index}" }) { (i, t) ->
                GlassCard(Modifier.animateItem(), accent = if (i == 0) NexusColors.Violet else null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("#${i + 1}", style = MaterialTheme.typography.titleMedium, color = NexusColors.Gold)
                        Spacer(Modifier.width(8.dp))
                        Pill(t.kind.title, kindColor(t.kind))
                        Spacer(Modifier.weight(1f))
                        Text("${t.score}", style = MaterialTheme.typography.titleMedium, color = NexusColors.TextPrimary)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(t.title, style = MaterialTheme.typography.titleSmall, color = NexusColors.TextPrimary)
                    Text(t.reason, style = MaterialTheme.typography.bodySmall, color = NexusColors.TextSecondary)
                    NexusProgress(t.score / 100f, color = kindColor(t.kind), height = 4.dp)
                    val next = s.priorities.getOrNull(i + 1)
                    if (next != null && i < 3) {
                        Spacer(Modifier.height(4.dp))
                        Text("Почему выше следующей: " + vm.priority.compare(t, next),
                            style = MaterialTheme.typography.bodySmall, color = NexusColors.TextMuted)
                    }
                }
            }
        } else {
            item {
                Text(
                    "Учитываются: число и уровни пчёл, их цвета, специализация, активные бусты, задания и поля, отмеченные недоступными. " +
                        "Доли цветов полей — справочные.",
                    style = MaterialTheme.typography.bodySmall, color = NexusColors.TextMuted
                )
            }
            if (s.hive.isEmpty()) item {
                EmptyState(Icons.Rounded.Grass, "Нет данных улья", "Добавьте пчёл в Best Hive AI — без них рекомендации будут неточными.")
            }
            items(s.fieldRecs, key = { it.field.id }) { rec ->
                FieldCard(rec, expanded == rec.field.id, s.settings.unavailableFields.contains(rec.field.id),
                    onToggle = { expanded = if (expanded == rec.field.id) null else rec.field.id },
                    onUnavailable = { vm.setUnavailable(rec.field.id, it) })
            }
        }
        item { Spacer(Modifier.height(8.dp)) }
    }
}

private fun kindColor(k: TaskKind) = when (k) {
    TaskKind.CONVERT -> NexusColors.Danger
    TaskKind.BOOST -> NexusColors.Gold
    TaskKind.QUEST -> NexusColors.Violet
    TaskKind.BOSS -> NexusColors.Danger
    TaskKind.STICKER -> NexusColors.BlueSoft
    TaskKind.FIELD -> NexusColors.Success
    TaskKind.SPECIALIZATION -> NexusColors.Blue
    TaskKind.DATA -> NexusColors.Warning
    TaskKind.COOLDOWN -> NexusColors.Gold
}

@Composable
private fun FieldCard(rec: FieldRecommendation, expanded: Boolean, markedUnavailable: Boolean, onToggle: () -> Unit, onUnavailable: (Boolean) -> Unit) {
    val color = NexusColors.pollen(rec.field.dominantColor)
    GlassCard(onClick = onToggle, accent = if (!rec.locked) color else null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(rec.field.name, style = MaterialTheme.typography.titleSmall, color = if (rec.locked) NexusColors.TextMuted else NexusColors.TextPrimary)
                Text(
                    "Б ${(rec.field.white * 100).toInt()}% · К ${(rec.field.red * 100).toInt()}% · С ${(rec.field.blue * 100).toInt()}% · от ${rec.field.beeRequirement} пчёл",
                    style = MaterialTheme.typography.bodySmall, color = NexusColors.TextSecondary
                )
            }
            if (rec.locked) Pill("Закрыто", NexusColors.TextMuted) else Text("${rec.efficiencyPercent}%", style = MaterialTheme.typography.titleMedium, color = color)
        }
        if (!rec.locked) NexusProgress(rec.efficiencyPercent / 100f, color = color, height = 4.dp)
        if (rec.locked && rec.lockReason != null) Text(rec.lockReason, style = MaterialTheme.typography.bodySmall, color = NexusColors.TextMuted)
        if (expanded) {
            Spacer(Modifier.height(6.dp))
            rec.reasons.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, color = NexusColors.TextSecondary) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Поле недоступно мне", style = MaterialTheme.typography.bodySmall, color = NexusColors.TextSecondary, modifier = Modifier.weight(1f))
                NexusSwitch(markedUnavailable, onUnavailable)
            }
        }
    }
}
