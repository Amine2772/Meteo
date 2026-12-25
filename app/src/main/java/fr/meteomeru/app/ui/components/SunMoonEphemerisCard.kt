package fr.meteomeru.app.ui.components

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.material.icons.rounded.NightlightRound
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.WbTwilight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.data.model.CurrentConditions
import fr.meteomeru.app.data.model.DailyForecast
import fr.meteomeru.app.ui.theme.LocalExtendedColors
import fr.meteomeru.app.ui.theme.readableOnSurface
import fr.meteomeru.app.ui.util.IosMotion
import fr.meteomeru.app.util.isEnglish
import fr.meteomeru.app.util.tr
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Displays the Sun arc (sunrise, sunset, daylight remaining) and sculpted 3D Moon phase card.
 * Companion astronomy calculators, Bortle profile, and AstroNightSkyCard live under `ui/components/astro/`.
 */
@Composable
fun SunCyclesAndMoonCard(
    todayForecast: DailyForecast?,
    current: CurrentConditions,
    city: CityLocation = CityLocation.MERU,
    timezoneId: String = "Europe/Paris",
    modifier: Modifier = Modifier
) {
    val computedTwilights = remember(city.latitude, city.longitude, timezoneId, todayForecast?.dateLabel, current.timeFormatted.substringBefore('T')) {
        SolarTwilightCalculator.computeTwilights(city.latitude, city.longitude, timezoneId)
    }
    val sunriseRaw = todayForecast?.sunrise?.takeIf { it.isNotBlank() && it != "—" }
        ?: computedTwilights.sunriseMins?.let { SolarTwilightCalculator.formatMinutes(it) }
        ?: "—"
    val sunsetRaw = todayForecast?.sunset?.takeIf { it.isNotBlank() && it != "—" }
        ?: computedTwilights.sunsetMins?.let { SolarTwilightCalculator.formatMinutes(it) }
        ?: "—"

    val isEn = isEnglish()
    val sunCalc = remember(sunriseRaw, sunsetRaw, current.timeFormatted, timezoneId, computedTwilights.isMidnightSun, computedTwilights.isPolarNight, isEn) {
        calculateSunTime(
            sunriseRaw = sunriseRaw,
            sunsetRaw = sunsetRaw,
            currentLocalTimeRaw = current.timeFormatted,
            fallbackTimeZoneId = timezoneId,
            isMidnightSun = computedTwilights.isMidnightSun,
            isPolarNight = computedTwilights.isPolarNight
        )
    }

    val moonInfo = remember(todayForecast?.dateLabel, isEn) {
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

    val targetArcT = if (sunCalc.isDaytime) {
        sunCalc.sunProgressFraction.coerceIn(0.03f, 0.97f)
    } else {
        sunCalc.nightProgressFraction.coerceIn(0.04f, 0.96f)
    }
    val animatedArcT = animateFloatAsState(
        targetValue = targetArcT,
        animationSpec = IosMotion.FluidFloatSpring,
        label = "ephemeris_orb_arc"
    )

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
                        contentDescription = tr("Éphéméride", "Ephemeris"),
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = tr("Soleil & Lune", "Sun & Moon"),
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            letterSpacing = 0.2.sp
                        ),
                        maxLines = 1,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = tr("Cycles du soleil et de la lune", "Sun and Moon cycles"),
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
                    color = (if (sunCalc.isDaytime) Color(0xFFFBBF24) else Color(0xFFA5B4FC)).readableOnSurface(ext.isDark)
                )
            }
        }

        // Subtle Astronomy Easter Egg
        AnimatedVisibility(
            visible = showMoonEgg,
            enter = IosMotion.AccordionEnter,
            exit = IosMotion.AccordionExit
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
                    text = tr(
                        "🔭 Easter Egg : La Lune s'éloigne de nous de 3,8 cm par an ! Mais elle illumine toujours fidèlement le ciel de ${city.localizedDisplayName()} 🌙✨",
                        "🔭 Easter Egg: The Moon drifts 3.8 cm away from Earth every year! Yet it still lights up the sky over ${city.localizedDisplayName()} 🌙✨"
                    ),
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    color = ext.textPrimary
                )
            }
        }

        // SECTION 1: SOLEIL (LEVER, COUCHER ET DURÉE DU JOUR RESTANTE)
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
                                contentDescription = tr("Lever du soleil", "Sunrise"),
                                tint = Color(0xFFFBBF24),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = tr("Lever", "Sunrise"),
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
                            text = tr("Durée du jour", "Daylight"),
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
                                text = tr("Coucher", "Sunset"),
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
                                contentDescription = tr("Coucher du soleil", "Sunset"),
                                tint = Color(0xFFFB923C),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                // Real-time arc trajectory (golden sun by day / silver moon by night)
                Spacer(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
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
                            val dayGlowColor = Color(0xFFFFD166).copy(alpha = 0.34f)
                            val nightGlowColor = Color(0xFFC7D2FE).copy(alpha = 0.36f)

                            onDrawBehind {
                                val activeT = animatedArcT.value.coerceIn(0.03f, 0.97f)
                                val oneMinusT = 1f - activeT
                                val cursorX = oneMinusT * oneMinusT * p0X + 2f * oneMinusT * activeT * p1X + activeT * activeT * p2X
                                val cursorY = oneMinusT * oneMinusT * p0Y + 2f * oneMinusT * activeT * p1Y + activeT * activeT * p2Y
                                val cursorCenter = Offset(cursorX, cursorY)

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

                                drawPath(
                                    path = passedPath,
                                    brush = if (isDayArc) sunArcGradient else nightArcGradient,
                                    style = passedStroke
                                )

                                if (isDayArc) {
                                    drawCircle(
                                        color = dayGlowColor,
                                        radius = 16f,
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
                                        color = nightGlowColor,
                                        radius = 17f,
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

                // Remaining daylight highlight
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
                        contentDescription = tr("Durée restante", "Remaining daylight"),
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

        // SECTION 2: LUNE (PHASE ACTUELLE & POURCENTAGE D'ILLUMINATION)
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
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.NightlightRound,
                            contentDescription = tr("Phase lunaire", "Moon phase"),
                            tint = Color(0xFF6366F1),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = tr("Lune ce soir", "Moon tonight"),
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

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(0xFF6366F1).copy(alpha = 0.20f))
                                .padding(horizontal = 8.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = tr(
                                    "${moonInfo.illuminationPercent}% illuminée",
                                    "${moonInfo.illuminationPercent}% illuminated"
                                ),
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

                Spacer(
                    modifier = Modifier
                        .size(64.dp)
                        .drawWithCache {
                            val center = Offset(size.width * 0.5f, size.height * 0.5f)
                            val radius = size.width * 0.40f
                            val fraction = moonInfo.phaseFraction
                            val illumination = moonInfo.illuminationPercent

                            val auraBrush = Brush.radialGradient(
                                colors = listOf(Color(0xFF818CF8).copy(alpha = 0.35f), Color.Transparent),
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
                                val terminatorFactor = ((illumination - 50f) / 50f).coerceIn(-1f, 1f)
                                val hemisphereSign = if (city.latitude >= 0.0) 1f else -1f
                                val limbSign = (if (isWaxing) 1f else -1f) * hemisphereSign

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
