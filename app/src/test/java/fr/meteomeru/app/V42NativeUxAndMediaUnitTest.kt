package fr.meteomeru.app

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.session.MediaSession
import android.media.session.PlaybackState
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
import fr.meteomeru.app.ui.screens.DashboardSectionLayout
import fr.meteomeru.app.ui.theme.MyApplicationTheme
import fr.meteomeru.app.ui.util.LiquidGlassSegmentedBar
import fr.meteomeru.app.util.AppLanguage
import fr.meteomeru.app.util.AudioAcousticsMode
import fr.meteomeru.app.util.DashboardModulesConfig
import fr.meteomeru.app.util.WeatherPreferencesManager
import fr.meteomeru.app.util.WeatherSoundscapeManager
import fr.meteomeru.app.util.audio.WeatherSoundscapeService
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.Locale

/**
 * Robolectric + Compose UI tests for v4.2.0 native UX, media session service,
 * splash preference readiness, adaptive wide-layout threshold, and refactored extractors.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class V42NativeUxAndMediaUnitTest {

    // Keep UnconfinedTestDispatcher-backed createComposeRule for synchronous Robolectric UI assertions.
    @Suppress("DEPRECATION")
    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var previousLocale: Locale

    @Before
    fun setUpLocale() {
        previousLocale = Locale.getDefault()
        Locale.setDefault(Locale.FRANCE)
        val context = ApplicationProvider.getApplicationContext<Context>()
        WeatherPreferencesManager.init(context)
        WeatherPreferencesManager.setAppLanguage(context, AppLanguage.FRENCH)
    }

    @After
    fun tearDownLocale() {
        Locale.setDefault(previousLocale)
    }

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

        // ACTION_CYCLE_MODE: EXTERIOR -> WINDOW -> SHELTERED (must keep full activeLayersSummary in subtitle)
        val cycleIntent = Intent(context, WeatherSoundscapeService::class.java).apply {
            action = WeatherSoundscapeService.ACTION_CYCLE_MODE
        }
        service.onStartCommand(cycleIntent, 0, 2)
        assertEquals(AudioAcousticsMode.WINDOW, WeatherSoundscapeManager.acousticsModeFlow.value)
        val subtitleField = WeatherSoundscapeService::class.java.getDeclaredField("currentSubtitle").apply {
            isAccessible = true
        }
        val windowSubtitle = subtitleField.get(service) as String
        assertEquals(
            WeatherSoundscapeManager.mixProfileFlow.value.activeLayersSummary(),
            windowSubtitle
        )

        service.onStartCommand(cycleIntent, 0, 3)
        assertEquals(AudioAcousticsMode.SHELTERED, WeatherSoundscapeManager.acousticsModeFlow.value)
        assertEquals(
            WeatherSoundscapeManager.mixProfileFlow.value.activeLayersSummary(),
            subtitleField.get(service) as String
        )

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

    @Test
    fun soundscapeService_mediaSessionCallbacksAndImmutablePendingIntents() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        WeatherPreferencesManager.init(context)
        WeatherSoundscapeManager.setAcousticsMode(context, AudioAcousticsMode.EXTERIOR)
        WeatherSoundscapeManager.setSoundEnabled(context, true)

        val controller = Robolectric.buildService(WeatherSoundscapeService::class.java).create()
        val service = controller.get()

        val startIntent = Intent(context, WeatherSoundscapeService::class.java).apply {
            action = WeatherSoundscapeService.ACTION_START
            putExtra(WeatherSoundscapeService.EXTRA_TITLE, "Vent dans les arbres")
            putExtra(WeatherSoundscapeService.EXTRA_SUBTITLE, "Méru • 32 kHz")
        }
        service.onStartCommand(startIntent, 0, 1)

        // Inspect posted notification PendingIntents for FLAG_IMMUTABLE
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val posted: Notification = shadowOf(nm).getNotification(WeatherSoundscapeService.NOTIFICATION_ID)
            ?: shadowOf(service).lastForegroundNotification
            ?: error("Expected soundscape notification to be posted")
        assertNotNull(posted.contentIntent)
        assertTrue(
            "contentIntent must carry FLAG_IMMUTABLE",
            shadowOf(posted.contentIntent).flags and PendingIntent.FLAG_IMMUTABLE != 0
        )
        val actions = posted.actions.orEmpty()
        assertTrue("Expected 3 media notification actions", actions.size >= 3)
        actions.forEach { action ->
            assertTrue(
                "Notification action '${action.title}' PendingIntent must carry FLAG_IMMUTABLE",
                shadowOf(action.actionIntent).flags and PendingIntent.FLAG_IMMUTABLE != 0
            )
        }

        // Extract real MediaSession & its registered Callback without relying on non-standard ShadowMediaSession
        val sessionField = WeatherSoundscapeService::class.java.getDeclaredField("mediaSession")
        sessionField.isAccessible = true
        val session = sessionField.get(service) as? MediaSession
            ?: error("Expected active MediaSession instance")
        assertTrue("MediaSession should be active after ACTION_START", session.isActive)

        val callback = extractMediaSessionCallback(session)
            ?: error("Expected MediaSession.Callback to be registered")

        val isPlayingField = WeatherSoundscapeService::class.java.getDeclaredField("isPlayingState").apply {
            isAccessible = true
        }

        // Detached onPause -> pauses soundscape cleanly and updates playback state to STATE_PAUSED
        callback.onPause()
        assertFalse("onPause must disable playback", WeatherSoundscapeManager.isSoundEnabledFlow.value)
        assertFalse("onPause must set service isPlayingState=false", isPlayingField.getBoolean(service))
        readPlaybackState(session)?.let { state ->
            assertEquals("onPause must transition PlaybackState to STATE_PAUSED", PlaybackState.STATE_PAUSED, state)
        }

        // onPlay -> resumes soundscape and transitions back to STATE_PLAYING
        callback.onPlay()
        assertTrue("onPlay must enable playback", WeatherSoundscapeManager.isSoundEnabledFlow.value)
        assertTrue("onPlay must set service isPlayingState=true", isPlayingField.getBoolean(service))
        readPlaybackState(session)?.let { state ->
            assertEquals("onPlay must transition PlaybackState to STATE_PLAYING", PlaybackState.STATE_PLAYING, state)
        }

        // onSkipToNext -> cycles acoustics mode EXTERIOR -> WINDOW
        callback.onSkipToNext()
        assertEquals(AudioAcousticsMode.WINDOW, WeatherSoundscapeManager.acousticsModeFlow.value)

        // Teardown releases MediaSession cleanly
        callback.onStop()
        assertFalse(WeatherSoundscapeManager.isSoundEnabledFlow.value)
        assertFalse("onStop must set service isPlayingState=false", isPlayingField.getBoolean(service))
        controller.destroy()
    }

    private fun readPlaybackState(session: MediaSession): Int? {
        session.controller.playbackState?.state?.let { return it }
        val stateField = runCatching {
            MediaSession::class.java.getDeclaredField("mPlaybackState").apply { isAccessible = true }
        }.getOrNull() ?: return null
        return (stateField.get(session) as? PlaybackState)?.state
    }

    private fun extractMediaSessionCallback(session: MediaSession): MediaSession.Callback? {
        val mCallbackField = runCatching {
            MediaSession::class.java.getDeclaredField("mCallback").apply { isAccessible = true }
        }.getOrNull() ?: return null
        val raw = mCallbackField.get(session) ?: return null
        if (raw is MediaSession.Callback) return raw
        // Android framework wraps MediaSession.Callback inside CallbackMessageHandler.mCallback
        val innerField = runCatching {
            raw.javaClass.getDeclaredField("mCallback").apply { isAccessible = true }
        }.getOrNull() ?: return null
        return innerField.get(raw) as? MediaSession.Callback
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
    // 4. Adaptive wide layout computation & arch-refactor public contract non-regression
    // -------------------------------------------------------------------------

    @Test
    fun adaptiveWideLayout_compactsDashboardSectionIndicesDeterministically() {
        val modules = DashboardModulesConfig(
            showRadar = true,
            showClimateArchive = true,
            showActivityPlanner = true,
            showThermalInversion = true,
            showHomeAndForest = true,
            showAstroSpace = true,
            showPollen = true
        )
        val phoneLayout = DashboardSectionLayout.compute(
            hasGpsBanner = false,
            showOfflineCacheBanner = false,
            isWideLayout = false,
            isNightLayout = false,
            hasRainNextHour = true,
            hasClimateArchive = true,
            modules = modules
        )
        val tabletLayout = DashboardSectionLayout.compute(
            hasGpsBanner = false,
            showOfflineCacheBanner = false,
            isWideLayout = true,
            isNightLayout = false,
            hasRainNextHour = true,
            hasClimateArchive = true,
            modules = modules
        )

        assertTrue(
            "Wide tablet layout must pair cards to reduce total vertical LazyColumn items",
            tabletLayout.totalItemCount < phoneLayout.totalItemCount
        )
        assertEquals(
            "Section 0 should merge 1 paired row in wide mode",
            phoneLayout.graphsIndex - 1,
            tabletLayout.graphsIndex
        )
        assertEquals(
            "ScrollSpy must map target item of every section back to the same section index",
            0,
            tabletLayout.resolveSectionForItem(tabletLayout.targetItemForSection(0))
        )
        for (section in 0..tabletLayout.maxSectionIndex) {
            assertEquals(
                "Section $section round-trip mismatch in wide layout",
                section,
                tabletLayout.resolveSectionForItem(tabletLayout.targetItemForSection(section))
            )
        }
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
