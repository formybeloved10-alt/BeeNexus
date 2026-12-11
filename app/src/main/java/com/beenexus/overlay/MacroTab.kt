package com.beenexus.overlay

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beenexus.data.catalog.GameCatalog
import com.beenexus.design.NexusColors
import com.beenexus.design.NexusProgress
import com.beenexus.features.macro.MacroRequest
import com.beenexus.features.macro.MacroRuntime
import com.beenexus.features.macro.domain.MacroConfig
import com.beenexus.features.macro.domain.GatherPattern
import com.beenexus.features.macro.domain.MacroMode
import com.beenexus.features.macro.domain.RouteParser

/** Вкладка «Макрос» на плавающей панели: всё управление макросом без захода в приложение. */
@Composable
fun MacroTab(actions: OverlayActions, say: (String) -> Unit, onHide: () -> Unit, onCalibrate: () -> Unit) {
    val rt by MacroRuntime.state.collectAsStateWithLifecycle()
    val cfg by actions.macroConfig.collectAsStateWithLifecycle(MacroConfig())

    Column(Modifier.heightIn(max = 250.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        // Статус
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(if (rt.running) NexusColors.Success else if (rt.serviceConnected) NexusColors.Gold else NexusColors.Danger))
            Text(
                "  " + when {
                    !rt.serviceConnected -> "Служба выключена"
                    rt.running -> rt.phase.title
                    else -> "Готов"
                } + (if (rt.running) " · циклов ${rt.cycles}" else ""),
                style = MaterialTheme.typography.labelMedium, color = NexusColors.TextPrimary, modifier = Modifier.weight(1f), maxLines = 1
            )
            rt.fill?.let { Text("${(it * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, color = NexusColors.Blue) }
        }
        rt.fill?.let { NexusProgress(it.toFloat(), color = if (it >= cfg.convertAt) NexusColors.Danger else NexusColors.Blue, height = 4.dp) }

        // Старт / стоп
        val missing = cfg.missingPoints
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            QuickChipPublic(if (rt.running) "■ СТОП" else "▶ СТАРТ", if (rt.running) NexusColors.Danger else NexusColors.Success, Modifier.weight(1f)) {
                when {
                    rt.running -> { MacroRuntime.stop(); say("Макрос остановлен") }
                    !rt.serviceConnected -> say("Открой приложение и включи службу макроса")
                    missing.isNotEmpty() -> say("Сначала калибровка: ${missing.joinToString { it.title }}")
                    MacroRuntime.start(MacroRequest.Run(startAtHive = false)) -> { say("Старт! Стоп — громкость вниз"); onHide() }
                    else -> say("Не удалось запустить")
                }
            }
            QuickChipPublic("🎯 Калибровка", NexusColors.Gold, Modifier.weight(1f)) { onCalibrate() }
        }
        QuickChipPublic("🦘 Тест прыжка (через 2 с)", NexusColors.Glass, Modifier.fillMaxWidth()) {
            when {
                rt.running -> say("Сначала останови макрос")
                MacroRuntime.start(MacroRequest.TestJump) -> { say("Смотри на персонажа: через 2 с прыжок"); onHide() }
                else -> say("Включи службу макроса")
            }
        }
        if (missing.isNotEmpty()) {
            Text("Нужно откалибровать: ${missing.joinToString { it.title }}", style = MaterialTheme.typography.labelSmall, color = NexusColors.Warning)
        }

        // Режим
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            MacroMode.entries.forEach { m ->
                QuickChipPublic(m.title, if (cfg.mode == m) NexusColors.Violet else NexusColors.Glass, Modifier.weight(1f)) {
                    actions.updateMacro { it.copy(mode = m) }
                }
            }
        }

        // Поле: Авто (Adaptive AI) или любое из 17 полей (встроенные маршруты)
        val options = listOf<String?>(null) + GameCatalog.fields.filter { cfg.hasRoute(it.id) }.map { it.id }
        val idx = options.indexOf(cfg.fixedField).coerceAtLeast(0)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Arrow("◀") { actions.updateMacro { it.copy(fixedField = options[(idx - 1 + options.size) % options.size]) } }
            Text(
                cfg.fixedField?.let { GameCatalog.field(it)?.name?.removeSuffix(" Field") } ?: "Поле: Авто (AI)",
                style = MaterialTheme.typography.labelMedium, color = NexusColors.TextPrimary, modifier = Modifier.weight(1f).padding(horizontal = 6.dp),
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Arrow("▶") { actions.updateMacro { it.copy(fixedField = options[(idx + 1) % options.size]) } }
        }
        if (cfg.mode == MacroMode.FULL) {
            // Путь: пушка или пешком
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                QuickChipPublic("🚀 Пушка", if (cfg.useCannon) NexusColors.Violet else NexusColors.Glass, Modifier.weight(1f)) {
                    actions.updateMacro { it.copy(useCannon = true) }
                }
                QuickChipPublic("🚶 Пешком", if (!cfg.useCannon) NexusColors.Violet else NexusColors.Glass, Modifier.weight(1f)) {
                    actions.updateMacro { it.copy(useCannon = false) }
                }
            }
            Stepper("Улей №", cfg.hiveSlot.toString(),
                minus = { actions.updateMacro { it.copy(hiveSlot = (it.hiveSlot - 1).coerceAtLeast(1)) } },
                plus = { actions.updateMacro { it.copy(hiveSlot = (it.hiveSlot + 1).coerceAtMost(6)) } })
            Stepper("Скорость", cfg.speed.toInt().toString(),
                minus = { actions.updateMacro { it.copy(speed = (it.speed - 1).coerceAtLeast(RouteParser.MIN_SPEED)) } },
                plus = { actions.updateMacro { it.copy(speed = (it.speed + 1).coerceAtMost(RouteParser.MAX_SPEED)) } })
            Text("В Roblox: ≡ → Настройки → «Режим камеры» = Классический (Classic), Shift Lock выключен — иначе камера уезжает и персонаж ходит кругами.",
                style = MaterialTheme.typography.labelSmall, color = NexusColors.Warning)
            Text("Перед СТАРТОМ: встань у своего улья, камера смотрит на улей. Улей №1 — ближний к пушке; номер уточнится сам.",
                style = MaterialTheme.typography.labelSmall, color = NexusColors.TextMuted)
        }

        // Как обходить поле во время сбора
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Узор", style = MaterialTheme.typography.labelMedium, color = NexusColors.TextSecondary, modifier = Modifier.weight(1f))
            val pats = GatherPattern.entries
            Arrow("◀") { actions.updateMacro { it.copy(pattern = pats[(pats.indexOf(it.pattern) - 1 + pats.size) % pats.size]) } }
            Text(" ${cfg.pattern.title} ", style = MaterialTheme.typography.titleSmall, color = NexusColors.Gold)
            Arrow("▶") { actions.updateMacro { it.copy(pattern = pats[(pats.indexOf(it.pattern) + 1) % pats.size]) } }
        }
        Stepper("Размер узора", "×" + "%.2f".format(cfg.size),
            minus = { actions.updateMacro { it.copy(size = (it.size - 0.25f).coerceAtLeast(0.5f)) } },
            plus = { actions.updateMacro { it.copy(size = (it.size + 0.25f).coerceAtMost(2.5f)) } })

        // Спринклеры
        Stepper("Спринклеры", cfg.sprinklers.toString(),
            minus = { actions.updateMacro { it.copy(sprinklers = (it.sprinklers - 1).coerceAtLeast(0)) } },
            plus = { actions.updateMacro { it.copy(sprinklers = (it.sprinklers + 1).coerceAtMost(4)) } })

        // Последние строки журнала
        rt.log.take(2).forEach { Text(it, style = MaterialTheme.typography.labelSmall, color = NexusColors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis) }
    }
}

@Composable
private fun Stepper(label: String, value: String, minus: () -> Unit, plus: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = NexusColors.TextSecondary, modifier = Modifier.weight(1f))
        Arrow("−", minus)
        Text(" $value ", style = MaterialTheme.typography.titleSmall, color = NexusColors.Gold)
        Arrow("+", plus)
    }
}

@Composable
private fun Arrow(text: String, onClick: () -> Unit) {
    Box(
        Modifier.size(28.dp).clip(CircleShape).background(NexusColors.Glass).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Text(text, style = MaterialTheme.typography.labelMedium, color = NexusColors.TextPrimary) }
}

@Composable
fun QuickChipPublic(text: String, color: androidx.compose.ui.graphics.Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.clip(RoundedCornerShape(10.dp)).background(color.copy(alpha = 0.22f)).clickable(onClick = onClick).padding(vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) { Text(text, style = MaterialTheme.typography.labelMedium, color = NexusColors.TextPrimary, maxLines = 1) }
}
