package com.beenexus.features.shared

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.beenexus.core.common.Format
import com.beenexus.core.models.Field
import com.beenexus.core.models.PollenColor
import com.beenexus.data.catalog.GameCatalog
import com.beenexus.design.NexusChip
import com.beenexus.design.NexusColors
import com.beenexus.design.NexusDialog
import com.beenexus.design.NexusTextField
import kotlinx.coroutines.delay

/** Текущее время, обновляемое с периодом [periodMs] — для таймеров на экране. */
@Composable
fun rememberNow(periodMs: Long = 1_000L): Long {
    val now by produceState(System.currentTimeMillis(), periodMs) {
        while (true) {
            value = System.currentTimeMillis()
            delay(periodMs)
        }
    }
    return now
}

@Composable
fun FieldChips(
    selected: String?,
    onSelect: (String?) -> Unit,
    fields: List<Field> = GameCatalog.fields,
    allowNone: Boolean = true,
    noneLabel: String = "Не указано"
) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (allowNone) NexusChip(noneLabel, selected == null, { onSelect(null) })
        fields.forEach { f ->
            NexusChip(f.name.removeSuffix(" Field"), selected == f.id, { onSelect(f.id) }, accent = NexusColors.pollen(f.dominantColor))
        }
    }
}

@Composable
fun ColorChips(selected: PollenColor?, onSelect: (PollenColor?) -> Unit, noneLabel: String = "Любой") {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        NexusChip(noneLabel, selected == null, { onSelect(null) })
        PollenColor.entries.forEach { c -> NexusChip(c.title, selected == c, { onSelect(c) }, accent = NexusColors.pollen(c)) }
    }
}

/** Старт фарм-сессии: поле + мёд на старте (для честного расчёта мёда в час). */
@Composable
fun StartSessionDialog(
    suggestedField: String?,
    currentHoney: Long?,
    onDismiss: () -> Unit,
    onStart: (fieldId: String?, honey: Long?) -> Unit
) {
    var field by rememberSaveable { mutableStateOf(suggestedField) }
    var honey by rememberSaveable { mutableStateOf(currentHoney?.toString().orEmpty()) }
    NexusDialog("Новая фарм-сессия", onDismiss, "Старт", onConfirm = { onStart(field, Format.parseLong(honey)) }) {
        Text("Поле", style = MaterialTheme.typography.labelMedium)
        FieldChips(field, { field = it })
        NexusTextField(honey, { honey = it }, "Мёд сейчас (необязательно)", numeric = true)
        Text("Без мёда на старте и в конце статистика не покажет мёд/час — мы не подставляем догадки.",
            style = MaterialTheme.typography.bodySmall, color = NexusColors.TextMuted)
    }
}

@Composable
fun StopSessionDialog(
    onDismiss: () -> Unit,
    suggestedHoney: Long? = null,
    onStop: (honey: Long?, pollen: Long?, notes: String) -> Unit
) {
    // Подставляем мёд, только если он обновлён после старта сессии (например, скриншотом).
    var honey by rememberSaveable { mutableStateOf(suggestedHoney?.toString().orEmpty()) }
    var pollen by rememberSaveable { mutableStateOf("") }
    var notes by rememberSaveable { mutableStateOf("") }
    NexusDialog("Завершить сессию", onDismiss, "Сохранить", onConfirm = {
        onStop(Format.parseLong(honey), Format.parseLong(pollen), notes.trim())
    }) {
        NexusTextField(honey, { honey = it }, "Мёд сейчас", numeric = true)
        NexusTextField(pollen, { pollen = it }, "Собрано пыльцы (необязательно)", numeric = true)
        NexusTextField(notes, { notes = it }, "Заметка", singleLine = false, modifier = Modifier.fillMaxWidth())
    }
}
