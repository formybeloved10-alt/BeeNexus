package com.beenexus.features.autoquest

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Flag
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
import com.beenexus.core.models.PollenColor
import com.beenexus.core.models.Quest
import com.beenexus.data.NexusSnapshot
import com.beenexus.data.catalog.GameCatalog
import com.beenexus.design.EmptyState
import com.beenexus.design.GlassCard
import com.beenexus.design.NexusButton
import com.beenexus.design.NexusChip
import com.beenexus.design.NexusColors
import com.beenexus.design.NexusDialog
import com.beenexus.design.NexusProgress
import com.beenexus.design.NexusTextField
import com.beenexus.design.Pill
import com.beenexus.design.ScreenHeader
import com.beenexus.design.Stepper
import com.beenexus.features.shared.ColorChips
import com.beenexus.features.shared.FieldChips
import com.beenexus.features.smartfarm.domain.FarmContext
import com.beenexus.features.smartfarm.domain.SmartFarmEngine
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class QuestViewModel(private val c: AppContainer) : ViewModel() {
    val snapshot: StateFlow<NexusSnapshot> = c.state.snapshot
    private val engine: SmartFarmEngine = c.smartFarm
    fun save(q: Quest) = viewModelScope.launch { c.quests.save(q) }
    fun delete(id: Long) = viewModelScope.launch { c.quests.delete(id) }

    /** Лучшее поле именно для этого задания (Smart Farm с одним заданием в фокусе). */
    fun bestFieldFor(q: Quest, s: NexusSnapshot): String? {
        if (q.fieldId != null) return GameCatalog.field(q.fieldId)?.name
        val recs = engine.recommend(FarmContext(s.hive, s.profile.specialization, listOf(q.copy(priority = 3)), s.activeBoosts, s.settings.unavailableFields, s.now))
        return recs.firstOrNull { !it.locked }?.field?.name
    }
}

@Composable
fun QuestScreen(onBack: () -> Unit) {
    val vm = nexusViewModel { QuestViewModel(it) }
    val s by vm.snapshot.collectAsStateWithLifecycle()
    var editing by rememberSaveable { mutableStateOf<Long?>(null) }
    val active = s.quests.filter { !it.done }.sortedWith(compareByDescending<Quest> { it.priority }.thenByDescending { it.ratio })
    val done = s.quests.filter { it.done }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item { ScreenHeader("AUTO QUEST", "Задания, прогресс и где их выполнять", onBack = onBack) }
        item { NexusButton("Добавить задание", { editing = -1L }, Modifier.fillMaxWidth(), icon = Icons.Rounded.Add) }
        if (s.quests.isEmpty()) item {
            EmptyState(Icons.Rounded.Flag, "Заданий нет", "Перенесите задание из игры: что собрать, сколько и где. Smart Priority учтёт его.")
        }
        items(active, key = { it.id }) { q ->
            GlassCard(onClick = { editing = q.id }, accent = NexusColors.Violet) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(q.title, style = MaterialTheme.typography.titleSmall, color = NexusColors.TextPrimary)
                        if (q.giver.isNotBlank()) Text(q.giver, style = MaterialTheme.typography.bodySmall, color = NexusColors.TextSecondary)
                    }
                    Pill("P${q.priority}", if (q.priority == 3) NexusColors.Danger else NexusColors.Gold)
                    IconButton(onClick = { vm.delete(q.id) }) { Icon(Icons.Rounded.Delete, "Удалить", tint = NexusColors.TextMuted) }
                }
                Text("${Format.compact(q.progress)} / ${Format.compact(q.target)}", style = MaterialTheme.typography.bodySmall, color = NexusColors.TextSecondary)
                NexusProgress(q.ratio.toFloat(), color = NexusColors.pollen(q.colorRequirement))
                Spacer(Modifier.height(4.dp))
                Text("Рекомендация: ${vm.bestFieldFor(q, s) ?: "добавьте пчёл в улей"}", style = MaterialTheme.typography.bodySmall, color = NexusColors.Gold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val step = (q.target / 10).coerceAtLeast(1)
                    NexusChip("+${Format.compact(step)}", false, { vm.save(q.copy(progress = q.progress + step)) }, accent = NexusColors.Gold)
                    NexusChip("Выполнено", false, { vm.save(q.copy(progress = q.target, done = true)) }, accent = NexusColors.Success)
                }
            }
        }
        if (done.isNotEmpty()) {
            item { Text("Выполненные: ${done.size}", style = MaterialTheme.typography.labelMedium, color = NexusColors.TextMuted) }
            items(done.take(10), key = { it.id }) { q ->
                GlassCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(q.title, color = NexusColors.TextSecondary, modifier = Modifier.weight(1f))
                        IconButton(onClick = { vm.delete(q.id) }) { Icon(Icons.Rounded.Delete, "Удалить", tint = NexusColors.TextMuted) }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(8.dp)) }
    }

    editing?.let { id ->
        QuestDialog(s.quests.firstOrNull { it.id == id }, { editing = null }) { vm.save(it); editing = null }
    }
}

@Composable
private fun QuestDialog(existing: Quest?, onDismiss: () -> Unit, onSave: (Quest) -> Unit) {
    var title by rememberSaveable { mutableStateOf(existing?.title.orEmpty()) }
    var giver by rememberSaveable { mutableStateOf(existing?.giver.orEmpty()) }
    var target by rememberSaveable { mutableStateOf(existing?.target?.toString().orEmpty()) }
    var progress by rememberSaveable { mutableStateOf(existing?.progress?.toString() ?: "0") }
    var priority by rememberSaveable { mutableStateOf(existing?.priority ?: 2) }
    var color by rememberSaveable { mutableStateOf(existing?.colorRequirement?.name) }
    var field by rememberSaveable { mutableStateOf(existing?.fieldId) }
    val t = Format.parseLong(target)
    NexusDialog(if (existing == null) "Новое задание" else "Задание", onDismiss, confirmEnabled = title.isNotBlank() && t != null && t > 0, onConfirm = {
        onSave(Quest(existing?.id ?: 0, title.trim(), giver.trim(), PollenColor.entries.firstOrNull { it.name == color }, field,
            t ?: 1, Format.parseLong(progress) ?: 0, priority, existing?.done ?: false))
    }) {
        Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            NexusTextField(title, { title = it }, "Что нужно сделать")
            NexusTextField(giver, { giver = it }, "От кого (необязательно)")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NexusTextField(progress, { progress = it }, "Прогресс", Modifier.weight(1f), numeric = true)
                NexusTextField(target, { target = it }, "Цель", Modifier.weight(1f), numeric = true)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Приоритет", modifier = Modifier.weight(1f))
                Stepper(priority, { priority = it }, 1..3)
            }
            Text("Цвет пыльцы", style = MaterialTheme.typography.labelMedium)
            ColorChips(PollenColor.entries.firstOrNull { it.name == color }, { color = it?.name })
            Text("Конкретное поле", style = MaterialTheme.typography.labelMedium)
            FieldChips(field, { field = it })
        }
    }
}
