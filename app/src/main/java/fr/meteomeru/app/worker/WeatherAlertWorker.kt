package fr.meteomeru.app.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import fr.meteomeru.app.data.local.AppDatabase
import fr.meteomeru.app.data.model.MeruWeatherReport
import fr.meteomeru.app.data.model.VigilanceLevel
import fr.meteomeru.app.data.repository.WeatherRepository
import fr.meteomeru.app.util.AppStrings
import fr.meteomeru.app.util.CityFavoritesManager
import fr.meteomeru.app.util.WeatherPreferencesManager
import fr.meteomeru.app.widget.WeatherWidgetUpdater
import java.util.Calendar
import java.util.Locale

enum class AlertTriggerType(
    val key: String,
    val channelId: String,
    val notificationId: Int,
    val cooldownMs: Long,
    val highPriority: Boolean
) {
    VIGILANCE(
        key = "vigilance",
        channelId = WeatherNotificationHelper.CHANNEL_VIGILANCE,
        notificationId = 3101,
        cooldownMs = 6L * 60L * 60L * 1000L, // 6 hours
        highPriority = true
    ),
    RAIN_NEXT_HOUR(
        key = "rain_1h",
        channelId = WeatherNotificationHelper.CHANNEL_RAIN,
        notificationId = 3102,
        cooldownMs = 2L * 60L * 60L * 1000L, // 2 hours
        highPriority = false
    ),
    MORNING_INVERSION(
        key = "morning_inversion",
        channelId = WeatherNotificationHelper.CHANNEL_INVERSION,
        notificationId = 3103,
        cooldownMs = 18L * 60L * 60L * 1000L, // Once per morning
        highPriority = false
    ),
    ASTRO_NIGHT(
        key = "astro_night",
        channelId = WeatherNotificationHelper.CHANNEL_ASTRO,
        notificationId = 3104,
        cooldownMs = 18L * 60L * 60L * 1000L, // Once per clear evening
        highPriority = false
    ),
    AURORA_ALERT(
        key = "aurora_alert",
        channelId = WeatherNotificationHelper.CHANNEL_AURORA,
        notificationId = 3105,
        cooldownMs = 8L * 60L * 60L * 1000L,
        highPriority = true
    )
}

data class WeatherAlertTrigger(
    val type: AlertTriggerType,
    val title: String,
    val message: String
)

/**
 * Periodic WorkManager worker that refreshes the home widget and evaluates local weather alerts
 * (Météo-France Orange/Red vigilance, rain within 1 hour, and morning Esches valley thermal inversion).
 */
class WeatherAlertWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val ctx = applicationContext
        fr.meteomeru.app.data.api.NetworkClient.initHttpCache(ctx)
        WeatherPreferencesManager.init(ctx)
        WeatherNotificationPrefs.init(ctx)

        val alertsEnabled = WeatherNotificationPrefs.alertsEnabledFlow.value
        val hasActiveWidgets = fr.meteomeru.app.util.runSuspendCatching {
            androidx.glance.appwidget.GlanceAppWidgetManager(ctx)
                .getGlanceIds(fr.meteomeru.app.widget.MeteoMeruGlanceWidget::class.java)
                .isNotEmpty()
        }.getOrDefault(true)
        if (!alertsEnabled && !hasActiveWidgets) {
            fr.meteomeru.app.util.runSuspendQuietly {
                androidx.work.WorkManager.getInstance(ctx).cancelUniqueWork(WeatherNotificationScheduler.UNIQUE_WORK_NAME)
            }
            return Result.success()
        }

        return try {
            val cities = CityFavoritesManager.getFavoriteCities(ctx)
            val preferredWidgetCityId = WeatherPreferencesManager.getWidgetAlertCityId(ctx)
            val anchorCity = WeatherPreferencesManager.resolveWidgetTargetCity(cities, preferredWidgetCityId)
            val savedSource = WeatherPreferencesManager.getWeatherSource(ctx)
            val cacheDao = AppDatabase.getInstance(ctx).weatherCacheDao()
            fr.meteomeru.app.util.runSuspendQuietly {
                cacheDao.clearExpired(System.currentTimeMillis() - 48L * 3600_000L)
            }
            val repo = WeatherRepository(cacheDao = cacheDao)
            val report = repo.getWeatherForLocation(
                location = anchorCity,
                source = savedSource,
                forceRefresh = true,
                includeAuxiliaryTelemetry = false
            )

            // Keep home screen widget fresh only from live data (skip alerts & timestamp bump on stale offline cache fallback)
            if (!report.isFromCache) {
                WeatherWidgetUpdater.saveAndRefreshWidgetNow(ctx, anchorCity, report)
            } else {
                return if (runAttemptCount >= 3) Result.success() else Result.retry()
            }

            if (!WeatherNotificationPrefs.alertsEnabledFlow.value) {
                return Result.success()
            }

            val cityTz = fr.meteomeru.app.data.repository.WeatherReportAssembler.resolveCityTimeZone(
                location = anchorCity,
                apiTimezone = report.timezoneId
            )
            val localHour = Calendar.getInstance(cityTz).get(Calendar.HOUR_OF_DAY)
            val enableAstroAurora = WeatherNotificationPrefs.astroAlertsEnabledFlow.value
            val spaceWeather = if (enableAstroAurora && (localHour in 17..23 || localHour in 0..4)) {
                try {
                    fr.meteomeru.app.data.api.NoaaSpaceWeatherService.fetchSpaceWeather()
                } catch (ce: kotlinx.coroutines.CancellationException) {
                    throw ce
                } catch (_: Exception) {
                    null
                }
            } else {
                null
            }

            val triggers = evaluateNotificationTriggers(
                report = report,
                localHourOfDay = localHour,
                enableVigilance = WeatherNotificationPrefs.vigilanceAlertsFlow.value,
                enableRain = WeatherNotificationPrefs.rainNextHourAlertsFlow.value,
                enableInversion = WeatherNotificationPrefs.morningInversionAlertsFlow.value,
                enableAstroAurora = enableAstroAurora,
                cityLatitude = anchorCity.latitude,
                cityLongitude = anchorCity.longitude,
                spaceWeather = spaceWeather
            )

            maybeResetVigilanceIfCalm(ctx, anchorCity.id, report)

            val effectiveVigilanceOrdinal = if (
                report.officialVigilance == VigilanceLevel.ORANGE ||
                report.officialVigilance == VigilanceLevel.ROUGE
            ) {
                report.officialVigilance.ordinal
            } else {
                report.generalVigilance.ordinal
            }

            triggers.forEach { trigger ->
                val canFire = if (trigger.type == AlertTriggerType.VIGILANCE) {
                    WeatherNotificationPrefs.canNotifyVigilance(
                        context = ctx,
                        cityId = anchorCity.id,
                        levelOrdinal = effectiveVigilanceOrdinal,
                        cooldownMs = trigger.type.cooldownMs
                    )
                } else {
                    WeatherNotificationPrefs.canNotify(
                        context = ctx,
                        alertKey = "${trigger.type.key}_${anchorCity.id}",
                        cooldownMs = trigger.type.cooldownMs
                    )
                }
                if (canFire) {
                    val sectionKey = when (trigger.type) {
                        AlertTriggerType.ASTRO_NIGHT, AlertTriggerType.AURORA_ALERT ->
                            fr.meteomeru.app.util.AppNavigationBus.SECTION_ASTRO
                        AlertTriggerType.RAIN_NEXT_HOUR ->
                            fr.meteomeru.app.util.AppNavigationBus.SECTION_RADAR
                        AlertTriggerType.VIGILANCE, AlertTriggerType.MORNING_INVERSION ->
                            fr.meteomeru.app.util.AppNavigationBus.SECTION_SYNTHESE
                    }
                    val shown = WeatherNotificationHelper.showAlertNotification(
                        context = ctx,
                        channelId = trigger.type.channelId,
                        notificationId = trigger.type.notificationId,
                        title = trigger.title,
                        message = trigger.message,
                        highPriority = trigger.type.highPriority,
                        cityId = anchorCity.id,
                        sectionKey = sectionKey
                    )
                    if (shown) {
                        if (trigger.type == AlertTriggerType.VIGILANCE) {
                            WeatherNotificationPrefs.markVigilanceNotified(
                                context = ctx,
                                cityId = anchorCity.id,
                                levelOrdinal = effectiveVigilanceOrdinal
                            )
                        } else {
                            WeatherNotificationPrefs.markNotified(ctx, "${trigger.type.key}_${anchorCity.id}")
                        }
                    }
                }
            }

            Result.success()
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (_: Exception) {
            if (runAttemptCount >= 3) Result.failure() else Result.retry()
        }
    }

    companion object {
        internal const val VIGILANCE_CALM_RESET_COOLDOWN_MS = 2L * 60L * 60L * 1000L

        internal fun isVigilanceCalm(report: MeruWeatherReport): Boolean =
            report.generalVigilance < VigilanceLevel.ORANGE &&
                report.officialVigilance < VigilanceLevel.ORANGE

        internal fun maybeResetVigilanceIfCalm(
            context: Context,
            cityId: String,
            report: MeruWeatherReport,
            nowMs: Long = System.currentTimeMillis()
        ): Boolean {
            if (isVigilanceCalm(report) &&
                WeatherNotificationPrefs.canNotify(context, "vigilance_$cityId", VIGILANCE_CALM_RESET_COOLDOWN_MS, nowMs)
            ) {
                WeatherNotificationPrefs.resetVigilanceLevelIfCalm(context, cityId)
                return true
            }
            return false
        }

        /**
         * Pure deterministic evaluation of weather alert conditions (unit-testable).
         */
        fun evaluateNotificationTriggers(
            report: MeruWeatherReport,
            localHourOfDay: Int,
            enableVigilance: Boolean,
            enableRain: Boolean,
            enableInversion: Boolean,
            enableAstroAurora: Boolean = false,
            cityLatitude: Double = 49.2358,
            cityLongitude: Double = 2.1350,
            spaceWeather: fr.meteomeru.app.data.model.SpaceWeatherInfo? = null,
            nowMillis: Long = System.currentTimeMillis()
        ): List<WeatherAlertTrigger> {
            val triggers = mutableListOf<WeatherAlertTrigger>()

            // 1. Météo-France Orange/Red Vigilance OR severe forecast threshold
            val isOfficialVig = report.officialVigilance == VigilanceLevel.ORANGE || report.officialVigilance == VigilanceLevel.ROUGE
            val isAnySevere = isOfficialVig || report.generalVigilance == VigilanceLevel.ORANGE || report.generalVigilance == VigilanceLevel.ROUGE
            if (enableVigilance && isAnySevere) {
                val officialAlerts = report.alerts.filter {
                    it.sourceLabel.contains("Météo-France", ignoreCase = true)
                }
                val topAlert = if (isOfficialVig) {
                    officialAlerts.firstOrNull { it.level == report.officialVigilance }
                        ?: officialAlerts.firstOrNull()
                        ?: report.alerts.firstOrNull()
                } else {
                    report.alerts.firstOrNull { it.level == report.generalVigilance }
                        ?: report.alerts.firstOrNull()
                }
                val title = if (isOfficialVig) {
                    "${report.officialVigilance.localizedShortTitle()} • ${report.department}"
                } else {
                    AppStrings.tr(
                        "Seuils météo élevés (${report.generalVigilance.localizedShortColor()}) • ${report.cityName}",
                        "High weather thresholds (${report.generalVigilance.localizedShortColor()}) • ${report.cityName}"
                    )
                }
                val activeUnits = WeatherPreferencesManager.unitsFlow.value
                val msg = topAlert?.let { "${it.phenomenon} — ${it.localizedDescription(activeUnits)}" }
                    ?: AppStrings.tr(
                        "Phénomène météorologique dangereux en cours sur ${report.cityName}.",
                        "Severe weather phenomenon currently affecting ${report.cityName}."
                    )
                triggers.add(WeatherAlertTrigger(AlertTriggerType.VIGILANCE, title, msg))
            }

            // 2. Rain expected within the next hour while currently dry
            if (enableRain && report.current.precipitation < 0.2) {
                val wet15 = report.minutely15Rain.take(4).firstOrNull { it.precipitationMm >= 0.15 }
                val nextHour = report.hourly.getOrNull(1) ?: report.hourly.firstOrNull()
                if (wet15 != null) {
                    val mmStr = String.format(AppStrings.locale, "%.1f", wet15.precipitationMm)
                    val timeHint = if (wet15.minutesFromNow <= 0) {
                        AppStrings.tr("imminente", "imminent")
                    } else {
                        AppStrings.tr("dans ~${wet15.minutesFromNow} min", "in ~${wet15.minutesFromNow} min")
                    }
                    triggers.add(
                        WeatherAlertTrigger(
                            type = AlertTriggerType.RAIN_NEXT_HOUR,
                            title = AppStrings.tr(
                                "Pluie $timeHint à ${report.cityName}",
                                "Rain $timeHint in ${report.cityName}"
                            ),
                            message = AppStrings.tr(
                                "Précipitations détectées (${mmStr} mm / 15 min) sur le créneau ${wet15.localizedLabel()}. Pensez au parapluie !",
                                "Precipitation detected (${mmStr} mm / 15 min) around ${wet15.localizedLabel()}. Bring an umbrella!"
                            )
                        )
                    )
                } else if (nextHour != null && ((nextHour.precipitationAmount >= 0.25 && nextHour.precipitationProbability >= 35) || nextHour.precipitationProbability >= 65)) {
                    val mmStr = String.format(AppStrings.locale, "%.1f", nextHour.precipitationAmount)
                    val rainMsg = AppStrings.tr(
                        "Probabilité ${nextHour.precipitationProbability}% (${mmStr} mm attendus). Pensez au parapluie !",
                        "${nextHour.precipitationProbability}% chance (${mmStr} mm expected). Bring an umbrella!"
                    )
                    triggers.add(
                        WeatherAlertTrigger(
                            type = AlertTriggerType.RAIN_NEXT_HOUR,
                            title = AppStrings.tr(
                                "Pluie prévue vers ${nextHour.hourLabel} à ${report.cityName}",
                                "Rain expected around ${nextHour.hourLabel} in ${report.cityName}"
                            ),
                            message = rainMsg
                        )
                    )
                }
            }

            // 3. Morning thermal inversion / radiation fog risk (05h..09h)
            if (enableInversion && localHourOfDay in 5..9) {
                val current = report.current
                val dewSpread = current.temperature - current.dewPoint
                val hasFog = current.weatherCode == 45 || current.weatherCode == 48
                val hasPlateauInversion = current.hasLivePlateauProbe &&
                    (current.plateauTemperature - current.temperature) >= 1.5 &&
                    current.humidity >= 80
                val isFoggyOrInversion = hasFog ||
                    (current.windSpeed <= 12.0 && (hasPlateauInversion || (current.humidity >= 90 && dewSpread <= 2.0 && current.visibilityMeters <= 3000.0)))
                if (isFoggyOrInversion) {
                    triggers.add(
                        WeatherAlertTrigger(
                            type = AlertTriggerType.MORNING_INVERSION,
                            title = if (hasFog) {
                                AppStrings.tr(
                                    "Brouillard d'inversion matinal • ${report.cityName}",
                                    "Morning inversion fog • ${report.cityName}"
                                )
                            } else {
                                AppStrings.tr(
                                    "Risque d'inversion matinale • ${report.cityName}",
                                    "Morning inversion risk • ${report.cityName}"
                                )
                            },
                            message = if (hasFog) {
                                val windLabel = fr.meteomeru.app.ui.util.WeatherFormatters.formatWindSpeed(
                                    current.windSpeed,
                                    fr.meteomeru.app.util.WeatherPreferencesManager.unitsFlow.value.windSpeed
                                )
                                AppStrings.tr(
                                    "Brouillard observé en air calme (${current.humidity}%, vent $windLabel). Prudence sur les axes matinaux.",
                                    "Fog observed in calm air (${current.humidity}%, wind $windLabel). Drive carefully this morning."
                                )
                            } else {
                                AppStrings.tr(
                                    "Air froid et humide piégé près du sol (${current.humidity}%, vent calme). Risque de brume ou brouillard localisé.",
                                    "Cold, humid air trapped near the ground (${current.humidity}%, calm wind). Risk of localized mist or fog."
                                )
                            }
                        )
                    )
                }
            }

            val darkSlots = if (enableAstroAurora) {
                report.hourly.take(12).filter { !it.isDay }
            } else {
                emptyList()
            }

            // 4. Geomagnetic Aurora alert (dark hours only; works globally for any tracked city's latitude)
            if (enableAstroAurora && (localHourOfDay in 17..23 || localHourOfDay in 0..4) &&
                darkSlots.size >= 2 && spaceWeather?.isLiveData == true
            ) {
                val probableKp = fr.meteomeru.app.data.api.NoaaSpaceWeatherService.requiredKpForProbableAurora(cityLatitude, cityLongitude)
                val photoKp = fr.meteomeru.app.data.api.NoaaSpaceWeatherService.requiredKpForPhotoHorizonAurora(cityLatitude, cityLongitude)
                if (photoKp != null && spaceWeather.kpIndex >= photoKp) {
                    val evalSlots = darkSlots.take(6)
                    val avgClouds = evalSlots.map(::estimateSlotCloudCover).average().toInt()
                    if (avgClouds <= 55) {
                        val horizonDir = if (cityLatitude >= 0.0) AppStrings.tr("Nord", "North") else AppStrings.tr("Sud", "South")
                        val isProbable = probableKp != null && spaceWeather.kpIndex >= probableKp
                        val kpStr = String.format(AppStrings.locale, "%.1f", spaceWeather.kpIndex)
                        val timingPhrase = if (localHourOfDay in 0..4) {
                            AppStrings.tr(
                                "observez l'horizon $horizonDir maintenant !",
                                "look toward the $horizonDir horizon now!"
                            )
                        } else {
                            AppStrings.tr(
                                "observez l'horizon $horizonDir dès la nuit tombée !",
                                "look toward the $horizonDir horizon after dark!"
                            )
                        }
                        triggers.add(
                            WeatherAlertTrigger(
                                type = AlertTriggerType.AURORA_ALERT,
                                title = if (isProbable) {
                                    AppStrings.tr(
                                        "Aurore visible probable • ${report.cityName}",
                                        "Likely visible aurora • ${report.cityName}"
                                    )
                                } else {
                                    AppStrings.tr(
                                        "Aurore photo possible • ${report.cityName}",
                                        "Possible camera aurora • ${report.cityName}"
                                    )
                                },
                                message = if (isProbable) {
                                    AppStrings.tr(
                                        "Activité NOAA Kp $kpStr et ciel dégagé (~$avgClouds% nuages) : $timingPhrase",
                                        "NOAA Kp $kpStr activity and clear skies (~$avgClouds% clouds): $timingPhrase"
                                    )
                                } else {
                                    AppStrings.tr(
                                        "Kp $kpStr (~$avgClouds% nuages) : aurore faible capturable en pose longue vers l'horizon $horizonDir.",
                                        "Kp $kpStr (~$avgClouds% clouds): faint aurora capturable in long exposure toward the $horizonDir horizon."
                                    )
                                }
                            )
                        )
                    }
                }
            }

            // 5. Clear Dark Astro Night alert in early evening (17h..21h, requires upcoming dark hours)
            if (enableAstroAurora && localHourOfDay in 17..21 && darkSlots.size >= 3) {
                val nightSlots = darkSlots.take(8)
                val avgCloud = nightSlots.map(::estimateSlotCloudCover).average().toInt()
                val maxRainProb = nightSlots.maxOf { it.precipitationProbability }
                val moonInfo = fr.meteomeru.app.ui.components.MoonCalculator.calculateCurrentMoon(nowMillis)
                if (avgCloud <= 22 && maxRainProb < 20 && (moonInfo.illuminationPercent <= 35 || avgCloud <= 12)) {
                    triggers.add(
                        WeatherAlertTrigger(
                            type = AlertTriggerType.ASTRO_NIGHT,
                            title = AppStrings.tr(
                                "Soirée Astro favorable • ${report.cityName}",
                                "Great Astro Night • ${report.cityName}"
                            ),
                            message = AppStrings.tr(
                                "Ciel nocturne très dégagé (~$avgCloud% nuages) et Lune à ${moonInfo.illuminationPercent}% (${moonInfo.phaseName}). Ouvrez la carte Spot Astro !",
                                "Very clear night sky (~$avgCloud% clouds) and Moon at ${moonInfo.illuminationPercent}% (${moonInfo.phaseName}). Open the Astro Spot map!"
                            )
                        )
                    )
                }
            }

            return triggers
        }

        private fun estimateSlotCloudCover(slot: fr.meteomeru.app.data.model.HourlyForecast): Int {
            slot.cloudCoverPercent?.let { return it.coerceIn(0, 100) }
            return estimateCodeCloudCover(slot.weatherCode)
        }

        private fun estimateCodeCloudCover(weatherCode: Int): Int = when (weatherCode) {
            0 -> 5
            1 -> 20
            2 -> 50
            3 -> 85
            else -> 95
        }
    }
}
