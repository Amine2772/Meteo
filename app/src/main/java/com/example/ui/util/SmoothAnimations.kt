package com.example.ui.util

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.semantics.Role
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Ultra-lightweight Compose 1.7 [IndicationNodeFactory] for tactile spring press feedback:
 * - Zero `Modifier.composed` overhead
 * - Zero `RenderNode` / offscreen layer allocation at rest (when scale == 1f, draws directly)
 * - Zero recomposition and zero Measure/Layout passes during press/release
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
                            animationSpec = tween(durationMillis = 80, easing = FastOutSlowInEasing)
                        )
                    }
                    is PressInteraction.Release,
                    is PressInteraction.Cancel -> {
                        scaleAnim.animateTo(
                            targetValue = 1f,
                            animationSpec = spring(
                                dampingRatio = 0.76f,
                                stiffness = Spring.StiffnessMedium
                            )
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
