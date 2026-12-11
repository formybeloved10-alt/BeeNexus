package com.beenexus.features.macro

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Accessibility
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import com.beenexus.data.NexusSnapshot
import com.beenexus.data.catalog.GameCatalog
import com.beenexus.design.ButtonStyle
import com.beenexus.design.GlassCard
import com.beenexus.design.InfoRow
import com.beenexus.design.NexusButton
import com.beenexus.design.NexusChip
import com.beenexus.design.NexusColors
import com.beenexus.design.NexusProgress
import com.beenexus.design.NexusTextField
import com.beenexus.design.Pill
import com.beenexus.design.ScreenHeader
import com.beenexus.design.SectionHeader
import com.beenexus.features.macro.domain.CalPoint
import com.beenexus.features.macro.domain.GatherPattern
import com.beenexus.features.macro.domain.MacroConfig
import com.beenexus.features.macro.domain.MacroMode
import com.beenexus.features.macro.domain.NPoint
import com.beenexus.features.macro.domain.RouteParser
import com.beenexus.features.shared.FieldChips
import com.beenexus.features.shared.rememberNow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

class MacroViewModel(private val c: AppContainer) : ViewModel() {
    val config: StateFlow<MacroConfig> = c.settings.macroConfig.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MacroConfig())
    val snapshot: StateFlow<NexusSnapshot> = c.state.snapshot
    val runtime = MacroRuntime.state

    fun update(transform: (MacroConfig) -> MacroConfig) = viewModelScope.launch {
        c.settings.saveMacroConfig(transform(c.settings.macroConfig.first()))
    }

    fun savePoints(points: Map<CalPoint, NPoint>) = update { it.copy(points = points) }
}

@Composable
fun MacroScreen(onBack: () -> Unit) {
    val vm = nexusViewModel { MacroViewModel(it) }
    val cfg by vm.config.collectAsStateWithLifecycle()
    val rt by vm.runtime.collectAsStateWithLifecycle()
    val s by vm.snapshot.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val now = rememberNow()
    var calibrating by rememberSaveable { mutableStateOf(false) }
    var routeField by rememberSaveable { mutableStateOf<String?>(cfg.fixedField ?: s.topField?.field?.id) }
    var toText by rememberSaveable { mutableStateOf("") }
    var backText by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(routeField, cfg.routes, cfg.returnRoutes) {
        routeField?.let { f -> toText = cfg.routes[f].orEmpty(); backText = cfg.returnRoutes[f].orEmpty() }
    }

    fun start(req: MacroRequest) {
        if (!MacroRuntime.start(req)) {
            Toast.makeText(context, "Включи «BEE NEXUS MACRO» в Спец. возможностях (кнопка выше)", Toast.LENGTH_LONG).show()
        } else {
            Toast.makeText(context, "Открой Roblox — макрос начнёт, когда игра будет на экране", Toast.LENGTH_LONG).show()
        }
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { ScreenHeader("BEE NEXUS MACRO", "Макрос для фарма: нажимает за тебя, когда на экране Roblox", onBack = onBack) }

        // ---------- служба ----------
        item {
            GlassCard(accent = if (rt.serviceConnected) NexusColors.Success else NexusColors.Warning) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Служба «Спец. возможностей»", color = NexusColors.TextPrimary, modifier = Modifier.weight(1f))
                    Pill(if (rt.serviceConnected) "ВКЛЮЧЕНА" else "ВЫКЛЮЧЕНА", if (rt.serviceConnected) NexusColors.Success else NexusColors.Warning)
                }
                if (!rt.serviceConnected) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "1) Нажми «Разрешить ограниченные настройки»: откроется страница приложения → ⋮ справа сверху → «Разрешить ограниченные настройки» " +
                            "(на Android 13+ без этого пункт будет серым). 2) Нажми «Открыть Спец. возможности» → «Установленные приложения» → BEE NEXUS MACRO → включить.",
                        style = MaterialTheme.typography.bodySmall, color = NexusColors.TextSecondary
                    )
                    Spacer(Modifier.height(8.dp))
                    NexusButton("Разрешить ограниченные настройки", {
                        context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }, Modifier.fillMaxWidth(), style = ButtonStyle.Secondary)
                    Spacer(Modifier.height(6.dp))
                    NexusButton("Открыть Спец. возможности", {
                        context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }, Modifier.fillMaxWidth(), icon = Icons.Rounded.Accessibility)
                }
            }
        }

        // ---------- запуск ----------
        item {
            GlassCard(accent = if (rt.running) NexusColors.Gold else NexusColors.Violet) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(rt.phase.title, style = MaterialTheme.typography.titleLarge, color = if (rt.running) NexusColors.Gold else NexusColors.TextPrimary)
                        Text(
                            "Поле: ${GameCatalog.field(rt.fieldId)?.name ?: "—"} · циклов: ${rt.cycles}" +
                                (rt.startedAt?.takeIf { rt.running }?.let { " · ${Format.duration(now - it)}" } ?: ""),
                            style = MaterialTheme.typography.bodySmall, color = NexusColors.TextSecondary
                        )
                    }
                    rt.fill?.let { Pill("Рюкзак ${(it * 100).roundToInt()}%", NexusColors.Blue) }
                }
                rt.fill?.let { NexusProgress(it.toFloat(), color = if (it >= cfg.convertAt) NexusColors.Danger else NexusColors.Blue, height = 5.dp) }
                Spacer(Modifier.height(8.dp))
                if (cfg.missingPoints.isNotEmpty()) {
                    Text("Сначала откалибруй: ${cfg.missingPoints.joinToString { it.title }}", style = MaterialTheme.typography.bodySmall, color = NexusColors.Warning)
                    Spacer(Modifier.height(6.dp))
                }
                if (!rt.running) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NexusButton("▶ Я на поле", { start(MacroRequest.Run(startAtHive = false)) }, Modifier.weight(1f),
                            enabled = cfg.missingPoints.isEmpty(), icon = Icons.Rounded.PlayArrow)
                        NexusButton("▶ Я у улья", { start(MacroRequest.Run(startAtHive = true)) }, Modifier.weight(1f),
                            style = ButtonStyle.Secondary, enabled = cfg.missingPoints.isEmpty() && cfg.mode == MacroMode.FULL)
                    }
                } else {
                    NexusButton("■ СТОП", { MacroRuntime.stop() }, Modifier.fillMaxWidth(), style = ButtonStyle.Danger, icon = Icons.Rounded.Stop)
                }
                Spacer(Modifier.height(6.dp))
                Text("Стоп также кнопкой громкости вниз или на плавающей панели. Пока на экране не Roblox, макрос ничего не нажимает.",
                    style = MaterialTheme.typography.bodySmall, color = NexusColors.TextMuted)
            }
        }

        // ---------- режим ----------
        item {
            GlassCard {
                SectionHeader("Режим")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MacroMode.entries.forEach { m -> NexusChip(m.title, cfg.mode == m, { vm.update { c -> c.copy(mode = m) } }, accent = NexusColors.Gold) }
                }
                Text(
                    if (cfg.mode == MacroMode.FULL) "Сбор → рюкзак полон → к улью по маршруту → Make Honey → обратно на поле."
                    else "Только ходит по узору и машет инструментом, к улью не уходит.",
                    style = MaterialTheme.typography.bodySmall, color = NexusColors.TextSecondary
                )
                Spacer(Modifier.height(8.dp))
                SectionHeader("Узор сбора")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    GatherPattern.entries.forEach { p -> NexusChip(p.title, cfg.pattern == p, { vm.update { c -> c.copy(pattern = p) } }) }
                }
                SliderRow("Размер узора: ×${"%.1f".format(cfg.size)}", cfg.size, 0.4f..2.5f) { v -> vm.update { c -> c.copy(size = v) } }
                SliderRow("Спринклеры по прибытии: ${cfg.sprinklers}", cfg.sprinklers.toFloat(), 0f..4f) { v -> vm.update { c -> c.copy(sprinklers = v.roundToInt()) } }
                SliderRow("Взмахи: каждые ${cfg.tapIntervalMs} мс", cfg.tapIntervalMs.toFloat(), 150f..800f) { v -> vm.update { c -> c.copy(tapIntervalMs = v.toLong()) } }
                if (cfg.mode == MacroMode.FULL) {
                    SliderRow("Конвертировать при ${(cfg.convertAt * 100).roundToInt()}% рюкзака", cfg.convertAt.toFloat(), 0.6f..1f) { v -> vm.update { c -> c.copy(convertAt = v.toDouble()) } }
                    SliderRow("Не дольше ${cfg.maxGatherMinutes} мин сбора за круг", cfg.maxGatherMinutes.toFloat(), 2f..60f) { v -> vm.update { c -> c.copy(maxGatherMinutes = v.roundToInt()) } }
                }
                if (android.os.Build.VERSION.SDK_INT < 30) {
                    Text("На Android 10 снимок экрана недоступен службе: конвертация только по таймеру.", style = MaterialTheme.typography.bodySmall, color = NexusColors.Warning)
                }
            }
        }

        // ---------- калибровка ----------
        item {
            GlassCard {
                SectionHeader("Калибровка", "${cfg.points.size}/${CalPoint.entries.size} точек")
                CalPoint.entries.forEach { p ->
                    InfoRow(p.title + if (!p.required) " (необяз.)" else "", if (p in cfg.points) "✓" else "—", if (p in cfg.points) NexusColors.Success else NexusColors.TextMuted)
                }
                Spacer(Modifier.height(8.dp))
                NexusButton("Калибровать по скриншоту", { calibrating = true }, Modifier.fillMaxWidth(), icon = Icons.Rounded.CenterFocusStrong)
            }
        }

        // ---------- поле и маршруты ----------
        item {
            GlassCard {
                SectionHeader("Поле", "куда идти фармить")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    NexusChip("Adaptive AI", cfg.fixedField == null, { vm.update { c -> c.copy(fixedField = null) } }, accent = NexusColors.Gold)
                    NexusChip("Своё поле", cfg.fixedField != null, { vm.update { c -> c.copy(fixedField = routeField ?: c.routes.keys.firstOrNull() ?: "pine_tree") } })
                }
                Text(
                    if (cfg.fixedField == null) "Лучшее поле по Adaptive Smart Farm (сейчас советует: ${s.topField?.field?.name ?: "—"}). Маршруты встроены для всех 17 полей."
                    else "Всегда: ${GameCatalog.field(cfg.fixedField)?.name}",
                    style = MaterialTheme.typography.bodySmall, color = NexusColors.TextSecondary
                )
                Spacer(Modifier.height(8.dp))
                SectionHeader("Маршруты", "встроены для 17 полей · своих: ${cfg.routes.size}")
                FieldChips(routeField, { routeField = it }, allowNone = false)
                val f = routeField
                if (f != null) {
                    Spacer(Modifier.height(6.dp))
                    Text("Сейчас: ${cfg.routeSource(f)}. Оставь поля пустыми — будет встроенный маршрут.",
                        style = MaterialTheme.typography.bodySmall, color = NexusColors.TextSecondary)
                    NexusTextField(toText, { toText = it }, "Свой путь: улей → ${GameCatalog.field(f)?.name}", singleLine = false)
                    val parsed = RouteParser.parse(toText, cfg.speed, cfg.hiveSlot)
                    Text(
                        if (toText.isBlank()) "Например: RAMP, CANNON, E+L:1.2, J2+L:1 — направление:секунды или @плитки, J/J2 — прыжок/парашют, E — кнопка действия, W — ждать"
                        else "${parsed.moves.size} шаг(ов), ${"%.1f".format(RouteParser.totalMs(parsed.moves) / 1000.0)} с" +
                            if (parsed.errors.isNotEmpty()) " · не понял: ${parsed.errors.joinToString()}" else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (parsed.errors.isEmpty()) NexusColors.TextMuted else NexusColors.Warning
                    )
                    NexusTextField(backText, { backText = it }, "Поле → улей (пусто = обратный путь; с пушкой — обязательно)", singleLine = false)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NexusButton("Сохранить", {
                            vm.update { c ->
                                c.copy(
                                    routes = if (toText.isBlank()) c.routes - f else c.routes + (f to toText.trim()),
                                    returnRoutes = if (backText.isBlank()) c.returnRoutes - f else c.returnRoutes + (f to backText.trim())
                                )
                            }
                            Toast.makeText(context, "Маршрут сохранён", Toast.LENGTH_SHORT).show()
                        }, Modifier.weight(1f), icon = Icons.Rounded.Save)
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NexusButton("Тест туда", { start(MacroRequest.TestRoute(f, back = false)) }, Modifier.weight(1f),
                            style = ButtonStyle.Secondary, enabled = !rt.running && cfg.hasRoute(f))
                        NexusButton("Тест обратно", { start(MacroRequest.TestRoute(f, back = true)) }, Modifier.weight(1f),
                            style = ButtonStyle.Secondary, enabled = !rt.running && cfg.hasRoute(f))
                    }
                    Text("Встань у своего улья (камера смотрит на улей) или на поле для «обратно», нажми тест и открой Roblox. Если персонаж не доходит — поправь скорость или номер улья на панели.",
                        style = MaterialTheme.typography.bodySmall, color = NexusColors.TextMuted)
                }
            }
        }

        // ---------- журнал ----------
        item {
            GlassCard {
                SectionHeader("Журнал действий")
                if (rt.log.isEmpty()) Text("Пока пусто.", color = NexusColors.TextMuted)
                rt.log.take(40).forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = NexusColors.TextSecondary) }
            }
        }
        item { Spacer(Modifier.height(8.dp)) }
    }

    if (calibrating) CalibrationDialog(cfg.points, onDismiss = { calibrating = false }) { vm.savePoints(it); calibrating = false }
}

@Composable
private fun SliderRow(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    // Плавное перетаскивание локально, сохранение — когда палец отпущен.
    var local by remember(value) { mutableStateOf(value.coerceIn(range.start, range.endInclusive)) }
    Spacer(Modifier.height(6.dp))
    Text(label, style = MaterialTheme.typography.bodySmall, color = NexusColors.TextSecondary)
    Slider(
        local, { local = it }, valueRange = range, onValueChangeFinished = { onChange(local) },
        colors = SliderDefaults.colors(thumbColor = NexusColors.Gold, activeTrackColor = NexusColors.Violet, inactiveTrackColor = NexusColors.GlassStrong)
    )
}
