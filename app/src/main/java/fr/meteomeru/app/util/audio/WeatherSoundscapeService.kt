package fr.meteomeru.app.util.audio

import android.app.ForegroundServiceStartNotAllowedException
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import fr.meteomeru.app.MainActivity
import fr.meteomeru.app.R
import fr.meteomeru.app.util.AppLanguage
import fr.meteomeru.app.util.AppStrings
import fr.meteomeru.app.util.AudioAcousticsMode
import fr.meteomeru.app.util.AudioWeatherManager
import fr.meteomeru.app.util.WeatherPreferencesManager
import fr.meteomeru.app.util.WeatherSoundscapeManager

/**
 * ForegroundService dédié à la lecture continue de l'ambiance météo en arrière-plan
 * (conforme Android 14–17 : type `mediaPlayback`, canal `IMPORTANCE_LOW`, contrôles natifs
 * `MediaSession` + `Notification.MediaStyle` API 24+, zéro dépendance externe, fallback sûr
 * sur `NotificationCompat.Builder` en cas d'échec OEM ou Robolectric).
 */
class WeatherSoundscapeService : Service() {

    private var mediaSession: MediaSession? = null
    private var currentTitle: String = ""
    private var currentSubtitle: String = ""
    private var isPlayingState: Boolean = false
    private var serviceGeneration: Long = 0L

    override fun onCreate() {
        super.onCreate()
        serviceGeneration = AudioWeatherManager.claimServiceGeneration()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val appCtx = applicationContext ?: this
        if (!WeatherPreferencesManager.isInitialized) {
            WeatherPreferencesManager.init(appCtx)
        }
        val intentGen = intent?.getLongExtra(EXTRA_SERVICE_GENERATION, 0L) ?: 0L
        if (intentGen > 0L) {
            serviceGeneration = AudioWeatherManager.syncServiceGeneration(intentGen, serviceGeneration)
        }

        when (intent?.action) {
            ACTION_STOP -> {
                handleStopAction(appCtx)
                return START_NOT_STICKY
            }

            ACTION_PAUSE -> {
                pausePlayback(appCtx)
                return START_NOT_STICKY
            }

            ACTION_RESUME -> {
                resumePlayback(appCtx)
                return START_NOT_STICKY
            }

            ACTION_TOGGLE_PAUSE -> {
                handleTogglePauseAction(appCtx)
                return START_NOT_STICKY
            }

            ACTION_CYCLE_MODE -> {
                handleCycleModeAction(appCtx)
                return START_NOT_STICKY
            }

            ACTION_UPDATE_METADATA -> {
                handleUpdateMetadataAction(appCtx, intent)
                return START_NOT_STICKY
            }

            ACTION_SYNC_PLAYBACK_STATE -> {
                val playing = intent.getBooleanExtra(EXTRA_IS_PLAYING, false)
                handleSyncPlaybackStateAction(appCtx, playing)
                return START_NOT_STICKY
            }

            else -> {
                currentTitle = intent?.getStringExtra(EXTRA_TITLE)?.takeIf { it.isNotBlank() }
                    ?: currentTitle.takeIf { it.isNotBlank() }
                    ?: AppStrings.tr("Ambiance météo active", "Weather soundscape playing")
                currentSubtitle = intent?.getStringExtra(EXTRA_SUBTITLE)?.takeIf { it.isNotBlank() }
                    ?: currentSubtitle.takeIf { it.isNotBlank() }
                    ?: AppStrings.tr("Lecture audio météo en direct", "Live weather audio playback")
                isPlayingState = true

                ensureChannel(appCtx)
                ensureMediaSession(appCtx)
                updateMediaSessionState(isPlaying = true)

                val notification = buildNotification(appCtx, currentTitle, currentSubtitle, isPlaying = true)
                val started = startForegroundSafely(notification)
                if (!started) {
                    releaseMediaSession()
                    stopSelf()
                    return START_NOT_STICKY
                }
                return START_NOT_STICKY
            }
        }
    }

    override fun onDestroy() {
        releaseMediaSession()
        stopForegroundSafely()
        AudioWeatherManager.onForegroundServiceDestroyed(serviceGeneration)
        super.onDestroy()
    }

    private fun handleTogglePauseAction(appCtx: Context) {
        val currentlyPlaying = WeatherSoundscapeManager.isSoundEnabledFlow.value && isPlayingState
        if (currentlyPlaying) {
            pausePlayback(appCtx)
        } else {
            resumePlayback(appCtx)
        }
    }

    private fun pausePlayback(appCtx: Context) {
        ensureDefaults()
        ensureChannel(appCtx)
        ensureMediaSession(appCtx)

        WeatherSoundscapeManager.pausePlaybackFromService(appCtx)
        isPlayingState = false
        updateMediaSessionState(isPlaying = false)

        val notification = buildNotification(appCtx, currentTitle, currentSubtitle, isPlaying = false)
        detachForegroundSafely()
        updateNotificationSafely(appCtx, notification)
    }

    private fun resumePlayback(appCtx: Context) {
        ensureDefaults()
        ensureChannel(appCtx)
        ensureMediaSession(appCtx)

        if (!AudioWeatherManager.canRunFromService()) {
            isPlayingState = false
            updateMediaSessionState(isPlaying = false)
            val pausedNotification = buildNotification(appCtx, currentTitle, currentSubtitle, isPlaying = false)
            detachForegroundSafely()
            updateNotificationSafely(appCtx, pausedNotification)
            return
        }

        val playingNotification = buildNotification(appCtx, currentTitle, currentSubtitle, isPlaying = true)
        if (!startForegroundSafely(playingNotification)) {
            isPlayingState = false
            updateMediaSessionState(isPlaying = false)
            val pausedNotification = buildNotification(appCtx, currentTitle, currentSubtitle, isPlaying = false)
            detachForegroundSafely()
            updateNotificationSafely(appCtx, pausedNotification)
            return
        }

        isPlayingState = true
        updateMediaSessionState(isPlaying = true)
        WeatherSoundscapeManager.resumePlaybackFromService(appCtx)
    }

    private fun handleSyncPlaybackStateAction(appCtx: Context, isPlaying: Boolean) {
        ensureDefaults()
        ensureChannel(appCtx)
        ensureMediaSession(appCtx)
        isPlayingState = isPlaying
        updateMediaSessionState(isPlaying = isPlaying)
        val notification = buildNotification(appCtx, currentTitle, currentSubtitle, isPlaying = isPlaying)
        if (isPlaying) {
            if (!startForegroundSafely(notification)) {
                updateNotificationSafely(appCtx, notification)
            }
        } else {
            updateNotificationSafely(appCtx, notification)
        }
    }

    private fun handleUpdateMetadataAction(appCtx: Context, intent: Intent) {
        val newTitle = intent.getStringExtra(EXTRA_TITLE)?.takeIf { it.isNotBlank() }
        val newSubtitle = intent.getStringExtra(EXTRA_SUBTITLE)?.takeIf { it.isNotBlank() }
        if (newTitle == null && newSubtitle == null) return
        if (newTitle != null) currentTitle = newTitle
        if (newSubtitle != null) currentSubtitle = newSubtitle
        ensureDefaults()
        ensureChannel(appCtx)
        ensureMediaSession(appCtx)
        updateMediaSessionState(isPlaying = isPlayingState)
        val notification = buildNotification(appCtx, currentTitle, currentSubtitle, isPlaying = isPlayingState)
        updateNotificationSafely(appCtx, notification)
    }

    private fun handleCycleModeAction(appCtx: Context) {
        ensureDefaults()
        ensureChannel(appCtx)
        ensureMediaSession(appCtx)

        val currentMode = WeatherSoundscapeManager.acousticsModeFlow.value
        val nextMode = nextAcousticsMode(currentMode)
        AudioWeatherManager.setAcousticsMode(appCtx, nextMode, syncService = false)

        currentSubtitle = WeatherSoundscapeManager.mixProfileFlow.value.activeLayersSummary().ifBlank {
            AppStrings.tr("Lecture audio météo en direct", "Live weather audio playback")
        }

        isPlayingState = isPlayingState && WeatherSoundscapeManager.isSoundEnabledFlow.value
        updateMediaSessionState(isPlaying = isPlayingState)
        val notification = buildNotification(appCtx, currentTitle, currentSubtitle, isPlaying = isPlayingState)
        if (isPlayingState) {
            if (!startForegroundSafely(notification)) {
                updateNotificationSafely(appCtx, notification)
            }
        } else {
            detachForegroundSafely()
            updateNotificationSafely(appCtx, notification)
        }
    }

    private fun handleStopAction(appCtx: Context) {
        isPlayingState = false
        updateMediaSessionStopped()
        WeatherSoundscapeManager.setSoundEnabled(appCtx, false)
        releaseMediaSession()
        stopForegroundSafely()
        stopSelf()
    }

    private fun ensureDefaults() {
        if (currentTitle.isBlank()) {
            currentTitle = AppStrings.tr("Ambiance météo active", "Weather soundscape playing")
        }
        if (currentSubtitle.isBlank()) {
            currentSubtitle = AppStrings.tr("Lecture audio météo en direct", "Live weather audio playback")
        }
    }

    private fun ensureMediaSession(appCtx: Context) {
        if (mediaSession != null) return
        try {
            val session = MediaSession(appCtx, MEDIA_SESSION_TAG)
            session.setCallback(object : MediaSession.Callback() {
                override fun onPlay() {
                    if (!WeatherSoundscapeManager.isSoundEnabledFlow.value || !isPlayingState) {
                        resumePlayback(appCtx)
                    }
                }

                override fun onPause() {
                    if (WeatherSoundscapeManager.isSoundEnabledFlow.value || isPlayingState) {
                        pausePlayback(appCtx)
                    }
                }

                override fun onStop() {
                    handleStopAction(appCtx)
                }

                override fun onSkipToNext() {
                    handleCycleModeAction(appCtx)
                }
            })
            session.isActive = true
            mediaSession = session
        } catch (e: Exception) {
            Log.w(TAG, "MediaSession unavailable, using NotificationCompat fallback: ${e.message}")
            mediaSession = null
        }
    }

    private fun updateMediaSessionState(isPlaying: Boolean) {
        val session = mediaSession ?: return
        try {
            val metadata = MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, currentTitle)
                .putString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE, currentSubtitle)
                .putString(MediaMetadata.METADATA_KEY_ALBUM, currentSubtitle)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, MEDIA_ARTIST)
                .build()
            session.setMetadata(metadata)

            val state = if (isPlaying) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED
            val actions = PlaybackState.ACTION_PLAY or
                PlaybackState.ACTION_PAUSE or
                PlaybackState.ACTION_PLAY_PAUSE or
                PlaybackState.ACTION_STOP or
                PlaybackState.ACTION_SKIP_TO_NEXT
            val playbackState = PlaybackState.Builder()
                .setActions(actions)
                .setState(state, PlaybackState.PLAYBACK_POSITION_UNKNOWN, if (isPlaying) 1.0f else 0.0f)
                .build()
            session.setPlaybackState(playbackState)
            session.isActive = true
        } catch (e: Exception) {
            Log.w(TAG, "Unable to update MediaSession state: ${e.message}")
        }
    }

    private fun updateMediaSessionStopped() {
        val session = mediaSession ?: return
        try {
            val playbackState = PlaybackState.Builder()
                .setActions(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_STOP)
                .setState(PlaybackState.STATE_STOPPED, PlaybackState.PLAYBACK_POSITION_UNKNOWN, 0.0f)
                .build()
            session.setPlaybackState(playbackState)
        } catch (_: Exception) {
            // Ignored during teardown
        }
    }

    private fun releaseMediaSession() {
        val session = mediaSession ?: return
        try {
            session.isActive = false
            session.release()
        } catch (e: Exception) {
            Log.w(TAG, "Error releasing MediaSession: ${e.message}")
        } finally {
            mediaSession = null
        }
    }

    private fun startForegroundSafely(notification: Notification): Boolean {
        val serviceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        } else {
            0
        }
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, serviceType)
                true
            } catch (e: ForegroundServiceStartNotAllowedException) {
                Log.w(TAG, "Foreground service start not allowed (API 31+): ${e.message}")
                false
            } catch (e: SecurityException) {
                Log.w(TAG, "Foreground service security error: ${e.message}")
                false
            } catch (e: IllegalStateException) {
                Log.w(TAG, "Foreground service illegal state: ${e.message}")
                false
            }
        } else {
            try {
                ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, serviceType)
                true
            } catch (e: SecurityException) {
                Log.w(TAG, "Foreground service security error: ${e.message}")
                false
            } catch (e: IllegalStateException) {
                Log.w(TAG, "Foreground service illegal state: ${e.message}")
                false
            }
        }
    }

    private fun updateNotificationSafely(context: Context, notification: Notification) {
        try {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            nm.notify(NOTIFICATION_ID, notification)
        } catch (e: Exception) {
            Log.w(TAG, "Unable to update notification: ${e.message}")
        }
    }

    private fun detachForegroundSafely() {
        try {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_DETACH)
        } catch (_: Exception) {
            // Ignored if service was never promoted to foreground
        }
    }

    private fun stopForegroundSafely() {
        try {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        } catch (_: Exception) {
            // Ignored if service was never promoted to foreground
        }
    }

    private fun buildNotification(
        context: Context,
        title: String,
        subtitle: String,
        isPlaying: Boolean
    ): Notification {
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPendingIntent = PendingIntent.getActivity(
            context,
            REQUEST_CODE_OPEN,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val togglePauseIntent = Intent(context, WeatherSoundscapeService::class.java).apply {
            action = ACTION_TOGGLE_PAUSE
        }
        val togglePausePendingIntent = PendingIntent.getService(
            context,
            REQUEST_CODE_TOGGLE_PAUSE,
            togglePauseIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val cycleModeIntent = Intent(context, WeatherSoundscapeService::class.java).apply {
            action = ACTION_CYCLE_MODE
        }
        val cycleModePendingIntent = PendingIntent.getService(
            context,
            REQUEST_CODE_CYCLE_MODE,
            cycleModeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(context, WeatherSoundscapeService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPendingIntent = PendingIntent.getService(
            context,
            REQUEST_CODE_STOP,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val toggleIcon = if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
        val toggleLabel = if (isPlaying) AppStrings.tr("Pause", "Pause") else AppStrings.tr("Lire", "Play")
        val modeLabel = AppStrings.tr("Mode", "Mode")
        val stopLabel = AppStrings.tr("Arrêter", "Stop")

        val sessionToken = mediaSession?.sessionToken
        if (sessionToken != null) {
            try {
                val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    Notification.Builder(context, CHANNEL_ID)
                } else {
                    @Suppress("DEPRECATION")
                    Notification.Builder(context)
                }
                val style = Notification.MediaStyle()
                    .setMediaSession(sessionToken)
                    .setShowActionsInCompactView(0, 1, 2)

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
                }

                return builder
                    .setSmallIcon(R.drawable.ic_stat_weather)
                    .setContentTitle(title)
                    .setContentText(subtitle)
                    .setSubText(MEDIA_ARTIST)
                    .setContentIntent(openPendingIntent)
                    .setOngoing(isPlaying)
                    .setOnlyAlertOnce(true)
                    .setShowWhen(false)
                    .setCategory(Notification.CATEGORY_TRANSPORT)
                    .setVisibility(Notification.VISIBILITY_PUBLIC)
                    .setStyle(style)
                    .addAction(
                        Notification.Action.Builder(
                            Icon.createWithResource(context, toggleIcon),
                            toggleLabel,
                            togglePausePendingIntent
                        ).build()
                    )
                    .addAction(
                        Notification.Action.Builder(
                            Icon.createWithResource(context, android.R.drawable.ic_media_next),
                            modeLabel,
                            cycleModePendingIntent
                        ).build()
                    )
                    .addAction(
                        Notification.Action.Builder(
                            Icon.createWithResource(context, android.R.drawable.ic_menu_close_clear_cancel),
                            stopLabel,
                            stopPendingIntent
                        ).build()
                    )
                    .build()
            } catch (e: Exception) {
                Log.w(TAG, "Notification.MediaStyle failed, falling back to NotificationCompat: ${e.message}")
            }
        }

        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_weather)
            .setContentTitle(title)
            .setContentText(subtitle)
            .setSubText(MEDIA_ARTIST)
            .setContentIntent(openPendingIntent)
            .setOngoing(isPlaying)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(toggleIcon, toggleLabel, togglePausePendingIntent)
            .addAction(android.R.drawable.ic_media_next, modeLabel, cycleModePendingIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, stopLabel, stopPendingIntent)
            .build()
    }

    companion object {
        private const val TAG = "WeatherSoundscapeSvc"
        const val MEDIA_SESSION_TAG = "MeteoMeruSoundscape"
        const val MEDIA_ARTIST = "Météo Méru"

        const val CHANNEL_ID = "meteo_meru_soundscape"
        const val NOTIFICATION_ID = 41001

        const val ACTION_START = "fr.meteomeru.app.action.SOUNDSCAPE_START"
        const val ACTION_STOP = "fr.meteomeru.app.action.SOUNDSCAPE_STOP"
        const val ACTION_PAUSE = "fr.meteomeru.app.action.SOUNDSCAPE_PAUSE"
        const val ACTION_RESUME = "fr.meteomeru.app.action.SOUNDSCAPE_RESUME"
        const val ACTION_TOGGLE_PAUSE = "fr.meteomeru.app.action.SOUNDSCAPE_TOGGLE_PAUSE"
        const val ACTION_CYCLE_MODE = "fr.meteomeru.app.action.SOUNDSCAPE_CYCLE_MODE"
        const val ACTION_UPDATE_METADATA = "fr.meteomeru.app.action.SOUNDSCAPE_UPDATE_METADATA"
        const val ACTION_SYNC_PLAYBACK_STATE = "fr.meteomeru.app.action.SOUNDSCAPE_SYNC_PLAYBACK_STATE"
        const val EXTRA_TITLE = "extra_soundscape_title"
        const val EXTRA_SUBTITLE = "extra_soundscape_subtitle"
        const val EXTRA_SERVICE_GENERATION = "extra_soundscape_service_generation"
        const val EXTRA_IS_PLAYING = "extra_soundscape_is_playing"

        private const val REQUEST_CODE_OPEN = 41002
        private const val REQUEST_CODE_STOP = 41003
        private const val REQUEST_CODE_TOGGLE_PAUSE = 41004
        private const val REQUEST_CODE_CYCLE_MODE = 41005

        /** Bascule cyclique : Extérieur -> Près d'une fenêtre -> Sous abri -> Extérieur. */
        fun nextAcousticsMode(current: AudioAcousticsMode): AudioAcousticsMode = when (current) {
            AudioAcousticsMode.EXTERIOR -> AudioAcousticsMode.WINDOW
            AudioAcousticsMode.WINDOW -> AudioAcousticsMode.SHELTERED
            AudioAcousticsMode.SHELTERED -> AudioAcousticsMode.EXTERIOR
        }

        @Volatile
        private var lastChannelLanguage: AppLanguage? = null

        fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val appCtx = context.applicationContext ?: context
            WeatherPreferencesManager.init(appCtx)
            val lang = AppStrings.currentLanguage
            if (lastChannelLanguage == lang) return
            val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

            val channel = NotificationChannel(
                CHANNEL_ID,
                AppStrings.tr("Ambiance météo", "Weather soundscape"),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = AppStrings.tr(
                    "Contrôle de lecture continue de l'ambiance météo en arrière-plan",
                    "Playback control for continuous background weather soundscape"
                )
                setShowBadge(false)
                enableLights(false)
                enableVibration(false)
                setSound(null, null)
            }
            nm.createNotificationChannel(channel)
            lastChannelLanguage = lang
        }

        fun start(context: Context, title: String, subtitle: String, generation: Long = 0L): Boolean {
            val appCtx = context.applicationContext ?: context
            val intent = Intent(appCtx, WeatherSoundscapeService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_SUBTITLE, subtitle)
                if (generation > 0L) {
                    putExtra(EXTRA_SERVICE_GENERATION, generation)
                }
            }
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                try {
                    ContextCompat.startForegroundService(appCtx, intent)
                    true
                } catch (e: ForegroundServiceStartNotAllowedException) {
                    Log.w(TAG, "Unable to start foreground service from background: ${e.message}")
                    false
                } catch (e: SecurityException) {
                    Log.w(TAG, "Unable to start foreground service (security): ${e.message}")
                    false
                } catch (e: IllegalStateException) {
                    Log.w(TAG, "Unable to start foreground service (state): ${e.message}")
                    false
                }
            } else {
                try {
                    ContextCompat.startForegroundService(appCtx, intent)
                    true
                } catch (e: SecurityException) {
                    Log.w(TAG, "Unable to start foreground service (security): ${e.message}")
                    false
                } catch (e: IllegalStateException) {
                    Log.w(TAG, "Unable to start foreground service (state): ${e.message}")
                    false
                }
            }
        }

        fun updateMetadata(context: Context, title: String, subtitle: String) {
            val appCtx = context.applicationContext ?: context
            val intent = Intent(appCtx, WeatherSoundscapeService::class.java).apply {
                action = ACTION_UPDATE_METADATA
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_SUBTITLE, subtitle)
            }
            try {
                appCtx.startService(intent)
            } catch (e: Exception) {
                Log.w(TAG, "Unable to push soundscape metadata update: ${e.message}")
            }
        }

        fun updatePlaybackState(context: Context, isPlaying: Boolean) {
            val appCtx = context.applicationContext ?: context
            val intent = Intent(appCtx, WeatherSoundscapeService::class.java).apply {
                action = ACTION_SYNC_PLAYBACK_STATE
                putExtra(EXTRA_IS_PLAYING, isPlaying)
            }
            try {
                appCtx.startService(intent)
            } catch (e: Exception) {
                Log.w(TAG, "Unable to sync soundscape playback state: ${e.message}")
            }
        }

        fun stop(context: Context) {
            val appCtx = context.applicationContext ?: context
            try {
                appCtx.stopService(Intent(appCtx, WeatherSoundscapeService::class.java))
            } catch (e: Exception) {
                Log.w(TAG, "Unable to stop soundscape service: ${e.message}")
            }
        }
    }
}
