package fr.meteomeru.app.ui.components

import androidx.compose.runtime.Immutable
import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.data.repository.WeatherReportAssembler
import fr.meteomeru.app.util.AppStrings
import java.util.Calendar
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
@Immutable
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
@Immutable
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
        val tz = WeatherReportAssembler.resolveCityTimeZone(
            location = CityLocation(id = "coord", name = "", latitude = latitude, longitude = longitude),
            apiTimezone = timezoneId
        )
        val cal = Calendar.getInstance(tz).apply { timeInMillis = nowMillis }
        val dayOfYear = cal.get(Calendar.DAY_OF_YEAR)
        val noonCal = (cal.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, 12)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val tzOffsetHours = tz.getOffset(noonCal.timeInMillis) / 3_600_000.0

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
@Immutable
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
        val tz = WeatherReportAssembler.resolveCityTimeZone(
            location = CityLocation.MERU,
            apiTimezone = fallbackTimeZoneId
        )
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

    val progress = if (isPolarEqual) {
        0.5f
    } else if (isDaytime) {
        ((effectiveCurrentMins - sunriseMins).toFloat() / totalDayMins.toFloat()).coerceIn(0f, 1f)
    } else if (!wrapsPastMidnight && currentMins > sunsetMins) {
        1.0f
    } else {
        0.0f
    }

    val totalNightMins = (24 * 60 - totalDayMins).coerceAtLeast(60)
    val nightProgress = when {
        isPolarEqual -> 0.5f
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

object CompanionEphemerisTestHelper {
    fun calculateTestSunTime(sunriseRaw: String, sunsetRaw: String): SunTimeCalculation {
        return calculateSunTime(sunriseRaw, sunsetRaw)
    }
}
