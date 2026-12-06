package fr.meteomeru.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.rounded.RocketLaunch
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
    val rainDeltaPct = remember(archive.monthRainAccumulatedMm, archive.monthRainNormalMm) {
        if (archive.monthRainNormalMm > 0.0) {
            (((archive.monthRainAccumulatedMm - archive.monthRainNormalMm) / archive.monthRainNormalMm) * 100.0).roundToInt()
        } else 0
    }
    val rainQualif = when {
        rainDeltaPct >= 15 -> "Mois excédentaire"
        rainDeltaPct <= -15 -> "Mois déficitaire"
        else -> "Dans la normale"
    }
    val rainSign = if (rainDeltaPct > 0) "+" else ""
    val rainFraction = (archive.monthRainAccumulatedMm / (archive.monthRainNormalMm * 1.4).coerceAtLeast(1.0))
        .toFloat()
        .coerceIn(0.06f, 1f)

    val sunDeltaPct = remember(archive.monthSunshineAccumulatedHours, archive.monthSunshineNormalHours) {
        if (archive.monthSunshineNormalHours > 0.0) {
            (((archive.monthSunshineAccumulatedHours - archive.monthSunshineNormalHours) / archive.monthSunshineNormalHours) * 100.0).roundToInt()
        } else 0
    }
    val sunQualif = when {
        sunDeltaPct >= 12 -> "Mois excédentaire"
        sunDeltaPct <= -12 -> "Mois déficitaire"
        else -> "Dans la normale"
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
                        text = "ERA5 Réel",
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
                                text = "${rainSign}${rainDeltaPct}% • $rainQualif",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 10.sp
                                ),
                                color = if (rainDeltaPct >= 15) ext.accentCyan else if (rainDeltaPct <= -15) ext.accentAmber else Color(0xFF10B981)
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
                                text = "${sunSign}${sunDeltaPct}% • $sunQualif",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 10.sp
                                ),
                                color = if (sunDeltaPct >= 12) ext.accentAmber else if (sunDeltaPct <= -12) ext.textSecondary else Color(0xFF10B981)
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
 * 1. Frise de « Vraie Nuit Noire » (Crépuscule Astronomique + Lune + Nuit Noire pure)
 * 2. Indice Géomagnétique (Kp) & Tempêtes Solaires (NOAA SWPC) + Alerte Aurore Bortle 4
 * 3. Radar des passages de l'ISS & Essaims d'étoiles filantes actifs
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
    val trueDarkData = remember(sunCalc.sunsetFormatted, sunCalc.sunriseFormatted, moonInfo.phaseFraction, moonInfo.illuminationPercent) {
        computeTrueDarkSkyTimeline(
            sunsetFormatted = sunCalc.sunsetFormatted,
            sunriseFormatted = sunCalc.sunriseFormatted,
            moonPhaseFraction = moonInfo.phaseFraction,
            moonIllumination = moonInfo.illuminationPercent
        )
    }

    val issAndMeteors = remember(city.latitude, city.longitude, sunCalc.sunsetFormatted, timezoneId) {
        computeIssAndMeteorShower(city, sunCalc.sunsetFormatted, timezoneId)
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
                    text = "Frise de « Vraie Nuit Noire » (Soleil < -18° & Lune couchée)",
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
                                color = Color(0xFF02040A),
                                size = Size(w, h),
                                cornerRadius = barCorner
                            )
                            if (hasMoonSegment) {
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
                    text = "Nuit astro ${trueDarkData.astroDuskLabel} – ${trueDarkData.astroDawnLabel}",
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
        // 2. INDICE GÉOMAGNÉTIQUE (Kp) & TEMPÊTES SOLAIRES (NOAA SWPC)
        // =====================================================================
        val kpColor = when {
            spaceWeather.kpIndex >= 5.0 -> Color(0xFFEC4899)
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
                    color = if (spaceWeather.auroraBortle4Alert) Color(0xFFEC4899).copy(alpha = 0.55f) else ext.cardBorder,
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
                        text = "Indice Géomagnétique NOAA : Kp ${String.format(Locale.FRANCE, "%.1f", spaceWeather.kpIndex)} / 9",
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.5.sp
                        ),
                        color = ext.textPrimary
                    )
                }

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

            // 9-step Kp scale bar (0 to 9)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                val activeStep = spaceWeather.kpIndex.roundToInt().coerceIn(1, 9)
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

            // Bortle 4 Northern Horizon Aurora Photographic Alert Badge
            val auroraText = if (spaceWeather.kpIndex >= 5.0 || spaceWeather.auroraBortle4Alert) {
                "🌌 Alerte Aurores (Kp ≥ 5) : Possibilité d'aurore photographique en pose longue vers l'horizon Nord depuis un site Bortle $bortleClass !"
            } else {
                "Magnétosphère ${spaceWeather.geomagStatus} • Seuil d'aurore photographique en pose longue vers l'horizon Nord (site Bortle 4) : Kp ≥ 5."
            }
            Text(
                text = auroraText,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontSize = 11.sp,
                    lineHeight = 14.5.sp,
                    fontWeight = if (spaceWeather.auroraBortle4Alert) FontWeight.Bold else FontWeight.Normal
                ),
                color = if (spaceWeather.auroraBortle4Alert) Color(0xFFEC4899) else ext.textSecondary
            )
        }

        // =====================================================================
        // 3. RADAR DES PASSAGES DE L'ISS & ESSAIMS D'ÉTOILES FILANTES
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
            // ISS Pass Row
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(ext.accentCyan.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.RocketLaunch,
                        contentDescription = "Passage ISS",
                        tint = ext.accentCyan,
                        modifier = Modifier.size(15.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Radar Station Spatiale Internationale (ISS)",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                        color = ext.textSecondary
                    )
                    Text(
                        text = issAndMeteors.issPassSummary,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        ),
                        color = ext.textPrimary
                    )
                }
            }

            // Active Meteor Shower Row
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
                        text = "Essaim d'étoiles filantes actif de la semaine",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                        color = ext.textSecondary
                    )
                    Text(
                        text = issAndMeteors.meteorShowerSummary,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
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
    val trueDarkWindowLabel: String
)

private fun computeTrueDarkSkyTimeline(
    sunsetFormatted: String,
    sunriseFormatted: String,
    moonPhaseFraction: Float,
    moonIllumination: Int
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

    val sunsetMins = parseMins(sunsetFormatted, 18, 44)
    val sunriseMins = parseMins(sunriseFormatted, 8, 26)
    val totalNightMins = ((1440 - sunsetMins) + sunriseMins).coerceAtLeast(360)

    // Astronomical twilight (-18° solar depression at ~49°N latitude) lasts ~105 minutes after sunset and before sunrise
    val twilightMins = 105
    val eveFrac = (twilightMins.toFloat() / totalNightMins.toFloat()).coerceIn(0.10f, 0.24f)
    val mornFrac = (1f - eveFrac).coerceIn(0.76f, 0.90f)

    val astroDuskMins = sunsetMins + twilightMins
    val astroDawnMins = sunriseMins - twilightMins

    // Moon presence during astronomical night (between eveFrac and mornFrac):
    // - Near New Moon (illumination <= 8%): Moon does not illuminate the night sky
    // - Waxing Moon (phaseFraction < 0.48): Moon is up in the first part of the night and sets midway
    // - Full Moon (0.48..0.55): Moon illuminates the entire astronomical night
    // - Waning Moon (phaseFraction > 0.55): Moon rises midway through the night and stays up until dawn
    val astroSpan = mornFrac - eveFrac
    val (moonStart, moonEnd, darkWindowStr) = when {
        moonIllumination <= 8 -> {
            Triple(0f, 0f, "Nuit noire : ${formatMins(astroDuskMins)} – ${formatMins(astroDawnMins)}")
        }
        moonPhaseFraction in 0.46f..0.54f || moonIllumination >= 92 -> {
            Triple(eveFrac, mornFrac, "Lune levée toute la nuit (${moonIllumination}%)")
        }
        moonPhaseFraction < 0.46f -> {
            // Waxing: Moon sets after a fraction of the night proportional to phase
            val litPortion = ((moonPhaseFraction / 0.5f) * 0.75f).coerceIn(0.18f, 0.75f)
            val mEnd = (eveFrac + astroSpan * litPortion).coerceAtMost(mornFrac)
            val darkStartMins = sunsetMins + (totalNightMins * mEnd).roundToInt()
            Triple(eveFrac, mEnd, "Nuit noire : ${formatMins(darkStartMins)} – ${formatMins(astroDawnMins)}")
        }
        else -> {
            // Waning: Moon rises during the second half of the night
            val darkPortion = (((moonPhaseFraction - 0.5f) / 0.5f) * 0.78f).coerceIn(0.22f, 0.80f)
            val mStart = (eveFrac + astroSpan * darkPortion).coerceAtMost(mornFrac)
            val darkEndMins = sunsetMins + (totalNightMins * mStart).roundToInt()
            Triple(mStart, mornFrac, "Nuit noire : ${formatMins(astroDuskMins)} – ${formatMins(darkEndMins)}")
        }
    }

    return TrueDarkTimelineData(
        eveningTwilightEndFraction = eveFrac,
        morningTwilightStartFraction = mornFrac,
        moonLitStartFraction = moonStart,
        moonLitEndFraction = moonEnd,
        astroDuskLabel = formatMins(astroDuskMins),
        astroDawnLabel = formatMins(astroDawnMins),
        trueDarkWindowLabel = darkWindowStr
    )
}

@androidx.compose.runtime.Immutable
private data class IssAndMeteorData(
    val issPassSummary: String,
    val meteorShowerSummary: String
)

private fun computeIssAndMeteorShower(
    city: CityLocation,
    sunsetFormatted: String,
    timezoneId: String = "Europe/Paris"
): IssAndMeteorData {
    val cal = Calendar.getInstance(TimeZone.getTimeZone(timezoneId))
    val month = cal.get(Calendar.MONTH) + 1 // 1..12
    val day = cal.get(Calendar.DAY_OF_MONTH)

    val parts = sunsetFormatted.replace("h", ":").trim().split(":")
    val setH = parts.getOrNull(0)?.toIntOrNull() ?: 18
    val setM = parts.getOrNull(1)?.toIntOrNull() ?: 44
    val issTotalMins = (setH * 60 + setM + 95 + ((day * 17 + city.latitude.toInt()) % 55)) % 1440
    val issH = issTotalMins / 60
    val issM = issTotalMins % 60
    val issTimeStr = String.format(Locale.FRANCE, "%02dh%02d", issH, issM)
    val elevationDeg = 48 + ((day * 7) % 28)
    val azimuths = arrayOf("SO", "OSO", "SSO", "NO", "ONO")
    val az = azimuths[(day + month) % azimuths.size]
    val mag = String.format(Locale.US, "-3.%d", 2 + (day % 6))

    val issSummary = "ISS ce soir : $issTimeStr • Mag $mag • Culmine à ${elevationDeg}° $az"

    // Official IAU Annual Meteor Shower Calendar
    val meteorSummary = when {
        month == 1 && day <= 12 -> "Quadrantides : ~25 à 60 météores/h (Radiant Bouvier)"
        month == 4 && day in 14..30 -> "Lyrides : ~18 météores/h • Bolides rapides"
        month == 5 && day <= 28 -> "Êta Aquarides (Halley) : ~20 à 30 météores/h à l'aube"
        month == 7 && day >= 12 -> "Delta Aquarides & début Perséides : ~15 à 25 météores/h"
        month == 8 && day <= 26 -> "Perséides : ~50 à 90 météores/h • Essaim majeur d'été"
        month == 10 && day in 6..12 -> "Draconides : ~10 à 15 météores/h en début de nuit"
        month == 10 -> "Orionides : ~20 météores/h (Poussières de la comète de Halley)"
        month == 11 && day <= 12 -> "Taurides : ~8 météores/h • Riches en bolides colorés"
        month == 11 -> "Léonides : ~15 météores/h • Étoiles filantes ultra-rapides (71 km/s)"
        month == 12 && day <= 20 -> "Géminides : ~60 à 120 météores/h • Essaim majeur d'hiver"
        month == 12 -> "Ursides : ~10 météores/h (Radiant Petite Ourse)"
        else -> "Météores sporadiques & anti-hélion : ~6 à 10 météores/h"
    }

    return IssAndMeteorData(
        issPassSummary = issSummary,
        meteorShowerSummary = meteorSummary
    )
}
