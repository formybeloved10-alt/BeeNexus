package com.beenexus.features.settings

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.beenexus.AppContainer
import com.beenexus.core.common.nexusViewModel
import com.beenexus.core.preferences.AppSettings
import com.beenexus.design.ButtonStyle
import com.beenexus.design.GlassCard
import com.beenexus.design.NexusButton
import com.beenexus.design.NexusChip
import com.beenexus.design.NexusColors
import com.beenexus.design.NexusDialog
import com.beenexus.design.NexusSwitch
import com.beenexus.design.Pill
import com.beenexus.design.ScreenHeader
import com.beenexus.design.SectionHeader
import com.beenexus.features.autoimport.AutoImportCard
import com.beenexus.features.autoitems.domain.BoostMode
import com.beenexus.overlay.OverlayController
import com.beenexus.overlay.OverlayService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

class SettingsViewModel(private val c: AppContainer) : ViewModel() {
    val settings: StateFlow<AppSettings> = c.settings.settings
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())

    fun setReduceMotion(v: Boolean) = viewModelScope.launch { c.settings.setReduceMotion(v) }
    fun setNotifications(v: Boolean) = viewModelScope.launch { c.settings.setNotifications(v) }
    fun setThreshold(v: Float) = viewModelScope.launch { c.settings.setConvertThreshold(v) }
    fun setOpacity(v: Float) = viewModelScope.launch { c.settings.setOverlayOpacity(v) }
    fun setBoostMode(m: BoostMode) = viewModelScope.launch { c.settings.setBoostMode(m) }

    fun resetAll(onDone: () -> Unit) = viewModelScope.launch {
        withContext(Dispatchers.IO) { c.database.clearAllTables() }
        c.settings.clear()
        onDone()
    }
}

@Composable
fun SettingsScreen() {
    val vm = nexusViewModel { SettingsViewModel(it) }
    val st by vm.settings.collectAsStateWithLifecycle()
    val running by OverlayService.running.collectAsStateWithLifecycle()
    val context = LocalContext.current

    // Разрешение могло измениться в системных настройках — перечитываем при возврате на экран.
    var canDraw by remember { mutableStateOf(OverlayController.canDraw(context)) }
    var notifGranted by remember { mutableStateOf(vmCanNotify(context)) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) {
                canDraw = OverlayController.canDraw(context)
                notifGranted = vmCanNotify(context)
            }
        }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }

    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        notifGranted = granted
        if (!granted) Toast.makeText(context, "Без уведомлений напоминания не придут", Toast.LENGTH_SHORT).show()
    }
    var confirmReset by rememberSaveable { mutableStateOf(false) }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { ScreenHeader("Settings") }
        item { AutoImportCard() }

        item {
            GlassCard(accent = if (running) NexusColors.Success else null) {
                SectionHeader("Плавающая панель", "Поверх других приложений, только подсказки и таймеры")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Разрешение «Поверх других окон»", color = NexusColors.TextSecondary, modifier = Modifier.weight(1f))
                    Pill(if (canDraw) "ВЫДАНО" else "НЕТ", if (canDraw) NexusColors.Success else NexusColors.Warning)
                }
                Spacer(Modifier.height(8.dp))
                if (!canDraw) {
                    Text("Android выдаёт это разрешение только в системных настройках. Откроется экран BEE NEXUS — включите переключатель и вернитесь.",
                        style = MaterialTheme.typography.bodySmall, color = NexusColors.TextMuted)
                    Spacer(Modifier.height(8.dp))
                    NexusButton("Открыть системные настройки", {
                        context.startActivity(OverlayController.permissionIntent(context))
                    }, Modifier.fillMaxWidth(), icon = Icons.Rounded.Layers)
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NexusButton(if (running) "Панель запущена" else "Запустить панель", {
                            val res = OverlayController.start(context)
                            if (!res) Toast.makeText(context, "Не удалось запустить: нет разрешения", Toast.LENGTH_SHORT).show()
                        }, Modifier.weight(1f), enabled = !running, icon = Icons.Rounded.Layers)
                        NexusButton("Выключить", { OverlayController.stop(context) }, Modifier.weight(1f),
                            style = ButtonStyle.Danger, enabled = running, icon = Icons.Rounded.PowerSettingsNew)
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text("Прозрачность панели: ${(st.overlayOpacity * 100).roundToInt()}%", style = MaterialTheme.typography.bodySmall, color = NexusColors.TextSecondary)
                Slider(st.overlayOpacity, { vm.setOpacity(it) }, valueRange = 0.5f..1f, colors = sliderColors())
            }
        }

        item {
            GlassCard {
                SectionHeader("Уведомления", "Конвертация, конец бустов, таймеры мобов")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Напоминания", color = NexusColors.TextPrimary, modifier = Modifier.weight(1f))
                    NexusSwitch(st.notifications, { vm.setNotifications(it) })
                }
                if (!notifGranted) {
                    Spacer(Modifier.height(8.dp))
                    NexusButton("Разрешить уведомления", {
                        if (Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        else context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
                    }, Modifier.fillMaxWidth(), style = ButtonStyle.Secondary, icon = Icons.Rounded.Notifications)
                }
            }
        }

        item {
            GlassCard {
                SectionHeader("Расчёты")
                Text("Порог конвертации: ${(st.convertThreshold * 100).roundToInt()}%", color = NexusColors.TextSecondary, style = MaterialTheme.typography.bodySmall)
                Slider(st.convertThreshold, { vm.setThreshold(it) }, valueRange = 0.5f..1f, colors = sliderColors())
                Text("Режим ECO / BALANCED / MAX FARM (Adaptive Smart Farm и бусты)", color = NexusColors.TextSecondary, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    BoostMode.entries.forEach { m -> NexusChip(m.title, st.boostMode == m, { vm.setBoostMode(m) }, accent = NexusColors.Gold) }
                }
            }
        }

        item {
            GlassCard {
                SectionHeader("Интерфейс")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Уменьшить анимации", color = NexusColors.TextPrimary)
                        Text("Отключает переходы и пружинные эффекты", style = MaterialTheme.typography.bodySmall, color = NexusColors.TextMuted)
                    }
                    NexusSwitch(st.reduceMotion, { vm.setReduceMotion(it) })
                }
            }
        }

        item {
            GlassCard(accent = NexusColors.Blue) {
                SectionHeader("Ограничения и безопасность")
                listOf(
                    "BEE NEXUS — companion-приложение, а не модифицированный клиент Roblox.",
                    "Не внедряет код в игру, не обходит античит, не перехватывает сетевые запросы и не просит пароль Roblox.",
                    "Модули AUTO * — это ассистенты: расчёты, таймеры, планы и напоминания. Они не нажимают за вас и не управляют устройством, потому что разрешённого способа автоматизировать Roblox не существует.",
                    "Все игровые значения вводите вы (вручную или скриншотом). Справочник полей, предметов и таймеров приблизителен и помечен как справочный.",
                    "Работает без интернета и без сервера: данные хранятся только на устройстве."
                ).forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, color = NexusColors.TextSecondary) }
            }
        }

        item {
            NexusButton("Сбросить все данные", { confirmReset = true }, Modifier.fillMaxWidth(), style = ButtonStyle.Danger, icon = Icons.Rounded.DeleteForever)
        }
        item {
            Text("BEE NEXUS 1.3.0", style = MaterialTheme.typography.labelSmall, color = NexusColors.TextMuted)
        }
    }

    if (confirmReset) {
        NexusDialog("Сбросить всё?", { confirmReset = false }, "Сбросить", onConfirm = {
            confirmReset = false
            OverlayController.stop(context)
            vm.resetAll { }
            Toast.makeText(context, "Данные удалены", Toast.LENGTH_SHORT).show()
        }) { Text("Будут удалены профиль, улей, сессии, задания, таймеры, пресеты и настройки. Отменить нельзя.") }
    }
}

private fun vmCanNotify(context: android.content.Context): Boolean =
    com.beenexus.core.common.ReminderScheduler(context.applicationContext).canNotify()

@Composable
private fun sliderColors() = SliderDefaults.colors(
    thumbColor = NexusColors.Gold,
    activeTrackColor = NexusColors.Violet,
    inactiveTrackColor = NexusColors.GlassStrong
)
