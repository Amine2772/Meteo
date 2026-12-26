package fr.meteomeru.app.ui.util

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Shared zero-per-frame-allocation rounded card background + border modifier.
 * Caches [CornerRadius], [Offset], [Size], and [Stroke] strictly inside [drawWithCache]
 * so `onDrawBehind` allocates zero objects at 120 Hz.
 */
fun Modifier.roundedCardSurface(
    backgroundColor: Color,
    borderColor: Color,
    cornerRadius: Dp = 20.dp,
    borderWidth: Dp = 1.dp
): Modifier = this.drawWithCache {
    val cr = CornerRadius(cornerRadius.toPx())
    val sw = borderWidth.toPx()
    val hs = sw / 2f
    val borderTopLeft = Offset(hs, hs)
    val borderSize = Size((size.width - sw).coerceAtLeast(0f), (size.height - sw).coerceAtLeast(0f))
    val borderStroke = Stroke(width = sw)
    onDrawBehind {
        drawRoundRect(color = backgroundColor, cornerRadius = cr)
        drawRoundRect(
            color = borderColor,
            topLeft = borderTopLeft,
            size = borderSize,
            cornerRadius = cr,
            style = borderStroke
        )
    }
}

/**
 * Unified Liquid Glass card surface with coherent corner radius, subtle translucent sheen fill,
 * and specular top-to-bottom light/dark border.
 * All geometry, [Brush], and [Stroke] instances are cached strictly inside [drawWithCache]
 * for zero per-frame allocations at 120 Hz.
 */
fun Modifier.liquidGlassCard(
    backgroundColor: Color,
    borderColor: Color,
    isDark: Boolean,
    cornerRadius: Dp = 22.dp,
    borderWidth: Dp = 1.15.dp,
    specularHighlightAlpha: Float = if (isDark) 0.62f else 0.95f,
    enableWeatherPhysics: Boolean = false
): Modifier = this.drawWithCache {
    val cr = CornerRadius(cornerRadius.toPx())
    val sw = borderWidth.toPx()
    val hs = sw / 2f
    val borderTopLeft = Offset(hs, hs)
    val borderSize = Size((size.width - sw).coerceAtLeast(0f), (size.height - sw).coerceAtLeast(0f))
    val borderStroke = Stroke(width = sw)

    val innerInset = sw + 1.dp.toPx()
    val innerCr = CornerRadius((cornerRadius.toPx() - innerInset).coerceAtLeast(0f))
    val innerTopLeft = Offset(innerInset, innerInset)
    val innerSize = Size(
        (size.width - innerInset * 2f).coerceAtLeast(0f),
        (size.height - innerInset * 2f).coerceAtLeast(0f)
    )
    val innerStroke = Stroke(width = 0.85.dp.toPx())

    val safeW = size.width.coerceAtLeast(1f)
    val safeH = size.height.coerceAtLeast(1f)

    // Diagonal curved glass gloss reflection (bright top-left specular -> clear mid -> soft bottom-right caustic)
    val fillSheenBrush = Brush.linearGradient(
        colorStops = arrayOf(
            0.0f to Color.White.copy(alpha = if (isDark) 0.16f else 0.48f),
            0.38f to Color.Transparent,
            0.82f to Color.Transparent,
            1.0f to Color.White.copy(alpha = if (isDark) 0.07f else 0.20f)
        ),
        start = Offset.Zero,
        end = Offset(safeW * 0.85f, safeH)
    )

    val innerRimBrush = Brush.verticalGradient(
        colorStops = arrayOf(
            0.0f to Color.White.copy(alpha = if (isDark) 0.12f else 0.30f),
            0.45f to Color.Transparent,
            1.0f to Color.White.copy(alpha = if (isDark) 0.04f else 0.12f)
        ),
        startY = 0f,
        endY = safeH
    )

    // Diagonal chrome-prismatic Liquid Glass bezel (specular white -> icy cyan -> crystal mid -> silver-lavender -> white catchlight)
    val specularTopAlpha = specularHighlightAlpha.coerceIn(0f, 1f)
    val borderBrush = Brush.linearGradient(
        colorStops = arrayOf(
            0.00f to Color.White.copy(alpha = specularTopAlpha),
            0.20f to Color(0xFF93E5FF).copy(alpha = if (isDark) 0.36f else 0.44f),
            0.50f to borderColor.copy(alpha = if (isDark) 0.20f else 0.24f),
            0.80f to Color(0xFFC4B5FD).copy(alpha = if (isDark) 0.24f else 0.26f),
            1.00f to Color.White.copy(alpha = if (isDark) 0.44f else 0.76f)
        ),
        start = Offset.Zero,
        end = Offset(safeW, safeH)
    )

    onDrawBehind {
        drawRoundRect(color = backgroundColor, cornerRadius = cr)
        drawRoundRect(brush = fillSheenBrush, cornerRadius = cr)
        drawRoundRect(
            brush = innerRimBrush,
            topLeft = innerTopLeft,
            size = innerSize,
            cornerRadius = innerCr,
            style = innerStroke
        )
        drawRoundRect(
            brush = borderBrush,
            topLeft = borderTopLeft,
            size = borderSize,
            cornerRadius = cr,
            style = borderStroke
        )
    }
}.let { modifier ->
    if (enableWeatherPhysics) modifier.weatherCardPhysicsOverlay(cornerRadius = cornerRadius) else modifier
}
