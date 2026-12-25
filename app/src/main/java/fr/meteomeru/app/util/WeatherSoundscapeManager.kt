package fr.meteomeru.app.util

import android.content.Context
import kotlinx.coroutines.flow.StateFlow

/**
 * Référentiel des 10 ambiances météo stéréo 32 kHz (utilisées comme préréglages d'écoute
 * et correspondances visuelles du moteur DSP temps réel 4 couches).
 */
enum class WeatherAmbianceType(
    val title: String,
    val shortLabel: String,
    val subtitle: String,
    val emoji: String
) {
    SUNNY_MEADOW_BIRDS(
        title = "Plein soleil & oiseaux",
        shortLabel = "Soleil, brise & oiseaux discrets",
        subtitle = "Air extérieur doux sous une brise légère et chants d'oiseaux espacés au loin",
        emoji = "☀️"
    ),
    GENTLE_CLOUDY_BREEZE(
        title = "Ciel nuageux & brise douce",
        shortLabel = "Nuages & souffle apaisant",
        subtitle = "Ondulation continue de l'air sous un ciel voilé ou variable",
        emoji = "⛅"
    ),
    LIGHT_RAIN(
        title = "Pluie fine / Bruine",
        shortLabel = "Bruine & gouttes délicates",
        subtitle = "Bruine légère et gouttelettes éparses sans boucle répétitive",
        emoji = "🌧️"
    ),
    HEAVY_RAIN_ROOF(
        title = "Pluie battante / Averses",
        shortLabel = "Forte pluie & rafales",
        subtitle = "Rideau de pluie soutenu et rafales organiques (Extérieur ou Sous abri)",
        emoji = "🪟"
    ),
    HAIL_SLEET_ICE(
        title = "Grêle, grésil & verglas",
        shortLabel = "Grésil & billes de glace",
        subtitle = "Impacts cristallins de grésil et rafales froides continues",
        emoji = "🧊"
    ),
    DISTANT_THUNDER(
        title = "Orage, éclairs & tonnerre",
        shortLabel = "Orage & roulements aléatoires",
        subtitle = "Pluie d'orage enveloppante, rafales et roulements de tonnerre espacés (12–35 s)",
        emoji = "⛈️"
    ),
    WIND_TREES(
        title = "Vent fort & rafales",
        shortLabel = "Houle de vent & rafales",
        subtitle = "Vent continu modulé en temps réel balayant les plaines dégagées",
        emoji = "🍃"
    ),
    FOG_VALLEY_MIST(
        title = "Brouillard & inversion",
        shortLabel = "Brume de vallée & rosée",
        subtitle = "Calme ouaté sous le brouillard de vallée et gouttes de rosée espacées",
        emoji = "🌫️"
    ),
    WINTER_SNOW(
        title = "Neige & bise d'hiver",
        shortLabel = "Neige feutrée & vent d'hiver",
        subtitle = "Silence feutré d'un manteau neigeux combiné au souffle hivernal en direct",
        emoji = "❄️"
    ),
    QUIET_NIGHT_ASTRO(
        title = "Ciel Nocturne / Astro",
        shortLabel = "Nuit calme & air nocturne",
        subtitle = "Air nocturne apaisant (grillons discrets uniquement par nuit douce ≥ 14 °C)",
        emoji = "🌙"
    );

    fun localizedTitle(): String = when (this) {
        SUNNY_MEADOW_BIRDS -> AppStrings.tr("Plein soleil & oiseaux", "Sunny sky & birdsong")
        GENTLE_CLOUDY_BREEZE -> AppStrings.tr("Ciel nuageux & brise douce", "Cloudy sky & gentle breeze")
        LIGHT_RAIN -> AppStrings.tr("Pluie fine / Bruine", "Light rain / Drizzle")
        HEAVY_RAIN_ROOF -> AppStrings.tr("Pluie battante / Averses", "Heavy rain / Showers")
        HAIL_SLEET_ICE -> AppStrings.tr("Grêle, grésil & verglas", "Hail, sleet & ice")
        DISTANT_THUNDER -> AppStrings.tr("Orage, éclairs & tonnerre", "Thunderstorm & thunder")
        WIND_TREES -> AppStrings.tr("Vent fort & rafales", "Strong wind & gusts")
        FOG_VALLEY_MIST -> AppStrings.tr("Brouillard & inversion", "Fog & inversion")
        WINTER_SNOW -> AppStrings.tr("Neige & bise d'hiver", "Snow & winter breeze")
        QUIET_NIGHT_ASTRO -> AppStrings.tr("Ciel Nocturne / Astro", "Night sky / Astro")
    }

    fun localizedShortLabel(): String = when (this) {
        SUNNY_MEADOW_BIRDS -> AppStrings.tr("Soleil, brise & oiseaux discrets", "Sun, breeze & gentle birds")
        GENTLE_CLOUDY_BREEZE -> AppStrings.tr("Nuages & souffle apaisant", "Clouds & soothing breeze")
        LIGHT_RAIN -> AppStrings.tr("Bruine & gouttes délicates", "Drizzle & soft drops")
        HEAVY_RAIN_ROOF -> AppStrings.tr("Forte pluie & rafales", "Heavy rain & gusts")
        HAIL_SLEET_ICE -> AppStrings.tr("Grésil & billes de glace", "Sleet & ice pellets")
        DISTANT_THUNDER -> AppStrings.tr("Orage & roulements aléatoires", "Storm & rolling thunder")
        WIND_TREES -> AppStrings.tr("Houle de vent & rafales", "Wind swell & gusts")
        FOG_VALLEY_MIST -> AppStrings.tr("Brume de vallée & rosée", "Valley mist & dew")
        WINTER_SNOW -> AppStrings.tr("Neige feutrée & vent d'hiver", "Hushed snow & winter wind")
        QUIET_NIGHT_ASTRO -> AppStrings.tr("Nuit calme & air nocturne", "Calm night & night air")
    }

    fun localizedSubtitle(): String = when (this) {
        SUNNY_MEADOW_BIRDS -> AppStrings.tr(
            "Air extérieur doux sous une brise légère et chants d'oiseaux espacés au loin",
            "Mild outdoor air with a light breeze and distant birdsong"
        )
        GENTLE_CLOUDY_BREEZE -> AppStrings.tr(
            "Ondulation continue de l'air sous un ciel voilé ou variable",
            "Soft continuous airflow under overcast or partly cloudy skies"
        )
        LIGHT_RAIN -> AppStrings.tr(
            "Bruine légère et gouttelettes éparses sans boucle répétitive",
            "Gentle drizzle and scattered droplets with zero repetitive loops"
        )
        HEAVY_RAIN_ROOF -> AppStrings.tr(
            "Rideau de pluie soutenu et rafales organiques (Extérieur ou Sous abri)",
            "Sustained rainfall and organic gusts (Outdoors or Sheltered)"
        )
        HAIL_SLEET_ICE -> AppStrings.tr(
            "Impacts cristallins de grésil et rafales froides continues",
            "Crisp sleet impacts and steady cold gusts"
        )
        DISTANT_THUNDER -> AppStrings.tr(
            "Pluie d'orage enveloppante, rafales et roulements de tonnerre espacés (12–35 s)",
            "Immersive storm rain, gusts, and spaced thunder rumbles (12–35 s)"
        )
        WIND_TREES -> AppStrings.tr(
            "Vent continu modulé en temps réel balayant les plaines dégagées",
            "Continuous live-modulated wind sweeping across the plateau"
        )
        FOG_VALLEY_MIST -> AppStrings.tr(
            "Calme ouaté sous le brouillard de vallée et gouttes de rosée espacées",
            "Muffled stillness under valley fog with spaced dew drips"
        )
        WINTER_SNOW -> AppStrings.tr(
            "Silence feutré d'un manteau neigeux combiné au souffle hivernal en direct",
            "Soft acoustic hush of snow combined with a live winter breeze"
        )
        QUIET_NIGHT_ASTRO -> AppStrings.tr(
            "Air nocturne apaisant (grillons discrets uniquement par nuit douce ≥ 14 °C)",
            "Soothing night air (subtle crickets only on mild nights ≥ 14 °C)"
        )
    }

    companion object {
        private val THUNDER_CODES = setOf(95, 96, 99)
        private val SLEET_CODES = setOf(56, 57, 66, 67, 77)
        private val SNOW_CODES = setOf(71, 73, 75, 85, 86)
        private val HEAVY_RAIN_CODES = setOf(63, 65, 81, 82)
        private val LIGHT_RAIN_CODES = setOf(51, 53, 55, 61, 80)
        private val FOG_CODES = setOf(45, 48)
        private val SUNNY_CODES = setOf(0, 1)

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
            if (weatherCode in THUNDER_CODES || (windGustsKmh >= 65.0 && precipitationMm >= 1.5)) {
                return DISTANT_THUNDER
            }

            // 2. Grêle, grésil, bruine ou pluie verglaçante
            if (weatherCode in SLEET_CODES) {
                return HAIL_SLEET_ICE
            }

            // 3. Chutes de neige / Averses de neige
            if (weatherCode in SNOW_CODES) {
                return WINTER_SNOW
            }

            // 4. Pluie battante ou pluie combinée aux rafales
            if (weatherCode in HEAVY_RAIN_CODES ||
                precipitationMm >= 1.5 ||
                (precipitationMm >= 0.4 && (windSpeedKmh >= 24.0 || windGustsKmh >= 38.0))
            ) {
                return HEAVY_RAIN_ROOF
            }

            // 5. Pluie fine / Bruine
            if (weatherCode in LIGHT_RAIN_CODES || precipitationMm >= 0.1) {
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
            if (weatherCode in FOG_CODES) {
                return FOG_VALLEY_MIST
            }

            // 8. Nuit calme
            if (!isDay) {
                return QUIET_NIGHT_ASTRO
            }

            // 9. Journée ensoleillée ou belles éclaircies calmes
            if (weatherCode in SUNNY_CODES || (weatherCode == 2 && windSpeedKmh < 15.0 && windGustsKmh < 25.0)) {
                return SUNNY_MEADOW_BIRDS
            }

            // 10. Journée nuageuse ou couverte calme
            return GENTLE_CLOUDY_BREEZE
        }
    }
}

/**
 * Façade publique du moteur audio météo 4 couches temps réel [AudioWeatherManager]
 * (stéréo 32 kHz, 100 % hors Main Thread, avec AudioFocus natif et mode Extérieur / Fenêtre / Sous abri).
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
    val mixWithMusicFlow: StateFlow<Boolean> get() = AudioWeatherManager.mixWithMusicFlow
    val backgroundPlaybackFlow: StateFlow<Boolean> get() = AudioWeatherManager.backgroundPlaybackFlow
    val sleepTimerRemainingSecFlow: StateFlow<Int> get() = AudioWeatherManager.sleepTimerRemainingSecFlow
    val layerMixFlow: StateFlow<SoundscapeLayerMix> get() = AudioWeatherManager.layerMixFlow
    val thunderFlashSignalFlow: StateFlow<Long> get() = AudioWeatherManager.thunderFlashSignalFlow

    fun init(context: Context) = AudioWeatherManager.init(context)

    fun toggleSoundEnabled(context: Context): Boolean = AudioWeatherManager.toggleSoundEnabled(context)

    fun setSoundEnabled(context: Context, enabled: Boolean) = AudioWeatherManager.setSoundEnabled(context, enabled)

    fun pausePlaybackFromService(context: Context) = AudioWeatherManager.pausePlaybackFromService(context)

    fun resumePlaybackFromService(context: Context) = AudioWeatherManager.resumePlaybackFromService(context)

    fun setVolumeLive(volume: Float) = AudioWeatherManager.setVolumeLive(volume)

    fun setVolume(context: Context, volume: Float) = AudioWeatherManager.setVolume(context, volume)

    fun setAutoSync(context: Context, autoSync: Boolean) = AudioWeatherManager.setAutoSync(context, autoSync)

    fun setAcousticsMode(context: Context, mode: AudioAcousticsMode) =
        AudioWeatherManager.setAcousticsMode(context, mode)

    fun setMixWithMusic(context: Context, enabled: Boolean) =
        AudioWeatherManager.setMixWithMusic(context, enabled)

    fun setBackgroundPlayback(context: Context, enabled: Boolean) =
        AudioWeatherManager.setBackgroundPlayback(context, enabled)

    fun setSleepTimerMinutes(context: Context, minutes: Int) =
        AudioWeatherManager.setSleepTimerMinutes(context, minutes)

    fun setLayerMixLive(mix: SoundscapeLayerMix) =
        AudioWeatherManager.setLayerMixLive(mix)

    fun setLayerMix(context: Context, mix: SoundscapeLayerMix) =
        AudioWeatherManager.setLayerMix(context, mix)

    fun resetLayerMix(context: Context) =
        AudioWeatherManager.resetLayerMix(context)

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

    fun onForegroundServiceDestroyed() = AudioWeatherManager.onForegroundServiceDestroyed()

    fun releaseAllImmediate() = AudioWeatherManager.releaseAllImmediate()
}
