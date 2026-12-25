package fr.meteomeru.app

import androidx.compose.ui.graphics.Color
import fr.meteomeru.app.data.model.AirQuality
import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.data.model.CurrentConditions
import fr.meteomeru.app.data.model.DailyForecast
import fr.meteomeru.app.data.model.HourlyForecast
import fr.meteomeru.app.data.model.SpaceWeatherInfo
import fr.meteomeru.app.ui.components.NightSkyAstronomyEngine
import fr.meteomeru.app.ui.components.OutdoorActivityPlanner
import fr.meteomeru.app.ui.components.OutdoorActivityType
import fr.meteomeru.app.ui.components.SolarTwilightCalculator
import fr.meteomeru.app.ui.components.computeForestAndSoilTelemetry
import fr.meteomeru.app.ui.components.computeSmartWeatherAdvice
import fr.meteomeru.app.ui.components.computeThermalInversionTelemetry
import fr.meteomeru.app.ui.components.computeVentilationAndHomeComfort
import fr.meteomeru.app.util.AppLanguage
import fr.meteomeru.app.util.AppStrings
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class DomainAndCardsAuditV47UnitTest {

    private lateinit var previousLanguage: AppLanguage

    @Before
    fun setUp() {
        previousLanguage = AppStrings.currentLanguage
        AppStrings.currentLanguage = AppLanguage.FRENCH
    }

    @After
    fun tearDown() {
        AppStrings.currentLanguage = previousLanguage
    }

    private fun baseCurrent(
        temperature: Double = 14.0,
        apparentTemperature: Double = 13.0,
        humidity: Int = 65,
        windSpeed: Double = 10.0,
        windGusts: Double = 18.0,
        precipitation: Double = 0.0,
        weatherCode: Int = 1,
        isDay: Boolean = true,
        timeFormatted: String = "14:00",
        soilTemp: Double = 12.0,
        soilMoisture: Double = 0.22,
        past12hMaxGusts: Double = 18.0,
        plateauTemperature: Double = temperature,
        hasLivePlateauProbe: Boolean = false
    ) = CurrentConditions(
        temperature = temperature,
        apparentTemperature = apparentTemperature,
        humidity = humidity,
        windSpeed = windSpeed,
        windGusts = windGusts,
        windDirection = 220,
        precipitation = precipitation,
        weatherCode = weatherCode,
        surfacePressure = 1016.0,
        isDay = isDay,
        timeFormatted = timeFormatted,
        dewPoint = temperature - 5.0,
        visibilityMeters = 10000.0,
        soilTemperature0to7cm = soilTemp,
        soilMoisture0to7cm = soilMoisture,
        past12hMaxGusts = past12hMaxGusts,
        plateauTemperature = plateauTemperature,
        hasLivePlateauProbe = hasLivePlateauProbe
    )

    private fun baseHourly(
        hour: Int,
        temperature: Double = 16.0,
        precipProb: Int = 0,
        precipAmt: Double = 0.0,
        weatherCode: Int = 1,
        windSpeed: Double = 8.0,
        windGusts: Double = 14.0,
        humidity: Int = 55,
        isDay: Boolean = hour in 7..20,
        cloudCover: Int? = 15
    ) = HourlyForecast(
        timeFormatted = String.format("2026-06-15T%02d:00", hour % 24),
        hourLabel = String.format("%02dh", hour % 24),
        temperature = temperature,
        precipitationProbability = precipProb,
        precipitationAmount = precipAmt,
        weatherCode = weatherCode,
        windSpeed = windSpeed,
        windGusts = windGusts,
        humidity = humidity,
        isDay = isDay,
        cloudCoverPercent = cloudCover,
        cloudCoverLowPercent = cloudCover,
        cloudCoverMidPercent = 0,
        cloudCoverHighPercent = 0
    )

    private fun clearAirQuality() = AirQuality(
        eaqi = 18,
        levelName = "Bon",
        badgeColor = Color.Green,
        advice = "",
        pm25 = 5.0,
        pm10 = 10.0,
        no2 = 8.0,
        o3 = 30.0,
        so2 = 2.0,
        uvIndex = 3.0,
        isAvailable = true
    )

    @Test
    fun solarTwilightCalculator_isConsistentAcrossDstTransitionDay() {
        val parisTz = TimeZone.getTimeZone("Europe/Paris")
        // 2026-03-29: Europe/Paris springs forward 02:00 CET -> 03:00 CEST
        val beforeSwitchMs = Calendar.getInstance(parisTz).apply {
            set(2026, Calendar.MARCH, 29, 0, 30, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val afterSwitchMs = Calendar.getInstance(parisTz).apply {
            set(2026, Calendar.MARCH, 29, 12, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val twBefore = SolarTwilightCalculator.computeTwilights(49.2372, 2.1356, "Europe/Paris", beforeSwitchMs)
        val twAfter = SolarTwilightCalculator.computeTwilights(49.2372, 2.1356, "Europe/Paris", afterSwitchMs)

        assertEquals(twAfter.sunriseMins, twBefore.sunriseMins)
        assertEquals(twAfter.sunsetMins, twBefore.sunsetMins)
        assertEquals(twAfter.civilDuskMins, twBefore.civilDuskMins)
        assertEquals(twAfter.nauticalDuskMins, twBefore.nauticalDuskMins)
    }

    @Test
    fun nightSkyEngine_primeWindowCoversWinterEveningAndSkipsDstDuplicate() {
        val parisTz = TimeZone.getTimeZone("Europe/Paris")
        val winterNowMs = Calendar.getInstance(parisTz).apply {
            set(2026, Calendar.DECEMBER, 21, 16, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val hourly = (0..23).map { h ->
            baseHourly(hour = h, isDay = h in 9..16, cloudCover = 10)
        }
        val winterReport = NightSkyAstronomyEngine.analyzeTonight(
            current = baseCurrent(isDay = false, timeFormatted = "16:00"),
            hourly = hourly,
            city = CityLocation.MERU,
            spaceWeather = SpaceWeatherInfo.unavailable(),
            timezoneId = "Europe/Paris",
            nowMillis = winterNowMs
        )
        val winterHours = winterReport.timeline.primeWindowScores.map { it.hourOfDay }
        assertTrue("Expected winter dark hours before 21h, got $winterHours", winterHours.any { it in 17..20 })

        // Spring-forward DST night (2026-03-28 evening -> 2026-03-29 morning): no duplicate hour labels!
        val dstNowMs = Calendar.getInstance(parisTz).apply {
            set(2026, Calendar.MARCH, 28, 22, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val dstReport = NightSkyAstronomyEngine.analyzeTonight(
            current = baseCurrent(isDay = false, timeFormatted = "22:00"),
            hourly = hourly,
            city = CityLocation.MERU,
            spaceWeather = SpaceWeatherInfo.unavailable(),
            timezoneId = "Europe/Paris",
            nowMillis = dstNowMs
        )
        val labels = dstReport.timeline.primeWindowScores.map { it.hourLabel }
        assertEquals("DST spring-forward prime window must not duplicate hour labels: $labels", labels.distinct().size, labels.size)
        assertFalse("02h should not exist during Europe/Paris spring-forward jump", labels.contains("02h"))
    }

    @Test
    fun nightSkyEngine_tropicalSouthernHemisphereGalacticCorePointsSouth() {
        val reunion = CityLocation(
            id = "int_reunion",
            name = "Saint-Denis",
            latitude = -20.8823,
            longitude = 55.4504,
            countryCode = "RE"
        )
        val tz = TimeZone.getTimeZone("Indian/Reunion")
        val nowMs = Calendar.getInstance(tz).apply {
            set(2026, Calendar.JUNE, 21, 21, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val hourly = (0..23).map { h ->
            baseHourly(hour = h, isDay = h in 7..17, cloudCover = 5)
        }
        val report = NightSkyAstronomyEngine.analyzeTonight(
            current = baseCurrent(isDay = false, timeFormatted = "21:00"),
            hourly = hourly,
            city = reunion,
            spaceWeather = SpaceWeatherInfo.unavailable(),
            timezoneId = "Indian/Reunion",
            nowMillis = nowMs
        )
        val dir = report.milkyWay.coreDirection ?: ""
        assertFalse("Tropical Southern Hemisphere (-20.9°) Galactic Core should not point North, got '$dir'", dir.contains("Nord", ignoreCase = true))
        assertTrue("Expected South/Sud direction for La Réunion Galactic Core, got '$dir'", dir.contains("Sud", ignoreCase = true) || dir.contains("South", ignoreCase = true))
    }

    @Test
    fun outdoorActivityPlanner_detectsRainBeyondHour12ForGardening() {
        // Hours 0..11 are dry and sunny; hours 12..15 have heavy rain.
        // Gardening evaluates 12 slots (0..11) but must peek into full `hourly` at 12..15!
        val dryHours = (0 until 16).map { idx ->
            baseHourly(
                hour = (8 + idx) % 24,
                temperature = if (idx in 10..11) 19.0 else 5.0,
                precipProb = 0,
                precipAmt = 0.0,
                windSpeed = if (idx in 10..11) 6.0 else 28.0,
                windGusts = if (idx in 10..11) 10.0 else 46.0,
                isDay = true
            )
        }
        val rainyTailHours = dryHours.mapIndexed { idx, slot ->
            if (idx in 12..15) slot.copy(precipitationProbability = 90, precipitationAmount = 4.5, weatherCode = 65)
            else slot
        }

        val dryPlan = OutdoorActivityPlanner.compute(dryHours, baseCurrent(), clearAirQuality(), null)
        val rainyTailPlan = OutdoorActivityPlanner.compute(rainyTailHours, baseCurrent(), clearAirQuality(), null)

        val dryGarden = dryPlan.recommendations.first { it.type == OutdoorActivityType.GARDENING }
        val rainyTailGarden = rainyTailPlan.recommendations.first { it.type == OutdoorActivityType.GARDENING }

        assertTrue(
            "Expected gardening score with heavy rain at H+12..H+15 (${rainyTailGarden.score}) to be lower than dry control (${dryGarden.score})",
            rainyTailGarden.score < dryGarden.score
        )
    }

    @Test
    fun homeAndForestCalculators_meruKenyaIsNotEschesValley_andHandlesNaN() {
        val meruKenya = CityLocation(
            id = "ke_meru",
            name = "Meru",
            postalCode = "60200",
            department = "Kenya",
            region = "Meru County",
            latitude = 0.0463,
            longitude = 37.6559,
            countryCode = "KE"
        )
        val probeCurrent = baseCurrent(temperature = 10.0, plateauTemperature = 12.5, hasLivePlateauProbe = true)
        val kenyaTelemetry = computeThermalInversionTelemetry(probeCurrent, emptyList(), meruKenya)
        val allKenyaText = listOf(
            kenyaTelemetry.statusTitle,
            kenyaTelemetry.statusHeadline,
            kenyaTelemetry.detailExplanation,
            kenyaTelemetry.subtitleLocation,
            kenyaTelemetry.lowPointLabel,
            kenyaTelemetry.highPointLabel
        ).joinToString(" ")

        assertFalse("Meru, Kenya must never be labeled Esches valley: $allKenyaText", allKenyaText.contains("Esches", ignoreCase = true))
        assertFalse("Meru, Kenya must never be labeled Thelle plateau: $allKenyaText", allKenyaText.contains("Thelle", ignoreCase = true))

        val meruFranceTelemetry = computeThermalInversionTelemetry(probeCurrent, emptyList(), CityLocation.MERU)
        assertTrue(
            "Méru (60110) should still reference Esches/Thelle",
            meruFranceTelemetry.subtitleLocation.contains("Esches", ignoreCase = true)
        )

        // NaN safety check
        val nanCurrent = baseCurrent(
            temperature = Double.NaN,
            apparentTemperature = Double.NaN,
            windSpeed = Double.NaN,
            windGusts = Double.NaN,
            soilTemp = Double.NaN,
            soilMoisture = Double.NaN,
            past12hMaxGusts = Double.NaN
        )
        val vent = computeVentilationAndHomeComfort(nanCurrent, emptyList())
        assertTrue(vent.absoluteHumidityGm3.isFinite())
        assertTrue(vent.projectedIndoorRh19C in 15..100)

        val forest = computeForestAndSoilTelemetry(nanCurrent, emptyList(), null)
        assertNotNull(forest.trailStatusBadge)
        assertNotNull(forest.residualRiskBadge)
    }

    @Test
    fun smartDailyBriefing_formatsEnglishClockAndGuardsPolarEqualTimes() {
        AppStrings.currentLanguage = AppLanguage.ENGLISH
        val today = DailyForecast(
            dateLabel = "15 Jun",
            dayOfWeek = "Monday",
            tempMax = 21.0,
            tempMin = 12.0,
            precipitationProbability = 10,
            precipitationSum = 0.0,
            windSpeedMax = 14.0,
            windGustsMax = 22.0,
            weatherCode = 1,
            sunrise = "05h45",
            sunset = "21h50",
            uvIndexMax = 6.0
        )
        val advice = computeSmartWeatherAdvice(
            current = baseCurrent(isDay = true, timeFormatted = "13:00"),
            hourly = listOf(baseHourly(14)),
            today = today,
            cityName = "London",
            uvIndex = 6.0,
            todaySunrise = "05h45",
            todaySunset = "21h50"
        )
        assertTrue("Expected EN sunset format 21:50 in headline, got: ${advice.headline}", advice.headline.contains("21:50"))
        assertFalse("Did not expect FR sunset format 21h50 in EN headline, got: ${advice.headline}", advice.headline.contains("21h50"))

        val polarAdvice = computeSmartWeatherAdvice(
            current = baseCurrent(isDay = true, timeFormatted = "13:00"),
            hourly = listOf(baseHourly(14)),
            today = today.copy(sunrise = "00:00", sunset = "00:00"),
            cityName = "Tromsø",
            uvIndex = 6.0,
            todaySunrise = "00:00",
            todaySunset = "00:00"
        )
        assertFalse(
            "Polar equal sunrise/sunset must not render bogus 00:00 sunset: ${polarAdvice.headline}",
            polarAdvice.headline.contains("00:00")
        )
    }
}
