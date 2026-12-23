package fr.meteomeru.app.ui.util

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Grain
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Nightlight
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.Thunderstorm
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material.icons.rounded.WbCloudy
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.ui.graphics.vector.ImageVector

import fr.meteomeru.app.util.AppStrings
import fr.meteomeru.app.util.PressureUnit
import fr.meteomeru.app.util.TemperatureUnit
import fr.meteomeru.app.util.WindSpeedUnit
import kotlin.math.roundToInt

object WeatherFormatters {

    // =========================================================================
    // CONVERSIONS & FORMATAGE D'UNITÉS (°C/°F, km/h / m/s / mph, hPa / mmHg)
    // =========================================================================

    fun convertTemperature(tempC: Double, unit: TemperatureUnit): Double = when (unit) {
        TemperatureUnit.CELSIUS -> tempC
        TemperatureUnit.FAHRENHEIT -> tempC * 9.0 / 5.0 + 32.0
    }

    fun convertTemperatureDelta(deltaC: Double, unit: TemperatureUnit): Double = when (unit) {
        TemperatureUnit.CELSIUS -> deltaC
        TemperatureUnit.FAHRENHEIT -> deltaC * 9.0 / 5.0
    }

    fun formatTemperature(
        tempC: Double,
        unit: TemperatureUnit = TemperatureUnit.CELSIUS,
        showUnitSymbol: Boolean = false,
        decimals: Int = 0
    ): String {
        if (!tempC.isFinite()) return "--"
        val convertedRaw = convertTemperature(tempC, unit)
        val zeroThreshold = if (decimals <= 0) 0.5 else 0.5 / Math.pow(10.0, decimals.toDouble())
        val converted = if (kotlin.math.abs(convertedRaw) < zeroThreshold) 0.0 else convertedRaw
        val suffix = if (showUnitSymbol) unit.symbol else "°"
        return if (decimals <= 0) {
            "${converted.roundToInt()}$suffix"
        } else {
            "${String.format(AppStrings.locale, "%.${decimals}f", converted)}$suffix"
        }
    }

    fun formatTemperatureDelta(
        deltaC: Double,
        unit: TemperatureUnit = TemperatureUnit.CELSIUS,
        decimals: Int = 1,
        includeSign: Boolean = true
    ): String {
        if (!deltaC.isFinite()) return "--"
        val rawConverted = convertTemperatureDelta(deltaC, unit)
        val zeroThreshold = if (decimals <= 0) 0.5 else 0.5 / Math.pow(10.0, decimals.toDouble())
        val converted = if (kotlin.math.abs(rawConverted) < zeroThreshold) 0.0 else rawConverted
        val sign = if (includeSign && converted >= 0.0) "+" else ""
        val valueStr = if (decimals <= 0) {
            converted.roundToInt().toString()
        } else {
            String.format(AppStrings.locale, "%.${decimals}f", converted)
        }
        return "$sign$valueStr${unit.symbol}"
    }

    fun convertWindSpeed(kmh: Double, unit: WindSpeedUnit): Double = when (unit) {
        WindSpeedUnit.KMH -> kmh
        WindSpeedUnit.MS -> kmh / 3.6
        WindSpeedUnit.MPH -> kmh * 0.621371
    }

    fun formatWindSpeed(
        kmh: Double,
        unit: WindSpeedUnit = WindSpeedUnit.KMH,
        includeUnit: Boolean = true
    ): String {
        if (!kmh.isFinite()) return "--"
        val convertedRaw = convertWindSpeed(kmh, unit).coerceAtLeast(0.0)
        val zeroThreshold = if (unit == WindSpeedUnit.MS) 0.05 else 0.5
        val converted = if (convertedRaw < zeroThreshold) 0.0 else convertedRaw
        val numberStr = when (unit) {
            WindSpeedUnit.MS -> String.format(AppStrings.locale, "%.1f", converted)
            WindSpeedUnit.KMH, WindSpeedUnit.MPH -> converted.roundToInt().toString()
        }
        return if (includeUnit) "$numberStr ${unit.symbol}" else numberStr
    }

    fun convertPressure(hpa: Double, unit: PressureUnit): Double = when (unit) {
        PressureUnit.HPA -> hpa
        PressureUnit.MMHG -> hpa * 0.750061683
    }

    fun formatPressure(
        hpa: Double,
        unit: PressureUnit = PressureUnit.HPA,
        includeUnit: Boolean = true
    ): String {
        if (!hpa.isFinite()) return "--"
        val converted = convertPressure(hpa, unit)
        val numberStr = converted.roundToInt().toString()
        return if (includeUnit) "$numberStr ${unit.symbol}" else numberStr
    }

    fun formatPressureDelta3h(
        deltaHpa: Double,
        unit: PressureUnit = PressureUnit.HPA
    ): String {
        if (!deltaHpa.isFinite()) return "--"
        val converted = convertPressure(deltaHpa, unit).roundToInt()
        return when {
            converted <= -1 -> "↘ $converted ${unit.symbol}/3h"
            converted >= 1 -> "↗ +$converted ${unit.symbol}/3h"
            else -> AppStrings.tr("→ Stable", "→ Steady")
        }
    }

    private val CLOCK_H_REGEX = Regex("^(\\d{1,2})h(\\d{2})$", RegexOption.IGNORE_CASE)
    private val CLOCK_COLON_REGEX = Regex("^(\\d{1,2}):(\\d{2})$")
    private val HOUR_H_REGEX = Regex("^(\\d{1,2})h$", RegexOption.IGNORE_CASE)
    private val HOUR_COLON_REGEX = Regex("^(\\d{1,2}):00$")

    fun formatLocalizedClock(raw: String, isEn: Boolean = AppStrings.isEn): String {
        val trimmed = raw.trim()
        CLOCK_H_REGEX.matchEntire(trimmed)?.let { m ->
            val h = m.groupValues[1].padStart(2, '0')
            val min = m.groupValues[2]
            return if (isEn) "$h:$min" else "${h}h$min"
        }
        CLOCK_COLON_REGEX.matchEntire(trimmed)?.let { m ->
            val h = m.groupValues[1].padStart(2, '0')
            val min = m.groupValues[2]
            return if (isEn) "$h:$min" else "${h}h$min"
        }
        return raw
    }

    fun formatLocalizedHour(raw: String, isEn: Boolean = AppStrings.isEn): String {
        val trimmed = raw.trim()
        HOUR_H_REGEX.matchEntire(trimmed)?.let { m ->
            val h = m.groupValues[1].padStart(2, '0')
            return if (isEn) "$h:00" else "${h}h"
        }
        HOUR_COLON_REGEX.matchEntire(trimmed)?.let { m ->
            val h = m.groupValues[1].padStart(2, '0')
            return if (isEn) "$h:00" else "${h}h"
        }
        if (CLOCK_H_REGEX.matches(trimmed) || CLOCK_COLON_REGEX.matches(trimmed)) {
            return formatLocalizedClock(trimmed, isEn)
        }
        return raw
    }

    fun getWeatherDescription(code: Int, isDay: Boolean = true): String {
        return when (code) {
            0 -> if (isDay) AppStrings.tr("Plein soleil", "Clear sky") else AppStrings.tr("Nuit claire", "Clear night")
            1 -> if (isDay) AppStrings.tr("Beau temps peu nuageux", "Mainly clear") else AppStrings.tr("Nuit étoilée peu nuageuse", "Mainly clear night")
            2 -> if (isDay) AppStrings.tr("Belles éclaircies", "Partly cloudy") else AppStrings.tr("Ciel nocturne nuageux", "Partly cloudy night")
            3 -> if (isDay) AppStrings.tr("Ciel couvert", "Overcast") else AppStrings.tr("Nuit couverte", "Overcast night")
            45 -> AppStrings.tr("Brouillard", "Fog")
            48 -> AppStrings.tr("Brouillard givrant", "Freezing fog")
            51 -> AppStrings.tr("Pluie très fine", "Light drizzle")
            53 -> AppStrings.tr("Pluie fine", "Moderate drizzle")
            55 -> AppStrings.tr("Pluie fine continue", "Dense drizzle")
            56, 57 -> AppStrings.tr("Pluie fine verglaçante", "Freezing drizzle")
            61 -> AppStrings.tr("Pluie faible", "Light rain")
            63 -> AppStrings.tr("Pluie modérée", "Moderate rain")
            65 -> AppStrings.tr("Fortes pluies", "Heavy rain")
            66, 67 -> AppStrings.tr("Pluie verglaçante", "Freezing rain")
            71 -> AppStrings.tr("Chutes de neige faibles", "Light snow")
            73 -> AppStrings.tr("Chutes de neige", "Moderate snow")
            75 -> AppStrings.tr("Fortes chutes de neige", "Heavy snow")
            77 -> AppStrings.tr("Neige en grains", "Snow grains")
            80 -> AppStrings.tr("Averses éparses", "Light rain showers")
            81 -> AppStrings.tr("Averses soutenues", "Moderate rain showers")
            82 -> AppStrings.tr("Fortes averses", "Heavy rain showers")
            85 -> AppStrings.tr("Averses de neige", "Light snow showers")
            86 -> AppStrings.tr("Fortes averses de neige", "Heavy snow showers")
            95 -> AppStrings.tr("Orage", "Thunderstorm")
            96, 99 -> AppStrings.tr("Orage fort avec grêle", "Thunderstorm with hail")
            else -> AppStrings.tr("Temps variable", "Variable weather")
        }
    }

    fun getWeatherIcon(code: Int, isDay: Boolean = true): ImageVector {
        return when (code) {
            0 -> if (isDay) Icons.Rounded.WbSunny else Icons.Rounded.NightsStay
            1 -> if (isDay) Icons.Rounded.LightMode else Icons.Rounded.Nightlight
            2 -> Icons.Rounded.WbCloudy
            3 -> Icons.Rounded.Cloud
            45, 48 -> Icons.Rounded.Air
            51, 53, 55, 56, 57 -> Icons.Rounded.Grain
            61, 63, 65, 66, 67, 80, 81, 82 -> Icons.Rounded.WaterDrop
            71, 73, 75, 77, 85, 86 -> Icons.Rounded.Grain
            95, 96, 99 -> Icons.Rounded.Thunderstorm
            else -> Icons.Rounded.Cloud
        }
    }

    fun getWindDirectionCardinal(degrees: Int): String {
        val normalized = (degrees % 360 + 360) % 360
        return when {
            normalized in 23..67 -> AppStrings.tr("Nord-Est (NE)", "Northeast (NE)")
            normalized in 68..112 -> AppStrings.tr("Est (E)", "East (E)")
            normalized in 113..157 -> AppStrings.tr("Sud-Est (SE)", "Southeast (SE)")
            normalized in 158..202 -> AppStrings.tr("Sud (S)", "South (S)")
            normalized in 203..247 -> AppStrings.tr("Sud-Ouest (SO)", "Southwest (SW)")
            normalized in 248..292 -> AppStrings.tr("Ouest (O)", "West (W)")
            normalized in 293..337 -> AppStrings.tr("Nord-Ouest (NO)", "Northwest (NW)")
            else -> AppStrings.tr("Nord (N)", "North (N)")
        }
    }

    fun getWindDirectionFullName(degrees: Int): String {
        val normalized = (degrees % 360 + 360) % 360
        return when {
            normalized in 23..67 -> AppStrings.tr("vent de nord-est", "northeast wind")
            normalized in 68..112 -> AppStrings.tr("vent d'est", "east wind")
            normalized in 113..157 -> AppStrings.tr("vent de sud-est", "southeast wind")
            normalized in 158..202 -> AppStrings.tr("vent de sud", "south wind")
            normalized in 203..247 -> AppStrings.tr("vent de sud-ouest", "southwest wind")
            normalized in 248..292 -> AppStrings.tr("vent d'ouest", "west wind")
            normalized in 293..337 -> AppStrings.tr("vent de nord-ouest", "northwest wind")
            else -> AppStrings.tr("vent de nord", "north wind")
        }
    }

    fun getBeaufortScale(windKmh: Double): Pair<String, String> {
        if (!windKmh.isFinite()) return AppStrings.tr("Calme", "Calm") to AppStrings.tr("Donnée indisponible", "Unavailable")
        return when {
            windKmh < 1.0 -> AppStrings.tr("Calme", "Calm") to AppStrings.tr("Fumée monte droit", "Smoke rises vertically")
            windKmh < 6.0 -> AppStrings.tr("Très légère brise", "Light air") to AppStrings.tr("Sensible au visage", "Direction shown by smoke")
            windKmh < 12.0 -> AppStrings.tr("Légère brise", "Light breeze") to AppStrings.tr("Feuilles remuent", "Leaves rustle")
            windKmh < 20.0 -> AppStrings.tr("Petite brise", "Gentle breeze") to AppStrings.tr("Feuilles et brindilles agitées", "Leaves & small twigs move")
            windKmh < 29.0 -> AppStrings.tr("Jolie brise", "Moderate breeze") to AppStrings.tr("Poussière soulevée", "Dust and loose paper raised")
            windKmh < 39.0 -> AppStrings.tr("Bonne brise", "Fresh breeze") to AppStrings.tr("Arbustes balancés", "Small trees sway")
            windKmh < 50.0 -> AppStrings.tr("Vent frais", "Strong breeze") to AppStrings.tr("Grosses branches agitées", "Large branches in motion")
            windKmh < 62.0 -> AppStrings.tr("Grand frais", "High wind") to AppStrings.tr("Marche contre le vent gênée", "Inconvenience walking against wind")
            windKmh < 75.0 -> AppStrings.tr("Coup de vent", "Gale") to AppStrings.tr("Branches brisées", "Twigs break off trees")
            windKmh < 89.0 -> AppStrings.tr("Fort coup de vent", "Strong gale") to AppStrings.tr("Dégâts légers aux toitures", "Slight structural damage")
            windKmh < 103.0 -> AppStrings.tr("Tempête", "Storm") to AppStrings.tr("Arbres déracinés, dégâts importants", "Trees uprooted, widespread damage")
            windKmh < 118.0 -> AppStrings.tr("Violente tempête", "Violent storm") to AppStrings.tr("Dégâts généralisés aux structures", "Extensive structural damage")
            else -> AppStrings.tr("Ouragan", "Hurricane") to AppStrings.tr("Dégâts majeurs, danger extrême", "Extreme danger & major damage")
        }
    }

    /**
     * Parses a formatted clock string (`"08h30"`, `"08:30"`, `"8:30 AM"`, `"20:15"`) into minutes since midnight.
     */
    fun parseClockMinutes(raw: String): Int? {
        val cleaned = raw.trim()
        if (cleaned.isBlank()) return null
        val isPm = cleaned.contains("PM", ignoreCase = true)
        val isAm = cleaned.contains("AM", ignoreCase = true)
        val digitsOnly = cleaned
            .replace("AM", "", ignoreCase = true)
            .replace("PM", "", ignoreCase = true)
            .replace('h', ':', ignoreCase = true)
            .trim()
        val parts = digitsOnly.split(":")
        val rawH = parts.getOrNull(0)?.trim()?.toIntOrNull() ?: return null
        val m = parts.getOrNull(1)?.trim()?.take(2)?.toIntOrNull() ?: 0
        if (m !in 0..59) return null
        val h = when {
            isPm && rawH in 1..11 -> rawH + 12
            isAm && rawH == 12 -> 0
            else -> rawH
        }
        return if (h in 0..23) h * 60 + m else null
    }
}
