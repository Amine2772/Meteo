package fr.meteomeru.app.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import fr.meteomeru.app.data.api.MeteoFranceVigilanceService
import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.data.model.CurrentConditions
import fr.meteomeru.app.data.model.DailyForecast
import fr.meteomeru.app.data.model.MeruWeatherReport
import fr.meteomeru.app.data.model.ModelConsensusSummary
import fr.meteomeru.app.data.model.WeatherSource
import fr.meteomeru.app.ui.components.GpsPermissionCard
import fr.meteomeru.app.ui.components.RainNextHourAnalyzer
import fr.meteomeru.app.ui.util.IosMotion
import fr.meteomeru.app.util.DashboardModulesConfig
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.abs

@Stable
internal class ActivePageActionRefs {
    var selectSection: (Int) -> Unit = {}
    var scrollToTop: () -> Unit = {}
}

@Composable
internal fun WeatherCityPage(
    pageIndex: Int,
    pageCity: CityLocation,
    pageReport: MeruWeatherReport?,
    pageError: String?,
    isNetworkFallback: Boolean,
    isOnline: Boolean,
    isRefreshing: Boolean,
    isWideLayout: Boolean,
    horizontalContentPadding: Dp,
    horizontalSafeInsets: WindowInsets,
    topContentPadding: Dp = 4.dp,
    selectedSource: WeatherSource,
    effects3DEnabled: Boolean,
    isFirstFrameSettled: Boolean,
    dashboardModules: DashboardModulesConfig,
    modelComparison: ModelConsensusSummary?,
    isLoadingComparison: Boolean,
    isGpsPermissionGranted: Boolean,
    isGpsPermanentlyDenied: Boolean,
    isPagerScrolling: Boolean,
    isAnyOverlayOpen: Boolean,
    isActivePage: Boolean,
    timeTravelHourIndex: Int?,
    previewDailyLabel: String? = null,
    effectiveBackgroundCurrent: CurrentConditions?,
    pagerState: PagerState,
    pendingSectionJump: Pair<String, Int>? = null,
    onConsumePendingSectionJump: () -> Unit = {},
    activePageActionRefs: ActivePageActionRefs,
    activePageSectionPosReader: MutableState<(() -> Float?)?>,
    onActiveSectionChanged: (Int, Boolean) -> Unit,
    onCityBarVisibilityChanged: (Boolean) -> Unit = {},
    onRequestLocationPermission: () -> Unit,
    onSelectTimeTravelIndex: (Int?) -> Unit,
    onPreviewDayIn3D: ((DailyForecast, Int) -> Unit)? = null,
    onExitTimeTravelPreview: (() -> Unit)? = null,
    onRequestCompare: () -> Unit,
    onRefresh: () -> Unit,
    onRetry: () -> Unit,
    onSelectSource: (WeatherSource) -> Unit,
    onOpenAirQuality: () -> Unit,
    onOpenSettings: () -> Unit,
    onNestedGestureActiveChange: (Boolean) -> Unit
) {
    val context = LocalContext.current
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
            val cityBarVis = pageReport == null || (listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset <= 36)
            (sec shl 3) or (if (isCurrent) 4 else 0) or (if (heroVis) 2 else 0) or (if (cityBarVis) 1 else 0)
        }
            .distinctUntilChanged()
            .collect { packed ->
                val isCurrent = (packed and 4) != 0
                val sec = packed ushr 3
                val heroVis = (packed and 2) != 0
                val cityBarVis = (packed and 1) != 0
                pageSectionIdx = sec
                isPageHeroVisible = heroVis
                if (isCurrent) {
                    onActiveSectionChanged(sec, heroVis)
                    onCityBarVisibilityChanged(cityBarVis)
                }
            }
    }

    val pageScope = rememberCoroutineScope()
    val sectionScrollGenRef = remember { IntArray(1) }
    val scrollToSection: (Int) -> Unit = remember(
        listState,
        sectionLayout,
        pageScope
    ) {
        { rawSectionIdx ->
            val sectionIdx = rawSectionIdx.coerceIn(0, sectionLayout.maxSectionIndex)
            val myGen = ++sectionScrollGenRef[0]
            sectionScrollJob?.cancel()
            programmaticTargetSection = sectionIdx
            pageSectionIdx = sectionIdx
            onActiveSectionChanged(sectionIdx, isPageHeroVisible)
            val targetItem = sectionLayout.targetItemForSection(sectionIdx)
            sectionScrollJob = pageScope.launch {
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

    val handleSelectSection: (Int) -> Unit = remember(
        listState,
        sectionLayout,
        scrollToSection
    ) {
        { rawSectionIdx ->
            val clampedRaw = rawSectionIdx.coerceIn(0, sectionLayout.maxSectionIndex)
            // 1-tap smooth scroll-to-top when tapping the already-active section pill
            // (including tapping section 0 while scrolled partway down within section 0)
            val isScrolledDown = listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0
            val sectionIdx = if (clampedRaw == pageSectionIdx && (clampedRaw != 0 || isScrolledDown)) 0 else clampedRaw
            scrollToSection(sectionIdx)
        }
    }

    LaunchedEffect(pendingSectionJump, pageCity.id, pageReport != null, isActivePage, scrollToSection) {
        val jump = pendingSectionJump ?: return@LaunchedEffect
        if (!isActivePage || jump.first != pageCity.id || pageReport == null) return@LaunchedEffect
        scrollToSection(jump.second)
        onConsumePendingSectionJump()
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
                    activePageActionRefs.selectSection = handleSelectSection
                    activePageActionRefs.scrollToTop = handleScrollToTop
                    activePageSectionPosReader.value = continuousSectionReader
                }
            }
    }

    val pageEffects3D = effects3DEnabled && isFirstFrameSettled
    val pageSettledProvider = remember { { isPageSettled } }
    val pageFreezeHeroProvider = remember(isPagerScrolling, isAnyOverlayOpen) {
        {
            !isPageSettled ||
                !isPageHeroVisible ||
                isPagerScrolling ||
                isAnyOverlayOpen
        }
    }

    val pageIsFrenchCity = remember(pageCity) {
        MeteoFranceVigilanceService.resolveDepartmentCode(pageCity) != null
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
            top = topContentPadding,
            bottom = navBarBottomPadding + 28.dp
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (pageReport != null) {
            if (hasGpsBanner) {
                item(key = "${pageCity.id}_gps_permission", contentType = "gps_permission") {
                    GpsPermissionCard(
                        onRequestPermission = onRequestLocationPermission,
                        isPermanentlyDenied = isGpsPermanentlyDenied,
                        onOpenAppSettings = {
                            fr.meteomeru.app.util.runSuspendQuietly {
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
                isOnline = isOnline,
                showOfflineCacheBanner = showOfflineCacheBanner,
                isWideLayout = isWideLayout,
                hasRainNextHourPrecomputed = hasRainNextHour,
                isFrenchCityPrecomputed = pageIsFrenchCity,
                isGpsPermissionGranted = isGpsPermissionGranted,
                timeTravelHourIndex = if (isActivePage) timeTravelHourIndex else null,
                previewDailyLabel = if (isActivePage) previewDailyLabel else null,
                projectedHeroConditionsPrecomputed = if (isActivePage && (timeTravelHourIndex != null || previewDailyLabel != null)) effectiveBackgroundCurrent else null,
                onSelectTimeTravelIndex = onSelectTimeTravelIndex,
                onPreviewDayIn3D = onPreviewDayIn3D,
                onExitTimeTravelPreview = onExitTimeTravelPreview,
                isPageSettledProvider = pageSettledProvider,
                selectedSource = selectedSource,
                effects3DEnabled = pageEffects3D,
                freezeHeroMotionProvider = pageFreezeHeroProvider,
                modulesConfig = dashboardModules,
                modelComparison = modelComparison,
                isLoadingComparison = isLoadingComparison,
                onRequestCompare = onRequestCompare,
                onRefresh = onRefresh,
                onSelectSource = onSelectSource,
                onOpenAirQuality = onOpenAirQuality,
                onOpenSettings = onOpenSettings,
                onNestedGestureActiveChange = onNestedGestureActiveChange
            )
        } else {
            item(key = "${pageCity.id}_loading_or_error", contentType = "loading_or_error") {
                if (pageError != null) {
                    ErrorCityCard(
                        cityName = pageCity.localizedDisplayName(),
                        message = pageError,
                        onRetry = onRetry
                    )
                } else {
                    LoadingCityCard(cityName = pageCity.localizedDisplayName())
                }
            }
        }
    }
}
