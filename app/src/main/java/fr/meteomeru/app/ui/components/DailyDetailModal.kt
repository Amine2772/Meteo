package fr.meteomeru.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.WbTwilight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.meteomeru.app.data.api.ClimateArchiveService
import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.data.model.DailyForecast
import fr.meteomeru.app.data.model.HourlyForecast
import fr.meteomeru.app.ui.theme.LocalExtendedColors
import fr.meteomeru.app.ui.theme.LocalWeatherUnits
import fr.meteomeru.app.ui.theme.isExpertTerminology
import fr.meteomeru.app.ui.theme.readableOnSurface
import fr.meteomeru.app.ui.util.IosLiquidModal
import fr.meteomeru.app.ui.util.WeatherFormatters
import fr.meteomeru.app.ui.util.liquidGlassCard
import fr.meteomeru.app.util.AppStrings
import fr.meteomeru.app.util.isEnglish
import fr.meteomeru.app.util.tr
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

data class SeasonalDeviationInfo(
    val deltaC: Double,
    val normalMeanC: Double,
    val dayMeanC: Double
)

data class DaylightDuration(
    val totalMinutes: Int,
    val hours: Int,
    val minutes: Int,
    val isPolar: Boolean
)

data class RainPeakInfo(
    val hourLabel: String,
    val probabilityPercent: Int,
    val precipMm: Double
)

object DailyDetailHelpers {

    private val MONTH_TOKEN_MAP = mapOf(
        "janv" to 0, "janvier" to 0, "jan" to 0, "january" to 0,
        "fevr" to 1, "fevrier" to 1, "fev" to 1, "feb" to 1, "february" to 1,
        "mars" to 2, "mar" to 2, "march" to 2,
        "avr" to 3, "avril" to 3, "apr" to 3, "april" to 3,
        "mai" to 4, "may" to 4,
        "juin" to 5, "jun" to 5, "june" to 5,
        "juil" to 6, "juillet" to 6, "jul" to 6, "july" to 6,
        "aout" to 7, "aug" to 7, "august" to 7,
        "sept" to 8, "septembre" to 8, "sep" to 8, "september" to 8,
        "oct" to 9, "octobre" to 9, "october" to 9,
        "nov" to 10, "novembre" to 10, "november" to 10,
        "dec" to 11, "decembre" to 11, "december" to 11
    )

    private val ISO_DATE_REGEX = Regex("""(?<!\d)(\d{4})-(\d{1,2})-(\d{1,2})(?!\d)""")
    private val SLASH_DATE_REGEX = Regex("""(?<!\d)(\d{1,2})/(\d{1,2})(?!\d)""")
    private val DAY_MONTH_REGEX = Regex("""(?<!\d)(\d{1,2})(?:er|st|nd|rd|th)?\s+([a-zA-Z]+)""")
    private val MONTH_DAY_REGEX = Regex("""([a-zA-Z]+)\s+(\d{1,2})(?:st|nd|rd|th)?(?!\d)""")

    private fun normalizeAsciiLower(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input.lowercase(Locale.ROOT)) {
            when (ch) {
                'é', 'è', 'ê', 'ë' -> sb.append('e')
                'à', 'â', 'ä' -> sb.append('a')
                'î', 'ï' -> sb.append('i')
                'ô', 'ö' -> sb.append('o')
                'ù', 'û', 'ü' -> sb.append('u')
                'ç' -> sb.append('c')
                '.', ',' -> sb.append(' ')
                else -> sb.append(ch)
            }
        }
        return sb.toString().trim()
    }

    /**
     * Resolves (monthZeroBased, dayOfMonth) for a [DailyForecast] using its [dateLabel]
     * when parseable, falling back cleanly to `nowMillis + dayIndex days` in [timezoneId].
     */
    fun resolveMonthAndDay(
        dateLabel: String,
        dayIndex: Int,
        timezoneId: String = "Europe/Paris",
        nowMillis: Long = System.currentTimeMillis()
    ): Pair<Int, Int> {
        val normalized = normalizeAsciiLower(dateLabel)

        ISO_DATE_REGEX.findAll(normalized).forEach { m ->
            val month = m.groupValues[2].toIntOrNull()
            val day = m.groupValues[3].toIntOrNull()
            if (month != null && day != null && month in 1..12 && day in 1..31) {
                return (month - 1) to day
            }
        }

        SLASH_DATE_REGEX.findAll(normalized).forEach { m ->
            val day = m.groupValues[1].toIntOrNull()
            val month = m.groupValues[2].toIntOrNull()
            if (month != null && day != null && month in 1..12 && day in 1..31) {
                return (month - 1) to day
            }
        }

        DAY_MONTH_REGEX.findAll(normalized).forEach { m ->
            val day = m.groupValues[1].toIntOrNull()
            val monthIdx = MONTH_TOKEN_MAP[m.groupValues[2]]
            if (monthIdx != null && day != null && day in 1..31) {
                return monthIdx to day
            }
        }

        MONTH_DAY_REGEX.findAll(normalized).forEach { m ->
            val monthIdx = MONTH_TOKEN_MAP[m.groupValues[1]]
            val day = m.groupValues[2].toIntOrNull()
            if (monthIdx != null && day != null && day in 1..31) {
                return monthIdx to day
            }
        }

        val requestedTz = timezoneId.trim().ifBlank { "Europe/Paris" }
        val resolvedTz = TimeZone.getTimeZone(requestedTz)
        val tz = if (
            resolvedTz.id == "GMT" &&
            !requestedTz.equals("GMT", ignoreCase = true) &&
            !requestedTz.equals("UTC", ignoreCase = true) &&
            !requestedTz.startsWith("GMT", ignoreCase = true) &&
            !requestedTz.startsWith("UTC", ignoreCase = true)
        ) {
            TimeZone.getTimeZone("Europe/Paris")
        } else {
            resolvedTz
        }
        val cal = Calendar.getInstance(tz).apply {
            timeInMillis = nowMillis
            add(Calendar.DAY_OF_YEAR, dayIndex.coerceAtLeast(0))
        }
        return cal.get(Calendar.MONTH) to cal.get(Calendar.DAY_OF_MONTH)
    }

    /**
     * Computes deviation (°C) of the forecast day mean `(tempMin + tempMax) / 2` from the
     * linearly interpolated 1991–2020 Météo-France seasonal normal.
     * Returns `null` when [city] is null or outside the valid climate zone.
     */
    fun computeSeasonalDeviation(
        forecast: DailyForecast,
        city: CityLocation?,
        dayIndex: Int,
        timezoneId: String = "Europe/Paris",
        nowMillis: Long = System.currentTimeMillis()
    ): SeasonalDeviationInfo? {
        if (city == null || !ClimateArchiveService.isOiseOrBassinParisien(city)) return null
        if (!forecast.tempMin.isFinite() || !forecast.tempMax.isFinite()) return null
        val (monthZeroBased, dayOfMonth) = resolveMonthAndDay(
            dateLabel = forecast.dateLabel,
            dayIndex = dayIndex,
            timezoneId = timezoneId,
            nowMillis = nowMillis
        )
        val normalMean = ClimateArchiveService.computeDailyNormalMeanTemp(city, monthZeroBased, dayOfMonth)
        if (!normalMean.isFinite()) return null
        val dayMean = (forecast.tempMin + forecast.tempMax) / 2.0
        if (!dayMean.isFinite()) return null
        val delta = ((dayMean - normalMean) * 10.0).roundToInt() / 10.0
        return SeasonalDeviationInfo(
            deltaC = delta,
            normalMeanC = normalMean,
            dayMeanC = ((dayMean) * 10.0).roundToInt() / 10.0
        )
    }

    /**
     * Computes daylight duration between [sunrise] and [sunset] clock strings (e.g. "08:30", "17:15").
     */
    fun computeDaylightDuration(sunrise: String, sunset: String): DaylightDuration? {
        val srMin = WeatherFormatters.parseClockMinutes(sunrise) ?: return null
        val ssMin = WeatherFormatters.parseClockMinutes(sunset) ?: return null
        if (srMin == ssMin) {
            return DaylightDuration(totalMinutes = 0, hours = 0, minutes = 0, isPolar = true)
        }
        val span = if (ssMin > srMin) ssMin - srMin else (24 * 60 - srMin) + ssMin
        return DaylightDuration(
            totalMinutes = span,
            hours = span / 60,
            minutes = span % 60,
            isPolar = false
        )
    }

    fun formatDaylightDuration(duration: DaylightDuration, isEn: Boolean): String {
        if (duration.isPolar) {
            return if (isEn) "Polar day / night" else "Jour / nuit polaire"
        }
        val mm = String.format(Locale.ROOT, "%02d", duration.minutes)
        return if (isEn) "${duration.hours}h ${mm}m" else "${duration.hours}h $mm"
    }

    /**
     * Finds the peak rain hour from an hourly breakdown list, or `null` if the day is dry.
     */
    fun findRainPeak(hourly: List<HourlyForecast>): RainPeakInfo? {
        if (hourly.isEmpty()) return null
        val peak = hourly.maxWithOrNull(
            compareBy<HourlyForecast> {
                if (it.precipitationAmount.isFinite()) it.precipitationAmount else Double.NEGATIVE_INFINITY
            }.thenBy { it.precipitationProbability }
        ) ?: return null
        val safePrecip = if (peak.precipitationAmount.isFinite()) peak.precipitationAmount else 0.0
        if (safePrecip <= 0.0 && peak.precipitationProbability < 20) return null
        return RainPeakInfo(
            hourLabel = peak.hourLabel,
            probabilityPercent = peak.precipitationProbability,
            precipMm = safePrecip
        )
    }

    fun uvLevelLabel(uvMax: Double, isExpert: Boolean, isEn: Boolean): String {
        if (!uvMax.isFinite()) return if (isEn) "Unavailable" else "Indisponible"
        return when {
            uvMax < 3.0 -> if (isEn) "Low" else "Faible"
            uvMax < 6.0 -> if (isEn) "Moderate" else "Modéré"
            uvMax < 8.0 -> if (isEn) "High" else "Élevé"
            uvMax < 11.0 -> if (isEn) "Very high" else "Très élevé"
            else -> if (isEn) {
                if (isExpert) "Extreme (11+)" else "Extreme"
            } else {
                if (isExpert) "Extrême (11+)" else "Extrême"
            }
        }
    }
}

@Composable
fun DailyDetailModal(
    forecast: DailyForecast,
    dayIndex: Int,
    city: CityLocation? = null,
    timezoneId: String = "Europe/Paris",
    onDismiss: () -> Unit,
    onPreviewDayIn3D: ((DailyForecast, Int) -> Unit)? = null
) {
    val ext = LocalExtendedColors.current
    val units = LocalWeatherUnits.current
    val isEn = isEnglish()
    val isExpert = isExpertTerminology()

    val dayTitle = if (dayIndex == 0) tr("Aujourd'hui", "Today") else forecast.dayOfWeek
    val weatherDesc = remember(forecast.weatherCode, isEn) {
        WeatherFormatters.getWeatherDescription(forecast.weatherCode, isDay = true)
    }
    val seasonalDeviation = remember(forecast.tempMin, forecast.tempMax, forecast.dateLabel, city?.id, dayIndex, timezoneId) {
        DailyDetailHelpers.computeSeasonalDeviation(
            forecast = forecast,
            city = city,
            dayIndex = dayIndex,
            timezoneId = timezoneId
        )
    }
    val daylightDuration = remember(forecast.sunrise, forecast.sunset) {
        DailyDetailHelpers.computeDaylightDuration(forecast.sunrise, forecast.sunset)
    }
    val rainPeak = remember(forecast.hourlyBreakdown) {
        DailyDetailHelpers.findRainPeak(forecast.hourlyBreakdown)
    }

    val containerColor = if (ext.isDark) Color(0xFF0F172A).copy(alpha = 0.96f) else Color(0xFFF8FAFC).copy(alpha = 0.97f)
    val closeCd = tr("Fermer la fiche du jour", "Close daily details")
    val preview3dCd = tr("Aperçu ambiance 3D de ce jour", "Preview this day in 3D")

    IosLiquidModal(
        onDismissRequest = onDismiss,
        dismissOnBackPress = true,
        dismissOnClickOutside = true
    ) { requestDismiss ->
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .widthIn(max = 520.dp)
                .systemBarsPadding()
                .displayCutoutPadding()
                .imePadding()
                .padding(vertical = 12.dp)
                .liquidGlassCard(
                    backgroundColor = containerColor,
                    borderColor = ext.cardBorder,
                    isDark = ext.isDark,
                    cornerRadius = 22.dp
                )
                .testTag("daily_detail_modal"),
            shape = RoundedCornerShape(22.dp),
            color = Color.Transparent,
            contentColor = ext.textPrimary
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Header: Day name, date, reliability, close button (>= 48 dp)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = dayTitle,
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 20.sp
                            ),
                            color = ext.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = forecast.dateLabel,
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                                color = ext.textSecondary
                            )
                            val relColor = when {
                                forecast.reliabilityPercent >= 85 -> Color(0xFF10B981)
                                forecast.reliabilityPercent >= 75 -> ext.accentCyan
                                else -> ext.accentAmber
                            }.readableOnSurface(ext.isDark)
                            val relLabel = if (isExpert) {
                                "${forecast.modelName} • ${forecast.reliabilityPercent}%"
                            } else {
                                tr("Fiabilité ${forecast.reliabilityPercent}%", "Confidence ${forecast.reliabilityPercent}%")
                            }
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(relColor.copy(alpha = 0.14f))
                                    .border(0.5.dp, relColor.copy(alpha = 0.35f), RoundedCornerShape(6.dp))
                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Verified,
                                    contentDescription = null,
                                    tint = relColor,
                                    modifier = Modifier.size(11.dp)
                                )
                                Spacer(modifier = Modifier.width(3.dp))
                                Text(
                                    text = relLabel,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = relColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    IconButton(
                        onClick = requestDismiss,
                        modifier = Modifier
                            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                            .clip(CircleShape)
                            .background(ext.pillBackground)
                            .semantics {
                                role = Role.Button
                                contentDescription = closeCd
                            }
                            .testTag("daily_detail_close")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = closeCd,
                            tint = ext.textPrimary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                // Hero row: Weather icon, description, min/max in user units
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(ext.subtleSurface)
                        .border(1.dp, ext.cardBorder, RoundedCornerShape(16.dp))
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    ModernWeatherIcon(
                        weatherCode = forecast.weatherCode,
                        isDay = true,
                        size = 46.dp,
                        animated = true
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = weatherDesc,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.sp
                            ),
                            color = ext.textPrimary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        val minStr = WeatherFormatters.formatTemperature(forecast.tempMin, units.temperature)
                        val maxStr = WeatherFormatters.formatTemperature(forecast.tempMax, units.temperature)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = tr("Max $maxStr", "High $maxStr"),
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp
                                ),
                                color = ext.accentAmber.readableOnSurface(ext.isDark)
                            )
                            Text(
                                text = tr("Min $minStr", "Low $minStr"),
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp
                                ),
                                color = ext.accentCyan.readableOnSurface(ext.isDark)
                            )
                        }
                    }
                }

                // Seasonal Deviation pill (1991–2020 normal)
                if (seasonalDeviation != null) {
                    val deltaStr = WeatherFormatters.formatTemperatureDelta(seasonalDeviation.deltaC, units.temperature)
                    val normalStr = WeatherFormatters.formatTemperature(seasonalDeviation.normalMeanC, units.temperature)
                    val devColor = when {
                        seasonalDeviation.deltaC >= 0.8 -> ext.accentAmber
                        seasonalDeviation.deltaC <= -0.8 -> ext.accentCyan
                        else -> ext.textSecondary
                    }.readableOnSurface(ext.isDark)
                    val devText = if (isExpert) {
                        AppStrings.tr(
                            "$deltaStr vs normale 1991–2020 ($normalStr)",
                            "$deltaStr vs 1991–2020 normal ($normalStr)"
                        )
                    } else {
                        AppStrings.tr(
                            "$deltaStr vs normale de saison",
                            "$deltaStr vs seasonal normal"
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(devColor.copy(alpha = 0.13f))
                            .border(0.75.dp, devColor.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                            .testTag("daily_detail_seasonal_deviation"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Thermostat,
                            contentDescription = null,
                            tint = devColor,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = devText,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp
                            ),
                            color = devColor
                        )
                    }
                }

                // Thermal curve: Hourly Bézier (with scrubbing + rain bars) OR 3-period fallback
                if (forecast.hourlyBreakdown.size >= 4) {
                    DailyDetailHourlyCurveCard(hourly = forecast.hourlyBreakdown)
                } else {
                    DailyDetailThreeSlotCurveCard(forecast = forecast)
                }

                // Compact Frosted Cards: Rain / Wind / UV
                val rainTint = if (ext.isDark) Color(0xFF38BDF8) else Color(0xFF0284C7)
                val precStr = if (forecast.precipitationSum.isFinite()) {
                    String.format(AppStrings.locale, "%.1f mm", forecast.precipitationSum)
                } else {
                    "--"
                }
                val rainSub = if (rainPeak != null) {
                    val peakHour = WeatherFormatters.formatLocalizedHour(rainPeak.hourLabel, isEn)
                    AppStrings.tr("Pic $peakHour • ${forecast.precipitationProbability}%", "Peak $peakHour • ${forecast.precipitationProbability}%")
                } else {
                    "${forecast.precipitationProbability}%"
                }
                val windStr = WeatherFormatters.formatWindSpeed(forecast.windSpeedMax, units.windSpeed)
                val gustsStr = WeatherFormatters.formatWindSpeed(forecast.windGustsMax, units.windSpeed)
                val windTint = if (forecast.windGustsMax.isFinite() && forecast.windGustsMax >= 60.0) {
                    ext.accentAmber.readableOnSurface(ext.isDark)
                } else {
                    ext.textSecondary
                }
                val uvAvailable = forecast.isUvMaxAvailable && forecast.uvIndexMax.isFinite()
                val uvValue = if (uvAvailable) {
                    String.format(AppStrings.locale, "%.1f", forecast.uvIndexMax)
                } else {
                    AppStrings.tr("N/D", "N/A")
                }
                val uvSub = if (uvAvailable) {
                    DailyDetailHelpers.uvLevelLabel(forecast.uvIndexMax, isExpert, isEn)
                } else {
                    tr("Non fourni", "Unavailable")
                }
                val uvTint = if (uvAvailable && forecast.uvIndexMax >= 6.0) {
                    ext.accentAmber.readableOnSurface(ext.isDark)
                } else {
                    ext.accentCyan.readableOnSurface(ext.isDark)
                }

                if (LocalDensity.current.fontScale >= 1.3f) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DetailMetricTile(
                            icon = Icons.Rounded.WaterDrop,
                            iconTint = rainTint,
                            title = tr("Pluie", "Rain"),
                            value = precStr,
                            subtitle = rainSub,
                            modifier = Modifier.fillMaxWidth()
                        )
                        DetailMetricTile(
                            icon = Icons.Rounded.Air,
                            iconTint = windTint,
                            title = tr("Vent max", "Max wind"),
                            value = windStr,
                            subtitle = AppStrings.tr("Raf. $gustsStr", "Gust $gustsStr"),
                            modifier = Modifier.fillMaxWidth()
                        )
                        DetailMetricTile(
                            icon = Icons.Rounded.WbSunny,
                            iconTint = uvTint,
                            title = tr("UV max", "Peak UV"),
                            value = uvValue,
                            subtitle = uvSub,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DetailMetricTile(
                            icon = Icons.Rounded.WaterDrop,
                            iconTint = rainTint,
                            title = tr("Pluie", "Rain"),
                            value = precStr,
                            subtitle = rainSub,
                            modifier = Modifier.weight(1f)
                        )
                        DetailMetricTile(
                            icon = Icons.Rounded.Air,
                            iconTint = windTint,
                            title = tr("Vent max", "Max wind"),
                            value = windStr,
                            subtitle = AppStrings.tr("Raf. $gustsStr", "Gust $gustsStr"),
                            modifier = Modifier.weight(1f)
                        )
                        DetailMetricTile(
                            icon = Icons.Rounded.WbSunny,
                            iconTint = uvTint,
                            title = tr("UV max", "Peak UV"),
                            value = uvValue,
                            subtitle = uvSub,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // Solar ephemeris + mini solar arc
                if (forecast.sunrise.isNotBlank() && forecast.sunset.isNotBlank()) {
                    DailyDetailSolarCard(
                        sunrise = forecast.sunrise,
                        sunset = forecast.sunset,
                        duration = daylightDuration
                    )
                }

                // Direct 3D Time-Travel CTA
                if (onPreviewDayIn3D != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(
                                Brush.horizontalGradient(
                                    listOf(
                                        ext.accentCyan.copy(alpha = if (ext.isDark) 0.28f else 0.18f),
                                        ext.accentAmber.copy(alpha = if (ext.isDark) 0.24f else 0.16f)
                                    )
                                )
                            )
                            .border(
                                width = 1.dp,
                                color = ext.accentCyan.copy(alpha = 0.50f),
                                shape = RoundedCornerShape(14.dp)
                            )
                            .semantics {
                                role = Role.Button
                                contentDescription = preview3dCd
                            }
                            .clickable {
                                onPreviewDayIn3D(forecast, dayIndex)
                                requestDismiss()
                            }
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                            .testTag("daily_detail_preview_3d"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ViewInAr,
                            contentDescription = null,
                            tint = ext.textPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = tr("Ambiance 3D de ce jour", "Preview in 3D"),
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.5.sp
                            ),
                            color = ext.textPrimary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DailyDetailHourlyCurveCard(hourly: List<HourlyForecast>) {
    val ext = LocalExtendedColors.current
    val units = LocalWeatherUnits.current
    val isEn = isEnglish()
    var selectedIdx by remember(hourly) { mutableStateOf<Int?>(null) }

    val curveColor = ext.accentAmber
    val rainTint = if (ext.isDark) Color(0xFF38BDF8) else Color(0xFF0284C7)
    val selected = selectedIdx?.let { hourly.getOrNull(it) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(ext.subtleSurface)
            .border(1.dp, ext.cardBorder, RoundedCornerShape(16.dp))
            .padding(12.dp)
            .testTag("daily_detail_hourly_curve"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = tr("Courbe horaire", "Hourly curve"),
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = ext.textPrimary
            )
            if (selected != null) {
                val hStr = WeatherFormatters.formatLocalizedHour(selected.hourLabel, isEn)
                val tStr = WeatherFormatters.formatTemperature(selected.temperature, units.temperature)
                Text(
                    text = "$hStr • $tStr • ${selected.precipitationProbability}%",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.5.sp
                    ),
                    color = ext.accentCyan.readableOnSurface(ext.isDark)
                )
            } else {
                Text(
                    text = tr("Glissez pour inspecter", "Touch or drag to inspect"),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                    color = ext.textTertiary
                )
            }
        }

        val curvePath = remember { Path() }
        val fillPath = remember { Path() }
        val (minT, span) = remember(hourly) {
            var mn = Double.POSITIVE_INFINITY
            var mx = Double.NEGATIVE_INFINITY
            for (h in hourly) {
                if (!h.temperature.isFinite()) continue
                if (h.temperature < mn) mn = h.temperature
                if (h.temperature > mx) mx = h.temperature
            }
            if (!mn.isFinite() || !mx.isFinite()) 0.0 to 20.0
            else mn to (mx - mn).coerceAtLeast(1.0)
        }
        val latestSelectedIdx by androidx.compose.runtime.rememberUpdatedState(selectedIdx)
        val cursorColor = ext.accentCyan.copy(alpha = 0.55f)

        Spacer(
            modifier = Modifier
                .fillMaxWidth()
                .height(104.dp)
                .pointerInput(hourly.size) {
                    detectTapGestures { offset ->
                        if (!offset.x.isFinite() || hourly.isEmpty() || size.width <= 0) return@detectTapGestures
                        val ratio = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                        selectedIdx = (ratio * (hourly.size - 1)).roundToInt().coerceIn(0, hourly.lastIndex)
                    }
                }
                .pointerInput(hourly.size) {
                    detectHorizontalDragGestures(
                        onHorizontalDrag = { change, _ ->
                            if (!change.position.x.isFinite() || hourly.isEmpty() || size.width <= 0) return@detectHorizontalDragGestures
                            val ratio = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                            selectedIdx = (ratio * (hourly.size - 1)).roundToInt().coerceIn(0, hourly.lastIndex)
                        }
                    )
                }
                .drawWithCache {
                    val padX = 10.dp.toPx()
                    val padTop = 10.dp.toPx()
                    val padBottom = 10.dp.toPx()
                    val plotW = (size.width - padX * 2f).coerceAtLeast(1f)
                    val plotH = (size.height - padTop - padBottom).coerceAtLeast(1f)
                    val stepX = if (hourly.size > 1) plotW / (hourly.size - 1) else 0f
                    val barW = (stepX * 0.45f).coerceIn(2.dp.toPx(), 7.dp.toPx())
                    val barCorner = CornerRadius(2.dp.toPx())
                    val rainBarColor = rainTint.copy(alpha = 0.28f)
                    val baselineY = size.height - padBottom

                    fun safeNormY(temp: Double): Float {
                        if (!temp.isFinite()) return 0.5f
                        val raw = ((temp - minT) / span).toFloat()
                        return if (raw.isFinite()) raw.coerceIn(0f, 1f) else 0.5f
                    }

                    curvePath.rewind()
                    fillPath.rewind()
                    for (idx in hourly.indices) {
                        val h = hourly[idx]
                        val x = padX + idx * stepX
                        val normY = safeNormY(h.temperature)
                        val y = padTop + plotH * (1f - normY)
                        if (idx == 0) {
                            curvePath.moveTo(x, y)
                            fillPath.moveTo(x, baselineY)
                            fillPath.lineTo(x, y)
                        } else {
                            val prevX = padX + (idx - 1) * stepX
                            val prevNormY = safeNormY(hourly[idx - 1].temperature)
                            val prevY = padTop + plotH * (1f - prevNormY)
                            val midX = (prevX + x) / 2f
                            curvePath.cubicTo(midX, prevY, midX, y, x, y)
                            fillPath.cubicTo(midX, prevY, midX, y, x, y)
                        }
                        if (idx == hourly.lastIndex) {
                            fillPath.lineTo(x, baselineY)
                            fillPath.close()
                        }
                    }

                    val fillBrush = Brush.verticalGradient(
                        listOf(curveColor.copy(alpha = 0.24f), Color.Transparent),
                        startY = padTop,
                        endY = baselineY
                    )
                    val curveStroke = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
                    val cursorStrokeW = 1.2.dp.toPx()
                    val outerDotR = 5.5.dp.toPx()
                    val innerDotR = 3.5.dp.toPx()

                    onDrawBehind {
                        // Rain probability bars
                        for (idx in hourly.indices) {
                            val h = hourly[idx]
                            if (h.precipitationProbability >= 15) {
                                val x = padX + idx * stepX - barW / 2f
                                val barH = (plotH * 0.6f * (h.precipitationProbability / 100f)).coerceAtLeast(3.dp.toPx())
                                drawRoundRect(
                                    color = rainBarColor,
                                    topLeft = Offset(x, baselineY - barH),
                                    size = Size(barW, barH),
                                    cornerRadius = barCorner
                                )
                            }
                        }

                        drawPath(path = fillPath, brush = fillBrush)
                        drawPath(path = curvePath, color = curveColor, style = curveStroke)

                        latestSelectedIdx?.let { idx ->
                            val h = hourly.getOrNull(idx) ?: return@let
                            val x = padX + idx * stepX
                            val normY = safeNormY(h.temperature)
                            val y = padTop + plotH * (1f - normY)
                            drawLine(
                                color = cursorColor,
                                start = Offset(x, padTop),
                                end = Offset(x, baselineY),
                                strokeWidth = cursorStrokeW
                            )
                            drawCircle(color = Color.White, radius = outerDotR, center = Offset(x, y))
                            drawCircle(color = curveColor, radius = innerDotR, center = Offset(x, y))
                        }
                    }
                }
        )

        // First / middle / last hour axis labels
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            val mid = hourly[hourly.size / 2]
            listOf(hourly.first(), mid, hourly.last()).forEach { slot ->
                Text(
                    text = WeatherFormatters.formatLocalizedHour(slot.hourLabel, isEn),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = ext.textTertiary
                )
            }
        }
    }
}

@Composable
private fun DailyDetailThreeSlotCurveCard(forecast: DailyForecast) {
    val ext = LocalExtendedColors.current
    val units = LocalWeatherUnits.current
    val curveColor = ext.accentAmber
    val temps = remember(forecast.morningTemp, forecast.afternoonTemp, forecast.eveningTemp) {
        listOf(forecast.morningTemp, forecast.afternoonTemp, forecast.eveningTemp)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(ext.subtleSurface)
            .border(1.dp, ext.cardBorder, RoundedCornerShape(16.dp))
            .padding(12.dp)
            .testTag("daily_detail_3slot_curve"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = tr("Évolution de la journée", "Daytime trend"),
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = ext.textPrimary
            )
            if (!forecast.hasRealSubDaySlots) {
                Text(
                    text = tr("Estimation 3 créneaux", "Estimated 3-slot"),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = ext.textTertiary
                )
            }
        }

        val threeSlotPath = remember { Path() }
        Spacer(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .drawWithCache {
                    val finiteTemps = temps.filter { it.isFinite() }
                    val minT = finiteTemps.minOrNull() ?: 0.0
                    val maxT = finiteTemps.maxOrNull() ?: 20.0
                    val span = (maxT - minT).coerceAtLeast(1.0)
                    val padX = 28.dp.toPx()
                    val padY = 12.dp.toPx()
                    val plotW = (size.width - padX * 2f).coerceAtLeast(1f)
                    val plotH = (size.height - padY * 2f).coerceAtLeast(1f)
                    fun safeNormY(t: Double): Float {
                        if (!t.isFinite()) return 0.5f
                        val raw = ((t - minT) / span).toFloat()
                        return if (raw.isFinite()) raw.coerceIn(0f, 1f) else 0.5f
                    }
                    val p0 = Offset(padX, padY + plotH * (1f - safeNormY(temps[0])))
                    val p1 = Offset(padX + plotW / 2f, padY + plotH * (1f - safeNormY(temps[1])))
                    val p2 = Offset(padX + plotW, padY + plotH * (1f - safeNormY(temps[2])))
                    threeSlotPath.rewind()
                    threeSlotPath.moveTo(p0.x, p0.y)
                    val mid01 = (p0.x + p1.x) / 2f
                    threeSlotPath.cubicTo(mid01, p0.y, mid01, p1.y, p1.x, p1.y)
                    val mid12 = (p1.x + p2.x) / 2f
                    threeSlotPath.cubicTo(mid12, p1.y, mid12, p2.y, p2.x, p2.y)
                    val stroke = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
                    val outerDotR = 5.dp.toPx()
                    val innerDotR = 3.2.dp.toPx()

                    onDrawBehind {
                        drawPath(path = threeSlotPath, color = curveColor, style = stroke)
                        drawCircle(color = Color.White, radius = outerDotR, center = p0)
                        drawCircle(color = curveColor, radius = innerDotR, center = p0)
                        drawCircle(color = Color.White, radius = outerDotR, center = p1)
                        drawCircle(color = curveColor, radius = innerDotR, center = p1)
                        drawCircle(color = Color.White, radius = outerDotR, center = p2)
                        drawCircle(color = curveColor, radius = innerDotR, center = p2)
                    }
                }
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val slots = listOf(
                Triple(tr("Matin", "Morning"), forecast.morningCode, forecast.morningTemp),
                Triple(tr("Après-midi", "Afternoon"), forecast.afternoonCode, forecast.afternoonTemp),
                Triple(tr("Soir", "Evening"), forecast.eveningCode, forecast.eveningTemp)
            )
            slots.forEachIndexed { idx, (label, code, temp) ->
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(ext.pillBackground)
                        .padding(vertical = 6.dp, horizontal = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = ext.textSecondary,
                        maxLines = 1
                    )
                    ModernWeatherIcon(
                        weatherCode = code,
                        isDay = idx != 2,
                        size = 20.dp,
                        animated = false
                    )
                    Text(
                        text = WeatherFormatters.formatTemperature(temp, units.temperature),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        ),
                        color = ext.textPrimary
                    )
                }
            }
        }
    }
}

@Composable
private fun DetailMetricTile(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    iconTint: Color,
    title: String,
    value: String,
    subtitle: String,
    modifier: Modifier = Modifier
) {
    val ext = LocalExtendedColors.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(ext.subtleSurface)
            .border(1.dp, ext.cardBorder, RoundedCornerShape(14.dp))
            .padding(horizontal = 8.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(16.dp)
        )
        AutoResizedText(
            text = title,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            minFontSize = 8.sp,
            color = ext.textSecondary,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
        AutoResizedText(
            text = value,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp
            ),
            minFontSize = 10.sp,
            color = ext.textPrimary,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
        AutoResizedText(
            text = subtitle,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
            minFontSize = 7.5.sp,
            color = ext.textSecondary,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun DailyDetailSolarCard(
    sunrise: String,
    sunset: String,
    duration: DaylightDuration?
) {
    val ext = LocalExtendedColors.current
    val isEn = isEnglish()
    val srDisplay = WeatherFormatters.formatLocalizedClock(sunrise, isEn)
    val ssDisplay = WeatherFormatters.formatLocalizedClock(sunset, isEn)
    val durationStr = duration?.let { DailyDetailHelpers.formatDaylightDuration(it, isEn) }
    val arcColor = ext.accentAmber

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(ext.subtleSurface)
            .border(1.dp, ext.cardBorder, RoundedCornerShape(16.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.WbTwilight,
                    contentDescription = null,
                    tint = arcColor.readableOnSurface(ext.isDark),
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = tr("Cycle solaire", "Solar cycle"),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = ext.textPrimary
                )
            }
            if (durationStr != null) {
                Text(
                    text = tr("Durée $durationStr", "Daylight $durationStr"),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp
                    ),
                    color = arcColor.readableOnSurface(ext.isDark)
                )
            }
        }

        // Mini solar arc
        val solarArcPath = remember { Path() }
        val horizonColor = ext.divider
        Spacer(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .drawWithCache {
                    val padX = 24.dp.toPx()
                    val horizonY = size.height - 6.dp.toPx()
                    val radiusX = (size.width - padX * 2f) / 2f
                    val radiusY = (horizonY - 8.dp.toPx()).coerceAtLeast(10f)
                    val centerX = size.width / 2f
                    val horizonStart = Offset(padX - 8.dp.toPx(), horizonY)
                    val horizonEnd = Offset(size.width - padX + 8.dp.toPx(), horizonY)
                    val horizonStrokeW = 1.dp.toPx()

                    solarArcPath.rewind()
                    val steps = 32
                    for (i in 0..steps) {
                        val angle = PI * (1.0 - i.toDouble() / steps)
                        val x = centerX + (cos(angle) * radiusX).toFloat()
                        val y = horizonY - (sin(angle) * radiusY).toFloat()
                        if (i == 0) solarArcPath.moveTo(x, y) else solarArcPath.lineTo(x, y)
                    }
                    val arcStroke = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                    val arcDrawColor = arcColor.copy(alpha = 0.85f)
                    val apex = Offset(centerX, horizonY - radiusY)
                    val apexGlowColor = arcColor.copy(alpha = 0.25f)
                    val apexGlowR = 9.dp.toPx()
                    val apexDotR = 4.5.dp.toPx()

                    onDrawBehind {
                        drawLine(
                            color = horizonColor,
                            start = horizonStart,
                            end = horizonEnd,
                            strokeWidth = horizonStrokeW
                        )
                        drawPath(path = solarArcPath, color = arcDrawColor, style = arcStroke)
                        drawCircle(color = apexGlowColor, radius = apexGlowR, center = apex)
                        drawCircle(color = arcColor, radius = apexDotR, center = apex)
                    }
                }
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = if (duration?.isPolar == true) {
                    tr("Pas de lever/coucher", "No sunrise/sunset")
                } else {
                    tr("Lever $srDisplay", "Sunrise $srDisplay")
                },
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp),
                color = ext.textSecondary
            )
            if (duration?.isPolar != true) {
                Text(
                    text = tr("Coucher $ssDisplay", "Sunset $ssDisplay"),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp),
                    color = ext.textSecondary
                )
            }
        }
    }
}
