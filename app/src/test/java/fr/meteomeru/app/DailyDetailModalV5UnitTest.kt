package fr.meteomeru.app

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import fr.meteomeru.app.data.api.ClimateArchiveService
import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.data.model.DailyForecast
import fr.meteomeru.app.data.model.HourlyForecast
import fr.meteomeru.app.ui.components.DailyDetailHelpers
import fr.meteomeru.app.ui.components.DailyDetailModal
import fr.meteomeru.app.ui.components.DailyForecastSection
import fr.meteomeru.app.ui.theme.MyApplicationTheme
import fr.meteomeru.app.util.AppLanguage
import fr.meteomeru.app.util.AppStrings
import fr.meteomeru.app.util.WeatherPreferencesManager
import fr.meteomeru.app.util.WeatherTerminologyMode
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DailyDetailModalV5UnitTest {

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

    private fun sampleHourly(): List<HourlyForecast> = listOf(
        HourlyForecast(
            hourLabel = "08h", timeFormatted = "08:00", temperature = 8.0,
            weatherCode = 3, precipitationProbability = 20, precipitationAmount = 0.0,
            windSpeed = 12.0, windGusts = 22.0, humidity = 80, surfacePressure = 1015.0, isDay = true
        ),
        HourlyForecast(
            hourLabel = "11h", timeFormatted = "11:00", temperature = 11.0,
            weatherCode = 61, precipitationProbability = 70, precipitationAmount = 2.4,
            windSpeed = 18.0, windGusts = 34.0, humidity = 76, surfacePressure = 1013.0, isDay = true
        ),
        HourlyForecast(
            hourLabel = "14h", timeFormatted = "14:00", temperature = 14.0,
            weatherCode = 2, precipitationProbability = 30, precipitationAmount = 0.2,
            windSpeed = 20.0, windGusts = 38.0, humidity = 66, surfacePressure = 1012.0, isDay = true
        ),
        HourlyForecast(
            hourLabel = "17h", timeFormatted = "17:00", temperature = 12.0,
            weatherCode = 1, precipitationProbability = 10, precipitationAmount = 0.0,
            windSpeed = 14.0, windGusts = 26.0, humidity = 68, surfacePressure = 1014.0, isDay = true
        )
    )

    private fun sampleDaily(
        dateLabel: String = "15 janv.",
        hourly: List<HourlyForecast> = sampleHourly(),
        isUvMaxAvailable: Boolean = true
    ): DailyForecast = DailyForecast(
        dateLabel = dateLabel,
        dayOfWeek = "Jeudi",
        tempMax = 14.0,
        tempMin = 6.0,
        precipitationProbability = 70,
        precipitationSum = 2.6,
        windSpeedMax = 20.0,
        windGustsMax = 38.0,
        weatherCode = 61,
        sunrise = "08:30",
        sunset = "17:15",
        uvIndexMax = 2.3,
        reliabilityPercent = 91,
        modelName = "AROME HD",
        hourlyBreakdown = hourly,
        isUvMaxAvailable = isUvMaxAvailable
    )

    @Test
    fun resolveMonthAndDay_parsesFrenchAndEnglishFormats() {
        assertEquals(11 to 27, DailyDetailHelpers.resolveMonthAndDay("27 déc.", 0))
        assertEquals(0 to 15, DailyDetailHelpers.resolveMonthAndDay("15 janv.", 0))
        assertEquals(7 to 5, DailyDetailHelpers.resolveMonthAndDay("Aug 5", 0))
        assertEquals(11 to 27, DailyDetailHelpers.resolveMonthAndDay("27/12", 0))
        assertEquals(11 to 27, DailyDetailHelpers.resolveMonthAndDay("2026-12-27", 0))
    }

    @Test
    fun computeSeasonalDeviation_calculatesDeltaForMeruAndNullOutsideZone() {
        val forecast = sampleDaily(dateLabel = "15 janv.")
        val normal = ClimateArchiveService.computeDailyNormalMeanTemp(CityLocation.MERU, 0, 15)
        val info = DailyDetailHelpers.computeSeasonalDeviation(forecast, CityLocation.MERU, dayIndex = 0)
        assertNotNull(info)
        val expectedMean = (forecast.tempMin + forecast.tempMax) / 2.0
        assertEquals(expectedMean - normal, info!!.deltaC, 0.11)

        val foreignCity = CityLocation(
            id = "int_tokyo",
            name = "Tokyo",
            postalCode = "100-0001",
            department = "Tokyo",
            region = "Kanto",
            latitude = 35.68,
            longitude = 139.69
        )
        assertNull(DailyDetailHelpers.computeSeasonalDeviation(forecast, foreignCity, dayIndex = 0))
        assertNull(DailyDetailHelpers.computeSeasonalDeviation(forecast, null, dayIndex = 0))
    }

    @Test
    fun computeDaylightDuration_handlesNormalAndPolar() {
        val normal = DailyDetailHelpers.computeDaylightDuration("08:30", "17:15")
        assertNotNull(normal)
        assertEquals(8, normal!!.hours)
        assertEquals(45, normal.minutes)
        assertEquals(525, normal.totalMinutes)
        assertEquals("8h 45", DailyDetailHelpers.formatDaylightDuration(normal, isEn = false))
        assertEquals("8h 45m", DailyDetailHelpers.formatDaylightDuration(normal, isEn = true))

        val polar = DailyDetailHelpers.computeDaylightDuration("00:00", "00:00")
        assertNotNull(polar)
        assertTrue(polar!!.isPolar)
        assertEquals("Jour / nuit polaire", DailyDetailHelpers.formatDaylightDuration(polar, isEn = false))
        assertEquals("Polar day / night", DailyDetailHelpers.formatDaylightDuration(polar, isEn = true))
    }

    @Test
    fun findRainPeak_identifiesPeakHourAndNullWhenDry() {
        val peak = DailyDetailHelpers.findRainPeak(sampleHourly())
        assertNotNull(peak)
        assertEquals("11h", peak!!.hourLabel)
        assertEquals(70, peak.probabilityPercent)
        assertEquals(2.4, peak.precipMm, 0.01)

        val dryHours = listOf(
            HourlyForecast(
                hourLabel = "12h", timeFormatted = "12:00", temperature = 18.0,
                weatherCode = 0, precipitationProbability = 0, precipitationAmount = 0.0,
                windSpeed = 5.0, windGusts = 10.0, humidity = 50, surfacePressure = 1020.0, isDay = true
            )
        )
        assertNull(DailyDetailHelpers.findRainPeak(dryHours))
    }

    @Test
    fun dailyDetailModal_frenchDark_displaysSectionsAndTriggersPreview3D() {
        var previewedIndex = -1
        var dismissed = false
        val forecast = sampleDaily(dateLabel = "15 janv.")

        composeTestRule.setContent {
            MyApplicationTheme(
                darkTheme = true,
                language = AppLanguage.FRENCH,
                terminologyMode = WeatherTerminologyMode.SIMPLE
            ) {
                DailyDetailModal(
                    forecast = forecast,
                    dayIndex = 2,
                    city = CityLocation.MERU,
                    onDismiss = { dismissed = true },
                    onPreviewDayIn3D = { _, idx -> previewedIndex = idx }
                )
            }
        }

        composeTestRule.onNodeWithTag("daily_detail_modal").assertIsDisplayed()
        composeTestRule.onNodeWithTag("daily_detail_hourly_curve").assertIsDisplayed()
        composeTestRule.onNodeWithTag("daily_detail_seasonal_deviation").assertIsDisplayed()
        composeTestRule.onNodeWithText("normale de saison", substring = true).assertIsDisplayed()
        composeTestRule.onNodeWithText("8h 45", substring = true).assertExists()

        composeTestRule.onNodeWithTag("daily_detail_preview_3d")
            .performScrollTo()
            .performClick()
        composeTestRule.waitForIdle()

        assertEquals(2, previewedIndex)
        assertTrue(dismissed)
    }

    @Test
    fun dailyDetailModal_englishLight_showsThreeSlotFallbackAndExpertNormal() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        WeatherPreferencesManager.setAppLanguage(ctx, AppLanguage.ENGLISH)
        AppStrings.currentLanguage = AppLanguage.ENGLISH
        WeatherPreferencesManager.setTerminologyMode(ctx, WeatherTerminologyMode.EXPERT)

        val forecast = sampleDaily(dateLabel = "15 Jan", hourly = emptyList(), isUvMaxAvailable = false)

        composeTestRule.setContent {
            MyApplicationTheme(
                darkTheme = false,
                language = AppLanguage.ENGLISH,
                terminologyMode = WeatherTerminologyMode.EXPERT
            ) {
                DailyDetailModal(
                    forecast = forecast,
                    dayIndex = 5,
                    city = CityLocation.MERU,
                    onDismiss = {},
                    onPreviewDayIn3D = { _, _ -> }
                )
            }
        }

        composeTestRule.onNodeWithTag("daily_detail_modal").assertIsDisplayed()
        composeTestRule.onNodeWithTag("daily_detail_3slot_curve").assertIsDisplayed()
        composeTestRule.onNodeWithText("1991–2020 normal", substring = true).assertIsDisplayed()
        composeTestRule.onNodeWithText("N/A", substring = true).assertExists()
        composeTestRule.onNodeWithText("Preview in 3D", substring = true).assertExists()
    }

    @Test
    @Config(sdk = [36], qualifiers = "w411dp-h915dp-xxhdpi")
    fun dailyForecastSection_expandsAndOpensFullDetailModal() {
        var previewedIndex = -1
        val daily = listOf(sampleDaily(dateLabel = "15 janv."))

        composeTestRule.setContent {
            MyApplicationTheme(
                darkTheme = true,
                language = AppLanguage.FRENCH,
                terminologyMode = WeatherTerminologyMode.SIMPLE
            ) {
                DailyForecastSection(
                    daily = daily,
                    cityName = "Méru",
                    city = CityLocation.MERU,
                    onPreviewDayIn3D = { _, idx -> previewedIndex = idx }
                )
            }
        }

        composeTestRule.onNodeWithTag("daily_row_0").performClick()
        composeTestRule.mainClock.advanceTimeBy(400L)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("daily_open_detail_0").performClick()
        composeTestRule.mainClock.advanceTimeBy(400L)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("daily_detail_modal").assertIsDisplayed()

        composeTestRule.onNodeWithTag("daily_detail_preview_3d")
            .performScrollTo()
            .performClick()
        composeTestRule.mainClock.advanceTimeBy(400L)
        composeTestRule.waitForIdle()
        assertEquals(0, previewedIndex)
    }
}
