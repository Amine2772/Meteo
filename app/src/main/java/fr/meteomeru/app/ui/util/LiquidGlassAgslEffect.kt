package fr.meteomeru.app.ui.util

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RenderEffect as ComposeRenderEffect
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
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Pure optical parameters driving the AGSL Liquid Glass lens shader.
 */
@Immutable
data class LiquidGlassOpticalParams(
    val refractionStrength: Float,
    val chromaticAberrationPx: Float,
    val bevelPx: Float
)

/**
 * Pure, unit-testable math computing optical lens refraction, subtle RGB chromatic dispersion,
 * and curved bevel thickness from interaction lift, horizontal drag velocity, and theme polarity.
 */
object LiquidGlassOpticalMath {

    /**
     * Returns true when the lens is at rest so the AGSL RenderEffect can be short-circuited
     * (`renderEffect = null`) for zero GPU overhead at 120 Hz / LTPO idle.
     */
    fun isLensIdle(lift: Float, velocitySlotsPerSec: Float): Boolean {
        val safeLift = if (lift.isFinite()) lift.coerceIn(0f, 1f) else 0f
        val safeVel = if (velocitySlotsPerSec.isFinite()) abs(velocitySlotsPerSec) else 0f
        return safeLift < 0.01f && safeVel < 0.05f
    }

    fun compute(
        lift: Float,
        velocitySlotsPerSec: Float,
        isDark: Boolean
    ): LiquidGlassOpticalParams {
        val safeLift = if (lift.isFinite()) lift.coerceIn(0f, 1f) else 0f
        val safeVel = if (velocitySlotsPerSec.isFinite()) abs(velocitySlotsPerSec).coerceIn(0f, 10f) else 0f
        val velFactor = (safeVel / 6f).coerceIn(0f, 1f)

        val baseRefraction = if (isDark) 0.48f else 0.38f
        val refractionStrength = (baseRefraction + safeLift * 0.42f + velFactor * 0.24f)
            .coerceIn(0f, 1.25f)

        val baseChromatic = if (isDark) 0.95f else 0.68f
        val chromaticAberrationPx = (baseChromatic + safeLift * 1.15f + velFactor * 0.90f)
            .coerceIn(0f, 3.2f)

        val baseBevel = if (isDark) 14f else 12f
        val bevelPx = (baseBevel + safeLift * 8f + velFactor * 3f)
            .coerceIn(6f, 28f)

        return LiquidGlassOpticalParams(
            refractionStrength = refractionStrength,
            chromaticAberrationPx = chromaticAberrationPx,
            bevelPx = bevelPx
        )
    }
}

/**
 * AGSL RuntimeShader (API 33+) implementing an iOS 26 Liquid Glass convex lens over a rounded
 * capsule using an exact `sdRoundedBox` signed distance field:
 * - Outside the capsule: passes `composable.eval(fragCoord)` untouched.
 * - Inside the capsule: applies convex lens refraction along the SDF normal, subtle RGB chromatic
 *   dispersion on curved edges, and a directional curved Fresnel sheen (zero flat white bar).
 */
const val LIQUID_GLASS_LENS_AGSL: String = """
uniform shader composable;
uniform float2 resolution;
uniform float4 lensRect;
uniform float cornerRadius;
uniform float refractionStrength;
uniform float chromaticPx;
uniform float lift;
uniform float isDark;

float sdRoundedBox(float2 p, float2 b, float r) {
    float2 q = abs(p) - b + float2(r);
    return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;
}

half4 main(float2 fragCoord) {
    half4 base = composable.eval(fragCoord);
    if (lensRect.z <= 1.0 || lensRect.w <= 1.0) {
        return base;
    }

    float2 halfSize = lensRect.zw * 0.5;
    float2 center = lensRect.xy + halfSize;
    float r = clamp(cornerRadius, 0.0, min(halfSize.x, halfSize.y));
    float2 p = fragCoord - center;

    float d = sdRoundedBox(p, halfSize, r);
    if (d > 0.0) {
        return base;
    }

    // Exact surface normal from SDF central finite differences
    float e = 1.0;
    float2 grad = float2(
        sdRoundedBox(p + float2(e, 0.0), halfSize, r) - sdRoundedBox(p - float2(e, 0.0), halfSize, r),
        sdRoundedBox(p + float2(0.0, e), halfSize, r) - sdRoundedBox(p - float2(0.0, e), halfSize, r)
    );
    float gradLen = max(length(grad), 0.0001);
    float2 normal = grad / gradLen;

    // Convex meniscus curvature strongest along the rounded bevel edge
    float distInside = -d;
    float bevel = max(min(halfSize.x, halfSize.y) * 0.68, 6.0);
    float t = clamp(1.0 - distInside / bevel, 0.0, 1.0);
    float lensCurve = t * t * (3.0 - 2.0 * t);

    float safeLift = clamp(lift, 0.0, 1.0);
    float maxDisp = (7.5 + 11.0 * safeLift) * refractionStrength;
    float2 refractOffset = -normal * (lensCurve * maxDisp);

    // Subtle RGB chromatic dispersion concentrated on the curved edge
    float disp = chromaticPx * lensCurve * (0.65 + 0.55 * safeLift);
    float2 maxCoord = max(resolution - float2(0.5), float2(0.5));
    float2 uvR = clamp(fragCoord + refractOffset - normal * disp, float2(0.5), maxCoord);
    float2 uvG = clamp(fragCoord + refractOffset, float2(0.5), maxCoord);
    float2 uvB = clamp(fragCoord + refractOffset + normal * disp, float2(0.5), maxCoord);

    half4 colR = composable.eval(uvR);
    half4 colG = composable.eval(uvG);
    half4 colB = composable.eval(uvB);
    half3 refracted = half3(colR.r, colG.g, colB.b);
    half alpha = colG.a;

    // Curved directional Fresnel specular rim + subtle opposite caustic bounce (no flat white bar)
    float2 lightDir = normalize(float2(-0.35, -0.94));
    float fresnel = pow(max(t, 0.0001), 2.8);
    float specKey = pow(max(dot(normal, lightDir), 0.0001), 3.0) * fresnel;
    float specBounce = pow(max(dot(normal, -lightDir), 0.0001), 4.0) * fresnel * 0.45;
    float themeGain = mix(0.36, 0.54, clamp(isDark, 0.0, 1.0));
    float sheen = (specKey * themeGain + specBounce * themeGain * 0.65) * (0.65 + 0.35 * safeLift);

    half edgeMask = half(smoothstep(0.0, 1.25, distInside));
    half3 outRgb = mix(base.rgb, refracted + half3(sheen) * alpha, edgeMask);
    half outA = mix(base.a, alpha, edgeMask);
    return half4(clamp(outRgb, half3(0.0), half3(outA)), outA);
}
"""

/**
 * Applies the real-time AGSL Liquid Glass optical lens refraction effect on Android 13+ (API 33+).
 *
 * Gracefully degrades to a no-op on API 24–32, when [animationsAllowed] is false, or on
 * software/Robolectric renderers that cannot compile [RuntimeShader].
 */
fun Modifier.liquidGlassOpticalLens(
    lensRect: () -> LiquidLensRect,
    cornerRadius: Dp,
    lift: () -> Float,
    velocitySlotsPerSec: () -> Float,
    isDark: Boolean,
    animationsAllowed: Boolean
): Modifier {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || !animationsAllowed) {
        return this
    }
    return this then LiquidGlassOpticalLensElement(
        lensRect = lensRect,
        cornerRadius = cornerRadius,
        lift = lift,
        velocitySlotsPerSec = velocitySlotsPerSec,
        isDark = isDark,
        animationsAllowed = animationsAllowed
    )
}

private data class LiquidGlassOpticalLensElement(
    val lensRect: () -> LiquidLensRect,
    val cornerRadius: Dp,
    val lift: () -> Float,
    val velocitySlotsPerSec: () -> Float,
    val isDark: Boolean,
    val animationsAllowed: Boolean
) : ModifierNodeElement<LiquidGlassOpticalLensNode>() {

    override fun create(): LiquidGlassOpticalLensNode = LiquidGlassOpticalLensNode(
        lensRect = lensRect,
        cornerRadius = cornerRadius,
        lift = lift,
        velocitySlotsPerSec = velocitySlotsPerSec,
        isDark = isDark,
        animationsAllowed = animationsAllowed
    )

    override fun update(node: LiquidGlassOpticalLensNode) {
        val changed = node.cornerRadius != cornerRadius ||
            node.isDark != isDark ||
            node.animationsAllowed != animationsAllowed ||
            node.lensRect !== lensRect ||
            node.lift !== lift ||
            node.velocitySlotsPerSec !== velocitySlotsPerSec
        node.lensRect = lensRect
        node.cornerRadius = cornerRadius
        node.lift = lift
        node.velocitySlotsPerSec = velocitySlotsPerSec
        node.isDark = isDark
        node.animationsAllowed = animationsAllowed
        if (changed) {
            node.invalidatePlacement()
        }
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "liquidGlassOpticalLens"
        properties["cornerRadius"] = cornerRadius
        properties["isDark"] = isDark
        properties["animationsAllowed"] = animationsAllowed
    }
}

private class LiquidGlassOpticalLensNode(
    var lensRect: () -> LiquidLensRect,
    var cornerRadius: Dp,
    var lift: () -> Float,
    var velocitySlotsPerSec: () -> Float,
    var isDark: Boolean,
    var animationsAllowed: Boolean
) : Modifier.Node(), LayoutModifierNode {

    private var shaderAttempted: Boolean = false
    private var shader: RuntimeShader? = null
    private val effectCache = LiquidGlassEffectCache()

    override fun onDetach() {
        effectCache.clear()
        shader = null
        shaderAttempted = false
    }

    override fun onReset() {
        effectCache.clear()
        shader = null
        shaderAttempted = false
    }

    private fun getOrCreateShader(): RuntimeShader? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
        if (!shaderAttempted) {
            shaderAttempted = true
            shader = runCatching { RuntimeShader(LIQUID_GLASS_LENS_AGSL) }.getOrNull()
        }
        return shader
    }

    override fun MeasureScope.measure(
        measurable: Measurable,
        constraints: Constraints
    ): MeasureResult {
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, placeable.height) {
            placeable.placeWithLayer(0, 0) {
                // Always read Snapshot-backed providers before any early return so Compose
                // stays subscribed from Frame 1 onward (including when barSize is initially 0).
                val rect = lensRect()
                val rawLift = lift()
                val rawVelocity = velocitySlotsPerSec()
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || !animationsAllowed) {
                    renderEffect = null
                    return@placeWithLayer
                }
                if (!size.width.isFinite() || !size.height.isFinite() || size.width <= 1f || size.height <= 1f) {
                    renderEffect = null
                    return@placeWithLayer
                }
                if (!rect.left.isFinite() || !rect.top.isFinite() || !rect.width.isFinite() || !rect.height.isFinite() ||
                    rect.width <= 1f || rect.height <= 1f
                ) {
                    renderEffect = null
                    return@placeWithLayer
                }
                val safeLift = if (rawLift.isFinite()) rawLift.coerceIn(0f, 1f) else 0f
                val safeVelocity = if (rawVelocity.isFinite()) rawVelocity else 0f
                if (LiquidGlassOpticalMath.isLensIdle(safeLift, safeVelocity)) {
                    renderEffect = null
                    return@placeWithLayer
                }
                val activeShader = getOrCreateShader()
                if (activeShader == null) {
                    renderEffect = null
                    return@placeWithLayer
                }
                val optical = LiquidGlassOpticalMath.compute(
                    lift = safeLift,
                    velocitySlotsPerSec = safeVelocity,
                    isDark = isDark
                )
                val radiusPx = (cornerRadius.toPx() + 3.dp.toPx() * safeLift)
                    .coerceIn(0f, minOf(rect.width, rect.height) * 0.5f)
                if (!radiusPx.isFinite()) {
                    renderEffect = null
                    return@placeWithLayer
                }
                renderEffect = effectCache.getOrCreate(
                    shader = activeShader,
                    width = size.width,
                    height = size.height,
                    rect = rect,
                    cornerRadiusPx = radiusPx,
                    optical = optical,
                    lift = safeLift,
                    isDark = isDark
                )
            }
        }
    }
}

/**
 * Quantized cache for AGSL [ComposeRenderEffect] to avoid reallocating shader effects
 * on every 120 Hz draw invalidation when inputs move by sub-pixel amounts.
 */
private class LiquidGlassEffectCache {
    private var lastKey: Long = Long.MIN_VALUE
    private var lastWidthQ: Int = -1
    private var lastHeightQ: Int = -1
    private var lastLeftQ: Int = Int.MIN_VALUE
    private var lastTopQ: Int = Int.MIN_VALUE
    private var lastRectWQ: Int = -1
    private var lastRectHQ: Int = -1
    private var lastEffect: ComposeRenderEffect? = null

    fun clear() {
        lastKey = Long.MIN_VALUE
        lastWidthQ = -1
        lastHeightQ = -1
        lastLeftQ = Int.MIN_VALUE
        lastTopQ = Int.MIN_VALUE
        lastRectWQ = -1
        lastRectHQ = -1
        lastEffect = null
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun getOrCreate(
        shader: RuntimeShader,
        width: Float,
        height: Float,
        rect: LiquidLensRect,
        cornerRadiusPx: Float,
        optical: LiquidGlassOpticalParams,
        lift: Float,
        isDark: Boolean
    ): ComposeRenderEffect? {
        if (!width.isFinite() || !height.isFinite() ||
            !rect.left.isFinite() || !rect.top.isFinite() ||
            !rect.width.isFinite() || !rect.height.isFinite() ||
            !cornerRadiusPx.isFinite() || !lift.isFinite() ||
            !optical.refractionStrength.isFinite() || !optical.chromaticAberrationPx.isFinite()
        ) {
            return null
        }
        val wQ = width.roundToInt()
        val hQ = height.roundToInt()
        val lQ = (rect.left * 2f).roundToInt()
        val tQ = (rect.top * 2f).roundToInt()
        val rwQ = (rect.width * 2f).roundToInt()
        val rhQ = (rect.height * 2f).roundToInt()
        val crQ = (cornerRadiusPx * 2f).roundToInt().coerceIn(0, 0x3FF)
        val liftQ = (lift * 50f).roundToInt().coerceIn(0, 50)
        val refQ = (optical.refractionStrength * 50f).roundToInt().coerceIn(0, 127)
        val chrQ = (optical.chromaticAberrationPx * 20f).roundToInt().coerceIn(0, 127)
        val darkBit = if (isDark) 1L else 0L
        val key = darkBit or
            (liftQ.toLong() shl 1) or
            (refQ.toLong() shl 8) or
            (chrQ.toLong() shl 16) or
            (crQ.toLong() shl 24)

        val cached = lastEffect
        if (cached != null &&
            key == lastKey &&
            wQ == lastWidthQ &&
            hQ == lastHeightQ &&
            lQ == lastLeftQ &&
            tQ == lastTopQ &&
            rwQ == lastRectWQ &&
            rhQ == lastRectHQ
        ) {
            return cached
        }

        val created = createLiquidGlassRenderEffect(
            shader = shader,
            width = width,
            height = height,
            rect = rect,
            cornerRadiusPx = cornerRadiusPx,
            optical = optical,
            lift = lift,
            isDark = isDark
        )
        lastKey = key
        lastWidthQ = wQ
        lastHeightQ = hQ
        lastLeftQ = lQ
        lastTopQ = tQ
        lastRectWQ = rwQ
        lastRectHQ = rhQ
        lastEffect = created
        return created
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun createLiquidGlassRenderEffect(
    shader: RuntimeShader,
    width: Float,
    height: Float,
    rect: LiquidLensRect,
    cornerRadiusPx: Float,
    optical: LiquidGlassOpticalParams,
    lift: Float,
    isDark: Boolean
) = runCatching {
    shader.setFloatUniform("resolution", width, height)
    shader.setFloatUniform("lensRect", rect.left, rect.top, rect.width, rect.height)
    shader.setFloatUniform("cornerRadius", cornerRadiusPx)
    shader.setFloatUniform("refractionStrength", optical.refractionStrength)
    shader.setFloatUniform("chromaticPx", optical.chromaticAberrationPx)
    shader.setFloatUniform("lift", lift)
    shader.setFloatUniform("isDark", if (isDark) 1f else 0f)
    RenderEffect.createRuntimeShaderEffect(shader, "composable").asComposeRenderEffect()
}.getOrNull()
