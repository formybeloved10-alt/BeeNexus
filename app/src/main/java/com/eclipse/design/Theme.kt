package com.eclipse.design

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** Палитра BLOOD ECLIPSE из ТЗ. Красный — акцент, а не заливка. */
object EclipseColors {
    val Background = Color(0xFF030303)
    val BackgroundSecondary = Color(0xFF080808)
    val Glass = Color(0xFF111111)
    val Elevated = Color(0xFF171717)
    val PrimaryRed = Color(0xFFB00020)
    val BloodRed = Color(0xFFD00025)
    val NeonRed = Color(0xFFFF1738)
    val TextPrimary = Color(0xFFF5F5F5)
    val TextSecondary = Color(0xFF858585)
    val Border = Color(0xFF292929)

    // Производные (металл, статусы консоли)
    val MetalLight = Color(0xFFD9D9D9)
    val MetalMid = Color(0xFF7A7A7A)
    val MetalDark = Color(0xFF2E2E2E)
    val Warn = Color(0xFFE8B04B)
    val Success = Color(0xFF6FCF97)
    val TextMuted = Color(0xFF555555)
}

/** Настройки движения, доступные всем экранам. */
data class MotionPrefs(val reduced: Boolean = false, val particles: Boolean = true, val parallax: Boolean = true, val haptics: Boolean = true) {
    val animate: Boolean get() = !reduced
}

val LocalMotion = staticCompositionLocalOf { MotionPrefs() }

private val scheme = darkColorScheme(
    primary = EclipseColors.BloodRed,
    onPrimary = EclipseColors.TextPrimary,
    secondary = EclipseColors.MetalLight,
    onSecondary = EclipseColors.Background,
    tertiary = EclipseColors.NeonRed,
    background = EclipseColors.Background,
    onBackground = EclipseColors.TextPrimary,
    surface = EclipseColors.Glass,
    onSurface = EclipseColors.TextPrimary,
    surfaceVariant = EclipseColors.Elevated,
    onSurfaceVariant = EclipseColors.TextSecondary,
    outline = EclipseColors.Border,
    error = EclipseColors.NeonRed
)

private val base = FontFamily.SansSerif
val CodeFont = FontFamily.Monospace

private val typography = Typography(
    displaySmall = TextStyle(fontFamily = base, fontWeight = FontWeight.Black, fontSize = 34.sp, letterSpacing = 6.sp),
    headlineSmall = TextStyle(fontFamily = base, fontWeight = FontWeight.Bold, fontSize = 22.sp, letterSpacing = 0.5.sp),
    titleLarge = TextStyle(fontFamily = base, fontWeight = FontWeight.Bold, fontSize = 19.sp),
    titleMedium = TextStyle(fontFamily = base, fontWeight = FontWeight.SemiBold, fontSize = 16.sp),
    titleSmall = TextStyle(fontFamily = base, fontWeight = FontWeight.SemiBold, fontSize = 14.sp),
    bodyLarge = TextStyle(fontFamily = base, fontSize = 15.sp, lineHeight = 21.sp),
    bodyMedium = TextStyle(fontFamily = base, fontSize = 13.5.sp, lineHeight = 19.sp),
    bodySmall = TextStyle(fontFamily = base, fontSize = 12.sp, lineHeight = 16.sp),
    labelLarge = TextStyle(fontFamily = base, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, letterSpacing = 0.6.sp),
    labelMedium = TextStyle(fontFamily = base, fontWeight = FontWeight.Medium, fontSize = 12.sp, letterSpacing = 0.5.sp),
    labelSmall = TextStyle(fontFamily = base, fontWeight = FontWeight.Medium, fontSize = 10.5.sp, letterSpacing = 1.2.sp)
)

@Composable
fun EclipseTheme(motion: MotionPrefs = MotionPrefs(), content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalMotion provides motion) {
        MaterialTheme(colorScheme = scheme, typography = typography, content = content)
    }
}
