package fr.meteomeru.app.util

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.edit
import kotlinx.coroutines.CancellationException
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

    fun localizedDisplayName(): String = when (this) {
        DEFAULT -> AppStrings.tr("Météo Signature", "Signature Weather")
        SUNNY -> AppStrings.tr("Plein Soleil", "Bright Sun")
        NIGHT_CLEAR -> AppStrings.tr("Nuit Claire", "Clear Night")
        NIGHT_CLOUDY -> AppStrings.tr("Nuit Nuageuse", "Cloudy Night")
        NIGHT_RAINY -> AppStrings.tr("Nuit Pluvieuse", "Rainy Night")
        CLOUDY -> AppStrings.tr("Ciel Couvert", "Overcast Sky")
        RAINY -> AppStrings.tr("Temps Pluvieux", "Rainy Weather")
        STORMY -> AppStrings.tr("Temps Orageux", "Stormy Weather")
        SNOWY -> AppStrings.tr("Temps Hivernal", "Winter Snow")
    }

    fun localizedDescription(): String = when (this) {
        DEFAULT -> AppStrings.tr("Soleil satiné & nuage blanc givré", "Satin sun & frosted white cloud")
        SUNNY -> AppStrings.tr("Soleil radieux et ciel azur pur", "Radiant sun & pure azure sky")
        NIGHT_CLEAR -> AppStrings.tr("Croissant champagne et ciel étoilé", "Champagne crescent & starry sky")
        NIGHT_CLOUDY -> AppStrings.tr("Lune nacrée et nuage argenté", "Pearlescent moon & silver cloud")
        NIGHT_RAINY -> AppStrings.tr("Lune voilée et averse nocturne", "Veiled moon & night shower")
        CLOUDY -> AppStrings.tr("Nuages argentés et atmosphère ardoise", "Silver clouds & slate atmosphere")
        RAINY -> AppStrings.tr("Nuage d'averse et gouttes d'eau cyan", "Rain cloud & cyan droplets")
        STORMY -> AppStrings.tr("Ciel d'orage et éclair électrique doré", "Storm sky & golden lightning bolt")
        SNOWY -> AppStrings.tr("Nuage polaire et flocons de givre", "Polar cloud & frost snowflakes")
    }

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
    private const val KEY_MANUAL_OVERRIDE = "manual_launcher_icon_override"

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    private val iconSwitchLock = Any()

    @Volatile
    private var hasManualOverride = false

    @Volatile
    private var pendingDefaultRevert = false

    @Volatile
    private var isInitialized = false

    private val dirtyKeysBeforeInit = HashSet<String>()

    private fun markDirtyBeforeInit(vararg keys: String) {
        if (isInitialized) return
        synchronized(iconSwitchLock) {
            if (!isInitialized) {
                keys.forEach { dirtyKeysBeforeInit.add(it) }
            }
        }
    }

    private val _currentIconFlow = MutableStateFlow(WeatherIconType.DEFAULT)
    val currentIconFlow: StateFlow<WeatherIconType> = _currentIconFlow.asStateFlow()

    private val _installedLauncherIconFlow = MutableStateFlow(WeatherIconType.DEFAULT)
    val installedLauncherIconFlow: StateFlow<WeatherIconType> = _installedLauncherIconFlow.asStateFlow()

    // Opt-in by default: mutating Android <activity-alias> via PackageManager on onStop() broadcasts
    // ACTION_PACKAGE_CHANGED and causes activity stalls/kills on HyperOS/MIUI/Android 14-16 app switches.
    // The in-app top-bar badge stays live dynamically regardless of this launcher-icon toggle!
    private val _isAutoSyncFlow = MutableStateFlow(false)
    val isAutoSyncFlow: StateFlow<Boolean> = _isAutoSyncFlow.asStateFlow()

    fun init(context: Context) {
        val appContext = context.applicationContext ?: context
        synchronized(iconSwitchLock) {
            if (isInitialized) return
            try {
                val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                val savedAutoSync = prefs.getBoolean(KEY_AUTO_SYNC, false)
                val savedManual = prefs.getBoolean(KEY_MANUAL_OVERRIDE, false)
                val savedInstalledName = prefs.getString(KEY_INSTALLED_ICON, WeatherIconType.DEFAULT.name)
                val savedInstalledType = WeatherIconType.entries.firstOrNull { it.name == savedInstalledName }
                    ?: WeatherIconType.DEFAULT
                _installedLauncherIconFlow.value = savedInstalledType

                if (KEY_AUTO_SYNC !in dirtyKeysBeforeInit) {
                    _isAutoSyncFlow.value = savedAutoSync
                }
                if (KEY_MANUAL_OVERRIDE !in dirtyKeysBeforeInit) {
                    hasManualOverride = savedManual
                }
                val effectiveAutoSync = _isAutoSyncFlow.value
                val effectiveManual = hasManualOverride
                if (KEY_ACTIVE_ICON !in dirtyKeysBeforeInit) {
                    _currentIconFlow.value = if (effectiveAutoSync || effectiveManual) {
                        getActiveIcon(appContext)
                    } else {
                        WeatherIconType.DEFAULT
                    }
                }
                if (!effectiveAutoSync && !effectiveManual && savedInstalledName != WeatherIconType.DEFAULT.name) {
                    pendingDefaultRevert = true
                }
                dirtyKeysBeforeInit.clear()
                isInitialized = true
            } catch (_: Throwable) {
                if (KEY_ACTIVE_ICON !in dirtyKeysBeforeInit) {
                    _currentIconFlow.value = WeatherIconType.DEFAULT
                }
                if (KEY_AUTO_SYNC !in dirtyKeysBeforeInit) {
                    _isAutoSyncFlow.value = false
                }
                if (KEY_MANUAL_OVERRIDE !in dirtyKeysBeforeInit) {
                    hasManualOverride = false
                }
                dirtyKeysBeforeInit.clear()
                isInitialized = true
            }
        }
    }

    fun setAutoSyncEnabled(context: Context, enabled: Boolean) {
        markDirtyBeforeInit(KEY_AUTO_SYNC, KEY_MANUAL_OVERRIDE, KEY_ACTIVE_ICON)
        _isAutoSyncFlow.value = enabled
        var revertToDefault = false
        if (enabled) {
            hasManualOverride = false
        } else if (!hasManualOverride && (
                _currentIconFlow.value != WeatherIconType.DEFAULT ||
                    _installedLauncherIconFlow.value != WeatherIconType.DEFAULT
                )
        ) {
            _currentIconFlow.value = WeatherIconType.DEFAULT
            pendingDefaultRevert = true
            revertToDefault = true
        }
        val appContext = context.applicationContext ?: context
        ioScope.launch {
            try {
                appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
                    putBoolean(KEY_AUTO_SYNC, enabled)
                    if (enabled) {
                        putBoolean(KEY_MANUAL_OVERRIDE, false)
                    } else if (revertToDefault) {
                        putString(KEY_ACTIVE_ICON, WeatherIconType.DEFAULT.name)
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {}
        }
    }

    fun selectManualIcon(context: Context, target: WeatherIconType) {
        markDirtyBeforeInit(KEY_AUTO_SYNC, KEY_MANUAL_OVERRIDE, KEY_ACTIVE_ICON)
        val isManual = target != WeatherIconType.DEFAULT
        hasManualOverride = isManual
        pendingDefaultRevert = !isManual
        _isAutoSyncFlow.value = false
        _currentIconFlow.value = target
        val appContext = context.applicationContext ?: context
        ioScope.launch {
            try {
                appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
                    putBoolean(KEY_AUTO_SYNC, false)
                    putBoolean(KEY_MANUAL_OVERRIDE, isManual)
                    putString(KEY_ACTIVE_ICON, target.name)
                }
            } catch (ce: CancellationException) {
                throw ce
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
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {}
        }
    }

    private fun resolveSafeLauncherAliasType(target: WeatherIconType): WeatherIconType {
        // Pre-API 26 launchers cannot load adaptive mipmap-anydpi-v26 night XMLs without legacy PNGs
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return when (target) {
                WeatherIconType.NIGHT_CLEAR -> WeatherIconType.DEFAULT
                WeatherIconType.NIGHT_CLOUDY -> WeatherIconType.CLOUDY
                WeatherIconType.NIGHT_RAINY -> WeatherIconType.RAINY
                else -> target
            }
        }
        return target
    }

    private fun isAliasEffectivelyEnabled(
        pm: PackageManager,
        pkg: String,
        iconType: WeatherIconType
    ): Boolean {
        val state = pm.getComponentEnabledSetting(ComponentName(pkg, iconType.aliasName))
        return when (state) {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED -> false
            else -> iconType == WeatherIconType.DEFAULT
        }
    }

    internal fun resolveActiveLauncherComponent(context: Context): ComponentName {
        val appContext = context.applicationContext ?: context
        val aliasClass = getInstalledLauncherAliasKey(appContext)
        return ComponentName(appContext.packageName, aliasClass)
    }

    /**
     * Applies the chosen `<activity-alias>` on the Android launcher off the main thread when the app
     * enters background. Enables the target alias FIRST so Android never sees 0 enabled launcher
     * activities, skips Binder IPC calls for aliases that are already disabled, repairs any
     * desynchronized PackageManager state, and immediately resyncs dynamic shortcuts & widget intents.
     */
    @SuppressLint("ApplySharedPref")
    fun onAppBackgrounded(context: Context) {
        // Never mutate <activity-alias> launcher components on app switch unless opted in or reverting to DEFAULT
        if (!_isAutoSyncFlow.value && !hasManualOverride && !pendingDefaultRevert) return
        val appContext = context.applicationContext ?: context
        ioScope.launch {
            synchronized(iconSwitchLock) {
                try {
                    // Re-verify background state under lock so a rapid (<100 ms) foreground return
                    // never mutates PackageManager in foreground (prevents ACTION_PACKAGE_CHANGED kill).
                    if ((appContext as? fr.meteomeru.app.MeteoApplication)?.hasStartedActivities() == true) {
                        return@synchronized
                    }
                    if (!_isAutoSyncFlow.value && !hasManualOverride && !pendingDefaultRevert) {
                        return@synchronized
                    }
                    val target = resolveSafeLauncherAliasType(_currentIconFlow.value)
                    val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    val installedName = prefs.getString(KEY_INSTALLED_ICON, WeatherIconType.DEFAULT.name)
                    val pm = appContext.packageManager
                    val pkg = appContext.packageName
                    val targetComponent = ComponentName(pkg, target.aliasName)

                    val isTargetEnabledInPm = isAliasEffectivelyEnabled(pm, pkg, target)
                    val anyOtherEnabledInPm = WeatherIconType.entries.any { other ->
                        other != target && isAliasEffectivelyEnabled(pm, pkg, other)
                    }
                    if (installedName == target.name && isTargetEnabledInPm && !anyOtherEnabledInPm) {
                        _installedLauncherIconFlow.value = target
                        if (target == WeatherIconType.DEFAULT) pendingDefaultRevert = false
                        return@synchronized
                    }

                    // 1. Enable target launcher alias first
                    if (!isTargetEnabledInPm) {
                        pm.setComponentEnabledSetting(
                            targetComponent,
                            PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                            PackageManager.DONT_KILL_APP
                        )
                    }

                    // 2. Disable only aliases that are still enabled (cuts Binder IPCs from 9 down to ~2)
                    var allDisabled = true
                    for (iconType in WeatherIconType.entries) {
                        if (iconType != target) {
                            try {
                                val comp = ComponentName(pkg, iconType.aliasName)
                                if (isAliasEffectivelyEnabled(pm, pkg, iconType)) {
                                    pm.setComponentEnabledSetting(
                                        comp,
                                        PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                                        PackageManager.DONT_KILL_APP
                                    )
                                }
                            } catch (ce: CancellationException) {
                                throw ce
                            } catch (_: Throwable) {
                                allDisabled = false
                            }
                        }
                    }

                    if (allDisabled) {
                        prefs.edit(commit = true) { putString(KEY_INSTALLED_ICON, target.name) }
                        _installedLauncherIconFlow.value = target
                        if (target == WeatherIconType.DEFAULT) pendingDefaultRevert = false
                        AppShortcutsHelper.republishShortcutsForComponent(appContext, targetComponent)
                        fr.meteomeru.app.widget.WeatherWidgetUpdater.refreshWidgetAppearance(appContext)
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Throwable) {
                    // Gracefully ignore in non-manifest environments (e.g., JVM unit tests)
                }
            }
        }
    }

    /**
     * Returns the currently installed launcher `<activity-alias>` key so dynamic shortcuts
     * automatically re-publish after an icon alias swap.
     */
    fun getInstalledLauncherAliasKey(context: Context): String {
        if (isInitialized) {
            return _installedLauncherIconFlow.value.aliasName
        }
        return try {
            val appContext = context.applicationContext ?: context
            val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val name = prefs.getString(KEY_INSTALLED_ICON, WeatherIconType.DEFAULT.name)
            (WeatherIconType.entries.firstOrNull { it.name == name } ?: WeatherIconType.DEFAULT).aliasName
        } catch (_: Throwable) {
            WeatherIconType.DEFAULT.aliasName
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
