package fr.meteomeru.app

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.data.model.CurrentConditions
import fr.meteomeru.app.data.model.DailyForecast
import fr.meteomeru.app.data.model.HourlyForecast
import fr.meteomeru.app.data.model.WeatherSource
import fr.meteomeru.app.ui.components.HomeComfortCard
import fr.meteomeru.app.ui.components.MetricsWindSection
import fr.meteomeru.app.ui.components.ModelSelectorBar
import fr.meteomeru.app.ui.components.WeatherHeroCard
import fr.meteomeru.app.ui.theme.LocalTerminologyMode
import fr.meteomeru.app.ui.theme.MyApplicationTheme
import fr.meteomeru.app.util.AppLanguage
import fr.meteomeru.app.util.AppStrings
import fr.meteomeru.app.util.WeatherPreferencesManager
import fr.meteomeru.app.util.WeatherTerminologyMode
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WeatherCoreComposeInstrumentedTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var previousLanguage: AppLanguage
    private lateinit var previousTerminology: WeatherTerminologyMode

    private val sampleCurrent = CurrentConditions(
        temperature = 18.4,
        apparentTemperature = 17.8,
        humidity = 58,
        windSpeed = 14.0,
        windGusts = 26.0,
        windDirection = 225,
        precipitation = 0.0,
        weatherCode = 1,
        surfacePressure = 1016.0,
        isDay = true,
        timeFormatted = "14:00",
        dewPoint = 10.0,
        visibilityMeters = 18000.0
    )

    private val sampleToday = DailyForecast(
        dateLabel = "12 mai",
        dayOfWeek = "Aujourd'hui",
        tempMax = 21.0,
        tempMin = 10.0,
        precipitationProbability = 10,
        precipitationSum = 0.0,
        windSpeedMax = 20.0,
        windGustsMax = 32.0,
        weatherCode = 1,
        sunrise = "06:15",
        sunset = "21:20",
        uvIndexMax = 5.0
    )

    private val sampleHourly = (0..12).map { idx ->
        HourlyForecast(
            hourLabel = "${(idx + 12) % 24}h",
            timeFormatted = "2026-05-12T${String.format("%02d", (idx + 12) % 24)}:00",
            temperature = 16.0 + (idx % 5),
            weatherCode = if (idx % 3 == 0) 2 else 1,
            precipitationProbability = if (idx == 4) 20 else 0,
            precipitationAmount = 0.0,
            windSpeed = 12.0 + idx,
            windGusts = 20.0 + idx,
            windDirection = 225,
            humidity = 55 + (idx % 10),
            isDay = idx < 8,
            surfacePressure = 1016.0,
            dewPoint = 9.5
        )
    }

    @Before
    fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        WeatherPreferencesManager.init(ctx)
        previousLanguage = WeatherPreferencesManager.languageFlow.value
        previousTerminology = WeatherPreferencesManager.terminologyModeFlow.value
        setLocaleAndMode(AppLanguage.FRENCH, WeatherTerminologyMode.SIMPLE)
    }

    @After
    fun tearDown() {
        setLocaleAndMode(previousLanguage, previousTerminology)
    }

    private fun setLocaleAndMode(language: AppLanguage, mode: WeatherTerminologyMode) {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        WeatherPreferencesManager.setAppLanguage(ctx, language)
        AppStrings.currentLanguage = language
        WeatherPreferencesManager.setTerminologyMode(ctx, mode)
    }

    @Test
    fun weatherHeroCard_rendersInFrenchSimpleAndEnglishExpert() {
        setLocaleAndMode(AppLanguage.FRENCH, WeatherTerminologyMode.SIMPLE)
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true) {
                CompositionLocalProvider(LocalTerminologyMode provides WeatherTerminologyMode.SIMPLE) {
                    WeatherHeroCard(
                        current = sampleCurrent,
                        todayForecast = sampleToday,
                        activeSource = WeatherSource.AROME_HD,
                        lastUpdated = "14:00",
                        city = CityLocation.MERU
                    )
                }
            }
        }
        composeTestRule.onNodeWithTag("weather_hero_card").assertIsDisplayed()
        composeTestRule.onNodeWithText("Méru", substring = true).assertIsDisplayed()
    }

    @Test
    fun weatherHeroCard_englishExpert_displaysCardAndCity() {
        setLocaleAndMode(AppLanguage.ENGLISH, WeatherTerminologyMode.EXPERT)
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                CompositionLocalProvider(LocalTerminologyMode provides WeatherTerminologyMode.EXPERT) {
                    WeatherHeroCard(
                        current = sampleCurrent,
                        todayForecast = sampleToday,
                        activeSource = WeatherSource.ECMWF,
                        lastUpdated = "14:00",
                        city = CityLocation.MERU
                    )
                }
            }
        }
        composeTestRule.onNodeWithTag("weather_hero_card").assertIsDisplayed()
        composeTestRule.onNodeWithText("Méru", substring = true).assertIsDisplayed()
    }

    @Test
    fun modelSelectorBar_simpleStartsCollapsed_andExpandsOnTap() {
        setLocaleAndMode(AppLanguage.FRENCH, WeatherTerminologyMode.SIMPLE)
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true) {
                CompositionLocalProvider(LocalTerminologyMode provides WeatherTerminologyMode.SIMPLE) {
                    ModelSelectorBar(
                        currentSource = WeatherSource.AROME_HD,
                        onSelectSource = {},
                        cityName = "Méru"
                    )
                }
            }
        }
        composeTestRule.onNodeWithTag("model_selector_bar").assertIsDisplayed()
        composeTestRule.onNodeWithTag("model_selector_compact_toggle").assertIsDisplayed()
        composeTestRule.onNodeWithText("Source auto", substring = true).assertIsDisplayed()

        composeTestRule.onNodeWithTag("model_selector_compact_toggle").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("AROME", substring = true).assertIsDisplayed()
    }

    @Test
    fun modelSelectorBar_englishExpert_rendersExpanded() {
        setLocaleAndMode(AppLanguage.ENGLISH, WeatherTerminologyMode.EXPERT)
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true) {
                CompositionLocalProvider(LocalTerminologyMode provides WeatherTerminologyMode.EXPERT) {
                    ModelSelectorBar(
                        currentSource = WeatherSource.ECMWF,
                        onSelectSource = {},
                        cityName = "Méru"
                    )
                }
            }
        }
        composeTestRule.onNodeWithTag("model_selector_bar").assertIsDisplayed()
        composeTestRule.onNodeWithTag("model_selector_compact_toggle").assertDoesNotExist()
    }

    @Test
    fun metricsWindSection_rendersFrenchAndEnglishTitles() {
        setLocaleAndMode(AppLanguage.FRENCH, WeatherTerminologyMode.SIMPLE)
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true) {
                CompositionLocalProvider(LocalTerminologyMode provides WeatherTerminologyMode.SIMPLE) {
                    MetricsWindSection(
                        current = sampleCurrent,
                        hourly = sampleHourly,
                        activeSource = WeatherSource.AROME_HD
                    )
                }
            }
        }
        composeTestRule.onNodeWithTag("metrics_grid").assertIsDisplayed()
        composeTestRule.onNodeWithText("Indicateurs Météo & Atmosphère").assertIsDisplayed()
    }

    @Test
    fun metricsWindSection_englishExpert_rendersLocalizedTitle() {
        setLocaleAndMode(AppLanguage.ENGLISH, WeatherTerminologyMode.EXPERT)
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                CompositionLocalProvider(LocalTerminologyMode provides WeatherTerminologyMode.EXPERT) {
                    MetricsWindSection(
                        current = sampleCurrent,
                        hourly = sampleHourly,
                        activeSource = WeatherSource.AROME_HD
                    )
                }
            }
        }
        composeTestRule.onNodeWithTag("metrics_grid").assertIsDisplayed()
        composeTestRule.onNodeWithText("Weather & Atmosphere Metrics").assertIsDisplayed()
    }

    @Test
    fun homeComfortCard_frenchSimpleAndExpert_parity() {
        setLocaleAndMode(AppLanguage.FRENCH, WeatherTerminologyMode.SIMPLE)
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true) {
                CompositionLocalProvider(LocalTerminologyMode provides WeatherTerminologyMode.SIMPLE) {
                    HomeComfortCard(current = sampleCurrent, hourly = sampleHourly)
                }
            }
        }
        composeTestRule.onNodeWithTag("home_comfort_card").assertIsDisplayed()
        composeTestRule.onNodeWithText("Aération & confort maison").assertIsDisplayed()
    }

    @Test
    fun homeComfortCard_frenchExpert_displaysExpertTitle() {
        setLocaleAndMode(AppLanguage.FRENCH, WeatherTerminologyMode.EXPERT)
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true) {
                CompositionLocalProvider(LocalTerminologyMode provides WeatherTerminologyMode.EXPERT) {
                    HomeComfortCard(current = sampleCurrent, hourly = sampleHourly)
                }
            }
        }
        composeTestRule.onNodeWithTag("home_comfort_card").assertIsDisplayed()
        composeTestRule.onNodeWithText("Habitat, Aération & Toiture").assertIsDisplayed()
    }

    @Test
    fun homeComfortCard_englishSimple_displaysSimpleTitle() {
        setLocaleAndMode(AppLanguage.ENGLISH, WeatherTerminologyMode.SIMPLE)
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                CompositionLocalProvider(LocalTerminologyMode provides WeatherTerminologyMode.SIMPLE) {
                    HomeComfortCard(current = sampleCurrent, hourly = sampleHourly)
                }
            }
        }
        composeTestRule.onNodeWithTag("home_comfort_card").assertIsDisplayed()
        composeTestRule.onNodeWithText("Home Ventilation & Comfort").assertIsDisplayed()
    }

    @Test
    fun homeComfortCard_englishExpert_displaysExpertTitle() {
        setLocaleAndMode(AppLanguage.ENGLISH, WeatherTerminologyMode.EXPERT)
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true) {
                CompositionLocalProvider(LocalTerminologyMode provides WeatherTerminologyMode.EXPERT) {
                    HomeComfortCard(current = sampleCurrent, hourly = sampleHourly)
                }
            }
        }
        composeTestRule.onNodeWithTag("home_comfort_card").assertIsDisplayed()
        composeTestRule.onNodeWithText("Home, Ventilation & Roof").assertIsDisplayed()
    }
}
