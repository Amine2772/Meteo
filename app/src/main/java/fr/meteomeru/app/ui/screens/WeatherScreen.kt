package fr.meteomeru.app.ui.screens

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PagerSnapDistance
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.data.model.MeruWeatherReport
import fr.meteomeru.app.data.model.WeatherSource
import fr.meteomeru.app.ui.components.AirQualityDetailDialog
import fr.meteomeru.app.ui.components.CityFavoritesDialog
import fr.meteomeru.app.ui.components.CityTabBar
import fr.meteomeru.app.ui.components.GpsPermissionCard
import fr.meteomeru.app.ui.components.RainNextHourAnalyzer
import fr.meteomeru.app.ui.components.SettingsDialog
import fr.meteomeru.app.ui.components.WelcomeOnboardingDialog
import fr.meteomeru.app.ui.theme.LocalExtendedColors
import fr.meteomeru.app.ui.theme.LocalWeatherUnits
import fr.meteomeru.app.ui.util.CardWeatherPhysicsResolver
import fr.meteomeru.app.ui.util.CardWeatherSurfaceMode
import fr.meteomeru.app.ui.util.CardWeatherSurfaceState
import fr.meteomeru.app.ui.util.IosMotion
import fr.meteomeru.app.ui.util.LocalCardWeatherPhysicsPhaseState
import fr.meteomeru.app.ui.util.LocalCardWeatherSurfaceState
import fr.meteomeru.app.ui.util.LocalModalMorphOrigin
import fr.meteomeru.app.ui.util.PremiumHaptics
import fr.meteomeru.app.ui.util.SpatialMorphMath
import fr.meteomeru.app.ui.util.bounceClick
import fr.meteomeru.app.ui.util.dynamicSkyBackdropBlur
import fr.meteomeru.app.ui.util.rememberAreAnimationsAllowed
import fr.meteomeru.app.util.AppLanguage
import fr.meteomeru.app.util.AppNavigationBus
import fr.meteomeru.app.util.AppShortcutsHelper
import fr.meteomeru.app.util.AppStrings
import fr.meteomeru.app.util.DynamicWeatherIconManager
import fr.meteomeru.app.util.LocationServiceHelper
import fr.meteomeru.app.util.WeatherPreferencesManager
import fr.meteomeru.app.util.WeatherShareHelper
import fr.meteomeru.app.util.WeatherSoundscapeManager
import fr.meteomeru.app.util.isEnglish
import fr.meteomeru.app.util.tr
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun WeatherScreen(
    viewModel: WeatherViewModel = viewModel(),
    modifier: Modifier = Modifier
) {
    val selectedSource by viewModel.selectedSource.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val effects3DEnabled by viewModel.effects3DEnabled.collectAsStateWithLifecycle()

    val cities by viewModel.cities.collectAsStateWithLifecycle()
    val selectedCityIndex by viewModel.selectedCityIndex.collectAsStateWithLifecycle()
    val cityReports by viewModel.cityReports.collectAsStateWithLifecycle()
    val cityErrors by viewModel.cityErrors.collectAsStateWithLifecycle()
    val cityNetworkFallbackIds by viewModel.cityNetworkFallbackIds.collectAsStateWithLifecycle()
    val isGpsPermissionGranted by viewModel.isGpsPermissionGranted.collectAsStateWithLifecycle()
    val isCitiesInitialized by viewModel.isCitiesInitialized.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val modelComparisons by viewModel.modelComparisons.collectAsStateWithLifecycle()
    val isLoadingComparison by viewModel.isLoadingComparison.collectAsStateWithLifecycle()
    val isRefreshingAllCities by viewModel.isRefreshingAllCities.collectAsStateWithLifecycle()
    val dashboardModules by WeatherPreferencesManager.dashboardModulesFlow.collectAsStateWithLifecycle()
    val appLanguage by WeatherPreferencesManager.languageFlow.collectAsStateWithLifecycle()
    val hasCompletedOnboarding by WeatherPreferencesManager.hasCompletedOnboardingFlow.collectAsStateWithLifecycle()
    val isPrefsInitialized by WeatherPreferencesManager.isInitializedFlow.collectAsStateWithLifecycle()

    val ext = LocalExtendedColors.current
    val units = LocalWeatherUnits.current
    val context = LocalContext.current
    val view = LocalView.current
    val coroutineScope = rememberCoroutineScope()

    var showAirQualityDetails by rememberSaveable { mutableStateOf(false) }
    var showSettingsDialog by rememberSaveable { mutableStateOf(false) }
    var showCityFavoritesDialog by rememberSaveable { mutableStateOf(false) }
    var forceShowOnboarding by rememberSaveable { mutableStateOf(false) }
    val showOnboarding = (isPrefsInitialized && !hasCompletedOnboarding) || forceShowOnboarding
    var easterEggToast by remember { mutableStateOf<String?>(null) }
    var topIconTapCount by remember { mutableIntStateOf(0) }

    val isEnNow = isEnglish()
    LaunchedEffect(isEnNow, isPrefsInitialized) {
        if (!isPrefsInitialized) return@LaunchedEffect
        viewModel.syncResolvedLanguageIfChanged(context, isEnNow)
    }

    // Defer non-critical visual/audio work until after Hero Card commits frame 0
    var isFirstFrameSettled by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        delay(350)
        isFirstFrameSettled = true
    }

    LaunchedEffect(easterEggToast) {
        if (easterEggToast != null) {
            delay(3500)
            easterEggToast = null
        }
    }

    var hasCompletedInitialPermissionCheck by remember { mutableStateOf(false) }
    var isGpsPermanentlyDenied by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.initCities(context)
        val hasPermission = withContext(Dispatchers.Default) {
            LocationServiceHelper.hasLocationPermission(context)
        }
        viewModel.setGpsPermissionGranted(hasPermission)
        if (hasPermission) {
            isGpsPermanentlyDenied = false
            viewModel.fetchInitialGpsIfNeeded(context)
        }
        hasCompletedInitialPermissionCheck = true
    }

    val currentGpsPermissionGranted by rememberUpdatedState(isGpsPermissionGranted)

    // Re-check location permission on resume (e.g. granted/revoked in Android System Settings or expired one-time grant)
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (!hasCompletedInitialPermissionCheck) return@LifecycleEventEffect
        coroutineScope.launch {
            val granted = withContext(Dispatchers.Default) {
                LocationServiceHelper.hasLocationPermission(context)
            }
            val wasGranted = currentGpsPermissionGranted
            viewModel.setGpsPermissionGranted(granted)
            if (granted) {
                isGpsPermanentlyDenied = false
                if (!wasGranted) {
                    val loc = LocationServiceHelper.getCurrentLocation(context)
                    if (loc != null) {
                        viewModel.updateGpsLocation(loc)
                    }
                }
            }
        }
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val granted = permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            permissions[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        viewModel.setGpsPermissionGranted(granted)
        if (granted) {
            isGpsPermanentlyDenied = false
            coroutineScope.launch {
                val loc = LocationServiceHelper.getCurrentLocation(context)
                if (loc != null) {
                    viewModel.updateGpsLocation(loc)
                }
            }
        } else {
            val act = context as? android.app.Activity
            val permanentlyDenied = act != null &&
                !androidx.core.app.ActivityCompat.shouldShowRequestPermissionRationale(act, Manifest.permission.ACCESS_FINE_LOCATION) &&
                !androidx.core.app.ActivityCompat.shouldShowRequestPermissionRationale(act, Manifest.permission.ACCESS_COARSE_LOCATION)
            isGpsPermanentlyDenied = permanentlyDenied
        }
    }

    val pagerState = rememberPagerState(
        initialPage = selectedCityIndex.coerceIn(0, (cities.size - 1).coerceAtLeast(0))
    ) { cities.size }

    val scrollCoordinator = remember { CityPagerScrollCoordinator() }
    var targetCityIndex by remember { mutableIntStateOf(selectedCityIndex) }
    var isProgrammaticScroll by remember { mutableStateOf(false) }
    var activeScrollJob by remember { mutableStateOf<Job?>(null) }
    var activeGpsRefreshJob by remember { mutableStateOf<Job?>(null) }
    var hasAppliedInitialRestore by remember { mutableStateOf(false) }
    var lastSyncedCityId by remember { mutableStateOf<String?>(cities.getOrNull(selectedCityIndex)?.id) }
    var lastSyncedIndex by remember { mutableIntStateOf(selectedCityIndex) }
    val currentCities by rememberUpdatedState(cities)
    val currentSelectedIndex by rememberUpdatedState(selectedCityIndex)
    val currentCitiesInitialized by rememberUpdatedState(isCitiesInitialized)

    var activePageSectionIndex by remember { mutableIntStateOf(0) }
    var activePageHeroVisible by remember { mutableStateOf(true) }
    val activePageSectionPosReader = remember { mutableStateOf<(() -> Float?)?>(null) }
    var isNestedGestureActive by remember { mutableStateOf(false) }
    // Plain non-state refs so switching cities never triggers extra root WeatherScreen recompositions!
    val activePageSelectSectionRef = remember { arrayOf<(Int) -> Unit>({}) }
    val activePageScrollToTopRef = remember { arrayOf<() -> Unit>({}) }

    val onSelectCityAction: (Int) -> Unit = remember(pagerState, coroutineScope, scrollCoordinator) {
        { targetIndex ->
            isNestedGestureActive = false
            val list = currentCities
            if (targetIndex in list.indices) {
                val requestId = scrollCoordinator.beginRequest(targetIndex)
                activeScrollJob?.cancel()
                targetCityIndex = targetIndex
                isProgrammaticScroll = true
                activeScrollJob = coroutineScope.launch {
                    var completedNormally = false
                    try {
                        val pageDistance = abs(targetIndex - pagerState.currentPage)
                        if (pagerState.isScrollInProgress || pageDistance > 1) {
                            // Direct jump avoids composing/disposing intermediate 18-card pages or contending on PagerState MutatorMutex
                            pagerState.scrollToPage(targetIndex)
                        } else if (pageDistance == 1 || pagerState.currentPageOffsetFraction != 0f) {
                            pagerState.animateScrollToPage(
                                page = targetIndex,
                                animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing)
                            )
                        }
                        completedNormally = true
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (_: Exception) {
                        if (scrollCoordinator.isCurrent(requestId)) {
                            try {
                                pagerState.scrollToPage(targetIndex)
                                completedNormally = true
                            } catch (ce: CancellationException) {
                                throw ce
                            } catch (_: Exception) {}
                        }
                    } finally {
                        if (scrollCoordinator.completeIfCurrent(requestId)) {
                            isProgrammaticScroll = false
                            activeScrollJob = null
                            if (!completedNormally) {
                                targetCityIndex = pagerState.settledPage
                            } else {
                                val latestList = currentCities
                                if (targetIndex in latestList.indices) {
                                    lastSyncedCityId = latestList[targetIndex].id
                                    lastSyncedIndex = targetIndex
                                    viewModel.selectCityIndex(targetIndex, context)
                                    val active = latestList.getOrNull(targetIndex)
                                    if (active?.isGps == true && currentGpsPermissionGranted) {
                                        activeGpsRefreshJob?.cancel()
                                        activeGpsRefreshJob = coroutineScope.launch {
                                            val loc = LocationServiceHelper.getCurrentLocation(context)
                                            if (loc != null) {
                                                viewModel.updateGpsLocation(loc)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }
            .distinctUntilChanged()
            .collect { settledPage ->
                val list = currentCities
                if (currentCitiesInitialized &&
                    hasAppliedInitialRestore &&
                    !scrollCoordinator.isProgrammaticScroll &&
                    !isProgrammaticScroll &&
                    activeScrollJob?.isActive != true &&
                    settledPage in list.indices &&
                    settledPage != currentSelectedIndex
                ) {
                    targetCityIndex = settledPage
                    lastSyncedCityId = list[settledPage].id
                    lastSyncedIndex = settledPage
                    viewModel.selectCityIndex(settledPage, context)
                    val active = list.getOrNull(settledPage)
                    if (active?.isGps == true && currentGpsPermissionGranted) {
                        activeGpsRefreshJob?.cancel()
                        activeGpsRefreshJob = coroutineScope.launch {
                            val loc = LocationServiceHelper.getCurrentLocation(context)
                            if (loc != null) {
                                viewModel.updateGpsLocation(loc)
                            }
                        }
                    }
                }
            }
    }

    LaunchedEffect(selectedCityIndex, cities.size, cities.getOrNull(selectedCityIndex)?.id, isCitiesInitialized) {
        if (selectedCityIndex !in cities.indices) return@LaunchedEffect
        val targetId = cities.getOrNull(selectedCityIndex)?.id
        val isColdInitialSnap = isCitiesInitialized && !hasAppliedInitialRestore
        val isSameCityIndexShift = targetId != null && targetId == lastSyncedCityId && selectedCityIndex != lastSyncedIndex
        val isExternalCityChange = targetId != null && targetId != lastSyncedCityId
        if (!isColdInitialSnap && !isSameCityIndexShift && !isExternalCityChange) {
            return@LaunchedEffect
        }
        if (pagerState.isScrollInProgress) {
            snapshotFlow { pagerState.isScrollInProgress }.first { !it }
        }
        if (selectedCityIndex in cities.indices &&
            !scrollCoordinator.isProgrammaticScroll &&
            !isProgrammaticScroll &&
            activeScrollJob?.isActive != true &&
            !pagerState.isScrollInProgress
        ) {
            if (isCitiesInitialized) {
                hasAppliedInitialRestore = true
            }
            targetCityIndex = selectedCityIndex
            lastSyncedCityId = targetId
            lastSyncedIndex = selectedCityIndex
            if (pagerState.currentPage != selectedCityIndex || pagerState.settledPage != selectedCityIndex) {
                val requestId = scrollCoordinator.beginRequest(selectedCityIndex)
                isProgrammaticScroll = true
                activeScrollJob = coroutineScope.launch {
                    try {
                        val pageDistance = abs(selectedCityIndex - pagerState.currentPage)
                        if (isColdInitialSnap || isSameCityIndexShift || pagerState.isScrollInProgress || pageDistance > 1) {
                            pagerState.scrollToPage(selectedCityIndex)
                        } else {
                            pagerState.animateScrollToPage(
                                page = selectedCityIndex,
                                animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing)
                            )
                        }
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (_: Exception) {
                        if (scrollCoordinator.isCurrent(requestId)) {
                            try { pagerState.scrollToPage(selectedCityIndex) } catch (ce: CancellationException) { throw ce } catch (_: Exception) {}
                        }
                    } finally {
                        if (scrollCoordinator.completeIfCurrent(requestId)) {
                            isProgrammaticScroll = false
                            activeScrollJob = null
                        }
                    }
                }
            }
        } else if (isCitiesInitialized && !hasAppliedInitialRestore) {
            hasAppliedInitialRestore = true
        }
    }

    // Zero nested/chained derivedStateOf: avoids Compose Snapshot DerivedSnapshotState re-entrancy cascades
    var isPagerScrolling by remember { mutableStateOf(false) }
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.isScrollInProgress }
            .distinctUntilChanged()
            .collect { scrolling ->
                isPagerScrolling = scrolling
            }
    }

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.currentPage to pagerState.settledPage }
            .distinctUntilChanged()
            .collect {
                isNestedGestureActive = false
            }
    }

    val settledPageIndex = pagerState.settledPage.coerceIn(0, (cities.size - 1).coerceAtLeast(0))
    val visualTabIndex = if (isProgrammaticScroll) {
        targetCityIndex.coerceIn(0, (cities.size - 1).coerceAtLeast(0))
    } else {
        settledPageIndex
    }
    val activeCity = cities.getOrNull(visualTabIndex) ?: CityLocation.MERU
    val currentReport = cityReports[activeCity.id]

    // Plain non-state ref prevents backwards state writes during composition on city switch
    val lastValidReportRef = remember { arrayOfNulls<MeruWeatherReport>(1) }
    val backgroundReport = currentReport?.also { lastValidReportRef[0] = it } ?: lastValidReportRef[0]
    val displayReport = currentReport

    val anchorReport = remember(cityReports, cities, backgroundReport) {
        val anchorCity = cities.firstOrNull { it.isDefault } ?: cities.firstOrNull()
        anchorCity?.let { cityReports[it.id] } ?: backgroundReport
    }
    val isIconAutoSync by DynamicWeatherIconManager.isAutoSyncFlow.collectAsStateWithLifecycle()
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

    val isSoundEnabled by WeatherSoundscapeManager.isSoundEnabledFlow.collectAsStateWithLifecycle()
    val activeSoundAmbiance by WeatherSoundscapeManager.activeAmbianceFlow.collectAsStateWithLifecycle()
    val soundVolume by WeatherSoundscapeManager.volumeFlow.collectAsStateWithLifecycle()

    val activeIsNightLayout = currentReport?.current?.isDay == false
    val settledCity = cities.getOrNull(settledPageIndex) ?: CityLocation.MERU
    val settledReport = cityReports[settledCity.id]
    // Drive full-screen 3D atmosphere strictly from settledReport so rapid multi-city flicks
    // never rebuild sky shaders/gradients mid-swipe.
    val settledBackgroundReport = settledReport?.also { lastValidReportRef[0] = it } ?: backgroundReport

    // Live "Voyage dans le Temps" preview index (auto-resets to null/live on city change)
    var timeTravelHourIndex by rememberSaveable(settledCity.id) { mutableStateOf<Int?>(null) }

    // Predictive Back navigation (compatible enableOnBackInvokedCallback="true"):
    // (1) Close Time-Travel preview, (2) Return to Synthèse tab, (3) Let Android handle back.
    val hasActiveOverlay = showSettingsDialog ||
        showCityFavoritesDialog ||
        showAirQualityDetails ||
        showOnboarding
    BackHandler(enabled = !hasActiveOverlay && (timeTravelHourIndex != null || activePageSectionIndex != 0)) {
        if (timeTravelHourIndex != null) {
            timeTravelHourIndex = null
        } else if (activePageSectionIndex != 0) {
            activePageSelectSectionRef[0](0)
        }
    }
    val activeTimeTravelSlot = remember(settledBackgroundReport, timeTravelHourIndex) {
        val idx = timeTravelHourIndex ?: return@remember null
        settledBackgroundReport?.hourly?.getOrNull(idx)
    }
    val effectiveBackgroundReport = remember(settledBackgroundReport, activeTimeTravelSlot) {
        val base = settledBackgroundReport ?: return@remember null
        val slot = activeTimeTravelSlot ?: return@remember base
        base.copy(
            current = fr.meteomeru.app.ui.components.TimeTravelWeatherHelper.projectConditions(base.current, slot)
        )
    }

    // Sync weather soundscape strictly AFTER pager has settled (never mid-swipe, never on vertical scroll).
    // When Time-Travel preview is active and sound is enabled, gently preview the scrubbed hour's DSP ambiance.
    val soundscapeSourceReport = if (isSoundEnabled && activeTimeTravelSlot != null) {
        effectiveBackgroundReport ?: settledReport
    } else {
        settledReport
    }
    LaunchedEffect(
        isFirstFrameSettled,
        settledCity.id,
        isPagerScrolling,
        isSoundEnabled,
        activeTimeTravelSlot?.timeFormatted,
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
        val precipMm = activeTimeTravelSlot?.precipitationAmount
            ?: settledReport?.hourly?.firstOrNull()?.precipitationAmount
            ?: (current.precipitation * 4.0)
        WeatherSoundscapeManager.updateWeatherContext(
            context = context,
            weatherCode = current.weatherCode,
            isDay = current.isDay,
            temperatureC = current.temperature,
            precipitationMm = precipMm,
            windSpeedKmh = current.windSpeed,
            windGustsKmh = current.windGusts,
            humidity = current.humidity,
            cloudCover = activeTimeTravelSlot?.cloudCoverPercent
        )
    }

    var hasReportedFullyDrawn by remember { mutableStateOf(false) }
    LaunchedEffect(isCitiesInitialized, currentReport != null, cityErrors[activeCity.id] != null) {
        if (!hasReportedFullyDrawn && isCitiesInitialized && (currentReport != null || cityErrors[activeCity.id] != null)) {
            hasReportedFullyDrawn = true
            runCatching { (context as? android.app.Activity)?.reportFullyDrawn() }
        }
    }

    var wasRefreshing by remember { mutableStateOf(false) }
    LaunchedEffect(isRefreshing) {
        if (wasRefreshing && !isRefreshing && isFirstFrameSettled) {
            PremiumHaptics.confirm(view)
        }
        wasRefreshing = isRefreshing
    }

    LaunchedEffect(isFirstFrameSettled, cities, activeCity.id, currentReport?.current?.temperature, units.temperature, appLanguage) {
        if (!isFirstFrameSettled || cities.isEmpty()) return@LaunchedEffect
        delay(800)
        AppShortcutsHelper.syncShortcutsAsync(context, cities, cityReports, units)
    }

    val pendingNavRequest by AppNavigationBus.pendingRequest.collectAsStateWithLifecycle()
    val hasActiveCityError = cityErrors[activeCity.id] != null
    LaunchedEffect(
        pendingNavRequest,
        isCitiesInitialized,
        hasAppliedInitialRestore,
        visualTabIndex,
        currentReport != null,
        hasActiveCityError,
        activeIsNightLayout,
        dashboardModules.showAstroSpace
    ) {
        val req = pendingNavRequest ?: return@LaunchedEffect
        if (!isCitiesInitialized || !hasAppliedInitialRestore) return@LaunchedEffect
        if (req.cityId != null) {
            val idx = cities.indexOfFirst { it.id == req.cityId }
            if (idx >= 0 && idx != visualTabIndex) {
                onSelectCityAction(idx)
                if (req.sectionKey != null) return@LaunchedEffect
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
                AppNavigationBus.SECTION_ASTRO -> if (dashboardModules.showAstroSpace) (if (activeIsNightLayout) 3 else 4) else null
                else -> null
            }
            if (targetSec != null && targetSec != activePageSectionIndex) {
                activePageSelectSectionRef[0](targetSec)
            }
        }
        AppNavigationBus.consume(req.seq)
    }

    var rootContainerSizePx by remember { mutableStateOf(IntSize.Zero) }
    val backdropAnimationsAllowed = rememberAreAnimationsAllowed() && effects3DEnabled && isFirstFrameSettled
    val targetBackdropBlurDp = when {
        hasActiveOverlay -> 14.dp
        !activePageHeroVisible -> 4.dp
        else -> 0.dp
    }
    val backdropBlurDpState = animateDpAsState(
        targetValue = if (backdropAnimationsAllowed) targetBackdropBlurDp else 0.dp,
        animationSpec = tween(durationMillis = if (hasActiveOverlay) 220 else 320, easing = FastOutSlowInEasing),
        label = "skyBackdropBlur"
    )
    val aqiMorphOrigin = remember(rootContainerSizePx) {
        val w = rootContainerSizePx.width.toFloat()
        val h = rootContainerSizePx.height.toFloat()
        SpatialMorphMath.computeTransformOrigin(
            sourceBoundsPx = if (w > 0f && h > 0f) Rect(w * 0.18f, h * 0.56f, w * 0.82f, h * 0.72f) else null,
            containerSizePx = rootContainerSizePx
        )
    }
    val settingsMorphOrigin = remember(rootContainerSizePx) {
        val w = rootContainerSizePx.width.toFloat()
        val h = rootContainerSizePx.height.toFloat()
        SpatialMorphMath.computeTransformOrigin(
            sourceBoundsPx = if (w > 0f && h > 0f) Rect(w * 0.86f, h * 0.04f, w * 0.96f, h * 0.10f) else null,
            containerSizePx = rootContainerSizePx
        )
    }
    val cityManagerMorphOrigin = remember(rootContainerSizePx) {
        val w = rootContainerSizePx.width.toFloat()
        val h = rootContainerSizePx.height.toFloat()
        SpatialMorphMath.computeTransformOrigin(
            sourceBoundsPx = if (w > 0f && h > 0f) Rect(w * 0.56f, h * 0.04f, w * 0.70f, h * 0.10f) else null,
            containerSizePx = rootContainerSizePx
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                if (coords.isAttached) {
                    rootContainerSizePx = coords.size
                }
            }
    ) {
        val activeCloudSlot = activeTimeTravelSlot ?: settledBackgroundReport?.hourly?.firstOrNull()
        val isAtmospherePaused = showSettingsDialog ||
            showCityFavoritesDialog ||
            showAirQualityDetails ||
            showOnboarding
        val cardAnimationsAllowed = rememberAreAnimationsAllowed() && effects3DEnabled && isFirstFrameSettled
        val cardWeatherSurfaceState = remember(
            effectiveBackgroundReport?.current?.weatherCode,
            effectiveBackgroundReport?.current?.precipitation,
            effectiveBackgroundReport?.current?.temperature,
            effectiveBackgroundReport?.current?.windSpeed,
            ext.isDark,
            cardAnimationsAllowed
        ) {
            val current = effectiveBackgroundReport?.current
            if (current != null) {
                CardWeatherPhysicsResolver.resolve(
                    weatherCode = current.weatherCode,
                    precipitationMm = current.precipitation,
                    temperatureC = current.temperature,
                    windSpeedKmh = current.windSpeed,
                    isDark = ext.isDark,
                    animationsAllowed = cardAnimationsAllowed
                )
            } else {
                CardWeatherSurfaceState(
                    mode = CardWeatherSurfaceMode.NONE,
                    intensity = 0f,
                    windDrift = 0f,
                    isDark = ext.isDark,
                    animationsAllowed = false
                )
            }
        }
        if (effectiveBackgroundReport != null) {
            fr.meteomeru.app.ui.components.FullScreenWeatherAtmosphereView(
                weatherCode = effectiveBackgroundReport.current.weatherCode,
                isDay = effectiveBackgroundReport.current.isDay,
                windSpeedKmh = effectiveBackgroundReport.current.windSpeed,
                windDirectionDegrees = effectiveBackgroundReport.current.windDirection,
                precipitationMm = effectiveBackgroundReport.current.precipitation,
                sunrise = effectiveBackgroundReport.daily.firstOrNull()?.sunrise,
                sunset = effectiveBackgroundReport.daily.firstOrNull()?.sunset,
                effects3DEnabled = effects3DEnabled && isFirstFrameSettled,
                isPaused = isAtmospherePaused,
                modifier = Modifier
                    .fillMaxSize()
                    .dynamicSkyBackdropBlur(
                        blurRadiusProvider = { backdropBlurDpState.value },
                        enabled = backdropAnimationsAllowed
                    ),
                currentTimeFormatted = effectiveBackgroundReport.current.timeFormatted,
                visibilityMeters = effectiveBackgroundReport.current.visibilityMeters,
                cloudCoverLow = activeCloudSlot?.cloudCoverLowPercent,
                cloudCoverMid = activeCloudSlot?.cloudCoverMidPercent,
                cloudCoverHigh = activeCloudSlot?.cloudCoverHighPercent
            )
        } else {
            AtmosphereBackgroundLayer(
                displayReport = null,
                effects3DEnabled = effects3DEnabled && isFirstFrameSettled,
                isScrollOrSwipeActiveProvider = { isAtmospherePaused }
            )
        }

        val showBackToTop = !activePageHeroVisible &&
            !showSettingsDialog &&
            !showCityFavoritesDialog &&
            !showAirQualityDetails &&
            !showOnboarding
        AnimatedVisibility(
            visible = activeTimeTravelSlot != null && !showSettingsDialog && !showCityFavoritesDialog && !showAirQualityDetails && !showOnboarding,
            enter = fadeIn(animationSpec = tween(180)) +
                scaleIn(initialScale = 0.88f, animationSpec = IosMotion.LiquidMorphSpring) +
                slideInVertically(animationSpec = IosMotion.SlideOffsetSpring) { it / 2 },
            exit = fadeOut(animationSpec = tween(140)) +
                scaleOut(targetScale = 0.90f, animationSpec = tween(140)) +
                slideOutVertically { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = if (showBackToTop) 74.dp else 18.dp, start = 16.dp, end = 16.dp)
                .zIndex(98f)
        ) {
            val isLargeFont = LocalDensity.current.fontScale >= 1.3f
            val slotLabel = activeTimeTravelSlot?.hourLabel?.let {
                fr.meteomeru.app.ui.util.WeatherFormatters.formatLocalizedHour(it)
            }.orEmpty()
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
                        timeTravelHourIndex = null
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

        AnimatedVisibility(
            visible = easterEggToast != null,
            enter = fadeIn(animationSpec = tween(180)) +
                scaleIn(initialScale = 0.88f, animationSpec = IosMotion.LiquidMorphSpring) +
                slideInVertically(animationSpec = IosMotion.SlideOffsetSpring) { -it / 2 },
            exit = fadeOut(animationSpec = tween(130)) +
                scaleOut(targetScale = 0.90f, animationSpec = tween(130)) +
                slideOutVertically { -it / 2 },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 64.dp)
                .zIndex(99f)
        ) {
            Surface(
                modifier = Modifier
                    .padding(horizontal = 20.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .semantics { liveRegion = LiveRegionMode.Polite }
                    .clickable { easterEggToast = null },
                shape = RoundedCornerShape(16.dp),
                color = ext.dialogBackground,
                border = BorderStroke(1.2.dp, ext.accentCyan)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = easterEggToast ?: "",
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                        color = ext.textPrimary
                    )
                }
            }
        }

        val onSelectSourceCallback = remember(viewModel) { { src: WeatherSource -> viewModel.selectSource(src) } }
        val onOpenAirQualityCallback = remember { { showAirQualityDetails = true } }
        val onOpenSettingsCallback = remember { { showSettingsDialog = true } }
        val onOpenCityManagerCallback = remember { { showCityFavoritesDialog = true } }
        val triggerManualRefresh: (CityLocation?) -> Unit = remember(viewModel, context, pagerState) {
            { explicitCity ->
                val list = currentCities
                val targetCity = explicitCity
                    ?: list.getOrNull(pagerState.currentPage)
                    ?: list.getOrNull(currentSelectedIndex)
                    ?: CityLocation.MERU
                val targetIdx = list.indexOfFirst { it.id == targetCity.id }
                if (targetIdx >= 0 && targetIdx != currentSelectedIndex) {
                    viewModel.selectCityIndex(targetIdx, context)
                }
                if (targetCity.isGps && currentGpsPermissionGranted) {
                    activeGpsRefreshJob?.cancel()
                    viewModel.refreshGpsCity(context, targetCity)
                } else {
                    viewModel.loadWeatherForCity(targetCity, forceRefresh = true)
                }
            }
        }
        val onRefreshCallback = remember(triggerManualRefresh) { { triggerManualRefresh(null) } }
        val onNestedGestureActiveChangeCallback = remember { { active: Boolean -> isNestedGestureActive = active } }
        val onSelectSectionCallback = remember { { sectionIdx: Int -> activePageSelectSectionRef[0](sectionIdx) } }
        val onScrollToTopCallback = remember { { activePageScrollToTopRef[0]() } }
        val onLogoTapCallback = remember(activeCity.id, activeCity.name, isEnNow) {
            {
                topIconTapCount++
                if (topIconTapCount % 4 == 0) {
                    easterEggToast = AppStrings.tr(
                        "✨ Surprise Météo ${activeCity.localizedDisplayName()} ! Le ciel veille sur vous aujourd'hui 🌈",
                        "✨ ${activeCity.localizedDisplayName()} Weather Surprise! Clear skies watch over you today 🌈"
                    )
                } else {
                    showSettingsDialog = true
                }
            }
        }
        val terminologyMode = fr.meteomeru.app.ui.theme.LocalTerminologyMode.current
        val onShareWeatherCallback: () -> Unit = remember(activeCity, currentReport, units, context, coroutineScope, isEnNow, terminologyMode) {
            {
                val reportToShare = currentReport
                if (reportToShare != null) {
                    coroutineScope.launch {
                        val ok = WeatherShareHelper.shareWeatherCard(
                            context = context,
                            city = activeCity,
                            report = reportToShare,
                            units = units,
                            terminologyMode = terminologyMode
                        )
                        if (!ok) {
                            easterEggToast = AppStrings.tr(
                                "Impossible de préparer le partage pour le moment.",
                                "Unable to prepare forecast sharing right now."
                            )
                        }
                    }
                } else {
                    easterEggToast = AppStrings.tr(
                        "Chargement de la météo de ${activeCity.localizedDisplayName()} en cours…",
                        "Loading weather for ${activeCity.localizedDisplayName()}…"
                    )
                }
                Unit
            }
        }
        val onToggleSoundCallback = remember(context, soundVolume, activeSoundAmbiance) {
            {
                val nowEnabled = WeatherSoundscapeManager.toggleSoundEnabled(context)
                val volPct = (soundVolume * 100).toInt()
                easterEggToast = if (nowEnabled) {
                    AppStrings.tr(
                        "🔊 ${activeSoundAmbiance.emoji} Ambiance : ${activeSoundAmbiance.localizedShortLabel()} ($volPct%)",
                        "🔊 ${activeSoundAmbiance.emoji} Soundscape: ${activeSoundAmbiance.localizedShortLabel()} ($volPct%)"
                    )
                } else {
                    AppStrings.tr(
                        "🔇 Ambiance sonore météo coupée",
                        "🔇 Weather soundscape muted"
                    )
                }
            }
        }

        CardWeatherPhysicsProvider(
            state = cardWeatherSurfaceState,
            isPaused = isAtmospherePaused
        ) {
            Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                WeatherTopAppBar(
                    activeCity = activeCity,
                    displayReport = displayReport,
                    isIconAutoSync = isIconAutoSync,
                    isRefreshing = isRefreshing,
                    isSoundEnabled = isSoundEnabled,
                    activeSoundAmbiance = activeSoundAmbiance,
                    activePageSectionIndexProvider = { activePageSectionIndex },
                    continuousSectionPosProvider = { activePageSectionPosReader.value?.invoke() },
                    activeIsNightLayout = activeIsNightLayout,
                    showAstroSection = dashboardModules.showAstroSpace,
                    effects3DEnabled = effects3DEnabled,
                    onLogoTap = onLogoTapCallback,
                    onScrollToTop = onScrollToTopCallback,
                    onOpenCityManager = onOpenCityManagerCallback,
                    onShareWeather = onShareWeatherCallback,
                    onRefresh = onRefreshCallback,
                    onToggleSound = onToggleSoundCallback,
                    onOpenSettings = onOpenSettingsCallback,
                    onSelectSection = onSelectSectionCallback
                )
            }
        ) { innerPadding ->
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                val isWideLayout = maxWidth >= 600.dp
                val horizontalContentPadding = 16.dp

                TopHeaderAtmosphericScrim(
                    modifier = Modifier.align(Alignment.TopCenter)
                )

                val iosPagerFling = PagerDefaults.flingBehavior(
                    state = pagerState,
                    pagerSnapDistance = PagerSnapDistance.atMost(1),
                    snapAnimationSpec = IosMotion.PagerSnapSpring
                )

                val pullToRefreshState = rememberPullToRefreshState()

                // Safety guard: always retract the Material 3 indicator cleanly when refresh ends or active city changes
                LaunchedEffect(isRefreshing, activeCity.id) {
                    if (!isRefreshing && pullToRefreshState.distanceFraction > 0f) {
                        pullToRefreshState.animateToHidden()
                    }
                }

                val horizontalSafeInsets = WindowInsets.displayCutout
                    .only(WindowInsetsSides.Horizontal)
                    .union(WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal))

                Column(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .widthIn(max = 1040.dp)
                        .fillMaxSize()
                ) {
                    // Single shared CityTabBar pinned once above HorizontalPager:
                    // - Zero nested horizontal LazyRow inside vertical LazyColumn inside HorizontalPager
                    // - Zero CityTabBar destruction/recreation on every city switch
                    CityTabBar(
                        cities = cities,
                        selectedCityIndex = visualTabIndex,
                        onSelectCity = onSelectCityAction,
                        onOpenCityManager = onOpenCityManagerCallback,
                        cityReports = cityReports,
                        isCompact = false,
                        enableTestTags = true,
                        livePageOffsetProvider = {
                            pagerState.currentPage + pagerState.currentPageOffsetFraction
                        },
                        modifier = Modifier
                            .windowInsetsPadding(horizontalSafeInsets)
                            .padding(
                                start = horizontalContentPadding,
                                end = horizontalContentPadding,
                                top = 8.dp,
                                bottom = 4.dp
                            )
                    )

                    // Single persistent PullToRefreshBox OUTSIDE HorizontalPager:
                    // - Created once for the entire screen lifetime (never torn down/rebuilt on city switches)
                    // - Eliminates Material 3 NestedScrollModifierNode churn during HorizontalPager swipes
                    PullToRefreshBox(
                        state = pullToRefreshState,
                        isRefreshing = isRefreshing,
                        onRefresh = onRefreshCallback,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .testTag("weather_pull_to_refresh")
                    ) {
                        HorizontalPager(
                            state = pagerState,
                            beyondViewportPageCount = 0,
                            flingBehavior = iosPagerFling,
                            userScrollEnabled = !isNestedGestureActive,
                            key = { pageIndex -> cities.getOrNull(pageIndex)?.id ?: pageIndex.toString() },
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("cities_horizontal_pager")
                        ) { pageIndex ->
                            val pageCity = cities.getOrNull(pageIndex) ?: CityLocation.MERU
                            val pageReport = cityReports[pageCity.id]
                            val pageError = cityErrors[pageCity.id]
                            val isNetworkFallback = pageCity.id in cityNetworkFallbackIds

                            // Single persistent LazyColumn directly inside each HorizontalPager page
                            val listState = rememberLazyListState()
                            val hasClimateArchive = pageReport?.climateArchive != null
                            val showOfflineCacheBanner = pageReport != null &&
                                pageReport.isFromCache &&
                                !isRefreshing &&
                                (!isOnline || isNetworkFallback)

                            val hasGpsBanner = pageCity.isGps && !isGpsPermissionGranted
                            val isNightLayout = pageReport?.current?.isDay == false
                            val hasRainNextHour = remember(dashboardModules.showRainNextHour, pageReport?.minutely15Rain) {
                                pageReport != null &&
                                    dashboardModules.showRainNextHour &&
                                    RainNextHourAnalyzer.analyze(pageReport.minutely15Rain) != null
                            }
                            val sectionLayout = remember(
                                hasGpsBanner,
                                showOfflineCacheBanner,
                                isWideLayout,
                                isNightLayout,
                                hasRainNextHour,
                                hasClimateArchive,
                                dashboardModules
                            ) {
                                DashboardSectionLayout.compute(
                                    hasGpsBanner = hasGpsBanner,
                                    showOfflineCacheBanner = showOfflineCacheBanner,
                                    isWideLayout = isWideLayout,
                                    isNightLayout = isNightLayout,
                                    hasRainNextHour = hasRainNextHour,
                                    hasClimateArchive = hasClimateArchive,
                                    modules = dashboardModules
                                )
                            }
                            val baseOffset = sectionLayout.baseOffset

                            var programmaticTargetSection by remember { mutableStateOf<Int?>(null) }
                            var sectionScrollJob by remember { mutableStateOf<Job?>(null) }

                            // Track page settled/section/hero state strictly via snapshotFlow outside composition
                            // & NEVER read derivedStateOf / listState.layoutInfo inside LazyColumn { ... }!
                            var isPageSettled by remember {
                                mutableStateOf(pageIndex == pagerState.settledPage && !pagerState.isScrollInProgress)
                            }
                            var pageSectionIdx by remember { mutableIntStateOf(0) }
                            var isPageHeroVisible by remember { mutableStateOf(true) }

                            LaunchedEffect(pageIndex, pagerState) {
                                snapshotFlow { pageIndex == pagerState.settledPage && !pagerState.isScrollInProgress }
                                    .distinctUntilChanged()
                                    .collect { settled ->
                                        isPageSettled = settled
                                    }
                            }

                            LaunchedEffect(pageIndex, pagerState, listState, sectionLayout, baseOffset, pageReport != null) {
                                snapshotFlow {
                                    val isCurrent = pageIndex == pagerState.currentPage
                                    val lockedTarget = programmaticTargetSection
                                    val sec = if (lockedTarget != null) {
                                        lockedTarget.coerceIn(0, sectionLayout.maxSectionIndex)
                                    } else if (!listState.canScrollForward && listState.canScrollBackward) {
                                        sectionLayout.maxSectionIndex
                                    } else {
                                        sectionLayout.resolveSectionForItem(listState.firstVisibleItemIndex)
                                    }
                                    val heroVis = pageReport == null || listState.firstVisibleItemIndex <= baseOffset
                                    Triple(isCurrent, sec, heroVis)
                                }
                                    .distinctUntilChanged()
                                    .collect { (isCurrent, sec, heroVis) ->
                                        pageSectionIdx = sec
                                        isPageHeroVisible = heroVis
                                        if (isCurrent) {
                                            activePageSectionIndex = sec
                                            activePageHeroVisible = heroVis
                                        }
                                    }
                            }

                            val sectionScrollGenRef = remember { IntArray(1) }
                            val handleSelectSection: (Int) -> Unit = remember(
                                listState,
                                sectionLayout,
                                coroutineScope
                            ) {
                                { rawSectionIdx ->
                                    val clampedRaw = rawSectionIdx.coerceIn(0, sectionLayout.maxSectionIndex)
                                    // 1-tap scroll-to-top when tapping the already-active section pill
                                    val sectionIdx = if (clampedRaw == pageSectionIdx && clampedRaw != 0) 0 else clampedRaw
                                    val myGen = ++sectionScrollGenRef[0]
                                    sectionScrollJob?.cancel()
                                    programmaticTargetSection = sectionIdx
                                    pageSectionIdx = sectionIdx
                                    activePageSectionIndex = sectionIdx
                                    val targetItem = sectionLayout.targetItemForSection(sectionIdx)
                                    sectionScrollJob = coroutineScope.launch {
                                        try {
                                            val currentFirst = listState.firstVisibleItemIndex
                                            val currentOffset = listState.firstVisibleItemScrollOffset
                                            if (targetItem != currentFirst || currentOffset != 0) {
                                                val goingDown = targetItem > currentFirst || (targetItem == currentFirst && currentOffset < 0)
                                                val glidePx = 250
                                                if (abs(targetItem - currentFirst) > 1) {
                                                    listState.scrollToItem(
                                                        index = targetItem,
                                                        scrollOffset = if (goingDown) -glidePx else glidePx
                                                    )
                                                }
                                                val itemInfo = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == targetItem }
                                                val deltaToZero = itemInfo?.offset?.toFloat()
                                                if (deltaToZero != null && abs(deltaToZero) > 1f) {
                                                    listState.animateScrollBy(
                                                        value = deltaToZero,
                                                        animationSpec = IosMotion.FluidFloatSpring
                                                    )
                                                }
                                                listState.scrollToItem(index = targetItem, scrollOffset = 0)
                                            }
                                        } finally {
                                            if (sectionScrollGenRef[0] == myGen) {
                                                programmaticTargetSection = null
                                            }
                                        }
                                    }
                                }
                            }

                            val handleScrollToTop: () -> Unit = remember(handleSelectSection) {
                                { handleSelectSection(0) }
                            }

                            val continuousSectionReader: () -> Float? = remember(listState, sectionLayout) {
                                {
                                    if (programmaticTargetSection != null) {
                                        null
                                    } else {
                                        sectionLayout.resolveContinuousSection(
                                            firstVisibleItemIndex = listState.firstVisibleItemIndex,
                                            firstVisibleItemScrollOffset = listState.firstVisibleItemScrollOffset,
                                            firstItemSizePx = listState.layoutInfo.visibleItemsInfo.firstOrNull()?.size ?: 320,
                                            canScrollForward = listState.canScrollForward,
                                            canScrollBackward = listState.canScrollBackward
                                        )
                                    }
                                }
                            }
                            LaunchedEffect(pageIndex, pagerState, handleSelectSection, handleScrollToTop, continuousSectionReader) {
                                snapshotFlow { pageIndex == pagerState.currentPage }
                                    .distinctUntilChanged()
                                    .collect { isCurrent ->
                                        if (isCurrent) {
                                            activePageSelectSectionRef[0] = handleSelectSection
                                            activePageScrollToTopRef[0] = handleScrollToTop
                                            activePageSectionPosReader.value = continuousSectionReader
                                        }
                                    }
                            }

                            // Snapshot plain non-delegate values BEFORE entering LazyColumn { ... } so
                            // LazyListIntervalContent.<init> reads ZERO Compose State/derivedStateOf values!
                            val pageIsOnline = isOnline
                            val pageSelectedSource = selectedSource
                            val pageEffects3D = effects3DEnabled && isFirstFrameSettled
                            val pageDashboardModules = dashboardModules
                            val pageModelComparison = modelComparisons[pageCity.id]
                            val pageIsLoadingComparison = isLoadingComparison
                            val pageGpsPermissionGranted = currentGpsPermissionGranted
                            val pageSettledProvider = remember { { isPageSettled } }
                            val pageFreezeHeroProvider = remember {
                                {
                                    !isPageSettled ||
                                        !isPageHeroVisible ||
                                        isPagerScrolling ||
                                        showSettingsDialog ||
                                        showCityFavoritesDialog ||
                                        showAirQualityDetails ||
                                        showOnboarding
                                }
                            }

                            val pageIsFrenchCity = remember(pageCity) {
                                fr.meteomeru.app.data.api.MeteoFranceVigilanceService.resolveDepartmentCode(pageCity) != null
                            }
                            val onPageRequestCompare = remember(viewModel, pageCity) {
                                { viewModel.loadModelComparison(pageCity) }
                            }
                            val onPageRefresh = remember(triggerManualRefresh, pageCity) {
                                { triggerManualRefresh(pageCity) }
                            }
                            val onPageRetry = remember(viewModel, pageCity) {
                                { viewModel.loadWeatherForCity(pageCity, forceRefresh = true) }
                            }
                            val isActivePage = pageCity.id == settledCity.id
                            val onSelectTimeTravelCallback = remember(pageCity.id, isActivePage) {
                                { idx: Int? ->
                                    if (isActivePage) {
                                        timeTravelHourIndex = idx
                                    }
                                }
                            }
                            val navBarBottomPadding = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

                            LazyColumn(
                                state = listState,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .windowInsetsPadding(horizontalSafeInsets)
                                    .testTag("weather_scroll_column_$pageIndex"),
                                contentPadding = PaddingValues(
                                    start = horizontalContentPadding,
                                    end = horizontalContentPadding,
                                    top = 4.dp,
                                    bottom = navBarBottomPadding + 28.dp
                                ),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                if (pageReport != null) {
                                    if (hasGpsBanner) {
                                        item(key = "${pageCity.id}_gps_permission", contentType = "gps_permission") {
                                            GpsPermissionCard(
                                                onRequestPermission = {
                                                    locationPermissionLauncher.launch(
                                                        arrayOf(
                                                            Manifest.permission.ACCESS_FINE_LOCATION,
                                                            Manifest.permission.ACCESS_COARSE_LOCATION
                                                        )
                                                    )
                                                },
                                                isPermanentlyDenied = isGpsPermanentlyDenied,
                                                onOpenAppSettings = {
                                                    runCatching {
                                                        context.startActivity(
                                                            Intent(
                                                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                                                Uri.fromParts("package", context.packageName, null)
                                                            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                        )
                                                    }
                                                }
                                            )
                                        }
                                    }

                                    weatherDashboardItems(
                                        city = pageCity,
                                        report = pageReport,
                                        isOnline = pageIsOnline,
                                        showOfflineCacheBanner = showOfflineCacheBanner,
                                        isWideLayout = isWideLayout,
                                        hasRainNextHourPrecomputed = hasRainNextHour,
                                        isFrenchCityPrecomputed = pageIsFrenchCity,
                                        isGpsPermissionGranted = pageGpsPermissionGranted,
                                        timeTravelHourIndex = if (isActivePage) timeTravelHourIndex else null,
                                        projectedHeroConditionsPrecomputed = if (isActivePage && timeTravelHourIndex != null) effectiveBackgroundReport?.current else null,
                                        onSelectTimeTravelIndex = onSelectTimeTravelCallback,
                                        isPageSettledProvider = pageSettledProvider,
                                        selectedSource = pageSelectedSource,
                                        effects3DEnabled = pageEffects3D,
                                        freezeHeroMotionProvider = pageFreezeHeroProvider,
                                        modulesConfig = pageDashboardModules,
                                        modelComparison = pageModelComparison,
                                        isLoadingComparison = pageIsLoadingComparison,
                                        onRequestCompare = onPageRequestCompare,
                                        onRefresh = onPageRefresh,
                                        onSelectSource = onSelectSourceCallback,
                                        onOpenAirQuality = onOpenAirQualityCallback,
                                        onOpenSettings = onOpenSettingsCallback,
                                        onNestedGestureActiveChange = onNestedGestureActiveChangeCallback
                                    )
                                } else {
                                    item(key = "${pageCity.id}_loading_or_error", contentType = "loading_or_error") {
                                        if (pageError != null) {
                                            ErrorCityCard(
                                                cityName = pageCity.localizedDisplayName(),
                                                message = pageError,
                                                onRetry = onPageRetry
                                            )
                                        } else {
                                            LoadingCityCard(cityName = pageCity.localizedDisplayName())
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Discreet one-handed iOS floating "Back to top" button isolated in its own scope
                BackToTopFab(
                    isVisibleProvider = {
                        !activePageHeroVisible &&
                            !showSettingsDialog &&
                            !showCityFavoritesDialog &&
                            !showAirQualityDetails &&
                            !showOnboarding
                    },
                    onClick = onScrollToTopCallback,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .windowInsetsPadding(
                            WindowInsets.navigationBars.union(
                                WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)
                            )
                        )
                        .padding(end = 16.dp, bottom = 18.dp)
                        .zIndex(20f)
                )
            }

            LaunchedEffect(showAirQualityDetails, currentReport) {
                if (showAirQualityDetails && currentReport == null) {
                    showAirQualityDetails = false
                }
            }

            if (showAirQualityDetails) {
                val reportForAqi = currentReport
                if (reportForAqi != null) {
                    AirQualityDetailDialog(
                        airQuality = reportForAqi.airQuality,
                        cityName = activeCity.localizedDisplayName(),
                        onDismiss = { showAirQualityDetails = false },
                        morphOrigin = aqiMorphOrigin
                    )
                }
            }

            if (showSettingsDialog) {
                CompositionLocalProvider(LocalModalMorphOrigin provides settingsMorphOrigin) {
                    SettingsDialog(
                        onDismiss = { showSettingsDialog = false },
                        onClearCache = { viewModel.clearCacheAndRefresh() },
                        effects3DEnabled = effects3DEnabled,
                        onToggleEffects3D = { viewModel.toggleEffects3D(it, context) },
                        currentWeatherCode = displayReport?.current?.weatherCode ?: 1,
                        currentIsDay = displayReport?.current?.isDay ?: true,
                        activeCity = activeCity,
                        selectedSource = selectedSource,
                        cities = cities,
                        onWidgetCitySelected = { cityId -> viewModel.syncWidgetForSelectedCity(context, cityId) },
                        onReplayOnboarding = { forceShowOnboarding = true }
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
                        onRefreshAllCities = { viewModel.refreshAllFavoriteCities() },
                        onSelectCity = { idx -> onSelectCityAction(idx) },
                        onAddCity = { newCity -> viewModel.addFavoriteCity(newCity, context) },
                        onRemoveCity = { cityId -> viewModel.removeFavoriteCity(cityId, context) },
                        onMoveCity = { from, to -> viewModel.moveFavoriteCity(from, to, context) },
                        onDismiss = { showCityFavoritesDialog = false }
                    )
                }
            }

            if (showOnboarding) {
                WelcomeOnboardingDialog(
                    initialLanguage = appLanguage,
                    initialUnits = units,
                    isGpsPermissionGranted = isGpsPermissionGranted,
                    initialCities = if (forceShowOnboarding) cities.filter { !it.isGps } else emptyList(),
                    onLanguageChange = { lang ->
                        WeatherPreferencesManager.setAppLanguage(context, lang)
                    },
                    onUnitsPresetChange = { tempUnit, windUnit ->
                        WeatherPreferencesManager.setTemperatureUnit(context, tempUnit)
                        WeatherPreferencesManager.setWindSpeedUnit(context, windUnit)
                    },
                    onRequestGpsPermission = {
                        locationPermissionLauncher.launch(
                            arrayOf(
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION
                            )
                        )
                    },
                    onComplete = { chosenCities, selectGps ->
                        forceShowOnboarding = false
                        viewModel.completeOnboarding(context, chosenCities, selectGps)
                    },
                    onSkip = {
                        forceShowOnboarding = false
                        WeatherPreferencesManager.setOnboardingCompleted(context, true)
                    }
                )
            }
        }
        }
    }
}

@Composable
private fun CardWeatherPhysicsProvider(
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
private fun BackToTopFab(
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
