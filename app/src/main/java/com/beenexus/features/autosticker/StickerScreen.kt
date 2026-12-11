package com.beenexus.features.autosticker

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.rounded.Collections
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.beenexus.core.models.ModuleId
import com.beenexus.core.models.RouteEdge
import com.beenexus.core.models.Sticker
import com.beenexus.core.models.StickerRarity
import com.beenexus.data.catalog.GameCatalog
import com.beenexus.design.EmptyState
import com.beenexus.design.GlassCard
import com.beenexus.design.InfoRow
import com.beenexus.design.NexusButton
import com.beenexus.design.NexusChip
import com.beenexus.design.NexusColors
import com.beenexus.design.NexusDialog
import com.beenexus.design.NexusSwitch
import com.beenexus.design.NexusTextField
import com.beenexus.design.Pill
import com.beenexus.design.ScreenHeader
import com.beenexus.design.SectionHeader
import com.beenexus.design.Stepper
import com.beenexus.features.autofly.domain.RouteFinder
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class StickerViewModel(private val c: AppContainer) : ViewModel() {
    val stickers: StateFlow<List<Sticker>> = c.stickers.stickers.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val edges: StateFlow<List<RouteEdge>> = c.routes.edges.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    fun save(s: Sticker) = viewModelScope.launch { c.stickers.save(s) }
    fun delete(id: Long) = viewModelScope.launch { c.stickers.delete(id) }
}

private fun rarityColor(r: StickerRarity) = when (r) {
    StickerRarity.COMMON -> NexusColors.TextSecondary
    StickerRarity.RARE -> NexusColors.BlueSoft
    StickerRarity.EPIC -> NexusColors.VioletSoft
    StickerRarity.LEGENDARY -> NexusColors.Gold
    StickerRarity.MYTHIC -> NexusColors.Danger
}

@Composable
fun StickerScreen(onBack: () -> Unit, onOpenModule: (ModuleId) -> Unit) {
    val vm = nexusViewModel { StickerViewModel(it) }
    val stickers by vm.stickers.collectAsStateWithLifecycle()
    val edges by vm.edges.collectAsStateWithLifecycle()
    val finder = remember(edges) { RouteFinder(edges) }
    var editing by rememberSaveable { mutableStateOf<Long?>(null) }

    // Приоритет: нужные и отсутствующие → редкость выше → по имени.
    val goals = stickers.filter { it.wanted && it.owned == 0 }.sortedWith(compareByDescending<Sticker> { it.rarity.weight }.thenBy { it.name })
    val collection = stickers.filter { it.owned > 0 }.sortedByDescending { it.rarity.weight }
    val others = stickers.filter { !it.wanted && it.owned == 0 }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item { ScreenHeader("AUTO STICKER", "Коллекция наклеек, цели и места получения", onBack = onBack) }
        item {
            GlassCard {
                InfoRow("В коллекции", "${collection.size} видов · ${collection.sumOf { it.owned }} шт.")
                InfoRow("Цели", goals.size.toString(), NexusColors.Gold)
                InfoRow("Редких целей (Epic+)", goals.count { it.rarity.weight >= StickerRarity.EPIC.weight }.toString())
            }
        }
        item { NexusButton("Добавить наклейку", { editing = -1L }, Modifier.fillMaxWidth(), icon = Icons.Rounded.Add) }
        if (stickers.isEmpty()) item {
            EmptyState(Icons.Rounded.Collections, "Каталог пуст",
                "Наклейки часто меняются с обновлениями, поэтому каталог ведёте вы: название, редкость и где её получить.")
        }
        if (goals.isNotEmpty()) item { SectionHeader("Цели (по приоритету редкости)") }
        items(goals, key = { it.id }) { st -> StickerCard(st, finder, { editing = st.id }, { vm.delete(st.id) }, { onOpenModule(ModuleId.AUTO_FLY) }) }
        if (collection.isNotEmpty()) item { SectionHeader("Коллекция") }
        items(collection, key = { it.id }) { st -> StickerCard(st, finder, { editing = st.id }, { vm.delete(st.id) }, { onOpenModule(ModuleId.AUTO_FLY) }) }
        if (others.isNotEmpty()) item { SectionHeader("Каталог") }
        items(others, key = { it.id }) { st -> StickerCard(st, finder, { editing = st.id }, { vm.delete(st.id) }, { onOpenModule(ModuleId.AUTO_FLY) }) }
        item { Spacer(Modifier.height(8.dp)) }
    }

    editing?.let { id ->
        StickerDialog(stickers.firstOrNull { it.id == id }, { editing = null }) { vm.save(it); editing = null }
    }
}

@Composable
private fun StickerCard(st: Sticker, finder: RouteFinder, onEdit: () -> Unit, onDelete: () -> Unit, onOpenFly: () -> Unit) {
    GlassCard(onClick = onEdit, accent = if (st.wanted && st.owned == 0) rarityColor(st.rarity) else null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(st.name, style = MaterialTheme.typography.titleSmall, color = NexusColors.TextPrimary)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Pill(st.rarity.title, rarityColor(st.rarity))
                    if (st.owned > 0) Pill("×${st.owned}", NexusColors.Success)
                }
            }
            IconButton(onClick = onDelete) { Icon(Icons.Rounded.Delete, "Удалить", tint = NexusColors.TextMuted) }
        }
        if (st.location.isNotBlank()) Text("Где: ${st.location}", style = MaterialTheme.typography.bodySmall, color = NexusColors.TextSecondary)
        val node = st.routeNode
        if (node != null) {
            val route = finder.shortest(GameCatalog.HIVE_NODE, node)
            if (route != null) {
                Text("Маршрут от улья: ${Format.duration((route.seconds * 1000).toLong())} · " +
                    route.nodes.joinToString(" → ") { GameCatalog.nodeName(it).removeSuffix(" Field") },
                    style = MaterialTheme.typography.bodySmall, color = NexusColors.Gold)
            } else {
                NexusChip("Нет замеров до ${GameCatalog.nodeName(node)} — открыть AUTO FLY", false, onOpenFly)
            }
        }
    }
}

@Composable
private fun StickerDialog(existing: Sticker?, onDismiss: () -> Unit, onSave: (Sticker) -> Unit) {
    var name by rememberSaveable { mutableStateOf(existing?.name.orEmpty()) }
    var rarity by rememberSaveable { mutableStateOf((existing?.rarity ?: StickerRarity.COMMON).name) }
    var owned by rememberSaveable { mutableStateOf(existing?.owned ?: 0) }
    var wanted by rememberSaveable { mutableStateOf(existing?.wanted ?: true) }
    var location by rememberSaveable { mutableStateOf(existing?.location.orEmpty()) }
    var node by rememberSaveable { mutableStateOf(existing?.routeNode) }
    NexusDialog(if (existing == null) "Новая наклейка" else "Наклейка", onDismiss, confirmEnabled = name.isNotBlank(), onConfirm = {
        onSave(Sticker(existing?.id ?: 0, name.trim(), StickerRarity.valueOf(rarity), owned, wanted, location.trim(), node))
    }) {
        Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            NexusTextField(name, { name = it }, "Название")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                StickerRarity.entries.forEach { r -> NexusChip(r.title, rarity == r.name, { rarity = r.name }, accent = rarityColor(r)) }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Есть в коллекции", modifier = Modifier.weight(1f))
                Stepper(owned, { owned = it }, 0..999)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Цель получения", modifier = Modifier.weight(1f))
                NexusSwitch(wanted, { wanted = it })
            }
            NexusTextField(location, { location = it }, "Где получить (заметка)", singleLine = false)
            Text("Точка на маршруте (для AUTO FLY)", style = MaterialTheme.typography.labelMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                NexusChip("Нет", node == null, { node = null })
                GameCatalog.routeNodes.forEach { (id, n) -> NexusChip(n.removeSuffix(" Field"), node == id, { node = id }) }
            }
        }
    }
}
