package com.sumer.measure.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Samsung Galaxy S24 Ultra OLED Precision Instrument Palette — Zero Emojis, Zero Clutter
val ObsidianBg = Color(0xFF0A0F17)
val SurfaceCard = Color(0xFF121A26)
val SurfaceElevated = Color(0xFF1A2434)
val BorderSubtle = Color(0xFF263347)
val PrecisionAmber = Color(0xFFF59E0B)
val SurveyBlue = Color(0xFF38BDF8)
val VerifiedEmerald = Color(0xFF10B981)
val AlertCrimson = Color(0xFFEF4444)
val InkPrimary = Color(0xFFF8FAFC)
val InkSecondary = Color(0xFF94A3B8)

private val SumerDarkScheme = darkColorScheme(
    primary = PrecisionAmber,
    onPrimary = Color(0xFF0A0F17),
    secondary = SurveyBlue,
    onSecondary = Color(0xFF0A0F17),
    background = ObsidianBg,
    onBackground = InkPrimary,
    surface = SurfaceCard,
    onSurface = InkPrimary,
    surfaceVariant = SurfaceElevated,
    onSurfaceVariant = InkSecondary,
    outline = BorderSubtle,
    error = AlertCrimson
)

@Composable
fun SumerMeasureTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = SumerDarkScheme,
        content = content
    )
}
