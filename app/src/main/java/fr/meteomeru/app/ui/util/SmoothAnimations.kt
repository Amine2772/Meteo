package fr.meteomeru.app.ui.util

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.launch

/**
 * Shared iOS / Cupertino-inspired spring physics constants (pre-allocated once, zero GC churn).
 * Critically/softly damped springs preserve user velocity on interruptions and stay silky at 120 Hz.
 */
object IosMotion {
    /** Smooth, zero-jitter iOS pager & section glide spring. */
    val PagerSnapSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.90f,
        stiffness = 340f
    )

    /** Fluid iOS scroll/bar/needle spring (soft deceleration, zero overshoot jitter). */
    val FluidFloatSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.86f,
        stiffness = 360f
    )

    /** Snappy iOS micro-interaction spring for segmented pills, tabs, and chevrons. */
    val SnappyFloatSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.82f,
        stiffness = 460f
    )

    /** Responsive iOS press-in / press-release spring that smoothly inherits velocity. */
    val PressInSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.92f,
        stiffness = 780f
    )

    val PressReleaseSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.80f,
        stiffness = 440f
    )

    /** Smooth integer spring for Hero temperature transitions. */
    val TempIntSpring: SpringSpec<Int> = spring(
        dampingRatio = 0.90f,
        stiffness = 380f
    )

    /** Smooth color transition spring for interactive badges and borders. */
    val ColorSpring: SpringSpec<Color> = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = 420f
    )

    /** Flagship critically smooth vertical size spring for iOS-style accordions and expandable cards. */
    val AccordionSizeSpring: SpringSpec<IntSize> = spring(
        dampingRatio = 0.88f,
        stiffness = 390f
    )

    /** Snappy flagship offset spring for directional rolling numbers & headers. */
    val SlideOffsetSpring: SpringSpec<IntOffset> = spring(
        dampingRatio = 0.88f,
        stiffness = 480f
    )

    /** Top-anchored optical pivot so accordions bloom naturally downward without jitter. */
    private val TopAnchorOrigin = TransformOrigin(0.5f, 0f)

    /** Pre-allocated flagship vertical accordion enter transition (spring unfold + optical scale + fade). */
    val AccordionEnter: EnterTransition =
        fadeIn(animationSpec = tween(durationMillis = 190, easing = FastOutSlowInEasing)) +
            scaleIn(
                initialScale = 0.985f,
                transformOrigin = TopAnchorOrigin,
                animationSpec = SnappyFloatSpring
            ) +
            expandVertically(
                animationSpec = AccordionSizeSpring,
                expandFrom = Alignment.Top
            )

    /** Pre-allocated flagship vertical accordion exit transition. */
    val AccordionExit: ExitTransition =
        fadeOut(animationSpec = tween(durationMillis = 130, easing = FastOutSlowInEasing)) +
            scaleOut(
                targetScale = 0.985f,
                transformOrigin = TopAnchorOrigin,
                animationSpec = tween(durationMillis = 130)
            ) +
            shrinkVertically(
                animationSpec = AccordionSizeSpring,
                shrinkTowards = Alignment.Top
            )

    /**
     * Fresh-per-call flagship tab & panel swap transition.
     * IMPORTANT: `ContentTransform` holds mutable Snapshot state (`targetContentZIndex` + `SizeTransform`),
     * so it MUST NEVER be cached as a global singleton across multiple `AnimatedContent` instances or transitions!
     * `sizeTransform = null` prevents `AnimatedContent` measure/layout feedback loops during rapid switches.
     */
    val ContentSwapTransition: ContentTransform
        get() = ContentTransform(
            targetContentEnter = fadeIn(animationSpec = tween(durationMillis = 170, easing = FastOutSlowInEasing)),
            initialContentExit = fadeOut(animationSpec = tween(durationMillis = 110, easing = FastOutSlowInEasing)),
            sizeTransform = null
        )

    /** Fresh-per-call directional odometer transition for flagship counters (Hero temperature, scores). */
    fun rollingNumberTransition(goingUp: Boolean): ContentTransform = if (goingUp) {
        ContentTransform(
            targetContentEnter = slideInVertically(animationSpec = SlideOffsetSpring) { h -> (h * 0.42f).toInt() } +
                fadeIn(animationSpec = tween(durationMillis = 180)),
            initialContentExit = slideOutVertically(animationSpec = SlideOffsetSpring) { h -> -(h * 0.42f).toInt() } +
                fadeOut(animationSpec = tween(durationMillis = 120)),
            sizeTransform = null
        )
    } else {
        ContentTransform(
            targetContentEnter = slideInVertically(animationSpec = SlideOffsetSpring) { h -> -(h * 0.42f).toInt() } +
                fadeIn(animationSpec = tween(durationMillis = 180)),
            initialContentExit = slideOutVertically(animationSpec = SlideOffsetSpring) { h -> (h * 0.42f).toInt() } +
                fadeOut(animationSpec = tween(durationMillis = 120)),
            sizeTransform = null
        )
    }

    /** Fresh-per-call subtle header title crossfade when swiping cities (zero size-measure jank). */
    val HeaderTitleTransition: ContentTransform
        get() = ContentTransform(
            targetContentEnter = fadeIn(animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing)) +
                slideInVertically(animationSpec = SlideOffsetSpring) { h -> (h * 0.22f).toInt() },
            initialContentExit = fadeOut(animationSpec = tween(durationMillis = 110, easing = FastOutSlowInEasing)) +
                slideOutVertically(animationSpec = tween(durationMillis = 110)) { h -> -(h * 0.18f).toInt() },
            sizeTransform = SizeTransform(clip = false)
        )

    /**
     * Computes the cumulative compass angle closest to [currentAngle] for [targetDegrees] (0..359),
     * preventing ugly 350° backwards spins across the North (0° / 360°) meridian.
     */
    fun shortestCompassTargetAngle(currentAngle: Float, targetDegrees: Int): Float {
        val currentMod = ((currentAngle % 360f) + 360f) % 360f
        val targetMod = ((targetDegrees % 360) + 360) % 360
        var delta = targetMod.toFloat() - currentMod
        if (delta > 180f) delta -= 360f
        if (delta < -180f) delta += 360f
        return currentAngle + delta
    }
}

/**
 * Zero-recomposition, GPU-only one-shot diagonal specular glass highlight sweep.
 * Draws nothing when [progressProvider] is outside (0f, 1f), costing 0% CPU/GPU at rest.
 */
fun Modifier.glassSheenSweep(
    progressProvider: () -> Float,
    cornerDp: Dp,
    sheenColor: Color
): Modifier = this.drawWithCache {
    val radius = cornerDp.toPx()
    val clipRoundPath = Path().apply {
        addRoundRect(
            RoundRect(
                rect = Rect(Offset.Zero, size),
                cornerRadius = CornerRadius(radius, radius)
            )
        )
    }
    val bandWidth = (size.width * 0.44f).coerceAtLeast(1f)
    val sheenBrush = Brush.linearGradient(
        colors = listOf(Color.Transparent, sheenColor, Color.Transparent),
        start = Offset.Zero,
        end = Offset(bandWidth, size.height * 0.38f)
    )
    val bandSize = androidx.compose.ui.geometry.Size(bandWidth, size.height)

    onDrawWithContent {
        drawContent()
        val p = progressProvider()
        if (p > 0.001f && p < 0.999f) {
            val travel = size.width + bandWidth
            val offsetX = -bandWidth + travel * p
            clipPath(clipRoundPath) {
                translate(left = offsetX) {
                    drawRect(brush = sheenBrush, size = bandSize)
                }
            }
        }
    }
}

/**
 * Ultra-lightweight Compose 1.7 [IndicationNodeFactory] for iOS-like tactile spring press feedback:
 * - Zero `Modifier.composed` overhead
 * - Zero `RenderNode` / offscreen layer allocation at rest (when scale == 1f, draws directly)
 * - Zero recomposition and zero Measure/Layout passes during press/release
 * - Velocity-preserving spring on both press-in and release for 120 Hz fluidity
 */
private class BounceScaleIndication(private val pressedScale: Float) : IndicationNodeFactory {

    override fun create(interactionSource: InteractionSource): DelegatableNode {
        return BounceScaleNode(interactionSource, pressedScale)
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        return other is BounceScaleIndication && other.pressedScale == pressedScale
    }

    override fun hashCode(): Int = pressedScale.hashCode()
}

private class BounceScaleNode(
    private val interactionSource: InteractionSource,
    private val pressedScale: Float
) : Modifier.Node(), DrawModifierNode {

    private val scaleAnim = Animatable(1f)

    override fun onAttach() {
        coroutineScope.launch {
            scaleAnim.snapTo(1f)
            interactionSource.interactions
                .filterIsInstance<PressInteraction>()
                .collectLatest { interaction ->
                when (interaction) {
                    is PressInteraction.Press -> {
                        scaleAnim.animateTo(
                            targetValue = pressedScale,
                            animationSpec = IosMotion.PressInSpring
                        )
                    }
                    is PressInteraction.Release,
                    is PressInteraction.Cancel -> {
                        scaleAnim.animateTo(
                            targetValue = 1f,
                            animationSpec = IosMotion.PressReleaseSpring
                        )
                    }
                }
            }
        }
    }

    override fun ContentDrawScope.draw() {
        val s = scaleAnim.value
        if (s == 1f) {
            drawContent()
        } else {
            scale(scaleX = s, scaleY = s, pivot = center) {
                this@draw.drawContent()
            }
        }
    }
}

private val BOUNCE_94 = BounceScaleIndication(0.94f)
private val BOUNCE_95 = BounceScaleIndication(0.95f)
private val BOUNCE_96 = BounceScaleIndication(0.96f)
private val BOUNCE_DEFAULT = BounceScaleIndication(0.965f)

private fun bounceIndicationFor(pressedScale: Float): BounceScaleIndication = when (pressedScale) {
    0.94f -> BOUNCE_94
    0.95f -> BOUNCE_95
    0.96f -> BOUNCE_96
    0.965f -> BOUNCE_DEFAULT
    else -> BounceScaleIndication(pressedScale)
}

/**
 * Stateless, zero-allocation tactile spring press scale + click handler.
 * Uses Compose 1.7 `Modifier.Node` (`IndicationNodeFactory`) instead of `Modifier.composed`,
 * completely eliminating persistent `graphicsLayer` RenderNodes and state allocations per item.
 */
fun Modifier.bounceClick(
    pressedScale: Float = 0.965f,
    enabled: Boolean = true,
    role: Role? = null,
    onClick: () -> Unit
): Modifier = this.clickable(
    interactionSource = null,
    indication = bounceIndicationFor(pressedScale),
    enabled = enabled,
    role = role,
    onClick = onClick
)
