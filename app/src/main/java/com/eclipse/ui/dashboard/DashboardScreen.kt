package com.eclipse.ui.dashboard

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.eclipse.AppContainer
import com.eclipse.BuildConfigInfo
import com.eclipse.core.db.ScriptEntity
import com.eclipse.core.prefs.AppSettings
import com.eclipse.core.repo.LogLevel
import com.eclipse.core.repo.RunState
import com.eclipse.core.repo.Templates
import com.eclipse.core.runtime.LuauRuntime
import com.eclipse.core.runtime.RunStatus
import com.eclipse.design.ButtonKind
import com.eclipse.design.EclipseButton
import com.eclipse.design.EclipseColors
import com.eclipse.design.EclipseTextField
import com.eclipse.design.GlassIconButton
import com.eclipse.design.GlassPanel
import com.eclipse.design.SectionLabel
import com.eclipse.design.StatusDot
import com.eclipse.design.Wordmark
import com.eclipse.design.metalBorder
import com.eclipse.design.reveal
import com.eclipse.motion.EclipseSymbol
import com.eclipse.ui.Dest
import com.eclipse.ui.common.EclipseDialog
import com.eclipse.ui.common.MetaRow
import com.eclipse.ui.common.eclipseViewModel
import com.eclipse.ui.common.relativeTime
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class DashboardState(
    val scripts: List<ScriptEntity> = emptyList(),
    val errors: Int = 0,
    val warnings: Int = 0,
    val run: RunState = RunState(),
    val settings: AppSettings = AppSettings()
)

class DashboardViewModel(private val c: AppContainer) : ViewModel() {
    val state: StateFlow<DashboardState> = combine(c.scripts.all, c.console.logs, c.runner.state, c.settings.settings) { s, logs, run, st ->
        DashboardState(s, logs.count { it.level == LogLevel.ERROR.code }, logs.count { it.level == LogLevel.WARN.code }, run, st)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DashboardState())

    fun newScript(onCreated: (Long) -> Unit) = viewModelScope.launch {
        onCreated(c.scripts.create("script.luau", Templates.EMPTY))
    }

    fun import(resolver: android.content.ContentResolver, uris: List<android.net.Uri>, onDone: (Long?) -> Unit) = viewModelScope.launch {
        val (ids, _) = c.scripts.import(resolver, uris)
        onDone(ids.firstOrNull())
    }

    fun setNickname(name: String) = viewModelScope.launch { c.settings.update { it.copy(nickname = name.trim().take(24)) } }
}

@Composable
fun DashboardScreen(
    container: AppContainer,
    time: State<Float>,
    tilt: State<Offset>,
    onOpenScript: (Long) -> Unit,
    onNavigate: (Dest) -> Unit
) {
    val vm = eclipseViewModel { DashboardViewModel(container) }
    val s by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var profileOpen by remember { mutableStateOf(false) }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) vm.import(context.contentResolver, uris) { id -> if (id != null) onOpenScript(id) else onNavigate(Dest.HUB) }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        // Верх: логотип, версия, настройки, профиль
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().padding(start = 20.dp, end = 14.dp, top = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Wordmark(style = MaterialTheme.typography.headlineSmall.copy(letterSpacing = MaterialTheme.typography.displaySmall.letterSpacing))
                Text("v${BuildConfigInfo.VERSION} · Luau ${LuauRuntime.version}", style = MaterialTheme.typography.labelSmall, color = EclipseColors.TextSecondary)
            }
            GlassIconButton(Icons.Rounded.Settings, "Настройки", { onNavigate(Dest.SETTINGS) })
            Spacer(Modifier.width(8.dp))
            Avatar(s.settings.nickname) { profileOpen = true }
        }

        // Центр: объёмное затмение (можно наклонять пальцем)
        Box(Modifier.fillMaxWidth().padding(top = 4.dp), contentAlignment = Alignment.Center) {
            EclipseSymbol(Modifier.widthIn(max = 420.dp).fillMaxWidth().aspectRatio(1.05f), time, tilt, interactive = true)
        }

        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            StatusCard(s, Modifier.reveal(0))

            Row(Modifier.fillMaxWidth().reveal(1), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                EclipseButton("Новый", { vm.newScript(onOpenScript) }, Modifier.weight(1f), icon = Icons.Rounded.Add)
                EclipseButton("Импорт", { importer.launch(arrayOf("*/*")) }, Modifier.weight(1f), icon = Icons.Rounded.FileOpen, kind = ButtonKind.Secondary)
                EclipseButton("Консоль", { onNavigate(Dest.CONSOLE) }, Modifier.weight(1f), icon = Icons.Rounded.Terminal, kind = ButtonKind.Secondary)
            }

            SectionLabel("Недавние скрипты", Modifier.reveal(2)) {
                Text("Все →", style = MaterialTheme.typography.labelMedium, color = EclipseColors.NeonRed, modifier = Modifier.clickable { onNavigate(Dest.HUB) })
            }
            val recent = s.scripts.take(4)
            if (recent.isEmpty()) {
                GlassPanel(Modifier.fillMaxWidth().reveal(3)) {
                    Text("Скриптов пока нет — создай первый или импортируй .lua/.luau файл.", style = MaterialTheme.typography.bodyMedium, color = EclipseColors.TextSecondary)
                }
            }
            recent.forEachIndexed { i, script ->
                RecentRow(script, Modifier.reveal(3 + i)) { onOpenScript(script.id) }
            }
            Spacer(Modifier.height(16.dp))
        }
    }

    if (profileOpen) ProfileDialog(s, onSave = { vm.setNickname(it); profileOpen = false }, onDismiss = { profileOpen = false })
}

@Composable
private fun Avatar(nickname: String, onClick: () -> Unit) {
    val letter = nickname.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "E"
    Box(
        Modifier
            .size(42.dp)
            .clip(CircleShape)
            .background(Brush.linearGradient(listOf(EclipseColors.PrimaryRed, EclipseColors.Background)))
            .border(1.dp, metalBorder(red = 0.8f), CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(letter, style = MaterialTheme.typography.titleMedium, color = EclipseColors.TextPrimary)
    }
}

@Composable
private fun StatusCard(s: DashboardState, modifier: Modifier) {
    val runtimeOk = LuauRuntime.available
    GlassPanel(modifier.fillMaxWidth(), glow = if (s.run.running) 1f else 0.45f) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatusDot(if (!runtimeOk) EclipseColors.NeonRed else if (s.run.running) EclipseColors.Warn else EclipseColors.Success)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    when {
                        !runtimeOk -> "Рантайм недоступен"
                        s.run.running -> "Выполняется: ${s.run.scriptName}"
                        else -> "Система готова"
                    },
                    style = MaterialTheme.typography.titleMedium, color = EclipseColors.TextPrimary
                )
                Text(
                    "Изолированный Luau ${LuauRuntime.version} · лимит ${s.settings.timeLimitSec} с / ${s.settings.memoryLimitMb} МБ",
                    style = MaterialTheme.typography.bodySmall, color = EclipseColors.TextSecondary
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth()) {
            Stat("${s.scripts.size}", "скриптов", Modifier.weight(1f))
            Stat("${s.scripts.count { it.favorite }}", "в избранном", Modifier.weight(1f))
            Stat("${s.errors}", "ошибок", Modifier.weight(1f), accent = s.errors > 0)
            Stat("${s.warnings}", "предупр.", Modifier.weight(1f))
        }
        s.run.last?.let { last ->
            Spacer(Modifier.height(10.dp))
            val ok = last.status == RunStatus.OK
            Text(
                "Последний запуск: ${s.run.lastScriptName} — ${last.status.title.lowercase()} за ${last.elapsedMs} мс",
                style = MaterialTheme.typography.bodySmall,
                color = if (ok) EclipseColors.Success else EclipseColors.NeonRed,
                maxLines = 2, overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun Stat(value: String, label: String, modifier: Modifier, accent: Boolean = false) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.titleLarge, color = if (accent) EclipseColors.NeonRed else EclipseColors.TextPrimary)
        Text(label, style = MaterialTheme.typography.labelSmall, color = EclipseColors.TextSecondary, maxLines = 1)
    }
}

@Composable
private fun RecentRow(script: ScriptEntity, modifier: Modifier, onClick: () -> Unit) {
    GlassPanel(modifier.fillMaxWidth(), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp, vertical = 12.dp), onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(EclipseColors.Elevated).border(1.dp, metalBorder(red = 0.3f), RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Rounded.Code, null, tint = EclipseColors.NeonRed, modifier = Modifier.size(18.dp)) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(script.name, style = MaterialTheme.typography.titleSmall, color = EclipseColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${script.category} · ${relativeTime(script.updatedAt)}", style = MaterialTheme.typography.bodySmall, color = EclipseColors.TextSecondary, maxLines = 1)
            }
            if (script.favorite) Icon(Icons.Rounded.Star, null, tint = EclipseColors.NeonRed, modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
private fun ProfileDialog(s: DashboardState, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(s.settings.nickname) }
    EclipseDialog("Профиль", onDismiss, confirmText = "Сохранить", onConfirm = { onSave(name) }) {
        Text("Локальный профиль: без регистрации, хранится только на этом телефоне.", style = MaterialTheme.typography.bodySmall, color = EclipseColors.TextSecondary)
        Spacer(Modifier.height(10.dp))
        EclipseTextField(name, { name = it }, "Никнейм", Modifier.fillMaxWidth())
        Spacer(Modifier.height(12.dp))
        MetaRow("Скриптов", "${s.scripts.size}")
        MetaRow("Запускались", "${s.scripts.count { it.lastRunAt != null }}")
        MetaRow("Успешных последних запусков", "${s.scripts.count { it.lastRunStatus == RunStatus.OK.code }}")
    }
}
