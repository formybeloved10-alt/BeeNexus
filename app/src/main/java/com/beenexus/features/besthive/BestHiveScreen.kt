package com.beenexus.features.besthive

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Compare
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beenexus.core.common.nexusViewModel
import com.beenexus.core.models.HiveBee
import com.beenexus.core.models.Rarity
import com.beenexus.data.catalog.GameCatalog
import com.beenexus.data.repository.SavedHive
import com.beenexus.design.ButtonStyle
import com.beenexus.design.EmptyState
import com.beenexus.design.GlassCard
import com.beenexus.design.InfoRow
import com.beenexus.design.NexusButton
import com.beenexus.design.NexusChip
import com.beenexus.design.NexusColors
import com.beenexus.design.NexusDialog
import com.beenexus.design.NexusProgress
import com.beenexus.design.NexusTextField
import com.beenexus.design.Pill
import com.beenexus.design.ScreenHeader
import com.beenexus.design.SectionHeader
import com.beenexus.design.Stepper
import com.beenexus.features.besthive.domain.BestHiveOutcome
import com.beenexus.features.besthive.domain.BestHiveResult
import com.beenexus.features.besthive.domain.HivePreset
import com.beenexus.features.dashboard.ProfileEditorDialog
import kotlin.math.roundToInt

fun rarityColor(r: Rarity) = when (r) {
    Rarity.COMMON -> NexusColors.TextSecondary
    Rarity.RARE -> NexusColors.BlueSoft
    Rarity.EPIC -> NexusColors.VioletSoft
    Rarity.LEGENDARY -> NexusColors.Gold
    Rarity.MYTHIC -> NexusColors.Danger
    Rarity.EVENT -> NexusColors.Success
}

@Composable
fun BestHiveScreen() {
    val vm = nexusViewModel { BestHiveViewModel(it) }
    val s by vm.snapshot.collectAsStateWithLifecycle()
    val preset by vm.preset.collectAsStateWithLifecycle()
    val plan by vm.plan.collectAsStateWithLifecycle()
    val saved by vm.savedHives.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var picking by rememberSaveable { mutableStateOf(false) }
    var quick by rememberSaveable { mutableStateOf(false) }
    var editingInputs by rememberSaveable { mutableStateOf(false) }
    var comparing by rememberSaveable { mutableStateOf(false) }
    var naming by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(message) {
        message?.let { Toast.makeText(context, it, Toast.LENGTH_LONG).show(); vm.consumeMessage() }
    }

    val p = s.profile
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { ScreenHeader("Best Hive AI", "Подбор специализации по всему составу улья") }

        item {
            GlassCard(onClick = { editingInputs = true }) {
                SectionHeader("Входные данные", "Нажмите, чтобы изменить")
                InfoRow("Слотов", p.slots.toString())
                InfoRow("Пчёл в улье", "${s.hive.size}")
                InfoRow("Бюджет", "${p.budgetJelly} Royal Jelly")
                InfoRow("Амулеты (С/К/Б)", if (p.amuletsEntered) "${p.amuletBlue}% / ${p.amuletRed}% / ${p.amuletWhite}%" else "не указаны")
            }
        }

        item {
            Column {
                SectionHeader("Улей", "${s.hive.size}/${p.slots}", action = {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        NexusChip("⚡ Быстро", false, { quick = true }, accent = NexusColors.Gold)
                        NexusChip("+ Пчела", false, { picking = true }, accent = NexusColors.Gold)
                    }
                })
                if (s.hive.isEmpty()) {
                    EmptyState(Icons.Rounded.AutoAwesome, "Улей пуст", "Быстрый ввод: счётчиками −/+ или одной строкой вроде «cool x5 10, bubble 12». Займёт около минуты.") {
                        NexusButton("⚡ Быстрый ввод улья", { quick = true }, icon = Icons.Rounded.Add)
                    }
                }
            }
        }

        items(s.hive, key = { "bee_${it.id}" }) { bee ->
            BeeRow(bee, onChange = vm::updateBee, onRemove = { vm.removeBee(bee.id) }, modifier = Modifier.animateItem())
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SectionHeader("Пресет")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    HivePreset.entries.forEach { pr -> NexusChip(pr.title.removePrefix("Best ").removeSuffix(" Hive"), preset == pr, { vm.setPreset(pr) }) }
                }
                Text(preset.description, style = MaterialTheme.typography.bodySmall, color = NexusColors.TextSecondary)
            }
        }

        item {
            if (plan.running) {
                Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.Center) {
                    CircularProgressIndicator(color = NexusColors.Violet)
                }
            } else {
                NexusButton("Анализировать BLUE / RED / WHITE", vm::analyze, Modifier.fillMaxWidth(), icon = Icons.Rounded.AutoAwesome, enabled = s.hive.isNotEmpty())
            }
        }

        when (val out = plan.outcome) {
            is BestHiveOutcome.InvalidInput -> item {
                GlassCard(accent = NexusColors.Danger) {
                    Text("Недостаточно данных", style = MaterialTheme.typography.titleMedium, color = NexusColors.TextPrimary)
                    out.issues.forEach { Text("• $it", color = NexusColors.TextSecondary) }
                }
            }
            is BestHiveOutcome.Success -> resultItems(out.result, plan, vm, onCompare = { comparing = true }, onSave = { naming = true })
            null -> Unit
        }

        if (saved.isNotEmpty()) {
            item { SectionHeader("Сохранённые пресеты и планы") }
            items(saved, key = { "preset_${it.id}" }) { h -> SavedHiveRow(h) { vm.deletePreset(h.id) } }
        }
        item { Spacer(Modifier.height(8.dp)) }
    }

    if (quick) QuickHiveDialog(
        current = s.hive,
        slots = p.slots,
        onDismiss = { quick = false },
        onApplyCounts = { counts, level -> vm.applyCounts(counts, level); quick = false },
        onApplyText = { entries, replace -> vm.applyParsed(entries, replace); quick = false }
    )
    if (picking) BeePickerDialog(onDismiss = { picking = false }) { id, lvl, gifted -> vm.addBee(id, lvl, gifted); picking = false }
    if (editingInputs) ProfileEditorDialog(p, onDismiss = { editingInputs = false }) { vm.saveProfile(it); editingInputs = false }
    if (comparing) CompareDialog(plan.result, saved) { comparing = false }
    if (naming) {
        var name by rememberSaveable { mutableStateOf("") }
        NexusDialog("Save Preset", { naming = false }, "Сохранить", onConfirm = { vm.savePreset(name); naming = false }) {
            NexusTextField(name, { name = it }, "Название пресета")
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.resultItems(
    r: BestHiveResult,
    plan: PlanUiState,
    vm: BestHiveViewModel,
    onCompare: () -> Unit,
    onSave: () -> Unit
) {
    item {
        GlassCard(accent = NexusColors.pollen(r.recommended.color)) {
            Text("РЕКОМЕНДАЦИЯ", style = MaterialTheme.typography.labelSmall, color = NexusColors.TextSecondary)
            Text(r.recommended.title, style = MaterialTheme.typography.displaySmall, color = NexusColors.pollen(r.recommended.color))
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Уверенность анализа", color = NexusColors.TextSecondary, modifier = Modifier.weight(1f))
                Text("${r.confidence}%", style = MaterialTheme.typography.titleMedium, color = NexusColors.Gold)
            }
            NexusProgress(r.confidence / 100f, color = NexusColors.Gold)
            Spacer(Modifier.height(8.dp))
            InfoRow("Пресет", r.preset.title)
            InfoRow("Стоимость принятых изменений", "${plan.acceptedCost} RJ (оценка)")
            InfoRow("Пчёл своего цвета после плана", r.best.coreBees.toString())
        }
    }
    item {
        GlassCard {
            SectionHeader("Сравнение специализаций", "сейчас → после плана")
            val top = r.analyses.maxOf { it.projectedScore }.coerceAtLeast(1e-9)
            r.analyses.sortedByDescending { it.projectedScore }.forEach { a ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(a.spec.title, color = NexusColors.TextPrimary, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    Text("${(a.currentScore / top * 100).roundToInt()}% → ${(a.projectedScore / top * 100).roundToInt()}%", color = NexusColors.TextSecondary)
                }
                NexusProgress((a.projectedScore / top).toFloat(), color = NexusColors.pollen(a.spec.color))
                if (!a.withinBudget) Text("Превышает бюджет: ${a.planCost} RJ", color = NexusColors.Warning, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(8.dp))
            }
        }
    }
    if (r.issues.isNotEmpty()) item {
        GlassCard(accent = NexusColors.Warning) {
            r.issues.forEach {
                Row { Icon(Icons.Rounded.Warning, null, tint = NexusColors.Warning, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text(it, style = MaterialTheme.typography.bodySmall, color = NexusColors.TextSecondary) }
            }
        }
    }
    item {
        GlassCard {
            SectionHeader("Заменить", if (plan.editing) "Edit Plan: отметьте шаги, которые принимаете" else "${r.replace.size} шаг(ов)")
            if (r.replace.isEmpty()) Text("Замен не требуется.", color = NexusColors.TextSecondary)
            r.replace.forEach { ch ->
                val on = ch.slot in plan.accepted
                Row(
                    Modifier.fillMaxWidth().clickable(enabled = plan.editing) { vm.toggleChange(ch.slot) }.padding(vertical = 6.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        if (on) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked, null,
                        tint = if (on) NexusColors.Success else NexusColors.TextMuted, modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Слот ${ch.slot}: ${ch.from?.let { GameCatalog.bee(it.typeId)?.name } ?: "пусто"} → ${GameCatalog.bee(ch.toTypeId)?.name}",
                            style = MaterialTheme.typography.titleSmall, color = NexusColors.TextPrimary)
                        Text(ch.reason, style = MaterialTheme.typography.bodySmall, color = NexusColors.TextSecondary)
                    }
                    Pill("${ch.cost} RJ", NexusColors.Gold)
                }
            }
        }
    }
    item {
        GlassCard {
            SectionHeader("Оставить", "${r.keep.size} пчёл")
            r.keep.take(20).forEach { k ->
                Text("• Слот ${k.bee.slot} ${GameCatalog.bee(k.bee.typeId)?.name}: ${k.reason}", style = MaterialTheme.typography.bodySmall, color = NexusColors.TextSecondary)
            }
            if (r.keep.size > 20) Text("…и ещё ${r.keep.size - 20}", style = MaterialTheme.typography.bodySmall, color = NexusColors.TextMuted)
        }
    }
    item {
        GlassCard {
            SectionHeader("Недостающие пчёлы")
            if (r.missing.isEmpty()) Text("Все пчёлы плана уже есть в улье.", color = NexusColors.TextSecondary)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                r.missing.forEach { id -> GameCatalog.bee(id)?.let { Pill(it.name, rarityColor(it.rarity)) } }
            }
        }
    }
    item {
        GlassCard {
            SectionHeader("Почему так")
            r.explanations.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, color = NexusColors.TextSecondary) }
        }
    }
    item {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("План не расходует ресурсы и не меняет игру — все замены вы делаете сами.",
                style = MaterialTheme.typography.bodySmall, color = NexusColors.TextMuted)
            if (!plan.confirmed) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NexusButton("Confirm Plan", vm::confirmPlan, Modifier.weight(1f), icon = Icons.Rounded.Done)
                    NexusButton("Cancel", vm::cancelPlan, Modifier.weight(1f), style = ButtonStyle.Secondary, icon = Icons.Rounded.Close)
                }
            } else {
                NexusButton("План выполнен — обновить улей в приложении", vm::markPlanDone, Modifier.fillMaxWidth(), icon = Icons.Rounded.CheckCircle)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NexusButton(if (plan.editing) "Готово" else "Edit Plan", vm::toggleEdit, Modifier.weight(1f), style = ButtonStyle.Secondary, icon = Icons.Rounded.Edit)
                NexusButton("Save Preset", onSave, Modifier.weight(1f), style = ButtonStyle.Secondary, icon = Icons.Rounded.Save)
            }
            NexusButton("Compare Hives", onCompare, Modifier.fillMaxWidth(), style = ButtonStyle.Ghost, icon = Icons.Rounded.Compare)
        }
    }
}

@Composable
private fun BeeRow(bee: HiveBee, onChange: (HiveBee) -> Unit, onRemove: () -> Unit, modifier: Modifier = Modifier) {
    val type = GameCatalog.bee(bee.typeId)
    GlassCard(modifier, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(NexusColors.pollen(type?.color)))
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text("${bee.slot}. ${type?.name ?: bee.typeId}", style = MaterialTheme.typography.titleSmall, color = NexusColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    type?.let { Pill(it.rarity.title, rarityColor(it.rarity)) }
                    if (bee.gifted) Pill("Gifted", NexusColors.Gold)
                }
            }
            IconButton(onClick = { onChange(bee.copy(locked = !bee.locked)) }) {
                Icon(if (bee.locked) Icons.Rounded.Lock else Icons.Rounded.LockOpen, "Закрепить", tint = if (bee.locked) NexusColors.Gold else NexusColors.TextMuted)
            }
            IconButton(onClick = onRemove) { Icon(Icons.Rounded.Delete, "Удалить", tint = NexusColors.TextMuted) }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Уровень", color = NexusColors.TextSecondary, style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.width(8.dp))
            Stepper(bee.level, { onChange(bee.copy(level = it)) }, 1..25)
            Spacer(Modifier.weight(1f))
            NexusChip("Gifted", bee.gifted, { onChange(bee.copy(gifted = !bee.gifted)) }, accent = NexusColors.Gold)
        }
    }
}

@Composable
private fun SavedHiveRow(h: SavedHive, onDelete: () -> Unit) {
    GlassCard(accent = if (h.active) NexusColors.pollen(h.spec.color) else null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(h.name, style = MaterialTheme.typography.titleSmall, color = NexusColors.TextPrimary)
                    if (h.active) { Spacer(Modifier.width(6.dp)); Pill("АКТИВНЫЙ", NexusColors.Success) }
                }
                Text("${h.preset} · ${h.spec.title} · ${h.confidence}% · ${h.cost} RJ", style = MaterialTheme.typography.bodySmall, color = NexusColors.TextSecondary)
            }
            IconButton(onClick = onDelete) { Icon(Icons.Rounded.Delete, "Удалить", tint = NexusColors.TextMuted) }
        }
        h.steps.take(3).forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, color = NexusColors.TextMuted, maxLines = 2, overflow = TextOverflow.Ellipsis) }
    }
}

@Composable
private fun BeePickerDialog(onDismiss: () -> Unit, onPick: (String, Int, Boolean) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var level by rememberSaveable { mutableStateOf(1) }
    var gifted by rememberSaveable { mutableStateOf(false) }
    val list = GameCatalog.bees.filter { it.name.contains(query, ignoreCase = true) }
    NexusDialog("Добавить пчелу", onDismiss, "Добавить", confirmEnabled = selected != null, onConfirm = {
        selected?.let { onPick(it, level, gifted) }
    }) {
        NexusTextField(query, { query = it }, "Поиск")
        Column(Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState())) {
            list.forEach { b ->
                Row(
                    Modifier.fillMaxWidth().clip(CircleShape)
                        .background(if (selected == b.id) NexusColors.Violet.copy(alpha = 0.25f) else androidx.compose.ui.graphics.Color.Transparent)
                        .clickable { selected = b.id }.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(NexusColors.pollen(b.color)))
                    Spacer(Modifier.width(8.dp))
                    Text(b.name, color = NexusColors.TextPrimary, modifier = Modifier.weight(1f))
                    Pill(b.rarity.title, rarityColor(b.rarity))
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Уровень", modifier = Modifier.weight(1f))
            Stepper(level, { level = it }, 1..25)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Gifted", modifier = Modifier.weight(1f))
            com.beenexus.design.NexusSwitch(gifted, { gifted = it })
        }
    }
}

@Composable
private fun CompareDialog(current: BestHiveResult?, saved: List<SavedHive>, onDismiss: () -> Unit) {
    NexusDialog("Compare Hives", onDismiss, "Закрыть", onConfirm = onDismiss, dismissText = "") {
        Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (current != null) {
                Text("Текущий анализ (${current.preset.title})", style = MaterialTheme.typography.titleSmall, color = NexusColors.TextPrimary)
                current.analyses.sortedByDescending { it.projectedScore }.forEach { a ->
                    InfoRow(a.spec.title, "${"%.1f".format(a.projectedScore)} · ${a.planCost} RJ · ${a.changes.size} шаг.", NexusColors.pollen(a.spec.color))
                }
            }
            if (saved.isNotEmpty()) {
                Text("Сохранённые", style = MaterialTheme.typography.titleSmall, color = NexusColors.TextPrimary)
                val top = saved.maxOf { it.score }.coerceAtLeast(1e-9)
                saved.forEach { h ->
                    Column {
                        InfoRow(h.name, "${h.spec.title} · ${h.cost} RJ", NexusColors.pollen(h.spec.color))
                        NexusProgress((h.score / top).toFloat(), color = NexusColors.pollen(h.spec.color), height = 5.dp)
                    }
                }
            }
            if (current == null && saved.isEmpty()) Text("Запустите анализ или сохраните пресет, чтобы сравнить улья.")
        }
    }
}
