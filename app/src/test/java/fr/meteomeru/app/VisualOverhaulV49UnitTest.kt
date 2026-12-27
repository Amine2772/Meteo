package fr.meteomeru.app

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.data.model.WeatherSource
import fr.meteomeru.app.ui.components.CurveAxisBounds
import fr.meteomeru.app.ui.components.FullScreenWeatherAtmosphereView
import fr.meteomeru.app.ui.components.GlLensDropletSim
import fr.meteomeru.app.ui.components.GlPrecip3DSim
import fr.meteomeru.app.ui.components.SettingsDialog
import fr.meteomeru.app.ui.components.SunCyclesAndMoonCard
import fr.meteomeru.app.ui.components.WeatherCurvesCard
import fr.meteomeru.app.ui.components.WeatherCurvesMath
import fr.meteomeru.app.ui.components.WeatherGlEngineStatus
import fr.meteomeru.app.ui.components.WeatherGlShaders
import fr.meteomeru.app.ui.components.WeatherScenePreviewController
import fr.meteomeru.app.ui.components.WeatherScenePreviewPreset
import fr.meteomeru.app.ui.util.MotionPolicyMonitor
import fr.meteomeru.app.ui.theme.GlassCardBackground
import fr.meteomeru.app.ui.theme.GlassCardBackgroundLight
import fr.meteomeru.app.ui.theme.MyApplicationTheme
import fr.meteomeru.app.ui.theme.TextPrimaryDark
import fr.meteomeru.app.ui.theme.TextPrimaryLight
import fr.meteomeru.app.ui.theme.TextSecondaryDark
import fr.meteomeru.app.ui.theme.TextSecondaryLight
import fr.meteomeru.app.ui.theme.readableOnSurface
import fr.meteomeru.app.ui.util.LiquidGlassOpticalMath
import fr.meteomeru.app.util.AppLanguage
import fr.meteomeru.app.util.AppStrings
import fr.meteomeru.app.util.WeatherPreferencesManager
import fr.meteomeru.app.util.WeatherTerminologyMode
import org.junit.After
import org.junit.Assert.assertArrayEquals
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
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VisualOverhaulV49UnitTest {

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
        WeatherScenePreviewController.reset()
        WeatherGlEngineStatus.reset()
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        WeatherPreferencesManager.setAppLanguage(ctx, previousLanguage)
        AppStrings.currentLanguage = previousLanguage
        WeatherPreferencesManager.setTerminologyMode(ctx, previousTerminology)
    }

    // =========================================================================
    // 1. OpenGL ES 3.00 SHADERS, NOISE LUT & ZERO-NAN PARTICLE / DROPLET SIMS
    // =========================================================================

    @Test
    fun weatherGlShaders_allSourcesAreValidGles300WithVolumetricClouds3dPrecipAndGlassDrops() {
        val allShaders = listOf(
            "FULLSCREEN_VS" to WeatherGlShaders.FULLSCREEN_VS,
            "SKY_CLOUD_VS" to WeatherGlShaders.SKY_CLOUD_VS,
            "SKY_CLOUD_FS" to WeatherGlShaders.SKY_CLOUD_FS,
            "COMPOSITE_VS" to WeatherGlShaders.COMPOSITE_VS,
            "COMPOSITE_FS" to WeatherGlShaders.COMPOSITE_FS,
            "STARS_VS" to WeatherGlShaders.STARS_VS,
            "STARS_FS" to WeatherGlShaders.STARS_FS,
            "PRECIP_3D_VS" to WeatherGlShaders.PRECIP_3D_VS,
            "PRECIP_3D_FS" to WeatherGlShaders.PRECIP_3D_FS,
            "LIGHTNING_VS" to WeatherGlShaders.LIGHTNING_VS,
            "LIGHTNING_FS" to WeatherGlShaders.LIGHTNING_FS,
            "GLASS_DROPS_VS" to WeatherGlShaders.GLASS_DROPS_VS,
            "GLASS_DROPS_FS" to WeatherGlShaders.GLASS_DROPS_FS
        )

        val unsafePowNegRegex = Regex("""pow\([^,)]*-\s*0\.\d+[^,)]*,\s*2\.0\)""")
        for ((name, src) in allShaders) {
            assertTrue("$name must start with #version 300 es", src.trimStart().startsWith("#version 300 es"))
            assertTrue("$name must declare void main()", src.contains("void main()"))
            assertFalse(
                "$name must not use GLSL ES 3.00 undefined pow(neg, 2.0)",
                unsafePowNegRegex.containsMatchIn(src)
            )
            if (name.endsWith("_FS")) {
                assertTrue("$name must declare precision highp float", src.contains("precision highp float;"))
                assertTrue("$name must declare out vec4 fragColor", src.contains("out vec4 fragColor;"))
            } else {
                assertTrue("$name must write gl_Position", src.contains("gl_Position"))
            }
        }

        // Pass 1 volumetric cloud raymarch + Henyey-Greenstein + Beer-Lambert + 3D noise LUT
        assertTrue(WeatherGlShaders.SKY_CLOUD_FS.contains("henyeyGreenstein"))
        assertTrue(WeatherGlShaders.SKY_CLOUD_FS.contains("evaluateCloudDensity"))
        assertTrue(WeatherGlShaders.SKY_CLOUD_FS.contains("sampleNoise3D"))
        assertTrue(WeatherGlShaders.SKY_CLOUD_FS.contains("int steps = (volCover < 0.45) ? 7 : 8;"))
        assertTrue(WeatherGlShaders.SKY_CLOUD_FS.contains("uniform sampler2D uNoiseTex"))

        // Pass 2C 3D perspective rain, hail & hexagonal dendritic snow
        assertTrue(WeatherGlShaders.PRECIP_3D_FS.contains("evalHexSnowflake"))
        assertTrue(WeatherGlShaders.PRECIP_3D_FS.contains("uLightningBoost"))

        // Pass 3 refractive camera-glass water droplets & splash rings
        assertTrue(WeatherGlShaders.GLASS_DROPS_FS.contains("uniform sampler2D uSceneTex"))
        assertTrue(WeatherGlShaders.GLASS_DROPS_FS.contains("refractStrength"))
        assertTrue(WeatherGlShaders.GLASS_DROPS_FS.contains("specCrescent"))
        assertTrue(WeatherGlShaders.GLASS_DROPS_FS.contains("shadowMask"))
    }

    @Test
    fun generateSeamlessNoiseLut_isDeterministicNonEmptyAndPopulatesAllFourChannels() {
        val lutA = WeatherGlShaders.generateSeamlessNoiseLut(64)
        val lutB = WeatherGlShaders.generateSeamlessNoiseLut(64)

        assertEquals("Expected RGBA8 byte length 64*64*4", 64 * 64 * 4, lutA.size)
        assertArrayEquals("Noise LUT must be strictly deterministic", lutA, lutB)

        // Verify defensive size clamping [32..512]
        assertEquals(32 * 32 * 4, WeatherGlShaders.generateSeamlessNoiseLut(8).size)

        // Every RGBA channel must exhibit real non-constant dynamic range (value, Worley, detail, grain)
        for (channel in 0 until 4) {
            var minVal = 255
            var maxVal = 0
            for (i in channel until lutA.size step 4) {
                val u = lutA[i].toInt() and 0xFF
                if (u < minVal) minVal = u
                if (u > maxVal) maxVal = u
            }
            assertTrue(
                "Channel $channel must have rich variation (min=$minVal, max=$maxVal)",
                (maxVal - minVal) >= 80
            )
        }
    }

    @Test
    fun glLensDropletSim_isBoundedZeroNaNAcrossTiersAndEdgeInputs() {
        val sim = GlLensDropletSim()
        val buf = ByteBuffer
            .allocateDirect(GlLensDropletSim.MAX_QUADS * 4 * GlLensDropletSim.FLOATS_PER_VERTEX * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()

        for (tier in 0..2) {
            var elapsed = 0f
            for (frame in 0 until 45) {
                val dt = 0.016f
                elapsed += dt
                val quads = sim.stepAndEmit(
                    dt = dt,
                    elapsed = elapsed,
                    widthPx = 1080f,
                    heightPx = 2400f,
                    density = 3.0f,
                    intensityTier = tier,
                    outVerts = buf
                )
                assertTrue("Tier $tier frame $frame must emit at least static beads", quads >= 44)
                assertTrue(
                    "Tier $tier frame $frame quad count ($quads) must not exceed MAX_QUADS (${GlLensDropletSim.MAX_QUADS})",
                    quads <= GlLensDropletSim.MAX_QUADS
                )
                assertEquals(quads * 4 * GlLensDropletSim.FLOATS_PER_VERTEX, buf.remaining())

                for (v in 0 until quads * 4) {
                    val x = buf.get()
                    val y = buf.get()
                    val u = buf.get()
                    val vv = buf.get()
                    val alpha = buf.get()
                    val type = buf.get()
                    val stretch = buf.get()

                    assertTrue("x finite & bounded, got $x", x.isFinite() && x in -2.5f..2.5f)
                    assertTrue("y finite & bounded, got $y", y.isFinite() && y in -2.5f..2.5f)
                    assertTrue("u in [0,1], got $u", u.isFinite() && u in 0f..1f)
                    assertTrue("v in [0,1], got $vv", vv.isFinite() && vv in 0f..1f)
                    assertTrue("alpha in [0,1], got $alpha", alpha.isFinite() && alpha in 0f..1f)
                    assertTrue("type in {0,1,2}, got $type", type == 0f || type == 1f || type == 2f)
                    assertTrue("stretch in [0,1], got $stretch", stretch.isFinite() && stretch in 0f..1f)
                }
            }
        }

        // Adversarial non-finite dt / elapsed / density / zero dimensions must still produce zero NaNs
        val safeQuads = sim.stepAndEmit(
            dt = Float.NaN,
            elapsed = Float.POSITIVE_INFINITY,
            widthPx = 0f,
            heightPx = -10f,
            density = Float.NaN,
            intensityTier = 2,
            outVerts = buf
        )
        assertTrue(safeQuads in 1..GlLensDropletSim.MAX_QUADS)
        while (buf.hasRemaining()) {
            assertTrue("Adversarial input must not leak NaN/Inf", buf.get().isFinite())
        }
    }

    @Test
    fun glPrecip3dSim_rainHailAndSnowEmitBoundedFiniteQuads() {
        val sim = GlPrecip3DSim(capacity = 320)
        val buf = ByteBuffer
            .allocateDirect(320 * 4 * GlPrecip3DSim.FLOATS_PER_VERTEX * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()

        val rainQuads = sim.stepAndEmitRain(
            dt = 0.016f,
            elapsed = 3.2f,
            widthPx = 1080f,
            heightPx = 2400f,
            density = 3.0f,
            windSpeedKmh = 42f,
            windDirDeg = 225,
            intensityTier = 2,
            includeHail = true,
            lightningBoost = 0.7f,
            outVerts = buf
        )
        assertTrue("Expected rain+hail quads in 1..320, got $rainQuads", rainQuads in 1..320)
        while (buf.hasRemaining()) {
            assertTrue("Rain/hail vertex values must be finite", buf.get().isFinite())
        }

        val snowQuads = sim.stepAndEmitSnow(
            dt = 0.016f,
            elapsed = 5.4f,
            widthPx = 1080f,
            heightPx = 2400f,
            density = 3.0f,
            windSpeedKmh = 18f,
            windDirDeg = 90,
            heavySnow = true,
            outVerts = buf
        )
        assertTrue("Expected snow quads in 1..220, got $snowQuads", snowQuads in 1..220)
        while (buf.hasRemaining()) {
            assertTrue("Snow vertex values must be finite", buf.get().isFinite())
        }
    }

    @Test
    fun weatherGlShaders_sharedNoiseLutIsCachedAndDeterministic() {
        val lutA = WeatherGlShaders.sharedNoiseLutBytes
        val lutB = WeatherGlShaders.sharedNoiseLutBytes
        assertTrue("sharedNoiseLutBytes must be cached as the same reference", lutA === lutB)
        assertEquals(256 * 256 * 4, lutA.size)
        val fresh = WeatherGlShaders.generateSeamlessNoiseLut(256)
        assertArrayEquals(fresh, lutA)
    }

    @Test
    fun weatherGlShaders_skyCloudFsUsesFastShadowDensityAndAdaptiveSteps() {
        val fs = WeatherGlShaders.SKY_CLOUD_FS
        assertTrue(fs.contains("evaluateCloudDensityFast("))
        assertTrue(fs.contains("int steps = (volCover < 0.45) ? 7 : 8;"))
        assertTrue(fs.contains("for (int i = 0; i < 8; i++)"))
        assertTrue("Expected contrasted Perlin remap", fs.contains("smoothstep(0.18, 0.82, baseTex.r)"))
        assertTrue("Expected post-threshold vertical profile", fs.contains("baseDensity *= verticalProfile;"))
        assertTrue("COMPOSITE_FS must declare native GPU blur uniform", WeatherGlShaders.COMPOSITE_FS.contains("uniform float uBlurAmount;"))
    }

    @Test
    fun weatherScenePreviewController_transitionsAndBilingualLabels() {
        assertEquals(WeatherScenePreviewPreset.LIVE, WeatherScenePreviewController.activePreset.value)
        WeatherScenePreviewController.select(WeatherScenePreviewPreset.STORM)
        assertEquals(WeatherScenePreviewPreset.STORM, WeatherScenePreviewController.activePreset.value)
        assertEquals("Orage", WeatherScenePreviewPreset.STORM.localizedLabel())

        val ctx = ApplicationProvider.getApplicationContext<Context>()
        WeatherPreferencesManager.setAppLanguage(ctx, AppLanguage.ENGLISH)
        AppStrings.currentLanguage = AppLanguage.ENGLISH
        assertEquals("Storm", WeatherScenePreviewPreset.STORM.localizedLabel())

        WeatherScenePreviewController.reset()
        assertEquals(WeatherScenePreviewPreset.LIVE, WeatherScenePreviewController.activePreset.value)
        assertEquals(0, WeatherScenePreviewPreset.SUNNY.cloudCoverLow)
        assertEquals(0, WeatherScenePreviewPreset.SUNNY.cloudCoverMid)
        assertEquals(0, WeatherScenePreviewPreset.SUNNY.cloudCoverHigh)
        val sunnyDark = fr.meteomeru.app.ui.components.AtmosphereAgslShader.computeSceneShaderParams(
            scene = fr.meteomeru.app.ui.components.WeatherAtmosphereScene.SUNNY_DAY,
            isDay = true,
            isLightTheme = false,
            cloudCoverLow = 40,
            cloudCoverMid = 40,
            cloudCoverHigh = 40
        )
        val sunnyLight = fr.meteomeru.app.ui.components.AtmosphereAgslShader.computeSceneShaderParams(
            scene = fr.meteomeru.app.ui.components.WeatherAtmosphereScene.SUNNY_DAY,
            isDay = true,
            isLightTheme = true
        )
        assertEquals(0f, sunnyDark.cloudCover, 0.0001f)
        assertEquals(0f, sunnyLight.cloudCover, 0.0001f)
    }

    @Test
    fun settingsDialog_renders3dPreviewChipsInFrenchAndEnglish() {
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true, language = AppLanguage.FRENCH) {
                SettingsDialog(
                    onDismiss = {},
                    onClearCache = {},
                    effects3DEnabled = true
                )
            }
        }
        composeTestRule.onNodeWithTag("preview_3d_storm").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("preview_3d_rain").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("preview_3d_golden_hour").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("preview_3d_fog").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("preview_3d_hail").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun exactAspectFboSize_preservesAspectRatioAcrossOrientationsAndTablets() {
        val cases = listOf(
            1080 to 2400,
            1440 to 3200,
            2400 to 1080,
            2560 to 1600,
            720 to 1280
        )
        for ((w, h) in cases) {
            val (fw, fh) = fr.meteomeru.app.ui.components.computeExactAspectFboSize(w, h)
            assertTrue("FBO width must be >= 128 for ${w}x${h}, got $fw", fw >= 128)
            assertTrue("FBO height must be >= 128 for ${w}x${h}, got $fh", fh >= 128)
            assertTrue("FBO short side must be <= 480 for ${w}x${h}, got ${minOf(fw, fh)}", minOf(fw, fh) <= 480)
            val srcRatio = w.toDouble() / h.toDouble()
            val fboRatio = fw.toDouble() / fh.toDouble()
            val relErr = kotlin.math.abs(fboRatio - srcRatio) / srcRatio
            assertTrue(
                "FBO aspect ratio drift too high for ${w}x${h}: src=$srcRatio fbo=$fboRatio err=$relErr",
                relErr < 0.015
            )
        }
    }

    @Test
    fun weatherScenePreviewPresets_resolveAll11ScenesCleanlyWithoutGoldenHourLeak() {
        val presets = WeatherScenePreviewPreset.entries
        assertEquals("Expected 11 3D preview presets", 11, presets.size)

        // NIGHT preset must be 100% cloudless starry sky
        assertEquals(0, WeatherScenePreviewPreset.NIGHT.cloudCoverLow)
        assertEquals(0, WeatherScenePreviewPreset.NIGHT.cloudCoverMid)
        assertEquals(0, WeatherScenePreviewPreset.NIGHT.cloudCoverHigh)
        assertEquals(0, WeatherScenePreviewPreset.NIGHT.weatherCode)

        // Bilingual FR/EN labels must be non-blank for every preset
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        WeatherPreferencesManager.setAppLanguage(ctx, AppLanguage.FRENCH)
        AppStrings.currentLanguage = AppLanguage.FRENCH
        presets.forEach { assertTrue(it.localizedLabel().isNotBlank()) }
        WeatherPreferencesManager.setAppLanguage(ctx, AppLanguage.ENGLISH)
        AppStrings.currentLanguage = AppLanguage.ENGLISH
        presets.forEach { assertTrue(it.localizedLabel().isNotBlank()) }

        // Resolve checks using each preset's own isolated previewSunrise/previewSunset
        fun resolvePreset(p: WeatherScenePreviewPreset) = fr.meteomeru.app.ui.components.WeatherAtmosphereScene.resolve(
            weatherCode = p.weatherCode,
            isDay = p.isDay,
            precipitationMm = p.precipitationMm,
            currentTimeFormatted = p.timeFormatted,
            sunrise = p.previewSunrise,
            sunset = p.previewSunset,
            visibilityMeters = p.visibilityMeters
        )
        assertEquals(fr.meteomeru.app.ui.components.WeatherAtmosphereScene.SUNNY_DAY, resolvePreset(WeatherScenePreviewPreset.SUNNY))
        assertEquals(fr.meteomeru.app.ui.components.WeatherAtmosphereScene.GOLDEN_HOUR, resolvePreset(WeatherScenePreviewPreset.GOLDEN_HOUR))
        assertEquals(fr.meteomeru.app.ui.components.WeatherAtmosphereScene.MIST_FOG, resolvePreset(WeatherScenePreviewPreset.FOG))
        assertEquals(fr.meteomeru.app.ui.components.WeatherAtmosphereScene.FREEZING_RAIN_HAIL, resolvePreset(WeatherScenePreviewPreset.HAIL))
        assertEquals(fr.meteomeru.app.ui.components.WeatherAtmosphereScene.CLEAR_NIGHT, resolvePreset(WeatherScenePreviewPreset.NIGHT))
        assertEquals(fr.meteomeru.app.ui.components.WeatherAtmosphereScene.CLEAR_NIGHT, resolvePreset(WeatherScenePreviewPreset.AURORA))
        assertEquals(1.0f, WeatherScenePreviewPreset.AURORA.auroraIntensityOverride, 0.0001f)
    }

    @Test
    fun glShaders_include13TapBlur_uBlurDim_andAlignedYParallax() {
        assertTrue("COMPOSITE_FS must use 13-tap 2-ring blur", WeatherGlShaders.COMPOSITE_FS.contains("0.48"))
        assertTrue("STARS_FS must declare uBlurDim", WeatherGlShaders.STARS_FS.contains("uniform float uBlurDim;"))
        assertTrue("PRECIP_3D_FS must declare uBlurDim", WeatherGlShaders.PRECIP_3D_FS.contains("uniform float uBlurDim;"))
        assertTrue("GLASS_DROPS_FS must declare uBlurDim", WeatherGlShaders.GLASS_DROPS_FS.contains("uniform float uBlurDim;"))
        assertTrue("SKY_CLOUD_FS must align Y parallax", WeatherGlShaders.SKY_CLOUD_FS.contains("+ uParallax.y * 0.055"))
    }

    @Test
    fun motionPolicyAndGlEngineStatus_neverKillAnimationsAndTrackState() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        MotionPolicyMonitor.onAppResumed(ctx)
        assertTrue("animationsAllowedFlow must remain true when resumed", MotionPolicyMonitor.animationsAllowedFlow.value)
        // Verify powerSaveModeFlow is exposed without throwing
        assertFalse("Default Robolectric powerSaveModeFlow should be false", MotionPolicyMonitor.powerSaveModeFlow.value)

        WeatherGlEngineStatus.reportActive()
        assertTrue(WeatherGlEngineStatus.isOpenGlActive.value)
        assertEquals(null, WeatherGlEngineStatus.lastFailureReason.value)

        WeatherGlEngineStatus.reportFallback("EGL failed")
        assertFalse(WeatherGlEngineStatus.isOpenGlActive.value)
        assertEquals("EGL failed", WeatherGlEngineStatus.lastFailureReason.value)
    }

    @Test
    fun glPrecip3DSim_clampsNearCameraRainStreakLengths() {
        val sim = GlPrecip3DSim(capacity = 320)
        // Force particle 0 right in front of the camera at extreme wind
        sim.x[0] = 0f
        sim.y[0] = 0f
        sim.z[0] = 1.4f
        sim.size[0] = 2.0f
        sim.speed[0] = 2.0f
        val widthPx = 1080f
        val heightPx = 2400f
        val density = 3.0f
        val buf = ByteBuffer
            .allocateDirect(320 * 4 * GlPrecip3DSim.FLOATS_PER_VERTEX * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()

        val quads = sim.stepAndEmitRain(
            dt = 0.016f,
            elapsed = 1.0f,
            widthPx = widthPx,
            heightPx = heightPx,
            density = density,
            windSpeedKmh = 110f,
            windDirDeg = 90,
            intensityTier = 2,
            includeHail = false,
            lightningBoost = 0f,
            outVerts = buf
        )
        assertTrue(quads > 0)
        // Verify every rain quad (kind == 0f) has tail-to-head pixel length <= maxStreakPx + epsilon
        val maxAllowedPx = (34f + 28f) * density + 2f
        val vStride = GlPrecip3DSim.FLOATS_PER_VERTEX
        for (q in 0 until quads) {
            val base = q * 4 * vStride
            val kind = buf.get(base + 6)
            if (kind == 0f) {
                val tailX = (buf.get(base + 0) + buf.get(base + vStride + 0)) * 0.5f
                val tailY = (buf.get(base + 1) + buf.get(base + vStride + 1)) * 0.5f
                val headX = (buf.get(base + 2 * vStride + 0) + buf.get(base + 3 * vStride + 0)) * 0.5f
                val headY = (buf.get(base + 2 * vStride + 1) + buf.get(base + 3 * vStride + 1)) * 0.5f
                val dxPx = (headX - tailX) * widthPx * 0.5f
                val dyPx = (headY - tailY) * heightPx * 0.5f
                val lenPx = kotlin.math.sqrt(dxPx * dxPx + dyPx * dyPx)
                assertTrue("Rain streak length $lenPx px exceeded clamp $maxAllowedPx px", lenPx <= maxAllowedPx)
            }
        }
    }

    // =========================================================================
    // 2. 7-STOP THERMAL CURVES PALETTE & VIOLET HUMIDITY SEPARATION
    // =========================================================================

    @Test
    fun weatherCurvesMath_thermalColorForTempC_matches7StopGradientAndClamps() {
        assertEquals(Color(0xFF1E3A8A), WeatherCurvesMath.thermalColorForTempC(-15.0))
        assertEquals(Color(0xFF1E3A8A), WeatherCurvesMath.thermalColorForTempC(-5.0))
        assertEquals(Color(0xFF2563EB), WeatherCurvesMath.thermalColorForTempC(0.0))
        assertEquals(Color(0xFF38BDF8), WeatherCurvesMath.thermalColorForTempC(7.0))
        assertEquals(Color(0xFF22C55E), WeatherCurvesMath.thermalColorForTempC(14.0))
        assertEquals(Color(0xFFFACC15), WeatherCurvesMath.thermalColorForTempC(20.0))
        assertEquals(Color(0xFFF97316), WeatherCurvesMath.thermalColorForTempC(27.0))
        assertEquals(Color(0xFFDC2626), WeatherCurvesMath.thermalColorForTempC(34.0))
        assertEquals(Color(0xFFDC2626), WeatherCurvesMath.thermalColorForTempC(45.0))

        // Midpoint interpolation between 14°C (#22C55E) and 20°C (#FACC15) -> 17°C
        val mid = WeatherCurvesMath.thermalColorForTempC(17.0)
        val c14 = Color(0xFF22C55E)
        val c20 = Color(0xFFFACC15)
        assertEquals((c14.red + c20.red) * 0.5f, mid.red, 0.01f)
        assertEquals((c14.green + c20.green) * 0.5f, mid.green, 0.01f)
        assertEquals((c14.blue + c20.blue) * 0.5f, mid.blue, 0.01f)
    }

    @Test
    fun weatherCurvesMath_buildThermalGradientStops_ordersMaxToMinWithAlpha() {
        val axis = CurveAxisBounds(
            axisMinTemp = -2.0,
            axisCenterTemp = 15.0,
            axisMaxTemp = 32.0,
            axisTempRange = 34.0
        )
        val stops = WeatherCurvesMath.buildThermalGradientStops(axis, steps = 8, alpha = 0.85f)
        assertEquals(9, stops.size)
        assertEquals(0f, stops.first().first, 0.0001f)
        assertEquals(1f, stops.last().first, 0.0001f)
        assertEquals(WeatherCurvesMath.thermalColorForTempC(32.0).copy(alpha = 0.85f), stops.first().second)
        assertEquals(WeatherCurvesMath.thermalColorForTempC(-2.0).copy(alpha = 0.85f), stops.last().second)

        for (i in 1 until stops.size) {
            assertTrue("Gradient fractions must strictly increase", stops[i].first > stops[i - 1].first)
            assertEquals(0.85f, stops[i].second.alpha, 0.001f)
        }

        // Defensive clamping when steps <= 0
        val minimal = WeatherCurvesMath.buildThermalGradientStops(axis, steps = 0)
        assertEquals(2, minimal.size)
    }

    @Test
    fun weatherCurvesMath_humidityVioletHasLargeSeparationFromColdThermalAndRainBlues() {
        val humidityViolet = Color(0xFFC084FC)
        val coldAndRainBlues = listOf(
            "Thermal -5°C deep blue" to WeatherCurvesMath.thermalColorForTempC(-5.0),
            "Thermal 0°C gel blue" to WeatherCurvesMath.thermalColorForTempC(0.0),
            "Thermal 4°C cool blue" to WeatherCurvesMath.thermalColorForTempC(4.0),
            "Thermal 7°C sky blue" to WeatherCurvesMath.thermalColorForTempC(7.0),
            "Rain bar azure blue" to Color(0xFF60A5FA)
        )

        for ((label, blue) in coldAndRainBlues) {
            val dr = humidityViolet.red - blue.red
            val dg = humidityViolet.green - blue.green
            val db = humidityViolet.blue - blue.blue
            val dist = sqrt(dr * dr + dg * dg + db * db)
            assertTrue(
                "Humidity violet (#C084FC) must have large RGB separation from $label (dist=$dist)",
                dist >= 0.38f
            )
            assertTrue(
                "Humidity violet must carry clearly stronger red channel than $label",
                (humidityViolet.red - blue.red) >= 0.35f
            )
        }
    }

    // =========================================================================
    // 3. LIQUID GLASS OPTICAL MATH, WCAG CONTRAST & ROBOLECTRIC RENDER CHECKS
    // =========================================================================

    @Test
    fun liquidGlassOpticalMath_restStateHasNonZeroRefractionAndChromaticDispersion() {
        val restDark = LiquidGlassOpticalMath.compute(lift = 0f, velocitySlotsPerSec = 0f, isDark = true)
        val restLight = LiquidGlassOpticalMath.compute(lift = 0f, velocitySlotsPerSec = 0f, isDark = false)

        assertTrue("Dark rest refraction must be non-zero", restDark.refractionStrength > 0.3f)
        assertTrue("Dark rest chromatic dispersion must be non-zero", restDark.chromaticAberrationPx > 0.5f)
        assertTrue("Dark rest bevel must be positive", restDark.bevelPx >= 12f)

        assertTrue("Light rest refraction must be non-zero", restLight.refractionStrength > 0.25f)
        assertTrue("Light rest chromatic dispersion must be non-zero", restLight.chromaticAberrationPx > 0.4f)
        assertTrue("Light rest bevel must be positive", restLight.bevelPx >= 10f)

        val liftedDark = LiquidGlassOpticalMath.compute(lift = 1f, velocitySlotsPerSec = 4f, isDark = true)
        assertTrue(liftedDark.refractionStrength > restDark.refractionStrength)
        assertTrue(liftedDark.chromaticAberrationPx > restDark.chromaticAberrationPx)
        assertTrue(liftedDark.bevelPx > restDark.bevelPx)
    }

    @Test
    fun liquidGlassTranslucencyPalette_preservesWcagContrastInDarkAndLightModes() {
        // Worst-case sky backdrop behind dark card: bright sunny lower sky (#5FB4EE)
        val darkCardOverBrightSky = GlassCardBackground.compositeOver(Color(0xFF5FB4EE))
        val darkPrimaryContrast = wcagContrast(TextPrimaryDark, darkCardOverBrightSky)
        val darkSecondaryContrast = wcagContrast(TextSecondaryDark, darkCardOverBrightSky)
        assertTrue("Dark primary text contrast ($darkPrimaryContrast) must exceed WCAG AAA 7:1", darkPrimaryContrast >= 7.0)
        assertTrue("Dark secondary text contrast ($darkSecondaryContrast) must exceed WCAG AA 4.5:1", darkSecondaryContrast >= 4.5)

        // Worst-case sky backdrop behind light card: deep night zenith (#030812)
        val lightCardOverDarkSky = GlassCardBackgroundLight.compositeOver(Color(0xFF030812))
        val lightPrimaryContrast = wcagContrast(TextPrimaryLight, lightCardOverDarkSky)
        val lightSecondaryContrast = wcagContrast(TextSecondaryLight, lightCardOverDarkSky)
        assertTrue("Light primary text contrast ($lightPrimaryContrast) must exceed WCAG AAA 7:1", lightPrimaryContrast >= 7.0)
        assertTrue("Light secondary text contrast ($lightSecondaryContrast) must exceed WCAG AA 4.5:1", lightSecondaryContrast >= 4.5)

        // New v4.9 thermal 20°C golden stop & humidity violet must remain readable on Light surfaces
        val lightTemp20 = WeatherCurvesMath.thermalColorForTempC(20.0).readableOnSurface(isDark = false)
        val lightHumidity = Color(0xFFC084FC).readableOnSurface(isDark = false)
        assertTrue(
            "Light-mode 20°C label contrast must exceed 4.5:1",
            wcagContrast(lightTemp20, Color.White) >= 4.5
        )
        assertTrue(
            "Light-mode humidity violet label contrast must exceed 4.5:1",
            wcagContrast(lightHumidity, Color.White) >= 4.5
        )
    }

    @Test
    fun weatherCurvesCard_rendersInDarkAndLightModesAndBothLanguages() {
        val report = createTestSampleReport(WeatherSource.AROME_HD)

        // Dark mode + French + Simple
        composeTestRule.setContent {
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
        composeTestRule.onNodeWithTag("weather_curves_card").assertIsDisplayed()
        composeTestRule.onNodeWithText("Température (°C)").assertIsDisplayed()
        composeTestRule.onNodeWithText("Humidité (%)").assertIsDisplayed()
        composeTestRule.onNodeWithTag("curve_mode_humidity").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("weather_curves_card").assertIsDisplayed()
    }

    @Test
    fun weatherCurvesCard_rendersInLightModeAndEnglishExpert() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        WeatherPreferencesManager.setAppLanguage(ctx, AppLanguage.ENGLISH)
        AppStrings.currentLanguage = AppLanguage.ENGLISH
        WeatherPreferencesManager.setTerminologyMode(ctx, WeatherTerminologyMode.EXPERT)
        val report = createTestSampleReport(WeatherSource.AROME_HD)

        composeTestRule.setContent {
            MyApplicationTheme(
                darkTheme = false,
                language = AppLanguage.ENGLISH,
                terminologyMode = WeatherTerminologyMode.EXPERT
            ) {
                WeatherCurvesCard(
                    hourly = report.hourly,
                    activeSource = WeatherSource.AROME_HD
                )
            }
        }
        composeTestRule.onNodeWithTag("weather_curves_card").assertIsDisplayed()
        composeTestRule.onNodeWithText("Temperature (°C)").assertIsDisplayed()
        composeTestRule.onNodeWithText("Humidity (%)").assertIsDisplayed()
        composeTestRule.onNodeWithText("Rain (%)").assertIsDisplayed()
    }

    @Test
    fun sunMoonEphemerisCard_rendersPhotorealisticEmblemsInDarkAndLightModes() {
        val report = createTestSampleReport(WeatherSource.AROME_HD)

        composeTestRule.setContent {
            MyApplicationTheme(
                darkTheme = true,
                language = AppLanguage.FRENCH,
                terminologyMode = WeatherTerminologyMode.SIMPLE
            ) {
                SunCyclesAndMoonCard(
                    todayForecast = report.daily.firstOrNull(),
                    current = report.current,
                    city = CityLocation.MERU
                )
            }
        }
        composeTestRule.onNodeWithTag("ephemeris_sun_moon_card").assertIsDisplayed()
        composeTestRule.onNodeWithText("Soleil & Lune").assertIsDisplayed()
        composeTestRule.onNodeWithText("Lever").assertIsDisplayed()
        composeTestRule.onNodeWithText("Coucher").assertIsDisplayed()
    }

    @Test
    fun sunMoonEphemerisCard_rendersNightArcInLightModeEnglish() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        WeatherPreferencesManager.setAppLanguage(ctx, AppLanguage.ENGLISH)
        AppStrings.currentLanguage = AppLanguage.ENGLISH
        val report = createTestSampleReport(WeatherSource.AROME_HD)
        val nightCurrent = report.current.copy(isDay = false, timeFormatted = "2026-04-12T23:15")

        composeTestRule.setContent {
            MyApplicationTheme(
                darkTheme = false,
                language = AppLanguage.ENGLISH,
                terminologyMode = WeatherTerminologyMode.EXPERT
            ) {
                SunCyclesAndMoonCard(
                    todayForecast = report.daily.firstOrNull(),
                    current = nightCurrent,
                    city = CityLocation.MERU
                )
            }
        }
        composeTestRule.onNodeWithTag("ephemeris_sun_moon_card").assertIsDisplayed()
        composeTestRule.onNodeWithText("Sun & Moon").assertIsDisplayed()
        composeTestRule.onNodeWithText("Sunrise").assertIsDisplayed()
        composeTestRule.onNodeWithText("Sunset").assertIsDisplayed()
    }

    @Test
    fun fullScreenWeatherAtmosphereView_rendersCleanlyInDarkModeAcrossKeyScenes() {
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true) {
                FullScreenWeatherAtmosphereView(
                    weatherCode = 95,
                    isDay = false,
                    windSpeedKmh = 38.0,
                    windDirectionDegrees = 240,
                    precipitationMm = 6.2,
                    sunrise = "06:45",
                    sunset = "20:30",
                    effects3DEnabled = true,
                    isPaused = false,
                    currentTimeFormatted = "2026-04-12T22:00",
                    cloudCoverLow = 85,
                    cloudCoverMid = 90,
                    cloudCoverHigh = 60
                )
            }
        }
        composeTestRule.waitForIdle()
    }

    @Test
    fun fullScreenWeatherAtmosphereView_rendersCleanlyInLightMode() {
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                FullScreenWeatherAtmosphereView(
                    weatherCode = 63,
                    isDay = true,
                    windSpeedKmh = 22.0,
                    windDirectionDegrees = 190,
                    precipitationMm = 3.1,
                    sunrise = "06:45",
                    sunset = "20:30",
                    effects3DEnabled = true,
                    isPaused = false,
                    currentTimeFormatted = "2026-04-12T14:00",
                    cloudCoverLow = 70,
                    cloudCoverMid = 80,
                    cloudCoverHigh = 50
                )
            }
        }
        composeTestRule.waitForIdle()
    }

    private fun wcagContrast(fg: Color, bg: Color): Double {
        val l1 = fg.luminance().toDouble()
        val l2 = bg.luminance().toDouble()
        val lighter = max(l1, l2)
        val darker = min(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }
}
