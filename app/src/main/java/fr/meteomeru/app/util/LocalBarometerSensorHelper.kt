package fr.meteomeru.app.util

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import kotlin.math.round

/**
 * Zero-battery-drain hardware MEMS barometer reader:
 * wakes `Sensor.TYPE_PRESSURE` for a single short burst (~5 samples, 2.5s max) on foreground
 * entry, computes a median-filtered hPa reading, tracks session delta, and unregisters immediately.
 */
object LocalBarometerSensorHelper {

    private const val MIN_VALID_HPA = 650f
    private const val MAX_VALID_HPA = 1100f
    private const val BURST_SAMPLE_COUNT = 5
    private const val BURST_TIMEOUT_MS = 2500L
    private const val SAMPLE_THROTTLE_MS = 5L * 60_000L

    @Immutable
    data class BarometerReading(
        val pressureHpa: Double,
        val deltaHpa: Double?,
        val sampledAtMs: Long
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val sensorLock = Any()

    @Volatile
    private var activeSampleJob: Job? = null

    @Volatile
    private var lastAttemptAtMs: Long = 0L

    private val _readingFlow = MutableStateFlow<BarometerReading?>(null)
    val readingFlow: StateFlow<BarometerReading?> = _readingFlow.asStateFlow()

    /**
     * Pure median filter over plausible atmospheric pressures (850..1100 hPa), rounded to 0.1 hPa.
     */
    internal fun computeMedianValidPressure(samples: List<Float>): Double? {
        val valid = samples
            .asSequence()
            .filter { it.isFinite() && it in MIN_VALID_HPA..MAX_VALID_HPA }
            .sorted()
            .toList()
        if (valid.isEmpty()) return null
        val mid = valid.size / 2
        val rawMedian = if (valid.size % 2 == 1) {
            valid[mid].toDouble()
        } else {
            (valid[mid - 1].toDouble() + valid[mid].toDouble()) * 0.5
        }
        return round(rawMedian * 10.0) / 10.0
    }

    fun sampleOnceAsync(context: Context, force: Boolean = false) {
        val nowMs = System.currentTimeMillis()
        val appCtx = context.applicationContext ?: context
        synchronized(sensorLock) {
            if (!force && activeSampleJob?.isActive == true) return
            if (!force && (nowMs - lastAttemptAtMs) in 0L until SAMPLE_THROTTLE_MS && _readingFlow.value != null) {
                return
            }
            lastAttemptAtMs = nowMs
            activeSampleJob?.cancel()
            activeSampleJob = scope.launch {
                readSingleBurst(appCtx)
            }
        }
    }

    fun cancelPendingSample() {
        synchronized(sensorLock) {
            activeSampleJob?.cancel()
            activeSampleJob = null
        }
    }

    private suspend fun readSingleBurst(appContext: Context) {
        val sm = runCatching {
            appContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        }.getOrNull() ?: return
        val sensor = sm.getDefaultSensor(Sensor.TYPE_PRESSURE) ?: return

        val collected = ArrayList<Float>(BURST_SAMPLE_COUNT)
        val collectedLock = Any()
        val burstMedianHpa = withTimeoutOrNull(BURST_TIMEOUT_MS) {
            suspendCancellableCoroutine<Double?> { cont ->
                val listener = object : SensorEventListener {
                    override fun onSensorChanged(event: SensorEvent?) {
                        if (!cont.isActive) {
                            fr.meteomeru.app.util.runSuspendQuietly { sm.unregisterListener(this) }
                            return
                        }
                        val hpa = event?.values?.firstOrNull() ?: return
                        val shouldFinish = synchronized(collectedLock) {
                            if (hpa.isFinite() && hpa in MIN_VALID_HPA..MAX_VALID_HPA) {
                                collected.add(hpa)
                            }
                            collected.size >= BURST_SAMPLE_COUNT
                        }
                        if (shouldFinish && cont.isActive) {
                            fr.meteomeru.app.util.runSuspendQuietly { sm.unregisterListener(this) }
                            val snapshot = synchronized(collectedLock) { collected.toList() }
                            cont.resume(computeMedianValidPressure(snapshot))
                        }
                    }

                    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
                }
                cont.invokeOnCancellation {
                    fr.meteomeru.app.util.runSuspendQuietly { sm.unregisterListener(listener) }
                }
                if (!cont.isActive) return@suspendCancellableCoroutine
                val registered = runCatching {
                    sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
                }.getOrDefault(false)
                if (registered && !cont.isActive) {
                    fr.meteomeru.app.util.runSuspendQuietly { sm.unregisterListener(listener) }
                    return@suspendCancellableCoroutine
                }
                if (!registered && cont.isActive) {
                    cont.resume(null)
                }
            }
        }
        val medianHpa = burstMedianHpa ?: synchronized(collectedLock) {
            if (collected.isNotEmpty()) computeMedianValidPressure(collected.toList()) else null
        } ?: return

        val prev = _readingFlow.value
        val delta = prev?.let { round((medianHpa - it.pressureHpa) * 10.0) / 10.0 }
        _readingFlow.value = BarometerReading(
            pressureHpa = medianHpa,
            deltaHpa = delta,
            sampledAtMs = System.currentTimeMillis()
        )
    }
}
