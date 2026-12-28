package fr.meteomeru.app.ui.components

import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES30
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Choreographer
import androidx.compose.runtime.Stable
import androidx.compose.ui.graphics.Color
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.locks.LockSupport
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Immutable thread-safe snapshot handed lock-free from Compose UI thread to the dedicated
 * OpenGL ES 3.0 render thread via a `@Volatile` reference.
 */
internal data class WeatherGlSceneState(
    val scene: WeatherAtmosphereScene,
    val isDay: Boolean,
    val isLightTheme: Boolean,
    val windSpeedKmh: Float,
    val windDirectionDegrees: Int,
    val rainIntensityTier: Int,
    val isHeavySnow: Boolean,
    val isStormHail: Boolean,
    val isDenseFog: Boolean,
    val isFreezingFog: Boolean,
    val isDenseOvercastNight: Boolean,
    val lightNormX: Float,
    val lightNormY: Float,
    val moonPhaseFraction: Float,
    val shaderParams: AtmosphereAgslShader.SceneShaderParams,
    val audioThunderSignal: Long,
    val auroraIntensity: Float = 0f
)

/**
 * Zero-allocation 3D perspective precipitation simulator (rain, hail/freezing rain, storm, snow).
 * All particle state lives in pre-allocated flat FloatArrays and writes directly into a reusable
 * direct FloatBuffer — zero GC heap allocations per frame.
 */
internal class GlPrecip3DSim(val capacity: Int = 320) {
    val x = FloatArray(capacity)
    val y = FloatArray(capacity)
    val z = FloatArray(capacity)
    val speed = FloatArray(capacity)
    val size = FloatArray(capacity)
    val alpha = FloatArray(capacity)
    val phase = FloatArray(capacity)
    val freq2 = FloatArray(capacity)
    val phase2 = FloatArray(capacity)
    val spin = FloatArray(capacity)
    val angle = FloatArray(capacity)

    private var rngState: Int = 0x5A17C391

    init {
        resetDistribution()
    }

    private fun nextFloat01(): Float {
        var s = rngState
        s = s xor (s shl 13)
        s = s xor (s ushr 17)
        s = s xor (s shl 5)
        rngState = s
        return ((s and 0x7FFFFFFF).toFloat() / 2147483647.0f)
    }

    private fun resetDistribution() {
        for (i in 0 until capacity) {
            // Bias z across [1.4 .. 14.0] with rich mid-depth density
            val u = nextFloat01()
            val zi = 1.4f + (u * u * 0.45f + u * 0.55f) * 12.6f
            z[i] = zi
            val halfY = zi / FOCAL_LENGTH
            val halfX = halfY * 0.9f
            x[i] = (nextFloat01() * 2f - 1f) * halfX * 1.4f
            y[i] = (nextFloat01() * 2f - 1f) * halfY * 1.2f
            speed[i] = 0.72f + nextFloat01() * 0.78f
            size[i] = 0.75f + nextFloat01() * 0.70f
            alpha[i] = 0.45f + nextFloat01() * 0.50f
            phase[i] = nextFloat01() * ATMOSPHERE_TWO_PI
            freq2[i] = 1.3f + nextFloat01() * 1.6f
            phase2[i] = nextFloat01() * ATMOSPHERE_TWO_PI
            val dir = if (i and 1 == 0) 1f else -1f
            spin[i] = dir * (0.9f + nextFloat01() * 2.4f)
            angle[i] = nextFloat01() * ATMOSPHERE_TWO_PI
        }
    }

    /**
     * Advances 3D perspective rain / hail / storm particles and emits stretched camera-facing
     * quads into [outVerts]. Returns the number of quads written.
     */
    fun stepAndEmitRain(
        dt: Float,
        elapsed: Float,
        widthPx: Float,
        heightPx: Float,
        density: Float,
        windSpeedKmh: Float,
        windDirDeg: Int,
        intensityTier: Int,
        includeHail: Boolean,
        lightningBoost: Float,
        outVerts: FloatBuffer
    ): Int {
        outVerts.clear()
        val safeDt = if (dt.isFinite()) dt.coerceIn(0f, 0.25f) else 0f
        val safeElapsed = if (elapsed.isFinite()) elapsed else 0f
        val safeDensity = if (density.isFinite()) density.coerceIn(0.5f, 6f) else 1f
        val safeBoost = if (lightningBoost.isFinite()) lightningBoost.coerceIn(0f, 1f) else 0f
        val safeW = if (widthPx.isFinite()) widthPx.coerceAtLeast(1f) else 1f
        val safeH = if (heightPx.isFinite()) heightPx.coerceAtLeast(1f) else 1f
        val aspect = safeW / safeH
        val invW2 = 2f / safeW
        val invH2 = 2f / safeH

        val rainCount = when (intensityTier) {
            2 -> 296
            1 -> 220
            else -> 144
        }.coerceAtMost(capacity - MIST_BOUNCE_COUNT)

        val speedScale = when (intensityTier) {
            2 -> 1.45f
            1 -> 1.15f
            else -> 0.88f
        }
        val safeWind = if (windSpeedKmh.isFinite()) windSpeedKmh.coerceIn(0f, 110f) else 14f
        val gust = 1.0f + sin(safeElapsed * 0.52f) * 0.14f + sin(safeElapsed * 1.24f) * 0.06f
        val dirRad = windDirDeg * (ATMOSPHERE_PI / 180f)
        val eastWest = -sin(dirRad)
        val slantDir = if (abs(eastWest) < 0.22f) 0.34f else eastWest
        val windVx = slantDir * (1.2f + (safeWind / 24f).coerceIn(0f, 3.2f) * 2.1f) * gust
        val windVz = cos(dirRad) * (safeWind / 60f).coerceIn(0f, 0.9f) * 0.8f

        var quadCount = 0
        for (i in 0 until rainCount) {
            val isHailPellet = includeHail && (i and 3 == 0)
            val fallVy = -speed[i] * (if (isHailPellet) 12.5f else 13.8f) * speedScale

            var px = x[i] + windVx * safeDt
            var py = y[i] + fallVy * safeDt
            var pz = z[i] + windVz * safeDt

            if (pz < Z_MIN) pz = Z_MAX - 0.2f
            else if (pz > Z_MAX) pz = Z_MIN + 0.2f

            val halfY = pz / FOCAL_LENGTH
            val halfX = halfY * aspect

            if (py < -halfY * 1.18f) {
                py = halfY * (1.06f + nextFloat01() * 0.24f)
                px = (nextFloat01() * 2f - 1f) * halfX * 1.35f
            }
            val wrapX = halfX * 1.45f
            if (px > wrapX) px -= wrapX * 2f
            else if (px < -wrapX) px += wrapX * 2f

            x[i] = px
            y[i] = py
            z[i] = pz

            // Project head (leading bottom tip) into NDC
            val invZ = 1f / pz
            val headNdcX = (px * FOCAL_LENGTH * invZ) / aspect
            val headNdcY = py * FOCAL_LENGTH * invZ
            if (headNdcX < -1.15f || headNdcX > 1.15f || headNdcY < -1.25f || headNdcY > 1.25f) {
                continue
            }

            // Depth normalized [0 = near, 1 = far] for soft atmospheric DOF fade
            val depthNorm = ((pz - Z_MIN) / (Z_MAX - Z_MIN)).coerceIn(0f, 1f)
            val dofFade = (1f - depthNorm * 0.68f).coerceIn(0.24f, 1f)
            val dropAlpha = (alpha[i] * dofFade + safeBoost * 0.18f).coerceIn(0.16f, 0.94f)

            if (isHailPellet) {
                val rPx = (2.1f + (1f - depthNorm) * 3.8f) * size[i] * safeDensity
                val rx = rPx * invW2
                val ry = rPx * invH2
                val rot = angle[i] + safeElapsed * spin[i] * 3.6f
                emitAxisAlignedQuad(
                    outVerts = outVerts,
                    cx = headNdcX,
                    cy = headNdcY,
                    halfW = rx,
                    halfH = ry,
                    alpha = (dropAlpha * 1.12f).coerceAtMost(0.98f),
                    depth = depthNorm,
                    kind = 1f,
                    rot = rot
                )
                quadCount++
            } else {
                // Project trailing tail along true 3D velocity vector
                val streakDt = (0.022f + size[i] * 0.015f) * (if (intensityTier >= 2) 1.18f else 1.0f)
                val tx = px - windVx * streakDt
                val ty = py - fallVy * streakDt
                val tz = (pz - windVz * streakDt).coerceAtLeast(0.9f)
                var tailNdcX = (tx * FOCAL_LENGTH / tz) / aspect
                var tailNdcY = ty * FOCAL_LENGTH / tz

                val dPxX = (headNdcX - tailNdcX) * safeW * 0.5f
                val dPxY = (headNdcY - tailNdcY) * safeH * 0.5f
                val rawLenPx = sqrt(dPxX * dPxX + dPxY * dPxY).coerceAtLeast(1f)
                val maxStreakPx = (34f + (1f - depthNorm) * 28f) * safeDensity
                val ux = dPxX / rawLenPx
                val uy = dPxY / rawLenPx
                if (rawLenPx > maxStreakPx) {
                    tailNdcX = headNdcX - ux * maxStreakPx * invW2
                    tailNdcY = headNdcY - uy * maxStreakPx * invH2
                }
                val perpPxX = -uy
                val perpPxY = ux

                // Perspective-scaled drop thickness (crisp & natural, never bulky)
                val halfThickPx = ((0.65f + (1f - depthNorm) * 1.35f) * safeDensity).coerceIn(0.65f, 3.6f * safeDensity)
                val offX = perpPxX * halfThickPx * invW2
                val offY = perpPxY * halfThickPx * invH2

                // Quad vertices: v0=tail-L, v1=tail-R, v2=head-R, v3=head-L
                // vUv.y = 0 at tail, 1 at bright leading drop head
                putPrecipVertex(outVerts, tailNdcX - offX, tailNdcY - offY, 0f, 0f, dropAlpha, depthNorm, 0f, 0f)
                putPrecipVertex(outVerts, tailNdcX + offX, tailNdcY + offY, 1f, 0f, dropAlpha, depthNorm, 0f, 0f)
                putPrecipVertex(outVerts, headNdcX + offX, headNdcY + offY, 1f, 1f, dropAlpha, depthNorm, 0f, 0f)
                putPrecipVertex(outVerts, headNdcX - offX, headNdcY - offY, 0f, 1f, dropAlpha, depthNorm, 0f, 0f)
                quadCount++
            }
        }

        // Subtle bottom mist bounce puffs near the lower viewport edge
        val mistStart = capacity - MIST_BOUNCE_COUNT
        val mistBoost = when (intensityTier) {
            2 -> 0.24f
            1 -> 0.16f
            else -> 0.10f
        }
        for (m in 0 until MIST_BOUNCE_COUNT) {
            val idx = mistStart + m
            val cycle = (safeElapsed * (0.55f + (m % 5) * 0.12f) + phase[idx]) % ATMOSPHERE_TWO_PI
            val pulse = (sin(cycle) * 0.5f + 0.5f)
            val mx = (((m.toFloat() / MIST_BOUNCE_COUNT) * 2.1f - 1.05f) + sin(safeElapsed * 0.22f + phase[idx]) * 0.08f)
            val my = -0.96f + pulse * 0.09f
            val rPx = (16f + (m % 4) * 9f) * safeDensity
            emitAxisAlignedQuad(
                outVerts = outVerts,
                cx = mx,
                cy = my,
                halfW = rPx * invW2,
                halfH = rPx * 0.58f * invH2,
                alpha = (mistBoost * (0.45f + 0.55f * pulse) + safeBoost * 0.08f).coerceAtMost(0.36f),
                depth = 0.5f,
                kind = 5f,
                rot = 0f
            )
            quadCount++
        }

        outVerts.flip()
        return quadCount
    }

    /**
     * Advances 220 3D swirling snowflakes with dual-harmonic turbulence and emits perspective quads:
     * far pinpoint specks, mid rotating hexagonal crystals, and near soft bokeh discs.
     */
    fun stepAndEmitSnow(
        dt: Float,
        elapsed: Float,
        widthPx: Float,
        heightPx: Float,
        density: Float,
        windSpeedKmh: Float,
        windDirDeg: Int,
        heavySnow: Boolean,
        outVerts: FloatBuffer
    ): Int {
        outVerts.clear()
        val safeDt = if (dt.isFinite()) dt.coerceIn(0f, 0.25f) else 0f
        val safeElapsed = if (elapsed.isFinite()) elapsed else 0f
        val safeDensity = if (density.isFinite()) density.coerceIn(0.5f, 6f) else 1f
        val safeW = if (widthPx.isFinite()) widthPx.coerceAtLeast(1f) else 1f
        val safeH = if (heightPx.isFinite()) heightPx.coerceAtLeast(1f) else 1f
        val aspect = safeW / safeH
        val invW2 = 2f / safeW
        val invH2 = 2f / safeH

        val snowCount = (if (heavySnow) 220 else 175).coerceAtMost(capacity)
        val safeWind = if (windSpeedKmh.isFinite()) windSpeedKmh.coerceIn(0f, 80f) else 8f
        val dirRad = windDirDeg * (ATMOSPHERE_PI / 180f)
        val windX = -sin(dirRad) * (safeWind / 22f).coerceIn(0f, 2.2f) * 0.72f
        val speedMul = if (heavySnow) 1.24f else 1.0f

        var quadCount = 0
        for (i in 0 until snowCount) {
            val pzCur = z[i]
            val fallVy = -(0.62f + speed[i] * 0.85f) * speedMul
            val turbX = sin(safeElapsed * (0.85f + speed[i] * 0.40f) + phase[i]) * 0.52f +
                cos(safeElapsed * freq2[i] + phase2[i]) * 0.26f + windX
            val turbZ = cos(safeElapsed * 0.55f + phase2[i]) * 0.20f

            var px = x[i] + turbX * safeDt
            var py = y[i] + fallVy * safeDt
            var pz = pzCur + turbZ * safeDt

            if (pz < 1.5f) pz = 13.5f
            else if (pz > 13.5f) pz = 1.5f

            val halfY = pz / FOCAL_LENGTH
            val halfX = halfY * aspect

            if (py < -halfY * 1.16f) {
                py = halfY * (1.06f + nextFloat01() * 0.20f)
                px = (nextFloat01() * 2f - 1f) * halfX * 1.25f
            }
            val wrapX = halfX * 1.32f
            if (px > wrapX) px -= wrapX * 2f
            else if (px < -wrapX) px += wrapX * 2f

            x[i] = px
            y[i] = py
            z[i] = pz

            val invZ = 1f / pz
            val ndcX = (px * FOCAL_LENGTH * invZ) / aspect
            val ndcY = py * FOCAL_LENGTH * invZ
            if (ndcX < -1.15f || ndcX > 1.15f || ndcY < -1.15f || ndcY > 1.15f) {
                continue
            }

            val depthNorm = ((pz - 1.5f) / 12.0f).coerceIn(0f, 1f)
            val kind: Float
            val radiusPx: Float
            val flakeAlpha: Float
            val rot: Float

            if (pz > 8.6f) {
                // Far plane: crisp pinpoint specks
                kind = 2f
                radiusPx = (1.1f + (1f - depthNorm) * 1.5f) * size[i] * safeDensity
                flakeAlpha = (alpha[i] * (0.40f + (1f - depthNorm) * 0.50f)).coerceIn(0.22f, 0.78f)
                rot = 0f
            } else if (pz < 2.55f) {
                // Near foreground: soft out-of-focus bokeh flakes
                kind = 4f
                radiusPx = (5.2f + (2.55f - pz) * 4.2f) * size[i] * safeDensity
                flakeAlpha = (alpha[i] * 0.42f).coerceIn(0.16f, 0.48f)
                rot = 0f
            } else {
                // Mid plane: rotating crisp hexagonal dendritic crystal
                kind = 3f
                val midScale = (1f / pz) * 20.5f
                radiusPx = (midScale * size[i] * safeDensity).coerceIn(2.6f * safeDensity, 7.6f * safeDensity)
                flakeAlpha = (alpha[i] * (0.62f + (1f - depthNorm) * 0.36f)).coerceIn(0.42f, 0.96f)
                rot = angle[i] + safeElapsed * spin[i] * 0.65f
            }

            emitAxisAlignedQuad(
                outVerts = outVerts,
                cx = ndcX,
                cy = ndcY,
                halfW = radiusPx * invW2,
                halfH = radiusPx * invH2,
                alpha = flakeAlpha,
                depth = depthNorm,
                kind = kind,
                rot = rot
            )
            quadCount++
        }

        outVerts.flip()
        return quadCount
    }

    private fun emitAxisAlignedQuad(
        outVerts: FloatBuffer,
        cx: Float,
        cy: Float,
        halfW: Float,
        halfH: Float,
        alpha: Float,
        depth: Float,
        kind: Float,
        rot: Float
    ) {
        putPrecipVertex(outVerts, cx - halfW, cy - halfH, 0f, 0f, alpha, depth, kind, rot)
        putPrecipVertex(outVerts, cx + halfW, cy - halfH, 1f, 0f, alpha, depth, kind, rot)
        putPrecipVertex(outVerts, cx + halfW, cy + halfH, 1f, 1f, alpha, depth, kind, rot)
        putPrecipVertex(outVerts, cx - halfW, cy + halfH, 0f, 1f, alpha, depth, kind, rot)
    }

    private fun putPrecipVertex(
        buf: FloatBuffer,
        x: Float,
        y: Float,
        u: Float,
        v: Float,
        alpha: Float,
        depth: Float,
        kind: Float,
        rot: Float
    ) {
        buf.put(x)
        buf.put(y)
        buf.put(u)
        buf.put(v)
        buf.put(alpha)
        buf.put(depth)
        buf.put(kind)
        buf.put(rot)
    }

    companion object {
        const val FLOATS_PER_VERTEX = 8
        private const val FOCAL_LENGTH = 1.65f
        private const val Z_MIN = 1.4f
        private const val Z_MAX = 14.0f
        private const val MIST_BOUNCE_COUNT = 24
    }
}

/**
 * Zero-allocation camera-glass water droplet simulator for Pass 3:
 * - 85 fine static condensation micro-beads
 * - 22 gravity-driven sliding drops with stick-slip stall, gentle lateral wander & trail shedding
 * - 40 ephemeral shed trail micro-beads (ring buffer)
 * - 10 delicate expanding impact splash rings
 */
internal class GlLensDropletSim {
    companion object {
        const val STATIC_COUNT = 85
        const val SLIDE_COUNT = 22
        const val TRAIL_COUNT = 40
        const val SPLASH_COUNT = 10
        const val MAX_QUADS = STATIC_COUNT + SLIDE_COUNT + TRAIL_COUNT + SPLASH_COUNT
        const val FLOATS_PER_VERTEX = 7
    }

    // Static fine micro-beads
    private val statX = FloatArray(STATIC_COUNT)
    private val statY = FloatArray(STATIC_COUNT)
    private val statRadiusDp = FloatArray(STATIC_COUNT)
    private val statAlpha = FloatArray(STATIC_COUNT)
    private val statPhase = FloatArray(STATIC_COUNT)
    // Remaining seconds until re-condensation completes after a finger wipe (3.5..6.0s -> 0)
    internal val statClearedTimer = FloatArray(STATIC_COUNT)

    // Gravity-driven sliding drops (stick-slip physics)
    private val slideX = FloatArray(SLIDE_COUNT)
    private val slideY = FloatArray(SLIDE_COUNT) // 0 = top, 1 = bottom
    private val slideRadiusDp = FloatArray(SLIDE_COUNT)
    private val slideVelY = FloatArray(SLIDE_COUNT)
    private val slideStallTimer = FloatArray(SLIDE_COUNT)
    private val slideWanderPhase = FloatArray(SLIDE_COUNT)
    private val slideTrailAccum = FloatArray(SLIDE_COUNT)
    private val slideAlpha = FloatArray(SLIDE_COUNT)

    // Ring buffer of shed trail micro-beads left behind sliding drops
    private val trailX = FloatArray(TRAIL_COUNT)
    private val trailY = FloatArray(TRAIL_COUNT)
    private val trailRadiusDp = FloatArray(TRAIL_COUNT)
    private val trailLife = FloatArray(TRAIL_COUNT) // 0 = inactive, (0..1] = evaporating
    private var trailCursor = 0

    // Delicate expanding splash impact rings
    private val splashX = FloatArray(SPLASH_COUNT)
    private val splashY = FloatArray(SPLASH_COUNT)
    private val splashAge = FloatArray(SPLASH_COUNT)
    private val splashDur = FloatArray(SPLASH_COUNT)
    private val splashMaxRadiusDp = FloatArray(SPLASH_COUNT)

    private var rngState: Int = 0x3C6EF372

    init {
        for (i in 0 until STATIC_COUNT) {
            statX[i] = 0.03f + nextFloat01() * 0.94f
            statY[i] = 0.10f + nextFloat01() * 0.86f
            // Fine natural droplets: mostly 1.3..2.8 dp, occasional 3.6 dp bead
            val u = nextFloat01()
            statRadiusDp[i] = 1.25f + u * u * 2.45f
            statAlpha[i] = 0.40f + nextFloat01() * 0.34f
            statPhase[i] = nextFloat01() * ATMOSPHERE_TWO_PI
        }
        for (i in 0 until SLIDE_COUNT) {
            respawnSlideDrop(i, initialRandomY = true)
        }
        for (i in 0 until SPLASH_COUNT) {
            respawnSplash(i, stagger = true)
        }
    }

    private fun nextFloat01(): Float {
        var s = rngState
        s = s xor (s shl 13)
        s = s xor (s ushr 17)
        s = s xor (s shl 5)
        rngState = s
        return ((s and 0x7FFFFFFF).toFloat() / 2147483647.0f)
    }

    private fun respawnSlideDrop(i: Int, initialRandomY: Boolean) {
        slideX[i] = 0.05f + nextFloat01() * 0.90f
        slideY[i] = if (initialRandomY) 0.08f + nextFloat01() * 0.86f else 0.04f + nextFloat01() * 0.22f
        slideRadiusDp[i] = 2.6f + nextFloat01() * 2.6f
        slideVelY[i] = 0f
        slideStallTimer[i] = 0.35f + nextFloat01() * 2.1f
        slideWanderPhase[i] = nextFloat01() * ATMOSPHERE_TWO_PI
        slideTrailAccum[i] = 0f
        slideAlpha[i] = 0.62f + nextFloat01() * 0.26f
    }

    private fun respawnSplash(i: Int, stagger: Boolean) {
        splashX[i] = 0.06f + nextFloat01() * 0.88f
        splashY[i] = 0.14f + nextFloat01() * 0.78f
        splashDur[i] = 0.30f + nextFloat01() * 0.20f
        // Negative age acts as quiet interval before next droplet impact
        splashAge[i] = if (stagger) -nextFloat01() * 2.4f else -(0.45f + nextFloat01() * 1.9f)
        splashMaxRadiusDp[i] = 5.5f + nextFloat01() * 6.0f
    }

    /**
     * Interactive camera-glass wipe at normalized viewport coordinates `(normX, normY)` with
     * radius `radiusNorm`:
     * - Clears static condensation micro-beads inside the wipe disc with progressive 3.5..6.0 s
     *   re-condensation timers (`statClearedTimer`).
     * - Immediately clears ephemeral shed trail droplets inside the wipe disc.
     * - Unpins and pushes/accelerates nearby sliding drops outward & downward.
     */
    fun applyWipe(normX: Float, normY: Float, radiusNorm: Float) {
        if (!normX.isFinite() || !normY.isFinite() || !radiusNorm.isFinite()) return
        val cx = normX.coerceIn(0f, 1f)
        val cy = normY.coerceIn(0f, 1f)
        val r = radiusNorm.coerceIn(0.02f, 0.45f)
        val rSq = r * r

        // 1. Erase static condensation micro-beads with progressive 3.5..6.0s re-condensation
        for (i in 0 until STATIC_COUNT) {
            val dx = statX[i] - cx
            val dy = statY[i] - cy
            if (dx * dx + dy * dy <= rSq) {
                statClearedTimer[i] = 3.5f + nextFloat01() * 2.5f
            }
        }

        // 2. Erase ephemeral shed trail micro-beads immediately
        val trailRSq = rSq * 1.15f
        for (i in 0 until TRAIL_COUNT) {
            if (trailLife[i] <= 0f) continue
            val dx = trailX[i] - cx
            val dy = trailY[i] - cy
            if (dx * dx + dy * dy <= trailRSq) {
                trailLife[i] = 0f
            }
        }

        // 3. Unpin, push outward, and accelerate nearby gravity-sliding drops
        val pushR = r * 1.45f
        val pushRSq = pushR * pushR
        for (i in 0 until SLIDE_COUNT) {
            val dx = slideX[i] - cx
            val dy = slideY[i] - cy
            val distSq = dx * dx + dy * dy
            if (distSq <= pushRSq) {
                slideStallTimer[i] = 0f
                val dist = sqrt(distSq)
                val proximity = (1f - dist / pushR).coerceIn(0f, 1f)
                val nx = if (dist > 0.001f) dx / dist else if (i and 1 == 0) 1f else -1f
                val ny = if (dist > 0.001f) dy / dist else 1f
                slideX[i] = (slideX[i] + nx * r * 0.42f * proximity).coerceIn(0.03f, 0.97f)
                slideY[i] = (slideY[i] + maxOf(ny * 0.25f, 0.12f) * r * proximity).coerceIn(0.03f, 1.02f)
                slideVelY[i] = (slideVelY[i] + 0.14f + 0.18f * proximity).coerceAtMost(0.45f)
            }
        }
    }

    internal fun activeClearedStaticCount(): Int {
        var count = 0
        for (i in 0 until STATIC_COUNT) {
            if (statClearedTimer[i] > 0f) count++
        }
        return count
    }

    internal fun activeTrailCount(): Int {
        var count = 0
        for (i in 0 until TRAIL_COUNT) {
            if (trailLife[i] > 0.01f) count++
        }
        return count
    }

    internal fun maxSlideVelocityY(): Float {
        var maxV = 0f
        for (i in 0 until SLIDE_COUNT) {
            if (slideVelY[i] > maxV) maxV = slideVelY[i]
        }
        return maxV
    }

    /**
     * Steps stick-slip sliding physics, trail evaporation, and splash rings, then emits quads
     * into [outVerts]. Returns the number of quads written.
     */
    fun stepAndEmit(
        dt: Float,
        elapsed: Float,
        widthPx: Float,
        heightPx: Float,
        density: Float,
        intensityTier: Int,
        outVerts: FloatBuffer
    ): Int {
        outVerts.clear()
        val safeDt = if (dt.isFinite()) dt.coerceIn(0f, 0.25f) else 0f
        val safeElapsed = if (elapsed.isFinite()) elapsed else 0f
        val safeDensity = if (density.isFinite()) density.coerceIn(0.5f, 6f) else 1f
        val safeW = if (widthPx.isFinite()) widthPx.coerceAtLeast(1f) else 1f
        val safeH = if (heightPx.isFinite()) heightPx.coerceAtLeast(1f) else 1f
        val invW2 = 2f / safeW
        val invH2 = 2f / safeH

        val activeStatic = when (intensityTier) {
            2 -> STATIC_COUNT
            1 -> 64
            else -> 44
        }
        val activeSlides = when (intensityTier) {
            2 -> SLIDE_COUNT
            1 -> 15
            else -> 9
        }
        val activeSplashes = when (intensityTier) {
            2 -> SPLASH_COUNT
            1 -> 7
            else -> 4
        }
        val intensitySpeed = when (intensityTier) {
            2 -> 1.25f
            1 -> 0.95f
            else -> 0.68f
        }

        var quadCount = 0

        // 1. Static micro-beads (subtle glass condensation with progressive re-condensation after wipe)
        for (i in 0 until activeStatic) {
            val cleared = statClearedTimer[i]
            var condenseFactor = 1f
            if (cleared > 0f) {
                val next = (cleared - safeDt).coerceAtLeast(0f)
                statClearedTimer[i] = next
                // Stay wiped while > 1.2s, then progressively re-condense during the final 1.2s
                if (next > 1.2f) {
                    continue
                }
                condenseFactor = (1f - next / 1.2f).coerceIn(0f, 1f)
            }
            val sx = statX[i]
            val sy = statY[i]
            val ndcX = sx * 2f - 1f
            val ndcY = 1f - sy * 2f
            val shimmer = 0.86f + 0.14f * sin(safeElapsed * 0.65f + statPhase[i])
            val beadAlpha = (statAlpha[i] * shimmer * condenseFactor).coerceIn(0f, 0.78f)
            if (beadAlpha < 0.02f) continue
            val rPx = statRadiusDp[i] * safeDensity * (0.55f + 0.45f * condenseFactor) * 1.25f
            emitDropQuad(
                outVerts = outVerts,
                cx = ndcX,
                cy = ndcY,
                halfW = rPx * invW2,
                halfH = rPx * invH2,
                alpha = beadAlpha,
                type = 0f,
                stretch = 0f
            )
            quadCount++
        }

        // 2. Evaporating shed trail micro-beads
        for (i in 0 until TRAIL_COUNT) {
            val life = trailLife[i]
            if (life <= 0f) continue
            val nextLife = life - safeDt * 0.24f
            trailLife[i] = nextLife
            if (nextLife <= 0.01f) continue

            val ndcX = trailX[i] * 2f - 1f
            val ndcY = 1f - trailY[i] * 2f
            val rPx = trailRadiusDp[i] * safeDensity * (0.68f + 0.32f * nextLife) * 1.25f
            emitDropQuad(
                outVerts = outVerts,
                cx = ndcX,
                cy = ndcY,
                halfW = rPx * invW2,
                halfH = rPx * invH2,
                alpha = (nextLife * 0.64f).coerceIn(0.05f, 0.64f),
                type = 0f,
                stretch = 0f
            )
            quadCount++
        }

        // 3. Gravity-driven sliding drops (stick-slip stall + gentle lateral wander + trail shedding)
        for (i in 0 until activeSlides) {
            val stall = slideStallTimer[i]
            if (stall > 0f) {
                slideStallTimer[i] = stall - safeDt * intensitySpeed
                slideVelY[i] *= (1f - safeDt * 6f).coerceIn(0f, 1f)
            } else {
                // Gravity release modulated by droplet mass (larger drops overcome surface tension faster)
                val massFactor = (slideRadiusDp[i] / 3.8f).coerceIn(0.65f, 1.55f)
                val accel = (0.14f * massFactor) * intensitySpeed
                val targetMaxV = (0.12f + 0.14f * massFactor) * intensitySpeed
                val newVel = (slideVelY[i] + accel * safeDt).coerceAtMost(targetMaxV)
                slideVelY[i] = newVel

                val dy = newVel * safeDt
                slideY[i] += dy
                // Organic gentle lateral wander as drop follows invisible glass micro-tension
                val wanderDx = sin(slideY[i] * 26f + slideWanderPhase[i]) * dy * 0.16f
                slideX[i] = (slideX[i] + wanderDx).coerceIn(0.03f, 0.97f)

                // Shed tiny trail micro-bead periodically while gliding
                slideTrailAccum[i] += dy
                if (slideTrailAccum[i] >= 0.026f) {
                    slideTrailAccum[i] = 0f
                    val slot = trailCursor
                    trailCursor = (trailCursor + 1) % TRAIL_COUNT
                    trailX[slot] = slideX[i] + (nextFloat01() - 0.5f) * 0.004f
                    trailY[slot] = (slideY[i] - 0.008f).coerceIn(0.02f, 0.98f)
                    trailRadiusDp[slot] = (slideRadiusDp[i] * (0.28f + nextFloat01() * 0.14f)).coerceIn(0.95f, 1.85f)
                    trailLife[slot] = 0.85f + nextFloat01() * 0.15f
                }

                // Random stick-slip re-pinning when surface tension briefly catches the bead
                if (nextFloat01() < safeDt * 0.65f) {
                    slideStallTimer[i] = 0.30f + nextFloat01() * 1.45f
                }
            }

            if (slideY[i] > 1.03f) {
                respawnSlideDrop(i, initialRandomY = false)
            }

            val sx = slideX[i]
            val sy = slideY[i]
            val edgeFade = ((sy - 0.04f) / 0.08f).coerceIn(0f, 1f) * ((1.02f - sy) / 0.08f).coerceIn(0f, 1f)
            val a = (slideAlpha[i] * edgeFade).coerceIn(0f, 0.90f)
            if (a <= 0.02f) continue

            val stretch = (slideVelY[i] * 5.2f).coerceIn(0.15f, 1.0f)
            val rPx = slideRadiusDp[i] * safeDensity * 1.25f
            val ndcX = sx * 2f - 1f
            val ndcY = 1f - sy * 2f
            emitDropQuad(
                outVerts = outVerts,
                cx = ndcX,
                cy = ndcY,
                halfW = rPx * invW2,
                halfH = rPx * (1.0f + 0.28f * stretch) * invH2,
                alpha = a,
                type = 1f,
                stretch = stretch
            )
            quadCount++
        }

        // 4. Subtle expanding impact splash rings
        for (i in 0 until activeSplashes) {
            val age = splashAge[i] + safeDt * intensitySpeed
            val dur = splashDur[i]
            if (age > dur) {
                respawnSplash(i, stagger = false)
                continue
            }
            splashAge[i] = age
            if (age <= 0f) continue

            val progress = (age / dur).coerceIn(0f, 1f)
            val easeOut = 1f - (1f - progress) * (1f - progress)
            val rPx = splashMaxRadiusDp[i] * (0.28f + 0.72f * easeOut) * safeDensity
            val fade = sin(progress * ATMOSPHERE_PI).coerceIn(0f, 1f) * (1f - progress * 0.45f)
            val ndcX = splashX[i] * 2f - 1f
            val ndcY = 1f - splashY[i] * 2f
            emitDropQuad(
                outVerts = outVerts,
                cx = ndcX,
                cy = ndcY,
                halfW = rPx * invW2,
                halfH = rPx * invH2,
                alpha = (fade * 0.56f).coerceIn(0f, 0.60f),
                type = 2f,
                stretch = 0f
            )
            quadCount++
        }

        outVerts.flip()
        return quadCount
    }

    private fun emitDropQuad(
        outVerts: FloatBuffer,
        cx: Float,
        cy: Float,
        halfW: Float,
        halfH: Float,
        alpha: Float,
        type: Float,
        stretch: Float
    ) {
        putDropVertex(outVerts, cx - halfW, cy - halfH, 0f, 0f, alpha, type, stretch)
        putDropVertex(outVerts, cx + halfW, cy - halfH, 1f, 0f, alpha, type, stretch)
        putDropVertex(outVerts, cx + halfW, cy + halfH, 1f, 1f, alpha, type, stretch)
        putDropVertex(outVerts, cx - halfW, cy + halfH, 0f, 1f, alpha, type, stretch)
    }

    private fun putDropVertex(
        buf: FloatBuffer,
        x: Float,
        y: Float,
        u: Float,
        v: Float,
        alpha: Float,
        type: Float,
        stretch: Float
    ) {
        buf.put(x)
        buf.put(y)
        buf.put(u)
        buf.put(v)
        buf.put(alpha)
        buf.put(type)
        buf.put(stretch)
    }
}

/**
 * Dedicated EGL 3.0 render thread bound to a `TextureView`'s `SurfaceTexture`.
 * Implements strict lifecycle pause/resume (0% CPU/GPU while paused), LTPO frame pacing
 * (~60 fps for rain/snow/storm, ~30 fps for calm scenes), half-res volumetric cloud FBO,
 * full-res composite + 3D precipitation + fractal lightning + camera-glass droplet refraction,
 * and guaranteed GL/EGL resource teardown on surface destruction.
 */
/**
 * Computes a half-res FBO size that preserves the exact viewport aspect ratio across
 * portrait phones, landscape phones, and tablets so Pass 1 Mie glows align identically
 * with Pass 2 full-res solar/lunar discs.
 */
/**
 * Computes an aspect-exact Pass 1 FBO size targeting 340×760 (-50% raymarched pixels vs 480×1080)
 * paired with Pass 2A's 4-tap bilinear tent reconstruction filter so volumetric clouds look silkier
 * while keeping Pass 1 Mie glows identically aligned with Pass 2 full-res solar/lunar discs.
 */
internal fun computeExactAspectFboSize(surfaceWidth: Int, surfaceHeight: Int): Pair<Int, Int> {
    val safeW = surfaceWidth.coerceAtLeast(1)
    val safeH = surfaceHeight.coerceAtLeast(1)
    val shortSide = minOf(safeW, safeH).toFloat()
    val longSide = maxOf(safeW, safeH).toFloat()
    val scale = minOf(340f / shortSide, 760f / longSide).coerceIn(0.15f, 0.55f)
    return (safeW * scale).roundToInt().coerceAtLeast(128) to
        (safeH * scale).roundToInt().coerceAtLeast(128)
}

/**
 * Computes the exact integer VSync stride from the calibrated [vsyncIntervalNanos] (measured live
 * from `Choreographer.FrameCallback.doFrame`) and [targetFps] so frame delivery locks to an integer
 * multiple of display refreshes (eliminating 2-vs-3 VSync cadence jitter).
 */
internal fun computeVsyncStride(vsyncIntervalNanos: Long, targetFps: Int): Int {
    val safeInterval = vsyncIntervalNanos.coerceIn(4_000_000L, 40_000_000L)
    val safeTargetFps = targetFps.coerceIn(10, 120)
    val targetNanos = 1_000_000_000.0 / safeTargetFps.toDouble()
    return (targetNanos / safeInterval.toDouble()).roundToInt().coerceIn(1, 12)
}

/**
 * Continuous Double-precision atmospheric phase integrator guaranteeing 100% seamless animation
 * forever (zero `% 3600f` / `% 36000f` reset cuts, zero snaps when wind speed or direction changes):
 * - [cloudDriftX], [cloudDriftY], [cirrusDriftX], [cirrusDriftY], [fogDriftPrimary],
 *   [fogDriftSecondary] wrap cleanly modulo `1.0` matching the `GL_REPEAT` 256×256 LUT period.
 * - [phaseTwoPi] and [auroraPhaseTwoPi] wrap cleanly modulo `2π` for integer-harmonic waves.
 * - [cloudMorphZ] and [elapsedSeconds] advance monotonically in `Double`.
 */
internal class SeamlessAtmosphereClock {
    companion object {
        const val TWO_PI: Double = 2.0 * Math.PI

        fun wrapUnit(value: Double): Double {
            if (!value.isFinite()) return 0.0
            val wrapped = value - floor(value)
            return if (wrapped >= 1.0 || wrapped < 0.0) 0.0 else wrapped
        }

        fun wrapTwoPi(value: Double): Double {
            if (!value.isFinite()) return 0.0
            val wrapped = value - floor(value / TWO_PI) * TWO_PI
            return if (wrapped >= TWO_PI || wrapped < 0.0) 0.0 else wrapped
        }
    }

    var cloudDriftX: Double = 0.0
        private set
    var cloudDriftY: Double = 0.0
        private set
    var cirrusDriftX: Double = 0.0
        private set
    var cirrusDriftY: Double = 0.0
        private set
    var fogDriftPrimary: Double = 0.0
        private set
    var fogDriftSecondary: Double = 0.0
        private set
    var phaseTwoPi: Double = 0.0
        private set
    var auroraPhaseTwoPi: Double = 0.0
        private set
    var cloudMorphZ: Double = 0.0568
        private set
    var elapsedSeconds: Double = 14.2
        private set

    fun advance(dtSec: Double, windSpeedKmh: Float, windDirectionDegrees: Int) {
        if (!dtSec.isFinite() || dtSec <= 0.0) return
        val safeDt = dtSec.coerceAtMost(0.25)
        val safeWind = if (windSpeedKmh.isFinite()) windSpeedKmh.coerceIn(0f, 120f).toDouble() else 12.0
        val dirRad = windDirectionDegrees.toDouble() * (Math.PI / 180.0)

        val speedScale = 0.014 + (safeWind / 36.0).coerceIn(0.0, 1.0) * 0.042
        val vx = -sin(dirRad) * speedScale
        val vy = cos(dirRad) * 0.45 * speedScale
        cloudDriftX = wrapUnit(cloudDriftX + vx * safeDt)
        cloudDriftY = wrapUnit(cloudDriftY + vy * safeDt)

        cirrusDriftX = wrapUnit(cirrusDriftX + vx * 0.48 * safeDt)
        cirrusDriftY = wrapUnit(cirrusDriftY + vy * 0.48 * safeDt)

        val sinDir = sin(dirRad)
        val driftSign = if (abs(sinDir) < 0.15) 1.0 else if (sinDir > 0.0) -1.0 else 1.0
        val fogRate = (0.014 + (safeWind / 38.0).coerceIn(0.0, 1.0) * 0.022) * driftSign
        fogDriftPrimary = wrapUnit(fogDriftPrimary + fogRate * safeDt)
        fogDriftSecondary = wrapUnit(fogDriftSecondary - fogRate * 0.62 * safeDt)

        phaseTwoPi = wrapTwoPi(phaseTwoPi + safeDt * 0.50)
        auroraPhaseTwoPi = wrapTwoPi(auroraPhaseTwoPi + safeDt * 0.38)

        cloudMorphZ += safeDt * 0.004
        elapsedSeconds += safeDt
    }
}

/**
 * JMM-safe, lock-free, zero-allocation, Compose-[Stable] holder for normalized gyroscope
 * micro-parallax `(x, y)` packed into a single 64-bit [AtomicLong] (2×32-bit IEEE-754 floats).
 * Eliminates cross-thread ARM64 visibility races and torn reads between Main Thread sensor
 * callbacks and `WeatherGlRenderThread`.
 */
@Stable
internal class ParallaxState(initialX: Float = 0f, initialY: Float = 0f) {
    private val packed = AtomicLong(pack(initialX, initialY))

    val x: Float
        get() = unpackX(packed.get())

    val y: Float
        get() = unpackY(packed.get())

    fun readPacked(): Long = packed.get()

    fun set(x: Float, y: Float) {
        val sx = if (x.isFinite()) x.coerceIn(-1f, 1f) else 0f
        val sy = if (y.isFinite()) y.coerceIn(-1f, 1f) else 0f
        packed.set(pack(sx, sy))
    }

    fun reset() {
        packed.set(0L)
    }

    fun smoothTowards(targetX: Float, targetY: Float, alpha: Float) {
        if (!targetX.isFinite() || !targetY.isFinite() || !alpha.isFinite()) return
        val a = alpha.coerceIn(0f, 1f)
        val cur = packed.get()
        val curX = unpackX(cur)
        val curY = unpackY(cur)
        val nextX = (curX + (targetX.coerceIn(-1f, 1f) - curX) * a).coerceIn(-1f, 1f)
        val nextY = (curY + (targetY.coerceIn(-1f, 1f) - curY) * a).coerceIn(-1f, 1f)
        packed.set(pack(nextX, nextY))
    }

    companion object {
        fun pack(x: Float, y: Float): Long {
            val xi = x.toRawBits().toLong() and 0xFFFFFFFFL
            val yi = y.toRawBits().toLong() and 0xFFFFFFFFL
            return (xi shl 32) or yi
        }

        fun unpackX(bits: Long): Float = Float.fromBits((bits ushr 32).toInt())

        fun unpackY(bits: Long): Float = Float.fromBits((bits and 0xFFFFFFFFL).toInt())
    }
}

internal class WeatherGlRenderThread(
    private val surfaceTexture: SurfaceTexture,
    initialWidth: Int,
    initialHeight: Int,
    initialDensity: Float,
    initialState: WeatherGlSceneState,
    private val parallaxState: ParallaxState,
    initialActive: Boolean,
    private val onGlUnavailable: () -> Unit,
    private val onFirstFrameRendered: (() -> Unit)? = null,
    private val onGlSurfaceLost: (() -> Unit)? = null
) : Thread("WeatherGlEngine") {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val vsyncTick = AtomicLong(0L)
    private val targetVsyncTick = AtomicLong(0L)
    private val lastVsyncNanos = AtomicLong(0L)
    private val vsyncIntervalNanos = AtomicLong(16_666_667L)
    private val choreographerRegistered = AtomicBoolean(false)
    private val dirtyFrameRequested = AtomicBoolean(false)
    // 0 = framework owns SurfaceTexture, 1 = GL thread owns release, 2 = GL thread exited
    private val surfaceOwnership = AtomicInteger(0)

    // 100% lock-free Choreographer VSync callback (zero mutex contention on Main Thread at 120 Hz)
    private val vsyncCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!isRunning || !isActive) {
                choreographerRegistered.set(false)
                return
            }
            val prevNanos = lastVsyncNanos.getAndSet(frameTimeNanos)
            if (prevNanos > 0L) {
                val delta = frameTimeNanos - prevNanos
                if (delta in 4_000_000L..40_000_000L) {
                    val prevAvg = vsyncIntervalNanos.get()
                    vsyncIntervalNanos.set((prevAvg * 7L + delta) / 8L)
                }
            }
            val tick = vsyncTick.incrementAndGet()
            if (tick >= targetVsyncTick.get()) {
                LockSupport.unpark(this@WeatherGlRenderThread)
            }
            try {
                Choreographer.getInstance().postFrameCallback(this)
            } catch (_: Throwable) {
                choreographerRegistered.set(false)
            }
        }
    }

    @Volatile
    private var density: Float = initialDensity

    @Volatile
    private var sceneState: WeatherGlSceneState = initialState

    @Volatile
    private var isActive: Boolean = initialActive

    @Volatile
    private var isReducedRate: Boolean = false

    @Volatile
    private var blurFraction: Float = 0f

    @Volatile
    private var isRunning: Boolean = true

    @Volatile
    private var pendingWidth: Int = initialWidth.coerceAtLeast(1)

    @Volatile
    private var pendingHeight: Int = initialHeight.coerceAtLeast(1)

    @Volatile
    private var sizeDirty: Boolean = true

    // EGL handles
    private var eglDisplay: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var eglContext: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var eglInitialized: Boolean = false

    // GL Programs
    private var skyProg = 0
    private var compositeProg = 0
    private var starsProg = 0
    private var precipProg = 0
    private var lightningProg = 0
    private var glassProg = 0

    // GL Textures & FBO
    private var noiseTexId = 0
    private var fboId = 0
    private var fboTexId = 0
    private var fboWidth = 0
    private var fboHeight = 0

    // GL Buffers & VAOs
    private var quadVao = 0
    private var quadVbo = 0
    private var sharedQuadIbo = 0

    private var starsVao = 0
    private var starsVbo = 0
    private var precipVao = 0
    private var precipVbo = 0
    private var lightningVao = 0
    private var lightningVbo = 0
    private var glassVao = 0
    private var glassVbo = 0

    // Cached uniform locations (0 glGetUniformLocation calls per frame)
    private var uSkyNoiseTex = -1
    private var uSkyRes = -1
    private var uSkyCloudDrift = -1
    private var uSkyCirrusDrift = -1
    private var uSkyFogDrift = -1
    private var uSkyCloudMorphZ = -1
    private var uSkyCloudCover = -1
    private var uSkyCloudLow = -1
    private var uSkyCloudMid = -1
    private var uSkyCloudHigh = -1
    private var uSkyCloudDark = -1
    private var uSkyFogDensity = -1
    private var uSkySunInt = -1
    private var uSkyGolden = -1
    private var uSkyNight = -1
    private var uSkyLightTheme = -1
    private var uSkyMilkyWay = -1
    private var uSkyAuroraInt = -1
    private var uSkyAuroraPhase = -1
    private var uSkyLightPos = -1
    private var uSkyFlashPos = -1
    private var uSkyFlashInt = -1
    private var uSkyParallax = -1
    private var uSkyTop = -1
    private var uSkyMid = -1
    private var uSkyBot = -1
    private var uSkyCloudLit = -1
    private var uSkyCloudShadow = -1
    private var uSkySunColor = -1

    private var uCompSceneTex = -1
    private var uCompNoiseTex = -1
    private var uCompRes = -1
    private var uCompFboTexel = -1
    private var uCompPhaseTwoPi = -1
    private var uCompSunInt = -1
    private var uCompNight = -1
    private var uCompLightTheme = -1
    private var uCompMoonVis = -1
    private var uCompMoonPhase = -1
    private var uCompLightPos = -1
    private var uCompParallax = -1
    private var uCompSunColor = -1
    private var uCompHorizonTint = -1
    private var uCompHorizonAlpha = -1
    private var uCompBlurAmount = -1

    private var uStarsBlurDim = -1
    private var uPrecipLightTheme = -1
    private var uPrecipLightningBoost = -1
    private var uPrecipBlurDim = -1

    private var uGlassSceneTex = -1
    private var uGlassLightTheme = -1
    private var uGlassLightningBoost = -1
    private var uGlassBlurDim = -1

    // Pre-allocated simulation pools, continuous seamless clock & direct NIO buffers (zero alloc/frame)
    private val seamlessClock = SeamlessAtmosphereClock()
    private val precipSim = GlPrecip3DSim(capacity = 320)
    private val dropletSim = GlLensDropletSim()
    private val starfield = CosmosStarfield(count = 85)
    private val lightningPool = FractalLightningPool(variantCount = 8)
    private val stormFlashState = StormFlashState()

    private val starsBuf: FloatBuffer = allocateDirectFloatBuffer(MAX_STAR_QUADS * 4 * STAR_FLOATS_PER_VERTEX)
    private val precipBuf: FloatBuffer = allocateDirectFloatBuffer(320 * 4 * GlPrecip3DSim.FLOATS_PER_VERTEX)
    private val lightningBuf: FloatBuffer = allocateDirectFloatBuffer(MAX_LIGHTNING_QUADS * 4 * LIGHTNING_FLOATS_PER_VERTEX)
    private val glassBuf: FloatBuffer = allocateDirectFloatBuffer(GlLensDropletSim.MAX_QUADS * 4 * GlLensDropletSim.FLOATS_PER_VERTEX)

    private val tmpIds = IntArray(1)
    private val invalidateFboAttachments = intArrayOf(GLES30.GL_COLOR_ATTACHMENT0)
    private val invalidateDefaultAttachments = intArrayOf(GLES30.GL_COLOR)

    // Pass 1 caching state: static clear skies short-circuit completely; clouds update at ~30 fps during 60 fps precip
    private var pass1FrameCounter = 0
    private var lastPass1Scene: WeatherAtmosphereScene? = null
    private var lastPass1LightTheme = false
    private var lastPass1LightX = Float.NaN
    private var lastPass1LightY = Float.NaN
    private var lastPass1WindSpeed = Float.NaN
    private var lastPass1WindDir = Int.MIN_VALUE
    private var lastPass1Aurora = Float.NaN
    private var lastPass1ParallaxX = Float.NaN
    private var lastPass1ParallaxY = Float.NaN
    private var lastPass1FlashInt = 0f
    private var lastPass1Params: AtmosphereAgslShader.SceneShaderParams? = null
    private var pass1Dirty = true

    // Audio-synced lightning tracking
    private var lastAudioThunderSignal = initialState.audioThunderSignal
    private var audioThunderTriggerSec = -10f
    private var audioThunderVariant = 0
    private var audioThunderOriginFrac = 0.5f

    private fun scheduleChoreographerOnMain() {
        if (!isRunning || !isActive) return
        if (!choreographerRegistered.compareAndSet(false, true)) return
        mainHandler.post {
            if (!isRunning || !isActive) {
                choreographerRegistered.set(false)
                return@post
            }
            try {
                val choreo = Choreographer.getInstance()
                choreo.removeFrameCallback(vsyncCallback)
                choreo.postFrameCallback(vsyncCallback)
            } catch (_: Throwable) {
                choreographerRegistered.set(false)
            }
        }
    }

    fun setDensity(newDensity: Float) {
        if (newDensity.isFinite()) {
            density = newDensity.coerceIn(0.75f, 5.0f)
        }
    }

    private fun cancelChoreographerOnMain() {
        if (!choreographerRegistered.getAndSet(false)) return
        mainHandler.post {
            try {
                Choreographer.getInstance().removeFrameCallback(vsyncCallback)
            } catch (_: Throwable) {
                // Ignored during teardown
            }
        }
    }

    fun updateSceneState(newState: WeatherGlSceneState) {
        val prev = sceneState
        sceneState = newState
        val visuallyChanged = newState.scene != prev.scene ||
            newState.isLightTheme != prev.isLightTheme ||
            newState.lightNormX != prev.lightNormX ||
            newState.lightNormY != prev.lightNormY ||
            newState.shaderParams != prev.shaderParams ||
            newState.rainIntensityTier != prev.rainIntensityTier ||
            newState.windSpeedKmh != prev.windSpeedKmh ||
            newState.windDirectionDegrees != prev.windDirectionDegrees ||
            newState.isHeavySnow != prev.isHeavySnow ||
            newState.isStormHail != prev.isStormHail ||
            newState.audioThunderSignal != prev.audioThunderSignal ||
            abs(newState.auroraIntensity - prev.auroraIntensity) > 0.002f
        if (visuallyChanged) {
            dirtyFrameRequested.set(true)
            LockSupport.unpark(this)
        }
    }

    fun setActive(active: Boolean) {
        if (!isRunning) return
        if (isActive == active) return
        isActive = active
        if (!active) {
            lastVsyncNanos.set(0L)
        }
        LockSupport.unpark(this)
        if (active) {
            scheduleChoreographerOnMain()
        } else {
            cancelChoreographerOnMain()
        }
    }

    fun setReducedRate(reduced: Boolean) {
        if (isReducedRate == reduced) return
        isReducedRate = reduced
        LockSupport.unpark(this)
    }

    fun setBlurFraction(fraction: Float) {
        val clamped = if (fraction.isFinite()) fraction.coerceIn(0f, 1f) else 0f
        if (abs(blurFraction - clamped) <= 0.004f) return
        blurFraction = clamped
        dirtyFrameRequested.set(true)
        LockSupport.unpark(this)
    }

    fun updateViewportSize(width: Int, height: Int) {
        pendingWidth = width.coerceAtLeast(1)
        pendingHeight = height.coerceAtLeast(1)
        sizeDirty = true
        dirtyFrameRequested.set(true)
        LockSupport.unpark(this)
    }

    fun ownsSurface(surface: SurfaceTexture): Boolean = surfaceTexture === surface

    fun requestStopAsync() {
        isRunning = false
        isActive = false
        dirtyFrameRequested.set(false)
        LockSupport.unpark(this)
        cancelChoreographerOnMain()
    }

    /**
     * Requests shutdown and atomically attempts to transfer [SurfaceTexture] release ownership
     * to this thread's `finally` block. Returns `true` if the GL thread owns surface release
     * (so `onSurfaceTextureDestroyed` must return `false`), or `false` if the GL thread already
     * exited (so the framework must release the surface by returning `true`).
     */
    fun requestStopAndTakeSurfaceOwnership(): Boolean {
        requestStopAsync()
        while (true) {
            val cur = surfaceOwnership.get()
            if (cur == 2) return false
            if (cur == 1) return true
            if (surfaceOwnership.compareAndSet(0, 1)) return true
        }
    }

    fun requestStopAndJoin(timeoutMs: Long = 450L) {
        requestStopAsync()
        if (currentThread() !== this) {
            try {
                join(timeoutMs)
            } catch (_: InterruptedException) {
                currentThread().interrupt()
            }
        }
    }

    private fun notifyGlUnavailable() {
        mainHandler.post { onGlUnavailable() }
    }

    private fun notifyGlSurfaceLost() {
        val cb = onGlSurfaceLost
        if (cb != null) {
            mainHandler.post { cb() }
        }
    }

    private fun reinitializeEglAndGl(surfaceW: Int, surfaceH: Int): Boolean {
        releaseGlResources()
        releaseEgl()
        pass1Dirty = true
        if (!isRunning) return false
        if (!initEgl30() || !initGlResources()) {
            releaseGlResources()
            releaseEgl()
            return false
        }
        if (!recreateHalfResFbo(surfaceW, surfaceH)) {
            releaseGlResources()
            releaseEgl()
            return false
        }
        sizeDirty = false
        return true
    }

    override fun run() {
        try {
            if (!isRunning) return
            if (!initEgl30() || !initGlResources()) {
                if (isRunning) notifyGlUnavailable()
                return
            }

            var surfaceW = pendingWidth
            var surfaceH = pendingHeight
            if (!recreateHalfResFbo(surfaceW, surfaceH)) {
                if (isRunning) notifyGlUnavailable()
                return
            }
            sizeDirty = false

            var lastTickNanos = SystemClock.elapsedRealtimeNanos()
            var wasPaused = !isActive
            var firstFrameReported = false
            var consecutiveSwapErrors = 0
            var eglReinitAttempts = 0

            // Render Frame 0 immediately (even if paused at launch) so TextureView never sits black
            if (isRunning) {
                renderFrame(sceneState, surfaceW, surfaceH, 0.016f)
                val swapped = EGL14.eglSwapBuffers(eglDisplay, eglSurface)
                if (swapped) {
                    consecutiveSwapErrors = 0
                    if (isRunning && !firstFrameReported) {
                        firstFrameReported = true
                        onFirstFrameRendered?.let { cb -> mainHandler.post { cb() } }
                    }
                } else {
                    val err = EGL14.eglGetError()
                    consecutiveSwapErrors++
                    Log.w(TAG, "Initial eglSwapBuffers failed (err=0x${Integer.toHexString(err)})")
                }
            }
            if (isRunning && isActive) {
                scheduleChoreographerOnMain()
            }

            while (isRunning) {
                // Lock-free pause parking (0% CPU/GPU while backgrounded or covered)
                while (isRunning && !isActive && !dirtyFrameRequested.get()) {
                    wasPaused = true
                    LockSupport.park()
                }
                if (!isRunning) return

                val isDirtyOnly = !isActive && dirtyFrameRequested.getAndSet(false)
                if (isActive) {
                    dirtyFrameRequested.set(false)
                }

                val nowNanos = SystemClock.elapsedRealtimeNanos()
                val state = sceneState
                val dtSec: Float
                if (isDirtyOnly) {
                    dtSec = 0f
                } else {
                    if (wasPaused) {
                        lastTickNanos = nowNanos
                        wasPaused = false
                        scheduleChoreographerOnMain()
                    }
                    val rawDtSec = (nowNanos - lastTickNanos) / 1_000_000_000.0
                    lastTickNanos = nowNanos
                    val clampedDt = rawDtSec.coerceIn(0.004, 0.055)
                    seamlessClock.advance(clampedDt, state.windSpeedKmh, state.windDirectionDegrees)
                    dtSec = clampedDt.toFloat()
                }

                if (sizeDirty) {
                    surfaceW = pendingWidth
                    surfaceH = pendingHeight
                    if (!recreateHalfResFbo(surfaceW, surfaceH)) {
                        if (isRunning) {
                            notifyGlSurfaceLost()
                            notifyGlUnavailable()
                        }
                        return
                    }
                    sizeDirty = false
                }

                val observedVsync = vsyncTick.get()
                renderFrame(state, surfaceW, surfaceH, dtSec)

                if (EGL14.eglSwapBuffers(eglDisplay, eglSurface)) {
                    consecutiveSwapErrors = 0
                    eglReinitAttempts = 0
                    if (!firstFrameReported && isRunning) {
                        firstFrameReported = true
                        onFirstFrameRendered?.let { cb -> mainHandler.post { cb() } }
                    }
                } else {
                    val err = EGL14.eglGetError()
                    consecutiveSwapErrors++
                    if (err == EGL14.EGL_CONTEXT_LOST || err == EGL14.EGL_BAD_SURFACE) {
                        Log.w(TAG, "EGL surface/context loss (err=0x${Integer.toHexString(err)}), attempt ${eglReinitAttempts + 1}/$MAX_EGL_REINIT_ATTEMPTS")
                        firstFrameReported = false
                        if (isRunning) notifyGlSurfaceLost()
                        if (isRunning && eglReinitAttempts < MAX_EGL_REINIT_ATTEMPTS) {
                            eglReinitAttempts++
                            if (reinitializeEglAndGl(surfaceW, surfaceH)) {
                                consecutiveSwapErrors = 0
                                continue
                            }
                        }
                        if (isRunning) notifyGlUnavailable()
                        return
                    } else {
                        Log.w(TAG, "eglSwapBuffers failed (err=0x${Integer.toHexString(err)}, consecutive=$consecutiveSwapErrors/$MAX_CONSECUTIVE_SWAP_ERRORS)")
                        if (consecutiveSwapErrors >= MAX_CONSECUTIVE_SWAP_ERRORS) {
                            Log.e(TAG, "Aborting GL render thread after $consecutiveSwapErrors consecutive eglSwapBuffers errors")
                            if (isRunning) {
                                notifyGlSurfaceLost()
                                notifyGlUnavailable()
                            }
                            return
                        }
                    }
                }

                if (isDirtyOnly) continue

                // Integer VSync-step LTPO pacing calibrated on live Choreographer frameTimeNanos
                val targetFps = when {
                    isReducedRate -> 20
                    state.scene.requiresHighFps -> 60
                    else -> 30
                }
                val intervalNanos = vsyncIntervalNanos.get()
                val stride = computeVsyncStride(intervalNanos, targetFps)
                val targetTick = observedVsync + stride
                targetVsyncTick.set(targetTick)
                val fallbackDurationNanos = (stride.toLong() * intervalNanos).coerceIn(8_000_000L, 120_000_000L)
                val fallbackDeadlineNanos = System.nanoTime() + fallbackDurationNanos

                while (isRunning && isActive && !dirtyFrameRequested.get()) {
                    if (choreographerRegistered.get()) {
                        if (vsyncTick.get() >= targetTick) break
                        val safetyRem = fallbackDeadlineNanos + 60_000_000L - System.nanoTime()
                        if (safetyRem <= 0L) break
                        LockSupport.parkNanos(safetyRem)
                    } else {
                        val rem = fallbackDeadlineNanos - System.nanoTime()
                        if (rem <= 0L) break
                        LockSupport.parkNanos(rem)
                    }
                }
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Unhandled exception in WeatherGlRenderThread", t)
            if (isRunning) {
                notifyGlSurfaceLost()
                notifyGlUnavailable()
            }
        } finally {
            isRunning = false
            isActive = false
            dirtyFrameRequested.set(false)
            cancelChoreographerOnMain()
            releaseGlResources()
            releaseEgl()
            if (surfaceOwnership.getAndSet(2) == 1) {
                try {
                    surfaceTexture.release()
                } catch (_: Throwable) {
                    // SurfaceTexture already released by framework
                }
            }
        }
    }

    // =========================================================================
    // RENDER PIPELINE (Passes 1, 2, 3)
    // =========================================================================

    private fun renderFrame(
        state: WeatherGlSceneState,
        width: Int,
        height: Int,
        dt: Float
    ) {
        val elapsed = seamlessClock.elapsedSeconds.toFloat()
        val wF = width.toFloat()
        val hF = height.toFloat()
        val packedParallax = parallaxState.readPacked()
        val px = ParallaxState.unpackX(packedParallax)
        val py = ParallaxState.unpackY(packedParallax)
        val params = state.shaderParams

        // Evaluate synchronized thunderstorm flash state (shared by Pass 1 3D cloud flash & Pass 2D bolt)
        val flash: StormFlashState? = if (state.scene == WeatherAtmosphereScene.THUNDERSTORM_3D) {
            if (state.audioThunderSignal != lastAudioThunderSignal && state.audioThunderSignal > 0L) {
                lastAudioThunderSignal = state.audioThunderSignal
                audioThunderTriggerSec = elapsed
                audioThunderVariant = (state.audioThunderSignal and 7L).toInt()
                audioThunderOriginFrac = 0.22f + (((state.audioThunderSignal * 37L) % 56L) / 100f)
            }
            val evaluated = evaluateStormFlashInto(elapsed, stormFlashState)
            val dtAudio = elapsed - audioThunderTriggerSec
            if (dtAudio in 0f..0.75f) {
                val boost = exp(-dtAudio * 5.2f)
                evaluated.set(
                    intensity = maxOf(evaluated.intensity, boost * 0.95f),
                    sheetGlow = maxOf(evaluated.sheetGlow, boost * 0.85f),
                    showBolt = evaluated.showBolt || dtAudio < 0.22f,
                    boltVariant = if (evaluated.showBolt) evaluated.boltVariant else audioThunderVariant,
                    originXFrac = if (evaluated.showBolt) evaluated.originXFrac else audioThunderOriginFrac
                )
            }
            evaluated
        } else {
            null
        }
        val flashIntensity = flash?.sheetGlow ?: 0f
        val flashOriginX = flash?.originXFrac ?: 0.5f

        // ---------------------------------------------------------------------
        // PASS 1: Volumetric Sky, 3D Raymarched Clouds, Mist, Milky Way & Aurora
        // - Short-circuited completely on static clear skies when no uniform/parallax changed.
        // - Cached at ~30 fps during 60 fps precipitation scenes so rain/drops/lightning stay fluid.
        // ---------------------------------------------------------------------
        val maxCloud = maxOf(params.cloudCover, params.cloudLow, params.cloudMid, params.cloudHigh)
        val pass1IsStatic = maxCloud <= 0.02f &&
            params.fogDensity <= 0.01f &&
            state.auroraIntensity <= 0.01f &&
            flashIntensity <= 0.005f
        val sceneChangedForPass1 = pass1Dirty ||
            state.scene != lastPass1Scene ||
            state.isLightTheme != lastPass1LightTheme ||
            abs(state.lightNormX - lastPass1LightX) > 0.002f ||
            abs(state.lightNormY - lastPass1LightY) > 0.002f ||
            abs(state.windSpeedKmh - lastPass1WindSpeed) > 0.25f ||
            state.windDirectionDegrees != lastPass1WindDir ||
            abs(state.auroraIntensity - lastPass1Aurora) > 0.002f ||
            abs(px - lastPass1ParallaxX) > 0.0015f ||
            abs(py - lastPass1ParallaxY) > 0.0015f ||
            params != lastPass1Params ||
            flashIntensity > 0.005f ||
            lastPass1FlashInt > 0.005f
        val shouldRenderPass1 = sceneChangedForPass1 ||
            (!pass1IsStatic && (!state.scene.requiresHighFps || (pass1FrameCounter and 1 == 0)))
        pass1FrameCounter = (pass1FrameCounter + 1) and 0x7FFFFFFF

        if (shouldRenderPass1) {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fboId)
            GLES30.glViewport(0, 0, fboWidth, fboHeight)
            GLES30.glInvalidateFramebuffer(GLES30.GL_FRAMEBUFFER, 1, invalidateFboAttachments, 0)
            GLES30.glDisable(GLES30.GL_BLEND)

            GLES30.glUseProgram(skyProg)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, noiseTexId)
            GLES30.glUniform2f(uSkyRes, fboWidth.toFloat(), fboHeight.toFloat())
            GLES30.glUniform2f(uSkyCloudDrift, seamlessClock.cloudDriftX.toFloat(), seamlessClock.cloudDriftY.toFloat())
            GLES30.glUniform2f(uSkyCirrusDrift, seamlessClock.cirrusDriftX.toFloat(), seamlessClock.cirrusDriftY.toFloat())
            GLES30.glUniform2f(uSkyFogDrift, seamlessClock.fogDriftPrimary.toFloat(), seamlessClock.fogDriftSecondary.toFloat())
            GLES30.glUniform1f(uSkyCloudMorphZ, seamlessClock.cloudMorphZ.toFloat())
            GLES30.glUniform1f(uSkyCloudCover, params.cloudCover)
            GLES30.glUniform1f(uSkyCloudLow, params.cloudLow)
            GLES30.glUniform1f(uSkyCloudMid, params.cloudMid)
            GLES30.glUniform1f(uSkyCloudHigh, params.cloudHigh)
            GLES30.glUniform1f(uSkyCloudDark, params.cloudDarkness)
            GLES30.glUniform1f(uSkyFogDensity, params.fogDensity)
            GLES30.glUniform1f(uSkySunInt, params.sunIntensity)
            GLES30.glUniform1f(uSkyGolden, params.isGoldenHour)
            GLES30.glUniform1f(uSkyNight, params.isNight)
            GLES30.glUniform1f(uSkyLightTheme, params.isLightTheme)
            GLES30.glUniform1f(uSkyMilkyWay, params.milkyWay)
            if (uSkyAuroraInt >= 0) GLES30.glUniform1f(uSkyAuroraInt, state.auroraIntensity.coerceIn(0f, 1f))
            if (uSkyAuroraPhase >= 0) GLES30.glUniform1f(uSkyAuroraPhase, seamlessClock.auroraPhaseTwoPi.toFloat())
            GLES30.glUniform2f(uSkyLightPos, state.lightNormX, state.lightNormY)
            GLES30.glUniform2f(uSkyFlashPos, flashOriginX, 0.22f)
            GLES30.glUniform1f(uSkyFlashInt, flashIntensity)
            GLES30.glUniform2f(uSkyParallax, px, py)
            setVec3(uSkyTop, params.skyTop)
            setVec3(uSkyMid, params.skyMid)
            setVec3(uSkyBot, params.skyBot)
            setVec3(uSkyCloudLit, params.cloudLit)
            setVec3(uSkyCloudShadow, params.cloudShadow)
            setVec3(uSkySunColor, params.sunColor)

            GLES30.glBindVertexArray(quadVao)
            GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)

            pass1Dirty = false
            lastPass1Scene = state.scene
            lastPass1LightTheme = state.isLightTheme
            lastPass1LightX = state.lightNormX
            lastPass1LightY = state.lightNormY
            lastPass1WindSpeed = state.windSpeedKmh
            lastPass1WindDir = state.windDirectionDegrees
            lastPass1Aurora = state.auroraIntensity
            lastPass1ParallaxX = px
            lastPass1ParallaxY = py
            lastPass1FlashInt = flashIntensity
            lastPass1Params = params
        }

        // ---------------------------------------------------------------------
        // PASS 2A: Full-Res Composite (4-tap tent filter / 13-tap modal blur) + Sun & Moon
        // ---------------------------------------------------------------------
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glViewport(0, 0, width, height)
        GLES30.glInvalidateFramebuffer(GLES30.GL_FRAMEBUFFER, 1, invalidateDefaultAttachments, 0)
        GLES30.glDisable(GLES30.GL_BLEND)

        GLES30.glUseProgram(compositeProg)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, fboTexId)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, noiseTexId)

        GLES30.glUniform2f(uCompRes, wF, hF)
        if (uCompFboTexel >= 0) {
            GLES30.glUniform2f(uCompFboTexel, 1f / fboWidth.coerceAtLeast(1), 1f / fboHeight.coerceAtLeast(1))
        }
        if (uCompPhaseTwoPi >= 0) {
            GLES30.glUniform1f(uCompPhaseTwoPi, seamlessClock.phaseTwoPi.toFloat())
        }
        GLES30.glUniform1f(uCompSunInt, params.sunIntensity)
        GLES30.glUniform1f(uCompNight, params.isNight)
        GLES30.glUniform1f(uCompLightTheme, params.isLightTheme)

        val moonVis = when (state.scene) {
            WeatherAtmosphereScene.CLEAR_NIGHT -> 1.0f
            WeatherAtmosphereScene.CLOUDY_NIGHT -> if (state.isDenseOvercastNight) 0.12f else 0.78f
            else -> 0.0f
        }
        GLES30.glUniform1f(uCompMoonVis, moonVis)
        GLES30.glUniform1f(uCompMoonPhase, state.moonPhaseFraction)
        GLES30.glUniform2f(uCompLightPos, state.lightNormX, state.lightNormY)
        GLES30.glUniform2f(uCompParallax, px, py)
        setVec3(uCompSunColor, params.sunColor)

        // Subtle horizon atmospheric veil tint
        when (state.scene) {
            WeatherAtmosphereScene.RAIN_3D,
            WeatherAtmosphereScene.FREEZING_RAIN_HAIL,
            WeatherAtmosphereScene.THUNDERSTORM_3D -> {
                if (state.isLightTheme) GLES30.glUniform3f(uCompHorizonTint, 0.88f, 0.92f, 0.95f)
                else GLES30.glUniform3f(uCompHorizonTint, 0.12f, 0.20f, 0.28f)
                GLES30.glUniform1f(uCompHorizonAlpha, if (state.rainIntensityTier >= 2) 0.26f else 0.15f)
            }
            WeatherAtmosphereScene.SNOW_3D -> {
                if (state.isLightTheme) GLES30.glUniform3f(uCompHorizonTint, 0.94f, 0.96f, 0.98f)
                else GLES30.glUniform3f(uCompHorizonTint, 0.62f, 0.75f, 0.87f)
                GLES30.glUniform1f(uCompHorizonAlpha, if (state.isLightTheme) 0.22f else 0.13f)
            }
            WeatherAtmosphereScene.GOLDEN_HOUR -> {
                GLES30.glUniform3f(uCompHorizonTint, 0.98f, 0.57f, 0.24f)
                GLES30.glUniform1f(uCompHorizonAlpha, if (state.isLightTheme) 0.10f else 0.14f)
            }
            else -> {
                GLES30.glUniform3f(uCompHorizonTint, 0f, 0f, 0f)
                GLES30.glUniform1f(uCompHorizonAlpha, 0f)
            }
        }
        if (uCompBlurAmount >= 0) {
            GLES30.glUniform1f(uCompBlurAmount, blurFraction)
        }

        GLES30.glBindVertexArray(quadVao)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)

        // Smoothly attenuate foreground stars, precip, lightning & droplets behind modal blur
        val blurDim = (1f - ((blurFraction - 0.05f) / 0.60f).coerceIn(0f, 1f))
        if (blurDim <= 0.01f) {
            GLES30.glBindVertexArray(0)
            return
        }

        // Enable standard alpha blending for foreground particles, stars, lightning & glass droplets
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)

        // ---------------------------------------------------------------------
        // PASS 2B: Pinpoint Twinkling Stars & Rare Shooting Stars (Night Scenes)
        // ---------------------------------------------------------------------
        if (state.scene == WeatherAtmosphereScene.CLEAR_NIGHT || state.scene == WeatherAtmosphereScene.CLOUDY_NIGHT) {
            val starQuads = emitNightStars(
                elapsed = elapsed,
                widthPx = wF,
                heightPx = hF,
                isCloudyNight = state.scene == WeatherAtmosphereScene.CLOUDY_NIGHT,
                isDenseOvercastNight = state.isDenseOvercastNight,
                isLightTheme = state.isLightTheme,
                parallaxX = px,
                parallaxY = py
            )
            if (starQuads > 0) {
                GLES30.glUseProgram(starsProg)
                if (uStarsBlurDim >= 0) GLES30.glUniform1f(uStarsBlurDim, blurDim)
                GLES30.glBindVertexArray(starsVao)
                uploadStreamVbo(
                    vboId = starsVbo,
                    maxBytes = STARS_VBO_MAX_BYTES,
                    activeBytes = starQuads * 4 * STAR_FLOATS_PER_VERTEX * 4,
                    data = starsBuf
                )
                GLES30.glDrawElements(GLES30.GL_TRIANGLES, starQuads * 6, GLES30.GL_UNSIGNED_SHORT, 0)
            }
        }

        // ---------------------------------------------------------------------
        // PASS 2C: True 3D Perspective Rain / Hail / Storm / Swirling Snow
        // ---------------------------------------------------------------------
        val precipQuads = when (state.scene) {
            WeatherAtmosphereScene.RAIN_3D -> precipSim.stepAndEmitRain(
                dt = dt,
                elapsed = elapsed,
                widthPx = wF,
                heightPx = hF,
                density = density,
                windSpeedKmh = state.windSpeedKmh,
                windDirDeg = state.windDirectionDegrees,
                intensityTier = state.rainIntensityTier,
                includeHail = false,
                lightningBoost = 0f,
                outVerts = precipBuf
            )
            WeatherAtmosphereScene.FREEZING_RAIN_HAIL -> precipSim.stepAndEmitRain(
                dt = dt,
                elapsed = elapsed,
                widthPx = wF,
                heightPx = hF,
                density = density,
                windSpeedKmh = state.windSpeedKmh,
                windDirDeg = state.windDirectionDegrees,
                intensityTier = state.rainIntensityTier.coerceAtLeast(1),
                includeHail = true,
                lightningBoost = 0f,
                outVerts = precipBuf
            )
            WeatherAtmosphereScene.THUNDERSTORM_3D -> precipSim.stepAndEmitRain(
                dt = dt,
                elapsed = elapsed,
                widthPx = wF,
                heightPx = hF,
                density = density,
                windSpeedKmh = (state.windSpeedKmh * 1.38f).coerceAtLeast(28f),
                windDirDeg = state.windDirectionDegrees,
                intensityTier = 2,
                includeHail = state.isStormHail,
                lightningBoost = flash?.intensity ?: 0f,
                outVerts = precipBuf
            )
            WeatherAtmosphereScene.SNOW_3D -> precipSim.stepAndEmitSnow(
                dt = dt,
                elapsed = elapsed,
                widthPx = wF,
                heightPx = hF,
                density = density,
                windSpeedKmh = state.windSpeedKmh,
                windDirDeg = state.windDirectionDegrees,
                heavySnow = state.isHeavySnow,
                outVerts = precipBuf
            )
            else -> 0
        }

        if (precipQuads > 0) {
            GLES30.glUseProgram(precipProg)
            GLES30.glUniform1f(uPrecipLightTheme, if (state.isLightTheme) 1f else 0f)
            GLES30.glUniform1f(uPrecipLightningBoost, flash?.intensity ?: 0f)
            if (uPrecipBlurDim >= 0) GLES30.glUniform1f(uPrecipBlurDim, blurDim)
            GLES30.glBindVertexArray(precipVao)
            uploadStreamVbo(
                vboId = precipVbo,
                maxBytes = PRECIP_VBO_MAX_BYTES,
                activeBytes = precipQuads * 4 * GlPrecip3DSim.FLOATS_PER_VERTEX * 4,
                data = precipBuf
            )
            GLES30.glDrawElements(GLES30.GL_TRIANGLES, precipQuads * 6, GLES30.GL_UNSIGNED_SHORT, 0)
        }

        // ---------------------------------------------------------------------
        // PASS 2D: Fractal 3D Lightning Ribbons (THUNDERSTORM_3D)
        // ---------------------------------------------------------------------
        if (flash != null && flash.showBolt && flash.intensity > 0.02f) {
            val boltQuads = emitLightningBolt(flash, wF, hF)
            if (boltQuads > 0) {
                GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE)
                GLES30.glUseProgram(lightningProg)
                GLES30.glBindVertexArray(lightningVao)
                uploadStreamVbo(
                    vboId = lightningVbo,
                    maxBytes = LIGHTNING_VBO_MAX_BYTES,
                    activeBytes = boltQuads * 4 * LIGHTNING_FLOATS_PER_VERTEX * 4,
                    data = lightningBuf
                )
                GLES30.glDrawElements(GLES30.GL_TRIANGLES, boltQuads * 6, GLES30.GL_UNSIGNED_SHORT, 0)
                GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
            }
        }

        // ---------------------------------------------------------------------
        // PASS 3: Camera-Glass Refractive Water Droplets & Splashes
        // Active ONLY for RAIN_3D, FREEZING_RAIN_HAIL, THUNDERSTORM_3D
        // ---------------------------------------------------------------------
        val isLiquidPrecip = state.scene == WeatherAtmosphereScene.RAIN_3D ||
            state.scene == WeatherAtmosphereScene.FREEZING_RAIN_HAIL ||
            state.scene == WeatherAtmosphereScene.THUNDERSTORM_3D
        if (isLiquidPrecip) {
            // Drain lock-free finger wipe gestures from Main Thread into droplet physics
            WeatherGlassWipeBus.drain { wx, wy, wr ->
                dropletSim.applyWipe(wx, wy, wr)
            }
            val effectiveTier = if (state.scene == WeatherAtmosphereScene.THUNDERSTORM_3D) {
                2
            } else {
                state.rainIntensityTier
            }
            val dropQuads = dropletSim.stepAndEmit(
                dt = dt,
                elapsed = elapsed,
                widthPx = wF,
                heightPx = hF,
                density = density,
                intensityTier = effectiveTier,
                outVerts = glassBuf
            )
            if (dropQuads > 0) {
                GLES30.glUseProgram(glassProg)
                GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
                GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, fboTexId)
                GLES30.glUniform1f(uGlassLightTheme, if (state.isLightTheme) 1f else 0f)
                GLES30.glUniform1f(uGlassLightningBoost, flash?.intensity ?: 0f)
                if (uGlassBlurDim >= 0) GLES30.glUniform1f(uGlassBlurDim, blurDim)

                GLES30.glBindVertexArray(glassVao)
                uploadStreamVbo(
                    vboId = glassVbo,
                    maxBytes = GLASS_VBO_MAX_BYTES,
                    activeBytes = dropQuads * 4 * GlLensDropletSim.FLOATS_PER_VERTEX * 4,
                    data = glassBuf
                )
                GLES30.glDrawElements(GLES30.GL_TRIANGLES, dropQuads * 6, GLES30.GL_UNSIGNED_SHORT, 0)
            }
        } else {
            WeatherGlassWipeBus.clear()
        }

        GLES30.glBindVertexArray(0)
    }

    // =========================================================================
    // ZERO-ALLOC VERTEX EMITTERS (STARS & FRACTAL LIGHTNING)
    // =========================================================================

    private fun emitNightStars(
        elapsed: Float,
        widthPx: Float,
        heightPx: Float,
        isCloudyNight: Boolean,
        isDenseOvercastNight: Boolean,
        isLightTheme: Boolean,
        parallaxX: Float,
        parallaxY: Float
    ): Int {
        starsBuf.clear()
        val invW2 = 2f / widthPx.coerceAtLeast(1f)
        val invH2 = 2f / heightPx.coerceAtLeast(1f)
        val starLimit = when {
            isDenseOvercastNight -> 8
            isCloudyNight -> 30
            else -> starfield.count
        }.coerceAtMost(starfield.count)

        val starDim = (if (isCloudyNight) 0.56f else 1.0f) * (if (isLightTheme) 0.48f else 1.0f)
        val shiftX = parallaxX * 4.5f * density
        val shiftY = parallaxY * 3.0f * density
        var quadCount = 0

        for (i in 0 until starLimit) {
            val px = starfield.x[i] * widthPx + shiftX
            val py = starfield.y[i] * heightPx + shiftY
            val twinkle = 0.62f + sin(elapsed * starfield.twinkleFreq[i] + starfield.phase[i]) * 0.26f +
                sin(elapsed * starfield.twinkleFreq[i] * 2.17f + starfield.phase[i] * 1.3f) * 0.12f
            val a = (starfield.baseAlpha[i] * twinkle * starDim).coerceIn(0.06f, 0.98f)
            val isHero = i < 8 && !isCloudyNight
            val basePx = starfield.sizeDp[i] * density
            val halfPx = if (isHero) basePx * 4.6f else basePx * 1.75f

            val c = if (isLightTheme) Color(0xFF334155) else starfield.resolveColor(i)
            val cx = px * invW2 - 1f
            val cy = 1f - py * invH2
            val hw = halfPx * invW2
            val hh = halfPx * invH2
            val kind = if (isHero) 1f else 0f

            putStarVertex(starsBuf, cx - hw, cy - hh, 0f, 0f, c.red, c.green, c.blue, a, kind)
            putStarVertex(starsBuf, cx + hw, cy - hh, 1f, 0f, c.red, c.green, c.blue, a, kind)
            putStarVertex(starsBuf, cx + hw, cy + hh, 1f, 1f, c.red, c.green, c.blue, a, kind)
            putStarVertex(starsBuf, cx - hw, cy + hh, 0f, 1f, c.red, c.green, c.blue, a, kind)
            quadCount++
        }

        // Rare crisp shooting star on clear nights
        if (!isCloudyNight) {
            val meteorCycle = 11.4f
            val meteorPhase = elapsed % meteorCycle
            if (meteorPhase in 1.2f..1.85f) {
                val t = (meteorPhase - 1.2f) / 0.65f
                val idx = (elapsed / meteorCycle).toInt() and 3
                val startX = widthPx * when (idx) { 0 -> 0.16f; 1 -> 0.58f; 2 -> 0.28f; else -> 0.72f }
                val startY = heightPx * when (idx) { 0 -> 0.20f; 1 -> 0.19f; 2 -> 0.28f; else -> 0.23f }
                val travelX = widthPx * when (idx) { 0 -> 0.36f; 1 -> -0.32f; 2 -> 0.40f; else -> -0.28f }
                val travelY = heightPx * when (idx) { 0 -> 0.11f; 1 -> 0.14f; 2 -> 0.09f; else -> 0.12f }
                val headX = startX + travelX * t
                val headY = startY + travelY * t
                val tailFrac = (t - 0.32f).coerceAtLeast(0f)
                val tailX = startX + travelX * tailFrac
                val tailY = startY + travelY * tailFrac

                val dx = headX - tailX
                val dy = headY - tailY
                val len = sqrt(dx * dx + dy * dy).coerceAtLeast(1f)
                val perpX = -dy / len
                val perpY = dx / len
                val halfThickPx = 2.6f * density

                val txNdc = tailX * invW2 - 1f
                val tyNdc = 1f - tailY * invH2
                val hxNdc = headX * invW2 - 1f
                val hyNdc = 1f - headY * invH2
                val offX = perpX * halfThickPx * invW2
                val offY = -perpY * halfThickPx * invH2

                val envAlpha = sin(t * ATMOSPHERE_PI).coerceIn(0f, 1f) * (if (isLightTheme) 0.55f else 0.92f)
                val rCol = if (isLightTheme) 0.28f else 0.84f
                val gCol = if (isLightTheme) 0.34f else 0.92f
                val bCol = if (isLightTheme) 0.42f else 1.0f

                putStarVertex(starsBuf, txNdc - offX, tyNdc - offY, 0f, 0f, rCol, gCol, bCol, envAlpha, 2f)
                putStarVertex(starsBuf, hxNdc - offX, hyNdc - offY, 1f, 0f, rCol, gCol, bCol, envAlpha, 2f)
                putStarVertex(starsBuf, hxNdc + offX, hyNdc + offY, 1f, 1f, rCol, gCol, bCol, envAlpha, 2f)
                putStarVertex(starsBuf, txNdc + offX, tyNdc + offY, 0f, 1f, rCol, gCol, bCol, envAlpha, 2f)
                quadCount++
            }
        }

        starsBuf.flip()
        return quadCount
    }

    private fun putStarVertex(
        buf: FloatBuffer,
        x: Float,
        y: Float,
        u: Float,
        v: Float,
        r: Float,
        g: Float,
        b: Float,
        a: Float,
        kind: Float
    ) {
        buf.put(x)
        buf.put(y)
        buf.put(u)
        buf.put(v)
        buf.put(r)
        buf.put(g)
        buf.put(b)
        buf.put(a)
        buf.put(kind)
    }

    private fun emitLightningBolt(
        flash: StormFlashState,
        widthPx: Float,
        heightPx: Float
    ): Int {
        lightningBuf.clear()
        val invW2 = 2f / widthPx.coerceAtLeast(1f)
        val invH2 = 2f / heightPx.coerceAtLeast(1f)
        val minDim = minOf(widthPx, heightPx)
        val originX = widthPx * flash.originXFrac
        val spreadX = minDim * 0.27f
        val v = flash.boltVariant % lightningPool.variantCount
        val mainPts = lightningPool.mainSegCount + 1
        val mBase = v * mainPts
        val alphaNorm = flash.intensity.coerceIn(0f, 1f)

        var quadCount = 0

        // Main jagged fractal leader
        val mainHalfW = 7.8f * density
        for (i in 0 until lightningPool.mainSegCount) {
            if (quadCount >= MAX_LIGHTNING_QUADS) break
            val x0 = originX + lightningPool.mainDx[mBase + i] * spreadX
            val y0 = heightPx * lightningPool.mainY[mBase + i]
            val x1 = originX + lightningPool.mainDx[mBase + i + 1] * spreadX
            val y1 = heightPx * lightningPool.mainY[mBase + i + 1]
            val taper = 1f - (i.toFloat() / lightningPool.mainSegCount) * 0.26f
            emitLightningSegment(x0, y0, x1, y1, mainHalfW * taper, alphaNorm, invW2, invH2)
            quadCount++
        }

        // 3 forked sub-branches + secondary micro-twigs
        val brPts = lightningPool.branchSegCount + 1
        val branchHalfW = 4.4f * density
        val twigHalfW = 2.6f * density
        for (b in 0 until lightningPool.branchCount) {
            if (quadCount >= MAX_LIGHTNING_QUADS) break
            val bBase = (v * lightningPool.branchCount + b) * brPts
            for (s in 0 until lightningPool.branchSegCount) {
                if (quadCount >= MAX_LIGHTNING_QUADS) break
                val x0 = originX + lightningPool.branchDx[bBase + s] * spreadX
                val y0 = heightPx * lightningPool.branchY[bBase + s]
                val x1 = originX + lightningPool.branchDx[bBase + s + 1] * spreadX
                val y1 = heightPx * lightningPool.branchY[bBase + s + 1]
                val taper = 1f - (s.toFloat() / lightningPool.branchSegCount) * 0.35f
                emitLightningSegment(x0, y0, x1, y1, branchHalfW * taper, alphaNorm * 0.82f, invW2, invH2)
                quadCount++
            }
            if (quadCount >= MAX_LIGHTNING_QUADS) break
            val midIdx = bBase + 2
            val bx0 = originX + lightningPool.branchDx[midIdx] * spreadX
            val by0 = heightPx * lightningPool.branchY[midIdx]
            val forkSign = if ((b + v) and 1 == 0) -1f else 1f
            val bx1 = bx0 + forkSign * spreadX * 0.14f
            val by1 = by0 + heightPx * 0.036f
            val bx2 = bx1 + forkSign * spreadX * 0.10f
            val by2 = by1 + heightPx * 0.030f
            emitLightningSegment(bx0, by0, bx1, by1, twigHalfW, alphaNorm * 0.65f, invW2, invH2)
            quadCount++
            if (quadCount >= MAX_LIGHTNING_QUADS) break
            emitLightningSegment(bx1, by1, bx2, by2, twigHalfW * 0.72f, alphaNorm * 0.55f, invW2, invH2)
            quadCount++
        }

        lightningBuf.flip()
        return quadCount
    }

    private fun emitLightningSegment(
        x0Px: Float,
        y0Px: Float,
        x1Px: Float,
        y1Px: Float,
        halfWidthPx: Float,
        intensity: Float,
        invW2: Float,
        invH2: Float
    ) {
        val dx = x1Px - x0Px
        val dy = y1Px - y0Px
        val len = sqrt(dx * dx + dy * dy).coerceAtLeast(0.5f)
        val perpX = -dy / len
        val perpY = dx / len
        val offX = perpX * halfWidthPx * invW2
        val offY = -perpY * halfWidthPx * invH2

        val ax = x0Px * invW2 - 1f
        val ay = 1f - y0Px * invH2
        val bx = x1Px * invW2 - 1f
        val by = 1f - y1Px * invH2

        putLightningVertex(ax - offX, ay - offY, -1f, intensity)
        putLightningVertex(ax + offX, ay + offY, 1f, intensity)
        putLightningVertex(bx + offX, by + offY, 1f, intensity)
        putLightningVertex(bx - offX, by - offY, -1f, intensity)
    }

    private fun putLightningVertex(x: Float, y: Float, edge: Float, intensity: Float) {
        lightningBuf.put(x)
        lightningBuf.put(y)
        lightningBuf.put(edge)
        lightningBuf.put(intensity)
    }

    private fun uploadStreamVbo(vboId: Int, maxBytes: Int, activeBytes: Int, data: FloatBuffer) {
        val clampedBytes = activeBytes.coerceIn(0, maxBytes)
        if (clampedBytes == 0) return
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vboId)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, maxBytes, null, GLES30.GL_STREAM_DRAW)
        GLES30.glBufferSubData(GLES30.GL_ARRAY_BUFFER, 0, clampedBytes, data)
    }

    private fun setVec3(location: Int, c: Color) {
        if (location >= 0) {
            GLES30.glUniform3f(location, c.red, c.green, c.blue)
        }
    }

    // =========================================================================
    // EGL 3.0 & GLES 3.0 INITIALIZATION / CLEANUP
    // =========================================================================

    private fun initEgl30(): Boolean {
        eglInitialized = false
        eglDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        if (eglDisplay == EGL14.EGL_NO_DISPLAY) {
            Log.e(TAG, "eglGetDisplay failed (EGL_NO_DISPLAY)")
            return false
        }

        val version = IntArray(2)
        if (!EGL14.eglInitialize(eglDisplay, version, 0, version, 1)) {
            Log.e(TAG, "eglInitialize failed: err=0x${Integer.toHexString(EGL14.eglGetError())}")
            eglDisplay = EGL14.EGL_NO_DISPLAY
            return false
        }
        eglInitialized = true

        val es3ConfigAttribs = intArrayOf(
            EGL14.EGL_RED_SIZE, 8,
            EGL14.EGL_GREEN_SIZE, 8,
            EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_DEPTH_SIZE, 0,
            EGL14.EGL_STENCIL_SIZE, 0,
            EGL14.EGL_RENDERABLE_TYPE, EGLExt.EGL_OPENGL_ES3_BIT_KHR,
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT,
            EGL14.EGL_NONE
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val numConfigs = IntArray(1)
        var ok = EGL14.eglChooseConfig(eglDisplay, es3ConfigAttribs, 0, configs, 0, 1, numConfigs, 0) &&
            numConfigs[0] > 0 && configs[0] != null
        if (!ok) {
            // Many Qualcomm/Mali/Xiaomi EGL drivers expose ES 3.0 contexts via EGL_OPENGL_ES2_BIT.
            val es2ConfigAttribs = intArrayOf(
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_DEPTH_SIZE, 0,
                EGL14.EGL_STENCIL_SIZE, 0,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT,
                EGL14.EGL_NONE
            )
            numConfigs[0] = 0
            ok = EGL14.eglChooseConfig(eglDisplay, es2ConfigAttribs, 0, configs, 0, 1, numConfigs, 0) &&
                numConfigs[0] > 0 && configs[0] != null
            if (!ok) {
                Log.e(TAG, "eglChooseConfig failed for ES3 and ES2 fallback: err=0x${Integer.toHexString(EGL14.eglGetError())}")
                return false
            }
            Log.e(TAG, "eglChooseConfig fell back to EGL_OPENGL_ES2_BIT for ES 3.0 context")
        }
        val config = configs[0] ?: return false

        val contextAttribs = intArrayOf(
            EGL14.EGL_CONTEXT_CLIENT_VERSION, 3,
            EGL14.EGL_NONE
        )
        eglContext = EGL14.eglCreateContext(eglDisplay, config, EGL14.EGL_NO_CONTEXT, contextAttribs, 0)
        if (eglContext == EGL14.EGL_NO_CONTEXT) {
            Log.e(TAG, "eglCreateContext(ES3) failed: err=0x${Integer.toHexString(EGL14.eglGetError())}")
            return false
        }

        val surfaceAttribs = intArrayOf(EGL14.EGL_NONE)
        eglSurface = EGL14.eglCreateWindowSurface(eglDisplay, config, surfaceTexture, surfaceAttribs, 0)
        if (eglSurface == EGL14.EGL_NO_SURFACE) {
            Log.e(TAG, "eglCreateWindowSurface failed: err=0x${Integer.toHexString(EGL14.eglGetError())}")
            return false
        }

        if (!EGL14.eglMakeCurrent(eglDisplay, eglSurface, eglSurface, eglContext)) {
            Log.e(TAG, "eglMakeCurrent failed: err=0x${Integer.toHexString(EGL14.eglGetError())}")
            return false
        }
        return true
    }

    private fun drainGlErrors(): Int {
        var lastError = GLES30.GL_NO_ERROR
        var guard = 0
        while (guard < 16) {
            val err = GLES30.glGetError()
            if (err == GLES30.GL_NO_ERROR) break
            lastError = err
            guard++
        }
        return lastError
    }

    private fun initGlResources(): Boolean {
        drainGlErrors()
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        GLES30.glDisable(GLES30.GL_STENCIL_TEST)

        skyProg = linkProgram(WeatherGlShaders.SKY_CLOUD_VS, WeatherGlShaders.SKY_CLOUD_FS)
        compositeProg = linkProgram(WeatherGlShaders.COMPOSITE_VS, WeatherGlShaders.COMPOSITE_FS)
        starsProg = linkProgram(WeatherGlShaders.STARS_VS, WeatherGlShaders.STARS_FS)
        precipProg = linkProgram(WeatherGlShaders.PRECIP_3D_VS, WeatherGlShaders.PRECIP_3D_FS)
        lightningProg = linkProgram(WeatherGlShaders.LIGHTNING_VS, WeatherGlShaders.LIGHTNING_FS)
        glassProg = linkProgram(WeatherGlShaders.GLASS_DROPS_VS, WeatherGlShaders.GLASS_DROPS_FS)

        if (skyProg == 0 || compositeProg == 0 || starsProg == 0 || precipProg == 0 || lightningProg == 0 || glassProg == 0) {
            return false
        }

        cacheUniformLocations()
        // Bind constant texture sampler units once per EGL context
        GLES30.glUseProgram(skyProg)
        if (uSkyNoiseTex >= 0) GLES30.glUniform1i(uSkyNoiseTex, 0)
        GLES30.glUseProgram(compositeProg)
        if (uCompSceneTex >= 0) GLES30.glUniform1i(uCompSceneTex, 0)
        if (uCompNoiseTex >= 0) GLES30.glUniform1i(uCompNoiseTex, 1)
        GLES30.glUseProgram(glassProg)
        if (uGlassSceneTex >= 0) GLES30.glUniform1i(uGlassSceneTex, 0)
        if (!createNoiseLutTexture()) return false
        if (!createGeometryBuffers()) return false
        return true
    }

    private fun cacheUniformLocations() {
        uSkyNoiseTex = GLES30.glGetUniformLocation(skyProg, "uNoiseTex")
        uSkyRes = GLES30.glGetUniformLocation(skyProg, "uResolution")
        uSkyCloudDrift = GLES30.glGetUniformLocation(skyProg, "uCloudDrift")
        uSkyCirrusDrift = GLES30.glGetUniformLocation(skyProg, "uCirrusDrift")
        uSkyFogDrift = GLES30.glGetUniformLocation(skyProg, "uFogDrift")
        uSkyCloudMorphZ = GLES30.glGetUniformLocation(skyProg, "uCloudMorphZ")
        uSkyCloudCover = GLES30.glGetUniformLocation(skyProg, "uCloudCover")
        uSkyCloudLow = GLES30.glGetUniformLocation(skyProg, "uCloudLow")
        uSkyCloudMid = GLES30.glGetUniformLocation(skyProg, "uCloudMid")
        uSkyCloudHigh = GLES30.glGetUniformLocation(skyProg, "uCloudHigh")
        uSkyCloudDark = GLES30.glGetUniformLocation(skyProg, "uCloudDarkness")
        uSkyFogDensity = GLES30.glGetUniformLocation(skyProg, "uFogDensity")
        uSkySunInt = GLES30.glGetUniformLocation(skyProg, "uSunIntensity")
        uSkyGolden = GLES30.glGetUniformLocation(skyProg, "uIsGoldenHour")
        uSkyNight = GLES30.glGetUniformLocation(skyProg, "uIsNight")
        uSkyLightTheme = GLES30.glGetUniformLocation(skyProg, "uIsLightTheme")
        uSkyMilkyWay = GLES30.glGetUniformLocation(skyProg, "uMilkyWay")
        uSkyAuroraInt = GLES30.glGetUniformLocation(skyProg, "uAuroraIntensity")
        uSkyAuroraPhase = GLES30.glGetUniformLocation(skyProg, "uAuroraPhase")
        uSkyLightPos = GLES30.glGetUniformLocation(skyProg, "uLightPos")
        uSkyFlashPos = GLES30.glGetUniformLocation(skyProg, "uFlashPos")
        uSkyFlashInt = GLES30.glGetUniformLocation(skyProg, "uFlashIntensity")
        uSkyParallax = GLES30.glGetUniformLocation(skyProg, "uParallax")
        uSkyTop = GLES30.glGetUniformLocation(skyProg, "uSkyTop")
        uSkyMid = GLES30.glGetUniformLocation(skyProg, "uSkyMid")
        uSkyBot = GLES30.glGetUniformLocation(skyProg, "uSkyBot")
        uSkyCloudLit = GLES30.glGetUniformLocation(skyProg, "uCloudLit")
        uSkyCloudShadow = GLES30.glGetUniformLocation(skyProg, "uCloudShadow")
        uSkySunColor = GLES30.glGetUniformLocation(skyProg, "uSunColor")

        uCompSceneTex = GLES30.glGetUniformLocation(compositeProg, "uSceneTex")
        uCompNoiseTex = GLES30.glGetUniformLocation(compositeProg, "uNoiseTex")
        uCompRes = GLES30.glGetUniformLocation(compositeProg, "uResolution")
        uCompFboTexel = GLES30.glGetUniformLocation(compositeProg, "uFboTexel")
        uCompPhaseTwoPi = GLES30.glGetUniformLocation(compositeProg, "uPhaseTwoPi")
        uCompSunInt = GLES30.glGetUniformLocation(compositeProg, "uSunIntensity")
        uCompNight = GLES30.glGetUniformLocation(compositeProg, "uIsNight")
        uCompLightTheme = GLES30.glGetUniformLocation(compositeProg, "uIsLightTheme")
        uCompMoonVis = GLES30.glGetUniformLocation(compositeProg, "uMoonVisibility")
        uCompMoonPhase = GLES30.glGetUniformLocation(compositeProg, "uMoonPhase")
        uCompLightPos = GLES30.glGetUniformLocation(compositeProg, "uLightPos")
        uCompParallax = GLES30.glGetUniformLocation(compositeProg, "uParallax")
        uCompSunColor = GLES30.glGetUniformLocation(compositeProg, "uSunColor")
        uCompHorizonTint = GLES30.glGetUniformLocation(compositeProg, "uHorizonTint")
        uCompHorizonAlpha = GLES30.glGetUniformLocation(compositeProg, "uHorizonTintAlpha")
        uCompBlurAmount = GLES30.glGetUniformLocation(compositeProg, "uBlurAmount")

        uStarsBlurDim = GLES30.glGetUniformLocation(starsProg, "uBlurDim")

        uPrecipLightTheme = GLES30.glGetUniformLocation(precipProg, "uIsLightTheme")
        uPrecipLightningBoost = GLES30.glGetUniformLocation(precipProg, "uLightningBoost")
        uPrecipBlurDim = GLES30.glGetUniformLocation(precipProg, "uBlurDim")

        uGlassSceneTex = GLES30.glGetUniformLocation(glassProg, "uSceneTex")
        uGlassLightTheme = GLES30.glGetUniformLocation(glassProg, "uIsLightTheme")
        uGlassLightningBoost = GLES30.glGetUniformLocation(glassProg, "uLightningBoost")
        uGlassBlurDim = GLES30.glGetUniformLocation(glassProg, "uBlurDim")
    }

    private fun createNoiseLutTexture(): Boolean {
        val lutSize = 256
        val bytes = WeatherGlShaders.sharedNoiseLutBytes
        val buf = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder())
        buf.put(bytes).position(0)

        GLES30.glGenTextures(1, tmpIds, 0)
        noiseTexId = tmpIds[0]
        if (noiseTexId == 0) return false

        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, noiseTexId)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_REPEAT)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_REPEAT)
        GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 1)
        GLES30.glTexImage2D(
            GLES30.GL_TEXTURE_2D,
            0,
            GLES30.GL_RGBA8,
            lutSize,
            lutSize,
            0,
            GLES30.GL_RGBA,
            GLES30.GL_UNSIGNED_BYTE,
            buf
        )
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        val err = drainGlErrors()
        if (err != GLES30.GL_NO_ERROR) {
            Log.e(TAG, "createNoiseLutTexture GL error: 0x${Integer.toHexString(err)}")
            return false
        }
        return true
    }

    private fun createGeometryBuffers(): Boolean {
        // 1. Static fullscreen quad (triangle strip)
        val quadVerts = floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)
        val quadFb = allocateDirectFloatBuffer(quadVerts.size).apply { put(quadVerts).position(0) }

        quadVao = genVertexArray()
        quadVbo = genBuffer()
        if (quadVao == 0 || quadVbo == 0) {
            Log.e(TAG, "Failed to generate quad VAO/VBO")
            return false
        }
        GLES30.glBindVertexArray(quadVao)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, quadVbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, quadVerts.size * 4, quadFb, GLES30.GL_STATIC_DRAW)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 8, 0)

        // 2. Shared quad index buffer (supports up to 320 quads = 1,920 indices)
        val maxQuads = 320
        val idxBuf = ByteBuffer.allocateDirect(maxQuads * 6 * 2).order(ByteOrder.nativeOrder()).asShortBuffer()
        for (q in 0 until maxQuads) {
            val base = (q * 4).toShort()
            idxBuf.put(base)
            idxBuf.put((base + 1).toShort())
            idxBuf.put((base + 2).toShort())
            idxBuf.put(base)
            idxBuf.put((base + 2).toShort())
            idxBuf.put((base + 3).toShort())
        }
        idxBuf.position(0)
        sharedQuadIbo = genBuffer()
        if (sharedQuadIbo == 0) {
            Log.e(TAG, "Failed to generate shared quad IBO")
            return false
        }
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, sharedQuadIbo)
        GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, maxQuads * 6 * 2, idxBuf, GLES30.GL_STATIC_DRAW)

        // 3. Stars dynamic VAO/VBO (aPos:2, aUv:2, aColor:4, aKind:1 => 9 floats = 36 bytes)
        starsVao = genVertexArray()
        starsVbo = genBuffer()
        if (starsVao == 0 || starsVbo == 0) {
            Log.e(TAG, "Failed to generate stars VAO/VBO")
            return false
        }
        GLES30.glBindVertexArray(starsVao)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, starsVbo)
        GLES30.glBufferData(
            GLES30.GL_ARRAY_BUFFER,
            STARS_VBO_MAX_BYTES,
            null,
            GLES30.GL_STREAM_DRAW
        )
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, sharedQuadIbo)
        val starStride = STAR_FLOATS_PER_VERTEX * 4
        enableAttrib(0, 2, starStride, 0)
        enableAttrib(1, 2, starStride, 8)
        enableAttrib(2, 4, starStride, 16)
        enableAttrib(3, 1, starStride, 32)

        // 4. Precipitation 3D dynamic VAO/VBO (aPos:2, aUv:2, aAlpha:1, aDepth:1, aKind:1, aRot:1 => 8 floats = 32 bytes)
        precipVao = genVertexArray()
        precipVbo = genBuffer()
        if (precipVao == 0 || precipVbo == 0) {
            Log.e(TAG, "Failed to generate precip VAO/VBO")
            return false
        }
        GLES30.glBindVertexArray(precipVao)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, precipVbo)
        GLES30.glBufferData(
            GLES30.GL_ARRAY_BUFFER,
            PRECIP_VBO_MAX_BYTES,
            null,
            GLES30.GL_STREAM_DRAW
        )
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, sharedQuadIbo)
        val precipStride = GlPrecip3DSim.FLOATS_PER_VERTEX * 4
        enableAttrib(0, 2, precipStride, 0)
        enableAttrib(1, 2, precipStride, 8)
        enableAttrib(2, 1, precipStride, 16)
        enableAttrib(3, 1, precipStride, 20)
        enableAttrib(4, 1, precipStride, 24)
        enableAttrib(5, 1, precipStride, 28)

        // 5. Lightning dynamic VAO/VBO (aPos:2, aEdge:1, aIntensity:1 => 4 floats = 16 bytes)
        lightningVao = genVertexArray()
        lightningVbo = genBuffer()
        if (lightningVao == 0 || lightningVbo == 0) {
            Log.e(TAG, "Failed to generate lightning VAO/VBO")
            return false
        }
        GLES30.glBindVertexArray(lightningVao)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, lightningVbo)
        GLES30.glBufferData(
            GLES30.GL_ARRAY_BUFFER,
            LIGHTNING_VBO_MAX_BYTES,
            null,
            GLES30.GL_STREAM_DRAW
        )
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, sharedQuadIbo)
        val lightStride = LIGHTNING_FLOATS_PER_VERTEX * 4
        enableAttrib(0, 2, lightStride, 0)
        enableAttrib(1, 1, lightStride, 8)
        enableAttrib(2, 1, lightStride, 12)

        // 6. Camera-glass droplets dynamic VAO/VBO (aPos:2, aUv:2, aAlpha:1, aType:1, aStretch:1 => 7 floats = 28 bytes)
        glassVao = genVertexArray()
        glassVbo = genBuffer()
        if (glassVao == 0 || glassVbo == 0) {
            Log.e(TAG, "Failed to generate glass VAO/VBO")
            return false
        }
        GLES30.glBindVertexArray(glassVao)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, glassVbo)
        GLES30.glBufferData(
            GLES30.GL_ARRAY_BUFFER,
            GLASS_VBO_MAX_BYTES,
            null,
            GLES30.GL_STREAM_DRAW
        )
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, sharedQuadIbo)
        val glassStride = GlLensDropletSim.FLOATS_PER_VERTEX * 4
        enableAttrib(0, 2, glassStride, 0)
        enableAttrib(1, 2, glassStride, 8)
        enableAttrib(2, 1, glassStride, 16)
        enableAttrib(3, 1, glassStride, 20)
        enableAttrib(4, 1, glassStride, 24)

        GLES30.glBindVertexArray(0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, 0)
        val err = drainGlErrors()
        if (err != GLES30.GL_NO_ERROR) {
            Log.e(TAG, "createGeometryBuffers GL error: 0x${Integer.toHexString(err)}")
            return false
        }
        return true
    }

    private fun enableAttrib(index: Int, size: Int, stride: Int, offsetBytes: Int) {
        GLES30.glEnableVertexAttribArray(index)
        GLES30.glVertexAttribPointer(index, size, GLES30.GL_FLOAT, false, stride, offsetBytes)
    }

    private fun recreateHalfResFbo(surfaceWidth: Int, surfaceHeight: Int): Boolean {
        val (targetW, targetH) = computeExactAspectFboSize(surfaceWidth, surfaceHeight)
        if (fboId != 0 && fboTexId != 0 && targetW == fboWidth && targetH == fboHeight) {
            return true
        }
        deleteHalfResFbo()
        pass1Dirty = true

        GLES30.glGenTextures(1, tmpIds, 0)
        fboTexId = tmpIds[0]
        if (fboTexId == 0) return false

        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, fboTexId)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexImage2D(
            GLES30.GL_TEXTURE_2D,
            0,
            GLES30.GL_RGBA8,
            targetW,
            targetH,
            0,
            GLES30.GL_RGBA,
            GLES30.GL_UNSIGNED_BYTE,
            null
        )

        GLES30.glGenFramebuffers(1, tmpIds, 0)
        fboId = tmpIds[0]
        if (fboId == 0) {
            deleteHalfResFbo()
            return false
        }

        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fboId)
        GLES30.glFramebufferTexture2D(
            GLES30.GL_FRAMEBUFFER,
            GLES30.GL_COLOR_ATTACHMENT0,
            GLES30.GL_TEXTURE_2D,
            fboTexId,
            0
        )
        val status = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)

        if (status != GLES30.GL_FRAMEBUFFER_COMPLETE) {
            Log.e(TAG, "FBO incomplete: status=0x${Integer.toHexString(status)} (${targetW}x${targetH})")
            deleteHalfResFbo()
            return false
        }
        val err = drainGlErrors()
        if (err != GLES30.GL_NO_ERROR) {
            Log.e(TAG, "recreateHalfResFbo GL error: 0x${Integer.toHexString(err)} (${targetW}x${targetH})")
            deleteHalfResFbo()
            return false
        }
        fboWidth = targetW
        fboHeight = targetH
        return true
    }

    private fun deleteHalfResFbo() {
        if (fboId != 0) {
            tmpIds[0] = fboId
            GLES30.glDeleteFramebuffers(1, tmpIds, 0)
            fboId = 0
        }
        if (fboTexId != 0) {
            tmpIds[0] = fboTexId
            GLES30.glDeleteTextures(1, tmpIds, 0)
            fboTexId = 0
        }
        fboWidth = 0
        fboHeight = 0
    }

    private fun linkProgram(vsSource: String, fsSource: String): Int {
        val vs = compileShader(GLES30.GL_VERTEX_SHADER, vsSource)
        if (vs == 0) return 0
        val fs = compileShader(GLES30.GL_FRAGMENT_SHADER, fsSource)
        if (fs == 0) {
            GLES30.glDeleteShader(vs)
            return 0
        }
        val prog = GLES30.glCreateProgram()
        if (prog == 0) {
            GLES30.glDeleteShader(vs)
            GLES30.glDeleteShader(fs)
            return 0
        }
        GLES30.glAttachShader(prog, vs)
        GLES30.glAttachShader(prog, fs)
        GLES30.glLinkProgram(prog)
        GLES30.glDetachShader(prog, vs)
        GLES30.glDetachShader(prog, fs)
        GLES30.glDeleteShader(vs)
        GLES30.glDeleteShader(fs)

        val status = IntArray(1)
        GLES30.glGetProgramiv(prog, GLES30.GL_LINK_STATUS, status, 0)
        if (status[0] == 0) {
            Log.e(TAG, "Program link failed: ${GLES30.glGetProgramInfoLog(prog)}")
            GLES30.glDeleteProgram(prog)
            return 0
        }
        return prog
    }

    private fun compileShader(type: Int, source: String): Int {
        val shader = GLES30.glCreateShader(type)
        if (shader == 0) {
            Log.e(TAG, "glCreateShader failed for type=$type")
            return 0
        }
        GLES30.glShaderSource(shader, source)
        GLES30.glCompileShader(shader)
        val status = IntArray(1)
        GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            Log.e(TAG, "Shader compile failed (type=$type): ${GLES30.glGetShaderInfoLog(shader)}")
            GLES30.glDeleteShader(shader)
            return 0
        }
        return shader
    }

    private fun genVertexArray(): Int {
        GLES30.glGenVertexArrays(1, tmpIds, 0)
        return tmpIds[0]
    }

    private fun genBuffer(): Int {
        GLES30.glGenBuffers(1, tmpIds, 0)
        return tmpIds[0]
    }

    private fun deleteVao(id: Int): Int {
        if (id != 0) {
            tmpIds[0] = id
            GLES30.glDeleteVertexArrays(1, tmpIds, 0)
        }
        return 0
    }

    private fun deleteBuffer(id: Int): Int {
        if (id != 0) {
            tmpIds[0] = id
            GLES30.glDeleteBuffers(1, tmpIds, 0)
        }
        return 0
    }

    private fun deleteProgram(id: Int): Int {
        if (id != 0) {
            GLES30.glDeleteProgram(id)
        }
        return 0
    }

    private fun releaseGlResources() {
        if (eglContext == EGL14.EGL_NO_CONTEXT) return
        deleteHalfResFbo()
        if (noiseTexId != 0) {
            tmpIds[0] = noiseTexId
            GLES30.glDeleteTextures(1, tmpIds, 0)
            noiseTexId = 0
        }
        quadVao = deleteVao(quadVao)
        starsVao = deleteVao(starsVao)
        precipVao = deleteVao(precipVao)
        lightningVao = deleteVao(lightningVao)
        glassVao = deleteVao(glassVao)

        quadVbo = deleteBuffer(quadVbo)
        sharedQuadIbo = deleteBuffer(sharedQuadIbo)
        starsVbo = deleteBuffer(starsVbo)
        precipVbo = deleteBuffer(precipVbo)
        lightningVbo = deleteBuffer(lightningVbo)
        glassVbo = deleteBuffer(glassVbo)

        skyProg = deleteProgram(skyProg)
        compositeProg = deleteProgram(compositeProg)
        starsProg = deleteProgram(starsProg)
        precipProg = deleteProgram(precipProg)
        lightningProg = deleteProgram(lightningProg)
        glassProg = deleteProgram(glassProg)
    }

    private fun releaseEgl() {
        if (eglDisplay != EGL14.EGL_NO_DISPLAY) {
            if (eglInitialized) {
                EGL14.eglMakeCurrent(
                    eglDisplay,
                    EGL14.EGL_NO_SURFACE,
                    EGL14.EGL_NO_SURFACE,
                    EGL14.EGL_NO_CONTEXT
                )
                if (eglSurface != EGL14.EGL_NO_SURFACE) {
                    EGL14.eglDestroySurface(eglDisplay, eglSurface)
                    eglSurface = EGL14.EGL_NO_SURFACE
                }
                if (eglContext != EGL14.EGL_NO_CONTEXT) {
                    EGL14.eglDestroyContext(eglDisplay, eglContext)
                    eglContext = EGL14.EGL_NO_CONTEXT
                }
                EGL14.eglTerminate(eglDisplay)
                eglInitialized = false
            }
            eglDisplay = EGL14.EGL_NO_DISPLAY
        }
    }

    companion object {
        private const val TAG = "WeatherGlEngine"
        private const val MAX_STAR_QUADS = 86
        private const val STAR_FLOATS_PER_VERTEX = 9
        private const val MAX_LIGHTNING_QUADS = 40
        private const val LIGHTNING_FLOATS_PER_VERTEX = 4
        private const val STARS_VBO_MAX_BYTES = MAX_STAR_QUADS * 4 * STAR_FLOATS_PER_VERTEX * 4
        private const val PRECIP_VBO_MAX_BYTES = 320 * 4 * GlPrecip3DSim.FLOATS_PER_VERTEX * 4
        private const val LIGHTNING_VBO_MAX_BYTES = MAX_LIGHTNING_QUADS * 4 * LIGHTNING_FLOATS_PER_VERTEX * 4
        private const val GLASS_VBO_MAX_BYTES = GlLensDropletSim.MAX_QUADS * 4 * GlLensDropletSim.FLOATS_PER_VERTEX * 4
        private const val MAX_EGL_REINIT_ATTEMPTS = 2
        private const val MAX_CONSECUTIVE_SWAP_ERRORS = 3

        private fun allocateDirectFloatBuffer(floatCount: Int): FloatBuffer =
            ByteBuffer.allocateDirect(floatCount * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
    }
}
