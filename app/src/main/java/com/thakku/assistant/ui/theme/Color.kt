package com.thakku.assistant.ui.theme

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/**
 * THAKKU Monochrome Frosted Glass Color System
 * Pure black canvas (#020304) + smoky charcoal/grey glass (#17191D, #292C31) + translucent frosted white highlights
 */
object ThakkuColors {
    // Pure Black Canvas & Atmospheric Backgrounds
    val DeepBlack = Color(0xFF020304)       // Primary pure black background
    val SecondaryBackground = Color(0xFF08090B) // Secondary subtle background
    val DeepBlackAlt = Color(0xFF060709)    // Alternate dark backdrop
    val SmokyDark = Color(0xFF0C0E11)       // Subtle elevated dark tone
    val Charcoal = Color(0xFF121418)        // Deep charcoal tone
    val CharcoalLight = Color(0xFF1E2126)   // Secondary dark tone

    // Monochrome Glass Tints
    val DarkGlass = Color(0xFF17191D)       // Approved dark glass (#17191D)
    val MediumGlass = Color(0xFF292C31)     // Approved medium glass (#292C31)

    // Frosted Glass Surfaces (Translucent layered depth)
    val GlassSurface = Color(0xCC17191D)        // Base glass surface (80% opacity #17191D)
    val GlassSurfaceHover = Color(0xE622262D)   // Interactive active surface (90% opacity)
    val GlassSurfaceDark = Color(0xF2101215)    // High-contrast deep glass (95% opacity)
    val GlassCard = Color(0xB31C1E23)           // Card glass surface (70% opacity)
    val GlassCardActive = Color(0xD9292C31)     // Selected card glass (85% opacity #292C31)
    val GlassOverlay = Color(0xB3020304)        // Dimming overlay behind modals
    val GlassSpecular = Color(0x4DFFFFFF)       // Specular edge highlight (30% white)
    val GlassBorder = Color(0x29FFFFFF)         // Subtle translucent white glass border (16%)
    val GlassBorderFaint = Color(0x14FFFFFF)    // Faint white glass border (8%)
    val GlassBorderStrong = Color(0x59FFFFFF)   // Prominent white glass highlight (35%)

    // Monochrome Highlights & Accents
    val SilverAccent = Color(0xFFE2E4E9)    // Crisp silver accent
    val FrostedWhite = Color(0xFFF5F5F5)    // Pure frosted white highlight
    val WhiteTranslucent = Color(0x33FFFFFF)// 20% translucent white highlight

    // Status Accents (Distinguishable using contrast, icons, and soft alerts)
    val WhatsAppSilver = Color(0xFFE2E4E9)  // Clean monochrome WhatsApp indicator
    val Amber = Color(0xFFE5B56E)           // Warm amber warning/working
    val CoralRed = Color(0xFFE87A75)        // Soft coral error/killed state
    val SoftBlue = Color(0xFF8EB5D6)        // Soft blue information/listening
    val WarmCream = Color(0xFFF5F5F5)       // Frosted text light

    // Typography & Content (Approved monochrome scale)
    val TextPrimary = Color(0xFFF5F5F5)     // #F5F5F5 - Primary crisp white text
    val TextSecondary = Color(0xFFB9BBC0)   // #B9BBC0 - Secondary silver-gray text
    val TextMuted = Color(0xFF858990)       // #858990 - Muted smoky grey for timestamps/hints

    // Backward-compatible monochrome aliases (Erasing all green completely)
    val Sage = SilverAccent                 // Mapped to crisp silver
    val SageLight = Color(0xFFFFFFFF)       // Mapped to pure white
    val SageGlow = Color(0x33FFFFFF)        // Mapped to frosted white glow
    val SageDark = Color(0xFF3A3D44)        // Mapped to medium smoky charcoal
    val SageContainer = MediumGlass         // Mapped to #292C31
    val WhatsAppGreen = SilverAccent        // Replaced with monochrome silver
    val DeepGreen = MediumGlass             // Replaced with medium glass charcoal
    val DeepGreenDark = DarkGlass           // Replaced with dark glass charcoal
    val DeepGreenLight = Color(0xFF383C44)  // Replaced with lighter charcoal
    val CreamSurface = Color(0xFFFAF9F3)
    val CreamCard = Color(0xFFEBEBDC)
    val DarkBackground = DeepBlack
    val DarkSurface = GlassSurface
    val DarkCard = GlassCard
    val DarkBorder = GlassBorder
    val TextPrimaryDark = TextPrimary
    val TextSecondaryDark = TextSecondary

    // Standard specular border gradient for premium monochrome glass
    val SpecularGlassBorderBrush: Brush
        get() = Brush.linearGradient(
            listOf(
                Color(0x59FFFFFF),
                Color(0x1AFFFFFF),
                Color(0x0AFFFFFF),
                Color(0x2EFFFFFF)
            )
        )

    // Diffused frosted ambient glow gradient
    val AmbientGlowBrush: Brush
        get() = Brush.radialGradient(
            colors = listOf(
                Color(0x1FFFFFFF),
                Color(0x0AFFFFFF),
                Color.Transparent
            )
        )
}
