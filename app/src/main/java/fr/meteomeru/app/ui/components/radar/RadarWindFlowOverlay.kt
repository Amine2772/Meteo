package fr.meteomeru.app.ui.components.radar

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import fr.meteomeru.app.ui.util.rememberIsPowerSaveMode
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal const val WIND_STREAMLINE_COUNT = 30
internal const val WIND_FLOW_MIN_SPEED_KMH = 3.0
internal const val WIND_FLOW_DEFAULT_ON_KMH = 5.0
private const val WIND_TRAIL_SEGMENTS = 6

@Immutable
internal data class WindFlowVector(
    val dirX: Float,
    val dirY: Float,
    val flowAngleDeg: Int,
    val speedNormalized: Float
)

/**
 * Resolves a unit screen-space flow direction vector and normalized speed from meteorological
 * wind data. Because meteorological wind direction indicates where the wind is blowing FROM,
 * the flow vector points downwind at `(windDirectionDeg + 180) % 360`.
 * Never produces NaN or Infinity.
 */
internal fun resolveWindFlowVector(
    windDirectionDeg: Int,
    windSpeedKmh: Double
): WindFlowVector {
    val flowAngleDeg = ((windDirectionDeg % 360) + 360 + 180) % 360
    val rad = Math.toRadians(flowAngleDeg.toDouble())
    val rawX = sin(rad).toFloat()
    val rawY = -cos(rad).toFloat()
    val safeX = if (rawX.isFinite()) rawX else 0f
    val safeY = if (rawY.isFinite()) rawY else 0f
    val speedNorm = if (windSpeedKmh.isFinite() && windSpeedKmh > 0.0) {
        (windSpeedKmh / 60.0).toFloat().coerceIn(0f, 1f)
    } else {
        0f
    }
    return WindFlowVector(
        dirX = safeX,
        dirY = safeY,
        flowAngleDeg = flowAngleDeg,
        speedNormalized = speedNorm
    )
}

/**
 * Pre-allocated streamline particle pool backed by primitive FloatArrays for zero per-frame
 * heap allocations during radar wind flow animation.
 */
internal class WindFlowParticlePool(
    val count: Int = WIND_STREAMLINE_COUNT,
    initialSeed: Int = 0x5A3C9E17
) {
    val x = FloatArray(count)
    val y = FloatArray(count)
    val age = FloatArray(count)
    val life = FloatArray(count)
    val speedScale = FloatArray(count)
    val curvePhase = FloatArray(count)
    val curveAmp = FloatArray(count)

    private var seed: Int = if (initialSeed == 0) 1 else initialSeed

    init {
        for (i in 0 until count) {
            respawn(i, staggerAge = true)
        }
    }

    private fun nextUnitFloat(): Float {
        var s = seed
        s = s xor (s shl 13)
        s = s xor (s ushr 17)
        s = s xor (s shl 5)
        seed = s
        return (s ushr 8).toFloat() / 16777216f
    }

    private fun respawn(i: Int, staggerAge: Boolean) {
        x[i] = nextUnitFloat()
        y[i] = nextUnitFloat()
        age[i] = if (staggerAge) nextUnitFloat() else 0f
        life[i] = 1.6f + nextUnitFloat() * 1.8f
        speedScale[i] = 0.72f + nextUnitFloat() * 0.62f
        curvePhase[i] = nextUnitFloat() * (2f * PI.toFloat())
        curveAmp[i] = (nextUnitFloat() - 0.5f) * 0.045f
    }

    fun step(dtSec: Float, vector: WindFlowVector) {
        val safeDt = if (dtSec.isFinite()) dtSec.coerceIn(0.005f, 0.08f) else 0.032f
        val baseSpeed = 0.06f + vector.speedNormalized * 0.24f
        val perpX = -vector.dirY
        val perpY = vector.dirX

        for (i in 0 until count) {
            val nextAge = age[i] + safeDt / life[i]
            if (nextAge >= 1f) {
                respawn(i, staggerAge = false)
                continue
            }
            age[i] = nextAge
            val move = baseSpeed * speedScale[i] * safeDt
            val curl = sin(curvePhase[i] + nextAge * 5.0f) * curveAmp[i] * safeDt
            var nx = x[i] + vector.dirX * move + perpX * curl
            var ny = y[i] + vector.dirY * move + perpY * curl

            if (nx < -0.06f) nx += 1.12f else if (nx > 1.06f) nx -= 1.12f
            if (ny < -0.06f) ny += 1.12f else if (ny > 1.06f) ny -= 1.12f

            x[i] = nx
            y[i] = ny
        }
    }
}

/**
 * Lightweight Windy-inspired animated wind streamline overlay using zero network calls and
 * LTPO-paced 32ms ticks. Automatically pauses when inactive, animations are disabled, or wind
 * speed is below [WIND_FLOW_MIN_SPEED_KMH].
 */
@Composable
internal fun RadarWindFlowOverlay(
    windSpeedKmh: Double,
    windDirectionDeg: Int,
    isActive: Boolean,
    animationsAllowed: Boolean,
    modifier: Modifier = Modifier,
    lineColor: Color = Color(0xFFC7EAFF)
) {
    val vector = remember(windDirectionDeg, windSpeedKmh) {
        resolveWindFlowVector(windDirectionDeg, windSpeedKmh)
    }
    val pool = remember { WindFlowParticlePool(WIND_STREAMLINE_COUNT) }
    var tick by remember { mutableIntStateOf(0) }

    val isPowerSaveMode = rememberIsPowerSaveMode()
    val frameDelayMs = if (isPowerSaveMode) 64L else 32L

    val canAnimate = isActive &&
        animationsAllowed &&
        windSpeedKmh.isFinite() &&
        windSpeedKmh >= WIND_FLOW_MIN_SPEED_KMH

    LaunchedEffect(canAnimate, vector, frameDelayMs) {
        if (!canAnimate) return@LaunchedEffect
        var lastNs = System.nanoTime()
        while (true) {
            delay(frameDelayMs)
            val nowNs = withFrameNanos { it }
            val dtSec = ((nowNs - lastNs) / 1_000_000_000f).coerceIn(0.01f, 0.08f)
            lastNs = nowNs
            pool.step(dtSec, vector)
            tick++
        }
    }

    if (!windSpeedKmh.isFinite() || windSpeedKmh < WIND_FLOW_MIN_SPEED_KMH) return

    Canvas(modifier = modifier) {
        // Defer tick read to draw phase so animation never triggers Compose recomposition.
        @Suppress("UNUSED_VARIABLE")
        val frame = tick
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        val perpX = -vector.dirY
        val perpY = vector.dirX
        val trailLenPx = (16f + vector.speedNormalized * 34f) * density
        val maxAlpha = (0.28f + vector.speedNormalized * 0.34f).coerceIn(0.28f, 0.62f)
        val strokeBasePx = (1.15f + vector.speedNormalized * 0.65f) * density

        for (i in 0 until pool.count) {
            val headX = pool.x[i] * w
            val headY = pool.y[i] * h
            val lifeFade = sin(pool.age[i] * PI.toFloat()).coerceIn(0f, 1f)
            if (lifeFade < 0.04f) continue

            val particleTrail = trailLenPx * pool.speedScale[i]
            val phase = pool.curvePhase[i] + pool.age[i] * 5.0f
            val ampPx = pool.curveAmp[i] * w * 0.42f

            var prevX = headX
            var prevY = headY
            for (s in 1..WIND_TRAIL_SEGMENTS) {
                val frac = s.toFloat() / WIND_TRAIL_SEGMENTS
                val backDist = particleTrail * frac
                val curveOffset = sin(phase - frac * 2.1f) * ampPx * frac
                val segX = headX - vector.dirX * backDist + perpX * curveOffset
                val segY = headY - vector.dirY * backDist + perpY * curveOffset
                val segAlpha = maxAlpha * lifeFade * (1f - frac * 0.85f)
                val segWidth = strokeBasePx * (1f - frac * 0.55f)

                if (segAlpha > 0.02f) {
                    drawLine(
                        color = lineColor.copy(alpha = segAlpha),
                        start = Offset(prevX, prevY),
                        end = Offset(segX, segY),
                        strokeWidth = segWidth,
                        cap = StrokeCap.Round
                    )
                }
                prevX = segX
                prevY = segY
            }
        }
    }
}
