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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Stars
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.meteomeru.app.data.api.LightPollutionAtlasService
import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.data.model.CurrentConditions
import fr.meteomeru.app.data.model.DailyForecast
import fr.meteomeru.app.data.model.HourlyForecast
import fr.meteomeru.app.data.model.SpaceWeatherInfo
import fr.meteomeru.app.data.model.WeatherSource
import fr.meteomeru.app.ui.theme.LocalExtendedColors
import fr.meteomeru.app.ui.theme.LocalWeatherUnits
import fr.meteomeru.app.ui.theme.WeatherAmber
import fr.meteomeru.app.ui.theme.readableOnSurface
import fr.meteomeru.app.ui.util.IosMotion
import fr.meteomeru.app.util.AppStrings
import fr.meteomeru.app.util.isEnglish
import fr.meteomeru.app.util.tr

@Composable
fun AstroNightSkyCard(
    todayForecast: DailyForecast?,
    current: CurrentConditions,
    hourly: List<HourlyForecast> = emptyList(),
    city: CityLocation = CityLocation.MERU,
    spaceWeather: SpaceWeatherInfo = SpaceWeatherInfo(),
    timezoneId: String = "Europe/Paris",
    activeSource: WeatherSource = WeatherSource.AROME_HD,
    modifier: Modifier = Modifier
) {
    val ext = LocalExtendedColors.current
    val units = LocalWeatherUnits.current
    val astroCardBg = if (ext.isDark) Color(0xF20A1226) else ext.cardBackground

    // Real satellite light-pollution value (D. Lorenz World Atlas / NOAA VIIRS): instant memory lookup,
    // then one cached background fetch per city (never blocks composition, never re-downloads).
    val appContext = LocalContext.current.applicationContext
    val atlasEligible = !city.id.startsWith("egg_")
    var atlasSample by remember(city.id, city.latitude, city.longitude) {
        mutableStateOf(
            if (atlasEligible) LightPollutionAtlasService.peek(city.latitude, city.longitude) else null
        )
    }
    var atlasPending by remember(city.id, city.latitude, city.longitude) {
        mutableStateOf(atlasEligible && atlasSample == null)
    }
    LaunchedEffect(city.id, city.latitude, city.longitude, current.timeFormatted) {
        if (atlasEligible && atlasSample == null) {
            atlasSample = LightPollutionAtlasService.resolve(
                context = appContext,
                latitude = city.latitude,
                longitude = city.longitude,
                persist = !city.isGps,
                noStore = city.isGps
            )
        }
        atlasPending = false
    }

    val isEn = isEnglish()
    val isExpert = fr.meteomeru.app.ui.theme.isExpertTerminology()
    val currentMoonInfo = remember(todayForecast?.dateLabel, isEn) {
        MoonCalculator.calculateCurrentMoon()
    }
    val nightReport = remember(
        todayForecast?.dateLabel,
        current,
        hourly,
        city.id,
        city.latitude,
        city.longitude,
        spaceWeather,
        timezoneId,
        activeSource,
        units.temperature,
        atlasSample,
        atlasPending,
        isEn,
        isExpert
    ) {
        NightSkyAstronomyEngine.analyzeTonight(
            current = current,
            hourly = hourly,
            city = city,
            spaceWeather = spaceWeather,
            timezoneId = timezoneId,
            activeSource = activeSource,
            units = units,
            atlasSample = atlasSample,
            atlasPending = atlasPending,
            isExpert = isExpert
        )
    }

    var showAstroDetails by rememberSaveable(city.id, current.isDay) {
        mutableStateOf(!current.isDay)
    }
    val astroArrowRotationState = animateFloatAsState(
        targetValue = if (showAstroDetails) 180f else 0f,
        animationSpec = IosMotion.SnappyFloatSpring,
        label = "astro_arrow_rotation"
    )
    val astroBorderColorState = animateColorAsState(
        targetValue = if (showAstroDetails) ext.accentCyan.copy(alpha = 0.42f) else ext.accentCyan.copy(alpha = 0.24f),
        animationSpec = IosMotion.ColorSpring,
        label = "astro_border_color"
    )
    val scoreText = remember(nightReport.score, isEn) {
        "${String.format(AppStrings.locale, "%.1f", nightReport.score)}/10"
    }
    val milkyWayTileVerdict = remember(nightReport.milkyWay, isEn) {
        NightTargetVerdict(
            title = AppStrings.tr("Voie lactée", "Milky Way"),
            badge = nightReport.milkyWay.badge,
            status = nightReport.milkyWay.status,
            summary = nightReport.milkyWay.headline,
            color = nightReport.milkyWay.color
        )
    }

    Box(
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
            // 1. Clean Header with Score Pill & Expand Chevron
            val astroAccordionState = if (showAstroDetails) tr("Développé", "Expanded") else tr("Replié", "Collapsed")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .semantics {
                        role = Role.Button
                        stateDescription = astroAccordionState
                    }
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
                        contentDescription = tr("Observation céleste", "Stargazing"),
                        tint = if (ext.isDark) Color(0xFFA5B4FC) else Color(0xFF4F46E5),
                        modifier = Modifier.size(20.dp)
                    )
                }

                Spacer(modifier = Modifier.width(10.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("Astro & Ciel Nocturne", "Astro & Night Sky"),
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        ),
                        color = ext.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = tr("Étoiles, Voie lactée & Planètes", "Stars, Milky Way & Planets"),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        color = ext.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.width(6.dp))

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(nightReport.verdictColor.copy(alpha = 0.16f))
                        .border(1.dp, nightReport.verdictColor.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = scoreText,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.5.sp
                        ),
                        color = nightReport.verdictColor.readableOnSurface(ext.isDark),
                        maxLines = 1,
                        softWrap = false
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
                        contentDescription = if (showAstroDetails) tr("Réduire", "Collapse") else tr("Ouvrir", "Open"),
                        tint = ext.accentCyan,
                        modifier = Modifier
                            .size(18.dp)
                            .graphicsLayer { rotationZ = astroArrowRotationState.value }
                    )
                }
            }

            // 2. Immediate Plain-Language Verdict Banner (always visible)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(nightReport.verdictColor.copy(alpha = 0.10f))
                    .border(1.dp, nightReport.verdictColor.copy(alpha = 0.32f), RoundedCornerShape(14.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = nightReport.verdictTitle,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.5.sp
                    ),
                    color = nightReport.verdictColor.readableOnSurface(ext.isDark)
                )
                Text(
                    text = nightReport.verdictSubtitle,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp
                    ),
                    color = ext.textPrimary
                )
                val isBlockedWindow = nightReport.bestWindowLabel.contains("bouché", ignoreCase = true) ||
                    nightReport.bestWindowLabel.contains("indisponibles", ignoreCase = true) ||
                    nightReport.bestWindowLabel.contains("overcast", ignoreCase = true) ||
                    nightReport.bestWindowLabel.contains("unavailable", ignoreCase = true)
                val windowPillBg = if (ext.isDark) Color(0xFF0C1428) else Color(0xD9FFFFFF)
                val windowPillBorder = if (isBlockedWindow) {
                    Color(0xFFEF4444).copy(alpha = 0.35f)
                } else {
                    WeatherAmber.copy(alpha = 0.35f)
                }
                val windowAccentColor = when {
                    isBlockedWindow && ext.isDark -> Color(0xFFFCA5A5)
                    isBlockedWindow -> Color(0xFFB91C1C)
                    ext.isDark -> Color(0xFFFDE68A)
                    else -> Color(0xFFB45309)
                }
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(windowPillBg)
                        .border(1.dp, windowPillBorder, RoundedCornerShape(8.dp))
                        .padding(horizontal = 9.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Schedule,
                        contentDescription = null,
                        tint = windowAccentColor,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = nightReport.bestWindowLabel,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp
                        ),
                        color = windowAccentColor
                    )
                }
            }

            // 3. Detailed Real Night Sky Breakdown
            AnimatedVisibility(
                visible = showAstroDetails,
                enter = IosMotion.AccordionEnter,
                exit = IosMotion.AccordionExit
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // 3A. 2x2 Clear Everyday Verdicts ("Que peut-on voir cette nuit ?")
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = tr("QUE VOIR CETTE NUIT ?", "WHAT TO SEE TONIGHT"),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp,
                                letterSpacing = 0.8.sp
                            ),
                            color = ext.textSecondary
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            AstroVerdictTile(
                                icon = Icons.Rounded.Stars,
                                verdict = nightReport.starsVerdict,
                                modifier = Modifier.weight(1f)
                            )
                            AstroVerdictTile(
                                icon = Icons.Rounded.AutoAwesome,
                                verdict = milkyWayTileVerdict,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            AstroVerdictTile(
                                verdict = nightReport.planetsVerdict,
                                modifier = Modifier.weight(1f),
                                leadingIcon = {
                                    MiniSculptedMoonBadge(
                                        size = 15.dp,
                                        phaseFraction = currentMoonInfo.phaseFraction,
                                        illuminationPercent = currentMoonInfo.illuminationPercent,
                                        northernHemisphere = city.latitude >= 0.0
                                    )
                                }
                            )
                            AstroVerdictTile(
                                icon = Icons.Rounded.Public,
                                verdict = nightReport.eventsVerdict,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    // 3A-bis. 21h -> 05h Hourly Viewing Window Timeline
                    AstroPrimeWindowTimelineCard(
                        timeline = nightReport.timeline,
                        northernHemisphere = city.latitude >= 0.0
                    )

                    // 3B. Dedicated Milky Way & Light Pollution (Bortle) Card
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (ext.isDark) Color(0xFF131D36) else ext.subtleSurface)
                            .border(1.dp, Color(0xFF818CF8).copy(alpha = 0.28f), RoundedCornerShape(14.dp))
                            .padding(12.dp),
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
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    tint = nightReport.milkyWay.color.readableOnSurface(ext.isDark),
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = tr("Voie lactée cette nuit", "Milky Way tonight"),
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp
                                    ),
                                    color = ext.textPrimary
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(nightReport.milkyWay.color.copy(alpha = 0.18f))
                                    .padding(horizontal = 7.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = nightReport.milkyWay.badge,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 10.sp
                                    ),
                                    color = nightReport.milkyWay.color.readableOnSurface(ext.isDark),
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }

                        Text(
                            text = nightReport.milkyWay.headline,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp
                            ),
                            color = ext.textPrimary
                        )
                        Text(
                            text = nightReport.milkyWay.detail,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 11.sp,
                                lineHeight = 15.5.sp
                            ),
                            color = ext.textSecondary
                        )

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(ext.divider)
                        )

                        // Light pollution (Bortle) in plain language
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Stars,
                                    contentDescription = null,
                                    tint = nightReport.bortle.badgeColor.readableOnSurface(ext.isDark),
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = nightReport.bortle.title,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp
                                    ),
                                    color = nightReport.bortle.badgeColor.readableOnSurface(ext.isDark)
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(ext.accentCyan.copy(alpha = 0.14f))
                                    .padding(horizontal = 7.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = nightReport.bortle.sqm,
                                    maxLines = 1,
                                    softWrap = false,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 9.5.sp
                                    ),
                                    color = ext.accentCyan
                                )
                            }
                        }
                        Text(
                            text = nightReport.bortlePlainGuide,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 11.sp,
                                lineHeight = 15.sp
                            ),
                            color = ext.textSecondary
                        )
                    }

                    // 3B-bis. Interactive Global VIIRS Light-Pollution "Spot Astro" Map
                    AstroSpotMapCard(
                        city = city,
                        refreshKey = current.timeFormatted
                    )

                    // 3C. Visible Naked-Eye Planets Tonight (Real NASA JPL J2000 Ephemeris)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(ext.subtleSurface)
                            .border(1.dp, ext.cardBorder, RoundedCornerShape(14.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = tr("Planètes visibles à l'œil nu", "Naked-eye planets tonight"),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.5.sp
                                ),
                                color = ext.textPrimary
                            )
                            Text(
                                text = run {
                                    val count = nightReport.visiblePlanets.size
                                    if (count == 0) tr("Aucune", "None")
                                    else tr("$count visible${if (count > 1) "s" else ""}", "$count visible")
                                },
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 10.sp
                                ),
                                color = ext.accentCyan
                            )
                        }

                        if (nightReport.visiblePlanets.isEmpty()) {
                            Text(
                                text = tr(
                                    "Aucune planète brillante bien placée au-dessus de l'horizon cette nuit.",
                                    "No bright planets well placed above the horizon tonight."
                                ),
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                                color = ext.textSecondary
                            )
                        } else {
                            nightReport.visiblePlanets.forEach { planet ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        modifier = Modifier.weight(1f),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(9.dp)
                                                .clip(CircleShape)
                                                .background(planetDotColor(planet.name))
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Column {
                                            Text(
                                                text = planet.name,
                                                style = MaterialTheme.typography.bodySmall.copy(
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 12.sp
                                                ),
                                                color = ext.textPrimary
                                            )
                                            Text(
                                                text = planet.hint,
                                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                                color = ext.textSecondary
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            text = planet.periodLabel,
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 10.5.sp
                                            ),
                                            color = ext.accentCyan
                                        )
                                        Text(
                                            text = "${planet.compassDirection} • max ${planet.maxAltitudeDeg}°",
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                            color = ext.textSecondary
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // 3D. Real Nighttime Weather Conditions (Cloud Layers, Real Moon Rise/Set, Dew & Visibility)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(ext.subtleSurface)
                            .border(1.dp, ext.cardBorder, RoundedCornerShape(14.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        AstroConditionRow(
                            icon = Icons.Rounded.Cloud,
                            iconTint = ext.accentCyan,
                            label = tr("Nuages cette nuit (${activeSource.localizedShortName()})", "Clouds tonight (${activeSource.localizedShortName()})"),
                            value = nightReport.clouds.plainSummary,
                            subValue = nightReport.clouds.layersDetail
                        )
                        AstroConditionRow(
                            iconTint = if (ext.isDark) Color(0xFFA5B4FC) else Color(0xFF4F46E5),
                            label = tr("Lune cette nuit", "Moon tonight"),
                            value = nightReport.moonTonightSummary,
                            leadingIcon = {
                                MiniSculptedMoonBadge(
                                    size = 19.dp,
                                    phaseFraction = currentMoonInfo.phaseFraction,
                                    illuminationPercent = currentMoonInfo.illuminationPercent,
                                    northernHemisphere = city.latitude >= 0.0,
                                    contentDescription = tr("Lune cette nuit", "Moon tonight")
                                )
                            }
                        )
                        val dewTint = if (nightReport.isDewRisk) WeatherAmber.readableOnSurface(ext.isDark) else ext.accentCyan
                        AstroConditionRow(
                            icon = Icons.Rounded.WaterDrop,
                            iconTint = dewTint,
                            label = tr("Transparence de l'air & Buée", "Air transparency & Dew"),
                            value = nightReport.airTransparencySummary,
                            valueColor = if (nightReport.isDewRisk) WeatherAmber.readableOnSurface(ext.isDark) else ext.textPrimary
                        )
                    }

                    // 3E. Unified Real Night Timeline (Twilight + Meeus Moon + Hourly Clouds), NOAA Kp Auroras & IMO Meteors
                    DeepSkyAndSpaceWeatherPanel(
                        nightReport = nightReport,
                        spaceWeather = spaceWeather,
                        city = city
                    )

                    // 3F. Clear Transparent Scientific Sources (crisp dark/light contrast)
                    val sourcesBg = if (ext.isDark) Color(0xFF0E172E) else ext.subtleSurface
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(sourcesBg)
                            .border(1.dp, ext.cardBorder, RoundedCornerShape(12.dp))
                            .padding(11.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.Info,
                                contentDescription = tr("Sources des données", "Data sources"),
                                tint = ext.accentCyan,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = tr("Sources vérifiées", "Verified sources"),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 10.5.sp
                                ),
                                color = ext.textPrimary
                            )
                        }
                        nightReport.sourcesLines.forEach { sourceLine ->
                            Text(
                                text = "• $sourceLine",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.sp,
                                    lineHeight = 14.sp
                                ),
                                color = ext.textSecondary
                            )
                        }
                    }
                }
            }
        }
    }
}
