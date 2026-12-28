package fr.meteomeru.app.data.api

import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.data.repository.InFlightRequestDeduplicator
import fr.meteomeru.app.util.AppStrings
import fr.meteomeru.app.util.CityFavoritesManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import okhttp3.Request
import org.json.JSONArray
import java.net.URLEncoder
import java.text.Normalizer
import java.util.Locale

/**
 * Multi-source resilient city & postal code search engine.
 * Combines:
 * 1. Instant 0ms local index (French communes, Oise/IdF towns, world metropolises, Easter eggs)
 * 2. Official French Government API (geo.api.gouv.fr/communes) for all 35,000 communes & postal codes
 * 3. Open-Meteo Worldwide Geocoding API (geocoding-api.open-meteo.com/v1/search) for global cities
 */
object CitySearchEngine {

    private val DIACRITICS_REGEX = Regex("\\p{InCombiningDiacriticalMarks}+")
    private val MULTI_SPACE_REGEX = Regex("\\s+")
    private val POSTAL_CODE_REGEX = Regex("\\b\\d{5}\\b")
    private val DEPT_CODE_REGEX = Regex("^(\\d{2,3}|2[abAB])$")
    private val LEADING_ST_REGEX = Regex("(?i)^st[\\s-]+")
    private val WORD_ST_REGEX = Regex("(?i)\\bst[\\s-]+")
    private val LEADING_STE_REGEX = Regex("(?i)^ste[\\s-]+")
    private val WORD_STE_REGEX = Regex("(?i)\\bste[\\s-]+")

    private const val MAX_REMOTE_SEARCH_CACHE = 32
    private const val MAX_NORMALIZED_CITY_CACHE = 512
    private const val MAX_QUERY_LENGTH = 100
    private const val MAX_REMOTE_RESULTS_PER_SOURCE = 30
    private const val MAX_FIELD_LENGTH = 80
    private data class NormalizedCityEntry(
        val normName: String,
        val normPostal: String,
        val searchableBlob: String
    )
    private val normalizedCityCacheLock = Any()
    private val normalizedCityCache = object : LinkedHashMap<CityLocation, NormalizedCityEntry>(128, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<CityLocation, NormalizedCityEntry>?): Boolean =
            size > MAX_NORMALIZED_CITY_CACHE
    }
    private val remoteSearchCacheLock = Any()
    private val remoteSearchCache = object : LinkedHashMap<String, List<CityLocation>>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<CityLocation>>?): Boolean =
            size > MAX_REMOTE_SEARCH_CACHE
    }
    private val remoteSearchDeduplicator = InFlightRequestDeduplicator<String, List<CityLocation>>()

    fun clearCache() {
        synchronized(remoteSearchCacheLock) {
            remoteSearchCache.clear()
        }
        synchronized(normalizedCityCacheLock) {
            normalizedCityCache.clear()
        }
    }

    private fun normalizedEntryFor(city: CityLocation): NormalizedCityEntry {
        synchronized(normalizedCityCacheLock) {
            normalizedCityCache[city]?.let { return it }
        }
        val normName = normalizeSearchText(city.name)
        val normPostal = normalizeSearchText(city.postalCode)
        val entry = NormalizedCityEntry(
            normName = normName,
            normPostal = normPostal,
            searchableBlob = "$normName $normPostal ${normalizeSearchText(city.department)} ${normalizeSearchText(city.region)}"
        )
        synchronized(normalizedCityCacheLock) {
            normalizedCityCache[city] = entry
        }
        return entry
    }

    fun normalizeSearchText(input: String): String {
        if (input.isBlank()) return ""
        val decomposed = Normalizer.normalize(input.trim(), Normalizer.Form.NFD)
        val stripped = DIACRITICS_REGEX.replace(decomposed, "")
            .lowercase(Locale.FRANCE)
            .replace('-', ' ')
            .replace('\'', ' ')
            .replace('’', ' ')
            .replace(',', ' ')
            .replace(MULTI_SPACE_REGEX, " ")
            .trim()

        // Expand common French "st" / "ste" abbreviations to "saint" / "sainte"
        return stripped.split(' ').joinToString(" ") { token ->
            when (token) {
                "st" -> "saint"
                "ste" -> "sainte"
                else -> token
            }
        }
    }

    /**
     * Extracts clean city query for remote geocoding APIs (strips trailing postal/dept numbers if mixed).
     */
    fun prepareApiQuery(rawQuery: String): String {
        val trimmed = rawQuery.trim().take(MAX_QUERY_LENGTH)
        val norm = normalizeSearchText(trimmed)
        if (norm.all { it.isDigit() }) return trimmed
        // Replace leading/standalone "st " or "ste " with "Saint-" / "Sainte-" for better API hits
        val expanded = trimmed
            .replace(LEADING_ST_REGEX, "Saint-")
            .replace(WORD_ST_REGEX, "Saint-")
            .replace(LEADING_STE_REGEX, "Sainte-")
            .replace(WORD_STE_REGEX, "Sainte-")
            .replace(POSTAL_CODE_REGEX, "")
            .trim()
        return expanded.ifBlank { trimmed }
    }

    fun matchAndRankCities(
        query: String,
        savedCities: List<CityLocation>,
        localPool: List<CityLocation>,
        remoteResults: List<CityLocation>
    ): List<CityLocation> {
        val normQuery = normalizeSearchText(query)
        if (normQuery.isBlank()) {
            return CityLocation.POPULAR_FRENCH_CITIES.filter { popular ->
                savedCities.none { CityFavoritesManager.isSameCity(it, popular) }
            }
        }

        val queryTokens = normQuery.split(' ').filter { it.isNotBlank() }

        val localCandidates = (savedCities.filter { !it.isGps } + localPool).mapNotNull { city ->
            val entry = normalizedEntryFor(city)
            if (queryTokens.all { token -> entry.searchableBlob.contains(token) }) {
                city to entry
            } else {
                null
            }
        }

        val remoteCandidates = remoteResults.map { city ->
            city to normalizedEntryFor(city)
        }

        val merged = ArrayList<Pair<CityLocation, NormalizedCityEntry>>(localCandidates.size + remoteCandidates.size)
        val seenKeys = HashSet<String>()

        for (candidate in (localCandidates + remoteCandidates)) {
            val item = candidate.first
            val entry = candidate.second
            if (item.isGps) continue
            // Deduplicate by normalized name + ~3km coordinate cell so distinct towns with same name remain visible
            val latGrid = (item.latitude * 20).toInt()
            val lonGrid = (item.longitude * 20).toInt()
            val dedupKey = "${entry.normName}_${latGrid}_${lonGrid}"
            if (seenKeys.add(dedupKey)) {
                merged.add(candidate)
            }
        }

        // Reuse pre-computed normalized keys (1× per candidate) during scoring and sorting
        val scored = merged.map { (city, entry) ->
            val normName = entry.normName
            val normPostal = entry.normPostal
            val score = when {
                normName == normQuery || normPostal == normQuery -> 100
                normName.startsWith(normQuery) || normPostal.startsWith(normQuery) -> 80
                queryTokens.firstOrNull()?.let { normName.startsWith(it) } == true -> 65
                normName.contains(normQuery) -> 50
                else -> 25
            }
            val isFrench5 = city.postalCode.length == 5 && city.postalCode.all { it.isDigit() }
            Triple(city, score, isFrench5)
        }
        return scored.sortedWith(
            compareByDescending<Triple<CityLocation, Int, Boolean>> { it.second }
                .thenByDescending { it.third }
        ).map { it.first }
    }

    suspend fun searchRemoteCities(rawQuery: String): List<CityLocation> {
        val trimmed = rawQuery.trim().take(MAX_QUERY_LENGTH)
        if (trimmed.length < 2) return emptyList()

        val apiLang = if (AppStrings.isEn) "en" else "fr"
        val normalized = normalizeSearchText(trimmed)
        val cacheKey = if (normalized.isNotEmpty()) "$apiLang:$normalized" else ""
        if (cacheKey.isNotEmpty()) {
            synchronized(remoteSearchCacheLock) { remoteSearchCache[cacheKey] }?.let { return it }
        }

        val dedupKey = cacheKey.ifEmpty { "$apiLang:$trimmed" }
        return remoteSearchDeduplicator.execute(dedupKey) {
            if (cacheKey.isNotEmpty()) {
                synchronized(remoteSearchCacheLock) { remoteSearchCache[cacheKey] }?.let { return@execute it }
            }
            coroutineScope {
                val frenchGouvDeferred = async(Dispatchers.IO) {
                    fetchFromFrenchGouvApi(trimmed)
                }
                val openMeteoDeferred = async(Dispatchers.IO) {
                    fetchFromOpenMeteoApi(trimmed)
                }

                val gouvResults = frenchGouvDeferred.await()
                val meteoResults = openMeteoDeferred.await()

                val combined = ArrayList<CityLocation>(gouvResults.size + meteoResults.size)
                combined.addAll(gouvResults)
                combined.addAll(meteoResults)
                if (cacheKey.isNotEmpty() && combined.isNotEmpty()) {
                    synchronized(remoteSearchCacheLock) {
                        remoteSearchCache[cacheKey] = combined
                    }
                }
                combined
            }
        }
    }

    private suspend fun fetchFromFrenchGouvApi(rawQuery: String): List<CityLocation> {
        return try {
            val trimmed = rawQuery.trim()
            val postalMatch = POSTAL_CODE_REGEX.find(trimmed)?.value
            val url = when {
                postalMatch != null -> {
                    "https://geo.api.gouv.fr/communes?codePostal=$postalMatch&fields=nom,code,codesPostaux,centre,departement,region,population&boost=population&limit=15"
                }
                DEPT_CODE_REGEX.matches(trimmed) -> {
                    val dept = trimmed.uppercase(Locale.FRANCE)
                    "https://geo.api.gouv.fr/communes?codeDepartement=$dept&fields=nom,code,codesPostaux,centre,departement,region,population&boost=population&limit=15"
                }
                else -> {
                    val cleanName = prepareApiQuery(trimmed)
                    val encoded = URLEncoder.encode(cleanName, "UTF-8")
                    "https://geo.api.gouv.fr/communes?nom=$encoded&fields=nom,code,codesPostaux,centre,departement,region,population&boost=population&limit=15"
                }
            }

            val request = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .build()

            NetworkClient.okHttpClient.newCall(request).let { call ->
                with(NetworkClient) { call.awaitResponse() }
            }.use { response ->
                if (!response.isSuccessful) return emptyList()
                val bodyStr = NetworkClient.readResponseBodyBounded(response, 512L * 1024L) ?: return emptyList()
                val jsonArray = JSONArray(bodyStr)
                val maxItems = jsonArray.length().coerceAtMost(MAX_REMOTE_RESULTS_PER_SOURCE)
                val list = ArrayList<CityLocation>(maxItems)

                for (i in 0 until maxItems) {
                    val obj = jsonArray.optJSONObject(i) ?: continue
                    val name = obj.optString("nom", "").trim().take(MAX_FIELD_LENGTH)
                    if (name.isEmpty()) continue

                    val centre = obj.optJSONObject("centre")
                    val coords = centre?.optJSONArray("coordinates")
                    if (coords == null || coords.length() < 2) continue
                    val lon = coords.optDouble(0, Double.NaN)
                    val lat = coords.optDouble(1, Double.NaN)
                    if (!lat.isFinite() || !lon.isFinite() || lat !in -90.0..90.0 || lon !in -180.0..180.0) continue

                    val codesPostaux = obj.optJSONArray("codesPostaux")
                    val postalCode = (if (codesPostaux != null && codesPostaux.length() > 0) {
                        codesPostaux.optString(0, "")
                    } else {
                        obj.optString("code", "FR")
                    }).trim().take(16)

                    val deptObj = obj.optJSONObject("departement")
                    val deptName = deptObj?.optString("nom", "").orEmpty().trim().take(MAX_FIELD_LENGTH)
                    val deptCode = deptObj?.optString("code", "").orEmpty().trim().take(8)
                    val department = when {
                        deptName.isNotBlank() && deptCode.isNotBlank() -> "$deptName ($deptCode)"
                        deptName.isNotBlank() -> deptName
                        else -> "France"
                    }.take(MAX_FIELD_LENGTH)

                    val regObj = obj.optJSONObject("region")
                    val region = (regObj?.optString("nom", "")?.trim()?.takeIf { it.isNotBlank() } ?: "France").take(MAX_FIELD_LENGTH)
                    val inseeCode = obj.optString("code", "${(lat * 100).toInt()}_${(lon * 100).toInt()}").trim().take(32)

                    list.add(
                        CityLocation(
                            id = "fr_$inseeCode",
                            name = name,
                            postalCode = postalCode,
                            department = department,
                            region = region,
                            latitude = lat,
                            longitude = lon,
                            countryCode = "FR"
                        )
                    )
                }
                list
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            emptyList()
        }
    }

    private suspend fun fetchFromOpenMeteoApi(rawQuery: String): List<CityLocation> {
        val cleanQuery = prepareApiQuery(rawQuery)
        if (cleanQuery.length < 2) return emptyList()

        return try {
            val apiLang = if (AppStrings.isEn) "en" else "fr"
            val response = NetworkClient.geocodingApi.searchCities(name = cleanQuery, count = 15, language = apiLang)
            response.results.orEmpty().take(MAX_REMOTE_RESULTS_PER_SOURCE).mapNotNull { dto ->
                val name = dto.name?.trim()?.take(MAX_FIELD_LENGTH)?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                val lat = dto.latitude?.takeIf { it.isFinite() && it in -90.0..90.0 } ?: return@mapNotNull null
                val lon = dto.longitude?.takeIf { it.isFinite() && it in -180.0..180.0 } ?: return@mapNotNull null
                val countryCode = dto.countryCode?.trim()?.take(4).orEmpty()
                val firstPostal = dto.postcodes?.firstOrNull()?.trim()?.take(16).orEmpty()
                val postal = firstPostal.ifBlank { countryCode }
                val admin2 = dto.admin2?.trim()?.take(MAX_FIELD_LENGTH).orEmpty()
                val admin1 = dto.admin1?.trim()?.take(MAX_FIELD_LENGTH).orEmpty()
                val country = dto.country?.trim()?.take(MAX_FIELD_LENGTH).orEmpty()
                val dept = when {
                    admin2.isNotBlank() && countryCode.equals("FR", ignoreCase = true) -> admin2
                    admin1.isNotBlank() && country.isNotBlank() && !countryCode.equals("FR", ignoreCase = true) -> "$admin1 • $country"
                    admin2.isNotBlank() -> admin2
                    admin1.isNotBlank() -> admin1
                    country.isNotBlank() -> country
                    else -> ""
                }.take(MAX_FIELD_LENGTH)
                val reg = admin1.ifBlank { country }.take(MAX_FIELD_LENGTH)
                val idVal = dto.id ?: 0L
                val id = if (idVal != 0L) {
                    "geo_$idVal"
                } else {
                    "geo_${normalizeSearchText(name)}_${(lat * 100).toInt()}_${(lon * 100).toInt()}"
                }
                CityLocation(
                    id = id,
                    name = name,
                    postalCode = postal,
                    department = dept,
                    region = reg,
                    latitude = lat,
                    longitude = lon,
                    countryCode = countryCode.uppercase(Locale.ROOT)
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            emptyList()
        }
    }
}
