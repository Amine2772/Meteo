package fr.meteomeru.app.ui.screens

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.core.content.edit
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.data.model.MeruWeatherReport
import fr.meteomeru.app.data.model.ModelConsensusSummary
import fr.meteomeru.app.data.model.WeatherSource
import fr.meteomeru.app.data.repository.IWeatherRepository
import fr.meteomeru.app.data.repository.WeatherRepository
import fr.meteomeru.app.util.AppStrings
import fr.meteomeru.app.util.CityFavoritesManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

@Immutable
sealed interface WeatherUiState {
    object Loading : WeatherUiState
    @Immutable
    data class Success(val report: MeruWeatherReport) : WeatherUiState
    @Immutable
    data class Error(val message: String) : WeatherUiState
}

class WeatherViewModel @JvmOverloads constructor(
    @Volatile private var repository: IWeatherRepository = WeatherRepository()
) : ViewModel() {

    private val _uiState = MutableStateFlow<WeatherUiState>(WeatherUiState.Loading)
    val uiState: StateFlow<WeatherUiState> = _uiState.asStateFlow()

    private val _selectedSource = MutableStateFlow(WeatherSource.AROME_HD)
    val selectedSource: StateFlow<WeatherSource> = _selectedSource.asStateFlow()

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private val _effects3DEnabled = MutableStateFlow(true)
    val effects3DEnabled: StateFlow<Boolean> = _effects3DEnabled.asStateFlow()

    // Multi-city and Geolocation state
    private val _cities = MutableStateFlow<List<CityLocation>>(CityLocation.DEFAULT_PRESETS)
    val cities: StateFlow<List<CityLocation>> = _cities.asStateFlow()

    private val _selectedCityIndex = MutableStateFlow(1) // Defaults to Méru (index 1)
    val selectedCityIndex: StateFlow<Int> = _selectedCityIndex.asStateFlow()

    private val _cityReports = MutableStateFlow<Map<String, MeruWeatherReport>>(emptyMap())
    val cityReports: StateFlow<Map<String, MeruWeatherReport>> = _cityReports.asStateFlow()

    private val _cityErrors = MutableStateFlow<Map<String, String>>(emptyMap())
    val cityErrors: StateFlow<Map<String, String>> = _cityErrors.asStateFlow()

    private val _cityNetworkFallbackIds = MutableStateFlow<Set<String>>(emptySet())
    val cityNetworkFallbackIds: StateFlow<Set<String>> = _cityNetworkFallbackIds.asStateFlow()

    private val _modelComparisons = MutableStateFlow<Map<String, ModelConsensusSummary>>(emptyMap())
    val modelComparisons: StateFlow<Map<String, ModelConsensusSummary>> = _modelComparisons.asStateFlow()

    private val _isLoadingComparison = MutableStateFlow(false)
    val isLoadingComparison: StateFlow<Boolean> = _isLoadingComparison.asStateFlow()

    private val _isRefreshingAllCities = MutableStateFlow(false)
    val isRefreshingAllCities: StateFlow<Boolean> = _isRefreshingAllCities.asStateFlow()

    private var comparisonJob: Job? = null
    private var autoComparisonJob: Job? = null
    @Volatile
    private var comparisonCityId: String? = null
    private val autoComparisonAttemptedAtMs = ConcurrentHashMap<String, Long>()
    private var allFavoritesRefreshJob: Job? = null

    private val _currentGpsLocation = MutableStateFlow<CityLocation?>(null)
    val currentGpsLocation: StateFlow<CityLocation?> = _currentGpsLocation.asStateFlow()

    private val _isGpsPermissionGranted = MutableStateFlow(false)
    val isGpsPermissionGranted: StateFlow<Boolean> = _isGpsPermissionGranted.asStateFlow()

    private val _isCitiesInitialized = MutableStateFlow(repository !is WeatherRepository)
    val isCitiesInitialized: StateFlow<Boolean> = _isCitiesInitialized.asStateFlow()

    // Real-time Internet connectivity state from NetworkConnectivityHelper
    val isOnline: StateFlow<Boolean> = fr.meteomeru.app.util.NetworkConnectivityHelper.isOnline

    private val lastFetchTimes = ConcurrentHashMap<String, Long>()
    private val activeFetchJobs = ConcurrentHashMap<String, Job>()
    private val activeForcedFetchKeys = ConcurrentHashMap.newKeySet<String>()
    private val activeFetchCoords = ConcurrentHashMap<String, Pair<Double, Double>>()
    private var languageRebuildJob: Job? = null
    private var neighborPreloadJob: Job? = null
    private var citySwitchFetchJob: Job? = null
    private var manualGpsRefreshJob: Job? = null
    private var spaceWeatherRefreshJob: Job? = null
    private val manualRefreshGen = java.util.concurrent.atomic.AtomicLong(0L)
    @Volatile
    private var hasFetchedInitialGps = false

    private val isCustomRepository: Boolean = repository !is WeatherRepository
    @Volatile
    private var hasInitializedCities: Boolean = false
    @Volatile
    private var hasUserChangedEffects3D: Boolean = false
    @Volatile
    private var hasUserChangedSource: Boolean = false
    @Volatile
    private var appContextRef: Context? = null

    init {
        if (isCustomRepository) {
            loadWeather()
        }

        // Automatically refresh active city with live data ONLY when connectivity transitions offline -> online
        viewModelScope.launch {
            _isCitiesInitialized.first { it }
            var wasOffline = !fr.meteomeru.app.util.NetworkConnectivityHelper.isOnline.value
            fr.meteomeru.app.util.NetworkConnectivityHelper.isOnline.collect { online ->
                if (online && wasOffline) {
                    wasOffline = false
                    val activeCity = _cities.value.getOrNull(_selectedCityIndex.value)
                    activeCity?.let { loadWeatherForCity(it, forceRefresh = true) }
                } else if (!online) {
                    wasOffline = true
                }
            }
        }
    }

    fun initCities(context: Context) {
        if (hasInitializedCities) return
        hasInitializedCities = true
        val appContext = context.applicationContext ?: context
        appContextRef = appContext

        // Instant local cache & preferences restore on IO dispatcher: zero main-thread blocking on frame 0
        viewModelScope.launch {
            val (saved, validIdx, effectsEnabled, savedSource) = withContext(Dispatchers.IO) {
                if (!isCustomRepository) {
                    val db = fr.meteomeru.app.data.local.AppDatabase.getInstance(appContext)
                    val dao = db.weatherCacheDao()
                    repository = WeatherRepository(cacheDao = dao)
                    // Prune SQLite cache entries older than 48h (matching maxCacheAgeMs) + purge legacy GPS cache rows
                    fr.meteomeru.app.util.runSuspendCatching { dao.clearExpired(System.currentTimeMillis() - 48L * 3600_000L) }
                    fr.meteomeru.app.util.runSuspendCatching { dao.deleteGpsRows() }
                    fr.meteomeru.app.data.api.NetworkClient.initHttpCache(appContext)
                    fr.meteomeru.app.data.api.NetworkClient.warmUp()
                }

                val prefs = appContext.getSharedPreferences("meteo_meru_ui_prefs", Context.MODE_PRIVATE)
                val fxEnabled = prefs.getBoolean("effects_3d_enabled", true)
                val persistedSource = fr.meteomeru.app.util.WeatherPreferencesManager.getWeatherSource(appContext)

                val favs = CityFavoritesManager.getFavoriteCities(appContext)
                val lastIdx = CityFavoritesManager.getLastSelectedCityIndex(appContext)
                val idx = lastIdx.coerceIn(0, (favs.size - 1).coerceAtLeast(0))
                InitRestoreState(favs, idx, fxEnabled, persistedSource)
            }

            if (!hasUserChangedEffects3D) {
                _effects3DEnabled.value = effectsEnabled
            }
            if (!hasUserChangedSource) {
                _selectedSource.value = savedSource
            }
            // Preserve any live GPS city already resolved before IO restore finished
            val alreadyResolvedGps = _currentGpsLocation.value
            val mergedSaved = if (alreadyResolvedGps != null) {
                saved.map { if (it.isGps) alreadyResolvedGps else it }
            } else {
                saved
            }
            _cities.value = mergedSaved
            _selectedCityIndex.value = validIdx
            _isCitiesInitialized.value = true

            // Stale-While-Revalidate (TTL 10 min): display local Room cache immediately (< 50 ms)
            // and trigger a silent background network refresh ONLY if missing or older than 10 min.
            val activeCity = mergedSaved.getOrNull(validIdx)
            if (activeCity != null) {
                val targetSource = _selectedSource.value
                val effectiveExpectedSource = if (
                    targetSource == WeatherSource.AROME_HD &&
                    !fr.meteomeru.app.data.repository.WeatherRepository.isMetropolitanFrance(activeCity)
                ) {
                    WeatherSource.BEST_MATCH
                } else {
                    targetSource
                }
                val activeCached = withContext(Dispatchers.IO) {
                    repository.getCachedReportForLocation(activeCity, targetSource)
                }
                val hasMatchingSource = activeCached != null && activeCached.activeSource == effectiveExpectedSource
                if (activeCached != null) {
                    val initialMap = _cityReports.value.toMutableMap()
                    initialMap[activeCity.id] = activeCached
                    _cityReports.value = initialMap
                    _uiState.value = WeatherUiState.Success(activeCached)
                    if (hasMatchingSource) {
                        activeCached.cacheTimestamp?.let { ts ->
                            lastFetchTimes[fetchKey(activeCity.id, targetSource.id)] = ts
                        }
                    }
                }
                val needsLayerUpgrade = activeCached != null &&
                    activeCached.hourly.any { !it.isDay && it.cloudCoverLowPercent == null }
                if (activeCached == null || !hasMatchingSource || needsLayerUpgrade || shouldRevalidateCache(
                        cacheTimestampMs = activeCached.cacheTimestamp,
                        nowMs = System.currentTimeMillis(),
                        forceRefresh = false
                    )
                ) {
                    loadWeatherForCity(
                        activeCity,
                        forceRefresh = false,
                        bypassCacheTtl = !hasMatchingSource || needsLayerUpgrade
                    )
                } else if (!activeCached.spaceWeather.isLiveData) {
                    refreshLiveSpaceWeatherSilently()
                }
            }

            // Defer preloading STRICTLY to immediate neighbor tabs (index - 1 and index + 1)
            // instead of fetching all favorite cities on startup (saves battery, bandwidth & API quota).
            neighborPreloadJob?.cancel()
            neighborPreloadJob = viewModelScope.launch {
                delay(1400L)
                preloadImmediateNeighbors(_selectedCityIndex.value)
            }
        }
    }

    private fun preloadImmediateNeighbors(centerIndex: Int) {
        val list = _cities.value
        val neighborIndices = listOf(centerIndex - 1, centerIndex + 1)
            .filter { it in list.indices && it != centerIndex }
        val neighborCities = neighborIndices
            .map { list[it] }
            .filter { !shouldSkipUnresolvedGpsFetch(it) }

        if (neighborCities.isEmpty()) {
            neighborPreloadJob?.cancel()
            neighborPreloadJob = null
            return
        }

        neighborPreloadJob?.cancel()
        neighborPreloadJob = viewModelScope.launch {
            // Debounce rapid consecutive city switches so we never flood network/Room/JSON during fast navigation
            delay(650L)
            val targetSource = _selectedSource.value
            val cachedNeighbors = withContext(Dispatchers.IO) {
                buildMap {
                    neighborCities.forEach { city ->
                        if (!_cityReports.value.containsKey(city.id)) {
                            repository.getCachedReportForLocation(city, targetSource)?.let { cached ->
                                put(city.id, cached)
                            }
                        }
                    }
                }
            }
            if (cachedNeighbors.isNotEmpty() && _selectedSource.value == targetSource) {
                val currentCityIds = _cities.value.mapTo(HashSet()) { it.id }
                val merged = _cityReports.value.toMutableMap()
                cachedNeighbors.forEach { (id, rep) ->
                    if (id in currentCityIds && id !in merged) merged[id] = rep
                }
                _cityReports.value = merged
            }

            if (_selectedSource.value != targetSource) return@launch
            val currentCityIds = _cities.value.mapTo(HashSet()) { it.id }
            neighborCities.forEach { city ->
                if (city.id in currentCityIds && _selectedSource.value == targetSource) {
                    loadWeatherForCity(city)
                    delay(350L)
                }
            }
        }
    }

    private fun refreshLiveSpaceWeatherSilently() {
        if (isCustomRepository || spaceWeatherRefreshJob?.isActive == true) return
        spaceWeatherRefreshJob = viewModelScope.launch {
            val liveSpace = WeatherBatchOrchestrator.fetchLiveSpaceWeatherSilently()
            if (liveSpace != null && liveSpace.isLiveData) {
                val updatedMap = _cityReports.value.mapValues { (_, rep) ->
                    if (!rep.spaceWeather.isLiveData) rep.copy(spaceWeather = liveSpace) else rep
                }
                _cityReports.value = updatedMap
                val activeCityId = _cities.value.getOrNull(_selectedCityIndex.value)?.id
                val activeUpdated = activeCityId?.let { updatedMap[it] }
                if (activeUpdated != null && _uiState.value is WeatherUiState.Success) {
                    _uiState.value = WeatherUiState.Success(activeUpdated)
                }
            }
        }
    }

    fun setGpsPermissionGranted(granted: Boolean) {
        _isGpsPermissionGranted.value = granted
    }

    fun toggleEffects3D(enabled: Boolean, context: Context? = null) {
        hasUserChangedEffects3D = true
        _effects3DEnabled.value = enabled
        val appCtx = context?.applicationContext ?: context
        if (appCtx != null) {
            viewModelScope.launch(Dispatchers.IO) {
                appCtx.getSharedPreferences("meteo_meru_ui_prefs", Context.MODE_PRIVATE).edit {
                    putBoolean("effects_3d_enabled", enabled)
                }
            }
        }
    }

    private fun cancelAndRemoveFetchJob(key: String, job: Job) {
        job.cancel()
        if (activeFetchJobs.remove(key, job)) {
            activeForcedFetchKeys.remove(key)
            activeFetchCoords.remove(key)
        }
    }

    fun clearCacheAndRefresh() {
        viewModelScope.launch {
            languageRebuildJob?.cancel()
            spaceWeatherRefreshJob?.cancel()
            neighborPreloadJob?.cancel()
            allFavoritesRefreshJob?.cancel()
            citySwitchFetchJob?.cancel()
            manualGpsRefreshJob?.cancel()
            autoComparisonJob?.cancel()
            comparisonJob?.cancel()
            comparisonCityId = null
            autoComparisonAttemptedAtMs.clear()
            activeFetchJobs.entries.toList().forEach { (key, job) ->
                cancelAndRemoveFetchJob(key, job)
            }
            activeForcedFetchKeys.clear()
            activeFetchCoords.clear()
            lastFetchTimes.clear()
            _cityReports.value = emptyMap()
            _cityErrors.value = emptyMap()
            _cityNetworkFallbackIds.value = emptySet()
            _modelComparisons.value = emptyMap()
            _uiState.value = WeatherUiState.Loading
            withContext(Dispatchers.IO) {
                repository.clearCache()
                appContextRef?.let { ctx ->
                    fr.meteomeru.app.data.api.LightPollutionAtlasService.clearAllCaches(ctx)
                    runCatching { java.io.File(ctx.cacheDir, "shared_weather").deleteRecursively() }
                }
            }
            loadWeather(forceRefresh = true)
        }
    }

    fun fetchInitialGpsIfNeeded(context: Context) {
        if (hasFetchedInitialGps) return
        hasFetchedInitialGps = true
        val appCtx = context.applicationContext ?: context
        viewModelScope.launch {
            delay(450)
            val loc = fr.meteomeru.app.util.runSuspendCatching {
                fr.meteomeru.app.util.LocationServiceHelper.getCurrentLocation(appCtx)
            }.getOrNull()
            if (loc != null) {
                updateGpsLocation(loc)
            }
        }
    }

    private fun invalidateModelComparisonForCity(cityId: String) {
        autoComparisonJob?.cancel()
        autoComparisonJob = null
        autoComparisonAttemptedAtMs.remove(cityId)
        if (comparisonCityId == cityId) {
            comparisonJob?.cancel()
            comparisonJob = null
            comparisonCityId = null
            _isLoadingComparison.value = false
        }
        if (_modelComparisons.value.containsKey(cityId)) {
            val nextComp = _modelComparisons.value.toMutableMap()
            nextComp.remove(cityId)
            _modelComparisons.value = nextComp
        }
    }

    /**
     * Fetches AROME HD, Multi-Sources, and ECMWF in parallel for [city] to build a
     * side-by-side consensus comparison without altering the user's active weather source.
     */
    fun loadModelComparison(city: CityLocation) {
        autoComparisonJob?.cancel()
        val prevComp = comparisonJob
        comparisonCityId = city.id
        autoComparisonAttemptedAtMs[city.id] = System.currentTimeMillis()
        val job = viewModelScope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
            val myJob = coroutineContext[Job]
            _isLoadingComparison.value = true
            try {
                val summary = WeatherBatchOrchestrator.fetchModelComparisonConsensus(repository, city)
                val latestGps = if (city.isGps) _currentGpsLocation.value else null
                val gpsDrifted = city.isGps && latestGps != null && (
                    kotlin.math.abs(latestGps.latitude - city.latitude) >= 0.01 ||
                        kotlin.math.abs(latestGps.longitude - city.longitude) >= 0.01
                    )
                if (summary != null && !gpsDrifted && _cities.value.any { it.id == city.id }) {
                    val updated = _modelComparisons.value.toMutableMap()
                    updated[city.id] = summary
                    _modelComparisons.value = updated
                }
            } finally {
                if (comparisonJob === myJob) {
                    comparisonJob = null
                    comparisonCityId = null
                    _isLoadingComparison.value = false
                }
            }
        }
        comparisonJob = job
        prevComp?.cancel()
        job.start()
    }

    /**
     * Triggers a debounced, rate-limited background multi-model comparison for the active [city]
     * when online and not yet cached, without contending with initial frame render or rapid swipes.
     */
    fun requestAutoModelComparisonIfNeeded(city: CityLocation) {
        if (!isOnline.value) return
        if (_modelComparisons.value.containsKey(city.id)) return
        if (comparisonJob?.isActive == true && comparisonCityId == city.id) return
        if (_cities.value.getOrNull(_selectedCityIndex.value)?.id != city.id) return
        val now = System.currentTimeMillis()
        val lastAttempt = autoComparisonAttemptedAtMs[city.id] ?: 0L
        if (lastAttempt > 0L && (now - lastAttempt) in 0L until STALE_WHILE_REVALIDATE_TTL_MS) {
            return
        }
        val prevAuto = autoComparisonJob
        val job = viewModelScope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
            val myJob = coroutineContext[Job]
            try {
                delay(1200L)
                if (!isOnline.value) return@launch
                if (_modelComparisons.value.containsKey(city.id)) return@launch
                if (comparisonJob?.isActive == true && comparisonCityId == city.id) return@launch
                val activeCity = _cities.value.getOrNull(_selectedCityIndex.value)
                if (activeCity?.id != city.id) return@launch
                val attemptNow = System.currentTimeMillis()
                val prev = autoComparisonAttemptedAtMs[city.id] ?: 0L
                if (prev > 0L && (attemptNow - prev) in 0L until STALE_WHILE_REVALIDATE_TTL_MS) {
                    return@launch
                }
                loadModelComparison(activeCity)
            } finally {
                if (autoComparisonJob === myJob) {
                    autoComparisonJob = null
                }
            }
        }
        autoComparisonJob = job
        prevAuto?.cancel()
        job.start()
    }

    /**
     * Refreshes all saved favorite cities in parallel so the user can compare live temperatures
     * across every city in CityFavoritesDialog and CityTabBar with a single tap.
     */
    fun refreshAllFavoriteCities() {
        allFavoritesRefreshJob?.cancel()
        allFavoritesRefreshJob = viewModelScope.launch {
            val myJob = coroutineContext[Job]
            _isRefreshingAllCities.value = true
            try {
                val targetSource = _selectedSource.value
                val targets = _cities.value.filter { !shouldSkipUnresolvedGpsFetch(it) }
                if (targets.isEmpty()) return@launch

                val fetchedPairs = WeatherBatchOrchestrator.fetchFavoriteCitiesBatch(
                    repository = repository,
                    targets = targets,
                    targetSource = targetSource
                )

                // Discard stale batch if user switched weather model while batch was in flight
                if (_selectedSource.value != targetSource) return@launch
                val currentCityIds = _cities.value.mapTo(HashSet()) { it.id }

                val mergedReports = _cityReports.value.toMutableMap()
                val clearedErrors = _cityErrors.value.toMutableMap()
                var updatedFallbacks = _cityNetworkFallbackIds.value
                val activeCityId = _cities.value.getOrNull(_selectedCityIndex.value)?.id
                val widgetTarget = fr.meteomeru.app.util.WeatherPreferencesManager.resolveWidgetTargetCity(
                    cities = _cities.value,
                    preferredCityId = fr.meteomeru.app.util.WeatherPreferencesManager.widgetAlertCityIdFlow.value
                )
                var widgetReport: MeruWeatherReport? = null

                fetchedPairs.forEach { (city, rep) ->
                    if (rep != null && city.id in currentCityIds) {
                        val latestGps = if (city.isGps) _currentGpsLocation.value else null
                        val gpsDrifted = city.isGps && (
                            latestGps == null ||
                                kotlin.math.abs(latestGps.latitude - city.latitude) >= 0.01 ||
                                kotlin.math.abs(latestGps.longitude - city.longitude) >= 0.01
                            )
                        if (gpsDrifted) return@forEach
                        val ts = rep.cacheTimestamp ?: System.currentTimeMillis()
                        lastFetchTimes[fetchKey(city.id, targetSource.id)] = ts
                        mergedReports[city.id] = rep
                        clearedErrors.remove(city.id)
                        if (rep.isFromCache) {
                            updatedFallbacks = updatedFallbacks + city.id
                        } else {
                            if (city.id in updatedFallbacks) {
                                updatedFallbacks = updatedFallbacks - city.id
                            }
                            invalidateModelComparisonForCity(city.id)
                        }
                        if (city.id == activeCityId) {
                            _uiState.value = WeatherUiState.Success(rep)
                        }
                        if (city.id == widgetTarget.id && !rep.isFromCache) {
                            widgetReport = rep
                        }
                    }
                }

                _cityReports.value = mergedReports
                _cityErrors.value = clearedErrors
                _cityNetworkFallbackIds.value = updatedFallbacks

                val ctx = appContextRef
                val reportForWidget = widgetReport
                if (ctx != null && reportForWidget != null) {
                    WeatherBatchOrchestrator.syncWidgetAsync(viewModelScope, ctx, widgetTarget, reportForWidget)
                }
            } finally {
                if (allFavoritesRefreshJob === myJob) {
                    _isRefreshingAllCities.value = false
                }
            }
        }
    }

    /**
     * Updates the city monitored by the Glance home widget and WorkManager background alerts,
     * syncing the home widget immediately if a report for that city is already available.
     */
    fun syncWidgetForSelectedCity(context: Context, preferredCityId: String?) {
        val appCtx = context.applicationContext ?: context
        fr.meteomeru.app.util.WeatherPreferencesManager.setWidgetAlertCityId(appCtx, preferredCityId)
        val targetCity = fr.meteomeru.app.util.WeatherPreferencesManager.resolveWidgetTargetCity(
            cities = _cities.value,
            preferredCityId = preferredCityId
        )
        val existingReport = _cityReports.value[targetCity.id]
        if (existingReport != null) {
            WeatherBatchOrchestrator.syncWidgetAsync(viewModelScope, appCtx, targetCity, existingReport)
        } else {
            loadWeatherForCity(targetCity, forceRefresh = false)
        }
    }

    private fun cancelStaleBackgroundFetches(keepCityIds: Set<String>) {
        activeFetchJobs.entries.toList().forEach { (key, job) ->
            val cityId = cityIdFromFetchKey(key)
            if (cityId !in keepCityIds && job.isActive) {
                cancelAndRemoveFetchJob(key, job)
            }
        }
    }

    fun selectCityIndex(index: Int, context: Context? = null) {
        val currentList = _cities.value
        if (index in currentList.indices) {
            _selectedCityIndex.value = index
            if (context != null) {
                val appCtx = context.applicationContext ?: context
                CityFavoritesManager.setLastSelectedCityIndexAsync(appCtx, index)
            }
            val targetCity = currentList[index]
            if (!targetCity.isGps) {
                manualGpsRefreshJob?.cancel()
            }
            // Cancel in-flight fetches for distant cities the user already flicked past (prevents HTTP/GC storms)
            val keepIds = buildSet {
                add(targetCity.id)
                currentList.getOrNull(index - 1)?.id?.let { add(it) }
                currentList.getOrNull(index + 1)?.id?.let { add(it) }
            }
            cancelStaleBackgroundFetches(keepIds)

            val existing = _cityReports.value[targetCity.id]
            val existingErr = _cityErrors.value[targetCity.id]
            autoComparisonJob?.cancel()
            if (comparisonCityId != null && comparisonCityId != targetCity.id) {
                comparisonJob?.cancel()
                comparisonJob = null
                comparisonCityId = null
                _isLoadingComparison.value = false
            }
            citySwitchFetchJob?.cancel()
            when {
                existing != null -> {
                    _uiState.value = WeatherUiState.Success(existing)
                    citySwitchFetchJob = viewModelScope.launch {
                        if (!isCustomRepository) delay(180L)
                        loadWeatherForCity(targetCity, forceRefresh = false)
                    }
                }
                existingErr != null -> {
                    _uiState.value = WeatherUiState.Error(existingErr)
                    citySwitchFetchJob = viewModelScope.launch {
                        if (!isCustomRepository) delay(180L)
                        loadWeatherForCity(targetCity, forceRefresh = false)
                    }
                }
                else -> {
                    _uiState.value = WeatherUiState.Loading
                    // Instant Room cache lookup (< 50 ms) before debounced live network refresh
                    citySwitchFetchJob = viewModelScope.launch {
                        val targetSource = _selectedSource.value
                        val cached = fr.meteomeru.app.util.runSuspendCatching {
                            withContext(Dispatchers.IO) {
                                repository.getCachedReportForLocation(targetCity, targetSource)
                            }
                        }.getOrNull()
                        if (cached != null &&
                            _selectedSource.value == targetSource &&
                            _cities.value.any { it.id == targetCity.id } &&
                            _cityReports.value[targetCity.id] == null
                        ) {
                            val merged = _cityReports.value.toMutableMap()
                            merged[targetCity.id] = cached
                            _cityReports.value = merged
                            if (cached.activeSource == targetSource) {
                                cached.cacheTimestamp?.let { ts ->
                                    lastFetchTimes[fetchKey(targetCity.id, targetSource.id)] = ts
                                }
                            }
                            if (_cities.value.getOrNull(_selectedCityIndex.value)?.id == targetCity.id) {
                                _uiState.value = WeatherUiState.Success(cached)
                            }
                        }
                        if (!isCustomRepository) delay(180L)
                        if (_selectedSource.value == targetSource && _cities.value.any { it.id == targetCity.id }) {
                            loadWeatherForCity(targetCity, forceRefresh = false)
                        }
                    }
                }
            }
            preloadImmediateNeighbors(index)
        }
    }

    /**
     * Single-flow manual Pull-to-Refresh for the GPS tab:
     * Sets `isRefreshing = true` synchronously (Material 3 PullToRefreshBox contract),
     * resolves fresh GPS coordinates first, then runs a single forced weather fetch without racing.
     */
    fun refreshGpsCity(context: Context, fallbackCity: CityLocation) {
        val appCtx = context.applicationContext ?: context
        val gpsRefreshGen = manualRefreshGen.incrementAndGet()
        _isRefreshing.value = true
        manualGpsRefreshJob?.cancel()
        manualGpsRefreshJob = viewModelScope.launch {
            val myJob = coroutineContext[Job]
            var delegatedToLoad = false
            try {
                val freshLoc = try {
                    fr.meteomeru.app.util.LocationServiceHelper.getCurrentLocation(appCtx)
                } catch (ce: kotlinx.coroutines.CancellationException) {
                    throw ce
                } catch (_: Exception) {
                    null
                }
                val targetCity = if (freshLoc != null) {
                    _currentGpsLocation.value = freshLoc
                    val currentList = _cities.value.toMutableList()
                    val gpsIdx = currentList.indexOfFirst { it.isGps }
                    if (gpsIdx >= 0) {
                        currentList[gpsIdx] = freshLoc
                        _cities.value = currentList
                    }
                    val gpsPrefix = "${freshLoc.id}|"
                    lastFetchTimes.keys.filter { it.startsWith(gpsPrefix) }.forEach { lastFetchTimes.remove(it) }
                    invalidateModelComparisonForCity(freshLoc.id)
                    freshLoc
                } else {
                    fallbackCity
                }
                val startedNew = launchWeatherForCity(targetCity, forceRefresh = true)
                if (startedNew) {
                    delegatedToLoad = true
                } else {
                    activeFetchJobs["${targetCity.id}|${_selectedSource.value.id}"]?.join()
                }
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } finally {
                if (manualGpsRefreshJob === myJob) {
                    manualGpsRefreshJob = null
                }
                if (!delegatedToLoad && manualRefreshGen.get() == gpsRefreshGen) {
                    _isRefreshing.value = false
                }
            }
        }
    }

    fun updateGpsLocation(location: CityLocation, showRefreshSpinner: Boolean = false) {
        val prevLoc = _currentGpsLocation.value
        val movedFar = prevLoc == null ||
            kotlin.math.abs(prevLoc.latitude - location.latitude) >= 0.01 ||
            kotlin.math.abs(prevLoc.longitude - location.longitude) >= 0.01
        _currentGpsLocation.value = location
        val currentList = _cities.value.toMutableList()
        val gpsIdx = currentList.indexOfFirst { it.isGps }
        if (gpsIdx >= 0) {
            currentList[gpsIdx] = location
            _cities.value = currentList
            // Invalidate prior GPS TTL timestamps & stale in-memory report ONLY when coordinates moved meaningfully
            if (movedFar) {
                val gpsPrefix = "${location.id}|"
                lastFetchTimes.keys.filter { it.startsWith(gpsPrefix) }.forEach { lastFetchTimes.remove(it) }
                if (_cityReports.value.containsKey(location.id)) {
                    val nextReports = _cityReports.value.toMutableMap()
                    nextReports.remove(location.id)
                    _cityReports.value = nextReports
                }
                invalidateModelComparisonForCity(location.id)
            }
            if (_selectedCityIndex.value == gpsIdx) {
                loadWeatherForCity(
                    city = location,
                    forceRefresh = showRefreshSpinner,
                    bypassCacheTtl = movedFar || showRefreshSpinner
                )
            }
        }
    }

    fun addFavoriteCity(city: CityLocation, context: Context) {
        val current = _cities.value
        val updated = if (current.none { CityFavoritesManager.isSameCity(it, city) }) {
            current + city
        } else {
            current
        }
        _cities.value = updated
        val appCtx = context.applicationContext ?: context
        CityFavoritesManager.saveFavoriteCitiesAsync(appCtx, updated)
        val newIdx = updated.indexOfFirst { CityFavoritesManager.isSameCity(it, city) }
        if (newIdx >= 0) {
            selectCityIndex(newIdx, appCtx)
        }
    }

    /**
     * Removes a favorite city while accurately preserving or adjusting `_selectedCityIndex`:
     * - Removing a city BEFORE the currently displayed index decrements `_selectedCityIndex` so the
     *   same city stays displayed without silently jumping to the next tab.
     * - Removing the currently displayed city selects the clamped replacement and immediately loads it.
     */
    fun removeFavoriteCity(cityId: String, context: Context) {
        val previousList = _cities.value
        if (previousList.count { !it.isGps } <= 1) return
        val removedIdx = previousList.indexOfFirst { it.id == cityId }
        val oldSelectedIdx = _selectedCityIndex.value

        val updated = previousList.filterNot { it.id == cityId && !it.isGps }
        if (updated.size == previousList.size || updated.none { !it.isGps }) return
        _cities.value = updated

        val appCtx = context.applicationContext ?: context
        CityFavoritesManager.saveFavoriteCitiesAsync(appCtx, updated)
        if (!isCustomRepository) {
            WeatherBatchOrchestrator.deleteCityCacheAsync(viewModelScope, appCtx, cityId)
        }

        // Cancel any in-flight jobs and reclaim memory caches for the removed city
        citySwitchFetchJob?.cancel()
        neighborPreloadJob?.cancel()
        autoComparisonJob?.cancel()
        autoComparisonAttemptedAtMs.remove(cityId)
        if (comparisonCityId == cityId) {
            comparisonJob?.cancel()
            comparisonCityId = null
        }
        val removedPrefix = "$cityId|"
        activeFetchJobs.entries.toList().forEach { (key, job) ->
            if (key.startsWith(removedPrefix)) {
                cancelAndRemoveFetchJob(key, job)
            }
        }
        lastFetchTimes.keys.filter { it.startsWith(removedPrefix) }.forEach { lastFetchTimes.remove(it) }
        if (_cityReports.value.containsKey(cityId)) {
            val nextReports = _cityReports.value.toMutableMap()
            nextReports.remove(cityId)
            _cityReports.value = nextReports
        }
        val nextErrors = _cityErrors.value.toMutableMap()
        nextErrors.remove(cityId)
        _cityErrors.value = nextErrors
        if (cityId in _cityNetworkFallbackIds.value) {
            _cityNetworkFallbackIds.value = _cityNetworkFallbackIds.value - cityId
        }
        if (_modelComparisons.value.containsKey(cityId)) {
            val nextComp = _modelComparisons.value.toMutableMap()
            nextComp.remove(cityId)
            _modelComparisons.value = nextComp
        }

        if (updated.isEmpty()) return

        val nextIndex = computeSelectedIndexAfterRemoval(
            removedIndex = removedIdx,
            currentSelectedIndex = oldSelectedIdx,
            newListSize = updated.size
        )

        if (removedIdx == oldSelectedIdx || oldSelectedIdx >= updated.size) {
            selectCityIndex(nextIndex, appCtx)
        } else if (nextIndex != oldSelectedIdx) {
            _selectedCityIndex.value = nextIndex
            CityFavoritesManager.setLastSelectedCityIndexAsync(appCtx, nextIndex)
        }
        if (fr.meteomeru.app.util.WeatherPreferencesManager.widgetAlertCityIdFlow.value == cityId) {
            syncWidgetForSelectedCity(appCtx, null)
        }
    }

    /**
     * Reorders favorite cities (keeping GPS fixed at index 0) while tracking the active city's new index.
     */
    fun moveFavoriteCity(fromIndex: Int, toIndex: Int, context: Context) {
        val previousList = _cities.value
        val activeCityId = previousList.getOrNull(_selectedCityIndex.value)?.id
        val updated = CityFavoritesManager.reorderListPreservingGps(previousList, fromIndex, toIndex)
        if (updated == previousList) return

        _cities.value = updated
        val appCtx = context.applicationContext ?: context
        CityFavoritesManager.saveFavoriteCitiesAsync(appCtx, updated)
        if (activeCityId != null) {
            val newSelectedIdx = updated.indexOfFirst { it.id == activeCityId }
            if (newSelectedIdx in updated.indices && newSelectedIdx != _selectedCityIndex.value) {
                _selectedCityIndex.value = newSelectedIdx
                CityFavoritesManager.setLastSelectedCityIndexAsync(appCtx, newSelectedIdx)
            }
        }
    }

    fun loadWeatherForCity(
        city: CityLocation,
        forceRefresh: Boolean = false,
        bypassCacheTtl: Boolean = false
    ) {
        launchWeatherForCity(city, forceRefresh, bypassCacheTtl)
    }

    internal fun shouldSkipUnresolvedGpsFetch(city: CityLocation): Boolean =
        city.isGps && (!_isGpsPermissionGranted.value || _currentGpsLocation.value == null)

    private fun launchWeatherForCity(
        city: CityLocation,
        forceRefresh: Boolean = false,
        bypassCacheTtl: Boolean = false
    ): Boolean {
        if (!isCustomRepository && shouldSkipUnresolvedGpsFetch(city)) {
            return false
        }
        val targetSource = _selectedSource.value
        val cacheKey = fetchKey(city.id, targetSource.id)
        val now = System.currentTimeMillis()
        val existingReport = _cityReports.value[city.id]
        val shouldBypassTtl = forceRefresh || bypassCacheTtl

        // Stale-While-Revalidate (10 min TTL): skip network fetch when data for this city + effective source is still fresh
        val effectiveExpectedSource = if (
            targetSource == WeatherSource.AROME_HD &&
            !fr.meteomeru.app.data.repository.WeatherRepository.isMetropolitanFrance(city)
        ) {
            WeatherSource.BEST_MATCH
        } else {
            targetSource
        }
        if (existingReport != null && existingReport.activeSource == effectiveExpectedSource) {
            val effectiveTimestamp = maxOf(
                lastFetchTimes[cacheKey] ?: 0L,
                existingReport.cacheTimestamp ?: 0L
            ).takeIf { it > 0L }
            if (!shouldRevalidateCache(effectiveTimestamp, now, shouldBypassTtl)) {
                val currentCity = _cities.value.getOrNull(_selectedCityIndex.value)
                if (currentCity?.id == city.id) {
                    _uiState.value = WeatherUiState.Success(existingReport)
                }
                if (!existingReport.spaceWeather.isLiveData) {
                    refreshLiveSpaceWeatherSilently()
                }
                return false
            }
        }

        // In-flight deduplication by cityId | source:
        // - Silent/background fetches coalesce onto any active fetch;
        // - Rapid double-taps on manual refresh ALSO coalesce onto an already-running manual fetch;
        // - A manual refresh preempts silent/bypassCacheTtl background fetches cleanly.
        val runningSameKey = activeFetchJobs[cacheKey]
        if (runningSameKey?.isActive == true) {
            val hasActiveManual = cacheKey in activeForcedFetchKeys
            val runningCoords = activeFetchCoords[cacheKey]
            val gpsCoordsChanged = city.isGps && runningCoords != null && (
                kotlin.math.abs(runningCoords.first - city.latitude) >= 0.01 ||
                    kotlin.math.abs(runningCoords.second - city.longitude) >= 0.01
                )
            if (!gpsCoordsChanged && (!shouldBypassTtl || hasActiveManual)) {
                return false
            }
        }

        // If switching weather model on the same city, cancel any older source fetch for this city
        val cityPrefix = "${city.id}|"
        activeFetchJobs.entries.toList().forEach { (key, job) ->
            if (key.startsWith(cityPrefix) && key != cacheKey && job.isActive) {
                cancelAndRemoveFetchJob(key, job)
            }
        }

        // Only activate PullToRefreshBox / RotatingRefreshButton on explicit manual refresh!
        // Generation counter prevents an older cancelled refresh from prematurely clearing a newer spinner.
        val didSetRefreshing = forceRefresh
        if (forceRefresh) {
            invalidateModelComparisonForCity(city.id)
        }
        val myRefreshGen = if (didSetRefreshing) manualRefreshGen.incrementAndGet() else 0L
        if (didSetRefreshing) {
            _isRefreshing.value = true
        }
        val refreshStartedAtMs = System.currentTimeMillis()

        val job = viewModelScope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
            val myJob = coroutineContext[Job]
            if (shouldBypassTtl && _cityErrors.value.containsKey(city.id)) {
                val cleared = _cityErrors.value.toMutableMap()
                cleared.remove(city.id)
                _cityErrors.value = cleared
            }
            try {
                val report = withContext(Dispatchers.IO) {
                    repository.getWeatherForLocation(city, targetSource, forceRefresh = shouldBypassTtl)
                }
                // Discard stale response if user switched model, removed this city, or GPS drifted while in flight
                val latestGps = if (city.isGps) _currentGpsLocation.value else null
                val gpsDrifted = city.isGps && latestGps != null && (
                    kotlin.math.abs(latestGps.latitude - city.latitude) >= 0.01 ||
                        kotlin.math.abs(latestGps.longitude - city.longitude) >= 0.01
                    )
                if (_selectedSource.value != targetSource || _cities.value.none { it.id == city.id } || gpsDrifted) {
                    return@launch
                }
                val fetchedAt = report.cacheTimestamp ?: System.currentTimeMillis()
                lastFetchTimes[cacheKey] = fetchedAt
                val newMap = _cityReports.value.toMutableMap()
                newMap[city.id] = report
                _cityReports.value = newMap

                if (_cityErrors.value.containsKey(city.id)) {
                    val cleared = _cityErrors.value.toMutableMap()
                    cleared.remove(city.id)
                    _cityErrors.value = cleared
                }
                if (report.isFromCache) {
                    _cityNetworkFallbackIds.value = _cityNetworkFallbackIds.value + city.id
                } else if (city.id in _cityNetworkFallbackIds.value) {
                    _cityNetworkFallbackIds.value = _cityNetworkFallbackIds.value - city.id
                }

                val currentCity = _cities.value.getOrNull(_selectedCityIndex.value)
                if (currentCity?.id == city.id) {
                    _uiState.value = WeatherUiState.Success(report)
                }
                if (forceRefresh && !report.isFromCache) {
                    requestAutoModelComparisonIfNeeded(city)
                }

                // Sync Glance home screen widget strictly for the user's configured widget/alerts city
                val ctx = appContextRef
                if (ctx != null && !report.isFromCache) {
                    val widgetTarget = fr.meteomeru.app.util.WeatherPreferencesManager.resolveWidgetTargetCity(
                        cities = _cities.value,
                        preferredCityId = fr.meteomeru.app.util.WeatherPreferencesManager.widgetAlertCityIdFlow.value
                    )
                    if (city.id == widgetTarget.id) {
                        fr.meteomeru.app.widget.WeatherWidgetUpdater.saveAndRefreshWidget(ctx, city, report)
                    }
                }
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (_: Exception) {
                val latestGps = if (city.isGps) _currentGpsLocation.value else null
                val gpsDrifted = city.isGps && latestGps != null && (
                    kotlin.math.abs(latestGps.latitude - city.latitude) >= 0.01 ||
                        kotlin.math.abs(latestGps.longitude - city.longitude) >= 0.01
                    )
                if (_selectedSource.value != targetSource || _cities.value.none { it.id == city.id } || gpsDrifted) {
                    return@launch
                }
                // Strict offline cache fallback ONLY for this exact city.id — NEVER reuse another city's report
                val exactCityCache = fr.meteomeru.app.util.runSuspendCatching {
                    withContext(Dispatchers.IO) {
                        repository.getCachedReportForLocation(city, targetSource)
                    }
                }.getOrNull()
                if (exactCityCache != null) {
                    val cachedMarked = if (exactCityCache.isFromCache) {
                        exactCityCache
                    } else {
                        exactCityCache.copy(isFromCache = true)
                    }
                    val newMap = _cityReports.value.toMutableMap()
                    newMap[city.id] = cachedMarked
                    _cityReports.value = newMap
                    _cityNetworkFallbackIds.value = _cityNetworkFallbackIds.value + city.id
                    val currentCity = _cities.value.getOrNull(_selectedCityIndex.value)
                    if (currentCity?.id == city.id) {
                        _uiState.value = WeatherUiState.Success(cachedMarked)
                    }
                } else {
                    val errorMsg = AppStrings.tr(
                        "Impossible de charger les données météorologiques de ${city.localizedDisplayName()}. Vérifiez votre connexion Internet.",
                        "Unable to load weather data for ${city.localizedDisplayName()}. Check your Internet connection."
                    )
                    val updatedErrors = _cityErrors.value.toMutableMap()
                    updatedErrors[city.id] = errorMsg
                    _cityErrors.value = updatedErrors

                    val currentCity = _cities.value.getOrNull(_selectedCityIndex.value)
                    if (currentCity?.id == city.id && _cityReports.value[city.id] == null) {
                        _uiState.value = WeatherUiState.Error(errorMsg)
                    }
                }
            } finally {
                if (myJob != null && activeFetchJobs.remove(cacheKey, myJob)) {
                    activeForcedFetchKeys.remove(cacheKey)
                    activeFetchCoords.remove(cacheKey)
                }
                val isLatestManualRefresh = didSetRefreshing && manualRefreshGen.get() == myRefreshGen
                if (isLatestManualRefresh) {
                    // Guarantee Compose observes isRefreshing=true across frames before retracting PullToRefreshBox
                    if (coroutineContext[Job]?.isActive == true) {
                        val remainingMs = 320L - (System.currentTimeMillis() - refreshStartedAtMs)
                        if (remainingMs > 0L) {
                            try {
                                kotlinx.coroutines.delay(remainingMs)
                            } catch (_: kotlinx.coroutines.CancellationException) {
                                // Proceed immediately to clear indicator when cancelled
                            }
                        }
                    }
                    if (manualRefreshGen.get() == myRefreshGen) {
                        _isRefreshing.value = false
                    }
                }
            }
        }
        // Register new job BEFORE cancelling the previous one so no race exists in activeFetchJobs or _isRefreshing
        activeFetchJobs[cacheKey] = job
        activeFetchCoords[cacheKey] = city.latitude to city.longitude
        if (forceRefresh) {
            activeForcedFetchKeys.add(cacheKey)
        } else {
            activeForcedFetchKeys.remove(cacheKey)
        }
        runningSameKey?.cancel()
        job.start()
        return true
    }

    internal fun registerCitiesForTest(extraCities: List<CityLocation>) {
        _cities.value = (_cities.value + extraCities).distinctBy { it.id }
    }

    fun loadWeather(forceRefresh: Boolean = false) {
        val currentCity = _cities.value.getOrNull(_selectedCityIndex.value) ?: CityLocation.MERU
        loadWeatherForCity(currentCity, forceRefresh = forceRefresh)
    }

    fun completeOnboarding(
        context: Context,
        chosenCities: List<CityLocation>,
        selectGps: Boolean
    ) {
        val appCtx = context.applicationContext ?: context
        val fixed = chosenCities
            .filter { !it.isGps }
            .distinctBy { it.id }
            .ifEmpty { listOf(CityLocation.MERU) }
        val gpsEntry = _currentGpsLocation.value ?: CityLocation.GPS_LOCATION
        val finalList = listOf(gpsEntry) + fixed
        val keptIds = finalList.map { it.id }.toSet()
        activeFetchJobs.entries.toList().forEach { (key, job) ->
            val cityId = cityIdFromFetchKey(key)
            if (cityId !in keptIds) {
                cancelAndRemoveFetchJob(key, job)
            }
        }
        _cityReports.value = _cityReports.value.filterKeys { it in keptIds }
        _cityErrors.value = _cityErrors.value.filterKeys { it in keptIds }
        _modelComparisons.value = _modelComparisons.value.filterKeys { it in keptIds }
        _cities.value = finalList
        CityFavoritesManager.saveFavoriteCitiesAsync(appCtx, finalList)
        fr.meteomeru.app.util.WeatherPreferencesManager.setOnboardingCompleted(appCtx, true)
        val targetIdx = if (selectGps && _isGpsPermissionGranted.value) 0 else 1
        selectCityIndex(targetIdx, appCtx)
    }

    @Volatile
    private var lastResolvedIsEnglish: Boolean? = null

    fun syncResolvedLanguageIfChanged(context: Context, isEnglishNow: Boolean) {
        val prev = lastResolvedIsEnglish
        lastResolvedIsEnglish = isEnglishNow
        if (prev != null && prev != isEnglishNow) {
            onLanguageChanged(context)
        }
    }

    fun onLanguageChanged(context: Context) {
        val appCtx = context.applicationContext ?: context
        lastFetchTimes.clear()
        repository.invalidateInMemoryReportCaches()
        fr.meteomeru.app.data.api.NoaaSpaceWeatherService.clearCache()
        _modelComparisons.value = emptyMap()
        _cityErrors.value = emptyMap()
        val targetSource = _selectedSource.value
        val snapshotCities = _cities.value
        val activeCity = snapshotCities.getOrNull(_selectedCityIndex.value)
        val loadedCityIds = _cityReports.value.keys.toSet()

        // Cancel any in-flight fetches built for the old language so refresh isn't dropped
        allFavoritesRefreshJob?.cancel()
        autoComparisonJob?.cancel()
        autoComparisonAttemptedAtMs.clear()
        comparisonJob?.cancel()
        comparisonCityId = null
        neighborPreloadJob?.cancel()
        citySwitchFetchJob?.cancel()
        manualGpsRefreshJob?.cancel()
        activeFetchJobs.entries.toList().forEach { (key, job) ->
            cancelAndRemoveFetchJob(key, job)
        }

        // Rebuild all loaded cities from Room DTOs immediately (works 100% offline in <50ms)
        val langChangeAtMs = System.currentTimeMillis()
        languageRebuildJob?.cancel()
        if (loadedCityIds.isNotEmpty()) {
            languageRebuildJob = viewModelScope.launch(Dispatchers.IO) {
                val rebuilt = WeatherBatchOrchestrator.rebuildCachedReportsForLanguage(
                    repository = repository,
                    cities = snapshotCities,
                    loadedCityIds = loadedCityIds,
                    targetSource = targetSource
                )
                if (rebuilt.isNotEmpty()) {
                    withContext(Dispatchers.Main.immediate) {
                        // Ignore stale rebuild if user switched weather model meanwhile
                        if (_selectedSource.value != targetSource) return@withContext
                        val updatedMap = _cityReports.updateAndGet { currentMap ->
                            if (currentMap.isEmpty()) currentMap
                            else {
                                val next = currentMap.toMutableMap()
                                for ((cityId, report) in rebuilt) {
                                    val existing = next[cityId] ?: continue
                                    // Skip overwrite ONLY if a fresh live report arrived AFTER the language switch started
                                    val existingIsLive = !existing.isFromCache
                                    val existingTs = existing.cacheTimestamp ?: 0L
                                    val rebuiltTs = report.cacheTimestamp ?: 0L
                                    if (existingIsLive && existingTs > langChangeAtMs) continue
                                    next[cityId] = if (existingIsLive && existingTs == rebuiltTs) {
                                        report.copy(isFromCache = existing.isFromCache)
                                    } else {
                                        report
                                    }
                                }
                                next
                            }
                        }
                        val current = _cities.value.getOrNull(_selectedCityIndex.value)
                        current?.id?.let { cid ->
                            updatedMap[cid]?.let { rep ->
                                _uiState.value = WeatherUiState.Success(rep)
                            }
                        }
                        val widgetTarget = fr.meteomeru.app.util.WeatherPreferencesManager.resolveWidgetTargetCity(
                            cities = _cities.value,
                            preferredCityId = fr.meteomeru.app.util.WeatherPreferencesManager.widgetAlertCityIdFlow.value
                        )
                        widgetTarget.let { targetCity ->
                            updatedMap[targetCity.id]?.let { widgetRep ->
                                fr.meteomeru.app.util.runSuspendCatching {
                                    fr.meteomeru.app.widget.WeatherWidgetUpdater.saveAndRefreshWidget(
                                        context = appCtx,
                                        city = targetCity,
                                        report = widgetRep
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (activeCity != null) {
            launchWeatherForCity(activeCity, forceRefresh = false, bypassCacheTtl = true)
            requestAutoModelComparisonIfNeeded(activeCity)
        }
    }

    fun selectSource(source: WeatherSource) {
        hasUserChangedSource = true
        if (_selectedSource.value != source) {
            _selectedSource.value = source
            languageRebuildJob?.cancel()
            neighborPreloadJob?.cancel()
            allFavoritesRefreshJob?.cancel()
            citySwitchFetchJob?.cancel()
            manualGpsRefreshJob?.cancel()
            // Drop cached reports, stale errors & fallback flags belonging to the previous model
            val keptReports = _cityReports.value.filter { (cityId, report) ->
                val city = _cities.value.firstOrNull { it.id == cityId }
                val expected = if (
                    source == WeatherSource.AROME_HD &&
                    city != null &&
                    !fr.meteomeru.app.data.repository.WeatherRepository.isMetropolitanFrance(city)
                ) {
                    WeatherSource.BEST_MATCH
                } else {
                    source
                }
                report.activeSource == expected
            }
            if (keptReports.size != _cityReports.value.size) {
                _cityReports.value = keptReports
            }
            _cityErrors.value = emptyMap()
            _cityNetworkFallbackIds.value = emptySet()
            val currentCityId = _cities.value.getOrNull(_selectedCityIndex.value)?.id
            val currentReport = currentCityId?.let { keptReports[it] }
            _uiState.value = if (currentReport != null) {
                WeatherUiState.Success(currentReport)
            } else {
                WeatherUiState.Loading
            }
            // Cancel all in-flight fetches belonging to the previous model so stale data cannot race back
            activeFetchJobs.entries.toList().forEach { (key, job) ->
                if (!key.endsWith("|${source.id}")) {
                    cancelAndRemoveFetchJob(key, job)
                }
            }
            appContextRef?.let { fr.meteomeru.app.util.WeatherPreferencesManager.setWeatherSource(it, source) }
            loadWeather(forceRefresh = true)
        }
    }

    private data class InitRestoreState(
        val cities: List<CityLocation>,
        val selectedIndex: Int,
        val effectsEnabled: Boolean,
        val weatherSource: WeatherSource
    )

    companion object {
        const val STALE_WHILE_REVALIDATE_TTL_MS = 10L * 60L * 1000L

        /**
         * Collision-safe composite key (`cityId|sourceId`) that never breaks on underscores inside
         * city IDs (`city_meru`) or weather source IDs (`best_match`, `ecmwf_ifs025`).
         */
        internal fun fetchKey(cityId: String, sourceId: String): String = "$cityId|$sourceId"

        internal fun cityIdFromFetchKey(key: String): String = key.substringBefore("|")

        /**
         * Stale-While-Revalidate cache freshness rule (10-minute TTL):
         * - Returns `true` when `forceRefresh` is requested or no valid timestamp exists.
         * - Returns `false` when cached data is strictly fresher than 10 minutes.
         */
        fun shouldRevalidateCache(
            cacheTimestampMs: Long?,
            nowMs: Long,
            forceRefresh: Boolean
        ): Boolean {
            if (forceRefresh) return true
            if (cacheTimestampMs == null || cacheTimestampMs <= 0L) return true
            val ageMs = nowMs - cacheTimestampMs
            return ageMs < 0L || ageMs >= STALE_WHILE_REVALIDATE_TTL_MS
        }

        /**
         * Pure index adjustment calculation when a favorite city is removed.
         */
        fun computeSelectedIndexAfterRemoval(
            removedIndex: Int,
            currentSelectedIndex: Int,
            newListSize: Int
        ): Int {
            if (newListSize <= 0) return 0
            return when {
                removedIndex < 0 -> currentSelectedIndex.coerceIn(0, newListSize - 1)
                removedIndex < currentSelectedIndex -> (currentSelectedIndex - 1).coerceIn(0, newListSize - 1)
                removedIndex == currentSelectedIndex -> currentSelectedIndex.coerceIn(0, newListSize - 1)
                else -> currentSelectedIndex.coerceIn(0, newListSize - 1)
            }
        }
    }
}

