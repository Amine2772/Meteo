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
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader
import java.text.Normalizer
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

/**
 * Official Météo-France Vigilance & Local Weather Threshold Service.
 *
 * Combines:
 * 1. Official Météo-France Departmental Vigilance OpenData API (`weatherref-france-vigilance-meteo-departement`)
 * 2. Official EUMETNET / MeteoAlarm CAP Atom Feed for France (`feeds.meteoalarm.org/feeds/meteoalarm-legacy-atom-france`)
 *    issued by Météo-France (`vigilance@meteo.fr`)
 * 3. Transparent local forecast threshold analysis (clearly labeled as model-based, never masquerading as official vigilance)
 */
object MeteoFranceVigilanceService {

    private const val METEOALARM_FRANCE_FEED_URL = "https://feeds.meteoalarm.org/feeds/meteoalarm-legacy-atom-france"
    private const val MAX_VIGILANCE_BODY_BYTES = 2 * 1024 * 1024L // 2 MB cap against oversized payloads

    private val DIACRITICS_REGEX = Regex("\\p{InCombiningDiacriticalMarks}+")
    private val PARENS_CODE_REGEX = Regex("\\((\\d{2,3}|2[abAB])\\)")
    // Case-insensitive ONLY for the weather prefix; the storm/tornado proper name must start with an uppercase letter
    private val STORM_NAME_REGEX = Regex(
        "(?i:\\b(temp[eê]te|storm|d[eé]pression|depression|ouragan|hurricane|cyclone|tornade|tornado|ph[eé]nom[eè]ne tourbillonnaire))\\s+([A-ZÉÈÊÀÂÎÏÔÙÛÇ][a-zéèêàâîïôùûç'-]{2,18})(?:\\s*\\(EF[0-5]\\))?"
    )
    private val HTML_TAG_REGEX = Regex("<[^>]*>")
    private val MULTI_SPACE_REGEX = Regex("\\s+")
    private val ISO_TZ_OFFSET_REGEX = Regex("([+-])(\\d{2}):?(\\d{2})$")
    private val CAP_RED_WORD_REGEX = Regex("\\b(red|rouge|extr[eê]me)\\b")
    private val CAP_ORANGE_WORD_REGEX = Regex("\\b(orange|severe|s[eé]v[eè]re)\\b")
    private val CAP_YELLOW_WORD_REGEX = Regex("\\b(yellow|jaune|moderate|mod[eé]r[eé])\\b")
    private val CAP_WIND_WORD_REGEX = Regex("\\b(wind|winds|vent|vents)\\b")
    private val CAP_THUNDER_WORD_REGEX = Regex("\\b(thunder\\w*|orage\\w*)\\b")
    private val CAP_RAIN_WORD_REGEX = Regex("\\b(rain|rainfall|pluie|pluies)\\b")
    private val CAP_SNOW_ICE_WORD_REGEX = Regex("\\b(snow\\w*|ice|icy|neige\\w*|verglas)\\b")
    private val CAP_HEAT_WORD_REGEX = Regex("\\b(high-temperature|heat\\w*|canicule)\\b")
    private val CAP_COLD_WORD_REGEX = Regex("\\b(low-temperature|cold|froid)\\b")
    private val CAP_FOG_WORD_REGEX = Regex("\\b(fog|brouillard)\\b")

    private val FORBIDDEN_STORM_WORDS_NORMALIZED = setOf(
        "moderee", "forte", "violente", "locale", "possible", "prevue",
        "attendue", "active", "orange", "rouge", "jaune", "meteo", "france",
        "hivernale", "automnale", "estivale", "tropicale", "commune",
        "majeure", "severe", "intense", "generale", "brutale"
    )

    private val CAP_ENGLISH_BOILERPLATE_REGEX = Regex(
        "(?i)\\b(warning|awareness|valid from|yellow|orange|red|moderate|severe|extreme|thunderstorm|wind|wind gusts|rain|flood|heat|cold|snow/ice)\\b"
    )
    private val UNIT_METRIC_REGEX = Regex("\\b(?:km/h|mm)\\b", RegexOption.IGNORE_CASE)
    private val SPACE_BEFORE_PUNCT_REGEX = Regex("\\s+([.,!?;:])")
    private val MULTI_PERIOD_REGEX = Regex("\\.{2,}")

    private val SENTENCE_END_CHARS = charArrayOf('.', '!', '?')
    private val VOWEL_ELISION_CHARS = charArrayOf('a', 'e', 'i', 'o', 'u', 'y', 'à', 'â', 'é', 'è', 'ê', 'ë', 'î', 'ï', 'ô', 'ù', 'û', 'ü', 'œ', 'æ', 'h')

    private fun vigilanceLevelTitle(level: VigilanceLevel): String = when (level) {
        VigilanceLevel.ROUGE -> AppStrings.tr("Vigilance Rouge", "Red Alert")
        VigilanceLevel.ORANGE -> AppStrings.tr("Vigilance Orange", "Orange Alert")
        VigilanceLevel.JAUNE -> AppStrings.tr("Vigilance Jaune", "Yellow Alert")
        VigilanceLevel.VERT -> AppStrings.tr("Vigilance Verte", "Green Level")
    }

    /**
     * Guarantees every displayed alert sentence starts with a proper uppercase letter
     * and ends with clean punctuation without stray spaces or double periods.
     */
    internal fun polishAlertSentence(raw: String): String {
        val cleaned = raw
            .replace(HTML_TAG_REGEX, " ")
            .replace(MULTI_SPACE_REGEX, " ")
            .replace(SPACE_BEFORE_PUNCT_REGEX, "$1")
            .replace(MULTI_PERIOD_REGEX, ".")
            .trim()
            .trimStart('-', '•', ':', ';', ',', ' ')
        if (cleaned.isEmpty()) return ""
        val capitalized = cleaned.replaceFirstChar { ch ->
            if (ch.isLowerCase()) ch.titlecase(AppStrings.locale) else ch.toString()
        }
        return if (capitalized.last() in SENTENCE_END_CHARS) capitalized else "$capitalized."
    }

    internal fun formatDePlace(place: String): String {
        val trimmed = place.trim()
        if (trimmed.isEmpty()) return "de votre secteur"
        val lower = trimmed.lowercase(Locale.FRANCE)
        val firstChar = lower.firstOrNull()
        val isAspiratedH = lower.startsWith("haut") || lower.startsWith("havre")
        return when {
            lower.startsWith("le ") -> "du ${trimmed.substring(3)}"
            lower.startsWith("les ") -> "des ${trimmed.substring(4)}"
            firstChar != null && firstChar in VOWEL_ELISION_CHARS && !isAspiratedH -> "d'$trimmed"
            else -> "de $trimmed"
        }
    }

    private fun formatAreaWithOptionalCity(areaDisplay: String, cityName: String): String {
        val cleanCity = cityName.trim()
        if (cleanCity.isBlank() || areaDisplay.contains(cleanCity, ignoreCase = true)) {
            return areaDisplay
        }
        return "$areaDisplay ($cleanCity)"
    }

    private fun isLikelyEnglishCapSummary(text: String): Boolean {
        val matches = CAP_ENGLISH_BOILERPLATE_REGEX.findAll(text).count()
        return matches >= 2 && !text.contains("Vigilance", ignoreCase = true) && !text.contains("prév", ignoreCase = true)
    }

    private sealed class VigilanceFetchResult {
        data class Success(val alerts: List<WeatherAlert>) : VigilanceFetchResult()
        data object Failure : VigilanceFetchResult()
    }

    private val CODE_TO_FRENCH_DEPT_NAME = mapOf(
        "01" to "Ain", "02" to "Aisne", "03" to "Allier", "04" to "Alpes-de-Haute-Provence",
        "05" to "Hautes-Alpes", "06" to "Alpes-Maritimes", "07" to "Ardèche", "08" to "Ardennes",
        "09" to "Ariège", "10" to "Aube", "11" to "Aude", "12" to "Aveyron",
        "13" to "Bouches-du-Rhône", "14" to "Calvados", "15" to "Cantal", "16" to "Charente",
        "17" to "Charente-Maritime", "18" to "Cher", "19" to "Corrèze", "2A" to "Corse-du-Sud",
        "2B" to "Haute-Corse", "21" to "Côte-d'Or", "22" to "Côtes-d'Armor", "23" to "Creuse",
        "24" to "Dordogne", "25" to "Doubs", "26" to "Drôme", "27" to "Eure",
        "28" to "Eure-et-Loir", "29" to "Finistère", "30" to "Gard", "31" to "Haute-Garonne",
        "32" to "Gers", "33" to "Gironde", "34" to "Hérault", "35" to "Ille-et-Vilaine",
        "36" to "Indre", "37" to "Indre-et-Loire", "38" to "Isère", "39" to "Jura",
        "40" to "Landes", "41" to "Loir-et-Cher", "42" to "Loire", "43" to "Haute-Loire",
        "44" to "Loire-Atlantique", "45" to "Loiret", "46" to "Lot", "47" to "Lot-et-Garonne",
        "48" to "Lozère", "49" to "Maine-et-Loire", "50" to "Manche", "51" to "Marne",
        "52" to "Haute-Marne", "53" to "Mayenne", "54" to "Meurthe-et-Moselle", "55" to "Meuse",
        "56" to "Morbihan", "57" to "Moselle", "58" to "Nièvre", "59" to "Nord",
        "60" to "Oise", "61" to "Orne", "62" to "Pas-de-Calais", "63" to "Puy-de-Dôme",
        "64" to "Pyrénées-Atlantiques", "65" to "Hautes-Pyrénées", "66" to "Pyrénées-Orientales",
        "67" to "Bas-Rhin", "68" to "Haut-Rhin", "69" to "Rhône", "70" to "Haute-Saône",
        "71" to "Saône-et-Loire", "72" to "Sarthe", "73" to "Savoie", "74" to "Haute-Savoie",
        "75" to "Paris", "76" to "Seine-Maritime", "77" to "Seine-et-Marne", "78" to "Yvelines",
        "79" to "Deux-Sèvres", "80" to "Somme", "81" to "Tarn", "82" to "Tarn-et-Garonne",
        "83" to "Var", "84" to "Vaucluse", "85" to "Vendée", "86" to "Vienne",
        "87" to "Haute-Vienne", "88" to "Vosges", "89" to "Yonne", "90" to "Territoire de Belfort",
        "91" to "Essonne", "92" to "Hauts-de-Seine", "93" to "Seine-Saint-Denis",
        "94" to "Val-de-Marne", "95" to "Val-d'Oise", "971" to "Guadeloupe",
        "972" to "Martinique", "973" to "Guyane", "974" to "La Réunion", "976" to "Mayotte"
    )

    // Derived lazily from CODE_TO_FRENCH_DEPT_NAME (single source of truth, zero duplicate 100-entry map)
    private val FRENCH_DEPT_NAME_TO_CODE: Map<String, String> by lazy {
        buildMap(CODE_TO_FRENCH_DEPT_NAME.size + 4) {
            for ((code, name) in CODE_TO_FRENCH_DEPT_NAME) {
                put(normalizeText(name), code)
            }
            put("reunion", "974")
            put("andorre", "AND")
            put("monaco", "99")
        }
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
    private const val OFFLINE_CACHE_MAX_AGE_MS = 30 * 60 * 1000L // 30 minutes max for offline vigilance fallback

    fun clearCache() {
        departmentCache.clear()
        cachedMeteoAlarmXml = null
    }

    private val FRENCH_DEPT_NAME_ENTRIES_BY_LENGTH by lazy {
        FRENCH_DEPT_NAME_TO_CODE.entries.sortedByDescending { it.key.length }
    }

    private fun isFrenchGeoRegion(latitude: Double, longitude: Double): Boolean {
        return (latitude in 41.2..51.3 && longitude in -5.3..9.8) || // Metropolitan France + Monaco + Andorra
            (latitude in 15.7..16.6 && longitude in -61.9..-60.9) || // Guadeloupe
            (latitude in 14.3..14.9 && longitude in -61.3..-60.7) || // Martinique
            (latitude in 2.0..5.9 && longitude in -54.7..-51.5) ||    // Guyane
            (latitude in -21.5..-20.8 && longitude in 55.1..55.9) ||  // La Réunion
            (latitude in -13.1..-12.6 && longitude in 44.9..45.4)     // Mayotte
    }

    /**
     * Resolves the official French 2-digit or 3-digit department code (e.g. "60" for Oise, "95" for Val-d'Oise)
     * from any CityLocation (via department string, 5-digit French postal code, or name).
     * Never misclassifies foreign 5-digit postal codes (e.g. Chicago 60601, Dallas 75201) as French departments.
     */
    private val FRENCH_VIGILANCE_COUNTRIES = setOf("FR", "MC", "AD", "RE", "MQ", "GP", "GF", "YT", "PM", "BL", "MF")

    fun resolveDepartmentCode(location: CityLocation): String? {
        val cc = location.countryCode.trim().uppercase(Locale.ROOT)
        if (cc.isNotEmpty() && cc !in FRENCH_VIGILANCE_COUNTRIES) {
            return null
        }
        if (!location.isDefault && !isFrenchGeoRegion(location.latitude, location.longitude)) {
            return null
        }

        // 1. Check explicit "(60)" or "(95)" in location.department
        val parensMatch = PARENS_CODE_REGEX.find(location.department)
        if (parensMatch != null) {
            return parensMatch.groupValues[1].uppercase(Locale.FRANCE)
        }

        // 2. Match normalized department name before trusting raw 5-digit postcodes near European borders
        val normDept = normalizeText(location.department.substringBefore("•").substringBefore("("))
        if (normDept.isNotBlank()) {
            FRENCH_DEPT_NAME_TO_CODE[normDept]?.let { return it }
            val padded = " $normDept "
            FRENCH_DEPT_NAME_ENTRIES_BY_LENGTH.firstOrNull { (k, _) -> padded.contains(" $k ") }?.let { return it.value }
        }

        // 3. Check 5-digit French postal code only when location has verified French provenance
        // (prevents border cities like Frankfurt 60311 / Milan 20121 / Barcelona 08001 from mapping to French depts)
        val hasVerifiedFrenchOrigin = cc in FRENCH_VIGILANCE_COUNTRIES ||
            location.isDefault ||
            location.id.startsWith("city_") ||
            location.id.startsWith("pop_") ||
            location.id.startsWith("fr_") ||
            location.isGps
        val postal = location.postalCode.trim()
        if (hasVerifiedFrenchOrigin && postal.length == 5 && postal.all { it.isDigit() }) {
            return when {
                postal.startsWith("980") -> "99" // Monaco
                postal.startsWith("97") || postal.startsWith("98") -> postal.substring(0, 3)
                postal.startsWith("200") || postal.startsWith("201") -> "2A"
                postal.startsWith("202") || postal.startsWith("206") -> "2B"
                else -> postal.substring(0, 2)
            }
        }

        // 4. Narrow coordinate fallback strictly for unnamed GPS fixes inside the Méru / South-Oise basin
        // (avoids ever misclassifying Paris or adjacent Île-de-France departments as Oise/Val-d'Oise)
        if (location.department.isBlank() && location.postalCode.isBlank() &&
            location.latitude in 49.18..49.55 && location.longitude in 1.90..2.50
        ) {
            return "60"
        }

        return null
    }

    fun formatOfficialDepartmentLabel(location: CityLocation): String {
        val code = resolveDepartmentCode(location) ?: return location.localizedDepartment().ifBlank { location.localizedDisplayName() }
        val name = CODE_TO_FRENCH_DEPT_NAME[code]
        return if (name != null) "$name ($code)" else location.localizedDepartment().ifBlank { AppStrings.tr("Département $code", "Department $code") }
    }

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

    /**
     * Fetches live official Météo-France departmental vigilance bulletins in the background
     * and caches them per department code. Never throws on network errors.
     */
    suspend fun fetchRemoteDepartmentAlerts(
        location: CityLocation,
        forceRefresh: Boolean = false
    ): List<WeatherAlert> = withContext(Dispatchers.IO) {
        val deptCode = resolveDepartmentCode(location) ?: return@withContext emptyList()
        if (!isOfficialMfDeptCode(deptCode)) return@withContext emptyList()
        val deptName = CODE_TO_FRENCH_DEPT_NAME[deptCode] ?: location.department.substringBefore("(").trim()
        val now = System.currentTimeMillis()
        val cacheKey = "${deptCode}_${if (AppStrings.isEn) "en" else "fr"}"
        val cached = departmentCache[cacheKey]
        if (!forceRefresh && cached != null && (now - cached.timestamp) < CACHE_VALIDITY_MS) {
            return@withContext cached.alerts
        }
        try {
            // Use department name (not first city name) in shared departmentCache so Méru never bleeds onto Beauvais
            val deptCityLabel = deptName.ifBlank { location.name }
            val result = departmentFetchDeduplicator.execute(
                key = cacheKey,
                bypassExisting = forceRefresh
            ) {
                fetchLiveMeteoFranceVigilance(deptCode, deptName, deptCityLabel, forceRefresh = forceRefresh)
            }
            when (result) {
                is VigilanceFetchResult.Success -> {
                    departmentCache[cacheKey] = CachedVigilanceResult(now, result.alerts)
                    result.alerts
                }
                is VigilanceFetchResult.Failure -> {
                    // Never poison departmentCache with emptyList() on network error: preserve last known valid alerts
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
        remoteOfficialAlerts: List<WeatherAlert>? = null
    ): List<WeatherAlert> {
        val deptCode = resolveDepartmentCode(location)
        val deptName = deptCode?.let { CODE_TO_FRENCH_DEPT_NAME[it] } ?: location.department.substringBefore("(").trim()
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
            remoteAlerts = effectiveRemote
        )

        return mergeOfficialAndPhysicalAlerts(effectiveRemote, physicalAlerts)
    }

    private suspend fun fetchLiveMeteoFranceVigilance(
        deptCode: String,
        deptName: String,
        cityName: String,
        forceRefresh: Boolean = false
    ): VigilanceFetchResult {
        // Run both official sources concurrently (cuts vigilance latency ~40-50% inside 4.5s timeout)
        val (openDataResult, meteoAlarmResult) = coroutineScope {
            val openDataDeferred = async {
                fetchFromMeteoFranceOpenData(deptCode, deptName, cityName, liveStormName = null, forceRefresh = forceRefresh)
            }
            val meteoAlarmDeferred = async {
                fetchFromMeteoAlarmFranceCapFeed(deptCode, deptName, cityName, liveStormName = null, forceRefresh = forceRefresh)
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
            val matchingCap = meteoAlarmAlerts.firstOrNull {
                isSamePhenomenonFamily(it.phenomenon, alert.phenomenon)
            }
            if (matchingCap != null) {
                matchedCapIds.add(matchingCap.id)
            }
            val highestLevel = if (matchingCap != null && matchingCap.level.ordinal > alert.level.ordinal) {
                matchingCap.level
            } else {
                alert.level
            }
            val isWindRainOrStorm = isWindRainOrStormPhenomenon(alert.phenomenon) ||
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
            cap.id !in matchedCapIds && primaryOfficial.none { isSamePhenomenonFamily(cap.phenomenon, it.phenomenon) }
        }
        return VigilanceFetchResult.Success(enriched + unmatchedCap)
    }

    /**
     * Queries the official Météo-France Departmental Vigilance dataset (`weatherref-france-vigilance-meteo-departement`)
     * for exact `J` (today) and `J1` (tomorrow) departmental vigilance colors and validity windows.
     */
    private suspend fun fetchFromMeteoFranceOpenData(
        deptCode: String,
        deptName: String,
        cityName: String,
        liveStormName: String?,
        forceRefresh: Boolean = false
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
            if (forceRefresh) {
                reqBuilder.cacheControl(okhttp3.CacheControl.FORCE_NETWORK)
            }
            val request = reqBuilder.build()

            val call = NetworkClient.okHttpClient.newCall(request)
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

    private const val MAX_OPENDATA_PRODUCT_AGE_MS = 48L * 60L * 60L * 1000L // 48 hours

    private fun isOpenDataSoftPayloadStale(
        records: org.json.JSONArray,
        deptCode: String,
        nowMillis: Long
    ): Boolean {
        val coastalDomain = "${deptCode}10"
        var matchingCount = 0
        var withEndTimeCount = 0
        var expiredCount = 0
        var withProductTimeCount = 0
        var freshProductTimeCount = 0

        for (i in 0 until records.length()) {
            val rec = records.optJSONObject(i) ?: continue
            val domain = rec.optString("domain_id")
            if (!domain.equals(deptCode, ignoreCase = true) && !domain.equals(coastalDomain, ignoreCase = true)) {
                continue
            }
            matchingCount++

            val productIso = if (rec.isNull("product_datetime")) null else {
                rec.optString("product_datetime", "").takeUnless { it.isBlank() || it.equals("null", ignoreCase = true) }
            }
            val productMs = parseIsoTimestampToEpochMillis(productIso)
            if (productMs != null) {
                withProductTimeCount++
                if (nowMillis - productMs <= MAX_OPENDATA_PRODUCT_AGE_MS) {
                    freshProductTimeCount++
                }
            }

            val endIso = if (rec.isNull("end_time")) null else {
                rec.optString("end_time", "").takeUnless { it.isBlank() || it.equals("null", ignoreCase = true) }
            }
            val endMs = parseIsoTimestampToEpochMillis(endIso)
            if (endMs != null) {
                withEndTimeCount++
                if (endMs < nowMillis) {
                    expiredCount++
                }
            }
        }

        if (matchingCount == 0) return false
        val allProductTimesStale = withProductTimeCount > 0 && freshProductTimeCount == 0
        val allEndTimesExpired = withEndTimeCount > 0 && expiredCount == withEndTimeCount
        return allProductTimesStale || allEndTimesExpired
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
            if (isOpenDataSoftPayloadStale(records, deptCode, nowMillis)) {
                return VigilanceFetchResult.Failure
            }
            VigilanceFetchResult.Success(
                parseMeteoFranceOpenDataJson(jsonStr, deptCode, deptName, cityName, liveStormName, nowMillis)
            )
        } catch (_: Exception) {
            VigilanceFetchResult.Failure
        }
    }

    internal fun parseMeteoFranceOpenDataJson(
        jsonStr: String,
        deptCode: String,
        deptName: String,
        cityName: String,
        liveStormName: String?,
        nowMillis: Long? = System.currentTimeMillis()
    ): List<WeatherAlert> {
        val results = mutableListOf<WeatherAlert>()
        val coastalDomain = "${deptCode}10"
        try {
            val root = JSONObject(jsonStr)
            val records = root.optJSONArray("results") ?: return emptyList()
            val areaDisplay = if (deptName.isNotBlank()) "$deptName ($deptCode)" else AppStrings.tr("Département $deptCode", "Department $deptCode")

            // Group records by phenomenon_id and keep the highest color_id (> 1) across J and J1
            data class PhenomenonRecord(
                val phenomId: String,
                val maxColorId: Int,
                val hasToday: Boolean,
                val hasTomorrow: Boolean,
                val beginIso: String?,
                val endIso: String?
            )

            val byPhenom = LinkedHashMap<String, PhenomenonRecord>()
            for (i in 0 until records.length()) {
                val rec = records.optJSONObject(i) ?: continue
                val domain = rec.optString("domain_id")
                if (!domain.equals(deptCode, ignoreCase = true) && !domain.equals(coastalDomain, ignoreCase = true)) continue
                val colorId = rec.optInt("color_id", 1)
                if (colorId <= 1) continue // 1 = Vert

                val phenomId = rec.optInt("phenomenon_id", 0).toString()
                val echeance = if (rec.isNull("echeance")) "J" else rec.optString("echeance", "J")
                val beginIso = if (rec.isNull("begin_time")) null else {
                    rec.optString("begin_time", "").takeUnless { it.isBlank() || it.equals("null", ignoreCase = true) }
                }
                val endIso = if (rec.isNull("end_time")) null else {
                    rec.optString("end_time", "").takeUnless { it.isBlank() || it.equals("null", ignoreCase = true) }
                }
                val endMs = parseIsoTimestampToEpochMillis(endIso)
                if (nowMillis != null && endMs != null && endMs < nowMillis) {
                    continue
                }

                val existing = byPhenom[phenomId]
                if (existing == null) {
                    byPhenom[phenomId] = PhenomenonRecord(
                        phenomId = phenomId,
                        maxColorId = colorId,
                        hasToday = echeance.equals("J", ignoreCase = true),
                        hasTomorrow = echeance.equals("J1", ignoreCase = true),
                        beginIso = beginIso,
                        endIso = endIso
                    )
                } else {
                    val earlierBegin = pickEarlierIso(existing.beginIso, beginIso)
                    val laterEnd = pickLaterIso(existing.endIso, endIso)
                    byPhenom[phenomId] = existing.copy(
                        maxColorId = maxOf(existing.maxColorId, colorId),
                        hasToday = existing.hasToday || echeance.equals("J", ignoreCase = true),
                        hasTomorrow = existing.hasTomorrow || echeance.equals("J1", ignoreCase = true),
                        beginIso = earlierBegin,
                        endIso = laterEnd
                    )
                }
            }

            for ((phenomId, rec) in byPhenom) {
                val level = mapMfColorIdToVigilanceLevel(rec.maxColorId)
                val phenomenonTitle = mapMfPhenomenonIdToName(phenomId)
                val isWindRainOrStorm = phenomId in listOf("1", "2", "3", "9")
                val eventBadge = if (isWindRainOrStorm) liveStormName else null
                val windowLabel = formatOfficialValidityWindow(rec.beginIso, rec.endIso, rec.hasToday, rec.hasTomorrow)
                val areaWithCity = formatAreaWithOptionalCity(areaDisplay, cityName)
                val levelTitle = vigilanceLevelTitle(level)
                val timeSpanLabel = when {
                    rec.hasToday && rec.hasTomorrow -> AppStrings.tr("Aujourd'hui & Demain", "Today & Tomorrow")
                    rec.hasTomorrow && !rec.hasToday -> AppStrings.tr("Demain", "Tomorrow")
                    else -> AppStrings.tr("Aujourd'hui", "Today")
                }

                val desc = polishAlertSentence(
                    buildString {
                        if (!eventBadge.isNullOrBlank()) {
                            append("$eventBadge — ")
                        }
                        if (AppStrings.isEn) {
                            append("Météo-France $levelTitle for \"$phenomenonTitle\" active in $areaWithCity")
                            if (windowLabel.isNotBlank()) {
                                append(" (official window: $windowLabel)")
                            }
                            append(
                                when (level) {
                                    VigilanceLevel.ROUGE -> ". Major danger: stay indoors and follow official authority instructions."
                                    VigilanceLevel.ORANGE -> ". Dangerous weather: limit travel and follow safety guidance."
                                    else -> ". Stay attentive if engaging in weather-sensitive outdoor activities."
                                }
                            )
                        } else {
                            append("$levelTitle Météo-France « $phenomenonTitle » en vigueur sur le département $areaWithCity")
                            if (windowLabel.isNotBlank()) {
                                append(" (créneau officiel : $windowLabel)")
                            }
                            append(
                                when (level) {
                                    VigilanceLevel.ROUGE -> ". Danger majeur : restez impérativement à l'abri et suivez les consignes des autorités."
                                    VigilanceLevel.ORANGE -> ". Phénomène dangereux : limitez vos déplacements et suivez les consignes de sécurité."
                                    else -> ". Soyez attentif si vous pratiquez des activités sensibles au risque météorologique."
                                }
                            )
                        }
                    }
                )

                results.add(
                    WeatherAlert(
                        id = "mf_opendata_${deptCode}_$phenomId",
                        level = level,
                        phenomenon = phenomenonTitle,
                        description = desc,
                        timeSpan = timeSpanLabel,
                        recommendations = getOfficialRecommendationsForPhenomenon(phenomenonTitle, level, cityName),
                        eventName = eventBadge,
                        sourceLabel = if (AppStrings.isEn) "Météo-France Official Warning ($deptCode)" else "Météo-France Vigilance Officielle ($deptCode)",
                        metricBadge = windowLabel.takeIf { it.isNotBlank() }
                    )
                )
            }
        } catch (_: Exception) {}
        return results
    }

    private fun pickEarlierIso(a: String?, b: String?): String? {
        if (a == null) return b
        if (b == null) return a
        val ta = parseIsoTimestampToEpochMillis(a) ?: return a
        val tb = parseIsoTimestampToEpochMillis(b) ?: return a
        return if (tb < ta) b else a
    }

    private fun pickLaterIso(a: String?, b: String?): String? {
        if (a == null) return b
        if (b == null) return a
        val ta = parseIsoTimestampToEpochMillis(a) ?: return a
        val tb = parseIsoTimestampToEpochMillis(b) ?: return a
        return if (tb > ta) b else a
    }

    private fun formatOfficialValidityWindow(
        beginIso: String?,
        endIso: String?,
        hasToday: Boolean,
        hasTomorrow: Boolean
    ): String {
        val startHour = parseIsoUtcToParisHour(beginIso)
        val endHour = parseIsoUtcToParisHour(endIso)
        val dayPrefix = when {
            hasToday && hasTomorrow -> AppStrings.tr("Aujourd'hui & Demain", "Today & Tomorrow")
            hasTomorrow && !hasToday -> AppStrings.tr("Demain", "Tomorrow")
            else -> AppStrings.tr("Aujourd'hui", "Today")
        }
        return if (startHour != null && endHour != null) {
            if (startHour == endHour) "$dayPrefix (${AppStrings.tr("toute la journée", "all day")})" else "$dayPrefix ($startHour–$endHour)"
        } else {
            dayPrefix
        }
    }

    /**
     * Parses ISO-8601 timestamps honoring explicit offsets (`Z`, `+01:00`, `+02:00`, `+0100`, etc.)
     * without stripping the timezone offset to UTC.
     */
    private fun parseIsoTimestampToEpochMillis(iso: String?): Long? {
        if (iso.isNullOrBlank()) return null
        return try {
            val trimmed = iso.trim()
            val tzOffsetMs: Long
            val baseDateTime: String
            when {
                trimmed.endsWith("Z", ignoreCase = true) -> {
                    tzOffsetMs = 0L
                    baseDateTime = trimmed.dropLast(1)
                }
                else -> {
                    val tzMatch = ISO_TZ_OFFSET_REGEX.find(trimmed)
                    if (tzMatch != null) {
                        val sign = if (tzMatch.groupValues[1] == "-") -1L else 1L
                        val hours = tzMatch.groupValues[2].toLongOrNull() ?: 0L
                        val mins = tzMatch.groupValues[3].toLongOrNull() ?: 0L
                        tzOffsetMs = sign * (hours * 3_600_000L + mins * 60_000L)
                        baseDateTime = trimmed.substring(0, tzMatch.range.first)
                    } else {
                        tzOffsetMs = 0L
                        baseDateTime = trimmed
                    }
                }
            }
            // Strip optional fractional seconds (e.g. .000)
            val noMillis = baseDateTime.substringBefore(".")
            val pattern = if (noMillis.length == 16) "yyyy-MM-dd'T'HH:mm" else "yyyy-MM-dd'T'HH:mm:ss"
            val sdf = SimpleDateFormat(pattern, Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            val parsedUtcMs = sdf.parse(noMillis)?.time ?: return null
            // Subtract explicit offset to obtain true UTC epoch ms (e.g. 14:00+02:00 == 12:00Z)
            parsedUtcMs - tzOffsetMs
        } catch (_: Exception) {
            null
        }
    }

    private fun parseIsoUtcToParisHour(iso: String?): String? {
        val epochMs = parseIsoTimestampToEpochMillis(iso) ?: return null
        return try {
            val pattern = if (AppStrings.isEn) "HH:00" else "HH'h'"
            val out = SimpleDateFormat(pattern, AppStrings.locale).apply {
                timeZone = TimeZone.getTimeZone("Europe/Paris")
            }
            out.format(java.util.Date(epochMs))
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Parses EUMETNET / MeteoAlarm CAP Atom Feed for France (`feeds.meteoalarm.org/feeds/meteoalarm-legacy-atom-france`),
     * which syndicates Météo-France (`vigilance@meteo.fr`) active departmental warnings in real time.
     */
    private suspend fun fetchFromMeteoAlarmFranceCapFeed(
        deptCode: String,
        deptName: String,
        cityName: String,
        liveStormName: String? = null,
        forceRefresh: Boolean = false
    ): VigilanceFetchResult {
        return try {
            val now = System.currentTimeMillis()
            val minTtlMs = if (forceRefresh) 5_000L else CACHE_VALIDITY_MS
            val cachedXml = cachedMeteoAlarmXml
            val xmlContent = if (cachedXml != null && (now - cachedXml.first) < minTtlMs) {
                cachedXml.second
            } else {
                meteoAlarmMutex.withLock {
                    val recheckNow = System.currentTimeMillis()
                    val recheck = cachedMeteoAlarmXml
                    if (recheck != null && (recheckNow - recheck.first) < minTtlMs) {
                        recheck.second
                    } else {
                        val reqBuilder = Request.Builder()
                            .url(METEOALARM_FRANCE_FEED_URL)
                            .header("Accept", "application/atom+xml, application/xml, text/xml")
                        if (forceRefresh) {
                            reqBuilder.cacheControl(okhttp3.CacheControl.FORCE_NETWORK)
                        }
                        val call = NetworkClient.okHttpClient.newCall(reqBuilder.build())
                        val fetchedXml = with(NetworkClient) { call.awaitResponse() }.use { resp ->
                            if (resp.isSuccessful) NetworkClient.readResponseBodyBounded(resp, MAX_VIGILANCE_BODY_BYTES) else null
                        }
                        if (!fetchedXml.isNullOrBlank()) {
                            cachedMeteoAlarmXml = recheckNow to fetchedXml
                        }
                        fetchedXml ?: recheck?.second
                    }
                }
            } ?: return VigilanceFetchResult.Failure

            VigilanceFetchResult.Success(
                parseMeteoAlarmFranceAtomXml(xmlContent, deptCode, deptName, cityName, liveStormName)
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            VigilanceFetchResult.Failure
        }
    }

    internal fun parseMeteoAlarmFranceAtomXml(
        xml: String,
        deptCode: String,
        deptName: String,
        cityName: String,
        liveStormName: String? = null,
        nowMillis: Long = System.currentTimeMillis()
    ): List<WeatherAlert> {
        val alerts = mutableListOf<WeatherAlert>()
        val normTargetDept = normalizeText(deptName)
        if (normTargetDept.isBlank() && deptCode.isBlank()) return emptyList()
        val seenCapIds = HashSet<String>()
        val parisDateFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = TimeZone.getTimeZone("Europe/Paris") }
        val tomorrowIsoDate = parisDateFmt.format(java.util.Date(nowMillis + 24L * 3600_000L))

        try {
            val factory = XmlPullParserFactory.newInstance()
            factory.isNamespaceAware = false
            try {
                factory.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false)
            } catch (_: Exception) {
                // Ignore if platform XmlPullParser implementation does not support disabling DOCDECL
            }
            val parser = factory.newPullParser()
            parser.setInput(StringReader(xml))

            var inEntry = false
            val entryIdBuf = StringBuilder()
            val titleBuf = StringBuilder()
            val summaryBuf = StringBuilder()
            val areaDescBuf = StringBuilder()
            val eventBuf = StringBuilder()
            val onsetIsoBuf = StringBuilder()
            val expiresIsoBuf = StringBuilder()
            val statusBuf = StringBuilder()
            val msgTypeBuf = StringBuilder()
            val awarenessLevelBuf = StringBuilder()
            val awarenessTypeBuf = StringBuilder()
            val paramNameBuf = StringBuilder()
            val paramValueBuf = StringBuilder()
            var currentTag = ""

            var eventType = parser.eventType
            while (eventType != XmlPullParser.END_DOCUMENT) {
                when (eventType) {
                    XmlPullParser.START_TAG -> {
                        currentTag = parser.name.substringAfter(':')
                        if (currentTag.equals("entry", ignoreCase = true)) {
                            inEntry = true
                            entryIdBuf.setLength(0)
                            titleBuf.setLength(0)
                            summaryBuf.setLength(0)
                            areaDescBuf.setLength(0)
                            eventBuf.setLength(0)
                            onsetIsoBuf.setLength(0)
                            expiresIsoBuf.setLength(0)
                            statusBuf.setLength(0)
                            msgTypeBuf.setLength(0)
                            awarenessLevelBuf.setLength(0)
                            awarenessTypeBuf.setLength(0)
                            paramNameBuf.setLength(0)
                            paramValueBuf.setLength(0)
                        } else if (inEntry && currentTag.equals("parameter", ignoreCase = true)) {
                            paramNameBuf.setLength(0)
                            paramValueBuf.setLength(0)
                        } else if (inEntry && currentTag.equals("valueName", ignoreCase = true)) {
                            paramNameBuf.setLength(0)
                        } else if (inEntry && currentTag.equals("value", ignoreCase = true)) {
                            paramValueBuf.setLength(0)
                        }
                    }
                    XmlPullParser.TEXT -> {
                        if (inEntry) {
                            val text = parser.text
                            if (!text.isNullOrEmpty()) {
                                when (currentTag.lowercase(Locale.ROOT)) {
                                    "id", "identifier" -> entryIdBuf.append(text)
                                    "title" -> titleBuf.append(text)
                                    "summary", "description" -> summaryBuf.append(text)
                                    "areadesc" -> areaDescBuf.append(text)
                                    "event" -> eventBuf.append(text)
                                    "onset", "effective" -> if (onsetIsoBuf.isEmpty()) onsetIsoBuf.append(text)
                                    "expires" -> expiresIsoBuf.append(text)
                                    "status" -> statusBuf.append(text)
                                    "msgtype", "message_type" -> msgTypeBuf.append(text)
                                    "valuename" -> paramNameBuf.append(text)
                                    "value" -> paramValueBuf.append(text)
                                }
                            }
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        val endTag = parser.name.substringAfter(':')
                        if (inEntry) {
                            when {
                                endTag.equals("value", ignoreCase = true) -> {
                                    val pName = paramNameBuf.toString().trim()
                                    val pVal = paramValueBuf.toString().trim()
                                    if (pName.contains("awareness_level", ignoreCase = true)) {
                                        awarenessLevelBuf.append(pVal)
                                    } else if (pName.contains("awareness_type", ignoreCase = true)) {
                                        awarenessTypeBuf.append(pVal)
                                    }
                                    paramValueBuf.setLength(0)
                                }
                                endTag.equals("parameter", ignoreCase = true) -> {
                                    paramNameBuf.setLength(0)
                                    paramValueBuf.setLength(0)
                                }
                                endTag.equals("entry", ignoreCase = true) -> {
                                    inEntry = false
                                    val entryId = entryIdBuf.toString().trim()
                                    val title = titleBuf.toString().trim()
                                    val summary = summaryBuf.toString().trim()
                                    val areaDesc = areaDescBuf.toString().trim()
                                    val event = eventBuf.toString().trim()
                                    val onsetIso = onsetIsoBuf.toString().trim()
                                    val expiresIso = expiresIsoBuf.toString().trim()
                                    val status = statusBuf.toString().trim()
                                    val msgType = msgTypeBuf.toString().trim()
                                    val awarenessLevel = awarenessLevelBuf.toString().trim()
                                    val awarenessType = awarenessTypeBuf.toString().trim()

                                    val isCancelledOrNonActual = msgType.equals("Cancel", ignoreCase = true) ||
                                        msgType.equals("Error", ignoreCase = true) ||
                                        status.equals("Test", ignoreCase = true) ||
                                        status.equals("Exercise", ignoreCase = true) ||
                                        status.equals("Draft", ignoreCase = true)

                                    // Strict exact match on <cap:areaDesc> so "Oise" (60) NEVER matches "Val-d'Oise" (95)
                                    val normAreaDesc = normalizeText(areaDesc)
                                    val matchesDept = (normTargetDept.isNotBlank() && normAreaDesc == normTargetDept) ||
                                        normAreaDesc == deptCode.lowercase(Locale.ROOT) ||
                                        normAreaDesc == "${deptCode}10".lowercase(Locale.ROOT)

                                    val isExpired = isCapEntryExpired(expiresIso, nowMillis)
                                    val isDuplicateEntryId = entryId.isNotEmpty() && !seenCapIds.add(entryId)

                                    if (!isCancelledOrNonActual && !isDuplicateEntryId && matchesDept && !isExpired) {
                                        val level = parseCapAwarenessLevel(awarenessLevel, title, summary, event)
                                        if (level != VigilanceLevel.VERT) {
                                            val phenomLocalized = translateCapEventToFrench(event, awarenessType, title)
                                            val isWindRainOrStorm = isWindRainOrStormPhenomenon(phenomLocalized)
                                            val namedStorm = extractNamedStormOrTornado("$title $summary $event")
                                                ?: (if (isWindRainOrStorm) liveStormName else null)
                                            val cleanSummary = polishAlertSentence(summary)
                                            val areaLabel = if (deptName.isNotBlank()) "$deptName ($deptCode)" else cityName
                                            val finalDesc = if (!AppStrings.isEn && cleanSummary.length >= 25 && !isLikelyEnglishCapSummary(cleanSummary)) {
                                                cleanSummary
                                            } else {
                                                buildOfficialMfDescription(phenomLocalized, level, areaLabel, cityName, namedStorm, null)
                                            }
                                            val onsetMs = parseIsoTimestampToEpochMillis(onsetIso)
                                            val timeSpanLabel = if (onsetMs != null && parisDateFmt.format(java.util.Date(onsetMs)) >= tomorrowIsoDate) {
                                                AppStrings.tr("Demain", "Tomorrow")
                                            } else {
                                                AppStrings.tr("Aujourd'hui", "Today")
                                            }

                                            alerts.add(
                                                WeatherAlert(
                                                    id = "cap_${deptCode}_${normalizeText(phenomLocalized).replace(' ', '_')}_${level.name}",
                                                    level = level,
                                                    phenomenon = phenomLocalized,
                                                    description = finalDesc,
                                                    timeSpan = timeSpanLabel,
                                                    recommendations = getOfficialRecommendationsForPhenomenon(phenomLocalized, level, cityName),
                                                    eventName = namedStorm,
                                                    sourceLabel = if (AppStrings.isEn) "Météo-France • Official CAP Feed" else "Météo-France • Flux CAP Officiel"
                                                )
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        currentTag = ""
                    }
                }
                eventType = parser.next()
            }
        } catch (_: Exception) {}

        return alerts.distinctBy { "${it.phenomenon}_${it.level.name}" }
    }

    private fun isCapEntryExpired(expiresIso: String, nowMillis: Long): Boolean {
        val expMs = parseIsoTimestampToEpochMillis(expiresIso) ?: return false
        return expMs < nowMillis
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
        daily: List<DailyForecast>,
        aqi: AirQuality,
        remoteAlerts: List<WeatherAlert>
    ): List<WeatherAlert> {
        val alerts = mutableListOf<WeatherAlert>()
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
        val todayDaily = daily.firstOrNull()
        val tomorrowDaily = daily.getOrNull(1)
        val firstIsoDate = slice28.firstOrNull()?.timeFormatted?.substringBefore("T")

        // Find upcoming peak wind gusts & timing over next 28h (strictly non-elapsed slots)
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

        // Only attach a named storm if it came directly from an official Météo-France / MeteoAlarm bulletin
        val remoteNamedStorm = remoteAlerts.firstNotNullOfOrNull { it.eventName }
        val resolvedStormName = resolveActiveStormOrTornadoName(
            maxGustKmh = maxGust24h,
            surfacePressureHpa = current.surfacePressure,
            hasThunderstorm = slice28.any { it.weatherCode in listOf(95, 96, 99) } || current.weatherCode in listOf(95, 96, 99),
            deptCode = deptCode,
            remoteEventName = remoteNamedStorm
        )

        val officialWindAlert = remoteAlerts.firstOrNull {
            it.phenomenon.contains("Vent", ignoreCase = true) || it.phenomenon.contains("Wind", ignoreCase = true)
        }

        // =========================================================================
        // 1. VENT VIOLENT (Seuils de rafales prévisionnels)
        // =========================================================================
        val windPhenom = AppStrings.tr("Vent violent", "Severe Wind")
        if (maxGust24h >= 120.0) {
            val stormTag = resolvedStormName ?: AppStrings.tr("Tempête majeure", "Major storm")
            alerts.add(
                WeatherAlert(
                    id = "mf_vent_rouge",
                    level = VigilanceLevel.ROUGE,
                    phenomenon = windPhenom,
                    description = if (AppStrings.isEn) {
                        "Extreme storm threshold ($stormTag): very violent gusts reaching ${maxGust24h.roundToInt()} km/h expected $peakGustHourLabel in $areaLabel (pressure ${current.surfacePressure.roundToInt()} hPa)."
                    } else {
                        "Seuil tempête extrême ($stormTag) : rafales très violentes atteignant ${maxGust24h.roundToInt()} km/h prévues $peakGustHourLabel sur $areaLabel (pression ${current.surfacePressure.roundToInt()} hPa)."
                    },
                    timeSpan = gustTimeSpan,
                    recommendations = getOfficialRecommendationsForPhenomenon(windPhenom, VigilanceLevel.ROUGE, cityName),
                    eventName = stormTag,
                    sourceLabel = modelSourceTag,
                    metricBadge = AppStrings.tr("Rafales ${maxGust24h.roundToInt()} km/h", "Gusts ${maxGust24h.roundToInt()} km/h")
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
                        "Strong wind warning ($stormTag): heavy gusts up to ${maxGust24h.roundToInt()} km/h expected $peakGustHourLabel in $areaLabel."
                    } else {
                        "Alerte vent fort ($stormTag) : fortes rafales jusqu'à ${maxGust24h.roundToInt()} km/h prévues $peakGustHourLabel sur le secteur $areaLabel."
                    },
                    timeSpan = gustTimeSpan,
                    recommendations = getOfficialRecommendationsForPhenomenon(windPhenom, VigilanceLevel.ORANGE, cityName),
                    eventName = stormTag,
                    sourceLabel = modelSourceTag,
                    metricBadge = AppStrings.tr("Rafales ${maxGust24h.roundToInt()} km/h", "Gusts ${maxGust24h.roundToInt()} km/h")
                )
            )
        } else if (maxGust24h >= 62.0 || (officialWindAlert != null && maxGust24h >= 55.0)) {
            val windYellowDesc = if (AppStrings.isEn) {
                if (resolvedStormName != null) {
                    "$resolvedStormName: strong gusts reaching ${maxGust24h.roundToInt()} km/h expected $peakGustHourLabel in $areaLabel. Watch for falling branches and wind-sensitive objects."
                } else {
                    "Strong gusts reaching ${maxGust24h.roundToInt()} km/h expected $peakGustHourLabel in $areaLabel. Watch for falling branches and wind-sensitive objects."
                }
            } else {
                if (resolvedStormName != null) {
                    "$resolvedStormName : rafales soutenues atteignant ${maxGust24h.roundToInt()} km/h prévues $peakGustHourLabel sur $areaLabel. Attention aux chutes de branches et aux objets sensibles au vent."
                } else {
                    "Rafales soutenues atteignant ${maxGust24h.roundToInt()} km/h prévues $peakGustHourLabel sur $areaLabel. Attention aux chutes de branches et aux objets sensibles au vent."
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
                    metricBadge = AppStrings.tr("Rafales ${maxGust24h.roundToInt()} km/h", "Gusts ${maxGust24h.roundToInt()} km/h")
                )
            )
        }

        // =========================================================================
        // 2. ORAGES & RAFALES SOUS GRAINS (WMO 95 / 96 / 99)
        // =========================================================================
        val stormHours = slice24.filter { it.weatherCode in listOf(95, 96, 99) }
        val hasThunderstorm = stormHours.isNotEmpty() || current.weatherCode in listOf(95, 96, 99)
        val hasHailOrSevereStorm = slice24.any { it.weatherCode in listOf(96, 99) } || current.weatherCode in listOf(96, 99)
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
                    "Significant thunderstorm activity expected in $areaLabel from $firstStormHour with strong convective gusts (up to ${maxGust24h.roundToInt()} km/h) and hail risk."
                } else {
                    "Thunderstorm activity expected in $areaLabel (from $firstStormHour) with locally heavy showers, lightning, and squalls (${maxGust24h.roundToInt()} km/h)."
                }
            } else {
                if (isSevereGustyStorm) {
                    "Activité orageuse marquée prévue sur $areaLabel dès $firstStormHour avec fortes rafales sous grains (jusqu'à ${maxGust24h.roundToInt()} km/h) et risque de grêle."
                } else {
                    "Activité orageuse prévue sur $areaLabel (dès $firstStormHour) avec averses localement intenses, activité électrique et bourrasques (${maxGust24h.roundToInt()} km/h)."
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
                    }
                )
            )
        }

        // =========================================================================
        // 3. PLUIE-INONDATION (Seuils horaires & cumul 24h prévisionnels)
        // =========================================================================
        val peakRainEntry = slice24.maxByOrNull { it.precipitationAmount }
        val maxRainHourMm = maxOf(current.precipitation, peakRainEntry?.precipitationAmount ?: 0.0)
        // Sum strictly over the upcoming 24h forecast window (never include elapsed morning rain)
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

        // =========================================================================
        // 4. NEIGE-VERGLAS (Seuils hivernaux prévisionnels)
        // =========================================================================
        val snowOrFreezingHours = slice24.filter {
            it.weatherCode in listOf(56, 57, 66, 67, 71, 73, 75, 77, 85, 86) ||
                (it.temperature <= 0.5 && (it.precipitationAmount >= 0.2 || it.precipitationProbability >= 50))
        }
        if (snowOrFreezingHours.isNotEmpty()) {
            val firstFreezeHour = snowOrFreezingHours.first().hourLabel
            val minTemp = slice24.minOfOrNull { it.temperature } ?: current.temperature
            val isHeavySnow = snowOrFreezingHours.any { it.weatherCode in listOf(67, 75, 86) }
            val snowLevel = if (isHeavySnow) VigilanceLevel.ORANGE else VigilanceLevel.JAUNE
            val snowPhenom = AppStrings.tr("Neige-Verglas", "Snow-Ice")
            alerts.add(
                WeatherAlert(
                    id = "mf_neige_verglas",
                    level = snowLevel,
                    phenomenon = snowPhenom,
                    description = if (AppStrings.isEn) {
                        "Slippery winter road conditions in $areaLabel from $firstFreezeHour (low ${String.format(AppStrings.locale, "%.1f", minTemp)}°C). Risk of black ice or snow accumulation on secondary roads."
                    } else {
                        "Conditions hivernales glissantes sur $areaLabel dès $firstFreezeHour (minimale ${String.format(Locale.FRANCE, "%.1f", minTemp)}°C). Risque de verglas ou de tenue neigeuse sur le réseau routier secondaire."
                    },
                    timeSpan = AppStrings.tr("Aujourd'hui", "Today"),
                    recommendations = getOfficialRecommendationsForPhenomenon(snowPhenom, snowLevel, cityName),
                    sourceLabel = modelSourceTag,
                    metricBadge = "Min ${String.format(AppStrings.locale, "%.1f", minTemp)}°C"
                )
            )
        }

        // =========================================================================
        // 5. CANICULE & GRAND FROID (Seuils thermiques prévisionnels)
        // =========================================================================
        val maxTemp24h = maxOf(current.temperature, slice24.maxOfOrNull { it.temperature } ?: current.temperature)
        val minTemp24h = minOf(current.temperature, slice24.minOfOrNull { it.temperature } ?: current.temperature)

        if (maxTemp24h >= 34.0) {
            val heatLevel = if (maxTemp24h >= 37.0 && minTemp24h >= 20.0) VigilanceLevel.ORANGE else VigilanceLevel.JAUNE
            val heatPhenom = AppStrings.tr("Canicule", "Heatwave")
            alerts.add(
                WeatherAlert(
                    id = "mf_canicule",
                    level = heatLevel,
                    phenomenon = heatPhenom,
                    description = if (AppStrings.isEn) {
                        "Extreme heat in $areaLabel with highs reaching ${maxTemp24h.roundToInt()}°C (overnight low ${minTemp24h.roundToInt()}°C)."
                    } else {
                        "Forte chaleur sur $areaLabel avec des maximales atteignant ${maxTemp24h.roundToInt()}°C (minimale nocturne ${minTemp24h.roundToInt()}°C)."
                    },
                    timeSpan = AppStrings.tr("Aujourd'hui", "Today"),
                    recommendations = getOfficialRecommendationsForPhenomenon(heatPhenom, heatLevel, cityName),
                    sourceLabel = modelSourceTag,
                    metricBadge = "Max ${maxTemp24h.roundToInt()}°C"
                )
            )
        } else if (minTemp24h <= -5.0) {
            val coldLevel = if (minTemp24h <= -10.0) VigilanceLevel.ORANGE else VigilanceLevel.JAUNE
            val coldPhenom = AppStrings.tr("Grand Froid", "Extreme Cold")
            alerts.add(
                WeatherAlert(
                    id = "mf_grand_froid",
                    level = coldLevel,
                    phenomenon = coldPhenom,
                    description = if (AppStrings.isEn) {
                        "Bitter cold in $areaLabel with low temperatures dropping to ${minTemp24h.roundToInt()}°C."
                    } else {
                        "Froid vif sur $areaLabel avec une température minimale descendant à ${minTemp24h.roundToInt()}°C."
                    },
                    timeSpan = AppStrings.tr("Aujourd'hui", "Today"),
                    recommendations = getOfficialRecommendationsForPhenomenon(coldPhenom, coldLevel, cityName),
                    sourceLabel = modelSourceTag,
                    metricBadge = "Min ${minTemp24h.roundToInt()}°C"
                )
            )
        }

        // =========================================================================
        // 6. ALERTE QUALITÉ DE L'AIR (Copernicus CAMS via Open-Meteo)
        // =========================================================================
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

    /**
     * Merges official Météo-France bulletins with real-time AROME HD physical alerts,
     * avoiding duplicates on the same phenomenon while preserving the highest vigilance level,
     * official storm/tornado name, and real-time physical metrics (e.g. exact km/h or mm).
     */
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
                isSamePhenomenonFamily(official.phenomenon, phys.phenomenon)
            }
            if (matchingPhysical != null) {
                matchedPhysicalIds.add(matchingPhysical.id)
                val officialPolished = polishAlertSentence(official.description)
                val firstPhysicalSentence = polishAlertSentence(
                    matchingPhysical.description.substringBefore(". ")
                )
                val isPhysicalHigher = matchingPhysical.level.ordinal > official.level.ordinal
                if (isPhysicalHigher) {
                    // Never escalate an official Météo-France bulletin's level with an unofficial model threshold.
                    // Keep the official alert intact at its true level and emit the physical alert separately.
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
                        !UNIT_METRIC_REGEX.containsMatchIn(officialPolished) &&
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

    private fun isWindRainOrStormPhenomenon(phenomenon: String): Boolean {
        val norm = normalizeText(phenomenon)
        return norm.contains("vent") ||
            norm.contains("wind") ||
            norm.contains("pluie") ||
            norm.contains("rain") ||
            norm.contains("orage") ||
            norm.contains("thunder") ||
            norm.contains("storm") ||
            norm.contains("tempete") ||
            norm.contains("tornad")
    }

    private fun isSamePhenomenonFamily(a: String, b: String): Boolean {
        val na = normalizeText(a)
        val nb = normalizeText(b)
        if (na == nb) return true
        val isWindA = na.contains("vent") || na.contains("wind") || na.contains("tornad")
        val isWindB = nb.contains("vent") || nb.contains("wind") || nb.contains("tornad")
        if (isWindA && isWindB) return true
        val isRainA = na.contains("pluie") || na.contains("rain") || na.contains("flood") || na.contains("inond") || na.contains("crue")
        val isRainB = nb.contains("pluie") || nb.contains("rain") || nb.contains("flood") || nb.contains("inond") || nb.contains("crue")
        if (isRainA && isRainB) return true
        val isStormA = na.contains("orage") || na.contains("thunder")
        val isStormB = nb.contains("orage") || nb.contains("thunder")
        if (isStormA && isStormB) return true
        val isSnowA = na.contains("neige") || na.contains("verglas") || na.contains("snow") || na.contains("ice")
        val isSnowB = nb.contains("neige") || nb.contains("verglas") || nb.contains("snow") || nb.contains("ice")
        if (isSnowA && isSnowB) return true
        val isHeatA = na.contains("canicule") || na.contains("heat")
        val isHeatB = nb.contains("canicule") || nb.contains("heat")
        if (isHeatA && isHeatB) return true
        val isColdA = na.contains("froid") || na.contains("cold")
        val isColdB = nb.contains("froid") || nb.contains("cold")
        if (isColdA && isColdB) return true
        return false
    }

    /**
     * Extracts official named storms or tornadoes from Météo-France / MeteoAlarm bulletin text
     * (e.g., "Tempête Benjamin", "Tempête Austen", "Tornade EF2 d'Ermont", "Dépression Claudia").
     */
    internal fun extractNamedStormOrTornado(rawText: String): String? {
        if (rawText.isBlank()) return null

        // 1. Check explicit regex match for "Tempête <Nom>", "Tornade <Nom>", "Dépression <Nom>"
        val match = STORM_NAME_REGEX.find(rawText)
        if (match != null) {
            val kindRaw = match.groupValues.getOrNull(1)?.lowercase(Locale.FRANCE).orEmpty()
            val candidateName = match.groupValues.getOrNull(2)?.trim().orEmpty()
            if (candidateName.isNotEmpty() && normalizeText(candidateName) !in FORBIDDEN_STORM_WORDS_NORMALIZED) {
                val prefix = when {
                    kindRaw.contains("tornade") || kindRaw.contains("tornado") || kindRaw.contains("tourbillon") -> AppStrings.tr("Tornade", "Tornado")
                    kindRaw.contains("ouragan") || kindRaw.contains("hurricane") -> AppStrings.tr("Ouragan", "Hurricane")
                    kindRaw.contains("depression") || kindRaw.contains("dépression") -> AppStrings.tr("Dépression", "Depression")
                    else -> AppStrings.tr("Tempête", "Storm")
                }
                return "$prefix $candidateName"
            }
        }

        // Only match explicit named storm/tornado phrases (never bare first names out of context)
        return null
    }

    /**
     * Resolves an official storm or tornado name strictly from Météo-France / MeteoAlarm bulletins,
     * or returns a neutral synoptic weather classification when extreme gusts occur without an official name.
     */
    private fun resolveActiveStormOrTornadoName(
        maxGustKmh: Double,
        surfacePressureHpa: Double,
        hasThunderstorm: Boolean,
        @Suppress("UNUSED_PARAMETER") deptCode: String?,
        remoteEventName: String?
    ): String? {
        if (!remoteEventName.isNullOrBlank()) return remoteEventName

        // Only attach a generic meteorological label if wind gusts reach strong storm thresholds
        if (maxGustKmh < 85.0) return null

        return when {
            maxGustKmh >= 100.0 && surfacePressureHpa <= 995.0 -> AppStrings.tr("Dépression tempétueuse", "Deep windstorm")
            hasThunderstorm && maxGustKmh >= 85.0 -> AppStrings.tr("Front de rafales orageux", "Severe thunderstorm gust front")
            else -> null
        }
    }

    private fun mapMfColorIdToVigilanceLevel(colorId: Int): VigilanceLevel {
        return when (colorId) {
            4 -> VigilanceLevel.ROUGE
            3 -> VigilanceLevel.ORANGE
            2 -> VigilanceLevel.JAUNE
            else -> VigilanceLevel.VERT
        }
    }

    private fun mapMfPhenomenonIdToName(phenomId: String): String {
        return when (phenomId.trim()) {
            "1" -> AppStrings.tr("Vent violent", "Severe Wind")
            "2" -> AppStrings.tr("Pluie-Inondation", "Rain-Flood")
            "3" -> AppStrings.tr("Orages", "Thunderstorms")
            "4" -> AppStrings.tr("Crues", "River Flooding")
            "5" -> AppStrings.tr("Neige-Verglas", "Snow-Ice")
            "6" -> AppStrings.tr("Canicule", "Heatwave")
            "7" -> AppStrings.tr("Grand Froid", "Extreme Cold")
            "8" -> AppStrings.tr("Avalanches", "Avalanches")
            "9" -> AppStrings.tr("Vagues-Submersion", "Coastal Flooding")
            else -> AppStrings.tr("Vigilance Météo", "Weather Warning")
        }
    }

    private fun parseCapAwarenessLevel(
        awarenessLevel: String,
        title: String,
        summary: String,
        event: String = ""
    ): VigilanceLevel {
        // 1. Always trust explicit CAP numeric awareness_level prefix first ("4; red", "3; orange", "2; yellow", "1; green")
        val trimmedLevel = awarenessLevel.trim()
        when {
            trimmedLevel.startsWith("4") -> return VigilanceLevel.ROUGE
            trimmedLevel.startsWith("3") -> return VigilanceLevel.ORANGE
            trimmedLevel.startsWith("2") -> return VigilanceLevel.JAUNE
            trimmedLevel.startsWith("1") -> return VigilanceLevel.VERT
        }

        // 2. Fallback to strict word-boundary matching (never matches "mercredi"/"vendredi"/"redoubler" as "red")
        val blob = "$trimmedLevel $title $event $summary".lowercase(Locale.ROOT)
        return when {
            CAP_RED_WORD_REGEX.containsMatchIn(blob) -> VigilanceLevel.ROUGE
            CAP_ORANGE_WORD_REGEX.containsMatchIn(blob) -> VigilanceLevel.ORANGE
            CAP_YELLOW_WORD_REGEX.containsMatchIn(blob) -> VigilanceLevel.JAUNE
            else -> VigilanceLevel.VERT
        }
    }

    private fun translateCapEventToFrench(
        event: String,
        awarenessType: String,
        title: String
    ): String {
        val typeCode = awarenessType.trim().substringBefore(";").trim()
        when (typeCode) {
            "1" -> return AppStrings.tr("Vent violent", "Severe Wind")
            "2" -> return AppStrings.tr("Neige-Verglas", "Snow-Ice")
            "3" -> return AppStrings.tr("Orages", "Thunderstorms")
            "4" -> return AppStrings.tr("Brouillard dense", "Dense Fog")
            "5" -> return AppStrings.tr("Canicule", "Heatwave")
            "6" -> return AppStrings.tr("Grand Froid", "Extreme Cold")
            "7" -> return AppStrings.tr("Vagues-Submersion", "Coastal Flooding")
            "9" -> return AppStrings.tr("Avalanches", "Avalanches")
            "10" -> return AppStrings.tr("Pluie-Inondation", "Rain-Flood")
            "12" -> return AppStrings.tr("Crues & Inondations", "River & Flash Flooding")
        }

        val blob = "$event $awarenessType $title".lowercase(Locale.ROOT)
        return when {
            blob.contains("tornad") -> AppStrings.tr("Tornade & Vent violent", "Tornado & Severe Wind")
            CAP_WIND_WORD_REGEX.containsMatchIn(blob) -> AppStrings.tr("Vent violent", "Severe Wind")
            CAP_THUNDER_WORD_REGEX.containsMatchIn(blob) -> AppStrings.tr("Orages", "Thunderstorms")
            CAP_RAIN_WORD_REGEX.containsMatchIn(blob) -> AppStrings.tr("Pluie-Inondation", "Rain-Flood")
            blob.contains("flood") || blob.contains("crue") || blob.contains("inond") -> AppStrings.tr("Crues & Inondations", "River & Flash Flooding")
            CAP_SNOW_ICE_WORD_REGEX.containsMatchIn(blob) -> AppStrings.tr("Neige-Verglas", "Snow-Ice")
            CAP_HEAT_WORD_REGEX.containsMatchIn(blob) -> AppStrings.tr("Canicule", "Heatwave")
            CAP_COLD_WORD_REGEX.containsMatchIn(blob) -> AppStrings.tr("Grand Froid", "Extreme Cold")
            blob.contains("coastal") || blob.contains("vague") || blob.contains("submersion") -> AppStrings.tr("Vagues-Submersion", "Coastal Flooding")
            blob.contains("avalanche") -> AppStrings.tr("Avalanches", "Avalanches")
            CAP_FOG_WORD_REGEX.containsMatchIn(blob) -> AppStrings.tr("Brouillard dense", "Dense Fog")
            else -> event.ifBlank { AppStrings.tr("Vigilance Météo-France", "Météo-France Weather Warning") }
        }
    }

    private fun buildOfficialMfDescription(
        phenomenonTitle: String,
        level: VigilanceLevel,
        areaDisplay: String,
        cityName: String,
        eventName: String?,
        bulletinText: String?
    ): String {
        if (!bulletinText.isNullOrBlank()) {
            return polishAlertSentence(bulletinText)
        }
        val levelLabel = vigilanceLevelTitle(level)
        val eventPrefix = if (!eventName.isNullOrBlank()) "$eventName — " else ""
        val areaWithCity = formatAreaWithOptionalCity(areaDisplay, cityName)
        return polishAlertSentence(
            if (AppStrings.isEn) {
                "${eventPrefix}Météo-France $levelLabel for \"$phenomenonTitle\" active in $areaWithCity. Follow hourly updates and safety precautions."
            } else {
                "${eventPrefix}$levelLabel Météo-France pour « $phenomenonTitle » en vigueur sur le secteur $areaWithCity. Suivez l'évolution horaire et respectez les consignes de prudence."
            }
        )
    }

    internal fun getOfficialRecommendationsForPhenomenon(
        phenomenon: String,
        level: VigilanceLevel,
        cityName: String
    ): List<String> {
        val norm = normalizeText(phenomenon)
        val enArea = cityName.trim().ifBlank { "your area" }
        val deCity = formatDePlace(cityName)
        val sectorPlace = if (cityName.isBlank()) "votre secteur" else "le secteur $deCity"
        return when {
            norm.contains("vent") || norm.contains("wind") || norm.contains("tempete") || norm.contains("storm") || norm.contains("tornad") -> {
                if (level == VigilanceLevel.ORANGE || level == VigilanceLevel.ROUGE) {
                    if (AppStrings.isEn) {
                        listOf(
                            "Limit travel and strictly avoid parks, forests, and wooded areas around $enArea (high risk of falling trees and branches).",
                            "Bring indoors or securely anchor wind-sensitive objects (garden furniture, scaffolding, temporary structures).",
                            "Never climb onto rooftops and never touch downed power lines."
                        )
                    } else {
                        listOf(
                            "Limitez vos déplacements et évitez impérativement les parcs, forêts et zones boisées autour $deCity (risque élevé de chutes d'arbres et de branches).",
                            "Mettez à l'abri ou fixez solidement les objets sensibles au vent (mobilier de jardin, échafaudages, grues).",
                            "N'intervenez en aucun cas sur les toitures et ne touchez jamais aux câbles électriques tombés au sol."
                        )
                    }
                } else {
                    if (AppStrings.isEn) {
                        listOf(
                            "Watch out for falling branches and flying debris in $enArea, especially in parks and wooded areas.",
                            "Take extra care against sudden crosswinds when riding a two-wheeler or driving on exposed roads."
                        )
                    } else {
                        listOf(
                            "Prenez garde aux chutes de branches et d'objets sur $sectorPlace, en particulier dans les parcs et zones boisées.",
                            "Soyez vigilant face aux écarts de trajectoire en deux-roues ou en véhicule sur les axes exposés."
                        )
                    }
                }
            }
            norm.contains("orage") || norm.contains("thunder") -> if (AppStrings.isEn) {
                listOf(
                    "As the storm approaches, secure belongings exposed to wind or hail and avoid unnecessary travel.",
                    "Never shelter under an isolated tree or carry an umbrella in open terrain around $enArea.",
                    "Avoid using wired phones or plugged-in electrical appliances during nearby lightning strikes."
                )
            } else {
                listOf(
                    "À l'approche de l'orage, mettez en sécurité vos biens exposés au vent ou à la grêle et évitez les déplacements.",
                    "Ne vous abritez jamais sous un arbre isolé ou sous un parapluie en zone dégagée autour $deCity.",
                    "Évitez d'utiliser le téléphone filaire et les appareils électriques branchés pendant les impacts de foudre proches."
                )
            }
            norm.contains("pluie") || norm.contains("rain") || norm.contains("crue") || norm.contains("inond") || norm.contains("flood") -> if (AppStrings.isEn) {
                listOf(
                    "Never enter, on foot or by car, a flooded road or underpass around $enArea.",
                    "Slow down, increase braking distance, and monitor rising local rivers and streams.",
                    "In flood-prone areas, move valuables and important documents out of basements and ground floors."
                )
            } else {
                listOf(
                    "Ne vous engagez en aucun cas, à pied ou en voiture, sur une voie immergée ou un passage souterrain autour $deCity.",
                    "Réduisez votre vitesse, augmentez les distances de sécurité et surveillez la montée des cours d'eau.",
                    "Dans les zones inondables, mettez hors d'eau les biens et documents situés en sous-sol."
                )
            }
            norm.contains("neige") || norm.contains("verglas") || norm.contains("snow") || norm.contains("ice") -> if (AppStrings.isEn) {
                listOf(
                    "Exercise extreme caution if you must travel around $enArea.",
                    "Plan your route in advance, equip your vehicle for winter conditions, and obey road closures and detours."
                )
            } else {
                listOf(
                    "Soyez très prudent et vigilant si vous devez absolument vous déplacer autour $deCity.",
                    "Préparez votre itinéraire, équipez votre véhicule et respectez les restrictions de circulation et déviations."
                )
            }
            norm.contains("canicule") || norm.contains("heat") -> if (AppStrings.isEn) {
                listOf(
                    "Drink water regularly without waiting to feel thirsty and keep your home cool.",
                    "Avoid outdoor activity and intense exertion during the hottest hours (11:00–17:00) and check on vulnerable relatives."
                )
            } else {
                listOf(
                    "Buvez régulièrement de l'eau sans attendre d'avoir soif et maintenez votre logement frais.",
                    "Évitez les sorties et efforts physiques aux heures les plus chaudes (11h–17h) et prenez des nouvelles de vos proches vulnérables."
                )
            }
            norm.contains("froid") || norm.contains("cold") -> if (AppStrings.isEn) {
                listOf(
                    "Cover your extremities well and limit intense outdoor physical exertion in severe cold.",
                    "Ensure proper ventilation when using supplemental heating appliances (carbon monoxide risk)."
                )
            } else {
                listOf(
                    "Couvrez-vous particulièrement les extrémités et limitez les efforts physiques intenses en extérieur par grand froid.",
                    "Assurez-vous de la bonne ventilation de vos appareils de chauffage d'appoint (risque de monoxyde de carbone)."
                )
            }
            norm.contains("vague") || norm.contains("submersion") || norm.contains("coastal") || norm.contains("wave") -> if (AppStrings.isEn) {
                listOf(
                    "Stay well away from coastlines, seawalls, piers, and estuaries exposed to heavy waves.",
                    "Avoid going out to sea or water sports and watch rising tide levels."
                )
            } else {
                listOf(
                    "Tenez-vous éloigné des côtes, digues, jetées et estuaires exposés aux fortes vagues.",
                    "Évitez toute sortie en mer ou activité nautique et surveillez la montée de la marée."
                )
            }
            norm.contains("avalanche") -> if (AppStrings.isEn) {
                listOf(
                    "Stay off-piste and strictly obey ski area closures and ski patrol instructions.",
                    "Check the official avalanche bulletin before any mountain travel."
                )
            } else {
                listOf(
                    "Ne pratiquez pas le hors-piste et respectez strictement les fermetures de domaines et consignes des pisteurs.",
                    "Consultez le Bulletin d'Estimation du Risque d'Avalanche (BERA) avant tout déplacement en montagne."
                )
            }
            norm.contains("brouillard") || norm.contains("fog") -> if (AppStrings.isEn) {
                listOf(
                    "Slow down significantly, turn on dipped headlights and fog lights, and increase following distances.",
                    "Avoid overtaking on secondary roads around $enArea while visibility remains reduced."
                )
            } else {
                listOf(
                    "Réduisez nettement votre vitesse, allumez vos feux de croisement et de brouillard et augmentez les distances de sécurité.",
                    "Évitez les dépassements sur le réseau secondaire autour $deCity tant que la visibilité reste réduite."
                )
            }
            else -> if (AppStrings.isEn) {
                listOf(
                    "Stay updated on how weather conditions evolve in $enArea.",
                    "Adapt your travel and outdoor activities to the forecast conditions."
                )
            } else {
                listOf(
                    "Tenez-vous informé de l'évolution de la situation météorologique sur $sectorPlace.",
                    "Adaptez vos déplacements et vos activités extérieures aux conditions annoncées."
                )
            }
        }
    }

    private fun normalizeText(input: String): String {
        if (input.isBlank()) return ""
        val decomposed = Normalizer.normalize(input.trim(), Normalizer.Form.NFD)
        return DIACRITICS_REGEX.replace(decomposed, "")
            .lowercase(Locale.FRANCE)
            .replace('-', ' ')
            .replace('\'', ' ')
            .replace('’', ' ')
            .replace(MULTI_SPACE_REGEX, " ")
            .trim()
    }
}
