package fr.meteomeru.app.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import fr.meteomeru.app.data.local.AppDatabase
import fr.meteomeru.app.data.model.MeruWeatherReport
import fr.meteomeru.app.data.model.VigilanceLevel
import fr.meteomeru.app.data.repository.WeatherRepository
import fr.meteomeru.app.util.CityFavoritesManager
import fr.meteomeru.app.util.WeatherPreferencesManager
import fr.meteomeru.app.widget.WeatherWidgetUpdater
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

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
        WeatherNotificationPrefs.init(ctx)

        return try {
            val cities = CityFavoritesManager.getFavoriteCities(ctx)
            val preferredWidgetCityId = WeatherPreferencesManager.getWidgetAlertCityId(ctx)
            val anchorCity = WeatherPreferencesManager.resolveWidgetTargetCity(cities, preferredWidgetCityId)
            val savedSource = WeatherPreferencesManager.getWeatherSource(ctx)
            val cacheDao = AppDatabase.getInstance(ctx).weatherCacheDao()
            val repo = WeatherRepository(cacheDao = cacheDao)
            val report = repo.getWeatherForLocation(
                location = anchorCity,
                source = savedSource,
                forceRefresh = false,
                includeAuxiliaryTelemetry = false
            )

            // Always keep home screen widget fresh and await completion before WorkManager finishes
            WeatherWidgetUpdater.saveAndRefreshWidgetNow(ctx, anchorCity, report)

            if (!WeatherNotificationPrefs.alertsEnabledFlow.value) {
                return Result.success()
            }

            val cityTz = try {
                TimeZone.getTimeZone(report.timezoneId)
            } catch (_: Exception) {
                TimeZone.getTimeZone("Europe/Paris")
            }
            val localHour = Calendar.getInstance(cityTz).get(Calendar.HOUR_OF_DAY)

            val triggers = evaluateNotificationTriggers(
                report = report,
                localHourOfDay = localHour,
                enableVigilance = WeatherNotificationPrefs.vigilanceAlertsFlow.value,
                enableRain = WeatherNotificationPrefs.rainNextHourAlertsFlow.value,
                enableInversion = WeatherNotificationPrefs.morningInversionAlertsFlow.value
            )

            if (report.generalVigilance == VigilanceLevel.VERT) {
                WeatherNotificationPrefs.resetVigilanceLevelIfCalm(ctx, anchorCity.id)
            }

            triggers.forEach { trigger ->
                val canFire = if (trigger.type == AlertTriggerType.VIGILANCE) {
                    WeatherNotificationPrefs.canNotifyVigilance(
                        context = ctx,
                        cityId = anchorCity.id,
                        levelOrdinal = report.generalVigilance.ordinal,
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
                    val shown = WeatherNotificationHelper.showAlertNotification(
                        context = ctx,
                        channelId = trigger.type.channelId,
                        notificationId = trigger.type.notificationId,
                        title = trigger.title,
                        message = trigger.message,
                        highPriority = trigger.type.highPriority
                    )
                    if (shown) {
                        if (trigger.type == AlertTriggerType.VIGILANCE) {
                            WeatherNotificationPrefs.markVigilanceNotified(
                                context = ctx,
                                cityId = anchorCity.id,
                                levelOrdinal = report.generalVigilance.ordinal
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
        /**
         * Pure deterministic evaluation of weather alert conditions (unit-testable).
         */
        fun evaluateNotificationTriggers(
            report: MeruWeatherReport,
            localHourOfDay: Int,
            enableVigilance: Boolean,
            enableRain: Boolean,
            enableInversion: Boolean
        ): List<WeatherAlertTrigger> {
            val triggers = mutableListOf<WeatherAlertTrigger>()

            // 1. Météo-France Orange or Red Vigilance
            if (enableVigilance && (report.generalVigilance == VigilanceLevel.ORANGE || report.generalVigilance == VigilanceLevel.ROUGE)) {
                val topAlert = report.alerts.firstOrNull()
                val title = "Vigilance ${report.generalVigilance.label} • ${report.department}"
                val msg = topAlert?.let { "${it.phenomenon} — ${it.description}" }
                    ?: "Phénomène météorologique dangereux en cours sur ${report.cityName}."
                triggers.add(WeatherAlertTrigger(AlertTriggerType.VIGILANCE, title, msg))
            }

            // 2. Rain expected within the next hour while currently dry
            if (enableRain && report.current.precipitation < 0.2) {
                val nextHour = report.hourly.getOrNull(1) ?: report.hourly.firstOrNull()
                if (nextHour != null && (nextHour.precipitationProbability >= 55 || nextHour.precipitationAmount >= 0.4)) {
                    val mmStr = String.format(Locale.FRANCE, "%.1f", nextHour.precipitationAmount)
                    triggers.add(
                        WeatherAlertTrigger(
                            type = AlertTriggerType.RAIN_NEXT_HOUR,
                            title = "Pluie prévue vers ${nextHour.hourLabel} à ${report.cityName}",
                            message = "Probabilité ${nextHour.precipitationProbability}% (${mmStr} mm attendus). Pensez au parapluie !"
                        )
                    )
                }
            }

            // 3. Morning thermal inversion / radiation fog risk (05h..09h)
            if (enableInversion && localHourOfDay in 5..9) {
                val current = report.current
                val dewSpread = current.temperature - current.dewPoint
                val hasFog = current.weatherCode == 45 || current.weatherCode == 48
                val isFoggyOrInversion = hasFog ||
                    (current.windSpeed <= 12.0 && current.humidity >= 85 && dewSpread <= 2.5)
                if (isFoggyOrInversion) {
                    triggers.add(
                        WeatherAlertTrigger(
                            type = AlertTriggerType.MORNING_INVERSION,
                            title = if (hasFog) {
                                "Brouillard d'inversion matinal • ${report.cityName}"
                            } else {
                                "Risque d'inversion matinale • ${report.cityName}"
                            },
                            message = if (hasFog) {
                                "Brouillard observé en air calme (${current.humidity}%, vent ${current.windSpeed.toInt()} km/h). Prudence sur les axes matinaux."
                            } else {
                                "Air froid et humide piégé près du sol (${current.humidity}%, vent calme). Risque de brume ou brouillard localisé."
                            }
                        )
                    )
                }
            }

            return triggers
        }
    }
}
