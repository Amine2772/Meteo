package fr.meteomeru.app.worker

import android.annotation.SuppressLint
import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Persists user preferences and anti-spam cooldowns for local WorkManager weather alerts.
 */
object WeatherNotificationPrefs {

    private const val PREFS_NAME = "meteo_meru_notif_prefs"
    private const val KEY_ALERTS_ENABLED = "alerts_enabled"
    private const val KEY_VIGILANCE = "alert_vigilance"
    private const val KEY_RAIN_1H = "alert_rain_1h"
    private const val KEY_INVERSION = "alert_morning_inversion"
    private const val KEY_ASTRO_AURORA = "alert_astro_aurora"
    private const val KEY_LAST_PREFIX = "last_notified_"
    private const val KEY_LAST_VIG_LEVEL_PREFIX = "last_vigilance_level_"

    private val _alertsEnabledFlow = MutableStateFlow(false)
    val alertsEnabledFlow: StateFlow<Boolean> = _alertsEnabledFlow.asStateFlow()

    private val _vigilanceAlertsFlow = MutableStateFlow(true)
    val vigilanceAlertsFlow: StateFlow<Boolean> = _vigilanceAlertsFlow.asStateFlow()

    private val _rainNextHourAlertsFlow = MutableStateFlow(true)
    val rainNextHourAlertsFlow: StateFlow<Boolean> = _rainNextHourAlertsFlow.asStateFlow()

    private val _morningInversionAlertsFlow = MutableStateFlow(true)
    val morningInversionAlertsFlow: StateFlow<Boolean> = _morningInversionAlertsFlow.asStateFlow()

    private val _astroAuroraAlertsFlow = MutableStateFlow(true)
    val astroAuroraAlertsFlow: StateFlow<Boolean> = _astroAuroraAlertsFlow.asStateFlow()

    /** Canonical alias for the "Clear Sky / Aurora Window" alert preference toggle. */
    val astroAlertsEnabledFlow: StateFlow<Boolean> = _astroAuroraAlertsFlow.asStateFlow()

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    private val initLock = Any()
    private val modifiedKeysBeforeInit = HashSet<String>()

    @Volatile
    private var isInitialized = false

    fun init(context: Context) {
        if (isInitialized) return
        val appContext = context.applicationContext ?: context
        val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val savedAlerts = prefs.getBoolean(KEY_ALERTS_ENABLED, false)
        val savedVigilance = prefs.getBoolean(KEY_VIGILANCE, true)
        val savedRain = prefs.getBoolean(KEY_RAIN_1H, true)
        val savedInversion = prefs.getBoolean(KEY_INVERSION, true)
        val savedAstroAurora = prefs.getBoolean(KEY_ASTRO_AURORA, true)
        synchronized(initLock) {
            if (isInitialized) return
            if (KEY_ALERTS_ENABLED !in modifiedKeysBeforeInit) _alertsEnabledFlow.value = savedAlerts
            if (KEY_VIGILANCE !in modifiedKeysBeforeInit) _vigilanceAlertsFlow.value = savedVigilance
            if (KEY_RAIN_1H !in modifiedKeysBeforeInit) _rainNextHourAlertsFlow.value = savedRain
            if (KEY_INVERSION !in modifiedKeysBeforeInit) _morningInversionAlertsFlow.value = savedInversion
            if (KEY_ASTRO_AURORA !in modifiedKeysBeforeInit) _astroAuroraAlertsFlow.value = savedAstroAurora
            modifiedKeysBeforeInit.clear()
            isInitialized = true
        }
    }

    private fun updatePrefBool(context: Context, key: String, value: Boolean, flow: MutableStateFlow<Boolean>) {
        synchronized(initLock) {
            if (!isInitialized) modifiedKeysBeforeInit.add(key)
        }
        flow.value = value
        val appContext = context.applicationContext ?: context
        ioScope.launch {
            fr.meteomeru.app.util.runSuspendQuietly {
                appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit { putBoolean(key, value) }
            }
        }
    }

    fun setAlertsEnabled(context: Context, enabled: Boolean) =
        updatePrefBool(context, KEY_ALERTS_ENABLED, enabled, _alertsEnabledFlow)

    fun setVigilanceAlerts(context: Context, enabled: Boolean) =
        updatePrefBool(context, KEY_VIGILANCE, enabled, _vigilanceAlertsFlow)

    fun setRainNextHourAlerts(context: Context, enabled: Boolean) =
        updatePrefBool(context, KEY_RAIN_1H, enabled, _rainNextHourAlertsFlow)

    fun setMorningInversionAlerts(context: Context, enabled: Boolean) =
        updatePrefBool(context, KEY_INVERSION, enabled, _morningInversionAlertsFlow)

    fun setAstroAuroraAlerts(context: Context, enabled: Boolean) =
        updatePrefBool(context, KEY_ASTRO_AURORA, enabled, _astroAuroraAlertsFlow)

    fun setAstroAlertsEnabled(context: Context, enabled: Boolean) =
        setAstroAuroraAlerts(context, enabled)

    fun canNotify(context: Context, alertKey: String, cooldownMs: Long, nowMs: Long = System.currentTimeMillis()): Boolean {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val last = prefs.getLong("$KEY_LAST_PREFIX$alertKey", 0L)
        if (last <= 0L || nowMs < last) return true
        return (nowMs - last) >= cooldownMs
    }

    @SuppressLint("ApplySharedPref")
    fun markNotified(context: Context, alertKey: String, nowMs: Long = System.currentTimeMillis()) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit(commit = true) { putLong("$KEY_LAST_PREFIX$alertKey", nowMs) }
    }

    /**
     * Evaluates vigilance cooldown per city while ALWAYS allowing an immediate escalation
     * (e.g. Vigilance Orange -> Vigilance ROUGE) even inside the 6-hour cooldown window.
     */
    fun canNotifyVigilance(
        context: Context,
        cityId: String,
        levelOrdinal: Int,
        cooldownMs: Long,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val scopedKey = "vigilance_$cityId"
        val lastLevel = prefs.getInt("$KEY_LAST_VIG_LEVEL_PREFIX$cityId", 0)
        if (levelOrdinal > lastLevel) return true
        val lastMs = prefs.getLong("$KEY_LAST_PREFIX$scopedKey", 0L)
        if (lastMs <= 0L || nowMs < lastMs) return true
        return (nowMs - lastMs) >= cooldownMs
    }

    @SuppressLint("ApplySharedPref")
    fun markVigilanceNotified(
        context: Context,
        cityId: String,
        levelOrdinal: Int,
        nowMs: Long = System.currentTimeMillis()
    ) {
        val scopedKey = "vigilance_$cityId"
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit(commit = true) {
                putLong("$KEY_LAST_PREFIX$scopedKey", nowMs)
                putInt("$KEY_LAST_VIG_LEVEL_PREFIX$cityId", levelOrdinal)
            }
    }

    @SuppressLint("ApplySharedPref")
    fun resetVigilanceLevelIfCalm(context: Context, cityId: String) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs.getInt("$KEY_LAST_VIG_LEVEL_PREFIX$cityId", 0) != 0) {
            prefs.edit(commit = true) { putInt("$KEY_LAST_VIG_LEVEL_PREFIX$cityId", 0) }
        }
    }
}
