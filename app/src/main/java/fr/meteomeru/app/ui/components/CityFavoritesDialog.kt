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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.data.model.MeruWeatherReport
import fr.meteomeru.app.data.repository.WeatherReportAssembler
import fr.meteomeru.app.ui.theme.LocalWeatherUnits
import fr.meteomeru.app.ui.util.IosLiquidModal
import fr.meteomeru.app.ui.util.WeatherFormatters
import fr.meteomeru.app.ui.util.bounceClick
import fr.meteomeru.app.util.CityFavoritesManager
import fr.meteomeru.app.util.isEnglish
import fr.meteomeru.app.util.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * Backward-compatible alias for [fr.meteomeru.app.data.api.CitySearchEngine].
 */
typealias CitySearchEngine = fr.meteomeru.app.data.api.CitySearchEngine

internal fun citySearchResultKey(city: CityLocation, index: Int): String = "search_${city.id}_$index"

/**
 * Lightweight local HH:mm clock formatter avoiding per-row SimpleDateFormat allocations.
 * Uses [WeatherReportAssembler.resolveCityTimeZone] so unknown/"auto" timezones fall back
 * to longitude-derived zone instead of silently defaulting to GMT.
 */
internal fun formatCityLocalClock(city: CityLocation, timezoneId: String?): String? {
    if (timezoneId.isNullOrBlank()) return null
    return try {
        val tz = WeatherReportAssembler.resolveCityTimeZone(city, timezoneId)
        val cal = Calendar.getInstance(tz)
        val raw = String.format(Locale.US, "%02d:%02d", cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE))
        WeatherFormatters.formatLocalizedClock(raw, fr.meteomeru.app.util.AppStrings.isEn)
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
                .widthIn(max = 620.dp)
                .systemBarsPadding()
                .displayCutoutPadding()
                .imePadding()
                .padding(vertical = 12.dp)
                .heightIn(min = 200.dp, max = 640.dp)
                .clip(RoundedCornerShape(24.dp))
                .border(1.dp, ext.cardBorder, RoundedCornerShape(24.dp))
                .testTag("city_favorites_dialog"),
            shape = RoundedCornerShape(24.dp),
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

                        itemsIndexed(
                            items = filteredSuggestions,
                            key = { idx, it -> citySearchResultKey(it, idx) }
                        ) { _, suggestion ->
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
                                            requestDismiss()
                                        } else {
                                            onAddCity(suggestion)
                                            searchQuery = ""
                                            requestDismiss()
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
                                            text = suggestion.localizedDisplayName(),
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
                                    Box(
                                        modifier = Modifier
                                            .heightIn(min = 44.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .semantics { role = Role.Button }
                                            .bounceClick(pressedScale = 0.94f) {
                                                if (!isRefreshingAll) {
                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    onRefreshAllCities()
                                                }
                                            }
                                            .testTag("refresh_all_favorites_button"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(accentCyan.copy(alpha = 0.14f))
                                                .border(1.dp, accentCyan.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                                                .padding(horizontal = 8.dp, vertical = 4.dp),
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
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                        }

                        itemsIndexed(
                            items = cities,
                            key = { _, city -> "fav_${city.id}" }
                        ) { idx, city ->
                            val isSelected = idx == selectedCityIndex
                            val liveReport = cityReports[city.id]
                            val liveTempStr = remember(liveReport?.current?.temperature, units.temperature) {
                                liveReport?.let {
                                    WeatherFormatters.formatTemperature(it.current.temperature, units.temperature)
                                }
                            }
                            val liveLocalClock = remember(city.id, city.latitude, city.longitude, liveReport?.timezoneId, isEn) {
                                formatCityLocalClock(city, liveReport?.timezoneId)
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
                            val firstMovableIdx = if (cities.firstOrNull()?.isGps == true) 1 else 0
                            val canReorderList = !city.isGps && (cities.size - firstMovableIdx > 1)
                            val canDeleteCity = !city.isGps && cities.count { !it.isGps } > 1
                            val hasActionRow = canReorderList || canDeleteCity
                            val cityLabel = city.localizedDisplayName()
                            Column(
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
                                        requestDismiss()
                                    }
                                    .padding(
                                        start = 12.dp,
                                        end = 12.dp,
                                        top = 10.dp,
                                        bottom = if (hasActionRow) 4.dp else 10.dp
                                    )
                                    .testTag("city_item_${city.id}")
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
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
                                                    text = cityLabel,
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

                                    if (isSelected) {
                                        Spacer(modifier = Modifier.width(8.dp))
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
                                    }
                                }

                                if (hasActionRow) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(0.8.dp)
                                            .background(ext.subtleBorder)
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        if (canReorderList) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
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
                                                        .size(48.dp)
                                                        .testTag("move_up_city_${city.id}")
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.KeyboardArrowUp,
                                                        contentDescription = tr("Monter $cityLabel", "Move $cityLabel up"),
                                                        tint = if (canMoveUp) accentCyan else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.28f),
                                                        modifier = Modifier.size(20.dp)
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
                                                        .size(48.dp)
                                                        .testTag("move_down_city_${city.id}")
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.KeyboardArrowDown,
                                                        contentDescription = tr("Descendre $cityLabel", "Move $cityLabel down"),
                                                        tint = if (canMoveDown) accentCyan else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.28f),
                                                        modifier = Modifier.size(20.dp)
                                                    )
                                                }
                                            }
                                        } else {
                                            Spacer(modifier = Modifier.width(1.dp))
                                        }

                                        if (canDeleteCity) {
                                            IconButton(
                                                onClick = {
                                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    onRemoveCity(city.id)
                                                },
                                                modifier = Modifier.size(48.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.DeleteOutline,
                                                    contentDescription = tr("Supprimer $cityLabel", "Delete $cityLabel"),
                                                    tint = Color(0xFFEF4444).copy(alpha = 0.85f),
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }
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
                                            requestDismiss()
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
                                                text = suggestion.localizedDisplayName(),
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
