package fr.meteomeru.app

import android.content.Context
import android.content.Intent
import android.os.BadParcelableException
import androidx.test.core.app.ApplicationProvider
import fr.meteomeru.app.data.api.CitySearchEngine
import fr.meteomeru.app.data.api.CurrentWeatherDto
import fr.meteomeru.app.data.api.DailyWeatherDto
import fr.meteomeru.app.data.api.ForecastResponseDto
import fr.meteomeru.app.data.api.HourlyWeatherDto
import fr.meteomeru.app.data.api.NetworkClient
import fr.meteomeru.app.data.api.NoaaSpaceWeatherService
import fr.meteomeru.app.data.api.OpenMeteoApi
import fr.meteomeru.app.data.api.RainViewerService
import fr.meteomeru.app.data.api.ResponseTooLargeException
import fr.meteomeru.app.data.api.UntrustedRedirectException
import fr.meteomeru.app.data.api.VigilanceCapParser
import fr.meteomeru.app.data.model.AirQuality
import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.data.model.CurrentConditions
import fr.meteomeru.app.data.model.HourlyForecast
import fr.meteomeru.app.data.model.MeruWeatherReport
import fr.meteomeru.app.data.model.VigilanceLevel
import fr.meteomeru.app.data.model.WeatherAlert
import fr.meteomeru.app.data.model.WeatherSource
import fr.meteomeru.app.data.repository.WeatherReportAssembler
import fr.meteomeru.app.data.repository.WeatherRepository
import fr.meteomeru.app.ui.screens.WeatherViewModel
import fr.meteomeru.app.util.AppLanguage
import fr.meteomeru.app.util.AppNavigationBus
import fr.meteomeru.app.util.AppStrings
import fr.meteomeru.app.util.AppUpdateChecker
import fr.meteomeru.app.util.CityFavoritesManager
import fr.meteomeru.app.util.PressureUnit
import fr.meteomeru.app.util.TemperatureUnit
import fr.meteomeru.app.util.WeatherPreferencesManager
import fr.meteomeru.app.util.WeatherShareHelper
import fr.meteomeru.app.util.WeatherUnits
import fr.meteomeru.app.util.WindSpeedUnit
import fr.meteomeru.app.widget.MeteoQuickSettingsTileService
import fr.meteomeru.app.widget.WeatherWidgetSnapshot
import fr.meteomeru.app.worker.AlertTriggerType
import fr.meteomeru.app.worker.WeatherAlertWorker
import fr.meteomeru.app.worker.WeatherNotificationPrefs
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class UltraAuditV502DataSecUnitTest {

    private lateinit var previousLocale: Locale
    private lateinit var previousLanguage: AppLanguage

    @Before
    fun setUp() {
        previousLocale = Locale.getDefault()
        previousLanguage = AppStrings.currentLanguage
        Locale.setDefault(Locale.FRANCE)
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        WeatherPreferencesManager.init(ctx)
        WeatherPreferencesManager.setAppLanguage(ctx, AppLanguage.FRENCH)
        WeatherPreferencesManager.setTemperatureUnit(ctx, TemperatureUnit.CELSIUS)
        WeatherPreferencesManager.setWindSpeedUnit(ctx, WindSpeedUnit.KMH)
        WeatherPreferencesManager.setPressureUnit(ctx, PressureUnit.HPA)
        AppStrings.currentLanguage = AppLanguage.FRENCH
        WeatherRepository.invalidateInMemoryCaches()
    }

    @After
    fun tearDown() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        WeatherPreferencesManager.setTemperatureUnit(ctx, TemperatureUnit.CELSIUS)
        WeatherPreferencesManager.setWindSpeedUnit(ctx, WindSpeedUnit.KMH)
        WeatherPreferencesManager.setPressureUnit(ctx, PressureUnit.HPA)
        WeatherPreferencesManager.setAppLanguage(ctx, previousLanguage)
        AppStrings.currentLanguage = previousLanguage
        Locale.setDefault(previousLocale)
        WeatherRepository.invalidateInMemoryCaches()
    }

    // -------------------------------------------------------------------------
    // 1. Gzip / Response Bomb Cap & Room 1.5 MiB Guard (#148 P1-1)
    // -------------------------------------------------------------------------

    @Test
    fun networkClient_boundedResponseBodyCapsDecompressedBytesAndIsNonRetryable() {
        val maxBytes = 1024L
        val oversizedPayload = "A".repeat(2048).toResponseBody("application/json".toMediaType())
        val streamingUnknownLength = object : okhttp3.ResponseBody() {
            override fun contentType() = oversizedPayload.contentType()
            override fun contentLength() = -1L // Simulates transparent GzipSource after BridgeInterceptor
            override fun source() = oversizedPayload.source()
        }

        val bounded = NetworkClient.createBoundedResponseBody(streamingUnknownLength, maxBytes = maxBytes)
        try {
            bounded.string()
            fail("Expected ResponseTooLargeException when streaming body exceeds $maxBytes bytes")
        } catch (_: ResponseTooLargeException) {
            // Expected
        }

        // Verify declared Content-Length > maxBytes is rejected eagerly
        val declaredOversized = "B".repeat(2048).toResponseBody("application/json".toMediaType())
        try {
            NetworkClient.createBoundedResponseBody(declaredOversized, maxBytes = maxBytes)
            fail("Expected ResponseTooLargeException on declared oversized Content-Length")
        } catch (_: ResponseTooLargeException) {
            // Expected
        }

        // Verify transientRetryInterceptor does NOT retry ResponseTooLargeException or UntrustedRedirectException
        val attempts = AtomicInteger(0)
        val client = OkHttpClient.Builder()
            .addInterceptor(NetworkClient.transientRetryInterceptor)
            .addInterceptor(Interceptor {
                attempts.incrementAndGet()
                throw ResponseTooLargeException("bomb")
            })
            .build()
        try {
            client.newCall(Request.Builder().url("https://api.open-meteo.com/v1/forecast").build()).execute()
            fail("Expected ResponseTooLargeException")
        } catch (_: ResponseTooLargeException) {
            assertEquals("ResponseTooLargeException must never be retried", 1, attempts.get())
        }

        // Verify Room JSON size guard (<= 1.5 MiB)
        assertTrue(WeatherRepository.isRoomPayloadWithinLimit("{\"ok\":true}", null, null, null))
        val hugeJson = "x".repeat(WeatherRepository.MAX_ROOM_CACHE_ENTRY_BYTES + 1)
        assertFalse(WeatherRepository.isRoomPayloadWithinLimit(hugeJson, null, null, null))
    }

    // -------------------------------------------------------------------------
    // 2. Redirect Hardening (#148 P2-5)
    // -------------------------------------------------------------------------

    @Test
    fun networkClient_redirectHardeningEnforcesSameProviderFamilyNoCredentialsAndNoRetry() {
        val openMeteo = "https://api.open-meteo.com/v1/forecast".toHttpUrl()
        val rainViewer = "https://api.rainviewer.com/public/weather-maps.json".toHttpUrl()

        // Same provider family allowed
        assertTrue(NetworkClient.isAllowedHttpsRedirectTarget(openMeteo, "https://archive-api.open-meteo.com/v1/archive"))
        assertTrue(NetworkClient.isAllowedHttpsRedirectTarget(rainViewer, "https://tilecache.rainviewer.com/v2/radar"))

        // Cross-provider redirects blocked (prevents leaking GPS coords to another domain in allowlist)
        assertFalse(NetworkClient.isAllowedHttpsRedirectTarget(openMeteo, "https://api.github.com/repos"))
        assertFalse(NetworkClient.isAllowedHttpsRedirectTarget(openMeteo, "https://geo.api.gouv.fr/communes"))

        // Credentials in redirect URL rejected
        assertFalse(NetworkClient.isAllowedHttpsRedirectTarget(openMeteo, "https://user:pass@api.open-meteo.com/v1/forecast"))
        assertFalse(NetworkClient.isAllowedHttpsRedirectTarget(openMeteo, "https://user@api.open-meteo.com/v1/forecast"))

        // Dead CartoDB host removed from allowlist
        assertFalse("basemaps.cartocdn.com" in NetworkClient.ALLOWED_REDIRECT_HOSTS)
        assertFalse(NetworkClient.okHttpClient.followSslRedirects)

        // UntrustedRedirectException is non-retryable
        val attempts = AtomicInteger(0)
        val client = OkHttpClient.Builder()
            .addInterceptor(NetworkClient.transientRetryInterceptor)
            .addInterceptor(Interceptor {
                attempts.incrementAndGet()
                throw UntrustedRedirectException("blocked redirect")
            })
            .build()
        try {
            client.newCall(Request.Builder().url("https://api.open-meteo.com/v1/forecast").build()).execute()
            fail("Expected UntrustedRedirectException")
        } catch (_: UntrustedRedirectException) {
            assertEquals("UntrustedRedirectException must never be retried", 1, attempts.get())
        }

        // Verify httpsRedirectAllowlistInterceptor throws UntrustedRedirectException on cross-provider 302
        val redirectAttempts = AtomicInteger(0)
        val redirectClient = OkHttpClient.Builder()
            .addInterceptor(NetworkClient.transientRetryInterceptor)
            .addInterceptor(NetworkClient.httpsRedirectAllowlistInterceptor)
            .addInterceptor(Interceptor { chain ->
                redirectAttempts.incrementAndGet()
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_2)
                    .code(302)
                    .message("Found")
                    .header("Location", "https://api.github.com/steal")
                    .body("".toResponseBody("text/plain".toMediaType()))
                    .build()
            })
            .build()
        try {
            redirectClient.newCall(Request.Builder().url("https://api.open-meteo.com/v1/forecast").build()).execute()
            fail("Expected UntrustedRedirectException from httpsRedirectAllowlistInterceptor")
        } catch (_: UntrustedRedirectException) {
            assertEquals("Blocked redirect must not be retried by transientRetryInterceptor", 1, redirectAttempts.get())
        }
    }

    // -------------------------------------------------------------------------
    // 3. BadParcelableException & Deep-Link Validation (#148 P1-2)
    // -------------------------------------------------------------------------

    @Test
    fun appNavigationBus_survivesBadParcelableAndEnforcesAllowlists() {
        // Consume any prior request
        AppNavigationBus.pendingRequest.value?.let { AppNavigationBus.consume(it.seq) }

        val hostileParcelableIntent = object : Intent() {
            override fun getStringExtra(name: String?): String? {
                throw BadParcelableException("ClassNotFoundException when unmarshalling")
            }
        }
        // Must not throw
        AppNavigationBus.dispatchFromIntent(hostileParcelableIntent)
        assertNull(AppNavigationBus.pendingRequest.value)

        // Invalid sectionKey and oversized/unsafe cityId are rejected
        val invalidExtrasIntent = Intent().apply {
            putExtra(AppNavigationBus.EXTRA_OPEN_SECTION, "arbitrary_evil_section")
            putExtra(AppNavigationBus.EXTRA_OPEN_CITY_ID, "a".repeat(65))
        }
        AppNavigationBus.dispatchFromIntent(invalidExtrasIntent)
        assertNull("Disallowed section & >64-char cityId must be dropped", AppNavigationBus.pendingRequest.value)

        val traversalCityIntent = Intent().apply {
            putExtra(AppNavigationBus.EXTRA_OPEN_CITY_ID, "../etc/passwd")
        }
        AppNavigationBus.dispatchFromIntent(traversalCityIntent)
        assertNull("Unsafe cityId characters must be dropped", AppNavigationBus.pendingRequest.value)

        // Valid allowlisted section & cityId are accepted
        val validIntent = Intent().apply {
            putExtra(AppNavigationBus.EXTRA_OPEN_CITY_ID, "city_meru")
            putExtra(AppNavigationBus.EXTRA_OPEN_SECTION, AppNavigationBus.SECTION_RADAR)
        }
        AppNavigationBus.dispatchFromIntent(validIntent)
        val req = AppNavigationBus.pendingRequest.value
        assertNotNull(req)
        assertEquals("city_meru", req!!.cityId)
        assertEquals(AppNavigationBus.SECTION_RADAR, req.sectionKey)
        AppNavigationBus.consume(req.seq)
    }

    // -------------------------------------------------------------------------
    // 4. VigilanceCapParser O(N) Dedup, Caps & OpenDataSoft Bounds (#148 P1-3)
    // -------------------------------------------------------------------------

    @Test
    fun vigilanceCapParser_enforcesFieldCapsAlertLimitAndOpenDataSoftFilters() {
        // 1. Huge summary and 60 distinct custom events must be capped to <= 20 alerts and bounded description
        val hugeSummary = "Alerte détaillée météo sur le secteur de Méru. " + "X".repeat(10_000)
        val entriesXml = buildString {
            append("""<feed xmlns="http://www.w3.org/2005/Atom" xmlns:cap="urn:oasis:names:tc:emergency:cap:1.2">""")
            for (i in 1..60) {
                append(
                    """
                    <entry>
                      <id>evt-$i</id>
                      <cap:msgType>Alert</cap:msgType>
                      <cap:status>Actual</cap:status>
                      <cap:areaDesc>Oise</cap:areaDesc>
                      <cap:event>CustomHazard$i</cap:event>
                      <summary>$hugeSummary</summary>
                      <cap:expires>2099-01-01T00:00:00Z</cap:expires>
                      <cap:parameter><valueName>awareness_level</valueName><value>3; orange</value></cap:parameter>
                    </entry>
                    """.trimIndent()
                )
            }
            append("</feed>")
        }
        val parsedXml = VigilanceCapParser.parseMeteoAlarmFranceAtomXml(
            xml = entriesXml,
            deptCode = "60",
            deptName = "Oise",
            cityName = "Méru",
            nowMillis = 1_766_000_000_000L
        )
        assertEquals("Parsed CAP alerts must be strictly capped at MAX_PARSED_ALERTS", VigilanceCapParser.MAX_PARSED_ALERTS, parsedXml.size)
        parsedXml.forEach { alert ->
            assertTrue(
                "Summary buffer must be bounded <= ${VigilanceCapParser.MAX_CAP_SUMMARY_CHARS + 2} chars (got ${alert.description.length})",
                alert.description.length <= VigilanceCapParser.MAX_CAP_SUMMARY_CHARS + 2
            )
        }

        // 2. OpenDataSoft JSON filters phenomenon_id strictly to 1..9 and caps iteration at 200 records
        val recordsJson = buildString {
            append("""{"results":[""")
            append("""{"domain_id":"60","color_id":3,"phenomenon_id":99,"echeance":"J"},""")
            append("""{"domain_id":"60","color_id":3,"phenomenon_id":0,"echeance":"J"},""")
            append("""{"domain_id":"60","color_id":3,"phenomenon_id":-1,"echeance":"J"},""")
            append("""{"domain_id":"60","color_id":3,"phenomenon_id":1,"echeance":"J"}""")
            for (i in 1..220) {
                append(""","domain_id":"60" """.let { """,{"domain_id":"60","color_id":3,"phenomenon_id":${if (i > 205) 3 else 999},"echeance":"J"}""" })
            }
            append("]}")
        }
        val parsedOpenData = VigilanceCapParser.parseMeteoFranceOpenDataJson(
            jsonStr = recordsJson,
            deptCode = "60",
            deptName = "Oise",
            cityName = "Méru",
            liveStormName = null,
            nowMillis = 1_766_000_000_000L
        )
        assertEquals("Only valid phenomenon_id in 1..9 within first 200 records must be parsed", 1, parsedOpenData.size)
        assertEquals("mf_opendata_60_1", parsedOpenData.first().id)
    }

    // -------------------------------------------------------------------------
    // 5. Numeric Bounds & API Sanitizers (#148 P2-6)
    // -------------------------------------------------------------------------

    @Test
    fun numericBounds_magnusDewPointRainViewerTimeNoaaUtcAndCityQuery() {
        // Magnus dew point singularity at tempC = -237.7 or NaN must never produce NaN/Infinity
        val singularity = WeatherReportAssembler.computeMagnusDewPoint(-237.7, 80)
        assertTrue("Magnus at -237.7°C must be finite", singularity.isFinite())
        val nanDew = WeatherReportAssembler.computeMagnusDewPoint(Double.NaN, 80)
        assertTrue("Magnus at NaN must be finite", nanDew.isFinite())

        // RainViewer rejects Long.MAX_VALUE / out-of-range timestamps
        val hostileRadarJson = """
            {
              "host": "https://tilecache.rainviewer.com",
              "radar": {
                "past": [
                  { "time": 1766600000, "path": "/v2/radar/1766600000" },
                  { "time": 9223372036854775807, "path": "/v2/radar/overflow" },
                  { "time": 1000, "path": "/v2/radar/ancient" }
                ]
              }
            }
        """.trimIndent()
        val timeline = RainViewerService.parseWeatherMapsJson(hostileRadarJson)
        assertNotNull(timeline)
        assertEquals(1, timeline!!.frames.size)
        assertEquals(1766600000L, timeline.frames.first().timestampSec)

        // NOAA observedTimeUtc bounded to <= 32 chars
        val longTs = "2026-12-25T12:00:00Z" + "A".repeat(200)
        val noaaJson = """[{"time_tag":"$longTs","estimated_kp":4.2}]"""
        val kpParsed = NoaaSpaceWeatherService.parseNoaaKpJson(noaaJson)
        assertNotNull(kpParsed)
        assertTrue("NOAA observedTimeUtc must be bounded <= 32 chars", (kpParsed!!.third?.length ?: 0) <= 32)

        // CitySearchEngine caps rawQuery to 100 chars
        val hugeQuery = "Saint-" + "a".repeat(300)
        assertTrue(CitySearchEngine.prepareApiQuery(hugeQuery).length <= 100)
    }

    // -------------------------------------------------------------------------
    // 6. AppUpdateChecker Strict SemVer & sanitizeReleaseUrl (#148 P2-7)
    // -------------------------------------------------------------------------

    @Test
    fun appUpdateChecker_strictSemVerTagValidationAndReleaseUrlRestriction() {
        // Strict patch & single leading v/V
        assertNull("v5.1.abc must be rejected", AppUpdateChecker.parseSemVer("v5.1.abc"))
        assertNull("vV5.1.0 must be rejected", AppUpdateChecker.parseSemVer("vV5.1.0"))
        assertEquals(Triple(5, 1, 0), AppUpdateChecker.parseSemVer("v5.1.0"))
        assertEquals(Triple(5, 1, 0), AppUpdateChecker.parseSemVer("V5.1.0"))

        // Strict tag_name validation prevents UI injection / RTL / giant build metadata
        assertTrue(AppUpdateChecker.isValidReleaseTag("v5.0.2"))
        assertTrue(AppUpdateChecker.isValidReleaseTag("5.0.2"))
        assertFalse(AppUpdateChecker.isValidReleaseTag("v9.0.0+evil_rtl_\u202Epayload"))
        assertFalse(AppUpdateChecker.isValidReleaseTag("v9.0.0-" + "a".repeat(40)))
        assertFalse(AppUpdateChecker.isValidReleaseTag("v5.1.abc"))

        // sanitizeReleaseUrl strictly allows /releases/latest or /releases/tag/<SAFE_TAG>
        assertEquals(
            "https://github.com/Amine2772/Meteo/releases/latest",
            AppUpdateChecker.sanitizeReleaseUrl("https://github.com/Amine2772/Meteo/releases/latest")
        )
        assertEquals(
            "https://github.com/Amine2772/Meteo/releases/tag/v5.0.2",
            AppUpdateChecker.sanitizeReleaseUrl("https://github.com/Amine2772/Meteo/releases/tag/v5.0.2")
        )
        assertEquals(
            AppUpdateChecker.DEFAULT_RELEASES_PAGE_URL,
            AppUpdateChecker.sanitizeReleaseUrl("https://github.com/Amine2772/Meteo/releases/edit/new")
        )
        assertEquals(
            AppUpdateChecker.DEFAULT_RELEASES_PAGE_URL,
            AppUpdateChecker.sanitizeReleaseUrl("https://github.com/Amine2772/Meteo/releases/download/v5.0.2/app.apk")
        )
    }

    // -------------------------------------------------------------------------
    // 7. WeatherShareHelper excludeFile Protection (#148 P2-8)
    // -------------------------------------------------------------------------

    @Test
    fun weatherShareHelper_purgeStaleSharedFilesNeverDeletesExcludedFileOnTimestampTie() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val shareDir = File(ctx.cacheDir, "shared_weather").apply { mkdirs() }
        shareDir.listFiles()?.forEach { it.delete() }

        val sharedTs = System.currentTimeMillis()
        val files = (1..8).map { idx ->
            File(shareDir, "meteo_test_$idx.png").apply {
                writeBytes(byteArrayOf(idx.toByte()))
                setLastModified(sharedTs)
            }
        }
        val activeFile = files.last()
        WeatherShareHelper.purgeStaleSharedFiles(ctx, maxFiles = 5, excludeFile = activeFile)

        assertTrue("Active file being shared must never be deleted on 1s FS timestamp tie", activeFile.exists())
        assertTrue("Remaining shared files should be capped to <= 5", (shareDir.listFiles()?.size ?: 0) <= 5)
    }

    // -------------------------------------------------------------------------
    // 8. WeatherRepository cacheKeyGeneration Race Guard (#152 P1-5)
    // -------------------------------------------------------------------------

    @Test
    fun weatherRepository_supersededSlowFetchCannotCommitOverNewerInFlightForceRefresh() = runBlocking {
        val req1Started = CompletableDeferred<Unit>()
        val req1Release = CompletableDeferred<Unit>()
        val req2Started = CompletableDeferred<Unit>()
        val req2Release = CompletableDeferred<Unit>()
        val callCount = AtomicInteger(0)

        fun dtoWithTemp(temp: Double) = ForecastResponseDto(
            latitude = 49.2372,
            longitude = 2.1350,
            timezone = "Europe/Paris",
            current = CurrentWeatherDto(
                time = "2026-12-25T12:00",
                temperature = temp,
                apparentTemperature = temp,
                relativeHumidity = 65,
                precipitation = 0.0,
                weatherCode = 1,
                windSpeed = 10.0,
                windGusts = 15.0,
                windDirection = 180,
                pressureMsl = 1015.0,
                isDay = 1
            ),
            hourly = HourlyWeatherDto(
                time = listOf("2026-12-25T12:00"),
                temperature = listOf(temp),
                relativeHumidity = listOf(65),
                precipitation = listOf(0.0),
                weatherCode = listOf(1),
                windSpeed = listOf(10.0),
                windGusts = listOf(15.0),
                isDay = listOf(1)
            ),
            daily = DailyWeatherDto(
                time = listOf("2026-12-25"),
                weatherCode = listOf(1),
                temperatureMax = listOf(temp + 2.0),
                temperatureMin = listOf(temp - 2.0),
                precipitationSum = listOf(0.0),
                windSpeedMax = listOf(12.0),
                windGustsMax = listOf(20.0)
            )
        )

        val fakeApi = object : OpenMeteoApi {
            override suspend fun getMeteoFranceForecast(
                latitude: Double, longitude: Double, current: String, hourly: String, daily: String,
                timezone: String, forecastHours: Int?, pastHours: Int?, elevation: Double?, cacheControl: String?
            ): ForecastResponseDto = getForecast(
                latitude, longitude, current, null, null, hourly, daily, timezone, null, forecastHours, pastHours, elevation, cacheControl
            )

            override suspend fun getForecast(
                latitude: Double, longitude: Double, current: String, minutely15: String?, forecastMinutely15: Int?,
                hourly: String, daily: String, timezone: String, models: String?, forecastHours: Int?,
                pastHours: Int?, elevation: Double?, cacheControl: String?
            ): ForecastResponseDto {
                val n = callCount.incrementAndGet()
                return if (n == 1) {
                    req1Started.complete(Unit)
                    req1Release.await()
                    dtoWithTemp(5.0) // Stale response from gen 1
                } else {
                    req2Started.complete(Unit)
                    req2Release.await()
                    dtoWithTemp(22.0) // Fresh response from gen 2
                }
            }

            override suspend fun getPlateauProbe(
                latitude: Double, longitude: Double, elevation: Double?, models: String?,
                current: String, timezone: String, cacheControl: String?
            ): ForecastResponseDto = dtoWithTemp(10.0)
        }

        val repo = WeatherRepository(weatherApiOverride = fakeApi)
        val city = CityLocation.MERU

        // Start request A (gen=1)
        val jobA = async {
            repo.getWeatherForLocation(city, WeatherSource.BEST_MATCH, forceRefresh = false, includeAuxiliaryTelemetry = false)
        }
        req1Started.await()

        // Start newer forceRefresh B (gen=2) while A is still in flight
        val jobB = async {
            repo.getWeatherForLocation(city, WeatherSource.BEST_MATCH, forceRefresh = true, includeAuxiliaryTelemetry = false)
        }
        req2Started.await()

        // Release stale request A BEFORE B finishes!
        req1Release.complete(Unit)
        jobA.await()

        // A must NOT have polluted the in-memory fallback cache because gen 1 < cacheKeyGeneration (2)
        val cachedAfterStaleA = repo.getCachedReportForLocation(city, WeatherSource.BEST_MATCH)
        assertNull("Superseded request A (gen=1) must not commit to cache while gen=2 is active", cachedAfterStaleA)

        // Now complete B (gen=2) and verify B commits cleanly
        req2Release.complete(Unit)
        val resultB = jobB.await()
        assertEquals(22.0, resultB.current.temperature, 0.01)
        val cachedAfterB = repo.getCachedReportForLocation(city, WeatherSource.BEST_MATCH)
        assertNotNull(cachedAfterB)
        assertEquals(22.0, cachedAfterB!!.current.temperature, 0.01)
    }

    // -------------------------------------------------------------------------
    // 9. WeatherViewModel GPS Guard (#152 P1-4)
    // -------------------------------------------------------------------------

    @Test
    fun weatherViewModel_skipsUnresolvedGpsFetchUntilPermissionAndFixExist() {
        val vm = WeatherViewModel()
        assertTrue("GPS fetch must be skipped when permission is not granted", vm.shouldSkipUnresolvedGpsFetch(CityLocation.GPS_LOCATION))
        assertFalse("Fixed city fetch must never be skipped by GPS guard", vm.shouldSkipUnresolvedGpsFetch(CityLocation.MERU))

        vm.setGpsPermissionGranted(true)
        assertTrue("GPS fetch must still be skipped when permission granted but no GPS fix yet", vm.shouldSkipUnresolvedGpsFetch(CityLocation.GPS_LOCATION))

        val resolvedGps = CityLocation.GPS_LOCATION.copy(name = "Beauvais", latitude = 49.43, longitude = 2.08)
        vm.updateGpsLocation(resolvedGps)
        assertFalse("GPS fetch is allowed once permission and real fix are available", vm.shouldSkipUnresolvedGpsFetch(resolvedGps))
    }

    // -------------------------------------------------------------------------
    // 10. CityFavoritesManager NaN/Infinity Safety (#152 P1-6)
    // -------------------------------------------------------------------------

    @Test
    fun cityFavoritesManager_handlesNaNAndInfinityCoordsWithoutCrashing() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val brokenCity = CityLocation(
            id = "city_nan_test",
            name = "BrokenCoordCity",
            postalCode = "60000",
            department = "Oise (60)",
            region = "Hauts-de-France",
            latitude = Double.NaN,
            longitude = Double.POSITIVE_INFINITY
        )
        // Must not throw JSONException
        CityFavoritesManager.saveFavoriteCities(ctx, listOf(CityLocation.GPS_LOCATION, CityLocation.MERU, brokenCity))
        val restored = CityFavoritesManager.getFavoriteCities(ctx)
        assertTrue(restored.any { it.id == "city_nan_test" })

        // Clean back to default presets
        CityFavoritesManager.saveFavoriteCities(ctx, CityLocation.DEFAULT_PRESETS)
    }

    // -------------------------------------------------------------------------
    // 11. WeatherNotificationPrefs Backward Clock Jump (#152 P2-8)
    // -------------------------------------------------------------------------

    @Test
    fun weatherNotificationPrefs_allowsNotificationAfterBackwardClockJump() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val key = "rain_1h_clock_jump_test"
        val cityId = "city_clock_jump_test"
        val tFuture = 2_000_000_000_000L
        val tPast = 1_900_000_000_000L
        val cooldown = 6L * 3600_000L

        WeatherNotificationPrefs.markNotified(ctx, key, nowMs = tFuture)
        assertFalse("Inside normal cooldown window must block", WeatherNotificationPrefs.canNotify(ctx, key, cooldown, nowMs = tFuture + 1000L))
        assertTrue("Backward clock jump (nowMs < lastMs) must not freeze cooldown", WeatherNotificationPrefs.canNotify(ctx, key, cooldown, nowMs = tPast))

        WeatherNotificationPrefs.markVigilanceNotified(ctx, cityId, levelOrdinal = VigilanceLevel.ORANGE.ordinal, nowMs = tFuture)
        assertFalse(
            "Inside normal vigilance cooldown window must block same level",
            WeatherNotificationPrefs.canNotifyVigilance(ctx, cityId, VigilanceLevel.ORANGE.ordinal, cooldown, nowMs = tFuture + 1000L)
        )
        assertTrue(
            "Backward clock jump (nowMs < lastMs) must unblock vigilance cooldown",
            WeatherNotificationPrefs.canNotifyVigilance(ctx, cityId, VigilanceLevel.ORANGE.ordinal, cooldown, nowMs = tPast)
        )
    }

    // -------------------------------------------------------------------------
    // 12. WeatherAlertWorker Imperial Units (#152 P2-7)
    // -------------------------------------------------------------------------

    @Test
    fun weatherAlertWorker_formatsThresholdAlertDescriptionInActiveImperialUnits() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        WeatherPreferencesManager.setWindSpeedUnit(ctx, WindSpeedUnit.MPH)
        WeatherPreferencesManager.setTemperatureUnit(ctx, TemperatureUnit.FAHRENHEIT)
        WeatherPreferencesManager.setAppLanguage(ctx, AppLanguage.ENGLISH)
        AppStrings.currentLanguage = AppLanguage.ENGLISH

        val windAlert = WeatherAlert(
            id = "mf_vent_orange",
            level = VigilanceLevel.ORANGE,
            phenomenon = "Severe Wind",
            description = "Strong wind warning: heavy gusts up to 105 km/h expected today in Méru.",
            timeSpan = "Today",
            recommendations = emptyList(),
            eventName = "Strong gale",
            sourceLabel = "Forecast threshold analysis",
            windGustKmh = 105.0,
            thresholdKind = WeatherAlert.THRESHOLD_WIND_ORANGE,
            peakTimeLabel = "today around 15:00",
            areaLabel = "Méru • Oise (60)"
        )
        val report = MeruWeatherReport(
            cityName = "Méru",
            postalCode = "60110",
            department = "Oise (60)",
            region = "Hauts-de-France",
            activeSource = WeatherSource.AROME_HD,
            lastUpdated = "12:00",
            current = CurrentConditions(
                temperature = 12.0,
                apparentTemperature = 10.0,
                humidity = 75,
                windSpeed = 45.0,
                windGusts = 105.0,
                windDirection = 220,
                precipitation = 0.0,
                weatherCode = 2,
                surfacePressure = 995.0,
                isDay = true,
                timeFormatted = "12:00"
            ),
            hourly = listOf(
                HourlyForecast("2026-12-25T12:00", "12h", 12.0, 10, 0.0, 2, 45.0, 105.0, 75, true)
            ),
            daily = emptyList(),
            airQuality = AirQuality.fromEaqi(20),
            alerts = listOf(windAlert),
            generalVigilance = VigilanceLevel.ORANGE,
            officialVigilance = VigilanceLevel.VERT
        )

        val triggers = WeatherAlertWorker.evaluateNotificationTriggers(
            report = report,
            localHourOfDay = 12,
            enableVigilance = true,
            enableRain = false,
            enableInversion = false
        )
        val vigTrigger = triggers.firstOrNull { it.type == AlertTriggerType.VIGILANCE }
        assertNotNull("Expected severe wind trigger", vigTrigger)
        assertTrue("Notification message must use mph when imperial wind unit is active: ${vigTrigger!!.message}", vigTrigger.message.contains("mph"))
        assertFalse("Notification message must not stay hardcoded in km/h: ${vigTrigger.message}", vigTrigger.message.contains("km/h"))
    }

    // -------------------------------------------------------------------------
    // 13. MeteoQuickSettingsTileService City Relocalization (#152 P2-10)
    // -------------------------------------------------------------------------

    @Test
    fun quickSettingsTile_relocalizesPersistedCityNameAcrossLanguageSwitches() {
        val nowMs = System.currentTimeMillis()
        val frSnapshot = WeatherWidgetSnapshot(
            cityId = "int_londres",
            cityName = "Londres",
            department = "Royaume-Uni",
            temperatureC = 14.0,
            minTempC = 9.0,
            maxTempC = 16.0,
            windSpeedKmh = 12.0,
            weatherCode = 2,
            isDay = true,
            conditionLabel = "Partiellement nuageux",
            vigilanceLevelName = VigilanceLevel.VERT.name,
            vigilanceLabel = "",
            isInversionActive = false,
            inversionHint = "",
            lastUpdated = "14:00",
            savedAtMs = nowMs
        )

        AppStrings.currentLanguage = AppLanguage.ENGLISH
        val enPresentation = MeteoQuickSettingsTileService.formatTilePresentation(frSnapshot, WeatherUnits(), nowMs)
        assertTrue("Tile label should relocalize 'Londres' -> 'London' in EN: ${enPresentation.label}", enPresentation.label.contains("London"))

        val enSnapshot = frSnapshot.copy(cityName = "London")
        AppStrings.currentLanguage = AppLanguage.FRENCH
        val frPresentation = MeteoQuickSettingsTileService.formatTilePresentation(enSnapshot, WeatherUnits(), nowMs)
        assertTrue("Tile label should relocalize 'London' -> 'Londres' in FR: ${frPresentation.label}", frPresentation.label.contains("Londres"))
    }
}
