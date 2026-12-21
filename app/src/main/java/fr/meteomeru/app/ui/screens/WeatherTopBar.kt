package fr.meteomeru.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.LocationCity
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.data.model.MeruWeatherReport
import fr.meteomeru.app.ui.components.AppBrandLogoBadge
import fr.meteomeru.app.ui.components.AutoResizedText
import fr.meteomeru.app.ui.components.FullScreenWeatherAtmosphereView
import fr.meteomeru.app.ui.theme.LocalExtendedColors
import fr.meteomeru.app.ui.util.IosMotion
import fr.meteomeru.app.ui.util.PremiumHaptics
import fr.meteomeru.app.ui.util.WeatherFormatters
import fr.meteomeru.app.ui.util.bounceClick
import fr.meteomeru.app.ui.util.rememberAreAnimationsAllowed
import fr.meteomeru.app.util.DynamicWeatherIconManager
import fr.meteomeru.app.util.WeatherAmbianceType
import fr.meteomeru.app.util.WeatherIconType
import fr.meteomeru.app.util.isEnglish
import fr.meteomeru.app.util.tr
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WeatherTopAppBar(
    activeCity: CityLocation,
    displayReport: MeruWeatherReport?,
    isIconAutoSync: Boolean,
    isRefreshing: Boolean,
    isSoundEnabled: Boolean,
    activeSoundAmbiance: WeatherAmbianceType,
    activePageSectionIndexProvider: () -> Int,
    scrollCollapseProvider: () -> Float = { 0f },
    activeIsNightLayout: Boolean,
    showAstroSection: Boolean = true,
    effects3DEnabled: Boolean = true,
    onLogoTap: () -> Unit,
    onScrollToTop: () -> Unit = {},
    onOpenCityManager: () -> Unit,
    onShareWeather: () -> Unit,
    onRefresh: () -> Unit,
    onToggleSound: () -> Unit,
    onOpenSettings: () -> Unit,
    onSelectSection: (Int) -> Unit
) {
    val ext = LocalExtendedColors.current
    val haptic = LocalHapticFeedback.current
    val dynamicIcon by DynamicWeatherIconManager.currentIconFlow.collectAsStateWithLifecycle()
    val activeWeatherCode = displayReport?.current?.weatherCode ?: 1
    val activeIsDay = displayReport?.current?.isDay ?: false
    val isLiveBadgeMode = isIconAutoSync || dynamicIcon == WeatherIconType.DEFAULT
    val (badgeCode, badgeIsDay) = if (isLiveBadgeMode) {
        activeWeatherCode to activeIsDay
    } else {
        when (dynamicIcon) {
            WeatherIconType.SUNNY -> 0 to true
            WeatherIconType.NIGHT_CLEAR -> 0 to false
            WeatherIconType.NIGHT_CLOUDY -> 1 to false
            WeatherIconType.NIGHT_RAINY -> 61 to false
            WeatherIconType.DEFAULT -> activeWeatherCode to activeIsDay
            WeatherIconType.CLOUDY -> 3 to activeIsDay
            WeatherIconType.RAINY -> 61 to activeIsDay
            WeatherIconType.STORMY -> 95 to activeIsDay
            WeatherIconType.SNOWY -> 71 to activeIsDay
        }
    }
    val isEn = isEnglish()
    val activeConditionText = remember(displayReport?.current?.weatherCode, displayReport?.current?.isDay, isEn) {
        displayReport?.current?.let { WeatherFormatters.getWeatherDescription(it.weatherCode, it.isDay) }.orEmpty()
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(ext.headerBackground)
    ) {
        TopAppBar(
            title = {
                val logoSettingsDesc = tr(
                    "Ouvrir les paramètres de Météo ${activeCity.localizedDisplayName()}",
                    "Open ${activeCity.localizedDisplayName()} Weather settings"
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AppBrandLogoBadge(
                        weatherCode = badgeCode,
                        isDay = badgeIsDay,
                        badgeSize = 36.dp,
                        iconSize = 24.dp,
                        cornerRadius = 11.dp,
                        modifier = Modifier
                            .semantics {
                                contentDescription = logoSettingsDesc
                            }
                            .bounceClick(pressedScale = 0.88f, onClick = onLogoTap)
                    )
                    Spacer(modifier = Modifier.width(9.dp))
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClickLabel = tr("Remonter en haut de la page", "Scroll to top")) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onScrollToTop()
                            }
                            .testTag("top_bar_title_scroll_top")
                    ) {
                        AnimatedContent(
                            targetState = activeCity.localizedDisplayName(),
                            transitionSpec = { IosMotion.HeaderTitleTransition },
                            label = "top_bar_city_title"
                        ) { cityTitle ->
                            Text(
                                text = tr("Météo $cityTitle", "$cityTitle Weather"),
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.5.sp,
                                    letterSpacing = (-0.2).sp
                                ),
                                color = ext.textPrimary,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        Spacer(modifier = Modifier.height(1.dp))
                        val locDept = activeCity.localizedDepartment()
                        val compactDept = if (activeCity.isGps) {
                            val cleanDept = locDept.substringBefore("(").trim()
                            if (cleanDept.isBlank() || cleanDept.equals("Position GPS", ignoreCase = true) || cleanDept.equals("GPS location", ignoreCase = true) || cleanDept.equals("GPS", ignoreCase = true)) {
                                "GPS"
                            } else {
                                "GPS • $cleanDept"
                            }
                        } else {
                            locDept
                        }
                        val conditionColor = if (ext.isDark && !activeIsDay && isLiveBadgeMode) {
                            Color(0xFFBAE6FD)
                        } else {
                            ext.textPrimary.copy(alpha = 0.92f)
                        }
                        val subtitleAnnotated = remember(
                            compactDept,
                            activeConditionText,
                            ext.textSecondary,
                            ext.accentCyan,
                            conditionColor
                        ) {
                            buildAnnotatedString {
                                withStyle(SpanStyle(color = ext.textSecondary, fontWeight = FontWeight.Medium)) {
                                    append(compactDept)
                                }
                                if (activeConditionText.isNotBlank()) {
                                    withStyle(SpanStyle(color = ext.accentCyan.copy(alpha = 0.7f))) {
                                        append(" • ")
                                    }
                                    withStyle(SpanStyle(color = conditionColor, fontWeight = FontWeight.SemiBold)) {
                                        append(activeConditionText)
                                    }
                                }
                            }
                        }
                        Text(
                            text = subtitleAnnotated,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            },
            actions = {
                val pillButtonColors = IconButtonDefaults.iconButtonColors(
                    containerColor = Color.Transparent,
                    contentColor = ext.accentCyan
                )
                Row(
                    modifier = Modifier
                        .padding(end = 6.dp)
                        .clip(RoundedCornerShape(50))
                        .background(ext.pillBackground)
                        .border(1.dp, ext.cardBorder, RoundedCornerShape(50))
                        .padding(horizontal = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onOpenCityManager,
                        colors = pillButtonColors,
                        modifier = Modifier
                            .width(40.dp)
                            .height(48.dp)
                            .clip(CircleShape)
                            .bounceClick(pressedScale = 0.88f, onClick = onOpenCityManager)
                            .testTag("manage_cities_top_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.LocationCity,
                            contentDescription = tr("Gérer mes villes et communes favorites", "Manage favorite cities"),
                            tint = ext.accentCyan,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    IconButton(
                        onClick = onShareWeather,
                        enabled = displayReport != null,
                        colors = pillButtonColors,
                        modifier = Modifier
                            .width(40.dp)
                            .height(48.dp)
                            .clip(CircleShape)
                            .bounceClick(pressedScale = 0.88f, enabled = displayReport != null, onClick = onShareWeather)
                            .testTag("share_weather_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = tr("Partager le bulletin météo", "Share weather forecast"),
                            tint = if (displayReport != null) ext.accentCyan else ext.accentCyan.copy(alpha = 0.32f),
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    RotatingRefreshButton(
                        isRefreshing = isRefreshing,
                        onRefresh = onRefresh
                    )

                    IconButton(
                        onClick = onToggleSound,
                        colors = pillButtonColors,
                        modifier = Modifier
                            .width(40.dp)
                            .height(48.dp)
                            .clip(CircleShape)
                            .testTag("sound_toggle_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            AnimatedContent(
                                targetState = isSoundEnabled,
                                transitionSpec = {
                                    ContentTransform(
                                        targetContentEnter = scaleIn(initialScale = 0.72f, animationSpec = IosMotion.LiquidMorphSpring) +
                                            fadeIn(animationSpec = tween(160)),
                                        initialContentExit = scaleOut(targetScale = 0.72f, animationSpec = tween(110)) +
                                            fadeOut(animationSpec = tween(110)),
                                        sizeTransform = null
                                    )
                                },
                                label = "sound_icon_morph"
                            ) { soundOn ->
                                Icon(
                                    imageVector = if (soundOn) {
                                        Icons.AutoMirrored.Rounded.VolumeUp
                                    } else {
                                        Icons.AutoMirrored.Rounded.VolumeOff
                                    },
                                    contentDescription = if (soundOn) {
                                        tr(
                                            "Couper l'ambiance sonore météo (${activeSoundAmbiance.localizedShortLabel()})",
                                            "Mute weather soundscape (${activeSoundAmbiance.localizedShortLabel()})"
                                        )
                                    } else {
                                        tr(
                                            "Activer l'ambiance sonore météo (${activeSoundAmbiance.localizedShortLabel()})",
                                            "Enable weather soundscape (${activeSoundAmbiance.localizedShortLabel()})"
                                        )
                                    },
                                    tint = if (soundOn) ext.accentAmber else ext.accentCyan.copy(alpha = 0.78f),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            if (isSoundEnabled) {
                                val soundAnimAllowed = rememberAreAnimationsAllowed() && effects3DEnabled
                                val pulseState = remember { mutableFloatStateOf(1f) }
                                LaunchedEffect(isSoundEnabled, soundAnimAllowed) {
                                    if (!soundAnimAllowed) {
                                        pulseState.floatValue = 1f
                                        return@LaunchedEffect
                                    }
                                    var phaseRad = 0f
                                    while (true) {
                                        pulseState.floatValue = 1f + 0.22f * kotlin.math.sin(phaseRad)
                                        phaseRad = (phaseRad + 0.314f) % (2f * Math.PI.toFloat())
                                        delay(60L)
                                    }
                                }
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .size(5.dp)
                                        .graphicsLayer {
                                            val s = pulseState.floatValue
                                            scaleX = s
                                            scaleY = s
                                            alpha = (0.65f + (s - 0.78f) * 0.8f).coerceIn(0.6f, 1f)
                                        }
                                        .clip(CircleShape)
                                        .background(Color(0xFF10B981))
                                )
                            }
                        }
                    }

                    var settingsGearRotationTarget by remember { mutableFloatStateOf(0f) }
                    val settingsGearRotation by animateFloatAsState(
                        targetValue = settingsGearRotationTarget,
                        animationSpec = IosMotion.LiquidMorphSpring,
                        label = "settings_gear_nudge"
                    )
                    IconButton(
                        onClick = {
                            settingsGearRotationTarget += 45f
                            onOpenSettings()
                        },
                        colors = pillButtonColors,
                        modifier = Modifier
                            .width(40.dp)
                            .height(48.dp)
                            .clip(CircleShape)
                            .bounceClick(pressedScale = 0.88f) {
                                settingsGearRotationTarget += 45f
                                onOpenSettings()
                            }
                            .testTag("settings_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = tr("Paramètres de l'application", "App settings"),
                            tint = ext.accentCyan,
                            modifier = Modifier
                                .size(18.dp)
                                .graphicsLayer { rotationZ = settingsGearRotation }
                        )
                    }
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = ext.headerBackground,
                titleContentColor = ext.textPrimary
            ),
            windowInsets = WindowInsets.statusBars
                .union(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                .union(WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal))
        )

        QuickJumpAnchorBar(
            activeSectionProvider = activePageSectionIndexProvider,
            scrollCollapseProvider = scrollCollapseProvider,
            isNightLayout = activeIsNightLayout,
            showAstroSection = showAstroSection,
            onSelectSection = onSelectSection,
            enableTestTags = true,
            modifier = Modifier
                .windowInsetsPadding(
                    WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)
                        .union(WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal))
                )
                .padding(start = 16.dp, end = 16.dp, bottom = 8.dp)
        )

        // Subtle non-intrusive 2.dp background refresh indicator overlaid on a soft header hairline
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.dp)
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(ext.divider)
            )
            if (isRefreshing && displayReport != null) {
                LinearProgressIndicator(
                    color = ext.accentCyan,
                    trackColor = Color.Transparent,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp)
                        .testTag("background_refresh_indicator")
                )
            }
        }
    }
}

/**
 * Progressive atmospheric top scrim anchored directly below [WeatherTopAppBar] so the
 * header dissolves seamlessly into the animated sky with no harsh horizontal seam.
 */
@Composable
internal fun TopHeaderAtmosphericScrim(
    modifier: Modifier = Modifier
) {
    val ext = LocalExtendedColors.current
    val scrimBrush = remember(ext.headerBackground, ext.isDark) {
        val base = ext.headerBackground
        if (ext.isDark) {
            Brush.verticalGradient(
                0.0f to base.copy(alpha = 0.88f),
                0.35f to base.copy(alpha = 0.48f),
                0.70f to base.copy(alpha = 0.16f),
                1.0f to Color.Transparent
            )
        } else {
            Brush.verticalGradient(
                0.0f to base.copy(alpha = 0.72f),
                0.38f to base.copy(alpha = 0.34f),
                0.74f to base.copy(alpha = 0.10f),
                1.0f to Color.Transparent
            )
        }
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp)
            .background(scrimBrush)
    )
}

@Composable
internal fun AtmosphereBackgroundLayer(
    displayReport: MeruWeatherReport?,
    effects3DEnabled: Boolean,
    isScrollOrSwipeActiveProvider: () -> Boolean
) {
    val isScrollOrSwipeActive = isScrollOrSwipeActiveProvider()
    var isAtmospherePaused by remember { mutableStateOf(false) }

    LaunchedEffect(isScrollOrSwipeActive) {
        if (isScrollOrSwipeActive) {
            isAtmospherePaused = true
        } else {
            kotlinx.coroutines.delay(150)
            isAtmospherePaused = false
        }
    }

    if (displayReport != null) {
        FullScreenWeatherAtmosphereView(
            weatherCode = displayReport.current.weatherCode,
            isDay = displayReport.current.isDay,
            windSpeedKmh = displayReport.current.windSpeed,
            windDirectionDegrees = displayReport.current.windDirection,
            precipitationMm = displayReport.current.precipitation,
            sunrise = displayReport.daily.firstOrNull()?.sunrise,
            sunset = displayReport.daily.firstOrNull()?.sunset,
            effects3DEnabled = effects3DEnabled,
            isPaused = isAtmospherePaused,
            modifier = Modifier.fillMaxSize(),
            currentTimeFormatted = displayReport.current.timeFormatted,
            visibilityMeters = displayReport.current.visibilityMeters
        )
    } else {
        val ext = LocalExtendedColors.current
        val fallbackBgBrush = remember(ext.isDark) {
            if (ext.isDark) {
                Brush.verticalGradient(listOf(Color(0xFF0F172A), Color(0xFF1E293B)))
            } else {
                Brush.verticalGradient(listOf(Color(0xFFBAE0FC), Color(0xFFEBF5FF)))
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(fallbackBgBrush)
        )
    }
}

@Composable
internal fun QuickJumpAnchorBar(
    activeSectionProvider: () -> Int,
    scrollCollapseProvider: () -> Float = { 0f },
    isNightLayout: Boolean = false,
    showAstroSection: Boolean = true,
    onSelectSection: (Int) -> Unit,
    enableTestTags: Boolean = true,
    modifier: Modifier = Modifier
) {
    val ext = LocalExtendedColors.current
    val view = LocalView.current
    val isEn = isEnglish()
    val sections = remember(isNightLayout, showAstroSection, isEn) {
        if (!showAstroSection) {
            if (isEn) listOf("Overview", "Charts", "Mobility", "Air")
            else listOf("Synthèse", "Graphiques", "Mobilité", "Air")
        } else if (isNightLayout) {
            if (isEn) listOf("Overview", "Charts", "Mobility", "Astro", "Air")
            else listOf("Synthèse", "Graphiques", "Mobilité", "Astro", "Air")
        } else {
            if (isEn) listOf("Overview", "Charts", "Mobility", "Air", "Astro")
            else listOf("Synthèse", "Graphiques", "Mobilité", "Air", "Astro")
        }
    }
    val activeSection = activeSectionProvider().coerceIn(0, (sections.size - 1).coerceAtLeast(0))

    val animatedSectionPos = animateFloatAsState(
        targetValue = activeSection.toFloat(),
        animationSpec = IosMotion.LiquidMorphSpring,
        label = "quick_jump_sliding_pill"
    )

    val idleBgColor = ext.pillBackground
    val idleBorderColor = ext.cardBorder
    val mergedBgColor = if (ext.isDark) Color(0xCC0E223B) else Color(0xDCEAF3FC)
    val mergedBorderColor = if (ext.isDark) Color.White.copy(alpha = 0.22f) else ext.accentCyan.copy(alpha = 0.34f)
    val activeBgColor = if (ext.isDark) Color(0xF21A4064) else ext.accentCyan.copy(alpha = 0.18f)
    val activeBorderColor = ext.accentCyan.copy(alpha = 0.86f)
    val specularColor = Color.White.copy(alpha = if (ext.isDark) 0.22f else 0.55f)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .drawWithCache {
                val gapPx = 6.dp.toPx()
                val count = sections.size.coerceAtLeast(1)
                val pillW = ((size.width - (count - 1) * gapPx) / count).coerceAtLeast(1f)
                val pillH = size.height
                val corner = CornerRadius(pillH / 2f, pillH / 2f)
                val strokeW = 1.dp.toPx()
                val halfStroke = strokeW / 2f
                val borderStroke = Stroke(width = strokeW)
                val maxCondenseY = 2.dp.toPx()

                onDrawBehind {
                    val collapse = scrollCollapseProvider().coerceIn(0f, 1f)
                    val condenseY = maxCondenseY * collapse
                    val drawH = (pillH - condenseY * 2f).coerceAtLeast(1f)
                    val drawCorner = CornerRadius(drawH / 2f, drawH / 2f)

                    // Liquid Fusion Phase 1: individual pills expand across gaps and fade their separate borders
                    val individualAlpha = (1f - collapse * 1.35f).coerceIn(0f, 1f)
                    if (individualAlpha > 0.01f) {
                        val halfBridge = gapPx * 0.5f * collapse
                        for (i in 0 until count) {
                            val sx = (i * (pillW + gapPx) - halfBridge).coerceAtLeast(0f)
                            val right = (i * (pillW + gapPx) + pillW + halfBridge).coerceAtMost(size.width)
                            val w = (right - sx).coerceAtLeast(0f)
                            drawRoundRect(
                                color = idleBgColor.copy(alpha = idleBgColor.alpha * individualAlpha),
                                topLeft = Offset(sx, condenseY),
                                size = Size(w, drawH),
                                cornerRadius = drawCorner
                            )
                            drawRoundRect(
                                color = idleBorderColor.copy(alpha = idleBorderColor.alpha * individualAlpha),
                                topLeft = Offset(sx + halfStroke, condenseY + halfStroke),
                                size = Size((w - strokeW).coerceAtLeast(0f), (drawH - strokeW).coerceAtLeast(0f)),
                                cornerRadius = drawCorner,
                                style = borderStroke
                            )
                        }
                    }

                    // Liquid Fusion Phase 2: unified Liquid Glass capsule dissolves smoothly into view
                    val mergedAlpha = ((collapse - 0.12f) / 0.88f).coerceIn(0f, 1f)
                    if (mergedAlpha > 0.01f) {
                        drawRoundRect(
                            color = mergedBgColor.copy(alpha = mergedBgColor.alpha * mergedAlpha),
                            topLeft = Offset(0f, condenseY),
                            size = Size(size.width, drawH),
                            cornerRadius = drawCorner
                        )
                        drawRoundRect(
                            color = mergedBorderColor.copy(alpha = mergedBorderColor.alpha * mergedAlpha),
                            topLeft = Offset(halfStroke, condenseY + halfStroke),
                            size = Size((size.width - strokeW).coerceAtLeast(0f), (drawH - strokeW).coerceAtLeast(0f)),
                            cornerRadius = drawCorner,
                            style = borderStroke
                        )
                        // Subtle top specular glass glint across the unified capsule
                        drawLine(
                            color = specularColor.copy(alpha = specularColor.alpha * mergedAlpha * 0.65f),
                            start = Offset(drawH * 0.5f, condenseY + 1.2f * strokeW),
                            end = Offset((size.width - drawH * 0.5f).coerceAtLeast(drawH * 0.5f), condenseY + 1.2f * strokeW),
                            strokeWidth = strokeW * 0.8f
                        )
                    }

                    // Elastic liquid active indicator pill (stretches mid-flight like a liquid drop)
                    val curPos = animatedSectionPos.value
                    val stretch = IosMotion.computeLiquidStretchFactor(curPos, activeSection.toFloat())
                    val activePadX = (3.dp.toPx() * collapse)
                    val slotW = ((size.width - activePadX * 2f - (count - 1) * gapPx) / count).coerceAtLeast(1f)
                    val (activeX, activeW) = IosMotion.computeLiquidPillLeftAndWidth(
                        currentPos = curPos,
                        targetPos = activeSection.toFloat(),
                        slotWidth = slotW,
                        gap = gapPx,
                        pad = activePadX,
                        totalWidth = size.width
                    )
                    val activeInsetY = condenseY + (2.dp.toPx() * collapse)
                    val activeH = (pillH - activeInsetY * 2f).coerceAtLeast(1f)
                    val activeCorner = CornerRadius(activeH / 2f, activeH / 2f)

                    drawRoundRect(
                        color = activeBgColor,
                        topLeft = Offset(activeX, activeInsetY),
                        size = Size(activeW, activeH),
                        cornerRadius = activeCorner
                    )
                    drawRoundRect(
                        color = activeBorderColor.copy(alpha = (activeBorderColor.alpha * (1f - stretch * 0.4f)).coerceIn(0.4f, 1f)),
                        topLeft = Offset(activeX + halfStroke, activeInsetY + halfStroke),
                        size = Size((activeW - strokeW).coerceAtLeast(0f), (activeH - strokeW).coerceAtLeast(0f)),
                        cornerRadius = activeCorner,
                        style = borderStroke
                    )
                    // Specular top crest on active liquid pill
                    drawLine(
                        color = specularColor.copy(alpha = specularColor.alpha * 0.72f),
                        start = Offset(activeX + activeH * 0.45f, activeInsetY + strokeW * 1.1f),
                        end = Offset((activeX + activeW - activeH * 0.45f).coerceAtLeast(activeX + activeH * 0.45f), activeInsetY + strokeW * 1.1f),
                        strokeWidth = strokeW * 0.85f
                    )
                }
            }
            .then(if (enableTestTags) Modifier.testTag("quick_jump_anchor_bar") else Modifier),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        sections.forEachIndexed { idx, label ->
            val isSelected = activeSection == idx
            val pillText = if (isSelected) {
                if (ext.isDark) Color.White else ext.accentCyan
            } else {
                ext.textSecondary
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 36.dp)
                    .clip(RoundedCornerShape(50))
                    .bounceClick(pressedScale = 0.94f) {
                        PremiumHaptics.snap(view)
                        onSelectSection(idx)
                    }
                    .padding(horizontal = 6.dp, vertical = 8.dp)
                    .then(if (enableTestTags) Modifier.testTag("quick_jump_pill_$idx") else Modifier),
                contentAlignment = Alignment.Center
            ) {
                AutoResizedText(
                    text = label,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 11.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                    ),
                    minFontSize = 8.5.sp,
                    color = pillText,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

@Composable
internal fun RotatingRefreshButton(
    isRefreshing: Boolean,
    onRefresh: () -> Unit
) {
    val ext = LocalExtendedColors.current
    val animationsAllowed = rememberAreAnimationsAllowed()
    // Continuous GPU-only Animatable spin that smoothly decelerates to the next full 360° turn on completion
    val rotationAnim = remember { Animatable(0f) }

    LaunchedEffect(isRefreshing, animationsAllowed) {
        if (!animationsAllowed) {
            rotationAnim.snapTo(0f)
            return@LaunchedEffect
        }
        if (isRefreshing) {
            while (true) {
                val base = rotationAnim.value
                rotationAnim.animateTo(
                    targetValue = base + 360f,
                    animationSpec = tween(durationMillis = 820, easing = LinearEasing)
                )
                rotationAnim.snapTo(rotationAnim.value % 360f)
            }
        } else if (rotationAnim.value % 360f > 0.5f) {
            val currentMod = rotationAnim.value % 360f
            rotationAnim.snapTo(currentMod)
            rotationAnim.animateTo(
                targetValue = 360f,
                animationSpec = IosMotion.FluidFloatSpring
            )
            rotationAnim.snapTo(0f)
        }
    }

    val haptic = LocalHapticFeedback.current
    IconButton(
        onClick = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onRefresh()
        },
        colors = IconButtonDefaults.iconButtonColors(
            containerColor = Color.Transparent,
            contentColor = ext.accentCyan
        ),
        modifier = Modifier
            .width(42.dp)
            .height(48.dp)
            .clip(CircleShape)
            .testTag("refresh_button")
    ) {
        Icon(
            imageVector = Icons.Rounded.Refresh,
            contentDescription = tr("Actualiser la météo", "Refresh weather"),
            tint = ext.accentCyan,
            modifier = Modifier
                .size(18.dp)
                .graphicsLayer { rotationZ = rotationAnim.value }
        )
    }
}
