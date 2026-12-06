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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import fr.meteomeru.app.ui.theme.LocalExtendedColors
import fr.meteomeru.app.ui.util.rememberAreAnimationsAllowed

/**
 * Full-screen Xiaomi HyperOS–inspired dynamic weather atmosphere engine.
 * Smoothly crossfades bespoke multi-stop sky palettes and orchestrates 11 dedicated real-time 3D
 * weather scenes (Sunny, Golden Hour, Partly Cloudy, Overcast, Mist/Fog, 3D Glass-Drop Rain,
 * Freezing Rain/Hail, Branched-Lightning Thunderstorm, 3D Crystalline Snow, Clear Starry Night,
 * and Moonlit Cloudy Night) with zero per-frame heap allocations.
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
    modifier: Modifier = Modifier,
    currentTimeFormatted: String? = null,
    visibilityMeters: Double = 10000.0
) {
    val isDarkTheme = LocalExtendedColors.current.isDark
    val scene = remember(weatherCode, isDay, precipitationMm, currentTimeFormatted, sunrise, sunset, visibilityMeters) {
        WeatherAtmosphereScene.resolve(
            weatherCode = weatherCode,
            isDay = isDay,
            precipitationMm = precipitationMm,
            currentTimeFormatted = currentTimeFormatted,
            sunrise = sunrise,
            sunset = sunset,
            visibilityMeters = visibilityMeters
        )
    }

    val targetGradientColors = remember(scene, isDay, isDarkTheme) {
        resolveSkyGradient(scene = scene, isDay = isDay, isDarkTheme = isDarkTheme)
    }
    val targetBrush = remember(targetGradientColors) {
        Brush.verticalGradient(targetGradientColors)
    }
    val skyTopColor = targetGradientColors.first()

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
                    animationSpec = tween(durationMillis = 380, easing = FastOutSlowInEasing)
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
                modifier = Modifier.fillMaxSize(),
                currentTimeFormatted = currentTimeFormatted,
                visibilityMeters = visibilityMeters,
                skyTopColor = skyTopColor
            )
        }
    }
}

private fun resolveSkyGradient(
    scene: WeatherAtmosphereScene,
    isDay: Boolean,
    isDarkTheme: Boolean
): List<Color> {
    if (!isDarkTheme) {
        return when (scene) {
            WeatherAtmosphereScene.SUNNY_DAY -> listOf(Color(0xFFA7D8FC), Color(0xFFD9EEFF), Color(0xFFF1F8FF))
            WeatherAtmosphereScene.GOLDEN_HOUR -> listOf(Color(0xFFFCD9B6), Color(0xFFFEEBD6), Color(0xFFFFF7ED))
            WeatherAtmosphereScene.PARTLY_CLOUDY_DAY -> listOf(Color(0xFFC0DEF9), Color(0xFFE4F1FD), Color(0xFFF5F9FF))
            WeatherAtmosphereScene.OVERCAST_DAY -> listOf(Color(0xFFCFDCE9), Color(0xFFE6EDF5), Color(0xFFF4F7FA))
            WeatherAtmosphereScene.MIST_FOG -> listOf(Color(0xFFD5E0EA), Color(0xFFE9EFF5), Color(0xFFF5F8FB))
            WeatherAtmosphereScene.RAIN_3D -> listOf(Color(0xFFC4D7EB), Color(0xFFE2ECF6), Color(0xFFF1F6FB))
            WeatherAtmosphereScene.FREEZING_RAIN_HAIL -> listOf(Color(0xFFC8DFEE), Color(0xFFE5F0F9), Color(0xFFF3F8FC))
            WeatherAtmosphereScene.THUNDERSTORM_3D -> listOf(Color(0xFFBECBD9), Color(0xFFD9E3ED), Color(0xFFEDF2F7))
            WeatherAtmosphereScene.SNOW_3D -> listOf(Color(0xFFD2E4F5), Color(0xFFECF4FB), Color(0xFFF7FAFD))
            WeatherAtmosphereScene.CLEAR_NIGHT -> listOf(Color(0xFFC7D6EC), Color(0xFFE3ECF8), Color(0xFFF2F6FC))
            WeatherAtmosphereScene.CLOUDY_NIGHT -> listOf(Color(0xFFCCD7E6), Color(0xFFE5ECF4), Color(0xFFF3F6FA))
        }
    }

    return when (scene) {
        WeatherAtmosphereScene.SUNNY_DAY -> listOf(Color(0xFF0A2B54), Color(0xFF104982), Color(0xFF1F6DA8))
        WeatherAtmosphereScene.GOLDEN_HOUR -> listOf(Color(0xFF1B1938), Color(0xFF4C2840), Color(0xFF8C4236))
        WeatherAtmosphereScene.PARTLY_CLOUDY_DAY -> listOf(Color(0xFF0D2345), Color(0xFF183B6C), Color(0xFF28588E))
        WeatherAtmosphereScene.OVERCAST_DAY -> listOf(Color(0xFF0D1626), Color(0xFF19283D), Color(0xFF283A52))
        WeatherAtmosphereScene.MIST_FOG -> if (isDay) {
            listOf(Color(0xFF14202F), Color(0xFF243447), Color(0xFF36495E))
        } else {
            listOf(Color(0xFF09101C), Color(0xFF142030), Color(0xFF203044))
        }
        WeatherAtmosphereScene.RAIN_3D -> if (isDay) {
            listOf(Color(0xFF0A1424), Color(0xFF132238), Color(0xFF1F3550))
        } else {
            listOf(Color(0xFF040915), Color(0xFF0C1628), Color(0xFF16253E))
        }
        WeatherAtmosphereScene.FREEZING_RAIN_HAIL -> listOf(Color(0xFF0A1628), Color(0xFF152942), Color(0xFF243E5C))
        WeatherAtmosphereScene.THUNDERSTORM_3D -> listOf(Color(0xFF060B18), Color(0xFF111830), Color(0xFF1D2542))
        WeatherAtmosphereScene.SNOW_3D -> listOf(Color(0xFF0D1A2E), Color(0xFF1A2E48), Color(0xFF2B4566))
        WeatherAtmosphereScene.CLEAR_NIGHT -> listOf(Color(0xFF020614), Color(0xFF08142B), Color(0xFF112242))
        WeatherAtmosphereScene.CLOUDY_NIGHT -> listOf(Color(0xFF070C18), Color(0xFF121D33), Color(0xFF1D2B45))
    }
}

/**
 * Zero-allocation 60/120 Hz Canvas atmosphere renderer inspired by Xiaomi HyperOS Weather.
 * - All particle arrays, 3D glass raindrops, cloud clusters, bokeh orbs, and Path instances
 *   are pre-allocated once via [remember] (0 heap allocations during `onDrawBehind`).
 * - Adaptive LTPO frame pacing: full 60/120 Hz for active precipitation/storm/snow, ultra-low-power
 *   ~30 fps for living sky scenes (sun rays, clouds, rolling fog, starry night), and 0 Hz immediately
 *   when paused during scrolling/swiping or when reduced motion is enabled.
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
    modifier: Modifier = Modifier,
    currentTimeFormatted: String? = null,
    visibilityMeters: Double = 10000.0,
    skyTopColor: Color = if (isLightTheme) Color(0xFFC7D6EC) else Color(0xFF020614)
) {
    val scene = remember(weatherCode, isDay, precipitationMm, currentTimeFormatted, sunrise, sunset, visibilityMeters) {
        WeatherAtmosphereScene.resolve(
            weatherCode = weatherCode,
            isDay = isDay,
            precipitationMm = precipitationMm,
            currentTimeFormatted = currentTimeFormatted,
            sunrise = sunrise,
            sunset = sunset,
            visibilityMeters = visibilityMeters
        )
    }

    // Dynamic rain intensity tier: 0 = drizzle/light, 1 = moderate rain, 2 = heavy rain/downpour
    val rainIntensityTier = remember(scene, weatherCode, precipitationMm) {
        when {
            scene == WeatherAtmosphereScene.THUNDERSTORM_3D ||
                WeatherAtmosphereScene.isHeavyRainCode(weatherCode) ||
                precipitationMm >= 2.5 -> 2
            WeatherAtmosphereScene.isModerateRainCode(weatherCode) ||
                precipitationMm >= 0.6 -> 1
            else -> 0
        }
    }

    // Live synodic moon phase cached once per session (0.0 = New -> 0.5 = Full -> 1.0 = New)
    val moonPhaseFraction = remember { MoonCalculator.calculateCurrentMoon().phaseFraction }

    // Pre-allocated flat primitive FloatArray pools (0 GC heap allocations per draw pass)
    val particlePool = remember { AtmosphereParticlePool(capacity = 84) }
    val glassDroplets = remember { GlassRefractionDrops(count = 22) }
    val splashRipples = remember { SplashRipplePool(count = 16) }
    val bokehPool = remember { AtmosphericBokehPool(count = 18) }
    val cloudPool = remember { VolumetricCloudClusterPool(count = 11) }
    val starfield = remember { CosmosStarfield(count = 65) }

    // Pre-allocated reusable Paths
    val godRayPath = remember { Path() }
    val fogPath = remember { Path() }
    val lightningPath = remember { Path() }

    // Reading `clockSecondsState.floatValue` strictly inside `onDrawBehind` guarantees
    // ZERO recompositions and ZERO layout passes per frame.
    val isMotionAllowed = rememberAreAnimationsAllowed()
    val clockSecondsState = remember { mutableFloatStateOf(14.2f) }

    LaunchedEffect(scene.requiresHighFps, isPaused, isMotionAllowed) {
        if (isPaused || !isMotionAllowed) return@LaunchedEffect
        val minStepNanos = if (scene.requiresHighFps) 0L else 32_000_000L // 60/120 Hz vs ~30 fps LTPO ambient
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

    Spacer(
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                val width = size.width
                val height = size.height
                val isFreezingFog = weatherCode == 48
                val isDenseFog = weatherCode == 45 || weatherCode == 48 || visibilityMeters < 1000.0
                val isHeavySnow = weatherCode == 75 || weatherCode == 86 || precipitationMm >= 2.0
                val isStormHail = weatherCode == 96 || weatherCode == 99
                val isDenseOvercastNight = weatherCode == 3

                onDrawBehind {
                    if (width <= 0f || height <= 0f) return@onDrawBehind
                    val elapsed = clockSecondsState.floatValue

                    when (scene) {
                        WeatherAtmosphereScene.SUNNY_DAY -> drawXiaomiSunScene(
                            width = width,
                            height = height,
                            elapsed = elapsed,
                            godRayPath = godRayPath,
                            bokehPool = bokehPool,
                            clouds = cloudPool,
                            windSpeedKmh = windSpeedKmh,
                            isGoldenHour = false,
                            isLightTheme = isLightTheme
                        )

                        WeatherAtmosphereScene.GOLDEN_HOUR -> drawXiaomiSunScene(
                            width = width,
                            height = height,
                            elapsed = elapsed,
                            godRayPath = godRayPath,
                            bokehPool = bokehPool,
                            clouds = cloudPool,
                            windSpeedKmh = windSpeedKmh,
                            isGoldenHour = true,
                            isLightTheme = isLightTheme
                        )

                        WeatherAtmosphereScene.PARTLY_CLOUDY_DAY -> drawXiaomiCloudyDayScene(
                            width = width,
                            height = height,
                            elapsed = elapsed,
                            godRayPath = godRayPath,
                            clouds = cloudPool,
                            windSpeedKmh = windSpeedKmh,
                            isOvercast = false,
                            isLightTheme = isLightTheme
                        )

                        WeatherAtmosphereScene.OVERCAST_DAY -> drawXiaomiCloudyDayScene(
                            width = width,
                            height = height,
                            elapsed = elapsed,
                            godRayPath = godRayPath,
                            clouds = cloudPool,
                            windSpeedKmh = windSpeedKmh,
                            isOvercast = true,
                            isLightTheme = isLightTheme
                        )

                        WeatherAtmosphereScene.MIST_FOG -> drawXiaomiFogMistScene(
                            width = width,
                            height = height,
                            elapsed = elapsed,
                            fogPath = fogPath,
                            bokehPool = bokehPool,
                            windSpeedKmh = windSpeedKmh,
                            isDay = isDay,
                            isFreezingFog = isFreezingFog,
                            isDenseFog = isDenseFog,
                            isLightTheme = isLightTheme
                        )

                        WeatherAtmosphereScene.RAIN_3D -> drawXiaomiRain3DScene(
                            width = width,
                            height = height,
                            elapsed = elapsed,
                            particles = particlePool,
                            glassDrops = glassDroplets,
                            splashes = splashRipples,
                            bokehPool = bokehPool,
                            clouds = cloudPool,
                            windSpeedKmh = windSpeedKmh,
                            windDirectionDegrees = windDirectionDegrees,
                            intensityTier = rainIntensityTier,
                            includeHailPellets = false,
                            isDay = isDay,
                            isLightTheme = isLightTheme
                        )

                        WeatherAtmosphereScene.FREEZING_RAIN_HAIL -> drawXiaomiRain3DScene(
                            width = width,
                            height = height,
                            elapsed = elapsed,
                            particles = particlePool,
                            glassDrops = glassDroplets,
                            splashes = splashRipples,
                            bokehPool = bokehPool,
                            clouds = cloudPool,
                            windSpeedKmh = windSpeedKmh,
                            windDirectionDegrees = windDirectionDegrees,
                            intensityTier = rainIntensityTier.coerceAtLeast(1),
                            includeHailPellets = true,
                            isDay = isDay,
                            isLightTheme = isLightTheme
                        )

                        WeatherAtmosphereScene.THUNDERSTORM_3D -> drawXiaomiThunderstorm3DScene(
                            width = width,
                            height = height,
                            elapsed = elapsed,
                            particles = particlePool,
                            glassDrops = glassDroplets,
                            splashes = splashRipples,
                            bokehPool = bokehPool,
                            clouds = cloudPool,
                            lightningPath = lightningPath,
                            windSpeedKmh = windSpeedKmh,
                            windDirectionDegrees = windDirectionDegrees,
                            includeHail = isStormHail,
                            isDay = isDay,
                            isLightTheme = isLightTheme
                        )

                        WeatherAtmosphereScene.SNOW_3D -> drawXiaomiSnow3DScene(
                            width = width,
                            height = height,
                            elapsed = elapsed,
                            particles = particlePool,
                            clouds = cloudPool,
                            windSpeedKmh = windSpeedKmh,
                            windDirectionDegrees = windDirectionDegrees,
                            heavySnow = isHeavySnow,
                            isLightTheme = isLightTheme
                        )

                        WeatherAtmosphereScene.CLEAR_NIGHT -> drawXiaomiNightScene(
                            width = width,
                            height = height,
                            elapsed = elapsed,
                            stars = starfield,
                            clouds = cloudPool,
                            windSpeedKmh = windSpeedKmh,
                            moonPhaseFraction = moonPhaseFraction,
                            moonShadowColor = skyTopColor,
                            isCloudyNight = false,
                            isDenseOvercastNight = false,
                            isLightTheme = isLightTheme
                        )

                        WeatherAtmosphereScene.CLOUDY_NIGHT -> drawXiaomiNightScene(
                            width = width,
                            height = height,
                            elapsed = elapsed,
                            stars = starfield,
                            clouds = cloudPool,
                            windSpeedKmh = windSpeedKmh,
                            moonPhaseFraction = moonPhaseFraction,
                            moonShadowColor = skyTopColor,
                            isCloudyNight = true,
                            isDenseOvercastNight = isDenseOvercastNight,
                            isLightTheme = isLightTheme
                        )
                    }
                }
            }
    )
}
