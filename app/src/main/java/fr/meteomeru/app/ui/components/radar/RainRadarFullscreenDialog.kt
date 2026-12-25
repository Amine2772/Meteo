package fr.meteomeru.app.ui.components.radar

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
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
import fr.meteomeru.app.data.api.SatelliteTimelineFrame
import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.ui.components.RadarArrivalBadge
import fr.meteomeru.app.ui.theme.LocalExtendedColors
import fr.meteomeru.app.ui.theme.LocalWeatherUnits
import fr.meteomeru.app.ui.theme.WeatherCyan
import fr.meteomeru.app.ui.theme.term
import fr.meteomeru.app.ui.util.IosLiquidModal
import fr.meteomeru.app.ui.util.LocalModalMorphOrigin
import fr.meteomeru.app.ui.util.WeatherFormatters
import fr.meteomeru.app.ui.util.bounceClick
import fr.meteomeru.app.util.tr
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.roundToInt

/**
 * Fullscreen interactive rain radar modal with unlimited panning (dynamic slippy tile shifting),
 * 5x5 live tile preloading, 3-mode layer switcher (Pluie / Hybride / Satellite),
 * smooth GPU crossfade, concentric distance rings (10 / 25 / 50 km), and wind vector arrow.
 */
@Composable
internal fun FullscreenRainRadarDialog(
    city: CityLocation,
    timeline: RainRadarTimeline?,
    satelliteTimeline: List<SatelliteTimelineFrame>,
    frameIndex: Int,
    satFrameIndex: Int,
    frameTimeLabel: String,
    isPlaying: Boolean,
    isFastPlayback: Boolean,
    areAnimationsAllowed: Boolean,
    initialZoom: Int,
    selectedLayer: RadarMapLayer,
    arrivalBadge: RadarArrivalBadge,
    windSpeedKmh: Double,
    windDirectionDeg: Int,
    onSelectLayer: (RadarMapLayer) -> Unit,
    onFrameIndexChange: (Int) -> Unit,
    onSatFrameIndexChange: (Int) -> Unit,
    onTogglePlay: () -> Unit,
    onToggleSpeed: () -> Unit,
    onJumpLive: () -> Unit,
    onDismiss: () -> Unit,
    morphOrigin: TransformOrigin = LocalModalMorphOrigin.current
) {
    val ext = LocalExtendedColors.current
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val accentCyan = ext.accentCyan

    var fsZoom by remember { mutableIntStateOf(initialZoom) }
    var tileShiftX by remember(city.id) { mutableIntStateOf(0) }
    var tileShiftY by remember(city.id) { mutableIntStateOf(0) }
    var fsPanX by remember(city.id) { mutableFloatStateOf(0f) }
    var fsPanY by remember(city.id) { mutableFloatStateOf(0f) }

    val fsTiles = remember(city.id) { mutableStateMapOf<String, ImageBitmap>() }
    DisposableEffect(city.id) {
        onDispose { fsTiles.clear() }
    }

    val (cityTileX, cityTileY, fracPair) = remember(city.latitude, city.longitude, fsZoom) {
        RainViewerService.tileCenterAndFraction(city.latitude, city.longitude, fsZoom)
    }
    val (fracX, fracY) = fracPair
    val viewCenterX = cityTileX + tileShiftX
    val viewCenterY = cityTileY + tileShiftY
    val viewCenterLatLon = remember(fsZoom, viewCenterX, viewCenterY, fracX, fracY) {
        RainViewerService.tileCenterLatLon(fsZoom, viewCenterX + fracX, viewCenterY + fracY)
    }
    val fsIsEumetsat = remember(viewCenterLatLon) {
        RainViewerService.isWithinEumetsatCoverage(viewCenterLatLon.first, viewCenterLatLon.second)
    }
    val activeSatTimeline = remember(fsIsEumetsat, satelliteTimeline) {
        if (fsIsEumetsat && satelliteTimeline.isEmpty()) RainViewerService.buildEumetsatTimeline()
        else satelliteTimeline
    }

    val wantsRadar = selectedLayer == RadarMapLayer.RAIN_RADAR || selectedLayer == RadarMapLayer.HYBRID
    val wantsSatellite = selectedLayer == RadarMapLayer.SATELLITE_IR || selectedLayer == RadarMapLayer.HYBRID

    val activeFrame = timeline?.frames?.getOrNull(frameIndex)
    val activeSatFrame = if (fsIsEumetsat) activeSatTimeline.getOrNull(satFrameIndex.coerceIn(0, (activeSatTimeline.size - 1).coerceAtLeast(0))) else null

    // Smooth GPU crossfade states
    val radarCrossfade = rememberRadarCrossfade(
        targetKey = if (wantsRadar) activeFrame?.path else null,
        enabled = areAnimationsAllowed,
        durationMs = if (isFastPlayback) 300 else 600
    )
    val satCrossfade = rememberRadarCrossfade(
        targetKey = if (wantsSatellite && fsIsEumetsat) activeSatFrame?.isoUtc else null,
        enabled = areAnimationsAllowed,
        durationMs = if (isFastPlayback) 460 else 860
    )
    val overlayPaints = rememberRadarOverlayPaints()
    val windUnit = LocalWeatherUnits.current.windSpeed
    val windSpeedLabel = remember(windSpeedKmh, windUnit) {
        WeatherFormatters.formatWindSpeed(windSpeedKmh, windUnit)
    }

    // Dynamic 5x5 basemap & labels loading around panned center
    LaunchedEffect(viewCenterX, viewCenterY, fsZoom, ext.isDark) {
        val requests = buildList {
            for (dy in -2..2) {
                for (dx in -2..2) {
                    val ty = viewCenterY + dy
                    if (RainViewerService.isValidTileY(ty, fsZoom)) {
                        add(RainViewerService.buildBasemapTileUrl(fsZoom, viewCenterX + dx, ty, ext.isDark) to true)
                        add(RainViewerService.buildBasemapLabelsTileUrl(fsZoom, viewCenterX + dx, ty, ext.isDark) to false)
                    }
                }
            }
        }
        val keep = requests.mapTo(HashSet<String>(requests.size)) { it.first }
        try {
            val loaded = coroutineScope {
                val sem = Semaphore(6)
                requests.map { (url, isOpaque) ->
                    async {
                        sem.withPermit {
                            val bmp = RainViewerService.getCachedTile(url)
                                ?: RainViewerService.loadTile(url, isOpaqueBasemap = isOpaque, noStore = city.isGps)
                            if (bmp != null) url to bmp else null
                        }
                    }
                }.awaitAll().filterNotNull()
            }
            val updates = loaded.filter { (url, bmp) -> fsTiles[url] !== bmp }
            if (updates.isNotEmpty()) {
                fsTiles.putAll(updates.toMap())
            }
        } finally {
            fsTiles.keys.toList().forEach { key ->
                if (RainViewerService.isBasemapTileUrl(key) && key !in keep) {
                    fsTiles.remove(key)
                }
            }
        }
    }

    // Dynamic 5x5 radar precipitation loading (RAIN_RADAR & HYBRID)
    LaunchedEffect(timeline, frameIndex, viewCenterX, viewCenterY, fsZoom, wantsRadar) {
        if (!wantsRadar) {
            fsTiles.keys.toList().forEach { key ->
                if (!RainViewerService.isBasemapTileUrl(key) && !RainViewerService.isSatelliteTileUrl(key)) {
                    fsTiles.remove(key)
                }
            }
            return@LaunchedEffect
        }
        val tl = timeline ?: return@LaunchedEffect
        val currFrame = tl.frames.getOrNull(frameIndex)
        val nextFrame = if (tl.frames.size > 1) tl.frames[(frameIndex + 1) % tl.frames.size] else null
        var allRadarLoaded = true
        for (dy in -2..2) {
            if (!allRadarLoaded) break
            val ty = viewCenterY + dy
            if (!RainViewerService.isValidTileY(ty, fsZoom)) continue
            for (dx in -2..2) {
                val tx = viewCenterX + dx
                if (currFrame != null && fsTiles[RainViewerService.buildRadarTileUrl(tl.host, currFrame.path, fsZoom, tx, ty)] == null) {
                    allRadarLoaded = false
                    break
                }
                if (nextFrame != null && fsTiles[RainViewerService.buildRadarTileUrl(tl.host, nextFrame.path, fsZoom, tx, ty)] == null) {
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
        val retainFrames = buildList {
            tl.frames.getOrNull(frameIndex)?.let { add(it) }
            if (tl.frames.size > 1) {
                add(tl.frames[(frameIndex + 1) % tl.frames.size])
                add(tl.frames[(frameIndex - 1 + tl.frames.size) % tl.frames.size])
            }
        }
        val keepRadar = HashSet<String>(75)
        for (frame in retainFrames) {
            for (dy in -2..2) {
                for (dx in -2..2) {
                    val ty = viewCenterY + dy
                    if (RainViewerService.isValidTileY(ty, fsZoom)) {
                        keepRadar.add(RainViewerService.buildRadarTileUrl(tl.host, frame.path, fsZoom, viewCenterX + dx, ty))
                    }
                }
            }
        }
        val urls = framesToLoad.flatMap { frame ->
            buildList {
                for (dy in -2..2) {
                    for (dx in -2..2) {
                        val ty = viewCenterY + dy
                        if (RainViewerService.isValidTileY(ty, fsZoom)) {
                            add(RainViewerService.buildRadarTileUrl(tl.host, frame.path, fsZoom, viewCenterX + dx, ty))
                        }
                    }
                }
            }
        }.distinct()
        try {
            val loaded = coroutineScope {
                val sem = Semaphore(6)
                urls.map { url ->
                    async {
                        sem.withPermit {
                            val bmp = RainViewerService.getCachedTile(url) ?: RainViewerService.loadTile(url, noStore = city.isGps)
                            if (bmp != null) url to bmp else null
                        }
                    }
                }.awaitAll().filterNotNull()
            }
            val updates = loaded.filter { (url, bmp) -> fsTiles[url] !== bmp }
            if (updates.isNotEmpty()) {
                fsTiles.putAll(updates.toMap())
            }
        } finally {
            fsTiles.keys.toList().forEach { key ->
                if (!RainViewerService.isBasemapTileUrl(key) &&
                    !RainViewerService.isSatelliteTileUrl(key) &&
                    key !in keepRadar
                ) {
                    fsTiles.remove(key)
                }
            }
        }
    }

    // Dynamic 5x5 Satellite IR loading (SATELLITE_IR & HYBRID) with 6-step EUMETSAT timeline
    LaunchedEffect(viewCenterX, viewCenterY, fsZoom, wantsSatellite, viewCenterLatLon, satFrameIndex, activeSatTimeline, fsIsEumetsat) {
        if (!wantsSatellite) {
            fsTiles.keys.toList().forEach { key ->
                if (RainViewerService.isSatelliteTileUrl(key)) {
                    fsTiles.remove(key)
                }
            }
            return@LaunchedEffect
        }
        val safeIdx = if (activeSatTimeline.isNotEmpty()) satFrameIndex.coerceIn(0, activeSatTimeline.lastIndex) else 0
        val currSatIso: String? = if (fsIsEumetsat && activeSatTimeline.isNotEmpty()) {
            activeSatTimeline.getOrNull(safeIdx)?.isoUtc
        } else {
            null
        }
        val nextSatIso: String? = if (fsIsEumetsat && activeSatTimeline.size > 1) {
            activeSatTimeline[(safeIdx + 1) % activeSatTimeline.size].isoUtc
        } else {
            null
        }
        var allSatLoaded = true
        for (dy in -2..2) {
            if (!allSatLoaded) break
            val ty = viewCenterY + dy
            if (!RainViewerService.isValidTileY(ty, fsZoom)) continue
            for (dx in -2..2) {
                val tx = viewCenterX + dx
                if (fsTiles[RainViewerService.buildSatelliteTileUrlForMapZoom(fsZoom, tx, ty, viewCenterLatLon.first, viewCenterLatLon.second, currSatIso)] == null) {
                    allSatLoaded = false
                    break
                }
                if (nextSatIso != null && fsTiles[RainViewerService.buildSatelliteTileUrlForMapZoom(fsZoom, tx, ty, viewCenterLatLon.first, viewCenterLatLon.second, nextSatIso)] == null) {
                    allSatLoaded = false
                    break
                }
            }
        }
        if (allSatLoaded) return@LaunchedEffect

        val satTimesToLoad: List<String?> = if (fsIsEumetsat && activeSatTimeline.isNotEmpty()) {
            buildList {
                currSatIso?.let { add(it) }
                nextSatIso?.let { add(it) }
            }
        } else {
            listOf(null)
        }
        val retainTimes: List<String?> = if (fsIsEumetsat && activeSatTimeline.isNotEmpty()) {
            val safeIdx = satFrameIndex.coerceIn(0, activeSatTimeline.lastIndex)
            buildList {
                activeSatTimeline.getOrNull(safeIdx)?.isoUtc?.let { add(it) }
                if (activeSatTimeline.size > 1) {
                    add(activeSatTimeline[(safeIdx + 1) % activeSatTimeline.size].isoUtc)
                    add(activeSatTimeline[(safeIdx - 1 + activeSatTimeline.size) % activeSatTimeline.size].isoUtc)
                }
            }
        } else {
            listOf(null)
        }
        val keepSat = HashSet<String>(75)
        for (iso in retainTimes) {
            for (dy in -2..2) {
                for (dx in -2..2) {
                    val ty = viewCenterY + dy
                    if (RainViewerService.isValidTileY(ty, fsZoom)) {
                        keepSat.add(
                            RainViewerService.buildSatelliteTileUrlForMapZoom(
                                fsZoom, viewCenterX + dx, ty, viewCenterLatLon.first, viewCenterLatLon.second, iso
                            )
                        )
                    }
                }
            }
        }
        val urls = satTimesToLoad.flatMap { iso ->
            buildList {
                for (dy in -2..2) {
                    for (dx in -2..2) {
                        val ty = viewCenterY + dy
                        if (RainViewerService.isValidTileY(ty, fsZoom)) {
                            add(
                                RainViewerService.buildSatelliteTileUrlForMapZoom(
                                    fsZoom, viewCenterX + dx, ty, viewCenterLatLon.first, viewCenterLatLon.second, iso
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
                urls.map { url ->
                    async {
                        sem.withPermit {
                            val isOpaque = RainViewerService.isOpaqueSatelliteUrl(url)
                            val bmp = RainViewerService.getCachedTile(url)
                                ?: RainViewerService.loadTile(url, isOpaqueBasemap = isOpaque, noStore = city.isGps)
                            if (bmp != null) url to bmp else null
                        }
                    }
                }.awaitAll().filterNotNull()
            }
            val updates = loaded.filter { (url, bmp) -> fsTiles[url] !== bmp }
            if (updates.isNotEmpty()) {
                fsTiles.putAll(updates.toMap())
            }
        } finally {
            fsTiles.keys.toList().forEach { key ->
                if (RainViewerService.isSatelliteTileUrl(key) && key !in keepSat) {
                    fsTiles.remove(key)
                }
            }
        }
    }

    IosLiquidModal(
        onDismissRequest = onDismiss,
        dismissOnBackPress = true,
        dismissOnClickOutside = false,
        morphOrigin = morphOrigin
    ) { requestDismiss ->
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .testTag("rain_radar_fullscreen_dialog"),
            color = if (ext.isDark) Color(0xFF07101E) else Color(0xFFDDE8F4)
        ) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val viewportWidthPx = with(density) { maxWidth.toPx() }
                val viewportHeightPx = with(density) { maxHeight.toPx() }
                val tilePx = maxOf(viewportWidthPx / 2.25f, viewportHeightPx / 4.2f, 256f)
                val isPanned = tileShiftX != 0 || tileShiftY != 0 || abs(fsPanX) > 4f || abs(fsPanY) > 4f
                val latestFsZoom by rememberUpdatedState(fsZoom)
                val latestCityTileY by rememberUpdatedState(cityTileY)
                val latestTileShiftX by rememberUpdatedState(tileShiftX)
                val latestTileShiftY by rememberUpdatedState(tileShiftY)
                val latestFsPanX by rememberUpdatedState(fsPanX)
                val latestFsPanY by rememberUpdatedState(fsPanY)

                fun updateZoomPreservingCenter(newZoom: Int) {
                    val clampedNew = newZoom.coerceIn(RainViewerService.MIN_RADAR_ZOOM, RainViewerService.MAX_MAP_ZOOM)
                    val oldZoom = latestFsZoom
                    if (clampedNew == oldZoom) return
                    val (oldCtx, oldCty, oldFrac) = RainViewerService.tileCenterAndFraction(city.latitude, city.longitude, oldZoom)
                    val oldGlobalX = oldCtx + oldFrac.first + latestTileShiftX - (latestFsPanX / tilePx).toDouble()
                    val oldGlobalY = oldCty + oldFrac.second + latestTileShiftY - (latestFsPanY / tilePx).toDouble()
                    val scale = 2.0.pow((clampedNew - oldZoom).toDouble())
                    val newGlobalX = oldGlobalX * scale
                    val newGlobalY = oldGlobalY * scale
                    val (newCtx, newCty, newFrac) = RainViewerService.tileCenterAndFraction(city.latitude, city.longitude, clampedNew)
                    val deltaX = newGlobalX - (newCtx + newFrac.first)
                    val deltaY = newGlobalY - (newCty + newFrac.second)
                    val maxTileY = (1 shl clampedNew) - 1
                    val nextShiftX = round(deltaX).toInt()
                    val nextShiftY = round(deltaY).toInt().coerceIn(-newCty, maxTileY - newCty)
                    val nextPanX = ((nextShiftX - deltaX) * tilePx).toFloat()
                    var nextPanY = ((nextShiftY - deltaY) * tilePx).toFloat().coerceIn(-tilePx * 0.5f, tilePx * 0.5f)
                    if (!RainViewerService.isValidTileY(newCty + nextShiftY - 1, clampedNew) && nextPanY > tilePx * 0.5f) {
                        nextPanY = tilePx * 0.5f
                    }
                    if (!RainViewerService.isValidTileY(newCty + nextShiftY + 1, clampedNew) && nextPanY < -tilePx * 0.5f) {
                        nextPanY = -tilePx * 0.5f
                    }
                    fsZoom = clampedNew
                    tileShiftX = nextShiftX
                    tileShiftY = nextShiftY
                    fsPanX = nextPanX
                    fsPanY = nextPanY
                }

                fun applyFreePan(dx: Float, dy: Float) {
                    val activeZoom = latestFsZoom
                    val baseTileY = latestCityTileY
                    var nextPanX = fsPanX + dx
                    var nextPanY = fsPanY + dy
                    var nextShiftX = tileShiftX
                    var nextShiftY = tileShiftY
                    val shiftThreshold = tilePx * 0.5f
                    while (nextPanX > shiftThreshold) {
                        nextPanX -= tilePx
                        nextShiftX -= 1
                    }
                    while (nextPanX < -shiftThreshold) {
                        nextPanX += tilePx
                        nextShiftX += 1
                    }
                    while (nextPanY > shiftThreshold && RainViewerService.isValidTileY(baseTileY + nextShiftY - 1, activeZoom)) {
                        nextPanY -= tilePx
                        nextShiftY -= 1
                    }
                    while (nextPanY < -shiftThreshold && RainViewerService.isValidTileY(baseTileY + nextShiftY + 1, activeZoom)) {
                        nextPanY += tilePx
                        nextShiftY += 1
                    }
                    if (!RainViewerService.isValidTileY(baseTileY + nextShiftY - 1, activeZoom) && nextPanY > tilePx * 0.5f) {
                        nextPanY = tilePx * 0.5f
                    }
                    if (!RainViewerService.isValidTileY(baseTileY + nextShiftY + 1, activeZoom) && nextPanY < -tilePx * 0.5f) {
                        nextPanY = -tilePx * 0.5f
                    }
                    fsPanX = nextPanX
                    fsPanY = nextPanY
                    tileShiftX = nextShiftX
                    tileShiftY = nextShiftY
                }

                // Fullscreen Slippy Map Canvas with unlimited pan, double-tap & continuous pinch zoom
                val fsViewportDesc = when (selectedLayer) {
                    RadarMapLayer.HYBRID -> tr(
                        "Carte radar pluie et nuages plein écran pour ${city.localizedDisplayName()}, zoom $fsZoom. Glisser pour déplacer, pincer ou double-toucher pour zoomer.",
                        "Fullscreen rain and cloud radar map for ${city.localizedDisplayName()}, zoom $fsZoom. Drag to pan, pinch or double-tap to zoom."
                    )
                    RadarMapLayer.SATELLITE_IR -> tr(
                        "Carte satellite des nuages plein écran pour ${city.localizedDisplayName()}, zoom $fsZoom. Glisser pour déplacer, pincer ou double-toucher pour zoomer.",
                        "Fullscreen satellite cloud map for ${city.localizedDisplayName()}, zoom $fsZoom. Drag to pan, pinch or double-tap to zoom."
                    )
                    RadarMapLayer.RAIN_RADAR -> tr(
                        "Carte radar des précipitations plein écran pour ${city.localizedDisplayName()}, zoom $fsZoom. Glisser pour déplacer, pincer ou double-toucher pour zoomer.",
                        "Fullscreen precipitation radar map for ${city.localizedDisplayName()}, zoom $fsZoom. Drag to pan, pinch or double-tap to zoom."
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .semantics {
                            contentDescription = fsViewportDesc
                        }
                        .pointerInput(city.id, tilePx) {
                            detectTapGestures(
                                onDoubleTap = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    updateZoomPreservingCenter(RainViewerService.nextDoubleTapZoom(latestFsZoom))
                                }
                            )
                        }
                        .pointerInput(city.id, tilePx) {
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false)
                                var isPanning = false
                                var totalPanX = 0f
                                var totalPanY = 0f
                                var cumulativeZoom = 1f
                                val touchSlop = viewConfiguration.touchSlop
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val pressed = event.changes.filter { it.pressed }
                                    if (pressed.isEmpty()) break
                                    if (pressed.size >= 2) {
                                        isPanning = true
                                        val zc = event.calculateZoom()
                                        val pc = event.calculatePan()
                                        if (zc != 1f) {
                                            cumulativeZoom *= zc
                                            val currentZ = latestFsZoom
                                            if (cumulativeZoom >= 1.30f && currentZ < RainViewerService.MAX_MAP_ZOOM) {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                updateZoomPreservingCenter(currentZ + 1)
                                                cumulativeZoom = 1f
                                            } else if (cumulativeZoom <= 0.76f && currentZ > RainViewerService.MIN_RADAR_ZOOM) {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                updateZoomPreservingCenter(currentZ - 1)
                                                cumulativeZoom = 1f
                                            }
                                        }
                                        if (pc != Offset.Zero) {
                                            applyFreePan(pc.x, pc.y)
                                        }
                                        pressed.forEach { it.consume() }
                                    } else {
                                        val ch = pressed.first()
                                        val delta = ch.position - ch.previousPosition
                                        totalPanX += delta.x
                                        totalPanY += delta.y
                                        if (!isPanning && (abs(totalPanX) > touchSlop || abs(totalPanY) > touchSlop)) {
                                            isPanning = true
                                        }
                                        if (isPanning && delta != Offset.Zero) {
                                            applyFreePan(delta.x, delta.y)
                                            ch.consume()
                                        }
                                    }
                                }
                            }
                        }
                ) {
                    val prevRadarPath = radarCrossfade.previousKey
                    val prevSatIso = satCrossfade.previousKey
                    val fsTileSpecs = remember(
                        viewCenterX, viewCenterY, fsZoom, ext.isDark,
                        timeline?.host, activeFrame?.path, prevRadarPath,
                        selectedLayer, viewCenterLatLon, activeSatFrame?.isoUtc, prevSatIso
                    ) {
                        val list = ArrayList<RadarTileDrawSpec>(25)
                        for (dy in -2..2) {
                            for (dx in -2..2) {
                                val ty = viewCenterY + dy
                                if (!RainViewerService.isValidTileY(ty, fsZoom)) continue
                                val tx = viewCenterX + dx
                                val radarUrl = if (wantsRadar && timeline != null && activeFrame != null) {
                                    RainViewerService.buildRadarTileUrl(timeline.host, activeFrame.path, fsZoom, tx, ty)
                                } else null
                                val prevRadarUrl = if (wantsRadar && timeline != null && prevRadarPath != null) {
                                    RainViewerService.buildRadarTileUrl(timeline.host, prevRadarPath, fsZoom, tx, ty)
                                } else null
                                val satelliteUrl = if (wantsSatellite) {
                                    RainViewerService.buildSatelliteTileUrlForMapZoom(
                                        fsZoom, tx, ty, viewCenterLatLon.first, viewCenterLatLon.second, activeSatFrame?.isoUtc
                                    )
                                } else null
                                val prevSatelliteUrl = if (wantsSatellite && fsIsEumetsat && prevSatIso != null) {
                                    RainViewerService.buildSatelliteTileUrlForMapZoom(
                                        fsZoom, tx, ty, viewCenterLatLon.first, viewCenterLatLon.second, prevSatIso
                                    )
                                } else null
                                list.add(
                                    RadarTileDrawSpec(
                                        dx = dx,
                                        dy = dy,
                                        tileX = tx,
                                        tileY = ty,
                                        baseUrl = RainViewerService.buildBasemapTileUrl(fsZoom, tx, ty, ext.isDark),
                                        labelUrl = RainViewerService.buildBasemapLabelsTileUrl(fsZoom, tx, ty, ext.isDark),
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
                    val fsCropCacheW = remember(fsTileSpecs) { IntArray(fsTileSpecs.size) }
                    val fsCropCacheH = remember(fsTileSpecs) { IntArray(fsTileSpecs.size) }
                    val fsCropCache = remember(fsTileSpecs) { arrayOfNulls<RadarSubTileCrop>(fsTileSpecs.size) }
                    val fsSatCropCacheW = remember(fsTileSpecs) { IntArray(fsTileSpecs.size) }
                    val fsSatCropCacheH = remember(fsTileSpecs) { IntArray(fsTileSpecs.size) }
                    val fsSatCropCache = remember(fsTileSpecs) { arrayOfNulls<RadarSubTileCrop>(fsTileSpecs.size) }

                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val tileIntSize = IntSize(tilePx.roundToInt() + 1, tilePx.roundToInt() + 1)
                        val anchorX = size.width / 2f + fsPanX
                        val anchorY = size.height / 2f + fsPanY
                        val viewTileLeft = anchorX - (fracX * tilePx).toFloat()
                        val viewTileTop = anchorY - (fracY * tilePx).toFloat()

                        // 1. Basemap
                        for (i in fsTileSpecs.indices) {
                            val spec = fsTileSpecs[i]
                            fsTiles[spec.baseUrl]?.let { bmp ->
                                drawImage(
                                    image = bmp,
                                    dstOffset = IntOffset((viewTileLeft + spec.dx * tilePx).roundToInt(), (viewTileTop + spec.dy * tilePx).roundToInt()),
                                    dstSize = tileIntSize
                                )
                            }
                        }

                        // 2. Satellite IR clouds (underneath radar in HYBRID mode)
                        val isFlowActive = isPlaying && areAnimationsAllowed
                        if (wantsSatellite) {
                            val satAlpha = when {
                                selectedLayer == RadarMapLayer.HYBRID && fsIsEumetsat -> 0.56f
                                selectedLayer == RadarMapLayer.HYBRID -> 0.65f
                                fsIsEumetsat -> 0.72f
                                else -> 0.85f
                            }
                            val satAdvection = if (isFlowActive && fsIsEumetsat) {
                                RadarWindAdvectionMath.computeFrameAdvectionPx(
                                    windSpeedKmh = windSpeedKmh,
                                    windDirectionDeg = windDirectionDeg,
                                    frameDeltaMinutes = 30.0,
                                    latitudeDeg = viewCenterLatLon.first,
                                    zoom = fsZoom,
                                    tilePx = tilePx
                                )
                            } else Offset.Zero
                            drawCrossfadedSatelliteLayer(
                                specs = fsTileSpecs,
                                tiles = fsTiles,
                                cropCache = fsSatCropCache,
                                cropCacheW = fsSatCropCacheW,
                                cropCacheH = fsSatCropCacheH,
                                originLeft = viewTileLeft,
                                originTop = viewTileTop,
                                tilePx = tilePx,
                                tileIntSize = tileIntSize,
                                mapZoom = fsZoom,
                                targetAlpha = satAlpha,
                                crossfadeProgress = if (fsIsEumetsat) satCrossfade.progress.value else 1f,
                                advectDxPx = satAdvection.x,
                                advectDyPx = satAdvection.y
                            )
                        }

                        // 3. RainViewer precipitation nuclei (ON TOP of clouds in HYBRID mode)
                        if (wantsRadar && timeline != null && activeFrame != null) {
                            val radarAdvection = if (isFlowActive) {
                                RadarWindAdvectionMath.computeFrameAdvectionPx(
                                    windSpeedKmh = windSpeedKmh,
                                    windDirectionDeg = windDirectionDeg,
                                    frameDeltaMinutes = 10.0,
                                    latitudeDeg = viewCenterLatLon.first,
                                    zoom = fsZoom,
                                    tilePx = tilePx
                                )
                            } else Offset.Zero
                            drawCrossfadedRadarLayer(
                                specs = fsTileSpecs,
                                tiles = fsTiles,
                                cropCache = fsCropCache,
                                cropCacheW = fsCropCacheW,
                                cropCacheH = fsCropCacheH,
                                originLeft = viewTileLeft,
                                originTop = viewTileTop,
                                tilePx = tilePx,
                                tileIntSize = tileIntSize,
                                mapZoom = fsZoom,
                                targetAlpha = if (selectedLayer == RadarMapLayer.HYBRID) 0.82f else 0.78f,
                                crossfadeProgress = radarCrossfade.progress.value,
                                advectDxPx = radarAdvection.x,
                                advectDyPx = radarAdvection.y
                            )
                        }

                        // 4. Crisp Geographic Labels
                        for (i in fsTileSpecs.indices) {
                            val spec = fsTileSpecs[i]
                            fsTiles[spec.labelUrl]?.let { lBmp ->
                                drawImage(
                                    image = lBmp,
                                    dstOffset = IntOffset((viewTileLeft + spec.dx * tilePx).roundToInt(), (viewTileTop + spec.dy * tilePx).roundToInt()),
                                    dstSize = tileIntSize,
                                    alpha = 0.92f
                                )
                            }
                        }

                        // 5. Distance Rings (10 / 25 / 50 km) + Wind Vector Arrow + City Pin
                        val pinX = anchorX - tileShiftX * tilePx
                        val pinY = anchorY - tileShiftY * tilePx
                        val pinCenter = Offset(pinX, pinY)

                        drawDistanceRingsAndWindArrow(
                            pinCenter = pinCenter,
                            cityLatitude = city.latitude,
                            zoom = fsZoom,
                            tilePx = tilePx,
                            windSpeedKmh = windSpeedKmh,
                            windDirectionDeg = windDirectionDeg,
                            windSpeedLabel = windSpeedLabel,
                            accentColor = WeatherCyan,
                            paints = overlayPaints
                        )

                        if (pinX in -40f..(size.width + 40f) && pinY in -40f..(size.height + 40f)) {
                            drawCircle(color = accentCyan.copy(alpha = 0.28f), radius = 16.dp.toPx(), center = pinCenter)
                            drawCircle(color = Color.White, radius = 7.dp.toPx(), center = pinCenter)
                            drawCircle(color = accentCyan, radius = 4.5.dp.toPx(), center = pinCenter)
                        }
                    }
                }

                // Top HUD Bar
                Row(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .systemBarsPadding()
                        .displayCutoutPadding()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xCC091426))
                            .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(14.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Radar,
                            contentDescription = null,
                            tint = WeatherCyan,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = tr("Radar Plein Écran • ${city.localizedDisplayName()}", "Fullscreen Radar • ${city.localizedDisplayName()}"),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = tr("Zoom $fsZoom • Glissez librement", "Zoom $fsZoom • Pan freely"),
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = Color(0xFFCBD5E1),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xCC091426))
                                .border(1.dp, WeatherCyan.copy(alpha = 0.50f), RoundedCornerShape(12.dp))
                                .bounceClick(pressedScale = 0.95f) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onJumpLive()
                                }
                                .padding(horizontal = 10.dp, vertical = 7.dp)
                        ) {
                            Text(
                                text = frameTimeLabel,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 11.sp),
                                color = WeatherCyan,
                                maxLines = 1,
                                softWrap = false
                            )
                        }

                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .bounceClick(pressedScale = 0.88f, role = Role.Button) { requestDismiss() }
                                .testTag("radar_fullscreen_close_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xCC091426))
                                    .border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = tr("Fermer le plein écran", "Close fullscreen"),
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }

                // Right-side Floating Zoom / Recenter Dock
                Column(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .systemBarsPadding()
                        .displayCutoutPadding()
                        .padding(end = 12.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xCC091426))
                        .border(1.dp, Color.White.copy(alpha = 0.20f), RoundedCornerShape(14.dp)),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    IconButton(
                        onClick = {
                            if (fsZoom < RainViewerService.MAX_MAP_ZOOM) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                updateZoomPreservingCenter(fsZoom + 1)
                            }
                        },
                        enabled = fsZoom < RainViewerService.MAX_MAP_ZOOM
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = tr("Zoomer", "Zoom in"),
                            tint = if (fsZoom < RainViewerService.MAX_MAP_ZOOM) Color.White else Color.White.copy(alpha = 0.35f)
                        )
                    }
                    IconButton(
                        onClick = {
                            if (fsZoom > RainViewerService.MIN_RADAR_ZOOM) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                updateZoomPreservingCenter(fsZoom - 1)
                            }
                        },
                        enabled = fsZoom > RainViewerService.MIN_RADAR_ZOOM
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Remove,
                            contentDescription = tr("Dézoomer", "Zoom out"),
                            tint = if (fsZoom > RainViewerService.MIN_RADAR_ZOOM) Color.White else Color.White.copy(alpha = 0.35f)
                        )
                    }
                    IconButton(
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            tileShiftX = 0
                            tileShiftY = 0
                            fsPanX = 0f
                            fsPanY = 0f
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MyLocation,
                            contentDescription = tr("Recentrer sur ${city.localizedDisplayName()}", "Recenter on ${city.localizedDisplayName()}"),
                            tint = if (isPanned) Color(0xFFFBBF24) else WeatherCyan
                        )
                    }
                }

                // Bottom Timeline & Legend Floating Glass Bar
                val isSatOnly = selectedLayer == RadarMapLayer.SATELLITE_IR
                val activeCount = if (isSatOnly) {
                    if (fsIsEumetsat) activeSatTimeline.size.coerceAtLeast(1) else 1
                } else {
                    timeline?.frames?.size ?: 1
                }
                val activeIdx = if (isSatOnly) satFrameIndex else frameIndex
                val canScrub = activeCount > 1

                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .systemBarsPadding()
                        .displayCutoutPadding()
                        .padding(horizontal = 14.dp, vertical = 14.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(Color(0xD9091426))
                        .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(24.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .bounceClick(pressedScale = 0.94f, role = Role.Button) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onTogglePlay()
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(WeatherCyan.copy(alpha = 0.22f))
                                    .border(1.dp, WeatherCyan.copy(alpha = 0.55f), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = if (isPlaying) {
                                        tr("Mettre en pause le radar", "Pause radar animation")
                                    } else {
                                        tr("Lire l'animation radar", "Play radar animation")
                                    },
                                    tint = WeatherCyan,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        // Keep value-driven Slider overload for smooth external playback-timer synchronization.
                        @Suppress("DEPRECATION")
                        Slider(
                            value = activeIdx.toFloat().coerceIn(0f, (activeCount - 1).coerceAtLeast(0).toFloat()),
                            onValueChange = { newVal ->
                                val idx = newVal.roundToInt().coerceIn(0, (activeCount - 1).coerceAtLeast(0))
                                if (isSatOnly) onSatFrameIndexChange(idx) else onFrameIndexChange(idx)
                            },
                            enabled = canScrub,
                            valueRange = 0f..(activeCount - 1).coerceAtLeast(1).toFloat(),
                            steps = (activeCount - 2).coerceAtLeast(0),
                            colors = SliderDefaults.colors(
                                thumbColor = WeatherCyan,
                                activeTrackColor = WeatherCyan,
                                inactiveTrackColor = Color.White.copy(alpha = 0.18f)
                            ),
                            modifier = Modifier.weight(1f).height(34.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        val fsSpeedDesc = if (isFastPlayback) {
                            tr("Vitesse de lecture 2 fois, toucher pour passer à 1 fois", "Playback speed 2x, tap to switch to 1x")
                        } else {
                            tr("Vitesse de lecture 1 fois, toucher pour passer à 2 fois", "Playback speed 1x, tap to switch to 2x")
                        }
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .semantics {
                                    contentDescription = fsSpeedDesc
                                }
                                .bounceClick(pressedScale = 0.94f, role = Role.Button) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onToggleSpeed()
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .height(34.dp)
                                    .width(38.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (isFastPlayback) WeatherCyan.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.10f))
                                    .border(1.dp, if (isFastPlayback) WeatherCyan.copy(alpha = 0.60f) else Color.White.copy(alpha = 0.20f), RoundedCornerShape(10.dp)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (isFastPlayback) "2×" else "1×",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 11.sp),
                                    color = if (isFastPlayback) WeatherCyan else Color.White
                                )
                            }
                        }
                    }

                    // 3-mode Draggable Liquid Glass layer switcher (Pluie ↔ Hybride ↔ Satellite)
                    RadarLayerSwitcher(
                        selectedLayer = selectedLayer,
                        onSelectLayer = onSelectLayer,
                        accentColor = WeatherCyan,
                        inactiveTextColor = Color(0xFFCBD5E1)
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = (if (arrivalBadge.isWet) "💧 " else "✓ ") + arrivalBadge.label,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                            color = if (arrivalBadge.isWet) Color(0xFF7DD3FC) else Color(0xFF6EE7B7),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        if (selectedLayer == RadarMapLayer.SATELLITE_IR) {
                            Text(
                                text = if (fsIsEumetsat) {
                                    term(
                                        "Nuages • Boucle 2h30",
                                        "Clouds • 2.5h loop",
                                        "EUMETSAT IR • Boucle 2h30",
                                        "EUMETSAT IR • 2.5h loop"
                                    )
                                } else {
                                    term(
                                        "Nuages • Temps réel",
                                        "Clouds • Live",
                                        "NASA GIBS MODIS",
                                        "NASA GIBS MODIS"
                                    )
                                },
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                                color = Color(0xFFCBD5E1)
                            )
                        } else {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .width(64.dp)
                                        .height(5.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(RADAR_INTENSITY_BRUSH)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = tr("Faible → Orage", "Light → Storm"),
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                                    color = Color(0xFFCBD5E1)
                                )
                            }
                        }
                    }
                    RadarIntensityLegend(
                        selectedLayer = selectedLayer,
                        textColor = Color(0xFFCBD5E1).copy(alpha = 0.85f)
                    )
                }
            }
        }
    }
}
