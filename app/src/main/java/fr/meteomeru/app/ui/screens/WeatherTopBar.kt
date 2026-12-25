package fr.meteomeru.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.KeyboardArrowDown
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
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
    continuousSectionPosProvider: () -> Float? = { null },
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
    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    val actionBtnWidth = when {
        screenWidthDp >= 400 -> 44.dp
        screenWidthDp >= 360 -> 42.dp
        else -> 38.dp
    }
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
                    val manageCitiesTitleDesc = tr(
                        "Choisir une ville (${activeCity.localizedDisplayName()})",
                        "Choose city (${activeCity.localizedDisplayName()})"
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .semantics {
                                contentDescription = manageCitiesTitleDesc
                            }
                            .clickable(onClickLabel = tr("Ouvrir la liste des villes", "Open city manager")) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onOpenCityManager()
                            }
                            .testTag("manage_cities_top_button")
                    ) {
                        AnimatedContent(
                            targetState = activeCity.localizedDisplayName(),
                            transitionSpec = { IosMotion.HeaderTitleTransition },
                            label = "top_bar_city_title"
                        ) { cityTitle ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                AutoResizedText(
                                    text = cityTitle,
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = if (screenWidthDp < 360) 15.5.sp else 17.sp,
                                        letterSpacing = (-0.25).sp
                                    ),
                                    minFontSize = 12.5.sp,
                                    color = ext.textPrimary,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                Spacer(modifier = Modifier.width(2.dp))
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowDown,
                                    contentDescription = null,
                                    tint = ext.accentCyan.copy(alpha = 0.85f),
                                    modifier = Modifier.size(16.dp)
                                )
                            }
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
                        onClick = onToggleSound,
                        colors = pillButtonColors,
                        modifier = Modifier
                            .width(actionBtnWidth)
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
                                val lifecycleOwner = LocalLifecycleOwner.current
                                val pulseState = remember { mutableFloatStateOf(1f) }
                                LaunchedEffect(isSoundEnabled, soundAnimAllowed, lifecycleOwner) {
                                    if (!soundAnimAllowed) {
                                        pulseState.floatValue = 1f
                                        return@LaunchedEffect
                                    }
                                    lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                                        var phaseRad = 0f
                                        while (true) {
                                            pulseState.floatValue = 1f + 0.22f * kotlin.math.sin(phaseRad)
                                            phaseRad = (phaseRad + 0.314f) % (2f * Math.PI.toFloat())
                                            delay(60L)
                                        }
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

                    val shareWeatherDesc = tr("Partager le bulletin météo", "Share weather forecast")
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .width(actionBtnWidth)
                            .height(48.dp)
                            .clip(CircleShape)
                            .semantics {
                                contentDescription = shareWeatherDesc
                            }
                            .bounceClick(pressedScale = 0.88f, enabled = displayReport != null, role = androidx.compose.ui.semantics.Role.Button, onClick = onShareWeather)
                            .testTag("share_weather_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = null,
                            tint = if (displayReport != null) ext.accentCyan else ext.accentCyan.copy(alpha = 0.32f),
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    var settingsGearRotationTarget by remember { mutableFloatStateOf(0f) }
                    val settingsGearRotationState = animateFloatAsState(
                        targetValue = settingsGearRotationTarget,
                        animationSpec = IosMotion.LiquidMorphSpring,
                        label = "settings_gear_nudge"
                    )
                    val appSettingsDesc = tr("Paramètres de l'application", "App settings")
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .width(actionBtnWidth)
                            .height(48.dp)
                            .clip(CircleShape)
                            .semantics {
                                contentDescription = appSettingsDesc
                            }
                            .bounceClick(pressedScale = 0.88f, role = androidx.compose.ui.semantics.Role.Button) {
                                settingsGearRotationTarget += 45f
                                onOpenSettings()
                            }
                            .testTag("settings_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = null,
                            tint = ext.accentCyan,
                            modifier = Modifier
                                .size(18.dp)
                                .graphicsLayer { rotationZ = settingsGearRotationState.value }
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
            continuousSectionPosProvider = continuousSectionPosProvider,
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
    val isAtmospherePaused = isScrollOrSwipeActive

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
