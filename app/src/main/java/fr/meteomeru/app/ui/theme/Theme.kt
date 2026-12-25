package fr.meteomeru.app.ui.theme

import android.app.Activity
import android.content.ContextWrapper
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import fr.meteomeru.app.util.AppLanguage
import fr.meteomeru.app.util.AppStrings
import fr.meteomeru.app.util.LocalAppLanguage
import fr.meteomeru.app.util.WeatherTerminologyMode
import fr.meteomeru.app.util.WeatherUnits
import fr.meteomeru.app.util.tr

@Immutable
data class ExtendedColors(
    val isDark: Boolean,
    val cardBackground: Color,
    val cardBorder: Color,
    val cardElevated: Color,
    val pillBackground: Color,
    val pillBorder: Color,
    val dialogBackground: Color,
    val dialogSurface: Color,
    val headerBackground: Color,
    val subtleSurface: Color,
    val subtleBorder: Color,
    val accentCyan: Color,
    val accentAmber: Color,
    val onCardPrimary: Color,
    val onCardSecondary: Color,
    val onCardMuted: Color,
    val trackBackground: Color
) {
    val textPrimary: Color get() = onCardPrimary
    val textSecondary: Color get() = onCardSecondary
    val textTertiary: Color get() = onCardMuted
    val divider: Color get() = subtleBorder
    val cardHighlight: Color get() = if (isDark) Color(0x14FFFFFF) else Color(0x33FFFFFF)
}

val DarkExtendedColors = ExtendedColors(
    isDark = true,
    cardBackground = GlassCardBackground,
    cardBorder = GlassCardBorder,
    cardElevated = GlassCardElevated,
    pillBackground = Color(0xE6131E32),
    pillBorder = Color(0x24FFFFFF),
    dialogBackground = Color(0xFF0F1E33),
    dialogSurface = Color(0xFF131F33),
    headerBackground = Color(0xFF0B111E),
    subtleSurface = Color(0x0DFFFFFF),
    subtleBorder = Color(0x1AFFFFFF),
    accentCyan = WeatherCyan,
    accentAmber = WeatherAmber,
    onCardPrimary = Color.White,
    onCardSecondary = Color(0xFFE2E8F0),
    onCardMuted = TextSecondaryDark,
    trackBackground = Color(0x1AFFFFFF)
)

val LightExtendedColors = ExtendedColors(
    isDark = false,
    cardBackground = GlassCardBackgroundLight,
    cardBorder = GlassCardBorderLight,
    cardElevated = GlassCardElevatedLight,
    pillBackground = GlassPillBackgroundLight,
    pillBorder = Color(0x260F172A),
    dialogBackground = Color(0xFFFFFFFF),
    dialogSurface = Color(0xFFF1F5F9),
    headerBackground = Color(0xF5F8FAFC),
    subtleSurface = Color(0x0F0F172A),
    subtleBorder = Color(0x1C0F172A),
    accentCyan = WeatherCyanLightMode,
    accentAmber = WeatherAmberLightMode,
    onCardPrimary = TextPrimaryLight,
    onCardSecondary = Color(0xFF334155),
    onCardMuted = TextSecondaryLight,
    trackBackground = Color(0x1F0F172A)
)

val LocalExtendedColors = staticCompositionLocalOf { DarkExtendedColors }
val LocalWeatherUnits = staticCompositionLocalOf { WeatherUnits() }
val LocalTerminologyMode = staticCompositionLocalOf { WeatherTerminologyMode.SIMPLE }

@Composable
fun isExpertTerminology(): Boolean = LocalTerminologyMode.current == WeatherTerminologyMode.EXPERT

@Composable
fun term(
    simpleFr: String,
    simpleEn: String,
    expertFr: String,
    expertEn: String
): String = if (isExpertTerminology()) tr(expertFr, expertEn) else tr(simpleFr, simpleEn)

private val DarkColorScheme = darkColorScheme(
    primary = WeatherCyan,
    onPrimary = Color(0xFF003544),
    primaryContainer = Color(0xFF004D63),
    onPrimaryContainer = Color(0xFFBCE9FF),
    secondary = WeatherAmber,
    onSecondary = Color(0xFF432C00),
    secondaryContainer = Color(0xFF604100),
    onSecondaryContainer = Color(0xFFFFDF9E),
    tertiary = WeatherCyanLight,
    background = WeatherNavyDark,
    onBackground = TextPrimaryDark,
    surface = WeatherSurfaceDark,
    onSurface = TextPrimaryDark,
    surfaceVariant = WeatherCardDark,
    onSurfaceVariant = TextSecondaryDark,
    outline = WeatherBorderDark,
    outlineVariant = WeatherCardElevated
)

private val LightColorScheme = lightColorScheme(
    primary = WeatherCyanLightMode,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFC7E8FF),
    onPrimaryContainer = Color(0xFF001E2B),
    secondary = WeatherAmberLightMode,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFDDB3),
    onSecondaryContainer = Color(0xFF2C1600),
    tertiary = Color(0xFF0369A1),
    background = Color(0xFFF1F5F9),
    onBackground = TextPrimaryLight,
    surface = WeatherCardLight,
    onSurface = TextPrimaryLight,
    surfaceVariant = Color(0xFFE2E8F0),
    onSurfaceVariant = TextSecondaryLight,
    outline = WeatherBorderLight,
    outlineVariant = Color(0xFFCBD5E1)
)

@Composable
fun MyApplicationTheme(
    darkTheme: Boolean = true,
    units: WeatherUnits = WeatherUnits(),
    language: AppLanguage = AppLanguage.FRENCH,
    terminologyMode: WeatherTerminologyMode = WeatherTerminologyMode.SIMPLE,
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val extendedColors = if (darkTheme) DarkExtendedColors else LightExtendedColors

    val view = LocalView.current
    if (!view.isInEditMode) {
        LaunchedEffect(darkTheme) {
            var ctx = view.context
            var activity: Activity? = null
            while (ctx is ContextWrapper) {
                if (ctx is Activity) {
                    activity = ctx
                    break
                }
                ctx = ctx.baseContext
            }
            val window = activity?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !darkTheme
                controller.isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    // Keep global AppStrings synchronized with the provided Compose theme language
    // so non-composable helpers/formatters and previews always match tr(...) output.
    SideEffect { AppStrings.currentLanguage = language }

    CompositionLocalProvider(
        LocalExtendedColors provides extendedColors,
        LocalWeatherUnits provides units,
        LocalAppLanguage provides language,
        LocalTerminologyMode provides terminologyMode
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            content = content
        )
    }
}
