package fr.meteomeru.app.ui.components

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import fr.meteomeru.app.data.model.HourlyForecast
import fr.meteomeru.app.data.model.HourlyModelEnvelopePoint
import fr.meteomeru.app.data.model.ModelHourlyCurve
import fr.meteomeru.app.data.model.WeatherSource
import java.util.Locale
import kotlin.math.roundToInt

@Immutable
internal data class CurveStatsSummary(
    val minTemp: Double,
    val maxTemp: Double,
    val minHumidity: Int,
    val maxHumidity: Int,
    val maxPrecipProb: Int,
    val totalRain: Double
)

@Immutable
internal data class CurveAxisBounds(
    val axisMinTemp: Double,
    val axisCenterTemp: Double,
    val axisMaxTemp: Double,
    val axisTempRange: Double
)

/**
 * Pure chart math, spline building, cursor interpolation, and formatting helpers for WeatherCurvesCard.
 */
internal object WeatherCurvesMath {

    fun computeStats(data24h: List<HourlyForecast>): CurveStatsSummary {
        val validTemps = data24h.map { it.temperature }.filter { it.isFinite() }
        val validRain = data24h.take(24).map { it.precipitationAmount }.filter { it.isFinite() }
        return CurveStatsSummary(
            minTemp = validTemps.minOrNull() ?: 0.0,
            maxTemp = validTemps.maxOrNull() ?: 25.0,
            minHumidity = data24h.minOfOrNull { it.humidity } ?: 40,
            maxHumidity = data24h.maxOfOrNull { it.humidity } ?: 95,
            maxPrecipProb = data24h.maxOfOrNull { it.precipitationProbability } ?: 0,
            totalRain = validRain.sum()
        )
    }

    fun computeAxisBounds(stats: CurveStatsSummary): CurveAxisBounds {
        val rawTempSpan = stats.maxTemp - stats.minTemp
        val axisCenterTemp = (stats.maxTemp + stats.minTemp) / 2.0
        val axisMinTemp = if (rawTempSpan >= 2.0) stats.minTemp else axisCenterTemp - 1.0
        val axisMaxTemp = if (rawTempSpan >= 2.0) stats.maxTemp else axisCenterTemp + 1.0
        val axisTempRange = (axisMaxTemp - axisMinTemp).coerceAtLeast(2.0)
        return CurveAxisBounds(
            axisMinTemp = axisMinTemp,
            axisCenterTemp = axisCenterTemp,
            axisMaxTemp = axisMaxTemp,
            axisTempRange = axisTempRange
        )
    }

    val THERMAL_LEGEND_COLORS: List<Color> = listOf(
        Color(0xFF1E3A8A),
        Color(0xFF38BDF8),
        Color(0xFF22C55E),
        Color(0xFFFACC15),
        Color(0xFFF97316),
        Color(0xFFDC2626)
    )

    private val THERMAL_STOPS = floatArrayOf(-5f, 0f, 7f, 14f, 20f, 27f, 34f)
    private val THERMAL_PALETTE = arrayOf(
        Color(0xFF1E3A8A), // <= -5°C Très froid (Bleu foncé glacial)
        Color(0xFF2563EB), // 0°C Gel / Froid (Bleu profond)
        Color(0xFF38BDF8), // 7°C Frais (Bleu clair froid)
        Color(0xFF22C55E), // 14°C Doux (Vert doux)
        Color(0xFFFACC15), // 20°C Agréable (Jaune doré)
        Color(0xFFF97316), // 27°C Chaud (Orange chaud)
        Color(0xFFDC2626)  // >= 34°C Très chaud (Rouge intense)
    )

    fun thermalColorForTempC(tempC: Double): Color {
        if (!tempC.isFinite()) return THERMAL_PALETTE[4]
        val t = tempC.toFloat()
        if (t <= THERMAL_STOPS.first()) return THERMAL_PALETTE.first()
        if (t >= THERMAL_STOPS.last()) return THERMAL_PALETTE.last()
        for (i in 0 until THERMAL_STOPS.lastIndex) {
            val lo = THERMAL_STOPS[i]
            val hi = THERMAL_STOPS[i + 1]
            if (t in lo..hi) {
                val f = (t - lo) / (hi - lo)
                val c0 = THERMAL_PALETTE[i]
                val c1 = THERMAL_PALETTE[i + 1]
                return Color(
                    red = c0.red + (c1.red - c0.red) * f,
                    green = c0.green + (c1.green - c0.green) * f,
                    blue = c0.blue + (c1.blue - c0.blue) * f,
                    alpha = 1f
                )
            }
        }
        return THERMAL_PALETTE[4]
    }

    fun buildThermalGradientStops(
        axis: CurveAxisBounds,
        steps: Int = 8,
        alpha: Float = 1f
    ): Array<Pair<Float, Color>> {
        val safeSteps = steps.coerceAtLeast(1)
        val span = axis.axisMaxTemp - axis.axisMinTemp
        return Array(safeSteps + 1) { i ->
            val fraction = i.toFloat() / safeSteps
            val tempC = axis.axisMaxTemp - span * fraction
            fraction to thermalColorForTempC(tempC).copy(alpha = alpha)
        }
    }

    fun resolveIndexFromX(
        x: Float,
        canvasWidth: Float,
        padLeft: Float,
        padRight: Float,
        pointCount: Int
    ): Int {
        if (pointCount <= 1) return 0
        val innerW = (canvasWidth - padLeft - padRight).coerceAtLeast(1f)
        val step = innerW / (pointCount - 1).coerceAtLeast(1)
        return ((x - padLeft) / step).roundToInt().coerceIn(0, pointCount - 1)
    }

    fun buildXLabelIndices(pointCount: Int, xStep: Int): List<Int> {
        if (pointCount <= 0) return emptyList()
        val indices = (0 until pointCount step xStep).toMutableList()
        if (indices.lastOrNull() != pointCount - 1) {
            indices.add(pointCount - 1)
        }
        return indices
    }

    fun formatRainLabel(probability: Int, amountMm: Double, isEn: Boolean): String {
        return if (amountMm.isFinite() && amountMm >= 0.1) {
            val rainLoc = if (isEn) Locale.US else Locale.FRANCE
            "$probability% (${String.format(rainLoc, "%.1f", amountMm)} mm)"
        } else {
            "$probability%"
        }
    }

    fun valueYForTemp(temp: Double, axis: CurveAxisBounds, padTop: Float, innerH: Float): Float {
        val safeTemp = if (temp.isFinite()) temp else axis.axisCenterTemp
        val normalized = ((safeTemp - axis.axisMinTemp) / axis.axisTempRange).toFloat().coerceIn(0f, 1f)
        return padTop + innerH * (1f - normalized)
    }

    fun valueYForPercent(percent: Float, padTop: Float, innerH: Float): Float {
        val normalized = (percent / 100f).coerceIn(0f, 1f)
        return padTop + innerH * (1f - normalized)
    }

    fun interpolateTempY(
        data: List<HourlyForecast>,
        smoothIdx: Float,
        axis: CurveAxisBounds,
        padTop: Float,
        innerH: Float
    ): Float {
        val count = data.size
        val i0 = smoothIdx.toInt().coerceIn(0, count - 1)
        val i1 = (i0 + 1).coerceIn(0, count - 1)
        val frac = (smoothIdx - i0).coerceIn(0f, 1f)
        val t0 = data[i0].temperature.let { if (it.isFinite()) it else axis.axisCenterTemp }
        val t1 = data[i1].temperature.let { if (it.isFinite()) it else axis.axisCenterTemp }
        return valueYForTemp(t0 + (t1 - t0) * frac, axis, padTop, innerH)
    }

    fun interpolateHumidityY(
        data: List<HourlyForecast>,
        smoothIdx: Float,
        padTop: Float,
        innerH: Float
    ): Float {
        val count = data.size
        val i0 = smoothIdx.toInt().coerceIn(0, count - 1)
        val i1 = (i0 + 1).coerceIn(0, count - 1)
        val frac = (smoothIdx - i0).coerceIn(0f, 1f)
        val interpH = data[i0].humidity + (data[i1].humidity - data[i0].humidity) * frac
        return valueYForPercent(interpH, padTop, innerH)
    }

    fun interpolatePrecipY(
        data: List<HourlyForecast>,
        smoothIdx: Float,
        padTop: Float,
        innerH: Float
    ): Float {
        val count = data.size
        val i0 = smoothIdx.toInt().coerceIn(0, count - 1)
        val i1 = (i0 + 1).coerceIn(0, count - 1)
        val frac = (smoothIdx - i0).coerceIn(0f, 1f)
        val interpP = data[i0].precipitationProbability + (data[i1].precipitationProbability - data[i0].precipitationProbability) * frac
        return valueYForPercent(interpP, padTop, innerH)
    }

    fun populateCubicPaths(
        data: List<HourlyForecast>,
        axis: CurveAxisBounds,
        padLeft: Float,
        padTop: Float,
        innerH: Float,
        stepX: Float,
        baselineY: Float,
        humidityPath: Path,
        humidityFillPath: Path,
        precipPath: Path,
        precipFillPath: Path,
        tempPath: Path,
        tempFillPath: Path
    ) {
        val count = data.size
        if (count < 2) return

        humidityPath.rewind()
        humidityFillPath.rewind()
        precipPath.rewind()
        precipFillPath.rewind()
        tempPath.rewind()
        tempFillPath.rewind()

        for (i in 0 until count) {
            val x = padLeft + i * stepX
            val humY = valueYForPercent(data[i].humidity.toFloat(), padTop, innerH)
            val precY = valueYForPercent(data[i].precipitationProbability.toFloat(), padTop, innerH)
            val tY = valueYForTemp(data[i].temperature, axis, padTop, innerH)

            if (i == 0) {
                humidityPath.moveTo(x, humY)
                humidityFillPath.moveTo(x, baselineY)
                humidityFillPath.lineTo(x, humY)

                precipPath.moveTo(x, precY)
                precipFillPath.moveTo(x, baselineY)
                precipFillPath.lineTo(x, precY)

                tempPath.moveTo(x, tY)
                tempFillPath.moveTo(x, baselineY)
                tempFillPath.lineTo(x, tY)
            } else {
                val prevX = padLeft + (i - 1) * stepX
                val midX = (prevX + x) / 2f

                val prevHumY = valueYForPercent(data[i - 1].humidity.toFloat(), padTop, innerH)
                humidityPath.cubicTo(midX, prevHumY, midX, humY, x, humY)
                humidityFillPath.cubicTo(midX, prevHumY, midX, humY, x, humY)

                val prevPrecY = valueYForPercent(data[i - 1].precipitationProbability.toFloat(), padTop, innerH)
                precipPath.cubicTo(midX, prevPrecY, midX, precY, x, precY)
                precipFillPath.cubicTo(midX, prevPrecY, midX, precY, x, precY)

                val prevTempY = valueYForTemp(data[i - 1].temperature, axis, padTop, innerH)
                tempPath.cubicTo(midX, prevTempY, midX, tY, x, tY)
                tempFillPath.cubicTo(midX, prevTempY, midX, tY, x, tY)
            }
        }
        val lastX = padLeft + (count - 1) * stepX
        humidityFillPath.lineTo(lastX, baselineY)
        humidityFillPath.close()
        precipFillPath.lineTo(lastX, baselineY)
        precipFillPath.close()
        tempFillPath.lineTo(lastX, baselineY)
        tempFillPath.close()
    }

    fun computeAxisBoundsWithEnvelope(
        stats: CurveStatsSummary,
        envelope: List<HourlyModelEnvelopePoint>
    ): CurveAxisBounds {
        if (envelope.isEmpty()) return computeAxisBounds(stats)
        var minT = stats.minTemp
        var maxT = stats.maxTemp
        for (pt in envelope) {
            if (pt.minTemp.isFinite() && pt.minTemp < minT) minT = pt.minTemp
            if (pt.maxTemp.isFinite() && pt.maxTemp > maxT) maxT = pt.maxTemp
        }
        val rawTempSpan = maxT - minT
        val axisCenterTemp = (maxT + minT) / 2.0
        val axisMinTemp = if (rawTempSpan >= 2.0) minT else axisCenterTemp - 1.0
        val axisMaxTemp = if (rawTempSpan >= 2.0) maxT else axisCenterTemp + 1.0
        val axisTempRange = (axisMaxTemp - axisMinTemp).coerceAtLeast(2.0)
        return CurveAxisBounds(
            axisMinTemp = axisMinTemp,
            axisCenterTemp = axisCenterTemp,
            axisMaxTemp = axisMaxTemp,
            axisTempRange = axisTempRange
        )
    }

    fun modelCurveColor(source: WeatherSource, isDark: Boolean): Color = when (source) {
        WeatherSource.AROME_HD -> if (isDark) Color(0xFF22D3EE) else Color(0xFF0284C7)
        WeatherSource.BEST_MATCH -> if (isDark) Color(0xFFFB7185) else Color(0xFFE11D48)
        WeatherSource.ECMWF -> if (isDark) Color(0xFF34D399) else Color(0xFF059669)
    }

    fun populateTempEnvelopePath(
        envelope: List<HourlyModelEnvelopePoint>,
        pointCount: Int,
        axis: CurveAxisBounds,
        padLeft: Float,
        padTop: Float,
        innerH: Float,
        stepX: Float,
        outPath: Path
    ): Boolean {
        outPath.rewind()
        val count = minOf(pointCount, envelope.size)
        if (count < 2) return false

        for (i in 0 until count) {
            val x = padLeft + i * stepX
            val y = valueYForTemp(envelope[i].maxTemp, axis, padTop, innerH)
            if (i == 0) {
                outPath.moveTo(x, y)
            } else {
                val prevX = padLeft + (i - 1) * stepX
                val midX = (prevX + x) * 0.5f
                val prevY = valueYForTemp(envelope[i - 1].maxTemp, axis, padTop, innerH)
                outPath.cubicTo(midX, prevY, midX, y, x, y)
            }
        }
        for (i in count - 1 downTo 0) {
            val x = padLeft + i * stepX
            val y = valueYForTemp(envelope[i].minTemp, axis, padTop, innerH)
            if (i == count - 1) {
                outPath.lineTo(x, y)
            } else {
                val nextX = padLeft + (i + 1) * stepX
                val midX = (nextX + x) * 0.5f
                val nextY = valueYForTemp(envelope[i + 1].minTemp, axis, padTop, innerH)
                outPath.cubicTo(midX, nextY, midX, y, x, y)
            }
        }
        outPath.close()
        return true
    }

    fun populateTempSpaghettiPath(
        temps: List<Double>,
        pointCount: Int,
        axis: CurveAxisBounds,
        padLeft: Float,
        padTop: Float,
        innerH: Float,
        stepX: Float,
        outPath: Path
    ): Boolean {
        outPath.rewind()
        val count = minOf(pointCount, temps.size)
        if (count < 2) return false

        for (i in 0 until count) {
            val x = padLeft + i * stepX
            val y = valueYForTemp(temps[i], axis, padTop, innerH)
            if (i == 0) {
                outPath.moveTo(x, y)
            } else {
                val prevX = padLeft + (i - 1) * stepX
                val midX = (prevX + x) * 0.5f
                val prevY = valueYForTemp(temps[i - 1], axis, padTop, innerH)
                outPath.cubicTo(midX, prevY, midX, y, x, y)
            }
        }
        return true
    }

    private fun usePrecipProbabilityScale(envelope: List<HourlyModelEnvelopePoint>, count: Int): Boolean {
        for (i in 0 until count) {
            if (envelope[i].maxPrecipProb > 0) return true
        }
        return false
    }

    private fun maxPrecipMmScale(envelope: List<HourlyModelEnvelopePoint>, count: Int): Double {
        var maxMm = 0.0
        for (i in 0 until count) {
            val m = envelope[i].maxPrecipMm
            if (m.isFinite() && m > maxMm) maxMm = m
        }
        return maxMm.coerceAtLeast(2.0)
    }

    fun populatePrecipEnvelopePath(
        envelope: List<HourlyModelEnvelopePoint>,
        pointCount: Int,
        padLeft: Float,
        padTop: Float,
        innerH: Float,
        stepX: Float,
        outPath: Path
    ): Boolean {
        outPath.rewind()
        val count = minOf(pointCount, envelope.size)
        if (count < 2) return false

        val useProb = usePrecipProbabilityScale(envelope, count)
        val mmScale = if (useProb) 1.0 else maxPrecipMmScale(envelope, count)
        fun upperPct(idx: Int): Float = if (useProb) {
            envelope[idx].maxPrecipProb.toFloat()
        } else {
            val mm = envelope[idx].maxPrecipMm
            if (mm.isFinite()) ((mm / mmScale) * 100.0).toFloat().coerceIn(0f, 100f) else 0f
        }
        fun lowerPct(idx: Int): Float = if (useProb) {
            envelope[idx].minPrecipProb.toFloat()
        } else {
            val mm = envelope[idx].minPrecipMm
            if (mm.isFinite()) ((mm / mmScale) * 100.0).toFloat().coerceIn(0f, 100f) else 0f
        }

        for (i in 0 until count) {
            val x = padLeft + i * stepX
            val y = valueYForPercent(upperPct(i), padTop, innerH)
            if (i == 0) {
                outPath.moveTo(x, y)
            } else {
                val prevX = padLeft + (i - 1) * stepX
                val midX = (prevX + x) * 0.5f
                val prevY = valueYForPercent(upperPct(i - 1), padTop, innerH)
                outPath.cubicTo(midX, prevY, midX, y, x, y)
            }
        }
        for (i in count - 1 downTo 0) {
            val x = padLeft + i * stepX
            val y = valueYForPercent(lowerPct(i), padTop, innerH)
            if (i == count - 1) {
                outPath.lineTo(x, y)
            } else {
                val nextX = padLeft + (i + 1) * stepX
                val midX = (nextX + x) * 0.5f
                val nextY = valueYForPercent(lowerPct(i + 1), padTop, innerH)
                outPath.cubicTo(midX, nextY, midX, y, x, y)
            }
        }
        outPath.close()
        return true
    }

    fun populatePrecipSpaghettiPath(
        curve: ModelHourlyCurve,
        envelope: List<HourlyModelEnvelopePoint>,
        pointCount: Int,
        padLeft: Float,
        padTop: Float,
        innerH: Float,
        stepX: Float,
        outPath: Path
    ): Boolean {
        outPath.rewind()
        val envCount = minOf(pointCount, envelope.size)
        val count = minOf(envCount, curve.precipProb24h.size, curve.precipMm24h.size)
        if (count < 2) return false

        val useProb = usePrecipProbabilityScale(envelope, envCount)
        val mmScale = if (useProb) 1.0 else maxPrecipMmScale(envelope, envCount)
        fun pctAt(idx: Int): Float = if (useProb) {
            curve.precipProb24h[idx].toFloat()
        } else {
            val mm = curve.precipMm24h[idx]
            if (mm.isFinite()) ((mm / mmScale) * 100.0).toFloat().coerceIn(0f, 100f) else 0f
        }

        for (i in 0 until count) {
            val x = padLeft + i * stepX
            val y = valueYForPercent(pctAt(i), padTop, innerH)
            if (i == 0) {
                outPath.moveTo(x, y)
            } else {
                val prevX = padLeft + (i - 1) * stepX
                val midX = (prevX + x) * 0.5f
                val prevY = valueYForPercent(pctAt(i - 1), padTop, innerH)
                outPath.cubicTo(midX, prevY, midX, y, x, y)
            }
        }
        return true
    }

    fun formatEnvelopePrecipRange(point: HourlyModelEnvelopePoint, isEn: Boolean): String {
        val loc = if (isEn) Locale.US else Locale.FRANCE
        val probPart = if (point.minPrecipProb == point.maxPrecipProb) {
            "${point.maxPrecipProb}%"
        } else {
            "${point.minPrecipProb}–${point.maxPrecipProb}%"
        }
        val safeMaxMm = if (point.maxPrecipMm.isFinite()) point.maxPrecipMm.coerceAtLeast(0.0) else 0.0
        val safeMinMm = if (point.minPrecipMm.isFinite()) point.minPrecipMm.coerceIn(0.0, safeMaxMm) else 0.0
        return if (safeMaxMm >= 0.1) {
            val minMm = String.format(loc, "%.1f", safeMinMm)
            val maxMm = String.format(loc, "%.1f", safeMaxMm)
            val mmPart = if (minMm == maxMm) "$maxMm mm" else "$minMm–$maxMm mm"
            "$probPart ($mmPart)"
        } else {
            probPart
        }
    }
}
