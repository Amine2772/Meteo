package fr.meteomeru.app

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import fr.meteomeru.app.ui.previews.AirQualityDetailDialogExpertPreview
import fr.meteomeru.app.ui.previews.AirQualityDetailDialogSimplePreview
import fr.meteomeru.app.ui.previews.CityFavoritesDialogDarkPreview
import fr.meteomeru.app.ui.previews.ClimateArchiveCardExpertWidePreview
import fr.meteomeru.app.ui.previews.ClimateArchiveCardSimpleCollapsedPreview
import fr.meteomeru.app.ui.previews.DailyForecastSectionDarkEnXlPreview
import fr.meteomeru.app.ui.previews.ForestTrailsCardLightSimplePreview
import fr.meteomeru.app.ui.previews.HomeComfortCardLightSimplePreview
import fr.meteomeru.app.ui.previews.MetricsWindSectionExpertXlPreview
import fr.meteomeru.app.ui.previews.ModelSelectorBarSimplePreview
import fr.meteomeru.app.ui.previews.OutdoorActivityPlannerCardLightSimplePreview
import fr.meteomeru.app.ui.previews.PollenAllergyCardDarkSimplePreview
import fr.meteomeru.app.ui.previews.SettingsDialogDarkSimplePreview
import fr.meteomeru.app.ui.previews.ThermalInversionCardDarkSimplePreview
import fr.meteomeru.app.ui.previews.WeatherHeroCardDarkSimplePreview
import fr.meteomeru.app.ui.util.CardWeatherSurfaceMode
import fr.meteomeru.app.ui.util.CardWeatherSurfaceState
import fr.meteomeru.app.ui.util.LiquidLensRect
import fr.meteomeru.app.ui.util.LocalCardWeatherPhysicsPhaseState
import fr.meteomeru.app.ui.util.LocalCardWeatherSurfaceState
import fr.meteomeru.app.ui.util.liquidGlassOpticalLens
import fr.meteomeru.app.ui.util.weatherCardPhysicsOverlay
import fr.meteomeru.app.util.AppLanguage
import fr.meteomeru.app.util.AppStrings
import fr.meteomeru.app.util.WeatherPreferencesManager
import fr.meteomeru.app.util.WeatherTerminologyMode
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ModifierNodesAndPreviewsUnitTest {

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
    fun liquidGlassOpticalLensNode_idleActiveAndDisabled_renderCleanly() {
        var liftState by mutableFloatStateOf(0f)
        var velocityState by mutableFloatStateOf(0f)
        var darkState by mutableStateOf(true)
        var animAllowedState by mutableStateOf(true)

        composeTestRule.setContent {
            Box(
                modifier = Modifier
                    .size(width = 240.dp, height = 56.dp)
                    .liquidGlassOpticalLens(
                        lensRect = { LiquidLensRect(left = 8f, top = 4f, width = 96f, height = 48f) },
                        cornerRadius = 24.dp,
                        lift = { liftState },
                        velocitySlotsPerSec = { velocityState },
                        isDark = darkState,
                        animationsAllowed = animAllowedState
                    )
            )
        }
        composeTestRule.waitForIdle()

        // Active lift + drag velocity
        composeTestRule.runOnIdle {
            liftState = 0.85f
            velocityState = 4.2f
            darkState = false
        }
        composeTestRule.waitForIdle()

        // Disabled animations path
        composeTestRule.runOnIdle {
            animAllowedState = false
        }
        composeTestRule.waitForIdle()
    }

    @Test
    fun weatherCardPhysicsNode_allSurfaceModes_renderCleanly() {
        var modeState by mutableStateOf(CardWeatherSurfaceMode.NONE)
        var isDarkState by mutableStateOf(true)
        val phaseState = mutableFloatStateOf(0.15f)

        composeTestRule.setContent {
            val surface = CardWeatherSurfaceState(
                mode = modeState,
                intensity = 0.78f,
                windDrift = 0.45f,
                isDark = isDarkState,
                animationsAllowed = true
            )
            CompositionLocalProvider(
                LocalCardWeatherSurfaceState provides surface,
                LocalCardWeatherPhysicsPhaseState provides phaseState
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 280.dp, height = 120.dp)
                        .weatherCardPhysicsOverlay(cornerRadius = 22.dp)
                )
            }
        }
        composeTestRule.waitForIdle()

        for (mode in listOf(
            CardWeatherSurfaceMode.FROST_RIM,
            CardWeatherSurfaceMode.SNOW_CAP,
            CardWeatherSurfaceMode.RAIN_SPLASH,
            CardWeatherSurfaceMode.NONE
        )) {
            composeTestRule.runOnIdle {
                modeState = mode
                isDarkState = !isDarkState
                phaseState.floatValue = (phaseState.floatValue + 0.25f) % 1f
            }
            composeTestRule.waitForIdle()
        }
    }

    @Test
    fun preview_heroDarkSimple_rendersCleanly() {
        composeTestRule.setContent { WeatherHeroCardDarkSimplePreview() }
        composeTestRule.waitForIdle()
    }

    @Test
    fun preview_metricsExpertXl_rendersCleanly() {
        composeTestRule.setContent { MetricsWindSectionExpertXlPreview() }
        composeTestRule.waitForIdle()
    }

    @Test
    fun preview_modelSelectorSimple_rendersCleanly() {
        composeTestRule.setContent { ModelSelectorBarSimplePreview() }
        composeTestRule.waitForIdle()
    }

    @Test
    fun preview_homeComfortLightSimple_rendersCleanly() {
        composeTestRule.setContent { HomeComfortCardLightSimplePreview() }
        composeTestRule.waitForIdle()
    }

    @Test
    fun preview_climateArchiveSimpleAndExpert_renderCleanly() {
        var expert by mutableStateOf(false)
        composeTestRule.setContent {
            if (expert) {
                ClimateArchiveCardExpertWidePreview()
            } else {
                ClimateArchiveCardSimpleCollapsedPreview()
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.runOnIdle { expert = true }
        composeTestRule.waitForIdle()
    }

    @Test
    fun preview_outdoorPlannerAndPollen_renderCleanly() {
        var showPollen by mutableStateOf(false)
        composeTestRule.setContent {
            if (showPollen) {
                PollenAllergyCardDarkSimplePreview()
            } else {
                OutdoorActivityPlannerCardLightSimplePreview()
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.runOnIdle { showPollen = true }
        composeTestRule.waitForIdle()
    }

    @Test
    fun preview_dailyForecastEnXl_rendersCleanly() {
        composeTestRule.setContent { DailyForecastSectionDarkEnXlPreview() }
        composeTestRule.waitForIdle()
    }

    @Test
    fun preview_thermalInversionAndForestTrails_renderCleanly() {
        var showForest by mutableStateOf(false)
        composeTestRule.setContent {
            if (showForest) {
                ForestTrailsCardLightSimplePreview()
            } else {
                ThermalInversionCardDarkSimplePreview()
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.runOnIdle { showForest = true }
        composeTestRule.waitForIdle()
    }

    @Test
    fun preview_airQualityDialogsSimpleAndExpert_renderCleanly() {
        var expert by mutableStateOf(false)
        composeTestRule.setContent {
            if (expert) {
                AirQualityDetailDialogExpertPreview()
            } else {
                AirQualityDetailDialogSimplePreview()
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.runOnIdle { expert = true }
        composeTestRule.waitForIdle()
    }

    @Test
    fun preview_cityFavoritesDialog_rendersCleanly() {
        composeTestRule.setContent { CityFavoritesDialogDarkPreview() }
        composeTestRule.waitForIdle()
    }

    @Test
    fun preview_settingsDialog_rendersCleanly() {
        composeTestRule.setContent { SettingsDialogDarkSimplePreview() }
        composeTestRule.waitForIdle()
    }
}
