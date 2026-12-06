package com.example.widget

import android.content.Context
import androidx.glance.appwidget.updateAll
import com.example.data.model.CityLocation
import com.example.data.model.MeruWeatherReport
import com.example.data.model.VigilanceLevel
import com.example.ui.util.WeatherFormatters
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

@androidx.compose.runtime.Immutable
data class WeatherWidgetSnapshot(
    val cityId: String,
    val cityName: String,
    val department: String,
    val temperatureC: Double,
    val minTempC: Double,
    val maxTempC: Double,
    val windSpeedKmh: Double,
    val weatherCode: Int,
    val isDay: Boolean,
    val conditionLabel: String,
    val vigilanceLevelName: String,
    val vigilanceLabel: String,
    val isInversionActive: Boolean,
    val inversionHint: String,
    val lastUpdated: String
)

/**
 * Persists a lightweight snapshot of the active city weather for the Jetpack Glance Home Screen Widget
 * and triggers an asynchronous widget refresh without blocking the UI thread.
 */
object WeatherWidgetUpdater {

    private const val PREFS_NAME = "meteo_meru_widget_prefs"
    private const val KEY_SNAPSHOT_JSON = "widget_snapshot_json"

    private val widgetScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun saveAndRefreshWidget(
        context: Context,
        city: CityLocation,
        report: MeruWeatherReport
    ) {
        val appContext = context.applicationContext ?: context
        widgetScope.launch {
            saveAndRefreshWidgetNow(appContext, city, report)
        }
    }

    /**
     * Suspending widget persistence + Glance refresh for background workers and widget actions,
     * ensuring Android does not freeze/kill the process before the widget finishes updating.
     */
    suspend fun saveAndRefreshWidgetNow(
        context: Context,
        city: CityLocation,
        report: MeruWeatherReport
    ) = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext ?: context
        try {
            val snapshot = buildSnapshot(city, report)
            persistSnapshot(appContext, snapshot)
            MeteoMeruGlanceWidget().updateAll(appContext)
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (_: Exception) {
            // Safe no-op if launcher has no active widgets
        }
    }

    internal fun buildSnapshot(city: CityLocation, report: MeruWeatherReport): WeatherWidgetSnapshot {
        val current = report.current
        val today = report.daily.firstOrNull()
        val dewSpread = current.temperature - current.dewPoint
        val inversionActive = (current.weatherCode == 45 || current.weatherCode == 48) ||
            (current.windSpeed <= 12.0 && current.humidity >= 84 && dewSpread <= 2.5)
        val inversionHint = if (city.id == CityLocation.MERU.id) {
            "Inversion vallée de l'Esches"
        } else {
            "Risque brouillard d'inversion"
        }
        val vigilanceLabel = when (report.generalVigilance) {
            VigilanceLevel.ROUGE -> "Vigilance Rouge"
            VigilanceLevel.ORANGE -> "Vigilance Orange"
            VigilanceLevel.JAUNE -> "Vigilance Jaune"
            VigilanceLevel.VERT -> ""
        }

        return WeatherWidgetSnapshot(
            cityId = city.id,
            cityName = city.name,
            department = report.department,
            temperatureC = current.temperature,
            minTempC = today?.tempMin ?: current.temperature,
            maxTempC = today?.tempMax ?: current.temperature,
            windSpeedKmh = current.windSpeed,
            weatherCode = current.weatherCode,
            isDay = current.isDay,
            conditionLabel = WeatherFormatters.getWeatherDescription(current.weatherCode, current.isDay),
            vigilanceLevelName = report.generalVigilance.name,
            vigilanceLabel = vigilanceLabel,
            isInversionActive = inversionActive,
            inversionHint = inversionHint,
            lastUpdated = report.lastUpdated
        )
    }

    private fun persistSnapshot(context: Context, snapshot: WeatherWidgetSnapshot) {
        val json = JSONObject().apply {
            put("cityId", snapshot.cityId)
            put("cityName", snapshot.cityName)
            put("department", snapshot.department)
            put("temperatureC", snapshot.temperatureC)
            put("minTempC", snapshot.minTempC)
            put("maxTempC", snapshot.maxTempC)
            put("windSpeedKmh", snapshot.windSpeedKmh)
            put("weatherCode", snapshot.weatherCode)
            put("isDay", snapshot.isDay)
            put("conditionLabel", snapshot.conditionLabel)
            put("vigilanceLevelName", snapshot.vigilanceLevelName)
            put("vigilanceLabel", snapshot.vigilanceLabel)
            put("isInversionActive", snapshot.isInversionActive)
            put("inversionHint", snapshot.inversionHint)
            put("lastUpdated", snapshot.lastUpdated)
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SNAPSHOT_JSON, json.toString())
            .apply()
    }

    fun loadSnapshot(context: Context): WeatherWidgetSnapshot? {
        return try {
            val raw = context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_SNAPSHOT_JSON, null) ?: return null
            val obj = JSONObject(raw)
            WeatherWidgetSnapshot(
                cityId = obj.optString("cityId", CityLocation.MERU.id),
                cityName = obj.optString("cityName", CityLocation.MERU.name),
                department = obj.optString("department", CityLocation.MERU.department),
                temperatureC = obj.optDouble("temperatureC", 15.0),
                minTempC = obj.optDouble("minTempC", 10.0),
                maxTempC = obj.optDouble("maxTempC", 19.0),
                windSpeedKmh = obj.optDouble("windSpeedKmh", 10.0),
                weatherCode = obj.optInt("weatherCode", 1),
                isDay = obj.optBoolean("isDay", true),
                conditionLabel = obj.optString("conditionLabel", "Ciel dégagé"),
                vigilanceLevelName = obj.optString("vigilanceLevelName", VigilanceLevel.VERT.name),
                vigilanceLabel = obj.optString("vigilanceLabel", ""),
                isInversionActive = obj.optBoolean("isInversionActive", false),
                inversionHint = obj.optString("inversionHint", "Inversion vallée de l'Esches"),
                lastUpdated = obj.optString("lastUpdated", "")
            )
        } catch (_: Exception) {
            null
        }
    }
}
