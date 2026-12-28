package fr.meteomeru.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.meteomeru.app.data.model.HourlyForecast
import fr.meteomeru.app.data.model.HourlyModelEnvelopePoint
import fr.meteomeru.app.data.model.ModelHourlyCurve
import fr.meteomeru.app.data.model.WeatherSource
import fr.meteomeru.app.ui.theme.LocalExtendedColors
import fr.meteomeru.app.ui.theme.readableOnSurface
import fr.meteomeru.app.ui.util.PremiumHaptics
import fr.meteomeru.app.ui.util.WeatherFormatters
import fr.meteomeru.app.util.WeatherUnits
import fr.meteomeru.app.util.tr

@Composable
internal fun WeatherCurvesChartCanvas(
    data24h: List<HourlyForecast>,
    axis: CurveAxisBounds,
    minTemp: Double,
    maxTemp: Double,
    maxHumidity: Int,
    maxPrecipProb: Int,
    selectedMode: CurveMode,
    selectedIndex: Int?,
    onSelectedIndexChange: (Int?) -> Unit,
    onInteractionActiveChange: (Boolean) -> Unit,
    curveRevealProgressProvider: () -> Float,
    animatedCursorIndex: State<Float>,
    humidityLabelColor: Color,
    isEn: Boolean,
    isLargeFont: Boolean,
    units: WeatherUnits,
    modelEnvelope: List<HourlyModelEnvelopePoint> = emptyList(),
    modelCurves: List<ModelHourlyCurve> = emptyList(),
    showModelOverlay: Boolean = false
) {
    val ext = LocalExtendedColors.current
    val view = LocalView.current
    val density = LocalDensity.current
    val latestData24h by rememberUpdatedState(data24h)
    val latestOnInteractionChange by rememberUpdatedState(onInteractionActiveChange)
    val latestSelectedIndex by rememberUpdatedState(selectedIndex)

    var chartSize by remember { mutableStateOf(IntSize.Zero) }
    var magnetBubbleSize by remember { mutableStateOf(IntSize.Zero) }

    val precipPath = remember { Path() }
    val precipFillPath = remember { Path() }
    val tempPath = remember { Path() }
    val tempFillPath = remember { Path() }
    val humidityPath = remember { Path() }
    val humidityFillPath = remember { Path() }
    val tempEnvelopePath = remember { Path() }
    val precipEnvelopePath = remember { Path() }
    val spaghettiTempPaths = remember { List(WeatherSource.entries.size) { Path() } }
    val spaghettiPrecipPaths = remember { List(WeatherSource.entries.size) { Path() } }
    val dashedEffect = remember { PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f) }
    val humidityDashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(10f, 6f), 0f) }

    val gridLineColor = ext.divider
    val tickLineColor = ext.textTertiary.copy(alpha = 0.45f)
    val cursorLineColor = ext.textPrimary.copy(alpha = 0.55f)
    val dotHaloBg = if (ext.isDark) Color.White else Color(0xFF0F172A)
    val sidePadDp = if (isLargeFont) 52.dp else 44.dp

    val minTempFmt = WeatherFormatters.formatTemperature(minTemp, units.temperature)
    val maxTempFmt = WeatherFormatters.formatTemperature(maxTemp, units.temperature)
    val chartSummaryDesc = tr(
        "Graphique 24 heures : température entre $minTempFmt et $maxTempFmt, humidité jusqu'à $maxHumidity %, pluie max $maxPrecipProb %.",
        "24-hour chart: temperature from $minTempFmt to $maxTempFmt, humidity up to $maxHumidity%, max rain chance $maxPrecipProb%."
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(180.dp)
            .semantics {
                contentDescription = chartSummaryDesc
            }
            .onSizeChanged { chartSize = it }
            .pointerInput(sidePadDp) {
                detectTapGestures { offset ->
                    val points = latestData24h
                    if (points.isNotEmpty()) {
                        val sidePadPx = sidePadDp.toPx()
                        val idx = WeatherCurvesMath.resolveIndexFromX(
                            x = offset.x,
                            canvasWidth = size.width.toFloat(),
                            padLeft = sidePadPx,
                            padRight = sidePadPx,
                            pointCount = points.size
                        )
                        onSelectedIndexChange(if (latestSelectedIndex == idx) null else idx)
                        PremiumHaptics.tick(view)
                    }
                }
            }
            .pointerInput(sidePadDp) {
                try {
                    detectHorizontalDragGestures(
                        onDragStart = { startOffset ->
                            val points = latestData24h
                            if (points.isNotEmpty()) {
                                latestOnInteractionChange(true)
                                val sidePadPx = sidePadDp.toPx()
                                val idx = WeatherCurvesMath.resolveIndexFromX(
                                    x = startOffset.x,
                                    canvasWidth = size.width.toFloat(),
                                    padLeft = sidePadPx,
                                    padRight = sidePadPx,
                                    pointCount = points.size
                                )
                                if (latestSelectedIndex != idx) {
                                    onSelectedIndexChange(idx)
                                    PremiumHaptics.tick(view)
                                }
                            }
                        },
                        onDragEnd = { latestOnInteractionChange(false) },
                        onDragCancel = { latestOnInteractionChange(false) },
                        onHorizontalDrag = { change, _ ->
                            val points = latestData24h
                            if (points.isNotEmpty()) {
                                change.consume()
                                val sidePadPx = sidePadDp.toPx()
                                val idx = WeatherCurvesMath.resolveIndexFromX(
                                    x = change.position.x,
                                    canvasWidth = size.width.toFloat(),
                                    padLeft = sidePadPx,
                                    padRight = sidePadPx,
                                    pointCount = points.size
                                )
                                if (latestSelectedIndex != idx) {
                                    onSelectedIndexChange(idx)
                                    PremiumHaptics.tick(view)
                                }
                            }
                        }
                    )
                } finally {
                    latestOnInteractionChange(false)
                }
            }
            .testTag("curves_canvas_box")
    ) {
        // LAYER 1: Static 24h Bezier Curves, Histogram & Grid (Rendered ONCE per data24h or selectedMode change)
        Spacer(
            modifier = Modifier
                .fillMaxWidth()
                .height(180.dp)
                .graphicsLayer()
                .drawWithCache {
                    val w = size.width
                    val h = size.height - 24.dp.toPx()
                    val count = data24h.size

                    val padLeft = sidePadDp.toPx()
                    val padRight = sidePadDp.toPx()
                    val padTop = 20.dp.toPx()
                    val padBottom = 20.dp.toPx()

                    val innerW = (w - padLeft - padRight).coerceAtLeast(1f)
                    val innerH = (h - padTop - padBottom).coerceAtLeast(1f)
                    val baselineY = padTop + innerH

                    val stepX = if (count >= 2) innerW / (count - 1) else innerW
                    fun getX(i: Int): Float = padLeft + i * stepX

                    WeatherCurvesMath.populateCubicPaths(
                        data = data24h,
                        axis = axis,
                        padLeft = padLeft,
                        padTop = padTop,
                        innerH = innerH,
                        stepX = stepX,
                        baselineY = baselineY,
                        humidityPath = humidityPath,
                        humidityFillPath = humidityFillPath,
                        precipPath = precipPath,
                        precipFillPath = precipFillPath,
                        tempPath = tempPath,
                        tempFillPath = tempFillPath
                    )

                    val humidityBrush = Brush.verticalGradient(
                        colors = CURVES_HUMIDITY_FILL_COLORS,
                        startY = padTop,
                        endY = baselineY
                    )
                    val precipBrush = Brush.verticalGradient(
                        colors = CURVES_PRECIP_FILL_COLORS,
                        startY = padTop,
                        endY = baselineY
                    )
                    val tempStrokeStops = WeatherCurvesMath.buildThermalGradientStops(axis, steps = 8)
                    val tempFillStops = Array(tempStrokeStops.size) { i ->
                        val (frac, color) = tempStrokeStops[i]
                        frac to color.copy(alpha = 0.42f * (1f - frac) + 0.02f * frac)
                    }
                    val tempSubtleFillStops = Array(tempStrokeStops.size) { i ->
                        val (frac, color) = tempStrokeStops[i]
                        frac to color.copy(alpha = 0.22f * (1f - frac) + 0.01f * frac)
                    }
                    val tempBrush = Brush.verticalGradient(
                        colorStops = tempFillStops,
                        startY = padTop,
                        endY = baselineY
                    )
                    val tempBrushSubtle = Brush.verticalGradient(
                        colorStops = tempSubtleFillStops,
                        startY = padTop,
                        endY = baselineY
                    )
                    val tempStrokeBrush = Brush.verticalGradient(
                        colorStops = tempStrokeStops,
                        startY = padTop,
                        endY = baselineY
                    )

                    val humidityStrokePrimary = Stroke(width = 2.8.dp.toPx(), cap = StrokeCap.Round)
                    val humidityStrokeCombined = Stroke(
                        width = 2.0.dp.toPx(),
                        cap = StrokeCap.Round,
                        pathEffect = humidityDashEffect
                    )
                    val precipStroke = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
                    val tempStrokePrimary = Stroke(width = 3.2.dp.toPx(), cap = StrokeCap.Round)
                    val tempStrokeCombined = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round)

                    val barWidth = (stepX * 0.56f).coerceIn(4.dp.toPx(), 10.dp.toPx())
                    val barCorner = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                    val capCorner = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                    val capMaxH = 2.dp.toPx()
                    val gridLinePad = 6.dp.toPx()
                    val gridStrokeW = 1.dp.toPx()
                    val tickStrokeW = 1.5.dp.toPx()
                    val tickLen = 4.dp.toPx()
                    val mode = selectedMode

                    val overlayActive = showModelOverlay && modelEnvelope.size >= 2 && modelCurves.size >= 2
                    val hasTempEnvelope = overlayActive && WeatherCurvesMath.populateTempEnvelopePath(
                        envelope = modelEnvelope,
                        pointCount = count,
                        axis = axis,
                        padLeft = padLeft,
                        padTop = padTop,
                        innerH = innerH,
                        stepX = stepX,
                        outPath = tempEnvelopePath
                    )
                    val hasPrecipEnvelope = overlayActive && WeatherCurvesMath.populatePrecipEnvelopePath(
                        envelope = modelEnvelope,
                        pointCount = count,
                        padLeft = padLeft,
                        padTop = padTop,
                        innerH = innerH,
                        stepX = stepX,
                        outPath = precipEnvelopePath
                    )
                    val curveSlots = if (overlayActive) minOf(modelCurves.size, spaghettiTempPaths.size) else 0
                    val spaghettiTempValid = BooleanArray(curveSlots)
                    val spaghettiPrecipValid = BooleanArray(curveSlots)
                    val spaghettiStrokeColors = Array(curveSlots) { idx ->
                        WeatherCurvesMath.modelCurveColor(modelCurves[idx].source, ext.isDark).copy(alpha = 0.78f)
                    }
                    for (idx in 0 until curveSlots) {
                        val curve = modelCurves[idx]
                        spaghettiTempValid[idx] = WeatherCurvesMath.populateTempSpaghettiPath(
                            temps = curve.temps24h,
                            pointCount = count,
                            axis = axis,
                            padLeft = padLeft,
                            padTop = padTop,
                            innerH = innerH,
                            stepX = stepX,
                            outPath = spaghettiTempPaths[idx]
                        )
                        spaghettiPrecipValid[idx] = WeatherCurvesMath.populatePrecipSpaghettiPath(
                            curve = curve,
                            envelope = modelEnvelope,
                            pointCount = count,
                            padLeft = padLeft,
                            padTop = padTop,
                            innerH = innerH,
                            stepX = stepX,
                            outPath = spaghettiPrecipPaths[idx]
                        )
                    }
                    val tempEnvelopeFillColor = if (ext.isDark) {
                        Color(0xFFFBBF24).copy(alpha = 0.16f)
                    } else {
                        Color(0xFFD97706).copy(alpha = 0.14f)
                    }
                    val tempEnvelopeBorderColor = if (ext.isDark) {
                        Color(0xFFFBBF24).copy(alpha = 0.36f)
                    } else {
                        Color(0xFFD97706).copy(alpha = 0.32f)
                    }
                    val precipEnvelopeFillColor = if (ext.isDark) {
                        Color(0xFF38BDF8).copy(alpha = 0.18f)
                    } else {
                        Color(0xFF2563EB).copy(alpha = 0.14f)
                    }
                    val precipEnvelopeBorderColor = if (ext.isDark) {
                        Color(0xFF38BDF8).copy(alpha = 0.36f)
                    } else {
                        Color(0xFF2563EB).copy(alpha = 0.32f)
                    }
                    val envelopeBorderStroke = Stroke(width = 1.dp.toPx(), cap = StrokeCap.Round)
                    val spaghettiStroke = Stroke(width = 1.35.dp.toPx(), cap = StrokeCap.Round)

                    onDrawBehind {
                        if (count < 2) return@onDrawBehind

                        for (fraction in CURVES_GRID_FRACTIONS) {
                            val y = padTop + innerH * fraction
                            drawLine(
                                color = gridLineColor,
                                start = Offset(padLeft - gridLinePad, y),
                                end = Offset(w - padRight + gridLinePad, y),
                                strokeWidth = gridStrokeW,
                                pathEffect = dashedEffect
                            )
                        }

                        val revealRight = padLeft - barWidth + (innerW + 2f * barWidth) * curveRevealProgressProvider()
                        clipRect(
                            left = 0f,
                            top = 0f,
                            right = revealRight.coerceAtMost(w),
                            bottom = size.height
                        ) {
                            if (mode == CurveMode.COMBINED || mode == CurveMode.PRECIPITATION) {
                                for (i in 0 until count) {
                                    val prob = data24h[i].precipitationProbability
                                    if (prob > 0) {
                                        val x = getX(i)
                                        val barH = (prob / 100f).coerceIn(0.03f, 1f) * innerH
                                        drawRoundRect(
                                            color = CURVES_RAIN_BAR_COLOR.copy(alpha = 0.30f),
                                            topLeft = Offset(x - barWidth / 2f, baselineY - barH),
                                            size = Size(barWidth, barH),
                                            cornerRadius = barCorner
                                        )
                                        drawRoundRect(
                                            color = CURVES_RAIN_BAR_COLOR,
                                            topLeft = Offset(x - barWidth / 2f, baselineY - barH),
                                            size = Size(barWidth, capMaxH.coerceAtMost(barH)),
                                            cornerRadius = capCorner
                                        )
                                    }
                                }
                            }

                            if (mode == CurveMode.HUMIDITY || mode == CurveMode.COMBINED) {
                                if (mode == CurveMode.HUMIDITY) {
                                    drawPath(path = humidityFillPath, brush = humidityBrush)
                                }
                                drawPath(
                                    path = humidityPath,
                                    color = humidityLabelColor,
                                    style = if (mode == CurveMode.HUMIDITY) humidityStrokePrimary else humidityStrokeCombined
                                )
                            }

                            if (mode == CurveMode.PRECIPITATION) {
                                if (hasPrecipEnvelope) {
                                    drawPath(path = precipEnvelopePath, color = precipEnvelopeFillColor)
                                    drawPath(
                                        path = precipEnvelopePath,
                                        color = precipEnvelopeBorderColor,
                                        style = envelopeBorderStroke
                                    )
                                    for (idx in 0 until curveSlots) {
                                        if (spaghettiPrecipValid[idx]) {
                                            drawPath(
                                                path = spaghettiPrecipPaths[idx],
                                                color = spaghettiStrokeColors[idx],
                                                style = spaghettiStroke
                                            )
                                        }
                                    }
                                } else {
                                    drawPath(path = precipFillPath, brush = precipBrush)
                                }
                                drawPath(path = precipPath, color = CURVES_RAIN_BAR_COLOR, style = precipStroke)
                            }

                            if (mode == CurveMode.TEMPERATURE || mode == CurveMode.COMBINED) {
                                if (hasTempEnvelope) {
                                    drawPath(path = tempEnvelopePath, color = tempEnvelopeFillColor)
                                    drawPath(
                                        path = tempEnvelopePath,
                                        color = tempEnvelopeBorderColor,
                                        style = envelopeBorderStroke
                                    )
                                    for (idx in 0 until curveSlots) {
                                        if (spaghettiTempValid[idx]) {
                                            drawPath(
                                                path = spaghettiTempPaths[idx],
                                                color = spaghettiStrokeColors[idx],
                                                style = spaghettiStroke
                                            )
                                        }
                                    }
                                } else {
                                    drawPath(
                                        path = tempFillPath,
                                        brush = if (mode == CurveMode.TEMPERATURE) tempBrush else tempBrushSubtle
                                    )
                                }
                                drawPath(
                                    path = tempPath,
                                    brush = tempStrokeBrush,
                                    style = if (mode == CurveMode.TEMPERATURE) tempStrokePrimary else tempStrokeCombined
                                )
                            }
                        }

                        for (idx in 0 until count step 4) {
                            val x = getX(idx)
                            drawLine(
                                color = tickLineColor,
                                start = Offset(x, baselineY),
                                end = Offset(x, baselineY + tickLen),
                                strokeWidth = tickStrokeW
                            )
                        }
                        if (count > 1 && (count - 1) % 4 != 0) {
                            val x = getX(count - 1)
                            drawLine(
                                color = tickLineColor,
                                start = Offset(x, baselineY),
                                end = Offset(x, baselineY + tickLen),
                                strokeWidth = tickStrokeW
                            )
                        }
                    }
                }
        )

        // LAYER 2: Independent Spring-Gliding Tactile Scrubbing Cursor Overlay
        Spacer(
            modifier = Modifier
                .fillMaxWidth()
                .height(180.dp)
                .drawWithCache {
                    val w = size.width
                    val h = size.height - 24.dp.toPx()
                    val count = data24h.size
                    val padLeft = sidePadDp.toPx()
                    val padRight = sidePadDp.toPx()
                    val padTop = 20.dp.toPx()
                    val padBottom = 20.dp.toPx()
                    val innerW = (w - padLeft - padRight).coerceAtLeast(1f)
                    val innerH = (h - padTop - padBottom).coerceAtLeast(1f)
                    val baselineY = padTop + innerH
                    val stepX = if (count >= 2) innerW / (count - 1) else innerW

                    val cursorStrokeW = 1.5.dp.toPx()
                    val haloDotR = 8.5.dp.toPx()
                    val outerDotR = 5.dp.toPx()
                    val innerDotR = 3.5.dp.toPx()
                    val humidityHaloColor = humidityLabelColor.copy(alpha = 0.25f)
                    val rainHaloColor = CURVES_RAIN_BAR_COLOR.copy(alpha = 0.25f)

                    onDrawBehind {
                        if (count < 2) return@onDrawBehind
                        val activeIdx = latestSelectedIndex
                        if (activeIdx != null && activeIdx in 0 until count) {
                            val smoothIdx = animatedCursorIndex.value.coerceIn(0f, (count - 1).coerceAtLeast(0).toFloat())
                            val exactX = padLeft + smoothIdx * stepX

                            drawLine(
                                color = cursorLineColor,
                                start = Offset(exactX, padTop),
                                end = Offset(exactX, baselineY),
                                strokeWidth = cursorStrokeW,
                                pathEffect = dashedEffect
                            )

                            if (selectedMode == CurveMode.TEMPERATURE || selectedMode == CurveMode.COMBINED) {
                                val ptY = WeatherCurvesMath.interpolateTempY(data24h, smoothIdx, axis, padTop, innerH)
                                val dotTempColor = WeatherCurvesMath.thermalColorForTempC(data24h[activeIdx].temperature)
                                    .readableOnSurface(ext.isDark)
                                drawCircle(color = dotTempColor.copy(alpha = 0.25f), radius = haloDotR, center = Offset(exactX, ptY))
                                drawCircle(color = dotHaloBg, radius = outerDotR, center = Offset(exactX, ptY))
                                drawCircle(color = dotTempColor, radius = innerDotR, center = Offset(exactX, ptY))
                            }
                            if (selectedMode == CurveMode.HUMIDITY || selectedMode == CurveMode.COMBINED) {
                                val ptY = WeatherCurvesMath.interpolateHumidityY(data24h, smoothIdx, padTop, innerH)
                                drawCircle(color = humidityHaloColor, radius = haloDotR, center = Offset(exactX, ptY))
                                drawCircle(color = dotHaloBg, radius = outerDotR, center = Offset(exactX, ptY))
                                drawCircle(color = humidityLabelColor, radius = innerDotR, center = Offset(exactX, ptY))
                            }
                            if (selectedMode == CurveMode.PRECIPITATION) {
                                val ptY = WeatherCurvesMath.interpolatePrecipY(data24h, smoothIdx, padTop, innerH)
                                drawCircle(color = rainHaloColor, radius = haloDotR, center = Offset(exactX, ptY))
                                drawCircle(color = dotHaloBg, radius = outerDotR, center = Offset(exactX, ptY))
                                drawCircle(color = CURVES_RAIN_BAR_COLOR, radius = innerDotR, center = Offset(exactX, ptY))
                            }
                        }
                    }
                }
        )

        // Edge-clamped magnetic inspection bubble tracking active cursor
        val magnetIdx = selectedIndex
        val magnetItem = if (data24h.size >= 2 && magnetIdx != null) data24h.getOrNull(magnetIdx) else null
        if (magnetItem != null && magnetIdx != null) {
            val tempMagnetStr = WeatherFormatters.formatTemperature(magnetItem.temperature, units.temperature)
            val padLeftPx = with(density) { sidePadDp.toPx() }
            val padRightPx = with(density) { sidePadDp.toPx() }
            val edgePadPx = with(density) { 4.dp.toPx() }
            val count = data24h.size
            Row(
                modifier = Modifier
                    .onSizeChanged { magnetBubbleSize = it }
                    .graphicsLayer {
                        val innerW = (chartSize.width - padLeftPx - padRightPx).coerceAtLeast(1f)
                        val stepX = if (count >= 2) innerW / (count - 1) else innerW
                        val smoothIdx = animatedCursorIndex.value.coerceIn(0f, (count - 1).coerceAtLeast(0).toFloat())
                        val cursorX = padLeftPx + smoothIdx * stepX
                        val bW = magnetBubbleSize.width.toFloat().coerceAtLeast(1f)
                        val maxX = (chartSize.width - bW - edgePadPx).coerceAtLeast(edgePadPx)
                        translationX = (cursorX - bW * 0.5f).coerceIn(edgePadPx, maxX)
                        translationY = 2.dp.toPx()
                    }
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (ext.isDark) Color(0xEC0F2740) else Color(0xF5FFFFFF))
                    .border(1.dp, ext.accentCyan.copy(alpha = 0.60f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 8.dp, vertical = 3.dp)
                    .testTag("curves_magnetic_bubble"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = WeatherFormatters.formatLocalizedHour(magnetItem.hourLabel),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 9.5.sp),
                    color = ext.accentCyan,
                    maxLines = 1,
                    softWrap = false
                )
                Text(
                    text = tempMagnetStr,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 9.5.sp),
                    color = WeatherCurvesMath.thermalColorForTempC(magnetItem.temperature).readableOnSurface(ext.isDark),
                    maxLines = 1,
                    softWrap = false
                )
                Text(
                    text = "${magnetItem.precipitationProbability}%",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold, fontSize = 9.sp),
                    color = CURVES_RAIN_BAR_COLOR.readableOnSurface(ext.isDark),
                    maxLines = 1,
                    softWrap = false
                )
                val magnetEnv = if (showModelOverlay) modelEnvelope.getOrNull(magnetIdx) else null
                if (magnetEnv != null && selectedMode != CurveMode.HUMIDITY) {
                    val rangeText = if (selectedMode == CurveMode.PRECIPITATION) {
                        WeatherCurvesMath.formatEnvelopePrecipRange(magnetEnv, isEn)
                    } else {
                        val lo = WeatherFormatters.formatTemperature(magnetEnv.minTemp, units.temperature)
                        val hi = WeatherFormatters.formatTemperature(magnetEnv.maxTemp, units.temperature)
                        "$lo–$hi"
                    }
                    Text(
                        text = rangeText,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold, fontSize = 8.5.sp),
                        color = ext.textSecondary,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.testTag("curves_magnetic_envelope_range")
                    )
                }
            }
        }

        // Time labels (step 6 in EN or large font to prevent overlap, step 4 otherwise)
        val xStep = if (isEn || isLargeFont) 6 else 4
        val xLabelIndices = remember(data24h.size, xStep) {
            WeatherCurvesMath.buildXLabelIndices(data24h.size, xStep)
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .padding(start = sidePadDp, end = sidePadDp, bottom = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            xLabelIndices.forEach { idx ->
                Text(
                    text = WeatherFormatters.formatLocalizedHour(data24h[idx].hourLabel),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }

        // Left Y-Axis Scale Indicator
        Column(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = 4.dp, top = 14.dp, bottom = 38.dp)
                .height(128.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = WeatherFormatters.formatTemperature(axis.axisMaxTemp, units.temperature),
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 9.5.sp),
                color = ext.accentAmber,
                maxLines = 1,
                softWrap = false
            )
            Text(
                text = WeatherFormatters.formatTemperature(axis.axisCenterTemp, units.temperature),
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Normal, fontSize = 8.5.sp),
                color = ext.accentAmber.copy(alpha = 0.85f),
                maxLines = 1,
                softWrap = false
            )
            Text(
                text = WeatherFormatters.formatTemperature(axis.axisMinTemp, units.temperature),
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 9.5.sp),
                color = ext.accentAmber,
                maxLines = 1,
                softWrap = false
            )
        }

        // Right Y-Axis Scale Indicator
        Column(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(end = 4.dp, top = 14.dp, bottom = 38.dp)
                .height(128.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "100%",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 9.5.sp),
                color = ext.accentCyan,
                maxLines = 1,
                softWrap = false
            )
            Text(
                text = "50%",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Normal, fontSize = 8.5.sp),
                color = ext.accentCyan.copy(alpha = 0.85f),
                maxLines = 1,
                softWrap = false
            )
            Text(
                text = "0%",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 9.5.sp),
                color = ext.accentCyan,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}
