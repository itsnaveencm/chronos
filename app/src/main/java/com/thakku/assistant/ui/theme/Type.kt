package com.thakku.assistant.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.R

/**
 * Bundled local Google Fonts (installed via font-util into res/font/):
 * - dotgothic16.ttf (also exposed via res/font/dot_matrix.xml): Authentic dot-matrix display font
 *   for all clock readouts, timers, section headers, and status tags.
 * - plus_jakarta_sans.ttf: Clean geometric sans-serif for readable body copy, email digests, and controls.
 * - jetbrains_mono.ttf: Precision monospace for identifiers, diagnostic telemetry, and logs.
 */
val DotMatrixFontFamily = FontFamily(
    Font(R.font.dotgothic16, FontWeight.Normal),
    Font(R.font.dotgothic16, FontWeight.Medium),
    Font(R.font.dotgothic16, FontWeight.SemiBold),
    Font(R.font.dotgothic16, FontWeight.Bold)
)

val GeometricSansFontFamily = FontFamily(
    Font(R.font.plus_jakarta_sans, FontWeight.Normal),
    Font(R.font.plus_jakarta_sans, FontWeight.Medium),
    Font(R.font.plus_jakarta_sans, FontWeight.SemiBold),
    Font(R.font.plus_jakarta_sans, FontWeight.Bold)
)

val ChronosMonoFontFamily = FontFamily(
    Font(R.font.jetbrains_mono, FontWeight.Normal),
    Font(R.font.jetbrains_mono, FontWeight.Medium),
    Font(R.font.jetbrains_mono, FontWeight.Bold)
)

/**
 * Material 3 Typography Theme Override applying DotMatrixFontFamily across all
 * clock readouts (displayLarge/displayMedium/displaySmall) and section/page/card headers
 * (headlineLarge/headlineMedium/headlineSmall/titleSmall), while keeping body copy crisp in
 * GeometricSansFontFamily.
 */
val ChronosTypographyOverride = Typography(
    // Large hero digital clock readout
    displayLarge = TextStyle(
        fontFamily = DotMatrixFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 44.sp,
        lineHeight = 50.sp,
        letterSpacing = 2.sp,
        fontFeatureSettings = "tnum"
    ),
    // Secondary clock / large metric readout
    displayMedium = TextStyle(
        fontFamily = DotMatrixFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        letterSpacing = 1.4.sp,
        fontFeatureSettings = "tnum"
    ),
    // Compact alarm / schedule / timer clock readout
    displaySmall = TextStyle(
        fontFamily = DotMatrixFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        letterSpacing = 1.2.sp,
        fontFeatureSettings = "tnum"
    ),
    // Primary Hub headers (COMMAND, CHANNELS, VAULT)
    headlineLarge = TextStyle(
        fontFamily = DotMatrixFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = 2.2.sp
    ),
    // Page, Control Room, and Modal headers
    headlineMedium = TextStyle(
        fontFamily = DotMatrixFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 18.sp,
        lineHeight = 24.sp,
        letterSpacing = 1.6.sp
    ),
    // Section headers across hubs, accordions, lists, and settings
    headlineSmall = TextStyle(
        fontFamily = DotMatrixFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        letterSpacing = 1.8.sp
    ),
    // Bento card & subsection titles
    titleSmall = TextStyle(
        fontFamily = DotMatrixFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 11.5.sp,
        lineHeight = 15.sp,
        letterSpacing = 1.6.sp
    ),
    // Readable geometric sans-serif for card item titles & body content
    titleLarge = TextStyle(
        fontFamily = GeometricSansFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 24.sp
    ),
    titleMedium = TextStyle(
        fontFamily = GeometricSansFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 15.5.sp,
        lineHeight = 22.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = GeometricSansFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.5.sp,
        lineHeight = 21.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = GeometricSansFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 13.5.sp,
        lineHeight = 19.sp
    ),
    bodySmall = TextStyle(
        fontFamily = GeometricSansFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 17.sp
    ),
    labelLarge = TextStyle(
        fontFamily = GeometricSansFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 18.sp
    ),
    labelMedium = TextStyle(
        fontFamily = GeometricSansFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 11.5.sp,
        lineHeight = 16.sp
    ),
    labelSmall = TextStyle(
        fontFamily = GeometricSansFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 10.5.sp,
        lineHeight = 14.sp
    )
)

/**
 * Extended semantic Dot-Matrix Typography provided through LocalChronosTypography
 * inside ThakkuTheme for specialized clock and section readout roles.
 */
@Immutable
data class ChronosDotMatrixTypography(
    val clockHero: TextStyle,
    val clockMedium: TextStyle,
    val clockCompact: TextStyle,
    val statusSubtitle: TextStyle,
    val pageHeader: TextStyle,
    val sectionHeader: TextStyle,
    val cardHeader: TextStyle,
    val bigMetric: TextStyle
) {
    companion object {
        val Default = ChronosDotMatrixTypography(
            clockHero = ChronosTypographyOverride.displayLarge.copy(color = ThakkuColors.TextPrimary),
            clockMedium = ChronosTypographyOverride.displayMedium.copy(color = ThakkuColors.TextPrimary),
            clockCompact = ChronosTypographyOverride.displaySmall.copy(color = ThakkuColors.TextPrimary),
            statusSubtitle = TextStyle(
                fontFamily = DotMatrixFontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                letterSpacing = 2.4.sp,
                color = ThakkuColors.MutedLavender
            ),
            pageHeader = ChronosTypographyOverride.headlineMedium.copy(color = ThakkuColors.TextPrimary),
            sectionHeader = ChronosTypographyOverride.headlineSmall.copy(color = ThakkuColors.TitaniumSilver),
            cardHeader = ChronosTypographyOverride.titleSmall.copy(color = ThakkuColors.TitaniumMuted),
            bigMetric = ChronosTypographyOverride.displayMedium.copy(
                fontSize = 26.sp,
                lineHeight = 30.sp,
                letterSpacing = 1.sp,
                color = ThakkuColors.TextPrimary
            )
        )
    }
}

val LocalChronosTypography = staticCompositionLocalOf { ChronosDotMatrixTypography.Default }

/**
 * Dedicated Dot-Matrix & Bento text styles backed by ChronosTypographyOverride
 * for direct access across screens and components.
 */
object ChronosTextStyles {
    val dotClock: TextStyle = ChronosDotMatrixTypography.Default.clockHero
    val dotClockCompact: TextStyle = ChronosDotMatrixTypography.Default.clockCompact
    val dotStatusSubtitle: TextStyle = ChronosDotMatrixTypography.Default.statusSubtitle
    val dotSectionHeader: TextStyle = ChronosDotMatrixTypography.Default.sectionHeader
    val dotCardTitle: TextStyle = ChronosDotMatrixTypography.Default.cardHeader
    val dotBigMetric: TextStyle = ChronosDotMatrixTypography.Default.bigMetric
}

/**
 * Default Material 3 Typography alias pointing to the CHRONOS Dot-Matrix Typography override.
 */
val Typography: Typography = ChronosTypographyOverride
