package fr.meteomeru.app.ui.previews

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import fr.meteomeru.app.data.model.AirQuality
import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.data.model.ClimateArchiveSummary
import fr.meteomeru.app.data.model.CurrentConditions
import fr.meteomeru.app.data.model.DailyForecast
import fr.meteomeru.app.data.model.HourlyForecast
import fr.meteomeru.app.data.model.MeruWeatherReport
import fr.meteomeru.app.data.model.VigilanceLevel
import fr.meteomeru.app.data.model.WeatherSource
import fr.meteomeru.app.ui.components.AirQualityDetailDialog
import fr.meteomeru.app.ui.components.CityFavoritesDialog
import fr.meteomeru.app.ui.components.ClimateArchiveCard
import fr.meteomeru.app.ui.components.DailyForecastSection
import fr.meteomeru.app.ui.components.ForestTrailsCard
import fr.meteomeru.app.ui.components.HomeComfortCard
import fr.meteomeru.app.ui.components.MetricsWindSection
import fr.meteomeru.app.ui.components.ModelSelectorBar
import fr.meteomeru.app.ui.components.OutdoorActivityPlannerCard
import fr.meteomeru.app.ui.components.PollenAllergyCard
import fr.meteomeru.app.ui.components.RainRadarCard
import fr.meteomeru.app.ui.components.SettingsDialog
import fr.meteomeru.app.ui.components.ThermalInversionCard
import fr.meteomeru.app.ui.components.WeatherHeroCard
import fr.meteomeru.app.ui.components.WelcomeOnboardingDialog
import fr.meteomeru.app.ui.theme.MyApplicationTheme
import fr.meteomeru.app.util.AppLanguage
import fr.meteomeru.app.util.WeatherTerminologyMode
import fr.meteomeru.app.util.WeatherUnits

internal object PreviewWeatherFixtures {
    val meru: CityLocation = CityLocation.MERU

    val current = CurrentConditions(
        temperature = 14.5,
        apparentTemperature = 13.2,
        humidity = 72,
        windSpeed = 16.0,
        windGusts = 28.0,
        windDirection = 240,
        precipitation = 0.0,
        weatherCode = 2,
        surfacePressure = 1015.0,
        isDay = true,
        timeFormatted = "14:30",
        dewPoint = 9.4,
        visibilityMeters = 10_000.0
    )

    val hourly: List<HourlyForecast> = (0 until 24).map { idx ->
        val h = (14 + idx) % 24
        HourlyForecast(
            timeFormatted = "2026-12-25T${"%02d".format(h)}:00",
            hourLabel = "${"%02d".format(h)}h",
            temperature = 11.0 + (idx % 6),
            precipitationProbability = if (idx in 4..7) 45 else 10,
            precipitationAmount = if (idx == 5) 0.6 else 0.0,
            weatherCode = if (idx in 4..7) 61 else 2,
            windSpeed = 14.0 + (idx % 5),
            windGusts = 24.0 + (idx % 6),
            humidity = 70,
            isDay = h in 8..17,
            surfacePressure = 1015.0
        )
    }

    val today = DailyForecast(
        dateLabel = "25 déc.",
        dayOfWeek = "Aujourd'hui",
        tempMax = 15.8,
        tempMin = 7.4,
        precipitationProbability = 35,
        precipitationSum = 1.2,
        windSpeedMax = 22.0,
        windGustsMax = 36.0,
        weatherCode = 2,
        sunrise = "08h42",
        sunset = "17h01",
        uvIndexMax = 1.8,
        modelName = "AROME HD"
    )

    val report = MeruWeatherReport(
        cityName = "Méru",
        postalCode = "60110",
        department = "Oise (60)",
        region = "Hauts-de-France",
        latitude = 49.2372,
        longitude = 2.1350,
        elevationMeters = 90,
        activeSource = WeatherSource.AROME_HD,
        lastUpdated = "14:30",
        current = current,
        hourly = hourly,
        daily = listOf(today),
        airQuality = AirQuality.fromEaqi(19, pm25 = 6.2, pm10 = 13.0, no2 = 12.0, o3 = 44.0, uv = 1.8),
        alerts = emptyList(),
        generalVigilance = VigilanceLevel.VERT,
        timezoneId = "Europe/Paris"
    )

    val airQuality: AirQuality = report.airQuality

    val dailyList: List<DailyForecast> = listOf(
        today,
        today.copy(dateLabel = "26 déc.", dayOfWeek = "Sam.", tempMax = 12.4, tempMin = 5.1, precipitationProbability = 60, precipitationSum = 3.4, weatherCode = 61),
        today.copy(dateLabel = "27 déc.", dayOfWeek = "Dim.", tempMax = 10.8, tempMin = 3.8, precipitationProbability = 20, precipitationSum = 0.0, weatherCode = 3),
        today.copy(dateLabel = "28 déc.", dayOfWeek = "Lun.", tempMax = 9.5, tempMin = 2.1, precipitationProbability = 10, precipitationSum = 0.0, weatherCode = 1),
        today.copy(dateLabel = "29 déc.", dayOfWeek = "Mar.", tempMax = 11.2, tempMin = 4.0, precipitationProbability = 30, precipitationSum = 0.5, weatherCode = 2)
    )

    val climateArchive = ClimateArchiveSummary(
        dayMonthLabel = "25 déc.",
        recordHighTemp = 15.8,
        recordHighYear = 2022,
        recordLowTemp = -6.4,
        recordLowYear = 2010,
        monthName = "Décembre",
        monthRainAccumulatedMm = 68.5,
        monthRainNormalMm = 64.0,
        monthSunshineAccumulatedHours = 42.0,
        monthSunshineNormalHours = 51.0,
        hasLocalNormals = true,
        hasHistoricalRecords = true,
        normalsSourceLabel = "ERA5 & Normales Météo-France 1991-2020 (Oise)",
        observedDaysCount = 25,
        daysInMonth = 31,
        monthIndex = 11,
        observedRainDaysCount = 24,
        observedSunDaysCount = 22
    )

    val favoriteCities: List<CityLocation> = listOf(
        meru,
        CityLocation.POPULAR_FRENCH_CITIES.firstOrNull { it.name.equals("Paris", ignoreCase = true) }
            ?: CityLocation(id = "paris", name = "Paris", postalCode = "75001", department = "Paris (75)", region = "Île-de-France", latitude = 48.8566, longitude = 2.3522),
        CityLocation.POPULAR_FRENCH_CITIES.firstOrNull { it.name.equals("Lyon", ignoreCase = true) }
            ?: CityLocation(id = "lyon", name = "Lyon", postalCode = "69001", department = "Rhône (69)", region = "Auvergne-Rhône-Alpes", latitude = 45.7640, longitude = 4.8357)
    )

    val cityReportsMap: Map<String, MeruWeatherReport> = favoriteCities.associate { city ->
        city.id to report.copy(cityName = city.name, postalCode = city.postalCode, department = city.department, region = city.region)
    }
}

@Composable
private fun PreviewHost(
    darkTheme: Boolean = true,
    language: AppLanguage = AppLanguage.FRENCH,
    terminologyMode: WeatherTerminologyMode = WeatherTerminologyMode.SIMPLE,
    content: @Composable () -> Unit
) {
    MyApplicationTheme(
        darkTheme = darkTheme,
        language = language,
        terminologyMode = terminologyMode
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.background)
                .padding(16.dp)
        ) {
            content()
        }
    }
}

@Preview(name = "Hero — Sombre / Simple (360dp)", widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
fun WeatherHeroCardDarkSimplePreview() {
    PreviewHost(darkTheme = true, terminologyMode = WeatherTerminologyMode.SIMPLE) {
        WeatherHeroCard(
            current = PreviewWeatherFixtures.current,
            todayForecast = PreviewWeatherFixtures.today,
            activeSource = WeatherSource.AROME_HD,
            lastUpdated = "14:30",
            effects3DEnabled = false,
            city = PreviewWeatherFixtures.meru
        )
    }
}

@Preview(name = "Hero — Clair / Expert (600dp)", widthDp = 600, uiMode = Configuration.UI_MODE_NIGHT_NO, showBackground = true)
@Composable
fun WeatherHeroCardLightExpertWidePreview() {
    PreviewHost(darkTheme = false, terminologyMode = WeatherTerminologyMode.EXPERT) {
        WeatherHeroCard(
            current = PreviewWeatherFixtures.current,
            todayForecast = PreviewWeatherFixtures.today,
            activeSource = WeatherSource.BEST_MATCH,
            lastUpdated = "14:30",
            effects3DEnabled = false,
            city = PreviewWeatherFixtures.meru
        )
    }
}

@Preview(name = "Metrics — Sombre / Simple (360dp)", widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
fun MetricsWindSectionSimplePreview() {
    PreviewHost(darkTheme = true, terminologyMode = WeatherTerminologyMode.SIMPLE) {
        MetricsWindSection(
            current = PreviewWeatherFixtures.current,
            hourly = PreviewWeatherFixtures.hourly
        )
    }
}

@Preview(name = "Metrics — Sombre / Expert / Police XL", widthDp = 360, fontScale = 1.35f, uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
fun MetricsWindSectionExpertXlPreview() {
    PreviewHost(darkTheme = true, terminologyMode = WeatherTerminologyMode.EXPERT) {
        MetricsWindSection(
            current = PreviewWeatherFixtures.current,
            hourly = PreviewWeatherFixtures.hourly
        )
    }
}

@Preview(name = "ModelSelector — Simple (Replié)", widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
fun ModelSelectorBarSimplePreview() {
    PreviewHost(darkTheme = true, terminologyMode = WeatherTerminologyMode.SIMPLE) {
        ModelSelectorBar(
            currentSource = WeatherSource.AROME_HD,
            onSelectSource = {},
            cityName = "Méru"
        )
    }
}

@Preview(name = "ModelSelector — Expert (Déplié)", widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
fun ModelSelectorBarExpertPreview() {
    PreviewHost(darkTheme = true, terminologyMode = WeatherTerminologyMode.EXPERT) {
        ModelSelectorBar(
            currentSource = WeatherSource.AROME_HD,
            onSelectSource = {},
            cityName = "Méru"
        )
    }
}

@Preview(name = "HomeComfort — Clair / Simple (FR)", widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_NO, showBackground = true)
@Composable
fun HomeComfortCardLightSimplePreview() {
    PreviewHost(darkTheme = false, language = AppLanguage.FRENCH, terminologyMode = WeatherTerminologyMode.SIMPLE) {
        HomeComfortCard(
            current = PreviewWeatherFixtures.current,
            hourly = PreviewWeatherFixtures.hourly
        )
    }
}

@Preview(name = "HomeComfort — Sombre / Expert (EN)", widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
fun HomeComfortCardDarkExpertEnPreview() {
    PreviewHost(darkTheme = true, language = AppLanguage.ENGLISH, terminologyMode = WeatherTerminologyMode.EXPERT) {
        HomeComfortCard(
            current = PreviewWeatherFixtures.current,
            hourly = PreviewWeatherFixtures.hourly
        )
    }
}

@Preview(name = "Onboarding — Sombre (360dp)", widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
fun WelcomeOnboardingPreview() {
    PreviewHost(darkTheme = true, terminologyMode = WeatherTerminologyMode.SIMPLE) {
        WelcomeOnboardingDialog(
            initialLanguage = AppLanguage.FRENCH,
            initialUnits = WeatherUnits(),
            isGpsPermissionGranted = false,
            onLanguageChange = {},
            onUnitsPresetChange = { _, _ -> },
            onRequestGpsPermission = {},
            onComplete = { _, _ -> },
            onSkip = {}
        )
    }
}

@Preview(name = "ClimateArchive — Sombre / Simple (360dp)", widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
fun ClimateArchiveCardSimpleCollapsedPreview() {
    PreviewHost(darkTheme = true, terminologyMode = WeatherTerminologyMode.SIMPLE) {
        ClimateArchiveCard(
            archive = PreviewWeatherFixtures.climateArchive,
            cityName = "Méru"
        )
    }
}

@Preview(name = "ClimateArchive — Clair / Expert (600dp)", widthDp = 600, uiMode = Configuration.UI_MODE_NIGHT_NO, showBackground = true)
@Composable
fun ClimateArchiveCardExpertWidePreview() {
    PreviewHost(darkTheme = false, terminologyMode = WeatherTerminologyMode.EXPERT) {
        ClimateArchiveCard(
            archive = PreviewWeatherFixtures.climateArchive,
            cityName = "Méru"
        )
    }
}

@Preview(name = "RainRadar — Sombre / Simple (360dp)", widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
fun RainRadarCardDarkSimplePreview() {
    PreviewHost(darkTheme = true, terminologyMode = WeatherTerminologyMode.SIMPLE) {
        RainRadarCard(
            city = PreviewWeatherFixtures.meru,
            isActivePage = false,
            currentPrecipMm = 0.6,
            windSpeedKmh = 16.0,
            windDirectionDeg = 240
        )
    }
}

@Preview(name = "OutdoorPlanner — Clair / Simple (360dp)", widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_NO, showBackground = true)
@Composable
fun OutdoorActivityPlannerCardLightSimplePreview() {
    PreviewHost(darkTheme = false, terminologyMode = WeatherTerminologyMode.SIMPLE) {
        OutdoorActivityPlannerCard(
            hourly = PreviewWeatherFixtures.hourly,
            current = PreviewWeatherFixtures.current,
            airQuality = PreviewWeatherFixtures.airQuality,
            todayForecast = PreviewWeatherFixtures.today
        )
    }
}

@Preview(name = "Pollen — Sombre / Simple (360dp)", widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
fun PollenAllergyCardDarkSimplePreview() {
    PreviewHost(darkTheme = true, terminologyMode = WeatherTerminologyMode.SIMPLE) {
        PollenAllergyCard(
            airQuality = PreviewWeatherFixtures.airQuality,
            current = PreviewWeatherFixtures.current,
            hourly = PreviewWeatherFixtures.hourly,
            city = PreviewWeatherFixtures.meru
        )
    }
}

@Preview(name = "DailyForecast — Sombre / EN / XL (360dp)", widthDp = 360, fontScale = 1.35f, uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
fun DailyForecastSectionDarkEnXlPreview() {
    PreviewHost(darkTheme = true, language = AppLanguage.ENGLISH, terminologyMode = WeatherTerminologyMode.SIMPLE) {
        DailyForecastSection(
            daily = PreviewWeatherFixtures.dailyList,
            cityName = "Méru"
        )
    }
}

@Preview(name = "ThermalInversion — Sombre / Simple (360dp)", widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
fun ThermalInversionCardDarkSimplePreview() {
    PreviewHost(darkTheme = true, terminologyMode = WeatherTerminologyMode.SIMPLE) {
        ThermalInversionCard(
            current = PreviewWeatherFixtures.current,
            hourly = PreviewWeatherFixtures.hourly,
            city = PreviewWeatherFixtures.meru
        )
    }
}

@Preview(name = "ForestTrails — Clair / Simple (360dp)", widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_NO, showBackground = true)
@Composable
fun ForestTrailsCardLightSimplePreview() {
    PreviewHost(darkTheme = false, terminologyMode = WeatherTerminologyMode.SIMPLE) {
        ForestTrailsCard(
            current = PreviewWeatherFixtures.current,
            hourly = PreviewWeatherFixtures.hourly,
            todayForecast = PreviewWeatherFixtures.today
        )
    }
}

@Preview(name = "AirQualityDialog — Sombre / Simple (360dp)", widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
fun AirQualityDetailDialogSimplePreview() {
    PreviewHost(darkTheme = true, terminologyMode = WeatherTerminologyMode.SIMPLE) {
        AirQualityDetailDialog(
            airQuality = PreviewWeatherFixtures.airQuality,
            cityName = "Méru",
            onDismiss = {}
        )
    }
}

@Preview(name = "AirQualityDialog — Sombre / Expert (360dp)", widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
fun AirQualityDetailDialogExpertPreview() {
    PreviewHost(darkTheme = true, terminologyMode = WeatherTerminologyMode.EXPERT) {
        AirQualityDetailDialog(
            airQuality = PreviewWeatherFixtures.airQuality,
            cityName = "Méru",
            onDismiss = {}
        )
    }
}

@Preview(name = "CityFavoritesDialog — Sombre / 3 villes (360dp)", widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
fun CityFavoritesDialogDarkPreview() {
    PreviewHost(darkTheme = true, terminologyMode = WeatherTerminologyMode.SIMPLE) {
        CityFavoritesDialog(
            cities = PreviewWeatherFixtures.favoriteCities,
            selectedCityIndex = 0,
            cityReports = PreviewWeatherFixtures.cityReportsMap,
            onSelectCity = {},
            onAddCity = {},
            onRemoveCity = {},
            onDismiss = {}
        )
    }
}

@Preview(name = "SettingsDialog — Sombre / Simple (360dp)", widthDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES, showBackground = true)
@Composable
fun SettingsDialogDarkSimplePreview() {
    PreviewHost(darkTheme = true, terminologyMode = WeatherTerminologyMode.SIMPLE) {
        SettingsDialog(
            onDismiss = {},
            onClearCache = {},
            activeCity = PreviewWeatherFixtures.meru,
            cities = PreviewWeatherFixtures.favoriteCities
        )
    }
}
