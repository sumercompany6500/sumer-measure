package com.sumer.measure.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Sumer Measure — Swiss Industrial / Leica & Apple Measure Dual Theme System
 * - Daylight Field Mode (default): Snow White #FFFFFF, Aluminum #F7F8FA, Deep Charcoal #111318, Leica Laser Red #D92D20
 * - OLED Dark Mode (Galaxy S24 Ultra): Pure AMOLED Black #090A0D, Surface #121419, Laser Red #EF4444
 */
@Immutable
data class SumerPalette(
    val isDark: Boolean,
    val bgCanvas: Color,
    val bgSurface: Color,
    val bgSubtle: Color,
    val borderMain: Color,
    val inkPrimary: Color,
    val inkSecondary: Color,
    val inkMuted: Color,
    val accentLaser: Color,
    val accentLaserSoft: Color,
    val verifiedEmerald: Color,
    val verifiedEmeraldSoft: Color,
    val surveyBlue: Color,
    val warningAmber: Color,
    val cadBg: Color,
    val cadGridMinor: Color,
    val cadGridMajor: Color,
    val cadStroke: Color,
    val cadDim: Color
)

val SumerLightPalette = SumerPalette(
    isDark = false,
    bgCanvas = Color(0xFFF7F8FA),
    bgSurface = Color(0xFFFFFFFF),
    bgSubtle = Color(0xFFF2F4F7),
    borderMain = Color(0xFFE2E5EA),
    inkPrimary = Color(0xFF111318),
    inkSecondary = Color(0xFF525866),
    inkMuted = Color(0xFF868C98),
    accentLaser = Color(0xFFD92D20),
    accentLaserSoft = Color(0xFFFEF3F2),
    verifiedEmerald = Color(0xFF059669),
    verifiedEmeraldSoft = Color(0xFFECFDF5),
    surveyBlue = Color(0xFF0369A1),
    warningAmber = Color(0xFFD97706),
    cadBg = Color(0xFFFFFFFF),
    cadGridMinor = Color(0xFFEFF1F5),
    cadGridMajor = Color(0xFFDFE3EA),
    cadStroke = Color(0xFF111318),
    cadDim = Color(0xFFD92D20)
)

val SumerDarkPalette = SumerPalette(
    isDark = true,
    bgCanvas = Color(0xFF090A0D),
    bgSurface = Color(0xFF121419),
    bgSubtle = Color(0xFF1A1D24),
    borderMain = Color(0xFF262A34),
    inkPrimary = Color(0xFFF9FAFB),
    inkSecondary = Color(0xFF9CA3AF),
    inkMuted = Color(0xFF6B7280),
    accentLaser = Color(0xFFEF4444),
    accentLaserSoft = Color(0x26EF4444),
    verifiedEmerald = Color(0xFF10B981),
    verifiedEmeraldSoft = Color(0x2410B981),
    surveyBlue = Color(0xFF38BDF8),
    warningAmber = Color(0xFFF59E0B),
    cadBg = Color(0xFF0D0F14),
    cadGridMinor = Color(0xFF161922),
    cadGridMajor = Color(0xFF222735),
    cadStroke = Color(0xFFE5E7EB),
    cadDim = Color(0xFFEF4444)
)

val LocalSumerPalette = staticCompositionLocalOf { SumerLightPalette }

object SumerTheme {
    val palette: SumerPalette
        @Composable
        get() = LocalSumerPalette.current
}

// Legacy static aliases kept for AR HUD dark translucent overlays
val LaserRed = Color(0xFFD92D20)
val LaserRedBright = Color(0xFFEF4444)
val VerifiedEmerald = Color(0xFF10B981)
val AlertCrimson = Color(0xFFEF4444)
val WarningAmber = Color(0xFFF59E0B)

@Composable
fun SumerMeasureTheme(
    darkTheme: Boolean = false,
    content: @Composable () -> Unit
) {
    val pal = if (darkTheme) SumerDarkPalette else SumerLightPalette
    val colorScheme = if (darkTheme) {
        darkColorScheme(
            primary = pal.accentLaser,
            onPrimary = Color.White,
            secondary = pal.surveyBlue,
            onSecondary = Color(0xFF090A0D),
            background = pal.bgCanvas,
            onBackground = pal.inkPrimary,
            surface = pal.bgSurface,
            onSurface = pal.inkPrimary,
            surfaceVariant = pal.bgSubtle,
            onSurfaceVariant = pal.inkSecondary,
            outline = pal.borderMain,
            error = pal.accentLaser
        )
    } else {
        lightColorScheme(
            primary = pal.accentLaser,
            onPrimary = Color.White,
            secondary = pal.surveyBlue,
            onSecondary = Color.White,
            background = pal.bgCanvas,
            onBackground = pal.inkPrimary,
            surface = pal.bgSurface,
            onSurface = pal.inkPrimary,
            surfaceVariant = pal.bgSubtle,
            onSurfaceVariant = pal.inkSecondary,
            outline = pal.borderMain,
            error = pal.accentLaser
        )
    }

    CompositionLocalProvider(LocalSumerPalette provides pal) {
        MaterialTheme(
            colorScheme = colorScheme,
            content = content
        )
    }
}
