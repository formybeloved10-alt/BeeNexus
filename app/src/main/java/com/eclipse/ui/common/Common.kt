package com.eclipse.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.eclipse.design.ButtonKind
import com.eclipse.design.EclipseButton
import com.eclipse.design.EclipseColors
import com.eclipse.design.GlassPanel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
inline fun <reified VM : ViewModel> eclipseViewModel(key: String? = null, crossinline create: () -> VM): VM =
    viewModel(key = key, factory = viewModelFactory { initializer { create() } })

/** Заголовок экрана: название, подпись и действия справа. */
@Composable
fun ScreenHeader(title: String, subtitle: String? = null, actions: @Composable RowScope.() -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(start = 20.dp, end = 14.dp, top = 12.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.headlineSmall, color = EclipseColors.TextPrimary, maxLines = 1)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = EclipseColors.TextSecondary, maxLines = 1)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, content = actions)
    }
}

/** Диалог в стиле ECLIPSE (стеклянная панель вместо стандартного белого окна). */
@Composable
fun EclipseDialog(
    title: String,
    onDismiss: () -> Unit,
    confirmText: String? = null,
    onConfirm: (() -> Unit)? = null,
    dismissText: String = "Отмена",
    danger: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        GlassPanel(Modifier.fillMaxWidth(0.9f), glow = 0.6f, contentPadding = androidx.compose.foundation.layout.PaddingValues(20.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, color = EclipseColors.TextPrimary)
            Spacer(Modifier.height(14.dp))
            content()
            Spacer(Modifier.height(18.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                EclipseButton(dismissText, onDismiss, kind = ButtonKind.Ghost, compact = true)
                if (confirmText != null && onConfirm != null) {
                    Spacer(Modifier.width(8.dp))
                    EclipseButton(confirmText, onConfirm, kind = if (danger) ButtonKind.Danger else ButtonKind.Primary, compact = true)
                }
            }
        }
    }
}

@Composable
fun ToggleRow(title: String, subtitle: String? = null, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = EclipseColors.TextPrimary)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = EclipseColors.TextSecondary)
        }
        Switch(
            checked = checked, onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = EclipseColors.TextPrimary,
                checkedTrackColor = EclipseColors.BloodRed,
                checkedBorderColor = EclipseColors.NeonRed,
                uncheckedThumbColor = EclipseColors.TextSecondary,
                uncheckedTrackColor = EclipseColors.BackgroundSecondary,
                uncheckedBorderColor = EclipseColors.Border
            )
        )
    }
}

@Composable
fun StepperRow(title: String, value: String, subtitle: String? = null, onMinus: () -> Unit, onPlus: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = EclipseColors.TextPrimary)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = EclipseColors.TextSecondary)
        }
        EclipseButton("−", onMinus, kind = ButtonKind.Secondary, compact = true)
        Text(
            value, style = MaterialTheme.typography.titleSmall, color = EclipseColors.TextPrimary,
            modifier = Modifier.padding(horizontal = 10.dp)
        )
        EclipseButton("+", onPlus, kind = ButtonKind.Secondary, compact = true)
    }
}

@Composable
fun MetaRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = EclipseColors.TextSecondary, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium, color = EclipseColors.TextPrimary)
    }
}

@Composable
fun Badge(text: String, color: androidx.compose.ui.graphics.Color) {
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        color = color,
        modifier = Modifier
            .background(color.copy(alpha = 0.12f), RoundedCornerShape(6.dp))
            .border(1.dp, color.copy(alpha = 0.35f), RoundedCornerShape(6.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    )
}

private val dateTime = SimpleDateFormat("d MMM, HH:mm", Locale("ru"))
private val timeOnly = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
fun formatDate(ms: Long): String = dateTime.format(Date(ms))
fun formatClock(ms: Long): String = timeOnly.format(Date(ms))

/** «только что», «5 мин назад», «вчера» … */
fun relativeTime(ms: Long, now: Long = System.currentTimeMillis()): String {
    val d = (now - ms) / 1000
    return when {
        d < 45 -> "только что"
        d < 3600 -> "${d / 60} мин назад"
        d < 86400 -> "${d / 3600} ч назад"
        d < 172800 -> "вчера"
        else -> formatDate(ms)
    }
}
