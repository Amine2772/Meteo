package fr.meteomeru.app.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsBike
import androidx.compose.material.icons.automirrored.rounded.DirectionsRun
import androidx.compose.material.icons.rounded.Checkroom
import androidx.compose.material.icons.rounded.LocalFlorist
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.WbTwilight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.meteomeru.app.data.model.AirQuality
import fr.meteomeru.app.data.model.CurrentConditions
import fr.meteomeru.app.data.model.DailyForecast
import fr.meteomeru.app.data.model.HourlyForecast
import fr.meteomeru.app.ui.theme.LocalExtendedColors
import fr.meteomeru.app.ui.theme.LocalWeatherUnits
import fr.meteomeru.app.ui.theme.isExpertTerminology
import fr.meteomeru.app.ui.theme.term
import fr.meteomeru.app.ui.util.IosMotion
import fr.meteomeru.app.ui.util.LiquidGlassSegmentedBar
import fr.meteomeru.app.ui.util.WeatherFormatters
import fr.meteomeru.app.ui.util.liquidGlassCard
import fr.meteomeru.app.ui.util.rememberAreAnimationsAllowed
import fr.meteomeru.app.util.AppStrings
import fr.meteomeru.app.util.WeatherUnits
import fr.meteomeru.app.util.isEnglish
import fr.meteomeru.app.util.tr
import kotlin.math.abs
import kotlin.math.roundToInt

private val EAQI_SUMMARY_REGEX = Regex("""\(EAQI\s+(\d+)\)""")

enum class OutdoorActivityType(
    val id: String,
    val fullTitle: String,
    val shortLabel: String
) {
    RUNNING("running", "Running / Sport", "Course"),
    CYCLING("cycling", "Sortie Vélo", "Vélo"),
    LAUNDRY("laundry", "Séchage Linge Extérieur", "Linge"),
    GARDENING("gardening", "Jardin & Lavage Auto", "Jardin"),
    PHOTO("photo", "Balade & Golden Hour", "Photo");

    fun localizedFullTitle(): String = when (this) {
        RUNNING -> AppStrings.tr("Running / Sport", "Running / Sports")
        CYCLING -> AppStrings.tr("Sortie Vélo", "Cycling")
        LAUNDRY -> AppStrings.tr("Séchage Linge Extérieur", "Outdoor Laundry")
        GARDENING -> AppStrings.tr("Jardin & Lavage Auto", "Garden & Car Wash")
        PHOTO -> AppStrings.tr("Balade & Golden Hour", "Walk & Golden Hour")
    }

    fun localizedShortLabel(): String = when (this) {
        RUNNING -> AppStrings.tr("Course", "Run")
        CYCLING -> AppStrings.tr("Vélo", "Bike")
        LAUNDRY -> AppStrings.tr("Linge", "Laundry")
        GARDENING -> AppStrings.tr("Jardin", "Garden")
        PHOTO -> AppStrings.tr("Photo", "Photo")
    }
}

@Immutable
data class ActivityHourSlot(
    val hourLabel: String,
    val score: Int,
    val isBestWindow: Boolean
)

@Immutable
data class OutdoorActivityRecommendation(
    val type: OutdoorActivityType,
    val score: Int,
    val verdict: String,
    val bestWindowLabel: String,
    val summary: String,
    val detailMetrics: String,
    val slots: List<ActivityHourSlot>
)

@Immutable
data class OutdoorActivityPlan(
    val recommendations: List<OutdoorActivityRecommendation>,
    val bestOverallActivity: OutdoorActivityRecommendation?
)

/**
 * Pure, deterministic meteorological scoring engine that computes the optimal 2h–3h time window
 * over the next 16 hours for 5 everyday activities using already-loaded Open-Meteo data (zero extra API calls).
 */
object OutdoorActivityPlanner {

    fun compute(
        hourly: List<HourlyForecast>,
        current: CurrentConditions,
        airQuality: AirQuality,
        todayForecast: DailyForecast?,
        units: WeatherUnits = WeatherUnits()
    ): OutdoorActivityPlan {
        // Look across next 24h (falls back seamlessly to tomorrow daytime when invoked late at night)
        val first12HaveDaylight = hourly.take(12).count { it.isDay } >= 2
        val windowSource = if (hourly.isNotEmpty()) {
            if (first12HaveDaylight) hourly.take(12) else hourly.take(24)
        } else {
            val fallbackHour = current.timeFormatted
                .substringAfter("T")
                .substringBefore(":")
                .substringBefore("h")
                .trim()
                .toIntOrNull() ?: 12
            listOf(
                HourlyForecast(
                    timeFormatted = current.timeFormatted,
                    hourLabel = if (AppStrings.isEn) String.format(AppStrings.locale, "%02d:00", fallbackHour.coerceIn(0, 23))
                    else String.format(AppStrings.locale, "%02dh", fallbackHour.coerceIn(0, 23)),
                    temperature = current.temperature,
                    precipitationProbability = if (current.precipitation >= 0.1) 80 else 10,
                    precipitationAmount = current.precipitation,
                    weatherCode = current.weatherCode,
                    windSpeed = current.windSpeed,
                    windGusts = current.windGusts,
                    humidity = current.humidity,
                    isDay = current.isDay,
                    surfacePressure = current.surfacePressure
                )
            )
        }

        val sunriseHour = parseForecastHour(todayForecast?.sunrise)
        val sunsetHour = parseForecastHour(todayForecast?.sunset)
        val lookaheadSource = if (hourly.isNotEmpty()) hourly else windowSource

        val recommendations = OutdoorActivityType.entries.map { type ->
            val rawScores = windowSource.mapIndexed { idx, slot ->
                when (type) {
                    OutdoorActivityType.RUNNING -> scoreRunningHour(slot, airQuality)
                    OutdoorActivityType.CYCLING -> scoreCyclingHour(slot)
                    OutdoorActivityType.LAUNDRY -> scoreLaundryHour(slot)
                    OutdoorActivityType.GARDENING -> scoreGardeningHour(slot, lookaheadSource, idx)
                    OutdoorActivityType.PHOTO -> scorePhotoHour(slot, sunriseHour, sunsetHour)
                }
            }

            val windowLength = when (type) {
                OutdoorActivityType.LAUNDRY -> 3
                OutdoorActivityType.PHOTO -> 2
                else -> 2
            }.coerceAtMost(windowSource.size)

            var bestStart = 0
            var bestAvg = -1.0
            val maxStart = (windowSource.size - windowLength).coerceAtLeast(0)
            val hasAnyDaySlot = windowSource.any { it.isDay }
            for (start in 0..maxStart) {
                var sum = 0.0
                var hasNightInWindow = false
                for (k in 0 until windowLength) {
                    val slot = windowSource[start + k]
                    sum += rawScores[start + k]
                    if (!slot.isDay) hasNightInWindow = true
                }
                // Strong daytime bias when daylight slots exist so LAUNDRY/GARDENING/PHOTO prefer true daylight
                val avg = (sum / windowLength) - if (hasAnyDaySlot && hasNightInWindow) 18.0 else 0.0
                if (avg > bestAvg) {
                    bestAvg = avg
                    bestStart = start
                }
            }
            var trueBestSum = 0.0
            for (k in 0 until windowLength) trueBestSum += rawScores[bestStart + k]
            bestAvg = trueBestSum / windowLength

            val finalScore = if (bestAvg.isFinite()) bestAvg.roundToInt().coerceIn(0, 100) else 50
            val bestRange = bestStart until (bestStart + windowLength).coerceAtMost(windowSource.size)
            val windowSlots = windowSource.subList(bestRange.first, bestRange.last + 1)

            val startHourLabel = WeatherFormatters.formatLocalizedHour(windowSlots.first().hourLabel)
            val lastHourNum = parseHourLabel(windowSlots.last().hourLabel)
            val endHourLabel = if (lastHourNum != null) {
                val hFmt = if (AppStrings.isEn) "%02d:00" else "%02dh"
                String.format(AppStrings.locale, hFmt, (lastHourNum + 1) % 24)
            } else {
                WeatherFormatters.formatLocalizedHour(windowSlots.last().hourLabel)
            }

            val bestWindowLabel = if (finalScore >= 40) {
                "$startHourLabel – $endHourLabel"
            } else {
                AppStrings.tr("Peu favorable ($startHourLabel)", "Unfavorable ($startHourLabel)")
            }

            val verdict = when {
                finalScore >= 80 -> AppStrings.tr("Excellent", "Excellent")
                finalScore >= 62 -> AppStrings.tr("Favorable", "Good")
                finalScore >= 42 -> AppStrings.tr("Correct", "Fair")
                else -> AppStrings.tr("Déconseillé", "Avoid")
            }

            val validTemps = windowSlots.map { it.temperature }.filter { it.isFinite() }
            val avgTemp = if (validTemps.isNotEmpty()) validTemps.average() else 15.0
            val maxRainProb = windowSlots.maxOf { it.precipitationProbability }
            val maxWind = windowSlots.map { it.windSpeed }.filter { it.isFinite() }.maxOrNull()?.coerceAtLeast(0.0) ?: 0.0
            val maxGust = windowSlots.map { it.windGusts }.filter { it.isFinite() }.maxOrNull()?.coerceAtLeast(0.0) ?: 0.0
            val avgHumidity = windowSlots.map { it.humidity }.average().let { if (it.isFinite()) it.roundToInt() else 50 }

            val tempFmt = WeatherFormatters.formatTemperature(avgTemp, units.temperature, showUnitSymbol = true)
            val windFmt = WeatherFormatters.formatWindSpeed(maxWind, units.windSpeed)
            val gustFmt = WeatherFormatters.formatWindSpeed(maxGust, units.windSpeed)

            val summary = buildSummary(
                type = type,
                score = finalScore,
                avgTempC = avgTemp,
                maxRainProb = maxRainProb,
                maxGustKmh = maxGust,
                avgHumidity = avgHumidity,
                eaqi = if (airQuality.isAvailable) airQuality.eaqi else 0,
                windowLabel = "$startHourLabel–$endHourLabel",
                futureRainLikely = hasRainShortlyAfter(lookaheadSource, bestRange.last)
            )

            val airLabel = if (airQuality.isAvailable) airQuality.localizedLevelName() else AppStrings.tr("N/D", "N/A")
            val detailMetrics = when (type) {
                OutdoorActivityType.RUNNING -> AppStrings.tr(
                    "$tempFmt • Pluie $maxRainProb% • Air $airLabel",
                    "$tempFmt • Rain $maxRainProb% • Air $airLabel"
                )
                OutdoorActivityType.CYCLING -> AppStrings.tr(
                    "$tempFmt • Vent $windFmt (raf. $gustFmt) • Pluie $maxRainProb%",
                    "$tempFmt • Wind $windFmt (gusts $gustFmt) • Rain $maxRainProb%"
                )
                OutdoorActivityType.LAUNDRY -> AppStrings.tr(
                    "Humidité $avgHumidity% • Vent $windFmt • Pluie $maxRainProb%",
                    "Humidity $avgHumidity% • Wind $windFmt • Rain $maxRainProb%"
                )
                OutdoorActivityType.GARDENING -> AppStrings.tr(
                    "$tempFmt • Pluie $maxRainProb% • Rafales $gustFmt",
                    "$tempFmt • Rain $maxRainProb% • Gusts $gustFmt"
                )
                OutdoorActivityType.PHOTO -> AppStrings.tr(
                    "$tempFmt • Vent $windFmt • Pluie $maxRainProb%",
                    "$tempFmt • Wind $windFmt • Rain $maxRainProb%"
                )
            }

            val chartStart = (bestStart - 2).coerceIn(0, (windowSource.size - 12).coerceAtLeast(0))
            val chartEnd = (chartStart + 12).coerceAtMost(windowSource.size)
            val timelineSlots = (chartStart until chartEnd).map { idx ->
                ActivityHourSlot(
                    hourLabel = WeatherFormatters.formatLocalizedHour(windowSource[idx].hourLabel),
                    score = rawScores[idx],
                    isBestWindow = idx in bestRange && finalScore >= 40
                )
            }

            OutdoorActivityRecommendation(
                type = type,
                score = finalScore,
                verdict = verdict,
                bestWindowLabel = bestWindowLabel,
                summary = summary,
                detailMetrics = detailMetrics,
                slots = timelineSlots
            )
        }

        val top = recommendations.maxByOrNull { it.score }
        return OutdoorActivityPlan(
            recommendations = recommendations,
            bestOverallActivity = top
        )
    }

    private fun scoreRunningHour(h: HourlyForecast, airQuality: AirQuality): Int {
        if (isSevereWeatherCode(h.weatherCode)) return 12
        var score = 100.0
        val t = h.temperature.takeIf { it.isFinite() } ?: 15.0
        val precipAmt = h.precipitationAmount.takeIf { it.isFinite() }?.coerceAtLeast(0.0) ?: 0.0
        val windSpeed = h.windSpeed.takeIf { it.isFinite() }?.coerceAtLeast(0.0) ?: 0.0
        val windGusts = h.windGusts.takeIf { it.isFinite() }?.coerceAtLeast(0.0) ?: 0.0
        score -= when {
            t < -2.0 -> 38.0 + abs(t + 2.0) * 3.0
            t < 10.0 -> (10.0 - t) * 3.0
            t <= 19.0 -> 0.0
            t <= 30.0 -> (t - 19.0) * 4.0
            else -> 44.0 + (t - 30.0) * 4.5
        }
        score -= h.precipitationProbability * 0.72 + precipAmt * 22.0
        if (windSpeed > 18.0) score -= (windSpeed - 18.0) * 1.4
        if (windGusts > 35.0) score -= (windGusts - 35.0) * 0.8
        if (airQuality.isAvailable && airQuality.eaqi > 40) score -= (airQuality.eaqi - 40) * 0.85
        if (!h.isDay) score -= 7.0
        val capped = when {
            airQuality.isAvailable && airQuality.eaqi > 80 -> score.coerceAtMost(35.0)
            airQuality.isAvailable && airQuality.eaqi > 60 -> score.coerceAtMost(55.0)
            else -> score
        }
        return if (capped.isFinite()) capped.roundToInt().coerceIn(5, 100) else 50
    }

    private fun scoreCyclingHour(h: HourlyForecast): Int {
        if (isSevereWeatherCode(h.weatherCode)) return 8
        var score = 100.0
        val t = h.temperature.takeIf { it.isFinite() } ?: 15.0
        val precipAmt = h.precipitationAmount.takeIf { it.isFinite() }?.coerceAtLeast(0.0) ?: 0.0
        val windSpeed = h.windSpeed.takeIf { it.isFinite() }?.coerceAtLeast(0.0) ?: 0.0
        val windGusts = h.windGusts.takeIf { it.isFinite() }?.coerceAtLeast(0.0) ?: 0.0
        score -= when {
            t < 2.0 -> 42.0 + abs(t - 2.0) * 3.5
            t < 12.0 -> (12.0 - t) * 3.6
            t <= 24.0 -> 0.0
            else -> (t - 24.0) * 3.5
        }
        score -= h.precipitationProbability * 0.90 + precipAmt * 28.0
        if (windSpeed > 15.0) score -= (windSpeed - 15.0) * 1.9
        if (windGusts > 30.0) score -= (windGusts - 30.0) * 1.15
        if (h.weatherCode == 45 || h.weatherCode == 48) score -= 32.0
        if (!h.isDay) score -= 18.0
        return if (score.isFinite()) score.roundToInt().coerceIn(5, 100) else 50
    }

    private fun scoreLaundryHour(h: HourlyForecast): Int {
        if (isSevereWeatherCode(h.weatherCode)) return 5
        val t = h.temperature.takeIf { it.isFinite() } ?: 15.0
        val precipAmt = h.precipitationAmount.takeIf { it.isFinite() }?.coerceAtLeast(0.0) ?: 0.0
        val windSpeed = h.windSpeed.takeIf { it.isFinite() }?.coerceAtLeast(0.0) ?: 0.0
        val windGusts = h.windGusts.takeIf { it.isFinite() }?.coerceAtLeast(0.0) ?: 0.0
        if (precipAmt >= 0.1 || h.precipitationProbability >= 45) return 10
        if (h.weatherCode == 45 || h.weatherCode == 48) return 14
        if (t <= 2.0) return 16

        var score = 100.0
        score -= h.precipitationProbability * 1.35
        // Physical Vapor Pressure Deficit (VPD in hPa): drives evaporation rate accurately vs RH alone
        val eSat = 6.112 * kotlin.math.exp((17.67 * t) / (t + 243.5))
        val vpdHpa = (eSat * (1.0 - h.humidity.coerceIn(1, 100) / 100.0)).coerceAtLeast(0.0)
        when {
            vpdHpa >= 12.0 -> score += 4.0
            vpdHpa >= 7.0 -> score -= 0.0
            vpdHpa >= 3.5 -> score -= 12.0
            else -> score -= 28.0
        }
        if (t < 10.0) {
            score -= (10.0 - t) * 1.8
        }
        // Gentle breeze accelerates drying; very strong gusts risk blowing laundry away
        when {
            windGusts >= 50.0 -> score -= 30.0
            windSpeed in 8.0..26.0 -> score += 6.0
            windSpeed < 4.0 -> score -= 5.0
        }
        if (!h.isDay) score -= 38.0
        return if (score.isFinite()) score.roundToInt().coerceIn(5, 100) else 50
    }

    private fun scoreGardeningHour(
        h: HourlyForecast,
        allHours: List<HourlyForecast>,
        index: Int
    ): Int {
        if (isSevereWeatherCode(h.weatherCode)) return 8
        val t = h.temperature.takeIf { it.isFinite() } ?: 15.0
        val precipAmt = h.precipitationAmount.takeIf { it.isFinite() }?.coerceAtLeast(0.0) ?: 0.0
        val windGusts = h.windGusts.takeIf { it.isFinite() }?.coerceAtLeast(0.0) ?: 0.0
        var score = 100.0
        score -= h.precipitationProbability * 0.85 + precipAmt * 28.0
        if (t < 3.0) score -= 34.0
        else if (t < 10.0) score -= (10.0 - t) * 2.5
        else if (t > 28.0) score -= (t - 28.0) * 3.8
        if (windGusts > 38.0) score -= (windGusts - 38.0) * 1.1
        if (!h.isDay) score -= 30.0

        // Penalize car wash / outdoor maintenance if rain arrives shortly afterwards
        if (hasRainShortlyAfter(allHours, index)) {
            score -= 18.0
        }
        return if (score.isFinite()) score.roundToInt().coerceIn(5, 100) else 50
    }

    private fun scorePhotoHour(
        h: HourlyForecast,
        sunriseHour: Int?,
        sunsetHour: Int?
    ): Int {
        if (isSevereWeatherCode(h.weatherCode)) return 10
        var score = 96.0
        when (h.weatherCode) {
            0 -> score += 2.0
            1, 2 -> score += 4.0 // Dramatic clouds & warm contrast
            3 -> score -= 18.0
            45, 48 -> score -= 22.0
            else -> score -= 28.0
        }
        val precipProb = h.precipitationProbability.coerceIn(0, 100)
        val precipAmt = if (h.precipitationAmount.isFinite()) h.precipitationAmount.coerceAtLeast(0.0) else 0.0
        val windGusts = if (h.windGusts.isFinite()) h.windGusts.coerceAtLeast(0.0) else 0.0
        val tempC = if (h.temperature.isFinite()) h.temperature else 15.0
        score -= precipProb * 0.80 + precipAmt * 24.0
        if (windGusts > 35.0) score -= (windGusts - 35.0) * 0.85
        if (tempC < 4.0) score -= (4.0 - tempC) * 2.2
        if (tempC > 30.0) score -= (tempC - 30.0) * 2.4

        val slotHour = parseHourLabel(h.hourLabel)
        fun circHourDist(a: Int, b: Int): Int {
            val d = abs(a - b) % 24
            return minOf(d, 24 - d)
        }
        val isGoldenHour = slotHour != null && (
            (sunriseHour != null && circHourDist(slotHour, sunriseHour) <= 1) ||
                (sunsetHour != null && circHourDist(slotHour, sunsetHour) <= 1)
            )
        if (isGoldenHour && h.weatherCode in 0..2 && precipProb < 25) {
            score += 10.0
        } else if (!h.isDay) {
            score -= 22.0
        }
        return if (score.isFinite()) score.roundToInt().coerceIn(5, 100) else 50
    }

    private fun hasRainShortlyAfter(allHours: List<HourlyForecast>, endIndex: Int): Boolean {
        val nextSlice = allHours.drop(endIndex + 1).take(5)
        if (nextSlice.isEmpty()) return false
        return nextSlice.any { it.precipitationProbability >= 55 || (it.precipitationAmount.isFinite() && it.precipitationAmount >= 0.8) }
    }

    private fun isSevereWeatherCode(code: Int): Boolean = when (code) {
        56, 57, 66, 67, 75, 82, 86, 95, 96, 99 -> true
        else -> false
    }

    private fun parseForecastHour(formatted: String?): Int? {
        if (formatted.isNullOrBlank()) return null
        return formatted.substringAfter("T")
            .substringBefore("h")
            .substringBefore(":")
            .trim()
            .toIntOrNull()
            ?.coerceIn(0, 23)
    }

    private fun parseHourLabel(label: String): Int? =
        label.substringAfter("T")
            .removeSuffix("h")
            .substringBefore(":")
            .trim()
            .toIntOrNull()
            ?.coerceIn(0, 23)

    private fun buildSummary(
        type: OutdoorActivityType,
        score: Int,
        avgTempC: Double,
        maxRainProb: Int,
        maxGustKmh: Double,
        avgHumidity: Int,
        eaqi: Int,
        windowLabel: String,
        futureRainLikely: Boolean
    ): String = when (type) {
        OutdoorActivityType.RUNNING -> when {
            eaqi > 60 -> AppStrings.tr(
                "Qualité de l'air dégradée (EAQI $eaqi) : limitez l'intensité de l'effort en extérieur.",
                "Poor air quality (EAQI $eaqi): limit the intensity of outdoor exercise."
            )
            score >= 80 -> AppStrings.tr(
                "Créneau optimal entre $windowLabel : température confortable, air respirable et risque de pluie très faible.",
                "Optimal window between $windowLabel: comfortable temperature, clean air, and very low rain risk."
            )
            score >= 60 -> AppStrings.tr(
                "Bonnes conditions vers $windowLabel malgré ${if (avgTempC < 8) "un air frais" else if (maxGustKmh >= 35) "quelques rafales" else "une météo variable"}.",
                "Good conditions around $windowLabel despite ${if (avgTempC < 8) "cool air" else if (maxGustKmh >= 35) "a few gusts" else "changeable weather"}."
            )
            maxRainProb >= 50 -> AppStrings.tr(
                "Averses probables ($maxRainProb%) : prévoyez une veste déperlante ou déplacez la séance.",
                "Showers likely ($maxRainProb%): bring a water-resistant jacket or reschedule."
            )
            else -> AppStrings.tr(
                "Conditions peu clémentes sur les prochaines heures pour courir confortablement.",
                "Challenging conditions over the next few hours for a comfortable run."
            )
        }
        OutdoorActivityType.CYCLING -> when {
            score >= 80 -> AppStrings.tr(
                "Fenêtre vélo idéale entre $windowLabel : chaussée sèche et vent maîtrisé.",
                "Ideal cycling window between $windowLabel: dry roads and light winds."
            )
            score >= 60 -> AppStrings.tr(
                "Sortie vélo envisageable vers $windowLabel ; restez attentif aux rafales latérales.",
                "Good cycling window around $windowLabel; watch for occasional crosswinds."
            )
            maxGustKmh >= 45 -> AppStrings.tr(
                "Vent soutenu et rafales sensibles : évitez les axes exposés à vélo.",
                "Strong winds and gusts: avoid exposed routes by bike."
            )
            else -> AppStrings.tr(
                "Risque de chaussée humide ou de visibilité réduite : prudence recommandée.",
                "Risk of wet roads or reduced visibility: ride with caution."
            )
        }
        OutdoorActivityType.LAUNDRY -> when {
            score >= 80 -> AppStrings.tr(
                "Séchage rapide dehors entre $windowLabel : air sec ($avgHumidity% hum.) et légère brise ventilée.",
                "Fast outdoor drying between $windowLabel: dry air ($avgHumidity% humidity) and a light breeze."
            )
            score >= 60 -> AppStrings.tr(
                "Séchage extérieur possible entre $windowLabel, rentrez le linge avant la tombée de l'humidité.",
                "Outdoor drying possible between $windowLabel; bring laundry in before evening dampness."
            )
            maxRainProb >= 40 -> AppStrings.tr(
                "Risque d'averse ($maxRainProb%) : privilégiez un séchage en intérieur aujourd'hui.",
                "Chance of showers ($maxRainProb%): dry laundry indoors today."
            )
            else -> AppStrings.tr(
                "Air trop humide ($avgHumidity%) ou frais : séchage lent dehors, préférez l'intérieur.",
                "Air too humid ($avgHumidity%) or cool: slow drying outdoors, better inside."
            )
        }
        OutdoorActivityType.GARDENING -> when {
            score >= 80 && !futureRainLikely -> AppStrings.tr(
                "Fenêtre sèche durable entre $windowLabel : parfait pour le jardinage ou le lavage auto.",
                "Long dry window between $windowLabel: great for gardening or washing the car."
            )
            score >= 60 && futureRainLikely -> AppStrings.tr(
                "Jardinage OK vers $windowLabel, mais pluie attendue ensuite (reportez le lavage auto).",
                "Gardening OK around $windowLabel, but rain expected later (skip the car wash)."
            )
            score >= 60 -> AppStrings.tr(
                "Créneau exploitable vers $windowLabel pour les travaux extérieurs courants.",
                "Usable window around $windowLabel for routine outdoor chores."
            )
            else -> AppStrings.tr(
                "Conditions humides ou venteuses peu propices au jardinage et à l'entretien extérieur.",
                "Wet or windy conditions are unfavorable for gardening and outdoor maintenance."
            )
        }
        OutdoorActivityType.PHOTO -> when {
            score >= 80 -> AppStrings.tr(
                "Lumière et ciel très favorables vers $windowLabel pour une balade ou des clichés lumineux.",
                "Great light and sky conditions around $windowLabel for a walk or photography."
            )
            score >= 60 -> AppStrings.tr(
                "Jolie fenêtre de sortie vers $windowLabel avec un ciel nuancé.",
                "Nice outing window around $windowLabel with varied skies."
            )
            else -> AppStrings.tr(
                "Ciel bouché ou précipitations limitant le contraste et la luminosité extérieure.",
                "Overcast skies or precipitation limiting contrast and natural light."
            )
        }
    }
}

private fun activityIcon(type: OutdoorActivityType): ImageVector = when (type) {
    OutdoorActivityType.RUNNING -> Icons.AutoMirrored.Rounded.DirectionsRun
    OutdoorActivityType.CYCLING -> Icons.AutoMirrored.Rounded.DirectionsBike
    OutdoorActivityType.LAUNDRY -> Icons.Rounded.Checkroom
    OutdoorActivityType.GARDENING -> Icons.Rounded.LocalFlorist
    OutdoorActivityType.PHOTO -> Icons.Rounded.WbTwilight
}

private fun activityScoreColor(score: Int, isDark: Boolean): Color = when {
    score >= 80 -> if (isDark) Color(0xFF10B981) else Color(0xFF059669)
    score >= 62 -> if (isDark) Color(0xFF38BDF8) else Color(0xFF0284C7)
    score >= 42 -> if (isDark) Color(0xFFF59E0B) else Color(0xFFB45309)
    else -> if (isDark) Color(0xFFEF4444) else Color(0xFFDC2626)
}

@Composable
fun OutdoorActivityPlannerCard(
    hourly: List<HourlyForecast>,
    current: CurrentConditions,
    airQuality: AirQuality,
    todayForecast: DailyForecast?,
    onInteractionChange: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val ext = LocalExtendedColors.current
    val units = LocalWeatherUnits.current
    val isExpert = isExpertTerminology()
    val animationsAllowed = rememberAreAnimationsAllowed()

    val isEn = isEnglish()
    val plan = remember(hourly, current, airQuality, todayForecast, units, isEn) {
        OutdoorActivityPlanner.compute(hourly, current, airQuality, todayForecast, units)
    }

    var selectedTypeId by rememberSaveable {
        mutableStateOf(plan.bestOverallActivity?.type?.id ?: OutdoorActivityType.RUNNING.id)
    }
    val selectedRec = remember(plan, selectedTypeId) {
        plan.recommendations.firstOrNull { it.type.id == selectedTypeId }
            ?: plan.recommendations.first()
    }

    val cardBg = ext.cardBackground
    val cardBorder = ext.cardBorder

    Box(
        modifier = modifier
            .fillMaxWidth()
            .liquidGlassCard(
                backgroundColor = cardBg,
                borderColor = cardBorder,
                isDark = ext.isDark,
                cornerRadius = 22.dp
            )
            .testTag("outdoor_activity_planner_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(ext.accentCyan.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Schedule,
                            contentDescription = null,
                            tint = ext.accentCyan,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = tr("Créneaux & Activités (12h)", "Activity Windows (12h)"),
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp
                            ),
                            color = ext.textPrimary
                        )
                        Text(
                            text = tr(
                                "Meilleur créneau horaire calculé en temps réel",
                                "Best hourly window computed in real time"
                            ),
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                            color = ext.textSecondary
                        )
                    }
                }

                plan.bestOverallActivity?.let { best ->
                    val topColor = activityScoreColor(best.score, ext.isDark)
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(topColor.copy(alpha = 0.16f))
                            .border(1.dp, topColor.copy(alpha = 0.40f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = tr("Top : ", "Top: ") + best.type.localizedShortLabel(),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.5.sp
                            ),
                            color = topColor,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            // 5 Activity Selector Chips — Apple iOS 26 hold-and-drag Liquid Glass bar
            val selectedRecIdx = plan.recommendations.indexOfFirst { it.type == selectedRec.type }.coerceAtLeast(0)
            LiquidGlassSegmentedBar(
                items = plan.recommendations,
                selectedIndex = selectedRecIdx,
                onSelect = { idx ->
                    plan.recommendations.getOrNull(idx)?.let { rec ->
                        selectedTypeId = rec.type.id
                    }
                },
                cornerRadius = 16.dp,
                innerCornerRadius = 13.dp,
                trackPadding = 3.dp,
                itemSpacing = 4.dp,
                itemMinHeight = 56.dp,
                activeColorForIndex = { idx ->
                    val score = plan.recommendations.getOrNull(idx)?.score ?: 50
                    activityScoreColor(score, ext.isDark)
                },
                drawIdleSlotBorders = true,
                onInteractionChange = onInteractionChange,
                itemTestTag = { _, rec -> "activity_chip_${rec.type.id}" }
            ) { _, rec, isHighlighted ->
                val chipScoreColor = activityScoreColor(rec.score, ext.isDark)
                val iconTint by animateColorAsState(
                    targetValue = if (isHighlighted) chipScoreColor else ext.textSecondary,
                    animationSpec = if (animationsAllowed) IosMotion.ColorSpring else snap(),
                    label = "activity_chip_icon_tint"
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp, horizontal = 3.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(
                        imageVector = activityIcon(rec.type),
                        contentDescription = rec.type.localizedFullTitle(),
                        tint = iconTint,
                        modifier = Modifier.size(16.dp)
                    )
                    AutoResizedText(
                        text = rec.type.localizedShortLabel(),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = if (isHighlighted) FontWeight.Bold else FontWeight.Medium,
                            fontSize = 10.sp
                        ),
                        minFontSize = 8.sp,
                        color = if (isHighlighted) ext.textPrimary else ext.textSecondary,
                        maxLines = 1,
                        softWrap = false,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "${rec.score}",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 10.sp
                        ),
                        color = chipScoreColor,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            // Selected Activity Detail Panel:
            // All spring animations (border tint, circular ring, rolling score, 12h bar growth) are
            // isolated strictly to draw phase / leaf composables -> 0 full-card recompositions on activity switch!
            val targetScoreColor = activityScoreColor(selectedRec.score, ext.isDark)
            val animatedBorderColor = animateColorAsState(
                targetValue = targetScoreColor.copy(alpha = 0.32f),
                animationSpec = IosMotion.ColorSpring,
                label = "activity_border_color"
            )
            val barRevealProgress = remember { Animatable(1f) }
            val hasRenderedBarsRef = remember { BooleanArray(1) }
            LaunchedEffect(selectedRec.type, animationsAllowed) {
                if (!hasRenderedBarsRef[0] || !animationsAllowed) {
                    hasRenderedBarsRef[0] = true
                    barRevealProgress.snapTo(1f)
                } else {
                    barRevealProgress.snapTo(0.28f)
                    barRevealProgress.animateTo(1f, animationSpec = IosMotion.FluidFloatSpring)
                }
            }
            val subtleBg = ext.subtleSurface
            val trackColor = ext.divider

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .drawWithCache {
                        val cr = CornerRadius(16.dp.toPx())
                        val sw = 1.dp.toPx()
                        val hs = sw / 2f
                        val stroke = Stroke(width = sw)
                        val bTopLeft = Offset(hs, hs)
                        val bSize = Size(
                            (size.width - sw).coerceAtLeast(0f),
                            (size.height - sw).coerceAtLeast(0f)
                        )
                        onDrawBehind {
                            drawRoundRect(color = subtleBg, cornerRadius = cr)
                            drawRoundRect(
                                color = animatedBorderColor.value,
                                topLeft = bTopLeft,
                                size = bSize,
                                cornerRadius = cr,
                                style = stroke
                            )
                        }
                    }
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top
                ) {
                    // Isolated leaf composable: spring ring & score counter never recompose sibling chips or detail text
                    ActivityScoreRing(
                        score = selectedRec.score,
                        targetColor = targetScoreColor,
                        trackColor = trackColor,
                        secondaryTextColor = ext.textTertiary,
                        animationsAllowed = animationsAllowed,
                        modifier = Modifier.padding(top = 4.dp)
                    )

                    Spacer(modifier = Modifier.width(12.dp))

                    AnimatedContent(
                        targetState = selectedRec,
                        contentKey = { it.type.id },
                        contentAlignment = Alignment.TopStart,
                        transitionSpec = {
                            if (animationsAllowed) {
                                IosMotion.directionalTabTransition(
                                    goingRight = targetState.type.ordinal >= initialState.type.ordinal,
                                    animateSize = true
                                )
                            } else {
                                EnterTransition.None togetherWith ExitTransition.None using null
                            }
                        },
                        modifier = Modifier.weight(1f),
                        label = "activity_detail_text"
                    ) { rec ->
                        val recColor = activityScoreColor(rec.score, ext.isDark)
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = rec.type.localizedFullTitle(),
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.5.sp
                                    ),
                                    color = ext.textPrimary,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(7.dp))
                                        .background(recColor.copy(alpha = 0.18f))
                                        .padding(horizontal = 7.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = rec.verdict,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 10.sp
                                        ),
                                        color = recColor,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Schedule,
                                    contentDescription = null,
                                    tint = recColor,
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = tr("Meilleur créneau : ", "Best window: ") + rec.bestWindowLabel,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp
                                    ),
                                    color = recColor,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                )
                            }
                            val eaqiPrefix = term("indice air ", "air index ", "EAQI ", "EAQI ")
                            val summaryText = if (isExpert) {
                                rec.summary
                            } else {
                                rec.summary.replace(EAQI_SUMMARY_REGEX) { match ->
                                    "(${eaqiPrefix}${match.groupValues[1]})"
                                }
                            }
                            Text(
                                text = summaryText,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontSize = 11.5.sp,
                                    lineHeight = 16.sp
                                ),
                                color = ext.textPrimary.copy(alpha = 0.92f)
                            )
                            Text(
                                text = rec.detailMetrics,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Medium
                                ),
                                color = ext.textSecondary
                            )
                        }
                    }
                }

                // Compact 12-hour visual quality timeline bar (single-node Canvas with spring growth)
                if (selectedRec.slots.size >= 4) {
                    val slotColors = remember(selectedRec.slots, ext.isDark) {
                        selectedRec.slots.map { slot ->
                            val base = activityScoreColor(slot.score, ext.isDark)
                            if (slot.isBestWindow) base else base.copy(alpha = 0.36f)
                        }
                    }
                    val barChartDesc = tr(
                        "Évolution horaire de la qualité pour ${selectedRec.type.localizedFullTitle()}, meilleur créneau : ${selectedRec.bestWindowLabel}",
                        "Hourly quality chart for ${selectedRec.type.localizedFullTitle()}, best window: ${selectedRec.bestWindowLabel}"
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Canvas(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(22.dp)
                                .semantics { contentDescription = barChartDesc }
                        ) {
                            val count = selectedRec.slots.size
                            val gap = 3.dp.toPx()
                            val barW = ((size.width - gap * (count - 1)) / count).coerceAtLeast(2f)
                            val cr = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                            val reveal = barRevealProgress.value
                            for (i in 0 until count) {
                                val frac = (selectedRec.slots[i].score / 100f).coerceIn(0.18f, 1f) * reveal
                                val barH = (size.height * frac).coerceAtLeast(3f)
                                drawRoundRect(
                                    color = slotColors[i],
                                    topLeft = Offset(i * (barW + gap), size.height - barH),
                                    size = Size(barW, barH),
                                    cornerRadius = cr
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            val firstLbl = WeatherFormatters.formatLocalizedHour(selectedRec.slots.first().hourLabel)
                            val midLbl = WeatherFormatters.formatLocalizedHour(selectedRec.slots[selectedRec.slots.size / 2].hourLabel)
                            val lastLbl = WeatherFormatters.formatLocalizedHour(selectedRec.slots.last().hourLabel)
                            Text(
                                text = firstLbl,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                                color = ext.textTertiary
                            )
                            Text(
                                text = midLbl,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                                color = ext.textTertiary
                            )
                            Text(
                                text = lastLbl,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                                color = ext.textTertiary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ActivityScoreRing(
    score: Int,
    targetColor: Color,
    trackColor: Color,
    secondaryTextColor: Color,
    animationsAllowed: Boolean = true,
    modifier: Modifier = Modifier
) {
    val animatedScoreColor = animateColorAsState(
        targetValue = targetColor,
        animationSpec = if (animationsAllowed) IosMotion.ColorSpring else snap(),
        label = "activity_score_color"
    )
    val animatedArcFraction = animateFloatAsState(
        targetValue = (score / 100f).coerceIn(0f, 1f),
        animationSpec = if (animationsAllowed) IosMotion.FluidFloatSpring else snap(),
        label = "activity_arc_sweep"
    )
    val animatedScoreInt by animateIntAsState(
        targetValue = score,
        animationSpec = if (animationsAllowed) IosMotion.TempIntSpring else snap(),
        label = "activity_score_int"
    )

    Box(
        modifier = modifier.size(56.dp),
        contentAlignment = Alignment.Center
    ) {
        Spacer(
            modifier = Modifier
                .size(56.dp)
                .drawWithCache {
                    val sw = 5.5.dp.toPx()
                    val inset = sw / 2f
                    val topLeft = Offset(inset, inset)
                    val arcSize = Size(
                        (size.width - sw).coerceAtLeast(0f),
                        (size.height - sw).coerceAtLeast(0f)
                    )
                    val ringStroke = Stroke(width = sw, cap = StrokeCap.Round)
                    onDrawBehind {
                        drawArc(
                            color = trackColor,
                            startAngle = -90f,
                            sweepAngle = 360f,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = ringStroke
                        )
                        drawArc(
                            color = animatedScoreColor.value,
                            startAngle = -90f,
                            sweepAngle = animatedArcFraction.value * 360f,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = ringStroke
                        )
                    }
                }
        )
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "$animatedScoreInt",
                style = MaterialTheme.typography.titleSmall.copy(
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 15.sp
                ),
                color = animatedScoreColor.value
            )
            Text(
                text = "/100",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp),
                color = secondaryTextColor
            )
        }
    }
}
