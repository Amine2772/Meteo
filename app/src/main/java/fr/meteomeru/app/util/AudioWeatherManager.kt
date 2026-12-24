package fr.meteomeru.app.util

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import android.os.Process
import android.util.Log
import androidx.compose.runtime.Immutable
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.Executors
import kotlin.coroutines.coroutineContext
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * État de lecture temps réel du moteur audio météo 4 couches.
 */
enum class AudioPlaybackStatus(val label: String) {
    IDLE("En veille"),
    PLAYING("Lecture 4 couches • 44,1 kHz"),
    DUCKED("Volume atténué (AudioFocus)"),
    PAUSED_FOCUS("En pause (AudioFocus)"),
    PAUSED_BACKGROUND("En pause (arrière-plan)"),
    ERROR("Indisponible");

    fun localizedLabel(): String = when (this) {
        IDLE -> AppStrings.tr("En veille", "Standby")
        PLAYING -> AppStrings.tr("Lecture 4 couches • 44,1 kHz", "Playing 4 layers • 44.1 kHz")
        DUCKED -> AppStrings.tr("Volume atténué (AudioFocus)", "Ducked (AudioFocus)")
        PAUSED_FOCUS -> AppStrings.tr("En pause (AudioFocus)", "Paused (AudioFocus)")
        PAUSED_BACKGROUND -> AppStrings.tr("En pause (arrière-plan)", "Paused (background)")
        ERROR -> AppStrings.tr("Indisponible", "Unavailable")
    }
}

/**
 * Couche 1 : fond atmosphérique extérieur cohérent selon l'heure, la saison et la température.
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
 * Couche 3 : texture de précipitation continue générée en DSP.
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
 * Profil de mixage temps réel 4 couches calculé en continu à partir des vraies métriques météo.
 * - Couche 1 : Fond atmosphérique (jamais de grillons d'été par nuit fraîche < 12 °C)
 * - Couche 2 : Vent & rafales DSP (continu sur soleil, pluie, neige ou orage)
 * - Couche 3 : Précipitations continues (intensité, densité, perspective Extérieur / Sous abri)
 * - Couche 4 : Événements stochastiques (tonnerre organique 12–35 s uniquement sous orage,
 *              oiseaux discrets uniquement de jour sec doux & peu venté, gouttes éparses)
 */
@Immutable
data class SoundscapeMixProfile(
    // Couche 1 — Fond atmosphérique
    val bedType: AtmosphericBedType = AtmosphericBedType.DRY_MILD_DAY,
    val bedGain: Float = 0.16f,
    val cricketGain: Float = 0f,
    // Couche 2 — Vent & rafales
    val windGain: Float = 0.04f,
    val windCutoffHz: Float = 240f,
    val gustIntensity: Float = 0.08f,
    val gustRateHz: Float = 0.10f,
    // Couche 3 — Précipitations
    val precipType: PrecipitationAudioType = PrecipitationAudioType.NONE,
    val precipGain: Float = 0f,
    val precipDensity: Float = 0f,
    val acousticsMode: AudioAcousticsMode = AudioAcousticsMode.EXTERIOR,
    val lowPassHz: Float = 8200f,
    val shelterResonance: Float = 0f,
    // Couche 4 — Événements ponctuels stochastiques
    val thunderEnabled: Boolean = false,
    val thunderMinIntervalSec: Float = 12f,
    val thunderMaxIntervalSec: Float = 35f,
    val birdsEnabled: Boolean = false,
    val sparseDropsEnabled: Boolean = false,
    // Métriques source pour l'affichage temps réel
    val temperatureC: Double = 14.0,
    val windSpeedKmh: Double = 8.0,
    val windGustsKmh: Double = 12.0,
    val precipitationMm: Double = 0.0,
    val isDay: Boolean = true,
    val weatherCode: Int = 1
) {
    /**
     * Résumé lisible temps réel des couches actives pour l'interface Réglages.
     * Ex : « Nuit fraîche • Air calme • Vent 6 km/h • Extérieur »
     * Ex : « Pluie 2,4 mm/h • Rafales 45 km/h • Orage • Sous abri »
     */
    fun activeLayersSummary(
        windUnit: fr.meteomeru.app.util.WindSpeedUnit = WeatherPreferencesManager.unitsFlow.value.windSpeed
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
         * Calcule un profil 4 couches déterministe et continu à partir des vraies données météo.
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

            // --- Couche 3 : Précipitations continues ---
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

            // --- Couche 1 : Fond atmosphérique cohérent (zéro grillons d'été en hiver !) ---
            val isDry = precipType == PrecipitationAudioType.NONE && safePrecip < 0.1
            val bedType: AtmosphericBedType
            val bedGain: Float
            val cricketGain: Float
            when {
                isSnow -> {
                    bedType = AtmosphericBedType.WINTER_SNOW_HUSH
                    bedGain = 0.22f
                    cricketGain = 0f
                }
                isFog -> {
                    bedType = AtmosphericBedType.FOG_MIST_HUSH
                    bedGain = 0.20f
                    cricketGain = 0f
                }
                !isDay -> {
                    if (safeTemp >= 14.0 && isDry && !isStorm && safeWind < 24.0) {
                        bedType = AtmosphericBedType.MILD_NIGHT_CRICKETS
                        bedGain = 0.16f
                        cricketGain = (((safeTemp - 13.0) / 10.0).coerceIn(0.08, 0.24)).toFloat()
                    } else {
                        bedType = AtmosphericBedType.COOL_NIGHT_AIR
                        bedGain = if (safeTemp < 12.0) 0.14f else 0.16f
                        cricketGain = 0f
                    }
                }
                else -> {
                    bedType = AtmosphericBedType.DRY_MILD_DAY
                    val humiditySoftening = if (safeHumidity > 85) 0.02f else 0f
                    val overcastBoost = if (effectiveCloudCover > 75) 0.02f else 0f
                    bedGain = (if (safeTemp > 5.0 && isDry) 0.17f else 0.14f) + humiditySoftening + overcastBoost
                    cricketGain = 0f
                }
            }

            // --- Couche 2 : Vent & rafales continus (indépendants des précipitations) ---
            val effectiveWind = maxOf(safeWind, safeGusts * 0.72)
            val windGain: Float = when {
                effectiveWind < 8.0 -> (effectiveWind / 8.0 * 0.045).toFloat()
                effectiveWind < 25.0 -> (0.045 + ((effectiveWind - 8.0) / 17.0) * 0.275).toFloat()
                effectiveWind < 50.0 -> (0.32 + ((effectiveWind - 25.0) / 25.0) * 0.42).toFloat()
                else -> (0.74 + ((effectiveWind - 50.0) / 35.0).coerceIn(0.0, 1.0) * 0.18).toFloat()
            }.coerceIn(0f, 0.92f)

            val windCutoffHz: Float = (170.0 + (effectiveWind / 65.0).coerceIn(0.0, 1.0) * 680.0).toFloat()
            val gustDelta = (safeGusts - safeWind).coerceAtLeast(0.0)
            val gustIntensity: Float = (
                (gustDelta / 30.0) * 0.65 +
                    ((safeGusts - 15.0).coerceAtLeast(0.0) / 55.0) * 0.45
                ).coerceIn(0.04, 0.95).toFloat()
            val gustRateHz: Float = (0.075 + (safeGusts / 85.0).coerceIn(0.0, 1.0) * 0.165).toFloat()

            // --- Acoustique Extérieur vs Sous abri ---
            val baseExteriorLowPass = when {
                isSnow -> 4600f
                isFog -> 5200f
                else -> 8200f
            }
            val lowPassHz = when (acousticsMode) {
                AudioAcousticsMode.EXTERIOR -> baseExteriorLowPass
                AudioAcousticsMode.SHELTERED -> 1850f
            }
            val shelterResonance = when (acousticsMode) {
                AudioAcousticsMode.EXTERIOR -> 0f
                AudioAcousticsMode.SHELTERED -> when (precipType) {
                    PrecipitationAudioType.HEAVY_RAIN, PrecipitationAudioType.SLEET_HAIL -> 0.48f
                    PrecipitationAudioType.RAIN, PrecipitationAudioType.DRIZZLE -> 0.34f
                    PrecipitationAudioType.SNOW -> 0.20f
                    PrecipitationAudioType.NONE -> 0.16f
                }
            }

            // --- Couche 4 : Événements ponctuels stochastiques ---
            val thunderEnabled = isStorm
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
                thunderEnabled = thunderEnabled,
                thunderMinIntervalSec = 12f,
                thunderMaxIntervalSec = 35f,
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
         * Convertit une préselection manuelle [WeatherAmbianceType] en profil DSP 4 couches réaliste.
         */
        fun fromPreset(
            ambiance: WeatherAmbianceType,
            acousticsMode: AudioAcousticsMode = AudioAcousticsMode.EXTERIOR
        ): SoundscapeMixProfile = when (ambiance) {
            WeatherAmbianceType.SUNNY_MEADOW_BIRDS -> fromWeather(
                weatherCode = 0,
                isDay = true,
                temperatureC = 19.0,
                windSpeedKmh = 7.0,
                windGustsKmh = 12.0,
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
            )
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
                windSpeedKmh = 4.0,
                windGustsKmh = 7.0,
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
                windSpeedKmh = 5.0,
                windGustsKmh = 8.0,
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

/**
 * Moteur audio météo DSP temps réel 4 couches — 100 % hors Main Thread :
 * - Flux PCM stéréo 44,1 kHz via [AudioTrack] sur coroutine dédiée [Dispatchers.Default].
 * - Zéro allocation dans la boucle de rendu audio (tableaux primitifs pré-alloués).
 * - Lissage continu (~1,6 s) des paramètres météo (zéro clic, zéro boucle répétitive de 20 s).
 * - Gestion native d'Android [AudioManager] AudioFocus (pause, ducking fluide, reprise fondu).
 * - Libération immédiate et garantie en arrière-plan, perte de focus ou fermeture.
 */
object AudioWeatherManager {
    private const val TAG = "AudioWeatherManager"
    private const val PREFS_NAME = "meteo_meru_soundscape_prefs"
    private const val KEY_SOUND_ENABLED = "sound_enabled"
    private const val KEY_AUTO_SYNC = "sound_auto_sync"
    private const val KEY_MANUAL_AMBIANCE = "sound_manual_ambiance"

    private const val SAMPLE_RATE = 44_100
    private const val CHANNELS = 2
    private const val BUFFER_FRAMES = 2048 // ~46.4 ms par bloc (latence douce & faible CPU)

    const val DEFAULT_DISCREET_VOLUME = WeatherPreferencesManager.DEFAULT_AUDIO_VOLUME

    // Serialized single-lane lifecycle dispatcher prevents start/stop/focus races from reordering
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    // Single-threaded DSP dispatcher guarantees two AudioTrack render loops can NEVER overlap on rapid toggles
    private val dspDispatcher = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "MeteoMeru-DSP").apply { isDaemon = true }
    }.asCoroutineDispatcher()
    private val dspScope = CoroutineScope(SupervisorJob() + dspDispatcher)

    private val _isSoundEnabledFlow = MutableStateFlow(false)
    val isSoundEnabledFlow: StateFlow<Boolean> = _isSoundEnabledFlow.asStateFlow()

    private val _volumeFlow = MutableStateFlow(DEFAULT_DISCREET_VOLUME)
    val volumeFlow: StateFlow<Float> = _volumeFlow.asStateFlow()

    private val _isAutoSyncFlow = MutableStateFlow(true)
    val isAutoSyncFlow: StateFlow<Boolean> = _isAutoSyncFlow.asStateFlow()

    private val _acousticsModeFlow = MutableStateFlow(AudioAcousticsMode.EXTERIOR)
    val acousticsModeFlow: StateFlow<AudioAcousticsMode> = _acousticsModeFlow.asStateFlow()

    private val _activeAmbianceFlow = MutableStateFlow(WeatherAmbianceType.GENTLE_CLOUDY_BREEZE)
    val activeAmbianceFlow: StateFlow<WeatherAmbianceType> = _activeAmbianceFlow.asStateFlow()

    private val _mixProfileFlow = MutableStateFlow(SoundscapeMixProfile())
    val mixProfileFlow: StateFlow<SoundscapeMixProfile> = _mixProfileFlow.asStateFlow()

    private val _playbackStatusFlow = MutableStateFlow(AudioPlaybackStatus.IDLE)
    val playbackStatusFlow: StateFlow<AudioPlaybackStatus> = _playbackStatusFlow.asStateFlow()

    @Volatile
    private var appContextRef: Context? = null

    @Volatile
    private var isInitialized = false

    @Volatile
    private var isInitCompleted = false

    private val dirtyKeysBeforeInit = HashSet<String>()
    private val KEY_RUNTIME_VOLUME = "runtime_volume"
    private val KEY_RUNTIME_ACOUSTICS = "runtime_acoustics"

    private fun markDirtyBeforeInit(vararg keys: String) {
        if (isInitCompleted) return
        synchronized(engineLock) {
            if (!isInitCompleted) {
                keys.forEach { dirtyKeysBeforeInit.add(it) }
            }
        }
    }

    @Volatile
    private var isAppInForeground = true

    @Volatile
    private var pausedByTransientFocusLoss = false

    @Volatile
    private var focusDuckMultiplier = 1.0f

    @Volatile
    private var hasAudioFocus = false

    @Volatile
    private var targetProfile: SoundscapeMixProfile = SoundscapeMixProfile()

    @Volatile
    private var lastLiveWeatherSnapshot: LiveWeatherAudioSnapshot? = null

    private val engineLock = Any()
    private var renderJob: Job? = null
    @Volatile
    private var activeRenderJob: Job? = null
    @Volatile
    private var activeAudioTrack: AudioTrack? = null
    private val audioTrackLock = Any()
    private var audioFocusRequest: AudioFocusRequest? = null
    private var noisyReceiverRegistered: Boolean = false

    private fun silenceTrackImmediate() {
        // Never invoke AudioTrack.pause()/flush() Binder IPC synchronously on the Main Thread
        ioScope.launch {
            synchronized(audioTrackLock) {
                val track = activeAudioTrack ?: return@synchronized
                runCatching {
                    if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                        track.pause()
                    }
                    track.flush()
                }
            }
        }
    }

    private val becomingNoisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                Log.d(TAG, "Audio becoming noisy (headphones/Bluetooth disconnected) -> pausing soundscape")
                markDirtyBeforeInit(KEY_SOUND_ENABLED)
                pausedByTransientFocusLoss = false
                _isSoundEnabledFlow.value = false
                _playbackStatusFlow.value = AudioPlaybackStatus.IDLE
                activeRenderJob?.cancel()
                silenceTrackImmediate()
                val ctx = context?.applicationContext ?: appContextRef
                ioScope.launch {
                    stopEngineLocked(abandonFocus = true, newStatus = AudioPlaybackStatus.IDLE)
                    ctx?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)?.edit {
                        putBoolean(KEY_SOUND_ENABLED, false)
                    }
                }
            }
        }
    }

    private data class LiveWeatherAudioSnapshot(
        val weatherCode: Int,
        val isDay: Boolean,
        val temperatureC: Double,
        val precipitationMm: Double,
        val windSpeedKmh: Double,
        val windGustsKmh: Double,
        val humidity: Int,
        val cloudCover: Int?
    )

    private val audioFocusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        // Runs on Android's Main Thread: NEVER acquire engineLock or invoke AudioManager Binder IPC synchronously here!
        when (focusChange) {
            AudioManager.AUDIOFOCUS_GAIN -> {
                hasAudioFocus = true
                focusDuckMultiplier = 1.0f
                val shouldResume = pausedByTransientFocusLoss && _isSoundEnabledFlow.value && isAppInForeground
                pausedByTransientFocusLoss = false
                if (shouldResume) {
                    appContextRef?.let { ctx ->
                        ioScope.launch { ensureEngineRunning(ctx) }
                    }
                } else if (activeRenderJob?.isActive == true && hasAudioFocus) {
                    _playbackStatusFlow.value = AudioPlaybackStatus.PLAYING
                }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                focusDuckMultiplier = 0.25f
                if (activeRenderJob?.isActive == true) {
                    _playbackStatusFlow.value = AudioPlaybackStatus.DUCKED
                }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                hasAudioFocus = false
                if (_isSoundEnabledFlow.value && activeRenderJob?.isActive == true) {
                    pausedByTransientFocusLoss = true
                    _playbackStatusFlow.value = AudioPlaybackStatus.PAUSED_FOCUS
                    activeRenderJob?.cancel()
                    silenceTrackImmediate()
                    ioScope.launch {
                        stopEngineLocked(abandonFocus = false, newStatus = AudioPlaybackStatus.PAUSED_FOCUS)
                    }
                }
            }
            AudioManager.AUDIOFOCUS_LOSS -> {
                hasAudioFocus = false
                pausedByTransientFocusLoss = false
                focusDuckMultiplier = 1.0f
                _isSoundEnabledFlow.value = false
                _playbackStatusFlow.value = AudioPlaybackStatus.IDLE
                activeRenderJob?.cancel()
                silenceTrackImmediate()
                appContextRef?.let { ctx ->
                    ioScope.launch {
                        ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
                            putBoolean(KEY_SOUND_ENABLED, false)
                        }
                    }
                }
                ioScope.launch {
                    stopEngineLocked(abandonFocus = true, newStatus = AudioPlaybackStatus.IDLE)
                }
            }
        }
    }

    fun init(context: Context) {
        val appContext = context.applicationContext ?: context
        appContextRef = appContext
        if (isInitialized) return
        synchronized(engineLock) {
            if (isInitialized) return
            isInitialized = true
        }

        ioScope.launch {
            WeatherPreferencesManager.init(appContext)
            val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val savedEnabled = prefs.getBoolean(KEY_SOUND_ENABLED, false)
            val savedAutoSync = prefs.getBoolean(KEY_AUTO_SYNC, true)
            val savedManualName = prefs.getString(KEY_MANUAL_AMBIANCE, WeatherAmbianceType.GENTLE_CLOUDY_BREEZE.name)
            val savedAmbiance = runCatching {
                WeatherAmbianceType.valueOf(savedManualName ?: WeatherAmbianceType.GENTLE_CLOUDY_BREEZE.name)
            }.getOrDefault(WeatherAmbianceType.GENTLE_CLOUDY_BREEZE)

            val savedAcoustics = WeatherPreferencesManager.getAudioAcousticsMode(appContext)
            val savedVolume = WeatherPreferencesManager.getAudioVolume(appContext)

            var dirtySnapshot: Set<String> = emptySet()
            var resolvedEnabled = savedEnabled
            var resolvedAutoSync = savedAutoSync
            var resolvedAmbiance = savedAmbiance
            var resolvedAcoustics = savedAcoustics

            synchronized(engineLock) {
                val dirty = dirtyKeysBeforeInit.toSet()
                dirtySnapshot = dirty
                if (KEY_AUTO_SYNC !in dirty) _isAutoSyncFlow.value = savedAutoSync
                if (KEY_RUNTIME_ACOUSTICS !in dirty) _acousticsModeFlow.value = savedAcoustics
                if (KEY_RUNTIME_VOLUME !in dirty) _volumeFlow.value = savedVolume
                if (KEY_MANUAL_AMBIANCE !in dirty) _activeAmbianceFlow.value = savedAmbiance
                if (KEY_SOUND_ENABLED !in dirty) _isSoundEnabledFlow.value = savedEnabled
                dirtyKeysBeforeInit.clear()
                isInitCompleted = true
                resolvedEnabled = _isSoundEnabledFlow.value
                resolvedAutoSync = _isAutoSyncFlow.value
                resolvedAmbiance = _activeAmbianceFlow.value
                resolvedAcoustics = _acousticsModeFlow.value
            }

            val initialProfile = lastLiveWeatherSnapshot?.let { snap ->
                if (resolvedAutoSync) {
                    val resolvedType = WeatherAmbianceType.resolveForWeather(
                        weatherCode = snap.weatherCode,
                        isDay = snap.isDay,
                        precipitationMm = snap.precipitationMm,
                        windSpeedKmh = snap.windSpeedKmh,
                        windGustsKmh = snap.windGustsKmh
                    )
                    if (KEY_MANUAL_AMBIANCE !in dirtySnapshot) {
                        _activeAmbianceFlow.value = resolvedType
                    }
                    SoundscapeMixProfile.fromWeather(
                        weatherCode = snap.weatherCode,
                        isDay = snap.isDay,
                        temperatureC = snap.temperatureC,
                        windSpeedKmh = snap.windSpeedKmh,
                        windGustsKmh = snap.windGustsKmh,
                        precipitationMm = snap.precipitationMm,
                        humidity = snap.humidity,
                        cloudCover = snap.cloudCover,
                        acousticsMode = resolvedAcoustics
                    )
                } else {
                    SoundscapeMixProfile.fromPreset(resolvedAmbiance, resolvedAcoustics)
                }
            } ?: SoundscapeMixProfile.fromPreset(resolvedAmbiance, resolvedAcoustics)

            if (KEY_MANUAL_AMBIANCE !in dirtySnapshot && KEY_RUNTIME_ACOUSTICS !in dirtySnapshot && KEY_AUTO_SYNC !in dirtySnapshot) {
                applyProfile(initialProfile)
            }

            if (resolvedEnabled && isAppInForeground) {
                ensureEngineRunning(appContext)
            }
        }
    }

    fun toggleSoundEnabled(context: Context): Boolean {
        val next = !_isSoundEnabledFlow.value
        setSoundEnabled(context, next)
        return next
    }

    fun setSoundEnabled(context: Context, enabled: Boolean) {
        val appContext = context.applicationContext ?: context
        appContextRef = appContext
        markDirtyBeforeInit(KEY_SOUND_ENABLED)
        _isSoundEnabledFlow.value = enabled
        pausedByTransientFocusLoss = false

        ioScope.launch {
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
                putBoolean(KEY_SOUND_ENABLED, enabled)
            }
        }

        if (enabled && isAppInForeground) {
            ioScope.launch {
                ensureEngineRunning(appContext)
            }
        } else {
            val nextStatus = if (enabled) AudioPlaybackStatus.PAUSED_BACKGROUND else AudioPlaybackStatus.IDLE
            _playbackStatusFlow.value = nextStatus
            activeRenderJob?.cancel()
            silenceTrackImmediate()
            ioScope.launch {
                stopEngineLocked(
                    abandonFocus = true,
                    newStatus = nextStatus,
                    abortIfActiveNow = true
                )
            }
        }
    }

    /**
     * Updates the live DSP gain in memory during slider dragging without writing flash XML per pixel.
     */
    fun setVolumeLive(volume: Float) {
        markDirtyBeforeInit(KEY_RUNTIME_VOLUME)
        val clamped = volume.coerceIn(0f, 1f)
        _volumeFlow.value = clamped
        WeatherPreferencesManager.setAudioVolumeLive(clamped)
    }

    fun setVolume(context: Context, volume: Float) {
        val appContext = context.applicationContext ?: context
        appContextRef = appContext
        markDirtyBeforeInit(KEY_RUNTIME_VOLUME)
        val clamped = volume.coerceIn(0f, 1f)
        _volumeFlow.value = clamped
        WeatherPreferencesManager.setAudioVolume(appContext, clamped)
    }

    fun setAutoSync(context: Context, autoSync: Boolean) {
        val appContext = context.applicationContext ?: context
        appContextRef = appContext
        markDirtyBeforeInit(KEY_AUTO_SYNC)
        _isAutoSyncFlow.value = autoSync

        ioScope.launch {
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
                putBoolean(KEY_AUTO_SYNC, autoSync)
            }
        }

        if (autoSync) {
            val snap = lastLiveWeatherSnapshot
            if (snap != null) {
                val resolved = WeatherAmbianceType.resolveForWeather(
                    weatherCode = snap.weatherCode,
                    isDay = snap.isDay,
                    precipitationMm = snap.precipitationMm,
                    windSpeedKmh = snap.windSpeedKmh,
                    windGustsKmh = snap.windGustsKmh,
                    activeSectionIndex = 0,
                    currentAmbiance = _activeAmbianceFlow.value
                )
                _activeAmbianceFlow.value = resolved
                applyProfile(
                    SoundscapeMixProfile.fromWeather(
                        weatherCode = snap.weatherCode,
                        isDay = snap.isDay,
                        temperatureC = snap.temperatureC,
                        windSpeedKmh = snap.windSpeedKmh,
                        windGustsKmh = snap.windGustsKmh,
                        precipitationMm = snap.precipitationMm,
                        humidity = snap.humidity,
                        cloudCover = snap.cloudCover,
                        acousticsMode = _acousticsModeFlow.value
                    )
                )
            }
        }
    }

    fun setAcousticsMode(context: Context, mode: AudioAcousticsMode) {
        val appContext = context.applicationContext ?: context
        appContextRef = appContext
        markDirtyBeforeInit(KEY_RUNTIME_ACOUSTICS)
        if (_acousticsModeFlow.value == mode) return
        _acousticsModeFlow.value = mode
        WeatherPreferencesManager.setAudioAcousticsMode(appContext, mode)

        val snap = lastLiveWeatherSnapshot
        val rebuilt = if (_isAutoSyncFlow.value && snap != null) {
            SoundscapeMixProfile.fromWeather(
                weatherCode = snap.weatherCode,
                isDay = snap.isDay,
                temperatureC = snap.temperatureC,
                windSpeedKmh = snap.windSpeedKmh,
                windGustsKmh = snap.windGustsKmh,
                precipitationMm = snap.precipitationMm,
                humidity = snap.humidity,
                cloudCover = snap.cloudCover,
                acousticsMode = mode
            )
        } else {
            SoundscapeMixProfile.fromPreset(_activeAmbianceFlow.value, mode)
        }
        applyProfile(rebuilt)
    }

    fun selectManualAmbiance(context: Context, type: WeatherAmbianceType, autoEnableSound: Boolean = true) {
        val appContext = context.applicationContext ?: context
        appContextRef = appContext
        if (autoEnableSound) {
            markDirtyBeforeInit(KEY_AUTO_SYNC, KEY_MANUAL_AMBIANCE, KEY_SOUND_ENABLED)
        } else {
            markDirtyBeforeInit(KEY_AUTO_SYNC, KEY_MANUAL_AMBIANCE)
        }
        _isAutoSyncFlow.value = false
        _activeAmbianceFlow.value = type

        val presetProfile = SoundscapeMixProfile.fromPreset(type, _acousticsModeFlow.value)
        applyProfile(presetProfile)

        ioScope.launch {
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
                putBoolean(KEY_AUTO_SYNC, false)
                putString(KEY_MANUAL_AMBIANCE, type.name)
                if (autoEnableSound) putBoolean(KEY_SOUND_ENABLED, true)
            }
        }

        if (autoEnableSound) {
            _isSoundEnabledFlow.value = true
            pausedByTransientFocusLoss = false
            if (isAppInForeground) {
                ioScope.launch {
                    ensureEngineRunning(appContext)
                }
            }
        }
    }

    fun updateWeatherContext(
        context: Context,
        weatherCode: Int,
        isDay: Boolean,
        temperatureC: Double,
        precipitationMm: Double,
        windSpeedKmh: Double,
        windGustsKmh: Double,
        humidity: Int = 65,
        cloudCover: Int? = null
    ) {
        val appContext = context.applicationContext ?: context
        appContextRef = appContext
        lastLiveWeatherSnapshot = LiveWeatherAudioSnapshot(
            weatherCode = weatherCode,
            isDay = isDay,
            temperatureC = temperatureC,
            precipitationMm = precipitationMm,
            windSpeedKmh = windSpeedKmh,
            windGustsKmh = windGustsKmh,
            humidity = humidity,
            cloudCover = cloudCover
        )

        if (!_isAutoSyncFlow.value) return

        val resolvedAmbiance = WeatherAmbianceType.resolveForWeather(
            weatherCode = weatherCode,
            isDay = isDay,
            precipitationMm = precipitationMm,
            windSpeedKmh = windSpeedKmh,
            windGustsKmh = windGustsKmh,
            activeSectionIndex = 0,
            currentAmbiance = _activeAmbianceFlow.value
        )
        _activeAmbianceFlow.value = resolvedAmbiance

        val nextProfile = SoundscapeMixProfile.fromWeather(
            weatherCode = weatherCode,
            isDay = isDay,
            temperatureC = temperatureC,
            windSpeedKmh = windSpeedKmh,
            windGustsKmh = windGustsKmh,
            precipitationMm = precipitationMm,
            humidity = humidity,
            cloudCover = cloudCover,
            acousticsMode = _acousticsModeFlow.value
        )
        applyProfile(nextProfile)

        if (_isSoundEnabledFlow.value && isAppInForeground && !pausedByTransientFocusLoss) {
            // Never acquire engineLock or call AudioManager.requestAudioFocus Binder IPC on Main Thread!
            ioScope.launch {
                ensureEngineRunning(appContext)
            }
        }
    }

    fun onAppForegrounded(context: Context) {
        val appContext = context.applicationContext ?: context
        appContextRef = appContext
        isAppInForeground = true
        if (_isSoundEnabledFlow.value && !pausedByTransientFocusLoss) {
            ioScope.launch {
                ensureEngineRunning(appContext)
            }
        }
    }

    fun onAppBackgrounded() {
        isAppInForeground = false
        pausedByTransientFocusLoss = false
        val nextStatus = if (_isSoundEnabledFlow.value) AudioPlaybackStatus.PAUSED_BACKGROUND else AudioPlaybackStatus.IDLE
        _playbackStatusFlow.value = nextStatus
        activeRenderJob?.cancel()
        silenceTrackImmediate()
        ioScope.launch {
            stopEngineLocked(
                abandonFocus = true,
                newStatus = nextStatus,
                abortIfActiveNow = true
            )
        }
    }

    fun releaseAllImmediate() {
        pausedByTransientFocusLoss = false
        _playbackStatusFlow.value = AudioPlaybackStatus.IDLE
        // Cancel active DSP coroutine lock-free immediately, and offload engineLock + AudioManager Binder IPC
        // to ioScope so MainActivity.onTrimMemory / onDestroy NEVER deadlock or freeze the Main Thread.
        activeRenderJob?.cancel()
        silenceTrackImmediate()
        ioScope.launch {
            stopEngineLocked(abandonFocus = true, newStatus = AudioPlaybackStatus.IDLE)
        }
    }

    private fun applyProfile(profile: SoundscapeMixProfile) {
        targetProfile = profile
        _mixProfileFlow.value = profile
    }

    private fun ensureEngineRunning(context: Context) {
        synchronized(engineLock) {
            if (!_isSoundEnabledFlow.value || !isAppInForeground || pausedByTransientFocusLoss) return
            if (renderJob?.isActive == true) return

            if (!hasAudioFocus && !requestAudioFocus(context)) {
                _playbackStatusFlow.value = AudioPlaybackStatus.PAUSED_FOCUS
                return
            }

            focusDuckMultiplier = 1.0f
            _playbackStatusFlow.value = AudioPlaybackStatus.PLAYING
            registerBecomingNoisyReceiverLocked(context)

            val job = dspScope.launch {
                runDspAudioLoop(context)
            }
            renderJob = job
            activeRenderJob = job
        }
    }

    private fun registerBecomingNoisyReceiverLocked(context: Context) {
        if (noisyReceiverRegistered) return
        val appCtx = context.applicationContext ?: context
        runCatching {
            ContextCompat.registerReceiver(
                appCtx,
                becomingNoisyReceiver,
                IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            noisyReceiverRegistered = true
        }
    }

    private fun unregisterBecomingNoisyReceiverLocked() {
        if (!noisyReceiverRegistered) return
        val appCtx = appContextRef ?: return
        runCatching {
            appCtx.unregisterReceiver(becomingNoisyReceiver)
        }
        noisyReceiverRegistered = false
    }

    private fun stopEngineLocked(
        abandonFocus: Boolean,
        newStatus: AudioPlaybackStatus,
        abortIfActiveNow: Boolean = false
    ) {
        val jobToCancel: Job?
        synchronized(engineLock) {
            if (abortIfActiveNow && _isSoundEnabledFlow.value && isAppInForeground) return
            jobToCancel = renderJob
            renderJob = null
            activeRenderJob = null
            unregisterBecomingNoisyReceiverLocked()
            if (abandonFocus) {
                appContextRef?.let { abandonAudioFocus(it) }
            }
            _playbackStatusFlow.value = newStatus
        }
        jobToCancel?.cancel()
        silenceTrackImmediate()
    }

    @Suppress("DEPRECATION")
    private fun requestAudioFocus(context: Context): Boolean {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return true
        return try {
            val result = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val req = audioFocusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .setWillPauseWhenDucked(false)
                    .setAcceptsDelayedFocusGain(true)
                    .setOnAudioFocusChangeListener(audioFocusChangeListener)
                    .build()
                val res = am.requestAudioFocus(req)
                if (res == AudioManager.AUDIOFOCUS_REQUEST_GRANTED || res == AudioManager.AUDIOFOCUS_REQUEST_DELAYED) {
                    audioFocusRequest = req
                }
                if (res == AudioManager.AUDIOFOCUS_REQUEST_DELAYED) {
                    pausedByTransientFocusLoss = true
                }
                res
            } else {
                am.requestAudioFocus(
                    audioFocusChangeListener,
                    AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN
                )
            }
            hasAudioFocus = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
            hasAudioFocus
        } catch (t: Throwable) {
            Log.w(TAG, "AudioFocus request skipped: ${t.message}")
            true
        }
    }

    @Suppress("DEPRECATION")
    private fun abandonAudioFocus(context: Context) {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                audioFocusRequest?.let { am.abandonAudioFocusRequest(it) }
                audioFocusRequest = null
            } else {
                am.abandonAudioFocus(audioFocusChangeListener)
            }
        } catch (_: Throwable) {
        } finally {
            hasAudioFocus = false
            focusDuckMultiplier = 1.0f
        }
    }

    /**
     * Boucle temps réel de synthèse DSP stéréo 44,1 kHz (100 % sur Dispatchers.Default, 0 allocation
     * par échantillon). Vérifie strictement `coroutineContext.isActive` et libère toujours l'AudioTrack.
     */
    private suspend fun runDspAudioLoop(context: Context) {
        runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO) }

        val minBufBytes = AudioTrack.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_STEREO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(BUFFER_FRAMES * CHANNELS * 2)
        val trackBufBytes = maxOf(minBufBytes, BUFFER_FRAMES * CHANNELS * 2 * 2)

        val audioTrack = try {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                        .build()
                )
                .setBufferSizeInBytes(trackBufBytes)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        } catch (t: Throwable) {
            Log.e(TAG, "Failed to create AudioTrack", t)
            synchronized(engineLock) {
                if (renderJob === coroutineContext[Job]) {
                    renderJob = null
                    activeRenderJob = null
                    unregisterBecomingNoisyReceiverLocked()
                    abandonAudioFocus(context)
                    _playbackStatusFlow.value = AudioPlaybackStatus.ERROR
                }
            }
            return
        }

        if (audioTrack.state != AudioTrack.STATE_INITIALIZED) {
            Log.e(TAG, "AudioTrack created in uninitialized state (${audioTrack.state})")
            runCatching { audioTrack.release() }
            synchronized(engineLock) {
                if (renderJob === coroutineContext[Job]) {
                    renderJob = null
                    activeRenderJob = null
                    unregisterBecomingNoisyReceiverLocked()
                    abandonAudioFocus(context)
                    _playbackStatusFlow.value = AudioPlaybackStatus.ERROR
                }
            }
            return
        }

        val pcmBuffer = ShortArray(BUFFER_FRAMES * CHANNELS)
        val dsp = FourLayerWeatherDsp(SAMPLE_RATE)

        var writeFailed = false
        var trackPausedForMute = false
        try {
            synchronized(audioTrackLock) {
                activeAudioTrack = audioTrack
                audioTrack.play()
            }
            while (coroutineContext.isActive && _isSoundEnabledFlow.value && isAppInForeground) {
                val prof = targetProfile
                val masterVol = _volumeFlow.value
                val duck = focusDuckMultiplier
                val targetGain = masterVol * duck

                // Idle-sleep when muted (volume == 0%) so DSP burns 0% CPU while sound is silent
                if (targetGain <= 0.0005f && dsp.isEffectivelySilent()) {
                    if (!trackPausedForMute) {
                        runCatching { audioTrack.pause() }
                        runCatching { audioTrack.flush() }
                        trackPausedForMute = true
                    }
                    kotlinx.coroutines.delay(120L)
                    continue
                } else if (trackPausedForMute) {
                    runCatching { audioTrack.play() }
                    trackPausedForMute = false
                }

                dsp.renderBlock(
                    outStereoPcm = pcmBuffer,
                    frameCount = BUFFER_FRAMES,
                    target = prof,
                    targetMasterGain = targetGain
                )

                if (!coroutineContext.isActive) break
                val written = audioTrack.write(pcmBuffer, 0, pcmBuffer.size, AudioTrack.WRITE_BLOCKING)
                if (written < 0) {
                    Log.w(TAG, "AudioTrack write returned error code $written")
                    writeFailed = true
                    break
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.e(TAG, "DSP audio loop error", t)
            writeFailed = true
        } finally {
            synchronized(audioTrackLock) {
                if (activeAudioTrack === audioTrack) {
                    activeAudioTrack = null
                }
                runCatching {
                    if (audioTrack.playState == AudioTrack.PLAYSTATE_PLAYING) {
                        audioTrack.pause()
                    }
                }
                runCatching { audioTrack.flush() }
                runCatching { audioTrack.stop() }
                runCatching { audioTrack.release() }
            }
            synchronized(engineLock) {
                if (renderJob === coroutineContext[Job]) {
                    renderJob = null
                    activeRenderJob = null
                    unregisterBecomingNoisyReceiverLocked()
                    if (!pausedByTransientFocusLoss) {
                        abandonAudioFocus(context)
                    }
                    if (writeFailed) {
                        _playbackStatusFlow.value = AudioPlaybackStatus.ERROR
                    } else if (!_isSoundEnabledFlow.value) {
                        _playbackStatusFlow.value = AudioPlaybackStatus.IDLE
                    } else if (!isAppInForeground) {
                        _playbackStatusFlow.value = AudioPlaybackStatus.PAUSED_BACKGROUND
                    }
                }
            }
        }
    }
}

/**
 * Synthétiseur DSP temps réel 4 couches sans aucune allocation mémoire dans [renderBlock] :
 * - Couche 1 : Fond atmosphérique stéréo (air de nuit fraîche, grillons doux d'été, brume, neige).
 * - Couche 2 : Vent & rafales continus (bruit rose filtré passe-bande modulé par 2 LFO déphasés L/R).
 * - Couche 3 : Précipitations continues (bruine, pluie, averse, grésil/grêle, neige feutrée)
 *              + filtre acoustique Extérieur / Sous abri (passe-bas chaleureux + résonance toiture/vitre).
 * - Couche 4 : Événements stochastiques naturels (tonnerre organique 12–35 s panoramiqué,
 *              chants d'oiseaux lointains doux, gouttes éparses).
 */
private class FourLayerWeatherDsp(private val sampleRate: Int) {
    private val rng = Random(System.nanoTime())
    private val invSampleRate = 1.0f / sampleRate.toFloat()
    private val twoPi = (2.0 * PI).toFloat()
    private val piFloat = PI.toFloat()
    private val shelterResF = (2f * sin(piFloat * 240f * invSampleRate)).coerceIn(0.01f, 0.25f)

    fun isEffectivelySilent(): Boolean = curMasterGain <= 0.0008f

    private fun fastTanh(x: Float): Float {
        val c = x.coerceIn(-3f, 3f)
        val x2 = c * c
        return c * (27f + x2) / (27f + 9f * x2)
    }

    // Smoothly interpolated parameters (1.6 s weather crossfade, ~0.35 s master fade-in/volume)
    private var curBedGain = 0f
    private var curCricketGain = 0f
    private var curWindGain = 0f
    private var curWindCutoffHz = 240f
    private var curGustIntensity = 0.08f
    private var curGustRateHz = 0.10f
    private var curPrecipGain = 0f
    private var curPrecipDensity = 0f
    private var curLowPassHz = 8200f
    private var curShelterResonance = 0f
    private var curMasterGain = 0f // Starts at 0 for click-free fade-in

    // Paul Kellet stereo pink noise state (Left & Right)
    private var p0L = 0f; private var p1L = 0f; private var p2L = 0f; private var p3L = 0f; private var p4L = 0f; private var p5L = 0f; private var p6L = 0f
    private var p0R = 0f; private var p1R = 0f; private var p2R = 0f; private var p3R = 0f; private var p4R = 0f; private var p5R = 0f; private var p6R = 0f

    // Brown noise integrators for air bed & thunder rumble
    private var brownL = 0f
    private var brownR = 0f

    // Layer 2: Stereo state-variable bandpass filters for organic wind + dual slow LFOs
    private var windLpL = 0f; private var windBpL = 0f
    private var windLpR = 0f; private var windBpR = 0f
    private var gustPhaseA = rng.nextFloat() * twoPi
    private var gustPhaseB = rng.nextFloat() * twoPi

    // Layer 3: Precipitation filters & sheltered window/roof resonance
    private var rainHpPrevL = 0f; private var rainHpOutL = 0f
    private var rainHpPrevR = 0f; private var rainHpOutR = 0f
    private var dropEnvL = 0f; private var dropEnvR = 0f
    private var shelterLpL = 0f; private var shelterLpR = 0f
    private var shelterResLpL = 0f; private var shelterResBpL = 0f
    private var shelterResLpR = 0f; private var shelterResBpR = 0f

    // Layer 1b: Subtle warm night crickets (only active on mild dry nights >= 14°C)
    private var cricketCarrierPhase = 0f
    private var cricketPulsePhase = 0f
    private var cricketGroupPhase = 0f

    // Layer 4a: Organic distant thunder (12–35 s random interval, strictly on storms)
    private var thunderCountdownSec = 4f + rng.nextFloat() * 10f
    private var thunderAgeSec = -1f
    private var thunderDurationSec = 6.5f
    private var thunderPanL = 0.5f
    private var thunderPanR = 0.5f
    private var thunderLp1 = 0f
    private var thunderLp2 = 0f
    private var thunderSubPhase = 0f

    // Layer 4b: Subtle distant daytime birds (only dry mild low-wind day)
    private var birdCountdownSec = 4f + rng.nextFloat() * 7f
    private var birdAgeSec = -1f
    private var birdDurationSec = 0.45f
    private var birdBaseFreq = 2500f
    private var birdChirpSlope = 500f
    private var birdPhase = 0f
    private var birdPanL = 0.6f
    private var birdPanR = 0.4f

    // Layer 4c: Sparse gentle droplets (light drizzle / valley fog)
    private var sparseDropCountdownSec = 1.5f + rng.nextFloat() * 2.5f
    private var sparseDropEnv = 0f
    private var sparseDropPhase = 0f
    private var sparseDropFreq = 1400f
    private var sparseDropPanL = 0.5f
    private var sparseDropPanR = 0.5f

    // Master output low-pass filter (Exterior vs Sheltered acoustics)
    private var masterLpL = 0f
    private var masterLpR = 0f

    // Cached block-rate smoothing coefficients (avoids exp() per block for constant frameCount)
    private var cachedBlockFrameCount = -1
    private var cachedWeatherAlpha = 0.02f
    private var cachedMasterAlpha = 0.08f

    fun renderBlock(
        outStereoPcm: ShortArray,
        frameCount: Int,
        target: SoundscapeMixProfile,
        targetMasterGain: Float
    ) {
        val blockDurationSec = frameCount * invSampleRate
        if (frameCount != cachedBlockFrameCount) {
            cachedBlockFrameCount = frameCount
            cachedWeatherAlpha = (1.0 - exp((-blockDurationSec / 1.6).toDouble())).toFloat().coerceIn(0.005f, 1f)
            cachedMasterAlpha = (1.0 - exp((-blockDurationSec / 0.35).toDouble())).toFloat().coerceIn(0.02f, 1f)
        }
        val weatherAlpha = cachedWeatherAlpha
        val masterAlpha = cachedMasterAlpha

        val startBedGain = curBedGain
        val endBedGain = lerp(curBedGain, target.bedGain, weatherAlpha)
        val startCricketGain = curCricketGain
        val endCricketGain = lerp(curCricketGain, target.cricketGain, weatherAlpha)
        val startWindGain = curWindGain
        val endWindGain = lerp(curWindGain, target.windGain, weatherAlpha)
        val startWindCutoff = curWindCutoffHz
        val endWindCutoff = lerp(curWindCutoffHz, target.windCutoffHz, weatherAlpha)
        val startGustIntensity = curGustIntensity
        val endGustIntensity = lerp(curGustIntensity, target.gustIntensity, weatherAlpha)
        val startGustRate = curGustRateHz
        val endGustRate = lerp(curGustRateHz, target.gustRateHz, weatherAlpha)
        val startPrecipGain = curPrecipGain
        val endPrecipGain = lerp(curPrecipGain, target.precipGain, weatherAlpha)
        val startPrecipDensity = curPrecipDensity
        val endPrecipDensity = lerp(curPrecipDensity, target.precipDensity, weatherAlpha)
        val startLowPass = curLowPassHz
        val endLowPass = lerp(curLowPassHz, target.lowPassHz, weatherAlpha)
        val startShelterRes = curShelterResonance
        val endShelterRes = lerp(curShelterResonance, target.shelterResonance, weatherAlpha)
        val startMasterGain = curMasterGain
        val safeTargetMaster = if (targetMasterGain.isFinite()) targetMasterGain.coerceIn(0f, 1f) else 0f
        val endMasterGain = lerp(curMasterGain, safeTargetMaster, masterAlpha)

        // Update block-level stochastic event timers
        updateStochasticSchedulers(blockDurationSec, target)

        val precipType = target.precipType
        val invFrames = 1.0f / frameCount.toFloat()

        // Control-rate cached coefficients updated every 32 samples (~1.38 kHz -> 32x fewer trig ops, zero audible diff)
        var gustEnvL = 1f
        var gustEnvR = 1f
        var windFL = 0.04f
        var windFR = 0.04f
        var lpCoeff = 0.5f
        var cricketEnv = 0f
        var thunderEnv = 0f
        var birdSyllableEnv = 0f
        var birdInstFreq = birdBaseFreq
        val stepSec32 = 32f * invSampleRate
        val isSnow = precipType == PrecipitationAudioType.SNOW

        for (i in 0 until frameCount) {
            val isControlTick = (i and 31) == 0
            val t = i * invFrames
            val bedG = startBedGain + (endBedGain - startBedGain) * t
            val cricketG = startCricketGain + (endCricketGain - startCricketGain) * t
            val windG = startWindGain + (endWindGain - startWindGain) * t
            val precipG = startPrecipGain + (endPrecipGain - startPrecipGain) * t
            val precipDens = startPrecipDensity + (endPrecipDensity - startPrecipDensity) * t
            val shelterRes = startShelterRes + (endShelterRes - startShelterRes) * t
            val masterG = startMasterGain + (endMasterGain - startMasterGain) * t

            if (isControlTick) {
                val lpHz = startLowPass + (endLowPass - startLowPass) * t
                val wLp = twoPi * lpHz * invSampleRate
                lpCoeff = (wLp / (wLp + 1f)).coerceIn(0.02f, 0.95f)
            }

            // Stereo white noise sources [-1, 1]
            val whiteL = rng.nextFloat() * 2f - 1f
            val whiteR = rng.nextFloat() * 2f - 1f

            // Paul Kellet stereo pink noise (natural 1/f spectrum)
            val pinkL = nextPinkLeft(whiteL)
            val pinkR = nextPinkRight(whiteR)

            // Smooth brown noise for warm low-frequency air bed
            brownL = (brownL + 0.024f * whiteL) * 0.985f
            brownR = (brownR + 0.024f * whiteR) * 0.985f

            // --- LAYER 1: Atmospheric Bed ---
            var mixL = (brownL * 0.72f + pinkL * 0.14f) * bedG
            var mixR = (brownR * 0.72f + pinkR * 0.14f) * bedG

            if (cricketG > 0.001f) {
                if (isControlTick) {
                    cricketPulsePhase = (cricketPulsePhase + twoPi * 24f * stepSec32) % twoPi
                    cricketGroupPhase = (cricketGroupPhase + twoPi * 0.48f * stepSec32) % twoPi
                    val groupGate = (sin(cricketGroupPhase) - 0.35f).coerceAtLeast(0f) / 0.65f
                    val pulseEnv = (sin(cricketPulsePhase) + 1f) * 0.5f
                    cricketEnv = groupGate * pulseEnv * pulseEnv * cricketG * 0.16f
                }
                cricketCarrierPhase = (cricketCarrierPhase + twoPi * 4150f * invSampleRate) % twoPi
                val chirp = sin(cricketCarrierPhase) * cricketEnv
                mixL += chirp * 0.75f
                mixR += chirp * 1.15f
            }

            // --- LAYER 2: Continuous Wind & Organic Gusts ---
            if (windG > 0.001f) {
                if (isControlTick) {
                    val windHz = startWindCutoff + (endWindCutoff - startWindCutoff) * t
                    val gustInt = startGustIntensity + (endGustIntensity - startGustIntensity) * t
                    val gustRate = startGustRate + (endGustRate - startGustRate) * t
                    gustPhaseA = (gustPhaseA + twoPi * gustRate * stepSec32) % twoPi
                    gustPhaseB = (gustPhaseB + twoPi * (gustRate * 0.61f) * stepSec32) % twoPi
                    val gustWaveL = 0.5f + 0.32f * sin(gustPhaseA) + 0.18f * sin(gustPhaseB)
                    val gustWaveR = 0.5f + 0.32f * sin(gustPhaseA + 0.85f) + 0.18f * sin(gustPhaseB - 0.65f)
                    gustEnvL = (1f - gustInt * 0.55f) + gustWaveL * gustInt
                    gustEnvR = (1f - gustInt * 0.55f) + gustWaveR * gustInt
                    windFL = (2f * sin(piFloat * (windHz * (0.75f + 0.55f * gustWaveL)).coerceIn(80f, 1800f) * invSampleRate))
                        .coerceIn(0.005f, 0.45f)
                    windFR = (2f * sin(piFloat * (windHz * (0.75f + 0.55f * gustWaveR)).coerceIn(80f, 1800f) * invSampleRate))
                        .coerceIn(0.005f, 0.45f)
                }
                val q = 0.55f // Smooth broad wind whistle, never harsh metallic resonance

                val hpL = pinkL - windLpL - q * windBpL
                windBpL += windFL * hpL
                windLpL += windFL * windBpL

                val hpR = pinkR - windLpR - q * windBpR
                windBpR += windFR * hpR
                windLpR += windFR * windBpR

                mixL += (windBpL * 0.78f + windLpL * 0.25f) * windG * gustEnvL * 0.85f
                mixR += (windBpR * 0.78f + windLpR * 0.25f) * windG * gustEnvR * 0.85f
            }

            // --- LAYER 3: Continuous Precipitation ---
            if (precipG > 0.001f) {
                // High-pass filtered noise for crisp rain curtain / sleet texture
                val hpCoeff = 0.88f
                rainHpOutL = hpCoeff * (rainHpOutL + whiteL - rainHpPrevL)
                rainHpPrevL = whiteL
                rainHpOutR = hpCoeff * (rainHpOutR + whiteR - rainHpPrevR)
                rainHpPrevR = whiteR

                // Stochastic droplet impulses scaled by precipitation density (never during snowfall)
                if (!isSnow) {
                    val dropProb = 0.0004f + precipDens * 0.0045f
                    if (rng.nextFloat() < dropProb) {
                        dropEnvL = (dropEnvL + 0.35f + rng.nextFloat() * 0.65f).coerceAtMost(1.2f)
                    }
                    if (rng.nextFloat() < dropProb) {
                        dropEnvR = (dropEnvR + 0.35f + rng.nextFloat() * 0.65f).coerceAtMost(1.2f)
                    }
                    val dropDecay = if (precipType == PrecipitationAudioType.SLEET_HAIL) 0.955f else 0.978f
                    dropEnvL *= dropDecay
                    dropEnvR *= dropDecay
                } else {
                    dropEnvL = 0f
                    dropEnvR = 0f
                }

                var rainL: Float
                var rainR: Float
                when (precipType) {
                    PrecipitationAudioType.SNOW -> {
                        // Soft, velvety high-damped snowfall air hush
                        rainL = pinkL * 0.42f + brownL * 0.25f
                        rainR = pinkR * 0.42f + brownR * 0.25f
                    }
                    PrecipitationAudioType.SLEET_HAIL -> {
                        // Crisp ice pellet ticks over steady rain sheet
                        rainL = pinkL * 0.36f + rainHpOutL * (0.28f + dropEnvL * 0.82f)
                        rainR = pinkR * 0.36f + rainHpOutR * (0.28f + dropEnvR * 0.82f)
                    }
                    PrecipitationAudioType.DRIZZLE -> {
                        rainL = pinkL * 0.38f + rainHpOutL * (0.16f + dropEnvL * 0.36f)
                        rainR = pinkR * 0.38f + rainHpOutR * (0.16f + dropEnvR * 0.36f)
                    }
                    else -> {
                        // Steady rain & heavy downpour
                        rainL = pinkL * 0.56f + rainHpOutL * (0.24f + dropEnvL * 0.46f)
                        rainR = pinkR * 0.56f + rainHpOutR * (0.24f + dropEnvR * 0.46f)
                    }
                }

                // Warm sheltered window/roof resonance in "Sous abri" mode (cached shelterResF constant!)
                if (shelterRes > 0.01f) {
                    val resQ = 0.68f
                    val dropAddL = if (isSnow) 0f else dropEnvL * 0.4f
                    val dropAddR = if (isSnow) 0f else dropEnvR * 0.4f
                    val rHpL = (rainL + dropAddL) - shelterResLpL - resQ * shelterResBpL
                    shelterResBpL += shelterResF * rHpL
                    shelterResLpL += shelterResF * shelterResBpL

                    val rHpR = (rainR + dropAddR) - shelterResLpR - resQ * shelterResBpR
                    shelterResBpR += shelterResF * rHpR
                    shelterResLpR += shelterResF * shelterResBpR

                    rainL = rainL * (1f - shelterRes * 0.30f) + shelterResBpL * shelterRes * 0.55f
                    rainR = rainR * (1f - shelterRes * 0.30f) + shelterResBpR * shelterRes * 0.55f
                }

                mixL += rainL * precipG * 0.62f
                mixR += rainR * precipG * 0.62f
            }

            // --- LAYER 4a: Organic Distant Thunder (strictly during storms) ---
            if (thunderAgeSec >= 0f) {
                if (isControlTick || thunderAgeSec == 0f) {
                    val progress = (thunderAgeSec / thunderDurationSec).coerceIn(0f, 1f)
                    val attack = (progress / 0.14f).coerceIn(0f, 1f)
                    val decay = exp((-progress * 3.4).toDouble()).toFloat()
                    val rollMod = 0.72f + 0.28f * sin(progress * 18.0f)
                    thunderEnv = attack * decay * rollMod
                }

                // Double low-pass rumble (~75–115 Hz) + warm sub-bass wave
                val thunderInput = whiteL * 0.65f + pinkR * 0.35f
                val tAlpha = 0.016f
                thunderLp1 += tAlpha * (thunderInput - thunderLp1)
                thunderLp2 += tAlpha * (thunderLp1 - thunderLp2)
                thunderSubPhase = (thunderSubPhase + twoPi * 54f * invSampleRate) % twoPi
                val rumble = (thunderLp2 * 4.2f + sin(thunderSubPhase) * 0.18f) * thunderEnv * 0.95f

                mixL += rumble * thunderPanL
                mixR += rumble * thunderPanR

                thunderAgeSec += invSampleRate
                if (thunderAgeSec >= thunderDurationSec) {
                    thunderAgeSec = -1f
                }
            }

            // --- LAYER 4b: Subtle Distant Daytime Birds ---
            if (birdAgeSec >= 0f) {
                if (isControlTick || birdAgeSec == 0f) {
                    val p = (birdAgeSec / birdDurationSec).coerceIn(0f, 1f)
                    // Soft 2-syllable distant bird motif
                    birdSyllableEnv = sin(p * PI.toFloat()) * (0.55f + 0.45f * sin(p * 4f * PI.toFloat()).coerceAtLeast(0f))
                    birdInstFreq = birdBaseFreq + birdChirpSlope * sin(p * 2f * PI.toFloat())
                }
                birdPhase = (birdPhase + twoPi * birdInstFreq * invSampleRate) % twoPi
                val birdSample = sin(birdPhase) * birdSyllableEnv * 0.048f

                mixL += birdSample * birdPanL
                mixR += birdSample * birdPanR

                birdAgeSec += invSampleRate
                if (birdAgeSec >= birdDurationSec) {
                    birdAgeSec = -1f
                }
            }

            // --- LAYER 4c: Sparse Gentle Water Drops (drizzle / valley fog) ---
            if (sparseDropEnv > 0.0005f) {
                sparseDropPhase = (sparseDropPhase + twoPi * sparseDropFreq * invSampleRate) % twoPi
                sparseDropFreq = (sparseDropFreq * 1.00018f).coerceAtMost(2600f)
                val dropSig = sin(sparseDropPhase) * sparseDropEnv * 0.09f
                mixL += dropSig * sparseDropPanL
                mixR += dropSig * sparseDropPanR
                sparseDropEnv *= 0.9965f
            }

            // --- Master Acoustics Low-Pass Filter (control-rate lpCoeff) ---
            masterLpL += lpCoeff * (mixL - masterLpL)
            masterLpR += lpCoeff * (mixR - masterLpR)

            // Subtle warm enclosure smoothing in Sheltered mode
            val finalL: Float
            val finalR: Float
            if (shelterRes > 0.01f) {
                shelterLpL += 0.22f * (masterLpL - shelterLpL)
                shelterLpR += 0.22f * (masterLpR - shelterLpR)
                finalL = lerp(masterLpL, shelterLpL, shelterRes * 0.45f)
                finalR = lerp(masterLpR, shelterLpR, shelterRes * 0.45f)
            } else {
                finalL = masterLpL
                finalR = masterLpR
            }

            // Soft analog saturation (branchless Padé tanh) + master gain -> 16-bit stereo PCM
            if (!masterLpL.isFinite() || !masterLpR.isFinite()) {
                masterLpL = 0f; masterLpR = 0f
                windLpL = 0f; windBpL = 0f; windLpR = 0f; windBpR = 0f
                shelterLpL = 0f; shelterLpR = 0f
                shelterResLpL = 0f; shelterResBpL = 0f
                shelterResLpR = 0f; shelterResBpR = 0f
            }
            val rawOutL = fastTanh(finalL * masterG * 1.35f)
            val rawOutR = fastTanh(finalR * masterG * 1.35f)
            val outL = if (rawOutL.isFinite()) rawOutL else 0f
            val outR = if (rawOutR.isFinite()) rawOutR else 0f
            val idx = i * 2
            outStereoPcm[idx] = (outL * 32760f).toInt().coerceIn(-32767, 32767).toShort()
            outStereoPcm[idx + 1] = (outR * 32760f).toInt().coerceIn(-32767, 32767).toShort()
        }

        // Persist end-of-block smoothed states
        curBedGain = endBedGain
        curCricketGain = endCricketGain
        curWindGain = endWindGain
        curWindCutoffHz = endWindCutoff
        curGustIntensity = endGustIntensity
        curGustRateHz = endGustRate
        curPrecipGain = endPrecipGain
        curPrecipDensity = endPrecipDensity
        curLowPassHz = endLowPass
        curShelterResonance = endShelterRes
        curMasterGain = endMasterGain
    }

    private fun updateStochasticSchedulers(dtSec: Float, target: SoundscapeMixProfile) {
        // 1. Thunder (ONLY during true thunderstorms, natural 12–35 s intervals)
        if (target.thunderEnabled) {
            if (thunderAgeSec < 0f) {
                thunderCountdownSec -= dtSec
                if (thunderCountdownSec <= 0f) {
                    thunderAgeSec = 0f
                    thunderDurationSec = 4.8f + rng.nextFloat() * 4.2f
                    val pan = 0.25f + rng.nextFloat() * 0.50f
                    thunderPanL = 1f - pan
                    thunderPanR = pan
                    val span = (target.thunderMaxIntervalSec - target.thunderMinIntervalSec).coerceAtLeast(1f)
                    thunderCountdownSec = target.thunderMinIntervalSec + rng.nextFloat() * span
                }
            }
        } else {
            thunderCountdownSec = 6f + rng.nextFloat() * 8f
        }

        // 2. Subtle daytime birds (ONLY dry mild day < 20 km/h wind, > 5°C)
        if (target.birdsEnabled) {
            if (birdAgeSec < 0f) {
                birdCountdownSec -= dtSec
                if (birdCountdownSec <= 0f) {
                    birdAgeSec = 0f
                    birdDurationSec = 0.30f + rng.nextFloat() * 0.35f
                    birdBaseFreq = 2100f + rng.nextFloat() * 1400f
                    birdChirpSlope = 280f + rng.nextFloat() * 520f
                    val pan = 0.2f + rng.nextFloat() * 0.6f
                    birdPanL = 1f - pan
                    birdPanR = pan
                    birdCountdownSec = 6f + rng.nextFloat() * 12f
                }
            }
        } else {
            birdCountdownSec = 5f + rng.nextFloat() * 6f
        }

        // 3. Sparse drops in light drizzle / valley fog
        if (target.sparseDropsEnabled) {
            sparseDropCountdownSec -= dtSec
            if (sparseDropCountdownSec <= 0f) {
                sparseDropPhase = 0f
                sparseDropEnv = 0.45f + rng.nextFloat() * 0.55f
                sparseDropFreq = 1100f + rng.nextFloat() * 750f
                val pan = 0.15f + rng.nextFloat() * 0.70f
                sparseDropPanL = 1f - pan
                sparseDropPanR = pan
                sparseDropCountdownSec = 0.9f + rng.nextFloat() * 2.8f
            }
        }
    }

    private fun nextPinkLeft(white: Float): Float {
        p0L = 0.99886f * p0L + white * 0.0555179f
        p1L = 0.99332f * p1L + white * 0.0750759f
        p2L = 0.96900f * p2L + white * 0.1538520f
        p3L = 0.86650f * p3L + white * 0.3104856f
        p4L = 0.55000f * p4L + white * 0.5329522f
        p5L = -0.7616f * p5L - white * 0.0168980f
        val pink = (p0L + p1L + p2L + p3L + p4L + p5L + p6L + white * 0.5362f) * 0.11f
        p6L = white * 0.115926f
        return pink
    }

    private fun nextPinkRight(white: Float): Float {
        p0R = 0.99886f * p0R + white * 0.0555179f
        p1R = 0.99332f * p1R + white * 0.0750759f
        p2R = 0.96900f * p2R + white * 0.1538520f
        p3R = 0.86650f * p3R + white * 0.3104856f
        p4R = 0.55000f * p4R + white * 0.5329522f
        p5R = -0.7616f * p5R - white * 0.0168980f
        val pink = (p0R + p1R + p2R + p3R + p4R + p5R + p6R + white * 0.5362f) * 0.11f
        p6R = white * 0.115926f
        return pink
    }

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t
}
