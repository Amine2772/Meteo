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


class VigilancePollenAndOutdoorUnitTest {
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
  fun testDewPointAndVisibilityFields() {
    val sample = createTestSampleReport(WeatherSource.AROME_HD)
    val current = sample.current
    assertTrue(current.dewPoint > 0.0)
    assertTrue(current.visibilityMeters > 0.0)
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
    assertFalse(
      "Default SIMPLE mode must hide CAMS jargon in sourceName, got: ${assessment.sourceName}",
      assessment.sourceName.contains("CAMS", ignoreCase = true)
    )
    assertTrue(assessment.sourceName.contains("Suivi européen"))

    val expertAssessment = fr.meteomeru.app.ui.components.PollenHealthAnalyzer.analyze(
      airQuality = aqiWithPollen,
      current = fallback.current,
      hourly = fallback.hourly,
      city = fr.meteomeru.app.data.model.CityLocation.MERU,
      monthOverride = 6,
      isExpert = true
    )
    assertTrue(expertAssessment.sourceName.contains("Copernicus CAMS"))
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
    val meruZeroSimple = fr.meteomeru.app.ui.components.PollenHealthAnalyzer.analyze(
      airQuality = zeroCamsAqi,
      current = base.current,
      hourly = base.hourly,
      city = fr.meteomeru.app.data.model.CityLocation.MERU,
      monthOverride = 5
    )
    assertTrue("Real 0.0 CAMS measurement must remain live", meruZeroSimple.isLiveCamsData)
    assertEquals(0.0, meruZeroSimple.dominantGrains, 0.01)
    assertEquals(0, meruZeroSimple.overallRaepIndex)
    assertEquals("Nul", meruZeroSimple.overallRiskLabel)
    assertFalse("Default SIMPLE mode must not display CAMS jargon", meruZeroSimple.sourceName.contains("CAMS", ignoreCase = true))
    assertTrue(meruZeroSimple.sourceName.contains("Suivi européen"))
    assertFalse("Must never falsely claim Atmo France", meruZeroSimple.sourceName.contains("Atmo", ignoreCase = true))

    val meruZeroExpert = fr.meteomeru.app.ui.components.PollenHealthAnalyzer.analyze(
      airQuality = zeroCamsAqi,
      current = base.current,
      hourly = base.hourly,
      city = fr.meteomeru.app.data.model.CityLocation.MERU,
      monthOverride = 5,
      isExpert = true
    )
    assertTrue(meruZeroExpert.sourceName.contains("Copernicus CAMS"))
    assertFalse("Must never falsely claim Atmo France", meruZeroExpert.sourceName.contains("Atmo", ignoreCase = true))

    // 2. City outside Copernicus CAMS Europe domain (Tokyo) must report out-of-coverage honestly
    val tokyo = fr.meteomeru.app.data.model.CityLocation(
      id = "tokyo",
      name = "Tokyo",
      department = "Japon",
      latitude = 35.6762,
      longitude = 139.6503
    )
    val tokyoSimple = fr.meteomeru.app.ui.components.PollenHealthAnalyzer.analyze(
      airQuality = AirQuality.unavailable(),
      current = base.current,
      hourly = base.hourly,
      city = tokyo,
      monthOverride = 4
    )
    assertFalse("Non-Europe city must not claim live CAMS data", tokyoSimple.isLiveCamsData)
    assertTrue(tokyoSimple.sourceName.contains("Hors zone Europe"))
    assertFalse("Default SIMPLE mode must not expose CAMS jargon", tokyoSimple.sourceName.contains("CAMS", ignoreCase = true))
    assertFalse(tokyoSimple.sourceName.contains("Atmo", ignoreCase = true))

    val tokyoExpert = fr.meteomeru.app.ui.components.PollenHealthAnalyzer.analyze(
      airQuality = AirQuality.unavailable(),
      current = base.current,
      hourly = base.hourly,
      city = tokyo,
      monthOverride = 4,
      isExpert = true
    )
    assertFalse("Non-Europe city must not claim live CAMS data", tokyoExpert.isLiveCamsData)
    assertTrue(tokyoExpert.sourceName.contains("Hors zone CAMS"))
    assertFalse(tokyoExpert.sourceName.contains("Atmo", ignoreCase = true))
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
}
