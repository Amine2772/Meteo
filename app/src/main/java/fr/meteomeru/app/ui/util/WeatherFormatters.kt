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

import fr.meteomeru.app.util.PressureUnit
import fr.meteomeru.app.util.TemperatureUnit
import fr.meteomeru.app.util.WindSpeedUnit
import java.util.Locale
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
            "${String.format(Locale.FRANCE, "%.${decimals}f", converted)}$suffix"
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
            String.format(Locale.FRANCE, "%.${decimals}f", converted)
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
            WindSpeedUnit.MS -> String.format(Locale.FRANCE, "%.1f", converted)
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
            converted <= -2 -> "↘ $converted ${unit.symbol}/3h"
            converted == -1 -> "↘ -1 ${unit.symbol}/3h"
            converted >= 2 -> "↗ +$converted ${unit.symbol}/3h"
            converted == 1 -> "↗ +1 ${unit.symbol}/3h"
            else -> "→ Stable"
        }
    }

    fun getWeatherDescription(code: Int, isDay: Boolean = true): String {
        return when (code) {
            0 -> if (isDay) "Plein soleil" else "Nuit claire"
            1 -> if (isDay) "Beau temps peu nuageux" else "Nuit étoilée peu nuageuse"
            2 -> if (isDay) "Belles éclaircies" else "Ciel nocturne nuageux"
            3 -> if (isDay) "Ciel couvert" else "Nuit couverte"
            45 -> "Brouillard"
            48 -> "Brouillard givrant"
            51 -> "Pluie très fine"
            53 -> "Pluie fine"
            55 -> "Pluie fine continue"
            56, 57 -> "Pluie fine verglaçante"
            61 -> "Pluie faible"
            63 -> "Pluie modérée"
            65 -> "Fortes pluies"
            66, 67 -> "Pluie verglaçante"
            71 -> "Chutes de neige faibles"
            73 -> "Chutes de neige"
            75 -> "Fortes chutes de neige"
            77 -> "Neige en grains"
            80 -> "Averses éparses"
            81 -> "Averses soutenues"
            82 -> "Fortes averses"
            85 -> "Averses de neige"
            86 -> "Fortes averses de neige"
            95 -> "Orage"
            96, 99 -> "Orage fort avec grêle"
            else -> "Temps variable"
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
            normalized in 23..67 -> "Nord-Est (NE)"
            normalized in 68..112 -> "Est (E)"
            normalized in 113..157 -> "Sud-Est (SE)"
            normalized in 158..202 -> "Sud (S)"
            normalized in 203..247 -> "Sud-Ouest (SO)"
            normalized in 248..292 -> "Ouest (O)"
            normalized in 293..337 -> "Nord-Ouest (NO)"
            else -> "Nord (N)"
        }
    }

    fun getWindDirectionFullName(degrees: Int): String {
        val normalized = (degrees % 360 + 360) % 360
        return when {
            normalized in 23..67 -> "vent de nord-est"
            normalized in 68..112 -> "vent d'est"
            normalized in 113..157 -> "vent de sud-est"
            normalized in 158..202 -> "vent de sud"
            normalized in 203..247 -> "vent de sud-ouest"
            normalized in 248..292 -> "vent d'ouest"
            normalized in 293..337 -> "vent de nord-ouest"
            else -> "vent de nord"
        }
    }

    fun getBeaufortScale(windKmh: Double): Pair<String, String> {
        if (!windKmh.isFinite()) return "Calme" to "Donnée indisponible"
        return when {
            windKmh < 1.0 -> "Calme" to "Fumée monte droit"
            windKmh < 6.0 -> "Très légère brise" to "Sensible au visage"
            windKmh < 12.0 -> "Légère brise" to "Feuilles remuent"
            windKmh < 20.0 -> "Petite brise" to "Feuilles et brindilles agitées"
            windKmh < 29.0 -> "Jolie brise" to "Poussière soulevée"
            windKmh < 39.0 -> "Bonne brise" to "Arbustes balancés"
            windKmh < 50.0 -> "Vent frais" to "Grosses branches agitées"
            windKmh < 62.0 -> "Grand frais" to "Marche contre le vent gênée"
            windKmh < 75.0 -> "Coup de vent" to "Branches brisées"
            windKmh < 89.0 -> "Fort coup de vent" to "Dégâts légers aux toitures"
            windKmh < 103.0 -> "Tempête" to "Arbres déracinés, dégâts importants"
            windKmh < 118.0 -> "Violente tempête" to "Dégâts généralisés aux structures"
            else -> "Ouragan" to "Dégâts majeurs, danger extrême"
        }
    }
}
