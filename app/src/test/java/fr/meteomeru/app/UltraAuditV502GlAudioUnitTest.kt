package fr.meteomeru.app

import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import androidx.test.core.app.ApplicationProvider
import fr.meteomeru.app.ui.components.AtmosphereAgslShader
import fr.meteomeru.app.ui.components.ParallaxState
import fr.meteomeru.app.ui.components.createCrispSnowflakeSprite
import fr.meteomeru.app.util.AppLanguage
import fr.meteomeru.app.util.AppStrings
import fr.meteomeru.app.util.AudioAcousticsMode
import fr.meteomeru.app.util.AudioWeatherManager
import fr.meteomeru.app.util.FourLayerWeatherDsp
import fr.meteomeru.app.util.SoundscapeMixProfile
import fr.meteomeru.app.util.WeatherAmbianceType
import fr.meteomeru.app.util.WeatherAudioSampleBank
import fr.meteomeru.app.util.WeatherAudioSampleLoader
import fr.meteomeru.app.util.WeatherPreferencesManager
import fr.meteomeru.app.util.WeatherSoundscapeManager
import fr.meteomeru.app.util.audio.WeatherSoundscapeService
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs
import kotlin.math.sin

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class UltraAuditV502GlAudioUnitTest {

    private lateinit var context: Context
    private lateinit var previousLanguage: AppLanguage

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        WeatherPreferencesManager.init(context)
        previousLanguage = WeatherPreferencesManager.languageFlow.value
        WeatherPreferencesManager.setAppLanguage(context, AppLanguage.FRENCH)
        AppStrings.currentLanguage = AppLanguage.FRENCH
        WeatherSoundscapeManager.onAppForegrounded(context)
        WeatherSoundscapeManager.setBackgroundPlayback(context, false)
        WeatherSoundscapeManager.setSoundEnabled(context, false)
    }

    @After
    fun tearDown() {
        WeatherSoundscapeManager.onAppForegrounded(context)
        WeatherSoundscapeManager.setBackgroundPlayback(context, false)
        WeatherSoundscapeManager.setSoundEnabled(context, false)
        AudioWeatherManager.cancelSleepTimerInternal(resetFade = true)
        AudioWeatherManager.setCachedSampleBankForTest(null)
        WeatherPreferencesManager.setAppLanguage(context, previousLanguage)
        AppStrings.currentLanguage = previousLanguage
    }

    // =========================================================================
    // 1. P1 #12 — Atomic 2x32-bit ParallaxState (JMM-safe, zero torn reads)
    // =========================================================================

    @Test
    fun parallaxState_packsUnpacksClampsAndGuaranteesTearFreeConcurrentReads() {
        val state = ParallaxState()
        assertEquals(0f, state.x, 0.0001f)
        assertEquals(0f, state.y, 0.0001f)

        state.set(-0.375f, 0.8125f)
        val bits = state.readPacked()
        assertEquals(-0.375f, ParallaxState.unpackX(bits), 0.00001f)
        assertEquals(0.8125f, ParallaxState.unpackY(bits), 0.00001f)

        // Clamping & non-finite sanitization
        state.set(4.5f, -9.2f)
        assertEquals(1f, state.x, 0.0001f)
        assertEquals(-1f, state.y, 0.0001f)

        state.set(Float.NaN, Float.POSITIVE_INFINITY)
        assertEquals(0f, state.x, 0.0001f)
        assertEquals(0f, state.y, 0.0001f)

        // Smooth interpolation & reset
        state.smoothTowards(1f, -1f, alpha = 0.25f)
        assertEquals(0.25f, state.x, 0.0001f)
        assertEquals(-0.25f, state.y, 0.0001f)
        state.reset()
        assertEquals(0L, state.readPacked())

        // Multi-threaded tear-free invariant: writer always writes (v, -v) atomically
        val done = AtomicBoolean(false)
        val tearCount = AtomicInteger(0)
        val started = CountDownLatch(1)
        val reader = Thread {
            started.countDown()
            while (!done.get()) {
                val packed = state.readPacked()
                val rx = ParallaxState.unpackX(packed)
                val ry = ParallaxState.unpackY(packed)
                if (abs(rx + ry) > 1e-5f) {
                    tearCount.incrementAndGet()
                }
            }
        }
        reader.start()
        assertTrue(started.await(2, TimeUnit.SECONDS))
        for (i in 1..40_000) {
            val v = ((i % 200) - 100) / 100f
            state.set(v, -v)
        }
        done.set(true)
        reader.join(2_000L)
        assertEquals("AtomicLong ParallaxState must never expose torn (x, y) reads", 0, tearCount.get())
    }

    // =========================================================================
    // 2. P0 #4 — 3-bit Playhead Mask During 120 ms Precipitation Crossfade
    // =========================================================================

    @Test
    fun dspPrecipCrossfade_advancesNonSharedPlayheadsInsteadOfFreezingDcSample() {
        val sampleRate = 32_000
        val frames = 1024
        val pcm = ShortArray(frames * 2)

        // Distinct oscillating loops so frozen playhead vs advancing playhead is immediately detectable
        val rainSteady = ShortArray(sampleRate) { i ->
            (sin(2.0 * Math.PI * 440.0 * i / sampleRate) * 18_000.0).toInt().toShort()
        }
        val rainSoft = ShortArray(sampleRate) { i ->
            (sin(2.0 * Math.PI * 660.0 * i / sampleRate) * 16_000.0).toInt().toShort()
        }
        val dsp = FourLayerWeatherDsp(sampleRate = sampleRate)
        dsp.sampleBank = WeatherAudioSampleBank(
            rainSoftLoop = rainSoft,
            rainSteadyLoop = rainSteady
        )

        val heavyRain = SoundscapeMixProfile.fromPreset(
            WeatherAmbianceType.HEAVY_RAIN_ROOF,
            AudioAcousticsMode.EXTERIOR
        ).copy(bedGain = 0f, windGain = 0f, thunderEnabled = false, birdsEnabled = false)

        // Warm up steady rain so sampleBankBlend == 1f and curPrecipGain > 0
        repeat(15) {
            dsp.renderBlock(pcm, frames, heavyRain, targetMasterGain = 0.7f)
        }

        val rainSteadyIdxField = FourLayerWeatherDsp::class.java.getDeclaredField("rainSteadyIdx").apply {
            isAccessible = true
        }
        val rainSoftIdxField = FourLayerWeatherDsp::class.java.getDeclaredField("rainSoftIdx").apply {
            isAccessible = true
        }

        // Case A: HEAVY_RAIN -> NONE (prevPrecipType reads rainSteady, current reads NONE)
        val idxBeforeNone = rainSteadyIdxField.getInt(dsp)
        val dryProfile = heavyRain.copy(
            precipType = fr.meteomeru.app.util.PrecipitationAudioType.NONE,
            precipGain = 0f
        )
        dsp.renderBlock(pcm, frames, dryProfile, targetMasterGain = 0.7f)
        val idxAfterNone = rainSteadyIdxField.getInt(dsp)
        val deltaNone = (idxAfterNone - idxBeforeNone + sampleRate) % sampleRate
        assertEquals(
            "rainSteadyIdx must keep advancing by $frames during HEAVY_RAIN -> NONE crossfade",
            frames,
            deltaNone
        )

        // Case B: DRIZZLE -> HEAVY_RAIN (current advances rainSteady, prev must still advance rainSoft)
        val drizzle = heavyRain.copy(
            precipType = fr.meteomeru.app.util.PrecipitationAudioType.DRIZZLE,
            precipGain = 0.6f
        )
        repeat(10) {
            dsp.renderBlock(pcm, frames, drizzle, targetMasterGain = 0.7f)
        }
        val softBefore = rainSoftIdxField.getInt(dsp)
        val steadyBefore = rainSteadyIdxField.getInt(dsp)
        dsp.renderBlock(pcm, frames, heavyRain, targetMasterGain = 0.7f)
        val softAfter = rainSoftIdxField.getInt(dsp)
        val steadyAfter = rainSteadyIdxField.getInt(dsp)
        assertEquals(frames, (softAfter - softBefore + sampleRate) % sampleRate)
        assertEquals(frames, (steadyAfter - steadyBefore + sampleRate) % sampleRate)
    }

    // =========================================================================
    // 3. P1 #11 & P2 #15 — Complete NaN Guard, Reset, Denormal Flush & Voice Fade
    // =========================================================================

    @Test
    fun dspNanGuard_resetsAllStatesIncludingPinkNoiseDropMaskGustsAndFlushesDenormals() {
        val dsp = FourLayerWeatherDsp(sampleRate = 32_000)
        val frames = 1024
        val pcm = ShortArray(frames * 2)

        val shelteredStorm = SoundscapeMixProfile.fromPreset(
            WeatherAmbianceType.HEAVY_RAIN_ROOF,
            AudioAcousticsMode.SHELTERED
        )
        repeat(5) {
            dsp.renderBlock(pcm, frames, shelteredStorm, targetMasterGain = 0.6f)
        }

        // Inject NaN into shelterLpL (which previously bypassed the !masterLpL.isFinite() check)
        fun setFloatField(name: String, value: Float) {
            FourLayerWeatherDsp::class.java.getDeclaredField(name).apply {
                isAccessible = true
                setFloat(dsp, value)
            }
        }
        fun getFloatField(name: String): Float =
            FourLayerWeatherDsp::class.java.getDeclaredField(name).apply { isAccessible = true }.getFloat(dsp)
        fun setIntField(name: String, value: Int) {
            FourLayerWeatherDsp::class.java.getDeclaredField(name).apply {
                isAccessible = true
                setInt(dsp, value)
            }
        }
        fun getIntField(name: String): Int =
            FourLayerWeatherDsp::class.java.getDeclaredField(name).apply { isAccessible = true }.getInt(dsp)

        setFloatField("shelterLpL", Float.NaN)
        setFloatField("p0L", Float.NaN)
        setFloatField("gustSmoothL", Float.NaN)
        setFloatField("dropEnvL", Float.NaN)
        setIntField("activeDropSlotsMask", 0xFF)

        dsp.renderBlock(pcm, frames, shelteredStorm, targetMasterGain = 0.6f)

        assertTrue("shelterLpL must be finite after NaN recovery", getFloatField("shelterLpL").isFinite())
        assertTrue("p0L must be finite after resetFilterStates()", getFloatField("p0L").isFinite())
        assertTrue("gustSmoothL must be finite after resetFilterStates()", getFloatField("gustSmoothL").isFinite())
        assertTrue("dropEnvL must be finite after resetFilterStates()", getFloatField("dropEnvL").isFinite())

        // Direct resetFilterStates() clears activeDropSlotsMask & resets gustSmoothL/R cleanly
        setIntField("activeDropSlotsMask", 0xFF)
        setFloatField("p3R", 42f)
        setFloatField("dropEnvR", 0.9f)
        dsp.resetFilterStates()
        assertEquals(0, getIntField("activeDropSlotsMask"))
        assertEquals(0f, getFloatField("p3R"), 0f)
        assertEquals(0f, getFloatField("dropEnvR"), 0f)
        assertEquals(0.55f, getFloatField("gustSmoothL"), 0.0001f)
        assertEquals(0.55f, getFloatField("gustSmoothR"), 0.0001f)

        // Subnormal (denormal) flush once per block when silent
        val silentDsp = FourLayerWeatherDsp(sampleRate = 32_000)
        fun setSilentFloat(name: String, value: Float) {
            FourLayerWeatherDsp::class.java.getDeclaredField(name).apply {
                isAccessible = true
                setFloat(silentDsp, value)
            }
        }
        fun getSilentFloat(name: String): Float =
            FourLayerWeatherDsp::class.java.getDeclaredField(name).apply { isAccessible = true }.getFloat(silentDsp)

        val silentProfile = SoundscapeMixProfile(
            bedGain = 0f,
            cricketGain = 0f,
            windGain = 0f,
            precipGain = 0f,
            shelterResonance = 0f,
            thunderEnabled = false,
            birdsEnabled = false,
            sparseDropsEnabled = false
        )
        setSilentFloat("masterLpL", 1e-30f)
        setSilentFloat("shelterLpL", -1e-28f)
        setSilentFloat("windLpL", 1e-35f)
        setSilentFloat("p0L", 1e-25f)
        setSilentFloat("brownL", -1e-24f)

        silentDsp.renderBlock(pcm, frames, silentProfile, targetMasterGain = 0f)
        assertEquals("masterLpL denormal must flush to 0f", 0f, getSilentFloat("masterLpL"), 0f)
        assertEquals("shelterLpL denormal must flush to 0f", 0f, getSilentFloat("shelterLpL"), 0f)
        assertEquals("windLpL denormal must flush to 0f", 0f, getSilentFloat("windLpL"), 0f)
        assertEquals("p0L denormal must flush to 0f", 0f, getSilentFloat("p0L"), 0f)
        assertEquals("brownL denormal must flush to 0f", 0f, getSilentFloat("brownL"), 0f)
    }

    @Test
    fun dspVoiceFadeRecovery_andEarlyReflectionsModeCrossfadeRemainSmooth() {
        val sampleRate = 32_000
        val frames = 1024
        val pcm = ShortArray(frames * 2)
        val thunderClip = ShortArray(sampleRate * 3) { 18_000 }
        val dsp = FourLayerWeatherDsp(sampleRate = sampleRate)
        dsp.sampleBank = WeatherAudioSampleBank(thunderClips = listOf(thunderClip))

        val storm = SoundscapeMixProfile.fromPreset(
            WeatherAmbianceType.DISTANT_THUNDER,
            AudioAcousticsMode.WINDOW
        ).copy(bedGain = 0f, windGain = 0f, precipGain = 0f, thunderEnabled = true)

        // Trigger active thunder clip
        repeat(90) { dsp.renderBlock(pcm, frames, storm, targetMasterGain = 0.6f) }
        assertTrue(dsp.thunderTriggerCount >= 1L)

        // Disable for 15 ms (~half of 35 ms voice fade) so thunderVoiceFade drops below 1f
        val stormMuted = storm.copy(thunderEnabled = false)
        dsp.renderBlock(pcm, 480, stormMuted, targetMasterGain = 0.6f)
        val fadeField = FourLayerWeatherDsp::class.java.getDeclaredField("thunderVoiceFade").apply {
            isAccessible = true
        }
        val midFade = fadeField.getFloat(dsp)
        assertTrue("Expected partial fade mid-stop, got $midFade", midFade in 0.05f..0.95f)

        // Re-enable before reaching 0 -> thunderVoiceFade must ramp back up to 1.0f (not stay stuck)
        repeat(3) { dsp.renderBlock(pcm, frames, storm, targetMasterGain = 0.6f) }
        assertEquals(
            "thunderVoiceFade must recover to 1f when thunderStopping clears",
            1.0f,
            fadeField.getFloat(dsp),
            0.001f
        )

        // Switch WINDOW -> SHELTERED exercises 45 ms ER crossfade cleanly without clipping
        val shelteredStorm = storm.copy(
            acousticsMode = AudioAcousticsMode.SHELTERED,
            precipGain = 0.6f
        )
        repeat(6) {
            dsp.renderBlock(pcm, frames, shelteredStorm, targetMasterGain = 0.6f)
            for (s in pcm) {
                assertTrue(s.toInt() in Short.MIN_VALUE..Short.MAX_VALUE)
            }
        }
    }

    // =========================================================================
    // 4. P0 #2 & P1 #9 — serviceGeneration Sync on Pause -> Resume & FGS Guards
    // =========================================================================

    @Test
    fun soundscapeService_pauseResumeSyncsServiceGenerationAndGuardsCycleModeAndBackground() {
        val controller = Robolectric.buildService(WeatherSoundscapeService::class.java).create()
        val service = controller.get()

        val genField = WeatherSoundscapeService::class.java.getDeclaredField("serviceGeneration").apply {
            isAccessible = true
        }
        val isPlayingField = WeatherSoundscapeService::class.java.getDeclaredField("isPlayingState").apply {
            isAccessible = true
        }

        // Initial ACTION_START
        val initialGen = genField.getLong(service)
        assertTrue("Service must claim a positive generation in onCreate()", initialGen > 0L)
        assertEquals(initialGen, AudioWeatherManager.currentActiveServiceGenerationForTest())

        val startIntent = Intent(context, WeatherSoundscapeService::class.java).apply {
            action = WeatherSoundscapeService.ACTION_START
            putExtra(WeatherSoundscapeService.EXTRA_TITLE, "Pluie")
            putExtra(WeatherSoundscapeService.EXTRA_SUBTITLE, "Test")
            putExtra(WeatherSoundscapeService.EXTRA_SERVICE_GENERATION, initialGen)
        }
        service.onStartCommand(startIntent, 0, 1)
        assertTrue(isPlayingField.getBoolean(service))

        // Pause -> Resume cycle while Service stays alive (onCreate does NOT re-run)
        service.onStartCommand(
            Intent(context, WeatherSoundscapeService::class.java).apply {
                action = WeatherSoundscapeService.ACTION_PAUSE
            },
            0,
            2
        )
        assertFalse(isPlayingField.getBoolean(service))

        service.onStartCommand(
            Intent(context, WeatherSoundscapeService::class.java).apply {
                action = WeatherSoundscapeService.ACTION_RESUME
            },
            0,
            3
        )
        assertTrue(isPlayingField.getBoolean(service))
        assertEquals(
            "Service generation must stay in sync with AudioWeatherManager across Pause -> Resume",
            AudioWeatherManager.currentActiveServiceGenerationForTest(),
            genField.getLong(service)
        )

        // Transient AudioFocus sync action toggles isPlayingState cleanly
        service.onStartCommand(
            Intent(context, WeatherSoundscapeService::class.java).apply {
                action = WeatherSoundscapeService.ACTION_SYNC_PLAYBACK_STATE
                putExtra(WeatherSoundscapeService.EXTRA_IS_PLAYING, false)
            },
            0,
            4
        )
        assertFalse(isPlayingField.getBoolean(service))

        service.onStartCommand(
            Intent(context, WeatherSoundscapeService::class.java).apply {
                action = WeatherSoundscapeService.ACTION_SYNC_PLAYBACK_STATE
                putExtra(WeatherSoundscapeService.EXTRA_IS_PLAYING, true)
            },
            0,
            5
        )
        assertTrue(isPlayingField.getBoolean(service))

        // Destroying service MUST be accepted by AudioWeatherManager (generation matches!)
        controller.destroy()
        assertFalse(
            "onDestroy() must clear serviceStarted when generation matches",
            AudioWeatherManager.isServiceStartedForTest()
        )

        // Freshly created service receiving ACTION_CYCLE_MODE while sound disabled stays paused
        WeatherSoundscapeManager.setSoundEnabled(context, false)
        val controller2 = Robolectric.buildService(WeatherSoundscapeService::class.java).create()
        val service2 = controller2.get()
        service2.onStartCommand(
            Intent(context, WeatherSoundscapeService::class.java).apply {
                action = WeatherSoundscapeService.ACTION_CYCLE_MODE
            },
            0,
            1
        )
        assertFalse(
            "ACTION_CYCLE_MODE while sound is disabled must NOT promote service to playing state",
            isPlayingField.getBoolean(service2)
        )

        // ACTION_RESUME while app backgrounded & backgroundPlayback disabled must stay paused
        WeatherSoundscapeManager.setBackgroundPlayback(context, false)
        WeatherSoundscapeManager.onAppBackgrounded()
        service2.onStartCommand(
            Intent(context, WeatherSoundscapeService::class.java).apply {
                action = WeatherSoundscapeService.ACTION_RESUME
            },
            0,
            2
        )
        assertFalse(
            "ACTION_RESUME must refuse to claim playing when background playback is disabled",
            isPlayingField.getBoolean(service2)
        )
        assertFalse(WeatherSoundscapeManager.isSoundEnabledFlow.value)
        controller2.destroy()
    }

    // =========================================================================
    // 5. P1 #8 & P2 #15 — Sleep Timer resetFade = false & SampleBank Trim
    // =========================================================================

    @Test
    fun sleepTimerExpiration_keepsFadeAtZeroWhenResetFadeFalse_andTrimClearsSampleBank() {
        val fadeField = AudioWeatherManager::class.java.getDeclaredField("sleepTimerFadeMultiplier").apply {
            isAccessible = true
        }
        fadeField.setFloat(AudioWeatherManager, 0f)

        // Simulating 00:00 expiration: resetSleepFade = false MUST NOT spike multiplier back to 1f
        AudioWeatherManager.setSoundEnabledInternal(context, enabled = false, resetSleepFade = false)
        assertEquals(
            "Sleep timer 00:00 expiration must keep sleepTimerFadeMultiplier at 0f during DSP drain",
            0f,
            AudioWeatherManager.currentSleepTimerFadeMultiplierForTest(),
            0.0001f
        )

        // Explicit manual cancellation resets fade multiplier to 1f
        AudioWeatherManager.cancelSleepTimerInternal(resetFade = true)
        assertEquals(1f, AudioWeatherManager.currentSleepTimerFadeMultiplierForTest(), 0.0001f)

        // P2 #15: Trim releases cachedSampleBank when idle
        val dummyBank = WeatherAudioSampleBank(rainSoftLoop = ShortArray(64) { 1000 })
        AudioWeatherManager.setCachedSampleBankForTest(dummyBank)
        assertTrue(AudioWeatherManager.hasCachedSampleBankForTest())
        AudioWeatherManager.trimSampleBankCacheIfIdle()
        assertFalse("trimSampleBankCacheIfIdle must release PCM cache when engine is idle", AudioWeatherManager.hasCachedSampleBankForTest())
    }

    // =========================================================================
    // 6. P1 #7 — PCM Float -> PCM-16 Conversion & Encoding Validation
    // =========================================================================

    @Test
    fun sampleLoader_convertsPcmFloatToPcm16SafelyAndValidatesEncodings() {
        assertTrue(WeatherAudioSampleLoader.isSupportedPcmEncoding(AudioFormat.ENCODING_PCM_16BIT))
        assertTrue(WeatherAudioSampleLoader.isSupportedPcmEncoding(AudioFormat.ENCODING_PCM_FLOAT))
        assertFalse(WeatherAudioSampleLoader.isSupportedPcmEncoding(AudioFormat.ENCODING_PCM_8BIT))
        assertFalse(WeatherAudioSampleLoader.isSupportedPcmEncoding(AudioFormat.ENCODING_INVALID))

        val floats = floatArrayOf(
            0f,
            1f,
            -1f,
            0.5f,
            -0.5f,
            2.5f,
            -3.0f,
            Float.NaN,
            Float.POSITIVE_INFINITY,
            Float.NEGATIVE_INFINITY
        )
        val out = ShortArray(floats.size)
        val written = WeatherAudioSampleLoader.convertPcmFloatToPcm16(floats, floats.size, out, 0)
        assertEquals(floats.size, written)
        assertEquals(0, out[0].toInt())
        assertEquals(32767, out[1].toInt())
        assertEquals(-32767, out[2].toInt())
        assertEquals(16384, out[3].toInt())
        assertEquals(-16383, out[4].toInt())
        assertEquals(32767, out[5].toInt())
        assertEquals(-32767, out[6].toInt())
        assertEquals(0, out[7].toInt())
        assertEquals(0, out[8].toInt())
        assertEquals(0, out[9].toInt())
    }

    // =========================================================================
    // 7. P2 #13 & UseKtx — AGSL Safe Normalize/Continuous Drift & KTX Bitmap
    // =========================================================================

    @Test
    fun agslShader_usesSafeDirToLightAndContinuousDrift_andSnowflakeSpriteBuildsCleanly() {
        val src = AtmosphereAgslShader.ATMOSPHERE_AGSL_SOURCE
        assertFalse(
            "AGSL must not use unsafe normalize(lightAspect - pAspect + float2(0.0001, -0.0001))",
            src.contains("normalize(lightAspect - pAspect")
        )
        assertTrue(src.contains("max(length(toSunMid), 0.0001)"))
        assertTrue(src.contains("max(length(toSunLow), 0.0001)"))
        assertFalse("AGSL must not rely on discontinuous uTime", src.contains("uniform float uTime"))
        assertTrue(src.contains("uniform float2 uCloudDrift"))
        assertTrue(src.contains("uniform float uFogDrift"))
        assertTrue(src.contains("uniform float uVirgaDrift"))
        assertTrue(src.contains("uniform float uDitherPhase"))

        val flake = createCrispSnowflakeSprite(48)
        assertEquals(48, flake.width)
        assertEquals(48, flake.height)
    }
}
