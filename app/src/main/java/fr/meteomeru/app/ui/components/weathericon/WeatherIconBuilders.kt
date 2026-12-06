package fr.meteomeru.app.ui.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke

// =========================================================================
// SCENE BUILDER (Executed strictly inside drawWithCache — ZERO frame GC)
// =========================================================================

internal fun buildCachedWeatherScene(
    w: Float,
    h: Float,
    weatherCode: Int,
    isDay: Boolean,
    isDark: Boolean,
    isCompact: Boolean
): CachedWeatherScene {
    return when (weatherCode) {
        // 0: Clear Sky (Day Sun / Night Crescent)
        0 -> if (isDay) {
            CachedWeatherScene(
                sun = buildSun(
                    center = Offset(w * 0.50f, h * 0.50f),
                    radius = w * (if (isCompact) 0.30f else 0.28f),
                    isDark = isDark,
                    isCompact = isCompact
                )
            )
        } else {
            CachedWeatherScene(
                moon = buildMoon(
                    center = Offset(w * 0.50f, h * 0.50f),
                    radius = w * (if (isCompact) 0.32f else 0.30f),
                    isDark = isDark,
                    isCompact = isCompact,
                    starCount = if (isCompact) 1 else 2,
                    w = w,
                    h = h
                )
            )
        }

        // 1, 2: Mainly Clear / Partly Cloudy
        1, 2 -> if (isDay) {
            CachedWeatherScene(
                sun = buildSun(
                    center = Offset(w * 0.64f, h * 0.36f),
                    radius = w * 0.22f,
                    isDark = isDark,
                    isCompact = isCompact
                ),
                frontCloud = buildCloud(
                    cx = w * 0.46f,
                    cy = h * 0.62f,
                    cloudW = w * 0.78f,
                    cloudH = h * 0.46f,
                    tone = CloudTone.PEARL_DAY,
                    isDark = isDark,
                    isCompact = isCompact
                )
            )
        } else {
            CachedWeatherScene(
                moon = buildMoon(
                    center = Offset(w * 0.65f, h * 0.34f),
                    radius = w * 0.22f,
                    isDark = isDark,
                    isCompact = isCompact,
                    starCount = 1,
                    w = w,
                    h = h
                ),
                frontCloud = buildCloud(
                    cx = w * 0.46f,
                    cy = h * 0.63f,
                    cloudW = w * 0.78f,
                    cloudH = h * 0.46f,
                    tone = CloudTone.SILVER_NIGHT,
                    isDark = isDark,
                    isCompact = isCompact
                )
            )
        }

        // 3: Overcast (Layered Pearl / Silver Clouds)
        3 -> if (isDay) {
            CachedWeatherScene(
                backCloud = if (!isCompact) {
                    buildCloud(
                        cx = w * 0.59f,
                        cy = h * 0.41f,
                        cloudW = w * 0.64f,
                        cloudH = h * 0.38f,
                        tone = CloudTone.SLATE_RAIN,
                        isDark = isDark,
                        isCompact = true
                    )
                } else {
                    buildCloud(
                        cx = w * 0.58f,
                        cy = h * 0.42f,
                        cloudW = w * 0.60f,
                        cloudH = h * 0.35f,
                        tone = CloudTone.SLATE_RAIN,
                        isDark = isDark,
                        isCompact = true
                    )
                },
                frontCloud = buildCloud(
                    cx = w * 0.45f,
                    cy = h * 0.59f,
                    cloudW = w * 0.80f,
                    cloudH = h * 0.47f,
                    tone = CloudTone.PEARL_DAY,
                    isDark = isDark,
                    isCompact = isCompact
                )
            )
        } else {
            CachedWeatherScene(
                moon = if (!isCompact) {
                    buildMoon(
                        center = Offset(w * 0.72f, h * 0.27f),
                        radius = w * 0.15f,
                        isDark = isDark,
                        isCompact = true,
                        starCount = 1,
                        w = w,
                        h = h
                    )
                } else null,
                backCloud = buildCloud(
                    cx = w * 0.58f,
                    cy = h * 0.42f,
                    cloudW = w * 0.64f,
                    cloudH = h * 0.38f,
                    tone = CloudTone.VELVET_STORM,
                    isDark = isDark,
                    isCompact = true
                ),
                frontCloud = buildCloud(
                    cx = w * 0.45f,
                    cy = h * 0.60f,
                    cloudW = w * 0.80f,
                    cloudH = h * 0.47f,
                    tone = CloudTone.SILVER_NIGHT,
                    isDark = isDark,
                    isCompact = isCompact
                )
            )
        }

        // 45, 48: Fog & Mist
        45, 48 -> CachedWeatherScene(
            moon = if (!isDay && !isCompact) {
                buildMoon(
                    center = Offset(w * 0.70f, h * 0.25f),
                    radius = w * 0.15f,
                    isDark = isDark,
                    isCompact = true,
                    starCount = 0,
                    w = w,
                    h = h
                )
            } else null,
            frontCloud = buildCloud(
                cx = w * 0.50f,
                cy = h * 0.40f,
                cloudW = w * 0.76f,
                cloudH = h * 0.43f,
                tone = if (isDay) CloudTone.PEARL_DAY else CloudTone.SILVER_NIGHT,
                isDark = isDark,
                isCompact = isCompact
            ),
            mistRibbons = buildMistRibbons(w, h, isDark, isCompact)
        )

        // 51, 53, 55, 56, 57, 80: Light Drizzle / Showers
        51, 53, 55, 56, 57, 80 -> if (isDay) {
            CachedWeatherScene(
                sun = buildSun(
                    center = Offset(w * 0.67f, h * 0.30f),
                    radius = w * 0.18f,
                    isDark = isDark,
                    isCompact = isCompact
                ),
                frontCloud = buildCloud(
                    cx = w * 0.47f,
                    cy = h * 0.49f,
                    cloudW = w * 0.76f,
                    cloudH = h * 0.43f,
                    tone = CloudTone.PEARL_DAY,
                    isDark = isDark,
                    isCompact = isCompact
                ),
                drops = buildRaindrops(w, h, topY = h * 0.69f, isDark = isDark, isCompact = isCompact, heavy = false)
            )
        } else {
            CachedWeatherScene(
                moon = buildMoon(
                    center = Offset(w * 0.68f, h * 0.28f),
                    radius = w * 0.18f,
                    isDark = isDark,
                    isCompact = true,
                    starCount = if (isCompact) 0 else 1,
                    w = w,
                    h = h
                ),
                frontCloud = buildCloud(
                    cx = w * 0.47f,
                    cy = h * 0.49f,
                    cloudW = w * 0.76f,
                    cloudH = h * 0.43f,
                    tone = CloudTone.SILVER_NIGHT,
                    isDark = isDark,
                    isCompact = isCompact
                ),
                drops = buildRaindrops(w, h, topY = h * 0.69f, isDark = isDark, isCompact = isCompact, heavy = false)
            )
        }

        // 61, 63, 65, 66, 67, 81, 82: Steady / Heavy Rain
        61, 63, 65, 66, 67, 81, 82 -> CachedWeatherScene(
            moon = if (!isDay && !isCompact) {
                buildMoon(
                    center = Offset(w * 0.70f, h * 0.25f),
                    radius = w * 0.15f,
                    isDark = isDark,
                    isCompact = true,
                    starCount = 0,
                    w = w,
                    h = h
                )
            } else null,
            frontCloud = buildCloud(
                cx = w * 0.50f,
                cy = h * 0.43f,
                cloudW = w * 0.80f,
                cloudH = h * 0.45f,
                tone = if (isDay) CloudTone.SLATE_RAIN else CloudTone.SILVER_NIGHT,
                isDark = isDark,
                isCompact = isCompact
            ),
            drops = buildRaindrops(w, h, topY = h * 0.66f, isDark = isDark, isCompact = isCompact, heavy = true)
        )

        // 71, 73, 75, 77, 85, 86: Snow
        71, 73, 75, 77, 85, 86 -> CachedWeatherScene(
            moon = if (!isDay && !isCompact) {
                buildMoon(
                    center = Offset(w * 0.70f, h * 0.25f),
                    radius = w * 0.15f,
                    isDark = isDark,
                    isCompact = true,
                    starCount = 0,
                    w = w,
                    h = h
                )
            } else null,
            frontCloud = buildCloud(
                cx = w * 0.50f,
                cy = h * 0.42f,
                cloudW = w * 0.79f,
                cloudH = h * 0.44f,
                tone = if (isDay) CloudTone.PEARL_DAY else CloudTone.SILVER_NIGHT,
                isDark = isDark,
                isCompact = isCompact
            ),
            flakes = buildSnowflakes(w, h, isDark = isDark, isCompact = isCompact)
        )

        // 95, 96, 99: Thunderstorm
        95, 96, 99 -> CachedWeatherScene(
            frontCloud = buildCloud(
                cx = w * 0.50f,
                cy = h * 0.40f,
                cloudW = w * 0.82f,
                cloudH = h * 0.45f,
                tone = CloudTone.VELVET_STORM,
                isDark = isDark,
                isCompact = isCompact
            ),
            bolt = buildLightningBolt(w, h, cloudBottomY = h * 0.56f, isCompact = isCompact),
            drops = if (!isCompact) {
                buildStormSideDrops(w, h, topY = h * 0.68f, isDark = isDark)
            } else emptyList()
        )

        // Fallback: Partly Cloudy
        else -> CachedWeatherScene(
            sun = if (isDay) buildSun(Offset(w * 0.64f, h * 0.36f), w * 0.22f, isDark, isCompact) else null,
            moon = if (!isDay) buildMoon(Offset(w * 0.65f, h * 0.34f), w * 0.22f, isDark, isCompact, 1, w, h) else null,
            frontCloud = buildCloud(
                cx = w * 0.46f,
                cy = h * 0.62f,
                cloudW = w * 0.78f,
                cloudH = h * 0.46f,
                tone = if (isDay) CloudTone.PEARL_DAY else CloudTone.SILVER_NIGHT,
                isDark = isDark,
                isCompact = isCompact
            )
        )
    }
}

private fun buildSun(
    center: Offset,
    radius: Float,
    isDark: Boolean,
    isCompact: Boolean
): CachedSun {
    val haloRadius = radius * (if (isCompact) 1.55f else 1.75f)
    val haloBrush = Brush.radialGradient(
        colors = if (isDark) {
            listOf(Color(0x66FDE047), Color(0x2EF59E0B), Color.Transparent)
        } else {
            listOf(Color(0x52F59E0B), Color(0x22FB923C), Color.Transparent)
        },
        center = center,
        radius = haloRadius
    )
    val lightPoint = Offset(center.x - radius * 0.28f, center.y - radius * 0.28f)
    val orbBrush = Brush.radialGradient(
        colors = if (isDark) {
            listOf(Color(0xFFFFFBEB), Color(0xFFFDE047), Color(0xFFF59E0B), Color(0xFFEA580C))
        } else {
            listOf(Color(0xFFFFF9DB), Color(0xFFFACC15), Color(0xFFF59E0B), Color(0xFFD97706))
        },
        center = lightPoint,
        radius = radius * 1.38f
    )
    val specRadius = radius * 0.46f
    val specBrush = Brush.radialGradient(
        colors = listOf(Color.White.copy(alpha = 0.62f), Color.Transparent),
        center = lightPoint,
        radius = specRadius
    )
    return CachedSun(center, radius, haloRadius, haloBrush, orbBrush, lightPoint, specRadius, specBrush)
}

private fun buildMoon(
    center: Offset,
    radius: Float,
    isDark: Boolean,
    isCompact: Boolean,
    starCount: Int,
    w: Float,
    h: Float
): CachedMoon {
    val outer = Path().apply {
        addOval(Rect(center.x - radius, center.y - radius, center.x + radius, center.y + radius))
    }
    val cutoutRadius = radius * 0.84f
    val cutoutCenter = Offset(center.x - radius * 0.32f, center.y - radius * 0.22f)
    val inner = Path().apply {
        addOval(
            Rect(
                cutoutCenter.x - cutoutRadius,
                cutoutCenter.y - cutoutRadius,
                cutoutCenter.x + cutoutRadius,
                cutoutCenter.y + cutoutRadius
            )
        )
    }
    val crescent = Path().apply { op(outer, inner, PathOperation.Difference) }

    val haloRadius = radius * 1.55f
    val haloBrush = Brush.radialGradient(
        colors = if (isDark) {
            listOf(Color(0x36E2E8F0), Color(0x18818CF8), Color.Transparent)
        } else {
            listOf(Color(0x33F59E0B), Color(0x1494A3B8), Color.Transparent)
        },
        center = center,
        radius = haloRadius
    )

    val bodyBrush = Brush.linearGradient(
        colors = if (isDark) {
            listOf(Color(0xFFFFFFFF), Color(0xFFF8F4E6), Color(0xFFE2E8F0), Color(0xFFCBD5E1))
        } else {
            listOf(Color(0xFFFEF3C7), Color(0xFFFCD34D), Color(0xFFF59E0B), Color(0xFFD97706))
        },
        start = Offset(center.x - radius * 0.15f, center.y - radius),
        end = Offset(center.x + radius, center.y + radius)
    )

    val rimBrush = Brush.linearGradient(
        colors = if (isDark) {
            listOf(Color.White.copy(alpha = 0.80f), Color(0x44E2E8F0), Color.Transparent)
        } else {
            listOf(Color(0x99B45309), Color(0x55D97706), Color.Transparent)
        },
        start = Offset(center.x, center.y - radius),
        end = Offset(center.x + radius, center.y + radius)
    )

    val shadowPath = if (!isDark) {
        Path().apply { addPath(crescent, Offset(0f, radius * 0.08f)) }
    } else null

    val stars = buildList {
        if (starCount >= 1) {
            val s1Center = Offset(center.x - radius * 0.56f, center.y - radius * 0.52f)
            val s1Rad = (radius * 0.21f).coerceAtLeast(w * 0.036f)
            add(buildMicroStar(s1Center, s1Rad, if (isDark) Color(0xFFFFFBEB) else Color(0xFFF59E0B)))
        }
        if (starCount >= 2 && !isCompact) {
            val s2Center = Offset(center.x - radius * 0.18f, center.y - radius * 0.06f)
            val s2Rad = (radius * 0.13f).coerceAtLeast(w * 0.025f)
            add(buildMicroStar(s2Center, s2Rad, if (isDark) Color(0xFFBAE6FD) else Color(0xFF0284C7)))
        }
    }

    return CachedMoon(
        center = center,
        haloRadius = haloRadius,
        haloBrush = haloBrush,
        crescentPath = crescent,
        bodyBrush = bodyBrush,
        rimBrush = rimBrush,
        rimStroke = Stroke(width = (radius * 0.045f).coerceAtLeast(0.8f), cap = StrokeCap.Round),
        shadowPath = shadowPath,
        shadowColor = Color(0x240F172A),
        stars = stars
    )
}

private fun buildMicroStar(center: Offset, r: Float, color: Color): CachedStar {
    val inner = r * 0.22f
    val p = Path().apply {
        moveTo(center.x, center.y - r)
        cubicTo(center.x, center.y - inner, center.x + inner, center.y, center.x + r, center.y)
        cubicTo(center.x + inner, center.y, center.x, center.y + inner, center.x, center.y + r)
        cubicTo(center.x, center.y + inner, center.x - inner, center.y, center.x - r, center.y)
        cubicTo(center.x - inner, center.y, center.x, center.y - inner, center.x, center.y - r)
        close()
    }
    val glowRadius = r * 1.9f
    return CachedStar(
        path = p,
        center = center,
        glowRadius = glowRadius,
        glowBrush = Brush.radialGradient(
            colors = listOf(color.copy(alpha = 0.45f), Color.Transparent),
            center = center,
            radius = glowRadius
        ),
        fillColor = color
    )
}

private fun buildOrganicCloudPath(cx: Float, cy: Float, w: Float, h: Float): Path {
    val left = cx - w * 0.50f
    val top = cy - h * 0.52f
    val bottom = cy + h * 0.46f
    fun px(u: Float) = left + u * w
    fun py(v: Float) = top + v * (bottom - top)

    return Path().apply {
        moveTo(px(0.18f), py(1.00f))
        lineTo(px(0.78f), py(1.00f))
        cubicTo(px(0.91f), py(1.00f), px(1.00f), py(0.86f), px(1.00f), py(0.67f))
        cubicTo(px(1.00f), py(0.50f), px(0.92f), py(0.36f), px(0.82f), py(0.34f))
        cubicTo(px(0.78f), py(0.14f), px(0.66f), py(0.00f), px(0.51f), py(0.00f))
        cubicTo(px(0.36f), py(0.00f), px(0.24f), py(0.16f), px(0.21f), py(0.38f))
        cubicTo(px(0.09f), py(0.40f), px(0.00f), py(0.54f), px(0.00f), py(0.72f))
        cubicTo(px(0.00f), py(0.88f), px(0.08f), py(1.00f), px(0.18f), py(1.00f))
        close()
    }
}

private fun buildCloudRimPath(cx: Float, cy: Float, w: Float, h: Float): Path {
    val left = cx - w * 0.50f
    val top = cy - h * 0.52f
    val bottom = cy + h * 0.46f
    fun px(u: Float) = left + u * w
    fun py(v: Float) = top + v * (bottom - top)

    return Path().apply {
        moveTo(px(0.23f), py(0.37f))
        cubicTo(px(0.27f), py(0.17f), px(0.38f), py(0.03f), px(0.51f), py(0.03f))
        cubicTo(px(0.64f), py(0.03f), px(0.75f), py(0.15f), px(0.79f), py(0.33f))
    }
}

private fun buildCloud(
    cx: Float,
    cy: Float,
    cloudW: Float,
    cloudH: Float,
    tone: CloudTone,
    isDark: Boolean,
    isCompact: Boolean
): CachedCloud {
    val bodyPath = buildOrganicCloudPath(cx, cy, cloudW, cloudH)
    val shadowPath = buildOrganicCloudPath(
        cx = cx,
        cy = cy + cloudH * (if (isDark) 0.08f else 0.10f),
        w = cloudW * 0.96f,
        h = cloudH * 0.96f
    )
    val rimPath = buildCloudRimPath(cx, cy, cloudW, cloudH)
    val topY = cy - cloudH * 0.52f
    val bottomY = cy + cloudH * 0.46f

    val bodyColors = when (tone) {
        CloudTone.PEARL_DAY -> if (isDark) {
            listOf(Color(0xFFFFFFFF), Color(0xFFF8FAFC), Color(0xFFE2E8F0), Color(0xFFCBD5E1))
        } else {
            listOf(Color(0xFFFFFFFF), Color(0xFFF1F5F9), Color(0xFFCBD5E1), Color(0xFF94A3B8))
        }
        CloudTone.SILVER_NIGHT, CloudTone.SLATE_RAIN -> if (isDark) {
            listOf(Color(0xFFE2E8F0), Color(0xFFCBD5E1), Color(0xFF94A3B8), Color(0xFF64748B))
        } else {
            listOf(Color(0xFFCBD5E1), Color(0xFF94A3B8), Color(0xFF64748B), Color(0xFF475569))
        }
        CloudTone.VELVET_STORM -> listOf(
            Color(0xFF94A3B8), Color(0xFF64748B), Color(0xFF334155), Color(0xFF1E293B)
        )
    }

    val bodyBrush = Brush.linearGradient(
        colors = bodyColors,
        start = Offset(cx - cloudW * 0.18f, topY),
        end = Offset(cx + cloudW * 0.16f, bottomY)
    )

    val shadowAlpha = when {
        !isDark && tone == CloudTone.PEARL_DAY -> 0.24f
        !isDark -> 0.20f
        tone == CloudTone.VELVET_STORM -> 0.34f
        else -> 0.26f
    }
    val shadowBrush = Brush.verticalGradient(
        colors = listOf(Color.Transparent, Color(0xFF0F172A).copy(alpha = shadowAlpha)),
        startY = cy,
        endY = bottomY + cloudH * 0.14f
    )

    val rimColor = when (tone) {
        CloudTone.PEARL_DAY -> Color.White.copy(alpha = if (isDark) 0.85f else 0.95f)
        CloudTone.SILVER_NIGHT -> Color.White.copy(alpha = 0.55f)
        CloudTone.SLATE_RAIN -> Color.White.copy(alpha = 0.50f)
        CloudTone.VELVET_STORM -> Color(0xFFCBD5E1).copy(alpha = 0.40f)
    }

    val innerGlowCenter = Offset(cx - cloudW * 0.04f, topY + cloudH * 0.24f)
    val innerGlowRadius = cloudW * 0.36f
    val innerGlowBrush = if (!isCompact) {
        Brush.radialGradient(
            colors = listOf(
                Color.White.copy(alpha = if (tone == CloudTone.PEARL_DAY) 0.42f else 0.22f),
                Color.Transparent
            ),
            center = innerGlowCenter,
            radius = innerGlowRadius
        )
    } else null

    val lightOutlineColor = if (!isDark && tone == CloudTone.PEARL_DAY) Color(0x38475569) else null

    return CachedCloud(
        bodyPath = bodyPath,
        bodyBrush = bodyBrush,
        shadowPath = shadowPath,
        shadowBrush = shadowBrush,
        rimPath = rimPath,
        rimColor = rimColor,
        rimStroke = Stroke(
            width = (cloudW * (if (isCompact) 0.032f else 0.022f)).coerceAtLeast(0.8f),
            cap = StrokeCap.Round
        ),
        innerGlowCenter = innerGlowCenter,
        innerGlowRadius = innerGlowRadius,
        innerGlowBrush = innerGlowBrush,
        lightOutlineColor = lightOutlineColor,
        lightOutlineStroke = lightOutlineColor?.let { Stroke(width = (cloudW * 0.018f).coerceAtLeast(0.75f)) }
    )
}

private fun buildRaindrops(
    w: Float,
    h: Float,
    topY: Float,
    isDark: Boolean,
    isCompact: Boolean,
    heavy: Boolean
): List<CachedDrop> {
    val xs = when {
        isCompact && !heavy -> floatArrayOf(0.36f, 0.56f)
        isCompact -> floatArrayOf(0.30f, 0.50f, 0.70f)
        !heavy -> floatArrayOf(0.30f, 0.49f, 0.68f)
        else -> floatArrayOf(0.26f, 0.42f, 0.58f, 0.74f)
    }
    val yOffsets = when (xs.size) {
        2 -> floatArrayOf(0.00f, 0.05f)
        3 -> floatArrayOf(0.00f, 0.06f, 0.01f)
        else -> floatArrayOf(0.00f, 0.07f, 0.01f, 0.06f)
    }

    val dropW = w * (if (isCompact) 0.056f else 0.044f)
    val dropH = dropW * (if (isCompact) 2.55f else 2.85f)
    val colors = if (isDark) {
        listOf(Color(0xFFE0F2FE), Color(0xFF38BDF8), Color(0xFF0284C7))
    } else {
        listOf(Color(0xFF38BDF8), Color(0xFF0284C7), Color(0xFF0369A1))
    }

    return xs.indices.map { i ->
        val x = w * xs[i]
        val y = topY + h * yOffsets[i]
        val p = Path().apply {
            moveTo(x, y)
            cubicTo(x - dropW * 0.85f, y + dropH * 0.52f, x - dropW * 0.90f, y + dropH * 0.88f, x, y + dropH)
            cubicTo(x + dropW * 0.90f, y + dropH * 0.88f, x + dropW * 0.85f, y + dropH * 0.52f, x, y)
            close()
        }
        CachedDrop(
            pivot = Offset(x, y + dropH * 0.5f),
            path = p,
            brush = Brush.verticalGradient(colors = colors, startY = y, endY = y + dropH),
            highlightStart = Offset(x - dropW * 0.22f, y + dropH * 0.36f),
            highlightEnd = Offset(x - dropW * 0.26f, y + dropH * 0.68f),
            highlightStroke = Stroke(width = (dropW * 0.24f).coerceAtLeast(0.6f), cap = StrokeCap.Round)
        )
    }
}

private fun buildStormSideDrops(w: Float, h: Float, topY: Float, isDark: Boolean): List<CachedDrop> {
    val xs = floatArrayOf(0.28f, 0.74f)
    val dropW = w * 0.036f
    val dropH = dropW * 2.65f
    val colors = if (isDark) {
        listOf(Color(0xCCBAE6FD), Color(0xCC38BDF8), Color(0xCC0284C7))
    } else {
        listOf(Color(0xCC38BDF8), Color(0xCC0284C7), Color(0xCC0369A1))
    }
    return xs.map { fx ->
        val x = w * fx
        val y = topY
        val p = Path().apply {
            moveTo(x, y)
            cubicTo(x - dropW * 0.85f, y + dropH * 0.52f, x - dropW * 0.90f, y + dropH * 0.88f, x, y + dropH)
            cubicTo(x + dropW * 0.90f, y + dropH * 0.88f, x + dropW * 0.85f, y + dropH * 0.52f, x, y)
            close()
        }
        CachedDrop(
            pivot = Offset(x, y + dropH * 0.5f),
            path = p,
            brush = Brush.verticalGradient(colors = colors, startY = y, endY = y + dropH),
            highlightStart = Offset(x - dropW * 0.20f, y + dropH * 0.38f),
            highlightEnd = Offset(x - dropW * 0.24f, y + dropH * 0.66f),
            highlightStroke = Stroke(width = (dropW * 0.22f).coerceAtLeast(0.5f), cap = StrokeCap.Round)
        )
    }
}

private fun buildLightningBolt(w: Float, h: Float, cloudBottomY: Float, isCompact: Boolean): CachedBolt {
    val topY = cloudBottomY - h * 0.02f
    val boltH = h * (if (isCompact) 0.38f else 0.36f)
    val p = Path().apply {
        moveTo(w * 0.55f, topY)
        lineTo(w * 0.38f, topY + boltH * 0.52f)
        lineTo(w * 0.50f, topY + boltH * 0.52f)
        lineTo(w * 0.43f, topY + boltH)
        lineTo(w * 0.64f, topY + boltH * 0.40f)
        lineTo(w * 0.52f, topY + boltH * 0.40f)
        close()
    }
    return CachedBolt(
        path = p,
        bodyBrush = Brush.verticalGradient(
            colors = listOf(Color(0xFFFFFFFF), Color(0xFFFEF08A), Color(0xFFF59E0B)),
            startY = topY,
            endY = topY + boltH
        ),
        glowColor = Color(0x66F59E0B),
        glowStroke = Stroke(
            width = (w * (if (isCompact) 0.055f else 0.045f)).coerceAtLeast(1.2f),
            cap = StrokeCap.Round,
            join = StrokeJoin.Round
        )
    )
}

private fun buildSnowflakes(w: Float, h: Float, isDark: Boolean, isCompact: Boolean): List<CachedSnowflake> {
    val color = if (isDark) Color(0xFFBAE6FD) else Color(0xFF0284C7)
    val core = if (isDark) Color.White else Color(0xFF38BDF8)
    val r = w * (if (isCompact) 0.068f else 0.058f)
    val sw = (w * (if (isCompact) 0.032f else 0.022f)).coerceAtLeast(1.0f)
    val detailed = !isCompact

    return if (isCompact) {
        listOf(
            CachedSnowflake(w * 0.34f, h * 0.74f, r, color, core, sw, detailed = false),
            CachedSnowflake(w * 0.64f, h * 0.78f, r * 0.92f, color, core, sw, detailed = false)
        )
    } else {
        listOf(
            CachedSnowflake(w * 0.31f, h * 0.73f, r * 0.88f, color, core, sw, detailed = detailed),
            CachedSnowflake(w * 0.51f, h * 0.80f, r * 1.05f, color, core, sw, detailed = detailed),
            CachedSnowflake(w * 0.70f, h * 0.73f, r * 0.88f, color, core, sw, detailed = detailed)
        )
    }
}

private fun buildMistRibbons(w: Float, h: Float, isDark: Boolean, isCompact: Boolean): List<CachedMistRibbon> {
    val baseColor = if (isDark) Color(0xFFE2E8F0) else Color(0xFF64748B)
    val sw = (h * (if (isCompact) 0.062f else 0.048f)).coerceAtLeast(1.4f)

    val specs = if (isCompact) {
        listOf(Triple(0.16f, 0.84f, 0.68f), Triple(0.24f, 0.76f, 0.82f))
    } else {
        listOf(Triple(0.14f, 0.84f, 0.64f), Triple(0.22f, 0.90f, 0.75f), Triple(0.18f, 0.76f, 0.86f))
    }

    return specs.mapIndexed { idx, (startFrac, endFrac, yFrac) ->
        val sx = w * startFrac
        val ex = w * endFrac
        val y = h * yFrac
        val alphaPeak = (0.78f - idx * 0.14f).coerceAtLeast(0.42f)
        CachedMistRibbon(
            start = Offset(sx, y),
            end = Offset(ex, y),
            brush = Brush.horizontalGradient(
                colors = listOf(
                    baseColor.copy(alpha = 0.08f),
                    baseColor.copy(alpha = alphaPeak),
                    baseColor.copy(alpha = alphaPeak * 0.9f),
                    baseColor.copy(alpha = 0.08f)
                ),
                startX = sx,
                endX = ex
            ),
            strokeWidth = sw
        )
    }
}
