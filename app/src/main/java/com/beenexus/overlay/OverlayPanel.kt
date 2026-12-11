package com.beenexus.overlay

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.ui.draw.scale
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import com.beenexus.design.LocalReduceMotion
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.RowScope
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
import androidx.compose.runtime.LaunchedEffect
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
import com.beenexus.features.macro.MacroRequest
import com.beenexus.features.macro.MacroRuntime
import com.beenexus.features.modules.moduleStatus
import com.beenexus.features.shared.rememberNow
import com.beenexus.features.smartfarm.honeyRange
import com.beenexus.features.smartfarm.qualityColor
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow

/** Режимы плавающей панели. */
enum class PanelMode { BUBBLE, EXPANDED, HIDDEN }

@Composable
fun OverlayPanel(
    state: StateFlow<NexusSnapshot>,
    mode: StateFlow<PanelMode>,
    onModeChange: (PanelMode) -> Unit,
    onDrag: (Float, Float) -> Unit,
    onDragEnd: () -> Unit,
    onSize: (Int, Int) -> Unit,
    onOpenApp: () -> Unit,
    onClose: () -> Unit,
    actions: OverlayActions,
    onCalibrate: () -> Unit = {}
) {
    val s by state.collectAsStateWithLifecycle()
    val current by mode.collectAsStateWithLifecycle()
    var size by remember { mutableStateOf(IntSize.Zero) }
    // Сообщаем сервису итоговый размер после анимации — он плавно подвинет окно в пределы экрана.
    LaunchedEffect(size, current) {
        if (size != IntSize.Zero) { delay(140); onSize(size.width, size.height) }
    }
    val drag = Modifier.pointerInput(Unit) {
        detectDragGestures(onDragEnd = onDragEnd, onDragCancel = onDragEnd) { change, amount ->
            change.consume()
            onDrag(amount.x, amount.y)
        }
    }

    AnimatedContent(
        targetState = current,
        transitionSpec = {
            (fadeIn(tween(220)) + scaleIn(initialScale = 0.7f, animationSpec = spring(dampingRatio = 0.72f, stiffness = 420f)))
                .togetherWith(fadeOut(tween(140)) + scaleOut(targetScale = 0.8f, animationSpec = tween(140)))
                .using(SizeTransform(clip = false) { _, _ -> spring(dampingRatio = 0.85f, stiffness = 380f) })
        },
        label = "overlay",
        modifier = Modifier.alpha(s.settings.overlayOpacity).onSizeChanged { size = it }
    ) { m ->
        when (m) {
            PanelMode.BUBBLE -> Bubble(s, drag) { onModeChange(PanelMode.EXPANDED) }
            PanelMode.EXPANDED -> ExpandedPanel(
                s, drag,
                onCollapse = { onModeChange(PanelMode.BUBBLE) },
                onHide = { onModeChange(PanelMode.HIDDEN) },
                onOpenApp = onOpenApp, onClose = onClose, actions = actions, onCalibrate = onCalibrate
            )
            PanelMode.HIDDEN -> HiddenTab(drag) { onModeChange(PanelMode.BUBBLE) }
        }
    }
}

/** Спрятанная панель: тонкий полупрозрачный язычок у края экрана. Нажми — панель вернётся. */
@Composable
private fun HiddenTab(drag: Modifier, onShow: () -> Unit) {
    Box(
        Modifier
            .padding(vertical = 4.dp)
            .size(width = 14.dp, height = 64.dp)
            .then(drag)
            .clip(RoundedCornerShape(7.dp))
            .background(Brush.verticalGradient(listOf(NexusColors.Violet.copy(alpha = 0.75f), NexusColors.Blue.copy(alpha = 0.75f))))
            .clickable(onClick = onShow),
        contentAlignment = Alignment.Center
    ) {
        Box(Modifier.size(width = 3.dp, height = 22.dp).clip(CircleShape).background(NexusColors.Gold.copy(alpha = 0.9f)))
    }
}

@Composable
private fun Bubble(s: NexusSnapshot, drag: Modifier, onClick: () -> Unit) {
    val top = s.priorities.firstOrNull()
    val urgent = top != null && top.score >= 80
    val reduce = LocalReduceMotion.current
    val pulse = rememberInfiniteTransition(label = "pulse")
    val scale by pulse.animateFloat(
        initialValue = 1f,
        targetValue = if (urgent && !reduce) 1.08f else 1f,
        animationSpec = infiniteRepeatable(tween(900, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "pulseScale"
    )
    Box(contentAlignment = Alignment.TopEnd) {
        Box(
            Modifier
                .padding(4.dp)
                .size(58.dp)
                .scale(scale)
                .then(drag)
                .clip(CircleShape)
                .border(2.dp, if (urgent) NexusColors.Danger else NexusColors.Gold.copy(alpha = 0.8f), CircleShape)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Image(painterResource(R.drawable.ic_launcher_background), null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
            Image(painterResource(R.drawable.ic_launcher_foreground), "Развернуть BEE NEXUS", Modifier.matchParentSize().scale(1.45f))
        }
        if (urgent) {
            Box(Modifier.size(18.dp).clip(CircleShape).background(NexusColors.Danger), contentAlignment = Alignment.Center) {
                Text("!", style = MaterialTheme.typography.labelSmall, color = NexusColors.TextPrimary)
            }
        }
    }
}

@Composable
private fun ExpandedPanel(s: NexusSnapshot, drag: Modifier, onCollapse: () -> Unit, onHide: () -> Unit, onOpenApp: () -> Unit, onClose: () -> Unit, actions: OverlayActions, onCalibrate: () -> Unit) {
    val now = rememberNow()
    var feedback by remember { mutableStateOf<String?>(null) }
    var showBoosts by remember { mutableStateOf(false) }
    LaunchedEffect(feedback) {
        if (feedback != null) { delay(3_000); feedback = null }
    }
    val say: (String) -> Unit = { feedback = it }
    val shape = RoundedCornerShape(22.dp)
    Column(
        Modifier
            .width(280.dp)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(NexusColors.Graphite2, NexusColors.DeepPurple)))
            .border(1.dp, NexusColors.GlassBorder, shape)
            .animateContentSize(spring(dampingRatio = 0.85f, stiffness = 420f))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(drag.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.DragIndicator, "Перетащить", tint = NexusColors.TextMuted, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("BEE NEXUS", style = MaterialTheme.typography.titleSmall, color = NexusColors.TextPrimary)
            }
            PanelButton(Icons.Rounded.VisibilityOff, "Спрятать к краю", onHide)
            PanelButton(Icons.Rounded.Remove, "Свернуть", onCollapse)
            PanelButton(Icons.AutoMirrored.Rounded.OpenInNew, "Открыть приложение", onOpenApp)
            PanelButton(Icons.Rounded.PowerSettingsNew, "Выключить панель", onClose, NexusColors.Danger)
        }

        var tab by remember { mutableStateOf(0) }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            QuickChip("🤖 Макрос", if (tab == 0) NexusColors.Violet else NexusColors.Glass) { tab = 0 }
            QuickChip("📊 Инфо", if (tab == 1) NexusColors.Violet else NexusColors.Glass) { tab = 1 }
        }
        feedback?.let { Text("✓ $it", style = MaterialTheme.typography.labelSmall, color = NexusColors.Success, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        if (tab == 0) {
            MacroTab(actions, say, onHide, onCalibrate)
        } else {
          Column(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // Быстрые действия в одно касание (меняют только данные BEE NEXUS).
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                QuickChip(if (s.openSession == null) "▶ Сессия" else "■ Стоп", if (s.openSession == null) NexusColors.Success else NexusColors.Danger) {
                    actions.toggleSession(s, say)
                }
                QuickChip("⟳ Конверт", NexusColors.Blue) { actions.converted(say) }
                QuickChip("⚡ Буст", NexusColors.Gold) { showBoosts = !showBoosts }
            }
            AnimatedVisibility(showBoosts, enter = expandVertically(spring(stiffness = 500f)) + fadeIn(), exit = shrinkVertically() + fadeOut()) {
              Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val list = actions.quickItems(s)
                if (list.isEmpty()) {
                    Text("Нет предметов в инвентаре — укажи их в AUTO ITEMS.", style = MaterialTheme.typography.labelSmall, color = NexusColors.TextMuted)
                } else list.forEach { (item, count) ->
                    Row(
                        Modifier.clip(RoundedCornerShape(10.dp)).background(NexusColors.Glass)
                            .clickable { actions.startBoost(item, s, say); showBoosts = false }
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(item.name, style = MaterialTheme.typography.labelMedium, color = NexusColors.TextPrimary, modifier = Modifier.weight(1f), maxLines = 1)
                        Text("×$count · ${item.defaultMinutes} мин", style = MaterialTheme.typography.labelSmall, color = NexusColors.Gold)
                    }
                }
              }
            }
            val readyCds = if (ModuleId.AUTO_COLLECT in s.settings.enabledModules) s.readyCooldowns else emptyList()
            if (readyCds.isNotEmpty()) {
                Text("ГОТОВО К СБОРУ — нажми после сбора", style = MaterialTheme.typography.labelSmall, color = NexusColors.Gold)
                readyCds.take(3).forEach { cd ->
                    Row(
                        Modifier.clip(RoundedCornerShape(10.dp)).background(NexusColors.Success.copy(alpha = 0.16f))
                            .clickable { actions.markCooldown(cd, say) }
                            .padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("✓ ${cd.dispenser.name}", style = MaterialTheme.typography.labelMedium, color = NexusColors.TextPrimary, modifier = Modifier.weight(1f), maxLines = 1)
                        Text("забрал", style = MaterialTheme.typography.labelSmall, color = NexusColors.Success)
                    }
                }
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
    }
}

@Composable
private fun RowScope.QuickChip(text: String, color: androidx.compose.ui.graphics.Color, onClick: () -> Unit) {
    Box(
        Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(color.copy(alpha = 0.22f)).clickable(onClick = onClick)
            .padding(vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) { Text(text, style = MaterialTheme.typography.labelMedium, color = NexusColors.TextPrimary, maxLines = 1) }
}

@Composable
private fun PanelButton(icon: ImageVector, description: String, onClick: () -> Unit, tint: androidx.compose.ui.graphics.Color = NexusColors.TextSecondary) {
    Box(
        Modifier.size(30.dp).clip(CircleShape).background(NexusColors.Glass).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Icon(icon, description, tint = tint, modifier = Modifier.size(16.dp)) }
}
