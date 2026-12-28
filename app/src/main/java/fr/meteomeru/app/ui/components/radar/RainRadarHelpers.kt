package fr.meteomeru.app.ui.components.radar

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.meteomeru.app.data.api.RadarMapLayer
import fr.meteomeru.app.data.api.RadarSubTileCrop
import fr.meteomeru.app.data.api.RainRadarFrame
import fr.meteomeru.app.data.api.RainRadarTimeline
import fr.meteomeru.app.data.api.RainViewerService
import fr.meteomeru.app.data.api.SatelliteTimelineFrame
import fr.meteomeru.app.data.model.MinutelyRainSlot
import fr.meteomeru.app.ui.components.isOffsetInPredictedRainWindow
import fr.meteomeru.app.ui.theme.term
import fr.meteomeru.app.ui.util.LiquidGlassSegmentedBar
import fr.meteomeru.app.util.AppStrings
import fr.meteomeru.app.util.WindSpeedUnit
import fr.meteomeru.app.util.tr
import java.text.SimpleDateFormat
import java.util.Date
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

internal val RADAR_INTENSITY_BRUSH = Brush.horizontalGradient(
    listOf(
        Color(0xFF7DD3FC), // Bruine (Universal Blue)
        Color(0xFF0EA5E9), // Pluie faible
        Color(0xFF2563EB), // Modérée
        Color(0xFFFACC15), // Forte
        Color(0xFFEF4444), // Orage / Grêle
        Color(0xFFC026D3)  // Grêle sévère / Neige (snow=1)
    )
)

internal val RADAR_LAYER_OPTIONS = listOf(
    RadarMapLayer.RAIN_RADAR,
    RadarMapLayer.HYBRID,
    RadarMapLayer.SATELLITE_IR
)

private const val EARTH_CIRCUMFERENCE_METERS = 40075016.68557849
private const val METERS_PER_MILE = 1609.344
internal val FULLSCREEN_DISTANCE_RINGS_KM = intArrayOf(10, 25, 50)
internal val FULLSCREEN_DISTANCE_RINGS_MI = intArrayOf(5, 15, 30)

internal fun fullscreenDistanceRings(windUnit: WindSpeedUnit): List<Pair<Double, String>> {
    return if (windUnit == WindSpeedUnit.MPH) {
        FULLSCREEN_DISTANCE_RINGS_MI.map { mi -> (mi * METERS_PER_MILE) to "$mi mi" }
    } else {
        FULLSCREEN_DISTANCE_RINGS_KM.map { km -> (km * 1000.0) to "$km km" }
    }
}

internal class RadarTileDrawSpec(
    val dx: Int,
    val dy: Int,
    val tileX: Int,
    val tileY: Int,
    val baseUrl: String,
    val labelUrl: String,
    val radarUrl: String?,
    val prevRadarUrl: String? = null,
    val satelliteUrl: String? = null,
    val prevSatelliteUrl: String? = null
)

@Stable
internal class RadarCrossfadeState<T>(
    initialKey: T?
) {
    var previousKey by mutableStateOf<T?>(null)
    var currentKey by mutableStateOf(initialKey)
    val progress = Animatable(1f)
}

@Composable
internal fun <T> rememberRadarCrossfade(
    targetKey: T?,
    enabled: Boolean,
    durationMs: Int = 260
): RadarCrossfadeState<T> {
    val state = remember { RadarCrossfadeState<T>(targetKey) }
    val latestDurationMs by rememberUpdatedState(durationMs.coerceAtLeast(1))
    LaunchedEffect(targetKey, enabled) {
        if (targetKey == state.currentKey) return@LaunchedEffect
        if (!enabled || state.currentKey == null || targetKey == null) {
            state.previousKey = null
            state.currentKey = targetKey
            state.progress.snapTo(1f)
        } else {
            state.previousKey = state.currentKey
            state.currentKey = targetKey
            state.progress.snapTo(0f)
            state.progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = latestDurationMs, easing = LinearEasing)
            )
            state.previousKey = null
        }
    }
    return state
}

internal object RadarWindAdvectionMath {
    fun smoothstep(t: Float): Float {
        if (!t.isFinite()) return 0f
        val x = t.coerceIn(0f, 1f)
        return x * x * (3f - 2f * x)
    }

    /**
     * Computes pixel advection displacement per radar/satellite frame along the downwind
     * direction (+180° from meteorological FROM direction, matching drawDistanceRingsAndWindArrow).
     * Returns Offset.Zero when windSpeedKmh < 2.0 or any input is non-finite.
     */
    fun computeFrameAdvectionPx(
        windSpeedKmh: Double,
        windDirectionDeg: Int,
        frameDeltaMinutes: Double,
        latitudeDeg: Double,
        zoom: Int,
        tilePx: Float
    ): Offset {
        if (!windSpeedKmh.isFinite() || windSpeedKmh < 2.0 ||
            !frameDeltaMinutes.isFinite() || frameDeltaMinutes <= 0.0 ||
            !latitudeDeg.isFinite() ||
            !tilePx.isFinite() || tilePx <= 0f
        ) {
            return Offset.Zero
        }
        val metersPerPx = computeMercatorMetersPerPixel(latitudeDeg, zoom, tilePx)
        if (!metersPerPx.isFinite() || metersPerPx <= 0.0) return Offset.Zero

        val distanceMeters = (windSpeedKmh * 1000.0 / 3600.0) * (frameDeltaMinutes * 60.0)
        val rawPx = (distanceMeters / metersPerPx).toFloat()
        if (!rawPx.isFinite() || rawPx <= 0f) return Offset.Zero

        val clampedPx = rawPx.coerceIn(0f, 0.35f * tilePx)
        val toDeg = ((windDirectionDeg % 360) + 360 + 180) % 360
        val rad = Math.toRadians(toDeg.toDouble())
        val dirX = sin(rad).toFloat()
        val dirY = -cos(rad).toFloat()
        return Offset(dirX * clampedPx, dirY * clampedPx)
    }
}

internal fun computeMercatorMetersPerPixel(
    latitudeDeg: Double,
    zoom: Int,
    tilePx: Float
): Double {
    val latRad = Math.toRadians(latitudeDeg.coerceIn(-85.0, 85.0))
    val worldWidthPx = tilePx.toDouble() * 2.0.pow(zoom.toDouble())
    return (EARTH_CIRCUMFERENCE_METERS * cos(latRad)) / worldWidthPx.coerceAtLeast(1.0)
}

@Composable
internal fun rememberRadarOverlayPaints(): RadarOverlayPaints {
    val density = LocalDensity.current
    return remember(density) {
        RadarOverlayPaints(arrowOutlineWidthPx = with(density) { 2.4.dp.toPx() })
    }
}

internal class RadarOverlayPaints(arrowOutlineWidthPx: Float) {
    val ringStroke = Stroke(
        width = 2.5f,
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f)
    )
    val ringOutlineStroke = Stroke(width = 4.5f)
    val arrowOutlineStroke = Stroke(width = arrowOutlineWidthPx)
    val arrowPath = Path()
    val ringLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    val ringLabelBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xAA091426.toInt()
        style = Paint.Style.FILL
    }
}

internal fun DrawScope.drawDistanceRingsAndWindArrow(
    pinCenter: Offset,
    cityLatitude: Double,
    zoom: Int,
    tilePx: Float,
    windSpeedKmh: Double,
    windDirectionDeg: Int,
    windSpeedLabel: String,
    accentColor: Color,
    paints: RadarOverlayPaints,
    windUnit: WindSpeedUnit = WindSpeedUnit.KMH
) {
    val metersPerPx = computeMercatorMetersPerPixel(cityLatitude, zoom, tilePx)
    if (metersPerPx <= 0.0) return

    val minRingPx = 22.dp.toPx()
    val maxRingPx = maxOf(size.width, size.height) * 1.35f
    val labelTextPx = 9.5.dp.toPx()
    val padH = 5.dp.toPx()
    val padV = 2.dp.toPx()
    paints.ringLabelPaint.textSize = labelTextPx
    val textMetrics = paints.ringLabelPaint.fontMetrics

    for ((meters, label) in fullscreenDistanceRings(windUnit)) {
        val radiusPx = (meters / metersPerPx).toFloat()
        if (radiusPx < minRingPx || radiusPx > maxRingPx) continue

        drawCircle(
            color = Color(0x55000000),
            radius = radiusPx,
            center = pinCenter,
            style = paints.ringOutlineStroke
        )
        drawCircle(
            color = Color.White.copy(alpha = 0.72f),
            radius = radiusPx,
            center = pinCenter,
            style = paints.ringStroke
        )

        val labelY = pinCenter.y - radiusPx
        if (labelY in 24.dp.toPx()..(size.height - 24.dp.toPx()) &&
            pinCenter.x in 24.dp.toPx()..(size.width - 24.dp.toPx())
        ) {
            val textW = paints.ringLabelPaint.measureText(label)
            val baselineY = labelY - (textMetrics.ascent + textMetrics.descent) / 2f
            drawContext.canvas.nativeCanvas.drawRoundRect(
                pinCenter.x - textW / 2f - padH,
                labelY - labelTextPx / 2f - padV,
                pinCenter.x + textW / 2f + padH,
                labelY + labelTextPx / 2f + padV,
                6.dp.toPx(),
                6.dp.toPx(),
                paints.ringLabelBgPaint
            )
            drawContext.canvas.nativeCanvas.drawText(label, pinCenter.x, baselineY, paints.ringLabelPaint)
        }
    }

    // Wind vector arrow (meteorological windDirectionDeg = direction FROM; arrow points TO = +180°)
    if (windSpeedKmh.isFinite() && windSpeedKmh >= 1.0 &&
        pinCenter.x in -60f..(size.width + 60f) && pinCenter.y in -60f..(size.height + 60f)
    ) {
        val toDeg = ((windDirectionDeg % 360) + 360 + 180) % 360
        val rad = Math.toRadians(toDeg.toDouble())
        val dirX = sin(rad).toFloat()
        val dirY = -cos(rad).toFloat()
        val perpX = -dirY
        val perpY = dirX

        val startDist = 9.dp.toPx()
        val shaftLen = (24f + (windSpeedKmh.toFloat().coerceIn(0f, 80f) / 80f) * 28f).dp.toPx()
        val start = Offset(pinCenter.x + dirX * startDist, pinCenter.y + dirY * startDist)
        val tip = Offset(pinCenter.x + dirX * (startDist + shaftLen), pinCenter.y + dirY * (startDist + shaftLen))
        val headLen = 9.dp.toPx()
        val headHalfW = 5.dp.toPx()
        val shaftEnd = Offset(tip.x - dirX * (headLen * 0.65f), tip.y - dirY * (headLen * 0.65f))

        // Dark halo for high legibility over bright clouds or light basemap
        drawLine(
            color = Color(0xCC091426),
            start = start,
            end = shaftEnd,
            strokeWidth = 5.dp.toPx(),
            cap = StrokeCap.Round
        )
        drawLine(
            color = accentColor,
            start = start,
            end = shaftEnd,
            strokeWidth = 2.6.dp.toPx(),
            cap = StrokeCap.Round
        )

        paints.arrowPath.apply {
            reset()
            moveTo(tip.x, tip.y)
            lineTo(tip.x - dirX * headLen + perpX * headHalfW, tip.y - dirY * headLen + perpY * headHalfW)
            lineTo(tip.x - dirX * headLen - perpX * headHalfW, tip.y - dirY * headLen - perpY * headHalfW)
            close()
        }
        drawPath(path = paints.arrowPath, color = Color(0xCC091426), style = paints.arrowOutlineStroke)
        drawPath(path = paints.arrowPath, color = accentColor)

        val labelOffsetDist = startDist + shaftLen + 14.dp.toPx()
        val wlX = pinCenter.x + dirX * labelOffsetDist
        val wlY = pinCenter.y + dirY * labelOffsetDist
        if (wlX in 30.dp.toPx()..(size.width - 30.dp.toPx()) && wlY in 30.dp.toPx()..(size.height - 30.dp.toPx())) {
            val wTextW = paints.ringLabelPaint.measureText(windSpeedLabel)
            val baselineY = wlY - (textMetrics.ascent + textMetrics.descent) / 2f
            drawContext.canvas.nativeCanvas.drawRoundRect(
                wlX - wTextW / 2f - padH,
                wlY - labelTextPx / 2f - padV,
                wlX + wTextW / 2f + padH,
                wlY + labelTextPx / 2f + padV,
                6.dp.toPx(),
                6.dp.toPx(),
                paints.ringLabelBgPaint
            )
            drawContext.canvas.nativeCanvas.drawText(windSpeedLabel, wlX, baselineY, paints.ringLabelPaint)
        }
    }
}

internal fun DrawScope.drawCrossfadedSatelliteLayer(
    specs: List<RadarTileDrawSpec>,
    tiles: Map<String, ImageBitmap>,
    cropCache: Array<RadarSubTileCrop?>,
    cropCacheW: IntArray,
    cropCacheH: IntArray,
    originLeft: Float,
    originTop: Float,
    tilePx: Float,
    tileIntSize: IntSize,
    mapZoom: Int,
    targetAlpha: Float,
    crossfadeProgress: Float,
    advectDxPx: Float = 0f,
    advectDyPx: Float = 0f
) {
    val p = crossfadeProgress.coerceIn(0f, 1f)
    val eased = RadarWindAdvectionMath.smoothstep(p)
    val drawPrev = p < 0.999f
    val prevAlpha = targetAlpha * (1f - eased)
    val currAlpha = targetAlpha * eased
    val prevShiftX = p * advectDxPx
    val prevShiftY = p * advectDyPx
    val currShiftX = -(1f - p) * advectDxPx
    val currShiftY = -(1f - p) * advectDyPx

    clipRect(left = 0f, top = 0f, right = size.width, bottom = size.height) {
        for (i in specs.indices) {
            val spec = specs[i]
            val baseX = originLeft + spec.dx * tilePx
            val baseY = originTop + spec.dy * tilePx
            if (drawPrev) {
                val prevUrl = spec.prevSatelliteUrl
                val prevBmp = if (prevUrl != null && prevUrl != spec.satelliteUrl) tiles[prevUrl] else null
                if (prevBmp != null && prevAlpha > 0.01f) {
                    val crop = getOrComputeSatCrop(spec, mapZoom, prevBmp, cropCache, cropCacheW, cropCacheH, i)
                    drawImage(
                        image = prevBmp,
                        srcOffset = IntOffset(crop.left, crop.top),
                        srcSize = IntSize(crop.width, crop.height),
                        dstOffset = IntOffset((baseX + prevShiftX).roundToInt(), (baseY + prevShiftY).roundToInt()),
                        dstSize = tileIntSize,
                        alpha = prevAlpha,
                        filterQuality = FilterQuality.Medium
                    )
                }
            }
            val currUrl = spec.satelliteUrl ?: continue
            val currBmp = tiles[currUrl] ?: continue
            val crop = getOrComputeSatCrop(spec, mapZoom, currBmp, cropCache, cropCacheW, cropCacheH, i)
            drawImage(
                image = currBmp,
                srcOffset = IntOffset(crop.left, crop.top),
                srcSize = IntSize(crop.width, crop.height),
                dstOffset = IntOffset((baseX + currShiftX).roundToInt(), (baseY + currShiftY).roundToInt()),
                dstSize = tileIntSize,
                alpha = currAlpha,
                filterQuality = FilterQuality.Medium
            )
        }
    }
}

internal fun DrawScope.drawCrossfadedRadarLayer(
    specs: List<RadarTileDrawSpec>,
    tiles: Map<String, ImageBitmap>,
    cropCache: Array<RadarSubTileCrop?>,
    cropCacheW: IntArray,
    cropCacheH: IntArray,
    originLeft: Float,
    originTop: Float,
    tilePx: Float,
    tileIntSize: IntSize,
    mapZoom: Int,
    targetAlpha: Float,
    crossfadeProgress: Float,
    advectDxPx: Float = 0f,
    advectDyPx: Float = 0f
) {
    val p = crossfadeProgress.coerceIn(0f, 1f)
    val eased = RadarWindAdvectionMath.smoothstep(p)
    val drawPrev = p < 0.999f
    val prevAlpha = targetAlpha * (1f - eased)
    val currAlpha = targetAlpha * eased
    val prevShiftX = p * advectDxPx
    val prevShiftY = p * advectDyPx
    val currShiftX = -(1f - p) * advectDxPx
    val currShiftY = -(1f - p) * advectDyPx

    clipRect(left = 0f, top = 0f, right = size.width, bottom = size.height) {
        for (i in specs.indices) {
            val spec = specs[i]
            val baseX = originLeft + spec.dx * tilePx
            val baseY = originTop + spec.dy * tilePx
            if (drawPrev) {
                val prevUrl = spec.prevRadarUrl
                val prevBmp = if (prevUrl != null && prevUrl != spec.radarUrl) tiles[prevUrl] else null
                if (prevBmp != null && prevAlpha > 0.01f) {
                    val crop = getOrComputeRadarCrop(spec, mapZoom, prevBmp, cropCache, cropCacheW, cropCacheH, i)
                    drawImage(
                        image = prevBmp,
                        srcOffset = IntOffset(crop.left, crop.top),
                        srcSize = IntSize(crop.width, crop.height),
                        dstOffset = IntOffset((baseX + prevShiftX).roundToInt(), (baseY + prevShiftY).roundToInt()),
                        dstSize = tileIntSize,
                        alpha = prevAlpha,
                        filterQuality = FilterQuality.Medium
                    )
                }
            }
            val currUrl = spec.radarUrl ?: continue
            val currBmp = tiles[currUrl] ?: continue
            val crop = getOrComputeRadarCrop(spec, mapZoom, currBmp, cropCache, cropCacheW, cropCacheH, i)
            drawImage(
                image = currBmp,
                srcOffset = IntOffset(crop.left, crop.top),
                srcSize = IntSize(crop.width, crop.height),
                dstOffset = IntOffset((baseX + currShiftX).roundToInt(), (baseY + currShiftY).roundToInt()),
                dstSize = tileIntSize,
                alpha = currAlpha,
                filterQuality = FilterQuality.Medium
            )
        }
    }
}

private fun getOrComputeSatCrop(
    spec: RadarTileDrawSpec,
    mapZoom: Int,
    bmp: ImageBitmap,
    cache: Array<RadarSubTileCrop?>,
    cacheW: IntArray,
    cacheH: IntArray,
    index: Int
): RadarSubTileCrop {
    val cached = cache[index]
    if (cached != null && cacheW[index] == bmp.width && cacheH[index] == bmp.height) return cached
    return RainViewerService.computeSatelliteSubTileCrop(
        tileX = spec.tileX,
        tileY = spec.tileY,
        mapZoom = mapZoom,
        imageWidth = bmp.width,
        imageHeight = bmp.height
    ).also {
        cache[index] = it
        cacheW[index] = bmp.width
        cacheH[index] = bmp.height
    }
}

private fun getOrComputeRadarCrop(
    spec: RadarTileDrawSpec,
    mapZoom: Int,
    bmp: ImageBitmap,
    cache: Array<RadarSubTileCrop?>,
    cacheW: IntArray,
    cacheH: IntArray,
    index: Int
): RadarSubTileCrop {
    val cached = cache[index]
    if (cached != null && cacheW[index] == bmp.width && cacheH[index] == bmp.height) return cached
    return RainViewerService.computeRadarSubTileCrop(
        tileX = spec.tileX,
        tileY = spec.tileY,
        zoom = mapZoom,
        imageWidth = bmp.width,
        imageHeight = bmp.height
    ).also {
        cache[index] = it
        cacheW[index] = bmp.width
        cacheH[index] = bmp.height
    }
}

internal fun formatRadarFrameTimeLabel(
    selectedLayer: RadarMapLayer,
    activeFrame: RainRadarFrame?,
    currentTimeline: RainRadarTimeline?,
    activeSatFrame: SatelliteTimelineFrame?,
    isEumetsat: Boolean,
    formatter: SimpleDateFormat,
    isExpert: Boolean = false
): String {
    return when (selectedLayer) {
        RadarMapLayer.SATELLITE_IR -> {
            if (isEumetsat && activeSatFrame != null) {
                val hhmm = formatter.format(Date(activeSatFrame.timestampSec * 1000L))
                val diffMin = ((activeSatFrame.timestampSec - System.currentTimeMillis() / 1000L) / 60L).toInt()
                val tag = if (isExpert) "IR" else AppStrings.tr("Nuages", "Clouds")
                if (abs(diffMin) <= 22) "$hhmm • $tag" else "$hhmm • ${diffMin} min"
            } else if (isEumetsat) {
                if (isExpert) AppStrings.tr("EUMETSAT IR • Direct", "EUMETSAT IR • Live")
                else AppStrings.tr("Nuages • Direct", "Clouds • Live")
            } else {
                if (isExpert) AppStrings.tr("NASA MODIS • Direct", "NASA MODIS • Live")
                else AppStrings.tr("Nuages • Direct", "Clouds • Live")
            }
        }
        RadarMapLayer.HYBRID, RadarMapLayer.RAIN_RADAR -> {
            if (activeFrame == null || currentTimeline == null) {
                if (selectedLayer == RadarMapLayer.HYBRID && isEumetsat && activeSatFrame != null) {
                    val hhmm = formatter.format(Date(activeSatFrame.timestampSec * 1000L))
                    "$hhmm • ${AppStrings.tr("Hybride", "Hybrid")}"
                } else {
                    AppStrings.tr("Chargement...", "Loading...")
                }
            } else {
                val hhmm = formatter.format(Date(activeFrame.timestampSec * 1000L))
                val nowEpochSec = System.currentTimeMillis() / 1000L
                val diffFromWallClockMin = ((activeFrame.timestampSec - nowEpochSec) / 60L).toInt()
                when {
                    abs(diffFromWallClockMin) <= 7 -> "$hhmm • ${AppStrings.tr("Direct", "Live")}"
                    diffFromWallClockMin > 0 -> "$hhmm • +${diffFromWallClockMin} min"
                    else -> "$hhmm • ${diffFromWallClockMin} min"
                }
            }
        }
    }
}

@Composable
internal fun RadarIntensityLegend(
    selectedLayer: RadarMapLayer,
    textColor: Color,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center
    ) {
        Text(
            text = if (selectedLayer == RadarMapLayer.SATELLITE_IR) {
                term(
                    "Nuages bas → Nuages élevés",
                    "Low → High clouds",
                    "Nuages bas → Hauts/Froids IR",
                    "Low → High/Cold IR clouds"
                )
            } else {
                tr("Bruine · Pluie · Forte · Orage", "Drizzle · Rain · Heavy · Storm")
            },
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun RadarLayerSwitcher(
    selectedLayer: RadarMapLayer,
    onSelectLayer: (RadarMapLayer) -> Unit,
    accentColor: Color,
    inactiveTextColor: Color,
    onInteractionChange: (Boolean) -> Unit = {}
) {
    LiquidGlassSegmentedBar(
        items = RADAR_LAYER_OPTIONS,
        selectedIndex = RADAR_LAYER_OPTIONS.indexOf(selectedLayer).coerceAtLeast(0),
        onSelect = { idx ->
            RADAR_LAYER_OPTIONS.getOrNull(idx)?.let(onSelectLayer)
        },
        cornerRadius = 11.dp,
        innerCornerRadius = 9.dp,
        trackPadding = 3.dp,
        itemSpacing = 4.dp,
        itemMinHeight = 32.dp,
        accentColor = accentColor,
        onInteractionChange = onInteractionChange,
        itemTestTag = { _, layer ->
            when (layer) {
                RadarMapLayer.RAIN_RADAR -> "radar_layer_rain"
                RadarMapLayer.HYBRID -> "radar_layer_hybrid"
                RadarMapLayer.SATELLITE_IR -> "radar_layer_satellite"
            }
        }
    ) { _, layer, isHighlighted ->
        Text(
            text = when (layer) {
                RadarMapLayer.RAIN_RADAR -> tr("💧 Pluie", "💧 Rain")
                RadarMapLayer.HYBRID -> tr("✨ Hybride", "✨ Hybrid")
                RadarMapLayer.SATELLITE_IR -> tr("🛰 Satellite", "🛰 Satellite")
            },
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 11.sp,
                fontWeight = if (isHighlighted) FontWeight.Bold else FontWeight.Medium
            ),
            color = if (isHighlighted) accentColor else inactiveTextColor,
            maxLines = 1,
            softWrap = false
        )
    }
}

/**
 * Pure double-tap zoom cycle helper: steps up by +1 until [maxZoom], then returns smoothly to
 * [defaultZoom]. Always clamps bounds safely even if callers pass inverted or out-of-range values.
 */
internal fun computeNextDoubleTapZoom(
    currentZoom: Int,
    defaultZoom: Int = RainViewerService.DEFAULT_MAP_ZOOM,
    minZoom: Int = RainViewerService.MIN_RADAR_ZOOM,
    maxZoom: Int = RainViewerService.MAX_MAP_ZOOM
): Int {
    val safeMin = minOf(minZoom, maxZoom)
    val safeMax = maxOf(minZoom, maxZoom)
    val safeDefault = defaultZoom.coerceIn(safeMin, safeMax)
    val clamped = currentZoom.coerceIn(safeMin, safeMax)
    return if (clamped < safeMax) clamped + 1 else safeDefault
}

/**
 * Draws a visual track overlay behind the radar timeline [Slider] showing:
 *  - colored segments for frames that fall inside the predicted rain window, and
 *  - a crisp vertical "Now" marker tick aligned to [nowSec].
 */
@Composable
internal fun RadarTimelineTrackOverlay(
    frameTimestampsSec: List<Long>,
    nowSec: Long,
    minutely15Rain: List<MinutelyRainSlot>,
    currentPrecipMm: Double,
    wetColor: Color,
    nowMarkerColor: Color,
    modifier: Modifier = Modifier
) {
    if (frameTimestampsSec.size <= 1) return

    Canvas(modifier = modifier) {
        val horizPad = 10.dp.toPx()
        val trackWidth = (size.width - horizPad * 2f).coerceAtLeast(1f)
        val centerY = size.height / 2f
        val maxIdx = (frameTimestampsSec.size - 1).coerceAtLeast(1)
        val rainBandHeight = 8.dp.toPx()

        for (i in frameTimestampsSec.indices) {
            val offsetMin = ((frameTimestampsSec[i] - nowSec) / 60.0).roundToInt()
            if (isOffsetInPredictedRainWindow(offsetMin, minutely15Rain, currentPrecipMm)) {
                val fracStart = ((i - 0.5f) / maxIdx).coerceIn(0f, 1f)
                val fracEnd = ((i + 0.5f) / maxIdx).coerceIn(0f, 1f)
                val left = horizPad + fracStart * trackWidth
                val segW = ((fracEnd - fracStart) * trackWidth).coerceAtLeast(4.dp.toPx())
                drawRoundRect(
                    color = wetColor.copy(alpha = 0.36f),
                    topLeft = Offset(left, centerY - rainBandHeight / 2f),
                    size = Size(segW, rainBandHeight),
                    cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                )
            }
        }

        // Interpolated "Now" vertical tick across frame timestamps
        val firstTs = frameTimestampsSec.first()
        val lastTs = frameTimestampsSec.last()
        val nowFrac = if (nowSec in firstTs..lastTs && lastTs > firstTs) {
            var computed = 0f
            for (i in 0 until maxIdx) {
                val a = frameTimestampsSec[i]
                val b = frameTimestampsSec[i + 1]
                if (nowSec in a..b) {
                    val segFrac = if (b > a) (nowSec - a).toFloat() / (b - a).toFloat() else 0f
                    computed = (i + segFrac) / maxIdx
                    break
                }
            }
            computed.coerceIn(0f, 1f)
        } else if (nowSec > lastTs) {
            1f
        } else {
            0f
        }

        val nowX = horizPad + nowFrac * trackWidth
        val tickHalfH = 7.dp.toPx()
        drawLine(
            color = nowMarkerColor.copy(alpha = 0.92f),
            start = Offset(nowX, centerY - tickHalfH),
            end = Offset(nowX, centerY + tickHalfH),
            strokeWidth = 2.dp.toPx(),
            cap = StrokeCap.Round
        )
    }
}
