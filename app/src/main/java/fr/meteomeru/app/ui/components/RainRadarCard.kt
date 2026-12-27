package fr.meteomeru.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.meteomeru.app.data.api.RadarMapLayer
import fr.meteomeru.app.data.api.RainRadarTimeline
import fr.meteomeru.app.data.api.RainViewerService
import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.data.model.MinutelyRainSlot
import fr.meteomeru.app.data.repository.WeatherReportAssembler
import fr.meteomeru.app.ui.components.radar.FullscreenRainRadarDialog
import fr.meteomeru.app.ui.components.radar.RADAR_INTENSITY_BRUSH
import fr.meteomeru.app.ui.components.radar.RadarIntensityLegend
import fr.meteomeru.app.ui.components.radar.RadarLayerSwitcher
import fr.meteomeru.app.ui.components.radar.RadarTimelineTrackOverlay
import fr.meteomeru.app.ui.components.radar.RadarWindFlowOverlay
import fr.meteomeru.app.ui.components.radar.RainRadarTileController
import fr.meteomeru.app.ui.components.radar.WIND_FLOW_DEFAULT_ON_KMH
import fr.meteomeru.app.ui.components.radar.computeNextDoubleTapZoom
import fr.meteomeru.app.ui.components.radar.drawRadarTileLayers
import fr.meteomeru.app.ui.components.radar.formatRadarFrameTimeLabel
import fr.meteomeru.app.ui.components.radar.rememberRadarCrossfade
import fr.meteomeru.app.ui.components.radar.rememberRadarTileCropCache
import fr.meteomeru.app.ui.theme.LocalExtendedColors
import fr.meteomeru.app.ui.theme.WeatherCyan
import fr.meteomeru.app.ui.theme.isExpertTerminology
import fr.meteomeru.app.ui.theme.term
import fr.meteomeru.app.ui.util.SpatialMorphMath
import fr.meteomeru.app.ui.util.bounceClick
import fr.meteomeru.app.ui.util.liquidGlassCard
import fr.meteomeru.app.ui.util.rememberAreAnimationsAllowed
import fr.meteomeru.app.util.AppStrings
import fr.meteomeru.app.util.isEnglish
import fr.meteomeru.app.util.tr
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import fr.meteomeru.app.util.DateFormatCache
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Interactive Live Rain Radar & Satellite Map Card powered by RainViewer API, EUMETSAT IR 6-step WMS loop
 * (with NASA GIBS MODIS live fallback outside coverage), and keyless ArcGIS Canvas basemap & reference label tiles.
 */
@Composable
fun RainRadarCard(
    city: CityLocation,
    timezoneId: String = "Europe/Paris",
    isActivePage: Boolean = true,
    minutely15Rain: List<MinutelyRainSlot> = emptyList(),
    currentPrecipMm: Double = 0.0,
    onInteractionActiveChange: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
    windSpeedKmh: Double = 0.0,
    windDirectionDeg: Int = 0
) {
    val ext = LocalExtendedColors.current
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val latestOnInteractionChange by rememberUpdatedState(onInteractionActiveChange)

    var timeline by remember { mutableStateOf<RainRadarTimeline?>(null) }
    var isLoadingTimeline by remember { mutableStateOf(true) }
    var hasTimelineError by remember { mutableStateOf(false) }

    var selectedLayer by remember { mutableStateOf(RadarMapLayer.RAIN_RADAR) }
    var frameIndex by remember { mutableIntStateOf(0) }
    var satFrameIndex by remember { mutableIntStateOf(5) }
    var isPlaying by remember { mutableStateOf(true) }
    var isFastPlayback by remember { mutableStateOf(false) }
    var zoom by remember { mutableIntStateOf(RainViewerService.DEFAULT_MAP_ZOOM) }
    val panOffsetX = remember(city.id) { Animatable(0f) }
    val panOffsetY = remember(city.id) { Animatable(0f) }
    val panSpring = remember { spring<Float>(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow) }
    var showWindFlow by remember(city.id) { mutableStateOf(windSpeedKmh >= WIND_FLOW_DEFAULT_ON_KMH) }
    var showFullscreen by remember(city.id) { mutableStateOf(false) }
    val radarCardBoundsRef = remember(city.id) { arrayOfNulls<Rect>(1) }
    val radarContainerSizeRef = remember(city.id) { arrayOf(IntSize.Zero) }

    val isEn = isEnglish()
    val arrivalBadge = remember(minutely15Rain, currentPrecipMm, isEn) {
        computeRadarArrivalBadge(minutely15Rain, currentPrecipMm)
    }
    val isEumetsat = remember(city.latitude, city.longitude) {
        RainViewerService.isWithinEumetsatCoverage(city.latitude, city.longitude)
    }
    val satBucket15m = System.currentTimeMillis() / (15L * 60_000L)
    val satelliteTimeline = remember(satBucket15m, isEumetsat) {
        if (isEumetsat) RainViewerService.buildEumetsatTimeline() else emptyList()
    }

    val wantsRadar = selectedLayer == RadarMapLayer.RAIN_RADAR || selectedLayer == RadarMapLayer.HYBRID
    val wantsSatellite = selectedLayer == RadarMapLayer.SATELLITE_IR || selectedLayer == RadarMapLayer.HYBRID

    val currentTimeline = timeline
    val activeFrame = currentTimeline?.frames?.getOrNull(frameIndex)

    // In HYBRID mode, sync the EUMETSAT IR frame to the closest timestamp of the active RainViewer frame
    val effectiveSatFrameIndex = remember(selectedLayer, activeFrame, satFrameIndex, satelliteTimeline) {
        if (satelliteTimeline.isEmpty()) 0
        else if (selectedLayer == RadarMapLayer.HYBRID && activeFrame != null) {
            satelliteTimeline.indices.minByOrNull { idx ->
                abs(satelliteTimeline[idx].timestampSec - activeFrame.timestampSec)
            } ?: satelliteTimeline.lastIndex
        } else {
            satFrameIndex.coerceIn(0, satelliteTimeline.lastIndex)
        }
    }
    val activeSatFrame = if (isEumetsat) satelliteTimeline.getOrNull(effectiveSatFrameIndex) else null

    DisposableEffect(city.id) {
        onDispose { latestOnInteractionChange(false) }
    }

    val loadedTiles = remember(city.id) { mutableStateMapOf<String, ImageBitmap>() }
    DisposableEffect(city.id) {
        onDispose { loadedTiles.clear() }
    }

    // Pause animation automatically when backgrounded, in Power Save Mode, or with animations disabled
    val areAnimationsAllowed = rememberAreAnimationsAllowed()

    val activeFrameTimestampSec = if (selectedLayer == RadarMapLayer.SATELLITE_IR) {
        activeSatFrame?.timestampSec
    } else {
        activeFrame?.timestampSec
    }
    val timelineNowSec = remember(currentTimeline?.fetchedAtMs, activeFrameTimestampSec) {
        System.currentTimeMillis() / 1000L
    }
    val timelineSyncState = remember(activeFrameTimestampSec, timelineNowSec, minutely15Rain, currentPrecipMm, isEn) {
        computeRadarTimelineSyncState(
            activeFrameTimestampSec = activeFrameTimestampSec,
            nowSec = timelineNowSec,
            minutely15Rain = minutely15Rain,
            currentPrecipMm = currentPrecipMm
        )
    }
    val activeFrameTimestamps = remember(selectedLayer, satelliteTimeline, currentTimeline) {
        if (selectedLayer == RadarMapLayer.SATELLITE_IR) {
            satelliteTimeline.map { it.timestampSec }
        } else {
            currentTimeline?.frames?.map { it.timestampSec }.orEmpty()
        }
    }

    val radarCrossfade = rememberRadarCrossfade(
        targetKey = if (wantsRadar) activeFrame?.path else null,
        enabled = areAnimationsAllowed && !showFullscreen,
        durationMs = if (isFastPlayback) 300 else 600
    )
    val satCrossfade = rememberRadarCrossfade(
        targetKey = if (wantsSatellite && isEumetsat) activeSatFrame?.isoUtc else null,
        enabled = areAnimationsAllowed && !showFullscreen,
        durationMs = if (isFastPlayback) 460 else 860
    )

    // Fetch RainViewer timeline strictly when this page is active & settled
    LaunchedEffect(isActivePage) {
        if (!isActivePage) return@LaunchedEffect
        val existing = timeline
        val isStale = existing != null && (System.currentTimeMillis() - existing.fetchedAtMs) > 6L * 60_000L
        if (existing != null && !isStale) return@LaunchedEffect
        if (existing == null) {
            isLoadingTimeline = true
            hasTimelineError = false
        }
        val fetched = RainViewerService.fetchTimeline(forceRefresh = isStale)
        if (fetched != null) {
            timeline = fetched
            hasTimelineError = false
            frameIndex = fetched.nowIndex.coerceIn(0, (fetched.frames.size - 1).coerceAtLeast(0))
        } else if (existing == null) {
            hasTimelineError = true
        }
        isLoadingTimeline = false
    }

    // Compute 3x3 slippy tile grid centered on city
    val (centerTileX, centerTileY, fracPair) = remember(city.latitude, city.longitude, zoom) {
        RainViewerService.tileCenterAndFraction(city.latitude, city.longitude, zoom)
    }
    val (fracX, fracY) = fracPair

    // Fetch basemap & reference label tiles strictly when active & not occluded by fullscreen
    LaunchedEffect(isActivePage, showFullscreen, centerTileX, centerTileY, zoom, ext.isDark) {
        if (!isActivePage || showFullscreen) {
            if (loadedTiles.isNotEmpty()) loadedTiles.clear()
            return@LaunchedEffect
        }
        RainRadarTileController.loadBasemapAndLabelTiles(
            targetTiles = loadedTiles,
            centerTileX = centerTileX,
            centerTileY = centerTileY,
            zoom = zoom,
            isDark = ext.isDark,
            gridRadius = 1,
            noStore = city.isGps
        )
    }

    // Preload radar precipitation tiles (RAIN_RADAR & HYBRID)
    LaunchedEffect(isActivePage, showFullscreen, currentTimeline, frameIndex, centerTileX, centerTileY, zoom, wantsRadar) {
        if (!isActivePage || showFullscreen) return@LaunchedEffect
        RainRadarTileController.loadRadarTiles(
            targetTiles = loadedTiles,
            timeline = currentTimeline,
            frameIndex = frameIndex,
            centerTileX = centerTileX,
            centerTileY = centerTileY,
            zoom = zoom,
            gridRadius = 1,
            wantsRadar = wantsRadar,
            noStore = city.isGps
        )
    }

    // Independent Satellite IR loading (SATELLITE_IR & HYBRID) with 6-step EUMETSAT timeline
    LaunchedEffect(
        isActivePage, showFullscreen, centerTileX, centerTileY, zoom, wantsSatellite,
        city.latitude, city.longitude, effectiveSatFrameIndex, satelliteTimeline, isEumetsat
    ) {
        if (!isActivePage || showFullscreen) return@LaunchedEffect
        RainRadarTileController.loadSatelliteTiles(
            targetTiles = loadedTiles,
            satelliteTimeline = satelliteTimeline,
            satFrameIndex = effectiveSatFrameIndex,
            isEumetsat = isEumetsat,
            centerTileX = centerTileX,
            centerTileY = centerTileY,
            zoom = zoom,
            latitude = city.latitude,
            longitude = city.longitude,
            gridRadius = 1,
            wantsSatellite = wantsSatellite,
            noStore = city.isGps
        )
    }

    // Smooth playback loop across RainViewer frames (RAIN_RADAR & HYBRID) or EUMETSAT 6-step IR loop (SATELLITE_IR)
    LaunchedEffect(isPlaying, isFastPlayback, isActivePage, areAnimationsAllowed, currentTimeline, satelliteTimeline, selectedLayer, isEumetsat) {
        if (!isPlaying || !isActivePage || !areAnimationsAllowed) return@LaunchedEffect
        val isSatOnly = selectedLayer == RadarMapLayer.SATELLITE_IR
        if (isSatOnly) {
            if (!isEumetsat || satelliteTimeline.size <= 1) return@LaunchedEffect
            val stepDelayMs = if (isFastPlayback) 520L else 950L
            val lastFrameDelayMs = if (isFastPlayback) 1100L else 1700L
            while (true) {
                val isLast = satFrameIndex >= satelliteTimeline.lastIndex
                delay(if (isLast) lastFrameDelayMs else stepDelayMs)
                satFrameIndex = (satFrameIndex + 1) % satelliteTimeline.size
            }
        } else {
            val tl = currentTimeline ?: return@LaunchedEffect
            if (tl.frames.size <= 1) return@LaunchedEffect
            val stepDelayMs = if (isFastPlayback) 340L else 680L
            val lastFrameDelayMs = if (isFastPlayback) 900L else 1400L
            while (true) {
                val isLast = frameIndex == tl.frames.lastIndex
                delay(if (isLast) lastFrameDelayMs else stepDelayMs)
                frameIndex = (frameIndex + 1) % tl.frames.size
            }
        }
    }

    val frameTimeFormatter = remember(city, timezoneId, isEn) {
        val tz = WeatherReportAssembler.resolveCityTimeZone(city, timezoneId)
        DateFormatCache.get("HH:mm", AppStrings.locale, tz.id)
    }

    val isExpert = isExpertTerminology()
    val frameTimeLabel = remember(activeFrame, currentTimeline, activeSatFrame, frameTimeFormatter, isEn, selectedLayer, isEumetsat, isExpert) {
        formatRadarFrameTimeLabel(
            selectedLayer = selectedLayer,
            activeFrame = activeFrame,
            currentTimeline = currentTimeline,
            activeSatFrame = activeSatFrame,
            isEumetsat = isEumetsat,
            formatter = frameTimeFormatter,
            isExpert = isExpert
        )
    }

    val cardBg = ext.cardBackground
    val cardBorder = ext.cardBorder
    val accentCyan = ext.accentCyan
    val accentAmber = ext.accentAmber

    Box(
        modifier = modifier
            .fillMaxWidth()
            .onGloballyPositioned { coords ->
                if (coords.isAttached) {
                    radarCardBoundsRef[0] = coords.boundsInRoot()
                    radarContainerSizeRef[0] = coords.findRootCoordinates().size
                }
            }
            .liquidGlassCard(
                backgroundColor = cardBg,
                borderColor = cardBorder,
                isDark = ext.isDark,
                cornerRadius = 22.dp
            )
            .testTag("rain_radar_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(accentCyan.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Radar,
                            contentDescription = tr("Radar précipitations", "Precipitation radar"),
                            tint = accentCyan,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = tr("Radar Pluie en Direct", "Live Rain Radar"),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp
                            ),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = when (selectedLayer) {
                                RadarMapLayer.HYBRID -> tr("Hybride Radar + Satellite • ${city.localizedDisplayName()}", "Hybrid Radar + Satellite • ${city.localizedDisplayName()}")
                                RadarMapLayer.SATELLITE_IR -> term(
                                    "Nuages (satellite) • ${city.localizedDisplayName()}",
                                    "Clouds (satellite) • ${city.localizedDisplayName()}",
                                    "Satellite IR • ${city.localizedDisplayName()}",
                                    "Satellite IR • ${city.localizedDisplayName()}"
                                )
                                RadarMapLayer.RAIN_RADAR -> tr("Précipitations RainViewer • ${city.localizedDisplayName()}", "RainViewer precipitation • ${city.localizedDisplayName()}")
                            },
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Live / Timestamp Badge (tap to jump instantly back to latest frame)
                val isNowcast = activeFrame?.isNowcast == true
                Box(
                    modifier = Modifier
                        .heightIn(min = 44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .bounceClick(pressedScale = 0.95f) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            if (selectedLayer == RadarMapLayer.SATELLITE_IR) {
                                if (satelliteTimeline.isNotEmpty()) satFrameIndex = satelliteTimeline.lastIndex
                            } else {
                                currentTimeline?.let { tl ->
                                    if (tl.frames.isNotEmpty()) frameIndex = tl.nowIndex.coerceIn(0, tl.frames.lastIndex)
                                }
                            }
                        }
                        .testTag("radar_live_badge"),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (isNowcast) accentAmber.copy(alpha = 0.20f)
                                else accentCyan.copy(alpha = 0.18f)
                            )
                            .border(
                                1.dp,
                                if (isNowcast) accentAmber.copy(alpha = 0.55f) else accentCyan.copy(alpha = 0.45f),
                                RoundedCornerShape(10.dp)
                            )
                            .padding(horizontal = 9.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = frameTimeLabel,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.5.sp
                            ),
                            color = if (isNowcast) accentAmber else accentCyan,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Interactive Slippy Map Viewport
            val isPanned = abs(panOffsetX.value) > 4f || abs(panOffsetY.value) > 4f
            val radarViewportDesc = when (selectedLayer) {
                RadarMapLayer.HYBRID -> tr(
                    "Carte radar pluie et nuages pour ${city.localizedDisplayName()}, zoom $zoom. Glisser pour déplacer, double-toucher pour zoomer.",
                    "Rain and cloud radar map for ${city.localizedDisplayName()}, zoom $zoom. Drag to pan, double-tap to zoom."
                )
                RadarMapLayer.SATELLITE_IR -> tr(
                    "Carte satellite des nuages pour ${city.localizedDisplayName()}, zoom $zoom. Glisser pour déplacer, double-toucher pour zoomer.",
                    "Satellite cloud map for ${city.localizedDisplayName()}, zoom $zoom. Drag to pan, double-tap to zoom."
                )
                RadarMapLayer.RAIN_RADAR -> tr(
                    "Carte radar des précipitations pour ${city.localizedDisplayName()}, zoom $zoom. Glisser pour déplacer, double-toucher pour zoomer.",
                    "Precipitation radar map for ${city.localizedDisplayName()}, zoom $zoom. Drag to pan, double-tap to zoom."
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(235.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(if (ext.isDark) Color(0xFF0A1424) else Color(0xFFDDE8F4))
                    .border(1.dp, ext.cardBorder, RoundedCornerShape(18.dp))
                    .semantics {
                        contentDescription = radarViewportDesc
                    }
                    .pointerInput(city.id) {
                        detectTapGestures(
                            onDoubleTap = { tapOffset ->
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                val nextZoom = computeNextDoubleTapZoom(
                                    currentZoom = zoom,
                                    defaultZoom = RainViewerService.DEFAULT_MAP_ZOOM,
                                    minZoom = RainViewerService.MIN_RADAR_ZOOM,
                                    maxZoom = RainViewerService.MAX_MAP_ZOOM
                                )
                                val maxPan = 220.dp.toPx()
                                val isZoomingIn = nextZoom > zoom
                                val targetPanX = if (isZoomingIn) {
                                    ((panOffsetX.value - (tapOffset.x - size.width / 2f)) * 1.35f).coerceIn(-maxPan, maxPan)
                                } else {
                                    0f
                                }
                                val targetPanY = if (isZoomingIn) {
                                    ((panOffsetY.value - (tapOffset.y - size.height / 2f)) * 1.35f).coerceIn(-maxPan, maxPan)
                                } else {
                                    0f
                                }
                                zoom = nextZoom
                                scope.launch {
                                    launch { panOffsetX.animateTo(targetPanX, panSpring) }
                                    launch { panOffsetY.animateTo(targetPanY, panSpring) }
                                }
                            }
                        )
                    }
                    .pointerInput(city.id) {
                        try {
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false)
                                var isInteracting = false
                                var totalPanX = 0f
                                var totalPanY = 0f
                                var cumulativeZoom = 1f
                                val touchSlop = viewConfiguration.touchSlop
                                val maxPan = 220.dp.toPx()

                                while (true) {
                                    val event = awaitPointerEvent()
                                    val pressedChanges = event.changes.filter { it.pressed }
                                    if (pressedChanges.isEmpty()) break

                                    if (pressedChanges.size >= 2) {
                                        if (!isInteracting) {
                                            isInteracting = true
                                            latestOnInteractionChange(true)
                                        }
                                        val zoomChange = event.calculateZoom()
                                        val panChange = event.calculatePan()
                                        if (zoomChange != 1f) {
                                            cumulativeZoom *= zoomChange
                                            if (cumulativeZoom >= 1.30f && zoom < RainViewerService.MAX_MAP_ZOOM) {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                zoom++
                                                val nx = (panOffsetX.value * 2.0f).coerceIn(-maxPan, maxPan)
                                                val ny = (panOffsetY.value * 2.0f).coerceIn(-maxPan, maxPan)
                                                scope.launch {
                                                    panOffsetX.snapTo(nx)
                                                    panOffsetY.snapTo(ny)
                                                }
                                                cumulativeZoom = 1f
                                            } else if (cumulativeZoom <= 0.76f && zoom > RainViewerService.MIN_RADAR_ZOOM) {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                zoom--
                                                val nx = (panOffsetX.value * 0.5f).coerceIn(-maxPan, maxPan)
                                                val ny = (panOffsetY.value * 0.5f).coerceIn(-maxPan, maxPan)
                                                scope.launch {
                                                    panOffsetX.snapTo(nx)
                                                    panOffsetY.snapTo(ny)
                                                }
                                                cumulativeZoom = 1f
                                            }
                                        }
                                        if (panChange != Offset.Zero) {
                                            val nx = (panOffsetX.value + panChange.x).coerceIn(-maxPan, maxPan)
                                            val ny = (panOffsetY.value + panChange.y).coerceIn(-maxPan, maxPan)
                                            scope.launch {
                                                panOffsetX.snapTo(nx)
                                                panOffsetY.snapTo(ny)
                                            }
                                        }
                                        pressedChanges.forEach { it.consume() }
                                    } else {
                                        val change = pressedChanges.first()
                                        val delta = change.position - change.previousPosition
                                        totalPanX += delta.x
                                        totalPanY += delta.y
                                        if (!isInteracting && (abs(totalPanX) > touchSlop || abs(totalPanY) > touchSlop)) {
                                            isInteracting = true
                                            latestOnInteractionChange(true)
                                        }
                                        if (isInteracting && delta != Offset.Zero) {
                                            val nx = (panOffsetX.value + delta.x).coerceIn(-maxPan, maxPan)
                                            val ny = (panOffsetY.value + delta.y).coerceIn(-maxPan, maxPan)
                                            scope.launch {
                                                panOffsetX.snapTo(nx)
                                                panOffsetY.snapTo(ny)
                                            }
                                            change.consume()
                                        }
                                    }
                                }
                                if (isInteracting) {
                                    latestOnInteractionChange(false)
                                }
                            }
                        } finally {
                            latestOnInteractionChange(false)
                        }
                    }
                    .testTag("rain_radar_viewport")
            ) {
                val prevRadarPath = radarCrossfade.previousKey
                val prevSatIso = satCrossfade.previousKey
                val inlineTileSpecs = remember(
                    centerTileX, centerTileY, zoom, ext.isDark,
                    currentTimeline?.host, activeFrame?.path, prevRadarPath,
                    selectedLayer, isEumetsat, city.latitude, city.longitude, activeSatFrame?.isoUtc, prevSatIso
                ) {
                    RainRadarTileController.buildDrawSpecs(
                        centerTileX = centerTileX,
                        centerTileY = centerTileY,
                        zoom = zoom,
                        gridRadius = 1,
                        isDark = ext.isDark,
                        selectedLayer = selectedLayer,
                        isEumetsat = isEumetsat,
                        latitude = city.latitude,
                        longitude = city.longitude,
                        timelineHost = currentTimeline?.host,
                        activeFramePath = activeFrame?.path,
                        prevRadarPath = prevRadarPath,
                        activeSatIso = activeSatFrame?.isoUtc,
                        prevSatIso = prevSatIso
                    )
                }
                val inlineCropCache = rememberRadarTileCropCache(inlineTileSpecs)

                Canvas(modifier = Modifier.fillMaxSize()) {
                    val tilePx = (size.width / 2.25f).coerceAtLeast(256f)
                    val tileIntSize = IntSize(tilePx.roundToInt() + 1, tilePx.roundToInt() + 1)
                    val cityScreenX = size.width / 2f + panOffsetX.value
                    val cityScreenY = size.height / 2f + panOffsetY.value
                    val centerTileLeft = cityScreenX - (fracX * tilePx).toFloat()
                    val centerTileTop = cityScreenY - (fracY * tilePx).toFloat()

                    drawRadarTileLayers(
                        specs = inlineTileSpecs,
                        tiles = loadedTiles,
                        cropCache = inlineCropCache,
                        originLeft = centerTileLeft,
                        originTop = centerTileTop,
                        tilePx = tilePx,
                        tileIntSize = tileIntSize,
                        mapZoom = zoom,
                        selectedLayer = selectedLayer,
                        isEumetsat = isEumetsat,
                        hasActiveRadarFrame = currentTimeline != null && activeFrame != null,
                        radarCrossfadeProgress = radarCrossfade.progress.value,
                        satCrossfadeProgress = satCrossfade.progress.value,
                        isFlowActive = isPlaying && areAnimationsAllowed,
                        windSpeedKmh = windSpeedKmh,
                        windDirectionDeg = windDirectionDeg,
                        advectionLatitudeDeg = city.latitude
                    )

                    // 5. Crisp City Location Pin
                    val pinCenter = Offset(cityScreenX, cityScreenY)
                    drawCircle(color = accentCyan.copy(alpha = 0.28f), radius = 15.dp.toPx(), center = pinCenter)
                    drawCircle(color = Color.White, radius = 6.5.dp.toPx(), center = pinCenter)
                    drawCircle(color = accentCyan, radius = 4.2.dp.toPx(), center = pinCenter)
                }

                // Animated wind streamlines overlay (zero API calls, LTPO-paced 32ms loop)
                if (showWindFlow) {
                    RadarWindFlowOverlay(
                        windSpeedKmh = windSpeedKmh,
                        windDirectionDeg = windDirectionDeg,
                        isActive = isActivePage && !showFullscreen,
                        animationsAllowed = areAnimationsAllowed,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                // Loading / Offline overlay (only when RainViewer is needed and absent)
                if (isLoadingTimeline && wantsRadar && selectedLayer != RadarMapLayer.HYBRID) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.35f)),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(
                            color = accentCyan,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                } else if (hasTimelineError && currentTimeline == null && selectedLayer == RadarMapLayer.RAIN_RADAR) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.45f))
                            .clickable {
                                scope.launch {
                                    isLoadingTimeline = true
                                    hasTimelineError = false
                                    val fetched = RainViewerService.fetchTimeline(forceRefresh = true)
                                    timeline = fetched
                                    if (fetched != null) {
                                        frameIndex = if (fetched.frames.isEmpty()) 0 else fetched.nowIndex.coerceIn(0, fetched.frames.lastIndex)
                                    } else {
                                        hasTimelineError = true
                                    }
                                    isLoadingTimeline = false
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(ext.dialogSurface)
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = tr("Recharger le radar", "Reload radar"),
                                tint = accentCyan,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = tr("Radar indisponible • Toucher pour réessayer", "Radar unavailable • Tap to retry"),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = ext.textPrimary
                            )
                        }
                    }
                }

                // Top-left City Tag + Live Rain Arrival Probe Badge
                Column(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = 8.dp, top = 8.dp, bottom = 8.dp, end = 56.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .then(if (isPanned) Modifier.heightIn(min = 44.dp) else Modifier)
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(enabled = isPanned) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                scope.launch {
                                    launch { panOffsetX.animateTo(0f, panSpring) }
                                    launch { panOffsetY.animateTo(0f, panSpring) }
                                }
                            },
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xB8091426))
                                .border(
                                    0.8.dp,
                                    if (isPanned) accentAmber.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.18f),
                                    RoundedCornerShape(8.dp)
                                )
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = if (isPanned) {
                                    tr("${city.localizedDisplayName()} • Zoom $zoom • Recentrer", "${city.localizedDisplayName()} • Zoom $zoom • Recenter")
                                } else {
                                    "${city.localizedDisplayName()} • Zoom $zoom"
                                },
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = if (isPanned) Color(0xFFFDE68A) else Color.White
                            )
                        }
                    }
                    val isRainCursorActive = timelineSyncState.isInPredictedRainWindow
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(
                                if (isRainCursorActive) Color(0xE60B2848) else Color(0xCC091426)
                            )
                            .border(
                                if (isRainCursorActive) 1.3.dp else 0.8.dp,
                                when {
                                    isRainCursorActive -> WeatherCyan
                                    arrivalBadge.isWet -> WeatherCyan.copy(alpha = 0.72f)
                                    else -> Color(0xFF10B981).copy(alpha = 0.55f)
                                },
                                RoundedCornerShape(8.dp)
                            )
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                            .testTag("radar_arrival_badge")
                    ) {
                        Text(
                            text = (if (isRainCursorActive || arrivalBadge.isWet) "💧 " else "✓ ") + timelineSyncState.syncedLabel,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp, fontWeight = FontWeight.Bold),
                            color = when {
                                isRainCursorActive -> Color(0xFFBAE6FD)
                                arrivalBadge.isWet -> Color(0xFF7DD3FC)
                                else -> Color(0xFF6EE7B7)
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Bottom-left Fullscreen expand button
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(4.dp)
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .bounceClick(pressedScale = 0.94f, role = Role.Button) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            showFullscreen = true
                        }
                        .testTag("radar_fullscreen_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xC2091426))
                            .border(0.8.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Fullscreen,
                            contentDescription = tr("Agrandir le radar en plein écran", "Open radar fullscreen"),
                            tint = Color.White,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }

                // Bottom-right Wind Flow toggle button (>= 44dp touch target)
                val windToggleLabel = tr("Vent", "Wind")
                val windToggleDesc = if (showWindFlow) {
                    tr("Masquer les lignes de flux de vent", "Hide wind flow lines")
                } else {
                    tr("Afficher les lignes de flux de vent", "Show wind flow lines")
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(4.dp)
                        .heightIn(min = 44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .semantics { contentDescription = windToggleDesc }
                        .bounceClick(pressedScale = 0.94f, role = Role.Button) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            showWindFlow = !showWindFlow
                        }
                        .testTag("radar_wind_toggle_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (showWindFlow) Color(0xD90E3A5F) else Color(0xC2091426))
                            .border(
                                1.dp,
                                if (showWindFlow) WeatherCyan.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.22f),
                                RoundedCornerShape(10.dp)
                            )
                            .padding(horizontal = 9.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Air,
                            contentDescription = null,
                            tint = if (showWindFlow) WeatherCyan else Color.White.copy(alpha = 0.8f),
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = windToggleLabel,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                fontWeight = if (showWindFlow) FontWeight.Bold else FontWeight.Medium
                            ),
                            color = if (showWindFlow) Color(0xFFE0F2FE) else Color.White.copy(alpha = 0.85f),
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                // Right-side Map Controls (Zoom + / - / Recenter)
                Column(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 8.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xC2091426))
                        .border(0.8.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(12.dp)),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    IconButton(
                        onClick = {
                            if (zoom < RainViewerService.MAX_MAP_ZOOM) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                zoom++
                                scope.launch {
                                    launch { panOffsetX.animateTo(0f, panSpring) }
                                    launch { panOffsetY.animateTo(0f, panSpring) }
                                }
                            }
                        },
                        enabled = zoom < RainViewerService.MAX_MAP_ZOOM,
                        modifier = Modifier
                            .size(44.dp)
                            .testTag("radar_zoom_in_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = tr("Zoomer sur le radar", "Zoom in on radar"),
                            tint = if (zoom < RainViewerService.MAX_MAP_ZOOM) Color.White else Color.White.copy(alpha = 0.35f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = {
                            if (zoom > RainViewerService.MIN_RADAR_ZOOM) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                zoom--
                                scope.launch {
                                    launch { panOffsetX.animateTo(0f, panSpring) }
                                    launch { panOffsetY.animateTo(0f, panSpring) }
                                }
                            }
                        },
                        enabled = zoom > RainViewerService.MIN_RADAR_ZOOM,
                        modifier = Modifier
                            .size(44.dp)
                            .testTag("radar_zoom_out_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Remove,
                            contentDescription = tr("Dézoomer sur le radar", "Zoom out on radar"),
                            tint = if (zoom > RainViewerService.MIN_RADAR_ZOOM) Color.White else Color.White.copy(alpha = 0.35f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            scope.launch {
                                launch { panOffsetX.animateTo(0f, panSpring) }
                                launch { panOffsetY.animateTo(0f, panSpring) }
                            }
                        },
                        modifier = Modifier
                            .size(44.dp)
                            .testTag("radar_recenter_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MyLocation,
                            contentDescription = tr("Recentrer sur ${city.localizedDisplayName()}", "Recenter on ${city.localizedDisplayName()}"),
                            tint = if (isPanned) Color(0xFFFBBF24) else WeatherCyan,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Playback Timeline Controls
            val isSatOnly = selectedLayer == RadarMapLayer.SATELLITE_IR
            val frameCount = if (isSatOnly) {
                if (isEumetsat) satelliteTimeline.size.coerceAtLeast(1) else 1
            } else {
                currentTimeline?.frames?.size ?: 1
            }
            val activeSliderIndex = if (isSatOnly) satFrameIndex else frameIndex

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            isPlaying = !isPlaying
                        }
                        .testTag("radar_play_pause_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(accentCyan.copy(alpha = 0.20f))
                            .border(1.dp, accentCyan.copy(alpha = 0.50f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (isPlaying) {
                                tr("Mettre en pause le radar", "Pause radar animation")
                            } else {
                                tr("Lire l'animation radar", "Play radar animation")
                            },
                            tint = accentCyan,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.width(6.dp))

                val sliderInteractionSource = remember { MutableInteractionSource() }
                LaunchedEffect(sliderInteractionSource) {
                    sliderInteractionSource.interactions.collect { interaction ->
                        when (interaction) {
                            is DragInteraction.Start -> latestOnInteractionChange(true)
                            is DragInteraction.Stop,
                            is DragInteraction.Cancel -> latestOnInteractionChange(false)
                        }
                    }
                }
                DisposableEffect(Unit) {
                    onDispose { latestOnInteractionChange(false) }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(34.dp),
                    contentAlignment = Alignment.Center
                ) {
                    RadarTimelineTrackOverlay(
                        frameTimestampsSec = activeFrameTimestamps,
                        nowSec = timelineNowSec,
                        minutely15Rain = minutely15Rain,
                        currentPrecipMm = currentPrecipMm,
                        wetColor = WeatherCyan,
                        nowMarkerColor = accentAmber,
                        modifier = Modifier.fillMaxSize()
                    )
                    // Keep value-driven Slider overload for smooth external playback-timer synchronization.
                    @Suppress("DEPRECATION")
                    Slider(
                        value = activeSliderIndex.toFloat().coerceIn(0f, (frameCount - 1).coerceAtLeast(0).toFloat()),
                        onValueChange = { newVal ->
                            latestOnInteractionChange(true)
                            isPlaying = false
                            val idx = newVal.roundToInt().coerceIn(0, (frameCount - 1).coerceAtLeast(0))
                            if (isSatOnly) satFrameIndex = idx else frameIndex = idx
                        },
                        onValueChangeFinished = {
                            latestOnInteractionChange(false)
                        },
                        enabled = frameCount > 1,
                        interactionSource = sliderInteractionSource,
                        valueRange = 0f..(frameCount - 1).coerceAtLeast(1).toFloat(),
                        steps = (frameCount - 2).coerceAtLeast(0),
                        colors = SliderDefaults.colors(
                            thumbColor = if (timelineSyncState.isInPredictedRainWindow) WeatherCyan else accentCyan,
                            activeTrackColor = accentCyan,
                            inactiveTrackColor = ext.trackBackground
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(34.dp)
                            .testTag("radar_timeline_slider")
                    )
                }

                Spacer(modifier = Modifier.width(6.dp))

                // Playback Speed Toggle Pill (1x / 2x)
                val speedDesc = if (isFastPlayback) {
                    tr("Vitesse de lecture 2 fois, toucher pour passer à 1 fois", "Playback speed 2x, tap to switch to 1x")
                } else {
                    tr("Vitesse de lecture 1 fois, toucher pour passer à 2 fois", "Playback speed 1x, tap to switch to 2x")
                }
                Box(
                    modifier = Modifier
                        .size(width = 44.dp, height = 44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .semantics {
                            contentDescription = speedDesc
                        }
                        .bounceClick(pressedScale = 0.94f, role = Role.Button) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            isFastPlayback = !isFastPlayback
                        }
                        .testTag("radar_speed_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .height(34.dp)
                            .width(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isFastPlayback) accentCyan.copy(alpha = 0.22f) else ext.pillBackground)
                            .border(
                                1.dp,
                                if (isFastPlayback) accentCyan.copy(alpha = 0.55f) else ext.cardBorder,
                                RoundedCornerShape(10.dp)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (isFastPlayback) "2×" else "1×",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 11.sp),
                            color = if (isFastPlayback) accentCyan else ext.textSecondary,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // 3-mode Draggable Liquid Glass layer switcher (Pluie ↔ Hybride ↔ Satellite)
            RadarLayerSwitcher(
                selectedLayer = selectedLayer,
                onSelectLayer = { selectedLayer = it },
                accentColor = accentCyan,
                inactiveTextColor = ext.textSecondary,
                onInteractionChange = latestOnInteractionChange
            )

            Spacer(modifier = Modifier.height(6.dp))

            // Layer Legend Strip
            if (selectedLayer == RadarMapLayer.SATELLITE_IR) {
                Text(
                    text = if (isEumetsat) {
                        term(
                            "Images nuages en direct • Boucle 2h30",
                            "Live cloud imagery • 2.5h loop",
                            "Satellite IR Meteosat (EUMETSAT) • Boucle 2h30",
                            "Meteosat IR Satellite (EUMETSAT) • 2.5h loop"
                        )
                    } else {
                        term(
                            "Images nuages en direct • Temps réel",
                            "Live cloud imagery • Real-time",
                            "Satellite MODIS Terra (NASA GIBS) • Imagerie temps réel",
                            "MODIS Terra Satellite (NASA GIBS) • Live imagery"
                        )
                    },
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = ext.textSecondary
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = tr("Intensité :", "Intensity:"),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                        color = ext.textSecondary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(RADAR_INTENSITY_BRUSH)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = tr("Faible → Orage / Neige", "Light → Storm / Snow"),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = ext.textSecondary
                    )
                }
            }
            Spacer(modifier = Modifier.height(3.dp))
            RadarIntensityLegend(
                selectedLayer = selectedLayer,
                textColor = ext.textSecondary.copy(alpha = 0.85f)
            )
        }
    }

    if (showFullscreen) {
        val radarMorphOrigin = remember(showFullscreen) {
            SpatialMorphMath.computeTransformOrigin(radarCardBoundsRef[0], radarContainerSizeRef[0])
        }
        FullscreenRainRadarDialog(
            city = city,
            timeline = currentTimeline,
            satelliteTimeline = satelliteTimeline,
            frameIndex = frameIndex,
            satFrameIndex = if (selectedLayer == RadarMapLayer.HYBRID) effectiveSatFrameIndex else satFrameIndex,
            frameTimeLabel = frameTimeLabel,
            isPlaying = isPlaying,
            isFastPlayback = isFastPlayback,
            areAnimationsAllowed = areAnimationsAllowed,
            initialZoom = zoom,
            selectedLayer = selectedLayer,
            arrivalBadge = arrivalBadge,
            minutely15Rain = minutely15Rain,
            currentPrecipMm = currentPrecipMm,
            windSpeedKmh = windSpeedKmh,
            windDirectionDeg = windDirectionDeg,
            onSelectLayer = { selectedLayer = it },
            onFrameIndexChange = {
                isPlaying = false
                frameIndex = it
            },
            onSatFrameIndexChange = {
                isPlaying = false
                satFrameIndex = it
            },
            onTogglePlay = { isPlaying = !isPlaying },
            onToggleSpeed = { isFastPlayback = !isFastPlayback },
            onJumpLive = {
                if (selectedLayer == RadarMapLayer.SATELLITE_IR) {
                    if (satelliteTimeline.isNotEmpty()) satFrameIndex = satelliteTimeline.lastIndex
                } else {
                    currentTimeline?.let { tl ->
                        if (tl.frames.isNotEmpty()) frameIndex = tl.nowIndex.coerceIn(0, tl.frames.lastIndex)
                    }
                }
            },
            onDismiss = { showFullscreen = false },
            morphOrigin = radarMorphOrigin
        )
    }
}
