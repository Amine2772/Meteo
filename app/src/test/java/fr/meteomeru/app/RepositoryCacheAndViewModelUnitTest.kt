package fr.meteomeru.app

import fr.meteomeru.app.data.api.ForecastResponseDto
import fr.meteomeru.app.data.model.AirQuality
import fr.meteomeru.app.data.model.WeatherSource
import fr.meteomeru.app.data.repository.WeatherRepository
import fr.meteomeru.app.ui.util.WeatherFormatters
import com.squareup.moshi.Moshi
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test


@OptIn(ExperimentalCoroutinesApi::class)
class RepositoryCacheAndViewModelUnitTest {
  @Test
  fun testMoshiParsingWithNullsInLists() {
    // Verifies the fix for 'Connexion météo interrompue' caused by nulls in Open-Meteo responses
    val moshi = Moshi.Builder().build()
    val adapter = moshi.adapter(ForecastResponseDto::class.java)

    val jsonSample = """
      {
        "latitude": 49.2372,
        "longitude": 2.1350,
        "current": {
          "temperature_2m": 15.6,
          "relative_humidity_2m": 72,
          "weather_code": 3
        },
        "hourly": {
          "time": ["2026-10-10T12:00", "2026-10-10T13:00", null],
          "temperature_2m": [15.6, null, 14.2],
          "relative_humidity_2m": [72, null, 80],
          "weather_code": [3, null, 2]
        },
        "daily": {
          "time": ["2026-10-10", "2026-10-11", "2026-10-12"],
          "weather_code": [3, 51, null],
          "temperature_2m_max": [16.5, 14.2, null],
          "temperature_2m_min": [10.1, 8.5, null],
          "uv_index_max": [null, null, null]
        }
      }
    """.trimIndent()

    val parsed = adapter.fromJson(jsonSample)
    assertNotNull(parsed)
    assertEquals(15.6, parsed?.current?.temperature ?: 0.0, 0.01)
    assertEquals(3, parsed?.hourly?.temperature?.size)
    assertEquals(null, parsed?.hourly?.temperature?.get(1))
    assertEquals(null, parsed?.daily?.temperatureMax?.get(2))
    assertEquals(null, parsed?.daily?.uvIndexMax?.get(0))
  }

  @Test
  fun testRepositoryUncachedReturnsNullWithoutSyntheticFallback() {
    val repo = WeatherRepository()
    val uncached = kotlinx.coroutines.runBlocking {
      repo.getCachedReportForLocation(fr.meteomeru.app.data.model.CityLocation.MERU, WeatherSource.AROME_HD)
    }
    assertEquals(null, uncached)
  }

  @Test
  fun testCitySearchEngineReliability() {
    val pool = fr.meteomeru.app.data.model.CityLocation.POPULAR_FRENCH_CITIES +
        fr.meteomeru.app.data.model.CityLocation.EASTER_EGG_CITIES
    val saved = fr.meteomeru.app.data.model.CityLocation.DEFAULT_PRESETS

    // 1. Search by French city name
    val lyonResults = fr.meteomeru.app.ui.components.CitySearchEngine.matchAndRankCities("Lyon", saved, pool, emptyList())
    assertTrue(lyonResults.isNotEmpty())
    assertEquals("Lyon", lyonResults.first().name)

    // 2. Search by postal code
    val postalResults = fr.meteomeru.app.ui.components.CitySearchEngine.matchAndRankCities("33000", saved, pool, emptyList())
    assertTrue(postalResults.isNotEmpty())
    assertEquals("Bordeaux", postalResults.first().name)

    // 3. Search with "St " abbreviation -> matches "Saint-..."
    val stMaloResults = fr.meteomeru.app.ui.components.CitySearchEngine.matchAndRankCities("St Malo", saved, pool, emptyList())
    assertTrue(stMaloResults.any { it.name.contains("Saint-Malo") })

    // 4. Multi-token query ("Paris 75")
    val multiTokenResults = fr.meteomeru.app.ui.components.CitySearchEngine.matchAndRankCities("Paris 75", saved, pool, emptyList())
    assertTrue(multiTokenResults.isNotEmpty())
    assertEquals("Paris", multiTokenResults.first().name)

    // 5. International city search
    val algerResults = fr.meteomeru.app.ui.components.CitySearchEngine.matchAndRankCities("Alger", saved, pool, emptyList())
    assertTrue(algerResults.isNotEmpty())
    assertEquals("Alger", algerResults.first().name)
  }

  @Test
  fun testDailyForecastModelNamePropagation() {
    // AROME_HD inside Metropolitan France: J0/J1 AROME HD 1.3 km, J2+ ARPEGE 10 km
    assertEquals(
      "AROME HD 1.3 km",
      WeatherRepository.resolveDailyModelName(WeatherSource.AROME_HD, dayIndex = 0, isMetropolitanFrance = true)
    )
    assertEquals(
      "AROME HD 1.3 km",
      WeatherRepository.resolveDailyModelName(WeatherSource.AROME_HD, dayIndex = 1, isMetropolitanFrance = true)
    )
    assertEquals(
      "ARPEGE 10 km",
      WeatherRepository.resolveDailyModelName(WeatherSource.AROME_HD, dayIndex = 2, isMetropolitanFrance = true)
    )
    // AROME_HD outside Metropolitan France falls back cleanly to global multi-sources
    assertEquals(
      "Multi-Sources Global",
      WeatherRepository.resolveDailyModelName(WeatherSource.AROME_HD, dayIndex = 0, isMetropolitanFrance = false)
    )
    // BEST_MATCH and ECMWF propagate their exact active model names for every day
    assertEquals(
      "Multi-Sources",
      WeatherRepository.resolveDailyModelName(WeatherSource.BEST_MATCH, dayIndex = 0, isMetropolitanFrance = true)
    )
    assertEquals(
      "ECMWF IFS 25 km",
      WeatherRepository.resolveDailyModelName(WeatherSource.ECMWF, dayIndex = 0, isMetropolitanFrance = true)
    )
    assertEquals(
      "ECMWF IFS 25 km",
      WeatherRepository.resolveDailyModelName(WeatherSource.ECMWF, dayIndex = 4, isMetropolitanFrance = false)
    )

    // Verify generated reports reflect the selected source rather than hardcoded AROME/ARPEGE
    val ecmwfReport = createTestSampleReport(WeatherSource.ECMWF)
    assertTrue(ecmwfReport.daily.isNotEmpty())
    ecmwfReport.daily.forEach { day ->
      assertEquals("ECMWF IFS 25 km", day.modelName)
    }

    val bestMatchReport = createTestSampleReport(WeatherSource.BEST_MATCH)
    assertTrue(bestMatchReport.daily.isNotEmpty())
    bestMatchReport.daily.forEach { day ->
      assertEquals("Multi-Sources", day.modelName)
    }
  }

  @Test
  fun testStrictPerCityCacheIsolation() {
    val testDispatcher = kotlinx.coroutines.test.UnconfinedTestDispatcher()
    kotlinx.coroutines.Dispatchers.setMain(testDispatcher)
    try {
      val meruSample = createTestSampleReport(WeatherSource.AROME_HD)
      val lyon = fr.meteomeru.app.data.model.CityLocation(
        id = "pop_lyon_jvm",
        name = "Lyon",
        postalCode = "69000",
        department = "Rhône (69)",
        region = "Auvergne-Rhône-Alpes",
        latitude = 45.7640,
        longitude = 4.8357
      )

      // 1. Repository memory cache never leaks Méru into Lyon when Lyon has no cached entry
      val repo = WeatherRepository()
      val cachedLyonBefore = kotlinx.coroutines.runBlocking {
        repo.getCachedReportForLocation(lyon, WeatherSource.AROME_HD)
      }
      assertEquals(null, cachedLyonBefore)

      // 2. ViewModel with failing network & no Lyon cache -> cityReports[lyon.id] stays null, cityErrors[lyon.id] is populated
      val failingNoCacheRepo = object : fr.meteomeru.app.data.repository.IWeatherRepository {
        override suspend fun getMeruWeather(source: WeatherSource) = meruSample
        override suspend fun getWeatherForLocation(
          location: fr.meteomeru.app.data.model.CityLocation,
          source: WeatherSource
        ): fr.meteomeru.app.data.model.MeruWeatherReport {
          if (location.id == lyon.id) throw java.io.IOException("Simulated offline for Lyon")
          return meruSample.copy(cityName = location.name, activeSource = source)
        }
        override suspend fun getCachedReportForLocation(
          location: fr.meteomeru.app.data.model.CityLocation,
          source: WeatherSource
        ): fr.meteomeru.app.data.model.MeruWeatherReport? {
          return if (location.id == fr.meteomeru.app.data.model.CityLocation.MERU.id) meruSample.copy(isFromCache = true) else null
        }
      }

      val vm = fr.meteomeru.app.ui.screens.WeatherViewModel(repository = failingNoCacheRepo)
      vm.registerCitiesForTest(listOf(lyon))
      kotlinx.coroutines.runBlocking {
        kotlinx.coroutines.withTimeout(3_000L) {
          vm.cityReports.first { it[fr.meteomeru.app.data.model.CityLocation.MERU.id] != null }
        }
      }
      assertNotNull(vm.cityReports.value[fr.meteomeru.app.data.model.CityLocation.MERU.id])

      vm.loadWeatherForCity(lyon, forceRefresh = true)
      kotlinx.coroutines.runBlocking {
        kotlinx.coroutines.withTimeout(3_000L) {
          vm.cityErrors.first { it.containsKey(lyon.id) }
        }
      }
      assertEquals("Lyon must NEVER inherit Méru's weather report", null, vm.cityReports.value[lyon.id])
      assertTrue(vm.cityErrors.value[lyon.id]?.contains("Lyon") == true)

      // 3. ViewModel with failing network & exact Lyon cache -> serves Lyon cached report flagged isFromCache=true
      val lyonCached = meruSample.copy(cityName = "Lyon", postalCode = "69000", isFromCache = false)
      val failingWithExactCacheRepo = object : fr.meteomeru.app.data.repository.IWeatherRepository {
        override suspend fun getMeruWeather(source: WeatherSource) = meruSample
        override suspend fun getWeatherForLocation(
          location: fr.meteomeru.app.data.model.CityLocation,
          source: WeatherSource
        ): fr.meteomeru.app.data.model.MeruWeatherReport {
          if (location.id == lyon.id) throw java.io.IOException("Simulated offline")
          return meruSample.copy(cityName = location.name, activeSource = source)
        }
        override suspend fun getCachedReportForLocation(
          location: fr.meteomeru.app.data.model.CityLocation,
          source: WeatherSource
        ): fr.meteomeru.app.data.model.MeruWeatherReport? {
          return if (location.id == lyon.id) lyonCached else null
        }
      }

      val vm2 = fr.meteomeru.app.ui.screens.WeatherViewModel(repository = failingWithExactCacheRepo)
      vm2.registerCitiesForTest(listOf(lyon))
      vm2.loadWeatherForCity(lyon, forceRefresh = true)
      kotlinx.coroutines.runBlocking {
        kotlinx.coroutines.withTimeout(3_000L) {
          vm2.cityReports.first { it[lyon.id] != null }
        }
      }
      val resolved = vm2.cityReports.value[lyon.id]
      assertNotNull(resolved)
      assertEquals("Lyon", resolved!!.cityName)
      assertTrue("Offline fallback must mark report isFromCache=true", resolved.isFromCache)
    } finally {
      kotlinx.coroutines.Dispatchers.resetMain()
    }
  }

  @Test
  fun testRemoveFavoriteCityIndexAdjustment() {
    // Removing a city BEFORE the currently active city shifts active index left by 1
    assertEquals(
      2,
      fr.meteomeru.app.ui.screens.WeatherViewModel.computeSelectedIndexAfterRemoval(
        removedIndex = 1,
        currentSelectedIndex = 3,
        newListSize = 4
      )
    )
    // Removing the currently active city at the end clamps cleanly to the new last index
    assertEquals(
      2,
      fr.meteomeru.app.ui.screens.WeatherViewModel.computeSelectedIndexAfterRemoval(
        removedIndex = 3,
        currentSelectedIndex = 3,
        newListSize = 3
      )
    )
    // Removing a city AFTER the currently active city keeps active index unchanged
    assertEquals(
      1,
      fr.meteomeru.app.ui.screens.WeatherViewModel.computeSelectedIndexAfterRemoval(
        removedIndex = 3,
        currentSelectedIndex = 1,
        newListSize = 3
      )
    )
  }

  @Test
  fun testFavoriteCityReorderPreservingGps() {
    val cities = fr.meteomeru.app.data.model.CityLocation.DEFAULT_PRESETS
    assertTrue(cities.size >= 3)
    assertTrue(cities.first().isGps)

    // Attempting to move GPS or move a city onto GPS index 0 must be a no-op
    val blockedMove = fr.meteomeru.app.util.CityFavoritesManager.reorderListPreservingGps(cities, 1, 0)
    assertEquals(cities.map { it.id }, blockedMove.map { it.id })

    // Reordering index 2 -> index 1 swaps favorites while keeping GPS locked at index 0
    val reordered = fr.meteomeru.app.util.CityFavoritesManager.reorderListPreservingGps(cities, 2, 1)
    assertTrue(reordered[0].isGps)
    assertEquals(cities[2].id, reordered[1].id)
    assertEquals(cities[1].id, reordered[2].id)
  }

  @Test
  fun testCityTimeZoneResolution() {
    val meruTz = WeatherRepository.resolveCityTimeZone(fr.meteomeru.app.data.model.CityLocation.MERU, "Europe/Paris")
    assertEquals("Europe/Paris", meruTz.id)

    val ny = fr.meteomeru.app.data.model.CityLocation(
      id = "int_ny",
      name = "New York",
      postalCode = "10001",
      department = "New York",
      region = "États-Unis",
      latitude = 40.7128,
      longitude = -74.0060
    )
    assertEquals("America/New_York", WeatherRepository.resolveCityTimeZone(ny, "America/New_York").id)

    val tokyo = fr.meteomeru.app.data.model.CityLocation(
      id = "int_tokyo",
      name = "Tokyo",
      postalCode = "100-0001",
      department = "Kanto",
      region = "Japon",
      latitude = 35.6762,
      longitude = 139.6503
    )
    assertEquals("Asia/Tokyo", WeatherRepository.resolveCityTimeZone(tokyo, "Asia/Tokyo").id)

    // Fallback from longitude when API timezone is omitted
    val fallbackTz = WeatherRepository.resolveCityTimeZone(ny, null)
    assertEquals(-5 * 3600 * 1000, fallbackTz.rawOffset)
  }

  @Test
  fun testRainViewerTileProjectionAndJsonParsing() {
    val (tx, ty) = fr.meteomeru.app.data.api.RainViewerService.latLonToTileXY(49.2372, 2.1350, zoom = 7)
    assertTrue("Méru tile X at z=7 should be ~64.7, got $tx", tx in 64.0..65.5)
    assertTrue("Méru tile Y at z=7 should be ~43.8, got $ty", ty in 43.0..44.5)

    // Verify 2026 RainViewer limits: color scheme 2 (Universal Blue) PNG & zoom capped at 7
    val urlZ7 = fr.meteomeru.app.data.api.RainViewerService.buildRadarTileUrl(
      host = "https://tilecache.rainviewer.com",
      framePath = "/v2/radar/1730000600",
      zoom = 7,
      x = 64,
      y = 43
    )
    assertEquals("https://tilecache.rainviewer.com/v2/radar/1730000600/256/7/64/43/2/1_1.png", urlZ7)

    val urlClamped = fr.meteomeru.app.data.api.RainViewerService.buildRadarTileUrl(
      host = "https://tilecache.rainviewer.com",
      framePath = "/v2/radar/1730000600",
      zoom = 9,
      x = 256,
      y = 172
    )
    assertEquals("https://tilecache.rainviewer.com/v2/radar/1730000600/256/7/64/43/2/1_1.png", urlClamped)

    val sampleJson = """
      {
        "host": "https://tilecache.rainviewer.com",
        "radar": {
          "past": [
            {"time": 1730000000, "path": "/v2/radar/1730000000"},
            {"time": 1730000600, "path": "/v2/radar/1730000600"}
          ],
          "nowcast": [
            {"time": 1730001200, "path": "/v2/radar/1730001200"}
          ]
        }
      }
    """.trimIndent()
    val timeline = fr.meteomeru.app.data.api.RainViewerService.parseWeatherMapsJson(sampleJson)
    assertNotNull(timeline)
    assertEquals("https://tilecache.rainviewer.com", timeline!!.host)
    // Free 2026 API uses radar.past only (nowcast ignored)
    assertEquals(2, timeline.frames.size)
    assertEquals(1, timeline.nowIndex)
    assertTrue(timeline.frames.all { !it.isNowcast })
  }

  @Test
  fun testStaleWhileRevalidate10MinuteTtl() {
    val now = 1_760_000_000_000L
    val ttl = fr.meteomeru.app.ui.screens.WeatherViewModel.STALE_WHILE_REVALIDATE_TTL_MS
    assertEquals(10L * 60L * 1000L, ttl)

    // 1. Fresh cache (< 10 min) skips silent background refresh
    assertEquals(
      false,
      fr.meteomeru.app.ui.screens.WeatherViewModel.shouldRevalidateCache(
        cacheTimestampMs = now - (4L * 60L * 1000L),
        nowMs = now,
        forceRefresh = false
      )
    )
    assertEquals(
      false,
      fr.meteomeru.app.ui.screens.WeatherViewModel.shouldRevalidateCache(
        cacheTimestampMs = now - ttl + 1000L,
        nowMs = now,
        forceRefresh = false
      )
    )

    // 2. Stale cache (>= 10 min), missing timestamp, or manual forceRefresh triggers refresh
    assertTrue(
      fr.meteomeru.app.ui.screens.WeatherViewModel.shouldRevalidateCache(
        cacheTimestampMs = now - ttl,
        nowMs = now,
        forceRefresh = false
      )
    )
    assertTrue(
      fr.meteomeru.app.ui.screens.WeatherViewModel.shouldRevalidateCache(
        cacheTimestampMs = null,
        nowMs = now,
        forceRefresh = false
      )
    )
    assertTrue(
      fr.meteomeru.app.ui.screens.WeatherViewModel.shouldRevalidateCache(
        cacheTimestampMs = now - 5_000L,
        nowMs = now,
        forceRefresh = true
      )
    )

    // 3. ViewModel honors 10-minute SWR TTL on non-forced loads and refreshes only when forced
    val testDispatcher = kotlinx.coroutines.test.UnconfinedTestDispatcher()
    kotlinx.coroutines.Dispatchers.setMain(testDispatcher)
    try {
      val fetchCount = java.util.concurrent.atomic.AtomicInteger(0)
      val baseReport = createTestSampleReport(WeatherSource.AROME_HD)
      val countingRepo = object : fr.meteomeru.app.data.repository.IWeatherRepository {
        override suspend fun getMeruWeather(source: WeatherSource) =
          getWeatherForLocation(fr.meteomeru.app.data.model.CityLocation.MERU, source)

        override suspend fun getWeatherForLocation(
          location: fr.meteomeru.app.data.model.CityLocation,
          source: WeatherSource
        ): fr.meteomeru.app.data.model.MeruWeatherReport {
          val n = fetchCount.incrementAndGet()
          return baseReport.copy(
            cityName = location.name,
            activeSource = source,
            isFromCache = false,
            cacheTimestamp = System.currentTimeMillis() - 10L + n
          )
        }

        override suspend fun getCachedReportForLocation(
          location: fr.meteomeru.app.data.model.CityLocation,
          source: WeatherSource
        ): fr.meteomeru.app.data.model.MeruWeatherReport? = null
      }

      val vm = fr.meteomeru.app.ui.screens.WeatherViewModel(repository = countingRepo)
      kotlinx.coroutines.runBlocking {
        kotlinx.coroutines.withTimeout(3_000L) {
          vm.cityReports.first { it[fr.meteomeru.app.data.model.CityLocation.MERU.id] != null }
        }
      }
      assertEquals(1, fetchCount.get())

      // Immediate non-forced load must hit SWR fresh cache and NOT fire another network call
      vm.loadWeatherForCity(fr.meteomeru.app.data.model.CityLocation.MERU, forceRefresh = false)
      testDispatcher.scheduler.advanceUntilIdle()
      assertEquals(1, fetchCount.get())

      // Explicit manual refresh bypasses TTL and fetches once more
      val prevTimestamp = vm.cityReports.value[fr.meteomeru.app.data.model.CityLocation.MERU.id]?.cacheTimestamp ?: 0L
      vm.loadWeatherForCity(fr.meteomeru.app.data.model.CityLocation.MERU, forceRefresh = true)
      kotlinx.coroutines.runBlocking {
        kotlinx.coroutines.withTimeout(3_000L) {
          vm.cityReports.first {
            fetchCount.get() >= 2 &&
              (it[fr.meteomeru.app.data.model.CityLocation.MERU.id]?.cacheTimestamp ?: 0L) >= prevTimestamp
          }
        }
      }
      assertEquals(2, fetchCount.get())
    } finally {
      kotlinx.coroutines.Dispatchers.resetMain()
    }
  }

  @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

  @Test
  fun testInFlightRequestDeduplication() {
    // 1. Repository InFlightRequestDeduplicator coalesces concurrent identical cityId+source calls
    val deduplicator = fr.meteomeru.app.data.repository.InFlightRequestDeduplicator<String, String>()
    val networkCalls = java.util.concurrent.atomic.AtomicInteger(0)

    kotlinx.coroutines.runBlocking {
      val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
      val leaderStarted = kotlinx.coroutines.CompletableDeferred<Unit>()
      val queuedCallers = java.util.concurrent.atomic.AtomicInteger(0)

      val sameKeyJobs = List(5) {
        async(kotlinx.coroutines.Dispatchers.Default) {
          queuedCallers.incrementAndGet()
          deduplicator.execute("meru_60_arome_hd") {
            val callNum = networkCalls.incrementAndGet()
            leaderStarted.complete(Unit)
            gate.await()
            "report_arome_$callNum"
          }
        }
      }

      leaderStarted.await()
      while (queuedCallers.get() < 5) {
        kotlinx.coroutines.delay(5)
      }
      kotlinx.coroutines.delay(50)
      // Distinct key (same city, different model) runs independently without blocking on AROME key
      val otherKeyResult = deduplicator.execute("meru_60_ecmwf") {
        networkCalls.incrementAndGet()
        "report_ecmwf"
      }
      assertEquals("report_ecmwf", otherKeyResult)

      gate.complete(Unit)
      val results = sameKeyJobs.map { it.await() }
      assertEquals(listOf("report_arome_1", "report_arome_1", "report_arome_1", "report_arome_1", "report_arome_1"), results)
      assertEquals("5 concurrent identical calls + 1 distinct call must execute exactly 2 network calls", 2, networkCalls.get())
    }

    // 2. ViewModel deduplicates double-tap refresh for the exact same cityId + source
    val testDispatcher = kotlinx.coroutines.test.UnconfinedTestDispatcher()
    kotlinx.coroutines.Dispatchers.setMain(testDispatcher)
    try {
      val lyon = fr.meteomeru.app.data.model.CityLocation(
        id = "dedup_lyon",
        name = "Lyon",
        postalCode = "69000",
        department = "Rhône (69)",
        region = "Auvergne-Rhône-Alpes",
        latitude = 45.7640,
        longitude = 4.8357
      )
      val lyonCalls = java.util.concurrent.atomic.AtomicInteger(0)
      val releaseLyon = kotlinx.coroutines.CompletableDeferred<Unit>()
      val lyonStarted = kotlinx.coroutines.CompletableDeferred<Unit>()
      val baseReport = createTestSampleReport(WeatherSource.AROME_HD)

      val slowRepo = object : fr.meteomeru.app.data.repository.IWeatherRepository {
        override suspend fun getMeruWeather(source: WeatherSource) = baseReport
        override suspend fun getWeatherForLocation(
          location: fr.meteomeru.app.data.model.CityLocation,
          source: WeatherSource
        ): fr.meteomeru.app.data.model.MeruWeatherReport {
          if (location.id == lyon.id) {
            lyonCalls.incrementAndGet()
            lyonStarted.complete(Unit)
            releaseLyon.await()
          }
          return baseReport.copy(cityName = location.name, activeSource = source, cacheTimestamp = System.currentTimeMillis())
        }
        override suspend fun getCachedReportForLocation(
          location: fr.meteomeru.app.data.model.CityLocation,
          source: WeatherSource
        ): fr.meteomeru.app.data.model.MeruWeatherReport? = null
      }

      val vm = fr.meteomeru.app.ui.screens.WeatherViewModel(repository = slowRepo)
      vm.registerCitiesForTest(listOf(lyon))
      vm.loadWeatherForCity(lyon, forceRefresh = true)
      kotlinx.coroutines.runBlocking { lyonStarted.await() }
      // Rapid second refresh tap for the exact same city + source must coalesce with the active job
      vm.loadWeatherForCity(lyon, forceRefresh = true)
      testDispatcher.scheduler.advanceUntilIdle()
      releaseLyon.complete(Unit)

      kotlinx.coroutines.runBlocking {
        kotlinx.coroutines.withTimeout(3_000L) {
          vm.cityReports.first { it[lyon.id] != null }
        }
      }
      assertNotNull(vm.cityReports.value[lyon.id])
      assertEquals("Duplicate in-flight refresh taps must invoke repository exactly once", 1, lyonCalls.get())
    } finally {
      kotlinx.coroutines.Dispatchers.resetMain()
    }
  }

  @Test
  fun testRapidCitySwitchCancelsStaleSelection() {
    val coordinator = fr.meteomeru.app.ui.screens.CityPagerScrollCoordinator()
    val committedSelections = mutableListOf<Int>()
    var activeJob: kotlinx.coroutines.Job? = null

    kotlinx.coroutines.runBlocking {
      fun triggerCityClick(targetIndex: Int, scrollGate: kotlinx.coroutines.CompletableDeferred<Unit>) {
        val requestId = coordinator.beginRequest(targetIndex)
        activeJob?.cancel()
        activeJob = launch {
          try {
            scrollGate.await()
          } finally {
            if (coordinator.completeIfCurrent(requestId)) {
              committedSelections.add(targetIndex)
            }
          }
        }
      }

      val gate1 = kotlinx.coroutines.CompletableDeferred<Unit>()
      val gate2 = kotlinx.coroutines.CompletableDeferred<Unit>()
      val gate4 = kotlinx.coroutines.CompletableDeferred<Unit>()
      val gate3 = kotlinx.coroutines.CompletableDeferred<Unit>()

      // Rapidly switch tabs: 1 -> 2 -> 4 -> 3 before previous scroll animations complete
      triggerCityClick(1, gate1)
      kotlinx.coroutines.yield()
      triggerCityClick(2, gate2)
      kotlinx.coroutines.yield()
      triggerCityClick(4, gate4)
      kotlinx.coroutines.yield()
      triggerCityClick(3, gate3)
      kotlinx.coroutines.yield()

      // Even while stale jobs unwind their finally blocks, programmatic scroll must remain owned by request #4 (index 3)
      assertTrue("Latest rapid switch must keep programmatic scroll active until completed", coordinator.isProgrammaticScroll)
      assertEquals(3, coordinator.latestTargetIndex)
      assertTrue("Cancelled stale switches must never commit an outdated city index", committedSelections.isEmpty())

      // Complete the final scroll request
      gate3.complete(Unit)
      activeJob?.join()

      assertFalse("Programmatic scroll flag must clear cleanly after the latest request completes", coordinator.isProgrammaticScroll)
      assertEquals("Only the latest selected city (index 3) may be committed", listOf(3), committedSelections)
    }
  }

  @Test
  fun testBasemapTileUrlsUseKeylessArcGisWithZoomYXOrder() {
    val darkBase = fr.meteomeru.app.data.api.RainViewerService.buildBasemapTileUrl(zoom = 7, x = 64, y = 43, isDark = true)
    val darkLabels = fr.meteomeru.app.data.api.RainViewerService.buildBasemapLabelsTileUrl(zoom = 7, x = 64, y = 43, isDark = true)
    val lightBase = fr.meteomeru.app.data.api.RainViewerService.buildBasemapTileUrl(zoom = 7, x = 64, y = 43, isDark = false)
    val lightLabels = fr.meteomeru.app.data.api.RainViewerService.buildBasemapLabelsTileUrl(zoom = 7, x = 64, y = 43, isDark = false)
    val radar = fr.meteomeru.app.data.api.RainViewerService.buildRadarTileUrl("https://tilecache.rainviewer.com", "/v2/radar/1730000600", 7, 64, 43)

    assertEquals(
      "https://services.arcgisonline.com/ArcGIS/rest/services/Canvas/World_Dark_Gray_Base/MapServer/tile/7/43/64",
      darkBase
    )
    assertEquals(
      "https://services.arcgisonline.com/ArcGIS/rest/services/Canvas/World_Dark_Gray_Reference/MapServer/tile/7/43/64",
      darkLabels
    )
    assertEquals(
      "https://services.arcgisonline.com/ArcGIS/rest/services/Canvas/World_Light_Gray_Base/MapServer/tile/7/43/64",
      lightBase
    )
    assertEquals(
      "https://services.arcgisonline.com/ArcGIS/rest/services/Canvas/World_Light_Gray_Reference/MapServer/tile/7/43/64",
      lightLabels
    )
    assertTrue(fr.meteomeru.app.data.api.RainViewerService.isBasemapTileUrl(darkBase))
    assertTrue(fr.meteomeru.app.data.api.RainViewerService.isBasemapTileUrl(darkLabels))
    assertFalse(fr.meteomeru.app.data.api.RainViewerService.isBasemapTileUrl(radar))

    // Verify native zoom-7 crop returns full tile and overzoomed zoom-9 (Méru: x=259, y=175) crops bottom-right quarter (192..256)
    val cropZ7 = fr.meteomeru.app.data.api.RainViewerService.computeRadarSubTileCrop(64, 43, zoom = 7, imageWidth = 256, imageHeight = 256)
    assertEquals(fr.meteomeru.app.data.api.RadarSubTileCrop(0, 0, 256, 256), cropZ7)
    val cropZ9 = fr.meteomeru.app.data.api.RainViewerService.computeRadarSubTileCrop(259, 175, zoom = 9, imageWidth = 256, imageHeight = 256)
    assertEquals(fr.meteomeru.app.data.api.RadarSubTileCrop(192, 192, 64, 64), cropZ9)
  }

  @Test
  fun testHourlyMidnightRolloverAndRadarDoubleTapZoomCycle() {
    val report = createTestSampleReport(WeatherSource.AROME_HD)
    // Hourly starts at 14h -> 00h is at index 10
    assertEquals(10, fr.meteomeru.app.ui.components.HourlyForecastHelper.findMidnightRolloverIndex(report.hourly))
    // When list starts at 00h, rollover index is -1 (unless another 00h exists later)
    val midnightStart = report.hourly.drop(10).take(12)
    assertEquals(-1, fr.meteomeru.app.ui.components.HourlyForecastHelper.findMidnightRolloverIndex(midnightStart))

    // Radar double-tap zooms +1 up to MAX_MAP_ZOOM (11), then cycles back to DEFAULT_MAP_ZOOM (9)
    assertEquals(10, fr.meteomeru.app.data.api.RainViewerService.nextDoubleTapZoom(9))
    assertEquals(11, fr.meteomeru.app.data.api.RainViewerService.nextDoubleTapZoom(10))
    assertEquals(
      fr.meteomeru.app.data.api.RainViewerService.DEFAULT_MAP_ZOOM,
      fr.meteomeru.app.data.api.RainViewerService.nextDoubleTapZoom(fr.meteomeru.app.data.api.RainViewerService.MAX_MAP_ZOOM)
    )
  }

  @Test
  fun testRainNextHourModelConsensusAndWidgetSnapshotHourly() {
    // 1. Dry 15-min slots return null (card stays hidden)
    val drySlots = (0 until 8).map { i ->
      fr.meteomeru.app.data.model.MinutelyRainSlot("2026-12-06T12:${String.format("%02d", (i * 15) % 60)}", "+${i * 15}m", i * 15, 0.0)
    }
    assertEquals(null, fr.meteomeru.app.ui.components.RainNextHourAnalyzer.analyze(drySlots))

    // 2. Incoming shower at +15m for 30 min
    val incomingSlots = drySlots.mapIndexed { idx, s ->
      if (idx == 1 || idx == 2) s.copy(precipitationMm = 0.45) else s
    }
    val incomingSummary = fr.meteomeru.app.ui.components.RainNextHourAnalyzer.analyze(incomingSlots)
    assertNotNull(incomingSummary)
    assertTrue(incomingSummary!!.headline.contains("dans 15 min"))
    assertTrue(incomingSummary.headline.contains("30 min"))

    // 3. 3-Model consensus: tight agreement vs divergence
    val arome = createTestSampleReport(WeatherSource.AROME_HD)
    val best = createTestSampleReport(WeatherSource.BEST_MATCH)
    val ecmwf = createTestSampleReport(WeatherSource.ECMWF)
    val tightConsensus = fr.meteomeru.app.data.model.ModelConsensusSummary.compute(
      "meru",
      mapOf(WeatherSource.AROME_HD to arome, WeatherSource.BEST_MATCH to best, WeatherSource.ECMWF to ecmwf)
    )
    assertTrue("Identical forecasts must produce high consensus >= 95%, got ${tightConsensus.consensusScore}", tightConsensus.consensusScore >= 95)
    assertEquals("Consensus élevé", tightConsensus.consensusLabel)

    val divergentEcmwf = ecmwf.copy(
      daily = ecmwf.daily.mapIndexed { idx, d ->
        if (idx == 0) d.copy(tempMax = d.tempMax + 6.0, precipitationSum = 14.0, precipitationProbability = 90) else d
      }
    )
    val lowConsensus = fr.meteomeru.app.data.model.ModelConsensusSummary.compute(
      "meru",
      mapOf(WeatherSource.AROME_HD to arome, WeatherSource.BEST_MATCH to best, WeatherSource.ECMWF to divergentEcmwf)
    )
    assertTrue("Strongly diverging models must score < 62, got ${lowConsensus.consensusScore}", lowConsensus.consensusScore < 62)
    assertEquals("Modèles divergents", lowConsensus.consensusLabel)

    // 4. Widget snapshot captures next 4 upcoming hourly slots
    val snapshot = fr.meteomeru.app.widget.WeatherWidgetUpdater.buildSnapshot(fr.meteomeru.app.data.model.CityLocation.MERU, arome)
    assertEquals(4, snapshot.nextHours.size)
    assertEquals(arome.hourly[1].hourLabel, snapshot.nextHours[0].hourLabel)

    // 5. Expired cached 15-minute slots must return emptyList() rather than showing stale rain as "Maint."
    val repo = WeatherRepository()
    val staleDto = fr.meteomeru.app.data.api.Minutely15WeatherDto(
      time = listOf("2026-10-10T08:00", "2026-10-10T08:15", "2026-10-10T08:30"),
      precipitation = listOf(1.5, 2.0, 1.0)
    )
    val parisTz = java.util.TimeZone.getTimeZone("Europe/Paris")
    val twoHoursLaterMs = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm", java.util.Locale.US).apply {
      timeZone = parisTz
    }.parse("2026-10-10T11:00")!!.time
    assertTrue(
      "Expired 15-min slots must be discarded",
      repo.parseMinutely15Rain(staleDto, parisTz, nowMs = twoHoursLaterMs).isEmpty()
    )
  }

  @Test
  fun testWidgetAlertCityResolutionAndShareCaption() {
    val presets = fr.meteomeru.app.data.model.CityLocation.DEFAULT_PRESETS
    val paris = presets.first { !it.isGps && !it.isDefault }
    val gps = presets.first { it.isGps }

    // 1. Null preference resolves to default city (Méru), never GPS
    val defaultTarget = fr.meteomeru.app.util.WeatherPreferencesManager.resolveWidgetTargetCity(presets, null)
    assertEquals(fr.meteomeru.app.data.model.CityLocation.MERU.id, defaultTarget.id)

    // 2. Explicit favorite city ID resolves to that city
    val parisTarget = fr.meteomeru.app.util.WeatherPreferencesManager.resolveWidgetTargetCity(presets, paris.id)
    assertEquals(paris.id, parisTarget.id)

    // 3. GPS pseudo-city ID or deleted city ID falls back safely to Méru (never background GPS)
    assertEquals(
      fr.meteomeru.app.data.model.CityLocation.MERU.id,
      fr.meteomeru.app.util.WeatherPreferencesManager.resolveWidgetTargetCity(presets, gps.id).id
    )
    assertEquals(
      fr.meteomeru.app.data.model.CityLocation.MERU.id,
      fr.meteomeru.app.util.WeatherPreferencesManager.resolveWidgetTargetCity(presets, "removed_city_id").id
    )

    // 4. Share caption includes city, EAQI quality (Expert mode), plain index (Simple mode), and active Vigilance label
    val alertReport = createTestSampleReport(WeatherSource.AROME_HD).copy(
      generalVigilance = fr.meteomeru.app.data.model.VigilanceLevel.ORANGE
    )
    val captionSimple = fr.meteomeru.app.util.WeatherShareHelper.buildShareCaption(
      city = fr.meteomeru.app.data.model.CityLocation.MERU,
      report = alertReport,
      units = fr.meteomeru.app.util.WeatherUnits(),
      terminologyMode = fr.meteomeru.app.util.WeatherTerminologyMode.SIMPLE
    )
    assertTrue(captionSimple.contains("Méru"))
    assertTrue(!captionSimple.contains("EAQI"))
    assertTrue(captionSimple.contains("Vigilance Orange"))

    val captionExpert = fr.meteomeru.app.util.WeatherShareHelper.buildShareCaption(
      city = fr.meteomeru.app.data.model.CityLocation.MERU,
      report = alertReport,
      units = fr.meteomeru.app.util.WeatherUnits(),
      terminologyMode = fr.meteomeru.app.util.WeatherTerminologyMode.EXPERT
    )
    assertTrue(captionExpert.contains("Méru"))
    assertTrue(captionExpert.contains("EAQI"))
    assertTrue(captionExpert.contains("Vigilance Orange"))
  }

  @Test
  fun testForceRefreshSetsRefreshingSynchronouslyAndForwardsForceFlag() {
    val testDispatcher = kotlinx.coroutines.test.UnconfinedTestDispatcher()
    kotlinx.coroutines.Dispatchers.setMain(testDispatcher)
    try {
      val sample = createTestSampleReport(WeatherSource.AROME_HD)
      val forceFlagsSeen = java.util.concurrent.CopyOnWriteArrayList<Boolean>()
      val repo = object : fr.meteomeru.app.data.repository.IWeatherRepository {
        override suspend fun getMeruWeather(source: WeatherSource) = sample
        override suspend fun getWeatherForLocation(
          location: fr.meteomeru.app.data.model.CityLocation,
          source: WeatherSource
        ): fr.meteomeru.app.data.model.MeruWeatherReport {
          forceFlagsSeen.add(false)
          return sample.copy(cityName = location.name)
        }
        override suspend fun getWeatherForLocation(
          location: fr.meteomeru.app.data.model.CityLocation,
          source: WeatherSource,
          forceRefresh: Boolean
        ): fr.meteomeru.app.data.model.MeruWeatherReport {
          forceFlagsSeen.add(forceRefresh)
          return sample.copy(cityName = location.name)
        }
        override suspend fun getCachedReportForLocation(
          location: fr.meteomeru.app.data.model.CityLocation,
          source: WeatherSource
        ) = sample.copy(cityName = location.name)
      }

      val vm = fr.meteomeru.app.ui.screens.WeatherViewModel(repository = repo)
      vm.loadWeatherForCity(fr.meteomeru.app.data.model.CityLocation.MERU, forceRefresh = true)
      // Material 3 PullToRefreshBox contract: isRefreshing must be true immediately after call!
      assertTrue("isRefreshing must turn true synchronously on Pull-to-Refresh", vm.isRefreshing.value)

      // Wait for minimum refresh spinner floor (320ms) + IO completion to settle cleanly back to false
      kotlinx.coroutines.runBlocking {
        kotlinx.coroutines.withTimeout(3_000L) {
          while (vm.isRefreshing.value) {
            testDispatcher.scheduler.advanceTimeBy(50L)
            testDispatcher.scheduler.runCurrent()
            kotlinx.coroutines.delay(15)
          }
        }
      }
      assertTrue("isRefreshing must cleanly return to false after Pull-to-Refresh completes", !vm.isRefreshing.value)
      assertTrue("forceRefresh=true must be forwarded to repository to bypass cycle cache", forceFlagsSeen.contains(true))
    } finally {
      kotlinx.coroutines.Dispatchers.resetMain()
    }
  }

  @Test
  fun testCitySwitchNeverTriggersPullToRefreshSpinnerOnlyForceRefreshDoes() {
    val testDispatcher = kotlinx.coroutines.test.UnconfinedTestDispatcher()
    kotlinx.coroutines.Dispatchers.setMain(testDispatcher)
    try {
      val sample = createTestSampleReport(WeatherSource.AROME_HD)
      val repo = object : fr.meteomeru.app.data.repository.IWeatherRepository {
        override suspend fun getMeruWeather(source: WeatherSource) = sample
        override suspend fun getWeatherForLocation(
          location: fr.meteomeru.app.data.model.CityLocation,
          source: WeatherSource
        ) = sample.copy(cityName = location.name)
        override suspend fun getCachedReportForLocation(
          location: fr.meteomeru.app.data.model.CityLocation,
          source: WeatherSource
        ): fr.meteomeru.app.data.model.MeruWeatherReport? = null
      }

      val vm = fr.meteomeru.app.ui.screens.WeatherViewModel(repository = repo)
      // Normal city switch to an unloaded city must NOT trigger PullToRefreshBox spinner
      vm.selectCityIndex(2)
      assertFalse("Normal city switch must not activate PullToRefreshBox isRefreshing", vm.isRefreshing.value)
    } finally {
      kotlinx.coroutines.Dispatchers.resetMain()
    }
  }

  @Test
  fun testViewModelFetchKeyDelimitsUnderscoresAndSilentGpsUpdate() {
    // 1. Pipe-delimited fetch keys never break on underscores inside city IDs or source IDs
    val bestMatchKey = fr.meteomeru.app.ui.screens.WeatherViewModel.fetchKey("city_meru", WeatherSource.BEST_MATCH.id)
    val ecmwfKey = fr.meteomeru.app.ui.screens.WeatherViewModel.fetchKey("city_meru", WeatherSource.ECMWF.id)
    assertEquals("city_meru|best_match", bestMatchKey)
    assertEquals("city_meru", fr.meteomeru.app.ui.screens.WeatherViewModel.cityIdFromFetchKey(bestMatchKey))
    assertEquals("city_meru", fr.meteomeru.app.ui.screens.WeatherViewModel.cityIdFromFetchKey(ecmwfKey))

    // 2. Background GPS lock refreshes weather silently without triggering the manual PullToRefreshBox spinner
    val testDispatcher = kotlinx.coroutines.test.UnconfinedTestDispatcher()
    kotlinx.coroutines.Dispatchers.setMain(testDispatcher)
    try {
      val sample = createTestSampleReport(WeatherSource.AROME_HD)
      val repo = object : fr.meteomeru.app.data.repository.IWeatherRepository {
        override suspend fun getMeruWeather(source: WeatherSource) = sample
        override suspend fun getWeatherForLocation(
          location: fr.meteomeru.app.data.model.CityLocation,
          source: WeatherSource
        ) = sample.copy(cityName = location.name)
        override suspend fun getCachedReportForLocation(
          location: fr.meteomeru.app.data.model.CityLocation,
          source: WeatherSource
        ): fr.meteomeru.app.data.model.MeruWeatherReport? = null
      }
      val vm = fr.meteomeru.app.ui.screens.WeatherViewModel(repository = repo)
      vm.selectCityIndex(0)
      val gpsFix = fr.meteomeru.app.data.model.CityLocation(
        id = "city_gps",
        name = "Beauvais",
        postalCode = "60000",
        department = "Oise (60)",
        region = "Hauts-de-France",
        latitude = 49.4295,
        longitude = 2.0807,
        isGps = true
      )
      vm.updateGpsLocation(gpsFix, showRefreshSpinner = false)
      assertFalse("Background GPS update must not activate manual pull-to-refresh spinner", vm.isRefreshing.value)
    } finally {
      kotlinx.coroutines.Dispatchers.resetMain()
    }
  }

  @Test
  fun testManualForceRefreshNeverPoisonedByCancelledInFlightFetch() {
    // 1. InFlightRequestDeduplicator: a forced refresh (bypassExisting = true) must NEVER attach to
    //    or be killed by a dying/cancelled leader, and an active follower must retry cleanly as leader.
    kotlinx.coroutines.runBlocking {
      val dedup = fr.meteomeru.app.data.repository.InFlightRequestDeduplicator<String, String>()
      val leaderEntered = kotlinx.coroutines.CompletableDeferred<Unit>()
      val leaderGate = kotlinx.coroutines.CompletableDeferred<Unit>()

      val slowLeaderJob = launch {
        try {
          dedup.execute("meru_arome", bypassExisting = false) {
            leaderEntered.complete(Unit)
            leaderGate.await()
            "stale_leader"
          }
        } catch (_: kotlinx.coroutines.CancellationException) {
          // Expected when superseded by manual forceRefresh
        }
      }
      leaderEntered.await()

      // Cancel old leader AND launch manual forceRefresh concurrently (exact real-world refresh race)
      val forcedDeferred = async {
        dedup.execute("meru_arome", bypassExisting = true) {
          "fresh_forced_result"
        }
      }
      slowLeaderJob.cancel()
      assertEquals("fresh_forced_result", forcedDeferred.await())

      // Also verify non-bypass follower retries cleanly if its leader gets cancelled
      val leader2Entered = kotlinx.coroutines.CompletableDeferred<Unit>()
      val leader2Gate = kotlinx.coroutines.CompletableDeferred<Unit>()
      var executions = 0
      val leader2 = launch {
        try {
          dedup.execute("key2", bypassExisting = false) {
            executions++
            leader2Entered.complete(Unit)
            leader2Gate.await()
            "never"
          }
        } catch (_: kotlinx.coroutines.CancellationException) {}
      }
      leader2Entered.await()

      val follower = async {
        dedup.execute("key2", bypassExisting = false) {
          executions++
          "follower_promoted_to_leader"
        }
      }
      kotlinx.coroutines.delay(25)
      leader2.cancel()
      assertEquals("follower_promoted_to_leader", follower.await())
      assertEquals(2, executions)
    }

    // 2. WeatherViewModel: single forceRefresh superseding an active slow fetch updates on the 1st tap
    val testDispatcher = kotlinx.coroutines.test.UnconfinedTestDispatcher()
    kotlinx.coroutines.Dispatchers.setMain(testDispatcher)
    try {
      val sample = createTestSampleReport(WeatherSource.AROME_HD)
      val slowStarted = kotlinx.coroutines.CompletableDeferred<Unit>()
      val callCounter = java.util.concurrent.atomic.AtomicInteger(0)
      val repo = object : fr.meteomeru.app.data.repository.IWeatherRepository {
        override suspend fun getMeruWeather(source: WeatherSource) = sample
        override suspend fun getWeatherForLocation(
          location: fr.meteomeru.app.data.model.CityLocation,
          source: WeatherSource
        ) = getWeatherForLocation(location, source, forceRefresh = false)
        override suspend fun getWeatherForLocation(
          location: fr.meteomeru.app.data.model.CityLocation,
          source: WeatherSource,
          forceRefresh: Boolean
        ): fr.meteomeru.app.data.model.MeruWeatherReport {
          val n = callCounter.incrementAndGet()
          return if (!forceRefresh && n <= 2) {
            slowStarted.complete(Unit)
            kotlinx.coroutines.delay(5_000L)
            sample.copy(lastUpdated = "16h00")
          } else {
            sample.copy(lastUpdated = "17h35", cacheTimestamp = System.currentTimeMillis())
          }
        }
        override suspend fun getCachedReportForLocation(
          location: fr.meteomeru.app.data.model.CityLocation,
          source: WeatherSource
        ): fr.meteomeru.app.data.model.MeruWeatherReport? = null
      }

      val vm = fr.meteomeru.app.ui.screens.WeatherViewModel(repository = repo)
      val meru = fr.meteomeru.app.data.model.CityLocation.MERU
      kotlinx.coroutines.runBlocking {
        // Trigger a single manual forceRefresh while the initial silent fetch is still in flight
        vm.loadWeatherForCity(meru, forceRefresh = true)
        val deadline = System.currentTimeMillis() + 3_000L
        while ((vm.cityReports.value[meru.id]?.lastUpdated != "17h35" || vm.isRefreshing.value) &&
          System.currentTimeMillis() < deadline
        ) {
          testDispatcher.scheduler.advanceTimeBy(50L)
          testDispatcher.scheduler.runCurrent()
          kotlinx.coroutines.delay(25)
        }
      }
      assertEquals("Single manual refresh tap must update immediately to 17h35", "17h35", vm.cityReports.value[meru.id]?.lastUpdated)
      assertFalse("Spinner must cleanly return to false after manual refresh completes", vm.isRefreshing.value)
    } finally {
      kotlinx.coroutines.Dispatchers.resetMain()
    }
  }

  @Test
  fun auditV3_foreignBorderCityCountryCode_notMappedToOise() {
    val frankfurt = fr.meteomeru.app.data.model.CityLocation(
      id = "de_frankfurt",
      name = "Frankfurt am Main",
      postalCode = "60311",
      department = "Hessen",
      region = "Deutschland",
      latitude = 50.1109,
      longitude = 8.6821,
      countryCode = "DE"
    )
    assertNull(
      "Foreign city starting with 60 must not resolve to Oise department 60",
      fr.meteomeru.app.data.api.MeteoFranceVigilanceService.resolveDepartmentCode(frankfurt)
    )

    val meru = fr.meteomeru.app.data.model.CityLocation.MERU
    assertEquals("60", fr.meteomeru.app.data.api.MeteoFranceVigilanceService.resolveDepartmentCode(meru))
  }

  @Test
  fun auditV4_locationFreshReliableValidation_rejectsStaleZeroAndInaccurate() {
    val nowMs = 1_800_000_000_000L
    // Valid fresh fix in Méru
    assertTrue(
      fr.meteomeru.app.util.LocationServiceHelper.isFreshReliableLocation(
        latitude = 49.2353,
        longitude = 2.1353,
        timeMs = nowMs - 60_000L,
        hasAccuracy = true,
        accuracyMeters = 35f,
        nowMs = nowMs
      )
    )
    // Null Island (0, 0)
    assertFalse(
      fr.meteomeru.app.util.LocationServiceHelper.isFreshReliableLocation(
        latitude = 0.0,
        longitude = 0.0,
        timeMs = nowMs - 10_000L,
        hasAccuracy = true,
        accuracyMeters = 10f,
        nowMs = nowMs
      )
    )
    // Non-finite coordinates
    assertFalse(
      fr.meteomeru.app.util.LocationServiceHelper.isFreshReliableLocation(
        latitude = Double.NaN,
        longitude = 2.1353,
        timeMs = nowMs,
        hasAccuracy = false,
        accuracyMeters = 0f,
        nowMs = nowMs
      )
    )
    // Stale fix (> 30 min old)
    assertFalse(
      fr.meteomeru.app.util.LocationServiceHelper.isFreshReliableLocation(
        latitude = 49.2353,
        longitude = 2.1353,
        timeMs = nowMs - 2L * 3600_000L,
        hasAccuracy = true,
        accuracyMeters = 20f,
        nowMs = nowMs
      )
    )
    // Too inaccurate (> 2000 m)
    assertFalse(
      fr.meteomeru.app.util.LocationServiceHelper.isFreshReliableLocation(
        latitude = 49.2353,
        longitude = 2.1353,
        timeMs = nowMs - 10_000L,
        hasAccuracy = true,
        accuracyMeters = 5_000f,
        nowMs = nowMs
      )
    )
  }

  @Test
  fun phase1_canRemoveDefaultMeruWhenAnotherFixedCityExists() {
    val meru = fr.meteomeru.app.data.model.CityLocation.MERU
    val gps = fr.meteomeru.app.data.model.CityLocation.GPS_LOCATION
    val london = fr.meteomeru.app.data.model.CityLocation(
      id = "int_londres",
      name = "London",
      postalCode = "SW1A",
      department = "United Kingdom",
      region = "Europe",
      latitude = 51.5074,
      longitude = -0.1278,
      countryCode = "GB"
    )
    val citiesWithMeruAndLondon = listOf(gps, meru, london)
    val canDeleteMeru = !meru.isGps && citiesWithMeruAndLondon.count { !it.isGps } > 1
    assertTrue(canDeleteMeru)

    val citiesOnlyMeruAndGps = listOf(gps, meru)
    val canDeleteLastFixed = !meru.isGps && citiesOnlyMeruAndGps.count { !it.isGps } > 1
    assertFalse(canDeleteLastFixed)
  }
}
