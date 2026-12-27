package fr.meteomeru.app.widget

import android.content.Context
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import fr.meteomeru.app.worker.WeatherNotificationScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class MeteoMeruWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MeteoMeruGlanceWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        runPendingScheduleSync(context, activeWidgetsOverride = true)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        runPendingScheduleSync(context, activeWidgetsOverride = false)
    }

    private fun runPendingScheduleSync(context: Context, activeWidgetsOverride: Boolean) {
        val pending = goAsync()
        val appCtx = context.applicationContext ?: context
        syncScope.launch {
            try {
                withTimeoutOrNull(8_000L) {
                    WeatherNotificationScheduler.syncScheduleNow(
                        context = appCtx,
                        activeWidgetsOverride = activeWidgetsOverride
                    )
                }
            } catch (_: Throwable) {
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private val syncScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
