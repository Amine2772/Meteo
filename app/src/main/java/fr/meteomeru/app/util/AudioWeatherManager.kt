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
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import fr.meteomeru.app.util.audio.WeatherSoundscapeService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.Executors
import kotlin.coroutines.coroutineContext

/**
 * Moteur audio météo DSP temps réel 4 couches — 100 % hors Main Thread :
 * - Flux PCM stéréo 32 kHz via [AudioTrack] sur coroutine dédiée mono-thread.
 * - Zéro allocation dans la boucle de rendu audio (moteur [FourLayerWeatherDsp]).
 * - Fondu anti-clic de 50 ms à l'arrêt/pause/arrière-plan.
 * - Gestion native d'Android [AudioManager] AudioFocus (ou mode mixage avec musique).
 * - Lecture optionnelle en arrière-plan via [WeatherSoundscapeService] (`mediaPlayback` FGS).
 * - Minuterie de sommeil avec fondu doux sur les 2 dernières minutes.
 */
object AudioWeatherManager {
    private const val TAG = "AudioWeatherManager"
    private const val PREFS_NAME = "meteo_meru_soundscape_prefs"
    private const val KEY_SOUND_ENABLED = "sound_enabled"
    private const val KEY_AUTO_SYNC = "sound_auto_sync"
    private const val KEY_MANUAL_AMBIANCE = "sound_manual_ambiance"

    private const val SAMPLE_RATE = 32_000
    private const val CHANNELS = 2
    private const val BUFFER_FRAMES = 1024 // ~32 ms par bloc (latence douce & faible CPU)
    private const val FADE_OUT_WAIT_MS = 75L
    private const val SLEEP_FADE_WINDOW_SEC = 120
    private const val SILENT_RELEASE_MS = 15_000L

    const val DEFAULT_DISCREET_VOLUME = WeatherPreferencesManager.DEFAULT_AUDIO_VOLUME

    // Serialized single-lane lifecycle dispatcher prevents start/stop/focus races from reordering
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    // Dedicated parallel IO scope for heavy OGG sample decoding so Mute/Volume/Stop stays instant
    private val sampleLoaderScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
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

    private val _mixWithMusicFlow = MutableStateFlow(false)
    val mixWithMusicFlow: StateFlow<Boolean> = _mixWithMusicFlow.asStateFlow()

    private val _backgroundPlaybackFlow = MutableStateFlow(false)
    val backgroundPlaybackFlow: StateFlow<Boolean> = _backgroundPlaybackFlow.asStateFlow()

    private val _sleepTimerRemainingSecFlow = MutableStateFlow(0)
    val sleepTimerRemainingSecFlow: StateFlow<Int> = _sleepTimerRemainingSecFlow.asStateFlow()

    private val _layerMixFlow = MutableStateFlow(SoundscapeLayerMix.DEFAULT)
    val layerMixFlow: StateFlow<SoundscapeLayerMix> = _layerMixFlow.asStateFlow()

    private val _thunderFlashSignalFlow = MutableStateFlow(0L)
    val thunderFlashSignalFlow: StateFlow<Long> = _thunderFlashSignalFlow.asStateFlow()

    @Volatile
    private var appContextRef: Context? = null

    @Volatile
    private var isInitialized = false

    @Volatile
    private var isInitCompleted = false

    private val dirtyKeysBeforeInit = HashSet<String>()
    private const val KEY_RUNTIME_VOLUME = "runtime_volume"
    private const val KEY_RUNTIME_ACOUSTICS = "runtime_acoustics"
    private const val KEY_RUNTIME_MIX_WITH_MUSIC = "runtime_mix_with_music"
    private const val KEY_RUNTIME_BACKGROUND = "runtime_background"
    private const val KEY_RUNTIME_LAYER_MIX = "runtime_layer_mix"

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
    private var sleepTimerFadeMultiplier = 1.0f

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
    @Volatile
    private var activeDsp: FourLayerWeatherDsp? = null
    @Volatile
    private var cachedSampleBank: WeatherAudioSampleBank? = null
    private val sampleBankLoadStarted = java.util.concurrent.atomic.AtomicBoolean(false)
    @Volatile
    private var sampleBankLoadingActive: Boolean = false
    @Volatile
    private var fadeOutPending: Boolean = false
    private val audioTrackLock = Any()
    private var audioFocusRequest: AudioFocusRequest? = null
    private var noisyReceiverRegistered: Boolean = false
    private val sleepTimerLock = Any()
    private var sleepTimerJob: Job? = null
    @Volatile
    private var serviceStarted: Boolean = false
    @Volatile
    private var serviceIsPlaying: Boolean = false
    @Volatile
    private var keepForegroundServiceOnStop: Boolean = false
    private val serviceGeneration = java.util.concurrent.atomic.AtomicLong(0L)
    @Volatile
    private var activeServiceGeneration: Long = 0L
    private val engineGeneration = java.util.concurrent.atomic.AtomicLong(0L)

    private fun shouldRunNow(): Boolean =
        _isSoundEnabledFlow.value && (isAppInForeground || _backgroundPlaybackFlow.value)

    private fun silenceTrackImmediate(inline: Boolean = false) {
        val target = activeAudioTrack ?: return
        val block = {
            synchronized(audioTrackLock) {
                if (activeAudioTrack === target) {
                    fr.meteomeru.app.util.runSuspendQuietly {
                        if (target.playState == AudioTrack.PLAYSTATE_PLAYING) {
                            target.pause()
                        }
                        target.flush()
                    }
                }
            }
        }
        if (inline) {
            block()
        } else {
            // Never invoke AudioTrack.pause()/flush() Binder IPC synchronously on the Main Thread
            ioScope.launch {
                block()
            }
        }
    }

    private val becomingNoisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                Log.d(TAG, "Audio becoming noisy (headphones/Bluetooth disconnected) -> pausing soundscape")
                markDirtyBeforeInit(KEY_SOUND_ENABLED)
                pausedByTransientFocusLoss = false
                keepForegroundServiceOnStop = false
                cancelSleepTimerInternal()
                _isSoundEnabledFlow.value = false
                _playbackStatusFlow.value = AudioPlaybackStatus.IDLE
                requestDspFadeOut()
                val ctx = context?.applicationContext ?: appContextRef
                ioScope.launch {
                    fadeOutAndStopEngine(abandonFocus = true, newStatus = AudioPlaybackStatus.IDLE)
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
        if (_mixWithMusicFlow.value) return@OnAudioFocusChangeListener
        when (focusChange) {
            AudioManager.AUDIOFOCUS_GAIN -> {
                hasAudioFocus = true
                focusDuckMultiplier = 1.0f
                val shouldResume = pausedByTransientFocusLoss && shouldRunNow()
                pausedByTransientFocusLoss = false
                if (shouldResume) {
                    appContextRef?.let { ctx ->
                        ioScope.launch { ensureEngineRunning(ctx) }
                    }
                } else if (activeRenderJob?.isActive == true && hasAudioFocus) {
                    _playbackStatusFlow.value = AudioPlaybackStatus.PLAYING
                    appContextRef?.let { ctx ->
                        ioScope.launch { syncServicePlaybackStateIfStarted(ctx, isPlaying = true) }
                    }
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
                    val keepService = _backgroundPlaybackFlow.value
                    pausedByTransientFocusLoss = true
                    if (keepService) keepForegroundServiceOnStop = true
                    _playbackStatusFlow.value = AudioPlaybackStatus.PAUSED_FOCUS
                    requestDspFadeOut()
                    val ctx = appContextRef
                    ioScope.launch {
                        if (keepService && ctx != null) {
                            syncServicePlaybackStateIfStarted(ctx, isPlaying = false)
                        }
                        fadeOutAndStopEngine(
                            abandonFocus = false,
                            newStatus = AudioPlaybackStatus.PAUSED_FOCUS,
                            keepForegroundService = keepService
                        )
                    }
                }
            }
            AudioManager.AUDIOFOCUS_LOSS -> {
                hasAudioFocus = false
                pausedByTransientFocusLoss = false
                keepForegroundServiceOnStop = false
                focusDuckMultiplier = 1.0f
                cancelSleepTimerInternal()
                _isSoundEnabledFlow.value = false
                _playbackStatusFlow.value = AudioPlaybackStatus.IDLE
                requestDspFadeOut()
                appContextRef?.let { ctx ->
                    ioScope.launch {
                        ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
                            putBoolean(KEY_SOUND_ENABLED, false)
                        }
                    }
                }
                ioScope.launch {
                    fadeOutAndStopEngine(abandonFocus = true, newStatus = AudioPlaybackStatus.IDLE)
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
            val savedMixWithMusic = WeatherPreferencesManager.getAudioMixWithMusic(appContext)
            val savedBackground = WeatherPreferencesManager.getAudioBackgroundPlayback(appContext)
            val savedLayerMix = WeatherPreferencesManager.getAudioLayerMix(appContext)

            var dirtySnapshot: Set<String> = emptySet()
            var resolvedAutoSync = savedAutoSync
            var resolvedAmbiance = savedAmbiance
            var resolvedAcoustics = savedAcoustics

            synchronized(engineLock) {
                val dirty = dirtyKeysBeforeInit.toSet()
                dirtySnapshot = dirty
                if (KEY_AUTO_SYNC !in dirty) _isAutoSyncFlow.value = savedAutoSync
                if (KEY_RUNTIME_ACOUSTICS !in dirty) _acousticsModeFlow.value = savedAcoustics
                if (KEY_RUNTIME_VOLUME !in dirty) _volumeFlow.value = savedVolume
                if (KEY_RUNTIME_MIX_WITH_MUSIC !in dirty) _mixWithMusicFlow.value = savedMixWithMusic
                if (KEY_RUNTIME_BACKGROUND !in dirty) _backgroundPlaybackFlow.value = savedBackground
                if (KEY_RUNTIME_LAYER_MIX !in dirty) _layerMixFlow.value = savedLayerMix
                if (KEY_MANUAL_AMBIANCE !in dirty) _activeAmbianceFlow.value = savedAmbiance
                if (KEY_SOUND_ENABLED !in dirty) _isSoundEnabledFlow.value = savedEnabled
                dirtyKeysBeforeInit.clear()
                isInitCompleted = true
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

            if (shouldRunNow()) {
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
        setSoundEnabledInternal(context, enabled, resetSleepFade = true)
    }

    internal fun setSoundEnabledInternal(
        context: Context,
        enabled: Boolean,
        resetSleepFade: Boolean
    ) {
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

        if (enabled && (isAppInForeground || _backgroundPlaybackFlow.value)) {
            keepForegroundServiceOnStop = false
            ioScope.launch {
                ensureEngineRunning(appContext)
            }
        } else {
            if (!enabled) {
                keepForegroundServiceOnStop = false
                cancelSleepTimerInternal(resetFade = resetSleepFade)
            }
            val nextStatus = if (enabled) AudioPlaybackStatus.PAUSED_BACKGROUND else AudioPlaybackStatus.IDLE
            _playbackStatusFlow.value = nextStatus
            requestDspFadeOut()
            ioScope.launch {
                fadeOutAndStopEngine(
                    abandonFocus = true,
                    newStatus = nextStatus,
                    abortIfActiveNow = true
                )
            }
        }
    }

    internal fun canRunFromService(): Boolean =
        isAppInForeground || _backgroundPlaybackFlow.value

    internal fun currentSleepTimerFadeMultiplierForTest(): Float = sleepTimerFadeMultiplier

    internal fun currentActiveServiceGenerationForTest(): Long = activeServiceGeneration

    internal fun isServiceStartedForTest(): Boolean = serviceStarted

    internal fun hasCachedSampleBankForTest(): Boolean = cachedSampleBank != null

    internal fun setCachedSampleBankForTest(bank: WeatherAudioSampleBank?) {
        synchronized(engineLock) {
            cachedSampleBank = bank
            sampleBankLoadStarted.set(bank != null)
        }
    }

    /**
     * Pauses DSP playback from [WeatherSoundscapeService] while keeping the MediaSession service
     * alive in STATE_PAUSED so the user can resume directly from the notification or headset controls.
     */
    fun pausePlaybackFromService(context: Context) {
        val appContext = context.applicationContext ?: context
        appContextRef = appContext
        markDirtyBeforeInit(KEY_SOUND_ENABLED)
        _isSoundEnabledFlow.value = false
        pausedByTransientFocusLoss = false
        keepForegroundServiceOnStop = true
        serviceIsPlaying = false
        cancelSleepTimerInternal()

        ioScope.launch {
            synchronized(engineLock) {
                serviceIsPlaying = false
            }
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
                putBoolean(KEY_SOUND_ENABLED, false)
            }
        }

        _playbackStatusFlow.value = AudioPlaybackStatus.IDLE
        requestDspFadeOut()
        ioScope.launch {
            fadeOutAndStopEngine(
                abandonFocus = true,
                newStatus = AudioPlaybackStatus.IDLE,
                abortIfActiveNow = true,
                keepForegroundService = true
            )
        }
    }

    /**
     * Resumes DSP playback from [WeatherSoundscapeService] notification or MediaSession callback.
     */
    fun resumePlaybackFromService(context: Context) {
        val appContext = context.applicationContext ?: context
        appContextRef = appContext
        markDirtyBeforeInit(KEY_SOUND_ENABLED)
        _isSoundEnabledFlow.value = true
        pausedByTransientFocusLoss = false
        keepForegroundServiceOnStop = false
        serviceStarted = true
        serviceIsPlaying = true

        ioScope.launch {
            synchronized(engineLock) {
                serviceStarted = true
                serviceIsPlaying = true
            }
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
                putBoolean(KEY_SOUND_ENABLED, true)
            }
        }

        if (isAppInForeground || _backgroundPlaybackFlow.value) {
            ioScope.launch {
                ensureEngineRunning(appContext)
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

    fun setMixWithMusic(context: Context, enabled: Boolean) {
        val appContext = context.applicationContext ?: context
        appContextRef = appContext
        markDirtyBeforeInit(KEY_RUNTIME_MIX_WITH_MUSIC)
        if (_mixWithMusicFlow.value == enabled) return
        _mixWithMusicFlow.value = enabled
        WeatherPreferencesManager.setAudioMixWithMusic(appContext, enabled)

        ioScope.launch {
            val needFocusFadeOut = synchronized(engineLock) {
                if (enabled) {
                    focusDuckMultiplier = 1.0f
                    pausedByTransientFocusLoss = false
                    abandonAudioFocusLocked(appContext)
                    if (renderJob?.isActive == true) {
                        _playbackStatusFlow.value = AudioPlaybackStatus.PLAYING
                    }
                    false
                } else if (renderJob?.isActive == true) {
                    !requestAudioFocusLocked(appContext)
                } else {
                    false
                }
            }
            if (enabled && activeRenderJob?.isActive != true && shouldRunNow()) {
                ensureEngineRunning(appContext)
            } else if (needFocusFadeOut) {
                requestDspFadeOut()
                fadeOutAndStopEngine(abandonFocus = false, newStatus = AudioPlaybackStatus.PAUSED_FOCUS)
            }
        }
    }

    fun setBackgroundPlayback(context: Context, enabled: Boolean) {
        val appContext = context.applicationContext ?: context
        appContextRef = appContext
        markDirtyBeforeInit(KEY_RUNTIME_BACKGROUND)
        if (_backgroundPlaybackFlow.value == enabled) return
        _backgroundPlaybackFlow.value = enabled
        WeatherPreferencesManager.setAudioBackgroundPlayback(appContext, enabled)

        ioScope.launch {
            if (enabled) {
                val alreadyActive = synchronized(engineLock) {
                    if (renderJob?.isActive == true) {
                        startForegroundServiceIfNeededLocked(appContext)
                        true
                    } else {
                        false
                    }
                }
                if (!alreadyActive && _isSoundEnabledFlow.value && !pausedByTransientFocusLoss) {
                    ensureEngineRunning(appContext)
                }
            } else {
                val shouldStop = synchronized(engineLock) {
                    keepForegroundServiceOnStop = false
                    stopForegroundServiceIfRunningLocked(appContext)
                    !isAppInForeground && renderJob?.isActive == true
                }
                if (shouldStop) {
                    requestDspFadeOut()
                    fadeOutAndStopEngine(
                        abandonFocus = true,
                        newStatus = if (_isSoundEnabledFlow.value) AudioPlaybackStatus.PAUSED_BACKGROUND else AudioPlaybackStatus.IDLE,
                        abortIfActiveNow = true
                    )
                }
            }
        }
    }

    fun setSleepTimerMinutes(context: Context, minutes: Int) {
        val appContext = context.applicationContext ?: context
        appContextRef = appContext
        val clampedMinutes = minutes.coerceAtLeast(0)
        synchronized(sleepTimerLock) {
            sleepTimerJob?.cancel()
            sleepTimerJob = null
            sleepTimerFadeMultiplier = 1.0f
            _sleepTimerRemainingSecFlow.value = 0
            if (clampedMinutes == 0) return

            val totalSeconds = clampedMinutes * 60
            _sleepTimerRemainingSecFlow.value = totalSeconds

            val job = ioScope.launch {
                try {
                    var remaining = totalSeconds
                    while (isActive && remaining > 0) {
                        delay(1_000L)
                        synchronized(sleepTimerLock) {
                            if (sleepTimerJob !== coroutineContext[Job]) return@launch
                            remaining -= 1
                            _sleepTimerRemainingSecFlow.value = remaining
                            sleepTimerFadeMultiplier = if (remaining in 1..SLEEP_FADE_WINDOW_SEC) {
                                (remaining.toFloat() / SLEEP_FADE_WINDOW_SEC.toFloat()).coerceIn(0f, 1f)
                            } else if (remaining <= 0) {
                                0f
                            } else {
                                1.0f
                            }
                        }
                    }
                    val shouldDisable = synchronized(sleepTimerLock) {
                        if (isActive && remaining <= 0 && sleepTimerJob === coroutineContext[Job]) {
                            // Keep sleepTimerFadeMultiplier at 0f until engine actually stops so DSP never spikes back to 1f.
                            _sleepTimerRemainingSecFlow.value = 0
                            sleepTimerJob = null
                            true
                        } else {
                            false
                        }
                    }
                    if (shouldDisable) {
                        setSoundEnabledInternal(appContext, enabled = false, resetSleepFade = false)
                    }
                } catch (ce: CancellationException) {
                    throw ce
                }
            }
            sleepTimerJob = job
        }
    }

    internal fun cancelSleepTimerInternal(resetFade: Boolean = true) {
        synchronized(sleepTimerLock) {
            sleepTimerJob?.cancel()
            sleepTimerJob = null
            if (resetFade) {
                sleepTimerFadeMultiplier = 1.0f
            }
            _sleepTimerRemainingSecFlow.value = 0
        }
    }

    fun setLayerMixLive(mix: SoundscapeLayerMix) {
        markDirtyBeforeInit(KEY_RUNTIME_LAYER_MIX)
        val clamped = mix.clamped()
        _layerMixFlow.value = clamped
        WeatherPreferencesManager.setAudioLayerMixLive(clamped)
    }

    fun setLayerMix(context: Context, mix: SoundscapeLayerMix) {
        val appContext = context.applicationContext ?: context
        appContextRef = appContext
        markDirtyBeforeInit(KEY_RUNTIME_LAYER_MIX)
        val clamped = mix.clamped()
        _layerMixFlow.value = clamped
        WeatherPreferencesManager.setAudioLayerMix(appContext, clamped)
    }

    fun resetLayerMix(context: Context) {
        setLayerMix(context, SoundscapeLayerMix.DEFAULT)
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
                syncServiceMetadataIfRunning(appContext)
            }
        }
    }

    fun setAcousticsMode(context: Context, mode: AudioAcousticsMode) {
        setAcousticsMode(context, mode, syncService = true)
    }

    internal fun setAcousticsMode(context: Context, mode: AudioAcousticsMode, syncService: Boolean) {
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
        if (syncService) {
            syncServiceMetadataIfRunning(appContext)
        }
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
        syncServiceMetadataIfRunning(appContext)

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
            if (isAppInForeground || _backgroundPlaybackFlow.value) {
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
        syncServiceMetadataIfRunning(appContext)

        if (shouldRunNow() && !pausedByTransientFocusLoss) {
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
        if (_backgroundPlaybackFlow.value && _isSoundEnabledFlow.value) {
            appContextRef?.let { ctx ->
                ioScope.launch {
                    val alreadyActive = synchronized(engineLock) {
                        if (renderJob?.isActive == true) {
                            startForegroundServiceIfNeededLocked(ctx)
                            true
                        } else {
                            false
                        }
                    }
                    if (!alreadyActive && !pausedByTransientFocusLoss) {
                        ensureEngineRunning(ctx)
                    }
                }
            }
            return
        }
        pausedByTransientFocusLoss = false
        val nextStatus = if (_isSoundEnabledFlow.value) AudioPlaybackStatus.PAUSED_BACKGROUND else AudioPlaybackStatus.IDLE
        _playbackStatusFlow.value = nextStatus
        requestDspFadeOut()
        ioScope.launch {
            fadeOutAndStopEngine(
                abandonFocus = true,
                newStatus = nextStatus,
                abortIfActiveNow = true
            )
        }
    }

    fun releaseAllImmediate() {
        pausedByTransientFocusLoss = false
        cancelSleepTimerInternal()
        _playbackStatusFlow.value = AudioPlaybackStatus.IDLE
        // Cancel active DSP coroutine lock-free immediately, and offload engineLock + AudioManager Binder IPC
        // to ioScope so MainActivity.onTrimMemory / onDestroy NEVER deadlock or freeze the Main Thread.
        activeDsp?.requestFadeOut()
        activeRenderJob?.cancel()
        silenceTrackImmediate()
        ioScope.launch {
            stopEngineLocked(abandonFocus = true, newStatus = AudioPlaybackStatus.IDLE)
            trimSampleBankCacheIfIdle()
        }
    }

    internal fun trimSampleBankCacheIfIdle() {
        synchronized(engineLock) {
            if (renderJob?.isActive != true && !sampleBankLoadingActive) {
                cachedSampleBank = null
                sampleBankLoadStarted.set(false)
            }
        }
    }

    private fun applyProfile(profile: SoundscapeMixProfile) {
        targetProfile = profile
        _mixProfileFlow.value = profile
    }

    internal fun claimServiceGeneration(): Long {
        return synchronized(engineLock) {
            val gen = serviceGeneration.incrementAndGet()
            activeServiceGeneration = gen
            gen
        }
    }

    internal fun syncServiceGeneration(intentGeneration: Long, currentServiceGeneration: Long): Long {
        return synchronized(engineLock) {
            val resolved = maxOf(intentGeneration, currentServiceGeneration, activeServiceGeneration)
            if (resolved > 0L) {
                activeServiceGeneration = resolved
                var cur = serviceGeneration.get()
                while (cur < resolved && !serviceGeneration.compareAndSet(cur, resolved)) {
                    cur = serviceGeneration.get()
                }
            }
            resolved
        }
    }

    fun onForegroundServiceDestroyed(destroyedGeneration: Long = activeServiceGeneration) {
        val accepted = synchronized(engineLock) {
            if (destroyedGeneration != 0L && destroyedGeneration != activeServiceGeneration) {
                false
            } else {
                serviceStarted = false
                serviceIsPlaying = false
                keepForegroundServiceOnStop = false
                true
            }
        }
        if (!accepted) return
        if (!isAppInForeground) {
            pausedByTransientFocusLoss = false
            cancelSleepTimerInternal()
            _playbackStatusFlow.value = if (_isSoundEnabledFlow.value) {
                AudioPlaybackStatus.PAUSED_BACKGROUND
            } else {
                AudioPlaybackStatus.IDLE
            }
            activeDsp?.requestFadeOut()
            activeRenderJob?.cancel()
            silenceTrackImmediate()
            ioScope.launch {
                stopEngineLocked(
                    abandonFocus = true,
                    newStatus = _playbackStatusFlow.value
                )
            }
        }
    }

    private fun startForegroundServiceIfNeededLocked(context: Context) {
        if ((serviceStarted && serviceIsPlaying) || !_backgroundPlaybackFlow.value || !_isSoundEnabledFlow.value) return
        val title = _activeAmbianceFlow.value.localizedTitle()
        val subtitle = _mixProfileFlow.value.activeLayersSummary()
        // Do NOT bump serviceGeneration when resuming an already-created Service (Pause -> Resume);
        // otherwise onCreate() won't re-run and onDestroy() would see a stale generation.
        val gen = if (serviceStarted && activeServiceGeneration > 0L) {
            activeServiceGeneration
        } else {
            serviceGeneration.incrementAndGet().also { activeServiceGeneration = it }
        }
        if (WeatherSoundscapeService.start(context, title, subtitle, generation = gen)) {
            if (activeServiceGeneration >= gen) {
                serviceStarted = true
                serviceIsPlaying = true
            }
        }
    }

    private fun syncServicePlaybackStateIfStarted(context: Context, isPlaying: Boolean) {
        val shouldNotify = synchronized(engineLock) {
            if (!serviceStarted || !_backgroundPlaybackFlow.value) {
                false
            } else if (serviceIsPlaying == isPlaying) {
                false
            } else {
                serviceIsPlaying = isPlaying
                true
            }
        }
        if (shouldNotify) {
            WeatherSoundscapeService.updatePlaybackState(context, isPlaying)
        }
    }

    private fun syncServiceMetadataIfRunning(context: Context) {
        if (!serviceStarted || !_backgroundPlaybackFlow.value) return
        val appCtx = context.applicationContext ?: context
        val title = _activeAmbianceFlow.value.localizedTitle()
        val subtitle = _mixProfileFlow.value.activeLayersSummary()
        ioScope.launch {
            val active = synchronized(engineLock) { serviceStarted && _backgroundPlaybackFlow.value }
            if (!active) return@launch
            WeatherSoundscapeService.updateMetadata(appCtx, title, subtitle)
        }
    }

    private fun stopForegroundServiceIfRunningLocked(context: Context) {
        if (!serviceStarted) return
        serviceStarted = false
        serviceIsPlaying = false
        WeatherSoundscapeService.stop(context)
    }

    private fun requestDspFadeOut() {
        fadeOutPending = true
        activeDsp?.requestFadeOut()
    }

    private suspend fun fadeOutAndStopEngine(
        abandonFocus: Boolean,
        newStatus: AudioPlaybackStatus,
        abortIfActiveNow: Boolean = false,
        keepForegroundService: Boolean = false
    ) {
        val capturedGeneration = engineGeneration.get()
        if ((abortIfActiveNow && shouldRunNow()) || engineGeneration.get() != capturedGeneration) {
            if (abortIfActiveNow && shouldRunNow()) {
                fadeOutPending = false
                activeDsp?.resetFadeOut()
                _playbackStatusFlow.value = if (!_mixWithMusicFlow.value && focusDuckMultiplier < 1.0f) {
                    AudioPlaybackStatus.DUCKED
                } else {
                    AudioPlaybackStatus.PLAYING
                }
            }
            return
        }
        val dsp = activeDsp
        if (dsp != null && activeRenderJob?.isActive == true) {
            requestDspFadeOut()
            var waitedMs = 0L
            while (waitedMs < FADE_OUT_WAIT_MS && !dsp.isEffectivelySilent() && activeRenderJob?.isActive == true) {
                if (engineGeneration.get() != capturedGeneration) {
                    return
                }
                if (abortIfActiveNow && shouldRunNow()) {
                    fadeOutPending = false
                    dsp.resetFadeOut()
                    _playbackStatusFlow.value = if (!_mixWithMusicFlow.value && focusDuckMultiplier < 1.0f) {
                        AudioPlaybackStatus.DUCKED
                    } else {
                        AudioPlaybackStatus.PLAYING
                    }
                    return
                }
                delay(15L)
                waitedMs += 15L
            }
            if (engineGeneration.get() != capturedGeneration) {
                return
            }
            if (abortIfActiveNow && shouldRunNow()) {
                fadeOutPending = false
                dsp.resetFadeOut()
                _playbackStatusFlow.value = if (!_mixWithMusicFlow.value && focusDuckMultiplier < 1.0f) {
                    AudioPlaybackStatus.DUCKED
                } else {
                    AudioPlaybackStatus.PLAYING
                }
                return
            }
        }
        stopEngineLocked(
            abandonFocus = abandonFocus,
            newStatus = newStatus,
            abortIfActiveNow = abortIfActiveNow,
            keepForegroundService = keepForegroundService,
            expectedGeneration = capturedGeneration
        )
    }

    private fun ensureEngineRunning(context: Context) {
        synchronized(engineLock) {
            if (!shouldRunNow() || pausedByTransientFocusLoss) return
            keepForegroundServiceOnStop = false
            engineGeneration.incrementAndGet()
            if (renderJob?.isActive == true) {
                fadeOutPending = false
                activeDsp?.resetFadeOut()
                _playbackStatusFlow.value = if (!_mixWithMusicFlow.value && focusDuckMultiplier < 1.0f) {
                    AudioPlaybackStatus.DUCKED
                } else {
                    AudioPlaybackStatus.PLAYING
                }
                if (_backgroundPlaybackFlow.value) {
                    startForegroundServiceIfNeededLocked(context)
                }
                return
            }

            if (!_mixWithMusicFlow.value && !hasAudioFocus && !requestAudioFocusLocked(context)) {
                _playbackStatusFlow.value = AudioPlaybackStatus.PAUSED_FOCUS
                return
            }

            focusDuckMultiplier = 1.0f
            synchronized(sleepTimerLock) {
                if (sleepTimerJob == null) {
                    sleepTimerFadeMultiplier = 1.0f
                }
            }
            fadeOutPending = false
            activeDsp?.resetFadeOut()
            _playbackStatusFlow.value = AudioPlaybackStatus.PLAYING
            registerBecomingNoisyReceiverLocked(context)
            if (_backgroundPlaybackFlow.value) {
                startForegroundServiceIfNeededLocked(context)
            }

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
        fr.meteomeru.app.util.runSuspendQuietly {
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
        fr.meteomeru.app.util.runSuspendQuietly {
            appCtx.unregisterReceiver(becomingNoisyReceiver)
        }
        noisyReceiverRegistered = false
    }

    private fun stopEngineLocked(
        abandonFocus: Boolean,
        newStatus: AudioPlaybackStatus,
        abortIfActiveNow: Boolean = false,
        keepForegroundService: Boolean = false,
        expectedGeneration: Long? = null
    ) {
        val jobToCancel: Job?
        synchronized(engineLock) {
            if (expectedGeneration != null && engineGeneration.get() != expectedGeneration) return
            if (abortIfActiveNow && shouldRunNow()) return
            jobToCancel = renderJob
            renderJob = null
            activeRenderJob = null
            unregisterBecomingNoisyReceiverLocked()
            appContextRef?.let { ctx ->
                if (!keepForegroundService) {
                    stopForegroundServiceIfRunningLocked(ctx)
                }
                if (abandonFocus) {
                    abandonAudioFocusLocked(ctx)
                }
            }
            _playbackStatusFlow.value = newStatus
        }
        jobToCancel?.cancel()
        silenceTrackImmediate(inline = true)
    }

    @Suppress("DEPRECATION")
    private fun requestAudioFocusLocked(context: Context): Boolean {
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
    private fun abandonAudioFocusLocked(context: Context) {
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
     * Boucle temps réel de synthèse DSP stéréo 32 kHz (100 % sur thread DSP mono-lane, 0 allocation
     * dans `renderBlock`). Vérifie strictement `coroutineContext.isActive` et libère toujours l'AudioTrack.
     */
    private suspend fun runDspAudioLoop(context: Context) {
        fr.meteomeru.app.util.runSuspendQuietly { Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO) }

        val minBufBytes = AudioTrack.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_STEREO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(BUFFER_FRAMES * CHANNELS * 2)
        // ~128 ms headroom (4 blocks of 32 ms) prevents Doze/screen-off/GC underruns
        val trackBufBytes = maxOf(minBufBytes * 2, BUFFER_FRAMES * CHANNELS * 2 * 4)

        fun createAudioTrack(): AudioTrack? {
            val created = try {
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
                return null
            }
            if (created.state != AudioTrack.STATE_INITIALIZED) {
                Log.e(TAG, "AudioTrack created in uninitialized state (${created.state})")
                fr.meteomeru.app.util.runSuspendQuietly { created.release() }
                return null
            }
            return created
        }

        fun failAudioTrackInit(currentJob: Job?) {
            synchronized(engineLock) {
                if (renderJob === currentJob) {
                    renderJob = null
                    activeRenderJob = null
                    unregisterBecomingNoisyReceiverLocked()
                    stopForegroundServiceIfRunningLocked(context)
                    abandonAudioFocusLocked(context)
                    _playbackStatusFlow.value = AudioPlaybackStatus.ERROR
                }
            }
        }

        var audioTrack: AudioTrack? = createAudioTrack()
        if (audioTrack == null) {
            failAudioTrackInit(coroutineContext[Job])
            return
        }

        val pcmBuffer = ShortArray(BUFFER_FRAMES * CHANNELS)
        val dsp = FourLayerWeatherDsp(SAMPLE_RATE)
        dsp.resetFadeOut()
        fadeOutPending = false
        // Dekker publish-before-read so sampleLoaderScope completion can never miss this dsp instance.
        activeDsp = dsp
        dsp.sampleBank = cachedSampleBank ?: WeatherAudioSampleBank.EMPTY
        dsp.isSampleBankLoading = sampleBankLoadingActive
        if (cachedSampleBank == null && sampleBankLoadStarted.compareAndSet(false, true)) {
            sampleBankLoadingActive = true
            dsp.isSampleBankLoading = true
            sampleLoaderScope.launch {
                try {
                    val loaded = WeatherAudioSampleLoader.loadFromResources(
                        context = context.applicationContext ?: context,
                        targetSampleRate = SAMPLE_RATE
                    )
                    synchronized(engineLock) {
                        if (loaded.isLoaded && (shouldRunNow() || renderJob?.isActive == true)) {
                            cachedSampleBank = loaded
                            activeDsp?.sampleBank = loaded
                        } else {
                            sampleBankLoadStarted.set(false)
                        }
                    }
                } finally {
                    sampleBankLoadingActive = false
                    activeDsp?.isSampleBankLoading = false
                }
            }
        }
        var lastThunderCount = dsp.thunderTriggerCount
        var fadeDrainBlocksLeft = 3

        var writeFailed = false
        var trackPausedForMute = false
        var silentSinceMs = 0L
        var deadObjectRetries = 0
        var consecutiveZeroWrites = 0

        fun releaseBrokenTrack(track: AudioTrack?) {
            if (track == null) return
            synchronized(audioTrackLock) {
                if (activeAudioTrack === track) {
                    activeAudioTrack = null
                }
                fr.meteomeru.app.util.runSuspendQuietly {
                    if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                        track.pause()
                    }
                }
                fr.meteomeru.app.util.runSuspendQuietly { track.flush() }
                fr.meteomeru.app.util.runSuspendQuietly { track.stop() }
                fr.meteomeru.app.util.runSuspendQuietly { track.release() }
            }
        }

        fun recreateAndStartTrack(): AudioTrack? {
            val recreated = createAudioTrack() ?: return null
            val started = synchronized(audioTrackLock) {
                activeAudioTrack = recreated
                runSuspendCatching { recreated.play() }
            }
            if (started.isFailure) {
                releaseBrokenTrack(recreated)
                return null
            }
            return recreated
        }
        try {
            val initialTrack = audioTrack
            synchronized(audioTrackLock) {
                activeAudioTrack = initialTrack
                initialTrack.play()
            }
            while (coroutineContext.isActive) {
                val running = shouldRunNow()
                if (!running || fadeOutPending) {
                    if (!fadeOutPending || dsp.isEffectivelySilent() || fadeDrainBlocksLeft <= 0) {
                        break
                    }
                    fadeDrainBlocksLeft -= 1
                } else {
                    fadeDrainBlocksLeft = 3
                }
                val prof = targetProfile
                val masterVol = _volumeFlow.value
                val duck = if (_mixWithMusicFlow.value) 1.0f else focusDuckMultiplier
                val sleepFade = sleepTimerFadeMultiplier
                val targetGain = masterVol * duck * sleepFade

                // Idle-sleep when muted (volume == 0%) so DSP burns 0% CPU while sound is silent,
                // and release the native AudioTrack completely after SILENT_RELEASE_MS.
                if (targetGain <= 0.0005f && dsp.isEffectivelySilent()) {
                    val nowMs = android.os.SystemClock.elapsedRealtime()
                    if (silentSinceMs == 0L) {
                        silentSinceMs = nowMs
                    }
                    val currentTrack = audioTrack
                    if (currentTrack != null && !trackPausedForMute) {
                        synchronized(audioTrackLock) {
                            fr.meteomeru.app.util.runSuspendQuietly {
                                if (currentTrack.playState == AudioTrack.PLAYSTATE_PLAYING) {
                                    currentTrack.pause()
                                }
                                currentTrack.flush()
                            }
                        }
                        trackPausedForMute = true
                    } else if (currentTrack != null && (nowMs - silentSinceMs) >= SILENT_RELEASE_MS) {
                        synchronized(audioTrackLock) {
                            if (activeAudioTrack === currentTrack) {
                                activeAudioTrack = null
                            }
                            fr.meteomeru.app.util.runSuspendQuietly { currentTrack.stop() }
                            fr.meteomeru.app.util.runSuspendQuietly { currentTrack.release() }
                        }
                        audioTrack = null
                    }
                    delay(120L)
                    continue
                } else {
                    silentSinceMs = 0L
                    if (audioTrack == null) {
                        val recreated = createAudioTrack()
                        if (recreated == null) {
                            writeFailed = true
                            break
                        }
                        synchronized(audioTrackLock) {
                            audioTrack = recreated
                            activeAudioTrack = recreated
                            fr.meteomeru.app.util.runSuspendQuietly { recreated.play() }
                        }
                        trackPausedForMute = false
                    } else if (trackPausedForMute) {
                        val currentTrack = audioTrack
                        val playRes = synchronized(audioTrackLock) {
                            runSuspendCatching { currentTrack.play() }
                        }
                        if (playRes.isSuccess) {
                            trackPausedForMute = false
                        } else {
                            releaseBrokenTrack(currentTrack)
                            audioTrack = null
                            val recreated = recreateAndStartTrack()
                            if (recreated == null) {
                                writeFailed = true
                                break
                            }
                            audioTrack = recreated
                            trackPausedForMute = false
                        }
                    }
                }

                dsp.renderBlock(
                    outStereoPcm = pcmBuffer,
                    frameCount = BUFFER_FRAMES,
                    target = prof,
                    targetMasterGain = targetGain,
                    layerMix = _layerMixFlow.value
                )

                val currentThunderCount = dsp.thunderTriggerCount
                if (currentThunderCount != lastThunderCount) {
                    lastThunderCount = currentThunderCount
                    _thunderFlashSignalFlow.value = _thunderFlashSignalFlow.value + 1L
                }

                if (!coroutineContext.isActive) break
                val currentTrack = audioTrack
                val written = currentTrack.write(pcmBuffer, 0, pcmBuffer.size, AudioTrack.WRITE_BLOCKING)
                when {
                    written > 0 -> {
                        deadObjectRetries = 0
                        consecutiveZeroWrites = 0
                    }
                    written == AudioTrack.ERROR_DEAD_OBJECT -> {
                        Log.w(TAG, "AudioTrack ERROR_DEAD_OBJECT (route changed) — recovery ${deadObjectRetries + 1}/2")
                        releaseBrokenTrack(currentTrack)
                        audioTrack = null
                        if (deadObjectRetries < 2) {
                            deadObjectRetries++
                            delay(100L)
                            if (!coroutineContext.isActive || !shouldRunNow() || fadeOutPending) break
                            val recovered = recreateAndStartTrack()
                            if (recovered == null) {
                                writeFailed = true
                                break
                            }
                            audioTrack = recovered
                            trackPausedForMute = false
                        } else {
                            writeFailed = true
                            break
                        }
                    }
                    written == 0 -> {
                        consecutiveZeroWrites++
                        if (consecutiveZeroWrites >= 10) {
                            Log.w(TAG, "AudioTrack stalled with 0 bytes written x$consecutiveZeroWrites — recreating track")
                            releaseBrokenTrack(currentTrack)
                            audioTrack = null
                            consecutiveZeroWrites = 0
                            if (deadObjectRetries < 2) {
                                deadObjectRetries++
                                delay(100L)
                                if (!coroutineContext.isActive || !shouldRunNow() || fadeOutPending) break
                                val recovered = recreateAndStartTrack()
                                if (recovered == null) {
                                    writeFailed = true
                                    break
                                }
                                audioTrack = recovered
                                trackPausedForMute = false
                            } else {
                                writeFailed = true
                                break
                            }
                        } else {
                            delay(20L)
                        }
                    }
                    else -> {
                        Log.w(TAG, "AudioTrack write returned error code $written")
                        writeFailed = true
                        break
                    }
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Log.e(TAG, "DSP audio loop error", t)
            writeFailed = true
        } finally {
            if (activeDsp === dsp) {
                activeDsp = null
            }
            val trackToRelease = audioTrack
            synchronized(audioTrackLock) {
                if (trackToRelease != null) {
                    if (activeAudioTrack === trackToRelease) {
                        activeAudioTrack = null
                    }
                    fr.meteomeru.app.util.runSuspendQuietly {
                        if (trackToRelease.playState == AudioTrack.PLAYSTATE_PLAYING) {
                            trackToRelease.pause()
                        }
                    }
                    fr.meteomeru.app.util.runSuspendQuietly { trackToRelease.flush() }
                    fr.meteomeru.app.util.runSuspendQuietly { trackToRelease.stop() }
                    fr.meteomeru.app.util.runSuspendQuietly { trackToRelease.release() }
                }
            }
            synchronized(engineLock) {
                if (renderJob === coroutineContext[Job]) {
                    renderJob = null
                    activeRenderJob = null
                    unregisterBecomingNoisyReceiverLocked()
                    if (!keepForegroundServiceOnStop) {
                        stopForegroundServiceIfRunningLocked(context)
                    }
                    if (!pausedByTransientFocusLoss) {
                        abandonAudioFocusLocked(context)
                    }
                    if (writeFailed) {
                        _playbackStatusFlow.value = AudioPlaybackStatus.ERROR
                    } else if (!_isSoundEnabledFlow.value) {
                        _playbackStatusFlow.value = AudioPlaybackStatus.IDLE
                    } else if (!isAppInForeground && !_backgroundPlaybackFlow.value) {
                        _playbackStatusFlow.value = AudioPlaybackStatus.PAUSED_BACKGROUND
                    }
                }
            }
        }
    }
}
