package fr.meteomeru.app.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.data.model.CurrentConditions
import fr.meteomeru.app.data.model.HourlyForecast
import fr.meteomeru.app.data.model.MeruWeatherReport
import fr.meteomeru.app.ui.util.PremiumHaptics
import fr.meteomeru.app.ui.util.findActivity
import fr.meteomeru.app.util.AppLanguage
import fr.meteomeru.app.util.AppNavigationBus
import fr.meteomeru.app.util.AppShortcutsHelper
import fr.meteomeru.app.util.DynamicWeatherIconManager
import fr.meteomeru.app.util.WeatherSoundscapeManager
import fr.meteomeru.app.util.WeatherUnits
import fr.meteomeru.app.util.runSuspendQuietly
import kotlinx.coroutines.delay

/**
 * Groups non-visual lifecycle and system synchronization side effects for [WeatherScreen]:
 * - Dynamic launcher icon auto-sync
 * - Hybrid audio soundscape weather context sync
 * - `reportFullyDrawn()` startup signal
 * - Pull-to-refresh confirmation haptic
 * - Dynamic launcher app shortcuts sync
 * - Deep-link navigation bus handler
 */
@Composable
internal fun WeatherScreenSystemSyncEffects(
    isFirstFrameSettled: Boolean,
    isIconAutoSync: Boolean,
    anchorReport: MeruWeatherReport?,
    settledCityId: String,
    isPagerScrolling: Boolean,
    isSoundEnabled: Boolean,
    activeTimeTravelSlot: HourlyForecast?,
    soundscapeSourceReport: MeruWeatherReport?,
    settledReport: MeruWeatherReport?,
    isCitiesInitialized: Boolean,
    hasAppliedInitialRestore: Boolean,
    cities: List<CityLocation>,
    cityReports: Map<String, MeruWeatherReport>,
    cityErrors: Map<String, String>,
    activeCityId: String,
    currentReport: MeruWeatherReport?,
    isRefreshing: Boolean,
    units: WeatherUnits,
    appLanguage: AppLanguage,
    settledPageIndex: Int,
    isProgrammaticScroll: Boolean,
    pagerCurrentPage: Int,
    activeIsNightLayout: Boolean,
    showAstroSpace: Boolean,
    onDismissOverlays: () -> Unit,
    onSelectCityAction: (Int) -> Unit,
    onScheduleSectionJump: (String, Int) -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    LaunchedEffect(isFirstFrameSettled, anchorReport?.current?.weatherCode, anchorReport?.current?.isDay, isIconAutoSync) {
        if (isFirstFrameSettled && isIconAutoSync) {
            anchorReport?.let {
                DynamicWeatherIconManager.updateIconForWeather(
                    context = context,
                    weatherCode = it.current.weatherCode,
                    isDay = it.current.isDay
                )
            }
        }
    }

    LaunchedEffect(
        isFirstFrameSettled,
        settledCityId,
        isPagerScrolling,
        isSoundEnabled,
        activeTimeTravelSlot?.timeFormatted,
        activeTimeTravelSlot?.precipitationAmount,
        activeTimeTravelSlot?.cloudCoverPercent,
        settledReport?.hourly?.firstOrNull()?.precipitationAmount,
        settledReport?.hourly?.firstOrNull()?.cloudCoverPercent,
        soundscapeSourceReport?.current?.weatherCode,
        soundscapeSourceReport?.current?.isDay,
        soundscapeSourceReport?.current?.temperature,
        soundscapeSourceReport?.current?.precipitation,
        soundscapeSourceReport?.current?.windSpeed,
        soundscapeSourceReport?.current?.windGusts,
        soundscapeSourceReport?.current?.humidity
    ) {
        if (!isFirstFrameSettled || isPagerScrolling) return@LaunchedEffect
        val current = soundscapeSourceReport?.current ?: return@LaunchedEffect
        val (precipMm, cloudCover) = resolveSoundscapeWeatherInputs(
            current = current,
            activeTimeTravelSlot = activeTimeTravelSlot,
            firstHourlySlot = settledReport?.hourly?.firstOrNull()
        )
        WeatherSoundscapeManager.updateWeatherContext(
            context = context,
            weatherCode = current.weatherCode,
            isDay = current.isDay,
            temperatureC = current.temperature,
            precipitationMm = precipMm,
            windSpeedKmh = current.windSpeed,
            windGustsKmh = current.windGusts,
            humidity = current.humidity,
            cloudCover = cloudCover
        )
    }

    var hasReportedFullyDrawn by remember { mutableStateOf(false) }
    LaunchedEffect(isCitiesInitialized, currentReport != null, cityErrors[activeCityId] != null) {
        if (!hasReportedFullyDrawn && isCitiesInitialized && (currentReport != null || cityErrors[activeCityId] != null)) {
            hasReportedFullyDrawn = true
            runSuspendQuietly { context.findActivity()?.reportFullyDrawn() }
        }
    }

    var wasRefreshing by remember { mutableStateOf(false) }
    LaunchedEffect(isRefreshing) {
        if (wasRefreshing && !isRefreshing && isFirstFrameSettled) {
            PremiumHaptics.confirm(view)
        }
        wasRefreshing = isRefreshing
    }

    val installedLauncherIcon by DynamicWeatherIconManager.installedLauncherIconFlow.collectAsStateWithLifecycle()
    LaunchedEffect(
        isFirstFrameSettled,
        cities,
        activeCityId,
        currentReport?.current?.temperature,
        units.temperature,
        appLanguage,
        installedLauncherIcon
    ) {
        if (!isFirstFrameSettled || cities.isEmpty()) return@LaunchedEffect
        delay(800)
        AppShortcutsHelper.syncShortcutsAsync(context, cities, cityReports, units)
    }

    val pendingNavRequest by AppNavigationBus.pendingRequest.collectAsStateWithLifecycle()
    LaunchedEffect(pendingNavRequest?.seq) {
        if (pendingNavRequest != null) {
            onDismissOverlays()
        }
    }

    val hasActiveCityError = cityErrors[activeCityId] != null
    LaunchedEffect(
        pendingNavRequest,
        isCitiesInitialized,
        hasAppliedInitialRestore,
        settledPageIndex,
        isProgrammaticScroll,
        pagerCurrentPage,
        currentReport != null,
        hasActiveCityError,
        activeIsNightLayout,
        showAstroSpace
    ) {
        val req = pendingNavRequest ?: return@LaunchedEffect
        if (!isCitiesInitialized || !hasAppliedInitialRestore) return@LaunchedEffect
        if (req.cityId != null) {
            val idx = cities.indexOfFirst { it.id == req.cityId }
            if (idx < 0) {
                AppNavigationBus.consume(req.seq)
                return@LaunchedEffect
            }
            if (idx != settledPageIndex && !isProgrammaticScroll) {
                onSelectCityAction(idx)
                if (req.sectionKey != null) return@LaunchedEffect
            }
            if (isProgrammaticScroll || settledPageIndex != idx || pagerCurrentPage != idx) {
                return@LaunchedEffect
            }
        }
        if (req.sectionKey != null) {
            if (currentReport == null) {
                if (hasActiveCityError) {
                    AppNavigationBus.consume(req.seq)
                }
                return@LaunchedEffect
            }
            val targetSec = when (req.sectionKey) {
                AppNavigationBus.SECTION_SYNTHESE -> 0
                AppNavigationBus.SECTION_RADAR -> 1
                AppNavigationBus.SECTION_ASTRO -> if (showAstroSpace) (if (activeIsNightLayout) 3 else 4) else null
                else -> null
            }
            if (targetSec != null) {
                onScheduleSectionJump(activeCityId, targetSec)
            }
        }
        AppNavigationBus.consume(req.seq)
    }
}

/**
 * Resolves `(precipitationMm, cloudCoverPercent)` fed into [WeatherSoundscapeManager.updateWeatherContext]:
 * - Time-travel mode uses the selected hourly slot directly.
 * - Live mode prioritizes observed `current.precipitation` (15-min × 4) over hourly forecast,
 *   falls back to hourly accumulation only for active precipitation WMO codes (>= 51),
 *   and suppresses stray rain under clear/dry weather codes (< 51).
 */
internal fun resolveSoundscapeWeatherInputs(
    current: CurrentConditions,
    activeTimeTravelSlot: HourlyForecast?,
    firstHourlySlot: HourlyForecast?
): Pair<Double, Int?> {
    if (activeTimeTravelSlot != null) {
        return activeTimeTravelSlot.precipitationAmount to activeTimeTravelSlot.cloudCoverPercent
    }
    val hourlyPrecip = firstHourlySlot?.precipitationAmount ?: 0.0
    val precipMm = when {
        current.precipitation > 0.0 -> maxOf(current.precipitation * 4.0, hourlyPrecip)
        current.weatherCode >= 51 -> hourlyPrecip
        else -> 0.0
    }
    return precipMm to firstHourlySlot?.cloudCoverPercent
}
