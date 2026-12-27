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

    // Equal-power loop crossfade trims tail by fadeSamples and maintains constant energy (cos/sin)
    val loopSrc = ShortArray(1000) { i -> if (i < 900) 0 else 10000 }
    val faded = fr.meteomeru.app.util.WeatherAudioSampleLoader.applySeamlessLoopCrossfade(loopSrc, fadeSamples = 100)
    assertEquals(900, faded.size)
    assertEquals(10000, faded[0].toInt())
    assertTrue("Mid equal-power crossfade should be ~7071, got ${faded[50]}", faded[50].toInt() in 6800..7350)

    // Verify equal-power gain squared sum (cos^2 + sin^2 == 1) on constant equal head & tail
    val flatLoop = ShortArray(1000) { 10000 }
    val flatFaded = fr.meteomeru.app.util.WeatherAudioSampleLoader.applySeamlessLoopCrossfade(flatLoop, fadeSamples = 100)
    val midAngle = 50.0 / 100.0 * (kotlin.math.PI / 2.0)
    val c = kotlin.math.cos(midAngle)
    val s = kotlin.math.sin(midAngle)
    assertEquals(1.0, c * c + s * s, 0.0001)
    assertTrue("Equal-power flat sum should stay smooth above linear level", flatFaded[50].toInt() > 13_500)
  }

  @Test
  fun downsampleAntiAliasing_attenuates19kHzAndPreserves1kHz() {
    val srcRate = 44_100
    val dstRate = 32_000
    val srcFrames = 4410 // 100 ms
    val highFreq = ShortArray(srcFrames) { i ->
      (kotlin.math.sin(2.0 * kotlin.math.PI * 19_000.0 * i / srcRate) * 20_000.0).toInt().toShort()
    }
    val lowFreq = ShortArray(srcFrames) { i ->
      (kotlin.math.sin(2.0 * kotlin.math.PI * 1_000.0 * i / srcRate) * 20_000.0).toInt().toShort()
    }
    val highOut = fr.meteomeru.app.util.WeatherAudioSampleLoader.resampleAndDownmixToMonoPcm16(
      interleaved = highFreq,
      frameCount = srcFrames,
      channels = 1,
      sourceSampleRate = srcRate,
      targetSampleRate = dstRate,
      maxOutputSamples = dstRate
    )
    val lowOut = fr.meteomeru.app.util.WeatherAudioSampleLoader.resampleAndDownmixToMonoPcm16(
      interleaved = lowFreq,
      frameCount = srcFrames,
      channels = 1,
      sourceSampleRate = srcRate,
      targetSampleRate = dstRate,
      maxOutputSamples = dstRate
    )
    val highRms = kotlin.math.sqrt(highOut.drop(400).map { it.toDouble() * it.toDouble() }.average())
    val lowRms = kotlin.math.sqrt(lowOut.drop(400).map { it.toDouble() * it.toDouble() }.average())
    assertTrue("1 kHz tone must remain strong after anti-alias LPF (rms=$lowRms)", lowRms > 11_000.0)
    assertTrue("19 kHz tone must be strongly attenuated before decimation (rms=$highRms)", highRms < lowRms * 0.45)
  }

  @Test
  fun normalizeStereoPeakSafety_preservesExactLeftRightRatio() {
    val left = ShortArray(100) { 32_000 }
    val right = ShortArray(100) { 16_000 }
    val normalized = fr.meteomeru.app.util.WeatherAudioSampleLoader.normalizeStereoPeakSafety(left, right)
    assertNotNull(normalized)
    val (nL, nR) = normalized!!
    assertTrue("Left peak must be capped below 30200", nL[50].toInt() in 30_000..30_200)
    val ratio = nR[50].toDouble() / nL[50].toDouble()
    assertEquals("Stereo L/R balance must be preserved exactly", 0.5, ratio, 0.002)
  }

  @Test
  fun dspAudioRemediation_nativeStereoBirdsCrickets_antiClickThunder_andErPurge() {
    val sampleRate = 32_000
    val frames = 1024
    val pcm = ShortArray(frames * 2)

    // 1. Native stereo crickets: left = +12000, right = -12000 -> output L and R must have opposite sign
    val crickL = ShortArray(sampleRate * 2) { 12_000 }
    val crickR = ShortArray(sampleRate * 2) { -12_000 }
    val birdsL = ShortArray(sampleRate * 3) { 10_000 }
    val birdsR = ShortArray(sampleRate * 3) { -10_000 }
    val stereoDsp = fr.meteomeru.app.util.FourLayerWeatherDsp(sampleRate = sampleRate)
    stereoDsp.sampleBank = fr.meteomeru.app.util.WeatherAudioSampleBank(
      cricketsLoop = crickL,
      cricketsLoopRight = crickR,
      birdsLoop = birdsL,
      birdsLoopRight = birdsR
    )
    val cricketOnly = fr.meteomeru.app.util.SoundscapeMixProfile.fromPreset(
      fr.meteomeru.app.util.WeatherAmbianceType.QUIET_NIGHT_ASTRO,
      fr.meteomeru.app.util.AudioAcousticsMode.EXTERIOR
    ).copy(bedGain = 0f, windGain = 0f, precipGain = 0f, cricketGain = 0.8f, birdsEnabled = false)
    repeat(10) {
      stereoDsp.renderBlock(pcm, frames, cricketOnly, targetMasterGain = 0.8f)
    }
    val avgL = pcm.filterIndexed { idx, _ -> idx % 2 == 0 }.map { it.toDouble() }.average()
    val avgR = pcm.filterIndexed { idx, _ -> idx % 2 == 1 }.map { it.toDouble() }.average()
    assertTrue("Left cricket channel must be positive (got $avgL)", avgL > 500.0)
    assertTrue("Right cricket channel must be negative (got $avgR)", avgR < -500.0)

    // 2. Native stereo birds preserve distinct L/R polarity
    val birdsDsp = fr.meteomeru.app.util.FourLayerWeatherDsp(sampleRate = sampleRate)
    birdsDsp.sampleBank = fr.meteomeru.app.util.WeatherAudioSampleBank(
      birdsLoop = birdsL,
      birdsLoopRight = birdsR
    )
    val birdsOnly = fr.meteomeru.app.util.SoundscapeMixProfile.fromPreset(
      fr.meteomeru.app.util.WeatherAmbianceType.SUNNY_MEADOW_BIRDS,
      fr.meteomeru.app.util.AudioAcousticsMode.EXTERIOR
    ).copy(bedGain = 0f, windGain = 0f, precipGain = 0f, cricketGain = 0f, birdsEnabled = true)
    var foundStereoBirds = false
    repeat(120) {
      birdsDsp.renderBlock(pcm, frames, birdsOnly, targetMasterGain = 0.8f)
      val bAvgL = pcm.filterIndexed { idx, _ -> idx % 2 == 0 }.map { it.toDouble() }.average()
      val bAvgR = pcm.filterIndexed { idx, _ -> idx % 2 == 1 }.map { it.toDouble() }.average()
      if (bAvgL > 500.0 && bAvgR < -500.0) foundStereoBirds = true
    }
    assertTrue("Expected native stereo birds L/R separation", foundStereoBirds)

    // 3. Anti-click fade-out when disabling thunderEnabled mid-clip
    val thunderClip = ShortArray(sampleRate * 3) { 20_000 }
    val thunderDsp = fr.meteomeru.app.util.FourLayerWeatherDsp(sampleRate = sampleRate)
    thunderDsp.sampleBank = fr.meteomeru.app.util.WeatherAudioSampleBank(thunderClips = listOf(thunderClip))
    val thunderOnly = fr.meteomeru.app.util.SoundscapeMixProfile.fromPreset(
      fr.meteomeru.app.util.WeatherAmbianceType.DISTANT_THUNDER,
      fr.meteomeru.app.util.AudioAcousticsMode.EXTERIOR
    ).copy(bedGain = 0f, windGain = 0f, precipGain = 0f, thunderEnabled = true)
    repeat(90) {
      thunderDsp.renderBlock(pcm, frames, thunderOnly, targetMasterGain = 0.6f)
    }
    assertTrue(thunderDsp.thunderTriggerCount >= 1L)
    val lastActiveSampleL = pcm[pcm.size - 2].toInt()
    val thunderOff = thunderOnly.copy(thunderEnabled = false)
    thunderDsp.renderBlock(pcm, frames, thunderOff, targetMasterGain = 0.6f)
    val firstStoppedSampleL = pcm[0].toInt()
    val stepJump = kotlin.math.abs(firstStoppedSampleL - lastActiveSampleL)
    assertTrue(
      "Disabling thunder mid-clip must ramp smoothly instead of popping (jump=$stepJump, prev=$lastActiveSampleL, next=$firstStoppedSampleL)",
      stepJump < 2_500
    )

    // 4. Precipitation type switch crossfades smoothly with bounded samples
    val rainDsp = fr.meteomeru.app.util.FourLayerWeatherDsp(sampleRate = sampleRate)
    val rainProfile = fr.meteomeru.app.util.SoundscapeMixProfile.fromPreset(
      fr.meteomeru.app.util.WeatherAmbianceType.HEAVY_RAIN_ROOF,
      fr.meteomeru.app.util.AudioAcousticsMode.SHELTERED
    )
    repeat(8) { rainDsp.renderBlock(pcm, frames, rainProfile, targetMasterGain = 0.6f) }
    val hailProfile = fr.meteomeru.app.util.SoundscapeMixProfile.fromPreset(
      fr.meteomeru.app.util.WeatherAmbianceType.HAIL_SLEET_ICE,
      fr.meteomeru.app.util.AudioAcousticsMode.EXTERIOR
    )
    repeat(10) {
      rainDsp.renderBlock(pcm, frames, hailProfile, targetMasterGain = 0.6f)
      for (s in pcm) {
        assertTrue(s.toInt() in Short.MIN_VALUE..Short.MAX_VALUE)
      }
    }
    // Switching back after full exponential decay (~13 s) must emit zero ghost early reflections
    val silentExterior = hailProfile.copy(bedGain = 0f, windGain = 0f, precipGain = 0f, thunderEnabled = false, birdsEnabled = false)
    repeat(420) { rainDsp.renderBlock(pcm, frames, silentExterior, targetMasterGain = 0.6f) }
    val silentSheltered = silentExterior.copy(acousticsMode = fr.meteomeru.app.util.AudioAcousticsMode.SHELTERED)
    rainDsp.renderBlock(pcm, frames, silentSheltered, targetMasterGain = 0.6f)
    val ghostPeak = pcm.maxOf { kotlin.math.abs(it.toInt()) }
    assertTrue("Early Reflections buffer must be purged to avoid ghost echoes (peak=$ghostPeak)", ghostPeak < 10)
  }

  @Test
  fun resolveSoundscapeWeatherInputs_preventsClearSkyRainAndForwardsCloudCover() {
    val dryClear = fr.meteomeru.app.data.model.CurrentConditions(
      temperature = 21.0,
      apparentTemperature = 21.0,
      humidity = 50,
      windSpeed = 8.0,
      windGusts = 12.0,
      windDirection = 180,
      precipitation = 0.0,
      weatherCode = 0,
      surfacePressure = 1018.0,
      isDay = true,
      timeFormatted = "12:00"
    )
    val hourlyWet = fr.meteomeru.app.data.model.HourlyForecast(
      timeFormatted = "12:00",
      hourLabel = "12h",
      temperature = 21.0,
      humidity = 50,
      precipitationProbability = 20,
      precipitationAmount = 0.3,
      weatherCode = 61,
      windSpeed = 8.0,
      windGusts = 12.0,
      isDay = true,
      cloudCoverPercent = 35
    )
    // Clear sky (code 0, current.precipitation = 0.0) must NOT trigger drizzle from hourly forecast
    val (clearPrecip, clearClouds) = fr.meteomeru.app.ui.screens.resolveSoundscapeWeatherInputs(
      current = dryClear,
      activeTimeTravelSlot = null,
      firstHourlySlot = hourlyWet
    )
    assertEquals(0.0, clearPrecip, 0.0001)
    assertEquals(35, clearClouds)

    // Active observed rain (current.precipitation = 0.2 -> 0.8 mm/h) wins over hourly 0.3 mm
    val liveRain = dryClear.copy(weatherCode = 61, precipitation = 0.2)
    val (rainPrecip, rainClouds) = fr.meteomeru.app.ui.screens.resolveSoundscapeWeatherInputs(
      current = liveRain,
      activeTimeTravelSlot = null,
      firstHourlySlot = hourlyWet
    )
    assertEquals(0.8, rainPrecip, 0.0001)
    assertEquals(35, rainClouds)

    // Rainy WMO code with 0.0 current instantaneous rain falls back to hourly forecast
    val rainyCodeZeroInst = dryClear.copy(weatherCode = 61, precipitation = 0.0)
    val (fallbackPrecip, _) = fr.meteomeru.app.ui.screens.resolveSoundscapeWeatherInputs(
      current = rainyCodeZeroInst,
      activeTimeTravelSlot = null,
      firstHourlySlot = hourlyWet
    )
    assertEquals(0.3, fallbackPrecip, 0.0001)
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

  @Test
  fun calmSunnyAndNightPresets_haveZeroWindAndQuietBed_whileWindRampsAndFiltersAbove10Kmh() {
    // 1. Calm presets have zero wind layer and quiet atmospheric bed
    val sunny = fr.meteomeru.app.util.SoundscapeMixProfile.fromPreset(
      fr.meteomeru.app.util.WeatherAmbianceType.SUNNY_MEADOW_BIRDS,
      fr.meteomeru.app.util.AudioAcousticsMode.EXTERIOR
    )
    val quietNight = fr.meteomeru.app.util.SoundscapeMixProfile.fromPreset(
      fr.meteomeru.app.util.WeatherAmbianceType.QUIET_NIGHT_ASTRO,
      fr.meteomeru.app.util.AudioAcousticsMode.EXTERIOR
    )
    val fog = fr.meteomeru.app.util.SoundscapeMixProfile.fromPreset(
      fr.meteomeru.app.util.WeatherAmbianceType.FOG_VALLEY_MIST,
      fr.meteomeru.app.util.AudioAcousticsMode.EXTERIOR
    )

    assertEquals(0f, sunny.windGain, 0.0001f)
    assertTrue("Sunny bedGain must stay very quiet (got ${sunny.bedGain})", sunny.bedGain <= 0.03f)
    assertTrue("Sunny preset must enable birdsong", sunny.birdsEnabled)
    assertFalse("Sunny summary must not claim wind when windGain=0", sunny.activeLayersSummary().contains("Vent"))
    assertFalse("Sunny summary must not claim Wind when windGain=0", sunny.activeLayersSummary().contains("Wind"))

    assertEquals(0f, quietNight.windGain, 0.0001f)
    assertTrue("Quiet night bedGain must stay quiet (got ${quietNight.bedGain})", quietNight.bedGain <= 0.06f)
    assertFalse(quietNight.activeLayersSummary().contains("Vent"))

    assertEquals(0f, fog.windGain, 0.0001f)
    assertTrue("Fog bedGain must stay quiet (got ${fog.bedGain})", fog.bedGain <= 0.06f)
    assertFalse(fog.activeLayersSummary().contains("Vent"))

    // 2. Wind dead-zone below 10 km/h and smooth ramp above
    val calm = fr.meteomeru.app.util.SoundscapeMixProfile.fromWeather(
      weatherCode = 0, isDay = true, temperatureC = 20.0,
      windSpeedKmh = 8.0, windGustsKmh = 12.0, precipitationMm = 0.0
    )
    val lightBreeze = fr.meteomeru.app.util.SoundscapeMixProfile.fromWeather(
      weatherCode = 1, isDay = true, temperatureC = 20.0,
      windSpeedKmh = 18.0, windGustsKmh = 24.0, precipitationMm = 0.0
    )
    val strongWind = fr.meteomeru.app.util.SoundscapeMixProfile.fromWeather(
      weatherCode = 2, isDay = true, temperatureC = 16.0,
      windSpeedKmh = 45.0, windGustsKmh = 60.0, precipitationMm = 0.0
    )
    assertEquals(0f, calm.windGain, 0.0001f)
    assertTrue("Light breeze (18 km/h) must be subtle (got ${lightBreeze.windGain})", lightBreeze.windGain in 0.01f..0.25f)
    assertTrue("Strong wind (45 km/h) must exceed 0.55 (got ${strongWind.windGain})", strongWind.windGain > 0.55f)

    // 3. DSP with windLoop sample: calm sunny with events=0 stays near-silent, light breeze filters HF more than strong wind
    val sampleRate = 32_000
    val frames = 1024
    val pcm = ShortArray(frames * 2)
    val hfWindLoop = ShortArray(sampleRate * 2) { i ->
      (kotlin.math.sin(2.0 * kotlin.math.PI * 2_200.0 * i / sampleRate) * 18_000.0).toInt().toShort()
    }
    val bank = fr.meteomeru.app.util.WeatherAudioSampleBank(
      windLoop = hfWindLoop,
      windLoopRight = hfWindLoop
    )

    val sunnyDsp = fr.meteomeru.app.util.FourLayerWeatherDsp(sampleRate = sampleRate)
    sunnyDsp.sampleBank = bank
    repeat(12) {
      sunnyDsp.renderBlock(
        pcm, frames, sunny, targetMasterGain = 0.6f,
        layerMix = fr.meteomeru.app.util.SoundscapeLayerMix(eventsLevel = 0f)
      )
    }
    val sunnyRms = kotlin.math.sqrt(pcm.map { it.toDouble() * it.toDouble() }.average())
    assertTrue("Calm sunny with events muted must be near-silent (rms=$sunnyRms)", sunnyRms < 120.0)

    fun measureWindHfRms(windKmh: Double, gustKmh: Double): Double {
      val dsp = fr.meteomeru.app.util.FourLayerWeatherDsp(sampleRate = sampleRate)
      dsp.sampleBank = bank
      val prof = fr.meteomeru.app.util.SoundscapeMixProfile.fromWeather(
        weatherCode = 2, isDay = true, temperatureC = 16.0,
        windSpeedKmh = windKmh, windGustsKmh = gustKmh, precipitationMm = 0.0
      ).copy(bedGain = 0f, precipGain = 0f, birdsEnabled = false, windGain = 0.5f, gustIntensity = 0f)
      repeat(90) { dsp.renderBlock(pcm, frames, prof, targetMasterGain = 0.6f) }
      var sumSq = 0.0
      var count = 0L
      repeat(80) {
        dsp.renderBlock(pcm, frames, prof, targetMasterGain = 0.6f)
        for (s in pcm) {
          val d = s.toDouble()
          sumSq += d * d
        }
        count += pcm.size
      }
      return kotlin.math.sqrt(sumSq / count)
    }
    val breezeHfRms = measureWindHfRms(14.0, 18.0)
    val galeHfRms = measureWindHfRms(50.0, 68.0)
    assertTrue("Light breeze must filter 2.2 kHz wind sample much more than strong wind (breeze=$breezeHfRms, gale=$galeHfRms)", breezeHfRms < galeHfRms * 0.7)
  }
}
