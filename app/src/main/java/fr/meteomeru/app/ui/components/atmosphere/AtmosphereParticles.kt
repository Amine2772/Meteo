package fr.meteomeru.app.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.random.Random

internal const val ATMOSPHERE_PI = 3.14159265f
internal const val ATMOSPHERE_TWO_PI = 6.2831853f

// Pre-allocated Stroke objects to guarantee 0 GC heap allocations per 60/120 Hz draw pass
internal val STROKE_SPLASH = Stroke(width = 1.25f)
internal val STROKE_SUN_RING = Stroke(width = 3.0f)
internal val STROKE_FLARE_RING = Stroke(width = 1.6f)
internal val STROKE_LIGHTNING_AURA = Stroke(width = 11.0f, cap = StrokeCap.Round, join = StrokeJoin.Round)
internal val STROKE_LIGHTNING_OUTER = Stroke(width = 4.6f, cap = StrokeCap.Round, join = StrokeJoin.Round)
internal val STROKE_LIGHTNING_CORE = Stroke(width = 2.0f, cap = StrokeCap.Round, join = StrokeJoin.Round)
internal val STROKE_DROP_CAUSTIC = Stroke(width = 1.35f, cap = StrokeCap.Round)
internal val STROKE_DROP_INNER_RIM = Stroke(width = 1.05f, cap = StrokeCap.Round)

/**
 * 11 distinct Xiaomi HyperOS–inspired atmospheric weather scenes resolved purely
 * from live WMO code, day/night flag, precipitation intensity, and local dawn/dusk window.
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

        /**
         * Pure deterministic check whether [currentTimeFormatted] ("HH:mm" or "HHhMM") falls
         * within ±55 minutes of real local [sunrise] or [sunset] for Golden Hour / Twilight lighting.
         */
        fun isGoldenHourWindow(
            currentTimeFormatted: String?,
            sunrise: String?,
            sunset: String?
        ): Boolean {
            val nowMin = parseTimeToMinutes(currentTimeFormatted) ?: return false
            val sunriseMin = parseTimeToMinutes(sunrise)
            val sunsetMin = parseTimeToMinutes(sunset)
            val nearSunrise = sunriseMin != null && kotlin.math.abs(nowMin - sunriseMin) <= 55
            val nearSunset = sunsetMin != null && kotlin.math.abs(nowMin - sunsetMin) <= 55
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
            if (isFogCode(weatherCode) || visibilityMeters < 1500.0) return MIST_FOG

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
 * 100% flat primitive FloatArrays -> zero GC heap allocations per frame.
 */
internal class AtmosphereParticlePool(val capacity: Int = 84, seed: Long = 42L) {
    val x = FloatArray(capacity)
    val y = FloatArray(capacity)
    val z = FloatArray(capacity) // 0.18 (far) .. 1.0 (near foreground)
    val speed = FloatArray(capacity)
    val length = FloatArray(capacity)
    val alpha = FloatArray(capacity)
    val phase = FloatArray(capacity)
    val rainFallSpeed = FloatArray(capacity)
    val rainStreakLen = FloatArray(capacity)
    val rainStrokeWidth = FloatArray(capacity)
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
            val len = 18f + rand.nextFloat() * 40f
            length[i] = len
            val al = 0.38f + rand.nextFloat() * 0.56f
            alpha[i] = al
            phase[i] = rand.nextFloat() * ATMOSPHERE_TWO_PI

            rainFallSpeed[i] = sp * (0.90f + zi * 1.35f)
            rainStreakLen[i] = len * (0.88f + zi * 1.25f)
            rainStrokeWidth[i] = 0.95f + zi * 1.95f
            rainStreakAlpha[i] = (al * zi * 0.78f).coerceIn(0.12f, 0.82f)
        }
    }
}

/**
 * Xiaomi HyperOS signature 3D convex glass raindrops clinging to and trickling down the display glass.
 * Each bead tracks radius, vertical elongation (teardrop gravity stretch), trickle velocity,
 * stop-and-go wobble phase, and glistening micro-trail length.
 */
internal class GlassRefractionDrops(val count: Int = 22, seed: Long = 137L) {
    val x = FloatArray(count)
    val y = FloatArray(count)
    val radius = FloatArray(count)
    val elongation = FloatArray(count)
    val trickleSpeed = FloatArray(count)
    val wobblePhase = FloatArray(count)
    val alpha = FloatArray(count)
    val trailLength = FloatArray(count)

    init {
        val rand = Random(seed)
        for (i in 0 until count) {
            x[i] = 0.04f + rand.nextFloat() * 0.92f
            y[i] = rand.nextFloat()
            // Mix of crisp tiny condensation micro-beads and prominent 3D refractive hero drops
            val isHeroDrop = i < 9
            val r = if (isHeroDrop) 4.4f + rand.nextFloat() * 4.4f else 2.2f + rand.nextFloat() * 2.4f
            radius[i] = r
            val isTrickling = isHeroDrop || rand.nextFloat() > 0.55f
            elongation[i] = if (isTrickling) 1.22f + rand.nextFloat() * 0.24f else 1.06f + rand.nextFloat() * 0.08f
            trickleSpeed[i] = if (isTrickling) (0.045f + rand.nextFloat() * 0.115f) else 0f
            wobblePhase[i] = rand.nextFloat() * ATMOSPHERE_TWO_PI
            trailLength[i] = if (isTrickling) (26f + rand.nextFloat() * 58f) else 0f
            alpha[i] = if (isHeroDrop) (0.64f + rand.nextFloat() * 0.30f) else (0.40f + rand.nextFloat() * 0.36f)
        }
    }
}

/**
 * Pre-allocated out-of-focus cinematic bokeh light blooms for rainy windows, sunny dust motes,
 * and drifting mist aerosols.
 */
internal class AtmosphericBokehPool(val count: Int = 18, seed: Long = 808L) {
    val x = FloatArray(count)
    val y = FloatArray(count)
    val radiusFrac = FloatArray(count) // relative to screen width
    val driftSpeed = FloatArray(count)
    val pulseFreq = FloatArray(count)
    val phase = FloatArray(count)
    val baseAlpha = FloatArray(count)
    val warmTint = FloatArray(count) // 0 = cool cyan/blue, 1 = warm gold/amber

    init {
        val rand = Random(seed)
        for (i in 0 until count) {
            x[i] = rand.nextFloat()
            y[i] = 0.06f + rand.nextFloat() * 0.84f
            radiusFrac[i] = 0.032f + rand.nextFloat() * 0.075f
            driftSpeed[i] = 0.008f + rand.nextFloat() * 0.018f
            pulseFreq[i] = 0.55f + rand.nextFloat() * 1.15f
            phase[i] = rand.nextFloat() * ATMOSPHERE_TWO_PI
            baseAlpha[i] = 0.05f + rand.nextFloat() * 0.09f
            warmTint[i] = if (i % 3 == 0) 1f else 0f
        }
    }
}

/**
 * Pre-allocated 3D volumetric drifting cloud clusters (far / mid / near depth planes)
 * used across partly cloudy, overcast, rainy, stormy, and moonlit night scenes.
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
                0 -> 0.07f + rand.nextFloat() * 0.16f
                1 -> 0.13f + rand.nextFloat() * 0.20f
                else -> 0.20f + rand.nextFloat() * 0.22f
            }
            scale[i] = when (layer) {
                0 -> 0.72f + rand.nextFloat() * 0.35f
                1 -> 0.95f + rand.nextFloat() * 0.42f
                else -> 1.18f + rand.nextFloat() * 0.48f
            }
            speed[i] = when (layer) {
                0 -> 0.008f + rand.nextFloat() * 0.005f
                1 -> 0.015f + rand.nextFloat() * 0.009f
                else -> 0.025f + rand.nextFloat() * 0.012f
            }
            phase[i] = rand.nextFloat() * ATMOSPHERE_TWO_PI
        }
    }
}

/**
 * Pre-allocated raindrop splash ripples along the lower screen mist plane.
 */
internal class SplashRipplePool(val count: Int = 16, seed: Long = 509L) {
    val x = FloatArray(count)
    val yBand = FloatArray(count)
    val rate = FloatArray(count)
    val phase = FloatArray(count)
    val maxRadius = FloatArray(count)

    init {
        val rand = Random(seed)
        for (i in 0 until count) {
            x[i] = 0.04f + rand.nextFloat() * 0.92f
            yBand[i] = 0.87f + rand.nextFloat() * 0.11f
            rate[i] = 1.05f + rand.nextFloat() * 1.25f
            phase[i] = rand.nextFloat()
            maxRadius[i] = 8f + rand.nextFloat() * 15f
        }
    }
}

/**
 * Pre-allocated pinpoint starfield with realistic stellar color temperatures (warm/white/blue-white).
 */
internal class CosmosStarfield(val count: Int = 65, seed: Long = 2026L) {
    val x = FloatArray(count)
    val y = FloatArray(count)
    val size = FloatArray(count)
    val baseAlpha = FloatArray(count)
    val twinkleFreq = FloatArray(count)
    val phase = FloatArray(count)
    val color = Array(count) { Color.White }

    init {
        val rand = Random(seed)
        val warmStar = Color(0xFFFEF3C7)
        val coolStar = Color(0xFFBAE6FD)
        for (i in 0 until count) {
            x[i] = rand.nextFloat()
            y[i] = rand.nextFloat() * 0.78f
            size[i] = 0.65f + rand.nextFloat() * 1.25f
            baseAlpha[i] = 0.30f + rand.nextFloat() * 0.68f
            twinkleFreq[i] = 1.4f + rand.nextFloat() * 3.8f
            phase[i] = rand.nextFloat() * ATMOSPHERE_TWO_PI
            color[i] = when (i % 7) {
                0 -> warmStar
                1, 2 -> coolStar
                else -> Color.White
            }
        }
    }
}
