package fr.meteomeru.app.ui.components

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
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
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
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
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.meteomeru.app.data.api.RadarMapLayer
import fr.meteomeru.app.data.api.RadarSubTileCrop
import fr.meteomeru.app.data.api.RainRadarTimeline
import fr.meteomeru.app.data.api.RainViewerService
import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.data.model.MinutelyRainSlot
import fr.meteomeru.app.ui.components.radar.FullscreenRainRadarDialog
import fr.meteomeru.app.ui.components.radar.RADAR_INTENSITY_BRUSH
import fr.meteomeru.app.ui.components.radar.RadarIntensityLegend
import fr.meteomeru.app.ui.components.radar.RadarLayerSwitcher
import fr.meteomeru.app.ui.components.radar.RadarTileDrawSpec
import fr.meteomeru.app.ui.components.radar.RadarWindAdvectionMath
import fr.meteomeru.app.ui.components.radar.drawCrossfadedRadarLayer
import fr.meteomeru.app.ui.components.radar.drawCrossfadedSatelliteLayer
import fr.meteomeru.app.ui.components.radar.formatRadarFrameTimeLabel
import fr.meteomeru.app.ui.components.radar.rememberRadarCrossfade
import fr.meteomeru.app.ui.theme.LocalExtendedColors
import fr.meteomeru.app.ui.theme.WeatherCyan
import fr.meteomeru.app.ui.util.SpatialMorphMath
import fr.meteomeru.app.ui.util.bounceClick
import fr.meteomeru.app.ui.util.rememberAreAnimationsAllowed
import fr.meteomeru.app.util.AppStrings
import fr.meteomeru.app.util.isEnglish
import fr.meteomeru.app.util.tr
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.text.SimpleDateFormat
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.roundToInt

@androidx.compose.runtime.Immutable
internal data class RadarArrivalBadge(
    val label: String,
    val isWet: Boolean
)

/**
 * Computes a concise live rain-arrival probe badge for the active radar location
 * from Open-Meteo 15-minute precipitation slots and current precipitation.
 */
internal fun computeRadarArrivalBadge(
    minutely15Rain: List<MinutelyRainSlot>,
    currentPrecipMm: Double
): RadarArrivalBadge {
    val wetThreshold = 0.08
    val window = minutely15Rain.take(8)
    val firstWetIdx = window.indexOfFirst { it.precipitationMm >= wetThreshold }
    val lastWetIdx = window.indexOfLast { it.precipitationMm >= wetThreshold }
    val wetCount = window.count { it.precipitationMm >= wetThreshold }
    return when {
        window.size >= 2 && firstWetIdx == 0 && wetCount >= window.size - 1 -> RadarArrivalBadge(
            label = AppStrings.tr("Pluie continue sur ta zone", "Continuous rain at your location"),
            isWet = true
        )
        firstWetIdx == 0 -> {
            val endMin = (lastWetIdx + 1) * 15
            RadarArrivalBadge(
                label = AppStrings.tr("Pluie en cours • Accalmie ~$endMin min", "Raining now • Clearing ~$endMin min"),
                isWet = true
            )
        }
        firstWetIdx > 0 -> {
            val startMin = firstWetIdx * 15
            RadarArrivalBadge(
                label = AppStrings.tr("Pluie dans ~$startMin min ici", "Rain here in ~$startMin min"),
                isWet = true
            )
        }
        currentPrecipMm >= 0.1 -> RadarArrivalBadge(
            label = AppStrings.tr("Pluie active sur la zone", "Active rain on your zone"),
            isWet = true
        )
        else -> RadarArrivalBadge(
            label = AppStrings.tr("Zone sèche (2h)", "Dry zone (2h)"),
            isWet = false
        )
    }
}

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
    var panOffsetX by remember(city.id) { mutableFloatStateOf(0f) }
    var panOffsetY by remember(city.id) { mutableFloatStateOf(0f) }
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
        val tileRequests = buildList {
            for (dy in -1..1) {
                for (dx in -1..1) {
                    val ty = centerTileY + dy
                    if (RainViewerService.isValidTileY(ty, zoom)) {
                        add(RainViewerService.buildBasemapTileUrl(zoom, centerTileX + dx, ty, ext.isDark) to true)
                        add(RainViewerService.buildBasemapLabelsTileUrl(zoom, centerTileX + dx, ty, ext.isDark) to false)
                    }
                }
            }
        }
        val keepBasemap = tileRequests.mapTo(HashSet<String>(tileRequests.size)) { it.first }
        try {
            val loaded = coroutineScope {
                val sem = Semaphore(6)
                tileRequests.map { (url, isOpaque) ->
                    async {
                        sem.withPermit {
                            val bmp = RainViewerService.getCachedTile(url)
                                ?: RainViewerService.loadTile(url, isOpaqueBasemap = isOpaque)
                            if (bmp != null) url to bmp else null
                        }
                    }
                }.awaitAll().filterNotNull()
            }
            val updates = loaded.filter { (url, bmp) -> loadedTiles[url] !== bmp }
            if (updates.isNotEmpty()) {
                loadedTiles.putAll(updates.toMap())
            }
        } finally {
            loadedTiles.keys.toList().forEach { key ->
                if (RainViewerService.isBasemapTileUrl(key) && key !in keepBasemap) {
                    loadedTiles.remove(key)
                }
            }
        }
    }

    // Preload radar precipitation tiles (RAIN_RADAR & HYBRID)
    LaunchedEffect(isActivePage, showFullscreen, currentTimeline, frameIndex, centerTileX, centerTileY, zoom, wantsRadar) {
        if (!isActivePage || showFullscreen) return@LaunchedEffect
        if (!wantsRadar) {
            loadedTiles.keys.toList().forEach { key ->
                if (!RainViewerService.isBasemapTileUrl(key) && !RainViewerService.isSatelliteTileUrl(key)) {
                    loadedTiles.remove(key)
                }
            }
            return@LaunchedEffect
        }
        val tl = currentTimeline ?: return@LaunchedEffect
        val currFrame = tl.frames.getOrNull(frameIndex)
        val nextFrame = if (tl.frames.size > 1) tl.frames[(frameIndex + 1) % tl.frames.size] else null
        var allRadarLoaded = true
        for (dy in -1..1) {
            if (!allRadarLoaded) break
            val ty = centerTileY + dy
            if (!RainViewerService.isValidTileY(ty, zoom)) continue
            for (dx in -1..1) {
                val tx = centerTileX + dx
                if (currFrame != null && loadedTiles[RainViewerService.buildRadarTileUrl(tl.host, currFrame.path, zoom, tx, ty)] == null) {
                    allRadarLoaded = false
                    break
                }
                if (nextFrame != null && loadedTiles[RainViewerService.buildRadarTileUrl(tl.host, nextFrame.path, zoom, tx, ty)] == null) {
                    allRadarLoaded = false
                    break
                }
            }
        }
        if (allRadarLoaded) return@LaunchedEffect

        val framesToLoad = buildList {
            currFrame?.let { add(it) }
            nextFrame?.let { add(it) }
        }
        val keepRadarKeys = HashSet<String>(36)
        val retainFrames = buildList {
            tl.frames.getOrNull(frameIndex)?.let { add(it) }
            if (tl.frames.size > 1) {
                add(tl.frames[(frameIndex + 1) % tl.frames.size])
                add(tl.frames[(frameIndex - 1 + tl.frames.size) % tl.frames.size])
            }
        }
        for (frame in retainFrames) {
            for (dy in -1..1) {
                for (dx in -1..1) {
                    val ty = centerTileY + dy
                    if (RainViewerService.isValidTileY(ty, zoom)) {
                        keepRadarKeys.add(RainViewerService.buildRadarTileUrl(tl.host, frame.path, zoom, centerTileX + dx, ty))
                    }
                }
            }
        }
        try {
            val loaded = coroutineScope {
                val sem = Semaphore(6)
                val radarUrls = framesToLoad.flatMap { frame ->
                    buildList {
                        for (dy in -1..1) {
                            for (dx in -1..1) {
                                val ty = centerTileY + dy
                                if (RainViewerService.isValidTileY(ty, zoom)) {
                                    add(RainViewerService.buildRadarTileUrl(tl.host, frame.path, zoom, centerTileX + dx, ty))
                                }
                            }
                        }
                    }
                }.distinct()
                radarUrls.map { url ->
                    async {
                        sem.withPermit {
                            val bmp = RainViewerService.getCachedTile(url) ?: RainViewerService.loadTile(url)
                            if (bmp != null) url to bmp else null
                        }
                    }
                }.awaitAll().filterNotNull()
            }
            val updates = loaded.filter { (url, bmp) -> loadedTiles[url] !== bmp }
            if (updates.isNotEmpty()) {
                loadedTiles.putAll(updates.toMap())
            }
        } finally {
            loadedTiles.keys.toList().forEach { key ->
                if (!RainViewerService.isBasemapTileUrl(key) &&
                    !RainViewerService.isSatelliteTileUrl(key) &&
                    key !in keepRadarKeys
                ) {
                    loadedTiles.remove(key)
                }
            }
        }
    }

    // Independent Satellite IR loading (SATELLITE_IR & HYBRID) with 6-step EUMETSAT timeline
    LaunchedEffect(
        isActivePage, showFullscreen, centerTileX, centerTileY, zoom, wantsSatellite,
        city.latitude, city.longitude, effectiveSatFrameIndex, satelliteTimeline, isEumetsat
    ) {
        if (!isActivePage || showFullscreen) return@LaunchedEffect
        if (!wantsSatellite) {
            loadedTiles.keys.toList().forEach { key ->
                if (RainViewerService.isSatelliteTileUrl(key)) {
                    loadedTiles.remove(key)
                }
            }
            return@LaunchedEffect
        }
        val currSatIso: String? = if (isEumetsat && satelliteTimeline.isNotEmpty()) {
            satelliteTimeline.getOrNull(effectiveSatFrameIndex)?.isoUtc
        } else {
            null
        }
        val nextSatIso: String? = if (isEumetsat && satelliteTimeline.size > 1) {
            satelliteTimeline[(effectiveSatFrameIndex + 1) % satelliteTimeline.size].isoUtc
        } else {
            null
        }
        var allSatLoaded = true
        for (dy in -1..1) {
            if (!allSatLoaded) break
            val ty = centerTileY + dy
            if (!RainViewerService.isValidTileY(ty, zoom)) continue
            for (dx in -1..1) {
                val tx = centerTileX + dx
                if (loadedTiles[RainViewerService.buildSatelliteTileUrlForMapZoom(zoom, tx, ty, city.latitude, city.longitude, currSatIso)] == null) {
                    allSatLoaded = false
                    break
                }
                if (nextSatIso != null && loadedTiles[RainViewerService.buildSatelliteTileUrlForMapZoom(zoom, tx, ty, city.latitude, city.longitude, nextSatIso)] == null) {
                    allSatLoaded = false
                    break
                }
            }
        }
        if (allSatLoaded) return@LaunchedEffect

        val satTimesToLoad: List<String?> = if (isEumetsat && satelliteTimeline.isNotEmpty()) {
            buildList {
                currSatIso?.let { add(it) }
                nextSatIso?.let { add(it) }
            }
        } else {
            listOf(null)
        }
        val retainTimes: List<String?> = if (isEumetsat && satelliteTimeline.isNotEmpty()) {
            buildList {
                satelliteTimeline.getOrNull(effectiveSatFrameIndex)?.isoUtc?.let { add(it) }
                if (satelliteTimeline.size > 1) {
                    add(satelliteTimeline[(effectiveSatFrameIndex + 1) % satelliteTimeline.size].isoUtc)
                    add(satelliteTimeline[(effectiveSatFrameIndex - 1 + satelliteTimeline.size) % satelliteTimeline.size].isoUtc)
                }
            }
        } else {
            listOf(null)
        }
        val keepSat = HashSet<String>(36)
        for (iso in retainTimes) {
            for (dy in -1..1) {
                for (dx in -1..1) {
                    val ty = centerTileY + dy
                    if (RainViewerService.isValidTileY(ty, zoom)) {
                        keepSat.add(
                            RainViewerService.buildSatelliteTileUrlForMapZoom(
                                zoom, centerTileX + dx, ty, city.latitude, city.longitude, iso
                            )
                        )
                    }
                }
            }
        }
        val satUrls = satTimesToLoad.flatMap { iso ->
            buildList {
                for (dy in -1..1) {
                    for (dx in -1..1) {
                        val ty = centerTileY + dy
                        if (RainViewerService.isValidTileY(ty, zoom)) {
                            add(
                                RainViewerService.buildSatelliteTileUrlForMapZoom(
                                    zoom, centerTileX + dx, ty, city.latitude, city.longitude, iso
                                )
                            )
                        }
                    }
                }
            }
        }.distinct()
        try {
            val loaded = coroutineScope {
                val sem = Semaphore(6)
                satUrls.map { url ->
                    async {
                        sem.withPermit {
                            val isOpaque = RainViewerService.isOpaqueSatelliteUrl(url)
                            val bmp = RainViewerService.getCachedTile(url)
                                ?: RainViewerService.loadTile(url, isOpaqueBasemap = isOpaque)
                            if (bmp != null) url to bmp else null
                        }
                    }
                }.awaitAll().filterNotNull()
            }
            val updates = loaded.filter { (url, bmp) -> loadedTiles[url] !== bmp }
            if (updates.isNotEmpty()) {
                loadedTiles.putAll(updates.toMap())
            }
        } finally {
            loadedTiles.keys.toList().forEach { key ->
                if (RainViewerService.isSatelliteTileUrl(key) && key !in keepSat) {
                    loadedTiles.remove(key)
                }
            }
        }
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

    val frameTimeFormatter = remember(timezoneId, isEn) {
        val tz = try { TimeZone.getTimeZone(timezoneId) } catch (_: Exception) { TimeZone.getTimeZone("Europe/Paris") }
        SimpleDateFormat("HH:mm", AppStrings.locale).apply { timeZone = tz }
    }

    val frameTimeLabel = remember(activeFrame, currentTimeline, activeSatFrame, frameTimeFormatter, isEn, selectedLayer, isEumetsat) {
        formatRadarFrameTimeLabel(
            selectedLayer = selectedLayer,
            activeFrame = activeFrame,
            currentTimeline = currentTimeline,
            activeSatFrame = activeSatFrame,
            isEumetsat = isEumetsat,
            formatter = frameTimeFormatter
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
            .drawWithCache {
                val cornerRadius = CornerRadius(24.dp.toPx())
                val strokeWidth = 1.dp.toPx()
                val half = strokeWidth / 2f
                val borderTopLeft = Offset(half, half)
                val borderSize = Size(size.width - strokeWidth, size.height - strokeWidth)
                val borderStroke = Stroke(width = strokeWidth)
                onDrawBehind {
                    drawRoundRect(color = cardBg, cornerRadius = cornerRadius)
                    drawRoundRect(
                        color = cardBorder,
                        topLeft = borderTopLeft,
                        size = borderSize,
                        cornerRadius = cornerRadius,
                        style = borderStroke
                    )
                }
            }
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
                                RadarMapLayer.SATELLITE_IR -> tr("Satellite IR • ${city.localizedDisplayName()}", "Satellite IR • ${city.localizedDisplayName()}")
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
                        .padding(horizontal = 9.dp, vertical = 4.dp)
                        .testTag("radar_live_badge")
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

            Spacer(modifier = Modifier.height(12.dp))

            // Interactive Slippy Map Viewport
            val isPanned = abs(panOffsetX) > 4f || abs(panOffsetY) > 4f
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(235.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(if (ext.isDark) Color(0xFF0A1424) else Color(0xFFDDE8F4))
                    .border(1.dp, ext.cardBorder, RoundedCornerShape(18.dp))
                    .pointerInput(city.id) {
                        detectTapGestures(
                            onDoubleTap = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                zoom = RainViewerService.nextDoubleTapZoom(zoom)
                                panOffsetX = 0f
                                panOffsetY = 0f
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
                                                panOffsetX = (panOffsetX * 2.0f).coerceIn(-maxPan, maxPan)
                                                panOffsetY = (panOffsetY * 2.0f).coerceIn(-maxPan, maxPan)
                                                cumulativeZoom = 1f
                                            } else if (cumulativeZoom <= 0.76f && zoom > RainViewerService.MIN_RADAR_ZOOM) {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                zoom--
                                                panOffsetX = (panOffsetX * 0.5f).coerceIn(-maxPan, maxPan)
                                                panOffsetY = (panOffsetY * 0.5f).coerceIn(-maxPan, maxPan)
                                                cumulativeZoom = 1f
                                            }
                                        }
                                        if (panChange != Offset.Zero) {
                                            panOffsetX = (panOffsetX + panChange.x).coerceIn(-maxPan, maxPan)
                                            panOffsetY = (panOffsetY + panChange.y).coerceIn(-maxPan, maxPan)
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
                                            panOffsetX = (panOffsetX + delta.x).coerceIn(-maxPan, maxPan)
                                            panOffsetY = (panOffsetY + delta.y).coerceIn(-maxPan, maxPan)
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
                    selectedLayer, city.latitude, city.longitude, activeSatFrame?.isoUtc, prevSatIso
                ) {
                    val list = ArrayList<RadarTileDrawSpec>(9)
                    for (dy in -1..1) {
                        for (dx in -1..1) {
                            val ty = centerTileY + dy
                            if (!RainViewerService.isValidTileY(ty, zoom)) continue
                            val tx = centerTileX + dx
                            val radarUrl = if (wantsRadar && currentTimeline != null && activeFrame != null) {
                                RainViewerService.buildRadarTileUrl(currentTimeline.host, activeFrame.path, zoom, tx, ty)
                            } else null
                            val prevRadarUrl = if (wantsRadar && currentTimeline != null && prevRadarPath != null) {
                                RainViewerService.buildRadarTileUrl(currentTimeline.host, prevRadarPath, zoom, tx, ty)
                            } else null
                            val satelliteUrl = if (wantsSatellite) {
                                RainViewerService.buildSatelliteTileUrlForMapZoom(
                                    zoom, tx, ty, city.latitude, city.longitude, activeSatFrame?.isoUtc
                                )
                            } else null
                            val prevSatelliteUrl = if (wantsSatellite && isEumetsat && prevSatIso != null) {
                                RainViewerService.buildSatelliteTileUrlForMapZoom(
                                    zoom, tx, ty, city.latitude, city.longitude, prevSatIso
                                )
                            } else null
                            list.add(
                                RadarTileDrawSpec(
                                    dx = dx,
                                    dy = dy,
                                    tileX = tx,
                                    tileY = ty,
                                    baseUrl = RainViewerService.buildBasemapTileUrl(zoom, tx, ty, ext.isDark),
                                    labelUrl = RainViewerService.buildBasemapLabelsTileUrl(zoom, tx, ty, ext.isDark),
                                    radarUrl = radarUrl,
                                    prevRadarUrl = prevRadarUrl,
                                    satelliteUrl = satelliteUrl,
                                    prevSatelliteUrl = prevSatelliteUrl
                                )
                            )
                        }
                    }
                    list
                }
                val inlineCropCacheW = remember(inlineTileSpecs) { IntArray(inlineTileSpecs.size) }
                val inlineCropCacheH = remember(inlineTileSpecs) { IntArray(inlineTileSpecs.size) }
                val inlineCropCache = remember(inlineTileSpecs) { arrayOfNulls<RadarSubTileCrop>(inlineTileSpecs.size) }
                val inlineSatCropCacheW = remember(inlineTileSpecs) { IntArray(inlineTileSpecs.size) }
                val inlineSatCropCacheH = remember(inlineTileSpecs) { IntArray(inlineTileSpecs.size) }
                val inlineSatCropCache = remember(inlineTileSpecs) { arrayOfNulls<RadarSubTileCrop>(inlineTileSpecs.size) }

                Canvas(modifier = Modifier.fillMaxSize()) {
                    val tilePx = (size.width / 2.25f).coerceAtLeast(256f)
                    val tileIntSize = IntSize(tilePx.roundToInt() + 1, tilePx.roundToInt() + 1)
                    val cityScreenX = size.width / 2f + panOffsetX
                    val cityScreenY = size.height / 2f + panOffsetY
                    val centerTileLeft = cityScreenX - (fracX * tilePx).toFloat()
                    val centerTileTop = cityScreenY - (fracY * tilePx).toFloat()

                    // 1. Basemap 3x3 Tiles
                    for (i in inlineTileSpecs.indices) {
                        val spec = inlineTileSpecs[i]
                        val bmp = loadedTiles[spec.baseUrl] ?: continue
                        drawImage(
                            image = bmp,
                            dstOffset = IntOffset(
                                (centerTileLeft + spec.dx * tilePx).roundToInt(),
                                (centerTileTop + spec.dy * tilePx).roundToInt()
                            ),
                            dstSize = tileIntSize
                        )
                    }

                    // 2. Satellite IR Cloud Overlay (underneath RainViewer in HYBRID mode)
                    val isFlowActive = isPlaying && areAnimationsAllowed
                    if (wantsSatellite) {
                        val satAlpha = when {
                            selectedLayer == RadarMapLayer.HYBRID && isEumetsat -> 0.56f
                            selectedLayer == RadarMapLayer.HYBRID -> 0.65f
                            isEumetsat -> 0.72f
                            else -> 0.85f
                        }
                        val satAdvection = if (isFlowActive && isEumetsat) {
                            RadarWindAdvectionMath.computeFrameAdvectionPx(
                                windSpeedKmh = windSpeedKmh,
                                windDirectionDeg = windDirectionDeg,
                                frameDeltaMinutes = 30.0,
                                latitudeDeg = city.latitude,
                                zoom = zoom,
                                tilePx = tilePx
                            )
                        } else Offset.Zero
                        drawCrossfadedSatelliteLayer(
                            specs = inlineTileSpecs,
                            tiles = loadedTiles,
                            cropCache = inlineSatCropCache,
                            cropCacheW = inlineSatCropCacheW,
                            cropCacheH = inlineSatCropCacheH,
                            originLeft = centerTileLeft,
                            originTop = centerTileTop,
                            tilePx = tilePx,
                            tileIntSize = tileIntSize,
                            mapZoom = zoom,
                            targetAlpha = satAlpha,
                            crossfadeProgress = if (isEumetsat) satCrossfade.progress.value else 1f,
                            advectDxPx = satAdvection.x,
                            advectDyPx = satAdvection.y
                        )
                    }

                    // 3. RainViewer Precipitation Nuclei (ON TOP of clouds in HYBRID mode)
                    if (wantsRadar && currentTimeline != null && activeFrame != null) {
                        val radarAdvection = if (isFlowActive) {
                            RadarWindAdvectionMath.computeFrameAdvectionPx(
                                windSpeedKmh = windSpeedKmh,
                                windDirectionDeg = windDirectionDeg,
                                frameDeltaMinutes = 10.0,
                                latitudeDeg = city.latitude,
                                zoom = zoom,
                                tilePx = tilePx
                            )
                        } else Offset.Zero
                        drawCrossfadedRadarLayer(
                            specs = inlineTileSpecs,
                            tiles = loadedTiles,
                            cropCache = inlineCropCache,
                            cropCacheW = inlineCropCacheW,
                            cropCacheH = inlineCropCacheH,
                            originLeft = centerTileLeft,
                            originTop = centerTileTop,
                            tilePx = tilePx,
                            tileIntSize = tileIntSize,
                            mapZoom = zoom,
                            targetAlpha = if (selectedLayer == RadarMapLayer.HYBRID) 0.82f else 0.78f,
                            crossfadeProgress = radarCrossfade.progress.value,
                            advectDxPx = radarAdvection.x,
                            advectDyPx = radarAdvection.y
                        )
                    }

                    // 4. Geographic Labels 3x3 Overlay
                    for (i in inlineTileSpecs.indices) {
                        val spec = inlineTileSpecs[i]
                        val lBmp = loadedTiles[spec.labelUrl] ?: continue
                        drawImage(
                            image = lBmp,
                            dstOffset = IntOffset(
                                (centerTileLeft + spec.dx * tilePx).roundToInt(),
                                (centerTileTop + spec.dy * tilePx).roundToInt()
                            ),
                            dstSize = tileIntSize,
                            alpha = 0.92f
                        )
                    }

                    // 5. Crisp City Location Pin
                    val pinCenter = Offset(cityScreenX, cityScreenY)
                    drawCircle(color = accentCyan.copy(alpha = 0.28f), radius = 15.dp.toPx(), center = pinCenter)
                    drawCircle(color = Color.White, radius = 6.5.dp.toPx(), center = pinCenter)
                    drawCircle(color = accentCyan, radius = 4.2.dp.toPx(), center = pinCenter)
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
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xB8091426))
                            .border(
                                0.8.dp,
                                if (isPanned) accentAmber.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.18f),
                                RoundedCornerShape(8.dp)
                            )
                            .clickable(enabled = isPanned) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                panOffsetX = 0f
                                panOffsetY = 0f
                            }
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
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xCC091426))
                            .border(
                                0.8.dp,
                                if (arrivalBadge.isWet) WeatherCyan.copy(alpha = 0.72f) else Color(0xFF10B981).copy(alpha = 0.55f),
                                RoundedCornerShape(8.dp)
                            )
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                            .testTag("radar_arrival_badge")
                    ) {
                        Text(
                            text = (if (arrivalBadge.isWet) "💧 " else "✓ ") + arrivalBadge.label,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp, fontWeight = FontWeight.Bold),
                            color = if (arrivalBadge.isWet) Color(0xFF7DD3FC) else Color(0xFF6EE7B7),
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
                                panOffsetX = 0f
                                panOffsetY = 0f
                            }
                        },
                        enabled = zoom < RainViewerService.MAX_MAP_ZOOM,
                        modifier = Modifier
                            .width(40.dp)
                            .height(44.dp)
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
                                panOffsetX = 0f
                                panOffsetY = 0f
                            }
                        },
                        enabled = zoom > RainViewerService.MIN_RADAR_ZOOM,
                        modifier = Modifier
                            .width(40.dp)
                            .height(44.dp)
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
                            panOffsetX = 0f
                            panOffsetY = 0f
                        },
                        modifier = Modifier
                            .width(40.dp)
                            .height(44.dp)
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
                        thumbColor = accentCyan,
                        activeTrackColor = accentCyan,
                        inactiveTrackColor = ext.trackBackground
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(34.dp)
                        .testTag("radar_timeline_slider")
                )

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
                        tr("Satellite IR Meteosat (EUMETSAT) • Boucle 2h30", "Meteosat IR Satellite (EUMETSAT) • 2.5h loop")
                    } else {
                        tr("Satellite MODIS Terra (NASA GIBS) • Imagerie temps réel", "MODIS Terra Satellite (NASA GIBS) • Live imagery")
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
