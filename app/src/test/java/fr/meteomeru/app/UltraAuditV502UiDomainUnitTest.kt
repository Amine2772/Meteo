package fr.meteomeru.app

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.test.core.app.ApplicationProvider
import fr.meteomeru.app.data.api.LightPollutionAtlasService
import fr.meteomeru.app.data.model.AirQuality
import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.data.model.CurrentConditions
import fr.meteomeru.app.data.model.HourlyForecast
import fr.meteomeru.app.data.model.HourlyModelEnvelopePoint
import fr.meteomeru.app.data.model.MinutelyRainSlot
import fr.meteomeru.app.data.model.ModelHourlyCurve
import fr.meteomeru.app.data.model.SpaceWeatherInfo
import fr.meteomeru.app.data.model.WeatherSource
import fr.meteomeru.app.ui.components.NightSkyAstronomyEngine
import fr.meteomeru.app.ui.components.OutdoorActivityPlanner
import fr.meteomeru.app.ui.components.PollenHealthAnalyzer
import fr.meteomeru.app.ui.components.RainNextHourAnalyzer
import fr.meteomeru.app.ui.components.UvIndexHelper
import fr.meteomeru.app.ui.components.WeatherCurvesMath
import fr.meteomeru.app.ui.components.astro.NightSkyPhysicsCalculator
import fr.meteomeru.app.ui.components.buildViirsHeatmapBitmap
import fr.meteomeru.app.ui.components.citySearchResultKey
import fr.meteomeru.app.ui.components.computeForestAndSoilTelemetry
import fr.meteomeru.app.ui.components.computeThermalInversionTelemetry
import fr.meteomeru.app.ui.components.computeVentilationAndHomeComfort
import fr.meteomeru.app.ui.components.formatCityLocalClock
import fr.meteomeru.app.ui.components.formatPollutantReading
import fr.meteomeru.app.ui.components.pollutantProgressRatio
import fr.meteomeru.app.ui.components.radar.fullscreenDistanceRings
import fr.meteomeru.app.ui.components.resolveBortleProfile
import fr.meteomeru.app.ui.components.sanitizePollutantValue
import fr.meteomeru.app.util.AppLanguage
import fr.meteomeru.app.util.AppStrings
import fr.meteomeru.app.util.WeatherPreferencesManager
import fr.meteomeru.app.util.WindSpeedUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class UltraAuditV502UiDomainUnitTest {

    private lateinit var appContext: Context
    private lateinit var previousLanguage: AppLanguage

    @Before
    fun setUp() {
        appContext = ApplicationProvider.getApplicationContext()
        WeatherPreferencesManager.init(appContext)
        previousLanguage = AppStrings.currentLanguage
        WeatherPreferencesManager.setAppLanguage(appContext, AppLanguage.FRENCH)
        AppStrings.currentLanguage = AppLanguage.FRENCH
    }

    @After
    fun tearDown() {
        WeatherPreferencesManager.setAppLanguage(appContext, previousLanguage)
        AppStrings.currentLanguage = previousLanguage
    }

    private fun baseCurrent(
        temperature: Double = 14.0,
        humidity: Int = 65,
        windSpeed: Double = 10.0,
        windGusts: Double = 18.0,
        precipitation: Double = 0.0,
        weatherCode: Int = 1,
        isDay: Boolean = true,
        soilTemp: Double = 12.0,
        soilMoisture: Double = 0.25
    ) = CurrentConditions(
        temperature = temperature,
        apparentTemperature = temperature,
        humidity = humidity,
        windSpeed = windSpeed,
        windGusts = windGusts,
        windDirection = 220,
        precipitation = precipitation,
        weatherCode = weatherCode,
        surfacePressure = 1015.0,
        isDay = isDay,
        timeFormatted = "14:00",
        dewPoint = temperature - 4.0,
        visibilityMeters = 10_000.0,
        soilTemperature0to7cm = soilTemp,
        soilMoisture0to7cm = soilMoisture
    )

    private fun baseHourly(
        isoTime: String = "2026-06-15T14:00",
        hourLabel: String = "14h",
        temperature: Double = 15.0,
        precipProb: Int = 0,
        precipAmt: Double = 0.0,
        windSpeed: Double = 10.0,
        windGusts: Double = 16.0,
        humidity: Int = 60,
        isDay: Boolean = true,
        cloudCover: Int? = 15
    ) = HourlyForecast(
        timeFormatted = isoTime,
        hourLabel = hourLabel,
        temperature = temperature,
        precipitationProbability = precipProb,
        precipitationAmount = precipAmt,
        weatherCode = 1,
        windSpeed = windSpeed,
        windGusts = windGusts,
        humidity = humidity,
        isDay = isDay,
        cloudCoverPercent = cloudCover,
        cloudCoverLowPercent = cloudCover,
        cloudCoverMidPercent = 0,
        cloudCoverHighPercent = 0
    )

    // --- P0 #1: CityFavoritesDialog unique LazyColumn keys ---
    @Test
    fun citySearchResultKey_producesUniqueKeysForDuplicateIds() {
        val frLondon = CityLocation("geo_2643743", "Londres", "", "Royaume-Uni", "Europe", 51.5074, -0.1278)
        val enLondon = CityLocation("geo_2643743", "London", "", "United Kingdom", "Europe", 51.5074, -0.1278)
        val key0 = citySearchResultKey(frLondon, 0)
        val key1 = citySearchResultKey(enLondon, 1)
        assertNotEquals("Same city id in FR & EN results must produce distinct LazyColumn keys", key0, key1)
        assertEquals("search_geo_2643743_0", key0)
        assertEquals("search_geo_2643743_1", key1)
    }

    // --- P0 #2: AirQualityDetailDialog NaN / Infinity sanitization ---
    @Test
    fun airQualityPollutantSanitizers_handleNaNAndInfinitySafely() {
        assertNull(sanitizePollutantValue(Double.NaN))
        assertNull(sanitizePollutantValue(Double.POSITIVE_INFINITY))
        assertNull(sanitizePollutantValue(Double.NEGATIVE_INFINITY))
        assertEquals(0.0, sanitizePollutantValue(-3.2)!!, 0.0001)

        assertEquals(0f, pollutantProgressRatio(Double.NaN, 30.0), 0.0001f)
        assertEquals(0f, pollutantProgressRatio(Double.POSITIVE_INFINITY, 30.0), 0.0001f)
        assertEquals(0.5f, pollutantProgressRatio(15.0, 30.0), 0.0001f)

        assertEquals("--", formatPollutantReading(Double.NaN, 15.0, isExpert = true))
        assertEquals("--", formatPollutantReading(Double.POSITIVE_INFINITY, 15.0, isExpert = false))
        assertFalse(formatPollutantReading(12.0, 15.0, isExpert = false).contains("µg/m³"))
        assertTrue(formatPollutantReading(12.0, 15.0, isExpert = true).contains("µg/m³"))
    }

    // --- P0 #3: AstroSpotMapCard buildViirsHeatmapBitmap bounds guards ---
    @Test
    fun buildViirsHeatmapBitmap_returnsNullOnCorruptedOrEmptyGrid() {
        val sample = LightPollutionAtlasService.SkyBrightnessSample(
            lightPollutionIndex = 1.5,
            atlasYear = 2024
        )
        val zeroGrid = LightPollutionAtlasService.LocalLightPollutionMap(
            centerLat = 49.2,
            centerLon = 2.1,
            radiusKm = 25.0,
            atlasYear = 2024,
            gridSize = 0,
            lpiGrid = FloatArray(0),
            sqmGrid = FloatArray(0),
            centerSample = sample,
            bestSpot = null
        )
        assertNull(buildViirsHeatmapBitmap(zeroGrid))

        val negativeGrid = LightPollutionAtlasService.LocalLightPollutionMap(
            centerLat = 49.2,
            centerLon = 2.1,
            radiusKm = 25.0,
            atlasYear = 2024,
            gridSize = -5,
            lpiGrid = FloatArray(0),
            sqmGrid = FloatArray(0),
            centerSample = sample,
            bestSpot = null
        )
        assertNull(buildViirsHeatmapBitmap(negativeGrid))

        val truncatedGrid = LightPollutionAtlasService.LocalLightPollutionMap(
            centerLat = 49.2,
            centerLon = 2.1,
            radiusKm = 25.0,
            atlasYear = 2024,
            gridSize = 5,
            lpiGrid = FloatArray(10), // < 5 * 5
            sqmGrid = FloatArray(25),
            centerSample = sample,
            bestSpot = null
        )
        assertNull(buildViirsHeatmapBitmap(truncatedGrid))

        val validGrid = LightPollutionAtlasService.LocalLightPollutionMap(
            centerLat = 49.2,
            centerLon = 2.1,
            radiusKm = 25.0,
            atlasYear = 2024,
            gridSize = 2,
            lpiGrid = floatArrayOf(0.5f, 1.0f, 2.0f, 3.0f),
            sqmGrid = floatArrayOf(21.0f, 20.5f, 20.0f, 19.5f),
            centerSample = sample,
            bestSpot = null
        )
        val bmp = buildViirsHeatmapBitmap(validGrid)
        assertNotNull(bmp)
        assertEquals(2, bmp!!.width)
        assertEquals(2, bmp.height)
    }

    // --- P1 #5: Polar transition & eastern timezone span ---
    @Test
    fun resolveTonightSpanUtcMs_handlesPolarTransitionAndEasternTimezone() {
        val osloTz = TimeZone.getTimeZone("Europe/Oslo")
        // Kirkenes (69.73°N, 30.05°E) in mid-May transitions into midnight sun
        for (day in 10..25) {
            val noonMs = Calendar.getInstance(osloTz).apply {
                set(2026, Calendar.MAY, day, 14, 0, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
            val (startMs, endMs) = NightSkyPhysicsCalculator.resolveTonightSpanUtcMs(
                latitude = 69.7271,
                longitude = 30.0458,
                timezoneId = "Europe/Oslo",
                nowMillis = noonMs
            )
            assertTrue("endMs ($endMs) must be >= startMs ($startMs) on May $day", endMs >= startMs)
            val spanHours = (endMs - startMs) / 3_600_000.0
            assertTrue(
                "May $day at Kirkenes must not fabricate a bogus >6h night during polar twilight/midnight sun (got $spanHours h)",
                spanHours <= 6.0
            )
        }
    }

    // --- P1 #7 & P2 #19: HomeAndForestCalculators NaN safety & 1h fallback window ---
    @Test
    fun homeComfort_nanSlotDoesNotSuppressVeluxStormAlert() {
        val hourlyWithNaNAndStorm = listOf(
            baseHourly(hourLabel = "15h", windGusts = Double.NaN, precipAmt = Double.NaN),
            baseHourly(hourLabel = "16h", windGusts = 68.0, precipAmt = 3.2)
        )
        val advice = computeVentilationAndHomeComfort(
            current = baseCurrent(windGusts = 20.0, precipitation = 0.0),
            hourly = hourlyWithNaNAndStorm
        )
        assertTrue(
            "Storm alert must not be masked by a NaN slot: ${advice.roofWindowLabel}",
            advice.roofWindowLabel.contains("Fermeture", ignoreCase = true)
        )
    }

    @Test
    fun forestTelemetry_sanitizesNaNAndUses1HourFallbackWindow() {
        val nanCurrent = baseCurrent(
            temperature = 12.0,
            soilTemp = Double.NaN,
            soilMoisture = Double.NaN,
            precipitation = Double.NaN
        )
        val hourlyWithNaN = listOf(
            baseHourly(hourLabel = "10h", windSpeed = 18.0, precipProb = 20, precipAmt = 0.0, isDay = true),
            baseHourly(hourLabel = "11h", windSpeed = 24.0, precipProb = 80, precipAmt = 3.0, isDay = true),
            baseHourly(hourLabel = "12h", windSpeed = Double.NaN, precipProb = 10, precipAmt = Double.NaN, isDay = true)
        )
        val telemetry = computeForestAndSoilTelemetry(nanCurrent, hourlyWithNaN, null, isExpert = false)
        assertFalse("Soil detail must never display NaN: ${telemetry.trailStatusDetail}", telemetry.trailStatusDetail.contains("NaN"))
        assertTrue(
            "Fallback lull window must span 1h (10h – 11h), not 2h: ${telemetry.calmWindowTitle}",
            telemetry.calmWindowTitle.contains("10h – 11h")
        )
    }

    // --- P1 #8: WeatherCurvesMath NaN/Infinity safety ---
    @Test
    fun weatherCurvesMath_sanitizesNonFinitePrecipitation() {
        assertEquals("40%", WeatherCurvesMath.formatRainLabel(40, Double.NaN, isEn = false))
        assertEquals("40%", WeatherCurvesMath.formatRainLabel(40, Double.POSITIVE_INFINITY, isEn = false))

        val badPoint = HourlyModelEnvelopePoint(
            hourLabel = "14h",
            minTemp = 10.0,
            maxTemp = 14.0,
            meanTemp = 12.0,
            minPrecipMm = Double.NaN,
            maxPrecipMm = Double.POSITIVE_INFINITY,
            minPrecipProb = 10,
            maxPrecipProb = 30
        )
        val formatted = WeatherCurvesMath.formatEnvelopePrecipRange(badPoint, isEn = false)
        assertFalse("Formatted envelope must not contain NaN or Infinity: $formatted", formatted.contains("NaN") || formatted.contains("∞"))

        val env = listOf(
            HourlyModelEnvelopePoint("14h", 10.0, 12.0, 11.0, Double.NaN, Double.NaN, 0, 0),
            HourlyModelEnvelopePoint("15h", 11.0, 13.0, 12.0, 0.0, 2.0, 0, 0)
        )
        val path = Path()
        assertTrue(WeatherCurvesMath.populatePrecipEnvelopePath(env, 2, 0f, 0f, 100f, 10f, path))

        val curve = ModelHourlyCurve(
            source = WeatherSource.AROME_HD,
            temps24h = listOf(10.0, 12.0),
            precipProb24h = listOf(0, 0),
            precipMm24h = listOf(Double.NaN, 1.5)
        )
        assertTrue(WeatherCurvesMath.populatePrecipSpaghettiPath(curve, env, 2, 0f, 0f, 100f, 10f, path))
    }

    // --- P1 #9: RainNextHourAnalyzer NaN safety ---
    @Test
    fun rainNextHourAnalyzer_ignoresNaNSlots() {
        val slots = listOf(
            MinutelyRainSlot("2026-06-15T14:00", "Maint.", 0, Double.NaN),
            MinutelyRainSlot("2026-06-15T14:15", "+15m", 15, 0.5),
            MinutelyRainSlot("2026-06-15T14:30", "+30m", 30, Double.POSITIVE_INFINITY),
            MinutelyRainSlot("2026-06-15T14:45", "+45m", 45, 0.25)
        )
        val summary = RainNextHourAnalyzer.analyze(slots)
        assertNotNull(summary)
        assertTrue(summary!!.peakMmPerHour.isFinite())
        assertEquals(2.0, summary.peakMmPerHour, 0.01)
        assertFalse("Subtitle must not contain NaN: ${summary.subtitle}", summary.subtitle.contains("NaN"))
        assertFalse("Subtitle must not contain Infinity: ${summary.subtitle}", summary.subtitle.contains("∞"))
    }

    // --- P1 #10: OutdoorActivityPlanner NaN safety ---
    @Test
    fun outdoorActivityPlanner_sanitizesNaNFieldsWithoutCorruptingMetrics() {
        val hourly = listOf(
            baseHourly(hourLabel = "10h", temperature = Double.NaN, windSpeed = Double.NaN, windGusts = Double.NaN, precipAmt = Double.NaN),
            baseHourly(hourLabel = "11h", temperature = 18.0, windSpeed = 10.0, windGusts = 16.0, precipAmt = 0.0),
            baseHourly(hourLabel = "12h", temperature = 19.0, windSpeed = 11.0, windGusts = 18.0, precipAmt = 0.0)
        )
        val aq = AirQuality(
            eaqi = 20, levelName = "Bon", badgeColor = Color.Green, advice = "",
            pm25 = 5.0, pm10 = 10.0, no2 = 8.0, o3 = 30.0, so2 = 2.0, uvIndex = 3.0, isAvailable = true
        )
        val plan = OutdoorActivityPlanner.compute(hourly, baseCurrent(), aq, null)
        assertTrue(plan.recommendations.isNotEmpty())
        plan.recommendations.forEach { rec ->
            assertTrue(rec.score in 0..100)
            assertFalse("Detail metrics must not contain NaN: ${rec.detailMetrics}", rec.detailMetrics.contains("NaN"))
        }
    }

    // --- P1 #11: UvIndexHelper NaN / Infinity safety ---
    @Test
    fun uvIndexHelper_treatsNaNAndInfinityAsUnavailableNotExtreme() {
        val nanCat = UvIndexHelper.getCategory(Double.NaN, isDay = true, isAvailable = true)
        val infCat = UvIndexHelper.getCategory(Double.POSITIVE_INFINITY, isDay = true, isAvailable = true)
        assertEquals("Indisponible", nanCat.levelName)
        assertEquals("Indisponible", infCat.levelName)
        assertNotEquals("Extrême", nanCat.levelName)
    }

    // --- P1 #12: PollenHealthAnalyzer default SIMPLE + NaN treated as unmeasured ---
    @Test
    fun pollenHealthAnalyzer_defaultsToSimpleAndMarksNaNAsUnmeasured() {
        val aqWithNaN = AirQuality(
            eaqi = 20, levelName = "Bon", badgeColor = Color.Green, advice = "",
            pm25 = 5.0, pm10 = 10.0, no2 = 8.0, o3 = 30.0, so2 = 2.0, uvIndex = 3.0,
            grassPollen = Double.NaN,
            birchPollen = 12.0,
            isAvailable = true
        )
        val assessment = PollenHealthAnalyzer.analyze(
            airQuality = aqWithNaN,
            current = baseCurrent(),
            hourly = emptyList(),
            city = CityLocation.MERU
        )
        // Default isExpert = false -> no CAMS jargon in sourceName
        assertFalse("Default mode should be SIMPLE without CAMS jargon: ${assessment.sourceName}", assessment.sourceName.contains("CAMS"))
        val grass = assessment.taxa.first { it.id == "grass" }
        assertFalse("NaN pollen must be marked unmeasured", grass.isMeasured)
        assertEquals("Non mesuré", grass.riskLabel)

        val birch = assessment.taxa.first { it.id == "birch" }
        assertTrue(birch.isMeasured)

        // All-NaN pollen should report unavailable (isLiveCamsData = false)
        val allNaN = aqWithNaN.copy(birchPollen = Double.NaN)
        val unavailable = PollenHealthAnalyzer.analyze(allNaN, baseCurrent(), emptyList(), CityLocation.MERU)
        assertFalse(unavailable.isLiveCamsData)
    }

    // --- P1 #14: SIMPLE mode has zero technical jargon leaks ---
    @Test
    fun simpleMode_hasNoTechnicalJargonLeaks() {
        val atlasSample = LightPollutionAtlasService.SkyBrightnessSample(
            lightPollutionIndex = 2.4, atlasYear = 2024
        )
        val simpleBortle = resolveBortleProfile(CityLocation.MERU, atlasSample, isExpert = false)
        val expertBortle = resolveBortleProfile(CityLocation.MERU, atlasSample, isExpert = true)
        assertFalse("SIMPLE bortle title leaked Bortle: ${simpleBortle.title}", simpleBortle.title.contains("Bortle"))
        assertFalse("SIMPLE bortle sqm leaked SQM: ${simpleBortle.sqm}", simpleBortle.sqm.contains("SQM"))
        assertFalse("SIMPLE bortle summary leaked mag/arcsec²: ${simpleBortle.summary}", simpleBortle.summary.contains("mag/arcsec²"))
        assertTrue(expertBortle.title.contains("Bortle"))
        assertTrue(expertBortle.sqm.contains("SQM"))

        val quietMeteorDateMs = Calendar.getInstance(TimeZone.getTimeZone("Europe/Paris")).apply {
            set(2026, Calendar.MARCH, 15, 22, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val simpleNightOffline = NightSkyAstronomyEngine.analyzeTonight(
            current = baseCurrent(isDay = false),
            hourly = emptyList(),
            city = CityLocation.MERU,
            spaceWeather = SpaceWeatherInfo.unavailable(),
            nowMillis = quietMeteorDateMs,
            isExpert = false
        )
        val expertNightOffline = NightSkyAstronomyEngine.analyzeTonight(
            current = baseCurrent(isDay = false),
            hourly = emptyList(),
            city = CityLocation.MERU,
            spaceWeather = SpaceWeatherInfo.unavailable(),
            nowMillis = quietMeteorDateMs,
            isExpert = true
        )
        assertFalse("SIMPLE eventsVerdict leaked NOAA: ${simpleNightOffline.eventsVerdict.summary}", simpleNightOffline.eventsVerdict.summary.contains("NOAA"))
        assertFalse("SIMPLE eventsVerdict leaked Kp: ${simpleNightOffline.eventsVerdict.summary}", simpleNightOffline.eventsVerdict.summary.contains("Kp"))
        assertTrue("EXPERT eventsVerdict expected NOAA: ${expertNightOffline.eventsVerdict.summary}", expertNightOffline.eventsVerdict.summary.contains("NOAA"))

        val simpleNightLiveKp = NightSkyAstronomyEngine.analyzeTonight(
            current = baseCurrent(isDay = false),
            hourly = emptyList(),
            city = CityLocation.MERU,
            spaceWeather = SpaceWeatherInfo(kpIndex = 2.0, isLiveData = true),
            nowMillis = quietMeteorDateMs,
            isExpert = false
        )
        assertFalse("SIMPLE live eventsVerdict leaked Kp: ${simpleNightLiveKp.eventsVerdict.summary}", simpleNightLiveKp.eventsVerdict.summary.contains("Kp"))

        val simpleHome = computeVentilationAndHomeComfort(baseCurrent(), emptyList(), isExpert = false)
        val expertHome = computeVentilationAndHomeComfort(baseCurrent(), emptyList(), isExpert = true)
        assertFalse("SIMPLE home comfort leaked g/m³: ${simpleHome.verdictDetail}", simpleHome.verdictDetail.contains("g/m³"))
        assertTrue(expertHome.verdictDetail.contains("g/m³"))

        val simpleForest = computeForestAndSoilTelemetry(baseCurrent(), emptyList(), null, isExpert = false)
        val expertForest = computeForestAndSoilTelemetry(baseCurrent(), emptyList(), null, isExpert = true)
        assertFalse("SIMPLE forest leaked m³/m³: ${simpleForest.trailStatusDetail}", simpleForest.trailStatusDetail.contains("m³/m³"))
        assertFalse("SIMPLE forest leaked 0–7 cm: ${simpleForest.trailStatusDetail}", simpleForest.trailStatusDetail.contains("0–7 cm"))
        assertTrue(expertForest.trailStatusDetail.contains("m³/m³"))

        val simpleInversion = computeThermalInversionTelemetry(baseCurrent(), emptyList(), CityLocation("city_lyon", "Lyon", "69000", "Rhône", "ARA", 45.76, 4.83), isExpert = false)
        assertFalse("SIMPLE inversion subtitle leaked radiative: ${simpleInversion.subtitleLocation}", simpleInversion.subtitleLocation.contains("radiative", ignoreCase = true))
        assertFalse("SIMPLE inversion headline leaked inversion thermique: ${simpleInversion.statusHeadline}", simpleInversion.statusHeadline.contains("inversion thermique", ignoreCase = true))
    }

    // --- P2 #22: DST 25h fall-back & 24h polar night UTC epoch-hour indexing ---
    @Test
    fun nightSkyEngine_preservesFallBackDstDuplicateHourAnd24hPolarNight() {
        val parisTz = TimeZone.getTimeZone("Europe/Paris")
        // 2026-10-25 fall-back DST in Europe/Paris: 02:00 occurs twice (CEST then CET)
        val dstSlots = listOf(
            baseHourly("2026-10-25T00:00", "00h", isDay = false, cloudCover = 10),
            baseHourly("2026-10-25T01:00", "01h", isDay = false, cloudCover = 10),
            baseHourly("2026-10-25T02:00", "02h", isDay = false, cloudCover = 5),   // 1st 02:00 (clear)
            baseHourly("2026-10-25T02:00", "02h", isDay = false, cloudCover = 95),  // 2nd 02:00 (overcast!)
            baseHourly("2026-10-25T03:00", "03h", isDay = false, cloudCover = 90)
        )
        val indexed = NightSkyPhysicsCalculator.indexNightSlotsByEpochHour(dstSlots, parisTz)
        assertEquals("Both 02:00 occurrences must remain distinct in UTC epoch-hour map", 5, indexed.size)
        val cloudValues = indexed.values.map { it.cloudCoverPercent }
        assertTrue("1st 02:00 (5%) must be preserved", cloudValues.contains(5))
        assertTrue("2nd 02:00 (95%) must be preserved", cloudValues.contains(95))

        // Polar night in Tromsø (69.65°N, 18.96°E) on Dec 21: full 24h night must not truncate at 16 slots
        val osloTz = TimeZone.getTimeZone("Europe/Oslo")
        val polarNoonMs = Calendar.getInstance(osloTz).apply {
            set(2026, Calendar.DECEMBER, 21, 14, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val tromso = CityLocation("no_tromso", "Tromsø", "", "Norway", "Troms", 69.6492, 18.9553)
        val polarHourly = (0 until 24).map { offset ->
            val c = Calendar.getInstance(osloTz).apply {
                set(2026, Calendar.DECEMBER, 21, 12, 0, 0)
                set(Calendar.MILLISECOND, 0)
                add(Calendar.HOUR_OF_DAY, offset)
            }
            val iso = String.format(
                "%04d-%02d-%02dT%02d:00",
                c.get(Calendar.YEAR),
                c.get(Calendar.MONTH) + 1,
                c.get(Calendar.DAY_OF_MONTH),
                c.get(Calendar.HOUR_OF_DAY)
            )
            baseHourly(isoTime = iso, hourLabel = String.format("%02dh", c.get(Calendar.HOUR_OF_DAY)), isDay = false, cloudCover = 10)
        }
        val polarReport = NightSkyAstronomyEngine.analyzeTonight(
            current = baseCurrent(isDay = false),
            hourly = polarHourly,
            city = tromso,
            spaceWeather = SpaceWeatherInfo.unavailable(),
            timezoneId = "Europe/Oslo",
            nowMillis = polarNoonMs
        )
        assertTrue(
            "Polar 24h night must expose > 16 prime window slots, got ${polarReport.timeline.primeWindowScores.size}",
            polarReport.timeline.primeWindowScores.size > 16
        )
    }

    // --- P2 #16 & #26: City local clock TZ resolution & MPH radar distance rings ---
    @Test
    fun cityLocalClockAndRadarDistanceRings_respectTimezoneAndUnits() {
        val tokyo = CityLocation("int_tokyo", "Tokyo", "", "Japan", "Asia", 35.6762, 139.6503)
        val clockAuto = formatCityLocalClock(tokyo, "auto")
        assertNotNull("auto timezone must resolve cleanly via longitude fallback", clockAuto)

        val kmRings = fullscreenDistanceRings(WindSpeedUnit.KMH)
        assertEquals(listOf("10 km", "25 km", "50 km"), kmRings.map { it.second })

        val miRings = fullscreenDistanceRings(WindSpeedUnit.MPH)
        assertEquals(listOf("5 mi", "15 mi", "30 mi"), miRings.map { it.second })
    }
}
