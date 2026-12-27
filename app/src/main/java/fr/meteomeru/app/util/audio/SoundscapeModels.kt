package fr.meteomeru.app.util

import androidx.compose.runtime.Immutable
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Real-time playback state of the 4-layer weather DSP audio engine.
 */
enum class AudioPlaybackStatus(val label: String) {
    IDLE("En veille"),
    PLAYING("Lecture 4 couches • 32 kHz"),
    DUCKED("Volume atténué (AudioFocus)"),
    PAUSED_FOCUS("En pause (AudioFocus)"),
    PAUSED_BACKGROUND("En pause (arrière-plan)"),
    ERROR("Indisponible");

    fun localizedLabel(): String = when (this) {
        IDLE -> AppStrings.tr("En veille", "Standby")
        PLAYING -> AppStrings.tr("Lecture 4 couches • 32 kHz", "Playing 4 layers • 32 kHz")
        DUCKED -> AppStrings.tr("Volume atténué (AudioFocus)", "Ducked (AudioFocus)")
        PAUSED_FOCUS -> AppStrings.tr("En pause (AudioFocus)", "Paused (AudioFocus)")
        PAUSED_BACKGROUND -> AppStrings.tr("En pause (arrière-plan)", "Paused (background)")
        ERROR -> AppStrings.tr("Indisponible", "Unavailable")
    }
}

/**
 * Spatial acoustics perspective applied by the DSP engine.
 */
enum class AudioAcousticsMode(val label: String, val subtitle: String) {
    EXTERIOR("Extérieur", "Air libre et perspective naturelle ouverte"),
    WINDOW("Près d'une fenêtre", "Gouttes sur vitre et résonance intérieure douce"),
    SHELTERED("Sous abri", "Filtre doux chaleureux, effet vitre & toiture");

    fun localizedLabel(): String = when (this) {
        EXTERIOR -> AppStrings.tr("Extérieur", "Outdoors")
        WINDOW -> AppStrings.tr("Près d'une fenêtre", "By a window")
        SHELTERED -> AppStrings.tr("Sous abri", "Sheltered")
    }

    fun localizedSubtitle(): String = when (this) {
        EXTERIOR -> AppStrings.tr("Air libre et perspective naturelle ouverte", "Open air and natural spatial perspective")
        WINDOW -> AppStrings.tr("Gouttes sur vitre et résonance intérieure douce", "Raindrops on glass and gentle indoor resonance")
        SHELTERED -> AppStrings.tr("Filtre doux chaleureux, effet vitre & toiture", "Warm soft low-pass filter, window & roof acoustics")
    }

    companion object {
        fun fromKey(key: String?): AudioAcousticsMode =
            entries.firstOrNull { it.name == key } ?: EXTERIOR
    }
}

/**
 * Layer 1: outdoor atmospheric bed consistent with time of day, season, and temperature.
 */
enum class AtmosphericBedType(val label: String) {
    COOL_NIGHT_AIR("Nuit fraîche • Air calme"),
    MILD_NIGHT_CRICKETS("Nuit douce • Grillons discrets"),
    DRY_MILD_DAY("Air extérieur apaisant"),
    FOG_MIST_HUSH("Brume ouatée"),
    WINTER_SNOW_HUSH("Silence neigeux feutré");

    fun localizedLabel(): String = when (this) {
        COOL_NIGHT_AIR -> AppStrings.tr("Nuit fraîche • Air calme", "Cool night • Calm air")
        MILD_NIGHT_CRICKETS -> AppStrings.tr("Nuit douce • Grillons discrets", "Mild night • Gentle crickets")
        DRY_MILD_DAY -> AppStrings.tr("Air extérieur apaisant", "Soothing outdoor air")
        FOG_MIST_HUSH -> AppStrings.tr("Brume ouatée", "Muffled mist")
        WINTER_SNOW_HUSH -> AppStrings.tr("Silence neigeux feutré", "Hushed snowy stillness")
    }
}

/**
 * Layer 3: continuous precipitation texture synthesized in DSP.
 */
enum class PrecipitationAudioType(val label: String) {
    NONE("Sec"),
    DRIZZLE("Bruine fine"),
    RAIN("Pluie régulière"),
    HEAVY_RAIN("Pluie battante"),
    SLEET_HAIL("Grésil / Grêle"),
    SNOW("Neige feutrée");

    fun localizedLabel(): String = when (this) {
        NONE -> AppStrings.tr("Sec", "Dry")
        DRIZZLE -> AppStrings.tr("Bruine fine", "Light drizzle")
        RAIN -> AppStrings.tr("Pluie régulière", "Steady rain")
        HEAVY_RAIN -> AppStrings.tr("Pluie battante", "Heavy rain")
        SLEET_HAIL -> AppStrings.tr("Grésil / Grêle", "Sleet / Hail")
        SNOW -> AppStrings.tr("Neige feutrée", "Soft snow")
    }
}

/**
 * Per-layer user mixer multipliers for the 4-layer weather soundscape.
 * Each level is clamped to `[0f, 1.5f]` via [clamped].
 */
@Immutable
data class SoundscapeLayerMix(
    val bedLevel: Float = 1f,
    val windLevel: Float = 1f,
    val precipLevel: Float = 1f,
    val eventsLevel: Float = 1f
) {
    fun clamped(): SoundscapeLayerMix = SoundscapeLayerMix(
        bedLevel = if (bedLevel.isFinite()) bedLevel.coerceIn(0f, 1.5f) else 1f,
        windLevel = if (windLevel.isFinite()) windLevel.coerceIn(0f, 1.5f) else 1f,
        precipLevel = if (precipLevel.isFinite()) precipLevel.coerceIn(0f, 1.5f) else 1f,
        eventsLevel = if (eventsLevel.isFinite()) eventsLevel.coerceIn(0f, 1.5f) else 1f
    )

    companion object {
        val DEFAULT = SoundscapeLayerMix()
    }
}

/**
 * Real-time 4-layer mix profile derived continuously from actual weather metrics:
 * - Layer 1: Atmospheric bed (never summer crickets on a cool night < 14 °C)
 * - Layer 2: Continuous wind & gusts DSP
 * - Layer 3: Continuous precipitation (intensity, density, Exterior / Window / Sheltered)
 * - Layer 4: Stochastic events (2-phase stereo thunder during storms, birds in mild dry low-wind day, sparse drops)
 */
@Immutable
data class SoundscapeMixProfile(
    // Layer 1 — Atmospheric bed
    val bedType: AtmosphericBedType = AtmosphericBedType.DRY_MILD_DAY,
    val bedGain: Float = 0.16f,
    val cricketGain: Float = 0f,
    // Layer 2 — Wind & gusts
    val windGain: Float = 0.04f,
    val windCutoffHz: Float = 240f,
    val gustIntensity: Float = 0.08f,
    val gustRateHz: Float = 0.10f,
    // Layer 3 — Precipitation
    val precipType: PrecipitationAudioType = PrecipitationAudioType.NONE,
    val precipGain: Float = 0f,
    val precipDensity: Float = 0f,
    val acousticsMode: AudioAcousticsMode = AudioAcousticsMode.EXTERIOR,
    val lowPassHz: Float = 8200f,
    val shelterResonance: Float = 0f,
    val windowGlassImpact: Float = 0f,
    // Layer 4 — Stochastic events
    val thunderEnabled: Boolean = false,
    val thunderMinIntervalSec: Float = 12f,
    val thunderMaxIntervalSec: Float = 35f,
    val birdsEnabled: Boolean = false,
    val sparseDropsEnabled: Boolean = false,
    // Source metrics for live UI display
    val temperatureC: Double = 14.0,
    val windSpeedKmh: Double = 8.0,
    val windGustsKmh: Double = 12.0,
    val precipitationMm: Double = 0.0,
    val isDay: Boolean = true,
    val weatherCode: Int = 1
) {
    /**
     * Human-readable live summary of active soundscape layers for the Settings UI.
     */
    fun activeLayersSummary(
        windUnit: WindSpeedUnit = WeatherPreferencesManager.unitsFlow.value.windSpeed
    ): String {
        val parts = mutableListOf<String>()

        when (precipType) {
            PrecipitationAudioType.NONE -> {
                parts += bedType.localizedLabel()
            }
            PrecipitationAudioType.SNOW -> {
                parts += if (precipitationMm >= 0.1) {
                    AppStrings.tr(
                        "Neige ${formatFrenchDecimal(precipitationMm)} mm/h",
                        "Snow ${String.format(AppStrings.locale, "%.1f", precipitationMm)} mm/h"
                    )
                } else {
                    precipType.localizedLabel()
                }
            }
            PrecipitationAudioType.SLEET_HAIL -> {
                parts += if (precipitationMm >= 0.1) {
                    AppStrings.tr(
                        "Grésil ${formatFrenchDecimal(precipitationMm)} mm/h",
                        "Sleet ${String.format(AppStrings.locale, "%.1f", precipitationMm)} mm/h"
                    )
                } else {
                    precipType.localizedLabel()
                }
            }
            PrecipitationAudioType.DRIZZLE,
            PrecipitationAudioType.RAIN,
            PrecipitationAudioType.HEAVY_RAIN -> {
                parts += if (precipitationMm >= 0.1) {
                    AppStrings.tr(
                        "Pluie ${formatFrenchDecimal(precipitationMm)} mm/h",
                        "Rain ${String.format(AppStrings.locale, "%.1f", precipitationMm)} mm/h"
                    )
                } else {
                    precipType.localizedLabel()
                }
            }
        }

        if (birdsEnabled) {
            parts += AppStrings.tr("Oiseaux discrets", "Gentle birds")
        }

        if (windGain > 0.005f) {
            val windRound = windSpeedKmh.roundToInt().coerceAtLeast(0)
            val gustRound = windGustsKmh.roundToInt().coerceAtLeast(windRound)
            when {
                gustRound >= 35 -> {
                    val gustLabel = fr.meteomeru.app.ui.util.WeatherFormatters.formatWindSpeed(windGustsKmh.coerceAtLeast(0.0), windUnit)
                    parts += AppStrings.tr("Rafales $gustLabel", "Gusts $gustLabel")
                }
                windRound >= 1 -> {
                    val windLabel = fr.meteomeru.app.ui.util.WeatherFormatters.formatWindSpeed(windSpeedKmh.coerceAtLeast(0.0), windUnit)
                    parts += AppStrings.tr("Vent $windLabel", "Wind $windLabel")
                }
            }
        }

        if (thunderEnabled) {
            parts += AppStrings.tr("Orage", "Storm")
        }

        parts += acousticsMode.localizedLabel()
        return parts.joinToString(" • ")
    }

    companion object {
        private val STORM_CODES = setOf(95, 96, 99)
        private val SLEET_HAIL_CODES = setOf(56, 57, 66, 67, 77)
        private val SNOW_CODES = setOf(71, 73, 75, 85, 86)
        private val HEAVY_RAIN_CODES = setOf(63, 65, 81, 82)
        private val MODERATE_RAIN_CODES = setOf(61, 80)
        private val DRIZZLE_CODES = setOf(51, 53, 55)
        private val FOG_CODES = setOf(45, 48)

        private fun formatFrenchDecimal(value: Double): String =
            String.format(AppStrings.locale, "%.1f", value)

        /**
         * Computes a deterministic, continuous 4-layer profile from live weather metrics.
         */
        fun fromWeather(
            weatherCode: Int,
            isDay: Boolean,
            temperatureC: Double,
            windSpeedKmh: Double,
            windGustsKmh: Double,
            precipitationMm: Double,
            humidity: Int = 65,
            cloudCover: Int? = null,
            acousticsMode: AudioAcousticsMode = AudioAcousticsMode.EXTERIOR
        ): SoundscapeMixProfile {
            val safeTemp = if (temperatureC.isFinite()) temperatureC else 14.0
            val safeWind = (if (windSpeedKmh.isFinite()) windSpeedKmh else 0.0).coerceAtLeast(0.0)
            val safeGusts = maxOf(safeWind, (if (windGustsKmh.isFinite()) windGustsKmh else 0.0).coerceAtLeast(0.0))
            val safePrecip = (if (precipitationMm.isFinite()) precipitationMm else 0.0).coerceAtLeast(0.0)
            val safeHumidity = humidity.coerceIn(0, 100)
            val effectiveCloudCover = (cloudCover ?: estimateCloudCoverFromWmo(weatherCode)).coerceIn(0, 100)

            val isStorm = weatherCode in STORM_CODES
            val isSleetHail = weatherCode in SLEET_HAIL_CODES
            val isSnow = weatherCode in SNOW_CODES
            val isFog = weatherCode in FOG_CODES
            val isHeavyRain = weatherCode in HEAVY_RAIN_CODES || (isStorm && safePrecip >= 1.5) || safePrecip >= 2.2
            val isModerateRain = weatherCode in MODERATE_RAIN_CODES || safePrecip >= 0.6
            val isDrizzle = weatherCode in DRIZZLE_CODES || safePrecip >= 0.1

            // --- Layer 3: Continuous precipitation ---
            val precipType: PrecipitationAudioType
            val precipGain: Float
            val precipDensity: Float
            when {
                isSleetHail -> {
                    precipType = PrecipitationAudioType.SLEET_HAIL
                    val intensity = ((safePrecip / 4.0).coerceIn(0.25, 1.0)).toFloat()
                    precipGain = 0.42f + 0.36f * intensity
                    precipDensity = 0.45f + 0.40f * intensity
                }
                isSnow -> {
                    precipType = PrecipitationAudioType.SNOW
                    val intensity = ((safePrecip / 2.5).coerceIn(0.25, 1.0)).toFloat()
                    precipGain = 0.24f + 0.28f * intensity
                    precipDensity = 0.25f + 0.35f * intensity
                }
                isHeavyRain || isStorm -> {
                    precipType = PrecipitationAudioType.HEAVY_RAIN
                    val intensity = ((safePrecip / 5.0).coerceIn(0.35, 1.0)).toFloat()
                    precipGain = 0.62f + 0.33f * intensity
                    precipDensity = 0.65f + 0.35f * intensity
                }
                isModerateRain -> {
                    precipType = PrecipitationAudioType.RAIN
                    val intensity = (((safePrecip - 0.4) / 2.0).coerceIn(0.20, 1.0)).toFloat()
                    precipGain = 0.34f + 0.30f * intensity
                    precipDensity = 0.38f + 0.32f * intensity
                }
                isDrizzle -> {
                    precipType = PrecipitationAudioType.DRIZZLE
                    val intensity = ((safePrecip / 0.8).coerceIn(0.15, 1.0)).toFloat()
                    precipGain = 0.16f + 0.22f * intensity
                    precipDensity = 0.16f + 0.24f * intensity
                }
                else -> {
                    precipType = PrecipitationAudioType.NONE
                    precipGain = 0f
                    precipDensity = 0f
                }
            }

            // --- Layer 1: Coherent atmospheric bed ---
            val isDry = precipType == PrecipitationAudioType.NONE && safePrecip < 0.1
            val bedType: AtmosphericBedType
            val bedGain: Float
            val cricketGain: Float
            when {
                isSnow -> {
                    bedType = AtmosphericBedType.WINTER_SNOW_HUSH
                    bedGain = 0.09f
                    cricketGain = 0f
                }
                isFog -> {
                    bedType = AtmosphericBedType.FOG_MIST_HUSH
                    bedGain = 0.06f
                    cricketGain = 0f
                }
                !isDay -> {
                    if (safeTemp >= 14.0 && isDry && !isStorm && safeWind < 24.0) {
                        bedType = AtmosphericBedType.MILD_NIGHT_CRICKETS
                        bedGain = 0.025f
                        cricketGain = (((safeTemp - 13.0) / 10.0).coerceIn(0.08, 0.24)).toFloat()
                    } else {
                        bedType = AtmosphericBedType.COOL_NIGHT_AIR
                        bedGain = 0.03f
                        cricketGain = 0f
                    }
                }
                else -> {
                    bedType = AtmosphericBedType.DRY_MILD_DAY
                    val baseDayBed = when {
                        isDry && effectiveCloudCover <= 40 -> 0.022f
                        isDry -> 0.036f
                        else -> 0.042f
                    }
                    val humiditySoftening = if (safeHumidity > 85) 0.008f else 0f
                    bedGain = baseDayBed + humiditySoftening
                    cricketGain = 0f
                }
            }

            // --- Layer 2: Continuous wind & gusts (zero below 10 km/h calm dead-zone) ---
            val effectiveWind = maxOf(safeWind, safeGusts * 0.72)
            val windGain: Float = when {
                effectiveWind < 10.0 -> 0f
                effectiveWind < 25.0 -> (((effectiveWind - 10.0) / 15.0).pow(1.35) * 0.28).toFloat()
                effectiveWind < 50.0 -> (0.28 + ((effectiveWind - 25.0) / 25.0) * 0.44).toFloat()
                else -> (0.72 + ((effectiveWind - 50.0) / 35.0).coerceIn(0.0, 1.0) * 0.20).toFloat()
            }.coerceIn(0f, 0.92f)

            val windCutoffHz: Float = (170.0 + (effectiveWind / 65.0).coerceIn(0.0, 1.0) * 680.0).toFloat()
            val gustDelta = (safeGusts - safeWind).coerceAtLeast(0.0)
            val gustIntensity: Float = (
                (gustDelta / 30.0) * 0.65 +
                    ((safeGusts - 15.0).coerceAtLeast(0.0) / 55.0) * 0.45
                ).coerceIn(0.04, 0.95).toFloat()
            val gustRateHz: Float = (0.075 + (safeGusts / 85.0).coerceIn(0.0, 1.0) * 0.165).toFloat()

            // --- Acoustics: Exterior / Window / Sheltered ---
            val baseExteriorLowPass = when {
                isSnow -> 4600f
                isFog -> 5200f
                else -> 8200f
            }
            val lowPassHz = when (acousticsMode) {
                AudioAcousticsMode.EXTERIOR -> baseExteriorLowPass
                AudioAcousticsMode.WINDOW -> 3600f
                AudioAcousticsMode.SHELTERED -> 1850f
            }
            val shelterResonance = when (acousticsMode) {
                AudioAcousticsMode.EXTERIOR -> 0f
                AudioAcousticsMode.WINDOW -> 0.28f
                AudioAcousticsMode.SHELTERED -> when (precipType) {
                    PrecipitationAudioType.HEAVY_RAIN, PrecipitationAudioType.SLEET_HAIL -> 0.48f
                    PrecipitationAudioType.RAIN, PrecipitationAudioType.DRIZZLE -> 0.34f
                    PrecipitationAudioType.SNOW -> 0.20f
                    PrecipitationAudioType.NONE -> 0.16f
                }
            }
            val windowGlassImpact = when (acousticsMode) {
                AudioAcousticsMode.WINDOW -> 0.65f
                AudioAcousticsMode.EXTERIOR, AudioAcousticsMode.SHELTERED -> 0f
            }

            // --- Layer 4: Stochastic events ---
            val thunderEnabled = isStorm || (!isSnow && !isSleetHail && safeGusts >= 65.0 && safePrecip >= 1.5)
            val birdsEnabled = isDay &&
                isDry &&
                !isFog &&
                !isStorm &&
                !isSnow &&
                safeWind < 20.0 &&
                safeTemp > 5.0
            val sparseDropsEnabled = precipType == PrecipitationAudioType.DRIZZLE || isFog

            return SoundscapeMixProfile(
                bedType = bedType,
                bedGain = bedGain,
                cricketGain = cricketGain,
                windGain = windGain,
                windCutoffHz = windCutoffHz,
                gustIntensity = gustIntensity,
                gustRateHz = gustRateHz,
                precipType = precipType,
                precipGain = precipGain,
                precipDensity = precipDensity,
                acousticsMode = acousticsMode,
                lowPassHz = lowPassHz,
                shelterResonance = shelterResonance,
                windowGlassImpact = windowGlassImpact,
                thunderEnabled = thunderEnabled,
                thunderMinIntervalSec = 8f,
                thunderMaxIntervalSec = 20f,
                birdsEnabled = birdsEnabled,
                sparseDropsEnabled = sparseDropsEnabled,
                temperatureC = safeTemp,
                windSpeedKmh = safeWind,
                windGustsKmh = safeGusts,
                precipitationMm = safePrecip,
                isDay = isDay,
                weatherCode = weatherCode
            )
        }

        /**
         * Converts a manual [WeatherAmbianceType] preset into a realistic 4-layer DSP profile.
         */
        fun fromPreset(
            ambiance: WeatherAmbianceType,
            acousticsMode: AudioAcousticsMode = AudioAcousticsMode.EXTERIOR
        ): SoundscapeMixProfile = when (ambiance) {
            WeatherAmbianceType.SUNNY_MEADOW_BIRDS -> fromWeather(
                weatherCode = 0,
                isDay = true,
                temperatureC = 19.0,
                windSpeedKmh = 2.0,
                windGustsKmh = 4.0,
                precipitationMm = 0.0,
                acousticsMode = acousticsMode
            )
            WeatherAmbianceType.GENTLE_CLOUDY_BREEZE -> fromWeather(
                weatherCode = 3,
                isDay = true,
                temperatureC = 14.0,
                windSpeedKmh = 16.0,
                windGustsKmh = 24.0,
                precipitationMm = 0.0,
                acousticsMode = acousticsMode
            )
            WeatherAmbianceType.LIGHT_RAIN -> fromWeather(
                weatherCode = 53,
                isDay = true,
                temperatureC = 11.0,
                windSpeedKmh = 10.0,
                windGustsKmh = 16.0,
                precipitationMm = 0.4,
                acousticsMode = acousticsMode
            )
            WeatherAmbianceType.HEAVY_RAIN_ROOF -> fromWeather(
                weatherCode = 65,
                isDay = true,
                temperatureC = 12.0,
                windSpeedKmh = 24.0,
                windGustsKmh = 42.0,
                precipitationMm = 3.2,
                acousticsMode = acousticsMode
            ).let { base ->
                if (acousticsMode == AudioAcousticsMode.EXTERIOR) {
                    base.copy(shelterResonance = 0.24f)
                } else {
                    base
                }
            }
            WeatherAmbianceType.HAIL_SLEET_ICE -> fromWeather(
                weatherCode = 77,
                isDay = true,
                temperatureC = 1.0,
                windSpeedKmh = 28.0,
                windGustsKmh = 46.0,
                precipitationMm = 2.0,
                acousticsMode = acousticsMode
            )
            WeatherAmbianceType.DISTANT_THUNDER -> fromWeather(
                weatherCode = 95,
                isDay = true,
                temperatureC = 22.0,
                windSpeedKmh = 32.0,
                windGustsKmh = 54.0,
                precipitationMm = 3.8,
                acousticsMode = acousticsMode
            ).copy(
                thunderEnabled = true,
                thunderMinIntervalSec = 6f,
                thunderMaxIntervalSec = 15f
            )
            WeatherAmbianceType.WIND_TREES -> fromWeather(
                weatherCode = 2,
                isDay = true,
                temperatureC = 13.0,
                windSpeedKmh = 42.0,
                windGustsKmh = 65.0,
                precipitationMm = 0.0,
                acousticsMode = acousticsMode
            )
            WeatherAmbianceType.FOG_VALLEY_MIST -> fromWeather(
                weatherCode = 45,
                isDay = true,
                temperatureC = 6.0,
                windSpeedKmh = 2.0,
                windGustsKmh = 3.0,
                precipitationMm = 0.0,
                acousticsMode = acousticsMode
            )
            WeatherAmbianceType.WINTER_SNOW -> fromWeather(
                weatherCode = 73,
                isDay = true,
                temperatureC = -1.5,
                windSpeedKmh = 22.0,
                windGustsKmh = 36.0,
                precipitationMm = 1.2,
                acousticsMode = acousticsMode
            )
            WeatherAmbianceType.QUIET_NIGHT_ASTRO -> fromWeather(
                weatherCode = 0,
                isDay = false,
                temperatureC = 17.0,
                windSpeedKmh = 2.0,
                windGustsKmh = 3.0,
                precipitationMm = 0.0,
                acousticsMode = acousticsMode
            )
        }

        private fun estimateCloudCoverFromWmo(code: Int): Int = when (code) {
            0 -> 5
            1 -> 25
            2 -> 55
            3 -> 92
            45, 48 -> 95
            else -> 88
        }
    }
}
