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


class AstronomyAndAtmosphereUnitTest {
  @Test
  fun testMoonPhaseCalculation() {
    val moon = fr.meteomeru.app.ui.components.MoonCalculator.calculateCurrentMoon()
    assertNotNull(moon.phaseName)
    assertTrue(moon.illuminationPercent in 0..100)
    assertTrue(moon.phaseFraction in 0f..1f)
  }

  @Test
  fun testSunTimeCalculation() {
    val sunCalc = fr.meteomeru.app.ui.components.CompanionEphemerisTestHelper.calculateTestSunTime("07h30", "19h30")
    assertEquals("07h30", sunCalc.sunriseFormatted)
    assertEquals("19h30", sunCalc.sunsetFormatted)
    assertEquals(720, sunCalc.totalDaylightMinutes)
    assertEquals("12h 00min", sunCalc.totalDaylightLabel)
    assertNotNull(sunCalc.remainingDaylightLabel)
  }

  @Test
  fun testXiaomiWeatherAtmosphereSceneResolutionAndGoldenHour() {
    // 1. All 11 distinct Xiaomi-inspired 3D scenes resolve deterministically
    assertEquals(
      fr.meteomeru.app.ui.components.WeatherAtmosphereScene.SUNNY_DAY,
      fr.meteomeru.app.ui.components.WeatherAtmosphereScene.resolve(
        weatherCode = 0,
        isDay = true,
        currentTimeFormatted = "13:30",
        sunrise = "07:15",
        sunset = "19:45"
      )
    )
    assertEquals(
      fr.meteomeru.app.ui.components.WeatherAtmosphereScene.GOLDEN_HOUR,
      fr.meteomeru.app.ui.components.WeatherAtmosphereScene.resolve(
        weatherCode = 1,
        isDay = true,
        currentTimeFormatted = "07:40",
        sunrise = "07:15",
        sunset = "19:45"
      )
    )
    assertEquals(
      fr.meteomeru.app.ui.components.WeatherAtmosphereScene.GOLDEN_HOUR,
      fr.meteomeru.app.ui.components.WeatherAtmosphereScene.resolve(
        weatherCode = 0,
        isDay = true,
        currentTimeFormatted = "19h20",
        sunrise = "07h15",
        sunset = "19h45"
      )
    )
    assertEquals(
      fr.meteomeru.app.ui.components.WeatherAtmosphereScene.PARTLY_CLOUDY_DAY,
      fr.meteomeru.app.ui.components.WeatherAtmosphereScene.resolve(weatherCode = 2, isDay = true)
    )
    assertEquals(
      fr.meteomeru.app.ui.components.WeatherAtmosphereScene.OVERCAST_DAY,
      fr.meteomeru.app.ui.components.WeatherAtmosphereScene.resolve(weatherCode = 3, isDay = true)
    )
    assertEquals(
      fr.meteomeru.app.ui.components.WeatherAtmosphereScene.MIST_FOG,
      fr.meteomeru.app.ui.components.WeatherAtmosphereScene.resolve(weatherCode = 45, isDay = true)
    )
    assertEquals(
      fr.meteomeru.app.ui.components.WeatherAtmosphereScene.MIST_FOG,
      fr.meteomeru.app.ui.components.WeatherAtmosphereScene.resolve(weatherCode = 48, isDay = false)
    )
    assertEquals(
      fr.meteomeru.app.ui.components.WeatherAtmosphereScene.MIST_FOG,
      fr.meteomeru.app.ui.components.WeatherAtmosphereScene.resolve(weatherCode = 3, isDay = true, visibilityMeters = 900.0)
    )
    assertEquals(
      fr.meteomeru.app.ui.components.WeatherAtmosphereScene.RAIN_3D,
      fr.meteomeru.app.ui.components.WeatherAtmosphereScene.resolve(weatherCode = 61, isDay = true)
    )
    assertEquals(
      fr.meteomeru.app.ui.components.WeatherAtmosphereScene.RAIN_3D,
      fr.meteomeru.app.ui.components.WeatherAtmosphereScene.resolve(weatherCode = 3, isDay = false, precipitationMm = 0.4)
    )
    assertEquals(
      fr.meteomeru.app.ui.components.WeatherAtmosphereScene.FREEZING_RAIN_HAIL,
      fr.meteomeru.app.ui.components.WeatherAtmosphereScene.resolve(weatherCode = 67, isDay = true)
    )
    assertEquals(
      fr.meteomeru.app.ui.components.WeatherAtmosphereScene.THUNDERSTORM_3D,
      fr.meteomeru.app.ui.components.WeatherAtmosphereScene.resolve(weatherCode = 95, isDay = false)
    )
    assertEquals(
      fr.meteomeru.app.ui.components.WeatherAtmosphereScene.SNOW_3D,
      fr.meteomeru.app.ui.components.WeatherAtmosphereScene.resolve(weatherCode = 73, isDay = true)
    )
    assertEquals(
      fr.meteomeru.app.ui.components.WeatherAtmosphereScene.CLEAR_NIGHT,
      fr.meteomeru.app.ui.components.WeatherAtmosphereScene.resolve(weatherCode = 0, isDay = false)
    )
    assertEquals(
      fr.meteomeru.app.ui.components.WeatherAtmosphereScene.CLOUDY_NIGHT,
      fr.meteomeru.app.ui.components.WeatherAtmosphereScene.resolve(weatherCode = 3, isDay = false)
    )

    // 2. LTPO frame-rate pacing policy: high-FPS strictly for precipitation/storm/snow
    assertTrue(fr.meteomeru.app.ui.components.WeatherAtmosphereScene.RAIN_3D.requiresHighFps)
    assertTrue(fr.meteomeru.app.ui.components.WeatherAtmosphereScene.FREEZING_RAIN_HAIL.requiresHighFps)
    assertTrue(fr.meteomeru.app.ui.components.WeatherAtmosphereScene.THUNDERSTORM_3D.requiresHighFps)
    assertTrue(fr.meteomeru.app.ui.components.WeatherAtmosphereScene.SNOW_3D.requiresHighFps)
    assertTrue(!fr.meteomeru.app.ui.components.WeatherAtmosphereScene.SUNNY_DAY.requiresHighFps)
    assertTrue(!fr.meteomeru.app.ui.components.WeatherAtmosphereScene.MIST_FOG.requiresHighFps)
    assertTrue(!fr.meteomeru.app.ui.components.WeatherAtmosphereScene.CLEAR_NIGHT.requiresHighFps)
    assertTrue(!fr.meteomeru.app.ui.components.WeatherAtmosphereScene.CLOUDY_NIGHT.requiresHighFps)

    // 3. Golden Hour time parser handles HH:mm, HHhMM, ISO timestamps, and invalid/null safely
    assertTrue(
      fr.meteomeru.app.ui.components.WeatherAtmosphereScene.isGoldenHourWindow(
        currentTimeFormatted = "2026-12-06T08:15",
        sunrise = "08:30",
        sunset = "16:55"
      )
    )
    assertTrue(
      !fr.meteomeru.app.ui.components.WeatherAtmosphereScene.isGoldenHourWindow(
        currentTimeFormatted = "14:00",
        sunrise = "08:30",
        sunset = "16:55"
      )
    )
    assertTrue(
      !fr.meteomeru.app.ui.components.WeatherAtmosphereScene.isGoldenHourWindow(
        currentTimeFormatted = null,
        sunrise = "08:30",
        sunset = "16:55"
      )
    )

    // 4. High-latitude midnight circular wrap for Golden Hour + 0.0 visibility sentinel guard
    assertTrue(
      fr.meteomeru.app.ui.components.WeatherAtmosphereScene.isGoldenHourWindow(
        currentTimeFormatted = "00:10",
        sunrise = "03:40",
        sunset = "23:45"
      )
    )
    assertEquals(
      fr.meteomeru.app.ui.components.WeatherAtmosphereScene.SUNNY_DAY,
      fr.meteomeru.app.ui.components.WeatherAtmosphereScene.resolve(
        weatherCode = 0,
        isDay = true,
        visibilityMeters = 0.0
      )
    )
    assertEquals(
      fr.meteomeru.app.ui.components.WeatherAtmosphereScene.SUNNY_DAY,
      fr.meteomeru.app.ui.components.WeatherAtmosphereScene.resolve(
        weatherCode = 0,
        isDay = true,
        visibilityMeters = -50.0
      )
    )

    // 5. Sky color interpolation helper matches gradient stops accurately for lunar phase shadow
    val grad = listOf(
      androidx.compose.ui.graphics.Color(0xFF000000),
      androidx.compose.ui.graphics.Color(0xFF808080),
      androidx.compose.ui.graphics.Color(0xFFFFFFFF)
    )
    assertEquals(grad[0], fr.meteomeru.app.ui.components.resolveSkyColorAtFraction(grad, 0f))
    assertEquals(grad[1], fr.meteomeru.app.ui.components.resolveSkyColorAtFraction(grad, 0.5f))
    assertEquals(grad[2], fr.meteomeru.app.ui.components.resolveSkyColorAtFraction(grad, 1f))
    val atMoonY = fr.meteomeru.app.ui.components.resolveSkyColorAtFraction(grad, 0.24f)
    assertTrue("Interpolated moon sky luminance must sit between stop 0 and stop 1", atMoonY.red > 0.1f && atMoonY.red < 0.45f)
  }

  @Test
  fun testNoaaSwpcParsersAndRealisticLatitudeAuroraThresholds() {
    // 1. Official NOAA array-of-arrays planetary Kp JSON
    val kpArrayJson = """
      [["time_tag","kp","a_running","station_count"],
       ["2026-12-06 18:00:00.000","3.33","18","8"],
       ["2026-12-06 21:00:00.000","4.67","39","8"]]
    """.trimIndent()
    val parsedArr = fr.meteomeru.app.data.api.NoaaSpaceWeatherService.parseNoaaKpJson(kpArrayJson)
    assertNotNull(parsedArr)
    assertEquals(4.67, parsedArr!!.first, 0.01)
    assertEquals(4.67, parsedArr.second, 0.01)
    assertEquals("2026-12-06 21:00:00.000", parsedArr.third)

    // 2. Object-format planetary Kp JSON (current 2026 NOAA SWPC format) & 1m estimated_kp fallback
    val kpObjJson = """[{"time_tag":"2026-12-07T15:00:00","Kp":1.33},{"time_tag":"2026-12-07T18:00:00","Kp":2.67}]"""
    val parsedObj = fr.meteomeru.app.data.api.NoaaSpaceWeatherService.parseNoaaKpJson(kpObjJson)
    assertNotNull(parsedObj)
    assertEquals(2.67, parsedObj!!.first, 0.01)

    val kp1mJson = """[{"time_tag":"2026-12-07T15:04:00","kp_index":0,"estimated_kp":0.33,"kp":"0Z"},{"time_tag":"2026-12-07T15:05:00","kp_index":2,"estimated_kp":2.33,"kp":"2Z"}]"""
    val parsed1m = fr.meteomeru.app.data.api.NoaaSpaceWeatherService.parseNoaaKpJson(kp1mJson)
    assertNotNull(parsed1m)
    assertEquals(2.33, parsed1m!!.first, 0.01)

    // 3. Solar wind speed parser supports legacy WindSpeed, wind_speed, and current 2026 proton_speed
    assertEquals(432, fr.meteomeru.app.data.api.NoaaSpaceWeatherService.parseNoaaSolarWindJson("""{"WindSpeed":"432"}"""))
    assertEquals(386, fr.meteomeru.app.data.api.NoaaSpaceWeatherService.parseNoaaSolarWindJson("""{"time_tag":"2026-12-06","wind_speed":385.6}"""))
    assertEquals(504, fr.meteomeru.app.data.api.NoaaSpaceWeatherService.parseNoaaSolarWindJson("""[{"proton_speed": 504, "time_tag": "2026-12-07T21:02:00Z"}]"""))

    // 4. Verified NOAA SWPC G-scale aurora thresholds by latitude
    assertEquals(7.0, fr.meteomeru.app.data.api.NoaaSpaceWeatherService.requiredKpForProbableAurora(49.2372)!!, 0.01)
    assertEquals(6.0, fr.meteomeru.app.data.api.NoaaSpaceWeatherService.requiredKpForPhotoHorizonAurora(49.2372)!!, 0.01)
    assertEquals(null, fr.meteomeru.app.data.api.NoaaSpaceWeatherService.requiredKpForProbableAurora(14.7))

    // 5. Unavailable state never pretends to be live data
    assertFalse(fr.meteomeru.app.data.model.SpaceWeatherInfo.unavailable().isLiveData)
  }

  @Test
  fun testAstronomyMeeusMoonSolarTwilightsBortleAndImoShowers() {
    // 1. Jean Meeus Ch. 47-48 accuracy on verified astronomical New Moon & Full Moon epochs
    // Exact New Moon: 2024-01-11T11:57:00Z = 1704974220000L
    val newMoon = fr.meteomeru.app.ui.components.MoonCalculator.calculateCurrentMoon(1704974220000L)
    assertTrue("New Moon illumination must be <= 1%, got ${newMoon.illuminationPercent}", newMoon.illuminationPercent <= 1)
    assertEquals("Nouvelle Lune", newMoon.phaseName)

    // Exact Full Moon: 2024-01-25T17:54:00Z = 1706205240000L
    val fullMoon = fr.meteomeru.app.ui.components.MoonCalculator.calculateCurrentMoon(1706205240000L)
    assertTrue("Full Moon illumination must be >= 99%, got ${fullMoon.illuminationPercent}", fullMoon.illuminationPercent >= 99)
    assertEquals("Pleine Lune", fullMoon.phaseName)

    // 2. Solar twilight spherical astronomy at Méru (49.24°N): no astronomical night on June 21, real night on Dec 21
    val utc = java.util.TimeZone.getTimeZone("UTC")
    val june21 = java.util.Calendar.getInstance(utc).apply { set(2026, java.util.Calendar.JUNE, 21, 12, 0, 0) }.timeInMillis
    val dec21 = java.util.Calendar.getInstance(utc).apply { set(2026, java.util.Calendar.DECEMBER, 21, 12, 0, 0) }.timeInMillis

    val summerTwilights = fr.meteomeru.app.ui.components.SolarTwilightCalculator.computeTwilights(
      latitude = 49.2372,
      longitude = 2.1356,
      timezoneId = "Europe/Paris",
      nowMillis = june21
    )
    assertFalse("At 49.24°N on June 21 Sun never drops below -18° (no astronomical night)", summerTwilights.hasAstronomicalNight)
    assertEquals(null, summerTwilights.astroDuskMins)

    val winterTwilights = fr.meteomeru.app.ui.components.SolarTwilightCalculator.computeTwilights(
      latitude = 49.2372,
      longitude = 2.1356,
      timezoneId = "Europe/Paris",
      nowMillis = dec21
    )
    assertTrue("At 49.24°N on Dec 21 astronomical night must exist", winterTwilights.hasAstronomicalNight)
    assertNotNull(winterTwilights.astroDuskMins)
    assertNotNull(winterTwilights.astroDawnMins)

    // 3. Bortle profiles: Méru = 5, Tokyo = 9, unmapped distant location = 0 (honest unmapped state)
    assertEquals(5, fr.meteomeru.app.ui.components.resolveBortleProfile(fr.meteomeru.app.data.model.CityLocation.MERU).bortleClass)
    val tokyo = fr.meteomeru.app.data.model.CityLocation(
      id = "tokyo",
      name = "Tokyo",
      department = "Japon",
      latitude = 35.6762,
      longitude = 139.6503
    )
    assertEquals(9, fr.meteomeru.app.ui.components.resolveBortleProfile(tokyo).bortleClass)
    val unmapped = fr.meteomeru.app.data.model.CityLocation(
      id = "unknown_x",
      name = "Petite-Bourgade-Inconnue",
      department = "Ailleurs",
      latitude = -21.1,
      longitude = 55.5
    )
    assertEquals(0, fr.meteomeru.app.ui.components.resolveBortleProfile(unmapped).bortleClass)

    // 4. Verified IMO meteor shower calendar
    assertTrue(
      fr.meteomeru.app.ui.components.computeActiveMeteorShower("Europe/Paris", monthOverride = 12, dayOverride = 13)
        .contains("Géminides")
    )
    assertTrue(
      fr.meteomeru.app.ui.components.computeActiveMeteorShower("Europe/Paris", monthOverride = 2, dayOverride = 15)
        .contains("Aucun essaim majeur actif")
    )
  }

  @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

  @Test
  fun testHighLatitudeMidnightSunsetIsDayAndForeignBorderExclusion() {
    // 1. Sub-arctic summer sunset wrapping past midnight (sunrise 03:40, sunset 00:15): 14:00 is daytime, 01:30 is night
    assertTrue(
      WeatherRepository.resolveAstronomicalIsDay(
        sunriseIso = "2026-06-21T03:40",
        sunsetIso = "2026-06-21T00:15",
        liveLocalHhMm = "14:00",
        apiIsDay = 0
      )
    )
    assertTrue(
      WeatherRepository.resolveAstronomicalIsDay(
        sunriseIso = "2026-06-21T03:40",
        sunsetIso = "2026-06-21T00:15",
        liveLocalHhMm = "23:55",
        apiIsDay = 0
      )
    )
    assertFalse(
      WeatherRepository.resolveAstronomicalIsDay(
        sunriseIso = "2026-06-21T03:40",
        sunsetIso = "2026-06-21T00:15",
        liveLocalHhMm = "01:30",
        apiIsDay = 1
      )
    )

    // 2. Bordering foreign cities inside the France lat/lon bounding box must NOT be misclassified as Metropolitan France
    val milan = fr.meteomeru.app.data.model.CityLocation(
      id = "geo_3173435",
      name = "Milan",
      postalCode = "20121",
      department = "Lombardie • Italie",
      region = "Lombardie",
      latitude = 45.4642,
      longitude = 9.1900
    )
    assertFalse("Milan must not be classified as Metropolitan France", WeatherRepository.isMetropolitanFrance(milan))

    val brightonGps = fr.meteomeru.app.data.model.CityLocation(
      id = "city_gps",
      name = "Brighton",
      postalCode = "GPS",
      department = "Position GPS",
      region = "En direct",
      latitude = 50.8225,
      longitude = -0.1372,
      isGps = true
    )
    assertFalse("SE England GPS must not be classified as Metropolitan France", WeatherRepository.isMetropolitanFrance(brightonGps))
  }

  @Test
  fun testNightSkyAstronomyEngineReal2026PlanetsMilkyWayAndCloudLayers() {
    val utc = java.util.TimeZone.getTimeZone("UTC")
    val dec7NoonUtc = java.util.Calendar.getInstance(utc).apply {
      set(2026, java.util.Calendar.DECEMBER, 7, 12, 0, 0)
      set(java.util.Calendar.MILLISECOND, 0)
    }.timeInMillis
    val aug12NoonUtc = java.util.Calendar.getInstance(utc).apply {
      set(2026, java.util.Calendar.AUGUST, 12, 12, 0, 0)
      set(java.util.Calendar.MILLISECOND, 0)
    }.timeInMillis

    fun buildNightHourly(
      datePrefix: String,
      lowPct: Int,
      midPct: Int,
      highPct: Int,
      totalPct: Int,
      tempC: Double = 6.0,
      dewPointC: Double = 1.0,
      humidity: Int = 70,
      visMeters: Double = 24000.0,
      weatherCode: Int = if (totalPct <= 15) 0 else 3
    ): List<fr.meteomeru.app.data.model.HourlyForecast> {
      val nightHours = listOf(18, 19, 20, 21, 22, 23, 0, 1, 2, 3, 4, 5, 6)
      return nightHours.map { h ->
        fr.meteomeru.app.data.model.HourlyForecast(
          timeFormatted = "${datePrefix}T${String.format("%02d", h)}:00",
          hourLabel = "${String.format("%02d", h)}h",
          temperature = tempC,
          precipitationProbability = 0,
          precipitationAmount = 0.0,
          weatherCode = weatherCode,
          windSpeed = 8.0,
          windGusts = 14.0,
          humidity = humidity,
          isDay = false,
          surfacePressure = 1020.0,
          cloudCoverPercent = totalPct,
          cloudCoverLowPercent = lowPct,
          cloudCoverMidPercent = midPct,
          cloudCoverHighPercent = highPct,
          dewPoint = dewPointC,
          visibilityMeters = visMeters
        )
      }
    }

    val meru = fr.meteomeru.app.data.model.CityLocation.MERU
    val ruralAmblainville = fr.meteomeru.app.data.model.CityLocation(
      id = "fr_amblainville",
      name = "Amblainville",
      postalCode = "60110",
      department = "Oise (60)",
      region = "Hauts-de-France",
      latitude = 49.2031,
      longitude = 2.1219
    )
    val paris = fr.meteomeru.app.data.model.CityLocation(
      id = "paris_75",
      name = "Paris",
      postalCode = "75000",
      department = "Paris (75)",
      region = "Île-de-France",
      latitude = 48.8566,
      longitude = 2.3522
    )
    val calmSpaceWeather = fr.meteomeru.app.data.model.SpaceWeatherInfo(
      kpIndex = 2.0,
      kpMax24h = 2.3,
      solarWindSpeedKms = 390,
      geomagStatus = "Calme",
      isLiveData = true
    )
    // Intentionally humid foggy daytime current to prove nighttime metrics come from hourly night slots
    val foggyDayCurrent = createTestSampleReport(WeatherSource.AROME_HD).current.copy(
      temperature = 10.0,
      dewPoint = 9.8,
      humidity = 98,
      visibilityMeters = 900.0,
      weatherCode = 45,
      isDay = true
    )

    // 1. Real 2026-12-07 night at Méru (clear sky, Bortle 5): 4 naked-eye planets, winter Milky Way (no Core), Géminides
    val decClearReport = fr.meteomeru.app.ui.components.NightSkyAstronomyEngine.analyzeTonight(
      current = foggyDayCurrent,
      hourly = buildNightHourly("2026-12-07", lowPct = 0, midPct = 0, highPct = 5, totalPct = 5),
      city = meru,
      spaceWeather = calmSpaceWeather,
      timezoneId = "Europe/Paris",
      activeSource = WeatherSource.AROME_HD,
      nowMillis = dec7NoonUtc
    )
    val decPlanetMap = decClearReport.visiblePlanets.associateBy { it.name }
    assertTrue("Venus must be visible pre-dawn on 2026-12-07", decPlanetMap.containsKey("Vénus"))
    assertEquals("Avant l'aube", decPlanetMap["Vénus"]?.periodLabel)
    assertTrue("Mars must be visible on 2026-12-07", decPlanetMap.containsKey("Mars"))
    assertTrue("Jupiter must be visible on 2026-12-07", decPlanetMap.containsKey("Jupiter"))
    assertTrue("Saturn must be visible in evening on 2026-12-07", decPlanetMap.containsKey("Saturne"))
    assertFalse("Galactic Core must NOT be in season in December", decClearReport.milkyWay.isCoreSeasonTonight)
    assertEquals(fr.meteomeru.app.ui.components.ObservationStatus.IDEAL, decClearReport.starsVerdict.status)
    assertFalse("Nighttime clear slots must override foggy daytime current dew risk", decClearReport.isDewRisk)
    assertTrue("Nighttime visibility must use hourly ~24 km instead of daytime 0.9 km", (decClearReport.nightVisibilityKm ?: 0.0) > 20.0)
    assertTrue("Meteor shower on Dec 7 must report Géminides", decClearReport.meteorShowerSummary.contains("Géminides"))
    assertNotNull("Cloud layer breakdown must be populated", decClearReport.clouds.layersDetail)
    assertTrue("Sources list must expose >= 5 clear scientific sources", decClearReport.sourcesLines.size >= 5)

    // 2. Real 2026-08-12 New Moon + Perséides peak at rural Amblainville (Bortle 4): Galactic Core visible South!
    val augRuralReport = fr.meteomeru.app.ui.components.NightSkyAstronomyEngine.analyzeTonight(
      current = foggyDayCurrent,
      hourly = buildNightHourly("2026-08-12", lowPct = 0, midPct = 0, highPct = 0, totalPct = 0, tempC = 17.0, dewPointC = 11.0),
      city = ruralAmblainville,
      spaceWeather = calmSpaceWeather,
      timezoneId = "Europe/Paris",
      activeSource = WeatherSource.AROME_HD,
      nowMillis = aug12NoonUtc,
      atlasSample = fr.meteomeru.app.data.api.LightPollutionAtlasService.SkyBrightnessSample(lightPollutionIndex = 0.7, atlasYear = 2025)
    )
    assertTrue("2026-08-12 is New Moon (illumination <= 2%)", augRuralReport.moonInfo.illuminationPercent <= 2)
    assertTrue("Galactic Core must be in season on Aug 12", augRuralReport.milkyWay.isCoreSeasonTonight)
    assertEquals(fr.meteomeru.app.ui.components.ObservationStatus.IDEAL, augRuralReport.milkyWay.status)
    assertEquals("Sud", augRuralReport.milkyWay.coreDirection)
    assertTrue("Perséides must be active on Aug 12", augRuralReport.meteorShowerSummary.contains("Perséides"))
    assertFalse("Jupiter near solar conjunction on Aug 12 2026 must be excluded", augRuralReport.visiblePlanets.any { it.name == "Jupiter" })
    assertTrue("Saturn must be visible all night on Aug 12 2026", augRuralReport.visiblePlanets.any { it.name == "Saturne" })

    // 3. Paris (Bortle 9) on the exact same crystal-clear New Moon summer night: Milky Way MUST remain UNAVAILABLE
    val augParisReport = fr.meteomeru.app.ui.components.NightSkyAstronomyEngine.analyzeTonight(
      current = foggyDayCurrent,
      hourly = buildNightHourly("2026-08-12", lowPct = 0, midPct = 0, highPct = 0, totalPct = 0, tempC = 19.0, dewPointC = 12.0),
      city = paris,
      spaceWeather = calmSpaceWeather,
      timezoneId = "Europe/Paris",
      activeSource = WeatherSource.AROME_HD,
      nowMillis = aug12NoonUtc,
      isExpert = true
    )
    assertEquals(fr.meteomeru.app.ui.components.ObservationStatus.UNAVAILABLE, augParisReport.milkyWay.status)
    assertTrue(augParisReport.milkyWay.headline.contains("Bortle 9"))

    // 4. Low stratus (90% low) blocks stars & Milky Way; thin high cirrus (80% high, 0% low/mid) has much lower effective opacity
    val overcastReport = fr.meteomeru.app.ui.components.NightSkyAstronomyEngine.analyzeTonight(
      current = foggyDayCurrent,
      hourly = buildNightHourly("2026-12-07", lowPct = 90, midPct = 40, highPct = 20, totalPct = 92),
      city = ruralAmblainville,
      spaceWeather = calmSpaceWeather,
      timezoneId = "Europe/Paris",
      activeSource = WeatherSource.AROME_HD,
      nowMillis = dec7NoonUtc
    )
    val cirrusOnlyReport = fr.meteomeru.app.ui.components.NightSkyAstronomyEngine.analyzeTonight(
      current = foggyDayCurrent,
      hourly = buildNightHourly("2026-12-07", lowPct = 0, midPct = 0, highPct = 80, totalPct = 40, weatherCode = 2),
      city = ruralAmblainville,
      spaceWeather = calmSpaceWeather,
      timezoneId = "Europe/Paris",
      activeSource = WeatherSource.AROME_HD,
      nowMillis = dec7NoonUtc
    )
    assertEquals(fr.meteomeru.app.ui.components.ObservationStatus.UNAVAILABLE, overcastReport.starsVerdict.status)
    assertEquals(fr.meteomeru.app.ui.components.ObservationStatus.UNAVAILABLE, overcastReport.milkyWay.status)
    assertTrue("Overcast night score must be low (< 3.5), got ${overcastReport.score}", overcastReport.score < 3.5)
    assertTrue(
      "Thin high cirrus (${cirrusOnlyReport.clouds.effectiveOpacityPct}%) must have far lower effective opacity than dense low stratus (${overcastReport.clouds.effectiveOpacityPct}%)",
      cirrusOnlyReport.clouds.effectiveOpacityPct + 40 < overcastReport.clouds.effectiveOpacityPct
    )
  }

  @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)

  @Test
  fun auditV2_skyBrightnessSampleAndFormatters_handleEdgeValuesSafely() {
    // 1. LightPollutionAtlasService.SkyBrightnessSample sqm & zone derivation
    val pristine = fr.meteomeru.app.data.api.LightPollutionAtlasService.SkyBrightnessSample(
      lightPollutionIndex = 0.0,
      atlasYear = 2024
    )
    assertTrue("Pristine sky SQM should be near 22.0", pristine.sqm in 21.9..22.1)
    assertTrue("Pristine zone should be non-blank", pristine.zone.isNotBlank())

    // 2. Non-finite & negative-zero formatting guards
    assertEquals("--", fr.meteomeru.app.ui.util.WeatherFormatters.formatTemperature(Double.NaN))
    assertEquals("--", fr.meteomeru.app.ui.util.WeatherFormatters.formatTemperature(Double.POSITIVE_INFINITY))
    assertEquals("--", fr.meteomeru.app.ui.util.WeatherFormatters.formatTemperatureDelta(Double.NaN))
    assertEquals("--", fr.meteomeru.app.ui.util.WeatherFormatters.formatWindSpeed(Double.NaN))
    assertEquals("--", fr.meteomeru.app.ui.util.WeatherFormatters.formatPressure(Double.NaN))
    assertEquals("0°", fr.meteomeru.app.ui.util.WeatherFormatters.formatTemperature(-0.02))
    assertEquals("0°C", fr.meteomeru.app.ui.util.WeatherFormatters.formatTemperature(-0.02, showUnitSymbol = true))
  }

  @Test
  fun astroSpotMap_bortleZoneAndRowBandDecoding_matchPointDecoder() {
    val lp = fr.meteomeru.app.data.api.LightPollutionAtlasService
    // 1. Canonical Bortle mapping & sample helper
    assertEquals(1, lp.bortleClassFromZone("0"))
    assertEquals(4, lp.bortleClassFromZone("3b"))
    assertEquals(5, lp.bortleClassFromZone("4a"))
    assertEquals(8, lp.bortleClassFromZone("7a"))
    assertEquals(9, lp.bortleClassFromZone("7b"))
    assertEquals("Nord-Est", lp.compassLabelFromBearing(42.0))
    assertEquals("Sud-Ouest", lp.compassLabelFromBearing(225.0))
    assertTrue(lp.estimateDriveMinutes(22.0) >= 3)

    // 2. Synthetic 600x600+1 atlas tile verifying decodeRowBand matches decodeLightPollutionIndex bit-for-bit
    val tileBytes = ByteArray(600 * 600 + 1)
    tileBytes[0] = 0
    tileBytes[1] = 20
    for (y in 1 until 20) {
      tileBytes[600 * y + 1] = ((y % 5) - 2).toByte()
    }
    for (y in 5..15) {
      val rowBase = 600 * (y - 1) + 1
      for (x in 1..20) {
        tileBytes[rowBase + x] = (((x + y) % 7) - 3).toByte()
      }
    }
    val band = lp.decodeRowBand(tileBytes, minIy = 5, maxIy = 12, minIx = 4, maxIx = 14)
    assertNotNull(band)
    val bandArr = band!!
    val bandWidth = 14 - 4 + 1
    for (iy in 5..12) {
      for (ix in 4..14) {
        val fromPoint = lp.decodeLightPollutionIndex(tileBytes, ix, iy)!!
        val fromBand = lp.compressedToLpi(bandArr[(iy - 5) * bandWidth + (ix - 4)])
        assertEquals("Mismatch at ($ix,$iy)", fromPoint, fromBand, 1e-9)
      }
    }

    // 3. sampleGridPoint on any global coordinates (e.g., Tokyo / Santiago / Méru)
    val n = 9
    val lpiGrid = FloatArray(n * n) { idx -> (idx % 5).toFloat() * 0.4f }
    val sqmGrid = FloatArray(n * n) { idx -> lp.sqmFromLpi(lpiGrid[idx].toDouble()).toFloat() }
    val sampleMap = fr.meteomeru.app.data.api.LightPollutionAtlasService.LocalLightPollutionMap(
      centerLat = 35.6762,
      centerLon = 139.6503,
      radiusKm = 30.0,
      atlasYear = 2025,
      gridSize = n,
      lpiGrid = lpiGrid,
      sqmGrid = sqmGrid,
      centerSample = fr.meteomeru.app.data.api.LightPollutionAtlasService.SkyBrightnessSample(lightPollutionIndex = 4.0, atlasYear = 2025),
      bestSpot = null
    )
    val northSpot = lp.sampleGridPoint(sampleMap, normX = 0.5f, normY = 0.0f)
    assertNotNull(northSpot)
    assertEquals("Nord", northSpot!!.compassDirection)
    assertTrue(northSpot.distanceKm in 25.0..35.0)
  }

  @Test
  fun astroAuroraNotifications_triggerAccuratelyForAnyCityLatitude() {
    val base = createTestSampleReport()
    val clearHours = base.hourly.map { it.copy(weatherCode = 0, cloudCoverPercent = 5, precipitationProbability = 0, isDay = false) }
    val cloudyHours = base.hourly.map { it.copy(weatherCode = 3, cloudCoverPercent = 85, precipitationProbability = 20, isDay = false) }
    val clearReport = base.copy(cityName = "Tromsø", hourly = clearHours)
    val cloudyReport = base.copy(cityName = "Tromsø", hourly = cloudyHours)
    val newMoonUtcMs = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply {
      set(2026, java.util.Calendar.DECEMBER, 9, 20, 0, 0)
    }.timeInMillis

    val strongKp = fr.meteomeru.app.data.model.SpaceWeatherInfo(
      kpIndex = 7.2,
      kpMax24h = 7.5,
      solarWindSpeedKms = 620,
      geomagStatus = "Tempête G3",
      auroraBortle4Alert = true,
      sourceLabel = "NOAA SWPC",
      isLiveData = true
    )
    val moderateKp = strongKp.copy(kpIndex = 3.5, kpMax24h = 3.8, geomagStatus = "Actif", auroraBortle4Alert = false)

    // 1. Early evening clear dark sky -> fires ASTRO_NIGHT + AURORA_ALERT at Tromso (69.65°N)
    val nightTriggers = fr.meteomeru.app.worker.WeatherAlertWorker.evaluateNotificationTriggers(
      report = clearReport,
      localHourOfDay = 19,
      enableVigilance = false,
      enableRain = false,
      enableInversion = false,
      enableAstroAurora = true,
      cityLatitude = 69.6492,
      spaceWeather = moderateKp,
      nowMillis = newMoonUtcMs
    )
    assertTrue("Expected ASTRO_NIGHT", nightTriggers.any { it.type == fr.meteomeru.app.worker.AlertTriggerType.ASTRO_NIGHT })
    assertTrue("Expected AURORA_ALERT in Tromso at Kp 3.5", nightTriggers.any { it.type == fr.meteomeru.app.worker.AlertTriggerType.AURORA_ALERT })

    // 2. Afternoon (14h) -> must NOT fire astro or aurora alerts
    val afternoonTriggers = fr.meteomeru.app.worker.WeatherAlertWorker.evaluateNotificationTriggers(
      report = clearReport,
      localHourOfDay = 14,
      enableVigilance = false,
      enableRain = false,
      enableInversion = false,
      enableAstroAurora = true,
      cityLatitude = 69.6492,
      spaceWeather = strongKp,
      nowMillis = newMoonUtcMs
    )
    assertTrue("Must not fire Astro/Aurora during afternoon", afternoonTriggers.isEmpty())

    // 3. Overcast sky (85% clouds) -> must NOT fire astro or aurora even at Kp 7.2
    val cloudyTriggers = fr.meteomeru.app.worker.WeatherAlertWorker.evaluateNotificationTriggers(
      report = cloudyReport,
      localHourOfDay = 21,
      enableVigilance = false,
      enableRain = false,
      enableInversion = false,
      enableAstroAurora = true,
      cityLatitude = 49.2358,
      spaceWeather = strongKp,
      nowMillis = newMoonUtcMs
    )
    assertTrue("Must not fire Astro/Aurora under overcast sky", cloudyTriggers.isEmpty())

    // 4. Mid-latitude city (Méru 49.24°N) fires Aurora at Kp 7.2, while Equatorial city (Singapore 1.35°N) does NOT
    val meruAurora = fr.meteomeru.app.worker.WeatherAlertWorker.evaluateNotificationTriggers(
      report = clearReport.copy(cityName = "Méru"),
      localHourOfDay = 22,
      enableVigilance = false,
      enableRain = false,
      enableInversion = false,
      enableAstroAurora = true,
      cityLatitude = 49.2358,
      spaceWeather = strongKp,
      nowMillis = newMoonUtcMs
    )
    assertTrue("Expected Aurora alert in Méru at Kp 7.2", meruAurora.any { it.type == fr.meteomeru.app.worker.AlertTriggerType.AURORA_ALERT })

    val singaporeAurora = fr.meteomeru.app.worker.WeatherAlertWorker.evaluateNotificationTriggers(
      report = clearReport.copy(cityName = "Singapour"),
      localHourOfDay = 22,
      enableVigilance = false,
      enableRain = false,
      enableInversion = false,
      enableAstroAurora = true,
      cityLatitude = 1.3521,
      spaceWeather = strongKp,
      nowMillis = newMoonUtcMs
    )
    assertFalse("Must not fire Aurora near equator", singaporeAurora.any { it.type == fr.meteomeru.app.worker.AlertTriggerType.AURORA_ALERT })
  }

  @Test
  fun auditV3_polarTonightSpanAndMidnightCrossing_staysMonotonic() {
    // Late May in Tromsø = Midnight Sun -> zero-duration night (nightStartMs == nightEndMs)
    val mayUtcMs = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply {
      set(2026, java.util.Calendar.MAY, 25, 22, 30, 0)
    }.timeInMillis
    val (mayStartMs, mayEndMs) = fr.meteomeru.app.ui.components.NightSkyAstronomyEngine.resolveTonightSpanUtcMs(
      latitude = 69.6492,
      longitude = 18.9553,
      timezoneId = "Europe/Oslo",
      nowMillis = mayUtcMs
    )
    assertEquals("Midnight sun in Tromsø late May should collapse to zero night span", mayStartMs, mayEndMs)

    // Mid-April in Tromsø = real sunset/sunrise crossing midnight -> monotonic multi-hour span
    val aprilUtcMs = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply {
      set(2026, java.util.Calendar.APRIL, 15, 22, 30, 0)
    }.timeInMillis
    val (aprilStartMs, aprilEndMs) = fr.meteomeru.app.ui.components.NightSkyAstronomyEngine.resolveTonightSpanUtcMs(
      latitude = 69.6492,
      longitude = 18.9553,
      timezoneId = "Europe/Oslo",
      nowMillis = aprilUtcMs
    )
    assertTrue("High-latitude tonight span must never invert or collapse", aprilEndMs >= aprilStartMs + 60L * 60_000L)
  }

  @Test
  fun auditV3_viirsHeatmapAndSampleBounds_areSafe() {
    val lp = fr.meteomeru.app.data.api.LightPollutionAtlasService
    val fallbackArgb = lp.lpiToHeatmapArgb(Float.NaN)
    assertEquals(0xFF, (fallbackArgb ushr 24) and 0xFF)

    val emptyBytes = ByteArray(600 * 600 + 1)
    assertNull(lp.decodeLightPollutionIndex(emptyBytes, ix = 0, iy = 1))
    assertNull(lp.decodeLightPollutionIndex(emptyBytes, ix = 601, iy = 1))

    val n = 9
    val lpiGrid = FloatArray(n * n) { 0.5f }
    val sqmGrid = FloatArray(n * n) { 21.3f }
    val sampleMap = fr.meteomeru.app.data.api.LightPollutionAtlasService.LocalLightPollutionMap(
      centerLat = 49.2358,
      centerLon = 2.1350,
      radiusKm = 30.0,
      atlasYear = 2025,
      gridSize = n,
      lpiGrid = lpiGrid,
      sqmGrid = sqmGrid,
      centerSample = fr.meteomeru.app.data.api.LightPollutionAtlasService.SkyBrightnessSample(lightPollutionIndex = 0.5, atlasYear = 2025),
      bestSpot = null
    )
    assertEquals(n * n, sampleMap.lpiGrid.size)
    assertEquals(0xFF.shl(24), lp.lpiToHeatmapArgb(0.5f) and 0xFF.shl(24))
    assertNull(lp.sampleGridPoint(sampleMap, normX = Float.NaN, normY = 0.5f))
  }

  @Test
  fun scientificFix_lot3_geomagneticLongitudePolarSunAndShowers() {
    val ottawaKp = fr.meteomeru.app.data.api.NoaaSpaceWeatherService.requiredKpForProbableAurora(45.42, -75.70)
    val tokyoKp = fr.meteomeru.app.data.api.NoaaSpaceWeatherService.requiredKpForProbableAurora(35.68, 139.77)
    assertNotNull("Ottawa has high geomagnetic latitude ~55.6° and must have lower Kp threshold", ottawaKp)
    assertNull("Tokyo has low geomagnetic latitude ~26.8° and cannot see routine aurora", tokyoKp)
    assertTrue(ottawaKp!! <= 6.0)

    val svalbardJuneUtc = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply {
      set(2026, java.util.Calendar.JUNE, 21, 12, 0, 0)
      set(java.util.Calendar.MILLISECOND, 0)
    }.timeInMillis
    val (polarStart, polarEnd) = fr.meteomeru.app.ui.components.NightSkyAstronomyEngine.resolveTonightSpanUtcMs(
      latitude = 78.22,
      longitude = 15.65,
      timezoneId = "Arctic/Longyearbyen",
      nowMillis = svalbardJuneUtc
    )
    assertEquals("Midnight Sun in Svalbard must yield zero-duration night span", polarStart, polarEnd)

    val july30North = fr.meteomeru.app.ui.components.computeActiveMeteorShower(monthOverride = 7, dayOverride = 30, latitude = 49.2)
    assertTrue("July 30 should surface Delta Aquarides Sud alongside Perseids", july30North.contains("Delta Aquarides"))
    val dec22Sydney = fr.meteomeru.app.ui.components.computeActiveMeteorShower(monthOverride = 12, dayOverride = 22, latitude = -33.87)
    assertFalse("Northern circumpolar Ursides (+76°) must be filtered out in Sydney", dec22Sydney.contains("Ursides"))
  }

  @Test
  fun scientificFix_lot4_sunCycleDawnWindowAndActivityLookahead() {
    val midnightSun = fr.meteomeru.app.ui.components.calculateSunTime(
      sunriseRaw = "—",
      sunsetRaw = "—",
      isMidnightSun = true
    )
    assertEquals("Jour polaire", midnightSun.statusBadge)

    val deepNight = fr.meteomeru.app.ui.components.calculateSunTime(
      sunriseRaw = "07h30",
      sunsetRaw = "18h30",
      currentLocalTimeRaw = "01:00"
    )
    assertEquals("01:00 AM must show Nuit badge rather than Aube", "Nuit", deepNight.statusBadge)

    val dawnWindow = fr.meteomeru.app.ui.components.calculateSunTime(
      sunriseRaw = "07h30",
      sunsetRaw = "18h30",
      currentLocalTimeRaw = "06:45"
    )
    assertEquals("Aube", dawnWindow.statusBadge)
  }

  @Test
  fun auditV4_midnightSunAnalyzeTonight_doesNotThrowNaN() {
    val svalbard = fr.meteomeru.app.data.model.CityLocation(
      id = "test_svalbard",
      name = "Longyearbyen",
      latitude = 78.2232,
      longitude = 15.6267,
      department = "Svalbard",
      region = "Norvège",
      postalCode = "9170",
      countryCode = "NO"
    )
    val base = createTestSampleReport(WeatherSource.BEST_MATCH)
    val juneUtcMs = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply {
      set(2026, java.util.Calendar.JUNE, 21, 22, 0, 0)
    }.timeInMillis
    val skyReport = fr.meteomeru.app.ui.components.NightSkyAstronomyEngine.analyzeTonight(
      current = base.current.copy(isDay = true),
      hourly = base.hourly,
      city = svalbard,
      spaceWeather = base.spaceWeather,
      timezoneId = "Arctic/Longyearbyen",
      activeSource = WeatherSource.BEST_MATCH,
      nowMillis = juneUtcMs
    )
    assertTrue("Score must be finite during Midnight Sun", skyReport.score.isFinite())
    assertEquals(0, skyReport.timeline.darkMoonlessMinutes)
    assertTrue(skyReport.verdictTitle.contains("Soleil de minuit"))
  }

  @Test
  fun atmosphereRedesign_agslShaderAndSceneParamsAreValid() {
    val src = fr.meteomeru.app.ui.components.AtmosphereAgslShader.ATMOSPHERE_AGSL_SOURCE
    assertTrue(src.contains("half4 main(float2 fragCoord)"))
    assertTrue(src.contains("uniform float2 uResolution"))
    assertTrue(src.contains("uniform float uCloudCover"))
    assertTrue(src.contains("uniform float uFlashIntensity"))
    assertTrue(src.contains("uniform float uMilkyWay"))

    for (scene in fr.meteomeru.app.ui.components.WeatherAtmosphereScene.entries) {
      for (isLight in listOf(false, true)) {
        val params = fr.meteomeru.app.ui.components.AtmosphereAgslShader.computeSceneShaderParams(
          scene = scene,
          isDay = scene != fr.meteomeru.app.ui.components.WeatherAtmosphereScene.CLEAR_NIGHT &&
            scene != fr.meteomeru.app.ui.components.WeatherAtmosphereScene.CLOUDY_NIGHT,
          isLightTheme = isLight
        )
        assertTrue(params.cloudCover in 0f..1f)
        assertTrue(params.cloudDarkness in 0f..1f)
        assertTrue(params.fogDensity in 0f..1f)
        assertTrue(params.sunIntensity in 0f..1f)
        assertTrue(params.milkyWay in 0f..1f)
        assertTrue(params.cloudCover.isFinite())
      }
    }
  }

  @Test
  fun atmosphereRedesign_stormSchedulerFractalLightningAndStickSlip() {
    var strikeCount = 0
    val seenVariants = mutableSetOf<Int>()
    var t = 0f
    while (t <= 60f) {
      val state = fr.meteomeru.app.ui.components.evaluateStormFlash(t)
      assertTrue(state.intensity.isFinite() && state.intensity in 0f..1f)
      assertTrue(state.sheetGlow.isFinite() && state.sheetGlow in 0f..1f)
      assertTrue(state.originXFrac in 0f..1f)
      if (state.showBolt) {
        strikeCount++
        seenVariants.add(state.boltVariant)
      }
      t += 0.08f
    }
    assertTrue("Expected storm bolts within 60s", strikeCount > 0)
    assertTrue("Expected multiple distinct fractal bolt variants", seenVariants.size >= 3)

    val pool = fr.meteomeru.app.ui.components.FractalLightningPool(variantCount = 8)
    assertTrue(pool.mainDx.all { it.isFinite() })
    assertTrue(pool.mainY.all { it.isFinite() && it in 0f..1f })
    assertTrue(pool.branchDx.all { it.isFinite() })
    assertTrue(pool.branchY.all { it.isFinite() })

    val p0 = fr.meteomeru.app.ui.components.computeStickSlipPosition(0.2f, 0f, 0.05f, 0.5f)
    val p1 = fr.meteomeru.app.ui.components.computeStickSlipPosition(0.2f, 1.5f, 0.05f, 0.5f)
    val p2 = fr.meteomeru.app.ui.components.computeStickSlipPosition(0.2f, 3.0f, 0.05f, 0.5f)
    assertTrue(p0.isFinite() && p0 in 0f..1f)
    assertTrue(p1.isFinite() && p1 in 0f..1f)
    assertTrue(p2.isFinite() && p2 in 0f..1f)
    assertTrue(p1 > p0 && p2 > p1)
  }
}
