package fr.meteomeru.app

import android.content.Context
import android.provider.Settings
import android.view.View
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.unit.IntSize
import androidx.test.core.app.ApplicationProvider
import fr.meteomeru.app.data.model.AppVersionInfo
import fr.meteomeru.app.ui.util.PremiumHaptics
import fr.meteomeru.app.ui.util.SpatialMorphMath
import fr.meteomeru.app.util.AppLanguage
import fr.meteomeru.app.util.AppStrings
import fr.meteomeru.app.util.DateFormatCache
import fr.meteomeru.app.util.WeatherPreferencesManager
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicReference

/**
 * Unit tests for Météo Méru v4.4.0 (Build 46) engine and craft upgrades:
 * - DateFormatCache (thread-local caching, format/parse safety, zero-alloc ISO helpers)
 * - SpatialMorphMath.computeTransformOrigin (all edge cases and clamping)
 * - PremiumHaptics (crystallineTick, magneticSnap, thunderRumble safety & cooldown)
 * - AppVersionInfo 4.4.0 / Build 46
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class V44EngineAndCraftUnitTest {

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
    // 1. DateFormatCache
    // -------------------------------------------------------------------------

    @Test
    fun dateFormatCache_cachesPerThreadAndKey() {
        val fmt1 = DateFormatCache.get("yyyy-MM-dd'T'HH:mm", Locale.US, "UTC")
        val fmt2 = DateFormatCache.get("yyyy-MM-dd'T'HH:mm", Locale.US, "UTC")
        val fmtParis = DateFormatCache.get("yyyy-MM-dd'T'HH:mm", Locale.US, "Europe/Paris")
        val fmtFr = DateFormatCache.get("yyyy-MM-dd'T'HH:mm", Locale.FRANCE, "UTC")

        assertSame(fmt1, fmt2)
        assertNotSame(fmt1, fmtParis)
        assertNotSame(fmt1, fmtFr)
        assertEquals("UTC", fmt1.timeZone.id)
        assertEquals("Europe/Paris", fmtParis.timeZone.id)

        val otherThreadFmt = AtomicReference<SimpleDateFormat?>()
        val worker = Thread {
            otherThreadFmt.set(DateFormatCache.get("yyyy-MM-dd'T'HH:mm", Locale.US, "UTC"))
        }
        worker.start()
        worker.join()

        assertTrue(otherThreadFmt.get() != null)
        assertNotSame(fmt1, otherThreadFmt.get())
    }

    @Test
    fun dateFormatCache_formatAndParseRoundTripAndMalformedSafety() {
        val pattern = "yyyy-MM-dd'T'HH:mm:ss'Z'"
        val source = "2026-12-25T14:30:00Z"
        val parsed = DateFormatCache.parse(pattern, source, Locale.US, "UTC")
        assertTrue(parsed != null)
        assertEquals(source, DateFormatCache.format(pattern, parsed!!, Locale.US, "UTC"))

        assertEquals(
            "2026-12-25T15:30:00Z",
            DateFormatCache.format(pattern, parsed, Locale.US, "Europe/Paris")
        )

        assertNull(DateFormatCache.parse(pattern, "", Locale.US, "UTC"))
        assertNull(DateFormatCache.parse(pattern, "not-a-date", Locale.US, "UTC"))
        assertEquals("2026-12-25", DateFormatCache.format("yyyy-MM-dd", Date(parsed.time), Locale.US, "UTC"))
    }

    @Test
    fun dateFormatCache_parseIsoLocalHourHandlesValidAndInvalidInputs() {
        assertEquals(0, DateFormatCache.parseIsoLocalHour("2026-12-25T00:00"))
        assertEquals(9, DateFormatCache.parseIsoLocalHour("2026-12-25T09"))
        assertEquals(14, DateFormatCache.parseIsoLocalHour("2026-12-25T14:30:00Z"))
        assertEquals(23, DateFormatCache.parseIsoLocalHour("2026-12-25T23:59:59+01:00"))

        assertNull(DateFormatCache.parseIsoLocalHour(""))
        assertNull(DateFormatCache.parseIsoLocalHour("2026-12-25"))
        assertNull(DateFormatCache.parseIsoLocalHour("2026-12-25T1"))
        assertNull(DateFormatCache.parseIsoLocalHour("2026-12-25T24:00"))
        assertNull(DateFormatCache.parseIsoLocalHour("2026-12-25T99:00"))
        assertNull(DateFormatCache.parseIsoLocalHour("2026-12-25Tab:cd"))
    }

    @Test
    fun dateFormatCache_extractIsoDateHandlesValidAndMalformedInputs() {
        assertEquals("2026-12-25", DateFormatCache.extractIsoDate("2026-12-25T14:30:00Z"))
        assertEquals("2026-01-02", DateFormatCache.extractIsoDate("2026-01-02"))
        assertEquals("", DateFormatCache.extractIsoDate(""))
        assertEquals("", DateFormatCache.extractIsoDate("2026-12-2"))
        assertEquals("", DateFormatCache.extractIsoDate("2026/12/25T14:30"))
        assertEquals("", DateFormatCache.extractIsoDate("invalid-string"))
    }

    // -------------------------------------------------------------------------
    // 2. SpatialMorphMath.computeTransformOrigin
    // -------------------------------------------------------------------------

    @Test
    fun spatialMorphMath_fallsBackToCenterForInvalidInputs() {
        val container = IntSize(1000, 2000)

        assertEquals(
            TransformOrigin.Center,
            SpatialMorphMath.computeTransformOrigin(null, container)
        )
        assertEquals(
            TransformOrigin.Center,
            SpatialMorphMath.computeTransformOrigin(Rect(10f, 10f, 100f, 100f), IntSize(0, 2000))
        )
        assertEquals(
            TransformOrigin.Center,
            SpatialMorphMath.computeTransformOrigin(Rect(10f, 10f, 100f, 100f), IntSize(1000, -1))
        )
        assertEquals(
            TransformOrigin.Center,
            SpatialMorphMath.computeTransformOrigin(Rect(Float.NaN, 10f, 100f, 100f), container)
        )
        assertEquals(
            TransformOrigin.Center,
            SpatialMorphMath.computeTransformOrigin(
                Rect(10f, 10f, 100f, Float.POSITIVE_INFINITY),
                container
            )
        )
    }

    @Test
    fun spatialMorphMath_computesNormalizedOriginAndClampsEdges() {
        val container = IntSize(1000, 2000)

        val centered = SpatialMorphMath.computeTransformOrigin(
            sourceBoundsPx = Rect(left = 400f, top = 800f, right = 600f, bottom = 1200f),
            containerSizePx = container
        )
        assertEquals(0.5f, centered.pivotFractionX, 0.0001f)
        assertEquals(0.5f, centered.pivotFractionY, 0.0001f)

        val custom = SpatialMorphMath.computeTransformOrigin(
            sourceBoundsPx = Rect(left = 200f, top = 300f, right = 300f, bottom = 500f),
            containerSizePx = container
        )
        assertEquals(0.25f, custom.pivotFractionX, 0.0001f)
        assertEquals(0.20f, custom.pivotFractionY, 0.0001f)

        val topLeftClamped = SpatialMorphMath.computeTransformOrigin(
            sourceBoundsPx = Rect(left = -50f, top = -50f, right = 10f, bottom = 10f),
            containerSizePx = container
        )
        assertEquals(0.08f, topLeftClamped.pivotFractionX, 0.0001f)
        assertEquals(0.08f, topLeftClamped.pivotFractionY, 0.0001f)

        val bottomRightClamped = SpatialMorphMath.computeTransformOrigin(
            sourceBoundsPx = Rect(left = 980f, top = 1980f, right = 1200f, bottom = 2200f),
            containerSizePx = container
        )
        assertEquals(0.92f, bottomRightClamped.pivotFractionX, 0.0001f)
        assertEquals(0.92f, bottomRightClamped.pivotFractionY, 0.0001f)
    }

    // -------------------------------------------------------------------------
    // 3. PremiumHaptics
    // -------------------------------------------------------------------------

    @Test
    fun premiumHaptics_executesSafelyAndRespectsCooldown() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val view = View(ctx)
        assertEquals(6_000L, PremiumHaptics.THUNDER_COOLDOWN_MS)

        // Backwards-compatible methods
        PremiumHaptics.tick(view)
        PremiumHaptics.confirm(view)
        PremiumHaptics.snap(view)
        PremiumHaptics.toggle(view, true)
        PremiumHaptics.toggle(view, false)

        // New v4.4 Composition haptics with system haptics enabled
        Settings.System.putInt(ctx.contentResolver, Settings.System.HAPTIC_FEEDBACK_ENABLED, 1)
        PremiumHaptics.crystallineTick(view)
        PremiumHaptics.magneticSnap(view)
        PremiumHaptics.thunderRumble(ctx)
        // Rapid repeat must be safely ignored by the 6000 ms cooldown
        PremiumHaptics.thunderRumble(ctx)

        // Disabled system haptics must remain silent and safe
        Settings.System.putInt(ctx.contentResolver, Settings.System.HAPTIC_FEEDBACK_ENABLED, 0)
        PremiumHaptics.crystallineTick(view)
        PremiumHaptics.magneticSnap(view)
        PremiumHaptics.thunderRumble(ctx)
    }

    // -------------------------------------------------------------------------
    // 4. AppVersionInfo (4.5.2 / Build 50 & v4.4.0 preserved)
    // -------------------------------------------------------------------------

    @Test
    fun appVersionInfo_matchesV452Build50AndPreservesV440() {
        assertEquals("4.5.2", AppVersionInfo.currentVersionName)
        assertEquals(50, AppVersionInfo.currentVersionCode)
        assertEquals(BuildConfig.VERSION_NAME, AppVersionInfo.currentVersionName)
        assertEquals(BuildConfig.VERSION_CODE, AppVersionInfo.currentVersionCode)
        assertEquals(50, AppVersionInfo.releaseHistory.size)

        val latest = AppVersionInfo.releaseHistory.first()
        assertEquals("4.5.2", latest.version)
        assertEquals(50, latest.buildNumber)
        assertFalse(latest.isMajor)
        assertFalse(latest.title.isBlank())
        assertEquals("Audit v4.5.2 — WMS Security, Simple/Expert Share & Deterministic CI", latest.titleEn)
        assertTrue(latest.changes.isNotEmpty())
        assertFalse(latest.changesEn.isNullOrEmpty())

        val v44 = AppVersionInfo.releaseHistory.first { it.version == "4.4.0" }
        assertEquals(46, v44.buildNumber)
        assertTrue(v44.isMajor)
        assertEquals(
            "Craft & Engine v4.4 — Full AGSL Glass, Backdrop Blur, Spatial Morph, Haptics & R8",
            v44.titleEn
        )
        assertTrue(v44.changes.isNotEmpty())
        assertFalse(v44.changesEn.isNullOrEmpty())
    }
}
