package com.beenexus.design

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import com.beenexus.core.common.Format
import kotlinx.coroutines.delay
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Фон всего приложения: графит → глубокий фиолетовый с медленно плывущим свечением. */
@Composable
fun NexusBackground(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val reduce = LocalReduceMotion.current
    val transition = rememberInfiniteTransition(label = "bg")
    val phase by transition.animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(16_000, easing = LinearEasing), RepeatMode.Reverse),
        label = "bgPhase"
    )
    Box(
        modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(NexusColors.Graphite, NexusColors.Graphite, NexusColors.DeepPurple)))
            .drawBehind {
                val p = if (reduce) 0.5f else phase   // читается при отрисовке — без лишних рекомпозиций
                val violet = Offset(size.width * (0.15f + 0.7f * p), size.height * 0.12f)
                val blue = Offset(size.width * (0.85f - 0.6f * p), size.height * 0.78f)
                drawCircle(Brush.radialGradient(listOf(NexusColors.Violet.copy(alpha = 0.20f), Color.Transparent), violet, size.width * 0.9f),
                    radius = size.width * 0.9f, center = violet)
                drawCircle(Brush.radialGradient(listOf(NexusColors.Blue.copy(alpha = 0.10f), Color.Transparent), blue, size.width * 0.8f),
                    radius = size.width * 0.8f, center = blue)
            },
        content = content
    )
}

/** Плавное появление элемента: снизу вверх с затуханием, с задержкой по индексу (каскад). */
fun Modifier.appear(index: Int = 0, distance: Float = 48f): Modifier = composed {
    val reduce = LocalReduceMotion.current
    val progress = remember { Animatable(if (reduce) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (!reduce) {
            delay(index * 55L)
            progress.animateTo(1f, spring(dampingRatio = 0.8f, stiffness = 260f))
        }
    }
    graphicsLayer {
        alpha = progress.value.coerceIn(0f, 1f)
        translationY = (1f - progress.value) * distance
    }
}

/** Число, которое плавно «досчитывает» до нового значения. */
@Composable
fun animatedCompact(value: Long?): String {
    val reduce = LocalReduceMotion.current
    if (value == null) return "—"
    val anim = remember { Animatable(if (reduce) value.toFloat() else 0f) }
    LaunchedEffect(value) {
        if (reduce) anim.snapTo(value.toFloat()) else anim.animateTo(value.toFloat(), tween(900, easing = FastOutSlowInEasing))
    }
    return Format.compact(anim.value.toLong())
}

private val glassBorder = Brush.linearGradient(
    listOf(Color.White.copy(alpha = 0.22f), Color.White.copy(alpha = 0.04f), NexusColors.Violet.copy(alpha = 0.25f))
)

/** Карточка «матовое стекло». */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    accent: Color? = null,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    animateIn: Boolean = true,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(22.dp)
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.98f else 1f, spring(stiffness = Spring.StiffnessMediumLow), label = "cardScale")
    Column(
        modifier
            .then(if (animateIn) Modifier.appear(distance = 28f) else Modifier)
            .scale(scale)
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(
                        (accent ?: Color.White).copy(alpha = if (accent != null) 0.12f else 0.07f),
                        Color.White.copy(alpha = 0.03f)
                    )
                )
            )
            .border(BorderStroke(1.dp, glassBorder), shape)
            .then(if (onClick != null) Modifier.clickable(interaction, indication = null, onClick = onClick) else Modifier)
            .animateContentSize()
            .padding(contentPadding),
        content = content
    )
}

@Composable
fun SectionHeader(title: String, subtitle: String? = null, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(top = 8.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title.uppercase(), style = MaterialTheme.typography.labelMedium, color = NexusColors.VioletSoft)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = NexusColors.TextSecondary)
        }
        action?.invoke()
    }
}

@Composable
fun ScreenHeader(title: String, subtitle: String? = null, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Назад", tint = NexusColors.TextPrimary)
            }
            Spacer(Modifier.width(4.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.headlineSmall, color = NexusColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = NexusColors.TextSecondary)
        }
        actions()
    }
}

@Composable
fun StatTile(label: String, value: String, modifier: Modifier = Modifier, accent: Color = NexusColors.Violet, icon: ImageVector? = null, hint: String? = null, numeric: Long? = null) {
    val shown = if (numeric != null) animatedCompact(numeric) else value
    GlassCard(modifier, accent = accent, contentPadding = PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Box(Modifier.size(26.dp).clip(CircleShape).background(accent.copy(alpha = 0.2f)), contentAlignment = Alignment.Center) {
                    Icon(icon, null, tint = accent, modifier = Modifier.size(16.dp))
                }
                Spacer(Modifier.width(8.dp))
            }
            Text(label, style = MaterialTheme.typography.labelMedium, color = NexusColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.height(8.dp))
        Text(shown, style = MaterialTheme.typography.titleLarge, color = NexusColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (hint != null) Text(hint, style = MaterialTheme.typography.bodySmall, color = NexusColors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Анимированный переключатель с золотым свечением. */
@Composable
fun NexusSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val reduce = LocalReduceMotion.current
    val offset by animateDpAsState(if (checked) 20.dp else 0.dp, if (reduce) tween(0) else spring(dampingRatio = 0.6f, stiffness = 500f), label = "thumb")
    val track by animateColorAsState(if (checked) NexusColors.Violet else Color.White.copy(alpha = 0.12f), label = "track")
    val thumb by animateColorAsState(if (checked) NexusColors.Gold else NexusColors.TextSecondary, label = "thumbColor")
    Box(
        modifier
            .size(width = 46.dp, height = 26.dp)
            .clip(CircleShape)
            .background(track.copy(alpha = if (enabled) 1f else 0.4f))
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(3.dp)
    ) {
        Box(Modifier.offset(x = offset).size(20.dp).clip(CircleShape).background(thumb))
    }
}

enum class ButtonStyle { Primary, Secondary, Ghost, Danger }

@Composable
fun NexusButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: ButtonStyle = ButtonStyle.Primary,
    icon: ImageVector? = null,
    enabled: Boolean = true
) {
    val shape = RoundedCornerShape(16.dp)
    val bg: Brush = when (style) {
        ButtonStyle.Primary -> Brush.horizontalGradient(listOf(NexusColors.Violet, NexusColors.Blue))
        ButtonStyle.Secondary -> Brush.horizontalGradient(listOf(Color.White.copy(alpha = 0.10f), Color.White.copy(alpha = 0.06f)))
        ButtonStyle.Ghost -> Brush.horizontalGradient(listOf(Color.Transparent, Color.Transparent))
        ButtonStyle.Danger -> Brush.horizontalGradient(listOf(NexusColors.Danger.copy(alpha = 0.85f), NexusColors.Danger.copy(alpha = 0.6f)))
    }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.96f else 1f, label = "btn")
    Row(
        modifier
            .scale(scale)
            .clip(shape)
            .background(bg)
            .then(if (style == ButtonStyle.Ghost || style == ButtonStyle.Secondary) Modifier.border(1.dp, NexusColors.GlassBorder, shape) else Modifier)
            .clickable(interactionSource = interaction, indication = null, enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        val tint = if (enabled) Color.White else Color.White.copy(alpha = 0.4f)
        if (icon != null) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge, color = tint, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun NexusChip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, accent: Color = NexusColors.Violet) {
    val bg by animateColorAsState(if (selected) accent.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.06f), label = "chip")
    val border by animateColorAsState(if (selected) accent else NexusColors.GlassBorder, label = "chipBorder")
    Text(
        text,
        modifier = modifier
            .clip(CircleShape)
            .background(bg)
            .border(1.dp, border, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        style = MaterialTheme.typography.labelMedium,
        color = if (selected) NexusColors.TextPrimary else NexusColors.TextSecondary,
        maxLines = 1
    )
}

@Composable
fun Pill(text: String, color: Color, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier = modifier.clip(CircleShape).background(color.copy(alpha = 0.18f)).padding(horizontal = 10.dp, vertical = 4.dp),
        style = MaterialTheme.typography.labelSmall,
        color = color,
        fontWeight = FontWeight.Bold,
        maxLines = 1
    )
}

@Composable
fun NexusProgress(progress: Float, modifier: Modifier = Modifier, color: Color = NexusColors.Violet, height: Dp = 8.dp) {
    val reduce = LocalReduceMotion.current
    val animated by animateFloatAsState(progress.coerceIn(0f, 1f), if (reduce) tween(0) else tween(600), label = "progress")
    Box(modifier.fillMaxWidth().height(height).clip(CircleShape).background(Color.White.copy(alpha = 0.08f))) {
        Box(
            Modifier.fillMaxWidth(animated).height(height).clip(CircleShape)
                .background(Brush.horizontalGradient(listOf(color.copy(alpha = 0.7f), color)))
        )
    }
}

@Composable
fun NexusTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    numeric: Boolean = false,
    decimal: Boolean = false,
    suffix: String? = null,
    singleLine: Boolean = true,
    isError: Boolean = false
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        modifier = modifier.fillMaxWidth(),
        singleLine = singleLine,
        isError = isError,
        suffix = suffix?.let { { Text(it, color = NexusColors.TextSecondary) } },
        keyboardOptions = KeyboardOptions(
            keyboardType = when {
                decimal -> KeyboardType.Decimal
                numeric -> KeyboardType.Number
                else -> KeyboardType.Text
            }
        ),
        shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = NexusColors.Violet,
            unfocusedBorderColor = NexusColors.GlassBorder,
            focusedLabelColor = NexusColors.VioletSoft,
            unfocusedLabelColor = NexusColors.TextSecondary,
            cursorColor = NexusColors.Gold,
            focusedTextColor = NexusColors.TextPrimary,
            unfocusedTextColor = NexusColors.TextPrimary,
            focusedContainerColor = Color.White.copy(alpha = 0.04f),
            unfocusedContainerColor = Color.White.copy(alpha = 0.03f)
        )
    )
}

@Composable
fun EmptyState(icon: ImageVector, title: String, text: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    GlassCard(modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(52.dp).clip(CircleShape).background(NexusColors.Violet.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = NexusColors.VioletSoft, modifier = Modifier.size(26.dp))
            }
            Spacer(Modifier.height(10.dp))
            Text(title, style = MaterialTheme.typography.titleMedium, color = NexusColors.TextPrimary)
            Spacer(Modifier.height(4.dp))
            Text(text, style = MaterialTheme.typography.bodyMedium, color = NexusColors.TextSecondary)
            if (action != null) {
                Spacer(Modifier.height(12.dp))
                action()
            }
        }
    }
}

/** Строка «подпись — значение». */
@Composable
fun InfoRow(label: String, value: String, valueColor: Color = NexusColors.TextPrimary) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = NexusColors.TextSecondary, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.titleSmall, color = valueColor, modifier = Modifier.widthIn(max = 220.dp), maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun NexusDialog(
    title: String,
    onDismiss: () -> Unit,
    confirmText: String = "Сохранить",
    onConfirm: () -> Unit,
    confirmEnabled: Boolean = true,
    dismissText: String = "Отмена",
    content: @Composable ColumnScope.() -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = NexusColors.Graphite2,
        titleContentColor = NexusColors.TextPrimary,
        textContentColor = NexusColors.TextSecondary,
        title = { Text(title) },
        text = { Column(verticalArrangement = Arrangement.spacedBy(10.dp), content = content) },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = confirmEnabled) { Text(confirmText, color = if (confirmEnabled) NexusColors.Gold else NexusColors.TextMuted) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(dismissText, color = NexusColors.TextSecondary) } }
    )
}

/** Небольшой степпер «− значение +». */
@Composable
fun Stepper(value: Int, onChange: (Int) -> Unit, range: IntRange, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        StepButton("−", enabled = value > range.first) { onChange(value - 1) }
        Text(value.toString(), style = MaterialTheme.typography.titleSmall, color = NexusColors.TextPrimary, modifier = Modifier.padding(horizontal = 10.dp))
        StepButton("+", enabled = value < range.last) { onChange(value + 1) }
    }
}

@Composable
private fun StepButton(label: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(30.dp).clip(CircleShape).background(Color.White.copy(alpha = if (enabled) 0.10f else 0.04f))
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Text(label, color = if (enabled) NexusColors.TextPrimary else NexusColors.TextMuted, style = MaterialTheme.typography.titleMedium) }
}
