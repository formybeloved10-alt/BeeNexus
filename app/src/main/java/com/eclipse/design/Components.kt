package com.eclipse.design

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Металлическая окантовка: светлый блик сверху-слева, тёмный низ и едва заметный красный отблеск. */
fun metalBorder(alpha: Float = 1f, red: Float = 0.35f) = Brush.linearGradient(
    0f to Color(0xFF4A4A4A).copy(alpha = alpha),
    0.35f to Color(0xFF242424).copy(alpha = alpha),
    0.7f to Color(0xFF1A1A1A).copy(alpha = alpha),
    1f to EclipseColors.BloodRed.copy(alpha = red * alpha),
    start = Offset.Zero, end = Offset.Infinite
)

/**
 * Панель из «чёрного стекла»: полупрозрачная поверхность, металлическая граница, мягкая тень
 * и красное отражение снизу ([glow] 0..1 усиливает свечение).
 */
@Composable
fun GlassPanel(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(22.dp),
    glow: Float = 0f,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val motion = LocalMotion.current
    val pressScale by animateFloatAsState(
        if (pressed && onClick != null) 0.985f else 1f,
        if (motion.animate) spring(stiffness = Spring.StiffnessMedium) else tween(0), label = "panelPress"
    )
    val g = (glow + if (pressed && onClick != null) 0.35f else 0f).coerceIn(0f, 1f)
    Column(
        modifier
            .scale(pressScale)
            .drawBehind {
                // Мягкая тень-свечение под панелью
                if (g > 0f) {
                    drawRoundRect(
                        brush = Brush.radialGradient(
                            listOf(EclipseColors.BloodRed.copy(alpha = 0.22f * g), Color.Transparent),
                            center = Offset(size.width / 2, size.height), radius = size.width * 0.7f
                        ),
                        topLeft = Offset(-24f, -12f),
                        size = androidx.compose.ui.geometry.Size(size.width + 48f, size.height + 48f)
                    )
                }
            }
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(EclipseColors.Glass.copy(alpha = 0.86f), EclipseColors.BackgroundSecondary.copy(alpha = 0.92f))
                )
            )
            .drawBehind {
                // Красное отражение у нижней кромки
                drawRect(
                    Brush.verticalGradient(
                        0.75f to Color.Transparent,
                        1f to EclipseColors.BloodRed.copy(alpha = 0.05f + 0.10f * g)
                    )
                )
            }
            .border(BorderStroke(1.dp, metalBorder(red = 0.25f + 0.5f * g)), shape)
            .then(if (onClick != null) Modifier.clickable(interaction, indication = null, onClick = onClick) else Modifier)
            .padding(contentPadding),
        content = content
    )
}

enum class ButtonKind { Primary, Secondary, Ghost, Danger }

/** Кнопка с реакцией на касание: лёгкое «вдавливание», усиление свечения, тактильный отклик. */
@Composable
fun EclipseButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    kind: ButtonKind = ButtonKind.Primary,
    enabled: Boolean = true,
    compact: Boolean = false
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val motion = LocalMotion.current
    val haptic = LocalHapticFeedback.current
    val scale by animateFloatAsState(
        if (pressed) 0.96f else 1f,
        if (motion.animate) spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMedium) else tween(0), label = "btn"
    )
    val shape = RoundedCornerShape(if (compact) 12.dp else 16.dp)
    val bg: Brush = when (kind) {
        ButtonKind.Primary -> Brush.verticalGradient(listOf(EclipseColors.BloodRed, EclipseColors.PrimaryRed, Color(0xFF6E0014)))
        ButtonKind.Danger -> Brush.verticalGradient(listOf(Color(0xFF3A0008), Color(0xFF22040A)))
        ButtonKind.Secondary -> Brush.verticalGradient(listOf(EclipseColors.Elevated, EclipseColors.Glass))
        ButtonKind.Ghost -> SolidColor(Color.Transparent)
    }
    val contentColor = when (kind) {
        ButtonKind.Danger -> EclipseColors.NeonRed
        ButtonKind.Ghost -> EclipseColors.TextSecondary
        else -> EclipseColors.TextPrimary
    }
    Row(
        modifier
            .graphicsLayer { scaleX = scale; scaleY = scale; alpha = if (enabled) 1f else 0.4f }
            .drawBehind {
                if (kind == ButtonKind.Primary && enabled) {
                    drawRoundRect(
                        Brush.radialGradient(
                            listOf(EclipseColors.NeonRed.copy(alpha = if (pressed) 0.45f else 0.18f), Color.Transparent),
                            center = Offset(size.width / 2, size.height / 2), radius = size.width * 0.75f
                        ),
                        topLeft = Offset(-20f, -14f),
                        size = androidx.compose.ui.geometry.Size(size.width + 40f, size.height + 28f)
                    )
                }
            }
            .clip(shape)
            .background(bg)
            .then(
                when (kind) {
                    ButtonKind.Primary -> Modifier.border(1.dp, Brush.verticalGradient(listOf(EclipseColors.NeonRed.copy(alpha = 0.8f), Color(0xFF5A0010))), shape)
                    ButtonKind.Ghost -> Modifier
                    else -> Modifier.border(1.dp, metalBorder(red = if (kind == ButtonKind.Danger) 0.8f else 0.2f), shape)
                }
            )
            .clickable(interaction, indication = null, enabled = enabled) {
                if (motion.haptics) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
            .padding(horizontal = if (compact) 12.dp else 18.dp, vertical = if (compact) 8.dp else 13.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(icon, null, tint = contentColor, modifier = Modifier.size(if (compact) 16.dp else 18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = if (compact) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge, color = contentColor, maxLines = 1)
    }
}

/** Круглая стеклянная кнопка-иконка. */
@Composable
fun GlassIconButton(icon: ImageVector, contentDescription: String, onClick: () -> Unit, modifier: Modifier = Modifier, tint: Color = EclipseColors.TextPrimary, size: Dp = 42.dp, active: Boolean = false) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current
    val motion = LocalMotion.current
    Box(
        modifier
            .size(size)
            .scale(if (pressed) 0.92f else 1f)
            .clip(CircleShape)
            .background(if (active) EclipseColors.PrimaryRed.copy(alpha = 0.28f) else EclipseColors.Glass.copy(alpha = 0.9f))
            .border(1.dp, metalBorder(red = if (active || pressed) 0.9f else 0.25f), CircleShape)
            .clickable(interaction, indication = null) {
                if (motion.haptics) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription, tint = if (active) EclipseColors.NeonRed else tint, modifier = Modifier.size(size * 0.48f))
    }
}

@Composable
fun EclipseChip(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null) {
    val shape = RoundedCornerShape(50)
    Row(
        modifier
            .clip(shape)
            .background(if (selected) EclipseColors.PrimaryRed.copy(alpha = 0.22f) else EclipseColors.Glass)
            .border(1.dp, if (selected) SolidColor(EclipseColors.BloodRed) else metalBorder(red = 0.1f), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(icon, null, tint = if (selected) EclipseColors.NeonRed else EclipseColors.TextSecondary, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(5.dp))
        }
        Text(text, style = MaterialTheme.typography.labelMedium, color = if (selected) EclipseColors.TextPrimary else EclipseColors.TextSecondary, maxLines = 1)
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(modifier.fillMaxWidth().padding(top = 6.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(width = 3.dp, height = 12.dp).background(EclipseColors.BloodRed, RoundedCornerShape(2.dp)))
        Spacer(Modifier.width(8.dp))
        Text(text.uppercase(), style = MaterialTheme.typography.labelSmall, color = EclipseColors.TextSecondary, modifier = Modifier.weight(1f))
        trailing()
    }
}

/** Логотип-надпись ECLIPSE: хромированный градиент с красной кромкой. */
@Composable
fun Wordmark(modifier: Modifier = Modifier, style: TextStyle = MaterialTheme.typography.displaySmall) {
    Text(
        "ECLIPSE",
        modifier = modifier,
        style = style.copy(
            brush = Brush.verticalGradient(listOf(Color.White, EclipseColors.MetalLight, EclipseColors.MetalMid, Color(0xFFE6E6E6))),
            shadow = androidx.compose.ui.graphics.Shadow(EclipseColors.BloodRed.copy(alpha = 0.85f), Offset(0f, 2f), 18f),
            fontWeight = FontWeight.Black
        )
    )
}

@Composable
fun EclipseTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    leading: ImageVector? = null,
    singleLine: Boolean = true
) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier
            .clip(shape)
            .background(EclipseColors.BackgroundSecondary)
            .border(1.dp, metalBorder(red = 0.15f), shape)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (leading != null) {
            Icon(leading, null, tint = EclipseColors.TextSecondary, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text(placeholder, style = MaterialTheme.typography.bodyMedium, color = EclipseColors.TextMuted)
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = singleLine,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = EclipseColors.TextPrimary),
                cursorBrush = SolidColor(EclipseColors.NeonRed),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
fun StatusDot(color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(8.dp)
            .drawBehind {
                drawCircle(color.copy(alpha = 0.3f), radius = size.minDimension)
                drawCircle(color)
            }
    )
}

@Composable
fun EmptyState(title: String, text: String, modifier: Modifier = Modifier, action: @Composable () -> Unit = {}) {
    Column(modifier.fillMaxWidth().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = EclipseColors.TextPrimary)
        Spacer(Modifier.height(6.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = EclipseColors.TextSecondary, maxLines = 4, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(14.dp))
        action()
    }
}

/**
 * Плавное появление панели: подъём на несколько dp и проявление, с небольшой задержкой по [index]
 * (каскад). При Reduced Motion — сразу на месте.
 */
fun Modifier.reveal(index: Int = 0): Modifier = composed {
    val motion = LocalMotion.current
    val progress = remember { Animatable(if (motion.animate) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (motion.animate) progress.animateTo(1f, tween(420, delayMillis = 45 * index.coerceAtMost(8), easing = FastOutSlowInEasing))
    }
    graphicsLayer {
        val p = progress.value
        alpha = p
        translationY = (1f - p) * 22.dp.toPx()
    }
}
