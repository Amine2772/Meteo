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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Schedule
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.data.model.CurrentConditions
import fr.meteomeru.app.data.model.DailyForecast
import fr.meteomeru.app.ui.theme.LocalExtendedColors
import fr.meteomeru.app.ui.theme.readableOnSurface
import fr.meteomeru.app.ui.util.IosMotion
import fr.meteomeru.app.ui.util.liquidGlassCard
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
    val moonDiscPath = remember { Path() }
    val sunArcGradient = remember {
        Brush.horizontalGradient(listOf(Color(0xFFFDE047), Color(0xFFFBBF24), Color(0xFFFB923C)))
    }
    val nightArcGradient = remember {
        Brush.horizontalGradient(listOf(Color(0xFF6366F1), Color(0xFFA5B4FC), Color(0xFFE2E8F0)))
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
            .liquidGlassCard(
                backgroundColor = cardBg,
                borderColor = cardBorder,
                isDark = ext.isDark,
                cornerRadius = 22.dp
            )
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
                HeaderCelestialOrb(
                    size = 36.dp,
                    contentDescription = tr("Éphéméride", "Ephemeris")
                )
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
                        SunriseHorizonIcon(
                            size = 34.dp,
                            contentDescription = tr("Lever du soleil", "Sunrise")
                        )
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
                        SunsetHorizonIcon(
                            size = 34.dp,
                            contentDescription = tr("Coucher du soleil", "Sunset")
                        )
                    }
                }

                // Real-time arc trajectory (photorealistic 2.5D sun by day / silver moon by night)
                Spacer(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .drawWithCache {
                            val w = size.width
                            val h = size.height
                            val horizonY = h - 7f

                            val p0X = 20f
                            val p0Y = horizonY
                            val p1X = w * 0.5f
                            val p1Y = -4f
                            val p2X = w - 20f
                            val p2Y = horizonY

                            arcPath.rewind()
                            arcPath.moveTo(p0X, p0Y)
                            arcPath.quadraticTo(p1X, p1Y, p2X, p2Y)

                            val isDayArc = sunCalc.isDaytime
                            val baseTrackColor = if (isDayArc) {
                                Color(0xFFF59E0B).copy(alpha = 0.24f)
                            } else {
                                Color(0xFF94A3B8).copy(alpha = 0.24f)
                            }
                            val trackStroke = Stroke(width = 2.4f, cap = StrokeCap.Round)
                            val passedStroke = Stroke(width = 3.8f, cap = StrokeCap.Round)
                            val passedGlowStroke = Stroke(width = 8.5f, cap = StrokeCap.Round)
                            val passedGlowColor = if (isDayArc) {
                                Color(0xFFFBBF24).copy(alpha = 0.20f)
                            } else {
                                Color(0xFFA5B4FC).copy(alpha = 0.20f)
                            }

                            // Subtle dawn / dusk endpoint glows on horizon
                            val dawnGlowBrush = Brush.radialGradient(
                                colors = listOf(
                                    Color(0xFFFBBF24).copy(alpha = 0.42f),
                                    Color(0xFFF59E0B).copy(alpha = 0.14f),
                                    Color.Transparent
                                ),
                                center = Offset(p0X, horizonY),
                                radius = 26f
                            )
                            val duskGlowBrush = Brush.radialGradient(
                                colors = listOf(
                                    Color(0xFFFB7185).copy(alpha = 0.36f),
                                    Color(0xFF6366F1).copy(alpha = 0.14f),
                                    Color.Transparent
                                ),
                                center = Offset(p2X, horizonY),
                                radius = 26f
                            )

                            // Zero-allocation reusable radial brushes shifted with graphics translation via drawCircle?
                            // Cache fixed-offset local brushes centered at Origin and draw inside translate!
                            val solarCoronaOuter = Brush.radialGradient(
                                colors = listOf(
                                    Color(0xFFFDE68A).copy(alpha = 0.42f),
                                    Color(0xFFF59E0B).copy(alpha = 0.16f),
                                    Color.Transparent
                                ),
                                center = Offset.Zero,
                                radius = 24f
                            )
                            val solarCoronaInner = Brush.radialGradient(
                                colors = listOf(
                                    Color(0xFFFFFBEB).copy(alpha = 0.65f),
                                    Color(0xFFFBBF24).copy(alpha = 0.30f),
                                    Color.Transparent
                                ),
                                center = Offset.Zero,
                                radius = 14.5f
                            )
                            val solarSphereBrush = Brush.radialGradient(
                                colors = listOf(
                                    Color(0xFFFFFFFF),
                                    Color(0xFFFEF08A),
                                    Color(0xFFFBBF24),
                                    Color(0xFFD97706)
                                ),
                                center = Offset(-2.4f, -2.4f),
                                radius = 11.5f
                            )

                            val lunarHaloBrush = Brush.radialGradient(
                                colors = listOf(
                                    Color(0xFFC7D2FE).copy(alpha = 0.44f),
                                    Color(0xFF6366F1).copy(alpha = 0.16f),
                                    Color.Transparent
                                ),
                                center = Offset.Zero,
                                radius = 22f
                            )
                            val lunarDarkBrush = Brush.radialGradient(
                                colors = listOf(Color(0xFF334155), Color(0xFF0F172A)),
                                center = Offset.Zero,
                                radius = 9.5f
                            )
                            val lunarLitBrush = Brush.radialGradient(
                                colors = listOf(
                                    Color(0xFFF8FAFC),
                                    Color(0xFFE2E8F0),
                                    Color(0xFF94A3B8)
                                ),
                                center = Offset(-1.5f, -1.8f),
                                radius = 11.5f
                            )
                            val miniLunarRimStroke = Stroke(width = 1.0f)

                            onDrawBehind {
                                val activeT = animatedArcT.value.coerceIn(0.03f, 0.97f)
                                val oneMinusT = 1f - activeT
                                val cursorX = oneMinusT * oneMinusT * p0X + 2f * oneMinusT * activeT * p1X + activeT * activeT * p2X
                                val cursorY = oneMinusT * oneMinusT * p0Y + 2f * oneMinusT * activeT * p1Y + activeT * activeT * p2Y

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

                                // Subtle dawn & dusk atmospheric horizon accents
                                drawCircle(
                                    brush = dawnGlowBrush,
                                    radius = 26f,
                                    center = Offset(p0X, horizonY)
                                )
                                drawCircle(
                                    brush = duskGlowBrush,
                                    radius = 26f,
                                    center = Offset(p2X, horizonY)
                                )

                                // Horizon line
                                drawLine(
                                    color = horizonLineColor,
                                    start = Offset(0f, horizonY),
                                    end = Offset(w, horizonY),
                                    strokeWidth = 2f
                                )
                                // Horizon endpoint anchor dots
                                drawCircle(
                                    color = Color(0xFFFBBF24).copy(alpha = 0.85f),
                                    radius = 3.2f,
                                    center = Offset(p0X, horizonY)
                                )
                                drawCircle(
                                    color = Color(0xFFFB7185).copy(alpha = 0.82f),
                                    radius = 3.2f,
                                    center = Offset(p2X, horizonY)
                                )

                                drawPath(
                                    path = arcPath,
                                    color = baseTrackColor,
                                    style = trackStroke
                                )

                                // Soft luminous bloom along the passed arc
                                drawPath(
                                    path = passedPath,
                                    color = passedGlowColor,
                                    style = passedGlowStroke
                                )

                                drawPath(
                                    path = passedPath,
                                    brush = if (isDayArc) sunArcGradient else nightArcGradient,
                                    style = passedStroke
                                )

                                drawContext.canvas.save()
                                drawContext.canvas.translate(cursorX, cursorY)
                                if (isDayArc) {
                                    drawCircle(brush = solarCoronaOuter, radius = 24f, center = Offset.Zero)
                                    drawCircle(brush = solarCoronaInner, radius = 14.5f, center = Offset.Zero)
                                    drawCircle(brush = solarSphereBrush, radius = 9.0f, center = Offset.Zero)
                                    drawCircle(
                                        color = Color.White.copy(alpha = 0.90f),
                                        radius = 3.2f,
                                        center = Offset(-2.6f, -2.6f)
                                    )
                                } else {
                                    drawCircle(brush = lunarHaloBrush, radius = 22f, center = Offset.Zero)
                                    drawCircle(brush = lunarDarkBrush, radius = 8.4f, center = Offset.Zero)
                                    drawCircle(brush = lunarLitBrush, radius = 8.4f, center = Offset.Zero)
                                    // Crisp dark crescent shadow side for sculpted phase feel
                                    drawCircle(
                                        color = Color(0xFF1E293B).copy(alpha = 0.88f),
                                        radius = 6.2f,
                                        center = Offset(-3.2f, -1.2f)
                                    )
                                    // Subtle mare & specular highlight on illuminated limb
                                    drawCircle(
                                        color = Color.White.copy(alpha = 0.72f),
                                        radius = 2.0f,
                                        center = Offset(3.4f, -1.6f)
                                    )
                                    drawCircle(
                                        color = Color(0xFFF8FAFC).copy(alpha = 0.35f),
                                        radius = 8.4f,
                                        center = Offset.Zero,
                                        style = miniLunarRimStroke
                                    )
                                }
                                drawContext.canvas.restore()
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
                        MiniSculptedMoonBadge(
                            size = 22.dp,
                            phaseFraction = moonInfo.phaseFraction,
                            illuminationPercent = moonInfo.illuminationPercent,
                            northernHemisphere = city.latitude >= 0.0,
                            contentDescription = tr("Phase lunaire", "Moon phase")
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
                        .size(72.dp)
                        .drawWithCache {
                            val center = Offset(size.width * 0.5f, size.height * 0.5f)
                            val radius = size.width * 0.40f
                            val fraction = moonInfo.phaseFraction
                            val illumination = moonInfo.illuminationPercent

                            moonDiscPath.rewind()
                            moonDiscPath.addOval(
                                Rect(
                                    left = center.x - radius,
                                    top = center.y - radius,
                                    right = center.x + radius,
                                    bottom = center.y + radius
                                )
                            )

                            val auraBrush = Brush.radialGradient(
                                colors = listOf(
                                    Color(0xFFC7D2FE).copy(alpha = 0.34f),
                                    Color(0xFF818CF8).copy(alpha = 0.14f),
                                    Color.Transparent
                                ),
                                center = center,
                                radius = radius * 1.55f
                            )
                            val darkBrush = Brush.radialGradient(
                                colors = listOf(
                                    Color(0xFF2B3B55),
                                    Color(0xFF172133),
                                    Color(0xFF0B1120)
                                ),
                                center = Offset(center.x - radius * 0.12f, center.y - radius * 0.12f),
                                radius = radius * 1.15f
                            )
                            val litColors = listOf(
                                Color(0xFFF8FAFC),
                                Color(0xFFE2E8F0),
                                Color(0xFFCBD5E1),
                                Color(0xFF94A3B8)
                            )
                            val fullLitBrush = Brush.radialGradient(
                                colors = litColors,
                                center = Offset(center.x - radius * 0.22f, center.y - radius * 0.22f),
                                radius = radius * 1.38f
                            )
                            val isWaxing = fraction <= 0.5f
                            val hemisphereSign = if (city.latitude >= 0.0) 1f else -1f
                            val phaseLitBrush = Brush.radialGradient(
                                colors = litColors,
                                center = Offset(
                                    center.x + (if (isWaxing) radius * 0.16f else -radius * 0.16f) * hemisphereSign,
                                    center.y - radius * 0.18f
                                ),
                                radius = radius * 1.48f
                            )
                            val limbDarkeningBrush = Brush.radialGradient(
                                colorStops = arrayOf(
                                    0.0f to Color.Transparent,
                                    0.66f to Color.Transparent,
                                    0.88f to Color(0xFF0F172A).copy(alpha = 0.18f),
                                    1.0f to Color(0xFF020617).copy(alpha = 0.40f)
                                ),
                                center = center,
                                radius = radius
                            )
                            val newMoonStroke = Stroke(width = 1.6f)
                            val moonRimStroke = Stroke(width = (radius * 0.03f).coerceAtLeast(0.75f))
                            val moonCraterStroke = Stroke(width = (radius * 0.025f).coerceAtLeast(0.6f))

                            if (illumination in 7..93) {
                                val steps = 36
                                val terminatorFactor = ((illumination - 50f) / 50f).coerceIn(-1f, 1f)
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
                                    newMoonStroke = newMoonStroke,
                                    discPath = moonDiscPath,
                                    limbDarkeningBrush = limbDarkeningBrush,
                                    rimStroke = moonRimStroke,
                                    craterStroke = moonCraterStroke
                                )
                            }
                        }
                )
            }
        }
    }
}

/**
 * Photorealistic 2.5D celestial header orb: deep twilight glass circle framing a glowing
 * golden sun hemisphere, a crisp silver sculpted crescent moon, and a specular rim highlight.
 */
@Composable
private fun HeaderCelestialOrb(
    size: Dp = 36.dp,
    contentDescription: String? = null,
    modifier: Modifier = Modifier
) {
    val crescentPath = remember { Path() }
    val orbClipPath = remember { Path() }
    val semanticMod = if (contentDescription != null) {
        val desc = contentDescription
        Modifier.semantics { this.contentDescription = desc }
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .then(semanticMod)
            .size(size)
            .drawWithCache {
                val w = this.size.width
                val h = this.size.height
                val center = Offset(w * 0.5f, h * 0.5f)
                val r = minOf(w, h) * 0.49f

                orbClipPath.rewind()
                orbClipPath.addOval(
                    Rect(center.x - r, center.y - r, center.x + r, center.y + r)
                )

                val skyBgBrush = Brush.linearGradient(
                    colors = listOf(
                        Color(0xFF0F172A),
                        Color(0xFF1E1B4B),
                        Color(0xFF312E81)
                    ),
                    start = Offset(0f, 0f),
                    end = Offset(w, h)
                )
                val sunCenter = Offset(w * 0.36f, h * 0.64f)
                val sunGlowBrush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFFFDE68A).copy(alpha = 0.62f),
                        Color(0xFFF59E0B).copy(alpha = 0.25f),
                        Color.Transparent
                    ),
                    center = sunCenter,
                    radius = r * 0.92f
                )
                val sunSphereBrush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFFFFFFFF),
                        Color(0xFFFEF08A),
                        Color(0xFFFBBF24),
                        Color(0xFFD97706)
                    ),
                    center = Offset(sunCenter.x - r * 0.12f, sunCenter.y - r * 0.12f),
                    radius = r * 0.56f
                )

                val moonCenter = Offset(w * 0.65f, h * 0.34f)
                val moonR = r * 0.31f
                val moonGlowBrush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFFE2E8F0).copy(alpha = 0.42f),
                        Color(0xFF818CF8).copy(alpha = 0.12f),
                        Color.Transparent
                    ),
                    center = moonCenter,
                    radius = moonR * 2.0f
                )
                val moonLitBrush = Brush.radialGradient(
                    colors = listOf(Color(0xFFFFFFFF), Color(0xFFE2E8F0), Color(0xFF94A3B8)),
                    center = Offset(moonCenter.x + moonR * 0.2f, moonCenter.y - moonR * 0.2f),
                    radius = moonR * 1.4f
                )

                // Sculpted crescent moon path (right illuminated limb)
                crescentPath.rewind()
                val steps = 18
                for (i in 0..steps) {
                    val theta = (i.toFloat() / steps) * PI.toFloat()
                    val x = moonCenter.x + moonR * sin(theta)
                    val y = moonCenter.y - moonR * cos(theta)
                    if (i == 0) crescentPath.moveTo(x, y) else crescentPath.lineTo(x, y)
                }
                for (i in steps downTo 0) {
                    val theta = (i.toFloat() / steps) * PI.toFloat()
                    val x = moonCenter.x + moonR * 0.38f * sin(theta)
                    val y = moonCenter.y - moonR * cos(theta)
                    crescentPath.lineTo(x, y)
                }
                crescentPath.close()

                val glassRimBrush = Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.55f),
                        Color(0xFFA5B4FC).copy(alpha = 0.25f),
                        Color(0xFFF59E0B).copy(alpha = 0.32f)
                    ),
                    startY = 0f,
                    endY = h
                )
                val rimStroke = Stroke(width = 1.1.dp.toPx())
                val specularArcTopLeft = Offset(center.x - r * 0.72f, center.y - r * 0.78f)
                val specularArcSize = Size(r * 1.44f, r * 0.76f)
                val specularStroke = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round)

                onDrawBehind {
                    clipPath(orbClipPath) {
                        drawCircle(brush = skyBgBrush, radius = r, center = center)
                        // Subtle tiny star specks
                        drawCircle(
                            color = Color.White.copy(alpha = 0.75f),
                            radius = r * 0.04f,
                            center = Offset(w * 0.26f, h * 0.27f)
                        )
                        drawCircle(
                            color = Color(0xFFE2E8F0).copy(alpha = 0.55f),
                            radius = r * 0.028f,
                            center = Offset(w * 0.44f, h * 0.19f)
                        )
                        // Glowing golden 2.5D sun hemisphere
                        drawCircle(brush = sunGlowBrush, radius = r * 0.92f, center = sunCenter)
                        drawCircle(brush = sunSphereBrush, radius = r * 0.42f, center = sunCenter)
                        // Crisp silver sculpted crescent moon
                        drawCircle(brush = moonGlowBrush, radius = moonR * 2.0f, center = moonCenter)
                        drawPath(path = crescentPath, brush = moonLitBrush)
                        // Top glass specular reflection
                        drawArc(
                            color = Color.White.copy(alpha = 0.38f),
                            startAngle = 205f,
                            sweepAngle = 130f,
                            useCenter = false,
                            topLeft = specularArcTopLeft,
                            size = specularArcSize,
                            style = specularStroke
                        )
                    }
                    drawCircle(
                        brush = glassRimBrush,
                        radius = r - rimStroke.width * 0.5f,
                        center = center,
                        style = rimStroke
                    )
                }
            }
    )
}

/**
 * Photorealistic 2.5D Sunrise emblem: glowing golden sun emerging over a luminous horizon
 * with warm atmospheric sunrise bloom and subtle reflection shimmer below the horizon.
 */
@Composable
private fun SunriseHorizonIcon(
    size: Dp = 34.dp,
    contentDescription: String? = null,
    modifier: Modifier = Modifier
) {
    val upperClipPath = remember { Path() }
    val semanticMod = if (contentDescription != null) {
        val desc = contentDescription
        Modifier.semantics { this.contentDescription = desc }
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .then(semanticMod)
            .size(size)
            .drawWithCache {
                val w = this.size.width
                val h = this.size.height
                val horizonY = h * 0.66f
                val sunCenter = Offset(w * 0.5f, horizonY + h * 0.04f)
                val sunR = w * 0.25f

                upperClipPath.rewind()
                upperClipPath.addRect(Rect(0f, 0f, w, horizonY))

                val bgBrush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFFFDE68A).copy(alpha = 0.42f),
                        Color(0xFFF59E0B).copy(alpha = 0.16f),
                        Color.Transparent
                    ),
                    center = Offset(w * 0.5f, horizonY * 0.88f),
                    radius = w * 0.52f
                )
                val sunCoronaBrush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFFFFFBEB).copy(alpha = 0.72f),
                        Color(0xFFFBBF24).copy(alpha = 0.34f),
                        Color.Transparent
                    ),
                    center = sunCenter,
                    radius = sunR * 2.0f
                )
                val sunSphereBrush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFFFFFFFF),
                        Color(0xFFFEF08A),
                        Color(0xFFFBBF24),
                        Color(0xFFEA580C)
                    ),
                    center = Offset(sunCenter.x - sunR * 0.18f, sunCenter.y - sunR * 0.25f),
                    radius = sunR * 1.25f
                )
                val horizonBrush = Brush.horizontalGradient(
                    colors = listOf(
                        Color.Transparent,
                        Color(0xFFFBBF24).copy(alpha = 0.85f),
                        Color(0xFFFFFBEB),
                        Color(0xFFFBBF24).copy(alpha = 0.85f),
                        Color.Transparent
                    ),
                    startX = w * 0.06f,
                    endX = w * 0.94f
                )
                val shimmerBrush = Brush.horizontalGradient(
                    colors = listOf(
                        Color.Transparent,
                        Color(0xFFFDE68A).copy(alpha = 0.55f),
                        Color.Transparent
                    ),
                    startX = w * 0.20f,
                    endX = w * 0.80f
                )
                val shimmerSubBrush = Brush.horizontalGradient(
                    colors = listOf(
                        Color.Transparent,
                        Color(0xFFF59E0B).copy(alpha = 0.35f),
                        Color.Transparent
                    ),
                    startX = w * 0.30f,
                    endX = w * 0.70f
                )
                val horizonStroke = 1.6.dp.toPx()
                val shimmerStroke = 1.1.dp.toPx()

                onDrawBehind {
                    drawCircle(brush = bgBrush, radius = w * 0.50f, center = Offset(w * 0.5f, h * 0.5f))
                    clipPath(upperClipPath) {
                        drawCircle(brush = sunCoronaBrush, radius = sunR * 2.0f, center = sunCenter)
                        drawCircle(brush = sunSphereBrush, radius = sunR, center = sunCenter)
                    }
                    // Luminous horizon line
                    drawLine(
                        brush = horizonBrush,
                        start = Offset(w * 0.06f, horizonY),
                        end = Offset(w * 0.94f, horizonY),
                        strokeWidth = horizonStroke,
                        cap = StrokeCap.Round
                    )
                    // Subtle golden reflection shimmer below horizon
                    drawLine(
                        brush = shimmerBrush,
                        start = Offset(w * 0.20f, horizonY + h * 0.11f),
                        end = Offset(w * 0.80f, horizonY + h * 0.11f),
                        strokeWidth = shimmerStroke,
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        brush = shimmerSubBrush,
                        start = Offset(w * 0.30f, horizonY + h * 0.20f),
                        end = Offset(w * 0.70f, horizonY + h * 0.20f),
                        strokeWidth = shimmerStroke,
                        cap = StrokeCap.Round
                    )
                }
            }
    )
}

/**
 * Photorealistic 2.5D Sunset emblem: warm coral-amber sun setting into a rich
 * twilight coral-to-violet horizon with subtle horizontal glow reflection.
 */
@Composable
private fun SunsetHorizonIcon(
    size: Dp = 34.dp,
    contentDescription: String? = null,
    modifier: Modifier = Modifier
) {
    val upperClipPath = remember { Path() }
    val semanticMod = if (contentDescription != null) {
        val desc = contentDescription
        Modifier.semantics { this.contentDescription = desc }
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .then(semanticMod)
            .size(size)
            .drawWithCache {
                val w = this.size.width
                val h = this.size.height
                val horizonY = h * 0.64f
                val sunCenter = Offset(w * 0.5f, horizonY + h * 0.08f)
                val sunR = w * 0.24f

                upperClipPath.rewind()
                upperClipPath.addRect(Rect(0f, 0f, w, horizonY))

                val twilightBloom = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFFFB923C).copy(alpha = 0.42f),
                        Color(0xFFF43F5E).copy(alpha = 0.22f),
                        Color(0xFF6366F1).copy(alpha = 0.14f),
                        Color.Transparent
                    ),
                    center = Offset(w * 0.5f, horizonY * 0.85f),
                    radius = w * 0.54f
                )
                val sunCoronaBrush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFFFDBA74).copy(alpha = 0.66f),
                        Color(0xFFFB7185).copy(alpha = 0.28f),
                        Color.Transparent
                    ),
                    center = sunCenter,
                    radius = sunR * 1.95f
                )
                val sunSphereBrush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFFFFF7ED),
                        Color(0xFFFDBA74),
                        Color(0xFFEA580C),
                        Color(0xFF9D174D)
                    ),
                    center = Offset(sunCenter.x - sunR * 0.16f, sunCenter.y - sunR * 0.24f),
                    radius = sunR * 1.25f
                )
                val horizonBrush = Brush.horizontalGradient(
                    colors = listOf(
                        Color(0xFF6366F1).copy(alpha = 0.15f),
                        Color(0xFFFB7185).copy(alpha = 0.82f),
                        Color(0xFFFFEDD5),
                        Color(0xFFFB923C).copy(alpha = 0.82f),
                        Color(0xFF6366F1).copy(alpha = 0.15f)
                    ),
                    startX = w * 0.06f,
                    endX = w * 0.94f
                )
                val shimmerBrush = Brush.horizontalGradient(
                    colors = listOf(
                        Color.Transparent,
                        Color(0xFFFB7185).copy(alpha = 0.48f),
                        Color(0xFFFDBA74).copy(alpha = 0.54f),
                        Color(0xFFFB7185).copy(alpha = 0.48f),
                        Color.Transparent
                    ),
                    startX = w * 0.18f,
                    endX = w * 0.82f
                )
                val shimmerSubBrush = Brush.horizontalGradient(
                    colors = listOf(
                        Color.Transparent,
                        Color(0xFF818CF8).copy(alpha = 0.36f),
                        Color.Transparent
                    ),
                    startX = w * 0.30f,
                    endX = w * 0.70f
                )
                val horizonStroke = 1.6.dp.toPx()
                val shimmerStroke = 1.1.dp.toPx()

                onDrawBehind {
                    drawCircle(brush = twilightBloom, radius = w * 0.52f, center = Offset(w * 0.5f, h * 0.5f))
                    clipPath(upperClipPath) {
                        drawCircle(brush = sunCoronaBrush, radius = sunR * 1.95f, center = sunCenter)
                        drawCircle(brush = sunSphereBrush, radius = sunR, center = sunCenter)
                    }
                    // Rich coral-to-violet luminous horizon line
                    drawLine(
                        brush = horizonBrush,
                        start = Offset(w * 0.06f, horizonY),
                        end = Offset(w * 0.94f, horizonY),
                        strokeWidth = horizonStroke,
                        cap = StrokeCap.Round
                    )
                    // Subtle twilight horizontal glow reflections
                    drawLine(
                        brush = shimmerBrush,
                        start = Offset(w * 0.18f, horizonY + h * 0.11f),
                        end = Offset(w * 0.82f, horizonY + h * 0.11f),
                        strokeWidth = shimmerStroke,
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        brush = shimmerSubBrush,
                        start = Offset(w * 0.30f, horizonY + h * 0.21f),
                        end = Offset(w * 0.70f, horizonY + h * 0.21f),
                        strokeWidth = shimmerStroke,
                        cap = StrokeCap.Round
                    )
                }
            }
    )
}
