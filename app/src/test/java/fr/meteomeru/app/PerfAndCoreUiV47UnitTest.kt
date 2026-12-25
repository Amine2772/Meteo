package fr.meteomeru.app

import android.content.Context
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.data.model.CurrentConditions
import fr.meteomeru.app.data.model.DailyForecast
import fr.meteomeru.app.data.model.HourlyForecast
import fr.meteomeru.app.data.model.WeatherSource
import fr.meteomeru.app.ui.components.DailyForecastSection
import fr.meteomeru.app.ui.components.TimeTravelWeatherHelper
import fr.meteomeru.app.ui.components.WeatherHeroCard
import fr.meteomeru.app.ui.components.WindCompassView
import fr.meteomeru.app.ui.theme.MyApplicationTheme
import fr.meteomeru.app.ui.util.LiquidGlassOpticalMath
import fr.meteomeru.app.util.AppLanguage
import fr.meteomeru.app.util.AppStrings
import fr.meteomeru.app.util.WeatherPreferencesManager
import fr.meteomeru.app.util.WeatherTerminologyMode
import org.junit.After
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
class PerfAndCoreUiV47UnitTest {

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
    fun timeTravel_clampsInheritedDewPointToAtMostTemperature() {
        val base = CurrentConditions(
            temperature = 14.0,
            apparentTemperature = 13.0,
            humidity = 80,
            windSpeed = 10.0,
            windGusts = 18.0,
            windDirection = 180,
            precipitation = 0.0,
            weatherCode = 2,
            surfacePressure = 1015.0,
            isDay = true,
            timeFormatted = "14:00",
            dewPoint = 11.0
        )
        val coldSlot = HourlyForecast(
            hourLabel = "04h",
            timeFormatted = "2026-01-10T04:00",
            temperature = 3.5,
            weatherCode = 2,
            precipitationProbability = 10,
            precipitationAmount = 0.0,
            windSpeed = 5.0,
            windGusts = 10.0,
            humidity = 85,
            surfacePressure = 1016.0,
            isDay = false,
            dewPoint = null
        )

        val projected = TimeTravelWeatherHelper.projectConditions(base, coldSlot)
        assertTrue(
            "Expected dewPoint (${projected.dewPoint}) <= temperature (${projected.temperature})",
            projected.dewPoint <= projected.temperature
        )
    }

    @Test
    fun liquidGlassOpticalMath_isLensIdleThresholds() {
        assertTrue(LiquidGlassOpticalMath.isLensIdle(0f, 0f))
        assertTrue(LiquidGlassOpticalMath.isLensIdle(0.005f, 0.02f))
        assertTrue(LiquidGlassOpticalMath.isLensIdle(Float.NaN, Float.POSITIVE_INFINITY))
        assertFalse(LiquidGlassOpticalMath.isLensIdle(0.02f, 0f))
        assertFalse(LiquidGlassOpticalMath.isLensIdle(0f, 0.1f))
        assertFalse(LiquidGlassOpticalMath.isLensIdle(0.5f, 2.0f))
    }

    @Test
    fun weatherHeroCard_simpleModeHidesRadiativeInversionJargon() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        WeatherPreferencesManager.setAppLanguage(ctx, AppLanguage.FRENCH)
        AppStrings.currentLanguage = AppLanguage.FRENCH
        WeatherPreferencesManager.setTerminologyMode(ctx, WeatherTerminologyMode.SIMPLE)

        val inversionConditions = CurrentConditions(
            temperature = 2.0,
            apparentTemperature = 1.0,
            plateauTemperature = 5.5,
            hasLivePlateauProbe = false,
            humidity = 94,
            windSpeed = 3.0,
            windGusts = 6.0,
            windDirection = 90,
            precipitation = 0.0,
            weatherCode = 45,
            surfacePressure = 1025.0,
            isDay = false,
            timeFormatted = "06:00",
            dewPoint = 1.5,
            visibilityMeters = 400.0
        )

        composeTestRule.setContent {
            MyApplicationTheme(
                darkTheme = true,
                language = AppLanguage.FRENCH,
                terminologyMode = WeatherTerminologyMode.SIMPLE
            ) {
                WeatherHeroCard(
                    current = inversionConditions,
                    todayForecast = null,
                    activeSource = WeatherSource.AROME_HD,
                    lastUpdated = "06:00",
                    city = CityLocation.MERU
                )
            }
        }

        composeTestRule.onNodeWithText("Inversion radiative", substring = true).assertDoesNotExist()
    }

    @Test
    fun dailyForecastAndWindCompass_formatHoursInEnglishWithoutFrenchH() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        WeatherPreferencesManager.setAppLanguage(ctx, AppLanguage.ENGLISH)
        AppStrings.currentLanguage = AppLanguage.ENGLISH

        val hourly = listOf(
            HourlyForecast(hourLabel = "10h", timeFormatted = "10:00", temperature = 12.0, weatherCode = 2, precipitationProbability = 10, precipitationAmount = 0.0, windSpeed = 8.0, windGusts = 15.0, humidity = 70, surfacePressure = 1016.0, isDay = true),
            HourlyForecast(hourLabel = "12h", timeFormatted = "12:00", temperature = 14.0, weatherCode = 2, precipitationProbability = 10, precipitationAmount = 0.0, windSpeed = 12.0, windGusts = 22.0, humidity = 65, surfacePressure = 1015.0, isDay = true),
            HourlyForecast(hourLabel = "14h", timeFormatted = "14:00", temperature = 15.0, weatherCode = 3, precipitationProbability = 20, precipitationAmount = 0.0, windSpeed = 18.0, windGusts = 35.0, humidity = 60, surfacePressure = 1014.0, isDay = true),
            HourlyForecast(hourLabel = "16h", timeFormatted = "16:00", temperature = 14.0, weatherCode = 3, precipitationProbability = 15, precipitationAmount = 0.0, windSpeed = 10.0, windGusts = 20.0, humidity = 65, surfacePressure = 1015.0, isDay = true)
        )
        val daily = listOf(
            DailyForecast(
                dayOfWeek = "Today",
                dateLabel = "10 Jan",
                weatherCode = 2,
                tempMax = 15.0,
                tempMin = 6.0,
                precipitationProbability = 20,
                precipitationSum = 0.0,
                windSpeedMax = 18.0,
                windGustsMax = 35.0,
                uvIndexMax = 2.0,
                sunrise = "08:30",
                sunset = "17:15",
                hourlyBreakdown = hourly
            )
        )

        composeTestRule.setContent {
            MyApplicationTheme(
                darkTheme = true,
                language = AppLanguage.ENGLISH,
                terminologyMode = WeatherTerminologyMode.SIMPLE
            ) {
                androidx.compose.foundation.layout.Column {
                    WindCompassView(
                        degrees = 225,
                        speedKmh = 14.0,
                        gustsKmh = 35.0,
                        hourly = hourly
                    )
                    DailyForecastSection(daily = daily, cityName = "Méru")
                }
            }
        }

        // Expand today's daily row to show hourly breakdown strip
        composeTestRule.onNodeWithText("Today").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("14h", substring = true).assertDoesNotExist()
        composeTestRule.onNodeWithText("10h", substring = true).assertDoesNotExist()
        composeTestRule.onAllNodesWithText("14:00", substring = true).assertCountEquals(2)
    }
}
