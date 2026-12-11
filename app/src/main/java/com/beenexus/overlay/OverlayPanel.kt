package com.beenexus.overlay

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.beenexus.R
import com.beenexus.core.common.Format
import com.beenexus.core.models.ModuleId
import com.beenexus.data.NexusSnapshot
import com.beenexus.data.catalog.GameCatalog
import com.beenexus.design.NexusColors
import com.beenexus.design.NexusProgress
import com.beenexus.design.accent
import com.beenexus.design.icon
import com.beenexus.features.modules.moduleStatus
import com.beenexus.features.shared.rememberNow
import com.beenexus.features.smartfarm.honeyRange
import com.beenexus.features.smartfarm.qualityColor
import kotlinx.coroutines.flow.StateFlow

@Composable
fun OverlayPanel(
    state: StateFlow<NexusSnapshot>,
    initiallyExpanded: Boolean,
    onDrag: (Float, Float) -> Unit,
    onDragEnd: () -> Unit,
    onExpandedChange: (Boolean) -> Unit,
    onOpenApp: () -> Unit,
    onClose: () -> Unit
) {
    val s by state.collectAsStateWithLifecycle()
    var expanded by remember { mutableStateOf(initiallyExpanded) }
    val setExpanded: (Boolean) -> Unit = { expanded = it; onExpandedChange(it) }
    val drag = Modifier.pointerInput(Unit) {
        detectDragGestures(onDragEnd = onDragEnd, onDragCancel = onDragEnd) { change, amount ->
            change.consume()
            onDrag(amount.x, amount.y)
        }
    }

    AnimatedContent(
        targetState = expanded,
        transitionSpec = { (fadeIn(tween(180)) + scaleIn(initialScale = 0.85f)) togetherWith (fadeOut(tween(120)) + scaleOut(targetScale = 0.85f)) },
        label = "overlay",
        modifier = Modifier.alpha(s.settings.overlayOpacity)
    ) { isExpanded ->
        if (!isExpanded) {
            Bubble(s, drag) { setExpanded(true) }
        } else {
            ExpandedPanel(s, drag, onCollapse = { setExpanded(false) }, onOpenApp = onOpenApp, onClose = onClose)
        }
    }
}

@Composable
private fun Bubble(s: NexusSnapshot, drag: Modifier, onClick: () -> Unit) {
    val top = s.priorities.firstOrNull()
    Box(contentAlignment = Alignment.TopEnd) {
        Box(
            Modifier
                .padding(4.dp)
                .size(56.dp)
                .then(drag)
                .clip(CircleShape)
                .background(Brush.linearGradient(listOf(NexusColors.Violet, NexusColors.Blue)))
                .border(2.dp, NexusColors.Gold.copy(alpha = 0.7f), CircleShape)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Icon(painterResource(R.drawable.ic_overlay), contentDescription = "Развернуть BEE NEXUS", tint = NexusColors.Gold, modifier = Modifier.size(26.dp))
        }
        if (top != null && top.score >= 80) {
            Box(Modifier.size(18.dp).clip(CircleShape).background(NexusColors.Danger), contentAlignment = Alignment.Center) {
                Text("!", style = MaterialTheme.typography.labelSmall, color = NexusColors.TextPrimary)
            }
        }
    }
}

@Composable
private fun ExpandedPanel(s: NexusSnapshot, drag: Modifier, onCollapse: () -> Unit, onOpenApp: () -> Unit, onClose: () -> Unit) {
    val now = rememberNow()
    val shape = RoundedCornerShape(22.dp)
    Column(
        Modifier
            .width(280.dp)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(NexusColors.Graphite2, NexusColors.DeepPurple)))
            .border(1.dp, NexusColors.GlassBorder, shape)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(drag.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.DragIndicator, "Перетащить", tint = NexusColors.TextMuted, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("BEE NEXUS", style = MaterialTheme.typography.titleSmall, color = NexusColors.TextPrimary)
            }
            PanelButton(Icons.Rounded.Remove, "Свернуть", onCollapse)
            PanelButton(Icons.AutoMirrored.Rounded.OpenInNew, "Открыть приложение", onOpenApp)
            PanelButton(Icons.Rounded.PowerSettingsNew, "Выключить панель", onClose, NexusColors.Danger)
        }

        val top = s.priorities.firstOrNull()
        Column(Modifier.clip(RoundedCornerShape(14.dp)).background(NexusColors.Violet.copy(alpha = 0.18f)).padding(10.dp)) {
            Text("ПРИОРИТЕТ", style = MaterialTheme.typography.labelSmall, color = NexusColors.VioletSoft)
            Text(top?.title ?: "Нет задач", style = MaterialTheme.typography.titleSmall, color = NexusColors.TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (top != null) Text(top.reason, style = MaterialTheme.typography.bodySmall, color = NexusColors.TextSecondary, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }

        val spec = s.profile.specialization
        Row {
            Text("Улей: ", style = MaterialTheme.typography.bodySmall, color = NexusColors.TextSecondary)
            Text(spec?.title ?: "—", style = MaterialTheme.typography.bodySmall, color = NexusColors.pollen(spec?.color))
            Spacer(Modifier.weight(1f))
            Text("Поле: ", style = MaterialTheme.typography.bodySmall, color = NexusColors.TextSecondary)
            Text(s.topField?.field?.name?.removeSuffix(" Field") ?: "—", style = MaterialTheme.typography.bodySmall, color = NexusColors.Gold, maxLines = 1)
        }

        val forecast = s.bestForecast
        val honey = forecast?.honey
        if (forecast != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (honey != null) "Прогноз: ${honeyRange(honey)}" else "Прогноз: нужны замеры",
                    style = MaterialTheme.typography.bodySmall, color = NexusColors.TextSecondary, modifier = Modifier.weight(1f), maxLines = 1
                )
                Text(honey?.quality?.short ?: "ИНДЕКС", style = MaterialTheme.typography.labelSmall, color = qualityColor(honey?.quality))
            }
        }
        s.adaptiveChange?.takeIf { s.now - it.at < 10 * 60_000L }?.let {
            Text("↻ ${it.reason}", style = MaterialTheme.typography.labelSmall, color = NexusColors.BlueSoft, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }

        val fill = s.profile.bagFill
        if (ModuleId.AUTO_CONVERT in s.settings.enabledModules && fill != null) {
            Row {
                Text("Рюкзак", style = MaterialTheme.typography.bodySmall, color = NexusColors.TextSecondary, modifier = Modifier.weight(1f))
                Text(Format.percent(fill), style = MaterialTheme.typography.bodySmall, color = NexusColors.TextPrimary)
            }
            NexusProgress(fill.toFloat(), color = if (fill >= s.settings.convertThreshold) NexusColors.Danger else NexusColors.Blue, height = 5.dp)
        }

        if (ModuleId.AUTO_ITEMS in s.settings.enabledModules) {
            s.activeBoosts.take(3).forEach { b ->
                Row {
                    Text(GameCatalog.item(b.itemId)?.name ?: b.itemId, style = MaterialTheme.typography.bodySmall, color = NexusColors.TextSecondary, modifier = Modifier.weight(1f), maxLines = 1)
                    Text(Format.duration(b.remainingMs(now)), style = MaterialTheme.typography.bodySmall, color = NexusColors.Gold)
                }
            }
        }

        s.openSession?.let { session ->
            Row {
                Text("Сессия", style = MaterialTheme.typography.bodySmall, color = NexusColors.TextSecondary, modifier = Modifier.weight(1f))
                Text(Format.duration(session.durationMs(now)), style = MaterialTheme.typography.bodySmall, color = NexusColors.TextPrimary)
            }
        }

        val modules = ModuleId.entries.filter { it in s.settings.enabledModules }
        if (modules.isNotEmpty()) {
            Spacer(Modifier.height(2.dp))
            Text("МОДУЛИ", style = MaterialTheme.typography.labelSmall, color = NexusColors.TextMuted)
            modules.take(6).forEach { id ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(id.icon(), null, tint = id.accent(), modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(id.title, style = MaterialTheme.typography.labelSmall, color = NexusColors.TextSecondary, modifier = Modifier.weight(1f), maxLines = 1)
                    Text(moduleStatus(id, s), style = MaterialTheme.typography.labelSmall, color = NexusColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun PanelButton(icon: ImageVector, description: String, onClick: () -> Unit, tint: androidx.compose.ui.graphics.Color = NexusColors.TextSecondary) {
    Box(
        Modifier.size(30.dp).clip(CircleShape).background(NexusColors.Glass).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Icon(icon, description, tint = tint, modifier = Modifier.size(16.dp)) }
}
