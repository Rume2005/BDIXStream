package com.bdixstream.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.bdixstream.app.data.model.DynamicColorSchemeOption
import com.bdixstream.app.data.model.ThemeMode

@Immutable
data class BdixPalette(
    val isDark: Boolean,
    val background: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val surfaceBorder: Color,
    val primary: Color,
    val primarySoft: Color,
    val imdbGold: Color,
    val emerald: Color,
    val skyBlue: Color,
    val amber: Color,
    val roseError: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color
)

private val DefaultDarkPalette = BdixPalette(
    isDark = true,
    background = Color(0xFF0A0D14),
    surface = Color(0xFF131823),
    surfaceElevated = Color(0xFF1B2232),
    surfaceBorder = Color(0xFF283246),
    primary = Color(0xFFE50914),
    primarySoft = Color(0xFFFF3B5C),
    imdbGold = Color(0xFFF5C518),
    emerald = Color(0xFF10B981),
    skyBlue = Color(0xFF38BDF8),
    amber = Color(0xFFF59E0B),
    roseError = Color(0xFFF43F5E),
    textPrimary = Color(0xFFF8FAFC),
    textSecondary = Color(0xFF94A3B8),
    textMuted = Color(0xFF64748B)
)

private val AmoledDarkPalette = DefaultDarkPalette.copy(
    background = Color(0xFF000000),
    surface = Color(0xFF080A0E),
    surfaceElevated = Color(0xFF11151C),
    surfaceBorder = Color(0xFF1E2430)
)

private val DefaultLightPalette = BdixPalette(
    isDark = false,
    background = Color(0xFFF4F6FA),
    surface = Color(0xFFFFFFFF),
    surfaceElevated = Color(0xFFEAEFF7),
    surfaceBorder = Color(0xFFD5DFEE),
    primary = Color(0xFFD90B16),
    primarySoft = Color(0xFFE11D48),
    imdbGold = Color(0xFFD97706),
    emerald = Color(0xFF059669),
    skyBlue = Color(0xFF0284C7),
    amber = Color(0xFFD97706),
    roseError = Color(0xFFE11D48),
    textPrimary = Color(0xFF0F172A),
    textSecondary = Color(0xFF475569),
    textMuted = Color(0xFF64748B)
)

val LocalBdixPalette = staticCompositionLocalOf { DefaultDarkPalette }

/**
 * Theme-reactive color tokens read by all screens in BDIXStream.
 * Automatically updates across System Default / Light / Dark / AMOLED Pitch Black / Dynamic Themes!
 */
object BdixColors {
    val Background: Color @Composable @ReadOnlyComposable get() = LocalBdixPalette.current.background
    val Surface: Color @Composable @ReadOnlyComposable get() = LocalBdixPalette.current.surface
    val SurfaceElevated: Color @Composable @ReadOnlyComposable get() = LocalBdixPalette.current.surfaceElevated
    val SurfaceBorder: Color @Composable @ReadOnlyComposable get() = LocalBdixPalette.current.surfaceBorder
    val Crimson: Color @Composable @ReadOnlyComposable get() = LocalBdixPalette.current.primary
    val CrimsonSoft: Color @Composable @ReadOnlyComposable get() = LocalBdixPalette.current.primarySoft
    val ImdbGold: Color @Composable @ReadOnlyComposable get() = LocalBdixPalette.current.imdbGold
    val Emerald: Color @Composable @ReadOnlyComposable get() = LocalBdixPalette.current.emerald
    val SkyBlue: Color @Composable @ReadOnlyComposable get() = LocalBdixPalette.current.skyBlue
    val Amber: Color @Composable @ReadOnlyComposable get() = LocalBdixPalette.current.amber
    val RoseError: Color @Composable @ReadOnlyComposable get() = LocalBdixPalette.current.roseError
    val TextPrimary: Color @Composable @ReadOnlyComposable get() = LocalBdixPalette.current.textPrimary
    val TextSecondary: Color @Composable @ReadOnlyComposable get() = LocalBdixPalette.current.textSecondary
    val TextMuted: Color @Composable @ReadOnlyComposable get() = LocalBdixPalette.current.textMuted
}

@Composable
fun BdixStreamTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    amoledPitchBlack: Boolean = false,
    dynamicThemeEnabled: Boolean = false,
    dynamicColorOption: DynamicColorSchemeOption = DynamicColorSchemeOption.CRIMSON_CINEMA,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val useDark = when (themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }

    val basePalette = when {
        !useDark -> DefaultLightPalette
        amoledPitchBlack -> AmoledDarkPalette
        else -> DefaultDarkPalette
    }

    val context = LocalContext.current
    val resolvedPalette = if (!dynamicThemeEnabled) {
        basePalette
    } else if (dynamicColorOption == DynamicColorSchemeOption.WALLPAPER && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val dyn = if (useDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        basePalette.copy(
            primary = dyn.primary,
            primarySoft = dyn.secondary,
            skyBlue = dyn.tertiary,
            background = if (useDark && amoledPitchBlack) Color.Black else dyn.background,
            surface = if (useDark && amoledPitchBlack) Color(0xFF080A0E) else dyn.surface,
            surfaceElevated = if (useDark && amoledPitchBlack) Color(0xFF12151C) else dyn.surfaceVariant
        )
    } else {
        basePalette.copy(
            primary = Color(dynamicColorOption.primaryHex),
            primarySoft = Color(dynamicColorOption.softHex),
            skyBlue = Color(dynamicColorOption.accentHex)
        )
    }

    val colorScheme = if (useDark) {
        darkColorScheme(
            primary = resolvedPalette.primary,
            onPrimary = Color.White,
            secondary = resolvedPalette.imdbGold,
            onSecondary = Color(0xFF0A0D14),
            tertiary = resolvedPalette.skyBlue,
            onTertiary = Color(0xFF0A0D14),
            background = resolvedPalette.background,
            onBackground = resolvedPalette.textPrimary,
            surface = resolvedPalette.surface,
            onSurface = resolvedPalette.textPrimary,
            surfaceVariant = resolvedPalette.surfaceElevated,
            onSurfaceVariant = resolvedPalette.textSecondary,
            outline = resolvedPalette.surfaceBorder,
            error = resolvedPalette.roseError
        )
    } else {
        lightColorScheme(
            primary = resolvedPalette.primary,
            onPrimary = Color.White,
            secondary = resolvedPalette.imdbGold,
            onSecondary = Color.White,
            tertiary = resolvedPalette.skyBlue,
            onTertiary = Color.White,
            background = resolvedPalette.background,
            onBackground = resolvedPalette.textPrimary,
            surface = resolvedPalette.surface,
            onSurface = resolvedPalette.textPrimary,
            surfaceVariant = resolvedPalette.surfaceElevated,
            onSurfaceVariant = resolvedPalette.textSecondary,
            outline = resolvedPalette.surfaceBorder,
            error = resolvedPalette.roseError
        )
    }

    CompositionLocalProvider(LocalBdixPalette provides resolvedPalette) {
        MaterialTheme(
            colorScheme = colorScheme,
            content = content
        )
    }
}
