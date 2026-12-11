package com.beenexus.design

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.beenexus.core.models.PollenColor

object NexusColors {
    val Graphite = Color(0xFF0B0B10)
    val Graphite2 = Color(0xFF14141C)
    val DeepPurple = Color(0xFF1B1033)
    val Violet = Color(0xFF8B5CF6)
    val VioletSoft = Color(0xFFB9A2FF)
    val Blue = Color(0xFF3B82F6)
    val BlueSoft = Color(0xFF7FB0FF)
    val Gold = Color(0xFFF5C451)
    val TextPrimary = Color(0xFFF4F2FA)
    val TextSecondary = Color(0xFFA9A4BC)
    val TextMuted = Color(0xFF6E6982)
    val Glass = Color(0x14FFFFFF)
    val GlassStrong = Color(0x22FFFFFF)
    val GlassBorder = Color(0x26FFFFFF)
    val Success = Color(0xFF4ADE80)
    val Warning = Color(0xFFFBBF24)
    val Danger = Color(0xFFFF5C7A)
    val PollenBlue = Color(0xFF4C8DFF)
    val PollenRed = Color(0xFFFF5A5F)
    val PollenWhite = Color(0xFFE8E6F0)

    fun pollen(color: PollenColor?): Color = when (color) {
        PollenColor.BLUE -> PollenBlue
        PollenColor.RED -> PollenRed
        PollenColor.WHITE -> PollenWhite
        null -> VioletSoft
    }
}

/** Глобальный флаг «уменьшить анимации» из настроек. */
val LocalReduceMotion = staticCompositionLocalOf { false }

private val scheme = darkColorScheme(
    primary = NexusColors.Violet,
    onPrimary = Color.White,
    secondary = NexusColors.Blue,
    onSecondary = Color.White,
    tertiary = NexusColors.Gold,
    background = NexusColors.Graphite,
    onBackground = NexusColors.TextPrimary,
    surface = NexusColors.Graphite2,
    onSurface = NexusColors.TextPrimary,
    surfaceVariant = NexusColors.DeepPurple,
    onSurfaceVariant = NexusColors.TextSecondary,
    outline = NexusColors.GlassBorder,
    error = NexusColors.Danger
)

private val typography = Typography(
    displaySmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Black, fontSize = 30.sp, letterSpacing = 1.5.sp),
    headlineSmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 22.sp, letterSpacing = 0.5.sp),
    titleLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 19.sp),
    titleMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 16.sp),
    titleSmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
    bodyLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 15.sp, lineHeight = 21.sp),
    bodyMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 14.sp, lineHeight = 19.sp),
    bodySmall = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 12.sp, lineHeight = 16.sp),
    labelLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, letterSpacing = 0.4.sp),
    labelMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 12.sp, letterSpacing = 0.6.sp),
    labelSmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 10.sp, letterSpacing = 1.sp)
)

private val shapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp)
)

@Composable
fun NexusTheme(reduceMotion: Boolean = false, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalReduceMotion provides reduceMotion) {
        MaterialTheme(colorScheme = scheme, typography = typography, shapes = shapes, content = content)
    }
}
