package com.beenexus.features.smartfarm

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Grass
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.beenexus.core.common.Format
import com.beenexus.core.models.ModuleId
import com.beenexus.data.NexusSnapshot
import com.beenexus.design.EmptyState
import com.beenexus.design.GlassCard
import com.beenexus.design.InfoRow
import com.beenexus.design.NexusChip
import com.beenexus.design.NexusColors
import com.beenexus.design.NexusProgress
import com.beenexus.design.Pill
import com.beenexus.design.SectionHeader
import com.beenexus.features.autoitems.domain.BoostMode
import com.beenexus.features.shared.ScreenshotImportButton
import com.beenexus.features.smartfarm.domain.DataNeed
import com.beenexus.features.smartfarm.domain.DataRequest
import com.beenexus.features.smartfarm.domain.FarmGoal
import com.beenexus.features.smartfarm.domain.FieldForecast
import com.beenexus.features.smartfarm.domain.ForecastQuality
import com.beenexus.features.smartfarm.domain.HoneyForecast
import kotlin.math.roundToInt

fun qualityColor(q: ForecastQuality?): Color = when (q) {
    ForecastQuality.MEASURED -> NexusColors.Success
    ForecastQuality.CALIBRATED -> NexusColors.Gold
    ForecastQuality.MODEL -> NexusColors.BlueSoft
    ForecastQuality.NONE, null -> NexusColors.TextMuted
}

/** «21.5K–64.5K/ч» или «—», если прогноз невозможен. */
fun honeyRange(h: HoneyForecast?): String =
    if (h == null) "—" else "${Format.compact(h.low)}–${Format.compact(h.high)}/ч"

private fun requestAction(r: DataRequest): Pair<String, Any> = when (r.need) {
    DataNeed.HIVE, DataNeed.SPECIALIZATION, DataNeed.AMULETS -> "Best Hive" to "besthive"
    DataNeed.HONEY_SESSION -> "AUTO FARM" to ModuleId.AUTO_FARM
    DataNeed.POLLEN_RATE, DataNeed.BAG_CAPACITY, DataNeed.CONVERT_RATE -> "Ввести" to ModuleId.AUTO_CONVERT
    DataNeed.TRAVEL -> "Замерить" to ModuleId.AUTO_FLY
}

/** Вкладка Adaptive AI внутри Smart Farm. */
fun LazyListScope.adaptiveItems(
    s: NexusSnapshot,
    expandedId: String?,
    onToggle: (String) -> Unit,
    onGoal: (FarmGoal) -> Unit,
    onMode: (BoostMode) -> Unit,
    onOpenModule: (ModuleId) -> Unit,
    onOpenRoute: (String) -> Unit
) {
    val plan = s.adaptive
    val goal = s.settings.farmGoal
    val mode = s.settings.boostMode

    item {
        GlassCard {
            SectionHeader("Цель")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                FarmGoal.entries.forEach { g -> NexusChip(g.title, goal == g, { onGoal(g) }, accent = NexusColors.Gold) }
            }
            Text(goal.description, style = MaterialTheme.typography.bodySmall, color = NexusColors.TextSecondary)
            Spacer(Modifier.height(8.dp))
            SectionHeader("Режим", "общий с AUTO ITEMS")
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                BoostMode.entries.forEach { m -> NexusChip(m.title, mode == m, { onMode(m) }, accent = NexusColors.Violet) }
            }
            Text(mode.description, style = MaterialTheme.typography.bodySmall, color = NexusColors.TextSecondary)
        }
    }

    val change = s.adaptiveChange
    if (change != null && s.now - change.at < 30 * 60_000L) item {
        GlassCard(accent = NexusColors.Blue) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.AutoAwesome, null, tint = NexusColors.Gold)
                Spacer(Modifier.width(8.dp))
                Column {
                    Text("Рекомендация обновлена ${Format.minutesHuman(s.now - change.at)} назад", style = MaterialTheme.typography.labelMedium, color = NexusColors.VioletSoft)
                    Text(change.reason, style = MaterialTheme.typography.bodySmall, color = NexusColors.TextPrimary)
                }
            }
        }
    }

    if (plan == null) {
        item { EmptyState(Icons.Rounded.Grass, "Расчёт недоступен", "Данные загружаются или недостаточны. Добавьте улей и игровые данные.") }
        return
    }

    val best = plan.best
    item {
        if (best == null) {
            EmptyState(Icons.Rounded.Grass, "Нет доступных полей", "Проверьте число пчёл и поля, отмеченные недоступными, во вкладке «Поля».")
        } else {
            BestFieldCard(best, plan.explanation)
        }
    }

    if (plan.missing.isNotEmpty()) item {
        GlassCard(accent = NexusColors.Warning) {
            SectionHeader("Нужны данные", "чтобы прогноз стал точнее (расчёт идёт и без них)")
            plan.missing.forEach { r ->
                val (label, target) = requestAction(r)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("• ${r.text}", style = MaterialTheme.typography.bodySmall, color = NexusColors.TextSecondary, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(6.dp))
                    NexusChip(label, false, {
                        when (target) {
                            is ModuleId -> onOpenModule(target)
                            is String -> onOpenRoute(target)
                            else -> Unit
                        }
                    }, accent = NexusColors.Gold)
                }
                Spacer(Modifier.height(4.dp))
            }
            Spacer(Modifier.height(4.dp))
            Text("Мёд, пыльцу и рюкзак можно взять со скриншота:", style = MaterialTheme.typography.bodySmall, color = NexusColors.TextMuted)
            Spacer(Modifier.height(6.dp))
            ScreenshotImportButton(Modifier.fillMaxWidth(), "Импорт скриншота")
        }
    }

    if (plan.boostSuggestions.isNotEmpty()) item {
        GlassCard(accent = NexusColors.Gold) {
            SectionHeader("Бусты из инвентаря", "режим ${mode.title}; эффекты — условные оценки")
            plan.boostSuggestions.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, color = NexusColors.TextSecondary) }
            Text("Используйте предмет в игре сами и отметьте его в AUTO ITEMS — прогноз учтёт буст.",
                style = MaterialTheme.typography.bodySmall, color = NexusColors.TextMuted)
        }
    }

    val open = plan.open
    if (open.isNotEmpty()) item {
        GlassCard {
            if (plan.forecastsAvailable) {
                SectionHeader("Мёд в час: сравнение", "середина прогноза; цвет метки — источник данных")
                val max = open.take(6).maxOf { it.honey?.mid ?: 0.0 }.coerceAtLeast(1.0)
                open.sortedByDescending { it.honey?.mid ?: 0.0 }.take(6).forEach { f ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(f.field.name.removeSuffix(" Field"), style = MaterialTheme.typography.bodySmall, color = NexusColors.TextPrimary, modifier = Modifier.weight(1f))
                        Text("~${Format.compact(f.honey?.mid)}/ч", style = MaterialTheme.typography.labelMedium, color = NexusColors.TextPrimary)
                        Spacer(Modifier.width(6.dp))
                        Pill(f.honey?.quality?.short ?: "—", qualityColor(f.honey?.quality))
                    }
                    NexusProgress(((f.honey?.mid ?: 0.0) / max).toFloat(), color = NexusColors.pollen(f.field.dominantColor), height = 5.dp)
                    Spacer(Modifier.height(4.dp))
                }
            } else {
                SectionHeader("Относительная продуктивность", "мёд/ч не прогнозируется без замеров или скорости сбора")
                open.take(6).forEach { f ->
                    InfoRow(f.field.name.removeSuffix(" Field"), "${f.scorePercent}%")
                    NexusProgress(f.scorePercent / 100f, color = NexusColors.pollen(f.field.dominantColor), height = 5.dp)
                }
            }
        }
    }

    item { SectionHeader("Рейтинг полей", "${open.size} доступно · цель «${goal.title}» · ${plan.weights.describe()}") }
    items(open, key = { "adaptive_${it.field.id}" }) { f ->
        RankedFieldCard(f, expandedId == f.field.id, Modifier.animateItem()) { onToggle(f.field.id) }
    }

    val locked = plan.ranking.filter { it.locked }
    if (locked.isNotEmpty()) item {
        GlassCard {
            SectionHeader("Закрытые поля", "${locked.size}")
            locked.forEach { InfoRow(it.field.name, it.lockReason ?: "недоступно", NexusColors.TextMuted) }
        }
    }
    item {
        Text(
            "Adaptive AI пересчитывается автоматически при изменении улья, бустов, заданий, таймеров, замеров и настроек. " +
                "Метки: ЗАМЕР — ваши сессии на поле; ОЦЕНКА — пересчёт ваших замеров; МОДЕЛЬ — расчёт по введённым скоростям; " +
                "доли цветов полей и эффекты предметов — справочные.",
            style = MaterialTheme.typography.bodySmall, color = NexusColors.TextMuted
        )
    }
}

@Composable
private fun BestFieldCard(best: FieldForecast, explanation: List<String>) {
    val color = NexusColors.pollen(best.field.dominantColor)
    GlassCard(accent = color) {
        Text("ЛУЧШЕЕ ПОЛЕ СЕЙЧАС", style = MaterialTheme.typography.labelSmall, color = NexusColors.TextSecondary)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(best.field.name, style = MaterialTheme.typography.headlineSmall, color = NexusColors.TextPrimary, modifier = Modifier.weight(1f))
            Pill(best.field.dominantColor.title, color)
        }
        Spacer(Modifier.height(6.dp))
        val h = best.honey
        if (h != null) {
            Text(honeyRange(h), style = MaterialTheme.typography.displaySmall, color = NexusColors.Gold)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Pill(h.quality.short, qualityColor(h.quality))
                Spacer(Modifier.width(6.dp))
                Text("мёда в час · середина ~${Format.compact(h.mid)}", style = MaterialTheme.typography.bodySmall, color = NexusColors.TextSecondary)
            }
            Text(h.basis, style = MaterialTheme.typography.bodySmall, color = NexusColors.TextMuted)
        } else {
            Text("Прогноз мёда/ч недоступен", style = MaterialTheme.typography.titleMedium, color = NexusColors.TextSecondary)
            Text("Выбор сделан по относительной продуктивности. Проведите сессию с замером мёда или укажите скорость сбора.",
                style = MaterialTheme.typography.bodySmall, color = NexusColors.TextMuted)
        }
        best.travelSeconds?.let { InfoRow("Полёт до улья (замер)", "${it.roundToInt()} с") }
        if (best.activities.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            best.activities.forEach { Text("★ $it", style = MaterialTheme.typography.bodySmall, color = NexusColors.Gold) }
        }
        Spacer(Modifier.height(8.dp))
        Text("ПОЧЕМУ ЭТО ПОЛЕ", style = MaterialTheme.typography.labelSmall, color = NexusColors.VioletSoft)
        explanation.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, color = NexusColors.TextSecondary) }
    }
}

@Composable
private fun RankedFieldCard(f: FieldForecast, expanded: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val color = NexusColors.pollen(f.field.dominantColor)
    GlassCard(modifier, onClick = onClick, accent = if (f.rank == 1) color else null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("#${f.rank}", style = MaterialTheme.typography.titleMedium, color = if (f.rank == 1) NexusColors.Gold else NexusColors.TextSecondary)
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(f.field.name, style = MaterialTheme.typography.titleSmall, color = NexusColors.TextPrimary)
                Text(
                    honeyRange(f.honey) + (f.travelSeconds?.let { " · полёт ${it.roundToInt()} с" } ?: ""),
                    style = MaterialTheme.typography.bodySmall, color = NexusColors.TextSecondary
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("${f.scorePercent}%", style = MaterialTheme.typography.titleMedium, color = color)
                Pill(f.honey?.quality?.short ?: "ИНДЕКС", qualityColor(f.honey?.quality))
            }
        }
        NexusProgress(f.scorePercent / 100f, color = color, height = 4.dp)
        if (f.activities.isNotEmpty()) f.activities.take(2).forEach {
            Text("★ $it", style = MaterialTheme.typography.bodySmall, color = NexusColors.Gold)
        }
        if (expanded) {
            Spacer(Modifier.height(6.dp))
            Text("Вклад в оценку (0–100% от лучшего по каждому фактору)", style = MaterialTheme.typography.labelSmall, color = NexusColors.VioletSoft)
            InfoRow("Мёд", "${(f.components.honey * 100).roundToInt()}%")
            if (f.components.quests > 0) InfoRow("Задания", "${(f.components.quests * 100).roundToInt()}%")
            if (f.components.bosses > 0) InfoRow("Боссы/мобы", "${(f.components.bosses * 100).roundToInt()}%")
            if (f.components.stickers > 0) InfoRow("Наклейки", "${(f.components.stickers * 100).roundToInt()}%")
            if (f.boostMultiplier > 1.0001) InfoRow("Бусты", "×${String.format(java.util.Locale.US, "%.2f", f.boostMultiplier)}")
            Spacer(Modifier.height(4.dp))
            f.reasons.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, color = NexusColors.TextSecondary) }
        }
    }
}
