package fr.meteomeru.app.ui.theme

import androidx.compose.ui.graphics.Color

// Primary Weather & Atmospheric Palette
val WeatherNavyDark = Color(0xFF090D16)
val WeatherSurfaceDark = Color(0xFF121B2A)
val WeatherCardDark = Color(0xFF192438)
val WeatherCardElevated = Color(0xFF22314D)
val WeatherBorderDark = Color(0xFF2E4064)

val WeatherCyan = Color(0xFF38BDF8)
val WeatherCyanLight = Color(0xFF7DD3FC)

val WeatherAmber = Color(0xFFF59E0B)

val TextPrimaryDark = Color(0xFFF8FAFC)
val TextSecondaryDark = Color(0xFFB4C4D8)

// Liquid Glassmorphism & Frosted Glass Palette (true translucent glass so 3D skies & clouds breathe through while preserving WCAG AA/AAA contrast)
val GlassCardBackground = Color(0xA6081222)
val GlassCardBorder = Color(0x42FFFFFF)
val GlassCardElevated = Color(0xB40E1C33)

// Light Theme Alternates (Crisp Frosted Glassmorphism)
val WeatherCardLight = Color(0xFFFFFFFF)
val WeatherBorderLight = Color(0xFFE2E8F0)
val TextPrimaryLight = Color(0xFF0F172A)
val TextSecondaryLight = Color(0xFF334155)
val GlassCardBackgroundLight = Color(0xC4F8FBFF)
val GlassCardBorderLight = Color(0x380F172A)
val GlassCardElevatedLight = Color(0xDCF8FAFC)
val GlassPillBackgroundLight = Color(0xC2FFFFFF)
val WeatherCyanLightMode = Color(0xFF0369A1)
val WeatherAmberLightMode = Color(0xFFB45309)

/**
 * Ensures accent and telemetry text/badge colors meet WCAG AA (>= 4.5:1) contrast
 * on bright Light-mode card surfaces while keeping Dark-mode neon accents intact.
 */
fun Color.readableOnSurface(isDark: Boolean): Color {
    if (isDark) return this
    return when (this.value) {
        Color(0xFFF59E0B).value,
        Color(0xFFFBBF24).value,
        Color(0xFFFACC15).value,
        Color(0xFFEAB308).value -> WeatherAmberLightMode
        Color(0xFF10B981).value,
        Color(0xFF22C55E).value -> Color(0xFF047857)
        Color(0xFF84CC16).value -> Color(0xFF4D7C0F)
        Color(0xFFFB923C).value,
        Color(0xFFF97316).value -> Color(0xFFC2410C)
        Color(0xFFEF4444).value -> Color(0xFFDC2626)
        Color(0xFF38BDF8).value,
        Color(0xFF06B6D4).value,
        Color(0xFF0284C7).value -> WeatherCyanLightMode
        Color(0xFF2DD4BF).value -> Color(0xFF0F766E)
        Color(0xFF60A5FA).value -> Color(0xFF1D4ED8)
        Color(0xFFC084FC).value -> Color(0xFF7E22CE)
        Color(0xFFA78BFA).value,
        Color(0xFF8B5CF6).value -> Color(0xFF6D28D9)
        Color(0xFFEC4899).value -> Color(0xFFBE185D)
        Color(0xFFA5B4FC).value,
        Color(0xFF818CF8).value -> Color(0xFF4338CA)
        Color(0xFF94A3B8).value -> Color(0xFF475569)
        else -> this
    }
}
