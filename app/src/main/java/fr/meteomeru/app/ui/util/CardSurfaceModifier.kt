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
    specularHighlightAlpha: Float = if (isDark) 0.48f else 0.90f,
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

    val sheenTop = Color.White.copy(alpha = if (isDark) 0.14f else 0.42f)
    val sheenBottom = Color.White.copy(alpha = if (isDark) 0.045f else 0.14f)
    val fillSheenBrush = Brush.verticalGradient(
        colorStops = arrayOf(
            0.0f to sheenTop,
            0.44f to Color.Transparent,
            1.0f to sheenBottom
        ),
        startY = 0f,
        endY = size.height.coerceAtLeast(1f)
    )

    val innerRimBrush = Brush.verticalGradient(
        colorStops = arrayOf(
            0.0f to Color.White.copy(alpha = if (isDark) 0.10f else 0.28f),
            0.45f to Color.Transparent,
            1.0f to Color.White.copy(alpha = if (isDark) 0.03f else 0.10f)
        ),
        startY = 0f,
        endY = size.height.coerceAtLeast(1f)
    )

    val specularTop = Color.White.copy(alpha = specularHighlightAlpha.coerceIn(0f, 1f))
    val specularMid = borderColor
    val specularBottom = Color.White.copy(alpha = if (isDark) 0.11f else 0.28f)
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
