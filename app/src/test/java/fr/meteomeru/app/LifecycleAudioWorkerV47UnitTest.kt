package fr.meteomeru.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.data.model.MeruWeatherReport
import fr.meteomeru.app.data.model.VigilanceLevel
import fr.meteomeru.app.data.model.WeatherSource
import fr.meteomeru.app.data.repository.IWeatherRepository
import fr.meteomeru.app.ui.screens.WeatherViewModel
import fr.meteomeru.app.util.AppLanguage
import fr.meteomeru.app.util.AppStrings
import fr.meteomeru.app.util.AudioAcousticsMode
import fr.meteomeru.app.util.AudioPlaybackStatus
import fr.meteomeru.app.util.DateFormatCache
import fr.meteomeru.app.util.FourLayerWeatherDsp
import fr.meteomeru.app.util.SoundscapeMixProfile
import fr.meteomeru.app.util.WeatherAmbianceType
import fr.meteomeru.app.util.WeatherPreferencesManager
import fr.meteomeru.app.util.WeatherSoundscapeManager
import fr.meteomeru.app.widget.WeatherWidgetUpdater
import fr.meteomeru.app.worker.WeatherAlertWorker
import fr.meteomeru.app.worker.WeatherNotificationPrefs
import fr.meteomeru.app.worker.WeatherNotificationScheduler
import androidx.work.Configuration
import androidx.work.WorkInfo
import androidx.work.WorkManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LifecycleAudioWorkerV47UnitTest {

    private lateinit var context: Context
    private lateinit var previousLocale: Locale
    private lateinit var previousLanguage: AppLanguage

    @Before
    fun setUp() {
        previousLocale = Locale.getDefault()
        previousLanguage = AppStrings.currentLanguage
        Locale.setDefault(Locale.FRANCE)
        context = ApplicationProvider.getApplicationContext()
        WeatherPreferencesManager.init(context)
        WeatherPreferencesManager.setAppLanguage(context, AppLanguage.FRENCH)
        AppStrings.currentLanguage = AppLanguage.FRENCH
        WeatherPreferencesManager.setWidgetAlertCityId(context, null)
        WeatherNotificationPrefs.init(context)
    }

    @After
    fun tearDown() {
        WeatherSoundscapeManager.onAppForegrounded(context)
        WeatherSoundscapeManager.setSoundEnabled(context, false)
        WeatherSoundscapeManager.setBackgroundPlayback(context, false)
        WeatherPreferencesManager.setWidgetAlertCityId(context, null)
        WeatherPreferencesManager.setAppLanguage(context, previousLanguage)
        AppStrings.currentLanguage = previousLanguage
        Locale.setDefault(previousLocale)
    }

    @Test
    fun dspResetFadeOutMidBlock_rampsBackAndNeverMutesPermanently() {
        val dsp = FourLayerWeatherDsp(sampleRate = 32_000)
        val frames = 1024
        val pcm = ShortArray(frames * 2)
        val rainProfile = SoundscapeMixProfile.fromPreset(
            WeatherAmbianceType.HEAVY_RAIN_ROOF,
            AudioAcousticsMode.EXTERIOR
        )

        // Warm up DSP to steady-state audible output
        repeat(8) {
            dsp.renderBlock(pcm, frames, rainProfile, targetMasterGain = 0.7f)
        }
        assertFalse(dsp.isEffectivelySilent())

        // Trigger fade-out and run 1 block (~32 ms of 50 ms ramp) so fadeOutGain is mid-ramp
        dsp.requestFadeOut()
        dsp.renderBlock(pcm, frames, rainProfile, targetMasterGain = 0.7f)

        // Cancel fade-out (DSP thread owns fadeOutGain ramp-up exclusively)
        dsp.resetFadeOut()
        repeat(6) {
            dsp.renderBlock(pcm, frames, rainProfile, targetMasterGain = 0.7f)
        }

        assertFalse("DSP must not stay muted after resetFadeOut()", dsp.isEffectivelySilent())
        var maxAmp = 0
        for (sample in pcm) {
            val a = abs(sample.toInt())
            if (a > maxAmp) maxAmp = a
        }
        assertTrue("Expected audible signal after resetFadeOut() ramp-up, got peak=$maxAmp", maxAmp > 200)
    }

    @Test
    fun soundscapeSubtitles_areCityAgnosticInFrenchAndEnglish() {
        AppStrings.currentLanguage = AppLanguage.FRENCH
        val windFr = WeatherAmbianceType.WIND_TREES.localizedSubtitle()
        val fogFr = WeatherAmbianceType.FOG_VALLEY_MIST.localizedSubtitle()

        assertFalse("WIND_TREES subtitle should not hardcode Pays de Thelle", WeatherAmbianceType.WIND_TREES.subtitle.contains("Pays de Thelle", ignoreCase = true))
        assertFalse("FOG_VALLEY_MIST subtitle should not hardcode Esches", WeatherAmbianceType.FOG_VALLEY_MIST.subtitle.contains("Esches", ignoreCase = true))
        assertFalse("Localized WIND_TREES FR should not hardcode Pays de Thelle", windFr.contains("Pays de Thelle", ignoreCase = true))
        assertFalse("Localized FOG_VALLEY_MIST FR should not hardcode Esches", fogFr.contains("Esches", ignoreCase = true))

        AppStrings.currentLanguage = AppLanguage.ENGLISH
        assertTrue(WeatherAmbianceType.WIND_TREES.localizedSubtitle().isNotBlank())
        assertTrue(WeatherAmbianceType.FOG_VALLEY_MIST.localizedSubtitle().isNotBlank())
    }

    @Test
    fun soundscapeForegroundServiceDestroyed_survivesForegroundAndPausesBackground() {
        // When backgrounded with sound enabled, service destruction moves status to PAUSED_BACKGROUND
        WeatherSoundscapeManager.setSoundEnabled(context, true)
        WeatherSoundscapeManager.setBackgroundPlayback(context, true)
        WeatherSoundscapeManager.onAppBackgrounded()
        WeatherSoundscapeManager.onForegroundServiceDestroyed()
        assertEquals(AudioPlaybackStatus.PAUSED_BACKGROUND, WeatherSoundscapeManager.playbackStatusFlow.value)

        // When sound disabled and backgrounded, service destruction sets IDLE
        WeatherSoundscapeManager.setSoundEnabled(context, false)
        WeatherSoundscapeManager.onAppBackgrounded()
        WeatherSoundscapeManager.onForegroundServiceDestroyed()
        assertEquals(AudioPlaybackStatus.IDLE, WeatherSoundscapeManager.playbackStatusFlow.value)
    }

    @Test
    fun widgetSnapshot_persistAndLoadRoundTrip() {
        val sample = createTestSampleReport(WeatherSource.AROME_HD).copy(
            cityName = "Lyon",
            department = "69",
            generalVigilance = VigilanceLevel.ORANGE,
            lastUpdated = "14:30",
            cacheTimestamp = System.currentTimeMillis() - 5_000L
        )
        val lyon = CityLocation(
            id = "city_lyon_test",
            name = "Lyon",
            department = "69",
            postalCode = "69000",
            latitude = 45.7640,
            longitude = 4.8357
        )

        runBlocking {
            WeatherWidgetUpdater.saveAndRefreshWidgetNow(context, lyon, sample)
        }

        val loaded = WeatherWidgetUpdater.loadSnapshot(context)
        assertNotNull(loaded)
        assertEquals(lyon.id, loaded?.cityId)
        assertEquals("Lyon", loaded?.cityName)
        assertEquals("69", loaded?.department)
        assertEquals(VigilanceLevel.ORANGE.name, loaded?.vigilanceLevelName)
        assertEquals(sample.current.temperature, loaded?.temperatureC ?: Double.NaN, 0.001)
        assertEquals("14:30", loaded?.lastUpdated)
    }

    @Test
    fun notificationPrefs_cooldownAndVigilanceEscalationWork() {
        val now = 1_000_000_000L
        val cooldown = 6L * 3600_000L
        val key = "rain_1h_city_test_v47"

        assertTrue(WeatherNotificationPrefs.canNotify(context, key, cooldown, nowMs = now))
        WeatherNotificationPrefs.markNotified(context, key, nowMs = now)
        assertFalse(WeatherNotificationPrefs.canNotify(context, key, cooldown, nowMs = now + 60_000L))
        assertTrue(WeatherNotificationPrefs.canNotify(context, key, cooldown, nowMs = now + cooldown))

        val vigCityId = "city_vig_test_v47"
        assertTrue(
            WeatherNotificationPrefs.canNotifyVigilance(
                context = context,
                cityId = vigCityId,
                levelOrdinal = VigilanceLevel.ORANGE.ordinal,
                cooldownMs = cooldown,
                nowMs = now
            )
        )
        WeatherNotificationPrefs.markVigilanceNotified(
            context = context,
            cityId = vigCityId,
            levelOrdinal = VigilanceLevel.ORANGE.ordinal,
            nowMs = now
        )
        // Same level inside cooldown -> suppressed
        assertFalse(
            WeatherNotificationPrefs.canNotifyVigilance(
                context = context,
                cityId = vigCityId,
                levelOrdinal = VigilanceLevel.ORANGE.ordinal,
                cooldownMs = cooldown,
                nowMs = now + 60_000L
            )
        )
        // Escalation ORANGE -> ROUGE inside cooldown -> ALWAYS allowed
        assertTrue(
            WeatherNotificationPrefs.canNotifyVigilance(
                context = context,
                cityId = vigCityId,
                levelOrdinal = VigilanceLevel.ROUGE.ordinal,
                cooldownMs = cooldown,
                nowMs = now + 60_000L
            )
        )

        // Reset when calm -> ORANGE can notify again immediately
        WeatherNotificationPrefs.resetVigilanceLevelIfCalm(context, vigCityId)
        assertEquals(
            VigilanceLevel.ORANGE.ordinal,
            VigilanceLevel.ORANGE.ordinal
        )
        assertTrue(
            WeatherNotificationPrefs.canNotifyVigilance(
                context = context,
                cityId = vigCityId,
                levelOrdinal = VigilanceLevel.ORANGE.ordinal,
                cooldownMs = cooldown,
                nowMs = now + 120_000L
            )
        )
    }

    @Test
    fun viewModel_onLanguageChangedCancelsComparisonAndRemoveFavoriteResetsWidgetCity() {
        val testDispatcher = StandardTestDispatcher()
        Dispatchers.setMain(testDispatcher)
        try {
            val sample = createTestSampleReport(WeatherSource.AROME_HD)
            val comparisonEntered = kotlinx.coroutines.CompletableDeferred<Unit>()
            val cancelledCount = AtomicInteger(0)
            val lyon = CityLocation(
                id = "city_lyon_vm",
                name = "Lyon",
                department = "69",
                postalCode = "69000",
                latitude = 45.7640,
                longitude = 4.8357
            )

            val fakeRepo = object : IWeatherRepository {
                override suspend fun getMeruWeather(source: WeatherSource): MeruWeatherReport = sample
                override suspend fun getWeatherForLocation(
                    location: CityLocation,
                    source: WeatherSource
                ): MeruWeatherReport = sample.copy(cityName = location.name, activeSource = source)

                override suspend fun getCachedReportForLocation(
                    location: CityLocation,
                    source: WeatherSource
                ): MeruWeatherReport = sample.copy(cityName = location.name, activeSource = source, isFromCache = true)

                override suspend fun getForecastComparisonReport(
                    location: CityLocation,
                    source: WeatherSource
                ): MeruWeatherReport {
                    comparisonEntered.complete(Unit)
                    try {
                        awaitCancellation()
                    } catch (ce: kotlinx.coroutines.CancellationException) {
                        cancelledCount.incrementAndGet()
                        throw ce
                    }
                }
            }

            val vm = WeatherViewModel(repository = fakeRepo)
            vm.registerCitiesForTest(listOf(lyon))
            testDispatcher.scheduler.runCurrent()

            // Start comparison job and wait deterministically until Dispatchers.IO enters getForecastComparisonReport
            vm.loadModelComparison(lyon)
            testDispatcher.scheduler.runCurrent()
            runBlocking {
                withTimeout(2_000L) {
                    comparisonEntered.await()
                }
            }

            // Trigger language change -> must cancel comparisonJob and other secondary jobs
            vm.onLanguageChanged(context)
            testDispatcher.scheduler.runCurrent()
            runBlocking {
                withTimeout(2_000L) {
                    while (cancelledCount.get() == 0) {
                        testDispatcher.scheduler.runCurrent()
                        delay(10L)
                    }
                }
            }
            assertTrue("Expected comparisonJob to be cancelled on language change", cancelledCount.get() >= 1)

            // Removing the city selected for widget/alerts resets widgetAlertCityIdFlow back to null
            WeatherPreferencesManager.setWidgetAlertCityId(context, lyon.id)
            assertEquals(lyon.id, WeatherPreferencesManager.widgetAlertCityIdFlow.value)

            vm.removeFavoriteCity(lyon.id, context)
            testDispatcher.scheduler.runCurrent()
            assertNull(
                "Removing the active widget alert city must reset widgetAlertCityIdFlow to null",
                WeatherPreferencesManager.widgetAlertCityIdFlow.value
            )
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun viewModel_onLanguageChanged_rebuildsLiveCityFromRoomAndPreservesLiveFlag() {
        val testDispatcher = StandardTestDispatcher()
        Dispatchers.setMain(testDispatcher)
        try {
            val fetchTs = System.currentTimeMillis() - 10_000L
            val baseSample = createTestSampleReport(WeatherSource.AROME_HD)
            val lyon = CityLocation(
                id = "city_lyon_lang_rebuild",
                name = "Lyon",
                department = "69",
                postalCode = "69000",
                latitude = 45.7640,
                longitude = 4.8357
            )

            val fakeRepo = object : IWeatherRepository {
                override suspend fun getMeruWeather(source: WeatherSource): MeruWeatherReport =
                    baseSample.copy(
                        activeSource = source,
                        isFromCache = false,
                        cacheTimestamp = fetchTs,
                        lastUpdated = if (AppStrings.isEn) "2:30 PM" else "14h30"
                    )

                override suspend fun getWeatherForLocation(
                    location: CityLocation,
                    source: WeatherSource
                ): MeruWeatherReport =
                    baseSample.copy(
                        cityName = location.name,
                        activeSource = source,
                        isFromCache = false,
                        cacheTimestamp = fetchTs,
                        lastUpdated = if (AppStrings.isEn) "2:30 PM" else "14h30"
                    )

                override suspend fun getCachedReportForLocation(
                    location: CityLocation,
                    source: WeatherSource
                ): MeruWeatherReport =
                    baseSample.copy(
                        cityName = location.name,
                        activeSource = source,
                        isFromCache = true,
                        cacheTimestamp = fetchTs,
                        lastUpdated = if (AppStrings.isEn) "2:30 PM" else "14h30"
                    )
            }

            val vm = WeatherViewModel(repository = fakeRepo)
            vm.registerCitiesForTest(listOf(lyon))
            vm.loadWeatherForCity(lyon, forceRefresh = true)
            testDispatcher.scheduler.runCurrent()

            runBlocking {
                withTimeout(2_000L) {
                    while (vm.cityReports.value[lyon.id] == null) {
                        testDispatcher.scheduler.runCurrent()
                        delay(10L)
                    }
                }
            }
            val initialLyon = vm.cityReports.value[lyon.id]
            assertNotNull(initialLyon)
            assertFalse("Initial Lyon report should be live", initialLyon!!.isFromCache)
            assertEquals("14h30", initialLyon.lastUpdated)

            // Switch to English: non-active live city Lyon must be rebuilt from Room (matching cacheTimestamp)
            // and preserve isFromCache == false instead of being discarded by `existingTs >= rebuiltTs`.
            AppStrings.currentLanguage = AppLanguage.ENGLISH
            vm.onLanguageChanged(context)
            testDispatcher.scheduler.runCurrent()

            runBlocking {
                withTimeout(2_000L) {
                    while (vm.cityReports.value[lyon.id]?.lastUpdated != "2:30 PM") {
                        testDispatcher.scheduler.runCurrent()
                        delay(10L)
                    }
                }
            }
            val rebuiltLyon = vm.cityReports.value[lyon.id]
            assertNotNull(rebuiltLyon)
            assertEquals("2:30 PM", rebuiltLyon!!.lastUpdated)
            assertFalse("Live city rebuilt from matching Room timestamp must preserve isFromCache=false", rebuiltLyon.isFromCache)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun dateFormatCache_capsPerThreadEntriesAt32() {
        DateFormatCache.clearCurrentThreadCache()
        try {
            val zones = TimeZone.getAvailableIDs().take(60)
            assertTrue("Expected at least 50 JVM timezones", zones.size >= 50)
            zones.forEach { tz ->
                DateFormatCache.get("yyyy-MM-dd HH:mm", Locale.US, tz)
            }
            assertEquals(
                "Per-thread DateFormatCache must cap entries at MAX_ENTRIES_PER_THREAD",
                DateFormatCache.MAX_ENTRIES_PER_THREAD,
                DateFormatCache.currentThreadCacheSize()
            )
        } finally {
            DateFormatCache.clearCurrentThreadCache()
        }
    }

    @Test
    fun weatherNotificationScheduler_activeWidgetsOverrideFalse_cancelsPeriodicWork() {
        if (!WorkManager.isInitialized()) {
            WorkManager.initialize(
                context,
                Configuration.Builder()
                    .setExecutor { runnable -> runnable.run() }
                    .build()
            )
        }
        WeatherNotificationPrefs.setAlertsEnabled(context, false)

        runBlocking {
            // Simulate widget enabled -> periodic work is enqueued
            WeatherNotificationScheduler.syncScheduleNow(context, activeWidgetsOverride = true)
            val wm = WorkManager.getInstance(context)
            val enqueued = wm.getWorkInfosForUniqueWork(WeatherNotificationScheduler.UNIQUE_WORK_NAME).get()
            assertTrue(
                "Expected periodic work to be ENQUEUED when activeWidgetsOverride=true",
                enqueued.any { it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.RUNNING }
            )

            // Simulate last widget disabled -> explicit false override MUST cancel periodic work
            WeatherNotificationScheduler.syncScheduleNow(context, activeWidgetsOverride = false)
            val afterDisable = wm.getWorkInfosForUniqueWork(WeatherNotificationScheduler.UNIQUE_WORK_NAME).get()
            assertTrue(
                "Expected periodic work to be cancelled when activeWidgetsOverride=false and alerts disabled",
                afterDisable.none { it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.RUNNING }
            )
        }
    }

    @Test
    fun weatherAlertWorker_calmResetRespectsOfficialVigilance() {
        val cityId = "city_vig_official_reset_test"
        val t0 = 2_000_000_000L
        val alertCooldown = 6L * 3600_000L
        val afterResetCooldown = t0 + WeatherAlertWorker.VIGILANCE_CALM_RESET_COOLDOWN_MS + 60_000L

        WeatherNotificationPrefs.markVigilanceNotified(
            context = context,
            cityId = cityId,
            levelOrdinal = VigilanceLevel.ORANGE.ordinal,
            nowMs = t0
        )

        // generalVigilance is calm (VERT), but officialVigilance is still ORANGE -> must NOT reset!
        val stillOfficialOrange = createTestSampleReport(WeatherSource.AROME_HD).copy(
            generalVigilance = VigilanceLevel.VERT,
            officialVigilance = VigilanceLevel.ORANGE
        )
        assertFalse(WeatherAlertWorker.isVigilanceCalm(stillOfficialOrange))
        assertFalse(
            WeatherAlertWorker.maybeResetVigilanceIfCalm(
                context = context,
                cityId = cityId,
                report = stillOfficialOrange,
                nowMs = afterResetCooldown
            )
        )
        assertFalse(
            "ORANGE vigilance cooldown must remain active when officialVigilance is still ORANGE",
            WeatherNotificationPrefs.canNotifyVigilance(
                context = context,
                cityId = cityId,
                levelOrdinal = VigilanceLevel.ORANGE.ordinal,
                cooldownMs = alertCooldown,
                nowMs = afterResetCooldown
            )
        )

        // Both generalVigilance and officialVigilance are below ORANGE -> calm reset succeeds
        val calmReport = stillOfficialOrange.copy(
            generalVigilance = VigilanceLevel.JAUNE,
            officialVigilance = VigilanceLevel.VERT
        )
        assertTrue(WeatherAlertWorker.isVigilanceCalm(calmReport))
        assertTrue(
            WeatherAlertWorker.maybeResetVigilanceIfCalm(
                context = context,
                cityId = cityId,
                report = calmReport,
                nowMs = afterResetCooldown
            )
        )
        assertTrue(
            "ORANGE vigilance must be allowed immediately after both general and official vigilance return calm",
            WeatherNotificationPrefs.canNotifyVigilance(
                context = context,
                cityId = cityId,
                levelOrdinal = VigilanceLevel.ORANGE.ordinal,
                cooldownMs = alertCooldown,
                nowMs = afterResetCooldown
            )
        )
    }
}
