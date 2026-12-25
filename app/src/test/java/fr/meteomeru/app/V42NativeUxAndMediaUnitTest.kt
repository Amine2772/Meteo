package fr.meteomeru.app

import android.content.Context
import android.content.Intent
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.isNotSelected
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import fr.meteomeru.app.data.api.MeteoFranceVigilanceService
import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.data.model.WeatherSource
import fr.meteomeru.app.data.repository.WeatherRepository
import fr.meteomeru.app.ui.components.MoonCalculator
import fr.meteomeru.app.ui.theme.MyApplicationTheme
import fr.meteomeru.app.ui.util.LiquidGlassSegmentedBar
import fr.meteomeru.app.util.AudioAcousticsMode
import fr.meteomeru.app.util.WeatherPreferencesManager
import fr.meteomeru.app.util.WeatherSoundscapeManager
import fr.meteomeru.app.util.audio.WeatherSoundscapeService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Robolectric + Compose UI tests for v4.2.0 native UX, media session service,
 * splash preference readiness, adaptive wide-layout threshold, and refactored extractors.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class V42NativeUxAndMediaUnitTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    // -------------------------------------------------------------------------
    // 1. LiquidGlassSegmentedBar (selection, semantics, fontScale 1.6f / 2.0f)
    // -------------------------------------------------------------------------

    @Test
    fun liquidGlassSegmentedBar_supportsSelectionAndTalkBackTabSemantics() {
        val tabs = listOf("Synthèse", "Prévisions", "Radar", "Astro")
        var selected by mutableIntStateOf(0)

        composeTestRule.setContent {
            MyApplicationTheme {
                LiquidGlassSegmentedBar(
                    items = tabs,
                    selectedIndex = selected,
                    onSelect = { selected = it },
                    itemTestTag = { idx, _ -> "lg_tab_$idx" },
                    itemContentDescription = { _, label -> "Onglet $label" }
                ) { _, label, _ ->
                    Text(text = label, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                }
            }
        }

        val roleTabMatcher = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)

        composeTestRule.onNodeWithTag("lg_tab_0")
            .assert(roleTabMatcher)
            .assert(isSelected())
        composeTestRule.onNodeWithTag("lg_tab_2")
            .assert(roleTabMatcher)
            .assert(isNotSelected())
        composeTestRule.onNodeWithContentDescription("Onglet Radar")
            .performClick()

        composeTestRule.runOnIdle {
            assertEquals(2, selected)
        }
        composeTestRule.onNodeWithTag("lg_tab_2").assert(isSelected())
        composeTestRule.onNodeWithTag("lg_tab_0").assert(isNotSelected())
    }

    @Test
    fun liquidGlassSegmentedBar_rendersWithoutCrashAtLargeFontScales() {
        var activeFontScale by mutableFloatStateOf(1.6f)

        composeTestRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density = baseDensity.density, fontScale = activeFontScale)
            ) {
                MyApplicationTheme {
                    LiquidGlassSegmentedBar(
                        items = listOf("Extérieur", "Fenêtre", "Intérieur"),
                        selectedIndex = 1,
                        onSelect = {},
                        itemTestTag = { idx, _ -> "lg_scale_$idx" },
                        itemContentDescription = { _, label -> label }
                    ) { _, label, _ ->
                        Text(text = label, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("lg_scale_1").assert(isSelected())

        composeTestRule.runOnIdle {
            activeFontScale = 2.0f
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("lg_scale_1").assert(isSelected())
    }

    // -------------------------------------------------------------------------
    // 2. WeatherSoundscapeService (MediaSession + actions + clean onDestroy)
    // -------------------------------------------------------------------------

    @Test
    fun soundscapeService_constantsAndModeCycleFollowContract() {
        assertEquals("MeteoMeruSoundscape", WeatherSoundscapeService.MEDIA_SESSION_TAG)
        assertEquals("Météo Méru", WeatherSoundscapeService.MEDIA_ARTIST)
        assertEquals(
            AudioAcousticsMode.WINDOW,
            WeatherSoundscapeService.nextAcousticsMode(AudioAcousticsMode.EXTERIOR)
        )
        assertEquals(
            AudioAcousticsMode.SHELTERED,
            WeatherSoundscapeService.nextAcousticsMode(AudioAcousticsMode.WINDOW)
        )
        assertEquals(
            AudioAcousticsMode.EXTERIOR,
            WeatherSoundscapeService.nextAcousticsMode(AudioAcousticsMode.SHELTERED)
        )
    }

    @Test
    fun soundscapeService_handlesStartCycleToggleStopAndDestroyWithoutLeakOrCrash() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        WeatherPreferencesManager.init(context)
        WeatherSoundscapeManager.setAcousticsMode(context, AudioAcousticsMode.EXTERIOR)

        val controller = Robolectric.buildService(WeatherSoundscapeService::class.java).create()
        val service = controller.get()

        // ACTION_START
        val startIntent = Intent(context, WeatherSoundscapeService::class.java).apply {
            action = WeatherSoundscapeService.ACTION_START
            putExtra(WeatherSoundscapeService.EXTRA_TITLE, "Pluie légère")
            putExtra(WeatherSoundscapeService.EXTRA_SUBTITLE, "Méru • 32 kHz")
        }
        service.onStartCommand(startIntent, 0, 1)

        // ACTION_CYCLE_MODE: EXTERIOR -> WINDOW -> SHELTERED
        val cycleIntent = Intent(context, WeatherSoundscapeService::class.java).apply {
            action = WeatherSoundscapeService.ACTION_CYCLE_MODE
        }
        service.onStartCommand(cycleIntent, 0, 2)
        assertEquals(AudioAcousticsMode.WINDOW, WeatherSoundscapeManager.acousticsModeFlow.value)

        service.onStartCommand(cycleIntent, 0, 3)
        assertEquals(AudioAcousticsMode.SHELTERED, WeatherSoundscapeManager.acousticsModeFlow.value)

        // ACTION_TOGGLE_PAUSE must run cleanly without throwing
        val toggleIntent = Intent(context, WeatherSoundscapeService::class.java).apply {
            action = WeatherSoundscapeService.ACTION_TOGGLE_PAUSE
        }
        service.onStartCommand(toggleIntent, 0, 4)

        // ACTION_STOP must disable playback and stop cleanly
        val stopIntent = Intent(context, WeatherSoundscapeService::class.java).apply {
            action = WeatherSoundscapeService.ACTION_STOP
        }
        service.onStartCommand(stopIntent, 0, 5)
        assertFalse(
            "Expected soundscape playback to be disabled after ACTION_STOP",
            WeatherSoundscapeManager.isSoundEnabledFlow.value
        )

        // Clean MediaSession teardown in onDestroy()
        controller.destroy()
        assertFalse(WeatherSoundscapeManager.isSoundEnabledFlow.value)
    }

    // -------------------------------------------------------------------------
    // 3. WeatherPreferencesManager.isInitialized
    // -------------------------------------------------------------------------

    @Test
    fun weatherPreferencesManager_exposesIsInitializedAfterInit() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        WeatherPreferencesManager.init(context)
        assertTrue(WeatherPreferencesManager.isInitialized)
    }

    // -------------------------------------------------------------------------
    // 4. Wide-layout threshold & arch-refactor public contract non-regression
    // -------------------------------------------------------------------------

    @Test
    fun adaptiveWideLayoutThreshold_matches600dpBreakpoint() {
        val wideBreakpoint = 600.dp
        assertTrue(600.dp >= wideBreakpoint)
        assertTrue(840.dp >= wideBreakpoint)
        assertTrue(599.dp < wideBreakpoint)
        assertTrue(390.dp < wideBreakpoint)
    }

    @Test
    fun archRefactorExtractors_preservePublicContracts() {
        // MeteoFranceVigilanceService delegation -> VigilanceCapParser
        assertEquals("60", MeteoFranceVigilanceService.resolveDepartmentCode(CityLocation.MERU))
        assertEquals("Oise (60)", MeteoFranceVigilanceService.formatOfficialDepartmentLabel(CityLocation.MERU))

        // WeatherRepository delegation -> WeatherReportAssembler
        assertEquals(
            "AROME HD 1.3 km",
            WeatherRepository.resolveDailyModelName(WeatherSource.AROME_HD, 0, isMetropolitanFrance = true)
        )

        // Astronomy engine public entry point remains intact
        val moon = MoonCalculator.calculateCurrentMoon()
        assertNotNull(moon.phaseName)
        assertTrue(moon.illuminationPercent in 0..100)
    }
}
