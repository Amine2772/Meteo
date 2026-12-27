package fr.meteomeru.app

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import fr.meteomeru.app.data.model.AirQuality
import fr.meteomeru.app.data.model.AppVersionInfo
import fr.meteomeru.app.data.model.CurrentConditions
import fr.meteomeru.app.ui.components.AirQualityMetricCard
import fr.meteomeru.app.ui.components.MetricsDewVisibilityRow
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
class V45TerminologyModeUnitTest {

    // Keep UnconfinedTestDispatcher-backed createComposeRule for synchronous Robolectric UI assertions.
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

    @Test
    fun terminologyMode_fromKeyDefaultsToSimpleAndPersistsExpert() {
        assertEquals(WeatherTerminologyMode.SIMPLE, WeatherTerminologyMode.fromKey(null))
        assertEquals(WeatherTerminologyMode.SIMPLE, WeatherTerminologyMode.fromKey("UNKNOWN"))
        assertEquals(WeatherTerminologyMode.SIMPLE, WeatherTerminologyMode.fromKey("SIMPLE"))
        assertEquals(WeatherTerminologyMode.EXPERT, WeatherTerminologyMode.fromKey("EXPERT"))

        val ctx = ApplicationProvider.getApplicationContext<Context>()
        WeatherPreferencesManager.setTerminologyMode(ctx, WeatherTerminologyMode.EXPERT)
        assertEquals(WeatherTerminologyMode.EXPERT, WeatherPreferencesManager.terminologyModeFlow.value)
        WeatherPreferencesManager.setTerminologyMode(ctx, WeatherTerminologyMode.SIMPLE)
        assertEquals(WeatherTerminologyMode.SIMPLE, WeatherPreferencesManager.terminologyModeFlow.value)
    }

    @Test
    fun terminologyMode_switchesLabelsLiveInMetricsAndAirQuality() {
        var activeMode by mutableStateOf(WeatherTerminologyMode.SIMPLE)
        val sampleCurrent = CurrentConditions(
            temperature = 10.0,
            apparentTemperature = 8.0,
            humidity = 72,
            windSpeed = 12.0,
            windGusts = 22.0,
            windDirection = 220,
            precipitation = 0.0,
            weatherCode = 2,
            surfacePressure = 1016.0,
            isDay = true,
            timeFormatted = "14:00",
            dewPoint = 5.0,
            visibilityMeters = 12000.0
        )
        val sampleAqi = AirQuality.fromEaqi(
            eaqi = 24,
            pm25 = 7.2,
            pm10 = 14.5,
            no2 = 12.0,
            o3 = 52.0,
            so2 = 2.0,
            uv = 3.0,
            isAvailable = true,
            isUvAvailable = true
        )

        composeTestRule.setContent {
            MyApplicationTheme(
                darkTheme = true,
                language = AppLanguage.FRENCH,
                terminologyMode = activeMode
            ) {
                androidx.compose.foundation.layout.Column {
                    MetricsDewVisibilityRow(current = sampleCurrent, hourly = emptyList())
                    AirQualityMetricCard(airQuality = sampleAqi, onOpenAirQualityDetails = {})
                }
            }
        }

        // SIMPLE mode (default)
        composeTestRule.onNodeWithText("Buée & Givre").assertIsDisplayed()
        composeTestRule.onNodeWithText("Qualité de l'Air").assertIsDisplayed()
        composeTestRule.onNodeWithText("Indice 24").assertIsDisplayed()
        composeTestRule.onNodeWithText("Part. fines").assertIsDisplayed()

        // Switch live to EXPERT mode
        composeTestRule.runOnIdle { activeMode = WeatherTerminologyMode.EXPERT }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Point de rosée").assertIsDisplayed()
        composeTestRule.onNodeWithText("Qualité de l'Air (AQI Européen)").assertIsDisplayed()
        composeTestRule.onNodeWithText("EAQI 24").assertIsDisplayed()
        composeTestRule.onNodeWithText("PM2.5").assertIsDisplayed()
    }

    @Test
    fun weatherShareHelper_dewPointSubLabelAdaptsToTerminologyModeFrAndEn() {
        val prevLang = AppStrings.currentLanguage
        try {
            AppStrings.currentLanguage = AppLanguage.FRENCH
            val frSimple = fr.meteomeru.app.util.WeatherShareHelper.formatDewPointSubLabel(
                dewPointC = 8.0,
                units = fr.meteomeru.app.util.WeatherUnits(),
                terminologyMode = WeatherTerminologyMode.SIMPLE
            )
            val frExpert = fr.meteomeru.app.util.WeatherShareHelper.formatDewPointSubLabel(
                dewPointC = 8.0,
                units = fr.meteomeru.app.util.WeatherUnits(),
                terminologyMode = WeatherTerminologyMode.EXPERT
            )
            assertTrue(frSimple.startsWith("Buée / rosée "))
            assertTrue(frExpert.startsWith("Point rosée "))

            AppStrings.currentLanguage = AppLanguage.ENGLISH
            val enSimple = fr.meteomeru.app.util.WeatherShareHelper.formatDewPointSubLabel(
                dewPointC = 8.0,
                units = fr.meteomeru.app.util.WeatherUnits(),
                terminologyMode = WeatherTerminologyMode.SIMPLE
            )
            val enExpert = fr.meteomeru.app.util.WeatherShareHelper.formatDewPointSubLabel(
                dewPointC = 8.0,
                units = fr.meteomeru.app.util.WeatherUnits(),
                terminologyMode = WeatherTerminologyMode.EXPERT
            )
            assertTrue(enSimple.startsWith("Mist / dew "))
            assertTrue(enExpert.startsWith("Dew point "))
        } finally {
            AppStrings.currentLanguage = prevLang
        }
    }

    @Test
    fun weatherShareHelper_buildShareCaptionAdaptsToTerminologyModeFrAndEn() {
        val sampleReport = fr.meteomeru.app.data.model.MeruWeatherReport(
            cityName = "Méru",
            department = "Oise (60)",
            current = CurrentConditions(
                temperature = 14.0,
                apparentTemperature = 13.0,
                humidity = 65,
                windSpeed = 12.0,
                windGusts = 20.0,
                windDirection = 200,
                precipitation = 0.0,
                weatherCode = 1,
                surfacePressure = 1018.0,
                isDay = true,
                timeFormatted = "14:00",
                dewPoint = 7.5
            ),
            hourly = emptyList(),
            daily = emptyList(),
            alerts = emptyList(),
            generalVigilance = fr.meteomeru.app.data.model.VigilanceLevel.VERT,
            airQuality = AirQuality.fromEaqi(
                eaqi = 24,
                pm25 = 7.2,
                pm10 = 14.5,
                no2 = 12.0,
                o3 = 52.0,
                so2 = 2.0,
                uv = 3.0,
                isAvailable = true,
                isUvAvailable = true
            ),
            lastUpdated = "14:00",
            activeSource = fr.meteomeru.app.data.model.WeatherSource.AROME_HD,
            isFromCache = false
        )
        val prevLang = AppStrings.currentLanguage
        try {
            AppStrings.currentLanguage = AppLanguage.FRENCH
            val frSimple = fr.meteomeru.app.util.WeatherShareHelper.buildShareCaption(
                city = fr.meteomeru.app.data.model.CityLocation.MERU,
                report = sampleReport,
                units = fr.meteomeru.app.util.WeatherUnits(),
                terminologyMode = WeatherTerminologyMode.SIMPLE
            )
            val frExpert = fr.meteomeru.app.util.WeatherShareHelper.buildShareCaption(
                city = fr.meteomeru.app.data.model.CityLocation.MERU,
                report = sampleReport,
                units = fr.meteomeru.app.util.WeatherUnits(),
                terminologyMode = WeatherTerminologyMode.EXPERT
            )
            assertTrue("FR SIMPLE must contain 'indice 24': $frSimple", frSimple.contains("indice 24"))
            assertFalse("FR SIMPLE must not leak 'EAQI': $frSimple", frSimple.contains("EAQI"))
            assertTrue("FR EXPERT must contain 'EAQI 24': $frExpert", frExpert.contains("EAQI 24"))

            AppStrings.currentLanguage = AppLanguage.ENGLISH
            val enSimple = fr.meteomeru.app.util.WeatherShareHelper.buildShareCaption(
                city = fr.meteomeru.app.data.model.CityLocation.MERU,
                report = sampleReport,
                units = fr.meteomeru.app.util.WeatherUnits(),
                terminologyMode = WeatherTerminologyMode.SIMPLE
            )
            val enExpert = fr.meteomeru.app.util.WeatherShareHelper.buildShareCaption(
                city = fr.meteomeru.app.data.model.CityLocation.MERU,
                report = sampleReport,
                units = fr.meteomeru.app.util.WeatherUnits(),
                terminologyMode = WeatherTerminologyMode.EXPERT
            )
            assertTrue("EN SIMPLE must contain 'index 24': $enSimple", enSimple.contains("index 24"))
            assertFalse("EN SIMPLE must not leak 'EAQI': $enSimple", enSimple.contains("EAQI"))
            assertTrue("EN EXPERT must contain 'EAQI 24': $enExpert", enExpert.contains("EAQI 24"))
        } finally {
            AppStrings.currentLanguage = prevLang
        }
    }

    @Test
    fun climateArchive_localizedNormalsSourceLabelAdaptsToTerminologyModeFrAndEn() {
        val archiveWithYear = fr.meteomeru.app.data.model.ClimateArchiveSummary(
            dayMonthLabel = "15 déc.",
            recordHighTemp = 12.0,
            recordHighYear = 2025,
            recordLowTemp = -1.0,
            recordLowYear = 2025,
            monthName = "décembre",
            monthRainAccumulatedMm = 45.0,
            monthRainNormalMm = 68.0,
            monthSunshineAccumulatedHours = 40.0,
            monthSunshineNormalHours = 55.0,
            normalsSourceLabel = "Référence ERA5 locale (2024)",
            monthIndex = 11
        )
        val archiveNoYear = archiveWithYear.copy(normalsSourceLabel = "Référence ERA5 locale")
        val prevLang = AppStrings.currentLanguage
        try {
            AppStrings.currentLanguage = AppLanguage.FRENCH
            assertEquals("Normales climatiques locales (2024)", archiveWithYear.localizedNormalsSourceLabel(isExpert = false))
            assertEquals("Référence ERA5 locale (2024)", archiveWithYear.localizedNormalsSourceLabel(isExpert = true))
            assertEquals("Normales climatiques locales", archiveNoYear.localizedNormalsSourceLabel(isExpert = false))
            assertEquals("Référence ERA5 locale", archiveNoYear.localizedNormalsSourceLabel(isExpert = true))

            AppStrings.currentLanguage = AppLanguage.ENGLISH
            assertEquals("Local climate normals (2024)", archiveWithYear.localizedNormalsSourceLabel(isExpert = false))
            assertEquals("Local ERA5 reference (2024)", archiveWithYear.localizedNormalsSourceLabel(isExpert = true))
            assertEquals("Local climate normals", archiveNoYear.localizedNormalsSourceLabel(isExpert = false))
            assertEquals("Local ERA5 reference", archiveNoYear.localizedNormalsSourceLabel(isExpert = true))
        } finally {
            AppStrings.currentLanguage = prevLang
        }
    }

    @Test
    fun nightSkyWindowScorer_usesDynamicRangeCanonicalHoursAndHidesBortleInSimple() {
        val tz = java.util.TimeZone.getTimeZone("Europe/Paris")
        val cal = java.util.Calendar.getInstance(tz).apply {
            set(2026, java.util.Calendar.JANUARY, 15, 18, 0, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }
        val nightStartMs = cal.timeInMillis
        val nightEndMs = nightStartMs + 9L * 3_600_000L
        val prevLang = AppStrings.currentLanguage
        try {
            AppStrings.currentLanguage = AppLanguage.FRENCH
            val (frScores, frSummary) = fr.meteomeru.app.ui.components.astro.NightSkyWindowScorer.buildPrimeNightWindowScores(
                city = fr.meteomeru.app.data.model.CityLocation.MERU,
                tz = tz,
                nightStartMs = nightStartMs,
                nightEndMs = nightEndMs,
                moonIlluminationPct = 10,
                hourSlotByHourOfDay = emptyMap()
            )
            assertTrue(frScores.first().hourLabel.endsWith("h"))
            assertTrue("FR summary must use dynamic first hour: $frSummary", frSummary.contains(frScores.first().hourLabel))
            assertTrue("FR summary must use dynamic last hour: $frSummary", frSummary.contains(frScores.last().hourLabel))
            assertFalse("FR summary must not hardcode 21h: $frSummary", frSummary.contains("21h"))

            AppStrings.currentLanguage = AppLanguage.ENGLISH
            val (enScores, enSummary) = fr.meteomeru.app.ui.components.astro.NightSkyWindowScorer.buildPrimeNightWindowScores(
                city = fr.meteomeru.app.data.model.CityLocation.MERU,
                tz = tz,
                nightStartMs = nightStartMs,
                nightEndMs = nightEndMs,
                moonIlluminationPct = 10,
                hourSlotByHourOfDay = emptyMap()
            )
            assertTrue("EN hourLabel must be canonical HH:00: ${enScores.first().hourLabel}", enScores.first().hourLabel.matches(Regex("\\d{2}:00")))
            assertTrue("EN summary must use dynamic first hour: $enSummary", enSummary.contains(enScores.first().hourLabel))
            assertTrue("EN summary must use dynamic last hour: $enSummary", enSummary.contains(enScores.last().hourLabel))
            assertFalse("EN summary must not hardcode 21:00: $enSummary", enSummary.contains("21:00"))

            val bortle8 = fr.meteomeru.app.ui.components.BortleProfile(
                bortleClass = 8,
                title = "Ville",
                sqm = "18.2",
                summary = "Ciel urbain",
                badgeColor = androidx.compose.ui.graphics.Color(0xFFEF4444),
                scorePenalty = 1.5,
                source = fr.meteomeru.app.ui.components.BortleSource.ESTIMATE
            )
            val simpleMilky = fr.meteomeru.app.ui.components.astro.NightSkyWindowScorer.evaluateMilkyWay(
                minOpacity = 10, avgOpacity = 15, bortle = bortle8,
                hasAstroNight = true, isMidnightSun = false, darkMoonlessMinutes = 180,
                moonIllum = 10, isCoreSeasonTonight = true, coreMaxAltDeg = 20,
                coreWindowLabel = "23:00 – 01:00", coreDirection = "Sud",
                archMaxAltDeg = 55, latitude = 48.8566, cityName = "Paris",
                isExpert = false
            )
            val expertMilky = fr.meteomeru.app.ui.components.astro.NightSkyWindowScorer.evaluateMilkyWay(
                minOpacity = 10, avgOpacity = 15, bortle = bortle8,
                hasAstroNight = true, isMidnightSun = false, darkMoonlessMinutes = 180,
                moonIllum = 10, isCoreSeasonTonight = true, coreMaxAltDeg = 20,
                coreWindowLabel = "23:00 – 01:00", coreDirection = "Sud",
                archMaxAltDeg = 55, latitude = 48.8566, cityName = "Paris",
                isExpert = true
            )
            assertFalse("SIMPLE must hide Bortle: ${simpleMilky.headline}", simpleMilky.headline.contains("Bortle"))
            assertFalse("SIMPLE must hide Bortle detail: ${simpleMilky.detail}", simpleMilky.detail.contains("Bortle"))
            assertTrue("EXPERT must show Bortle: ${expertMilky.headline}", expertMilky.headline.contains("Bortle 8"))
            assertTrue("EXPERT must show Bortle detail: ${expertMilky.detail}", expertMilky.detail.contains("Bortle"))
        } finally {
            AppStrings.currentLanguage = prevLang
        }
    }

    @Test
    fun appVersionInfo_matchesCurrentAndPreservesV450() {
        assertEquals(AppVersionInfo.currentVersionCode, AppVersionInfo.releaseHistory.size)
        val latest = AppVersionInfo.releaseHistory.first()
        assertEquals(AppVersionInfo.currentVersionName, latest.version)
        assertEquals(AppVersionInfo.currentVersionCode, latest.buildNumber)
        assertFalse(latest.titleEn.isNullOrBlank())

        val v450 = AppVersionInfo.releaseHistory.first { it.version == "4.5.0" }
        assertEquals(48, v450.buildNumber)
        assertTrue(v450.isMajor)
        assertTrue(v450.titleEn!!.contains("Simple & Expert Mode v4.5"))
    }
}
