package fr.meteomeru.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.squareup.moshi.Moshi
import fr.meteomeru.app.data.api.AirQualityResponseDto
import fr.meteomeru.app.data.api.ForecastResponseDto
import fr.meteomeru.app.data.api.MeteoFranceVigilanceService
import fr.meteomeru.app.data.api.NoaaSpaceWeatherService
import fr.meteomeru.app.data.api.RainViewerService
import fr.meteomeru.app.data.model.AppVersionInfo
import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.data.model.VigilanceLevel
import fr.meteomeru.app.data.model.WeatherSource
import fr.meteomeru.app.data.repository.WeatherRepository
import fr.meteomeru.app.util.AppLanguage
import fr.meteomeru.app.util.AppStrings
import fr.meteomeru.app.util.WeatherPreferencesManager
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Contract tests over real, partial, and malformed API payloads:
 * - Météo-France / MeteoAlarm Vigilance CAP Atom XML (Alert, Update, Cancel, Error, malformed/empty, FR polish)
 * - Open-Meteo / ECMWF / AirQuality Moshi contracts & NOAA Kp / solar wind parsers (null/NaN/out-of-bounds)
 * - EUMETSAT / NASA GIBS geographic coverage, timelines, and URL construction
 * - AppVersionInfo (4.4.0 Build 46, strictly descending build numbers, EN translations present)
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ApiContractParserUnitTest {

    private val moshi: Moshi = Moshi.Builder().build()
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
    // 1. Vigilance CAP Atom XML
    // -------------------------------------------------------------------------

    private fun isoUtcOffset(deltaMs: Long, baseMs: Long): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return fmt.format(Date(baseMs + deltaMs))
    }

    @Test
    fun vigilanceCap_parsesActiveAlertAndPolishesFrenchText() {
        val nowMs = 1_766_620_800_000L // Fixed UTC reference
        val onset = isoUtcOffset(-3600_000L, nowMs)
        val expires = isoUtcOffset(+6 * 3600_000L, nowMs)

        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <feed xmlns="http://www.w3.org/2005/Atom" xmlns:cap="urn:oasis:names:tc:emergency:cap:1.2">
              <entry>
                <id>mf-60-alert-001</id>
                <title>Vigilance Vent violent sur l'Oise</title>
                <summary>  &lt;b&gt;fortes rafales&lt;/b&gt; liées à la tempête Borel attendues sur le département ..  </summary>
                <cap:status>Actual</cap:status>
                <cap:msgType>Alert</cap:msgType>
                <cap:event>Wind</cap:event>
                <cap:onset>$onset</cap:onset>
                <cap:expires>$expires</cap:expires>
                <cap:areaDesc>Oise</cap:areaDesc>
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
            xml = xml,
            deptCode = "60",
            deptName = "Oise",
            cityName = "Méru",
            nowMillis = nowMs
        )

        assertEquals(1, alerts.size)
        val alert = alerts.first()
        assertEquals(VigilanceLevel.ORANGE, alert.level)
        assertEquals("Tempête Borel", alert.eventName)
        assertTrue(
            "Description must start uppercase and have clean punctuation: '${alert.description}'",
            alert.description.first().isUpperCase() &&
                alert.description.endsWith(".") &&
                !alert.description.contains("<b>") &&
                !alert.description.contains("..") &&
                !alert.description.contains(" .")
        )
    }

    @Test
    fun vigilanceCap_handlesUpdateAndIgnoresCancelErrorTestAndWrongDept() {
        val nowMs = 1_766_620_800_000L
        val onset = isoUtcOffset(+2 * 3600_000L, nowMs)
        val expires = isoUtcOffset(+12 * 3600_000L, nowMs)
        val expired = isoUtcOffset(-3600_000L, nowMs)

        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <feed xmlns="http://www.w3.org/2005/Atom" xmlns:cap="urn:oasis:names:tc:emergency:cap:1.2">
              <entry>
                <id>mf-60-cancel-1</id>
                <title>Fin de vigilance Orages</title>
                <summary>Alerte levée sur l'Oise.</summary>
                <cap:status>Actual</cap:status>
                <cap:msgType>Cancel</cap:msgType>
                <cap:event>Thunderstorms</cap:event>
                <cap:onset>$onset</cap:onset>
                <cap:expires>$expires</cap:expires>
                <cap:areaDesc>Oise</cap:areaDesc>
                <cap:parameter><cap:valueName>awareness_level</cap:valueName><cap:value>3; orange; Severe</cap:value></cap:parameter>
              </entry>
              <entry>
                <id>mf-60-err-1</id>
                <title>Erreur technique</title>
                <cap:status>Actual</cap:status>
                <cap:message_type>Error</cap:message_type>
                <cap:event>Rain</cap:event>
                <cap:expires>$expires</cap:expires>
                <cap:areaDesc>Oise</cap:areaDesc>
                <cap:parameter><cap:valueName>awareness_level</cap:valueName><cap:value>4; red; Extreme</cap:value></cap:parameter>
              </entry>
              <entry>
                <id>mf-95-wrong-dept</id>
                <title>Vigilance Val-d'Oise</title>
                <cap:status>Actual</cap:status>
                <cap:msgType>Alert</cap:msgType>
                <cap:event>Snow/Ice</cap:event>
                <cap:expires>$expires</cap:expires>
                <cap:areaDesc>Val-d'Oise</cap:areaDesc>
                <cap:parameter><cap:valueName>awareness_level</cap:valueName><cap:value>3; orange; Severe</cap:value></cap:parameter>
              </entry>
              <entry>
                <id>mf-60-expired</id>
                <title>Ancienne alerte</title>
                <cap:status>Actual</cap:status>
                <cap:msgType>Alert</cap:msgType>
                <cap:event>Fog</cap:event>
                <cap:expires>$expired</cap:expires>
                <cap:areaDesc>Oise</cap:areaDesc>
                <cap:parameter><cap:valueName>awareness_level</cap:valueName><cap:value>2; yellow; Moderate</cap:value></cap:parameter>
              </entry>
              <entry>
                <id>mf-60-update-valid</id>
                <title>Mise à jour vigilance Neige-Verglas</title>
                <summary>Chaussées localement glissantes prévues sur l'Oise cette nuit.</summary>
                <cap:status>Actual</cap:status>
                <cap:msgType>Update</cap:msgType>
                <cap:event>Snow/Ice</cap:event>
                <cap:onset>$onset</cap:onset>
                <cap:expires>$expires</cap:expires>
                <cap:areaDesc>Oise</cap:areaDesc>
                <cap:parameter><cap:valueName>awareness_level</cap:valueName><cap:value>2; yellow; Moderate</cap:value></cap:parameter>
                <cap:parameter><cap:valueName>awareness_type</cap:valueName><cap:value>2; Snow-Ice</cap:value></cap:parameter>
              </entry>
            </feed>
        """.trimIndent()

        val alerts = MeteoFranceVigilanceService.parseMeteoAlarmFranceAtomXml(
            xml = xml,
            deptCode = "60",
            deptName = "Oise",
            cityName = "Méru",
            nowMillis = nowMs
        )

        assertEquals(1, alerts.size)
        assertEquals(VigilanceLevel.JAUNE, alerts.first().level)
        assertTrue(alerts.first().phenomenon.contains("Neige", ignoreCase = true))
    }

    @Test
    fun vigilanceCap_handlesEmptyMalformedAndBlankTargetSafely() {
        assertTrue(MeteoFranceVigilanceService.parseMeteoAlarmFranceAtomXml("", "60", "Oise", "Méru").isEmpty())
        assertTrue(MeteoFranceVigilanceService.parseMeteoAlarmFranceAtomXml("   ", "60", "Oise", "Méru").isEmpty())
        assertTrue(
            MeteoFranceVigilanceService.parseMeteoAlarmFranceAtomXml(
                "<feed><entry><title>Truncated XML",
                "60",
                "Oise",
                "Méru"
            ).isEmpty()
        )
        assertTrue(
            MeteoFranceVigilanceService.parseMeteoAlarmFranceAtomXml(
                "<feed><entry><areaDesc>Oise</areaDesc></entry></feed>",
                "",
                "",
                "Méru"
            ).isEmpty()
        )
    }

    @Test
    fun vigilanceCap_frenchSentencePolishAndPlaceElision() {
        assertEquals(
            "Rafales soutenues en soirée.",
            MeteoFranceVigilanceService.polishAlertSentence("  - <em>rafales   soutenues</em> en soirée .. ")
        )
        assertEquals("", MeteoFranceVigilanceService.polishAlertSentence("   ---  "))
        assertEquals("d'Oise", MeteoFranceVigilanceService.formatDePlace("Oise"))
        assertEquals("de Hauts-de-France", MeteoFranceVigilanceService.formatDePlace("Hauts-de-France"))
        assertEquals("du Nord", MeteoFranceVigilanceService.formatDePlace("Le Nord"))
        assertEquals("des Vosges", MeteoFranceVigilanceService.formatDePlace("Les Vosges"))
    }

    // -------------------------------------------------------------------------
    // 2. Open-Meteo / ECMWF / AirQuality & NOAA Kp / Solar Wind
    // -------------------------------------------------------------------------

    @Test
    fun openMeteoForecastContract_parsesPartialAndNullablePayloads() {
        val adapter = moshi.adapter(ForecastResponseDto::class.java)

        val partial = adapter.fromJson(
            """
            {
              "latitude": 49.2372,
              "longitude": 2.135,
              "timezone": "Europe/Paris",
              "current": { "temperature_2m": null, "weather_code": 61, "is_day": 1 },
              "hourly": {
                "time": ["2026-12-25T10:00", null, "2026-12-25T12:00"],
                "temperature_2m": [8.4, null, 9.1],
                "precipitation_probability": [60, null, 20]
              },
              "daily": {
                "time": ["2026-12-25"],
                "temperature_2m_max": [10.2],
                "temperature_2m_min": [null],
                "uv_index_max": [1.2]
              }
            }
            """.trimIndent()
        )
        assertNotNull(partial)
        assertNull(partial?.current?.temperature)
        assertEquals(61, partial?.current?.weatherCode)
        assertEquals(3, partial?.hourly?.time?.size)
        assertNull(partial?.hourly?.precipitationProbability?.get(1))
        assertNull(partial?.daily?.temperatureMin?.get(0))

        val emptyObj = adapter.fromJson("{}")
        assertNotNull(emptyObj)
        assertNull(emptyObj?.current)
        assertNull(emptyObj?.hourly)
        assertNull(emptyObj?.daily)
    }

    @Test
    fun airQualityContract_parsesPartialPollenAndNullFields() {
        val adapter = moshi.adapter(AirQualityResponseDto::class.java)
        val parsed = adapter.fromJson(
            """
            {
              "latitude": 49.2372,
              "longitude": 2.135,
              "current": {
                "european_aqi": 28,
                "pm2_5": 7.5,
                "pm10": null,
                "grass_pollen": 12.0,
                "birch_pollen": null
              }
            }
            """.trimIndent()
        )
        assertNotNull(parsed)
        assertEquals(28, parsed?.current?.europeanAqi)
        assertEquals(7.5, parsed?.current?.pm25 ?: -1.0, 0.001)
        assertNull(parsed?.current?.pm10)
        assertNull(parsed?.current?.birchPollen)
    }

    @Test
    fun noaaKpParser_handlesArrayObjectEstimatedAndInvalidInputs() {
        // Array-of-arrays format (SWPC 3h feed)
        val arrayJson = """
            [
              ["time_tag","Kp","a_running","station_count"],
              ["2026-12-25 00:00:00.000","2.33","9","8"],
              ["2026-12-25 03:00:00.000","5.67","67","8"],
              ["2026-12-25 06:00:00.000","12.5","99","8"]
            ]
        """.trimIndent()
        val parsedArray = NoaaSpaceWeatherService.parseNoaaKpJson(arrayJson)
        assertNotNull(parsedArray)
        // Out-of-bounds 12.5 must be ignored; latest valid is 5.67
        assertEquals(5.67, parsedArray!!.first, 0.001)
        assertEquals(5.67, parsedArray.second, 0.001)
        assertEquals("2026-12-25 03:00:00.000", parsedArray.third)

        // 1-minute estimated_kp format (clamped at 9.0)
        val estJson = """
            [
              {"time_tag":"2026-12-25T05:58:00","kp_index":4,"estimated_kp":4.33},
              {"time_tag":"2026-12-25T05:59:00","kp_index":9,"estimated_kp":9.4}
            ]
        """.trimIndent()
        val parsedEst = NoaaSpaceWeatherService.parseNoaaKpJson(estJson)
        assertNotNull(parsedEst)
        assertEquals(9.0, parsedEst!!.first, 0.001)
        assertEquals(9.0, parsedEst.second, 0.001)
        assertEquals("2026-12-25T05:59:00", parsedEst.third)

        // Empty / malformed / NaN payloads
        assertNull(NoaaSpaceWeatherService.parseNoaaKpJson(""))
        assertNull(NoaaSpaceWeatherService.parseNoaaKpJson("not json at all"))
        assertNull(NoaaSpaceWeatherService.parseNoaaKpJson("""{"kp":"NaN"}"""))
        assertNull(NoaaSpaceWeatherService.parseNoaaKpJson("""[["2026-12-25 00:00:00","99.9"]]"""))
    }

    @Test
    fun noaaSolarWindParser_validatesPhysicalBounds() {
        assertEquals(482, NoaaSpaceWeatherService.parseNoaaSolarWindJson("""{"WindSpeed":"482.3"}"""))
        assertEquals(615, NoaaSpaceWeatherService.parseNoaaSolarWindJson("""{"wind_speed": 615}"""))
        assertNull(NoaaSpaceWeatherService.parseNoaaSolarWindJson("""{"WindSpeed":"50"}""")) // below 150 km/s
        assertNull(NoaaSpaceWeatherService.parseNoaaSolarWindJson("""{"WindSpeed":"9000"}""")) // above 2500 km/s
        assertNull(NoaaSpaceWeatherService.parseNoaaSolarWindJson("""{"WindSpeed":"NaN"}"""))
        assertNull(NoaaSpaceWeatherService.parseNoaaSolarWindJson(""))
    }

    @Test
    fun weatherSourceRouting_ecmwfAndAromeModelNamesRemainConsistent() {
        assertEquals(
            "ECMWF IFS 25 km",
            WeatherRepository.resolveDailyModelName(WeatherSource.ECMWF, dayIndex = 0, isMetropolitanFrance = true)
        )
        assertEquals(
            "AROME HD 1.3 km",
            WeatherRepository.resolveDailyModelName(WeatherSource.AROME_HD, dayIndex = 0, isMetropolitanFrance = true)
        )
        assertEquals(
            "Multi-Sources Global",
            WeatherRepository.resolveDailyModelName(WeatherSource.AROME_HD, dayIndex = 0, isMetropolitanFrance = false)
        )
        assertTrue(WeatherRepository.isMetropolitanFrance(CityLocation.MERU))
    }

    // -------------------------------------------------------------------------
    // 3. EUMETSAT / NASA GIBS Coverage & URLs
    // -------------------------------------------------------------------------

    @Test
    fun satelliteCoverage_routesEuropeToEumetsatAndGlobalToNasaGibs() {
        // Méru (France) -> inside EUMETSAT Meteosat circular disk
        assertTrue(RainViewerService.isWithinEumetsatCoverage(49.2372, 2.1350))
        val meruUrl = RainViewerService.buildSatelliteCloudTileUrl(
            z = 6,
            x = 32,
            y = 22,
            latitude = 49.2372,
            longitude = 2.1350,
            isoUtcTime = "2026-12-25T00:00:00Z"
        )
        assertTrue(meruUrl.startsWith("https://view.eumetsat.int/geoserver/wms?"))
        assertTrue(meruUrl.contains("layers=msg_fes:ir108"))
        assertTrue(meruUrl.contains("TIME=2026-12-25T00:00:00Z"))
        assertTrue(RainViewerService.isOpaqueSatelliteUrl(meruUrl))
        assertTrue(RainViewerService.isSatelliteTileUrl(meruUrl))

        // Tokyo (Japan) -> outside EUMETSAT disk -> NASA GIBS MODIS Terra
        assertFalse(RainViewerService.isWithinEumetsatCoverage(35.6762, 139.6503))
        val tokyoUrl = RainViewerService.buildSatelliteCloudTileUrl(
            z = 12, // must be clamped to safeZ=9
            x = 120,
            y = 50,
            latitude = 35.6762,
            longitude = 139.6503
        )
        assertTrue(tokyoUrl.startsWith("https://gibs.earthdata.nasa.gov/wmts/epsg3857/"))
        assertTrue(tokyoUrl.contains("/9/6/15.jpg"))
        assertTrue(RainViewerService.isOpaqueSatelliteUrl(tokyoUrl))

        // EUMETSAT timeline is strictly chronological and snapped to 15-min UTC boundaries
        val timeline = RainViewerService.buildEumetsatTimeline(
            nowEpochSec = 1_766_620_800L,
            stepCount = 6,
            stepMinutes = 30
        )
        assertEquals(6, timeline.size)
        for (i in 1 until timeline.size) {
            assertTrue(timeline[i].timestampSec > timeline[i - 1].timestampSec)
            assertEquals(1800L, timeline[i].timestampSec - timeline[i - 1].timestampSec)
        }
        assertTrue(timeline.last().isoUtc.endsWith("Z"))
    }

    // -------------------------------------------------------------------------
    // 4. AppVersionInfo (structural & localization invariants)
    // -------------------------------------------------------------------------

    @Test
    fun appVersionInfo_currentReleaseIsSequentialAndLocalizedInEnglish() {
        assertEquals(BuildConfig.VERSION_NAME, AppVersionInfo.currentVersionName)
        assertEquals(BuildConfig.VERSION_CODE, AppVersionInfo.currentVersionCode)

        val releases = AppVersionInfo.releaseHistory
        val expectedBuild = AppVersionInfo.currentVersionCode
        assertEquals(expectedBuild, releases.size)
        assertEquals(AppVersionInfo.currentVersionName, releases.first().version)
        assertEquals(expectedBuild, releases.first().buildNumber)

        // Strictly descending build sequence currentVersionCode..1
        assertEquals((expectedBuild downTo 1).toList(), releases.map { it.buildNumber })
        assertEquals(releases.size, releases.map { it.version }.toSet().size)
        releases.forEach { release ->
            assertTrue("Release ${release.version} must have FR changes", release.changes.isNotEmpty())
        }

        // English translations must be present for the latest release
        val latest = releases.first()
        assertFalse(latest.releaseDateEn.isNullOrBlank())
        assertFalse(latest.titleEn.isNullOrBlank())
        assertFalse(latest.changesEn.isNullOrEmpty())
    }

    @Test
    fun rainViewerService_rejectsMalformedOrInjectedIsoUtcTimeParam() {
        val validUrl = fr.meteomeru.app.data.api.RainViewerService.buildSatelliteCloudTileUrl(
            z = 5,
            x = 16,
            y = 11,
            latitude = 49.2372,
            longitude = 2.1350,
            isoUtcTime = "2026-12-25T00:00:00Z"
        )
        assertTrue(validUrl.contains("&TIME=2026-12-25T00:00:00Z"))

        val injectedUrl = fr.meteomeru.app.data.api.RainViewerService.buildSatelliteCloudTileUrl(
            z = 5,
            x = 16,
            y = 11,
            latitude = 49.2372,
            longitude = 2.1350,
            isoUtcTime = "2026-12-25T00:00:00Z&layers=evil"
        )
        assertFalse(injectedUrl.contains("&TIME="))
        assertFalse(injectedUrl.contains("evil"))

        val malformedUrl = fr.meteomeru.app.data.api.RainViewerService.buildSatelliteCloudTileUrl(
            z = 5,
            x = 16,
            y = 11,
            latitude = 49.2372,
            longitude = 2.1350,
            isoUtcTime = "not-a-timestamp"
        )
        assertFalse(malformedUrl.contains("&TIME="))
    }
}
