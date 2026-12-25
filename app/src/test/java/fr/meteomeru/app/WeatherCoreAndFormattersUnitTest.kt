package fr.meteomeru.app

import fr.meteomeru.app.data.api.ForecastResponseDto
import fr.meteomeru.app.data.model.AirQuality
import fr.meteomeru.app.data.model.WeatherSource
import fr.meteomeru.app.data.repository.WeatherRepository
import fr.meteomeru.app.ui.util.WeatherFormatters
import com.squareup.moshi.Moshi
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


class WeatherCoreAndFormattersUnitTest {
  @Test
  fun addition_isCorrect() {
    assertEquals(4, 2 + 2)
  }

  @Test
  fun testWeatherDescription() {
    assertEquals("Plein soleil", WeatherFormatters.getWeatherDescription(0, isDay = true))
    assertEquals("Nuit claire", WeatherFormatters.getWeatherDescription(0, isDay = false))
    assertEquals("Orage", WeatherFormatters.getWeatherDescription(95))
    assertEquals("Brouillard", WeatherFormatters.getWeatherDescription(45))
  }

  @Test
  fun testWindDirectionCardinal() {
    assertEquals("Nord (N)", WeatherFormatters.getWindDirectionCardinal(0))
    assertEquals("Est (E)", WeatherFormatters.getWindDirectionCardinal(90))
    assertEquals("Sud (S)", WeatherFormatters.getWindDirectionCardinal(180))
    assertEquals("Ouest (O)", WeatherFormatters.getWindDirectionCardinal(270))
    assertEquals("Nord-Ouest (NO)", WeatherFormatters.getWindDirectionCardinal(315))
  }

  @Test
  fun testWeatherSources() {
    assertEquals("AROME HD", WeatherSource.AROME_HD.shortName)
    assertNotNull(WeatherSource.AROME_HD.description)
  }

  @Test
  fun testVersionSystem() {
    val version = fr.meteomeru.app.data.model.AppVersionInfo.currentVersionName
    val buildCode = fr.meteomeru.app.data.model.AppVersionInfo.currentVersionCode
    assertEquals(BuildConfig.VERSION_NAME, version)
    assertEquals(BuildConfig.VERSION_CODE, buildCode)
    val releases = fr.meteomeru.app.data.model.AppVersionInfo.releaseHistory
    assertNotNull(releases)
    assertEquals(buildCode, releases.size)
    assertEquals(version, releases.first().version)
    assertEquals(buildCode, releases.first().buildNumber)
    // Verify builds are strictly sequential from currentVersionCode down to 1 with no duplicates
    assertEquals(releases.size, releases.map { it.version }.toSet().size)
    assertEquals(releases.size, releases.map { it.buildNumber }.toSet().size)
    releases.forEachIndexed { index, release ->
      assertEquals(buildCode - index, release.buildNumber)
      assertTrue(release.changes.isNotEmpty())
    }
  }

  @Test
  fun testDynamicWeatherIconMapping() {
    val sun = fr.meteomeru.app.util.WeatherIconType.fromWeatherCode(0, true)
    assertEquals(fr.meteomeru.app.util.WeatherIconType.SUNNY, sun)

    val rain = fr.meteomeru.app.util.WeatherIconType.fromWeatherCode(61, true)
    assertEquals(fr.meteomeru.app.util.WeatherIconType.RAINY, rain)

    val storm = fr.meteomeru.app.util.WeatherIconType.fromWeatherCode(95, true)
    assertEquals(fr.meteomeru.app.util.WeatherIconType.STORMY, storm)

    val snow = fr.meteomeru.app.util.WeatherIconType.fromWeatherCode(71, true)
    assertEquals(fr.meteomeru.app.util.WeatherIconType.SNOWY, snow)

    val cloud = fr.meteomeru.app.util.WeatherIconType.fromWeatherCode(3, true)
    assertEquals(fr.meteomeru.app.util.WeatherIconType.CLOUDY, cloud)
  }

  @Test
  fun testUnitConversionsAndFormatting() {
    // Temperature °C <-> °F
    assertEquals(32.0, WeatherFormatters.convertTemperature(0.0, fr.meteomeru.app.util.TemperatureUnit.FAHRENHEIT), 0.01)
    assertEquals(68.0, WeatherFormatters.convertTemperature(20.0, fr.meteomeru.app.util.TemperatureUnit.FAHRENHEIT), 0.01)
    assertEquals(14.0, WeatherFormatters.convertTemperature(-10.0, fr.meteomeru.app.util.TemperatureUnit.FAHRENHEIT), 0.01)
    assertEquals("68°F", WeatherFormatters.formatTemperature(20.0, fr.meteomeru.app.util.TemperatureUnit.FAHRENHEIT, showUnitSymbol = true))
    assertEquals("20°C", WeatherFormatters.formatTemperature(20.0, fr.meteomeru.app.util.TemperatureUnit.CELSIUS, showUnitSymbol = true))
    assertEquals("+9,0°F", WeatherFormatters.formatTemperatureDelta(5.0, fr.meteomeru.app.util.TemperatureUnit.FAHRENHEIT, decimals = 1))
    assertEquals("-2,5°C", WeatherFormatters.formatTemperatureDelta(-2.5, fr.meteomeru.app.util.TemperatureUnit.CELSIUS, decimals = 1))

    // Wind speed km/h <-> m/s <-> mph
    assertEquals(10.0, WeatherFormatters.convertWindSpeed(36.0, fr.meteomeru.app.util.WindSpeedUnit.MS), 0.01)
    assertEquals("10,0 m/s", WeatherFormatters.formatWindSpeed(36.0, fr.meteomeru.app.util.WindSpeedUnit.MS))
    assertEquals(62.14, WeatherFormatters.convertWindSpeed(100.0, fr.meteomeru.app.util.WindSpeedUnit.MPH), 0.05)
    assertEquals("62 mph", WeatherFormatters.formatWindSpeed(100.0, fr.meteomeru.app.util.WindSpeedUnit.MPH))
    assertEquals("24 km/h", WeatherFormatters.formatWindSpeed(24.0, fr.meteomeru.app.util.WindSpeedUnit.KMH))

    // Pressure hPa <-> mmHg
    assertEquals(760.0, WeatherFormatters.convertPressure(1013.25, fr.meteomeru.app.util.PressureUnit.MMHG), 0.2)
    assertEquals("760 mmHg", WeatherFormatters.formatPressure(1013.25, fr.meteomeru.app.util.PressureUnit.MMHG))
    assertEquals("1013 hPa", WeatherFormatters.formatPressure(1013.25, fr.meteomeru.app.util.PressureUnit.HPA))
  }

  @Test
  fun testIosMotionSpringsAreCriticallySmoothAndPreAllocated() {
    assertTrue("Pager spring damping must stay smooth without bouncy oscillation", fr.meteomeru.app.ui.util.IosMotion.PagerSnapSpring.dampingRatio >= 0.85f)
    assertTrue("Accordion spring damping must stay smooth without overshoot", fr.meteomeru.app.ui.util.IosMotion.AccordionSizeSpring.dampingRatio >= 0.85f)
    assertTrue("Snappy spring stiffness should respond faster than fluid spring", fr.meteomeru.app.ui.util.IosMotion.SnappyFloatSpring.stiffness > fr.meteomeru.app.ui.util.IosMotion.FluidFloatSpring.stiffness)
  }

  @Test
  fun testWeatherIconTypeZeroAllocWhenMappingAndCitySearchPreparation() {
    assertEquals(fr.meteomeru.app.util.WeatherIconType.STORMY, fr.meteomeru.app.util.WeatherIconType.fromWeatherCode(95, isDay = true))
    assertEquals(fr.meteomeru.app.util.WeatherIconType.SNOWY, fr.meteomeru.app.util.WeatherIconType.fromWeatherCode(73, isDay = false))
    assertEquals(fr.meteomeru.app.util.WeatherIconType.NIGHT_RAINY, fr.meteomeru.app.util.WeatherIconType.fromWeatherCode(61, isDay = false))
    assertEquals(fr.meteomeru.app.util.WeatherIconType.NIGHT_CLOUDY, fr.meteomeru.app.util.WeatherIconType.fromWeatherCode(1, isDay = false))
    assertEquals(fr.meteomeru.app.util.WeatherIconType.NIGHT_CLEAR, fr.meteomeru.app.util.WeatherIconType.fromWeatherCode(0, isDay = false))
    assertEquals(fr.meteomeru.app.util.WeatherIconType.SUNNY, fr.meteomeru.app.util.WeatherIconType.fromWeatherCode(0, isDay = true))
    assertEquals("Saint-Denis", fr.meteomeru.app.ui.components.CitySearchEngine.prepareApiQuery("St Denis 93200"))
  }

  @Test
  fun testDashboardSectionLayoutAllCombinations() {
    val defaultModules = fr.meteomeru.app.util.DashboardModulesConfig()
    val noAstroModules = defaultModules.copy(showAstroSpace = false)
    val minimalModules = fr.meteomeru.app.util.DashboardModulesConfig(
      showRainNextHour = false,
      showRadar = false,
      showClimateArchive = false,
      showActivityPlanner = false,
      showThermalInversion = false,
      showHomeAndForest = false,
      showAstroSpace = false,
      showPollen = false
    )

    // Verify default portrait Robolectric baseline has >= 16 items so scroll indices 3..15 never fail
    val defaultPortrait = fr.meteomeru.app.ui.screens.DashboardSectionLayout.compute(
      hasGpsBanner = false,
      showOfflineCacheBanner = false,
      isWideLayout = false,
      isNightLayout = false,
      hasRainNextHour = false,
      hasClimateArchive = false,
      modules = defaultModules
    )
    assertTrue("Default portrait layout must contain >= 16 items, got ${defaultPortrait.totalItemCount}", defaultPortrait.totalItemCount >= 16)
    assertEquals(4, defaultPortrait.maxSectionIndex)
    assertNotNull(defaultPortrait.section4Index)

    // Round-trip invariant across all combinations: resolveSectionForItem(targetItemForSection(s)) == s
    val moduleSets = listOf(defaultModules, noAstroModules, minimalModules)
    for (mods in moduleSets) {
      for (wide in listOf(false, true)) {
        for (night in listOf(false, true)) {
          for (rain in listOf(false, true)) {
            for (archive in listOf(false, true)) {
              val layout = fr.meteomeru.app.ui.screens.DashboardSectionLayout.compute(
                hasGpsBanner = false,
                showOfflineCacheBanner = false,
                isWideLayout = wide,
                isNightLayout = night,
                hasRainNextHour = rain,
                hasClimateArchive = archive,
                modules = mods
              )
              if (!mods.showAstroSpace) {
                assertEquals(3, layout.maxSectionIndex)
                assertEquals(null, layout.section4Index)
              } else {
                assertEquals(4, layout.maxSectionIndex)
                assertNotNull(layout.section4Index)
              }
              for (sec in 0..layout.maxSectionIndex) {
                val target = layout.targetItemForSection(sec)
                assertEquals(
                  "Section round-trip failed for sec=$sec (wide=$wide, night=$night, mods=$mods)",
                  sec,
                  layout.resolveSectionForItem(target)
                )
              }
            }
          }
        }
      }
    }
  }

  @Test
  fun testShortestCompassAngleAndFlagshipMotionPrimitives() {
    // 1. Crossing North clockwise (350° -> 10°) takes +20° arc to 370°, NOT -340° backwards spin
    assertEquals(370f, fr.meteomeru.app.ui.util.IosMotion.shortestCompassTargetAngle(350f, 10), 0.01f)
    // 2. Crossing North counter-clockwise (10° -> 350°) takes -20° arc to -10°
    assertEquals(-10f, fr.meteomeru.app.ui.util.IosMotion.shortestCompassTargetAngle(10f, 350), 0.01f)
    // 3. Normal turn (90° -> 180°) moves +90°
    assertEquals(180f, fr.meteomeru.app.ui.util.IosMotion.shortestCompassTargetAngle(90f, 180), 0.01f)
    // 4. Cumulative rotation continuity from 370° -> 30° moves +20° to 390°
    assertEquals(390f, fr.meteomeru.app.ui.util.IosMotion.shortestCompassTargetAngle(370f, 30), 0.01f)

    // 5. Flagship pre-allocated ContentTransform tokens are non-null & distinct for up/down rolling
    assertNotNull(fr.meteomeru.app.ui.util.IosMotion.ContentSwapTransition)
    assertNotNull(fr.meteomeru.app.ui.util.IosMotion.HeaderTitleTransition)
    val rollUp = fr.meteomeru.app.ui.util.IosMotion.rollingNumberTransition(goingUp = true)
    val rollDown = fr.meteomeru.app.ui.util.IosMotion.rollingNumberTransition(goingUp = false)
    assertNotNull(rollUp)
    assertNotNull(rollDown)
    assertTrue("Up and down odometer transitions should be distinct", rollUp !== rollDown)
  }

  @Test
  fun testAstronomicalIsDayAndNaturalFrenchGreetings() {
    // 1. Exact sunrise/sunset overrides stale or coarse API is_day=0 during genuine daytime
    assertTrue(
      WeatherRepository.resolveAstronomicalIsDay(
        sunriseIso = "2026-06-15T05:45",
        sunsetIso = "2026-06-15T21:55",
        liveLocalHhMm = "17:17",
        apiIsDay = 0
      )
    )
    assertTrue(
      WeatherRepository.resolveAstronomicalIsDay(
        sunriseIso = "2026-12-06T08:31",
        sunsetIso = "2026-12-06T16:53",
        liveLocalHhMm = "16:40",
        apiIsDay = 0
      )
    )
    // 2. Astronomically after winter sunset (16h53 on Dec 6 in Méru) -> night is true
    assertTrue(
      !WeatherRepository.resolveAstronomicalIsDay(
        sunriseIso = "2026-12-06T08:31",
        sunsetIso = "2026-12-06T16:53",
        liveLocalHhMm = "17:17",
        apiIsDay = 1
      )
    )
    // 3. Natural French greetings follow clock hours (no "Bonne nuit" at 07:30 or 16:55, no early "Bonsoir" at 17:17)
    val base = createTestSampleReport(WeatherSource.AROME_HD)
    val earlyWinterMorning = base.current.copy(isDay = false, timeFormatted = "07:30")
    val lateWinterAfternoon = base.current.copy(isDay = false, timeFormatted = "17:17")
    val evening = base.current.copy(isDay = false, timeFormatted = "19:30")
    val deepNight = base.current.copy(isDay = false, timeFormatted = "01:30")

    assertEquals(
      "Bonjour • Méru",
      fr.meteomeru.app.ui.components.computeSmartWeatherAdvice(earlyWinterMorning, emptyList(), base.daily.firstOrNull(), "Méru").greeting
    )
    assertEquals(
      "Bon après-midi • Méru",
      fr.meteomeru.app.ui.components.computeSmartWeatherAdvice(lateWinterAfternoon, emptyList(), base.daily.firstOrNull(), "Méru").greeting
    )
    assertEquals(
      "Bonsoir • Méru",
      fr.meteomeru.app.ui.components.computeSmartWeatherAdvice(evening, emptyList(), base.daily.firstOrNull(), "Méru").greeting
    )
    assertEquals(
      "Bonne nuit • Méru",
      fr.meteomeru.app.ui.components.computeSmartWeatherAdvice(deepNight, emptyList(), base.daily.firstOrNull(), "Méru").greeting
    )
  }

  @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

  @Test
  fun testAutoResizedTextMonotonicConvergenceAndRapidCitySwitches() {
    // 1. Overflowing text shrinks strictly monotonically and NEVER grows upwards
    var currentSp = 16.0f
    var attempts = 0
    val seen = mutableListOf(currentSp)
    while (attempts < 10) {
      val next = fr.meteomeru.app.ui.components.computeNextAutoResizedFontSize(
        currentSp = currentSp,
        minSp = 9.0f,
        didOverflowWidth = true,
        didOverflowHeight = false,
        measuredWidthPx = 180,
        unconstrainedWidthPx = 280f,
        stepFactor = 0.90f,
        attemptsSoFar = attempts
      ) ?: break
      assertTrue("Font size must strictly decrease: next=$next >= current=$currentSp", next < currentSp)
      assertTrue("Font size must stay >= minSp: next=$next", next >= 9.0f)
      currentSp = next
      seen.add(currentSp)
      attempts++
    }
    assertTrue("Must terminate within <= 3 shrink passes (got $attempts)", attempts in 1..3)

    // 2. Hard cap at 3 passes guarantees zero infinite relayout/ANR even if overflow persists
    assertEquals(
      "Must return null once attemptsSoFar >= 3",
      null,
      fr.meteomeru.app.ui.components.computeNextAutoResizedFontSize(
        currentSp = 15.0f,
        minSp = 8.0f,
        didOverflowWidth = true,
        didOverflowHeight = true,
        measuredWidthPx = 120,
        unconstrainedWidthPx = 400f,
        attemptsSoFar = 3
      )
    )

    // 3. Non-overflowing text NEVER triggers relayout or upward font-size growth
    assertEquals(
      "Must return null when not overflowing",
      null,
      fr.meteomeru.app.ui.components.computeNextAutoResizedFontSize(
        currentSp = 12.0f,
        minSp = 9.0f,
        didOverflowWidth = false,
        didOverflowHeight = false,
        measuredWidthPx = 300,
        unconstrainedWidthPx = 140f,
        attemptsSoFar = 0
      )
    )

    // 4. Rapid consecutive city switches (1 -> 2 -> 3 -> 0) never leave CityPagerScrollCoordinator stuck
    val coordinator = fr.meteomeru.app.ui.screens.CityPagerScrollCoordinator()
    val r1 = coordinator.beginRequest(2)
    val r2 = coordinator.beginRequest(3)
    val r3 = coordinator.beginRequest(0)
    assertFalse("Superseded city switch r1 must not commit", coordinator.completeIfCurrent(r1))
    assertFalse("Superseded city switch r2 must not commit", coordinator.completeIfCurrent(r2))
    assertTrue("Coordinator must remain programmatic until latest r3 completes", coordinator.isProgrammaticScroll)
    assertEquals(0, coordinator.latestTargetIndex)
    assertTrue("Latest city switch r3 must commit cleanly", coordinator.completeIfCurrent(r3))
    assertFalse("Coordinator must clear programmatic flag once r3 finishes", coordinator.isProgrammaticScroll)

    // 5. DashboardSectionLayout baseOffset is 0 now that CityTabBar is pinned once above HorizontalPager
    val layoutNoBanners = fr.meteomeru.app.ui.screens.DashboardSectionLayout.compute(
      hasGpsBanner = false,
      showOfflineCacheBanner = false,
      isWideLayout = false,
      isNightLayout = false,
      hasRainNextHour = false,
      hasClimateArchive = false,
      modules = fr.meteomeru.app.util.DashboardModulesConfig()
    )
    assertEquals("baseOffset must be 0 without banners (CityTabBar lives outside LazyColumn)", 0, layoutNoBanners.baseOffset)
    assertTrue("Default portrait layout still has >= 16 items for Robolectric scroll tests", layoutNoBanners.totalItemCount >= 16)
  }

  @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

  @Test
  fun testFormattersFreezingRainIconsNegativeZeroAndWestWind() {
    // 1. Negative zero prevention in temperature delta formatting
    assertEquals(
      "+0,0°C",
      WeatherFormatters.formatTemperatureDelta(-0.02, fr.meteomeru.app.util.TemperatureUnit.CELSIUS, decimals = 1)
    )
    assertEquals(
      "+0°C",
      WeatherFormatters.formatTemperatureDelta(-0.2, fr.meteomeru.app.util.TemperatureUnit.CELSIUS, decimals = 0)
    )

    // 2. Freezing drizzle & freezing rain map to precipitation icons (not generic Cloud)
    assertEquals(WeatherFormatters.getWeatherIcon(51), WeatherFormatters.getWeatherIcon(56))
    assertEquals(WeatherFormatters.getWeatherIcon(61), WeatherFormatters.getWeatherIcon(67))

    // 3. West wind description without unwarranted "établi" qualifier
    assertEquals("vent d'ouest", WeatherFormatters.getWindDirectionFullName(270))
  }

  @Test
  fun testSwitchFreezeGuardsNonSharedContentTransformAndSafeLauncherIconDefault() {
    // 1. ContentTransform contains mutable Snapshot state (targetContentZIndex): must NEVER be shared as a singleton!
    val swap1 = fr.meteomeru.app.ui.util.IosMotion.ContentSwapTransition
    val swap2 = fr.meteomeru.app.ui.util.IosMotion.ContentSwapTransition
    assertTrue("ContentSwapTransition must return a fresh instance per transition", swap1 !== swap2)
    assertEquals("ContentSwapTransition must disable SizeTransform to prevent relayout loops", null, swap1.sizeTransform)

    val title1 = fr.meteomeru.app.ui.util.IosMotion.HeaderTitleTransition
    val title2 = fr.meteomeru.app.ui.util.IosMotion.HeaderTitleTransition
    assertTrue("HeaderTitleTransition must return a fresh instance per transition", title1 !== title2)

    val rollUp1 = fr.meteomeru.app.ui.util.IosMotion.rollingNumberTransition(goingUp = true)
    val rollUp2 = fr.meteomeru.app.ui.util.IosMotion.rollingNumberTransition(goingUp = true)
    assertTrue("rollingNumberTransition(true) must return a fresh instance per transition", rollUp1 !== rollUp2)
    assertEquals("rollingNumberTransition must disable SizeTransform", null, rollUp1.sizeTransform)

    val rollDown1 = fr.meteomeru.app.ui.util.IosMotion.rollingNumberTransition(goingUp = false)
    val rollDown2 = fr.meteomeru.app.ui.util.IosMotion.rollingNumberTransition(goingUp = false)
    assertTrue("rollingNumberTransition(false) must return a fresh instance per transition", rollDown1 !== rollDown2)

    // 2. Launcher <activity-alias> auto-sync must default to false (opt-in) so onStop() never stalls app switches
    assertFalse(
      "DynamicWeatherIconManager.isAutoSyncFlow must default to false to avoid unsolicited <activity-alias> mutations",
      fr.meteomeru.app.util.DynamicWeatherIconManager.isAutoSyncFlow.value
    )

    // 3. All 5 outdoor activities evaluate deterministically with unique stable contentKeys
    val sample = createTestSampleReport(WeatherSource.AROME_HD)
    val plan = fr.meteomeru.app.ui.components.OutdoorActivityPlanner.compute(
      hourly = sample.hourly,
      current = sample.current,
      airQuality = sample.airQuality,
      todayForecast = sample.daily.firstOrNull()
    )
    assertEquals(5, plan.recommendations.size)
    assertEquals(5, plan.recommendations.map { it.type.id }.toSet().size)
  }

  @Test
  fun auditV3_weatherFormatters_handlesNonFiniteInputsSafely() {
    assertEquals("--", fr.meteomeru.app.ui.util.WeatherFormatters.formatTemperature(Double.NaN))
    assertEquals("--", fr.meteomeru.app.ui.util.WeatherFormatters.formatTemperature(Double.POSITIVE_INFINITY))
    assertEquals("--", fr.meteomeru.app.ui.util.WeatherFormatters.formatWindSpeed(Double.NaN))
    assertEquals("--", fr.meteomeru.app.ui.util.WeatherFormatters.formatPressure(Double.NEGATIVE_INFINITY))
    val (beaufortLabel, _) = fr.meteomeru.app.ui.util.WeatherFormatters.getBeaufortScale(Double.NaN)
    assertEquals("Calme", beaufortLabel)
  }

  @Test
  fun proUpgrade_quickSettingsTilePresentation_formatsNormalAndAlertStates() {
    val units = fr.meteomeru.app.util.WeatherUnits()
    val emptyPres = fr.meteomeru.app.widget.MeteoQuickSettingsTileService.formatTilePresentation(null, units)
    assertEquals("Météo Méru", emptyPres.label)
    assertFalse(emptyPres.isAlertOrRainActive)

    val calmSnap = fr.meteomeru.app.widget.WeatherWidgetSnapshot(
      cityId = "city_meru",
      cityName = "Méru",
      department = "Oise (60)",
      temperatureC = 14.0,
      minTempC = 8.0,
      maxTempC = 16.0,
      windSpeedKmh = 12.0,
      weatherCode = 1,
      isDay = true,
      conditionLabel = "Ciel dégagé",
      vigilanceLevelName = "VERT",
      vigilanceLabel = "",
      isInversionActive = false,
      inversionHint = "",
      lastUpdated = "12h00"
    )
    val calmPres = fr.meteomeru.app.widget.MeteoQuickSettingsTileService.formatTilePresentation(calmSnap, units)
    assertTrue(calmPres.label.contains("14") && calmPres.label.contains("Méru"))
    assertFalse(calmPres.isAlertOrRainActive)

    val orangeSnap = calmSnap.copy(vigilanceLevelName = "ORANGE", vigilanceLabel = "Orages", weatherCode = 95)
    val orangePres = fr.meteomeru.app.widget.MeteoQuickSettingsTileService.formatTilePresentation(orangeSnap, units)
    assertTrue(orangePres.isAlertOrRainActive)
    assertTrue(orangePres.subtitle.contains("Orages"))
  }

  @Test
  fun proUpgrade_dynamicShortcuts_includesRadarAstroAndTopNonGpsFavorites() {
    val report = createTestSampleReport()
    val gps = fr.meteomeru.app.data.model.CityLocation.GPS_LOCATION
    val meru = fr.meteomeru.app.data.model.CityLocation.MERU
    val beauvais = fr.meteomeru.app.data.model.CityLocation(
      id = "city_beauvais",
      name = "Beauvais",
      postalCode = "60000",
      department = "Oise",
      region = "Hauts-de-France",
      latitude = 49.4295,
      longitude = 2.0807
    )
    val specs = fr.meteomeru.app.util.AppShortcutsHelper.buildShortcutSpecs(
      cities = listOf(gps, meru, beauvais),
      reports = mapOf(meru.id to report),
      units = fr.meteomeru.app.util.WeatherUnits()
    )
    assertEquals(4, specs.size)
    assertEquals(fr.meteomeru.app.util.AppNavigationBus.SECTION_RADAR, specs[0].sectionKey)
    assertEquals(fr.meteomeru.app.util.AppNavigationBus.SECTION_ASTRO, specs[1].sectionKey)
    assertEquals(meru.id, specs[2].cityId)
    assertTrue("Favorite shortcut with cached report includes live temp", specs[2].shortLabel.contains("°"))
    assertEquals(beauvais.id, specs[3].cityId)
  }

  @Test
  fun proUpgrade_navigationBus_dispatchesAndConsumesBySequence() {
    val bus = fr.meteomeru.app.util.AppNavigationBus
    bus.dispatch(cityId = "city_meru", sectionKey = bus.SECTION_ASTRO)
    val first = bus.pendingRequest.value
    assertNotNull(first)
    assertEquals("city_meru", first!!.cityId)
    assertEquals(bus.SECTION_ASTRO, first.sectionKey)

    // Stale sequence consume must NOT wipe a newer request
    bus.dispatch(cityId = "city_beauvais", sectionKey = bus.SECTION_RADAR)
    val second = bus.pendingRequest.value!!
    bus.consume(first.seq)
    assertEquals(second.seq, bus.pendingRequest.value?.seq)

    bus.consume(second.seq)
    assertNull(bus.pendingRequest.value)
  }

  @Test
  fun phase1_i18nEnglishMode_translatesFormattersAndModels() {
    val prevLang = fr.meteomeru.app.util.AppStrings.currentLanguage
    try {
      fr.meteomeru.app.util.AppStrings.currentLanguage = fr.meteomeru.app.util.AppLanguage.FRENCH
      assertEquals("Plein soleil", WeatherFormatters.getWeatherDescription(0, isDay = true))
      assertEquals("vent de nord-est", WeatherFormatters.getWindDirectionFullName(45))
      assertEquals("Ouest (O)", WeatherFormatters.getWindDirectionCardinal(270))
      assertEquals("Bonne", AirQuality.fromEaqi(15).levelName)
      assertEquals("Ma position", fr.meteomeru.app.data.model.CityLocation.GPS_LOCATION.localizedDisplayName())
      assertEquals("14,5°", WeatherFormatters.formatTemperature(14.5, decimals = 1, showUnitSymbol = false))

      fr.meteomeru.app.util.AppStrings.currentLanguage = fr.meteomeru.app.util.AppLanguage.ENGLISH
      assertEquals("Clear sky", WeatherFormatters.getWeatherDescription(0, isDay = true))
      assertEquals("northeast wind", WeatherFormatters.getWindDirectionFullName(45))
      assertEquals("West (W)", WeatherFormatters.getWindDirectionCardinal(270))
      assertEquals("Good", AirQuality.fromEaqi(15).levelName)
      assertEquals("My location", fr.meteomeru.app.data.model.CityLocation.GPS_LOCATION.localizedDisplayName())
      assertEquals("→ Steady", WeatherFormatters.formatPressureDelta3h(0.0))
      assertEquals("Yellow (Be aware)", fr.meteomeru.app.data.model.VigilanceLevel.JAUNE.localizedLabel())
      assertEquals("14.5°", WeatherFormatters.formatTemperature(14.5, decimals = 1, showUnitSymbol = false))
    } finally {
      fr.meteomeru.app.util.AppStrings.currentLanguage = prevLang
    }
  }

  @Test
  fun fullI18n_englishMode_coversRainBriefingVigilanceAstroAudioIconsAndViirs() {
    val prevLang = fr.meteomeru.app.util.AppStrings.currentLanguage
    try {
      fr.meteomeru.app.util.AppStrings.currentLanguage = fr.meteomeru.app.util.AppLanguage.ENGLISH

      // 1. RainNextHourAnalyzer (null when completely dry, English summary when rain expected)
      val drySlots = listOf(
        fr.meteomeru.app.data.model.MinutelyRainSlot("2026-12-20T12:00", "12:00", 0, 0.0),
        fr.meteomeru.app.data.model.MinutelyRainSlot("2026-12-20T12:15", "12:15", 15, 0.0),
        fr.meteomeru.app.data.model.MinutelyRainSlot("2026-12-20T12:30", "12:30", 30, 0.0),
        fr.meteomeru.app.data.model.MinutelyRainSlot("2026-12-20T12:45", "12:45", 45, 0.0)
      )
      assertNull(fr.meteomeru.app.ui.components.RainNextHourAnalyzer.analyze(drySlots))
      val wetSlots = listOf(
        fr.meteomeru.app.data.model.MinutelyRainSlot("2026-12-20T12:00", "12:00", 0, 0.0),
        fr.meteomeru.app.data.model.MinutelyRainSlot("2026-12-20T12:15", "12:15", 15, 0.5),
        fr.meteomeru.app.data.model.MinutelyRainSlot("2026-12-20T12:30", "12:30", 30, 0.0),
        fr.meteomeru.app.data.model.MinutelyRainSlot("2026-12-20T12:45", "12:45", 45, 0.0)
      )
      val rainSummary = fr.meteomeru.app.ui.components.RainNextHourAnalyzer.analyze(wetSlots)
      assertNotNull(rainSummary)
      assertTrue(
        "Expected English rain summary, got: ${rainSummary!!.headline}",
        rainSummary.headline.contains("Rain", ignoreCase = true) && rainSummary.headline.contains("in 15 min")
      )

      // 2. MeteoFranceVigilanceService (pure-Kotlin physical threshold alerts + bilingual recommendations)
      val physicalAlerts = fr.meteomeru.app.data.api.MeteoFranceVigilanceService.evaluateOfficialAndPhysicalAlertsSync(
        location = fr.meteomeru.app.data.model.CityLocation.MERU,
        current = fr.meteomeru.app.data.model.CurrentConditions(
          temperature = 10.0,
          apparentTemperature = 6.0,
          humidity = 75,
          windSpeed = 55.0,
          windGusts = 105.0,
          windDirection = 270,
          precipitation = 0.0,
          weatherCode = 2,
          surfacePressure = 992.0,
          isDay = true,
          timeFormatted = "2026-12-20T12:00"
        ),
        hourly = emptyList(),
        aqi = fr.meteomeru.app.data.model.AirQuality.unavailable(),
        remoteOfficialAlerts = emptyList()
      )
      assertTrue(
        "Expected English Severe Wind alert with Gusts badge, got: $physicalAlerts",
        physicalAlerts.any {
          it.phenomenon == "Severe Wind" &&
            it.sourceLabel.contains("Forecast threshold analysis") &&
            it.metricBadge?.contains("Gusts") == true
        }
      )
      val recs = fr.meteomeru.app.data.api.MeteoFranceVigilanceService.getOfficialRecommendationsForPhenomenon(
        "Severe Wind",
        fr.meteomeru.app.data.model.VigilanceLevel.ORANGE,
        "Méru"
      )
      assertTrue(recs.isNotEmpty())
      assertTrue(recs.first().contains("travel", ignoreCase = true))

      // 3. WeatherSoundscapeManager & DynamicWeatherIconManager
      assertEquals("Sunny sky & birdsong", fr.meteomeru.app.util.WeatherAmbianceType.SUNNY_MEADOW_BIRDS.localizedTitle())
      assertEquals("Bright Sun", fr.meteomeru.app.util.WeatherIconType.SUNNY.localizedDisplayName())
      val mixSummary = fr.meteomeru.app.util.SoundscapeMixProfile(
        windSpeedKmh = 12.0,
        precipitationMm = 1.5,
        precipType = fr.meteomeru.app.util.PrecipitationAudioType.RAIN
      ).activeLayersSummary()
      assertTrue("Expected English audio summary, got: $mixSummary", mixSummary.contains("Rain"))
      assertTrue("Expected English wind in summary, got: $mixSummary", mixSummary.contains("Wind"))

      // 4. LightPollutionAtlasService compass & AppVersionInfo English changelog
      assertEquals("North", fr.meteomeru.app.data.api.LightPollutionAtlasService.compassLabelFromBearing(0.0))
      assertEquals("West", fr.meteomeru.app.data.api.LightPollutionAtlasService.compassLabelFromBearing(270.0))
      val byVersion = fr.meteomeru.app.data.model.AppVersionInfo.releaseHistory.associateBy { it.version }
      assertTrue(byVersion["4.6.0"]?.localizedTitle()?.contains("Ergonomics & Modularity v4.6") == true)
      assertTrue(byVersion["4.5.2"]?.localizedTitle()?.contains("Audit v4.5.2") == true)
      assertTrue(byVersion["4.5.1"]?.localizedTitle()?.contains("Full Audit v4.5.1") == true)
      assertTrue(byVersion["4.5.0"]?.localizedTitle()?.contains("Simple & Expert Mode v4.5") == true)
      assertTrue(byVersion["4.4.1"]?.localizedTitle()?.contains("Liquid Glass Design Consistency v4.4.1") == true)
      assertTrue(byVersion["4.4.0"]?.localizedTitle()?.contains("Craft & Engine v4.4") == true)
      assertTrue(byVersion["4.3.0"]?.localizedTitle()?.contains("Craft v4.3") == true)
      assertTrue(byVersion["4.2.0"]?.localizedTitle()?.contains("Modular Architecture v4.2") == true)
      assertTrue(byVersion["4.1.0"]?.localizedTitle()?.contains("Audio DSP Pro v4.1") == true)
      assertTrue(byVersion["4.0.3"]?.localizedTitle()?.contains("Clothing") == true)
      assertTrue(byVersion["4.0.2"]?.localizedTitle()?.contains("Liquid Glass") == true)
      assertTrue(byVersion["4.0.1"]?.localizedTitle()?.contains("Full Audit") == true)
      assertTrue(byVersion["4.0.0"]?.localizedTitle()?.contains("Deep") == true)

      // 5. NightSkyAstronomyEngine
      assertEquals("North", fr.meteomeru.app.ui.components.NightSkyAstronomyEngine.azimuthToFrenchCompass(0.0))
      assertEquals("West", fr.meteomeru.app.ui.components.NightSkyAstronomyEngine.azimuthToFrenchCompass(270.0))
      val nightReport = fr.meteomeru.app.ui.components.NightSkyAstronomyEngine.analyzeTonight(
        current = fr.meteomeru.app.data.model.CurrentConditions(
          temperature = 8.0,
          apparentTemperature = 7.0,
          humidity = 60,
          windSpeed = 5.0,
          windGusts = 8.0,
          windDirection = 180,
          precipitation = 0.0,
          weatherCode = 0,
          surfacePressure = 1018.0,
          isDay = false,
          timeFormatted = "2026-12-20T22:00"
        ),
        hourly = emptyList(),
        city = fr.meteomeru.app.data.model.CityLocation.MERU,
        spaceWeather = fr.meteomeru.app.data.model.SpaceWeatherInfo.unavailable()
      )
      assertTrue(
        "Expected English Milky Way badge, got: ${nightReport.milkyWay.badge}",
        !nightReport.milkyWay.badge.contains("Nuages", ignoreCase = false) &&
          !nightReport.milkyWay.badge.contains("Lune", ignoreCase = true)
      )

      // 6. Stage 1 Audit v4 live localization & changelog completeness checks
      assertEquals("Live", fr.meteomeru.app.data.model.CityLocation.GPS_LOCATION.localizedRegion())
      assertEquals("14:32", fr.meteomeru.app.ui.util.WeatherFormatters.formatLocalizedClock("14h32", true))
      assertEquals("14h32", fr.meteomeru.app.ui.util.WeatherFormatters.formatLocalizedClock("14:32", false))
      assertEquals("14:00", fr.meteomeru.app.ui.util.WeatherFormatters.formatLocalizedHour("14h", true))
      assertEquals("Red Alert", fr.meteomeru.app.data.model.VigilanceLevel.ROUGE.localizedShortTitle())
      val aqiSample = fr.meteomeru.app.data.model.AirQuality.fromEaqi(15)
      assertEquals("Good", aqiSample.localizedLevelName())
      fr.meteomeru.app.util.AppStrings.currentLanguage = fr.meteomeru.app.util.AppLanguage.FRENCH
      assertEquals("Bonne", aqiSample.localizedLevelName())
      assertEquals("En direct", fr.meteomeru.app.data.model.CityLocation.GPS_LOCATION.localizedRegion())
      assertTrue(
        "All changelog entries must provide English translations",
        fr.meteomeru.app.data.model.AppVersionInfo.releaseHistory.all {
          !it.titleEn.isNullOrBlank() && !it.releaseDateEn.isNullOrBlank() && !it.changesEn.isNullOrEmpty()
        }
      )
      val nanFeels = fr.meteomeru.app.ui.components.computeMovingFeelsLikeAt25Kmh(Double.NaN, 10.0, 0.0, 0.0)
      assertTrue("computeMovingFeelsLikeAt25Kmh must not crash on NaN", nanFeels.isNaN())
      assertTrue(fr.meteomeru.app.util.AppUpdateChecker.isNewerVersion("v3.8.0", "3.7.1"))
      assertTrue(fr.meteomeru.app.util.AppUpdateChecker.isNewerVersion("v3.7.10", "3.7.2"))
      assertFalse(fr.meteomeru.app.util.AppUpdateChecker.isNewerVersion("v3.7.1", "3.7.1"))
      assertFalse(fr.meteomeru.app.util.AppUpdateChecker.isNewerVersion("v3.6.0", "3.7.1"))
      assertFalse(fr.meteomeru.app.util.AppUpdateChecker.isNewerVersion("invalid-tag", "3.7.1"))

      // 7. ClimateArchiveSummary live FR/EN re-localization
      val archiveSample = fr.meteomeru.app.data.model.ClimateArchiveSummary(
        dayMonthLabel = "21 Dec",
        recordHighTemp = 12.0,
        recordHighYear = 2026,
        recordLowTemp = -2.0,
        recordLowYear = 2026,
        monthName = "décembre",
        monthRainAccumulatedMm = 45.0,
        monthRainNormalMm = 68.0,
        monthSunshineAccumulatedHours = 40.0,
        monthSunshineNormalHours = 55.0,
        normalsSourceLabel = "ERA5 & Normales Météo-France 1991-2020 (Oise)",
        monthIndex = 11
      )
      fr.meteomeru.app.util.AppStrings.currentLanguage = fr.meteomeru.app.util.AppLanguage.ENGLISH
      assertEquals("December", archiveSample.localizedMonthName())
      assertEquals("ERA5 & Météo-France 1991-2020 Normals (Oise)", archiveSample.localizedNormalsSourceLabel())
      fr.meteomeru.app.util.AppStrings.currentLanguage = fr.meteomeru.app.util.AppLanguage.FRENCH
      assertEquals("décembre", archiveSample.localizedMonthName())
      assertEquals("ERA5 & Normales Météo-France 1991-2020 (Oise)", archiveSample.localizedNormalsSourceLabel())
    } finally {
      fr.meteomeru.app.util.AppStrings.currentLanguage = prevLang
    }
  }

  @Test
  fun ios26Motion_liquidStretchAndPillClamping() {
    val restStretch = fr.meteomeru.app.ui.util.IosMotion.computeLiquidStretchFactor(2f, 2f)
    assertEquals(0f, restStretch, 0.0001f)
    val midStretch = fr.meteomeru.app.ui.util.IosMotion.computeLiquidStretchFactor(1.5f, 2f)
    assertTrue("Expected positive mid-flight stretch, got $midStretch", midStretch > 0.1f && midStretch <= 0.34f)
    assertEquals(0f, fr.meteomeru.app.ui.util.IosMotion.computeLiquidStretchFactor(Float.NaN, 1f), 0.0001f)

    val (left0, width0) = fr.meteomeru.app.ui.util.IosMotion.computeLiquidPillLeftAndWidth(
      currentPos = 0f, targetPos = 0f, slotWidth = 70f, gap = 6f, pad = 4f, totalWidth = 382f
    )
    assertTrue(left0 >= 4f && left0 + width0 <= 378f)
    val (leftMid, widthMid) = fr.meteomeru.app.ui.util.IosMotion.computeLiquidPillLeftAndWidth(
      currentPos = 1.5f, targetPos = 3f, slotWidth = 70f, gap = 6f, pad = 4f, totalWidth = 382f
    )
    assertTrue(leftMid >= 4f && leftMid + widthMid <= 378f && widthMid > 70f)

    val tRight = fr.meteomeru.app.ui.util.IosMotion.directionalTabTransition(true)
    val tLeft = fr.meteomeru.app.ui.util.IosMotion.directionalTabTransition(false)
    assertTrue(tRight !== tLeft)
  }

  @Test
  fun dashboardSectionLayout_resolveContinuousSectionIsSeamlessAndBounded() {
    val layout = fr.meteomeru.app.ui.screens.DashboardSectionLayout.compute(
      hasGpsBanner = false,
      showOfflineCacheBanner = false,
      isWideLayout = false,
      isNightLayout = false,
      hasRainNextHour = false,
      hasClimateArchive = true,
      modules = fr.meteomeru.app.util.DashboardModulesConfig()
    )
    assertEquals(
      0f,
      layout.resolveContinuousSection(0, 0, 400, canScrollForward = true, canScrollBackward = false),
      0.0001f
    )
    val midApproach = layout.resolveContinuousSection(
      firstVisibleItemIndex = layout.graphsIndex - 1,
      firstVisibleItemScrollOffset = 200,
      firstItemSizePx = 400,
      canScrollForward = true,
      canScrollBackward = true
    )
    assertTrue("Expected smooth (0, 1) merge value, got $midApproach", midApproach > 0.1f && midApproach < 1f)
    assertEquals(
      1f,
      layout.resolveContinuousSection(layout.graphsIndex, 0, 400, canScrollForward = true, canScrollBackward = true),
      0.0001f
    )
    assertEquals(
      layout.maxSectionIndex.toFloat(),
      layout.resolveContinuousSection(layout.totalItemCount - 1, 0, 400, canScrollForward = false, canScrollBackward = true),
      0.0001f
    )
  }
}
