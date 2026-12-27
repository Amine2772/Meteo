package fr.meteomeru.app

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.sun.net.httpserver.HttpServer
import fr.meteomeru.app.data.api.CurrentWeatherDto
import fr.meteomeru.app.data.api.ForecastResponseDto
import fr.meteomeru.app.data.api.LightPollutionAtlasService
import fr.meteomeru.app.data.api.MeteoFranceVigilanceService
import fr.meteomeru.app.data.api.NetworkClient
import fr.meteomeru.app.data.api.OpenMeteoApi
import fr.meteomeru.app.data.api.VigilanceCapParser
import fr.meteomeru.app.data.local.AppDatabase
import fr.meteomeru.app.data.local.WeatherCacheDao
import fr.meteomeru.app.data.local.WeatherCacheEntity
import fr.meteomeru.app.data.model.AirQuality
import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.data.model.CurrentConditions
import fr.meteomeru.app.data.model.HourlyForecast
import fr.meteomeru.app.data.model.VigilanceLevel
import fr.meteomeru.app.data.model.WeatherAlert
import fr.meteomeru.app.data.model.WeatherSource
import fr.meteomeru.app.data.repository.WeatherRepository
import fr.meteomeru.app.util.AppLanguage
import fr.meteomeru.app.util.AppStrings
import fr.meteomeru.app.util.NetworkConnectivityHelper
import fr.meteomeru.app.util.PressureUnit
import fr.meteomeru.app.util.TemperatureUnit
import fr.meteomeru.app.util.WeatherPreferencesManager
import fr.meteomeru.app.util.WeatherUnits
import fr.meteomeru.app.util.WindSpeedUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import okhttp3.ConnectionSpec
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.ResponseBody.Companion.toResponseBody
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
import org.robolectric.Shadows
import org.robolectric.shadows.ShadowNetwork
import org.robolectric.shadows.ShadowNetworkCapabilities
import retrofit2.HttpException
import retrofit2.Response
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.InetSocketAddress
import java.net.UnknownHostException
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import java.util.zip.GZIPOutputStream

@RunWith(RobolectricTestRunner::class)
class RoomVigilanceAndHttpOrchestrationUnitTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var dao: WeatherCacheDao
    private var savedLanguage: AppLanguage = AppLanguage.FRENCH
    private var server: HttpServer? = null

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        savedLanguage = AppStrings.currentLanguage
        WeatherPreferencesManager.init(context)
        WeatherPreferencesManager.setAppLanguage(context, AppLanguage.FRENCH)
        AppStrings.currentLanguage = AppLanguage.FRENCH
        WeatherRepository.invalidateInMemoryCaches()
        MeteoFranceVigilanceService.clearCache()
        LightPollutionAtlasService.clearMemoryCache()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = db.weatherCacheDao()
    }

    @After
    fun tearDown() {
        server?.stop(0)
        server = null
        db.close()
        WeatherRepository.invalidateInMemoryCaches()
        MeteoFranceVigilanceService.clearCache()
        LightPollutionAtlasService.clearMemoryCache()
        AppStrings.currentLanguage = savedLanguage
    }

    private fun startLocalHttpServer(configure: HttpServer.() -> Unit): Int {
        val srv = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        srv.configure()
        srv.start()
        server = srv
        return srv.address.port
    }

    private fun minimalForecastJson(tempC: Double = 14.5): String = """
        {
          "latitude": 49.2372,
          "longitude": 2.135,
          "elevation": 90.0,
          "timezone": "Europe/Paris",
          "current": {
            "time": "2026-12-25T12:00",
            "temperature_2m": $tempC,
            "relative_humidity_2m": 70,
            "apparent_temperature": $tempC,
            "is_day": 1,
            "precipitation": 0.0,
            "weather_code": 2,
            "wind_speed_10m": 12.0,
            "wind_gusts_10m": 20.0,
            "surface_pressure": 1015.0
          }
        }
    """.trimIndent()

    @Test
    fun migration2To3_addsOfficialVigilanceColumnsAndPreservesRows() {
        val dbName = "test_migration_2_3.db"
        context.deleteDatabase(dbName)
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(2) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL(
                            """
                            CREATE TABLE IF NOT EXISTS `weather_cache` (
                                `cacheKey` TEXT NOT NULL,
                                `cityId` TEXT NOT NULL,
                                `sourceId` TEXT NOT NULL,
                                `cityName` TEXT NOT NULL,
                                `forecastJson` TEXT NOT NULL,
                                `probJson` TEXT,
                                `aqiJson` TEXT,
                                `fetchedAtTimestamp` INTEGER NOT NULL,
                                PRIMARY KEY(`cacheKey`)
                            )
                            """.trimIndent()
                        )
                        db.execSQL(
                            "INSERT INTO `weather_cache` (`cacheKey`, `cityId`, `sourceId`, `cityName`, `forecastJson`, `probJson`, `aqiJson`, `fetchedAtTimestamp`) " +
                                "VALUES ('meru_meteofrance', 'meru', 'meteofrance', 'Méru', '{}', NULL, NULL, 1700000000000)"
                        )
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        try {
            val supportDb = helper.writableDatabase
            AppDatabase.MIGRATION_2_3.migrate(supportDb)

            supportDb.query(
                "SELECT cacheKey, cityName, officialVigilanceJson, officialVigilanceTimestampMs FROM weather_cache WHERE cacheKey = 'meru_meteofrance'"
            ).use { cursor ->
                assertTrue("Pre-existing row must survive MIGRATION_2_3", cursor.moveToFirst())
                assertEquals("meru_meteofrance", cursor.getString(0))
                assertEquals("Méru", cursor.getString(1))
                assertTrue("officialVigilanceJson should default to NULL", cursor.isNull(2))
                assertEquals(0L, cursor.getLong(3))
            }
        } finally {
            helper.close()
            context.deleteDatabase(dbName)
        }
    }

    @Test
    fun roomOfficialVigilance_restoredWithin30MinAndExpiredAfter30Min() = runTest {
        val nowMs = System.currentTimeMillis() - 1_000L
        val officialAlert = WeatherAlert(
            id = "mf_official_60_vent",
            level = VigilanceLevel.ORANGE,
            phenomenon = "Vent violent",
            description = "Vigilance orange vent violent sur l'Oise.",
            timeSpan = "Aujourd'hui",
            recommendations = listOf("Limitez vos déplacements."),
            eventName = "Tempête Test",
            sourceLabel = "Météo-France Vigilance",
            metricBadge = "Rafales 105 km/h"
        )
        val serialized = WeatherRepository.serializeOfficialAlerts(listOf(officialAlert))
        val repo = WeatherRepository(cacheDao = dao)

        // Fresh official vigilance (5 min old) -> MUST be restored
        dao.insertOrUpdate(
            WeatherCacheEntity(
                cacheKey = "${CityLocation.MERU.id}_${WeatherSource.AROME_HD.id}",
                cityId = CityLocation.MERU.id,
                sourceId = WeatherSource.AROME_HD.id,
                cityName = CityLocation.MERU.name,
                forecastJson = minimalForecastJson(14.0),
                probJson = null,
                aqiJson = null,
                fetchedAtTimestamp = nowMs - 5 * 60_000L,
                officialVigilanceJson = serialized,
                officialVigilanceTimestampMs = nowMs - 5 * 60_000L
            )
        )
        val restoredFresh = repo.getCachedReportForLocation(CityLocation.MERU, WeatherSource.AROME_HD)
        assertNotNull(restoredFresh)
        assertTrue(restoredFresh!!.isFromCache)
        assertEquals(VigilanceLevel.ORANGE, restoredFresh.officialVigilance)
        assertEquals(VigilanceLevel.ORANGE, restoredFresh.generalVigilance)
        assertTrue(restoredFresh.alerts.any { it.id == "mf_official_60_vent" && it.sourceLabel.contains("Météo-France") })

        // Expired official vigilance (35 min old > 30 min max) -> MUST expire cleanly to VERT
        dao.insertOrUpdate(
            WeatherCacheEntity(
                cacheKey = "${CityLocation.MERU.id}_${WeatherSource.AROME_HD.id}",
                cityId = CityLocation.MERU.id,
                sourceId = WeatherSource.AROME_HD.id,
                cityName = CityLocation.MERU.name,
                forecastJson = minimalForecastJson(14.0),
                probJson = null,
                aqiJson = null,
                fetchedAtTimestamp = nowMs - 35 * 60_000L,
                officialVigilanceJson = serialized,
                officialVigilanceTimestampMs = nowMs - 35 * 60_000L
            )
        )
        WeatherRepository.invalidateInMemoryCaches()
        val restoredExpired = repo.getCachedReportForLocation(CityLocation.MERU, WeatherSource.AROME_HD)
        assertNotNull(restoredExpired)
        assertTrue(restoredExpired!!.isFromCache)
        assertEquals(VigilanceLevel.VERT, restoredExpired.officialVigilance)
        assertFalse(restoredExpired.alerts.any { it.id == "mf_official_60_vent" })
    }

    @Test
    fun roomOfficialVigilance_gpsReportIsNeverRestoredFromRoom() = runTest {
        val nowMs = System.currentTimeMillis() - 1_000L
        val gpsCity = CityLocation(
            id = "city_gps",
            name = "Ma position",
            postalCode = "60110",
            department = "Oise (60)",
            region = "Hauts-de-France",
            latitude = 49.2372,
            longitude = 2.1350,
            isGps = true
        )
        dao.insertOrUpdate(
            WeatherCacheEntity(
                cacheKey = "${gpsCity.id}_${WeatherSource.BEST_MATCH.id}",
                cityId = gpsCity.id,
                sourceId = WeatherSource.BEST_MATCH.id,
                cityName = gpsCity.name,
                forecastJson = minimalForecastJson(12.0),
                probJson = null,
                aqiJson = null,
                fetchedAtTimestamp = nowMs,
                officialVigilanceJson = "[]",
                officialVigilanceTimestampMs = nowMs
            )
        )
        val repo = WeatherRepository(cacheDao = dao)
        assertNull(repo.getCachedReportForLocation(gpsCity, WeatherSource.BEST_MATCH))
    }

    @Test
    fun weatherAlert_localizedDescriptionAndBadgeSwitchLiveMetricImperialFrEn() {
        val metricUnits = WeatherUnits(TemperatureUnit.CELSIUS, WindSpeedUnit.KMH, PressureUnit.HPA)
        val imperialUnits = WeatherUnits(TemperatureUnit.FAHRENHEIT, WindSpeedUnit.MPH, PressureUnit.MMHG)

        val windAlert = WeatherAlert(
            id = "mf_vent_rouge",
            level = VigilanceLevel.ROUGE,
            phenomenon = "Vent violent",
            description = "fallback",
            timeSpan = "Aujourd'hui",
            recommendations = emptyList(),
            eventName = "Tempête Demo",
            sourceLabel = "Analyse seuils prévisionnels",
            metricBadge = "Rafales 130 km/h",
            windGustKmh = 130.0,
            pressureHpa = 975.0,
            thresholdKind = WeatherAlert.THRESHOLD_WIND_RED,
            peakTimeLabel = "aujourd'hui vers 15h",
            areaLabel = "Méru • Oise (60)"
        )
        val heatAlert = WeatherAlert(
            id = "mf_canicule",
            level = VigilanceLevel.ORANGE,
            phenomenon = "Canicule",
            description = "fallback",
            timeSpan = "Aujourd'hui",
            recommendations = emptyList(),
            sourceLabel = "Analyse seuils prévisionnels",
            metricBadge = "Max 38°C",
            tempMinC = 22.0,
            tempMaxC = 38.0,
            thresholdKind = WeatherAlert.THRESHOLD_HEAT,
            areaLabel = "Méru • Oise (60)"
        )
        val officialCapAlert = WeatherAlert(
            id = "mf_cap_1",
            level = VigilanceLevel.JAUNE,
            phenomenon = "Orages",
            description = "Bulletin officiel CAP inchangé.",
            timeSpan = "Aujourd'hui",
            recommendations = emptyList(),
            sourceLabel = "Météo-France Vigilance",
            metricBadge = "Foudre"
        )

        // FR
        AppStrings.currentLanguage = AppLanguage.FRENCH
        assertTrue(windAlert.localizedMetricBadge(metricUnits).contains("km/h"))
        assertTrue(windAlert.localizedMetricBadge(imperialUnits).contains("mph"))
        assertTrue(windAlert.localizedDescription(metricUnits).contains("hPa"))
        assertTrue(windAlert.localizedDescription(imperialUnits).contains("mmHg"))
        assertTrue(heatAlert.localizedMetricBadge(metricUnits).contains("38°C"))
        assertTrue(heatAlert.localizedMetricBadge(imperialUnits).contains("100°F"))
        assertEquals("Bulletin officiel CAP inchangé.", officialCapAlert.localizedDescription(imperialUnits))
        assertEquals("Foudre", officialCapAlert.localizedMetricBadge(imperialUnits))

        // EN
        AppStrings.currentLanguage = AppLanguage.ENGLISH
        assertTrue(windAlert.localizedMetricBadge(metricUnits).startsWith("Gusts "))
        assertTrue(windAlert.localizedMetricBadge(imperialUnits).contains("mph"))
        assertTrue(windAlert.localizedDescription(imperialUnits).contains("mmHg"))
        assertTrue(heatAlert.localizedDescription(metricUnits).contains("38°C"))
        assertTrue(heatAlert.localizedDescription(imperialUnits).contains("100°F"))
    }

    @Test
    fun physicalVigilanceEvaluation_populatesStructuredFieldsForReactiveUnits() {
        val current = CurrentConditions(
            temperature = 16.0,
            apparentTemperature = 14.0,
            humidity = 75,
            windSpeed = 55.0,
            windGusts = 122.0,
            windDirection = 240,
            precipitation = 0.0,
            weatherCode = 3,
            surfacePressure = 982.0,
            isDay = true,
            timeFormatted = "12:00"
        )
        val alerts = MeteoFranceVigilanceService.evaluateOfficialAndPhysicalAlertsSync(
            location = CityLocation.MERU,
            current = current,
            hourly = listOf(
                HourlyForecast(
                    timeFormatted = "2026-12-25T13:00",
                    hourLabel = "13h",
                    temperature = 16.0,
                    precipitationProbability = 40,
                    precipitationAmount = 0.0,
                    weatherCode = 3,
                    windSpeed = 55.0,
                    windGusts = 122.0,
                    humidity = 75,
                    isDay = true,
                    surfacePressure = 982.0
                )
            ),
            aqi = AirQuality.unavailable(),
            remoteOfficialAlerts = emptyList()
        )
        val wind = alerts.firstOrNull { it.id == "mf_vent_rouge" }
        assertNotNull("Expected severe wind alert", wind)
        assertEquals(WeatherAlert.THRESHOLD_WIND_RED, wind!!.thresholdKind)
        assertEquals(122.0, wind.windGustKmh!!, 0.01)
        assertEquals(982.0, wind.pressureHpa!!, 0.01)
        val imperialUnits = WeatherUnits(TemperatureUnit.FAHRENHEIT, WindSpeedUnit.MPH, PressureUnit.MMHG)
        assertTrue(wind.localizedMetricBadge(imperialUnits).contains("mph"))
        assertTrue(wind.localizedDescription(imperialUnits).contains("mmHg"))
    }

    @Test
    fun httpServer_noRedirectClientRejects302Redirect() {
        val targetHits = AtomicInteger(0)
        val port = startLocalHttpServer {
            createContext("/redirect") { ex ->
                ex.responseHeaders.add("Location", "http://127.0.0.1:${ex.localAddress.port}/target")
                ex.sendResponseHeaders(302, -1)
                ex.close()
            }
            createContext("/target") { ex ->
                targetHits.incrementAndGet()
                val body = "should-not-follow".toByteArray()
                ex.sendResponseHeaders(200, body.size.toLong())
                ex.responseBody.use { it.write(body) }
            }
        }

        // Mirrors RainViewerService.tileOkHttpClient redirect hardening over local loopback HTTP
        val noRedirectClient: OkHttpClient = OkHttpClient.Builder()
            .connectionSpecs(listOf(ConnectionSpec.CLEARTEXT, ConnectionSpec.MODERN_TLS))
            .followRedirects(false)
            .followSslRedirects(false)
            .build()

        noRedirectClient.newCall(Request.Builder().url("http://127.0.0.1:$port/redirect").build()).execute().use { resp ->
            assertEquals(302, resp.code)
            assertFalse("302 response must not be treated as successful 2xx", resp.isSuccessful)
            assertEquals(0, targetHits.get())
        }
    }

    @Test
    fun httpServer_boundedReadRejectsOversizedPayloadAndGzipBomb() {
        val oversizedBytes = ByteArray(2048) { 'A'.code.toByte() }
        val port = startLocalHttpServer {
            createContext("/oversized") { ex ->
                ex.sendResponseHeaders(200, oversizedBytes.size.toLong())
                ex.responseBody.use { it.write(oversizedBytes) }
            }
            createContext("/chunked-oversized") { ex ->
                ex.sendResponseHeaders(200, 0) // chunked transfer encoding, unknown Content-Length
                ex.responseBody.use { it.write(oversizedBytes) }
            }
            createContext("/ok") { ex ->
                val ok = "small".toByteArray()
                ex.sendResponseHeaders(200, ok.size.toLong())
                ex.responseBody.use { it.write(ok) }
            }
        }

        val client = OkHttpClient.Builder()
            .connectionSpecs(listOf(ConnectionSpec.CLEARTEXT, ConnectionSpec.MODERN_TLS))
            .build()

        client.newCall(Request.Builder().url("http://127.0.0.1:$port/oversized").build()).execute().use { resp ->
            assertNull(NetworkClient.readResponseBodyBounded(resp, maxBytes = 1024L))
        }
        client.newCall(Request.Builder().url("http://127.0.0.1:$port/chunked-oversized").build()).execute().use { resp ->
            assertNull(NetworkClient.readResponseBodyBounded(resp, maxBytes = 1024L))
        }
        client.newCall(Request.Builder().url("http://127.0.0.1:$port/ok").build()).execute().use { resp ->
            assertEquals("small", NetworkClient.readResponseBodyBounded(resp, maxBytes = 1024L))
        }

        // Gzip-bomb payload larger than LightPollutionAtlasService TILE_BYTES (600*600 + 1 = 360001)
        val bombRaw = ByteArray(400_000)
        val gzOut = ByteArrayOutputStream()
        GZIPOutputStream(gzOut).use { it.write(bombRaw) }
        val gzBytes = gzOut.toByteArray()
        assertTrue("Gzip payload should compress far below raw size", gzBytes.size < 20_000)

        val decodeMethod = LightPollutionAtlasService::class.java.getDeclaredMethod("decodeTilePayload", ByteArray::class.java)
        decodeMethod.isAccessible = true
        val decoded = decodeMethod.invoke(LightPollutionAtlasService, gzBytes)
        assertNull("Oversized gzip tile payload must be rejected (anti zip-bomb)", decoded)
    }

    @Test
    fun weatherRepository_http500AndIoExceptionFallBackToRoomCache() = runTest {
        val nowMs = System.currentTimeMillis() - 1_000L
        val officialAlert = WeatherAlert(
            id = "mf_fallback_60",
            level = VigilanceLevel.JAUNE,
            phenomenon = "Vent violent",
            description = "Vigilance jaune vent sur l'Oise.",
            timeSpan = "Aujourd'hui",
            recommendations = listOf("Soyez attentif."),
            sourceLabel = "Météo-France Vigilance"
        )
        dao.insertOrUpdate(
            WeatherCacheEntity(
                cacheKey = "${CityLocation.MERU.id}_${WeatherSource.AROME_HD.id}",
                cityId = CityLocation.MERU.id,
                sourceId = WeatherSource.AROME_HD.id,
                cityName = CityLocation.MERU.name,
                forecastJson = minimalForecastJson(17.5),
                probJson = null,
                aqiJson = null,
                fetchedAtTimestamp = nowMs - 2 * 60_000L,
                officialVigilanceJson = WeatherRepository.serializeOfficialAlerts(listOf(officialAlert)),
                officialVigilanceTimestampMs = nowMs - 2 * 60_000L
            )
        )

        val errorBody = "Internal Server Error".toResponseBody("text/plain".toMediaType())
        val failing500Api = object : OpenMeteoApi {
            override suspend fun getForecast(
                latitude: Double,
                longitude: Double,
                current: String,
                minutely15: String?,
                forecastMinutely15: Int?,
                hourly: String,
                daily: String,
                timezone: String,
                models: String?,
                forecastHours: Int?,
                pastHours: Int?,
                elevation: Double?,
                cacheControl: String?
            ): ForecastResponseDto = throw HttpException(Response.error<Any>(500, errorBody))

            override suspend fun getMeteoFranceForecast(
                latitude: Double,
                longitude: Double,
                current: String,
                hourly: String,
                daily: String,
                timezone: String,
                forecastHours: Int?,
                pastHours: Int?,
                elevation: Double?,
                cacheControl: String?
            ): ForecastResponseDto = throw HttpException(Response.error<Any>(500, errorBody))

            override suspend fun getPlateauProbe(
                latitude: Double,
                longitude: Double,
                elevation: Double?,
                models: String?,
                current: String,
                timezone: String,
                cacheControl: String?
            ): ForecastResponseDto = throw HttpException(Response.error<Any>(500, errorBody))
        }

        val repo500 = WeatherRepository(weatherApiOverride = failing500Api, cacheDao = dao)
        val fallback500 = repo500.getWeatherForLocation(CityLocation.MERU, WeatherSource.AROME_HD, forceRefresh = true)
        assertTrue("HTTP 500 should fall back to Room cache", fallback500.isFromCache)
        assertEquals(17.5, fallback500.current.temperature, 0.01)
        assertEquals(VigilanceLevel.JAUNE, fallback500.officialVigilance)

        val failingIoApi = object : OpenMeteoApi {
            override suspend fun getForecast(
                latitude: Double,
                longitude: Double,
                current: String,
                minutely15: String?,
                forecastMinutely15: Int?,
                hourly: String,
                daily: String,
                timezone: String,
                models: String?,
                forecastHours: Int?,
                pastHours: Int?,
                elevation: Double?,
                cacheControl: String?
            ): ForecastResponseDto = throw IOException("Socket closed")

            override suspend fun getMeteoFranceForecast(
                latitude: Double,
                longitude: Double,
                current: String,
                hourly: String,
                daily: String,
                timezone: String,
                forecastHours: Int?,
                pastHours: Int?,
                elevation: Double?,
                cacheControl: String?
            ): ForecastResponseDto = throw IOException("Socket closed")

            override suspend fun getPlateauProbe(
                latitude: Double,
                longitude: Double,
                elevation: Double?,
                models: String?,
                current: String,
                timezone: String,
                cacheControl: String?
            ): ForecastResponseDto = throw IOException("Socket closed")
        }

        WeatherRepository.invalidateInMemoryCaches()
        val repoIo = WeatherRepository(weatherApiOverride = failingIoApi, cacheDao = dao)
        val fallbackIo = repoIo.getWeatherForLocation(CityLocation.MERU, WeatherSource.AROME_HD, forceRefresh = true)
        assertTrue("IOException should fall back to Room cache", fallbackIo.isFromCache)
        assertEquals(17.5, fallbackIo.current.temperature, 0.01)
        assertEquals(VigilanceLevel.JAUNE, fallbackIo.officialVigilance)
    }

    private fun dtoWithTemp(tempC: Double): ForecastResponseDto = ForecastResponseDto(
        latitude = 49.2372,
        longitude = 2.1350,
        elevation = 90.0,
        timezone = "Europe/Paris",
        current = CurrentWeatherDto(
            time = "2026-12-25T12:00",
            temperature = tempC,
            relativeHumidity = 65,
            apparentTemperature = tempC,
            isDay = 1,
            precipitation = 0.0,
            weatherCode = 2,
            windSpeed = 10.0,
            windDirection = 180,
            windGusts = 18.0,
            surfacePressure = 1016.0
        )
    )

    @Test
    fun weatherRepository_staleOverFreshGenerationGuardPreventsOverwrite() = runBlocking {
        val slowStarted = CompletableDeferred<Unit>()
        val releaseSlow = CompletableDeferred<Unit>()
        val seenCacheControls = java.util.Collections.synchronizedList(mutableListOf<String?>())

        val racingApi = object : OpenMeteoApi {
            override suspend fun getForecast(
                latitude: Double,
                longitude: Double,
                current: String,
                minutely15: String?,
                forecastMinutely15: Int?,
                hourly: String,
                daily: String,
                timezone: String,
                models: String?,
                forecastHours: Int?,
                pastHours: Int?,
                elevation: Double?,
                cacheControl: String?
            ): ForecastResponseDto {
                seenCacheControls.add(cacheControl)
                return if (cacheControl == "no-cache") {
                    dtoWithTemp(24.0)
                } else {
                    slowStarted.complete(Unit)
                    releaseSlow.await()
                    dtoWithTemp(11.0)
                }
            }

            override suspend fun getMeteoFranceForecast(
                latitude: Double,
                longitude: Double,
                current: String,
                hourly: String,
                daily: String,
                timezone: String,
                forecastHours: Int?,
                pastHours: Int?,
                elevation: Double?,
                cacheControl: String?
            ): ForecastResponseDto = getForecast(
                latitude = latitude,
                longitude = longitude,
                current = current,
                minutely15 = null,
                forecastMinutely15 = null,
                hourly = hourly,
                daily = daily,
                timezone = timezone,
                models = null,
                forecastHours = forecastHours,
                pastHours = pastHours,
                elevation = elevation,
                cacheControl = cacheControl
            )

            override suspend fun getPlateauProbe(
                latitude: Double,
                longitude: Double,
                elevation: Double?,
                models: String?,
                current: String,
                timezone: String,
                cacheControl: String?
            ): ForecastResponseDto = dtoWithTemp(20.0)
        }

        val repo = WeatherRepository(weatherApiOverride = racingApi, cacheDao = dao)

        // 1. Start slow non-forced fetch (generation N)
        val slowDeferred = async(Dispatchers.Default) {
            repo.getWeatherForLocation(
                location = CityLocation.MERU,
                source = WeatherSource.BEST_MATCH,
                forceRefresh = false,
                includeAuxiliaryTelemetry = false,
                includeAqiAndPlateau = true
            )
        }
        slowStarted.await()

        // 2. Start fast forceRefresh fetch (generation N+1) -> commits 24.0°C
        val freshReport = repo.getWeatherForLocation(
            location = CityLocation.MERU,
            source = WeatherSource.BEST_MATCH,
            forceRefresh = true,
            includeAuxiliaryTelemetry = false,
            includeAqiAndPlateau = true
        )
        assertEquals(24.0, freshReport.current.temperature, 0.01)

        // 3. Release slow stale fetch (11.0°C) -> MUST NOT overwrite cycle cache, Room, or lastSuccessfulReports
        releaseSlow.complete(Unit)
        val staleResult = slowDeferred.await()
        assertEquals(11.0, staleResult.current.temperature, 0.01)

        // Verify in-memory cycle cache still holds fresh 24.0°C
        val fromMemory = repo.getWeatherForLocation(
            location = CityLocation.MERU,
            source = WeatherSource.BEST_MATCH,
            forceRefresh = false,
            includeAuxiliaryTelemetry = false,
            includeAqiAndPlateau = true
        )
        assertEquals(24.0, fromMemory.current.temperature, 0.01)

        // Verify Room still holds fresh 24.0°C
        WeatherRepository.invalidateInMemoryCaches()
        val fromRoom = repo.getCachedReportForLocation(CityLocation.MERU, WeatherSource.BEST_MATCH)
        assertNotNull(fromRoom)
        assertEquals(24.0, fromRoom!!.current.temperature, 0.01)

        // Verify Cache-Control header propagation
        assertTrue(seenCacheControls.contains(null))
        assertTrue(seenCacheControls.contains("no-cache"))
    }

    @Test
    fun weatherRepository_unknownHostPropagatesWithoutRetryAmplification() = runTest {
        val mfCalls = AtomicInteger(0)
        val forecastCalls = AtomicInteger(0)
        val dnsFailingApi = object : OpenMeteoApi {
            override suspend fun getForecast(
                latitude: Double,
                longitude: Double,
                current: String,
                minutely15: String?,
                forecastMinutely15: Int?,
                hourly: String,
                daily: String,
                timezone: String,
                models: String?,
                forecastHours: Int?,
                pastHours: Int?,
                elevation: Double?,
                cacheControl: String?
            ): ForecastResponseDto {
                forecastCalls.incrementAndGet()
                throw UnknownHostException("api.open-meteo.com")
            }

            override suspend fun getMeteoFranceForecast(
                latitude: Double,
                longitude: Double,
                current: String,
                hourly: String,
                daily: String,
                timezone: String,
                forecastHours: Int?,
                pastHours: Int?,
                elevation: Double?,
                cacheControl: String?
            ): ForecastResponseDto {
                mfCalls.incrementAndGet()
                throw UnknownHostException("api.open-meteo.com")
            }

            override suspend fun getPlateauProbe(
                latitude: Double,
                longitude: Double,
                elevation: Double?,
                models: String?,
                current: String,
                timezone: String,
                cacheControl: String?
            ): ForecastResponseDto = throw UnknownHostException("api.open-meteo.com")
        }

        val repo = WeatherRepository(weatherApiOverride = dnsFailingApi, cacheDao = dao)
        var caught: Throwable? = null
        try {
            repo.getWeatherForLocation(
                location = CityLocation.MERU,
                source = WeatherSource.AROME_HD,
                forceRefresh = true,
                includeAuxiliaryTelemetry = false,
                includeAqiAndPlateau = false
            )
        } catch (t: Throwable) {
            caught = t
        }
        assertTrue("Expected UnknownHostException to propagate", caught is UnknownHostException)
        assertEquals("getMeteoFranceForecast should be called once", 1, mfCalls.get())
        assertTrue("getForecast should be called at most once (probDeferred only)", forecastCalls.get() <= 1)
    }

    @Test
    fun transientRetryInterceptor_retriesGet429WithBoundedRetryAfterAndSkipsPost() {
        val getHits = AtomicInteger(0)
        val postHits = AtomicInteger(0)
        val port = startLocalHttpServer {
            createContext("/rate-limited") { ex ->
                val hit = getHits.incrementAndGet()
                if (hit == 1) {
                    ex.responseHeaders.add("Retry-After", "0")
                    ex.sendResponseHeaders(429, -1)
                    ex.close()
                } else {
                    val body = "ok-after-429".toByteArray()
                    ex.sendResponseHeaders(200, body.size.toLong())
                    ex.responseBody.use { it.write(body) }
                }
            }
            createContext("/post-503") { ex ->
                postHits.incrementAndGet()
                ex.sendResponseHeaders(503, -1)
                ex.close()
            }
        }

        val client = OkHttpClient.Builder()
            .connectionSpecs(listOf(ConnectionSpec.CLEARTEXT, ConnectionSpec.MODERN_TLS))
            .addInterceptor(NetworkClient.transientRetryInterceptor)
            .build()

        client.newCall(Request.Builder().url("http://127.0.0.1:$port/rate-limited").build()).execute().use { resp ->
            assertEquals(200, resp.code)
            assertEquals("ok-after-429", resp.body.string())
            assertEquals(2, getHits.get())
        }

        val postReq = Request.Builder()
            .url("http://127.0.0.1:$port/post-503")
            .post("payload".toRequestBody("text/plain".toMediaType()))
            .build()
        client.newCall(postReq).execute().use { resp ->
            assertEquals(503, resp.code)
            assertEquals("Non-idempotent POST must not be retried", 1, postHits.get())
        }
    }

    @Test
    fun vigilanceCapParser_validAtomParsesWhileXxeFailsClosedUnderRobolectric() {
        val validXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <feed xmlns="http://www.w3.org/2005/Atom" xmlns:cap="urn:oasis:names:tc:emergency:cap:1.2">
              <entry>
                <id>cap-oise-test-1</id>
                <title>Orange Wind Warning</title>
                <cap:event>Wind</cap:event>
                <cap:areaDesc>Oise</cap:areaDesc>
                <cap:parameter>
                  <cap:valueName>awareness_level</cap:valueName>
                  <cap:value>3; orange; Severe</cap:value>
                </cap:parameter>
              </entry>
            </feed>
        """.trimIndent()
        val parsed = VigilanceCapParser.parseMeteoAlarmFranceAtomXml(
            xml = validXml,
            deptCode = "60",
            deptName = "Oise",
            cityName = "Méru"
        )
        assertEquals(1, parsed.size)
        assertEquals(VigilanceLevel.ORANGE, parsed.first().level)

        val xxeXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <!DOCTYPE feed [ <!ENTITY ext "evil"> ]>
            <feed><entry><id>1</id><title>Orange Wind</title><areaDesc>Oise</areaDesc></entry></feed>
        """.trimIndent()
        assertTrue(
            VigilanceCapParser.parseMeteoAlarmFranceAtomXml(
                xml = xxeXml,
                deptCode = "60",
                deptName = "Oise",
                cityName = "Méru"
            ).isEmpty()
        )
    }

    @Test
    fun networkConnectivityHelper_nullCapsDoesNotFlipOnlineAndMarkOnlineCancelsPendingLost() = runBlocking {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val shadowCm = Shadows.shadowOf(cm)
        val savedDebounce = NetworkConnectivityHelper.lostDebounceMsForTest
        NetworkConnectivityHelper.lostDebounceMsForTest = 200L
        try {
            // Start offline so onAvailable with null capabilities is observable
            shadowCm.setDefaultNetworkActive(false)
            shadowCm.setActiveNetworkInfo(null)
            NetworkConnectivityHelper.startMonitoring(context)

            // Wait deterministically (bounded coroutine delay, no Thread.sleep) for callback registration
            var cb: ConnectivityManager.NetworkCallback? = null
            for (i in 0 until 40) {
                cb = shadowCm.networkCallbacks.lastOrNull()
                if (cb != null) break
                delay(10)
            }
            assertNotNull("Expected NetworkCallback to be registered", cb)
            val callback = cb!!

            val network = cm.activeNetwork ?: ShadowNetwork.newInstance(100)
            // Set offline and clear capabilities for the network so getNetworkCapabilities returns null
            NetworkConnectivityHelper.setOnlineForTest(false)
            shadowCm.setNetworkCapabilities(network, null)
            callback.onAvailable(network)
            assertFalse("onAvailable with caps == null must NOT flip to ONLINE", NetworkConnectivityHelper.isOnline.value)

            // Validated capabilities flip back to ONLINE
            val validCaps = ShadowNetworkCapabilities.newInstance()
            val shadowCaps = Shadows.shadowOf(validCaps)
            shadowCaps.addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            shadowCaps.addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            callback.onCapabilitiesChanged(network, validCaps)
            assertTrue(NetworkConnectivityHelper.isOnline.value)

            // Trigger onLost -> schedules LAZY pendingLostJob under monitorLock, then markOnline() cancels it
            callback.onLost(network)
            assertTrue("onLost should arm pendingLostJob", NetworkConnectivityHelper.hasPendingLostJobForTest())
            NetworkConnectivityHelper.markOnline()
            assertFalse("markOnline must cancel pendingLostJob under monitorLock", NetworkConnectivityHelper.hasPendingLostJobForTest())

            // Wait past debounce window to ensure cancelled job never flips offline
            delay(260)
            assertTrue("Cancelled lost debounce must never overwrite markOnline()", NetworkConnectivityHelper.isOnline.value)
        } finally {
            NetworkConnectivityHelper.stopMonitoring(context)
            NetworkConnectivityHelper.lostDebounceMsForTest = savedDebounce
            NetworkConnectivityHelper.markOnline()
        }
    }
}
