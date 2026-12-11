package com.beenexus.features.autocollect

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Inventory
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
import com.beenexus.core.models.CollectGoal
import com.beenexus.core.models.GoalCategory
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
import com.beenexus.design.SectionHeader
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class CollectViewModel(private val c: AppContainer) : ViewModel() {
    val goals: StateFlow<List<CollectGoal>> = c.goals.goals.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    fun save(g: CollectGoal) = viewModelScope.launch { c.goals.save(g) }
    fun delete(id: Long) = viewModelScope.launch { c.goals.delete(id) }
}

@Composable
fun CollectScreen(onBack: () -> Unit) {
    val vm = nexusViewModel { CollectViewModel(it) }
    val goals by vm.goals.collectAsStateWithLifecycle()
    var editing by rememberSaveable { mutableStateOf<Long?>(null) }   // -1 = новая цель
    var adding by rememberSaveable { mutableStateOf<Long?>(null) }    // id цели для добавления количества

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item { ScreenHeader("AUTO COLLECT", "Цели по ресурсам, жетонам и способностям", onBack = onBack) }
        item { NexusButton("Новая цель", { editing = -1L }, Modifier.fillMaxWidth(), icon = Icons.Rounded.Add) }
        if (goals.isEmpty()) item {
            EmptyState(Icons.Rounded.Inventory, "Целей нет", "Например: «Blue Extract — 10 шт.» или «Жетоны Haste — 50». Обновляйте прогресс после игры.")
        }
        GoalCategory.entries.forEach { cat ->
            val list = goals.filter { it.category == cat }
            if (list.isNotEmpty()) {
                item { SectionHeader(cat.title, "${list.count { it.current >= it.target }}/${list.size} выполнено") }
                items(list, key = { it.id }) { g ->
                    GlassCard(onClick = { editing = g.id }, accent = if (g.current >= g.target) NexusColors.Success else null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(g.resource, style = MaterialTheme.typography.titleSmall, color = NexusColors.TextPrimary, modifier = Modifier.weight(1f))
                            if (g.current >= g.target) Pill("ГОТОВО", NexusColors.Success)
                            IconButton(onClick = { vm.delete(g.id) }) { Icon(Icons.Rounded.Delete, "Удалить", tint = NexusColors.TextMuted) }
                        }
                        Text("${Format.compact(g.current)} / ${Format.compact(g.target)}", color = NexusColors.TextSecondary, style = MaterialTheme.typography.bodySmall)
                        NexusProgress(g.ratio.toFloat(), color = NexusColors.Gold)
                        Spacer(Modifier.height(6.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(1L, 10L, 100L).forEach { step ->
                                NexusChip("+$step", false, { vm.save(g.copy(current = g.current + step)) }, accent = NexusColors.Gold)
                            }
                            NexusChip("+ …", false, { adding = g.id })
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(8.dp)) }
    }

    editing?.let { id ->
        val existing = goals.firstOrNull { it.id == id }
        GoalDialog(existing, onDismiss = { editing = null }) { vm.save(it); editing = null }
    }
    adding?.let { id ->
        val g = goals.firstOrNull { it.id == id }
        if (g != null) {
            var amount by rememberSaveable { mutableStateOf("") }
            NexusDialog("Добавить к «${g.resource}»", { adding = null }, "Добавить", onConfirm = {
                Format.parseLong(amount)?.let { vm.save(g.copy(current = g.current + it)) }
                adding = null
            }) { NexusTextField(amount, { amount = it }, "Количество", numeric = true) }
        }
    }
}

@Composable
private fun GoalDialog(existing: CollectGoal?, onDismiss: () -> Unit, onSave: (CollectGoal) -> Unit) {
    var name by rememberSaveable { mutableStateOf(existing?.resource.orEmpty()) }
    var target by rememberSaveable { mutableStateOf(existing?.target?.toString().orEmpty()) }
    var current by rememberSaveable { mutableStateOf(existing?.current?.toString() ?: "0") }
    var cat by rememberSaveable { mutableStateOf((existing?.category ?: GoalCategory.RESOURCE).name) }
    val t = Format.parseLong(target)
    NexusDialog(if (existing == null) "Новая цель" else "Цель", onDismiss, confirmEnabled = name.isNotBlank() && t != null && t > 0, onConfirm = {
        onSave(CollectGoal(existing?.id ?: 0, name.trim(), GoalCategory.valueOf(cat), t ?: 1, Format.parseLong(current) ?: 0))
    }) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            GoalCategory.entries.forEach { c -> NexusChip(c.title, cat == c.name, { cat = c.name }) }
        }
        NexusTextField(name, { name = it }, "Ресурс / жетон / способность")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NexusTextField(current, { current = it }, "Сейчас", Modifier.weight(1f), numeric = true)
            NexusTextField(target, { target = it }, "Цель", Modifier.weight(1f), numeric = true)
        }
    }
}
