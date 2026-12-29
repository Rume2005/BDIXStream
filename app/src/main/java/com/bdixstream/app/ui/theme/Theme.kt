package com.bdixstream.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object BdixColors {
    val Background = Color(0xFF0A0D14)
    val Surface = Color(0xFF131823)
    val SurfaceElevated = Color(0xFF1B2232)
    val SurfaceBorder = Color(0xFF283246)
    val Crimson = Color(0xFFE50914)
    val CrimsonSoft = Color(0xFFFF3B5C)
    val ImdbGold = Color(0xFFF5C518)
    val Emerald = Color(0xFF10B981)
    val SkyBlue = Color(0xFF38BDF8)
    val Amber = Color(0xFFF59E0B)
    val RoseError = Color(0xFFF43F5E)
    val TextPrimary = Color(0xFFF8FAFC)
    val TextSecondary = Color(0xFF94A3B8)
    val TextMuted = Color(0xFF64748B)
}

private val CinemaDarkColorScheme = darkColorScheme(
    primary = BdixColors.Crimson,
    onPrimary = Color.White,
    secondary = BdixColors.ImdbGold,
    onSecondary = Color(0xFF0A0D14),
    tertiary = BdixColors.SkyBlue,
    onTertiary = Color(0xFF0A0D14),
    background = BdixColors.Background,
    onBackground = BdixColors.TextPrimary,
    surface = BdixColors.Surface,
    onSurface = BdixColors.TextPrimary,
    surfaceVariant = BdixColors.SurfaceElevated,
    onSurfaceVariant = BdixColors.TextSecondary,
    outline = BdixColors.SurfaceBorder,
    error = BdixColors.RoseError
)

@Composable
fun BdixStreamTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = CinemaDarkColorScheme,
        content = content
    )
}
