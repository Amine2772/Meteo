package fr.meteomeru.app.ui.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

internal const val ATMOSPHERE_PI = 3.14159265f
internal const val ATMOSPHERE_TWO_PI = 6.2831853f

// Authentic stellar B / A / G / K color temperature palette (unboxed Int lookup)
internal val STAR_COLOR_B = Color(0xFFBFDFFF)
internal val STAR_COLOR_A = Color(0xFFF6F8FF)
internal val STAR_COLOR_G = Color(0xFFFFF3DC)
internal val STAR_COLOR_K = Color(0xFFFFD9B3)

/**
 * Density-scaled Stroke cache created ONCE per layout/density change inside `drawWithCache`.
 * Guarantees consistent physical dp thickness across mdpi..4K displays with 0 per-frame allocations.
 */
internal class AtmosphereStrokeCache(density: Float) {
    private val d = density.coerceIn(0.75f, 5.0f)
    val lightningAura = Stroke(width = 7.4f * d, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val lightningOuter = Stroke(width = 2.9f * d, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val lightningCore = Stroke(width = 1.25f * d, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val lightningBranch = Stroke(width = 0.95f * d, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val lightningSubBranch = Stroke(width = 0.62f * d, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val sunOpticalRing = Stroke(width = 1.15f * d)
    val flareRing = Stroke(width = 0.85f * d)
    val beadShadowRim = Stroke(width = 0.85f * d, cap = StrokeCap.Round)
    val moonLimbRim = Stroke(width = 0.70f * d)
}

/**
 * 11 distinct atmospheric weather scenes resolved purely from live WMO code, day/night flag,
 * precipitation intensity, local dawn/dusk window, and visibility.
 */
enum class WeatherAtmosphereScene(val requiresHighFps: Boolean) {
    SUNNY_DAY(requiresHighFps = false),
    GOLDEN_HOUR(requiresHighFps = false),
    PARTLY_CLOUDY_DAY(requiresHighFps = false),
    OVERCAST_DAY(requiresHighFps = false),
    MIST_FOG(requiresHighFps = false),
    RAIN_3D(requiresHighFps = true),
    FREEZING_RAIN_HAIL(requiresHighFps = true),
    THUNDERSTORM_3D(requiresHighFps = true),
    SNOW_3D(requiresHighFps = true),
    CLEAR_NIGHT(requiresHighFps = false),
    CLOUDY_NIGHT(requiresHighFps = false);

    companion object {
        fun isStormCode(code: Int): Boolean = code == 95 || code == 96 || code == 99
        fun isHailOrFreezingCode(code: Int): Boolean =
            code == 56 || code == 57 || code == 66 || code == 67 || code == 77
        fun isPureSnowCode(code: Int): Boolean =
            code == 71 || code == 73 || code == 75 || code == 85 || code == 86
        fun isRainCode(code: Int): Boolean = code in 51..67 || code in 80..82
        fun isFogCode(code: Int): Boolean = code == 45 || code == 48
        fun isHeavyRainCode(code: Int): Boolean =
            code == 63 || code == 65 || code == 67 || code == 81 || code == 82
        fun isModerateRainCode(code: Int): Boolean =
            code == 55 || code == 61 || code == 66 || code == 80

        private fun circularMinuteDistance(a: Int, b: Int): Int {
            val rawDiff = abs(a - b)
            return minOf(rawDiff, 1440 - rawDiff)
        }

        /**
         * Pure deterministic check whether [currentTimeFormatted] ("HH:mm", "HHhMM", or ISO timestamp)
         * falls within ±55 minutes (circular across midnight) of real local [sunrise] or [sunset].
         */
        fun isGoldenHourWindow(
            currentTimeFormatted: String?,
            sunrise: String?,
            sunset: String?
        ): Boolean {
            val nowMin = parseTimeToMinutes(currentTimeFormatted) ?: return false
            val sunriseMin = parseTimeToMinutes(sunrise)
            val sunsetMin = parseTimeToMinutes(sunset)
            val nearSunrise = sunriseMin != null && circularMinuteDistance(nowMin, sunriseMin) <= 55
            val nearSunset = sunsetMin != null && circularMinuteDistance(nowMin, sunsetMin) <= 55
            return nearSunrise || nearSunset
        }

        internal fun parseTimeToMinutes(raw: String?): Int? {
            if (raw.isNullOrBlank()) return null
            val trimmed = raw.trim()
            val timePart = if (trimmed.contains('T')) trimmed.substringAfter('T') else trimmed
            val clean = timePart.lowercase().replace('h', ':')
            val parts = clean.split(':')
            if (parts.size < 2) return null
            val h = parts[0].trim().toIntOrNull() ?: return null
            val m = parts[1].trim().take(2).toIntOrNull() ?: return null
            if (h !in 0..23 || m !in 0..59) return null
            return h * 60 + m
        }

        fun resolve(
            weatherCode: Int,
            isDay: Boolean,
            precipitationMm: Double = 0.0,
            currentTimeFormatted: String? = null,
            sunrise: String? = null,
            sunset: String? = null,
            visibilityMeters: Double = 10000.0
        ): WeatherAtmosphereScene {
            if (isStormCode(weatherCode)) return THUNDERSTORM_3D
            if (isHailOrFreezingCode(weatherCode)) return FREEZING_RAIN_HAIL
            if (isPureSnowCode(weatherCode)) return SNOW_3D
            if (isRainCode(weatherCode) || precipitationMm >= 0.1) return RAIN_3D
            // Guard against 0.0 / negative / NaN sensor sentinel values
            if (isFogCode(weatherCode) || (visibilityMeters > 0.0 && visibilityMeters < 1500.0)) return MIST_FOG

            if (!isDay) {
                return if (weatherCode == 2 || weatherCode == 3) CLOUDY_NIGHT else CLEAR_NIGHT
            }

            if (weatherCode == 3) return OVERCAST_DAY
            if (weatherCode == 2) return PARTLY_CLOUDY_DAY
            if (isGoldenHourWindow(currentTimeFormatted, sunrise, sunset)) return GOLDEN_HOUR
            return SUNNY_DAY
        }
    }
}

/**
 * Pre-allocated 3-plane parallax particle pool for rain curtains, wind-driven streaks,
 * ice pellets, and dual-harmonic depth-of-field snowflakes (0 GC allocations per frame).
 */
internal class AtmosphereParticlePool(val capacity: Int = 96, seed: Long = 42L) {
    val x = FloatArray(capacity)
    val y = FloatArray(capacity)
    val z = FloatArray(capacity) // 0.16 (far) .. 1.0 (near foreground)
    val speed = FloatArray(capacity)
    val alpha = FloatArray(capacity)
    val phase = FloatArray(capacity)
    val flutterFreq2 = FloatArray(capacity)
    val flutterPhase2 = FloatArray(capacity)
    val rainFallSpeed = FloatArray(capacity)
    val rainStreakLenDp = FloatArray(capacity)
    val rainStrokeWidthDp = FloatArray(capacity)
    val rainStreakAlpha = FloatArray(capacity)
    val snowInitialAngle = FloatArray(capacity)
    val snowRotationSpeed = FloatArray(capacity)

    init {
        val rand = Random(seed)
        for (i in 0 until capacity) {
            x[i] = rand.nextFloat()
            y[i] = rand.nextFloat()
            // Bias slightly toward far/mid planes for realistic depth density
            val zi = 0.16f + rand.nextFloat().pow(1.22f) * 0.84f
            z[i] = zi
            val sp = 0.72f + rand.nextFloat() * 0.92f
            speed[i] = sp
            val lenDp = 13f + rand.nextFloat() * 22f
            val al = 0.42f + rand.nextFloat() * 0.52f
            alpha[i] = al
            phase[i] = rand.nextFloat() * ATMOSPHERE_TWO_PI
            flutterFreq2[i] = 1.65f + rand.nextFloat() * 1.40f
            flutterPhase2[i] = rand.nextFloat() * ATMOSPHERE_TWO_PI

            rainFallSpeed[i] = sp * (0.90f + zi * 1.52f)
            rainStreakLenDp[i] = lenDp * (0.88f + zi * 1.45f)
            // Crisp legible depth-scaled rain stroke widths (0.7..1.8 dp)
            rainStrokeWidthDp[i] = (0.70f + ((zi - 0.16f) / 0.84f) * 1.10f).coerceIn(0.70f, 1.80f)
            rainStreakAlpha[i] = (al * (0.42f + zi * 0.56f)).coerceIn(0.22f, 0.90f)
            snowInitialAngle[i] = rand.nextFloat() * 360f
            val rotDir = if (i % 2 == 0) 1f else -1f
            snowRotationSpeed[i] = rotDir * (14f + rand.nextFloat() * 28f)
        }
    }
}

/**
 * Restrained micro-condensation droplets on the glass pane (1.2..2.8 dp) with natural
 * stick-slip downward movement. Never looks like cartoon cyan bubbles.
 */
internal class GlassRefractionDrops(val count: Int = 10, seed: Long = 137L) {
    val x = FloatArray(count)
    val y = FloatArray(count)
    val radiusDp = FloatArray(count)
    val trickleSpeedDp = FloatArray(count)
    val wobblePhase = FloatArray(count)
    val alpha = FloatArray(count)

    init {
        val rand = Random(seed)
        for (i in 0 until count) {
            x[i] = 0.06f + rand.nextFloat() * 0.88f
            y[i] = 0.18f + rand.nextFloat() * 0.80f
            val isHero = i < 4
            radiusDp[i] = if (isHero) 2.6f + rand.nextFloat() * 1.0f else 1.7f + rand.nextFloat() * 0.9f
            trickleSpeedDp[i] = if (isHero) 0.032f + rand.nextFloat() * 0.028f else 0.0f
            wobblePhase[i] = rand.nextFloat() * ATMOSPHERE_TWO_PI
            alpha[i] = if (isHero) 0.48f + rand.nextFloat() * 0.20f else 0.34f + rand.nextFloat() * 0.18f
        }
    }
}

/**
 * Monotonic stick-slip progression helper in normalized [0, 1) screen height:
 * pauses briefly under surface tension, then accelerates downward smoothly.
 */
internal fun computeStickSlipPosition(
    baseY: Float,
    elapsed: Float,
    speed: Float,
    phase: Float
): Float {
    if (!elapsed.isFinite() || !speed.isFinite() || speed <= 0f) return ((baseY % 1f) + 1f) % 1f
    val raw = baseY + elapsed * speed + sin(elapsed * speed * 12f + phase) * 0.0085f
    return ((raw % 1f) + 1f) % 1f
}

/**
 * Pure deterministic astronomical screen-space positioning for Sun (day) and Moon (night)
 * driven by local [currentTimeFormatted], [sunrise], and [sunset].
 * Returns normalized screen coordinates (xFrac, yFrac) safely framed below top app bar chrome.
 */
internal fun computeCelestialScreenPosition(
    currentTimeFormatted: String?,
    sunrise: String?,
    sunset: String?,
    isDay: Boolean
): Offset {
    val defaultPos = if (isDay) Offset(0.78f, 0.24f) else Offset(0.80f, 0.23f)
    val nowMin = WeatherAtmosphereScene.parseTimeToMinutes(currentTimeFormatted) ?: return defaultPos
    val sunriseMin = WeatherAtmosphereScene.parseTimeToMinutes(sunrise) ?: return defaultPos
    val sunsetMin = WeatherAtmosphereScene.parseTimeToMinutes(sunset) ?: return defaultPos

    if (isDay) {
        val daySpan = ((sunsetMin - sunriseMin) + 1440) % 1440
        if (daySpan !in 60..1380) return defaultPos
        val elapsedSinceSunrise = ((nowMin - sunriseMin) + 1440) % 1440
        val progress = if (elapsedSinceSunrise <= daySpan) {
            (elapsedSinceSunrise.toFloat() / daySpan.toFloat()).coerceIn(0f, 1f)
        } else {
            // Slightly before sunrise or after sunset: clamp gracefully near horizon
            val distToSunrise = ((sunriseMin - nowMin) + 1440) % 1440
            val distToSunset = ((nowMin - sunsetMin) + 1440) % 1440
            if (distToSunrise < distToSunset) 0f else 1f
        }
        val xFrac = 0.14f + 0.72f * progress
        val elevation = sin(progress * ATMOSPHERE_PI).coerceIn(0f, 1f)
        val yFrac = 0.56f - 0.37f * elevation
        return Offset(xFrac.coerceIn(0.10f, 0.90f), yFrac.coerceIn(0.17f, 0.60f))
    } else {
        val nightSpan = ((sunriseMin - sunsetMin) + 1440) % 1440
        if (nightSpan !in 60..1380) return defaultPos
        val elapsedSinceSunset = ((nowMin - sunsetMin) + 1440) % 1440
        val progress = if (elapsedSinceSunset <= nightSpan) {
            (elapsedSinceSunset.toFloat() / nightSpan.toFloat()).coerceIn(0f, 1f)
        } else {
            val distToSunset = ((sunsetMin - nowMin) + 1440) % 1440
            val distToSunrise = ((nowMin - sunriseMin) + 1440) % 1440
            if (distToSunset < distToSunrise) 0f else 1f
        }
        val xFrac = 0.16f + 0.68f * progress
        val elevation = sin(progress * ATMOSPHERE_PI).coerceIn(0f, 1f)
        val yFrac = 0.50f - 0.29f * elevation
        return Offset(xFrac.coerceIn(0.12f, 0.88f), yFrac.coerceIn(0.19f, 0.54f))
    }
}

/**
 * Reusable mutable lightning scheduler state holder for thunderstorms (0 GC allocations per frame).
 */
internal class StormFlashState(
    var intensity: Float = 0f,
    var sheetGlow: Float = 0f,
    var showBolt: Boolean = false,
    var boltVariant: Int = 0,
    var originXFrac: Float = 0.5f
) {
    fun set(
        intensity: Float,
        sheetGlow: Float,
        showBolt: Boolean,
        boltVariant: Int,
        originXFrac: Float
    ): StormFlashState {
        this.intensity = intensity
        this.sheetGlow = sheetGlow
        this.showBolt = showBolt
        this.boltVariant = boltVariant
        this.originXFrac = originXFrac
        return this
    }
}

private val STORM_CYCLE_DURATIONS = floatArrayOf(5.8f, 4.2f, 7.6f, 5.1f, 9.3f, 4.7f, 6.9f)
private val STORM_TOTAL_PERIOD: Float = STORM_CYCLE_DURATIONS.sum()
private val STORM_ORIGIN_X = floatArrayOf(0.64f, 0.28f, 0.74f, 0.42f, 0.56f, 0.22f, 0.80f, 0.48f)

internal fun evaluateStormFlashInto(elapsed: Float, out: StormFlashState): StormFlashState {
    if (!elapsed.isFinite()) return out.set(0f, 0f, false, 0, 0.5f)
    val safeElapsed = if (elapsed >= 0f) elapsed else 0f
    val epoch = floor(safeElapsed / STORM_TOTAL_PERIOD).toInt()
    var local = safeElapsed - epoch * STORM_TOTAL_PERIOD
    var cycleIdx = 0
    while (cycleIdx < STORM_CYCLE_DURATIONS.lastIndex && local >= STORM_CYCLE_DURATIONS[cycleIdx]) {
        local -= STORM_CYCLE_DURATIONS[cycleIdx]
        cycleIdx++
    }
    val dur = STORM_CYCLE_DURATIONS[cycleIdx]
    val variant = (epoch * 7 + cycleIdx) and 7
    val originX = STORM_ORIGIN_X[variant]

    // Primary return stroke with realistic 55–85 ms secondary flicker
    val strikeStart = 0.85f
    val strikeEnd = 1.24f
    val flickerStart = 1.32f
    val flickerEnd = 1.50f
    val sheetStart = dur * 0.58f
    val sheetEnd = sheetStart + 0.56f

    return when {
        local in strikeStart..strikeEnd -> {
            val p = (local - strikeStart) / (strikeEnd - strikeStart)
            val env = (if (p < 0.14f) p / 0.14f else (1f - (p - 0.14f) / 0.86f).pow(1.6f)).coerceIn(0f, 1f)
            out.set(
                intensity = env * 0.92f,
                sheetGlow = env * 0.65f,
                showBolt = env > 0.10f,
                boltVariant = variant,
                originXFrac = originX
            )
        }
        local in flickerStart..flickerEnd -> {
            val p = (local - flickerStart) / (flickerEnd - flickerStart)
            val env = sin(p * ATMOSPHERE_PI).coerceIn(0f, 1f)
            out.set(
                intensity = env * 0.44f,
                sheetGlow = env * 0.34f,
                showBolt = env > 0.25f,
                boltVariant = variant,
                originXFrac = originX
            )
        }
        local in sheetStart..sheetEnd -> {
            val p = (local - sheetStart) / (sheetEnd - sheetStart)
            val glow = sin(p * ATMOSPHERE_PI).coerceIn(0f, 1f) * 0.24f
            out.set(
                intensity = glow,
                sheetGlow = glow,
                showBolt = false,
                boltVariant = variant,
                originXFrac = STORM_ORIGIN_X[(variant + 3) and 7]
            )
        }
        else -> out.set(0f, 0f, false, variant, originX)
    }
}

internal fun evaluateStormFlash(elapsed: Float): StormFlashState =
    evaluateStormFlashInto(elapsed, StormFlashState())

/**
 * Pre-computed fractal midpoint-displacement lightning bolts stored in flat primitive FloatArrays.
 * 8 distinct variants, 18 main leader segments + 3 crooked sub-branches per bolt (0 GC per frame).
 */
internal class FractalLightningPool(val variantCount: Int = 8, seed: Long = 9001L) {
    val mainSegCount = 16
    val branchCount = 3
    val branchSegCount = 4

    // Normalized relative X offsets (scaled by minDim * 0.18) and absolute Y fractions [0.16..0.68]
    val mainDx = FloatArray(variantCount * (mainSegCount + 1))
    val mainY = FloatArray(variantCount * (mainSegCount + 1))
    val branchDx = FloatArray(variantCount * branchCount * (branchSegCount + 1))
    val branchY = FloatArray(variantCount * branchCount * (branchSegCount + 1))

    init {
        val rand = Random(seed)
        val mainPts = mainSegCount + 1
        val brPts = branchSegCount + 1

        for (v in 0 until variantCount) {
            val mBase = v * mainPts
            mainDx[mBase] = 0f
            mainY[mBase] = 0.16f
            mainDx[mBase + mainSegCount] = (rand.nextFloat() - 0.5f) * 0.34f
            mainY[mBase + mainSegCount] = 0.58f + rand.nextFloat() * 0.12f

            // Iterative midpoint displacement (4 subdivisions: 1 -> 2 -> 4 -> 8 -> 16)
            var step = mainSegCount
            var amp = 0.42f
            while (step > 1) {
                val half = step / 2
                var i = 0
                while (i < mainSegCount) {
                    val left = mBase + i
                    val right = mBase + i + step
                    val mid = mBase + i + half
                    mainDx[mid] = (mainDx[left] + mainDx[right]) * 0.5f + (rand.nextFloat() - 0.5f) * amp
                    mainY[mid] = (mainY[left] + mainY[right]) * 0.5f + (rand.nextFloat() - 0.5f) * 0.012f
                    i += step
                }
                step = half
                amp *= 0.54f
            }

            // 3 forked sub-branches springing from distinct leader nodes
            val anchorIndices = intArrayOf(3 + (v % 2), 7 + (v % 3), 10 + (v % 2))
            for (b in 0 until branchCount) {
                val anchorIdx = anchorIndices[b].coerceIn(2, mainSegCount - 2)
                val startDx = mainDx[mBase + anchorIdx]
                val startY = mainY[mBase + anchorIdx]
                val sign = if ((b + v) % 2 == 0) 1f else -1f
                val bBase = (v * branchCount + b) * brPts
                var curDx = startDx
                var curY = startY
                branchDx[bBase] = curDx
                branchY[bBase] = curY
                for (s in 1..branchSegCount) {
                    curDx += sign * (0.09f + rand.nextFloat() * 0.11f) + (rand.nextFloat() - 0.5f) * 0.08f
                    curY += 0.032f + rand.nextFloat() * 0.028f
                    branchDx[bBase + s] = curDx
                    branchY[bBase + s] = curY
                }
            }
        }
    }
}

/**
 * Pre-allocated atmospheric bokeh / soft mist aerosol pool for fallback fog clouds and sun motes.
 */
internal class AtmosphericBokehPool(val count: Int = 18, seed: Long = 808L) {
    val x = FloatArray(count)
    val y = FloatArray(count)
    val radiusFrac = FloatArray(count)
    val driftSpeed = FloatArray(count)
    val pulseFreq = FloatArray(count)
    val phase = FloatArray(count)
    val baseAlpha = FloatArray(count)

    init {
        val rand = Random(seed)
        for (i in 0 until count) {
            x[i] = rand.nextFloat()
            y[i] = 0.18f + rand.nextFloat() * 0.72f
            radiusFrac[i] = 0.045f + rand.nextFloat() * 0.075f
            driftSpeed[i] = 0.008f + rand.nextFloat() * 0.016f
            pulseFreq[i] = 0.45f + rand.nextFloat() * 0.95f
            phase[i] = rand.nextFloat() * ATMOSPHERE_TWO_PI
            baseAlpha[i] = 0.05f + rand.nextFloat() * 0.08f
        }
    }
}

/**
 * Pre-allocated drifting soft cloud layer positions for API 24–32 / software fallback rendering.
 */
internal class VolumetricCloudClusterPool(val count: Int = 11, seed: Long = 314L) {
    val baseX = FloatArray(count)
    val baseY = FloatArray(count)
    val depthLayer = IntArray(count) // 0 = far, 1 = mid, 2 = near
    val scale = FloatArray(count)
    val speed = FloatArray(count)
    val phase = FloatArray(count)

    init {
        val rand = Random(seed)
        for (i in 0 until count) {
            val layer = when {
                i < 4 -> 0
                i < 8 -> 1
                else -> 2
            }
            depthLayer[i] = layer
            baseX[i] = (i.toFloat() / count) + rand.nextFloat() * 0.14f
            baseY[i] = when (layer) {
                0 -> 0.20f + rand.nextFloat() * 0.11f
                1 -> 0.26f + rand.nextFloat() * 0.14f
                else -> 0.34f + rand.nextFloat() * 0.16f
            }
            scale[i] = when (layer) {
                0 -> 0.85f + rand.nextFloat() * 0.35f
                1 -> 1.05f + rand.nextFloat() * 0.42f
                else -> 1.25f + rand.nextFloat() * 0.48f
            }
            speed[i] = when (layer) {
                0 -> 0.007f + rand.nextFloat() * 0.004f
                1 -> 0.012f + rand.nextFloat() * 0.007f
                else -> 0.018f + rand.nextFloat() * 0.010f
            }
            phase[i] = rand.nextFloat() * ATMOSPHERE_TWO_PI
        }
    }
}

/**
 * Realistic power-law magnitude starfield with 4 authentic B/A/G/K stellar color temperatures,
 * anchored cleanly below the WeatherTopAppBar chrome.
 */
internal class CosmosStarfield(val count: Int = 85, seed: Long = 2026L) {
    val x = FloatArray(count)
    val y = FloatArray(count)
    val sizeDp = FloatArray(count)
    val baseAlpha = FloatArray(count)
    val twinkleFreq = FloatArray(count)
    val phase = FloatArray(count)
    val tintIndex = IntArray(count)

    init {
        val rand = Random(seed)
        for (i in 0 until count) {
            x[i] = rand.nextFloat()
            y[i] = 0.16f + rand.nextFloat() * 0.66f
            // Power-law brightness: razor-sharp pinpoint stars, 14 medium, 8 bright hero stars with 4-pt glints
            when {
                i < 8 -> {
                    sizeDp[i] = 1.18f + rand.nextFloat() * 0.40f
                    baseAlpha[i] = 0.84f + rand.nextFloat() * 0.15f
                }
                i < 22 -> {
                    sizeDp[i] = 0.75f + rand.nextFloat() * 0.30f
                    baseAlpha[i] = 0.58f + rand.nextFloat() * 0.24f
                }
                else -> {
                    sizeDp[i] = 0.38f + rand.nextFloat() * 0.30f
                    baseAlpha[i] = 0.26f + rand.nextFloat() * 0.36f
                }
            }
            twinkleFreq[i] = 0.9f + rand.nextFloat() * 2.8f
            phase[i] = rand.nextFloat() * ATMOSPHERE_TWO_PI
            tintIndex[i] = when (i % 10) {
                0, 1 -> 0 // B (blue-white)
                2, 3, 4, 5 -> 1 // A (crisp white)
                6, 7, 8 -> 2 // G (warm white)
                else -> 3 // K (soft amber)
            }
        }
    }

    fun resolveColor(index: Int): Color = when (tintIndex[index]) {
        0 -> STAR_COLOR_B
        1 -> STAR_COLOR_A
        2 -> STAR_COLOR_G
        else -> STAR_COLOR_K
    }
}
