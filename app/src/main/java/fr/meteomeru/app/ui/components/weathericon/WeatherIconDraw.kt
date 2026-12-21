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
import kotlin.math.PI
import kotlin.math.sin

// =========================================================================
// PURE GPU DRAW PASS (Zero Allocations per Frame) & APP BRAND LOGO BADGE
// =========================================================================

internal fun DrawScope.drawCachedWeatherScene(
    scene: CachedWeatherScene,
    elapsedSec: Float = 0f,
    isAnimated: Boolean = false
) {
    val cloudOffsetY = if (isAnimated) sin(elapsedSec * 0.92f) * (size.height * 0.016f) else 0f
    val backCloudOffsetY = if (isAnimated) sin(elapsedSec * 0.68f + 1.4f) * (size.height * 0.012f) else 0f
    val celestialScale = if (isAnimated) 1f + sin(elapsedSec * 0.85f) * 0.032f else 1f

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
            val twinkle = if (isAnimated) {
                (0.55f + 0.45f * sin(elapsedSec * (1.8f + i * 0.7f) + i * 2.1f)).coerceIn(0.25f, 1f)
            } else 1f
            drawCircle(brush = st.glowBrush, radius = st.glowRadius, center = st.center, alpha = twinkle)
            drawPath(path = st.path, color = st.fillColor, alpha = twinkle, style = Fill)
        }
    }

    // 2. Rear secondary cloud (Overcast — gentle out-of-phase parallax)
    scene.backCloud?.let { cloud ->
        translate(top = backCloudOffsetY) {
            drawCachedCloud(cloud)
        }
    }

    // 3. Raindrops & Snowflakes (continuous downward fall with smooth fade-in/out when animated!)
    if (scene.drops.isNotEmpty()) {
        val travel = size.height * 0.14f
        val tiltX = -0.2679f // tan(-15°) so drops fall straight along their slant axis
        for (i in scene.drops.indices) {
            val d = scene.drops[i]
            if (!isAnimated) {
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
            } else {
                val t = (elapsedSec * 1.05f + i * 0.34f) % 1f
                val alphaEnv = when {
                    t < 0.22f -> t / 0.22f
                    t > 0.70f -> (1f - t) / 0.30f
                    else -> 1f
                }.coerceIn(0f, 1f)
                val dy = (t - 0.18f) * travel
                val dx = -dy * tiltX
                translate(left = dx, top = dy) {
                    rotate(degrees = -15f, pivot = d.pivot) {
                        drawPath(path = d.path, brush = d.brush, alpha = alphaEnv, style = Fill)
                        drawLine(
                            color = Color.White.copy(alpha = 0.65f * alphaEnv),
                            start = d.highlightStart,
                            end = d.highlightEnd,
                            strokeWidth = d.highlightStroke.width,
                            cap = StrokeCap.Round
                        )
                    }
                }
            }
        }
    }

    if (scene.flakes.isNotEmpty()) {
        val travel = size.height * 0.15f
        for (i in scene.flakes.indices) {
            if (!isAnimated) {
                drawCachedSnowflake(scene.flakes[i])
            } else {
                val t = (elapsedSec * 0.40f + i * 0.33f) % 1f
                val alphaEnv = when {
                    t < 0.20f -> t / 0.20f
                    t > 0.72f -> (1f - t) / 0.28f
                    else -> 1f
                }.coerceIn(0f, 1f)
                val dy = (t - 0.18f) * travel
                val swayX = sin(t * 2f * PI.toFloat() + i * 2.1f) * (size.width * 0.025f)
                translate(left = swayX, top = dy) {
                    drawCachedSnowflake(scene.flakes[i], alpha = alphaEnv)
                }
            }
        }
    }

    // 4. Front primary sculptural cloud
    scene.frontCloud?.let { cloud ->
        translate(top = cloudOffsetY) {
            drawCachedCloud(cloud)
        }
    }

    // 5. Lightning Bolt (calm rest state + natural double-flash pulse every 4.6s)
    scene.bolt?.let { bolt ->
        val boltGlowAlpha = if (isAnimated) {
            val c = elapsedSec % 4.6f
            when {
                c in 0.40f..0.56f -> 0.55f + 0.45f * sin((c - 0.40f) / 0.16f * PI.toFloat())
                c in 0.64f..0.76f -> 0.45f + 0.45f * sin((c - 0.64f) / 0.12f * PI.toFloat())
                else -> 0.38f
            }
        } else 1f
        drawPath(path = bolt.path, color = bolt.glowColor.copy(alpha = bolt.glowColor.alpha * boltGlowAlpha), style = bolt.glowStroke)
        drawPath(path = bolt.path, brush = bolt.bodyBrush, style = Fill)
    }

    // 6. Translucent Fog / Mist Ribbons (opposing calm horizontal drift)
    if (scene.mistRibbons.isNotEmpty()) {
        for (i in scene.mistRibbons.indices) {
            val r = scene.mistRibbons[i]
            val horizontalDrift = if (isAnimated) {
                val amp = size.width * 0.035f
                if (i % 2 == 0) sin(elapsedSec * 0.65f + i) * amp else -sin(elapsedSec * 0.55f + i * 1.4f) * amp
            } else 0f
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

private fun DrawScope.drawCachedSnowflake(flake: CachedSnowflake, alpha: Float = 1f) {
    val cx = flake.cx
    val cy = flake.cy
    val r = flake.radius
    val sw = flake.strokeWidth
    val col = flake.color.copy(alpha = flake.color.alpha * alpha)
    val subCol = flake.color.copy(alpha = flake.color.alpha * 0.85f * alpha)

    for (i in 0 until 3) {
        val dx = r * FLAKE_COS[i]
        val dy = r * FLAKE_SIN[i]
        drawLine(
            color = col,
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
                color = subCol,
                start = Offset(cx + bx + px, cy + by + py),
                end = Offset(cx + dx * 0.84f, cy + dy * 0.84f),
                strokeWidth = sw * 0.72f,
                cap = StrokeCap.Round
            )
            drawLine(
                color = subCol,
                start = Offset(cx + bx - px, cy + by - py),
                end = Offset(cx + dx * 0.84f, cy + dy * 0.84f),
                strokeWidth = sw * 0.72f,
                cap = StrokeCap.Round
            )
            drawLine(
                color = subCol,
                start = Offset(cx - bx + px, cy - by + py),
                end = Offset(cx - dx * 0.84f, cy - dy * 0.84f),
                strokeWidth = sw * 0.72f,
                cap = StrokeCap.Round
            )
            drawLine(
                color = subCol,
                start = Offset(cx - bx - px, cy - by - py),
                end = Offset(cx - dx * 0.84f, cy - dy * 0.84f),
                strokeWidth = sw * 0.72f,
                cap = StrokeCap.Round
            )
        }
    }
    drawCircle(color = flake.coreColor.copy(alpha = flake.coreColor.alpha * alpha), radius = r * 0.24f, center = Offset(cx, cy))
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
