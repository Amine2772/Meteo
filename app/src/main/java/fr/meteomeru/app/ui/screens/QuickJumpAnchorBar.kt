package fr.meteomeru.app.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.meteomeru.app.ui.components.AutoResizedText
import fr.meteomeru.app.ui.theme.LocalExtendedColors
import fr.meteomeru.app.ui.util.IosMotion
import fr.meteomeru.app.ui.util.LiquidGlassDragMath
import fr.meteomeru.app.ui.util.LiquidLensRect
import fr.meteomeru.app.ui.util.PremiumHaptics
import fr.meteomeru.app.ui.util.liquidGlassOpticalLens
import fr.meteomeru.app.ui.util.rememberAreAnimationsAllowed
import fr.meteomeru.app.util.isEnglish
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
internal fun QuickJumpAnchorBar(
    activeSectionProvider: () -> Int,
    continuousSectionPosProvider: () -> Float? = { null },
    isNightLayout: Boolean = false,
    showAstroSection: Boolean = true,
    onSelectSection: (Int) -> Unit,
    enableTestTags: Boolean = true,
    modifier: Modifier = Modifier
) {
    val ext = LocalExtendedColors.current
    val view = LocalView.current
    val isEn = isEnglish()
    val sections = remember(isNightLayout, showAstroSection, isEn) {
        if (!showAstroSection) {
            if (isEn) listOf("Overview", "Charts", "Mobility", "Air")
            else listOf("Synthèse", "Graphiques", "Mobilité", "Air")
        } else if (isNightLayout) {
            if (isEn) listOf("Overview", "Charts", "Mobility", "Astro", "Air")
            else listOf("Synthèse", "Graphiques", "Mobilité", "Astro", "Air")
        } else {
            if (isEn) listOf("Overview", "Charts", "Mobility", "Air", "Astro")
            else listOf("Synthèse", "Graphiques", "Mobilité", "Air", "Astro")
        }
    }
    val activeSection = activeSectionProvider().coerceIn(0, (sections.size - 1).coerceAtLeast(0))
    val latestActiveSection by rememberUpdatedState(activeSection)
    val latestOnSelectSection by rememberUpdatedState(onSelectSection)
    val latestSectionsSize by rememberUpdatedState(sections.size)
    val latestContinuousSectionPosProvider by rememberUpdatedState(continuousSectionPosProvider)
    val animationsAllowed = rememberAreAnimationsAllowed()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val isLargeFont = density.fontScale >= 1.3f
    val gapPx = with(density) { 6.dp.toPx() }

    var barSize by remember { mutableStateOf(IntSize.Zero) }
    var isScrubbing by remember { mutableStateOf(false) }
    var liveDragFrac by remember { mutableFloatStateOf(activeSection.toFloat()) }
    var dragVelocity by remember { mutableFloatStateOf(0f) }
    var scrubHoveredIdx by remember { mutableIntStateOf(activeSection) }
    val scrubLift = remember { Animatable(0f) }

    val animatedSectionPos = animateFloatAsState(
        targetValue = activeSection.toFloat(),
        animationSpec = IosMotion.LiquidMorphSpring,
        label = "quick_jump_sliding_pill"
    )

    val idleBgColor = ext.pillBackground
    val idleBorderColor = ext.cardBorder
    val activeBgColor = if (ext.isDark) Color(0x781E568C) else ext.accentCyan.copy(alpha = 0.24f)
    val activeBorderColor = ext.accentCyan.copy(alpha = 0.88f)
    val liquidMergePath = remember { Path() }

    val lensRectProvider: () -> LiquidLensRect = remember(animatedSectionPos, scrubLift, gapPx) {
        {
            val count = latestSectionsSize.coerceAtLeast(1)
            val totalW = barSize.width.toFloat()
            val totalH = barSize.height.toFloat()
            val slotW = ((totalW - (count - 1) * gapPx) / count).coerceAtLeast(1f)
            val livePos = if (isScrubbing) liveDragFrac else latestContinuousSectionPosProvider()
            val pos = (livePos ?: animatedSectionPos.value).coerceIn(0f, (count - 1).coerceAtLeast(0).toFloat())
            val target = if (isScrubbing) scrubHoveredIdx.toFloat() else latestActiveSection.toFloat()
            LiquidGlassDragMath.computeInteractiveLensGeometry(
                currentPos = pos,
                targetPos = target,
                velocitySlotsPerSec = dragVelocity,
                lift = scrubLift.value,
                slotWidth = slotW,
                gap = gapPx,
                pad = 0f,
                totalWidth = totalW,
                slotHeight = totalH
            )
        }
    }
    val liftProvider: () -> Float = remember(scrubLift) { { scrubLift.value } }
    val velocityProvider: () -> Float = remember(animatedSectionPos) {
        {
            val count = latestSectionsSize.coerceAtLeast(1)
            val livePos = if (isScrubbing) liveDragFrac else latestContinuousSectionPosProvider()
            val pos = (livePos ?: animatedSectionPos.value).coerceIn(0f, (count - 1).coerceAtLeast(0).toFloat())
            val target = if (isScrubbing) scrubHoveredIdx.toFloat() else latestActiveSection.toFloat()
            val slideSpeed = kotlin.math.abs(pos - target) * 6f
            maxOf(kotlin.math.abs(dragVelocity), slideSpeed)
        }
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .selectableGroup()
            .onSizeChanged { barSize = it }
            .liquidGlassOpticalLens(
                lensRect = lensRectProvider,
                cornerRadius = 24.dp,
                lift = liftProvider,
                velocitySlotsPerSec = velocityProvider,
                isDark = ext.isDark,
                animationsAllowed = animationsAllowed
            )
            .pointerInput(sections.size, gapPx, animationsAllowed) {
                val touchSlop = viewConfiguration.touchSlop
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val count = latestSectionsSize
                    val widthPx = barSize.width.toFloat().coerceAtLeast(1f)
                    if (count <= 0) return@awaitEachGesture

                    val downX = down.position.x
                    val downY = down.position.y
                    val downFrac = LiquidGlassDragMath.pointerXToFraction(downX, widthPx, count, 0f, gapPx)
                    val downSlot = LiquidGlassDragMath.fractionToSlotIndex(downFrac, count)

                    var engagedScrub = false
                    var abortedVertical = false
                    var gestureCompleted = false
                    var lastX = downX
                    var lastEventTimeMs = down.uptimeMillis
                    var smoothedVel = 0f
                    var currentHovered = latestActiveSection
                    val holdDelayMs = if (downSlot == latestActiveSection) 45L else 115L

                    val holdJob = scope.launch {
                        delay(holdDelayMs)
                        if (!abortedVertical && !engagedScrub) {
                            engagedScrub = true
                            isScrubbing = true
                            liveDragFrac = downSlot.toFloat()
                            currentHovered = downSlot
                            scrubHoveredIdx = downSlot
                            if (animationsAllowed) {
                                launch { scrubLift.animateTo(1f, IosMotion.PressInSpring) }
                            } else {
                                scrubLift.snapTo(1f)
                            }
                            PremiumHaptics.crystallineTick(view)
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
                                if (kotlin.math.abs(dy) > touchSlop && kotlin.math.abs(dy) > kotlin.math.abs(dx) * 1.15f) {
                                    abortedVertical = true
                                    holdJob.cancel()
                                    break
                                }
                                if (kotlin.math.abs(dx) > touchSlop * 0.70f && kotlin.math.abs(dx) > kotlin.math.abs(dy) * 1.15f) {
                                    holdJob.cancel()
                                    engagedScrub = true
                                    isScrubbing = true
                                    liveDragFrac = LiquidGlassDragMath.pointerXToFraction(
                                        xPx = change.position.x,
                                        totalWidthPx = widthPx,
                                        count = count,
                                        padPx = 0f,
                                        gapPx = gapPx
                                    )
                                    lastX = change.position.x
                                    lastEventTimeMs = change.uptimeMillis
                                    if (animationsAllowed) {
                                        scope.launch { scrubLift.animateTo(1f, IosMotion.PressInSpring) }
                                    } else {
                                        scope.launch { scrubLift.snapTo(1f) }
                                    }
                                }
                            }

                            if (engagedScrub) {
                                if (change.positionChange() != Offset.Zero) {
                                    change.consume()
                                }
                                val nowMs = change.uptimeMillis
                                val dtSec = ((nowMs - lastEventTimeMs) / 1000f).coerceAtLeast(0.008f)
                                val slotStridePx = (widthPx / count).coerceAtLeast(1f)
                                val instVel = ((change.position.x - lastX) / slotStridePx) / dtSec
                                smoothedVel = smoothedVel * 0.65f + instVel * 0.35f
                                dragVelocity = smoothedVel
                                lastX = change.position.x
                                lastEventTimeMs = nowMs

                                val frac = LiquidGlassDragMath.pointerXToFraction(
                                    xPx = change.position.x,
                                    totalWidthPx = widthPx,
                                    count = count,
                                    padPx = 0f,
                                    gapPx = gapPx
                                )
                                val nextSlot = LiquidGlassDragMath.fractionToSlotIndex(frac, count)
                                liveDragFrac = frac
                                if (nextSlot != currentHovered) {
                                    currentHovered = nextSlot
                                    scrubHoveredIdx = nextSlot
                                    PremiumHaptics.crystallineTick(view)
                                }
                            }
                        }
                    } finally {
                        holdJob.cancel()
                        dragVelocity = 0f
                        if (gestureCompleted && !abortedVertical) {
                            val targetSlot = if (engagedScrub) currentHovered.coerceIn(0, count - 1) else downSlot
                            PremiumHaptics.magneticSnap(view)
                            latestOnSelectSection(targetSlot)
                            isScrubbing = false
                            if (animationsAllowed) {
                                scope.launch { scrubLift.animateTo(0f, IosMotion.PressReleaseSpring) }
                            } else {
                                scope.launch { scrubLift.snapTo(0f) }
                            }
                        } else if (engagedScrub) {
                            isScrubbing = false
                            if (animationsAllowed) {
                                scope.launch { scrubLift.animateTo(0f, IosMotion.PressReleaseSpring) }
                            } else {
                                scope.launch { scrubLift.snapTo(0f) }
                            }
                        }
                    }
                }
            }
            .drawWithCache {
                val count = sections.size.coerceAtLeast(1)
                val pillW = ((size.width - (count - 1) * gapPx) / count).coerceAtLeast(1f)
                val pillH = size.height
                val pillR = pillH / 2f
                val corner = CornerRadius(pillR, pillR)
                val strokeW = 1.dp.toPx()
                val halfStroke = strokeW / 2f
                val borderStroke = Stroke(width = strokeW)
                val rimHighlightBrush = Brush.verticalGradient(
                    colorStops = arrayOf(
                        0.00f to Color.White.copy(alpha = if (ext.isDark) 0.42f else 0.72f),
                        0.28f to Color(0xFF93E5FF).copy(alpha = if (ext.isDark) 0.18f else 0.24f),
                        0.56f to Color.Transparent,
                        1.00f to Color.White.copy(alpha = if (ext.isDark) 0.20f else 0.36f)
                    ),
                    startY = 0f,
                    endY = pillH
                )

                onDrawBehind {
                    val livePos = if (isScrubbing) liveDragFrac else continuousSectionPosProvider()
                    val pos = (livePos ?: animatedSectionPos.value).coerceIn(0f, (count - 1).coerceAtLeast(0).toFloat())
                    val lift = scrubLift.value.coerceIn(0f, 1f)
                    val leftIdx = kotlin.math.floor(pos).toInt().coerceIn(0, (count - 1).coerceAtLeast(0))
                    val rightIdx = (leftIdx + 1).coerceAtMost((count - 1).coerceAtLeast(0))
                    val frac = (pos - leftIdx).coerceIn(0f, 1f)
                    val isMerging = leftIdx != rightIdx && frac > 0.015f && frac < 0.985f

                    for (i in 0 until count) {
                        val sx = i * (pillW + gapPx)
                        drawRoundRect(
                            color = idleBgColor,
                            topLeft = Offset(sx, 0f),
                            size = Size(pillW, pillH),
                            cornerRadius = corner
                        )
                        drawRoundRect(
                            color = idleBorderColor,
                            topLeft = Offset(sx + halfStroke, halfStroke),
                            size = Size((pillW - strokeW).coerceAtLeast(0f), (pillH - strokeW).coerceAtLeast(0f)),
                            cornerRadius = corner,
                            style = borderStroke
                        )
                    }

                    if (isMerging) {
                        val bridge = kotlin.math.sin(frac * Math.PI.toFloat()).coerceIn(0f, 1f)
                        val lStart = leftIdx * (pillW + gapPx)
                        val lEnd = lStart + pillW
                        val rStart = rightIdx * (pillW + gapPx)
                        val rEnd = rStart + pillW
                        val arcD = minOf(pillH, pillW)
                        val shoulderR = arcD * 0.5f
                        val waistInset = pillH * (0.36f - 0.28f * bridge)
                        val midGapX = (lEnd + rStart) * 0.5f
                        val lShoulderX = (lEnd - shoulderR * 0.65f).coerceAtLeast(lStart + shoulderR)
                        val rShoulderX = (rStart + shoulderR * 0.65f).coerceAtMost(rEnd - shoulderR)

                        liquidMergePath.rewind()
                        liquidMergePath.arcTo(
                            rect = Rect(lStart, 0f, lStart + arcD, pillH),
                            startAngleDegrees = 90f,
                            sweepAngleDegrees = 180f,
                            forceMoveTo = false
                        )
                        liquidMergePath.lineTo(lShoulderX, 0f)
                        liquidMergePath.cubicTo(
                            lEnd, 0f,
                            midGapX - gapPx * 0.35f, waistInset,
                            midGapX, waistInset
                        )
                        liquidMergePath.cubicTo(
                            midGapX + gapPx * 0.35f, waistInset,
                            rStart, 0f,
                            rShoulderX, 0f
                        )
                        liquidMergePath.arcTo(
                            rect = Rect(rEnd - arcD, 0f, rEnd, pillH),
                            startAngleDegrees = -90f,
                            sweepAngleDegrees = 180f,
                            forceMoveTo = false
                        )
                        liquidMergePath.lineTo(rShoulderX, pillH)
                        liquidMergePath.cubicTo(
                            rStart, pillH,
                            midGapX + gapPx * 0.35f, pillH - waistInset,
                            midGapX, pillH - waistInset
                        )
                        liquidMergePath.cubicTo(
                            midGapX - gapPx * 0.35f, pillH - waistInset,
                            lEnd, pillH,
                            lShoulderX, pillH
                        )
                        liquidMergePath.close()

                        drawPath(
                            path = liquidMergePath,
                            color = activeBgColor.copy(alpha = (0.32f + 0.34f * bridge).coerceIn(0f, 0.72f))
                        )
                        drawPath(
                            path = liquidMergePath,
                            color = activeBorderColor.copy(alpha = (0.28f + 0.62f * bridge).coerceIn(0f, 0.90f)),
                            style = borderStroke
                        )

                        val activeX = pos * (pillW + gapPx)
                        drawRoundRect(
                            color = activeBgColor,
                            topLeft = Offset(activeX, 0f),
                            size = Size(pillW, pillH),
                            cornerRadius = corner
                        )
                        drawRoundRect(
                            brush = rimHighlightBrush,
                            topLeft = Offset(activeX, 0f),
                            size = Size(pillW, pillH),
                            cornerRadius = corner,
                            alpha = if (ext.isDark) 0.42f else 0.55f
                        )
                        drawRoundRect(
                            color = activeBorderColor.copy(alpha = 0.85f),
                            topLeft = Offset(activeX + halfStroke, halfStroke),
                            size = Size((pillW - strokeW).coerceAtLeast(0f), (pillH - strokeW).coerceAtLeast(0f)),
                            cornerRadius = corner,
                            style = borderStroke
                        )
                        drawRoundRect(
                            brush = rimHighlightBrush,
                            topLeft = Offset(activeX + halfStroke, halfStroke),
                            size = Size((pillW - strokeW).coerceAtLeast(0f), (pillH - strokeW).coerceAtLeast(0f)),
                            cornerRadius = corner,
                            alpha = 0.82f,
                            style = borderStroke
                        )
                    } else {
                        val bloomH = pillH * 0.10f * lift
                        val bloomW = pillW * 0.05f * lift
                        val activeX = (pos * (pillW + gapPx) - bloomW * 0.5f)
                            .coerceIn(0f, (size.width - (pillW + bloomW)).coerceAtLeast(0f))
                        val activeY = -bloomH * 0.5f
                        val activeW = pillW + bloomW
                        val activeH = pillH + bloomH
                        val activeCorner = CornerRadius(activeH / 2f, activeH / 2f)
                        if (lift > 0.01f) {
                            val haloExpand = 3.5.dp.toPx() * lift
                            drawRoundRect(
                                color = ext.accentCyan.copy(alpha = (if (ext.isDark) 0.24f else 0.16f) * lift),
                                topLeft = Offset(activeX - haloExpand, activeY - haloExpand * 0.5f),
                                size = Size(activeW + haloExpand * 2f, activeH + haloExpand * 1.4f),
                                cornerRadius = CornerRadius(activeH / 2f + haloExpand)
                            )
                        }
                        drawRoundRect(
                            color = activeBgColor,
                            topLeft = Offset(activeX, activeY),
                            size = Size(activeW, activeH),
                            cornerRadius = activeCorner
                        )
                        drawRoundRect(
                            brush = rimHighlightBrush,
                            topLeft = Offset(activeX, activeY),
                            size = Size(activeW, activeH),
                            cornerRadius = activeCorner,
                            alpha = if (ext.isDark) 0.40f else 0.52f
                        )
                        drawRoundRect(
                            color = activeBorderColor.copy(alpha = (0.86f + 0.14f * lift).coerceAtMost(1f)),
                            topLeft = Offset(activeX + halfStroke, activeY + halfStroke),
                            size = Size((activeW - strokeW).coerceAtLeast(0f), (activeH - strokeW).coerceAtLeast(0f)),
                            cornerRadius = activeCorner,
                            style = borderStroke
                        )
                        drawRoundRect(
                            brush = rimHighlightBrush,
                            topLeft = Offset(activeX + halfStroke, activeY + halfStroke),
                            size = Size((activeW - strokeW).coerceAtLeast(0f), (activeH - strokeW).coerceAtLeast(0f)),
                            cornerRadius = activeCorner,
                            alpha = (0.72f + 0.28f * lift).coerceAtMost(1f),
                            style = borderStroke
                        )
                    }
                }
            }
            .then(if (enableTestTags) Modifier.testTag("quick_jump_anchor_bar") else Modifier),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        sections.forEachIndexed { idx, label ->
            val isSelected = if (isScrubbing) scrubHoveredIdx == idx else activeSection == idx
            val pillText = if (isSelected) {
                if (ext.isDark) Color.White else ext.accentCyan
            } else {
                ext.textSecondary
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = if (isLargeFont) 48.dp else 44.dp)
                    .clip(RoundedCornerShape(50))
                    .semantics {
                        role = androidx.compose.ui.semantics.Role.Tab
                        selected = activeSection == idx
                        contentDescription = label
                        onClick {
                            PremiumHaptics.magneticSnap(view)
                            latestOnSelectSection(idx)
                            true
                        }
                    }
                    .padding(horizontal = if (isLargeFont) 4.dp else 6.dp, vertical = 8.dp)
                    .then(if (enableTestTags) Modifier.testTag("quick_jump_pill_$idx") else Modifier),
                contentAlignment = Alignment.Center
            ) {
                AutoResizedText(
                    text = label,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 11.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                    ),
                    minFontSize = if (isLargeFont) 10.sp else 8.5.sp,
                    color = pillText,
                    maxLines = if (isLargeFont) 2 else 1,
                    softWrap = isLargeFont,
                    textAlign = TextAlign.Center,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
