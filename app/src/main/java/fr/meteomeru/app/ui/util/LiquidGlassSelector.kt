package fr.meteomeru.app.ui.util

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import fr.meteomeru.app.ui.theme.LocalExtendedColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Geometric bounds of the floating iOS 26 Liquid Glass lens capsule (in pixels).
 */
@Immutable
data class LiquidLensRect(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float
)

/**
 * Pure, unit-testable math for Apple iOS 26 hold-and-drag Liquid Glass segmented selectors.
 */
object LiquidGlassDragMath {

    /**
     * Maps a pointer horizontal position [xPx] to a continuous fractional slot index in
     * `[0f, (count - 1).coerceAtLeast(0).toFloat()]`.
     */
    fun pointerXToFraction(
        xPx: Float,
        totalWidthPx: Float,
        count: Int,
        padPx: Float = 0f,
        gapPx: Float = 0f
    ): Float {
        if (count <= 1 || !xPx.isFinite() || !totalWidthPx.isFinite()) return 0f
        val safePad = if (padPx.isFinite()) padPx.coerceAtLeast(0f) else 0f
        val safeGap = if (gapPx.isFinite()) gapPx.coerceAtLeast(0f) else 0f
        val innerW = (totalWidthPx - 2f * safePad).coerceAtLeast(1f)
        val slotW = ((innerW - (count - 1) * safeGap) / count).coerceAtLeast(1f)
        val stride = (slotW + safeGap).coerceAtLeast(1f)
        val centeredX = xPx - safePad - slotW * 0.5f
        return (centeredX / stride).coerceIn(0f, (count - 1).toFloat())
    }

    /**
     * Rounds a continuous fractional slot index to the nearest valid discrete index `0 until count`.
     */
    fun fractionToSlotIndex(fraction: Float, count: Int): Int {
        if (count <= 1 || !fraction.isFinite()) return 0
        return fraction.roundToInt().coerceIn(0, count - 1)
    }

    /**
     * Computes the floating Liquid Glass capsule rect combining:
     * - Elastic distance stretch (`IosMotion.computeLiquidStretchFactor`)
     * - Drag velocity stretch (fluid teardrop feel while sliding)
     * - Optical hold bloom (`lift in 0f..1f`: +6% width, +12% height)
     */
    fun computeInteractiveLensGeometry(
        currentPos: Float,
        targetPos: Float,
        velocitySlotsPerSec: Float,
        lift: Float,
        slotWidth: Float,
        gap: Float,
        pad: Float,
        totalWidth: Float,
        slotHeight: Float
    ): LiquidLensRect {
        val safePad = if (pad.isFinite()) pad.coerceAtLeast(0f) else 0f
        val safeGap = if (gap.isFinite()) gap.coerceAtLeast(0f) else 0f
        val safeLift = if (lift.isFinite()) lift.coerceIn(0f, 1f) else 0f
        val rawTotal = if (totalWidth.isFinite()) totalWidth else 0f
        val safeTotal = rawTotal.coerceAtLeast(safePad * 2f + 1f)
        val safeSlotW = if (slotWidth.isFinite()) slotWidth.coerceAtLeast(1f) else 1f
        val safeSlotH = if (slotHeight.isFinite()) slotHeight.coerceAtLeast(1f) else 1f
        val safePos = if (currentPos.isFinite()) currentPos else 0f
        val safeTarget = if (targetPos.isFinite()) targetPos else safePos
        val safeVel = if (velocitySlotsPerSec.isFinite()) abs(velocitySlotsPerSec) else 0f

        val distStretch = IosMotion.computeLiquidStretchFactor(safePos, safeTarget)
        val velStretch = (safeVel * 0.045f).coerceIn(0f, 0.24f) * safeLift
        val bloomW = 0.06f * safeLift
        val bloomH = 0.12f * safeLift

        val totalStretchW = (distStretch + velStretch + bloomW).coerceIn(0f, 0.42f)
        val extraW = safeSlotW * totalStretchW
        val extraH = safeSlotH * bloomH

        val baseLeft = safePad + safePos * (safeSlotW + safeGap)
        val minLeft = safePad * (1f - 0.65f * safeLift)
        val maxRight = (safeTotal - minLeft).coerceAtLeast(minLeft + 1f)
        val rawWidth = (safeSlotW + extraW).coerceAtMost(maxRight - minLeft)
        val clampedLeft = (baseLeft - extraW * 0.5f)
            .coerceIn(minLeft, (maxRight - rawWidth).coerceAtLeast(minLeft))

        val top = safePad - extraH * 0.5f
        val height = safeSlotH + extraH

        return LiquidLensRect(
            left = clampedLeft,
            top = top,
            width = rawWidth,
            height = height
        )
    }
}

/**
 * Reusable Apple iOS 26 interactive Liquid Glass segmented control:
 * - Tap any option to smoothly morph the glass capsule with spring physics.
 * - Press & hold (110 ms or immediately on active pill) to lift & bloom the glass lens.
 * - Drag horizontally under your finger across categories with haptic tick feedback on every slot boundary.
 * - Yields gracefully to vertical scroll gestures so parent LazyColumns remain buttery smooth.
 */
@Composable
fun <T> LiquidGlassSegmentedBar(
    items: List<T>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 14.dp,
    innerCornerRadius: Dp = 11.dp,
    trackPadding: Dp = 3.dp,
    itemSpacing: Dp = 4.dp,
    itemMinHeight: Dp = 44.dp,
    accentColor: Color = LocalExtendedColors.current.accentCyan,
    activeColorForIndex: ((Int) -> Color)? = null,
    drawOuterTrack: Boolean = true,
    drawIdleSlotBorders: Boolean = false,
    onInteractionChange: ((Boolean) -> Unit)? = null,
    itemTestTag: ((Int, T) -> String)? = null,
    itemContentDescription: ((Int, T) -> String)? = null,
    itemContent: @Composable BoxScope.(index: Int, item: T, isHighlighted: Boolean) -> Unit
) {
    if (items.isEmpty()) return

    val ext = LocalExtendedColors.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val animationsAllowed = rememberAreAnimationsAllowed()

    val safeSelectedIndex = selectedIndex.coerceIn(0, items.lastIndex)
    val latestOnSelect by rememberUpdatedState(onSelect)
    val latestOnInteractionChange by rememberUpdatedState(onInteractionChange)
    val latestSelectedIndex by rememberUpdatedState(safeSelectedIndex)
    val latestItemsSize by rememberUpdatedState(items.size)

    var barSize by remember { mutableStateOf(IntSize.Zero) }
    var isScrubbing by remember { mutableStateOf(false) }
    var liveDragFrac by remember { mutableFloatStateOf(safeSelectedIndex.toFloat()) }
    var hoveredIndex by remember { mutableIntStateOf(safeSelectedIndex) }
    var dragVelocity by remember { mutableFloatStateOf(0f) }

    val lensPos = remember { Animatable(safeSelectedIndex.toFloat()) }
    val lensLift = remember { Animatable(0f) }

    // Keep capsule synchronized when selection changes externally (tap, state update, etc.)
    LaunchedEffect(safeSelectedIndex, isScrubbing, animationsAllowed) {
        if (!isScrubbing) {
            hoveredIndex = safeSelectedIndex
            if (!animationsAllowed) {
                lensPos.snapTo(safeSelectedIndex.toFloat())
            } else if (abs(lensPos.value - safeSelectedIndex.toFloat()) > 0.002f) {
                lensPos.animateTo(
                    targetValue = safeSelectedIndex.toFloat(),
                    animationSpec = IosMotion.LiquidMorphSpring
                )
            }
        }
    }

    val activeIndexForVisual = if (isScrubbing) hoveredIndex else safeSelectedIndex
    val targetAccent = activeColorForIndex?.invoke(activeIndexForVisual) ?: accentColor
    val animatedAccent = animateColorAsState(
        targetValue = targetAccent,
        animationSpec = IosMotion.ColorSpring,
        label = "liquid_glass_accent"
    )

    val trackBg = ext.subtleSurface
    val trackBorder = ext.cardBorder
    val idleSlotBorder = ext.divider
    val isDark = ext.isDark

    val density = androidx.compose.ui.platform.LocalDensity.current
    val effectiveItemMinHeight = itemMinHeight.coerceAtLeast(44.dp)
    val padPx = with(density) { trackPadding.toPx() }
    val gapPx = with(density) { itemSpacing.toPx() }

    val lensRectProvider: () -> LiquidLensRect = remember(lensPos, lensLift, padPx, gapPx) {
        {
            val count = latestItemsSize.coerceAtLeast(1)
            val totalW = barSize.width.toFloat()
            val totalH = barSize.height.toFloat()
            val slotW = ((totalW - 2f * padPx - (count - 1) * gapPx) / count).coerceAtLeast(1f)
            val slotH = (totalH - 2f * padPx).coerceAtLeast(1f)
            val pos = if (isScrubbing) liveDragFrac else lensPos.value
            val target = if (isScrubbing) hoveredIndex.toFloat() else latestSelectedIndex.toFloat()
            LiquidGlassDragMath.computeInteractiveLensGeometry(
                currentPos = pos,
                targetPos = target,
                velocitySlotsPerSec = dragVelocity,
                lift = lensLift.value,
                slotWidth = slotW,
                gap = gapPx,
                pad = padPx,
                totalWidth = totalW,
                slotHeight = slotH
            )
        }
    }
    val liftProvider: () -> Float = remember(lensLift) {
        { lensLift.value }
    }
    val velocityProvider: () -> Float = remember(lensPos) {
        {
            val pos = if (isScrubbing) liveDragFrac else lensPos.value
            val target = if (isScrubbing) hoveredIndex.toFloat() else latestSelectedIndex.toFloat()
            val slideSpeed = abs(pos - target) * 6f
            maxOf(abs(dragVelocity), slideSpeed)
        }
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .selectableGroup()
            .onSizeChanged { barSize = it }
            .liquidGlassOpticalLens(
                lensRect = lensRectProvider,
                cornerRadius = innerCornerRadius,
                lift = liftProvider,
                velocitySlotsPerSec = velocityProvider,
                isDark = isDark,
                animationsAllowed = animationsAllowed
            )
            .pointerInput(items.size, padPx, gapPx, animationsAllowed) {
                val touchSlop = viewConfiguration.touchSlop
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val count = latestItemsSize
                    val widthPx = barSize.width.toFloat().coerceAtLeast(1f)
                    if (count <= 0) return@awaitEachGesture

                    val downX = down.position.x
                    val downY = down.position.y
                    val downFrac = LiquidGlassDragMath.pointerXToFraction(downX, widthPx, count, padPx, gapPx)
                    val downSlot = LiquidGlassDragMath.fractionToSlotIndex(downFrac, count)

                    var engagedScrub = false
                    var abortedVertical = false
                    var gestureCompleted = false
                    var lastX = downX
                    var lastEventTimeMs = down.uptimeMillis
                    var smoothedVel = 0f
                    var currentHovered = latestSelectedIndex

                    // Delayed optical hold bloom when pressing & holding any pill (immediate feel on active pill)
                    val holdDelayMs = if (downSlot == latestSelectedIndex) 45L else 115L
                    val holdJob = scope.launch {
                        delay(holdDelayMs)
                        if (!abortedVertical && !engagedScrub) {
                            engagedScrub = true
                            isScrubbing = true
                            liveDragFrac = downSlot.toFloat()
                            latestOnInteractionChange?.invoke(true)
                            currentHovered = downSlot
                            hoveredIndex = downSlot
                            if (animationsAllowed) {
                                launch { lensLift.animateTo(1f, IosMotion.PressInSpring) }
                                launch { lensPos.animateTo(downSlot.toFloat(), IosMotion.LiquidMorphSpring) }
                            } else {
                                lensLift.snapTo(1f)
                                lensPos.snapTo(downSlot.toFloat())
                            }
                            PremiumHaptics.tick(view)
                        }
                    }

                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                            if (change == null) break
                            if (!change.pressed) {
                                gestureCompleted = !change.isConsumed
                                break
                            }

                            val dx = change.position.x - downX
                            val dy = change.position.y - downY

                            if (!engagedScrub) {
                                if (abs(dy) > touchSlop && abs(dy) > abs(dx) * 1.15f) {
                                    // Vertical scroll intent: yield cleanly to parent LazyColumn
                                    abortedVertical = true
                                    holdJob.cancel()
                                    break
                                }
                                if (abs(dx) > touchSlop * 0.70f && abs(dx) > abs(dy) * 1.15f) {
                                    holdJob.cancel()
                                    engagedScrub = true
                                    isScrubbing = true
                                    liveDragFrac = LiquidGlassDragMath.pointerXToFraction(
                                        xPx = change.position.x,
                                        totalWidthPx = widthPx,
                                        count = count,
                                        padPx = padPx,
                                        gapPx = gapPx
                                    )
                                    latestOnInteractionChange?.invoke(true)
                                    if (animationsAllowed) {
                                        scope.launch { lensLift.animateTo(1f, IosMotion.PressInSpring) }
                                    } else {
                                        scope.launch { lensLift.snapTo(1f) }
                                    }
                                }
                            }

                            if (engagedScrub) {
                                if (change.positionChange() != Offset.Zero) {
                                    change.consume()
                                }
                                val nowMs = change.uptimeMillis
                                val dtSec = ((nowMs - lastEventTimeMs).coerceAtLeast(1L)) / 1000f
                                val stridePx = ((widthPx - 2f * padPx - (count - 1) * gapPx) / count + gapPx).coerceAtLeast(1f)
                                val instVel = ((change.position.x - lastX) / stridePx) / dtSec
                                smoothedVel = smoothedVel * 0.55f + instVel * 0.45f
                                dragVelocity = smoothedVel
                                lastX = change.position.x
                                lastEventTimeMs = nowMs

                                val frac = LiquidGlassDragMath.pointerXToFraction(
                                    xPx = change.position.x,
                                    totalWidthPx = widthPx,
                                    count = count,
                                    padPx = padPx,
                                    gapPx = gapPx
                                )
                                val nextSlot = LiquidGlassDragMath.fractionToSlotIndex(frac, count)
                                liveDragFrac = frac
                                if (nextSlot != currentHovered) {
                                    currentHovered = nextSlot
                                    hoveredIndex = nextSlot
                                    PremiumHaptics.tick(view)
                                }
                            }
                        }
                    } finally {
                        holdJob.cancel()
                        dragVelocity = 0f
                        if (gestureCompleted && !abortedVertical) {
                            val targetSlot = if (engagedScrub) {
                                currentHovered.coerceIn(0, count - 1)
                            } else {
                                downSlot
                            }
                            if (targetSlot != latestSelectedIndex) {
                                PremiumHaptics.snap(view)
                                latestOnSelect(targetSlot)
                            } else if (engagedScrub) {
                                PremiumHaptics.tick(view)
                            }
                            isScrubbing = false
                            latestOnInteractionChange?.invoke(false)
                            scope.launch {
                                if (engagedScrub) lensPos.snapTo(liveDragFrac)
                                if (animationsAllowed) {
                                    lensPos.animateTo(targetSlot.toFloat(), IosMotion.LiquidMorphSpring)
                                } else {
                                    lensPos.snapTo(targetSlot.toFloat())
                                }
                            }
                            if (animationsAllowed) {
                                scope.launch { lensLift.animateTo(0f, IosMotion.PressReleaseSpring) }
                            } else {
                                scope.launch { lensLift.snapTo(0f) }
                            }
                        } else if (engagedScrub) {
                            isScrubbing = false
                            latestOnInteractionChange?.invoke(false)
                            if (animationsAllowed) {
                                scope.launch { lensLift.animateTo(0f, IosMotion.PressReleaseSpring) }
                                scope.launch { lensPos.animateTo(latestSelectedIndex.toFloat(), IosMotion.LiquidMorphSpring) }
                            } else {
                                scope.launch { lensLift.snapTo(0f) }
                                scope.launch { lensPos.snapTo(latestSelectedIndex.toFloat()) }
                            }
                        }
                    }
                }
            }
            .drawWithCache {
                val outerCr = CornerRadius(cornerRadius.toPx())
                val innerCr = CornerRadius(innerCornerRadius.toPx())
                val strokeW = 1.dp.toPx()
                val halfStroke = strokeW / 2f
                val stroke = Stroke(width = strokeW)
                val activeStroke = Stroke(width = 1.15.dp.toPx())
                val outerTopLeft = Offset(halfStroke, halfStroke)
                val outerBorderSize = Size(
                    (size.width - strokeW).coerceAtLeast(0f),
                    (size.height - strokeW).coerceAtLeast(0f)
                )
                val count = items.size.coerceAtLeast(1)
                val slotW = ((size.width - 2f * padPx - (count - 1) * gapPx) / count).coerceAtLeast(1f)
                val slotH = (size.height - 2f * padPx).coerceAtLeast(1f)
                val rimHighlightBrush = Brush.verticalGradient(
                    colorStops = arrayOf(
                        0.00f to Color.White.copy(alpha = if (isDark) 0.42f else 0.72f),
                        0.28f to Color(0xFF93E5FF).copy(alpha = if (isDark) 0.18f else 0.24f),
                        0.56f to Color.Transparent,
                        1.00f to Color.White.copy(alpha = if (isDark) 0.20f else 0.36f)
                    ),
                    startY = padPx,
                    endY = padPx + slotH
                )
                val sheenBrush = Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = if (isDark) 0.14f else 0.24f),
                        Color.Transparent
                    ),
                    startY = padPx,
                    endY = padPx + slotH
                )

                onDrawBehind {
                    if (drawOuterTrack) {
                        drawRoundRect(color = trackBg, cornerRadius = outerCr)
                        drawRoundRect(
                            color = trackBorder,
                            topLeft = outerTopLeft,
                            size = outerBorderSize,
                            cornerRadius = outerCr,
                            style = stroke
                        )
                    }

                    if (drawIdleSlotBorders) {
                        for (i in 0 until count) {
                            val sx = padPx + i * (slotW + gapPx)
                            drawRoundRect(
                                color = idleSlotBorder,
                                topLeft = Offset(sx + halfStroke, padPx + halfStroke),
                                size = Size((slotW - strokeW).coerceAtLeast(0f), (slotH - strokeW).coerceAtLeast(0f)),
                                cornerRadius = innerCr,
                                style = stroke
                            )
                        }
                    }

                    val pos = if (isScrubbing) liveDragFrac else lensPos.value
                    val lift = lensLift.value
                    val accent = animatedAccent.value
                    val rect = LiquidGlassDragMath.computeInteractiveLensGeometry(
                        currentPos = pos,
                        targetPos = if (isScrubbing) hoveredIndex.toFloat() else safeSelectedIndex.toFloat(),
                        velocitySlotsPerSec = dragVelocity,
                        lift = lift,
                        slotWidth = slotW,
                        gap = gapPx,
                        pad = padPx,
                        totalWidth = size.width,
                        slotHeight = slotH
                    )
                    val dynamicRadius = innerCornerRadius.toPx() + (3.dp.toPx() * lift)
                    val lensCr = CornerRadius(dynamicRadius)

                    // 1. Soft optical floating bloom halo when held / dragged (Apple Liquid Glass depth)
                    if (lift > 0.01f) {
                        val haloExpand = 4.dp.toPx() * lift
                        drawRoundRect(
                            color = accent.copy(alpha = (if (isDark) 0.24f else 0.16f) * lift),
                            topLeft = Offset(rect.left - haloExpand, rect.top - haloExpand * 0.5f),
                            size = Size(rect.width + haloExpand * 2f, rect.height + haloExpand * 1.4f),
                            cornerRadius = CornerRadius(dynamicRadius + haloExpand)
                        )
                    }

                    // 2. Translucent crystalline glass body gradient (hoisted sheen brush, zero per-frame Brush alloc)
                    val bodyAlpha = ((if (isDark) 0.21f else 0.17f) + 0.10f * lift).coerceAtMost(0.40f)
                    drawRoundRect(
                        color = accent.copy(alpha = bodyAlpha),
                        topLeft = Offset(rect.left, rect.top),
                        size = Size(rect.width, rect.height),
                        cornerRadius = lensCr
                    )
                    drawRoundRect(
                        brush = sheenBrush,
                        topLeft = Offset(rect.left, rect.top),
                        size = Size(rect.width, rect.height),
                        cornerRadius = lensCr
                    )

                    // 3. Bright refractive glass rim border + curved top specular rim gradient (no flat white line)
                    val rimTopLeft = Offset(rect.left + halfStroke, rect.top + halfStroke)
                    val rimSize = Size((rect.width - strokeW).coerceAtLeast(0f), (rect.height - strokeW).coerceAtLeast(0f))
                    drawRoundRect(
                        color = accent.copy(alpha = (0.68f + 0.28f * lift).coerceAtMost(0.96f)),
                        topLeft = rimTopLeft,
                        size = rimSize,
                        cornerRadius = lensCr,
                        style = activeStroke
                    )
                    drawRoundRect(
                        brush = rimHighlightBrush,
                        topLeft = rimTopLeft,
                        size = rimSize,
                        cornerRadius = lensCr,
                        alpha = (0.72f + 0.28f * lift).coerceAtMost(1f),
                        style = activeStroke
                    )
                }
            }
            .padding(trackPadding),
        horizontalArrangement = Arrangement.spacedBy(itemSpacing),
        verticalAlignment = Alignment.CenterVertically
    ) {
        items.forEachIndexed { index, item ->
            val isHighlighted = index == activeIndexForVisual
            val isSelected = index == safeSelectedIndex
            val tag = itemTestTag?.invoke(index, item)
            val customDescription = itemContentDescription?.invoke(index, item)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = effectiveItemMinHeight)
                    .clip(RoundedCornerShape(innerCornerRadius))
                    .semantics(mergeDescendants = true) {
                        role = Role.Tab
                        selected = isSelected
                        if (!customDescription.isNullOrBlank()) {
                            contentDescription = customDescription
                        }
                        onClick {
                            PremiumHaptics.snap(view)
                            latestOnSelect(index)
                            true
                        }
                    }
                    .then(if (tag != null) Modifier.testTag(tag) else Modifier),
                contentAlignment = Alignment.Center
            ) {
                itemContent(index, item, isHighlighted)
            }
        }
    }
}
