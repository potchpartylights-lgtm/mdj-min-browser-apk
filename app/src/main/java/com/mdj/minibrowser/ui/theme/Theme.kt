package com.mdj.minibrowser.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.mdj.minibrowser.domain.ThemeMode

@Immutable
data class MdjGlassColors(
    val isDark: Boolean,
    val canvasBackground: Color,
    val canvasSecondary: Color,
    val glassSurface: Color,
    val glassSurfaceStrong: Color,
    val glassBorder: Color,
    val glassTopSheen: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val accent: Color,
    val secondaryAccent: Color,
    val secureBadge: Color,
    val warningBadge: Color,
    val danger: Color,
    val glowPrimary: Color,
    val glowSecondary: Color
)

private val DarkGlassColors = MdjGlassColors(
    isDark = true,
    canvasBackground = CharcoalBgDeep,
    canvasSecondary = CharcoalBgElevated,
    glassSurface = CharcoalGlassFill,
    glassSurfaceStrong = CharcoalGlassStrong,
    glassBorder = CharcoalGlassBorder,
    glassTopSheen = CharcoalGlassHighlight,
    textPrimary = CharcoalTextPrimary,
    textSecondary = CharcoalTextSecondary,
    accent = MdjCyan,
    secondaryAccent = MdjIndigo,
    secureBadge = MdjEmerald,
    warningBadge = MdjAmber,
    danger = MdjRose,
    glowPrimary = MdjCyan.copy(alpha = 0.16f),
    glowSecondary = MdjIndigo.copy(alpha = 0.14f)
)

private val LightGlassColors = MdjGlassColors(
    isDark = false,
    canvasBackground = PorcelainBgDeep,
    canvasSecondary = PorcelainBgElevated,
    glassSurface = PorcelainGlassFill,
    glassSurfaceStrong = PorcelainGlassStrong,
    glassBorder = PorcelainGlassBorder,
    glassTopSheen = PorcelainGlassHighlight,
    textPrimary = PorcelainTextPrimary,
    textSecondary = PorcelainTextSecondary,
    accent = MdjCyanDeep,
    secondaryAccent = MdjIndigoDeep,
    secureBadge = MdjEmeraldDeep,
    warningBadge = MdjAmber,
    danger = MdjRoseDeep,
    glowPrimary = MdjCyan.copy(alpha = 0.22f),
    glowSecondary = MdjIndigo.copy(alpha = 0.16f)
)

val LocalMdjGlassColors = staticCompositionLocalOf { DarkGlassColors }

private val DarkColorScheme = darkColorScheme(
    primary = MdjCyan,
    onPrimary = Color(0xFF041E2E),
    secondary = MdjIndigo,
    onSecondary = Color(0xFF0E102E),
    background = CharcoalBgDeep,
    onBackground = CharcoalTextPrimary,
    surface = CharcoalBgElevated,
    onSurface = CharcoalTextPrimary,
    surfaceVariant = Color(0xFF212936),
    onSurfaceVariant = CharcoalTextSecondary,
    error = MdjRose,
    onError = Color(0xFF2B0707),
    outline = CharcoalGlassBorder
)

private val LightColorScheme = lightColorScheme(
    primary = MdjCyanDeep,
    onPrimary = Color.White,
    secondary = MdjIndigoDeep,
    onSecondary = Color.White,
    background = PorcelainBgDeep,
    onBackground = PorcelainTextPrimary,
    surface = Color.White,
    onSurface = PorcelainTextPrimary,
    surfaceVariant = Color(0xFFE2E8F0),
    onSurfaceVariant = PorcelainTextSecondary,
    error = MdjRoseDeep,
    onError = Color.White,
    outline = PorcelainGlassBorder
)

private val MdjShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun MdjMiniBrowserTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val useDark = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> systemDark
    }

    val colorScheme = if (useDark) DarkColorScheme else LightColorScheme
    val glassColors = if (useDark) DarkGlassColors else LightGlassColors

    CompositionLocalProvider(LocalMdjGlassColors provides glassColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = MdjTypography,
            shapes = MdjShapes,
            content = content
        )
    }
}
