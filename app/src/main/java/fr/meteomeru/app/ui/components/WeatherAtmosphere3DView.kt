package fr.meteomeru.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private const val PI_F = 3.14159265f

// Pre-allocated Stroke instances to guarantee 0 GC object allocations per 120 Hz draw pass
private val CLOUD_RIM_STROKE = Stroke(width = 2.0f, cap = StrokeCap.Round, join = StrokeJoin.Round)
private val SUN_RING_STROKE = Stroke(width = 3.5f)
private val SPLASH_STROKE = Stroke(width = 1.1f)
private val LIGHTNING_OUTER_STROKE = Stroke(width = 4.8f, cap = StrokeCap.Round, join = StrokeJoin.Round)
private val LIGHTNING_INNER_STROKE = Stroke(width = 2.2f, cap = StrokeCap.Round, join = StrokeJoin.Round)

private fun isWmoStormCode(code: Int): Boolean = code == 95 || code == 96 || code == 99
private fun isWmoHailOrFreezingCode(code: Int): Boolean = code == 56 || code == 57 || code == 66 || code == 67 || code == 77
private fun isWmoSnowCode(code: Int): Boolean = code == 71 || code == 73 || code == 75 || code == 77 || code == 85 || code == 86
private fun isWmoPureSnowCode(code: Int): Boolean = code == 71 || code == 73 || code == 75 || code == 85 || code == 86
private fun isWmoRainCode(code: Int): Boolean = code in 51..67 || code in 80..82
private fun isWmoFogCode(code: Int): Boolean = code == 45 || code == 48
private fun isWmoOvercastCode(code: Int): Boolean = code == 2 || code == 3 || code == 45 || code == 48
private fun isWmoHeavyRainCode(code: Int): Boolean = code == 63 || code == 65 || code == 67 || code == 81 || code == 82
private fun isWmoModerateRainCode(code: Int): Boolean = code == 55 || code == 61 || code == 66 || code == 80

private val CLOUD_PALETTE_RAIN = Triple(
    Brush.verticalGradient(
        listOf(
            Color(0xFF0F172A).copy(alpha = 0.85f),
            Color(0xFF1E293B).copy(alpha = 0.65f),
            Color(0xFF334155).copy(alpha = 0.0f)
        )
    ),
    Brush.verticalGradient(
        listOf(
            Color(0xFF0A0F1D).copy(alpha = 0.92f),
            Color(0xFF1E293B).copy(alpha = 0.72f),
            Color(0xFF334155).copy(alpha = 0.0f)
        )
    ),
    Color(0xFF475569).copy(alpha = 0.20f)
)

private val CLOUD_PALETTE_NIGHT = Triple(
    Brush.verticalGradient(
        listOf(
            Color(0xFF090D16).copy(alpha = 0.75f),
            Color(0xFF131D31).copy(alpha = 0.50f),
            Color(0xFF1E293B).copy(alpha = 0.0f)
        )
    ),
    Brush.verticalGradient(
        listOf(
            Color(0xFF050811).copy(alpha = 0.85f),
            Color(0xFF0F172A).copy(alpha = 0.55f),
            Color(0xFF1E293B).copy(alpha = 0.0f)
        )
    ),
    Color(0xFF94A3B8).copy(alpha = 0.15f)
)

private val CLOUD_PALETTE_DARK_DAY_OVERCAST = Triple(
    Brush.verticalGradient(
        listOf(
            Color(0xFF0E1726).copy(alpha = 0.76f),
            Color(0xFF1A293D).copy(alpha = 0.52f),
            Color(0xFF24344A).copy(alpha = 0.0f)
        )
    ),
    Brush.verticalGradient(
        listOf(
            Color(0xFF132033).copy(alpha = 0.80f),
            Color(0xFF1F3147).copy(alpha = 0.56f),
            Color(0xFF2D4159).copy(alpha = 0.0f)
        )
    ),
    Color(0xFF64748B).copy(alpha = 0.18f)
)

private val CLOUD_PALETTE_DARK_DAY_LIGHT = Triple(
    Brush.verticalGradient(
        listOf(
            Color(0xFF12233C).copy(alpha = 0.58f),
            Color(0xFF1D3554).copy(alpha = 0.36f),
            Color(0xFF28466B).copy(alpha = 0.0f)
        )
    ),
    Brush.verticalGradient(
        listOf(
            Color(0xFF172C49).copy(alpha = 0.62f),
            Color(0xFF244063).copy(alpha = 0.40f),
            Color(0xFF33557D).copy(alpha = 0.0f)
        )
    ),
    Color(0xFF94A3B8).copy(alpha = 0.16f)
)

private val CLOUD_PALETTE_DAY_OVERCAST = Triple(
    Brush.verticalGradient(
        listOf(
            Color(0xFFFFFFFF).copy(alpha = 0.65f * 0.9f),
            Color(0xFFE2E8F0).copy(alpha = 0.65f * 0.6f),
            Color(0xFFCBD5E1).copy(alpha = 0.0f)
        )
    ),
    Brush.verticalGradient(
        listOf(
            Color(0xFFFFFFFF).copy(alpha = 0.65f),
            Color(0xFFF1F5F9).copy(alpha = 0.65f * 0.75f),
            Color(0xFF94A3B8).copy(alpha = 0.0f)
        )
    ),
    Color(0xFFFFFFFF).copy(alpha = 0.55f)
)

private val CLOUD_PALETTE_DAY_LIGHT = Triple(
    Brush.verticalGradient(
        listOf(
            Color(0xFFFFFFFF).copy(alpha = 0.42f * 0.9f),
            Color(0xFFE2E8F0).copy(alpha = 0.42f * 0.6f),
            Color(0xFFCBD5E1).copy(alpha = 0.0f)
        )
    ),
    Brush.verticalGradient(
        listOf(
            Color(0xFFFFFFFF).copy(alpha = 0.42f),
            Color(0xFFF1F5F9).copy(alpha = 0.42f * 0.75f),
            Color(0xFF94A3B8).copy(alpha = 0.0f)
        )
    ),
    Color(0xFFFFFFFF).copy(alpha = 0.55f)
)

/**
 * Pre-allocated particle pool for realistic 3D depth rendering (rain, hail, snow).
 * 100% flat primitive FloatArrays to guarantee zero runtime GC allocations during draw passes.
 */
private class AtmosphereParticles(val capacity: Int, seed: Long = 42L) {
    val x = FloatArray(capacity)
    val y = FloatArray(capacity)
    val z = FloatArray(capacity) // 0.18f (deep background) to 1.0f (foreground)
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
            val len = 18f + rand.nextFloat() * 38f
            length[i] = len
            val al = 0.38f + rand.nextFloat() * 0.55f
            alpha[i] = al
            phase[i] = rand.nextFloat() * 6.283f

            rainFallSpeed[i] = sp * (0.95f + zi * 1.25f)
            rainStreakLen[i] = len * (0.92f + zi * 1.18f)
            rainStrokeWidth[i] = 1.0f + zi * 1.75f
            rainStreakAlpha[i] = (al * zi * 0.72f).coerceIn(0.10f, 0.76f)
        }
    }
}

/**
 * Pre-allocated realistic water droplets simulating condensation & sliding trickles on glass.
 */
private class GlassRaindrops(val count: Int = 16, seed: Long = 137L) {
    val x = FloatArray(count)
    val y = FloatArray(count)
    val radius = FloatArray(count)
    val trickleSpeed = FloatArray(count)
    val alpha = FloatArray(count)
    val trailLength = FloatArray(count)

    init {
        val rand = Random(seed)
        for (i in 0 until count) {
            x[i] = rand.nextFloat()
            y[i] = rand.nextFloat()
            radius[i] = 2.3f + rand.nextFloat() * 3.5f
            val isTrickling = rand.nextFloat() > 0.52f
            trickleSpeed[i] = if (isTrickling) 0.05f + rand.nextFloat() * 0.11f else 0.0f
            trailLength[i] = if (isTrickling) 22f + rand.nextFloat() * 44f else 0f
            alpha[i] = 0.42f + rand.nextFloat() * 0.44f
        }
    }
}

/**
 * Pre-allocated subtle raindrop splash ripples along the lower screen mist plane.
 */
private class SplashRipples(val count: Int = 14, seed: Long = 509L) {
    val x = FloatArray(count)
    val yBand = FloatArray(count)
    val rate = FloatArray(count)
    val phase = FloatArray(count)
    val maxRadius = FloatArray(count)

    init {
        val rand = Random(seed)
        for (i in 0 until count) {
            x[i] = 0.04f + rand.nextFloat() * 0.92f
            yBand[i] = 0.88f + rand.nextFloat() * 0.10f
            rate[i] = 1.1f + rand.nextFloat() * 1.2f
            phase[i] = rand.nextFloat()
            maxRadius[i] = 8f + rand.nextFloat() * 14f
        }
    }
}

/**
 * Pre-allocated pinpoint stars for photorealistic night cosmos.
 */
private class Starfield(val count: Int = 55, seed: Long = 2024L) {
    val x = FloatArray(count)
    val y = FloatArray(count)
    val size = FloatArray(count)
    val baseAlpha = FloatArray(count)
    val twinkleFreq = FloatArray(count)
    val phase = FloatArray(count)

    init {
        val rand = Random(seed)
        for (i in 0 until count) {
            x[i] = rand.nextFloat()
            y[i] = rand.nextFloat() * 0.80f
            size[i] = 0.65f + rand.nextFloat() * 1.10f
            baseAlpha[i] = 0.30f + rand.nextFloat() * 0.65f
            twinkleFreq[i] = 1.8f + rand.nextFloat() * 4.5f
            phase[i] = rand.nextFloat() * 6.283f
        }
    }
}

/**
 * Full-screen realistic weather atmosphere engine.
 * Renders atmospheric sky lighting, volumetric cloud canopies, crepuscular sunbeams,
 * dynamic multi-intensity rain curtains, hail/sleet pellets, forked lightning, snow, and starry skies.
 */
@Composable
fun FullScreenWeatherAtmosphereView(
    weatherCode: Int,
    isDay: Boolean,
    windSpeedKmh: Double,
    windDirectionDegrees: Int,
    precipitationMm: Double = 0.0,
    sunrise: String? = null,
    sunset: String? = null,
    effects3DEnabled: Boolean = true,
    isPaused: Boolean = false,
    modifier: Modifier = Modifier
) {
    val isDarkTheme = fr.meteomeru.app.ui.theme.LocalExtendedColors.current.isDark
    val hasRainFall = isWmoRainCode(weatherCode) ||
        (precipitationMm >= 0.1 && !isWmoSnowCode(weatherCode) && !isWmoStormCode(weatherCode))

    val targetGradientColors = remember(weatherCode, isDay, hasRainFall, isDarkTheme) {
        if (!isDarkTheme) {
            if (!isDay) {
                when {
                    isWmoStormCode(weatherCode) -> listOf(Color(0xFFCBD5E1), Color(0xFFE2E8F0))
                    hasRainFall -> listOf(Color(0xFFD6E2F0), Color(0xFFEDF2F7))
                    isWmoSnowCode(weatherCode) -> listOf(Color(0xFFDCE7F3), Color(0xFFF1F5F9))
                    else -> listOf(Color(0xFFD8E4F4), Color(0xFFEEF4FB))
                }
            } else {
                when {
                    isWmoStormCode(weatherCode) -> listOf(Color(0xFFCBD5E1), Color(0xFFE2E8F0))
                    hasRainFall -> listOf(Color(0xFFD3E2F2), Color(0xFFEDF4FA))
                    isWmoSnowCode(weatherCode) -> listOf(Color(0xFFDFECF8), Color(0xFFF4F8FC))
                    isWmoFogCode(weatherCode) -> listOf(Color(0xFFDCE4EC), Color(0xFFF1F5F9))
                    weatherCode == 3 -> listOf(Color(0xFFD8E4F0), Color(0xFFF0F4F8))
                    weatherCode == 2 -> listOf(Color(0xFFC7E2FA), Color(0xFFEFF6FF))
                    else -> listOf(Color(0xFFBAE0FC), Color(0xFFEBF5FF))
                }
            }
        } else if (!isDay) {
            when {
                isWmoStormCode(weatherCode) -> listOf(Color(0xFF020617), Color(0xFF0B1120))
                hasRainFall -> listOf(Color(0xFF030712), Color(0xFF0F172A))
                isWmoSnowCode(weatherCode) -> listOf(Color(0xFF060D1A), Color(0xFF1E293B))
                weatherCode == 3 -> listOf(Color(0xFF090D16), Color(0xFF1E293B))
                else -> listOf(Color(0xFF020617), Color(0xFF0F172A))
            }
        } else {
            // Mode Sombre de jour : teintes bleu-ardoise / gris nuit atmosphériques,
            // sans aucune bande gris-blanc trop claire en haut de l'écran.
            when {
                isWmoStormCode(weatherCode) -> listOf(Color(0xFF090F1D), Color(0xFF111C2E), Color(0xFF1D2B40))
                hasRainFall -> listOf(Color(0xFF0B1424), Color(0xFF142237), Color(0xFF21354D))
                isWmoSnowCode(weatherCode) -> listOf(Color(0xFF0D1727), Color(0xFF18283D), Color(0xFF283D56))
                isWmoFogCode(weatherCode) -> listOf(Color(0xFF0D1521), Color(0xFF182433), Color(0xFF263547))
                weatherCode == 3 -> listOf(Color(0xFF0C1524), Color(0xFF162438), Color(0xFF23344A))
                weatherCode == 2 -> listOf(Color(0xFF0C2042), Color(0xFF153666), Color(0xFF24528A))
                weatherCode == 0 || weatherCode == 1 -> listOf(Color(0xFF0A274A), Color(0xFF104378), Color(0xFF1D649E))
                else -> listOf(Color(0xFF0A274A), Color(0xFF104378), Color(0xFF1D649E))
            }
        }
    }

    val targetBrush = remember(targetGradientColors) {
        Brush.verticalGradient(targetGradientColors)
    }
    val previousBrushState = remember { mutableStateOf(targetBrush) }
    val activeBrushState = remember { mutableStateOf(targetBrush) }
    val skyCrossfade = remember { Animatable(1f) }

    LaunchedEffect(targetBrush) {
        if (activeBrushState.value !== targetBrush) {
            previousBrushState.value = activeBrushState.value
            activeBrushState.value = targetBrush
            if (isPaused) {
                skyCrossfade.snapTo(1f)
            } else {
                skyCrossfade.snapTo(0f)
                skyCrossfade.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing)
                )
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                onDrawBehind {
                    val alpha = skyCrossfade.value
                    if (alpha < 0.999f) {
                        drawRect(brush = previousBrushState.value)
                        drawRect(brush = activeBrushState.value, alpha = alpha)
                    } else {
                        drawRect(brush = activeBrushState.value)
                    }
                }
            }
    ) {
        if (effects3DEnabled) {
            WeatherAtmosphere3DView(
                weatherCode = weatherCode,
                isDay = isDay,
                windSpeedKmh = windSpeedKmh,
                windDirectionDegrees = windDirectionDegrees,
                precipitationMm = precipitationMm,
                sunrise = sunrise,
                sunset = sunset,
                isPaused = isPaused,
                isLightTheme = !isDarkTheme,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

/**
 * Zero-allocation 60/120 FPS Canvas weather particle & atmosphere engine:
 * - Pre-builds static volumetric cloud Paths in `drawWithCache` (zero per-frame Path geometry work).
 * - Runs continuous frame-synchronized `withFrameNanos` strictly when active precipitation/storm/snow
 *   is present, reading `elapsedSeconds.floatValue` ONLY inside `onDrawBehind` (0 recompositions, 0 layouts).
 */
@Composable
fun WeatherAtmosphere3DView(
    weatherCode: Int,
    isDay: Boolean,
    windSpeedKmh: Double,
    windDirectionDegrees: Int,
    precipitationMm: Double = 0.0,
    sunrise: String? = null,
    sunset: String? = null,
    isPaused: Boolean = false,
    isLightTheme: Boolean = false,
    modifier: Modifier = Modifier
) {
    val isThunderstorm = isWmoStormCode(weatherCode)
    val isHailOrFreezing = isWmoHailOrFreezingCode(weatherCode)
    val isSnow = isWmoPureSnowCode(weatherCode)
    val isRain = !isThunderstorm && !isSnow && (isWmoRainCode(weatherCode) || precipitationMm >= 0.1)
    val isOvercast = isWmoOvercastCode(weatherCode)

    val isNightTime = !isDay
    val isClearOrSunny = (weatherCode == 0 || weatherCode == 1) && !isNightTime && !isRain
    val isStarryNight = isNightTime && !isRain && !isThunderstorm && !isSnow && !isHailOrFreezing

    // Dynamic rain intensity tier: 0 = drizzle/light, 1 = moderate rain, 2 = heavy rain/downpour
    val rainIntensityTier = when {
        isThunderstorm || isWmoHeavyRainCode(weatherCode) || precipitationMm >= 2.5 -> 2
        isWmoModerateRainCode(weatherCode) || precipitationMm >= 0.6 -> 1
        else -> 0
    }

    // Pre-allocated flat primitive FloatArray pools (0 GC heap allocations per frame)
    val particlePool = remember { AtmosphereParticles(capacity = 76) }
    val glassDroplets = remember { GlassRaindrops(count = 16) }
    val splashRipples = remember { SplashRipples(count = 14) }
    val starfield = remember { Starfield(count = 55) }

    // Pre-allocated reusable paths
    val cloudPathFar = remember { Path() }
    val cloudPathMid = remember { Path() }
    val lightningPath = remember { Path() }
    val godRayPath = remember { Path() }

    // Continuous 60/120 Hz animation runs for falling precipitation/storm;
    // Ultra-lightweight LTPO-throttled (~20 fps) ambient breathing runs for sunny god-rays & starry night skies
    // STRICTLY when the Hero Card is visible, unpaused, and battery/accessibility policy allows motion.
    // Reading `clockSecondsState.floatValue` strictly inside `onDrawBehind` guarantees 0 recompositions & 0 layouts.
    val isMotionAllowed = fr.meteomeru.app.ui.util.rememberAreAnimationsAllowed()
    val needsContinuousParticles = isRain || isThunderstorm || isSnow || isHailOrFreezing
    val needsAmbientAtmosphere = !needsContinuousParticles && (isClearOrSunny || isStarryNight)
    val clockSecondsState = remember { mutableFloatStateOf(12.4f) }

    LaunchedEffect(needsContinuousParticles, needsAmbientAtmosphere, isPaused, isMotionAllowed) {
        if ((!needsContinuousParticles && !needsAmbientAtmosphere) || isPaused || !isMotionAllowed) return@LaunchedEffect
        val minStepNanos = if (needsContinuousParticles) 0L else 48_000_000L // ~20 fps ultra-low-power cap for sun/stars
        var lastFrameNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                if (lastFrameNanos == 0L) {
                    lastFrameNanos = frameNanos
                } else {
                    val deltaNanos = frameNanos - lastFrameNanos
                    if (deltaNanos >= minStepNanos) {
                        val dtSec = (deltaNanos / 1_000_000_000f).coerceIn(0f, 0.064f)
                        clockSecondsState.floatValue = (clockSecondsState.floatValue + dtSec) % 3600f
                        lastFrameNanos = frameNanos
                    }
                }
            }
        }
    }

    val lastAtmosphereKey = remember {
        mutableIntStateOf((weatherCode shl 1) or (if (isDay) 1 else 0))
    }
    val currentAtmosphereKey = (weatherCode shl 1) or (if (isDay) 1 else 0)

    LaunchedEffect(needsContinuousParticles, needsAmbientAtmosphere, isPaused, isMotionAllowed, currentAtmosphereKey) {
        if (!needsContinuousParticles && !needsAmbientAtmosphere && !isPaused && isMotionAllowed && lastAtmosphereKey.intValue != currentAtmosphereKey) {
            lastAtmosphereKey.intValue = currentAtmosphereKey
            val anim = Animatable(clockSecondsState.floatValue)
            anim.animateTo(
                targetValue = clockSecondsState.floatValue + 1.4f,
                animationSpec = tween(durationMillis = 850, easing = FastOutSlowInEasing)
            ) {
                clockSecondsState.floatValue = value % 3600f
            }
        }
    }

    Spacer(
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                val width = size.width
                val height = size.height
                val showCloudDeck = isOvercast || isRain || isThunderstorm || isHailOrFreezing || weatherCode == 2
                val isRainOrStorm = isRain || isThunderstorm || isHailOrFreezing

                // Pre-compute volumetric cloud geometry ONCE per layout size / weather state (0 per-frame trig/Path rebuild!)
                if (showCloudDeck && width > 0f && height > 0f) {
                    buildVolumetricCloudPaths(
                        width = width,
                        height = height,
                        cloudPathFar = cloudPathFar,
                        cloudPathMid = cloudPathMid,
                        isHeavyCanopy = isOvercast || isRainOrStorm
                    )
                }

                onDrawBehind {
                    if (width <= 0f || height <= 0f) return@onDrawBehind

                    val elapsed = clockSecondsState.floatValue

                    // Layer 1: Pre-cached Volumetric Cloud Canopy
                    if (showCloudDeck) {
                        drawCachedVolumetricCloudDeck(
                            width = width,
                            height = height,
                            cloudPathFar = cloudPathFar,
                            cloudPathMid = cloudPathMid,
                            isRainOrStorm = isRainOrStorm,
                            isDay = isDay,
                            isOvercast = isOvercast,
                            isLightTheme = isLightTheme
                        )
                    }

                    // Layer 2: Active Weather Phenomena
                    when {
                        isThunderstorm -> {
                            drawUltraRealisticThunderstorm(
                                width = width,
                                height = height,
                                elapsed = elapsed,
                                particles = particlePool,
                                glassDrops = glassDroplets,
                                splashes = splashRipples,
                                lightningPath = lightningPath,
                                windSpeed = windSpeedKmh,
                                windDirectionDegrees = windDirectionDegrees,
                                includeHail = weatherCode == 96 || weatherCode == 99
                            )
                        }
                        isRain || isHailOrFreezing -> {
                            drawUltraRealisticRain(
                                width = width,
                                height = height,
                                elapsed = elapsed,
                                particles = particlePool,
                                glassDrops = glassDroplets,
                                splashes = splashRipples,
                                windSpeed = windSpeedKmh,
                                windDirectionDegrees = windDirectionDegrees,
                                intensityTier = rainIntensityTier,
                                includeHailPellets = isHailOrFreezing,
                                isLightTheme = isLightTheme
                            )
                        }
                        isSnow -> {
                            drawUltraRealisticSnow(
                                width = width,
                                height = height,
                                elapsed = elapsed,
                                particles = particlePool,
                                windSpeed = windSpeedKmh,
                                windDirectionDegrees = windDirectionDegrees,
                                heavySnow = weatherCode == 73 || weatherCode == 75 || weatherCode == 86
                            )
                        }
                        isClearOrSunny -> {
                            drawUltraRealisticSun(
                                width = width,
                                height = height,
                                elapsed = elapsed,
                                godRayPath = godRayPath,
                                isLightTheme = isLightTheme
                            )
                        }
                        isStarryNight -> {
                            drawUltraRealisticNightCosmos(
                                width = width,
                                height = height,
                                elapsed = elapsed,
                                stars = starfield
                            )
                        }
                        else -> {
                            drawAtmosphericHorizonHaze(
                                width = width,
                                height = height,
                                elapsed = elapsed,
                                isDay = isDay,
                                isDenseFog = isWmoFogCode(weatherCode),
                                isLightTheme = isLightTheme
                            )
                        }
                    }
                }
            }
    )
}

private fun buildVolumetricCloudPaths(
    width: Float,
    height: Float,
    cloudPathFar: Path,
    cloudPathMid: Path,
    isHeavyCanopy: Boolean
) {
    val baseYFar = height * (if (isHeavyCanopy) 0.28f else 0.18f)
    cloudPathFar.reset()
    cloudPathFar.moveTo(-50f, -50f)
    cloudPathFar.lineTo(width + 50f, -50f)

    val steps = 10
    for (i in steps downTo 0) {
        val px = (i.toFloat() / steps) * (width + 100f) - 50f
        val nx = px / width
        val wave = sin(nx * 4.2f + 0.50f) * (height * 0.045f) +
            cos(nx * 7.5f - 0.31f) * (height * 0.022f)
        cloudPathFar.lineTo(px, baseYFar + wave)
    }
    cloudPathFar.close()

    val baseYMid = height * (if (isHeavyCanopy) 0.38f else 0.25f)
    cloudPathMid.reset()
    cloudPathMid.moveTo(-50f, -50f)
    cloudPathMid.lineTo(width + 50f, -50f)

    var prevX = width + 50f
    var prevY = baseYMid
    for (i in steps downTo 0) {
        val px = (i.toFloat() / steps) * (width + 100f) - 50f
        val nx = px / width
        val billow = sin(nx * 5.1f - 0.74f) * (height * 0.065f) +
            sin(nx * 11.2f + 0.43f) * (height * 0.028f) +
            cos(nx * 2.8f + 0.25f) * (height * 0.035f)
        val py = baseYMid + billow

        if (i == steps) {
            cloudPathMid.lineTo(px, py)
        } else {
            val midX = (prevX + px) * 0.5f
            val midY = (prevY + py) * 0.5f
            cloudPathMid.quadraticTo(prevX, prevY, midX, midY)
        }
        prevX = px
        prevY = py
    }
    cloudPathMid.lineTo(-50f, prevY)
    cloudPathMid.close()
}

private fun DrawScope.drawCachedVolumetricCloudDeck(
    width: Float,
    height: Float,
    cloudPathFar: Path,
    cloudPathMid: Path,
    isRainOrStorm: Boolean,
    isDay: Boolean,
    isOvercast: Boolean,
    isLightTheme: Boolean
) {
    val (brushFar, brushMid, rimHighlightColor) = when {
        isRainOrStorm -> CLOUD_PALETTE_RAIN
        !isDay -> CLOUD_PALETTE_NIGHT
        !isLightTheme && isOvercast -> CLOUD_PALETTE_DARK_DAY_OVERCAST
        !isLightTheme -> CLOUD_PALETTE_DARK_DAY_LIGHT
        isOvercast -> CLOUD_PALETTE_DAY_OVERCAST
        else -> CLOUD_PALETTE_DAY_LIGHT
    }

    drawPath(path = cloudPathFar, brush = brushFar)
    drawPath(path = cloudPathMid, brush = brushMid)
    drawPath(
        path = cloudPathMid,
        color = rimHighlightColor,
        style = CLOUD_RIM_STROKE
    )

    if (isRainOrStorm) {
        val virgaY = height * 0.42f
        drawRect(
            color = Color(0xFF1E293B).copy(alpha = 0.25f),
            topLeft = Offset(0f, virgaY),
            size = Size(width, height * 0.22f)
        )
    }
}

private fun DrawScope.drawUltraRealisticSun(
    width: Float,
    height: Float,
    elapsed: Float,
    godRayPath: Path,
    isLightTheme: Boolean
) {
    val sunCenter = Offset(width * 0.84f, height * 0.13f)
    val atmosphereRadius = width * 0.78f
    val haloScale = if (isLightTheme) 1.0f else 0.72f

    drawCircle(
        color = Color(0xFFBAE6FD).copy(alpha = 0.06f * haloScale),
        radius = atmosphereRadius,
        center = sunCenter
    )
    drawCircle(
        color = Color(0xFFFEF08A).copy(alpha = 0.12f * haloScale),
        radius = atmosphereRadius * 0.45f,
        center = sunCenter
    )
    drawCircle(
        color = Color(0xFFFFFBEB).copy(alpha = 0.30f * haloScale),
        radius = atmosphereRadius * 0.16f,
        center = sunCenter
    )
    drawCircle(
        color = Color(0xFFFFFFFF).copy(alpha = if (isLightTheme) 0.98f else 0.90f),
        radius = 22f,
        center = sunCenter
    )

    val rayCount = 6
    for (i in 0 until rayCount) {
        val baseAngle = (115f + i * 16.5f) * (PI_F / 180f)
        val sway = sin(elapsed * 0.45f + i.toFloat() * 1.1f) * 0.035f
        val angle = baseAngle + sway
        val rayLength = width * 1.6f
        val spread = 0.09f + sin(elapsed * 0.3f + i.toFloat()) * 0.02f

        val x1 = sunCenter.x + cos(angle - spread) * rayLength
        val y1 = sunCenter.y + sin(angle - spread) * rayLength
        val x2 = sunCenter.x + cos(angle + spread) * rayLength
        val y2 = sunCenter.y + sin(angle + spread) * rayLength

        godRayPath.reset()
        godRayPath.moveTo(sunCenter.x, sunCenter.y)
        godRayPath.lineTo(x1, y1)
        godRayPath.lineTo(x2, y2)
        godRayPath.close()

        val pulseAlpha = (0.045f + sin(elapsed * 0.8f + i.toFloat() * 1.4f) * 0.020f).coerceIn(0.015f, 0.075f)
        drawPath(path = godRayPath, color = Color(0xFFFEF08A).copy(alpha = pulseAlpha))
    }

    val flareWidth = width * 0.85f
    drawLine(
        color = Color(0xFFFEF08A).copy(alpha = 0.38f),
        start = Offset(sunCenter.x - flareWidth * 0.6f, sunCenter.y),
        end = Offset(sunCenter.x + flareWidth * 0.4f, sunCenter.y),
        strokeWidth = 2.4f,
        cap = StrokeCap.Round
    )
    drawCircle(
        color = Color(0xFFFEF08A).copy(alpha = 0.05f),
        radius = width * 0.36f,
        center = sunCenter,
        style = SUN_RING_STROKE
    )
}

/**
 * Multi-tier Ultra-Smooth Rain & Hail Simulation:
 * - Scales drop count, velocity, streak length, glass condensation, and bottom splash ripples by intensity.
 * - Zero object allocations per frame.
 */
private fun DrawScope.drawUltraRealisticRain(
    width: Float,
    height: Float,
    elapsed: Float,
    particles: AtmosphereParticles,
    glassDrops: GlassRaindrops,
    splashes: SplashRipples,
    windSpeed: Double,
    windDirectionDegrees: Int = 225,
    intensityTier: Int,
    includeHailPellets: Boolean = false,
    isLightTheme: Boolean = false
) {
    val activeStreaks = when (intensityTier) {
        2 -> particles.capacity         // 76 streaks (pluie battante / orage)
        1 -> 56                         // 56 streaks (pluie modérée)
        else -> 38                      // 38 streaks (bruine / pluie fine)
    }.coerceAtMost(particles.capacity)

    val speedScale = when (intensityTier) {
        2 -> 1.42f
        1 -> 1.12f
        else -> 0.86f
    }
    val lenScale = when (intensityTier) {
        2 -> 1.24f
        1 -> 1.0f
        else -> 0.78f
    }

    // Meteorological wind direction is where wind blows FROM (270° West -> pushes rain right / +X)
    val eastWestPush = -sin(windDirectionDegrees * (PI_F / 180f))
    val directionSign = if (abs(eastWestPush) < 0.22f) 0.45f else eastWestPush
    val slantFactor = ((windSpeed / 28.0).toFloat().coerceIn(0f, 1.6f)) * 0.38f * directionSign
    val slantPixels = slantFactor * height * 0.34f
    val slantRatio = slantPixels / height
    val elapsedHeight = elapsed * height * speedScale
    val baseRainColor = if (isLightTheme) Color(0xFF2563EB) else Color(0xFFD6EAFF)
    val hailColor = if (isLightTheme) Color(0xFF475569) else Color(0xFFF1F5F9)

    // 1. Multi-Depth Falling Rain Streaks (+ Ice Pellets when freezing/hail)
    for (i in 0 until activeStreaks) {
        val fallSpeed = particles.rainFallSpeed[i]
        val streakLen = particles.rainStreakLen[i] * lenScale

        val totalSpan = height + streakLen * 2f
        val currentDist = ((particles.y[i] * totalSpan + elapsedHeight * fallSpeed) % totalSpan)
        val py = currentDist - streakLen

        val normalizedY = ((py + streakLen) / totalSpan).coerceIn(0f, 1f)
        val px = ((particles.x[i] * width + normalizedY * slantPixels) % width + width) % width

        val endX = px + streakLen * slantRatio
        val endY = py + streakLen

        if (includeHailPellets && (i % 4 == 0)) {
            val pelletRadius = 1.6f + particles.z[i] * 2.1f
            drawCircle(
                color = hailColor.copy(alpha = (particles.rainStreakAlpha[i] * 1.25f).coerceAtMost(0.92f)),
                radius = pelletRadius,
                center = Offset(endX, endY)
            )
            drawLine(
                color = Color.White.copy(alpha = particles.rainStreakAlpha[i] * 0.55f),
                start = Offset(px + (endX - px) * 0.45f, py + streakLen * 0.45f),
                end = Offset(endX, endY),
                strokeWidth = pelletRadius * 0.85f,
                cap = StrokeCap.Round
            )
        } else {
            drawLine(
                color = baseRainColor.copy(alpha = particles.rainStreakAlpha[i]),
                start = Offset(px, py),
                end = Offset(endX, endY),
                strokeWidth = particles.rainStrokeWidth[i],
                cap = StrokeCap.Round
            )
        }
    }

    // 2. Subtle Expanding Raindrop Splash Ripples near Horizon / Lower Screen
    val activeSplashes = when (intensityTier) {
        2 -> splashes.count
        1 -> 9
        else -> 5
    }.coerceAtMost(splashes.count)

    for (i in 0 until activeSplashes) {
        val p = (elapsed * splashes.rate[i] + splashes.phase[i]) % 1.0f
        val rx = splashes.maxRadius[i] * p
        val ry = rx * 0.34f
        val splashAlpha = (1f - p) * (if (intensityTier == 2) 0.34f else 0.22f)
        if (splashAlpha > 0.02f) {
            val cx = splashes.x[i] * width
            val cy = splashes.yBand[i] * height
            drawOval(
                color = baseRainColor.copy(alpha = splashAlpha),
                topLeft = Offset(cx - rx, cy - ry),
                size = Size(rx * 2f, ry * 2f),
                style = SPLASH_STROKE
            )
        }
    }

    // 3. Realistic Water Droplets & Sliding Trickles on Glass (Wet Lens Effect)
    val activeGlassDrops = when (intensityTier) {
        2 -> glassDrops.count
        1 -> 12
        else -> 8
    }.coerceAtMost(glassDrops.count)

    for (i in 0 until activeGlassDrops) {
        val isTrickle = glassDrops.trickleSpeed[i] > 0f
        val r = glassDrops.radius[i]
        val baseAlpha = glassDrops.alpha[i]
        val gx = glassDrops.x[i] * width

        val gy: Float
        val currentAlpha: Float
        if (isTrickle) {
            val totalSpan = height + 60f
            val dist = ((glassDrops.y[i] * totalSpan + elapsed * glassDrops.trickleSpeed[i] * 36f * speedScale) % totalSpan)
            val dropY = dist - 30f
            val edgeFade = when {
                dropY < 25f -> (dropY / 25f).coerceIn(0f, 1f)
                dropY > height - 35f -> ((height - dropY) / 35f).coerceIn(0f, 1f)
                else -> 1f
            }
            gy = dropY
            currentAlpha = baseAlpha * edgeFade
        } else {
            gy = glassDrops.y[i] * height
            currentAlpha = baseAlpha
        }

        if (currentAlpha <= 0.01f || gy < -20f || gy > height + 20f) continue

        if (isTrickle && glassDrops.trailLength[i] > 0f) {
            val tLen = glassDrops.trailLength[i]
            drawLine(
                color = Color(0xFFBAE6FD).copy(alpha = currentAlpha * 0.22f),
                start = Offset(gx, (gy - tLen).coerceAtLeast(0f)),
                end = Offset(gx, gy),
                strokeWidth = r * 0.70f,
                cap = StrokeCap.Round
            )
        }

        drawCircle(
            color = Color(0xFF030712).copy(alpha = currentAlpha * 0.30f),
            radius = r + 1.1f,
            center = Offset(gx + 0.6f, gy + 1.0f)
        )
        drawCircle(
            color = Color(0xFFBAE6FD).copy(alpha = currentAlpha * 0.34f),
            radius = r,
            center = Offset(gx, gy)
        )
        drawCircle(
            color = Color.White.copy(alpha = currentAlpha * 0.88f),
            radius = (r * 0.32f).coerceAtLeast(0.9f),
            center = Offset(gx - r * 0.32f, gy - r * 0.32f)
        )
    }

    // 4. Subtle Ground Impact Splash Mist
    val mistHeight = height * 0.11f
    drawRect(
        color = Color(0xFF94A3B8).copy(alpha = if (intensityTier == 2) 0.10f else 0.06f),
        topLeft = Offset(0f, height - mistHeight),
        size = Size(width, mistHeight)
    )
}

/**
 * Ultra-Realistic Thunderstorm Simulation:
 * - Dense wind-whipped downpour
 * - Intra-cloud sheet lightning illuminating the storm canopy
 * - Branched jagged electric lightning bolt discharge
 */
private fun DrawScope.drawUltraRealisticThunderstorm(
    width: Float,
    height: Float,
    elapsed: Float,
    particles: AtmosphereParticles,
    glassDrops: GlassRaindrops,
    splashes: SplashRipples,
    lightningPath: Path,
    windSpeed: Double,
    windDirectionDegrees: Int = 225,
    includeHail: Boolean
) {
    drawUltraRealisticRain(
        width = width,
        height = height,
        elapsed = elapsed,
        particles = particles,
        glassDrops = glassDrops,
        splashes = splashes,
        windSpeed = (windSpeed * 1.45).coerceAtLeast(26.0),
        windDirectionDegrees = windDirectionDegrees,
        intensityTier = 2,
        includeHailPellets = includeHail
    )

    val cycleDuration = 6.8f
    val cycle = elapsed % cycleDuration
    val isPrimaryFlash = cycle in 1.10f..1.46f
    val isRumbleFlash = cycle in 1.64f..1.94f

    val flashIntensity = when {
        isPrimaryFlash -> {
            val p = (cycle - 1.10f) / 0.36f
            (1f - abs(p - 0.5f) * 2f).coerceIn(0f, 1f) * 0.52f
        }
        isRumbleFlash -> {
            val p = (cycle - 1.64f) / 0.30f
            (1f - abs(p - 0.5f) * 2f).coerceIn(0f, 1f) * 0.26f
        }
        else -> 0f
    }

    if (flashIntensity > 0f) {
        drawRect(
            color = Color(0xFFE0E7FF).copy(alpha = flashIntensity),
            size = Size(width, height)
        )

        if (isPrimaryFlash) {
            val strikeIdx = ((elapsed / cycleDuration).toInt()) % 3
            val startX = when (strikeIdx) {
                0 -> width * 0.62f
                1 -> width * 0.34f
                else -> width * 0.76f
            }
            val startY = height * 0.05f

            lightningPath.reset()
            lightningPath.moveTo(startX, startY)
            lightningPath.lineTo(startX - 20f, startY + height * 0.09f)
            lightningPath.lineTo(startX + 16f, startY + height * 0.18f)
            lightningPath.lineTo(startX - 14f, startY + height * 0.28f)
            lightningPath.lineTo(startX + 24f, startY + height * 0.39f)
            lightningPath.lineTo(startX - 10f, startY + height * 0.50f)
            lightningPath.lineTo(startX + 15f, startY + height * 0.62f)

            drawPath(
                path = lightningPath,
                color = Color(0xFFC7D2FE).copy(alpha = (flashIntensity * 1.8f).coerceAtMost(0.95f)),
                style = LIGHTNING_OUTER_STROKE
            )
            drawPath(
                path = lightningPath,
                color = Color.White.copy(alpha = (flashIntensity * 2.2f).coerceAtMost(1.0f)),
                style = LIGHTNING_INNER_STROKE
            )
            drawLine(
                color = Color.White.copy(alpha = (flashIntensity * 1.6f).coerceAtMost(0.9f)),
                start = Offset(startX + 16f, startY + height * 0.18f),
                end = Offset(startX + 52f, startY + height * 0.30f),
                strokeWidth = 1.6f,
                cap = StrokeCap.Round
            )
            drawLine(
                color = Color(0xFFC7D2FE).copy(alpha = (flashIntensity * 1.4f).coerceAtMost(0.85f)),
                start = Offset(startX - 14f, startY + height * 0.28f),
                end = Offset(startX - 48f, startY + height * 0.38f),
                strokeWidth = 1.4f,
                cap = StrokeCap.Round
            )
        }
    }
}

private fun DrawScope.drawUltraRealisticNightCosmos(
    width: Float,
    height: Float,
    elapsed: Float,
    stars: Starfield
) {
    val moonCenter = Offset(width * 0.82f, height * 0.11f)

    drawCircle(
        color = Color(0xFF94A3B8).copy(alpha = 0.06f),
        radius = width * 0.34f,
        center = moonCenter
    )
    drawCircle(
        color = Color(0xFFE2E8F0).copy(alpha = 0.14f),
        radius = width * 0.14f,
        center = moonCenter
    )

    val moonRadius = 18f
    drawCircle(
        color = Color(0xFFF1F5F9).copy(alpha = 0.95f),
        radius = moonRadius,
        center = moonCenter
    )
    drawCircle(
        color = Color(0xFFCBD5E1).copy(alpha = 0.45f),
        radius = moonRadius * 0.45f,
        center = Offset(moonCenter.x - moonRadius * 0.2f, moonCenter.y - moonRadius * 0.15f)
    )
    drawCircle(
        color = Color(0xFF94A3B8).copy(alpha = 0.35f),
        radius = moonRadius * 0.32f,
        center = Offset(moonCenter.x + moonRadius * 0.25f, moonCenter.y + moonRadius * 0.2f)
    )

    for (i in 0 until stars.count) {
        val px = stars.x[i] * width
        val py = stars.y[i] * height
        val sz = stars.size[i]
        val twinkle = 0.40f + sin(elapsed * stars.twinkleFreq[i] + stars.phase[i]) * 0.42f
        val a = (stars.baseAlpha[i] * twinkle).coerceIn(0.08f, 1.0f)

        drawCircle(
            color = Color.White.copy(alpha = a),
            radius = sz,
            center = Offset(px, py)
        )
    }

    // Delicate periodic shooting star (zero allocations — pure modular math on elapsed clock)
    val meteorCycle = 8.5f
    val meteorPhase = elapsed % meteorCycle
    if (meteorPhase in 0.8f..1.55f) {
        val t = (meteorPhase - 0.8f) / 0.75f
        val meteorIdx = (elapsed / meteorCycle).toInt() % 3
        val startX = width * when (meteorIdx) {
            0 -> 0.16f
            1 -> 0.56f
            else -> 0.34f
        }
        val startY = height * when (meteorIdx) {
            0 -> 0.10f
            1 -> 0.07f
            else -> 0.15f
        }
        val travelX = width * 0.34f
        val travelY = height * 0.11f
        val headX = startX + travelX * t
        val headY = startY + travelY * t
        val tailFrac = (t - 0.24f).coerceAtLeast(0f)
        val tailX = startX + travelX * tailFrac
        val tailY = startY + travelY * tailFrac
        val envAlpha = (sin(t * PI_F)).coerceIn(0f, 1f) * 0.82f

        drawLine(
            color = Color(0xFFBAE6FD).copy(alpha = envAlpha * 0.45f),
            start = Offset(tailX, tailY),
            end = Offset(headX, headY),
            strokeWidth = 2.6f,
            cap = StrokeCap.Round
        )
        drawLine(
            color = Color.White.copy(alpha = envAlpha),
            start = Offset((tailX + headX) * 0.5f, (tailY + headY) * 0.5f),
            end = Offset(headX, headY),
            strokeWidth = 1.4f,
            cap = StrokeCap.Round
        )
        drawCircle(
            color = Color.White.copy(alpha = envAlpha),
            radius = 2.1f,
            center = Offset(headX, headY)
        )
    }
}

private fun DrawScope.drawUltraRealisticSnow(
    width: Float,
    height: Float,
    elapsed: Float,
    particles: AtmosphereParticles,
    windSpeed: Double = 10.0,
    windDirectionDegrees: Int = 225,
    heavySnow: Boolean
) {
    val count = if (heavySnow) 68 else 48
    val safeCount = count.coerceAtMost(particles.capacity)
    val eastWestPush = -sin(windDirectionDegrees * (PI_F / 180f))
    val windDriftRate = (windSpeed.toFloat().coerceIn(0f, 45f) * 0.65f) * eastWestPush
    for (i in 0 until safeCount) {
        val z = particles.z[i]
        val phase = particles.phase[i]

        val fallSpeed = particles.speed[i] * (0.07f + z * 0.11f) * height * (if (heavySnow) 1.25f else 1.0f)
        val totalSpan = height + 30f
        val currentDist = ((particles.y[i] * totalSpan + elapsed * fallSpeed) % totalSpan)
        val py = currentDist - 15f
        val sway = sin(elapsed * 1.4f + phase) * 22f * z + elapsed * windDriftRate * z
        val px = ((particles.x[i] * width + sway) % width + width) % width

        val r = 1.4f + z * 2.8f
        val a = (particles.alpha[i] * z * 0.82f).coerceIn(0.22f, 0.92f)

        drawCircle(
            color = Color.White.copy(alpha = a),
            radius = r,
            center = Offset(px, py)
        )
    }
}

private fun DrawScope.drawAtmosphericHorizonHaze(
    width: Float,
    height: Float,
    elapsed: Float,
    isDay: Boolean,
    isDenseFog: Boolean = false,
    isLightTheme: Boolean = false
) {
    val hazeHeight = height * (if (isDenseFog) 0.42f else 0.28f)
    val hazeY = height * (if (isDenseFog) 0.48f else 0.62f) + sin(elapsed * 0.25f) * 8f

    drawRect(
        color = when {
            !isLightTheme && isDenseFog && isDay -> Color(0xFF334155).copy(alpha = 0.22f)
            !isLightTheme && isDenseFog -> Color(0xFF1E293B).copy(alpha = 0.24f)
            !isLightTheme && isDay -> Color(0xFF334155).copy(alpha = 0.12f)
            !isLightTheme -> Color(0xFF1E293B).copy(alpha = 0.12f)
            isDenseFog && isDay -> Color(0xFFCBD5E1).copy(alpha = 0.18f)
            isDenseFog -> Color(0xFF475569).copy(alpha = 0.20f)
            isDay -> Color(0xFFE2E8F0).copy(alpha = 0.09f)
            else -> Color(0xFF1E293B).copy(alpha = 0.10f)
        },
        topLeft = Offset(0f, hazeY),
        size = Size(width, hazeHeight)
    )
}
