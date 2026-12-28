package fr.meteomeru.app.data.api

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.core.content.edit
import fr.meteomeru.app.data.repository.InFlightRequestDeduplicator
import fr.meteomeru.app.util.AppStrings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.ByteArrayInputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.GZIPInputStream
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Real artificial night-sky brightness (zenith) from David Lorenz's "World Atlas of the Artificial
 * Night Sky Brightness" (https://djlorenz.github.io/astronomy/lp/), recomputed yearly from NOAA VIIRS
 * annual cloud-free night lights (Earth Observation Group, Colorado School of Mines). Grid = 1/120° (~900 m).
 *
 * Performance & memory bounds:
 *  - One gzip tile (~120 KB) covers 5° x 5° (all of northern France = 1–2 tiles); decoded once on Dispatchers.IO.
 *  - Per-tile in-flight deduplicator coalesces concurrent queries on the same tile while letting different
 *    geographic tiles download concurrently.
 *  - Strictly bounded LRU caches in RAM (max 128 cells) and SharedPreferences (max 64 cells).
 *  - Up to 6 decoded tiles (~360 KB each, ~2.1 MB max) are held in an LRU cache and cleared on `onTrimMemory`.
 *  - Failure back-off per tile (2 min) so offline mode never hammers the network on recomposition.
 *  - GPS positions are NEVER persisted to SharedPreferences.
 */
object LightPollutionAtlasService {

    private const val PREFS_NAME = "meteo_meru_lp_atlas"
    private const val TILE_SIDE = 600
    private const val TILE_BYTES = TILE_SIDE * TILE_SIDE + 1
    private const val MAX_DOWNLOAD_BYTES = 2L * 1024L * 1024L
    private const val FAILURE_BACKOFF_MS = 2L * 60_000L
    private const val MAX_MEMORY_ENTRIES = 128
    private const val MAX_PERSISTED_ENTRIES = 64
    private const val MAX_DECODED_TILES = 6
    const val DEFAULT_MAP_GRID_SIZE = 65
    internal const val MIN_ATLAS_YEAR = 2024

    internal fun computeAtlasYears(currentYear: Int): IntArray {
        val topYear = maxOf(currentYear, MIN_ATLAS_YEAR)
        val recentFloor = maxOf(MIN_ATLAS_YEAR, topYear - 2)
        val years = ArrayList<Int>(4)
        for (y in topYear downTo recentFloor) {
            years.add(y)
        }
        if (years.lastOrNull() != MIN_ATLAS_YEAR) {
            years.add(MIN_ATLAS_YEAR)
        }
        return years.toIntArray()
    }

    internal val ATLAS_YEARS: IntArray by lazy {
        val currentYear = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
        computeAtlasYears(currentYear)
    }

    /** Natural (unpolluted) zenith sky brightness used by the atlas, in mag/arcsec². */
    private const val NATURAL_SKY_MPSAS = 22.0

    fun sqmFromLpi(lpi: Double): Double =
        NATURAL_SKY_MPSAS - 5.0 * ln(1.0 + lpi.coerceAtLeast(0.0)) / ln(100.0)

    fun zoneFromLpi(lpi: Double): String = when {
        lpi < 0.01 -> "0"
        lpi < 0.06 -> "1a"
        lpi < 0.11 -> "1b"
        lpi < 0.19 -> "2a"
        lpi < 0.33 -> "2b"
        lpi < 0.58 -> "3a"
        lpi < 1.00 -> "3b"
        lpi < 1.73 -> "4a"
        lpi < 3.00 -> "4b"
        lpi < 5.20 -> "5a"
        lpi < 9.00 -> "5b"
        lpi < 15.59 -> "6a"
        lpi < 27.00 -> "6b"
        lpi < 46.77 -> "7a"
        else -> "7b"
    }

    fun bortleClassFromZone(zone: String): Int = when (zone) {
        "0", "1a" -> 1
        "1b", "2a" -> 2
        "2b" -> 3
        "3a", "3b" -> 4
        "4a", "4b" -> 5
        "5a", "5b" -> 6
        "6a", "6b" -> 7
        "7a" -> 8
        else -> 9
    }

    @Immutable
    data class SkyBrightnessSample(
        /** Ratio artificial / natural zenith brightness (Light Pollution Index). 0 = pristine sky. */
        val lightPollutionIndex: Double,
        val atlasYear: Int
    ) {
        /** Zenith sky brightness in mag/arcsec² (Sky Quality Meter equivalent). */
        val sqm: Double
            get() = sqmFromLpi(lightPollutionIndex)

        /** Official atlas Light Pollution Zone (same thresholds as the atlas colour key). */
        val zone: String
            get() = zoneFromLpi(lightPollutionIndex)

        /** Indicative Bortle class matching the official World Atlas NPS mapping. */
        val bortleClass: Int
            get() = bortleClassFromZone(zone)
    }

    @Immutable
    data class DarkSkySpot(
        val latitude: Double,
        val longitude: Double,
        val distanceKm: Double,
        val bearingDeg: Double,
        val compassDirection: String,
        val estimatedDriveMin: Int,
        val lightPollutionIndex: Double,
        val sqm: Double,
        val bortleClass: Int,
        val normX: Float,
        val normY: Float
    ) {
        fun localizedCompassDirection(): String =
            if (distanceKm < 0.8) AppStrings.tr("Sur place", "On site")
            else compassLabelFromBearing(bearingDeg)
    }

    @Immutable
    class LocalLightPollutionMap(
        val centerLat: Double,
        val centerLon: Double,
        val radiusKm: Double,
        val atlasYear: Int,
        val gridSize: Int,
        val lpiGrid: FloatArray,
        val sqmGrid: FloatArray,
        val centerSample: SkyBrightnessSample,
        val bestSpot: DarkSkySpot?
    )

    // Use natural-log World Atlas boundaries matching zoneFromLpi(lpi):
    // 0/1a (0..0.06), 2a/2b (0.19..0.33 -> ln 0.29), 3b (1.0 -> ln 0.69), 4b (3.0 -> ln 1.39), 5b (9.0 -> ln 2.30), 6b (27.0 -> ln 3.33), 7b (47 -> ln 3.87)
    private val HEATMAP_STOPS = floatArrayOf(0.0f, 0.11f, 0.29f, 0.69f, 1.39f, 2.30f, 3.33f, 3.87f)
    private val HEATMAP_RGB = arrayOf(
        intArrayOf(5, 9, 22),      // Bortle 1: Near-black sky
        intArrayOf(21, 56, 138),   // Bortle 2–3: Deep blue rural
        intArrayOf(8, 128, 102),   // Bortle 4a: Dark teal transition
        intArrayOf(22, 163, 74),   // Bortle 4b: Emerald rural
        intArrayOf(212, 180, 20),  // Bortle 5: Peri-urban yellow
        intArrayOf(234, 88, 12),   // Bortle 6: Suburban orange
        intArrayOf(220, 38, 38),   // Bortle 7: Urban red
        intArrayOf(253, 218, 224)  // Bortle 8–9: Saturated white-pink core
    )

    internal fun lpiToHeatmapArgb(lpi: Float): Int {
        if (!lpi.isFinite()) return (0xFF shl 24) or (15 shl 16) or (23 shl 8) or 42
        val x = ln(1.0 + lpi.coerceAtLeast(0f).toDouble()).toFloat()
        if (x <= HEATMAP_STOPS.first()) {
            val c = HEATMAP_RGB.first()
            return (0xFF shl 24) or (c[0] shl 16) or (c[1] shl 8) or c[2]
        }
        if (x >= HEATMAP_STOPS.last()) {
            val c = HEATMAP_RGB.last()
            return (0xFF shl 24) or (c[0] shl 16) or (c[1] shl 8) or c[2]
        }
        for (i in 0 until HEATMAP_STOPS.lastIndex) {
            val s0 = HEATMAP_STOPS[i]
            val s1 = HEATMAP_STOPS[i + 1]
            if (x in s0..s1) {
                val t = ((x - s0) / (s1 - s0)).coerceIn(0f, 1f)
                val c0 = HEATMAP_RGB[i]
                val c1 = HEATMAP_RGB[i + 1]
                val r = (c0[0] + (c1[0] - c0[0]) * t).roundToInt().coerceIn(0, 255)
                val g = (c0[1] + (c1[1] - c0[1]) * t).roundToInt().coerceIn(0, 255)
                val b = (c0[2] + (c1[2] - c0[2]) * t).roundToInt().coerceIn(0, 255)
                return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return (0xFF shl 24) or (15 shl 16) or (23 shl 8) or 42
    }

    private data class AtlasCell(val tileX: Int, val tileY: Int, val ix: Int, val iy: Int) {
        val key: String get() = "${tileX}_${tileY}_${ix}_${iy}"
        val tileKey: String get() = "${tileX}_${tileY}"
    }

    private data class DecodedTile(val tileKey: String, val tileX: Int, val tileY: Int, val year: Int, val data: ByteArray)

    private val memoryLock = Any()
    private val memoryCache = object : LinkedHashMap<String, SkyBrightnessSample>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, SkyBrightnessSample>?): Boolean {
            return size > MAX_MEMORY_ENTRIES
        }
    }
    private val tileLock = Any()
    private val tileCache = object : LinkedHashMap<String, DecodedTile>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, DecodedTile>?): Boolean {
            return size > MAX_DECODED_TILES
        }
    }
    private val tileFailureUntil = ConcurrentHashMap<String, Long>()
    private val tileDeduplicator = InFlightRequestDeduplicator<String, DecodedTile?>()

    @Volatile
    private var prefsLoaded = false

    /** Releases large buffers and cached cell entries on memory pressure or Settings cache clear. */
    fun clearMemoryCache() {
        synchronized(tileLock) {
            tileCache.clear()
        }
        synchronized(memoryLock) {
            memoryCache.clear()
        }
        tileFailureUntil.clear()
        notFoundYearTiles.clear()
        prefsLoaded = false
    }

    /** Clears both in-memory and persisted disk entries (invoked by "Vider le cache"). */
    fun clearAllCaches(context: Context) {
        clearMemoryCache()
        fr.meteomeru.app.util.runSuspendQuietly {
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit { clear() }
        }
    }

    /** Mirrors the atlas web viewer's grid indexing exactly (JS Math.round == floor(x + 0.5)). */
    private fun cellFor(latitude: Double, longitude: Double): AtlasCell? {
        if (!latitude.isFinite() || !longitude.isFinite()) return null
        val lonFromDateLine = ((longitude + 180.0) % 360.0 + 360.0) % 360.0
        val latFromStart = latitude + 65.0
        val tileX = floor(lonFromDateLine / 5.0).toInt() + 1
        val tileY = floor(latFromStart / 5.0).toInt() + 1
        if (tileY !in 1..28 || tileX !in 1..72) return null // atlas covers 65°S – 75°N
        val ix = floor(120.0 * (lonFromDateLine - 5.0 * (tileX - 1) + 1.0 / 240.0) + 0.5).toInt().coerceIn(1, TILE_SIDE)
        val iy = floor(120.0 * (latFromStart - 5.0 * (tileY - 1) + 1.0 / 240.0) + 0.5).toInt().coerceIn(1, TILE_SIDE)
        return AtlasCell(tileX, tileY, ix, iy)
    }

    private fun getCachedMemorySample(key: String): SkyBrightnessSample? =
        synchronized(memoryLock) { memoryCache[key] }

    private fun putCachedMemorySample(key: String, sample: SkyBrightnessSample) {
        synchronized(memoryLock) {
            memoryCache[key] = sample
        }
    }

    /** Non-blocking, memory-only lookup (safe to call during composition). */
    fun peek(latitude: Double, longitude: Double): SkyBrightnessSample? {
        val cell = cellFor(latitude, longitude) ?: return null
        return getCachedMemorySample(cell.key)
    }

    /**
     * Returns the real atlas sample for these coordinates (memory → disk → network), or null when
     * offline / outside atlas coverage. Never throws; always runs off the main thread.
     */
    suspend fun resolve(
        context: Context,
        latitude: Double,
        longitude: Double,
        persist: Boolean,
        noStore: Boolean = !persist
    ): SkyBrightnessSample? = withContext(Dispatchers.IO) {
        val cell = cellFor(latitude, longitude) ?: return@withContext null
        getCachedMemorySample(cell.key)?.let { return@withContext it }

        val appContext = context.applicationContext
        loadPersistedCacheIfNeeded(appContext)
        getCachedMemorySample(cell.key)?.let { return@withContext it }

        val failedUntil = tileFailureUntil[cell.tileKey] ?: 0L
        if (System.currentTimeMillis() < failedUntil) return@withContext null

        val tile = tileDeduplicator.execute(cell.tileKey) {
            obtainTile(cell.tileX, cell.tileY, noStore = noStore)
        } ?: run {
            tileFailureUntil[cell.tileKey] = System.currentTimeMillis() + FAILURE_BACKOFF_MS
            return@withContext null
        }
        tileFailureUntil.remove(cell.tileKey)

        val lpi = decodeLightPollutionIndex(tile.data, cell.ix, cell.iy) ?: return@withContext null
        val sample = SkyBrightnessSample(lightPollutionIndex = lpi, atlasYear = tile.year)
        putCachedMemorySample(cell.key, sample)
        if (persist) {
            persistSampleBounded(appContext, cell.key, sample)
        }
        sample
    }

    /**
     * Resolves a local [gridSize] x [gridSize] real satellite light-pollution map centered on ANY city
     * within VIIRS atlas coverage (65°S–75°N), stitching up to 4 neighboring 5°x5° tiles around borders
     * and identifying the closest significantly darker observation spot within [radiusKm].
     */
    suspend fun resolveLocalMap(
        context: Context,
        latitude: Double,
        longitude: Double,
        radiusKm: Double = 30.0,
        gridSize: Int = DEFAULT_MAP_GRID_SIZE,
        forceRetry: Boolean = false,
        noStore: Boolean = false
    ): LocalLightPollutionMap? = withContext(Dispatchers.IO) {
        if (!latitude.isFinite() || !longitude.isFinite() || latitude !in -65.0..75.0) {
            return@withContext null
        }
        val safeGridSize = gridSize.coerceIn(17, 97)
        val safeRadiusKm = radiusKm.coerceIn(5.0, 100.0)
        val centerCell = cellFor(latitude, longitude) ?: return@withContext null

        val nowMs = System.currentTimeMillis()
        if (forceRetry) {
            tileFailureUntil.remove(centerCell.tileKey)
        } else {
            val failedUntil = tileFailureUntil[centerCell.tileKey] ?: 0L
            if (nowMs < failedUntil) return@withContext null
        }

        val degPerKmLat = 1.0 / 111.32
        val cosLat = cos(Math.toRadians(latitude)).coerceAtLeast(0.15)
        val degPerKmLon = 1.0 / (111.32 * cosLat)

        val totalCells = safeGridSize * safeGridSize
        val cellLats = DoubleArray(totalCells)
        val cellLons = DoubleArray(totalCells)
        val gridCells = arrayOfNulls<AtlasCell>(totalCells)

        data class TileBounds(
            val tileX: Int,
            val tileY: Int,
            var minIx: Int,
            var maxIx: Int,
            var minIy: Int,
            var maxIy: Int
        )
        val tileBoundsMap = HashMap<String, TileBounds>(4)

        val denom = (safeGridSize - 1).toDouble()
        for (row in 0 until safeGridSize) {
            val yNorm = 1.0 - (row * 2.0 / denom) // +1 North (top), -1 South (bottom)
            val cLat = latitude + yNorm * safeRadiusKm * degPerKmLat
            for (col in 0 until safeGridSize) {
                val xNorm = (col * 2.0 / denom) - 1.0 // -1 West (left), +1 East (right)
                val rawLon = longitude + xNorm * safeRadiusKm * degPerKmLon
                val cLon = ((rawLon + 180.0) % 360.0 + 360.0) % 360.0 - 180.0
                val idx = row * safeGridSize + col
                cellLats[idx] = cLat
                cellLons[idx] = cLon
                val cell = if (cLat in -65.0..75.0) cellFor(cLat, cLon) else null
                gridCells[idx] = cell
                if (cell != null) {
                    val b = tileBoundsMap[cell.tileKey]
                    if (b == null) {
                        tileBoundsMap[cell.tileKey] = TileBounds(cell.tileX, cell.tileY, cell.ix, cell.ix, cell.iy, cell.iy)
                    } else {
                        if (cell.ix < b.minIx) b.minIx = cell.ix
                        if (cell.ix > b.maxIx) b.maxIx = cell.ix
                        if (cell.iy < b.minIy) b.minIy = cell.iy
                        if (cell.iy > b.maxIy) b.maxIy = cell.iy
                    }
                }
            }
        }
        // Ensure centerCell is included inside center tile bounds
        val cb = tileBoundsMap[centerCell.tileKey]
        if (cb == null) {
            tileBoundsMap[centerCell.tileKey] = TileBounds(centerCell.tileX, centerCell.tileY, centerCell.ix, centerCell.ix, centerCell.iy, centerCell.iy)
        } else {
            if (centerCell.ix < cb.minIx) cb.minIx = centerCell.ix
            if (centerCell.ix > cb.maxIx) cb.maxIx = centerCell.ix
            if (centerCell.iy < cb.minIy) cb.minIy = centerCell.iy
            if (centerCell.iy > cb.maxIy) cb.maxIy = centerCell.iy
        }

        // Fetch up to 4 neighboring tiles concurrently (usually only 1 tile!), respecting per-tile backoff unless forceRetry
        val fetchedTiles = coroutineScope {
            tileBoundsMap.entries.map { (tileKey, bounds) ->
                async {
                    if (forceRetry) {
                        tileFailureUntil.remove(tileKey)
                    } else if (tileKey != centerCell.tileKey && nowMs < (tileFailureUntil[tileKey] ?: 0L)) {
                        return@async tileKey to null
                    }
                    val tile = tileDeduplicator.execute(tileKey) {
                        obtainTile(bounds.tileX, bounds.tileY, noStore = noStore)
                    }
                    if (tile != null) {
                        tileFailureUntil.remove(tileKey)
                    } else {
                        tileFailureUntil[tileKey] = System.currentTimeMillis() + FAILURE_BACKOFF_MS
                    }
                    tileKey to tile
                }
            }.awaitAll().toMap()
        }

        val centerTile = fetchedTiles[centerCell.tileKey] ?: return@withContext null

        // Decode only the needed rectangular band of each fetched tile
        val decodedBands = HashMap<String, Pair<TileBounds, IntArray>>(tileBoundsMap.size)
        for ((tileKey, bounds) in tileBoundsMap) {
            val tile = fetchedTiles[tileKey] ?: continue
            val band = decodeRowBand(tile.data, bounds.minIy, bounds.maxIy, bounds.minIx, bounds.maxIx) ?: continue
            decodedBands[tileKey] = bounds to band
        }

        val lpiGrid = FloatArray(totalCells) { Float.NaN }
        val sqmGrid = FloatArray(totalCells) { Float.NaN }

        for (idx in 0 until totalCells) {
            val cell = gridCells[idx] ?: continue
            val entry = decodedBands[cell.tileKey] ?: continue
            val (bounds, band) = entry
            val bandW = bounds.maxIx - bounds.minIx + 1
            val localRow = cell.iy - bounds.minIy
            val localCol = cell.ix - bounds.minIx
            val compressed = band[localRow * bandW + localCol]
            val lpi = compressedToLpi(compressed)
            lpiGrid[idx] = lpi.toFloat()
            sqmGrid[idx] = sqmFromLpi(lpi).toFloat()
        }

        val centerLpi = decodeLightPollutionIndex(centerTile.data, centerCell.ix, centerCell.iy)
            ?: return@withContext null
        val centerSample = SkyBrightnessSample(lightPollutionIndex = centerLpi, atlasYear = centerTile.year)
        putCachedMemorySample(centerCell.key, centerSample)

        // Identify the closest dark sky spot within [3 km .. radiusKm] providing a meaningful darkening
        var bestScore = Double.NEGATIVE_INFINITY
        var bestIdx = -1
        var bestDistKm = 0.0
        var bestSqmVal = 0.0
        var bestLpiVal = 0.0

        for (row in 0 until safeGridSize) {
            val yNorm = 1.0 - (row * 2.0 / denom)
            val dyKm = yNorm * safeRadiusKm
            for (col in 0 until safeGridSize) {
                val xNorm = (col * 2.0 / denom) - 1.0
                val dxKm = xNorm * safeRadiusKm
                val distKm = hypot(dxKm, dyKm)
                if (distKm < 3.0 || distKm > safeRadiusKm) continue
                val idx = row * safeGridSize + col
                val lpi = lpiGrid[idx].toDouble()
                val sqm = sqmGrid[idx].toDouble()
                if (!lpi.isFinite() || !sqm.isFinite()) continue
                val score = sqm - (distKm / safeRadiusKm) * 0.18
                if (score > bestScore) {
                    bestScore = score
                    bestIdx = idx
                    bestDistKm = distKm
                    bestSqmVal = sqm
                    bestLpiVal = lpi
                }
            }
        }

        val minImprovement = if (centerSample.bortleClass > 2) 0.25 else 0.35
        val bestSpot = if (bestIdx >= 0 && bestSqmVal >= centerSample.sqm + minImprovement) {
            val bRow = bestIdx / safeGridSize
            val bCol = bestIdx % safeGridSize
            val spotLat = cellLats[bestIdx]
            val spotLon = cellLons[bestIdx]
            val bearing = computeBearingDeg(latitude, longitude, spotLat, spotLon)
            val hDistKm = haversineKm(latitude, longitude, spotLat, spotLon)
            DarkSkySpot(
                latitude = spotLat,
                longitude = spotLon,
                distanceKm = hDistKm,
                bearingDeg = bearing,
                compassDirection = compassLabelFromBearing(bearing),
                estimatedDriveMin = estimateDriveMinutes(hDistKm),
                lightPollutionIndex = bestLpiVal,
                sqm = bestSqmVal,
                bortleClass = bortleClassFromZone(zoneFromLpi(bestLpiVal)),
                normX = (bCol / denom).toFloat(),
                normY = (bRow / denom).toFloat()
            )
        } else {
            null
        }

        LocalLightPollutionMap(
            centerLat = latitude,
            centerLon = longitude,
            radiusKm = safeRadiusKm,
            atlasYear = centerTile.year,
            gridSize = safeGridSize,
            lpiGrid = lpiGrid,
            sqmGrid = sqmGrid,
            centerSample = centerSample,
            bestSpot = bestSpot
        )
    }

    /** Pure O(1) lookup for interactive map tap at normalized canvas coordinates (0..1). */
    fun sampleGridPoint(map: LocalLightPollutionMap, normX: Float, normY: Float): DarkSkySpot? {
        if (!normX.isFinite() || !normY.isFinite()) return null
        val requiredCells = map.gridSize * map.gridSize
        if (map.gridSize < 2 || map.lpiGrid.size < requiredCells || map.sqmGrid.size < requiredCells) return null
        val clampedX = normX.coerceIn(0f, 1f)
        val clampedY = normY.coerceIn(0f, 1f)
        val maxIdx = map.gridSize - 1
        val col = (clampedX * maxIdx).roundToInt().coerceIn(0, maxIdx)
        val row = (clampedY * maxIdx).roundToInt().coerceIn(0, maxIdx)
        val idx = row * map.gridSize + col
        val lpi = map.lpiGrid[idx].toDouble()
        val sqm = map.sqmGrid[idx].toDouble()
        if (!lpi.isFinite() || !sqm.isFinite()) return null

        val denom = maxIdx.toDouble()
        val xNorm = (col * 2.0 / denom) - 1.0
        val yNorm = 1.0 - (row * 2.0 / denom)
        val degPerKmLat = 1.0 / 111.32
        val cosLat = cos(Math.toRadians(map.centerLat)).coerceAtLeast(0.15)
        val degPerKmLon = 1.0 / (111.32 * cosLat)
        val spotLat = (map.centerLat + yNorm * map.radiusKm * degPerKmLat).coerceIn(-65.0, 74.999)
        val rawLon = map.centerLon + xNorm * map.radiusKm * degPerKmLon
        val spotLon = ((rawLon + 180.0) % 360.0 + 360.0) % 360.0 - 180.0
        val distKm = haversineKm(map.centerLat, map.centerLon, spotLat, spotLon)
        val bearing = computeBearingDeg(map.centerLat, map.centerLon, spotLat, spotLon)
        return DarkSkySpot(
            latitude = spotLat,
            longitude = spotLon,
            distanceKm = distKm,
            bearingDeg = bearing,
            compassDirection = if (distKm < 0.8) AppStrings.tr("Sur place", "On site") else compassLabelFromBearing(bearing),
            estimatedDriveMin = if (distKm < 0.8) 0 else estimateDriveMinutes(distKm),
            lightPollutionIndex = lpi,
            sqm = sqm,
            bortleClass = bortleClassFromZone(zoneFromLpi(lpi)),
            normX = (col / denom).toFloat(),
            normY = (row / denom).toFloat()
        )
    }

    fun compassLabelFromBearing(bearingDeg: Double): String {
        val norm = ((bearingDeg % 360.0) + 360.0) % 360.0
        val sector = ((norm + 22.5) / 45.0).toInt() % 8
        return when (sector) {
            0 -> AppStrings.tr("Nord", "North")
            1 -> AppStrings.tr("Nord-Est", "Northeast")
            2 -> AppStrings.tr("Est", "East")
            3 -> AppStrings.tr("Sud-Est", "Southeast")
            4 -> AppStrings.tr("Sud", "South")
            5 -> AppStrings.tr("Sud-Ouest", "Southwest")
            6 -> AppStrings.tr("Ouest", "West")
            else -> AppStrings.tr("Nord-Ouest", "Northwest")
        }
    }

    fun estimateDriveMinutes(distanceKm: Double): Int =
        ((distanceKm * 1.25 / 55.0) * 60.0).roundToInt().coerceAtLeast(3)

    private fun computeBearingDeg(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val phi1 = Math.toRadians(lat1)
        val phi2 = Math.toRadians(lat2)
        val dLon = Math.toRadians(lon2 - lon1)
        val y = sin(dLon) * cos(phi2)
        val x = cos(phi1) * sin(phi2) - sin(phi1) * cos(phi2) * cos(dLon)
        return ((Math.toDegrees(atan2(y, x)) % 360.0) + 360.0) % 360.0
    }

    private fun haversineKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6371.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2.0) * sin(dLat / 2.0) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
            sin(dLon / 2.0) * sin(dLon / 2.0)
        return r * 2.0 * atan2(kotlin.math.sqrt(a), kotlin.math.sqrt((1.0 - a).coerceAtLeast(0.0)))
    }

    private fun persistSampleBounded(context: Context, key: String, sample: SkyBrightnessSample) {
        fr.meteomeru.app.util.runSuspendQuietly {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val all = prefs.all
            val pruneCandidates = if (key !in all && all.size >= MAX_PERSISTED_ENTRIES) {
                val oldestYear = ATLAS_YEARS.lastOrNull() ?: 0
                all.entries
                    .sortedBy { entry ->
                        val y = (entry.value as? String)?.substringAfter(';')?.toIntOrNull() ?: 0
                        if (y < oldestYear) 0 else y
                    }
                    .take((all.size - MAX_PERSISTED_ENTRIES) + 1)
            } else {
                emptyList()
            }
            prefs.edit {
                for (victim in pruneCandidates) {
                    remove(victim.key)
                }
                putString(key, "${sample.lightPollutionIndex};${sample.atlasYear}")
            }
        }
    }

    private val prefsLoadLock = Any()

    private fun loadPersistedCacheIfNeeded(context: Context) {
        if (prefsLoaded) return
        synchronized(prefsLoadLock) {
            if (prefsLoaded) return
            val minAcceptedYear = MIN_ATLAS_YEAR
            val loadedEntries = HashMap<String, SkyBrightnessSample>()
            fr.meteomeru.app.util.runSuspendQuietly {
                val all = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).all
                for ((key, value) in all) {
                    val raw = value as? String ?: continue
                    val parts = raw.split(';')
                    if (parts.size != 2) continue
                    val lpi = parts[0].toDoubleOrNull() ?: continue
                    val year = parts[1].toIntOrNull() ?: continue
                    if (!lpi.isFinite() || lpi < 0.0 || year < minAcceptedYear) continue
                    loadedEntries[key] = SkyBrightnessSample(lpi, year)
                }
            }
            if (loadedEntries.isNotEmpty()) {
                synchronized(memoryLock) {
                    for ((key, sample) in loadedEntries) {
                        memoryCache.putIfAbsent(key, sample)
                    }
                }
            }
            prefsLoaded = true
        }
    }

    private val notFoundYearTiles = ConcurrentHashMap.newKeySet<String>()

    private suspend fun obtainTile(
        tileX: Int,
        tileY: Int,
        noStore: Boolean = false
    ): DecodedTile? {
        val key = "${tileX}_${tileY}"
        synchronized(tileLock) { tileCache[key] }?.let { return it }
        for (year in ATLAS_YEARS) {
            val yearTileKey = "${year}_$key"
            if (yearTileKey in notFoundYearTiles) continue
            when (val result = downloadTile(year, tileX, tileY, noStore = noStore)) {
                is TileDownload.Ok -> {
                    val decoded = DecodedTile(key, tileX, tileY, year, result.data)
                    synchronized(tileLock) { tileCache[key] = decoded }
                    return decoded
                }
                TileDownload.NotFound -> {
                    notFoundYearTiles.add(yearTileKey)
                    continue // newest year not published yet for this tile → previous year
                }
                TileDownload.Failed -> return null
            }
        }
        return null
    }

    private sealed class TileDownload {
        class Ok(val data: ByteArray) : TileDownload()
        data object NotFound : TileDownload()
        data object Failed : TileDownload()
    }

    internal suspend fun downloadTileForTest(
        year: Int,
        tileX: Int,
        tileY: Int,
        noStore: Boolean = false
    ): Boolean = downloadTile(year, tileX, tileY, noStore) is TileDownload.Ok

    internal fun isYearTileMarkedNotFound(year: Int, tileX: Int, tileY: Int): Boolean =
        "${year}_${tileX}_${tileY}" in notFoundYearTiles

    internal fun markYearTileNotFoundForTest(year: Int, tileX: Int, tileY: Int) {
        notFoundYearTiles.add("${year}_${tileX}_${tileY}")
    }

    private suspend fun downloadTile(
        year: Int,
        tileX: Int,
        tileY: Int,
        noStore: Boolean = false
    ): TileDownload {
        val url = "https://djlorenz.github.io/astronomy/binary_tiles/$year/binary_tile_${tileX}_${tileY}.dat.gz"
        val reqBuilder = Request.Builder()
            .url(url)
            // Ask for the raw .gz file so OkHttp never transparently double-decodes it
            .header("Accept-Encoding", "identity")
        if (noStore) {
            reqBuilder.cacheControl(okhttp3.CacheControl.Builder().noStore().noCache().build())
        }
        val request = reqBuilder.build()
        return try {
            val client = if (noStore) NetworkClient.noStoreOkHttpClient else NetworkClient.okHttpClient
            val call = client.newCall(request)
            with(NetworkClient) { call.awaitResponse() }.use { response ->
                when {
                    response.code == 404 -> TileDownload.NotFound
                    !response.isSuccessful -> TileDownload.Failed
                    else -> {
                        // Note: keep bounded binary readByteArray() here rather than NetworkClient.readResponseBodyBounded,
                        // which decodes UTF-8 String? and would corrupt binary .dat.gz payloads.
                        val body = response.body
                        if (body.contentLength() > MAX_DOWNLOAD_BYTES) return@use TileDownload.Failed
                        val source = body.source()
                        source.request(MAX_DOWNLOAD_BYTES + 1)
                        if (source.buffer.size > MAX_DOWNLOAD_BYTES) return@use TileDownload.Failed
                        val raw = source.readByteArray()
                        val decoded = decodeTilePayload(raw) ?: return@use TileDownload.Failed
                        TileDownload.Ok(decoded)
                    }
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            TileDownload.Failed
        }
    }

    /** Gunzips with a strict size bound (anti zip-bomb) and validates the exact 600x600+1 layout. */
    private fun decodeTilePayload(raw: ByteArray): ByteArray? {
        val isGzip = raw.size > 2 && raw[0] == 0x1f.toByte() && raw[1] == 0x8b.toByte()
        if (!isGzip) return if (raw.size == TILE_BYTES) raw else null
        return runCatching {
            GZIPInputStream(ByteArrayInputStream(raw)).use { input ->
                val out = ByteArray(TILE_BYTES)
                var offset = 0
                while (offset < TILE_BYTES) {
                    val read = input.read(out, offset, TILE_BYTES - offset)
                    if (read < 0) break
                    offset += read
                }
                if (offset != TILE_BYTES) return@use null
                if (input.read() != -1) return@use null // larger than expected → reject
                out
            }
        }.getOrNull()
    }

    /**
     * Same delta-decoding as the atlas viewer: first 2 bytes = absolute value of the lower-left corner,
     * then signed 1-byte deltas along the first column (latitude) and along the target row (longitude).
     */
    internal fun decodeLightPollutionIndex(data: ByteArray, ix: Int, iy: Int): Double? {
        if (data.size < TILE_BYTES || ix !in 1..TILE_SIDE || iy !in 1..TILE_SIDE) return null
        var compressed = 128 * data[0].toInt() + data[1].toInt()
        for (i in 1 until iy) {
            compressed += data[TILE_SIDE * i + 1].toInt()
        }
        val rowBase = TILE_SIDE * (iy - 1) + 1
        for (i in 1 until ix) {
            compressed += data[rowBase + i].toInt()
        }
        return compressedToLpi(compressed)
    }

    internal fun compressedToLpi(compressed: Int): Double {
        val lpi = (5.0 / 195.0) * (exp(0.0195 * compressed) - 1.0)
        return if (lpi.isFinite()) lpi.coerceAtLeast(0.0) else 0.0
    }

    /**
     * Decodes a rectangular cell sub-band [minIy..maxIy] x [minIx..maxIx] in a single linear sweep,
     * making full 65x65 local light-pollution map extraction ~150x faster than repeated point queries.
     */
    internal fun decodeRowBand(
        data: ByteArray,
        minIy: Int,
        maxIy: Int,
        minIx: Int,
        maxIx: Int
    ): IntArray? {
        if (data.size < TILE_BYTES) return null
        if (minIy < 1 || maxIy < minIy || maxIy > TILE_SIDE) return null
        if (minIx < 1 || maxIx < minIx || maxIx > TILE_SIDE) return null
        val bandWidth = maxIx - minIx + 1
        val bandHeight = maxIy - minIy + 1
        val out = IntArray(bandWidth * bandHeight)
        var colVal = 128 * data[0].toInt() + data[1].toInt()
        for (y in 1..maxIy) {
            if (y >= minIy) {
                var v = colVal
                val rowOutBase = (y - minIy) * bandWidth
                if (minIx == 1) {
                    out[rowOutBase] = v
                }
                val rowBase = TILE_SIDE * (y - 1) + 1
                for (x in 2..maxIx) {
                    v += data[rowBase + (x - 1)].toInt()
                    if (x >= minIx) {
                        out[rowOutBase + (x - minIx)] = v
                    }
                }
            }
            if (y < maxIy) {
                colVal += data[TILE_SIDE * y + 1].toInt()
            }
        }
        return out
    }
}
