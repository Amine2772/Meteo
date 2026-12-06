package com.example.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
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
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.example.MainActivity
import com.example.data.local.AppDatabase
import com.example.data.model.CityLocation
import com.example.data.model.VigilanceLevel
import com.example.data.repository.WeatherRepository
import com.example.ui.util.WeatherFormatters
import com.example.util.CityFavoritesManager
import com.example.util.WeatherPreferencesManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Jetpack Glance Home Screen Widget for Météo Méru.
 * Displays live temperature, weather symbol, min/max, vigilance or Esches valley inversion alert,
 * with tap-to-open and tap-to-refresh actions.
 */
class MeteoMeruGlanceWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        WeatherPreferencesManager.init(context.applicationContext)
        val snapshot = WeatherWidgetUpdater.loadSnapshot(context.applicationContext)
        val units = WeatherPreferencesManager.unitsFlow.value

        provideContent {
            GlanceTheme {
                WidgetCardContent(snapshot = snapshot, units = units)
            }
        }
    }
}

@Composable
private fun WidgetCardContent(
    snapshot: WeatherWidgetSnapshot?,
    units: com.example.util.WeatherUnits
) {
    val bgPrimary = Color(0xFF0D1D38)
    val bgChip = Color(0xFF172D52)
    val accentCyan = Color(0xFF38BDF8)
    val textPrimary = Color(0xFFF8FAFC)
    val textSecondary = Color(0xFF94A3B8)

    Box(
        modifier = GlanceModifier
            .fillMaxSize()
            .cornerRadius(22.dp)
            .background(bgPrimary)
            .clickable(actionStartActivity<MainActivity>())
            .padding(14.dp)
    ) {
        if (snapshot == null) {
            Column(
                modifier = GlanceModifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "Météo Méru",
                    style = TextStyle(
                        color = ColorProvider(textPrimary),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )
                )
                Spacer(modifier = GlanceModifier.height(4.dp))
                Text(
                    text = "Ouvrir l'application pour synchroniser",
                    style = TextStyle(
                        color = ColorProvider(textSecondary),
                        fontSize = 12.sp
                    )
                )
            }
        } else {
            val tempStr = WeatherFormatters.formatTemperature(snapshot.temperatureC, units.temperature)
            val minStr = WeatherFormatters.formatTemperature(snapshot.minTempC, units.temperature)
            val maxStr = WeatherFormatters.formatTemperature(snapshot.maxTempC, units.temperature)
            val windStr = WeatherFormatters.formatWindSpeed(snapshot.windSpeedKmh, units.windSpeed)
            val symbol = weatherCodeToGlyph(snapshot.weatherCode, snapshot.isDay)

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
                                color = ColorProvider(textPrimary),
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            maxLines = 1
                        )
                        Text(
                            text = snapshot.conditionLabel,
                            style = TextStyle(
                                color = ColorProvider(accentCyan),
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
                            .clickable(actionRunCallback<RefreshWeatherWidgetAction>())
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "↻ ${snapshot.lastUpdated.ifBlank { "MAJ" }}",
                            style = TextStyle(
                                color = ColorProvider(accentCyan),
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
                            color = ColorProvider(textPrimary),
                            fontSize = 30.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        maxLines = 1
                    )
                    Spacer(modifier = GlanceModifier.width(12.dp))
                    Column {
                        Text(
                            text = "↓ $minStr  ↑ $maxStr",
                            style = TextStyle(
                                color = ColorProvider(textSecondary),
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium
                            ),
                            maxLines = 1
                        )
                        Text(
                            text = "Vent $windStr",
                            style = TextStyle(
                                color = ColorProvider(textSecondary),
                                fontSize = 11.sp
                            ),
                            maxLines = 1
                        )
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
                    val pillColor = when (alertLevel) {
                        VigilanceLevel.ROUGE -> Color(0xFFEF4444)
                        VigilanceLevel.ORANGE -> Color(0xFFF97316)
                        VigilanceLevel.JAUNE -> Color(0xFFEAB308)
                        VigilanceLevel.VERT -> Color(0xFF10B981)
                    }
                    Box(
                        modifier = GlanceModifier
                            .fillMaxWidth()
                            .cornerRadius(10.dp)
                            .background(pillColor.copy(alpha = 0.24f))
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = "⚠ ${snapshot.vigilanceLabel} • ${snapshot.department}",
                            style = TextStyle(
                                color = ColorProvider(pillColor),
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            maxLines = 1
                        )
                    }
                } else if (snapshot.isInversionActive) {
                    Spacer(modifier = GlanceModifier.height(6.dp))
                    Box(
                        modifier = GlanceModifier
                            .fillMaxWidth()
                            .cornerRadius(10.dp)
                            .background(Color(0x3338BDF8))
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = "🌫 ${snapshot.inversionHint}",
                            style = TextStyle(
                                color = ColorProvider(accentCyan),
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
                com.example.data.api.NetworkClient.initHttpCache(appCtx)
                val savedCities = CityFavoritesManager.getFavoriteCities(appCtx)
                val targetCity = savedCities.firstOrNull { it.isDefault } ?: CityLocation.MERU
                val savedSource = WeatherPreferencesManager.getWeatherSource(appCtx)
                val cacheDao = AppDatabase.getInstance(appCtx).weatherCacheDao()
                val repo = WeatherRepository(cacheDao = cacheDao)
                val report = repo.getWeatherForLocation(
                    location = targetCity,
                    source = savedSource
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
