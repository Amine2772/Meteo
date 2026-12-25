package fr.meteomeru.app.ui.util

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

enum class CardWeatherSurfaceMode {
    NONE,
    RAIN_SPLASH,
    FROST_RIM,
    SNOW_CAP
}

@Immutable
data class CardWeatherSurfaceState(
    val mode: CardWeatherSurfaceMode,
    val intensity: Float,
    val windDrift: Float,
    val isDark: Boolean,
    val animationsAllowed: Boolean
)

/**
 * Pure, deterministic resolver mapping live (or Time-Travel projected) meteorological conditions
 * to a subtle physical surface treatment rendered along card top edges.
 * Safely guards against NaN and infinite numeric inputs.
 */
object CardWeatherPhysicsResolver {

    fun resolve(
        weatherCode: Int,
        precipitationMm: Double,
        temperatureC: Double,
        windSpeedKmh: Double,
        isDark: Boolean,
        animationsAllowed: Boolean
    ): CardWeatherSurfaceState {
        val safePrecip = if (precipitationMm.isFinite()) precipitationMm.coerceAtLeast(0.0) else 0.0
        val safeTemp = if (temperatureC.isFinite()) temperatureC else 15.0
        val safeWind = if (windSpeedKmh.isFinite()) windSpeedKmh.coerceAtLeast(0.0) else 0.0
        val windDrift = (safeWind / 45.0).toFloat().coerceIn(0f, 1f)

        val isSnowCode = weatherCode in 71..77 || weatherCode == 85 || weatherCode == 86
        if (isSnowCode) {
            val baseIntensity = when (weatherCode) {
                75, 86 -> 0.90f
                73, 85 -> 0.68f
                else -> 0.48f
            }
            val precipBoost = (safePrecip * 0.08).toFloat().coerceIn(0f, 0.15f)
            return CardWeatherSurfaceState(
                mode = CardWeatherSurfaceMode.SNOW_CAP,
                intensity = (baseIntensity + precipBoost).coerceIn(0.35f, 1f),
                windDrift = windDrift,
                isDark = isDark,
                animationsAllowed = animationsAllowed
            )
        }

        val isRainOrStormCode = weatherCode in 51..67 || weatherCode in 80..82 || weatherCode in 95..99
        if (safePrecip >= 0.35 || isRainOrStormCode) {
            val codeIntensity = when {
                weatherCode in 95..99 -> 0.95f
                weatherCode == 65 || weatherCode == 67 || weatherCode == 82 -> 0.85f
                weatherCode == 63 || weatherCode == 81 -> 0.68f
                weatherCode in 51..57 -> 0.42f
                isRainOrStormCode -> 0.56f
                else -> 0.38f
            }
            val precipIntensity = (safePrecip / 4.0).toFloat().coerceIn(0f, 1f)
            val intensity = maxOf(codeIntensity, precipIntensity).coerceIn(0.32f, 1f)
            return CardWeatherSurfaceState(
                mode = CardWeatherSurfaceMode.RAIN_SPLASH,
                intensity = intensity,
                windDrift = windDrift,
                isDark = isDark,
                animationsAllowed = animationsAllowed
            )
        }

        if (safeTemp <= 1.0) {
            val coldFactor = ((1.0 - safeTemp) / 8.0).toFloat().coerceIn(0.28f, 1f)
            return CardWeatherSurfaceState(
                mode = CardWeatherSurfaceMode.FROST_RIM,
                intensity = coldFactor,
                windDrift = windDrift,
                isDark = isDark,
                animationsAllowed = animationsAllowed
            )
        }

        return CardWeatherSurfaceState(
            mode = CardWeatherSurfaceMode.NONE,
            intensity = 0f,
            windDrift = 0f,
            isDark = isDark,
            animationsAllowed = animationsAllowed
        )
    }
}

val LocalCardWeatherSurfaceState = compositionLocalOf {
    CardWeatherSurfaceState(
        mode = CardWeatherSurfaceMode.NONE,
        intensity = 0f,
        windDrift = 0f,
        isDark = true,
        animationsAllowed = false
    )
}

val LocalCardWeatherPhysicsPhase = compositionLocalOf { 0f }

private val DefaultZeroPhaseState: State<Float> = object : State<Float> {
    override val value: Float = 0f
}

/**
 * Snapshot-backed animation phase holder provided via [staticCompositionLocalOf] so 120 Hz
 * rain-splash updates are read strictly inside `onDrawWithContent` with zero recompositions
 * and zero `drawWithCache` invalidations.
 */
val LocalCardWeatherPhysicsPhaseState = staticCompositionLocalOf<State<Float>> {
    DefaultZeroPhaseState
}

private const val MAX_RAIN_SPLASHES = 5
private val RAIN_SPLASH_X_FRACTIONS = floatArrayOf(0.16f, 0.34f, 0.53f, 0.71f, 0.86f)
private val RAIN_SPLASH_PHASE_OFFSETS = floatArrayOf(0.00f, 0.37f, 0.19f, 0.68f, 0.51f)
private val RAIN_SPLASH_SPEEDS = floatArrayOf(1.15f, 0.92f, 1.32f, 1.04f, 0.88f)
private val RAIN_SPLASH_SCALES = floatArrayOf(0.95f, 1.10f, 0.88f, 1.05f, 0.92f)

/**
 * Adds subtle, physically inspired weather surface treatments exclusively along the top edge
 * and upper corners of a card so content legibility is never obscured.
 *
 * - [CardWeatherSurfaceMode.NONE]: Complete no-op.
 * - [CardWeatherSurfaceMode.FROST_RIM]: Static crystalline frost rim (`drawWithCache`, 0 fps).
 * - [CardWeatherSurfaceMode.SNOW_CAP]: Soft snow drift resting on the top ridge (`drawWithCache`, 0 fps).
 * - [CardWeatherSurfaceMode.RAIN_SPLASH]: Up to 5 micro-crown bouncing droplets driven by
 *   [LocalCardWeatherPhysicsPhase] with zero per-frame allocations.
 */
fun Modifier.weatherCardPhysicsOverlay(
    cornerRadius: Dp = 24.dp
): Modifier = composed {
    val state = LocalCardWeatherSurfaceState.current
    if (state.mode == CardWeatherSurfaceMode.NONE) {
        return@composed this
    }

    when (state.mode) {
        CardWeatherSurfaceMode.NONE -> this

        CardWeatherSurfaceMode.FROST_RIM -> this.drawWithCache {
            val w = size.width
            val h = size.height
            if (w <= 4f || h <= 4f) {
                return@drawWithCache onDrawWithContent { drawContent() }
            }
            val cr = cornerRadius.toPx().coerceAtMost(minOf(w, h) * 0.45f)
            val rimThickness = (3.5.dp.toPx() + 3.dp.toPx() * state.intensity).coerceAtMost(10.dp.toPx())
            val alphaBase = if (state.isDark) 0.42f * state.intensity else 0.55f * state.intensity
            val frostColor = if (state.isDark) Color(0xFFD8F3FF) else Color(0xFFBDE8FF)
            val crystalHighlight = Color.White.copy(alpha = (alphaBase * 1.15f).coerceIn(0f, 0.72f))

            val rimStroke = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round)
            val topArcBrush = Brush.horizontalGradient(
                colorStops = arrayOf(
                    0.0f to frostColor.copy(alpha = alphaBase * 0.95f),
                    0.22f to crystalHighlight,
                    0.50f to frostColor.copy(alpha = alphaBase * 0.52f),
                    0.78f to crystalHighlight,
                    1.0f to frostColor.copy(alpha = alphaBase * 0.95f)
                )
            )
            val rimGlowBrush = Brush.verticalGradient(
                colors = listOf(
                    frostColor.copy(alpha = alphaBase * 0.42f),
                    Color.Transparent
                ),
                startY = 0f,
                endY = rimThickness * 2.1f
            )

            // Build top frost contour following the rounded top corners
            val rimPath = Path().apply {
                moveTo(1.dp.toPx(), cr * 0.88f)
                quadraticTo(cr * 0.14f, cr * 0.16f, cr, 0.9.dp.toPx())
                lineTo(w - cr, 0.9.dp.toPx())
                quadraticTo(w - cr * 0.14f, cr * 0.16f, w - 1.dp.toPx(), cr * 0.88f)
            }

            // Static crystalline facets clustered along corners and upper rim
            val facetCount = 7
            val facetCenters = Array(facetCount) { idx ->
                val x = when (idx) {
                    0 -> cr * 0.42f
                    1 -> cr * 0.78f
                    2 -> w * 0.24f
                    3 -> w * 0.50f
                    4 -> w * 0.74f
                    5 -> w - cr * 0.76f
                    else -> w - cr * 0.40f
                }
                val y = when (idx) {
                    0, 6 -> cr * 0.34f
                    1, 5 -> 2.8.dp.toPx()
                    else -> 1.8.dp.toPx() + (idx % 2) * 1.4.dp.toPx()
                }
                Offset(x, y)
            }
            val facetRadius = 2.0.dp.toPx() + 1.4.dp.toPx() * state.intensity
            val facetStroke = Stroke(width = 0.9.dp.toPx(), cap = StrokeCap.Round)

            onDrawWithContent {
                drawContent()
                drawRect(
                    brush = rimGlowBrush,
                    topLeft = Offset(cr * 0.3f, 0f),
                    size = Size((w - cr * 0.6f).coerceAtLeast(0f), rimThickness * 2.1f)
                )
                drawPath(path = rimPath, brush = topArcBrush, style = rimStroke)
                for (i in facetCenters.indices) {
                    val c = facetCenters[i]
                    val r = if (i == 0 || i == facetCenters.lastIndex) facetRadius * 1.25f else facetRadius * 0.85f
                    drawLine(
                        color = crystalHighlight,
                        start = Offset(c.x - r, c.y),
                        end = Offset(c.x + r, c.y),
                        strokeWidth = facetStroke.width,
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = crystalHighlight,
                        start = Offset(c.x, c.y - r),
                        end = Offset(c.x, c.y + r),
                        strokeWidth = facetStroke.width,
                        cap = StrokeCap.Round
                    )
                }
            }
        }

        CardWeatherSurfaceMode.SNOW_CAP -> this.drawWithCache {
            val w = size.width
            val h = size.height
            if (w <= 4f || h <= 4f) {
                return@drawWithCache onDrawWithContent { drawContent() }
            }
            val cr = cornerRadius.toPx().coerceAtMost(minOf(w, h) * 0.45f)
            val snowDepth = (4.0.dp.toPx() + 4.2.dp.toPx() * state.intensity).coerceAtMost(10.5.dp.toPx())
            val startX = cr * 0.45f
            val endX = (w - cr * 0.45f).coerceAtLeast(startX + 1f)
            val span = endX - startX
            val driftBias = (state.windDrift - 0.3f) * 1.6.dp.toPx()

            val snowPath = Path().apply {
                moveTo(startX, snowDepth * 0.45f)
                cubicTo(
                    startX + span * 0.10f, -0.5.dp.toPx(),
                    startX + span * 0.22f, -1.0.dp.toPx(),
                    startX + span * 0.36f, 0.2.dp.toPx()
                )
                cubicTo(
                    startX + span * 0.50f, -1.2.dp.toPx(),
                    startX + span * 0.66f, 0.6.dp.toPx(),
                    startX + span * 0.80f, -0.6.dp.toPx()
                )
                cubicTo(
                    startX + span * 0.90f, -0.9.dp.toPx(),
                    startX + span * 0.96f, 0.2.dp.toPx(),
                    endX, snowDepth * 0.52f
                )
                // Soft scalloped underside
                cubicTo(
                    startX + span * 0.84f + driftBias, snowDepth * 0.95f,
                    startX + span * 0.68f, snowDepth * 0.56f,
                    startX + span * 0.52f + driftBias, snowDepth * 1.02f
                )
                cubicTo(
                    startX + span * 0.36f, snowDepth * 0.60f,
                    startX + span * 0.20f + driftBias, snowDepth * 0.92f,
                    startX, snowDepth * 0.45f
                )
                close()
            }

            val topSnowAlpha = if (state.isDark) 0.78f * state.intensity + 0.16f else 0.92f
            val bottomSnowAlpha = if (state.isDark) 0.36f * state.intensity else 0.54f
            val snowBrush = Brush.verticalGradient(
                colors = listOf(
                    Color.White.copy(alpha = topSnowAlpha.coerceIn(0f, 0.95f)),
                    (if (state.isDark) Color(0xFFDCEEFF) else Color(0xFFEAF4FF)).copy(alpha = bottomSnowAlpha.coerceIn(0f, 0.82f))
                ),
                startY = -1.2.dp.toPx(),
                endY = snowDepth * 1.05f
            )
            val outlineColor = if (state.isDark) {
                Color(0xFF9AC8EC).copy(alpha = 0.26f)
            } else {
                Color(0xFF7FA9C9).copy(alpha = 0.34f)
            }
            val outlineStroke = Stroke(width = 0.75.dp.toPx(), cap = StrokeCap.Round)

            val sparkles = arrayOf(
                Offset(startX + span * 0.18f, snowDepth * 0.30f),
                Offset(startX + span * 0.47f, snowDepth * 0.26f),
                Offset(startX + span * 0.73f, snowDepth * 0.34f),
                Offset(startX + span * 0.88f, snowDepth * 0.28f)
            )
            val sparkleR = 1.05.dp.toPx()

            onDrawWithContent {
                drawContent()
                drawPath(path = snowPath, brush = snowBrush)
                drawPath(path = snowPath, color = outlineColor, style = outlineStroke)
                for (pt in sparkles) {
                    drawCircle(
                        color = Color.White.copy(alpha = 0.82f),
                        radius = sparkleR,
                        center = pt
                    )
                }
            }
        }

        CardWeatherSurfaceMode.RAIN_SPLASH -> {
            val phaseState = LocalCardWeatherPhysicsPhaseState.current
            this.drawWithCache {
                val w = size.width
                val h = size.height
                if (w <= 4f || h <= 4f) {
                    return@drawWithCache onDrawWithContent { drawContent() }
                }
                val cr = cornerRadius.toPx().coerceAtMost(minOf(w, h) * 0.45f)
                val activeCount = when {
                    state.intensity >= 0.80f -> 5
                    state.intensity >= 0.60f -> 4
                    state.intensity >= 0.42f -> 3
                    else -> 2
                }.coerceAtMost(MAX_RAIN_SPLASHES)

                val baseColor = if (state.isDark) Color(0xFFBDE6FF) else Color(0xFF38BDF8)
                val sheenBrush = Brush.horizontalGradient(
                    colorStops = arrayOf(
                        0.0f to Color.Transparent,
                        0.25f to baseColor.copy(alpha = if (state.isDark) 0.20f * state.intensity else 0.16f * state.intensity),
                        0.50f to Color.White.copy(alpha = if (state.isDark) 0.26f * state.intensity else 0.30f * state.intensity),
                        0.75f to baseColor.copy(alpha = if (state.isDark) 0.20f * state.intensity else 0.16f * state.intensity),
                        1.0f to Color.Transparent
                    )
                )
                val maxHeightPx = (6.0.dp.toPx() + 5.0.dp.toPx() * state.intensity).coerceAtMost(12.dp.toPx())
                val dropletBaseR = 1.15.dp.toPx()
                val ringStrokeW = 1.05.dp.toPx()
                val usableStartX = cr * 0.7f
                val usableWidth = (w - cr * 1.4f).coerceAtLeast(1f)
                val edgeY = 1.2.dp.toPx()
                val windShiftPx = state.windDrift * 4.2.dp.toPx()

                onDrawWithContent {
                    drawContent()
                    // Faint wet specular sheen along the top rim
                    drawRect(
                        brush = sheenBrush,
                        topLeft = Offset(usableStartX, 0f),
                        size = Size(usableWidth, 2.2.dp.toPx())
                    )

                    val effectivePhase = if (state.animationsAllowed) phaseState.value else 0.22f
                    for (i in 0 until activeCount) {
                        val cycle = (effectivePhase * RAIN_SPLASH_SPEEDS[i] + RAIN_SPLASH_PHASE_OFFSETS[i]) % 1f
                        if (cycle < 0f || cycle > 0.72f) continue

                        val t = cycle / 0.72f // 0 -> impact, 1 -> faded
                        val fade = (1f - t) * (1f - t)
                        val alpha = (fade * (if (state.isDark) 0.72f else 0.60f) * state.intensity).coerceIn(0f, 0.85f)
                        if (alpha < 0.03f) continue

                        val anchorX = usableStartX + usableWidth * RAIN_SPLASH_X_FRACTIONS[i]
                        val scale = RAIN_SPLASH_SCALES[i] * (0.75f + 0.35f * state.intensity)

                        drawRainCrownSplash(
                            anchorX = anchorX,
                            edgeY = edgeY,
                            t = t,
                            scale = scale,
                            maxHeightPx = maxHeightPx,
                            dropletBaseR = dropletBaseR,
                            ringStrokeW = ringStrokeW,
                            windShiftPx = windShiftPx,
                            color = baseColor.copy(alpha = alpha),
                            highlight = Color.White.copy(alpha = (alpha * 1.15f).coerceIn(0f, 0.9f))
                        )
                    }
                }
            }
        }
    }
}

private fun DrawScope.drawRainCrownSplash(
    anchorX: Float,
    edgeY: Float,
    t: Float,
    scale: Float,
    maxHeightPx: Float,
    dropletBaseR: Float,
    ringStrokeW: Float,
    windShiftPx: Float,
    color: Color,
    highlight: Color
) {
    // Expanding horizontal impact ellipse rendered as crisp hairline arc
    val rippleHalfW = (2.5f + 11f * t) * scale
    drawLine(
        color = color,
        start = Offset(anchorX - rippleHalfW, edgeY),
        end = Offset(anchorX + rippleHalfW, edgeY),
        strokeWidth = ringStrokeW,
        cap = StrokeCap.Round
    )

    // Parabolic bounce arc for 3 micro-droplets forming a crown above the top ridge
    val arc = sin(t * PI).toFloat().coerceAtLeast(0f)
    val peakY = edgeY - maxHeightPx * arc * scale
    val spreadX = (1.6f + 6.8f * t) * scale
    val r = (dropletBaseR * (1f - 0.35f * t) * scale).coerceAtLeast(0.6f)

    // Center bead
    drawCircle(
        color = highlight,
        radius = r * 1.05f,
        center = Offset(anchorX + windShiftPx * 0.3f * t, peakY)
    )
    // Left angled crown droplet
    drawCircle(
        color = color,
        radius = r * 0.85f,
        center = Offset(anchorX - spreadX + windShiftPx * 0.55f * t, edgeY - maxHeightPx * 0.72f * arc * scale)
    )
    // Right angled crown droplet
    drawCircle(
        color = color,
        radius = r * 0.82f,
        center = Offset(anchorX + spreadX + abs(windShiftPx) * 0.75f * t, edgeY - maxHeightPx * 0.68f * arc * scale)
    )
}
