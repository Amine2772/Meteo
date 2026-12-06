package fr.meteomeru.app.ui.components

import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import java.util.concurrent.ConcurrentHashMap

/**
 * Bounded fast lookup cache of resolved font sizes keyed by
 * (text, targetFontSize, minFontSize, maxLines, widthBucketPx).
 * Including quantized container width prevents narrow pills from shrinking the same word
 * inside wide headers while preserving instant 1-pass cached sizing during LazyColumn scroll.
 */
private const val MAX_FONT_CACHE_ENTRIES = 512
private val RESOLVED_FONT_SIZE_CACHE = ConcurrentHashMap<Int, Float>(256)

private fun computeFontCacheKey(
    baseKey: Int,
    widthBucket: Int
): Int = 31 * baseKey + widthBucket

/**
 * Dynamically resizes single-line or bounded multi-line text so long city names,
 * model badges, and weather metrics scale down smoothly instead of overlapping
 * or truncating abruptly on smaller screens.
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

    var measuredWidthBucket by remember { mutableIntStateOf(-1) }

    val initialFontSize = remember(baseCacheKey, measuredWidthBucket) {
        val cached = if (measuredWidthBucket >= 0) {
            RESOLVED_FONT_SIZE_CACHE[computeFontCacheKey(baseCacheKey, measuredWidthBucket)]
        } else {
            null
        }
        if (cached != null) {
            cached.sp
        } else {
            val len = text.length
            val preScale = when {
                maxLines == 1 && len > 28 -> 0.80f
                maxLines == 1 && len > 22 -> 0.87f
                maxLines == 1 && len > 17 -> 0.94f
                else -> 1.0f
            }
            val computed = (targetFontSize.value * preScale).coerceAtLeast(minFontSize.value)
            computed.sp
        }
    }

    var resizedFontSize by remember(baseCacheKey) {
        mutableStateOf(initialFontSize)
    }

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
            val maxWidthPx = result.layoutInput.constraints.maxWidth
            val bucket = if (maxWidthPx in 1..100_000) maxWidthPx / 20 else 0
            if (measuredWidthBucket != bucket) {
                measuredWidthBucket = bucket
                val cachedForBucket = RESOLVED_FONT_SIZE_CACHE[computeFontCacheKey(baseCacheKey, bucket)]
                if (cachedForBucket != null && kotlin.math.abs(cachedForBucket - resizedFontSize.value) > 0.15f) {
                    resizedFontSize = cachedForBucket.sp
                    return@Text
                }
            }

            val widthKey = computeFontCacheKey(baseCacheKey, bucket)
            if ((result.didOverflowWidth || result.didOverflowHeight) &&
                resizedFontSize.value > minFontSize.value
            ) {
                val widthRatio = if (result.didOverflowWidth && result.size.width > 0 && result.multiParagraph.width > result.size.width) {
                    (result.size.width.toFloat() / result.multiParagraph.width).coerceIn(0.65f, stepFactor)
                } else {
                    stepFactor
                }
                val nextSize = (resizedFontSize.value * widthRatio).coerceAtLeast(minFontSize.value)
                if (nextSize < resizedFontSize.value - 0.15f) {
                    if (RESOLVED_FONT_SIZE_CACHE.size > MAX_FONT_CACHE_ENTRIES) {
                        RESOLVED_FONT_SIZE_CACHE.clear()
                    }
                    RESOLVED_FONT_SIZE_CACHE[widthKey] = nextSize
                    resizedFontSize = nextSize.sp
                }
            } else {
                if (RESOLVED_FONT_SIZE_CACHE.size <= MAX_FONT_CACHE_ENTRIES) {
                    RESOLVED_FONT_SIZE_CACHE.putIfAbsent(widthKey, resizedFontSize.value)
                }
            }
        }
    )
}
