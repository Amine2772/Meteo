package fr.meteomeru.app.worker

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

object WeatherNotificationScheduler {

    private const val UNIQUE_WORK_NAME = "meteo_meru_weather_alerts"

    fun syncSchedule(context: Context) {
        val appContext = context.applicationContext
        WeatherNotificationPrefs.init(appContext)
        val enabled = WeatherNotificationPrefs.alertsEnabledFlow.value
        val wm = WorkManager.getInstance(appContext)

        if (enabled) {
            WeatherNotificationHelper.ensureChannels(appContext)
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = PeriodicWorkRequestBuilder<WeatherAlertWorker>(1, TimeUnit.HOURS)
                .setConstraints(constraints)
                .build()
            wm.enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        } else {
            wm.cancelUniqueWork(UNIQUE_WORK_NAME)
        }
    }
}
