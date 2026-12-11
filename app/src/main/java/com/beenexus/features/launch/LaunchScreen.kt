package com.beenexus.features.launch

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beenexus.R
import com.beenexus.appContainer
import com.beenexus.core.preferences.AppSettings
import com.beenexus.design.GlassCard
import com.beenexus.design.LocalReduceMotion
import com.beenexus.design.NexusColors
import com.beenexus.design.Pill
import com.beenexus.features.macro.MacroAccessibilityService
import com.beenexus.features.macro.MacroRuntime
import com.beenexus.features.macro.domain.MacroConfig
import com.beenexus.overlay.OverlayController
import com.beenexus.overlay.OverlayService

/**
 * Главный экран: одна большая кнопка «Запустить панель» и чек-лист разрешений.
 * Всё управление — на плавающей панели в игре. Остальные экраны — в «Расширенном режиме».
 */
@Composable
fun LaunchScreen(onAdvanced: () -> Unit) {
    val context = LocalContext.current
    val container = context.appContainer
    val running by OverlayService.running.collectAsStateWithLifecycle()
    val macro by MacroRuntime.state.collectAsStateWithLifecycle()
    val cfg by container.settings.macroConfig.collectAsStateWithLifecycle(MacroConfig())
    val settings by container.settings.settings.collectAsStateWithLifecycle(AppSettings())

    var canDraw by remember { mutableStateOf(OverlayController.canDraw(context)) }
    var canNotify by remember { mutableStateOf(container.reminders.canNotify()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) {
                canDraw = OverlayController.canDraw(context)
                canNotify = container.reminders.canNotify()
            }
        }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { canNotify = it }

    val reduce = LocalReduceMotion.current
    val pulse = rememberInfiniteTransition(label = "launch")
    val scale by pulse.animateFloat(1f, if (reduce || running) 1f else 1.06f,
        infiniteRepeatable(tween(1100, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "launchPulse")

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Spacer(Modifier.height(8.dp))
        Box(Modifier.size(84.dp).clip(CircleShape)) {
            Image(painterResource(R.drawable.ic_launcher_background), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.fillMaxSize().scale(1.45f))
        }
        Text("BEE NEXUS", style = MaterialTheme.typography.displaySmall, color = NexusColors.TextPrimary)
        Text("Панель и макрос для Bee Swarm Simulator", style = MaterialTheme.typography.bodyMedium, color = NexusColors.TextSecondary)

        // Большая кнопка запуска
        Box(
            Modifier.padding(vertical = 8.dp).size(190.dp).scale(scale).clip(CircleShape)
                .background(
                    if (running) Brush.linearGradient(listOf(NexusColors.Success.copy(alpha = 0.7f), NexusColors.Blue))
                    else Brush.linearGradient(listOf(NexusColors.Violet, NexusColors.Blue))
                )
                .border(3.dp, NexusColors.Gold.copy(alpha = 0.8f), CircleShape)
                .clickable {
                    when {
                        !canDraw -> context.startActivity(OverlayController.permissionIntent(context))
                        running -> openRoblox(context)
                        !OverlayController.start(context) -> Toast.makeText(context, "Не удалось запустить панель", Toast.LENGTH_SHORT).show()
                        else -> openRoblox(context)
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(if (running) "▶" else "⏻", style = MaterialTheme.typography.displaySmall, color = NexusColors.TextPrimary)
                Text(
                    when {
                        !canDraw -> "РАЗРЕШИТЬ\nПАНЕЛЬ"
                        running -> "ОТКРЫТЬ\nROBLOX"
                        else -> "ЗАПУСТИТЬ\nПАНЕЛЬ"
                    },
                    style = MaterialTheme.typography.titleMedium, color = NexusColors.TextPrimary,
                    fontWeight = FontWeight.Black, textAlign = TextAlign.Center
                )
            }
        }
        if (running) {
            Text("Панель уже запущена: открой Roblox, управление в кружке на экране.",
                style = MaterialTheme.typography.bodySmall, color = NexusColors.Success, textAlign = TextAlign.Center)
        }

        // Чек-лист
        GlassCard(Modifier.fillMaxWidth()) {
            Text("ПОДГОТОВКА", style = MaterialTheme.typography.labelMedium, color = NexusColors.VioletSoft)
            Spacer(Modifier.height(6.dp))
            CheckRow("Панель поверх игры", canDraw, "Разрешить") { context.startActivity(OverlayController.permissionIntent(context)) }
            CheckRow("Макрос (Спец. возможности)", macro.serviceConnected, "Включить") {
                context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            if (!macro.serviceConnected) {
                Text(
                    "Если пункт BEE NEXUS MACRO серый: Настройки → Приложения → BEE NEXUS → ⋮ → «Разрешить ограниченные настройки».",
                    style = MaterialTheme.typography.bodySmall, color = NexusColors.TextMuted
                )
                Text("Открыть страницу приложения", style = MaterialTheme.typography.labelMedium, color = NexusColors.Gold,
                    modifier = Modifier.padding(vertical = 4.dp).clickable {
                        context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    })
            }
            CheckRow("Калибровка (в панели → 🎯)", cfg.missingPoints.isEmpty(), null) {}
            CheckRow("Уведомления", canNotify, "Разрешить") {
                if (Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                else context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
            }
            if (!settings.autoImport) {
                Text("Совет: включи автоимпорт скриншотов в расширенном режиме — прогнозы станут точнее.",
                    style = MaterialTheme.typography.bodySmall, color = NexusColors.TextMuted)
            }
        }

        Text(
            "Расширенный режим: Smart Farm, улей, маршруты, статистика →",
            style = MaterialTheme.typography.labelLarge, color = NexusColors.VioletSoft,
            modifier = Modifier.clickable(onClick = onAdvanced).padding(8.dp)
        )
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun CheckRow(title: String, ok: Boolean, action: String?, onAction: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(if (ok) "✓" else "○", color = if (ok) NexusColors.Success else NexusColors.TextMuted, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.width(10.dp))
        Text(title, style = MaterialTheme.typography.bodyMedium, color = NexusColors.TextPrimary, modifier = Modifier.weight(1f))
        if (!ok && action != null) {
            Box(Modifier.clip(CircleShape).clickable(onClick = onAction)) { Pill(action, NexusColors.Gold) }
        } else if (ok) {
            Pill("ГОТОВО", NexusColors.Success)
        }
    }
}

private fun openRoblox(context: android.content.Context) {
    val intent = context.packageManager.getLaunchIntentForPackage(MacroAccessibilityService.ROBLOX_PACKAGE)
    if (intent != null) context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    else Toast.makeText(context, "Панель запущена. Открой Roblox.", Toast.LENGTH_SHORT).show()
}
