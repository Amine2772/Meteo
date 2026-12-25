package fr.meteomeru.app.worker

import android.content.Context
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import fr.meteomeru.app.widget.MeteoMeruGlanceWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.TimeUnit

object WeatherNotificationScheduler {

    internal const val UNIQUE_WORK_NAME = "meteo_meru_weather_alerts"

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val scheduleScope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    private val syncMutex = Mutex()

    fun syncSchedule(context: Context) {
        val appContext = context.applicationContext ?: context
        scheduleScope.launch {
            syncScheduleNow(appContext)
        }
    }

    suspend fun syncScheduleNow(context: Context, assumeActiveWidget: Boolean = false) = syncMutex.withLock {
        val appContext = context.applicationContext ?: context
        fr.meteomeru.app.util.WeatherPreferencesManager.init(appContext)
        WeatherNotificationPrefs.init(appContext)
        val alertsEnabled = WeatherNotificationPrefs.alertsEnabledFlow.value
        val hasActiveWidgets = assumeActiveWidget || fr.meteomeru.app.util.runSuspendCatching {
            GlanceAppWidgetManager(appContext)
                .getGlanceIds(MeteoMeruGlanceWidget::class.java)
                .isNotEmpty()
        }.getOrDefault(false)

        val wm = WorkManager.getInstance(appContext)
        if (alertsEnabled || hasActiveWidgets) {
            if (alertsEnabled) {
                WeatherNotificationHelper.ensureChannels(appContext)
            }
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
