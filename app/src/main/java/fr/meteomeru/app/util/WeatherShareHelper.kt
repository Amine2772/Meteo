package fr.meteomeru.app.util

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.core.content.FileProvider
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withRotation
import androidx.core.graphics.withScale
import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.data.model.MeruWeatherReport
import fr.meteomeru.app.data.model.VigilanceLevel
import fr.meteomeru.app.data.model.WeatherSource
import fr.meteomeru.app.ui.components.MoonCalculator
import fr.meteomeru.app.ui.components.MoonPhaseInfo
import fr.meteomeru.app.ui.util.WeatherFormatters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.cos
import kotlin.math.roundToInt

/**
 * Available export formats for the Liquid Glass Share Studio postcard.
 */
enum class ShareCardTemplate(val width: Int, val height: Int) {
    STORY_9_16(1080, 1920),
    COMPACT_CARD(1080, 1200),
    NIGHT_ASTRO(1080, 1440);

    fun localizedLabel(): String = when (this) {
        STORY_9_16 -> AppStrings.tr("Story 9:16", "Story 9:16")
        COMPACT_CARD -> AppStrings.tr("Carte compacte", "Compact Card")
        NIGHT_ASTRO -> AppStrings.tr("Nuit & Astro", "Night & Astro")
    }
}

/**
 * Generates high-resolution weather-faithful Liquid Glass PNG summary cards and launches the
 * Android share sheet via FileProvider so users can share live local weather in one tap.
 */
object WeatherShareHelper {

    private val SAFE_FILENAME_REGEX = Regex("[^a-zA-Z0-9_]")

    private const val COLOR_CYAN = 0xFF38BDF8.toInt()
    private const val COLOR_SLATE = 0xFF94A3B8.toInt()
    private const val COLOR_SLATE_DARK = 0xFF64748B.toInt()
    private const val COLOR_TEXT_LIGHT = 0xFFE2E8F0.toInt()
    private const val COLOR_GREEN = 0xFF10B981.toInt()
    private const val COLOR_YELLOW = 0xFFEAB308.toInt()
    private const val COLOR_ORANGE = 0xFFF97316.toInt()
    private const val COLOR_RED = 0xFFEF4444.toInt()
    private const val COLOR_AURORA = 0xFF34D399.toInt()
    private const val COLOR_GOLD = 0xFFFBBF24.toInt()
    private const val COLOR_INDIGO = 0xFF818CF8.toInt()

    private val SANS_BOLD: Typeface by lazy { Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD) }
    private val SANS_NORMAL: Typeface by lazy { Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL) }

    private data class AtmosphericPalette(
        val top: Int,
        val mid: Int,
        val bottom: Int,
        val primaryGlow: Int,
        val secondaryGlow: Int,
        val accent: Int,
        val glassTintTop: Int,
        val glassTintBottom: Int,
        val glassBorderStart: Int,
        val glassBorderEnd: Int,
        val drawRainStreaks: Boolean = false,
        val drawSnowFlakes: Boolean = false,
        val drawLightning: Boolean = false,
        val drawFogBands: Boolean = false,
        val drawStars: Boolean = false,
        val drawAurora: Boolean = false,
        val drawMilkyWay: Boolean = false
    )

    internal fun purgeStaleSharedFiles(
        context: Context,
        maxAgeMs: Long = 3600_000L,
        maxFiles: Int = 5,
        excludeFile: File? = null
    ) {
        val dir = File(context.cacheDir, "shared_weather")
        if (!dir.exists()) return
        val excludedCanonical = excludeFile?.let { runCatching { it.canonicalFile }.getOrNull() ?: it }
        val cutoffMs = System.currentTimeMillis() - maxAgeMs
        val remaining = mutableListOf<File>()
        dir.listFiles()?.forEach { entry ->
            if (!entry.isFile) return@forEach
            val entryCanonical = runCatching { entry.canonicalFile }.getOrNull() ?: entry
            if (excludedCanonical != null && entryCanonical == excludedCanonical) {
                remaining.add(entry)
                return@forEach
            }
            if (entry.lastModified() < cutoffMs) {
                runQuietly { entry.delete() }
            } else {
                remaining.add(entry)
            }
        }
        if (remaining.size > maxFiles) {
            remaining.sortWith(
                compareByDescending<File> { entry ->
                    val canonical = runCatching { entry.canonicalFile }.getOrNull() ?: entry
                    excludedCanonical != null && canonical == excludedCanonical
                }.thenByDescending { it.lastModified() }
            )
            remaining.drop(maxFiles.coerceAtLeast(0)).forEach { excess ->
                val excessCanonical = runCatching { excess.canonicalFile }.getOrNull() ?: excess
                if (excludedCanonical == null || excessCanonical != excludedCanonical) {
                    runQuietly { excess.delete() }
                }
            }
        }
    }

    suspend fun shareWeatherCard(
        context: Context,
        city: CityLocation,
        report: MeruWeatherReport,
        units: WeatherUnits,
        terminologyMode: WeatherTerminologyMode = WeatherTerminologyMode.SIMPLE,
        template: ShareCardTemplate = ShareCardTemplate.COMPACT_CARD
    ): Boolean {
        return try {
            val file = withContext(Dispatchers.IO) {
                val bitmap = renderWeatherCardBitmap(city, report, units, terminologyMode, template)
                try {
                    val dir = File(context.cacheDir, "shared_weather").apply { mkdirs() }
                    val safeId = city.id.replace(SAFE_FILENAME_REGEX, "_").take(48).ifEmpty { "city" }
                    val outFile = File(dir, "meteo_${safeId}_${System.currentTimeMillis()}.png")
                    try {
                        val compressed = FileOutputStream(outFile).buffered().use { fos ->
                            bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
                        }
                        if (!compressed) {
                            throw IllegalStateException("PNG compression failed for ${outFile.name}")
                        }
                        purgeStaleSharedFiles(context, maxFiles = 5, excludeFile = outFile)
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
                putExtra(
                    Intent.EXTRA_SUBJECT,
                    AppStrings.tr("Météo ${city.localizedDisplayName()}", "${city.localizedDisplayName()} weather")
                )
                putExtra(Intent.EXTRA_TEXT, caption)
                // Attach ClipData so Android 10+ / One UI displays the image thumbnail preview cleanly
                clipData = ClipData.newUri(
                    context.contentResolver,
                    AppStrings.tr("Météo ${city.localizedDisplayName()}", "${city.localizedDisplayName()} weather"),
                    uri
                )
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

    /**
     * Renders a lightweight scaled preview bitmap for the Share Studio dialog.
     * Intended to be called off the Main Thread (e.g. Dispatchers.Default).
     */
    fun renderWeatherPreviewBitmap(
        city: CityLocation,
        report: MeruWeatherReport,
        units: WeatherUnits,
        terminologyMode: WeatherTerminologyMode = WeatherTerminologyMode.SIMPLE,
        template: ShareCardTemplate = ShareCardTemplate.COMPACT_CARD,
        previewScale: Float = 0.45f
    ): Bitmap {
        val safeScale = previewScale.coerceIn(0.15f, 1.0f)
        val outW = (template.width * safeScale).roundToInt().coerceAtLeast(1)
        val outH = (template.height * safeScale).roundToInt().coerceAtLeast(1)
        val bitmap = createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bitmap)
            canvas.withScale(outW.toFloat() / template.width, outH.toFloat() / template.height) {
                drawTemplate(this, city, report, units, terminologyMode, template)
            }
            return bitmap
        } catch (t: Throwable) {
            bitmap.recycle()
            throw t
        }
    }

    internal fun renderWeatherCardBitmap(
        city: CityLocation,
        report: MeruWeatherReport,
        units: WeatherUnits,
        terminologyMode: WeatherTerminologyMode = WeatherTerminologyMode.SIMPLE,
        template: ShareCardTemplate = ShareCardTemplate.COMPACT_CARD
    ): Bitmap {
        val bitmap = createBitmap(template.width, template.height, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bitmap)
            drawTemplate(canvas, city, report, units, terminologyMode, template)
            return bitmap
        } catch (t: Throwable) {
            bitmap.recycle()
            throw t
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

    /**
     * Returns (headline, detail) describing night-sky observing quality.
     * Strictly hides Bortle/SQM technical jargon when [terminologyMode] is [WeatherTerminologyMode.SIMPLE].
     */
    internal fun formatNightSkyQualitySummary(
        avgCloudPercent: Int,
        moonIllumination: Int,
        terminologyMode: WeatherTerminologyMode
    ): Pair<String, String> {
        val clampedCloud = avgCloudPercent.coerceIn(0, 100)
        val clampedMoon = moonIllumination.coerceIn(0, 100)
        val rating = when {
            clampedCloud <= 20 && clampedMoon <= 35 -> AppStrings.tr("Ciel idéal", "Ideal sky")
            clampedCloud <= 35 -> AppStrings.tr("Bonne visibilité", "Good visibility")
            clampedCloud <= 60 -> AppStrings.tr("Conditions moyennes", "Fair conditions")
            else -> AppStrings.tr("Ciel voilé / couvert", "Cloudy sky")
        }
        val detail = if (terminologyMode == WeatherTerminologyMode.EXPERT) {
            val estBortle = when {
                clampedMoon >= 75 -> "Bortle 7–8"
                clampedMoon >= 40 -> "Bortle 5–6"
                else -> "Bortle 4–5"
            }
            val estSqm = when {
                clampedMoon >= 75 -> "SQM ~18.4"
                clampedMoon >= 40 -> "SQM ~19.6"
                else -> "SQM ~20.6"
            }
            AppStrings.tr(
                "Nuages $clampedCloud% • $estBortle ($estSqm est.)",
                "Clouds $clampedCloud% • $estBortle ($estSqm est.)"
            )
        } else {
            val moonNote = when {
                clampedMoon >= 70 -> AppStrings.tr("forte clarté lunaire", "bright moonlight")
                clampedMoon >= 35 -> AppStrings.tr("lune modérée", "moderate moonlight")
                else -> AppStrings.tr("nuit bien sombre", "dark sky")
            }
            AppStrings.tr(
                "Nuages $clampedCloud% • $moonNote",
                "Clouds $clampedCloud% • $moonNote"
            )
        }
        return rating to detail
    }

    private fun resolvePalette(
        report: MeruWeatherReport,
        template: ShareCardTemplate
    ): AtmosphericPalette {
        val current = report.current
        val code = current.weatherCode
        val hasAurora = report.spaceWeather.kpIndex >= 5.0
        val hourMinutes = WeatherFormatters.parseClockMinutes(current.timeFormatted)
            ?: WeatherFormatters.parseClockMinutes(report.lastUpdated)
        val hour = hourMinutes?.div(60)
        val isGoldenHour = current.isDay && hour != null && (hour in 6..7 || hour in 18..20)

        if (template == ShareCardTemplate.NIGHT_ASTRO) {
            return AtmosphericPalette(
                top = 0xFF020617.toInt(),
                mid = 0xFF0A122B.toInt(),
                bottom = 0xFF131D3B.toInt(),
                primaryGlow = if (hasAurora) Color.argb(95, 52, 211, 153) else Color.argb(75, 129, 140, 248),
                secondaryGlow = Color.argb(65, 56, 189, 248),
                accent = if (hasAurora) COLOR_AURORA else COLOR_INDIGO,
                glassTintTop = Color.argb(128, 30, 41, 78),
                glassTintBottom = Color.argb(92, 12, 20, 44),
                glassBorderStart = Color.argb(120, 224, 231, 255),
                glassBorderEnd = Color.argb(38, 129, 140, 248),
                drawStars = true,
                drawAurora = hasAurora,
                drawMilkyWay = true
            )
        }

        return when {
            code in 95..99 -> AtmosphericPalette(
                top = 0xFF0B1024.toInt(),
                mid = 0xFF1A2242.toInt(),
                bottom = 0xFF282B52.toInt(),
                primaryGlow = Color.argb(90, 129, 140, 248),
                secondaryGlow = Color.argb(72, 56, 189, 248),
                accent = COLOR_INDIGO,
                glassTintTop = Color.argb(128, 38, 46, 82),
                glassTintBottom = Color.argb(96, 16, 22, 46),
                glassBorderStart = Color.argb(115, 224, 231, 255),
                glassBorderEnd = Color.argb(40, 99, 102, 241),
                drawRainStreaks = true,
                drawLightning = true
            )
            code in 71..77 || code in 85..86 -> AtmosphericPalette(
                top = 0xFF172C48.toInt(),
                mid = 0xFF2A4A6E.toInt(),
                bottom = 0xFF42678A.toInt(),
                primaryGlow = Color.argb(92, 224, 242, 254),
                secondaryGlow = Color.argb(70, 125, 211, 252),
                accent = 0xFFBAE6FD.toInt(),
                glassTintTop = Color.argb(110, 48, 76, 110),
                glassTintBottom = Color.argb(96, 22, 39, 64),
                glassBorderStart = Color.argb(135, 241, 245, 249),
                glassBorderEnd = Color.argb(45, 186, 230, 253),
                drawSnowFlakes = true
            )
            code in 51..67 || code in 80..82 -> AtmosphericPalette(
                top = 0xFF0E1D33.toInt(),
                mid = 0xFF1B3352.toInt(),
                bottom = 0xFF28466B.toInt(),
                primaryGlow = Color.argb(80, 56, 189, 248),
                secondaryGlow = Color.argb(60, 100, 116, 139),
                accent = COLOR_CYAN,
                glassTintTop = Color.argb(122, 32, 54, 86),
                glassTintBottom = Color.argb(96, 15, 28, 50),
                glassBorderStart = Color.argb(115, 186, 230, 253),
                glassBorderEnd = Color.argb(38, 148, 163, 184),
                drawRainStreaks = true
            )
            code in 45..48 -> AtmosphericPalette(
                top = 0xFF1C2738.toInt(),
                mid = 0xFF2D3C50.toInt(),
                bottom = 0xFF3E4F66.toInt(),
                primaryGlow = Color.argb(75, 203, 213, 225),
                secondaryGlow = Color.argb(55, 148, 163, 184),
                accent = 0xFFCBD5E1.toInt(),
                glassTintTop = Color.argb(112, 46, 60, 82),
                glassTintBottom = Color.argb(92, 24, 34, 48),
                glassBorderStart = Color.argb(118, 226, 232, 240),
                glassBorderEnd = Color.argb(38, 148, 163, 184),
                drawFogBands = true
            )
            isGoldenHour -> AtmosphericPalette(
                top = 0xFF1A2547.toInt(),
                mid = 0xFF4A3154.toInt(),
                bottom = 0xFF9A5533.toInt(),
                primaryGlow = Color.argb(110, 251, 191, 36),
                secondaryGlow = Color.argb(80, 249, 115, 22),
                accent = COLOR_GOLD,
                glassTintTop = Color.argb(115, 58, 42, 68),
                glassTintBottom = Color.argb(96, 26, 24, 48),
                glassBorderStart = Color.argb(128, 254, 243, 199),
                glassBorderEnd = Color.argb(44, 249, 115, 22)
            )
            current.isDay && code in 0..2 -> AtmosphericPalette(
                top = 0xFF0A2A5E.toInt(),
                mid = 0xFF13488F.toInt(),
                bottom = 0xFF1D66B8.toInt(),
                primaryGlow = Color.argb(98, 253, 224, 71),
                secondaryGlow = Color.argb(82, 56, 189, 248),
                accent = COLOR_CYAN,
                glassTintTop = Color.argb(112, 22, 52, 98),
                glassTintBottom = Color.argb(92, 12, 32, 68),
                glassBorderStart = Color.argb(128, 224, 242, 254),
                glassBorderEnd = Color.argb(42, 56, 189, 248)
            )
            current.isDay -> AtmosphericPalette(
                top = 0xFF132642.toInt(),
                mid = 0xFF203A5E.toInt(),
                bottom = 0xFF2E4D75.toInt(),
                primaryGlow = Color.argb(72, 148, 163, 184),
                secondaryGlow = Color.argb(60, 56, 189, 248),
                accent = COLOR_CYAN,
                glassTintTop = Color.argb(118, 30, 50, 82),
                glassTintBottom = Color.argb(92, 16, 30, 54),
                glassBorderStart = Color.argb(112, 226, 232, 240),
                glassBorderEnd = Color.argb(38, 148, 163, 184)
            )
            else -> AtmosphericPalette(
                top = 0xFF060D1E.toInt(),
                mid = 0xFF0D1B35.toInt(),
                bottom = 0xFF15284A.toInt(),
                primaryGlow = if (hasAurora) Color.argb(95, 52, 211, 153) else Color.argb(72, 56, 189, 248),
                secondaryGlow = Color.argb(60, 129, 140, 248),
                accent = if (hasAurora) COLOR_AURORA else COLOR_CYAN,
                glassTintTop = Color.argb(126, 22, 38, 70),
                glassTintBottom = Color.argb(96, 10, 20, 42),
                glassBorderStart = Color.argb(112, 226, 232, 240),
                glassBorderEnd = Color.argb(36, 148, 163, 184),
                drawStars = true,
                drawAurora = hasAurora
            )
        }
    }

    private fun drawTemplate(
        canvas: Canvas,
        city: CityLocation,
        report: MeruWeatherReport,
        units: WeatherUnits,
        terminologyMode: WeatherTerminologyMode,
        template: ShareCardTemplate
    ) {
        val width = template.width
        val height = template.height
        val palette = resolvePalette(report, template)

        drawAtmosphericBackdrop(canvas, width, height, palette)

        when (template) {
            ShareCardTemplate.STORY_9_16 -> drawStoryLayout(canvas, width, height, city, report, units, terminologyMode, palette)
            ShareCardTemplate.COMPACT_CARD -> drawCompactLayout(canvas, width, height, city, report, units, terminologyMode, palette)
            ShareCardTemplate.NIGHT_ASTRO -> drawNightAstroLayout(canvas, width, height, city, report, units, terminologyMode, palette)
        }
    }

    private fun drawAtmosphericBackdrop(
        canvas: Canvas,
        width: Int,
        height: Int,
        palette: AtmosphericPalette
    ) {
        val w = width.toFloat()
        val h = height.toFloat()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        // Base atmospheric gradient
        paint.shader = LinearGradient(
            0f, 0f, w * 0.6f, h,
            intArrayOf(palette.top, palette.mid, palette.bottom),
            floatArrayOf(0f, 0.52f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h, paint)

        // Primary & secondary ambient glow orbs
        paint.shader = RadialGradient(
            w * 0.82f, h * 0.16f, w * 0.52f,
            intArrayOf(palette.primaryGlow, Color.TRANSPARENT),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawCircle(w * 0.82f, h * 0.16f, w * 0.52f, paint)

        paint.shader = RadialGradient(
            w * 0.18f, h * 0.84f, w * 0.48f,
            intArrayOf(palette.secondaryGlow, Color.TRANSPARENT),
            null, Shader.TileMode.CLAMP
        )
        canvas.drawCircle(w * 0.18f, h * 0.84f, w * 0.48f, paint)
        paint.shader = null

        // Subtle Milky Way band for Night & Astro
        if (palette.drawMilkyWay) {
            canvas.withRotation(-28f, w * 0.5f, h * 0.45f) {
                paint.shader = LinearGradient(
                    w * 0.15f, h * 0.3f, w * 0.85f, h * 0.6f,
                    intArrayOf(
                        Color.TRANSPARENT,
                        Color.argb(28, 199, 210, 254),
                        Color.argb(40, 224, 242, 254),
                        Color.argb(24, 165, 180, 252),
                        Color.TRANSPARENT
                    ),
                    floatArrayOf(0f, 0.3f, 0.5f, 0.72f, 1f),
                    Shader.TileMode.CLAMP
                )
                drawRect(w * 0.15f, -h * 0.15f, w * 0.85f, h * 1.15f, paint)
                paint.shader = null
            }
        }

        // Aurora borealis luminous ribbons when Kp >= 5.0
        if (palette.drawAurora) {
            paint.shader = LinearGradient(
                0f, h * 0.08f, w, h * 0.38f,
                intArrayOf(
                    Color.TRANSPARENT,
                    Color.argb(68, 52, 211, 153),
                    Color.argb(56, 34, 211, 238),
                    Color.argb(42, 139, 92, 246),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.28f, 0.52f, 0.76f, 1f),
                Shader.TileMode.CLAMP
            )
            val auroraPath = Path().apply {
                moveTo(-40f, h * 0.28f)
                cubicTo(w * 0.22f, h * 0.06f, w * 0.56f, h * 0.36f, w + 40f, h * 0.14f)
                lineTo(w + 40f, h * 0.30f)
                cubicTo(w * 0.62f, h * 0.48f, w * 0.26f, h * 0.18f, -40f, h * 0.38f)
                close()
            }
            canvas.drawPath(auroraPath, paint)
            paint.shader = null
        }

        // Deterministic starfield for night/astro
        if (palette.drawStars) {
            var seed = 1337L
            val starCount = 110
            repeat(starCount) { idx ->
                seed = (seed * 6364136223846793005L + 1442695040888963407L)
                val sx = ((seed ushr 16) and 0xFFFF).toFloat() / 65535f * w
                seed = (seed * 6364136223846793005L + 1442695040888963407L)
                val sy = ((seed ushr 16) and 0xFFFF).toFloat() / 65535f * h * 0.78f
                val radius = if (idx % 11 == 0) 2.6f else if (idx % 4 == 0) 1.7f else 1.1f
                val alpha = if (idx % 11 == 0) 210 else if (idx % 4 == 0) 145 else 85
                paint.color = Color.argb(alpha, 241, 245, 249)
                canvas.drawCircle(sx, sy, radius, paint)
            }
        }

        // Fine angled rain streaks
        if (palette.drawRainStreaks) {
            paint.strokeWidth = 2f
            var seed = 4242L
            repeat(68) {
                seed = (seed * 1103515245L + 12345L)
                val rx = ((seed ushr 12) and 0xFFFF).toFloat() / 65535f * w
                seed = (seed * 1103515245L + 12345L)
                val ry = ((seed ushr 12) and 0xFFFF).toFloat() / 65535f * h
                val len = 34f + (it % 4) * 14f
                paint.color = Color.argb(26 + (it % 5) * 9, 186, 230, 253)
                canvas.drawLine(rx, ry, rx - len * 0.24f, ry + len, paint)
            }
        }

        // Subtle lightning flash glow for thunderstorms
        if (palette.drawLightning) {
            val boltPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 3.5f
                color = Color.argb(120, 224, 242, 254)
            }
            val bolt = Path().apply {
                moveTo(w * 0.76f, h * 0.04f)
                lineTo(w * 0.72f, h * 0.14f)
                lineTo(w * 0.77f, h * 0.15f)
                lineTo(w * 0.71f, h * 0.28f)
            }
            canvas.drawPath(bolt, boltPaint)
        }

        // Soft snow particles
        if (palette.drawSnowFlakes) {
            var seed = 8888L
            repeat(56) {
                seed = (seed * 1103515245L + 12345L)
                val fx = ((seed ushr 12) and 0xFFFF).toFloat() / 65535f * w
                seed = (seed * 1103515245L + 12345L)
                val fy = ((seed ushr 12) and 0xFFFF).toFloat() / 65535f * h
                val r = 2.2f + (it % 4) * 1.4f
                paint.color = Color.argb(42 + (it % 4) * 28, 241, 245, 249)
                canvas.drawCircle(fx, fy, r, paint)
            }
        }

        // Horizontal fog haze bands
        if (palette.drawFogBands) {
            repeat(5) { idx ->
                val bandY = h * (0.18f + idx * 0.16f)
                paint.shader = LinearGradient(
                    0f, bandY - 50f, 0f, bandY + 50f,
                    intArrayOf(Color.TRANSPARENT, Color.argb(28, 226, 232, 240), Color.TRANSPARENT),
                    null, Shader.TileMode.CLAMP
                )
                canvas.drawRect(0f, bandY - 50f, w, bandY + 50f, paint)
            }
            paint.shader = null
        }
    }

    private fun drawLiquidGlassPanel(
        canvas: Canvas,
        rect: RectF,
        cornerRadius: Float,
        palette: AtmosphericPalette,
        shadowAlpha: Int = 52
    ) {
        val shadowRect = RectF(rect.left, rect.top + 6f, rect.right, rect.bottom + 8f)
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(shadowAlpha, 0, 0, 0)
        }
        canvas.drawRoundRect(shadowRect, cornerRadius, cornerRadius, shadowPaint)

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                rect.left, rect.top, rect.right, rect.bottom,
                palette.glassTintTop, palette.glassTintBottom,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRoundRect(rect, cornerRadius, cornerRadius, fillPaint)

        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.4f
            shader = LinearGradient(
                rect.left, rect.top, rect.right, rect.bottom,
                palette.glassBorderStart, palette.glassBorderEnd,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRoundRect(rect, cornerRadius, cornerRadius, strokePaint)
    }

    private fun drawHeader(
        canvas: Canvas,
        width: Int,
        city: CityLocation,
        report: MeruWeatherReport,
        terminologyMode: WeatherTerminologyMode,
        palette: AtmosphericPalette,
        topY: Float,
        subtitleTag: String? = null
    ): Float {
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        val rect = RectF()

        val aqi = report.airQuality
        val aqiColorInt = when {
            !aqi.isAvailable -> COLOR_SLATE
            aqi.eaqi <= 20 -> COLOR_GREEN
            aqi.eaqi <= 40 -> COLOR_CYAN
            aqi.eaqi <= 60 -> COLOR_YELLOW
            aqi.eaqi <= 80 -> COLOR_ORANGE
            else -> COLOR_RED
        }
        val aqiText = if (aqi.isAvailable) {
            if (terminologyMode == WeatherTerminologyMode.EXPERT) {
                "EAQI ${aqi.eaqi} • ${aqi.localizedLevelName()}"
            } else {
                "Air ${aqi.localizedLevelName()} (${aqi.eaqi})"
            }
        } else {
            AppStrings.tr("Air N/D", "Air N/A")
        }

        textPaint.color = aqiColorInt
        textPaint.textSize = 24f
        textPaint.typeface = SANS_BOLD
        textPaint.textAlign = Paint.Align.LEFT
        val aqiTextW = textPaint.measureText(aqiText)
        val aqiPillLeft = (width - 116f - aqiTextW - 36f).coerceAtLeast(width * 0.48f)
        val aqiPillTop = topY - 4f
        val brandMaxWidth = (aqiPillLeft - 132f).coerceAtLeast(180f)

        val statusTag = subtitleTag ?: if (report.isFromCache) {
            AppStrings.tr("MÉTÉO MÉRU • HORS-LIGNE", "METEO MERU • CACHED")
        } else {
            AppStrings.tr("MÉTÉO MÉRU • DIRECT", "METEO MERU • LIVE")
        }
        textPaint.color = palette.accent
        textPaint.textSize = 34f
        drawEllipsizedText(canvas, statusTag, 116f, topY + 30f, brandMaxWidth, textPaint)

        textPaint.color = COLOR_SLATE
        textPaint.textSize = 27f
        textPaint.typeface = SANS_NORMAL
        drawEllipsizedText(
            canvas,
            "${report.activeSource.localizedDisplayName()} • ${WeatherFormatters.formatLocalizedClock(report.lastUpdated)}",
            116f,
            topY + 74f,
            width - 232f,
            textPaint
        )

        rect.set(aqiPillLeft, aqiPillTop, width - 116f, aqiPillTop + 46f)
        fillPaint.color = Color.argb(46, Color.red(aqiColorInt), Color.green(aqiColorInt), Color.blue(aqiColorInt))
        strokePaint.strokeWidth = 2f
        strokePaint.color = aqiColorInt
        canvas.drawRoundRect(rect, 18f, 18f, fillPaint)
        canvas.drawRoundRect(rect, 18f, 18f, strokePaint)
        textPaint.color = aqiColorInt
        textPaint.textSize = 23f
        textPaint.typeface = SANS_BOLD
        drawEllipsizedText(canvas, aqiText, aqiPillLeft + 18f, aqiPillTop + 31f, rect.width() - 32f, textPaint)

        // City name & department
        textPaint.color = Color.WHITE
        textPaint.textSize = 68f
        drawEllipsizedText(canvas, city.localizedDisplayName(), 116f, topY + 178f, width - 232f, textPaint)

        textPaint.color = COLOR_SLATE
        textPaint.textSize = 29f
        textPaint.typeface = SANS_NORMAL
        drawEllipsizedText(
            canvas,
            city.localizedDepartment().ifBlank { report.department },
            116f,
            topY + 224f,
            width - 232f,
            textPaint
        )
        return topY + 250f
    }

    private fun drawFooter(
        canvas: Canvas,
        width: Int,
        height: Int,
        report: MeruWeatherReport,
        extraTag: String? = null
    ) {
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_SLATE
            textSize = 25f
            typeface = SANS_NORMAL
        }
        val footerSource = if (report.activeSource == WeatherSource.AROME_HD) {
            "Météo-France / Open-Meteo"
        } else {
            "${report.activeSource.localizedShortName()} / Open-Meteo"
        }
        val suffix = if (extraTag.isNullOrBlank()) "" else " • $extraTag"
        drawEllipsizedText(
            canvas,
            AppStrings.tr(
                "Partagé depuis Météo Méru • $footerSource$suffix",
                "Shared from Meteo Meru • $footerSource$suffix"
            ),
            116f,
            height - 96f,
            width - 232f,
            textPaint
        )
    }

    private fun drawVigilanceBannerIfNeeded(
        canvas: Canvas,
        width: Int,
        report: MeruWeatherReport,
        topY: Float
    ): Float {
        if (report.generalVigilance == VigilanceLevel.VERT) return topY
        val badgeColor = when (report.generalVigilance) {
            VigilanceLevel.ROUGE -> COLOR_RED
            VigilanceLevel.ORANGE -> COLOR_ORANGE
            VigilanceLevel.JAUNE -> COLOR_YELLOW
            VigilanceLevel.VERT -> COLOR_GREEN
        }
        val rect = RectF(116f, topY, width - 116f, topY + 72f)
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(58, Color.red(badgeColor), Color.green(badgeColor), Color.blue(badgeColor))
        }
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.4f
            color = badgeColor
        }
        canvas.drawRoundRect(rect, 22f, 22f, fillPaint)
        canvas.drawRoundRect(rect, 22f, 22f, strokePaint)

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = badgeColor
            textSize = 30f
            typeface = SANS_BOLD
        }
        val alertSummary = report.alerts.firstOrNull()?.phenomenon ?: AppStrings.tr(
            "Vigilance ${report.generalVigilance.localizedLabel()}",
            "${report.generalVigilance.localizedLabel()} Warning"
        )
        drawEllipsizedText(canvas, "⚠ $alertSummary", 146f, topY + 46f, width - 292f, textPaint)
        return topY + 94f
    }

    private fun buildKpiTiles(
        report: MeruWeatherReport,
        units: WeatherUnits,
        terminologyMode: WeatherTerminologyMode
    ): List<Triple<String, String, String>> {
        val current = report.current
        return listOf(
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
    }

    private fun drawKpiGrid(
        canvas: Canvas,
        width: Int,
        gridTop: Float,
        tileH: Float,
        tileGap: Float,
        stats: List<Triple<String, String, String>>,
        palette: AtmosphericPalette
    ): Float {
        val tileW = (width - 232f - tileGap) / 2f
        val rect = RectF()
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        stats.forEachIndexed { idx, (label, value, sub) ->
            val col = idx % 2
            val row = idx / 2
            val left = 116f + col * (tileW + tileGap)
            val top = gridTop + row * (tileH + tileGap)
            rect.set(left, top, left + tileW, top + tileH)
            drawLiquidGlassPanel(canvas, rect, 28f, palette, shadowAlpha = 36)

            textPaint.color = palette.accent
            textPaint.textSize = 23f
            textPaint.typeface = SANS_BOLD
            canvas.drawText(label, left + 26f, top + 40f, textPaint)

            textPaint.color = Color.WHITE
            textPaint.textSize = 44f
            drawEllipsizedText(canvas, value, left + 26f, top + tileH * 0.62f, tileW - 52f, textPaint)

            textPaint.color = COLOR_SLATE
            textPaint.textSize = 24f
            textPaint.typeface = SANS_NORMAL
            drawEllipsizedText(canvas, sub, left + 26f, top + tileH - 22f, tileW - 52f, textPaint)
        }
        return gridTop + 2f * (tileH + tileGap)
    }

    private fun drawHourlyStrip(
        canvas: Canvas,
        width: Int,
        stripTop: Float,
        stripHeight: Float,
        report: MeruWeatherReport,
        units: WeatherUnits,
        palette: AtmosphericPalette
    ): Float {
        val upcoming6h = report.hourly.drop(1).take(6)
        if (upcoming6h.isEmpty()) return stripTop
        val stripLeft = 116f
        val stripWidth = (width - 116f) - stripLeft
        val rect = RectF(stripLeft, stripTop, width - 116f, stripTop + stripHeight)
        drawLiquidGlassPanel(canvas, rect, 28f, palette, shadowAlpha = 38)

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        textPaint.color = palette.accent
        textPaint.textSize = 22f
        textPaint.typeface = SANS_BOLD
        textPaint.textAlign = Paint.Align.LEFT
        canvas.drawText(
            AppStrings.tr("PROCHAINES 6 HEURES", "NEXT 6 HOURS"),
            stripLeft + 26f,
            stripTop + 36f,
            textPaint
        )

        val slotW = (stripWidth - 36f) / upcoming6h.size
        textPaint.textAlign = Paint.Align.CENTER
        upcoming6h.forEachIndexed { idx, slot ->
            val cx = stripLeft + 18f + slotW * (idx + 0.5f)
            textPaint.color = COLOR_SLATE
            textPaint.textSize = 24f
            textPaint.typeface = SANS_BOLD
            canvas.drawText(WeatherFormatters.formatLocalizedHour(slot.hourLabel), cx, stripTop + 76f, textPaint)

            textPaint.color = Color.WHITE
            textPaint.textSize = 36f
            canvas.drawText(
                WeatherFormatters.formatTemperature(slot.temperature, units.temperature, showUnitSymbol = false),
                cx,
                stripTop + 118f,
                textPaint
            )

            textPaint.textSize = 21f
            if (slot.precipitationProbability >= 15) {
                textPaint.color = palette.accent
                textPaint.typeface = SANS_BOLD
                canvas.drawText(
                    AppStrings.tr("${slot.precipitationProbability}% pl.", "${slot.precipitationProbability}% rain"),
                    cx,
                    stripTop + stripHeight - 20f,
                    textPaint
                )
            } else {
                textPaint.color = COLOR_SLATE_DARK
                textPaint.typeface = SANS_NORMAL
                canvas.drawText(AppStrings.tr("Sec", "Dry"), cx, stripTop + stripHeight - 20f, textPaint)
            }
        }
        return stripTop + stripHeight
    }

    private fun drawStoryLayout(
        canvas: Canvas,
        width: Int,
        height: Int,
        city: CityLocation,
        report: MeruWeatherReport,
        units: WeatherUnits,
        terminologyMode: WeatherTerminologyMode,
        palette: AtmosphericPalette
    ) {
        val current = report.current
        val today = report.daily.firstOrNull()
        val frameRect = RectF(64f, 64f, width - 64f, height - 64f)
        drawLiquidGlassPanel(canvas, frameRect, 54f, palette, shadowAlpha = 60)

        var cursorY = drawHeader(canvas, width, city, report, terminologyMode, palette, topY = 122f)
        cursorY += 72f

        // Hero Temperature (Story vertical scale)
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val tempLabel = WeatherFormatters.formatTemperature(current.temperature, units.temperature)
        textPaint.color = Color.WHITE
        textPaint.textSize = 228f
        textPaint.typeface = SANS_BOLD
        canvas.drawText(tempLabel, 110f, cursorY + 188f, textPaint)

        val condLabel = WeatherFormatters.getWeatherDescription(current.weatherCode, current.isDay)
        textPaint.color = COLOR_TEXT_LIGHT
        textPaint.textSize = 48f
        drawEllipsizedText(canvas, condLabel, 116f, cursorY + 266f, width - 232f, textPaint)

        val feelsStr = WeatherFormatters.formatTemperature(current.apparentTemperature, units.temperature)
        val minMaxLine = if (today != null) {
            "Min ${WeatherFormatters.formatTemperature(today.tempMin, units.temperature)}  •  Max ${WeatherFormatters.formatTemperature(today.tempMax, units.temperature)}  •  ${AppStrings.tr("Ressenti", "Feels like")} $feelsStr"
        } else {
            "${AppStrings.tr("Ressenti", "Feels like")} $feelsStr"
        }
        textPaint.color = COLOR_SLATE
        textPaint.textSize = 31f
        textPaint.typeface = SANS_NORMAL
        drawEllipsizedText(canvas, minMaxLine, 116f, cursorY + 322f, width - 232f, textPaint)

        cursorY += 366f
        cursorY = drawVigilanceBannerIfNeeded(canvas, width, report, cursorY)

        // 4 glass bubbles (2x2)
        val gridEnd = drawKpiGrid(
            canvas = canvas,
            width = width,
            gridTop = cursorY + 24f,
            tileH = 190f,
            tileGap = 24f,
            stats = buildKpiTiles(report, units, terminologyMode),
            palette = palette
        )

        // 6-hour forecast ribbon
        val stripEnd = drawHourlyStrip(
            canvas = canvas,
            width = width,
            stripTop = gridEnd + 24f,
            stripHeight = 176f,
            report = report,
            units = units,
            palette = palette
        )

        // Ephemeris glass pill (sunrise / sunset)
        if (today != null && stripEnd + 160f < height - 120f) {
            val sunRect = RectF(116f, stripEnd + 36f, width - 116f, stripEnd + 132f)
            drawLiquidGlassPanel(canvas, sunRect, 26f, palette, shadowAlpha = 32)
            textPaint.color = COLOR_TEXT_LIGHT
            textPaint.textSize = 30f
            textPaint.typeface = SANS_BOLD
            val sunText = AppStrings.tr(
                "☀ Lever ${WeatherFormatters.formatLocalizedClock(today.sunrise)}   •   ☾ Coucher ${WeatherFormatters.formatLocalizedClock(today.sunset)}",
                "☀ Sunrise ${WeatherFormatters.formatLocalizedClock(today.sunrise)}   •   ☾ Sunset ${WeatherFormatters.formatLocalizedClock(today.sunset)}"
            )
            drawEllipsizedText(canvas, sunText, 148f, stripEnd + 95f, sunRect.width() - 64f, textPaint)
        }

        drawFooter(canvas, width, height, report, extraTag = "Story 9:16")
    }

    private fun drawCompactLayout(
        canvas: Canvas,
        width: Int,
        height: Int,
        city: CityLocation,
        report: MeruWeatherReport,
        units: WeatherUnits,
        terminologyMode: WeatherTerminologyMode,
        palette: AtmosphericPalette
    ) {
        val current = report.current
        val today = report.daily.firstOrNull()
        val frameRect = RectF(56f, 56f, width - 56f, height - 56f)
        drawLiquidGlassPanel(canvas, frameRect, 48f, palette, shadowAlpha = 56)

        var cursorY = drawHeader(canvas, width, city, report, terminologyMode, palette, topY = 108f)

        // Balanced Hero temperature + min/max
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val tempLabel = WeatherFormatters.formatTemperature(current.temperature, units.temperature)
        textPaint.color = Color.WHITE
        textPaint.textSize = 168f
        textPaint.typeface = SANS_BOLD
        canvas.drawText(tempLabel, 110f, cursorY + 152f, textPaint)

        val condLabel = WeatherFormatters.getWeatherDescription(current.weatherCode, current.isDay)
        textPaint.color = COLOR_TEXT_LIGHT
        textPaint.textSize = 40f
        drawEllipsizedText(canvas, condLabel, 116f, cursorY + 216f, width - 232f, textPaint)

        val feelsStr = WeatherFormatters.formatTemperature(current.apparentTemperature, units.temperature)
        val minMaxLine = if (today != null) {
            "Min ${WeatherFormatters.formatTemperature(today.tempMin, units.temperature)}  •  Max ${WeatherFormatters.formatTemperature(today.tempMax, units.temperature)}  •  ${AppStrings.tr("Ressenti", "Feels like")} $feelsStr"
        } else {
            "${AppStrings.tr("Ressenti", "Feels like")} $feelsStr"
        }
        textPaint.color = COLOR_SLATE
        textPaint.textSize = 28f
        textPaint.typeface = SANS_NORMAL
        drawEllipsizedText(canvas, minMaxLine, 116f, cursorY + 264f, width - 232f, textPaint)

        cursorY += 296f
        cursorY = drawVigilanceBannerIfNeeded(canvas, width, report, cursorY)

        // 2x2 KPI Grid
        drawKpiGrid(
            canvas = canvas,
            width = width,
            gridTop = cursorY + 14f,
            tileH = 148f,
            tileGap = 20f,
            stats = buildKpiTiles(report, units, terminologyMode),
            palette = palette
        )

        drawFooter(canvas, width, height, report)
    }

    private fun drawNightAstroLayout(
        canvas: Canvas,
        width: Int,
        height: Int,
        city: CityLocation,
        report: MeruWeatherReport,
        units: WeatherUnits,
        terminologyMode: WeatherTerminologyMode,
        palette: AtmosphericPalette
    ) {
        val frameRect = RectF(58f, 58f, width - 58f, height - 58f)
        drawLiquidGlassPanel(canvas, frameRect, 52f, palette, shadowAlpha = 64)

        val headerTag = if (report.spaceWeather.kpIndex >= 5.0) {
            AppStrings.tr("MÉTÉO MÉRU • ASTRO & AURORES", "METEO MERU • ASTRO & AURORA")
        } else {
            AppStrings.tr("MÉTÉO MÉRU • NUIT & ASTRO", "METEO MERU • NIGHT & ASTRO")
        }
        val cursorY = drawHeader(
            canvas = canvas,
            width = width,
            city = city,
            report = report,
            terminologyMode = terminologyMode,
            palette = palette,
            topY = 112f,
            subtitleTag = headerTag
        )

        // Real lunar phase panel
        val moon: MoonPhaseInfo = MoonCalculator.calculateCurrentMoon()
        val moonPanel = RectF(116f, cursorY + 24f, width - 116f, cursorY + 296f)
        drawLiquidGlassPanel(canvas, moonPanel, 34f, palette, shadowAlpha = 44)

        val moonCx = moonPanel.left + 132f
        val moonCy = moonPanel.centerY()
        drawMoonDisc(canvas, moonCx, moonCy, 82f, moon)

        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        textPaint.color = palette.accent
        textPaint.textSize = 24f
        textPaint.typeface = SANS_BOLD
        canvas.drawText(AppStrings.tr("PHASE LUNAIRE", "MOON PHASE"), moonPanel.left + 250f, moonPanel.top + 66f, textPaint)

        textPaint.color = Color.WHITE
        textPaint.textSize = 46f
        drawEllipsizedText(canvas, moon.phaseName, moonPanel.left + 250f, moonPanel.top + 124f, moonPanel.width() - 280f, textPaint)

        textPaint.color = COLOR_TEXT_LIGHT
        textPaint.textSize = 30f
        textPaint.typeface = SANS_NORMAL
        val moonMeta = if (terminologyMode == WeatherTerminologyMode.EXPERT) {
            AppStrings.tr(
                "Illuminée à ${moon.illuminationPercent}% • Âge ${moon.lunarAgeDays} j",
                "${moon.illuminationPercent}% illuminated • Age ${moon.lunarAgeDays} d"
            )
        } else {
            AppStrings.tr(
                "Lune éclairée à ${moon.illuminationPercent}%",
                "Moon ${moon.illuminationPercent}% lit"
            )
        }
        drawEllipsizedText(canvas, moonMeta, moonPanel.left + 250f, moonPanel.top + 174f, moonPanel.width() - 280f, textPaint)

        textPaint.color = COLOR_SLATE
        textPaint.textSize = 24f
        drawEllipsizedText(canvas, moon.description, moonPanel.left + 250f, moonPanel.top + 220f, moonPanel.width() - 280f, textPaint)

        // Night sky quality & geomagnetic KPI cards
        val nightSlots = report.hourly.filter { !it.isDay }.take(6).ifEmpty { report.hourly.take(6) }
        val avgCloud = nightSlots.mapNotNull { it.cloudCoverPercent }.takeIf { it.isNotEmpty() }?.average()?.roundToInt()
            ?: if (report.current.weatherCode in 0..1) 12 else if (report.current.weatherCode in 2..3) 55 else 82
        val (skyRating, skyDetail) = formatNightSkyQualitySummary(avgCloud, moon.illuminationPercent, terminologyMode)

        val panelTop = moonPanel.bottom + 26f
        val skyRect = RectF(116f, panelTop, width - 116f, panelTop + 172f)
        drawLiquidGlassPanel(canvas, skyRect, 30f, palette, shadowAlpha = 38)

        textPaint.color = palette.accent
        textPaint.textSize = 24f
        textPaint.typeface = SANS_BOLD
        canvas.drawText(AppStrings.tr("QUALITÉ DU CIEL NOCTURNE", "NIGHT SKY QUALITY"), skyRect.left + 28f, skyRect.top + 46f, textPaint)

        textPaint.color = Color.WHITE
        textPaint.textSize = 46f
        drawEllipsizedText(canvas, skyRating, skyRect.left + 28f, skyRect.top + 102f, skyRect.width() - 56f, textPaint)

        textPaint.color = COLOR_SLATE
        textPaint.textSize = 27f
        textPaint.typeface = SANS_NORMAL
        drawEllipsizedText(canvas, skyDetail, skyRect.left + 28f, skyRect.top + 144f, skyRect.width() - 56f, textPaint)

        // Geomagnetic & Aurora panel
        val sw = report.spaceWeather
        val geoTop = skyRect.bottom + 26f
        val geoRect = RectF(116f, geoTop, width - 116f, geoTop + 186f)
        drawLiquidGlassPanel(canvas, geoRect, 30f, palette, shadowAlpha = 38)

        textPaint.color = if (sw.kpIndex >= 5.0) COLOR_AURORA else palette.accent
        textPaint.textSize = 24f
        textPaint.typeface = SANS_BOLD
        canvas.drawText(AppStrings.tr("ACTIVITÉ GÉOMAGNÉTIQUE & AURORES", "GEOMAGNETIC & AURORA ACTIVITY"), geoRect.left + 28f, geoRect.top + 46f, textPaint)

        val kpStr = if (sw.isLiveData || sw.kpIndex > 0.0) {
            String.format(AppStrings.locale, "Kp %.1f", sw.kpIndex)
        } else {
            AppStrings.tr("Kp N/D", "Kp N/A")
        }
        val geoHeadline = if (sw.kpIndex >= 5.0) {
            "$kpStr • ${AppStrings.tr("Aurore possible !", "Aurora possible!")}"
        } else {
            "$kpStr • ${sw.localizedGeomagStatus()}"
        }
        textPaint.color = if (sw.kpIndex >= 5.0) COLOR_AURORA else Color.WHITE
        textPaint.textSize = 42f
        drawEllipsizedText(canvas, geoHeadline, geoRect.left + 28f, geoRect.top + 104f, geoRect.width() - 56f, textPaint)

        val geoSub = if (sw.solarWindSpeedKms > 0) {
            AppStrings.tr(
                "Vent solaire ${sw.solarWindSpeedKms} km/s • Source ${sw.sourceLabel}",
                "Solar wind ${sw.solarWindSpeedKms} km/s • Source ${sw.sourceLabel}"
            )
        } else {
            AppStrings.tr("Source ${sw.sourceLabel}", "Source ${sw.sourceLabel}")
        }
        textPaint.color = COLOR_SLATE
        textPaint.textSize = 26f
        textPaint.typeface = SANS_NORMAL
        drawEllipsizedText(canvas, geoSub, geoRect.left + 28f, geoRect.top + 150f, geoRect.width() - 56f, textPaint)

        // Night time slot strip
        if (nightSlots.isNotEmpty()) {
            val slotList = nightSlots.take(5)
            val stripTop = geoRect.bottom + 26f
            val stripRect = RectF(116f, stripTop, width - 116f, stripTop + 178f)
            drawLiquidGlassPanel(canvas, stripRect, 30f, palette, shadowAlpha = 36)

            textPaint.color = palette.accent
            textPaint.textSize = 22f
            textPaint.typeface = SANS_BOLD
            textPaint.textAlign = Paint.Align.LEFT
            canvas.drawText(AppStrings.tr("CRÉNEAUX DE LA NUIT", "TONIGHT'S WINDOW"), stripRect.left + 28f, stripRect.top + 38f, textPaint)

            val slotW = (stripRect.width() - 40f) / slotList.size
            textPaint.textAlign = Paint.Align.CENTER
            slotList.forEachIndexed { idx, slot ->
                val cx = stripRect.left + 20f + slotW * (idx + 0.5f)
                textPaint.color = COLOR_SLATE
                textPaint.textSize = 24f
                textPaint.typeface = SANS_BOLD
                canvas.drawText(WeatherFormatters.formatLocalizedHour(slot.hourLabel), cx, stripRect.top + 78f, textPaint)

                textPaint.color = Color.WHITE
                textPaint.textSize = 36f
                canvas.drawText(
                    WeatherFormatters.formatTemperature(slot.temperature, units.temperature, showUnitSymbol = false),
                    cx,
                    stripRect.top + 122f,
                    textPaint
                )

                val cc = slot.cloudCoverPercent
                textPaint.textSize = 20f
                textPaint.color = if (cc != null && cc <= 30) COLOR_AURORA else COLOR_SLATE_DARK
                textPaint.typeface = SANS_NORMAL
                val cloudTxt = if (cc != null) "$cc% nuag." else "${slot.precipitationProbability}%"
                canvas.drawText(
                    if (AppStrings.isEn && cc != null) "$cc% clouds" else cloudTxt,
                    cx,
                    stripRect.top + 154f,
                    textPaint
                )
            }
            textPaint.textAlign = Paint.Align.LEFT
        }

        drawFooter(canvas, width, height, report, extraTag = AppStrings.tr("Nuit & Astro", "Night & Astro"))
    }

    private fun drawMoonDisc(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        radius: Float,
        moon: MoonPhaseInfo
    ) {
        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                cx, cy, radius * 1.48f,
                intArrayOf(Color.argb(66, 226, 232, 240), Color.TRANSPARENT),
                null, Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(cx, cy, radius * 1.48f, glowPaint)

        // Dark side of the Moon
        val darkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF0F172A.toInt() }
        canvas.drawCircle(cx, cy, radius, darkPaint)

        // Lit side using phaseFraction (0 = New, 0.25 = First Quarter, 0.5 = Full, 0.75 = Last Quarter)
        val litPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                cx - radius * 0.25f, cy - radius * 0.25f, radius * 1.25f,
                intArrayOf(0xFFF8FAFC.toInt(), 0xFFCBD5E1.toInt()),
                null, Shader.TileMode.CLAMP
            )
        }

        val p = moon.phaseFraction.coerceIn(0f, 1f)
        val path = Path()
        val rect = RectF(cx - radius, cy - radius, cx + radius, cy + radius)
        val cosAngle = cos(p * 2.0 * Math.PI).toFloat()
        val ellipseHalfW = (radius * kotlin.math.abs(cosAngle)).coerceAtLeast(0.5f)
        val ellipseRect = RectF(cx - ellipseHalfW, cy - radius, cx + ellipseHalfW, cy + radius)

        if (p < 0.02f || p > 0.98f) {
            // New Moon: leave dark
        } else if (p in 0.48f..0.52f) {
            canvas.drawCircle(cx, cy, radius, litPaint)
        } else if (p < 0.5f) {
            // Waxing: right semicircle lit
            path.arcTo(rect, -90f, 180f, true)
            if (p < 0.25f) {
                // Crescent: subtract inner ellipse
                path.arcTo(ellipseRect, 90f, -180f, false)
            } else {
                // Gibbous: add inner ellipse
                path.arcTo(ellipseRect, 90f, 180f, false)
            }
            path.close()
            canvas.drawPath(path, litPaint)
        } else {
            // Waning: left semicircle lit
            path.arcTo(rect, 90f, 180f, true)
            if (p < 0.75f) {
                // Gibbous: add inner ellipse
                path.arcTo(ellipseRect, -90f, 180f, false)
            } else {
                // Crescent: subtract inner ellipse
                path.arcTo(ellipseRect, -90f, -180f, false)
            }
            path.close()
            canvas.drawPath(path, litPaint)
        }

        // Subtle rim border
        val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f
            color = Color.argb(120, 226, 232, 240)
        }
        canvas.drawCircle(cx, cy, radius, rimPaint)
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
