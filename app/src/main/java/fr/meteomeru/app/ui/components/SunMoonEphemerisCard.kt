package fr.meteomeru.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.NightlightRound
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Stars
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.WbTwilight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.meteomeru.app.data.model.CurrentConditions
import fr.meteomeru.app.data.model.DailyForecast
import fr.meteomeru.app.data.model.HourlyForecast
import fr.meteomeru.app.data.model.WeatherSource
import fr.meteomeru.app.ui.theme.LocalExtendedColors
import fr.meteomeru.app.ui.theme.LocalWeatherUnits
import fr.meteomeru.app.ui.theme.WeatherAmber
import fr.meteomeru.app.ui.theme.readableOnSurface
import fr.meteomeru.app.ui.util.IosMotion
import fr.meteomeru.app.util.AppStrings
import fr.meteomeru.app.util.isEnglish
import fr.meteomeru.app.util.tr
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.round
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * High-precision Lunar Phase computation using Jean Meeus (Astronomical Algorithms, Ch. 47–48)
 * mean elongation & first-order solar/lunar anomaly corrections (< 0.5% illumination accuracy).
 */
@androidx.compose.runtime.Immutable
data class MoonPhaseInfo(
    val phaseName: String,
    val illuminationPercent: Int,
    val phaseFraction: Float, // 0.0 (New) -> 0.5 (Full) -> 1.0 (New)
    val description: String,
    val lunarAgeDays: Double = 0.0
)

object MoonCalculator {
    private const val SYNODIC_MONTH_DAYS = 29.530588861

    private fun normalizeDeg(deg: Double): Double = ((deg % 360.0) + 360.0) % 360.0

    fun calculateCurrentMoon(currentTimeMillis: Long = System.currentTimeMillis()): MoonPhaseInfo {
        // Julian Day from Unix epoch (1970-01-01T00:00:00Z = JD 2440587.5)
        val jd = currentTimeMillis / 86_400_000.0 + 2440587.5
        // Julian centuries since J2000.0 (JD 2451545.0)
        val t = (jd - 2451545.0) / 36525.0
        val t2 = t * t
        val t3 = t2 * t

        // Mean elongation of the Moon (D), Sun's mean anomaly (M), Moon's mean anomaly (M') in degrees (Meeus Ch. 47)
        val dDeg = normalizeDeg(297.8501921 + 445267.1114034 * t - 0.0018819 * t2 + t3 / 545868.0)
        val mSunDeg = normalizeDeg(357.5291092 + 35999.0502909 * t - 0.0001536 * t2)
        val mMoonDeg = normalizeDeg(134.9633964 + 477198.8675055 * t + 0.0087414 * t2 + t3 / 69699.0)

        val dRad = Math.toRadians(dDeg)
        val mSunRad = Math.toRadians(mSunDeg)
        val mMoonRad = Math.toRadians(mMoonDeg)

        // Phase angle i in degrees (Meeus Ch. 48, eq. 48.4)
        val phaseAngleDeg = 180.0 - dDeg -
            6.289 * sin(mMoonRad) +
            2.100 * sin(mSunRad) -
            1.274 * sin(2.0 * dRad - mMoonRad) -
            0.658 * sin(2.0 * dRad) -
            0.214 * sin(2.0 * mMoonRad) -
            0.110 * sin(dRad)

        val illuminationFraction = ((1.0 + cos(Math.toRadians(phaseAngleDeg))) / 2.0).coerceIn(0.0, 1.0)
        val illuminationPercent = (illuminationFraction * 100.0).roundToInt().coerceIn(0, 100)

        // True orbital elongation correction for waxing/waning phase fraction (0..1) and age in days
        val trueElongationDeg = normalizeDeg(
            dDeg + 6.289 * sin(mMoonRad) - 2.100 * sin(mSunRad) + 1.274 * sin(2.0 * dRad - mMoonRad)
        )
        val phaseFraction = (trueElongationDeg / 360.0).coerceIn(0.0, 1.0)
        val lunarAgeDays = round(phaseFraction * SYNODIC_MONTH_DAYS * 10.0) / 10.0

        val (name, desc) = when {
            phaseFraction < 0.03 || phaseFraction >= 0.97 ->
                Pair(
                    AppStrings.tr("Nouvelle Lune", "New Moon"),
                    AppStrings.tr("Disque quasi invisible ($illuminationPercent%) • Ciel noir optimal", "Nearly invisible disc ($illuminationPercent%) • Optimal dark sky")
                )
            phaseFraction < 0.22 ->
                Pair(
                    AppStrings.tr("Premier Croissant", "Waxing Crescent"),
                    AppStrings.tr("Croissant lumineux visible en soirée après le coucher du Soleil", "Bright crescent visible in the evening after sunset")
                )
            phaseFraction < 0.28 ->
                Pair(
                    AppStrings.tr("Premier Quartier", "First Quarter"),
                    AppStrings.tr("Demi-lune visible l'après-midi et en première partie de nuit", "Half moon visible in the afternoon and first half of the night")
                )
            phaseFraction < 0.47 ->
                Pair(
                    AppStrings.tr("Gibbeuse Croissante", "Waxing Gibbous"),
                    AppStrings.tr("Forte clarté lunaire montante ($illuminationPercent%)", "Growing bright moonlight ($illuminationPercent%)")
                )
            phaseFraction < 0.53 ->
                Pair(
                    AppStrings.tr("Pleine Lune", "Full Moon"),
                    AppStrings.tr("Disque lunaire illuminé à $illuminationPercent% visible toute la nuit", "Moon disc $illuminationPercent% lit, visible all night")
                )
            phaseFraction < 0.72 ->
                Pair(
                    AppStrings.tr("Gibbeuse Décroissante", "Waning Gibbous"),
                    AppStrings.tr("Lune lumineuse ($illuminationPercent%) se levant après le crépuscule", "Bright Moon ($illuminationPercent%) rising after dusk")
                )
            phaseFraction < 0.78 ->
                Pair(
                    AppStrings.tr("Dernier Quartier", "Last Quarter"),
                    AppStrings.tr("Demi-lune visible en seconde partie de nuit et à l'aube", "Half moon visible late at night and at dawn")
                )
            else ->
                Pair(
                    AppStrings.tr("Dernier Croissant", "Waning Crescent"),
                    AppStrings.tr("Fin croissant visible à l'Est avant le lever du Soleil", "Thin crescent visible in the east before sunrise")
                )
        }

        return MoonPhaseInfo(
            phaseName = name,
            illuminationPercent = illuminationPercent,
            phaseFraction = phaseFraction.toFloat(),
            description = desc,
            lunarAgeDays = lunarAgeDays
        )
    }
}

/**
 * Pure Spherical Astronomy Solar Twilight & Golden Hour Calculator (NOAA / Meeus equations).
 * Accurately computes Civil (-6°), Nautical (-12°), Astronomical (-18°) twilight and Golden Hour (+6°)
 * for any latitude, longitude, date, and timezone — including summer no-astronomical-night above ~48.5°.
 */
@androidx.compose.runtime.Immutable
data class SolarTwilightInfo(
    val goldenHourEveningStartMins: Int?,
    val sunsetMins: Int?,
    val civilDuskMins: Int?,
    val nauticalDuskMins: Int?,
    val astroDuskMins: Int?,
    val astroDawnMins: Int?,
    val nauticalDawnMins: Int?,
    val civilDawnMins: Int?,
    val sunriseMins: Int?,
    val hasAstronomicalNight: Boolean,
    val isPolarNight: Boolean,
    val isMidnightSun: Boolean
)

object SolarTwilightCalculator {
    fun formatMinutes(totalMins: Int?): String {
        if (totalMins == null) return "—"
        val norm = ((totalMins % 1440) + 1440) % 1440
        val h = norm / 60
        val m = norm % 60
        return if (AppStrings.isEn) String.format(AppStrings.locale, "%02d:%02d", h, m)
        else String.format(AppStrings.locale, "%02dh%02d", h, m)
    }

    fun computeTwilights(
        latitude: Double,
        longitude: Double,
        timezoneId: String = "Europe/Paris",
        nowMillis: Long = System.currentTimeMillis()
    ): SolarTwilightInfo {
        val tz = try { TimeZone.getTimeZone(timezoneId) } catch (_: Exception) { TimeZone.getTimeZone("Europe/Paris") }
        val cal = Calendar.getInstance(tz).apply { timeInMillis = nowMillis }
        val dayOfYear = cal.get(Calendar.DAY_OF_YEAR)
        val tzOffsetHours = tz.getOffset(nowMillis) / 3_600_000.0

        // Fractional year gamma in radians (NOAA solar equations)
        val gamma = 2.0 * PI / 365.0 * (dayOfYear - 1)
        val eqTimeMins = 229.18 * (
            0.000075 +
                0.001868 * cos(gamma) - 0.032077 * sin(gamma) -
                0.014615 * cos(2.0 * gamma) - 0.040849 * sin(2.0 * gamma)
            )
        val declRad = 0.006918 -
            0.399912 * cos(gamma) + 0.070257 * sin(gamma) -
            0.006758 * cos(2.0 * gamma) + 0.000907 * sin(2.0 * gamma) -
            0.002697 * cos(3.0 * gamma) + 0.00148 * sin(3.0 * gamma)

        val latRad = Math.toRadians(latitude.coerceIn(-89.5, 89.5))
        // Solar noon in local civil minutes from midnight
        val solarNoonMins = 720.0 - 4.0 * longitude - eqTimeMins + tzOffsetHours * 60.0

        // Returns Pair(morningMins, eveningMins) for target solar altitude h0Deg, or null if Sun never crosses h0Deg
        fun crossingPair(altitudeDeg: Double): Pair<Int, Int>? {
            val sinH0 = sin(Math.toRadians(altitudeDeg))
            val denom = cos(latRad) * cos(declRad)
            if (kotlin.math.abs(denom) < 1e-9) return null
            val cosH = (sinH0 - sin(latRad) * sin(declRad)) / denom
            if (cosH < -1.0 || cosH > 1.0) return null
            val haDeg = Math.toDegrees(acos(cosH))
            val morning = (solarNoonMins - 4.0 * haDeg).roundToInt()
            val evening = (solarNoonMins + 4.0 * haDeg).roundToInt()
            return morning to evening
        }

        // Check midnight sun / polar night using standard refraction sunrise/sunset (-0.833°)
        val cosSunHoriz = (sin(Math.toRadians(-0.833)) - sin(latRad) * sin(declRad)) /
            (cos(latRad) * cos(declRad)).coerceAtLeast(1e-9)
        val isMidnightSun = cosSunHoriz < -1.0
        val isPolarNight = cosSunHoriz > 1.0

        val sunHoriz = crossingPair(-0.833)
        val golden = crossingPair(6.0)
        val civil = crossingPair(-6.0)
        val nautical = crossingPair(-12.0)
        val astro = crossingPair(-18.0)

        val cosAstro = (sin(Math.toRadians(-18.0)) - sin(latRad) * sin(declRad)) /
            (cos(latRad) * cos(declRad)).coerceAtLeast(1e-9)
        val hasAstroNight = cosAstro >= -1.0 // false when Sun stays above -18° all night (e.g. June at 49°N)

        return SolarTwilightInfo(
            goldenHourEveningStartMins = golden?.second,
            sunsetMins = sunHoriz?.second,
            civilDuskMins = civil?.second,
            nauticalDuskMins = nautical?.second,
            astroDuskMins = astro?.second,
            astroDawnMins = astro?.first,
            nauticalDawnMins = nautical?.first,
            civilDawnMins = civil?.first,
            sunriseMins = sunHoriz?.first,
            hasAstronomicalNight = hasAstroNight,
            isPolarNight = isPolarNight,
            isMidnightSun = isMidnightSun
        )
    }
}

/**
 * Solar Ephemeris & Daylight remaining helper.
 */
@androidx.compose.runtime.Immutable
data class SunTimeCalculation(
    val sunriseFormatted: String,
    val sunsetFormatted: String,
    val totalDaylightMinutes: Int,
    val totalDaylightLabel: String,
    val remainingDaylightMinutes: Int,
    val remainingDaylightLabel: String,
    val sunProgressFraction: Float, // 0.0f at sunrise, 1.0f at sunset
    val isDaytime: Boolean,
    val statusBadge: String,
    val nightProgressFraction: Float = 0.0f // 0.0f at sunset, 1.0f at next sunrise
)

fun calculateSunTime(
    sunriseRaw: String,
    sunsetRaw: String,
    currentLocalTimeRaw: String? = null,
    fallbackTimeZoneId: String = "Europe/Paris",
    isMidnightSun: Boolean = false,
    isPolarNight: Boolean = false
): SunTimeCalculation {
    if (isMidnightSun) {
        return SunTimeCalculation(
            sunriseFormatted = AppStrings.tr("Jour 24h", "24h Day"),
            sunsetFormatted = AppStrings.tr("Minuit", "Midnight"),
            totalDaylightMinutes = 1440,
            totalDaylightLabel = "24h 00min",
            remainingDaylightMinutes = 1440,
            remainingDaylightLabel = AppStrings.tr("Soleil de minuit • Jour polaire continu", "Midnight sun • Continuous polar day"),
            sunProgressFraction = 0.5f,
            isDaytime = true,
            statusBadge = AppStrings.tr("Jour polaire", "Polar day"),
            nightProgressFraction = 0.0f
        )
    }
    if (isPolarNight || sunriseRaw == "—" || sunsetRaw == "—") {
        return SunTimeCalculation(
            sunriseFormatted = "—",
            sunsetFormatted = "—",
            totalDaylightMinutes = 0,
            totalDaylightLabel = "0h 00min",
            remainingDaylightMinutes = 0,
            remainingDaylightLabel = AppStrings.tr("Nuit polaire • Soleil sous l'horizon", "Polar night • Sun below horizon"),
            sunProgressFraction = 0.0f,
            isDaytime = false,
            statusBadge = AppStrings.tr("Nuit polaire", "Polar night"),
            nightProgressFraction = 0.5f
        )
    }
    // Parse sunrise "07h45" or "07:45" or ISO "2026-10-10T07:45"
    fun parseMinutes(str: String, defaultHour: Int, defaultMin: Int): Int {
        val timePart = str.substringAfter("T", str).replace("h", ":").trim()
        val parts = timePart.split(":")
        return if (parts.size >= 2) {
            val h = parts[0].toIntOrNull()?.coerceIn(0, 23) ?: defaultHour
            val m = parts[1].take(2).toIntOrNull()?.coerceIn(0, 59) ?: defaultMin
            h * 60 + m
        } else {
            defaultHour * 60 + defaultMin
        }
    }

    val sunriseMins = parseMinutes(sunriseRaw, 7, 30)
    val sunsetMins = parseMinutes(sunsetRaw, 19, 30)

    val parsedLocalMins = currentLocalTimeRaw?.takeIf { it.isNotBlank() }?.let { raw ->
        val timePart = raw.substringAfter("T", raw).replace("h", ":").trim()
        val parts = timePart.split(":")
        if (parts.size >= 2) {
            val h = parts[0].toIntOrNull()
            val m = parts[1].take(2).toIntOrNull()
            if (h != null && m != null && h in 0..23 && m in 0..59) h * 60 + m else null
        } else null
    }
    val currentMins = parsedLocalMins ?: run {
        val tz = try { java.util.TimeZone.getTimeZone(fallbackTimeZoneId) } catch (_: Exception) { java.util.TimeZone.getTimeZone("Europe/Paris") }
        val cal = Calendar.getInstance(tz)
        cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
    }

    // Support midnight-wrapping sunsets at high latitudes (e.g. sunrise 02h30, sunset 00h45 next day)
    val isPolarEqual = sunsetMins == sunriseMins
    val wrapsPastMidnight = sunsetMins < sunriseMins
    val effectiveSunsetMins = if (wrapsPastMidnight) sunsetMins + 24 * 60 else sunsetMins
    val effectiveCurrentMins = if (wrapsPastMidnight && currentMins <= sunsetMins) currentMins + 24 * 60 else currentMins

    val totalDayMins = if (isPolarEqual) 0 else (effectiveSunsetMins - sunriseMins).coerceIn(1, 24 * 60)
    val totalHours = totalDayMins / 60
    val totalMinsRemainder = totalDayMins % 60
    val totalLabel = if (isPolarEqual) {
        AppStrings.tr("Jour / nuit polaire", "Polar day / night")
    } else {
        "${totalHours}h ${String.format(AppStrings.locale, "%02d", totalMinsRemainder)}min"
    }

    val isDaytime = effectiveCurrentMins in sunriseMins..effectiveSunsetMins

    val (remainingMins, remainingLabel, badge) = when {
        !wrapsPastMidnight && currentMins < sunriseMins -> {
            val tillSunrise = sunriseMins - currentMins
            val h = tillSunrise / 60
            val m = tillSunrise % 60
            val isDawnWindow = tillSunrise <= 90
            val labelPrefix = if (isDawnWindow) AppStrings.tr("Aube", "Dawn") else AppStrings.tr("Nuit", "Night")
            Triple(
                totalDayMins,
                AppStrings.tr(
                    "$labelPrefix • Lever dans ${if (h > 0) "${h}h " else ""}${m}min",
                    "$labelPrefix • Sunrise in ${if (h > 0) "${h}h " else ""}${m}min"
                ),
                labelPrefix
            )
        }
        isDaytime -> {
            val left = effectiveSunsetMins - effectiveCurrentMins
            val h = left / 60
            val m = left % 60
            Triple(
                left,
                AppStrings.tr(
                    "Il reste ${if (h > 0) "${h}h " else ""}${m}min de jour",
                    "${if (h > 0) "${h}h " else ""}${m}min of daylight left"
                ),
                AppStrings.tr("Plein jour", "Daytime")
            )
        }
        else -> {
            val tillNext = if (wrapsPastMidnight) {
                (sunriseMins - currentMins).coerceAtLeast(0)
            } else {
                (24 * 60 - currentMins) + sunriseMins
            }
            val h = tillNext / 60
            val m = tillNext % 60
            Triple(
                0,
                AppStrings.tr(
                    "Coucher passé • Prochain lever dans ${h}h ${String.format(AppStrings.locale, "%02d", m)}min",
                    "After sunset • Next sunrise in ${h}h ${String.format(AppStrings.locale, "%02d", m)}min"
                ),
                AppStrings.tr("Nuit", "Night")
            )
        }
    }

    val progress = if (isDaytime) {
        ((effectiveCurrentMins - sunriseMins).toFloat() / totalDayMins.toFloat()).coerceIn(0f, 1f)
    } else if (!wrapsPastMidnight && currentMins > sunsetMins) {
        1.0f
    } else {
        0.0f
    }

    val totalNightMins = (24 * 60 - totalDayMins).coerceAtLeast(60)
    val nightProgress = when {
        isDaytime -> 0f
        wrapsPastMidnight -> ((currentMins - sunsetMins).toFloat() / totalNightMins.toFloat()).coerceIn(0.04f, 0.96f)
        currentMins > sunsetMins -> ((currentMins - sunsetMins).toFloat() / totalNightMins.toFloat()).coerceIn(0.04f, 0.96f)
        else -> (((24 * 60 - sunsetMins) + currentMins).toFloat() / totalNightMins.toFloat()).coerceIn(0.04f, 0.96f)
    }

    // Pretty format times e.g. "07h45" (FR) or "07:45" (EN)
    fun formatH(mins: Int): String {
        val h = mins / 60
        val m = mins % 60
        return if (AppStrings.isEn) String.format(AppStrings.locale, "%02d:%02d", h, m)
        else String.format(AppStrings.locale, "%02dh%02d", h, m)
    }

    return SunTimeCalculation(
        sunriseFormatted = formatH(sunriseMins),
        sunsetFormatted = formatH(sunsetMins),
        totalDaylightMinutes = totalDayMins,
        totalDaylightLabel = totalLabel,
        remainingDaylightMinutes = remainingMins,
        remainingDaylightLabel = remainingLabel,
        sunProgressFraction = progress,
        isDaytime = isDaytime,
        statusBadge = badge,
        nightProgressFraction = nightProgress
    )
}

@Composable
fun SunCyclesAndMoonCard(
    todayForecast: DailyForecast?,
    current: CurrentConditions,
    city: fr.meteomeru.app.data.model.CityLocation = fr.meteomeru.app.data.model.CityLocation.MERU,
    timezoneId: String = "Europe/Paris",
    modifier: Modifier = Modifier
) {
    val computedTwilights = remember(city.latitude, city.longitude, timezoneId, todayForecast?.dateLabel) {
        SolarTwilightCalculator.computeTwilights(city.latitude, city.longitude, timezoneId)
    }
    val sunriseRaw = todayForecast?.sunrise?.takeIf { it.isNotBlank() && it != "—" }
        ?: computedTwilights.sunriseMins?.let { SolarTwilightCalculator.formatMinutes(it) }
        ?: "—"
    val sunsetRaw = todayForecast?.sunset?.takeIf { it.isNotBlank() && it != "—" }
        ?: computedTwilights.sunsetMins?.let { SolarTwilightCalculator.formatMinutes(it) }
        ?: "—"

    val isEn = isEnglish()
    val sunCalc = remember(sunriseRaw, sunsetRaw, current.timeFormatted, timezoneId, computedTwilights.isMidnightSun, computedTwilights.isPolarNight, isEn) {
        calculateSunTime(
            sunriseRaw = sunriseRaw,
            sunsetRaw = sunsetRaw,
            currentLocalTimeRaw = current.timeFormatted,
            fallbackTimeZoneId = timezoneId,
            isMidnightSun = computedTwilights.isMidnightSun,
            isPolarNight = computedTwilights.isPolarNight
        )
    }

    val moonInfo = remember(todayForecast?.dateLabel, isEn) {
        MoonCalculator.calculateCurrentMoon()
    }

    val arcPath = remember { Path() }
    val passedPath = remember { Path() }
    val crescentPath = remember { Path() }
    val sunArcGradient = remember {
        Brush.horizontalGradient(listOf(Color(0xFFFBBF24), Color(0xFFFB923C)))
    }
    val nightArcGradient = remember {
        Brush.horizontalGradient(listOf(Color(0xFF818CF8), Color(0xFFE2E8F0)))
    }

    val targetArcT = if (sunCalc.isDaytime) {
        sunCalc.sunProgressFraction.coerceIn(0.03f, 0.97f)
    } else {
        sunCalc.nightProgressFraction.coerceIn(0.04f, 0.96f)
    }
    val animatedArcT = animateFloatAsState(
        targetValue = targetArcT,
        animationSpec = IosMotion.FluidFloatSpring,
        label = "ephemeris_orb_arc"
    )

    val ext = LocalExtendedColors.current
    val cardBg = ext.cardBackground
    val cardBorder = ext.cardBorder
    val subtleBg = ext.subtleSurface
    val subtleBorder = ext.divider
    val horizonLineColor = ext.divider

    var showMoonEgg by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .drawWithCache {
                val corner = CornerRadius(24.dp.toPx(), 24.dp.toPx())
                val strokeW = 1.dp.toPx()
                val halfStroke = strokeW / 2f
                val borderStroke = Stroke(width = strokeW)
                val borderTopLeft = Offset(halfStroke, halfStroke)
                val borderSize = Size(size.width - strokeW, size.height - strokeW)
                onDrawBehind {
                    drawRoundRect(color = cardBg, cornerRadius = corner)
                    drawRoundRect(
                        color = cardBorder,
                        topLeft = borderTopLeft,
                        size = borderSize,
                        cornerRadius = corner,
                        style = borderStroke
                    )
                }
            }
            .testTag("ephemeris_sun_moon_card")
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
            // Header with Sun & Moon badge
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { showMoonEgg = !showMoonEgg },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.weight(1f, fill = false),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val headerIconGradient = remember {
                        Brush.linearGradient(listOf(Color(0xFFF59E0B), Color(0xFF6366F1)))
                    }
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(headerIconGradient),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WbTwilight,
                            contentDescription = tr("Éphéméride", "Ephemeris"),
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = tr("Soleil & Lune", "Sun & Moon"),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                letterSpacing = 0.2.sp
                            ),
                            maxLines = 1,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = tr("Cycles du soleil et de la lune", "Sun and Moon cycles"),
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                            maxLines = 1,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                // Status Badge (Fixed width / single-line, prevents ugly wrapping)
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            if (sunCalc.isDaytime) Color(0xFFF59E0B).copy(alpha = 0.18f)
                            else Color(0xFF818CF8).copy(alpha = 0.18f)
                        )
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = sunCalc.statusBadge,
                        maxLines = 1,
                        softWrap = false,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.5.sp
                        ),
                        color = (if (sunCalc.isDaytime) Color(0xFFFBBF24) else Color(0xFFA5B4FC)).readableOnSurface(ext.isDark)
                    )
                }
            }

            // Subtle Astronomy Easter Egg
            AnimatedVisibility(
                visible = showMoonEgg,
                enter = IosMotion.AccordionEnter,
                exit = IosMotion.AccordionExit
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0x336366F1))
                        .border(1.dp, Color(0xFF818CF8).copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                        .clickable { showMoonEgg = false }
                        .padding(12.dp)
                ) {
                    Text(
                        text = tr(
                            "🔭 Easter Egg : La Lune s'éloigne de nous de 3,8 cm par an ! Mais elle illumine toujours fidèlement le ciel de ${city.name} 🌙✨",
                            "🔭 Easter Egg: The Moon drifts 3.8 cm away from Earth every year! Yet it still lights up the sky over ${city.name} 🌙✨"
                        ),
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        color = ext.textPrimary
                    )
                }
            }

            // =========================================================================
            // SECTION 1: SOLEIL (LEVER, COUCHER ET DURÉE DU JOUR RESTANTE)
            // =========================================================================
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .drawWithCache {
                        val corner = CornerRadius(16.dp.toPx(), 16.dp.toPx())
                        val strokeW = 1.dp.toPx()
                        val halfStroke = strokeW / 2f
                        val borderStroke = Stroke(width = strokeW)
                        val borderTopLeft = Offset(halfStroke, halfStroke)
                        val borderSize = Size(size.width - strokeW, size.height - strokeW)
                        onDrawBehind {
                            drawRoundRect(color = subtleBg, cornerRadius = corner)
                            drawRoundRect(
                                color = subtleBorder,
                                topLeft = borderTopLeft,
                                size = borderSize,
                                cornerRadius = corner,
                                style = borderStroke
                            )
                        }
                    }
                    .padding(14.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    // Sunrise and Sunset times row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Lever
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFFF59E0B).copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.WbSunny,
                                    contentDescription = tr("Lever du soleil", "Sunrise"),
                                    tint = Color(0xFFFBBF24),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = tr("Lever", "Sunrise"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = sunCalc.sunriseFormatted,
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = ext.textPrimary
                                )
                            }
                        }

                        // Durée totale du jour
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = tr("Durée du jour", "Daylight"),
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = sunCalc.totalDaylightLabel,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    color = ext.accentCyan
                                )
                            )
                        }

                        // Coucher
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = tr("Coucher", "Sunset"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = sunCalc.sunsetFormatted,
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = ext.textPrimary
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFFEA580C).copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.WbTwilight,
                                    contentDescription = tr("Coucher du soleil", "Sunset"),
                                    tint = Color(0xFFFB923C),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    // Trajectoire en arc temps réel (Arc Solaire doré le jour / Arc Nocturne argenté la nuit)
                    // Spring-animated cursor read strictly inside onDrawBehind (0 recompositions, zero empty graphicsLayer)
                    Spacer(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .drawWithCache {
                                val w = size.width
                                val h = size.height

                                val p0X = 18f
                                val p0Y = h - 6f
                                val p1X = w * 0.5f
                                val p1Y = -6f
                                val p2X = w - 18f
                                val p2Y = h - 6f

                                arcPath.rewind()
                                arcPath.moveTo(p0X, p0Y)
                                arcPath.quadraticTo(p1X, p1Y, p2X, p2Y)

                                val isDayArc = sunCalc.isDaytime
                                val baseTrackColor = if (isDayArc) {
                                    Color(0xFFF59E0B).copy(alpha = 0.28f)
                                } else {
                                    Color(0xFF94A3B8).copy(alpha = 0.28f)
                                }
                                val trackStroke = Stroke(width = 2.5f, cap = StrokeCap.Round)
                                val passedStroke = Stroke(width = 3.8f, cap = StrokeCap.Round)
                                val dayGlowColor = Color(0xFFFFD166).copy(alpha = 0.34f)
                                val nightGlowColor = Color(0xFFC7D2FE).copy(alpha = 0.36f)

                                onDrawBehind {
                                    val activeT = animatedArcT.value.coerceIn(0.03f, 0.97f)
                                    val oneMinusT = 1f - activeT
                                    val cursorX = oneMinusT * oneMinusT * p0X + 2f * oneMinusT * activeT * p1X + activeT * activeT * p2X
                                    val cursorY = oneMinusT * oneMinusT * p0Y + 2f * oneMinusT * activeT * p1Y + activeT * activeT * p2Y
                                    val cursorCenter = Offset(cursorX, cursorY)

                                    passedPath.rewind()
                                    passedPath.moveTo(p0X, p0Y)
                                    val steps = 28
                                    for (step in 1..(steps * activeT).toInt().coerceAtLeast(1)) {
                                        val frac = (step.toFloat() / steps.toFloat()).coerceAtMost(activeT)
                                        val omt = 1f - frac
                                        val sx = omt * omt * p0X + 2f * omt * frac * p1X + frac * frac * p2X
                                        val sy = omt * omt * p0Y + 2f * omt * frac * p1Y + frac * frac * p2Y
                                        passedPath.lineTo(sx, sy)
                                    }

                                    // Horizon line
                                    drawLine(
                                        color = horizonLineColor,
                                        start = Offset(0f, h - 6f),
                                        end = Offset(w, h - 6f),
                                        strokeWidth = 2f
                                    )

                                    drawPath(
                                        path = arcPath,
                                        color = baseTrackColor,
                                        style = trackStroke
                                    )

                                    drawPath(
                                        path = passedPath,
                                        brush = if (isDayArc) sunArcGradient else nightArcGradient,
                                        style = passedStroke
                                    )

                                    if (isDayArc) {
                                        drawCircle(
                                            color = dayGlowColor,
                                            radius = 16f,
                                            center = cursorCenter
                                        )
                                        drawCircle(
                                            color = Color(0xFFFFB703),
                                            radius = 7.5f,
                                            center = cursorCenter
                                        )
                                        drawCircle(
                                            color = Color.White,
                                            radius = 3.5f,
                                            center = Offset(cursorX - 1.2f, cursorY - 1.2f)
                                        )
                                    } else {
                                        drawCircle(
                                            color = nightGlowColor,
                                            radius = 17f,
                                            center = cursorCenter
                                        )
                                        drawCircle(
                                            color = Color(0xFFE2E8F0),
                                            radius = 7.2f,
                                            center = cursorCenter
                                        )
                                        drawCircle(
                                            color = Color(0xFF312E81),
                                            radius = 4.2f,
                                            center = Offset(cursorX - 2.4f, cursorY - 1.2f)
                                        )
                                        drawCircle(
                                            color = Color.White,
                                            radius = 2.2f,
                                            center = Offset(cursorX + 2.0f, cursorY + 1.0f)
                                        )
                                    }
                                }
                            }
                    )

                    // Durée du jour restante (Explicit highlight required by user)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFFF59E0B).copy(alpha = 0.12f))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Schedule,
                            contentDescription = tr("Durée restante", "Remaining daylight"),
                            tint = Color(0xFFFBBF24),
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = sunCalc.remainingDaylightLabel,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp
                            ),
                            color = if (ext.isDark) Color(0xFFFEF3C7) else Color(0xFF92400E)
                        )
                    }
                }
            }

            // =========================================================================
            // SECTION 2: LUNE (PHASE ACTUELLE & POURCENTAGE D'ILLUMINATION)
            // =========================================================================
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .drawWithCache {
                        val corner = CornerRadius(16.dp.toPx(), 16.dp.toPx())
                        val strokeW = 1.dp.toPx()
                        val halfStroke = strokeW / 2f
                        val borderStroke = Stroke(width = strokeW)
                        val borderTopLeft = Offset(halfStroke, halfStroke)
                        val borderSize = Size(size.width - strokeW, size.height - strokeW)
                        onDrawBehind {
                            drawRoundRect(color = subtleBg, cornerRadius = corner)
                            drawRoundRect(
                                color = subtleBorder,
                                topLeft = borderTopLeft,
                                size = borderSize,
                                cornerRadius = corner,
                                style = borderStroke
                            )
                        }
                    }
                    .padding(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    // Left info: Moon Phase Name & Illumination Percentage
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.NightlightRound,
                                contentDescription = tr("Phase lunaire", "Moon phase"),
                                tint = Color(0xFF6366F1),
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = tr("Lune ce soir", "Moon tonight"),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Spacer(modifier = Modifier.height(4.dp))

                        Text(
                            text = moonInfo.phaseName,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 17.sp
                            ),
                            color = ext.textPrimary
                        )

                        Spacer(modifier = Modifier.height(6.dp))

                        // Illumination badge
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color(0xFF6366F1).copy(alpha = 0.20f))
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = tr(
                                        "${moonInfo.illuminationPercent}% illuminée",
                                        "${moonInfo.illuminationPercent}% illuminated"
                                    ),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp
                                    ),
                                    color = if (ext.isDark) Color(0xFFC7D2FE) else Color(0xFF4338CA)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        Text(
                            text = moonInfo.description,
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Spacer(modifier = Modifier.width(16.dp))

                    // Right: Sculpted 3D Moon cached via Modifier.drawWithCache (zero per-frame allocations, no redundant HW layer)
                    Spacer(
                        modifier = Modifier
                            .size(64.dp)
                            .drawWithCache {
                                val center = Offset(size.width * 0.5f, size.height * 0.5f)
                                val radius = size.width * 0.40f
                                val fraction = moonInfo.phaseFraction
                                val illumination = moonInfo.illuminationPercent

                                val auraBrush = Brush.radialGradient(
                                    colors = listOf(Color(0xFF818CF8).copy(alpha = 0.35f), Color.Transparent),
                                    center = center,
                                    radius = radius * 1.55f
                                )
                                val darkBrush = Brush.radialGradient(
                                    colors = listOf(Color(0xFF1E293B), Color(0xFF0F172A)),
                                    center = center,
                                    radius = radius
                                )
                                val litColors = listOf(Color(0xFFFFFBEB), Color(0xFFFEF08A), Color(0xFFF59E0B))
                                val fullLitBrush = Brush.radialGradient(
                                    colors = litColors,
                                    center = Offset(center.x - radius * 0.15f, center.y - radius * 0.15f),
                                    radius = radius * 1.35f
                                )
                                val phaseLitBrush = Brush.radialGradient(
                                    colors = litColors,
                                    center = Offset(center.x, center.y - radius * 0.15f),
                                    radius = radius * 1.45f
                                )
                                val newMoonStroke = Stroke(width = 1.5f)

                                if (illumination in 7..93) {
                                    val isWaxing = fraction <= 0.5f
                                    val steps = 32
                                    // Geometrically exact orthogonal projection of lunar terminator ellipse:
                                    // semi-minor axis = cos(phaseAngle) = (2 * k - 1) = (illumination - 50) / 50
                                    val terminatorFactor = ((illumination - 50f) / 50f).coerceIn(-1f, 1f)
                                    // Northern Hemisphere: waxing lit on RIGHT (+1); Southern Hemisphere: waxing lit on LEFT (-1)
                                    val hemisphereSign = if (city.latitude >= 0.0) 1f else -1f
                                    val limbSign = (if (isWaxing) 1f else -1f) * hemisphereSign

                                    crescentPath.rewind()
                                    for (i in 0..steps) {
                                        val theta = (i.toFloat() / steps) * PI.toFloat()
                                        val x = center.x + limbSign * radius * sin(theta)
                                        val y = center.y - radius * cos(theta)
                                        if (i == 0) crescentPath.moveTo(x, y) else crescentPath.lineTo(x, y)
                                    }
                                    for (i in steps downTo 0) {
                                        val theta = (i.toFloat() / steps) * PI.toFloat()
                                        val x = center.x - limbSign * terminatorFactor * radius * sin(theta)
                                        val y = center.y - radius * cos(theta)
                                        crescentPath.lineTo(x, y)
                                    }
                                    crescentPath.close()
                                }

                                onDrawBehind {
                                    drawSculptedMoonCached(
                                        center = center,
                                        radius = radius,
                                        illumination = illumination,
                                        crescentPath = crescentPath,
                                        auraBrush = auraBrush,
                                        darkBrush = darkBrush,
                                        fullLitBrush = fullLitBrush,
                                        phaseLitBrush = phaseLitBrush,
                                        newMoonStroke = newMoonStroke
                                    )
                                }
                            }
                    )
                }
            }
    }
}

@Composable
fun AstroNightSkyCard(
    todayForecast: DailyForecast?,
    current: CurrentConditions,
    hourly: List<HourlyForecast> = emptyList(),
    city: fr.meteomeru.app.data.model.CityLocation = fr.meteomeru.app.data.model.CityLocation.MERU,
    spaceWeather: fr.meteomeru.app.data.model.SpaceWeatherInfo = fr.meteomeru.app.data.model.SpaceWeatherInfo(),
    timezoneId: String = "Europe/Paris",
    activeSource: WeatherSource = WeatherSource.AROME_HD,
    modifier: Modifier = Modifier
) {
    val ext = LocalExtendedColors.current
    val units = LocalWeatherUnits.current
    val astroCardBg = if (ext.isDark) Color(0xF20A1226) else ext.cardBackground

    // Real satellite light-pollution value (D. Lorenz World Atlas / NOAA VIIRS): instant memory lookup,
    // then one cached background fetch per city (never blocks composition, never re-downloads).
    val appContext = LocalContext.current.applicationContext
    val atlasEligible = !city.id.startsWith("egg_")
    var atlasSample by remember(city.id, city.latitude, city.longitude) {
        mutableStateOf(
            if (atlasEligible) fr.meteomeru.app.data.api.LightPollutionAtlasService.peek(city.latitude, city.longitude) else null
        )
    }
    var atlasPending by remember(city.id, city.latitude, city.longitude) {
        mutableStateOf(atlasEligible && atlasSample == null)
    }
    LaunchedEffect(city.id, city.latitude, city.longitude, current.timeFormatted) {
        if (atlasEligible && atlasSample == null) {
            atlasSample = fr.meteomeru.app.data.api.LightPollutionAtlasService.resolve(
                context = appContext,
                latitude = city.latitude,
                longitude = city.longitude,
                persist = !city.isGps
            )
        }
        atlasPending = false
    }

    val isEn = isEnglish()
    val nightReport = remember(
        todayForecast?.dateLabel,
        current,
        hourly,
        city.id,
        city.latitude,
        city.longitude,
        spaceWeather,
        timezoneId,
        activeSource,
        units.temperature,
        atlasSample,
        atlasPending,
        isEn
    ) {
        NightSkyAstronomyEngine.analyzeTonight(
            current = current,
            hourly = hourly,
            city = city,
            spaceWeather = spaceWeather,
            timezoneId = timezoneId,
            activeSource = activeSource,
            units = units,
            atlasSample = atlasSample,
            atlasPending = atlasPending
        )
    }

    var showAstroDetails by androidx.compose.runtime.saveable.rememberSaveable(city.id, current.isDay) {
        mutableStateOf(!current.isDay)
    }
    val astroArrowRotationState = animateFloatAsState(
        targetValue = if (showAstroDetails) 180f else 0f,
        animationSpec = IosMotion.SnappyFloatSpring,
        label = "astro_arrow_rotation"
    )
    val astroBorderColorState = animateColorAsState(
        targetValue = if (showAstroDetails) ext.accentCyan.copy(alpha = 0.42f) else ext.accentCyan.copy(alpha = 0.24f),
        animationSpec = IosMotion.ColorSpring,
        label = "astro_border_color"
    )
    val scoreText = remember(nightReport.score, isEn) {
        "${String.format(AppStrings.locale, "%.1f", nightReport.score)}/10"
    }
    val milkyWayTileVerdict = remember(nightReport.milkyWay, isEn) {
        NightTargetVerdict(
            title = AppStrings.tr("Voie lactée", "Milky Way"),
            badge = nightReport.milkyWay.badge,
            status = nightReport.milkyWay.status,
            summary = nightReport.milkyWay.headline,
            color = nightReport.milkyWay.color
        )
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .drawWithCache {
                val corner = CornerRadius(22.dp.toPx(), 22.dp.toPx())
                val strokeW = 1.dp.toPx()
                val halfStroke = strokeW / 2f
                val borderStroke = Stroke(width = strokeW)
                val borderTopLeft = Offset(halfStroke, halfStroke)
                val borderSize = Size(size.width - strokeW, size.height - strokeW)
                onDrawBehind {
                    drawRoundRect(color = astroCardBg, cornerRadius = corner)
                    drawRoundRect(
                        color = astroBorderColorState.value,
                        topLeft = borderTopLeft,
                        size = borderSize,
                        cornerRadius = corner,
                        style = borderStroke
                    )
                }
            }
            .testTag("astro_night_sky_card")
            .padding(16.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Clean Header with Score Pill & Expand Chevron
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { showAstroDetails = !showAstroDetails }
                    .testTag("toggle_astrophoto_details_button"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF6366F1).copy(alpha = 0.20f))
                        .border(1.dp, Color(0xFF818CF8).copy(alpha = 0.40f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = tr("Observation céleste", "Stargazing"),
                        tint = if (ext.isDark) Color(0xFFA5B4FC) else Color(0xFF4F46E5),
                        modifier = Modifier.size(20.dp)
                    )
                }

                Spacer(modifier = Modifier.width(10.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("Astro & Ciel Nocturne", "Astro & Night Sky"),
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        ),
                        color = ext.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = tr("Étoiles, Voie lactée & Planètes", "Stars, Milky Way & Planets"),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        color = ext.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.width(6.dp))

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(nightReport.verdictColor.copy(alpha = 0.16f))
                        .border(1.dp, nightReport.verdictColor.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = scoreText,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.5.sp
                        ),
                        color = nightReport.verdictColor.readableOnSurface(ext.isDark),
                        maxLines = 1,
                        softWrap = false
                    )
                }

                Spacer(modifier = Modifier.width(6.dp))

                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(
                            if (showAstroDetails) ext.accentCyan.copy(alpha = 0.22f)
                            else ext.pillBackground
                        )
                        .border(
                            width = 1.dp,
                            color = if (showAstroDetails) ext.accentCyan.copy(alpha = 0.45f) else ext.cardBorder,
                            shape = CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ExpandMore,
                        contentDescription = if (showAstroDetails) tr("Réduire", "Collapse") else tr("Ouvrir", "Open"),
                        tint = ext.accentCyan,
                        modifier = Modifier
                            .size(18.dp)
                            .graphicsLayer { rotationZ = astroArrowRotationState.value }
                    )
                }
            }

            // 2. Immediate Plain-French Verdict Banner (always visible)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(nightReport.verdictColor.copy(alpha = 0.10f))
                    .border(1.dp, nightReport.verdictColor.copy(alpha = 0.32f), RoundedCornerShape(14.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = nightReport.verdictTitle,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.5.sp
                    ),
                    color = nightReport.verdictColor.readableOnSurface(ext.isDark)
                )
                Text(
                    text = nightReport.verdictSubtitle,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp
                    ),
                    color = ext.textPrimary
                )
                val isBlockedWindow = nightReport.bestWindowLabel.contains("bouché", ignoreCase = true) ||
                    nightReport.bestWindowLabel.contains("indisponibles", ignoreCase = true) ||
                    nightReport.bestWindowLabel.contains("overcast", ignoreCase = true) ||
                    nightReport.bestWindowLabel.contains("unavailable", ignoreCase = true)
                val windowPillBg = if (ext.isDark) Color(0xFF0C1428) else Color(0xD9FFFFFF)
                val windowPillBorder = if (isBlockedWindow) {
                    Color(0xFFEF4444).copy(alpha = 0.35f)
                } else {
                    WeatherAmber.copy(alpha = 0.35f)
                }
                val windowAccentColor = when {
                    isBlockedWindow && ext.isDark -> Color(0xFFFCA5A5)
                    isBlockedWindow -> Color(0xFFB91C1C)
                    ext.isDark -> Color(0xFFFDE68A)
                    else -> Color(0xFFB45309)
                }
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(windowPillBg)
                        .border(1.dp, windowPillBorder, RoundedCornerShape(8.dp))
                        .padding(horizontal = 9.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Schedule,
                        contentDescription = null,
                        tint = windowAccentColor,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = nightReport.bestWindowLabel,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp
                        ),
                        color = windowAccentColor
                    )
                }
            }

            // 3. Detailed Real Night Sky Breakdown
            AnimatedVisibility(
                visible = showAstroDetails,
                enter = IosMotion.AccordionEnter,
                exit = IosMotion.AccordionExit
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // 3A. 2x2 Clear Everyday Verdicts ("Que peut-on voir cette nuit ?")
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = tr("QUE VOIR CETTE NUIT ?", "WHAT TO SEE TONIGHT"),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp,
                                letterSpacing = 0.8.sp
                            ),
                            color = ext.textSecondary
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            AstroVerdictTile(
                                icon = Icons.Rounded.Stars,
                                verdict = nightReport.starsVerdict,
                                modifier = Modifier.weight(1f)
                            )
                            AstroVerdictTile(
                                icon = Icons.Rounded.AutoAwesome,
                                verdict = milkyWayTileVerdict,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            AstroVerdictTile(
                                icon = Icons.Rounded.NightlightRound,
                                verdict = nightReport.planetsVerdict,
                                modifier = Modifier.weight(1f)
                            )
                            AstroVerdictTile(
                                icon = Icons.Rounded.Public,
                                verdict = nightReport.eventsVerdict,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    // 3B. Dedicated Milky Way & Light Pollution (Bortle) Card
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (ext.isDark) Color(0xFF131D36) else ext.subtleSurface)
                            .border(1.dp, Color(0xFF818CF8).copy(alpha = 0.28f), RoundedCornerShape(14.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AutoAwesome,
                                    contentDescription = null,
                                    tint = nightReport.milkyWay.color.readableOnSurface(ext.isDark),
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = tr("Voie lactée cette nuit", "Milky Way tonight"),
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp
                                    ),
                                    color = ext.textPrimary
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(nightReport.milkyWay.color.copy(alpha = 0.18f))
                                    .padding(horizontal = 7.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = nightReport.milkyWay.badge,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 10.sp
                                    ),
                                    color = nightReport.milkyWay.color.readableOnSurface(ext.isDark),
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }

                        Text(
                            text = nightReport.milkyWay.headline,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp
                            ),
                            color = ext.textPrimary
                        )
                        Text(
                            text = nightReport.milkyWay.detail,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 11.sp,
                                lineHeight = 15.5.sp
                            ),
                            color = ext.textSecondary
                        )

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(ext.divider)
                        )

                        // Light pollution (Bortle) in plain French
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Stars,
                                    contentDescription = null,
                                    tint = nightReport.bortle.badgeColor.readableOnSurface(ext.isDark),
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = nightReport.bortle.title,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp
                                    ),
                                    color = nightReport.bortle.badgeColor.readableOnSurface(ext.isDark)
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(ext.accentCyan.copy(alpha = 0.14f))
                                    .padding(horizontal = 7.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = nightReport.bortle.sqm,
                                    maxLines = 1,
                                    softWrap = false,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 9.5.sp
                                    ),
                                    color = ext.accentCyan
                                )
                            }
                        }
                        Text(
                            text = nightReport.bortlePlainGuide,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 11.sp,
                                lineHeight = 15.sp
                            ),
                            color = ext.textSecondary
                        )
                    }

                    // 3B-bis. Interactive Global VIIRS Light-Pollution "Spot Astro" Map
                    AstroSpotMapCard(
                        city = city,
                        refreshKey = current.timeFormatted
                    )

                    // 3C. Visible Naked-Eye Planets Tonight (Real NASA JPL J2000 Ephemeris)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(ext.subtleSurface)
                            .border(1.dp, ext.cardBorder, RoundedCornerShape(14.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = tr("Planètes visibles à l'œil nu", "Naked-eye planets tonight"),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.5.sp
                                ),
                                color = ext.textPrimary
                            )
                            Text(
                                text = run {
                                    val count = nightReport.visiblePlanets.size
                                    if (count == 0) tr("Aucune", "None")
                                    else tr("$count visible${if (count > 1) "s" else ""}", "$count visible")
                                },
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 10.sp
                                ),
                                color = ext.accentCyan
                            )
                        }

                        if (nightReport.visiblePlanets.isEmpty()) {
                            Text(
                                text = tr(
                                    "Aucune planète brillante bien placée au-dessus de l'horizon cette nuit.",
                                    "No bright planets well placed above the horizon tonight."
                                ),
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                                color = ext.textSecondary
                            )
                        } else {
                            nightReport.visiblePlanets.forEach { planet ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        modifier = Modifier.weight(1f),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(9.dp)
                                                .clip(CircleShape)
                                                .background(planetDotColor(planet.name))
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Column {
                                            Text(
                                                text = planet.name,
                                                style = MaterialTheme.typography.bodySmall.copy(
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 12.sp
                                                ),
                                                color = ext.textPrimary
                                            )
                                            Text(
                                                text = planet.hint,
                                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                                color = ext.textSecondary
                                            )
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            text = planet.periodLabel,
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 10.5.sp
                                            ),
                                            color = ext.accentCyan
                                        )
                                        Text(
                                            text = "${planet.compassDirection} • max ${planet.maxAltitudeDeg}°",
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                            color = ext.textSecondary
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // 3D. Real Nighttime Weather Conditions (Cloud Layers, Real Moon Rise/Set, Dew & Visibility)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(ext.subtleSurface)
                            .border(1.dp, ext.cardBorder, RoundedCornerShape(14.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        AstroConditionRow(
                            icon = Icons.Rounded.Cloud,
                            iconTint = ext.accentCyan,
                            label = tr("Nuages cette nuit (${activeSource.localizedShortName()})", "Clouds tonight (${activeSource.localizedShortName()})"),
                            value = nightReport.clouds.plainSummary,
                            subValue = nightReport.clouds.layersDetail
                        )
                        AstroConditionRow(
                            icon = Icons.Rounded.NightlightRound,
                            iconTint = if (ext.isDark) Color(0xFFA5B4FC) else Color(0xFF4F46E5),
                            label = tr("Lune cette nuit", "Moon tonight"),
                            value = nightReport.moonTonightSummary
                        )
                        val dewTint = if (nightReport.isDewRisk) WeatherAmber.readableOnSurface(ext.isDark) else ext.accentCyan
                        AstroConditionRow(
                            icon = Icons.Rounded.WaterDrop,
                            iconTint = dewTint,
                            label = tr("Transparence de l'air & Buée", "Air transparency & Dew"),
                            value = nightReport.airTransparencySummary,
                            valueColor = if (nightReport.isDewRisk) WeatherAmber.readableOnSurface(ext.isDark) else ext.textPrimary
                        )
                    }

                    // 3E. Unified Real Night Timeline (Twilight + Meeus Moon + Hourly Clouds), NOAA Kp Auroras & IMO Meteors
                    DeepSkyAndSpaceWeatherPanel(
                        nightReport = nightReport,
                        spaceWeather = spaceWeather,
                        city = city
                    )

                    // 3F. Clear Transparent Scientific Sources (crisp dark/light contrast)
                    val sourcesBg = if (ext.isDark) Color(0xFF0E172E) else ext.subtleSurface
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(sourcesBg)
                            .border(1.dp, ext.cardBorder, RoundedCornerShape(12.dp))
                            .padding(11.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.Info,
                                contentDescription = tr("Sources des données", "Data sources"),
                                tint = ext.accentCyan,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = tr("Sources vérifiées", "Verified sources"),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 10.5.sp
                                ),
                                color = ext.textPrimary
                            )
                        }
                        nightReport.sourcesLines.forEach { sourceLine ->
                            Text(
                                text = "• $sourceLine",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.sp,
                                    lineHeight = 14.sp
                                ),
                                color = ext.textSecondary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AstroVerdictTile(
    icon: ImageVector,
    verdict: NightTargetVerdict,
    modifier: Modifier = Modifier
) {
    val ext = LocalExtendedColors.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(ext.subtleSurface)
            .border(1.dp, verdict.color.copy(alpha = 0.28f), RoundedCornerShape(12.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = verdict.color.readableOnSurface(ext.isDark),
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = verdict.title,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp
                    ),
                    color = ext.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(verdict.color.copy(alpha = 0.16f))
                .padding(horizontal = 6.dp, vertical = 2.dp)
        ) {
            Text(
                text = verdict.badge,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 9.5.sp
                ),
                color = verdict.color.readableOnSurface(ext.isDark),
                maxLines = 1,
                softWrap = false
            )
        }
        Text(
            text = verdict.summary,
            style = MaterialTheme.typography.bodySmall.copy(
                fontSize = 10.5.sp,
                lineHeight = 14.sp
            ),
            color = ext.textSecondary,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun AstroConditionRow(
    icon: ImageVector,
    iconTint: Color,
    label: String,
    value: String,
    subValue: String? = null,
    valueColor: Color? = null
) {
    val ext = LocalExtendedColors.current
    val resolvedValueColor = valueColor ?: ext.textPrimary
    Row(verticalAlignment = Alignment.Top) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(iconTint.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = iconTint,
                modifier = Modifier.size(15.dp)
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                color = ext.textSecondary
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.5.sp,
                    lineHeight = 15.5.sp
                ),
                color = resolvedValueColor
            )
            if (subValue != null) {
                Text(
                    text = subValue,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = ext.textTertiary
                )
            }
        }
    }
}

private fun planetDotColor(planetName: String): Color = when {
    planetName.contains("Vénus", ignoreCase = true) || planetName.contains("Venus", ignoreCase = true) -> Color(0xFFFEF08A)
    planetName.contains("Mars", ignoreCase = true) -> Color(0xFFFB923C)
    planetName.contains("Jupiter", ignoreCase = true) -> Color(0xFFFDE68A)
    planetName.contains("Saturn", ignoreCase = true) -> Color(0xFFFBBF24)
    else -> Color(0xFF93C5FD)
}

enum class BortleSource { ATLAS, ESTIMATE, PENDING, UNAVAILABLE, FICTIONAL }

@androidx.compose.runtime.Immutable
data class BortleProfile(
    val bortleClass: Int,
    val title: String,
    val sqm: String,
    val summary: String,
    val badgeColor: Color,
    val scorePenalty: Double,
    val source: BortleSource = BortleSource.ESTIMATE,
    /** Ratio artificial / natural sky brightness from the satellite atlas (null when not measured). */
    val lightPollutionIndex: Double? = null,
    val atlasYear: Int? = null,
    val atlasZone: String? = null
)

private fun haversineDistanceKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val r = 6371.0
    val dLat = Math.toRadians(lat2 - lat1)
    val dLon = Math.toRadians(lon2 - lon1)
    val a = kotlin.math.sin(dLat / 2) * kotlin.math.sin(dLat / 2) +
            kotlin.math.cos(Math.toRadians(lat1)) * kotlin.math.cos(Math.toRadians(lat2)) *
            kotlin.math.sin(dLon / 2) * kotlin.math.sin(dLon / 2)
    val c = 2 * kotlin.math.atan2(kotlin.math.sqrt(a), kotlin.math.sqrt(1 - a))
    return r * c
}

private val BORTLE_CLASS9_CITIES = setOf(
    "paris", "tokyo", "new york", "londres", "london", "madrid", "barcelone", "barcelona",
    "rome", "roma", "milan", "milano", "berlin", "amsterdam", "bruxelles", "brussels",
    "dubaï", "dubai", "alger", "casablanca", "montréal", "montreal", "le caire", "cairo",
    "los angeles", "chicago", "séoul", "seoul", "shanghai", "hong kong", "singapour", "singapore",
    "mexico", "são paulo", "istanbul", "moscou", "moscow", "athènes", "athens", "lisbonne", "lisbon"
)
private val BORTLE_CLASS8_CITIES = setOf(
    "lyon", "marseille", "lille", "rouen", "toulouse", "bordeaux", "nice", "nantes",
    "strasbourg", "montpellier", "rennes", "grenoble", "toulon", "roubaix", "tourcoing",
    "saint-denis", "argenteuil", "montreuil", "boulogne", "boulogne-billancourt", "nanterre", "créteil", "creteil",
    "tunis", "rabat", "oran", "marrakech", "dakar", "abidjan", "monaco", "genève", "geneve", "geneva",
    "saint-étienne", "saint-etienne", "mulhouse", "aix-en-provence", "cannes", "antibes"
)
private val BORTLE_CLASS7_CITIES = setOf(
    "cergy", "pontoise", "creil", "amiens", "reims", "dijon", "angers", "nîmes", "nimes",
    "clermont-ferrand", "tours", "orléans", "orleans", "metz", "nancy", "caen", "brest",
    "le havre", "versailles", "le mans", "perpignan", "besançon", "besancon", "limoges",
    "poitiers", "pau", "avignon", "annecy", "la rochelle", "biarritz", "bayonne", "valence",
    "chambéry", "chambery", "dunkerque", "valenciennes", "troyes", "meaux", "melun", "évry", "evry",
    "lausanne", "luxembourg", "tanger", "agadir", "fort-de-france", "pointe-à-pitre", "pointe-a-pitre"
)
private val BORTLE_CLASS6_CITIES = setOf(
    "beauvais", "compiègne", "compiegne", "chantilly", "nogent-sur-oise", "arras", "calais",
    "saint-quentin", "chartres", "évreux", "evreux", "blois", "bourges", "colmar", "béziers", "beziers",
    "carcassonne", "tarbes", "lorient", "vannes", "quimper", "saint-malo", "saint-brieuc",
    "cherbourg", "ajaccio", "bastia", "soissons", "laon", "deauville"
)
private val BORTLE_CLASS5_CITIES = setOf(
    "méru", "meru", "senlis", "chambly", "bornel", "l'isle-adam", "persan", "clermont",
    "gouvieux", "noyon", "gisors", "chamonix"
)
private val BORTLE_CLASS4_TOWNS = setOf(
    "amblainville", "andeville", "noailles", "chaumont-en-vexin"
)

private fun matchesMappedCityName(nameLower: String, citySet: Set<String>): Boolean {
    val clean = nameLower.substringBefore("(").substringBefore(",").trim()
    return clean in citySet
}

/**
 * Resolves the light-pollution profile of a city, in order of reliability:
 *  1. REAL satellite atlas value (D. Lorenz World Atlas, NOAA VIIRS) when already downloaded/cached;
 *  2. local Falchi-2016 based estimate for known cities while the atlas loads (or offline);
 *  3. honest "loading" / "unavailable" state — never a fabricated Bortle class.
 */
internal fun resolveBortleProfile(
    city: fr.meteomeru.app.data.model.CityLocation,
    atlas: fr.meteomeru.app.data.api.LightPollutionAtlasService.SkyBrightnessSample? = null,
    atlasPending: Boolean = false
): BortleProfile {
    if (city.id.startsWith("egg_")) return resolveHeuristicBortleProfile(city)
    if (atlas != null) return atlasBortleProfile(city, atlas)
    val heuristic = resolveHeuristicBortleProfile(city)
    if (heuristic.bortleClass > 0) return heuristic
    return if (atlasPending) {
        BortleProfile(
            bortleClass = 0,
            title = AppStrings.tr("Pollution lumineuse : analyse en cours…", "Light pollution: analyzing…"),
            sqm = AppStrings.tr("Atlas satellite…", "Satellite atlas…"),
            summary = AppStrings.tr(
                "Téléchargement de la mesure satellite de pollution lumineuse pour ${city.name}.",
                "Downloading satellite light-pollution reading for ${city.name}."
            ),
            badgeColor = Color(0xFF94A3B8),
            scorePenalty = 0.0,
            source = BortleSource.PENDING
        )
    } else {
        heuristic
    }
}

/**
 * Converts the atlas zenith brightness into an INDICATIVE Bortle class. Mapping follows the atlas author's
 * own comparison with U.S. National Park Service sky surveys (yellow zones are most often Bortle 5,
 * orange most often Bortle 6) rather than the over-optimistic correspondences found online.
 */
private fun atlasBortleProfile(
    city: fr.meteomeru.app.data.model.CityLocation,
    atlas: fr.meteomeru.app.data.api.LightPollutionAtlasService.SkyBrightnessSample
): BortleProfile {
    val zone = atlas.zone
    val bortleClass = atlas.bortleClass
    val label = when (bortleClass) {
        1 -> AppStrings.tr("Ciel noir exceptionnel", "Exceptional dark sky")
        2 -> AppStrings.tr("Ciel très sombre", "Truly dark sky")
        3 -> AppStrings.tr("Ciel rural sombre", "Dark rural sky")
        4 -> AppStrings.tr("Transition rurale", "Rural transition")
        5 -> AppStrings.tr("Ciel périurbain", "Suburban sky")
        6 -> AppStrings.tr("Banlieue lumineuse", "Bright suburb")
        7 -> AppStrings.tr("Transition urbaine", "Urban transition")
        8 -> AppStrings.tr("Ciel urbain dense", "City sky")
        else -> AppStrings.tr("Hyper-centre urbain", "Inner-city sky")
    }
    val badgeColor = when (bortleClass) {
        1, 2, 3 -> Color(0xFF10B981)
        4 -> Color(0xFF22C55E)
        5 -> Color(0xFF84CC16)
        6 -> Color(0xFFEAB308)
        7 -> Color(0xFFF59E0B)
        8 -> Color(0xFFF97316)
        else -> Color(0xFFEF4444)
    }
    val scorePenalty = when (bortleClass) {
        1 -> -0.4
        2 -> -0.3
        3 -> -0.2
        4 -> 0.0
        5 -> 0.6
        6 -> 1.4
        7 -> 2.6
        8 -> 4.2
        else -> 5.6
    }
    val sqmText = String.format(AppStrings.locale, "%.2f", atlas.sqm)
    val lpi = atlas.lightPollutionIndex
    val lpiText = if (lpi < 10.0) String.format(AppStrings.locale, "%.1f", lpi) else lpi.roundToInt().toString()
    return BortleProfile(
        bortleClass = bortleClass,
        title = "$label (≈ Bortle $bortleClass)",
        sqm = "SQM $sqmText • zone $zone",
        summary = AppStrings.tr(
            "Atlas satellite ${atlas.atlasYear} pour ${city.name} : ciel au zénith à $sqmText mag/arcsec², éclairage artificiel ≈ ${lpiText}× la lueur naturelle du ciel.",
            "Satellite atlas ${atlas.atlasYear} for ${city.name}: zenith sky brightness $sqmText mag/arcsec², artificial light ≈ ${lpiText}× natural skyglow."
        ),
        badgeColor = badgeColor,
        scorePenalty = scorePenalty,
        source = BortleSource.ATLAS,
        lightPollutionIndex = lpi,
        atlasYear = atlas.atlasYear,
        atlasZone = zone
    )
}

/**
 * Local fallback estimate (works offline, instant) based on published VIIRS / World Atlas zones
 * (Falchi et al., 2016) for known French & international cities.
 * For unknown cities returns an honest unavailable state (bortleClass = 0) instead of fabricating "Bortle 4".
 */
private fun resolveHeuristicBortleProfile(city: fr.meteomeru.app.data.model.CityLocation): BortleProfile {
    val nameLower = city.name.lowercase(Locale.FRANCE).trim()
    val postal = city.postalCode.trim()
    val deptLower = city.department.lowercase(Locale.FRANCE)
    val isInMetroFrance = city.latitude in 41.0..51.5 && city.longitude in -5.5..10.0
    val isFrenchPostal = isInMetroFrance && postal.length == 5 && postal.all { it.isDigit() }
    val distParisKm = haversineDistanceKm(city.latitude, city.longitude, 48.8566, 2.3522)

    return when {
        // Easter Egg dark-sky locations
        city.id == "egg_atlantide" || city.id == "egg_poudlard" || city.id == "egg_polenord" -> BortleProfile(
            bortleClass = 1,
            title = AppStrings.tr("Classe 1 : Ciel noir fictif (Bortle 1)", "Class 1: Fictional dark sky (Bortle 1)"),
            sqm = "SQM ~21.9 mag/arcsec²",
            summary = AppStrings.tr(
                "Lieu imaginaire / polaire sans pollution lumineuse à ${city.name} (magn. limite ~7.6).",
                "Fictional / polar location with zero light pollution in ${city.name} (limiting mag ~7.6)."
            ),
            badgeColor = Color(0xFF10B981),
            scorePenalty = -0.4,
            source = BortleSource.FICTIONAL
        )

        city.id == "egg_meru3000" -> BortleProfile(
            bortleClass = 3,
            title = AppStrings.tr("Classe 3 : Ciel futuriste (Bortle 3)", "Class 3: Futuristic sky (Bortle 3)"),
            sqm = "SQM ~21.5 mag/arcsec²",
            summary = AppStrings.tr(
                "Scénario futuriste zéro-halo à ${city.name}. Voie Lactée détaillée du zénith à l'horizon.",
                "Futuristic zero-glow scenario in ${city.name}. Detailed Milky Way from zenith to horizon."
            ),
            badgeColor = Color(0xFF10B981),
            scorePenalty = -0.2,
            source = BortleSource.FICTIONAL
        )

        // CLASSE 9 : Hyper-centres métropolitains mondiaux & Paris intra-muros
        // Uses exact city match & French-geo postal guard so "Le Touquet-Paris-Plage", "Venice" or US ZIP 75201 never misclassify!
        (isFrenchPostal && postal.startsWith("75")) ||
                (isInMetroFrance && deptLower.contains("paris (75)")) ||
                distParisKm <= 13.0 ||
                matchesMappedCityName(nameLower, BORTLE_CLASS9_CITIES) -> BortleProfile(
            bortleClass = 9,
            title = AppStrings.tr("Classe 9 : Hyper-centre urbain (Bortle 9 • est.)", "Class 9: Inner-city sky (Bortle 9 • est.)"),
            sqm = "SQM ~17.5 mag/arcsec²",
            summary = AppStrings.tr(
                "Voie Lactée invisible à ${city.name}. Fort dôme lumineux urbain (magn. limite ~3.8–4.0). Seuls la Lune, les planètes brillantes et les étoiles majeures restent accessibles à l'œil nu.",
                "Milky Way invisible in ${city.name}. Strong urban light dome (limiting mag ~3.8–4.0). Only the Moon, bright planets, and major stars remain visible naked-eye."
            ),
            badgeColor = Color(0xFFEF4444),
            scorePenalty = 5.6
        )

        // CLASSE 8 : Grandes métropoles & couronne urbaine dense
        matchesMappedCityName(nameLower, BORTLE_CLASS8_CITIES) ||
                (isFrenchPostal && (
                    postal.startsWith("690") || postal.startsWith("130") || postal.startsWith("590") ||
                        postal.startsWith("760") || postal.startsWith("310") || postal.startsWith("330") ||
                        postal.startsWith("060") || postal.startsWith("440") || postal.startsWith("670") ||
                        postal.startsWith("340") || postal.startsWith("350") || postal.startsWith("92") ||
                        postal.startsWith("93") || postal.startsWith("94")
                    )) ||
                distParisKm <= 23.0 -> BortleProfile(
            bortleClass = 8,
            title = AppStrings.tr("Classe 8 : Ciel urbain dense (Bortle 8 • est.)", "Class 8: City sky (Bortle 8 • est.)"),
            sqm = "SQM ~18.4 mag/arcsec²",
            summary = AppStrings.tr(
                "Fond de ciel fortement blanchi par l'éclairage urbain à ${city.name} (magn. limite ~4.3). Voie Lactée invisible ; observation privilégiée de la Lune, des planètes et des amas brillants au télescope.",
                "Sky strongly washed out by city lighting in ${city.name} (limiting mag ~4.3). Milky Way invisible; best for Moon, planets, and bright clusters."
            ),
            badgeColor = Color(0xFFF97316),
            scorePenalty = 4.2
        )

        // CLASSE 7 : Agglomérations & Pôles périurbains denses
        matchesMappedCityName(nameLower, BORTLE_CLASS7_CITIES) ||
                (isFrenchPostal && (postal.startsWith("950") || postal == "60100" || postal.startsWith("800"))) ||
                distParisKm <= 35.0 -> BortleProfile(
            bortleClass = 7,
            title = AppStrings.tr("Classe 7 : Transition urbaine (Bortle 7 • est.)", "Class 7: Urban transition (Bortle 7 • est.)"),
            sqm = "SQM ~19.2 mag/arcsec²",
            summary = AppStrings.tr(
                "Halo lumineux marqué sur tout l'horizon à ${city.name} (magn. limite ~4.8). Voie Lactée très faible ou indiscernable ; objets Messier brillants accessibles au télescope.",
                "Strong light dome across the horizon in ${city.name} (limiting mag ~4.8). Milky Way very faint or invisible; bright Messier objects accessible by telescope."
            ),
            badgeColor = Color(0xFFF59E0B),
            scorePenalty = 2.6
        )

        // CLASSE 6 : Villes moyennes (Beauvais, Compiègne, Chantilly, ...)
        matchesMappedCityName(nameLower, BORTLE_CLASS6_CITIES) ||
                (isFrenchPostal && (postal == "60000" || postal == "60200" || postal == "60500")) -> BortleProfile(
            bortleClass = 6,
            title = AppStrings.tr("Classe 6 : Banlieue lumineuse (Bortle 6 • est.)", "Class 6: Bright suburb (Bortle 6 • est.)"),
            sqm = "SQM ~19.8 mag/arcsec²",
            summary = AppStrings.tr(
                "Voie Lactée faiblement perceptible au zénith par nuit très transparente à ${city.name} (magn. limite ~5.3). Bon potentiel en planétaire et ciel profond brillant.",
                "Milky Way faintly visible overhead on very clear nights in ${city.name} (limiting mag ~5.3). Good for planets and bright deep-sky targets."
            ),
            badgeColor = Color(0xFFEAB308),
            scorePenalty = 1.4
        )

        // CLASSE 5 : Ciel périurbain (Méru centre, Senlis, couronne 35–48 km de Paris — Falchi 2016)
        matchesMappedCityName(nameLower, BORTLE_CLASS5_CITIES) ||
                (isFrenchPostal && (postal == "60110" || postal == "60300")) ||
                distParisKm <= 48.0 -> BortleProfile(
            bortleClass = 5,
            title = AppStrings.tr("Classe 5 : Ciel périurbain (Bortle 5 • est.)", "Class 5: Suburban sky (Bortle 5 • est.)"),
            sqm = "SQM ~20.4 mag/arcsec²",
            summary = if (distParisKm <= 75.0) {
                AppStrings.tr(
                    "Estimation Falchi/VIIRS pour ${city.name} : Voie Lactée visible au zénith par nuit claire mais halo francilien présent au Sud. La campagne voisine (Vexin/Thelle) descend vers Bortle 4.",
                    "Falchi/VIIRS estimate for ${city.name}: Milky Way visible overhead on clear nights with a southern Paris glow. Nearby countryside (Vexin/Thelle) reaches Bortle 4."
                )
            } else {
                AppStrings.tr(
                    "Estimation périurbaine pour ${city.name} : Voie Lactée perceptible au zénith par nuit transparente, halo lumineux modéré vers les agglomérations voisines.",
                    "Suburban estimate for ${city.name}: Milky Way visible overhead on clear nights, moderate light glow toward nearby towns."
                )
            },
            badgeColor = Color(0xFF84CC16),
            scorePenalty = 0.6
        )

        // CLASSE 4 : Communes rurales identifiées en lisière Vexin / Thelle
        matchesMappedCityName(nameLower, BORTLE_CLASS4_TOWNS) -> BortleProfile(
            bortleClass = 4,
            title = AppStrings.tr("Classe 4 : Transition rurale (Bortle 4 • est.)", "Class 4: Rural transition (Bortle 4 • est.)"),
            sqm = "SQM ~20.9 mag/arcsec²",
            summary = AppStrings.tr(
                "Secteur rural autour de ${city.name} : Voie Lactée visible au zénith par nuit sans Lune, halo modéré vers l'horizon sud (Paris/Cergy).",
                "Rural area around ${city.name}: Milky Way visible overhead on moonless nights, moderate glow toward the southern horizon."
            ),
            badgeColor = Color(0xFF22C55E),
            scorePenalty = 0.0
        )

        // INDISPONIBLE : Ne jamais inventer "Bortle 4 / Voie Lactée bien visible" pour une ville inconnue !
        else -> BortleProfile(
            bortleClass = 0,
            title = AppStrings.tr("Pollution lumineuse : indisponible", "Light pollution: unavailable"),
            sqm = AppStrings.tr("Hors ligne", "Offline"),
            summary = AppStrings.tr(
                "Atlas satellite non téléchargé pour ${city.name} (pas de connexion ou zone hors couverture 65°S–75°N). L'indice repose uniquement sur la météo nocturne (nuages, Lune, humidité et visibilité).",
                "Satellite atlas not downloaded for ${city.name} (offline or outside 65°S–75°N coverage). Score uses night weather only (clouds, Moon, humidity, visibility)."
            ),
            badgeColor = Color(0xFF94A3B8),
            scorePenalty = 0.0,
            source = BortleSource.UNAVAILABLE
        )
    }
}

/**
 * Procedural 3D Moon Sphere with realistic crater textures and accurate convex/concave terminator.
 * For Gibbeuse Croissante (> 50% illumination, fraction < 0.5f), the illuminated yellow surface
 * is strongly convex (bulging to the left) so it never looks like a crescent or straight half-moon.
 */
private fun DrawScope.drawSculptedMoonCached(
    center: Offset,
    radius: Float,
    illumination: Int,
    crescentPath: Path,
    auraBrush: Brush,
    darkBrush: Brush,
    fullLitBrush: Brush,
    phaseLitBrush: Brush,
    newMoonStroke: Stroke
) {
    // Ambient Lunar Aura Glow
    drawCircle(
        brush = auraBrush,
        radius = radius * 1.55f,
        center = center
    )

    // Dark unlit side of the moon (subtle cosmic slate)
    drawCircle(
        brush = darkBrush,
        radius = radius,
        center = center
    )

    when {
        illumination >= 94 -> {
            drawCircle(
                brush = fullLitBrush,
                radius = radius,
                center = center
            )
        }
        illumination <= 6 -> {
            drawCircle(
                color = Color(0xFFE2E8F0).copy(alpha = 0.25f),
                radius = radius,
                center = center,
                style = newMoonStroke
            )
        }
        else -> {
            drawPath(
                path = crescentPath,
                brush = phaseLitBrush
            )
        }
    }

    // Subtle Crater Shadows on the surface
    drawCircle(
        color = Color(0xFF0F172A).copy(alpha = 0.10f),
        radius = radius * 0.18f,
        center = Offset(center.x - radius * 0.22f, center.y - radius * 0.12f)
    )
    drawCircle(
        color = Color(0xFF0F172A).copy(alpha = 0.09f),
        radius = radius * 0.15f,
        center = Offset(center.x + radius * 0.18f, center.y + radius * 0.24f)
    )
    drawCircle(
        color = Color(0xFF0F172A).copy(alpha = 0.08f),
        radius = radius * 0.11f,
        center = Offset(center.x + radius * 0.26f, center.y - radius * 0.20f)
    )
}

object CompanionEphemerisTestHelper {
    fun calculateTestSunTime(sunriseRaw: String, sunsetRaw: String): SunTimeCalculation {
        return calculateSunTime(sunriseRaw, sunsetRaw)
    }
}
