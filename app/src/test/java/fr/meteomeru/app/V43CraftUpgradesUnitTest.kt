package fr.meteomeru.app

import android.content.Context
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.font.FontListFontFamily
import androidx.test.core.app.ApplicationProvider
import fr.meteomeru.app.data.model.AppVersionInfo
import fr.meteomeru.app.ui.components.radar.RadarWindAdvectionMath
import fr.meteomeru.app.ui.theme.OutfitFontFamily
import fr.meteomeru.app.ui.theme.PlusJakartaFontFamily
import fr.meteomeru.app.ui.util.CardWeatherPhysicsResolver
import fr.meteomeru.app.ui.util.CardWeatherSurfaceMode
import fr.meteomeru.app.ui.util.LIQUID_GLASS_LENS_AGSL
import fr.meteomeru.app.ui.util.LiquidGlassOpticalMath
import fr.meteomeru.app.util.AppLanguage
import fr.meteomeru.app.util.AppStrings
import fr.meteomeru.app.util.WeatherPreferencesManager
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Unit tests for Météo Méru v4.3.0 (Build 45) craft upgrades:
 * - LiquidGlassOpticalMath & AGSL shader contract
 * - CardWeatherPhysicsResolver pure state machine
 * - RadarWindAdvectionMath pure downwind advection & smoothstep
 * - Variable font families (OutfitFontFamily / PlusJakartaFontFamily)
 * - AppVersionInfo 4.3.0 / Build 45
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class V43CraftUpgradesUnitTest {

    private var previousLanguage: AppLanguage = AppLanguage.SYSTEM

    @Before
    fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        WeatherPreferencesManager.init(ctx)
        previousLanguage = AppStrings.currentLanguage
        WeatherPreferencesManager.setAppLanguage(ctx, AppLanguage.FRENCH)
        AppStrings.currentLanguage = AppLanguage.FRENCH
    }

    @After
    fun tearDown() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        WeatherPreferencesManager.setAppLanguage(ctx, previousLanguage)
        AppStrings.currentLanguage = previousLanguage
    }

    // -------------------------------------------------------------------------
    // 1. LiquidGlassOpticalMath & AGSL Contract
    // -------------------------------------------------------------------------

    @Test
    fun liquidGlassOpticalMath_scalesWithLiftVelocityAndTheme() {
        val restLight = LiquidGlassOpticalMath.compute(lift = 0f, velocitySlotsPerSec = 0f, isDark = false)
        val restDark = LiquidGlassOpticalMath.compute(lift = 0f, velocitySlotsPerSec = 0f, isDark = true)
        val activeDark = LiquidGlassOpticalMath.compute(lift = 1f, velocitySlotsPerSec = 6f, isDark = true)

        assertTrue(restDark.refractionStrength > restLight.refractionStrength)
        assertTrue(activeDark.refractionStrength > restDark.refractionStrength)
        assertTrue(activeDark.chromaticAberrationPx > restDark.chromaticAberrationPx)
        assertTrue(activeDark.bevelPx > restDark.bevelPx)

        assertTrue(activeDark.refractionStrength in 0f..1.25f)
        assertTrue(activeDark.chromaticAberrationPx in 0f..3.2f)
        assertTrue(activeDark.bevelPx in 6f..28f)
    }

    @Test
    fun liquidGlassOpticalMath_guardsNonFiniteInputs() {
        val safe = LiquidGlassOpticalMath.compute(
            lift = Float.NaN,
            velocitySlotsPerSec = Float.POSITIVE_INFINITY,
            isDark = true
        )
        val baseline = LiquidGlassOpticalMath.compute(
            lift = 0f,
            velocitySlotsPerSec = 0f,
            isDark = true
        )
        assertTrue(safe.refractionStrength.isFinite())
        assertTrue(safe.chromaticAberrationPx.isFinite())
        assertTrue(safe.bevelPx.isFinite())
        assertEquals(baseline.refractionStrength, safe.refractionStrength, 0.001f)
        assertEquals(baseline.chromaticAberrationPx, safe.chromaticAberrationPx, 0.001f)
        assertEquals(baseline.bevelPx, safe.bevelPx, 0.001f)
    }

    @Test
    fun liquidGlassAgslShader_declaresExpectedUniformsAndMain() {
        assertTrue(LIQUID_GLASS_LENS_AGSL.contains("uniform shader composable;"))
        assertTrue(LIQUID_GLASS_LENS_AGSL.contains("uniform float2 resolution;"))
        assertTrue(LIQUID_GLASS_LENS_AGSL.contains("uniform float4 lensRect;"))
        assertTrue(LIQUID_GLASS_LENS_AGSL.contains("uniform float cornerRadius;"))
        assertTrue(LIQUID_GLASS_LENS_AGSL.contains("uniform float refractionStrength;"))
        assertTrue(LIQUID_GLASS_LENS_AGSL.contains("uniform float chromaticPx;"))
        assertTrue(LIQUID_GLASS_LENS_AGSL.contains("uniform float lift;"))
        assertTrue(LIQUID_GLASS_LENS_AGSL.contains("uniform float isDark;"))
        assertTrue(LIQUID_GLASS_LENS_AGSL.contains("half4 main(float2 fragCoord)"))
        assertTrue(LIQUID_GLASS_LENS_AGSL.contains("sdRoundedBox"))
    }

    // -------------------------------------------------------------------------
    // 2. CardWeatherPhysicsResolver
    // -------------------------------------------------------------------------

    @Test
    fun cardWeatherPhysicsResolver_prioritizesSnowRainFrostAndNone() {
        // Snow wins even when precipitation and freezing temperature also match
        val snow = CardWeatherPhysicsResolver.resolve(
            weatherCode = 73,
            precipitationMm = 2.0,
            temperatureC = -1.5,
            windSpeedKmh = 20.0,
            isDark = true,
            animationsAllowed = true
        )
        assertEquals(CardWeatherSurfaceMode.SNOW_CAP, snow.mode)
        assertTrue(snow.intensity in 0.35f..1f)

        // Rain by precipitation threshold even on clear code
        val rainPrecip = CardWeatherPhysicsResolver.resolve(
            weatherCode = 2,
            precipitationMm = 0.5,
            temperatureC = 12.0,
            windSpeedKmh = 15.0,
            isDark = false,
            animationsAllowed = true
        )
        assertEquals(CardWeatherSurfaceMode.RAIN_SPLASH, rainPrecip.mode)

        // Storm code -> high intensity RAIN_SPLASH
        val storm = CardWeatherPhysicsResolver.resolve(
            weatherCode = 95,
            precipitationMm = 0.0,
            temperatureC = 18.0,
            windSpeedKmh = 60.0,
            isDark = true,
            animationsAllowed = true
        )
        assertEquals(CardWeatherSurfaceMode.RAIN_SPLASH, storm.mode)
        assertTrue(storm.intensity >= 0.90f)
        assertEquals(1f, storm.windDrift, 0.001f)

        // Dry freezing weather -> FROST_RIM
        val frost = CardWeatherPhysicsResolver.resolve(
            weatherCode = 0,
            precipitationMm = 0.0,
            temperatureC = -2.0,
            windSpeedKmh = 5.0,
            isDark = true,
            animationsAllowed = false
        )
        assertEquals(CardWeatherSurfaceMode.FROST_RIM, frost.mode)
        assertTrue(frost.intensity in 0.28f..1f)

        // Mild dry weather -> NONE
        val clear = CardWeatherPhysicsResolver.resolve(
            weatherCode = 1,
            precipitationMm = 0.1,
            temperatureC = 16.0,
            windSpeedKmh = 10.0,
            isDark = false,
            animationsAllowed = true
        )
        assertEquals(CardWeatherSurfaceMode.NONE, clear.mode)
        assertEquals(0f, clear.intensity, 0.001f)
    }

    @Test
    fun cardWeatherPhysicsResolver_guardsNonFiniteInputs() {
        val state = CardWeatherPhysicsResolver.resolve(
            weatherCode = 0,
            precipitationMm = Double.NaN,
            temperatureC = Double.NEGATIVE_INFINITY,
            windSpeedKmh = Double.POSITIVE_INFINITY,
            isDark = true,
            animationsAllowed = true
        )
        assertEquals(CardWeatherSurfaceMode.NONE, state.mode)
        assertTrue(state.intensity.isFinite())
        assertTrue(state.windDrift.isFinite())
        assertEquals(0f, state.windDrift, 0.001f)
    }

    // -------------------------------------------------------------------------
    // 3. RadarWindAdvectionMath
    // -------------------------------------------------------------------------

    @Test
    fun radarWindAdvectionMath_smoothstepIsBoundedAndMonotonic() {
        assertEquals(0f, RadarWindAdvectionMath.smoothstep(-0.5f), 0.0001f)
        assertEquals(0f, RadarWindAdvectionMath.smoothstep(0f), 0.0001f)
        assertEquals(0.5f, RadarWindAdvectionMath.smoothstep(0.5f), 0.0001f)
        assertEquals(1f, RadarWindAdvectionMath.smoothstep(1f), 0.0001f)
        assertEquals(1f, RadarWindAdvectionMath.smoothstep(1.5f), 0.0001f)
        assertEquals(0f, RadarWindAdvectionMath.smoothstep(Float.NaN), 0.0001f)
        assertTrue(RadarWindAdvectionMath.smoothstep(0.25f) < RadarWindAdvectionMath.smoothstep(0.5f))
        assertTrue(RadarWindAdvectionMath.smoothstep(0.5f) < RadarWindAdvectionMath.smoothstep(0.75f))
    }

    @Test
    fun radarWindAdvectionMath_computesDownwindVectorAndClamps() {
        // Light wind (< 2.0 km/h) or non-finite values -> Offset.Zero
        assertEquals(
            Offset.Zero,
            RadarWindAdvectionMath.computeFrameAdvectionPx(
                windSpeedKmh = 1.5,
                windDirectionDeg = 270,
                frameDeltaMinutes = 10.0,
                latitudeDeg = 49.24,
                zoom = 7,
                tilePx = 256f
            )
        )
        assertEquals(
            Offset.Zero,
            RadarWindAdvectionMath.computeFrameAdvectionPx(
                windSpeedKmh = Double.NaN,
                windDirectionDeg = 90,
                frameDeltaMinutes = 10.0,
                latitudeDeg = 49.24,
                zoom = 7,
                tilePx = 256f
            )
        )

        // West wind (FROM 270°) blows EAST (+180° -> TO 90° => positive X, ~0 Y)
        val eastAdv = RadarWindAdvectionMath.computeFrameAdvectionPx(
            windSpeedKmh = 36.0,
            windDirectionDeg = 270,
            frameDeltaMinutes = 10.0,
            latitudeDeg = 49.24,
            zoom = 7,
            tilePx = 256f
        )
        assertTrue("Expected positive X downwind drift, got $eastAdv", eastAdv.x > 0f)
        assertTrue("Expected near-zero Y drift for west wind, got $eastAdv", abs(eastAdv.y) < 0.01f)

        // North wind (FROM 0°) blows SOUTH (+180° -> TO 180° => ~0 X, positive Y on screen)
        val southAdv = RadarWindAdvectionMath.computeFrameAdvectionPx(
            windSpeedKmh = 36.0,
            windDirectionDeg = 0,
            frameDeltaMinutes = 10.0,
            latitudeDeg = 49.24,
            zoom = 7,
            tilePx = 256f
        )
        assertTrue("Expected near-zero X drift for north wind, got $southAdv", abs(southAdv.x) < 0.01f)
        assertTrue("Expected positive Y downwind drift, got $southAdv", southAdv.y > 0f)

        // Extreme wind clamps strictly to <= 0.35f * tilePx
        val tilePx = 300f
        val clamped = RadarWindAdvectionMath.computeFrameAdvectionPx(
            windSpeedKmh = 600.0,
            windDirectionDeg = 225,
            frameDeltaMinutes = 60.0,
            latitudeDeg = 49.24,
            zoom = 10,
            tilePx = tilePx
        )
        val magnitude = hypot(clamped.x, clamped.y)
        assertTrue(
            "Expected magnitude <= ${0.35f * tilePx}, got $magnitude",
            magnitude <= 0.35f * tilePx + 0.01f
        )
    }

    // -------------------------------------------------------------------------
    // 4. Variable Font Families
    // -------------------------------------------------------------------------

    @Test
    fun variableFontFamilies_areLoadedWithExpectedWeights() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        assertNotNull(OutfitFontFamily)
        assertNotNull(PlusJakartaFontFamily)
        assertTrue(OutfitFontFamily is FontListFontFamily)
        assertTrue(PlusJakartaFontFamily is FontListFontFamily)
        assertEquals(6, (OutfitFontFamily as FontListFontFamily).fonts.size)
        assertEquals(4, (PlusJakartaFontFamily as FontListFontFamily).fonts.size)

        // Confirm raw TTF resources open cleanly in Android resource system
        val outfitRes = ctx.resources.openRawResource(R.font.outfit_variable).use { it.readBytes() }
        val jakartaRes = ctx.resources.openRawResource(R.font.plus_jakarta_sans_variable).use { it.readBytes() }
        assertTrue("Outfit variable font must exceed 80 KB", outfitRes.size > 80_000)
        assertTrue("Plus Jakarta Sans variable font must exceed 80 KB", jakartaRes.size > 80_000)
    }

    // -------------------------------------------------------------------------
    // 5. AppVersionInfo (consistent head & v4.3.0 entry preserved)
    // -------------------------------------------------------------------------

    @Test
    fun appVersionInfo_matchesCurrentAndPreservesV430() {
        assertEquals(BuildConfig.VERSION_NAME, AppVersionInfo.currentVersionName)
        assertEquals(BuildConfig.VERSION_CODE, AppVersionInfo.currentVersionCode)
        assertEquals(AppVersionInfo.currentVersionCode, AppVersionInfo.releaseHistory.size)

        val latest = AppVersionInfo.releaseHistory.first()
        assertEquals(AppVersionInfo.currentVersionName, latest.version)
        assertEquals(AppVersionInfo.currentVersionCode, latest.buildNumber)
        assertFalse(latest.title.isBlank())
        assertFalse(latest.titleEn.isNullOrBlank())
        assertTrue(latest.changes.isNotEmpty())
        assertFalse(latest.changesEn.isNullOrEmpty())

        val v450 = AppVersionInfo.releaseHistory.first { it.version == "4.5.0" }
        assertEquals(48, v450.buildNumber)
        assertTrue(v450.isMajor)
        assertTrue(v450.titleEn?.contains("Simple & Expert Mode v4.5") == true)

        val v43 = AppVersionInfo.releaseHistory.first { it.version == "4.3.0" }
        assertEquals(45, v43.buildNumber)
        assertTrue(v43.isMajor)
        assertTrue(v43.titleEn?.contains("Craft v4.3") == true)
        assertTrue(v43.changes.isNotEmpty())
        assertFalse(v43.changesEn.isNullOrEmpty())
    }
}
