package com.beenexus.features.autodig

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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Construction
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import com.beenexus.core.models.DigTool
import com.beenexus.core.models.FarmSession
import com.beenexus.core.models.PollenColor
import com.beenexus.data.NexusSnapshot
import com.beenexus.design.EmptyState
import com.beenexus.design.GlassCard
import com.beenexus.design.InfoRow
import com.beenexus.design.NexusButton
import com.beenexus.design.NexusChip
import com.beenexus.design.NexusColors
import com.beenexus.design.NexusDialog
import com.beenexus.design.NexusTextField
import com.beenexus.design.Pill
import com.beenexus.design.ScreenHeader
import com.beenexus.features.shared.ColorChips
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class DigViewModel(private val c: AppContainer) : ViewModel() {
    val snapshot: StateFlow<NexusSnapshot> = c.state.snapshot
    val tools: StateFlow<List<DigTool>> = c.tools.tools.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val sessions: StateFlow<List<FarmSession>> = c.sessions.sessions.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    fun save(t: DigTool) = viewModelScope.launch { c.tools.save(t) }
    fun setActive(id: Long) = viewModelScope.launch { c.tools.setActive(id) }
    fun delete(id: Long) = viewModelScope.launch { c.tools.delete(id) }
}

@Composable
fun DigScreen(onBack: () -> Unit) {
    val vm = nexusViewModel { DigViewModel(it) }
    val s by vm.snapshot.collectAsStateWithLifecycle()
    val tools by vm.tools.collectAsStateWithLifecycle()
    val sessions by vm.sessions.collectAsStateWithLifecycle()
    var editing by rememberSaveable { mutableStateOf<Long?>(null) }
    val field = s.topField?.field
    val hiveRate = s.profile.pollenPerSec

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item { ScreenHeader("AUTO DIG", "Ваши инструменты: эффективность и использование", onBack = onBack) }
        item {
            Text("Характеристики инструментов вводите сами (из описания в игре) — так расчёт останется честным.",
                style = MaterialTheme.typography.bodySmall, color = NexusColors.TextMuted)
        }
        item { NexusButton("Добавить инструмент", { editing = -1L }, Modifier.fillMaxWidth(), icon = Icons.Rounded.Add) }
        if (tools.isEmpty()) item { EmptyState(Icons.Rounded.Construction, "Нет инструментов", "Добавьте инструмент: пыльца за взмах и взмахов в секунду.") }

        val best = tools.maxByOrNull { effective(it, field?.dominantColor) }
        items(tools, key = { it.id }) { t ->
            val used = sessions.filter { it.toolId == t.id && !it.isOpen }
            GlassCard(onClick = { editing = t.id }, accent = if (t.active) NexusColors.Blue else null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(t.name, style = MaterialTheme.typography.titleSmall, color = NexusColors.TextPrimary)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (t.active) Pill("АКТИВЕН", NexusColors.Blue)
                            if (t == best && tools.size > 1) Pill("ЛУЧШИЙ ДЛЯ ПОЛЯ", NexusColors.Gold)
                            t.color?.let { Pill(it.title, NexusColors.pollen(it)) }
                        }
                    }
                    IconButton(onClick = { vm.delete(t.id) }) { Icon(Icons.Rounded.Delete, "Удалить", tint = NexusColors.TextMuted) }
                }
                InfoRow("Пыльца/сек от инструмента", Format.compact(t.pollenPerSecond))
                if (hiveRate != null && hiveRate > 0) {
                    InfoRow("Доля в вашем сборе", "${(t.pollenPerSecond / hiveRate * 100).roundToInt()}%")
                }
                if (field != null) InfoRow("На поле ${field.name.removeSuffix(" Field")}", Format.compact(effective(t, field.dominantColor)) + "/с")
                InfoRow("Использован в сессиях", "${used.size} · ${Format.minutesHuman(used.sumOf { it.durationMs(it.endedAt ?: 0) })}")
                if (!t.active) {
                    Spacer(Modifier.height(6.dp))
                    NexusChip("Сделать активным", false, { vm.setActive(t.id) }, accent = NexusColors.Blue)
                }
            }
        }
        item {
            GlassCard {
                Text("Рекомендации по сбору", style = MaterialTheme.typography.titleSmall, color = NexusColors.TextPrimary)
                listOf(
                    "Инструмент с бонусом цвета выгоден только на полях этого цвета — сверяйтесь со Smart Farm.",
                    "Отметьте активный инструмент: он будет записываться в фарм-сессии, и статистика покажет реальное использование.",
                    if (hiveRate == null) "Укажите скорость сбора на Dashboard, чтобы увидеть долю инструмента в общем сборе."
                    else "Если доля инструмента ниже 10%, вклад пчёл важнее — улучшайте улей через Best Hive AI."
                ).forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, color = NexusColors.TextSecondary) }
            }
        }
        item { Spacer(Modifier.height(8.dp)) }
    }

    editing?.let { id ->
        ToolDialog(tools.firstOrNull { it.id == id }, { editing = null }) { vm.save(it); editing = null }
    }
}

/** Цветной инструмент на поле своего цвета получает условный бонус +25% (оценка BEE NEXUS). */
private fun effective(t: DigTool, fieldColor: PollenColor?): Double =
    t.pollenPerSecond * if (t.color != null && t.color == fieldColor) 1.25 else 1.0

@Composable
private fun ToolDialog(existing: DigTool?, onDismiss: () -> Unit, onSave: (DigTool) -> Unit) {
    var name by rememberSaveable { mutableStateOf(existing?.name.orEmpty()) }
    var perSwing by rememberSaveable { mutableStateOf(existing?.pollenPerSwing?.toString().orEmpty()) }
    var perSec by rememberSaveable { mutableStateOf(existing?.swingsPerSecond?.toString().orEmpty()) }
    var color by rememberSaveable { mutableStateOf(existing?.color?.name) }
    val a = Format.parseDouble(perSwing)
    val b = Format.parseDouble(perSec)
    NexusDialog(if (existing == null) "Новый инструмент" else "Инструмент", onDismiss,
        confirmEnabled = name.isNotBlank() && a != null && b != null && a >= 0 && b >= 0, onConfirm = {
            onSave(DigTool(existing?.id ?: 0, name.trim(), a ?: 0.0, b ?: 0.0, PollenColor.entries.firstOrNull { it.name == color }, existing?.active ?: false))
        }) {
        NexusTextField(name, { name = it }, "Название")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NexusTextField(perSwing, { perSwing = it }, "Пыльца/взмах", Modifier.weight(1f), decimal = true)
            NexusTextField(perSec, { perSec = it }, "Взмахов/сек", Modifier.weight(1f), decimal = true)
        }
        Text("Бонус цвета", style = MaterialTheme.typography.labelMedium)
        ColorChips(PollenColor.entries.firstOrNull { it.name == color }, { color = it?.name }, noneLabel = "Нет")
    }
}
