package fr.meteomeru.app.ui.util

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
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
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.launch
import kotlin.math.abs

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

    /** Fluid iOS 26 liquid morphing spring for pills, capsules & elastic indicators. */
    val LiquidMorphSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.78f,
        stiffness = 420f
    )

    /** Crisp iOS 26 spring-bloom presentation for modals, menus & dialogs. */
    val ModalSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.82f,
        stiffness = 460f
    )

    /** Snappy iOS micro-interaction spring for segmented pills, tabs, and chevrons. */
    val SnappyFloatSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.80f,
        stiffness = 480f
    )

    /** Responsive iOS press-in / press-release spring that smoothly inherits velocity. */
    val PressInSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.90f,
        stiffness = 820f
    )

    val PressReleaseSpring: SpringSpec<Float> = spring(
        dampingRatio = 0.74f,
        stiffness = 420f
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
        dampingRatio = 0.86f,
        stiffness = 410f
    )

    /** Smooth critically damped spring for card/panel frame resizes during tab or content transitions. */
    val SmoothFrameSizeSpring: FiniteAnimationSpec<IntSize> = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMediumLow
    )

    /** Snappy flagship offset spring for directional rolling numbers & headers. */
    val SlideOffsetSpring: SpringSpec<IntOffset> = spring(
        dampingRatio = 0.88f,
        stiffness = 480f
    )

    /** Top-anchored optical pivot so accordions bloom naturally downward without jitter. */
    private val TopAnchorOrigin = TransformOrigin(0.5f, 0f)

    /** Pre-allocated flagship vertical accordion enter transition (spring unfold + liquid scale + fade). */
    val AccordionEnter: EnterTransition =
        fadeIn(animationSpec = tween(durationMillis = 190, easing = FastOutSlowInEasing)) +
            scaleIn(
                initialScale = 0.980f,
                transformOrigin = TopAnchorOrigin,
                animationSpec = LiquidMorphSpring
            ) +
            expandVertically(
                animationSpec = AccordionSizeSpring,
                expandFrom = Alignment.Top
            )

    /** Pre-allocated flagship vertical accordion exit transition. */
    val AccordionExit: ExitTransition =
        fadeOut(animationSpec = tween(durationMillis = 130, easing = FastOutSlowInEasing)) +
            scaleOut(
                targetScale = 0.980f,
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
     * Fresh-per-call iOS 26 directional tab slide + subtle depth scale + crossfade.
     * When [animateSize] is true, animates container bounds with [SmoothFrameSizeSpring] and clips
     * exiting content to prevent abrupt 1-frame height snaps or text bleed. Pass `false` inside
     * fixed-height scrollable modals where bounds should not animate.
     */
    fun directionalTabTransition(
        goingRight: Boolean,
        animateSize: Boolean = true
    ): ContentTransform {
        val sizeTransform = if (animateSize) {
            SizeTransform(clip = true) { _, _ -> SmoothFrameSizeSpring }
        } else {
            null
        }
        return if (goingRight) {
            ContentTransform(
                targetContentEnter = slideInHorizontally(animationSpec = SlideOffsetSpring) { w -> (w * 0.14f).toInt() } +
                    scaleIn(initialScale = 0.975f, animationSpec = LiquidMorphSpring) +
                    fadeIn(animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing)),
                initialContentExit = slideOutHorizontally(animationSpec = SlideOffsetSpring) { w -> -(w * 0.10f).toInt() } +
                    scaleOut(targetScale = 0.985f, animationSpec = tween(durationMillis = 120)) +
                    fadeOut(animationSpec = tween(durationMillis = 120, easing = FastOutSlowInEasing)),
                sizeTransform = sizeTransform
            )
        } else {
            ContentTransform(
                targetContentEnter = slideInHorizontally(animationSpec = SlideOffsetSpring) { w -> -(w * 0.14f).toInt() } +
                    scaleIn(initialScale = 0.975f, animationSpec = LiquidMorphSpring) +
                    fadeIn(animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing)),
                initialContentExit = slideOutHorizontally(animationSpec = SlideOffsetSpring) { w -> (w * 0.10f).toInt() } +
                    scaleOut(targetScale = 0.985f, animationSpec = tween(durationMillis = 120)) +
                    fadeOut(animationSpec = tween(durationMillis = 120, easing = FastOutSlowInEasing)),
                sizeTransform = sizeTransform
            )
        }
    }

    /**
     * Zero-alloc primitive helper computing elastic liquid stretch (0..0.34) for a sliding pill
     * based on its distance from the target slot.
     */
    fun computeLiquidStretchFactor(currentPos: Float, targetPos: Float): Float {
        if (!currentPos.isFinite() || !targetPos.isFinite()) return 0f
        val dist = abs(targetPos - currentPos)
        if (dist <= 0.002f) return 0f
        val t = (dist / 0.5f).coerceIn(0f, 1f)
        val easeOut = 2f * t - t * t
        return (easeOut * 0.34f).coerceIn(0f, 0.34f)
    }

    /**
     * Computes left X and width for a liquid-stretching sliding capsule strictly clamped
     * within `[pad, totalWidth - pad]`.
     */
    fun computeLiquidPillLeftAndWidth(
        currentPos: Float,
        targetPos: Float,
        slotWidth: Float,
        gap: Float,
        pad: Float,
        totalWidth: Float
    ): Pair<Float, Float> {
        val safeTotal = totalWidth.coerceAtLeast(pad * 2f + 1f)
        val safeSlotW = slotWidth.coerceAtLeast(1f)
        val safePos = if (currentPos.isFinite()) currentPos else 0f
        val stretch = computeLiquidStretchFactor(safePos, targetPos)
        val extraW = safeSlotW * stretch
        val baseLeft = pad + safePos * (safeSlotW + gap)
        val minLeft = pad
        val maxRight = (safeTotal - pad).coerceAtLeast(minLeft + 1f)
        val rawLeft = baseLeft - extraW * 0.5f
        val rawWidth = (safeSlotW + extraW).coerceAtMost(maxRight - minLeft)
        val clampedLeft = rawLeft.coerceIn(minLeft, (maxRight - rawWidth).coerceAtLeast(minLeft))
        return clampedLeft to rawWidth
    }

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
        if (s >= 0.998f) {
            drawContent()
        } else {
            scale(scaleX = s, scaleY = s, pivot = center) {
                this@draw.drawContent()
                val sheenAlpha = ((1f - s) * 1.4f).coerceIn(0f, 0.10f)
                if (sheenAlpha > 0.005f) {
                    drawRect(color = Color.White.copy(alpha = sheenAlpha))
                }
            }
        }
    }
}

private val BOUNCE_88 = BounceScaleIndication(0.88f)
private val BOUNCE_94 = BounceScaleIndication(0.94f)
private val BOUNCE_95 = BounceScaleIndication(0.95f)
private val BOUNCE_96 = BounceScaleIndication(0.96f)
private val BOUNCE_DEFAULT = BounceScaleIndication(0.965f)

private fun bounceIndicationFor(pressedScale: Float): BounceScaleIndication = when (pressedScale) {
    0.88f -> BOUNCE_88
    0.94f -> BOUNCE_94
    0.95f -> BOUNCE_95
    0.96f -> BOUNCE_96
    0.965f -> BOUNCE_DEFAULT
    else -> BounceScaleIndication(pressedScale)
}

/**
 * Stateless, zero-allocation tactile spring press scale + specular sheen + click handler.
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

/**
 * Ambient spatial pivot used by [IosLiquidModal] / [IosLiquidAlertDialog] when a caller
 * does not explicitly pass a `morphOrigin` parameter.
 */
val LocalModalMorphOrigin = compositionLocalOf { TransformOrigin.Center }

/**
 * Exposes the active [IosLiquidModal]'s exit-morph dismiss callback so nested action buttons
 * can play the 165 ms spring/fade exit transition instead of hard-unmounting.
 */
val LocalModalRequestDismiss = compositionLocalOf<(() -> Unit)?> { null }

/**
 * Universal iOS 26 Liquid Glass modal presentation wrapper.
 * Drives an animated scrim fade + GPU-only spring bloom (`scale -> 1.0`, gentle upward slide,
 * alpha fade) anchored at [morphOrigin] on enter and a crisp smooth exit back toward
 * [morphOrigin] before invoking [onDismissRequest].
 * Safe under Robolectric & Power Save Mode (respects [rememberAreAnimationsAllowed]).
 */
@Composable
fun IosLiquidModal(
    onDismissRequest: () -> Unit,
    dismissOnBackPress: Boolean = true,
    dismissOnClickOutside: Boolean = true,
    scrimMaxAlpha: Float = 0.56f,
    morphOrigin: TransformOrigin = LocalModalMorphOrigin.current,
    content: @Composable (requestDismiss: () -> Unit) -> Unit
) {
    val animationsAllowed = rememberAreAnimationsAllowed()
    val progress = remember { Animatable(if (animationsAllowed) 0f else 1f) }
    val scope = rememberCoroutineScope()
    var isDismissing by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    val slideOffsetPx = with(density) { 26.dp.toPx() }

    LaunchedEffect(animationsAllowed) {
        if (isDismissing) return@LaunchedEffect
        if (!animationsAllowed) {
            progress.snapTo(1f)
        } else if (progress.value < 0.999f) {
            progress.animateTo(
                targetValue = 1f,
                animationSpec = IosMotion.ModalSpring
            )
        }
    }

    val requestDismiss: () -> Unit = remember(onDismissRequest, animationsAllowed) {
        {
            if (!isDismissing) {
                isDismissing = true
                if (!animationsAllowed) {
                    onDismissRequest()
                } else {
                    scope.launch {
                        try {
                            progress.animateTo(
                                targetValue = 0f,
                                animationSpec = tween(durationMillis = 165, easing = FastOutSlowInEasing)
                            )
                        } finally {
                            onDismissRequest()
                        }
                    }
                }
            }
        }
    }

    Dialog(
        onDismissRequest = { if (dismissOnBackPress) requestDismiss() },
        properties = DialogProperties(
            dismissOnBackPress = dismissOnBackPress,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        val outsideInteraction = remember { MutableInteractionSource() }
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = (progress.value * scrimMaxAlpha).coerceIn(0f, scrimMaxAlpha)
                    }
                    .background(Color.Black)
                    .then(
                        if (dismissOnClickOutside) {
                            Modifier.clickable(
                                interactionSource = outsideInteraction,
                                indication = null,
                                onClick = requestDismiss
                            )
                        } else {
                            Modifier
                        }
                    )
            )
            Box(
                modifier = Modifier.graphicsLayer {
                    val p = progress.value.coerceIn(0f, 1.08f)
                    val isCentered = morphOrigin == TransformOrigin.Center
                    val baseScale = if (isCentered) 0.91f else 0.86f
                    val s = baseScale + (1f - baseScale) * p
                    transformOrigin = morphOrigin
                    scaleX = s
                    scaleY = s
                    translationY = (1f - p) * (if (isCentered) slideOffsetPx else slideOffsetPx * 0.45f)
                    alpha = (p * 1.25f).coerceIn(0f, 1f)
                },
                contentAlignment = Alignment.Center
            ) {
                androidx.compose.runtime.CompositionLocalProvider(
                    LocalModalRequestDismiss provides requestDismiss
                ) {
                    content(requestDismiss)
                }
            }
        }
    }
}

/**
 * Drop-in iOS 26 Liquid Glass replacement for stock Material `AlertDialog`.
 * Provides fluid spring bloom open/close on every info/detail popup menu in the app.
 */
@Composable
fun IosLiquidAlertDialog(
    onDismissRequest: () -> Unit,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
    confirmButton: @Composable () -> Unit = {},
    dismissButton: (@Composable () -> Unit)? = null,
    containerColor: Color,
    shape: Shape = RoundedCornerShape(24.dp),
    borderColor: Color = fr.meteomeru.app.ui.theme.LocalExtendedColors.current.cardBorder,
    morphOrigin: TransformOrigin = LocalModalMorphOrigin.current,
    confirmButtonWithDismiss: (@Composable (requestDismiss: () -> Unit) -> Unit)? = null,
    dismissButtonWithDismiss: (@Composable (requestDismiss: () -> Unit) -> Unit)? = null
) {
    IosLiquidModal(
        onDismissRequest = onDismissRequest,
        dismissOnBackPress = true,
        dismissOnClickOutside = true,
        morphOrigin = morphOrigin
    ) { requestDismiss ->
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 560.dp)
                .systemBarsPadding()
                .displayCutoutPadding()
                .imePadding()
                .padding(vertical = 12.dp),
            shape = shape,
            color = containerColor,
            contentColor = fr.meteomeru.app.ui.theme.LocalExtendedColors.current.textPrimary,
            tonalElevation = 6.dp,
            border = androidx.compose.foundation.BorderStroke(1.dp, borderColor)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 20.dp)
            ) {
                if (title != null) {
                    title()
                    if (text != null) {
                        Spacer(modifier = Modifier.height(14.dp))
                    }
                }
                if (text != null) {
                    Box(modifier = Modifier.weight(1f, fill = false)) {
                        text()
                    }
                }
                Spacer(modifier = Modifier.height(18.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (dismissButtonWithDismiss != null) {
                        dismissButtonWithDismiss(requestDismiss)
                        Spacer(modifier = Modifier.width(8.dp))
                    } else if (dismissButton != null) {
                        dismissButton()
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    if (confirmButtonWithDismiss != null) {
                        confirmButtonWithDismiss(requestDismiss)
                    } else {
                        confirmButton()
                    }
                }
            }
        }
    }
}
