package fr.meteomeru.app.widget

import android.content.Context
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import fr.meteomeru.app.worker.WeatherNotificationScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MeteoMeruWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MeteoMeruGlanceWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        runPendingScheduleSync(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        runPendingScheduleSync(context)
    }

    private fun runPendingScheduleSync(context: Context) {
        val pending = goAsync()
        val appCtx = context.applicationContext ?: context
        CoroutineScope(Dispatchers.IO).launch {
            try {
                WeatherNotificationScheduler.syncScheduleNow(appCtx)
            } finally {
                pending.finish()
            }
        }
    }
}
