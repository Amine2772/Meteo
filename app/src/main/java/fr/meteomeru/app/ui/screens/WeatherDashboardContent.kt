package fr.meteomeru.app.ui.screens

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.data.model.DailyForecast
import fr.meteomeru.app.data.model.MeruWeatherReport
import fr.meteomeru.app.data.model.ModelConsensusSummary
import fr.meteomeru.app.data.model.WeatherSource
import fr.meteomeru.app.ui.util.rememberAreAnimationsAllowed
import fr.meteomeru.app.ui.util.weatherCardPhysicsOverlay
import fr.meteomeru.app.ui.components.AirQualityMetricCard
import fr.meteomeru.app.ui.components.AlertBannerCard
import fr.meteomeru.app.ui.components.AstroNightSkyCard
import fr.meteomeru.app.ui.components.ClimateArchiveCard
import fr.meteomeru.app.ui.components.DailyForecastSection
import fr.meteomeru.app.ui.components.FooterInfoCard
import fr.meteomeru.app.ui.components.ForestTrailsCard
import fr.meteomeru.app.ui.components.HomeComfortCard
import fr.meteomeru.app.ui.components.HourlyForecastRow
import fr.meteomeru.app.ui.components.TimeTravelWeatherHelper
import fr.meteomeru.app.ui.components.MetricsDewVisibilityRow
import fr.meteomeru.app.ui.components.MetricsPrecipHumidityRow
import fr.meteomeru.app.ui.components.MetricsWindSection
import fr.meteomeru.app.ui.components.ModelSelectorBar
import fr.meteomeru.app.ui.components.OutdoorActivityPlannerCard
import fr.meteomeru.app.ui.components.PollenAllergyCard
import fr.meteomeru.app.ui.components.RainNextHourAnalyzer
import fr.meteomeru.app.ui.components.RainNextHourCard
import fr.meteomeru.app.ui.components.RainRadarCard
import fr.meteomeru.app.ui.components.SmartDailyBriefingCard
import fr.meteomeru.app.ui.components.SunCyclesAndMoonCard
import fr.meteomeru.app.ui.components.ThermalInversionCard
import fr.meteomeru.app.ui.components.UvIndexCard
import fr.meteomeru.app.ui.components.WeatherCurvesCard
import fr.meteomeru.app.ui.components.WeatherHeroCard
import fr.meteomeru.app.ui.theme.LocalExtendedColors
import fr.meteomeru.app.util.DashboardModulesConfig
import fr.meteomeru.app.util.tr

internal fun LazyListScope.weatherDashboardItems(
    city: CityLocation,
    report: MeruWeatherReport,
    isOnline: Boolean = true,
    showOfflineCacheBanner: Boolean = false,
    isWideLayout: Boolean = false,
    hasRainNextHourPrecomputed: Boolean? = null,
    isFrenchCityPrecomputed: Boolean? = null,
    isGpsPermissionGranted: Boolean = true,
    timeTravelHourIndex: Int? = null,
    previewDailyLabel: String? = null,
    projectedHeroConditionsPrecomputed: fr.meteomeru.app.data.model.CurrentConditions? = null,
    onSelectTimeTravelIndex: (Int?) -> Unit = {},
    onPreviewDayIn3D: ((DailyForecast, Int) -> Unit)? = null,
    onExitTimeTravelPreview: (() -> Unit)? = null,
    isPageSettledProvider: () -> Boolean = { true },
    selectedSource: WeatherSource,
    effects3DEnabled: Boolean,
    freezeHeroMotionProvider: () -> Boolean = { false },
    modulesConfig: DashboardModulesConfig = DashboardModulesConfig(),
    modelComparison: ModelConsensusSummary? = null,
    isLoadingComparison: Boolean = false,
    onRequestCompare: () -> Unit = {},
    onRefresh: (() -> Unit)? = null,
    onSelectSource: (WeatherSource) -> Unit,
    onOpenAirQuality: () -> Unit,
    onOpenSettings: () -> Unit,
    onNestedGestureActiveChange: (Boolean) -> Unit = {}
) {
    // 0. Discreet Offline / Network-Fallback Cache Banner (hidden during normal online SWR < 10 min loads)
    if (showOfflineCacheBanner) {
        item(key = "${city.id}_offline_cache_badge", contentType = "offline_cache_badge") {
            val ext = LocalExtendedColors.current
            val isLargeFont = LocalDensity.current.fontScale >= 1.3f
            val ageMin = if (report.cacheTimestamp != null) {
                ((System.currentTimeMillis() - report.cacheTimestamp) / 60000).coerceAtLeast(1)
            } else 15L
            val ageStr = when {
                ageMin < 60L -> tr("il y a $ageMin min", "${ageMin}m ago")
                ageMin < 24L * 60L -> tr("il y a ${ageMin / 60}h ${ageMin % 60} min", "${ageMin / 60}h ${ageMin % 60}m ago")
                else -> tr("il y a ${ageMin / (24L * 60L)}j ${(ageMin % (24L * 60L)) / 60L}h", "${ageMin / (24L * 60L)}d ${(ageMin % (24L * 60L)) / 60L}h ago")
            }
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .border(1.dp, ext.accentAmber.copy(alpha = 0.50f), RoundedCornerShape(14.dp))
                    .semantics { liveRegion = LiveRegionMode.Polite }
                    .testTag("offline_cache_banner"),
                color = ext.cardBackground,
                shape = RoundedCornerShape(14.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CloudOff,
                        contentDescription = tr("Données en cache", "Cached data"),
                        tint = ext.accentAmber,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = tr("Données en cache ($ageStr)", "Cached data ($ageStr)"),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.5.sp
                        ),
                        color = ext.textPrimary,
                        maxLines = if (isLargeFont) 2 else 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(ext.accentAmber.copy(alpha = 0.18f))
                            .padding(horizontal = 7.dp, vertical = 2.5.dp)
                    ) {
                        Text(
                            text = if (!isOnline) tr("Hors-ligne", "Offline") else tr("Cache", "Cached"),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 10.5.sp
                            ),
                            color = ext.accentAmber,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }

    val hasRainNextHour = hasRainNextHourPrecomputed
        ?: (modulesConfig.showRainNextHour && RainNextHourAnalyzer.analyze(report.minutely15Rain) != null)
    val previewSlot = timeTravelHourIndex?.takeIf { it in 1 until report.hourly.size }?.let { report.hourly[it] }
    val heroConditions = projectedHeroConditionsPrecomputed ?: if (previewSlot != null) {
        TimeTravelWeatherHelper.projectConditions(report.current, previewSlot)
    } else {
        report.current
    }
    val hasActivePreview = previewSlot != null || previewDailyLabel != null
    val exitTimeTravel: (() -> Unit)? = if (hasActivePreview) {
        onExitTimeTravelPreview ?: { onSelectTimeTravelIndex(null) }
    } else {
        null
    }

    val timeTravelLabel = previewDailyLabel?.takeIf { it.isNotBlank() }?.let {
        fr.meteomeru.app.util.AppStrings.tr("Aperçu $it", "Preview $it")
    } ?: previewSlot?.let {
        val localizedHour = fr.meteomeru.app.ui.util.WeatherFormatters.formatLocalizedHour(it.hourLabel)
        fr.meteomeru.app.util.AppStrings.tr("Prévision $localizedHour", "Preview $localizedHour")
    }
    val todayForecast = report.daily.firstOrNull()

    if (isWideLayout) {
        // First Screen Hierarchy: Hero temperature & Smart Briefing lead immediately at the top
        item(key = "${city.id}_hero_briefing_wide", contentType = "hero_briefing_wide") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top
            ) {
                Box(modifier = Modifier.weight(1.1f).weatherCardPhysicsOverlay(cornerRadius = 28.dp)) {
                    WeatherHeroCard(
                        current = heroConditions,
                        todayForecast = todayForecast,
                        activeSource = report.activeSource,
                        lastUpdated = report.lastUpdated,
                        effects3DEnabled = effects3DEnabled,
                        freezeHeroMotion = freezeHeroMotionProvider(),
                        city = city,
                        isGpsPermissionGranted = isGpsPermissionGranted,
                        timeTravelLabel = timeTravelLabel,
                        onExitTimeTravel = exitTimeTravel,
                        onRefresh = onRefresh
                    )
                }
                Box(modifier = Modifier.weight(0.9f).weatherCardPhysicsOverlay(cornerRadius = 22.dp)) {
                    SmartDailyBriefingCard(
                        current = report.current,
                        hourly = report.hourly,
                        todayForecast = todayForecast,
                        cityName = report.cityName,
                        uvIndex = report.airQuality.uvIndex,
                        isFromCache = report.isFromCache,
                        isOnline = isOnline,
                        alerts = report.alerts,
                        minutely15Rain = report.minutely15Rain,
                        todaySunrise = todayForecast?.sunrise,
                        todaySunset = todayForecast?.sunset
                    )
                }
            }
        }
        if (hasRainNextHour) {
            item(key = "${city.id}_rain_next_hour", contentType = "rain_next_hour") {
                Box(modifier = Modifier.fillMaxWidth().weatherCardPhysicsOverlay(cornerRadius = 22.dp)) {
                    RainNextHourCard(slots = report.minutely15Rain)
                }
            }
        }
        val isFrenchCity = isFrenchCityPrecomputed
            ?: (fr.meteomeru.app.data.api.MeteoFranceVigilanceService.resolveDepartmentCode(city) != null)
        val isOfficialMfCovered = fr.meteomeru.app.data.api.MeteoFranceVigilanceService.isOfficialMfVigilanceCovered(city)
        item(key = "${city.id}_alerts", contentType = "alerts") {
            AlertBannerCard(
                generalVigilance = report.generalVigilance,
                alerts = report.alerts,
                department = report.department,
                cityName = report.cityName,
                isFrenchLocation = isFrenchCity,
                officialVigilance = report.officialVigilance,
                isOfficialMfCovered = isOfficialMfCovered
            )
        }
        item(key = "${city.id}_model_selector", contentType = "model_selector") {
            ModelSelectorBar(
                currentSource = selectedSource,
                onSelectSource = onSelectSource,
                cityName = report.cityName,
                modelComparison = modelComparison,
                isLoadingComparison = isLoadingComparison,
                onRequestCompare = onRequestCompare,
                onInteractionChange = onNestedGestureActiveChange
            )
        }
    } else {
        // First Screen Hierarchy (Portrait): Immediate temperature glance (Hero) right at the top,
        // followed by contextual 15-min rain nowcast, vigilance banner, briefing, and model selector
        item(key = "${city.id}_hero_card", contentType = "hero_card") {
            Box(modifier = Modifier.fillMaxWidth().weatherCardPhysicsOverlay(cornerRadius = 28.dp)) {
                WeatherHeroCard(
                    current = heroConditions,
                    todayForecast = report.daily.firstOrNull(),
                    activeSource = report.activeSource,
                    lastUpdated = report.lastUpdated,
                    effects3DEnabled = effects3DEnabled,
                    freezeHeroMotion = freezeHeroMotionProvider(),
                    city = city,
                    isGpsPermissionGranted = isGpsPermissionGranted,
                    timeTravelLabel = timeTravelLabel,
                    onExitTimeTravel = exitTimeTravel,
                    onRefresh = onRefresh
                )
            }
        }
        if (hasRainNextHour) {
            item(key = "${city.id}_rain_next_hour", contentType = "rain_next_hour") {
                Box(modifier = Modifier.fillMaxWidth().weatherCardPhysicsOverlay(cornerRadius = 22.dp)) {
                    RainNextHourCard(slots = report.minutely15Rain)
                }
            }
        }
        val isFrenchCity = isFrenchCityPrecomputed
            ?: (fr.meteomeru.app.data.api.MeteoFranceVigilanceService.resolveDepartmentCode(city) != null)
        val isOfficialMfCovered = fr.meteomeru.app.data.api.MeteoFranceVigilanceService.isOfficialMfVigilanceCovered(city)
        item(key = "${city.id}_alerts", contentType = "alerts") {
            AlertBannerCard(
                generalVigilance = report.generalVigilance,
                alerts = report.alerts,
                department = report.department,
                cityName = report.cityName,
                isFrenchLocation = isFrenchCity,
                officialVigilance = report.officialVigilance,
                isOfficialMfCovered = isOfficialMfCovered
            )
        }
        item(key = "${city.id}_briefing", contentType = "briefing") {
            Box(modifier = Modifier.fillMaxWidth().weatherCardPhysicsOverlay(cornerRadius = 22.dp)) {
                SmartDailyBriefingCard(
                    current = report.current,
                    hourly = report.hourly,
                    todayForecast = todayForecast,
                    cityName = report.cityName,
                    uvIndex = report.airQuality.uvIndex,
                    isFromCache = report.isFromCache,
                    isOnline = isOnline,
                    alerts = report.alerts,
                    minutely15Rain = report.minutely15Rain,
                    todaySunrise = todayForecast?.sunrise,
                    todaySunset = todayForecast?.sunset
                )
            }
        }
        item(key = "${city.id}_model_selector", contentType = "model_selector") {
            ModelSelectorBar(
                currentSource = selectedSource,
                onSelectSource = onSelectSource,
                cityName = report.cityName,
                modelComparison = modelComparison,
                isLoadingComparison = isLoadingComparison,
                onRequestCompare = onRequestCompare,
                onInteractionChange = onNestedGestureActiveChange
            )
        }
    }

    // Hourly Forecast Carousel (next 24h) + Interactive Live Time-Travel Scrubber
    item(key = "${city.id}_hourly", contentType = "hourly") {
        Box(modifier = Modifier.fillMaxWidth().weatherCardPhysicsOverlay(cornerRadius = 22.dp)) {
            HourlyForecastRow(
                hourly = report.hourly,
                activeTimeTravelIndex = timeTravelHourIndex,
                sunrise = todayForecast?.sunrise,
                sunset = todayForecast?.sunset,
                onSelectTimeTravelIndex = onSelectTimeTravelIndex,
                onInteractionActiveChange = onNestedGestureActiveChange
            )
        }
    }

    // SECTION 1: 24h Interactive Curves + Live Animated Rain Radar + 7-Day Forecast + ERA5 Archive
    item(key = "${city.id}_curves", contentType = "curves") {
        Box(modifier = Modifier.fillMaxWidth().weatherCardPhysicsOverlay(cornerRadius = 22.dp)) {
            WeatherCurvesCard(
                hourly = report.hourly,
                activeSource = report.activeSource,
                timeTravelHourIndex = timeTravelHourIndex,
                onInteractionActiveChange = onNestedGestureActiveChange,
                modelComparison = modelComparison,
                isLoadingComparison = isLoadingComparison,
                onRequestCompare = onRequestCompare
            )
        }
    }

    if (modulesConfig.showRadar) {
        item(key = "${city.id}_rain_radar", contentType = "rain_radar") {
            RainRadarCard(
                city = city,
                timezoneId = report.timezoneId,
                isActivePage = isPageSettledProvider(),
                minutely15Rain = report.minutely15Rain,
                currentPrecipMm = report.current.precipitation,
                windSpeedKmh = heroConditions.windSpeed,
                windDirectionDeg = heroConditions.windDirection,
                onInteractionActiveChange = onNestedGestureActiveChange
            )
        }
    }

    item(key = "${city.id}_daily", contentType = "daily") {
        Box(modifier = Modifier.fillMaxWidth().weatherCardPhysicsOverlay(cornerRadius = 22.dp)) {
            DailyForecastSection(
                daily = report.daily,
                cityName = report.cityName,
                city = city,
                timezoneId = report.timezoneId,
                onPreviewDayIn3D = onPreviewDayIn3D
            )
        }
    }

    if (modulesConfig.showClimateArchive && report.climateArchive != null) {
        item(key = "${city.id}_climate_archive", contentType = "climate_archive") {
            ClimateArchiveCard(
                archive = report.climateArchive,
                cityName = report.cityName
            )
        }
    }

    // SECTION 2: Mobility & Wind (reacts live to Time-Travel projected heroConditions)
    item(key = "${city.id}_metrics_wind", contentType = "metrics_wind") {
        MetricsWindSection(
            current = heroConditions,
            hourly = report.hourly,
            activeSource = report.activeSource,
            timeTravelLabel = timeTravelLabel
        )
    }

    item(key = "${city.id}_metrics_precip_hum", contentType = "metrics_precip_humidity_row") {
        MetricsPrecipHumidityRow(
            current = heroConditions,
            hourly = report.hourly,
            isLocalGpsCity = city.isGps && isGpsPermissionGranted
        )
    }

    item(key = "${city.id}_metrics_dew_vis", contentType = "metrics_dew_visibility_row") {
        MetricsDewVisibilityRow(
            current = heroConditions,
            hourly = report.hourly,
            todayForecast = todayForecast
        )
    }

    if (modulesConfig.showActivityPlanner) {
        item(key = "${city.id}_activity_planner", contentType = "activity_planner") {
            OutdoorActivityPlannerCard(
                hourly = report.hourly,
                current = report.current,
                airQuality = report.airQuality,
                todayForecast = report.daily.firstOrNull(),
                onInteractionChange = onNestedGestureActiveChange
            )
        }
    }

    if (modulesConfig.showThermalInversion) {
        item(key = "${city.id}_thermal_inversion", contentType = "thermal_inversion_card") {
            ThermalInversionCard(
                current = report.current,
                hourly = report.hourly,
                city = city
            )
        }
    }

    if (modulesConfig.showHomeAndForest) {
        if (isWideLayout) {
            item(key = "${city.id}_home_forest_wide", contentType = "telemetry_pair_wide") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        HomeComfortCard(current = report.current, hourly = report.hourly)
                    }
                    Box(modifier = Modifier.weight(1f)) {
                        ForestTrailsCard(
                            current = report.current,
                            hourly = report.hourly,
                            todayForecast = report.daily.firstOrNull()
                        )
                    }
                }
            }
        } else {
            item(key = "${city.id}_home_comfort", contentType = "home_comfort_card") {
                HomeComfortCard(current = report.current, hourly = report.hourly)
            }
            item(key = "${city.id}_forest_trails", contentType = "forest_trails_card") {
                ForestTrailsCard(
                    current = report.current,
                    hourly = report.hourly,
                    todayForecast = report.daily.firstOrNull()
                )
            }
        }
    }

    // SECTION 3 & 4: Adaptive Day / Night Ordering (strictly matches QuickJumpAnchorBar)
    if (!report.current.isDay) {
        if (modulesConfig.showAstroSpace) {
            if (isWideLayout) {
                item(key = "${city.id}_astro_pair_wide", contentType = "astro_pair_wide") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            SunCyclesAndMoonCard(todayForecast = todayForecast, current = report.current, city = city, timezoneId = report.timezoneId)
                        }
                        Box(modifier = Modifier.weight(1f)) {
                            AstroNightSkyCard(
                                todayForecast = todayForecast,
                                current = report.current,
                                hourly = report.hourly,
                                city = city,
                                spaceWeather = report.spaceWeather,
                                timezoneId = report.timezoneId,
                                activeSource = report.activeSource
                            )
                        }
                    }
                }
            } else {
                item(key = "${city.id}_ephemeris", contentType = "ephemeris") {
                    SunCyclesAndMoonCard(todayForecast = todayForecast, current = report.current, city = city, timezoneId = report.timezoneId)
                }
                item(key = "${city.id}_astro_night_sky", contentType = "astro_night_sky") {
                    AstroNightSkyCard(
                        todayForecast = todayForecast,
                        current = report.current,
                        hourly = report.hourly,
                        city = city,
                        spaceWeather = report.spaceWeather,
                        timezoneId = report.timezoneId,
                        activeSource = report.activeSource
                    )
                }
            }
        }
        if (isWideLayout) {
            item(key = "${city.id}_uv_aqi_wide", contentType = "uv_aqi_wide") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        UvIndexCard(airQuality = report.airQuality, todayForecast = todayForecast, isDay = heroConditions.isDay)
                    }
                    Box(modifier = Modifier.weight(1f)) {
                        AirQualityMetricCard(airQuality = report.airQuality, onOpenAirQualityDetails = onOpenAirQuality)
                    }
                }
            }
        } else {
            item(key = "${city.id}_uv_card", contentType = "uv_card") {
                UvIndexCard(airQuality = report.airQuality, todayForecast = todayForecast, isDay = heroConditions.isDay)
            }
            item(key = "${city.id}_aqi_card", contentType = "aqi_card") {
                AirQualityMetricCard(airQuality = report.airQuality, onOpenAirQualityDetails = onOpenAirQuality)
            }
        }
        if (modulesConfig.showPollen) {
            item(key = "${city.id}_pollen_allergy", contentType = "pollen_allergy") {
                PollenAllergyCard(
                    airQuality = report.airQuality,
                    current = report.current,
                    hourly = report.hourly,
                    city = city,
                    hasActiveAlert = report.alerts.isNotEmpty(),
                    timezoneId = report.timezoneId
                )
            }
        }
    } else {
        if (isWideLayout) {
            item(key = "${city.id}_uv_aqi_wide", contentType = "uv_aqi_wide") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        UvIndexCard(airQuality = report.airQuality, todayForecast = todayForecast, isDay = heroConditions.isDay)
                    }
                    Box(modifier = Modifier.weight(1f)) {
                        AirQualityMetricCard(airQuality = report.airQuality, onOpenAirQualityDetails = onOpenAirQuality)
                    }
                }
            }
        } else {
            item(key = "${city.id}_uv_card", contentType = "uv_card") {
                UvIndexCard(airQuality = report.airQuality, todayForecast = todayForecast, isDay = heroConditions.isDay)
            }
            item(key = "${city.id}_aqi_card", contentType = "aqi_card") {
                AirQualityMetricCard(airQuality = report.airQuality, onOpenAirQualityDetails = onOpenAirQuality)
            }
        }
        if (modulesConfig.showPollen) {
            item(key = "${city.id}_pollen_allergy", contentType = "pollen_allergy") {
                PollenAllergyCard(
                    airQuality = report.airQuality,
                    current = report.current,
                    hourly = report.hourly,
                    city = city,
                    hasActiveAlert = report.alerts.isNotEmpty(),
                    timezoneId = report.timezoneId
                )
            }
        }
        if (modulesConfig.showAstroSpace) {
            if (isWideLayout) {
                item(key = "${city.id}_astro_pair_wide", contentType = "astro_pair_wide") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Box(modifier = Modifier.weight(1f)) {
                            SunCyclesAndMoonCard(todayForecast = todayForecast, current = report.current, city = city, timezoneId = report.timezoneId)
                        }
                        Box(modifier = Modifier.weight(1f)) {
                            AstroNightSkyCard(
                                todayForecast = todayForecast,
                                current = report.current,
                                hourly = report.hourly,
                                city = city,
                                spaceWeather = report.spaceWeather,
                                timezoneId = report.timezoneId,
                                activeSource = report.activeSource
                            )
                        }
                    }
                }
            } else {
                item(key = "${city.id}_ephemeris", contentType = "ephemeris") {
                    SunCyclesAndMoonCard(todayForecast = todayForecast, current = report.current, city = city, timezoneId = report.timezoneId)
                }
                item(key = "${city.id}_astro_night_sky", contentType = "astro_night_sky") {
                    AstroNightSkyCard(
                        todayForecast = todayForecast,
                        current = report.current,
                        hourly = report.hourly,
                        city = city,
                        spaceWeather = report.spaceWeather,
                        timezoneId = report.timezoneId,
                        activeSource = report.activeSource
                    )
                }
            }
        }
    }

    // Footer note (100% ad-free experience)
    item(key = "${city.id}_footer", contentType = "footer") {
        FooterInfoCard(
            source = report.activeSource,
            cityName = report.cityName,
            department = report.department,
            onOpenSettings = onOpenSettings
        )
    }
}

@Composable
internal fun LoadingCityCard(cityName: String) {
    val ext = LocalExtendedColors.current
    val animationsAllowed = rememberAreAnimationsAllowed()
    val shimmerProgress: State<Float> = if (animationsAllowed) {
        val transition = rememberInfiniteTransition(label = "skeleton_shimmer")
        transition.animateFloat(
            initialValue = -0.35f,
            targetValue = 1.35f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1250, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "skeleton_shimmer_phase"
        )
    } else {
        remember { mutableFloatStateOf(0.5f) }
    }

    val cardBg = ext.cardBackground
    val cardBorder = ext.cardBorder
    val pillBase = if (ext.isDark) Color.White.copy(alpha = 0.07f) else Color(0xFF0F172A).copy(alpha = 0.06f)
    val pillHighlight = if (ext.isDark) Color.White.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.62f)

    // Zero-layout-shift glassmorphic shimmer skeleton mirroring Briefing + Model Selector + Hero + Hourly Carousel
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("weather_loading_skeleton"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Briefing Skeleton (~86 dp)
        ShimmerGlassCard(
            height = 86.dp,
            cornerDp = 22.dp,
            cardBg = cardBg,
            cardBorder = cardBorder,
            shimmerProgress = shimmerProgress,
            pillBase = pillBase,
            pillHighlight = pillHighlight
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(modifier = Modifier.size(18.dp).clip(CircleShape).background(pillBase))
                    Text(
                        text = tr("Mise à jour météo pour $cityName...", "Updating weather for $cityName..."),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = ext.textSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Box(modifier = Modifier.fillMaxWidth(0.76f).height(13.dp).clip(RoundedCornerShape(6.dp)).background(pillBase))
            }
        }

        // 2. Model Selector Skeleton (~62 dp)
        ShimmerGlassCard(
            height = 62.dp,
            cornerDp = 20.dp,
            cardBg = cardBg,
            cardBorder = cardBorder,
            shimmerProgress = shimmerProgress,
            pillBase = pillBase,
            pillHighlight = pillHighlight
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                repeat(3) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(pillBase)
                    )
                }
            }
        }

        // 3. Hero Card Skeleton (~236 dp)
        ShimmerGlassCard(
            height = 236.dp,
            cornerDp = 28.dp,
            cardBg = cardBg,
            cardBorder = cardBorder,
            shimmerProgress = shimmerProgress,
            pillBase = pillBase,
            pillHighlight = pillHighlight
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(modifier = Modifier.width(128.dp).height(54.dp).clip(RoundedCornerShape(14.dp)).background(pillBase))
                        Box(modifier = Modifier.width(156.dp).height(16.dp).clip(RoundedCornerShape(8.dp)).background(pillBase))
                    }
                    Box(modifier = Modifier.size(84.dp).clip(CircleShape).background(pillBase))
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    repeat(3) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(pillBase)
                        )
                    }
                }
            }
        }

        // 4. Hourly Carousel Skeleton (~136 dp)
        ShimmerGlassCard(
            height = 136.dp,
            cornerDp = 22.dp,
            cardBg = cardBg,
            cardBorder = cardBorder,
            shimmerProgress = shimmerProgress,
            pillBase = pillBase,
            pillHighlight = pillHighlight
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                repeat(5) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .height(102.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(pillBase)
                            .padding(vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Box(modifier = Modifier.width(26.dp).height(10.dp).clip(RoundedCornerShape(4.dp)).background(pillHighlight.copy(alpha = 0.35f)))
                        Box(modifier = Modifier.size(26.dp).clip(CircleShape).background(pillHighlight.copy(alpha = 0.35f)))
                        Box(modifier = Modifier.width(28.dp).height(12.dp).clip(RoundedCornerShape(4.dp)).background(pillHighlight.copy(alpha = 0.35f)))
                    }
                }
            }
        }
    }
}

@Composable
private fun ShimmerGlassCard(
    height: Dp,
    cornerDp: Dp,
    cardBg: Color,
    cardBorder: Color,
    shimmerProgress: State<Float>,
    pillBase: Color,
    pillHighlight: Color,
    content: @Composable () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = height)
            .clip(RoundedCornerShape(cornerDp))
            .drawWithCache {
                val radius = CornerRadius(cornerDp.toPx())
                val strokeW = 1.dp.toPx()
                val half = strokeW / 2f
                val borderOffset = Offset(half, half)
                val borderSize = Size((size.width - strokeW).coerceAtLeast(0f), (size.height - strokeW).coerceAtLeast(0f))
                val borderStroke = Stroke(width = strokeW)
                val sweepWidth = size.width * 0.48f
                val shimmerBrush = Brush.linearGradient(
                    colors = listOf(Color.Transparent, pillHighlight, pillBase, Color.Transparent),
                    start = Offset.Zero,
                    end = Offset(sweepWidth, size.height * 0.35f)
                )
                val sweepSize = Size(sweepWidth, size.height)
                onDrawBehind {
                    drawRoundRect(color = cardBg, cornerRadius = radius)
                    val p = shimmerProgress.value
                    val startX = p * size.width - sweepWidth * 0.5f
                    translate(left = startX) {
                        drawRect(brush = shimmerBrush, size = sweepSize)
                    }
                    drawRoundRect(
                        color = cardBorder,
                        topLeft = borderOffset,
                        size = borderSize,
                        cornerRadius = radius,
                        style = borderStroke
                    )
                }
            }
    ) {
        content()
    }
}

@Composable
internal fun ErrorCityCard(
    cityName: String,
    message: String,
    onRetry: () -> Unit
) {
    val ext = LocalExtendedColors.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(ext.cardBackground)
            .border(1.dp, ext.accentAmber.copy(alpha = 0.45f), RoundedCornerShape(22.dp))
            .semantics { liveRegion = LiveRegionMode.Polite }
            .padding(22.dp)
            .testTag("weather_error_card"),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(ext.accentAmber.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.CloudOff,
                    contentDescription = tr("Erreur réseau pour $cityName", "Network error for $cityName"),
                    tint = ext.accentAmber,
                    modifier = Modifier.size(22.dp)
                )
            }
            Text(
                text = tr("Données indisponibles pour $cityName", "Data unavailable for $cityName"),
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = ext.textPrimary,
                textAlign = TextAlign.Center
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = ext.textSecondary,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(4.dp))
            Button(
                onClick = onRetry,
                colors = ButtonDefaults.buttonColors(containerColor = ext.accentCyan),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.testTag("retry_weather_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = null,
                    tint = if (ext.isDark) Color(0xFF0B192C) else Color.White,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = tr("Réessayer", "Retry"),
                    color = if (ext.isDark) Color(0xFF0B192C) else Color.White,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
