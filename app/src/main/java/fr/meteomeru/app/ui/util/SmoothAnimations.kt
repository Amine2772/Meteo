package fr.meteomeru.app.ui.util

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.flow.collectLatest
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

    /** Critically smooth vertical size spring for iOS-style accordions and expandable cards. */
    val AccordionSizeSpring: SpringSpec<IntSize> = spring(
        dampingRatio = 0.88f,
        stiffness = 390f
    )

    /** Pre-allocated iOS-like vertical accordion enter transition (interruptible spring + subtle fade). */
    val AccordionEnter: EnterTransition =
        fadeIn(animationSpec = tween(durationMillis = 200)) +
            expandVertically(
                animationSpec = AccordionSizeSpring,
                expandFrom = Alignment.Top
            )

    /** Pre-allocated iOS-like vertical accordion exit transition. */
    val AccordionExit: ExitTransition =
        fadeOut(animationSpec = tween(durationMillis = 140)) +
            shrinkVertically(
                animationSpec = AccordionSizeSpring,
                shrinkTowards = Alignment.Top
            )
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
            interactionSource.interactions.collectLatest { interaction ->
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
