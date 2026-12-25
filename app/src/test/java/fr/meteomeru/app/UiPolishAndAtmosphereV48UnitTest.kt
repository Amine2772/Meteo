package fr.meteomeru.app

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import fr.meteomeru.app.data.model.WeatherSource
import fr.meteomeru.app.ui.components.AtmosphereAgslShader
import fr.meteomeru.app.ui.components.OutdoorActivityPlannerCard
import fr.meteomeru.app.ui.components.OutdoorActivityType
import fr.meteomeru.app.ui.components.WeatherAtmosphereScene
import fr.meteomeru.app.ui.components.WeatherCurvesCard
import fr.meteomeru.app.ui.components.createCrispCloudSprite
import fr.meteomeru.app.ui.components.createCrispSnowflakeSprite
import fr.meteomeru.app.ui.theme.MyApplicationTheme
import fr.meteomeru.app.ui.util.IosMotion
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
class UiPolishAndAtmosphereV48UnitTest {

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
    fun directionalTabTransition_respectsAnimateSizeParameter() {
        val animatedRight = IosMotion.directionalTabTransition(goingRight = true)
        val animatedLeft = IosMotion.directionalTabTransition(goingRight = false)
        val fixedRight = IosMotion.directionalTabTransition(goingRight = true, animateSize = false)
        val fixedLeft = IosMotion.directionalTabTransition(goingRight = false, animateSize = false)

        assertNotNull("Expected non-null sizeTransform when animateSize=true (right)", animatedRight.sizeTransform)
        assertTrue("Expected clipped SizeTransform to avoid text bleed", animatedRight.sizeTransform!!.clip)
        assertNotNull("Expected non-null sizeTransform when animateSize=true (left)", animatedLeft.sizeTransform)
        assertTrue("Expected clipped SizeTransform to avoid text bleed", animatedLeft.sizeTransform!!.clip)
        assertNull("Expected null sizeTransform when animateSize=false (right)", fixedRight.sizeTransform)
        assertNull("Expected null sizeTransform when animateSize=false (left)", fixedLeft.sizeTransform)
    }

    @Test
    fun outdoorActivityPlannerCard_switchesCleanlyBetweenGardeningAndRunning() {
        val report = createTestSampleReport(WeatherSource.AROME_HD)

        composeTestRule.setContent {
            MyApplicationTheme(
                darkTheme = true,
                language = AppLanguage.FRENCH,
                terminologyMode = WeatherTerminologyMode.SIMPLE
            ) {
                OutdoorActivityPlannerCard(
                    hourly = report.hourly,
                    current = report.current,
                    airQuality = report.airQuality,
                    todayForecast = report.daily.firstOrNull()
                )
            }
        }

        composeTestRule.onNodeWithTag("activity_chip_gardening").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText(OutdoorActivityType.GARDENING.localizedFullTitle()).assertIsDisplayed()

        composeTestRule.onNodeWithTag("activity_chip_running").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText(OutdoorActivityType.RUNNING.localizedFullTitle()).assertIsDisplayed()

        // Switch back rightwards to verify bidirectional animated frame transition
        composeTestRule.onNodeWithTag("activity_chip_gardening").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText(OutdoorActivityType.GARDENING.localizedFullTitle()).assertIsDisplayed()
    }

    @Test
    fun weatherCurvesCard_rendersLegendAndModeSelectorInNormalAndXlFontScale() {
        val report = createTestSampleReport(WeatherSource.AROME_HD)
        var activeFontScale by mutableFloatStateOf(1.0f)

        composeTestRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density = baseDensity.density, fontScale = activeFontScale)
            ) {
                MyApplicationTheme(
                    darkTheme = true,
                    language = AppLanguage.FRENCH,
                    terminologyMode = WeatherTerminologyMode.SIMPLE
                ) {
                    WeatherCurvesCard(
                        hourly = report.hourly,
                        activeSource = WeatherSource.AROME_HD
                    )
                }
            }
        }

        composeTestRule.onNodeWithTag("weather_curves_card").assertIsDisplayed()
        composeTestRule.onNodeWithText("Température (°C)").assertIsDisplayed()
        composeTestRule.onNodeWithText("Humidité (%)").assertIsDisplayed()
        composeTestRule.onNodeWithText("Pluie (%)").assertIsDisplayed()
        composeTestRule.onNodeWithTag("curve_mode_combined").assertIsDisplayed()
        composeTestRule.onNodeWithTag("curve_mode_temperature").assertIsDisplayed()
        composeTestRule.onNodeWithTag("curve_mode_humidity").assertIsDisplayed()
        composeTestRule.onNodeWithTag("curve_mode_precipitation").assertIsDisplayed()

        composeTestRule.onNodeWithTag("curve_mode_temperature").performClick()
        composeTestRule.waitForIdle()

        // Switch to XL fontScale (1.35f -> FlowRow legend branch)
        composeTestRule.runOnIdle { activeFontScale = 1.35f }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("weather_curves_card").assertIsDisplayed()
        composeTestRule.onNodeWithText("Température (°C)").assertIsDisplayed()
        composeTestRule.onNodeWithText("Humidité (%)").assertIsDisplayed()
        composeTestRule.onNodeWithText("Pluie (%)").assertIsDisplayed()
        composeTestRule.onNodeWithTag("curve_mode_combined").assertIsDisplayed()
        composeTestRule.onNodeWithTag("curve_mode_temperature").assertIsDisplayed()
        composeTestRule.onNodeWithTag("curve_mode_humidity").assertIsDisplayed()
        composeTestRule.onNodeWithTag("curve_mode_precipitation").assertIsDisplayed()
    }

    @Test
    fun atmosphereAgslShader_all11ScenesHaveDistinctVividPalettesAndFiniteBoundedParams() {
        val allScenes = WeatherAtmosphereScene.entries
        assertEquals("Expected all 11 atmospheric scenes", 11, allScenes.size)

        for (isLightTheme in listOf(false, true)) {
            val palettes = mutableSetOf<Triple<Color, Color, Color>>()
            for (scene in allScenes) {
                val isDay = scene != WeatherAtmosphereScene.CLEAR_NIGHT && scene != WeatherAtmosphereScene.CLOUDY_NIGHT
                val p = AtmosphereAgslShader.computeSceneShaderParams(
                    scene = scene,
                    isDay = isDay,
                    isLightTheme = isLightTheme
                )
                palettes.add(Triple(p.skyTop, p.skyMid, p.skyBot))

                val scalars = listOf(
                    "cloudCover" to p.cloudCover,
                    "cloudLow" to p.cloudLow,
                    "cloudMid" to p.cloudMid,
                    "cloudHigh" to p.cloudHigh,
                    "cloudDarkness" to p.cloudDarkness,
                    "fogDensity" to p.fogDensity,
                    "sunIntensity" to p.sunIntensity,
                    "isGoldenHour" to p.isGoldenHour,
                    "isNight" to p.isNight,
                    "isLightTheme" to p.isLightTheme,
                    "milkyWay" to p.milkyWay
                )
                for ((name, value) in scalars) {
                    assertTrue("$scene ($isLightTheme) $name must be finite, got $value", value.isFinite())
                    assertTrue("$scene ($isLightTheme) $name must be in [0, 1], got $value", value in 0f..1f)
                }

                val colors = listOf(p.skyTop, p.skyMid, p.skyBot, p.cloudLit, p.cloudShadow, p.sunColor)
                for (c in colors) {
                    assertTrue("Color channels must be finite in [0, 1]", c.red in 0f..1f && c.green in 0f..1f && c.blue in 0f..1f && c.alpha in 0f..1f)
                }
            }
            assertEquals(
                "All 11 scenes must produce distinct sky palettes (isLightTheme=$isLightTheme)",
                11,
                palettes.size
            )
        }

        val sunny = AtmosphereAgslShader.computeSceneShaderParams(
            scene = WeatherAtmosphereScene.SUNNY_DAY,
            isDay = true,
            isLightTheme = false
        )
        val clearNight = AtmosphereAgslShader.computeSceneShaderParams(
            scene = WeatherAtmosphereScene.CLEAR_NIGHT,
            isDay = false,
            isLightTheme = false
        )
        val overcast = AtmosphereAgslShader.computeSceneShaderParams(
            scene = WeatherAtmosphereScene.OVERCAST_DAY,
            isDay = true,
            isLightTheme = false
        )
        val golden = AtmosphereAgslShader.computeSceneShaderParams(
            scene = WeatherAtmosphereScene.GOLDEN_HOUR,
            isDay = true,
            isLightTheme = false
        )

        assertTrue(
            "SUNNY_DAY skyMid (${sunny.skyMid.luminance()}) must be clearly brighter than CLEAR_NIGHT (${clearNight.skyMid.luminance()})",
            sunny.skyMid.luminance() > clearNight.skyMid.luminance() + 0.12f
        )
        assertTrue(
            "SUNNY_DAY skyMid must be clearly bluer than OVERCAST_DAY",
            (sunny.skyMid.blue - sunny.skyMid.red) > (overcast.skyMid.blue - overcast.skyMid.red) + 0.25f
        )
        assertTrue(
            "SUNNY_DAY skyBot (${sunny.skyBot.luminance()}) must be brighter than OVERCAST_DAY (${overcast.skyBot.luminance()})",
            sunny.skyBot.luminance() > overcast.skyBot.luminance() + 0.12f
        )
        assertTrue(
            "GOLDEN_HOUR skyBot must have warm amber-orange dominance (red > blue)",
            golden.skyBot.red > golden.skyBot.blue + 0.35f
        )
        assertTrue("CLEAR_NIGHT must enable Milky Way in dark mode", clearNight.milkyWay >= 0.75f)
    }

    @Test
    fun crispAtmosphereSprites_returnValidNonEmptyBitmaps() {
        val snowflake = createCrispSnowflakeSprite(48)
        assertEquals(48, snowflake.width)
        assertEquals(48, snowflake.height)
        val snowBmp = snowflake.asAndroidBitmap()
        assertEquals(android.graphics.Bitmap.Config.ARGB_8888, snowBmp.config)
        assertTrue("Snowflake bitmap must be active and non-empty", !snowBmp.isRecycled && snowBmp.byteCount > 0)
        // Verify defensive size clamping [24..128]
        val clampedSmallSnow = createCrispSnowflakeSprite(8)
        assertEquals(24, clampedSmallSnow.width)
        assertEquals(24, clampedSmallSnow.height)

        val cloud = createCrispCloudSprite(96)
        assertEquals(96, cloud.width)
        assertEquals(96, cloud.height)
        val cloudBmp = cloud.asAndroidBitmap()
        assertEquals(android.graphics.Bitmap.Config.ARGB_8888, cloudBmp.config)
        assertTrue("Cloud bitmap must be active and non-empty", !cloudBmp.isRecycled && cloudBmp.byteCount > 0)
        val cloudPixels = IntArray(cloudBmp.width * cloudBmp.height)
        cloudBmp.getPixels(cloudPixels, 0, cloudBmp.width, 0, 0, cloudBmp.width, cloudBmp.height)
        val cloudVisibleCount = cloudPixels.count { (it ushr 24) > 32 }
        val topLeftAlpha = cloudBmp.getPixel(0, 0) ushr 24
        assertTrue("Cloud sprite must contain sculpted opaque pixels, got $cloudVisibleCount", cloudVisibleCount in 1500 until cloudPixels.size)
        assertEquals("Cloud sprite corner must be transparent (no rectangular edge clipping)", 0, topLeftAlpha)
    }
}
