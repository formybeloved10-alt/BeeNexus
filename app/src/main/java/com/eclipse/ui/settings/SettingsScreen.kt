package com.eclipse.ui.settings

import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.eclipse.AppContainer
import com.eclipse.BuildConfigInfo
import com.eclipse.R
import com.eclipse.core.prefs.AppSettings
import com.eclipse.core.runtime.LuauRuntime
import com.eclipse.design.ButtonKind
import com.eclipse.design.EclipseButton
import com.eclipse.design.EclipseColors
import com.eclipse.design.EclipseTextField
import com.eclipse.design.GlassPanel
import com.eclipse.design.SectionLabel
import com.eclipse.design.Wordmark
import com.eclipse.design.metalBorder
import com.eclipse.design.reveal
import com.eclipse.ui.common.EclipseDialog
import com.eclipse.ui.common.MetaRow
import com.eclipse.ui.common.ScreenHeader
import com.eclipse.ui.common.StepperRow
import com.eclipse.ui.common.ToggleRow
import com.eclipse.ui.common.eclipseViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(private val c: AppContainer) : ViewModel() {
    val settings = c.settings.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())
    fun update(t: (AppSettings) -> AppSettings) = viewModelScope.launch { c.settings.update(t) }
    fun clearConsole() = viewModelScope.launch { c.console.clear() }
}

@Composable
fun SettingsScreen(container: AppContainer) {
    val vm = eclipseViewModel { SettingsViewModel(container) }
    val s by vm.settings.collectAsStateWithLifecycle()
    var confirmClear by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Settings", "всё хранится только на этом устройстве")
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SectionLabel("Профиль")
            GlassPanel(Modifier.fillMaxWidth().reveal(0)) {
                // Локальная копия: пока печатаешь, поле не «прыгает» от сохранения в DataStore.
                var nick by remember { mutableStateOf<String?>(null) }
                EclipseTextField(nick ?: s.nickname, { v -> nick = v; vm.update { st -> st.copy(nickname = v.take(24)) } }, "Никнейм (необязательно)", Modifier.fillMaxWidth())
            }

            SectionLabel("Анимации")
            GlassPanel(Modifier.fillMaxWidth().reveal(1)) {
                ToggleRow("Reduced Motion", "Без 3D-движения, частиц и переходов — экономит батарею", s.reducedMotion) { v -> vm.update { it.copy(reducedMotion = v) } }
                ToggleRow("Частицы", "Тлеющие искры на фоне", s.particles) { v -> vm.update { it.copy(particles = v) } }
                ToggleRow("Параллакс", "Сцена реагирует на наклон телефона", s.parallax) { v -> vm.update { it.copy(parallax = v) } }
                ToggleRow("Тактильный отклик", "Лёгкая вибрация при нажатиях", s.haptics) { v -> vm.update { it.copy(haptics = v) } }
            }

            SectionLabel("Редактор")
            GlassPanel(Modifier.fillMaxWidth().reveal(2)) {
                StepperRow("Размер шрифта", "${s.editorFontSize} sp", onMinus = { vm.update { it.copy(editorFontSize = (it.editorFontSize - 1).coerceAtLeast(10)) } }, onPlus = { vm.update { it.copy(editorFontSize = (it.editorFontSize + 1).coerceAtMost(24)) } })
                StepperRow("Табуляция", "${s.tabSize} пробела", onMinus = { vm.update { it.copy(tabSize = 2) } }, onPlus = { vm.update { it.copy(tabSize = 4) } })
                ToggleRow("Нумерация строк", null, s.lineNumbers) { v -> vm.update { it.copy(lineNumbers = v) } }
                ToggleRow("Автоотступы", "Новый уровень после then/do/function, снятие на end", s.autoIndent) { v -> vm.update { it.copy(autoIndent = v) } }
                ToggleRow("Автосохранение", "Через секунду после правки", s.autosave) { v -> vm.update { it.copy(autosave = v) } }
            }

            SectionLabel("Luau Runtime")
            GlassPanel(Modifier.fillMaxWidth().reveal(3)) {
                StepperRow("Лимит времени", "${s.timeLimitSec} с", "Скрипт остановится, если работает дольше",
                    onMinus = { vm.update { it.copy(timeLimitSec = step(it.timeLimitSec, -1, listOf(1, 2, 5, 10, 20, 30, 60, 120))) } },
                    onPlus = { vm.update { it.copy(timeLimitSec = step(it.timeLimitSec, 1, listOf(1, 2, 5, 10, 20, 30, 60, 120))) } })
                StepperRow("Лимит памяти", "${s.memoryLimitMb} МБ", "Больше выделить нельзя — скрипт получит ошибку",
                    onMinus = { vm.update { it.copy(memoryLimitMb = step(it.memoryLimitMb, -1, listOf(8, 16, 32, 64, 128, 256))) } },
                    onPlus = { vm.update { it.copy(memoryLimitMb = step(it.memoryLimitMb, 1, listOf(8, 16, 32, 64, 128, 256))) } })
                Spacer(Modifier.height(6.dp))
                Text("Разрешения скриптов", style = MaterialTheme.typography.labelMedium, color = EclipseColors.TextSecondary)
                ToggleRow("os", "os.time, os.clock, os.date", s.allowOs) { v -> vm.update { it.copy(allowOs = v) } }
                ToggleRow("wait / task.wait", "Паузы внутри скрипта (входят в лимит времени)", s.allowWait) { v -> vm.update { it.copy(allowWait = v) } }
                ToggleRow("debug", "Отладочная библиотека (traceback, info)", s.allowDebug) { v -> vm.update { it.copy(allowDebug = v) } }
                ToggleRow("Очищать консоль при запуске", null, s.clearConsoleOnRun) { v -> vm.update { it.copy(clearConsoleOnRun = v) } }
                Spacer(Modifier.height(6.dp))
                Text(
                    "Песочница: глобальные таблицы только для чтения, нет доступа к файлам, сети и другим приложениям. Скрипты выполняются только внутри ECLIPSE.",
                    style = MaterialTheme.typography.bodySmall, color = EclipseColors.TextSecondary
                )
            }

            SectionLabel("Данные")
            GlassPanel(Modifier.fillMaxWidth().reveal(4)) {
                EclipseButton("Очистить консоль", { confirmClear = true }, Modifier.fillMaxWidth(), icon = Icons.Rounded.DeleteSweep, kind = ButtonKind.Danger)
            }

            SectionLabel("О приложении")
            GlassPanel(Modifier.fillMaxWidth().reveal(5), glow = 0.5f) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(
                        painterResource(R.drawable.eclipse_logo), null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(64.dp).clip(RoundedCornerShape(16.dp)).border(1.dp, metalBorder(red = 0.8f), RoundedCornerShape(16.dp))
                    )
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Wordmark(style = MaterialTheme.typography.titleLarge)
                        Text("Версия ${BuildConfigInfo.VERSION}", style = MaterialTheme.typography.bodySmall, color = EclipseColors.TextSecondary)
                    }
                }
                Spacer(Modifier.height(10.dp))
                MetaRow("Luau", "${LuauRuntime.version} (${if (LuauRuntime.available) "загружен" else "недоступен"})")
                MetaRow("Без ключей и регистрации", "да")
                MetaRow("Сеть", "не используется")
                Spacer(Modifier.height(6.dp))
                Text("Luau — © Roblox Corporation, лицензия MIT; основан на Lua 5.1 © Lua.org, PUC-Rio (MIT).", style = MaterialTheme.typography.bodySmall, color = EclipseColors.TextMuted)
            }
            Spacer(Modifier.height(16.dp))
        }
    }

    if (confirmClear) {
        EclipseDialog("Очистить консоль?", { confirmClear = false }, confirmText = "Очистить", danger = true, onConfirm = { vm.clearConsole(); confirmClear = false }) {
            Text("Все записи консоли будут удалены.", style = MaterialTheme.typography.bodyMedium, color = EclipseColors.TextSecondary)
        }
    }
}

/** Следующее/предыдущее значение из ряда удобных шагов. */
fun step(current: Int, dir: Int, values: List<Int>): Int {
    val idx = values.indexOfFirst { it >= current }.let { if (it < 0) values.size - 1 else it }
    val base = when {
        values[idx] == current -> idx + dir
        dir < 0 -> idx - 1
        else -> idx
    }
    return values[base.coerceIn(0, values.size - 1)]
}
