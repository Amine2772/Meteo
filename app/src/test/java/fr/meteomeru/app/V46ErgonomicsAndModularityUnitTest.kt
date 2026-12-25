package fr.meteomeru.app

import fr.meteomeru.app.data.model.AppVersionInfo
import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.data.model.CurrentConditions
import fr.meteomeru.app.data.model.HourlyForecast
import fr.meteomeru.app.data.model.SpaceWeatherInfo
import fr.meteomeru.app.ui.components.NightSkyAstronomyEngine
import fr.meteomeru.app.ui.components.computeThermalInversionTelemetry
import fr.meteomeru.app.ui.screens.CityPagerScrollCoordinator
import fr.meteomeru.app.ui.screens.DashboardSectionLayout
import fr.meteomeru.app.util.AppLanguage
import fr.meteomeru.app.util.AppStrings
import fr.meteomeru.app.util.DashboardModulesConfig
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class V46ErgonomicsAndModularityUnitTest {

    private lateinit var prevLang: AppLanguage

    @Before
    fun setUp() {
        prevLang = AppStrings.currentLanguage
        AppStrings.currentLanguage = AppLanguage.FRENCH
    }

    @After
    fun tearDown() {
        AppStrings.currentLanguage = prevLang
    }

    @Test
    fun dashboardModulesPresets_essentialAndAllStayAlignedWithSectionLayout() {
        val essential = DashboardModulesConfig.ESSENTIAL
        val all = DashboardModulesConfig.ALL
        assertNotEquals(essential, all)
        assertTrue(essential.showRainNextHour)
        assertTrue(essential.showRadar)
        assertFalse(essential.showClimateArchive)
        assertFalse(essential.showAstroSpace)
        assertFalse(essential.showPollen)

        val essentialLayout = DashboardSectionLayout.compute(
            hasGpsBanner = false,
            showOfflineCacheBanner = false,
            isWideLayout = false,
            isNightLayout = false,
            hasRainNextHour = false,
            hasClimateArchive = true,
            modules = essential
        )
        assertEquals(3, essentialLayout.maxSectionIndex)
        assertEquals(null, essentialLayout.section4Index)

        val allLayout = DashboardSectionLayout.compute(
            hasGpsBanner = false,
            showOfflineCacheBanner = false,
            isWideLayout = false,
            isNightLayout = false,
            hasRainNextHour = false,
            hasClimateArchive = true,
            modules = all
        )
        assertEquals(4, allLayout.maxSectionIndex)
        assertTrue(allLayout.totalItemCount > essentialLayout.totalItemCount)
    }

    @Test
    fun proseTerminology_adaptsInSimpleAndExpertModes() {
        val overcastCurrent = CurrentConditions(
            temperature = 10.0,
            apparentTemperature = 8.0,
            humidity = 75,
            windSpeed = 14.0,
            windGusts = 22.0,
            windDirection = 220,
            precipitation = 0.0,
            weatherCode = 3,
            surfacePressure = 1014.0,
            isDay = false,
            timeFormatted = "2026-12-25T22:00",
            dewPoint = 5.5
        )
        val overcastHourly = List(8) { idx ->
            val hour = (22 + idx) % 24
            HourlyForecast(
                timeFormatted = "2026-12-25T${String.format("%02d", hour)}:00",
                hourLabel = "${String.format("%02d", hour)}h",
                temperature = 9.0,
                precipitationProbability = 10,
                precipitationAmount = 0.0,
                weatherCode = 3,
                windSpeed = 14.0,
                windGusts = 22.0,
                humidity = 78,
                isDay = false,
                cloudCoverPercent = 95,
                cloudCoverLowPercent = 90,
                cloudCoverMidPercent = 60,
                cloudCoverHighPercent = 40
            )
        }

        val simpleNight = NightSkyAstronomyEngine.analyzeTonight(
            current = overcastCurrent,
            hourly = overcastHourly,
            city = CityLocation.MERU,
            spaceWeather = SpaceWeatherInfo.unavailable(),
            isExpert = false
        )
        val expertNight = NightSkyAstronomyEngine.analyzeTonight(
            current = overcastCurrent,
            hourly = overcastHourly,
            city = CityLocation.MERU,
            spaceWeather = SpaceWeatherInfo.unavailable(),
            isExpert = true
        )
        assertTrue(simpleNight.milkyWay.detail.contains("nuages"))
        assertFalse(simpleNight.milkyWay.detail.contains("nébulosité"))
        assertTrue(expertNight.milkyWay.detail.contains("nébulosité nocturne"))

        val simpleInversion = computeThermalInversionTelemetry(
            current = overcastCurrent,
            hourly = overcastHourly,
            city = CityLocation("city_paris", "Paris", "75000", "Paris (75)", "Île-de-France", 48.8566, 2.3522, countryCode = "FR"),
            isExpert = false
        )
        val expertInversion = computeThermalInversionTelemetry(
            current = overcastCurrent,
            hourly = overcastHourly,
            city = CityLocation("city_paris", "Paris", "75000", "Paris (75)", "Île-de-France", 48.8566, 2.3522, countryCode = "FR"),
            isExpert = true
        )
        assertFalse(simpleInversion.detailExplanation.contains("point de rosée"))
        assertTrue(expertInversion.detailExplanation.contains("point de rosée"))
    }

    @Test
    fun appVersionInfo_structuralInvariantsHoldForV460() {
        assertEquals(BuildConfig.VERSION_NAME, AppVersionInfo.currentVersionName)
        assertEquals(BuildConfig.VERSION_CODE, AppVersionInfo.currentVersionCode)

        val releases = AppVersionInfo.releaseHistory
        val expectedCount = BuildConfig.VERSION_CODE
        assertEquals(expectedCount, releases.size)
        assertEquals(AppVersionInfo.currentVersionName, releases.first().version)
        assertEquals(AppVersionInfo.currentVersionCode, releases.first().buildNumber)
        assertEquals((expectedCount downTo 1).toList(), releases.map { it.buildNumber })
        assertEquals(releases.size, releases.map { it.version }.toSet().size)
        assertEquals(51, releases.first { it.version == "4.6.0" }.buildNumber)
        assertTrue(releases.all { !it.titleEn.isNullOrBlank() && !it.changesEn.isNullOrEmpty() })
    }

    @Test
    fun cityPagerScrollCoordinator_ignoresSupersededCompletions() {
        val coordinator = CityPagerScrollCoordinator()
        val req1 = coordinator.beginRequest(2)
        val req2 = coordinator.beginRequest(4)
        assertFalse(coordinator.completeIfCurrent(req1))
        assertTrue(coordinator.isProgrammaticScroll)
        assertEquals(4, coordinator.latestTargetIndex)
        assertTrue(coordinator.completeIfCurrent(req2))
        assertFalse(coordinator.isProgrammaticScroll)
    }
}
