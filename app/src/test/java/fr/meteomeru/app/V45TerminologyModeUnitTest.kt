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
