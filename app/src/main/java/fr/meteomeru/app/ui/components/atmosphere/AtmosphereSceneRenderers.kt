package fr.meteomeru.app.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

// =========================================================================
// PRE-CACHED COLOR FILTERS (ZERO per-frame ColorFilter.tint allocations)
// =========================================================================

private val MILKY_WAY_LIGHT_FILTER = ColorFilter.tint(Color(0xFF7D95B5))
private val MILKY_WAY_DARK_FILTER = ColorFilter.tint(Color(0xFF5D78B8))
private val STORM_FLASH_TINT_FILTER = ColorFilter.tint(Color(0xFFD6E4FF))
private val SUN_MOTE_GOLDEN_FILTER = ColorFilter.tint(Color(0xFFFFDFA6))
private val SUN_MOTE_DAY_FILTER = ColorFilter.tint(Color(0xFFFFFBF0))
private val SNOW_LIGHT_FILTER = ColorFilter.tint(Color(0xFF5C82A8))
private val SNOW_DARK_FILTER = ColorFilter.tint(Color(0xFFF4FAFF))
private val STAR_LIGHT_FILTER = ColorFilter.tint(Color(0xFF334155))
private val STAR_TINT_FILTERS = arrayOf(
    ColorFilter.tint(STAR_COLOR_B),
    ColorFilter.tint(STAR_COLOR_A),
    ColorFilter.tint(STAR_COLOR_G),
    ColorFilter.tint(STAR_COLOR_K)
)

// Pre-allocated beam angle offsets for crisp diagonal sunbeam shafts (zero per-frame allocs)
private val SUNBEAM_OFFSETS_RAD = floatArrayOf(-0.28f, -0.11f, 0.06f, 0.23f, 0.40f)
private val SUNBEAM_HALF_WIDTHS = floatArrayOf(0.050f, 0.036f, 0.062f, 0.042f, 0.048f)
private val PARTLY_CLOUDY_BEAM_RAD = floatArrayOf(-0.22f, -0.04f, 0.14f, 0.30f)

/**
 * Mutable cache for scene-dependent cloud ColorFilters, owned per `WeatherAtmosphere3DView`.
 */
internal class AtmosphereColorFilterCache {
    private var lastLit: Color = Color.Unspecified
    private var lastShadow: Color = Color.Unspecified
    var litFilter: ColorFilter = ColorFilter.tint(Color.White)
        private set
    var shadowFilter: ColorFilter = ColorFilter.tint(Color.Gray)
        private set

    fun update(cloudLit: Color, cloudShadow: Color) {
        if (cloudLit != lastLit) {
            lastLit = cloudLit
            litFilter = ColorFilter.tint(cloudLit)
        }
        if (cloudShadow != lastShadow) {
            lastShadow = cloudShadow
            shadowFilter = ColorFilter.tint(cloudShadow)
        }
    }
}

// =========================================================================
// PRE-CACHED HIGH-DEFINITION SPRITE GENERATORS (Called ONCE in remember)
// Guarantees crisp crystal snowflakes, sculpted cumulus & bokeh with ZERO BlurMaskFilter overhead.
// =========================================================================

/**
 * Smooth Gaussian radial bokeh sprite for depth-of-field foreground snow, star halos,
 * and delicate sunlit dust motes.
 */
internal fun createSoftBokehSprite(sizePx: Int = 32): ImageBitmap {
    val safeSize = sizePx.coerceIn(16, 128)
    val pixels = IntArray(safeSize * safeSize)
    val center = (safeSize - 1) * 0.5f
    val invR = 1f / center.coerceAtLeast(1f)
    for (y in 0 until safeSize) {
        val dy = (y - center) * invR
        for (x in 0 until safeSize) {
            val dx = (x - center) * invR
            val d2 = dx * dx + dy * dy
            if (d2 < 1f) {
                val edgeFade = (1f - d2) * (1f - d2)
                val core = exp(-d2 * 4.6f)
                val a = (core * 0.86f + edgeFade * 0.14f).coerceIn(0f, 1f)
                val alphaByte = (a * 255f).roundToInt().coerceIn(0, 255)
                pixels[y * safeSize + x] = (alphaByte shl 24) or 0x00FFFFFF
            }
        }
    }
    return Bitmap.createBitmap(pixels, safeSize, safeSize, Bitmap.Config.ARGB_8888).asImageBitmap()
}

/**
 * Sharp 6-armed hexagonal crystalline snowflake sprite (created ONCE in `remember`).
 * Features crisp dendritic primary arms, symmetrical 60-degree side branches, and a faceted
 * hexagonal crystal core for unmistakable high-definition winter snow.
 */
internal fun createCrispSnowflakeSprite(sizePx: Int = 48): ImageBitmap {
    val safeSize = sizePx.coerceIn(24, 128)
    val bitmap = Bitmap.createBitmap(safeSize, safeSize, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val cx = safeSize * 0.5f
    val cy = safeSize * 0.5f
    val r = safeSize * 0.44f

    val armPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = (safeSize * 0.052f).coerceAtLeast(1.4f)
    }
    val branchPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.argb(235, 255, 255, 255)
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeWidth = (safeSize * 0.038f).coerceAtLeast(1.1f)
    }
    val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        style = Paint.Style.FILL
    }

    // 6-fold hexagonal crystal symmetry (every 60 degrees)
    for (k in 0 until 6) {
        val angle = k * (ATMOSPHERE_PI / 3f)
        val dx = cos(angle)
        val dy = sin(angle)
        val tipX = cx + dx * r
        val tipY = cy + dy * r
        canvas.drawLine(cx, cy, tipX, tipY, armPaint)

        // Two pairs of 60-degree dendritic side branches per arm
        val b1BaseX = cx + dx * (r * 0.42f)
        val b1BaseY = cy + dy * (r * 0.42f)
        val b1Len = r * 0.28f
        val leftAngle = angle + (ATMOSPHERE_PI / 3f)
        val rightAngle = angle - (ATMOSPHERE_PI / 3f)
        canvas.drawLine(b1BaseX, b1BaseY, b1BaseX + cos(leftAngle) * b1Len, b1BaseY + sin(leftAngle) * b1Len, branchPaint)
        canvas.drawLine(b1BaseX, b1BaseY, b1BaseX + cos(rightAngle) * b1Len, b1BaseY + sin(rightAngle) * b1Len, branchPaint)

        val b2BaseX = cx + dx * (r * 0.70f)
        val b2BaseY = cy + dy * (r * 0.70f)
        val b2Len = r * 0.21f
        canvas.drawLine(b2BaseX, b2BaseY, b2BaseX + cos(leftAngle) * b2Len, b2BaseY + sin(leftAngle) * b2Len, branchPaint)
        canvas.drawLine(b2BaseX, b2BaseY, b2BaseX + cos(rightAngle) * b2Len, b2BaseY + sin(rightAngle) * b2Len, branchPaint)

        // Crisp crystalline facet dot at arm tip
        canvas.drawCircle(tipX, tipY, (safeSize * 0.032f).coerceAtLeast(0.9f), corePaint)
    }

    // Inner hexagonal crystal ring + bright core
    val hexR = r * 0.22f
    for (k in 0 until 6) {
        val a0 = k * (ATMOSPHERE_PI / 3f)
        val a1 = (k + 1) * (ATMOSPHERE_PI / 3f)
        canvas.drawLine(
            cx + cos(a0) * hexR,
            cy + sin(a0) * hexR,
            cx + cos(a1) * hexR,
            cy + sin(a1) * hexR,
            branchPaint
        )
    }
    canvas.drawCircle(cx, cy, (safeSize * 0.068f).coerceAtLeast(1.8f), corePaint)
    return bitmap.asImageBitmap()
}

/**
 * Crisp sculpted cauliflower cumulus cloud sprite for API 24–32 / software fallback rendering.
 * Combines 7 billowy cumulus lobes with high-frequency edge turbulence and a tightened
 * contour ramp so fallback clouds look genuinely sculpted rather than blurry blobs.
 */
internal fun createCrispCloudSprite(sizePx: Int = 96): ImageBitmap {
    val safeSize = sizePx.coerceIn(32, 160)
    val pixels = IntArray(safeSize * safeSize)
    val cx = (safeSize - 1) * 0.5f
    val cy = (safeSize - 1) * 0.5f
    val invRx = 1f / cx.coerceAtLeast(1f)
    val invRy = 1f / cy.coerceAtLeast(1f)

    // 7 sculpted cumulus turrets: broad flat-ish base + tall central cauliflower dome + side shoulders
    val lobeX = floatArrayOf(-0.46f, -0.24f, 0.00f, 0.24f, 0.46f, -0.12f, 0.16f)
    val lobeY = floatArrayOf(0.16f, -0.02f, -0.20f, -0.05f, 0.15f, 0.16f, 0.17f)
    val lobeR = floatArrayOf(0.38f, 0.48f, 0.52f, 0.45f, 0.36f, 0.46f, 0.44f)

    for (y in 0 until safeSize) {
        val ny = (y - cy) * invRy
        for (x in 0 until safeSize) {
            val nx = (x - cx) * invRx
            var density = 0f
            for (l in 0 until 7) {
                val dx = (nx - lobeX[l]) / lobeR[l]
                val dy = (ny - lobeY[l]) / (lobeR[l] * 0.88f)
                val d2 = dx * dx + dy * dy
                if (d2 < 1f) {
                    val w = 1f - d2
                    density += w * w * 0.62f
                }
            }
            if (density > 0.01f) {
                // Fine cauliflower contour modulation along cloud rim
                val rimRipple = 0.055f * sin(nx * 14.5f + ny * 9.2f) +
                    0.035f * cos(nx * 23.0f - ny * 17.5f)
                val flatBase = if (ny > 0.22f) ((0.64f - ny) / 0.42f).coerceIn(0f, 1f) else 1f
                val borderDist = sqrt(nx * nx + ny * ny)
                val borderFade = ((1f - borderDist) / 0.14f).coerceIn(0f, 1f)
                val sculpted = ((density + rimRipple - 0.26f) / 0.18f).coerceIn(0f, 1f)
                val smooth = sculpted * sculpted * (3f - 2f * sculpted)
                val a = (smooth * flatBase * borderFade).coerceIn(0f, 1f)
                val alphaByte = (a * 255f).roundToInt().coerceIn(0, 255)
                pixels[y * safeSize + x] = (alphaByte shl 24) or 0x00FFFFFF
            }
        }
    }
    return Bitmap.createBitmap(pixels, safeSize, safeSize, Bitmap.Config.ARGB_8888).asImageBitmap()
}

/**
 * Backwards-compatible cloud puff sprite generator (delegates to the crisp sculpted cumulus builder).
 */
internal fun createSoftCloudPuffSprite(sizePx: Int = 64): ImageBitmap =
    createCrispCloudSprite(sizePx = sizePx)

// =========================================================================
// FALLBACK ATMOSPHERIC SKY RENDERER (API 24–32 / Software / Robolectric)
// Sculpted cumulus sprites, horizon scattering & physical blooms — ZERO clipart paths!
// =========================================================================

internal fun DrawScope.drawFallbackAtmosphericSky(
    width: Float,
    height: Float,
    elapsed: Float,
    lightPos: Offset,
    sunCoronaBrush: Brush?,
    fogOrbBrush: Brush?,
    fogBankBrush: Brush?,
    cloudPuffSprite: ImageBitmap,
    clouds: VolumetricCloudClusterPool,
    bokehPool: AtmosphericBokehPool,
    windSpeedKmh: Double,
    params: AtmosphereAgslShader.SceneShaderParams,
    flashState: StormFlashState?,
    colorFilterCache: AtmosphereColorFilterCache,
    parallaxX: Float = 0f,
    parallaxY: Float = 0f
) {
    colorFilterCache.update(params.cloudLit, params.cloudShadow)
    val minDim = minOf(width, height).coerceAtLeast(1f)
    val safeWind = if (windSpeedKmh.isFinite()) windSpeedKmh.toFloat() else 10f
    val windMul = 0.60f + (safeWind / 26f).coerceIn(0f, 1.5f)
    val pxBase = parallaxX * minDim * 0.032f
    val pyBase = parallaxY * minDim * 0.020f

    // 1. High-definition Milky Way diagonal band on clear nights
    if (params.milkyWay > 0.01f) {
        rotate(degrees = -24f, pivot = Offset(width * 0.46f, height * 0.34f)) {
            drawImage(
                image = cloudPuffSprite,
                dstOffset = IntOffset(
                    (-width * 0.14f - pxBase * 0.25f).roundToInt(),
                    (height * 0.20f - pyBase * 0.25f).roundToInt()
                ),
                dstSize = IntSize((width * 1.28f).roundToInt(), (height * 0.26f).roundToInt()),
                alpha = params.milkyWay * (if (params.isLightTheme > 0.5f) 0.11f else 0.22f),
                colorFilter = if (params.isLightTheme > 0.5f) MILKY_WAY_LIGHT_FILTER else MILKY_WAY_DARK_FILTER
            )
        }
    }

    // 2. Crisp Mie solar bloom / fog orb
    if (sunCoronaBrush != null && params.sunIntensity > 0.01f) {
        val breath = 1f + sin(elapsed * 0.48f) * 0.025f
        drawCircle(
            brush = sunCoronaBrush,
            radius = minDim * 0.78f * breath,
            center = lightPos,
            alpha = (params.sunIntensity * (if (params.isLightTheme > 0.5f) 0.88f else 0.94f)).coerceIn(0f, 1f)
        )
    } else if (fogOrbBrush != null && params.fogDensity > 0.01f) {
        drawCircle(
            brush = fogOrbBrush,
            radius = minDim * 0.48f,
            center = lightPos,
            alpha = if (params.isLightTheme > 0.5f) 0.78f else 0.64f
        )
    }

    // 3. Sculpted 3-depth perspective cumulus sprites (lit crown + cool shadowed underside)
    val effectiveCover = maxOf(params.cloudCover, params.cloudLow, params.cloudMid, params.cloudHigh)
    if (effectiveCover > 0.08f) {
        val activeClouds = ((effectiveCover * clouds.count).roundToInt()).coerceIn(2, clouds.count)
        val wrapSpan = width * 1.65f
        val litTint = colorFilterCache.litFilter
        val shadowTint = colorFilterCache.shadowFilter

        for (i in 0 until activeClouds) {
            val layer = clouds.depthLayer[i]
            val layerDensity = when (layer) {
                0 -> params.cloudHigh
                1 -> params.cloudMid
                else -> params.cloudLow
            }
            if (layerDensity <= 0.02f) continue
            val layerParallax = 0.42f + layer * 0.38f
            val driftX = elapsed * clouds.speed[i] * width * windMul
            val cx = ((clouds.baseX[i] * wrapSpan + driftX) % wrapSpan) - width * 0.32f - pxBase * layerParallax
            val cy = clouds.baseY[i] * height + sin(elapsed * 0.22f + clouds.phase[i]) * minDim * 0.010f - pyBase * layerParallax
            val pw = (minDim * 0.50f * clouds.scale[i]).roundToInt().coerceAtLeast(36)
            val ph = (pw * 0.50f).roundToInt().coerceAtLeast(24)
            val baseA = ((0.24f + layer * 0.12f) * layerDensity).coerceIn(0.08f, 0.62f)

            // Cool dark underside offset slightly downward
            drawImage(
                image = cloudPuffSprite,
                dstOffset = IntOffset((cx - pw * 0.5f).roundToInt(), (cy - ph * 0.38f).roundToInt()),
                dstSize = IntSize(pw, ph),
                alpha = (baseA * 0.90f).coerceAtMost(0.68f),
                colorFilter = shadowTint
            )
            // Bright sunlit cauliflower crown offset slightly upward toward sun
            val sunShiftX = if (cx < lightPos.x) pw * 0.03f else -pw * 0.03f
            drawImage(
                image = cloudPuffSprite,
                dstOffset = IntOffset((cx - pw * 0.5f + sunShiftX).roundToInt(), (cy - ph * 0.54f).roundToInt()),
                dstSize = IntSize((pw * 0.96f).roundToInt().coerceAtLeast(32), (ph * 0.92f).roundToInt().coerceAtLeast(22)),
                alpha = (baseA * 0.88f).coerceAtMost(0.74f),
                colorFilter = litTint
            )
        }
    }

    // 4. Rolling fog / valley mist veil
    if (params.fogDensity > 0.01f) {
        if (fogBankBrush != null) {
            drawRect(brush = fogBankBrush, size = Size(width, height), alpha = (params.fogDensity * 0.74f).coerceIn(0f, 0.85f))
        }
        val fogFilter = colorFilterCache.litFilter
        val driftCount = 6.coerceAtMost(bokehPool.count)
        for (i in 0 until driftCount) {
            val mx = ((bokehPool.x[i] * width + elapsed * bokehPool.driftSpeed[i] * width * 0.9f) % (width * 1.4f)) - width * 0.2f - pxBase * 0.8f
            val my = bokehPool.y[i] * height - pyBase * 0.5f
            val mw = (minDim * 0.56f * (0.72f + (i % 3) * 0.24f)).roundToInt().coerceAtLeast(36)
            val mh = (mw * 0.38f).roundToInt().coerceAtLeast(24)
            drawImage(
                image = cloudPuffSprite,
                dstOffset = IntOffset((mx - mw * 0.5f).roundToInt(), (my - mh * 0.5f).roundToInt()),
                dstSize = IntSize(mw, mh),
                alpha = (params.fogDensity * 0.22f).coerceIn(0.04f, 0.28f),
                colorFilter = fogFilter
            )
        }
    }

    // 5. Fallback intra-cloud lightning glow
    if (flashState != null && flashState.sheetGlow > 0.01f) {
        val fx = width * flashState.originXFrac
        val fy = height * 0.22f
        val r = (minDim * 0.62f).roundToInt().coerceAtLeast(36)
        drawImage(
            image = cloudPuffSprite,
            dstOffset = IntOffset((fx - r).roundToInt(), (fy - r * 0.58f).roundToInt()),
            dstSize = IntSize(r * 2, (r * 1.18f).roundToInt()),
            alpha = (flashState.sheetGlow * 0.76f).coerceIn(0f, 0.68f),
            colorFilter = STORM_FLASH_TINT_FILTER
        )
    }
}

// =========================================================================
// 1 & 2. SUNNY DAY & GOLDEN HOUR OVERLAY
// Crisp solar disc core + tight optical ring + 5 diagonal sunbeam shafts
// + subtle lens-flare glints along sun-to-center axis + crisp sunlit motes
// =========================================================================

internal fun DrawScope.drawCinematicSunOverlay(
    width: Float,
    height: Float,
    elapsed: Float,
    lightPos: Offset,
    strokes: AtmosphereStrokeCache,
    overlayPath: Path,
    bokehSprite: ImageBitmap,
    bokehPool: AtmosphericBokehPool,
    isGoldenHour: Boolean,
    isLightTheme: Boolean,
    horizonGlowBrush: Brush?,
    parallaxX: Float = 0f,
    parallaxY: Float = 0f
) {
    val d = density.coerceIn(0.75f, 5.0f)
    val minDim = minOf(width, height).coerceAtLeast(1f)
    val pxOff = -parallaxX * 12f * d
    val pyOff = -parallaxY * 8f * d
    val sunCenter = Offset(lightPos.x + pxOff * 0.35f, lightPos.y + pyOff * 0.35f)

    val beamTint = if (isGoldenHour) Color(0xFFFFD08E) else Color(0xFFFFF8DC)
    val discCoreColor = if (isGoldenHour) Color(0xFFFFF3D6) else Color(0xFFFFFFFF)
    val ringColor = if (isGoldenHour) Color(0xFFFFC978) else Color(0xFFFFF5CC)

    // 1. 5 clean diagonal translucent sunbeam shafts gently breathing & shifting with parallax
    val centerX = width * 0.44f
    val centerY = height * 0.72f
    val baseDx = centerX - sunCenter.x
    val baseDy = (centerY - sunCenter.y).coerceAtLeast(minDim * 0.25f)
    val baseAngle = kotlin.math.atan2(baseDy, baseDx)
    val beamLen = maxOf(width, height) * 0.96f
    val beamBaseAlpha = if (isLightTheme) 0.085f else 0.115f

    for (i in 0 until SUNBEAM_OFFSETS_RAD.size) {
        val sway = sin(elapsed * (0.28f + i * 0.07f) + i * 1.4f) * 0.022f + parallaxX * 0.035f
        val angle = baseAngle + SUNBEAM_OFFSETS_RAD[i] + sway
        val breath = 0.68f + 0.32f * sin(elapsed * (0.42f + i * 0.11f) + i * 1.9f)
        val halfSpread = SUNBEAM_HALF_WIDTHS[i]
        val startOffset = 10f * d
        val tipHalfW = 4.5f * d
        val dirX = cos(angle)
        val dirY = sin(angle)
        val perpX = -dirY
        val perpY = dirX

        val sx = sunCenter.x + dirX * startOffset
        val sy = sunCenter.y + dirY * startOffset
        val endL = angle - halfSpread
        val endR = angle + halfSpread

        overlayPath.rewind()
        overlayPath.moveTo(sx + perpX * tipHalfW, sy + perpY * tipHalfW)
        overlayPath.lineTo(sunCenter.x + cos(endR) * beamLen, sunCenter.y + sin(endR) * beamLen)
        overlayPath.lineTo(sunCenter.x + cos(endL) * beamLen, sunCenter.y + sin(endL) * beamLen)
        overlayPath.lineTo(sx - perpX * tipHalfW, sy - perpY * tipHalfW)
        overlayPath.close()

        val shaftAlpha = (beamBaseAlpha * breath).coerceIn(0.02f, 0.18f)
        drawPath(path = overlayPath, color = beamTint.copy(alpha = shaftAlpha))

        // Crisp inner core ribbon inside each shaft for clean optical definition
        val innerHalf = halfSpread * 0.42f
        val innerEndL = angle - innerHalf
        val innerEndR = angle + innerHalf
        overlayPath.rewind()
        overlayPath.moveTo(sx + perpX * (tipHalfW * 0.45f), sy + perpY * (tipHalfW * 0.45f))
        overlayPath.lineTo(sunCenter.x + cos(innerEndR) * (beamLen * 0.78f), sunCenter.y + sin(innerEndR) * (beamLen * 0.78f))
        overlayPath.lineTo(sunCenter.x + cos(innerEndL) * (beamLen * 0.78f), sunCenter.y + sin(innerEndL) * (beamLen * 0.78f))
        overlayPath.lineTo(sx - perpX * (tipHalfW * 0.45f), sy - perpY * (tipHalfW * 0.45f))
        overlayPath.close()
        drawPath(path = overlayPath, color = Color.White.copy(alpha = shaftAlpha * 0.55f))
    }

    // 2. Crisp radiant solar disc core + tight optical ring
    val discBreath = 1f + sin(elapsed * 0.65f) * 0.03f
    drawCircle(
        color = ringColor.copy(alpha = if (isLightTheme) 0.34f else 0.46f),
        radius = 15.5f * d * discBreath,
        center = sunCenter
    )
    drawCircle(
        color = discCoreColor.copy(alpha = if (isLightTheme) 0.88f else 0.96f),
        radius = 8.4f * d,
        center = sunCenter
    )
    drawCircle(
        color = Color.White.copy(alpha = 0.98f),
        radius = 5.2f * d,
        center = sunCenter
    )
    drawCircle(
        color = ringColor.copy(alpha = if (isLightTheme) 0.42f else 0.54f),
        radius = 21.0f * d * discBreath,
        center = sunCenter,
        style = strokes.sunOpticalRing
    )

    // 3. Subtle optical lens-flare glints along sun-to-center axis
    val axisDx = width * 0.50f - sunCenter.x
    val axisDy = height * 0.46f - sunCenter.y
    val flareAlpha = if (isLightTheme) 0.16f else 0.24f
    val glint1 = Offset(sunCenter.x + axisDx * 0.42f, sunCenter.y + axisDy * 0.42f)
    val glint2 = Offset(sunCenter.x + axisDx * 0.78f, sunCenter.y + axisDy * 0.78f)
    val glint3 = Offset(sunCenter.x + axisDx * 1.18f, sunCenter.y + axisDy * 1.18f)

    drawCircle(color = ringColor.copy(alpha = flareAlpha * 0.65f), radius = 6.5f * d, center = glint1)
    drawCircle(color = ringColor.copy(alpha = flareAlpha), radius = 11.5f * d, center = glint2, style = strokes.flareRing)
    drawCircle(color = Color(0xFFB8E2FF).copy(alpha = flareAlpha * 0.55f), radius = 4.2f * d, center = glint2)
    drawCircle(color = beamTint.copy(alpha = flareAlpha * 0.72f), radius = 16.0f * d, center = glint3, style = strokes.flareRing)

    // 4. Crisp sunlit dust motes
    val moteTint = if (isGoldenHour) SUN_MOTE_GOLDEN_FILTER else SUN_MOTE_DAY_FILTER
    val alphaScale = if (isLightTheme) 0.52f else 0.85f
    for (i in 0 until 12.coerceAtMost(bokehPool.count)) {
        val depth = 0.5f + (i % 3) * 0.25f
        val mx = ((bokehPool.x[i] * width + elapsed * bokehPool.driftSpeed[i] * width * 0.55f + pxOff * depth) % width + width) % width
        val my = bokehPool.y[i] * height * 0.78f + sin(elapsed * 0.54f + bokehPool.phase[i]) * 5f * d + pyOff * depth
        val sz = ((3.2f + (i % 3) * 1.6f) * d).roundToInt().coerceAtLeast(4)
        val pulse = 0.45f + 0.55f * sin(elapsed * bokehPool.pulseFreq[i] + bokehPool.phase[i])
        val ma = (0.06f + 0.14f * pulse) * alphaScale
        drawImage(
            image = bokehSprite,
            dstOffset = IntOffset((mx - sz * 0.5f).roundToInt(), (my - sz * 0.5f).roundToInt()),
            dstSize = IntSize(sz, sz),
            alpha = ma.coerceIn(0.02f, 0.28f),
            colorFilter = moteTint
        )
        if (i < 5) {
            drawCircle(
                color = Color.White.copy(alpha = (ma * 1.25f).coerceAtMost(0.42f)),
                radius = 0.85f * d,
                center = Offset(mx, my)
            )
        }
    }

    if (isGoldenHour && horizonGlowBrush != null) {
        drawRect(brush = horizonGlowBrush, size = Size(width, height))
    }
}

// =========================================================================
// 3. PARTLY CLOUDY DAY OVERLAY
// Crisp diagonal crepuscular sunbeams breaking past the cloud deck + sunlit motes
// =========================================================================

internal fun DrawScope.drawPartlyCloudyOverlay(
    width: Float,
    height: Float,
    elapsed: Float,
    lightPos: Offset,
    overlayPath: Path,
    bokehSprite: ImageBitmap,
    bokehPool: AtmosphericBokehPool,
    isLightTheme: Boolean,
    parallaxX: Float = 0f,
    parallaxY: Float = 0f
) {
    val d = density.coerceIn(0.75f, 5.0f)
    val minDim = minOf(width, height).coerceAtLeast(1f)
    val pxOff = -parallaxX * 10f * d
    val pyOff = -parallaxY * 7f * d
    val sunAnchor = Offset(lightPos.x + pxOff * 0.3f, lightPos.y + pyOff * 0.3f)

    val baseDx = width * 0.42f - sunAnchor.x
    val baseDy = (height * 0.76f - sunAnchor.y).coerceAtLeast(minDim * 0.28f)
    val baseAngle = kotlin.math.atan2(baseDy, baseDx)
    val beamLen = maxOf(width, height) * 0.88f
    val beamColor = if (isLightTheme) Color(0xFFFFF8DC) else Color(0xFFFFF4D2)
    val baseAlpha = if (isLightTheme) 0.075f else 0.095f

    // Crisp crepuscular shafts emerging from cloud gaps (~18% down from sun anchor)
    for (i in 0 until PARTLY_CLOUDY_BEAM_RAD.size) {
        val drift = sin(elapsed * (0.24f + i * 0.06f) + i * 2.1f) * 0.025f + parallaxX * 0.03f
        val angle = baseAngle + PARTLY_CLOUDY_BEAM_RAD[i] + drift
        // Cloud-gap modulation so individual beams brighten & dim organically
        val gapMod = 0.45f + 0.55f * sin(elapsed * (0.36f + i * 0.09f) + i * 1.7f)
        val halfSpread = 0.038f + (i % 2) * 0.014f
        val dirX = cos(angle)
        val dirY = sin(angle)
        val perpX = -dirY
        val perpY = dirX
        val startDist = minDim * (0.09f + (i % 2) * 0.04f)
        val startHalfW = 7f * d

        val sx = sunAnchor.x + dirX * startDist
        val sy = sunAnchor.y + dirY * startDist

        overlayPath.rewind()
        overlayPath.moveTo(sx + perpX * startHalfW, sy + perpY * startHalfW)
        overlayPath.lineTo(sunAnchor.x + cos(angle + halfSpread) * beamLen, sunAnchor.y + sin(angle + halfSpread) * beamLen)
        overlayPath.lineTo(sunAnchor.x + cos(angle - halfSpread) * beamLen, sunAnchor.y + sin(angle - halfSpread) * beamLen)
        overlayPath.lineTo(sx - perpX * startHalfW, sy - perpY * startHalfW)
        overlayPath.close()

        drawPath(
            path = overlayPath,
            color = beamColor.copy(alpha = (baseAlpha * gapMod).coerceIn(0.015f, 0.14f))
        )
    }

    // Delicate sunlit dust motes
    val alphaScale = if (isLightTheme) 0.48f else 0.78f
    for (i in 0 until 8.coerceAtMost(bokehPool.count)) {
        val mx = ((bokehPool.x[i] * width + elapsed * bokehPool.driftSpeed[i] * width * 0.48f + pxOff) % width + width) % width
        val my = bokehPool.y[i] * height * 0.74f + sin(elapsed * 0.50f + bokehPool.phase[i]) * 4.5f * d + pyOff
        val sz = ((2.8f + (i % 3) * 1.4f) * d).roundToInt().coerceAtLeast(3)
        val pulse = 0.40f + 0.60f * sin(elapsed * bokehPool.pulseFreq[i] + bokehPool.phase[i])
        val ma = (0.05f + 0.11f * pulse) * alphaScale
        drawImage(
            image = bokehSprite,
            dstOffset = IntOffset((mx - sz * 0.5f).roundToInt(), (my - sz * 0.5f).roundToInt()),
            dstSize = IntSize(sz, sz),
            alpha = ma.coerceIn(0.02f, 0.22f),
            colorFilter = SUN_MOTE_DAY_FILTER
        )
    }
}

// =========================================================================
// 4. OVERCAST DAY OVERLAY
// Crisp wind-driven high-altitude vapor wisps / streaks moving with real wind
// =========================================================================

internal fun DrawScope.drawOvercastOverlay(
    width: Float,
    height: Float,
    elapsed: Float,
    bokehPool: AtmosphericBokehPool,
    windSpeedKmh: Double,
    windDirectionDegrees: Int,
    isLightTheme: Boolean,
    parallaxX: Float = 0f,
    parallaxY: Float = 0f
) {
    val d = density.coerceIn(0.75f, 5.0f)
    val safeWind = if (windSpeedKmh.isFinite()) windSpeedKmh.toFloat() else 12f
    val eastWest = -sin(windDirectionDegrees * (ATMOSPHERE_PI / 180f))
    val dirSign = if (abs(eastWest) < 0.20f) 1f else if (eastWest >= 0f) 1f else -1f
    val windRate = (0.018f + (safeWind / 42f).coerceIn(0f, 1.4f) * 0.048f) * dirSign
    val wispColor = if (isLightTheme) Color(0xFFFFFFFF) else Color(0xFFC5D6E8)
    val baseAlpha = if (isLightTheme) 0.18f else 0.13f

    val count = 12.coerceAtMost(bokehPool.count)
    val wrapSpan = width * 1.45f
    for (i in 0 until count) {
        val layer = i % 2
        val speedMul = if (layer == 0) 0.72f else 1.28f
        val pxShift = -parallaxX * (8f + layer * 7f) * d
        val pyShift = -parallaxY * (5f + layer * 4f) * d
        val len = width * (0.20f + (i % 4) * 0.07f)
        val rawX = ((bokehPool.x[i] * wrapSpan + elapsed * windRate * width * speedMul + pxShift) % wrapSpan + wrapSpan) % wrapSpan
        val x0 = rawX - width * 0.22f
        val y0 = (0.14f + bokehPool.y[i] * 0.56f) * height + sin(elapsed * 0.35f + bokehPool.phase[i]) * 4f * d + pyShift
        val dy = dirSign * len * 0.045f
        val pulse = 0.65f + 0.35f * sin(elapsed * 0.45f + bokehPool.phase[i])
        val a = (baseAlpha * pulse * (if (layer == 0) 0.8f else 1.0f)).coerceIn(0.03f, 0.24f)

        // Outer soft vapor ribbon + crisp inner wind filament
        drawLine(
            color = wispColor.copy(alpha = a * 0.48f),
            start = Offset(x0, y0),
            end = Offset(x0 + len, y0 + dy),
            strokeWidth = (3.6f + layer * 2.0f) * d,
            cap = StrokeCap.Round
        )
        drawLine(
            color = wispColor.copy(alpha = a),
            start = Offset(x0 + len * 0.16f, y0 + dy * 0.16f),
            end = Offset(x0 + len * 0.84f, y0 + dy * 0.84f),
            strokeWidth = (1.1f + layer * 0.45f) * d,
            cap = StrokeCap.Round
        )
    }
}

// =========================================================================
// 5. MIST / FOG OVERLAY
// Stratified perspective mist bands drifting at 3 parallax speeds
// + twinkling crystalline ice glints when isFreezingFog
// =========================================================================

internal fun DrawScope.drawMistFogOverlay(
    width: Float,
    height: Float,
    elapsed: Float,
    bokehPool: AtmosphericBokehPool,
    windSpeedKmh: Double,
    windDirectionDegrees: Int,
    isDenseFog: Boolean,
    isFreezingFog: Boolean,
    isLightTheme: Boolean,
    parallaxX: Float = 0f,
    parallaxY: Float = 0f
) {
    val d = density.coerceIn(0.75f, 5.0f)
    val safeWind = if (windSpeedKmh.isFinite()) windSpeedKmh.toFloat() else 6f
    val eastWest = -sin(windDirectionDegrees * (ATMOSPHERE_PI / 180f))
    val dirSign = if (abs(eastWest) < 0.18f) 1f else if (eastWest >= 0f) 1f else -1f
    val windBase = (0.012f + (safeWind / 36f).coerceIn(0f, 1.2f) * 0.026f) * dirSign

    val bandColor = when {
        isFreezingFog && isLightTheme -> Color(0xFFEAF5FF)
        isFreezingFog -> Color(0xFFCAE6FF)
        isLightTheme -> Color(0xFFF6F9FC)
        else -> Color(0xFFC8D8E8)
    }
    val densityBoost = if (isDenseFog) 1.22f else 0.90f
    val wrapSpan = width * 1.70f

    // 1. Stratified perspective mist bands at 3 distinct depth/parallax speeds
    for (i in 0 until 9) {
        val depthLayer = i % 3 // 0 = distant upper thin band, 1 = mid band, 2 = near broad lower band
        val speedMul = when (depthLayer) {
            0 -> 0.55f
            1 -> 1.00f
            else -> 1.65f
        }
        val pxShift = -parallaxX * (7f + depthLayer * 9f) * d
        val pyShift = -parallaxY * (4f + depthLayer * 5f) * d
        val yFrac = 0.24f + depthLayer * 0.21f + (i / 3) * 0.075f
        val bandY = yFrac * height + sin(elapsed * (0.25f + depthLayer * 0.12f) + i * 1.3f) * 5f * d + pyShift
        val bandLen = width * (0.58f + depthLayer * 0.22f)
        val rawX = ((bokehPool.x[i] * wrapSpan + elapsed * windBase * width * speedMul + pxShift) % wrapSpan + wrapSpan) % wrapSpan
        val x0 = rawX - width * 0.35f
        val strokeH = (8.5f + depthLayer * 7.5f) * d
        val a = ((0.08f + depthLayer * 0.045f) * densityBoost * (if (isLightTheme) 1.10f else 0.92f)).coerceIn(0.04f, 0.26f)

        drawLine(
            color = bandColor.copy(alpha = a * 0.52f),
            start = Offset(x0, bandY),
            end = Offset(x0 + bandLen, bandY),
            strokeWidth = strokeH,
            cap = StrokeCap.Round
        )
        drawLine(
            color = bandColor.copy(alpha = a),
            start = Offset(x0 + bandLen * 0.14f, bandY),
            end = Offset(x0 + bandLen * 0.86f, bandY),
            strokeWidth = strokeH * 0.36f,
            cap = StrokeCap.Round
        )
    }

    // 2. Twinkling crystalline ice glints when freezing fog (WMO 48)
    if (isFreezingFog) {
        val glintColor = if (isLightTheme) Color(0xFF4B7CA8) else Color(0xFFE6F6FF)
        val glintCount = 16.coerceAtMost(bokehPool.count)
        for (i in 0 until glintCount) {
            val sparkleWave = sin(elapsed * (1.8f + bokehPool.pulseFreq[i] * 2.1f) + bokehPool.phase[i])
            if (sparkleWave <= 0.32f) continue
            val strength = ((sparkleWave - 0.32f) / 0.68f).coerceIn(0f, 1f)
            val gx = ((bokehPool.x[i] * width + elapsed * windBase * width * 0.35f - parallaxX * 10f * d) % width + width) % width
            val gy = (0.18f + bokehPool.y[i] * 0.68f) * height - parallaxY * 6f * d
            val arm = (2.2f + (i % 3) * 1.1f) * d * (0.6f + 0.4f * strength)
            val ga = (strength * (if (isLightTheme) 0.72f else 0.92f)).coerceIn(0f, 0.95f)

            drawLine(glintColor.copy(alpha = ga * 0.80f), Offset(gx - arm, gy), Offset(gx + arm, gy), strokeWidth = 0.75f * d, cap = StrokeCap.Round)
            drawLine(glintColor.copy(alpha = ga * 0.80f), Offset(gx, gy - arm), Offset(gx, gy + arm), strokeWidth = 0.75f * d, cap = StrokeCap.Round)
            drawCircle(color = Color.White.copy(alpha = ga), radius = 1.0f * d, center = Offset(gx, gy))
        }
    }
}

// =========================================================================
// 6 & 7. CRISP RAIN & FREEZING RAIN / HAIL
// Legible 3-plane rain (48 / 76 / 96 density, 0.7..1.8 dp depth-scaled),
// bright ice-white/silver-blue leading tips, crisp angled gleaming ice pellets,
// and realistic 3-layer glass water beads (lens fill + shadow rim + specular glint).
// =========================================================================

internal fun DrawScope.drawCinematicRainScene(
    width: Float,
    height: Float,
    elapsed: Float,
    strokes: AtmosphereStrokeCache,
    particles: AtmosphereParticlePool,
    glassDrops: GlassRefractionDrops,
    horizonMistBrush: Brush,
    windSpeedKmh: Double,
    windDirectionDegrees: Int,
    intensityTier: Int, // 0 = light (48), 1 = moderate (76), 2 = heavy/storm (96)
    includeHailPellets: Boolean,
    isLightTheme: Boolean,
    lightningBoost: Float = 0f
) {
    val d = density.coerceIn(0.75f, 5.0f)
    val activeStreaks = when (intensityTier) {
        2 -> 96
        1 -> 76
        else -> 48
    }.coerceAtMost(particles.capacity)

    val speedScale = when (intensityTier) {
        2 -> 1.48f
        1 -> 1.15f
        else -> 0.88f
    }
    val lenScale = when (intensityTier) {
        2 -> 1.30f
        1 -> 1.04f
        else -> 0.82f
    }

    val safeWind = if (windSpeedKmh.isFinite()) windSpeedKmh else 12.0
    val gustMod = 1.0f + sin(elapsed * 0.46f) * 0.14f + sin(elapsed * 1.12f) * 0.06f
    val eastWestPush = -sin(windDirectionDegrees * (ATMOSPHERE_PI / 180f))
    val directionSign = if (abs(eastWestPush) < 0.22f) 0.36f else eastWestPush
    val slantFactor = ((safeWind / 26.0).toFloat().coerceIn(0.18f, 1.55f)) * 0.34f * directionSign * gustMod
    val slantPixels = slantFactor * height * 0.32f
    val slantRatio = slantPixels / height.coerceAtLeast(1f)
    val elapsedHeight = elapsed * height * speedScale

    val tailRainColor = if (isLightTheme) Color(0xFF284B70) else Color(0xFFA6CBEB)
    val tipRainColor = if (isLightTheme) Color(0xFFEAF4FF) else Color(0xFFF5FAFF)
    val midTipColor = if (isLightTheme) Color(0xFF1F3E61) else Color(0xFFEBF5FF)
    val hailCoreColor = if (isLightTheme) Color(0xFFF4FAFF) else Color(0xFFFFFFFF)
    val hailEdgeColor = if (isLightTheme) Color(0xFF2D5678) else Color(0xFF9EDBFF)

    // 1. 3-plane parallax crisp rain streaks (0.7..1.8 dp depth-scaled) + gleaming ice pellets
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
        val dropAlpha = (particles.rainStreakAlpha[i] + lightningBoost * 0.22f).coerceIn(0.20f, 0.94f)

        if (includeHailPellets && (i % 4 == 0)) {
            // Crisp angled gleaming ice pellet + brief icy trail + tumbling specular micro-glint
            val pelletLen = (3.4f + zi * 3.2f) * d
            val pelletW = (1.5f + zi * 1.4f) * d
            val trailStartX = endX - streakLen * slantRatio * 0.45f
            val trailStartY = endY - streakLen * 0.45f
            val pStartX = endX - pelletLen * slantRatio
            val pStartY = endY - pelletLen

            drawLine(
                color = hailEdgeColor.copy(alpha = dropAlpha * 0.42f),
                start = Offset(trailStartX, trailStartY),
                end = Offset(endX, endY),
                strokeWidth = pelletW * 0.48f,
                cap = StrokeCap.Round
            )
            drawLine(
                color = hailEdgeColor.copy(alpha = dropAlpha * 0.92f),
                start = Offset(pStartX, pStartY),
                end = Offset(endX, endY),
                strokeWidth = pelletW,
                cap = StrokeCap.Round
            )
            drawLine(
                color = hailCoreColor.copy(alpha = (dropAlpha * 1.05f).coerceAtMost(0.98f)),
                start = Offset(pStartX + (endX - pStartX) * 0.25f, pStartY + (endY - pStartY) * 0.25f),
                end = Offset(endX, endY),
                strokeWidth = pelletW * 0.46f,
                cap = StrokeCap.Round
            )
            // Bright micro-glint flashing as ice pellet tumbles
            val glintPulse = sin(elapsed * 9.5f + particles.phase[i])
            if (glintPulse > 0.48f) {
                val gArm = (2.0f + zi * 1.8f) * d
                val ga = ((glintPulse - 0.48f) / 0.52f * 0.92f).coerceIn(0f, 0.95f)
                drawLine(Color.White.copy(alpha = ga), Offset(endX - gArm, endY), Offset(endX + gArm, endY), strokeWidth = 0.7f * d, cap = StrokeCap.Round)
                drawLine(Color.White.copy(alpha = ga), Offset(endX, endY - gArm), Offset(endX, endY + gArm), strokeWidth = 0.7f * d, cap = StrokeCap.Round)
            }
        } else if (zi < 0.40f) {
            // Far rain curtain: crisp thin silver-blue streak
            drawLine(
                color = tailRainColor.copy(alpha = dropAlpha * 0.62f),
                start = Offset(px, py),
                end = Offset(endX, endY),
                strokeWidth = strokeW,
                cap = StrokeCap.Round
            )
        } else if (zi < 0.85f) {
            // Mid crisp tapered rain streak with bright ice-white / silver-blue leading tip
            val midX = px + (endX - px) * 0.55f
            val midY = py + streakLen * 0.55f
            val tipX = px + (endX - px) * 0.84f
            val tipY = py + streakLen * 0.84f
            drawLine(
                color = tailRainColor.copy(alpha = dropAlpha * 0.36f),
                start = Offset(px, py),
                end = Offset(midX, midY),
                strokeWidth = strokeW * 0.72f,
                cap = StrokeCap.Round
            )
            drawLine(
                color = midTipColor.copy(alpha = dropAlpha * 0.88f),
                start = Offset(midX, midY),
                end = Offset(endX, endY),
                strokeWidth = strokeW,
                cap = StrokeCap.Round
            )
            drawLine(
                color = tipRainColor.copy(alpha = (dropAlpha * 0.96f).coerceAtMost(0.98f)),
                start = Offset(tipX, tipY),
                end = Offset(endX, endY),
                strokeWidth = strokeW * 0.92f,
                cap = StrokeCap.Round
            )
        } else {
            // Near fast foreground rain streak with crisp bright leading core
            val leadX = px + (endX - px) * 0.68f
            val leadY = py + streakLen * 0.68f
            drawLine(
                color = tailRainColor.copy(alpha = dropAlpha * 0.44f),
                start = Offset(px, py),
                end = Offset(endX, endY),
                strokeWidth = strokeW * 1.05f,
                cap = StrokeCap.Round
            )
            drawLine(
                color = tipRainColor.copy(alpha = dropAlpha * 0.85f),
                start = Offset(leadX, leadY),
                end = Offset(endX, endY),
                strokeWidth = strokeW * 0.78f,
                cap = StrokeCap.Round
            )
        }
    }

    // 2. Crisp realistic glass water beads (translucent lens fill + lower shadow rim + top-left white specular highlight)
    val visibleBeads = when (intensityTier) {
        2 -> glassDrops.count
        1 -> 8
        else -> 6
    }.coerceAtMost(glassDrops.count)
    val topEdge = height * 0.16f
    val beadFillColor = if (isLightTheme) Color(0xFF9AC0E0) else Color(0xFFC2DFF8)
    val beadShadowColor = if (isLightTheme) Color(0xFF1F3852) else Color(0xFF06101E)

    for (i in 0 until visibleBeads) {
        val speed = glassDrops.trickleSpeedDp[i]
        val yFrac = if (speed > 0f) {
            computeStickSlipPosition(glassDrops.y[i], elapsed, speed * (0.75f + intensityTier * 0.22f), glassDrops.wobblePhase[i])
        } else {
            glassDrops.y[i]
        }
        val gy = yFrac * height
        if (gy < topEdge || gy > height) continue
        val gx = glassDrops.x[i] * width + if (speed > 0f) sin(yFrac * 18f + glassDrops.wobblePhase[i]) * 1.1f * d else 0f
        val rPx = glassDrops.radiusDp[i] * d
        val edgeFade = ((gy - topEdge) / (28f * d)).coerceIn(0f, 1f) * ((height - gy) / (28f * d)).coerceIn(0f, 1f)
        val a = (glassDrops.alpha[i] * edgeFade + lightningBoost * 0.14f).coerceIn(0f, 0.80f)
        if (a <= 0.03f) continue

        // Translucent water lens fill
        drawCircle(
            color = beadFillColor.copy(alpha = a * 0.34f),
            radius = rPx,
            center = Offset(gx, gy)
        )
        // Lower shadow crescent rim (3D convexity on glass)
        drawArc(
            color = beadShadowColor.copy(alpha = a * 0.62f),
            startAngle = 22f,
            sweepAngle = 136f,
            useCenter = false,
            topLeft = Offset(gx - rPx, gy - rPx),
            size = Size(rPx * 2f, rPx * 2f),
            style = strokes.beadShadowRim
        )
        // Subtle lower internal caustic glow
        drawCircle(
            color = Color.White.copy(alpha = a * 0.28f),
            radius = rPx * 0.42f,
            center = Offset(gx + rPx * 0.18f, gy + rPx * 0.30f)
        )
        // Crisp top-left white specular highlight
        drawCircle(
            color = Color.White.copy(alpha = (a * 1.35f).coerceAtMost(0.95f)),
            radius = (rPx * 0.29f).coerceAtLeast(0.85f * d),
            center = Offset(gx - rPx * 0.34f, gy - rPx * 0.34f)
        )
    }

    // 3. Soft feathered horizon rain-mist gradient
    drawRect(brush = horizonMistBrush, size = Size(width, height))
}

// =========================================================================
// 8. CINEMATIC THUNDERSTORM
// Heavy diagonal rain curtains + intense crisp multi-forked fractal lightning bolts
// (electric cyan-violet aura + pure white core) + crisp sheet flash
// =========================================================================

internal fun DrawScope.drawCinematicThunderstormScene(
    width: Float,
    height: Float,
    elapsed: Float,
    strokes: AtmosphereStrokeCache,
    particles: AtmosphereParticlePool,
    glassDrops: GlassRefractionDrops,
    horizonMistBrush: Brush,
    lightningPool: FractalLightningPool,
    lightningPath: Path,
    flashState: StormFlashState,
    windSpeedKmh: Double,
    windDirectionDegrees: Int,
    includeHail: Boolean,
    isLightTheme: Boolean
) {
    drawCinematicRainScene(
        width = width,
        height = height,
        elapsed = elapsed,
        strokes = strokes,
        particles = particles,
        glassDrops = glassDrops,
        horizonMistBrush = horizonMistBrush,
        windSpeedKmh = (windSpeedKmh * 1.42).coerceAtLeast(28.0),
        windDirectionDegrees = windDirectionDegrees,
        intensityTier = 2,
        includeHailPellets = includeHail,
        isLightTheme = isLightTheme,
        lightningBoost = flashState.intensity
    )

    if (flashState.intensity <= 0.01f) return

    // Crisp sheet flash synced with the strike envelope
    drawRect(
        color = Color(0xFFD8E6FF).copy(alpha = (flashState.intensity * 0.30f).coerceAtMost(0.34f)),
        size = Size(width, height)
    )

    if (flashState.showBolt) {
        val minDim = minOf(width, height)
        val originX = width * flashState.originXFrac
        val spreadX = minDim * 0.27f
        val v = flashState.boltVariant % lightningPool.variantCount
        val mainPts = lightningPool.mainSegCount + 1
        val mBase = v * mainPts

        // Build main jagged fractal leader path (reused Path object, 0 allocations)
        lightningPath.rewind()
        lightningPath.moveTo(originX + lightningPool.mainDx[mBase] * spreadX, height * lightningPool.mainY[mBase])
        for (i in 1 until mainPts) {
            lightningPath.lineTo(
                originX + lightningPool.mainDx[mBase + i] * spreadX,
                height * lightningPool.mainY[mBase + i]
            )
        }

        val alphaNorm = flashState.intensity.coerceIn(0f, 1f)
        // Electric cyan-violet outer aura
        drawPath(
            path = lightningPath,
            color = Color(0xFF7C8CFF).copy(alpha = (alphaNorm * 0.46f).coerceAtMost(0.50f)),
            style = strokes.lightningAura
        )
        // Intense electric cyan-blue mid sheath
        drawPath(
            path = lightningPath,
            color = Color(0xFFB8E2FF).copy(alpha = (alphaNorm * 0.92f).coerceAtMost(0.95f)),
            style = strokes.lightningOuter
        )
        // Razor-sharp pure white core
        drawPath(
            path = lightningPath,
            color = Color.White.copy(alpha = alphaNorm),
            style = strokes.lightningCore
        )

        // Multi-forked crooked fractal sub-branches + secondary micro-twigs
        val brPts = lightningPool.branchSegCount + 1
        for (b in 0 until lightningPool.branchCount) {
            val bBase = (v * lightningPool.branchCount + b) * brPts
            lightningPath.rewind()
            lightningPath.moveTo(
                originX + lightningPool.branchDx[bBase] * spreadX,
                height * lightningPool.branchY[bBase]
            )
            for (s in 1 until brPts) {
                lightningPath.lineTo(
                    originX + lightningPool.branchDx[bBase + s] * spreadX,
                    height * lightningPool.branchY[bBase + s]
                )
            }
            drawPath(
                path = lightningPath,
                color = Color(0xFF9AC8FF).copy(alpha = (alphaNorm * 0.56f).coerceAtMost(0.65f)),
                style = strokes.lightningOuter
            )
            drawPath(
                path = lightningPath,
                color = Color.White.copy(alpha = (alphaNorm * 0.88f).coerceAtMost(0.95f)),
                style = strokes.lightningBranch
            )

            // Secondary micro-fork splitting off the middle node of each branch
            val midIdx = bBase + 2
            val bx0 = originX + lightningPool.branchDx[midIdx] * spreadX
            val by0 = height * lightningPool.branchY[midIdx]
            val forkSign = if ((b + v) % 2 == 0) -1f else 1f
            val bx1 = bx0 + forkSign * spreadX * 0.14f
            val by1 = by0 + height * 0.036f
            val bx2 = bx1 + forkSign * spreadX * 0.10f
            val by2 = by1 + height * 0.030f
            lightningPath.rewind()
            lightningPath.moveTo(bx0, by0)
            lightningPath.lineTo(bx1, by1)
            lightningPath.lineTo(bx2, by2)
            drawPath(
                path = lightningPath,
                color = Color(0xFFDCEBFF).copy(alpha = (alphaNorm * 0.72f).coerceAtMost(0.80f)),
                style = strokes.lightningSubBranch
            )
        }
    }
}

// =========================================================================
// 9. CRISP SNOW
// Rotating hexagonal crystal snowflakes (mid/near) + sharp pinpoint far specks
// + tiny handful of soft bokeh foreground flakes (ZERO per-frame allocs)
// =========================================================================

internal fun DrawScope.drawCinematicSnowScene(
    width: Float,
    height: Float,
    elapsed: Float,
    particles: AtmosphereParticlePool,
    snowflakeSprite: ImageBitmap,
    bokehSprite: ImageBitmap,
    horizonFrostBrush: Brush,
    windSpeedKmh: Double,
    windDirectionDegrees: Int,
    heavySnow: Boolean,
    isLightTheme: Boolean
) {
    val d = density.coerceIn(0.75f, 5.0f)
    val count = (if (heavySnow) 84 else 62).coerceAtMost(particles.capacity)
    val safeWind = if (windSpeedKmh.isFinite()) windSpeedKmh.toFloat() else 8f
    val eastWestPush = -sin(windDirectionDegrees * (ATMOSPHERE_PI / 180f))
    val windDriftRate = (safeWind.coerceIn(0f, 45f) * 0.45f * d) * eastWestPush
    val crystalFilter = if (isLightTheme) SNOW_LIGHT_FILTER else SNOW_DARK_FILTER
    val speckColor = if (isLightTheme) Color(0xFF5A80A6) else Color(0xFFEAF5FF)
    val padY = 22f * d
    val totalSpan = height + padY * 2f

    for (i in 0 until count) {
        val zi = particles.z[i]
        val fallSpeed = particles.speed[i] * (0.056f + zi * 0.105f) * height * (if (heavySnow) 1.24f else 1.0f)
        val py = ((particles.y[i] * totalSpan + elapsed * fallSpeed) % totalSpan) - padY

        // Dual-harmonic organic flutter + real wind drift
        val sway = sin(elapsed * (0.85f + zi * 0.42f) + particles.phase[i]) * (8f + zi * 7f) * d +
            sin(elapsed * particles.flutterFreq2[i] + particles.flutterPhase2[i]) * (3.2f + zi * 2.5f) * d +
            elapsed * windDriftRate * zi
        val px = ((particles.x[i] * width + sway) % width + width) % width

        if (zi < 0.42f) {
            // Far plane: sharp pinpoint snow specks
            val rPx = (0.75f + zi * 1.45f) * d
            val a = (particles.alpha[i] * (0.42f + zi * 0.72f)).coerceIn(0.24f, 0.82f)
            drawCircle(color = speckColor.copy(alpha = a), radius = rPx, center = Offset(px, py))
        } else if (zi > 0.91f) {
            // Tiny handful of soft out-of-focus foreground bokeh flakes
            val rDp = 5.0f + (zi - 0.91f) * 32f
            val sz = (rDp * 2f * d).roundToInt().coerceAtLeast(8)
            val a = (particles.alpha[i] * 0.44f).coerceIn(0.18f, 0.50f)
            drawImage(
                image = bokehSprite,
                dstOffset = IntOffset((px - sz * 0.5f).roundToInt(), (py - sz * 0.5f).roundToInt()),
                dstSize = IntSize(sz, sz),
                alpha = a,
                colorFilter = crystalFilter
            )
        } else {
            // Mid & near planes: crisp rotating 6-armed hexagonal crystalline snowflakes
            val crystalSizeDp = 5.4f + ((zi - 0.42f) / 0.49f) * 8.6f
            val sz = (crystalSizeDp * d).roundToInt().coerceAtLeast(6)
            val a = (particles.alpha[i] * (0.58f + zi * 0.42f)).coerceIn(0.40f, 0.96f)
            val rotDeg = (particles.snowInitialAngle[i] + elapsed * particles.snowRotationSpeed[i]) % 360f
            rotate(degrees = rotDeg, pivot = Offset(px, py)) {
                drawImage(
                    image = snowflakeSprite,
                    dstOffset = IntOffset((px - sz * 0.5f).roundToInt(), (py - sz * 0.5f).roundToInt()),
                    dstSize = IntSize(sz, sz),
                    alpha = a,
                    colorFilter = crystalFilter
                )
            }
        }
    }

    // Soft feathered frosty bottom veil
    drawRect(brush = horizonFrostBrush, size = Size(width, height))
}

// =========================================================================
// 10 & 11. CLEAR NIGHT & CLOUDY NIGHT
// Razor-sharp pinpoint starfield (crisp 4-point diffraction glints on brightest 8 stars),
// sharper Moon limb & maria contrast, and organic shooting stars on clear nights.
// =========================================================================

internal fun DrawScope.drawCinematicNightScene(
    width: Float,
    height: Float,
    elapsed: Float,
    strokes: AtmosphereStrokeCache,
    moonCenter: Offset,
    moonRadiusPx: Float,
    moonGlowBrush: Brush,
    moonClipPath: Path,
    moonSkyColor: Color,
    bokehSprite: ImageBitmap,
    stars: CosmosStarfield,
    moonPhaseFraction: Float,
    isCloudyNight: Boolean,
    isDenseOvercastNight: Boolean,
    isLightTheme: Boolean,
    parallaxX: Float = 0f,
    parallaxY: Float = 0f
) {
    val d = density.coerceIn(0.75f, 5.0f)
    val minDim = minOf(width, height)
    val starShiftX = -parallaxX * 4.5f * d
    val starShiftY = -parallaxY * 3.0f * d

    // 1. Razor-sharp pinpoint starfield with 4-point diffraction glints on brightest 8 stars
    val starLimit = when {
        isDenseOvercastNight -> 8
        isCloudyNight -> 30
        else -> stars.count
    }.coerceAtMost(stars.count)
    val starDim = (if (isCloudyNight) 0.56f else 1.0f) * (if (isLightTheme) 0.48f else 1.0f)

    for (i in 0 until starLimit) {
        val px = stars.x[i] * width + starShiftX
        val py = stars.y[i] * height + starShiftY
        val sz = stars.sizeDp[i] * d
        val twinkle = 0.62f + sin(elapsed * stars.twinkleFreq[i] + stars.phase[i]) * 0.26f +
            sin(elapsed * stars.twinkleFreq[i] * 2.17f + stars.phase[i] * 1.3f) * 0.12f
        val a = (stars.baseAlpha[i] * twinkle * starDim).coerceIn(0.06f, 0.98f)
        val starCol = if (isLightTheme) Color(0xFF334155) else stars.resolveColor(i)

        if (i < 8 && !isCloudyNight) {
            val haloSz = (sz * 6.4f).roundToInt().coerceAtLeast(6)
            val starFilter = if (isLightTheme) {
                STAR_LIGHT_FILTER
            } else {
                STAR_TINT_FILTERS[stars.tintIndex[i].coerceIn(0, STAR_TINT_FILTERS.lastIndex)]
            }
            drawImage(
                image = bokehSprite,
                dstOffset = IntOffset((px - haloSz * 0.5f).roundToInt(), (py - haloSz * 0.5f).roundToInt()),
                dstSize = IntSize(haloSz, haloSz),
                alpha = a * 0.34f,
                colorFilter = starFilter
            )
            // Crisp 4-point optical diffraction spikes
            val glint = sz * 3.4f * (0.85f + 0.15f * twinkle)
            drawLine(
                color = starCol.copy(alpha = a * 0.58f),
                start = Offset(px - glint, py),
                end = Offset(px + glint, py),
                strokeWidth = 0.55f * d,
                cap = StrokeCap.Round
            )
            drawLine(
                color = starCol.copy(alpha = a * 0.58f),
                start = Offset(px, py - glint),
                end = Offset(px, py + glint),
                strokeWidth = 0.55f * d,
                cap = StrokeCap.Round
            )
            // Razor-sharp white pinpoint core
            drawCircle(color = (if (isLightTheme) starCol else Color.White).copy(alpha = a), radius = sz * 0.72f, center = Offset(px, py))
        } else {
            drawCircle(color = starCol.copy(alpha = a), radius = sz, center = Offset(px, py))
        }
    }

    // 2. Sharper Moon with luminous limb rim, high-contrast basalt maria & exact terminator
    val haloBreath = 1f + sin(elapsed * 0.42f) * 0.025f
    drawCircle(
        brush = moonGlowBrush,
        radius = minDim * 0.36f * haloBreath,
        center = moonCenter,
        alpha = if (isDenseOvercastNight) 0.45f else 0.94f
    )

    if (!isDenseOvercastNight) {
        clipPath(moonClipPath) {
            val litDisc = Color(0xFFF8FAFC).copy(alpha = 0.98f)
            drawCircle(color = litDisc, radius = moonRadiusPx, center = moonCenter)

            // Higher-contrast multi-tone lunar maria (Mare Imbrium, Serenitatis, Tranquillitatis)
            drawCircle(
                color = Color(0xFF94A3B8).copy(alpha = 0.42f),
                radius = moonRadiusPx * 0.42f,
                center = Offset(moonCenter.x - moonRadiusPx * 0.25f, moonCenter.y - moonRadiusPx * 0.16f)
            )
            drawCircle(
                color = Color(0xFF7B8FA6).copy(alpha = 0.36f),
                radius = moonRadiusPx * 0.29f,
                center = Offset(moonCenter.x + moonRadiusPx * 0.22f, moonCenter.y + moonRadiusPx * 0.22f)
            )
            drawCircle(
                color = Color(0xFFA6B6C8).copy(alpha = 0.34f),
                radius = moonRadiusPx * 0.23f,
                center = Offset(moonCenter.x + moonRadiusPx * 0.19f, moonCenter.y - moonRadiusPx * 0.30f)
            )
            drawCircle(
                color = Color(0xFF64748B).copy(alpha = 0.24f),
                radius = moonRadiusPx * 0.18f,
                center = Offset(moonCenter.x - moonRadiusPx * 0.06f, moonCenter.y + moonRadiusPx * 0.26f)
            )

            // Exact zero-alloc astronomical terminator + subtle earthshine
            val phaseCos = cos(moonPhaseFraction * ATMOSPHERE_TWO_PI)
            val isWaxing = moonPhaseFraction < 0.5f
            val isNearFull = abs(moonPhaseFraction - 0.5f) < 0.04f
            if (!isNearFull) {
                val shadowColor = moonSkyColor.copy(alpha = if (isLightTheme) 0.88f else 0.88f)
                val discTopLeft = Offset(moonCenter.x - moonRadiusPx, moonCenter.y - moonRadiusPx)
                val discSize = Size(moonRadiusPx * 2f, moonRadiusPx * 2f)
                drawArc(
                    color = shadowColor,
                    startAngle = if (isWaxing) 90f else -90f,
                    sweepAngle = 180f,
                    useCenter = true,
                    topLeft = discTopLeft,
                    size = discSize
                )
                val termRx = abs(phaseCos) * moonRadiusPx
                if (termRx > 0.5f) {
                    drawOval(
                        color = if (phaseCos >= 0f) shadowColor else litDisc,
                        topLeft = Offset(moonCenter.x - termRx, moonCenter.y - moonRadiusPx),
                        size = Size(termRx * 2f, moonRadiusPx * 2f)
                    )
                }
            }
        }
        // Crisp razor-sharp sunlit lunar limb accent (respects waxing/waning/full phase)
        val isWaxingLimb = moonPhaseFraction < 0.5f
        val isNearFullLimb = abs(moonPhaseFraction - 0.5f) < 0.04f
        val isNearNewLimb = moonPhaseFraction < 0.04f || moonPhaseFraction > 0.96f
        if (!isNearNewLimb) {
            if (isNearFullLimb) {
                drawCircle(
                    color = Color.White.copy(alpha = if (isLightTheme) 0.44f else 0.54f),
                    radius = moonRadiusPx,
                    center = moonCenter,
                    style = strokes.moonLimbRim
                )
            } else {
                drawArc(
                    color = Color.White.copy(alpha = if (isLightTheme) 0.44f else 0.54f),
                    startAngle = if (isWaxingLimb) -90f else 90f,
                    sweepAngle = 180f,
                    useCenter = false,
                    topLeft = Offset(moonCenter.x - moonRadiusPx, moonCenter.y - moonRadiusPx),
                    size = Size(moonRadiusPx * 2f, moonRadiusPx * 2f),
                    style = strokes.moonLimbRim
                )
            }
        }
    }

    // 3. Organic shooting stars on clear nights
    if (!isCloudyNight) {
        val meteorCycle = 11.4f
        val meteorPhase = elapsed % meteorCycle
        if (meteorPhase in 1.2f..1.85f) {
            val t = (meteorPhase - 1.2f) / 0.65f
            val idx = (elapsed / meteorCycle).toInt() % 4
            val startX = width * when (idx) { 0 -> 0.16f; 1 -> 0.58f; 2 -> 0.28f; else -> 0.72f }
            val startY = height * when (idx) { 0 -> 0.20f; 1 -> 0.19f; 2 -> 0.28f; else -> 0.23f }
            val travelX = width * when (idx) { 0 -> 0.36f; 1 -> -0.32f; 2 -> 0.40f; else -> -0.28f }
            val travelY = height * when (idx) { 0 -> 0.11f; 1 -> 0.14f; 2 -> 0.09f; else -> 0.12f }
            val headX = startX + travelX * t
            val headY = startY + travelY * t
            val tailFrac = (t - 0.30f).coerceAtLeast(0f)
            val tailX = startX + travelX * tailFrac
            val tailY = startY + travelY * tailFrac
            val envAlpha = sin(t * ATMOSPHERE_PI).coerceIn(0f, 1f) * (if (isLightTheme) 0.52f else 0.88f)
            val meteorTint = if (isLightTheme) Color(0xFF475569) else Color(0xFFD6EAFF)

            drawLine(
                color = meteorTint.copy(alpha = envAlpha * 0.36f),
                start = Offset(tailX, tailY),
                end = Offset(headX, headY),
                strokeWidth = 1.6f * d,
                cap = StrokeCap.Round
            )
            drawLine(
                color = (if (isLightTheme) meteorTint else Color.White).copy(alpha = envAlpha),
                start = Offset((tailX + headX) * 0.52f, (tailY + headY) * 0.52f),
                end = Offset(headX, headY),
                strokeWidth = 0.85f * d,
                cap = StrokeCap.Round
            )
            drawCircle(
                color = (if (isLightTheme) meteorTint else Color.White).copy(alpha = envAlpha),
                radius = 1.35f * d,
                center = Offset(headX, headY)
            )
        }
    }
}
