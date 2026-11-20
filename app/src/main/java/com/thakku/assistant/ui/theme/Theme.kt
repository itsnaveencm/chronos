package com.thakku.assistant.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable

/**
 * CHRONOS AMOLED Dot-Matrix & Muted Lavender Bento Material 3 Theme.
 * Enforces pure pitch-black AMOLED background (#000000), matte charcoal surfaces (#121316),
 * hairline borders (#24262D), muted soft lavender accent (#B8A9E8), and applies
 * ChronosTypographyOverride (Dot-Matrix font) to all section headers and clock readouts.
 */
private val ChronosAmoledBentoColorScheme = darkColorScheme(
    primary = ThakkuColors.MutedLavender,
    onPrimary = ThakkuColors.AmoledBlack,
    primaryContainer = ThakkuColors.MutedLavenderTint,
    onPrimaryContainer = ThakkuColors.MutedLavender,
    secondary = ThakkuColors.TitaniumSilver,
    onSecondary = ThakkuColors.AmoledBlack,
    secondaryContainer = ThakkuColors.BentoSurfaceElevated,
    onSecondaryContainer = ThakkuColors.TextPrimary,
    tertiary = ThakkuColors.TitaniumMuted,
    onTertiary = ThakkuColors.AmoledBlack,
    background = ThakkuColors.AmoledBlack,
    onBackground = ThakkuColors.TextPrimary,
    surface = ThakkuColors.BentoSurface,
    onSurface = ThakkuColors.TextPrimary,
    surfaceVariant = ThakkuColors.BentoSurfaceElevated,
    onSurfaceVariant = ThakkuColors.TitaniumMuted,
    outline = ThakkuColors.BentoBorder,
    outlineVariant = ThakkuColors.BentoBorderSubtle,
    error = ThakkuColors.CoralRed,
    onError = ThakkuColors.AmoledBlack
)

/**
 * Convenience accessor for CHRONOS extended Dot-Matrix typography tokens inside ThakkuTheme.
 */
object ChronosTheme {
    val typography: ChronosDotMatrixTypography
        @Composable
        @ReadOnlyComposable
        get() = LocalChronosTypography.current
}

@Composable
fun ThakkuTheme(
    darkTheme: Boolean = true,
    dynamicColor: Boolean = false,
    typography: Typography = ChronosTypographyOverride,
    dotMatrixTypography: ChronosDotMatrixTypography = ChronosDotMatrixTypography.Default,
    content: @Composable () -> Unit
) {
    CompositionLocalProvider(LocalChronosTypography provides dotMatrixTypography) {
        MaterialTheme(
            colorScheme = ChronosAmoledBentoColorScheme,
            typography = typography,
            content = content
        )
    }
}
