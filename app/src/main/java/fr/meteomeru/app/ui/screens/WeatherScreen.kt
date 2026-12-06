package fr.meteomeru.app.ui.screens

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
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
import fr.meteomeru.app.ui.theme.LocalExtendedColors
import fr.meteomeru.app.ui.theme.LocalWeatherUnits
import fr.meteomeru.app.ui.util.IosMotion
import fr.meteomeru.app.ui.util.bounceClick
import fr.meteomeru.app.util.DynamicWeatherIconManager
import fr.meteomeru.app.util.LocationServiceHelper
import fr.meteomeru.app.util.WeatherPreferencesManager
import fr.meteomeru.app.util.WeatherShareHelper
import fr.meteomeru.app.util.WeatherSoundscapeManager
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
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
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
    val dashboardModules by WeatherPreferencesManager.dashboardModulesFlow.collectAsStateWithLifecycle()

    val ext = LocalExtendedColors.current
    val units = LocalWeatherUnits.current
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var showAirQualityDetails by remember { mutableStateOf(false) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var showCityFavoritesDialog by remember { mutableStateOf(false) }
    var easterEggToast by remember { mutableStateOf<String?>(null) }
    var topIconTapCount by remember { mutableIntStateOf(0) }

    // Defer non-critical visual/audio work until after Hero Card commits frame 0
    var isFirstFrameSettled by remember { mutableStateOf(false) }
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

    LaunchedEffect(Unit) {
        viewModel.initCities(context)
        val hasPermission = withContext(Dispatchers.Default) {
            LocationServiceHelper.hasLocationPermission(context)
        }
        viewModel.setGpsPermissionGranted(hasPermission)
        if (hasPermission) {
            delay(450)
            val loc = LocationServiceHelper.getCurrentLocation(context)
            if (loc != null) {
                viewModel.updateGpsLocation(loc)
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
            coroutineScope.launch {
                val loc = LocationServiceHelper.getCurrentLocation(context)
                if (loc != null) {
                    viewModel.updateGpsLocation(loc)
                }
            }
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
    val currentCities by rememberUpdatedState(cities)
    val currentSelectedIndex by rememberUpdatedState(selectedCityIndex)
    val currentGpsPermissionGranted by rememberUpdatedState(isGpsPermissionGranted)

    var activePageSectionIndex by remember { mutableIntStateOf(0) }
    var activePageHeroVisible by remember { mutableStateOf(true) }
    var isNestedGestureActive by remember { mutableStateOf(false) }
    var onActivePageSelectSection by remember { mutableStateOf<(Int) -> Unit>({}) }
    var onActivePageScrollToTop by remember { mutableStateOf<() -> Unit>({}) }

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
                    try {
                        if (pagerState.currentPage != targetIndex || pagerState.currentPageOffsetFraction != 0f) {
                            pagerState.animateScrollToPage(
                                page = targetIndex,
                                animationSpec = IosMotion.PagerSnapSpring
                            )
                        }
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (_: Exception) {
                        if (scrollCoordinator.isCurrent(requestId)) {
                            try { pagerState.scrollToPage(targetIndex) } catch (_: Exception) {}
                        }
                    } finally {
                        if (scrollCoordinator.completeIfCurrent(requestId)) {
                            isProgrammaticScroll = false
                            activeScrollJob = null
                            val latestList = currentCities
                            if (targetIndex in latestList.indices) {
                                lastSyncedCityId = latestList[targetIndex].id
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

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }
            .distinctUntilChanged()
            .collect { settledPage ->
                val list = currentCities
                if (!scrollCoordinator.isProgrammaticScroll &&
                    !isProgrammaticScroll &&
                    activeScrollJob?.isActive != true &&
                    settledPage in list.indices &&
                    settledPage != currentSelectedIndex
                ) {
                    targetCityIndex = settledPage
                    lastSyncedCityId = list[settledPage].id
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

    LaunchedEffect(selectedCityIndex, cities.size, isCitiesInitialized) {
        if (selectedCityIndex !in cities.indices) return@LaunchedEffect
        if (pagerState.isScrollInProgress) {
            snapshotFlow { pagerState.isScrollInProgress }.first { !it }
        }
        if (selectedCityIndex in cities.indices &&
            !scrollCoordinator.isProgrammaticScroll &&
            !isProgrammaticScroll &&
            activeScrollJob?.isActive != true &&
            !pagerState.isScrollInProgress
        ) {
            val targetId = cities.getOrNull(selectedCityIndex)?.id
            val isColdInitialSnap = isCitiesInitialized && !hasAppliedInitialRestore
            val isSameCityIndexShift = targetId != null && targetId == lastSyncedCityId
            if (isCitiesInitialized) {
                hasAppliedInitialRestore = true
            }
            targetCityIndex = selectedCityIndex
            lastSyncedCityId = targetId
            if (pagerState.currentPage != selectedCityIndex || pagerState.settledPage != selectedCityIndex) {
                val requestId = scrollCoordinator.beginRequest(selectedCityIndex)
                isProgrammaticScroll = true
                activeScrollJob = coroutineScope.launch {
                    try {
                        if (isColdInitialSnap || isSameCityIndexShift) {
                            pagerState.scrollToPage(selectedCityIndex)
                        } else {
                            pagerState.animateScrollToPage(
                                page = selectedCityIndex,
                                animationSpec = IosMotion.PagerSnapSpring
                            )
                        }
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (_: Exception) {
                        if (scrollCoordinator.isCurrent(requestId)) {
                            try { pagerState.scrollToPage(selectedCityIndex) } catch (_: Exception) {}
                        }
                    } finally {
                        if (scrollCoordinator.completeIfCurrent(requestId)) {
                            isProgrammaticScroll = false
                            activeScrollJob = null
                        }
                    }
                }
            }
        }
    }

    val visualTabIndex by remember(cities.size) {
        derivedStateOf {
            if (isProgrammaticScroll) {
                targetCityIndex.coerceIn(0, (cities.size - 1).coerceAtLeast(0))
            } else {
                pagerState.settledPage.coerceIn(0, (cities.size - 1).coerceAtLeast(0))
            }
        }
    }

    val isScrollOrSwipeActive by remember {
        derivedStateOf {
            pagerState.isScrollInProgress ||
                showSettingsDialog ||
                showCityFavoritesDialog ||
                showAirQualityDetails
        }
    }

    LaunchedEffect(pagerState.currentPage, pagerState.settledPage) {
        isNestedGestureActive = false
    }

    val activeCity by remember(cities) {
        derivedStateOf {
            val idx = visualTabIndex.coerceIn(0, (cities.size - 1).coerceAtLeast(0))
            cities.getOrNull(idx) ?: CityLocation.MERU
        }
    }
    val currentReport by remember(cityReports, activeCity) {
        derivedStateOf { cityReports[activeCity.id] }
    }

    var lastValidReport by remember { mutableStateOf<MeruWeatherReport?>(null) }
    // Keep background sky gradient smooth during brief loading, while TopAppBar & Share strictly use the active city's report
    val backgroundReport = currentReport?.also { lastValidReport = it } ?: lastValidReport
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
    val settledCity by remember(cities) {
        derivedStateOf {
            val idx = pagerState.settledPage.coerceIn(0, (cities.size - 1).coerceAtLeast(0))
            cities.getOrNull(idx) ?: CityLocation.MERU
        }
    }
    val settledReport by remember(cityReports, settledCity) {
        derivedStateOf { cityReports[settledCity.id] }
    }

    // Sync weather soundscape strictly AFTER pager has settled (never mid-swipe, never on vertical scroll)
    LaunchedEffect(
        isFirstFrameSettled,
        pagerState.settledPage,
        pagerState.isScrollInProgress,
        settledReport?.current?.weatherCode,
        settledReport?.current?.isDay,
        settledReport?.current?.temperature,
        settledReport?.current?.precipitation,
        settledReport?.current?.windSpeed,
        settledReport?.current?.windGusts,
        settledReport?.current?.humidity
    ) {
        if (!isFirstFrameSettled || pagerState.isScrollInProgress) return@LaunchedEffect
        val current = settledReport?.current ?: return@LaunchedEffect
        WeatherSoundscapeManager.updateWeatherContext(
            context = context,
            weatherCode = current.weatherCode,
            isDay = current.isDay,
            temperatureC = current.temperature,
            precipitationMm = current.precipitation,
            windSpeedKmh = current.windSpeed,
            windGustsKmh = current.windGusts,
            humidity = current.humidity
        )
    }

    Box(modifier = modifier.fillMaxSize()) {
        AtmosphereBackgroundLayer(
            displayReport = backgroundReport,
            effects3DEnabled = effects3DEnabled && isFirstFrameSettled,
            isScrollOrSwipeActiveProvider = { isScrollOrSwipeActive || !activePageHeroVisible }
        )

        AnimatedVisibility(
            visible = easterEggToast != null,
            enter = fadeIn() + slideInVertically { -it },
            exit = fadeOut() + slideOutVertically { -it },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 64.dp)
                .zIndex(99f)
        ) {
            Surface(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { easterEggToast = null }
                    .padding(horizontal = 20.dp),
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
        val onRefreshCallback = remember(viewModel) { { viewModel.loadWeather(forceRefresh = true) } }
        val onNestedGestureActiveChangeCallback = remember { { active: Boolean -> isNestedGestureActive = active } }
        val onSelectSectionCallback = remember { { sectionIdx: Int -> onActivePageSelectSection(sectionIdx) } }
        val onScrollToTopCallback = remember { { onActivePageScrollToTop() } }
        val onLogoTapCallback = remember(activeCity.name) {
            {
                topIconTapCount++
                if (topIconTapCount % 4 == 0) {
                    easterEggToast = "✨ Surprise Météo ${activeCity.name} ! Le ciel veille sur vous aujourd'hui 🌈"
                } else {
                    showSettingsDialog = true
                }
            }
        }
        val onShareWeatherCallback: () -> Unit = remember(activeCity, currentReport, units, context, coroutineScope) {
            {
                val reportToShare = currentReport
                if (reportToShare != null) {
                    coroutineScope.launch {
                        val ok = WeatherShareHelper.shareWeatherCard(
                            context = context,
                            city = activeCity,
                            report = reportToShare,
                            units = units
                        )
                        if (!ok) {
                            easterEggToast = "Impossible de préparer le partage pour le moment."
                        }
                    }
                } else {
                    easterEggToast = "Chargement de la météo de ${activeCity.name} en cours…"
                }
                Unit
            }
        }
        val onToggleSoundCallback = remember(context, soundVolume, activeSoundAmbiance) {
            {
                val nowEnabled = WeatherSoundscapeManager.toggleSoundEnabled(context)
                val volPct = (soundVolume * 100).toInt()
                easterEggToast = if (nowEnabled) {
                    "🔊 ${activeSoundAmbiance.emoji} Ambiance : ${activeSoundAmbiance.shortLabel} ($volPct%)"
                } else {
                    "🔇 Ambiance sonore météo coupée"
                }
            }
        }

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = Color.Transparent,
            topBar = {
                WeatherTopAppBar(
                    activeCity = activeCity,
                    displayReport = displayReport,
                    isIconAutoSync = isIconAutoSync,
                    isRefreshing = isRefreshing,
                    isSoundEnabled = isSoundEnabled,
                    activeSoundAmbiance = activeSoundAmbiance,
                    activePageSectionIndexProvider = { activePageSectionIndex },
                    activeIsNightLayout = activeIsNightLayout,
                    showAstroSection = dashboardModules.showAstroSpace,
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
                val horizontalContentPadding = if (maxWidth > 920.dp) (maxWidth - 888.dp) / 2f else 16.dp

                TopHeaderAtmosphericScrim(
                    modifier = Modifier.align(Alignment.TopCenter)
                )

                val iosPagerFling = PagerDefaults.flingBehavior(
                    state = pagerState,
                    pagerSnapDistance = PagerSnapDistance.atMost(1),
                    snapAnimationSpec = IosMotion.PagerSnapSpring
                )

                HorizontalPager(
                    state = pagerState,
                    beyondViewportPageCount = 1,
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
                        ?: (uiState as? WeatherUiState.Error)?.message?.takeIf { pageIndex == selectedCityIndex && pageReport == null }
                    val isCurrentPage = pageIndex == pagerState.currentPage
                    val isPageSettled = pageIndex == pagerState.settledPage && !pagerState.isScrollInProgress
                    val isNetworkFallback = pageCity.id in cityNetworkFallbackIds

                    PullToRefreshBox(
                        isRefreshing = isRefreshing && isCurrentPage,
                        onRefresh = { viewModel.loadWeatherForCity(pageCity, forceRefresh = true) },
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                // GPU-only iOS depth glide during horizontal swipes (0 recompositions, 0 layout passes)
                                val pageOffset = (pagerState.currentPage - pageIndex) + pagerState.currentPageOffsetFraction
                                val absOffset = abs(pageOffset).coerceIn(0f, 1f)
                                if (absOffset > 0.001f) {
                                    val s = 1f - absOffset * 0.028f
                                    scaleX = s
                                    scaleY = s
                                    alpha = 1f - absOffset * 0.14f
                                } else {
                                    scaleX = 1f
                                    scaleY = 1f
                                    alpha = 1f
                                }
                            }
                            .testTag("weather_pull_to_refresh_$pageIndex")
                    ) {
                        if (pageReport != null) {
                            val listState = rememberLazyListState()
                            val hasClimateArchive = pageReport.climateArchive != null
                            val showOfflineCacheBanner = pageReport.isFromCache &&
                                !isRefreshing &&
                                (!isOnline || isNetworkFallback)

                            val bannerOffsets by remember(
                                pageCity.isGps,
                                isGpsPermissionGranted,
                                showOfflineCacheBanner,
                                pageReport.current.isDay
                            ) {
                                derivedStateOf {
                                    val gpsBanner = pageCity.isGps && !isGpsPermissionGranted
                                    val offset = 1 + (if (gpsBanner) 1 else 0) + (if (showOfflineCacheBanner) 1 else 0)
                                    Triple(gpsBanner, offset, !pageReport.current.isDay)
                                }
                            }
                            val (hasGpsBanner, baseOffset, isNightLayout) = bannerOffsets
                            val hasRainNextHour = remember(dashboardModules.showRainNextHour, pageReport.minutely15Rain) {
                                dashboardModules.showRainNextHour &&
                                    RainNextHourAnalyzer.analyze(pageReport.minutely15Rain) != null
                            }
                            val rainOffset = if (hasRainNextHour) 1 else 0
                            val radarOffset = if (dashboardModules.showRadar) 1 else 0
                            val archiveOffset = if (dashboardModules.showClimateArchive && hasClimateArchive) 1 else 0
                            // Section 0 ends after Hourly; Section 1 includes Curves + optional Radar + Daily + optional Archive
                            val graphsIndex = (if (isWideLayout) 4 else 5) + baseOffset + rainOffset
                            val mobilityIndex = graphsIndex + 2 + radarOffset + archiveOffset
                            val homeForestCount = if (dashboardModules.showHomeAndForest) {
                                if (isWideLayout) 1 else 2
                            } else 0
                            val mobilityCount = 3 +
                                (if (dashboardModules.showThermalInversion) 1 else 0) +
                                homeForestCount
                            val astroNightCount = if (dashboardModules.showAstroSpace) {
                                if (isWideLayout) 1 else 2
                            } else 0
                            val airDayCount = (if (isWideLayout) 1 else 2) +
                                (if (dashboardModules.showPollen) 1 else 0)

                            var programmaticTargetSection by remember { mutableStateOf<Int?>(null) }
                            var sectionScrollJob by remember { mutableStateOf<Job?>(null) }

                            val showAstroSection = dashboardModules.showAstroSpace
                            val activeSectionIndex by remember(
                                listState,
                                graphsIndex,
                                mobilityIndex,
                                mobilityCount,
                                astroNightCount,
                                airDayCount,
                                isNightLayout,
                                showAstroSection,
                                isWideLayout
                            ) {
                                derivedStateOf {
                                    val lockedTarget = programmaticTargetSection
                                    val maxSection = if (showAstroSection) 4 else 3
                                    if (lockedTarget != null) {
                                        lockedTarget.coerceIn(0, maxSection)
                                    } else {
                                        val effectiveIdx = listState.firstVisibleItemIndex
                                        if (!showAstroSection) {
                                            val airStart = mobilityIndex + mobilityCount
                                            when {
                                                effectiveIdx < graphsIndex -> 0
                                                effectiveIdx < mobilityIndex -> 1
                                                effectiveIdx < airStart -> 2
                                                else -> 3
                                            }
                                        } else if (isNightLayout) {
                                            val astroStart = mobilityIndex + mobilityCount
                                            val airStart = astroStart + astroNightCount
                                            when {
                                                effectiveIdx < graphsIndex -> 0
                                                effectiveIdx < mobilityIndex -> 1
                                                effectiveIdx < astroStart -> 2
                                                effectiveIdx < airStart -> 3
                                                else -> 4
                                            }
                                        } else {
                                            val airStart = mobilityIndex + mobilityCount
                                            val astroStart = airStart + airDayCount
                                            when {
                                                effectiveIdx < graphsIndex -> 0
                                                effectiveIdx < mobilityIndex -> 1
                                                effectiveIdx < airStart -> 2
                                                effectiveIdx < astroStart -> 3
                                                else -> 4
                                            }
                                        }
                                    }
                                }
                            }

                            LaunchedEffect(isCurrentPage, activeSectionIndex) {
                                if (isCurrentPage) activePageSectionIndex = activeSectionIndex
                            }

                            val handleSelectSection: (Int) -> Unit = remember(
                                listState,
                                graphsIndex,
                                mobilityIndex,
                                mobilityCount,
                                astroNightCount,
                                airDayCount,
                                isNightLayout,
                                showAstroSection,
                                isWideLayout,
                                coroutineScope
                            ) {
                                { rawSectionIdx ->
                                    val maxSection = if (showAstroSection) 4 else 3
                                    val clampedRaw = rawSectionIdx.coerceIn(0, maxSection)
                                    // 1-tap scroll-to-top when tapping the already-active section pill
                                    val sectionIdx = if (clampedRaw == activeSectionIndex && clampedRaw != 0) 0 else clampedRaw
                                    sectionScrollJob?.cancel()
                                    programmaticTargetSection = sectionIdx
                                    activePageSectionIndex = sectionIdx
                                    val targetItem = when (sectionIdx) {
                                        0 -> 0
                                        1 -> graphsIndex
                                        2 -> mobilityIndex
                                        3 -> mobilityIndex + mobilityCount
                                        else -> if (isNightLayout) {
                                            mobilityIndex + mobilityCount + astroNightCount
                                        } else {
                                            mobilityIndex + mobilityCount + airDayCount
                                        }
                                    }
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
                                            programmaticTargetSection = null
                                        }
                                    }
                                }
                            }

                            val handleScrollToTop: () -> Unit = remember(handleSelectSection) {
                                { handleSelectSection(0) }
                            }

                            LaunchedEffect(isCurrentPage, handleSelectSection, handleScrollToTop) {
                                if (isCurrentPage) {
                                    onActivePageSelectSection = handleSelectSection
                                    onActivePageScrollToTop = handleScrollToTop
                                }
                            }

                            // Exact LTPO viewport visibility check for the Hero Card
                            val isHeroCardVisible by remember(listState, pageCity.id, baseOffset) {
                                derivedStateOf {
                                    val visible = listState.layoutInfo.visibleItemsInfo
                                    if (visible.isEmpty()) {
                                        listState.firstVisibleItemIndex <= 3 + baseOffset
                                    } else {
                                        val heroKey = "${pageCity.id}_hero_card"
                                        val heroWideKey = "${pageCity.id}_hero_briefing_wide"
                                        visible.any { it.key == heroKey || it.key == heroWideKey }
                                    }
                                }
                            }

                            LaunchedEffect(isCurrentPage, isHeroCardVisible) {
                                if (isCurrentPage) activePageHeroVisible = isHeroCardVisible
                            }

                            LazyColumn(
                                state = listState,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .navigationBarsPadding()
                                    .testTag("weather_scroll_column_$pageIndex"),
                                contentPadding = PaddingValues(
                                    start = horizontalContentPadding,
                                    end = horizontalContentPadding,
                                    top = 8.dp,
                                    bottom = 28.dp
                                ),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                item(key = "${pageCity.id}_city_tab_bar", contentType = "city_tab_bar") {
                                    CityTabBar(
                                        cities = cities,
                                        selectedCityIndex = visualTabIndex,
                                        onSelectCity = onSelectCityAction,
                                        onOpenCityManager = onOpenCityManagerCallback,
                                        isCompact = false,
                                        enableTestTags = isCurrentPage,
                                        livePageOffsetProvider = {
                                            pagerState.currentPage + pagerState.currentPageOffsetFraction
                                        }
                                    )
                                }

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
                                            }
                                        )
                                    }
                                }

                                weatherDashboardItems(
                                    city = pageCity,
                                    report = pageReport,
                                    isOnline = isOnline,
                                    showOfflineCacheBanner = showOfflineCacheBanner,
                                    isWideLayout = isWideLayout,
                                    isPageSettled = isPageSettled,
                                    selectedSource = selectedSource,
                                    effects3DEnabled = effects3DEnabled && isFirstFrameSettled,
                                    freezeHeroMotion = !isPageSettled || !isHeroCardVisible || isScrollOrSwipeActive,
                                    modulesConfig = dashboardModules,
                                    modelComparison = modelComparisons[pageCity.id],
                                    isLoadingComparison = isLoadingComparison,
                                    onRequestCompare = { viewModel.loadModelComparison(pageCity) },
                                    onSelectSource = onSelectSourceCallback,
                                    onOpenAirQuality = onOpenAirQualityCallback,
                                    onOpenSettings = onOpenSettingsCallback,
                                    onNestedGestureActiveChange = onNestedGestureActiveChangeCallback
                                )
                            }
                        } else {
                            LaunchedEffect(isCurrentPage) {
                                if (isCurrentPage) activePageHeroVisible = true
                            }
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .navigationBarsPadding(),
                                contentPadding = PaddingValues(
                                    start = horizontalContentPadding,
                                    end = horizontalContentPadding,
                                    top = 8.dp,
                                    bottom = 28.dp
                                ),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                item(key = "${pageCity.id}_city_tab_bar_empty", contentType = "city_tab_bar") {
                                    CityTabBar(
                                        cities = cities,
                                        selectedCityIndex = visualTabIndex,
                                        onSelectCity = onSelectCityAction,
                                        onOpenCityManager = onOpenCityManagerCallback,
                                        isCompact = false,
                                        enableTestTags = isCurrentPage,
                                        livePageOffsetProvider = {
                                            pagerState.currentPage + pagerState.currentPageOffsetFraction
                                        }
                                    )
                                }
                                item(key = "${pageCity.id}_loading_or_error", contentType = "loading_or_error") {
                                    if (pageError != null) {
                                        ErrorCityCard(
                                            cityName = pageCity.name,
                                            message = pageError,
                                            onRetry = { viewModel.loadWeatherForCity(pageCity, forceRefresh = true) }
                                        )
                                    } else {
                                        LoadingCityCard(cityName = pageCity.name)
                                    }
                                }
                            }
                        }
                    }
                }

                // Discreet one-handed iOS floating "Back to top" button when scrolled past Hero Card
                val showBackToTop by remember {
                    derivedStateOf {
                        !activePageHeroVisible &&
                            !showSettingsDialog &&
                            !showCityFavoritesDialog &&
                            !showAirQualityDetails
                    }
                }
                val fabHaptic = LocalHapticFeedback.current
                AnimatedVisibility(
                    visible = showBackToTop,
                    enter = fadeIn(animationSpec = tween(180)) + scaleIn(
                        initialScale = 0.82f,
                        animationSpec = IosMotion.SnappyFloatSpring
                    ),
                    exit = fadeOut(animationSpec = tween(140)) + scaleOut(
                        targetScale = 0.82f,
                        animationSpec = IosMotion.SnappyFloatSpring
                    ),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .navigationBarsPadding()
                        .padding(end = 16.dp, bottom = 18.dp)
                        .zIndex(20f)
                ) {
                    Surface(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .bounceClick(pressedScale = 0.94f) {
                                fabHaptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onScrollToTopCallback()
                            }
                            .testTag("scroll_to_top_fab"),
                        shape = CircleShape,
                        color = ext.dialogBackground.copy(alpha = 0.92f),
                        border = BorderStroke(1.dp, ext.accentCyan.copy(alpha = 0.45f)),
                        shadowElevation = 6.dp
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.KeyboardArrowUp,
                                contentDescription = "Remonter en haut de la page",
                                tint = ext.accentCyan,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                }
            }

            if (showAirQualityDetails) {
                val reportForAqi = currentReport
                if (reportForAqi != null) {
                    AirQualityDetailDialog(
                        airQuality = reportForAqi.airQuality,
                        cityName = reportForAqi.cityName,
                        onDismiss = { showAirQualityDetails = false }
                    )
                }
            }

            if (showSettingsDialog) {
                SettingsDialog(
                    onDismiss = { showSettingsDialog = false },
                    onClearCache = { viewModel.clearCacheAndRefresh() },
                    effects3DEnabled = effects3DEnabled,
                    onToggleEffects3D = { viewModel.toggleEffects3D(it, context) },
                    currentWeatherCode = displayReport?.current?.weatherCode ?: 1,
                    currentIsDay = displayReport?.current?.isDay ?: true,
                    activeCity = activeCity,
                    selectedSource = selectedSource
                )
            }

            if (showCityFavoritesDialog) {
                CityFavoritesDialog(
                    cities = cities,
                    selectedCityIndex = targetCityIndex,
                    cityReports = cityReports,
                    onSelectCity = { idx -> onSelectCityAction(idx) },
                    onAddCity = { newCity -> viewModel.addFavoriteCity(newCity, context) },
                    onRemoveCity = { cityId -> viewModel.removeFavoriteCity(cityId, context) },
                    onMoveCity = { from, to -> viewModel.moveFavoriteCity(from, to, context) },
                    onDismiss = { showCityFavoritesDialog = false }
                )
            }
        }
    }
}
