package com.eclipse.ui.console

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.VerticalAlignBottom
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.eclipse.AppContainer
import com.eclipse.core.db.LogEntity
import com.eclipse.core.repo.LogLevel
import com.eclipse.core.repo.RunState
import com.eclipse.design.CodeFont
import com.eclipse.design.EclipseChip
import com.eclipse.design.EclipseColors
import com.eclipse.design.EclipseTextField
import com.eclipse.design.EmptyState
import com.eclipse.design.GlassIconButton
import com.eclipse.design.metalBorder
import com.eclipse.ui.common.EclipseDialog
import com.eclipse.ui.common.ScreenHeader
import com.eclipse.ui.common.eclipseViewModel
import com.eclipse.ui.common.formatClock
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ConsoleViewModel(private val c: AppContainer) : ViewModel() {
    /** В хронологическом порядке (база отдаёт новые первыми). */
    val logs: StateFlow<List<LogEntity>> = c.console.logs.map { it.asReversed() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val run: StateFlow<RunState> = c.runner.state
    fun clear() = viewModelScope.launch { c.console.clear() }
    fun stop() = c.runner.stop()
}

fun levelColor(level: LogLevel): Color = when (level) {
    LogLevel.INFO -> EclipseColors.TextPrimary
    LogLevel.WARN -> EclipseColors.Warn
    LogLevel.ERROR -> EclipseColors.NeonRed
    LogLevel.SYSTEM -> EclipseColors.TextSecondary
}

@Composable
fun ConsoleScreen(container: AppContainer) {
    val vm = eclipseViewModel { ConsoleViewModel(container) }
    val logs by vm.logs.collectAsStateWithLifecycle()
    val run by vm.run.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(LogLevel.entries.toSet()) }
    var query by remember { mutableStateOf("") }
    var follow by remember { mutableStateOf(true) }
    var confirmClear by remember { mutableStateOf(false) }

    val counts = remember(logs) { logs.groupingBy { LogLevel.of(it.level) }.eachCount() }
    val visible = remember(logs, enabled, query) {
        logs.filter { LogLevel.of(it.level) in enabled && (query.isBlank() || it.message.contains(query, true) || it.source.contains(query, true)) }
    }
    val listState = rememberLazyListState()
    LaunchedEffect(visible.size, follow) {
        if (follow && visible.isNotEmpty()) listState.scrollToItem(visible.size - 1)
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Console", if (run.running) "выполняется: ${run.scriptName}" else "${logs.size} записей") {
            if (run.running) GlassIconButton(Icons.Rounded.Stop, "Остановить", { vm.stop() }, active = true)
            GlassIconButton(Icons.Rounded.VerticalAlignBottom, "Следить за выводом", { follow = !follow }, active = follow)
            GlassIconButton(Icons.Rounded.ContentCopy, "Копировать", {
                val text = visible.joinToString("\n") { "[${formatClock(it.time)}] ${LogLevel.of(it.level).name} ${it.message}" }
                (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("ECLIPSE console", text))
                Toast.makeText(context, "Скопировано строк: ${visible.size}", Toast.LENGTH_SHORT).show()
            })
            GlassIconButton(Icons.Rounded.DeleteSweep, "Очистить", { confirmClear = true })
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            LogLevel.entries.forEach { lvl ->
                EclipseChip("${lvl.title} · ${counts[lvl] ?: 0}", lvl in enabled, {
                    enabled = if (lvl in enabled) enabled - lvl else enabled + lvl
                })
            }
        }
        EclipseTextField(query, { query = it }, "Фильтр по тексту", Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), leading = Icons.Rounded.Search)

        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp)
                .background(EclipseColors.BackgroundSecondary.copy(alpha = 0.95f), RoundedCornerShape(16.dp))
                .border(1.dp, metalBorder(red = 0.2f), RoundedCornerShape(16.dp))
        ) {
            if (visible.isEmpty()) {
                EmptyState("Консоль пуста", if (logs.isEmpty()) "Запусти скрипт в редакторе — сюда попадут print, warn и ошибки с временем." else "Нет записей под выбранный фильтр.")
            } else {
                SelectionContainer {
                    LazyColumn(state = listState, contentPadding = PaddingValues(vertical = 8.dp)) {
                        items(visible, key = { it.id }) { LogRow(it) }
                    }
                }
            }
        }
    }

    if (confirmClear) {
        EclipseDialog("Очистить консоль?", { confirmClear = false }, confirmText = "Очистить", danger = true, onConfirm = { vm.clear(); confirmClear = false }) {
            Text("Будут удалены все ${logs.size} записей.", style = MaterialTheme.typography.bodyMedium, color = EclipseColors.TextSecondary)
        }
    }
}

@Composable
private fun LogRow(log: LogEntity) {
    val level = LogLevel.of(log.level)
    val color = levelColor(level)
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(horizontal = 10.dp, vertical = 3.dp)) {
        Box(Modifier.width(3.dp).fillMaxHeight().background(color.copy(alpha = if (level == LogLevel.INFO) 0.25f else 0.9f), RoundedCornerShape(2.dp)))
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(formatClock(log.time), style = MaterialTheme.typography.labelSmall.copy(fontFamily = CodeFont), color = EclipseColors.TextMuted)
                if (log.source.isNotEmpty()) {
                    Spacer(Modifier.width(6.dp))
                    Text(log.source, style = MaterialTheme.typography.labelSmall, color = EclipseColors.TextSecondary, maxLines = 1)
                }
            }
            Text(log.message, style = MaterialTheme.typography.bodySmall.copy(fontFamily = CodeFont), color = color)
        }
    }
}
