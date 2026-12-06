package fr.meteomeru.app.util

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.edit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class WeatherIconType(
    val aliasName: String,
    val displayName: String,
    val description: String,
    val emoji: String
) {
    DEFAULT(
        aliasName = "fr.meteomeru.app.MainActivityAliasDefault",
        displayName = "Météo Signature",
        description = "Soleil satiné & nuage blanc givré",
        emoji = "⛅"
    ),
    SUNNY(
        aliasName = "fr.meteomeru.app.MainActivityAliasSunny",
        displayName = "Plein Soleil",
        description = "Soleil radieux et ciel azur pur",
        emoji = "☀️"
    ),
    NIGHT_CLEAR(
        aliasName = "fr.meteomeru.app.MainActivityAliasNight",
        displayName = "Nuit Claire",
        description = "Croissant champagne et ciel étoilé",
        emoji = "🌙"
    ),
    NIGHT_CLOUDY(
        aliasName = "fr.meteomeru.app.MainActivityAliasNightCloudy",
        displayName = "Nuit Nuageuse",
        description = "Lune nacrée et nuage argenté",
        emoji = "☁️"
    ),
    NIGHT_RAINY(
        aliasName = "fr.meteomeru.app.MainActivityAliasNightRainy",
        displayName = "Nuit Pluvieuse",
        description = "Lune voilée et averse nocturne",
        emoji = "🌧️"
    ),
    CLOUDY(
        aliasName = "fr.meteomeru.app.MainActivityAliasCloudy",
        displayName = "Ciel Couvert",
        description = "Nuages argentés et atmosphère ardoise",
        emoji = "☁️"
    ),
    RAINY(
        aliasName = "fr.meteomeru.app.MainActivityAliasRainy",
        displayName = "Temps Pluvieux",
        description = "Nuage d'averse et gouttes d'eau cyan",
        emoji = "🌧️"
    ),
    STORMY(
        aliasName = "fr.meteomeru.app.MainActivityAliasStormy",
        displayName = "Temps Orageux",
        description = "Ciel d'orage et éclair électrique doré",
        emoji = "⛈️"
    ),
    SNOWY(
        aliasName = "fr.meteomeru.app.MainActivityAliasSnowy",
        displayName = "Temps Hivernal",
        description = "Nuage polaire et flocons de givre",
        emoji = "❄️"
    );

    companion object {
        fun fromWeatherCode(weatherCode: Int, isDay: Boolean = true): WeatherIconType {
            return when (weatherCode) {
                95, 96, 99 -> STORMY
                71, 73, 75, 77, 85, 86 -> SNOWY
                51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 80, 81, 82 ->
                    if (isDay) RAINY else NIGHT_RAINY
                2, 3, 45, 48 ->
                    if (isDay) CLOUDY else NIGHT_CLOUDY
                1 -> if (isDay) SUNNY else NIGHT_CLOUDY
                else -> if (isDay) SUNNY else NIGHT_CLEAR
            }
        }
    }
}

/**
 * Atomic Deferred Weather Icon Manager:
 * - Updates the in-app weather badge immediately via StateFlow.
 * - Defers real Android home-screen launcher switching via PackageManager.setComponentEnabledSetting(...)
 *   until `onAppBackgrounded()` (`MainActivity.onStop()`), enabling the new `<activity-alias>` first
 *   and disabling all other aliases with `DONT_KILL_APP` so there is always strictly one home icon.
 */
object DynamicWeatherIconManager {
    private const val PREFS_NAME = "dynamic_weather_icon_prefs"
    private const val KEY_ACTIVE_ICON = "active_weather_icon_type"
    private const val KEY_INSTALLED_ICON = "installed_launcher_icon_type"
    private const val KEY_AUTO_SYNC = "auto_icon_sync_enabled"

    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val iconSwitchLock = Any()

    private val _currentIconFlow = MutableStateFlow(WeatherIconType.DEFAULT)
    val currentIconFlow: StateFlow<WeatherIconType> = _currentIconFlow.asStateFlow()

    private val _isAutoSyncFlow = MutableStateFlow(true)
    val isAutoSyncFlow: StateFlow<Boolean> = _isAutoSyncFlow.asStateFlow()

    fun init(context: Context) {
        try {
            val saved = getActiveIcon(context)
            _currentIconFlow.value = saved
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            _isAutoSyncFlow.value = prefs.getBoolean(KEY_AUTO_SYNC, true)
        } catch (_: Throwable) {
            _currentIconFlow.value = WeatherIconType.DEFAULT
        }
    }

    fun isAutoSyncEnabled(context: Context): Boolean {
        return try {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_AUTO_SYNC, true)
        } catch (_: Throwable) {
            true
        }
    }

    fun setAutoSyncEnabled(context: Context, enabled: Boolean) {
        _isAutoSyncFlow.value = enabled
        val appContext = context.applicationContext ?: context
        ioScope.launch {
            try {
                appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
                    putBoolean(KEY_AUTO_SYNC, enabled)
                }
            } catch (_: Throwable) {}
        }
    }

    fun updateIconForWeather(context: Context, weatherCode: Int, isDay: Boolean) {
        if (!_isAutoSyncFlow.value) return
        val target = WeatherIconType.fromWeatherCode(weatherCode, isDay)
        applyIcon(context, target)
    }

    fun applyIcon(context: Context, target: WeatherIconType) {
        if (_currentIconFlow.value == target) return
        _currentIconFlow.value = target
        val appContext = context.applicationContext ?: context
        ioScope.launch {
            try {
                appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
                    putString(KEY_ACTIVE_ICON, target.name)
                }
            } catch (_: Throwable) {}
        }
    }

    /**
     * Applies the chosen `<activity-alias>` on the Android launcher off the main thread when the app
     * enters background. Enables the target alias FIRST so Android never sees 0 enabled launcher
     * activities, and skips Binder IPC calls for aliases that are already disabled.
     */
    fun onAppBackgrounded(context: Context) {
        val appContext = context.applicationContext ?: context
        val target = _currentIconFlow.value
        ioScope.launch {
            synchronized(iconSwitchLock) {
                try {
                    val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    val installedName = prefs.getString(KEY_INSTALLED_ICON, WeatherIconType.DEFAULT.name)
                    if (installedName == target.name) return@synchronized

                    val pm = appContext.packageManager
                    val pkg = appContext.packageName

                    // 1. Enable target launcher alias first
                    val targetComponent = ComponentName(pkg, target.aliasName)
                    if (pm.getComponentEnabledSetting(targetComponent) != PackageManager.COMPONENT_ENABLED_STATE_ENABLED) {
                        pm.setComponentEnabledSetting(
                            targetComponent,
                            PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                            PackageManager.DONT_KILL_APP
                        )
                    }

                    // 2. Disable only aliases that are not already disabled (cuts Binder IPCs from 9 down to ~2)
                    for (iconType in WeatherIconType.entries) {
                        if (iconType != target) {
                            try {
                                val comp = ComponentName(pkg, iconType.aliasName)
                                if (pm.getComponentEnabledSetting(comp) != PackageManager.COMPONENT_ENABLED_STATE_DISABLED) {
                                    pm.setComponentEnabledSetting(
                                        comp,
                                        PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                                        PackageManager.DONT_KILL_APP
                                    )
                                }
                            } catch (_: Throwable) {}
                        }
                    }

                    prefs.edit { putString(KEY_INSTALLED_ICON, target.name) }
                } catch (_: Throwable) {
                    // Gracefully ignore in non-manifest environments (e.g., JVM unit tests)
                }
            }
        }
    }

    fun getActiveIcon(context: Context): WeatherIconType {
        return try {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val name = prefs.getString(KEY_ACTIVE_ICON, WeatherIconType.DEFAULT.name)
            WeatherIconType.valueOf(name ?: WeatherIconType.DEFAULT.name)
        } catch (_: Throwable) {
            WeatherIconType.DEFAULT
        }
    }
}
