package fr.meteomeru.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.LocationCity
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import fr.meteomeru.app.data.api.NetworkClient
import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.data.model.MeruWeatherReport
import fr.meteomeru.app.ui.theme.LocalWeatherUnits
import fr.meteomeru.app.ui.util.IosLiquidModal
import fr.meteomeru.app.ui.util.WeatherFormatters
import fr.meteomeru.app.ui.util.bounceClick
import fr.meteomeru.app.util.CityFavoritesManager
import fr.meteomeru.app.util.isEnglish
import fr.meteomeru.app.util.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.text.Normalizer
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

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
    private val remoteSearchCache = java.util.concurrent.ConcurrentHashMap<String, List<CityLocation>>()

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
        val trimmed = rawQuery.trim()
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

        val localCandidates = (savedCities.filter { !it.isGps } + localPool).filter { city ->
            val searchableBlob = "${normalizeSearchText(city.name)} ${normalizeSearchText(city.postalCode)} ${normalizeSearchText(city.department)} ${normalizeSearchText(city.region)}"
            queryTokens.all { token -> searchableBlob.contains(token) }
        }

        val merged = ArrayList<CityLocation>(localCandidates.size + remoteResults.size)
        val seenKeys = HashSet<String>()

        for (item in (localCandidates + remoteResults)) {
            if (item.isGps) continue
            // Deduplicate by normalized name + ~3km coordinate cell so distinct towns with same name remain visible
            val latGrid = (item.latitude * 20).toInt()
            val lonGrid = (item.longitude * 20).toInt()
            val dedupKey = "${normalizeSearchText(item.name)}_${latGrid}_${lonGrid}"
            if (seenKeys.add(dedupKey)) {
                merged.add(item)
            }
        }

        // Pre-compute normalized keys once in O(N) instead of O(N log N) Normalizer calls inside comparator
        val scored = merged.map { city ->
            val normName = normalizeSearchText(city.name)
            val normPostal = normalizeSearchText(city.postalCode)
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

    suspend fun searchRemoteCities(rawQuery: String): List<CityLocation> = coroutineScope {
        val trimmed = rawQuery.trim()
        if (trimmed.length < 2) return@coroutineScope emptyList()

        val apiLang = if (fr.meteomeru.app.util.AppStrings.isEn) "en" else "fr"
        val normalized = normalizeSearchText(trimmed)
        val cacheKey = if (normalized.isNotEmpty()) "$apiLang:$normalized" else ""
        if (cacheKey.isNotEmpty()) {
            remoteSearchCache[cacheKey]?.let { return@coroutineScope it }
        }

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
            if (remoteSearchCache.size >= MAX_REMOTE_SEARCH_CACHE) {
                remoteSearchCache.clear()
            }
            remoteSearchCache[cacheKey] = combined
        }
        combined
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
                val list = ArrayList<CityLocation>(jsonArray.length())

                for (i in 0 until jsonArray.length()) {
                    val obj = jsonArray.optJSONObject(i) ?: continue
                    val name = obj.optString("nom", "").trim()
                    if (name.isEmpty()) continue

                    val centre = obj.optJSONObject("centre")
                    val coords = centre?.optJSONArray("coordinates")
                    if (coords == null || coords.length() < 2) continue
                    val lon = coords.optDouble(0, Double.NaN)
                    val lat = coords.optDouble(1, Double.NaN)
                    if (lat.isNaN() || lon.isNaN()) continue

                    val codesPostaux = obj.optJSONArray("codesPostaux")
                    val postalCode = if (codesPostaux != null && codesPostaux.length() > 0) {
                        codesPostaux.optString(0, "")
                    } else {
                        obj.optString("code", "FR")
                    }

                    val deptObj = obj.optJSONObject("departement")
                    val deptName = deptObj?.optString("nom", "").orEmpty()
                    val deptCode = deptObj?.optString("code", "").orEmpty()
                    val department = when {
                        deptName.isNotBlank() && deptCode.isNotBlank() -> "$deptName ($deptCode)"
                        deptName.isNotBlank() -> deptName
                        else -> "France"
                    }

                    val regObj = obj.optJSONObject("region")
                    val region = regObj?.optString("nom", "")?.takeIf { it.isNotBlank() } ?: "France"
                    val inseeCode = obj.optString("code", "${(lat * 100).toInt()}_${(lon * 100).toInt()}")

                    list.add(
                        CityLocation(
                            id = "fr_$inseeCode",
                            name = name,
                            postalCode = postalCode,
                            department = department,
                            region = region,
                            latitude = lat,
                            longitude = lon
                        )
                    )
                }
                list
            }
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (_: Exception) {
            emptyList()
        }
    }

    private suspend fun fetchFromOpenMeteoApi(rawQuery: String): List<CityLocation> {
        val cleanQuery = prepareApiQuery(rawQuery)
        if (cleanQuery.length < 2) return emptyList()

        // First try direct OkHttp JSON parsing (zero reflection failure possible)
        try {
            val encoded = URLEncoder.encode(cleanQuery, "UTF-8")
            val apiLang = if (fr.meteomeru.app.util.AppStrings.isEn) "en" else "fr"
            val url = "https://geocoding-api.open-meteo.com/v1/search?name=$encoded&count=15&language=$apiLang&format=json"
            val request = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .build()

            NetworkClient.okHttpClient.newCall(request).let { call ->
                with(NetworkClient) { call.awaitResponse() }
            }.use { response ->
                if (response.isSuccessful) {
                    val bodyStr = NetworkClient.readResponseBodyBounded(response, 512L * 1024L)
                    if (!bodyStr.isNullOrBlank()) {
                        val root = JSONObject(bodyStr)
                        val results = root.optJSONArray("results")
                        if (results != null && results.length() > 0) {
                            val list = ArrayList<CityLocation>(results.length())
                            for (i in 0 until results.length()) {
                                val dto = results.optJSONObject(i) ?: continue
                                val name = dto.optString("name", "").trim()
                                if (name.isEmpty()) continue
                                val lat = dto.optDouble("latitude", Double.NaN)
                                val lon = dto.optDouble("longitude", Double.NaN)
                                if (lat.isNaN() || lon.isNaN()) continue

                                val postcodes = dto.optJSONArray("postcodes")
                                val firstPostal = if (postcodes != null && postcodes.length() > 0) {
                                    postcodes.optString(0, "")
                                } else ""
                                val countryCode = dto.optString("country_code", "").trim()
                                val postal = firstPostal.ifBlank { countryCode }

                                val admin2 = dto.optString("admin2", "").trim()
                                val admin1 = dto.optString("admin1", "").trim()
                                val country = dto.optString("country", "").trim()

                                val dept = when {
                                    admin2.isNotBlank() && countryCode.equals("FR", ignoreCase = true) -> admin2
                                    admin1.isNotBlank() && country.isNotBlank() && !countryCode.equals("FR", ignoreCase = true) -> "$admin1 • $country"
                                    admin2.isNotBlank() -> admin2
                                    admin1.isNotBlank() -> admin1
                                    country.isNotBlank() -> country
                                    else -> ""
                                }
                                val reg = admin1.ifBlank { country }
                                val idVal = dto.optLong("id", 0L)
                                val id = if (idVal != 0L) {
                                    "geo_$idVal"
                                } else {
                                    "geo_${normalizeSearchText(name)}_${(lat * 100).toInt()}_${(lon * 100).toInt()}"
                                }

                                list.add(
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
                                )
                            }
                            return list
                        }
                    }
                }
            }
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (_: Exception) {
            // Fall through to Retrofit geocodingApi fallback
        }

        return try {
            val apiLang = if (fr.meteomeru.app.util.AppStrings.isEn) "en" else "fr"
            val response = NetworkClient.geocodingApi.searchCities(name = cleanQuery, count = 15, language = apiLang)
            response.results.orEmpty().mapNotNull { dto ->
                val name = dto.name?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val lat = dto.latitude ?: return@mapNotNull null
                val lon = dto.longitude ?: return@mapNotNull null
                val postal = dto.postcodes?.firstOrNull().orEmpty().ifBlank {
                    dto.countryCode.orEmpty()
                }
                val dept = dto.admin2?.takeIf { it.isNotBlank() }
                    ?: dto.admin1?.takeIf { it.isNotBlank() }
                    ?: dto.country.orEmpty()
                val reg = dto.admin1?.takeIf { it.isNotBlank() }
                    ?: dto.country.orEmpty()
                val id = "geo_${dto.id ?: "${name}_${(lat * 100).toInt()}_${(lon * 100).toInt()}"}"
                CityLocation(
                    id = id,
                    name = name,
                    postalCode = postal,
                    department = dept,
                    region = reg,
                    latitude = lat,
                    longitude = lon,
                    countryCode = dto.countryCode?.uppercase(Locale.ROOT).orEmpty()
                )
            }
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (_: Exception) {
            emptyList()
        }
    }
}

/**
 * Lightweight local HH:mm clock formatter avoiding per-row SimpleDateFormat allocations.
 */
private fun formatCityLocalClock(timezoneId: String?): String? {
    if (timezoneId.isNullOrBlank()) return null
    return try {
        val cal = Calendar.getInstance(TimeZone.getTimeZone(timezoneId))
        String.format(Locale.FRANCE, "%02d:%02d", cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE))
    } catch (_: Exception) {
        null
    }
}

/**
 * Dialog to view, search, add and manage favorite cities and switch active location.
 */
@Composable
fun CityFavoritesDialog(
    cities: List<CityLocation>,
    selectedCityIndex: Int,
    cityReports: Map<String, MeruWeatherReport> = emptyMap(),
    isRefreshingAll: Boolean = false,
    onRefreshAllCities: (() -> Unit)? = null,
    onSelectCity: (Int) -> Unit,
    onAddCity: (CityLocation) -> Unit,
    onRemoveCity: (String) -> Unit,
    onMoveCity: (Int, Int) -> Unit = { _, _ -> },
    onDismiss: () -> Unit
) {
    val focusManager = LocalFocusManager.current
    val haptic = LocalHapticFeedback.current
    val units = LocalWeatherUnits.current
    val isEn = isEnglish()
    val listState = rememberLazyListState()

    var searchQuery by remember { mutableStateOf("") }
    var remoteResults by remember { mutableStateOf<List<CityLocation>>(emptyList()) }
    var isSearchingRemote by remember { mutableStateOf(false) }

    val allPool = remember {
        CityLocation.POPULAR_FRENCH_CITIES + CityLocation.EASTER_EGG_CITIES
    }

    val searchGenRef = remember { IntArray(1) }

    // Always scroll results list back to the very top when typing a search query
    LaunchedEffect(searchQuery) {
        listState.scrollToItem(0)
        val myGen = ++searchGenRef[0]
        val trimmed = searchQuery.trim()
        if (trimmed.length < 2) {
            remoteResults = emptyList()
            isSearchingRemote = false
            return@LaunchedEffect
        }
        // Clear previous query's stale remote matches immediately while fetching the new query
        remoteResults = emptyList()
        isSearchingRemote = true
        delay(140)
        try {
            val fetched = withContext(Dispatchers.IO) {
                CitySearchEngine.searchRemoteCities(trimmed)
            }
            if (searchGenRef[0] == myGen) {
                remoteResults = fetched
            }
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (_: Exception) {
            if (searchGenRef[0] == myGen) {
                remoteResults = emptyList()
            }
        } finally {
            if (searchGenRef[0] == myGen) {
                isSearchingRemote = false
            }
        }
    }

    val filteredSuggestions = remember(searchQuery, cities, remoteResults) {
        CitySearchEngine.matchAndRankCities(
            query = searchQuery,
            savedCities = cities,
            localPool = allPool,
            remoteResults = remoteResults
        )
    }

    val ext = fr.meteomeru.app.ui.theme.LocalExtendedColors.current
    val accentCyan = ext.accentCyan
    val accentAmber = ext.accentAmber
    val isActivelySearching = searchQuery.isNotBlank()

    IosLiquidModal(
        onDismissRequest = onDismiss,
        dismissOnBackPress = true,
        dismissOnClickOutside = true
    ) { requestDismiss ->
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .systemBarsPadding()
                .displayCutoutPadding()
                .imePadding()
                .padding(vertical = 12.dp)
                .heightIn(min = 200.dp, max = 640.dp)
                .clip(RoundedCornerShape(26.dp))
                .border(1.dp, ext.cardBorder, RoundedCornerShape(26.dp))
                .testTag("city_favorites_dialog"),
            shape = RoundedCornerShape(26.dp),
            color = ext.dialogBackground
        ) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(accentCyan.copy(alpha = 0.20f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.LocationCity,
                                contentDescription = null,
                                tint = accentCyan,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = tr("Villes & Géolocalisation", "Cities & Geolocation"),
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 18.sp
                                ),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = tr(
                                    "35 000 communes de France, codes postaux & monde entier",
                                    "Global cities, French towns & postal codes"
                                ),
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    IconButton(
                        onClick = requestDismiss,
                        modifier = Modifier.testTag("close_city_favorites_dialog")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = tr("Fermer", "Close"),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Search field
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = {
                        Text(
                            text = tr(
                                "Ville ou code postal (ex : Lyon, 60110, Alger...)",
                                "City or postal code (e.g. London, Paris, 10001...)"
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            fontSize = 13.sp
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = accentCyan,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    trailingIcon = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (isSearchingRemote) {
                                CircularProgressIndicator(
                                    color = accentCyan,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier
                                        .size(16.dp)
                                        .padding(end = 2.dp)
                                )
                            }
                            if (searchQuery.isNotEmpty()) {
                                IconButton(
                                    onClick = { searchQuery = "" },
                                    modifier = Modifier.testTag("clear_search_city_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = tr("Effacer", "Clear"),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(
                        onSearch = {
                            focusManager.clearFocus()
                        }
                    ),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = accentCyan,
                        unfocusedBorderColor = ext.subtleBorder,
                        focusedTextColor = MaterialTheme.colorScheme.onSurface,
                        unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                        cursorColor = accentCyan
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("search_city_input")
                )

                Spacer(modifier = Modifier.height(14.dp))

                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .fillMaxWidth()
                        .testTag("city_search_results_list"),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (isActivelySearching) {
                        item(key = "search_results_header") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = tr(
                                        "RÉSULTATS DE RECHERCHE (${filteredSuggestions.size})",
                                        "SEARCH RESULTS (${filteredSuggestions.size})"
                                    ),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 0.8.sp,
                                        fontSize = 11.sp
                                    ),
                                    color = accentCyan
                                )
                                if (isSearchingRemote) {
                                    Text(
                                        text = tr("Recherche en direct...", "Searching live..."),
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                        color = accentCyan.copy(alpha = 0.8f)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                        }

                        if (filteredSuggestions.isEmpty() && !isSearchingRemote) {
                            item(key = "search_empty_state") {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(ext.subtleSurface)
                                        .border(1.dp, ext.subtleBorder, RoundedCornerShape(14.dp))
                                        .padding(16.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = tr(
                                            "Aucune ville trouvée pour « ${searchQuery.trim()} ». Essayez un nom de commune ou un code postal.",
                                            "No city found for \"${searchQuery.trim()}\". Try another city name or postal code."
                                        ),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        items(
                            items = filteredSuggestions,
                            key = { "search_${it.id}_${(it.latitude * 1000).toInt()}_${(it.longitude * 1000).toInt()}" }
                        ) { suggestion ->
                            val existingIndex = cities.indexOfFirst {
                                CityFavoritesManager.isSameCity(it, suggestion)
                            }
                            val isAlreadyAdded = existingIndex >= 0

                            Row(
                                modifier = Modifier
                                    .animateItem(
                                        fadeInSpec = androidx.compose.animation.core.tween(180),
                                        fadeOutSpec = androidx.compose.animation.core.tween(130),
                                        placementSpec = fr.meteomeru.app.ui.util.IosMotion.SlideOffsetSpring
                                    )
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        if (isAlreadyAdded) accentCyan.copy(alpha = 0.14f)
                                        else ext.subtleSurface
                                    )
                                    .border(
                                        1.dp,
                                        if (isAlreadyAdded) accentCyan.copy(alpha = 0.50f)
                                        else accentCyan.copy(alpha = 0.25f),
                                        RoundedCornerShape(12.dp)
                                    )
                                    .clickable {
                                        focusManager.clearFocus()
                                        if (isAlreadyAdded) {
                                            onSelectCity(existingIndex)
                                            onDismiss()
                                        } else {
                                            onAddCity(suggestion)
                                            searchQuery = ""
                                            onDismiss()
                                        }
                                    }
                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                                    .testTag("suggestion_item_${suggestion.id}"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = suggestion.name,
                                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (suggestion.id.startsWith("egg_")) {
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(accentAmber.copy(alpha = 0.22f))
                                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                                            ) {
                                                Text(
                                                    text = tr("✨ Cité Secrète", "✨ Secret City"),
                                                    color = accentAmber,
                                                    fontSize = 9.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                        } else if (isAlreadyAdded) {
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(accentCyan.copy(alpha = 0.20f))
                                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                                            ) {
                                                Text(
                                                    text = tr("Déjà favori • Ouvrir", "Already saved • Open"),
                                                    color = accentCyan,
                                                    fontSize = 9.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                    softWrap = false
                                                )
                                            }
                                        }
                                    }
                                    Text(
                                        text = listOf(suggestion.localizedDepartment(), suggestion.postalCode)
                                            .filter { it.isNotBlank() }
                                            .joinToString(" • "),
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (isAlreadyAdded) accentCyan
                                            else accentCyan.copy(alpha = 0.22f)
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = if (isAlreadyAdded) Icons.Rounded.Check else Icons.Rounded.Add,
                                        contentDescription = if (isAlreadyAdded) tr("Ouvrir", "Open") else tr("Ajouter", "Add"),
                                        tint = if (isAlreadyAdded) MaterialTheme.colorScheme.onPrimary else accentCyan,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    } else {
                        item(key = "favorites_header") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = tr("MES FAVORIS (${cities.size})", "MY FAVORITES (${cities.size})"),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 0.8.sp,
                                        fontSize = 11.sp
                                    ),
                                    color = accentCyan
                                )
                                if (onRefreshAllCities != null && cities.size > 1) {
                                    Row(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(accentCyan.copy(alpha = 0.14f))
                                            .border(1.dp, accentCyan.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                                            .bounceClick(pressedScale = 0.94f) {
                                                if (!isRefreshingAll) {
                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    onRefreshAllCities()
                                                }
                                            }
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                            .testTag("refresh_all_favorites_button"),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (isRefreshingAll) {
                                            CircularProgressIndicator(
                                                color = accentCyan,
                                                strokeWidth = 1.6.dp,
                                                modifier = Modifier.size(11.dp)
                                            )
                                        } else {
                                            Icon(
                                                imageVector = Icons.Rounded.Refresh,
                                                contentDescription = tr("Actualiser toutes mes villes", "Refresh all my cities"),
                                                tint = accentCyan,
                                                modifier = Modifier.size(12.dp)
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = if (isRefreshingAll) tr("Actualisation…", "Refreshing…") else tr("Tout actualiser", "Refresh all"),
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 10.sp
                                            ),
                                            color = accentCyan,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                        }

                        items(
                            items = cities.mapIndexed { idx, item -> Pair(idx, item) },
                            key = { (_, city) -> "fav_${city.id}" }
                        ) { (idx, city) ->
                            val isSelected = idx == selectedCityIndex
                            val liveReport = cityReports[city.id]
                            val liveTempStr = remember(liveReport?.current?.temperature, units.temperature) {
                                liveReport?.let {
                                    WeatherFormatters.formatTemperature(it.current.temperature, units.temperature)
                                }
                            }
                            val liveLocalClock = remember(liveReport?.timezoneId) {
                                formatCityLocalClock(liveReport?.timezoneId)
                            }
                            val liveRangeAndCond = remember(liveReport, units.temperature, isEn) {
                                liveReport?.let { rep ->
                                    val today = rep.daily.firstOrNull()
                                    val desc = WeatherFormatters.getWeatherDescription(rep.current.weatherCode, rep.current.isDay)
                                    if (today != null) {
                                        val minS = WeatherFormatters.formatTemperature(today.tempMin, units.temperature, showUnitSymbol = false)
                                        val maxS = WeatherFormatters.formatTemperature(today.tempMax, units.temperature, showUnitSymbol = false)
                                        "↓$minS ↑$maxS • $desc"
                                    } else {
                                        desc
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier
                                    .animateItem(
                                        fadeInSpec = androidx.compose.animation.core.tween(180),
                                        fadeOutSpec = androidx.compose.animation.core.tween(130),
                                        placementSpec = fr.meteomeru.app.ui.util.IosMotion.SlideOffsetSpring
                                    )
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (isSelected) accentCyan.copy(alpha = 0.16f) else ext.subtleSurface)
                                    .border(
                                        width = 1.dp,
                                        color = if (isSelected) accentCyan else ext.subtleBorder,
                                        shape = RoundedCornerShape(14.dp)
                                    )
                                    .clickable {
                                        onSelectCity(idx)
                                        onDismiss()
                                    }
                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                                    .testTag("city_item_${city.id}"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (city.isGps) accentAmber.copy(alpha = 0.22f)
                                                else if (isSelected) accentCyan.copy(alpha = 0.22f)
                                                else ext.subtleSurface
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (liveReport != null) {
                                            ModernWeatherIcon(
                                                weatherCode = liveReport.current.weatherCode,
                                                isDay = liveReport.current.isDay,
                                                size = 24.dp,
                                                animated = false
                                            )
                                        } else {
                                            Icon(
                                                imageVector = if (city.isGps) Icons.Rounded.MyLocation else Icons.Rounded.LocationOn,
                                                contentDescription = null,
                                                tint = if (city.isGps) accentAmber else if (isSelected) accentCyan else MaterialTheme.colorScheme.onSurface,
                                                modifier = Modifier.size(17.dp)
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = city.localizedDisplayName(),
                                                style = MaterialTheme.typography.bodyMedium.copy(
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 14.sp
                                                ),
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            if (liveTempStr != null) {
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Box(
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(6.dp))
                                                        .background(accentCyan.copy(alpha = 0.16f))
                                                        .padding(horizontal = 6.dp, vertical = 1.5.dp)
                                                ) {
                                                    Text(
                                                        text = liveTempStr,
                                                        style = MaterialTheme.typography.labelSmall.copy(
                                                            fontWeight = FontWeight.Bold,
                                                            fontSize = 10.5.sp
                                                        ),
                                                        color = accentCyan,
                                                        maxLines = 1,
                                                        softWrap = false
                                                    )
                                                }
                                            }
                                            if (city.isDefault && liveTempStr == null) {
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Box(
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(4.dp))
                                                        .background(ext.subtleSurface)
                                                        .border(0.8.dp, ext.subtleBorder, RoundedCornerShape(4.dp))
                                                        .padding(horizontal = 5.dp, vertical = 1.dp)
                                                ) {
                                                    Text(
                                                        text = tr("Par défaut", "Primary"),
                                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                        }
                                        val locDept = city.localizedDepartment()
                                        val subtitleLine = buildString {
                                            if (liveLocalClock != null) {
                                                append(liveLocalClock)
                                                append(" • ")
                                            }
                                            if (liveRangeAndCond != null) {
                                                append(liveRangeAndCond)
                                            } else {
                                                append(locDept)
                                                if (city.postalCode.isNotBlank()) {
                                                    append(" • ")
                                                    append(city.postalCode)
                                                }
                                            }
                                        }
                                        Text(
                                            text = subtitleLine,
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    val firstMovableIdx = if (cities.firstOrNull()?.isGps == true) 1 else 0
                                    val canReorderList = cities.size - firstMovableIdx > 1
                                    if (!city.isGps && canReorderList) {
                                        val canMoveUp = idx > firstMovableIdx
                                        val canMoveDown = idx < cities.lastIndex
                                        IconButton(
                                            onClick = {
                                                if (canMoveUp) {
                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    onMoveCity(idx, idx - 1)
                                                }
                                            },
                                            enabled = canMoveUp,
                                            modifier = Modifier
                                                .width(34.dp)
                                                .height(44.dp)
                                                .testTag("move_up_city_${city.id}")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.KeyboardArrowUp,
                                                contentDescription = tr("Monter ${city.name}", "Move ${city.name} up"),
                                                tint = if (canMoveUp) accentCyan else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.28f),
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                if (canMoveDown) {
                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    onMoveCity(idx, idx + 1)
                                                }
                                            },
                                            enabled = canMoveDown,
                                            modifier = Modifier
                                                .width(34.dp)
                                                .height(44.dp)
                                                .testTag("move_down_city_${city.id}")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.KeyboardArrowDown,
                                                contentDescription = tr("Descendre ${city.name}", "Move ${city.name} down"),
                                                tint = if (canMoveDown) accentCyan else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.28f),
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(2.dp))
                                    }

                                    if (isSelected) {
                                        Box(
                                            modifier = Modifier
                                                .size(24.dp)
                                                .clip(CircleShape)
                                                .background(accentCyan),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Check,
                                                contentDescription = tr("Actif", "Active"),
                                                tint = MaterialTheme.colorScheme.onPrimary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(4.dp))
                                    }

                                    val canDeleteCity = !city.isGps && cities.count { !it.isGps } > 1
                                    if (canDeleteCity) {
                                        IconButton(
                                            onClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                onRemoveCity(city.id)
                                            },
                                            modifier = Modifier
                                                .width(34.dp)
                                                .height(44.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.DeleteOutline,
                                                contentDescription = tr("Supprimer", "Delete"),
                                                tint = Color(0xFFEF4444).copy(alpha = 0.85f),
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (filteredSuggestions.isNotEmpty()) {
                            item(key = "suggestions_header") {
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = tr("COMMUNES SUGGÉRÉES", "SUGGESTED CITIES"),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 0.8.sp,
                                        fontSize = 11.sp
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                            }

                            items(filteredSuggestions, key = { "sug_${it.id}" }) { suggestion ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(ext.subtleSurface)
                                        .border(1.dp, ext.subtleBorder, RoundedCornerShape(12.dp))
                                        .clickable {
                                            onAddCity(suggestion)
                                            onDismiss()
                                        }
                                        .padding(horizontal = 12.dp, vertical = 9.dp)
                                        .testTag("suggestion_item_${suggestion.id}"),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                text = suggestion.name,
                                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            if (suggestion.id.startsWith("egg_")) {
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Box(
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(6.dp))
                                                        .background(accentAmber.copy(alpha = 0.22f))
                                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                                ) {
                                                    Text(
                                                        text = tr("✨ Cité Secrète", "✨ Secret City"),
                                                        color = accentAmber,
                                                        fontSize = 9.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        maxLines = 1,
                                                        softWrap = false
                                                    )
                                                }
                                            }
                                        }
                                        Text(
                                            text = listOf(suggestion.localizedDepartment(), suggestion.postalCode)
                                                .filter { it.isNotBlank() }
                                                .joinToString(" • "),
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }

                                    Box(
                                        modifier = Modifier
                                            .size(30.dp)
                                            .clip(CircleShape)
                                            .background(accentCyan.copy(alpha = 0.18f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Add,
                                            contentDescription = tr("Ajouter", "Add"),
                                            tint = accentCyan,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
