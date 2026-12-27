package fr.meteomeru.app

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import fr.meteomeru.app.data.model.AirQuality
import fr.meteomeru.app.data.model.CurrentConditions
import fr.meteomeru.app.data.model.DailyForecast
import fr.meteomeru.app.data.model.HourlyForecast
import fr.meteomeru.app.data.model.HourlyModelEnvelopePoint
import fr.meteomeru.app.data.model.MeruWeatherReport
import fr.meteomeru.app.data.model.ModelComparisonEntry
import fr.meteomeru.app.data.model.ModelConsensusSummary
import fr.meteomeru.app.data.model.ModelHourlyCurve
import fr.meteomeru.app.data.model.VigilanceLevel
import fr.meteomeru.app.data.model.WeatherSource
import fr.meteomeru.app.ui.components.CurveStatsSummary
import fr.meteomeru.app.ui.components.ModelSelectorBar
import fr.meteomeru.app.ui.components.WeatherCurvesCard
import fr.meteomeru.app.ui.components.WeatherCurvesMath
import fr.meteomeru.app.ui.theme.MyApplicationTheme
import fr.meteomeru.app.util.AppLanguage
import fr.meteomeru.app.util.AppStrings
import fr.meteomeru.app.util.WeatherPreferencesManager
import fr.meteomeru.app.util.WeatherTerminologyMode
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ModelConsensusCurvesV5UnitTest {

    @Suppress("DEPRECATION")
    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var previousLanguage: AppLanguage
    private lateinit var previousTerminology: WeatherTerminologyMode

    @Before
    fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        WeatherPreferencesManager.init(ctx)
        previousLanguage = WeatherPreferencesManager.languageFlow.value
        previousTerminology = WeatherPreferencesManager.terminologyModeFlow.value
        WeatherPreferencesManager.setAppLanguage(ctx, AppLanguage.FRENCH)
        AppStrings.currentLanguage = AppLanguage.FRENCH
        WeatherPreferencesManager.setTerminologyMode(ctx, WeatherTerminologyMode.SIMPLE)
    }

    @After
    fun tearDown() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        WeatherPreferencesManager.setAppLanguage(ctx, previousLanguage)
        AppStrings.currentLanguage = previousLanguage
        WeatherPreferencesManager.setTerminologyMode(ctx, previousTerminology)
    }

    private fun buildHourlySeries(
        count: Int,
        tempOffset: Double,
        precipMmBase: Double,
        precipProbBase: Int
    ): List<HourlyForecast> = List(count) { i ->
        val hour = i % 24
        val hourStr = String.format(java.util.Locale.US, "%02dh", hour)
        HourlyForecast(
            timeFormatted = "2026-06-15T${String.format(java.util.Locale.US, "%02d", hour)}:00",
            hourLabel = hourStr,
            temperature = 14.0 + (i % 6) * 1.0 + tempOffset,
            precipitationProbability = (precipProbBase + (i % 4) * 5).coerceIn(0, 100),
            precipitationAmount = (precipMmBase + (i % 3) * 0.4).coerceAtLeast(0.0),
            weatherCode = if (precipProbBase >= 40) 61 else 1,
            windSpeed = 12.0 + (i % 5),
            windGusts = 22.0 + (i % 5),
            humidity = 62 + (i % 10),
            isDay = hour in 7..20
        )
    }

    private fun buildModelReport(
        source: WeatherSource,
        hourCount: Int = 28,
        tempOffset: Double = 0.0,
        todayMaxTemp: Double = 20.0,
        todayPrecipMm: Double = 1.0,
        todayPrecipProb: Int = 25,
        precipMmBase: Double = 0.2,
        precipProbBase: Int = 20
    ): MeruWeatherReport {
        val hourly = buildHourlySeries(
            count = hourCount,
            tempOffset = tempOffset,
            precipMmBase = precipMmBase,
            precipProbBase = precipProbBase
        )
        return MeruWeatherReport(
            cityName = "Méru",
            activeSource = source,
            lastUpdated = "12:00",
            current = CurrentConditions(
                temperature = hourly.firstOrNull()?.temperature ?: 15.0,
                apparentTemperature = 14.5,
                humidity = 65,
                windSpeed = 12.0,
                windGusts = 22.0,
                windDirection = 220,
                precipitation = precipMmBase,
                weatherCode = 2,
                surfacePressure = 1016.0,
                isDay = true,
                timeFormatted = "12:00"
            ),
            hourly = hourly,
            daily = listOf(
                DailyForecast(
                    dateLabel = "15 juin",
                    dayOfWeek = "Lun.",
                    tempMax = todayMaxTemp,
                    tempMin = todayMaxTemp - 8.0,
                    precipitationProbability = todayPrecipProb,
                    precipitationSum = todayPrecipMm,
                    windSpeedMax = 18.0,
                    windGustsMax = 30.0,
                    weatherCode = 2,
                    sunrise = "05:50",
                    sunset = "21:55",
                    uvIndexMax = 6.0
                )
            ),
            airQuality = AirQuality.fromEaqi(18),
            alerts = emptyList(),
            generalVigilance = VigilanceLevel.VERT
        )
    }

    // =========================================================================
    // 1. MULTI-MODEL 25H ENVELOPE & SPAGHETTI CURVES COMPUTATION
    // =========================================================================

    @Test
    fun compute_populates25hEnvelopeAndSpaghettiCurvesAcross3Models() {
        val arome = buildModelReport(
            source = WeatherSource.AROME_HD,
            hourCount = 28,
            tempOffset = 0.0,
            todayMaxTemp = 20.0,
            todayPrecipMm = 1.0,
            todayPrecipProb = 30,
            precipMmBase = 0.2,
            precipProbBase = 20
        )
        val best = buildModelReport(
            source = WeatherSource.BEST_MATCH,
            hourCount = 28,
            tempOffset = 1.5,
            todayMaxTemp = 21.0,
            todayPrecipMm = 2.0,
            todayPrecipProb = 45,
            precipMmBase = 0.8,
            precipProbBase = 40
        )
        val ecmwf = buildModelReport(
            source = WeatherSource.ECMWF,
            hourCount = 28,
            tempOffset = -1.5,
            todayMaxTemp = 19.0,
            todayPrecipMm = 0.4,
            todayPrecipProb = 15,
            precipMmBase = 0.0,
            precipProbBase = 10
        )

        val summary = ModelConsensusSummary.compute(
            cityId = "meru",
            reports = mapOf(
                WeatherSource.AROME_HD to arome,
                WeatherSource.BEST_MATCH to best,
                WeatherSource.ECMWF to ecmwf
            )
        )

        assertEquals(3, summary.entries.size)
        assertEquals(25, summary.hourlyEnvelope.size)
        assertEquals(3, summary.modelHourlyCurves.size)
        assertEquals(
            listOf(WeatherSource.AROME_HD, WeatherSource.BEST_MATCH, WeatherSource.ECMWF),
            summary.modelHourlyCurves.map { it.source }
        )
        summary.modelHourlyCurves.forEach { curve ->
            assertEquals(25, curve.temps24h.size)
            assertEquals(25, curve.precipMm24h.size)
            assertEquals(25, curve.precipProb24h.size)
        }

        val pt0 = summary.hourlyEnvelope[0]
        assertEquals("00h", pt0.hourLabel)
        assertEquals(12.5, pt0.minTemp, 1e-6)
        assertEquals(15.5, pt0.maxTemp, 1e-6)
        assertEquals(14.0, pt0.meanTemp, 1e-6)
        assertEquals(0.0, pt0.minPrecipMm, 1e-6)
        assertEquals(0.8, pt0.maxPrecipMm, 1e-6)
        assertEquals(10, pt0.minPrecipProb)
        assertEquals(40, pt0.maxPrecipProb)

        val pt24 = summary.hourlyEnvelope[24]
        assertEquals("00h", pt24.hourLabel)
        assertEquals(12.5, pt24.minTemp, 1e-6)
        assertEquals(15.5, pt24.maxTemp, 1e-6)
    }

    @Test
    fun compute_alignsToShortestHourlySeriesAndHandlesSingleModel() {
        val arome = buildModelReport(source = WeatherSource.AROME_HD, hourCount = 12)
        val ecmwf = buildModelReport(source = WeatherSource.ECMWF, hourCount = 25, tempOffset = 2.0)

        val aligned = ModelConsensusSummary.compute(
            cityId = "meru",
            reports = mapOf(WeatherSource.AROME_HD to arome, WeatherSource.ECMWF to ecmwf)
        )
        assertEquals(12, aligned.hourlyEnvelope.size)
        assertEquals(2, aligned.modelHourlyCurves.size)
        assertEquals(12, aligned.modelHourlyCurves[0].temps24h.size)
        assertEquals(12, aligned.modelHourlyCurves[1].temps24h.size)

        val single = ModelConsensusSummary.compute(
            cityId = "meru",
            reports = mapOf(WeatherSource.AROME_HD to arome)
        )
        assertTrue(single.hourlyEnvelope.isEmpty())
        assertTrue(single.modelHourlyCurves.isEmpty())
        AppStrings.currentLanguage = AppLanguage.FRENCH
        assertEquals("Modèle unique", single.localizedConfidenceHeadline(isExpert = false))
        AppStrings.currentLanguage = AppLanguage.ENGLISH
        assertEquals("Single model", single.localizedConfidenceHeadline(isExpert = true))
    }

    // =========================================================================
    // 2. LOCALIZED CONFIDENCE HEADLINE (FR/EN x SIMPLE/EXPERT x ALL TIERS)
    // =========================================================================

    private fun stubEntries(): List<ModelComparisonEntry> = listOf(
        ModelComparisonEntry(WeatherSource.AROME_HD, 18.0, 11.0, 20.0, 1.0, 20, 25.0, 1, true),
        ModelComparisonEntry(WeatherSource.BEST_MATCH, 18.5, 11.5, 20.5, 1.2, 25, 26.0, 2, true),
        ModelComparisonEntry(WeatherSource.ECMWF, 17.8, 10.8, 19.8, 0.8, 18, 24.0, 1, true)
    )

    @Test
    fun localizedConfidenceHeadline_unanimous_frAndEn_simpleAndExpert() {
        val summary = ModelConsensusSummary(
            cityId = "meru",
            entries = stubEntries(),
            consensusScore = 91,
            consensusLabel = "Consensus élevé",
            tempSpreadC = 0.6,
            rainSpreadMm = 0.2,
            probSpreadPercent = 5
        )

        AppStrings.currentLanguage = AppLanguage.FRENCH
        assertEquals(
            "Fiabilité 91 % — modèles unanimes",
            summary.localizedConfidenceHeadline(isExpert = false)
        )
        val frExpert = summary.localizedConfidenceHeadline(isExpert = true)
        assertTrue(frExpert.startsWith("Fiabilité 91 % — modèles unanimes"))
        assertTrue(frExpert.contains("±0,6 °C"))
        assertTrue(frExpert.contains("±0,2 mm"))

        AppStrings.currentLanguage = AppLanguage.ENGLISH
        assertEquals(
            "Confidence 91% — models agree",
            summary.localizedConfidenceHeadline(isExpert = false)
        )
        val enExpert = summary.localizedConfidenceHeadline(isExpert = true)
        assertTrue(enExpert.startsWith("Confidence 91% — models agree"))
        assertTrue(enExpert.contains("±0.6°C"))
        assertTrue(enExpert.contains("±0.2 mm"))
    }

    @Test
    fun localizedConfidenceHeadline_moderateRainVsTemp_frAndEn_simpleAndExpert() {
        val rainModerate = ModelConsensusSummary(
            cityId = "meru",
            entries = stubEntries(),
            consensusScore = 74,
            consensusLabel = "Consensus modéré",
            tempSpreadC = 0.5,
            rainSpreadMm = 4.2,
            probSpreadPercent = 30
        )
        val tempModerate = ModelConsensusSummary(
            cityId = "meru",
            entries = stubEntries(),
            consensusScore = 72,
            consensusLabel = "Consensus modéré",
            tempSpreadC = 3.1,
            rainSpreadMm = 0.2,
            probSpreadPercent = 5
        )

        AppStrings.currentLanguage = AppLanguage.FRENCH
        assertEquals(
            "Fiabilité 74 % — léger écart sur la pluie",
            rainModerate.localizedConfidenceHeadline(isExpert = false)
        )
        assertTrue(rainModerate.localizedConfidenceHeadline(isExpert = true).contains("±4,2 mm"))
        assertEquals(
            "Fiabilité 72 % — léger écart sur la température",
            tempModerate.localizedConfidenceHeadline(isExpert = false)
        )
        assertTrue(tempModerate.localizedConfidenceHeadline(isExpert = true).contains("±3,1 °C"))

        AppStrings.currentLanguage = AppLanguage.ENGLISH
        assertEquals(
            "Confidence 74% — slight rain spread",
            rainModerate.localizedConfidenceHeadline(isExpert = false)
        )
        assertTrue(rainModerate.localizedConfidenceHeadline(isExpert = true).contains("±4.2 mm"))
        assertEquals(
            "Confidence 72% — slight temperature spread",
            tempModerate.localizedConfidenceHeadline(isExpert = false)
        )
        assertTrue(tempModerate.localizedConfidenceHeadline(isExpert = true).contains("±3.1°C"))
    }

    @Test
    fun localizedConfidenceHeadline_divergentRainVsTemp_frAndEn_simpleAndExpert() {
        val rainDivergent = ModelConsensusSummary(
            cityId = "meru",
            entries = stubEntries(),
            consensusScore = 48,
            consensusLabel = "Modèles divergents",
            tempSpreadC = 1.0,
            rainSpreadMm = 11.5,
            probSpreadPercent = 65
        )
        val tempDivergent = ModelConsensusSummary(
            cityId = "meru",
            entries = stubEntries(),
            consensusScore = 45,
            consensusLabel = "Modèles divergents",
            tempSpreadC = 5.4,
            rainSpreadMm = 0.3,
            probSpreadPercent = 5
        )

        AppStrings.currentLanguage = AppLanguage.FRENCH
        assertEquals(
            "Incertain (48 %) — forte divergence sur la pluie",
            rainDivergent.localizedConfidenceHeadline(isExpert = false)
        )
        assertTrue(rainDivergent.localizedConfidenceHeadline(isExpert = true).contains("±11,5 mm"))
        assertEquals(
            "Incertain (45 %) — forte divergence sur la température",
            tempDivergent.localizedConfidenceHeadline(isExpert = false)
        )
        assertTrue(tempDivergent.localizedConfidenceHeadline(isExpert = true).contains("±5,4 °C"))

        AppStrings.currentLanguage = AppLanguage.ENGLISH
        assertEquals(
            "Uncertain (48%) — strong rain divergence",
            rainDivergent.localizedConfidenceHeadline(isExpert = false)
        )
        assertTrue(rainDivergent.localizedConfidenceHeadline(isExpert = true).contains("±11.5 mm"))
        assertEquals(
            "Uncertain (45%) — strong temperature divergence",
            tempDivergent.localizedConfidenceHeadline(isExpert = false)
        )
        assertTrue(tempDivergent.localizedConfidenceHeadline(isExpert = true).contains("±5.4°C"))
    }

    // =========================================================================
    // 3. CURVES MATH FOR ENVELOPE & SPAGHETTI PATHS
    // =========================================================================

    @Test
    fun weatherCurvesMath_envelopeBoundsAndPathBuilders_workCleanly() {
        val baseStats = CurveStatsSummary(
            minTemp = 12.0,
            maxTemp = 18.0,
            minHumidity = 50,
            maxHumidity = 80,
            maxPrecipProb = 60,
            totalRain = 3.0
        )
        val envelope = listOf(
            HourlyModelEnvelopePoint("00h", 9.0, 14.0, 11.5, 0.0, 1.2, 10, 40),
            HourlyModelEnvelopePoint("01h", 10.0, 22.0, 16.0, 0.2, 3.5, 20, 80),
            HourlyModelEnvelopePoint("02h", 11.0, 20.0, 15.5, 0.0, 0.5, 10, 30)
        )
        val bounds = WeatherCurvesMath.computeAxisBoundsWithEnvelope(baseStats, envelope)
        assertEquals(9.0, bounds.axisMinTemp, 1e-6)
        assertEquals(22.0, bounds.axisMaxTemp, 1e-6)

        val tempEnvPath = Path()
        assertTrue(
            WeatherCurvesMath.populateTempEnvelopePath(
                envelope = envelope,
                pointCount = 3,
                axis = bounds,
                padLeft = 40f,
                padTop = 20f,
                innerH = 120f,
                stepX = 50f,
                outPath = tempEnvPath
            )
        )
        assertFalse(tempEnvPath.isEmpty)

        val spagTempPath = Path()
        assertTrue(
            WeatherCurvesMath.populateTempSpaghettiPath(
                temps = listOf(10.0, 15.0, 18.0),
                pointCount = 3,
                axis = bounds,
                padLeft = 40f,
                padTop = 20f,
                innerH = 120f,
                stepX = 50f,
                outPath = spagTempPath
            )
        )
        assertFalse(spagTempPath.isEmpty)

        val precipEnvPath = Path()
        assertTrue(
            WeatherCurvesMath.populatePrecipEnvelopePath(
                envelope = envelope,
                pointCount = 3,
                padLeft = 40f,
                padTop = 20f,
                innerH = 120f,
                stepX = 50f,
                outPath = precipEnvPath
            )
        )
        assertFalse(precipEnvPath.isEmpty)

        val curve = ModelHourlyCurve(
            source = WeatherSource.AROME_HD,
            temps24h = listOf(10.0, 15.0, 18.0),
            precipMm24h = listOf(0.5, 2.0, 0.2),
            precipProb24h = listOf(20, 60, 15)
        )
        val spagPrecipPath = Path()
        assertTrue(
            WeatherCurvesMath.populatePrecipSpaghettiPath(
                curve = curve,
                envelope = envelope,
                pointCount = 3,
                padLeft = 40f,
                padTop = 20f,
                innerH = 120f,
                stepX = 50f,
                outPath = spagPrecipPath
            )
        )
        assertFalse(spagPrecipPath.isEmpty)

        // mm-only fallback when maxPrecipProb == 0 everywhere
        val mmOnlyEnvelope = listOf(
            HourlyModelEnvelopePoint("00h", 12.0, 14.0, 13.0, 0.0, 1.5, 0, 0),
            HourlyModelEnvelopePoint("01h", 13.0, 15.0, 14.0, 0.5, 4.0, 0, 0)
        )
        val mmOnlyPath = Path()
        assertTrue(
            WeatherCurvesMath.populatePrecipEnvelopePath(
                envelope = mmOnlyEnvelope,
                pointCount = 2,
                padLeft = 40f,
                padTop = 20f,
                innerH = 120f,
                stepX = 50f,
                outPath = mmOnlyPath
            )
        )
        assertFalse(mmOnlyPath.isEmpty)

        // Too few points returns false
        assertFalse(
            WeatherCurvesMath.populateTempEnvelopePath(
                envelope = envelope.take(1),
                pointCount = 1,
                axis = bounds,
                padLeft = 40f,
                padTop = 20f,
                innerH = 120f,
                stepX = 50f,
                outPath = tempEnvPath
            )
        )

        assertEquals("20–80% (0,2–3,5 mm)", WeatherCurvesMath.formatEnvelopePrecipRange(envelope[1], isEn = false))
        assertEquals("20–80% (0.2–3.5 mm)", WeatherCurvesMath.formatEnvelopePrecipRange(envelope[1], isEn = true))
    }

    // =========================================================================
    // 4. ROBOLECTRIC COMPOSE UI TESTS (WeatherCurvesCard & ModelSelectorBar)
    // =========================================================================

    @Test
    fun weatherCurvesCard_withoutComparison_showsCompareButtonAndTriggersCallback() {
        val report = buildModelReport(WeatherSource.AROME_HD)
        var compareClicks = 0

        composeTestRule.setContent {
            MyApplicationTheme(
                darkTheme = true,
                language = AppLanguage.FRENCH,
                terminologyMode = WeatherTerminologyMode.SIMPLE
            ) {
                WeatherCurvesCard(
                    hourly = report.hourly,
                    activeSource = WeatherSource.AROME_HD,
                    modelComparison = null,
                    isLoadingComparison = false,
                    onRequestCompare = { compareClicks++ }
                )
            }
        }

        composeTestRule.onNodeWithTag("curves_compare_models_button").assertIsDisplayed()
        composeTestRule.onNodeWithText("Comparer les modèles").assertIsDisplayed()
        composeTestRule.onNodeWithTag("curves_compare_models_button").performClick()
        composeTestRule.waitForIdle()
        assertEquals(1, compareClicks)
    }

    @Test
    fun weatherCurvesCard_loadingState_showsSpinnerBanner() {
        val report = buildModelReport(WeatherSource.AROME_HD)

        composeTestRule.setContent {
            MyApplicationTheme(
                darkTheme = false,
                language = AppLanguage.FRENCH,
                terminologyMode = WeatherTerminologyMode.SIMPLE
            ) {
                WeatherCurvesCard(
                    hourly = report.hourly,
                    activeSource = WeatherSource.AROME_HD,
                    modelComparison = null,
                    isLoadingComparison = true
                )
            }
        }

        composeTestRule.onNodeWithTag("curves_compare_loading").assertIsDisplayed()
    }

    @Test
    fun weatherCurvesCard_withComparison_rendersHeadlineToggleLegendAndScrubMinMax() {
        val arome = buildModelReport(
            source = WeatherSource.AROME_HD,
            tempOffset = 0.0,
            todayMaxTemp = 20.0,
            todayPrecipMm = 0.5,
            todayPrecipProb = 20,
            precipMmBase = 0.1,
            precipProbBase = 20
        )
        val best = buildModelReport(
            source = WeatherSource.BEST_MATCH,
            tempOffset = 2.0,
            todayMaxTemp = 21.0,
            todayPrecipMm = 5.5,
            todayPrecipProb = 65,
            precipMmBase = 1.4,
            precipProbBase = 65
        )
        val ecmwf = buildModelReport(
            source = WeatherSource.ECMWF,
            tempOffset = -1.0,
            todayMaxTemp = 19.5,
            todayPrecipMm = 1.0,
            todayPrecipProb = 25,
            precipMmBase = 0.3,
            precipProbBase = 25
        )
        val consensus = ModelConsensusSummary.compute(
            cityId = "meru",
            reports = mapOf(
                WeatherSource.AROME_HD to arome,
                WeatherSource.BEST_MATCH to best,
                WeatherSource.ECMWF to ecmwf
            )
        )

        composeTestRule.setContent {
            MyApplicationTheme(
                darkTheme = true,
                language = AppLanguage.FRENCH,
                terminologyMode = WeatherTerminologyMode.SIMPLE
            ) {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    WeatherCurvesCard(
                        hourly = arome.hourly,
                        activeSource = WeatherSource.AROME_HD,
                        timeTravelHourIndex = 3,
                        modelComparison = consensus
                    )
                }
            }
        }

        // Confidence banner & headline
        composeTestRule.onNodeWithTag("curves_confidence_banner").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("curves_confidence_headline")
            .assertTextContains(consensus.localizedConfidenceHeadline(isExpert = false))

        // Overlay active by default -> toggle, legend, tooltip range & magnetic bubble range all visible
        composeTestRule.onNodeWithTag("curves_models_overlay_toggle").assertIsDisplayed()
        composeTestRule.onNodeWithText("Modèles").assertIsDisplayed()
        composeTestRule.onNodeWithTag("curves_models_legend").assertIsDisplayed()
        composeTestRule.onNodeWithTag("curves_scrub_envelope_row").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("curves_magnetic_envelope_range").performScrollTo().assertIsDisplayed()

        // Switch across TEMPERATURE, PRECIPITATION, HUMIDITY
        composeTestRule.onNodeWithTag("curve_mode_temperature").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("curves_models_legend").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("curves_magnetic_envelope_range").performScrollTo().assertIsDisplayed()

        composeTestRule.onNodeWithTag("curve_mode_precipitation").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("curves_models_legend").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("curves_magnetic_envelope_range").performScrollTo().assertIsDisplayed()

        composeTestRule.onNodeWithTag("curve_mode_humidity").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("curves_models_legend").assertDoesNotExist()

        // Toggle overlay off and back on in COMBINED mode
        composeTestRule.onNodeWithTag("curve_mode_combined").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("curves_models_overlay_toggle").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("curves_models_legend").assertDoesNotExist()
        composeTestRule.onNodeWithTag("curves_scrub_envelope_row").assertDoesNotExist()

        composeTestRule.onNodeWithTag("curves_models_overlay_toggle").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("curves_models_legend").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun weatherCurvesCardAndModelSelectorBar_englishExpert_useConsistentConfidenceHeadline() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        WeatherPreferencesManager.setAppLanguage(ctx, AppLanguage.ENGLISH)
        AppStrings.currentLanguage = AppLanguage.ENGLISH
        WeatherPreferencesManager.setTerminologyMode(ctx, WeatherTerminologyMode.EXPERT)

        val arome = buildModelReport(WeatherSource.AROME_HD, todayMaxTemp = 20.0, todayPrecipMm = 0.5, todayPrecipProb = 20)
        val best = buildModelReport(WeatherSource.BEST_MATCH, tempOffset = 0.4, todayMaxTemp = 20.4, todayPrecipMm = 0.7, todayPrecipProb = 25)
        val ecmwf = buildModelReport(WeatherSource.ECMWF, tempOffset = -0.2, todayMaxTemp = 19.8, todayPrecipMm = 0.4, todayPrecipProb = 18)
        val consensus = ModelConsensusSummary.compute(
            cityId = "meru",
            reports = mapOf(
                WeatherSource.AROME_HD to arome,
                WeatherSource.BEST_MATCH to best,
                WeatherSource.ECMWF to ecmwf
            )
        )
        val expectedExpertHeadline = consensus.localizedConfidenceHeadline(isExpert = true)
        assertTrue(expectedExpertHeadline.contains("Confidence"))
        assertTrue(expectedExpertHeadline.contains("±"))

        composeTestRule.setContent {
            MyApplicationTheme(
                darkTheme = false,
                language = AppLanguage.ENGLISH,
                terminologyMode = WeatherTerminologyMode.EXPERT
            ) {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    ModelSelectorBar(
                        currentSource = WeatherSource.AROME_HD,
                        onSelectSource = {},
                        modelComparison = consensus
                    )
                    WeatherCurvesCard(
                        hourly = arome.hourly,
                        activeSource = WeatherSource.AROME_HD,
                        modelComparison = consensus
                    )
                }
            }
        }

        composeTestRule.onNodeWithTag("model_reliability_badge").assertIsDisplayed()
        composeTestRule.onNodeWithTag("curves_confidence_headline")
            .assertIsDisplayed()
            .assertTextContains(expectedExpertHeadline)
        composeTestRule.onNodeWithText("Envelope").assertIsDisplayed()

        // Open comparison drawer and verify it renders cleanly with consensus headline
        composeTestRule.onNodeWithTag("model_compare_button").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("model_comparison_drawer").assertIsDisplayed()
    }
}
