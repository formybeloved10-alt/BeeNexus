package com.beenexus.overlay

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.beenexus.design.NexusColors
import com.beenexus.features.macro.domain.CalPoint
import com.beenexus.features.macro.domain.NPoint

/**
 * Калибровка прямо в игре: полупрозрачный слой поверх Roblox просит нажать на нужное место
 * (джойстик, зону взмахов, кнопку действия, слот спринклера) и запоминает координаты.
 */
@Composable
fun CalibrationLayer(
    initial: Map<CalPoint, NPoint>,
    order: List<CalPoint>,
    onDone: (Map<CalPoint, NPoint>) -> Unit,
    onCancel: () -> Unit,
    /** Перевод касания в доли всего экрана (окно калибровки может быть меньше экрана). */
    toNorm: (Offset, IntSize) -> NPoint = { o, sz -> NPoint((o.x / sz.width).coerceIn(0f, 1f), (o.y / sz.height).coerceIn(0f, 1f)) },
    fromNorm: (NPoint, IntSize) -> Offset = { n, sz -> Offset(n.x * sz.width, n.y * sz.height) }
) {
    var points by remember { mutableStateOf(initial) }
    var index by remember { mutableStateOf(0) }
    val current = order.getOrNull(index)

    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f))
            .pointerInput(index) {
                detectTapGestures { o ->
                    val cp = order.getOrNull(index) ?: return@detectTapGestures
                    points = points + (cp to toNorm(o, size))
                    if (index + 1 >= order.size) onDone(points) else index += 1
                }
            }
    ) {
        Canvas(Modifier.fillMaxSize()) {
            points.forEach { (p, n) ->
                val c = fromNorm(n, IntSize(size.width.toInt(), size.height.toInt()))
                drawCircle(if (p == current) NexusColors.Gold else NexusColors.Success, 22f, c, style = Stroke(5f))
                drawCircle(NexusColors.Success, 5f, c)
            }
        }
        if (current != null) {
            Column(
                // Карточка по центру: сверху посередине — кнопка Make Honey / пушки, снизу — джойстик и хотбар.
                Modifier.align(Alignment.Center).widthIn(max = 360.dp)
                    .clip(RoundedCornerShape(16.dp)).background(NexusColors.Graphite2.copy(alpha = 0.95f))
                    .pointerInput(Unit) { detectTapGestures { } }   // тап по карточке — не калибровка
                    .padding(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("Калибровка ${index + 1}/${order.size}", style = MaterialTheme.typography.labelSmall, color = NexusColors.VioletSoft)
                Text("Нажми: ${current.title}", style = MaterialTheme.typography.titleMedium, color = NexusColors.Gold)
                Text(current.hint, style = MaterialTheme.typography.bodySmall, color = NexusColors.TextSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SmallButton(if (current.required) "Позже" else "Пропустить", NexusColors.TextSecondary) {
                        if (index + 1 >= order.size) onDone(points) else index += 1
                    }
                    SmallButton("Готово", NexusColors.Success) { onDone(points) }
                    SmallButton("Отмена", NexusColors.Danger) { onCancel() }
                }
            }
        }
    }
}

@Composable
private fun SmallButton(text: String, color: Color, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(10.dp)).background(color.copy(alpha = 0.2f))
            .pointerInput(Unit) { detectTapGestures { onClick() } }
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) { Text(text, style = MaterialTheme.typography.labelMedium, color = NexusColors.TextPrimary) }
}
