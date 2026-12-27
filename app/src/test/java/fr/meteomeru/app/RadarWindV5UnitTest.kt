package fr.meteomeru.app

import fr.meteomeru.app.data.model.MinutelyRainSlot
import fr.meteomeru.app.ui.components.computeRadarTimelineSyncState
import fr.meteomeru.app.ui.components.formatRadarTimelineOffsetLabel
import fr.meteomeru.app.ui.components.radar.WindFlowParticlePool
import fr.meteomeru.app.ui.components.radar.computeNextDoubleTapZoom
import fr.meteomeru.app.ui.components.radar.resolveWindFlowVector
import fr.meteomeru.app.util.AppLanguage
import fr.meteomeru.app.util.AppStrings
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class RadarWindV5UnitTest {

    private lateinit var previousLanguage: AppLanguage

    @Before
    fun setUp() {
        previousLanguage = AppStrings.currentLanguage
        AppStrings.currentLanguage = AppLanguage.FRENCH
    }

    @After
    fun tearDown() {
        AppStrings.currentLanguage = previousLanguage
    }

    @Test
    fun resolveWindFlowVector_followsDownwindDirection() {
        // Meteorological FROM 0° (North) blows TO 180° (South -> screen +Y)
        val fromNorth = resolveWindFlowVector(windDirectionDeg = 0, windSpeedKmh = 30.0)
        assertEquals(180, fromNorth.flowAngleDeg)
        assertEquals(0f, fromNorth.dirX, 0.001f)
        assertEquals(1f, fromNorth.dirY, 0.001f)
        assertEquals(0.5f, fromNorth.speedNormalized, 0.001f)

        // FROM 270° (West) blows TO 90° (East -> screen +X)
        val fromWest = resolveWindFlowVector(windDirectionDeg = 270, windSpeedKmh = 60.0)
        assertEquals(90, fromWest.flowAngleDeg)
        assertEquals(1f, fromWest.dirX, 0.001f)
        assertEquals(0f, fromWest.dirY, 0.001f)
        assertEquals(1f, fromWest.speedNormalized, 0.001f)

        // Handles negative and >360 angles cleanly
        val wrapped = resolveWindFlowVector(windDirectionDeg = -90, windSpeedKmh = 15.0)
        assertEquals(90, wrapped.flowAngleDeg)
        val wrappedHigh = resolveWindFlowVector(windDirectionDeg = 450, windSpeedKmh = 15.0)
        assertEquals(270, wrappedHigh.flowAngleDeg)
    }

    @Test
    fun resolveWindFlowVector_neverProducesNaN() {
        val speeds = listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, -12.0, 0.0, 150.0)
        for (speed in speeds) {
            val v = resolveWindFlowVector(windDirectionDeg = 45, windSpeedKmh = speed)
            assertTrue("dirX finite for $speed", v.dirX.isFinite())
            assertTrue("dirY finite for $speed", v.dirY.isFinite())
            assertTrue("speedNormalized finite for $speed", v.speedNormalized.isFinite())
            assertTrue("speedNormalized in [0, 1] for $speed", v.speedNormalized in 0f..1f)
        }
    }

    @Test
    fun windFlowParticlePool_stepsStablyWithoutNaN() {
        val pool = WindFlowParticlePool(count = 30)
        val vector = resolveWindFlowVector(windDirectionDeg = 225, windSpeedKmh = 28.0)
        repeat(60) {
            pool.step(dtSec = 0.032f, vector = vector)
        }
        for (i in 0 until pool.count) {
            assertTrue(pool.x[i].isFinite())
            assertTrue(pool.y[i].isFinite())
            assertTrue(pool.age[i] in 0f..1f)
        }
    }

    @Test
    fun computeNextDoubleTapZoom_cyclesAndClampsSafely() {
        assertEquals(10, computeNextDoubleTapZoom(currentZoom = 9, defaultZoom = 9, minZoom = 5, maxZoom = 11))
        assertEquals(11, computeNextDoubleTapZoom(currentZoom = 10, defaultZoom = 9, minZoom = 5, maxZoom = 11))
        assertEquals(9, computeNextDoubleTapZoom(currentZoom = 11, defaultZoom = 9, minZoom = 5, maxZoom = 11))
        // Clamping out-of-range values
        assertEquals(6, computeNextDoubleTapZoom(currentZoom = 2, defaultZoom = 9, minZoom = 5, maxZoom = 11))
        assertEquals(9, computeNextDoubleTapZoom(currentZoom = 14, defaultZoom = 9, minZoom = 5, maxZoom = 11))
        // Inverted min/max bounds still work cleanly
        assertEquals(9, computeNextDoubleTapZoom(currentZoom = 11, defaultZoom = 9, minZoom = 11, maxZoom = 5))
    }

    @Test
    fun timelineSyncState_frAndEn_offsetsAndRainWindow() {
        val nowSec = 1_700_000_000L
        val slots = listOf(
            MinutelyRainSlot("t0", "00:00", minutesFromNow = 0, precipitationMm = 0.0),
            MinutelyRainSlot("t1", "00:15", minutesFromNow = 15, precipitationMm = 0.4),
            MinutelyRainSlot("t2", "00:30", minutesFromNow = 30, precipitationMm = 0.6),
            MinutelyRainSlot("t3", "00:45", minutesFromNow = 45, precipitationMm = 0.0)
        )

        // FRENCH
        AppStrings.currentLanguage = AppLanguage.FRENCH
        assertEquals("Maint.", formatRadarTimelineOffsetLabel(0))
        assertEquals("-20 min", formatRadarTimelineOffsetLabel(-20))
        assertEquals("+15 min", formatRadarTimelineOffsetLabel(15))

        val pastDryFr = computeRadarTimelineSyncState(
            activeFrameTimestampSec = nowSec - 20L * 60L,
            nowSec = nowSec,
            minutely15Rain = slots,
            currentPrecipMm = 0.0
        )
        assertEquals(-20, pastDryFr.offsetMinutes)
        assertFalse(pastDryFr.isInPredictedRainWindow)
        assertTrue(pastDryFr.hasPredictedRain)
        assertTrue(pastDryFr.syncedLabel.startsWith("-20 min"))

        val futureRainFr = computeRadarTimelineSyncState(
            activeFrameTimestampSec = nowSec + 15L * 60L,
            nowSec = nowSec,
            minutely15Rain = slots,
            currentPrecipMm = 0.0
        )
        assertEquals(15, futureRainFr.offsetMinutes)
        assertTrue(futureRainFr.isInPredictedRainWindow)
        assertTrue(futureRainFr.syncedLabel.contains("Pluie prévue ici"))

        // ENGLISH
        AppStrings.currentLanguage = AppLanguage.ENGLISH
        assertEquals("Now", formatRadarTimelineOffsetLabel(0))
        val futureRainEn = computeRadarTimelineSyncState(
            activeFrameTimestampSec = nowSec + 15L * 60L,
            nowSec = nowSec,
            minutely15Rain = slots,
            currentPrecipMm = 0.0
        )
        assertTrue(futureRainEn.isInPredictedRainWindow)
        assertTrue(futureRainEn.syncedLabel.contains("Rain expected here"))

        val allDryEn = computeRadarTimelineSyncState(
            activeFrameTimestampSec = nowSec,
            nowSec = nowSec,
            minutely15Rain = slots.map { it.copy(precipitationMm = 0.0) },
            currentPrecipMm = 0.0
        )
        assertFalse(allDryEn.isInPredictedRainWindow)
        assertFalse(allDryEn.hasPredictedRain)
        assertTrue(allDryEn.syncedLabel.contains("Dry zone"))
    }
}
