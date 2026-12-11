package com.beenexus.features.besthive

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.beenexus.core.models.HiveBee
import com.beenexus.data.catalog.GameCatalog
import com.beenexus.design.NexusChip
import com.beenexus.design.NexusColors
import com.beenexus.design.NexusDialog
import com.beenexus.design.NexusSwitch
import com.beenexus.design.NexusTextField
import com.beenexus.design.Pill
import com.beenexus.design.Stepper
import com.beenexus.features.besthive.domain.HiveTextParser
import com.beenexus.features.besthive.domain.ParsedBee
import kotlin.math.roundToInt

/**
 * Быстрый ввод улья: счётчики «−/+» по всем пчёлам сразу или одна строка текста.
 * Чтение игры невозможно (это был бы чит), поэтому ввод сделан максимально коротким.
 */
@Composable
fun QuickHiveDialog(
    current: List<HiveBee>,
    slots: Int,
    onDismiss: () -> Unit,
    onApplyCounts: (Map<String, Int>, Int) -> Unit,
    onApplyText: (List<ParsedBee>, Boolean) -> Unit
) {
    var mode by rememberSaveable { mutableStateOf(0) }
    var counts by rememberSaveable { mutableStateOf<Map<String, Int>>(current.groupingBy { it.typeId }.eachCount()) }
    val avg = if (current.isEmpty()) 1 else current.map { it.level }.average().roundToInt()
    var level by rememberSaveable { mutableStateOf(avg.coerceIn(1, 25)) }
    var query by rememberSaveable { mutableStateOf("") }
    var text by rememberSaveable { mutableStateOf("") }
    var replace by rememberSaveable { mutableStateOf(current.isEmpty()) }

    val parsed = if (mode == 1) HiveTextParser.parse(text, level) else null
    val total = if (mode == 0) counts.values.sum() else (parsed?.total ?: 0) + if (replace) 0 else current.size

    NexusDialog(
        title = "Быстрый ввод улья",
        onDismiss = onDismiss,
        confirmText = "Сохранить ($total)",
        confirmEnabled = if (mode == 0) true else (parsed?.bees?.isNotEmpty() == true),
        onConfirm = {
            if (mode == 0) onApplyCounts(counts, level) else parsed?.let { onApplyText(it.bees, replace) }
        }
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            NexusChip("Счётчики", mode == 0, { mode = 0 }, accent = NexusColors.Gold)
            NexusChip("Одной строкой", mode == 1, { mode = 1 }, accent = NexusColors.Gold)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (mode == 0) "Уровень новых пчёл" else "Уровень, если не указан", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
            Stepper(level, { level = it }, 1..25)
        }
        Text(
            "Всего: $total" + (if (total > slots) " — слоты увеличатся до ${total.coerceAtMost(50)}" else " из $slots слотов"),
            style = MaterialTheme.typography.labelMedium,
            color = if (total > 50) NexusColors.Danger else NexusColors.VioletSoft
        )

        if (mode == 0) {
            NexusTextField(query, { query = it }, "Поиск пчелы")
            Column(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState())) {
                val list = GameCatalog.bees
                    .filter { it.name.contains(query, ignoreCase = true) }
                    .sortedWith(compareByDescending<com.beenexus.core.models.BeeType> { (counts[it.id] ?: 0) > 0 }.thenBy { it.rarity.ordinal })
                list.forEach { b ->
                    val n = counts[b.id] ?: 0
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(9.dp).clip(CircleShape).background(NexusColors.pollen(b.color)))
                        Spacer(Modifier.width(6.dp))
                        Text(b.name.removeSuffix(" Bee"), modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                            color = if (n > 0) NexusColors.TextPrimary else NexusColors.TextSecondary, style = MaterialTheme.typography.bodyMedium)
                        Pill(b.rarity.title.take(4), rarityColor(b.rarity))
                        Spacer(Modifier.width(4.dp))
                        Stepper(n, { v -> counts = counts + (b.id to v) }, 0..50)
                    }
                }
            }
            Text("Уже введённые пчёлы сохраняют свои уровни и gifted; точные уровни можно поправить потом в списке.",
                style = MaterialTheme.typography.bodySmall, color = NexusColors.TextMuted)
        } else {
            NexusTextField(text, { text = it }, "Например: cool x5 10, bubble 12 g, rad 3шт ур9", singleLine = false)
            Text("x5 или 5шт — количество, число — уровень, g — gifted. Можно по-русски: «кул 8, ниндзя x2».",
                style = MaterialTheme.typography.bodySmall, color = NexusColors.TextMuted)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Заменить текущий улей", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                NexusSwitch(replace, { replace = it })
            }
            parsed?.let { p ->
                Column(Modifier.heightIn(max = 160.dp).verticalScroll(rememberScrollState())) {
                    p.bees.forEach { e ->
                        Text("✓ ${GameCatalog.bee(e.typeId)?.name} ×${e.count}, ур. ${e.level}" + if (e.gifted) ", gifted" else "",
                            style = MaterialTheme.typography.bodySmall, color = NexusColors.Success)
                    }
                    p.unknown.forEach { Text("✗ не понял: «$it»", style = MaterialTheme.typography.bodySmall, color = NexusColors.Warning) }
                }
            }
        }
    }
}
