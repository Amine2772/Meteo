package fr.meteomeru.app.ui.components

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import fr.meteomeru.app.ui.theme.LocalExtendedColors
import fr.meteomeru.app.ui.util.PremiumHaptics
import fr.meteomeru.app.ui.util.dynamicSkyBackdropBlur
import fr.meteomeru.app.ui.util.rememberAreAnimationsAllowed
import fr.meteomeru.app.ui.util.rememberIsPowerSaveMode
import fr.meteomeru.app.util.WeatherSoundscapeManager
import kotlinx.coroutines.delay
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

/**
 * Full-screen cinema-grade dynamic weather atmosphere engine.
 * - Primary hardware path: dedicated OpenGL ES 3.0 volumetric sky, 3D raymarched cumulus clouds,
 *   3D perspective rain/hail/snowfall, fractal 3D lightning, and camera-glass refractive water
 *   droplets rendered inside a [android.view.TextureView] so Liquid Glass Compose cards and modal
 *   blur compose seamlessly on top.
 * - Automatic fallback path (disabled 3D effects, reduced motion, Robolectric, or unavailable
 *   EGL 3.0): clean sky gradient + AGSL / Canvas fallback with zero geometric sunbeam stripes.
 * - Zero per-frame heap allocations, strict lifecycle pause, LTPO-friendly frame pacing.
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
    isReducedRate: Boolean = false,
    backdropBlurDp: Dp = 0.dp,
    backdropBlurEnabled: Boolean = false,
    modifier: Modifier = Modifier,
    currentTimeFormatted: String? = null,
    visibilityMeters: Double = 10000.0,
    cloudCoverLow: Int? = null,
    cloudCoverMid: Int? = null,
    cloudCoverHigh: Int? = null,
    kpIndex: Double = 0.0,
    auroraBortle4Alert: Boolean = false,
    isSpaceWeatherLive: Boolean = false,
    auroraIntensityOverride: Float = 0f
) {
    val isDarkTheme = LocalExtendedColors.current.isDark
    val isMotionAllowed = rememberAreAnimationsAllowed()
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

    val isFreezingFog = weatherCode == 48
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

    val targetGradientColors = remember(scene, isDay, isDarkTheme, isFreezingFog, rainIntensityTier) {
        resolveSkyGradient(
            scene = scene,
            isDay = isDay,
            isDarkTheme = isDarkTheme,
            isFreezingFog = isFreezingFog,
            rainIntensityTier = rainIntensityTier
        )
    }
    val targetBrush = remember(targetGradientColors) {
        Brush.verticalGradient(targetGradientColors)
    }
    val moonSkyColor = remember(targetGradientColors) {
        resolveSkyColorAtFraction(targetGradientColors, fraction = 0.24f)
    }

    val previousBrushState = remember { mutableStateOf(targetBrush) }
    val activeBrushState = remember { mutableStateOf(targetBrush) }
    val skyCrossfade = remember { Animatable(1f) }

    LaunchedEffect(targetBrush, isMotionAllowed) {
        if (!isMotionAllowed && skyCrossfade.value < 1f) {
            skyCrossfade.snapTo(1f)
        }
        if (activeBrushState.value !== targetBrush) {
            previousBrushState.value = activeBrushState.value
            activeBrushState.value = targetBrush
            if (!isMotionAllowed) {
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

    var glFirstFrameRendered by remember { mutableStateOf(false) }
    val glBlurFraction = if (backdropBlurEnabled) (backdropBlurDp.value / 14f).coerceIn(0f, 1f) else 0f

    LaunchedEffect(effects3DEnabled) {
        if (!effects3DEnabled) {
            glFirstFrameRendered = false
            WeatherGlEngineStatus.reset()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .dynamicSkyBackdropBlur(
                blurRadiusDp = backdropBlurDp,
                enabled = backdropBlurEnabled && !glFirstFrameRendered && backdropBlurDp > 0.1.dp
            )
            .drawWithCache {
                onDrawBehind {
                    val alpha = skyCrossfade.value
                    if (effects3DEnabled && glFirstFrameRendered && alpha >= 0.999f) {
                        return@onDrawBehind
                    }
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
                isReducedRate = isReducedRate,
                blurFraction = glBlurFraction,
                isLightTheme = !isDarkTheme,
                modifier = Modifier.fillMaxSize(),
                currentTimeFormatted = currentTimeFormatted,
                visibilityMeters = visibilityMeters,
                skyTopColor = moonSkyColor,
                preResolvedScene = scene,
                isMotionAllowed = isMotionAllowed,
                cloudCoverLow = cloudCoverLow,
                cloudCoverMid = cloudCoverMid,
                cloudCoverHigh = cloudCoverHigh,
                effects3DEnabled = effects3DEnabled,
                onGlFirstFrameRendered = { glFirstFrameRendered = true },
                onGlUnavailable = { glFirstFrameRendered = false },
                onGlSurfaceLost = { glFirstFrameRendered = false },
                kpIndex = kpIndex,
                auroraBortle4Alert = auroraBortle4Alert,
                isSpaceWeatherLive = isSpaceWeatherLive,
                auroraIntensityOverride = auroraIntensityOverride
            )
        }
    }
}

internal fun resolveSkyColorAtFraction(colors: List<Color>, fraction: Float): Color {
    if (colors.isEmpty()) return Color(0xFF030812)
    if (colors.size == 1) return colors[0]
    val f = fraction.coerceIn(0f, 1f)
    val scaled = f * (colors.size - 1)
    val idx = scaled.toInt().coerceIn(0, colors.size - 2)
    return lerp(colors[idx], colors[idx + 1], scaled - idx)
}

private fun resolveSkyGradient(
    scene: WeatherAtmosphereScene,
    isDay: Boolean,
    isDarkTheme: Boolean,
    isFreezingFog: Boolean = false,
    rainIntensityTier: Int = 1
): List<Color> {
    val params = AtmosphereAgslShader.computeSceneShaderParams(
        scene = scene,
        isDay = isDay,
        isLightTheme = !isDarkTheme,
        isFreezingFog = isFreezingFog,
        rainIntensityTier = rainIntensityTier
    )
    return listOf(params.skyTop, params.skyMid, params.skyBot)
}

/**
 * Pure deterministic calculator for 3D Aurora Borealis visibility `[0f..1f]`.
 * - Explicit preview overrides ([overrideIntensity] > 0) take precedence (e.g. `AURORA` 3D preset).
 * - Automatic live trigger activates only at night (`!isDay`) with live NOAA space-weather data
 *   (`isLiveData`) when `kpIndex >= 5.0 || auroraBortle4Alert`, smoothly attenuated by [cloudCoverFrac].
 */
fun computeAuroraIntensity(
    isDay: Boolean,
    cloudCoverFrac: Float,
    kpIndex: Double,
    auroraBortle4Alert: Boolean,
    isLiveData: Boolean,
    overrideIntensity: Float = 0f
): Float {
    if (overrideIntensity.isFinite() && overrideIntensity > 0.001f) {
        return overrideIntensity.coerceIn(0f, 1f)
    }
    if (isDay || !isLiveData) return 0f
    val safeKp = if (kpIndex.isFinite()) kpIndex.coerceIn(0.0, 9.0) else 0.0
    if (safeKp < 5.0 && !auroraBortle4Alert) return 0f

    val kpStrength = if (safeKp >= 5.0) {
        (0.42 + ((safeKp - 5.0) / 3.5) * 0.58).toFloat().coerceIn(0.42f, 1.0f)
    } else {
        0f
    }
    val baseStrength = if (auroraBortle4Alert) maxOf(kpStrength, 0.55f) else kpStrength
    val safeCloud = if (cloudCoverFrac.isFinite()) cloudCoverFrac.coerceIn(0f, 1f) else 0f
    val cloudAttenuation = (1f - safeCloud * 0.90f).coerceIn(0f, 1f)
    return (baseStrength * cloudAttenuation).coerceIn(0f, 1f)
}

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
    isReducedRate: Boolean = false,
    blurFraction: Float = 0f,
    isLightTheme: Boolean = false,
    modifier: Modifier = Modifier,
    currentTimeFormatted: String? = null,
    visibilityMeters: Double = 10000.0,
    skyTopColor: Color = if (isLightTheme) Color(0xFFD5E1F2) else Color(0xFF091426),
    preResolvedScene: WeatherAtmosphereScene? = null,
    isMotionAllowed: Boolean = rememberAreAnimationsAllowed(),
    cloudCoverLow: Int? = null,
    cloudCoverMid: Int? = null,
    cloudCoverHigh: Int? = null,
    effects3DEnabled: Boolean = true,
    onGlFirstFrameRendered: () -> Unit = {},
    onGlUnavailable: () -> Unit = {},
    onGlSurfaceLost: () -> Unit = {},
    kpIndex: Double = 0.0,
    auroraBortle4Alert: Boolean = false,
    isSpaceWeatherLive: Boolean = false,
    auroraIntensityOverride: Float = 0f
) {
    val scene = preResolvedScene ?: remember(
        weatherCode, isDay, precipitationMm, currentTimeFormatted, sunrise, sunset, visibilityMeters
    ) {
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

    val moonPhaseFraction = remember(sunrise) { MoonCalculator.calculateCurrentMoon().phaseFraction }

    val isRobolectric = remember {
        Build.FINGERPRINT.equals("robolectric", ignoreCase = true) ||
            Build.HARDWARE.equals("robolectric", ignoreCase = true)
    }
    var glFallbackForced by remember { mutableStateOf(false) }

    val lifecycleOwner = LocalLifecycleOwner.current
    var isLifecycleStarted by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> isLifecycleStarted = true
                Lifecycle.Event.ON_STOP -> isLifecycleStarted = false
                else -> Unit
            }
        }
        isLifecycleStarted = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Ultra-smooth optional gyroscope micro-parallax (disabled on Robolectric or missing sensor).
    // Stored in an AtomicLong-backed @Stable ParallaxState (0 alloc, JMM-safe, no Compose wakeups).
    // Keyed strictly on lifecycle/motion so horizontal swipes/scrolls freeze updates without Binder
    // re-registration or snapping back to (0, 0).
    val context = LocalContext.current
    val isPowerSaveMode = rememberIsPowerSaveMode()
    val parallaxState = remember { ParallaxState() }
    val sensorPaused = remember { AtomicBoolean(isPaused) }
    SideEffect {
        sensorPaused.set(isPaused)
    }
    DisposableEffect(context, isLifecycleStarted, isMotionAllowed, isRobolectric) {
        if (!isLifecycleStarted || !isMotionAllowed || isRobolectric) {
            parallaxState.reset()
            return@DisposableEffect onDispose { }
        }
        val sensorManager = runCatching {
            context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        }.getOrNull()
        val rotationSensor = runCatching {
            sensorManager?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        }.getOrNull()
        if (sensorManager == null || rotationSensor == null) {
            parallaxState.reset()
            return@DisposableEffect onDispose { }
        }

        val rotMatrix = FloatArray(9)
        val orientation = FloatArray(3)
        var hasBaseline = false
        var basePitch = 0f
        var baseRoll = 0f

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent?) {
                if (sensorPaused.get()) return
                val values = event?.values ?: return
                if (values.size < 3) return
                SensorManager.getRotationMatrixFromVector(rotMatrix, values)
                SensorManager.getOrientation(rotMatrix, orientation)
                val pitch = orientation[1]
                val roll = orientation[2]
                if (!pitch.isFinite() || !roll.isFinite()) return
                if (!hasBaseline) {
                    basePitch = pitch
                    baseRoll = roll
                    hasBaseline = true
                    return
                }
                val rawRollDelta = roll - baseRoll
                val rawPitchDelta = pitch - basePitch
                val wrappedRoll = atan2(sin(rawRollDelta), cos(rawRollDelta))
                val wrappedPitch = atan2(sin(rawPitchDelta), cos(rawPitchDelta))
                val targetX = (wrappedRoll / 0.42f).coerceIn(-1f, 1f)
                val targetY = (wrappedPitch / 0.42f).coerceIn(-1f, 1f)
                parallaxState.smoothTowards(targetX, targetY, alpha = 0.08f)
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

        val registered = runCatching {
            sensorManager.registerListener(listener, rotationSensor, SensorManager.SENSOR_DELAY_UI)
        }.getOrDefault(false)
        onDispose {
            if (registered) {
                try {
                    sensorManager.unregisterListener(listener)
                } catch (_: Throwable) {
                    // Sensor service unavailable during teardown
                }
            }
        }
    }

    // Reactive celestial position & 3-layer shader params so Time-Travel drags update live without re-allocating
    val celestialNormPos = remember(currentTimeFormatted, sunrise, sunset, isDay, scene) {
        if (scene == WeatherAtmosphereScene.GOLDEN_HOUR && currentTimeFormatted.isNullOrBlank()) {
            Offset(0.78f, 0.36f)
        } else {
            computeCelestialScreenPosition(
                currentTimeFormatted = currentTimeFormatted,
                sunrise = sunrise,
                sunset = sunset,
                isDay = isDay
            )
        }
    }

    val isFreezingFog = weatherCode == 48
    val isDenseFog = weatherCode == 45 || weatherCode == 48 ||
        (visibilityMeters > 0.0 && visibilityMeters < 1000.0)
    val isHeavySnow = weatherCode == 75 || weatherCode == 86 || precipitationMm >= 2.0
    val isStormHail = weatherCode == 96 || weatherCode == 99
    val isDenseOvercastNight = weatherCode == 3

    val resolvedShaderParams = remember(
        scene,
        isDay,
        isLightTheme,
        isDenseFog,
        isFreezingFog,
        isDenseOvercastNight,
        rainIntensityTier,
        cloudCoverLow,
        cloudCoverMid,
        cloudCoverHigh
    ) {
        AtmosphereAgslShader.computeSceneShaderParams(
            scene = scene,
            isDay = isDay,
            isLightTheme = isLightTheme,
            isDenseFog = isDenseFog,
            isFreezingFog = isFreezingFog,
            isDenseOvercastNight = isDenseOvercastNight,
            rainIntensityTier = rainIntensityTier,
            cloudCoverLow = cloudCoverLow,
            cloudCoverMid = cloudCoverMid,
            cloudCoverHigh = cloudCoverHigh
        )
    }

    val previousSceneState = remember { mutableStateOf(scene) }
    val sceneFadeAlpha = remember { Animatable(1f) }
    LaunchedEffect(scene, isMotionAllowed) {
        if (!isMotionAllowed && sceneFadeAlpha.value < 1f) {
            sceneFadeAlpha.snapTo(1f)
        }
        if (previousSceneState.value != scene) {
            previousSceneState.value = scene
            if (!isMotionAllowed) {
                sceneFadeAlpha.snapTo(1f)
            } else {
                sceneFadeAlpha.snapTo(0.22f)
                sceneFadeAlpha.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 300, easing = FastOutSlowInEasing)
                )
            }
        }
    }

    // Audio-synced thunder signal forwarded cleanly to both OpenGL and Canvas fallback
    var audioThunderSignal by remember { mutableLongStateOf(0L) }
    LaunchedEffect(scene, isPaused, isLifecycleStarted, isMotionAllowed) {
        if (scene != WeatherAtmosphereScene.THUNDERSTORM_3D || isPaused || !isLifecycleStarted || !isMotionAllowed) {
            return@LaunchedEffect
        }
        var seen = WeatherSoundscapeManager.thunderFlashSignalFlow.value
        WeatherSoundscapeManager.thunderFlashSignalFlow.collect { signal ->
            if (signal != seen && signal > 0L) {
                seen = signal
                audioThunderSignal = signal
                if (WeatherSoundscapeManager.isSoundEnabledFlow.value && !isPaused) {
                    PremiumHaptics.thunderRumble(context)
                }
            }
        }
    }

    val auroraIntensity = remember(
        isDay,
        resolvedShaderParams,
        kpIndex,
        auroraBortle4Alert,
        isSpaceWeatherLive,
        auroraIntensityOverride
    ) {
        val cloudFrac = maxOf(
            resolvedShaderParams.cloudCover,
            resolvedShaderParams.cloudLow * 0.7f + resolvedShaderParams.cloudMid * 0.3f
        ).coerceIn(0f, 1f)
        computeAuroraIntensity(
            isDay = isDay,
            cloudCoverFrac = cloudFrac,
            kpIndex = kpIndex,
            auroraBortle4Alert = auroraBortle4Alert,
            isLiveData = isSpaceWeatherLive,
            overrideIntensity = auroraIntensityOverride
        )
    }

    // OpenGL ES 3.0 is governed by the user's explicit 3D toggle — never silently killed by Battery Saver.
    val useGlEngine = effects3DEnabled && !isRobolectric && !glFallbackForced
    if (useGlEngine) {
        val safeWind = if (windSpeedKmh.isFinite()) windSpeedKmh.toFloat() else 10f
        val glState = remember(
            scene,
            isDay,
            isLightTheme,
            safeWind,
            windDirectionDegrees,
            rainIntensityTier,
            isHeavySnow,
            isStormHail,
            isDenseFog,
            isFreezingFog,
            isDenseOvercastNight,
            celestialNormPos,
            moonPhaseFraction,
            resolvedShaderParams,
            audioThunderSignal,
            auroraIntensity
        ) {
            WeatherGlSceneState(
                scene = scene,
                isDay = isDay,
                isLightTheme = isLightTheme,
                windSpeedKmh = safeWind,
                windDirectionDegrees = windDirectionDegrees,
                rainIntensityTier = rainIntensityTier,
                isHeavySnow = isHeavySnow,
                isStormHail = isStormHail,
                isDenseFog = isDenseFog,
                isFreezingFog = isFreezingFog,
                isDenseOvercastNight = isDenseOvercastNight,
                lightNormX = celestialNormPos.x,
                lightNormY = celestialNormPos.y,
                moonPhaseFraction = moonPhaseFraction,
                shaderParams = resolvedShaderParams,
                audioThunderSignal = audioThunderSignal,
                auroraIntensity = auroraIntensity
            )
        }
        WeatherGlTextureView(
            sceneState = glState,
            parallaxState = parallaxState,
            isActive = !isPaused && isLifecycleStarted,
            isReducedRate = isReducedRate || isPowerSaveMode,
            blurFraction = blurFraction,
            onGlUnavailable = {
                glFallbackForced = true
                WeatherGlEngineStatus.reportFallback("EGL/GLES 3.0 init failed")
                onGlUnavailable()
            },
            onFirstFrameRendered = {
                WeatherGlEngineStatus.reportActive()
                onGlFirstFrameRendered()
            },
            onGlSurfaceLost = onGlSurfaceLost,
            modifier = modifier
                .fillMaxSize()
                .graphicsLayer { alpha = sceneFadeAlpha.value }
        )
    } else if (effects3DEnabled) {
        WeatherAtmosphereCanvasFallback(
            scene = scene,
            isDay = isDay,
            isLightTheme = isLightTheme,
            windSpeedKmh = windSpeedKmh,
            windDirectionDegrees = windDirectionDegrees,
            rainIntensityTier = rainIntensityTier,
            isHeavySnow = isHeavySnow,
            isStormHail = isStormHail,
            isDenseFog = isDenseFog,
            isFreezingFog = isFreezingFog,
            isDenseOvercastNight = isDenseOvercastNight,
            celestialNormPos = celestialNormPos,
            resolvedShaderParams = resolvedShaderParams,
            moonPhaseFraction = moonPhaseFraction,
            auroraIntensity = auroraIntensity,
            skyTopColor = skyTopColor,
            parallaxState = parallaxState,
            audioThunderSignal = audioThunderSignal,
            isPaused = isPaused,
            isLifecycleStarted = isLifecycleStarted,
            isMotionAllowed = isMotionAllowed,
            isRobolectric = isRobolectric,
            sceneFadeAlphaProvider = { sceneFadeAlpha.value },
            modifier = modifier
        )
    }
}

@Composable
private fun WeatherAtmosphereCanvasFallback(
    scene: WeatherAtmosphereScene,
    isDay: Boolean,
    isLightTheme: Boolean,
    windSpeedKmh: Double,
    windDirectionDegrees: Int,
    rainIntensityTier: Int,
    isHeavySnow: Boolean,
    isStormHail: Boolean,
    isDenseFog: Boolean,
    isFreezingFog: Boolean,
    isDenseOvercastNight: Boolean,
    celestialNormPos: Offset,
    resolvedShaderParams: AtmosphereAgslShader.SceneShaderParams,
    moonPhaseFraction: Float,
    auroraIntensity: Float,
    skyTopColor: Color,
    parallaxState: ParallaxState,
    audioThunderSignal: Long,
    isPaused: Boolean,
    isLifecycleStarted: Boolean,
    isMotionAllowed: Boolean,
    isRobolectric: Boolean,
    sceneFadeAlphaProvider: () -> Float,
    modifier: Modifier = Modifier
) {
    // Pre-allocated flat primitive pools & soft Gaussian sprites (0 GC heap allocations per frame)
    val particlePool = remember { AtmosphereParticlePool(capacity = 96) }
    val glassDroplets = remember { GlassRefractionDrops(count = 10) }
    val bokehPool = remember { AtmosphericBokehPool(count = 18) }
    val cloudPool = remember { VolumetricCloudClusterPool(count = 11) }
    val starfield = remember { CosmosStarfield(count = 85) }
    val lightningPool = remember { FractalLightningPool(variantCount = 8) }
    val lightningPath = remember { Path() }
    val auroraPath = remember { Path() }
    val stormFlashState = remember { StormFlashState() }
    val colorFilterCache = remember { AtmosphereColorFilterCache() }

    val agslSurface = remember { AtmosphereAgslShader.tryCreateSurface() }
    val bokehSprite = remember { createSoftBokehSprite(32) }
    val snowflakeSprite = remember { createCrispSnowflakeSprite(48) }
    val cloudPuffSprite = remember(agslSurface == null) {
        if (agslSurface == null) createCrispCloudSprite(96) else null
    }

    val clockSecondsState = remember { mutableFloatStateOf(14.2f) }
    val auroraPhaseState = remember { mutableFloatStateOf(0f) }
    val audioThunderTriggerSec = remember { FloatArray(1) { -10f } }
    val audioThunderOriginFrac = remember { FloatArray(1) { 0.5f } }
    val audioThunderVariant = remember { IntArray(1) }

    LaunchedEffect(audioThunderSignal) {
        if (audioThunderSignal > 0L) {
            audioThunderTriggerSec[0] = clockSecondsState.floatValue
            audioThunderVariant[0] = (audioThunderSignal and 7L).toInt()
            audioThunderOriginFrac[0] = 0.22f + (((audioThunderSignal * 37L) % 56L) / 100f)
        }
    }

    LaunchedEffect(scene.requiresHighFps, isPaused, isLifecycleStarted, isMotionAllowed) {
        if (isPaused || !isLifecycleStarted || !isMotionAllowed) return@LaunchedEffect
        val minStepNanos = if (scene.requiresHighFps) 0L else 33_000_000L
        var lastFrameNanos = 0L
        var clockDouble = clockSecondsState.floatValue.toDouble()
        var auroraPhaseDouble = auroraPhaseState.floatValue.toDouble()
        while (true) {
            if (isRobolectric || scene.requiresHighFps) {
                delay(16L)
            } else {
                // Allow LTPO displays to drop refresh rate on calm scenes
                delay(32L)
            }
            withFrameNanos { frameNanos ->
                if (lastFrameNanos == 0L) {
                    lastFrameNanos = frameNanos
                } else {
                    val deltaNanos = frameNanos - lastFrameNanos
                    if (deltaNanos >= minStepNanos) {
                        val dtSec = (deltaNanos / 1_000_000_000.0).coerceIn(0.0, 0.064)
                        clockDouble += dtSec
                        auroraPhaseDouble = SeamlessAtmosphereClock.wrapTwoPi(auroraPhaseDouble + dtSec * 0.38)
                        clockSecondsState.floatValue = clockDouble.toFloat()
                        auroraPhaseState.floatValue = auroraPhaseDouble.toFloat()
                        lastFrameNanos = frameNanos
                    }
                }
            }
        }
    }

    Spacer(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer { alpha = sceneFadeAlphaProvider() }
            .drawWithCache {
                val width = size.width
                val height = size.height
                val minDim = minOf(width, height).coerceAtLeast(1f)
                val d = density.coerceIn(0.75f, 5.0f)
                val strokes = AtmosphereStrokeCache(d)

                val shaderParams = resolvedShaderParams
                val normPos = celestialNormPos
                val lightPos = Offset(width * normPos.x, height * normPos.y)
                val moonCenter = if (!isDay) lightPos else Offset(width * 0.80f, height * 0.23f)
                val moonRadiusPx = 14.5f * d

                val horizonMistBrush = Brush.verticalGradient(
                    0.76f to Color.Transparent,
                    1.0f to (if (isLightTheme) Color(0xFFE2EAF2) else Color(0xFF1F3247))
                        .copy(alpha = if (rainIntensityTier >= 2) 0.28f else 0.16f),
                    startY = 0f,
                    endY = height.coerceAtLeast(1f)
                )
                val horizonFrostBrush = Brush.verticalGradient(
                    0.78f to Color.Transparent,
                    1.0f to (if (isLightTheme) Color(0xFFEFF5FB) else Color(0xFF9EC0DE))
                        .copy(alpha = if (isLightTheme) 0.22f else 0.12f),
                    startY = 0f,
                    endY = height.coerceAtLeast(1f)
                )
                val goldenHorizonBrush = Brush.verticalGradient(
                    0.62f to Color.Transparent,
                    1.0f to Color(0xFFFB923C).copy(alpha = if (isLightTheme) 0.10f else 0.14f),
                    startY = 0f,
                    endY = height.coerceAtLeast(1f)
                )

                val sunCoronaBrush = if (
                    scene == WeatherAtmosphereScene.SUNNY_DAY ||
                    scene == WeatherAtmosphereScene.GOLDEN_HOUR ||
                    scene == WeatherAtmosphereScene.PARTLY_CLOUDY_DAY
                ) {
                    val isGolden = scene == WeatherAtmosphereScene.GOLDEN_HOUR
                    Brush.radialGradient(
                        0.0f to (if (isGolden) Color(0xFFFFF4E0) else Color.White).copy(alpha = 0.40f),
                        0.22f to shaderParams.sunColor.copy(alpha = 0.24f),
                        0.58f to shaderParams.sunColor.copy(alpha = 0.08f),
                        1.0f to Color.Transparent,
                        center = lightPos,
                        radius = (minDim * 0.78f).coerceAtLeast(1f)
                    )
                } else null

                val fogOrbBrush = if (scene == WeatherAtmosphereScene.MIST_FOG) {
                    Brush.radialGradient(
                        0.0f to shaderParams.sunColor.copy(alpha = if (isLightTheme) 0.34f else 0.22f),
                        0.45f to shaderParams.sunColor.copy(alpha = if (isLightTheme) 0.14f else 0.09f),
                        1.0f to Color.Transparent,
                        center = lightPos,
                        radius = (minDim * 0.48f).coerceAtLeast(1f)
                    )
                } else null

                val fogBankBrush = if (scene == WeatherAtmosphereScene.MIST_FOG) {
                    val peak = if (isLightTheme) 0.34f else 0.22f
                    Brush.verticalGradient(
                        0.16f to Color.Transparent,
                        0.50f to shaderParams.cloudLit.copy(alpha = peak * 0.70f),
                        0.78f to shaderParams.cloudLit.copy(alpha = peak),
                        1.0f to shaderParams.cloudLit.copy(alpha = peak * 0.55f),
                        startY = 0f,
                        endY = height.coerceAtLeast(1f)
                    )
                } else null

                val moonGlowBrush = if (
                    scene == WeatherAtmosphereScene.CLEAR_NIGHT ||
                    scene == WeatherAtmosphereScene.CLOUDY_NIGHT
                ) {
                    Brush.radialGradient(
                        0.0f to (if (isLightTheme) Color.White else Color(0xFFDCE6F2)).copy(alpha = if (isLightTheme) 0.38f else 0.20f),
                        0.38f to (if (isLightTheme) Color.White else Color(0xFF94ADC8)).copy(alpha = if (isLightTheme) 0.16f else 0.08f),
                        1.0f to Color.Transparent,
                        center = moonCenter,
                        radius = (minDim * 0.36f).coerceAtLeast(1f)
                    )
                } else null

                val auroraCurtainPrimaryBrush = if (auroraIntensity > 0.01f) {
                    Brush.verticalGradient(
                        0.0f to Color.Transparent,
                        0.28f to Color(0xFFAE42E0).copy(alpha = if (isLightTheme) 0.14f else 0.34f),
                        0.60f to Color(0xFF1FD1EB).copy(alpha = if (isLightTheme) 0.20f else 0.48f),
                        0.84f to Color(0xFF24F58F).copy(alpha = if (isLightTheme) 0.24f else 0.58f),
                        1.0f to Color.Transparent,
                        startY = height * 0.06f,
                        endY = height * 0.52f
                    )
                } else null

                val auroraCurtainSecondaryBrush = if (auroraIntensity > 0.01f) {
                    Brush.verticalGradient(
                        0.0f to Color.Transparent,
                        0.32f to Color(0xFFC048E8).copy(alpha = if (isLightTheme) 0.10f else 0.26f),
                        0.68f to Color(0xFF22D3EE).copy(alpha = if (isLightTheme) 0.15f else 0.36f),
                        0.88f to Color(0xFF34D399).copy(alpha = if (isLightTheme) 0.16f else 0.42f),
                        1.0f to Color.Transparent,
                        startY = height * 0.04f,
                        endY = height * 0.40f
                    )
                } else null

                val moonClipPath = if (
                    (scene == WeatherAtmosphereScene.CLEAR_NIGHT || scene == WeatherAtmosphereScene.CLOUDY_NIGHT) &&
                    width > 0f && height > 0f
                ) {
                    Path().apply {
                        addOval(
                            Rect(
                                left = moonCenter.x - moonRadiusPx,
                                top = moonCenter.y - moonRadiusPx,
                                right = moonCenter.x + moonRadiusPx,
                                bottom = moonCenter.y + moonRadiusPx
                            )
                        )
                    }
                } else null

                onDrawBehind {
                    if (width <= 0f || height <= 0f) return@onDrawBehind
                    val elapsed = clockSecondsState.floatValue
                    val packedParallax = parallaxState.readPacked()
                    val px = ParallaxState.unpackX(packedParallax)
                    val py = ParallaxState.unpackY(packedParallax)
                    val flashState = if (scene == WeatherAtmosphereScene.THUNDERSTORM_3D) {
                        val evaluated = evaluateStormFlashInto(elapsed, stormFlashState)
                        val dtAudioFlash = elapsed - audioThunderTriggerSec[0]
                        if (dtAudioFlash in 0f..0.75f) {
                            val boost = exp(-dtAudioFlash * 5.2f)
                            val boostedGlow = maxOf(evaluated.sheetGlow, boost * 0.85f)
                            val boostedIntensity = maxOf(evaluated.intensity, boost * 0.95f)
                            val showBoltNow = evaluated.showBolt || dtAudioFlash < 0.22f
                            evaluated.set(
                                intensity = boostedIntensity,
                                sheetGlow = boostedGlow,
                                showBolt = showBoltNow,
                                boltVariant = if (evaluated.showBolt) evaluated.boltVariant else audioThunderVariant[0],
                                originXFrac = if (evaluated.showBolt) evaluated.originXFrac else audioThunderOriginFrac[0]
                            )
                        }
                        evaluated
                    } else null
                    val flashPos = if (flashState != null) {
                        Offset(width * flashState.originXFrac, height * 0.22f)
                    } else Offset.Zero

                    val nativeCanvas = drawContext.canvas.nativeCanvas
                    val useAgsl = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        agslSurface != null &&
                        nativeCanvas.isHardwareAccelerated

                    if (useAgsl) {
                        agslSurface.draw(
                            canvas = nativeCanvas,
                            width = width,
                            height = height,
                            elapsed = elapsed,
                            windSpeedKmh = windSpeedKmh,
                            windDirectionDegrees = windDirectionDegrees,
                            lightPos = lightPos,
                            flashPos = flashPos,
                            flashIntensity = flashState?.sheetGlow ?: 0f,
                            parallaxX = px,
                            parallaxY = py,
                            params = shaderParams
                        )
                    } else {
                        drawFallbackAtmosphericSky(
                            width = width,
                            height = height,
                            elapsed = elapsed,
                            lightPos = lightPos,
                            sunCoronaBrush = sunCoronaBrush,
                            fogOrbBrush = fogOrbBrush,
                            fogBankBrush = fogBankBrush,
                            cloudPuffSprite = cloudPuffSprite ?: bokehSprite,
                            clouds = cloudPool,
                            bokehPool = bokehPool,
                            windSpeedKmh = windSpeedKmh,
                            params = shaderParams,
                            flashState = flashState,
                            colorFilterCache = colorFilterCache,
                            parallaxX = px,
                            parallaxY = py
                        )
                    }

                    // Smooth 2-curtain Aurora Borealis Canvas fallback (zero alloc/frame, 100% seamless 2*PI phase)
                    if (auroraIntensity > 0.01f && auroraCurtainPrimaryBrush != null && auroraCurtainSecondaryBrush != null) {
                        val aPhase = auroraPhaseState.floatValue
                        val segments = 16
                        val invSeg = 1f / segments
                        for (c in 0..1) {
                            val brush = if (c == 0) auroraCurtainPrimaryBrush else auroraCurtainSecondaryBrush
                            val baseFrac = if (c == 0) 0.38f else 0.26f
                            val curtainH = height * (if (c == 0) 0.26f else 0.19f)
                            val cPhaseOff = c * 2.1f
                            val pShiftX = px * width * (if (c == 0) 0.020f else 0.012f)
                            val pShiftY = py * height * (if (c == 0) 0.014f else 0.008f)

                            auroraPath.reset()
                            for (s in 0..segments) {
                                val u = s * invSeg
                                val x = u * width
                                val centered = u - 0.5f
                                val arcY = height * (baseFrac + centered * centered * 0.12f) + pShiftY +
                                    height * (sin(u * ATMOSPHERE_TWO_PI * 1.5f + aPhase + cPhaseOff) * 0.042f +
                                        sin(u * ATMOSPHERE_TWO_PI * 3.0f - aPhase * 2f + cPhaseOff * 1.7f) * 0.016f)
                                val topY = (arcY - curtainH).coerceAtLeast(0f)
                                if (s == 0) auroraPath.moveTo(x - pShiftX, topY) else auroraPath.lineTo(x - pShiftX, topY)
                            }
                            for (s in segments downTo 0) {
                                val u = s * invSeg
                                val x = u * width
                                val centered = u - 0.5f
                                val arcY = height * (baseFrac + centered * centered * 0.12f) + pShiftY +
                                    height * (sin(u * ATMOSPHERE_TWO_PI * 1.5f + aPhase + cPhaseOff) * 0.042f +
                                        sin(u * ATMOSPHERE_TWO_PI * 3.0f - aPhase * 2f + cPhaseOff * 1.7f) * 0.016f)
                                auroraPath.lineTo(x - pShiftX, arcY)
                            }
                            auroraPath.close()
                            drawPath(
                                path = auroraPath,
                                brush = brush,
                                alpha = (auroraIntensity * (if (c == 0) 0.92f else 0.72f)).coerceIn(0f, 1f)
                            )
                        }
                    }

                    when (scene) {
                        WeatherAtmosphereScene.SUNNY_DAY -> drawCinematicSunOverlay(
                            width = width,
                            height = height,
                            elapsed = elapsed,
                            lightPos = lightPos,
                            bokehSprite = bokehSprite,
                            bokehPool = bokehPool,
                            isGoldenHour = false,
                            isLightTheme = isLightTheme,
                            horizonGlowBrush = null,
                            parallaxX = px,
                            parallaxY = py
                        )
                        WeatherAtmosphereScene.GOLDEN_HOUR -> drawCinematicSunOverlay(
                            width = width,
                            height = height,
                            elapsed = elapsed,
                            lightPos = lightPos,
                            bokehSprite = bokehSprite,
                            bokehPool = bokehPool,
                            isGoldenHour = true,
                            isLightTheme = isLightTheme,
                            horizonGlowBrush = goldenHorizonBrush,
                            parallaxX = px,
                            parallaxY = py
                        )
                        WeatherAtmosphereScene.PARTLY_CLOUDY_DAY -> drawPartlyCloudyOverlay(
                            width = width,
                            height = height,
                            elapsed = elapsed,
                            bokehSprite = bokehSprite,
                            bokehPool = bokehPool,
                            isLightTheme = isLightTheme,
                            parallaxX = px,
                            parallaxY = py
                        )
                        WeatherAtmosphereScene.OVERCAST_DAY -> drawOvercastOverlay(
                            width = width,
                            height = height,
                            elapsed = elapsed,
                            bokehSprite = bokehSprite,
                            bokehPool = bokehPool,
                            windSpeedKmh = windSpeedKmh,
                            windDirectionDegrees = windDirectionDegrees,
                            isLightTheme = isLightTheme,
                            parallaxX = px,
                            parallaxY = py
                        )
                        WeatherAtmosphereScene.MIST_FOG -> drawMistFogOverlay(
                            width = width,
                            height = height,
                            elapsed = elapsed,
                            bokehPool = bokehPool,
                            windSpeedKmh = windSpeedKmh,
                            windDirectionDegrees = windDirectionDegrees,
                            isDenseFog = isDenseFog,
                            isFreezingFog = isFreezingFog,
                            isLightTheme = isLightTheme,
                            parallaxX = px,
                            parallaxY = py
                        )
                        WeatherAtmosphereScene.RAIN_3D -> drawCinematicRainScene(
                            width = width,
                            height = height,
                            elapsed = elapsed,
                            strokes = strokes,
                            particles = particlePool,
                            glassDrops = glassDroplets,
                            horizonMistBrush = horizonMistBrush,
                            windSpeedKmh = windSpeedKmh,
                            windDirectionDegrees = windDirectionDegrees,
                            intensityTier = rainIntensityTier,
                            includeHailPellets = false,
                            isLightTheme = isLightTheme
                        )
                        WeatherAtmosphereScene.FREEZING_RAIN_HAIL -> drawCinematicRainScene(
                            width = width,
                            height = height,
                            elapsed = elapsed,
                            strokes = strokes,
                            particles = particlePool,
                            glassDrops = glassDroplets,
                            horizonMistBrush = horizonMistBrush,
                            windSpeedKmh = windSpeedKmh,
                            windDirectionDegrees = windDirectionDegrees,
                            intensityTier = rainIntensityTier.coerceAtLeast(1),
                            includeHailPellets = true,
                            isLightTheme = isLightTheme
                        )
                        WeatherAtmosphereScene.THUNDERSTORM_3D -> if (flashState != null) {
                            drawCinematicThunderstormScene(
                                width = width,
                                height = height,
                                elapsed = elapsed,
                                strokes = strokes,
                                particles = particlePool,
                                glassDrops = glassDroplets,
                                horizonMistBrush = horizonMistBrush,
                                lightningPool = lightningPool,
                                lightningPath = lightningPath,
                                flashState = flashState,
                                windSpeedKmh = windSpeedKmh,
                                windDirectionDegrees = windDirectionDegrees,
                                includeHail = isStormHail,
                                isLightTheme = isLightTheme
                            )
                        }
                        WeatherAtmosphereScene.SNOW_3D -> drawCinematicSnowScene(
                            width = width,
                            height = height,
                            elapsed = elapsed,
                            particles = particlePool,
                            snowflakeSprite = snowflakeSprite,
                            bokehSprite = bokehSprite,
                            horizonFrostBrush = horizonFrostBrush,
                            windSpeedKmh = windSpeedKmh,
                            windDirectionDegrees = windDirectionDegrees,
                            heavySnow = isHeavySnow,
                            isLightTheme = isLightTheme
                        )
                        WeatherAtmosphereScene.CLEAR_NIGHT -> if (moonGlowBrush != null && moonClipPath != null) {
                            drawCinematicNightScene(
                                width = width,
                                height = height,
                                elapsed = elapsed,
                                strokes = strokes,
                                moonCenter = moonCenter,
                                moonRadiusPx = moonRadiusPx,
                                moonGlowBrush = moonGlowBrush,
                                moonClipPath = moonClipPath,
                                moonSkyColor = skyTopColor,
                                bokehSprite = bokehSprite,
                                stars = starfield,
                                moonPhaseFraction = moonPhaseFraction,
                                isCloudyNight = false,
                                isDenseOvercastNight = false,
                                isLightTheme = isLightTheme,
                                parallaxX = px,
                                parallaxY = py
                            )
                        }
                        WeatherAtmosphereScene.CLOUDY_NIGHT -> if (moonGlowBrush != null && moonClipPath != null) {
                            drawCinematicNightScene(
                                width = width,
                                height = height,
                                elapsed = elapsed,
                                strokes = strokes,
                                moonCenter = moonCenter,
                                moonRadiusPx = moonRadiusPx,
                                moonGlowBrush = moonGlowBrush,
                                moonClipPath = moonClipPath,
                                moonSkyColor = skyTopColor,
                                bokehSprite = bokehSprite,
                                stars = starfield,
                                moonPhaseFraction = moonPhaseFraction,
                                isCloudyNight = true,
                                isDenseOvercastNight = isDenseOvercastNight,
                                isLightTheme = isLightTheme,
                                parallaxX = px,
                                parallaxY = py
                            )
                        }
                    }
                }
            }
    )
}
