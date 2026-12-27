package fr.meteomeru.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import fr.meteomeru.app.data.model.AirQuality
import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.data.model.CurrentConditions
import fr.meteomeru.app.data.model.DailyForecast
import fr.meteomeru.app.data.model.HourlyForecast
import fr.meteomeru.app.data.model.MeruWeatherReport
import fr.meteomeru.app.data.model.SpaceWeatherInfo
import fr.meteomeru.app.data.model.VigilanceLevel
import fr.meteomeru.app.data.model.WeatherAlert
import fr.meteomeru.app.util.AppLanguage
import fr.meteomeru.app.util.AppStrings
import fr.meteomeru.app.util.ShareCardTemplate
import fr.meteomeru.app.util.WeatherPreferencesManager
import fr.meteomeru.app.util.WeatherShareHelper
import fr.meteomeru.app.util.WeatherTerminologyMode
import fr.meteomeru.app.util.WeatherUnits
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class ShareStudioV5UnitTest {

    private var prevLang: AppLanguage = AppLanguage.FRENCH

    @Before
    fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        prevLang = AppStrings.currentLanguage
        WeatherPreferencesManager.init(ctx)
        WeatherPreferencesManager.setAppLanguage(ctx, AppLanguage.FRENCH)
        AppStrings.currentLanguage = AppLanguage.FRENCH
    }

    @After
    fun tearDown() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        WeatherPreferencesManager.setAppLanguage(ctx, prevLang)
        AppStrings.currentLanguage = prevLang
    }

    private fun testCity(id: String = "meru_60110"): CityLocation = CityLocation(
        id = id,
        name = "Méru",
        postalCode = "60110",
        department = "Oise (60)",
        region = "Hauts-de-France",
        latitude = 49.2372,
        longitude = 2.1350
    )

    private fun sampleReport(
        weatherCode: Int = 1,
        isDay: Boolean = true,
        timeFormatted: String = "14:00",
        kpIndex: Double = 2.3,
        vigilance: VigilanceLevel = VigilanceLevel.VERT
    ): MeruWeatherReport {
        val hourly = (0..10).map { offset ->
            HourlyForecast(
                timeFormatted = "${(14 + offset) % 24}:00",
                hourLabel = "${(14 + offset) % 24}h",
                temperature = 14.0 - offset * 0.4,
                precipitationProbability = if (weatherCode in 51..67) 70 else 10,
                precipitationAmount = if (weatherCode in 51..67) 1.5 else 0.0,
                weatherCode = weatherCode,
                windSpeed = 14.0,
                windGusts = 26.0,
                humidity = 68,
                isDay = isDay && offset < 5,
                cloudCoverPercent = if (weatherCode == 0) 10 else 65
            )
        }
        val daily = listOf(
            DailyForecast(
                dateLabel = "Aujourd'hui",
                dayOfWeek = "Lun",
                tempMax = 18.0,
                tempMin = 8.0,
                precipitationProbability = 20,
                precipitationSum = 0.0,
                windSpeedMax = 18.0,
                windGustsMax = 30.0,
                weatherCode = weatherCode,
                sunrise = "06:42",
                sunset = "20:18",
                uvIndexMax = 4.5
            )
        )
        return MeruWeatherReport(
            cityName = "Méru",
            department = "Oise (60)",
            lastUpdated = timeFormatted,
            current = CurrentConditions(
                temperature = 15.2,
                apparentTemperature = 14.5,
                humidity = 62,
                windSpeed = 14.0,
                windGusts = 28.0,
                windDirection = 220,
                precipitation = if (weatherCode in 51..67) 2.4 else 0.0,
                weatherCode = weatherCode,
                surfacePressure = 1016.0,
                isDay = isDay,
                timeFormatted = timeFormatted,
                dewPoint = 8.1
            ),
            hourly = hourly,
            daily = daily,
            airQuality = AirQuality.fromEaqi(
                eaqi = 24,
                pm25 = 6.0,
                pm10 = 12.0,
                no2 = 10.0,
                o3 = 48.0,
                so2 = 1.0,
                uv = 3.5,
                isAvailable = true,
                isUvAvailable = true
            ),
            alerts = if (vigilance != VigilanceLevel.VERT) {
                listOf(
                    WeatherAlert(
                        id = "alert_1",
                        level = vigilance,
                        phenomenon = "Vent violent",
                        description = "Rafales soutenues",
                        timeSpan = "14h - 20h",
                        recommendations = listOf("Prudence")
                    )
                )
            } else emptyList(),
            generalVigilance = vigilance,
            spaceWeather = SpaceWeatherInfo(
                kpIndex = kpIndex,
                kpMax24h = kpIndex + 0.5,
                solarWindSpeedKms = if (kpIndex >= 5.0) 610 else 380,
                isLiveData = true
            )
        )
    }

    @Test
    fun templates_haveExactTargetDimensionsAndLocalizedLabels() {
        assertEquals(1080, ShareCardTemplate.STORY_9_16.width)
        assertEquals(1920, ShareCardTemplate.STORY_9_16.height)
        assertEquals(1080, ShareCardTemplate.COMPACT_CARD.width)
        assertEquals(1200, ShareCardTemplate.COMPACT_CARD.height)
        assertEquals(1080, ShareCardTemplate.NIGHT_ASTRO.width)
        assertEquals(1440, ShareCardTemplate.NIGHT_ASTRO.height)

        AppStrings.currentLanguage = AppLanguage.FRENCH
        assertEquals("Story 9:16", ShareCardTemplate.STORY_9_16.localizedLabel())
        assertEquals("Carte compacte", ShareCardTemplate.COMPACT_CARD.localizedLabel())
        assertEquals("Nuit & Astro", ShareCardTemplate.NIGHT_ASTRO.localizedLabel())

        AppStrings.currentLanguage = AppLanguage.ENGLISH
        assertEquals("Story 9:16", ShareCardTemplate.STORY_9_16.localizedLabel())
        assertEquals("Compact Card", ShareCardTemplate.COMPACT_CARD.localizedLabel())
        assertEquals("Night & Astro", ShareCardTemplate.NIGHT_ASTRO.localizedLabel())
    }

    @Test
    fun renderWeatherCardBitmap_allTemplatesHaveExactDimensions() {
        val city = testCity()
        val report = sampleReport(vigilance = VigilanceLevel.JAUNE)
        val units = WeatherUnits()

        ShareCardTemplate.entries.forEach { tpl ->
            val bitmap = WeatherShareHelper.renderWeatherCardBitmap(
                city = city,
                report = report,
                units = units,
                terminologyMode = WeatherTerminologyMode.SIMPLE,
                template = tpl
            )
            try {
                assertEquals("Width mismatch for $tpl", tpl.width, bitmap.width)
                assertEquals("Height mismatch for $tpl", tpl.height, bitmap.height)
                assertFalse("Bitmap must not be recycled for $tpl", bitmap.isRecycled)
            } finally {
                bitmap.recycle()
            }
        }
    }

    @Test
    fun renderWeatherPreviewBitmap_handlesAllWeatherMoodsWithoutCrash() {
        val city = testCity()
        val units = WeatherUnits()
        val scenarios = listOf(
            sampleReport(weatherCode = 0, isDay = true, timeFormatted = "13:00") to ShareCardTemplate.STORY_9_16,
            sampleReport(weatherCode = 1, isDay = true, timeFormatted = "19:15") to ShareCardTemplate.COMPACT_CARD, // golden hour
            sampleReport(weatherCode = 63, isDay = true, timeFormatted = "11:00") to ShareCardTemplate.STORY_9_16, // rain
            sampleReport(weatherCode = 73, isDay = true, timeFormatted = "09:00") to ShareCardTemplate.COMPACT_CARD, // snow
            sampleReport(weatherCode = 95, isDay = false, timeFormatted = "22:00") to ShareCardTemplate.COMPACT_CARD, // storm
            sampleReport(weatherCode = 0, isDay = false, timeFormatted = "23:30", kpIndex = 2.1) to ShareCardTemplate.NIGHT_ASTRO,
            sampleReport(weatherCode = 0, isDay = false, timeFormatted = "00:30", kpIndex = 6.2) to ShareCardTemplate.NIGHT_ASTRO // aurora
        )

        scenarios.forEach { (report, template) ->
            val preview = WeatherShareHelper.renderWeatherPreviewBitmap(
                city = city,
                report = report,
                units = units,
                terminologyMode = WeatherTerminologyMode.EXPERT,
                template = template,
                previewScale = 0.25f
            )
            try {
                assertEquals((template.width * 0.25f).toInt(), preview.width)
                assertEquals((template.height * 0.25f).toInt(), preview.height)
                assertTrue("Preview bitmap must have positive byte count", preview.byteCount > 0)
            } finally {
                preview.recycle()
            }
        }
    }

    @Test
    fun nightSkyQualitySummary_respectsSimpleVsExpertParityFrAndEn() {
        AppStrings.currentLanguage = AppLanguage.FRENCH
        val (frSimpleRating, frSimpleDetail) = WeatherShareHelper.formatNightSkyQualitySummary(
            avgCloudPercent = 15,
            moonIllumination = 20,
            terminologyMode = WeatherTerminologyMode.SIMPLE
        )
        assertTrue(frSimpleRating.isNotBlank())
        assertFalse("Simple FR must not leak Bortle jargon", frSimpleDetail.contains("Bortle", ignoreCase = true))
        assertFalse("Simple FR must not leak SQM jargon", frSimpleDetail.contains("SQM", ignoreCase = true))

        val (_, frExpertDetail) = WeatherShareHelper.formatNightSkyQualitySummary(
            avgCloudPercent = 15,
            moonIllumination = 20,
            terminologyMode = WeatherTerminologyMode.EXPERT
        )
        assertTrue("Expert FR should include Bortle", frExpertDetail.contains("Bortle", ignoreCase = true))
        assertTrue("Expert FR should include SQM", frExpertDetail.contains("SQM", ignoreCase = true))

        AppStrings.currentLanguage = AppLanguage.ENGLISH
        val (_, enSimpleDetail) = WeatherShareHelper.formatNightSkyQualitySummary(
            avgCloudPercent = 45,
            moonIllumination = 80,
            terminologyMode = WeatherTerminologyMode.SIMPLE
        )
        assertFalse("Simple EN must not leak Bortle jargon", enSimpleDetail.contains("Bortle", ignoreCase = true))
        assertFalse("Simple EN must not leak SQM jargon", enSimpleDetail.contains("SQM", ignoreCase = true))

        val (_, enExpertDetail) = WeatherShareHelper.formatNightSkyQualitySummary(
            avgCloudPercent = 45,
            moonIllumination = 80,
            terminologyMode = WeatherTerminologyMode.EXPERT
        )
        assertTrue("Expert EN should include Bortle", enExpertDetail.contains("Bortle", ignoreCase = true))
        assertTrue("Expert EN should include SQM", enExpertDetail.contains("SQM", ignoreCase = true))
    }

    @Test
    fun shareWeatherCard_sanitizesFilenameWithTemplateParam() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val shareDir = File(ctx.cacheDir, "shared_weather").apply { mkdirs() }
        shareDir.listFiles()?.forEach { it.delete() }

        val hostileCity = testCity(id = "../../etc/passwd;drop table")
        val report = sampleReport(kpIndex = 5.6, isDay = false, timeFormatted = "23:00")

        runBlocking {
            WeatherShareHelper.shareWeatherCard(
                context = ctx,
                city = hostileCity,
                report = report,
                units = WeatherUnits(),
                terminologyMode = WeatherTerminologyMode.SIMPLE,
                template = ShareCardTemplate.NIGHT_ASTRO
            )
        }

        val generated = shareDir.listFiles().orEmpty()
        assertTrue("Expected generated PNG file", generated.isNotEmpty())
        generated.forEach { file ->
            assertFalse("Filename must not contain '..'", file.name.contains(".."))
            assertTrue("Must remain inside shared_weather", file.canonicalPath.startsWith(shareDir.canonicalPath))
            assertTrue("Must be PNG", file.name.endsWith(".png"))
            assertTrue("Must be non-empty", file.length() > 0L)
        }
    }
}
