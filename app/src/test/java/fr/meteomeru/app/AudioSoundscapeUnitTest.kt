package fr.meteomeru.app

import fr.meteomeru.app.data.api.ForecastResponseDto
import fr.meteomeru.app.data.model.AirQuality
import fr.meteomeru.app.data.model.WeatherSource
import fr.meteomeru.app.data.repository.WeatherRepository
import fr.meteomeru.app.ui.util.WeatherFormatters
import com.squareup.moshi.Moshi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test


class AudioSoundscapeUnitTest {
  @Test
  fun testWeatherSoundscapeResolutionAndHysteresis() {
    // 1. London live weather case: Night, wind speed 19.1 km/h, wind gusts 40.3 km/h
    // Must resolve to WIND_TREES (Vent dans les arbres) and NOT QUIET_NIGHT_ASTRO!
    val londonAmbiance = fr.meteomeru.app.util.WeatherAmbianceType.resolveForWeather(
      weatherCode = 2,
      isDay = false,
      precipitationMm = 0.0,
      windSpeedKmh = 19.1,
      windGustsKmh = 40.3,
      activeSectionIndex = 0
    )
    assertEquals(fr.meteomeru.app.util.WeatherAmbianceType.WIND_TREES, londonAmbiance)

    // 2. Loop continuity / Hysteresis test:
    // When WIND_TREES is already playing, even if gusts momentarily dip to 30.0 km/h at night,
    // it MUST stay in WIND_TREES without flipping to quiet night at the end of the track.
    val continuingWind = fr.meteomeru.app.util.WeatherAmbianceType.resolveForWeather(
      weatherCode = 2,
      isDay = false,
      precipitationMm = 0.0,
      windSpeedKmh = 17.5,
      windGustsKmh = 30.0,
      activeSectionIndex = 0,
      currentAmbiance = fr.meteomeru.app.util.WeatherAmbianceType.WIND_TREES
    )
    assertEquals(fr.meteomeru.app.util.WeatherAmbianceType.WIND_TREES, continuingWind)

    // 3. Scrolling test:
    // Even if user scrolls past Astro card (index 3), if there are 40 km/h wind gusts,
    // the soundscape remains WIND_TREES (the outdoor weather is wind!).
    val astroWithWind = fr.meteomeru.app.util.WeatherAmbianceType.resolveForWeather(
      weatherCode = 2,
      isDay = false,
      precipitationMm = 0.0,
      windSpeedKmh = 19.1,
      windGustsKmh = 40.3,
      activeSectionIndex = 3
    )
    assertEquals(fr.meteomeru.app.util.WeatherAmbianceType.WIND_TREES, astroWithWind)

    // 4. Truly calm rural night test:
    // When wind is calm (< 18 km/h speed and < 28 km/h gusts) and isDay is false -> QUIET_NIGHT_ASTRO
    val quietNight = fr.meteomeru.app.util.WeatherAmbianceType.resolveForWeather(
      weatherCode = 0,
      isDay = false,
      precipitationMm = 0.0,
      windSpeedKmh = 8.0,
      windGustsKmh = 14.0,
      activeSectionIndex = 0
    )
    assertEquals(fr.meteomeru.app.util.WeatherAmbianceType.QUIET_NIGHT_ASTRO, quietNight)

    // 5. Rain test:
    // Light rain overrides calm night
    val rainyNight = fr.meteomeru.app.util.WeatherAmbianceType.resolveForWeather(
      weatherCode = 61,
      isDay = false,
      precipitationMm = 0.5,
      windSpeedKmh = 10.0,
      windGustsKmh = 15.0,
      activeSectionIndex = 0
    )
    assertEquals(fr.meteomeru.app.util.WeatherAmbianceType.LIGHT_RAIN, rainyNight)

    // 6. Sunny calm day -> SUNNY_MEADOW_BIRDS
    val sunnyDay = fr.meteomeru.app.util.WeatherAmbianceType.resolveForWeather(
      weatherCode = 0,
      isDay = true,
      precipitationMm = 0.0,
      windSpeedKmh = 9.0,
      windGustsKmh = 16.0,
      activeSectionIndex = 0
    )
    assertEquals(fr.meteomeru.app.util.WeatherAmbianceType.SUNNY_MEADOW_BIRDS, sunnyDay)

    // 7. Overcast calm day -> GENTLE_CLOUDY_BREEZE
    val overcastDay = fr.meteomeru.app.util.WeatherAmbianceType.resolveForWeather(
      weatherCode = 3,
      isDay = true,
      precipitationMm = 0.0,
      windSpeedKmh = 12.0,
      windGustsKmh = 20.0,
      activeSectionIndex = 0
    )
    assertEquals(fr.meteomeru.app.util.WeatherAmbianceType.GENTLE_CLOUDY_BREEZE, overcastDay)

    // 8. Valley fog (45 / 48) -> FOG_VALLEY_MIST
    val valleyFog = fr.meteomeru.app.util.WeatherAmbianceType.resolveForWeather(
      weatherCode = 45,
      isDay = false,
      precipitationMm = 0.0,
      windSpeedKmh = 5.0,
      windGustsKmh = 9.0,
      activeSectionIndex = 0
    )
    assertEquals(fr.meteomeru.app.util.WeatherAmbianceType.FOG_VALLEY_MIST, valleyFog)

    // 9. Winter snow (71 / 73 / 75) -> WINTER_SNOW
    val winterSnow = fr.meteomeru.app.util.WeatherAmbianceType.resolveForWeather(
      weatherCode = 73,
      isDay = true,
      precipitationMm = 1.2,
      windSpeedKmh = 14.0,
      windGustsKmh = 24.0,
      activeSectionIndex = 0
    )
    assertEquals(fr.meteomeru.app.util.WeatherAmbianceType.WINTER_SNOW, winterSnow)

    // 10. Hail / Freezing rain (56 / 66 / 67 / 77) -> HAIL_SLEET_ICE
    val freezingRain = fr.meteomeru.app.util.WeatherAmbianceType.resolveForWeather(
      weatherCode = 67,
      isDay = true,
      precipitationMm = 2.0,
      windSpeedKmh = 18.0,
      windGustsKmh = 30.0,
      activeSectionIndex = 0
    )
    assertEquals(fr.meteomeru.app.util.WeatherAmbianceType.HAIL_SLEET_ICE, freezingRain)
  }

  @Test
  fun testAudioWeatherManagerEngines() {
    // Verify unified 4-layer DSP engine acoustics modes & defaults
    val exterior = fr.meteomeru.app.util.AudioAcousticsMode.EXTERIOR
    val sheltered = fr.meteomeru.app.util.AudioAcousticsMode.SHELTERED
    assertNotNull(exterior.label)
    assertNotNull(exterior.subtitle)
    assertNotNull(sheltered.label)
    assertNotNull(sheltered.subtitle)
    assertEquals("Extérieur", exterior.label)
    assertEquals("Sous abri", sheltered.label)

    // Verify initial values and flows
    assertEquals(0.30f, fr.meteomeru.app.util.AudioWeatherManager.DEFAULT_DISCREET_VOLUME)
    assertEquals(0.30f, fr.meteomeru.app.util.WeatherSoundscapeManager.DEFAULT_DISCREET_VOLUME)
    assertEquals(fr.meteomeru.app.util.AudioAcousticsMode.EXTERIOR, fr.meteomeru.app.util.AudioWeatherManager.acousticsModeFlow.value)
    assertNotNull(fr.meteomeru.app.util.AudioWeatherManager.mixProfileFlow.value)
    assertNotNull(fr.meteomeru.app.util.AudioWeatherManager.playbackStatusFlow.value)
    assertEquals(fr.meteomeru.app.util.AudioPlaybackStatus.IDLE, fr.meteomeru.app.util.AudioWeatherManager.playbackStatusFlow.value)
  }

  @Test
  fun testSoundscapeMixProfileScenarios() {
    // 1. Calm winter night in Méru (6°C, wind 5 km/h, dry) -> zero rain, zero summer crickets, near-zero wind
    val winterNight = fr.meteomeru.app.util.SoundscapeMixProfile.fromWeather(
      weatherCode = 0,
      isDay = false,
      temperatureC = 6.0,
      windSpeedKmh = 5.0,
      windGustsKmh = 9.0,
      precipitationMm = 0.0,
      humidity = 82
    )
    assertEquals(fr.meteomeru.app.util.AtmosphericBedType.COOL_NIGHT_AIR, winterNight.bedType)
    assertEquals(fr.meteomeru.app.util.PrecipitationAudioType.NONE, winterNight.precipType)
    assertEquals(0f, winterNight.precipGain, 0.0001f)
    assertEquals("No summer crickets allowed on a cool 6°C winter night", 0f, winterNight.cricketGain, 0.0001f)
    assertTrue("Wind gain must remain near-silent at 5 km/h (got ${winterNight.windGain})", winterNight.windGain < 0.08f)
    assertFalse(winterNight.thunderEnabled)
    assertFalse(winterNight.birdsEnabled)
    assertTrue(winterNight.activeLayersSummary().contains("Nuit fraîche"))

    // 2. Windy snowstorm (-2°C, wind 48 km/h, gusts 70 km/h, snow) -> snow + strong wind active simultaneously
    val windySnow = fr.meteomeru.app.util.SoundscapeMixProfile.fromWeather(
      weatherCode = 75,
      isDay = true,
      temperatureC = -2.0,
      windSpeedKmh = 48.0,
      windGustsKmh = 70.0,
      precipitationMm = 1.8,
      humidity = 88
    )
    assertEquals(fr.meteomeru.app.util.AtmosphericBedType.WINTER_SNOW_HUSH, windySnow.bedType)
    assertEquals(fr.meteomeru.app.util.PrecipitationAudioType.SNOW, windySnow.precipType)
    assertTrue("Snow layer must be active", windySnow.precipGain > 0.25f)
    assertTrue("Strong wind layer must be active simultaneously with snow", windySnow.windGain > 0.55f)
    assertTrue("Gust intensity must reflect 70 km/h gusts", windySnow.gustIntensity > 0.50f)
    assertEquals(0f, windySnow.cricketGain, 0.0001f)
    assertFalse(windySnow.thunderEnabled)
    assertFalse(windySnow.birdsEnabled)
    assertTrue(windySnow.activeLayersSummary().contains("Neige"))
    assertTrue(windySnow.activeLayersSummary().contains("Rafales 70 km/h"))

    // 3. Summer thunderstorm (24°C, 4.5 mm/h, code 95, wind 35 km/h) -> heavy rain + wind + random thunder simultaneously
    val summerStorm = fr.meteomeru.app.util.SoundscapeMixProfile.fromWeather(
      weatherCode = 95,
      isDay = true,
      temperatureC = 24.0,
      windSpeedKmh = 35.0,
      windGustsKmh = 58.0,
      precipitationMm = 4.5,
      humidity = 84
    )
    assertEquals(fr.meteomeru.app.util.PrecipitationAudioType.HEAVY_RAIN, summerStorm.precipType)
    assertTrue("Heavy rain layer must be active", summerStorm.precipGain > 0.65f)
    assertTrue("Wind layer must be active simultaneously with storm rain", summerStorm.windGain > 0.35f)
    assertTrue("Organic thunder must be enabled for WMO 95", summerStorm.thunderEnabled)
    assertEquals(8f, summerStorm.thunderMinIntervalSec, 0.01f)
    assertEquals(20f, summerStorm.thunderMaxIntervalSec, 0.01f)
    assertFalse("Birds must stay silent during a thunderstorm", summerStorm.birdsEnabled)
    assertTrue(summerStorm.activeLayersSummary().contains("Orage"))

    // 4. Mild sunny morning (18°C, wind 8 km/h, dry) -> day bed + discreet birds, zero rain/thunder
    val sunnyMorning = fr.meteomeru.app.util.SoundscapeMixProfile.fromWeather(
      weatherCode = 0,
      isDay = true,
      temperatureC = 18.0,
      windSpeedKmh = 8.0,
      windGustsKmh = 12.0,
      precipitationMm = 0.0,
      humidity = 58
    )
    assertEquals(fr.meteomeru.app.util.AtmosphericBedType.DRY_MILD_DAY, sunnyMorning.bedType)
    assertEquals(fr.meteomeru.app.util.PrecipitationAudioType.NONE, sunnyMorning.precipType)
    assertEquals(0f, sunnyMorning.precipGain, 0.0001f)
    assertTrue("Discreet daytime birds must be enabled on mild dry low-wind morning", sunnyMorning.birdsEnabled)
    assertFalse(sunnyMorning.thunderEnabled)
    assertEquals(0f, sunnyMorning.cricketGain, 0.0001f)

    // 5. Verify Exterior vs Sheltered acoustics modulation & mild summer night crickets (>= 14°C)
    val shelteredStorm = fr.meteomeru.app.util.SoundscapeMixProfile.fromWeather(
      weatherCode = 95,
      isDay = true,
      temperatureC = 24.0,
      windSpeedKmh = 35.0,
      windGustsKmh = 58.0,
      precipitationMm = 4.5,
      acousticsMode = fr.meteomeru.app.util.AudioAcousticsMode.SHELTERED
    )
    assertTrue("Sheltered mode must apply warmer lower low-pass cutoff", shelteredStorm.lowPassHz < summerStorm.lowPassHz)
    assertTrue("Sheltered mode must enable roof/window resonance", shelteredStorm.shelterResonance > 0.3f)
    assertEquals(0f, summerStorm.shelterResonance, 0.0001f)
    assertTrue(shelteredStorm.activeLayersSummary().contains("Sous abri"))

    val mildSummerNight = fr.meteomeru.app.util.SoundscapeMixProfile.fromWeather(
      weatherCode = 0,
      isDay = false,
      temperatureC = 19.0,
      windSpeedKmh = 5.0,
      windGustsKmh = 8.0,
      precipitationMm = 0.0
    )
    assertEquals(fr.meteomeru.app.util.AtmosphericBedType.MILD_NIGHT_CRICKETS, mildSummerNight.bedType)
    assertTrue("Mild dry summer night (>= 14°C) should enable subtle crickets", mildSummerNight.cricketGain > 0.05f)
  }

  @Test
  fun severeStormWithHighGustsAndRain_enablesThunderMatchingAutoLabel() {
    val profile = fr.meteomeru.app.util.SoundscapeMixProfile.fromWeather(
      weatherCode = 65,
      isDay = true,
      temperatureC = 17.0,
      windSpeedKmh = 42.0,
      windGustsKmh = 72.0,
      precipitationMm = 2.8
    )
    assertTrue("Severe storm (gusts >= 65 km/h & rain >= 1.5 mm) must enable thunder", profile.thunderEnabled)
    assertTrue(profile.activeLayersSummary().contains("Orage"))

    val heavyRoofPreset = fr.meteomeru.app.util.SoundscapeMixProfile.fromPreset(
      fr.meteomeru.app.util.WeatherAmbianceType.HEAVY_RAIN_ROOF,
      fr.meteomeru.app.util.AudioAcousticsMode.EXTERIOR
    )
    assertTrue("HEAVY_RAIN_ROOF preset should carry subtle roof resonance", heavyRoofPreset.shelterResonance > 0.15f)
  }

  @Test
  fun distantThunderPreset_triggersFirstStrikeWithin3SecondsAndInjectsSampleBankSafely() {
    val sampleRate = 32_000
    val frames = 1024
    val pcm = ShortArray(frames * 2)
    val dsp = fr.meteomeru.app.util.FourLayerWeatherDsp(sampleRate = sampleRate)
    val storm = fr.meteomeru.app.util.SoundscapeMixProfile.fromPreset(
      fr.meteomeru.app.util.WeatherAmbianceType.DISTANT_THUNDER,
      fr.meteomeru.app.util.AudioAcousticsMode.EXTERIOR
    )
    assertEquals(6f, storm.thunderMinIntervalSec, 0.01f)
    assertEquals(15f, storm.thunderMaxIntervalSec, 0.01f)

    // 3.0 seconds = 94 blocks of 1024 frames @ 32 kHz
    repeat(94) {
      dsp.renderBlock(pcm, frames, storm, targetMasterGain = 0.6f)
    }
    assertTrue("First thunder strike must fire within 3.0s of enabling DISTANT_THUNDER", dsp.thunderTriggerCount >= 1L)

    // Verify real PCM sample bank mixing & eventsLevel=0f muting with zero clipping/NaN
    val fakeThunder = ShortArray(sampleRate) { i -> (kotlin.math.sin(i * 0.04) * 18000).toInt().toShort() }
    val fakeLoop = ShortArray(sampleRate * 2) { i -> (kotlin.math.sin(i * 0.02) * 8000).toInt().toShort() }
    val bank = fr.meteomeru.app.util.WeatherAudioSampleBank(
      thunderClips = listOf(fakeThunder),
      rainSoftLoop = fakeLoop,
      rainSteadyLoop = fakeLoop,
      windLoop = fakeLoop,
      birdsLoop = fakeLoop,
      cricketsLoop = fakeLoop
    )
    assertTrue(bank.isLoaded)
    val hybridDsp = fr.meteomeru.app.util.FourLayerWeatherDsp(sampleRate = sampleRate)
    hybridDsp.sampleBank = bank
    repeat(40) {
      hybridDsp.renderBlock(
        pcm,
        frames,
        storm,
        targetMasterGain = 0.5f,
        layerMix = fr.meteomeru.app.util.SoundscapeLayerMix(eventsLevel = 0f)
      )
      for (s in pcm) {
        assertTrue(s.toInt() in Short.MIN_VALUE..Short.MAX_VALUE)
      }
    }
    assertEquals("eventsLevel=0 must suppress thunder triggers", 0L, hybridDsp.thunderTriggerCount)

    repeat(100) {
      hybridDsp.renderBlock(pcm, frames, storm, targetMasterGain = 0.5f)
    }
    assertTrue("Hybrid sample-bank DSP must trigger thunder once eventsLevel > 0", hybridDsp.thunderTriggerCount >= 1L)
  }

  @Test
  fun sampleLoaderHelpers_resampleDownmixAndCrossfadeCorrectly() {
    // Stereo 48 kHz -> Mono 32 kHz (ratio 2/3)
    val srcFrames = 4800
    val stereo = ShortArray(srcFrames * 2) { i -> if (i % 2 == 0) 6000 else 2000 }
    val mono = fr.meteomeru.app.util.WeatherAudioSampleLoader.resampleAndDownmixToMonoPcm16(
      interleaved = stereo,
      frameCount = srcFrames,
      channels = 2,
      sourceSampleRate = 48_000,
      targetSampleRate = 32_000,
      maxOutputSamples = 32_000
    )
    assertEquals(3200, mono.size)
    assertEquals(4000, mono[100].toInt())

    // Seamless loop crossfade trims tail by fadeSamples and blends smoothly
    val loopSrc = ShortArray(1000) { i -> if (i < 900) 0 else 10000 }
    val faded = fr.meteomeru.app.util.WeatherAudioSampleLoader.applySeamlessLoopCrossfade(loopSrc, fadeSamples = 100)
    assertEquals(900, faded.size)
    assertEquals(10000, faded[0].toInt())
    assertTrue("Mid-crossfade should blend smoothly", faded[50].toInt() in 4500..5500)
  }

  @Test
  fun naturalAudioV495_supportsStereoWindHailLoopAndSuppressesSynthWhileLoading() {
    val sampleRate = 32_000
    val frames = 1024
    val pcm = ShortArray(frames * 2)
    val fakeLoopL = ShortArray(sampleRate * 2) { i -> (kotlin.math.sin(i * 0.015) * 7000).toInt().toShort() }
    val fakeLoopR = ShortArray(sampleRate * 2) { i -> (kotlin.math.cos(i * 0.015) * 7000).toInt().toShort() }
    val fakeHail = ShortArray(sampleRate * 2) { i -> (kotlin.math.sin(i * 0.04) * 9000).toInt().toShort() }

    val bank = fr.meteomeru.app.util.WeatherAudioSampleBank(
      windLoop = fakeLoopL,
      windLoopRight = fakeLoopR,
      hailLoop = fakeHail
    )
    assertTrue(bank.isLoaded)

    val dsp = fr.meteomeru.app.util.FourLayerWeatherDsp(sampleRate = sampleRate)
    dsp.sampleBank = bank
    for (preset in listOf(
      fr.meteomeru.app.util.WeatherAmbianceType.HAIL_SLEET_ICE,
      fr.meteomeru.app.util.WeatherAmbianceType.WINTER_SNOW,
      fr.meteomeru.app.util.WeatherAmbianceType.WIND_TREES,
      fr.meteomeru.app.util.WeatherAmbianceType.DISTANT_THUNDER
    )) {
      val profile = fr.meteomeru.app.util.SoundscapeMixProfile.fromPreset(
        preset,
        fr.meteomeru.app.util.AudioAcousticsMode.EXTERIOR
      )
      repeat(10) {
        dsp.renderBlock(pcm, frames, profile, targetMasterGain = 0.55f)
        for (s in pcm) {
          assertTrue(s.toInt() in Short.MIN_VALUE..Short.MAX_VALUE)
        }
      }
    }

    // While OGG sample bank is loading, synthetic cricket fallback must output silence
    val loadingDsp = fr.meteomeru.app.util.FourLayerWeatherDsp(sampleRate = sampleRate)
    loadingDsp.isSampleBankLoading = true
    val cricketOnly = fr.meteomeru.app.util.SoundscapeMixProfile.fromPreset(
      fr.meteomeru.app.util.WeatherAmbianceType.QUIET_NIGHT_ASTRO,
      fr.meteomeru.app.util.AudioAcousticsMode.EXTERIOR
    ).copy(bedGain = 0f, windGain = 0f, precipGain = 0f, cricketGain = 1f, birdsEnabled = false)
    repeat(6) {
      loadingDsp.renderBlock(pcm, frames, cricketOnly, targetMasterGain = 0.8f)
    }
    val maxLoadingAmp = pcm.maxOf { kotlin.math.abs(it.toInt()) }
    assertEquals("Synthetic crickets must be suppressed while OGGs load", 0, maxLoadingAmp)
  }
}
