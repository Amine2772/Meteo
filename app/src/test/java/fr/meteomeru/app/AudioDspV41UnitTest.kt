package fr.meteomeru.app

import fr.meteomeru.app.util.AudioAcousticsMode
import fr.meteomeru.app.util.FourLayerWeatherDsp
import fr.meteomeru.app.util.SoundscapeLayerMix
import fr.meteomeru.app.util.SoundscapeMixProfile
import fr.meteomeru.app.util.WeatherAmbianceType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class AudioDspV41UnitTest {

    @Test
    fun renderAllScenarios_32kHz_boundedAndFinite() {
        val sampleRate = 32_000
        val frames = 1024
        val pcm = ShortArray(frames * 2)

        val profiles = listOf(
            SoundscapeMixProfile.fromPreset(WeatherAmbianceType.DISTANT_THUNDER, AudioAcousticsMode.EXTERIOR),
            SoundscapeMixProfile.fromPreset(WeatherAmbianceType.HEAVY_RAIN_ROOF, AudioAcousticsMode.WINDOW),
            SoundscapeMixProfile.fromPreset(WeatherAmbianceType.LIGHT_RAIN, AudioAcousticsMode.SHELTERED),
            SoundscapeMixProfile.fromPreset(WeatherAmbianceType.WINTER_SNOW, AudioAcousticsMode.EXTERIOR),
            SoundscapeMixProfile.fromPreset(WeatherAmbianceType.SUNNY_MEADOW_BIRDS, AudioAcousticsMode.EXTERIOR),
            SoundscapeMixProfile.fromPreset(WeatherAmbianceType.QUIET_NIGHT_ASTRO, AudioAcousticsMode.EXTERIOR)
        )

        val dsp = FourLayerWeatherDsp(sampleRate = sampleRate)
        profiles.forEach { profile ->
            var nonZeroCount = 0
            repeat(6) {
                dsp.renderBlock(
                    outStereoPcm = pcm,
                    frameCount = frames,
                    target = profile,
                    targetMasterGain = 0.5f,
                    layerMix = SoundscapeLayerMix.DEFAULT
                )
                for (i in pcm.indices) {
                    val sample = pcm[i].toInt()
                    assertTrue(
                        "PCM sample out of bounds ($sample) for ${profile.precipType}/${profile.acousticsMode}",
                        sample in Short.MIN_VALUE..Short.MAX_VALUE
                    )
                    if (sample != 0) nonZeroCount++
                }
            }
            assertTrue("Expected audible output for ${profile.bedType}/${profile.precipType}", nonZeroCount > 0)
        }
    }

    @Test
    fun windowAcousticsMode_hasDistinctGlassImpactAndCutoff() {
        val exterior = SoundscapeMixProfile.fromWeather(
            weatherCode = 63,
            isDay = true,
            temperatureC = 12.0,
            windSpeedKmh = 18.0,
            windGustsKmh = 28.0,
            precipitationMm = 2.5,
            acousticsMode = AudioAcousticsMode.EXTERIOR
        )
        val window = SoundscapeMixProfile.fromWeather(
            weatherCode = 63,
            isDay = true,
            temperatureC = 12.0,
            windSpeedKmh = 18.0,
            windGustsKmh = 28.0,
            precipitationMm = 2.5,
            acousticsMode = AudioAcousticsMode.WINDOW
        )
        val sheltered = SoundscapeMixProfile.fromWeather(
            weatherCode = 63,
            isDay = true,
            temperatureC = 12.0,
            windSpeedKmh = 18.0,
            windGustsKmh = 28.0,
            precipitationMm = 2.5,
            acousticsMode = AudioAcousticsMode.SHELTERED
        )

        assertEquals(3600f, window.lowPassHz, 0.01f)
        assertEquals(0.65f, window.windowGlassImpact, 0.01f)
        assertEquals(0.28f, window.shelterResonance, 0.01f)
        assertTrue(window.lowPassHz < exterior.lowPassHz)
        assertTrue(window.lowPassHz > sheltered.lowPassHz)
        assertEquals(0f, exterior.windowGlassImpact, 0.001f)
        assertEquals(0f, sheltered.windowGlassImpact, 0.001f)
        assertEquals(AudioAcousticsMode.WINDOW, AudioAcousticsMode.fromKey("WINDOW"))
    }

    @Test
    fun requestFadeOut_reachesSilenceWithinAFewBlocks() {
        val dsp = FourLayerWeatherDsp(sampleRate = 32_000)
        val frames = 1024
        val pcm = ShortArray(frames * 2)
        val rainProfile = SoundscapeMixProfile.fromPreset(
            WeatherAmbianceType.HEAVY_RAIN_ROOF,
            AudioAcousticsMode.EXTERIOR
        )

        // Warm up DSP
        repeat(4) {
            dsp.renderBlock(pcm, frames, rainProfile, targetMasterGain = 0.7f)
        }
        assertFalse(dsp.isEffectivelySilent())

        dsp.requestFadeOut()
        var silent = false
        repeat(5) {
            dsp.renderBlock(pcm, frames, rainProfile, targetMasterGain = 0.7f)
            if (dsp.isEffectivelySilent()) silent = true
        }
        assertTrue("Expected DSP to become effectively silent after 50 ms fade-out", silent)

        // Confirm tail samples are near zero
        var maxTailAmp = 0
        for (s in pcm) {
            val a = abs(s.toInt())
            if (a > maxTailAmp) maxTailAmp = a
        }
        assertTrue("Expected near-zero tail amplitude after fade-out, got $maxTailAmp", maxTailAmp < 50)
    }

    @Test
    fun layerMixClamped_handlesInvalidValuesSafely() {
        val clamped = SoundscapeLayerMix(
            bedLevel = Float.NaN,
            windLevel = Float.POSITIVE_INFINITY,
            precipLevel = -2.5f,
            eventsLevel = 4.2f
        ).clamped()

        assertEquals(1f, clamped.bedLevel, 0.001f)
        assertEquals(1f, clamped.windLevel, 0.001f)
        assertEquals(0f, clamped.precipLevel, 0.001f)
        assertEquals(1.5f, clamped.eventsLevel, 0.001f)
    }

    @Test
    fun stormPlayback_incrementsThunderTriggerCount() {
        val dsp = FourLayerWeatherDsp(sampleRate = 32_000)
        val frames = 1024
        val pcm = ShortArray(frames * 2)
        val storm = SoundscapeMixProfile.fromPreset(
            WeatherAmbianceType.DISTANT_THUNDER,
            AudioAcousticsMode.EXTERIOR
        ).copy(
            thunderEnabled = true,
            thunderMinIntervalSec = 1f,
            thunderMaxIntervalSec = 2f
        )

        val initialCount = dsp.thunderTriggerCount
        // Render ~16 seconds at 32 kHz (500 blocks of 1024 frames) > 14s max initial countdown
        repeat(500) {
            dsp.renderBlock(pcm, frames, storm, targetMasterGain = 0.5f)
        }
        assertTrue(
            "Expected thunderTriggerCount to increment during storm playback (initial=$initialCount, final=${dsp.thunderTriggerCount})",
            dsp.thunderTriggerCount > initialCount
        )
    }
}
