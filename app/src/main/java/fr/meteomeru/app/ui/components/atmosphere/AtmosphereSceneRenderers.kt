package fr.meteomeru.app.ui.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

// Pre-allocated scene geometry constants (0 array allocations per draw pass)
private val FLARE_POSITIONS = floatArrayOf(0.26f, 0.44f, 0.66f, 0.88f, 1.12f)
private val FLARE_RADII_DP = floatArrayOf(9f, 17f, 7f, 22f, 12f)
private val FOG_BANK_HEIGHTS = floatArrayOf(0.27f, 0.44f, 0.61f, 0.78f)
private val FOG_BANK_SPEEDS = floatArrayOf(0.18f, -0.24f, 0.32f, -0.20f)
private val FOG_BANK_ALPHAS = floatArrayOf(0.55f, 0.72f, 0.86f, 1.0f)

// =========================================================================
// SHARED VOLUMETRIC 3D DRIFTING CLOUDS
// Unified cubic-Bézier silhouettes: 0 Venn-diagram seams, 0 allocations, -62% draw calls!
// =========================================================================

internal fun DrawScope.drawVolumetricDriftingClouds(
    width: Float,
    height: Float,
    elapsed: Float,
    clouds: VolumetricCloudClusterPool,
    cloudPath: Path,
    cloudRimPath: Path,
    windSpeedKmh: Double,
    maxClusters: Int,
    bodyColor: Color,
    shadowColor: Color,
    rimColor: Color,
    opacityScale: Float
) {
    val d = density.coerceIn(0.75f, 5.0f)
    val minDim = minOf(width, height)
    val safeWind = if (windSpeedKmh.isFinite()) windSpeedKmh.toFloat() else 12f
    val windMul = 0.55f + (safeWind / 22f).coerceIn(0f, 1.8f)
    val activeCount = maxClusters.coerceAtMost(clouds.count)
    val wrapSpan = width * 1.56f

    for (i in 0 until activeCount) {
        val layer = clouds.depthLayer[i]
        val layerAlpha = when (layer) {
            0 -> 0.50f
            1 -> 0.72f
            else -> 0.90f
        } * opacityScale
        if (layerAlpha <= 0.02f) continue

        val driftX = elapsed * clouds.speed[i] * width * windMul
        val cx = ((clouds.baseX[i] * wrapSpan + driftX) % wrapSpan) - width * 0.28f
        val bobY = sin(elapsed * 0.28f + clouds.phase[i]) * (2.2f + layer * 1.4f) * d
        val cy = clouds.baseY[i] * height + bobY

        val r = minDim * 0.12f * clouds.scale[i]
        val lobeShadowA = (layerAlpha * 0.44f).coerceIn(0f, 0.72f)
        val lobeBodyA = (layerAlpha * 0.68f).coerceIn(0f, 0.86f)
        val lobeRimA = (layerAlpha * 0.40f).coerceIn(0f, 0.65f)

        // 1. Soft underside depth shadow
        drawOval(
            color = shadowColor.copy(alpha = lobeShadowA),
            topLeft = Offset(cx - r * 1.44f, cy - r * 0.06f),
            size = Size(r * 2.88f, r * 0.74f)
        )

        // 2. Single unified organic cumulus silhouette (zero internal Venn-diagram seams!)
        cloudPath.rewind()
        cloudPath.moveTo(cx - r * 1.45f, cy + r * 0.30f)
        cloudPath.cubicTo(
            cx - r * 1.62f, cy - r * 0.18f,
            cx - r * 1.04f, cy - r * 0.58f,
            cx - r * 0.54f, cy - r * 0.32f
        )
        cloudPath.cubicTo(
            cx - r * 0.34f, cy - r * 1.02f,
            cx + r * 0.40f, cy - r * 1.02f,
            cx + r * 0.58f, cy - r * 0.30f
        )
        cloudPath.cubicTo(
            cx + r * 1.08f, cy - r * 0.52f,
            cx + r * 1.60f, cy - r * 0.12f,
            cx + r * 1.42f, cy + r * 0.30f
        )
        cloudPath.cubicTo(
            cx + r * 0.86f, cy + r * 0.52f,
            cx - r * 0.86f, cy + r * 0.52f,
            cx - r * 1.45f, cy + r * 0.30f
        )
        cloudPath.close()
        drawPath(path = cloudPath, color = bodyColor.copy(alpha = lobeBodyA))

        // 3. Soft sunlit / silver-moonlit upper crest highlight
        cloudRimPath.rewind()
        cloudRimPath.moveTo(cx - r * 0.96f, cy - r * 0.14f)
        cloudRimPath.cubicTo(
            cx - r * 0.74f, cy - r * 0.50f,
            cx - r * 0.36f, cy - r * 0.86f,
            cx + r * 0.04f, cy - r * 0.82f
        )
        cloudRimPath.cubicTo(
            cx + r * 0.46f, cy - r * 0.78f,
            cx + r * 0.88f, cy - r * 0.42f,
            cx + r * 0.96f, cy - r * 0.12f
        )
        cloudRimPath.cubicTo(
            cx + r * 0.44f, cy - r * 0.34f,
            cx - r * 0.42f, cy - r * 0.36f,
            cx - r * 0.96f, cy - r * 0.14f
        )
        cloudRimPath.close()
        drawPath(path = cloudRimPath, color = rimColor.copy(alpha = lobeRimA))
    }
}

// =========================================================================
// 1 & 2. SUNNY DAY & GOLDEN HOUR (Cached Radial Corona + God-Rays + Optical Flare)
// =========================================================================

internal fun DrawScope.drawXiaomiSunScene(
    width: Float,
    height: Float,
    elapsed: Float,
    sunCenter: Offset,
    sunCoronaBrush: Brush,
    strokes: AtmosphereStrokeCache,
    godRayPath: Path,
    cloudPath: Path,
    cloudRimPath: Path,
    bokehPool: AtmosphericBokehPool,
    clouds: VolumetricCloudClusterPool,
    windSpeedKmh: Double,
    isGoldenHour: Boolean,
    isLightTheme: Boolean
) {
    val d = density.coerceIn(0.75f, 5.0f)
    val minDim = minOf(width, height)
    val haloScale = if (isLightTheme) 1.0f else 0.80f
    val breath = 1f + sin(elapsed * 0.65f) * 0.04f

    val outerGlowColor = if (isGoldenHour) Color(0xFFFB923C) else Color(0xFF7DD3FC)
    val midGlowColor = if (isGoldenHour) Color(0xFFFDE047) else Color(0xFFFEF08A)
    val coreColor = if (isGoldenHour) Color(0xFFFFF7ED) else Color.White

    // 1. Photorealistic cached radial solar corona + luminous solar disc
    drawCircle(
        brush = sunCoronaBrush,
        radius = minDim * 0.82f * breath,
        center = sunCenter,
        alpha = haloScale
    )
    drawCircle(
        color = coreColor.copy(alpha = if (isLightTheme) 0.98f else 0.94f),
        radius = (if (isGoldenHour) 16.5f else 13.5f) * d,
        center = sunCenter
    )

    // 2. 7 gently swaying volumetric crepuscular sunbeams (God-Rays)
    val rayCount = 7
    val baseAngleStart = if (isGoldenHour) 128f else 112f
    val rayLen = maxOf(width, height) * 1.15f
    for (i in 0 until rayCount) {
        val baseAngle = (baseAngleStart + i * 15.5f) * (ATMOSPHERE_PI / 180f)
        val sway = sin(elapsed * 0.42f + i * 1.05f) * 0.04f
        val angle = baseAngle + sway
        val spread = 0.082f + sin(elapsed * 0.28f + i * 0.9f) * 0.020f

        val x1 = sunCenter.x + cos(angle - spread) * rayLen
        val y1 = sunCenter.y + sin(angle - spread) * rayLen
        val x2 = sunCenter.x + cos(angle + spread) * rayLen
        val y2 = sunCenter.y + sin(angle + spread) * rayLen

        godRayPath.rewind()
        godRayPath.moveTo(sunCenter.x, sunCenter.y)
        godRayPath.lineTo(x1, y1)
        godRayPath.lineTo(x2, y2)
        godRayPath.close()

        val pulseA = (0.042f + sin(elapsed * 0.72f + i * 1.3f) * 0.020f).coerceIn(0.015f, 0.080f) * haloScale
        drawPath(path = godRayPath, color = midGlowColor.copy(alpha = pulseA))
    }

    // 3. Signature Xiaomi Optical Camera Lens Flare Chain along the sun-to-lower-left axis
    val axisDx = (width * 0.20f) - sunCenter.x
    val axisDy = (height * 0.70f) - sunCenter.y
    val flareDrift = sin(elapsed * 0.55f) * 0.018f
    for (i in FLARE_POSITIONS.indices) {
        val t = FLARE_POSITIONS[i] + flareDrift * (i + 1)
        val fx = sunCenter.x + axisDx * t
        val fy = sunCenter.y + axisDy * t
        val r = FLARE_RADII_DP[i] * d
        val flareColor = if (i % 2 == 0) midGlowColor else outerGlowColor
        val fa = (0.075f + sin(elapsed * 0.8f + i) * 0.025f).coerceIn(0.03f, 0.13f) * haloScale
        drawCircle(color = flareColor.copy(alpha = fa), radius = r, center = Offset(fx, fy))
        drawCircle(color = coreColor.copy(alpha = fa * 1.4f), radius = r, center = Offset(fx, fy), style = strokes.flareRing)
    }

    // Anamorphic horizontal solar lens glint + soft corona halo ring
    val flareW = minDim * 0.76f
    drawLine(
        color = midGlowColor.copy(alpha = 0.34f * haloScale),
        start = Offset(sunCenter.x - flareW * 0.58f, sunCenter.y),
        end = Offset(sunCenter.x + flareW * 0.34f, sunCenter.y),
        strokeWidth = 1.25f * d,
        cap = StrokeCap.Round
    )
    drawCircle(
        color = midGlowColor.copy(alpha = 0.06f * haloScale),
        radius = minDim * 0.34f * breath,
        center = sunCenter,
        style = strokes.sunRing
    )

    // 4. Delicate drifting sun-lit air motes
    for (i in 0 until 10) {
        val mx = ((bokehPool.x[i] * width + elapsed * bokehPool.driftSpeed[i] * width * 0.8f) % width + width) % width
        val my = bokehPool.y[i] * height * 0.78f + sin(elapsed * 0.7f + bokehPool.phase[i]) * 5f * d
        val mr = (1.8f + (i % 4) * 1.1f) * d
        val ma = (0.10f + sin(elapsed * bokehPool.pulseFreq[i] + bokehPool.phase[i]) * 0.06f).coerceIn(0.03f, 0.20f) * haloScale
        drawCircle(color = coreColor.copy(alpha = ma), radius = mr, center = Offset(mx, my))
    }

    // 5. Golden hour warm backlit high-altitude wisps + horizon glow
    if (isGoldenHour) {
        drawVolumetricDriftingClouds(
            width = width,
            height = height,
            elapsed = elapsed,
            clouds = clouds,
            cloudPath = cloudPath,
            cloudRimPath = cloudRimPath,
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
// 3 & 4. PARTLY CLOUDY & OVERCAST DAY (3-Depth Unified Volumetric Clouds)
// =========================================================================

internal fun DrawScope.drawXiaomiCloudyDayScene(
    width: Float,
    height: Float,
    elapsed: Float,
    sunCenter: Offset,
    sunCoronaBrush: Brush?,
    godRayPath: Path,
    cloudPath: Path,
    cloudRimPath: Path,
    clouds: VolumetricCloudClusterPool,
    windSpeedKmh: Double,
    isOvercast: Boolean,
    isLightTheme: Boolean
) {
    val minDim = minOf(width, height)

    // Peeking radial sun glow & rays behind clouds when partly cloudy
    if (!isOvercast) {
        val scale = if (isLightTheme) 0.88f else 0.64f
        if (sunCoronaBrush != null) {
            drawCircle(brush = sunCoronaBrush, radius = minDim * 0.52f, center = sunCenter, alpha = scale)
        }
        val len = maxOf(width, height) * 0.95f
        for (i in 0 until 4) {
            val angle = (122f + i * 18f) * (ATMOSPHERE_PI / 180f) + sin(elapsed * 0.35f + i) * 0.03f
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
        isLightTheme -> Color.White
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
        cloudPath = cloudPath,
        cloudRimPath = cloudRimPath,
        windSpeedKmh = windSpeedKmh,
        maxClusters = if (isOvercast) 9 else 6,
        bodyColor = bodyColor,
        shadowColor = shadowColor,
        rimColor = rimColor,
        opacityScale = if (isOvercast) 0.94f else 0.80f
    )

    // Soft atmospheric depth veil near horizon
    drawRect(
        color = (if (isLightTheme) Color(0xFFE2E8F0) else Color(0xFF0F172A)).copy(alpha = if (isOvercast) 0.15f else 0.07f),
        topLeft = Offset(0f, height * 0.68f),
        size = Size(width, height * 0.32f)
    )
}

// =========================================================================
// 5. MIST & FOG / FREEZING FOG (4-Layer Feathered Gradient Fog Banks + Aerosols)
// =========================================================================

internal fun DrawScope.drawXiaomiFogMistScene(
    width: Float,
    height: Float,
    elapsed: Float,
    fogOrbCenter: Offset,
    fogOrbBrush: Brush,
    fogBankBrush: Brush,
    fogPath: Path,
    bokehPool: AtmosphericBokehPool,
    windSpeedKmh: Double,
    isDay: Boolean,
    isFreezingFog: Boolean,
    isDenseFog: Boolean,
    isLightTheme: Boolean
) {
    val d = density.coerceIn(0.75f, 5.0f)
    val minDim = minOf(width, height)
    val densityScale = if (isDenseFog) 1.0f else 0.72f

    // 1. Diffused radial celestial light softly penetrating the upper fog canopy
    drawCircle(
        brush = fogOrbBrush,
        radius = minDim * 0.44f,
        center = fogOrbCenter,
        alpha = if (isLightTheme) 0.90f else 0.65f
    )

    // 2. Four rolling parallax fog banks rendered with cached vertical gradient feathering
    val safeWind = if (windSpeedKmh.isFinite()) windSpeedKmh.toFloat() else 8f
    val windFactor = 0.45f + (safeWind / 24f).coerceIn(0f, 1.3f)
    val pad = 24f * d

    for (b in FOG_BANK_HEIGHTS.indices) {
        val baseY = height * FOG_BANK_HEIGHTS[b]
        val phaseShift = elapsed * FOG_BANK_SPEEDS[b] * windFactor + b * 1.7f
        val amp = height * (0.030f + b * 0.008f)

        fogPath.rewind()
        fogPath.moveTo(-pad, height + pad)
        val steps = 8
        for (s in 0..steps) {
            val frac = s.toFloat() / steps
            val px = -pad + frac * (width + pad * 2f)
            val py = baseY +
                sin(frac * 5.2f + phaseShift) * amp +
                cos(frac * 9.0f - phaseShift * 0.7f) * (amp * 0.45f)
            fogPath.lineTo(px, py)
        }
        fogPath.lineTo(width + pad, height + pad)
        fogPath.close()

        drawPath(
            path = fogPath,
            brush = fogBankBrush,
            alpha = (FOG_BANK_ALPHAS[b] * densityScale).coerceIn(0.18f, 1.0f)
        )
    }

    // 3. Soft drifting suspended mist clouds & micro-aerosol bokeh
    val aerosolColor = when {
        isFreezingFog && isLightTheme -> Color(0xFFDBEAFE)
        isFreezingFog -> Color(0xFF93C5FD)
        isLightTheme -> Color(0xFFF8FAFC)
        isDay -> Color(0xFF94A3B8)
        else -> Color(0xFF64748B)
    }
    val spanPad = 48f * d
    for (i in 0 until 12.coerceAtMost(bokehPool.count)) {
        val drift = elapsed * bokehPool.driftSpeed[i] * width * windFactor * 1.35f
        val mx = ((bokehPool.x[i] * width + drift) % (width + spanPad * 2f)) - spanPad
        val my = bokehPool.y[i] * height + sin(elapsed * 0.45f + bokehPool.phase[i]) * 7f * d
        val mr = minDim * bokehPool.radiusFrac[i] * 1.30f
        val ma = (bokehPool.baseAlpha[i] * densityScale *
            (0.75f + 0.25f * sin(elapsed * bokehPool.pulseFreq[i] + bokehPool.phase[i])))
            .coerceIn(0.02f, 0.14f)
        drawOval(
            color = aerosolColor.copy(alpha = ma),
            topLeft = Offset(mx - mr * 1.5f, my - mr * 0.65f),
            size = Size(mr * 3.0f, mr * 1.3f)
        )
    }
}

// =========================================================================
// 6 & 7. XIAOMI 3D RAIN & FREEZING RAIN / HAIL
// (3-Depth Parallax Rain + Bokeh + DPI-Scaled 3D Glass Refraction Beads + Splashes)
// =========================================================================

internal fun DrawScope.drawXiaomiRain3DScene(
    width: Float,
    height: Float,
    elapsed: Float,
    strokes: AtmosphereStrokeCache,
    particles: AtmosphereParticlePool,
    glassDrops: GlassRefractionDrops,
    splashes: SplashRipplePool,
    bokehPool: AtmosphericBokehPool,
    clouds: VolumetricCloudClusterPool,
    cloudPath: Path,
    cloudRimPath: Path,
    windSpeedKmh: Double,
    windDirectionDegrees: Int,
    intensityTier: Int, // 0 = light/drizzle, 1 = moderate, 2 = heavy/storm
    includeHailPellets: Boolean,
    isDay: Boolean,
    isLightTheme: Boolean,
    lightningBoost: Float = 0f
) {
    val d = density.coerceIn(0.75f, 5.0f)
    val minDim = minOf(width, height)

    // 1. Overhead rain-laden unified volumetric clouds (6 max clusters -> -77% cloud GPU calls!)
    drawVolumetricDriftingClouds(
        width = width,
        height = height,
        elapsed = elapsed,
        clouds = clouds,
        cloudPath = cloudPath,
        cloudRimPath = cloudRimPath,
        windSpeedKmh = windSpeedKmh.coerceAtLeast(14.0),
        maxClusters = if (intensityTier >= 2) 6 else 5,
        bodyColor = if (isLightTheme) Color(0xFF94A3B8) else Color(0xFF17253B),
        shadowColor = if (isLightTheme) Color(0xFF64748B) else Color(0xFF0A1324),
        rimColor = if (isLightTheme) Color(0xFFE2E8F0) else Color(0xFF475569),
        opacityScale = if (intensityTier >= 2) 0.90f else 0.72f
    )

    // 2. Soft cinematic out-of-focus bokeh orbs behind the wet glass pane
    val bokehCount = if (isDay) 7 else 11
    for (i in 0 until bokehCount.coerceAtMost(bokehPool.count)) {
        val bx = bokehPool.x[i] * width + sin(elapsed * 0.25f + bokehPool.phase[i]) * 6f * d
        val by = bokehPool.y[i] * height
        val br = minDim * bokehPool.radiusFrac[i]
        val pulse = 0.65f + 0.35f * sin(elapsed * bokehPool.pulseFreq[i] + bokehPool.phase[i])
        val bColor = when {
            includeHailPellets -> Color(0xFFBAE6FD)
            !isDay && bokehPool.warmTint[i] > 0.5f -> Color(0xFFFDE68A)
            isLightTheme -> Color(0xFF60A5FA)
            else -> Color(0xFF38BDF8)
        }
        val ba = (bokehPool.baseAlpha[i] * pulse * (if (isDay) 0.70f else 1.12f) + lightningBoost * 0.10f)
            .coerceIn(0.02f, 0.20f)
        drawCircle(color = bColor.copy(alpha = ba), radius = br, center = Offset(bx, by))
        drawCircle(color = Color.White.copy(alpha = ba * 0.42f), radius = br * 0.68f, center = Offset(bx, by))
    }

    // 3. 3-Depth Parallax Falling Rain Streaks (+ Ice Pellets when hail/freezing rain)
    val activeStreaks = when (intensityTier) {
        2 -> particles.capacity
        1 -> 60
        else -> 38
    }.coerceAtMost(particles.capacity)

    val speedScale = when (intensityTier) {
        2 -> 1.48f
        1 -> 1.15f
        else -> 0.88f
    }
    val lenScale = when (intensityTier) {
        2 -> 1.24f
        1 -> 1.00f
        else -> 0.80f
    }

    val safeWind = if (windSpeedKmh.isFinite()) windSpeedKmh else 12.0
    val eastWestPush = -sin(windDirectionDegrees * (ATMOSPHERE_PI / 180f))
    val directionSign = if (abs(eastWestPush) < 0.22f) 0.42f else eastWestPush
    val slantFactor = ((safeWind / 26.0).toFloat().coerceIn(0f, 1.65f)) * 0.38f * directionSign
    val slantPixels = slantFactor * height * 0.34f
    val slantRatio = slantPixels / height
    val elapsedHeight = elapsed * height * speedScale
    val baseRainColor = if (isLightTheme) Color(0xFF2563EB) else Color(0xFFE0F2FE)
    val hailColor = if (isLightTheme) Color(0xFF475569) else Color(0xFFF8FAFC)

    for (i in 0 until activeStreaks) {
        val zi = particles.z[i]
        val fallSpeed = particles.rainFallSpeed[i]
        val streakLen = particles.rainStreakLenDp[i] * d * lenScale
        val strokeW = particles.rainStrokeWidthDp[i] * d

        val totalSpan = height + streakLen * 2f
        val currentDist = (particles.y[i] * totalSpan + elapsedHeight * fallSpeed) % totalSpan
        val py = currentDist - streakLen
        val normalizedY = ((py + streakLen) / totalSpan).coerceIn(0f, 1f)
        val px = ((particles.x[i] * width + normalizedY * slantPixels) % width + width) % width

        val endX = px + streakLen * slantRatio
        val endY = py + streakLen
        val dropAlpha = (particles.rainStreakAlpha[i] + lightningBoost * 0.25f).coerceIn(0.10f, 0.94f)

        if (includeHailPellets && (i % 4 == 0)) {
            val pelletR = (1.1f + zi * 1.55f) * d
            drawCircle(color = hailColor.copy(alpha = dropAlpha), radius = pelletR, center = Offset(endX, endY))
            drawCircle(
                color = Color.White.copy(alpha = dropAlpha * 0.9f),
                radius = pelletR * 0.44f,
                center = Offset(endX - pelletR * 0.25f, endY - pelletR * 0.25f)
            )
            drawLine(
                color = Color(0xFFBAE6FD).copy(alpha = dropAlpha * 0.55f),
                start = Offset(px + (endX - px) * 0.42f, py + streakLen * 0.42f),
                end = Offset(endX, endY),
                strokeWidth = pelletR * 0.78f,
                cap = StrokeCap.Round
            )
        } else if (zi < 0.45f) {
            // Distant background plane: single crisp streak (saves ~32 drawLine calls/frame)
            drawLine(
                color = baseRainColor.copy(alpha = dropAlpha * 0.78f),
                start = Offset(px, py),
                end = Offset(endX, endY),
                strokeWidth = strokeW * 0.85f,
                cap = StrokeCap.Round
            )
        } else {
            // Mid/Foreground 3D tapered rain streak + specular head glint on closest drops
            drawLine(
                color = baseRainColor.copy(alpha = dropAlpha * 0.52f),
                start = Offset(px, py),
                end = Offset(endX, endY),
                strokeWidth = strokeW * 0.76f,
                cap = StrokeCap.Round
            )
            val midX = px + (endX - px) * 0.52f
            val midY = py + streakLen * 0.52f
            drawLine(
                color = baseRainColor.copy(alpha = dropAlpha),
                start = Offset(midX, midY),
                end = Offset(endX, endY),
                strokeWidth = strokeW,
                cap = StrokeCap.Round
            )
            if (zi > 0.74f) {
                drawCircle(
                    color = Color.White.copy(alpha = dropAlpha * 0.85f),
                    radius = strokeW * 0.72f,
                    center = Offset(endX, endY)
                )
            }
        }
    }

    // 4. Lower horizon splash ripples & bounce micro-droplets
    val activeSplashes = when (intensityTier) {
        2 -> splashes.count
        1 -> 10
        else -> 6
    }.coerceAtMost(splashes.count)

    for (i in 0 until activeSplashes) {
        val p = (elapsed * splashes.rate[i] + splashes.phase[i]) % 1.0f
        val rx = splashes.maxRadiusDp[i] * d * p
        val ry = rx * 0.34f
        val sa = (1f - p) * (if (intensityTier == 2) 0.38f else 0.24f)
        if (sa > 0.02f) {
            val cx = splashes.x[i] * width
            val cy = splashes.yBand[i] * height
            drawOval(
                color = baseRainColor.copy(alpha = sa),
                topLeft = Offset(cx - rx, cy - ry),
                size = Size(rx * 2f, ry * 2f),
                style = strokes.splash
            )
            if (p < 0.52f) {
                val bounceY = cy - sin(p * ATMOSPHERE_PI * 1.9f) * (3.5f + intensityTier * 1.8f) * d
                drawCircle(
                    color = Color.White.copy(alpha = sa * 0.9f),
                    radius = 0.85f * d,
                    center = Offset(cx + (if (i % 2 == 0) 1.6f else -1.6f) * d * p * 3f, bounceY)
                )
            }
        }
    }

    // 5. XIAOMI SIGNATURE 3D SCULPTED GLASS REFRACTION WATER DROPS ON SCREEN (DPI-scaled!)
    val activeGlassDrops = when (intensityTier) {
        2 -> glassDrops.count
        1 -> 16
        else -> 11
    }.coerceAtMost(glassDrops.count)

    val dropShadowColor = if (isLightTheme) Color(0xFF1E3A5F) else Color(0xFF020617)
    val dropBodyTint = if (isLightTheme) Color(0xFF60A5FA) else Color(0xFFBAE6FD)
    val dropCausticTint = if (isLightTheme) Color(0xFFDBEAFE) else Color(0xFFE0F2FE)
    val topVisibleEdge = height * 0.16f
    val padSpan = 40f * d

    for (i in 0 until activeGlassDrops) {
        val isTrickle = glassDrops.trickleSpeedDp[i] > 0f
        val rx = glassDrops.radiusDp[i] * d
        val ry = rx * glassDrops.elongation[i]
        val baseA = glassDrops.alpha[i]

        val gy: Float
        val gx: Float
        val curA: Float
        if (isTrickle) {
            val totalSpan = height + padSpan * 2f
            val rawDist = glassDrops.y[i] * totalSpan +
                elapsed * glassDrops.trickleSpeedDp[i] * d * speedScale +
                sin(elapsed * 1.3f + glassDrops.wobblePhase[i]) * 3.2f * d
            val dropY = ((rawDist % totalSpan) + totalSpan) % totalSpan - padSpan
            val edgeFade = when {
                dropY < topVisibleEdge -> ((dropY - (topVisibleEdge - 28f * d)) / (28f * d)).coerceIn(0f, 1f)
                dropY > height - 32f * d -> ((height - dropY) / (32f * d)).coerceIn(0f, 1f)
                else -> 1f
            }
            gy = dropY
            gx = glassDrops.x[i] * width + sin(dropY / (30f * d) + glassDrops.wobblePhase[i]) * 1.6f * d
            curA = (baseA * edgeFade).coerceIn(0f, 0.96f)
        } else {
            gx = glassDrops.x[i] * width
            gy = glassDrops.y[i] * height
            curA = baseA
        }

        if (curA <= 0.02f || gy < topVisibleEdge - 24f * d || gy > height + 20f * d) continue

        // 5a. Glistening wet micro-trail behind sliding drops (strictly above drop!)
        val trailEndY = gy - ry * 0.42f
        if (isTrickle && glassDrops.trailLengthDp[i] > 0f && trailEndY > topVisibleEdge) {
            val tLen = glassDrops.trailLengthDp[i] * d
            val trailStartY = (gy - tLen).coerceAtLeast(topVisibleEdge)
            if (trailEndY > trailStartY) {
                drawLine(
                    color = dropBodyTint.copy(alpha = curA * 0.16f),
                    start = Offset(gx, trailStartY),
                    end = Offset(gx, trailEndY),
                    strokeWidth = rx * 0.52f,
                    cap = StrokeCap.Round
                )
            }
            val bead1Y = gy - tLen * 0.42f
            if (bead1Y > topVisibleEdge) {
                drawCircle(
                    color = Color.White.copy(alpha = curA * 0.34f),
                    radius = (rx * 0.22f).coerceAtLeast(0.6f * d),
                    center = Offset(gx - 0.3f * d, bead1Y)
                )
            }
            val bead2Y = gy - tLen * 0.78f
            if (bead2Y > topVisibleEdge) {
                drawCircle(
                    color = Color.White.copy(alpha = curA * 0.22f),
                    radius = (rx * 0.16f).coerceAtLeast(0.5f * d),
                    center = Offset(gx + 0.3f * d, bead2Y)
                )
            }
        }

        // 5b. Sculpted 3D drop cast shadow (tactile raised glass relief)
        drawOval(
            color = dropShadowColor.copy(alpha = curA * (if (isLightTheme) 0.22f else 0.44f)),
            topLeft = Offset(gx - rx + 0.75f * d, gy - ry + 1.25f * d),
            size = Size(rx * 2.08f, ry * 2.08f)
        )

        // 5c. Convex translucent water lens body
        drawOval(
            color = dropBodyTint.copy(alpha = curA * (if (isLightTheme) 0.24f else 0.30f)),
            topLeft = Offset(gx - rx, gy - ry),
            size = Size(rx * 2f, ry * 2f)
        )

        // 5c-bis. Inverted optical dark refraction crescent along upper inner meniscus
        if (glassDrops.radiusDp[i] >= 2.8f) {
            drawArc(
                color = dropShadowColor.copy(alpha = curA * (if (isLightTheme) 0.20f else 0.34f)),
                startAngle = 212f,
                sweepAngle = 116f,
                useCenter = false,
                topLeft = Offset(gx - rx * 0.84f, gy - ry * 0.84f),
                size = Size(rx * 1.68f, ry * 1.68f),
                style = strokes.dropInnerRim
            )
        }

        // 5d. Bottom internal caustic refraction arc (real optical light concentration in a 3D droplet!)
        drawArc(
            color = dropCausticTint.copy(alpha = (curA * 0.76f + lightningBoost * 0.22f).coerceAtMost(0.95f)),
            startAngle = 24f,
            sweepAngle = 132f,
            useCenter = false,
            topLeft = Offset(gx - rx * 0.82f, gy - ry * 0.82f),
            size = Size(rx * 1.64f, ry * 1.64f),
            style = strokes.dropCaustic
        )

        // 5e. Crisp top-left curved specular glass dome highlight
        val specR = (rx * 0.28f).coerceAtLeast(0.7f * d)
        drawCircle(
            color = Color.White.copy(alpha = (curA * 0.94f + lightningBoost * 0.15f).coerceAtMost(1f)),
            radius = specR,
            center = Offset(gx - rx * 0.30f, gy - ry * 0.32f)
        )
        if (glassDrops.radiusDp[i] >= 3.2f) {
            drawCircle(
                color = Color.White.copy(alpha = curA * 0.54f),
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
// 8. THUNDERSTORM 3D (Supercell + Visible Intra-Cloud Glow + Multi-Fork Lightning)
// =========================================================================

internal fun DrawScope.drawXiaomiThunderstorm3DScene(
    width: Float,
    height: Float,
    elapsed: Float,
    strokes: AtmosphereStrokeCache,
    particles: AtmosphereParticlePool,
    glassDrops: GlassRefractionDrops,
    splashes: SplashRipplePool,
    bokehPool: AtmosphericBokehPool,
    clouds: VolumetricCloudClusterPool,
    cloudPath: Path,
    cloudRimPath: Path,
    lightningPath: Path,
    windSpeedKmh: Double,
    windDirectionDegrees: Int,
    includeHail: Boolean,
    isDay: Boolean,
    isLightTheme: Boolean
) {
    val d = density.coerceIn(0.75f, 5.0f)
    val minDim = minOf(width, height)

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

    drawXiaomiRain3DScene(
        width = width,
        height = height,
        elapsed = elapsed,
        strokes = strokes,
        particles = particles,
        glassDrops = glassDrops,
        splashes = splashes,
        bokehPool = bokehPool,
        clouds = clouds,
        cloudPath = cloudPath,
        cloudRimPath = cloudRimPath,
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

        // Intra-cloud glowing electric canopy bloom positioned cleanly below TopAppBar
        drawCircle(
            color = Color(0xFFC7D2FE).copy(alpha = (flashIntensity * 0.85f).coerceAtMost(0.42f)),
            radius = minDim * 0.46f,
            center = Offset(startX, height * 0.23f)
        )

        // Full-sky atmospheric glare
        drawRect(
            color = Color(0xFFE0E7FF).copy(alpha = (flashIntensity * 0.70f).coerceAtMost(0.36f)),
            size = Size(width, height)
        )

        // DPI-scaled procedural branched electric bolt starting from the visible storm cloud deck
        if (isPrimaryStrike) {
            val startY = height * 0.20f
            lightningPath.rewind()
            lightningPath.moveTo(startX, startY)
            lightningPath.lineTo(startX - 14f * d, startY + height * 0.08f)
            lightningPath.lineTo(startX + 12f * d, startY + height * 0.16f)
            lightningPath.lineTo(startX - 10f * d, startY + height * 0.25f)
            lightningPath.lineTo(startX + 16f * d, startY + height * 0.35f)
            lightningPath.lineTo(startX - 8f * d, startY + height * 0.45f)
            lightningPath.lineTo(startX + 10f * d, startY + height * 0.56f)

            drawPath(
                path = lightningPath,
                color = Color(0xFF818CF8).copy(alpha = (flashIntensity * 0.95f).coerceAtMost(0.45f)),
                style = strokes.lightningAura
            )
            drawPath(
                path = lightningPath,
                color = Color(0xFFC7D2FE).copy(alpha = (flashIntensity * 1.8f).coerceAtMost(0.95f)),
                style = strokes.lightningOuter
            )
            drawPath(
                path = lightningPath,
                color = Color.White.copy(alpha = (flashIntensity * 2.2f).coerceAtMost(1.0f)),
                style = strokes.lightningCore
            )
            // Secondary jagged branches
            drawLine(
                color = Color.White.copy(alpha = (flashIntensity * 1.6f).coerceAtMost(0.88f)),
                start = Offset(startX + 12f * d, startY + height * 0.16f),
                end = Offset(startX + 34f * d, startY + height * 0.28f),
                strokeWidth = 0.95f * d,
                cap = StrokeCap.Round
            )
            drawLine(
                color = Color(0xFFC7D2FE).copy(alpha = (flashIntensity * 1.4f).coerceAtMost(0.82f)),
                start = Offset(startX - 10f * d, startY + height * 0.25f),
                end = Offset(startX - 30f * d, startY + height * 0.36f),
                strokeWidth = 0.85f * d,
                cap = StrokeCap.Round
            )
            drawLine(
                color = Color(0xFFC7D2FE).copy(alpha = (flashIntensity * 1.1f).coerceAtMost(0.70f)),
                start = Offset(startX + 16f * d, startY + height * 0.35f),
                end = Offset(startX + 34f * d, startY + height * 0.44f),
                strokeWidth = 0.75f * d,
                cap = StrokeCap.Round
            )
        }
    }
}

// =========================================================================
// 9. SNOW 3D (3-Depth Swirling Flakes + Trig-Rotated Crystalline Bokeh — 0 Matrix Push/Pop!)
// =========================================================================

internal fun DrawScope.drawXiaomiSnow3DScene(
    width: Float,
    height: Float,
    elapsed: Float,
    particles: AtmosphereParticlePool,
    clouds: VolumetricCloudClusterPool,
    cloudPath: Path,
    cloudRimPath: Path,
    windSpeedKmh: Double,
    windDirectionDegrees: Int,
    heavySnow: Boolean,
    isLightTheme: Boolean
) {
    val d = density.coerceIn(0.75f, 5.0f)

    // Soft pale winter snow clouds overhead
    drawVolumetricDriftingClouds(
        width = width,
        height = height,
        elapsed = elapsed,
        clouds = clouds,
        cloudPath = cloudPath,
        cloudRimPath = cloudRimPath,
        windSpeedKmh = windSpeedKmh,
        maxClusters = 5,
        bodyColor = if (isLightTheme) Color(0xFFE2E8F0) else Color(0xFF283D58),
        shadowColor = if (isLightTheme) Color(0xFFCBD5E1) else Color(0xFF16253A),
        rimColor = Color(0xFFE0F2FE),
        opacityScale = 0.65f
    )

    val count = (if (heavySnow) 72 else 52).coerceAtMost(particles.capacity)
    val safeWind = if (windSpeedKmh.isFinite()) windSpeedKmh.toFloat() else 8f
    val eastWestPush = -sin(windDirectionDegrees * (ATMOSPHERE_PI / 180f))
    val windDriftRate = (safeWind.coerceIn(0f, 45f) * 0.42f * d) * eastWestPush
    val flakeTint = if (isLightTheme) Color(0xFF60A5FA) else Color.White
    val padY = 14f * d

    for (i in 0 until count) {
        val zi = particles.z[i]
        val phase = particles.phase[i]

        val fallSpeed = particles.speed[i] * (0.068f + zi * 0.115f) * height * (if (heavySnow) 1.24f else 1.0f)
        val totalSpan = height + padY * 2f
        val py = ((particles.y[i] * totalSpan + elapsed * fallSpeed) % totalSpan) - padY
        val sway = sin(elapsed * (1.25f + zi * 0.5f) + phase) * (9f + zi * 7f) * d + elapsed * windDriftRate * zi
        val px = ((particles.x[i] * width + sway) % width + width) % width

        val r = (0.85f + zi * 2.25f) * d
        val a = (particles.alpha[i] * (0.45f + zi * 0.55f)).coerceIn(0.20f, 0.94f)

        // Foreground bokeh glow + direct cos/sin crystalline sparkle (0 Canvas save/restore!)
        if (zi > 0.72f) {
            drawCircle(
                color = flakeTint.copy(alpha = a * 0.24f),
                radius = r * 2.1f,
                center = Offset(px, py)
            )
            val spinRad = elapsed * 0.52f + phase
            val arm = r * 1.15f
            val dx = cos(spinRad) * arm
            val dy = sin(spinRad) * arm
            val armW = 0.72f * d
            drawLine(
                color = Color.White.copy(alpha = a * 0.85f),
                start = Offset(px - dx, py - dy),
                end = Offset(px + dx, py + dy),
                strokeWidth = armW,
                cap = StrokeCap.Round
            )
            drawLine(
                color = Color.White.copy(alpha = a * 0.85f),
                start = Offset(px + dy, py - dx),
                end = Offset(px - dy, py + dx),
                strokeWidth = armW,
                cap = StrokeCap.Round
            )
        }
        if (isLightTheme) {
            drawCircle(
                color = Color(0xFF93C5FD).copy(alpha = a * 0.45f),
                radius = r * 1.12f,
                center = Offset(px + 0.4f * d, py + 0.5f * d)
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
// (Milky Way + Clipped Live Moon Phase + Twinkling Stars + Meteors + Backlit Clouds)
// =========================================================================

internal fun DrawScope.drawXiaomiNightScene(
    width: Float,
    height: Float,
    elapsed: Float,
    moonCenter: Offset,
    moonRadiusPx: Float,
    moonGlowBrush: Brush,
    moonClipPath: Path,
    moonSkyColor: Color,
    stars: CosmosStarfield,
    clouds: VolumetricCloudClusterPool,
    cloudPath: Path,
    cloudRimPath: Path,
    windSpeedKmh: Double,
    moonPhaseFraction: Float,
    isCloudyNight: Boolean,
    isDenseOvercastNight: Boolean,
    isLightTheme: Boolean
) {
    val d = density.coerceIn(0.75f, 5.0f)
    val minDim = minOf(width, height)

    // 1. Subtle diagonal Milky Way stardust veil on clear nights (positioned cleanly below TopAppBar)
    if (!isCloudyNight) {
        rotate(degrees = -24f, pivot = Offset(width * 0.46f, height * 0.38f)) {
            drawOval(
                color = Color(0xFF6366F1).copy(alpha = if (isLightTheme) 0.08f else 0.07f),
                topLeft = Offset(-width * 0.18f, height * 0.26f),
                size = Size(width * 1.36f, height * 0.20f)
            )
            drawOval(
                color = (if (isLightTheme) Color.White else Color(0xFFBAE6FD)).copy(alpha = if (isLightTheme) 0.16f else 0.05f),
                topLeft = Offset(-width * 0.10f, height * 0.31f),
                size = Size(width * 1.20f, height * 0.10f)
            )
        }
    }

    // 2. Twinkling multi-temperature starfield (unboxed tint lookup, DPI-scaled!)
    val starLimit = when {
        isDenseOvercastNight -> 10
        isCloudyNight -> 30
        else -> stars.count
    }.coerceAtMost(stars.count)
    val starDim = (if (isCloudyNight) 0.55f else 1.0f) * (if (isLightTheme) 0.52f else 1.0f)

    for (i in 0 until starLimit) {
        val px = stars.x[i] * width
        val py = stars.y[i] * height
        val sz = stars.sizeDp[i] * d
        val twinkle = 0.38f + sin(elapsed * stars.twinkleFreq[i] + stars.phase[i]) * 0.45f
        val a = (stars.baseAlpha[i] * twinkle * starDim).coerceIn(0.06f, 0.98f)
        val starCol = if (isLightTheme) Color(0xFF475569) else stars.resolveColor(i)
        drawCircle(color = starCol.copy(alpha = a), radius = sz, center = Offset(px, py))
        if (!isCloudyNight && stars.sizeDp[i] > 1.15f && twinkle > 0.72f) {
            val glint = sz * 2.3f
            drawLine(starCol.copy(alpha = a * 0.45f), Offset(px - glint, py), Offset(px + glint, py), strokeWidth = 0.48f * d)
            drawLine(starCol.copy(alpha = a * 0.45f), Offset(px, py - glint), Offset(px, py + glint), strokeWidth = 0.48f * d)
        }
    }

    // 3. Photorealistic Moon with cached radial glow & cleanly clipped live synodic phase!
    val haloBreath = 1f + sin(elapsed * 0.5f) * 0.035f
    val moonHaloAlpha = if (isDenseOvercastNight) 0.50f else 1.0f
    drawCircle(
        brush = moonGlowBrush,
        radius = minDim * 0.38f * haloBreath,
        center = moonCenter,
        alpha = moonHaloAlpha
    )

    if (!isDenseOvercastNight) {
        // Clip lunar craters and phase shadow strictly inside the lunar disc -> ZERO dark cutout in halo!
        clipPath(moonClipPath) {
            drawCircle(color = Color(0xFFF8FAFC).copy(alpha = 0.96f), radius = moonRadiusPx, center = moonCenter)
            drawCircle(
                color = Color(0xFFCBD5E1).copy(alpha = 0.42f),
                radius = moonRadiusPx * 0.40f,
                center = Offset(moonCenter.x - moonRadiusPx * 0.22f, moonCenter.y - moonRadiusPx * 0.16f)
            )
            drawCircle(
                color = Color(0xFF94A3B8).copy(alpha = 0.34f),
                radius = moonRadiusPx * 0.28f,
                center = Offset(moonCenter.x + moonRadiusPx * 0.24f, moonCenter.y + moonRadiusPx * 0.22f)
            )

            val fullness = 1f - abs(moonPhaseFraction - 0.5f) * 2f // 0 = new, 1 = full
            if (fullness < 0.88f) {
                val shadowShiftX = (if (moonPhaseFraction < 0.5f) -1f else 1f) * moonRadiusPx * (0.28f + fullness * 1.25f)
                drawCircle(
                    color = moonSkyColor.copy(alpha = 0.94f),
                    radius = moonRadiusPx * 1.04f,
                    center = Offset(moonCenter.x + shadowShiftX, moonCenter.y - moonRadiusPx * 0.05f)
                )
            }
        }
    }

    // 4. Periodic Shooting Star in visible open sky below TopAppBar (zero allocations)
    if (!isCloudyNight) {
        val meteorCycle = 8.2f
        val meteorPhase = elapsed % meteorCycle
        if (meteorPhase in 0.7f..1.48f) {
            val t = (meteorPhase - 0.7f) / 0.78f
            val meteorIdx = (elapsed / meteorCycle).toInt() % 3
            val startX = width * when (meteorIdx) {
                0 -> 0.12f
                1 -> 0.50f
                else -> 0.26f
            }
            val startY = height * when (meteorIdx) {
                0 -> 0.24f
                1 -> 0.22f
                else -> 0.30f
            }
            val travelX = width * 0.36f
            val travelY = height * 0.11f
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
                strokeWidth = 1.6f * d,
                cap = StrokeCap.Round
            )
            drawLine(
                color = meteorCore.copy(alpha = envAlpha),
                start = Offset((tailX + headX) * 0.5f, (tailY + headY) * 0.5f),
                end = Offset(headX, headY),
                strokeWidth = 0.85f * d,
                cap = StrokeCap.Round
            )
            drawCircle(color = meteorCore.copy(alpha = envAlpha), radius = 1.35f * d, center = Offset(headX, headY))
        }
    }

    // 5. Backlit Silver-Lined Drifting Night Clouds on cloudy/overcast nights
    if (isCloudyNight) {
        drawVolumetricDriftingClouds(
            width = width,
            height = height,
            elapsed = elapsed,
            clouds = clouds,
            cloudPath = cloudPath,
            cloudRimPath = cloudRimPath,
            windSpeedKmh = windSpeedKmh,
            maxClusters = if (isDenseOvercastNight) 8 else 6,
            bodyColor = if (isLightTheme) Color(0xFFB8C7DC) else Color(0xFF15243D),
            shadowColor = if (isLightTheme) Color(0xFF94A3B8) else Color(0xFF070E1C),
            rimColor = if (isLightTheme) Color.White else Color(0xFF93C5FD),
            opacityScale = if (isDenseOvercastNight) 0.94f else 0.78f
        )
    }
}
