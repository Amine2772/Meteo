package fr.meteomeru.app.ui.util

import android.graphics.RenderEffect
import android.graphics.Shader
import android.os.Build
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.RenderEffect as ComposeRenderEffect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidatePlacement
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.round

private val IS_ROBOLECTRIC: Boolean by lazy(LazyThreadSafetyMode.NONE) {
    Build.FINGERPRINT.equals("robolectric", ignoreCase = true)
}

/**
 * Pure, JVM-testable math for spatial modal morphing from a source card or button.
 */
object SpatialMorphMath {
    private const val MIN_PIVOT = 0.08f
    private const val MAX_PIVOT = 0.92f

    /**
     * Computes a clamped [TransformOrigin] corresponding to the center of [sourceBoundsPx]
     * inside a container of size [containerSizePx].
     *
     * Falls back to [TransformOrigin.Center] if bounds are null, container dimensions are
     * non-positive, or any coordinate is non-finite.
     */
    fun computeTransformOrigin(
        sourceBoundsPx: Rect?,
        containerSizePx: IntSize
    ): TransformOrigin {
        if (sourceBoundsPx == null) return TransformOrigin.Center
        if (containerSizePx.width <= 0 || containerSizePx.height <= 0) return TransformOrigin.Center

        val center = sourceBoundsPx.center
        if (!center.x.isFinite() || !center.y.isFinite()) return TransformOrigin.Center

        val pivotX = (center.x / containerSizePx.width.toFloat()).coerceIn(MIN_PIVOT, MAX_PIVOT)
        val pivotY = (center.y / containerSizePx.height.toFloat()).coerceIn(MIN_PIVOT, MAX_PIVOT)
        return TransformOrigin(pivotFractionX = pivotX, pivotFractionY = pivotY)
    }
}

/**
 * Hardware-accelerated dynamic sky backdrop blur for the atmosphere layer only (API 31+).
 *
 * - Strictly no-op on API 24–30, Robolectric, when [enabled] is false, or when [blurRadiusDp] <= 0.dp.
 * - Uses [Shader.TileMode.CLAMP] to avoid dark or transparent border bleeding.
 * - Wrapped in [runCatching] for resilience against GPU driver quirks.
 * - Zero per-frame allocation: caches the [ComposeRenderEffect] in a [Modifier.Node] and only
 *   rebuilds when the quantized pixel radius changes.
 */
fun Modifier.dynamicSkyBackdropBlur(
    blurRadiusDp: Dp,
    enabled: Boolean
): Modifier {
    if (!enabled || blurRadiusDp <= 0.dp || Build.VERSION.SDK_INT < Build.VERSION_CODES.S || IS_ROBOLECTRIC) {
        return this
    }
    return this.then(
        DynamicSkyBackdropBlurElement(
            blurRadiusDp = blurRadiusDp,
            blurRadiusProvider = null,
            enabled = enabled
        )
    )
}

/**
 * Deferred overload of [dynamicSkyBackdropBlur] that reads [blurRadiusProvider] inside
 * `placeWithLayer` so animated blur transitions trigger zero recompositions and zero re-measures.
 */
fun Modifier.dynamicSkyBackdropBlur(
    blurRadiusProvider: () -> Dp,
    enabled: Boolean
): Modifier {
    if (!enabled || Build.VERSION.SDK_INT < Build.VERSION_CODES.S || IS_ROBOLECTRIC) {
        return this
    }
    return this.then(
        DynamicSkyBackdropBlurElement(
            blurRadiusDp = Dp.Unspecified,
            blurRadiusProvider = blurRadiusProvider,
            enabled = enabled
        )
    )
}

private data class DynamicSkyBackdropBlurElement(
    val blurRadiusDp: Dp,
    val blurRadiusProvider: (() -> Dp)?,
    val enabled: Boolean
) : ModifierNodeElement<DynamicSkyBackdropBlurNode>() {
    override fun create(): DynamicSkyBackdropBlurNode = DynamicSkyBackdropBlurNode(
        blurRadiusDp = blurRadiusDp,
        blurRadiusProvider = blurRadiusProvider,
        enabled = enabled
    )

    override fun update(node: DynamicSkyBackdropBlurNode) {
        node.updateConfig(
            blurRadiusDp = blurRadiusDp,
            blurRadiusProvider = blurRadiusProvider,
            enabled = enabled
        )
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "dynamicSkyBackdropBlur"
        properties["blurRadiusDp"] = blurRadiusDp
        properties["enabled"] = enabled
    }
}

private class DynamicSkyBackdropBlurNode(
    private var blurRadiusDp: Dp,
    private var blurRadiusProvider: (() -> Dp)?,
    private var enabled: Boolean
) : Modifier.Node(), LayoutModifierNode {

    private var cachedRadiusPx: Float = -1f
    private var cachedEffect: ComposeRenderEffect? = null

    override fun onDetach() {
        cachedEffect = null
        cachedRadiusPx = -1f
    }

    override fun onReset() {
        cachedEffect = null
        cachedRadiusPx = -1f
    }

    fun updateConfig(
        blurRadiusDp: Dp,
        blurRadiusProvider: (() -> Dp)?,
        enabled: Boolean
    ) {
        if (this.blurRadiusDp != blurRadiusDp ||
            this.blurRadiusProvider !== blurRadiusProvider ||
            this.enabled != enabled
        ) {
            this.blurRadiusDp = blurRadiusDp
            this.blurRadiusProvider = blurRadiusProvider
            this.enabled = enabled
            invalidatePlacement()
        }
    }

    private fun resolveEffect(rawRadiusPx: Float): ComposeRenderEffect? {
        if (!enabled || rawRadiusPx <= 0.5f || Build.VERSION.SDK_INT < Build.VERSION_CODES.S || IS_ROBOLECTRIC) {
            return null
        }
        // Quantize to 0.5px steps so animated blur radius transitions avoid churning RenderEffect instances.
        val quantized = round(rawRadiusPx * 2f) * 0.5f
        if (quantized == cachedRadiusPx) {
            return cachedEffect
        }
        cachedRadiusPx = quantized
        cachedEffect = if (quantized <= 0.5f) {
            null
        } else {
            runCatching {
                RenderEffect.createBlurEffect(
                    quantized,
                    quantized,
                    Shader.TileMode.CLAMP
                ).asComposeRenderEffect()
            }.getOrNull()
        }
        return cachedEffect
    }

    override fun MeasureScope.measure(
        measurable: Measurable,
        constraints: Constraints
    ): MeasureResult {
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, placeable.height) {
            placeable.placeWithLayer(0, 0) {
                val dp = blurRadiusProvider?.invoke() ?: blurRadiusDp
                renderEffect = if (enabled && dp > 0.dp) {
                    resolveEffect(dp.toPx())
                } else {
                    null
                }
            }
        }
    }
}
