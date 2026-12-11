package com.beenexus.features.autoitems

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.beenexus.AppContainer
import com.beenexus.core.common.Format
import com.beenexus.core.common.nexusViewModel
import com.beenexus.core.models.ActiveBoost
import com.beenexus.core.models.Item
import com.beenexus.core.models.ItemKind
import com.beenexus.core.models.ItemRarity
import com.beenexus.data.NexusSnapshot
import com.beenexus.data.catalog.GameCatalog
import com.beenexus.design.GlassCard
import com.beenexus.design.NexusChip
import com.beenexus.design.NexusColors
import com.beenexus.design.NexusDialog
import com.beenexus.design.NexusProgress
import com.beenexus.design.NexusTextField
import com.beenexus.design.Pill
import com.beenexus.design.ScreenHeader
import com.beenexus.design.SectionHeader
import com.beenexus.design.Stepper
import com.beenexus.features.autoitems.domain.Advice
import com.beenexus.features.autoitems.domain.BoostContext
import com.beenexus.features.autoitems.domain.BoostMode
import com.beenexus.features.shared.FieldChips
import com.beenexus.features.shared.rememberNow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ItemsViewModel(private val c: AppContainer) : ViewModel() {
    val snapshot: StateFlow<NexusSnapshot> = c.state.snapshot
    val inventory: StateFlow<Map<String, Int>> = c.items.inventory.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())
    val planner = c.boostPlanner

    fun setMode(m: BoostMode) = viewModelScope.launch { c.settings.setBoostMode(m) }
    fun setCount(id: String, n: Int) = viewModelScope.launch { c.items.setCount(id, n) }
    fun stop(b: ActiveBoost) = viewModelScope.launch {
        c.items.stopBoost(b)
        c.reminders.cancel("boost_${b.id}")
    }

    /** Отмечает, что игрок сам использовал предмет в игре; ставит таймер окончания. */
    fun start(item: Item, minutes: Int, fieldId: String?, onReminder: (Boolean) -> Unit) = viewModelScope.launch {
        val id = c.items.startBoost(item.id, minutes, fieldId)
        if (minutes > 0) {
            val ok = c.reminders.schedule("boost_$id", System.currentTimeMillis() + minutes * 60_000L,
                "${item.name} заканчивается", "Буст, отмеченный в BEE NEXUS, истёк.")
            onReminder(ok)
        }
    }

    fun context(s: NexusSnapshot, inv: Map<String, Int>) =
        BoostContext(inv, s.activeBoosts, s.openSession != null, s.settings.boostMode, s.now)
}

@Composable
fun ItemsScreen(onBack: () -> Unit) {
    val vm = nexusViewModel { ItemsViewModel(it) }
    val s by vm.snapshot.collectAsStateWithLifecycle()
    val inv by vm.inventory.collectAsStateWithLifecycle()
    val now = rememberNow()
    val context = LocalContext.current
    var starting by rememberSaveable { mutableStateOf<String?>(null) }
    var tab by rememberSaveable { mutableStateOf(0) }
    val ctx = vm.context(s, inv).copy(now = now)
    val suggestions = vm.planner.suggest(ctx)

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item { ScreenHeader("AUTO ITEMS & BOOSTS", "Каталог, таймеры, планировщик расхода", onBack = onBack) }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    BoostMode.entries.forEach { m -> NexusChip(m.title, s.settings.boostMode == m, { vm.setMode(m) }, accent = NexusColors.Gold) }
                }
                Text(s.settings.boostMode.description, style = MaterialTheme.typography.bodySmall, color = NexusColors.TextSecondary)
            }
        }

        item { SectionHeader("Активные бусты", if (s.activeBoosts.isEmpty()) "нет" else "${s.activeBoosts.size}") }
        items(s.activeBoosts, key = { it.id }) { b ->
            val item = GameCatalog.item(b.itemId)
            GlassCard(accent = NexusColors.Gold) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(item?.name ?: b.itemId, style = MaterialTheme.typography.titleSmall, color = NexusColors.TextPrimary)
                        GameCatalog.field(b.fieldId)?.let { Text(it.name, style = MaterialTheme.typography.bodySmall, color = NexusColors.TextSecondary) }
                    }
                    Text(Format.duration(b.remainingMs(now)), style = MaterialTheme.typography.titleMedium, color = NexusColors.Gold)
                    Spacer(Modifier.width(8.dp))
                    NexusChip("Стоп", false, { vm.stop(b) }, accent = NexusColors.Danger)
                }
                NexusProgress(b.remainingMs(now).toFloat() / b.durationMs.coerceAtLeast(1), color = NexusColors.Gold, height = 4.dp)
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NexusChip("Планировщик", tab == 0, { tab = 0 })
                NexusChip("Каталог и инвентарь", tab == 1, { tab = 1 })
            }
        }

        if (tab == 0) {
            if (suggestions.isEmpty()) item {
                GlassCard { Text("Укажите количество предметов во вкладке «Каталог» — планировщик подскажет, что и когда тратить.", color = NexusColors.TextSecondary) }
            }
            items(suggestions, key = { it.item.id }) { sug ->
                GlassCard(accent = if (sug.advice == Advice.USE_NOW) NexusColors.Success else null, onClick = { starting = sug.item.id }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(sug.item.name, style = MaterialTheme.typography.titleSmall, color = NexusColors.TextPrimary, modifier = Modifier.weight(1f))
                        Pill("×${sug.count}", NexusColors.TextSecondary)
                        Spacer(Modifier.width(6.dp))
                        Pill(if (sug.advice == Advice.USE_NOW) "ИСПОЛЬЗОВАТЬ" else "ПРИДЕРЖАТЬ",
                            if (sug.advice == Advice.USE_NOW) NexusColors.Success else NexusColors.Warning)
                    }
                    Text(sug.reason, style = MaterialTheme.typography.bodySmall, color = NexusColors.TextSecondary)
                }
            }
        } else {
            item {
                Text("Эффекты и длительности — справочные; длительность можно изменить при запуске.",
                    style = MaterialTheme.typography.bodySmall, color = NexusColors.TextMuted)
            }
            ItemKind.entries.forEach { kind ->
                val list = GameCatalog.items.filter { it.kind == kind }
                item { SectionHeader(kind.title) }
                items(list, key = { it.id }) { item ->
                    val count = inv[item.id] ?: 0
                    GlassCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(item.name, style = MaterialTheme.typography.titleSmall, color = NexusColors.TextPrimary)
                                Text(item.description, style = MaterialTheme.typography.bodySmall, color = NexusColors.TextSecondary)
                            }
                            Pill(item.rarity.title, rarityColor(item.rarity))
                        }
                        Spacer(Modifier.height(6.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("В наличии", style = MaterialTheme.typography.bodySmall, color = NexusColors.TextSecondary)
                            Spacer(Modifier.width(8.dp))
                            Stepper(count, { vm.setCount(item.id, it) }, 0..9999)
                            Spacer(Modifier.weight(1f))
                            if (item.defaultMinutes > 0) NexusChip("Запустить", false, { starting = item.id }, accent = NexusColors.Gold)
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(8.dp)) }
    }

    starting?.let { id ->
        val item = GameCatalog.item(id)
        if (item != null) StartBoostDialog(item, vm.planner.warnings(item, ctx), { starting = null }) { minutes, field ->
            vm.start(item, minutes, field) { ok ->
                if (!ok) Toast.makeText(context, "Таймер идёт, но уведомление не придёт: разрешите уведомления", Toast.LENGTH_SHORT).show()
            }
            starting = null
        }
    }
}

private fun rarityColor(r: ItemRarity) = when (r) {
    ItemRarity.COMMON -> NexusColors.TextSecondary
    ItemRarity.UNCOMMON -> NexusColors.BlueSoft
    ItemRarity.RARE -> NexusColors.VioletSoft
    ItemRarity.VERY_RARE -> NexusColors.Gold
}

@Composable
private fun StartBoostDialog(item: Item, warnings: List<String>, onDismiss: () -> Unit, onStart: (Int, String?) -> Unit) {
    var minutes by rememberSaveable { mutableStateOf(item.defaultMinutes.toString()) }
    var field by rememberSaveable { mutableStateOf<String?>(null) }
    val needsField = item.kind == ItemKind.FIELD_BOOST
    val m = minutes.toIntOrNull()
    NexusDialog("Отметить: ${item.name}", onDismiss, if (warnings.isEmpty()) "Запустить таймер" else "Всё равно запустить",
        confirmEnabled = m != null && m in 1..600 && (!needsField || field != null), onConfirm = { onStart(m ?: 1, field) }) {
        Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Используйте предмет в игре сами — BEE NEXUS только ведёт таймер и учёт.", style = MaterialTheme.typography.bodySmall)
            warnings.forEach {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Warning, null, tint = NexusColors.Warning)
                    Spacer(Modifier.width(6.dp))
                    Text(it, color = NexusColors.Warning, style = MaterialTheme.typography.bodySmall)
                }
            }
            NexusTextField(minutes, { minutes = it }, "Длительность, мин", numeric = true)
            if (needsField) {
                Text("Какое поле усилено?", style = MaterialTheme.typography.labelMedium)
                val fields = if (item.color != null && item.id != "field_booster") GameCatalog.fields.filter { it.dominantColor == item.color } else GameCatalog.fields
                FieldChips(field, { field = it }, fields = fields, allowNone = false)
            }
        }
    }
}
