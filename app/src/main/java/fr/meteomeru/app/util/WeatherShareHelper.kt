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
import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.data.model.MeruWeatherReport
import fr.meteomeru.app.data.model.VigilanceLevel
import fr.meteomeru.app.ui.util.WeatherFormatters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.Locale

/**
 * Generates a high-resolution dark-atmospheric PNG summary card and launches the Android share sheet
 * via FileProvider so users can share live local weather in one tap.
 */
object WeatherShareHelper {

    private val SAFE_FILENAME_REGEX = Regex("[^a-zA-Z0-9_]")

    suspend fun shareWeatherCard(
        context: Context,
        city: CityLocation,
        report: MeruWeatherReport,
        units: WeatherUnits
    ): Boolean {
        return try {
            val file = withContext(Dispatchers.IO) {
                val bitmap = renderWeatherCardBitmap(city, report, units)
                try {
                    val dir = File(context.cacheDir, "shared_weather").apply { mkdirs() }
                    val cutoffMs = System.currentTimeMillis() - 3600_000L
                    dir.listFiles()?.forEach { stale ->
                        if (stale.isFile && stale.lastModified() < cutoffMs) {
                            runCatching { stale.delete() }
                        }
                    }
                    val safeId = city.id.replace(SAFE_FILENAME_REGEX, "_")
                    val outFile = File(dir, "meteo_${safeId}_${System.currentTimeMillis()}.png")
                    FileOutputStream(outFile).buffered().use { fos ->
                        bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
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

            val caption = buildShareCaption(city, report, units)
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
        units: WeatherUnits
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
            " • Air ${report.airQuality.localizedLevelName()} (EAQI ${report.airQuality.eaqi})"
        } else ""
        val deptDisplay = city.localizedDepartment().ifBlank { report.department }
        val updatedDisplay = WeatherFormatters.formatLocalizedClock(report.lastUpdated)
        return if (AppStrings.isEn) {
            "Weather ${city.localizedDisplayName()} ($deptDisplay): $tempStr — $condStr$minMax • Wind $windStr • Humidity ${current.humidity}%$aqiPart$vigPart (${report.activeSource.localizedShortName()} model, $updatedDisplay)."
        } else {
            "Météo ${city.localizedDisplayName()} ($deptDisplay) : $tempStr — $condStr$minMax • Vent $windStr • Humidité ${current.humidity}%$aqiPart$vigPart (Modèle ${report.activeSource.localizedShortName()}, $updatedDisplay)."
        }
    }

    private fun renderWeatherCardBitmap(
        city: CityLocation,
        report: MeruWeatherReport,
        units: WeatherUnits
    ): Bitmap {
        val width = 1080
        val height = 1480
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val current = report.current
        val today = report.daily.firstOrNull()

        // 1. Deep Atmospheric Gradient Background
        val bgColors = if (current.isDay) {
            intArrayOf(Color.parseColor("#0A162C"), Color.parseColor("#112647"), Color.parseColor("#183760"))
        } else {
            intArrayOf(Color.parseColor("#060D1E"), Color.parseColor("#0D1B35"), Color.parseColor("#15284A"))
        }
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(0f, 0f, width.toFloat(), height.toFloat(), bgColors, null, Shader.TileMode.CLAMP)
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

        // Atmospheric Glow Orbs
        val cyanGlow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                width * 0.82f, height * 0.16f, 440f,
                intArrayOf(Color.argb(72, 56, 189, 248), Color.TRANSPARENT),
                null, Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(width * 0.82f, height * 0.16f, 440f, cyanGlow)

        val amberGlow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                width * 0.18f, height * 0.84f, 420f,
                intArrayOf(Color.argb(56, 245, 158, 11), Color.TRANSPARENT),
                null, Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(width * 0.18f, height * 0.84f, 420f, amberGlow)

        // 2. Main Glass Card Frame
        val cardRect = RectF(64f, 64f, width - 64f, height - 64f)
        val glassFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(148, 15, 29, 54)
        }
        val glassBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
            color = Color.argb(85, 148, 163, 184)
        }
        canvas.drawRoundRect(cardRect, 52f, 52f, glassFill)
        canvas.drawRoundRect(cardRect, 52f, 52f, glassBorder)

        // Typography Paints
        val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#38BDF8")
            textSize = 36f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#94A3B8")
            textSize = 30f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val cityPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 72f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val tempPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 192f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val condPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#E2E8F0")
            textSize = 44f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val pillTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FDE68A")
            textSize = 32f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }

        // 3. Header Brand, Timestamp & Air Quality Pill (non-overlapping bounded header)
        val aqi = report.airQuality
        val aqiHex = when {
            !aqi.isAvailable -> "#94A3B8"
            aqi.eaqi <= 20 -> "#10B981"
            aqi.eaqi <= 40 -> "#38BDF8"
            aqi.eaqi <= 60 -> "#EAB308"
            aqi.eaqi <= 80 -> "#F97316"
            else -> "#EF4444"
        }
        val aqiColorInt = Color.parseColor(aqiHex)
        val aqiText = if (aqi.isAvailable) "Air ${aqi.localizedLevelName()} (${aqi.eaqi})" else AppStrings.tr("Air N/D", "Air N/A")
        val aqiTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = aqiColorInt
            textSize = 25f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val aqiTextW = aqiTextPaint.measureText(aqiText)
        val aqiPillRect = RectF(width - 120f - aqiTextW - 36f, 114f, width - 120f, 162f)
        val brandMaxWidth = (aqiPillRect.left - 136f).coerceAtLeast(180f)
        drawEllipsizedText(canvas, AppStrings.tr("MÉTÉO MÉRU • DIRECT", "METEO MERU • LIVE"), 120f, 150f, brandMaxWidth, brandPaint)
        drawEllipsizedText(
            canvas,
            "${report.activeSource.localizedDisplayName()} • ${WeatherFormatters.formatLocalizedClock(report.lastUpdated)}",
            120f,
            198f,
            width - 240f,
            subtitlePaint
        )
        val aqiPillBg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(46, Color.red(aqiColorInt), Color.green(aqiColorInt), Color.blue(aqiColorInt))
        }
        val aqiPillBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f
            color = aqiColorInt
        }
        canvas.drawRoundRect(aqiPillRect, 18f, 18f, aqiPillBg)
        canvas.drawRoundRect(aqiPillRect, 18f, 18f, aqiPillBorder)
        canvas.drawText(aqiText, aqiPillRect.left + 18f, aqiPillRect.top + 33f, aqiTextPaint)

        // 4. City Name & Department (bounded cleanly inside card width)
        drawEllipsizedText(canvas, city.localizedDisplayName(), 120f, 308f, width - 240f, cityPaint)
        drawEllipsizedText(canvas, city.localizedDepartment().ifBlank { report.department }, 120f, 358f, width - 240f, subtitlePaint)

        // 5. Hero Temperature & Condition
        val tempLabel = WeatherFormatters.formatTemperature(current.temperature, units.temperature)
        canvas.drawText(tempLabel, 114f, 560f, tempPaint)

        val condLabel = WeatherFormatters.getWeatherDescription(current.weatherCode, current.isDay)
        drawEllipsizedText(canvas, condLabel, 120f, 636f, width - 240f, condPaint)

        val feelsStr = WeatherFormatters.formatTemperature(current.apparentTemperature, units.temperature)
        val minMaxLine = if (today != null) {
            "Min ${WeatherFormatters.formatTemperature(today.tempMin, units.temperature)}  •  Max ${WeatherFormatters.formatTemperature(today.tempMax, units.temperature)}  •  ${AppStrings.tr("Ressenti", "Feels like")} $feelsStr"
        } else {
            "${AppStrings.tr("Ressenti", "Feels like")} $feelsStr"
        }
        drawEllipsizedText(canvas, minMaxLine, 120f, 692f, width - 240f, subtitlePaint)

        // 6. Optional Vigilance Badge
        var gridTop = 748f
        if (report.generalVigilance != VigilanceLevel.VERT) {
            val badgeColor = when (report.generalVigilance) {
                VigilanceLevel.ROUGE -> Color.parseColor("#EF4444")
                VigilanceLevel.ORANGE -> Color.parseColor("#F97316")
                VigilanceLevel.JAUNE -> Color.parseColor("#EAB308")
                VigilanceLevel.VERT -> Color.parseColor("#10B981")
            }
            val vigRect = RectF(120f, 728f, width - 120f, 804f)
            val vigBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(56, Color.red(badgeColor), Color.green(badgeColor), Color.blue(badgeColor)) }
            val vigBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 2.5f
                color = badgeColor
            }
            canvas.drawRoundRect(vigRect, 22f, 22f, vigBg)
            canvas.drawRoundRect(vigRect, 22f, 22f, vigBorder)
            pillTextPaint.color = badgeColor
            val alertSummary = report.alerts.firstOrNull()?.phenomenon ?: AppStrings.tr(
                "Vigilance ${report.generalVigilance.localizedLabel()}",
                "${report.generalVigilance.localizedLabel()} Warning"
            )
            drawEllipsizedText(canvas, "⚠ $alertSummary", 150f, 777f, width - 300f, pillTextPaint)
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
                AppStrings.tr("Point rosée ", "Dew point ") + WeatherFormatters.formatTemperature(current.dewPoint, units.temperature)
            ),
            Triple(
                AppStrings.tr("PRÉCIPITATIONS", "PRECIPITATION"),
                String.format(AppStrings.locale, "%.1f mm", current.precipitation),
                AppStrings.tr("Pluie 1h : ", "Rain 1h: ") + "${report.hourly.firstOrNull()?.precipitationProbability ?: 0}%"
            ),
            Triple(
                AppStrings.tr("PRESSION / UV", "PRESSURE / UV"),
                WeatherFormatters.formatPressure(current.surfacePressure, units.pressure),
                if (report.airQuality.isAvailable) {
                    AppStrings.tr("Indice UV ", "UV Index ") + String.format(AppStrings.locale, "%.1f", report.airQuality.uvIndex)
                } else {
                    AppStrings.tr("Indice UV N/D", "UV Index N/A")
                }
            )
        )

        val tileFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(120, 30, 48, 82) }
        val tileStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f
            color = Color.argb(70, 148, 163, 184)
        }
        val tileLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#38BDF8")
            textSize = 24f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val tileValPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 44f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val tileSubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#94A3B8")
            textSize = 25f
        }

        stats.forEachIndexed { idx, (label, value, sub) ->
            val col = idx % 2
            val row = idx / 2
            val left = 120f + col * (tileW + tileGap)
            val top = gridTop + row * (tileH + tileGap)
            val rect = RectF(left, top, left + tileW, top + tileH)
            canvas.drawRoundRect(rect, 28f, 28f, tileFill)
            canvas.drawRoundRect(rect, 28f, 28f, tileStroke)
            canvas.drawText(label, left + 26f, top + 40f, tileLabelPaint)
            drawEllipsizedText(canvas, value, left + 26f, top + 90f, tileW - 52f, tileValPaint)
            drawEllipsizedText(canvas, sub, left + 26f, top + 124f, tileW - 52f, tileSubPaint)
        }

        // 7b. 6-Hour Mini Forecast Strip (Studio-Grade Visual Preview)
        val upcoming6h = report.hourly.drop(1).take(6)
        if (upcoming6h.isNotEmpty()) {
            val stripTop = gridTop + 2f * (tileH + tileGap) + 8f
            val stripHeight = 144f
            val stripRect = RectF(120f, stripTop, width - 120f, stripTop + stripHeight)
            canvas.drawRoundRect(stripRect, 28f, 28f, tileFill)
            canvas.drawRoundRect(stripRect, 28f, 28f, tileStroke)

            val stripTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#38BDF8")
                textSize = 22f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            canvas.drawText(AppStrings.tr("PROCHAINES 6 HEURES", "NEXT 6 HOURS"), stripRect.left + 26f, stripTop + 34f, stripTitlePaint)

            val slotCount = upcoming6h.size
            val innerWidth = stripRect.width() - 40f
            val slotW = innerWidth / slotCount
            val hourPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#94A3B8")
                textSize = 24f
                textAlign = Paint.Align.CENTER
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            val slotTempPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 34f
                textAlign = Paint.Align.CENTER
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            val rainPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#38BDF8")
                textSize = 20f
                textAlign = Paint.Align.CENTER
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            val dryPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#64748B")
                textSize = 20f
                textAlign = Paint.Align.CENTER
            }

            upcoming6h.forEachIndexed { idx, slot ->
                val cx = stripRect.left + 20f + slotW * (idx + 0.5f)
                canvas.drawText(WeatherFormatters.formatLocalizedHour(slot.hourLabel), cx, stripTop + 68f, hourPaint)
                val slotTempStr = WeatherFormatters.formatTemperature(slot.temperature, units.temperature, showUnitSymbol = false)
                canvas.drawText(slotTempStr, cx, stripTop + 106f, slotTempPaint)
                if (slot.precipitationProbability >= 15) {
                    canvas.drawText(AppStrings.tr("${slot.precipitationProbability}% pl.", "${slot.precipitationProbability}% rain"), cx, stripTop + 132f, rainPaint)
                } else {
                    canvas.drawText(AppStrings.tr("Sec", "Dry"), cx, stripTop + 132f, dryPaint)
                }
            }
        }

        // 8. Footer Attribution
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#64748B")
            textSize = 26f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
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
            footerPaint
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
