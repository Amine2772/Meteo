package fr.meteomeru.app.util

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.core.content.edit
import fr.meteomeru.app.data.model.WeatherSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class TemperatureUnit(val symbol: String, val label: String) {
    CELSIUS("°C", "Celsius (°C)"),
    FAHRENHEIT("°F", "Fahrenheit (°F)");

    companion object {
        fun fromKey(key: String?): TemperatureUnit =
            entries.firstOrNull { it.name == key } ?: CELSIUS
    }
}

enum class WindSpeedUnit(val symbol: String, val label: String) {
    KMH("km/h", "km/h"),
    MS("m/s", "m/s"),
    MPH("mph", "mph");

    companion object {
        fun fromKey(key: String?): WindSpeedUnit =
            entries.firstOrNull { it.name == key } ?: KMH
    }
}

enum class PressureUnit(val symbol: String, val label: String) {
    HPA("hPa", "hPa"),
    MMHG("mmHg", "mmHg");

    companion object {
        fun fromKey(key: String?): PressureUnit =
            entries.firstOrNull { it.name == key } ?: HPA
    }
}

enum class WeatherTerminologyMode {
    SIMPLE,
    EXPERT;

    fun localizedLabel(): String = when (this) {
        SIMPLE -> AppStrings.tr("Simple", "Simple")
        EXPERT -> AppStrings.tr("Expert", "Expert")
    }

    fun localizedSubtitle(): String = when (this) {
        SIMPLE -> AppStrings.tr(
            "Langage clair et accessible au quotidien",
            "Clear everyday wording for everyone"
        )
        EXPERT -> AppStrings.tr(
            "Termes météo pro (QNH, rosée, EAQI, Bortle, ERA5)",
            "Pro meteorology terms (QNH, dew point, EAQI, Bortle, ERA5)"
        )
    }

    companion object {
        fun fromKey(key: String?): WeatherTerminologyMode =
            entries.firstOrNull { it.name == key } ?: SIMPLE
    }
}

enum class AppThemeMode(val label: String) {
    DARK("Sombre"),
    LIGHT("Clair"),
    SYSTEM("Système");

    fun localizedLabel(): String = when (this) {
        DARK -> AppStrings.tr("Sombre", "Dark")
        LIGHT -> AppStrings.tr("Clair", "Light")
        SYSTEM -> AppStrings.tr("Système", "System")
    }

    companion object {
        fun fromKey(key: String?): AppThemeMode =
            entries.firstOrNull { it.name == key } ?: DARK
    }
}

@Immutable
data class WeatherUnits(
    val temperature: TemperatureUnit = TemperatureUnit.CELSIUS,
    val windSpeed: WindSpeedUnit = WindSpeedUnit.KMH,
    val pressure: PressureUnit = PressureUnit.HPA
)

@Immutable
data class DashboardModulesConfig(
    val showRainNextHour: Boolean = true,
    val showRadar: Boolean = true,
    val showClimateArchive: Boolean = true,
    val showActivityPlanner: Boolean = true,
    val showThermalInversion: Boolean = true,
    val showHomeAndForest: Boolean = true,
    val showAstroSpace: Boolean = true,
    val showPollen: Boolean = true
) {
    companion object {
        val ALL = DashboardModulesConfig()
        val ESSENTIAL = DashboardModulesConfig(
            showRainNextHour = true,
            showRadar = true,
            showClimateArchive = false,
            showActivityPlanner = false,
            showThermalInversion = false,
            showHomeAndForest = false,
            showAstroSpace = false,
            showPollen = false
        )
    }
}

/**
 * Centralized, off-main-thread persisted user preferences for units, theme, weather model,
 * and soundscape acoustics/volume.
 * Reads from SharedPreferences strictly on Dispatchers.IO during init so startup
 * never blocks Frame 0 on disk I/O.
 */
object WeatherPreferencesManager {

    private const val PREFS_NAME = "meteo_meru_settings_prefs"
    // Device-local prefs excluded from Cloud Auto Backup so a restored language preference
    // on a new Android 13+ device can be pushed into LocaleManager instead of overwritten with SYSTEM.
    private const val DEVICE_LOCAL_PREFS_NAME = "meteo_meru_device_local_prefs"
    private const val KEY_LOCALE_MANAGER_SYNCED = "locale_manager_synced_on_device"
    private const val KEY_TEMP_UNIT = "pref_temp_unit"
    private const val KEY_WIND_UNIT = "pref_wind_unit"
    private const val KEY_PRESSURE_UNIT = "pref_pressure_unit"
    private const val KEY_THEME_MODE = "pref_theme_mode"
    private const val KEY_WEATHER_SOURCE = "pref_weather_source"
    private const val KEY_AUDIO_ACOUSTICS = "pref_audio_acoustics_mode"
    private const val KEY_AUDIO_VOLUME = "pref_audio_sound_volume"
    private const val KEY_AUDIO_MIX_WITH_MUSIC = "pref_audio_mix_with_music"
    private const val KEY_AUDIO_BACKGROUND_PLAYBACK = "pref_audio_background_playback"
    private const val KEY_AUDIO_LAYER_BED = "pref_audio_layer_bed"
    private const val KEY_AUDIO_LAYER_WIND = "pref_audio_layer_wind"
    private const val KEY_AUDIO_LAYER_PRECIP = "pref_audio_layer_precip"
    private const val KEY_AUDIO_LAYER_EVENTS = "pref_audio_layer_events"
    private const val KEY_MOD_RAIN_1H = "pref_mod_rain_next_hour"
    private const val KEY_MOD_RADAR = "pref_mod_radar"
    private const val KEY_MOD_ARCHIVE = "pref_mod_climate_archive"
    private const val KEY_MOD_ACTIVITY_PLANNER = "pref_mod_activity_planner"
    private const val KEY_MOD_INVERSION = "pref_mod_thermal_inversion"
    private const val KEY_MOD_HOME_FOREST = "pref_mod_home_forest"
    private const val KEY_MOD_ASTRO = "pref_mod_astro_space"
    private const val KEY_MOD_POLLEN = "pref_mod_pollen"
    private const val KEY_WIDGET_ALERT_CITY_ID = "pref_widget_alert_city_id"
    private const val KEY_APP_LANGUAGE = "pref_app_language"
    private const val KEY_TERMINOLOGY_MODE = "pref_terminology_mode"
    private const val KEY_ONBOARDING_COMPLETED = "pref_onboarding_completed"

    const val DEFAULT_AUDIO_VOLUME = 0.30f

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    private val initLock = Any()
    private val modifiedBeforeInit = HashSet<String>()

    @Volatile
    private var _isInitialized = false
    val isInitialized: Boolean
        get() = _isInitialized

    private val _unitsFlow = MutableStateFlow(WeatherUnits())
    val unitsFlow: StateFlow<WeatherUnits> = _unitsFlow.asStateFlow()

    private val _themeModeFlow = MutableStateFlow(AppThemeMode.DARK)
    val themeModeFlow: StateFlow<AppThemeMode> = _themeModeFlow.asStateFlow()

    private val _weatherSourceFlow = MutableStateFlow(WeatherSource.AROME_HD)
    val weatherSourceFlow: StateFlow<WeatherSource> = _weatherSourceFlow.asStateFlow()

    private val _audioAcousticsModeFlow = MutableStateFlow(AudioAcousticsMode.EXTERIOR)
    val audioAcousticsModeFlow: StateFlow<AudioAcousticsMode> = _audioAcousticsModeFlow.asStateFlow()

    private val _audioVolumeFlow = MutableStateFlow(DEFAULT_AUDIO_VOLUME)
    val audioVolumeFlow: StateFlow<Float> = _audioVolumeFlow.asStateFlow()

    private val _audioMixWithMusicFlow = MutableStateFlow(false)
    val audioMixWithMusicFlow: StateFlow<Boolean> = _audioMixWithMusicFlow.asStateFlow()

    private val _audioBackgroundPlaybackFlow = MutableStateFlow(false)
    val audioBackgroundPlaybackFlow: StateFlow<Boolean> = _audioBackgroundPlaybackFlow.asStateFlow()

    private val _audioLayerMixFlow = MutableStateFlow(SoundscapeLayerMix.DEFAULT)
    val audioLayerMixFlow: StateFlow<SoundscapeLayerMix> = _audioLayerMixFlow.asStateFlow()

    private val _dashboardModulesFlow = MutableStateFlow(DashboardModulesConfig())
    val dashboardModulesFlow: StateFlow<DashboardModulesConfig> = _dashboardModulesFlow.asStateFlow()

    private val _widgetAlertCityIdFlow = MutableStateFlow<String?>(null)
    val widgetAlertCityIdFlow: StateFlow<String?> = _widgetAlertCityIdFlow.asStateFlow()

    private val _languageFlow = MutableStateFlow(AppLanguage.FRENCH)
    val languageFlow: StateFlow<AppLanguage> = _languageFlow.asStateFlow()

    private val _terminologyModeFlow = MutableStateFlow(WeatherTerminologyMode.SIMPLE)
    val terminologyModeFlow: StateFlow<WeatherTerminologyMode> = _terminologyModeFlow.asStateFlow()

    private val _hasCompletedOnboardingFlow = MutableStateFlow(true)
    val hasCompletedOnboardingFlow: StateFlow<Boolean> = _hasCompletedOnboardingFlow.asStateFlow()

    private val _isInitializedFlow = MutableStateFlow(false)
    val isInitializedFlow: StateFlow<Boolean> = _isInitializedFlow.asStateFlow()

    fun init(context: Context) {
        if (isInitialized) return
        val appContext = context.applicationContext ?: context
        synchronized(initLock) {
            if (isInitialized) return
            val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val temp = TemperatureUnit.fromKey(prefs.getString(KEY_TEMP_UNIT, null))
            val wind = WindSpeedUnit.fromKey(prefs.getString(KEY_WIND_UNIT, null))
            val pressure = PressureUnit.fromKey(prefs.getString(KEY_PRESSURE_UNIT, null))
            val theme = AppThemeMode.fromKey(prefs.getString(KEY_THEME_MODE, null))
            val savedSourceName = prefs.getString(KEY_WEATHER_SOURCE, null)
            val source = WeatherSource.entries.firstOrNull { it.name == savedSourceName } ?: WeatherSource.AROME_HD
            val acoustics = AudioAcousticsMode.fromKey(prefs.getString(KEY_AUDIO_ACOUSTICS, null))
            val volume = prefs.getFloat(KEY_AUDIO_VOLUME, DEFAULT_AUDIO_VOLUME).coerceIn(0f, 1f)
            val mixWithMusic = prefs.getBoolean(KEY_AUDIO_MIX_WITH_MUSIC, false)
            val backgroundPlayback = prefs.getBoolean(KEY_AUDIO_BACKGROUND_PLAYBACK, false)
            val layerMix = SoundscapeLayerMix(
                bedLevel = prefs.getFloat(KEY_AUDIO_LAYER_BED, 1f),
                windLevel = prefs.getFloat(KEY_AUDIO_LAYER_WIND, 1f),
                precipLevel = prefs.getFloat(KEY_AUDIO_LAYER_PRECIP, 1f),
                eventsLevel = prefs.getFloat(KEY_AUDIO_LAYER_EVENTS, 1f)
            ).clamped()
            val modules = DashboardModulesConfig(
                showRainNextHour = prefs.getBoolean(KEY_MOD_RAIN_1H, true),
                showRadar = prefs.getBoolean(KEY_MOD_RADAR, true),
                showClimateArchive = prefs.getBoolean(KEY_MOD_ARCHIVE, true),
                showActivityPlanner = prefs.getBoolean(KEY_MOD_ACTIVITY_PLANNER, true),
                showThermalInversion = prefs.getBoolean(KEY_MOD_INVERSION, true),
                showHomeAndForest = prefs.getBoolean(KEY_MOD_HOME_FOREST, true),
                showAstroSpace = prefs.getBoolean(KEY_MOD_ASTRO, true),
                showPollen = prefs.getBoolean(KEY_MOD_POLLEN, true)
            )
            val savedWidgetCityId = prefs.getString(KEY_WIDGET_ALERT_CITY_ID, null)?.takeIf { it.isNotBlank() }
            val hasPersistedLanguage = prefs.contains(KEY_APP_LANGUAGE)
            val persistedLanguage = AppLanguage.fromKey(prefs.getString(KEY_APP_LANGUAGE, null))
            val savedLanguage = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                val lm = try {
                    appContext.getSystemService(android.app.LocaleManager::class.java)
                } catch (_: Throwable) {
                    null
                }
                val systemAppLocales = try {
                    lm?.applicationLocales
                } catch (_: Throwable) {
                    null
                }
                if (systemAppLocales != null) {
                    val deviceLocalPrefs = appContext.getSharedPreferences(DEVICE_LOCAL_PREFS_NAME, Context.MODE_PRIVATE)
                    val syncedOnThisDevice = deviceLocalPrefs.getBoolean(KEY_LOCALE_MANAGER_SYNCED, false)
                    val resolved = if (
                        systemAppLocales.isEmpty &&
                        hasPersistedLanguage &&
                        persistedLanguage != AppLanguage.SYSTEM &&
                        !syncedOnThisDevice
                    ) {
                        // Cloud Auto Backup restored an explicit language on a fresh Android 13+ device:
                        // propagate it to LocaleManager instead of clobbering it with SYSTEM.
                        runSuspendQuietly {
                            lm?.applicationLocales = when (persistedLanguage) {
                                AppLanguage.FRENCH -> android.os.LocaleList.forLanguageTags("fr")
                                AppLanguage.ENGLISH -> android.os.LocaleList.forLanguageTags("en")
                                AppLanguage.SYSTEM -> android.os.LocaleList.getEmptyLocaleList()
                            }
                        }
                        persistedLanguage
                    } else {
                        val reconciled = if (systemAppLocales.isEmpty) {
                            AppLanguage.SYSTEM
                        } else {
                            when (systemAppLocales.get(0)?.language?.lowercase(java.util.Locale.ROOT)) {
                                "fr" -> AppLanguage.FRENCH
                                "en" -> AppLanguage.ENGLISH
                                else -> AppLanguage.SYSTEM
                            }
                        }
                        if (reconciled != persistedLanguage) {
                            prefs.edit { putString(KEY_APP_LANGUAGE, reconciled.name) }
                        }
                        reconciled
                    }
                    if (!syncedOnThisDevice) {
                        deviceLocalPrefs.edit { putBoolean(KEY_LOCALE_MANAGER_SYNCED, true) }
                    }
                    resolved
                } else {
                    persistedLanguage
                }
            } else {
                persistedLanguage
            }
            val savedTerminology = WeatherTerminologyMode.fromKey(prefs.getString(KEY_TERMINOLOGY_MODE, null))
            val onboardingDone = if (prefs.contains(KEY_ONBOARDING_COMPLETED)) {
                prefs.getBoolean(KEY_ONBOARDING_COMPLETED, true)
            } else {
                val hasExistingSettings = prefs.contains(KEY_THEME_MODE) ||
                    prefs.contains(KEY_WEATHER_SOURCE) ||
                    prefs.contains(KEY_TEMP_UNIT) ||
                    prefs.contains(KEY_WIND_UNIT) ||
                    prefs.contains(KEY_PRESSURE_UNIT) ||
                    appContext.getSharedPreferences("meteo_meru_ui_prefs", Context.MODE_PRIVATE).all.isNotEmpty()
                val hasExistingFavs = appContext
                    .getSharedPreferences("meteo_meru_city_favorites", Context.MODE_PRIVATE)
                    .contains("saved_favorite_cities")
                val isLegacyExistingUser = hasExistingSettings || hasExistingFavs
                if (!isLegacyExistingUser) {
                    // Persist false immediately so toggling units during onboarding never triggers a premature skip
                    prefs.edit { putBoolean(KEY_ONBOARDING_COMPLETED, false) }
                }
                isLegacyExistingUser
            }

            _unitsFlow.update { cur ->
                WeatherUnits(
                    temperature = if (KEY_TEMP_UNIT in modifiedBeforeInit) cur.temperature else temp,
                    windSpeed = if (KEY_WIND_UNIT in modifiedBeforeInit) cur.windSpeed else wind,
                    pressure = if (KEY_PRESSURE_UNIT in modifiedBeforeInit) cur.pressure else pressure
                )
            }
            if (KEY_THEME_MODE !in modifiedBeforeInit) _themeModeFlow.value = theme
            if (KEY_WEATHER_SOURCE !in modifiedBeforeInit) _weatherSourceFlow.value = source
            if (KEY_AUDIO_ACOUSTICS !in modifiedBeforeInit) _audioAcousticsModeFlow.value = acoustics
            if (KEY_AUDIO_VOLUME !in modifiedBeforeInit) _audioVolumeFlow.value = volume
            if (KEY_AUDIO_MIX_WITH_MUSIC !in modifiedBeforeInit) _audioMixWithMusicFlow.value = mixWithMusic
            if (KEY_AUDIO_BACKGROUND_PLAYBACK !in modifiedBeforeInit) _audioBackgroundPlaybackFlow.value = backgroundPlayback
            if (KEY_AUDIO_LAYER_BED !in modifiedBeforeInit) _audioLayerMixFlow.value = layerMix
            if (KEY_MOD_RAIN_1H !in modifiedBeforeInit ||
                KEY_MOD_RADAR !in modifiedBeforeInit ||
                KEY_MOD_ARCHIVE !in modifiedBeforeInit ||
                KEY_MOD_ACTIVITY_PLANNER !in modifiedBeforeInit ||
                KEY_MOD_INVERSION !in modifiedBeforeInit ||
                KEY_MOD_HOME_FOREST !in modifiedBeforeInit ||
                KEY_MOD_ASTRO !in modifiedBeforeInit ||
                KEY_MOD_POLLEN !in modifiedBeforeInit
            ) {
                _dashboardModulesFlow.update { cur ->
                    DashboardModulesConfig(
                        showRainNextHour = if (KEY_MOD_RAIN_1H in modifiedBeforeInit) cur.showRainNextHour else modules.showRainNextHour,
                        showRadar = if (KEY_MOD_RADAR in modifiedBeforeInit) cur.showRadar else modules.showRadar,
                        showClimateArchive = if (KEY_MOD_ARCHIVE in modifiedBeforeInit) cur.showClimateArchive else modules.showClimateArchive,
                        showActivityPlanner = if (KEY_MOD_ACTIVITY_PLANNER in modifiedBeforeInit) cur.showActivityPlanner else modules.showActivityPlanner,
                        showThermalInversion = if (KEY_MOD_INVERSION in modifiedBeforeInit) cur.showThermalInversion else modules.showThermalInversion,
                        showHomeAndForest = if (KEY_MOD_HOME_FOREST in modifiedBeforeInit) cur.showHomeAndForest else modules.showHomeAndForest,
                        showAstroSpace = if (KEY_MOD_ASTRO in modifiedBeforeInit) cur.showAstroSpace else modules.showAstroSpace,
                        showPollen = if (KEY_MOD_POLLEN in modifiedBeforeInit) cur.showPollen else modules.showPollen
                    )
                }
            }
            if (KEY_WIDGET_ALERT_CITY_ID !in modifiedBeforeInit) _widgetAlertCityIdFlow.value = savedWidgetCityId
            if (KEY_APP_LANGUAGE !in modifiedBeforeInit) {
                _languageFlow.value = savedLanguage
                AppStrings.currentLanguage = savedLanguage
            }
            if (KEY_TERMINOLOGY_MODE !in modifiedBeforeInit) {
                _terminologyModeFlow.value = savedTerminology
            }
            if (KEY_ONBOARDING_COMPLETED !in modifiedBeforeInit) {
                _hasCompletedOnboardingFlow.value = onboardingDone
            }
            modifiedBeforeInit.clear()
            _isInitialized = true
            _isInitializedFlow.value = true
        }
    }

    private fun markDirtyIfUninitialized(key: String) {
        if (!isInitialized) {
            synchronized(initLock) {
                if (!isInitialized) modifiedBeforeInit.add(key)
            }
        }
    }

    fun getWeatherSource(context: Context): WeatherSource {
        init(context)
        return _weatherSourceFlow.value
    }

    fun setWeatherSource(context: Context, source: WeatherSource) {
        markDirtyIfUninitialized(KEY_WEATHER_SOURCE)
        _weatherSourceFlow.value = source
        val appContext = context.applicationContext ?: context
        ioScope.launch {
            runSuspendQuietly {
                init(appContext)
                appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
                    putString(KEY_WEATHER_SOURCE, source.name)
                }
            }
        }
    }

    fun getAudioAcousticsMode(context: Context): AudioAcousticsMode {
        init(context)
        return _audioAcousticsModeFlow.value
    }

    fun setAudioAcousticsMode(context: Context, mode: AudioAcousticsMode) {
        markDirtyIfUninitialized(KEY_AUDIO_ACOUSTICS)
        _audioAcousticsModeFlow.value = mode
        val appContext = context.applicationContext ?: context
        ioScope.launch {
            runSuspendQuietly {
                init(appContext)
                appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
                    putString(KEY_AUDIO_ACOUSTICS, mode.name)
                }
            }
        }
    }

    fun getAudioVolume(context: Context): Float {
        init(context)
        return _audioVolumeFlow.value
    }

    /**
     * Updates the live in-memory audio volume during slider dragging without writing flash XML on every pixel.
     */
    fun setAudioVolumeLive(volume: Float) {
        markDirtyIfUninitialized(KEY_AUDIO_VOLUME)
        _audioVolumeFlow.value = volume.coerceIn(0f, 1f)
    }

    fun setAudioVolume(context: Context, volume: Float) {
        val clamped = volume.coerceIn(0f, 1f)
        markDirtyIfUninitialized(KEY_AUDIO_VOLUME)
        _audioVolumeFlow.value = clamped
        val appContext = context.applicationContext ?: context
        ioScope.launch {
            runSuspendQuietly {
                init(appContext)
                appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
                    putFloat(KEY_AUDIO_VOLUME, clamped)
                }
            }
        }
    }

    fun getAudioMixWithMusic(context: Context): Boolean {
        init(context)
        return _audioMixWithMusicFlow.value
    }

    fun setAudioMixWithMusic(context: Context, enabled: Boolean) {
        markDirtyIfUninitialized(KEY_AUDIO_MIX_WITH_MUSIC)
        _audioMixWithMusicFlow.value = enabled
        val appContext = context.applicationContext ?: context
        ioScope.launch {
            runSuspendQuietly {
                init(appContext)
                appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
                    putBoolean(KEY_AUDIO_MIX_WITH_MUSIC, enabled)
                }
            }
        }
    }

    fun getAudioBackgroundPlayback(context: Context): Boolean {
        init(context)
        return _audioBackgroundPlaybackFlow.value
    }

    fun setAudioBackgroundPlayback(context: Context, enabled: Boolean) {
        markDirtyIfUninitialized(KEY_AUDIO_BACKGROUND_PLAYBACK)
        _audioBackgroundPlaybackFlow.value = enabled
        val appContext = context.applicationContext ?: context
        ioScope.launch {
            runSuspendQuietly {
                init(appContext)
                appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
                    putBoolean(KEY_AUDIO_BACKGROUND_PLAYBACK, enabled)
                }
            }
        }
    }

    fun getAudioLayerMix(context: Context): SoundscapeLayerMix {
        init(context)
        return _audioLayerMixFlow.value
    }

    fun setAudioLayerMixLive(mix: SoundscapeLayerMix) {
        markDirtyIfUninitialized(KEY_AUDIO_LAYER_BED)
        _audioLayerMixFlow.value = mix.clamped()
    }

    fun setAudioLayerMix(context: Context, mix: SoundscapeLayerMix) {
        val clamped = mix.clamped()
        markDirtyIfUninitialized(KEY_AUDIO_LAYER_BED)
        _audioLayerMixFlow.value = clamped
        val appContext = context.applicationContext ?: context
        ioScope.launch {
            runSuspendQuietly {
                init(appContext)
                appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
                    putFloat(KEY_AUDIO_LAYER_BED, clamped.bedLevel)
                    putFloat(KEY_AUDIO_LAYER_WIND, clamped.windLevel)
                    putFloat(KEY_AUDIO_LAYER_PRECIP, clamped.precipLevel)
                    putFloat(KEY_AUDIO_LAYER_EVENTS, clamped.eventsLevel)
                }
            }
        }
    }

    fun setTemperatureUnit(context: Context, unit: TemperatureUnit) {
        markDirtyIfUninitialized(KEY_TEMP_UNIT)
        _unitsFlow.update { it.copy(temperature = unit) }
        val appContext = context.applicationContext ?: context
        ioScope.launch {
            runSuspendQuietly {
                init(appContext)
                appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
                    putString(KEY_TEMP_UNIT, unit.name)
                }
                fr.meteomeru.app.widget.WeatherWidgetUpdater.refreshWidgetAppearance(appContext)
            }
        }
    }

    fun setWindSpeedUnit(context: Context, unit: WindSpeedUnit) {
        markDirtyIfUninitialized(KEY_WIND_UNIT)
        _unitsFlow.update { it.copy(windSpeed = unit) }
        val appContext = context.applicationContext ?: context
        ioScope.launch {
            runSuspendQuietly {
                init(appContext)
                appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
                    putString(KEY_WIND_UNIT, unit.name)
                }
                fr.meteomeru.app.widget.WeatherWidgetUpdater.refreshWidgetAppearance(appContext)
            }
        }
    }

    fun setPressureUnit(context: Context, unit: PressureUnit) {
        markDirtyIfUninitialized(KEY_PRESSURE_UNIT)
        _unitsFlow.update { it.copy(pressure = unit) }
        val appContext = context.applicationContext ?: context
        ioScope.launch {
            runSuspendQuietly {
                init(appContext)
                appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
                    putString(KEY_PRESSURE_UNIT, unit.name)
                }
                fr.meteomeru.app.widget.WeatherWidgetUpdater.refreshWidgetAppearance(appContext)
            }
        }
    }

    fun setThemeMode(context: Context, mode: AppThemeMode) {
        markDirtyIfUninitialized(KEY_THEME_MODE)
        _themeModeFlow.value = mode
        val appContext = context.applicationContext ?: context
        ioScope.launch {
            runSuspendQuietly {
                init(appContext)
                appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
                    putString(KEY_THEME_MODE, mode.name)
                }
                fr.meteomeru.app.widget.WeatherWidgetUpdater.refreshWidgetAppearance(appContext)
            }
        }
    }

    private fun persistDashboardModules(appContext: Context, snapshot: DashboardModulesConfig) {
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
            putBoolean(KEY_MOD_RAIN_1H, snapshot.showRainNextHour)
            putBoolean(KEY_MOD_RADAR, snapshot.showRadar)
            putBoolean(KEY_MOD_ARCHIVE, snapshot.showClimateArchive)
            putBoolean(KEY_MOD_ACTIVITY_PLANNER, snapshot.showActivityPlanner)
            putBoolean(KEY_MOD_INVERSION, snapshot.showThermalInversion)
            putBoolean(KEY_MOD_HOME_FOREST, snapshot.showHomeAndForest)
            putBoolean(KEY_MOD_ASTRO, snapshot.showAstroSpace)
            putBoolean(KEY_MOD_POLLEN, snapshot.showPollen)
        }
    }

    fun updateDashboardModules(
        context: Context,
        transform: (DashboardModulesConfig) -> DashboardModulesConfig
    ) {
        val appContext = context.applicationContext ?: context
        if (isInitialized) {
            _dashboardModulesFlow.update(transform)
            ioScope.launch {
                runSuspendQuietly {
                    persistDashboardModules(appContext, _dashboardModulesFlow.value)
                }
            }
        } else {
            val before = _dashboardModulesFlow.value
            val after = transform(before)
            synchronized(initLock) {
                if (!isInitialized) {
                    if (after.showRainNextHour != before.showRainNextHour) modifiedBeforeInit.add(KEY_MOD_RAIN_1H)
                    if (after.showRadar != before.showRadar) modifiedBeforeInit.add(KEY_MOD_RADAR)
                    if (after.showClimateArchive != before.showClimateArchive) modifiedBeforeInit.add(KEY_MOD_ARCHIVE)
                    if (after.showActivityPlanner != before.showActivityPlanner) modifiedBeforeInit.add(KEY_MOD_ACTIVITY_PLANNER)
                    if (after.showThermalInversion != before.showThermalInversion) modifiedBeforeInit.add(KEY_MOD_INVERSION)
                    if (after.showHomeAndForest != before.showHomeAndForest) modifiedBeforeInit.add(KEY_MOD_HOME_FOREST)
                    if (after.showAstroSpace != before.showAstroSpace) modifiedBeforeInit.add(KEY_MOD_ASTRO)
                    if (after.showPollen != before.showPollen) modifiedBeforeInit.add(KEY_MOD_POLLEN)
                }
            }
            _dashboardModulesFlow.update(transform)
            ioScope.launch {
                runSuspendQuietly {
                    init(appContext)
                    persistDashboardModules(appContext, _dashboardModulesFlow.value)
                }
            }
        }
    }

    fun getWidgetAlertCityId(context: Context): String? {
        init(context)
        return _widgetAlertCityIdFlow.value
    }

    fun setWidgetAlertCityId(context: Context, cityId: String?) {
        val normalized = cityId?.takeIf { it.isNotBlank() }
        markDirtyIfUninitialized(KEY_WIDGET_ALERT_CITY_ID)
        _widgetAlertCityIdFlow.value = normalized
        val appContext = context.applicationContext ?: context
        ioScope.launch {
            runSuspendQuietly {
                init(appContext)
                appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
                    if (normalized == null) remove(KEY_WIDGET_ALERT_CITY_ID)
                    else putString(KEY_WIDGET_ALERT_CITY_ID, normalized)
                }
            }
        }
    }

    fun setAppLanguage(context: Context, language: AppLanguage) {
        markDirtyIfUninitialized(KEY_APP_LANGUAGE)
        AppStrings.currentLanguage = language
        _languageFlow.value = language
        val appContext = context.applicationContext ?: context
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            fr.meteomeru.app.util.runSuspendQuietly {
                val lm = appContext.getSystemService(android.app.LocaleManager::class.java)
                lm?.applicationLocales = when (language) {
                    AppLanguage.FRENCH -> android.os.LocaleList.forLanguageTags("fr")
                    AppLanguage.ENGLISH -> android.os.LocaleList.forLanguageTags("en")
                    AppLanguage.SYSTEM -> android.os.LocaleList.getEmptyLocaleList()
                }
            }
        }
        ioScope.launch {
            runSuspendQuietly {
                init(appContext)
                appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
                    putString(KEY_APP_LANGUAGE, language.name)
                }
                appContext.getSharedPreferences(DEVICE_LOCAL_PREFS_NAME, Context.MODE_PRIVATE).edit {
                    putBoolean(KEY_LOCALE_MANAGER_SYNCED, true)
                }
                fr.meteomeru.app.widget.WeatherWidgetUpdater.refreshWidgetAppearance(appContext)
                fr.meteomeru.app.worker.WeatherNotificationHelper.ensureChannels(appContext)
            }
        }
    }

    fun setTerminologyMode(context: Context, mode: WeatherTerminologyMode) {
        markDirtyIfUninitialized(KEY_TERMINOLOGY_MODE)
        _terminologyModeFlow.value = mode
        val appContext = context.applicationContext ?: context
        ioScope.launch {
            runSuspendQuietly {
                init(appContext)
                appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
                    putString(KEY_TERMINOLOGY_MODE, mode.name)
                }
            }
        }
    }

    fun setOnboardingCompleted(context: Context, completed: Boolean) {
        markDirtyIfUninitialized(KEY_ONBOARDING_COMPLETED)
        _hasCompletedOnboardingFlow.value = completed
        val appContext = context.applicationContext ?: context
        ioScope.launch {
            runSuspendQuietly {
                init(appContext)
                appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
                    putBoolean(KEY_ONBOARDING_COMPLETED, completed)
                }
            }
        }
    }

    /**
     * Pure deterministic resolution of the target city monitored by the Glance home widget
     * and WorkManager background alerts. Ignores GPS pseudo-entries (no background location)
     * and falls back cleanly to the default city (Méru) if the saved city was removed.
     */
    fun resolveWidgetTargetCity(
        cities: List<fr.meteomeru.app.data.model.CityLocation>,
        preferredCityId: String?
    ): fr.meteomeru.app.data.model.CityLocation {
        val eligible = cities.filter { !it.isGps }
        if (!preferredCityId.isNullOrBlank()) {
            eligible.firstOrNull { it.id == preferredCityId }?.let { return it }
        }
        return eligible.firstOrNull { it.isDefault }
            ?: eligible.firstOrNull()
            ?: fr.meteomeru.app.data.model.CityLocation.MERU
    }
}
