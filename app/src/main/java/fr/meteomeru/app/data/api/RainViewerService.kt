package fr.meteomeru.app.data.api

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.squareup.moshi.JsonClass
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Request
import kotlin.math.PI
import kotlin.math.asinh
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.tan

enum class RadarMapLayer {
    RAIN_RADAR,
    HYBRID,
    SATELLITE_IR
}

@Immutable
data class SatelliteTimelineFrame(
    val timestampSec: Long,
    val isoUtc: String
)

@Immutable
data class RainRadarFrame(
    val timestampSec: Long,
    val path: String,
    val isNowcast: Boolean
)

@Immutable
data class RainRadarTimeline(
    val host: String,
    val frames: List<RainRadarFrame>,
    val nowIndex: Int,
    val fetchedAtMs: Long
)

@JsonClass(generateAdapter = true)
internal data class RainViewerFrameDto(
    val time: Long? = null,
    val path: String? = null
)

@JsonClass(generateAdapter = true)
internal data class RainViewerRadarDto(
    val past: List<RainViewerFrameDto>? = null,
    val nowcast: List<RainViewerFrameDto>? = null
)

@JsonClass(generateAdapter = true)
internal data class RainViewerMapsDto(
    val host: String? = null,
    val radar: RainViewerRadarDto? = null
)

@Immutable
data class RadarSubTileCrop(
    val left: Int,
    val top: Int,
    val width: Int,
    val height: Int
)

/**
 * Live RainViewer Radar API + Web Mercator Slippy Tile loader with in-memory LRU Bitmap cache.
 */
object RainViewerService {

    private const val WEATHER_MAPS_URL = "https://api.rainviewer.com/public/weather-maps.json"
    private const val TIMELINE_TTL_MS = 5L * 60L * 1000L // 5 minutes
    private val TILE_USER_AGENT = "MeteoMeruAndroid/${fr.meteomeru.app.data.model.AppVersionInfo.currentVersionName} (Weather Radar Viewer)"
    private const val MAX_CACHED_TILES = 192
    private const val MAX_TILE_CACHE_BYTES = 28L * 1024L * 1024L // 28 MB RAM ceiling (covers 5x5 fullscreen radar/hybrid animation)
    private const val MAX_TIMELINE_JSON_BYTES = 512L * 1024L // 512 KB cap
    private const val MAX_TILE_PAYLOAD_BYTES = 1024L * 1024L // 1 MB cap per tile
    private const val MAX_TILE_DIMENSION_PX = 1024 // Reject malformed / decompression-bomb images

    // RainViewer 2026 free public API limits: past frames only, color scheme 2 (Universal Blue), native radar max zoom 7.
    // Basemap & labels support sharp high-detail zooms up to MAX_MAP_ZOOM (11) with sub-tile radar overzooming.
    const val MIN_RADAR_ZOOM = 5
    const val MAX_RADAR_ZOOM = 7
    const val MAX_SATELLITE_ZOOM = 8
    const val DEFAULT_MAP_ZOOM = 9
    const val MAX_MAP_ZOOM = 11
    const val RADAR_COLOR_SCHEME_UNIVERSAL_BLUE = 2

    private const val WEB_MERCATOR_ORIGIN_SHIFT = 20037508.342789244

    /**
     * Converts fractional Slippy Map Web Mercator tile coordinates (z, x, y) back into (lat, lon).
     */
    internal fun tileCenterLatLon(z: Int, tileX: Double, tileY: Double): Pair<Double, Double> {
        val n = 2.0.pow(z)
        val wrappedX = ((tileX % n) + n) % n
        val lon = wrappedX / n * 360.0 - 180.0
        val latRad = kotlin.math.atan(kotlin.math.sinh(PI * (1.0 - 2.0 * (tileY.coerceIn(0.0, n)) / n)))
        return Math.toDegrees(latRad) to lon
    }

    /**
     * Converts Slippy Map Web Mercator tile coordinates (z, x, y) into an EPSG:3857 WMS bbox string.
     */
    internal fun tileToMercatorBbox(z: Int, x: Int, y: Int): String {
        val normX = normalizeTileX(x, z)
        val n = 2.0.pow(z)
        val tileSpan = (2.0 * WEB_MERCATOR_ORIGIN_SHIFT) / n
        val minX = -WEB_MERCATOR_ORIGIN_SHIFT + normX * tileSpan
        val maxX = minX + tileSpan
        val maxY = WEB_MERCATOR_ORIGIN_SHIFT - y * tileSpan
        val minY = maxY - tileSpan
        return String.format(java.util.Locale.US, "%.2f,%.2f,%.2f,%.2f", minX, minY, maxX, maxY)
    }

    /**
     * True when coordinates fall within EUMETSAT Meteosat FDK geostationary circular disk (Europe, UK, Africa, Atlantic).
     */
    fun isWithinEumetsatCoverage(latitude: Double, longitude: Double): Boolean =
        (latitude * latitude + longitude * longitude) <= (65.0 * 65.0)

    fun isOpaqueSatelliteUrl(url: String): Boolean =
        url.contains("gibs.earthdata.nasa.gov") || url.contains("view.eumetsat.int")

    fun isSatelliteTileUrl(url: String): Boolean =
        url.contains("eumetsat.int") || url.contains("gibs.earthdata.nasa.gov")

    /**
     * Generates a chronological 6-step EUMETSAT Meteosat IR 10.8 µm WMS `TIME=...` timeline
     * covering the last ~2.5 hours (30-minute spacing), snapped back to a completed 15-minute UTC scan.
     */
    fun buildEumetsatTimeline(
        nowEpochSec: Long = System.currentTimeMillis() / 1000L,
        stepCount: Int = 6,
        stepMinutes: Int = 30
    ): List<SatelliteTimelineFrame> {
        val safeCount = stepCount.coerceAtLeast(1)
        val stepSec = stepMinutes.coerceAtLeast(15) * 60L
        // Meteosat FDK publishes every 15 min with ~15 min dissemination latency
        val latestAvailableSec = ((nowEpochSec - 15L * 60L) / 900L) * 900L
        val fmt = fr.meteomeru.app.util.DateFormatCache.get("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US, "UTC")
        return (safeCount - 1 downTo 0).map { stepsBack ->
            val ts = latestAvailableSec - stepsBack * stepSec
            SatelliteTimelineFrame(
                timestampSec = ts,
                isoUtc = fmt.format(java.util.Date(ts * 1000L))
            )
        }
    }

    /**
     * Returns a free, keyless live satellite cloud/imagery tile URL:
     * - EUMETSAT Meteosat IR 10.8 µm opaque 24-bit RGB satellite cloud imagery across Europe/Africa/Atlantic
     *   (decoded as RGB_565; optionally pinned to a specific ISO UTC [isoUtcTime] for animated ~2.5h playback).
     * - NASA GIBS MODIS Terra true-color satellite tiles everywhere else worldwide (live single-layer fallback).
     */
    private val ISO_UTC_TIME_REGEX = Regex("^\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}Z$")

    fun buildSatelliteCloudTileUrl(
        z: Int,
        x: Int,
        y: Int,
        latitude: Double,
        longitude: Double,
        isoUtcTime: String? = null
    ): String {
        val normX = normalizeTileX(x, z)
        return if (isWithinEumetsatCoverage(latitude, longitude)) {
            val bbox = tileToMercatorBbox(z, normX, y)
            val safeIsoTime = isoUtcTime?.trim()?.takeIf { ISO_UTC_TIME_REGEX.matches(it) }
            val timeParam = if (safeIsoTime != null) "&TIME=$safeIsoTime" else ""
            "https://view.eumetsat.int/geoserver/wms?service=WMS&version=1.1.1&request=GetMap&layers=msg_fes:ir108&styles=&bbox=$bbox&width=256&height=256&srs=EPSG:3857&format=image/png&transparent=true$timeParam"
        } else {
            val safeZ = z.coerceIn(1, 9)
            val shift = (z - safeZ).coerceAtLeast(0)
            val safeX = normalizeTileX(normX shr shift, safeZ)
            val safeY = y shr shift
            "https://gibs.earthdata.nasa.gov/wmts/epsg3857/best/MODIS_Terra_CorrectedReflectance_TrueColor/default/default/GoogleMapsCompatible_Level9/$safeZ/$safeY/$safeX.jpg"
        }
    }

    fun buildSatelliteTileUrlForMapZoom(
        mapZoom: Int,
        tileX: Int,
        tileY: Int,
        latitude: Double,
        longitude: Double,
        isoUtcTime: String? = null
    ): String {
        val satZoom = mapZoom.coerceIn(MIN_RADAR_ZOOM, MAX_SATELLITE_ZOOM)
        val shift = (mapZoom - satZoom).coerceAtLeast(0)
        val normX = normalizeTileX(tileX, mapZoom)
        return buildSatelliteCloudTileUrl(satZoom, normX shr shift, tileY shr shift, latitude, longitude, isoUtcTime)
    }

    fun computeSatelliteSubTileCrop(
        tileX: Int,
        tileY: Int,
        mapZoom: Int,
        imageWidth: Int,
        imageHeight: Int
    ): RadarSubTileCrop {
        val satZoom = mapZoom.coerceIn(MIN_RADAR_ZOOM, MAX_SATELLITE_ZOOM)
        val shift = (mapZoom - satZoom).coerceAtLeast(0)
        if (shift == 0) {
            return RadarSubTileCrop(0, 0, imageWidth.coerceAtLeast(1), imageHeight.coerceAtLeast(1))
        }
        val factor = 1 shl shift
        val mask = factor - 1
        val normX = normalizeTileX(tileX, mapZoom)
        val subX = normX and mask
        val subY = tileY and mask
        val left = (subX * imageWidth) / factor
        val top = (subY * imageHeight) / factor
        val right = ((subX + 1) * imageWidth) / factor
        val bottom = ((subY + 1) * imageHeight) / factor
        return RadarSubTileCrop(
            left = left,
            top = top,
            width = (right - left).coerceAtLeast(1),
            height = (bottom - top).coerceAtLeast(1)
        )
    }

    /**
     * Computes the next zoom level on double-tap: zooms in by +1 up to [MAX_MAP_ZOOM],
     * then cycles cleanly back to [DEFAULT_MAP_ZOOM].
     */
    fun nextDoubleTapZoom(currentZoom: Int): Int =
        if (currentZoom < MAX_MAP_ZOOM) currentZoom + 1 else DEFAULT_MAP_ZOOM

    private val timelineMutex = Mutex()
    @Volatile
    private var cachedTimeline: RainRadarTimeline? = null

    private val mapsAdapter by lazy {
        NetworkClient.moshi.adapter(RainViewerMapsDto::class.java)
    }

    private data class CachedTileEntry(
        val bitmap: ImageBitmap,
        val byteSize: Long
    )

    // Memory-bounded LRU cache for basemap & precipitation tiles (max 28 MB AND max 192 tiles)
    private val tileCacheLock = Any()
    private var currentTileCacheBytes: Long = 0L
    private val tileCache = LinkedHashMap<String, CachedTileEntry>(MAX_CACHED_TILES, 0.75f, true)
    private val inFlightTileLoads = fr.meteomeru.app.data.repository.InFlightRequestDeduplicator<String, ImageBitmap?>()

    fun clearMemoryCache() {
        synchronized(tileCacheLock) {
            tileCache.clear()
            currentTileCacheBytes = 0L
        }
    }

    private fun putCachedTile(url: String, bitmap: ImageBitmap, byteSize: Long) {
        synchronized(tileCacheLock) {
            tileCache.remove(url)?.let { prev ->
                currentTileCacheBytes = (currentTileCacheBytes - prev.byteSize).coerceAtLeast(0L)
            }
            val safeSize = byteSize.coerceAtLeast(1024L)
            tileCache[url] = CachedTileEntry(bitmap, safeSize)
            currentTileCacheBytes += safeSize

            val iter = tileCache.entries.iterator()
            while ((currentTileCacheBytes > MAX_TILE_CACHE_BYTES || tileCache.size > MAX_CACHED_TILES) && iter.hasNext()) {
                val eldest = iter.next()
                currentTileCacheBytes = (currentTileCacheBytes - eldest.value.byteSize).coerceAtLeast(0L)
                iter.remove()
            }
        }
    }

    /**
     * Converts WGS84 (latitude, longitude) to fractional Web Mercator slippy tile coordinates (x, y)
     * at the given zoom level. Pure and unit-testable.
     */
    fun latLonToTileXY(latitude: Double, longitude: Double, zoom: Int): Pair<Double, Double> {
        val clampedLat = latitude.coerceIn(-85.0511, 85.0511)
        val n = 2.0.pow(zoom)
        val x = ((longitude + 180.0) / 360.0) * n
        val latRad = Math.toRadians(clampedLat)
        val y = (1.0 - asinh(tan(latRad)) / PI) / 2.0 * n
        return x to y
    }

    fun normalizeTileX(tileX: Int, zoom: Int): Int {
        val n = 1 shl zoom
        return ((tileX % n) + n) % n
    }

    fun isValidTileY(tileY: Int, zoom: Int): Boolean {
        val n = 1 shl zoom
        return tileY in 0 until n
    }

    fun buildBasemapTileUrl(zoom: Int, x: Int, y: Int, isDark: Boolean): String {
        val normX = normalizeTileX(x, zoom)
        // Keyless Esri/ArcGIS public canvas basemaps (note: ArcGIS REST tiles use /{z}/{y}/{x} order)
        return if (isDark) {
            "https://services.arcgisonline.com/ArcGIS/rest/services/Canvas/World_Dark_Gray_Base/MapServer/tile/$zoom/$y/$normX"
        } else {
            "https://services.arcgisonline.com/ArcGIS/rest/services/Canvas/World_Light_Gray_Base/MapServer/tile/$zoom/$y/$normX"
        }
    }

    fun buildBasemapLabelsTileUrl(zoom: Int, x: Int, y: Int, isDark: Boolean): String {
        val normX = normalizeTileX(x, zoom)
        // Transparent city/region reference overlay drawn crisp above radar precipitation
        return if (isDark) {
            "https://services.arcgisonline.com/ArcGIS/rest/services/Canvas/World_Dark_Gray_Reference/MapServer/tile/$zoom/$y/$normX"
        } else {
            "https://services.arcgisonline.com/ArcGIS/rest/services/Canvas/World_Light_Gray_Reference/MapServer/tile/$zoom/$y/$normX"
        }
    }

    fun isBasemapTileUrl(url: String): Boolean = url.contains("arcgisonline.com")

    fun buildRadarTileUrl(host: String, framePath: String, zoom: Int, x: Int, y: Int): String {
        val effectiveZoom = zoom.coerceIn(0, MAX_RADAR_ZOOM)
        val shift = (zoom - effectiveZoom).coerceAtLeast(0)
        val scaledX = x shr shift
        val scaledY = y shr shift
        val normX = normalizeTileX(scaledX, effectiveZoom)
        // RainViewer 2026 free API: color scheme 2 = Universal Blue, smooth=1, snow=1, PNG, max zoom 7
        return "$host$framePath/256/$effectiveZoom/$normX/$scaledY/$RADAR_COLOR_SCHEME_UNIVERSAL_BLUE/1_1.png"
    }

    /**
     * Computes the exact pixel sub-rectangle inside a native zoom-7 RainViewer bitmap when the map
     * is overzoomed to zoom 8..11, guaranteeing pixel-accurate geographic alignment with ArcGIS tiles.
     */
    fun computeRadarSubTileCrop(
        tileX: Int,
        tileY: Int,
        zoom: Int,
        imageWidth: Int,
        imageHeight: Int
    ): RadarSubTileCrop {
        val shift = (zoom - MAX_RADAR_ZOOM).coerceAtLeast(0)
        if (shift == 0) {
            return RadarSubTileCrop(0, 0, imageWidth.coerceAtLeast(1), imageHeight.coerceAtLeast(1))
        }
        val factor = 1 shl shift
        val mask = factor - 1
        val normX = normalizeTileX(tileX, zoom)
        val subX = normX and mask
        val subY = tileY and mask
        val left = (subX * imageWidth) / factor
        val top = (subY * imageHeight) / factor
        val right = ((subX + 1) * imageWidth) / factor
        val bottom = ((subY + 1) * imageHeight) / factor
        return RadarSubTileCrop(
            left = left,
            top = top,
            width = (right - left).coerceAtLeast(1),
            height = (bottom - top).coerceAtLeast(1)
        )
    }

    fun getCachedTile(url: String): ImageBitmap? = synchronized(tileCacheLock) { tileCache[url]?.bitmap }

    suspend fun fetchTimeline(forceRefresh: Boolean = false): RainRadarTimeline? {
        val now = System.currentTimeMillis()
        val existing = cachedTimeline
        if (!forceRefresh && existing != null && (now - existing.fetchedAtMs) < TIMELINE_TTL_MS) {
            return existing
        }

        return timelineMutex.withLock {
            val recheck = cachedTimeline
            if (!forceRefresh && recheck != null && (System.currentTimeMillis() - recheck.fetchedAtMs) < TIMELINE_TTL_MS) {
                return@withLock recheck
            }

            withContext(Dispatchers.IO) {
                try {
                    val reqBuilder = Request.Builder()
                        .url(WEATHER_MAPS_URL)
                        .header("User-Agent", TILE_USER_AGENT)
                    if (forceRefresh) {
                        reqBuilder.cacheControl(okhttp3.CacheControl.FORCE_NETWORK)
                    }
                    val req = reqBuilder.build()
                    NetworkClient.okHttpClient.newCall(req).let { call ->
                        with(NetworkClient) { call.awaitResponse() }
                    }.use { resp ->
                        if (!resp.isSuccessful) return@withContext cachedTimeline?.takeIf { (System.currentTimeMillis() - it.fetchedAtMs) <= 90L * 60_000L }
                        val body = NetworkClient.readResponseBodyBounded(resp, MAX_TIMELINE_JSON_BYTES)
                            ?: return@withContext cachedTimeline?.takeIf { (System.currentTimeMillis() - it.fetchedAtMs) <= 90L * 60_000L }
                        val parsed = parseWeatherMapsJson(body) ?: return@withContext cachedTimeline?.takeIf { (System.currentTimeMillis() - it.fetchedAtMs) <= 90L * 60_000L }
                        cachedTimeline = parsed
                        parsed
                    }
                } catch (ce: kotlinx.coroutines.CancellationException) {
                    throw ce
                } catch (_: Exception) {
                    cachedTimeline?.takeIf { (System.currentTimeMillis() - it.fetchedAtMs) <= 90L * 60_000L }
                }
            }
        }
    }

    private val SAFE_RADAR_PATH_REGEX = Regex("^/[A-Za-z0-9/_-]+$")

    private fun sanitizeRainViewerHost(rawHost: String?): String {
        val defaultHost = "https://tilecache.rainviewer.com"
        val candidate = rawHost?.trim()?.trimEnd('/') ?: return defaultHost
        val parsed = candidate.toHttpUrlOrNull() ?: return defaultHost
        if (!parsed.isHttps || parsed.port != 443 || parsed.username.isNotEmpty() ||
            parsed.password.isNotEmpty() || parsed.query != null || parsed.fragment != null
        ) {
            return defaultHost
        }
        val hostLower = parsed.host.lowercase(java.util.Locale.ROOT)
        return if (hostLower == "rainviewer.com" || hostLower.endsWith(".rainviewer.com")) {
            "https://${parsed.host}"
        } else {
            defaultHost
        }
    }

    private const val MIN_VALID_RADAR_EPOCH_SEC = 1_500_000_000L // 2017-07-14
    private const val MAX_VALID_RADAR_EPOCH_SEC = 4_102_444_800L // 2100-01-01
    private const val MAX_RAW_PAST_FRAMES = 64

    internal fun parseWeatherMapsJson(jsonString: String): RainRadarTimeline? {
        return try {
            val dto = mapsAdapter.fromJson(jsonString) ?: return null
            val host = sanitizeRainViewerHost(dto.host)
            val radar = dto.radar ?: return null

            val pastFrames = radar.past.orEmpty().take(MAX_RAW_PAST_FRAMES).mapNotNull { item ->
                val time = item.time ?: 0L
                val path = item.path?.trim() ?: ""
                val isSafePath = path.length <= 128 &&
                    !path.startsWith("//") && !path.contains("..") &&
                    SAFE_RADAR_PATH_REGEX.matches(path)
                if (time in MIN_VALID_RADAR_EPOCH_SEC..MAX_VALID_RADAR_EPOCH_SEC && isSafePath) {
                    RainRadarFrame(time, path, isNowcast = false)
                } else {
                    null
                }
            }

            // RainViewer 2026 free public API provides radar.past only (ignore nowcast); cap window to 90 minutes (max 10 frames)
            val latestTimeSec = pastFrames.maxOfOrNull { it.timestampSec } ?: return null
            val windowPast = pastFrames.filter { it.timestampSec >= latestTimeSec - 90L * 60L }
            val trimmedPast = if (windowPast.size > 10) windowPast.takeLast(10) else windowPast
            if (trimmedPast.isEmpty()) return null
            val nowIndex = (trimmedPast.size - 1).coerceAtLeast(0)

            RainRadarTimeline(
                host = host,
                frames = trimmedPast,
                nowIndex = nowIndex,
                fetchedAtMs = System.currentTimeMillis()
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun isAllowedTileUrl(url: String): Boolean {
        val parsed = url.toHttpUrlOrNull() ?: return false
        if (!parsed.isHttps || parsed.port != 443 || parsed.username.isNotEmpty() || parsed.password.isNotEmpty()) {
            return false
        }
        val host = parsed.host.lowercase(java.util.Locale.ROOT)
        return host == "rainviewer.com" ||
            host.endsWith(".rainviewer.com") ||
            host == "services.arcgisonline.com" ||
            host == "view.eumetsat.int" ||
            host == "gibs.earthdata.nasa.gov"
    }

    private val tileOkHttpClient by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        NetworkClient.okHttpClient.newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }

    private val noStoreTileOkHttpClient by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        NetworkClient.noStoreOkHttpClient.newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }

    /**
     * Loads and decodes a tile into the 28 MB LRU cache.
     * - Opaque ArcGIS canvas basemaps, EUMETSAT IR RGB PNGs & NASA GIBS JPEGs (`isOpaqueBasemap = true`) are decoded in `RGB_565` (2x less RAM).
     * - Transparent RainViewer precipitation & reference label tiles (`isOpaqueBasemap = false`) preserve alpha in `ARGB_8888`.
     * - When `noStore = true`, routes through the cache-less OkHttpClient so GPS-derived tile URLs never touch disk cache.
     */
    suspend fun loadTile(
        url: String,
        isOpaqueBasemap: Boolean = false,
        noStore: Boolean = false
    ): ImageBitmap? {
        if (!isAllowedTileUrl(url)) return null
        getCachedTile(url)?.let { return it }
        return inFlightTileLoads.execute(url) {
            getCachedTile(url)?.let { return@execute it }
            withContext(Dispatchers.IO) {
                try {
                    val reqBuilder = Request.Builder()
                        .url(url)
                        .header("User-Agent", TILE_USER_AGENT)
                    if (noStore) {
                        reqBuilder.cacheControl(okhttp3.CacheControl.Builder().noStore().noCache().build())
                    }
                    val req = reqBuilder.build()
                    val client = if (noStore) noStoreTileOkHttpClient else tileOkHttpClient
                    client.newCall(req).let { call ->
                        with(NetworkClient) { call.awaitResponse() }
                    }.use { resp ->
                        if (!resp.isSuccessful) return@withContext null
                        val respBody = resp.body
                        if (respBody.contentLength() > MAX_TILE_PAYLOAD_BYTES) return@withContext null
                        val src = respBody.source()
                        src.request(MAX_TILE_PAYLOAD_BYTES + 1)
                        if (src.buffer.size > MAX_TILE_PAYLOAD_BYTES) return@withContext null
                        val bytes = src.readByteArray()
                        if (bytes.isEmpty()) return@withContext null

                        // Inspect decoded bounds before allocating pixel buffer (protects against PNG bombs)
                        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, boundsOpts)
                        if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0 ||
                            boundsOpts.outWidth > MAX_TILE_DIMENSION_PX || boundsOpts.outHeight > MAX_TILE_DIMENSION_PX
                        ) {
                            return@withContext null
                        }

                        val options = BitmapFactory.Options().apply {
                            inPreferredConfig = if (isOpaqueBasemap) Bitmap.Config.RGB_565 else Bitmap.Config.ARGB_8888
                        }
                        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return@withContext null
                        val byteCount = bmp.allocationByteCount.toLong()
                        val img = bmp.asImageBitmap()
                        putCachedTile(url, img, byteCount)
                        img
                    }
                } catch (ce: kotlinx.coroutines.CancellationException) {
                    throw ce
                } catch (_: OutOfMemoryError) {
                    clearMemoryCache()
                    null
                } catch (_: Exception) {
                    null
                }
            }
        }
    }

    /**
     * Computes integer center tile coordinates and fractional pixel offset inside the center tile.
     */
    fun tileCenterAndFraction(latitude: Double, longitude: Double, zoom: Int): Triple<Int, Int, Pair<Double, Double>> {
        val (fx, fy) = latLonToTileXY(latitude, longitude, zoom)
        val cx = floor(fx).toInt()
        val cy = floor(fy).toInt()
        return Triple(cx, cy, (fx - cx) to (fy - cy))
    }
}
