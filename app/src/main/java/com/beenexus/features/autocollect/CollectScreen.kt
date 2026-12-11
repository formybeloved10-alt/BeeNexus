package com.beenexus.features.autocollect

import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.platform.LocalContext
import com.beenexus.core.models.CooldownStatus
import com.beenexus.data.NexusSnapshot
import com.beenexus.data.catalog.GameCatalog
import com.beenexus.features.shared.rememberNow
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
    val snapshot: StateFlow<NexusSnapshot> = c.state.snapshot

    /** «Забрал»: старт таймера и напоминание к готовности. @return false, если уведомления запрещены. */
    fun markUsed(st: CooldownStatus): Boolean {
        viewModelScope.launch { c.cooldowns.markUsed(st.dispenser.id) }
        return c.reminders.schedule("cd_${st.dispenser.id}", System.currentTimeMillis() + st.minutes * 60_000L,
            "${st.dispenser.name} готов", "Перезарядка закончилась — можно забирать.")
    }

    fun reset(id: String) = viewModelScope.launch { c.cooldowns.reset(id); c.reminders.cancel("cd_$id") }
    fun setOverride(id: String, minutes: Int?) = viewModelScope.launch { c.cooldowns.setOverride(id, minutes) }
    fun save(g: CollectGoal) = viewModelScope.launch { c.goals.save(g) }
    fun delete(id: Long) = viewModelScope.launch { c.goals.delete(id) }
}

@Composable
fun CollectScreen(onBack: () -> Unit) {
    val vm = nexusViewModel { CollectViewModel(it) }
    val goals by vm.goals.collectAsStateWithLifecycle()
    val snap by vm.snapshot.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(0) }
    var overriding by rememberSaveable { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val now = rememberNow()
    var editing by rememberSaveable { mutableStateOf<Long?>(null) }   // -1 = новая цель
    var adding by rememberSaveable { mutableStateOf<Long?>(null) }    // id цели для добавления количества

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item { ScreenHeader("AUTO COLLECT", "Кулдауны диспенсеров, цели, жетоны и способности", onBack = onBack) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NexusChip("Кулдауны (${snap.readyCooldowns.size} готово)", tab == 0, { tab = 0 }, accent = NexusColors.Gold)
                NexusChip("Цели", tab == 1, { tab = 1 })
            }
        }
        if (tab == 0) {
            item {
                Text("Нажми «Забрал» сразу после сбора в игре — пойдёт таймер и придёт напоминание. Время перезарядки справочное, его можно изменить.",
                    style = MaterialTheme.typography.bodySmall, color = NexusColors.TextMuted)
            }
            items(snap.cooldowns, key = { "cd_${it.dispenser.id}" }) { st ->
                val remaining = st.readyAt?.let { (it - now).coerceAtLeast(0) } ?: 0L
                val ready = st.tracked && remaining == 0L
                GlassCard(Modifier.animateItem(), accent = if (ready) NexusColors.Success else null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(st.dispenser.name, style = MaterialTheme.typography.titleSmall, color = NexusColors.TextPrimary)
                            Text(st.dispenser.reward, style = MaterialTheme.typography.bodySmall, color = NexusColors.TextSecondary)
                        }
                        when {
                            !st.tracked -> Pill("НЕ ОТМЕЧЕН", NexusColors.TextMuted)
                            ready -> Pill("ГОТОВО", NexusColors.Success)
                            else -> Text(Format.duration(remaining), style = MaterialTheme.typography.titleMedium, color = NexusColors.Gold)
                        }
                    }
                    if (st.tracked && !ready) NexusProgress(1f - remaining.toFloat() / (st.minutes * 60_000f), color = NexusColors.Gold, height = 4.dp)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        NexusChip("✓ Забрал", false, {
                            if (!vm.markUsed(st)) Toast.makeText(context, "Таймер идёт, но уведомление не придёт: разрешите уведомления", Toast.LENGTH_SHORT).show()
                        }, accent = NexusColors.Success)
                        NexusChip("⏱ ${Format.minutesHuman(st.minutes * 60_000L)}", false, { overriding = st.dispenser.id })
                        if (st.tracked) NexusChip("Сброс", false, { vm.reset(st.dispenser.id) })
                    }
                }
            }
        } else {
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
        }
        item { Spacer(Modifier.height(8.dp)) }
    }

    overriding?.let { id ->
        val d = GameCatalog.dispenser(id)
        val st = snap.cooldowns.firstOrNull { it.dispenser.id == id }
        if (d != null && st != null) {
            var minutes by rememberSaveable { mutableStateOf(st.minutes.toString()) }
            NexusDialog("Перезарядка: ${d.name}", { overriding = null }, "Сохранить", onConfirm = {
                vm.setOverride(id, minutes.toIntOrNull()?.takeIf { it > 0 && it != d.cooldownMinutes })
                overriding = null
            }) {
                Text("Справочно: ${Format.minutesHuman(d.cooldownMinutes * 60_000L)}", style = MaterialTheme.typography.bodySmall)
                NexusTextField(minutes, { minutes = it }, "Минут", numeric = true)
            }
        }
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
