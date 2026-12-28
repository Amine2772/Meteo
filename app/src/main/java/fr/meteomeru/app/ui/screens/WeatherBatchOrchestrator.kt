package fr.meteomeru.app.ui.screens

import android.content.Context
import fr.meteomeru.app.data.api.NoaaSpaceWeatherService
import fr.meteomeru.app.data.local.AppDatabase
import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.data.model.MeruWeatherReport
import fr.meteomeru.app.data.model.ModelConsensusSummary
import fr.meteomeru.app.data.model.SpaceWeatherInfo
import fr.meteomeru.app.data.model.WeatherSource
import fr.meteomeru.app.data.repository.IWeatherRepository
import fr.meteomeru.app.util.runSuspendCatching
import fr.meteomeru.app.widget.WeatherWidgetUpdater
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.withContext

/**
 * Self-contained IO orchestration helpers extracted from [WeatherViewModel] for
 * multi-model consensus comparisons, bounded favorite-city batch refreshes,
 * live space-weather updates, Room cache deletion, and Glance widget sync.
 */
internal object WeatherBatchOrchestrator {

    suspend fun fetchModelComparisonConsensus(
        repository: IWeatherRepository,
        city: CityLocation
    ): ModelConsensusSummary? {
        val sources = if (fr.meteomeru.app.data.repository.WeatherRepository.isMetropolitanFrance(city)) {
            WeatherSource.entries
        } else {
            listOf(WeatherSource.BEST_MATCH, WeatherSource.ECMWF)
        }
        val results = withContext(Dispatchers.IO) {
            coroutineScope {
                sources.map { src ->
                    async {
                        val rep = try {
                            repository.getForecastComparisonReport(city, src)
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (_: Exception) {
                            repository.getCachedReportForLocation(city, src)
                        }
                        src to rep
                    }
                }.awaitAll()
            }
        }
        val validMap = LinkedHashMap<WeatherSource, MeruWeatherReport>(3)
        results.forEach { (src, rep) ->
            if (rep != null) validMap[src] = rep
        }
        return if (validMap.isNotEmpty()) ModelConsensusSummary.compute(city.id, validMap) else null
    }

    suspend fun fetchFavoriteCitiesBatch(
        repository: IWeatherRepository,
        targets: List<CityLocation>,
        targetSource: WeatherSource
    ): List<Pair<CityLocation, MeruWeatherReport?>> = withContext(Dispatchers.IO) {
        // Pre-warm global NOAA space weather once before fanning out across cities
        runSuspendCatching {
            NoaaSpaceWeatherService.fetchSpaceWeather(forceRefresh = true)
        }
        val sem = Semaphore(3)
        coroutineScope {
            targets.map { city ->
                async {
                    sem.acquire()
                    try {
                        val rep = try {
                            repository.getWeatherForLocation(city, targetSource, forceRefresh = true)
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (_: Exception) {
                            repository.getCachedReportForLocation(city, targetSource)
                        }
                        city to rep
                    } finally {
                        sem.release()
                    }
                }
            }.awaitAll()
        }
    }

    suspend fun fetchLiveSpaceWeatherSilently(): SpaceWeatherInfo? = withContext(Dispatchers.IO) {
        runSuspendCatching {
            NoaaSpaceWeatherService.fetchSpaceWeather()
        }.getOrNull()
    }

    suspend fun rebuildCachedReportsForLanguage(
        repository: IWeatherRepository,
        cities: List<CityLocation>,
        loadedCityIds: Set<String>,
        targetSource: WeatherSource
    ): Map<String, MeruWeatherReport> {
        val rebuilt = mutableMapOf<String, MeruWeatherReport>()
        for (city in cities) {
            if (city.id !in loadedCityIds) continue
            val rebuiltReport = runSuspendCatching {
                repository.getCachedReportForLocation(city, targetSource)
            }.getOrNull()
            if (rebuiltReport != null) {
                rebuilt[city.id] = rebuiltReport
            }
        }
        return rebuilt
    }

    fun syncWidgetAsync(
        scope: CoroutineScope,
        context: Context,
        city: CityLocation,
        report: MeruWeatherReport
    ) {
        scope.launch(Dispatchers.IO) {
            try {
                WeatherWidgetUpdater.saveAndRefreshWidgetNow(context, city, report)
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
            }
        }
    }

    fun deleteCityCacheAsync(
        scope: CoroutineScope,
        context: Context,
        cityId: String
    ) {
        scope.launch(Dispatchers.IO) {
            runSuspendCatching {
                AppDatabase.getInstance(context)
                    .weatherCacheDao()
                    .deleteByCityId(cityId)
            }
        }
    }
}
