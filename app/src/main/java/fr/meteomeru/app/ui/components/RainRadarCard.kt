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
import androidx.compose.material3.Surface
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.meteomeru.app.data.api.RadarSubTileCrop
import fr.meteomeru.app.data.api.RainRadarTimeline
import fr.meteomeru.app.data.api.RadarMapLayer
import fr.meteomeru.app.data.api.RainViewerService
import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.data.model.MinutelyRainSlot
import fr.meteomeru.app.ui.util.LiquidGlassSegmentedBar
import fr.meteomeru.app.ui.theme.LocalExtendedColors
import fr.meteomeru.app.ui.theme.WeatherCyan
import fr.meteomeru.app.ui.util.IosLiquidModal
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
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.roundToInt

/**
 * Interactive Live Rain Radar Map Card powered by RainViewer API + keyless ArcGIS Canvas basemap & reference label tiles.
 * Features animated past + nowcast precipitation loop, pan/zoom controls, city pin, and intensity legend.
 */
private val RADAR_INTENSITY_BRUSH = Brush.horizontalGradient(
    listOf(
        Color(0xFF7DD3FC), // Bruine (Universal Blue)
        Color(0xFF0EA5E9), // Pluie faible
        Color(0xFF2563EB), // Modérée
        Color(0xFFFACC15), // Forte
        Color(0xFFEF4444), // Orage / Grêle
        Color(0xFFC026D3)  // Grêle sévère / Neige (snow=1)
    )
)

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

private class RadarTileDrawSpec(
    val dx: Int,
    val dy: Int,
    val tileX: Int,
    val tileY: Int,
    val baseUrl: String,
    val labelUrl: String,
    val radarUrl: String?,
    val satelliteUrl: String? = null
)

@Composable
fun RainRadarCard(
    city: CityLocation,
    timezoneId: String = "Europe/Paris",
    isActivePage: Boolean = true,
    minutely15Rain: List<MinutelyRainSlot> = emptyList(),
    currentPrecipMm: Double = 0.0,
    onInteractionActiveChange: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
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
    var isPlaying by remember { mutableStateOf(true) }
    var isFastPlayback by remember { mutableStateOf(false) }
    var zoom by remember { mutableIntStateOf(RainViewerService.DEFAULT_MAP_ZOOM) }
    var panOffsetX by remember(city.id) { mutableFloatStateOf(0f) }
    var panOffsetY by remember(city.id) { mutableFloatStateOf(0f) }
    var showFullscreen by remember(city.id) { mutableStateOf(false) }
    val isEn = isEnglish()
    val arrivalBadge = remember(minutely15Rain, currentPrecipMm, isEn) {
        computeRadarArrivalBadge(minutely15Rain, currentPrecipMm)
    }
    val layerOptions = remember { listOf(RadarMapLayer.RAIN_RADAR, RadarMapLayer.SATELLITE_IR) }
    val isEumetsat = remember(city.latitude, city.longitude) {
        RainViewerService.isWithinEumetsatCoverage(city.latitude, city.longitude)
    }

    DisposableEffect(city.id) {
        onDispose { latestOnInteractionChange(false) }
    }

    val loadedTiles = remember(city.id) { mutableStateMapOf<String, ImageBitmap>() }
    DisposableEffect(city.id) {
        onDispose { loadedTiles.clear() }
    }

    // Pause animation automatically when backgrounded, in Power Save Mode, or with animations disabled
    val areAnimationsAllowed = rememberAreAnimationsAllowed()

    // Fetch RainViewer timeline strictly when this page is active & settled (never on pre-composed neighbor pages),
    // and silently refresh if the cached timeline is older than 6 minutes.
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

    // Fetch basemap & reference label tiles strictly when this page is active & not occluded by fullscreen
    LaunchedEffect(isActivePage, showFullscreen, centerTileX, centerTileY, zoom, ext.isDark) {
        if (!isActivePage || showFullscreen) {
            // Release inline ImageBitmaps immediately when off-screen or occluded by fullscreen radar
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
            // Always prune stale basemap/label tiles even when cancelled mid-pan/zoom
            loadedTiles.keys.toList().forEach { key ->
                if (RainViewerService.isBasemapTileUrl(key) && key !in keepBasemap) {
                    loadedTiles.remove(key)
                }
            }
        }
    }

    // Preload radar precipitation tiles strictly in RAIN_RADAR mode
    val currentTimeline = timeline
    val activeFrame = currentTimeline?.frames?.getOrNull(frameIndex)
    LaunchedEffect(isActivePage, showFullscreen, currentTimeline, frameIndex, centerTileX, centerTileY, zoom, selectedLayer) {
        if (!isActivePage || showFullscreen || selectedLayer != RadarMapLayer.RAIN_RADAR) return@LaunchedEffect
        val tl = currentTimeline ?: return@LaunchedEffect
        val framesToLoad = buildList {
            tl.frames.getOrNull(frameIndex)?.let { add(it) }
            if (tl.frames.size > 1) {
                add(tl.frames[(frameIndex + 1) % tl.frames.size])
            }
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
            // Always prune distant radar frames even if playback/zoom cancels mid-load
            loadedTiles.keys.toList().forEach { key ->
                if (!RainViewerService.isBasemapTileUrl(key) && key !in keepRadarKeys) {
                    loadedTiles.remove(key)
                }
            }
        }
    }

    // Independent live Satellite IR loading (never blocked by RainViewer outage or cancelled by playback ticks)
    LaunchedEffect(isActivePage, showFullscreen, centerTileX, centerTileY, zoom, selectedLayer, city.latitude, city.longitude) {
        if (!isActivePage || showFullscreen || selectedLayer != RadarMapLayer.SATELLITE_IR) return@LaunchedEffect
        val satUrls = buildList {
            for (dy in -1..1) {
                for (dx in -1..1) {
                    val ty = centerTileY + dy
                    if (RainViewerService.isValidTileY(ty, zoom)) {
                        add(RainViewerService.buildSatelliteTileUrlForMapZoom(zoom, centerTileX + dx, ty, city.latitude, city.longitude))
                    }
                }
            }
        }.distinct()
        val satSet = satUrls.toHashSet()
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
            // Immediately release unused radar bitmaps when viewing live Satellite IR
            loadedTiles.keys.toList().forEach { key ->
                if (!RainViewerService.isBasemapTileUrl(key) && key !in satSet) {
                    loadedTiles.remove(key)
                }
            }
        }
    }

    // Smooth playback loop across past radar frames (paused automatically in live Satellite IR mode)
    LaunchedEffect(isPlaying, isFastPlayback, isActivePage, areAnimationsAllowed, currentTimeline, selectedLayer) {
        if (selectedLayer != RadarMapLayer.RAIN_RADAR) return@LaunchedEffect
        val tl = currentTimeline ?: return@LaunchedEffect
        if (!isPlaying || !isActivePage || !areAnimationsAllowed || tl.frames.size <= 1) return@LaunchedEffect
        val stepDelayMs = if (isFastPlayback) 340L else 680L
        val lastFrameDelayMs = if (isFastPlayback) 900L else 1400L
        while (true) {
            val isLast = frameIndex == tl.frames.lastIndex
            delay(if (isLast) lastFrameDelayMs else stepDelayMs)
            frameIndex = (frameIndex + 1) % tl.frames.size
        }
    }

    val frameTimeFormatter = remember(timezoneId, isEn) {
        val tz = try { TimeZone.getTimeZone(timezoneId) } catch (_: Exception) { TimeZone.getTimeZone("Europe/Paris") }
        SimpleDateFormat("HH:mm", AppStrings.locale).apply { timeZone = tz }
    }

    val frameTimeLabel = remember(activeFrame, currentTimeline, frameTimeFormatter, isEn, selectedLayer, isEumetsat) {
        if (selectedLayer == RadarMapLayer.SATELLITE_IR) {
            if (isEumetsat) {
                AppStrings.tr("EUMETSAT IR • Direct", "EUMETSAT IR • Live")
            } else {
                AppStrings.tr("NASA MODIS • Direct", "NASA MODIS • Live")
            }
        } else if (activeFrame == null || currentTimeline == null) {
            AppStrings.tr("Chargement...", "Loading...")
        } else {
            val hhmm = frameTimeFormatter.format(Date(activeFrame.timestampSec * 1000L))
            val nowEpochSec = System.currentTimeMillis() / 1000L
            val diffFromWallClockMin = ((activeFrame.timestampSec - nowEpochSec) / 60L).toInt()
            when {
                kotlin.math.abs(diffFromWallClockMin) <= 7 -> "$hhmm • ${AppStrings.tr("Direct", "Live")}"
                diffFromWallClockMin > 0 -> "$hhmm • +${diffFromWallClockMin} min"
                else -> "$hhmm • ${diffFromWallClockMin} min"
            }
        }
    }

    val cardBg = ext.cardBackground
    val cardBorder = ext.cardBorder
    val accentCyan = ext.accentCyan
    val accentAmber = ext.accentAmber

    Box(
        modifier = modifier
            .fillMaxWidth()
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
                            text = tr("Précipitations RainViewer • ${city.name}", "RainViewer precipitation • ${city.name}"),
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Live / Forecast Badge (tap to jump instantly back to Direct)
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
                            val tl = currentTimeline
                            if (tl != null && tl.frames.isNotEmpty()) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                frameIndex = tl.nowIndex.coerceIn(0, tl.frames.lastIndex)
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

            // Interactive Slippy Map Viewport (1-finger pan + 2-finger pinch zoom + double-tap zoom)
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
                val inlineTileSpecs = remember(centerTileX, centerTileY, zoom, ext.isDark, currentTimeline?.host, activeFrame?.path, selectedLayer, city.latitude, city.longitude) {
                    val list = ArrayList<RadarTileDrawSpec>(9)
                    for (dy in -1..1) {
                        for (dx in -1..1) {
                            val ty = centerTileY + dy
                            if (!RainViewerService.isValidTileY(ty, zoom)) continue
                            val tx = centerTileX + dx
                            val radarUrl = if (currentTimeline != null && activeFrame != null) {
                                RainViewerService.buildRadarTileUrl(currentTimeline.host, activeFrame.path, zoom, tx, ty)
                            } else null
                            val satelliteUrl = if (selectedLayer == RadarMapLayer.SATELLITE_IR) {
                                RainViewerService.buildSatelliteTileUrlForMapZoom(zoom, tx, ty, city.latitude, city.longitude)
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
                                    satelliteUrl = satelliteUrl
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

                    // Center point of city on canvas with pan offset
                    val cityScreenX = size.width / 2f + panOffsetX
                    val cityScreenY = size.height / 2f + panOffsetY

                    // Origin of center tile (dx=0, dy=0) so that (fracX, fracY) lands right on (cityScreenX, cityScreenY)
                    val centerTileLeft = cityScreenX - (fracX * tilePx).toFloat()
                    val centerTileTop = cityScreenY - (fracY * tilePx).toFloat()

                    // 1. Draw Basemap 3x3 Tiles
                    for (i in inlineTileSpecs.indices) {
                        val spec = inlineTileSpecs[i]
                        val bmp = loadedTiles[spec.baseUrl]
                        if (bmp != null) {
                            val dstOffset = IntOffset(
                                (centerTileLeft + spec.dx * tilePx).roundToInt(),
                                (centerTileTop + spec.dy * tilePx).roundToInt()
                            )
                            drawImage(
                                image = bmp,
                                dstOffset = dstOffset,
                                dstSize = tileIntSize
                            )
                        }
                    }

                    // 2. Draw RainViewer Precipitation OR Live Satellite Cloud Overlay Tiles
                    if (selectedLayer == RadarMapLayer.SATELLITE_IR) {
                        for (i in inlineTileSpecs.indices) {
                            val spec = inlineTileSpecs[i]
                            val satUrl = spec.satelliteUrl ?: continue
                            val sBmp = loadedTiles[satUrl]
                            if (sBmp != null) {
                                var crop = inlineSatCropCache[i]
                                if (crop == null || inlineSatCropCacheW[i] != sBmp.width || inlineSatCropCacheH[i] != sBmp.height) {
                                    crop = RainViewerService.computeSatelliteSubTileCrop(
                                        tileX = spec.tileX,
                                        tileY = spec.tileY,
                                        mapZoom = zoom,
                                        imageWidth = sBmp.width,
                                        imageHeight = sBmp.height
                                    )
                                    inlineSatCropCache[i] = crop
                                    inlineSatCropCacheW[i] = sBmp.width
                                    inlineSatCropCacheH[i] = sBmp.height
                                }
                                val dstOffset = IntOffset(
                                    (centerTileLeft + spec.dx * tilePx).roundToInt(),
                                    (centerTileTop + spec.dy * tilePx).roundToInt()
                                )
                                drawImage(
                                    image = sBmp,
                                    srcOffset = IntOffset(crop.left, crop.top),
                                    srcSize = IntSize(crop.width, crop.height),
                                    dstOffset = dstOffset,
                                    dstSize = tileIntSize,
                                    alpha = if (isEumetsat) 0.72f else 0.85f,
                                    filterQuality = FilterQuality.Medium
                                )
                            }
                        }
                    } else if (currentTimeline != null && activeFrame != null) {
                        for (i in inlineTileSpecs.indices) {
                            val spec = inlineTileSpecs[i]
                            val radarUrl = spec.radarUrl ?: continue
                            val rBmp = loadedTiles[radarUrl]
                            if (rBmp != null) {
                                var crop = inlineCropCache[i]
                                if (crop == null || inlineCropCacheW[i] != rBmp.width || inlineCropCacheH[i] != rBmp.height) {
                                    crop = RainViewerService.computeRadarSubTileCrop(
                                        tileX = spec.tileX,
                                        tileY = spec.tileY,
                                        zoom = zoom,
                                        imageWidth = rBmp.width,
                                        imageHeight = rBmp.height
                                    )
                                    inlineCropCache[i] = crop
                                    inlineCropCacheW[i] = rBmp.width
                                    inlineCropCacheH[i] = rBmp.height
                                }
                                val dstOffset = IntOffset(
                                    (centerTileLeft + spec.dx * tilePx).roundToInt(),
                                    (centerTileTop + spec.dy * tilePx).roundToInt()
                                )
                                drawImage(
                                    image = rBmp,
                                    srcOffset = IntOffset(crop.left, crop.top),
                                    srcSize = IntSize(crop.width, crop.height),
                                    dstOffset = dstOffset,
                                    dstSize = tileIntSize,
                                    alpha = 0.78f,
                                    filterQuality = FilterQuality.Medium
                                )
                            }
                        }
                    }

                    // 3. Draw Geographic Labels 3x3 Overlay above precipitation so city names remain legible under rain
                    for (i in inlineTileSpecs.indices) {
                        val spec = inlineTileSpecs[i]
                        val lBmp = loadedTiles[spec.labelUrl]
                        if (lBmp != null) {
                            val dstOffset = IntOffset(
                                (centerTileLeft + spec.dx * tilePx).roundToInt(),
                                (centerTileTop + spec.dy * tilePx).roundToInt()
                            )
                            drawImage(
                                image = lBmp,
                                dstOffset = dstOffset,
                                dstSize = tileIntSize,
                                alpha = 0.92f
                            )
                        }
                    }

                    // 4. Draw Crisp City Location Pin
                    val pinCenter = Offset(cityScreenX, cityScreenY)
                    drawCircle(
                        color = accentCyan.copy(alpha = 0.28f),
                        radius = 15.dp.toPx(),
                        center = pinCenter
                    )
                    drawCircle(
                        color = Color.White,
                        radius = 6.5.dp.toPx(),
                        center = pinCenter
                    )
                    drawCircle(
                        color = accentCyan,
                        radius = 4.2.dp.toPx(),
                        center = pinCenter
                    )
                }

                // Loading / Offline overlay
                if (isLoadingTimeline) {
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
                } else if (hasTimelineError && currentTimeline == null) {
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
                                tr("${city.name} • Zoom $zoom • Recentrer", "${city.name} • Zoom $zoom • Recenter")
                            } else {
                                "${city.name} • Zoom $zoom"
                            },
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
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
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = if (arrivalBadge.isWet) Color(0xFF7DD3FC) else Color(0xFF6EE7B7),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Bottom-left Fullscreen expand button (cleanly separated from top-left city tag and right-side zoom dock)
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(8.dp)
                        .size(34.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xC2091426))
                        .border(0.8.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(10.dp))
                        .bounceClick(pressedScale = 0.94f) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            showFullscreen = true
                        }
                        .testTag("radar_fullscreen_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Fullscreen,
                        contentDescription = tr("Agrandir le radar en plein écran", "Open radar fullscreen"),
                        tint = Color.White,
                        modifier = Modifier.size(19.dp)
                    )
                }

                // Right-side Map Controls (Zoom + / - / Recenter) with haptics & comfortable touch targets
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
                            contentDescription = tr("Recentrer sur ${city.name}", "Recenter on ${city.name}"),
                            tint = if (isPanned) Color(0xFFFBBF24) else WeatherCyan,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Playback Timeline Controls
            val frameCount = currentTimeline?.frames?.size ?: 1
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
                    value = frameIndex.toFloat().coerceIn(0f, (frameCount - 1).coerceAtLeast(0).toFloat()),
                    onValueChange = { newVal ->
                        latestOnInteractionChange(true)
                        isPlaying = false
                        frameIndex = newVal.roundToInt().coerceIn(0, (frameCount - 1).coerceAtLeast(0))
                    },
                    onValueChangeFinished = {
                        latestOnInteractionChange(false)
                    },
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
                Box(
                    modifier = Modifier
                        .height(34.dp)
                        .width(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            if (isFastPlayback) accentCyan.copy(alpha = 0.22f) else ext.pillBackground
                        )
                        .border(
                            1.dp,
                            if (isFastPlayback) accentCyan.copy(alpha = 0.55f) else ext.cardBorder,
                            RoundedCornerShape(10.dp)
                        )
                        .bounceClick(pressedScale = 0.94f) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            isFastPlayback = !isFastPlayback
                        }
                        .testTag("radar_speed_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (isFastPlayback) "2×" else "1×",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp
                        ),
                        color = if (isFastPlayback) accentCyan else ext.textSecondary,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Draggable Apple iOS 26 Liquid Glass layer switcher (Rain Radar ↔ Live Satellite IR)
            LiquidGlassSegmentedBar(
                items = layerOptions,
                selectedIndex = layerOptions.indexOf(selectedLayer).coerceAtLeast(0),
                onSelect = { idx ->
                    layerOptions.getOrNull(idx)?.let { selectedLayer = it }
                },
                cornerRadius = 11.dp,
                innerCornerRadius = 9.dp,
                trackPadding = 3.dp,
                itemSpacing = 4.dp,
                itemMinHeight = 32.dp,
                accentColor = accentCyan,
                onInteractionChange = latestOnInteractionChange,
                itemTestTag = { _, layer ->
                    if (layer == RadarMapLayer.RAIN_RADAR) "radar_layer_rain" else "radar_layer_satellite"
                }
            ) { _, layer, isHighlighted ->
                Text(
                    text = if (layer == RadarMapLayer.RAIN_RADAR) {
                        tr("💧 Pluie Radar", "💧 Rain Radar")
                    } else {
                        tr("🛰 Satellite IR", "🛰 Satellite IR")
                    },
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 11.sp,
                        fontWeight = if (isHighlighted) FontWeight.Bold else FontWeight.Medium
                    ),
                    color = if (isHighlighted) accentCyan else ext.textSecondary,
                    maxLines = 1,
                    softWrap = false
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Layer Legend Strip
            if (selectedLayer == RadarMapLayer.SATELLITE_IR) {
                Text(
                    text = if (isEumetsat) {
                        tr("Satellite IR Meteosat (EUMETSAT) • Nuages temps réel", "Meteosat IR Satellite (EUMETSAT) • Live clouds")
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
        }
    }

    if (showFullscreen) {
        FullscreenRainRadarDialog(
            city = city,
            timeline = currentTimeline,
            frameIndex = frameIndex,
            frameTimeLabel = frameTimeLabel,
            isPlaying = isPlaying,
            isFastPlayback = isFastPlayback,
            initialZoom = zoom,
            selectedLayer = selectedLayer,
            arrivalBadge = arrivalBadge,
            isEumetsat = isEumetsat,
            onSelectLayer = { selectedLayer = it },
            onFrameIndexChange = {
                isPlaying = false
                frameIndex = it
            },
            onTogglePlay = { isPlaying = !isPlaying },
            onToggleSpeed = { isFastPlayback = !isFastPlayback },
            onJumpLive = {
                val tl = currentTimeline
                if (tl != null && tl.frames.isNotEmpty()) {
                    frameIndex = tl.nowIndex.coerceIn(0, tl.frames.lastIndex)
                }
            },
            onDismiss = { showFullscreen = false }
        )
    }
}

/**
 * Fullscreen interactive rain radar modal with unlimited panning (dynamic slippy tile shifting)
 * and 5x5 live tile preloading around the panned viewport center.
 */
@Composable
private fun FullscreenRainRadarDialog(
    city: CityLocation,
    timeline: RainRadarTimeline?,
    frameIndex: Int,
    frameTimeLabel: String,
    isPlaying: Boolean,
    isFastPlayback: Boolean,
    initialZoom: Int,
    selectedLayer: RadarMapLayer,
    arrivalBadge: RadarArrivalBadge,
    isEumetsat: Boolean,
    onSelectLayer: (RadarMapLayer) -> Unit,
    onFrameIndexChange: (Int) -> Unit,
    onTogglePlay: () -> Unit,
    onToggleSpeed: () -> Unit,
    onJumpLive: () -> Unit,
    onDismiss: () -> Unit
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
    val activeFrame = timeline?.frames?.getOrNull(frameIndex)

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
                                ?: RainViewerService.loadTile(url, isOpaqueBasemap = isOpaque)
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

    // Dynamic 5x5 radar precipitation loading for current & next frame (RAIN_RADAR only)
    val fsLayerOptions = remember { listOf(RadarMapLayer.RAIN_RADAR, RadarMapLayer.SATELLITE_IR) }
    LaunchedEffect(timeline, frameIndex, viewCenterX, viewCenterY, fsZoom, selectedLayer) {
        if (selectedLayer != RadarMapLayer.RAIN_RADAR) return@LaunchedEffect
        val tl = timeline ?: return@LaunchedEffect
        val framesToLoad = buildList {
            tl.frames.getOrNull(frameIndex)?.let { add(it) }
            if (tl.frames.size > 1) {
                add(tl.frames[(frameIndex + 1) % tl.frames.size])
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
        val keepRadar = urls.toHashSet()
        try {
            val loaded = coroutineScope {
                val sem = Semaphore(6)
                urls.map { url ->
                    async {
                        sem.withPermit {
                            val bmp = RainViewerService.getCachedTile(url) ?: RainViewerService.loadTile(url)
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
                if (!RainViewerService.isBasemapTileUrl(key) && key !in keepRadar) {
                    fsTiles.remove(key)
                }
            }
        }
    }

    // Independent fullscreen 5x5 Satellite IR loading using live panned viewport center
    LaunchedEffect(viewCenterX, viewCenterY, fsZoom, selectedLayer, viewCenterLatLon) {
        if (selectedLayer != RadarMapLayer.SATELLITE_IR) return@LaunchedEffect
        val urls = buildList {
            for (dy in -2..2) {
                for (dx in -2..2) {
                    val ty = viewCenterY + dy
                    if (RainViewerService.isValidTileY(ty, fsZoom)) {
                        add(
                            RainViewerService.buildSatelliteTileUrlForMapZoom(
                                fsZoom,
                                viewCenterX + dx,
                                ty,
                                viewCenterLatLon.first,
                                viewCenterLatLon.second
                            )
                        )
                    }
                }
            }
        }.distinct()
        val keepSat = urls.toHashSet()
        try {
            val loaded = coroutineScope {
                val sem = Semaphore(6)
                urls.map { url ->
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
            val updates = loaded.filter { (url, bmp) -> fsTiles[url] !== bmp }
            if (updates.isNotEmpty()) {
                fsTiles.putAll(updates.toMap())
            }
        } finally {
            fsTiles.keys.toList().forEach { key ->
                if (!RainViewerService.isBasemapTileUrl(key) && key !in keepSat) {
                    fsTiles.remove(key)
                }
            }
        }
    }

    IosLiquidModal(
        onDismissRequest = onDismiss,
        dismissOnBackPress = true,
        dismissOnClickOutside = false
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
                    var nextShiftX = round(deltaX).toInt()
                    var nextShiftY = round(deltaY).toInt().coerceIn(-newCty, maxTileY - newCty)
                    var nextPanX = ((nextShiftX - deltaX) * tilePx).toFloat()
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
                    // Clamp vertical pan at north/south Mercator world edges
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

                // Fullscreen Slippy Map Canvas with unlimited pan, touch-slop-safe double-tap & continuous pinch zoom
                Box(
                    modifier = Modifier
                        .fillMaxSize()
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
                    val fsTileSpecs = remember(viewCenterX, viewCenterY, fsZoom, ext.isDark, timeline?.host, activeFrame?.path, selectedLayer, viewCenterLatLon) {
                        val list = ArrayList<RadarTileDrawSpec>(25)
                        for (dy in -2..2) {
                            for (dx in -2..2) {
                                val ty = viewCenterY + dy
                                if (!RainViewerService.isValidTileY(ty, fsZoom)) continue
                                val tx = viewCenterX + dx
                                val radarUrl = if (timeline != null && activeFrame != null) {
                                    RainViewerService.buildRadarTileUrl(timeline.host, activeFrame.path, fsZoom, tx, ty)
                                } else null
                                val satelliteUrl = if (selectedLayer == RadarMapLayer.SATELLITE_IR) {
                                    RainViewerService.buildSatelliteTileUrlForMapZoom(fsZoom, tx, ty, viewCenterLatLon.first, viewCenterLatLon.second)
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
                                        satelliteUrl = satelliteUrl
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

                        if (selectedLayer == RadarMapLayer.SATELLITE_IR) {
                            for (i in fsTileSpecs.indices) {
                                val spec = fsTileSpecs[i]
                                val satUrl = spec.satelliteUrl ?: continue
                                fsTiles[satUrl]?.let { sBmp ->
                                    var crop = fsSatCropCache[i]
                                    if (crop == null || fsSatCropCacheW[i] != sBmp.width || fsSatCropCacheH[i] != sBmp.height) {
                                        crop = RainViewerService.computeSatelliteSubTileCrop(
                                            tileX = spec.tileX,
                                            tileY = spec.tileY,
                                            mapZoom = fsZoom,
                                            imageWidth = sBmp.width,
                                            imageHeight = sBmp.height
                                        )
                                        fsSatCropCache[i] = crop
                                        fsSatCropCacheW[i] = sBmp.width
                                        fsSatCropCacheH[i] = sBmp.height
                                    }
                                    drawImage(
                                        image = sBmp,
                                        srcOffset = IntOffset(crop.left, crop.top),
                                        srcSize = IntSize(crop.width, crop.height),
                                        dstOffset = IntOffset((viewTileLeft + spec.dx * tilePx).roundToInt(), (viewTileTop + spec.dy * tilePx).roundToInt()),
                                        dstSize = tileIntSize,
                                        alpha = if (fsIsEumetsat) 0.72f else 0.85f,
                                        filterQuality = FilterQuality.Medium
                                    )
                                }
                            }
                        } else if (timeline != null && activeFrame != null) {
                            for (i in fsTileSpecs.indices) {
                                val spec = fsTileSpecs[i]
                                val radarUrl = spec.radarUrl ?: continue
                                fsTiles[radarUrl]?.let { rBmp ->
                                    var crop = fsCropCache[i]
                                    if (crop == null || fsCropCacheW[i] != rBmp.width || fsCropCacheH[i] != rBmp.height) {
                                        crop = RainViewerService.computeRadarSubTileCrop(
                                            tileX = spec.tileX,
                                            tileY = spec.tileY,
                                            zoom = fsZoom,
                                            imageWidth = rBmp.width,
                                            imageHeight = rBmp.height
                                        )
                                        fsCropCache[i] = crop
                                        fsCropCacheW[i] = rBmp.width
                                        fsCropCacheH[i] = rBmp.height
                                    }
                                    drawImage(
                                        image = rBmp,
                                        srcOffset = IntOffset(crop.left, crop.top),
                                        srcSize = IntSize(crop.width, crop.height),
                                        dstOffset = IntOffset((viewTileLeft + spec.dx * tilePx).roundToInt(), (viewTileTop + spec.dy * tilePx).roundToInt()),
                                        dstSize = tileIntSize,
                                        alpha = 0.78f,
                                        filterQuality = FilterQuality.Medium
                                    )
                                }
                            }
                        }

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

                        // City Pin at exact shifted screen location
                        val pinX = anchorX - tileShiftX * tilePx
                        val pinY = anchorY - tileShiftY * tilePx
                        if (pinX in -40f..(size.width + 40f) && pinY in -40f..(size.height + 40f)) {
                            val pinCenter = Offset(pinX, pinY)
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
                                text = tr("Radar Plein Écran • ${city.name}", "Fullscreen Radar • ${city.name}"),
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
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(Color(0xCC091426))
                                .border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape)
                                .bounceClick(pressedScale = 0.88f) { requestDismiss() }
                                .testTag("radar_fullscreen_close_button"),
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
                            contentDescription = tr("Recentrer sur ${city.name}", "Recenter on ${city.name}"),
                            tint = if (isPanned) Color(0xFFFBBF24) else WeatherCyan
                        )
                    }
                }

                // Bottom Timeline & Legend Floating Glass Bar
                val frameCount = timeline?.frames?.size ?: 1
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .systemBarsPadding()
                        .displayCutoutPadding()
                        .padding(horizontal = 14.dp, vertical = 14.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(Color(0xD9091426))
                        .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(20.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(WeatherCyan.copy(alpha = 0.22f))
                                .border(1.dp, WeatherCyan.copy(alpha = 0.55f), CircleShape)
                                .bounceClick(pressedScale = 0.94f) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onTogglePlay()
                                },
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
                        Spacer(modifier = Modifier.width(8.dp))
                        Slider(
                            value = frameIndex.toFloat().coerceIn(0f, (frameCount - 1).coerceAtLeast(0).toFloat()),
                            onValueChange = { newVal ->
                                onFrameIndexChange(newVal.roundToInt().coerceIn(0, (frameCount - 1).coerceAtLeast(0)))
                            },
                            valueRange = 0f..(frameCount - 1).coerceAtLeast(1).toFloat(),
                            steps = (frameCount - 2).coerceAtLeast(0),
                            colors = SliderDefaults.colors(
                                thumbColor = WeatherCyan,
                                activeTrackColor = WeatherCyan,
                                inactiveTrackColor = Color.White.copy(alpha = 0.18f)
                            ),
                            modifier = Modifier.weight(1f).height(34.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .height(34.dp)
                                .width(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isFastPlayback) WeatherCyan.copy(alpha = 0.24f) else Color.White.copy(alpha = 0.10f))
                                .border(1.dp, if (isFastPlayback) WeatherCyan.copy(alpha = 0.60f) else Color.White.copy(alpha = 0.20f), RoundedCornerShape(10.dp))
                                .bounceClick(pressedScale = 0.94f) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onToggleSpeed()
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (isFastPlayback) "2×" else "1×",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 11.sp),
                                color = if (isFastPlayback) WeatherCyan else Color.White
                            )
                        }
                    }

                    // Draggable Liquid Glass layer switcher (Pluie Radar ↔ Satellite IR)
                    LiquidGlassSegmentedBar(
                        items = fsLayerOptions,
                        selectedIndex = fsLayerOptions.indexOf(selectedLayer).coerceAtLeast(0),
                        onSelect = { idx ->
                            fsLayerOptions.getOrNull(idx)?.let(onSelectLayer)
                        },
                        cornerRadius = 11.dp,
                        innerCornerRadius = 9.dp,
                        trackPadding = 3.dp,
                        itemSpacing = 4.dp,
                        itemMinHeight = 32.dp,
                        accentColor = WeatherCyan
                    ) { _, layer, isHighlighted ->
                        Text(
                            text = if (layer == RadarMapLayer.RAIN_RADAR) {
                                tr("💧 Pluie Radar", "💧 Rain Radar")
                            } else {
                                tr("🛰 Satellite IR", "🛰 Satellite IR")
                            },
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 11.sp,
                                fontWeight = if (isHighlighted) FontWeight.Bold else FontWeight.Medium
                            ),
                            color = if (isHighlighted) WeatherCyan else Color(0xFFCBD5E1),
                            maxLines = 1,
                            softWrap = false
                        )
                    }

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
                                text = if (isEumetsat) "EUMETSAT Meteosat IR" else "NASA GIBS MODIS",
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
                }
            }
        }
    }
}
