package fr.meteomeru.app.widget

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.compose.runtime.Immutable
import fr.meteomeru.app.MainActivity
import fr.meteomeru.app.ui.util.WeatherFormatters
import fr.meteomeru.app.util.AppNavigationBus
import fr.meteomeru.app.util.WeatherPreferencesManager
import fr.meteomeru.app.util.WeatherUnits

/**
 * Android Quick Settings Control Center tile displaying live temperature, active city,
 * condition/wind or orange/red Météo-France vigilance without waking the network.
 */
class MeteoQuickSettingsTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        val tile = qsTile ?: return
        val appCtx = applicationContext ?: this
        WeatherPreferencesManager.init(appCtx)
        val snapshot = WeatherWidgetUpdater.loadSnapshot(appCtx)
        val units = WeatherPreferencesManager.unitsFlow.value
        val presentation = formatTilePresentation(snapshot, units)

        tile.label = presentation.label
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = presentation.subtitle
        }
        tile.state = if (presentation.isAlertOrRainActive) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.updateTile()
    }

    override fun onClick() {
        super.onClick()
        val appCtx = applicationContext ?: this
        val snapshot = WeatherWidgetUpdater.loadSnapshot(appCtx)
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            snapshot?.cityId?.takeIf { it.isNotBlank() }?.let { cityId ->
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
            startActivityAndCollapse(pi)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(launchIntent)
        }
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
                    label = "Météo Méru",
                    subtitle = "Toucher pour ouvrir",
                    isAlertOrRainActive = false
                )
            }
            val isStale = snapshot.savedAtMs > 0L && (nowMs - snapshot.savedAtMs) > STALE_SNAPSHOT_THRESHOLD_MS
            val tempStr = WeatherFormatters.formatTemperature(snapshot.temperatureC, units.temperature)
            val label = "$tempStr • ${snapshot.cityName}"
            if (isStale) {
                return TilePresentation(
                    label = label,
                    subtitle = "Màj ${snapshot.lastUpdated} (ancien) • Actualiser",
                    isAlertOrRainActive = false
                )
            }
            val isVigAlert = snapshot.vigilanceLevelName == "ORANGE" || snapshot.vigilanceLevelName == "ROUGE"
            val subtitle = if (isVigAlert) {
                val vigText = snapshot.vigilanceLabel.ifBlank { "Vigilance ${snapshot.vigilanceLevelName}" }
                "⚠ $vigText"
            } else {
                val windStr = WeatherFormatters.formatWindSpeed(snapshot.windSpeedKmh, units.windSpeed)
                "${snapshot.conditionLabel} • $windStr"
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
            runCatching {
                requestListeningState(
                    appCtx,
                    ComponentName(appCtx, MeteoQuickSettingsTileService::class.java)
                )
            }
        }
    }
}
