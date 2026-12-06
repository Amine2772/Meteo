package fr.meteomeru.app.ui.components

import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
 * Guarantees strictly monotonic convergence in <= 3 layout passes (zero risk of infinite relayout / ANR).
 */
private const val MAX_SHRINK_STEPS = 3

/**
 * Pure monotonic next-size helper for [AutoResizedText].
 * Strictly decreases font size when overflowing and never grows upwards, eliminating any
 * possible width-bucket oscillation loop inside weighted Rows or AnimatedContent containers.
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
 * Dynamically resizes single-line or bounded multi-line text so long city names,
 * model badges, and weather metrics scale down smoothly instead of overlapping
 * or truncating abruptly on smaller screens.
 *
 * ANR-safe guarantees:
 * - Strictly monotonic shrink only (never grows font size in `onTextLayout`).
 * - Hard cap of [MAX_SHRINK_STEPS] passes per text key (0 risk of Row/AnimatedContent oscillation).
 * - Zero global mutable cache feedback loops across sibling containers.
 */
@Composable
fun AutoResizedText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    style: TextStyle = LocalTextStyle.current,
    maxLines: Int = 1,
    minFontSize: TextUnit = 10.sp,
    stepFactor: Float = 0.90f,
    softWrap: Boolean = maxLines > 1,
    textAlign: TextAlign? = null,
    fontWeight: FontWeight? = null,
    overflow: TextOverflow = TextOverflow.Ellipsis
) {
    val targetFontSize = if (style.fontSize.isSpecified) style.fontSize else 14.sp

    val baseCacheKey = remember(text, targetFontSize, minFontSize, maxLines) {
        var result = text.hashCode()
        result = 31 * result + targetFontSize.value.toBits()
        result = 31 * result + minFontSize.value.toBits()
        result = 31 * result + maxLines
        result
    }

    val initialFontSize = remember(baseCacheKey) {
        val len = text.length
        val preScale = when {
            maxLines == 1 && len > 28 -> 0.80f
            maxLines == 1 && len > 22 -> 0.87f
            maxLines == 1 && len > 17 -> 0.94f
            else -> 1.0f
        }
        (targetFontSize.value * preScale).coerceAtLeast(minFontSize.value).sp
    }

    var resizedFontSize by remember(baseCacheKey) { mutableStateOf(initialFontSize) }
    val shrinkAttemptsRef = remember(baseCacheKey) { IntArray(1) }

    val mergedStyle = remember(style, resizedFontSize, fontWeight) {
        if (resizedFontSize == style.fontSize && (fontWeight == null || fontWeight == style.fontWeight)) {
            style
        } else {
            style.copy(
                fontSize = resizedFontSize,
                fontWeight = fontWeight ?: style.fontWeight
            )
        }
    }

    Text(
        text = text,
        color = color,
        modifier = modifier,
        maxLines = maxLines,
        softWrap = softWrap,
        overflow = overflow,
        textAlign = textAlign,
        style = mergedStyle,
        onTextLayout = { result ->
            val attempts = shrinkAttemptsRef[0]
            val nextSize = computeNextAutoResizedFontSize(
                currentSp = resizedFontSize.value,
                minSp = minFontSize.value,
                didOverflowWidth = result.didOverflowWidth,
                didOverflowHeight = result.didOverflowHeight,
                measuredWidthPx = result.size.width,
                unconstrainedWidthPx = result.multiParagraph.width,
                stepFactor = stepFactor,
                attemptsSoFar = attempts
            )
            if (nextSize != null) {
                shrinkAttemptsRef[0] = attempts + 1
                resizedFontSize = nextSize.sp
            }
        }
    )
}
