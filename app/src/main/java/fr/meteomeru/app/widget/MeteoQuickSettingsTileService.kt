package fr.meteomeru.app.widget

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.compose.runtime.Immutable
import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.ui.util.WeatherFormatters
import fr.meteomeru.app.util.AppNavigationBus
import fr.meteomeru.app.util.AppStrings
import fr.meteomeru.app.util.DynamicWeatherIconManager
import fr.meteomeru.app.util.WeatherPreferencesManager
import fr.meteomeru.app.util.WeatherUnits
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Android Quick Settings Control Center tile displaying live temperature, active city,
 * condition/wind or orange/red Météo-France vigilance without waking the network.
 */
class MeteoQuickSettingsTileService : TileService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var listenJob: Job? = null
    @Volatile
    private var cachedCityId: String? = null

    override fun onStartListening() {
        super.onStartListening()
        val appCtx = applicationContext ?: this
        listenJob?.cancel()
        listenJob = serviceScope.launch {
            WeatherPreferencesManager.init(appCtx)
            val snapshot = WeatherWidgetUpdater.loadSnapshot(appCtx)
            cachedCityId = snapshot?.cityId?.takeIf { it.isNotBlank() }
            val units = WeatherPreferencesManager.unitsFlow.value
            val presentation = formatTilePresentation(snapshot, units)
            withContext(Dispatchers.Main.immediate) {
                val tile = qsTile ?: return@withContext
                tile.label = presentation.label
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    tile.subtitle = presentation.subtitle
                }
                tile.state = if (presentation.isAlertOrRainActive) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
                fr.meteomeru.app.util.runSuspendQuietly { tile.updateTile() }
            }
        }
    }

    override fun onStopListening() {
        listenJob?.cancel()
        listenJob = null
        super.onStopListening()
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onClick() {
        super.onClick()
        val launch = {
            val resolvedCityId = WeatherWidgetUpdater.snapshotFlow.value?.cityId?.takeIf { it.isNotBlank() }
                ?: cachedCityId
                ?: WeatherWidgetUpdater.loadSnapshot(applicationContext ?: this)?.cityId?.takeIf { it.isNotBlank() }
                    ?.also { cachedCityId = it }
            val launchIntent = (packageManager.getLaunchIntentForPackage(packageName)?.apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            } ?: Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
                component = DynamicWeatherIconManager.resolveActiveLauncherComponent(this@MeteoQuickSettingsTileService)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }).apply {
                resolvedCityId?.let { cityId ->
                    putExtra(AppNavigationBus.EXTRA_OPEN_CITY_ID, cityId)
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val pi = PendingIntent.getActivity(
                    this,
                    9401,
                    launchIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                fr.meteomeru.app.util.runSuspendQuietly { startActivityAndCollapse(pi) }
            } else {
                startActivityAndCollapseLegacy(launchIntent)
            }
        }
        if (isLocked) {
            fr.meteomeru.app.util.runSuspendQuietly { unlockAndRun { launch() } }
        } else {
            launch()
        }
    }

    @Suppress("DEPRECATION")
    @android.annotation.SuppressLint("StartActivityAndCollapseDeprecated")
    private fun startActivityAndCollapseLegacy(intent: Intent) {
        fr.meteomeru.app.util.runSuspendQuietly { startActivityAndCollapse(intent) }
    }

    companion object {
        private val RAIN_STORM_CODES = setOf(
            51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 80, 81, 82, 95, 96, 99
        )

        @Immutable
        data class TilePresentation(
            val label: String,
            val subtitle: String,
            val isAlertOrRainActive: Boolean
        )

        private const val STALE_SNAPSHOT_THRESHOLD_MS = 6L * 3600_000L

        internal fun formatTilePresentation(
            snapshot: WeatherWidgetSnapshot?,
            units: WeatherUnits,
            nowMs: Long = System.currentTimeMillis()
        ): TilePresentation {
            if (snapshot == null) {
                return TilePresentation(
                    label = AppStrings.appName,
                    subtitle = AppStrings.tr("Toucher pour ouvrir", "Tap to open"),
                    isAlertOrRainActive = false
                )
            }
            val isStale = snapshot.savedAtMs > 0L && (nowMs - snapshot.savedAtMs) > STALE_SNAPSHOT_THRESHOLD_MS
            val tempStr = WeatherFormatters.formatTemperature(snapshot.temperatureC, units.temperature)
            val displayCityName = CityLocation.localizedNameFromRaw(snapshot.cityName, AppStrings.isEn)
            val label = "$tempStr • $displayCityName"
            if (isStale) {
                val staleClock = WeatherFormatters.formatLocalizedClock(snapshot.lastUpdated)
                return TilePresentation(
                    label = label,
                    subtitle = AppStrings.tr(
                        "Màj $staleClock (ancien) • Actualiser",
                        "Updated $staleClock (stale) • Refresh"
                    ),
                    isAlertOrRainActive = false
                )
            }
            val alertLevel = runCatching {
                fr.meteomeru.app.data.model.VigilanceLevel.valueOf(snapshot.vigilanceLevelName)
            }.getOrDefault(fr.meteomeru.app.data.model.VigilanceLevel.VERT)
            val isVigAlert = alertLevel == fr.meteomeru.app.data.model.VigilanceLevel.ORANGE ||
                alertLevel == fr.meteomeru.app.data.model.VigilanceLevel.ROUGE
            val subtitle = if (isVigAlert) {
                val base = alertLevel.localizedShortTitle()
                val labelTrimmed = snapshot.vigilanceLabel.trim()
                val isGenericLevelLabel = labelTrimmed.isEmpty() ||
                    labelTrimmed.equals(base, ignoreCase = true) ||
                    labelTrimmed.equals("Vigilance Jaune", ignoreCase = true) ||
                    labelTrimmed.equals("Yellow Alert", ignoreCase = true) ||
                    labelTrimmed.equals("Vigilance Orange", ignoreCase = true) ||
                    labelTrimmed.equals("Orange Alert", ignoreCase = true) ||
                    labelTrimmed.equals("Vigilance Rouge", ignoreCase = true) ||
                    labelTrimmed.equals("Red Alert", ignoreCase = true)
                if (!isGenericLevelLabel) {
                    "⚠ $base • $labelTrimmed"
                } else {
                    "⚠ $base"
                }
            } else {
                val windStr = WeatherFormatters.formatWindSpeed(snapshot.windSpeedKmh, units.windSpeed)
                val cond = WeatherFormatters.getWeatherDescription(snapshot.weatherCode, snapshot.isDay)
                "$cond • $windStr"
            }
            val isRainOrStorm = snapshot.weatherCode in RAIN_STORM_CODES
            return TilePresentation(
                label = label,
                subtitle = subtitle,
                isAlertOrRainActive = isVigAlert || isRainOrStorm
            )
        }

        fun requestTileUpdate(context: Context) {
            val appCtx = context.applicationContext ?: context
            fr.meteomeru.app.util.runSuspendQuietly {
                requestListeningState(
                    appCtx,
                    ComponentName(appCtx, MeteoQuickSettingsTileService::class.java)
                )
            }
        }
    }
}
