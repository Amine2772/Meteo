package fr.meteomeru.app.ui.util

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.annotation.RequiresApi
import java.util.concurrent.atomic.AtomicLong

/**
 * Hardware-tuned tactile haptic waveforms (API 24–36+) with `VibrationEffect.Composition`
 * primitives on Android 12+ (API 31+) and graceful `HapticFeedbackConstants` fallbacks.
 */
object PremiumHaptics {

    internal const val THUNDER_COOLDOWN_MS: Long = 6_000L
    private val lastThunderRealtimeMs = AtomicLong(-THUNDER_COOLDOWN_MS)

    fun tick(view: View) {
        val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            HapticFeedbackConstants.SEGMENT_FREQUENT_TICK
        } else {
            HapticFeedbackConstants.CLOCK_TICK
        }
        view.performHapticFeedback(constant)
    }

    fun confirm(view: View) {
        val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.VIRTUAL_KEY
        }
        view.performHapticFeedback(constant)
    }

    @Suppress("DEPRECATION")
    fun snap(view: View) {
        val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            HapticFeedbackConstants.GESTURE_THRESHOLD_ACTIVATE
        } else {
            HapticFeedbackConstants.KEYBOARD_TAP
        }
        view.performHapticFeedback(constant)
    }

    fun toggle(view: View, enabled: Boolean) {
        val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            if (enabled) HapticFeedbackConstants.TOGGLE_ON else HapticFeedbackConstants.TOGGLE_OFF
        } else {
            HapticFeedbackConstants.CLOCK_TICK
        }
        view.performHapticFeedback(constant)
    }

    /**
     * Ultra-crisp crystalline micro-tick for Liquid Glass scrubbing & hourly detents.
     * Uses `PRIMITIVE_LOW_TICK` (0.45f) on API 31+ when supported, falling back to [tick].
     */
    fun crystallineTick(view: View) {
        val played = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            tryVibratePrimitives(
                context = view.context,
                primitiveIds = intArrayOf(VibrationEffect.Composition.PRIMITIVE_LOW_TICK),
                scales = floatArrayOf(0.45f)
            )
        } else {
            false
        }
        if (!played) {
            fr.meteomeru.app.util.runQuietly { tick(view) }
        }
    }

    /**
     * Crisp dual-stage magnetic lock-in haptic for segmented/anchor selection commits.
     * Uses `PRIMITIVE_CLICK` (0.65f) + `PRIMITIVE_LOW_TICK` (0.35f) on API 31+ when supported,
     * falling back to [snap].
     */
    fun magneticSnap(view: View) {
        val played = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            tryVibratePrimitives(
                context = view.context,
                primitiveIds = intArrayOf(
                    VibrationEffect.Composition.PRIMITIVE_CLICK,
                    VibrationEffect.Composition.PRIMITIVE_LOW_TICK
                ),
                scales = floatArrayOf(0.65f, 0.35f)
            )
        } else {
            false
        }
        if (!played) {
            fr.meteomeru.app.util.runQuietly { snap(view) }
        }
    }

    /**
     * Subtle deep thunder rumble synchronized with AGSL lightning flashes.
     * Uses `PRIMITIVE_THUD` (0.35f) on API 31+, rate-limited to at most once every 6 000 ms,
     * and completely silent when system haptic feedback is disabled.
     */
    fun thunderRumble(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        if (!isSystemHapticsEnabled(context)) return

        val now = runCatching { SystemClock.elapsedRealtime() }.getOrDefault(0L)
        while (true) {
            val prev = lastThunderRealtimeMs.get()
            if (now - prev < THUNDER_COOLDOWN_MS) return
            if (lastThunderRealtimeMs.compareAndSet(prev, now)) break
        }

        tryVibratePrimitives(
            context = context,
            primitiveIds = intArrayOf(VibrationEffect.Composition.PRIMITIVE_THUD),
            scales = floatArrayOf(0.35f)
        )
    }

    // HAPTIC_FEEDBACK_ENABLED remains the standard system toggle read on API < 33 and fallback paths.
    @Suppress("DEPRECATION")
    private fun isSystemHapticsEnabled(context: Context): Boolean = runCatching {
        Settings.System.getInt(
            context.contentResolver,
            Settings.System.HAPTIC_FEEDBACK_ENABLED,
            1
        ) != 0
    }.getOrDefault(false)

    @RequiresApi(Build.VERSION_CODES.S)
    private fun getDefaultVibrator(context: Context): Vibrator? = runCatching {
        val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
        manager?.defaultVibrator?.takeIf { it.hasVibrator() }
    }.getOrNull()

    // Every caller passes only validated VibrationEffect.Composition.PRIMITIVE_* constants, so the
    // Lint WrongConstant check on the spread IntArray is a false positive.
    @SuppressLint("WrongConstant")
    @RequiresApi(Build.VERSION_CODES.S)
    private fun tryVibratePrimitives(
        context: Context,
        primitiveIds: IntArray,
        scales: FloatArray
    ): Boolean {
        if (!isSystemHapticsEnabled(context)) return false
        return runCatching {
            val vibrator = getDefaultVibrator(context) ?: return@runCatching false
            if (!vibrator.areAllPrimitivesSupported(*primitiveIds)) return@runCatching false
            val composition = VibrationEffect.startComposition()
            for (i in primitiveIds.indices) {
                composition.addPrimitive(primitiveIds[i], scales[i])
            }
            vibrator.vibrate(composition.compose())
            true
        }.getOrDefault(false)
    }
}
