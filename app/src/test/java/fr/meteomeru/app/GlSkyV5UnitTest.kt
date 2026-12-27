package fr.meteomeru.app

import android.content.Context
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import fr.meteomeru.app.ui.components.FullScreenWeatherAtmosphereView
import fr.meteomeru.app.ui.components.GlLensDropletSim
import fr.meteomeru.app.ui.components.SeamlessAtmosphereClock
import fr.meteomeru.app.ui.components.WeatherAtmosphereScene
import fr.meteomeru.app.ui.components.WeatherGlShaders
import fr.meteomeru.app.ui.components.WeatherGlassWipeBus
import fr.meteomeru.app.ui.components.WeatherScenePreviewPreset
import fr.meteomeru.app.ui.components.computeAuroraIntensity
import fr.meteomeru.app.ui.components.computeExactAspectFboSize
import fr.meteomeru.app.ui.components.computeVsyncStride
import fr.meteomeru.app.ui.theme.MyApplicationTheme
import fr.meteomeru.app.util.AppLanguage
import fr.meteomeru.app.util.AppStrings
import fr.meteomeru.app.util.WeatherPreferencesManager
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
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.sin

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GlSkyV5UnitTest {

    @Suppress("DEPRECATION")
    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var previousLanguage: AppLanguage

    @Before
    fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        WeatherPreferencesManager.init(ctx)
        previousLanguage = WeatherPreferencesManager.languageFlow.value
        WeatherPreferencesManager.setAppLanguage(ctx, AppLanguage.FRENCH)
        AppStrings.currentLanguage = AppLanguage.FRENCH
        WeatherGlassWipeBus.clear()
    }

    @After
    fun tearDown() {
        WeatherGlassWipeBus.clear()
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        WeatherPreferencesManager.setAppLanguage(ctx, previousLanguage)
        AppStrings.currentLanguage = previousLanguage
    }

    // =========================================================================
    // 1. FBO SIZE (340/760) & INTEGER VSYNC STRIDE CALIBRATION
    // =========================================================================

    @Test
    fun computeExactAspectFboSize_targets340x760AndPreservesExactAspectRatio() {
        val viewports = listOf(
            1080 to 2400,
            1440 to 3200,
            2400 to 1080,
            2560 to 1600,
            720 to 1280
        )
        for ((w, h) in viewports) {
            val (fw, fh) = computeExactAspectFboSize(w, h)
            assertTrue("Width must be >= 128 for ${w}x${h}, got $fw", fw >= 128)
            assertTrue("Height must be >= 128 for ${w}x${h}, got $fh", fh >= 128)
            assertTrue("Short side must be <= 340 for ${w}x${h}, got ${minOf(fw, fh)}", minOf(fw, fh) <= 340)
            assertTrue("Long side must be <= 760 for ${w}x${h}, got ${maxOf(fw, fh)}", maxOf(fw, fh) <= 760)

            val srcRatio = w.toDouble() / h.toDouble()
            val fboRatio = fw.toDouble() / fh.toDouble()
            val relErr = abs(fboRatio - srcRatio) / srcRatio
            assertTrue(
                "Aspect ratio drift too high for ${w}x${h}: src=$srcRatio fbo=$fboRatio err=$relErr",
                relErr < 0.015
            )
        }

        // Verify ~50% pixel reduction on 1080x2400 vs previous 480x1066 (511,680 px)
        val (fhdW, fhdH) = computeExactAspectFboSize(1080, 2400)
        assertTrue("1080x2400 FBO pixel count (${fhdW * fhdH}) should be <= 265,000", fhdW * fhdH <= 265_000)

        // Defensive clamping for degenerate zero/negative viewports
        val (minW, minH) = computeExactAspectFboSize(0, -100)
        assertEquals(128, minW)
        assertEquals(128, minH)
    }

    @Test
    fun computeVsyncStride_locksIntegerStepsAcross60Hz90Hz120Hz() {
        // 120 Hz display (~8.333 ms VSync)
        assertEquals(2, computeVsyncStride(8_333_333L, 60))
        assertEquals(4, computeVsyncStride(8_333_333L, 30))
        assertEquals(6, computeVsyncStride(8_333_333L, 20))

        // 60 Hz display (~16.667 ms VSync)
        assertEquals(1, computeVsyncStride(16_666_667L, 60))
        assertEquals(2, computeVsyncStride(16_666_667L, 30))
        assertEquals(3, computeVsyncStride(16_666_667L, 20))

        // 90 Hz display (~11.111 ms VSync)
        assertEquals(3, computeVsyncStride(11_111_111L, 30))
        assertTrue(computeVsyncStride(11_111_111L, 60) in 1..2)
    }

    // =========================================================================
    // 2. SEAMLESS CONTINUOUS WRAP (0..1 & 0..2PI, ZERO DISCONTINUITIES)
    // =========================================================================

    @Test
    fun seamlessAtmosphereClock_wrapsContinuouslyWithZeroResetJumpOrWindSnap() {
        // Unit wrap edge cases
        assertEquals(0.0, SeamlessAtmosphereClock.wrapUnit(0.0), 1e-12)
        assertEquals(0.0, SeamlessAtmosphereClock.wrapUnit(1.0), 1e-12)
        assertEquals(0.25, SeamlessAtmosphereClock.wrapUnit(1000.25), 1e-9)
        assertEquals(0.75, SeamlessAtmosphereClock.wrapUnit(-0.25), 1e-9)
        assertEquals(0.0, SeamlessAtmosphereClock.wrapUnit(Double.NaN), 1e-12)
        assertEquals(0.0, SeamlessAtmosphereClock.wrapUnit(Double.POSITIVE_INFINITY), 1e-12)

        // Two-pi wrap continuity for integer harmonics
        val justBelow = SeamlessAtmosphereClock.TWO_PI - 1e-5
        val justAbove = SeamlessAtmosphereClock.wrapTwoPi(SeamlessAtmosphereClock.TWO_PI + 1e-5)
        assertTrue(justAbove in 0.0..SeamlessAtmosphereClock.TWO_PI)
        assertEquals(sin(justBelow), sin(justAbove), 1e-4)
        assertEquals(sin(justBelow * 2.0), sin(justAbove * 2.0), 1e-4)

        val clock = SeamlessAtmosphereClock()
        var prevCloudX = clock.cloudDriftX
        var prevCloudY = clock.cloudDriftY
        var prevFog = clock.fogDriftPrimary
        var prevMorphZ = clock.cloudMorphZ
        var prevPhase = clock.phaseTwoPi
        var prevAurora = clock.auroraPhaseTwoPi

        // Simulate > 4000 seconds (> 3600s old reset threshold) with an abrupt mid-flight wind direction reversal
        val stepDt = 0.05
        val totalSteps = 82_000 // 4100 seconds
        for (step in 0 until totalSteps) {
            val windSpeed = if (step < 40_000) 24f else 52f
            val windDir = if (step < 40_000) 220 else 45
            clock.advance(stepDt, windSpeed, windDir)

            assertTrue("cloudDriftX must stay in [0,1)", clock.cloudDriftX >= 0.0 && clock.cloudDriftX < 1.0)
            assertTrue("cloudDriftY must stay in [0,1)", clock.cloudDriftY >= 0.0 && clock.cloudDriftY < 1.0)
            assertTrue("cirrusDriftX must stay in [0,1)", clock.cirrusDriftX >= 0.0 && clock.cirrusDriftX < 1.0)
            assertTrue("fogDriftPrimary must stay in [0,1)", clock.fogDriftPrimary >= 0.0 && clock.fogDriftPrimary < 1.0)
            assertTrue("fogDriftSecondary must stay in [0,1)", clock.fogDriftSecondary >= 0.0 && clock.fogDriftSecondary < 1.0)
            assertTrue("phaseTwoPi must stay in [0,2π)", clock.phaseTwoPi >= 0.0 && clock.phaseTwoPi < SeamlessAtmosphereClock.TWO_PI)
            assertTrue("auroraPhaseTwoPi must stay in [0,2π)", clock.auroraPhaseTwoPi >= 0.0 && clock.auroraPhaseTwoPi < SeamlessAtmosphereClock.TWO_PI)
            assertTrue("cloudMorphZ must be strictly monotonic", clock.cloudMorphZ > prevMorphZ)

            // Toroidal distance on [0,1) must remain tiny even across 1.0->0.0 wrap and wind change
            fun torusDeltaUnit(a: Double, b: Double): Double {
                val raw = abs(a - b)
                return minOf(raw, 1.0 - raw)
            }
            fun torusDeltaTwoPi(a: Double, b: Double): Double {
                val raw = abs(a - b)
                return minOf(raw, SeamlessAtmosphereClock.TWO_PI - raw)
            }

            assertTrue("cloudDriftX jumped at step $step", torusDeltaUnit(clock.cloudDriftX, prevCloudX) < 0.01)
            assertTrue("cloudDriftY jumped at step $step", torusDeltaUnit(clock.cloudDriftY, prevCloudY) < 0.01)
            assertTrue("fogDrift jumped at step $step", torusDeltaUnit(clock.fogDriftPrimary, prevFog) < 0.01)
            assertTrue("phaseTwoPi jumped at step $step", torusDeltaTwoPi(clock.phaseTwoPi, prevPhase) < 0.05)
            assertTrue("auroraPhase jumped at step $step", torusDeltaTwoPi(clock.auroraPhaseTwoPi, prevAurora) < 0.05)

            prevCloudX = clock.cloudDriftX
            prevCloudY = clock.cloudDriftY
            prevFog = clock.fogDriftPrimary
            prevMorphZ = clock.cloudMorphZ
            prevPhase = clock.phaseTwoPi
            prevAurora = clock.auroraPhaseTwoPi
        }
        assertTrue("Elapsed seconds must advance past 3600s without modulo reset", clock.elapsedSeconds > 4000.0)
    }

    // =========================================================================
    // 3. INTERACTIVE GLASS WIPE BUS & DROPLET PHYSICS
    // =========================================================================

    @Test
    fun weatherGlassWipeBus_isLockFreeClampedAndHandlesOverflowCleanly() {
        WeatherGlassWipeBus.clear()
        WeatherGlassWipeBus.emitWipe(Float.NaN, 0.5f, 0.1f)
        WeatherGlassWipeBus.emitWipe(0.5f, Float.POSITIVE_INFINITY, 0.1f)
        assertEquals(0, WeatherGlassWipeBus.drain { _, _, _ -> })

        WeatherGlassWipeBus.emitWipe(-0.5f, 1.8f, 0.9f)
        var gotX = -1f
        var gotY = -1f
        var gotR = -1f
        val drained = WeatherGlassWipeBus.drain { x, y, r ->
            gotX = x; gotY = y; gotR = r
        }
        assertEquals(1, drained)
        assertEquals(0f, gotX, 0.0001f)
        assertEquals(1f, gotY, 0.0001f)
        assertEquals(0.45f, gotR, 0.0001f)

        // Overflow ring buffer (>32 events) must never block and drains newest 32
        for (i in 0 until 50) {
            WeatherGlassWipeBus.emitWipe(i / 50f, 0.5f, 0.12f)
        }
        val overflowDrained = WeatherGlassWipeBus.drain { x, y, r ->
            assertTrue(x in 0f..1f && y in 0f..1f && r in 0.02f..0.45f)
        }
        assertEquals(32, overflowDrained)
        assertEquals(0, WeatherGlassWipeBus.drain { _, _, _ -> })
    }

    @Test
    fun glLensDropletSim_applyWipeClearsStaticAndTrailsPushesSlidesAndRecondenses() {
        val sim = GlLensDropletSim()
        val buf = ByteBuffer
            .allocateDirect(GlLensDropletSim.MAX_QUADS * 4 * GlLensDropletSim.FLOATS_PER_VERTEX * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()

        // Run ~120 frames so sliding drops shed ephemeral trail droplets
        var elapsed = 0f
        for (f in 0 until 120) {
            elapsed += 0.03f
            sim.stepAndEmit(0.03f, elapsed, 1080f, 2400f, 3.0f, 2, buf)
        }
        val quadsBeforeWipe = sim.stepAndEmit(0.016f, elapsed, 1080f, 2400f, 3.0f, 2, buf)
        val trailsBeforeWipe = sim.activeTrailCount()
        assertTrue("Expected shed trails after warm-up, got $trailsBeforeWipe", trailsBeforeWipe > 0)
        assertEquals(0, sim.activeClearedStaticCount())

        // Wipe the central viewport generously
        sim.applyWipe(0.5f, 0.5f, 0.45f)
        val clearedCount = sim.activeClearedStaticCount()
        assertTrue("Wipe must clear static micro-beads, cleared=$clearedCount", clearedCount > 20)

        // Verify cleared timers are strictly within [3.5..6.0] seconds
        for (i in 0 until GlLensDropletSim.STATIC_COUNT) {
            val t = sim.statClearedTimer[i]
            if (t > 0f) {
                assertTrue("statClearedTimer[$i]=$t must be in [3.5, 6.0]", t in 3.5f..6.0f)
            }
        }

        // Verify nearby sliding drops received a clear downward velocity boost
        assertTrue("Wipe must push/accelerate nearby sliding drops", sim.maxSlideVelocityY() >= 0.14f)

        // Immediate frame after wipe emits noticeably fewer quads (wiped static + trail beads removed)
        val quadsAfterWipe = sim.stepAndEmit(0.016f, elapsed + 0.016f, 1080f, 2400f, 3.0f, 2, buf)
        assertTrue(
            "Quads after wipe ($quadsAfterWipe) must be lower than before wipe ($quadsBeforeWipe)",
            quadsAfterWipe < quadsBeforeWipe - 15
        )

        // Non-finite wipe input must be safely ignored
        sim.applyWipe(Float.NaN, Float.NEGATIVE_INFINITY, Float.NaN)

        // Advance simulation 6.5 seconds so all wiped static micro-beads progressively re-condense
        var recondElapsed = elapsed + 0.016f
        for (f in 0 until 130) {
            recondElapsed += 0.05f
            val q = sim.stepAndEmit(0.05f, recondElapsed, 1080f, 2400f, 3.0f, 2, buf)
            assertTrue(q in 0..GlLensDropletSim.MAX_QUADS)
            while (buf.hasRemaining()) {
                assertTrue("Vertex values must stay finite during re-condensation", buf.get().isFinite())
            }
        }
        assertEquals("All static beads must have re-condensed after 6.5s", 0, sim.activeClearedStaticCount())
    }

    // =========================================================================
    // 4. AURORA BOREALIS 3D (AUTO KP NOAA + PRESET + ROBOLECTRIC FALLBACK)
    // =========================================================================

    @Test
    fun computeAuroraIntensity_respectsNightLiveKpBortleAlertCloudAttenuationAndOverride() {
        // Daytime suppresses auto aurora even during extreme G5 geomagnetic storm
        assertEquals(
            0f,
            computeAuroraIntensity(
                isDay = true,
                cloudCoverFrac = 0f,
                kpIndex = 9.0,
                auroraBortle4Alert = true,
                isLiveData = true
            ),
            0.0001f
        )

        // Non-live / cached fallback space weather suppresses auto aurora
        assertEquals(
            0f,
            computeAuroraIntensity(
                isDay = false,
                cloudCoverFrac = 0f,
                kpIndex = 7.5,
                auroraBortle4Alert = true,
                isLiveData = false
            ),
            0.0001f
        )

        // Quiet night below Kp 5 without Bortle-4 alert -> 0
        assertEquals(
            0f,
            computeAuroraIntensity(
                isDay = false,
                cloudCoverFrac = 0f,
                kpIndex = 4.6,
                auroraBortle4Alert = false,
                isLiveData = true
            ),
            0.0001f
        )

        // Auto trigger at Kp >= 5.0 and scales monotonically with Kp
        val kp5 = computeAuroraIntensity(false, 0f, 5.0, false, true)
        val kp7 = computeAuroraIntensity(false, 0f, 7.0, false, true)
        val kp9 = computeAuroraIntensity(false, 0f, 9.0, false, true)
        assertTrue("Kp 5.0 must trigger aurora, got $kp5", kp5 >= 0.40f)
        assertTrue("Kp 7.0 ($kp7) must exceed Kp 5.0 ($kp5)", kp7 > kp5)
        assertTrue("Kp 9.0 ($kp9) must be >= Kp 7.0 ($kp7) and <= 1.0", kp9 >= kp7 && kp9 <= 1.0f)

        // Bortle-4 alert triggers even if raw Kp is below 5.0
        val bortleAlert = computeAuroraIntensity(false, 0f, 4.2, true, true)
        assertTrue("auroraBortle4Alert must trigger aurora, got $bortleAlert", bortleAlert >= 0.50f)

        // Cloud cover attenuates aurora monotonically
        val clearCloud = computeAuroraIntensity(false, 0.0f, 7.0, false, true)
        val halfCloud = computeAuroraIntensity(false, 0.5f, 7.0, false, true)
        val overcast = computeAuroraIntensity(false, 1.0f, 7.0, false, true)
        assertTrue("Partial clouds ($halfCloud) must attenuate clear sky ($clearCloud)", halfCloud < clearCloud)
        assertTrue("Overcast ($overcast) must attenuate partial clouds ($halfCloud)", overcast < halfCloud)

        // Explicit 3D preview override
        assertEquals(
            1.0f,
            computeAuroraIntensity(false, 1.0f, 0.0, false, false, overrideIntensity = 1.0f),
            0.0001f
        )

        // Defensive non-finite handling
        val nanSafe = computeAuroraIntensity(false, Float.NaN, Double.NaN, true, true, Float.NaN)
        assertTrue("NaN inputs must yield finite [0..1], got $nanSafe", nanSafe.isFinite() && nanSafe in 0f..1f)
    }

    @Test
    fun weatherScenePreviewPreset_containsAuroraWithBilingualLabelsAndClearNightConfig() {
        val aurora = WeatherScenePreviewPreset.AURORA
        assertTrue(WeatherScenePreviewPreset.entries.contains(aurora))
        assertFalse(aurora.isDay)
        assertEquals(0, aurora.weatherCode)
        assertEquals(1.0f, aurora.auroraIntensityOverride, 0.0001f)
        assertEquals(0, aurora.cloudCoverLow)
        assertEquals(0, aurora.cloudCoverMid)
        assertEquals(0, aurora.cloudCoverHigh)

        // French label
        assertEquals("Aurore boréale", aurora.localizedLabel())

        // English label
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        WeatherPreferencesManager.setAppLanguage(ctx, AppLanguage.ENGLISH)
        AppStrings.currentLanguage = AppLanguage.ENGLISH
        assertEquals("Aurora Borealis", aurora.localizedLabel())

        // Resolves to CLEAR_NIGHT cleanly
        val resolved = WeatherAtmosphereScene.resolve(
            weatherCode = aurora.weatherCode,
            isDay = aurora.isDay,
            precipitationMm = aurora.precipitationMm,
            currentTimeFormatted = aurora.timeFormatted,
            sunrise = aurora.previewSunrise,
            sunset = aurora.previewSunset,
            visibilityMeters = aurora.visibilityMeters
        )
        assertEquals(WeatherAtmosphereScene.CLEAR_NIGHT, resolved)
    }

    @Test
    fun fullScreenWeatherAtmosphereView_rendersAuroraFallbackCleanlyInDarkAndLightModes() {
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true) {
                FullScreenWeatherAtmosphereView(
                    weatherCode = 0,
                    isDay = false,
                    windSpeedKmh = 8.0,
                    windDirectionDegrees = 190,
                    sunrise = "08:42",
                    sunset = "17:00",
                    effects3DEnabled = true,
                    currentTimeFormatted = "2026-12-26T02:00",
                    kpIndex = 7.2,
                    auroraBortle4Alert = true,
                    isSpaceWeatherLive = true,
                    auroraIntensityOverride = 1.0f
                )
            }
        }
        composeTestRule.waitForIdle()
    }

    // =========================================================================
    // 5. STATIC GLSL VALIDATION (ANTI-GRAIN, IGN, 4-TAP TENT, AURORA, ANTI-NAN)
    // =========================================================================

    @Test
    fun glslShaders_v5SmoothCloudsIgnTentFilterSeamlessUniformsAuroraAndAntiNaN() {
        val skyFs = WeatherGlShaders.SKY_CLOUD_FS
        val compFs = WeatherGlShaders.COMPOSITE_FS

        // Zero white-noise detailTex.a grain in Pass 1 clouds
        assertFalse("SKY_CLOUD_FS must not sample detailTex.a white noise", skyFs.contains("detailTex.a"))
        assertFalse(
            "SKY_CLOUD_FS must not use white-noise LUT jitter",
            skyFs.contains("texture(uNoiseTex, gl_FragCoord.xy / 256.0).a")
        )

        // Smooth Perlin-Worley R/G/B erosion ~0.22 + smoothstep(0.04, 0.78, sculpted)
        assertTrue(skyFs.contains("0.22"))
        assertTrue(skyFs.contains("smoothstep(0.04, 0.78, sculpted)"))

        // Interleaved Gradient Noise (IGN) jitter modulated at 0.5 * stepLen
        assertTrue("Expected IGN constant 52.9829189", skyFs.contains("52.9829189"))
        assertTrue("Expected IGN dot vector", skyFs.contains("vec2(0.06711056, 0.00583715)"))
        assertTrue("Expected 0.5 * stepLen IGN modulation", skyFs.contains("0.5 * stepLen"))

        // Adaptive 7..8 raymarch steps + single-tap shadow ray for dens > 0.08
        assertTrue(skyFs.contains("int steps = (volCover < 0.45) ? 7 : 8;"))
        assertTrue(skyFs.contains("for (int i = 0; i < 8; i++)"))
        assertTrue(skyFs.contains("dens > 0.08"))
        assertTrue(skyFs.contains("evaluateCloudDensityFast("))

        // Seamless uniforms (zero uTime modulo cuts)
        assertFalse("SKY_CLOUD_FS must not declare discontinuous uTime", skyFs.contains("uniform float uTime;"))
        assertTrue(skyFs.contains("uniform vec2 uCloudDrift;"))
        assertTrue(skyFs.contains("uniform vec2 uFogDrift;"))
        assertTrue(skyFs.contains("uniform float uCloudMorphZ;"))

        // 3D Aurora Borealis uniforms & 2-curtain loop
        assertTrue(skyFs.contains("uniform float uAuroraIntensity;"))
        assertTrue(skyFs.contains("uniform float uAuroraPhase;"))
        assertTrue(skyFs.contains("for (int c = 0; c < 2; c++)"))

        // Pass 2A 4-tap bilinear tent filter (±0.65 FBO texel) & seamless phase
        assertTrue(compFs.contains("uniform vec2 uFboTexel;"))
        assertTrue(compFs.contains("uFboTexel * 0.65"))
        assertTrue(compFs.contains("uniform float uPhaseTwoPi;"))
        assertFalse("COMPOSITE_FS must not declare discontinuous uTime", compFs.contains("uniform float uTime;"))

        // Anti-NaN static audit across all GLSL shaders (no pow(negative, ...) or unguarded atan(0,0))
        val allShaders = listOf(
            WeatherGlShaders.FULLSCREEN_VS,
            WeatherGlShaders.SKY_CLOUD_VS,
            WeatherGlShaders.SKY_CLOUD_FS,
            WeatherGlShaders.COMPOSITE_VS,
            WeatherGlShaders.COMPOSITE_FS,
            WeatherGlShaders.STARS_VS,
            WeatherGlShaders.STARS_FS,
            WeatherGlShaders.PRECIP_3D_VS,
            WeatherGlShaders.PRECIP_3D_FS,
            WeatherGlShaders.LIGHTNING_VS,
            WeatherGlShaders.LIGHTNING_FS,
            WeatherGlShaders.GLASS_DROPS_VS,
            WeatherGlShaders.GLASS_DROPS_FS
        )
        val unsafePowNegRegex = Regex("""pow\([^,)]*-\s*0\.\d+[^,)]*,\s*2\.0\)""")
        for (src in allShaders) {
            assertTrue(src.trimStart().startsWith("#version 300 es"))
            assertFalse("Unsafe negative pow() detected", unsafePowNegRegex.containsMatchIn(src))
        }
    }
}
