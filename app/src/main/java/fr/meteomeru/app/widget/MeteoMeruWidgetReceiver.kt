package fr.meteomeru.app.widget

import android.content.Context
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import fr.meteomeru.app.worker.WeatherNotificationScheduler

class MeteoMeruWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MeteoMeruGlanceWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        WeatherNotificationScheduler.syncSchedule(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        WeatherNotificationScheduler.syncSchedule(context)
    }
}
