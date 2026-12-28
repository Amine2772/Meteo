package fr.meteomeru.app.data.repository

import fr.meteomeru.app.data.api.AirQualityResponseDto
import fr.meteomeru.app.data.api.ForecastResponseDto
import fr.meteomeru.app.data.api.Minutely15WeatherDto
import fr.meteomeru.app.data.api.NetworkClient
import fr.meteomeru.app.data.model.AirQuality
import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.data.model.CurrentConditions
import fr.meteomeru.app.data.model.DailyForecast
import fr.meteomeru.app.data.model.HourlyForecast
import fr.meteomeru.app.data.model.MeruWeatherReport
import fr.meteomeru.app.data.model.MinutelyRainSlot
import fr.meteomeru.app.data.model.WeatherAlert
import fr.meteomeru.app.data.model.WeatherSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import fr.meteomeru.app.util.DateFormatCache
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.round

/**
 * Coalesces concurrent identical in-flight coroutine requests by key (`cityId_sourceId`)
 * so rapid double-taps, simultaneous tab switches, or overlapping callers share one single
 * network request instead of firing parallel duplicate API calls.
 */
class InFlightRequestDeduplicator<K, V> {
    private val mutex = Mutex()
    private val inFlight = HashMap<K, CompletableDeferred<V>>()

    suspend fun execute(
        key: K,
        bypassExisting: Boolean = false,
        block: suspend () -> V
    ): V {
        while (true) {
            val (deferred, isLeader) = mutex.withLock {
                val existing = inFlight[key]
                if (!bypassExisting && existing != null && existing.isActive) {
                    existing to false
                } else {
                    val created = CompletableDeferred<V>()
                    inFlight[key] = created
                    created to true
                }
            }

            if (!isLeader) {
                try {
                    return deferred.await()
                } catch (ce: CancellationException) {
                    if (!currentCoroutineContext().isActive) throw ce
                    continue
                }
            }

            return try {
                val result = block()
                deferred.complete(result)
                result
            } catch (t: Throwable) {
                deferred.completeExceptionally(t)
                throw t
            } finally {
                withContext(NonCancellable) {
                    mutex.withLock {
                        if (inFlight[key] === deferred) {
                            inFlight.remove(key)
                        }
                    }
                }
            }
        }
    }
}

/**
 * Coordinates weather network fetches, caching (in-memory AROME cycle + Room), and deduplication.
 * Report assembly, hourly/daily mapping, and model fusion are delegated to [WeatherReportAssembler].
 */
class WeatherRepository @JvmOverloads constructor(
    weatherApiOverride: fr.meteomeru.app.data.api.OpenMeteoApi? = null,
    airQualityApiOverride: fr.meteomeru.app.data.api.OpenMeteoAirQualityApi? = null,
    private val cacheDao: fr.meteomeru.app.data.local.WeatherCacheDao? = null
) : IWeatherRepository {

    private val inFlightDeduplicator = if (weatherApiOverride == null && airQualityApiOverride == null) {
        sharedInFlightDeduplicator
    } else {
        InFlightRequestDeduplicator<String, MeruWeatherReport>()
    }

    private val weatherApi: fr.meteomeru.app.data.api.OpenMeteoApi by lazy {
        weatherApiOverride ?: NetworkClient.weatherApi
    }
    private val airQualityApi: fr.meteomeru.app.data.api.OpenMeteoAirQualityApi by lazy {
        airQualityApiOverride ?: NetworkClient.airQualityApi
    }
    private val forecastAdapter by lazy {
        NetworkClient.moshi.adapter(ForecastResponseDto::class.java)
    }
    private val aqiAdapter by lazy {
        NetworkClient.moshi.adapter(AirQualityResponseDto::class.java)
    }

    companion object {
        private val sharedInFlightDeduplicator = InFlightRequestDeduplicator<String, MeruWeatherReport>()
        private val lruCacheLock = Any()

        private val lastSuccessfulReportsByCityId = object : LinkedHashMap<String, MeruWeatherReport>(24, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, MeruWeatherReport>?): Boolean =
                size > MAX_MEMORY_CACHE_ENTRIES
        }

        private data class CycleCacheEntry(
            val cachedAtMs: Long,
            val report: MeruWeatherReport,
            val auxiliaryAttempted: Boolean,
            val aqiAndPlateauIncluded: Boolean = true
        )

        private val aromeCycleCache = object : LinkedHashMap<String, CycleCacheEntry>(24, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CycleCacheEntry>?): Boolean =
                size > MAX_MEMORY_CACHE_ENTRIES
        }

        private val cacheKeyGeneration = HashMap<String, Long>()
        private val lastCommittedGeneration = HashMap<String, Long>()
        private val lastGpsCoordsByCacheKey = HashMap<String, Pair<Double, Double>>()

        private const val AROME_CYCLE_DURATION_MS = 3L * 3600_000L
        private const val AROME_CACHE_MAX_TTL_MS = 20L * 60_000L
        private const val MAX_MEMORY_CACHE_ENTRIES = 24
        private const val MAX_GENERATION_MAP_ENTRIES = 64
        internal const val MAX_ROOM_CACHE_ENTRY_BYTES = 1_536 * 1024 // 1.5 MiB SQLite CursorWindow safety guard
        private var globalGenerationCounter = 0L
        private var globalInvalidationFloor = 0L

        private fun pruneGenerationMapsLocked() {
            if (cacheKeyGeneration.size > MAX_GENERATION_MAP_ENTRIES) {
                val activeKeys = aromeCycleCache.keys + lastSuccessfulReportsByCityId.keys
                val staleKeys = cacheKeyGeneration.keys.filter { it !in activeKeys }
                for (k in staleKeys) {
                    if (cacheKeyGeneration.size <= MAX_GENERATION_MAP_ENTRIES) break
                    cacheKeyGeneration.remove(k)
                    lastCommittedGeneration.remove(k)
                }
            }
            if (lastCommittedGeneration.size > MAX_GENERATION_MAP_ENTRIES) {
                val activeKeys = aromeCycleCache.keys + lastSuccessfulReportsByCityId.keys
                val staleKeys = lastCommittedGeneration.keys.filter { it !in activeKeys }
                for (k in staleKeys) {
                    if (lastCommittedGeneration.size <= MAX_GENERATION_MAP_ENTRIES) break
                    lastCommittedGeneration.remove(k)
                }
            }
        }

        private fun isNonRetryableNetworkError(t: Throwable): Boolean =
            t is java.net.UnknownHostException ||
                t is javax.net.ssl.SSLException ||
                t is fr.meteomeru.app.data.api.UntrustedRedirectException ||
                t is fr.meteomeru.app.data.api.ResponseTooLargeException

        private fun captureFetchGeneration(
            cacheKey: String,
            forceRefresh: Boolean,
            isGps: Boolean,
            lat: Double,
            lon: Double
        ): Long = synchronized(lruCacheLock) {
            val current = cacheKeyGeneration[cacheKey] ?: 0L
            val gpsMoved = if (isGps) {
                val prev = lastGpsCoordsByCacheKey[cacheKey]
                val moved = prev != null && (prev.first != lat || prev.second != lon)
                lastGpsCoordsByCacheKey[cacheKey] = lat to lon
                moved
            } else {
                false
            }
            if (current <= globalInvalidationFloor || forceRefresh || gpsMoved) {
                val next = ++globalGenerationCounter
                cacheKeyGeneration[cacheKey] = next
                pruneGenerationMapsLocked()
                next
            } else {
                current
            }
        }

        internal fun isStaleGeneration(cacheKey: String, fetchGeneration: Long): Boolean =
            synchronized(lruCacheLock) {
                val latestFloor = maxOf(
                    lastCommittedGeneration[cacheKey] ?: 0L,
                    cacheKeyGeneration[cacheKey] ?: 0L,
                    globalInvalidationFloor
                )
                fetchGeneration < latestFloor
            }

        internal fun isRoomPayloadWithinLimit(
            forecastJson: String,
            probJson: String?,
            aqiJson: String?,
            vigilanceJson: String?
        ): Boolean {
            val totalBytes = forecastJson.toByteArray(Charsets.UTF_8).size +
                (probJson?.toByteArray(Charsets.UTF_8)?.size ?: 0) +
                (aqiJson?.toByteArray(Charsets.UTF_8)?.size ?: 0) +
                (vigilanceJson?.toByteArray(Charsets.UTF_8)?.size ?: 0)
            return totalBytes <= MAX_ROOM_CACHE_ENTRY_BYTES
        }

        private fun <V> getBounded(map: LinkedHashMap<String, V>, key: String): V? =
            synchronized(lruCacheLock) { map[key] }

        private fun <V> removeBounded(map: LinkedHashMap<String, V>, key: String) {
            synchronized(lruCacheLock) { map.remove(key) }
        }

        private fun <V> putBounded(map: LinkedHashMap<String, V>, key: String, value: V) {
            synchronized(lruCacheLock) { map[key] = value }
        }

        fun invalidateInMemoryCaches() {
            synchronized(lruCacheLock) {
                aromeCycleCache.clear()
                lastSuccessfulReportsByCityId.clear()
                lastGpsCoordsByCacheKey.clear()
                globalInvalidationFloor = ++globalGenerationCounter
                cacheKeyGeneration.clear()
                lastCommittedGeneration.clear()
            }
        }

        fun getAromeRunCycleId(timestampMs: Long): Long = timestampMs / AROME_CYCLE_DURATION_MS

        fun resolveCityTimeZone(location: CityLocation, apiTimezone: String?): TimeZone =
            WeatherReportAssembler.resolveCityTimeZone(location, apiTimezone)

        fun resolveDailyModelName(
            source: WeatherSource,
            dayIndex: Int,
            isMetropolitanFrance: Boolean,
            usedProbFallback: Boolean = false
        ): String =
            WeatherReportAssembler.resolveDailyModelName(source, dayIndex, isMetropolitanFrance, usedProbFallback)

        fun computeMagnusDewPoint(tempC: Double, relativeHumidity: Int): Double =
            WeatherReportAssembler.computeMagnusDewPoint(tempC, relativeHumidity)

        internal fun resolveAstronomicalIsDay(
            sunriseIso: String?,
            sunsetIso: String?,
            liveLocalHhMm: String,
            apiIsDay: Int?,
            cityTz: TimeZone = WeatherReportAssembler.PARIS_TZ
        ): Boolean =
            WeatherReportAssembler.resolveAstronomicalIsDay(sunriseIso, sunsetIso, liveLocalHhMm, apiIsDay, cityTz)

        internal fun isMetropolitanFrance(location: CityLocation): Boolean =
            WeatherReportAssembler.isMetropolitanFrance(location)

        internal fun serializeOfficialAlerts(alerts: List<WeatherAlert>): String {
            val array = org.json.JSONArray()
            for (alert in alerts) {
                val obj = org.json.JSONObject()
                obj.put("id", alert.id)
                obj.put("level", alert.level.name)
                obj.put("phenomenon", alert.phenomenon)
                obj.put("description", alert.description)
                obj.put("timeSpan", alert.timeSpan)
                val recs = org.json.JSONArray()
                for (rec in alert.recommendations) {
                    recs.put(rec)
                }
                obj.put("recommendations", recs)
                if (alert.eventName != null) obj.put("eventName", alert.eventName)
                obj.put("sourceLabel", alert.sourceLabel)
                if (alert.metricBadge != null) obj.put("metricBadge", alert.metricBadge)
                array.put(obj)
            }
            return array.toString()
        }

        internal fun deserializeOfficialAlerts(json: String): List<WeatherAlert>? {
            return try {
                val array = org.json.JSONArray(json)
                val list = ArrayList<WeatherAlert>(array.length())
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val levelName = obj.optString("level", fr.meteomeru.app.data.model.VigilanceLevel.VERT.name)
                    val level = fr.meteomeru.app.data.model.VigilanceLevel.entries.firstOrNull { it.name == levelName }
                        ?: fr.meteomeru.app.data.model.VigilanceLevel.VERT
                    val recsArr = obj.optJSONArray("recommendations")
                    val recs = if (recsArr != null) {
                        List(recsArr.length()) { idx -> recsArr.optString(idx) }.filter { it.isNotBlank() }
                    } else {
                        emptyList()
                    }
                    list.add(
                        WeatherAlert(
                            id = obj.optString("id"),
                            level = level,
                            phenomenon = obj.optString("phenomenon"),
                            description = obj.optString("description"),
                            timeSpan = obj.optString("timeSpan"),
                            recommendations = recs,
                            eventName = if (obj.has("eventName") && !obj.isNull("eventName")) obj.optString("eventName") else null,
                            sourceLabel = obj.optString("sourceLabel", "Météo-France Vigilance"),
                            metricBadge = if (obj.has("metricBadge") && !obj.isNull("metricBadge")) obj.optString("metricBadge") else null
                        )
                    )
                }
                list.takeIf { it.isNotEmpty() }
            } catch (_: Exception) {
                null
            }
        }
    }

    override suspend fun clearCache() {
        invalidateInMemoryCaches()
        fr.meteomeru.app.data.api.CitySearchEngine.clearCache()
        fr.meteomeru.app.data.api.MeteoFranceVigilanceService.clearCache()
        fr.meteomeru.app.data.api.NoaaSpaceWeatherService.clearCache()
        fr.meteomeru.app.data.api.ClimateArchiveService.clearCache()
        fr.meteomeru.app.data.api.RainViewerService.clearMemoryCache()
        fr.meteomeru.app.data.api.LightPollutionAtlasService.clearMemoryCache()
        NetworkClient.clearHttpDiskCache()
        try {
            cacheDao?.clearAll()
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {}
    }

    override suspend fun getMeruWeather(source: WeatherSource): MeruWeatherReport {
        return getWeatherForLocation(CityLocation.MERU, source)
    }

    override suspend fun getWeatherForLocation(
        location: CityLocation,
        source: WeatherSource
    ): MeruWeatherReport = getWeatherForLocation(location, source, forceRefresh = false)

    override suspend fun getWeatherForLocation(
        location: CityLocation,
        source: WeatherSource,
        forceRefresh: Boolean
    ): MeruWeatherReport = getWeatherForLocation(
        location = location,
        source = source,
        forceRefresh = forceRefresh,
        includeAuxiliaryTelemetry = true
    )

    override suspend fun getForecastComparisonReport(
        location: CityLocation,
        source: WeatherSource
    ): MeruWeatherReport = getWeatherForLocation(
        location = location,
        source = source,
        forceRefresh = false,
        includeAuxiliaryTelemetry = false,
        includeAqiAndPlateau = false
    )

    suspend fun getWeatherForLocation(
        location: CityLocation,
        source: WeatherSource,
        forceRefresh: Boolean,
        includeAuxiliaryTelemetry: Boolean,
        includeAqiAndPlateau: Boolean = true
    ): MeruWeatherReport = coroutineScope {
        val coordScale = if (location.isGps) 1000.0 else 10000.0
        val lat = round(location.latitude * coordScale) / coordScale
        val lon = round(location.longitude * coordScale) / coordScale
        val cacheKey = "${location.id}_${source.id}"
        val nowMs = System.currentTimeMillis()

        if (forceRefresh) {
            removeBounded(aromeCycleCache, cacheKey)
        } else {
            getBounded(aromeCycleCache, cacheKey)?.let { entry ->
                val cachedAtMs = entry.cachedAtMs
                val cachedReport = entry.report
                val gpsCoordsMatch = !location.isGps ||
                    (abs(cachedReport.latitude - lat) < 0.02 && abs(cachedReport.longitude - lon) < 0.02)
                if (gpsCoordsMatch &&
                    (!includeAuxiliaryTelemetry || entry.auxiliaryAttempted || cachedReport.climateArchive != null) &&
                    (!includeAqiAndPlateau || entry.aqiAndPlateauIncluded) &&
                    getAromeRunCycleId(nowMs) == getAromeRunCycleId(cachedAtMs) &&
                    (nowMs - cachedAtMs) in 0..AROME_CACHE_MAX_TTL_MS
                ) {
                    val tz = resolveCityTimeZone(location, cachedReport.timezoneId)
                    val tzId = tz.id
                    val cachedIsoHour = DateFormatCache.format("yyyy-MM-dd'T'HH", Date(cachedAtMs), Locale.US, tzId)
                    val liveIsoHour = DateFormatCache.format("yyyy-MM-dd'T'HH", Date(nowMs), Locale.US, tzId)
                    val liveHhMm = DateFormatCache.format("HH:mm", Date(nowMs), Locale.FRANCE, tzId)
                    val today = cachedReport.daily.firstOrNull()
                    val expectedIsDay = resolveAstronomicalIsDay(
                        sunriseIso = today?.sunrise,
                        sunsetIso = today?.sunset,
                        liveLocalHhMm = liveHhMm,
                        apiIsDay = if (cachedReport.current.isDay) 1 else 0,
                        cityTz = tz
                    )
                    if (cachedIsoHour == liveIsoHour && expectedIsDay == cachedReport.current.isDay) {
                        val realignedMinutely = if (cachedReport.minutely15Rain.isNotEmpty()) {
                            val minFmt = DateFormatCache.get("yyyy-MM-dd'T'HH:mm", Locale.US, tzId)
                            val upcoming = cachedReport.minutely15Rain.filter { slot ->
                                val ms = try { minFmt.parse(slot.timeIso)?.time } catch (_: Exception) { null }
                                ms != null && ms >= nowMs - 14L * 60_000L
                            }
                            if (upcoming.size != cachedReport.minutely15Rain.size) {
                                val nowLbl = fr.meteomeru.app.util.AppStrings.tr("Maint.", "Now")
                                val labels = arrayOf(nowLbl, "+15m", "+30m", "+45m", "+1h", "+1h15", "+1h30", "+1h45")
                                upcoming.take(8).mapIndexed { idx, slot ->
                                    slot.copy(label = labels[idx], minutesFromNow = idx * 15)
                                }
                            } else {
                                cachedReport.minutely15Rain
                            }
                        } else {
                            cachedReport.minutely15Rain
                        }
                        val baseCached = if (realignedMinutely !== cachedReport.minutely15Rain) {
                            cachedReport.copy(minutely15Rain = realignedMinutely)
                        } else {
                            cachedReport
                        }
                        if (includeAuxiliaryTelemetry && !baseCached.spaceWeather.isLiveData) {
                            val liveSpace = try {
                                fr.meteomeru.app.data.api.NoaaSpaceWeatherService.fetchSpaceWeather()
                            } catch (ce: CancellationException) {
                                throw ce
                            } catch (_: Exception) {
                                null
                            }
                            if (liveSpace != null && liveSpace.isLiveData) {
                                val patched = baseCached.copy(spaceWeather = liveSpace)
                                putBounded(aromeCycleCache, cacheKey, entry.copy(report = patched))
                                return@coroutineScope patched
                            }
                        }
                        return@coroutineScope baseCached
                    } else {
                        removeBounded(aromeCycleCache, cacheKey)
                    }
                }
            }
        }

        val isFrenchCity = isMetropolitanFrance(location)
        val targetTimezone = if (isFrenchCity) "Europe/Paris" else "auto"
        val isMeruOrEschesValley = location.isDefault ||
            location.postalCode == "60110" ||
            (lat in 49.18..49.30 && lon in 2.04..2.22)

        val fetchGeneration = captureFetchGeneration(
            cacheKey = cacheKey,
            forceRefresh = forceRefresh,
            isGps = location.isGps,
            lat = lat,
            lon = lon
        )

        val dedupKey = buildString {
            append(cacheKey)
            if (location.isGps) append("_${lat}_${lon}")
            if (includeAuxiliaryTelemetry) append("_aux")
            if (!includeAqiAndPlateau) append("_cmp")
        }
        return@coroutineScope inFlightDeduplicator.execute(
            key = dedupKey,
            bypassExisting = forceRefresh
        ) {
            fetchWeatherNetworkOrCache(
                location = location,
                source = source,
                lat = lat,
                lon = lon,
                cacheKey = cacheKey,
                isFrenchCity = isFrenchCity,
                targetTimezone = targetTimezone,
                isMeruOrEschesValley = isMeruOrEschesValley,
                forceRefresh = forceRefresh,
                includeAuxiliaryTelemetry = includeAuxiliaryTelemetry,
                includeAqiAndPlateau = includeAqiAndPlateau,
                fetchGeneration = fetchGeneration
            )
        }
    }

    private suspend fun fetchWeatherNetworkOrCache(
        location: CityLocation,
        source: WeatherSource,
        lat: Double,
        lon: Double,
        cacheKey: String,
        isFrenchCity: Boolean,
        targetTimezone: String,
        isMeruOrEschesValley: Boolean,
        forceRefresh: Boolean = false,
        includeAuxiliaryTelemetry: Boolean = true,
        includeAqiAndPlateau: Boolean = true,
        fetchGeneration: Long = 0L
    ): MeruWeatherReport {
        val expectedSource = if (source == WeatherSource.AROME_HD && !isFrenchCity) {
            WeatherSource.BEST_MATCH
        } else {
            source
        }
        val cacheControlHeader = if (forceRefresh) "no-cache" else null
        NetworkClient.warmUp()
        val effectiveWeatherApi = if (location.isGps && weatherApi === NetworkClient.weatherApi) {
            NetworkClient.noStoreWeatherApi
        } else {
            weatherApi
        }
        val effectiveAirQualityApi = if (location.isGps && airQualityApi === NetworkClient.airQualityApi) {
            NetworkClient.noStoreAirQualityApi
        } else {
            airQualityApi
        }

        return try {
            coroutineScope {
            val aqiDeferred = async {
                if (!includeAqiAndPlateau) return@async null
                kotlinx.coroutines.withTimeoutOrNull(4500L) {
                    try {
                        effectiveAirQualityApi.getAirQuality(
                            latitude = lat,
                            longitude = lon,
                            timezone = targetTimezone,
                            cacheControl = cacheControlHeader
                        )
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (_: Exception) {
                        null
                    }
                }
            }

            val probResultDeferred = async {
                if (source == WeatherSource.AROME_HD && isFrenchCity) {
                    try {
                        Result.success(
                            effectiveWeatherApi.getForecast(
                                latitude = lat,
                                longitude = lon,
                                timezone = targetTimezone,
                                cacheControl = cacheControlHeader
                            )
                        )
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (e: Exception) {
                        Result.failure<ForecastResponseDto>(e)
                    }
                } else {
                    null
                }
            }

            val forecastDeferred = async {
                when (source) {
                    WeatherSource.AROME_HD -> {
                        if (isFrenchCity) {
                            try {
                                effectiveWeatherApi.getMeteoFranceForecast(
                                    latitude = lat,
                                    longitude = lon,
                                    timezone = targetTimezone,
                                    cacheControl = cacheControlHeader
                                ) to WeatherSource.AROME_HD
                            } catch (ce: CancellationException) {
                                throw ce
                            } catch (e: Exception) {
                                if (isNonRetryableNetworkError(e)) throw e
                                val probResult = probResultDeferred.await()
                                val reusedProb = probResult?.getOrNull()
                                if (reusedProb != null) {
                                    reusedProb to WeatherSource.BEST_MATCH
                                } else {
                                    throw (probResult?.exceptionOrNull() ?: e)
                                }
                            }
                        } else {
                            effectiveWeatherApi.getForecast(
                                latitude = lat,
                                longitude = lon,
                                timezone = targetTimezone,
                                cacheControl = cacheControlHeader
                            ) to WeatherSource.BEST_MATCH
                        }
                    }
                    WeatherSource.BEST_MATCH -> {
                        effectiveWeatherApi.getForecast(
                            latitude = lat,
                            longitude = lon,
                            timezone = targetTimezone,
                            cacheControl = cacheControlHeader
                        ) to WeatherSource.BEST_MATCH
                    }
                    WeatherSource.ECMWF -> {
                        try {
                            effectiveWeatherApi.getForecast(
                                latitude = lat,
                                longitude = lon,
                                timezone = targetTimezone,
                                models = "ecmwf_ifs025",
                                minutely15 = null,
                                forecastMinutely15 = null,
                                cacheControl = cacheControlHeader
                            ) to WeatherSource.ECMWF
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (e: Exception) {
                            if (isNonRetryableNetworkError(e)) throw e
                            effectiveWeatherApi.getForecast(
                                latitude = lat,
                                longitude = lon,
                                timezone = targetTimezone,
                                cacheControl = cacheControlHeader
                            ) to WeatherSource.BEST_MATCH
                        }
                    }
                }
            }

            val plateauDeferred = async {
                if (includeAqiAndPlateau && isMeruOrEschesValley) {
                    kotlinx.coroutines.withTimeoutOrNull(4000L) {
                        try {
                            val plateauLat = round((lat + 0.027) * 10000.0) / 10000.0
                            val plateauModel = when (source) {
                                WeatherSource.AROME_HD -> "meteofrance_seamless"
                                WeatherSource.ECMWF -> "ecmwf_ifs025"
                                WeatherSource.BEST_MATCH -> null
                            }
                            effectiveWeatherApi.getPlateauProbe(
                                latitude = plateauLat,
                                longitude = lon,
                                elevation = null,
                                models = plateauModel,
                                timezone = targetTimezone,
                                cacheControl = cacheControlHeader
                            )
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (_: Exception) {
                            null
                        }
                    }
                } else {
                    null
                }
            }

            val mfVigilanceDeferred = async {
                if (fr.meteomeru.app.data.api.MeteoFranceVigilanceService.isOfficialMfVigilanceCovered(location)) {
                    kotlinx.coroutines.withTimeoutOrNull(4500L) {
                        try {
                            fr.meteomeru.app.data.api.MeteoFranceVigilanceService.fetchRemoteDepartmentAlerts(
                                location = location,
                                forceRefresh = forceRefresh,
                                noStore = location.isGps
                            )
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (_: Exception) {
                            emptyList()
                        }
                    } ?: emptyList()
                } else {
                    emptyList()
                }
            }

            val spaceWeatherDeferred = async {
                if (!includeAuxiliaryTelemetry) {
                    fr.meteomeru.app.data.api.NoaaSpaceWeatherService.getLastKnownSpaceWeather()
                        ?: fr.meteomeru.app.data.model.SpaceWeatherInfo.unavailable()
                } else {
                    kotlinx.coroutines.withTimeoutOrNull(4500L) {
                        try {
                            fr.meteomeru.app.data.api.NoaaSpaceWeatherService.fetchSpaceWeather(forceRefresh = forceRefresh)
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (_: Exception) {
                            fr.meteomeru.app.data.model.SpaceWeatherInfo.unavailable()
                        }
                    } ?: (fr.meteomeru.app.data.api.NoaaSpaceWeatherService.getLastKnownSpaceWeather()
                        ?: fr.meteomeru.app.data.model.SpaceWeatherInfo.unavailable())
                }
            }

            val estimatedCityTz = resolveCityTimeZone(location, if (isFrenchCity) "Europe/Paris" else null)
            val archivePrefetchDeferred = async {
                if (!includeAuxiliaryTelemetry) {
                    null
                } else {
                    kotlinx.coroutines.withTimeoutOrNull(4500L) {
                        try {
                            fr.meteomeru.app.data.api.ClimateArchiveService.prefetchHistoricalMonthArchive(location, estimatedCityTz)
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (_: Exception) {
                            null
                        }
                    }
                }
            }
            val era5NormalPrefetchDeferred = async {
                if (!includeAuxiliaryTelemetry) {
                    null
                } else {
                    kotlinx.coroutines.withTimeoutOrNull(4500L) {
                        try {
                            fr.meteomeru.app.data.api.ClimateArchiveService.prefetchCoordinateEra5Normal(location, estimatedCityTz)
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (_: Exception) {
                            null
                        }
                    }
                }
            }

            val (forecastDto, effectiveSource) = forecastDeferred.await()
            val probDto = probResultDeferred.await()?.getOrNull()
            val plateauDto = plateauDeferred.await()
            val aqiDto = aqiDeferred.await()
            val remoteMfAlerts = mfVigilanceDeferred.await()
            val spaceWeather = spaceWeatherDeferred.await()
            val prefetchedArchive = archivePrefetchDeferred.await()
            val prefetchedEra5Normal = era5NormalPrefetchDeferred.await()

            val exactCityTz = resolveCityTimeZone(location, forecastDto.timezone ?: probDto?.timezone)
            val climateArchive = if (!includeAuxiliaryTelemetry) {
                null
            } else {
                kotlinx.coroutines.withTimeoutOrNull(2500L) {
                    try {
                        fr.meteomeru.app.data.api.ClimateArchiveService.fetchClimateArchiveSummary(
                            location = location,
                            forecastDto = forecastDto,
                            probDto = probDto,
                            cityTimeZone = exactCityTz,
                            prefetchedArchive = prefetchedArchive,
                            prefetchedEra5Normal = prefetchedEra5Normal,
                            usePrefetchedEra5Normal = exactCityTz.id == estimatedCityTz.id
                        )
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (_: Exception) {
                        null
                    }
                }
            }

            val now = System.currentTimeMillis()
            val report = withContext(kotlinx.coroutines.Dispatchers.Default) {
                WeatherReportAssembler.buildReportFromDtos(
                    location = location,
                    source = effectiveSource,
                    lat = lat,
                    lon = lon,
                    forecastDto = forecastDto,
                    probDto = probDto,
                    plateauDto = plateauDto,
                    aqiDto = aqiDto,
                    isFromCache = false,
                    cacheTimestamp = now,
                    remoteOfficialAlerts = remoteMfAlerts,
                    spaceWeather = spaceWeather,
                    climateArchive = climateArchive
                )
            }

            val canCommit = synchronized(lruCacheLock) {
                val latestFloor = maxOf(
                    lastCommittedGeneration[cacheKey] ?: 0L,
                    cacheKeyGeneration[cacheKey] ?: 0L,
                    globalInvalidationFloor
                )
                if (fetchGeneration < latestFloor) {
                    false
                } else {
                    val existingCycle = aromeCycleCache[cacheKey]
                    val gpsCoordsMatch = existingCycle != null && (
                        !location.isGps ||
                            (abs(existingCycle.report.latitude - lat) < 0.02 &&
                                abs(existingCycle.report.longitude - lon) < 0.02)
                        )
                    val reportToCacheInCycle = if (!includeAuxiliaryTelemetry && existingCycle != null &&
                        gpsCoordsMatch &&
                        existingCycle.report.climateArchive != null &&
                        getAromeRunCycleId(now) == getAromeRunCycleId(existingCycle.cachedAtMs)
                    ) {
                        report.copy(climateArchive = existingCycle.report.climateArchive)
                    } else {
                        report
                    }
                    if (effectiveSource == expectedSource &&
                        (includeAqiAndPlateau || existingCycle == null || !existingCycle.aqiAndPlateauIncluded || !gpsCoordsMatch)
                    ) {
                        aromeCycleCache[cacheKey] = CycleCacheEntry(
                            cachedAtMs = now,
                            report = reportToCacheInCycle,
                            auxiliaryAttempted = includeAuxiliaryTelemetry ||
                                (existingCycle?.auxiliaryAttempted == true &&
                                    gpsCoordsMatch &&
                                    getAromeRunCycleId(now) == getAromeRunCycleId(existingCycle.cachedAtMs)),
                            aqiAndPlateauIncluded = includeAqiAndPlateau ||
                                (existingCycle?.aqiAndPlateauIncluded == true &&
                                    gpsCoordsMatch &&
                                    getAromeRunCycleId(now) == getAromeRunCycleId(existingCycle.cachedAtMs))
                        )
                    }
                    if (includeAqiAndPlateau) {
                        lastSuccessfulReportsByCityId[cacheKey] = report
                    }
                    val prevCommitted = lastCommittedGeneration[cacheKey] ?: 0L
                    if (fetchGeneration > prevCommitted) {
                        lastCommittedGeneration[cacheKey] = fetchGeneration
                    }
                    true
                }
            }

            fr.meteomeru.app.util.NetworkConnectivityHelper.markOnline()

            if (canCommit && !location.isGps && includeAqiAndPlateau && effectiveSource == expectedSource) {
                cacheDao?.let { dao ->
                    withContext(kotlinx.coroutines.Dispatchers.IO) {
                        if (isStaleGeneration(cacheKey, fetchGeneration)) return@withContext
                        try {
                            val fJson = forecastAdapter.toJson(forecastDto)
                            val pJson = probDto?.let { forecastAdapter.toJson(it) }
                            val aJson = aqiDto?.let { aqiAdapter.toJson(it) }
                            val officialAlerts = report.alerts.filter {
                                it.sourceLabel.contains("Météo-France", ignoreCase = true)
                            }
                            val vigJson = if (officialAlerts.isNotEmpty()) {
                                serializeOfficialAlerts(officialAlerts)
                            } else {
                                null
                            }
                            val vigTs = if (vigJson != null) now else 0L
                            if (isStaleGeneration(cacheKey, fetchGeneration)) return@withContext
                            if (!isRoomPayloadWithinLimit(fJson, pJson, aJson, vigJson)) return@withContext
                            dao.insertOrUpdate(
                                fr.meteomeru.app.data.local.WeatherCacheEntity(
                                    cacheKey = "${location.id}_${source.id}",
                                    cityId = location.id,
                                    sourceId = effectiveSource.id,
                                    cityName = location.name,
                                    forecastJson = fJson,
                                    probJson = pJson,
                                    aqiJson = aJson,
                                    fetchedAtTimestamp = now,
                                    officialVigilanceJson = vigJson,
                                    officialVigilanceTimestampMs = vigTs
                                )
                            )
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (_: Exception) {}
                    }
                }
            }

            report
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (networkEx: Exception) {
            val cachedReport = getCachedReportForLocation(location, source)
            if (cachedReport != null) {
                return if (cachedReport.isFromCache) cachedReport else cachedReport.copy(isFromCache = true)
            }
            throw networkEx
        }
    }

    override fun invalidateInMemoryReportCaches() {
        Companion.invalidateInMemoryCaches()
    }

    override suspend fun getCachedReportForLocation(
        location: CityLocation,
        source: WeatherSource
    ): MeruWeatherReport? = withContext(kotlinx.coroutines.Dispatchers.IO) {
        val lat = round(location.latitude * 10000.0) / 10000.0
        val lon = round(location.longitude * 10000.0) / 10000.0
        val key = "${location.id}_${source.id}"
        val entity = if (location.isGps) {
            null
        } else {
            try {
                cacheDao?.getCacheByKey(key) ?: cacheDao?.getLatestForCity(location.id)
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                null
            }
        }

        val nowMs = System.currentTimeMillis()
        val maxCacheAgeMs = 48L * 3600_000L
        if (entity != null && entity.cityId == location.id && (nowMs - entity.fetchedAtTimestamp) in 0L..maxCacheAgeMs) {
            try {
                val forecastDto = forecastAdapter.fromJson(entity.forecastJson)
                val rawCachedSource = WeatherSource.entries.firstOrNull { it.id == entity.sourceId } ?: source
                val actualCachedSource = if (rawCachedSource == WeatherSource.AROME_HD && !isMetropolitanFrance(location)) {
                    WeatherSource.BEST_MATCH
                } else {
                    rawCachedSource
                }
                if (forecastDto != null) {
                    val probDto = entity.probJson?.let { forecastAdapter.fromJson(it) }
                    val aqiDto = entity.aqiJson?.let { aqiAdapter.fromJson(it) }
                    val knownSpaceWeather = fr.meteomeru.app.data.api.NoaaSpaceWeatherService.getLastKnownSpaceWeather()
                        ?: fr.meteomeru.app.data.model.SpaceWeatherInfo.unavailable()
                    val restoredOfficialAlerts = if (
                        !entity.officialVigilanceJson.isNullOrBlank() &&
                        entity.officialVigilanceTimestampMs > 0L &&
                        (nowMs - entity.officialVigilanceTimestampMs) in 0L..fr.meteomeru.app.data.api.MeteoFranceVigilanceService.OFFLINE_CACHE_MAX_AGE_MS
                    ) {
                        deserializeOfficialAlerts(entity.officialVigilanceJson)
                    } else {
                        null
                    }
                    return@withContext WeatherReportAssembler.buildReportFromDtos(
                        location = location,
                        source = actualCachedSource,
                        lat = lat,
                        lon = lon,
                        forecastDto = forecastDto,
                        probDto = probDto,
                        aqiDto = aqiDto,
                        isFromCache = true,
                        cacheTimestamp = entity.fetchedAtTimestamp,
                        remoteOfficialAlerts = restoredOfficialAlerts,
                        spaceWeather = knownSpaceWeather
                    )
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {}
        }
        val exactMemoryCached = getBounded(lastSuccessfulReportsByCityId, key)
        if (exactMemoryCached != null &&
            (nowMs - (exactMemoryCached.cacheTimestamp ?: 0L)) in 0L..maxCacheAgeMs &&
            (!location.isGps || (abs(exactMemoryCached.latitude - lat) < 0.02 && abs(exactMemoryCached.longitude - lon) < 0.02))
        ) {
            return@withContext exactMemoryCached.copy(isFromCache = true)
        }
        val sameCityOtherSource = WeatherSource.entries
            .mapNotNull { candidate -> getBounded(lastSuccessfulReportsByCityId, "${location.id}_${candidate.id}") }
            .filter { report ->
                (nowMs - (report.cacheTimestamp ?: 0L)) in 0L..maxCacheAgeMs &&
                    (!location.isGps || (abs(report.latitude - lat) < 0.02 && abs(report.longitude - lon) < 0.02))
            }
            .maxByOrNull { it.cacheTimestamp ?: 0L }
        if (sameCityOtherSource != null) {
            return@withContext sameCityOtherSource.copy(isFromCache = true)
        }
        null
    }

    internal fun parseMinutely15Rain(
        dto: Minutely15WeatherDto?,
        cityTz: TimeZone,
        nowMs: Long = System.currentTimeMillis()
    ): List<MinutelyRainSlot> =
        WeatherReportAssembler.parseMinutely15Rain(dto, cityTz, nowMs)

    internal fun evaluateAlerts(
        current: CurrentConditions,
        hourly: List<HourlyForecast>,
        aqi: AirQuality,
        location: CityLocation = CityLocation.MERU,
        daily: List<DailyForecast> = emptyList(),
        remoteOfficialAlerts: List<WeatherAlert>? = null
    ): List<WeatherAlert> =
        WeatherReportAssembler.evaluateAlerts(current, hourly, aqi, location, daily, remoteOfficialAlerts)

    internal fun harmonizeWeatherCodeWithRain(
        rawCode: Int,
        precipMm: Double,
        probPercent: Int,
        hasProbData: Boolean = true,
        temperatureC: Double? = null
    ): Int =
        WeatherReportAssembler.harmonizeWeatherCodeWithRain(rawCode, precipMm, probPercent, hasProbData, temperatureC)
}
