package fr.meteomeru.app.ui.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

// Pre-allocated scene geometry constants (0 array allocations per 60/120 Hz draw pass)
private val FLARE_POSITIONS = floatArrayOf(0.26f, 0.44f, 0.66f, 0.88f, 1.12f)
private val FLARE_RADII = floatArrayOf(18f, 34f, 14f, 44f, 24f)
private val FOG_BANK_HEIGHTS = floatArrayOf(0.22f, 0.42f, 0.60f, 0.78f)
private val FOG_BANK_SPEEDS = floatArrayOf(0.18f, -0.24f, 0.32f, -0.20f)
private val FOG_BANK_ALPHAS = floatArrayOf(0.14f, 0.18f, 0.22f, 0.28f)

// =========================================================================
// SHARED VOLUMETRIC 3D DRIFTING CLOUDS (Xiaomi HyperOS multi-depth puffs)
// =========================================================================

internal fun DrawScope.drawVolumetricDriftingClouds(
    width: Float,
    height: Float,
    elapsed: Float,
    clouds: VolumetricCloudClusterPool,
    windSpeedKmh: Double,
    maxClusters: Int,
    bodyColor: Color,
    shadowColor: Color,
    rimColor: Color,
    opacityScale: Float
) {
    val windMul = (0.55f + (windSpeedKmh.toFloat() / 22f).coerceIn(0f, 1.8f))
    val activeCount = maxClusters.coerceAtMost(clouds.count)
    val wrapSpan = width * 1.56f

    for (i in 0 until activeCount) {
        val layer = clouds.depthLayer[i]
        val layerAlpha = when (layer) {
            0 -> 0.52f
            1 -> 0.74f
            else -> 0.92f
        } * opacityScale
        if (layerAlpha <= 0.02f) continue

        val driftX = elapsed * clouds.speed[i] * width * windMul
        val cx = ((clouds.baseX[i] * wrapSpan + driftX) % wrapSpan) - width * 0.28f
        val bobY = sin(elapsed * 0.28f + clouds.phase[i]) * (4f + layer * 2.5f)
        val cy = clouds.baseY[i] * height + bobY

        val baseR = width * 0.125f * clouds.scale[i]
        // Sculpted 5-lobe cumulus cloud silhouette with underside shadow + backlit upper rim
        val lobeShadowA = (layerAlpha * 0.50f).coerceIn(0f, 0.78f)
        val lobeBodyA = (layerAlpha * 0.62f).coerceIn(0f, 0.86f)
        val lobeRimA = (layerAlpha * 0.42f).coerceIn(0f, 0.68f)

        // 1. Soft underside shadow depth
        drawOval(
            color = shadowColor.copy(alpha = lobeShadowA),
            topLeft = Offset(cx - baseR * 1.48f, cy - baseR * 0.14f),
            size = Size(baseR * 2.96f, baseR * 0.92f)
        )

        // 2. Main volumetric cloud lobes (outer soft halo + inner billow)
        drawCircle(color = bodyColor.copy(alpha = lobeBodyA * 0.72f), radius = baseR * 0.92f, center = Offset(cx - baseR * 0.76f, cy + baseR * 0.06f))
        drawCircle(color = bodyColor.copy(alpha = lobeBodyA * 0.88f), radius = baseR * 1.08f, center = Offset(cx, cy - baseR * 0.14f))
        drawCircle(color = bodyColor.copy(alpha = lobeBodyA * 0.76f), radius = baseR * 0.86f, center = Offset(cx + baseR * 0.78f, cy + baseR * 0.08f))
        drawCircle(color = bodyColor.copy(alpha = lobeBodyA * 0.64f), radius = baseR * 0.66f, center = Offset(cx - baseR * 1.26f, cy + baseR * 0.22f))
        drawCircle(color = bodyColor.copy(alpha = lobeBodyA * 0.62f), radius = baseR * 0.64f, center = Offset(cx + baseR * 1.24f, cy + baseR * 0.24f))

        // 3. Upper luminous rim highlight (sunlit or silver moonlit crest)
        drawCircle(
            color = rimColor.copy(alpha = lobeRimA),
            radius = baseR * 0.72f,
            center = Offset(cx - baseR * 0.08f, cy - baseR * 0.36f)
        )
        drawCircle(
            color = rimColor.copy(alpha = lobeRimA * 0.72f),
            radius = baseR * 0.56f,
            center = Offset(cx + baseR * 0.56f, cy - baseR * 0.14f)
        )
    }
}

// =========================================================================
// 1 & 2. SUNNY DAY & GOLDEN HOUR (God-Rays + Xiaomi Optical Lens Flare + Motes)
// =========================================================================

internal fun DrawScope.drawXiaomiSunScene(
    width: Float,
    height: Float,
    elapsed: Float,
    godRayPath: Path,
    bokehPool: AtmosphericBokehPool,
    clouds: VolumetricCloudClusterPool,
    windSpeedKmh: Double,
    isGoldenHour: Boolean,
    isLightTheme: Boolean
) {
    val sunCenter = if (isGoldenHour) {
        Offset(width * 0.80f, height * 0.26f)
    } else {
        Offset(width * 0.84f, height * 0.13f)
    }
    val haloScale = if (isLightTheme) 1.0f else 0.78f
    val breath = 1f + sin(elapsed * 0.65f) * 0.045f

    val outerGlowColor = if (isGoldenHour) Color(0xFFFB923C) else Color(0xFF7DD3FC)
    val midGlowColor = if (isGoldenHour) Color(0xFFFDE047) else Color(0xFFFEF08A)
    val coreColor = if (isGoldenHour) Color(0xFFFFF7ED) else Color(0xFFFFFFFF)

    // 1. Multi-layer atmospheric solar corona
    drawCircle(
        color = outerGlowColor.copy(alpha = (if (isGoldenHour) 0.14f else 0.08f) * haloScale),
        radius = width * 0.82f * breath,
        center = sunCenter
    )
    drawCircle(
        color = midGlowColor.copy(alpha = (if (isGoldenHour) 0.20f else 0.14f) * haloScale),
        radius = width * 0.42f * breath,
        center = sunCenter
    )
    drawCircle(
        color = coreColor.copy(alpha = 0.34f * haloScale),
        radius = width * 0.17f,
        center = sunCenter
    )
    drawCircle(
        color = coreColor.copy(alpha = if (isLightTheme) 0.98f else 0.92f),
        radius = if (isGoldenHour) 26f else 22f,
        center = sunCenter
    )

    // 2. 7 gently swaying volumetric crepuscular sunbeams (God-Rays)
    val rayCount = 7
    val baseAngleStart = if (isGoldenHour) 128f else 112f
    for (i in 0 until rayCount) {
        val baseAngle = (baseAngleStart + i * 15.5f) * (ATMOSPHERE_PI / 180f)
        val sway = sin(elapsed * 0.42f + i * 1.05f) * 0.04f
        val angle = baseAngle + sway
        val rayLen = width * 1.68f
        val spread = 0.085f + sin(elapsed * 0.28f + i * 0.9f) * 0.022f

        val x1 = sunCenter.x + cos(angle - spread) * rayLen
        val y1 = sunCenter.y + sin(angle - spread) * rayLen
        val x2 = sunCenter.x + cos(angle + spread) * rayLen
        val y2 = sunCenter.y + sin(angle + spread) * rayLen

        godRayPath.rewind()
        godRayPath.moveTo(sunCenter.x, sunCenter.y)
        godRayPath.lineTo(x1, y1)
        godRayPath.lineTo(x2, y2)
        godRayPath.close()

        val pulseA = (0.042f + sin(elapsed * 0.72f + i * 1.3f) * 0.022f).coerceIn(0.015f, 0.082f) * haloScale
        drawPath(path = godRayPath, color = midGlowColor.copy(alpha = pulseA))
    }

    // 3. Signature Xiaomi Optical Camera Lens Flare Chain along the sun-to-screen-center axis
    val axisDx = (width * 0.22f) - sunCenter.x
    val axisDy = (height * 0.62f) - sunCenter.y
    val flareDrift = sin(elapsed * 0.55f) * 0.018f
    for (i in FLARE_POSITIONS.indices) {
        val t = FLARE_POSITIONS[i] + flareDrift * (i + 1)
        val fx = sunCenter.x + axisDx * t
        val fy = sunCenter.y + axisDy * t
        val r = FLARE_RADII[i]
        val flareColor = if (i % 2 == 0) midGlowColor else outerGlowColor
        val fa = (0.075f + sin(elapsed * 0.8f + i) * 0.025f).coerceIn(0.03f, 0.13f) * haloScale
        drawCircle(color = flareColor.copy(alpha = fa), radius = r, center = Offset(fx, fy))
        drawCircle(color = coreColor.copy(alpha = fa * 1.4f), radius = r, center = Offset(fx, fy), style = STROKE_FLARE_RING)
    }

    // Anamorphic horizontal solar lens glint + soft corona halo ring
    val flareW = width * 0.80f
    drawLine(
        color = midGlowColor.copy(alpha = 0.34f * haloScale),
        start = Offset(sunCenter.x - flareW * 0.58f, sunCenter.y),
        end = Offset(sunCenter.x + flareW * 0.34f, sunCenter.y),
        strokeWidth = 2.2f,
        cap = StrokeCap.Round
    )
    drawCircle(
        color = midGlowColor.copy(alpha = 0.06f * haloScale),
        radius = width * 0.34f * breath,
        center = sunCenter,
        style = STROKE_SUN_RING
    )

    // 4. Delicate drifting sun-lit air motes & golden wisps
    for (i in 0 until 10) {
        val mx = ((bokehPool.x[i] * width + elapsed * bokehPool.driftSpeed[i] * width * 0.8f) % width + width) % width
        val my = bokehPool.y[i] * height * 0.65f + sin(elapsed * 0.7f + bokehPool.phase[i]) * 10f
        val mr = (3.5f + (i % 4) * 2.2f)
        val ma = (0.10f + sin(elapsed * bokehPool.pulseFreq[i] + bokehPool.phase[i]) * 0.06f).coerceIn(0.03f, 0.20f) * haloScale
        drawCircle(color = coreColor.copy(alpha = ma), radius = mr, center = Offset(mx, my))
    }

    // 5. Golden hour warm backlit high-altitude wisps + horizon bloom
    if (isGoldenHour) {
        drawVolumetricDriftingClouds(
            width = width,
            height = height,
            elapsed = elapsed,
            clouds = clouds,
            windSpeedKmh = windSpeedKmh,
            maxClusters = 5,
            bodyColor = if (isLightTheme) Color(0xFFFED7AA) else Color(0xFF7C2D12),
            shadowColor = if (isLightTheme) Color(0xFFFDBA74) else Color(0xFF431407),
            rimColor = Color(0xFFFDE68A),
            opacityScale = 0.56f
        )
        drawRect(
            color = Color(0xFFFB923C).copy(alpha = if (isLightTheme) 0.14f else 0.12f),
            topLeft = Offset(0f, height * 0.72f),
            size = Size(width, height * 0.28f)
        )
    }
}

// =========================================================================
// 3 & 4. PARTLY CLOUDY & OVERCAST DAY (3-Depth Drifting Sunlit/Slate Clouds)
// =========================================================================

internal fun DrawScope.drawXiaomiCloudyDayScene(
    width: Float,
    height: Float,
    elapsed: Float,
    godRayPath: Path,
    clouds: VolumetricCloudClusterPool,
    windSpeedKmh: Double,
    isOvercast: Boolean,
    isLightTheme: Boolean
) {
    // Peeking sun glow & rays behind clouds when partly cloudy
    if (!isOvercast) {
        val sunCenter = Offset(width * 0.82f, height * 0.14f)
        val scale = if (isLightTheme) 0.90f else 0.62f
        drawCircle(color = Color(0xFFFEF08A).copy(alpha = 0.13f * scale), radius = width * 0.40f, center = sunCenter)
        drawCircle(color = Color.White.copy(alpha = 0.28f * scale), radius = width * 0.14f, center = sunCenter)

        for (i in 0 until 4) {
            val angle = (122f + i * 18f) * (ATMOSPHERE_PI / 180f) + sin(elapsed * 0.35f + i) * 0.03f
            val len = width * 1.45f
            godRayPath.rewind()
            godRayPath.moveTo(sunCenter.x, sunCenter.y)
            godRayPath.lineTo(sunCenter.x + cos(angle - 0.08f) * len, sunCenter.y + sin(angle - 0.08f) * len)
            godRayPath.lineTo(sunCenter.x + cos(angle + 0.08f) * len, sunCenter.y + sin(angle + 0.08f) * len)
            godRayPath.close()
            drawPath(path = godRayPath, color = Color(0xFFFEF9C3).copy(alpha = 0.038f * scale))
        }
    }

    val bodyColor = when {
        isLightTheme && isOvercast -> Color(0xFFCBD5E1)
        isLightTheme -> Color(0xFFFFFFFF)
        isOvercast -> Color(0xFF273850)
        else -> Color(0xFF33527A)
    }
    val shadowColor = when {
        isLightTheme && isOvercast -> Color(0xFF94A3B8)
        isLightTheme -> Color(0xFFCBD5E1)
        isOvercast -> Color(0xFF142133)
        else -> Color(0xFF162C4A)
    }
    val rimColor = when {
        isLightTheme -> Color.White
        isOvercast -> Color(0xFF94A3B8)
        else -> Color(0xFFBAE6FD)
    }

    drawVolumetricDriftingClouds(
        width = width,
        height = height,
        elapsed = elapsed,
        clouds = clouds,
        windSpeedKmh = windSpeedKmh,
        maxClusters = if (isOvercast) clouds.count else 7,
        bodyColor = bodyColor,
        shadowColor = shadowColor,
        rimColor = rimColor,
        opacityScale = if (isOvercast) 0.95f else 0.80f
    )

    // Soft atmospheric depth veil near horizon
    drawRect(
        color = (if (isLightTheme) Color(0xFFE2E8F0) else Color(0xFF0F172A)).copy(alpha = if (isOvercast) 0.16f else 0.08f),
        topLeft = Offset(0f, height * 0.66f),
        size = Size(width, height * 0.34f)
    )
}

// =========================================================================
// 5. MIST & FOG / FREEZING FOG (4-Layer Rolling Fog Banks + Drifting Aerosols)
// =========================================================================

internal fun DrawScope.drawXiaomiFogMistScene(
    width: Float,
    height: Float,
    elapsed: Float,
    fogPath: Path,
    bokehPool: AtmosphericBokehPool,
    windSpeedKmh: Double,
    isDay: Boolean,
    isFreezingFog: Boolean,
    isDenseFog: Boolean,
    isLightTheme: Boolean
) {
    // 1. Diffused celestial light softly penetrating the upper fog canopy
    val orbCenter = Offset(width * 0.78f, height * 0.15f)
    val orbTint = when {
        isFreezingFog -> Color(0xFFBAE6FD)
        isDay -> Color(0xFFFEF9C3)
        else -> Color(0xFFE2E8F0)
    }
    val densityScale = if (isDenseFog) 1.0f else 0.72f
    drawCircle(color = orbTint.copy(alpha = if (isLightTheme) 0.22f else 0.12f), radius = width * 0.42f, center = orbCenter)
    drawCircle(color = orbTint.copy(alpha = if (isLightTheme) 0.32f else 0.18f), radius = width * 0.16f, center = orbCenter)

    // 2. Four rolling parallax fog banks drifting smoothly across the screen
    val fogBaseColor = when {
        isFreezingFog && isLightTheme -> Color(0xFFDBEAFE)
        isFreezingFog -> Color(0xFF93C5FD)
        isLightTheme -> Color(0xFFF8FAFC)
        isDay -> Color(0xFF94A3B8)
        else -> Color(0xFF64748B)
    }
    val windFactor = (0.45f + (windSpeedKmh.toFloat() / 24f).coerceIn(0f, 1.3f))

    for (b in FOG_BANK_HEIGHTS.indices) {
        val baseY = height * FOG_BANK_HEIGHTS[b]
        val phaseShift = elapsed * FOG_BANK_SPEEDS[b] * windFactor + b * 1.7f
        val amp = height * (0.032f + b * 0.008f)

        fogPath.rewind()
        fogPath.moveTo(-40f, height + 40f)
        val steps = 8
        for (s in 0..steps) {
            val frac = s.toFloat() / steps
            val px = -40f + frac * (width + 80f)
            val py = baseY +
                sin(frac * 5.2f + phaseShift) * amp +
                cos(frac * 9.0f - phaseShift * 0.7f) * (amp * 0.45f)
            fogPath.lineTo(px, py)
        }
        fogPath.lineTo(width + 40f, height + 40f)
        fogPath.close()

        val effectiveA = FOG_BANK_ALPHAS[b] * densityScale * (if (isLightTheme) 1.35f else 0.82f)
        drawPath(path = fogPath, color = fogBaseColor.copy(alpha = effectiveA.coerceIn(0.05f, 0.42f)))
    }

    // 3. Soft drifting suspended mist clouds & micro-aerosol bokeh
    for (i in 0 until bokehPool.count) {
        val drift = elapsed * bokehPool.driftSpeed[i] * width * windFactor * 1.4f
        val mx = ((bokehPool.x[i] * width + drift) % (width + 120f)) - 60f
        val my = bokehPool.y[i] * height + sin(elapsed * 0.45f + bokehPool.phase[i]) * 14f
        val mr = width * bokehPool.radiusFrac[i] * 1.35f
        val ma = (bokehPool.baseAlpha[i] * (0.75f + 0.25f * sin(elapsed * bokehPool.pulseFreq[i] + bokehPool.phase[i])))
            .coerceIn(0.02f, 0.14f)
        drawOval(
            color = fogBaseColor.copy(alpha = ma),
            topLeft = Offset(mx - mr * 1.5f, my - mr * 0.65f),
            size = Size(mr * 3.0f, mr * 1.3f)
        )
    }
}

// =========================================================================
// 6 & 7. XIAOMI 3D RAIN & FREEZING RAIN / HAIL
// (3-Depth Parallax Rain + Atmospheric Bokeh + 3D Glass Refraction Beads + Splashes)
// =========================================================================

internal fun DrawScope.drawXiaomiRain3DScene(
    width: Float,
    height: Float,
    elapsed: Float,
    particles: AtmosphereParticlePool,
    glassDrops: GlassRefractionDrops,
    splashes: SplashRipplePool,
    bokehPool: AtmosphericBokehPool,
    clouds: VolumetricCloudClusterPool,
    windSpeedKmh: Double,
    windDirectionDegrees: Int,
    intensityTier: Int, // 0 = light/drizzle, 1 = moderate, 2 = heavy/storm
    includeHailPellets: Boolean,
    isDay: Boolean,
    isLightTheme: Boolean,
    lightningBoost: Float = 0f
) {
    // 1. Overhead rain-laden drifting cloud canopy
    drawVolumetricDriftingClouds(
        width = width,
        height = height,
        elapsed = elapsed,
        clouds = clouds,
        windSpeedKmh = windSpeedKmh.coerceAtLeast(14.0),
        maxClusters = if (intensityTier >= 2) 10 else 7,
        bodyColor = if (isLightTheme) Color(0xFF94A3B8) else Color(0xFF17253B),
        shadowColor = if (isLightTheme) Color(0xFF64748B) else Color(0xFF0A1324),
        rimColor = if (isLightTheme) Color(0xFFE2E8F0) else Color(0xFF475569),
        opacityScale = if (intensityTier >= 2) 0.92f else 0.72f
    )

    // 2. Soft cinematic out-of-focus bokeh orbs behind the rain pane (signature Xiaomi wet-window depth!)
    val bokehCount = if (isDay) 8 else 13
    for (i in 0 until bokehCount.coerceAtMost(bokehPool.count)) {
        val bx = bokehPool.x[i] * width + sin(elapsed * 0.25f + bokehPool.phase[i]) * 12f
        val by = bokehPool.y[i] * height
        val br = width * bokehPool.radiusFrac[i]
        val pulse = 0.65f + 0.35f * sin(elapsed * bokehPool.pulseFreq[i] + bokehPool.phase[i])
        val bColor = when {
            includeHailPellets -> Color(0xFFBAE6FD)
            !isDay && bokehPool.warmTint[i] > 0.5f -> Color(0xFFFDE68A)
            isLightTheme -> Color(0xFF60A5FA)
            else -> Color(0xFF38BDF8)
        }
        val ba = (bokehPool.baseAlpha[i] * pulse * (if (isDay) 0.72f else 1.15f) + lightningBoost * 0.10f)
            .coerceIn(0.02f, 0.22f)
        drawCircle(color = bColor.copy(alpha = ba), radius = br, center = Offset(bx, by))
        drawCircle(color = Color.White.copy(alpha = ba * 0.45f), radius = br * 0.72f, center = Offset(bx, by))
    }

    // 3. 3-Depth Parallax Falling Rain Streaks (+ Ice Pellets when hail/freezing rain)
    val activeStreaks = when (intensityTier) {
        2 -> particles.capacity
        1 -> 62
        else -> 40
    }.coerceAtMost(particles.capacity)

    val speedScale = when (intensityTier) {
        2 -> 1.48f
        1 -> 1.15f
        else -> 0.88f
    }
    val lenScale = when (intensityTier) {
        2 -> 1.28f
        1 -> 1.02f
        else -> 0.80f
    }

    val eastWestPush = -sin(windDirectionDegrees * (ATMOSPHERE_PI / 180f))
    val directionSign = if (abs(eastWestPush) < 0.22f) 0.42f else eastWestPush
    val slantFactor = ((windSpeedKmh / 26.0).toFloat().coerceIn(0f, 1.65f)) * 0.38f * directionSign
    val slantPixels = slantFactor * height * 0.34f
    val slantRatio = slantPixels / height
    val elapsedHeight = elapsed * height * speedScale
    val baseRainColor = if (isLightTheme) Color(0xFF2563EB) else Color(0xFFE0F2FE)
    val hailColor = if (isLightTheme) Color(0xFF475569) else Color(0xFFF8FAFC)

    for (i in 0 until activeStreaks) {
        val zi = particles.z[i]
        val fallSpeed = particles.rainFallSpeed[i]
        val streakLen = particles.rainStreakLen[i] * lenScale

        val totalSpan = height + streakLen * 2f
        val currentDist = (particles.y[i] * totalSpan + elapsedHeight * fallSpeed) % totalSpan
        val py = currentDist - streakLen
        val normalizedY = ((py + streakLen) / totalSpan).coerceIn(0f, 1f)
        val px = ((particles.x[i] * width + normalizedY * slantPixels) % width + width) % width

        val endX = px + streakLen * slantRatio
        val endY = py + streakLen
        val dropAlpha = (particles.rainStreakAlpha[i] + lightningBoost * 0.25f).coerceIn(0.10f, 0.94f)

        if (includeHailPellets && (i % 4 == 0)) {
            val pelletR = 1.8f + zi * 2.5f
            drawCircle(color = hailColor.copy(alpha = dropAlpha), radius = pelletR, center = Offset(endX, endY))
            drawCircle(color = Color.White.copy(alpha = dropAlpha * 0.9f), radius = pelletR * 0.45f, center = Offset(endX - pelletR * 0.25f, endY - pelletR * 0.25f))
            drawLine(
                color = Color(0xFFBAE6FD).copy(alpha = dropAlpha * 0.55f),
                start = Offset(px + (endX - px) * 0.42f, py + streakLen * 0.42f),
                end = Offset(endX, endY),
                strokeWidth = pelletR * 0.8f,
                cap = StrokeCap.Round
            )
        } else {
            // Tapered rain streak: faint tail + brighter leading foreground droplet head for true 3D depth!
            drawLine(
                color = baseRainColor.copy(alpha = dropAlpha * 0.55f),
                start = Offset(px, py),
                end = Offset(endX, endY),
                strokeWidth = particles.rainStrokeWidth[i] * 0.78f,
                cap = StrokeCap.Round
            )
            val midX = px + (endX - px) * 0.52f
            val midY = py + streakLen * 0.52f
            drawLine(
                color = baseRainColor.copy(alpha = dropAlpha),
                start = Offset(midX, midY),
                end = Offset(endX, endY),
                strokeWidth = particles.rainStrokeWidth[i],
                cap = StrokeCap.Round
            )
            // Foreground drops (z > 0.72) catch bright specular head glint
            if (zi > 0.72f) {
                drawCircle(
                    color = Color.White.copy(alpha = dropAlpha * 0.85f),
                    radius = particles.rainStrokeWidth[i] * 0.75f,
                    center = Offset(endX, endY)
                )
            }
        }
    }

    // 4. Lower horizon splash ripples & mist spray
    val activeSplashes = when (intensityTier) {
        2 -> splashes.count
        1 -> 10
        else -> 6
    }.coerceAtMost(splashes.count)

    for (i in 0 until activeSplashes) {
        val p = (elapsed * splashes.rate[i] + splashes.phase[i]) % 1.0f
        val rx = splashes.maxRadius[i] * p
        val ry = rx * 0.34f
        val sa = (1f - p) * (if (intensityTier == 2) 0.38f else 0.24f)
        if (sa > 0.02f) {
            val cx = splashes.x[i] * width
            val cy = splashes.yBand[i] * height
            drawOval(
                color = baseRainColor.copy(alpha = sa),
                topLeft = Offset(cx - rx, cy - ry),
                size = Size(rx * 2f, ry * 2f),
                style = STROKE_SPLASH
            )
            // Tiny upward bounce micro-droplet during the first half of impact
            if (p < 0.52f) {
                val bounceY = cy - sin(p * ATMOSPHERE_PI * 1.9f) * (6f + intensityTier * 3f)
                drawCircle(
                    color = Color.White.copy(alpha = sa * 0.9f),
                    radius = 1.3f,
                    center = Offset(cx + (if (i % 2 == 0) 2.5f else -2.5f) * p * 3f, bounceY)
                )
            }
        }
    }

    // 5. XIAOMI SIGNATURE 3D SCULPTED GLASS REFRACTION WATER DROPS ON SCREEN
    val activeGlassDrops = when (intensityTier) {
        2 -> glassDrops.count
        1 -> 16
        else -> 11
    }.coerceAtMost(glassDrops.count)

    val dropShadowColor = if (isLightTheme) Color(0xFF1E3A5F) else Color(0xFF020617)
    val dropBodyTint = if (isLightTheme) Color(0xFF60A5FA) else Color(0xFFBAE6FD)
    val dropCausticTint = if (isLightTheme) Color(0xFFDBEAFE) else Color(0xFFE0F2FE)

    for (i in 0 until activeGlassDrops) {
        val isTrickle = glassDrops.trickleSpeed[i] > 0f
        val rx = glassDrops.radius[i]
        val ry = rx * glassDrops.elongation[i]
        val baseA = glassDrops.alpha[i]

        val gy: Float
        val gx: Float
        val curA: Float
        if (isTrickle) {
            val totalSpan = height + 90f
            // Organic slightly pulsating gravity trickle (water tension micro-hesitation!)
            val rawDist = glassDrops.y[i] * totalSpan +
                elapsed * glassDrops.trickleSpeed[i] * 38f * speedScale +
                sin(elapsed * 1.3f + glassDrops.wobblePhase[i]) * 6f
            val dropY = ((rawDist % totalSpan) + totalSpan) % totalSpan - 45f
            val edgeFade = when {
                dropY < 32f -> (dropY / 32f).coerceIn(0f, 1f)
                dropY > height - 42f -> ((height - dropY) / 42f).coerceIn(0f, 1f)
                else -> 1f
            }
            gy = dropY
            gx = glassDrops.x[i] * width + sin(dropY * 0.018f + glassDrops.wobblePhase[i]) * 2.8f
            curA = (baseA * edgeFade).coerceIn(0f, 0.96f)
        } else {
            gx = glassDrops.x[i] * width
            gy = glassDrops.y[i] * height
            curA = baseA
        }

        if (curA <= 0.02f || gy < -25f || gy > height + 25f) continue

        // 5a. Glistening wet micro-trail behind sliding drops
        if (isTrickle && glassDrops.trailLength[i] > 0f) {
            val tLen = glassDrops.trailLength[i]
            drawLine(
                color = dropBodyTint.copy(alpha = curA * 0.16f),
                start = Offset(gx, (gy - tLen).coerceAtLeast(0f)),
                end = Offset(gx, gy - ry * 0.4f),
                strokeWidth = rx * 0.56f,
                cap = StrokeCap.Round
            )
            // Two tiny residual micro-beads left along the wet track
            val bead1Y = gy - tLen * 0.42f
            if (bead1Y > 0f) {
                drawCircle(color = Color.White.copy(alpha = curA * 0.34f), radius = (rx * 0.24f).coerceAtLeast(0.8f), center = Offset(gx - 0.5f, bead1Y))
            }
            val bead2Y = gy - tLen * 0.78f
            if (bead2Y > 0f) {
                drawCircle(color = Color.White.copy(alpha = curA * 0.22f), radius = (rx * 0.18f).coerceAtLeast(0.7f), center = Offset(gx + 0.5f, bead2Y))
            }
        }

        // 5b. Sculpted 3D drop cast shadow (gives tactile raised relief above the UI background)
        drawOval(
            color = dropShadowColor.copy(alpha = curA * (if (isLightTheme) 0.22f else 0.42f)),
            topLeft = Offset(gx - rx + 1.1f, gy - ry + 1.9f),
            size = Size(rx * 2.08f, ry * 2.08f)
        )

        // 5c. Convex translucent water lens body
        drawOval(
            color = dropBodyTint.copy(alpha = curA * (if (isLightTheme) 0.24f else 0.30f)),
            topLeft = Offset(gx - rx, gy - ry),
            size = Size(rx * 2f, ry * 2f)
        )

        // 5c-bis. Inverted optical dark refraction crescent along upper inner meniscus (real 3D droplet optics!)
        if (rx >= 3.6f) {
            drawArc(
                color = dropShadowColor.copy(alpha = curA * (if (isLightTheme) 0.20f else 0.32f)),
                startAngle = 212f,
                sweepAngle = 116f,
                useCenter = false,
                topLeft = Offset(gx - rx * 0.84f, gy - ry * 0.84f),
                size = Size(rx * 1.68f, ry * 1.68f),
                style = STROKE_DROP_INNER_RIM
            )
        }

        // 5d. Bottom internal caustic refraction arc (real optical light concentration in a 3D water bead!)
        drawArc(
            color = dropCausticTint.copy(alpha = (curA * 0.74f + lightningBoost * 0.22f).coerceAtMost(0.95f)),
            startAngle = 24f,
            sweepAngle = 132f,
            useCenter = false,
            topLeft = Offset(gx - rx * 0.82f, gy - ry * 0.82f),
            size = Size(rx * 1.64f, ry * 1.64f),
            style = STROKE_DROP_CAUSTIC
        )

        // 5e. Crisp top-left curved specular glass dome highlight
        val specR = (rx * 0.30f).coerceAtLeast(1.0f)
        drawCircle(
            color = Color.White.copy(alpha = (curA * 0.92f + lightningBoost * 0.15f).coerceAtMost(1f)),
            radius = specR,
            center = Offset(gx - rx * 0.30f, gy - ry * 0.32f)
        )
        // Secondary tiny rim glint
        if (rx >= 4.2f) {
            drawCircle(
                color = Color.White.copy(alpha = curA * 0.52f),
                radius = specR * 0.45f,
                center = Offset(gx + rx * 0.24f, gy + ry * 0.34f)
            )
        }
    }

    // 6. Subtle horizon rain-mist spray
    val mistH = height * 0.11f
    drawRect(
        color = (if (isLightTheme) Color(0xFF94A3B8) else Color(0xFF64748B)).copy(alpha = if (intensityTier == 2) 0.11f else 0.06f),
        topLeft = Offset(0f, height - mistH),
        size = Size(width, mistH)
    )
}

// =========================================================================
// 8. THUNDERSTORM 3D (Supercell + Intra-Cloud Glow + Multi-Fork Lightning + 3D Rain)
// =========================================================================

internal fun DrawScope.drawXiaomiThunderstorm3DScene(
    width: Float,
    height: Float,
    elapsed: Float,
    particles: AtmosphereParticlePool,
    glassDrops: GlassRefractionDrops,
    splashes: SplashRipplePool,
    bokehPool: AtmosphericBokehPool,
    clouds: VolumetricCloudClusterPool,
    lightningPath: Path,
    windSpeedKmh: Double,
    windDirectionDegrees: Int,
    includeHail: Boolean,
    isDay: Boolean,
    isLightTheme: Boolean
) {
    // Double-flicker storm cycle every 6.4s
    val cycleDuration = 6.4f
    val cycle = elapsed % cycleDuration
    val isPrimaryStrike = cycle in 1.05f..1.42f
    val isSecondaryFlicker = cycle in 1.56f..1.84f
    val isSheetGlow = cycle in 3.80f..4.25f

    val flashIntensity = when {
        isPrimaryStrike -> {
            val p = (cycle - 1.05f) / 0.37f
            (1f - abs(p - 0.45f) * 2f).coerceIn(0f, 1f) * 0.54f
        }
        isSecondaryFlicker -> {
            val p = (cycle - 1.56f) / 0.28f
            (1f - abs(p - 0.5f) * 2f).coerceIn(0f, 1f) * 0.28f
        }
        isSheetGlow -> {
            val p = (cycle - 3.80f) / 0.45f
            sin(p * ATMOSPHERE_PI).coerceIn(0f, 1f) * 0.18f
        }
        else -> 0f
    }

    // Heavy 3D storm rain + 3D glass drops illuminated by active lightning
    drawXiaomiRain3DScene(
        width = width,
        height = height,
        elapsed = elapsed,
        particles = particles,
        glassDrops = glassDrops,
        splashes = splashes,
        bokehPool = bokehPool,
        clouds = clouds,
        windSpeedKmh = (windSpeedKmh * 1.42).coerceAtLeast(28.0),
        windDirectionDegrees = windDirectionDegrees,
        intensityTier = 2,
        includeHailPellets = includeHail,
        isDay = isDay,
        isLightTheme = isLightTheme,
        lightningBoost = flashIntensity
    )

    if (flashIntensity > 0.01f) {
        val strikeIdx = (elapsed / cycleDuration).toInt() % 3
        val startX = width * when (strikeIdx) {
            0 -> 0.64f
            1 -> 0.32f
            else -> 0.76f
        }

        // Intra-cloud glowing electric canopy bloom
        drawCircle(
            color = Color(0xFFC7D2FE).copy(alpha = (flashIntensity * 0.85f).coerceAtMost(0.42f)),
            radius = width * 0.48f,
            center = Offset(startX, height * 0.12f)
        )

        // Full-sky atmospheric glare
        drawRect(
            color = Color(0xFFE0E7FF).copy(alpha = (flashIntensity * 0.72f).coerceAtMost(0.38f)),
            size = Size(width, height)
        )

        // Procedural branched electric bolt during primary strike
        if (isPrimaryStrike) {
            val startY = height * 0.04f
            lightningPath.rewind()
            lightningPath.moveTo(startX, startY)
            lightningPath.lineTo(startX - 22f, startY + height * 0.09f)
            lightningPath.lineTo(startX + 18f, startY + height * 0.18f)
            lightningPath.lineTo(startX - 15f, startY + height * 0.28f)
            lightningPath.lineTo(startX + 24f, startY + height * 0.39f)
            lightningPath.lineTo(startX - 11f, startY + height * 0.50f)
            lightningPath.lineTo(startX + 14f, startY + height * 0.62f)

            drawPath(
                path = lightningPath,
                color = Color(0xFF818CF8).copy(alpha = (flashIntensity * 0.95f).coerceAtMost(0.45f)),
                style = STROKE_LIGHTNING_AURA
            )
            drawPath(
                path = lightningPath,
                color = Color(0xFFC7D2FE).copy(alpha = (flashIntensity * 1.8f).coerceAtMost(0.95f)),
                style = STROKE_LIGHTNING_OUTER
            )
            drawPath(
                path = lightningPath,
                color = Color.White.copy(alpha = (flashIntensity * 2.2f).coerceAtMost(1.0f)),
                style = STROKE_LIGHTNING_CORE
            )
            // Secondary jagged branches
            drawLine(
                color = Color.White.copy(alpha = (flashIntensity * 1.6f).coerceAtMost(0.88f)),
                start = Offset(startX + 18f, startY + height * 0.18f),
                end = Offset(startX + 56f, startY + height * 0.31f),
                strokeWidth = 1.6f,
                cap = StrokeCap.Round
            )
            drawLine(
                color = Color(0xFFC7D2FE).copy(alpha = (flashIntensity * 1.4f).coerceAtMost(0.82f)),
                start = Offset(startX - 15f, startY + height * 0.28f),
                end = Offset(startX - 50f, startY + height * 0.39f),
                strokeWidth = 1.5f,
                cap = StrokeCap.Round
            )
            drawLine(
                color = Color(0xFFC7D2FE).copy(alpha = (flashIntensity * 1.1f).coerceAtMost(0.70f)),
                start = Offset(startX + 24f, startY + height * 0.39f),
                end = Offset(startX + 52f, startY + height * 0.48f),
                strokeWidth = 1.2f,
                cap = StrokeCap.Round
            )
        }
    }
}

// =========================================================================
// 9. SNOW 3D (3-Depth Swirling Flakes + Crystalline Foreground Bokeh + Frost)
// =========================================================================

internal fun DrawScope.drawXiaomiSnow3DScene(
    width: Float,
    height: Float,
    elapsed: Float,
    particles: AtmosphereParticlePool,
    clouds: VolumetricCloudClusterPool,
    windSpeedKmh: Double,
    windDirectionDegrees: Int,
    heavySnow: Boolean,
    isLightTheme: Boolean
) {
    // Soft pale winter snow clouds overhead
    drawVolumetricDriftingClouds(
        width = width,
        height = height,
        elapsed = elapsed,
        clouds = clouds,
        windSpeedKmh = windSpeedKmh,
        maxClusters = 6,
        bodyColor = if (isLightTheme) Color(0xFFE2E8F0) else Color(0xFF283D58),
        shadowColor = if (isLightTheme) Color(0xFFCBD5E1) else Color(0xFF16253A),
        rimColor = Color(0xFFE0F2FE),
        opacityScale = 0.65f
    )

    val count = (if (heavySnow) 74 else 54).coerceAtMost(particles.capacity)
    val eastWestPush = -sin(windDirectionDegrees * (ATMOSPHERE_PI / 180f))
    val windDriftRate = (windSpeedKmh.toFloat().coerceIn(0f, 45f) * 0.68f) * eastWestPush
    val flakeTint = if (isLightTheme) Color(0xFF60A5FA) else Color.White

    for (i in 0 until count) {
        val zi = particles.z[i]
        val phase = particles.phase[i]

        val fallSpeed = particles.speed[i] * (0.068f + zi * 0.115f) * height * (if (heavySnow) 1.24f else 1.0f)
        val totalSpan = height + 40f
        val py = ((particles.y[i] * totalSpan + elapsed * fallSpeed) % totalSpan) - 20f
        val sway = sin(elapsed * (1.25f + zi * 0.5f) + phase) * (18f + zi * 14f) + elapsed * windDriftRate * zi
        val px = ((particles.x[i] * width + sway) % width + width) % width

        val r = 1.3f + zi * 3.6f
        val a = (particles.alpha[i] * (0.45f + zi * 0.55f)).coerceIn(0.20f, 0.94f)

        // Foreground bokeh glow for close snowflakes (zi > 0.72) -> real 3D camera lens depth!
        if (zi > 0.72f) {
            drawCircle(
                color = flakeTint.copy(alpha = a * 0.24f),
                radius = r * 2.15f,
                center = Offset(px, py)
            )
            // Subtle rotating 3-axis crystalline star sparkle inside close hero flakes
            val spinDeg = (elapsed * 28f + phase * 57f) % 360f
            val arm = r * 1.15f
            rotate(degrees = spinDeg, pivot = Offset(px, py)) {
                drawLine(Color.White.copy(alpha = a * 0.85f), Offset(px - arm, py), Offset(px + arm, py), strokeWidth = 1.0f, cap = StrokeCap.Round)
                drawLine(Color.White.copy(alpha = a * 0.85f), Offset(px, py - arm), Offset(px, py + arm), strokeWidth = 1.0f, cap = StrokeCap.Round)
            }
        }
        if (isLightTheme) {
            drawCircle(
                color = Color(0xFF93C5FD).copy(alpha = a * 0.45f),
                radius = r * 1.12f,
                center = Offset(px + 0.6f, py + 0.8f)
            )
        }
        drawCircle(
            color = Color.White.copy(alpha = a),
            radius = r,
            center = Offset(px, py)
        )
    }

    // Delicate frosty ambient winter edge veil at bottom
    drawRect(
        color = Color(0xFFBAE6FD).copy(alpha = if (isLightTheme) 0.14f else 0.08f),
        topLeft = Offset(0f, height * 0.88f),
        size = Size(width, height * 0.12f)
    )
}

// =========================================================================
// 10 & 11. CLEAR STARRY NIGHT & CLOUDY MOONLIT NIGHT
// (Milky Way Band + Accurate Live Moon Phase + Twinkling Stars + Shooting Stars + Backlit Night Clouds)
// =========================================================================

internal fun DrawScope.drawXiaomiNightScene(
    width: Float,
    height: Float,
    elapsed: Float,
    stars: CosmosStarfield,
    clouds: VolumetricCloudClusterPool,
    windSpeedKmh: Double,
    moonPhaseFraction: Float,
    moonShadowColor: Color,
    isCloudyNight: Boolean,
    isDenseOvercastNight: Boolean,
    isLightTheme: Boolean
) {
    // 1. Subtle diagonal Milky Way stardust veil on clear nights
    if (!isCloudyNight) {
        rotate(degrees = -26f, pivot = Offset(width * 0.46f, height * 0.28f)) {
            drawOval(
                color = Color(0xFF6366F1).copy(alpha = if (isLightTheme) 0.08f else 0.07f),
                topLeft = Offset(-width * 0.20f, height * 0.14f),
                size = Size(width * 1.40f, height * 0.22f)
            )
            drawOval(
                color = (if (isLightTheme) Color(0xFFFFFFFF) else Color(0xFFBAE6FD)).copy(alpha = if (isLightTheme) 0.16f else 0.05f),
                topLeft = Offset(-width * 0.12f, height * 0.19f),
                size = Size(width * 1.24f, height * 0.11f)
            )
        }
    }

    // 2. Twinkling multi-temperature starfield (partially veiled on cloudy nights)
    val starLimit = when {
        isDenseOvercastNight -> 10
        isCloudyNight -> 30
        else -> stars.count
    }.coerceAtMost(stars.count)
    val starDim = (if (isCloudyNight) 0.55f else 1.0f) * (if (isLightTheme) 0.52f else 1.0f)

    for (i in 0 until starLimit) {
        val px = stars.x[i] * width
        val py = stars.y[i] * height
        val sz = stars.size[i]
        val twinkle = 0.38f + sin(elapsed * stars.twinkleFreq[i] + stars.phase[i]) * 0.45f
        val a = (stars.baseAlpha[i] * twinkle * starDim).coerceIn(0.06f, 0.98f)
        val starCol = if (isLightTheme) Color(0xFF475569) else stars.color[i]
        drawCircle(color = starCol.copy(alpha = a), radius = sz, center = Offset(px, py))
        // Subtle 4-point star sparkle on brightest stars
        if (!isCloudyNight && sz > 1.55f && twinkle > 0.72f) {
            val glint = sz * 2.4f
            drawLine(starCol.copy(alpha = a * 0.45f), Offset(px - glint, py), Offset(px + glint, py), strokeWidth = 0.7f)
            drawLine(starCol.copy(alpha = a * 0.45f), Offset(px, py - glint), Offset(px, py + glint), strokeWidth = 0.7f)
        }
    }

    // 3. Glowing Moon with live synodic phase halo
    val moonCenter = Offset(width * 0.82f, height * 0.12f)
    val haloBreath = 1f + sin(elapsed * 0.5f) * 0.04f
    val moonHaloAlpha = if (isDenseOvercastNight) 0.55f else 1.0f

    drawCircle(
        color = (if (isLightTheme) Color(0xFFFFFFFF) else Color(0xFF94A3B8)).copy(alpha = (if (isLightTheme) 0.24f else 0.07f) * moonHaloAlpha),
        radius = width * 0.36f * haloBreath,
        center = moonCenter
    )
    drawCircle(
        color = (if (isLightTheme) Color(0xFFFFFFFF) else Color(0xFFE2E8F0)).copy(alpha = (if (isLightTheme) 0.38f else 0.14f) * moonHaloAlpha),
        radius = width * 0.15f * haloBreath,
        center = moonCenter
    )

    if (!isDenseOvercastNight) {
        val moonR = 20f
        drawCircle(color = Color(0xFFF8FAFC).copy(alpha = 0.95f), radius = moonR, center = moonCenter)
        // Subtle lunar craters
        drawCircle(color = Color(0xFFCBD5E1).copy(alpha = 0.42f), radius = moonR * 0.40f, center = Offset(moonCenter.x - moonR * 0.22f, moonCenter.y - moonR * 0.16f))
        drawCircle(color = Color(0xFF94A3B8).copy(alpha = 0.34f), radius = moonR * 0.28f, center = Offset(moonCenter.x + moonR * 0.24f, moonCenter.y + moonR * 0.22f))

        // Live synodic moon phase shadow overlay (0.0 = New, 0.5 = Full, 1.0 = New)
        val fullness = 1f - abs(moonPhaseFraction - 0.5f) * 2f // 0 = new, 1 = full
        if (fullness < 0.88f) {
            val shadowShiftX = (if (moonPhaseFraction < 0.5f) -1f else 1f) * moonR * (0.28f + fullness * 1.15f)
            drawCircle(
                color = moonShadowColor.copy(alpha = 0.92f),
                radius = moonR * 0.98f,
                center = Offset(moonCenter.x + shadowShiftX, moonCenter.y - moonR * 0.06f)
            )
        }
    }

    // 4. Periodic Shooting Star on clear skies (zero allocations)
    if (!isCloudyNight) {
        val meteorCycle = 8.2f
        val meteorPhase = elapsed % meteorCycle
        if (meteorPhase in 0.7f..1.48f) {
            val t = (meteorPhase - 0.7f) / 0.78f
            val meteorIdx = (elapsed / meteorCycle).toInt() % 3
            val startX = width * when (meteorIdx) {
                0 -> 0.14f
                1 -> 0.54f
                else -> 0.30f
            }
            val startY = height * when (meteorIdx) {
                0 -> 0.11f
                1 -> 0.08f
                else -> 0.16f
            }
            val travelX = width * 0.36f
            val travelY = height * 0.12f
            val headX = startX + travelX * t
            val headY = startY + travelY * t
            val tailFrac = (t - 0.26f).coerceAtLeast(0f)
            val tailX = startX + travelX * tailFrac
            val tailY = startY + travelY * tailFrac
            val envAlpha = sin(t * ATMOSPHERE_PI).coerceIn(0f, 1f) * (if (isLightTheme) 0.58f else 0.86f)
            val meteorColor = if (isLightTheme) Color(0xFF4F46E5) else Color(0xFFBAE6FD)
            val meteorCore = if (isLightTheme) Color(0xFF334155) else Color.White

            drawLine(
                color = meteorColor.copy(alpha = envAlpha * 0.45f),
                start = Offset(tailX, tailY),
                end = Offset(headX, headY),
                strokeWidth = 2.8f,
                cap = StrokeCap.Round
            )
            drawLine(
                color = meteorCore.copy(alpha = envAlpha),
                start = Offset((tailX + headX) * 0.5f, (tailY + headY) * 0.5f),
                end = Offset(headX, headY),
                strokeWidth = 1.4f,
                cap = StrokeCap.Round
            )
            drawCircle(color = meteorCore.copy(alpha = envAlpha), radius = 2.2f, center = Offset(headX, headY))
        }
    }

    // 5. Backlit Silver-Lined Drifting Night Clouds on cloudy/overcast nights
    if (isCloudyNight) {
        drawVolumetricDriftingClouds(
            width = width,
            height = height,
            elapsed = elapsed,
            clouds = clouds,
            windSpeedKmh = windSpeedKmh,
            maxClusters = if (isDenseOvercastNight) clouds.count else 7,
            bodyColor = if (isLightTheme) Color(0xFFB8C7DC) else Color(0xFF15243D),
            shadowColor = if (isLightTheme) Color(0xFF94A3B8) else Color(0xFF070E1C),
            rimColor = if (isLightTheme) Color.White else Color(0xFF93C5FD),
            opacityScale = if (isDenseOvercastNight) 0.94f else 0.78f
        )
    }
}
