package fr.meteomeru.app

import fr.meteomeru.app.data.api.MeteoFranceVigilanceService
import fr.meteomeru.app.data.api.RainViewerService
import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.data.model.CurrentConditions
import fr.meteomeru.app.data.model.SpaceWeatherInfo
import fr.meteomeru.app.ui.components.NightSkyAstronomyEngine
import fr.meteomeru.app.ui.util.WeatherFormatters
import fr.meteomeru.app.util.AppLanguage
import fr.meteomeru.app.util.AppStrings
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class V401AuditFixUnitTest {

    @After
    fun tearDown() {
        AppStrings.currentLanguage = AppLanguage.FRENCH
    }

    @Test
    fun openDataSoftStalePayloadReturnsFailure() {
        val staleJson = """
            {
              "total_count": 1,
              "results": [
                {
                  "domain_id": "60",
                  "phenomenon_id": "1",
                  "color_id": 3,
                  "product_datetime": "2026-12-17T06:00:00Z",
                  "begin_time": "2026-12-17T06:00:00Z",
                  "end_time": "2026-12-17T18:00:00Z"
                }
              ]
            }
        """.trimIndent()
        val nowMs = 1798120800000L // 2026-12-24T14:00:00Z

        val method = MeteoFranceVigilanceService::class.java.getDeclaredMethod(
            "parseMeteoFranceOpenDataResult",
            String::class.java,
            String::class.java,
            String::class.java,
            String::class.java,
            String::class.java,
            Long::class.javaPrimitiveType
        ).apply { isAccessible = true }

        val result = method.invoke(
            MeteoFranceVigilanceService,
            staleJson,
            "60",
            "Oise",
            "Méru",
            null,
            nowMs
        )
        assertEquals("Failure", result?.javaClass?.simpleName)
    }

    @Test
    fun capXmlMessageTypeCancelIsFilteredOut() {
        val nowMs = 1798120800000L // 2026-12-24T14:00:00Z
        val cancelFeed = """
            <?xml version="1.0" encoding="UTF-8"?>
            <feed xmlns="http://www.w3.org/2005/Atom" xmlns:cap="urn:oasis:names:tc:emergency:cap:1.2">
              <entry>
                <id>test-cancel-1</id>
                <title>Wind Yellow Cancel</title>
                <cap:status>Actual</cap:status>
                <cap:message_type>Cancel</cap:message_type>
                <cap:event>Wind</cap:event>
                <cap:areaDesc>Oise</cap:areaDesc>
                <cap:onset>2026-12-24T12:00:00Z</cap:onset>
                <cap:expires>2026-12-24T22:00:00Z</cap:expires>
                <cap:parameter>
                  <cap:valueName>awareness_level</cap:valueName>
                  <cap:value>3; orange; Severe</cap:value>
                </cap:parameter>
                <cap:parameter>
                  <cap:valueName>awareness_type</cap:valueName>
                  <cap:value>1; Wind</cap:value>
                </cap:parameter>
              </entry>
            </feed>
        """.trimIndent()

        val alerts = MeteoFranceVigilanceService.parseMeteoAlarmFranceAtomXml(
            xml = cancelFeed,
            deptCode = "60",
            deptName = "Oise",
            cityName = "Méru",
            liveStormName = null,
            nowMillis = nowMs
        )
        assertTrue("Expected Cancel CAP entry to be filtered out, got: $alerts", alerts.isEmpty())
    }

    @Test
    fun rainViewerOpaqueSatelliteAndCircularEumetsatCoverage() {
        assertTrue(RainViewerService.isOpaqueSatelliteUrl("https://view.eumetsat.int/geoserver/msg_fes/wms?layers=msg_fes:ir108"))
        assertTrue(RainViewerService.isOpaqueSatelliteUrl("https://gibs.earthdata.nasa.gov/wmts/epsg3857/best/MODIS"))
        assertFalse(RainViewerService.isOpaqueSatelliteUrl("https://tilecache.rainviewer.com/v2/radar/1234/256/6/32/22/2/1_1.png"))

        // Méru (inside circular disk)
        assertTrue(RainViewerService.isWithinEumetsatCoverage(49.2, 2.1))
        // Corner of old [-65..65]^2 square: hypot(60, 60) = 84.85 > 65
        assertFalse(RainViewerService.isWithinEumetsatCoverage(60.0, 60.0))
        assertFalse(RainViewerService.isWithinEumetsatCoverage(-60.0, -60.0))
    }

    @Test
    fun formatLocalizedHourInEnglishMode() {
        AppStrings.currentLanguage = AppLanguage.ENGLISH
        assertEquals("14:00", WeatherFormatters.formatLocalizedHour("14h"))
        assertEquals("00:00", WeatherFormatters.formatLocalizedHour("00h"))
        assertEquals("09:30", WeatherFormatters.formatLocalizedHour("09h30"))
    }

    @Test
    fun nightSkyPrimeWindowMarksMissingHoursWithoutFakeCloudScore() {
        val current = CurrentConditions(
            temperature = 6.0,
            apparentTemperature = 5.0,
            humidity = 75,
            windSpeed = 8.0,
            windGusts = 12.0,
            windDirection = 180,
            precipitation = 0.0,
            weatherCode = 0,
            surfacePressure = 1018.0,
            isDay = false,
            timeFormatted = "2026-12-24T22:00"
        )
        val report = NightSkyAstronomyEngine.analyzeTonight(
            current = current,
            hourly = emptyList(),
            city = CityLocation.MERU,
            spaceWeather = SpaceWeatherInfo.unavailable()
        )
        assertTrue("Expected primeWindowScores to be populated", report.timeline.primeWindowScores.isNotEmpty())
        report.timeline.primeWindowScores.forEach { slot ->
            assertFalse("Missing hour ${slot.hourLabel} must set hasForecastData = false", slot.hasForecastData)
            assertEquals("Missing hour ${slot.hourLabel} must not fabricate 50% cloud cover", 0, slot.effectiveCloudPct)
            assertEquals("Missing hour ${slot.hourLabel} must score 0.0", 0.0, slot.score, 0.001)
        }
    }

    @Test
    fun smartBriefingAndOutfitBadgesUseConsistentFeelsLikeThresholds() {
        AppStrings.currentLanguage = AppLanguage.FRENCH
        val chillyWind = CurrentConditions(
            temperature = 10.0,
            apparentTemperature = 7.0,
            humidity = 75,
            windSpeed = 13.0,
            windGusts = 22.0,
            windDirection = 220,
            precipitation = 0.0,
            weatherCode = 3,
            surfacePressure = 1018.0,
            isDay = true,
            timeFormatted = "2026-12-24T16:25"
        )
        val chillyAdvice = fr.meteomeru.app.ui.components.computeSmartWeatherAdvice(
            current = chillyWind,
            hourly = emptyList(),
            today = null,
            cityName = "Saint-Gratien"
        )
        val chillyBadges = fr.meteomeru.app.ui.components.SmartOutfitAdvisor.computeBadges(
            current = chillyWind,
            hourly = emptyList(),
            today = null
        )
        assertTrue("Expected coat advice at feelsLike=7.0°C, got: ${chillyAdvice.activityAdvice}", chillyAdvice.activityAdvice.contains("manteau", ignoreCase = true))
        assertTrue("Expected coat badge at feelsLike=7.0°C", chillyBadges.any { it.label.contains("Manteau", ignoreCase = true) })

        val mildWind = chillyWind.copy(temperature = 14.0, apparentTemperature = 12.0)
        val mildAdvice = fr.meteomeru.app.ui.components.computeSmartWeatherAdvice(
            current = mildWind,
            hourly = emptyList(),
            today = null,
            cityName = "Saint-Gratien"
        )
        val mildBadges = fr.meteomeru.app.ui.components.SmartOutfitAdvisor.computeBadges(
            current = mildWind,
            hourly = emptyList(),
            today = null
        )
        assertTrue("Expected light jacket advice at feelsLike=12.0°C, got: ${mildAdvice.activityAdvice}", mildAdvice.activityAdvice.contains("veste légère", ignoreCase = true))
        assertTrue("Expected light jacket badge at feelsLike=12.0°C", mildBadges.any { it.label.contains("Veste légère", ignoreCase = true) })
    }
}
