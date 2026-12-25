package fr.meteomeru.app

import fr.meteomeru.app.data.api.RadarMapLayer
import fr.meteomeru.app.data.api.RainViewerService
import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.data.model.CurrentConditions
import fr.meteomeru.app.data.model.HourlyForecast
import fr.meteomeru.app.data.model.SpaceWeatherInfo
import fr.meteomeru.app.ui.components.NightSkyAstronomyEngine
import fr.meteomeru.app.ui.components.TimeTravelWeatherHelper
import fr.meteomeru.app.ui.components.computeCelestialScreenPosition
import java.util.Calendar
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class V4RefonteUnitTest {

    @Test
    fun eumetsatTimelineHasSixFramesWithIsoUtcTimeParamAndHybridLayer() {
        assertTrue(RadarMapLayer.entries.contains(RadarMapLayer.HYBRID))

        val nowSec = 1_766_580_000L // fixed UTC epoch
        val frames = RainViewerService.buildEumetsatTimeline(nowEpochSec = nowSec)
        assertEquals(6, frames.size)
        // Strictly chronological order
        for (i in 1 until frames.size) {
            assertTrue(frames[i].timestampSec > frames[i - 1].timestampSec)
        }
        // Each ISO UTC string ends with 'Z' and URL includes TIME=...
        frames.forEach { frame ->
            assertTrue("Expected ISO UTC ending with Z, got ${frame.isoUtc}", frame.isoUtc.endsWith("Z"))
            val url = RainViewerService.buildSatelliteCloudTileUrl(
                z = 5,
                x = 16,
                y = 11,
                latitude = CityLocation.MERU.latitude,
                longitude = CityLocation.MERU.longitude,
                isoUtcTime = frame.isoUtc
            )
            assertTrue("Expected EUMETSAT URL to contain TIME=${frame.isoUtc}, got $url", url.contains("TIME="))
            assertTrue(url.contains(frame.isoUtc))
        }
    }

    @Test
    fun celestialScreenPositionFollowsDayAndNightArcs() {
        val sunrisePos = computeCelestialScreenPosition(
            currentTimeFormatted = "2026-06-21T06:00",
            sunrise = "2026-06-21T05:50",
            sunset = "2026-06-21T21:55",
            isDay = true
        )
        val noonPos = computeCelestialScreenPosition(
            currentTimeFormatted = "2026-06-21T13:52",
            sunrise = "2026-06-21T05:50",
            sunset = "2026-06-21T21:55",
            isDay = true
        )
        val sunsetPos = computeCelestialScreenPosition(
            currentTimeFormatted = "2026-06-21T21:45",
            sunrise = "2026-06-21T05:50",
            sunset = "2026-06-21T21:55",
            isDay = true
        )
        // Smaller y = higher in the sky
        assertTrue("Expected noon (${noonPos.y}) higher than sunrise (${sunrisePos.y})", noonPos.y < sunrisePos.y)
        assertTrue("Expected noon (${noonPos.y}) higher than sunset (${sunsetPos.y})", noonPos.y < sunsetPos.y)
        assertTrue("Expected sun to move horizontally across sky", sunrisePos.x < noonPos.x && noonPos.x < sunsetPos.x)

        val moonMidNight = computeCelestialScreenPosition(
            currentTimeFormatted = "2026-12-21T02:00",
            sunrise = "2026-12-21T08:40",
            sunset = "2026-12-21T16:55",
            isDay = false
        )
        assertTrue("Moon should stay in upper sky hemisphere", moonMidNight.y in 0.05f..0.75f)
        assertTrue("Moon x should stay within screen bounds", moonMidNight.x in 0.05f..0.95f)
    }

    @Test
    fun timeTravelProjectsWindDirectionAndAvailabilityFlag() {
        val base = CurrentConditions(
            temperature = 14.0,
            apparentTemperature = 13.0,
            humidity = 65,
            windSpeed = 12.0,
            windGusts = 20.0,
            windDirection = 180,
            isWindDirectionAvailable = true,
            precipitation = 0.0,
            weatherCode = 2,
            surfacePressure = 1015.0,
            isDay = true,
            timeFormatted = "2026-12-24T12:00"
        )
        val slotWithWind = HourlyForecast(
            timeFormatted = "2026-12-24T15:00",
            hourLabel = "15h",
            temperature = 16.0,
            precipitationProbability = 10,
            precipitationAmount = 0.0,
            weatherCode = 1,
            windSpeed = 18.0,
            windGusts = 28.0,
            humidity = 58,
            isDay = true,
            surfacePressure = 1014.0,
            windDirection = 295
        )
        val projected = TimeTravelWeatherHelper.projectConditions(base, slotWithWind)
        assertEquals(295, projected.windDirection)
        assertTrue(projected.isWindDirectionAvailable)

        val slotMissingWind = slotWithWind.copy(windDirection = null)
        val baseMissing = base.copy(isWindDirectionAvailable = false)
        val projectedMissing = TimeTravelWeatherHelper.projectConditions(baseMissing, slotMissingWind)
        assertFalse(projectedMissing.isWindDirectionAvailable)
    }

    @Test
    fun primeNightWindowScoresAreContiguousAndCapDaylightHours() {
        val juneHours = (0..23).map { h ->
            HourlyForecast(
                timeFormatted = String.format("2026-06-21T%02d:00", h),
                hourLabel = String.format("%02dh", h),
                temperature = 18.0,
                precipitationProbability = 0,
                precipitationAmount = 0.0,
                weatherCode = 0,
                windSpeed = 5.0,
                windGusts = 8.0,
                humidity = 55,
                isDay = h in 6..21,
                surfacePressure = 1020.0,
                cloudCoverPercent = 0,
                cloudCoverLowPercent = 0,
                cloudCoverMidPercent = 0,
                cloudCoverHighPercent = 0
            )
        }
        val juneSolsticeMillis = Calendar.getInstance(TimeZone.getTimeZone("Europe/Paris")).apply {
            set(2026, Calendar.JUNE, 21, 18, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val report = NightSkyAstronomyEngine.analyzeTonight(
            current = CurrentConditions(
                temperature = 20.0,
                apparentTemperature = 20.0,
                humidity = 50,
                windSpeed = 5.0,
                windGusts = 8.0,
                windDirection = 180,
                precipitation = 0.0,
                weatherCode = 0,
                surfacePressure = 1020.0,
                isDay = false,
                timeFormatted = "2026-06-21T21:00"
            ),
            hourly = juneHours,
            city = CityLocation.MERU,
            spaceWeather = SpaceWeatherInfo.unavailable(),
            timezoneId = "Europe/Paris",
            nowMillis = juneSolsticeMillis
        )
        val scores = report.timeline.primeWindowScores
        assertEquals("Expected contiguous solstice night 22h->05h (8 slots, pre-sunset 21h excluded)", 8, scores.size)
        val expectedOrder = listOf(22, 23, 0, 1, 2, 3, 4, 5)
        assertEquals(expectedOrder, scores.map { it.hourOfDay })

        val slot22 = scores.first { it.hourOfDay == 22 }
        assertTrue(
            "Civil twilight 22h in June must be heavily capped, got ${slot22.score}",
            slot22.score <= 2.5
        )
        assertFalse("Civil twilight 22h in June must not be flagged best hour", slot22.isBestHour)
    }
}
