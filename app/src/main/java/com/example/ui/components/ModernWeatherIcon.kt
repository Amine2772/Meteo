package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalExtendedColors
import com.example.ui.util.WeatherFormatters
import kotlin.math.PI
import kotlin.math.sin

/**
 * Premium "Glass & Atmospheric Depth" Weather Icon.
 * - Compact (<= 34 dp): ALWAYS short-circuits to pure static rendering (zero Animatable / zero graphicsLayer).
 * - Hero (>= 56 dp): layered atmospheric depth with lifecycle-aware & swipe-safe ambient micro-motion.
 * - Zero `rememberInfiniteTransition` mount/unmount mid-swipe: when [freezeMotion] is true, the
 *   composable structure stays identical and the phase simply freezes in place with 0 allocations.
 * - Accessible: attaches French TalkBack semantics automatically.
 */
@Composable
fun ModernWeatherIcon(
    weatherCode: Int,
    isDay: Boolean = true,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    animated: Boolean = true,
    freezeMotion: Boolean = false
) {
    val isDark = LocalExtendedColors.current.isDark
    val isCompact = size <= 34.dp
    val shouldAnimateHero = animated && size >= 56.dp
    val weatherDescription = remember(weatherCode, isDay) {
        WeatherFormatters.getWeatherDescription(weatherCode, isDay)
    }

    // Short-circuit compact icons (<= 34 dp) straight to static drawWithCache — zero Animatable/graphicsLayer overhead!
    if (!animated || isCompact) {
        Spacer(
            modifier = modifier
                .size(size)
                .semantics { contentDescription = weatherDescription }
                .drawWithCache {
                    val scene = buildCachedWeatherScene(
                        w = this.size.width,
                        h = this.size.height,
                        weatherCode = weatherCode,
                        isDay = isDay,
                        isDark = isDark,
                        isCompact = isCompact
                    )
                    onDrawBehind {
                        drawCachedWeatherScene(scene, cloudOffsetY = 0f, celestialScale = 1f, precipShiftY = 0f)
                    }
                }
        )
    } else {
        AnimatedModernWeatherIcon(
            weatherCode = weatherCode,
            isDay = isDay,
            isDark = isDark,
            weatherDescription = weatherDescription,
            enableSubtleMotion = shouldAnimateHero,
            freezeMotion = freezeMotion,
            modifier = modifier,
            size = size
        )
    }
}

@Composable
private fun AnimatedModernWeatherIcon(
    weatherCode: Int,
    isDay: Boolean,
    isDark: Boolean,
    weatherDescription: String,
    enableSubtleMotion: Boolean,
    freezeMotion: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp
) {
    val entranceProgress = remember { Animatable(1f) }
    val lastWeatherKey = remember { mutableIntStateOf((weatherCode shl 1) or (if (isDay) 1 else 0)) }
    val currentKey = (weatherCode shl 1) or (if (isDay) 1 else 0)

    LaunchedEffect(currentKey) {
        if (lastWeatherKey.intValue != currentKey) {
            lastWeatherKey.intValue = currentKey
            entranceProgress.snapTo(0f)
            entranceProgress.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = 0.76f,
                    stiffness = Spring.StiffnessMediumLow
                )
            )
        }
    }

    // LTPO & battery-aware motion gate: pauses smoothly without tearing down the composable tree
    val isMotionAllowed = com.example.ui.util.rememberAreAnimationsAllowed()
    val clockRadiansState = remember { mutableFloatStateOf(0f) }
    val phaseState = remember { mutableFloatStateOf(0f) }

    LaunchedEffect(enableSubtleMotion, isMotionAllowed, freezeMotion) {
        if (!enableSubtleMotion || !isMotionAllowed || freezeMotion) return@LaunchedEffect
        var lastFrameNanos = 0L
        val omega = (2.0 * PI / 8.4).toFloat() // 8.4s full breath cycle (matches 4.2s reverse tween)
        while (true) {
            withFrameNanos { frameNanos ->
                if (lastFrameNanos != 0L) {
                    val dtSec = ((frameNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0f, 0.064f)
                    val nextRad = (clockRadiansState.floatValue + dtSec * omega) % (2f * PI.toFloat())
                    clockRadiansState.floatValue = nextRad
                    phaseState.floatValue = sin(nextRad)
                }
                lastFrameNanos = frameNanos
            }
        }
    }

    Spacer(
        modifier = modifier
            .size(size)
            .semantics { contentDescription = weatherDescription }
            .graphicsLayer {
                val p = entranceProgress.value
                if (p < 0.999f) {
                    val s = 0.88f + 0.12f * p
                    scaleX = s
                    scaleY = s
                    alpha = (0.35f + 0.65f * p).coerceIn(0f, 1f)
                }
            }
            .drawWithCache {
                val scene = buildCachedWeatherScene(
                    w = this.size.width,
                    h = this.size.height,
                    weatherCode = weatherCode,
                    isDay = isDay,
                    isDark = isDark,
                    isCompact = false
                )
                val maxCloudDrift = this.size.height * 0.018f
                val maxPrecipDrift = this.size.height * 0.022f

                onDrawBehind {
                    val phase = if (enableSubtleMotion) phaseState.floatValue else 0f
                    drawCachedWeatherScene(
                        scene = scene,
                        cloudOffsetY = phase * maxCloudDrift,
                        celestialScale = 1f + phase * 0.025f,
                        precipShiftY = -phase * maxPrecipDrift
                    )
                }
            }
    )
}
