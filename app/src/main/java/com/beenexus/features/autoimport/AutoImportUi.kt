package com.beenexus.features.autoimport

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import com.beenexus.core.preferences.AppSettings
import com.beenexus.design.ButtonStyle
import com.beenexus.design.GlassCard
import com.beenexus.design.NexusButton
import com.beenexus.design.NexusColors
import com.beenexus.design.NexusSwitch
import com.beenexus.design.Pill
import com.beenexus.design.SectionHeader
import com.beenexus.features.shared.rememberNow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class AutoImportViewModel(private val c: AppContainer) : ViewModel() {
    val settings: StateFlow<AppSettings> = c.settings.settings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())
    val status: StateFlow<ImportStatus> = c.screenshots.status
    val permission: String get() = c.screenshots.permission
    fun hasPermission() = c.screenshots.hasPermission()

    fun enable() = viewModelScope.launch {
        c.settings.setAutoImport(true)
        c.screenshots.attach("activity")
    }

    fun disable() = viewModelScope.launch { c.settings.setAutoImport(false) }

    fun scan(onDone: (Int) -> Unit) = viewModelScope.launch { onDone(c.screenshots.scanNow()) }
}

/** Карточка «Автоматический режим». [compact] — короткий вариант для Dashboard. */
@Composable
fun AutoImportCard(compact: Boolean = false) {
    val vm = nexusViewModel { AutoImportViewModel(it) }
    val st by vm.settings.collectAsStateWithLifecycle()
    val status by vm.status.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val now = rememberNow(30_000)

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) vm.enable()
        else Toast.makeText(context, "Без доступа к фото автоимпорт не работает. На Android 14 выберите «Разрешить все».", Toast.LENGTH_LONG).show()
    }
    val turnOn: () -> Unit = { if (vm.hasPermission()) vm.enable() else launcher.launch(vm.permission) }

    val enabled = st.autoImport && vm.hasPermission()
    GlassCard(accent = if (enabled) NexusColors.Success else NexusColors.Gold) {
        SectionHeader("⚡ Автоматический режим", if (compact) null else "Скриншот в игре → данные обновляются сами")
        if (!enabled) {
            Text(
                "Включи один раз: дальше просто делай скриншоты в игре. Мёд, пыльца и рюкзак обновятся сами, " +
                    "а по нескольким скринам приложение само замерит скорость сбора и конвертации.",
                style = MaterialTheme.typography.bodySmall, color = NexusColors.TextSecondary
            )
            Spacer(Modifier.height(8.dp))
            NexusButton("Включить автоимпорт", turnOn, Modifier.fillMaxWidth(), icon = Icons.Rounded.AutoAwesome)
            if (st.autoImport && !vm.hasPermission()) {
                Spacer(Modifier.height(6.dp))
                NexusButton("Открыть разрешения приложения", {
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }, Modifier.fillMaxWidth(), style = ButtonStyle.Secondary)
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        status.lastImportAt?.let { "Последний скрин: ${Format.minutesHuman(now - it)} назад" } ?: "Жду скриншот из игры…",
                        style = MaterialTheme.typography.bodySmall, color = NexusColors.TextPrimary
                    )
                    status.lastMessage?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = NexusColors.TextSecondary) }
                }
                Pill("ВКЛ", NexusColors.Success)
            }
            if (!compact) {
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    NexusButton("Проверить сейчас", {
                        vm.scan { n -> Toast.makeText(context, if (n > 0) "Обработано скриншотов: $n" else "Новых скриншотов игры нет", Toast.LENGTH_SHORT).show() }
                    }, Modifier.weight(1f), style = ButtonStyle.Secondary, icon = Icons.Rounded.Refresh)
                    NexusSwitch(true, { vm.disable() })
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "Работает, пока открыто приложение или запущена плавающая панель. Читаются только новые скриншоты; " +
                        "если на кадре нет HUD игры, он пропускается. Игра не читается и не управляется.",
                    style = MaterialTheme.typography.bodySmall, color = NexusColors.TextMuted
                )
            }
        }
    }
}
