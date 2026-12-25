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
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.unit.IntSize
import fr.meteomeru.app.ui.util.LiquidGlassDragMath
import fr.meteomeru.app.ui.util.liquidGlassOpticalLens
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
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
import androidx.compose.ui.text.style.TextAlign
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
        screenWidthDp >= 420 -> 48.dp
        screenWidthDp >= 380 -> 44.dp
        else -> 40.dp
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
                            AutoResizedText(
                                text = tr("Météo $cityTitle", "$cityTitle Weather"),
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = if (screenWidthDp < 360) 14.5.sp else 15.5.sp,
                                    letterSpacing = (-0.2).sp
                                ),
                                minFontSize = 12.sp,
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
                    val manageCitiesDesc = tr("Gérer mes villes et communes favorites", "Manage favorite cities")
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .width(actionBtnWidth)
                            .height(48.dp)
                            .clip(CircleShape)
                            .semantics {
                                contentDescription = manageCitiesDesc
                            }
                            .bounceClick(pressedScale = 0.88f, role = androidx.compose.ui.semantics.Role.Button, onClick = onOpenCityManager)
                            .testTag("manage_cities_top_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.LocationCity,
                            contentDescription = null,
                            tint = ext.accentCyan,
                            modifier = Modifier.size(18.dp)
                        )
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

                    RotatingRefreshButton(
                        isRefreshing = isRefreshing,
                        onRefresh = onRefresh,
                        buttonWidth = actionBtnWidth
                    )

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

@Composable
internal fun QuickJumpAnchorBar(
    activeSectionProvider: () -> Int,
    continuousSectionPosProvider: () -> Float? = { null },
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
    val latestActiveSection by rememberUpdatedState(activeSection)
    val latestOnSelectSection by rememberUpdatedState(onSelectSection)
    val latestSectionsSize by rememberUpdatedState(sections.size)
    val animationsAllowed = rememberAreAnimationsAllowed()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val isLargeFont = density.fontScale >= 1.3f
    val gapPx = with(density) { 6.dp.toPx() }

    var barSize by remember { mutableStateOf(IntSize.Zero) }
    var isScrubbing by remember { mutableStateOf(false) }
    var liveDragFrac by remember { mutableFloatStateOf(activeSection.toFloat()) }
    var dragVelocity by remember { mutableFloatStateOf(0f) }
    var scrubHoveredIdx by remember { mutableIntStateOf(activeSection) }
    val scrubPos = remember { Animatable(activeSection.toFloat()) }
    val scrubLift = remember { Animatable(0f) }

    val animatedSectionPos = animateFloatAsState(
        targetValue = activeSection.toFloat(),
        animationSpec = IosMotion.LiquidMorphSpring,
        label = "quick_jump_sliding_pill"
    )

    val idleBgColor = ext.pillBackground
    val idleBorderColor = ext.cardBorder
    val activeBgColor = if (ext.isDark) Color(0xF21A4064) else ext.accentCyan.copy(alpha = 0.18f)
    val activeBorderColor = ext.accentCyan.copy(alpha = 0.86f)
    val liquidMergePath = remember { Path() }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .onSizeChanged { barSize = it }
            .liquidGlassOpticalLens(
                lensRect = {
                    val count = sections.size.coerceAtLeast(1)
                    val totalW = barSize.width.toFloat()
                    val totalH = barSize.height.toFloat()
                    val slotW = ((totalW - (count - 1) * gapPx) / count).coerceAtLeast(1f)
                    val livePos = if (isScrubbing) liveDragFrac else continuousSectionPosProvider()
                    val pos = (livePos ?: animatedSectionPos.value).coerceIn(0f, (count - 1).coerceAtLeast(0).toFloat())
                    val target = if (isScrubbing) scrubHoveredIdx.toFloat() else activeSection.toFloat()
                    LiquidGlassDragMath.computeInteractiveLensGeometry(
                        currentPos = pos,
                        targetPos = target,
                        velocitySlotsPerSec = dragVelocity,
                        lift = scrubLift.value,
                        slotWidth = slotW,
                        gap = gapPx,
                        pad = 0f,
                        totalWidth = totalW,
                        slotHeight = totalH
                    )
                },
                cornerRadius = 24.dp,
                lift = { scrubLift.value },
                velocitySlotsPerSec = { dragVelocity },
                isDark = ext.isDark,
                animationsAllowed = animationsAllowed
            )
            .pointerInput(sections.size, gapPx, animationsAllowed) {
                val touchSlop = viewConfiguration.touchSlop
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val count = latestSectionsSize
                    val widthPx = barSize.width.toFloat().coerceAtLeast(1f)
                    if (count <= 0) return@awaitEachGesture

                    val downX = down.position.x
                    val downY = down.position.y
                    val downFrac = LiquidGlassDragMath.pointerXToFraction(downX, widthPx, count, 0f, gapPx)
                    val downSlot = LiquidGlassDragMath.fractionToSlotIndex(downFrac, count)

                    var engagedScrub = false
                    var abortedVertical = false
                    var gestureCompleted = false
                    var lastX = downX
                    var lastEventTimeMs = down.uptimeMillis
                    var smoothedVel = 0f
                    var currentHovered = latestActiveSection
                    val holdDelayMs = if (downSlot == latestActiveSection) 45L else 115L

                    val holdJob = scope.launch {
                        delay(holdDelayMs)
                        if (!abortedVertical && !engagedScrub) {
                            engagedScrub = true
                            isScrubbing = true
                            liveDragFrac = downSlot.toFloat()
                            currentHovered = downSlot
                            scrubHoveredIdx = downSlot
                            if (animationsAllowed) {
                                launch { scrubLift.animateTo(1f, IosMotion.PressInSpring) }
                                launch { scrubPos.animateTo(downSlot.toFloat(), IosMotion.LiquidMorphSpring) }
                            } else {
                                scrubLift.snapTo(1f)
                                scrubPos.snapTo(downSlot.toFloat())
                            }
                            PremiumHaptics.crystallineTick(view)
                        }
                    }

                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                            if (change == null) break
                            if (!change.pressed) {
                                gestureCompleted = !change.isConsumed
                                break
                            }

                            val dx = change.position.x - downX
                            val dy = change.position.y - downY
                            if (!engagedScrub) {
                                if (kotlin.math.abs(dy) > touchSlop && kotlin.math.abs(dy) > kotlin.math.abs(dx) * 1.15f) {
                                    abortedVertical = true
                                    holdJob.cancel()
                                    break
                                }
                                if (kotlin.math.abs(dx) > touchSlop * 0.70f && kotlin.math.abs(dx) > kotlin.math.abs(dy) * 1.15f) {
                                    holdJob.cancel()
                                    engagedScrub = true
                                    isScrubbing = true
                                    liveDragFrac = LiquidGlassDragMath.pointerXToFraction(
                                        xPx = change.position.x,
                                        totalWidthPx = widthPx,
                                        count = count,
                                        padPx = 0f,
                                        gapPx = gapPx
                                    )
                                    lastX = change.position.x
                                    lastEventTimeMs = change.uptimeMillis
                                    if (animationsAllowed) {
                                        scope.launch { scrubLift.animateTo(1f, IosMotion.PressInSpring) }
                                    } else {
                                        scope.launch { scrubLift.snapTo(1f) }
                                    }
                                }
                            }

                            if (engagedScrub) {
                                if (change.positionChange() != Offset.Zero) {
                                    change.consume()
                                }
                                val nowMs = change.uptimeMillis
                                val dtSec = ((nowMs - lastEventTimeMs) / 1000f).coerceAtLeast(0.008f)
                                val slotStridePx = (widthPx / count).coerceAtLeast(1f)
                                val instVel = ((change.position.x - lastX) / slotStridePx) / dtSec
                                smoothedVel = smoothedVel * 0.65f + instVel * 0.35f
                                dragVelocity = smoothedVel
                                lastX = change.position.x
                                lastEventTimeMs = nowMs

                                val frac = LiquidGlassDragMath.pointerXToFraction(
                                    xPx = change.position.x,
                                    totalWidthPx = widthPx,
                                    count = count,
                                    padPx = 0f,
                                    gapPx = gapPx
                                )
                                val nextSlot = LiquidGlassDragMath.fractionToSlotIndex(frac, count)
                                liveDragFrac = frac
                                if (nextSlot != currentHovered) {
                                    currentHovered = nextSlot
                                    scrubHoveredIdx = nextSlot
                                    PremiumHaptics.crystallineTick(view)
                                }
                            }
                        }
                    } finally {
                        holdJob.cancel()
                        dragVelocity = 0f
                        if (gestureCompleted && !abortedVertical) {
                            val targetSlot = if (engagedScrub) currentHovered.coerceIn(0, count - 1) else downSlot
                            PremiumHaptics.magneticSnap(view)
                            latestOnSelectSection(targetSlot)
                            isScrubbing = false
                            scope.launch {
                                if (engagedScrub) scrubPos.snapTo(liveDragFrac)
                                if (animationsAllowed) {
                                    scrubPos.animateTo(targetSlot.toFloat(), IosMotion.LiquidMorphSpring)
                                } else {
                                    scrubPos.snapTo(targetSlot.toFloat())
                                }
                            }
                            if (animationsAllowed) {
                                scope.launch { scrubLift.animateTo(0f, IosMotion.PressReleaseSpring) }
                            } else {
                                scope.launch { scrubLift.snapTo(0f) }
                            }
                        } else if (engagedScrub) {
                            isScrubbing = false
                            scope.launch { scrubLift.animateTo(0f, IosMotion.PressReleaseSpring) }
                        }
                    }
                }
            }
            .drawWithCache {
                val count = sections.size.coerceAtLeast(1)
                val pillW = ((size.width - (count - 1) * gapPx) / count).coerceAtLeast(1f)
                val pillH = size.height
                val pillR = pillH / 2f
                val corner = CornerRadius(pillR, pillR)
                val strokeW = 1.dp.toPx()
                val halfStroke = strokeW / 2f
                val borderStroke = Stroke(width = strokeW)
                val rimHighlightBrush = Brush.verticalGradient(
                    colorStops = arrayOf(
                        0.0f to Color.White.copy(alpha = if (ext.isDark) 0.32f else 0.60f),
                        0.35f to Color.Transparent,
                        1.0f to Color.Transparent
                    ),
                    startY = 0f,
                    endY = pillH
                )

                onDrawBehind {
                    val livePos = if (isScrubbing) liveDragFrac else continuousSectionPosProvider()
                    val pos = (livePos ?: animatedSectionPos.value).coerceIn(0f, (count - 1).coerceAtLeast(0).toFloat())
                    val lift = scrubLift.value.coerceIn(0f, 1f)
                    val leftIdx = kotlin.math.floor(pos).toInt().coerceIn(0, (count - 1).coerceAtLeast(0))
                    val rightIdx = (leftIdx + 1).coerceAtMost((count - 1).coerceAtLeast(0))
                    val frac = (pos - leftIdx).coerceIn(0f, 1f)
                    val isMerging = leftIdx != rightIdx && frac > 0.015f && frac < 0.985f

                    // 1. Draw crisp individual idle pills for all buttons (ZERO outer tube!)
                    for (i in 0 until count) {
                        val sx = i * (pillW + gapPx)
                        drawRoundRect(
                            color = idleBgColor,
                            topLeft = Offset(sx, 0f),
                            size = Size(pillW, pillH),
                            cornerRadius = corner
                        )
                        drawRoundRect(
                            color = idleBorderColor,
                            topLeft = Offset(sx + halfStroke, halfStroke),
                            size = Size((pillW - strokeW).coerceAtLeast(0f), (pillH - strokeW).coerceAtLeast(0f)),
                            cornerRadius = corner,
                            style = borderStroke
                        )
                    }

                    if (isMerging) {
                        // 2. True Apple Liquid Glass concave metaball merge directly between the 2 adjacent buttons
                        val bridge = kotlin.math.sin(frac * Math.PI.toFloat()).coerceIn(0f, 1f)
                        val lStart = leftIdx * (pillW + gapPx)
                        val lEnd = lStart + pillW
                        val rStart = rightIdx * (pillW + gapPx)
                        val rEnd = rStart + pillW
                        val waistInset = pillH * (0.36f - 0.28f * bridge)
                        val midGapX = (lEnd + rStart) * 0.5f
                        val lShoulderX = lEnd - pillR * 0.65f
                        val rShoulderX = rStart + pillR * 0.65f

                        liquidMergePath.rewind()
                        liquidMergePath.arcTo(
                            rect = Rect(lStart, 0f, lStart + pillH, pillH),
                            startAngleDegrees = 90f,
                            sweepAngleDegrees = 180f,
                            forceMoveTo = false
                        )
                        liquidMergePath.lineTo(lShoulderX, 0f)
                        liquidMergePath.cubicTo(
                            lEnd, 0f,
                            midGapX - gapPx * 0.35f, waistInset,
                            midGapX, waistInset
                        )
                        liquidMergePath.cubicTo(
                            midGapX + gapPx * 0.35f, waistInset,
                            rStart, 0f,
                            rShoulderX, 0f
                        )
                        liquidMergePath.arcTo(
                            rect = Rect(rEnd - pillH, 0f, rEnd, pillH),
                            startAngleDegrees = -90f,
                            sweepAngleDegrees = 180f,
                            forceMoveTo = false
                        )
                        liquidMergePath.lineTo(rShoulderX, pillH)
                        liquidMergePath.cubicTo(
                            rStart, pillH,
                            midGapX + gapPx * 0.35f, pillH - waistInset,
                            midGapX, pillH - waistInset
                        )
                        liquidMergePath.cubicTo(
                            midGapX - gapPx * 0.35f, pillH - waistInset,
                            lEnd, pillH,
                            lShoulderX, pillH
                        )
                        liquidMergePath.close()

                        drawPath(
                            path = liquidMergePath,
                            color = activeBgColor.copy(alpha = (0.32f + 0.34f * bridge).coerceIn(0f, 0.72f))
                        )
                        drawPath(
                            path = liquidMergePath,
                            color = activeBorderColor.copy(alpha = (0.28f + 0.62f * bridge).coerceIn(0f, 0.90f)),
                            style = borderStroke
                        )

                        // Flowing bright glass core pill gliding smoothly between the two merged buttons
                        val activeX = pos * (pillW + gapPx)
                        drawRoundRect(
                            color = activeBgColor,
                            topLeft = Offset(activeX, 0f),
                            size = Size(pillW, pillH),
                            cornerRadius = corner
                        )
                        drawRoundRect(
                            color = activeBorderColor.copy(alpha = 0.85f),
                            topLeft = Offset(activeX + halfStroke, halfStroke),
                            size = Size((pillW - strokeW).coerceAtLeast(0f), (pillH - strokeW).coerceAtLeast(0f)),
                            cornerRadius = corner,
                            style = borderStroke
                        )
                        drawRoundRect(
                            brush = rimHighlightBrush,
                            topLeft = Offset(activeX + halfStroke, halfStroke),
                            size = Size((pillW - strokeW).coerceAtLeast(0f), (pillH - strokeW).coerceAtLeast(0f)),
                            cornerRadius = corner,
                            alpha = 0.82f,
                            style = borderStroke
                        )
                    } else {
                        // 3. Settled crisp single Liquid Glass pill (with optical bloom when held/dragged)
                        val bloomH = pillH * 0.10f * lift
                        val bloomW = pillW * 0.05f * lift
                        val activeX = (pos * (pillW + gapPx) - bloomW * 0.5f)
                            .coerceIn(0f, (size.width - (pillW + bloomW)).coerceAtLeast(0f))
                        val activeY = -bloomH * 0.5f
                        val activeW = pillW + bloomW
                        val activeH = pillH + bloomH
                        val activeCorner = CornerRadius(activeH / 2f, activeH / 2f)
                        if (lift > 0.01f) {
                            val haloExpand = 3.5.dp.toPx() * lift
                            drawRoundRect(
                                color = ext.accentCyan.copy(alpha = (if (ext.isDark) 0.24f else 0.16f) * lift),
                                topLeft = Offset(activeX - haloExpand, activeY - haloExpand * 0.5f),
                                size = Size(activeW + haloExpand * 2f, activeH + haloExpand * 1.4f),
                                cornerRadius = CornerRadius(activeH / 2f + haloExpand)
                            )
                        }
                        drawRoundRect(
                            color = activeBgColor,
                            topLeft = Offset(activeX, activeY),
                            size = Size(activeW, activeH),
                            cornerRadius = activeCorner
                        )
                        drawRoundRect(
                            color = activeBorderColor.copy(alpha = (0.86f + 0.14f * lift).coerceAtMost(1f)),
                            topLeft = Offset(activeX + halfStroke, activeY + halfStroke),
                            size = Size((activeW - strokeW).coerceAtLeast(0f), (activeH - strokeW).coerceAtLeast(0f)),
                            cornerRadius = activeCorner,
                            style = borderStroke
                        )
                        drawRoundRect(
                            brush = rimHighlightBrush,
                            topLeft = Offset(activeX + halfStroke, activeY + halfStroke),
                            size = Size((activeW - strokeW).coerceAtLeast(0f), (activeH - strokeW).coerceAtLeast(0f)),
                            cornerRadius = activeCorner,
                            alpha = (0.72f + 0.28f * lift).coerceAtMost(1f),
                            style = borderStroke
                        )
                    }
                }
            }
            .then(if (enableTestTags) Modifier.testTag("quick_jump_anchor_bar") else Modifier),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        sections.forEachIndexed { idx, label ->
            val isSelected = if (isScrubbing) scrubHoveredIdx == idx else activeSection == idx
            val pillText = if (isSelected) {
                if (ext.isDark) Color.White else ext.accentCyan
            } else {
                ext.textSecondary
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = if (isLargeFont) 48.dp else 42.dp)
                    .clip(RoundedCornerShape(50))
                    .semantics {
                        role = androidx.compose.ui.semantics.Role.Tab
                        selected = activeSection == idx
                        contentDescription = label
                        onClick {
                            PremiumHaptics.magneticSnap(view)
                            latestOnSelectSection(idx)
                            true
                        }
                    }
                    .padding(horizontal = if (isLargeFont) 4.dp else 6.dp, vertical = 8.dp)
                    .then(if (enableTestTags) Modifier.testTag("quick_jump_pill_$idx") else Modifier),
                contentAlignment = Alignment.Center
            ) {
                AutoResizedText(
                    text = label,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 11.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                    ),
                    minFontSize = if (isLargeFont) 10.sp else 8.5.sp,
                    color = pillText,
                    maxLines = if (isLargeFont) 2 else 1,
                    softWrap = isLargeFont,
                    textAlign = TextAlign.Center,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
internal fun RotatingRefreshButton(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    buttonWidth: androidx.compose.ui.unit.Dp = 42.dp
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
            .width(buttonWidth)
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
