package fr.meteomeru.app.ui.util

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Process-wide singleton cache for Android Power Save Mode and Animator Duration Scale.
 * Registers a SINGLE BroadcastReceiver on `applicationContext` instead of one per composable,
 * completely eliminating Binder IPC stalls and receiver churn during 120 Hz LazyColumn / Pager scrolls.
 */
private object GlobalMotionSettingsMonitor {
    private val lock = Any()
    @Volatile
    private var isRegistered = false

    private val _isPowerSaveModeFlow = MutableStateFlow(false)
    val isPowerSaveModeFlow: StateFlow<Boolean> = _isPowerSaveModeFlow.asStateFlow()

    private val _isAnimatorEnabledFlow = MutableStateFlow(true)
    val isAnimatorEnabledFlow: StateFlow<Boolean> = _isAnimatorEnabledFlow.asStateFlow()

    fun ensureInitialized(context: Context) {
        if (isRegistered) return
        val appContext = context.applicationContext ?: context
        synchronized(lock) {
            if (isRegistered) return
            _isPowerSaveModeFlow.value = queryPowerSaveMode(appContext)
            _isAnimatorEnabledFlow.value = queryAnimatorDurationScaleEnabled(appContext)

            val powerReceiver = object : BroadcastReceiver() {
                override fun onReceive(ctx: Context?, intent: Intent?) {
                    if (intent?.action == PowerManager.ACTION_POWER_SAVE_MODE_CHANGED) {
                        _isPowerSaveModeFlow.value = queryPowerSaveMode(appContext)
                    }
                }
            }
            runCatching {
                appContext.registerReceiver(
                    powerReceiver,
                    IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
                )
            }
            isRegistered = true
        }
    }

    fun refresh(context: Context) {
        val appContext = context.applicationContext ?: context
        _isPowerSaveModeFlow.value = queryPowerSaveMode(appContext)
        _isAnimatorEnabledFlow.value = queryAnimatorDurationScaleEnabled(appContext)
    }
}

/**
 * LTPO & Battery-aware motion policy for Jetpack Compose animations.
 *
 * Returns true ONLY when:
 * 1. The host Lifecycle is at least RESUMED (screen active in foreground),
 * 2. The device is NOT in Android Power Save Mode (`PowerManager.isPowerSaveMode`),
 * 3. System animations are NOT disabled (`Settings.Global.ANIMATOR_DURATION_SCALE != 0f`).
 *
 * Uses a single process-wide [GlobalMotionSettingsMonitor] so calling this composable inside
 * multiple cards triggers zero Binder IPCs and zero BroadcastReceiver registrations while scrolling.
 */
@Composable
fun rememberAreAnimationsAllowed(): Boolean {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    remember(context) {
        GlobalMotionSettingsMonitor.ensureInitialized(context)
        true
    }

    val isPowerSaveMode by GlobalMotionSettingsMonitor.isPowerSaveModeFlow.collectAsStateWithLifecycle()
    val isAnimatorEnabled by GlobalMotionSettingsMonitor.isAnimatorEnabledFlow.collectAsStateWithLifecycle()

    var isResumed by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }

    DisposableEffect(lifecycleOwner) {
        val lifecycleObserver = LifecycleEventObserver { _, _ ->
            val resumed = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
            isResumed = resumed
            if (resumed) {
                // Re-read system settings when returning from Android Settings / Quick Settings
                GlobalMotionSettingsMonitor.refresh(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
        }
    }

    return isResumed && !isPowerSaveMode && isAnimatorEnabled
}

internal fun queryPowerSaveMode(context: Context): Boolean {
    return runCatching {
        val pm = context.applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
        pm?.isPowerSaveMode == true
    }.getOrDefault(false)
}

internal fun queryAnimatorDurationScaleEnabled(context: Context): Boolean {
    return runCatching {
        val scale = Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f
        )
        scale > 0f
    }.getOrDefault(true)
}
