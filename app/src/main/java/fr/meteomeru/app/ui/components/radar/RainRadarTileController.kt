package fr.meteomeru.app.ui.components.radar

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import fr.meteomeru.app.data.api.RadarMapLayer
import fr.meteomeru.app.data.api.RadarSubTileCrop
import fr.meteomeru.app.data.api.RainRadarTimeline
import fr.meteomeru.app.data.api.RainViewerService
import fr.meteomeru.app.data.api.SatelliteTimelineFrame
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlin.math.roundToInt

/**
 * Shared tile preloading, cache eviction, draw-spec construction, and Canvas layer rendering
 * for both the inline 3x3 [fr.meteomeru.app.ui.components.RainRadarCard] and the fullscreen 5x5
 * [FullscreenRainRadarDialog].
 *
 * Privacy invariant: [noStore] is a mandatory parameter on every loader and must be passed as
 * `city.isGps` so GPS coordinates are never written to disk tile caches.
 */
internal object RainRadarTileController {

    private const val MAX_CONCURRENT_TILE_FETCHES = 6

    suspend fun loadBasemapAndLabelTiles(
        targetTiles: SnapshotStateMap<String, ImageBitmap>,
        centerTileX: Int,
        centerTileY: Int,
        zoom: Int,
        isDark: Boolean,
        gridRadius: Int,
        noStore: Boolean
    ) {
        val requests = buildList {
            for (dy in -gridRadius..gridRadius) {
                for (dx in -gridRadius..gridRadius) {
                    val ty = centerTileY + dy
                    if (RainViewerService.isValidTileY(ty, zoom)) {
                        add(RainViewerService.buildBasemapTileUrl(zoom, centerTileX + dx, ty, isDark) to true)
                        add(RainViewerService.buildBasemapLabelsTileUrl(zoom, centerTileX + dx, ty, isDark) to false)
                    }
                }
            }
        }
        val keepBasemap = requests.mapTo(HashSet<String>(requests.size)) { it.first }
        try {
            val loaded = coroutineScope {
                val sem = Semaphore(MAX_CONCURRENT_TILE_FETCHES)
                requests.map { (url, isOpaque) ->
                    async {
                        sem.withPermit {
                            val bmp = RainViewerService.getCachedTile(url)
                                ?: RainViewerService.loadTile(url, isOpaqueBasemap = isOpaque, noStore = noStore)
                            if (bmp != null) url to bmp else null
                        }
                    }
                }.awaitAll().filterNotNull()
            }
            val updates = loaded.filter { (url, bmp) -> targetTiles[url] !== bmp }
            if (updates.isNotEmpty()) {
                targetTiles.putAll(updates.toMap())
            }
        } finally {
            Snapshot.withMutableSnapshot {
                targetTiles.entries.removeAll { (key, _) ->
                    RainViewerService.isBasemapTileUrl(key) && key !in keepBasemap
                }
            }
        }
    }

    suspend fun loadRadarTiles(
        targetTiles: SnapshotStateMap<String, ImageBitmap>,
        timeline: RainRadarTimeline?,
        frameIndex: Int,
        centerTileX: Int,
        centerTileY: Int,
        zoom: Int,
        gridRadius: Int,
        wantsRadar: Boolean,
        noStore: Boolean,
        retainPreviousFrame: Boolean = true
    ) {
        if (!wantsRadar) {
            Snapshot.withMutableSnapshot {
                targetTiles.entries.removeAll { (key, _) ->
                    !RainViewerService.isBasemapTileUrl(key) && !RainViewerService.isSatelliteTileUrl(key)
                }
            }
            return
        }
        val tl = timeline ?: return
        val currFrame = tl.frames.getOrNull(frameIndex)
        val nextFrame = if (tl.frames.size > 1) tl.frames[(frameIndex + 1) % tl.frames.size] else null

        val framesToLoad = buildList {
            currFrame?.let { add(it) }
            nextFrame?.let { add(it) }
        }
        val retainFrames = buildList {
            currFrame?.let { add(it) }
            if (tl.frames.size > 1) {
                add(tl.frames[(frameIndex + 1) % tl.frames.size])
                if (retainPreviousFrame) {
                    add(tl.frames[(frameIndex - 1 + tl.frames.size) % tl.frames.size])
                }
            }
        }
        val side = gridRadius * 2 + 1
        val keepRadar = HashSet<String>(side * side * if (retainPreviousFrame) 3 else 2)
        for (frame in retainFrames) {
            for (dy in -gridRadius..gridRadius) {
                for (dx in -gridRadius..gridRadius) {
                    val ty = centerTileY + dy
                    if (RainViewerService.isValidTileY(ty, zoom)) {
                        keepRadar.add(RainViewerService.buildRadarTileUrl(tl.host, frame.path, zoom, centerTileX + dx, ty))
                    }
                }
            }
        }

        var allLoaded = true
        for (dy in -gridRadius..gridRadius) {
            if (!allLoaded) break
            val ty = centerTileY + dy
            if (!RainViewerService.isValidTileY(ty, zoom)) continue
            for (dx in -gridRadius..gridRadius) {
                val tx = centerTileX + dx
                if (currFrame != null && targetTiles[RainViewerService.buildRadarTileUrl(tl.host, currFrame.path, zoom, tx, ty)] == null) {
                    allLoaded = false
                    break
                }
                if (nextFrame != null && targetTiles[RainViewerService.buildRadarTileUrl(tl.host, nextFrame.path, zoom, tx, ty)] == null) {
                    allLoaded = false
                    break
                }
            }
        }
        if (allLoaded) {
            Snapshot.withMutableSnapshot {
                targetTiles.entries.removeAll { (key, _) ->
                    !RainViewerService.isBasemapTileUrl(key) &&
                        !RainViewerService.isSatelliteTileUrl(key) &&
                        key !in keepRadar
                }
            }
            return
        }
        val urls = framesToLoad.flatMap { frame ->
            buildList {
                for (dy in -gridRadius..gridRadius) {
                    for (dx in -gridRadius..gridRadius) {
                        val ty = centerTileY + dy
                        if (RainViewerService.isValidTileY(ty, zoom)) {
                            add(RainViewerService.buildRadarTileUrl(tl.host, frame.path, zoom, centerTileX + dx, ty))
                        }
                    }
                }
            }
        }.distinct()
        try {
            val loaded = coroutineScope {
                val sem = Semaphore(MAX_CONCURRENT_TILE_FETCHES)
                urls.map { url ->
                    async {
                        sem.withPermit {
                            val bmp = RainViewerService.getCachedTile(url)
                                ?: RainViewerService.loadTile(url, noStore = noStore)
                            if (bmp != null) url to bmp else null
                        }
                    }
                }.awaitAll().filterNotNull()
            }
            val updates = loaded.filter { (url, bmp) -> targetTiles[url] !== bmp }
            if (updates.isNotEmpty()) {
                targetTiles.putAll(updates.toMap())
            }
        } finally {
            Snapshot.withMutableSnapshot {
                targetTiles.entries.removeAll { (key, _) ->
                    !RainViewerService.isBasemapTileUrl(key) &&
                        !RainViewerService.isSatelliteTileUrl(key) &&
                        key !in keepRadar
                }
            }
        }
    }

    suspend fun loadSatelliteTiles(
        targetTiles: SnapshotStateMap<String, ImageBitmap>,
        satelliteTimeline: List<SatelliteTimelineFrame>,
        satFrameIndex: Int,
        isEumetsat: Boolean,
        centerTileX: Int,
        centerTileY: Int,
        zoom: Int,
        latitude: Double,
        longitude: Double,
        gridRadius: Int,
        wantsSatellite: Boolean,
        noStore: Boolean,
        retainPreviousFrame: Boolean = true
    ) {
        if (!wantsSatellite) {
            Snapshot.withMutableSnapshot {
                targetTiles.entries.removeAll { (key, _) ->
                    RainViewerService.isSatelliteTileUrl(key)
                }
            }
            return
        }
        val safeIdx = if (satelliteTimeline.isNotEmpty()) satFrameIndex.coerceIn(0, satelliteTimeline.lastIndex) else 0
        val currSatIso: String? = if (isEumetsat && satelliteTimeline.isNotEmpty()) {
            satelliteTimeline.getOrNull(safeIdx)?.isoUtc
        } else {
            null
        }
        val nextSatIso: String? = if (isEumetsat && satelliteTimeline.size > 1) {
            satelliteTimeline[(safeIdx + 1) % satelliteTimeline.size].isoUtc
        } else {
            null
        }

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
                satelliteTimeline.getOrNull(safeIdx)?.isoUtc?.let { add(it) }
                if (satelliteTimeline.size > 1) {
                    add(satelliteTimeline[(safeIdx + 1) % satelliteTimeline.size].isoUtc)
                    if (retainPreviousFrame) {
                        add(satelliteTimeline[(safeIdx - 1 + satelliteTimeline.size) % satelliteTimeline.size].isoUtc)
                    }
                }
            }
        } else {
            listOf(null)
        }
        val side = gridRadius * 2 + 1
        val keepSat = HashSet<String>(side * side * if (retainPreviousFrame) 3 else 2)
        for (iso in retainTimes) {
            for (dy in -gridRadius..gridRadius) {
                for (dx in -gridRadius..gridRadius) {
                    val ty = centerTileY + dy
                    if (RainViewerService.isValidTileY(ty, zoom)) {
                        keepSat.add(
                            RainViewerService.buildSatelliteTileUrlForMapZoom(zoom, centerTileX + dx, ty, latitude, longitude, iso)
                        )
                    }
                }
            }
        }

        var allLoaded = true
        for (dy in -gridRadius..gridRadius) {
            if (!allLoaded) break
            val ty = centerTileY + dy
            if (!RainViewerService.isValidTileY(ty, zoom)) continue
            for (dx in -gridRadius..gridRadius) {
                val tx = centerTileX + dx
                if (targetTiles[RainViewerService.buildSatelliteTileUrlForMapZoom(zoom, tx, ty, latitude, longitude, currSatIso)] == null) {
                    allLoaded = false
                    break
                }
                if (nextSatIso != null && targetTiles[RainViewerService.buildSatelliteTileUrlForMapZoom(zoom, tx, ty, latitude, longitude, nextSatIso)] == null) {
                    allLoaded = false
                    break
                }
            }
        }
        if (allLoaded) {
            Snapshot.withMutableSnapshot {
                targetTiles.entries.removeAll { (key, _) ->
                    RainViewerService.isSatelliteTileUrl(key) && key !in keepSat
                }
            }
            return
        }
        val urls = satTimesToLoad.flatMap { iso ->
            buildList {
                for (dy in -gridRadius..gridRadius) {
                    for (dx in -gridRadius..gridRadius) {
                        val ty = centerTileY + dy
                        if (RainViewerService.isValidTileY(ty, zoom)) {
                            add(
                                RainViewerService.buildSatelliteTileUrlForMapZoom(zoom, centerTileX + dx, ty, latitude, longitude, iso)
                            )
                        }
                    }
                }
            }
        }.distinct()
        try {
            val loaded = coroutineScope {
                val sem = Semaphore(MAX_CONCURRENT_TILE_FETCHES)
                urls.map { url ->
                    async {
                        sem.withPermit {
                            val isOpaque = RainViewerService.isOpaqueSatelliteUrl(url)
                            val bmp = RainViewerService.getCachedTile(url)
                                ?: RainViewerService.loadTile(url, isOpaqueBasemap = isOpaque, noStore = noStore)
                            if (bmp != null) url to bmp else null
                        }
                    }
                }.awaitAll().filterNotNull()
            }
            val updates = loaded.filter { (url, bmp) -> targetTiles[url] !== bmp }
            if (updates.isNotEmpty()) {
                targetTiles.putAll(updates.toMap())
            }
        } finally {
            Snapshot.withMutableSnapshot {
                targetTiles.entries.removeAll { (key, _) ->
                    RainViewerService.isSatelliteTileUrl(key) && key !in keepSat
                }
            }
        }
    }

    fun buildDrawSpecs(
        centerTileX: Int,
        centerTileY: Int,
        zoom: Int,
        gridRadius: Int,
        isDark: Boolean,
        selectedLayer: RadarMapLayer,
        isEumetsat: Boolean,
        latitude: Double,
        longitude: Double,
        timelineHost: String?,
        activeFramePath: String?,
        prevRadarPath: String?,
        activeSatIso: String?,
        prevSatIso: String?
    ): List<RadarTileDrawSpec> {
        val wantsRadar = selectedLayer == RadarMapLayer.RAIN_RADAR || selectedLayer == RadarMapLayer.HYBRID
        val wantsSatellite = selectedLayer == RadarMapLayer.SATELLITE_IR || selectedLayer == RadarMapLayer.HYBRID
        val side = gridRadius * 2 + 1
        val list = ArrayList<RadarTileDrawSpec>(side * side)
        for (dy in -gridRadius..gridRadius) {
            for (dx in -gridRadius..gridRadius) {
                val ty = centerTileY + dy
                if (!RainViewerService.isValidTileY(ty, zoom)) continue
                val tx = centerTileX + dx
                val radarUrl = if (wantsRadar && timelineHost != null && activeFramePath != null) {
                    RainViewerService.buildRadarTileUrl(timelineHost, activeFramePath, zoom, tx, ty)
                } else null
                val prevRadarUrl = if (wantsRadar && timelineHost != null && prevRadarPath != null) {
                    RainViewerService.buildRadarTileUrl(timelineHost, prevRadarPath, zoom, tx, ty)
                } else null
                val satelliteUrl = if (wantsSatellite) {
                    RainViewerService.buildSatelliteTileUrlForMapZoom(zoom, tx, ty, latitude, longitude, activeSatIso)
                } else null
                val prevSatelliteUrl = if (wantsSatellite && isEumetsat && prevSatIso != null) {
                    RainViewerService.buildSatelliteTileUrlForMapZoom(zoom, tx, ty, latitude, longitude, prevSatIso)
                } else null
                list.add(
                    RadarTileDrawSpec(
                        dx = dx,
                        dy = dy,
                        tileX = tx,
                        tileY = ty,
                        baseUrl = RainViewerService.buildBasemapTileUrl(zoom, tx, ty, isDark),
                        labelUrl = RainViewerService.buildBasemapLabelsTileUrl(zoom, tx, ty, isDark),
                        radarUrl = radarUrl,
                        prevRadarUrl = prevRadarUrl,
                        satelliteUrl = satelliteUrl,
                        prevSatelliteUrl = prevSatelliteUrl
                    )
                )
            }
        }
        return list
    }
}

internal class RadarTileCropCache(size: Int) {
    val radarCropW = IntArray(size)
    val radarCropH = IntArray(size)
    val radarCrops = arrayOfNulls<RadarSubTileCrop>(size)
    val satCropW = IntArray(size)
    val satCropH = IntArray(size)
    val satCrops = arrayOfNulls<RadarSubTileCrop>(size)
}

@Composable
internal fun rememberRadarTileCropCache(
    centerTileX: Int,
    centerTileY: Int,
    zoom: Int,
    specCount: Int
): RadarTileCropCache {
    return remember(centerTileX, centerTileY, zoom, specCount) { RadarTileCropCache(specCount) }
}

internal fun DrawScope.drawRadarTileLayers(
    specs: List<RadarTileDrawSpec>,
    tiles: Map<String, ImageBitmap>,
    cropCache: RadarTileCropCache,
    originLeft: Float,
    originTop: Float,
    tilePx: Float,
    tileIntSize: IntSize,
    mapZoom: Int,
    selectedLayer: RadarMapLayer,
    isEumetsat: Boolean,
    hasActiveRadarFrame: Boolean,
    radarCrossfadeProgress: Float,
    satCrossfadeProgress: Float,
    isFlowActive: Boolean,
    windSpeedKmh: Double,
    windDirectionDeg: Int,
    advectionLatitudeDeg: Double
) {
    val wantsRadar = selectedLayer == RadarMapLayer.RAIN_RADAR || selectedLayer == RadarMapLayer.HYBRID
    val wantsSatellite = selectedLayer == RadarMapLayer.SATELLITE_IR || selectedLayer == RadarMapLayer.HYBRID

    // 1. Basemap tiles
    for (i in specs.indices) {
        val spec = specs[i]
        val bmp = tiles[spec.baseUrl] ?: continue
        drawImage(
            image = bmp,
            dstOffset = IntOffset(
                (originLeft + spec.dx * tilePx).roundToInt(),
                (originTop + spec.dy * tilePx).roundToInt()
            ),
            dstSize = tileIntSize
        )
    }

    // 2. Satellite IR cloud overlay (underneath RainViewer in HYBRID mode)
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
                latitudeDeg = advectionLatitudeDeg,
                zoom = mapZoom,
                tilePx = tilePx
            )
        } else Offset.Zero
        drawCrossfadedSatelliteLayer(
            specs = specs,
            tiles = tiles,
            cropCache = cropCache.satCrops,
            cropCacheW = cropCache.satCropW,
            cropCacheH = cropCache.satCropH,
            originLeft = originLeft,
            originTop = originTop,
            tilePx = tilePx,
            tileIntSize = tileIntSize,
            mapZoom = mapZoom,
            targetAlpha = satAlpha,
            crossfadeProgress = if (isEumetsat) satCrossfadeProgress else 1f,
            advectDxPx = satAdvection.x,
            advectDyPx = satAdvection.y
        )
    }

    // 3. RainViewer precipitation nuclei (on top of clouds in HYBRID mode)
    if (wantsRadar && hasActiveRadarFrame) {
        val radarAdvection = if (isFlowActive) {
            RadarWindAdvectionMath.computeFrameAdvectionPx(
                windSpeedKmh = windSpeedKmh,
                windDirectionDeg = windDirectionDeg,
                frameDeltaMinutes = 10.0,
                latitudeDeg = advectionLatitudeDeg,
                zoom = mapZoom,
                tilePx = tilePx
            )
        } else Offset.Zero
        drawCrossfadedRadarLayer(
            specs = specs,
            tiles = tiles,
            cropCache = cropCache.radarCrops,
            cropCacheW = cropCache.radarCropW,
            cropCacheH = cropCache.radarCropH,
            originLeft = originLeft,
            originTop = originTop,
            tilePx = tilePx,
            tileIntSize = tileIntSize,
            mapZoom = mapZoom,
            targetAlpha = if (selectedLayer == RadarMapLayer.HYBRID) 0.82f else 0.78f,
            crossfadeProgress = radarCrossfadeProgress,
            advectDxPx = radarAdvection.x,
            advectDyPx = radarAdvection.y
        )
    }

    // 4. Geographic reference labels overlay
    for (i in specs.indices) {
        val spec = specs[i]
        val lBmp = tiles[spec.labelUrl] ?: continue
        drawImage(
            image = lBmp,
            dstOffset = IntOffset(
                (originLeft + spec.dx * tilePx).roundToInt(),
                (originTop + spec.dy * tilePx).roundToInt()
            ),
            dstSize = tileIntSize,
            alpha = 0.92f
        )
    }
}
