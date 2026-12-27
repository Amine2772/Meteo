package fr.meteomeru.app.util

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.core.content.FileProvider
import androidx.core.graphics.createBitmap
import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.data.model.MeruWeatherReport
import fr.meteomeru.app.data.model.VigilanceLevel
import fr.meteomeru.app.ui.util.WeatherFormatters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * Generates a high-resolution dark-atmospheric PNG summary card and launches the Android share sheet
 * via FileProvider so users can share live local weather in one tap.
 */
object WeatherShareHelper {

    private val SAFE_FILENAME_REGEX = Regex("[^a-zA-Z0-9_]")

    private const val COLOR_DAY_TOP = 0xFF0A162C.toInt()
    private const val COLOR_DAY_MID = 0xFF112647.toInt()
    private const val COLOR_DAY_BOT = 0xFF183760.toInt()
    private const val COLOR_NIGHT_TOP = 0xFF060D1E.toInt()
    private const val COLOR_NIGHT_MID = 0xFF0D1B35.toInt()
    private const val COLOR_NIGHT_BOT = 0xFF15284A.toInt()
    private const val COLOR_CYAN = 0xFF38BDF8.toInt()
    private const val COLOR_SLATE = 0xFF94A3B8.toInt()
    private const val COLOR_SLATE_DARK = 0xFF64748B.toInt()
    private const val COLOR_TEXT_LIGHT = 0xFFE2E8F0.toInt()
    private const val COLOR_GREEN = 0xFF10B981.toInt()
    private const val COLOR_YELLOW = 0xFFEAB308.toInt()
    private const val COLOR_ORANGE = 0xFFF97316.toInt()
    private const val COLOR_RED = 0xFFEF4444.toInt()

    private val SANS_BOLD: Typeface by lazy { Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD) }
    private val SANS_NORMAL: Typeface by lazy { Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL) }

    internal fun purgeStaleSharedFiles(
        context: Context,
        maxAgeMs: Long = 3600_000L,
        maxFiles: Int = 5
    ) {
        val dir = File(context.cacheDir, "shared_weather")
        if (!dir.exists()) return
        val cutoffMs = System.currentTimeMillis() - maxAgeMs
        val remaining = mutableListOf<File>()
        dir.listFiles()?.forEach { entry ->
            if (!entry.isFile) return@forEach
            if (entry.lastModified() < cutoffMs) {
                runQuietly { entry.delete() }
            } else {
                remaining.add(entry)
            }
        }
        if (remaining.size > maxFiles) {
            remaining.sortByDescending { it.lastModified() }
            remaining.drop(maxFiles.coerceAtLeast(0)).forEach { excess ->
                runQuietly { excess.delete() }
            }
        }
    }

    suspend fun shareWeatherCard(
        context: Context,
        city: CityLocation,
        report: MeruWeatherReport,
        units: WeatherUnits,
        terminologyMode: WeatherTerminologyMode = WeatherTerminologyMode.SIMPLE
    ): Boolean {
        return try {
            val file = withContext(Dispatchers.IO) {
                val bitmap = renderWeatherCardBitmap(city, report, units, terminologyMode)
                try {
                    val dir = File(context.cacheDir, "shared_weather").apply { mkdirs() }
                    purgeStaleSharedFiles(context)
                    val safeId = city.id.replace(SAFE_FILENAME_REGEX, "_").take(48).ifEmpty { "city" }
                    val outFile = File(dir, "meteo_${safeId}_${System.currentTimeMillis()}.png")
                    try {
                        val compressed = FileOutputStream(outFile).buffered().use { fos ->
                            bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
                        }
                        if (!compressed) {
                            throw IllegalStateException("PNG compression failed for ${outFile.name}")
                        }
                        purgeStaleSharedFiles(context, maxFiles = 5)
                    } catch (t: Throwable) {
                        runQuietly { outFile.delete() }
                        throw t
                    }
                    outFile
                } finally {
                    bitmap.recycle()
                }
            }

            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )

            val caption = buildShareCaption(city, report, units, terminologyMode)
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, AppStrings.tr("Météo ${city.localizedDisplayName()}", "${city.localizedDisplayName()} weather"))
                putExtra(Intent.EXTRA_TEXT, caption)
                // Attach ClipData so Android 10+ / One UI displays the image thumbnail preview cleanly
                clipData = ClipData.newUri(context.contentResolver, AppStrings.tr("Météo ${city.localizedDisplayName()}", "${city.localizedDisplayName()} weather"), uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }

            val chooser = Intent.createChooser(
                shareIntent,
                AppStrings.tr("Partager la météo de ${city.localizedDisplayName()}", "Share weather for ${city.localizedDisplayName()}")
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(chooser)
            true
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: OutOfMemoryError) {
            false
        } catch (_: Exception) {
            false
        }
    }

    internal fun buildShareCaption(
        city: CityLocation,
        report: MeruWeatherReport,
        units: WeatherUnits,
        terminologyMode: WeatherTerminologyMode = WeatherTerminologyMode.SIMPLE
    ): String {
        val current = report.current
        val today = report.daily.firstOrNull()
        val tempStr = WeatherFormatters.formatTemperature(current.temperature, units.temperature)
        val condStr = WeatherFormatters.getWeatherDescription(current.weatherCode, current.isDay)
        val windStr = WeatherFormatters.formatWindSpeed(current.windSpeed, units.windSpeed)
        val minMax = if (today != null) {
            " • Min ${WeatherFormatters.formatTemperature(today.tempMin, units.temperature)} / Max ${WeatherFormatters.formatTemperature(today.tempMax, units.temperature)}"
        } else ""
        val vigPart = if (report.generalVigilance != VigilanceLevel.VERT) {
            " • ${report.generalVigilance.localizedShortTitle()}"
        } else ""
        val aqiPart = if (report.airQuality.isAvailable) {
            val aqiLabel = if (terminologyMode == WeatherTerminologyMode.EXPERT) {
                "EAQI ${report.airQuality.eaqi}"
            } else {
                AppStrings.tr("indice ${report.airQuality.eaqi}", "index ${report.airQuality.eaqi}")
            }
            " • Air ${report.airQuality.localizedLevelName()} ($aqiLabel)"
        } else ""
        val deptDisplay = city.localizedDepartment().ifBlank { report.department }
        val updatedDisplay = WeatherFormatters.formatLocalizedClock(report.lastUpdated)
        return if (AppStrings.isEn) {
            "Weather ${city.localizedDisplayName()} ($deptDisplay): $tempStr — $condStr$minMax • Wind $windStr • Humidity ${current.humidity}%$aqiPart$vigPart (${report.activeSource.localizedShortName()} model, $updatedDisplay)."
        } else {
            "Météo ${city.localizedDisplayName()} ($deptDisplay) : $tempStr — $condStr$minMax • Vent $windStr • Humidité ${current.humidity}%$aqiPart$vigPart (Modèle ${report.activeSource.localizedShortName()}, $updatedDisplay)."
        }
    }

    internal fun formatDewPointSubLabel(
        dewPointC: Double,
        units: WeatherUnits,
        terminologyMode: WeatherTerminologyMode = WeatherTerminologyMode.SIMPLE
    ): String {
        val prefix = if (terminologyMode == WeatherTerminologyMode.EXPERT) {
            AppStrings.tr("Point rosée ", "Dew point ")
        } else {
            AppStrings.tr("Buée / rosée ", "Mist / dew ")
        }
        return prefix + WeatherFormatters.formatTemperature(dewPointC, units.temperature)
    }

    private fun renderWeatherCardBitmap(
        city: CityLocation,
        report: MeruWeatherReport,
        units: WeatherUnits,
        terminologyMode: WeatherTerminologyMode = WeatherTerminologyMode.SIMPLE
    ): Bitmap {
        val width = 1080
        val height = 1480
        val bitmap = createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val current = report.current
        val today = report.daily.firstOrNull()
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val rect = RectF()

        // 1. Deep Atmospheric Gradient Background
        val bgColors = if (current.isDay) {
            intArrayOf(COLOR_DAY_TOP, COLOR_DAY_MID, COLOR_DAY_BOT)
        } else {
            intArrayOf(COLOR_NIGHT_TOP, COLOR_NIGHT_MID, COLOR_NIGHT_BOT)
        }
        fillPaint.shader = LinearGradient(0f, 0f, width.toFloat(), height.toFloat(), bgColors, null, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fillPaint)

        // Atmospheric Glow Orbs
        fillPaint.shader = RadialGradient(
            width * 0.82f, height * 0.16f, 440f,
            intArrayOf(Color.argb(72, 56, 189, 248), Color.TRANSPARENT),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawCircle(width * 0.82f, height * 0.16f, 440f, fillPaint)

        fillPaint.shader = RadialGradient(
            width * 0.18f, height * 0.84f, 420f,
            intArrayOf(Color.argb(56, 245, 158, 11), Color.TRANSPARENT),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawCircle(width * 0.18f, height * 0.84f, 420f, fillPaint)
        fillPaint.shader = null

        // 2. Main Glass Card Frame
        rect.set(64f, 64f, width - 64f, height - 64f)
        fillPaint.color = Color.argb(148, 15, 29, 54)
        strokePaint.strokeWidth = 3f
        strokePaint.color = Color.argb(85, 148, 163, 184)
        canvas.drawRoundRect(rect, 52f, 52f, fillPaint)
        canvas.drawRoundRect(rect, 52f, 52f, strokePaint)

        // 3. Header Brand, Timestamp & Air Quality Pill (non-overlapping bounded header)
        val aqi = report.airQuality
        val aqiColorInt = when {
            !aqi.isAvailable -> COLOR_SLATE
            aqi.eaqi <= 20 -> COLOR_GREEN
            aqi.eaqi <= 40 -> COLOR_CYAN
            aqi.eaqi <= 60 -> COLOR_YELLOW
            aqi.eaqi <= 80 -> COLOR_ORANGE
            else -> COLOR_RED
        }
        val aqiText = if (aqi.isAvailable) "Air ${aqi.localizedLevelName()} (${aqi.eaqi})" else AppStrings.tr("Air N/D", "Air N/A")
        textPaint.color = aqiColorInt
        textPaint.textSize = 25f
        textPaint.typeface = SANS_BOLD
        textPaint.textAlign = Paint.Align.LEFT
        val aqiTextW = textPaint.measureText(aqiText)
        val aqiPillLeft = width - 120f - aqiTextW - 36f
        val aqiPillTop = 114f
        val brandMaxWidth = (aqiPillLeft - 136f).coerceAtLeast(180f)

        textPaint.color = COLOR_CYAN
        textPaint.textSize = 36f
        val statusTag = if (report.isFromCache) {
            AppStrings.tr("MÉTÉO MÉRU • HORS-LIGNE", "METEO MERU • CACHED")
        } else {
            AppStrings.tr("MÉTÉO MÉRU • DIRECT", "METEO MERU • LIVE")
        }
        drawEllipsizedText(canvas, statusTag, 120f, 150f, brandMaxWidth, textPaint)

        textPaint.color = COLOR_SLATE
        textPaint.textSize = 30f
        textPaint.typeface = SANS_NORMAL
        drawEllipsizedText(
            canvas,
            "${report.activeSource.localizedDisplayName()} • ${WeatherFormatters.formatLocalizedClock(report.lastUpdated)}",
            120f,
            198f,
            width - 240f,
            textPaint
        )

        rect.set(aqiPillLeft, aqiPillTop, width - 120f, 162f)
        fillPaint.color = Color.argb(46, Color.red(aqiColorInt), Color.green(aqiColorInt), Color.blue(aqiColorInt))
        strokePaint.strokeWidth = 2f
        strokePaint.color = aqiColorInt
        canvas.drawRoundRect(rect, 18f, 18f, fillPaint)
        canvas.drawRoundRect(rect, 18f, 18f, strokePaint)
        textPaint.color = aqiColorInt
        textPaint.textSize = 25f
        textPaint.typeface = SANS_BOLD
        canvas.drawText(aqiText, aqiPillLeft + 18f, aqiPillTop + 33f, textPaint)

        // 4. City Name & Department (bounded cleanly inside card width)
        textPaint.color = Color.WHITE
        textPaint.textSize = 72f
        drawEllipsizedText(canvas, city.localizedDisplayName(), 120f, 308f, width - 240f, textPaint)
        textPaint.color = COLOR_SLATE
        textPaint.textSize = 30f
        textPaint.typeface = SANS_NORMAL
        drawEllipsizedText(canvas, city.localizedDepartment().ifBlank { report.department }, 120f, 358f, width - 240f, textPaint)

        // 5. Hero Temperature & Condition
        val tempLabel = WeatherFormatters.formatTemperature(current.temperature, units.temperature)
        textPaint.color = Color.WHITE
        textPaint.textSize = 192f
        textPaint.typeface = SANS_BOLD
        canvas.drawText(tempLabel, 114f, 560f, textPaint)

        val condLabel = WeatherFormatters.getWeatherDescription(current.weatherCode, current.isDay)
        textPaint.color = COLOR_TEXT_LIGHT
        textPaint.textSize = 44f
        drawEllipsizedText(canvas, condLabel, 120f, 636f, width - 240f, textPaint)

        val feelsStr = WeatherFormatters.formatTemperature(current.apparentTemperature, units.temperature)
        val minMaxLine = if (today != null) {
            "Min ${WeatherFormatters.formatTemperature(today.tempMin, units.temperature)}  •  Max ${WeatherFormatters.formatTemperature(today.tempMax, units.temperature)}  •  ${AppStrings.tr("Ressenti", "Feels like")} $feelsStr"
        } else {
            "${AppStrings.tr("Ressenti", "Feels like")} $feelsStr"
        }
        textPaint.color = COLOR_SLATE
        textPaint.textSize = 30f
        textPaint.typeface = SANS_NORMAL
        drawEllipsizedText(canvas, minMaxLine, 120f, 692f, width - 240f, textPaint)

        // 6. Optional Vigilance Badge
        var gridTop = 748f
        if (report.generalVigilance != VigilanceLevel.VERT) {
            val badgeColor = when (report.generalVigilance) {
                VigilanceLevel.ROUGE -> COLOR_RED
                VigilanceLevel.ORANGE -> COLOR_ORANGE
                VigilanceLevel.JAUNE -> COLOR_YELLOW
                VigilanceLevel.VERT -> COLOR_GREEN
            }
            rect.set(120f, 728f, width - 120f, 804f)
            fillPaint.color = Color.argb(56, Color.red(badgeColor), Color.green(badgeColor), Color.blue(badgeColor))
            strokePaint.strokeWidth = 2.5f
            strokePaint.color = badgeColor
            canvas.drawRoundRect(rect, 22f, 22f, fillPaint)
            canvas.drawRoundRect(rect, 22f, 22f, strokePaint)
            textPaint.color = badgeColor
            textPaint.textSize = 32f
            textPaint.typeface = SANS_BOLD
            val alertSummary = report.alerts.firstOrNull()?.phenomenon ?: AppStrings.tr(
                "Vigilance ${report.generalVigilance.localizedLabel()}",
                "${report.generalVigilance.localizedLabel()} Warning"
            )
            drawEllipsizedText(canvas, "⚠ $alertSummary", 150f, 777f, width - 300f, textPaint)
            gridTop = 830f
        }

        // 7. Four Glass Stat Tiles (2x2)
        val tileGap = 20f
        val tileW = (width - 240f - tileGap) / 2f
        val tileH = 140f
        val stats = listOf(
            Triple(
                AppStrings.tr("VENT & RAFALES", "WIND & GUSTS"),
                WeatherFormatters.formatWindSpeed(current.windSpeed, units.windSpeed),
                AppStrings.tr("Raf. ", "Gusts ") + WeatherFormatters.formatWindSpeed(current.windGusts, units.windSpeed)
            ),
            Triple(
                AppStrings.tr("HUMIDITÉ", "HUMIDITY"),
                "${current.humidity}%",
                formatDewPointSubLabel(current.dewPoint, units, terminologyMode)
            ),
            Triple(
                AppStrings.tr("PRÉCIPITATIONS", "PRECIPITATION"),
                String.format(AppStrings.locale, "%.1f mm", current.precipitation),
                AppStrings.tr("Pluie 1h : ", "Rain 1h: ") + "${report.hourly.firstOrNull()?.precipitationProbability ?: 0}%"
            ),
            Triple(
                AppStrings.tr("PRESSION / UV", "PRESSURE / UV"),
                WeatherFormatters.formatPressure(current.surfacePressure, units.pressure),
                if (report.airQuality.isUvAvailable) {
                    AppStrings.tr("Indice UV ", "UV Index ") + String.format(AppStrings.locale, "%.1f", report.airQuality.uvIndex)
                } else {
                    AppStrings.tr("Indice UV N/D", "UV Index N/A")
                }
            )
        )

        fillPaint.color = Color.argb(120, 30, 48, 82)
        strokePaint.strokeWidth = 2f
        strokePaint.color = Color.argb(70, 148, 163, 184)

        stats.forEachIndexed { idx, (label, value, sub) ->
            val col = idx % 2
            val row = idx / 2
            val left = 120f + col * (tileW + tileGap)
            val top = gridTop + row * (tileH + tileGap)
            rect.set(left, top, left + tileW, top + tileH)
            canvas.drawRoundRect(rect, 28f, 28f, fillPaint)
            canvas.drawRoundRect(rect, 28f, 28f, strokePaint)

            textPaint.color = COLOR_CYAN
            textPaint.textSize = 24f
            textPaint.typeface = SANS_BOLD
            canvas.drawText(label, left + 26f, top + 40f, textPaint)

            textPaint.color = Color.WHITE
            textPaint.textSize = 44f
            drawEllipsizedText(canvas, value, left + 26f, top + 90f, tileW - 52f, textPaint)

            textPaint.color = COLOR_SLATE
            textPaint.textSize = 25f
            textPaint.typeface = SANS_NORMAL
            drawEllipsizedText(canvas, sub, left + 26f, top + 124f, tileW - 52f, textPaint)
        }

        // 7b. 6-Hour Mini Forecast Strip (Studio-Grade Visual Preview)
        val upcoming6h = report.hourly.drop(1).take(6)
        if (upcoming6h.isNotEmpty()) {
            val stripTop = gridTop + 2f * (tileH + tileGap) + 8f
            val stripHeight = 144f
            val stripLeft = 120f
            val stripWidth = (width - 120f) - stripLeft
            rect.set(stripLeft, stripTop, width - 120f, stripTop + stripHeight)
            canvas.drawRoundRect(rect, 28f, 28f, fillPaint)
            canvas.drawRoundRect(rect, 28f, 28f, strokePaint)

            textPaint.color = COLOR_CYAN
            textPaint.textSize = 22f
            textPaint.typeface = SANS_BOLD
            textPaint.textAlign = Paint.Align.LEFT
            canvas.drawText(AppStrings.tr("PROCHAINES 6 HEURES", "NEXT 6 HOURS"), stripLeft + 26f, stripTop + 34f, textPaint)

            val slotCount = upcoming6h.size
            val slotW = (stripWidth - 40f) / slotCount
            textPaint.textAlign = Paint.Align.CENTER

            upcoming6h.forEachIndexed { idx, slot ->
                val cx = stripLeft + 20f + slotW * (idx + 0.5f)
                textPaint.color = COLOR_SLATE
                textPaint.textSize = 24f
                textPaint.typeface = SANS_BOLD
                canvas.drawText(WeatherFormatters.formatLocalizedHour(slot.hourLabel), cx, stripTop + 68f, textPaint)

                val slotTempStr = WeatherFormatters.formatTemperature(slot.temperature, units.temperature, showUnitSymbol = false)
                textPaint.color = Color.WHITE
                textPaint.textSize = 34f
                canvas.drawText(slotTempStr, cx, stripTop + 106f, textPaint)

                textPaint.textSize = 20f
                if (slot.precipitationProbability >= 15) {
                    textPaint.color = COLOR_CYAN
                    textPaint.typeface = SANS_BOLD
                    canvas.drawText(AppStrings.tr("${slot.precipitationProbability}% pl.", "${slot.precipitationProbability}% rain"), cx, stripTop + 132f, textPaint)
                } else {
                    textPaint.color = COLOR_SLATE_DARK
                    textPaint.typeface = SANS_NORMAL
                    canvas.drawText(AppStrings.tr("Sec", "Dry"), cx, stripTop + 132f, textPaint)
                }
            }
            textPaint.textAlign = Paint.Align.LEFT
        }

        // 8. Footer Attribution
        textPaint.color = COLOR_SLATE_DARK
        textPaint.textSize = 26f
        textPaint.typeface = SANS_NORMAL
        val footerSource = if (report.activeSource == fr.meteomeru.app.data.model.WeatherSource.AROME_HD) {
            "Météo-France / Open-Meteo"
        } else {
            "${report.activeSource.localizedShortName()} / Open-Meteo"
        }
        drawEllipsizedText(
            canvas,
            AppStrings.tr("Partagé depuis Météo Méru • $footerSource", "Shared from Meteo Meru • $footerSource"),
            120f,
            height - 96f,
            width - 240f,
            textPaint
        )

        return bitmap
    }

    private fun drawEllipsizedText(
        canvas: Canvas,
        text: String,
        x: Float,
        y: Float,
        maxWidth: Float,
        paint: Paint
    ) {
        if (maxWidth <= 0f) return
        if (paint.measureText(text) <= maxWidth) {
            canvas.drawText(text, x, y, paint)
            return
        }
        val ellipsis = "…"
        val ellipsisWidth = paint.measureText(ellipsis)
        val count = paint.breakText(text, true, (maxWidth - ellipsisWidth).coerceAtLeast(1f), null)
        val safeText = if (count > 0) text.substring(0, count).trimEnd() + ellipsis else ellipsis
        canvas.drawText(safeText, x, y, paint)
    }
}
