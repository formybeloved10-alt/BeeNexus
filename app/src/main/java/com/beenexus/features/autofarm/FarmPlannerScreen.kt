package com.beenexus.features.autofarm

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Agriculture
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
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
import com.beenexus.core.common.Format
import com.beenexus.core.common.nexusViewModel
import com.beenexus.core.models.DataSource
import com.beenexus.core.models.FarmSession
import com.beenexus.data.NexusSnapshot
import com.beenexus.data.catalog.GameCatalog
import com.beenexus.design.ButtonStyle
import com.beenexus.design.EmptyState
import com.beenexus.design.GlassCard
import com.beenexus.design.InfoRow
import com.beenexus.design.NexusButton
import com.beenexus.design.NexusColors
import com.beenexus.design.NexusProgress
import com.beenexus.design.Pill
import com.beenexus.design.ScreenHeader
import com.beenexus.design.SectionHeader
import com.beenexus.features.shared.StartSessionDialog
import com.beenexus.features.shared.StopSessionDialog
import com.beenexus.features.shared.rememberNow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class FarmPlannerViewModel(private val c: AppContainer) : ViewModel() {
    val snapshot: StateFlow<NexusSnapshot> = c.state.snapshot
    val sessions: StateFlow<List<FarmSession>> = c.sessions.sessions
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun start(fieldId: String?, honey: Long?) = viewModelScope.launch {
        val tool = c.tools.tools.first().firstOrNull { it.active }?.id
        c.sessions.start(fieldId, honey, tool)
        if (honey != null) c.profiles.update { it.copy(honey = honey, source = DataSource.MANUAL) }
    }

    fun stop(id: Long, honey: Long?, pollen: Long?, notes: String) = viewModelScope.launch {
        c.sessions.stop(id, honey, pollen, notes)
        if (honey != null) c.profiles.update { it.copy(honey = honey, source = DataSource.MANUAL) }
    }
}

/** Фактический мёд/час по полям из замеренных сессий игрока. */
fun measuredByField(sessions: List<FarmSession>): Map<String?, Double> =
    sessions.filter { !it.isOpen && it.honeyGained != null }
        .groupBy { it.fieldId }
        .mapValues { (_, list) ->
            val hours = list.sumOf { it.durationMs(it.endedAt ?: 0) } / 3_600_000.0
            if (hours > 0) list.sumOf { it.honeyGained ?: 0 } / hours else 0.0
        }

@Composable
fun FarmPlannerScreen(onBack: () -> Unit) {
    val vm = nexusViewModel { FarmPlannerViewModel(it) }
    val s by vm.snapshot.collectAsStateWithLifecycle()
    val sessions by vm.sessions.collectAsStateWithLifecycle()
    val now = rememberNow()
    var starting by rememberSaveable { mutableStateOf(false) }
    var stopping by rememberSaveable { mutableStateOf(false) }
    val measured = measuredByField(sessions)

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item { ScreenHeader("AUTO FARM", "Планировщик: какое поле, сколько мёда, история", onBack = onBack) }

        item {
            val open = s.openSession
            GlassCard(accent = if (open != null) NexusColors.Success else NexusColors.Gold) {
                if (open == null) {
                    Text("Сессия не запущена", style = MaterialTheme.typography.titleMedium, color = NexusColors.TextPrimary)
                    Text("Запишите время и мёд — так появится реальная эффективность по полям.", style = MaterialTheme.typography.bodySmall, color = NexusColors.TextSecondary)
                    Spacer(Modifier.height(8.dp))
                    NexusButton("Начать сессию", { starting = true }, Modifier.fillMaxWidth(), icon = Icons.Rounded.PlayArrow)
                } else {
                    Text(GameCatalog.field(open.fieldId)?.name ?: "Поле не указано", style = MaterialTheme.typography.titleMedium, color = NexusColors.TextPrimary)
                    Text(Format.duration(open.durationMs(now)), style = MaterialTheme.typography.displaySmall, color = NexusColors.Gold)
                    NexusButton("Завершить", { stopping = true }, Modifier.fillMaxWidth(), style = ButtonStyle.Danger, icon = Icons.Rounded.Stop)
                }
            }
        }

        item { SectionHeader("Рекомендуемые поля", "Smart Farm с учётом уровня, улья и специализации") }
        val top = s.fieldRecs.filter { !it.locked }.take(3)
        if (top.isEmpty()) item { EmptyState(Icons.Rounded.Agriculture, "Нет данных улья", "Добавьте пчёл в Best Hive AI.") }
        items(top, key = { it.field.id }) { rec ->
            GlassCard(accent = NexusColors.pollen(rec.field.dominantColor)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(rec.field.name, style = MaterialTheme.typography.titleSmall, color = NexusColors.TextPrimary, modifier = Modifier.weight(1f))
                    Pill("${rec.efficiencyPercent}%", NexusColors.pollen(rec.field.dominantColor))
                }
                NexusProgress(rec.efficiencyPercent / 100f, color = NexusColors.pollen(rec.field.dominantColor), height = 4.dp)
                val real = measured[rec.field.id]
                InfoRow("Ваш замер мёда/ч", if (real != null) Format.compact(real) else "нет замеров")
                rec.reasons.take(3).forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, color = NexusColors.TextSecondary) }
            }
        }

        if (measured.isNotEmpty()) item {
            GlassCard {
                SectionHeader("Фактическая эффективность", "мёд/час по вашим сессиям")
                val max = measured.values.maxOrNull()?.coerceAtLeast(1.0) ?: 1.0
                measured.entries.sortedByDescending { it.value }.forEach { (fieldId, v) ->
                    Column {
                        InfoRow(GameCatalog.field(fieldId)?.name ?: "Не указано", Format.compact(v) + "/ч")
                        NexusProgress((v / max).toFloat(), color = NexusColors.Gold, height = 4.dp)
                    }
                }
            }
        }

        item { SectionHeader("История сессий", "${sessions.count { !it.isOpen }} записей") }
        items(sessions.filter { !it.isOpen }.take(15), key = { it.id }) { ses ->
            GlassCard {
                Text(GameCatalog.field(ses.fieldId)?.name ?: "Поле не указано", style = MaterialTheme.typography.titleSmall, color = NexusColors.TextPrimary)
                InfoRow("Длительность", Format.duration(ses.durationMs(ses.endedAt ?: 0)))
                InfoRow("Мёд", ses.honeyGained?.let { "+" + Format.compact(it) } ?: "не замерян")
                ses.honeyPerHour(ses.endedAt ?: 0)?.let { InfoRow("Мёд/ч", Format.compact(it), NexusColors.Gold) }
            }
        }
        item { Spacer(Modifier.height(8.dp)) }
    }

    if (starting) StartSessionDialog(s.topField?.field?.id, s.profile.honey, { starting = false }) { f, h -> vm.start(f, h); starting = false }
    val open = s.openSession
    val prof = s.profile
    if (stopping && open != null) StopSessionDialog({ stopping = false }, prof.honey.takeIf { prof.updatedAt > open.startedAt }) { h, p, n ->
        vm.stop(open.id, h, p, n); stopping = false
    }
}
