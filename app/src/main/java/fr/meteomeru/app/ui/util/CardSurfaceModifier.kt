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
    borderWidth: Dp = 1.dp,
    specularHighlightAlpha: Float = if (isDark) 0.24f else 0.72f,
    enableWeatherPhysics: Boolean = false
): Modifier = this.drawWithCache {
    val cr = CornerRadius(cornerRadius.toPx())
    val sw = borderWidth.toPx()
    val hs = sw / 2f
    val borderTopLeft = Offset(hs, hs)
    val borderSize = Size((size.width - sw).coerceAtLeast(0f), (size.height - sw).coerceAtLeast(0f))
    val borderStroke = Stroke(width = sw)

    val sheenTop = Color.White.copy(alpha = if (isDark) 0.08f else 0.28f)
    val sheenBottom = Color.White.copy(alpha = 0f)
    val fillSheenBrush = Brush.verticalGradient(
        colors = listOf(sheenTop, sheenBottom),
        startY = 0f,
        endY = (size.height * 0.45f).coerceAtLeast(1f)
    )

    val specularTop = Color.White.copy(alpha = specularHighlightAlpha.coerceIn(0f, 1f))
    val specularMid = borderColor
    val specularBottom = borderColor.copy(alpha = (borderColor.alpha * (if (isDark) 0.55f else 0.70f)).coerceIn(0f, 1f))
    val borderBrush = Brush.verticalGradient(
        colorStops = arrayOf(
            0.0f to specularTop,
            0.35f to specularMid,
            1.0f to specularBottom
        ),
        startY = 0f,
        endY = size.height.coerceAtLeast(1f)
    )

    onDrawBehind {
        drawRoundRect(color = backgroundColor, cornerRadius = cr)
        drawRoundRect(brush = fillSheenBrush, cornerRadius = cr)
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
