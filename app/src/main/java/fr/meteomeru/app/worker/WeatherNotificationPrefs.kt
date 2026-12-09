package fr.meteomeru.app.worker

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Persists user preferences and anti-spam cooldowns for local WorkManager weather alerts.
 */
object WeatherNotificationPrefs {

    private const val PREFS_NAME = "meteo_meru_notif_prefs"
    private const val KEY_ALERTS_ENABLED = "alerts_enabled"
    private const val KEY_VIGILANCE = "alert_vigilance"
    private const val KEY_RAIN_1H = "alert_rain_1h"
    private const val KEY_INVERSION = "alert_morning_inversion"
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

    @Volatile
    private var isInitialized = false

    fun init(context: Context) {
        if (isInitialized) return
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        _alertsEnabledFlow.value = prefs.getBoolean(KEY_ALERTS_ENABLED, false)
        _vigilanceAlertsFlow.value = prefs.getBoolean(KEY_VIGILANCE, true)
        _rainNextHourAlertsFlow.value = prefs.getBoolean(KEY_RAIN_1H, true)
        _morningInversionAlertsFlow.value = prefs.getBoolean(KEY_INVERSION, true)
        isInitialized = true
    }

    fun setAlertsEnabled(context: Context, enabled: Boolean) {
        _alertsEnabledFlow.value = enabled
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_ALERTS_ENABLED, enabled).apply()
    }

    fun setVigilanceAlerts(context: Context, enabled: Boolean) {
        _vigilanceAlertsFlow.value = enabled
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_VIGILANCE, enabled).apply()
    }

    fun setRainNextHourAlerts(context: Context, enabled: Boolean) {
        _rainNextHourAlertsFlow.value = enabled
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_RAIN_1H, enabled).apply()
    }

    fun setMorningInversionAlerts(context: Context, enabled: Boolean) {
        _morningInversionAlertsFlow.value = enabled
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_INVERSION, enabled).apply()
    }

    fun canNotify(context: Context, alertKey: String, cooldownMs: Long, nowMs: Long = System.currentTimeMillis()): Boolean {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val last = prefs.getLong("$KEY_LAST_PREFIX$alertKey", 0L)
        return (nowMs - last) >= cooldownMs
    }

    fun markNotified(context: Context, alertKey: String, nowMs: Long = System.currentTimeMillis()) {
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putLong("$KEY_LAST_PREFIX$alertKey", nowMs).commit()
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
        return (nowMs - lastMs) >= cooldownMs
    }

    fun markVigilanceNotified(
        context: Context,
        cityId: String,
        levelOrdinal: Int,
        nowMs: Long = System.currentTimeMillis()
    ) {
        val scopedKey = "vigilance_$cityId"
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putLong("$KEY_LAST_PREFIX$scopedKey", nowMs)
            .putInt("$KEY_LAST_VIG_LEVEL_PREFIX$cityId", levelOrdinal)
            .commit()
    }

    fun resetVigilanceLevelIfCalm(context: Context, cityId: String) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs.getInt("$KEY_LAST_VIG_LEVEL_PREFIX$cityId", 0) != 0) {
            prefs.edit().putInt("$KEY_LAST_VIG_LEVEL_PREFIX$cityId", 0).commit()
        }
    }
}
