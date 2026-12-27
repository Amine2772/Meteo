package fr.meteomeru.app

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import fr.meteomeru.app.data.api.ForecastResponseDto
import fr.meteomeru.app.data.api.LightPollutionAtlasService
import fr.meteomeru.app.data.api.MeteoFranceVigilanceService
import fr.meteomeru.app.data.api.OpenMeteoApi
import fr.meteomeru.app.data.local.AppDatabase
import fr.meteomeru.app.data.local.WeatherCacheDao
import fr.meteomeru.app.data.local.WeatherCacheEntity
import fr.meteomeru.app.data.model.AirQuality
import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.data.model.ClimateArchiveSummary
import fr.meteomeru.app.data.model.CurrentConditions
import fr.meteomeru.app.data.model.HourlyForecast
import fr.meteomeru.app.data.model.VigilanceLevel
import fr.meteomeru.app.data.model.WeatherSource
import fr.meteomeru.app.data.repository.WeatherReportAssembler
import fr.meteomeru.app.data.repository.WeatherRepository
import fr.meteomeru.app.util.AppLanguage
import fr.meteomeru.app.util.AppStrings
import fr.meteomeru.app.util.AppUpdateChecker
import fr.meteomeru.app.util.LocationServiceHelper
import fr.meteomeru.app.util.PressureUnit
import fr.meteomeru.app.util.TemperatureUnit
import fr.meteomeru.app.util.WeatherPreferencesManager
import fr.meteomeru.app.util.WeatherShareHelper
import fr.meteomeru.app.util.WeatherUnits
import fr.meteomeru.app.util.WindSpeedUnit
import kotlinx.coroutines.test.runTest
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
import java.io.File
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
class RoomAndDataAuditV47UnitTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var dao: WeatherCacheDao

    private var savedLanguage: AppLanguage = AppLanguage.FRENCH

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        savedLanguage = AppStrings.currentLanguage
        WeatherPreferencesManager.init(context)
        WeatherPreferencesManager.setAppLanguage(context, AppLanguage.FRENCH)
        AppStrings.currentLanguage = AppLanguage.FRENCH
        WeatherRepository.invalidateInMemoryCaches()
        LightPollutionAtlasService.clearMemoryCache()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = db.weatherCacheDao()
    }

    @After
    fun tearDown() {
        db.close()
        WeatherRepository.invalidateInMemoryCaches()
        LightPollutionAtlasService.clearMemoryCache()
        AppStrings.currentLanguage = savedLanguage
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
    fun roomDao_insertQueryDeleteGpsAndClearExpired() = runTest {
        val nowMs = System.currentTimeMillis() - 1_000L
        val oldMs = nowMs - 72L * 3600_000L
        dao.insertOrUpdate(
            WeatherCacheEntity(
                cacheKey = "city_meru_arome_hd",
                cityId = "city_meru",
                sourceId = WeatherSource.AROME_HD.id,
                cityName = "Méru",
                forecastJson = minimalForecastJson(15.0),
                probJson = null,
                aqiJson = null,
                fetchedAtTimestamp = nowMs
            )
        )
        dao.insertOrUpdate(
            WeatherCacheEntity(
                cacheKey = "city_meru_ecmwf",
                cityId = "city_meru",
                sourceId = WeatherSource.ECMWF.id,
                cityName = "Méru",
                forecastJson = minimalForecastJson(13.0),
                probJson = null,
                aqiJson = null,
                fetchedAtTimestamp = oldMs
            )
        )
        dao.insertOrUpdate(
            WeatherCacheEntity(
                cacheKey = "city_gps_best_match",
                cityId = "city_gps",
                sourceId = WeatherSource.BEST_MATCH.id,
                cityName = "Ma position",
                forecastJson = minimalForecastJson(12.0),
                probJson = null,
                aqiJson = null,
                fetchedAtTimestamp = nowMs
            )
        )

        assertNotNull(dao.getCacheByKey("city_meru_arome_hd"))
        assertEquals("city_meru_arome_hd", dao.getLatestForCity("city_meru")?.cacheKey)

        dao.deleteGpsRows()
        assertNull(dao.getCacheByKey("city_gps_best_match"))

        dao.clearExpired(nowMs - 48L * 3600_000L)
        assertNull(dao.getCacheByKey("city_meru_ecmwf"))
        assertNotNull(dao.getCacheByKey("city_meru_arome_hd"))
    }

    @Test
    fun weatherRepository_offlineFallbackReturnsRoomCacheInHealthyContext() = runTest {
        val freshPastMs = System.currentTimeMillis() - 10_000L
        dao.insertOrUpdate(
            WeatherCacheEntity(
                cacheKey = "city_meru_arome_hd",
                cityId = "city_meru",
                sourceId = WeatherSource.AROME_HD.id,
                cityName = "Méru",
                forecastJson = minimalForecastJson(16.2),
                probJson = null,
                aqiJson = null,
                fetchedAtTimestamp = freshPastMs
            )
        )
        val failingApi = object : OpenMeteoApi {
            override suspend fun getMeteoFranceForecast(
                latitude: Double, longitude: Double, current: String, hourly: String,
                daily: String, timezone: String, forecastHours: Int?, pastHours: Int?,
                elevation: Double?, cacheControl: String?
            ): ForecastResponseDto = throw IOException("Network unreachable")

            override suspend fun getForecast(
                latitude: Double, longitude: Double, current: String, minutely15: String?,
                forecastMinutely15: Int?, hourly: String, daily: String, timezone: String,
                models: String?, forecastHours: Int?, pastHours: Int?, elevation: Double?,
                cacheControl: String?
            ): ForecastResponseDto = throw IOException("Network unreachable")

            override suspend fun getPlateauProbe(
                latitude: Double, longitude: Double, elevation: Double?, models: String?,
                current: String, timezone: String, cacheControl: String?
            ): ForecastResponseDto = throw IOException("Network unreachable")
        }

        val repo = WeatherRepository(weatherApiOverride = failingApi, cacheDao = dao)
        val report = repo.getWeatherForLocation(CityLocation.MERU, WeatherSource.AROME_HD, forceRefresh = true)
        assertTrue(report.isFromCache)
        assertEquals(16.2, report.current.temperature, 0.01)
    }

    @Test
    fun locationServiceHelper_coarseOnlyAcceptsUpTo10000mButFineRejectsOver2000m() {
        val nowMs = 1_800_000_000_000L
        assertFalse(
            LocationServiceHelper.isFreshReliableLocation(
                latitude = 49.2353, longitude = 2.1353,
                timeMs = nowMs - 10_000L, hasAccuracy = true, accuracyMeters = 5_000f,
                nowMs = nowMs, coarseOnly = false
            )
        )
        assertTrue(
            LocationServiceHelper.isFreshReliableLocation(
                latitude = 49.2353, longitude = 2.1353,
                timeMs = nowMs - 10_000L, hasAccuracy = true, accuracyMeters = 5_000f,
                nowMs = nowMs, coarseOnly = true
            )
        )
        assertFalse(
            LocationServiceHelper.isFreshReliableLocation(
                latitude = 49.2353, longitude = 2.1353,
                timeMs = nowMs - 10_000L, hasAccuracy = true, accuracyMeters = 12_000f,
                nowMs = nowMs, coarseOnly = true
            )
        )
    }

    @Test
    fun borderCountryGps_withoutCountryCode_notClassifiedAsFrance() {
        val borderUnknownGps = CityLocation(
            id = "city_gps",
            name = "Ma position",
            postalCode = "67000",
            department = "",
            region = "",
            latitude = 48.57,
            longitude = 7.80,
            isGps = true,
            isDefault = false,
            countryCode = ""
        )
        assertFalse(WeatherReportAssembler.isMetropolitanFrance(borderUnknownGps))
        assertNull(MeteoFranceVigilanceService.resolveDepartmentCode(borderUnknownGps))

        val confirmedFrenchGps = borderUnknownGps.copy(countryCode = "FR")
        assertTrue(WeatherReportAssembler.isMetropolitanFrance(confirmedFrenchGps))
        assertEquals("67", MeteoFranceVigilanceService.resolveDepartmentCode(confirmedFrenchGps))
    }

    @Test
    fun appUpdateChecker_sanitizeApkDownloadUrl_strictlyGithubReleaseApkNoQuery() {
        val valid = "https://github.com/Amine2772/Meteo/releases/download/v4.7.0/MeteoMeru-v4.7.0.apk"
        assertEquals(valid, AppUpdateChecker.sanitizeApkDownloadUrl(valid))

        assertNull(AppUpdateChecker.sanitizeApkDownloadUrl("https://objects.githubusercontent.com/assets/Meteo.apk"))
        assertNull(AppUpdateChecker.sanitizeApkDownloadUrl("https://release-assets.githubusercontent.com/assets/Meteo.apk"))
        assertNull(AppUpdateChecker.sanitizeApkDownloadUrl("$valid?token=abc"))
        assertNull(AppUpdateChecker.sanitizeApkDownloadUrl("$valid#frag"))
        assertNull(AppUpdateChecker.sanitizeApkDownloadUrl("https://github.com/Amine2772/Meteo/releases/download/v4.7.0/notes.txt"))
        assertNull(AppUpdateChecker.sanitizeApkDownloadUrl("https://github.com/OtherUser/Meteo/releases/download/v4.7.0/app.apk"))
    }

    @Test
    fun vigilanceService_imperialUnitsFormattedInPhysicalAlerts() {
        val imperialUnits = WeatherUnits(
            temperature = TemperatureUnit.FAHRENHEIT,
            windSpeed = WindSpeedUnit.MPH,
            pressure = PressureUnit.MMHG
        )
        val current = CurrentConditions(
            temperature = 38.0,
            apparentTemperature = 41.0,
            humidity = 40,
            windSpeed = 40.0,
            windGusts = 125.0,
            windDirection = 270,
            precipitation = 0.0,
            weatherCode = 0,
            surfacePressure = 990.0,
            isDay = true,
            timeFormatted = "14:00",
            dewPoint = 20.0,
            visibilityMeters = 10000.0
        )
        val hourly = listOf(
            HourlyForecast(
                timeFormatted = "2026-12-25T14:00",
                hourLabel = "14h",
                temperature = 38.0,
                precipitationProbability = 0,
                precipitationAmount = 0.0,
                weatherCode = 0,
                windSpeed = 40.0,
                windGusts = 125.0,
                humidity = 40,
                isDay = true,
                surfacePressure = 990.0
            )
        )
        val alerts = MeteoFranceVigilanceService.evaluateOfficialAndPhysicalAlertsSync(
            location = CityLocation.MERU,
            current = current,
            hourly = hourly,
            aqi = AirQuality.unavailable(),
            remoteOfficialAlerts = emptyList(),
            units = imperialUnits
        )
        val windAlert = alerts.first { it.id == "mf_vent_rouge" }
        assertTrue("Expected mph in wind alert: ${windAlert.description}", windAlert.description.contains("mph"))
        assertTrue("Expected mmHg in wind alert: ${windAlert.description}", windAlert.description.contains("mmHg"))
        assertFalse("Unexpected km/h in wind alert: ${windAlert.description}", windAlert.description.contains("km/h"))
        assertEquals(VigilanceLevel.ROUGE, windAlert.level)

        val heatAlert = alerts.first { it.id == "mf_canicule" }
        assertTrue("Expected °F in heat alert: ${heatAlert.description}", heatAlert.description.contains("°F"))
        assertFalse("Unexpected °C in heat alert: ${heatAlert.description}", heatAlert.description.contains("°C"))
    }

    @Test
    fun climateArchiveSummary_independentRainAndSunDayCountsDefaultCompat() {
        val compat = ClimateArchiveSummary(
            dayMonthLabel = "25 déc.",
            recordHighTemp = 12.0,
            recordHighYear = 2026,
            recordLowTemp = -1.0,
            recordLowYear = 2026,
            monthName = "décembre",
            monthRainAccumulatedMm = 40.0,
            monthRainNormalMm = 67.0,
            monthSunshineAccumulatedHours = 20.0,
            monthSunshineNormalHours = 56.0,
            observedDaysCount = 18
        )
        assertEquals(18, compat.observedRainDaysCount)
        assertEquals(18, compat.observedSunDaysCount)

        val independent = compat.copy(observedRainDaysCount = 20, observedSunDaysCount = 12)
        assertEquals(20, independent.observedRainDaysCount)
        assertEquals(12, independent.observedSunDaysCount)
    }

    @Test
    fun lightPollutionAtlas_404IsIsolatedPerYearAndTileAndClearedOnReset() {
        LightPollutionAtlasService.markYearTileNotFoundForTest(2026, 37, 23)
        assertTrue(LightPollutionAtlasService.isYearTileMarkedNotFound(2026, 37, 23))
        assertFalse(LightPollutionAtlasService.isYearTileMarkedNotFound(2026, 38, 23))
        assertFalse(LightPollutionAtlasService.isYearTileMarkedNotFound(2025, 37, 23))

        LightPollutionAtlasService.clearMemoryCache()
        assertFalse(LightPollutionAtlasService.isYearTileMarkedNotFound(2026, 37, 23))
    }

    @Test
    fun weatherShareHelper_purgeStaleSharedFilesDeletesOnlyOldFiles() {
        val dir = File(context.cacheDir, "shared_weather").apply { mkdirs() }
        val stale = File(dir, "meteo_stale.png").apply {
            writeText("old")
            setLastModified(System.currentTimeMillis() - 2L * 3600_000L)
        }
        val fresh = File(dir, "meteo_fresh.png").apply {
            writeText("new")
            setLastModified(System.currentTimeMillis() - 60_000L)
        }
        WeatherShareHelper.purgeStaleSharedFiles(context)
        assertFalse(stale.exists())
        assertTrue(fresh.exists())
        fresh.delete()
    }
}
