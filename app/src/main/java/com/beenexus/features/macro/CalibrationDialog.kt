package com.beenexus.features.macro

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.beenexus.design.ButtonStyle
import com.beenexus.design.NexusButton
import com.beenexus.design.NexusChip
import com.beenexus.design.NexusColors
import com.beenexus.features.macro.domain.CalPoint
import com.beenexus.features.macro.domain.NPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Калибровка по скриншоту: выбираешь точку (джойстик, зона взмахов, Make Honey…) и тапаешь по своему скрину.
 * Координаты сохраняются в долях экрана, поэтому подходят для этого же телефона в горизонтальной ориентации.
 */
@Composable
fun CalibrationDialog(initial: Map<CalPoint, NPoint>, onDismiss: () -> Unit, onSave: (Map<CalPoint, NPoint>) -> Unit) {
    val context = LocalContext.current
    var uri by remember { mutableStateOf<Uri?>(null) }
    var image by remember { mutableStateOf<ImageBitmap?>(null) }
    var points by remember { mutableStateOf(initial) }
    var current by remember { mutableStateOf(CalPoint.entries.firstOrNull { it !in initial } ?: CalPoint.JOYSTICK) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { if (it != null) uri = it }

    LaunchedEffect(uri) {
        val u = uri ?: return@LaunchedEffect
        image = withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.openInputStream(u)?.use { s ->
                    BitmapFactory.decodeStream(s, null, BitmapFactory.Options().apply { inSampleSize = 2 })
                }?.asImageBitmap()
            }.getOrNull()
        }
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.fillMaxSize().background(NexusColors.Graphite).verticalScroll(rememberScrollState()).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Калибровка по скриншоту", style = MaterialTheme.typography.headlineSmall, color = NexusColors.TextPrimary)
            Text(
                "1) Сделай скриншот в Roblox (для Make Honey — стоя у улья, когда кнопка видна). " +
                    "2) Загрузи его. 3) Выбери точку и тапни по скрину. Для разных точек можно загружать разные скрины.",
                style = MaterialTheme.typography.bodySmall, color = NexusColors.TextSecondary
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                CalPoint.entries.forEach { p ->
                    NexusChip((if (p in points) "✓ " else "") + p.title, current == p, { current = p },
                        accent = if (p in points) NexusColors.Success else NexusColors.Gold)
                }
            }
            Text(current.hint, style = MaterialTheme.typography.bodySmall, color = NexusColors.Gold)
            NexusButton(if (image == null) "Загрузить скриншот" else "Другой скриншот", {
                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }, Modifier.fillMaxWidth(), style = ButtonStyle.Secondary, icon = Icons.Rounded.Image)

            val img = image
            if (img != null) {
                Box(
                    Modifier.fillMaxWidth().aspectRatio(img.width.toFloat() / img.height.toFloat())
                        .pointerInput(current) {
                            detectTapGestures { o ->
                                val nx = (o.x / size.width).coerceIn(0f, 1f)
                                val ny = (o.y / size.height).coerceIn(0f, 1f)
                                points = points + (current to NPoint(nx, ny))
                                CalPoint.entries.firstOrNull { it !in points }?.let { current = it }
                            }
                        }
                ) {
                    Image(img, null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
                    Canvas(Modifier.fillMaxSize()) {
                        points.forEach { (p, n) ->
                            val c = Offset(n.x * size.width, n.y * size.height)
                            val color = if (p == current) NexusColors.Gold else NexusColors.Success
                            drawCircle(color, radius = 18f, center = c, style = Stroke(width = 4f))
                            drawCircle(color, radius = 4f, center = c)
                        }
                    }
                }
                Text("Скриншот должен быть сделан на этом же телефоне в горизонтальной ориентации, как в игре.",
                    style = MaterialTheme.typography.bodySmall, color = NexusColors.TextMuted)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NexusButton("Отмена", onDismiss, Modifier.weight(1f), style = ButtonStyle.Secondary)
                NexusButton("Сохранить", { onSave(points) }, Modifier.weight(1f), icon = Icons.Rounded.Save)
            }
        }
    }
}
