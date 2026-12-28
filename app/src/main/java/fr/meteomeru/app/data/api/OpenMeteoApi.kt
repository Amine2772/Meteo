package fr.meteomeru.app.data.api

import android.content.Context
import com.squareup.moshi.Moshi
import fr.meteomeru.app.util.AppStrings
import okhttp3.Cache
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.ResponseBody
import okio.Buffer
import okio.ForwardingSource
import okio.Source
import okio.buffer
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Query
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

interface OpenMeteoApi {

    /**
     * Météo-France model endpoint (AROME HD 1.3 km and ARPEGE)
     * Uses forecast_hours/past_hours parameters configured by the caller to fetch only the required window.
     */
    @GET("v1/meteofrance")
    suspend fun getMeteoFranceForecast(
        @Query("latitude") latitude: Double = 49.2372,
        @Query("longitude") longitude: Double = 2.1350,
        @Query("current") current: String = "temperature_2m,relative_humidity_2m,apparent_temperature,is_day,precipitation,weather_code,wind_speed_10m,wind_direction_10m,wind_gusts_10m,surface_pressure,pressure_msl,dew_point_2m,visibility",
        @Query("hourly") hourly: String = "temperature_2m,relative_humidity_2m,precipitation,weather_code,wind_speed_10m,wind_direction_10m,wind_gusts_10m,surface_pressure,pressure_msl,cloud_cover,cloud_cover_low,cloud_cover_mid,cloud_cover_high,dew_point_2m,is_day",
        @Query("daily") daily: String = "weather_code,temperature_2m_max,temperature_2m_min,precipitation_sum,wind_speed_10m_max,wind_gusts_10m_max,sunrise,sunset,uv_index_max",
        @Query("timezone") timezone: String = "Europe/Paris",
        @Query("forecast_hours") forecastHours: Int? = 72,
        @Query("past_hours") pastHours: Int? = 12,
        @Query("elevation") elevation: Double? = null,
        @Header("Cache-Control") cacheControl: String? = null
    ): ForecastResponseDto

    /**
     * Standard forecast endpoint (Multi-Sources fusion or ECMWF with precipitation_probability %, soil moisture/temp,
     * 15-minute short-term rain nowcast & 72h hourly breakdowns)
     */
    @GET("v1/forecast")
    suspend fun getForecast(
        @Query("latitude") latitude: Double = 49.2372,
        @Query("longitude") longitude: Double = 2.1350,
        @Query("current") current: String = "temperature_2m,relative_humidity_2m,apparent_temperature,is_day,precipitation,weather_code,wind_speed_10m,wind_direction_10m,wind_gusts_10m,surface_pressure,pressure_msl,dew_point_2m,visibility",
        @Query("minutely_15") minutely15: String? = "precipitation",
        @Query("forecast_minutely_15") forecastMinutely15: Int? = 12,
        @Query("hourly") hourly: String = "temperature_2m,relative_humidity_2m,precipitation_probability,precipitation,weather_code,wind_speed_10m,wind_direction_10m,wind_gusts_10m,surface_pressure,pressure_msl,cloud_cover,cloud_cover_low,cloud_cover_mid,cloud_cover_high,dew_point_2m,visibility,is_day,soil_temperature_0_to_7cm,soil_moisture_0_to_7cm",
        @Query("daily") daily: String = "weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max,precipitation_sum,wind_speed_10m_max,wind_gusts_10m_max,sunrise,sunset,uv_index_max,sunshine_duration",
        @Query("timezone") timezone: String = "Europe/Paris",
        @Query("models") models: String? = null,
        @Query("forecast_hours") forecastHours: Int? = 72,
        @Query("past_hours") pastHours: Int? = 12,
        @Query("elevation") elevation: Double? = null,
        @Header("Cache-Control") cacheControl: String? = null
    ): ForecastResponseDto

    /**
     * Plateau probe (~3 km north on Pays de Thelle crest, native DEM elevation)
     * used strictly for Méru / Esches valley thermal inversion detection.
     */
    @GET("v1/forecast")
    suspend fun getPlateauProbe(
        @Query("latitude") latitude: Double = 49.2642,
        @Query("longitude") longitude: Double = 2.1350,
        @Query("elevation") elevation: Double? = null,
        @Query("models") models: String? = null,
        @Query("current") current: String = "temperature_2m,relative_humidity_2m,weather_code,wind_speed_10m,visibility",
        @Query("timezone") timezone: String = "Europe/Paris",
        @Header("Cache-Control") cacheControl: String? = null
    ): ForecastResponseDto
}

interface OpenMeteoArchiveApi {
    @GET("v1/archive")
    suspend fun getHistoricalDaily(
        @Query("latitude") latitude: Double,
        @Query("longitude") longitude: Double,
        @Query("start_date") startDate: String,
        @Query("end_date") endDate: String,
        @Query("daily") daily: String = "temperature_2m_max,temperature_2m_min,precipitation_sum,sunshine_duration",
        @Query("timezone") timezone: String = "Europe/Paris"
    ): ArchiveResponseDto
}

interface OpenMeteoAirQualityApi {
    @GET("v1/air-quality")
    suspend fun getAirQuality(
        @Query("latitude") latitude: Double = 49.2372,
        @Query("longitude") longitude: Double = 2.1350,
        @Query("current") current: String = "european_aqi,pm10,pm2_5,nitrogen_dioxide,ozone,sulphur_dioxide,uv_index,alder_pollen,birch_pollen,grass_pollen,mugwort_pollen,olive_pollen,ragweed_pollen",
        @Query("timezone") timezone: String = "Europe/Paris",
        @Header("Cache-Control") cacheControl: String? = null
    ): AirQualityResponseDto
}

interface OpenMeteoGeocodingApi {
    @GET("v1/search")
    suspend fun searchCities(
        @Query("name") name: String,
        @Query("count") count: Int = 15,
        @Query("language") language: String = "fr",
        @Query("format") format: String = "json"
    ): GeocodingResponseDto
}

class ResponseTooLargeException(message: String) : IOException(message)

class UntrustedRedirectException(message: String) : IOException(message)

object NetworkClient {
    private const val HTTP_CACHE_SIZE_BYTES = 15L * 1024L * 1024L // 15 MB disk cache
    private const val MAX_TRANSIENT_RETRIES = 1
    private const val MAX_RETRY_AFTER_MS = 2_000L
    internal const val MAX_DECOMPRESSED_RESPONSE_BYTES = 4L * 1024L * 1024L // 4 MB gzip/response bomb cap

    internal val ALLOWED_REDIRECT_HOSTS: Set<String> = setOf(
        "api.open-meteo.com",
        "air-quality-api.open-meteo.com",
        "archive-api.open-meteo.com",
        "geocoding-api.open-meteo.com",
        "geo.api.gouv.fr",
        "djlorenz.github.io",
        "feeds.meteoalarm.org",
        "services.swpc.noaa.gov",
        "api.rainviewer.com",
        "tilecache.rainviewer.com",
        "view.eumetsat.int",
        "gibs.earthdata.nasa.gov",
        "api.github.com",
        "public.opendatasoft.com"
    )

    private fun redirectProviderFamily(hostLower: String): String = when {
        hostLower == "open-meteo.com" || hostLower.endsWith(".open-meteo.com") -> "open-meteo.com"
        hostLower == "rainviewer.com" || hostLower.endsWith(".rainviewer.com") -> "rainviewer.com"
        else -> hostLower
    }

    internal fun isAllowedHttpsRedirectTarget(
        requestUrl: okhttp3.HttpUrl,
        locationHeader: String?
    ): Boolean {
        val rawLocation = locationHeader?.trim()?.takeIf { it.isNotEmpty() } ?: return false
        val target = requestUrl.resolve(rawLocation) ?: return false
        if (!target.isHttps || target.port != 443) return false
        if (target.username.isNotEmpty() || target.password.isNotEmpty()) return false
        val sourceHost = requestUrl.host.lowercase(java.util.Locale.ROOT)
        val targetHost = target.host.lowercase(java.util.Locale.ROOT)
        if (targetHost !in ALLOWED_REDIRECT_HOSTS) return false
        return redirectProviderFamily(sourceHost) == redirectProviderFamily(targetHost)
    }

    private class BoundedForwardingSource(
        delegate: Source,
        private val maxBytes: Long
    ) : ForwardingSource(delegate) {
        private var totalBytesRead = 0L

        override fun read(sink: Buffer, byteCount: Long): Long {
            val bytesRead = super.read(sink, byteCount)
            if (bytesRead != -1L) {
                totalBytesRead += bytesRead
                if (totalBytesRead > maxBytes) {
                    throw ResponseTooLargeException("HTTP response exceeded $maxBytes bytes limit")
                }
            }
            return bytesRead
        }
    }

    internal fun createBoundedResponseBody(
        body: ResponseBody,
        maxBytes: Long = MAX_DECOMPRESSED_RESPONSE_BYTES
    ): ResponseBody {
        val declaredLength = body.contentLength()
        if (declaredLength > maxBytes) {
            body.close()
            throw ResponseTooLargeException("HTTP response Content-Length ($declaredLength) exceeded $maxBytes bytes limit")
        }
        val boundedSource = BoundedForwardingSource(body.source(), maxBytes).buffer()
        return object : ResponseBody() {
            override fun contentType() = body.contentType()
            override fun contentLength() = declaredLength
            override fun source() = boundedSource
            override fun close() {
                try {
                    boundedSource.close()
                } finally {
                    body.close()
                }
            }
        }
    }

    internal fun createBoundedResponseSizeInterceptor(
        maxBytes: Long = MAX_DECOMPRESSED_RESPONSE_BYTES
    ): Interceptor = Interceptor { chain ->
        val response = chain.proceed(chain.request())
        val body = response.body
        val boundedBody = try {
            createBoundedResponseBody(body, maxBytes)
        } catch (e: ResponseTooLargeException) {
            response.close()
            throw e
        }
        response.newBuilder().body(boundedBody).build()
    }

    internal val boundedResponseSizeInterceptor: Interceptor =
        createBoundedResponseSizeInterceptor(MAX_DECOMPRESSED_RESPONSE_BYTES)

    internal fun parseBoundedRetryAfterMs(headerValue: String?, nowMs: Long = System.currentTimeMillis()): Long? {
        val trimmed = headerValue?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val seconds = trimmed.toLongOrNull()
        if (seconds != null) {
            return (seconds.coerceIn(0L, 2L) * 1_000L).coerceAtMost(MAX_RETRY_AFTER_MS)
        }
        val parsedDate = fr.meteomeru.app.util.DateFormatCache.parse(
            pattern = "EEE, dd MMM yyyy HH:mm:ss zzz",
            source = trimmed,
            locale = java.util.Locale.US,
            timeZoneId = "GMT"
        ) ?: return null
        return (parsedDate.time - nowMs).coerceIn(0L, MAX_RETRY_AFTER_MS)
    }

    internal val httpsRedirectAllowlistInterceptor = Interceptor { chain ->
        val request = chain.request()
        val response = chain.proceed(request)
        if (response.code in 300..399 && response.code != 304) {
            val location = response.header("Location")
            if (!isAllowedHttpsRedirectTarget(request.url, location)) {
                response.close()
                throw UntrustedRedirectException("Blocked untrusted HTTP redirect (${response.code})")
            }
        }
        response
    }

    /**
     * Suspending, cancellation-aware OkHttp call wrapper: cancels the underlying HTTP socket
     * immediately when the owning coroutine is cancelled instead of blocking an IO thread until TCP timeout.
     */
    internal suspend fun Call.awaitResponse(): Response = suspendCancellableCoroutine { cont ->
        cont.invokeOnCancellation {
            fr.meteomeru.app.util.runSuspendQuietly { cancel() }
        }
        enqueue(object : Callback {
            override fun onResponse(call: Call, response: Response) {
                if (cont.isActive) {
                    cont.resume(response) { _, res, _ ->
                        fr.meteomeru.app.util.runSuspendQuietly { res.close() }
                    }
                } else {
                    response.close()
                }
            }

            override fun onFailure(call: Call, e: IOException) {
                if (cont.isActive) {
                    cont.resumeWithException(e)
                }
            }
        })
    }

    internal fun readResponseBodyBounded(response: Response, maxBytes: Long = 1024L * 1024L): String? {
        val body = response.body
        if (body.contentLength() > maxBytes) return null
        val src = body.source()
        src.request(maxBytes + 1)
        if (src.buffer.size > maxBytes) return null
        return body.string()
    }

    internal fun clearHttpDiskCache() {
        fr.meteomeru.app.util.runSuspendQuietly { okHttpClient.cache?.evictAll() }
    }

    @Volatile
    private var httpCacheDir: File? = null

    /**
     * Registers the app cache directory for OkHttp's 15 MB HTTP disk cache (`cacheDir/http_cache`).
     * Must be invoked on Dispatchers.IO before the first network request.
     */
    fun initHttpCache(context: Context) {
        if (httpCacheDir == null) {
            httpCacheDir = File(context.applicationContext.cacheDir, "http_cache")
        }
    }

    // 100% KSP codegen Moshi adapters (zero kotlin-reflect dependency, -2.5 MB APK & faster cold start)
    val moshi: Moshi by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        Moshi.Builder().build()
    }

    internal val transientRetryInterceptor = Interceptor { chain ->
        val request = chain.request()
        val isIdempotent = request.method.equals("GET", ignoreCase = true) ||
            request.method.equals("HEAD", ignoreCase = true)
        if (!isIdempotent) {
            return@Interceptor chain.proceed(request)
        }

        var attempt = 0
        var lastException: IOException? = null

        while (attempt <= MAX_TRANSIENT_RETRIES) {
            try {
                val response: Response = chain.proceed(request)
                // Retry only on transient rate-limit or gateway/server overload errors (429, 502, 503, 504)
                val code = response.code
                val isTransientStatus = code == 429 || code == 502 || code == 503 || code == 504
                if (isTransientStatus && attempt < MAX_TRANSIENT_RETRIES) {
                    val retryAfterMs = if (code == 429) parseBoundedRetryAfterMs(response.header("Retry-After")) else null
                    response.close()
                    val backoffMs = retryAfterMs ?: (280L shl attempt)
                    if (backoffMs > 0L) {
                        var remainingMs = backoffMs
                        while (remainingMs > 0L && !chain.call().isCanceled()) {
                            val stepMs = remainingMs.coerceAtMost(100L)
                            try {
                                Thread.sleep(stepMs)
                            } catch (_: InterruptedException) {
                                Thread.currentThread().interrupt()
                                break
                            }
                            remainingMs -= stepMs
                        }
                    }
                    if (chain.call().isCanceled()) {
                        throw IOException("Canceled")
                    }
                    attempt++
                    continue
                }
                return@Interceptor response
            } catch (ioe: IOException) {
                lastException = ioe
                val nonRetryable = ioe is java.net.UnknownHostException ||
                    ioe is javax.net.ssl.SSLException ||
                    ioe is UntrustedRedirectException ||
                    ioe is ResponseTooLargeException
                if (nonRetryable || chain.call().isCanceled() || attempt >= MAX_TRANSIENT_RETRIES) {
                    throw ioe
                }
                val backoffMs = 280L shl attempt
                var remainingMs = backoffMs
                while (remainingMs > 0L && !chain.call().isCanceled()) {
                    val stepMs = remainingMs.coerceAtMost(100L)
                    try {
                        Thread.sleep(stepMs)
                    } catch (_: InterruptedException) {
                        Thread.currentThread().interrupt()
                        throw ioe
                    }
                    remainingMs -= stepMs
                }
                if (chain.call().isCanceled()) {
                    throw ioe
                }
                attempt++
            }
        }
        throw (lastException ?: IOException("Network request failed after retries"))
    }

    val okHttpClient: OkHttpClient by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        val httpDispatcher = okhttp3.Dispatcher().apply {
            maxRequests = 48
            maxRequestsPerHost = 12 // Multiplexes radar & map tiles efficiently over HTTP/2
        }
        OkHttpClient.Builder()
            .dispatcher(httpDispatcher)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .callTimeout(22, TimeUnit.SECONDS)
            .connectionPool(okhttp3.ConnectionPool(8, 5, TimeUnit.MINUTES))
            .connectionSpecs(listOf(okhttp3.ConnectionSpec.MODERN_TLS))
            .protocols(listOf(okhttp3.Protocol.HTTP_2, okhttp3.Protocol.HTTP_1_1))
            .followSslRedirects(false)
            .retryOnConnectionFailure(true)
            .apply {
                httpCacheDir?.let { dir ->
                    fr.meteomeru.app.util.runSuspendQuietly { cache(Cache(dir, HTTP_CACHE_SIZE_BYTES)) }
                }
            }
            .addInterceptor { chain ->
                val original = chain.request()
                val request = if (original.header("User-Agent") == null) {
                    original.newBuilder()
                        .header("User-Agent", "MeteoMeru/${fr.meteomeru.app.data.model.AppVersionInfo.currentVersionName} (Android)")
                        .build()
                } else {
                    original
                }
                chain.proceed(request)
            }
            .addInterceptor(transientRetryInterceptor)
            .addInterceptor(boundedResponseSizeInterceptor)
            .addNetworkInterceptor(httpsRedirectAllowlistInterceptor)
            .build()
    }

    private val moshiConverterFactory: MoshiConverterFactory by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        MoshiConverterFactory.create(moshi)
    }

    val weatherApi: OpenMeteoApi by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        Retrofit.Builder()
            .baseUrl("https://api.open-meteo.com/")
            .client(okHttpClient)
            .addConverterFactory(moshiConverterFactory)
            .validateEagerly(fr.meteomeru.app.BuildConfig.DEBUG)
            .build()
            .create(OpenMeteoApi::class.java)
    }

    val archiveApi: OpenMeteoArchiveApi by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        Retrofit.Builder()
            .baseUrl("https://archive-api.open-meteo.com/")
            .client(okHttpClient)
            .addConverterFactory(moshiConverterFactory)
            .validateEagerly(fr.meteomeru.app.BuildConfig.DEBUG)
            .build()
            .create(OpenMeteoArchiveApi::class.java)
    }

    val airQualityApi: OpenMeteoAirQualityApi by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        Retrofit.Builder()
            .baseUrl("https://air-quality-api.open-meteo.com/")
            .client(okHttpClient)
            .addConverterFactory(moshiConverterFactory)
            .validateEagerly(fr.meteomeru.app.BuildConfig.DEBUG)
            .build()
            .create(OpenMeteoAirQualityApi::class.java)
    }

    val geocodingApi: OpenMeteoGeocodingApi by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        Retrofit.Builder()
            .baseUrl("https://geocoding-api.open-meteo.com/")
            .client(okHttpClient)
            .addConverterFactory(moshiConverterFactory)
            .validateEagerly(fr.meteomeru.app.BuildConfig.DEBUG)
            .build()
            .create(OpenMeteoGeocodingApi::class.java)
    }

    /**
     * Cache-less OkHttpClient sharing the primary dispatcher & connection pool.
     * Used for all live GPS coordinate requests so coordinates are NEVER written to `cacheDir/http_cache`.
     */
    val noStoreOkHttpClient: OkHttpClient by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        okHttpClient.newBuilder()
            .cache(null)
            .addInterceptor { chain ->
                val req = chain.request().newBuilder()
                    .cacheControl(okhttp3.CacheControl.Builder().noStore().noCache().build())
                    .build()
                chain.proceed(req)
            }
            .build()
    }

    val noStoreWeatherApi: OpenMeteoApi by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        Retrofit.Builder()
            .baseUrl("https://api.open-meteo.com/")
            .client(noStoreOkHttpClient)
            .addConverterFactory(moshiConverterFactory)
            .validateEagerly(fr.meteomeru.app.BuildConfig.DEBUG)
            .build()
            .create(OpenMeteoApi::class.java)
    }

    val noStoreArchiveApi: OpenMeteoArchiveApi by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        Retrofit.Builder()
            .baseUrl("https://archive-api.open-meteo.com/")
            .client(noStoreOkHttpClient)
            .addConverterFactory(moshiConverterFactory)
            .validateEagerly(fr.meteomeru.app.BuildConfig.DEBUG)
            .build()
            .create(OpenMeteoArchiveApi::class.java)
    }

    val noStoreAirQualityApi: OpenMeteoAirQualityApi by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        Retrofit.Builder()
            .baseUrl("https://air-quality-api.open-meteo.com/")
            .client(noStoreOkHttpClient)
            .addConverterFactory(moshiConverterFactory)
            .validateEagerly(fr.meteomeru.app.BuildConfig.DEBUG)
            .build()
            .create(OpenMeteoAirQualityApi::class.java)
    }

    @Volatile
    private var warmedUp = false

    private val dnsPrewarmed = java.util.concurrent.atomic.AtomicBoolean(false)
    private val dnsPrewarmScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * Resolves primary weather API hostnames asynchronously off the UI thread so the first TLS
     * handshake hits the OS DNS cache directly.
     */
    fun prewarmDnsAsync() {
        if (!dnsPrewarmed.compareAndSet(false, true)) return
        dnsPrewarmScope.launch {
            fr.meteomeru.app.util.runSuspendQuietly { java.net.InetAddress.getAllByName("api.open-meteo.com") }
            fr.meteomeru.app.util.runSuspendQuietly { java.net.InetAddress.getAllByName("air-quality-api.open-meteo.com") }
        }
    }

    /**
     * Pre-initializes OkHttp, Moshi adapters, and Retrofit ServiceMethod caches sequentially
     * on Dispatchers.IO so concurrent forecast requests never stall on Retrofit's synchronized
     * loadServiceMethod lock during cold startup.
     */
    fun warmUp() {
        if (warmedUp) return
        synchronized(this) {
            if (warmedUp) return
            val _ = moshi.adapter(ForecastResponseDto::class.java)
            val _ = moshi.adapter(AirQualityResponseDto::class.java)
            weatherApi
            airQualityApi
            archiveApi
            warmedUp = true
        }
    }
}

/**
 * Fetches live Planetary Kp-index and Solar Wind Speed from NOAA Space Weather Prediction Center (SWPC).
 * Never fabricates fallback telemetry when NOAA endpoints are unreachable.
 */
object NoaaSpaceWeatherService {
    private val KP_ARRAY_REGEX = Regex("""\["(\d{4}-\d{2}-\d{2}[^"]*)","([0-9.]+)"""")
    private val KP_OBJECT_REGEX = Regex(""""(?:kp|Kp|kp_index)"\s*:\s*(?:"([0-9]+(?:\.[0-9]+)?)"|([0-9]+(?:\.[0-9]+)?))""")
    private val ESTIMATED_KP_REGEX = Regex(""""estimated_kp"\s*:\s*(?:"([0-9]+(?:\.[0-9]+)?)"|([0-9]+(?:\.[0-9]+)?))""")
    private val TIME_TAG_REGEX = Regex(""""time_tag"\s*:\s*"([^"]+)"""")
    private val SOLAR_WIND_REGEX = Regex(""""(?:WindSpeed|wind_speed|proton_speed)"\s*:\s*"?([0-9]+(?:\.[0-9]+)?)"?""", RegexOption.IGNORE_CASE)

    private val fetchMutex = Mutex()
    @Volatile
    private var cachedSpaceWeather: fr.meteomeru.app.data.model.SpaceWeatherInfo? = null
    @Volatile
    private var cachedAtMillis: Long = 0L

    fun getLastKnownSpaceWeather(): fr.meteomeru.app.data.model.SpaceWeatherInfo? =
        cachedSpaceWeather?.takeIf { it.isLiveData }

    /**
     * Parses NOAA SWPC planetary K-index JSON (supports array-of-arrays, 3h Kp objects, and 1m estimated_kp fallback).
     * Returns Triple(latestKp, max24hKp, latestTimeTagUtc) or null if unparseable/empty.
     */
    internal fun parseNoaaKpJson(body: String): Triple<Double, Double, String?>? {
        if (body.isBlank()) return null
        val arrayMatches = KP_ARRAY_REGEX.findAll(body)
            .mapNotNull { m ->
                val ts = m.groupValues.getOrNull(1)?.take(32)
                val v = m.groupValues.getOrNull(2)?.toDoubleOrNull()
                if (v != null && v in 0.0..9.5) ts to v.coerceIn(0.0, 9.0) else null
            }
            .toList()
        if (arrayMatches.isNotEmpty()) {
            val latest = arrayMatches.last()
            val max24h = arrayMatches.takeLast(8).maxOf { it.second }
            return Triple(latest.second, max24h, latest.first)
        }

        // Prefer estimated_kp when reading the 1-minute real-time feed (avoids integer-only kp_index rounding)
        val estimatedMatches = ESTIMATED_KP_REGEX.findAll(body)
            .mapNotNull { m ->
                val raw = m.groupValues.getOrNull(1)?.takeIf { it.isNotEmpty() } ?: m.groupValues.getOrNull(2)
                raw?.toDoubleOrNull()?.takeIf { it in 0.0..9.5 }?.coerceIn(0.0, 9.0)
            }
            .toList()
        if (estimatedMatches.isNotEmpty()) {
            val latestKp = estimatedMatches.last()
            // 1-minute planetary_k_index_1m feed: 24h = 1440 samples (was 360 = 6h)
            val max24h = estimatedMatches.takeLast(1440).maxOrNull() ?: latestKp
            val tailIdx = body.lastIndexOf("\"time_tag\"").coerceAtLeast(0)
            val latestTs = TIME_TAG_REGEX.find(body, tailIdx)?.groupValues?.getOrNull(1)?.take(32)
            return Triple(latestKp, max24h, latestTs)
        }

        val objValues = KP_OBJECT_REGEX.findAll(body)
            .mapNotNull { m ->
                val raw = m.groupValues.getOrNull(1)?.takeIf { it.isNotEmpty() } ?: m.groupValues.getOrNull(2)
                raw?.toDoubleOrNull()?.takeIf { it in 0.0..9.5 }?.coerceIn(0.0, 9.0)
            }
            .toList()
        if (objValues.isNotEmpty()) {
            val latestKp = objValues.last()
            val max24h = objValues.takeLast(8).maxOrNull() ?: latestKp
            val tailIdx = body.lastIndexOf("\"time_tag\"").coerceAtLeast(0)
            val latestTs = TIME_TAG_REGEX.find(body, tailIdx)?.groupValues?.getOrNull(1)?.take(32)
            return Triple(latestKp, max24h, latestTs)
        }
        return null
    }

    /**
     * Parses NOAA SWPC solar wind speed summary JSON (`WindSpeed` or `wind_speed`, integer or float km/s).
     */
    internal fun parseNoaaSolarWindJson(body: String): Int? {
        if (body.isBlank()) return null
        val raw = SOLAR_WIND_REGEX.find(body)?.groupValues?.getOrNull(1)?.toDoubleOrNull() ?: return null
        val rounded = kotlin.math.round(raw).toInt()
        return rounded.takeIf { it in 150..2500 }
    }

    /**
     * Computes geomagnetic latitude (°) using the centered IGRF Earth magnetic dipole pole (~80.85°N, -72.76°E).
     * North America sits closer to the magnetic pole than Western Europe at the same geographic latitude,
     * while East Asia sits farther from it.
     */
    fun computeGeomagneticLatitude(latitude: Double, longitude: Double): Double {
        val latRad = Math.toRadians(latitude.coerceIn(-90.0, 90.0))
        val lonRad = Math.toRadians(longitude)
        val poleLatRad = Math.toRadians(80.85)
        val poleLonRad = Math.toRadians(-72.76)
        val sinMag = (kotlin.math.sin(latRad) * kotlin.math.sin(poleLatRad) +
            kotlin.math.cos(latRad) * kotlin.math.cos(poleLatRad) * kotlin.math.cos(lonRad - poleLonRad))
            .coerceIn(-1.0, 1.0)
        return Math.toDegrees(kotlin.math.asin(sinMag))
    }

    /**
     * Returns the realistic NOAA SWPC Kp threshold for probable horizon aurora visibility
     * at a given geographic coordinate using geomagnetic dipole latitude.
     * Returns null when geomagnetic latitude is too low (< 36° absolute) outside historic events.
     */
    fun requiredKpForProbableAurora(latitude: Double, longitude: Double = 2.135): Double? {
        val absMagLat = kotlin.math.abs(computeGeomagneticLatitude(latitude, longitude))
        return when {
            absMagLat >= 64.0 -> 2.5
            absMagLat >= 59.0 -> 4.0
            absMagLat >= 54.0 -> 5.0 // G1
            absMagLat >= 49.0 -> 7.0 // G3 (Northern France / Paris / Méru ~51.3° mag; Ottawa ~55.6° mag -> 5.0)
            absMagLat >= 44.0 -> 8.0 // G4 (Southern France / Northern Italy)
            absMagLat >= 36.0 -> 9.0 // G5 (Extreme historic storms only)
            else -> null
        }
    }

    /**
     * Returns the Kp threshold for faint long-exposure photographic aurora on the poleward horizon.
     */
    fun requiredKpForPhotoHorizonAurora(latitude: Double, longitude: Double = 2.135): Double? {
        val absMagLat = kotlin.math.abs(computeGeomagneticLatitude(latitude, longitude))
        return when {
            absMagLat >= 64.0 -> 2.0
            absMagLat >= 59.0 -> 3.5
            absMagLat >= 54.0 -> 4.5
            absMagLat >= 49.0 -> 6.0 // G2 under dark rural sky facing North
            absMagLat >= 44.0 -> 7.0 // G3 under dark sky
            absMagLat >= 36.0 -> 8.5 // G4/G5
            else -> null
        }
    }

    suspend fun fetchSpaceWeather(forceRefresh: Boolean = false): fr.meteomeru.app.data.model.SpaceWeatherInfo = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val existing = cachedSpaceWeather
        if (!forceRefresh && existing != null && existing.isLiveData && (now - cachedAtMillis) < 15 * 60 * 1000L) {
            return@withContext existing
        }

        fetchMutex.withLock {
            val recheckNow = System.currentTimeMillis()
            val recheck = cachedSpaceWeather
            val minTtlMs = if (forceRefresh) 5_000L else 15 * 60 * 1000L
            if (recheck != null && recheck.isLiveData && (recheckNow - cachedAtMillis) < minTtlMs) {
                return@withLock recheck
            }

            try {
                val (kpTriple, solarWindSpeed) = coroutineScope {
                    val kpDeferred = async {
                        val kpUrls = listOf(
                            "https://services.swpc.noaa.gov/products/noaa-planetary-k-index.json",
                            "https://services.swpc.noaa.gov/json/planetary_k_index_1m.json"
                        )
                        var parsed: Triple<Double, Double, String?>? = null
                        for (url in kpUrls) {
                            parsed = try {
                                val reqBuilder = okhttp3.Request.Builder().url(url)
                                if (forceRefresh) reqBuilder.cacheControl(okhttp3.CacheControl.FORCE_NETWORK)
                                NetworkClient.okHttpClient.newCall(reqBuilder.build()).let { call ->
                                    with(NetworkClient) { call.awaitResponse() }
                                }.use { resp ->
                                    if (resp.isSuccessful) {
                                        parseNoaaKpJson(NetworkClient.readResponseBodyBounded(resp, 1024L * 1024L).orEmpty())
                                    } else null
                                }
                            } catch (ce: kotlinx.coroutines.CancellationException) {
                                throw ce
                            } catch (_: Exception) {
                                null
                            }
                            if (parsed != null) break
                        }
                        parsed
                    }

                    val windDeferred = async {
                        try {
                            val reqBuilder = okhttp3.Request.Builder()
                                .url("https://services.swpc.noaa.gov/products/summary/solar-wind-speed.json")
                            if (forceRefresh) reqBuilder.cacheControl(okhttp3.CacheControl.FORCE_NETWORK)
                            NetworkClient.okHttpClient.newCall(reqBuilder.build()).let { call ->
                                with(NetworkClient) { call.awaitResponse() }
                            }.use { resp ->
                                if (resp.isSuccessful) {
                                    parseNoaaSolarWindJson(NetworkClient.readResponseBodyBounded(resp, 256L * 1024L).orEmpty())
                                } else null
                            }
                        } catch (ce: kotlinx.coroutines.CancellationException) {
                            throw ce
                        } catch (_: Exception) {
                            null
                        }
                    }

                    kpDeferred.await() to windDeferred.await()
                }

                if (kpTriple == null) {
                    return@withLock recheck ?: fr.meteomeru.app.data.model.SpaceWeatherInfo.unavailable()
                }

                val (latestKp, max24hKp, observedUtc) = kpTriple
                val status = formatGeomagStatus(latestKp)
                val result = fr.meteomeru.app.data.model.SpaceWeatherInfo(
                    kpIndex = kotlin.math.round(latestKp * 10.0) / 10.0,
                    kpMax24h = kotlin.math.round(max24hKp * 10.0) / 10.0,
                    solarWindSpeedKms = solarWindSpeed ?: 0,
                    geomagStatus = status,
                    auroraBortle4Alert = latestKp >= 6.0,
                    sourceLabel = AppStrings.tr("NOAA SWPC (Direct)", "NOAA SWPC (Live)"),
                    isLiveData = true,
                    observedTimeUtc = observedUtc?.take(32)
                )
                cachedSpaceWeather = result
                cachedAtMillis = recheckNow
                result
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (_: Exception) {
                recheck ?: fr.meteomeru.app.data.model.SpaceWeatherInfo.unavailable()
            }
        }
    }

    fun clearCache() {
        cachedSpaceWeather = null
        cachedAtMillis = 0L
    }

    fun formatGeomagStatus(kp: Double): String = when {
        kp >= 9.0 -> AppStrings.tr("Tempête extrême (G5)", "Extreme storm (G5)")
        kp >= 8.0 -> AppStrings.tr("Tempête sévère (G4)", "Severe storm (G4)")
        kp >= 7.0 -> AppStrings.tr("Tempête forte (G3)", "Strong storm (G3)")
        kp >= 6.0 -> AppStrings.tr("Tempête modérée (G2)", "Moderate storm (G2)")
        kp >= 5.0 -> AppStrings.tr("Tempête mineure (G1)", "Minor storm (G1)")
        kp >= 4.0 -> AppStrings.tr("Activité géomagnétique (G0)", "Active (G0)")
        kp >= 3.0 -> AppStrings.tr("Instable (G0)", "Unsettled (G0)")
        else -> AppStrings.tr("Calme (G0)", "Quiet (G0)")
    }
}

