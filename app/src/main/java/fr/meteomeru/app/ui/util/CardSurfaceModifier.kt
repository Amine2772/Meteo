package fr.meteomeru.app.ui.util

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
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
