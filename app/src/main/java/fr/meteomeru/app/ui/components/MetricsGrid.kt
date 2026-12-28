package fr.meteomeru.app.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.DeviceThermostat
import androidx.compose.material.icons.rounded.FilterDrama
import androidx.compose.material.icons.rounded.Opacity
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.meteomeru.app.data.model.AirQuality
import fr.meteomeru.app.data.model.CurrentConditions
import fr.meteomeru.app.data.model.DailyForecast
import fr.meteomeru.app.data.model.HourlyForecast
import fr.meteomeru.app.data.model.WeatherSource
import fr.meteomeru.app.ui.theme.LocalExtendedColors
import fr.meteomeru.app.ui.theme.LocalWeatherUnits
import fr.meteomeru.app.ui.theme.isExpertTerminology
import fr.meteomeru.app.ui.theme.term
import fr.meteomeru.app.ui.util.IosMotion
import fr.meteomeru.app.ui.util.WeatherFormatters
import fr.meteomeru.app.ui.util.liquidGlassCard
import fr.meteomeru.app.util.AppStrings
import fr.meteomeru.app.util.LocalBarometerSensorHelper
import fr.meteomeru.app.util.isEnglish
import fr.meteomeru.app.util.tr
import java.util.Locale
import kotlin.math.roundToInt

@androidx.compose.runtime.Immutable
private data class DewPointMetrics(
    val difference: Double,
    val statusText: String,
    val color: Color,
    val subtitle: String
)

@Composable
fun MetricsWindSection(
    current: CurrentConditions,
    hourly: List<HourlyForecast>,
    activeSource: WeatherSource = WeatherSource.AROME_HD,
    timeTravelLabel: String? = null,
    modifier: Modifier = Modifier
) {
    val nextHoursRainSum = remember(hourly) {
        val slice24 = if (hourly.size <= 24) hourly else hourly.take(24)
        slice24.sumOf { if (it.precipitationAmount.isFinite()) it.precipitationAmount else 0.0 }
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("metrics_grid"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        val ext = LocalExtendedColors.current
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = tr("Indicateurs Météo & Atmosphère", "Weather & Atmosphere Metrics"),
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.3.sp
                ),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            if (timeTravelLabel != null) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(ext.accentCyan.copy(alpha = 0.16f))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                        .testTag("metrics_time_travel_badge")
                ) {
                    Text(
                        text = "⏱ $timeTravelLabel",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp
                        ),
                        color = ext.accentCyan,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        MetricCard(
            title = tr("Vent & Rafales (${activeSource.localizedShortName()})", "Wind & Gusts (${activeSource.localizedShortName()})"),
            icon = Icons.Rounded.Air,
            accentColor = ext.accentCyan,
            modifier = Modifier.testTag("wind_metric_card")
        ) {
            WindCompassView(
                degrees = current.windDirection,
                speedKmh = current.windSpeed,
                gustsKmh = current.windGusts,
                hourly = hourly,
                temperature = current.temperature,
                precipitation = current.precipitation,
                rain24hSum = nextHoursRainSum,
                dewPoint = current.dewPoint,
                isDirectionAvailable = current.isWindDirectionAvailable
            )
        }
    }
}

@Composable
fun MetricsPrecipHumidityRow(
    current: CurrentConditions,
    hourly: List<HourlyForecast>,
    modifier: Modifier = Modifier,
    isLocalGpsCity: Boolean = false
) {
    val units = LocalWeatherUnits.current
    val ext = LocalExtendedColors.current
    val isEn = isEnglish()
    val isExpert = isExpertTerminology()
    val localBaro = if (isLocalGpsCity) {
        LocalBarometerSensorHelper.readingFlow.collectAsStateWithLifecycle().value
    } else {
        null
    }

    val hourlyMetrics24h = remember(hourly) {
        val slice24 = if (hourly.size <= 24) hourly else hourly.take(24)
        Triple(
            slice24.maxOfOrNull { it.precipitationProbability } ?: 0,
            slice24.firstOrNull()?.precipitationProbability ?: 0,
            slice24.sumOf { if (it.precipitationAmount.isFinite()) it.precipitationAmount else 0.0 }
        )
    }
    val (max24hPrecipProb, currentPrecipProb, nextHoursRainSum) = hourlyMetrics24h

    val rainAccent = if (ext.isDark) Color(0xFF60A5FA) else Color(0xFF2563EB)
    val humidityAccent = if (ext.isDark) Color(0xFF2DD4BF) else Color(0xFF0D9488)
    val emeraldAccent = if (ext.isDark) Color(0xFF34D399) else Color(0xFF059669)

    val (rainBadgeLabel, rainBadgeColor) = remember(current.weatherCode, current.precipitation, nextHoursRainSum, max24hPrecipProb, ext.isDark, isEn) {
        val isStorm = current.weatherCode in 95..99
        val isFreezing = current.weatherCode in 56..57 || current.weatherCode in 66..67
        val isSnow = current.weatherCode in 71..77 || current.weatherCode in 85..86
        when {
            isStorm -> AppStrings.tr("Orage actif • Rafales & averses", "Active storm • Gusts & showers") to ext.accentAmber
            isFreezing -> AppStrings.tr("Pluie verglaçante • Sol glissant", "Freezing rain • Slippery roads") to ext.accentAmber
            isSnow && (current.precipitation >= 0.1 || nextHoursRainSum >= 0.3) -> AppStrings.tr("Chute de neige • Sol glissant", "Snowfall • Slippery ground") to ext.accentCyan
            isSnow -> AppStrings.tr("Risque de neige (24h)", "Snow risk (24h)") to ext.accentCyan
            nextHoursRainSum >= 12.0 && current.precipitation >= 0.1 -> AppStrings.tr("Pluie continue • Cumul élevé", "Continuous rain • High total") to ext.accentCyan
            nextHoursRainSum >= 12.0 -> AppStrings.tr("Pluie marquée • Cumul élevé", "Heavy rain • High total") to ext.accentCyan
            current.precipitation >= 1.5 || nextHoursRainSum >= 5.0 -> AppStrings.tr("Pluie modérée • Chaussée humide", "Moderate rain • Wet roads") to ext.accentCyan
            current.precipitation >= 0.1 || nextHoursRainSum >= 0.5 -> AppStrings.tr("Pluie faible • Averses", "Light rain • Showers") to rainAccent
            max24hPrecipProb >= 40 -> AppStrings.tr("Risque d'averses (24h)", "Shower risk (24h)") to rainAccent
            else -> AppStrings.tr("Temps sec • Aucun cumul", "Dry weather • No accumulation") to emeraldAccent
        }
    }

    val barometricTrend = remember(current.surfacePressure, hourly, units.pressure, ext.isDark, isEn, isExpert) {
        val pNow = current.surfacePressure
        val p3hFuture = hourly.getOrNull(3)?.surfacePressure ?: pNow
        val delta3hHpa = p3hFuture - pNow
        val trendStr = WeatherFormatters.formatPressureDelta3h(delta3hHpa, units.pressure)
        val pNowFinite = pNow.isFinite()
        val regimeStr = if (!pNowFinite) {
            AppStrings.tr("Données indisponibles", "Data unavailable")
        } else if (isExpert) {
            when {
                pNow < 1010.0 -> AppStrings.tr("Dépression", "Low pressure")
                pNow <= 1020.0 -> AppStrings.tr("Normale", "Normal")
                else -> AppStrings.tr("Anticyclonique", "High pressure")
            }
        } else {
            when {
                pNow < 1010.0 -> AppStrings.tr("Perturbation", "Low / Unsettled")
                pNow <= 1020.0 -> AppStrings.tr("Temps stable", "Steady")
                else -> AppStrings.tr("Beau temps stable", "Fair & stable")
            }
        }
        val pColor = when {
            (pNowFinite && pNow < 1000.0) || (delta3hHpa.isFinite() && delta3hHpa.roundToInt() <= -3) -> ext.accentAmber
            pNowFinite && pNow > 1020.0 -> emeraldAccent
            else -> ext.accentCyan
        }
        Triple(trendStr, regimeStr, pColor)
    }
    val (pressureTrendLabel, pressureRegimeLabel, pressureColor) = barometricTrend

    StackableMetricRow(
        modifier = modifier,
        stacked = LocalDensity.current.fontScale >= 1.3f
    ) {
        // Precise Precipitation & Road Condition Card
        MetricCard(
            title = tr("Précipitations", "Precipitation"),
            icon = Icons.Rounded.WaterDrop,
            accentColor = rainAccent,
            modifier = Modifier
                .cell()
                .testTag("precipitation_metric_card")
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    AutoResizedText(
                        text = "$max24hPrecipProb%",
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 25.sp
                        ),
                        minFontSize = 18.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    AutoResizedText(
                        text = if (nextHoursRainSum >= 0.1) {
                            "• ${String.format(AppStrings.locale, "%.1f", nextHoursRainSum)} mm"
                        } else if (currentPrecipProb > 0 && currentPrecipProb != max24hPrecipProb) {
                            tr("actuel $currentPrecipProb%", "now $currentPrecipProb%")
                        } else {
                            tr("max 24h", "24h peak")
                        },
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        minFontSize = 8.5.sp,
                        color = if (nextHoursRainSum >= 0.1) rainAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .padding(bottom = 3.dp)
                    )
                }

                // Draw-phase spring progress bar (0 recompositions during city/model switches!)
                val animatedPrecipFraction = animateFloatAsState(
                    targetValue = (max24hPrecipProb / 100f).coerceIn(0f, 1f),
                    animationSpec = IosMotion.FluidFloatSpring,
                    label = "precip_bar_fraction"
                )
                val trackColor = ext.divider
                val precipBarColor = ext.accentCyan
                Spacer(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .drawWithCache {
                            val corner = CornerRadius(size.height / 2f, size.height / 2f)
                            onDrawBehind {
                                drawRoundRect(
                                    color = trackColor,
                                    size = size,
                                    cornerRadius = corner
                                )
                                val fillW = size.width * animatedPrecipFraction.value
                                if (fillW > 0.5f) {
                                    drawRoundRect(
                                        color = precipBarColor,
                                        size = Size(fillW, size.height),
                                        cornerRadius = corner
                                    )
                                }
                            }
                        }
                )

                // Rain-focused intensity & accumulation badge (never duplicates bike card)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(rainBadgeColor.copy(alpha = 0.15f))
                        .padding(horizontal = 6.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WaterDrop,
                        contentDescription = null,
                        tint = rainBadgeColor,
                        modifier = Modifier.size(10.dp)
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    AutoResizedText(
                        text = rainBadgeLabel,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 8.5.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        minFontSize = 7.5.sp,
                        color = rainBadgeColor,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.weight(1f)
                    )
                }

                AutoResizedText(
                    text = if (nextHoursRainSum >= 0.1) {
                        val rainFmt = String.format(AppStrings.locale, "%.1f", nextHoursRainSum)
                        tr("Cumul 24h : $rainFmt mm (act. $currentPrecipProb%)", "24h total: $rainFmt mm (now $currentPrecipProb%)")
                    } else {
                        val zeroFmt = String.format(AppStrings.locale, "%.1f", 0.0)
                        tr("Cumul 24h : $zeroFmt mm (act. $currentPrecipProb%)", "24h total: $zeroFmt mm (now $currentPrecipProb%)")
                    },
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 10.sp),
                    minFontSize = 8.5.sp,
                    maxLines = 1,
                    softWrap = false,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Humidity & 3-Hour Barometric Pressure Trend Card
        MetricCard(
            title = tr("Humidité", "Humidity"),
            icon = Icons.Rounded.Opacity,
            accentColor = humidityAccent,
            modifier = Modifier
                .cell()
                .testTag("humidity_metric_card")
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    AutoResizedText(
                        text = "${current.humidity}%",
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 25.sp
                        ),
                        minFontSize = 18.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    AutoResizedText(
                        text = tr("relative", "relative"),
                        style = MaterialTheme.typography.labelSmall,
                        minFontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .padding(bottom = 3.dp)
                    )
                }

                // Draw-phase spring progress bar (0 recompositions during city/model switches!)
                val animatedHumFraction = animateFloatAsState(
                    targetValue = (current.humidity / 100f).coerceIn(0f, 1f),
                    animationSpec = IosMotion.FluidFloatSpring,
                    label = "humidity_bar_fraction"
                )
                val humTrackColor = ext.divider
                Spacer(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .drawWithCache {
                            val corner = CornerRadius(size.height / 2f, size.height / 2f)
                            onDrawBehind {
                                drawRoundRect(
                                    color = humTrackColor,
                                    size = size,
                                    cornerRadius = corner
                                )
                                val fillW = size.width * animatedHumFraction.value
                                if (fillW > 0.5f) {
                                    drawRoundRect(
                                        color = humidityAccent,
                                        size = Size(fillW, size.height),
                                        cornerRadius = corner
                                    )
                                }
                            }
                        }
                )

                // 3h Barometric Trend Pill (e.g. ↘ -3 hPa/3h • Dépression)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(pressureColor.copy(alpha = 0.15f))
                        .padding(horizontal = 6.dp, vertical = 3.dp)
                ) {
                    AutoResizedText(
                        text = "$pressureTrendLabel • $pressureRegimeLabel",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 8.5.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        minFontSize = 7.5.sp,
                        color = pressureColor,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                val pressureText = buildString {
                    if (isExpert) {
                        append(tr("Pression QNH : ", "QNH Pressure: "))
                        append(WeatherFormatters.formatPressure(current.surfacePressure, units.pressure))
                        if (current.stationElevationM >= 150 && kotlin.math.abs(current.surfacePressure - current.stationSurfacePressureHpa) >= 5.0) {
                            append(tr(" (st. ", " (stn. "))
                            append(WeatherFormatters.formatPressure(current.stationSurfacePressureHpa, units.pressure))
                            append(")")
                        }
                        if (isLocalGpsCity) {
                            localBaro?.let { sensor ->
                                append(tr(" • Capteur (station) ", " • Sensor (station) "))
                                append(WeatherFormatters.formatPressure(sensor.pressureHpa, units.pressure))
                            }
                        }
                    } else {
                        append(tr("Pression : ", "Pressure: "))
                        append(WeatherFormatters.formatPressure(current.surfacePressure, units.pressure))
                        if (isLocalGpsCity) {
                            localBaro?.let { sensor ->
                                append(tr(" • Capteur ", " • Sensor "))
                                append(WeatherFormatters.formatPressure(sensor.pressureHpa, units.pressure))
                            }
                        }
                    }
                }
                AutoResizedText(
                    text = pressureText,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 10.sp),
                    minFontSize = 8.5.sp,
                    maxLines = 1,
                    softWrap = false,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun MetricsDewVisibilityRow(
    current: CurrentConditions,
    hourly: List<HourlyForecast>,
    todayForecast: DailyForecast? = null,
    modifier: Modifier = Modifier
) {
    val ext = LocalExtendedColors.current
    val isEn = isEnglish()
    StackableMetricRow(
        modifier = modifier,
        stacked = LocalDensity.current.fontScale >= 1.3f
    ) {
        val dewStats = remember(hourly, current.temperature, current.dewPoint, ext.isDark, isEn) {
            val diff = (current.temperature - current.dewPoint).coerceAtLeast(0.0)
            val slice24 = if (hourly.size <= 24) hourly else hourly.take(24)
            val hourlyMin = slice24.minOfOrNull { it.temperature } ?: current.temperature
            val min24 = minOf(hourlyMin, current.temperature)
            val frostPossible = min24 <= 2.0
            val statusText = when {
                current.dewPoint <= 0.0 && frostPossible -> AppStrings.tr("Risque gelée blanche", "Ground frost risk")
                diff <= 2.5 -> AppStrings.tr("Condensation / Brume", "Condensation / Mist")
                else -> AppStrings.tr("Air sain sans buée", "Clear, no mist")
            }
            val color = when {
                current.dewPoint <= 0.0 && frostPossible -> if (ext.isDark) Color(0xFF67E8F9) else ext.accentCyan
                diff <= 2.5 -> if (ext.isDark) Color(0xFFFBBF24) else ext.accentAmber
                else -> if (ext.isDark) Color(0xFF34D399) else Color(0xFF059669)
            }
            val subtitle = when {
                frostPossible -> AppStrings.tr("Condensation & gel blanc possibles", "Condensation & hoarfrost possible")
                diff <= 2.5 -> AppStrings.tr("Proche de la saturation (buée)", "Near saturation (dew / mist)")
                else -> AppStrings.tr("Marge saine avant condensation", "Healthy spread above condensation")
            }
            DewPointMetrics(
                difference = diff,
                statusText = statusText,
                color = color,
                subtitle = subtitle
            )
        }
        val dewPointDifference = dewStats.difference
        val dewStatusText = dewStats.statusText
        val dewColor = dewStats.color
        val dewSubtitle = dewStats.subtitle

        MetricCard(
            title = term("Buée & Givre", "Mist & Frost", "Point de rosée", "Dew Point"),
            icon = Icons.Rounded.DeviceThermostat,
            accentColor = dewColor,
            modifier = Modifier
                .cell()
                .testTag("dew_point_metric_card")
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val units = LocalWeatherUnits.current
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    AutoResizedText(
                        text = WeatherFormatters.formatTemperature(current.dewPoint, units.temperature, showUnitSymbol = false, decimals = 1),
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 25.sp
                        ),
                        minFontSize = 18.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    val spreadSign = if (dewPointDifference >= 0.05) "-" else ""
                    AutoResizedText(
                        text = term("marge : $spreadSign", "margin: $spreadSign", "écart : $spreadSign", "spread: $spreadSign") + WeatherFormatters.formatTemperatureDelta(dewPointDifference, units.temperature, decimals = 1, includeSign = false),
                        style = MaterialTheme.typography.labelSmall,
                        minFontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .padding(bottom = 3.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(dewColor.copy(alpha = 0.16f))
                        .padding(horizontal = 6.dp, vertical = 3.dp)
                ) {
                    AutoResizedText(
                        text = dewStatusText,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 8.5.sp
                        ),
                        minFontSize = 7.5.sp,
                        maxLines = 1,
                        softWrap = false,
                        color = dewColor,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Text(
                    text = dewSubtitle,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 10.sp,
                        lineHeight = 13.sp
                    ),
                    maxLines = 2,
                    softWrap = true,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Visibilité horizontale mémorisée par clés simples (sans DerivedSnapshotState inutile)
        val visibilityAvailable = current.isVisibilityAvailable && current.visibilityMeters.isFinite()
        val visibilityStats = remember(current.visibilityMeters, visibilityAvailable, ext.isDark, isEn) {
            if (!visibilityAvailable) {
                Triple(
                    AppStrings.tr("N/D", "N/A"),
                    AppStrings.tr("Donnée indisponible", "Data unavailable"),
                    if (ext.isDark) Color(0xFF94A3B8) else Color(0xFF64748B)
                )
            } else {
                val safeVisM = current.visibilityMeters.coerceAtLeast(0.0)
                val visKm = safeVisM / 1000.0
                val display = if (visKm >= 1.0) {
                    "${String.format(AppStrings.locale, "%.1f", visKm)} km"
                } else {
                    "${safeVisM.roundToInt()} m"
                }
                val status = when {
                    visKm >= 10.0 -> AppStrings.tr("Excellente (Dégagée)", "Excellent (Clear)")
                    visKm >= 5.0 -> AppStrings.tr("Bonne", "Good")
                    visKm >= 1.0 -> AppStrings.tr("Moyenne (Brume)", "Moderate (Haze)")
                    else -> AppStrings.tr("Faible (Brouillard)", "Poor (Fog)")
                }
                val color = when {
                    visKm >= 10.0 -> ext.accentCyan
                    visKm >= 5.0 -> if (ext.isDark) Color(0xFF34D399) else Color(0xFF059669)
                    visKm >= 1.0 -> if (ext.isDark) Color(0xFFFBBF24) else ext.accentAmber
                    else -> if (ext.isDark) Color(0xFFF87171) else Color(0xFFDC2626)
                }
                Triple(display, status, color)
            }
        }
        val (visibilityDisplay, visibilityStatus, visibilityColor) = visibilityStats

        MetricCard(
            title = tr("Visibilité", "Visibility"),
            icon = Icons.Rounded.Visibility,
            accentColor = visibilityColor,
            modifier = Modifier
                .cell()
                .testTag("visibility_metric_card")
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    AutoResizedText(
                        text = visibilityDisplay,
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 25.sp
                        ),
                        minFontSize = 18.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    AutoResizedText(
                        text = tr("horizontale", "horizontal"),
                        style = MaterialTheme.typography.labelSmall,
                        minFontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .padding(bottom = 3.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(6.dp))
                        .background(visibilityColor.copy(alpha = 0.16f))
                        .padding(horizontal = 6.dp, vertical = 3.dp)
                ) {
                    AutoResizedText(
                        text = visibilityStatus,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 8.5.sp
                        ),
                        minFontSize = 7.5.sp,
                        maxLines = 1,
                        softWrap = false,
                        color = visibilityColor,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Text(
                    text = if (visibilityAvailable) {
                        tr("Clarté de la ligne d'horizon", "Horizon clarity")
                    } else {
                        tr("Capteur de visibilité non publié par ce modèle", "Visibility not reported by this model")
                    },
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 10.sp,
                        lineHeight = 13.sp
                    ),
                    maxLines = 2,
                    softWrap = true,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun AirQualityMetricCard(
    airQuality: AirQuality,
    onOpenAirQualityDetails: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalExtendedColors.current
    val isExpert = isExpertTerminology()
    val aqiColor = airQuality.readableBadgeColor(ext.isDark)
    MetricCard(
        title = term("Qualité de l'Air", "Air Quality", "Qualité de l'Air (AQI Européen)", "Air Quality (European AQI)"),
        icon = Icons.Rounded.FilterDrama,
        accentColor = aqiColor,
        modifier = modifier.testTag("aqi_metric_card")
    ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(aqiColor.copy(alpha = 0.2f))
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            AutoResizedText(
                                text = if (airQuality.isAvailable) {
                                    if (isExpert) "EAQI ${airQuality.eaqi}" else tr("Indice ${airQuality.eaqi}", "Index ${airQuality.eaqi}")
                                } else tr("N/D", "N/A"),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                minFontSize = 9.sp,
                                color = aqiColor
                            )
                        }

                        Spacer(modifier = Modifier.width(10.dp))

                        AutoResizedText(
                            text = airQuality.localizedLevelName(),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            minFontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    Surface(
                        onClick = onOpenAirQualityDetails,
                        shape = RoundedCornerShape(8.dp),
                        color = ext.pillBackground,
                        modifier = Modifier.testTag("aqi_details_button")
                    ) {
                        Text(
                            text = tr("Détails", "Details"),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = ext.accentCyan,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = airQuality.localizedAdvice(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (airQuality.isAvailable) {
                    Spacer(modifier = Modifier.height(8.dp))

                    val loc = if (isEnglish()) Locale.US else Locale.FRANCE
                    fun fmtPollutant(v: Double): String =
                        if (v.isFinite()) "${String.format(loc, "%.1f", v)} µg/m³" else "--"

                    val pm25Name = term("Part. fines", "Fine part.", "PM2.5", "PM2.5")
                    val pm10Name = term("Poussières", "Dust", "PM10", "PM10")
                    val no2Name = term("Trafic", "Traffic", "NO₂", "NO₂")
                    val o3Name = term("Ozone", "Ozone", "O₃", "O₃")
                    val pm25Val = fmtPollutant(airQuality.pm25)
                    val pm10Val = fmtPollutant(airQuality.pm10)
                    val no2Val = fmtPollutant(airQuality.no2)
                    val o3Val = fmtPollutant(airQuality.o3)

                    if (LocalDensity.current.fontScale >= 1.3f) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                PollutantBadge(name = pm25Name, value = pm25Val, modifier = Modifier.weight(1f))
                                PollutantBadge(name = pm10Name, value = pm10Val, modifier = Modifier.weight(1f))
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                PollutantBadge(name = no2Name, value = no2Val, modifier = Modifier.weight(1f))
                                PollutantBadge(name = o3Name, value = o3Val, modifier = Modifier.weight(1f))
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            PollutantBadge(name = pm25Name, value = pm25Val, modifier = Modifier.weight(1f))
                            PollutantBadge(name = pm10Name, value = pm10Val, modifier = Modifier.weight(1f))
                            PollutantBadge(name = no2Name, value = no2Val, modifier = Modifier.weight(1f))
                            PollutantBadge(name = o3Name, value = o3Val, modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
}

@Composable
private fun MetricCard(
    title: String,
    icon: ImageVector,
    accentColor: Color,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val ext = LocalExtendedColors.current
    Column(
        modifier = modifier
            .liquidGlassCard(
                backgroundColor = ext.cardBackground,
                borderColor = ext.cardBorder,
                isDark = ext.isDark,
                cornerRadius = 22.dp
            )
            .padding(16.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .drawWithCache {
                        val bg = accentColor.copy(alpha = 0.15f)
                        onDrawBehind {
                            drawCircle(color = bg)
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = accentColor,
                    modifier = Modifier.size(16.dp)
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            AutoResizedText(
                text = title,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.SemiBold
                ),
                minFontSize = 9.5.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
        }
        content()
    }
}

@Composable
private fun PollutantBadge(
    name: String,
    value: String,
    modifier: Modifier = Modifier
) {
    val ext = LocalExtendedColors.current
    val badgeBg = ext.subtleSurface
    val badgeBorder = ext.divider
    Column(
        modifier = modifier
            .drawWithCache {
                val corner = CornerRadius(8.dp.toPx(), 8.dp.toPx())
                val strokeW = 0.8.dp.toPx()
                val halfStroke = strokeW / 2f
                val borderStroke = Stroke(width = strokeW)
                val borderTopLeft = Offset(halfStroke, halfStroke)
                val borderSize = Size(
                    (size.width - strokeW).coerceAtLeast(0f),
                    (size.height - strokeW).coerceAtLeast(0f)
                )
                onDrawBehind {
                    drawRoundRect(color = badgeBg, cornerRadius = corner)
                    drawRoundRect(
                        color = badgeBorder,
                        topLeft = borderTopLeft,
                        size = borderSize,
                        cornerRadius = corner,
                        style = borderStroke
                    )
                }
            }
            .padding(vertical = 4.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        AutoResizedText(
            text = name,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
            minFontSize = 8.5.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            softWrap = false
        )
        AutoResizedText(
            text = value,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
            minFontSize = 8.5.sp,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            softWrap = false
        )
    }
}

private interface MetricRowCellScope {
    fun Modifier.cell(): Modifier
}

private object StackedMetricRowCellScope : MetricRowCellScope {
    override fun Modifier.cell(): Modifier = this.fillMaxWidth()
}

private class HorizontalMetricRowCellScope(
    private val rowScope: androidx.compose.foundation.layout.RowScope
) : MetricRowCellScope {
    override fun Modifier.cell(): Modifier = with(rowScope) {
        this@cell
            .weight(1f)
            .fillMaxHeight()
    }
}

@Composable
private fun StackableMetricRow(
    stacked: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable MetricRowCellScope.() -> Unit
) {
    if (stacked) {
        Column(
            modifier = modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            StackedMetricRowCellScope.content()
        }
    } else {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Max),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            HorizontalMetricRowCellScope(this).content()
        }
    }
}
