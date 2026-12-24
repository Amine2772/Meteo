package fr.meteomeru.app

import fr.meteomeru.app.data.api.RainViewerService
import fr.meteomeru.app.data.model.CurrentConditions
import fr.meteomeru.app.data.model.HourlyForecast
import fr.meteomeru.app.data.model.MinutelyRainSlot
import fr.meteomeru.app.ui.components.TimeTravelWeatherHelper
import fr.meteomeru.app.ui.components.computeRadarArrivalBadge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TimeTravelAndSatelliteRadarUnitTest {

    @Test
    fun timeTravelWeatherHelper_projectsSlotConditionsAccurately() {
        val base = CurrentConditions(
            temperature = 14.0,
            apparentTemperature = 13.0,
            humidity = 65,
            windSpeed = 12.0,
            windGusts = 20.0,
            windDirection = 220,
            precipitation = 0.0,
            weatherCode = 1,
            surfacePressure = 1016.0,
            isDay = true,
            timeFormatted = "14:00",
            dewPoint = 7.5
        )
        val nightStormSlot = HourlyForecast(
            timeFormatted = "2026-12-23T22:00",
            hourLabel = "22h",
            temperature = 7.0,
            precipitationProbability = 90,
            precipitationAmount = 4.2,
            weatherCode = 95,
            windSpeed = 32.0,
            windGusts = 58.0,
            humidity = 92,
            surfacePressure = 998.0,
            isDay = false,
            dewPoint = 5.8
        )

        val projected = TimeTravelWeatherHelper.projectConditions(base, nightStormSlot)
        assertEquals(7.0, projected.temperature, 0.01)
        assertEquals(7.0, projected.plateauTemperature, 0.01)
        assertFalse("Time-travel must never trigger fake plateau thermal inversion", projected.hasLivePlateauProbe)
        assertEquals(95, projected.weatherCode)
        assertFalse(projected.isDay)
        assertEquals(4.2, projected.precipitation, 0.01)
        assertEquals(32.0, projected.windSpeed, 0.01)
        assertEquals(58.0, projected.windGusts, 0.01)
        assertEquals(998.0, projected.surfacePressure, 0.01)
        assertEquals(5.8, projected.dewPoint, 0.01)
        assertTrue("Apparent temp should be colder during windy night storm", projected.apparentTemperature < projected.temperature)
    }

    @Test
    fun timeTravelWeatherHelper_projectsVisibilityToClearMorningFog() {
        val foggyBase = CurrentConditions(
            temperature = 6.0,
            apparentTemperature = 5.0,
            humidity = 98,
            windSpeed = 4.0,
            windGusts = 8.0,
            windDirection = 180,
            precipitation = 0.0,
            weatherCode = 45,
            surfacePressure = 1020.0,
            visibilityMeters = 400.0,
            isDay = true,
            timeFormatted = "07:00",
            dewPoint = 5.8,
            plateauTemperature = 9.0,
            hasLivePlateauProbe = true
        )
        val sunnyAfternoon = HourlyForecast(
            timeFormatted = "2026-12-23T15:00",
            hourLabel = "15h",
            temperature = 14.0,
            precipitationProbability = 0,
            precipitationAmount = 0.0,
            weatherCode = 0,
            windSpeed = 10.0,
            windGusts = 15.0,
            humidity = 55,
            surfacePressure = 1022.0,
            isDay = true,
            visibilityMeters = 18000.0
        )
        val projected = TimeTravelWeatherHelper.projectConditions(foggyBase, sunnyAfternoon)
        assertEquals(18000.0, projected.visibilityMeters, 0.1)
        assertEquals(14.0, projected.plateauTemperature, 0.01)
        assertFalse(projected.hasLivePlateauProbe)
    }

    @Test
    fun rainViewerService_satelliteWrapsAntimeridianAndInvertsMercator() {
        val wrappedNeg = RainViewerService.buildSatelliteCloudTileUrl(6, -1, 22, 10.0, -179.0)
        assertTrue(wrappedNeg.endsWith("/6/22/63.jpg"))
        val wrappedOverflow = RainViewerService.buildSatelliteCloudTileUrl(6, 65, 22, 10.0, 179.0)
        assertTrue(wrappedOverflow.endsWith("/6/22/1.jpg"))
        assertTrue(RainViewerService.isOpaqueSatelliteUrl(wrappedNeg))
        assertTrue(RainViewerService.isOpaqueSatelliteUrl(
            RainViewerService.buildSatelliteCloudTileUrl(6, 32, 22, 49.2372, 2.1350)
        ))
        assertFalse(RainViewerService.isOpaqueSatelliteUrl(
            "https://tilecache.rainviewer.com/v2/radar/1234/256/6/32/22/2/1_1.png"
        ))

        val (cx, cy, frac) = RainViewerService.tileCenterAndFraction(49.2372, 2.1350, 9)
        val (lat, lon) = RainViewerService.tileCenterLatLon(9, cx + frac.first, cy + frac.second)
        assertEquals(49.2372, lat, 0.01)
        assertEquals(2.1350, lon, 0.01)
    }

    @Test
    fun radarArrivalBadge_ignoresDryMiddleGapAndAlignsThreshold() {
        val gappedSlots = List(8) { i ->
            val mm = if (i == 0 || i == 7) 0.5 else 0.0
            MinutelyRainSlot("2026-12-23T22:00", "+${i * 15}m", i * 15, mm)
        }
        val gappedBadge = computeRadarArrivalBadge(gappedSlots, currentPrecipMm = 0.5)
        assertTrue(gappedBadge.isWet)
        assertFalse("Dry gap in the middle must not report continuous rain", gappedBadge.label.contains("continue", ignoreCase = true) || gappedBadge.label.contains("Continuous", ignoreCase = true))

        val traceSlots = List(8) { i ->
            MinutelyRainSlot("2026-12-23T22:00", "+${i * 15}m", i * 15, 0.06)
        }
        val traceBadge = computeRadarArrivalBadge(traceSlots, currentPrecipMm = 0.0)
        assertFalse("0.06 mm trace must align with 0.08 mm RainNextHourAnalyzer threshold", traceBadge.isWet)
    }

    @Test
    fun rainViewerService_satelliteUrlsSelectEumetsatInEuropeAndNasaElsewhere() {
        assertTrue(RainViewerService.isWithinEumetsatCoverage(49.2372, 2.1350)) // Méru
        assertFalse(RainViewerService.isWithinEumetsatCoverage(35.6762, 139.6503)) // Tokyo

        val meruUrl = RainViewerService.buildSatelliteCloudTileUrl(6, 32, 22, 49.2372, 2.1350)
        assertTrue(meruUrl.startsWith("https://view.eumetsat.int/geoserver/wms?"))
        assertTrue(meruUrl.contains("layers=msg_fes:ir108"))
        assertTrue(meruUrl.contains("srs=EPSG:3857"))

        val tokyoUrl = RainViewerService.buildSatelliteCloudTileUrl(6, 56, 25, 35.6762, 139.6503)
        assertTrue(tokyoUrl.startsWith("https://gibs.earthdata.nasa.gov/wmts/epsg3857/best/"))
    }

    @Test
    fun rainViewerService_satelliteOverzoomCropIsBounded() {
        val crop = RainViewerService.computeSatelliteSubTileCrop(tileX = 33, tileY = 23, mapZoom = 9, imageWidth = 256, imageHeight = 256)
        assertEquals(128, crop.width)
        assertEquals(128, crop.height)
        assertEquals(128, crop.left)
        assertEquals(128, crop.top)
    }

    @Test
    fun radarArrivalBadge_reportsDryArrivingAndActiveRain() {
        val drySlots = List(8) { i ->
            MinutelyRainSlot("2026-12-23T22:00", "+${i * 15}m", i * 15, 0.0)
        }
        val dryBadge = computeRadarArrivalBadge(drySlots, currentPrecipMm = 0.0)
        assertFalse(dryBadge.isWet)

        val arrivingSlots = drySlots.toMutableList().apply {
            this[2] = MinutelyRainSlot("2026-12-23T22:30", "+30m", 30, 0.6)
        }
        val arrivingBadge = computeRadarArrivalBadge(arrivingSlots, currentPrecipMm = 0.0)
        assertTrue(arrivingBadge.isWet)
        assertTrue(arrivingBadge.label.contains("30"))

        val activeSlots = drySlots.toMutableList().apply {
            this[0] = MinutelyRainSlot("2026-12-23T22:00", "Maint.", 0, 1.2)
            this[1] = MinutelyRainSlot("2026-12-23T22:15", "+15m", 15, 0.8)
        }
        val activeBadge = computeRadarArrivalBadge(activeSlots, currentPrecipMm = 1.2)
        assertTrue(activeBadge.isWet)
        assertTrue(activeBadge.label.contains("30"))
    }
}
