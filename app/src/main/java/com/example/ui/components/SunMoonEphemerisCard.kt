package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.NightlightRound
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Stars
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.WbTwilight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.CurrentConditions
import com.example.data.model.DailyForecast
import com.example.data.model.HourlyForecast
import com.example.ui.theme.LocalExtendedColors
import com.example.ui.theme.LocalWeatherUnits
import com.example.ui.theme.WeatherAmber
import com.example.ui.theme.WeatherCyan
import com.example.ui.util.WeatherFormatters
import com.example.util.WeatherUnits
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.WaterDrop
import java.util.Calendar
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.round
import kotlin.math.sin

/**
 * Astronomical Moon Phase computation helper based on synodic lunar month (29.53058867 days).
 */
@androidx.compose.runtime.Immutable
data class MoonPhaseInfo(
    val phaseName: String,
    val illuminationPercent: Int,
    val phaseFraction: Float, // 0.0 (New) -> 0.5 (Full) -> 1.0 (New)
    val description: String
)

object MoonCalculator {
    // Reference New Moon: Jan 11, 2024 at 11:57 UTC (in milliseconds epoch)
    private const val KNOWN_NEW_MOON_MILLIS = 1704974220000L
    private const val SYNODIC_MONTH_MILLIS = 29.53058867 * 24.0 * 60.0 * 60.0 * 1000.0

    fun calculateCurrentMoon(currentTimeMillis: Long = System.currentTimeMillis()): MoonPhaseInfo {
        val diffMillis = currentTimeMillis - KNOWN_NEW_MOON_MILLIS
        val cycles = diffMillis / SYNODIC_MONTH_MILLIS
        val phaseFraction = ((cycles % 1.0) + 1.0) % 1.0 // Normalized 0.0 .. 1.0

        // Illumination: 0% at New Moon (0.0 or 1.0), 100% at Full Moon (0.50)
        // Formula: (1 - cos(2 * PI * phaseFraction)) / 2
        val illuminationFraction = (1.0 - cos(2.0 * PI * phaseFraction)) / 2.0
        val illuminationPercent = (illuminationFraction * 100.0).toInt().coerceIn(0, 100)

        val (name, desc) = when {
            phaseFraction < 0.03 || phaseFraction >= 0.97 ->
                Pair("Nouvelle Lune", "Disque sombre invisible • Ciel étoilé optimal")
            phaseFraction < 0.22 ->
                Pair("Premier Croissant", "Fin croissant d'or au couchant")
            phaseFraction < 0.28 ->
                Pair("Premier Quartier", "Demi-lune visible dès l'après-midi")
            phaseFraction < 0.47 ->
                Pair("Gibbeuse Croissante", "Forte clarté nocturne montante")
            phaseFraction < 0.53 ->
                Pair("Pleine Lune", "Disque lunaire 100% illuminé toute la nuit")
            phaseFraction < 0.72 ->
                Pair("Gibbeuse Décroissante", "Lumière douce déclinante")
            phaseFraction < 0.78 ->
                Pair("Dernier Quartier", "Demi-lune visible en fin de nuit")
            else ->
                Pair("Dernier Croissant", "Faucille d'argent à l'aube")
        }

        return MoonPhaseInfo(
            phaseName = name,
            illuminationPercent = illuminationPercent,
            phaseFraction = phaseFraction.toFloat(),
            description = desc
        )
    }
}

/**
 * Solar Ephemeris & Daylight remaining helper.
 */
@androidx.compose.runtime.Immutable
data class SunTimeCalculation(
    val sunriseFormatted: String,
    val sunsetFormatted: String,
    val totalDaylightMinutes: Int,
    val totalDaylightLabel: String,
    val remainingDaylightMinutes: Int,
    val remainingDaylightLabel: String,
    val sunProgressFraction: Float, // 0.0f at sunrise, 1.0f at sunset
    val isDaytime: Boolean,
    val statusBadge: String,
    val nightProgressFraction: Float = 0.0f // 0.0f at sunset, 1.0f at next sunrise
)

fun calculateSunTime(
    sunriseRaw: String,
    sunsetRaw: String,
    currentLocalTimeRaw: String? = null
): SunTimeCalculation {
    // Parse sunrise "07h45" or "07:45" or ISO "2026-10-10T07:45"
    fun parseMinutes(str: String, defaultHour: Int, defaultMin: Int): Int {
        val timePart = str.substringAfter("T", str).replace("h", ":").trim()
        val parts = timePart.split(":")
        return if (parts.size >= 2) {
            val h = parts[0].toIntOrNull()?.coerceIn(0, 23) ?: defaultHour
            val m = parts[1].take(2).toIntOrNull()?.coerceIn(0, 59) ?: defaultMin
            h * 60 + m
        } else {
            defaultHour * 60 + defaultMin
        }
    }

    val sunriseMins = parseMinutes(sunriseRaw, 7, 30)
    val sunsetMins = parseMinutes(sunsetRaw, 19, 30)

    val parsedLocalMins = currentLocalTimeRaw?.takeIf { it.isNotBlank() }?.let { raw ->
        val timePart = raw.substringAfter("T", raw).replace("h", ":").trim()
        val parts = timePart.split(":")
        if (parts.size >= 2) {
            val h = parts[0].toIntOrNull()
            val m = parts[1].take(2).toIntOrNull()
            if (h != null && m != null && h in 0..23 && m in 0..59) h * 60 + m else null
        } else null
    }
    val currentMins = parsedLocalMins ?: run {
        val cal = Calendar.getInstance(java.util.TimeZone.getTimeZone("Europe/Paris"))
        cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
    }

    val totalDayMins = (sunsetMins - sunriseMins).coerceAtLeast(60)
    val totalHours = totalDayMins / 60
    val totalMinsRemainder = totalDayMins % 60
    val totalLabel = "${totalHours}h ${String.format(Locale.FRANCE, "%02d", totalMinsRemainder)}min"

    val isDaytime = currentMins in sunriseMins..sunsetMins

    val (remainingMins, remainingLabel, badge) = when {
        currentMins < sunriseMins -> {
            val tillSunrise = sunriseMins - currentMins
            val h = tillSunrise / 60
            val m = tillSunrise % 60
            Triple(totalDayMins, "Aube • Lever dans ${if (h > 0) "${h}h " else ""}${m}min", "Aube")
        }
        currentMins in sunriseMins..sunsetMins -> {
            val left = sunsetMins - currentMins
            val h = left / 60
            val m = left % 60
            Triple(left, "Il reste ${if (h > 0) "${h}h " else ""}${m}min de jour", "Plein jour")
        }
        else -> {
            val tillNext = (24 * 60 - currentMins) + sunriseMins
            val h = tillNext / 60
            val m = tillNext % 60
            Triple(0, "Coucher passé • Prochain lever dans ${h}h ${m}min", "Nuit")
        }
    }

    val progress = if (isDaytime) {
        ((currentMins - sunriseMins).toFloat() / totalDayMins.toFloat()).coerceIn(0f, 1f)
    } else if (currentMins > sunsetMins) {
        1.0f
    } else {
        0.0f
    }

    val totalNightMins = ((24 * 60 - sunsetMins) + sunriseMins).coerceAtLeast(60)
    val nightProgress = when {
        isDaytime -> 0f
        currentMins > sunsetMins -> ((currentMins - sunsetMins).toFloat() / totalNightMins.toFloat()).coerceIn(0.04f, 0.96f)
        else -> (((24 * 60 - sunsetMins) + currentMins).toFloat() / totalNightMins.toFloat()).coerceIn(0.04f, 0.96f)
    }

    // Pretty format times e.g. "07h45"
    fun formatH(mins: Int): String {
        val h = mins / 60
        val m = mins % 60
        return String.format(Locale.FRANCE, "%02dh%02d", h, m)
    }

    return SunTimeCalculation(
        sunriseFormatted = formatH(sunriseMins),
        sunsetFormatted = formatH(sunsetMins),
        totalDaylightMinutes = totalDayMins,
        totalDaylightLabel = totalLabel,
        remainingDaylightMinutes = remainingMins,
        remainingDaylightLabel = remainingLabel,
        sunProgressFraction = progress,
        isDaytime = isDaytime,
        statusBadge = badge,
        nightProgressFraction = nightProgress
    )
}

/**
 * Carte Éphéméride Solaire & Lunaire complète :
 * 1. Heure de lever et de coucher du soleil.
 * 2. Durée du jour restante (avec progression solaire).
 * 3. Phase actuelle de la lune (avec pourcentage d'illumination et rendu 3D de la lune).
 * 4. Score d'observation astronomique (Stargazing Index & Indice de Bortle officiel).
 */
@Composable
fun SunMoonEphemerisCard(
    todayForecast: DailyForecast?,
    current: CurrentConditions,
    hourly: List<HourlyForecast> = emptyList(),
    city: com.example.data.model.CityLocation = com.example.data.model.CityLocation.MERU,
    spaceWeather: com.example.data.model.SpaceWeatherInfo = com.example.data.model.SpaceWeatherInfo(),
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SunCyclesAndMoonCard(
            todayForecast = todayForecast,
            current = current,
            city = city
        )
        AstroNightSkyCard(
            todayForecast = todayForecast,
            current = current,
            hourly = hourly,
            city = city,
            spaceWeather = spaceWeather
        )
    }
}

@Composable
fun SunCyclesAndMoonCard(
    todayForecast: DailyForecast?,
    current: CurrentConditions,
    city: com.example.data.model.CityLocation = com.example.data.model.CityLocation.MERU,
    modifier: Modifier = Modifier
) {
    val sunriseRaw = todayForecast?.sunrise ?: "07h30"
    val sunsetRaw = todayForecast?.sunset ?: "19h30"

    val sunCalc = remember(sunriseRaw, sunsetRaw, current.timeFormatted) {
        calculateSunTime(sunriseRaw, sunsetRaw, current.timeFormatted)
    }

    val moonInfo = remember(todayForecast?.dateLabel) {
        MoonCalculator.calculateCurrentMoon()
    }

    val arcPath = remember { Path() }
    val passedPath = remember { Path() }
    val crescentPath = remember { Path() }
    val sunArcGradient = remember {
        Brush.horizontalGradient(listOf(Color(0xFFFBBF24), Color(0xFFFB923C)))
    }
    val nightArcGradient = remember {
        Brush.horizontalGradient(listOf(Color(0xFF818CF8), Color(0xFFE2E8F0)))
    }

    val subtlePulse = 1.0f

    val ext = LocalExtendedColors.current
    val cardBg = ext.cardBackground
    val cardBorder = ext.cardBorder
    val subtleBg = ext.subtleSurface
    val subtleBorder = ext.divider
    val horizonLineColor = ext.divider

    var showMoonEgg by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .drawWithCache {
                val corner = CornerRadius(24.dp.toPx(), 24.dp.toPx())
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
            .testTag("ephemeris_sun_moon_card")
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
            // Header with Sun & Moon badge
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { showMoonEgg = !showMoonEgg },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f, fill = false),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val headerIconGradient = remember {
                        Brush.linearGradient(listOf(Color(0xFFF59E0B), Color(0xFF6366F1)))
                    }
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(headerIconGradient),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WbTwilight,
                            contentDescription = "Éphéméride",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = "Soleil & Lune",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                letterSpacing = 0.2.sp
                            ),
                            maxLines = 1,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Cycles du soleil et de la lune",
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                            maxLines = 1,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                // Status Badge (Fixed width / single-line, prevents ugly wrapping)
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            if (sunCalc.isDaytime) Color(0xFFF59E0B).copy(alpha = 0.18f)
                            else Color(0xFF818CF8).copy(alpha = 0.18f)
                        )
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = sunCalc.statusBadge,
                        maxLines = 1,
                        softWrap = false,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.5.sp
                        ),
                        color = if (sunCalc.isDaytime) Color(0xFFFBBF24) else Color(0xFFA5B4FC)
                    )
                }
            }

            // Subtle Astronomy Easter Egg
            AnimatedVisibility(
                visible = showMoonEgg,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0x336366F1))
                        .border(1.dp, Color(0xFF818CF8).copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                        .clickable { showMoonEgg = false }
                        .padding(12.dp)
                ) {
                    Text(
                        text = "🔭 Easter Egg : La Lune s'éloigne de nous de 3,8 cm par an ! Mais elle illumine toujours fidèlement le ciel de ${city.name} 🌙✨",
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        color = ext.textPrimary
                    )
                }
            }

            // =========================================================================
            // SECTION 1: SOLEIL (LEVER, COUCHER ET DURÉE DU JOUR RESTANTE)
            // =========================================================================
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .drawWithCache {
                        val corner = CornerRadius(16.dp.toPx(), 16.dp.toPx())
                        val strokeW = 1.dp.toPx()
                        val halfStroke = strokeW / 2f
                        val borderStroke = Stroke(width = strokeW)
                        val borderTopLeft = Offset(halfStroke, halfStroke)
                        val borderSize = Size(size.width - strokeW, size.height - strokeW)
                        onDrawBehind {
                            drawRoundRect(color = subtleBg, cornerRadius = corner)
                            drawRoundRect(
                                color = subtleBorder,
                                topLeft = borderTopLeft,
                                size = borderSize,
                                cornerRadius = corner,
                                style = borderStroke
                            )
                        }
                    }
                    .padding(14.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    // Sunrise and Sunset times row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Lever
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFFF59E0B).copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.WbSunny,
                                    contentDescription = "Lever du soleil",
                                    tint = Color(0xFFFBBF24),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = "Lever",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = sunCalc.sunriseFormatted,
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = ext.textPrimary
                                )
                            }
                        }

                        // Durée totale du jour
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "Durée du jour",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = sunCalc.totalDaylightLabel,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    color = ext.accentCyan
                                )
                            )
                        }

                        // Coucher
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = "Coucher",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = sunCalc.sunsetFormatted,
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = ext.textPrimary
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFFEA580C).copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.WbTwilight,
                                    contentDescription = "Coucher du soleil",
                                    tint = Color(0xFFFB923C),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    // Trajectoire en arc temps réel (Arc Solaire doré le jour / Arc Nocturne argenté la nuit) via Modifier.drawWithCache
                    Spacer(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .graphicsLayer()
                            .drawWithCache {
                                val w = size.width
                                val h = size.height

                                val p0X = 18f
                                val p0Y = h - 6f
                                val p1X = w * 0.5f
                                val p1Y = -6f
                                val p2X = w - 18f
                                val p2Y = h - 6f

                                arcPath.rewind()
                                arcPath.moveTo(p0X, p0Y)
                                arcPath.quadraticTo(p1X, p1Y, p2X, p2Y)

                                val isDayArc = sunCalc.isDaytime
                                val baseTrackColor = if (isDayArc) {
                                    Color(0xFFF59E0B).copy(alpha = 0.28f)
                                } else {
                                    Color(0xFF94A3B8).copy(alpha = 0.28f)
                                }
                                val trackStroke = Stroke(width = 2.5f, cap = StrokeCap.Round)
                                val passedStroke = Stroke(width = 3.8f, cap = StrokeCap.Round)

                                val activeT = if (isDayArc) {
                                    sunCalc.sunProgressFraction.coerceIn(0.03f, 0.97f)
                                } else {
                                    sunCalc.nightProgressFraction.coerceIn(0.04f, 0.96f)
                                }

                                val oneMinusT = 1f - activeT
                                val cursorX = oneMinusT * oneMinusT * p0X + 2f * oneMinusT * activeT * p1X + activeT * activeT * p2X
                                val cursorY = oneMinusT * oneMinusT * p0Y + 2f * oneMinusT * activeT * p1Y + activeT * activeT * p2Y
                                val cursorCenter = Offset(cursorX, cursorY)

                                if (activeT > 0f) {
                                    passedPath.rewind()
                                    passedPath.moveTo(p0X, p0Y)
                                    val steps = 28
                                    for (step in 1..(steps * activeT).toInt().coerceAtLeast(1)) {
                                        val frac = (step.toFloat() / steps.toFloat()).coerceAtMost(activeT)
                                        val omt = 1f - frac
                                        val sx = omt * omt * p0X + 2f * omt * frac * p1X + frac * frac * p2X
                                        val sy = omt * omt * p0Y + 2f * omt * frac * p1Y + frac * frac * p2Y
                                        passedPath.lineTo(sx, sy)
                                    }
                                }

                                val cursorGlowBrush = if (isDayArc) {
                                    Brush.radialGradient(
                                        colors = listOf(Color(0xFFFFD166).copy(alpha = 0.75f), Color.Transparent),
                                        center = cursorCenter,
                                        radius = 18f
                                    )
                                } else {
                                    Brush.radialGradient(
                                        colors = listOf(
                                            Color(0xFFC7D2FE).copy(alpha = 0.78f),
                                            Color(0xFF818CF8).copy(alpha = 0.35f),
                                            Color.Transparent
                                        ),
                                        center = cursorCenter,
                                        radius = 19f
                                    )
                                }

                                onDrawBehind {
                                    // Horizon line
                                    drawLine(
                                        color = horizonLineColor,
                                        start = Offset(0f, h - 6f),
                                        end = Offset(w, h - 6f),
                                        strokeWidth = 2f
                                    )

                                    drawPath(
                                        path = arcPath,
                                        color = baseTrackColor,
                                        style = trackStroke
                                    )

                                    if (activeT > 0f) {
                                        drawPath(
                                            path = passedPath,
                                            brush = if (isDayArc) sunArcGradient else nightArcGradient,
                                            style = passedStroke
                                        )
                                    }

                                    if (isDayArc) {
                                        drawCircle(
                                            brush = cursorGlowBrush,
                                            radius = 18f,
                                            center = cursorCenter
                                        )
                                        drawCircle(
                                            color = Color(0xFFFFB703),
                                            radius = 7.5f,
                                            center = cursorCenter
                                        )
                                        drawCircle(
                                            color = Color.White,
                                            radius = 3.5f,
                                            center = Offset(cursorX - 1.2f, cursorY - 1.2f)
                                        )
                                    } else {
                                        drawCircle(
                                            brush = cursorGlowBrush,
                                            radius = 19f,
                                            center = cursorCenter
                                        )
                                        drawCircle(
                                            color = Color(0xFFE2E8F0),
                                            radius = 7.2f,
                                            center = cursorCenter
                                        )
                                        drawCircle(
                                            color = Color(0xFF312E81),
                                            radius = 4.2f,
                                            center = Offset(cursorX - 2.4f, cursorY - 1.2f)
                                        )
                                        drawCircle(
                                            color = Color.White,
                                            radius = 2.2f,
                                            center = Offset(cursorX + 2.0f, cursorY + 1.0f)
                                        )
                                    }
                                }
                            }
                    )

                    // Durée du jour restante (Explicit highlight required by user)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFFF59E0B).copy(alpha = 0.12f))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Schedule,
                            contentDescription = "Durée restante",
                            tint = Color(0xFFFBBF24),
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = sunCalc.remainingDaylightLabel,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp
                            ),
                            color = if (ext.isDark) Color(0xFFFEF3C7) else Color(0xFF92400E)
                        )
                    }
                }
            }

            // =========================================================================
            // SECTION 2: LUNE (PHASE ACTUELLE & POURCENTAGE D'ILLUMINATION)
            // =========================================================================
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .drawWithCache {
                        val corner = CornerRadius(16.dp.toPx(), 16.dp.toPx())
                        val strokeW = 1.dp.toPx()
                        val halfStroke = strokeW / 2f
                        val borderStroke = Stroke(width = strokeW)
                        val borderTopLeft = Offset(halfStroke, halfStroke)
                        val borderSize = Size(size.width - strokeW, size.height - strokeW)
                        onDrawBehind {
                            drawRoundRect(color = subtleBg, cornerRadius = corner)
                            drawRoundRect(
                                color = subtleBorder,
                                topLeft = borderTopLeft,
                                size = borderSize,
                                cornerRadius = corner,
                                style = borderStroke
                            )
                        }
                    }
                    .padding(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    // Left info: Moon Phase Name & Illumination Percentage
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.NightlightRound,
                                contentDescription = "Phase lunaire",
                                tint = Color(0xFF6366F1),
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Lune ce soir",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Spacer(modifier = Modifier.height(4.dp))

                        Text(
                            text = moonInfo.phaseName,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 17.sp
                            ),
                            color = ext.textPrimary
                        )

                        Spacer(modifier = Modifier.height(6.dp))

                        // Illumination badge
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color(0xFF6366F1).copy(alpha = 0.20f))
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = "${moonInfo.illuminationPercent}% illuminée",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp
                                    ),
                                    color = if (ext.isDark) Color(0xFFC7D2FE) else Color(0xFF4338CA)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        Text(
                            text = moonInfo.description,
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Spacer(modifier = Modifier.width(16.dp))

                    // Right: Sculpted 3D Moon cached via Modifier.drawWithCache + graphicsLayer (zero per-frame allocations)
                    Spacer(
                        modifier = Modifier
                            .size(64.dp)
                            .graphicsLayer()
                            .drawWithCache {
                                val center = Offset(size.width * 0.5f, size.height * 0.5f)
                                val radius = size.width * 0.40f
                                val fraction = moonInfo.phaseFraction
                                val illumination = moonInfo.illuminationPercent

                                val auraBrush = Brush.radialGradient(
                                    colors = listOf(Color(0xFF818CF8).copy(alpha = 0.35f * subtlePulse), Color.Transparent),
                                    center = center,
                                    radius = radius * 1.55f
                                )
                                val darkBrush = Brush.radialGradient(
                                    colors = listOf(Color(0xFF1E293B), Color(0xFF0F172A)),
                                    center = center,
                                    radius = radius
                                )
                                val litColors = listOf(Color(0xFFFFFBEB), Color(0xFFFEF08A), Color(0xFFF59E0B))
                                val fullLitBrush = Brush.radialGradient(
                                    colors = litColors,
                                    center = Offset(center.x - radius * 0.15f, center.y - radius * 0.15f),
                                    radius = radius * 1.35f
                                )
                                val phaseLitBrush = Brush.radialGradient(
                                    colors = litColors,
                                    center = Offset(center.x, center.y - radius * 0.15f),
                                    radius = radius * 1.45f
                                )
                                val newMoonStroke = Stroke(width = 1.5f)

                                if (illumination in 7..93) {
                                    val isWaxing = fraction <= 0.5f
                                    val steps = 32
                                    val rawOffset = ((illumination - 50f) / 50f).coerceIn(-1f, 1f)
                                    val terminatorFactor = kotlin.math.sign(rawOffset) * kotlin.math.sqrt(kotlin.math.abs(rawOffset))
                                    val limbSign = if (isWaxing) 1f else -1f

                                    crescentPath.rewind()
                                    for (i in 0..steps) {
                                        val theta = (i.toFloat() / steps) * PI.toFloat()
                                        val x = center.x + limbSign * radius * sin(theta)
                                        val y = center.y - radius * cos(theta)
                                        if (i == 0) crescentPath.moveTo(x, y) else crescentPath.lineTo(x, y)
                                    }
                                    for (i in steps downTo 0) {
                                        val theta = (i.toFloat() / steps) * PI.toFloat()
                                        val x = center.x - limbSign * terminatorFactor * radius * sin(theta)
                                        val y = center.y - radius * cos(theta)
                                        crescentPath.lineTo(x, y)
                                    }
                                    crescentPath.close()
                                }

                                onDrawBehind {
                                    drawSculptedMoonCached(
                                        center = center,
                                        radius = radius,
                                        illumination = illumination,
                                        crescentPath = crescentPath,
                                        auraBrush = auraBrush,
                                        darkBrush = darkBrush,
                                        fullLitBrush = fullLitBrush,
                                        phaseLitBrush = phaseLitBrush,
                                        newMoonStroke = newMoonStroke
                                    )
                                }
                            }
                    )
                }
            }
    }
}

@Composable
fun AstroNightSkyCard(
    todayForecast: DailyForecast?,
    current: CurrentConditions,
    hourly: List<HourlyForecast> = emptyList(),
    city: com.example.data.model.CityLocation = com.example.data.model.CityLocation.MERU,
    spaceWeather: com.example.data.model.SpaceWeatherInfo = com.example.data.model.SpaceWeatherInfo(),
    modifier: Modifier = Modifier
) {
    val ext = LocalExtendedColors.current
    val units = LocalWeatherUnits.current
    val astroCardBg = if (ext.isDark) Color(0xF20A1226) else ext.cardBackground

    val sunriseRaw = todayForecast?.sunrise ?: "07h30"
    val sunsetRaw = todayForecast?.sunset ?: "19h30"
    val sunCalc = remember(sunriseRaw, sunsetRaw, current.timeFormatted) {
        calculateSunTime(sunriseRaw, sunsetRaw, current.timeFormatted)
    }
    val moonInfo = remember(todayForecast?.dateLabel) {
        MoonCalculator.calculateCurrentMoon()
    }
    run {
            // =========================================================================
            // SECTION 3: OBSERVATION CÉLESTE & ASTROPHOTOGRAPHIE (SCORE & BORTLE)
            // =========================================================================
            val stargazing = remember(current, hourly, moonInfo.illuminationPercent, city.id, city.latitude, city.longitude, units.temperature) {
                computeStargazingIndex(current, hourly, moonInfo.illuminationPercent, city, units)
            }
            var showAstroDetails by androidx.compose.runtime.saveable.rememberSaveable(city.id, current.isDay) {
                mutableStateOf(!current.isDay)
            }
            val astroArrowRotationState = animateFloatAsState(
                targetValue = if (showAstroDetails) 180f else 0f,
                animationSpec = spring(
                    dampingRatio = 0.80f,
                    stiffness = Spring.StiffnessMedium
                ),
                label = "astro_arrow_rotation"
            )
            val astroBorderColorState = animateColorAsState(
                targetValue = if (showAstroDetails) ext.accentCyan.copy(alpha = 0.42f) else ext.accentCyan.copy(alpha = 0.24f),
                animationSpec = tween(200),
                label = "astro_border_color"
            )

            Box(
                modifier = modifier
                    .fillMaxWidth()
                    .drawWithCache {
                        val corner = CornerRadius(20.dp.toPx(), 20.dp.toPx())
                        val strokeW = 1.dp.toPx()
                        val halfStroke = strokeW / 2f
                        val borderStroke = Stroke(width = strokeW)
                        val borderTopLeft = Offset(halfStroke, halfStroke)
                        val borderSize = Size(size.width - strokeW, size.height - strokeW)
                        onDrawBehind {
                            drawRoundRect(color = astroCardBg, cornerRadius = corner)
                            drawRoundRect(
                                color = astroBorderColorState.value,
                                topLeft = borderTopLeft,
                                size = borderSize,
                                cornerRadius = corner,
                                style = borderStroke
                            )
                        }
                    }
                    .testTag("astro_night_sky_card")
                    .padding(16.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // 1. Header with Telescope/Astrophoto Icon, Score Pill, and Animated Expand Arrow
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { showAstroDetails = !showAstroDetails }
                            .testTag("toggle_astrophoto_details_button"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF6366F1).copy(alpha = 0.20f))
                                .border(1.dp, Color(0xFF818CF8).copy(alpha = 0.40f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = "Observation céleste",
                                tint = if (ext.isDark) Color(0xFFA5B4FC) else Color(0xFF4F46E5),
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        Spacer(modifier = Modifier.width(10.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Astro & Ciel Nocturne",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp
                                ),
                                color = ext.textPrimary,
                                maxLines = 2,
                                softWrap = true
                            )
                            Text(
                                text = "Observation céleste & Astrophoto",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Spacer(modifier = Modifier.width(6.dp))

                        // Score Pill (Score / 10)
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(stargazing.qualityColor.copy(alpha = 0.18f))
                                .border(1.dp, stargazing.qualityColor.copy(alpha = 0.50f), RoundedCornerShape(8.dp))
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = "${stargazing.score}/10",
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                ),
                                color = stargazing.qualityColor
                            )
                        }

                        Spacer(modifier = Modifier.width(6.dp))

                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(
                                    if (showAstroDetails) ext.accentCyan.copy(alpha = 0.22f)
                                    else ext.pillBackground
                                )
                                .border(
                                    width = 1.dp,
                                    color = if (showAstroDetails) ext.accentCyan.copy(alpha = 0.45f) else ext.cardBorder,
                                    shape = CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ExpandMore,
                                contentDescription = if (showAstroDetails) "Réduire" else "Ouvrir",
                                tint = ext.accentCyan,
                                modifier = Modifier
                                    .size(18.dp)
                                    .graphicsLayer { rotationZ = astroArrowRotationState.value }
                            )
                        }
                    }

                    // 2. Score Banner Summary (Quality Status)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(stargazing.qualityColor.copy(alpha = 0.12f))
                            .border(0.8.dp, stargazing.qualityColor.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = "Indice nocturne : ${stargazing.scoreLabel}",
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            ),
                            color = stargazing.qualityColor
                        )
                    }

                    AnimatedVisibility(
                        visible = showAstroDetails,
                        enter = fadeIn(animationSpec = tween(180)) +
                                expandVertically(
                                    animationSpec = tween(180, easing = androidx.compose.animation.core.FastOutSlowInEasing),
                                    expandFrom = Alignment.Top
                                ),
                        exit = fadeOut(animationSpec = tween(130)) +
                               shrinkVertically(
                                   animationSpec = tween(150, easing = androidx.compose.animation.core.FastOutSlowInEasing),
                                   shrinkTowards = Alignment.Top
                               )
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {

                    // 3. Optimal Time Window (Fenêtre idéale)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(ext.subtleSurface)
                            .border(1.dp, ext.divider, RoundedCornerShape(12.dp))
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFF59E0B).copy(alpha = 0.18f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Schedule,
                                contentDescription = "Fenêtre idéale",
                                tint = WeatherAmber,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Fenêtre d'observation céleste (Nuit)",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = stargazing.idealWindow,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                ),
                                color = if (ext.isDark) Color(0xFFFDE68A) else Color(0xFFB45309)
                            )
                        }
                    }

                    // 4. Atmospheric Conditions Grid (AROME Clouds, Moon, Dew Point)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(ext.subtleSurface)
                            .border(1.dp, ext.divider, RoundedCornerShape(12.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // AROME Cloud Cover
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(ext.accentCyan.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Cloud,
                                    contentDescription = "Nuages AROME",
                                    tint = ext.accentCyan,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Couverture nuageuse AROME",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = stargazing.cloudQuality,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 12.sp
                                    ),
                                    color = ext.textPrimary
                                )
                            }
                        }

                        // Lunar Brightness Impact
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF818CF8).copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.NightlightRound,
                                    contentDescription = "Lueur de la lune",
                                    tint = if (ext.isDark) Color(0xFFA5B4FC) else Color(0xFF4F46E5),
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Pollution lumineuse naturelle (Lune)",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = stargazing.lunarImpact,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 12.sp
                                    ),
                                    color = ext.textPrimary
                                )
                            }
                        }

                        // Lens Condensation & Dew Point (Harmonized 100% with Point de rosée card)
                        val isDewWarning = stargazing.dewPointMargin <= 2.5 || current.humidity >= 85
                        val dewTintColor = if (isDewWarning) Color(0xFFF59E0B) else ext.accentCyan
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(dewTintColor.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.WaterDrop,
                                    contentDescription = "Point de rosée optique",
                                    tint = dewTintColor,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Point de rosée & Condensation optique",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = stargazing.lensCondensationAdvice,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 12.sp
                                    ),
                                    color = if (isDewWarning) WeatherAmber else ext.textPrimary
                                )
                            }
                        }
                    }

                    // 5. Official Bortle Dark-Sky Classification Card
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (ext.isDark) Color(0xFF162035).copy(alpha = 0.85f) else ext.subtleSurface)
                            .border(1.dp, ext.cardBorder, RoundedCornerShape(12.dp))
                            .padding(12.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            // Bortle Title and SQM Pill
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Stars,
                                        contentDescription = null,
                                        tint = stargazing.bortleColor,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = stargazing.bortleTitle,
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 11.5.sp
                                        ),
                                        color = stargazing.bortleColor
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(ext.accentCyan.copy(alpha = 0.15f))
                                        .padding(horizontal = 7.dp, vertical = 3.dp)
                                ) {
                                    Text(
                                        text = stargazing.bortleSqm,
                                        maxLines = 1,
                                        softWrap = false,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 10.sp
                                        ),
                                        color = ext.accentCyan
                                    )
                                }
                            }

                            Text(
                                text = stargazing.bortleSummary,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontSize = 11.sp,
                                    lineHeight = 15.sp
                                ),
                                color = ext.textSecondary
                            )

                            // Reliable Scientific Source Citation
                            Row(
                                modifier = Modifier.padding(top = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Info,
                                    contentDescription = null,
                                    tint = ext.textTertiary,
                                    modifier = Modifier.size(12.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                    Text(
                                        text = stargazing.sourceCitation,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 9.5.sp,
                                            fontStyle = androidx.compose.ui.text.font.FontStyle.Italic
                                        ),
                                        color = ext.textTertiary
                                    )
                                }
                            }
                        }

                        // 6. Frise de « Vraie Nuit Noire », Indice Géomagnétique NOAA (Kp & Vent Solaire) & Radar ISS / Météores
                        DeepSkyAndSpaceWeatherPanel(
                            sunCalc = sunCalc,
                            moonInfo = moonInfo,
                            spaceWeather = spaceWeather,
                            city = city,
                            bortleClass = stargazing.bortleClass
                        )
                    }
                    }
                }
            }
    }
}

@androidx.compose.runtime.Immutable
private data class StargazingData(
    val score: Double,
    val scoreLabel: String,
    val qualityColor: Color,
    val idealWindow: String,
    val bortleClass: Int,
    val bortleTitle: String,
    val bortleSqm: String,
    val bortleSummary: String,
    val bortleColor: Color,
    val cloudQuality: String,
    val dewPointMargin: Double,
    val lensCondensationAdvice: String,
    val lunarImpact: String,
    val sourceCitation: String
)

@androidx.compose.runtime.Immutable
private data class BortleProfile(
    val bortleClass: Int,
    val title: String,
    val sqm: String,
    val summary: String,
    val badgeColor: Color,
    val scorePenalty: Double
)

private fun haversineDistanceKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val r = 6371.0
    val dLat = Math.toRadians(lat2 - lat1)
    val dLon = Math.toRadians(lon2 - lon1)
    val a = kotlin.math.sin(dLat / 2) * kotlin.math.sin(dLat / 2) +
            kotlin.math.cos(Math.toRadians(lat1)) * kotlin.math.cos(Math.toRadians(lat2)) *
            kotlin.math.sin(dLon / 2) * kotlin.math.sin(dLon / 2)
    val c = 2 * kotlin.math.atan2(kotlin.math.sqrt(a), kotlin.math.sqrt(1 - a))
    return r * c
}

/**
 * Determines the realistic official Bortle Dark-Sky Scale classification, SQM sky brightness,
 * and light-pollution summary for the active city (e.g., Bortle 9 for Paris intra-muros,
 * Bortle 8 for Lyon/Marseille/Lille/Rouen, Bortle 7 for Cergy/Creil/Amiens,
 * Bortle 6 for Beauvais/Compiègne/Chantilly, Bortle 5 for Senlis, Bortle 4 for Méru).
 */
private fun resolveBortleProfile(city: com.example.data.model.CityLocation): BortleProfile {
    val nameLower = city.name.lowercase(Locale.FRANCE)
    val postal = city.postalCode.trim()
    val deptLower = city.department.lowercase(Locale.FRANCE)
    val distParisKm = haversineDistanceKm(city.latitude, city.longitude, 48.8566, 2.3522)

    return when {
        // Easter Egg dark-sky locations
        city.id == "egg_atlantide" || city.id == "egg_poudlard" || city.id == "egg_polenord" -> BortleProfile(
            bortleClass = 1,
            title = "Classe 1 : Ciel noir d'excellence (Bortle 1)",
            sqm = "SQM 21.9 mag/arcsec²",
            summary = "Potentiel du site (hors nuages/lune) : Zéro pollution lumineuse artificielle à ${city.name} (magn. limite ~7.6). Voie Lactée sculptée projetant des ombres au sol, lumière zodiacale et Gegenschein visibles à l'œil nu.",
            badgeColor = Color(0xFF10B981),
            scorePenalty = -0.4 // Bonus
        )

        city.id == "egg_meru3000" -> BortleProfile(
            bortleClass = 3,
            title = "Classe 3 : Dôme bioluminescent (Bortle 3)",
            sqm = "SQM 21.5 mag/arcsec²",
            summary = "Potentiel du site (hors nuages/lune) : Éclairage quantique directionnel zéro-halo à ${city.name}. Voie Lactée richement détaillée du zénith à l'horizon et nébuleuses accessibles sans filtre.",
            badgeColor = Color(0xFF10B981),
            scorePenalty = -0.2
        )

        // CLASSE 9 : Hyper-centre métropolitain — PARIS (75) & Petite Couronne dense (< 13 km de Notre-Dame)
        nameLower.contains("paris") ||
                postal.startsWith("75") ||
                deptLower.contains("paris") ||
                distParisKm <= 13.0 -> BortleProfile(
            bortleClass = 9,
            title = "Classe 9 : Hyper-centre urbain (Bortle 9)",
            sqm = "SQM 17.4 mag/arcsec²",
            summary = "Voie Lactée totalement invisible à ${city.name}. Dôme de pollution lumineuse intense sur 360° (magn. limite ~3.8). Seuls la Lune, les planètes majeures (Jupiter, Saturne, Vénus) et quelques étoiles brillantes sont observables. Filtres à bande étroite (Hα/OIII) indispensables en astrophoto.",
            badgeColor = Color(0xFFEF4444),
            scorePenalty = 5.8
        )

        // CLASSE 8 : Grandes métropoles françaises & Couronne urbaine dense (13 à 23 km de Paris)
        nameLower.contains("lyon") ||
                nameLower.contains("marseille") ||
                nameLower.contains("lille") ||
                nameLower.contains("rouen") ||
                nameLower.contains("toulouse") ||
                nameLower.contains("bordeaux") ||
                nameLower.contains("nice") ||
                nameLower.contains("nantes") ||
                nameLower.contains("strasbourg") ||
                nameLower.contains("montpellier") ||
                nameLower.contains("rennes") ||
                nameLower.contains("grenoble") ||
                nameLower.contains("toulon") ||
                postal.startsWith("690") ||
                postal.startsWith("130") ||
                postal.startsWith("590") ||
                postal.startsWith("760") ||
                postal.startsWith("310") ||
                postal.startsWith("330") ||
                postal.startsWith("060") ||
                postal.startsWith("440") ||
                postal.startsWith("670") ||
                postal.startsWith("340") ||
                postal.startsWith("350") ||
                postal.startsWith("92") ||
                postal.startsWith("93") ||
                postal.startsWith("94") ||
                distParisKm <= 23.0 -> BortleProfile(
            bortleClass = 8,
            title = "Classe 8 : Ciel urbain dense (Bortle 8)",
            sqm = "SQM 18.4 mag/arcsec²",
            summary = "Fond de ciel fortement blanchi par l'éclairage urbain de ${city.name} (magn. limite ~4.3). Voie Lactée invisible. Observation centrée sur la Lune, les planètes, les étoiles doubles et quelques amas ouverts brillants (Pléiades, M42 au télescope).",
            badgeColor = Color(0xFFF97316),
            scorePenalty = 4.2
        )

        // CLASSE 7 : Agglomérations & Pôles périurbains denses (Cergy-Pontoise, Creil, Amiens, Reims, Dijon, Angers, Tours, Orléans, Brest, Caen, Metz, Nancy...)
        nameLower.contains("cergy") ||
                nameLower.contains("pontoise") ||
                nameLower.contains("creil") ||
                nameLower.contains("amiens") ||
                nameLower.contains("reims") ||
                nameLower.contains("dijon") ||
                nameLower.contains("angers") ||
                nameLower.contains("nîmes") ||
                nameLower.contains("nimes") ||
                nameLower.contains("clermont-ferrand") ||
                nameLower.contains("tours") ||
                nameLower.contains("orléans") ||
                nameLower.contains("orleans") ||
                nameLower.contains("metz") ||
                nameLower.contains("nancy") ||
                nameLower.contains("caen") ||
                nameLower.contains("brest") ||
                nameLower.contains("le havre") ||
                nameLower.contains("versailles") ||
                postal.startsWith("950") ||
                postal == "60100" ||
                postal.startsWith("800") ||
                distParisKm <= 35.0 -> BortleProfile(
            bortleClass = 7,
            title = "Classe 7 : Transition urbaine (Bortle 7)",
            sqm = "SQM 19.2 mag/arcsec²",
            summary = "Halo lumineux marqué sur tout l'horizon à ${city.name} (magn. limite ~4.8). Voie Lactée très faible ou indiscernable. Les objets Messier brillants (M13, M31, M42) restent accessibles au télescope avec filtre anti-pollution (CLS/UHC).",
            badgeColor = Color(0xFFF59E0B),
            scorePenalty = 2.6
        )

        // CLASSE 6 : Villes moyennes (Beauvais, Compiègne, Chantilly)
        nameLower.contains("beauvais") ||
                nameLower.contains("compiègne") ||
                nameLower.contains("compiegne") ||
                nameLower.contains("chantilly") ||
                postal == "60000" ||
                postal == "60200" ||
                postal == "60500" -> BortleProfile(
            bortleClass = 6,
            title = "Classe 6 : Banlieue lumineuse (Bortle 6)",
            sqm = "SQM 19.9 mag/arcsec²",
            summary = "Potentiel du site (hors nuages/lune) : Voie Lactée perceptible au zénith par nuit transparente à ${city.name} (magn. limite ~5.3). Halo urbain visible vers l'horizon. Bon potentiel en planétaire et ciel profond brillant.",
            badgeColor = Color(0xFFEAB308),
            scorePenalty = 1.4
        )

        // CLASSE 5 : Ciel périurbain en lisière forestière (Senlis, couronne 35 à 42 km de Paris)
        nameLower.contains("senlis") ||
                postal == "60300" ||
                distParisKm <= 42.0 -> BortleProfile(
            bortleClass = 5,
            title = "Classe 5 : Ciel périurbain (Bortle 5)",
            sqm = "SQM 20.6 mag/arcsec²",
            summary = if (distParisKm <= 75.0) {
                "Potentiel du site (hors nuages/lune) : Voie Lactée visible au zénith mais atténuée vers l'horizon sud (halo francilien). Les massifs forestiers autour de ${city.name} préservent une bonne transparence pour le télescope et l'astrophoto."
            } else {
                "Potentiel du site (hors nuages/lune) : Voie Lactée visible au zénith mais légèrement atténuée vers l'horizon. Le secteur autour de ${city.name} préserve une bonne transparence pour le télescope et l'astrophoto."
            },
            badgeColor = Color(0xFF84CC16),
            scorePenalty = 0.6
        )

        // CLASSE 4 : Ciel rural / transition périurbaine
        else -> BortleProfile(
            bortleClass = 4,
            title = "Classe 4 : Ciel rural / périurbain (Bortle 4)",
            sqm = "SQM 21.0 mag/arcsec²",
            summary = if (distParisKm <= 75.0) {
                "Potentiel du site (hors nuages/lune) : Voie Lactée bien visible et contrastée à ${city.name}. Dôme lumineux modéré à l'horizon sud (Paris/Cergy). Excellent pour télescopes et poses longues."
            } else {
                "Potentiel du site (hors nuages/lune) : Voie Lactée bien visible et contrastée à ${city.name}. Halo lumineux modéré limité à l'horizon des agglomérations voisines. Excellent pour télescopes et poses longues."
            },
            badgeColor = WeatherAmber,
            scorePenalty = 0.0
        )
    }
}

private fun wmoToCloudSeverity(code: Int): Double = when (code) {
    0 -> 0.0
    1 -> 0.8
    2 -> 1.8
    3 -> 3.2
    else -> 4.0 // Brouillard, bruine, pluie, neige, orage
}

private fun computeStargazingIndex(
    current: CurrentConditions,
    hourly: List<HourlyForecast>,
    illuminationPercent: Int,
    city: com.example.data.model.CityLocation = com.example.data.model.CityLocation.MERU,
    units: WeatherUnits = WeatherUnits()
): StargazingData {
    val bortle = resolveBortleProfile(city)

    // Helper to extract the 0..23 integer hour from ISO time string or hourLabel
    fun extractHour(item: HourlyForecast): Int {
        val tIdx = item.timeFormatted.indexOf('T')
        if (tIdx >= 0 && tIdx + 3 <= item.timeFormatted.length) {
            val h = item.timeFormatted.substring(tIdx + 1, tIdx + 3).toIntOrNull()
            if (h != null) return h
        }
        return item.hourLabel.filter { it.isDigit() }.toIntOrNull() ?: 23
    }

    // Astronomical night (nuit noire astronomique) is strictly after dusk and before dawn
    // Typically between 21:00 and 05:30. Daylight/morning hours (6h to 20h) are NEVER celestial observation hours.
    val astroNightHours = hourly.filter { item ->
        val h = extractHour(item)
        !item.isDay && (h in 21..23 || h in 0..5)
    }

    val avgCloudCode = if (astroNightHours.isNotEmpty()) {
        astroNightHours.map { wmoToCloudSeverity(it.weatherCode) }.average()
    } else {
        wmoToCloudSeverity(current.weatherCode)
    }

    var baseScore = when {
        avgCloudCode < 0.5 -> 9.5
        avgCloudCode < 1.5 -> 8.2
        avgCloudCode < 2.5 -> 6.5
        avgCloudCode < 3.5 -> 3.5
        else -> 1.5
    }

    // Moon illumination factor
    val moonPenalty = when {
        illuminationPercent <= 20 -> 0.0
        illuminationPercent <= 50 -> -0.4
        illuminationPercent <= 80 -> -1.0
        else -> -1.8
    }
    baseScore += moonPenalty

    // Dew point spread (aligned with MetricsGrid Point de rosée threshold <= 2.5°C)
    val dewMargin = (current.temperature - current.dewPoint).coerceAtLeast(0.0)
    if (dewMargin <= 2.5 || current.humidity >= 85) {
        baseScore -= 0.8
    } else if (dewMargin > 3.5) {
        baseScore += 0.3
    }

    // Visibility
    if (current.visibilityMeters >= 15000.0) {
        baseScore += 0.4
    } else if (current.visibilityMeters < 5000.0) {
        baseScore -= 1.5
    }

    // Apply local light pollution penalty from official Bortle class
    baseScore -= bortle.scorePenalty

    val finalScore = (round(baseScore * 10.0) / 10.0).coerceIn(1.0, 9.9)

    val (qualityLabel, qualityColor) = when {
        bortle.bortleClass >= 8 -> {
            if (avgCloudCode < 2.2) {
                "Planétaire uniquement • Pollution Bortle ${bortle.bortleClass}" to Color(0xFFF59E0B)
            } else {
                "Conditions défavorables (Nuages & Bortle ${bortle.bortleClass})" to Color(0xFFEF4444)
            }
        }
        bortle.bortleClass == 7 -> {
            when {
                finalScore >= 5.5 -> "Planétaire & amas brillants (Bortle 7)" to Color(0xFF06B6D4)
                finalScore >= 3.8 -> "Visibilité réduite (Halo Bortle 7)" to Color(0xFFF59E0B)
                else -> "Conditions défavorables" to Color(0xFFEF4444)
            }
        }
        else -> {
            when {
                finalScore >= 8.0 -> "Ciel idéal (Astrophoto)" to Color(0xFF10B981)
                finalScore >= 6.5 -> "Bonne visibilité céleste" to Color(0xFF06B6D4)
                finalScore >= 4.5 -> "Conditions moyennes" to Color(0xFFF59E0B)
                else -> "Conditions défavorables" to Color(0xFFEF4444)
            }
        }
    }

    // Group only the upcoming contiguous astronomical night sequence (21h..23h -> 00h..05h)
    // so that early morning hours (00h..05h) of tonight are never merged with 21h..23h of tomorrow night.
    val upcomingNightHours = run {
        val result = mutableListOf<HourlyForecast>()
        var startedNight = false
        for (item in hourly) {
            val h = extractHour(item)
            val isAstroNight = !item.isDay && (h in 21..23 || h in 0..5)
            if (isAstroNight) {
                startedNight = true
                result.add(item)
            } else if (startedNight) {
                // Stop at dawn so we don't mix tonight's pre-dawn with tomorrow's evening
                break
            }
        }
        if (result.isNotEmpty()) result else astroNightHours
    }

    val windowPrefix = if (bortle.bortleClass >= 8) "Planétaire (Nuit)" else "Cette nuit"
    val idealWindow = if (upcomingNightHours.isNotEmpty()) {
        // Find the longest contiguous block of clear night hours (weatherCode <= 2 && prob < 35)
        var bestRun = emptyList<HourlyForecast>()
        var currentRun = mutableListOf<HourlyForecast>()
        for (item in upcomingNightHours) {
            if (item.weatherCode <= 2 && item.precipitationProbability < 35) {
                currentRun.add(item)
                if (currentRun.size > bestRun.size) {
                    bestRun = currentRun.toList()
                }
            } else {
                currentRun = mutableListOf()
            }
        }

        if (bestRun.isNotEmpty()) {
            val startH = extractHour(bestRun.first())
            val lastH = extractHour(bestRun.last())
            val endH = (lastH + 1) % 24
            val startStr = String.format(java.util.Locale.FRANCE, "%02dh00", startH)
            val endStr = String.format(java.util.Locale.FRANCE, "%02dh00", endH)
            "$windowPrefix : $startStr – $endStr"
        } else {
            val bestNightHour = upcomingNightHours.minByOrNull { wmoToCloudSeverity(it.weatherCode) * 10 + it.precipitationProbability }
            if (bestNightHour != null && bestNightHour.weatherCode <= 3) {
                val bH = extractHour(bestNightHour)
                val bEndH = (bH + 2) % 24
                val bStr = String.format(java.util.Locale.FRANCE, "%02dh00", bH)
                val bEnd = String.format(java.util.Locale.FRANCE, "%02dh00", bEndH)
                "Éclaircie nocturne : $bStr – $bEnd"
            } else {
                "Ciel nocturne couvert (non propice)"
            }
        }
    } else {
        "$windowPrefix : 22h30 – 04h30"
    }

    val cloudDesc = when {
        avgCloudCode < 0.5 -> "Ciel pur & dégagé (< 5% nuages)"
        avgCloudCode < 1.5 -> "Voile très léger (< 20%)"
        avgCloudCode < 2.5 -> "Passages nuageux épars"
        else -> "Ciel très couvert"
    }

    val formattedDewSpread = WeatherFormatters.formatTemperatureDelta(dewMargin, units.temperature, decimals = 1, includeSign = false)
    val dewAdvice = if (dewMargin <= 2.5 || current.humidity >= 85) {
        "Condensation / Buée • écart : -$formattedDewSpread (pare-buée conseillé)"
    } else {
        "Optiques saines • écart : -$formattedDewSpread"
    }

    val moonDesc = if (illuminationPercent < 25) {
        "Lune discrète (${illuminationPercent}%) • Peu d'éblouissement"
    } else {
        "Lune à ${illuminationPercent}% • Éclairement notable"
    }

    return StargazingData(
        score = finalScore,
        scoreLabel = qualityLabel,
        qualityColor = qualityColor,
        idealWindow = idealWindow,
        bortleClass = bortle.bortleClass,
        bortleTitle = bortle.title,
        bortleSqm = bortle.sqm,
        bortleSummary = bortle.summary,
        bortleColor = bortle.badgeColor,
        cloudQuality = cloudDesc,
        dewPointMargin = dewMargin,
        lensCondensationAdvice = dewAdvice,
        lunarImpact = moonDesc,
        sourceCitation = "Source : Échelle officielle de Bortle (John E. Bortle, Sky & Telescope 2001) & données AROME"
    )
}

/**
 * Procedural 3D Moon Sphere with realistic crater textures and accurate convex/concave terminator.
 * For Gibbeuse Croissante (> 50% illumination, fraction < 0.5f), the illuminated yellow surface
 * is strongly convex (bulging to the left) so it never looks like a crescent or straight half-moon.
 */
private fun DrawScope.drawSculptedMoonCached(
    center: Offset,
    radius: Float,
    illumination: Int,
    crescentPath: Path,
    auraBrush: Brush,
    darkBrush: Brush,
    fullLitBrush: Brush,
    phaseLitBrush: Brush,
    newMoonStroke: Stroke
) {
    // Ambient Lunar Aura Glow
    drawCircle(
        brush = auraBrush,
        radius = radius * 1.55f,
        center = center
    )

    // Dark unlit side of the moon (subtle cosmic slate)
    drawCircle(
        brush = darkBrush,
        radius = radius,
        center = center
    )

    when {
        illumination >= 94 -> {
            drawCircle(
                brush = fullLitBrush,
                radius = radius,
                center = center
            )
        }
        illumination <= 6 -> {
            drawCircle(
                color = Color(0xFFE2E8F0).copy(alpha = 0.25f),
                radius = radius,
                center = center,
                style = newMoonStroke
            )
        }
        else -> {
            drawPath(
                path = crescentPath,
                brush = phaseLitBrush
            )
        }
    }

    // Subtle Crater Shadows on the surface
    drawCircle(
        color = Color(0xFF0F172A).copy(alpha = 0.10f),
        radius = radius * 0.18f,
        center = Offset(center.x - radius * 0.22f, center.y - radius * 0.12f)
    )
    drawCircle(
        color = Color(0xFF0F172A).copy(alpha = 0.09f),
        radius = radius * 0.15f,
        center = Offset(center.x + radius * 0.18f, center.y + radius * 0.24f)
    )
    drawCircle(
        color = Color(0xFF0F172A).copy(alpha = 0.08f),
        radius = radius * 0.11f,
        center = Offset(center.x + radius * 0.26f, center.y - radius * 0.20f)
    )
}

object CompanionEphemerisTestHelper {
    fun calculateTestSunTime(sunriseRaw: String, sunsetRaw: String): SunTimeCalculation {
        return calculateSunTime(sunriseRaw, sunsetRaw)
    }
}
