package fr.meteomeru.app.ui.util

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Process-wide zero-IPC-on-Main-Thread monitor for Android Power Save Mode, Animator Duration Scale,
 * and foreground Resumed state.
 *
 * ANR-safe guarantees:
 * - Registers a SINGLE BroadcastReceiver on `applicationContext` (never per-composable).
 * - Never registers per-composable `LifecycleEventObserver`s (which previously fired synchronous
 *   `ON_RESUME` -> `PowerManager` + `ContentResolver` Binder IPCs on the Main Thread for every
 *   card composed during a HorizontalPager city switch!).
 * - All system Binder queries (`PowerManager.isPowerSaveMode`, `Settings.Global.getFloat`) execute
 *   strictly on `Dispatchers.IO` and publish a single combined boolean [animationsAllowedFlow].
 */
object MotionPolicyMonitor {
    private val lock = Any()
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var isRegistered = false

    @Volatile
    private var isResumed = true

    @Volatile
    private var isPowerSaveMode = false

    @Volatile
    private var isAnimatorEnabled = true

    @Volatile
    private var lastRefreshMs = 0L

    private val _animationsAllowedFlow = MutableStateFlow(true)
    val animationsAllowedFlow: StateFlow<Boolean> = _animationsAllowedFlow.asStateFlow()

    private val _powerSaveModeFlow = MutableStateFlow(false)
    val powerSaveModeFlow: StateFlow<Boolean> = _powerSaveModeFlow.asStateFlow()

    private fun recomputeAllowedLocked() {
        if (_powerSaveModeFlow.value != isPowerSaveMode) {
            _powerSaveModeFlow.value = isPowerSaveMode
        }
        // Never kill UI animations, Liquid Glass, or OpenGL 3D when Android Battery Saver is on.
        // Callers can observe powerSaveModeFlow to gently lower GL frame rates instead.
        val next = isResumed && isAnimatorEnabled
        if (_animationsAllowedFlow.value != next) {
            _animationsAllowedFlow.value = next
        }
    }

    fun ensureInitialized(context: Context) {
        if (isRegistered) return
        val appContext = context.applicationContext ?: context
        val shouldStartAsyncInit: Boolean
        synchronized(lock) {
            if (isRegistered) return
            isRegistered = true
            shouldStartAsyncInit = true
        }
        if (shouldStartAsyncInit) {
            ioScope.launch {
                val powerReceiver = object : BroadcastReceiver() {
                    override fun onReceive(ctx: Context?, intent: Intent?) {
                        if (intent?.action == PowerManager.ACTION_POWER_SAVE_MODE_CHANGED) {
                            ioScope.launch {
                                val powerSave = queryPowerSaveMode(appContext)
                                synchronized(lock) {
                                    isPowerSaveMode = powerSave
                                    recomputeAllowedLocked()
                                }
                            }
                        }
                    }
                }
                fr.meteomeru.app.util.runSuspendQuietly {
                    ContextCompat.registerReceiver(
                        appContext,
                        powerReceiver,
                        IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
                        ContextCompat.RECEIVER_NOT_EXPORTED
                    )
                }
                refreshOffMainThread(appContext, force = true)
            }
        }
    }

    fun onAppResumed(context: Context) {
        synchronized(lock) {
            isResumed = true
            recomputeAllowedLocked()
        }
        val appContext = context.applicationContext ?: context
        ensureInitialized(appContext)
        ioScope.launch {
            refreshOffMainThread(appContext, force = false)
        }
    }

    fun onAppPaused() {
        synchronized(lock) {
            isResumed = false
            recomputeAllowedLocked()
        }
    }

    private fun refreshOffMainThread(appContext: Context, force: Boolean) {
        val now = SystemClock.elapsedRealtime()
        synchronized(lock) {
            if (!force && lastRefreshMs != 0L && (now - lastRefreshMs) < 1000L) return
            lastRefreshMs = now
        }
        val powerSave = queryPowerSaveMode(appContext)
        val animatorEnabled = queryAnimatorDurationScaleEnabled(appContext)
        synchronized(lock) {
            isPowerSaveMode = powerSave
            isAnimatorEnabled = animatorEnabled
            recomputeAllowedLocked()
        }
    }
}

/**
 * LTPO & lifecycle-aware motion policy for Jetpack Compose animations.
 *
 * Returns true when:
 * 1. The host app is in foreground RESUMED state, and
 * 2. System animations are NOT disabled (`Settings.Global.ANIMATOR_DURATION_SCALE != 0f`).
 *
 * Android Power Save Mode never disables Compose UI animations or OpenGL ES 3.0; callers
 * observe [rememberIsPowerSaveMode] / [MotionPolicyMonitor.powerSaveModeFlow] separately to
 * gently lower GL render cadence instead.
 *
 * Strictly 0 `DisposableEffect`s, 0 `LifecycleEventObserver`s, and 0 Main-Thread Binder IPCs
 * during city switches or 120 Hz scrolling.
 */
@Composable
fun rememberAreAnimationsAllowed(): Boolean {
    val context = LocalContext.current
    LaunchedEffect(context) {
        MotionPolicyMonitor.ensureInitialized(context)
    }
    val allowed by MotionPolicyMonitor.animationsAllowedFlow.collectAsStateWithLifecycle()
    return allowed
}

@Composable
fun rememberIsPowerSaveMode(): Boolean {
    val context = LocalContext.current
    LaunchedEffect(context) {
        MotionPolicyMonitor.ensureInitialized(context)
    }
    val powerSave by MotionPolicyMonitor.powerSaveModeFlow.collectAsStateWithLifecycle()
    return powerSave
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
