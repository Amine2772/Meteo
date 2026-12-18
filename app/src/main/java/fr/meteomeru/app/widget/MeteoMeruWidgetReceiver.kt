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
        runPendingScheduleSync(context, assumeActiveWidget = true)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        runPendingScheduleSync(context, assumeActiveWidget = false)
    }

    private fun runPendingScheduleSync(context: Context, assumeActiveWidget: Boolean) {
        val pending = goAsync()
        val appCtx = context.applicationContext ?: context
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                withTimeoutOrNull(8_000L) {
                    WeatherNotificationScheduler.syncScheduleNow(
                        context = appCtx,
                        assumeActiveWidget = assumeActiveWidget
                    )
                }
            } catch (_: Throwable) {
            } finally {
                pending.finish()
            }
        }
    }
}
