package com.thakku.assistant.ui.theme

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/**
 * CHRONOS AMOLED Dot-Matrix & Muted Lavender Bento Color System
 *
 * - True AMOLED Pitch Black background (#000000) for OLED battery efficiency on CMF Phone 1
 * - Matte Dark Charcoal Bento Surfaces (#121316) with 1dp hairline borders (#24262D)
 * - Muted Soft Lavender primary accent (#B8A9E8) with subtle translucent tint (#1F1B2E)
 * - Brushed Titanium Silver secondary accent (#D1D5DB / #9CA3AF)
 * - Zero neon glows, zero drop-shadow clutter, zero disco gradients
 */
object ThakkuColors {
    // Primary AMOLED & Bento Surfaces
    val AmoledBlack = Color(0xFF000000)         // True pitch black background
    val BentoSurface = Color(0xFF121316)        // Matte dark charcoal card surface
    val BentoSurfaceElevated = Color(0xFF181A20)// Slightly elevated matte modal/input surface
    val BentoBorder = Color(0xFF24262D)         // Subtle 1dp hairline border
    val BentoBorderSubtle = Color(0xFF1C1E24)   // Ultra-subtle divider border

    // Primary Accent: Muted Soft Lavender
    val MutedLavender = Color(0xFFB8A9E8)       // Active pills, active tab indicator, progress bars, primary approve buttons
    val MutedLavenderTint = Color(0xFF1F1B2E)   // Selected pill & active tab background tint
    val MutedLavenderBorder = Color(0x66B8A9E8) // Soft lavender hairline highlight

    // Secondary Accent: Brushed Titanium Silver
    val TitaniumSilver = Color(0xFFD1D5DB)      // Primary crisp metallic silver
    val TitaniumMuted = Color(0xFF9CA3AF)       // Inactive icons, secondary labels, metadata
    val SlateButton = Color(0xFF24262D)         // Secondary / Deny button surface

    // Semantic Status Accents (restrained, zero neon)
    val Amber = Color(0xFFE5B56E)               // Subtle amber warning/pending
    val CoralRed = Color(0xFFE87A75)            // Restrained coral error/kill-switch
    val SoftBlue = Color(0xFF93B7D8)            // Muted info tint
    val EmeraldMuted = Color(0xFF7EC8A4)        // Restrained healthy/connected indicator

    // Typography Scale
    val TextPrimary = Color(0xFFF3F4F6)         // Crisp readable off-white
    val TextSecondary = Color(0xFF9CA3AF)       // Brushed titanium muted text
    val TextMuted = Color(0xFF6B7280)           // Subtle hints, timestamps, inactive labels

    // Backward-compatible token mappings (keeps all existing screens & ChronosEngine compiling seamlessly)
    val DeepBlack = AmoledBlack
    val SecondaryBackground = Color(0xFF060708)
    val DeepBlackAlt = AmoledBlack
    val SmokyDark = Color(0xFF0A0B0D)
    val Charcoal = BentoSurface
    val CharcoalLight = BentoSurfaceElevated

    val DarkGlass = BentoSurface
    val MediumGlass = BentoBorder

    val GlassSurface = BentoSurface
    val GlassSurfaceHover = BentoSurfaceElevated
    val GlassSurfaceDark = Color(0xFF0E0F12)
    val GlassCard = BentoSurface
    val GlassCardActive = MutedLavenderTint
    val GlassOverlay = Color(0xE0000000)
    val GlassSpecular = BentoBorder
    val GlassBorder = BentoBorder
    val GlassBorderFaint = BentoBorderSubtle
    val GlassBorderStrong = MutedLavenderBorder

    val SilverAccent = TitaniumSilver
    val FrostedWhite = TextPrimary
    val WhiteTranslucent = Color(0x1FFFFFFF)

    val WhatsAppSilver = TitaniumSilver
    val WarmCream = TextPrimary

    val Sage = MutedLavender
    val SageLight = TextPrimary
    val SageGlow = MutedLavenderTint
    val SageDark = BentoBorder
    val SageContainer = MutedLavenderTint
    val WhatsAppGreen = MutedLavender
    val DeepGreen = BentoBorder
    val DeepGreenDark = BentoSurface
    val DeepGreenLight = BentoSurfaceElevated
    val CreamSurface = Color(0xFFFAF9F3)
    val CreamCard = Color(0xFFEBEBDC)
    val DarkBackground = AmoledBlack
    val DarkSurface = BentoSurface
    val DarkCard = BentoSurface
    val DarkBorder = BentoBorder
    val TextPrimaryDark = TextPrimary
    val TextSecondaryDark = TextSecondary

    // Clean matte hairline brush (replaces noisy specular glow gradients)
    val SpecularGlassBorderBrush: Brush
        get() = Brush.linearGradient(
            listOf(
                BentoBorder,
                BentoBorder
            )
        )

    // Neutral transparent brush (zero ambient disco haze on AMOLED)
    val AmbientGlowBrush: Brush
        get() = Brush.radialGradient(
            colors = listOf(
                Color.Transparent,
                Color.Transparent
            )
        )
}
