package fr.meteomeru.app.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import fr.meteomeru.app.MainActivity
import fr.meteomeru.app.data.local.AppDatabase
import fr.meteomeru.app.data.model.VigilanceLevel
import fr.meteomeru.app.data.repository.WeatherRepository
import fr.meteomeru.app.ui.util.WeatherFormatters
import fr.meteomeru.app.util.AppStrings
import fr.meteomeru.app.util.AppThemeMode
import fr.meteomeru.app.util.CityFavoritesManager
import fr.meteomeru.app.util.WeatherPreferencesManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Responsive Jetpack Glance Home Screen Widget for Météo Méru.
 * Adapts across Compact (2x2), Medium (4x2), and Wide/Expanded (4x2+ / 4x3 with 4-hour forecast strip),
 * and honors Light / Dark / System theme settings dynamically.
 */
class MeteoMeruGlanceWidget : GlanceAppWidget() {

    companion object {
        private val COMPACT_SIZE = DpSize(140.dp, 90.dp)
        private val MEDIUM_SIZE = DpSize(240.dp, 110.dp)
        private val EXPANDED_SIZE = DpSize(260.dp, 155.dp)
    }

    override val sizeMode: SizeMode = SizeMode.Responsive(
        setOf(COMPACT_SIZE, MEDIUM_SIZE, EXPANDED_SIZE)
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val appCtx = context.applicationContext
        val initialSnapshot = withContext(Dispatchers.IO) {
            WeatherPreferencesManager.init(appCtx)
            WeatherWidgetUpdater.loadSnapshot(appCtx)
        }

        provideContent {
            // Observe live flows INSIDE provideContent so tapping ↻ or toggling theme/units
            // immediately recomposes during Glance's active 45s session without stale captured values
            val liveSnapshot by WeatherWidgetUpdater.snapshotFlow.collectAsState()
            val units by WeatherPreferencesManager.unitsFlow.collectAsState()
            val themeMode by WeatherPreferencesManager.themeModeFlow.collectAsState()
            val language by WeatherPreferencesManager.languageFlow.collectAsState()
            AppStrings.currentLanguage = language
            GlanceTheme {
                WidgetCardContent(
                    snapshot = liveSnapshot ?: initialSnapshot,
                    units = units,
                    themeMode = themeMode,
                    isEn = language.resolveIsEnglish()
                )
            }
        }
    }
}

private fun adaptiveColorProvider(
    themeMode: AppThemeMode,
    light: Color,
    dark: Color
): ColorProvider = when (themeMode) {
    AppThemeMode.LIGHT -> ColorProvider(light)
    AppThemeMode.DARK -> ColorProvider(dark)
    AppThemeMode.SYSTEM -> androidx.glance.color.ColorProvider(day = light, night = dark)
}

@Composable
private fun WidgetCardContent(
    snapshot: WeatherWidgetSnapshot?,
    units: fr.meteomeru.app.util.WeatherUnits,
    themeMode: AppThemeMode,
    isEn: Boolean
) {
    val size = LocalSize.current
    val isCompact = size.width < 220.dp
    val showHourlyStrip = size.width >= 240.dp && size.height >= 145.dp

    val bgPrimary = adaptiveColorProvider(themeMode, light = Color(0xFFF8FAFC), dark = Color(0xFF0D1D38))
    val bgChip = adaptiveColorProvider(themeMode, light = Color(0xFFE2E8F0), dark = Color(0xFF172D52))
    val accentCyan = adaptiveColorProvider(themeMode, light = Color(0xFF0284C7), dark = Color(0xFF38BDF8))
    val textPrimary = adaptiveColorProvider(themeMode, light = Color(0xFF0F172A), dark = Color(0xFFF8FAFC))
    val textSecondary = adaptiveColorProvider(themeMode, light = Color(0xFF475569), dark = Color(0xFF94A3B8))

    val openAction = if (snapshot?.cityId?.isNotBlank() == true) {
        actionStartActivity<MainActivity>(
            actionParametersOf(
                androidx.glance.action.ActionParameters.Key<String>(
                    fr.meteomeru.app.util.AppNavigationBus.EXTRA_OPEN_CITY_ID
                ) to snapshot.cityId
            )
        )
    } else {
        actionStartActivity<MainActivity>()
    }

    Box(
        modifier = GlanceModifier
            .fillMaxSize()
            .cornerRadius(22.dp)
            .background(bgPrimary)
            .clickable(openAction)
            .padding(if (isCompact) 11.dp else 14.dp)
    ) {
        if (snapshot == null) {
            Column(
                modifier = GlanceModifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = AppStrings.appName,
                    style = TextStyle(
                        color = textPrimary,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                )
                Spacer(modifier = GlanceModifier.height(4.dp))
                Text(
                    text = AppStrings.tr("Ouvrir l'app pour synchroniser", "Open the app to sync"),
                    style = TextStyle(
                        color = textSecondary,
                        fontSize = 11.5.sp
                    )
                )
            }
        } else {
            val tempStr = WeatherFormatters.formatTemperature(snapshot.temperatureC, units.temperature)
            val minStr = WeatherFormatters.formatTemperature(snapshot.minTempC, units.temperature, showUnitSymbol = false)
            val maxStr = WeatherFormatters.formatTemperature(snapshot.maxTempC, units.temperature, showUnitSymbol = false)
            val windStr = WeatherFormatters.formatWindSpeed(snapshot.windSpeedKmh, units.windSpeed)
            val symbol = weatherCodeToGlyph(snapshot.weatherCode, snapshot.isDay)

            if (isCompact) {
                // Compact 2x2 Layout
                Column(
                    modifier = GlanceModifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = GlanceModifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = snapshot.cityName,
                            style = TextStyle(
                                color = textPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            maxLines = 1,
                            modifier = GlanceModifier.defaultWeight()
                        )
                        Box(
                            modifier = GlanceModifier
                                .cornerRadius(8.dp)
                                .background(bgChip)
                                .semantics { contentDescription = AppStrings.tr("Actualiser la météo", "Refresh weather") }
                                .clickable(actionRunCallback<RefreshWeatherWidgetAction>())
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "↻",
                                style = TextStyle(
                                    color = accentCyan,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            )
                        }
                    }
                    Spacer(modifier = GlanceModifier.height(4.dp))
                    Text(
                        text = "$symbol $tempStr",
                        style = TextStyle(
                            color = textPrimary,
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        maxLines = 1
                    )
                    Spacer(modifier = GlanceModifier.height(2.dp))
                    Text(
                        text = "↓$minStr ↑$maxStr • ${WeatherFormatters.getWeatherDescription(snapshot.weatherCode, snapshot.isDay)}",
                        style = TextStyle(
                            color = textSecondary,
                            fontSize = 10.5.sp
                        ),
                        maxLines = 1
                    )
                }
            } else {
                // Medium (4x2) & Expanded (4x2+ / 4x3 with 4-hour forecast strip)
                Column(
                    modifier = GlanceModifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Top Row: City Name & Refresh Trigger
                    Row(
                        modifier = GlanceModifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = GlanceModifier.defaultWeight()) {
                            Text(
                                text = snapshot.cityName,
                                style = TextStyle(
                                    color = textPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                maxLines = 1
                            )
                            Text(
                                text = WeatherFormatters.getWeatherDescription(snapshot.weatherCode, snapshot.isDay),
                                style = TextStyle(
                                    color = accentCyan,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Medium
                                ),
                                maxLines = 1
                            )
                        }

                        Box(
                            modifier = GlanceModifier
                                .cornerRadius(12.dp)
                                .background(bgChip)
                                .semantics { contentDescription = if (isEn) "Refresh weather" else "Actualiser la météo" }
                                .clickable(actionRunCallback<RefreshWeatherWidgetAction>())
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            val updatedDisplay = snapshot.lastUpdated
                                .takeIf { it.isNotBlank() }
                                ?.let { WeatherFormatters.formatLocalizedClock(it, isEn) }
                                ?: if (isEn) "UPD" else "MAJ"
                            Text(
                                text = "↻ $updatedDisplay",
                                style = TextStyle(
                                    color = accentCyan,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                maxLines = 1
                            )
                        }
                    }

                    Spacer(modifier = GlanceModifier.height(6.dp))

                    // Center Row: Hero Temp + Min/Max + Wind
                    Row(
                        modifier = GlanceModifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "$symbol $tempStr",
                            style = TextStyle(
                                color = textPrimary,
                                fontSize = 28.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            maxLines = 1
                        )
                        Spacer(modifier = GlanceModifier.width(12.dp))
                        Column {
                            Text(
                                text = "↓ $minStr  ↑ $maxStr",
                                style = TextStyle(
                                    color = textSecondary,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Medium
                                ),
                                maxLines = 1
                            )
                            Text(
                                text = AppStrings.tr("Vent $windStr", "Wind $windStr"),
                                style = TextStyle(
                                    color = textSecondary,
                                    fontSize = 11.sp
                                ),
                                maxLines = 1
                            )
                        }
                    }

                    // Optional 4-hour forecast strip on wider/taller widgets
                    if (showHourlyStrip && snapshot.nextHours.isNotEmpty()) {
                        Spacer(modifier = GlanceModifier.height(8.dp))
                        Row(
                            modifier = GlanceModifier
                                .fillMaxWidth()
                                .cornerRadius(12.dp)
                                .background(bgChip)
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            snapshot.nextHours.take(4).forEach { slot ->
                                val slotTemp = WeatherFormatters.formatTemperature(slot.tempC, units.temperature, showUnitSymbol = false)
                                val slotGlyph = weatherCodeToGlyph(slot.weatherCode, slot.isDay)
                                Column(
                                    modifier = GlanceModifier.defaultWeight(),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = WeatherFormatters.formatLocalizedHour(slot.hourLabel, isEn),
                                        style = TextStyle(
                                            color = textSecondary,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Medium
                                        ),
                                        maxLines = 1
                                    )
                                    Text(
                                        text = "$slotGlyph $slotTemp",
                                        style = TextStyle(
                                            color = textPrimary,
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        maxLines = 1
                                    )
                                    if (slot.precipProb >= 20) {
                                        Text(
                                            text = "💧${slot.precipProb}%",
                                            style = TextStyle(
                                                color = accentCyan,
                                                fontSize = 9.5.sp,
                                                fontWeight = FontWeight.Bold
                                            ),
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Bottom Alert / Inversion Pill (if active)
                    val alertLevel = try {
                        VigilanceLevel.valueOf(snapshot.vigilanceLevelName)
                    } catch (_: Exception) {
                        VigilanceLevel.VERT
                    }

                    if (alertLevel != VigilanceLevel.VERT && snapshot.vigilanceLabel.isNotBlank()) {
                        Spacer(modifier = GlanceModifier.height(6.dp))
                        val pillBgColor = when (alertLevel) {
                            VigilanceLevel.ROUGE -> Color(0xFFEF4444)
                            VigilanceLevel.ORANGE -> Color(0xFFF97316)
                            VigilanceLevel.JAUNE -> Color(0xFFD97706)
                            VigilanceLevel.VERT -> Color(0xFF10B981)
                        }
                        val pillTextColor = when (alertLevel) {
                            VigilanceLevel.ROUGE -> adaptiveColorProvider(themeMode, light = Color(0xFFB91C1C), dark = Color(0xFFFCA5A5))
                            VigilanceLevel.ORANGE -> adaptiveColorProvider(themeMode, light = Color(0xFFC2410C), dark = Color(0xFFFDBA74))
                            VigilanceLevel.JAUNE -> adaptiveColorProvider(themeMode, light = Color(0xFFB45309), dark = Color(0xFFFDE047))
                            VigilanceLevel.VERT -> adaptiveColorProvider(themeMode, light = Color(0xFF047857), dark = Color(0xFF6EE7B7))
                        }
                        Box(
                            modifier = GlanceModifier
                                .fillMaxWidth()
                                .cornerRadius(10.dp)
                                .background(pillBgColor.copy(alpha = 0.22f))
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = "⚠ ${alertLevel.localizedShortTitle()} • ${snapshot.department}",
                                style = TextStyle(
                                    color = pillTextColor,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                maxLines = 1
                            )
                        }
                    } else if (snapshot.isInversionActive && !showHourlyStrip) {
                        Spacer(modifier = GlanceModifier.height(6.dp))
                        Box(
                            modifier = GlanceModifier
                                .fillMaxWidth()
                                .cornerRadius(10.dp)
                                .background(bgChip)
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = "🌫 ${snapshot.inversionHint}",
                                style = TextStyle(
                                    color = accentCyan,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Medium
                                ),
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun weatherCodeToGlyph(code: Int, isDay: Boolean): String = when (code) {
    0 -> if (isDay) "☀" else "🌙"
    1, 2 -> if (isDay) "⛅" else "☁"
    3 -> "☁"
    45, 48 -> "🌫"
    51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 80, 81, 82 -> "🌧"
    71, 73, 75, 77, 85, 86 -> "❄"
    95, 96, 99 -> "⛈"
    else -> if (isDay) "⛅" else "🌙"
}

class RefreshWeatherWidgetAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        withContext(Dispatchers.IO) {
            try {
                val appCtx = context.applicationContext
                fr.meteomeru.app.data.api.NetworkClient.initHttpCache(appCtx)
                val savedCities = CityFavoritesManager.getFavoriteCities(appCtx)
                val preferredCityId = WeatherPreferencesManager.getWidgetAlertCityId(appCtx)
                val targetCity = WeatherPreferencesManager.resolveWidgetTargetCity(savedCities, preferredCityId)
                val savedSource = WeatherPreferencesManager.getWeatherSource(appCtx)
                val cacheDao = AppDatabase.getInstance(appCtx).weatherCacheDao()
                val repo = WeatherRepository(cacheDao = cacheDao)
                val report = repo.getWeatherForLocation(
                    location = targetCity,
                    source = savedSource,
                    forceRefresh = true,
                    includeAuxiliaryTelemetry = false
                )
                WeatherWidgetUpdater.saveAndRefreshWidgetNow(appCtx, targetCity, report)
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (_: Exception) {
                MeteoMeruGlanceWidget().updateAll(context.applicationContext)
            }
        }
    }
}
