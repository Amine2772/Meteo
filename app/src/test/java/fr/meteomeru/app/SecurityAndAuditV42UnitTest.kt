package fr.meteomeru.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import fr.meteomeru.app.data.api.CurrentWeatherDto
import fr.meteomeru.app.data.api.DailyWeatherDto
import fr.meteomeru.app.data.api.ForecastResponseDto
import fr.meteomeru.app.data.api.HourlyWeatherDto
import fr.meteomeru.app.data.api.LightPollutionAtlasService
import fr.meteomeru.app.data.api.NoaaSpaceWeatherService
import fr.meteomeru.app.data.api.RainViewerService
import fr.meteomeru.app.data.api.VigilanceCapParser
import fr.meteomeru.app.data.model.AirQuality
import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.data.model.CurrentConditions
import fr.meteomeru.app.data.model.DailyForecast
import fr.meteomeru.app.data.model.HourlyForecast
import fr.meteomeru.app.data.model.MeruWeatherReport
import fr.meteomeru.app.data.model.VigilanceLevel
import fr.meteomeru.app.data.model.WeatherSource
import fr.meteomeru.app.data.repository.WeatherReportAssembler
import fr.meteomeru.app.util.AppLanguage
import fr.meteomeru.app.util.WeatherPreferencesManager
import fr.meteomeru.app.util.WeatherShareHelper
import fr.meteomeru.app.util.WeatherUnits
import kotlinx.coroutines.runBlocking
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
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import java.util.zip.GZIPOutputStream

/**
 * Security adversarial tests (M16) and critical/major non-regression tests (C1, M1, M3, M4, M5)
 * added for the v4.2.0 audit remediation.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SecurityAndAuditV42UnitTest {

    private lateinit var previousLocale: Locale

    @Before
    fun setUp() {
        previousLocale = Locale.getDefault()
        Locale.setDefault(Locale.FRANCE)
        val context = ApplicationProvider.getApplicationContext<Context>()
        WeatherPreferencesManager.init(context)
        WeatherPreferencesManager.setAppLanguage(context, AppLanguage.FRENCH)
    }

    @After
    fun tearDown() {
        Locale.setDefault(previousLocale)
    }

    private fun sampleReport(
        source: WeatherSource = WeatherSource.AROME_HD,
        vigilance: VigilanceLevel = VigilanceLevel.VERT,
        department: String = "Oise (60)"
    ): MeruWeatherReport {
        val current = CurrentConditions(
            temperature = 14.5,
            apparentTemperature = 13.8,
            humidity = 72,
            windSpeed = 16.0,
            windGusts = 28.0,
            windDirection = 220,
            precipitation = 0.0,
            weatherCode = 2,
            surfacePressure = 1015.0,
            isDay = true,
            timeFormatted = "15:00",
            dewPoint = 9.5,
            visibilityMeters = 10000.0
        )
        val hourly = (0 until 8).map { idx ->
            HourlyForecast(
                timeFormatted = "2026-12-25T${String.format(Locale.US, "%02d", 15 + idx)}:00",
                hourLabel = "${String.format(Locale.US, "%02d", 15 + idx)}h",
                temperature = 14.0 - idx * 0.5,
                precipitationProbability = 10,
                precipitationAmount = 0.0,
                weatherCode = 2,
                windSpeed = 15.0,
                windGusts = 24.0,
                humidity = 70,
                isDay = idx < 3,
                surfacePressure = 1015.0
            )
        }
        val daily = listOf(
            DailyForecast(
                dateLabel = "25 déc.",
                dayOfWeek = "Aujourd'hui",
                tempMax = 15.0,
                tempMin = 8.0,
                precipitationProbability = 10,
                precipitationSum = 0.0,
                windSpeedMax = 20.0,
                windGustsMax = 30.0,
                weatherCode = 2,
                sunrise = "08h42",
                sunset = "16h58",
                uvIndexMax = 1.2,
                modelName = "AROME HD 1.3 km"
            )
        )
        return MeruWeatherReport(
            cityName = "Méru",
            postalCode = "60110",
            department = department,
            region = "Hauts-de-France",
            activeSource = source,
            lastUpdated = "15:00",
            current = current,
            hourly = hourly,
            daily = daily,
            airQuality = AirQuality.fromEaqi(22),
            alerts = emptyList(),
            generalVigilance = vigilance
        )
    }

    private fun gzipBytes(data: ByteArray): ByteArray {
        val bos = ByteArrayOutputStream()
        GZIPOutputStream(bos).use { it.write(data) }
        return bos.toByteArray()
    }

    private fun invokeDecodeTilePayload(raw: ByteArray): ByteArray? {
        val method = LightPollutionAtlasService::class.java.getDeclaredMethod("decodeTilePayload", ByteArray::class.java)
        method.isAccessible = true
        return method.invoke(LightPollutionAtlasService, raw) as? ByteArray
    }

    // -------------------------------------------------------------------------
    // M16 — Adversarial Security Tests
    // -------------------------------------------------------------------------

    @Test
    fun weatherShareHelper_sanitizesPathTraversalCityIdAndHandlesHostileStrings() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val shareDir = File(context.cacheDir, "shared_weather").apply { mkdirs() }
        shareDir.listFiles()?.forEach { it.delete() }

        // Seed a stale file older than 1 hour and verify shareWeatherCard purges it
        val staleFile = File(shareDir, "meteo_stale_old.png").apply {
            writeBytes(byteArrayOf(1, 2, 3))
            setLastModified(System.currentTimeMillis() - 2L * 3600_000L)
        }
        assertTrue("Precondition: stale file must exist before sharing", staleFile.exists())

        val hostileCity = CityLocation(
            id = "../../etc/passwd;rm -rf /",
            name = "Ville\nTest\"<script>alert(1)</script> 🌍",
            postalCode = "60110",
            department = "",
            region = "",
            latitude = 49.2372,
            longitude = 2.1350
        )
        val report = sampleReport(vigilance = VigilanceLevel.ORANGE, department = "Oise (60)")
        val caption = WeatherShareHelper.buildShareCaption(hostileCity, report, WeatherUnits())
        assertTrue("Caption must include fallback department", caption.contains("Oise (60)"))
        assertTrue("Caption must include active model", caption.contains("AROME HD"))

        val ok = runBlocking {
            WeatherShareHelper.shareWeatherCard(context, hostileCity, report, WeatherUnits())
        }
        val isWindows = File.separatorChar == '\\'
        if (!isWindows) {
            assertTrue("shareWeatherCard should safely succeed even with traversal city id", ok)
        }
        // Note: on Windows hosts, androidx.core.content.FileProvider.SimplePathStrategy throws
        // IllegalArgumentException because it checks canonicalPath ('\' separators) against a root
        // suffixed with '/'. On all OSes we still verify stale cleanup, filename sanitization,
        // canonical containment inside shared_weather, and non-empty PNG output.
        assertFalse("Stale cached PNG (> 1h) must be purged during shareWeatherCard", staleFile.exists())
        val files = shareDir.listFiles().orEmpty()
        assertTrue("Expected generated PNG inside cacheDir/shared_weather", files.isNotEmpty())
        files.forEach { file ->
            assertFalse("Sanitized filename must not contain '..'", file.name.contains(".."))
            assertTrue(
                "Output file must remain strictly inside shared_weather dir",
                file.canonicalPath.startsWith(shareDir.canonicalPath)
            )
            assertTrue("Generated share file must be a PNG", file.name.endsWith(".png"))
            assertTrue("Generated share PNG must be non-empty", file.length() > 0L)
        }
    }

    @Test
    fun lightPollutionAtlasService_rejectsZipBombTruncatedAndMalformedPayloads() {
        val exactTileSize = 600 * 600 + 1

        // 1. Zip-bomb: gzip payload decompressing to exactTileSize + 1 bytes must be rejected
        val oversized = ByteArray(exactTileSize + 1024) { 1 }
        assertNull(
            "Oversized gzip payload (zip-bomb) must be rejected",
            invokeDecodeTilePayload(gzipBytes(oversized))
        )

        // 2. Truncated gzip payload decompressing to fewer than exactTileSize bytes
        val tooSmall = ByteArray(exactTileSize - 10) { 0 }
        assertNull(
            "Truncated gzip payload must be rejected",
            invokeDecodeTilePayload(gzipBytes(tooSmall))
        )

        // 3. Malformed gzip bytes (valid magic header 0x1F 0x8B, corrupt body)
        val corruptGzip = byteArrayOf(0x1f.toByte(), 0x8b.toByte(), 0x08, 0x00, 0x7f, 0x7f, 0x7f, 0x7f)
        assertNull("Corrupt gzip payload must be rejected", invokeDecodeTilePayload(corruptGzip))

        // 4. Empty & wrong-size raw buffers
        assertNull("Empty payload must be rejected", invokeDecodeTilePayload(ByteArray(0)))
        assertNull("Wrong-size raw payload must be rejected", invokeDecodeTilePayload(ByteArray(128)))

        // 5. Valid exact-size gzip payload succeeds
        val valid = ByteArray(exactTileSize) { 0 }
        val decoded = invokeDecodeTilePayload(gzipBytes(valid))
        assertNotNull("Valid exact-size gzip tile must decode", decoded)
        assertEquals(exactTileSize, decoded!!.size)

        // 6. Bounds checks on decodeLightPollutionIndex
        assertNull(LightPollutionAtlasService.decodeLightPollutionIndex(ByteArray(10), 1, 1))
        assertNull(LightPollutionAtlasService.decodeLightPollutionIndex(valid, 0, 1))
        assertNull(LightPollutionAtlasService.decodeLightPollutionIndex(valid, 601, 1))
        assertNull(LightPollutionAtlasService.decodeLightPollutionIndex(valid, 1, 0))
        assertNull(LightPollutionAtlasService.decodeLightPollutionIndex(valid, 1, 601))
    }

    @Test
    fun rainViewerService_sanitizesHostAndRejectsPathTraversal() {
        val maliciousHosts = listOf(
            "http://tilecache.rainviewer.com",
            "https://evil.example.com",
            "https://rainviewer.com.evil.com",
            "https://user:pass@tilecache.rainviewer.com",
            "https://tilecache.rainviewer.com:8443",
            "https://tilecache.rainviewer.com?redirect=https://evil.com",
            "https://tilecache.rainviewer.com#fragment",
            "not-a-url"
        )
        for (badHost in maliciousHosts) {
            val json = """
                {
                  "host": "$badHost",
                  "radar": {
                    "past": [
                      { "time": 1766600000, "path": "/v2/radar/1766600000" }
                    ]
                  }
                }
            """.trimIndent()
            val parsed = RainViewerService.parseWeatherMapsJson(json)
            assertNotNull("Valid frame should still parse with fallback host for $badHost", parsed)
            assertEquals(
                "Host '$badHost' must be sanitized to default RainViewer host",
                "https://tilecache.rainviewer.com",
                parsed!!.host
            )
        }

        // Valid RainViewer subdomain is preserved
        val validJson = """
            {
              "host": "https://tilecache.rainviewer.com",
              "radar": {
                "past": [
                  { "time": 1766600000, "path": "/v2/radar/1766600000" },
                  { "time": 1766600600, "path": "//evil.com/path" },
                  { "time": 1766601200, "path": "/../etc/passwd" },
                  { "time": 1766601800, "path": "/v2/radar/123?evil=1" },
                  { "time": 1766602400, "path": "/v2/radar/has space" }
                ]
              }
            }
        """.trimIndent()
        val parsedValid = RainViewerService.parseWeatherMapsJson(validJson)
        assertNotNull(parsedValid)
        assertEquals(
            "Only the single safe radar frame path should survive filtering",
            1,
            parsedValid!!.frames.size
        )
        assertEquals("/v2/radar/1766600000", parsedValid.frames.first().path)
    }

    @Test
    fun rainViewerService_loadTileRejectsDisallowedHostsAndHttp() {
        val disallowedUrls = listOf(
            "http://tilecache.rainviewer.com/v2/radar/1/256/5/16/11/2/1_1.png",
            "https://evil.example.com/tile.png",
            "https://tilecache.rainviewer.com.evil.com/tile.png",
            "https://user:pass@tilecache.rainviewer.com/tile.png",
            "https://tilecache.rainviewer.com:8443/tile.png",
            "file:///etc/passwd"
        )
        for (url in disallowedUrls) {
            val result = runBlocking { RainViewerService.loadTile(url) }
            assertNull("loadTile must reject disallowed URL: $url", result)
        }
    }

    // -------------------------------------------------------------------------
    // Non-regression Tests — C1, M1, M3, M4, M5
    // -------------------------------------------------------------------------

    @Test
    fun nonRegression_C1_meteoAlarmCapEscalatesYellowToOrangeAndRed() {
        val capXml = """
            <feed xmlns="http://www.w3.org/2005/Atom" xmlns:cap="urn:oasis:names:tc:emergency:cap:1.2">
              <entry>
                <id>wind-yellow</id>
                <cap:msgType>Alert</cap:msgType>
                <cap:status>Actual</cap:status>
                <cap:areaDesc>Oise</cap:areaDesc>
                <cap:expires>2099-01-01T00:00:00Z</cap:expires>
                <cap:parameter><valueName>awareness_level</valueName><value>2; yellow</value></cap:parameter>
                <cap:parameter><valueName>awareness_type</valueName><value>1; Wind</value></cap:parameter>
              </entry>
              <entry>
                <id>wind-orange</id>
                <cap:msgType>Alert</cap:msgType>
                <cap:status>Actual</cap:status>
                <cap:areaDesc>Oise</cap:areaDesc>
                <cap:expires>2099-01-01T00:00:00Z</cap:expires>
                <cap:parameter><valueName>awareness_level</valueName><value>3; orange</value></cap:parameter>
                <cap:parameter><valueName>awareness_type</valueName><value>1; Wind</value></cap:parameter>
              </entry>
            </feed>
        """.trimIndent()
        val alerts = VigilanceCapParser.parseMeteoAlarmFranceAtomXml(
            xml = capXml,
            deptCode = "60",
            deptName = "Oise",
            cityName = "Méru",
            nowMillis = 1_766_000_000_000L
        )
        assertTrue("Expected at least one wind alert", alerts.isNotEmpty())
        val maxLevel = alerts.maxOf { it.level }
        assertEquals("C1: Official escalation JAUNE -> ORANGE must be preserved", VigilanceLevel.ORANGE, maxLevel)
        assertEquals(
            "C1: Deduplicated CAP feed must keep highest severity per phenomenon family",
            1,
            alerts.count { VigilanceCapParser.isSamePhenomenonFamily(it.phenomenon, "Vent violent") }
        )
    }

    @Test
    fun nonRegression_M1_separatesRainFloodFromRiverFlood() {
        assertFalse(
            "M1: Pluie-Inondation and Crues must NOT be conflated into the same phenomenon family",
            VigilanceCapParser.isSamePhenomenonFamily("Pluie-Inondation", "Crues")
        )
        assertTrue(
            "Same Pluie-Inondation family should still match",
            VigilanceCapParser.isSamePhenomenonFamily("Pluie-Inondation", "Rain-Flood")
        )
    }

    @Test
    fun nonRegression_M3_aromeWithoutProbDtoPreservesRainCode() {
        val forecastDto = ForecastResponseDto(
            latitude = 49.2372,
            longitude = 2.1350,
            timezone = "Europe/Paris",
            current = CurrentWeatherDto(
                time = "2026-12-25T12:00",
                temperature = 9.0,
                apparentTemperature = 7.5,
                relativeHumidity = 92,
                precipitation = 0.05,
                weatherCode = 61,
                windSpeed = 12.0,
                windGusts = 20.0,
                windDirection = 220,
                pressureMsl = 1008.0,
                isDay = 1
            ),
            hourly = HourlyWeatherDto(
                time = listOf("2026-12-25T12:00", "2026-12-25T13:00"),
                temperature = listOf(9.0, 9.2),
                relativeHumidity = listOf(92, 90),
                precipitationProbability = null,
                precipitation = listOf(0.05, 0.05),
                weatherCode = listOf(61, 53),
                windSpeed = listOf(12.0, 14.0),
                windGusts = listOf(20.0, 22.0),
                isDay = listOf(1, 1)
            ),
            daily = DailyWeatherDto(
                time = listOf("2026-12-25"),
                weatherCode = listOf(61),
                temperatureMax = listOf(10.0),
                temperatureMin = listOf(5.0),
                precipitationProbabilityMax = null,
                precipitationSum = listOf(0.1),
                windSpeedMax = listOf(18.0),
                windGustsMax = listOf(28.0)
            )
        )

        val report = WeatherReportAssembler.buildReportFromDtos(
            location = CityLocation.MERU,
            source = WeatherSource.AROME_HD,
            lat = 49.2372,
            lon = 2.1350,
            forecastDto = forecastDto,
            probDto = null,
            aqiDto = null,
            isFromCache = false,
            cacheTimestamp = null
        )
        assertEquals(
            "M3: Without probDto, AROME HD rain code 61 must NOT be downgraded to WMO 3 (dry overcast)",
            61,
            report.current.weatherCode
        )
        assertEquals(
            "M3: Without probDto, AROME HD daily rain code 61 must NOT be downgraded to WMO 3",
            61,
            report.daily.first().weatherCode
        )
    }

    @Test
    fun nonRegression_M4_noaaKpSentinelsAreRejected() {
        val estimatedSentinel = """[{"time_tag":"2026-12-25T12:00:00Z","estimated_kp":99.9,"kp_index":999}]"""
        assertNull(
            "M4: NOAA estimated_kp sentinel 99.9 must NOT clamp to 9.0",
            NoaaSpaceWeatherService.parseNoaaKpJson(estimatedSentinel)
        )

        val kpIndexSentinel = """[{"time_tag":"2026-12-25T12:00:00Z","kp_index":999}]"""
        assertNull(
            "M4: NOAA kp_index sentinel 999 must NOT clamp to 9.0",
            NoaaSpaceWeatherService.parseNoaaKpJson(kpIndexSentinel)
        )

        val validJson = """[{"time_tag":"2026-12-25T12:00:00Z","estimated_kp":3.33,"kp_index":3}]"""
        val parsed = NoaaSpaceWeatherService.parseNoaaKpJson(validJson)
        assertNotNull(parsed)
        assertEquals(3.33, parsed!!.first, 0.01)
    }

    @Test
    fun nonRegression_M5_dailyAlignmentWhenAromeHas4DaysAndProbHas7Days() {
        val parisTz = TimeZone.getTimeZone("Europe/Paris")
        val isoFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = parisTz }
        val cal = Calendar.getInstance(parisTz)
        val todayIso = isoFmt.format(cal.time)
        val todayDayNum = cal.get(Calendar.DAY_OF_MONTH).toString()

        fun offsetIso(daysOffset: Int): String {
            val c = Calendar.getInstance(parisTz)
            c.add(Calendar.DAY_OF_YEAR, daysOffset)
            return isoFmt.format(c.time)
        }

        val aromeDates = listOf(offsetIso(0), offsetIso(1), offsetIso(2), offsetIso(3))
        val probDates = listOf(
            offsetIso(-1), offsetIso(0), offsetIso(1), offsetIso(2),
            offsetIso(3), offsetIso(4), offsetIso(5)
        )
        val forecastDto = ForecastResponseDto(
            latitude = 49.2372,
            longitude = 2.1350,
            timezone = "Europe/Paris",
            current = CurrentWeatherDto(
                time = "${todayIso}T12:00",
                temperature = 8.0,
                apparentTemperature = 6.0,
                relativeHumidity = 70,
                precipitation = 0.0,
                weatherCode = 2,
                windSpeed = 10.0,
                windGusts = 18.0,
                windDirection = 180,
                pressureMsl = 1016.0,
                isDay = 1
            ),
            hourly = HourlyWeatherDto(
                time = listOf("${todayIso}T12:00"),
                temperature = listOf(8.0),
                relativeHumidity = listOf(70),
                precipitation = listOf(0.0),
                weatherCode = listOf(2),
                windSpeed = listOf(10.0),
                windGusts = listOf(18.0),
                isDay = listOf(1)
            ),
            daily = DailyWeatherDto(
                time = aromeDates,
                weatherCode = listOf(2, 3, 1, 0),
                temperatureMax = listOf(9.0, 10.0, 11.0, 12.0),
                temperatureMin = listOf(3.0, 4.0, 5.0, 6.0),
                precipitationSum = listOf(0.0, 0.0, 0.0, 0.0),
                windSpeedMax = listOf(15.0, 15.0, 15.0, 15.0),
                windGustsMax = listOf(25.0, 25.0, 25.0, 25.0)
            )
        )
        val probDto = ForecastResponseDto(
            latitude = 49.2372,
            longitude = 2.1350,
            timezone = "Europe/Paris",
            daily = DailyWeatherDto(
                time = probDates,
                weatherCode = listOf(61, 2, 3, 1, 0, 2, 3),
                temperatureMax = listOf(99.0, 9.0, 10.0, 11.0, 12.0, 13.0, 14.0),
                temperatureMin = listOf(99.0, 3.0, 4.0, 5.0, 6.0, 7.0, 8.0),
                precipitationProbabilityMax = listOf(95, 10, 20, 30, 40, 50, 60),
                precipitationSum = listOf(25.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0),
                windSpeedMax = listOf(15.0, 15.0, 15.0, 15.0, 15.0, 15.0, 15.0),
                windGustsMax = listOf(25.0, 25.0, 25.0, 25.0, 25.0, 25.0, 25.0)
            )
        )

        val report = WeatherReportAssembler.buildReportFromDtos(
            location = CityLocation.MERU,
            source = WeatherSource.AROME_HD,
            lat = 49.2372,
            lon = 2.1350,
            forecastDto = forecastDto,
            probDto = probDto,
            aqiDto = null,
            isFromCache = false,
            cacheTimestamp = null
        )
        assertTrue("Expected aligned daily entries", report.daily.isNotEmpty())
        // today must match probDto index 1 (10% / 9.0°C), NOT index 0 (95% / 99.0°C from yesterday)!
        val todayEntry = report.daily.firstOrNull { it.dateLabel.contains(todayDayNum) }
        assertNotNull("Expected today ($todayIso) entry in daily forecast", todayEntry)
        assertEquals("M5: today PoP must align by date (10%, not yesterday's 95%)", 10, todayEntry!!.precipitationProbability)
        assertEquals("M5: today Tmax must align by date (9.0°C, not yesterday's 99.0°C)", 9.0, todayEntry.tempMax, 0.01)
    }
}
