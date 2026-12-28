package fr.meteomeru.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.ui.theme.LocalExtendedColors
import fr.meteomeru.app.ui.util.IosLiquidModal
import fr.meteomeru.app.ui.util.LiquidGlassSegmentedBar
import fr.meteomeru.app.util.AppLanguage
import fr.meteomeru.app.util.CityFavoritesManager
import fr.meteomeru.app.util.TemperatureUnit
import fr.meteomeru.app.util.WeatherTerminologyMode
import fr.meteomeru.app.util.WeatherUnits
import fr.meteomeru.app.util.WindSpeedUnit
import fr.meteomeru.app.util.isEnglish
import fr.meteomeru.app.util.tr
import kotlinx.coroutines.delay

private val ONBOARDING_EN_PRESETS = listOf(
    CityLocation("int_londres", "London", "UK", "United Kingdom", "Europe", 51.5074, -0.1278, countryCode = "GB"),
    CityLocation("int_new_york", "New York", "US", "United States", "North America", 40.7128, -74.0060, countryCode = "US"),
    CityLocation("city_paris", "Paris", "75000", "Paris (75)", "Île-de-France", 48.8566, 2.3522, countryCode = "FR"),
    CityLocation("int_tokyo", "Tokyo", "JP", "Japan", "Asia", 35.6762, 139.6503, countryCode = "JP"),
    CityLocation("int_sydney", "Sydney", "AU", "Australia", "Oceania", -33.8688, 151.2093, countryCode = "AU"),
    CityLocation("int_toronto", "Toronto", "CA", "Canada", "North America", 43.6532, -79.3832, countryCode = "CA"),
    CityLocation.MERU
)

private val ONBOARDING_FR_PRESETS = listOf(
    CityLocation.MERU,
    CityLocation("city_paris", "Paris", "75000", "Paris (75)", "Île-de-France", 48.8566, 2.3522, countryCode = "FR"),
    CityLocation("pop_lyon", "Lyon", "69000", "Rhône (69)", "Auvergne-Rhône-Alpes", 45.7640, 4.8357, countryCode = "FR"),
    CityLocation("pop_marseille", "Marseille", "13000", "Bouches-du-Rhône (13)", "Provence-Alpes-Côte d'Azur", 43.2965, 5.3698, countryCode = "FR"),
    CityLocation("city_beauvais", "Beauvais", "60000", "Oise (60)", "Hauts-de-France", 49.4333, 2.0833, countryCode = "FR"),
    CityLocation("pop_lille", "Lille", "59000", "Nord (59)", "Hauts-de-France", 50.6292, 3.0573, countryCode = "FR"),
    CityLocation("pop_bordeaux", "Bordeaux", "33000", "Gironde (33)", "Nouvelle-Aquitaine", 44.8378, -0.5792, countryCode = "FR")
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WelcomeOnboardingDialog(
    initialLanguage: AppLanguage,
    initialUnits: WeatherUnits,
    isGpsPermissionGranted: Boolean,
    onLanguageChange: (AppLanguage) -> Unit,
    onUnitsPresetChange: (TemperatureUnit, WindSpeedUnit) -> Unit,
    onRequestGpsPermission: () -> Unit,
    onComplete: (chosenCities: List<CityLocation>, selectGps: Boolean) -> Unit,
    onSkip: () -> Unit,
    initialCities: List<CityLocation> = emptyList(),
    initialTerminologyMode: WeatherTerminologyMode = WeatherTerminologyMode.SIMPLE,
    onTerminologyModeChange: (WeatherTerminologyMode) -> Unit = {}
) {
    val ext = LocalExtendedColors.current
    val focusManager = LocalFocusManager.current
    val isLargeFont = LocalDensity.current.fontScale >= 1.3f
    val segItemMinHeight = if (isLargeFont) 46.dp else 44.dp
    val english = isEnglish()
    val presets = if (english) ONBOARDING_EN_PRESETS else ONBOARDING_FR_PRESETS

    var activeLanguage by remember(initialLanguage) { mutableStateOf(initialLanguage) }
    var activeTerminologyMode by remember(initialTerminologyMode) { mutableStateOf(initialTerminologyMode) }
    val defaultCity = if (initialLanguage.resolveIsEnglish()) ONBOARDING_EN_PRESETS.first() else CityLocation.MERU
    val selectedCitiesSaver = remember {
        listSaver<List<CityLocation>, String>(
            save = { list ->
                list.map { c ->
                    listOf(
                        c.id,
                        c.name,
                        c.postalCode,
                        c.department,
                        c.region,
                        c.latitude.toString(),
                        c.longitude.toString(),
                        c.countryCode,
                        c.isDefault.toString()
                    ).joinToString("\t")
                }
            },
            restore = { encoded ->
                encoded.mapNotNull { row ->
                    val parts = row.split("\t")
                    if (parts.size < 7) return@mapNotNull null
                    val lat = parts[5].toDoubleOrNull() ?: return@mapNotNull null
                    val lon = parts[6].toDoubleOrNull() ?: return@mapNotNull null
                    CityLocation(
                        id = parts[0],
                        name = parts[1],
                        postalCode = parts[2],
                        department = parts[3],
                        region = parts[4],
                        latitude = lat,
                        longitude = lon,
                        countryCode = parts.getOrNull(7).orEmpty(),
                        isDefault = parts.getOrNull(8)?.toBooleanStrictOrNull() ?: false
                    )
                }.ifEmpty { listOf(defaultCity) }
            }
        )
    }
    var selectedCities by rememberSaveable(stateSaver = selectedCitiesSaver) {
        mutableStateOf(
            initialCities.filter { !it.isGps }.distinctBy { it.id }.ifEmpty { listOf(defaultCity) }
        )
    }
    var hasUserEditedSelection by rememberSaveable { mutableStateOf(initialCities.any { !it.isGps }) }
    var useGpsAsStart by rememberSaveable { mutableStateOf(isGpsPermissionGranted) }
    var pendingGpsEnable by remember { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var remoteResults by remember { mutableStateOf<List<CityLocation>>(emptyList()) }
    var isSearchingRemote by remember { mutableStateOf(false) }

    LaunchedEffect(initialLanguage) {
        if (!hasUserEditedSelection) {
            selectedCities = listOf(if (initialLanguage.resolveIsEnglish()) ONBOARDING_EN_PRESETS.first() else CityLocation.MERU)
        }
    }

    LaunchedEffect(isGpsPermissionGranted) {
        if (pendingGpsEnable && isGpsPermissionGranted) {
            useGpsAsStart = true
            pendingGpsEnable = false
        } else if (!isGpsPermissionGranted && useGpsAsStart) {
            useGpsAsStart = false
        }
    }

    val allLocalPool = remember(english) {
        if (english) {
            ONBOARDING_EN_PRESETS + CityLocation.DEFAULT_PRESETS + CityLocation.POPULAR_FRENCH_CITIES + CityLocation.EASTER_EGG_CITIES
        } else {
            CityLocation.DEFAULT_PRESETS + CityLocation.POPULAR_FRENCH_CITIES + ONBOARDING_EN_PRESETS + CityLocation.EASTER_EGG_CITIES
        }
    }

    val searchGenRef = remember { IntArray(1) }
    LaunchedEffect(searchQuery, english) {
        val myGen = ++searchGenRef[0]
        val q = searchQuery.trim()
        if (q.length < 2) {
            remoteResults = emptyList()
            isSearchingRemote = false
            return@LaunchedEffect
        }
        remoteResults = emptyList()
        isSearchingRemote = true
        delay(250L)
        val fetched = try {
            CitySearchEngine.searchRemoteCities(q)
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (_: Exception) {
            emptyList()
        }
        if (searchGenRef[0] == myGen) {
            remoteResults = fetched
            isSearchingRemote = false
        }
    }

    val searchSuggestions: List<CityLocation> = remember(searchQuery, selectedCities, allLocalPool, remoteResults) {
        if (searchQuery.isBlank()) emptyList()
        else CitySearchEngine.matchAndRankCities(
            query = searchQuery,
            savedCities = selectedCities,
            localPool = allLocalPool,
            remoteResults = remoteResults
        )
    }

    val toggleCity: (CityLocation) -> Unit = { candidate ->
        hasUserEditedSelection = true
        val existingIdx = selectedCities.indexOfFirst { CityFavoritesManager.isSameCity(it, candidate) }
        selectedCities = if (existingIdx >= 0) {
            if (selectedCities.size > 1) {
                selectedCities.toMutableList().apply { removeAt(existingIdx) }
            } else {
                selectedCities
            }
        } else {
            selectedCities + candidate
        }
    }

    val isReplay = initialCities.isNotEmpty()
    IosLiquidModal(
        onDismissRequest = { if (isReplay) onSkip() },
        dismissOnBackPress = isReplay,
        dismissOnClickOutside = false
    ) { _ ->
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .widthIn(max = 600.dp)
                .systemBarsPadding()
                .displayCutoutPadding()
                .imePadding()
                .padding(vertical = 12.dp)
                .heightIn(min = 240.dp, max = 690.dp)
                .clip(RoundedCornerShape(28.dp))
                .border(1.dp, ext.cardBorder, RoundedCornerShape(28.dp))
                .testTag("welcome_onboarding_dialog"),
            shape = RoundedCornerShape(28.dp),
            color = ext.dialogBackground
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp)
            ) {
                // Language & Quick Units Bar at top
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val langOptions = remember { listOf(AppLanguage.FRENCH, AppLanguage.ENGLISH) }
                    val isFrSelected = !activeLanguage.resolveIsEnglish()
                    LiquidGlassSegmentedBar(
                        items = langOptions,
                        selectedIndex = if (isFrSelected) 0 else 1,
                        onSelect = { idx ->
                            val lang = langOptions[idx]
                            activeLanguage = lang
                            onLanguageChange(lang)
                            if (!hasUserEditedSelection) {
                                selectedCities = if (lang == AppLanguage.FRENCH) {
                                    listOf(CityLocation.MERU)
                                } else {
                                    listOf(ONBOARDING_EN_PRESETS.first())
                                }
                            }
                        },
                        modifier = Modifier.weight(0.38f),
                        cornerRadius = 12.dp,
                        innerCornerRadius = 9.dp,
                        trackPadding = 3.dp,
                        itemSpacing = 3.dp,
                        itemMinHeight = segItemMinHeight,
                        accentColor = ext.accentCyan,
                        itemTestTag = { _, lang ->
                            if (lang == AppLanguage.FRENCH) "onboarding_lang_fr" else "onboarding_lang_en"
                        }
                    ) { _, lang, isHighlighted ->
                        Text(
                            text = if (lang == AppLanguage.FRENCH) "FR" else "EN",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isHighlighted) ext.accentCyan else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    // Quick Units Preset (°C • km/h vs °F • mph)
                    val isImperial = initialUnits.temperature == TemperatureUnit.FAHRENHEIT
                    val unitPresets = remember { listOf("°C • km/h", "°F • mph") }
                    LiquidGlassSegmentedBar(
                        items = unitPresets,
                        selectedIndex = if (isImperial) 1 else 0,
                        onSelect = { idx ->
                            if (idx == 0) {
                                onUnitsPresetChange(TemperatureUnit.CELSIUS, WindSpeedUnit.KMH)
                            } else {
                                onUnitsPresetChange(TemperatureUnit.FAHRENHEIT, WindSpeedUnit.MPH)
                            }
                        },
                        modifier = Modifier.weight(0.62f),
                        cornerRadius = 12.dp,
                        innerCornerRadius = 9.dp,
                        trackPadding = 3.dp,
                        itemSpacing = 3.dp,
                        itemMinHeight = segItemMinHeight,
                        accentColor = ext.accentCyan
                    ) { _, label, isHighlighted ->
                        AutoResizedText(
                            text = label,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            minFontSize = 8.5.sp,
                            color = if (isHighlighted) ext.accentCyan else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Scrollable middle body
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .background(ext.accentCyan.copy(alpha = 0.18f))
                                .border(1.dp, ext.accentCyan.copy(alpha = 0.45f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.WbSunny,
                                contentDescription = null,
                                tint = ext.accentAmber,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = tr("Bienvenue sur Météo Méru", "Welcome to Meteo Meru"),
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 18.sp
                                ),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = tr(
                                    "Choisissez votre ville principale pour des prévisions locales, radar et ciel nocturne.",
                                    "Pick your home city for hyper-local forecasts, rain radar & night sky."
                                ),
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 16.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    // Simple ↔ Expert terminology choice right in onboarding
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(ext.subtleSurface)
                            .border(1.dp, ext.subtleBorder, RoundedCornerShape(14.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                            Text(
                                text = tr("Style d'affichage météo", "Forecast reading style"),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                ),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (activeTerminologyMode == WeatherTerminologyMode.SIMPLE) {
                                    tr("Termes clairs et vue épurée", "Clear wording & clean view")
                                } else {
                                    tr("Vocabulaire pro et tous les outils", "Pro terms & full tools")
                                },
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        val termOptions = remember { listOf(WeatherTerminologyMode.SIMPLE, WeatherTerminologyMode.EXPERT) }
                        LiquidGlassSegmentedBar(
                            items = termOptions,
                            selectedIndex = termOptions.indexOf(activeTerminologyMode).coerceAtLeast(0),
                            onSelect = { idx ->
                                val mode = termOptions[idx]
                                activeTerminologyMode = mode
                                onTerminologyModeChange(mode)
                            },
                            cornerRadius = 12.dp,
                            innerCornerRadius = 9.dp,
                            trackPadding = 3.dp,
                            itemSpacing = 4.dp,
                            itemMinHeight = segItemMinHeight,
                            accentColor = ext.accentCyan,
                            itemTestTag = { _, mode -> "onboarding_terminology_${mode.name}" }
                        ) { _, mode, isHighlighted ->
                            Text(
                                text = mode.localizedLabel(),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (isHighlighted) FontWeight.Bold else FontWeight.Medium,
                                    fontSize = 12.sp
                                ),
                                color = if (isHighlighted) ext.accentCyan else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    // GPS Quick Toggle Card
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (useGpsAsStart) ext.accentAmber.copy(alpha = 0.14f) else ext.subtleSurface)
                            .border(
                                1.dp,
                                if (useGpsAsStart) ext.accentAmber else ext.subtleBorder,
                                RoundedCornerShape(14.dp)
                            )
                            .toggleable(
                                value = useGpsAsStart,
                                role = Role.Switch,
                                onValueChange = {
                                    if (useGpsAsStart) {
                                        pendingGpsEnable = false
                                        useGpsAsStart = false
                                    } else if (isGpsPermissionGranted) {
                                        useGpsAsStart = true
                                    } else {
                                        pendingGpsEnable = true
                                        onRequestGpsPermission()
                                    }
                                }
                            )
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(
                                imageVector = Icons.Rounded.MyLocation,
                                contentDescription = null,
                                tint = ext.accentAmber,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = tr("Utiliser ma position GPS au démarrage", "Use my GPS location on launch"),
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold, fontSize = 12.5.sp),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = tr(
                                        "Facultatif • premier plan uniquement, jamais enregistrée",
                                        "Optional • foreground only, never stored on disk"
                                    ),
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (useGpsAsStart) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = ext.accentAmber,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    // Global city search field
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = {
                            Text(
                                text = tr(
                                    "Rechercher une ville ou code postal (Paris, Lyon, Londres...)",
                                    "Search any city worldwide (London, New York, Paris, Tokyo...)"
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                                fontSize = 12.5.sp
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = null,
                                tint = ext.accentCyan,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        trailingIcon = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (isSearchingRemote) {
                                    CircularProgressIndicator(
                                        color = ext.accentCyan,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { searchQuery = "" }) {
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
                        keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = ext.accentCyan,
                            unfocusedBorderColor = ext.subtleBorder,
                            focusedTextColor = MaterialTheme.colorScheme.onSurface,
                            unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                            cursorColor = ext.accentCyan
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("onboarding_search_input")
                    )

                    if (searchQuery.isNotBlank()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (searchSuggestions.isEmpty() && !isSearchingRemote) {
                                Text(
                                    text = tr("Aucune ville trouvée pour « $searchQuery ».", "No city found for \"$searchQuery\"."),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                searchSuggestions.take(6).forEach { suggestion ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(ext.subtleSurface)
                                            .border(1.dp, ext.subtleBorder, RoundedCornerShape(12.dp))
                                            .clickable {
                                                toggleCity(suggestion)
                                                searchQuery = ""
                                                focusManager.clearFocus()
                                            }
                                            .padding(horizontal = 12.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = suggestion.localizedDisplayName(),
                                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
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
                                        Icon(
                                            imageVector = Icons.Rounded.Add,
                                            contentDescription = tr("Ajouter", "Add"),
                                            tint = ext.accentCyan,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Selected cities summary
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = tr("MES VILLES SÉLECTIONNÉES (${selectedCities.size})", "SELECTED CITIES (${selectedCities.size})"),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.7.sp,
                                fontSize = 10.5.sp
                            ),
                            color = ext.accentCyan
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            selectedCities.forEachIndexed { idx, city ->
                                val canRemove = selectedCities.size > 1
                                Box(
                                    modifier = Modifier
                                        .heightIn(min = 44.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .then(
                                            if (canRemove) {
                                                Modifier
                                                    .semantics { role = Role.Button }
                                                    .clickable { toggleCity(city) }
                                            } else {
                                                Modifier
                                            }
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = ext.accentCyan.copy(alpha = 0.16f),
                                        border = BorderStroke(1.dp, ext.accentCyan.copy(alpha = 0.55f))
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.LocationOn,
                                                contentDescription = null,
                                                tint = ext.accentCyan,
                                                modifier = Modifier.size(13.dp)
                                            )
                                            Text(
                                                text = if (idx == 0) {
                                                    "${city.localizedDisplayName()} • ${tr("Principale", "Primary")}"
                                                } else {
                                                    city.localizedDisplayName()
                                                },
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            if (canRemove) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Close,
                                                    contentDescription = tr("Retirer", "Remove"),
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(13.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Quick-pick curated chips
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = tr("SUGGESTIONS RAPIDES", "QUICK PICKS"),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.7.sp,
                                fontSize = 10.5.sp
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            presets.forEach { preset ->
                                val alreadyAdded = selectedCities.any { CityFavoritesManager.isSameCity(it, preset) }
                                Box(
                                    modifier = Modifier
                                        .heightIn(min = 44.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .semantics {
                                            role = Role.Button
                                            selected = alreadyAdded
                                        }
                                        .clickable { toggleCity(preset) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (alreadyAdded) ext.accentCyan.copy(alpha = 0.14f) else ext.subtleSurface,
                                        border = BorderStroke(
                                            1.dp,
                                            if (alreadyAdded) ext.accentCyan.copy(alpha = 0.5f) else ext.subtleBorder
                                        )
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (alreadyAdded) Icons.Rounded.Check else Icons.Rounded.Add,
                                                contentDescription = null,
                                                tint = if (alreadyAdded) ext.accentCyan else MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(12.dp)
                                            )
                                            Text(
                                                text = preset.localizedDisplayName(),
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Bottom CTA Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = onSkip,
                        modifier = Modifier.testTag("onboarding_skip_button")
                    ) {
                        Text(
                            text = tr("Passer", "Skip"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    Button(
                        onClick = { onComplete(selectedCities, useGpsAsStart) },
                        colors = ButtonDefaults.buttonColors(containerColor = ext.accentCyan),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.testTag("onboarding_start_button")
                    ) {
                        Text(
                            text = tr("Commencer", "Get Started"),
                            color = if (ext.isDark) Color(0xFF0B192C) else Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                    }
                }
            }
        }
    }
}
