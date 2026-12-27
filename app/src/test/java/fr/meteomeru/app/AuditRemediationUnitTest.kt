package fr.meteomeru.app

import fr.meteomeru.app.data.api.LightPollutionAtlasService
import fr.meteomeru.app.data.api.MeteoFranceVigilanceService
import fr.meteomeru.app.data.api.NetworkClient
import fr.meteomeru.app.data.api.VigilanceCapParser
import fr.meteomeru.app.data.model.VigilanceLevel
import fr.meteomeru.app.data.model.WeatherAlert
import fr.meteomeru.app.data.repository.WeatherRepository
import fr.meteomeru.app.util.AppUpdateChecker
import fr.meteomeru.app.util.runSuspendCatching
import kotlinx.coroutines.CancellationException
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class AuditRemediationUnitTest {

    @Test
    fun appUpdateChecker_sanitizeReleaseUrl_rejectsUntrustedAndNonHttps() {
        assertEquals(
            AppUpdateChecker.DEFAULT_RELEASES_PAGE_URL,
            AppUpdateChecker.sanitizeReleaseUrl("intent://evil.example/#Intent;end")
        )
        assertEquals(
            AppUpdateChecker.DEFAULT_RELEASES_PAGE_URL,
            AppUpdateChecker.sanitizeReleaseUrl("http://github.com/Amine2772/Meteo/releases/tag/v3.9.2")
        )
        assertEquals(
            AppUpdateChecker.DEFAULT_RELEASES_PAGE_URL,
            AppUpdateChecker.sanitizeReleaseUrl("https://evil.example/Amine2772/Meteo/releases/tag/v3.9.2")
        )
        assertEquals(
            AppUpdateChecker.DEFAULT_RELEASES_PAGE_URL,
            AppUpdateChecker.sanitizeReleaseUrl("https://user:pass@github.com/Amine2772/Meteo/releases/tag/v3.9.2")
        )
        assertEquals(
            "https://github.com/Amine2772/Meteo/releases/tag/v3.9.2",
            AppUpdateChecker.sanitizeReleaseUrl("https://github.com/Amine2772/Meteo/releases/tag/v3.9.2")
        )
    }

    @Test
    fun appUpdateChecker_sanitizeApkDownloadUrl_enforcesGitHubHosts() {
        assertNull(AppUpdateChecker.sanitizeApkDownloadUrl("https://attacker.com/app.apk"))
        assertNull(AppUpdateChecker.sanitizeApkDownloadUrl("https://github.com/other/repo/releases/download/v1/app.apk"))
        assertNull(AppUpdateChecker.sanitizeApkDownloadUrl("http://github.com/Amine2772/Meteo/releases/download/v3.9.2/Meteo.apk"))
        assertNotNull(
            AppUpdateChecker.sanitizeApkDownloadUrl("https://github.com/Amine2772/Meteo/releases/download/v3.9.2/MeteoMeru-v3.9.2.apk")
        )
        assertNull(
            AppUpdateChecker.sanitizeApkDownloadUrl("https://objects.githubusercontent.com/github-production-release-asset-123/Meteo.apk")
        )
        assertNull(
            AppUpdateChecker.sanitizeApkDownloadUrl("https://release-assets.githubusercontent.com/assets/Meteo.apk")
        )
        assertNull(
            AppUpdateChecker.sanitizeApkDownloadUrl("https://github.com/Amine2772/Meteo/releases/download/v3.9.2/MeteoMeru-v3.9.2.apk?token=evil")
        )
    }

    @Test
    fun appUpdateChecker_semVer_handlesBuildMetadataAndRejectsPrerelease() {
        assertEquals(Triple(3, 9, 2), AppUpdateChecker.parseSemVer("v3.9.2+35"))
        assertFalse(AppUpdateChecker.isNewerVersion("v3.10.0-rc1", "3.9.1"))
        assertTrue(AppUpdateChecker.isNewerVersion("v3.10.0", "3.9.1"))
        assertFalse(AppUpdateChecker.isNewerVersion("v3.9.1+34", "3.9.1"))
        assertNull(AppUpdateChecker.parseSemVer("1.2.3.4"))
    }

    @Test
    fun runSuspendCatching_rethrowsCancellationAndCatchesOtherErrors() {
        try {
            runSuspendCatching { throw CancellationException("cancelled") }
            fail("Expected CancellationException to be rethrown")
        } catch (_: CancellationException) {
            // Expected
        }

        val failure = runSuspendCatching { throw IllegalStateException("boom") }
        assertTrue(failure.isFailure)
        assertTrue(failure.exceptionOrNull() is IllegalStateException)
    }

    @Test
    fun vigilance_officialLevelIgnoresUnofficialLocalThresholds() {
        val alerts = listOf(
            WeatherAlert(
                id = "mf_jaune",
                level = VigilanceLevel.JAUNE,
                phenomenon = "Vent violent",
                description = "Vigilance Jaune Météo-France",
                timeSpan = "Aujourd'hui",
                recommendations = emptyList(),
                sourceLabel = "Météo-France Vigilance Officielle (60)"
            ),
            WeatherAlert(
                id = "local_orange",
                level = VigilanceLevel.ORANGE,
                phenomenon = "Vent violent",
                description = "Rafales locales",
                timeSpan = "Aujourd'hui",
                recommendations = emptyList(),
                sourceLabel = "Analyse seuils locaux (Open-Meteo)"
            )
        )
        assertEquals(VigilanceLevel.JAUNE, MeteoFranceVigilanceService.computeOfficialVigilanceLevel(alerts))
    }

    @Test
    fun weatherRepository_harmonizeWeatherCode_protectsCriticalAndEmitsSnowBelowFreezing() {
        val repo = WeatherRepository()
        // Freezing rain (66), snow (71), thunderstorm (95) must NEVER be downgraded to WMO 3
        assertEquals(66, repo.harmonizeWeatherCodeWithRain(rawCode = 66, precipMm = 0.0, probPercent = 0, hasProbData = true, temperatureC = -1.0))
        assertEquals(71, repo.harmonizeWeatherCodeWithRain(rawCode = 71, precipMm = 0.0, probPercent = 0, hasProbData = true, temperatureC = -2.0))
        assertEquals(95, repo.harmonizeWeatherCodeWithRain(rawCode = 95, precipMm = 0.0, probPercent = 0, hasProbData = true, temperatureC = 22.0))

        // ECMWF without PoP must NOT downgrade light rain (61) based on prob = 0
        assertEquals(61, repo.harmonizeWeatherCodeWithRain(rawCode = 61, precipMm = 0.0, probPercent = 0, hasProbData = false, temperatureC = 8.0))

        // Sub-zero precipitation promotes cloudy (3) to snow (71/73), not rain (61/63)
        assertEquals(71, repo.harmonizeWeatherCodeWithRain(rawCode = 3, precipMm = 0.4, probPercent = 70, hasProbData = true, temperatureC = -1.0))
        assertEquals(73, repo.harmonizeWeatherCodeWithRain(rawCode = 3, precipMm = 2.0, probPercent = 80, hasProbData = true, temperatureC = -2.0))
        assertEquals(61, repo.harmonizeWeatherCodeWithRain(rawCode = 3, precipMm = 0.4, probPercent = 70, hasProbData = true, temperatureC = 6.0))
    }

    @Test
    fun vigilanceCapParser_xxeDoctypeAndEntityRejectedFailClosed() {
        val xxeDoctype = """
            <?xml version="1.0" encoding="UTF-8"?>
            <!DOCTYPE feed [ <!ENTITY xxe SYSTEM "file:///etc/passwd"> ]>
            <feed><entry><title>Orange Wind</title><areaDesc>Oise</areaDesc></entry></feed>
        """.trimIndent()
        val xxeLowerEntity = """
            <?xml version="1.0"?>
            <!entity boom "lol">
            <feed><entry><title>Red Wind</title><areaDesc>Oise</areaDesc></entry></feed>
        """.trimIndent()
        val xxeSpacedDoctype = "<!   DoCtYpE foo><feed/>"

        assertTrue(VigilanceCapParser.containsForbiddenXmlDeclarations(xxeDoctype))
        assertTrue(VigilanceCapParser.containsForbiddenXmlDeclarations(xxeLowerEntity))
        assertTrue(VigilanceCapParser.containsForbiddenXmlDeclarations(xxeSpacedDoctype))
        assertFalse(VigilanceCapParser.containsForbiddenXmlDeclarations("<feed><entry><title>OK</title></entry></feed>"))

        assertTrue(
            VigilanceCapParser.parseMeteoAlarmFranceAtomXml(
                xml = xxeDoctype,
                deptCode = "60",
                deptName = "Oise",
                cityName = "Méru"
            ).isEmpty()
        )
        assertTrue(
            VigilanceCapParser.parseMeteoAlarmFranceAtomXml(
                xml = xxeLowerEntity,
                deptCode = "60",
                deptName = "Oise",
                cityName = "Méru"
            ).isEmpty()
        )
    }

    @Test
    fun appUpdateChecker_enforcesTagPathSegmentsEncodedSlashesAndNoQueryOrFragment() {
        val validUrl = "https://github.com/Amine2772/Meteo/releases/download/v4.9.7/MeteoMeru-v4.9.7.apk"
        assertEquals(validUrl, AppUpdateChecker.sanitizeApkDownloadUrl(validUrl, expectedTag = "v4.9.7"))
        assertEquals(validUrl, AppUpdateChecker.sanitizeApkDownloadUrl(validUrl, expectedTag = null))

        // Tag mismatch rejected
        assertNull(AppUpdateChecker.sanitizeApkDownloadUrl(validUrl, expectedTag = "v4.9.8"))

        // Wrong path segment count (5 or 7) rejected
        assertNull(AppUpdateChecker.sanitizeApkDownloadUrl("https://github.com/Amine2772/Meteo/releases/download/Meteo.apk"))
        assertNull(AppUpdateChecker.sanitizeApkDownloadUrl("https://github.com/Amine2772/Meteo/releases/download/v4.9.7/extra/Meteo.apk"))

        // Encoded slashes / backslashes rejected (case-insensitive)
        assertNull(AppUpdateChecker.sanitizeApkDownloadUrl("https://github.com/Amine2772/Meteo/releases/download/v4.9.7%2f..%2fother/Meteo.apk"))
        assertNull(AppUpdateChecker.sanitizeApkDownloadUrl("https://github.com/Amine2772/Meteo/releases/download/v4.9.7/evil%2Fapp.apk"))
        assertNull(AppUpdateChecker.sanitizeApkDownloadUrl("https://github.com/Amine2772/Meteo/releases/download/v4.9.7/evil%5Capp.apk"))
        assertNull(AppUpdateChecker.sanitizeApkDownloadUrl("https://github.com/Amine2772/Meteo/releases/download/v4.9.7/evil%5capp.apk"))

        // Filename regex ^[A-Za-z0-9._-]+\.apk$ enforced
        assertNull(AppUpdateChecker.sanitizeApkDownloadUrl("https://github.com/Amine2772/Meteo/releases/download/v4.9.7/Meteo%20App.apk"))
        assertNull(AppUpdateChecker.sanitizeApkDownloadUrl("https://github.com/Amine2772/Meteo/releases/download/v4.9.7/Meteo.APK"))
        assertNull(AppUpdateChecker.sanitizeApkDownloadUrl("https://github.com/Amine2772/Meteo/releases/download/v4.9.7/..apk"))

        // sanitizeReleaseUrl rejects query and fragment
        assertEquals(
            AppUpdateChecker.DEFAULT_RELEASES_PAGE_URL,
            AppUpdateChecker.sanitizeReleaseUrl("https://github.com/Amine2772/Meteo/releases/tag/v4.9.7?ref=evil")
        )
        assertEquals(
            AppUpdateChecker.DEFAULT_RELEASES_PAGE_URL,
            AppUpdateChecker.sanitizeReleaseUrl("https://github.com/Amine2772/Meteo/releases/tag/v4.9.7#section")
        )
        assertEquals(
            "https://github.com/Amine2772/Meteo/releases/tag/v4.9.7",
            AppUpdateChecker.sanitizeReleaseUrl("https://github.com/Amine2772/Meteo/releases/tag/v4.9.7")
        )
    }

    @Test
    fun lightPollutionAtlas_atlasYearsAlwaysIncludes2024PermanentFloor() {
        assertEquals(listOf(2024), LightPollutionAtlasService.computeAtlasYears(2024).toList())
        assertEquals(listOf(2025, 2024), LightPollutionAtlasService.computeAtlasYears(2025).toList())
        assertEquals(listOf(2026, 2025, 2024), LightPollutionAtlasService.computeAtlasYears(2026).toList())
        assertEquals(listOf(2027, 2026, 2025, 2024), LightPollutionAtlasService.computeAtlasYears(2027).toList())
        assertEquals(listOf(2030, 2029, 2028, 2024), LightPollutionAtlasService.computeAtlasYears(2030).toList())
        assertEquals(2024, LightPollutionAtlasService.MIN_ATLAS_YEAR)
        assertTrue(LightPollutionAtlasService.ATLAS_YEARS.contains(2024))
        assertEquals(2024, LightPollutionAtlasService.ATLAS_YEARS.last())
    }

    @Test
    fun networkClient_redirectAllowlistAndRetryAfterBounds() {
        val base = "https://api.open-meteo.com/v1/forecast".toHttpUrl()
        assertTrue(NetworkClient.isAllowedHttpsRedirectTarget(base, "https://archive-api.open-meteo.com/v1/archive"))
        assertTrue(NetworkClient.isAllowedHttpsRedirectTarget(base, "/v1/meteofrance"))
        assertFalse(NetworkClient.isAllowedHttpsRedirectTarget(base, "http://api.open-meteo.com/v1/forecast"))
        assertFalse(NetworkClient.isAllowedHttpsRedirectTarget(base, "https://evil.example.com/steal"))
        assertFalse(NetworkClient.isAllowedHttpsRedirectTarget(base, "https://api.open-meteo.com:8443/v1/forecast"))
        assertFalse(NetworkClient.isAllowedHttpsRedirectTarget(base, null))

        assertEquals(0L, NetworkClient.parseBoundedRetryAfterMs("0"))
        assertEquals(1_000L, NetworkClient.parseBoundedRetryAfterMs("1"))
        assertEquals(2_000L, NetworkClient.parseBoundedRetryAfterMs("2"))
        assertEquals(2_000L, NetworkClient.parseBoundedRetryAfterMs("120"))
        assertNull(NetworkClient.parseBoundedRetryAfterMs("not-a-date"))

        assertTrue(NetworkClient.okHttpClient.networkInterceptors.contains(NetworkClient.httpsRedirectAllowlistInterceptor))
        assertTrue(NetworkClient.noStoreOkHttpClient.networkInterceptors.contains(NetworkClient.httpsRedirectAllowlistInterceptor))
    }
}
