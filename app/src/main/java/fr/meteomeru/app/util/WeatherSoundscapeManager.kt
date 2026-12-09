package fr.meteomeru.app.util

import android.content.Context
import kotlinx.coroutines.flow.StateFlow

/**
 * Référentiel des 10 ambiances météo stéréo 44,1 kHz (utilisées comme préréglages d'écoute
 * et correspondances visuelles du moteur DSP temps réel 4 couches).
 */
enum class WeatherAmbianceType(
    val title: String,
    val shortLabel: String,
    val subtitle: String,
    val freesoundKeywords: String,
    val emoji: String
) {
    SUNNY_MEADOW_BIRDS(
        title = "Plein soleil & oiseaux",
        shortLabel = "Soleil, brise & oiseaux discrets",
        subtitle = "Air extérieur doux sous une brise légère et chants d'oiseaux espacés au loin",
        freesoundKeywords = "sunny meadow birdsong, blackbird robin garden, gentle spring breeze",
        emoji = "☀️"
    ),
    GENTLE_CLOUDY_BREEZE(
        title = "Ciel nuageux & brise douce",
        shortLabel = "Nuages & souffle apaisant",
        subtitle = "Ondulation continue de l'air sous un ciel voilé ou variable",
        freesoundKeywords = "soft breeze poplars, calm overcast air, gentle foliage rustle",
        emoji = "⛅"
    ),
    LIGHT_RAIN(
        title = "Pluie fine / Bruine",
        shortLabel = "Bruine & gouttes délicates",
        subtitle = "Bruine légère et gouttelettes éparses sans boucle répétitive",
        freesoundKeywords = "stereo drizzle leaves, gentle rain droplets foliage, soft rainfall",
        emoji = "🌧️"
    ),
    HEAVY_RAIN_ROOF(
        title = "Pluie battante / Averses",
        shortLabel = "Forte pluie & rafales",
        subtitle = "Rideau de pluie soutenu et rafales organiques (Extérieur ou Sous abri)",
        freesoundKeywords = "heavy rain skylight window, attic zinc roof rain, cozy storm interior",
        emoji = "🪟"
    ),
    HAIL_SLEET_ICE(
        title = "Grêle, grésil & verglas",
        shortLabel = "Grésil & billes de glace",
        subtitle = "Impacts cristallins de grésil et rafales froides continues",
        freesoundKeywords = "hail pellets window, sleet on slate roof, freezing rain ice ticks",
        emoji = "🧊"
    ),
    DISTANT_THUNDER(
        title = "Orage, éclairs & tonnerre",
        shortLabel = "Orage & roulements aléatoires",
        subtitle = "Pluie d'orage enveloppante, rafales et roulements de tonnerre espacés (12–35 s)",
        freesoundKeywords = "distant valley thunder rumble, rolling thunder stereo, thunderstorm rain",
        emoji = "⛈️"
    ),
    WIND_TREES(
        title = "Vent fort & rafales",
        shortLabel = "Houle de vent & rafales",
        subtitle = "Vent continu modulé en temps réel balayant le plateau du Pays de Thelle",
        freesoundKeywords = "strong wind oak canopy, sweeping plateau gusts, organic wind trees",
        emoji = "🍃"
    ),
    FOG_VALLEY_MIST(
        title = "Brouillard & inversion",
        shortLabel = "Brume de vallée & rosée",
        subtitle = "Calme ouaté de la vallée de l'Esches sous le brouillard et gouttes espacées",
        freesoundKeywords = "dense valley fog silence, mist condensation water drips, muffled air",
        emoji = "🌫️"
    ),
    WINTER_SNOW(
        title = "Neige & bise d'hiver",
        shortLabel = "Neige feutrée & vent d'hiver",
        subtitle = "Silence feutré d'un manteau neigeux combiné au souffle hivernal en direct",
        freesoundKeywords = "snowfall acoustic hush, soft winter drift breeze, crisp frost air",
        emoji = "❄️"
    ),
    QUIET_NIGHT_ASTRO(
        title = "Ciel Nocturne / Astro",
        shortLabel = "Nuit calme & air nocturne",
        subtitle = "Air nocturne apaisant (grillons discrets uniquement par nuit douce ≥ 14 °C)",
        freesoundKeywords = "quiet country night stereo, distant field crickets, starry sky air",
        emoji = "🌙"
    );

    companion object {
        /**
         * Détermine automatiquement l'ambiance météo de référence correspondant aux conditions
         * actuelles, avec hystérésis sur le vent.
         */
        fun resolveForWeather(
            weatherCode: Int,
            isDay: Boolean,
            precipitationMm: Double,
            windSpeedKmh: Double,
            windGustsKmh: Double,
            activeSectionIndex: Int = 0,
            currentAmbiance: WeatherAmbianceType? = null
        ): WeatherAmbianceType {
            // 1. Orages ou tempête violente sous forte pluie
            if (weatherCode in listOf(95, 96, 99) || (windGustsKmh >= 65.0 && precipitationMm >= 1.5)) {
                return DISTANT_THUNDER
            }

            // 2. Grêle, grésil, bruine ou pluie verglaçante
            if (weatherCode in listOf(56, 57, 66, 67, 77)) {
                return HAIL_SLEET_ICE
            }

            // 3. Chutes de neige / Averses de neige
            if (weatherCode in listOf(71, 73, 75, 85, 86)) {
                return WINTER_SNOW
            }

            // 4. Pluie battante ou pluie combinée aux rafales
            if (weatherCode in listOf(63, 65, 81, 82) ||
                precipitationMm >= 1.5 ||
                (precipitationMm >= 0.4 && (windSpeedKmh >= 24.0 || windGustsKmh >= 38.0))
            ) {
                return HEAVY_RAIN_ROOF
            }

            // 5. Pluie fine / Bruine
            if (weatherCode in listOf(51, 53, 55, 61, 80) || precipitationMm >= 0.1) {
                return LIGHT_RAIN
            }

            // 6. Vent soutenu (avec hystérésis anti-basculement jour & nuit)
            val wasPlayingWind = currentAmbiance == WIND_TREES
            val windSpeedThreshold = if (wasPlayingWind) 16.0 else 20.0
            val windGustsThreshold = if (wasPlayingWind) 28.0 else 32.0

            if (windSpeedKmh >= windSpeedThreshold || windGustsKmh >= windGustsThreshold) {
                return WIND_TREES
            }

            // 7. Brouillard & brouillard givrant (Inversion thermique en vallée)
            if (weatherCode in listOf(45, 48)) {
                return FOG_VALLEY_MIST
            }

            // 8. Nuit calme
            if (!isDay) {
                return QUIET_NIGHT_ASTRO
            }

            // 9. Journée ensoleillée ou belles éclaircies calmes
            if (weatherCode in listOf(0, 1) || (weatherCode == 2 && windSpeedKmh < 15.0 && windGustsKmh < 25.0)) {
                return SUNNY_MEADOW_BIRDS
            }

            // 10. Journée nuageuse ou couverte calme
            return GENTLE_CLOUDY_BREEZE
        }
    }
}

/**
 * Façade publique du moteur audio météo 4 couches temps réel [AudioWeatherManager]
 * (stéréo 44,1 kHz, 100 % hors Main Thread, avec AudioFocus natif et mode Extérieur / Sous abri).
 */
object WeatherSoundscapeManager {
    const val DEFAULT_DISCREET_VOLUME = AudioWeatherManager.DEFAULT_DISCREET_VOLUME

    val isSoundEnabledFlow: StateFlow<Boolean> get() = AudioWeatherManager.isSoundEnabledFlow
    val volumeFlow: StateFlow<Float> get() = AudioWeatherManager.volumeFlow
    val isAutoSyncFlow: StateFlow<Boolean> get() = AudioWeatherManager.isAutoSyncFlow
    val acousticsModeFlow: StateFlow<AudioAcousticsMode> get() = AudioWeatherManager.acousticsModeFlow
    val activeAmbianceFlow: StateFlow<WeatherAmbianceType> get() = AudioWeatherManager.activeAmbianceFlow
    val mixProfileFlow: StateFlow<SoundscapeMixProfile> get() = AudioWeatherManager.mixProfileFlow
    val playbackStatusFlow: StateFlow<AudioPlaybackStatus> get() = AudioWeatherManager.playbackStatusFlow

    fun init(context: Context) = AudioWeatherManager.init(context)

    fun toggleSoundEnabled(context: Context): Boolean = AudioWeatherManager.toggleSoundEnabled(context)

    fun setSoundEnabled(context: Context, enabled: Boolean) = AudioWeatherManager.setSoundEnabled(context, enabled)

    fun setVolumeLive(volume: Float) = AudioWeatherManager.setVolumeLive(volume)

    fun setVolume(context: Context, volume: Float) = AudioWeatherManager.setVolume(context, volume)

    fun setAutoSync(context: Context, autoSync: Boolean) = AudioWeatherManager.setAutoSync(context, autoSync)

    fun setAcousticsMode(context: Context, mode: AudioAcousticsMode) =
        AudioWeatherManager.setAcousticsMode(context, mode)

    fun selectManualAmbiance(context: Context, type: WeatherAmbianceType, autoEnableSound: Boolean = true) =
        AudioWeatherManager.selectManualAmbiance(context, type, autoEnableSound)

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
    ) = AudioWeatherManager.updateWeatherContext(
        context = context,
        weatherCode = weatherCode,
        isDay = isDay,
        temperatureC = temperatureC,
        precipitationMm = precipitationMm,
        windSpeedKmh = windSpeedKmh,
        windGustsKmh = windGustsKmh,
        humidity = humidity,
        cloudCover = cloudCover
    )

    fun onAppForegrounded(context: Context) = AudioWeatherManager.onAppForegrounded(context)

    fun onAppBackgrounded() = AudioWeatherManager.onAppBackgrounded()

    fun releaseAllImmediate() = AudioWeatherManager.releaseAllImmediate()
}
