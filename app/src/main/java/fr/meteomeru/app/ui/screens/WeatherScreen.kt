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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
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
import fr.meteomeru.app.data.model.CurrentConditions
import fr.meteomeru.app.data.model.DailyForecast
import fr.meteomeru.app.data.model.HourlyForecast
import fr.meteomeru.app.data.model.MeruWeatherReport
import fr.meteomeru.app.data.model.WeatherSource
import fr.meteomeru.app.ui.components.AirQualityDetailDialog
import fr.meteomeru.app.ui.components.CityFavoritesDialog
import fr.meteomeru.app.ui.components.CityTabBar
import fr.meteomeru.app.ui.components.GpsPermissionCard
import fr.meteomeru.app.ui.components.RainNextHourAnalyzer
import fr.meteomeru.app.ui.components.SettingsDialog
import fr.meteomeru.app.ui.components.WeatherAtmosphereScene
import fr.meteomeru.app.ui.components.WeatherGlassWipeBus
import fr.meteomeru.app.ui.components.WeatherScenePreviewController
import fr.meteomeru.app.ui.components.WeatherScenePreviewPreset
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
    val activePreviewPreset by WeatherScenePreviewController.activePreset.collectAsStateWithLifecycle()
    val isScenePreviewActive = activePreviewPreset != WeatherScenePreviewPreset.LIVE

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
    var showShareStudioDialog by rememberSaveable { mutableStateOf(false) }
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
    var activePageAtTopForCityBar by remember { mutableStateOf(true) }
    val activePageSectionPosReader = remember { mutableStateOf<(() -> Float?)?>(null) }
    var isNestedGestureActive by remember { mutableStateOf(false) }
    var pendingSectionJump by remember { mutableStateOf<Pair<String, Int>?>(null) }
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
    val isSoundEnabled by WeatherSoundscapeManager.isSoundEnabledFlow.collectAsStateWithLifecycle()
    val activeSoundAmbiance by WeatherSoundscapeManager.activeAmbianceFlow.collectAsStateWithLifecycle()
    val soundVolume by WeatherSoundscapeManager.volumeFlow.collectAsStateWithLifecycle()

    val activeIsNightLayout = currentReport?.current?.isDay == false
    val settledCity = cities.getOrNull(settledPageIndex) ?: CityLocation.MERU
    val settledReport = cityReports[settledCity.id]
    // Drive full-screen 3D atmosphere strictly from settledReport so rapid multi-city flicks
    // never rebuild sky shaders/gradients mid-swipe.
    val settledBackgroundReport = settledReport?.also { lastValidReportRef[0] = it } ?: backgroundReport

    // Live "Voyage dans le Temps" preview index & J..J+6 daily 3D preview (auto-reset on city change)
    var timeTravelHourIndex by rememberSaveable(settledCity.id) { mutableStateOf<Int?>(null) }
    var previewDailyIndex by rememberSaveable(settledCity.id) { mutableStateOf<Int?>(null) }

    // Close Share Studio cleanly if active city switches
    LaunchedEffect(activeCity.id) {
        showShareStudioDialog = false
    }

    // Trigger lightweight background multi-model comparison once settled & online (debounced, rate-limited)
    LaunchedEffect(isFirstFrameSettled, isOnline, settledCity.id, settledReport != null, isPagerScrolling) {
        if (isFirstFrameSettled && isOnline && settledReport != null && !isPagerScrolling) {
            viewModel.requestAutoModelComparisonIfNeeded(settledCity)
        }
    }

    val activeTimeTravelSlot = remember(settledBackgroundReport, timeTravelHourIndex) {
        val idx = timeTravelHourIndex ?: return@remember null
        settledBackgroundReport?.hourly?.getOrNull(idx)
    }
    val activePreviewDaily = remember(settledBackgroundReport, previewDailyIndex) {
        val idx = previewDailyIndex ?: return@remember null
        settledBackgroundReport?.daily?.getOrNull(idx)
    }
    val activePreviewDailyLabel = remember(activePreviewDaily) {
        activePreviewDaily?.let { day ->
            listOf(day.dayOfWeek.trim(), day.dateLabel.trim())
                .filter { it.isNotBlank() }
                .joinToString(" ")
        }
    }
    val isTimeTravelActive = activeTimeTravelSlot != null || activePreviewDaily != null

    // Predictive Back navigation (compatible enableOnBackInvokedCallback="true"):
    // (1) Close Time-Travel preview, (2) Return to Synthèse tab, (3) Let Android handle back.
    val hasActiveOverlay = showSettingsDialog ||
        showCityFavoritesDialog ||
        showAirQualityDetails ||
        showShareStudioDialog ||
        showOnboarding
    BackHandler(enabled = !hasActiveOverlay && (isTimeTravelActive || activePageSectionIndex != 0)) {
        if (isTimeTravelActive) {
            timeTravelHourIndex = null
            previewDailyIndex = null
        } else if (activePageSectionIndex != 0) {
            activePageSelectSectionRef[0](0)
        }
    }
    val activePreviewDailyRepSlot = remember(activePreviewDaily) {
        activePreviewDaily?.let { selectRepresentativeDailySlot(it) }
    }
    val effectiveBackgroundReport = remember(settledBackgroundReport, activeTimeTravelSlot, activePreviewDaily, activePreviewDailyRepSlot) {
        val base = settledBackgroundReport ?: return@remember null
        when {
            activeTimeTravelSlot != null -> base.copy(
                current = fr.meteomeru.app.ui.components.TimeTravelWeatherHelper.projectConditions(base.current, activeTimeTravelSlot)
            )
            activePreviewDaily != null -> base.copy(
                current = projectDailyPreviewConditions(base.current, activePreviewDaily, activePreviewDailyRepSlot)
            )
            else -> base
        }
    }

    // Sync weather soundscape strictly AFTER pager has settled (never mid-swipe, never on vertical scroll).
    // When Time-Travel preview is active and sound is enabled, gently preview the scrubbed hour's DSP ambiance.
    val soundscapeSourceReport = if (isSoundEnabled && isTimeTravelActive) {
        effectiveBackgroundReport ?: settledReport
    } else {
        settledReport
    }
    WeatherScreenSystemSyncEffects(
        context = context,
        view = view,
        isFirstFrameSettled = isFirstFrameSettled,
        isIconAutoSync = isIconAutoSync,
        anchorReport = anchorReport,
        settledCityId = settledCity.id,
        isPagerScrolling = isPagerScrolling,
        isSoundEnabled = isSoundEnabled,
        activeTimeTravelSlot = activeTimeTravelSlot,
        soundscapeSourceReport = soundscapeSourceReport,
        settledReport = settledReport,
        isCitiesInitialized = isCitiesInitialized,
        hasAppliedInitialRestore = hasAppliedInitialRestore,
        cities = cities,
        cityReports = cityReports,
        cityErrors = cityErrors,
        activeCityId = activeCity.id,
        currentReport = currentReport,
        isRefreshing = isRefreshing,
        units = units,
        appLanguage = appLanguage,
        settledPageIndex = settledPageIndex,
        isProgrammaticScroll = isProgrammaticScroll,
        pagerCurrentPage = pagerState.currentPage,
        activeIsNightLayout = activeIsNightLayout,
        showAstroSpace = dashboardModules.showAstroSpace,
        onDismissOverlays = {
            showSettingsDialog = false
            showCityFavoritesDialog = false
            showAirQualityDetails = false
            showShareStudioDialog = false
        },
        onSelectCityAction = onSelectCityAction,
        onScheduleSectionJump = { cityId, sectionIdx ->
            pendingSectionJump = cityId to sectionIdx
        }
    )

    var rootContainerSizePx by remember { mutableStateOf(IntSize.Zero) }
    val backdropAnimationsAllowed = rememberAreAnimationsAllowed() && effects3DEnabled && isFirstFrameSettled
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
    val shareStudioMorphOrigin = remember(rootContainerSizePx) {
        val w = rootContainerSizePx.width.toFloat()
        val h = rootContainerSizePx.height.toFloat()
        SpatialMorphMath.computeTransformOrigin(
            sourceBoundsPx = if (w > 0f && h > 0f) Rect(w * 0.72f, h * 0.04f, w * 0.84f, h * 0.10f) else null,
            containerSizePx = rootContainerSizePx
        )
    }

    val activeCloudSlot = activeTimeTravelSlot
        ?: activePreviewDailyRepSlot
        ?: if (activePreviewDaily == null) settledBackgroundReport?.hourly?.firstOrNull() else null
    val isAtmospherePaused = hasActiveOverlay || pagerState.isScrollInProgress
    val cardAnimationsAllowed = rememberAreAnimationsAllowed() && effects3DEnabled && isFirstFrameSettled
    val effectiveWeatherCode = if (isScenePreviewActive) activePreviewPreset.weatherCode else effectiveBackgroundReport?.current?.weatherCode
    val effectiveIsDay = if (isScenePreviewActive) activePreviewPreset.isDay else effectiveBackgroundReport?.current?.isDay
    val effectiveWindSpeed = if (isScenePreviewActive) activePreviewPreset.windSpeedKmh else effectiveBackgroundReport?.current?.windSpeed
    val effectiveWindDir = if (isScenePreviewActive) activePreviewPreset.windDirectionDegrees else effectiveBackgroundReport?.current?.windDirection
    val effectivePrecipitation = if (isScenePreviewActive) {
        activePreviewPreset.precipitationMm
    } else if (activePreviewDaily != null) {
        effectiveBackgroundReport?.current?.precipitation
    } else {
        effectiveBackgroundReport?.current?.let { cur ->
            resolveSoundscapeWeatherInputs(
                current = cur,
                activeTimeTravelSlot = activeTimeTravelSlot,
                firstHourlySlot = settledBackgroundReport?.hourly?.firstOrNull()
            ).first
        }
    }
    val effectiveSunrise = when {
        isScenePreviewActive -> activePreviewPreset.previewSunrise
        activePreviewDaily != null -> activePreviewDaily.sunrise
        else -> effectiveBackgroundReport?.daily?.firstOrNull()?.sunrise
    }
    val effectiveSunset = when {
        isScenePreviewActive -> activePreviewPreset.previewSunset
        activePreviewDaily != null -> activePreviewDaily.sunset
        else -> effectiveBackgroundReport?.daily?.firstOrNull()?.sunset
    }
    val effectiveTimeFormatted = if (isScenePreviewActive) activePreviewPreset.timeFormatted else effectiveBackgroundReport?.current?.timeFormatted
    val effectiveVisibility = if (isScenePreviewActive) activePreviewPreset.visibilityMeters else effectiveBackgroundReport?.current?.visibilityMeters
    val effectiveCloudLow = if (isScenePreviewActive) activePreviewPreset.cloudCoverLow else activeCloudSlot?.cloudCoverLowPercent
    val effectiveCloudMid = if (isScenePreviewActive) activePreviewPreset.cloudCoverMid else activeCloudSlot?.cloudCoverMidPercent
    val effectiveCloudHigh = if (isScenePreviewActive) activePreviewPreset.cloudCoverHigh else activeCloudSlot?.cloudCoverHighPercent
    val effectiveKpIndex = if (isScenePreviewActive) 0.0 else (effectiveBackgroundReport?.spaceWeather?.kpIndex ?: 0.0)
    val effectiveAuroraBortle4Alert = if (isScenePreviewActive) false else (effectiveBackgroundReport?.spaceWeather?.auroraBortle4Alert == true)
    val effectiveSpaceWeatherLive = if (isScenePreviewActive) false else (effectiveBackgroundReport?.spaceWeather?.isLiveData == true)
    val effectiveAuroraIntensityOverride = if (isScenePreviewActive) activePreviewPreset.auroraIntensityOverride else 0f

    val activeResolvedScene = remember(
        effectiveWeatherCode,
        effectiveIsDay,
        effectivePrecipitation,
        effectiveTimeFormatted,
        effectiveSunrise,
        effectiveSunset,
        effectiveVisibility
    ) {
        val code = effectiveWeatherCode ?: return@remember null
        WeatherAtmosphereScene.resolve(
            weatherCode = code,
            isDay = effectiveIsDay ?: true,
            precipitationMm = effectivePrecipitation ?: 0.0,
            currentTimeFormatted = effectiveTimeFormatted,
            sunrise = effectiveSunrise,
            sunset = effectiveSunset,
            visibilityMeters = effectiveVisibility ?: 10000.0
        )
    }
    val isGlassWipeScene = activeResolvedScene == WeatherAtmosphereScene.RAIN_3D ||
        activeResolvedScene == WeatherAtmosphereScene.FREEZING_RAIN_HAIL ||
        activeResolvedScene == WeatherAtmosphereScene.THUNDERSTORM_3D
    val isGlassWipeEnabledState by rememberUpdatedState(
        isGlassWipeScene && effects3DEnabled && isFirstFrameSettled && !hasActiveOverlay
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { coords ->
                if (coords.isAttached) {
                    rootContainerSizePx = coords.size
                }
            }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (isGlassWipeEnabledState) {
                            val w = size.width.toFloat()
                            val h = size.height.toFloat()
                            if (w > 0f && h > 0f) {
                                val changes = event.changes
                                for (i in changes.indices) {
                                    val c = changes[i]
                                    if (c.pressed) {
                                        WeatherGlassWipeBus.emitWipe(
                                            normX = c.position.x / w,
                                            normY = c.position.y / h
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
    ) {
        val isFrostOrFogScene = effectiveWeatherCode == 45 || effectiveWeatherCode == 48 ||
            effectiveWeatherCode == 71 || effectiveWeatherCode == 73 || effectiveWeatherCode == 75 ||
            effectiveWeatherCode == 77 || effectiveWeatherCode == 85 || effectiveWeatherCode == 86
        val targetBackdropBlurDp = when {
            hasActiveOverlay -> 12.dp
            !activePageHeroVisible && isFrostOrFogScene -> 3.dp
            else -> 0.dp
        }
        val cardWeatherSurfaceState = remember(
            effectiveWeatherCode,
            effectivePrecipitation,
            effectiveBackgroundReport?.current?.temperature,
            effectiveWindSpeed,
            ext.isDark,
            cardAnimationsAllowed
        ) {
            val current = effectiveBackgroundReport?.current
            if (current != null) {
                CardWeatherPhysicsResolver.resolve(
                    weatherCode = effectiveWeatherCode ?: current.weatherCode,
                    precipitationMm = effectivePrecipitation ?: current.precipitation,
                    temperatureC = current.temperature,
                    windSpeedKmh = effectiveWindSpeed ?: current.windSpeed,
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
            WeatherAtmosphereBackdropLayer(
                weatherCode = effectiveWeatherCode ?: effectiveBackgroundReport.current.weatherCode,
                isDay = effectiveIsDay ?: effectiveBackgroundReport.current.isDay,
                windSpeedKmh = effectiveWindSpeed ?: effectiveBackgroundReport.current.windSpeed,
                windDirectionDegrees = effectiveWindDir ?: effectiveBackgroundReport.current.windDirection,
                precipitationMm = effectivePrecipitation ?: effectiveBackgroundReport.current.precipitation,
                sunrise = effectiveSunrise,
                sunset = effectiveSunset,
                effects3DEnabled = effects3DEnabled && isFirstFrameSettled,
                isPaused = isAtmospherePaused,
                isReducedRate = !activePageHeroVisible,
                backdropAnimationsAllowed = backdropAnimationsAllowed,
                hasActiveOverlay = hasActiveOverlay,
                activePageHeroVisible = activePageHeroVisible,
                targetBackdropBlurDp = targetBackdropBlurDp,
                currentTimeFormatted = effectiveTimeFormatted,
                visibilityMeters = effectiveVisibility ?: effectiveBackgroundReport.current.visibilityMeters,
                cloudCoverLow = effectiveCloudLow,
                cloudCoverMid = effectiveCloudMid,
                cloudCoverHigh = effectiveCloudHigh,
                kpIndex = effectiveKpIndex,
                auroraBortle4Alert = effectiveAuroraBortle4Alert,
                isSpaceWeatherLive = effectiveSpaceWeatherLive,
                auroraIntensityOverride = effectiveAuroraIntensityOverride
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
            !showShareStudioDialog &&
            !showOnboarding
        ScenePreviewResetPill(
            visible = isScenePreviewActive && !hasActiveOverlay,
            preset = activePreviewPreset,
            onReset = { WeatherScenePreviewController.reset() },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(
                    bottom = when {
                        isTimeTravelActive && showBackToTop -> 128.dp
                        isTimeTravelActive || showBackToTop -> 74.dp
                        else -> 18.dp
                    },
                    start = 16.dp,
                    end = 16.dp
                )
                .zIndex(98f)
        )

        TimeTravelResetPill(
            visible = isTimeTravelActive && !hasActiveOverlay,
            slot = activeTimeTravelSlot,
            customLabel = activePreviewDailyLabel,
            onReset = {
                timeTravelHourIndex = null
                previewDailyIndex = null
            },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = if (showBackToTop) 74.dp else 18.dp, start = 16.dp, end = 16.dp)
                .zIndex(98f)
        )

        EasterEggToastBanner(
            message = easterEggToast,
            onDismiss = { easterEggToast = null },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 64.dp)
                .zIndex(99f)
        )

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
        val onShareWeatherCallback: () -> Unit = remember(activeCity, currentReport, isEnNow) {
            {
                if (currentReport != null) {
                    showShareStudioDialog = true
                } else {
                    easterEggToast = AppStrings.tr(
                        "Chargement de la météo de ${activeCity.localizedDisplayName()} en cours…",
                        "Loading weather for ${activeCity.localizedDisplayName()}…"
                    )
                }
            }
        }
        val onShareWithTemplateCallback: (fr.meteomeru.app.util.ShareCardTemplate) -> Unit = remember(
            activeCity, currentReport, units, context, coroutineScope, isEnNow, terminologyMode
        ) {
            { template ->
                val reportToShare = currentReport
                showShareStudioDialog = false
                if (reportToShare != null) {
                    coroutineScope.launch {
                        val ok = WeatherShareHelper.shareWeatherCard(
                            context = context,
                            city = activeCity,
                            report = reportToShare,
                            units = units,
                            terminologyMode = terminologyMode,
                            template = template
                        )
                        if (!ok) {
                            easterEggToast = AppStrings.tr(
                                "Impossible de préparer le partage pour le moment.",
                                "Unable to prepare forecast sharing right now."
                            )
                        }
                    }
                }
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

                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .widthIn(max = 1040.dp)
                        .fillMaxSize()
                ) {
                    // Single persistent PullToRefreshBox OUTSIDE HorizontalPager at a CONSTANT height:
                    // - CityTabBar floats above via GPU graphicsLayer (never resizes LazyColumn viewport,
                    //   so hiding/showing CityTabBar can mathematically never cause a scroll bounce loop).
                    PullToRefreshBox(
                        state = pullToRefreshState,
                        isRefreshing = isRefreshing,
                        onRefresh = onRefreshCallback,
                        modifier = Modifier
                            .fillMaxSize()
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
                            val isActivePage = pageCity.id == settledCity.id
                            val isAnyOverlayOpen = showSettingsDialog ||
                                showCityFavoritesDialog ||
                                showAirQualityDetails ||
                                showShareStudioDialog ||
                                showOnboarding
                            val onPageRequestCompare = remember(viewModel, pageCity) {
                                { viewModel.loadModelComparison(pageCity) }
                            }
                            val onPageRefresh = remember(triggerManualRefresh, pageCity) {
                                { triggerManualRefresh(pageCity) }
                            }
                            val onPageRetry = remember(viewModel, pageCity) {
                                { viewModel.loadWeatherForCity(pageCity, forceRefresh = true) }
                            }
                            val onSelectTimeTravelCallback = remember(pageCity.id, isActivePage) {
                                { idx: Int? ->
                                    if (isActivePage) {
                                        previewDailyIndex = null
                                        timeTravelHourIndex = idx
                                    }
                                }
                            }
                            val onPreviewDayIn3DCallback = remember(pageCity.id, isActivePage, pageReport) {
                                { day: DailyForecast, dayIdx: Int ->
                                    if (isActivePage) {
                                        val repSlot = selectRepresentativeDailySlot(day)
                                        val matchedHourIdx = if (repSlot != null && pageReport != null) {
                                            pageReport.hourly.indexOfFirst { it.timeFormatted == repSlot.timeFormatted }
                                                .takeIf { it in 1 until pageReport.hourly.size }
                                        } else {
                                            null
                                        }
                                        if (matchedHourIdx != null) {
                                            previewDailyIndex = null
                                            timeTravelHourIndex = matchedHourIdx
                                        } else {
                                            timeTravelHourIndex = null
                                            previewDailyIndex = dayIdx
                                        }
                                    }
                                }
                            }
                            val onExitTimeTravelPreviewCallback = remember(isActivePage) {
                                {
                                    if (isActivePage) {
                                        timeTravelHourIndex = null
                                        previewDailyIndex = null
                                    }
                                }
                            }

                            val onActiveSectionChangedCallback = remember {
                                { sec: Int, heroVis: Boolean ->
                                    if (activePageSectionIndex != sec) activePageSectionIndex = sec
                                    if (activePageHeroVisible != heroVis) activePageHeroVisible = heroVis
                                }
                            }
                            val onCityBarVisibilityChangedCallback = remember {
                                { visible: Boolean ->
                                    if (activePageAtTopForCityBar != visible) activePageAtTopForCityBar = visible
                                }
                            }
                            val onRequestLocationPermissionCallback = remember(locationPermissionLauncher) {
                                {
                                    locationPermissionLauncher.launch(
                                        arrayOf(
                                            Manifest.permission.ACCESS_FINE_LOCATION,
                                            Manifest.permission.ACCESS_COARSE_LOCATION
                                        )
                                    )
                                }
                            }

                            WeatherCityPage(
                                context = context,
                                pageIndex = pageIndex,
                                pageCity = pageCity,
                                pageReport = pageReport,
                                pageError = pageError,
                                isNetworkFallback = isNetworkFallback,
                                isOnline = isOnline,
                                isRefreshing = isRefreshing,
                                isWideLayout = isWideLayout,
                                horizontalContentPadding = horizontalContentPadding,
                                horizontalSafeInsets = horizontalSafeInsets,
                                topContentPadding = 52.dp,
                                selectedSource = selectedSource,
                                effects3DEnabled = effects3DEnabled,
                                isFirstFrameSettled = isFirstFrameSettled,
                                dashboardModules = dashboardModules,
                                modelComparison = modelComparisons[pageCity.id],
                                isLoadingComparison = isLoadingComparison,
                                isGpsPermissionGranted = currentGpsPermissionGranted,
                                isGpsPermanentlyDenied = isGpsPermanentlyDenied,
                                isPagerScrolling = isPagerScrolling,
                                isAnyOverlayOpen = isAnyOverlayOpen,
                                isActivePage = isActivePage,
                                timeTravelHourIndex = timeTravelHourIndex,
                                previewDailyLabel = activePreviewDailyLabel,
                                effectiveBackgroundCurrent = if (isActivePage && isTimeTravelActive) effectiveBackgroundReport?.current else null,
                                pagerState = pagerState,
                                pendingSectionJump = pendingSectionJump,
                                onConsumePendingSectionJump = { pendingSectionJump = null },
                                activePageSelectSectionRef = activePageSelectSectionRef,
                                activePageScrollToTopRef = activePageScrollToTopRef,
                                activePageSectionPosReader = activePageSectionPosReader,
                                onActiveSectionChanged = onActiveSectionChangedCallback,
                                onCityBarVisibilityChanged = onCityBarVisibilityChangedCallback,
                                onRequestLocationPermission = onRequestLocationPermissionCallback,
                                onSelectTimeTravelIndex = onSelectTimeTravelCallback,
                                onPreviewDayIn3D = onPreviewDayIn3DCallback,
                                onExitTimeTravelPreview = onExitTimeTravelPreviewCallback,
                                onRequestCompare = onPageRequestCompare,
                                onRefresh = onPageRefresh,
                                onRetry = onPageRetry,
                                onSelectSource = onSelectSourceCallback,
                                onOpenAirQuality = onOpenAirQualityCallback,
                                onOpenSettings = onOpenSettingsCallback,
                                onNestedGestureActiveChange = onNestedGestureActiveChangeCallback
                            )
                        }
                    }

                    FloatingCityTabBarOverlay(
                        showCityTabBar = activePageAtTopForCityBar || pagerState.isScrollInProgress,
                        cities = cities,
                        visualTabIndex = visualTabIndex,
                        onSelectCity = onSelectCityAction,
                        onOpenCityManager = onOpenCityManagerCallback,
                        cityReports = cityReports,
                        livePageOffsetProvider = {
                            pagerState.currentPage + pagerState.currentPageOffsetFraction
                        },
                        horizontalSafeInsets = horizontalSafeInsets,
                        horizontalContentPadding = horizontalContentPadding,
                        modifier = Modifier.align(Alignment.TopCenter)
                    )
                }

                // Discreet one-handed iOS floating "Back to top" button isolated in its own scope
                BackToTopFab(
                    isVisibleProvider = {
                        !activePageHeroVisible &&
                            !showSettingsDialog &&
                            !showCityFavoritesDialog &&
                            !showAirQualityDetails &&
                            !showShareStudioDialog &&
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

            WeatherScreenDialogs(
                showAirQualityDetails = showAirQualityDetails,
                currentReport = currentReport,
                activeCity = activeCity,
                aqiMorphOrigin = aqiMorphOrigin,
                onDismissAirQuality = { showAirQualityDetails = false },
                showShareStudioDialog = showShareStudioDialog,
                shareStudioMorphOrigin = shareStudioMorphOrigin,
                onDismissShareStudio = { showShareStudioDialog = false },
                onShareWithTemplate = onShareWithTemplateCallback,
                showSettingsDialog = showSettingsDialog,
                settingsMorphOrigin = settingsMorphOrigin,
                onDismissSettings = { showSettingsDialog = false },
                onClearCache = { viewModel.clearCacheAndRefresh() },
                effects3DEnabled = effects3DEnabled,
                onToggleEffects3D = { viewModel.toggleEffects3D(it, context) },
                displayReport = displayReport,
                selectedSource = selectedSource,
                cities = cities,
                onWidgetCitySelected = { cityId -> viewModel.syncWidgetForSelectedCity(context, cityId) },
                onReplayOnboarding = { forceShowOnboarding = true },
                showCityFavoritesDialog = showCityFavoritesDialog,
                cityManagerMorphOrigin = cityManagerMorphOrigin,
                visualTabIndex = visualTabIndex,
                cityReports = cityReports,
                isRefreshingAllCities = isRefreshingAllCities,
                onRefreshAllCities = { viewModel.refreshAllFavoriteCities() },
                onSelectCity = { idx -> onSelectCityAction(idx) },
                onAddCity = { newCity -> viewModel.addFavoriteCity(newCity, context) },
                onRemoveCity = { cityId -> viewModel.removeFavoriteCity(cityId, context) },
                onMoveCity = { from, to -> viewModel.moveFavoriteCity(from, to, context) },
                onDismissCityFavorites = { showCityFavoritesDialog = false },
                showOnboarding = showOnboarding,
                forceShowOnboarding = forceShowOnboarding,
                appLanguage = appLanguage,
                units = units,
                terminologyMode = terminologyMode,
                isGpsPermissionGranted = isGpsPermissionGranted,
                onLanguageChange = { lang ->
                    WeatherPreferencesManager.setAppLanguage(context, lang)
                },
                onTerminologyModeChange = { mode ->
                    WeatherPreferencesManager.setTerminologyMode(context, mode)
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
                onCompleteOnboarding = { chosenCities, selectGps ->
                    forceShowOnboarding = false
                    viewModel.completeOnboarding(context, chosenCities, selectGps)
                },
                onSkipOnboarding = {
                    forceShowOnboarding = false
                    WeatherPreferencesManager.setOnboardingCompleted(context, true)
                }
            )
        }
        }
    }
}

@Composable
private fun WeatherAtmosphereBackdropLayer(
    weatherCode: Int,
    isDay: Boolean,
    windSpeedKmh: Double,
    windDirectionDegrees: Int,
    precipitationMm: Double,
    sunrise: String?,
    sunset: String?,
    effects3DEnabled: Boolean,
    isPaused: Boolean,
    isReducedRate: Boolean,
    backdropAnimationsAllowed: Boolean,
    hasActiveOverlay: Boolean,
    activePageHeroVisible: Boolean,
    targetBackdropBlurDp: androidx.compose.ui.unit.Dp,
    currentTimeFormatted: String?,
    visibilityMeters: Double,
    cloudCoverLow: Int?,
    cloudCoverMid: Int?,
    cloudCoverHigh: Int?,
    kpIndex: Double = 0.0,
    auroraBortle4Alert: Boolean = false,
    isSpaceWeatherLive: Boolean = false,
    auroraIntensityOverride: Float = 0f
) {
    val backdropBlurDpState = animateDpAsState(
        targetValue = if (backdropAnimationsAllowed) targetBackdropBlurDp else 0.dp,
        animationSpec = tween(durationMillis = if (hasActiveOverlay) 220 else 180, easing = FastOutSlowInEasing),
        label = "skyBackdropBlur"
    )
    val currentBlurDp = backdropBlurDpState.value
    fr.meteomeru.app.ui.components.FullScreenWeatherAtmosphereView(
        weatherCode = weatherCode,
        isDay = isDay,
        windSpeedKmh = windSpeedKmh,
        windDirectionDegrees = windDirectionDegrees,
        precipitationMm = precipitationMm,
        sunrise = sunrise,
        sunset = sunset,
        effects3DEnabled = effects3DEnabled,
        isPaused = isPaused,
        isReducedRate = isReducedRate,
        backdropBlurDp = currentBlurDp,
        backdropBlurEnabled = backdropAnimationsAllowed && (hasActiveOverlay || !activePageHeroVisible || currentBlurDp > 0.1.dp),
        modifier = Modifier.fillMaxSize(),
        currentTimeFormatted = currentTimeFormatted,
        visibilityMeters = visibilityMeters,
        cloudCoverLow = cloudCoverLow,
        cloudCoverMid = cloudCoverMid,
        cloudCoverHigh = cloudCoverHigh,
        kpIndex = kpIndex,
        auroraBortle4Alert = auroraBortle4Alert,
        isSpaceWeatherLive = isSpaceWeatherLive,
        auroraIntensityOverride = auroraIntensityOverride
    )
}

private fun selectRepresentativeDailySlot(day: DailyForecast): HourlyForecast? {
    val slots = day.hourlyBreakdown
    if (slots.isEmpty()) return null
    val preferredHours = listOf("14h", "15h", "13h", "12h", "14:00", "15:00", "13:00", "12:00")
    for (label in preferredHours) {
        slots.firstOrNull { it.hourLabel.equals(label, ignoreCase = true) }?.let { return it }
    }
    return slots.firstOrNull { it.isDay } ?: slots[slots.size / 2]
}

private fun projectDailyPreviewConditions(
    base: CurrentConditions,
    day: DailyForecast,
    repSlot: HourlyForecast?
): CurrentConditions {
    if (repSlot != null) {
        return fr.meteomeru.app.ui.components.TimeTravelWeatherHelper.projectConditions(base, repSlot)
    }
    val syntheticPrecip = if (day.precipitationSum > 0.0) {
        (day.precipitationSum / 6.0).coerceAtLeast(0.4)
    } else {
        0.0
    }
    return base.copy(
        temperature = day.afternoonTemp,
        apparentTemperature = day.afternoonTemp,
        plateauTemperature = day.afternoonTemp,
        hasLivePlateauProbe = false,
        windSpeed = day.windSpeedMax * 0.7,
        windGusts = maxOf(day.windSpeedMax, day.windGustsMax),
        precipitation = syntheticPrecip,
        weatherCode = day.afternoonCode,
        isDay = true,
        timeFormatted = "2026-06-21T14:00",
        dewPoint = minOf(base.dewPoint, day.afternoonTemp)
    )
}
