package fr.meteomeru.app.ui.components

import android.graphics.Bitmap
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

private val MILKY_WAY_LIGHT_FILTER = ColorFilter.tint(Color(0xFF94A3B8))
private val MILKY_WAY_DARK_FILTER = ColorFilter.tint(Color(0xFF64748B))
private val STORM_FLASH_TINT_FILTER = ColorFilter.tint(Color(0xFFD6E0FF))
private val SUN_MOTE_GOLDEN_FILTER = ColorFilter.tint(Color(0xFFFFE4B5))
private val SUN_MOTE_DAY_FILTER = ColorFilter.tint(Color(0xFFFFFBF0))
private val BEAD_LIGHT_FILTER = ColorFilter.tint(Color(0xFF6488AC))
private val BEAD_DARK_FILTER = ColorFilter.tint(Color(0xFFE2EFFB))
private val SNOW_LIGHT_FILTER = ColorFilter.tint(Color(0xFF93B8DC))
private val STAR_LIGHT_FILTER = ColorFilter.tint(Color(0xFF475569))
private val STAR_TINT_FILTERS = arrayOf(
    ColorFilter.tint(STAR_COLOR_B),
    ColorFilter.tint(STAR_COLOR_A),
    ColorFilter.tint(STAR_COLOR_G),
    ColorFilter.tint(STAR_COLOR_K)
)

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
// PRE-CACHED GAUSSIAN SPRITE GENERATORS (Called ONCE in remember / drawWithCache)
// Guarantees silky feathered bokeh & clouds with ZERO BlurMaskFilter overhead.
// =========================================================================

/**
 * Smooth Gaussian radial bokeh sprite for depth-of-field snow, micro-condensation beads,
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
                // Soft crisp core + smooth Gaussian halo falloff
                val edgeFade = (1f - d2) * (1f - d2)
                val core = exp(-d2 * 4.2f)
                val a = (core * 0.85f + edgeFade * 0.15f).coerceIn(0f, 1f)
                val alphaByte = (a * 255f).roundToInt().coerceIn(0, 255)
                // White premultiplied-safe ARGB (tinted via ColorFilter or alpha)
                pixels[y * safeSize + x] = (alphaByte shl 24) or 0x00FFFFFF
            }
        }
    }
    return Bitmap.createBitmap(pixels, safeSize, safeSize, Bitmap.Config.ARGB_8888).asImageBitmap()
}

/**
 * Soft asymmetrical feathered cloud/fog puff sprite for API 24–32 / software fallback rendering.
 * Replaces hard vector Bézier clipart with smooth photographic atmospheric layers.
 */
internal fun createSoftCloudPuffSprite(sizePx: Int = 64): ImageBitmap {
    val safeSize = sizePx.coerceIn(32, 128)
    val pixels = IntArray(safeSize * safeSize)
    val cx = (safeSize - 1) * 0.5f
    val cy = (safeSize - 1) * 0.5f
    val invRx = 1f / cx.coerceAtLeast(1f)
    val invRy = 1f / cy.coerceAtLeast(1f)

    // 3 overlapping soft lobes for natural cloud silhouette with zero sharp edges
    val lobeX = floatArrayOf(-0.28f, 0.04f, 0.30f)
    val lobeY = floatArrayOf(0.08f, -0.10f, 0.06f)
    val lobeR = floatArrayOf(0.62f, 0.72f, 0.58f)

    for (y in 0 until safeSize) {
        val ny = (y - cy) * invRy
        for (x in 0 until safeSize) {
            val nx = (x - cx) * invRx
            var density = 0f
            for (l in 0 until 3) {
                val dx = (nx - lobeX[l]) / lobeR[l]
                val dy = (ny - lobeY[l]) / lobeR[l]
                val d2 = dx * dx + dy * dy
                if (d2 < 1f) {
                    val w = 1f - d2
                    density += w * w * 0.56f
                }
            }
            if (density > 0.004f) {
                // Soft elliptical edge clamp so puff never touches bitmap border
                val borderDist = sqrt(nx * nx + ny * ny)
                val borderFade = ((1f - borderDist) / 0.25f).coerceIn(0f, 1f)
                val a = (density.coerceAtMost(1f) * borderFade * borderFade).coerceIn(0f, 1f)
                val alphaByte = (a * 255f).roundToInt().coerceIn(0, 255)
                pixels[y * safeSize + x] = (alphaByte shl 24) or 0x00FFFFFF
            }
        }
    }
    return Bitmap.createBitmap(pixels, safeSize, safeSize, Bitmap.Config.ARGB_8888).asImageBitmap()
}

// =========================================================================
// FALLBACK ATMOSPHERIC SKY RENDERER (API 24–32 / Software / Robolectric)
// Soft feathered sprites & physical radial blooms — ZERO hard clipart paths!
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
    val windMul = 0.55f + (safeWind / 26f).coerceIn(0f, 1.5f)
    val pxBase = parallaxX * minDim * 0.032f
    val pyBase = parallaxY * minDim * 0.020f

    // 1. Soft Milky Way diagonal haze on clear dark nights (zero hard ovals)
    if (params.milkyWay > 0.01f) {
        rotate(degrees = -24f, pivot = Offset(width * 0.46f, height * 0.36f)) {
            drawImage(
                image = cloudPuffSprite,
                dstOffset = IntOffset(
                    (-width * 0.14f - pxBase * 0.25f).roundToInt(),
                    (height * 0.22f - pyBase * 0.25f).roundToInt()
                ),
                dstSize = IntSize((width * 1.28f).roundToInt(), (height * 0.28f).roundToInt()),
                alpha = params.milkyWay * (if (params.isLightTheme > 0.5f) 0.08f else 0.14f),
                colorFilter = if (params.isLightTheme > 0.5f) MILKY_WAY_LIGHT_FILTER else MILKY_WAY_DARK_FILTER
            )
        }
    }

    // 2. Soft Mie solar bloom / fog orb
    if (sunCoronaBrush != null && params.sunIntensity > 0.01f) {
        val breath = 1f + sin(elapsed * 0.48f) * 0.025f
        drawCircle(
            brush = sunCoronaBrush,
            radius = minDim * 0.78f * breath,
            center = lightPos,
            alpha = (params.sunIntensity * (if (params.isLightTheme > 0.5f) 0.85f else 0.90f)).coerceIn(0f, 1f)
        )
    } else if (fogOrbBrush != null && params.fogDensity > 0.01f) {
        drawCircle(
            brush = fogOrbBrush,
            radius = minDim * 0.48f,
            center = lightPos,
            alpha = if (params.isLightTheme > 0.5f) 0.75f else 0.60f
        )
    }

    // 3. Feathered atmospheric cloud puffs (zero hard Bézier silhouettes)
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
            val layerParallax = 0.4f + layer * 0.38f
            val driftX = elapsed * clouds.speed[i] * width * windMul
            val cx = ((clouds.baseX[i] * wrapSpan + driftX) % wrapSpan) - width * 0.32f - pxBase * layerParallax
            val cy = clouds.baseY[i] * height + sin(elapsed * 0.22f + clouds.phase[i]) * minDim * 0.012f - pyBase * layerParallax
            val pw = (minDim * 0.48f * clouds.scale[i]).roundToInt().coerceAtLeast(32)
            val ph = (pw * 0.52f).roundToInt().coerceAtLeast(24)
            val baseA = ((0.16f + layer * 0.08f) * layerDensity).coerceIn(0.05f, 0.42f)

            drawImage(
                image = cloudPuffSprite,
                dstOffset = IntOffset((cx - pw * 0.5f).roundToInt(), (cy - ph * 0.44f).roundToInt()),
                dstSize = IntSize(pw, ph),
                alpha = baseA * 0.85f,
                colorFilter = shadowTint
            )
            drawImage(
                image = cloudPuffSprite,
                dstOffset = IntOffset((cx - pw * 0.5f).roundToInt(), (cy - ph * 0.54f).roundToInt()),
                dstSize = IntSize(pw, ph),
                alpha = baseA * 0.72f,
                colorFilter = litTint
            )
        }
    }

    // 4. Feathered rolling fog / valley mist veil
    if (params.fogDensity > 0.01f) {
        if (fogBankBrush != null) {
            drawRect(brush = fogBankBrush, size = Size(width, height), alpha = (params.fogDensity * 0.72f).coerceIn(0f, 0.85f))
        }
        val fogFilter = colorFilterCache.litFilter
        val driftCount = 6.coerceAtMost(bokehPool.count)
        for (i in 0 until driftCount) {
            val mx = ((bokehPool.x[i] * width + elapsed * bokehPool.driftSpeed[i] * width * 0.9f) % (width * 1.4f)) - width * 0.2f - pxBase * 0.8f
            val my = bokehPool.y[i] * height - pyBase * 0.5f
            val mw = (minDim * 0.55f * (0.7f + (i % 3) * 0.25f)).roundToInt().coerceAtLeast(32)
            val mh = (mw * 0.42f).roundToInt().coerceAtLeast(24)
            drawImage(
                image = cloudPuffSprite,
                dstOffset = IntOffset((mx - mw * 0.5f).roundToInt(), (my - mh * 0.5f).roundToInt()),
                dstSize = IntSize(mw, mh),
                alpha = (params.fogDensity * 0.20f).coerceIn(0.03f, 0.26f),
                colorFilter = fogFilter
            )
        }
    }

    // 5. Fallback intra-cloud lightning glow
    if (flashState != null && flashState.sheetGlow > 0.01f) {
        val fx = width * flashState.originXFrac
        val fy = height * 0.23f
        val r = (minDim * 0.58f).roundToInt().coerceAtLeast(32)
        drawImage(
            image = cloudPuffSprite,
            dstOffset = IntOffset((fx - r).roundToInt(), (fy - r * 0.6f).roundToInt()),
            dstSize = IntSize(r * 2, (r * 1.2f).roundToInt()),
            alpha = (flashState.sheetGlow * 0.65f).coerceIn(0f, 0.55f),
            colorFilter = STORM_FLASH_TINT_FILTER
        )
    }
}

// =========================================================================
// 1 & 2. SUNNY / GOLDEN HOUR OVERLAY (Delicate sunlit dust motes only)
// =========================================================================

internal fun DrawScope.drawCinematicSunOverlay(
    width: Float,
    height: Float,
    elapsed: Float,
    bokehSprite: ImageBitmap,
    bokehPool: AtmosphericBokehPool,
    isGoldenHour: Boolean,
    isLightTheme: Boolean,
    horizonGlowBrush: Brush?,
    parallaxX: Float = 0f,
    parallaxY: Float = 0f
) {
    val d = density.coerceIn(0.75f, 5.0f)
    val moteTint = if (isGoldenHour) SUN_MOTE_GOLDEN_FILTER else SUN_MOTE_DAY_FILTER
    val alphaScale = if (isLightTheme) 0.42f else 0.72f
    val pxOff = -parallaxX * 10f * d
    val pyOff = -parallaxY * 7f * d

    for (i in 0 until 10.coerceAtMost(bokehPool.count)) {
        val depth = 0.5f + (i % 3) * 0.25f
        val mx = ((bokehPool.x[i] * width + elapsed * bokehPool.driftSpeed[i] * width * 0.55f + pxOff * depth) % width + width) % width
        val my = bokehPool.y[i] * height * 0.78f + sin(elapsed * 0.52f + bokehPool.phase[i]) * 5f * d + pyOff * depth
        val sz = ((3.4f + (i % 3) * 1.8f) * d).roundToInt().coerceAtLeast(4)
        val pulse = 0.45f + 0.55f * sin(elapsed * bokehPool.pulseFreq[i] + bokehPool.phase[i])
        val ma = (0.04f + 0.10f * pulse) * alphaScale
        drawImage(
            image = bokehSprite,
            dstOffset = IntOffset((mx - sz * 0.5f).roundToInt(), (my - sz * 0.5f).roundToInt()),
            dstSize = IntSize(sz, sz),
            alpha = ma.coerceIn(0.01f, 0.22f),
            colorFilter = moteTint
        )
    }

    if (isGoldenHour && horizonGlowBrush != null) {
        drawRect(brush = horizonGlowBrush, size = Size(width, height))
    }
}

// =========================================================================
// 3 & 4. CINEMATIC RAIN & FREEZING RAIN / HAIL
// (3-Plane Parallax Curtain + Tapered Streaks + Subtle Stick-Slip Micro-Drops)
// =========================================================================

internal fun DrawScope.drawCinematicRainScene(
    width: Float,
    height: Float,
    elapsed: Float,
    particles: AtmosphereParticlePool,
    glassDrops: GlassRefractionDrops,
    bokehSprite: ImageBitmap,
    horizonMistBrush: Brush,
    windSpeedKmh: Double,
    windDirectionDegrees: Int,
    intensityTier: Int, // 0 = light/drizzle, 1 = moderate, 2 = heavy/storm
    includeHailPellets: Boolean,
    isLightTheme: Boolean,
    lightningBoost: Float = 0f
) {
    val d = density.coerceIn(0.75f, 5.0f)
    val activeStreaks = when (intensityTier) {
        2 -> particles.capacity
        1 -> 64
        else -> 40
    }.coerceAtMost(particles.capacity)

    val speedScale = when (intensityTier) {
        2 -> 1.46f
        1 -> 1.12f
        else -> 0.84f
    }
    val lenScale = when (intensityTier) {
        2 -> 1.26f
        1 -> 1.00f
        else -> 0.78f
    }

    val safeWind = if (windSpeedKmh.isFinite()) windSpeedKmh else 12.0
    val gustMod = 1.0f + sin(elapsed * 0.46f) * 0.14f + sin(elapsed * 1.12f) * 0.06f
    val eastWestPush = -sin(windDirectionDegrees * (ATMOSPHERE_PI / 180f))
    val directionSign = if (abs(eastWestPush) < 0.22f) 0.36f else eastWestPush
    val slantFactor = ((safeWind / 28.0).toFloat().coerceIn(0f, 1.55f)) * 0.34f * directionSign * gustMod
    val slantPixels = slantFactor * height * 0.32f
    val slantRatio = slantPixels / height.coerceAtLeast(1f)
    val elapsedHeight = elapsed * height * speedScale

    val baseRainColor = if (isLightTheme) Color(0xFF33557A) else Color(0xFFDCEBF8)
    val hailTint = if (isLightTheme) Color(0xFF475569) else Color(0xFFF1F5F9)
    val beadFilter = if (isLightTheme) BEAD_LIGHT_FILTER else BEAD_DARK_FILTER

    // 1. 3-plane parallax rain streaks (far curtain -> mid crisp -> rare fast foreground lens streaks)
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
        val dropAlpha = (particles.rainStreakAlpha[i] + lightningBoost * 0.22f).coerceIn(0.08f, 0.85f)

        if (includeHailPellets && (i % 5 == 0)) {
            val pelletR = (1.0f + zi * 1.35f) * d
            drawLine(
                color = baseRainColor.copy(alpha = dropAlpha * 0.36f),
                start = Offset(px + (endX - px) * 0.48f, py + streakLen * 0.48f),
                end = Offset(endX, endY),
                strokeWidth = pelletR * 0.7f,
                cap = StrokeCap.Round
            )
            drawCircle(color = hailTint.copy(alpha = dropAlpha * 0.92f), radius = pelletR, center = Offset(endX, endY))
        } else if (zi < 0.42f) {
            // Far atmospheric rain curtain: ultra-fine soft streak
            drawLine(
                color = baseRainColor.copy(alpha = dropAlpha * 0.48f),
                start = Offset(px, py),
                end = Offset(endX, endY),
                strokeWidth = strokeW * 0.65f,
                cap = StrokeCap.Round
            )
        } else if (zi < 0.86f) {
            // Mid tapered rain streak (2-segment subtle brightness gradient toward leading tip)
            val midX = px + (endX - px) * 0.56f
            val midY = py + streakLen * 0.56f
            drawLine(
                color = baseRainColor.copy(alpha = dropAlpha * 0.28f),
                start = Offset(px, py),
                end = Offset(midX, midY),
                strokeWidth = strokeW * 0.62f,
                cap = StrokeCap.Round
            )
            drawLine(
                color = baseRainColor.copy(alpha = dropAlpha * 0.78f),
                start = Offset(midX, midY),
                end = Offset(endX, endY),
                strokeWidth = strokeW * 0.88f,
                cap = StrokeCap.Round
            )
        } else {
            // Rare close out-of-focus foreground streak (adds true cinema depth)
            drawLine(
                color = baseRainColor.copy(alpha = dropAlpha * 0.36f),
                start = Offset(px, py),
                end = Offset(endX, endY),
                strokeWidth = strokeW * 1.65f,
                cap = StrokeCap.Round
            )
        }
    }

    // 2. Restrained glass micro-condensation beads (1.2..2.8 dp) with natural stick-slip motion
    val visibleBeads = when (intensityTier) {
        2 -> glassDrops.count
        1 -> 7
        else -> 5
    }.coerceAtMost(glassDrops.count)
    val topEdge = height * 0.16f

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
        val a = (glassDrops.alpha[i] * edgeFade + lightningBoost * 0.12f).coerceIn(0f, 0.55f)
        if (a <= 0.02f) continue

        val sz = (rPx * 2.2f).roundToInt().coerceAtLeast(3)
        drawImage(
            image = bokehSprite,
            dstOffset = IntOffset((gx - sz * 0.5f).roundToInt(), (gy - sz * 0.5f).roundToInt()),
            dstSize = IntSize(sz, sz),
            alpha = a,
            colorFilter = beadFilter
        )
    }

    // 3. Soft feathered horizon rain-mist gradient (zero hard rectangle!)
    drawRect(brush = horizonMistBrush, size = Size(width, height))
}

// =========================================================================
// 5. CINEMATIC THUNDERSTORM (Aperiodic Fractal Midpoint-Displacement Bolts)
// =========================================================================

internal fun DrawScope.drawCinematicThunderstormScene(
    width: Float,
    height: Float,
    elapsed: Float,
    strokes: AtmosphereStrokeCache,
    particles: AtmosphereParticlePool,
    glassDrops: GlassRefractionDrops,
    bokehSprite: ImageBitmap,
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
        particles = particles,
        glassDrops = glassDrops,
        bokehSprite = bokehSprite,
        horizonMistBrush = horizonMistBrush,
        windSpeedKmh = (windSpeedKmh * 1.40).coerceAtLeast(26.0),
        windDirectionDegrees = windDirectionDegrees,
        intensityTier = 2,
        includeHailPellets = includeHail,
        isLightTheme = isLightTheme,
        lightningBoost = flashState.intensity
    )

    if (flashState.intensity <= 0.01f) return

    // Soft full-sky atmospheric glare synchronized with strike envelope
    drawRect(
        color = Color(0xFFDCE4FF).copy(alpha = (flashState.intensity * 0.24f).coerceAtMost(0.28f)),
        size = Size(width, height)
    )

    if (flashState.showBolt) {
        val minDim = minOf(width, height)
        val originX = width * flashState.originXFrac
        val spreadX = minDim * 0.26f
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
        drawPath(
            path = lightningPath,
            color = Color(0xFF93A8FF).copy(alpha = (alphaNorm * 0.42f).coerceAtMost(0.45f)),
            style = strokes.lightningAura
        )
        drawPath(
            path = lightningPath,
            color = Color(0xFFDCE6FF).copy(alpha = (alphaNorm * 0.85f).coerceAtMost(0.90f)),
            style = strokes.lightningOuter
        )
        drawPath(
            path = lightningPath,
            color = Color.White.copy(alpha = (alphaNorm * 1.0f).coerceAtMost(1.0f)),
            style = strokes.lightningCore
        )

        // Crooked tapered fractal sub-branches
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
                color = Color(0xFFE0EAFF).copy(alpha = (alphaNorm * 0.62f).coerceAtMost(0.75f)),
                style = strokes.lightningBranch
            )
        }
    }
}

// =========================================================================
// 6. CINEMATIC SNOW (Depth-of-Field Soft Bokeh Sprites + Dual-Harmonic Flutter)
// Zero cartoon `+` crosses!
// =========================================================================

internal fun DrawScope.drawCinematicSnowScene(
    width: Float,
    height: Float,
    elapsed: Float,
    particles: AtmosphereParticlePool,
    bokehSprite: ImageBitmap,
    horizonFrostBrush: Brush,
    windSpeedKmh: Double,
    windDirectionDegrees: Int,
    heavySnow: Boolean,
    isLightTheme: Boolean
) {
    val d = density.coerceIn(0.75f, 5.0f)
    val count = (if (heavySnow) 78 else 56).coerceAtMost(particles.capacity)
    val safeWind = if (windSpeedKmh.isFinite()) windSpeedKmh.toFloat() else 8f
    val eastWestPush = -sin(windDirectionDegrees * (ATMOSPHERE_PI / 180f))
    val windDriftRate = (safeWind.coerceIn(0f, 45f) * 0.45f * d) * eastWestPush
    val flakeFilter = if (isLightTheme) SNOW_LIGHT_FILTER else null
    val padY = 18f * d
    val totalSpan = height + padY * 2f

    for (i in 0 until count) {
        val zi = particles.z[i]
        val fallSpeed = particles.speed[i] * (0.056f + zi * 0.105f) * height * (if (heavySnow) 1.24f else 1.0f)
        val py = ((particles.y[i] * totalSpan + elapsed * fallSpeed) % totalSpan) - padY

        // Dual-harmonic organic flutter (avoids robotic sine waves)
        val sway = sin(elapsed * (0.85f + zi * 0.42f) + particles.phase[i]) * (8f + zi * 7f) * d +
            sin(elapsed * particles.flutterFreq2[i] + particles.flutterPhase2[i]) * (3.2f + zi * 2.5f) * d +
            elapsed * windDriftRate * zi
        val px = ((particles.x[i] * width + sway) % width + width) % width

        // Depth-of-field sizing: far pinpoint specks, mid soft flakes, rare large blurred foreground bokeh
        val rDp = when {
            zi > 0.88f -> 4.6f + (zi - 0.88f) * 28f
            zi > 0.50f -> 1.8f + (zi - 0.50f) * 5.2f
            else -> 0.85f + zi * 1.8f
        }
        val sz = (rDp * 2f * d).roundToInt().coerceAtLeast(3)
        val depthAlpha = if (zi > 0.88f) 0.42f else (0.34f + zi * 0.56f)
        val a = (particles.alpha[i] * depthAlpha).coerceIn(0.14f, 0.88f)

        drawImage(
            image = bokehSprite,
            dstOffset = IntOffset((px - sz * 0.5f).roundToInt(), (py - sz * 0.5f).roundToInt()),
            dstSize = IntSize(sz, sz),
            alpha = a,
            colorFilter = flakeFilter
        )
    }

    // Soft feathered frosty bottom veil (zero hard rectangle!)
    drawRect(brush = horizonFrostBrush, size = Size(width, height))
}

// =========================================================================
// 7 & 8. CINEMATIC NIGHT SKY (Power-Law Stars + Realistic Moon + Meteors)
// =========================================================================

internal fun DrawScope.drawCinematicNightScene(
    width: Float,
    height: Float,
    elapsed: Float,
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

    // 1. Power-law magnitude starfield with authentic B/A/G/K temperatures & non-synchronous scintillation
    val starLimit = when {
        isDenseOvercastNight -> 8
        isCloudyNight -> 28
        else -> stars.count
    }.coerceAtMost(stars.count)
    val starDim = (if (isCloudyNight) 0.52f else 1.0f) * (if (isLightTheme) 0.42f else 1.0f)

    for (i in 0 until starLimit) {
        val px = stars.x[i] * width + starShiftX
        val py = stars.y[i] * height + starShiftY
        val sz = stars.sizeDp[i] * d
        val twinkle = 0.58f + sin(elapsed * stars.twinkleFreq[i] + stars.phase[i]) * 0.30f +
            sin(elapsed * stars.twinkleFreq[i] * 2.17f + stars.phase[i] * 1.3f) * 0.12f
        val a = (stars.baseAlpha[i] * twinkle * starDim).coerceIn(0.05f, 0.96f)
        val starCol = if (isLightTheme) Color(0xFF475569) else stars.resolveColor(i)

        if (i < 5 && !isCloudyNight) {
            val haloSz = (sz * 7.5f).roundToInt().coerceAtLeast(6)
            val starFilter = if (isLightTheme) {
                STAR_LIGHT_FILTER
            } else {
                STAR_TINT_FILTERS[stars.tintIndex[i].coerceIn(0, STAR_TINT_FILTERS.lastIndex)]
            }
            drawImage(
                image = bokehSprite,
                dstOffset = IntOffset((px - haloSz * 0.5f).roundToInt(), (py - haloSz * 0.5f).roundToInt()),
                dstSize = IntSize(haloSz, haloSz),
                alpha = a * 0.36f,
                colorFilter = starFilter
            )
            val glint = sz * 2.8f
            drawLine(starCol.copy(alpha = a * 0.32f), Offset(px - glint, py), Offset(px + glint, py), strokeWidth = 0.45f * d)
            drawLine(starCol.copy(alpha = a * 0.32f), Offset(px, py - glint), Offset(px, py + glint), strokeWidth = 0.45f * d)
        }
        drawCircle(color = starCol.copy(alpha = a), radius = sz, center = Offset(px, py))
    }

    // 2. Realistic Moon with soft limb halo, multi-tone maria, earthshine & exact astronomical terminator
    val haloBreath = 1f + sin(elapsed * 0.42f) * 0.025f
    drawCircle(
        brush = moonGlowBrush,
        radius = minDim * 0.36f * haloBreath,
        center = moonCenter,
        alpha = if (isDenseOvercastNight) 0.45f else 0.92f
    )

    if (!isDenseOvercastNight) {
        clipPath(moonClipPath) {
            val litDisc = Color(0xFFF6F7F9).copy(alpha = 0.96f)
            drawCircle(color = litDisc, radius = moonRadiusPx, center = moonCenter)
            // Subtle multi-tone lunar maria (real visual texture without cartoon craters)
            drawCircle(
                color = Color(0xFFCBD5E1).copy(alpha = 0.34f),
                radius = moonRadiusPx * 0.44f,
                center = Offset(moonCenter.x - moonRadiusPx * 0.24f, moonCenter.y - moonRadiusPx * 0.14f)
            )
            drawCircle(
                color = Color(0xFF94A3B8).copy(alpha = 0.26f),
                radius = moonRadiusPx * 0.30f,
                center = Offset(moonCenter.x + moonRadiusPx * 0.22f, moonCenter.y + moonRadiusPx * 0.24f)
            )
            drawCircle(
                color = Color(0xFFCBD5E1).copy(alpha = 0.22f),
                radius = moonRadiusPx * 0.22f,
                center = Offset(moonCenter.x + moonRadiusPx * 0.18f, moonCenter.y - moonRadiusPx * 0.32f)
            )

            // Exact zero-alloc astronomical terminator + subtle crescent earthshine
            val phaseCos = cos(moonPhaseFraction * ATMOSPHERE_TWO_PI)
            val isWaxing = moonPhaseFraction < 0.5f
            val isNearFull = abs(moonPhaseFraction - 0.5f) < 0.04f
            if (!isNearFull) {
                val shadowColor = moonSkyColor.copy(alpha = if (isLightTheme) 0.88f else 0.86f)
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
    }

    // 3. Rare, organic shooting star with varied entry angles
    if (!isCloudyNight) {
        val meteorCycle = 12.6f
        val meteorPhase = elapsed % meteorCycle
        if (meteorPhase in 1.2f..1.85f) {
            val t = (meteorPhase - 1.2f) / 0.65f
            val idx = (elapsed / meteorCycle).toInt() % 4
            val startX = width * when (idx) { 0 -> 0.18f; 1 -> 0.56f; 2 -> 0.30f; else -> 0.68f }
            val startY = height * when (idx) { 0 -> 0.22f; 1 -> 0.20f; 2 -> 0.29f; else -> 0.24f }
            val travelX = width * when (idx) { 0 -> 0.34f; 1 -> -0.30f; 2 -> 0.38f; else -> -0.26f }
            val travelY = height * when (idx) { 0 -> 0.11f; 1 -> 0.14f; 2 -> 0.09f; else -> 0.12f }
            val headX = startX + travelX * t
            val headY = startY + travelY * t
            val tailFrac = (t - 0.28f).coerceAtLeast(0f)
            val tailX = startX + travelX * tailFrac
            val tailY = startY + travelY * tailFrac
            val envAlpha = sin(t * ATMOSPHERE_PI).coerceIn(0f, 1f) * (if (isLightTheme) 0.45f else 0.78f)
            val meteorTint = if (isLightTheme) Color(0xFF475569) else Color(0xFFD6EAFF)

            drawLine(
                color = meteorTint.copy(alpha = envAlpha * 0.32f),
                start = Offset(tailX, tailY),
                end = Offset(headX, headY),
                strokeWidth = 1.5f * d,
                cap = StrokeCap.Round
            )
            drawLine(
                color = (if (isLightTheme) meteorTint else Color.White).copy(alpha = envAlpha),
                start = Offset((tailX + headX) * 0.55f, (tailY + headY) * 0.55f),
                end = Offset(headX, headY),
                strokeWidth = 0.75f * d,
                cap = StrokeCap.Round
            )
        }
    }
}
