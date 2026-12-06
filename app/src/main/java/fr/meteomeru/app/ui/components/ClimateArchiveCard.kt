package fr.meteomeru.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.WbTwilight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.meteomeru.app.data.api.NoaaSpaceWeatherService
import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.data.model.ClimateArchiveSummary
import fr.meteomeru.app.data.model.SpaceWeatherInfo
import fr.meteomeru.app.ui.theme.LocalExtendedColors
import fr.meteomeru.app.ui.theme.LocalWeatherUnits
import fr.meteomeru.app.ui.theme.WeatherAmber
import fr.meteomeru.app.ui.util.WeatherFormatters
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt

/**
 * Module 4: Archives Climatiques ERA5 & Bilan Mensuel Glissant (Pluviométrie & Ensoleillement).
 */
@Composable
fun ClimateArchiveCard(
    archive: ClimateArchiveSummary,
    cityName: String,
    modifier: Modifier = Modifier
) {
    val ext = LocalExtendedColors.current
    val units = LocalWeatherUnits.current
    val observedDays = archive.observedDaysCount.coerceAtLeast(0)
    val totalDays = archive.daysInMonth.coerceAtLeast(28)
    val hasProratedWindow = observedDays > 0
    val prorateRatio = if (hasProratedWindow) (observedDays.toDouble() / totalDays.toDouble()).coerceIn(1.0 / 31.0, 1.0) else 1.0
    val expectedRainToDate = if (archive.monthRainNormalMm > 0.0) archive.monthRainNormalMm * prorateRatio else 0.0
    val expectedSunToDate = if (archive.monthSunshineNormalHours > 0.0) archive.monthSunshineNormalHours * prorateRatio else 0.0
    val canJudgeMonthlyAnomaly = !hasProratedWindow || observedDays >= 5

    val rainDeltaPct = remember(archive.monthRainAccumulatedMm, expectedRainToDate) {
        if (expectedRainToDate > 0.5) {
            (((archive.monthRainAccumulatedMm - expectedRainToDate) / expectedRainToDate) * 100.0).roundToInt()
        } else 0
    }
    val rainQualif = when {
        rainDeltaPct >= 15 -> "Excédentaire à date"
        rainDeltaPct <= -15 -> "Déficitaire à date"
        else -> "Proche normale"
    }
    val rainSign = if (rainDeltaPct > 0) "+" else ""
    val rainFraction = (archive.monthRainAccumulatedMm / (archive.monthRainNormalMm * 1.4).coerceAtLeast(1.0))
        .toFloat()
        .coerceIn(0.06f, 1f)

    val sunDeltaPct = remember(archive.monthSunshineAccumulatedHours, expectedSunToDate) {
        if (expectedSunToDate > 1.0) {
            (((archive.monthSunshineAccumulatedHours - expectedSunToDate) / expectedSunToDate) * 100.0).roundToInt()
        } else 0
    }
    val sunQualif = when {
        sunDeltaPct >= 12 -> "Excédentaire à date"
        sunDeltaPct <= -12 -> "Déficitaire à date"
        else -> "Proche normale"
    }
    val sunSign = if (sunDeltaPct > 0) "+" else ""
    val sunFraction = (archive.monthSunshineAccumulatedHours / (archive.monthSunshineNormalHours * 1.25).coerceAtLeast(1.0))
        .toFloat()
        .coerceIn(0.06f, 1f)

    val cardBg = ext.cardBackground
    val cardBorder = ext.cardBorder
    val subtleBg = ext.subtleSurface
    val trackBg = if (ext.isDark) Color.White.copy(alpha = 0.10f) else Color(0xFFE2E8F0)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .drawWithCache {
                val corner = CornerRadius(22.dp.toPx(), 22.dp.toPx())
                val strokeW = 1.dp.toPx()
                val halfStroke = strokeW / 2f
                val borderStroke = Stroke(width = strokeW)
                val borderTopLeft = Offset(halfStroke, halfStroke)
                val borderSize = Size(size.width - strokeW, size.height - strokeW)
                onDrawBehind {
                    drawRoundRect(color = cardBg, cornerRadius = corner)
                    drawRoundRect(
                        color = cardBorder,
                        topLeft = borderTopLeft,
                        size = borderSize,
                        cornerRadius = corner,
                        style = borderStroke
                    )
                }
            }
            .testTag("climate_archive_card")
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
            // Header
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
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(ext.accentAmber.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.History,
                            contentDescription = "Archives climatiques ERA5",
                            tint = ext.accentAmber,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "Archives ERA5 & Bilan du Mois",
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.5.sp
                            ),
                            color = ext.textPrimary
                        )
                        Text(
                            text = "${archive.normalsSourceLabel} • $cityName",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                            color = ext.textSecondary
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(ext.accentCyan.copy(alpha = 0.15f))
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = if (hasProratedWindow) "ERA5 • ${observedDays}j/${totalDays}j" else "ERA5 Réel",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp
                        ),
                        color = ext.accentCyan
                    )
                }
            }

            // 1. Extrêmes réellement observés ce mois-ci via l'archive ERA5
            if (archive.hasHistoricalRecords) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .drawWithCache {
                            val corner = CornerRadius(12.dp.toPx(), 12.dp.toPx())
                            val strokeW = 1.dp.toPx()
                            val halfStroke = strokeW / 2f
                            val borderStroke = Stroke(width = strokeW)
                            val borderTopLeft = Offset(halfStroke, halfStroke)
                            val borderSize = Size(size.width - strokeW, size.height - strokeW)
                            onDrawBehind {
                                drawRoundRect(color = subtleBg, cornerRadius = corner)
                                drawRoundRect(
                                    color = cardBorder,
                                    topLeft = borderTopLeft,
                                    size = borderSize,
                                    cornerRadius = corner,
                                    style = borderStroke
                                )
                            }
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Extrêmes observés en ${archive.monthName} (ERA5)",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 10.5.sp
                        ),
                        color = ext.textSecondary
                    )
                    val recordHotStr = WeatherFormatters.formatTemperature(archive.recordHighTemp, units.temperature, decimals = 1)
                    val recordColdStr = WeatherFormatters.formatTemperature(archive.recordLowTemp, units.temperature, decimals = 1)
                    val highMeta = archive.observedHighDateLabel ?: "${archive.recordHighYear}"
                    val lowMeta = archive.observedLowDateLabel ?: "${archive.recordLowYear}"
                    AutoResizedText(
                        text = "Max $recordHotStr ($highMeta) • Min $recordColdStr ($lowMeta)",
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.5.sp
                        ),
                        minFontSize = 10.sp,
                        color = ext.textPrimary,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            // 2. Bilan mensuel glissant : Pluviométrie & Ensoleillement
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .drawWithCache {
                        val corner = CornerRadius(12.dp.toPx(), 12.dp.toPx())
                        val strokeW = 1.dp.toPx()
                        val halfStroke = strokeW / 2f
                        val borderStroke = Stroke(width = strokeW)
                        val borderTopLeft = Offset(halfStroke, halfStroke)
                        val borderSize = Size(size.width - strokeW, size.height - strokeW)
                        onDrawBehind {
                            drawRoundRect(color = subtleBg, cornerRadius = corner)
                            drawRoundRect(
                                color = cardBorder,
                                topLeft = borderTopLeft,
                                size = borderSize,
                                cornerRadius = corner,
                                style = borderStroke
                            )
                        }
                    }
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Progress Bar 1 : Pluviométrie du mois
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.WaterDrop,
                                contentDescription = null,
                                tint = ext.accentCyan,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            val rainSummary = if (archive.hasLocalNormals && archive.monthRainNormalMm > 0.0) {
                                "Cumul ${archive.monthName} : ${archive.monthRainAccumulatedMm.roundToInt()} mm / ${archive.monthRainNormalMm.roundToInt()} mm normaux"
                            } else {
                                "Cumul ${archive.monthName} (ERA5) : ${archive.monthRainAccumulatedMm.roundToInt()} mm"
                            }
                            AutoResizedText(
                                text = rainSummary,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.5.sp
                                ),
                                minFontSize = 9.5.sp,
                                color = ext.textPrimary,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        if (archive.hasLocalNormals && archive.monthRainNormalMm > 0.0) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (canJudgeMonthlyAnomaly) "${rainSign}${rainDeltaPct}% • $rainQualif" else "Début de mois (${observedDays}j)",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 10.sp
                                ),
                                color = if (!canJudgeMonthlyAnomaly) ext.textSecondary else if (rainDeltaPct >= 15) ext.accentCyan else if (rainDeltaPct <= -15) ext.accentAmber else Color(0xFF10B981)
                            )
                        }
                    }

                    if (archive.hasLocalNormals && archive.monthRainNormalMm > 0.0) {
                        Spacer(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(7.dp)
                                .drawWithCache {
                                    val corner = CornerRadius(size.height / 2f, size.height / 2f)
                                    val fillSize = Size(size.width * rainFraction, size.height)
                                    onDrawBehind {
                                        drawRoundRect(
                                            color = trackBg,
                                            size = size,
                                            cornerRadius = corner
                                        )
                                        drawRoundRect(
                                            color = Color(0xFF38BDF8),
                                            size = fillSize,
                                            cornerRadius = corner
                                        )
                                    }
                                }
                        )
                    }
                }

                // Progress Bar 2 : Ensoleillement du mois
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.WbSunny,
                                contentDescription = null,
                                tint = ext.accentAmber,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            val sunSummary = if (archive.hasLocalNormals && archive.monthSunshineNormalHours > 0.0) {
                                "Ensoleillement ${archive.monthName} : ${archive.monthSunshineAccumulatedHours.roundToInt()} h / ${archive.monthSunshineNormalHours.roundToInt()} h normales"
                            } else {
                                "Ensoleillement ${archive.monthName} (ERA5) : ${archive.monthSunshineAccumulatedHours.roundToInt()} h"
                            }
                            AutoResizedText(
                                text = sunSummary,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.5.sp
                                ),
                                minFontSize = 9.5.sp,
                                color = ext.textPrimary,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        if (archive.hasLocalNormals && archive.monthSunshineNormalHours > 0.0) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (canJudgeMonthlyAnomaly) "${sunSign}${sunDeltaPct}% • $sunQualif" else "Début de mois (${observedDays}j)",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 10.sp
                                ),
                                color = if (!canJudgeMonthlyAnomaly) ext.textSecondary else if (sunDeltaPct >= 12) ext.accentAmber else if (sunDeltaPct <= -12) ext.textSecondary else Color(0xFF10B981)
                            )
                        }
                    }

                    if (archive.hasLocalNormals && archive.monthSunshineNormalHours > 0.0) {
                        Spacer(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(7.dp)
                                .drawWithCache {
                                    val corner = CornerRadius(size.height / 2f, size.height / 2f)
                                    val fillSize = Size(size.width * sunFraction, size.height)
                                    onDrawBehind {
                                        drawRoundRect(
                                            color = trackBg,
                                            size = size,
                                            cornerRadius = corner
                                        )
                                        drawRoundRect(
                                            color = WeatherAmber,
                                            size = fillSize,
                                            cornerRadius = corner
                                        )
                                    }
                                }
                        )
                    }
                }
            }
        }
}

/**
 * Module 3 (Astro & Ciel Nocturne Avancé) :
 * 1. Frise de « Vraie Nuit Noire » calculée par astronomie sphérique (-18° solaire exact & Lune)
 * 2. Indice Géomagnétique (Kp) & Vent Solaire (NOAA SWPC) + Seuil d'aurores adapté à la latitude exacte
 * 3. Crépuscules astronomiques (civil, nautique, heure dorée) & Essaims d'étoiles filantes actifs (calendrier IMO)
 */
@Composable
fun DeepSkyAndSpaceWeatherPanel(
    sunCalc: SunTimeCalculation,
    moonInfo: MoonPhaseInfo,
    spaceWeather: SpaceWeatherInfo,
    city: CityLocation,
    bortleClass: Int,
    timezoneId: String = "Europe/Paris",
    modifier: Modifier = Modifier
) {
    val ext = LocalExtendedColors.current
    val twilights = remember(city.latitude, city.longitude, timezoneId) {
        SolarTwilightCalculator.computeTwilights(
            latitude = city.latitude,
            longitude = city.longitude,
            timezoneId = timezoneId
        )
    }
    val trueDarkData = remember(sunCalc.sunsetFormatted, sunCalc.sunriseFormatted, moonInfo.phaseFraction, moonInfo.illuminationPercent, twilights) {
        computeTrueDarkSkyTimeline(
            sunsetFormatted = sunCalc.sunsetFormatted,
            sunriseFormatted = sunCalc.sunriseFormatted,
            moonPhaseFraction = moonInfo.phaseFraction,
            moonIllumination = moonInfo.illuminationPercent,
            twilights = twilights
        )
    }

    val meteorShowerSummary = remember(timezoneId) {
        computeActiveMeteorShower(timezoneId)
    }

    val twilightSummaryText = remember(twilights, sunCalc.sunsetFormatted) {
        val golden = SolarTwilightCalculator.formatMinutes(twilights.goldenHourEveningStartMins)
        val civil = SolarTwilightCalculator.formatMinutes(twilights.civilDuskMins)
        val nautical = SolarTwilightCalculator.formatMinutes(twilights.nauticalDuskMins)
        val astro = if (twilights.hasAstronomicalNight) {
            SolarTwilightCalculator.formatMinutes(twilights.astroDuskMins)
        } else {
            "Absente (Soleil > -18°)"
        }
        "Heure dorée $golden • Civil $civil • Nautique $nautical • Astro $astro"
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // =====================================================================
        // 1. FRISE DE « VRAIE NUIT NOIRE » (CRÉPUSCULE ASTRONOMIQUE + LUNE)
        // =====================================================================
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(ext.subtleSurface)
                .border(1.dp, ext.cardBorder, RoundedCornerShape(12.dp))
                .padding(12.dp)
                .testTag("true_dark_sky_timeline"),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Frise de « Vraie Nuit Noire » (Soleil < -18° & Lune)",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.5.sp
                    ),
                    color = ext.textPrimary,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = trueDarkData.trueDarkWindowLabel,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.5.sp
                    ),
                    color = ext.accentCyan
                )
            }

            // Horizontal Timeline Bar: Sunset -> Sunrise cached via Modifier.drawWithCache
            Spacer(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(18.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .border(1.dp, ext.cardBorder, RoundedCornerShape(6.dp))
                    .drawWithCache {
                        val w = size.width
                        val h = size.height
                        val barCorner = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                        val hasMoonSegment = trueDarkData.moonLitEndFraction > trueDarkData.moonLitStartFraction
                        val mStartX = w * trueDarkData.moonLitStartFraction
                        val mWidth = w * (trueDarkData.moonLitEndFraction - trueDarkData.moonLitStartFraction)
                        val eveWidth = w * trueDarkData.eveningTwilightEndFraction
                        val mornStartX = w * trueDarkData.morningTwilightStartFraction

                        onDrawBehind {
                            drawRoundRect(
                                color = if (trueDarkData.hasAstronomicalNight) Color(0xFF02040A) else Color(0xFF1E3A8A),
                                size = Size(w, h),
                                cornerRadius = barCorner
                            )
                            if (hasMoonSegment && trueDarkData.hasAstronomicalNight) {
                                drawRect(
                                    color = Color(0xFFFDE047).copy(alpha = 0.78f),
                                    topLeft = Offset(mStartX, 0f),
                                    size = Size(mWidth, h)
                                )
                            }
                            drawRect(
                                color = Color(0xFF1D4ED8),
                                topLeft = Offset(0f, 0f),
                                size = Size(eveWidth, h)
                            )
                            drawRect(
                                color = Color(0xFF1D4ED8),
                                topLeft = Offset(mornStartX, 0f),
                                size = Size(w - mornStartX, h)
                            )
                        }
                    }
            )

            // Time markers under timeline bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Coucher ${sunCalc.sunsetFormatted}",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                    color = ext.textSecondary
                )
                Text(
                    text = if (trueDarkData.hasAstronomicalNight) {
                        "Nuit astro ${trueDarkData.astroDuskLabel} – ${trueDarkData.astroDawnLabel}"
                    } else {
                        "Crépuscule persistant (> -18°)"
                    },
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                    color = ext.textPrimary
                )
                Text(
                    text = "Lever ${sunCalc.sunriseFormatted}",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                    color = ext.textSecondary
                )
            }

            // Legend row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TimelineLegendDot(color = Color(0xFF1D4ED8), label = "Crépuscule (-18°)")
                TimelineLegendDot(color = Color(0xFFFDE047), label = "Lune levée")
                TimelineLegendDot(color = Color(0xFF02040A), label = "Vraie nuit noire", hasBorder = true)
            }
        }

        // =====================================================================
        // 2. INDICE GÉOMAGNÉTIQUE (Kp) & VENT SOLAIRE (NOAA SWPC — SEUIL PAR LATITUDE)
        // =====================================================================
        val photoThreshold = NoaaSpaceWeatherService.requiredKpForPhotoHorizonAurora(city.latitude)
        val probableThreshold = NoaaSpaceWeatherService.requiredKpForProbableAurora(city.latitude)
        val isAuroraProbableHere = spaceWeather.isLiveData && probableThreshold != null &&
            (spaceWeather.kpIndex >= probableThreshold || spaceWeather.kpMax24h >= probableThreshold)
        val isAuroraPhotoHere = spaceWeather.isLiveData && photoThreshold != null &&
            (spaceWeather.kpIndex >= photoThreshold || spaceWeather.kpMax24h >= photoThreshold)
        val horizonDir = if (city.latitude >= 0.0) "Nord" else "Sud"
        val latDisplay = "${kotlin.math.abs(city.latitude).roundToInt()}°${if (city.latitude >= 0.0) "N" else "S"}"

        val kpColor = when {
            !spaceWeather.isLiveData -> ext.textSecondary
            isAuroraProbableHere -> Color(0xFFEC4899)
            spaceWeather.kpIndex >= 5.0 -> Color(0xFFF97316)
            spaceWeather.kpIndex >= 4.0 -> ext.accentAmber
            else -> Color(0xFF10B981)
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(ext.subtleSurface)
                .border(
                    width = 1.dp,
                    color = if (isAuroraProbableHere || isAuroraPhotoHere) Color(0xFFEC4899).copy(alpha = 0.55f) else ext.cardBorder,
                    shape = RoundedCornerShape(12.dp)
                )
                .padding(12.dp)
                .testTag("noaa_kp_space_weather_box"),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Public,
                        contentDescription = "Indice Kp NOAA",
                        tint = kpColor,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (spaceWeather.isLiveData) {
                            "Indice Géomagnétique NOAA : Kp ${String.format(Locale.FRANCE, "%.1f", spaceWeather.kpIndex)} / 9"
                        } else {
                            "Indice Géomagnétique NOAA : Indisponible"
                        },
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.5.sp
                        ),
                        color = ext.textPrimary
                    )
                }

                if (spaceWeather.isLiveData && spaceWeather.solarWindSpeedKms > 0) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(kpColor.copy(alpha = 0.18f))
                            .padding(horizontal = 7.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = "Vent solaire ${spaceWeather.solarWindSpeedKms} km/s",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp
                            ),
                            color = kpColor
                        )
                    }
                }
            }

            if (spaceWeather.isLiveData) {
                // 9-step Kp scale bar (1 to 9)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val activeStep = spaceWeather.kpIndex.roundToInt().coerceIn(0, 9)
                    for (step in 1..9) {
                        val stepColor = when {
                            step >= 7 -> Color(0xFFEF4444)
                            step >= 5 -> Color(0xFFEC4899)
                            step == 4 -> WeatherAmber
                            else -> Color(0xFF10B981)
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(5.dp)
                                .clip(CircleShape)
                                .background(
                                    if (step <= activeStep) stepColor else ext.divider
                                )
                        )
                    }
                }
            }

            val bortleNote = if (bortleClass in 1..9) " (Bortle $bortleClass)" else ""
            val auroraText = when {
                !spaceWeather.isLiveData -> {
                    "Données NOAA SWPC momentanément inaccessibles (aucune valeur simulée). Reconnectez-vous pour obtenir l'indice Kp et le vent solaire en direct."
                }
                probableThreshold == null -> {
                    "Magnétosphère ${spaceWeather.geomagStatus} • Latitude $latDisplay trop basse pour observer des aurores (hors tempête historique extrême)."
                }
                isAuroraProbableHere -> {
                    "🌌 Alerte Aurores à $latDisplay : activité géomagnétique forte (${spaceWeather.geomagStatus}) ! Aurore probable vers l'horizon $horizonDir sous ciel dégagé$bortleNote."
                }
                isAuroraPhotoHere -> {
                    "🌌 Activité élevée (${spaceWeather.geomagStatus}) : aurore faible potentiellement détectable en pose longue vers l'horizon $horizonDir depuis un site sombre ($latDisplay)."
                }
                else -> {
                    val pStr = String.format(Locale.FRANCE, "%.0f", probableThreshold)
                    val phStr = String.format(Locale.FRANCE, "%.0f", photoThreshold ?: probableThreshold)
                    val thresholdDetail = if (photoThreshold != null && photoThreshold < probableThreshold) {
                        "Seuil à $latDisplay : probable dès Kp $pStr, photo horizon $horizonDir dès Kp $phStr."
                    } else {
                        "Seuil d'aurore à $latDisplay : Kp ≥ $pStr vers l'horizon $horizonDir."
                    }
                    "Magnétosphère ${spaceWeather.geomagStatus} (max 24h : Kp ${String.format(Locale.FRANCE, "%.1f", spaceWeather.kpMax24h)}) • $thresholdDetail"
                }
            }
            Text(
                text = auroraText,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontSize = 11.sp,
                    lineHeight = 14.5.sp,
                    fontWeight = if (isAuroraProbableHere || isAuroraPhotoHere) FontWeight.Bold else FontWeight.Normal
                ),
                color = if (isAuroraProbableHere || isAuroraPhotoHere) Color(0xFFEC4899) else ext.textSecondary
            )
        }

        // =====================================================================
        // 3. CRÉPUSCULES ASTRONOMIQUES (EXACT) & ESSAIMS D'ÉTOILES FILANTES (IMO)
        // =====================================================================
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(ext.subtleSurface)
                .border(1.dp, ext.cardBorder, RoundedCornerShape(12.dp))
                .padding(12.dp)
                .testTag("iss_meteor_radar_box"),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Exact Astronomical Twilights & Golden Hour Row (replaces former synthetic ISS estimate)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(ext.accentCyan.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WbTwilight,
                        contentDescription = "Crépuscules astronomiques",
                        tint = ext.accentCyan,
                        modifier = Modifier.size(15.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Crépuscules & Heure dorée (Calcul solaire exact)",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                        color = ext.textSecondary
                    )
                    Text(
                        text = twilightSummaryText,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.5.sp
                        ),
                        color = ext.textPrimary
                    )
                }
            }

            // Active Meteor Shower Row (Verified IMO Calendar)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(ext.accentAmber.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = "Essaim d'étoiles filantes",
                        tint = ext.accentAmber,
                        modifier = Modifier.size(15.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Essaim météoritique actif (Calendrier officiel IMO)",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                        color = ext.textSecondary
                    )
                    Text(
                        text = meteorShowerSummary,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.5.sp
                        ),
                        color = ext.accentAmber
                    )
                }
            }
        }
    }
}

@Composable
private fun TimelineLegendDot(
    color: Color,
    label: String,
    hasBorder: Boolean = false
) {
    val ext = LocalExtendedColors.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(9.dp)
                .clip(CircleShape)
                .background(color)
                .then(
                    if (hasBorder) Modifier.border(1.dp, ext.textTertiary, CircleShape)
                    else Modifier
                )
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
            color = ext.textSecondary
        )
    }
}

@androidx.compose.runtime.Immutable
private data class TrueDarkTimelineData(
    val eveningTwilightEndFraction: Float,
    val morningTwilightStartFraction: Float,
    val moonLitStartFraction: Float,
    val moonLitEndFraction: Float,
    val astroDuskLabel: String,
    val astroDawnLabel: String,
    val trueDarkWindowLabel: String,
    val hasAstronomicalNight: Boolean = true
)

private fun computeTrueDarkSkyTimeline(
    sunsetFormatted: String,
    sunriseFormatted: String,
    moonPhaseFraction: Float,
    moonIllumination: Int,
    twilights: SolarTwilightInfo
): TrueDarkTimelineData {
    fun parseMins(s: String, defH: Int, defM: Int): Int {
        val parts = s.replace("h", ":").trim().split(":")
        val h = parts.getOrNull(0)?.toIntOrNull() ?: defH
        val m = parts.getOrNull(1)?.toIntOrNull() ?: defM
        return h * 60 + m
    }
    fun formatMins(totalMins: Int): String {
        val norm = ((totalMins % 1440) + 1440) % 1440
        val h = norm / 60
        val m = norm % 60
        return String.format(Locale.FRANCE, "%02dh%02d", h, m)
    }
    fun deltaMinsMod1440(fromMins: Int, toMins: Int): Int = ((toMins - fromMins) % 1440 + 1440) % 1440

    val sunsetMins = parseMins(sunsetFormatted, 18, 44)
    val sunriseMins = parseMins(sunriseFormatted, 8, 26)
    val totalNightMins = deltaMinsMod1440(sunsetMins, sunriseMins).coerceAtLeast(180)

    if (!twilights.hasAstronomicalNight || twilights.astroDuskMins == null || twilights.astroDawnMins == null) {
        return TrueDarkTimelineData(
            eveningTwilightEndFraction = 0.5f,
            morningTwilightStartFraction = 0.5f,
            moonLitStartFraction = 0f,
            moonLitEndFraction = 0f,
            astroDuskLabel = "—",
            astroDawnLabel = "—",
            trueDarkWindowLabel = "Pas de nuit astro (Soleil > -18°)",
            hasAstronomicalNight = false
        )
    }

    val astroDuskMins = twilights.astroDuskMins
    val astroDawnMins = twilights.astroDawnMins
    val eveOffsetMins = deltaMinsMod1440(sunsetMins, astroDuskMins).coerceIn(30, totalNightMins / 2)
    val mornOffsetMins = deltaMinsMod1440(astroDawnMins, sunriseMins).coerceIn(30, totalNightMins / 2)

    val eveFrac = (eveOffsetMins.toFloat() / totalNightMins.toFloat()).coerceIn(0.08f, 0.45f)
    val mornFrac = (1f - mornOffsetMins.toFloat() / totalNightMins.toFloat()).coerceIn(eveFrac + 0.05f, 0.92f)

    // Moon presence during astronomical night (between eveFrac and mornFrac):
    val astroSpan = (mornFrac - eveFrac).coerceAtLeast(0.05f)
    val (moonStart, moonEnd, darkWindowStr) = when {
        moonIllumination <= 8 -> {
            Triple(0f, 0f, "Nuit noire : ${formatMins(astroDuskMins)} – ${formatMins(astroDawnMins)}")
        }
        moonPhaseFraction in 0.46f..0.54f || moonIllumination >= 92 -> {
            Triple(eveFrac, mornFrac, "Lune levée toute la nuit (${moonIllumination}%)")
        }
        moonPhaseFraction < 0.46f -> {
            val litPortion = ((moonPhaseFraction / 0.5f) * 0.78f).coerceIn(0.15f, 0.80f)
            val mEnd = (eveFrac + astroSpan * litPortion).coerceAtMost(mornFrac)
            val darkStartMins = sunsetMins + (totalNightMins * mEnd).roundToInt()
            Triple(eveFrac, mEnd, "Nuit noire : ~${formatMins(darkStartMins)} – ${formatMins(astroDawnMins)}")
        }
        else -> {
            val darkPortion = (((moonPhaseFraction - 0.5f) / 0.5f) * 0.78f).coerceIn(0.18f, 0.82f)
            val mStart = (eveFrac + astroSpan * darkPortion).coerceAtMost(mornFrac)
            val darkEndMins = sunsetMins + (totalNightMins * mStart).roundToInt()
            Triple(mStart, mornFrac, "Nuit noire : ${formatMins(astroDuskMins)} – ~${formatMins(darkEndMins)}")
        }
    }

    return TrueDarkTimelineData(
        eveningTwilightEndFraction = eveFrac,
        morningTwilightStartFraction = mornFrac,
        moonLitStartFraction = moonStart,
        moonLitEndFraction = moonEnd,
        astroDuskLabel = formatMins(astroDuskMins),
        astroDawnLabel = formatMins(astroDawnMins),
        trueDarkWindowLabel = darkWindowStr,
        hasAstronomicalNight = true
    )
}

/**
 * Official International Meteor Organization (IMO) annual visual meteor shower active date windows.
 * Never fabricates activity outside official IMO date bounds and explicitly states peak date & peak ZHR.
 */
internal fun computeActiveMeteorShower(
    timezoneId: String = "Europe/Paris",
    monthOverride: Int? = null,
    dayOverride: Int? = null
): String {
    val tz = try { TimeZone.getTimeZone(timezoneId) } catch (_: Exception) { TimeZone.getTimeZone("Europe/Paris") }
    val cal = Calendar.getInstance(tz)
    val month = monthOverride ?: (cal.get(Calendar.MONTH) + 1) // 1..12
    val day = dayOverride ?: cal.get(Calendar.DAY_OF_MONTH)

    return when {
        (month == 12 && day >= 28) || (month == 1 && day <= 12) ->
            "Quadrantides (actif 28 déc.–12 janv. • pic 3–4 janv., ZHR ~80–120/h)"
        month == 4 && day in 16..25 ->
            "Lyrides (actif 16–25 avr. • pic 22 avr., ZHR ~18/h)"
        (month == 4 && day >= 19) || (month == 5 && day <= 28) ->
            "Êta Aquarides (actif 19 avr.–28 mai • pic 5–6 mai, ZHR ~40–50/h à l'aube)"
        (month == 7 && day >= 17) || (month == 8 && day <= 24) ->
            "Perséides (actif 17 juil.–24 août • pic 12–13 août, ZHR ~100/h)"
        month == 7 && day in 12..16 ->
            "Delta Aquarides Sud (actif 12 juil.–23 août • pic 30 juil., ZHR ~25/h)"
        month == 10 && day in 6..10 ->
            "Draconides (actif 6–10 oct. • pic 8–9 oct., ZHR ~10/h) & Orionides"
        (month == 10 && day >= 2) || (month == 11 && day <= 7) ->
            "Orionides (actif 2 oct.–7 nov. • pic 21–22 oct., ZHR ~20/h)"
        month == 11 && day in 6..30 ->
            "Léonides (actif 6–30 nov. • pic 17–18 nov., ZHR ~15/h)"
        month == 12 && day in 4..17 ->
            "Géminides (actif 4–17 déc. • pic 13–14 déc., ZHR ~120–150/h)"
        month == 12 && day in 18..26 ->
            "Ursides (actif 17–26 déc. • pic 22–23 déc., ZHR ~10/h)"
        else ->
            "Aucun essaim majeur actif • Météores sporadiques (~5 à 10/h sous ciel noir)"
    }
}
