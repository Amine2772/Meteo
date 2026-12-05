package com.example.ui.util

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

/**
 * LTPO & Battery-aware motion policy for Jetpack Compose animations.
 *
 * Returns true ONLY when:
 * 1. The host Lifecycle is at least RESUMED (screen active in foreground),
 * 2. The device is NOT in Android Power Save Mode (`PowerManager.isPowerSaveMode`),
 * 3. System animations are NOT disabled (`Settings.Global.ANIMATOR_DURATION_SCALE != 0f`).
 *
 * Stopping infinite transitions when any of these conditions fails lets LTPO (1–120 Hz) displays
 * drop smoothly to low refresh rates and eliminates background GPU/battery drain.
 */
@Composable
fun rememberAreAnimationsAllowed(): Boolean {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var isResumed by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    var isPowerSaveMode by remember(context) {
        mutableStateOf(queryPowerSaveMode(context))
    }
    var isAnimatorEnabled by remember(context) {
        mutableStateOf(queryAnimatorDurationScaleEnabled(context))
    }

    DisposableEffect(lifecycleOwner, context) {
        val lifecycleObserver = LifecycleEventObserver { _, _ ->
            val resumed = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
            isResumed = resumed
            if (resumed) {
                // Re-read system settings when returning from Android Settings / Quick Settings
                isPowerSaveMode = queryPowerSaveMode(context)
                isAnimatorEnabled = queryAnimatorDurationScaleEnabled(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(lifecycleObserver)

        val powerReceiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent?.action == PowerManager.ACTION_POWER_SAVE_MODE_CHANGED) {
                    isPowerSaveMode = queryPowerSaveMode(context)
                }
            }
        }
        val filter = IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
        val registered = runCatching {
            context.applicationContext.registerReceiver(powerReceiver, filter)
            true
        }.getOrDefault(false)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
            if (registered) {
                runCatching { context.applicationContext.unregisterReceiver(powerReceiver) }
            }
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
