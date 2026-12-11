package com.beenexus.features.statistics

import androidx.compose.foundation.Canvas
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
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.beenexus.AppContainer
import com.beenexus.core.common.Format
import com.beenexus.core.common.nexusViewModel
import com.beenexus.core.models.ActiveBoost
import com.beenexus.core.models.DigTool
import com.beenexus.core.models.FarmSession
import com.beenexus.core.models.MobKill
import com.beenexus.data.catalog.GameCatalog
import com.beenexus.design.EmptyState
import com.beenexus.design.GlassCard
import com.beenexus.design.InfoRow
import com.beenexus.design.NexusColors
import com.beenexus.design.NexusProgress
import com.beenexus.design.ScreenHeader
import com.beenexus.design.SectionHeader
import com.beenexus.design.StatTile
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class StatsState(
    val sessions: List<FarmSession> = emptyList(),
    val kills: List<MobKill> = emptyList(),
    val boosts: List<ActiveBoost> = emptyList(),
    val tools: List<DigTool> = emptyList(),
    val loaded: Boolean = false,
    /** Мёд по скриншотам за последние сутки (автоимпорт): (время, мёд). */
    val honeyTrend: List<Pair<Long, Long>> = emptyList()
) {
    val closed get() = sessions.filter { !it.isOpen }
    val totalTimeMs get() = closed.sumOf { it.durationMs(it.endedAt ?: 0) }
    val measured get() = closed.filter { it.honeyGained != null }
    val totalHoney get() = measured.sumOf { it.honeyGained ?: 0 }
    /** Средний мёд/час только по сессиям с замерами мёда. */
    val honeyPerHour: Double?
        get() {
            val hours = measured.sumOf { it.durationMs(it.endedAt ?: 0) } / 3_600_000.0
            return if (hours > 0) totalHoney / hours else null
        }
}

class StatisticsViewModel(private val c: AppContainer) : ViewModel() {
    val state: StateFlow<StatsState> = combine(
        c.sessions.sessions, c.mobs.kills, c.items.boosts, c.tools.tools,
        c.database.sampleDao().observeSince(System.currentTimeMillis() - 24 * 3_600_000L)
    ) { s, k, b, t, samples ->
        StatsState(s, k, b, t, loaded = true, honeyTrend = samples.mapNotNull { e -> e.honey?.let { e.takenAt to it } })
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), StatsState())

    fun deleteSession(id: Long) = viewModelScope.launch { c.sessions.delete(id) }
}

@Composable
fun StatisticsScreen() {
    val vm = nexusViewModel { StatisticsViewModel(it) }
    val st by vm.state.collectAsStateWithLifecycle()
    val dateFmt = SimpleDateFormat("dd.MM HH:mm", Locale.getDefault())

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { ScreenHeader("Statistics", "Только то, что вы записали — без искусственных значений") }

        if (st.loaded && st.sessions.isEmpty() && st.kills.isEmpty() && st.boosts.isEmpty()) {
            item {
                EmptyState(Icons.Rounded.BarChart, "Пока пусто",
                    "Запустите фарм-сессию на Dashboard, отметьте победу над мобом или включите буст — статистика появится здесь.")
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatTile("Сессий", st.closed.size.toString(), Modifier.weight(1f), NexusColors.Violet)
                    StatTile("Время фарма", Format.minutesHuman(st.totalTimeMs), Modifier.weight(1f), NexusColors.Blue)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatTile("Мёд (замеры)", if (st.measured.isEmpty()) "—" else Format.compact(st.totalHoney), Modifier.weight(1f), NexusColors.Gold,
                        hint = "по ${st.measured.size} сесс.")
                    StatTile("Мёд / час", Format.compact(st.honeyPerHour), Modifier.weight(1f), NexusColors.Gold)
                }
            }
        }

        if (st.honeyTrend.size >= 2) item {
            GlassCard(accent = NexusColors.Gold) {
                val first = st.honeyTrend.first().second
                val last = st.honeyTrend.last().second
                SectionHeader("Мёд за сутки", "по ${st.honeyTrend.size} скриншотам (автоимпорт)")
                Text((if (last >= first) "+" else "") + Format.compact(last - first), style = MaterialTheme.typography.headlineSmall, color = NexusColors.Gold)
                HoneyLine(st.honeyTrend)
            }
        }

        val chartData = st.measured.sortedBy { it.startedAt }.takeLast(12).mapNotNull { s -> s.honeyPerHour(s.endedAt ?: 0)?.let { s to it } }
        if (chartData.size >= 2) item {
            GlassCard {
                SectionHeader("Мёд в час по сессиям", "последние ${chartData.size}")
                HoneyChart(chartData.map { it.second })
            }
        }

        val byField = st.closed.groupBy { it.fieldId }.mapValues { (_, v) -> v.sumOf { it.durationMs(it.endedAt ?: 0) } }
            .entries.sortedByDescending { it.value }
        if (byField.isNotEmpty()) item {
            GlassCard {
                SectionHeader("Время по полям")
                val max = byField.first().value.coerceAtLeast(1)
                byField.take(8).forEach { (fieldId, ms) ->
                    InfoRow(GameCatalog.field(fieldId)?.name ?: "Не указано", Format.minutesHuman(ms))
                    NexusProgress(ms.toFloat() / max, color = NexusColors.pollen(GameCatalog.field(fieldId)?.dominantColor), height = 4.dp)
                }
            }
        }

        if (st.kills.isNotEmpty()) item {
            GlassCard {
                SectionHeader("Победы над мобами и боссами")
                st.kills.groupBy { it.mobId }.entries.sortedByDescending { it.value.size }.forEach { (mobId, list) ->
                    InfoRow(GameCatalog.mob(mobId)?.name ?: mobId, "${list.size}")
                }
            }
        }

        if (st.boosts.isNotEmpty()) item {
            GlassCard {
                SectionHeader("Использование бустов")
                st.boosts.groupBy { it.itemId }.entries.sortedByDescending { it.value.size }.forEach { (id, list) ->
                    InfoRow(GameCatalog.item(id)?.name ?: id, "${list.size} раз")
                }
            }
        }

        val toolUse = st.closed.filter { it.toolId != null }.groupBy { it.toolId }
        if (toolUse.isNotEmpty()) item {
            GlassCard {
                SectionHeader("Инструменты (AUTO DIG)")
                toolUse.forEach { (id, list) ->
                    InfoRow(st.tools.firstOrNull { it.id == id }?.name ?: "Удалённый инструмент",
                        "${list.size} сесс. · ${Format.minutesHuman(list.sumOf { it.durationMs(it.endedAt ?: 0) })}")
                }
            }
        }

        if (st.closed.isNotEmpty()) item { SectionHeader("История сессий") }
        items(st.closed.take(50), key = { it.id }) { s ->
            GlassCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(GameCatalog.field(s.fieldId)?.name ?: "Поле не указано", style = MaterialTheme.typography.titleSmall, color = NexusColors.TextPrimary)
                        Text("${dateFmt.format(Date(s.startedAt))} · ${Format.duration(s.durationMs(s.endedAt ?: 0))}",
                            style = MaterialTheme.typography.bodySmall, color = NexusColors.TextSecondary)
                        val hph = s.honeyPerHour(s.endedAt ?: 0)
                        Text(
                            if (hph != null) "+${Format.compact(s.honeyGained)} мёда · ${Format.compact(hph)}/ч" else "Мёд не замерян",
                            style = MaterialTheme.typography.bodySmall, color = if (hph != null) NexusColors.Gold else NexusColors.TextMuted
                        )
                        if (s.notes.isNotBlank()) Text(s.notes, style = MaterialTheme.typography.bodySmall, color = NexusColors.TextMuted)
                    }
                    IconButton(onClick = { vm.deleteSession(s.id) }) { Icon(Icons.Rounded.Delete, "Удалить", tint = NexusColors.TextMuted) }
                }
            }
        }
        item { Spacer(Modifier.height(8.dp)) }
    }
}

@Composable
private fun HoneyChart(values: List<Double>) {
    val max = values.maxOrNull()?.takeIf { it > 0 } ?: 1.0
    Canvas(Modifier.fillMaxWidth().height(140.dp)) {
        val gap = 8.dp.toPx()
        val barW = (size.width - gap * (values.size - 1)) / values.size
        values.forEachIndexed { i, v ->
            val h = (v / max).toFloat() * size.height
            drawRoundRect(
                brush = Brush.verticalGradient(listOf(NexusColors.Gold, NexusColors.Violet)),
                topLeft = Offset(i * (barW + gap), size.height - h),
                size = Size(barW, h),
                cornerRadius = CornerRadius(8f, 8f)
            )
        }
    }
}

@Composable
private fun HoneyLine(points: List<Pair<Long, Long>>) {
    val t0 = points.first().first
    val t1 = points.last().first.coerceAtLeast(t0 + 1)
    val minH = points.minOf { it.second }
    val maxH = points.maxOf { it.second }.coerceAtLeast(minH + 1)
    Canvas(Modifier.fillMaxWidth().height(120.dp)) {
        val path = androidx.compose.ui.graphics.Path()
        points.forEachIndexed { i, (t, h) ->
            val x = (t - t0).toFloat() / (t1 - t0) * size.width
            val y = size.height - (h - minH).toFloat() / (maxH - minH) * size.height
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            drawCircle(NexusColors.Gold, radius = 4f, center = Offset(x, y))
        }
        drawPath(path, Brush.horizontalGradient(listOf(NexusColors.Violet, NexusColors.Gold)),
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 5f, cap = androidx.compose.ui.graphics.StrokeCap.Round))
    }
}
