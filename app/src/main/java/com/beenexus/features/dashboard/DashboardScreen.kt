package com.beenexus.features.dashboard

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.LocalFlorist
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Opacity
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.widget.Toast
import com.beenexus.core.common.Format
import com.beenexus.core.common.nexusViewModel
import com.beenexus.core.models.DataSource
import com.beenexus.core.models.HiveSpec
import com.beenexus.core.models.ModuleId
import com.beenexus.core.models.PlayerProfile
import com.beenexus.data.catalog.GameCatalog
import com.beenexus.design.ButtonStyle
import com.beenexus.design.GlassCard
import com.beenexus.design.InfoRow
import com.beenexus.design.NexusButton
import com.beenexus.design.NexusChip
import com.beenexus.design.NexusColors
import com.beenexus.design.NexusDialog
import com.beenexus.design.NexusProgress
import com.beenexus.design.NexusTextField
import com.beenexus.design.Pill
import com.beenexus.design.SectionHeader
import com.beenexus.design.StatTile
import com.beenexus.features.autoimport.AutoImportCard
import com.beenexus.features.shared.StartSessionDialog
import com.beenexus.features.shared.StopSessionDialog
import com.beenexus.features.shared.rememberNow
import com.beenexus.features.smartfarm.honeyRange
import com.beenexus.features.smartfarm.qualityColor

@Composable
fun DashboardScreen(onOpenModule: (ModuleId) -> Unit, onOpenRoute: (String) -> Unit) {
    val context = LocalContext.current
    val vm = nexusViewModel { DashboardViewModel(it, context) }
    val s by vm.snapshot.collectAsStateWithLifecycle()
    val importState by vm.import.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val now = rememberNow()

    var editing by rememberSaveable { mutableStateOf(false) }
    var starting by rememberSaveable { mutableStateOf(false) }
    var stopping by rememberSaveable { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) vm.importScreenshot(uri)
    }

    LaunchedEffect(message) {
        message?.let {
            Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
            vm.consumeMessage()
        }
    }

    val p = s.profile
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("BEE NEXUS", style = MaterialTheme.typography.displaySmall, color = NexusColors.TextPrimary)
                    Text("Companion для Bee Swarm Simulator", style = MaterialTheme.typography.bodySmall, color = NexusColors.TextSecondary)
                }
                val sourceText = when (p.source) {
                    DataSource.NONE -> "Нет данных"
                    else -> p.source.title + " · " + Format.minutesHuman(now - p.updatedAt) + " назад"
                }
                Pill(sourceText, if (p.source == DataSource.NONE) NexusColors.Warning else NexusColors.Success)
            }
        }

        if (p.source == DataSource.NONE && s.loaded) {
            item {
                GlassCard(accent = NexusColors.Gold) {
                    Text("Добавьте свои игровые данные", style = MaterialTheme.typography.titleMedium, color = NexusColors.TextPrimary)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "BEE NEXUS не подключается к Roblox и не читает игру. Введите мёд и рюкзак вручную или импортируйте скриншот — " +
                            "до этого показатели будут «—», а не выдуманные числа.",
                        style = MaterialTheme.typography.bodyMedium, color = NexusColors.TextSecondary
                    )
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NexusButton("Ввести данные", { editing = true }, Modifier.weight(1f), icon = Icons.Rounded.Edit)
                NexusButton("Скриншот", {
                    picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }, Modifier.weight(1f), style = ButtonStyle.Secondary, icon = Icons.Rounded.Image)
            }
        }

        item { AutoImportCard(compact = true) }

        item {
            val fill = p.bagFill
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatTile("Honey", Format.compact(p.honey), Modifier.weight(1f), NexusColors.Gold, Icons.Rounded.Opacity, numeric = p.honey)
                    StatTile("Pollen", Format.compact(p.pollen), Modifier.weight(1f), NexusColors.Blue, Icons.Rounded.LocalFlorist, numeric = p.pollen)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatTile("Bag Capacity", Format.compact(p.bagCapacity), Modifier.weight(1f), NexusColors.Violet, Icons.Rounded.Inventory2,
                        hint = fill?.let { "заполнено ${Format.percent(it)}" }, numeric = p.bagCapacity)
                    StatTile("Hive Level", s.avgLevel?.let { String.format(java.util.Locale.US, "%.1f", it) } ?: "—", Modifier.weight(1f),
                        NexusColors.Gold, Icons.Rounded.Layers, hint = if (s.hive.isEmpty()) "добавьте пчёл" else "${s.hive.size} пчёл, ср. уровень")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatTile("Specialization", p.specialization?.title ?: "—", Modifier.weight(1f),
                        NexusColors.pollen(p.specialization?.color), Icons.Rounded.AutoAwesome)
                    StatTile("Session Time", s.openSession?.let { Format.duration(it.durationMs(now)) } ?: "—", Modifier.weight(1f),
                        NexusColors.Blue, Icons.Rounded.Timer, hint = if (s.openSession == null) "не запущена" else "идёт сейчас")
                }
                if (fill != null) NexusProgress(fill.toFloat(), color = if (fill >= s.settings.convertThreshold) NexusColors.Danger else NexusColors.Blue)
            }
        }

        item {
            val open = s.openSession
            NexusButton(
                if (open == null) "Начать фарм-сессию" else "Завершить сессию",
                { if (open == null) starting = true else stopping = true },
                Modifier.fillMaxWidth(),
                style = if (open == null) ButtonStyle.Primary else ButtonStyle.Danger,
                icon = if (open == null) Icons.Rounded.PlayArrow else Icons.Rounded.Stop
            )
        }

        item {
            Column {
                SectionHeader("Current Priority", "Smart Priority по всем включённым модулям")
                val top = s.priorities.firstOrNull()
                GlassCard(onClick = { onOpenRoute("smartfarm") }, accent = NexusColors.Violet) {
                    if (top == null) {
                        Text("Нет задач — включите модули или добавьте данные.", color = NexusColors.TextSecondary)
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Pill(top.kind.title, NexusColors.Gold)
                            Spacer(Modifier.padding(4.dp))
                            Text("${top.score}/100", style = MaterialTheme.typography.labelMedium, color = NexusColors.TextSecondary)
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(top.title, style = MaterialTheme.typography.titleMedium, color = NexusColors.TextPrimary)
                        Text(top.reason, style = MaterialTheme.typography.bodyMedium, color = NexusColors.TextSecondary)
                    }
                }
            }
        }

        item {
            Column {
                SectionHeader("Recommended Field", "Adaptive AI · цель «${s.settings.farmGoal.title}» · ${s.settings.boostMode.title}")
                val f = s.topField
                val forecast = s.bestForecast
                GlassCard(onClick = { onOpenRoute("smartfarm") }, accent = NexusColors.pollen(f?.field?.dominantColor)) {
                    if (f == null) {
                        Text("Добавьте пчёл в улей (Best Hive), чтобы получить рекомендацию поля.", color = NexusColors.TextSecondary)
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(f.field.name, style = MaterialTheme.typography.titleMedium, color = NexusColors.TextPrimary, modifier = Modifier.weight(1f))
                            Pill("${f.field.dominantColor.title}", NexusColors.pollen(f.field.dominantColor))
                        }
                        val h = forecast?.honey
                        if (forecast != null && forecast.field.id == f.field.id && h != null) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(honeyRange(h), style = MaterialTheme.typography.titleLarge, color = NexusColors.Gold, modifier = Modifier.weight(1f))
                                Pill(h.quality.short, qualityColor(h.quality))
                            }
                            Text("мёда в час — ${h.quality.title.lowercase()}", style = MaterialTheme.typography.bodySmall, color = NexusColors.TextMuted)
                        } else {
                            Text("Прогноз мёда/ч появится после замера сессии или ввода скорости сбора.", style = MaterialTheme.typography.bodySmall, color = NexusColors.TextMuted)
                        }
                        val why = s.adaptive?.explanation?.firstOrNull { it.contains("опережает") }
                        if (why != null) Text(why, style = MaterialTheme.typography.bodySmall, color = NexusColors.TextSecondary)
                        else f.reasons.take(3).forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, color = NexusColors.TextSecondary) }
                        s.adaptiveChange?.takeIf { s.now - it.at < 30 * 60_000L }?.let {
                            Text("Обновлено: ${it.reason}", style = MaterialTheme.typography.bodySmall, color = NexusColors.BlueSoft)
                        }
                    }
                }
            }
        }

        item {
            Column {
                SectionHeader("Best Hive Recommendation")
                val plan = s.activePlan
                GlassCard(onClick = { onOpenRoute("besthive") }, accent = NexusColors.pollen(plan?.spec?.color)) {
                    if (plan == null) {
                        Text("Нет подтверждённого плана. Откройте Best Hive AI и запустите анализ.", color = NexusColors.TextSecondary)
                    } else {
                        Text(plan.spec.title, style = MaterialTheme.typography.titleMedium, color = NexusColors.TextPrimary)
                        InfoRow("Пресет", plan.preset)
                        InfoRow("Уверенность", "${plan.confidence}%")
                        InfoRow("Шагов в плане", plan.steps.size.toString())
                        InfoRow("Стоимость", "${plan.cost} RJ (оценка)")
                    }
                }
            }
        }

        item {
            Column {
                SectionHeader("Active Boosts", action = { NexusChip("Открыть", false, { onOpenModule(ModuleId.AUTO_ITEMS) }) })
                if (s.activeBoosts.isEmpty()) {
                    GlassCard { Text("Нет активных бустов.", color = NexusColors.TextSecondary) }
                } else {
                    GlassCard {
                        s.activeBoosts.forEach { b ->
                            val item = GameCatalog.item(b.itemId)
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
                                Text(item?.name ?: b.itemId, color = NexusColors.TextPrimary, modifier = Modifier.weight(1f))
                                Text(Format.duration(b.remainingMs(now)), color = NexusColors.Gold, style = MaterialTheme.typography.titleSmall)
                            }
                            NexusProgress((b.remainingMs(now).toFloat() / b.durationMs.coerceAtLeast(1)), height = 4.dp, color = NexusColors.Gold)
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(8.dp)) }
    }

    if (editing) ProfileEditorDialog(p, onDismiss = { editing = false }) { vm.saveProfile(it); editing = false }
    if (starting) StartSessionDialog(s.topField?.field?.id, p.honey, { starting = false }) { field, honey ->
        vm.startSession(field, honey); starting = false
    }
    val open = s.openSession
    if (stopping && open != null) StopSessionDialog({ stopping = false }, p.honey.takeIf { p.updatedAt > open.startedAt }) { honey, pollen, notes ->
        vm.stopSession(open.id, honey, pollen, notes); stopping = false
    }
    when (val st = importState) {
        ImportState.Idle -> Unit
        ImportState.Processing -> NexusDialog("Распознавание…", { vm.cancelImport() }, "Ок", onConfirm = { vm.cancelImport() }, confirmEnabled = false) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(color = NexusColors.Violet)
                Spacer(Modifier.padding(8.dp))
                Text("ML Kit читает текст на скриншоте прямо на устройстве.")
            }
        }
        is ImportState.Failed -> NexusDialog("Импорт не удался", { vm.cancelImport() }, "Понятно", onConfirm = { vm.cancelImport() }) {
            Text(st.message)
        }
        is ImportState.Ready -> ImportConfirmDialog(st, onDismiss = { vm.cancelImport() }, onApply = vm::applyImport)
    }
}

@Composable
internal fun ImportConfirmDialog(state: ImportState.Ready, onDismiss: () -> Unit, onApply: (Long?, Long?, Long?) -> Unit) {
    val n = state.numbers
    var honey by rememberSaveable { mutableStateOf(n.honeyGuess?.toString().orEmpty()) }
    var pollen by rememberSaveable { mutableStateOf(n.fraction?.first?.toString().orEmpty()) }
    var capacity by rememberSaveable { mutableStateOf(n.fraction?.second?.toString().orEmpty()) }
    var target by rememberSaveable { mutableStateOf(0) }
    NexusDialog("Проверьте значения", onDismiss, "Сохранить", onConfirm = {
        onApply(Format.parseLong(honey), Format.parseLong(pollen), Format.parseLong(capacity))
    }) {
        Text("Найденные числа — это предположение распознавания. Исправьте при необходимости или нажмите на число, чтобы вставить его в выбранное поле.",
            style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("Мёд", "Пыльца", "Рюкзак").forEachIndexed { i, t -> NexusChip(t, target == i, { target = i }) }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            n.all.take(12).forEach { v ->
                NexusChip(Format.compact(v), false, {
                    when (target) {
                        0 -> honey = v.toString()
                        1 -> pollen = v.toString()
                        else -> capacity = v.toString()
                    }
                }, accent = NexusColors.Gold)
            }
        }
        NexusTextField(honey, { honey = it }, "Honey", numeric = true)
        NexusTextField(pollen, { pollen = it }, "Pollen", numeric = true)
        NexusTextField(capacity, { capacity = it }, "Bag Capacity", numeric = true)
    }
}

@Composable
fun ProfileEditorDialog(initial: PlayerProfile, onDismiss: () -> Unit, onSave: (PlayerProfile) -> Unit) {
    var honey by rememberSaveable { mutableStateOf(initial.honey?.toString().orEmpty()) }
    var pollen by rememberSaveable { mutableStateOf(initial.pollen?.toString().orEmpty()) }
    var capacity by rememberSaveable { mutableStateOf(initial.bagCapacity?.toString().orEmpty()) }
    var rate by rememberSaveable { mutableStateOf(initial.pollenPerSec?.toString().orEmpty()) }
    var convert by rememberSaveable { mutableStateOf(initial.convertPerSec?.toString().orEmpty()) }
    var slots by rememberSaveable { mutableStateOf(initial.slots.toString()) }
    var budget by rememberSaveable { mutableStateOf(initial.budgetJelly.toString()) }
    var spec by rememberSaveable { mutableStateOf(initial.specialization?.name) }
    var aBlue by rememberSaveable { mutableStateOf(if (initial.amuletsEntered) initial.amuletBlue.toString() else "") }
    var aRed by rememberSaveable { mutableStateOf(if (initial.amuletsEntered) initial.amuletRed.toString() else "") }
    var aWhite by rememberSaveable { mutableStateOf(if (initial.amuletsEntered) initial.amuletWhite.toString() else "") }

    val slotsValue = slots.toIntOrNull()
    val valid = slotsValue != null && slotsValue in 1..50
    NexusDialog("Игровые данные", onDismiss, "Сохранить", confirmEnabled = valid, onConfirm = {
        val amuletsEntered = listOf(aBlue, aRed, aWhite).any { it.isNotBlank() }
        onSave(
            initial.copy(
                honey = Format.parseLong(honey),
                pollen = Format.parseLong(pollen),
                bagCapacity = Format.parseLong(capacity),
                pollenPerSec = Format.parseDouble(rate),
                convertPerSec = Format.parseDouble(convert),
                slots = slotsValue ?: initial.slots,
                budgetJelly = budget.toIntOrNull()?.coerceAtLeast(0) ?: 0,
                specialization = HiveSpec.fromName(spec),
                amuletBlue = Format.parseDouble(aBlue) ?: 0.0,
                amuletRed = Format.parseDouble(aRed) ?: 0.0,
                amuletWhite = Format.parseDouble(aWhite) ?: 0.0,
                amuletsEntered = amuletsEntered
            )
        )
    }) {
        Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            NexusTextField(honey, { honey = it }, "Honey", numeric = true)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NexusTextField(pollen, { pollen = it }, "Pollen", Modifier.weight(1f), numeric = true)
                NexusTextField(capacity, { capacity = it }, "Рюкзак", Modifier.weight(1f), numeric = true)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NexusTextField(rate, { rate = it }, "Сбор, ед/с", Modifier.weight(1f), decimal = true)
                NexusTextField(convert, { convert = it }, "Конверт, ед/с", Modifier.weight(1f), decimal = true)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NexusTextField(slots, { slots = it }, "Слотов улья", Modifier.weight(1f), numeric = true, isError = !valid)
                NexusTextField(budget, { budget = it }, "Royal Jelly", Modifier.weight(1f), numeric = true)
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Специализация", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    NexusChip("Нет", spec == null, { spec = null })
                    HiveSpec.entries.forEach { h -> NexusChip(h.title, spec == h.name, { spec = h.name }, accent = NexusColors.pollen(h.color)) }
                }
            }
            Text("Амулеты и бонусы цвета, %", style = MaterialTheme.typography.labelMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NexusTextField(aBlue, { aBlue = it }, "Синий", Modifier.weight(1f), decimal = true)
                NexusTextField(aRed, { aRed = it }, "Красный", Modifier.weight(1f), decimal = true)
                NexusTextField(aWhite, { aWhite = it }, "Белый", Modifier.weight(1f), decimal = true)
            }
        }
    }
}
