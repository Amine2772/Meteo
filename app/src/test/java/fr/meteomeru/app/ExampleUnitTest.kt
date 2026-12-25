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

class ExampleUnitTest {
  private fun createTestSampleReport(
    source: WeatherSource = WeatherSource.AROME_HD
  ): fr.meteomeru.app.data.model.MeruWeatherReport {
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
    val hourly = (0 until 25).map { idx ->
      val h = (14 + idx) % 24
      fr.meteomeru.app.data.model.HourlyForecast(
        timeFormatted = "2026-10-10T${String.format("%02d", h)}:00",
        hourLabel = "${String.format("%02d", h)}h",
        temperature = 14.0 + (idx % 5),
        precipitationProbability = if (idx == 4) 30 else 10,
        precipitationAmount = 0.0,
        weatherCode = 2,
        windSpeed = 14.0,
        windGusts = 22.0,
        humidity = 68,
        isDay = h in 7..19,
        surfacePressure = 1016.0
      )
    }
    val dayNames = listOf("Aujourd'hui", "Demain", "Mercredi", "Jeudi", "Vendredi", "Samedi", "Dimanche")
    val daily = dayNames.mapIndexed { idx, name ->
      fr.meteomeru.app.data.model.DailyForecast(
        dateLabel = "${10 + idx} oct.",
        dayOfWeek = name,
        tempMax = 18.0 - idx * 0.4,
        tempMin = 9.5 + idx * 0.2,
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
    return fr.meteomeru.app.data.model.MeruWeatherReport(
      cityName = "Méru",
      postalCode = "60110",
      department = "Oise (60)",
      region = "Hauts-de-France",
      latitude = 49.2372,
      longitude = 2.1350,
      elevationMeters = 90,
      activeSource = source,
      lastUpdated = "14:00",
      current = current,
      hourly = hourly,
      daily = daily,
      airQuality = AirQuality.fromEaqi(18, pm25 = 6.0, pm10 = 12.0, no2 = 14.0, o3 = 42.0, uv = 3.5),
      alerts = emptyList(),
      generalVigilance = fr.meteomeru.app.data.model.VigilanceLevel.VERT,
      timezoneId = "Europe/Paris"
    )
  }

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
  fun testAirQualityCategories() {
    val goodAqi = AirQuality.fromEaqi(15)
    assertEquals("Bonne", goodAqi.levelName)

    val mediumAqi = AirQuality.fromEaqi(35)
    assertEquals("Moyenne", mediumAqi.levelName)

    val badAqi = AirQuality.fromEaqi(70)
    assertEquals("Mauvaise", badAqi.levelName)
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
    assertEquals("4.5.2", version)
    assertEquals(50, buildCode)
    assertEquals(BuildConfig.VERSION_NAME, version)
    assertEquals(BuildConfig.VERSION_CODE, buildCode)
    val releases = fr.meteomeru.app.data.model.AppVersionInfo.releaseHistory
    assertNotNull(releases)
    assertEquals(50, releases.size)
    assertEquals("4.5.2", releases.first().version)
    assertEquals(50, releases.first().buildNumber)
    // Verify builds are strictly sequential from 50 down to 1
    releases.forEachIndexed { index, release ->
      assertEquals(50 - index, release.buildNumber)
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
  fun testUvIndexCategories() {
    val low = fr.meteomeru.app.ui.components.UvIndexHelper.getCategory(1.5)
    assertEquals("Faible", low.levelName)

    val moderate = fr.meteomeru.app.ui.components.UvIndexHelper.getCategory(4.2)
    assertEquals("Modéré", moderate.levelName)

    val high = fr.meteomeru.app.ui.components.UvIndexHelper.getCategory(6.8)
    assertEquals("Élevé", high.levelName)

    val veryHigh = fr.meteomeru.app.ui.components.UvIndexHelper.getCategory(9.0)
    assertEquals("Très élevé", veryHigh.levelName)

    val extreme = fr.meteomeru.app.ui.components.UvIndexHelper.getCategory(12.0)
    assertEquals("Extrême", extreme.levelName)
  }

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
  fun testDewPointAndVisibilityFields() {
    val sample = createTestSampleReport(WeatherSource.AROME_HD)
    val current = sample.current
    assertTrue(current.dewPoint > 0.0)
    assertTrue(current.visibilityMeters > 0.0)
  }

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
  fun testRepositoryUncachedReturnsNullWithoutSyntheticFallback() {
    val repo = WeatherRepository()
    val uncached = kotlinx.coroutines.runBlocking {
      repo.getCachedReportForLocation(fr.meteomeru.app.data.model.CityLocation.MERU, WeatherSource.AROME_HD)
    }
    assertEquals(null, uncached)
  }

  @Test
  fun testMagnusDewPointPhysicalAccuracy() {
    // At 100% RH, dew point must equal air temperature
    assertEquals(18.0, WeatherRepository.computeMagnusDewPoint(18.0, 100), 0.1)
    // At 20°C and 50% RH, Magnus-Tetens dew point is ~9.3°C
    val dp50 = WeatherRepository.computeMagnusDewPoint(20.0, 50)
    assertTrue(dp50 in 9.1..9.5)
  }

  @Test
  fun testPollenHealthAnalyzerWithCamsAndReactions() {
    val fallback = createTestSampleReport(WeatherSource.AROME_HD)
    val aqiWithPollen = AirQuality.fromEaqi(
      eaqi = 35,
      pm25 = 12.0,
      o3 = 68.0,
      grassPollen = 58.0,
      birchPollen = 14.0,
      ragweedPollen = 6.0
    )
    val assessment = fr.meteomeru.app.ui.components.PollenHealthAnalyzer.analyze(
      airQuality = aqiWithPollen,
      current = fallback.current,
      hourly = fallback.hourly,
      city = fr.meteomeru.app.data.model.CityLocation.MERU,
      monthOverride = 6
    )
    assertTrue(assessment.overallRaepIndex in 3..5)
    assertEquals(6, assessment.taxa.size)
    assertTrue(assessment.eyesSymptoms.isNotEmpty())
    assertTrue(assessment.respiratorySymptoms.isNotEmpty())
    assertTrue(assessment.bodySymptoms.isNotEmpty())
    assertTrue(assessment.sourceName.contains("Copernicus CAMS"))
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
  fun testLocalizedVigilanceAlertsForOtherRegions() {
    val repo = WeatherRepository()
    val fallback = createTestSampleReport(WeatherSource.AROME_HD)
    val marseille = fr.meteomeru.app.data.model.CityLocation(
      id = "pop_marseille",
      name = "Marseille",
      postalCode = "13000",
      department = "Bouches-du-Rhône (13)",
      region = "Provence-Alpes-Côte d'Azur",
      latitude = 43.2965,
      longitude = 5.3698
    )

    val stormyCurrent = fallback.current.copy(
      windGusts = 82.0,
      weatherCode = 95,
      precipitation = 15.0,
      temperature = 0.0
    )

    val alerts = repo.evaluateAlerts(
      current = stormyCurrent,
      hourly = fallback.hourly,
      aqi = fallback.airQuality,
      location = marseille
    )

    assertTrue(alerts.isNotEmpty())
    alerts.forEach { alert ->
      assertEquals("Aujourd'hui", alert.timeSpan)
      assertTrue(
        "Description should mention Marseille or Bouches-du-Rhône, got: ${alert.description}",
        alert.description.contains("Marseille") || alert.description.contains("Bouches-du-Rhône")
      )
      assertTrue(
        "Description must not mention Méru or plateau picard",
        !alert.description.contains("Méru") && !alert.description.contains("picard") && !alert.description.contains("canton")
      )
      alert.recommendations.forEach { rec ->
        assertTrue(
          "Recommendation must not mention Méru or D927, got: $rec",
          !rec.contains("Méru") && !rec.contains("D927")
        )
      }
    }
  }

  @Test
  fun testMeteoFranceVigilanceAndStormTornadoNaming() {
    val meru = fr.meteomeru.app.data.model.CityLocation.MERU
    assertEquals("60", fr.meteomeru.app.data.api.MeteoFranceVigilanceService.resolveDepartmentCode(meru))
    assertEquals("Oise (60)", fr.meteomeru.app.data.api.MeteoFranceVigilanceService.formatOfficialDepartmentLabel(meru))

    val ermont = fr.meteomeru.app.data.model.CityLocation(
      id = "ermont_95",
      name = "Ermont",
      postalCode = "95120",
      department = "Val-d'Oise",
      region = "Île-de-France",
      latitude = 48.9917,
      longitude = 2.2594
    )
    assertEquals("95", fr.meteomeru.app.data.api.MeteoFranceVigilanceService.resolveDepartmentCode(ermont))
    assertEquals("Val-d'Oise (95)", fr.meteomeru.app.data.api.MeteoFranceVigilanceService.formatOfficialDepartmentLabel(ermont))

    // Named storm & tornado extraction from Météo-France bulletins
    assertEquals(
      "Tempête Austen",
      fr.meteomeru.app.data.api.MeteoFranceVigilanceService.extractNamedStormOrTornado(
        "Vigilance Vent violent liée au passage de la tempête Austen sur les Hauts-de-France et l'Oise."
      )
    )
    assertEquals(
      "Tempête Boelo",
      fr.meteomeru.app.data.api.MeteoFranceVigilanceService.extractNamedStormOrTornado(
        "Météo-France surveille la tempête Boelo attendue demain avec de fortes rafales."
      )
    )
    assertEquals(
      "Tornade Ermont",
      fr.meteomeru.app.data.api.MeteoFranceVigilanceService.extractNamedStormOrTornado(
        "Phénomène tourbillonnaire : Tornade Ermont (EF2) signalée dans le Val-d'Oise."
      )
    )

    // Verify Oise (60) never inherits Val-d'Oise (95) CAP warnings and never produces a hardcoded fake storm name
    val repo = WeatherRepository()
    val fallback = createTestSampleReport(WeatherSource.AROME_HD)
    val tomorrowStormDaily = listOf(
      fallback.daily.first().copy(windGustsMax = 45.0, precipitationSum = 2.0),
      fallback.daily.getOrElse(1) { fallback.daily.first() }.copy(windGustsMax = 72.0, precipitationSum = 16.5)
    )
    val meruAlerts = repo.evaluateAlerts(
      current = fallback.current.copy(windGusts = 35.0, precipitation = 0.0),
      hourly = fallback.hourly.mapIndexed { idx, h ->
        if (idx == 18) h.copy(windGusts = 72.0, precipitationAmount = 5.0) else h
      },
      aqi = fallback.airQuality,
      location = meru,
      daily = tomorrowStormDaily,
      remoteOfficialAlerts = emptyList()
    )
    assertTrue(meruAlerts.any { it.phenomenon.contains("Vent") })
    meruAlerts.forEach { alert ->
      assertTrue(
        "Storm eventName must not be hardcoded Tempête Benjamin when no bulletin mentions Benjamin, got: ${alert.eventName}",
        alert.eventName != "Tempête Benjamin"
      )
    }
  }

  @Test
  fun testWeatherSoundscapeResolutionAndHysteresis() {
    // 1. London live weather case: Night, wind speed 19.1 km/h, wind gusts 40.3 km/h
    // Must resolve to WIND_TREES (Vent dans les arbres) and NOT QUIET_NIGHT_ASTRO!
    val londonAmbiance = fr.meteomeru.app.util.WeatherAmbianceType.resolveForWeather(
      weatherCode = 2,
      isDay = false,
      precipitationMm = 0.0,
      windSpeedKmh = 19.1,
      windGustsKmh = 40.3,
      activeSectionIndex = 0
    )
    assertEquals(fr.meteomeru.app.util.WeatherAmbianceType.WIND_TREES, londonAmbiance)

    // 2. Loop continuity / Hysteresis test:
    // When WIND_TREES is already playing, even if gusts momentarily dip to 30.0 km/h at night,
    // it MUST stay in WIND_TREES without flipping to quiet night at the end of the track.
    val continuingWind = fr.meteomeru.app.util.WeatherAmbianceType.resolveForWeather(
      weatherCode = 2,
      isDay = false,
      precipitationMm = 0.0,
      windSpeedKmh = 17.5,
      windGustsKmh = 30.0,
      activeSectionIndex = 0,
      currentAmbiance = fr.meteomeru.app.util.WeatherAmbianceType.WIND_TREES
    )
    assertEquals(fr.meteomeru.app.util.WeatherAmbianceType.WIND_TREES, continuingWind)

    // 3. Scrolling test:
    // Even if user scrolls past Astro card (index 3), if there are 40 km/h wind gusts,
    // the soundscape remains WIND_TREES (the outdoor weather is wind!).
    val astroWithWind = fr.meteomeru.app.util.WeatherAmbianceType.resolveForWeather(
      weatherCode = 2,
      isDay = false,
      precipitationMm = 0.0,
      windSpeedKmh = 19.1,
      windGustsKmh = 40.3,
      activeSectionIndex = 3
    )
    assertEquals(fr.meteomeru.app.util.WeatherAmbianceType.WIND_TREES, astroWithWind)

    // 4. Truly calm rural night test:
    // When wind is calm (< 18 km/h speed and < 28 km/h gusts) and isDay is false -> QUIET_NIGHT_ASTRO
    val quietNight = fr.meteomeru.app.util.WeatherAmbianceType.resolveForWeather(
      weatherCode = 0,
      isDay = false,
      precipitationMm = 0.0,
      windSpeedKmh = 8.0,
      windGustsKmh = 14.0,
      activeSectionIndex = 0
    )
    assertEquals(fr.meteomeru.app.util.WeatherAmbianceType.QUIET_NIGHT_ASTRO, quietNight)

    // 5. Rain test:
    // Light rain overrides calm night
    val rainyNight = fr.meteomeru.app.util.WeatherAmbianceType.resolveForWeather(
      weatherCode = 61,
      isDay = false,
      precipitationMm = 0.5,
      windSpeedKmh = 10.0,
      windGustsKmh = 15.0,
      activeSectionIndex = 0
    )
    assertEquals(fr.meteomeru.app.util.WeatherAmbianceType.LIGHT_RAIN, rainyNight)

    // 6. Sunny calm day -> SUNNY_MEADOW_BIRDS
    val sunnyDay = fr.meteomeru.app.util.WeatherAmbianceType.resolveForWeather(
      weatherCode = 0,
      isDay = true,
      precipitationMm = 0.0,
      windSpeedKmh = 9.0,
      windGustsKmh = 16.0,
      activeSectionIndex = 0
    )
    assertEquals(fr.meteomeru.app.util.WeatherAmbianceType.SUNNY_MEADOW_BIRDS, sunnyDay)

    // 7. Overcast calm day -> GENTLE_CLOUDY_BREEZE
    val overcastDay = fr.meteomeru.app.util.WeatherAmbianceType.resolveForWeather(
      weatherCode = 3,
      isDay = true,
      precipitationMm = 0.0,
      windSpeedKmh = 12.0,
      windGustsKmh = 20.0,
      activeSectionIndex = 0
    )
    assertEquals(fr.meteomeru.app.util.WeatherAmbianceType.GENTLE_CLOUDY_BREEZE, overcastDay)

    // 8. Valley fog (45 / 48) -> FOG_VALLEY_MIST
    val valleyFog = fr.meteomeru.app.util.WeatherAmbianceType.resolveForWeather(
      weatherCode = 45,
      isDay = false,
      precipitationMm = 0.0,
      windSpeedKmh = 5.0,
      windGustsKmh = 9.0,
      activeSectionIndex = 0
    )
    assertEquals(fr.meteomeru.app.util.WeatherAmbianceType.FOG_VALLEY_MIST, valleyFog)

    // 9. Winter snow (71 / 73 / 75) -> WINTER_SNOW
    val winterSnow = fr.meteomeru.app.util.WeatherAmbianceType.resolveForWeather(
      weatherCode = 73,
      isDay = true,
      precipitationMm = 1.2,
      windSpeedKmh = 14.0,
      windGustsKmh = 24.0,
      activeSectionIndex = 0
    )
    assertEquals(fr.meteomeru.app.util.WeatherAmbianceType.WINTER_SNOW, winterSnow)

    // 10. Hail / Freezing rain (56 / 66 / 67 / 77) -> HAIL_SLEET_ICE
    val freezingRain = fr.meteomeru.app.util.WeatherAmbianceType.resolveForWeather(
      weatherCode = 67,
      isDay = true,
      precipitationMm = 2.0,
      windSpeedKmh = 18.0,
      windGustsKmh = 30.0,
      activeSectionIndex = 0
    )
    assertEquals(fr.meteomeru.app.util.WeatherAmbianceType.HAIL_SLEET_ICE, freezingRain)
  }

  @Test
  fun testAudioWeatherManagerEngines() {
    // Verify unified 4-layer DSP engine acoustics modes & defaults
    val exterior = fr.meteomeru.app.util.AudioAcousticsMode.EXTERIOR
    val sheltered = fr.meteomeru.app.util.AudioAcousticsMode.SHELTERED
    assertNotNull(exterior.label)
    assertNotNull(exterior.subtitle)
    assertNotNull(sheltered.label)
    assertNotNull(sheltered.subtitle)
    assertEquals("Extérieur", exterior.label)
    assertEquals("Sous abri", sheltered.label)

    // Verify initial values and flows
    assertEquals(0.30f, fr.meteomeru.app.util.AudioWeatherManager.DEFAULT_DISCREET_VOLUME)
    assertEquals(0.30f, fr.meteomeru.app.util.WeatherSoundscapeManager.DEFAULT_DISCREET_VOLUME)
    assertEquals(fr.meteomeru.app.util.AudioAcousticsMode.EXTERIOR, fr.meteomeru.app.util.AudioWeatherManager.acousticsModeFlow.value)
    assertNotNull(fr.meteomeru.app.util.AudioWeatherManager.mixProfileFlow.value)
    assertNotNull(fr.meteomeru.app.util.AudioWeatherManager.playbackStatusFlow.value)
    assertEquals(fr.meteomeru.app.util.AudioPlaybackStatus.IDLE, fr.meteomeru.app.util.AudioWeatherManager.playbackStatusFlow.value)
  }

  @Test
  fun testThermalInversionDetectorMeruAndOtherCities() {
    val fallback = createTestSampleReport(WeatherSource.AROME_HD)
    val inversionCurrent = fallback.current.copy(
      temperature = 4.2,
      plateauTemperature = 7.1,
      plateauVisibilityMeters = 10000.0,
      visibilityMeters = 800.0,
      humidity = 96,
      dewPoint = 3.8,
      windSpeed = 5.0,
      windGusts = 9.0,
      weatherCode = 45,
      isDay = false
    )

    val meruTelemetry = fr.meteomeru.app.ui.components.computeThermalInversionTelemetry(
      current = inversionCurrent,
      hourly = emptyList(),
      city = fr.meteomeru.app.data.model.CityLocation.MERU
    )
    assertTrue(meruTelemetry.isInversionActive)
    assertEquals("Micro-climat : Inversion thermique active", meruTelemetry.statusTitle)
    assertEquals(
      "Brouillard dense plaqué dans la vallée de l'Esches • Plateaux dégagés au-dessus de la couche",
      meruTelemetry.statusHeadline
    )
    assertTrue(meruTelemetry.subtitleLocation.contains("Cuvette de l'Esches"))

    val paris = fr.meteomeru.app.data.model.CityLocation(
      id = "paris_75",
      name = "Paris",
      postalCode = "75000",
      department = "Paris (75)",
      region = "Île-de-France",
      latitude = 48.8566,
      longitude = 2.3522
    )
    val parisTelemetry = fr.meteomeru.app.ui.components.computeThermalInversionTelemetry(
      current = inversionCurrent,
      hourly = emptyList(),
      city = paris
    )
    assertTrue(parisTelemetry.isInversionActive)
    assertEquals("Micro-climat : Inversion thermique active", parisTelemetry.statusTitle)
    assertTrue(parisTelemetry.statusHeadline.contains("Paris"))
    assertTrue(!parisTelemetry.statusHeadline.contains("Esches"))
  }

  @Test
  fun testSmartDailyBriefingWindAndCityCoherence() {
    val fallback = createTestSampleReport(WeatherSource.AROME_HD)

    // Windy night in London (48 km/h gusts, clear sky): must NOT claim "Atmosphère calme" or "Nuit paisible"
    val windyNight = fallback.current.copy(
      weatherCode = 0,
      isDay = false,
      windSpeed = 29.0,
      windGusts = 48.0,
      precipitation = 0.0,
      timeFormatted = "21:30"
    )
    val londonAdvice = fr.meteomeru.app.ui.components.computeSmartWeatherAdvice(
      current = windyNight,
      hourly = emptyList(),
      today = fallback.daily.firstOrNull(),
      cityName = "Londres"
    )
    assertEquals("Bonsoir • Londres", londonAdvice.greeting)
    assertTrue(!londonAdvice.headline.contains("Atmosphère calme"))
    assertTrue(!londonAdvice.headline.contains("Nuit paisible"))
    assertTrue(londonAdvice.headline.contains("48 km/h"))

    // Calm sunny morning in Méru: greeting reflects morning + cityName
    val calmMorning = fallback.current.copy(
      weatherCode = 0,
      isDay = true,
      windSpeed = 8.0,
      windGusts = 14.0,
      temperature = 17.0,
      precipitation = 0.0,
      timeFormatted = "09:15"
    )
    val meruAdvice = fr.meteomeru.app.ui.components.computeSmartWeatherAdvice(
      current = calmMorning,
      hourly = emptyList(),
      today = fallback.daily.firstOrNull(),
      cityName = "Méru"
    )
    assertEquals("Bonjour • Méru", meruAdvice.greeting)
    assertTrue(meruAdvice.headline.contains("plein soleil"))

    // Verify metropolitan France vs international / Outre-Mer domain routing
    assertTrue(WeatherRepository.isMetropolitanFrance(fr.meteomeru.app.data.model.CityLocation.MERU))
    val london = fr.meteomeru.app.data.model.CityLocation.POPULAR_FRENCH_CITIES.first { it.id == "int_londres" }
    val reunion = fr.meteomeru.app.data.model.CityLocation.POPULAR_FRENCH_CITIES.first { it.id == "pop_saint_denis_reunion" }
    assertTrue(!WeatherRepository.isMetropolitanFrance(london))
    assertTrue(!WeatherRepository.isMetropolitanFrance(reunion))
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
  fun testClimateNormalsOiseScope() {
    assertTrue(fr.meteomeru.app.data.api.ClimateArchiveService.isOiseOrBassinParisien(fr.meteomeru.app.data.model.CityLocation.MERU))

    val marseille = fr.meteomeru.app.data.model.CityLocation(
      id = "pop_marseille",
      name = "Marseille",
      postalCode = "13000",
      department = "Bouches-du-Rhône (13)",
      region = "Provence-Alpes-Côte d'Azur",
      latitude = 43.2965,
      longitude = 5.3698
    )
    val nice = fr.meteomeru.app.data.model.CityLocation(
      id = "pop_nice",
      name = "Nice",
      postalCode = "06000",
      department = "Alpes-Maritimes (06)",
      region = "Provence-Alpes-Côte d'Azur",
      latitude = 43.7102,
      longitude = 7.2620
    )
    val london = fr.meteomeru.app.data.model.CityLocation.POPULAR_FRENCH_CITIES.first { it.id == "int_londres" }

    assertTrue(!fr.meteomeru.app.data.api.ClimateArchiveService.isOiseOrBassinParisien(marseille))
    assertTrue(!fr.meteomeru.app.data.api.ClimateArchiveService.isOiseOrBassinParisien(nice))
    assertTrue(!fr.meteomeru.app.data.api.ClimateArchiveService.isOiseOrBassinParisien(london))
  }

  @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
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
  fun testWeatherAlertWorkerTriggerEvaluation() {
    val base = createTestSampleReport(WeatherSource.AROME_HD)

    // 1. Calm afternoon -> no triggers
    val calmTriggers = fr.meteomeru.app.worker.WeatherAlertWorker.evaluateNotificationTriggers(
      report = base,
      localHourOfDay = 14,
      enableVigilance = true,
      enableRain = true,
      enableInversion = true
    )
    assertTrue(calmTriggers.isEmpty())

    // 2. Orange Vigilance + Rain next hour + Morning inversion (07h) -> all 3 triggers fire
    val hourlyRainSoon = base.hourly.mapIndexed { idx, h ->
      if (idx == 1) h.copy(precipitationProbability = 80, precipitationAmount = 1.6) else h
    }
    val activeReport = base.copy(
      generalVigilance = fr.meteomeru.app.data.model.VigilanceLevel.ORANGE,
      current = base.current.copy(
        precipitation = 0.0,
        weatherCode = 45,
        humidity = 94,
        windSpeed = 5.0,
        temperature = 5.0,
        dewPoint = 4.6
      ),
      hourly = hourlyRainSoon
    )
    val allTriggers = fr.meteomeru.app.worker.WeatherAlertWorker.evaluateNotificationTriggers(
      report = activeReport,
      localHourOfDay = 7,
      enableVigilance = true,
      enableRain = true,
      enableInversion = true
    )
    assertEquals(3, allTriggers.size)
    assertTrue(allTriggers.any { it.type == fr.meteomeru.app.worker.AlertTriggerType.VIGILANCE })
    assertTrue(allTriggers.any { it.type == fr.meteomeru.app.worker.AlertTriggerType.RAIN_NEXT_HOUR })
    assertTrue(allTriggers.any { it.type == fr.meteomeru.app.worker.AlertTriggerType.MORNING_INVERSION })
  }

  @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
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
  fun testSoundscapeMixProfileScenarios() {
    // 1. Calm winter night in Méru (6°C, wind 5 km/h, dry) -> zero rain, zero summer crickets, near-zero wind
    val winterNight = fr.meteomeru.app.util.SoundscapeMixProfile.fromWeather(
      weatherCode = 0,
      isDay = false,
      temperatureC = 6.0,
      windSpeedKmh = 5.0,
      windGustsKmh = 9.0,
      precipitationMm = 0.0,
      humidity = 82
    )
    assertEquals(fr.meteomeru.app.util.AtmosphericBedType.COOL_NIGHT_AIR, winterNight.bedType)
    assertEquals(fr.meteomeru.app.util.PrecipitationAudioType.NONE, winterNight.precipType)
    assertEquals(0f, winterNight.precipGain, 0.0001f)
    assertEquals("No summer crickets allowed on a cool 6°C winter night", 0f, winterNight.cricketGain, 0.0001f)
    assertTrue("Wind gain must remain near-silent at 5 km/h (got ${winterNight.windGain})", winterNight.windGain < 0.08f)
    assertFalse(winterNight.thunderEnabled)
    assertFalse(winterNight.birdsEnabled)
    assertTrue(winterNight.activeLayersSummary().contains("Nuit fraîche"))

    // 2. Windy snowstorm (-2°C, wind 48 km/h, gusts 70 km/h, snow) -> snow + strong wind active simultaneously
    val windySnow = fr.meteomeru.app.util.SoundscapeMixProfile.fromWeather(
      weatherCode = 75,
      isDay = true,
      temperatureC = -2.0,
      windSpeedKmh = 48.0,
      windGustsKmh = 70.0,
      precipitationMm = 1.8,
      humidity = 88
    )
    assertEquals(fr.meteomeru.app.util.AtmosphericBedType.WINTER_SNOW_HUSH, windySnow.bedType)
    assertEquals(fr.meteomeru.app.util.PrecipitationAudioType.SNOW, windySnow.precipType)
    assertTrue("Snow layer must be active", windySnow.precipGain > 0.25f)
    assertTrue("Strong wind layer must be active simultaneously with snow", windySnow.windGain > 0.55f)
    assertTrue("Gust intensity must reflect 70 km/h gusts", windySnow.gustIntensity > 0.50f)
    assertEquals(0f, windySnow.cricketGain, 0.0001f)
    assertFalse(windySnow.thunderEnabled)
    assertFalse(windySnow.birdsEnabled)
    assertTrue(windySnow.activeLayersSummary().contains("Neige"))
    assertTrue(windySnow.activeLayersSummary().contains("Rafales 70 km/h"))

    // 3. Summer thunderstorm (24°C, 4.5 mm/h, code 95, wind 35 km/h) -> heavy rain + wind + random thunder simultaneously
    val summerStorm = fr.meteomeru.app.util.SoundscapeMixProfile.fromWeather(
      weatherCode = 95,
      isDay = true,
      temperatureC = 24.0,
      windSpeedKmh = 35.0,
      windGustsKmh = 58.0,
      precipitationMm = 4.5,
      humidity = 84
    )
    assertEquals(fr.meteomeru.app.util.PrecipitationAudioType.HEAVY_RAIN, summerStorm.precipType)
    assertTrue("Heavy rain layer must be active", summerStorm.precipGain > 0.65f)
    assertTrue("Wind layer must be active simultaneously with storm rain", summerStorm.windGain > 0.35f)
    assertTrue("Organic thunder must be enabled for WMO 95", summerStorm.thunderEnabled)
    assertEquals(12f, summerStorm.thunderMinIntervalSec, 0.01f)
    assertEquals(35f, summerStorm.thunderMaxIntervalSec, 0.01f)
    assertFalse("Birds must stay silent during a thunderstorm", summerStorm.birdsEnabled)
    assertTrue(summerStorm.activeLayersSummary().contains("Orage"))

    // 4. Mild sunny morning (18°C, wind 8 km/h, dry) -> day bed + discreet birds, zero rain/thunder
    val sunnyMorning = fr.meteomeru.app.util.SoundscapeMixProfile.fromWeather(
      weatherCode = 0,
      isDay = true,
      temperatureC = 18.0,
      windSpeedKmh = 8.0,
      windGustsKmh = 12.0,
      precipitationMm = 0.0,
      humidity = 58
    )
    assertEquals(fr.meteomeru.app.util.AtmosphericBedType.DRY_MILD_DAY, sunnyMorning.bedType)
    assertEquals(fr.meteomeru.app.util.PrecipitationAudioType.NONE, sunnyMorning.precipType)
    assertEquals(0f, sunnyMorning.precipGain, 0.0001f)
    assertTrue("Discreet daytime birds must be enabled on mild dry low-wind morning", sunnyMorning.birdsEnabled)
    assertFalse(sunnyMorning.thunderEnabled)
    assertEquals(0f, sunnyMorning.cricketGain, 0.0001f)

    // 5. Verify Exterior vs Sheltered acoustics modulation & mild summer night crickets (>= 14°C)
    val shelteredStorm = fr.meteomeru.app.util.SoundscapeMixProfile.fromWeather(
      weatherCode = 95,
      isDay = true,
      temperatureC = 24.0,
      windSpeedKmh = 35.0,
      windGustsKmh = 58.0,
      precipitationMm = 4.5,
      acousticsMode = fr.meteomeru.app.util.AudioAcousticsMode.SHELTERED
    )
    assertTrue("Sheltered mode must apply warmer lower low-pass cutoff", shelteredStorm.lowPassHz < summerStorm.lowPassHz)
    assertTrue("Sheltered mode must enable roof/window resonance", shelteredStorm.shelterResonance > 0.3f)
    assertEquals(0f, summerStorm.shelterResonance, 0.0001f)
    assertTrue(shelteredStorm.activeLayersSummary().contains("Sous abri"))

    val mildSummerNight = fr.meteomeru.app.util.SoundscapeMixProfile.fromWeather(
      weatherCode = 0,
      isDay = false,
      temperatureC = 19.0,
      windSpeedKmh = 5.0,
      windGustsKmh = 8.0,
      precipitationMm = 0.0
    )
    assertEquals(fr.meteomeru.app.util.AtmosphericBedType.MILD_NIGHT_CRICKETS, mildSummerNight.bedType)
    assertTrue("Mild dry summer night (>= 14°C) should enable subtle crickets", mildSummerNight.cricketGain > 0.05f)
  }

  @Test
  fun testAirQualityReadableBadgeColorInLightMode() {
    val degradedAqi = fr.meteomeru.app.data.model.AirQuality.fromEaqi(eaqi = 52)
    assertEquals(
      "Dark mode must preserve original badgeColor",
      degradedAqi.badgeColor,
      degradedAqi.readableBadgeColor(isDark = true)
    )
    assertTrue(
      "Light mode must darken bright yellow degraded AQI badge for legible contrast on white cards",
      degradedAqi.readableBadgeColor(isDark = false) != degradedAqi.badgeColor
    )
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
  fun testOutdoorActivityPlannerScoringAndWindows() {
    val base = createTestSampleReport(WeatherSource.AROME_HD)

    // 1. Calm sunny mild day -> high scores across all 5 activities
    val sunnyHours = (0 until 16).map { idx ->
      val h = (8 + idx) % 24
      val isDaySlot = h in 7..20
      fr.meteomeru.app.data.model.HourlyForecast(
        timeFormatted = "2026-05-15T${String.format("%02d", h)}:00",
        hourLabel = "${String.format("%02d", h)}h",
        temperature = if (isDaySlot) 17.5 else 11.0,
        precipitationProbability = 5,
        precipitationAmount = 0.0,
        weatherCode = 1,
        windSpeed = 12.0,
        windGusts = 18.0,
        humidity = if (isDaySlot) 52 else 82,
        isDay = isDaySlot,
        surfacePressure = 1020.0
      )
    }
    val sunnyPlan = fr.meteomeru.app.ui.components.OutdoorActivityPlanner.compute(
      hourly = sunnyHours,
      current = base.current.copy(temperature = 17.5, humidity = 52, windSpeed = 12.0, windGusts = 18.0, weatherCode = 1),
      airQuality = AirQuality.fromEaqi(15),
      todayForecast = base.daily.first().copy(sunrise = "06h15", sunset = "21h20")
    )
    assertEquals(5, sunnyPlan.recommendations.size)
    assertNotNull(sunnyPlan.bestOverallActivity)
    sunnyPlan.recommendations.forEach { rec ->
      assertTrue("Activity ${rec.type} should score >= 75 on ideal sunny day, got ${rec.score}", rec.score >= 75)
      assertTrue("Best window should contain '–', got ${rec.bestWindowLabel}", rec.bestWindowLabel.contains("–"))
      assertTrue(rec.slots.any { it.isBestWindow })
    }

    // 2. Severe thunderstorm & heavy rain -> all activities strongly discouraged
    val stormyHours = sunnyHours.map {
      it.copy(
        weatherCode = 95,
        precipitationProbability = 95,
        precipitationAmount = 5.5,
        windSpeed = 48.0,
        windGusts = 72.0,
        humidity = 94
      )
    }
    val stormyPlan = fr.meteomeru.app.ui.components.OutdoorActivityPlanner.compute(
      hourly = stormyHours,
      current = base.current.copy(weatherCode = 95, precipitation = 5.5, windSpeed = 48.0, windGusts = 72.0),
      airQuality = AirQuality.fromEaqi(30),
      todayForecast = base.daily.first()
    )
    stormyPlan.recommendations.forEach { rec ->
      assertTrue("Activity ${rec.type} must score <= 20 during thunderstorm, got ${rec.score}", rec.score <= 20)
      assertEquals("Déconseillé", rec.verdict)
    }
  }

  @Test
  fun testSmartOutfitAdvisorBadges() {
    val base = createTestSampleReport(WeatherSource.AROME_HD)

    // 1. Freezing rainy windy conditions
    val coldRainy = base.current.copy(
      temperature = 0.5,
      apparentTemperature = -2.5,
      precipitation = 1.4,
      windGusts = 54.0,
      isDay = true
    )
    val coldBadges = fr.meteomeru.app.ui.components.SmartOutfitAdvisor.compute(
      current = coldRainy,
      hourly = base.hourly,
      today = base.daily.first(),
      uvIndex = 1.0
    ).map { it.label }
    assertTrue(coldBadges.contains("Grand froid"))
    assertTrue(coldBadges.contains("Parapluie"))
    assertTrue(coldBadges.contains("Coupe-vent"))

    // 2. Hot sunny dry UV day
    val hotSunny = base.current.copy(
      temperature = 28.0,
      apparentTemperature = 29.0,
      precipitation = 0.0,
      windGusts = 14.0,
      weatherCode = 0,
      isDay = true
    )
    val dryHours = base.hourly.map { it.copy(precipitationProbability = 5, precipitationAmount = 0.0, windGusts = 14.0) }
    val hotBadges = fr.meteomeru.app.ui.components.SmartOutfitAdvisor.compute(
      current = hotSunny,
      hourly = dryHours,
      today = base.daily.first().copy(tempMin = 15.0, tempMax = 29.0, uvIndexMax = 7.5),
      uvIndex = 7.0
    ).map { it.label }
    assertTrue(hotBadges.contains("Tenue respirante"))
    assertTrue(hotBadges.contains("Lunettes UV"))
    assertFalse(hotBadges.contains("Parapluie"))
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

    // 4. Share caption includes city, EAQI quality, and active Vigilance label
    val alertReport = createTestSampleReport(WeatherSource.AROME_HD).copy(
      generalVigilance = fr.meteomeru.app.data.model.VigilanceLevel.ORANGE
    )
    val caption = fr.meteomeru.app.util.WeatherShareHelper.buildShareCaption(
      city = fr.meteomeru.app.data.model.CityLocation.MERU,
      report = alertReport,
      units = fr.meteomeru.app.util.WeatherUnits()
    )
    assertTrue(caption.contains("Méru"))
    assertTrue(caption.contains("EAQI"))
    assertTrue(caption.contains("Vigilance Orange"))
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
  fun testPollenTrustsRealZeroCamsAndHandlesNonEuropeHonestly() {
    val base = createTestSampleReport(WeatherSource.AROME_HD)
    val zeroCamsAqi = AirQuality.fromEaqi(
      eaqi = 15,
      pm25 = 5.0,
      pm10 = 9.0,
      no2 = 8.0,
      o3 = 45.0,
      so2 = 1.0,
      uv = 3.0,
      grassPollen = 0.0,
      birchPollen = 0.0,
      alderPollen = 0.0,
      mugwortPollen = 0.0,
      olivePollen = 0.0,
      ragweedPollen = 0.0
    )

    // 1. Real CAMS 0.0 grains/m³ in May must be trusted (never overwritten with a fabricated seasonal baseline)
    val meruZero = fr.meteomeru.app.ui.components.PollenHealthAnalyzer.analyze(
      airQuality = zeroCamsAqi,
      current = base.current,
      hourly = base.hourly,
      city = fr.meteomeru.app.data.model.CityLocation.MERU,
      monthOverride = 5
    )
    assertTrue("Real 0.0 CAMS measurement must remain live", meruZero.isLiveCamsData)
    assertEquals(0.0, meruZero.dominantGrains, 0.01)
    assertEquals(0, meruZero.overallRaepIndex)
    assertEquals("Nul", meruZero.overallRiskLabel)
    assertTrue(meruZero.sourceName.contains("Copernicus CAMS"))
    assertFalse("Must never falsely claim Atmo France", meruZero.sourceName.contains("Atmo", ignoreCase = true))

    // 2. City outside Copernicus CAMS Europe domain (Tokyo) must report out-of-coverage honestly
    val tokyo = fr.meteomeru.app.data.model.CityLocation(
      id = "tokyo",
      name = "Tokyo",
      department = "Japon",
      latitude = 35.6762,
      longitude = 139.6503
    )
    val tokyoRes = fr.meteomeru.app.ui.components.PollenHealthAnalyzer.analyze(
      airQuality = AirQuality.unavailable(),
      current = base.current,
      hourly = base.hourly,
      city = tokyo,
      monthOverride = 4
    )
    assertFalse("Non-Europe city must not claim live CAMS data", tokyoRes.isLiveCamsData)
    assertTrue(tokyoRes.sourceName.contains("Hors zone CAMS"))
    assertFalse(tokyoRes.sourceName.contains("Atmo", ignoreCase = true))
  }

  @Test
  fun testAirQualityOfficialEeaEaqiBandsAndUnavailableState() {
    assertEquals("Bonne", AirQuality.fromEaqi(20, 4.0, 8.0, 12.0, 40.0, 1.0, 1.0).levelName)
    assertEquals("Moyenne", AirQuality.fromEaqi(21, 8.0, 14.0, 18.0, 50.0, 2.0, 1.0).levelName)
    assertEquals("Dégradée", AirQuality.fromEaqi(45, 16.0, 28.0, 35.0, 75.0, 3.0, 2.0).levelName)
    assertEquals("Mauvaise", AirQuality.fromEaqi(65, 28.0, 48.0, 60.0, 110.0, 5.0, 2.0).levelName)
    assertEquals("Très mauvaise", AirQuality.fromEaqi(88, 42.0, 70.0, 95.0, 150.0, 8.0, 2.0).levelName)
    assertEquals("Extrêmement mauvaise", AirQuality.fromEaqi(105, 55.0, 90.0, 120.0, 180.0, 10.0, 2.0).levelName)

    val unavailable = AirQuality.unavailable()
    assertFalse(unavailable.isAvailable)
    assertEquals("Indisponible", unavailable.levelName)

    // Share caption must omit EAQI when air quality is unavailable
    val noAqiReport = createTestSampleReport(WeatherSource.AROME_HD).copy(airQuality = unavailable)
    val caption = fr.meteomeru.app.util.WeatherShareHelper.buildShareCaption(
      city = fr.meteomeru.app.data.model.CityLocation.MERU,
      report = noAqiReport,
      units = fr.meteomeru.app.util.WeatherUnits()
    )
    assertFalse("Share caption must omit EAQI when unavailable", caption.contains("EAQI"))
  }

  @Test
  fun testThermalInversionHomeComfortAndForestReliability() {
    val base = createTestSampleReport(WeatherSource.AROME_HD)

    // 1. Without a live plateau probe, thermal inversion must NOT invent a fake katabatic +2°C delta
    val calmClearNight = base.current.copy(
      temperature = 3.0,
      plateauTemperature = 3.0,
      hasLivePlateauProbe = false,
      humidity = 92,
      dewPoint = 2.4,
      windSpeed = 4.0,
      weatherCode = 0,
      isDay = false
    )
    val noProbeTelemetry = fr.meteomeru.app.ui.components.computeThermalInversionTelemetry(
      current = calmClearNight,
      hourly = base.hourly,
      city = fr.meteomeru.app.data.model.CityLocation.MERU
    )
    assertFalse("Without secondary probe, isMeasuredProbe must be false", noProbeTelemetry.isMeasuredProbe)
    assertEquals(0.0, noProbeTelemetry.deltaTempC, 0.01)

    // 2. Hot summer outdoor air (30°C) triggers heat-avoidance advice instead of 19°C projection
    val hotSummer = base.current.copy(temperature = 30.0, humidity = 55)
    val summerAdvice = fr.meteomeru.app.ui.components.computeVentilationAndHomeComfort(
      current = hotSummer,
      hourly = base.hourly
    )
    assertTrue("Hot summer verdict must warn about outdoor heat", summerAdvice.verdictTitle.contains("chaleur", ignoreCase = true))

    // 3. Dry 24h forecast must NOT display "Accalmie après la pluie"
    val dryCurrent = base.current.copy(precipitation = 0.0, weatherCode = 0, windGusts = 12.0)
    val dryHourly = base.hourly.map { it.copy(precipitationAmount = 0.0, precipitationProbability = 0, windGusts = 12.0) }
    val dryToday = base.daily.first().copy(precipitationSum = 0.0)
    val forestDry = fr.meteomeru.app.ui.components.computeForestAndSoilTelemetry(
      current = dryCurrent,
      hourly = dryHourly,
      todayForecast = dryToday
    )
    assertFalse(
      "Dry forecast must never claim 'Accalmie après la pluie'",
      forestDry.calmWindowTitle.contains("après la pluie", ignoreCase = true)
    )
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
      nowMillis = aug12NoonUtc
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
  fun auditV2_vigilanceGrammarAndGeoGuards_behaveCorrectly() {
    // 1. Storm regex capturing group must extract named storms/tornadoes without crashing
    assertEquals(
      "Tempête Benjamin",
      fr.meteomeru.app.data.api.MeteoFranceVigilanceService.extractNamedStormOrTornado("Tempête Benjamin sur le littoral")
    )
    assertNull(
      fr.meteomeru.app.data.api.MeteoFranceVigilanceService.extractNamedStormOrTornado("Vigilance vent fort prévue")
    )

    // 2. Sentence polishing: capitalize first char, strip stray punctuation spacing & double dots
    assertEquals(
      "Fortes rafales attendues ce soir.",
      fr.meteomeru.app.data.api.MeteoFranceVigilanceService.polishAlertSentence("•  fortes rafales   attendues ce soir .. ")
    )

    // 3. French place prepositions (aspirated h, elision, article contraction, empty fallback)
    assertEquals("de Haute-Savoie", fr.meteomeru.app.data.api.MeteoFranceVigilanceService.formatDePlace("Haute-Savoie"))
    assertEquals("d'Oise", fr.meteomeru.app.data.api.MeteoFranceVigilanceService.formatDePlace("Oise"))
    assertEquals("du Havre", fr.meteomeru.app.data.api.MeteoFranceVigilanceService.formatDePlace("Le Havre"))
    assertEquals("de votre secteur", fr.meteomeru.app.data.api.MeteoFranceVigilanceService.formatDePlace("   "))

    // 4. Non-French cities with 5-digit postal codes (US) must never map to French vigilance departments
    val chicago = fr.meteomeru.app.data.model.CityLocation(
      id = "us_chicago",
      name = "Chicago",
      department = "Illinois",
      region = "United States",
      postalCode = "60601",
      latitude = 41.88,
      longitude = -87.63
    )
    val dallas = fr.meteomeru.app.data.model.CityLocation(
      id = "us_dallas",
      name = "Dallas",
      department = "Texas",
      region = "United States",
      postalCode = "75201",
      latitude = 32.78,
      longitude = -96.80
    )
    assertNull(fr.meteomeru.app.data.api.MeteoFranceVigilanceService.resolveDepartmentCode(chicago))
    assertNull(fr.meteomeru.app.data.api.MeteoFranceVigilanceService.resolveDepartmentCode(dallas))
  }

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
  fun auditV3_weatherFormatters_handlesNonFiniteInputsSafely() {
    assertEquals("--", fr.meteomeru.app.ui.util.WeatherFormatters.formatTemperature(Double.NaN))
    assertEquals("--", fr.meteomeru.app.ui.util.WeatherFormatters.formatTemperature(Double.POSITIVE_INFINITY))
    assertEquals("--", fr.meteomeru.app.ui.util.WeatherFormatters.formatWindSpeed(Double.NaN))
    assertEquals("--", fr.meteomeru.app.ui.util.WeatherFormatters.formatPressure(Double.NEGATIVE_INFINITY))
    val (beaufortLabel, _) = fr.meteomeru.app.ui.util.WeatherFormatters.getBeaufortScale(Double.NaN)
    assertEquals("Calme", beaufortLabel)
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
  fun proUpgrade_barometerMedian_filtersOutliersAndNonFinite() {
    val baro = fr.meteomeru.app.util.LocalBarometerSensorHelper
    assertNull(baro.computeMedianValidPressure(emptyList()))
    assertNull(baro.computeMedianValidPressure(listOf(Float.NaN, 120.0f, 1500.0f, Float.POSITIVE_INFINITY)))
    // Median of valid [1012.2, 1013.4, 1013.8, 1014.0, 1016.0] ignoring outliers -> 1013.8
    val median = baro.computeMedianValidPressure(listOf(Float.NaN, 1016.0f, 1013.8f, 1012.2f, 2000f, 1014.0f, 1013.4f))
    assertNotNull(median)
    assertEquals(1013.8, median!!, 0.05)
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
  fun scientificFix_lot1_beaufortBarometerAndConsensusDedup() {
    assertEquals("Violente tempête", fr.meteomeru.app.ui.util.WeatherFormatters.getBeaufortScale(105.0).first)
    assertEquals("Ouragan", fr.meteomeru.app.ui.util.WeatherFormatters.getBeaufortScale(125.0).first)

    val highAltitude = fr.meteomeru.app.util.LocalBarometerSensorHelper.computeMedianValidPressure(
      listOf(700f, 701f, 699f)
    )
    assertNotNull("High-altitude barometer reading around 700 hPa must be accepted", highAltitude)
    assertEquals(700.0, highAltitude!!, 0.01)

    val base = createTestSampleReport(WeatherSource.BEST_MATCH)
    val dupedBest = base.copy(activeSource = WeatherSource.BEST_MATCH)
    val ecmwf = base.copy(activeSource = WeatherSource.ECMWF)
    val consensus = fr.meteomeru.app.data.model.ModelConsensusSummary.compute(
      cityId = "test_tokyo",
      reports = mapOf(
        WeatherSource.AROME_HD to dupedBest,
        WeatherSource.BEST_MATCH to base,
        WeatherSource.ECMWF to ecmwf
      )
    )
    assertEquals("Duplicate resolved BEST_MATCH under AROME_HD key must be deduplicated", 2, consensus.entries.size)
  }

  @Test
  fun scientificFix_lot2_vigilanceCoastalCapAndQsStaleness() {
    val staleSnap = fr.meteomeru.app.widget.WeatherWidgetSnapshot(
      cityId = "city_meru",
      cityName = "Méru",
      department = "Oise (60)",
      temperatureC = 14.0,
      minTempC = 8.0,
      maxTempC = 18.0,
      windSpeedKmh = 20.0,
      weatherCode = 61,
      isDay = true,
      conditionLabel = "Pluie",
      vigilanceLevelName = "ORANGE",
      vigilanceLabel = "Vent",
      isInversionActive = false,
      inversionHint = "",
      lastUpdated = "10h00",
      savedAtMs = 1_700_000_000_000L
    )
    val qsStale = fr.meteomeru.app.widget.MeteoQuickSettingsTileService.formatTilePresentation(
      snapshot = staleSnap,
      units = fr.meteomeru.app.util.WeatherUnits(),
      nowMs = 1_700_000_000_000L + 8L * 3600_000L
    )
    assertFalse("Stale QS Tile must not keep active orange alert state", qsStale.isAlertOrRainActive)
    assertTrue(qsStale.subtitle.contains("ancien"))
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
  fun scientificFix_lot4_regionalNormalsThermalLossAndCamsNulls() {
    val paris = fr.meteomeru.app.data.model.CityLocation(
      id = "city_paris",
      name = "Paris",
      latitude = 48.8566,
      longitude = 2.3522,
      department = "Paris (75)",
      region = "Île-de-France",
      postalCode = "75001"
    )
    val parisJuly = fr.meteomeru.app.data.api.ClimateArchiveService.computeDailyNormalMeanTemp(paris, monthZeroBased = 6, dayOfMonth = 15)
    val oiseJuly = fr.meteomeru.app.data.api.ClimateArchiveService.computeDailyNormalMeanTemp(fr.meteomeru.app.data.model.CityLocation.MERU, monthZeroBased = 6, dayOfMonth = 15)
    assertEquals(20.9, parisJuly, 0.1)
    assertEquals(19.0, oiseJuly, 0.1)

    val base = createTestSampleReport(WeatherSource.AROME_HD)
    val warmGusty = fr.meteomeru.app.ui.components.computeVentilationAndHomeComfort(
      current = base.current.copy(temperature = 22.0, windSpeed = 28.0, windGusts = 60.0, precipitation = 0.0),
      hourly = base.hourly.take(8).map { it.copy(windGusts = 60.0, precipitationAmount = 0.0) }
    )
    assertTrue(warmGusty.thermalLossBadge.contains("Nulle"))
    assertTrue("Strong dry gusts >=55 km/h should warn on roof windows", warmGusty.roofWindowLabel.contains("Fermeture"))

    val partialCams = AirQuality.fromEaqi(25, o3 = 50.0, pm25 = 8.0, grassPollen = 24.0, birchPollen = null)
    val pollenRes = fr.meteomeru.app.ui.components.PollenHealthAnalyzer.analyze(
      airQuality = partialCams,
      current = base.current,
      hourly = base.hourly,
      city = fr.meteomeru.app.data.model.CityLocation.MERU
    )
    val birchTaxon = pollenRes.taxa.first { it.id == "birch" }
    val grassTaxon = pollenRes.taxa.first { it.id == "grass" }
    assertFalse("Null birch value must report isMeasured=false", birchTaxon.isMeasured)
    assertTrue(grassTaxon.isMeasured)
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
  fun scientificFix_lot1_qnhStationPressureAndVisibilityFlag() {
    val mountainCurrent = fr.meteomeru.app.data.model.CurrentConditions(
      temperature = 10.0,
      apparentTemperature = 8.0,
      humidity = 60,
      windSpeed = 12.0,
      windGusts = 20.0,
      windDirection = 180,
      precipitation = 0.0,
      weatherCode = 2,
      surfacePressure = 1018.0,
      isDay = true,
      timeFormatted = "12:00",
      isVisibilityAvailable = false,
      stationElevationM = 1326,
      stationSurfacePressureHpa = 866.4
    )
    assertEquals(1018.0, mountainCurrent.surfacePressure, 0.01)
    assertEquals(866.4, mountainCurrent.stationSurfacePressureHpa, 0.01)
    assertEquals(1326, mountainCurrent.stationElevationM)
    assertFalse(mountainCurrent.isVisibilityAvailable)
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
      assertTrue(
        fr.meteomeru.app.data.model.AppVersionInfo.releaseHistory[0].localizedTitle().contains("Audit v4.5.2")
      )
      assertTrue(
        fr.meteomeru.app.data.model.AppVersionInfo.releaseHistory[1].localizedTitle().contains("Full Audit v4.5.1")
      )
      assertTrue(
        fr.meteomeru.app.data.model.AppVersionInfo.releaseHistory[2].localizedTitle().contains("Simple & Expert Mode v4.5")
      )
      assertTrue(
        fr.meteomeru.app.data.model.AppVersionInfo.releaseHistory[3].localizedTitle().contains("Liquid Glass Design Consistency v4.4.1")
      )
      assertTrue(
        fr.meteomeru.app.data.model.AppVersionInfo.releaseHistory[4].localizedTitle().contains("Craft & Engine v4.4")
      )
      assertTrue(
        fr.meteomeru.app.data.model.AppVersionInfo.releaseHistory[5].localizedTitle().contains("Craft v4.3")
      )
      assertTrue(
        fr.meteomeru.app.data.model.AppVersionInfo.releaseHistory[6].localizedTitle().contains("Modular Architecture v4.2")
      )
      assertTrue(
        fr.meteomeru.app.data.model.AppVersionInfo.releaseHistory[7].localizedTitle().contains("Audio DSP Pro v4.1")
      )
      assertTrue(
        fr.meteomeru.app.data.model.AppVersionInfo.releaseHistory[8].localizedTitle().contains("Clothing")
      )
      assertTrue(
        fr.meteomeru.app.data.model.AppVersionInfo.releaseHistory[9].localizedTitle().contains("Liquid Glass")
      )
      assertTrue(
        fr.meteomeru.app.data.model.AppVersionInfo.releaseHistory[10].localizedTitle().contains("Full Audit")
      )
      assertTrue(
        fr.meteomeru.app.data.model.AppVersionInfo.releaseHistory[11].localizedTitle().contains("Deep")
      )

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



