package fr.meteomeru.app.widget

import android.content.Context
import androidx.core.content.edit
import androidx.glance.appwidget.updateAll
import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.data.model.MeruWeatherReport
import fr.meteomeru.app.data.model.VigilanceLevel
import fr.meteomeru.app.ui.util.WeatherFormatters
import fr.meteomeru.app.util.AppStrings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

@androidx.compose.runtime.Immutable
data class WidgetHourlyMiniSlot(
    val hourLabel: String,
    val tempC: Double,
    val weatherCode: Int,
    val isDay: Boolean,
    val precipProb: Int,
    val precipMm: Double = 0.0
)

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
    val lastUpdated: String,
    val nextHours: List<WidgetHourlyMiniSlot> = emptyList(),
    val savedAtMs: Long = 0L,
    val inversionKind: String = ""
)

/**
 * Persists a lightweight snapshot of the active city weather for the Jetpack Glance Home Screen Widget
 * and triggers an asynchronous widget refresh without blocking the UI thread.
 */
object WeatherWidgetUpdater {

    private const val PREFS_NAME = "meteo_meru_widget_prefs"
    private const val KEY_SNAPSHOT_JSON = "widget_snapshot_json"

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val widgetScope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    private val updateMutex = Mutex()

    private val _snapshotFlow = MutableStateFlow<WeatherWidgetSnapshot?>(null)
    val snapshotFlow: StateFlow<WeatherWidgetSnapshot?> = _snapshotFlow.asStateFlow()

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
     * Triggers an immediate Glance widget re-render (e.g. after theme, unit, or launcher alias change).
     */
    fun refreshWidgetAppearance(context: Context) {
        val appContext = context.applicationContext ?: context
        widgetScope.launch {
            updateMutex.withLock {
                try {
                    MeteoMeruGlanceWidget().updateAll(appContext)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Exception) {}
                try {
                    MeteoQuickSettingsTileService.requestTileUpdate(appContext)
                } catch (_: Exception) {}
            }
        }
    }

    /**
     * Suspending widget persistence + Glance refresh for background workers and widget actions,
     * serialized by [updateMutex] so concurrent callers never race on disk or RemoteViews updates.
     */
    suspend fun saveAndRefreshWidgetNow(
        context: Context,
        city: CityLocation,
        report: MeruWeatherReport
    ) = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext ?: context
        updateMutex.withLock {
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
    }

    internal fun buildSnapshot(city: CityLocation, report: MeruWeatherReport): WeatherWidgetSnapshot {
        val current = report.current
        val today = report.daily.firstOrNull()
        val dewSpread = current.temperature - current.dewPoint
        val hasFog = current.weatherCode == 45 || current.weatherCode == 48
        val measuredInversion = current.hasLivePlateauProbe &&
            (current.plateauTemperature - current.temperature) >= 1.2
        val radiativeRisk = !current.isDay && current.precipitation < 0.2 &&
            current.windSpeed <= 12.0 && current.humidity >= 84 && dewSpread <= 2.5
        val inversionActive = hasFog || measuredInversion || radiativeRisk
        val inversionKind = when {
            hasFog -> "fog"
            measuredInversion -> "measured"
            radiativeRisk -> "radiative"
            else -> ""
        }
        val inversionHint = when {
            city.id == CityLocation.MERU.id && hasFog -> AppStrings.tr("Brouillard d'inversion (Esches)", "Inversion fog (Esches)")
            city.id == CityLocation.MERU.id && measuredInversion -> AppStrings.tr("Inversion vallée de l'Esches", "Esches valley inversion")
            city.id == CityLocation.MERU.id -> AppStrings.tr("Risque d'inversion (Esches)", "Inversion risk (Esches)")
            hasFog -> AppStrings.tr("Brouillard d'inversion actif", "Active inversion fog")
            measuredInversion -> AppStrings.tr("Inversion thermique détectée", "Thermal inversion detected")
            else -> AppStrings.tr("Risque d'inversion radiative", "Radiative inversion risk")
        }
        val vigilanceLabel = when (report.generalVigilance) {
            VigilanceLevel.ROUGE -> AppStrings.tr("Vigilance Rouge", "Red Alert")
            VigilanceLevel.ORANGE -> AppStrings.tr("Vigilance Orange", "Orange Alert")
            VigilanceLevel.JAUNE -> AppStrings.tr("Vigilance Jaune", "Yellow Alert")
            VigilanceLevel.VERT -> ""
        }

        val upcomingHours = report.hourly
            .drop(1)
            .take(4)
            .map { h ->
                WidgetHourlyMiniSlot(
                    hourLabel = h.hourLabel,
                    tempC = h.temperature,
                    weatherCode = h.weatherCode,
                    isDay = h.isDay,
                    precipProb = h.precipitationProbability,
                    precipMm = h.precipitationAmount
                )
            }

        return WeatherWidgetSnapshot(
            cityId = city.id,
            cityName = city.localizedDisplayName(),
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
            lastUpdated = report.lastUpdated,
            nextHours = upcomingHours,
            savedAtMs = report.cacheTimestamp ?: System.currentTimeMillis(),
            inversionKind = inversionKind
        )
    }

    @android.annotation.SuppressLint("ApplySharedPref")
    private fun persistSnapshot(context: Context, snapshot: WeatherWidgetSnapshot) {
        val hoursArray = JSONArray().apply {
            snapshot.nextHours.forEach { slot ->
                put(
                    JSONObject().apply {
                        put("hourLabel", slot.hourLabel)
                        put("tempC", slot.tempC.takeIf { it.isFinite() } ?: 15.0)
                        put("weatherCode", slot.weatherCode)
                        put("isDay", slot.isDay)
                        put("precipProb", slot.precipProb)
                        put("precipMm", slot.precipMm.takeIf { it.isFinite() } ?: 0.0)
                    }
                )
            }
        }
        val json = JSONObject().apply {
            put("cityId", snapshot.cityId)
            put("cityName", snapshot.cityName)
            put("department", snapshot.department)
            put("temperatureC", snapshot.temperatureC.takeIf { it.isFinite() } ?: 15.0)
            put("minTempC", snapshot.minTempC.takeIf { it.isFinite() } ?: 10.0)
            put("maxTempC", snapshot.maxTempC.takeIf { it.isFinite() } ?: 19.0)
            put("windSpeedKmh", snapshot.windSpeedKmh.takeIf { it.isFinite() } ?: 10.0)
            put("weatherCode", snapshot.weatherCode)
            put("isDay", snapshot.isDay)
            put("conditionLabel", snapshot.conditionLabel)
            put("vigilanceLevelName", snapshot.vigilanceLevelName)
            put("vigilanceLabel", snapshot.vigilanceLabel)
            put("isInversionActive", snapshot.isInversionActive)
            put("inversionHint", snapshot.inversionHint)
            put("inversionKind", snapshot.inversionKind)
            put("lastUpdated", snapshot.lastUpdated)
            put("savedAtMs", snapshot.savedAtMs)
            put("nextHours", hoursArray)
        }
        // Use commit() on background IO thread so WorkManager / ActionCallback never loses writes on process stop
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit(commit = true) {
                putString(KEY_SNAPSHOT_JSON, json.toString())
            }
        _snapshotFlow.value = snapshot
        MeteoQuickSettingsTileService.requestTileUpdate(context.applicationContext ?: context)
    }

    fun loadSnapshot(context: Context): WeatherWidgetSnapshot? {
        val loaded = try {
            val raw = context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_SNAPSHOT_JSON, null) ?: return null
            val obj = JSONObject(raw)
            val parsedHours = ArrayList<WidgetHourlyMiniSlot>(4)
            val hoursArr = obj.optJSONArray("nextHours")
            if (hoursArr != null) {
                for (i in 0 until hoursArr.length()) {
                    val item = hoursArr.optJSONObject(i) ?: continue
                    parsedHours.add(
                        WidgetHourlyMiniSlot(
                            hourLabel = item.optString("hourLabel", ""),
                            tempC = item.optDouble("tempC", 15.0),
                            weatherCode = item.optInt("weatherCode", 1),
                            isDay = item.optBoolean("isDay", true),
                            precipProb = item.optInt("precipProb", 0),
                            precipMm = item.optDouble("precipMm", 0.0)
                        )
                    )
                }
            }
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
                conditionLabel = obj.optString("conditionLabel", AppStrings.tr("Ciel dégagé", "Clear sky")),
                vigilanceLevelName = obj.optString("vigilanceLevelName", VigilanceLevel.VERT.name),
                vigilanceLabel = obj.optString("vigilanceLabel", ""),
                isInversionActive = obj.optBoolean("isInversionActive", false),
                inversionHint = obj.optString("inversionHint", AppStrings.tr("Inversion vallée de l'Esches", "Esches valley inversion")),
                lastUpdated = obj.optString("lastUpdated", ""),
                nextHours = parsedHours,
                savedAtMs = obj.optLong("savedAtMs", 0L),
                inversionKind = obj.optString("inversionKind", "")
            )
        } catch (_: Exception) {
            null
        }
        if (loaded != null) {
            _snapshotFlow.compareAndSet(null, loaded)
        }
        return loaded
    }
}
