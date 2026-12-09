package fr.meteomeru.app.data.api

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.ByteArrayInputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.GZIPInputStream
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln

/**
 * Real artificial night-sky brightness (zenith) from David Lorenz's "World Atlas of the Artificial
 * Night Sky Brightness" (https://djlorenz.github.io/astronomy/lp/), recomputed yearly from NOAA VIIRS
 * annual cloud-free night lights (Earth Observation Group, Colorado School of Mines). Grid = 1/120° (~900 m).
 *
 * Performance design (zero UI jank, minimal data):
 *  - One gzip tile (~120 KB) covers 5° x 5° (all of northern France = 1–2 tiles); decoded once on Dispatchers.IO.
 *  - Per-cell result cached in memory + SharedPreferences (forever; the atlas only changes yearly),
 *    so each city costs a single network request at most once per install.
 *  - Single-flight mutex: several pager pages asking at once never download the same tile twice.
 *  - Failure back-off per tile (2 min) so offline mode never hammers the network on recomposition.
 *  - GPS positions are only cached in memory (never persisted), matching the app's privacy policy.
 */
object LightPollutionAtlasService {

    private const val PREFS_NAME = "meteo_meru_lp_atlas"
    private const val TILE_SIDE = 600
    private const val TILE_BYTES = TILE_SIDE * TILE_SIDE + 1
    private const val MAX_DOWNLOAD_BYTES = 2L * 1024L * 1024L
    private const val FAILURE_BACKOFF_MS = 2L * 60_000L
    private val ATLAS_YEARS = intArrayOf(2025, 2024)

    /** Natural (unpolluted) zenith sky brightness used by the atlas, in mag/arcsec². */
    private const val NATURAL_SKY_MPSAS = 22.0

    data class SkyBrightnessSample(
        /** Ratio artificial / natural zenith brightness (Light Pollution Index). 0 = pristine sky. */
        val lightPollutionIndex: Double,
        val atlasYear: Int
    ) {
        /** Zenith sky brightness in mag/arcsec² (Sky Quality Meter equivalent). */
        val sqm: Double
            get() = NATURAL_SKY_MPSAS - 5.0 * ln(1.0 + lightPollutionIndex) / ln(100.0)

        /** Official atlas Light Pollution Zone (same thresholds as the atlas colour key). */
        val zone: String
            get() = when {
                lightPollutionIndex < 0.01 -> "0"
                lightPollutionIndex < 0.06 -> "1a"
                lightPollutionIndex < 0.11 -> "1b"
                lightPollutionIndex < 0.19 -> "2a"
                lightPollutionIndex < 0.33 -> "2b"
                lightPollutionIndex < 0.58 -> "3a"
                lightPollutionIndex < 1.00 -> "3b"
                lightPollutionIndex < 1.73 -> "4a"
                lightPollutionIndex < 3.00 -> "4b"
                lightPollutionIndex < 5.20 -> "5a"
                lightPollutionIndex < 9.00 -> "5b"
                lightPollutionIndex < 15.59 -> "6a"
                lightPollutionIndex < 27.00 -> "6b"
                lightPollutionIndex < 46.77 -> "7a"
                else -> "7b"
            }
    }

    private data class AtlasCell(val tileX: Int, val tileY: Int, val ix: Int, val iy: Int) {
        val key: String get() = "${tileX}_${tileY}_${ix}_${iy}"
        val tileKey: String get() = "${tileX}_${tileY}"
    }

    private val memoryCache = ConcurrentHashMap<String, SkyBrightnessSample>()
    private val tileFailureUntil = ConcurrentHashMap<String, Long>()
    private val tileMutex = Mutex()

    @Volatile
    private var prefsLoaded = false

    // Last decoded tile kept in memory (360 KB) so neighbouring cities resolve instantly without re-download.
    @Volatile
    private var lastTileKey: String? = null
    @Volatile
    private var lastTileYear: Int = 0
    @Volatile
    private var lastTileData: ByteArray? = null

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

    /** Non-blocking, memory-only lookup (safe to call during composition). */
    fun peek(latitude: Double, longitude: Double): SkyBrightnessSample? {
        val cell = cellFor(latitude, longitude) ?: return null
        return memoryCache[cell.key]
    }

    /**
     * Returns the real atlas sample for these coordinates (memory → disk → network), or null when
     * offline / outside atlas coverage. Never throws; always runs off the main thread.
     */
    suspend fun resolve(
        context: Context,
        latitude: Double,
        longitude: Double,
        persist: Boolean
    ): SkyBrightnessSample? = withContext(Dispatchers.IO) {
        val cell = cellFor(latitude, longitude) ?: return@withContext null
        memoryCache[cell.key]?.let { return@withContext it }

        val appContext = context.applicationContext
        loadPersistedCacheIfNeeded(appContext)
        memoryCache[cell.key]?.let { return@withContext it }

        tileMutex.withLock {
            memoryCache[cell.key]?.let { return@withLock it }

            val failedUntil = tileFailureUntil[cell.tileKey] ?: 0L
            if (System.currentTimeMillis() < failedUntil) return@withLock null

            val (year, data) = obtainTile(cell) ?: run {
                tileFailureUntil[cell.tileKey] = System.currentTimeMillis() + FAILURE_BACKOFF_MS
                return@withLock null
            }
            tileFailureUntil.remove(cell.tileKey)

            val lpi = decodeLightPollutionIndex(data, cell.ix, cell.iy) ?: return@withLock null
            val sample = SkyBrightnessSample(lightPollutionIndex = lpi, atlasYear = year)
            memoryCache[cell.key] = sample
            if (persist) {
                runCatching {
                    appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                        .edit()
                        .putString(cell.key, "${lpi};${year}")
                        .apply()
                }
            }
            sample
        }
    }

    private fun loadPersistedCacheIfNeeded(context: Context) {
        if (prefsLoaded) return
        synchronized(this) {
            if (prefsLoaded) return
            runCatching {
                val all = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).all
                for ((key, value) in all) {
                    val raw = value as? String ?: continue
                    val parts = raw.split(';')
                    if (parts.size != 2) continue
                    val lpi = parts[0].toDoubleOrNull() ?: continue
                    val year = parts[1].toIntOrNull() ?: continue
                    if (!lpi.isFinite() || lpi < 0.0) continue
                    memoryCache.putIfAbsent(key, SkyBrightnessSample(lpi, year))
                }
            }
            prefsLoaded = true
        }
    }

    private suspend fun obtainTile(cell: AtlasCell): Pair<Int, ByteArray>? {
        val cachedData = lastTileData
        if (cachedData != null && lastTileKey == cell.tileKey) {
            return lastTileYear to cachedData
        }
        for (year in ATLAS_YEARS) {
            when (val result = downloadTile(year, cell.tileX, cell.tileY)) {
                is TileDownload.Ok -> {
                    lastTileData = result.data
                    lastTileYear = year
                    lastTileKey = cell.tileKey
                    return year to result.data
                }
                TileDownload.NotFound -> continue // newest year not published yet → previous year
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

    private suspend fun downloadTile(year: Int, tileX: Int, tileY: Int): TileDownload {
        val url = "https://djlorenz.github.io/astronomy/binary_tiles/$year/binary_tile_${tileX}_${tileY}.dat.gz"
        val request = Request.Builder()
            .url(url)
            // Ask for the raw .gz file so OkHttp never transparently double-decodes it
            .header("Accept-Encoding", "identity")
            .build()
        return try {
            val call = NetworkClient.okHttpClient.newCall(request)
            with(NetworkClient) { call.awaitResponse() }.use { response ->
                when {
                    response.code == 404 -> TileDownload.NotFound
                    !response.isSuccessful -> TileDownload.Failed
                    else -> {
                        val body = response.body ?: return@use TileDownload.Failed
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
    private fun decodeLightPollutionIndex(data: ByteArray, ix: Int, iy: Int): Double? {
        if (data.size < TILE_BYTES) return null
        var compressed = 128 * data[0].toInt() + data[1].toInt()
        for (i in 1 until iy) {
            compressed += data[TILE_SIDE * i + 1].toInt()
        }
        val rowBase = TILE_SIDE * (iy - 1) + 1
        for (i in 1 until ix) {
            compressed += data[rowBase + i].toInt()
        }
        val lpi = (5.0 / 195.0) * (exp(0.0195 * compressed) - 1.0)
        return if (lpi.isFinite()) lpi.coerceAtLeast(0.0) else null
    }
}
