package com.beenexus.features.autofly

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Flight
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.beenexus.AppContainer
import com.beenexus.core.common.Format
import com.beenexus.core.common.nexusViewModel
import com.beenexus.core.models.RouteEdge
import com.beenexus.data.catalog.GameCatalog
import com.beenexus.design.ButtonStyle
import com.beenexus.design.EmptyState
import com.beenexus.design.GlassCard
import com.beenexus.design.InfoRow
import com.beenexus.design.NexusButton
import com.beenexus.design.NexusChip
import com.beenexus.design.NexusColors
import com.beenexus.design.NexusSwitch
import com.beenexus.design.NexusTextField
import com.beenexus.design.ScreenHeader
import com.beenexus.design.SectionHeader
import com.beenexus.features.autofly.domain.Route
import com.beenexus.features.autofly.domain.RouteFinder
import com.beenexus.features.shared.rememberNow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class FlightViewModel(private val c: AppContainer) : ViewModel() {
    val edges: StateFlow<List<RouteEdge>> = c.routes.edges.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    fun measure(from: String, to: String, seconds: Double) = viewModelScope.launch { c.routes.addMeasurement(from, to, seconds) }
    fun delete(e: RouteEdge) = viewModelScope.launch { c.routes.delete(e) }
}

@Composable
fun FlightScreen(onBack: () -> Unit) {
    val vm = nexusViewModel { FlightViewModel(it) }
    val edges by vm.edges.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val finder = remember(edges) { RouteFinder(edges) }

    var from by rememberSaveable { mutableStateOf(GameCatalog.HIVE_NODE) }
    var to by rememberSaveable { mutableStateOf<String?>(null) }
    var startedAt by rememberSaveable { mutableStateOf<Long?>(null) }
    var manual by rememberSaveable { mutableStateOf("") }

    var routeFrom by rememberSaveable { mutableStateOf(GameCatalog.HIVE_NODE) }
    var stops by rememberSaveable { mutableStateOf(listOf<String>()) }
    var returnHome by rememberSaveable { mutableStateOf(true) }
    val planned: Route? = remember(finder, routeFrom, stops, returnHome) {
        if (stops.isEmpty()) null else finder.plan(routeFrom, stops, returnHome)
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item { ScreenHeader("AUTO FLY", "Flight Assistant: маршруты по вашим замерам", onBack = onBack) }
        item {
            Text("Карта не выдумывается: время между точками измеряете вы встроенным секундомером. Повторные замеры усредняются.",
                style = MaterialTheme.typography.bodySmall, color = NexusColors.TextMuted)
        }

        item {
            GlassCard(accent = NexusColors.Blue) {
                SectionHeader("Замер отрезка")
                Text("Откуда", style = MaterialTheme.typography.labelMedium, color = NexusColors.TextSecondary)
                NodeChips(from) { if (it != null) from = it }
                Spacer(Modifier.height(6.dp))
                Text("Куда", style = MaterialTheme.typography.labelMedium, color = NexusColors.TextSecondary)
                NodeChips(to) { to = it }
                Spacer(Modifier.height(8.dp))
                val running = startedAt
                if (running != null) StopwatchText(running)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (running == null) {
                        NexusButton("Старт", { startedAt = System.currentTimeMillis() }, Modifier.weight(1f),
                            enabled = to != null && to != from, icon = Icons.Rounded.PlayArrow)
                    } else {
                        NexusButton("Прилетел", {
                            val target = to
                            if (target != null) vm.measure(from, target, (System.currentTimeMillis() - running) / 1000.0)
                            startedAt = null
                            Toast.makeText(context, "Замер сохранён", Toast.LENGTH_SHORT).show()
                        }, Modifier.weight(1f), icon = Icons.Rounded.Stop)
                        NexusButton("Сброс", { startedAt = null }, Modifier.weight(1f), style = ButtonStyle.Secondary)
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NexusTextField(manual, { manual = it }, "Или введите секунды", Modifier.weight(1f), decimal = true)
                    NexusChip("Сохранить", false, {
                        val sec = Format.parseDouble(manual)
                        val target = to
                        if (sec != null && sec > 0 && target != null && target != from) {
                            vm.measure(from, target, sec); manual = ""
                        } else Toast.makeText(context, "Выберите две разные точки и время", Toast.LENGTH_SHORT).show()
                    })
                }
            }
        }

        item {
            GlassCard(accent = NexusColors.Violet) {
                SectionHeader("Планировщик маршрута", "Кратчайший путь через выбранные точки")
                Text("Старт", style = MaterialTheme.typography.labelMedium, color = NexusColors.TextSecondary)
                NodeChips(routeFrom) { routeFrom = it ?: GameCatalog.HIVE_NODE }
                Spacer(Modifier.height(6.dp))
                Text("Точки маршрута", style = MaterialTheme.typography.labelMedium, color = NexusColors.TextSecondary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    GameCatalog.routeNodes.forEach { (id, name) ->
                        val known = id in finder.knownNodes
                        NexusChip(name.removeSuffix(" Field") + if (known) "" else " ·", id in stops, {
                            stops = if (id in stops) stops - id else stops + id
                        }, accent = NexusColors.Gold)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Вернуться в старт", modifier = Modifier.weight(1f), color = NexusColors.TextSecondary)
                    NexusSwitch(returnHome, { returnHome = it })
                }
                Spacer(Modifier.height(6.dp))
                when {
                    stops.isEmpty() -> Text("Выберите точки. «·» — для точки ещё нет замеров.", style = MaterialTheme.typography.bodySmall, color = NexusColors.TextMuted)
                    planned == null -> Text("Не все точки связаны замерами — добавьте недостающие отрезки.", color = NexusColors.Warning, style = MaterialTheme.typography.bodySmall)
                    else -> {
                        InfoRow("Время маршрута", Format.duration((planned.seconds * 1000).toLong()), NexusColors.Gold)
                        Text(planned.nodes.joinToString(" → ") { GameCatalog.nodeName(it).removeSuffix(" Field") },
                            style = MaterialTheme.typography.bodySmall, color = NexusColors.TextSecondary)
                    }
                }
            }
        }

        item {
            GlassCard {
                SectionHeader("Подсказки по передвижению")
                listOf(
                    "Если в игре вам доступны пушки (cannons) или другие средства перемещения — замерьте путь с ними и без них: планировщик сам выберет более быстрый.",
                    "Замеряйте отрезки «поле → улей»: AUTO CONVERT использует их, чтобы вовремя напомнить о возвращении.",
                    "Дейкстра находит обходные пути: путь через промежуточное поле может быть быстрее прямого.",
                    "BEE NEXUS не управляет персонажем — маршрут вы проходите сами."
                ).forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, color = NexusColors.TextSecondary) }
            }
        }

        item { SectionHeader("Замеренные отрезки", "${edges.size}") }
        if (edges.isEmpty()) item { EmptyState(Icons.Rounded.Flight, "Замеров нет", "Начните с отрезка «Улей → ваше любимое поле».") }
        items(edges, key = { it.id }) { e ->
            GlassCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("${GameCatalog.nodeName(e.from)} ↔ ${GameCatalog.nodeName(e.to)}", style = MaterialTheme.typography.titleSmall, color = NexusColors.TextPrimary)
                        Text("${e.seconds.roundToInt()} с · замеров: ${e.samples}", style = MaterialTheme.typography.bodySmall, color = NexusColors.TextSecondary)
                    }
                    IconButton(onClick = { vm.delete(e) }) { Icon(Icons.Rounded.Delete, "Удалить", tint = NexusColors.TextMuted) }
                }
            }
        }
        item { Spacer(Modifier.height(8.dp)) }
    }
}

@Composable
private fun NodeChips(selected: String?, onSelect: (String?) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        GameCatalog.routeNodes.forEach { (id, name) ->
            NexusChip(name.removeSuffix(" Field"), selected == id, { onSelect(id) },
                accent = if (id == GameCatalog.HIVE_NODE) NexusColors.Gold else NexusColors.pollen(GameCatalog.field(id)?.dominantColor))
        }
    }
}

/** Отдельный composable: перерисовывается только секундомер, а не весь экран. */
@Composable
private fun StopwatchText(startedAt: Long) {
    val now = rememberNow(200)
    Text(Format.duration(now - startedAt), style = MaterialTheme.typography.displaySmall, color = NexusColors.Gold)
}
