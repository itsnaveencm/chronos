package com.thakku.assistant.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * Pure Monochrome Frosted Glass Material 3 Theme
 * Pure black background (#020304), smoky charcoal/grey glass surfaces, and translucent white/silver highlights.
 */
private val MonochromeFrostedGlassColorScheme = darkColorScheme(
    primary = ThakkuColors.SilverAccent,
    onPrimary = ThakkuColors.DeepBlack,
    primaryContainer = ThakkuColors.MediumGlass,
    onPrimaryContainer = ThakkuColors.TextPrimary,
    secondary = Color.White,
    onSecondary = ThakkuColors.DeepBlack,
    secondaryContainer = ThakkuColors.CharcoalLight,
    onSecondaryContainer = ThakkuColors.TextPrimary,
    tertiary = ThakkuColors.TextSecondary,
    onTertiary = ThakkuColors.DeepBlack,
    background = ThakkuColors.DeepBlack,
    onBackground = ThakkuColors.TextPrimary,
    surface = ThakkuColors.GlassSurface,
    onSurface = ThakkuColors.TextPrimary,
    surfaceVariant = ThakkuColors.GlassCard,
    onSurfaceVariant = ThakkuColors.TextSecondary,
    outline = ThakkuColors.GlassBorder,
    outlineVariant = ThakkuColors.GlassBorderFaint,
    error = ThakkuColors.CoralRed,
    onError = Color.White
)

@Composable
fun ThakkuTheme(
    darkTheme: Boolean = true, // Always enforce premium monochrome frosted-glass dark theme
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = MonochromeFrostedGlassColorScheme,
        typography = Typography,
        content = content
    )
}
