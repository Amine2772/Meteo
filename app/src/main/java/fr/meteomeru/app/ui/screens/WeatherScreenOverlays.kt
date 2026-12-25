package fr.meteomeru.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.data.model.MeruWeatherReport
import fr.meteomeru.app.data.model.WeatherSource
import fr.meteomeru.app.ui.components.AirQualityDetailDialog
import fr.meteomeru.app.ui.components.CityFavoritesDialog
import fr.meteomeru.app.ui.components.SettingsDialog
import fr.meteomeru.app.ui.components.WelcomeOnboardingDialog
import fr.meteomeru.app.ui.theme.LocalExtendedColors
import fr.meteomeru.app.ui.util.CardWeatherSurfaceMode
import fr.meteomeru.app.ui.util.CardWeatherSurfaceState
import fr.meteomeru.app.ui.util.IosMotion
import fr.meteomeru.app.ui.util.LocalCardWeatherPhysicsPhaseState
import fr.meteomeru.app.ui.util.LocalCardWeatherSurfaceState
import fr.meteomeru.app.ui.util.LocalModalMorphOrigin
import fr.meteomeru.app.ui.util.bounceClick
import fr.meteomeru.app.util.AppLanguage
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
internal fun WeatherScreenDialogs(
    showAirQualityDetails: Boolean,
    currentReport: MeruWeatherReport?,
    activeCity: CityLocation,
    aqiMorphOrigin: TransformOrigin,
    onDismissAirQuality: () -> Unit,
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

    if (showAirQualityDetails && currentReport != null) {
        AirQualityDetailDialog(
            airQuality = currentReport.airQuality,
            cityName = activeCity.localizedDisplayName(),
            onDismiss = onDismissAirQuality,
            morphOrigin = aqiMorphOrigin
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
