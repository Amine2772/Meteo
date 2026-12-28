package fr.meteomeru.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.data.model.HourlyForecast
import fr.meteomeru.app.data.model.MeruWeatherReport
import fr.meteomeru.app.data.model.WeatherSource
import fr.meteomeru.app.ui.components.AirQualityDetailDialog
import fr.meteomeru.app.ui.components.CityFavoritesDialog
import fr.meteomeru.app.ui.components.CityTabBar
import fr.meteomeru.app.ui.components.SettingsDialog
import fr.meteomeru.app.ui.components.WeatherScenePreviewPreset
import fr.meteomeru.app.ui.components.WeatherShareStudioDialog
import fr.meteomeru.app.ui.components.WelcomeOnboardingDialog
import fr.meteomeru.app.ui.theme.LocalExtendedColors
import fr.meteomeru.app.ui.util.CardWeatherSurfaceMode
import fr.meteomeru.app.ui.util.CardWeatherSurfaceState
import fr.meteomeru.app.ui.util.IosMotion
import fr.meteomeru.app.ui.util.LocalCardWeatherPhysicsPhaseState
import fr.meteomeru.app.ui.util.LocalCardWeatherSurfaceState
import fr.meteomeru.app.ui.util.LocalModalMorphOrigin
import fr.meteomeru.app.ui.util.PremiumHaptics
import fr.meteomeru.app.ui.util.WeatherFormatters
import fr.meteomeru.app.ui.util.bounceClick
import fr.meteomeru.app.util.AppLanguage
import fr.meteomeru.app.util.ShareCardTemplate
import fr.meteomeru.app.util.WeatherTerminologyMode
import fr.meteomeru.app.util.WeatherUnits
import fr.meteomeru.app.util.tr
import kotlinx.coroutines.delay

@Composable
internal fun CardWeatherPhysicsProvider(
    state: CardWeatherSurfaceState,
    isPaused: Boolean,
    content: @Composable () -> Unit
) {
    val cardPhysicsPhase = remember { mutableFloatStateOf(0f) }
    val shouldAnimateRain = state.mode == CardWeatherSurfaceMode.RAIN_SPLASH &&
        state.animationsAllowed &&
        !isPaused
    LaunchedEffect(shouldAnimateRain) {
        if (!shouldAnimateRain) return@LaunchedEffect
        val isRobolectric = android.os.Build.FINGERPRINT.equals("robolectric", ignoreCase = true)
        var lastFrameNanos = 0L
        while (true) {
            // Yield to Compose/Espresso test clocks (matching WeatherAtmosphere3DView)
            // and allow LTPO displays to drop refresh rate for subtle top-edge rain micro-splashes.
            if (isRobolectric) {
                delay(16L)
            } else {
                delay(32L)
            }
            withFrameNanos { nowNanos ->
                if (lastFrameNanos != 0L) {
                    val dtSec = ((nowNanos - lastFrameNanos) * 1e-9f).coerceIn(0f, 0.05f)
                    cardPhysicsPhase.floatValue = (cardPhysicsPhase.floatValue + dtSec) % 1000f
                }
                lastFrameNanos = nowNanos
            }
        }
    }
    CompositionLocalProvider(
        LocalCardWeatherSurfaceState provides state,
        LocalCardWeatherPhysicsPhaseState provides cardPhysicsPhase,
        content = content
    )
}

@Composable
internal fun BackToTopFab(
    isVisibleProvider: () -> Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalExtendedColors.current
    val fabHaptic = LocalHapticFeedback.current
    AnimatedVisibility(
        visible = isVisibleProvider(),
        enter = fadeIn(animationSpec = tween(180)) +
            scaleIn(
                initialScale = 0.78f,
                animationSpec = IosMotion.LiquidMorphSpring
            ) +
            slideInVertically(animationSpec = IosMotion.SlideOffsetSpring) { it / 2 },
        exit = fadeOut(animationSpec = tween(130)) +
            scaleOut(
                targetScale = 0.78f,
                animationSpec = tween(130)
            ) +
            slideOutVertically { it / 2 },
        modifier = modifier
    ) {
        Surface(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .bounceClick(pressedScale = 0.94f) {
                    fabHaptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                }
                .testTag("scroll_to_top_fab"),
            shape = CircleShape,
            color = ext.dialogBackground.copy(alpha = 0.94f),
            border = BorderStroke(1.2.dp, ext.accentCyan.copy(alpha = 0.55f))
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowUp,
                    contentDescription = tr("Remonter en haut de la page", "Back to top"),
                    tint = ext.accentCyan,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }
}

@Composable
internal fun ScenePreviewResetPill(
    visible: Boolean,
    preset: WeatherScenePreviewPreset,
    onReset: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalExtendedColors.current
    val view = LocalView.current
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(animationSpec = tween(180)) +
            scaleIn(initialScale = 0.88f, animationSpec = IosMotion.LiquidMorphSpring) +
            slideInVertically(animationSpec = IosMotion.SlideOffsetSpring) { it / 2 },
        exit = fadeOut(animationSpec = tween(140)) +
            scaleOut(targetScale = 0.90f, animationSpec = tween(140)) +
            slideOutVertically { it / 2 },
        modifier = modifier
    ) {
        val presetLabel = preset.localizedLabel()
        val previewPillLabel = tr(
            "🎬 Aperçu 3D : $presetLabel • ↺ Météo réelle",
            "🎬 3D Preview: $presetLabel • ↺ Live weather"
        )
        Surface(
            modifier = Modifier
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(50))
                .clickable {
                    PremiumHaptics.snap(view)
                    onReset()
                }
                .testTag("weather_preview_reset_pill"),
            shape = RoundedCornerShape(50),
            color = if (ext.isDark) Color(0xEC0E2942) else Color(0xF5E0F2FE),
            border = BorderStroke(1.2.dp, ext.accentCyan.copy(alpha = 0.85f)),
            tonalElevation = 8.dp
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = previewPillLabel,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    ),
                    color = ext.accentCyan,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
internal fun TimeTravelResetPill(
    visible: Boolean,
    slot: HourlyForecast?,
    onReset: () -> Unit,
    modifier: Modifier = Modifier,
    customLabel: String? = null
) {
    val ext = LocalExtendedColors.current
    val view = LocalView.current
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(animationSpec = tween(180)) +
            scaleIn(initialScale = 0.88f, animationSpec = IosMotion.LiquidMorphSpring) +
            slideInVertically(animationSpec = IosMotion.SlideOffsetSpring) { it / 2 },
        exit = fadeOut(animationSpec = tween(140)) +
            scaleOut(targetScale = 0.90f, animationSpec = tween(140)) +
            slideOutVertically { it / 2 },
        modifier = modifier
    ) {
        val isLargeFont = LocalDensity.current.fontScale >= 1.3f
        val slotLabel = customLabel?.takeIf { it.isNotBlank() }
            ?: slot?.hourLabel?.let { WeatherFormatters.formatLocalizedHour(it) }.orEmpty()
        val pillLabel = if (isLargeFont) {
            "⏱ $slotLabel  •  ↺ ${tr("Maintenant", "Now")}"
        } else {
            "⏱ ${tr("Voyage", "Preview")} $slotLabel  •  ↺ ${tr("Revenir à maintenant", "Back to now")}"
        }
        Surface(
            modifier = Modifier
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(50))
                .clickable {
                    PremiumHaptics.snap(view)
                    onReset()
                }
                .testTag("time_travel_reset_pill"),
            shape = RoundedCornerShape(50),
            color = if (ext.isDark) Color(0xEC0E2942) else Color(0xF5E0F2FE),
            border = BorderStroke(1.2.dp, ext.accentCyan.copy(alpha = 0.85f)),
            tonalElevation = 8.dp
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = pillLabel,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    ),
                    color = ext.accentCyan,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
internal fun EasterEggToastBanner(
    message: String?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalExtendedColors.current
    AnimatedVisibility(
        visible = message != null,
        enter = fadeIn(animationSpec = tween(180)) +
            scaleIn(initialScale = 0.88f, animationSpec = IosMotion.LiquidMorphSpring) +
            slideInVertically(animationSpec = IosMotion.SlideOffsetSpring) { -it / 2 },
        exit = fadeOut(animationSpec = tween(130)) +
            scaleOut(targetScale = 0.90f, animationSpec = tween(130)) +
            slideOutVertically { -it / 2 },
        modifier = modifier
    ) {
        Surface(
            modifier = Modifier
                .padding(horizontal = 20.dp)
                .clip(RoundedCornerShape(16.dp))
                .semantics { liveRegion = LiveRegionMode.Polite }
                .clickable(onClick = onDismiss),
            shape = RoundedCornerShape(16.dp),
            color = ext.dialogBackground,
            border = BorderStroke(1.2.dp, ext.accentCyan)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = message ?: "",
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                    color = ext.textPrimary
                )
            }
        }
    }
}

@Composable
internal fun FloatingCityTabBarOverlay(
    showCityTabBar: Boolean,
    cities: List<CityLocation>,
    visualTabIndex: Int,
    onSelectCity: (Int) -> Unit,
    onOpenCityManager: () -> Unit,
    cityReports: Map<String, MeruWeatherReport>,
    livePageOffsetProvider: () -> Float,
    horizontalSafeInsets: WindowInsets,
    horizontalContentPadding: Dp,
    onMeasuredHeightPx: (Int) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val cityBarProgressState = animateFloatAsState(
        targetValue = if (showCityTabBar) 1f else 0f,
        animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
        label = "cityTabBarSlide"
    )
    val isCityBarVisible by remember(showCityTabBar) {
        derivedStateOf { showCityTabBar || cityBarProgressState.value > 0.01f }
    }
    if (isCityBarVisible) {
        CityTabBar(
            cities = cities,
            selectedCityIndex = visualTabIndex,
            onSelectCity = onSelectCity,
            onOpenCityManager = onOpenCityManager,
            cityReports = cityReports,
            isCompact = false,
            enableTestTags = true,
            livePageOffsetProvider = livePageOffsetProvider,
            modifier = modifier
                .onSizeChanged { onMeasuredHeightPx(it.height) }
                .windowInsetsPadding(horizontalSafeInsets)
                .padding(
                    start = horizontalContentPadding,
                    end = horizontalContentPadding,
                    top = 8.dp,
                    bottom = 4.dp
                )
                .graphicsLayer {
                    val progress = cityBarProgressState.value
                    translationY = -size.height * (1f - progress)
                    alpha = progress
                }
        )
    }
}

@Composable
internal fun WeatherScreenDialogs(
    showAirQualityDetails: Boolean,
    currentReport: MeruWeatherReport?,
    activeCity: CityLocation,
    aqiMorphOrigin: TransformOrigin,
    onDismissAirQuality: () -> Unit,
    showShareStudioDialog: Boolean = false,
    shareStudioMorphOrigin: TransformOrigin = TransformOrigin.Center,
    onDismissShareStudio: () -> Unit = {},
    onShareWithTemplate: (ShareCardTemplate) -> Unit = {},
    showSettingsDialog: Boolean,
    settingsMorphOrigin: TransformOrigin,
    onDismissSettings: () -> Unit,
    onClearCache: () -> Unit,
    effects3DEnabled: Boolean,
    onToggleEffects3D: (Boolean) -> Unit,
    displayReport: MeruWeatherReport?,
    selectedSource: WeatherSource,
    cities: List<CityLocation>,
    onWidgetCitySelected: (String?) -> Unit,
    onReplayOnboarding: () -> Unit,
    showCityFavoritesDialog: Boolean,
    cityManagerMorphOrigin: TransformOrigin,
    visualTabIndex: Int,
    cityReports: Map<String, MeruWeatherReport>,
    isRefreshingAllCities: Boolean,
    onRefreshAllCities: () -> Unit,
    onSelectCity: (Int) -> Unit,
    onAddCity: (CityLocation) -> Unit,
    onRemoveCity: (String) -> Unit,
    onMoveCity: (Int, Int) -> Unit,
    onDismissCityFavorites: () -> Unit,
    showOnboarding: Boolean,
    forceShowOnboarding: Boolean,
    appLanguage: AppLanguage,
    units: WeatherUnits,
    terminologyMode: WeatherTerminologyMode,
    isGpsPermissionGranted: Boolean,
    onLanguageChange: (AppLanguage) -> Unit,
    onTerminologyModeChange: (WeatherTerminologyMode) -> Unit,
    onUnitsPresetChange: (fr.meteomeru.app.util.TemperatureUnit, fr.meteomeru.app.util.WindSpeedUnit) -> Unit,
    onRequestGpsPermission: () -> Unit,
    onCompleteOnboarding: (List<CityLocation>, Boolean) -> Unit,
    onSkipOnboarding: () -> Unit
) {
    LaunchedEffect(showAirQualityDetails, currentReport) {
        if (showAirQualityDetails && currentReport == null) {
            onDismissAirQuality()
        }
    }

    LaunchedEffect(showShareStudioDialog, currentReport) {
        if (showShareStudioDialog && currentReport == null) {
            onDismissShareStudio()
        }
    }

    if (showAirQualityDetails && currentReport != null) {
        AirQualityDetailDialog(
            airQuality = currentReport.airQuality,
            cityName = activeCity.localizedDisplayName(),
            onDismiss = onDismissAirQuality,
            morphOrigin = aqiMorphOrigin
        )
    }

    if (showShareStudioDialog && currentReport != null) {
        WeatherShareStudioDialog(
            city = activeCity,
            report = currentReport,
            units = units,
            onDismiss = onDismissShareStudio,
            onShare = onShareWithTemplate,
            terminologyMode = terminologyMode,
            morphOrigin = shareStudioMorphOrigin
        )
    }

    if (showSettingsDialog) {
        CompositionLocalProvider(LocalModalMorphOrigin provides settingsMorphOrigin) {
            SettingsDialog(
                onDismiss = onDismissSettings,
                onClearCache = onClearCache,
                effects3DEnabled = effects3DEnabled,
                onToggleEffects3D = onToggleEffects3D,
                currentWeatherCode = displayReport?.current?.weatherCode ?: 1,
                currentIsDay = displayReport?.current?.isDay ?: true,
                activeCity = activeCity,
                selectedSource = selectedSource,
                cities = cities,
                onWidgetCitySelected = onWidgetCitySelected,
                onReplayOnboarding = onReplayOnboarding
            )
        }
    }

    if (showCityFavoritesDialog) {
        CompositionLocalProvider(LocalModalMorphOrigin provides cityManagerMorphOrigin) {
            CityFavoritesDialog(
                cities = cities,
                selectedCityIndex = visualTabIndex,
                cityReports = cityReports,
                isRefreshingAll = isRefreshingAllCities,
                onRefreshAllCities = onRefreshAllCities,
                onSelectCity = onSelectCity,
                onAddCity = onAddCity,
                onRemoveCity = onRemoveCity,
                onMoveCity = onMoveCity,
                onDismiss = onDismissCityFavorites
            )
        }
    }

    if (showOnboarding) {
        WelcomeOnboardingDialog(
            initialLanguage = appLanguage,
            initialUnits = units,
            initialTerminologyMode = terminologyMode,
            isGpsPermissionGranted = isGpsPermissionGranted,
            initialCities = if (forceShowOnboarding) cities.filter { !it.isGps } else emptyList(),
            onLanguageChange = onLanguageChange,
            onTerminologyModeChange = onTerminologyModeChange,
            onUnitsPresetChange = onUnitsPresetChange,
            onRequestGpsPermission = onRequestGpsPermission,
            onComplete = onCompleteOnboarding,
            onSkip = onSkipOnboarding
        )
    }
}
