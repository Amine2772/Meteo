package fr.meteomeru.app.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.abs
import kotlin.random.Random

internal const val ATMOSPHERE_PI = 3.14159265f
internal const val ATMOSPHERE_TWO_PI = 6.2831853f

// Star color temperature palette (unboxed lookup by Int tintIndex in CosmosStarfield)
internal val STAR_COLOR_WARM = Color(0xFFFEF3C7)
internal val STAR_COLOR_COOL = Color(0xFFBAE6FD)
internal val STAR_COLOR_WHITE = Color.White

/**
 * Density-scaled Stroke cache created ONCE per layout/density change inside `drawWithCache`.
 * Guarantees consistent physical dp thickness across mdpi..4K displays with 0 per-frame allocations.
 */
internal class AtmosphereStrokeCache(density: Float) {
    private val d = density.coerceIn(0.75f, 5.0f)
    val splash = Stroke(width = 0.75f * d)
    val sunRing = Stroke(width = 1.35f * d)
    val flareRing = Stroke(width = 0.85f * d)
    val lightningAura = Stroke(width = 5.4f * d, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val lightningOuter = Stroke(width = 2.3f * d, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val lightningCore = Stroke(width = 1.05f * d, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val dropCaustic = Stroke(width = 0.85f * d, cap = StrokeCap.Round)
    val dropInnerRim = Stroke(width = 0.65f * d, cap = StrokeCap.Round)
}

/**
 * 11 distinct Xiaomi HyperOS–inspired atmospheric weather scenes resolved purely
 * from live WMO code, day/night flag, precipitation intensity, local dawn/dusk window, and visibility.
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
 * Pre-allocated 3D particle pool for multi-plane rain streaks, hail pellets, and depth-of-field snowflakes.
 * Lengths and widths are stored in DPI-independent `dp` units; 100% flat primitive FloatArrays (0 GC/frame).
 */
internal class AtmosphereParticlePool(val capacity: Int = 84, seed: Long = 42L) {
    val x = FloatArray(capacity)
    val y = FloatArray(capacity)
    val z = FloatArray(capacity) // 0.18 (far) .. 1.0 (near foreground)
    val speed = FloatArray(capacity)
    val alpha = FloatArray(capacity)
    val phase = FloatArray(capacity)
    val rainFallSpeed = FloatArray(capacity)
    val rainStreakLenDp = FloatArray(capacity)
    val rainStrokeWidthDp = FloatArray(capacity)
    val rainStreakAlpha = FloatArray(capacity)

    init {
        val rand = Random(seed)
        for (i in 0 until capacity) {
            x[i] = rand.nextFloat()
            y[i] = rand.nextFloat()
            val zi = 0.18f + rand.nextFloat() * 0.82f
            z[i] = zi
            val sp = 0.65f + rand.nextFloat() * 0.95f
            speed[i] = sp
            val lenDp = 10f + rand.nextFloat() * 18f
            val al = 0.38f + rand.nextFloat() * 0.56f
            alpha[i] = al
            phase[i] = rand.nextFloat() * ATMOSPHERE_TWO_PI

            rainFallSpeed[i] = sp * (0.90f + zi * 1.35f)
            rainStreakLenDp[i] = lenDp * (0.88f + zi * 1.25f)
            rainStrokeWidthDp[i] = 0.48f + zi * 0.92f
            rainStreakAlpha[i] = (al * zi * 0.78f).coerceIn(0.12f, 0.82f)
        }
    }
}

/**
 * Xiaomi HyperOS signature 3D convex glass raindrops clinging to and trickling down the display glass.
 * All physical droplet sizes, trickle speeds, and wet trails are stored in `dp` units so droplets look
 * genuinely tactile and 3D on both mdpi tablets and 4K/WQHD+ flagship OLED displays.
 */
internal class GlassRefractionDrops(val count: Int = 22, seed: Long = 137L) {
    val x = FloatArray(count)
    val y = FloatArray(count)
    val radiusDp = FloatArray(count)
    val elongation = FloatArray(count)
    val trickleSpeedDp = FloatArray(count)
    val wobblePhase = FloatArray(count)
    val alpha = FloatArray(count)
    val trailLengthDp = FloatArray(count)

    init {
        val rand = Random(seed)
        for (i in 0 until count) {
            x[i] = 0.04f + rand.nextFloat() * 0.92f
            y[i] = 0.16f + rand.nextFloat() * 0.84f
            // Mix of crisp tiny condensation micro-beads and prominent 3D refractive hero drops
            val isHeroDrop = i < 9
            radiusDp[i] = if (isHeroDrop) 3.1f + rand.nextFloat() * 3.3f else 1.4f + rand.nextFloat() * 1.6f
            val isTrickling = isHeroDrop || rand.nextFloat() > 0.55f
            elongation[i] = if (isTrickling) 1.22f + rand.nextFloat() * 0.24f else 1.06f + rand.nextFloat() * 0.08f
            trickleSpeedDp[i] = if (isTrickling) (14f + rand.nextFloat() * 32f) else 0f
            wobblePhase[i] = rand.nextFloat() * ATMOSPHERE_TWO_PI
            trailLengthDp[i] = if (isTrickling) (16f + rand.nextFloat() * 36f) else 0f
            alpha[i] = if (isHeroDrop) (0.66f + rand.nextFloat() * 0.28f) else (0.42f + rand.nextFloat() * 0.34f)
        }
    }
}

/**
 * Pre-allocated out-of-focus cinematic bokeh light blooms for rainy windows, sunny dust motes,
 * and drifting mist aerosols (radius relative to min(width, height)).
 */
internal class AtmosphericBokehPool(val count: Int = 18, seed: Long = 808L) {
    val x = FloatArray(count)
    val y = FloatArray(count)
    val radiusFrac = FloatArray(count)
    val driftSpeed = FloatArray(count)
    val pulseFreq = FloatArray(count)
    val phase = FloatArray(count)
    val baseAlpha = FloatArray(count)
    val warmTint = FloatArray(count) // 0 = cool cyan/blue, 1 = warm gold/amber

    init {
        val rand = Random(seed)
        for (i in 0 until count) {
            x[i] = rand.nextFloat()
            y[i] = 0.18f + rand.nextFloat() * 0.74f
            radiusFrac[i] = 0.030f + rand.nextFloat() * 0.068f
            driftSpeed[i] = 0.008f + rand.nextFloat() * 0.018f
            pulseFreq[i] = 0.55f + rand.nextFloat() * 1.15f
            phase[i] = rand.nextFloat() * ATMOSPHERE_TWO_PI
            baseAlpha[i] = 0.05f + rand.nextFloat() * 0.09f
            warmTint[i] = if (i % 3 == 0) 1f else 0f
        }
    }
}

/**
 * Pre-allocated 3D volumetric drifting cloud clusters (far / mid / near depth planes),
 * anchored cleanly below the opaque WeatherTopAppBar chrome (21%..45% screen height).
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
                0 -> 0.21f + rand.nextFloat() * 0.10f
                1 -> 0.25f + rand.nextFloat() * 0.13f
                else -> 0.30f + rand.nextFloat() * 0.14f
            }
            scale[i] = when (layer) {
                0 -> 0.72f + rand.nextFloat() * 0.32f
                1 -> 0.94f + rand.nextFloat() * 0.38f
                else -> 1.14f + rand.nextFloat() * 0.42f
            }
            speed[i] = when (layer) {
                0 -> 0.008f + rand.nextFloat() * 0.005f
                1 -> 0.015f + rand.nextFloat() * 0.009f
                else -> 0.024f + rand.nextFloat() * 0.012f
            }
            phase[i] = rand.nextFloat() * ATMOSPHERE_TWO_PI
        }
    }
}

/**
 * Pre-allocated raindrop splash ripples along the lower screen mist plane (radii in `dp`).
 */
internal class SplashRipplePool(val count: Int = 16, seed: Long = 509L) {
    val x = FloatArray(count)
    val yBand = FloatArray(count)
    val rate = FloatArray(count)
    val phase = FloatArray(count)
    val maxRadiusDp = FloatArray(count)

    init {
        val rand = Random(seed)
        for (i in 0 until count) {
            x[i] = 0.04f + rand.nextFloat() * 0.92f
            yBand[i] = 0.87f + rand.nextFloat() * 0.11f
            rate[i] = 1.05f + rand.nextFloat() * 1.25f
            phase[i] = rand.nextFloat()
            maxRadiusDp[i] = 5.0f + rand.nextFloat() * 9.0f
        }
    }
}

/**
 * Pre-allocated pinpoint starfield with unboxed stellar color-temperature indices (0 = warm, 1 = cool, 2 = white),
 * distributed cleanly below the opaque TopAppBar chrome.
 */
internal class CosmosStarfield(val count: Int = 65, seed: Long = 2026L) {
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
            y[i] = 0.17f + rand.nextFloat() * 0.65f
            sizeDp[i] = 0.45f + rand.nextFloat() * 0.95f
            baseAlpha[i] = 0.30f + rand.nextFloat() * 0.68f
            twinkleFreq[i] = 1.4f + rand.nextFloat() * 3.8f
            phase[i] = rand.nextFloat() * ATMOSPHERE_TWO_PI
            tintIndex[i] = when (i % 7) {
                0 -> 0
                1, 2 -> 1
                else -> 2
            }
        }
    }

    fun resolveColor(index: Int): Color = when (tintIndex[index]) {
        0 -> STAR_COLOR_WARM
        1 -> STAR_COLOR_COOL
        else -> STAR_COLOR_WHITE
    }
}
