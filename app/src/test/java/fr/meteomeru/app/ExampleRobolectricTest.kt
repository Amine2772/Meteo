package fr.meteomeru.app

import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.test.core.app.ApplicationProvider
import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.data.model.MeruWeatherReport
import fr.meteomeru.app.data.model.WeatherSource
import fr.meteomeru.app.data.repository.IWeatherRepository
import fr.meteomeru.app.data.repository.WeatherRepository
import fr.meteomeru.app.ui.screens.WeatherScreen
import fr.meteomeru.app.ui.screens.WeatherViewModel
import fr.meteomeru.app.ui.theme.MyApplicationTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  // Keep UnconfinedTestDispatcher-backed createComposeRule for synchronous Robolectric UI assertions.
  @Suppress("DEPRECATION")
  @get:Rule
  val composeTestRule = createComposeRule()

  @org.junit.Before
  fun resetFavoritesState() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    fr.meteomeru.app.util.WeatherPreferencesManager.setAppLanguage(
      context,
      fr.meteomeru.app.util.AppLanguage.FRENCH
    )
    fr.meteomeru.app.util.WeatherPreferencesManager.setOnboardingCompleted(context, true)
    fr.meteomeru.app.util.CityFavoritesManager.saveFavoriteCities(context, CityLocation.DEFAULT_PRESETS)
    fr.meteomeru.app.util.CityFavoritesManager.setLastSelectedCityIndex(context, 1)
  }

  private fun createRobolectricSampleReport(
    source: WeatherSource = WeatherSource.AROME_HD
  ): MeruWeatherReport {
    val current = fr.meteomeru.app.data.model.CurrentConditions(
      temperature = 16.0,
      apparentTemperature = 15.2,
      humidity = 68,
      windSpeed = 14.0,
      windGusts = 24.0,
      windDirection = 225,
      precipitation = 0.0,
      weatherCode = 2,
      surfacePressure = 1016.0,
      isDay = true,
      timeFormatted = "14:00",
      dewPoint = 10.1,
      visibilityMeters = 10000.0
    )
    val hourly = (0 until 24).map { idx ->
      val h = (14 + idx) % 24
      fr.meteomeru.app.data.model.HourlyForecast(
        timeFormatted = "2026-10-10T${String.format("%02d", h)}:00",
        hourLabel = "${String.format("%02d", h)}h",
        temperature = 14.0 + (idx % 5),
        precipitationProbability = 15,
        precipitationAmount = 0.0,
        weatherCode = 2,
        windSpeed = 14.0,
        windGusts = 22.0,
        humidity = 68,
        isDay = h in 7..19,
        surfacePressure = 1016.0
      )
    }
    val daily = (0 until 7).map { idx ->
      fr.meteomeru.app.data.model.DailyForecast(
        dateLabel = "${10 + idx} oct.",
        dayOfWeek = if (idx == 0) "Aujourd'hui" else "Jour ${idx + 1}",
        tempMax = 18.0,
        tempMin = 9.5,
        precipitationProbability = 15,
        precipitationSum = 0.2,
        windSpeedMax = 18.0,
        windGustsMax = 28.0,
        weatherCode = 2,
        sunrise = "07h58",
        sunset = "19h12",
        uvIndexMax = 3.5,
        modelName = WeatherRepository.resolveDailyModelName(source, idx, isMetropolitanFrance = true)
      )
    }
    return MeruWeatherReport(
      activeSource = source,
      lastUpdated = "14:00",
      current = current,
      hourly = hourly,
      daily = daily,
      airQuality = fr.meteomeru.app.data.model.AirQuality.fromEaqi(18),
      alerts = emptyList(),
      generalVigilance = fr.meteomeru.app.data.model.VigilanceLevel.VERT
    )
  }

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val frConfig = android.content.res.Configuration(context.resources.configuration).apply {
      setLocale(java.util.Locale.FRANCE)
    }
    val enConfig = android.content.res.Configuration(context.resources.configuration).apply {
      setLocale(java.util.Locale.ENGLISH)
    }
    assertEquals("Météo Méru", context.createConfigurationContext(frConfig).getString(R.string.app_name))
    assertEquals("Meteo Meru", context.createConfigurationContext(enConfig).getString(R.string.app_name))
  }

  @Test
  fun `instantiate WeatherViewModel via ViewModelProvider`() {
    val factory = androidx.lifecycle.ViewModelProvider.NewInstanceFactory()
    val vm = factory.create(WeatherViewModel::class.java)
    assertNotNull(vm)
  }

  @Test
  fun `launch MainActivity and verify MAIN LAUNCHER remains enabled across background transitions`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val controller = Robolectric.buildActivity(MainActivity::class.java)
    controller.create().start().resume()
    assertNotNull(controller.get())

    // Simulate live weather icon change + app going to background (onStop)
    fr.meteomeru.app.util.DynamicWeatherIconManager.applyIcon(context, fr.meteomeru.app.util.WeatherIconType.SUNNY)
    controller.pause().stop()

    // Verify package launch intent resolves to MainActivity and MainActivity is never disabled
    val launchIntent = context.packageManager.getLaunchIntentForPackage(context.packageName)
    assertNotNull("getLaunchIntentForPackage must never return null", launchIntent)
    assertTrue(
      "Launch component must point to MainActivity or alias, got: ${launchIntent?.component}",
      launchIntent?.component?.className?.contains("MainActivity") == true
    )
    val enabledState = context.packageManager.getComponentEnabledSetting(
      android.content.ComponentName(context, MainActivity::class.java)
    )
    assertTrue(
      enabledState == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT ||
          enabledState == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
    )
  }

  @Test
  fun `verify NetworkConnectivityHelper marks online reliably`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    fr.meteomeru.app.util.NetworkConnectivityHelper.startMonitoring(context)
    fr.meteomeru.app.util.NetworkConnectivityHelper.markOnline()
    assertTrue(fr.meteomeru.app.util.NetworkConnectivityHelper.isOnline.value)
  }

  @Test
  fun `verify DynamicWeatherIconManager applies icons seamlessly without crash`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    fr.meteomeru.app.util.DynamicWeatherIconManager.init(context)
    fr.meteomeru.app.util.DynamicWeatherIconManager.applyIcon(context, fr.meteomeru.app.util.WeatherIconType.SUNNY)
    assertEquals(fr.meteomeru.app.util.WeatherIconType.SUNNY, fr.meteomeru.app.util.DynamicWeatherIconManager.currentIconFlow.value)
  }

  @Test
  fun `verify temperature and weather models integrity`() {
    val sources = WeatherSource.entries
    assertTrue(sources.any { it == WeatherSource.AROME_HD })
    assertTrue(sources.any { it == WeatherSource.ECMWF })
    assertTrue(sources.any { it == WeatherSource.BEST_MATCH })
  }

  @Test
  fun `render full WeatherScreen in Success state, scroll all cards, and trigger bounceClick cleanly`() {
    val sampleReport = createRobolectricSampleReport(WeatherSource.AROME_HD)
    val fakeRepo = object : IWeatherRepository {
      override suspend fun getMeruWeather(source: WeatherSource): MeruWeatherReport =
        sampleReport.copy(activeSource = source)

      override suspend fun getWeatherForLocation(location: CityLocation, source: WeatherSource): MeruWeatherReport =
        sampleReport.copy(
          cityName = location.name,
          postalCode = location.postalCode,
          department = location.department,
          region = location.region,
          activeSource = source
        )

      override suspend fun getCachedReportForLocation(location: CityLocation, source: WeatherSource): MeruWeatherReport =
        sampleReport.copy(cityName = location.name, activeSource = source)
    }

    val viewModel = WeatherViewModel(repository = fakeRepo)
    composeTestRule.setContent {
      MyApplicationTheme {
        WeatherScreen(viewModel = viewModel)
      }
    }
    composeTestRule.waitForIdle()

    // Interact with bounceClick elements (city tab & quick-jump pills)
    composeTestRule.onNodeWithTag("city_tab_1").performClick()
    composeTestRule.waitForIdle()

    // Scroll progressively down the LazyColumn to compose & draw every weather card
    val scrollList = composeTestRule.onNodeWithTag("weather_scroll_column_1")
    for (targetIndex in listOf(3, 6, 9, 12, 15)) {
      scrollList.performScrollToIndex(targetIndex)
      composeTestRule.waitForIdle()
    }
  }

  @Test
  fun `verify all 10 stereo weather soundscape DSP presets and rainy animation clock`() {
    val allTypes = fr.meteomeru.app.util.WeatherAmbianceType.entries
    assertEquals(10, allTypes.size)
    for (amb in allTypes) {
      val profile = fr.meteomeru.app.util.SoundscapeMixProfile.fromPreset(amb)
      assertTrue(
        "DSP preset for ${amb.name} must produce an active layers summary",
        profile.activeLayersSummary().isNotBlank()
      )
    }

    val rainyReport = createRobolectricSampleReport(WeatherSource.AROME_HD).let { rep ->
      rep.copy(
        current = rep.current.copy(
          weatherCode = 65,
          precipitation = 4.2,
          windSpeed = 28.0,
          windGusts = 46.0,
          isDay = true
        )
      )
    }
    val rainyRepo = object : IWeatherRepository {
      override suspend fun getMeruWeather(source: WeatherSource): MeruWeatherReport = rainyReport
      override suspend fun getWeatherForLocation(location: CityLocation, source: WeatherSource): MeruWeatherReport =
        rainyReport.copy(cityName = location.name)
      override suspend fun getCachedReportForLocation(location: CityLocation, source: WeatherSource): MeruWeatherReport =
        rainyReport.copy(cityName = location.name)
    }

    val viewModel = WeatherViewModel(repository = rainyRepo)
    composeTestRule.setContent {
      MyApplicationTheme {
        WeatherScreen(viewModel = viewModel)
      }
    }
    composeTestRule.waitForIdle()
    composeTestRule.mainClock.advanceTimeBy(1200L)
    composeTestRule.waitForIdle()
    assertEquals(
      fr.meteomeru.app.util.WeatherAmbianceType.HEAVY_RAIN_ROOF,
      fr.meteomeru.app.util.WeatherSoundscapeManager.activeAmbianceFlow.value
    )
  }

  @Test
  fun `verify strict per-city cache isolation prevents leaking Meru data to failing city`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val meruSample = createRobolectricSampleReport(WeatherSource.AROME_HD)
    val lyon = CityLocation(
      id = "pop_lyon_test",
      name = "Lyon",
      postalCode = "69000",
      department = "Rhône (69)",
      region = "Auvergne-Rhône-Alpes",
      latitude = 45.7640,
      longitude = 4.8357
    )

    // Case 1: Lyon fails network and has NO Lyon cache -> must NOT inherit Méru's report
    val failingNoCacheRepo = object : IWeatherRepository {
      override suspend fun getMeruWeather(source: WeatherSource): MeruWeatherReport = meruSample
      override suspend fun getWeatherForLocation(location: CityLocation, source: WeatherSource): MeruWeatherReport {
        if (location.id == lyon.id) throw java.io.IOException("Simulated network outage for Lyon")
        return meruSample.copy(cityName = location.name, activeSource = source)
      }
      override suspend fun getCachedReportForLocation(location: CityLocation, source: WeatherSource): MeruWeatherReport? {
        return if (location.id == CityLocation.MERU.id) meruSample.copy(isFromCache = true) else null
      }
    }

    val vm = WeatherViewModel(repository = failingNoCacheRepo)
    awaitMainLooperCondition { vm.cityReports.value[CityLocation.MERU.id] != null }
    assertNotNull(vm.cityReports.value[CityLocation.MERU.id])

    // Add & select Lyon -> network fails, no cache exists for Lyon
    vm.addFavoriteCity(lyon, context)
    awaitMainLooperCondition { vm.cityErrors.value.containsKey(lyon.id) }

    assertEquals("Failing city without cache must have null report", null, vm.cityReports.value[lyon.id])
    val lyonError = vm.cityErrors.value[lyon.id]
    assertNotNull("Failing city without cache must record an error", lyonError)
    assertTrue("Error message must reference Lyon", lyonError!!.contains("Lyon"))
    assertTrue("Active UI state for Lyon must be Error, got: ${vm.uiState.value}", vm.uiState.value is fr.meteomeru.app.ui.screens.WeatherUiState.Error)

    // Case 2: Lyon fails network WITH an exact Lyon cache -> must show Lyon cached report with isFromCache = true
    val lyonCachedReport = meruSample.copy(
      cityName = "Lyon",
      postalCode = "69000",
      department = "Rhône (69)",
      region = "Auvergne-Rhône-Alpes",
      isFromCache = true
    )
    val failingWithExactCacheRepo = object : IWeatherRepository {
      override suspend fun getMeruWeather(source: WeatherSource): MeruWeatherReport = meruSample
      override suspend fun getWeatherForLocation(location: CityLocation, source: WeatherSource): MeruWeatherReport {
        if (location.id == lyon.id) throw java.io.IOException("Simulated offline")
        return meruSample.copy(cityName = location.name)
      }
      override suspend fun getCachedReportForLocation(location: CityLocation, source: WeatherSource): MeruWeatherReport? {
        return if (location.id == lyon.id) lyonCachedReport else null
      }
    }

    val vmWithCache = WeatherViewModel(repository = failingWithExactCacheRepo)
    vmWithCache.addFavoriteCity(lyon, context)
    vmWithCache.loadWeatherForCity(lyon, forceRefresh = true)
    awaitMainLooperCondition { vmWithCache.cityReports.value[lyon.id] != null }
    val resolvedLyon = vmWithCache.cityReports.value[lyon.id]
    assertNotNull(resolvedLyon)
    assertEquals("Lyon", resolvedLyon!!.cityName)
    assertTrue("Exact offline cache report must be flagged isFromCache=true", resolvedLyon.isFromCache)
  }

  private fun awaitMainLooperCondition(timeoutMs: Long = 3_000L, condition: () -> Boolean) {
    val deadlineNanos = System.nanoTime() + timeoutMs * 1_000_000L
    while (!condition()) {
      org.robolectric.shadows.ShadowLooper.idleMainLooper()
      if (condition()) return
      if (System.nanoTime() >= deadlineNanos) {
        org.junit.Assert.fail("Timed out waiting for Robolectric condition after ${timeoutMs}ms")
      }
      java.util.concurrent.locks.LockSupport.parkNanos(5_000_000L)
    }
  }

  @Test
  fun `verify CityTabBar keeps GPS pill unclipped when Meru index 1 is selected`() {
    composeTestRule.setContent {
      MyApplicationTheme {
        fr.meteomeru.app.ui.components.CityTabBar(
          cities = CityLocation.DEFAULT_PRESETS,
          selectedCityIndex = 1,
          onSelectCity = {},
          onOpenCityManager = {}
        )
      }
    }
    composeTestRule.waitForIdle()

    val gpsNode = composeTestRule.onNodeWithTag("city_tab_0")
    val meruNode = composeTestRule.onNodeWithTag("city_tab_1")
    val gpsBounds = gpsNode.fetchSemanticsNode().boundsInRoot
    val meruBounds = meruNode.fetchSemanticsNode().boundsInRoot

    assertTrue("GPS pill must have non-zero width and not be clipped on left edge, bounds=$gpsBounds", gpsBounds.left >= 0f && gpsBounds.width > 0f)
    assertTrue("Méru pill must be visible to the right of GPS pill, bounds=$meruBounds", meruBounds.left >= gpsBounds.right && meruBounds.width > 0f)
  }

  @Test
  fun `verify coastal OpenDataSoft domain 6210 parses Vagues-Submersion with full-day badge`() {
    val openDataJson = """
      {
        "total_count": 1,
        "results": [
          {
            "domain_id": "6210",
            "phenomenon_id": 9,
            "color_id": 3,
            "echeance": "J",
            "begin_time": "2026-12-18T00:00:00+01:00",
            "end_time": "2099-12-19T00:00:00+01:00"
          }
        ]
      }
    """.trimIndent()
    val coastalAlerts = fr.meteomeru.app.data.api.MeteoFranceVigilanceService.parseMeteoFranceOpenDataJson(
      jsonStr = openDataJson,
      deptCode = "62",
      deptName = "Pas-de-Calais",
      cityName = "Calais",
      liveStormName = null,
      nowMillis = 1_766_000_000_000L
    )
    assertEquals(1, coastalAlerts.size)
    assertEquals("Vagues-Submersion", coastalAlerts.first().phenomenon)
    assertTrue("00h–00h window should display toute la journée", coastalAlerts.first().metricBadge?.contains("toute la journée") == true)
  }

  @Test
  fun `verify MeteoAlarm CAP XML ignores Cancel and Test entries while keeping Actual Crues`() {
    val capXml = """
      <feed xmlns="http://www.w3.org/2005/Atom" xmlns:cap="urn:oasis:names:tc:emergency:cap:1.2">
        <entry>
          <id>cancel-1</id>
          <cap:msgType>Cancel</cap:msgType>
          <cap:status>Actual</cap:status>
          <cap:areaDesc>Oise</cap:areaDesc>
          <cap:expires>2099-01-01T00:00:00Z</cap:expires>
          <cap:parameter><valueName>awareness_level</valueName><value>3; orange</value></cap:parameter>
          <cap:parameter><valueName>awareness_type</valueName><value>12; flooding</value></cap:parameter>
        </entry>
        <entry>
          <id>test-2</id>
          <cap:msgType>Alert</cap:msgType>
          <cap:status>Test</cap:status>
          <cap:areaDesc>Oise</cap:areaDesc>
          <cap:expires>2099-01-01T00:00:00Z</cap:expires>
          <cap:parameter><valueName>awareness_level</valueName><value>3; orange</value></cap:parameter>
          <cap:parameter><valueName>awareness_type</valueName><value>12; flooding</value></cap:parameter>
        </entry>
        <entry>
          <id>real-3</id>
          <cap:msgType>Alert</cap:msgType>
          <cap:status>Actual</cap:status>
          <cap:areaDesc>Oise</cap:areaDesc>
          <cap:expires>2099-01-01T00:00:00Z</cap:expires>
          <cap:parameter><valueName>awareness_level</valueName><value>2; yellow</value></cap:parameter>
          <cap:parameter><valueName>awareness_type</valueName><value>12; flooding</value></cap:parameter>
        </entry>
      </feed>
    """.trimIndent()
    val capAlerts = fr.meteomeru.app.data.api.MeteoFranceVigilanceService.parseMeteoAlarmFranceAtomXml(
      xml = capXml,
      deptCode = "60",
      deptName = "Oise",
      cityName = "Méru",
      nowMillis = 1_766_000_000_000L
    )
    assertEquals(1, capAlerts.size)
    assertTrue(capAlerts.first().phenomenon.contains("Crues"))
  }
}

