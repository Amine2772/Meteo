package fr.meteomeru.app.data.api

import fr.meteomeru.app.data.model.AirQuality
import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.data.model.CurrentConditions
import fr.meteomeru.app.data.model.DailyForecast
import fr.meteomeru.app.data.model.HourlyForecast
import fr.meteomeru.app.data.model.VigilanceLevel
import fr.meteomeru.app.data.model.WeatherAlert
import fr.meteomeru.app.data.repository.InFlightRequestDeduplicator
import fr.meteomeru.app.util.AppStrings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Official Météo-France Vigilance & Local Weather Threshold Service.
 *
 * Combines:
 * 1. Official Météo-France Departmental Vigilance OpenData API (`weatherref-france-vigilance-meteo-departement`)
 * 2. Official EUMETNET / MeteoAlarm CAP Atom Feed for France (`feeds.meteoalarm.org/feeds/meteoalarm-legacy-atom-france`)
 *    issued by Météo-France (`vigilance@meteo.fr`)
 * 3. Transparent local forecast threshold analysis (clearly labeled as model-based, never masquerading as official vigilance)
 *
 * Parsing, XML handling, and text/department normalization are delegated to [VigilanceCapParser].
 */
object MeteoFranceVigilanceService {

    private const val METEOALARM_FRANCE_FEED_URL = "https://feeds.meteoalarm.org/feeds/meteoalarm-legacy-atom-france"
    private const val MAX_VIGILANCE_BODY_BYTES = 2 * 1024 * 1024L // 2 MB cap against oversized payloads
    private val THUNDERSTORM_CODES = setOf(95, 96, 99)
    private val HAIL_OR_SEVERE_STORM_CODES = setOf(96, 99)
    private val SNOW_OR_FREEZING_CODES = setOf(56, 57, 66, 67, 71, 73, 75, 77, 85, 86)
    private val HEAVY_SNOW_CODES = setOf(67, 75, 86)

    private sealed class VigilanceFetchResult {
        data class Success(val alerts: List<WeatherAlert>) : VigilanceFetchResult()
        data object Failure : VigilanceFetchResult()
    }

    private data class CachedVigilanceResult(
        val timestamp: Long,
        val alerts: List<WeatherAlert>
    )

    private val departmentCache = ConcurrentHashMap<String, CachedVigilanceResult>()
    private val departmentFetchDeduplicator = InFlightRequestDeduplicator<String, VigilanceFetchResult>()
    private val meteoAlarmMutex = Mutex()
    @Volatile
    private var cachedMeteoAlarmXml: Pair<Long, String>? = null
    private const val CACHE_VALIDITY_MS = 10 * 60 * 1000L // 10 minutes cache
    internal const val OFFLINE_CACHE_MAX_AGE_MS = 30 * 60 * 1000L // 30 minutes max for offline vigilance fallback

    fun clearCache() {
        departmentCache.clear()
        cachedMeteoAlarmXml = null
    }

    /** Releases the cached MeteoAlarm XML feed buffer safely under memory pressure. */
    fun trimMemory() {
        cachedMeteoAlarmXml = null
    }

    internal fun polishAlertSentence(raw: String): String =
        VigilanceCapParser.polishAlertSentence(raw)

    internal fun formatDePlace(place: String): String =
        VigilanceCapParser.formatDePlace(place)

    fun resolveDepartmentCode(location: CityLocation): String? =
        VigilanceCapParser.resolveDepartmentCode(location)

    fun formatOfficialDepartmentLabel(location: CityLocation): String =
        VigilanceCapParser.formatOfficialDepartmentLabel(location)

    fun isOfficialMfDeptCode(deptCode: String?): Boolean {
        if (deptCode.isNullOrBlank()) return false
        val upper = deptCode.trim().uppercase(Locale.ROOT)
        if (upper == "2A" || upper == "2B") return true
        val num = upper.toIntOrNull() ?: return false
        return num in 1..95 && num != 20
    }

    fun isOfficialMfVigilanceCovered(location: CityLocation): Boolean =
        isOfficialMfDeptCode(resolveDepartmentCode(location))

    fun computeOfficialVigilanceLevel(alerts: List<WeatherAlert>): VigilanceLevel {
        val officialOnly = alerts.filter { it.sourceLabel.contains("Météo-France", ignoreCase = true) }
        return when {
            officialOnly.any { it.level == VigilanceLevel.ROUGE } -> VigilanceLevel.ROUGE
            officialOnly.any { it.level == VigilanceLevel.ORANGE } -> VigilanceLevel.ORANGE
            officialOnly.any { it.level == VigilanceLevel.JAUNE } -> VigilanceLevel.JAUNE
            else -> VigilanceLevel.VERT
        }
    }

    internal fun parseMeteoFranceOpenDataJson(
        jsonStr: String,
        deptCode: String,
        deptName: String,
        cityName: String,
        liveStormName: String?,
        nowMillis: Long? = System.currentTimeMillis()
    ): List<WeatherAlert> =
        VigilanceCapParser.parseMeteoFranceOpenDataJson(jsonStr, deptCode, deptName, cityName, liveStormName, nowMillis)

    internal fun parseMeteoAlarmFranceAtomXml(
        xml: String,
        deptCode: String,
        deptName: String,
        cityName: String,
        liveStormName: String? = null,
        nowMillis: Long = System.currentTimeMillis()
    ): List<WeatherAlert> =
        VigilanceCapParser.parseMeteoAlarmFranceAtomXml(xml, deptCode, deptName, cityName, liveStormName, nowMillis)

    internal fun extractNamedStormOrTornado(rawText: String): String? =
        VigilanceCapParser.extractNamedStormOrTornado(rawText)

    internal fun getOfficialRecommendationsForPhenomenon(
        phenomenon: String,
        level: VigilanceLevel,
        cityName: String
    ): List<String> =
        VigilanceCapParser.getOfficialRecommendationsForPhenomenon(phenomenon, level, cityName)

    /**
     * Fetches live official Météo-France departmental vigilance bulletins in the background
     * and caches them per department code. Never throws on network errors.
     */
    suspend fun fetchRemoteDepartmentAlerts(
        location: CityLocation,
        forceRefresh: Boolean = false,
        noStore: Boolean = false
    ): List<WeatherAlert> = withContext(Dispatchers.IO) {
        val deptCode = resolveDepartmentCode(location) ?: return@withContext emptyList()
        if (!isOfficialMfDeptCode(deptCode)) return@withContext emptyList()
        val deptName = VigilanceCapParser.CODE_TO_FRENCH_DEPT_NAME[deptCode] ?: location.department.substringBefore("(").trim()
        val now = System.currentTimeMillis()
        val cacheKey = "${deptCode}_${if (AppStrings.isEn) "en" else "fr"}"
        val cached = departmentCache[cacheKey]
        if (!forceRefresh && cached != null && (now - cached.timestamp) < CACHE_VALIDITY_MS) {
            return@withContext cached.alerts
        }
        try {
            val deptCityLabel = deptName.ifBlank { location.name }
            val result = departmentFetchDeduplicator.execute(
                key = cacheKey,
                bypassExisting = forceRefresh
            ) {
                fetchLiveMeteoFranceVigilance(deptCode, deptName, deptCityLabel, forceRefresh = forceRefresh, noStore = noStore)
            }
            when (result) {
                is VigilanceFetchResult.Success -> {
                    departmentCache[cacheKey] = CachedVigilanceResult(now, result.alerts)
                    result.alerts
                }
                is VigilanceFetchResult.Failure -> {
                    cached?.takeIf { (now - it.timestamp) < OFFLINE_CACHE_MAX_AGE_MS }?.alerts ?: emptyList()
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            cached?.takeIf { (now - it.timestamp) < OFFLINE_CACHE_MAX_AGE_MS }?.alerts ?: emptyList()
        }
    }

    /**
     * Synchronously merges any fetched/cached official Météo-France bulletins with
     * real-time AROME HD 1.3 km 24h physical thresholds and official storm/tornado naming.
     */
    fun evaluateOfficialAndPhysicalAlertsSync(
        location: CityLocation,
        current: CurrentConditions,
        hourly: List<HourlyForecast>,
        daily: List<DailyForecast> = emptyList(),
        aqi: AirQuality,
        remoteOfficialAlerts: List<WeatherAlert>? = null,
        units: fr.meteomeru.app.util.WeatherUnits = fr.meteomeru.app.util.WeatherPreferencesManager.unitsFlow.value
    ): List<WeatherAlert> {
        val deptCode = resolveDepartmentCode(location)
        val deptName = deptCode?.let { VigilanceCapParser.CODE_TO_FRENCH_DEPT_NAME[it] } ?: location.department.substringBefore("(").trim()
        val now = System.currentTimeMillis()
        val hasOfficialCoverage = isOfficialMfDeptCode(deptCode)
        val cacheKey = deptCode?.let { "${it}_${if (AppStrings.isEn) "en" else "fr"}" }
        val cachedEntry = if (hasOfficialCoverage && cacheKey != null) departmentCache[cacheKey] else null
        val freshCachedAlerts = cachedEntry?.takeIf { (now - it.timestamp) < OFFLINE_CACHE_MAX_AGE_MS }?.alerts
        val effectiveRemote = if (hasOfficialCoverage) (remoteOfficialAlerts ?: freshCachedAlerts ?: emptyList()) else emptyList()

        val physicalAlerts = evaluateAromePhysicalVigilance(
            location = location,
            deptCode = deptCode,
            deptName = deptName,
            current = current,
            hourly = hourly,
            daily = daily,
            aqi = aqi,
            remoteAlerts = effectiveRemote,
            units = units
        )

        return mergeOfficialAndPhysicalAlerts(effectiveRemote, physicalAlerts)
    }

    private suspend fun fetchLiveMeteoFranceVigilance(
        deptCode: String,
        deptName: String,
        cityName: String,
        forceRefresh: Boolean = false,
        noStore: Boolean = false
    ): VigilanceFetchResult {
        val (openDataResult, meteoAlarmResult) = coroutineScope {
            val openDataDeferred = async {
                fetchFromMeteoFranceOpenData(deptCode, deptName, cityName, liveStormName = null, forceRefresh = forceRefresh, noStore = noStore)
            }
            val meteoAlarmDeferred = async {
                fetchFromMeteoAlarmFranceCapFeed(deptCode, deptName, cityName, liveStormName = null, forceRefresh = forceRefresh, noStore = noStore)
            }
            openDataDeferred.await() to meteoAlarmDeferred.await()
        }

        val anySucceeded = openDataResult is VigilanceFetchResult.Success ||
            meteoAlarmResult is VigilanceFetchResult.Success
        if (!anySucceeded) return VigilanceFetchResult.Failure

        val openDataAlerts = (openDataResult as? VigilanceFetchResult.Success)?.alerts.orEmpty()
        val meteoAlarmAlerts = (meteoAlarmResult as? VigilanceFetchResult.Success)?.alerts.orEmpty()

        val primaryOfficial = openDataAlerts
        if (primaryOfficial.isEmpty()) return VigilanceFetchResult.Success(meteoAlarmAlerts)
        if (meteoAlarmAlerts.isEmpty()) return VigilanceFetchResult.Success(primaryOfficial)

        val namedEventFromCap = meteoAlarmAlerts.firstNotNullOfOrNull { it.eventName }
        val matchedCapIds = HashSet<String>()
        val enriched = primaryOfficial.map { alert ->
            val matchingCap = meteoAlarmAlerts
                .filter { VigilanceCapParser.isSamePhenomenonFamily(it.phenomenon, alert.phenomenon) }
                .maxByOrNull { it.level.ordinal }
            if (matchingCap != null) {
                matchedCapIds.add(matchingCap.id)
            }
            val highestLevel = if (matchingCap != null && matchingCap.level.ordinal > alert.level.ordinal) {
                matchingCap.level
            } else {
                alert.level
            }
            val isWindRainOrStorm = VigilanceCapParser.isWindRainOrStormPhenomenon(alert.phenomenon) ||
                alert.phenomenon.contains("Submersion", ignoreCase = true) ||
                alert.phenomenon.contains("Coastal", ignoreCase = true) ||
                alert.phenomenon.contains("Wave", ignoreCase = true)
            alert.copy(
                level = highestLevel,
                eventName = alert.eventName ?: matchingCap?.eventName ?: (if (isWindRainOrStorm) namedEventFromCap else null),
                description = matchingCap?.description?.takeIf { it.length > alert.description.length } ?: alert.description
            )
        }
        val unmatchedCap = meteoAlarmAlerts.filter { cap ->
            cap.id !in matchedCapIds && primaryOfficial.none { VigilanceCapParser.isSamePhenomenonFamily(cap.phenomenon, it.phenomenon) }
        }
        return VigilanceFetchResult.Success(enriched + unmatchedCap)
    }

    private suspend fun fetchFromMeteoFranceOpenData(
        deptCode: String,
        deptName: String,
        cityName: String,
        liveStormName: String?,
        forceRefresh: Boolean = false,
        noStore: Boolean = false
    ): VigilanceFetchResult {
        val url = "https://public.opendatasoft.com/api/explore/v2.1/catalog/datasets/weatherref-france-vigilance-meteo-departement/records"
            .toHttpUrl()
            .newBuilder()
            .addQueryParameter("where", "domain_id='$deptCode' OR domain_id='${deptCode}10'")
            .addQueryParameter("limit", "50")
            .build()
        return try {
            val reqBuilder = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .header("User-Agent", "MeteoMeru/${fr.meteomeru.app.data.model.AppVersionInfo.currentVersionName} (Android)")
            if (noStore) {
                reqBuilder.cacheControl(okhttp3.CacheControl.Builder().noStore().noCache().build())
            } else if (forceRefresh) {
                reqBuilder.cacheControl(okhttp3.CacheControl.FORCE_NETWORK)
            }
            val request = reqBuilder.build()

            val client = if (noStore) NetworkClient.noStoreOkHttpClient else NetworkClient.okHttpClient
            val call = client.newCall(request)
            with(NetworkClient) { call.awaitResponse() }.use { response ->
                if (!response.isSuccessful) return VigilanceFetchResult.Failure
                val body = NetworkClient.readResponseBodyBounded(response, MAX_VIGILANCE_BODY_BYTES) ?: return VigilanceFetchResult.Failure
                if (body.isBlank()) return VigilanceFetchResult.Failure
                parseMeteoFranceOpenDataResult(body, deptCode, deptName, cityName, liveStormName)
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            VigilanceFetchResult.Failure
        }
    }

    private fun parseMeteoFranceOpenDataResult(
        jsonStr: String,
        deptCode: String,
        deptName: String,
        cityName: String,
        liveStormName: String?,
        nowMillis: Long = System.currentTimeMillis()
    ): VigilanceFetchResult {
        return try {
            val root = JSONObject(jsonStr)
            val records = if (root.has("error_code")) null else root.optJSONArray("results")
            if (records == null) {
                return VigilanceFetchResult.Failure
            }
            if (VigilanceCapParser.isOpenDataSoftPayloadStale(records, deptCode, nowMillis)) {
                return VigilanceFetchResult.Failure
            }
            VigilanceFetchResult.Success(
                VigilanceCapParser.parseMeteoFranceOpenDataJson(jsonStr, deptCode, deptName, cityName, liveStormName, nowMillis)
            )
        } catch (_: Exception) {
            VigilanceFetchResult.Failure
        }
    }

    private suspend fun fetchFromMeteoAlarmFranceCapFeed(
        deptCode: String,
        deptName: String,
        cityName: String,
        liveStormName: String? = null,
        forceRefresh: Boolean = false,
        noStore: Boolean = false
    ): VigilanceFetchResult {
        return try {
            val now = System.currentTimeMillis()
            val minTtlMs = if (forceRefresh) 5_000L else CACHE_VALIDITY_MS
            val cachedXml = cachedMeteoAlarmXml
            val xmlContent = if (cachedXml != null && (now - cachedXml.first) in 0L until minTtlMs) {
                cachedXml.second
            } else {
                meteoAlarmMutex.withLock {
                    val recheckNow = System.currentTimeMillis()
                    val recheck = cachedMeteoAlarmXml
                    if (recheck != null && (recheckNow - recheck.first) in 0L until minTtlMs) {
                        recheck.second
                    } else {
                        val fetchedXml = try {
                            val reqBuilder = Request.Builder()
                                .url(METEOALARM_FRANCE_FEED_URL)
                                .header("Accept", "application/atom+xml, application/xml, text/xml")
                            if (noStore) {
                                reqBuilder.cacheControl(okhttp3.CacheControl.Builder().noStore().noCache().build())
                            } else if (forceRefresh) {
                                reqBuilder.cacheControl(okhttp3.CacheControl.FORCE_NETWORK)
                            }
                            val client = if (noStore) NetworkClient.noStoreOkHttpClient else NetworkClient.okHttpClient
                            val call = client.newCall(reqBuilder.build())
                            with(NetworkClient) { call.awaitResponse() }.use { resp ->
                                if (resp.isSuccessful) NetworkClient.readResponseBodyBounded(resp, MAX_VIGILANCE_BODY_BYTES) else null
                            }
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (_: Exception) {
                            null
                        }
                        if (!fetchedXml.isNullOrBlank()) {
                            cachedMeteoAlarmXml = recheckNow to fetchedXml
                            fetchedXml
                        } else if (recheck != null && (recheckNow - recheck.first) in 0L until OFFLINE_CACHE_MAX_AGE_MS) {
                            recheck.second
                        } else {
                            return VigilanceFetchResult.Failure
                        }
                    }
                }
            }

            VigilanceFetchResult.Success(
                VigilanceCapParser.parseMeteoAlarmFranceAtomXml(xmlContent, deptCode, deptName, cityName, liveStormName)
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            val fallbackNow = System.currentTimeMillis()
            val fallback = cachedMeteoAlarmXml
                ?.takeIf { (fallbackNow - it.first) in 0L until OFFLINE_CACHE_MAX_AGE_MS }
            if (fallback != null) {
                VigilanceFetchResult.Success(
                    VigilanceCapParser.parseMeteoAlarmFranceAtomXml(fallback.second, deptCode, deptName, cityName, liveStormName)
                )
            } else {
                VigilanceFetchResult.Failure
            }
        }
    }

    /**
     * Evaluates physical weather thresholds directly from the active forecast telemetry.
     * Clearly labels generated items as forecast-model threshold alerts rather than official departmental bulletins.
     */
    private fun evaluateAromePhysicalVigilance(
        location: CityLocation,
        deptCode: String?,
        deptName: String,
        current: CurrentConditions,
        hourly: List<HourlyForecast>,
        @Suppress("UNUSED_PARAMETER") daily: List<DailyForecast>,
        aqi: AirQuality,
        remoteAlerts: List<WeatherAlert>,
        units: fr.meteomeru.app.util.WeatherUnits = fr.meteomeru.app.util.WeatherPreferencesManager.unitsFlow.value
    ): List<WeatherAlert> {
        val alerts = mutableListOf<WeatherAlert>()
        val fmtGust: (Double) -> String = { kmh ->
            fr.meteomeru.app.ui.util.WeatherFormatters.formatWindSpeed(kmh, units.windSpeed)
        }
        val fmtTemp: (Double) -> String = { tempC ->
            fr.meteomeru.app.ui.util.WeatherFormatters.formatTemperature(tempC, units.temperature, showUnitSymbol = true)
        }
        val fmtPressure: (Double) -> String = { hpa ->
            fr.meteomeru.app.ui.util.WeatherFormatters.formatPressure(hpa, units.pressure)
        }
        val cityName = location.name.ifBlank { AppStrings.tr("votre commune", "your area") }
        val areaLabel = when {
            deptName.isNotBlank() && deptCode != null -> "$cityName • $deptName ($deptCode)"
            location.department.isNotBlank() -> "$cityName (${location.department})"
            else -> cityName
        }
        val modelSourceTag = if (deptCode != null) {
            AppStrings.tr(
                "Analyse seuils prévisionnels • Dépt $deptCode",
                "Forecast threshold analysis • Dept $deptCode"
            )
        } else {
            AppStrings.tr(
                "Analyse seuils prévisionnels (Open-Meteo)",
                "Forecast threshold analysis (Open-Meteo)"
            )
        }

        val slice24 = hourly.take(24)
        val slice28 = hourly.take(28)
        val firstIsoDate = slice28.firstOrNull()?.timeFormatted?.substringBefore("T")

        val peakGustEntry = slice28.maxByOrNull { it.windGusts }
        val maxGust24h = maxOf(
            current.windGusts,
            peakGustEntry?.windGusts ?: 0.0
        )
        val hourlyMatchesPeak = (peakGustEntry?.windGusts ?: 0.0) >= maxGust24h - 1.0
        val isPeakTomorrow = hourlyMatchesPeak && peakGustEntry != null && firstIsoDate != null &&
            !peakGustEntry.timeFormatted.startsWith(firstIsoDate)
        val peakGustHourLabel = when {
            current.windGusts >= maxGust24h - 1.0 -> if (current.timeFormatted.isNotBlank()) {
                AppStrings.tr("en cours (${current.timeFormatted})", "ongoing (${current.timeFormatted})")
            } else {
                AppStrings.tr("en cours", "ongoing")
            }
            hourlyMatchesPeak && peakGustEntry != null && isPeakTomorrow -> AppStrings.tr(
                "demain vers ${peakGustEntry.hourLabel}",
                "tomorrow around ${peakGustEntry.hourLabel}"
            )
            hourlyMatchesPeak && peakGustEntry != null -> AppStrings.tr(
                "aujourd'hui vers ${peakGustEntry.hourLabel}",
                "today around ${peakGustEntry.hourLabel}"
            )
            else -> AppStrings.tr("dans les prochaines 24h", "over the next 24h")
        }
        val gustTimeSpan = if (isPeakTomorrow && current.windGusts < maxGust24h - 1.0) {
            AppStrings.tr("Demain", "Tomorrow")
        } else {
            AppStrings.tr("Aujourd'hui", "Today")
        }

        val remoteNamedStorm = remoteAlerts.firstNotNullOfOrNull { it.eventName }
        val resolvedStormName = resolveActiveStormOrTornadoName(
            maxGustKmh = maxGust24h,
            surfacePressureHpa = current.surfacePressure,
            hasThunderstorm = slice28.any { it.weatherCode in THUNDERSTORM_CODES } || current.weatherCode in THUNDERSTORM_CODES,
            deptCode = deptCode,
            remoteEventName = remoteNamedStorm
        )

        val officialWindAlert = remoteAlerts.firstOrNull {
            it.phenomenon.contains("Vent", ignoreCase = true) || it.phenomenon.contains("Wind", ignoreCase = true)
        }

        // 1. VENT VIOLENT
        val windPhenom = AppStrings.tr("Vent violent", "Severe Wind")
        val gustFormatted = fmtGust(maxGust24h)
        val pressureFormatted = fmtPressure(current.surfacePressure)
        if (maxGust24h >= 120.0) {
            val stormTag = resolvedStormName ?: AppStrings.tr("Tempête majeure", "Major storm")
            alerts.add(
                WeatherAlert(
                    id = "mf_vent_rouge",
                    level = VigilanceLevel.ROUGE,
                    phenomenon = windPhenom,
                    description = if (AppStrings.isEn) {
                        "Extreme storm threshold ($stormTag): very violent gusts reaching $gustFormatted expected $peakGustHourLabel in $areaLabel (pressure $pressureFormatted)."
                    } else {
                        "Seuil tempête extrême ($stormTag) : rafales très violentes atteignant $gustFormatted prévues $peakGustHourLabel sur $areaLabel (pression $pressureFormatted)."
                    },
                    timeSpan = gustTimeSpan,
                    recommendations = getOfficialRecommendationsForPhenomenon(windPhenom, VigilanceLevel.ROUGE, cityName),
                    eventName = stormTag,
                    sourceLabel = modelSourceTag,
                    metricBadge = AppStrings.tr("Rafales $gustFormatted", "Gusts $gustFormatted"),
                    windGustKmh = maxGust24h,
                    pressureHpa = current.surfacePressure,
                    thresholdKind = WeatherAlert.THRESHOLD_WIND_RED,
                    peakTimeLabel = peakGustHourLabel,
                    areaLabel = areaLabel
                )
            )
        } else if (
            (officialWindAlert?.level == VigilanceLevel.ORANGE && maxGust24h >= 70.0) ||
            maxGust24h >= 100.0 ||
            (officialWindAlert == null && maxGust24h >= 82.0 && current.surfacePressure <= 998.0)
        ) {
            val stormTag = resolvedStormName ?: AppStrings.tr("Fort coup de vent", "Strong gale")
            alerts.add(
                WeatherAlert(
                    id = "mf_vent_orange",
                    level = VigilanceLevel.ORANGE,
                    phenomenon = windPhenom,
                    description = if (AppStrings.isEn) {
                        "Strong wind warning ($stormTag): heavy gusts up to $gustFormatted expected $peakGustHourLabel in $areaLabel."
                    } else {
                        "Alerte vent fort ($stormTag) : fortes rafales jusqu'à $gustFormatted prévues $peakGustHourLabel sur le secteur $areaLabel."
                    },
                    timeSpan = gustTimeSpan,
                    recommendations = getOfficialRecommendationsForPhenomenon(windPhenom, VigilanceLevel.ORANGE, cityName),
                    eventName = stormTag,
                    sourceLabel = modelSourceTag,
                    metricBadge = AppStrings.tr("Rafales $gustFormatted", "Gusts $gustFormatted"),
                    windGustKmh = maxGust24h,
                    pressureHpa = current.surfacePressure,
                    thresholdKind = WeatherAlert.THRESHOLD_WIND_ORANGE,
                    peakTimeLabel = peakGustHourLabel,
                    areaLabel = areaLabel
                )
            )
        } else if (maxGust24h >= 62.0 || (officialWindAlert != null && maxGust24h >= 55.0)) {
            val windYellowDesc = if (AppStrings.isEn) {
                if (resolvedStormName != null) {
                    "$resolvedStormName: strong gusts reaching $gustFormatted expected $peakGustHourLabel in $areaLabel. Watch for falling branches and wind-sensitive objects."
                } else {
                    "Strong gusts reaching $gustFormatted expected $peakGustHourLabel in $areaLabel. Watch for falling branches and wind-sensitive objects."
                }
            } else {
                if (resolvedStormName != null) {
                    "$resolvedStormName : rafales soutenues atteignant $gustFormatted prévues $peakGustHourLabel sur $areaLabel. Attention aux chutes de branches et aux objets sensibles au vent."
                } else {
                    "Rafales soutenues atteignant $gustFormatted prévues $peakGustHourLabel sur $areaLabel. Attention aux chutes de branches et aux objets sensibles au vent."
                }
            }
            alerts.add(
                WeatherAlert(
                    id = "mf_vent_jaune",
                    level = VigilanceLevel.JAUNE,
                    phenomenon = windPhenom,
                    description = polishAlertSentence(windYellowDesc),
                    timeSpan = gustTimeSpan,
                    recommendations = getOfficialRecommendationsForPhenomenon(windPhenom, VigilanceLevel.JAUNE, cityName),
                    eventName = resolvedStormName,
                    sourceLabel = modelSourceTag,
                    metricBadge = AppStrings.tr("Rafales $gustFormatted", "Gusts $gustFormatted"),
                    windGustKmh = maxGust24h,
                    pressureHpa = current.surfacePressure,
                    thresholdKind = WeatherAlert.THRESHOLD_WIND_YELLOW,
                    peakTimeLabel = peakGustHourLabel,
                    areaLabel = areaLabel
                )
            )
        }

        // 2. ORAGES & RAFALES SOUS GRAINS (WMO 95 / 96 / 99)
        val stormHours = slice24.filter { it.weatherCode in THUNDERSTORM_CODES }
        val hasThunderstorm = stormHours.isNotEmpty() || current.weatherCode in THUNDERSTORM_CODES
        val hasHailOrSevereStorm = slice24.any { it.weatherCode in HAIL_OR_SEVERE_STORM_CODES } || current.weatherCode in HAIL_OR_SEVERE_STORM_CODES
        if (hasThunderstorm) {
            val firstStormHour = stormHours.firstOrNull()?.hourLabel ?: AppStrings.tr("en cours", "ongoing")
            val isSevereGustyStorm = (hasHailOrSevereStorm && maxGust24h >= 80.0) ||
                (maxGust24h >= 90.0 && current.surfacePressure <= 1002.0)

            val stormLevel = if (isSevereGustyStorm || hasHailOrSevereStorm) {
                VigilanceLevel.ORANGE
            } else {
                VigilanceLevel.JAUNE
            }

            val stormEventBadge = when {
                isSevereGustyStorm -> AppStrings.tr("Orage violent & rafales", "Severe storm & gusts")
                hasHailOrSevereStorm -> AppStrings.tr("Orage fort & Grêle", "Strong storm & hail")
                else -> resolvedStormName
            }

            val stormDesc = if (AppStrings.isEn) {
                if (isSevereGustyStorm) {
                    "Significant thunderstorm activity expected in $areaLabel from $firstStormHour with strong convective gusts (up to $gustFormatted) and hail risk."
                } else {
                    "Thunderstorm activity expected in $areaLabel (from $firstStormHour) with locally heavy showers, lightning, and squalls ($gustFormatted)."
                }
            } else {
                if (isSevereGustyStorm) {
                    "Activité orageuse marquée prévue sur $areaLabel dès $firstStormHour avec fortes rafales sous grains (jusqu'à $gustFormatted) et risque de grêle."
                } else {
                    "Activité orageuse prévue sur $areaLabel (dès $firstStormHour) avec averses localement intenses, activité électrique et bourrasques ($gustFormatted)."
                }
            }

            val stormPhenom = AppStrings.tr("Orages", "Thunderstorms")
            alerts.add(
                WeatherAlert(
                    id = "mf_orages_${stormLevel.name.lowercase(Locale.ROOT)}",
                    level = stormLevel,
                    phenomenon = stormPhenom,
                    description = stormDesc,
                    timeSpan = AppStrings.tr("Aujourd'hui", "Today"),
                    recommendations = getOfficialRecommendationsForPhenomenon(stormPhenom, stormLevel, cityName),
                    eventName = stormEventBadge,
                    sourceLabel = modelSourceTag,
                    metricBadge = if (isSevereGustyStorm) {
                        AppStrings.tr("Grêle & Rafales", "Hail & Gusts")
                    } else {
                        AppStrings.tr("Foudre & Grains", "Lightning & Squalls")
                    },
                    windGustKmh = maxGust24h,
                    thresholdKind = if (isSevereGustyStorm) WeatherAlert.THRESHOLD_STORM_SEVERE else WeatherAlert.THRESHOLD_STORM_MODERATE,
                    peakTimeLabel = firstStormHour,
                    areaLabel = areaLabel
                )
            )
        }

        // 3. PLUIE-INONDATION
        val peakRainEntry = slice24.maxByOrNull { it.precipitationAmount }
        val maxRainHourMm = maxOf(current.precipitation, peakRainEntry?.precipitationAmount ?: 0.0)
        val sumRain24hMm = slice24.sumOf { it.precipitationAmount }
        val isRainPeakTomorrow = peakRainEntry != null && firstIsoDate != null &&
            !peakRainEntry.timeFormatted.startsWith(firstIsoDate)
        val rainTimeSpan = if (isRainPeakTomorrow && current.precipitation < 1.0) {
            AppStrings.tr("Demain", "Tomorrow")
        } else {
            AppStrings.tr("Aujourd'hui", "Today")
        }
        val rainPhenom = AppStrings.tr("Pluie-Inondation", "Rain-Flood")
        val peakRainClauseEn = peakRainEntry?.hourLabel?.let {
            val h = fr.meteomeru.app.ui.util.WeatherFormatters.formatLocalizedHour(it, true)
            " around $h"
        }.orEmpty()
        val peakRainClauseFr = peakRainEntry?.hourLabel?.let {
            val h = fr.meteomeru.app.ui.util.WeatherFormatters.formatLocalizedHour(it, false)
            " vers $h"
        }.orEmpty()

        if (maxRainHourMm >= 20.0 || sumRain24hMm >= 50.0) {
            alerts.add(
                WeatherAlert(
                    id = "mf_pluie_orange",
                    level = VigilanceLevel.ORANGE,
                    phenomenon = rainPhenom,
                    description = if (AppStrings.isEn) {
                        "Heavy 24h rainfall total expected in $areaLabel: ${String.format(AppStrings.locale, "%.1f", sumRain24hMm)} mm over 24h (peak intensity ${String.format(AppStrings.locale, "%.1f", maxRainHourMm)} mm/h$peakRainClauseEn)."
                    } else {
                        "Fort cumul pluvieux prévu sur $areaLabel : ${String.format(Locale.FRANCE, "%.1f", sumRain24hMm)} mm sur 24h (intensité max ${String.format(Locale.FRANCE, "%.1f", maxRainHourMm)} mm/h$peakRainClauseFr)."
                    },
                    timeSpan = rainTimeSpan,
                    recommendations = getOfficialRecommendationsForPhenomenon(rainPhenom, VigilanceLevel.ORANGE, cityName),
                    eventName = resolvedStormName,
                    sourceLabel = modelSourceTag,
                    metricBadge = "${String.format(AppStrings.locale, "%.1f", sumRain24hMm)} mm / 24h"
                )
            )
        } else if (maxRainHourMm >= 8.0 || sumRain24hMm >= 25.0) {
            alerts.add(
                WeatherAlert(
                    id = "mf_pluie_jaune",
                    level = VigilanceLevel.JAUNE,
                    phenomenon = rainPhenom,
                    description = if (AppStrings.isEn) {
                        "Sustained rainfall in $areaLabel: ${String.format(AppStrings.locale, "%.1f", sumRain24hMm)} mm expected over 24h (hourly peak ${String.format(AppStrings.locale, "%.1f", maxRainHourMm)} mm/h$peakRainClauseEn). Risk of standing water on roads."
                    } else {
                        "Précipitations soutenues sur $areaLabel : cumul prévu de ${String.format(Locale.FRANCE, "%.1f", sumRain24hMm)} mm sur 24h (pic horaire de ${String.format(Locale.FRANCE, "%.1f", maxRainHourMm)} mm/h$peakRainClauseFr). Risque d'accumulation d'eau sur la chaussée."
                    },
                    timeSpan = rainTimeSpan,
                    recommendations = getOfficialRecommendationsForPhenomenon(rainPhenom, VigilanceLevel.JAUNE, cityName),
                    eventName = resolvedStormName,
                    sourceLabel = modelSourceTag,
                    metricBadge = "${String.format(AppStrings.locale, "%.1f", sumRain24hMm)} mm / 24h"
                )
            )
        }

        // 4. NEIGE-VERGLAS
        val snowOrFreezingHours = slice24.filter {
            it.weatherCode in SNOW_OR_FREEZING_CODES ||
                (it.temperature <= 0.5 && (it.precipitationAmount >= 0.2 || it.precipitationProbability >= 50))
        }
        if (snowOrFreezingHours.isNotEmpty()) {
            val firstFreezeHour = snowOrFreezingHours.first().hourLabel
            val minTemp = slice24.minOfOrNull { it.temperature } ?: current.temperature
            val isHeavySnow = snowOrFreezingHours.any { it.weatherCode in HEAVY_SNOW_CODES }
            val snowLevel = if (isHeavySnow) VigilanceLevel.ORANGE else VigilanceLevel.JAUNE
            val snowPhenom = AppStrings.tr("Neige-Verglas", "Snow-Ice")
            val minTempFormatted = fmtTemp(minTemp)
            alerts.add(
                WeatherAlert(
                    id = "mf_neige_verglas",
                    level = snowLevel,
                    phenomenon = snowPhenom,
                    description = if (AppStrings.isEn) {
                        "Slippery winter road conditions in $areaLabel from $firstFreezeHour (low $minTempFormatted). Risk of black ice or snow accumulation on secondary roads."
                    } else {
                        "Conditions hivernales glissantes sur $areaLabel dès $firstFreezeHour (minimale $minTempFormatted). Risque de verglas ou de tenue neigeuse sur le réseau routier secondaire."
                    },
                    timeSpan = AppStrings.tr("Aujourd'hui", "Today"),
                    recommendations = getOfficialRecommendationsForPhenomenon(snowPhenom, snowLevel, cityName),
                    sourceLabel = modelSourceTag,
                    metricBadge = "Min $minTempFormatted",
                    tempMinC = minTemp,
                    thresholdKind = WeatherAlert.THRESHOLD_SNOW_ICE,
                    peakTimeLabel = firstFreezeHour,
                    areaLabel = areaLabel
                )
            )
        }

        // 5. CANICULE & GRAND FROID
        val maxTemp24h = maxOf(current.temperature, slice24.maxOfOrNull { it.temperature } ?: current.temperature)
        val minTemp24h = minOf(current.temperature, slice24.minOfOrNull { it.temperature } ?: current.temperature)

        if (maxTemp24h >= 34.0) {
            val heatLevel = if (maxTemp24h >= 37.0 && minTemp24h >= 20.0) VigilanceLevel.ORANGE else VigilanceLevel.JAUNE
            val heatPhenom = AppStrings.tr("Canicule", "Heatwave")
            val maxTempFormatted = fmtTemp(maxTemp24h)
            val minTemp24Formatted = fmtTemp(minTemp24h)
            alerts.add(
                WeatherAlert(
                    id = "mf_canicule",
                    level = heatLevel,
                    phenomenon = heatPhenom,
                    description = if (AppStrings.isEn) {
                        "Extreme heat in $areaLabel with highs reaching $maxTempFormatted (overnight low $minTemp24Formatted)."
                    } else {
                        "Forte chaleur sur $areaLabel avec des maximales atteignant $maxTempFormatted (minimale nocturne $minTemp24Formatted)."
                    },
                    timeSpan = AppStrings.tr("Aujourd'hui", "Today"),
                    recommendations = getOfficialRecommendationsForPhenomenon(heatPhenom, heatLevel, cityName),
                    sourceLabel = modelSourceTag,
                    metricBadge = "Max $maxTempFormatted",
                    tempMinC = minTemp24h,
                    tempMaxC = maxTemp24h,
                    thresholdKind = WeatherAlert.THRESHOLD_HEAT,
                    areaLabel = areaLabel
                )
            )
        } else if (minTemp24h <= -5.0) {
            val coldLevel = if (minTemp24h <= -10.0) VigilanceLevel.ORANGE else VigilanceLevel.JAUNE
            val coldPhenom = AppStrings.tr("Grand Froid", "Extreme Cold")
            val minTemp24Formatted = fmtTemp(minTemp24h)
            alerts.add(
                WeatherAlert(
                    id = "mf_grand_froid",
                    level = coldLevel,
                    phenomenon = coldPhenom,
                    description = if (AppStrings.isEn) {
                        "Bitter cold in $areaLabel with low temperatures dropping to $minTemp24Formatted."
                    } else {
                        "Froid vif sur $areaLabel avec une température minimale descendant à $minTemp24Formatted."
                    },
                    timeSpan = AppStrings.tr("Aujourd'hui", "Today"),
                    recommendations = getOfficialRecommendationsForPhenomenon(coldPhenom, coldLevel, cityName),
                    sourceLabel = modelSourceTag,
                    metricBadge = "Min $minTemp24Formatted",
                    tempMinC = minTemp24h,
                    thresholdKind = WeatherAlert.THRESHOLD_COLD,
                    areaLabel = areaLabel
                )
            )
        }

        // 6. ALERTE QUALITÉ DE L'AIR
        if (aqi.isAvailable && (aqi.eaqi > 60 || aqi.pm25 > 25.0 || aqi.pm10 > 50.0)) {
            alerts.add(
                WeatherAlert(
                    id = "cams_pollution",
                    level = if (aqi.eaqi > 80 || aqi.pm10 > 80.0) VigilanceLevel.ORANGE else VigilanceLevel.JAUNE,
                    phenomenon = AppStrings.tr("Pollution de l'Air", "Air Pollution"),
                    description = if (AppStrings.isEn) {
                        "Air pollution episode in $cityName (European EAQI ${aqi.eaqi}, PM2.5 ${String.format(AppStrings.locale, "%.1f", aqi.pm25)} µg/m³, PM10 ${String.format(AppStrings.locale, "%.1f", aqi.pm10)} µg/m³)."
                    } else {
                        "Épisode de pollution atmosphérique sur $cityName (Indice européen EAQI ${aqi.eaqi}, PM2.5 ${String.format(Locale.FRANCE, "%.1f", aqi.pm25)} µg/m³, PM10 ${String.format(Locale.FRANCE, "%.1f", aqi.pm10)} µg/m³)."
                    },
                    timeSpan = AppStrings.tr("Aujourd'hui", "Today"),
                    recommendations = if (AppStrings.isEn) {
                        listOf(
                            "Sensitive or vulnerable individuals: favor calm activities and avoid intense outdoor exertion.",
                            "Avoid ventilating your home during peak road-traffic hours."
                        )
                    } else {
                        listOf(
                            "Personnes sensibles ou vulnérables : privilégiez les activités calmes et évitez les efforts intenses en extérieur.",
                            "Évitez d'aérer votre logement aux heures de pointe du trafic routier."
                        )
                    },
                    sourceLabel = "Copernicus CAMS (via Open-Meteo)",
                    metricBadge = "EAQI ${aqi.eaqi}"
                )
            )
        }

        return alerts
    }

    private fun mergeOfficialAndPhysicalAlerts(
        officialAlerts: List<WeatherAlert>,
        physicalAlerts: List<WeatherAlert>
    ): List<WeatherAlert> {
        if (officialAlerts.isEmpty()) return physicalAlerts
        if (physicalAlerts.isEmpty()) return officialAlerts

        val merged = mutableListOf<WeatherAlert>()
        val matchedPhysicalIds = mutableSetOf<String>()

        for (official in officialAlerts) {
            val matchingPhysical = physicalAlerts.firstOrNull { phys ->
                VigilanceCapParser.isSamePhenomenonFamily(official.phenomenon, phys.phenomenon)
            }
            if (matchingPhysical != null) {
                matchedPhysicalIds.add(matchingPhysical.id)
                val officialPolished = polishAlertSentence(official.description)
                val firstPhysicalSentence = polishAlertSentence(
                    matchingPhysical.description.substringBefore(". ")
                )
                val isPhysicalHigher = matchingPhysical.level.ordinal > official.level.ordinal
                if (isPhysicalHigher) {
                    merged.add(official.copy(description = officialPolished))
                    merged.add(
                        matchingPhysical.copy(
                            description = firstPhysicalSentence.ifBlank { polishAlertSentence(matchingPhysical.description) },
                            sourceLabel = AppStrings.tr(
                                "Analyse seuils locaux (Open-Meteo)",
                                "Local threshold analysis (Open-Meteo)"
                            )
                        )
                    )
                } else {
                    val combinedEventName = official.eventName ?: matchingPhysical.eventName
                    val combinedDesc = if (matchingPhysical.metricBadge != null &&
                        !VigilanceCapParser.UNIT_METRIC_REGEX.containsMatchIn(officialPolished) &&
                        firstPhysicalSentence.isNotBlank()
                    ) {
                        val prefix = AppStrings.tr("Prévision locale :", "Local forecast:")
                        "$officialPolished $prefix ${firstPhysicalSentence.replaceFirstChar { it.lowercase(AppStrings.locale) }}"
                    } else {
                        officialPolished
                    }
                    val combinedBadge = when {
                        official.metricBadge != null && matchingPhysical.metricBadge != null &&
                            !official.metricBadge.equals(matchingPhysical.metricBadge, ignoreCase = true) ->
                            "${matchingPhysical.metricBadge} • ${official.metricBadge}"
                        else -> matchingPhysical.metricBadge ?: official.metricBadge
                    }
                    merged.add(
                        official.copy(
                            eventName = combinedEventName,
                            metricBadge = combinedBadge,
                            description = combinedDesc
                        )
                    )
                }
            } else {
                merged.add(official.copy(description = polishAlertSentence(official.description)))
            }
        }

        for (phys in physicalAlerts) {
            if (phys.id !in matchedPhysicalIds) {
                merged.add(phys.copy(description = polishAlertSentence(phys.description)))
            }
        }

        return merged.sortedByDescending { it.level.ordinal }
    }

    private fun resolveActiveStormOrTornadoName(
        maxGustKmh: Double,
        surfacePressureHpa: Double,
        hasThunderstorm: Boolean,
        @Suppress("UNUSED_PARAMETER") deptCode: String?,
        remoteEventName: String?
    ): String? {
        if (!remoteEventName.isNullOrBlank()) return remoteEventName
        if (maxGustKmh < 85.0) return null
        return when {
            maxGustKmh >= 100.0 && surfacePressureHpa <= 995.0 -> AppStrings.tr("Dépression tempétueuse", "Deep windstorm")
            hasThunderstorm && maxGustKmh >= 85.0 -> AppStrings.tr("Front de rafales orageux", "Severe thunderstorm gust front")
            else -> null
        }
    }
}
