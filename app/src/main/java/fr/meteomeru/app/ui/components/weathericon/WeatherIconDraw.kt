package fr.meteomeru.app.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import fr.meteomeru.app.ui.theme.LocalExtendedColors

// =========================================================================
// PURE GPU DRAW PASS (Zero Allocations per Frame) & APP BRAND LOGO BADGE
// =========================================================================

internal fun DrawScope.drawCachedWeatherScene(
    scene: CachedWeatherScene,
    cloudOffsetY: Float,
    celestialScale: Float,
    precipShiftY: Float
) {
    // 1. Sun or Moon behind clouds
    scene.sun?.let { sun ->
        scale(scale = celestialScale, pivot = sun.center) {
            drawCircle(brush = sun.haloBrush, radius = sun.haloRadius, center = sun.center)
        }
        drawCircle(brush = sun.orbBrush, radius = sun.radius, center = sun.center)
        drawCircle(brush = sun.specBrush, radius = sun.specRadius, center = sun.specCenter)
    }

    scene.moon?.let { moon ->
        scale(scale = celestialScale, pivot = moon.center) {
            drawCircle(brush = moon.haloBrush, radius = moon.haloRadius, center = moon.center)
        }
        moon.shadowPath?.let { sp ->
            drawPath(path = sp, color = moon.shadowColor, style = Fill)
        }
        drawPath(path = moon.crescentPath, brush = moon.bodyBrush, style = Fill)
        drawPath(path = moon.crescentPath, brush = moon.rimBrush, style = moon.rimStroke)
        for (i in moon.stars.indices) {
            val st = moon.stars[i]
            drawCircle(brush = st.glowBrush, radius = st.glowRadius, center = st.center)
            drawPath(path = st.path, color = st.fillColor, style = Fill)
        }
    }

    // 2. Rear secondary cloud (Overcast)
    scene.backCloud?.let { cloud ->
        translate(top = -cloudOffsetY * 0.5f) {
            drawCachedCloud(cloud)
        }
    }

    // 3. Raindrops & Snowflakes
    if (scene.drops.isNotEmpty()) {
        translate(top = precipShiftY) {
            for (i in scene.drops.indices) {
                val d = scene.drops[i]
                rotate(degrees = -15f, pivot = d.pivot) {
                    drawPath(path = d.path, brush = d.brush, style = Fill)
                    drawLine(
                        color = Color.White.copy(alpha = 0.65f),
                        start = d.highlightStart,
                        end = d.highlightEnd,
                        strokeWidth = d.highlightStroke.width,
                        cap = StrokeCap.Round
                    )
                }
            }
        }
    }

    if (scene.flakes.isNotEmpty()) {
        translate(top = precipShiftY * 0.7f) {
            for (i in scene.flakes.indices) {
                drawCachedSnowflake(scene.flakes[i])
            }
        }
    }

    // 4. Front primary sculptural cloud
    scene.frontCloud?.let { cloud ->
        translate(top = cloudOffsetY) {
            drawCachedCloud(cloud)
        }
    }

    // 5. Lightning Bolt
    scene.bolt?.let { bolt ->
        drawPath(path = bolt.path, color = bolt.glowColor, style = bolt.glowStroke)
        drawPath(path = bolt.path, brush = bolt.bodyBrush, style = Fill)
    }

    // 6. Translucent Fog / Mist Ribbons
    if (scene.mistRibbons.isNotEmpty()) {
        for (i in scene.mistRibbons.indices) {
            val r = scene.mistRibbons[i]
            val horizontalDrift = if (i % 2 == 0) cloudOffsetY * 0.9f else -cloudOffsetY * 0.9f
            translate(left = horizontalDrift) {
                drawLine(
                    brush = r.brush,
                    start = r.start,
                    end = r.end,
                    strokeWidth = r.strokeWidth,
                    cap = StrokeCap.Round
                )
            }
        }
    }
}

private fun DrawScope.drawCachedCloud(cloud: CachedCloud) {
    drawPath(path = cloud.shadowPath, brush = cloud.shadowBrush, style = Fill)
    drawPath(path = cloud.bodyPath, brush = cloud.bodyBrush, style = Fill)
    cloud.innerGlowBrush?.let { glow ->
        clipPath(cloud.bodyPath) {
            drawCircle(
                brush = glow,
                radius = cloud.innerGlowRadius,
                center = cloud.innerGlowCenter
            )
        }
    }
    drawPath(path = cloud.rimPath, color = cloud.rimColor, style = cloud.rimStroke)
    if (cloud.lightOutlineColor != null && cloud.lightOutlineStroke != null) {
        drawPath(path = cloud.bodyPath, color = cloud.lightOutlineColor, style = cloud.lightOutlineStroke)
    }
}

private fun DrawScope.drawCachedSnowflake(flake: CachedSnowflake) {
    val cx = flake.cx
    val cy = flake.cy
    val r = flake.radius
    val sw = flake.strokeWidth

    for (i in 0 until 3) {
        val dx = r * FLAKE_COS[i]
        val dy = r * FLAKE_SIN[i]
        drawLine(
            color = flake.color,
            start = Offset(cx - dx, cy - dy),
            end = Offset(cx + dx, cy + dy),
            strokeWidth = sw,
            cap = StrokeCap.Round
        )
        if (flake.detailed) {
            val bx = dx * 0.62f
            val by = dy * 0.62f
            val px = -dy * 0.24f
            val py = dx * 0.24f
            drawLine(
                color = flake.color.copy(alpha = 0.85f),
                start = Offset(cx + bx + px, cy + by + py),
                end = Offset(cx + dx * 0.84f, cy + dy * 0.84f),
                strokeWidth = sw * 0.72f,
                cap = StrokeCap.Round
            )
            drawLine(
                color = flake.color.copy(alpha = 0.85f),
                start = Offset(cx + bx - px, cy + by - py),
                end = Offset(cx + dx * 0.84f, cy + dy * 0.84f),
                strokeWidth = sw * 0.72f,
                cap = StrokeCap.Round
            )
            drawLine(
                color = flake.color.copy(alpha = 0.85f),
                start = Offset(cx - bx + px, cy - by + py),
                end = Offset(cx - dx * 0.84f, cy - dy * 0.84f),
                strokeWidth = sw * 0.72f,
                cap = StrokeCap.Round
            )
            drawLine(
                color = flake.color.copy(alpha = 0.85f),
                start = Offset(cx - bx - px, cy - by - py),
                end = Offset(cx - dx * 0.84f, cy - dy * 0.84f),
                strokeWidth = sw * 0.72f,
                cap = StrokeCap.Round
            )
        }
    }
    drawCircle(color = flake.coreColor, radius = r * 0.24f, center = Offset(cx, cy))
}

/**
 * Harmonized Glassmorphic App Logo Badge for TopAppBar and Settings Header.
 */
@Composable
fun AppBrandLogoBadge(
    weatherCode: Int,
    isDay: Boolean,
    badgeSize: Dp = 36.dp,
    iconSize: Dp = 23.dp,
    cornerRadius: Dp = 11.dp,
    modifier: Modifier = Modifier
) {
    val ext = LocalExtendedColors.current
    val isDark = ext.isDark
    val shape = RoundedCornerShape(cornerRadius)

    Box(
        modifier = modifier
            .size(badgeSize)
            .clip(shape)
            .drawWithCache {
                val cr = CornerRadius(cornerRadius.toPx(), cornerRadius.toPx())
                val bgBrush = if (isDark) {
                    Brush.linearGradient(
                        colors = listOf(Color(0xFF0A162C), Color(0xFF142A4E), Color(0xFF1D3B68)),
                        start = Offset.Zero,
                        end = Offset(size.width, size.height)
                    )
                } else {
                    Brush.linearGradient(
                        colors = listOf(Color(0xFFE0F2FE), Color(0xFFBAE6FD), Color(0xFF93C5FD)),
                        start = Offset.Zero,
                        end = Offset(size.width, size.height)
                    )
                }
                val topSheenBrush = Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = if (isDark) 0.16f else 0.55f),
                        Color.Transparent
                    ),
                    startY = 0f,
                    endY = size.height * 0.55f
                )
                onDrawBehind {
                    drawRoundRect(brush = bgBrush, cornerRadius = cr)
                    drawRoundRect(brush = topSheenBrush, cornerRadius = cr)
                }
            }
            .border(
                width = 1.dp,
                brush = remember(isDark, ext.accentCyan) {
                    Brush.linearGradient(
                        colors = if (isDark) {
                            listOf(Color.White.copy(alpha = 0.24f), ext.accentCyan.copy(alpha = 0.42f))
                        } else {
                            listOf(Color.White.copy(alpha = 0.85f), ext.accentCyan.copy(alpha = 0.45f))
                        }
                    )
                },
                shape = shape
            ),
        contentAlignment = Alignment.Center
    ) {
        ModernWeatherIcon(
            weatherCode = weatherCode,
            isDay = isDay,
            size = iconSize,
            animated = false
        )
    }
}
