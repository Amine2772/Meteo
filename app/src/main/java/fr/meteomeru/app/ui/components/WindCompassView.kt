package fr.meteomeru.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.automirrored.rounded.DirectionsBike
import androidx.compose.material.icons.rounded.DeviceThermostat
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.meteomeru.app.data.model.HourlyForecast
import fr.meteomeru.app.ui.theme.LocalExtendedColors
import fr.meteomeru.app.ui.theme.LocalWeatherUnits
import fr.meteomeru.app.ui.theme.readableOnSurface
import fr.meteomeru.app.ui.util.IosMotion
import fr.meteomeru.app.ui.util.WeatherFormatters
import fr.meteomeru.app.util.AppStrings
import fr.meteomeru.app.util.TemperatureUnit
import fr.meteomeru.app.util.isEnglish
import fr.meteomeru.app.util.tr
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

private val CARDINAL_ANGLES = floatArrayOf(0f, 90f, 180f, 270f)

@androidx.compose.runtime.Immutable
data class RoadAdherenceStatus(
    val badgeLabel: String,
    val detailText: String,
    val color: Color
)

fun computeRoadAdherenceStatus(
    temperature: Double,
    dewPoint: Double,
    currentPrecipMm: Double,
    rain24hSumMm: Double,
    windGustsKmh: Double,
    tempUnit: TemperatureUnit = TemperatureUnit.CELSIUS
): RoadAdherenceStatus {
    val safeTemp = if (temperature.isFinite()) temperature else 15.0
    val safeDew = if (dewPoint.isFinite()) dewPoint else safeTemp - 5.0
    val safePrecip = if (currentPrecipMm.isFinite()) currentPrecipMm else 0.0
    val safeRain24 = if (rain24hSumMm.isFinite()) rain24hSumMm else 0.0
    val safeGusts = if (windGustsKmh.isFinite()) windGustsKmh else 0.0
    val dewSpread = (safeTemp - safeDew).coerceAtLeast(0.0)
    return when {
        safeTemp <= 1.5 && (safePrecip >= 0.1 || safeRain24 >= 0.5 || dewSpread <= 2.0) -> {
            val freezingLabel = WeatherFormatters.formatTemperature(0.0, tempUnit, showUnitSymbol = true)
            RoadAdherenceStatus(
                badgeLabel = AppStrings.tr("Risque de verglas", "Black ice risk"),
                detailText = AppStrings.tr("Température proche de $freezingLabel sur chaussée humide", "Near-freezing temp ($freezingLabel) on wet pavement"),
                color = Color(0xFFEF4444)
            )
        }
        (safePrecip >= 0.1 || safeRain24 >= 2.0) && safeGusts >= 40.0 -> RoadAdherenceStatus(
            badgeLabel = AppStrings.tr("Chaussée glissante (pluie & vent)", "Slippery roads (rain & wind)"),
            detailText = AppStrings.tr("Pluie + vent fort : adhérence réduite en virage et freinage", "Rain + strong wind: reduced cornering & braking grip"),
            color = Color(0xFFF97316)
        )
        safePrecip >= 0.1 || safeRain24 >= 1.0 || dewSpread <= 1.5 -> RoadAdherenceStatus(
            badgeLabel = AppStrings.tr("Route mouillée (freinage)", "Wet roads (braking)"),
            detailText = AppStrings.tr("Chaussée humide : anticipez vos distances de freinage", "Wet surface: allow longer braking distances"),
            color = Color(0xFF38BDF8)
        )
        else -> RoadAdherenceStatus(
            badgeLabel = AppStrings.tr("Chaussée sèche", "Dry roads"),
            detailText = AppStrings.tr("Adhérence optimale sur le réseau routier", "Optimal grip across road network"),
            color = Color(0xFF10B981)
        )
    }
}

/**
 * Computes thermal feels-like temperature at 25 km/h (bike / e-scooter motion wind chill + rain evaporative cooling).
 */
fun computeMovingFeelsLikeAt25Kmh(
    temperatureC: Double,
    windSpeedKmh: Double,
    currentPrecipMm: Double,
    rain24hSumMm: Double
): Double {
    if (!temperatureC.isFinite() || !windSpeedKmh.isFinite()) {
        return Double.NaN
    }
    val safePrecip = if (currentPrecipMm.isFinite()) currentPrecipMm else 0.0
    val safeRain24 = if (rain24hSumMm.isFinite()) rain24hSumMm else 0.0
    val effectiveWindKmh = (windSpeedKmh * 0.65 + 25.0).coerceAtLeast(25.0)
    // Environment Canada / Météo-France wind-chill equation is physically valid ONLY for T <= 10°C.
    // Above 10°C, the formula inverts and falsely makes hot weather feel warmer; apply mild convective cooling instead.
    val baseFeelsLike = if (temperatureC <= 10.0) {
        val vPow = effectiveWindKmh.pow(0.16)
        13.12 + 0.6215 * temperatureC - 11.37 * vPow + 0.3965 * temperatureC * vPow
    } else {
        // Smooth continuity from 10°C wind chill down to mild evaporative breeze cooling above 25°C (never warmer than air temp)
        val chillAt10 = 13.12 + 0.6215 * 10.0 - 11.37 * effectiveWindKmh.pow(0.16) + 0.3965 * 10.0 * effectiveWindKmh.pow(0.16)
        val coolingAt10 = (10.0 - chillAt10).coerceAtLeast(0.0)
        val taper = ((28.0 - temperatureC) / 18.0).coerceIn(0.0, 1.0)
        temperatureC - coolingAt10 * taper * 0.65
    }
    val wetPenalty = when {
        safePrecip >= 0.2 -> 2.2
        safePrecip >= 0.1 || safeRain24 >= 5.0 -> 1.4
        else -> 0.0
    }
    return baseFeelsLike - wetPenalty
}

@Composable
fun WindCompassView(
    degrees: Int,
    speedKmh: Double,
    gustsKmh: Double,
    hourly: List<HourlyForecast> = emptyList(),
    temperature: Double = 11.0,
    precipitation: Double = 0.0,
    rain24hSum: Double = 0.0,
    dewPoint: Double = 9.0,
    isDirectionAvailable: Boolean = true,
    modifier: Modifier = Modifier
) {
    val units = LocalWeatherUnits.current
    val ext = LocalExtendedColors.current
    val isEn = isEnglish()

    // Shortest-arc cumulative rotation prevents 350° backwards spins across North (0°/360°),
    // tracked in a plain FloatArray(1) with zero extra recompositions and read strictly inside onDrawBehind!
    val angleTracker = remember { FloatArray(1) { degrees.toFloat() } }
    val shortestTarget = remember(degrees) {
        val next = IosMotion.shortestCompassTargetAngle(angleTracker[0], degrees)
        angleTracker[0] = next
        next
    }
    val animatedDegreesState = animateFloatAsState(
        targetValue = shortestTarget,
        animationSpec = IosMotion.FluidFloatSpring,
        label = "wind_rotation"
    )

    val cardinal = remember(degrees, isDirectionAvailable, isEn) {
        if (isDirectionAvailable) WeatherFormatters.getWindDirectionCardinal(degrees) else AppStrings.tr("N/D", "N/A")
    }
    val directionFullName = remember(degrees, isDirectionAvailable, isEn) {
        if (isDirectionAvailable) WeatherFormatters.getWindDirectionFullName(degrees) else AppStrings.tr("Indisponible", "Unavailable")
    }
    val (beaufortLabel, _) = remember(speedKmh, isEn) { WeatherFormatters.getBeaufortScale(speedKmh) }

    // Commuting / Cycling impact calculation
    val (mobilityTitle, mobilityColor, mobilityDesc) = remember(gustsKmh, directionFullName, units.windSpeed, isEn) {
        val gustFmt = WeatherFormatters.formatWindSpeed(gustsKmh, units.windSpeed)
        when {
            gustsKmh < 22.0 -> Triple(
                AppStrings.tr("Idéal vélo & trottinette", "Ideal for bike & scooter"),
                Color(0xFF10B981),
                AppStrings.tr("Prise au vent très faible. Trajet fluide et aisé sur toutes les routes.", "Very light headwind drag. Smooth ride across all roads.")
            )
            gustsKmh < 38.0 -> Triple(
                AppStrings.tr("Vent sensible", "Noticeable wind"),
                Color(0xFFF59E0B),
                AppStrings.tr("Rouler à découvert sera modérément éprouvant face au vent sur les plateaux dégagés.", "Exposed sections and open ridges will feel moderately demanding.")
            )
            gustsKmh < 55.0 -> Triple(
                AppStrings.tr("Trajet éprouvant", "Challenging ride"),
                Color(0xFFF97316),
                AppStrings.tr("Rouler à découvert sera éprouvant : rafales à $gustFmt déstabilisantes, prudence aux carrefours.", "Open riding is demanding: $gustFmt crosswind gusts, use care at intersections.")
            )
            else -> Triple(
                AppStrings.tr("Fort coup de vent", "Strong gusts / gale"),
                Color(0xFFEF4444),
                AppStrings.tr("Trajets à découvert déconseillés pour les 2 roues légers et trottinettes.", "Exposed two-wheeler and e-scooter trips are discouraged.")
            )
        }
    }

    val movingFeelsLike25 = remember(temperature, speedKmh, precipitation, rain24hSum) {
        computeMovingFeelsLikeAt25Kmh(temperature, speedKmh, precipitation, rain24hSum)
    }

    val gearAdvice = remember(movingFeelsLike25, precipitation, gustsKmh, units.windSpeed, isEn) {
        when {
            movingFeelsLike25 <= 5 && precipitation >= 0.1 -> AppStrings.tr("Gants chauds & coupe-vent étanche indispensables", "Warm gloves & waterproof windbreaker essential")
            movingFeelsLike25 <= 5 -> AppStrings.tr("Gants & veste coupe-vent thermique conseillés", "Thermal gloves & windproof jacket advised")
            precipitation >= 0.1 -> AppStrings.tr("Coupe-vent imperméable & surpantalon conseillés", "Waterproof shell & overtrousers advised")
            movingFeelsLike25 <= 11 -> AppStrings.tr("Coupe-vent respirant recommandé à ${WeatherFormatters.formatWindSpeed(25.0, units.windSpeed)}", "Breathable windbreaker advised at ${WeatherFormatters.formatWindSpeed(25.0, units.windSpeed)}")
            else -> AppStrings.tr("Tenue légère adaptée", "Light activewear suitable")
        }
    }

    val roadStatus = remember(temperature, dewPoint, precipitation, rain24hSum, gustsKmh, units.temperature, isEn) {
        computeRoadAdherenceStatus(temperature, dewPoint, precipitation, rain24hSum, gustsKmh, units.temperature)
    }

    // Day slots wind analysis restricted to normal commuting hours (06h00 – 21h00)
    val daySlotSummary = remember(hourly, speedKmh, gustsKmh, units.windSpeed, isEn) {
        val commutingHours = hourly.take(18).filter { item ->
            val h = item.hourLabel.substringBefore("h").substringBefore(":").toIntOrNull() ?: 12
            h in 6..21
        }.ifEmpty { hourly.take(12) }

        if (commutingHours.isNotEmpty()) {
            val firstHourNum = hourly.firstOrNull()?.hourLabel?.substringBefore("h")?.substringBefore(":")?.toIntOrNull() ?: 12
            val isNowCommutingHour = firstHourNum in 6..21
            val calmest = commutingHours.minByOrNull { it.windSpeed }
            val peak = commutingHours.maxByOrNull { it.windGusts }

            val useCurrentAsBest = isNowCommutingHour && (calmest == null || calmest == hourly.firstOrNull() || speedKmh <= calmest.windSpeed + 0.6)
            val bestLabel = if (useCurrentAsBest) {
                AppStrings.tr("maintenant (${WeatherFormatters.formatWindSpeed(speedKmh, units.windSpeed)})", "now (${WeatherFormatters.formatWindSpeed(speedKmh, units.windSpeed)})")
            } else {
                val calmHourFormatted = calmest?.hourLabel?.let { WeatherFormatters.formatLocalizedHour(it) }
                    ?: AppStrings.tr("10h", "10:00")
                AppStrings.tr(
                    "vers $calmHourFormatted (${WeatherFormatters.formatWindSpeed(calmest?.windSpeed ?: speedKmh, units.windSpeed)})",
                    "around $calmHourFormatted (${WeatherFormatters.formatWindSpeed(calmest?.windSpeed ?: speedKmh, units.windSpeed)})"
                )
            }
            val peakHourFormatted = peak?.hourLabel?.let { WeatherFormatters.formatLocalizedHour(it) }
                ?: AppStrings.tr("06h", "06:00")
            val peakGustFmt = WeatherFormatters.formatWindSpeed(peak?.windGusts ?: gustsKmh, units.windSpeed)
            AppStrings.tr(
                "Meilleur créneau : $bestLabel • Pic : $peakHourFormatted ($peakGustFmt)",
                "Best slot: $bestLabel • Peak: $peakHourFormatted ($peakGustFmt)"
            )
        } else {
            null
        }
    }

    val isNotableWind = speedKmh >= 20.0 || gustsKmh >= 35.0
    var showMobilityDetails by rememberSaveable(isNotableWind) {
        androidx.compose.runtime.mutableStateOf(isNotableWind)
    }

    val arrowHeadPath = remember { Path() }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("wind_compass_view")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // Compass Graphic with explicit N, E, S, O cardinal markers and airflow vector arrow cached via drawWithCache
            Box(
                modifier = Modifier.size(92.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "N",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold
                    ),
                    color = ext.accentCyan,
                    modifier = Modifier.align(Alignment.TopCenter)
                )
                Text(
                    text = "S",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = ext.textSecondary,
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
                Text(
                    text = tr("O", "W"),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = ext.textSecondary,
                    modifier = Modifier.align(Alignment.CenterStart)
                )
                Text(
                    text = "E",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = ext.textSecondary,
                    modifier = Modifier.align(Alignment.CenterEnd)
                )

                val ringColor = ext.cardBorder
                val tickColor = ext.textTertiary
                val centerDotColor = ext.textPrimary
                val compassAccent = ext.accentCyan
                Spacer(
                    modifier = Modifier
                        .size(64.dp)
                        .drawWithCache {
                            val center = Offset(size.width / 2f, size.height / 2f)
                            val radius = size.minDimension / 2f - 2.dp.toPx()
                            val ringStrokeWidth = 1.8.dp.toPx()
                            val ringStroke = Stroke(width = ringStrokeWidth)
                            val tickInset = 4.dp.toPx()
                            val tipY = center.y - radius + 5.dp.toPx()
                            val tailY = center.y + radius - 6.dp.toPx()
                            val shaftEndOffset = Offset(center.x, tipY + 4.dp.toPx())
                            val shaftStartOffset = Offset(center.x, tailY)
                            val shaftStrokeWidth = 2.5.dp.toPx()
                            val tailDotRadius = 2.8.dp.toPx()
                            val centerDotRadius = 2.5.dp.toPx()

                            val tickStartOffsets = Array(CARDINAL_ANGLES.size) { i ->
                                val rad = Math.toRadians(CARDINAL_ANGLES[i].toDouble())
                                Offset(
                                    (center.x + (radius - tickInset) * sin(rad)).toFloat(),
                                    (center.y - (radius - tickInset) * cos(rad)).toFloat()
                                )
                            }
                            val tickEndOffsets = Array(CARDINAL_ANGLES.size) { i ->
                                val rad = Math.toRadians(CARDINAL_ANGLES[i].toDouble())
                                Offset(
                                    (center.x + radius * sin(rad)).toFloat(),
                                    (center.y - radius * cos(rad)).toFloat()
                                )
                            }
                            val shaftColor = compassAccent.copy(alpha = 0.85f)
                            val tailDotColor = compassAccent.copy(alpha = 0.65f)

                            arrowHeadPath.rewind()
                            arrowHeadPath.moveTo(center.x, tipY)
                            arrowHeadPath.lineTo(center.x - 5.5.dp.toPx(), tipY + 9.dp.toPx())
                            arrowHeadPath.lineTo(center.x, tipY + 6.5.dp.toPx())
                            arrowHeadPath.lineTo(center.x + 5.5.dp.toPx(), tipY + 9.dp.toPx())
                            arrowHeadPath.close()

                            onDrawBehind {
                                drawCircle(
                                    color = ringColor,
                                    radius = radius,
                                    center = center,
                                    style = ringStroke
                                )

                                for (i in CARDINAL_ANGLES.indices) {
                                    drawLine(
                                        color = if (i == 0) compassAccent else tickColor,
                                        start = tickStartOffsets[i],
                                        end = tickEndOffsets[i],
                                        strokeWidth = ringStrokeWidth
                                    )
                                }

                                if (isDirectionAvailable) {
                                    val flowDirectionDegrees = animatedDegreesState.value + 180f
                                    rotate(degrees = flowDirectionDegrees, pivot = center) {
                                        drawLine(
                                            color = shaftColor,
                                            start = shaftStartOffset,
                                            end = shaftEndOffset,
                                            strokeWidth = shaftStrokeWidth
                                        )

                                        drawCircle(
                                            color = tailDotColor,
                                            radius = tailDotRadius,
                                            center = shaftStartOffset
                                        )

                                        drawPath(path = arrowHeadPath, color = compassAccent)
                                        drawCircle(color = centerDotColor, radius = centerDotRadius, center = center)
                                    }
                                } else {
                                    drawCircle(color = centerDotColor.copy(alpha = 0.5f), radius = centerDotRadius, center = center)
                                }
                            }
                        }
                )
            }

            Spacer(modifier = Modifier.width(14.dp))

            // Wind details (synchronized unit formatting across all cards)
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = WeatherFormatters.formatWindSpeed(speedKmh, units.windSpeed),
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 22.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = tr(
                        "Rafales jusqu'à ${WeatherFormatters.formatWindSpeed(gustsKmh, units.windSpeed)}",
                        "Gusts up to ${WeatherFormatters.formatWindSpeed(gustsKmh, units.windSpeed)}"
                    ),
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = if (gustsKmh >= 50.0) ext.accentAmber else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "$cardinal • $beaufortLabel",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        val mobilityArrowRotationState = animateFloatAsState(
            targetValue = if (showMobilityDetails) 180f else 0f,
            animationSpec = IosMotion.SnappyFloatSpring,
            label = "mobility_arrow_rotation"
        )
        val mobilityBgColorState = animateColorAsState(
            targetValue = if (showMobilityDetails) mobilityColor.copy(alpha = 0.09f) else ext.subtleSurface,
            animationSpec = IosMotion.ColorSpring,
            label = "mobility_bg_color"
        )
        val mobilityBorderColorState = animateColorAsState(
            targetValue = if (showMobilityDetails) mobilityColor.copy(alpha = 0.50f) else mobilityColor.copy(alpha = 0.30f),
            animationSpec = IosMotion.ColorSpring,
            label = "mobility_border_color"
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .drawWithCache {
                    val cr = androidx.compose.ui.geometry.CornerRadius(12.dp.toPx(), 12.dp.toPx())
                    val sw = 1.dp.toPx()
                    val hs = sw / 2f
                    val stroke = Stroke(width = sw)
                    val tl = Offset(hs, hs)
                    val sz = androidx.compose.ui.geometry.Size(
                        (size.width - sw).coerceAtLeast(0f),
                        (size.height - sw).coerceAtLeast(0f)
                    )
                    onDrawBehind {
                        drawRoundRect(color = mobilityBgColorState.value, cornerRadius = cr)
                        drawRoundRect(
                            color = mobilityBorderColorState.value,
                            topLeft = tl,
                            size = sz,
                            cornerRadius = cr,
                            style = stroke
                        )
                    }
                }
                .clickable { showMobilityDetails = !showMobilityDetails }
                .padding(horizontal = 10.dp, vertical = 8.dp)
                .testTag("toggle_mobility_details_button")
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
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.DirectionsBike,
                            contentDescription = tr("Trajets vélo et micro-mobilité", "Bike and micro-mobility trips"),
                            tint = mobilityColor.readableOnSurface(ext.isDark),
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        AutoResizedText(
                            text = tr("Trajets Vélo & Micro-mobilité", "Bike & Micro-Mobility Trips"),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.5.sp
                            ),
                            minFontSize = 10.sp,
                            color = ext.textPrimary,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                    }

                    Spacer(modifier = Modifier.width(6.dp))

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(mobilityColor.copy(alpha = 0.18f))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            AutoResizedText(
                                text = mobilityTitle,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 10.sp
                                ),
                                minFontSize = 10.sp,
                                color = mobilityColor.readableOnSurface(ext.isDark),
                                maxLines = 1,
                                softWrap = false
                            )
                        }

                        Spacer(modifier = Modifier.width(6.dp))

                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(
                                    if (showMobilityDetails) mobilityColor.copy(alpha = 0.22f)
                                    else ext.pillBackground
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ExpandMore,
                                contentDescription = if (showMobilityDetails) tr("Réduire", "Collapse") else tr("Ouvrir", "Expand"),
                                tint = mobilityColor.readableOnSurface(ext.isDark),
                                modifier = Modifier
                                    .size(16.dp)
                                    .graphicsLayer { rotationZ = mobilityArrowRotationState.value }
                            )
                        }
                    }
                }

                daySlotSummary?.let { summaryText ->
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Schedule,
                            contentDescription = null,
                            tint = ext.accentCyan,
                            modifier = Modifier.size(12.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        AutoResizedText(
                            text = summaryText,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Medium
                            ),
                            minFontSize = 10.sp,
                            color = ext.accentCyan,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // Always-visible dynamic motion feels-like at 25 km/h & road adherence pills
                Spacer(modifier = Modifier.height(6.dp))
                val density = LocalDensity.current
                val screenWidthDp = with(density) { LocalWindowInfo.current.containerSize.width.toDp().value.toInt() }
                val stackMobilityBadges = density.fontScale >= 1.3f || (screenWidthDp in 1..359)
                val feelsAt25Text = tr(
                    "Ressenti ${WeatherFormatters.formatWindSpeed(25.0, units.windSpeed)} : ${WeatherFormatters.formatTemperature(movingFeelsLike25, units.temperature, showUnitSymbol = true)}",
                    "Feels at ${WeatherFormatters.formatWindSpeed(25.0, units.windSpeed)}: ${WeatherFormatters.formatTemperature(movingFeelsLike25, units.temperature, showUnitSymbol = true)}"
                )

                if (stackMobilityBadges) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(7.dp))
                                .background(ext.pillBackground)
                                .border(0.5.dp, ext.accentCyan.copy(alpha = 0.35f), RoundedCornerShape(7.dp))
                                .padding(horizontal = 6.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeviceThermostat,
                                contentDescription = null,
                                tint = ext.accentCyan,
                                modifier = Modifier.size(11.dp)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            AutoResizedText(
                                text = feelsAt25Text,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                minFontSize = 8.sp,
                                color = ext.textPrimary,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(7.dp))
                                .background(roadStatus.color.copy(alpha = 0.16f))
                                .border(0.5.dp, roadStatus.color.copy(alpha = 0.45f), RoundedCornerShape(7.dp))
                                .padding(horizontal = 6.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.WarningAmber,
                                contentDescription = null,
                                tint = roadStatus.color.readableOnSurface(ext.isDark),
                                modifier = Modifier.size(11.dp)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            AutoResizedText(
                                text = roadStatus.badgeLabel,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                minFontSize = 8.sp,
                                color = roadStatus.color.readableOnSurface(ext.isDark),
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Dynamic feels-like at 25 km/h badge
                        Row(
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .clip(RoundedCornerShape(7.dp))
                                .background(ext.pillBackground)
                                .border(0.5.dp, ext.accentCyan.copy(alpha = 0.35f), RoundedCornerShape(7.dp))
                                .padding(horizontal = 6.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeviceThermostat,
                                contentDescription = null,
                                tint = ext.accentCyan,
                                modifier = Modifier.size(11.dp)
                            )
                            Spacer(modifier = Modifier.width(2.5.dp))
                            AutoResizedText(
                                text = feelsAt25Text,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                minFontSize = 8.sp,
                                color = ext.textPrimary,
                                maxLines = 1,
                                softWrap = false
                            )
                        }

                        // Road condition & grip badge
                        Row(
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .clip(RoundedCornerShape(7.dp))
                                .background(roadStatus.color.copy(alpha = 0.16f))
                                .border(0.5.dp, roadStatus.color.copy(alpha = 0.45f), RoundedCornerShape(7.dp))
                                .padding(horizontal = 6.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.WarningAmber,
                                contentDescription = null,
                                tint = roadStatus.color.readableOnSurface(ext.isDark),
                                modifier = Modifier.size(11.dp)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            AutoResizedText(
                                text = roadStatus.badgeLabel,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                minFontSize = 8.sp,
                                color = roadStatus.color.readableOnSurface(ext.isDark),
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }

                AnimatedVisibility(
                    visible = showMobilityDetails,
                    enter = IosMotion.AccordionEnter,
                    exit = IosMotion.AccordionExit
                ) {
                    Column(modifier = Modifier.padding(top = 6.dp)) {
                        val capitalizedDir = directionFullName.replaceFirstChar { it.uppercase(AppStrings.locale) }
                        Text(
                            text = tr(
                                "$capitalizedDir (${WeatherFormatters.formatWindSpeed(speedKmh, units.windSpeed)}, rafales à ${WeatherFormatters.formatWindSpeed(gustsKmh, units.windSpeed)}).",
                                "$capitalizedDir (${WeatherFormatters.formatWindSpeed(speedKmh, units.windSpeed)}, gusts up to ${WeatherFormatters.formatWindSpeed(gustsKmh, units.windSpeed)})."
                            ),
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.sp
                            ),
                            color = ext.textPrimary
                        )
                        Text(
                            text = tr("$mobilityDesc Équipement : $gearAdvice.", "$mobilityDesc Gear: $gearAdvice."),
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 10.5.sp,
                                lineHeight = 14.sp
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
