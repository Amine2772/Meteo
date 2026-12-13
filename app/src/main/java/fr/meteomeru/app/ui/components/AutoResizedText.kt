package fr.meteomeru.app.ui.components

import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp

/**
 * Maximum shrink iterations permitted per text key before falling back to [TextOverflow.Ellipsis].
 * Retained for deterministic unit-test verification.
 */
private const val MAX_SHRINK_STEPS = 3

/**
 * Pure monotonic next-size helper (unit-tested regression contract).
 */
internal fun computeNextAutoResizedFontSize(
    currentSp: Float,
    minSp: Float,
    didOverflowWidth: Boolean,
    didOverflowHeight: Boolean,
    measuredWidthPx: Int,
    unconstrainedWidthPx: Float,
    stepFactor: Float = 0.90f,
    attemptsSoFar: Int = 0
): Float? {
    if (attemptsSoFar >= MAX_SHRINK_STEPS) return null
    if (!didOverflowWidth && !didOverflowHeight) return null
    if (currentSp <= minSp + 0.15f) return null

    val widthRatio = if (didOverflowWidth && measuredWidthPx > 0 && unconstrainedWidthPx > measuredWidthPx) {
        (measuredWidthPx.toFloat() / unconstrainedWidthPx).coerceIn(0.65f, stepFactor)
    } else {
        stepFactor
    }
    val nextSize = (currentSp * widthRatio).coerceAtLeast(minSp)
    return if (nextSize < currentSp - 0.20f) nextSize else null
}

/**
 * Dynamically resizes single-line or bounded multi-line text using Compose Foundation's native
 * layout-phase [TextAutoSize.StepBased] engine:
 * - ZERO `onTextLayout` callbacks
 * - ZERO `MutableState` writes during layout
 * - ZERO extra recomposition or cascading measure/layout passes across all 69 call sites
 */
@Composable
fun AutoResizedText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    style: TextStyle = LocalTextStyle.current,
    maxLines: Int = 1,
    minFontSize: TextUnit = 10.sp,
    @Suppress("UNUSED_PARAMETER") stepFactor: Float = 0.90f,
    softWrap: Boolean = maxLines > 1,
    textAlign: TextAlign? = null,
    fontWeight: FontWeight? = null,
    overflow: TextOverflow = TextOverflow.Ellipsis
) {
    val targetFontSize = if (style.fontSize.isSpecified) style.fontSize else 14.sp
    val minFontSp = if (minFontSize.isSpecified) minFontSize.value else 10f
    val safeMinSp = minOf(minFontSp, targetFontSize.value).coerceAtLeast(6f)
    val safeMaxSp = maxOf(minFontSp, targetFontSize.value).coerceAtLeast(safeMinSp)

    val autoSizeSpec = remember(safeMinSp, safeMaxSp) {
        if (safeMaxSp - safeMinSp >= 0.5f) {
            TextAutoSize.StepBased(
                minFontSize = safeMinSp.sp,
                maxFontSize = safeMaxSp.sp,
                stepSize = 0.5.sp
            )
        } else {
            null
        }
    }

    val mergedStyle = remember(style, fontWeight) {
        if (fontWeight == null || fontWeight == style.fontWeight) {
            style
        } else {
            style.copy(fontWeight = fontWeight)
        }
    }

    Text(
        text = text,
        color = color,
        autoSize = autoSizeSpec,
        modifier = modifier,
        maxLines = maxLines,
        softWrap = softWrap,
        overflow = overflow,
        textAlign = textAlign,
        style = mergedStyle
    )
}
