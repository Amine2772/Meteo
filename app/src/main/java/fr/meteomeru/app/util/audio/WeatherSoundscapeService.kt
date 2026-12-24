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
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import fr.meteomeru.app.MainActivity
import fr.meteomeru.app.R
import fr.meteomeru.app.util.AppStrings
import fr.meteomeru.app.util.WeatherPreferencesManager
import fr.meteomeru.app.util.WeatherSoundscapeManager

/**
 * ForegroundService léger dédié à la lecture continue de l'ambiance météo en arrière-plan
 * (conforme Android 14–17 : type `mediaPlayback`, canal `IMPORTANCE_LOW`, action d'arrêt
 * immédiat et gestion sûre de `ForegroundServiceStartNotAllowedException`).
 */
class WeatherSoundscapeService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val appCtx = applicationContext ?: this
        WeatherPreferencesManager.init(appCtx)

        if (intent?.action == ACTION_STOP) {
            WeatherSoundscapeManager.setSoundEnabled(appCtx, false)
            stopForegroundSafely()
            stopSelf()
            return START_NOT_STICKY
        }

        val title = intent?.getStringExtra(EXTRA_TITLE)?.takeIf { it.isNotBlank() }
            ?: AppStrings.tr("Ambiance météo active", "Weather soundscape playing")
        val subtitle = intent?.getStringExtra(EXTRA_SUBTITLE)?.takeIf { it.isNotBlank() }
            ?: AppStrings.tr("Lecture audio météo en direct", "Live weather audio playback")

        ensureChannel(appCtx)
        val notification = buildNotification(appCtx, title, subtitle)

        val started = startForegroundSafely(notification)
        if (!started) {
            stopSelf()
            return START_NOT_STICKY
        }

        return START_NOT_STICKY
    }

    override fun onDestroy() {
        stopForegroundSafely()
        super.onDestroy()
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

    private fun stopForegroundSafely() {
        try {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        } catch (_: Exception) {
            // Ignored if service was never promoted to foreground
        }
    }

    private fun buildNotification(context: Context, title: String, subtitle: String): Notification {
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPendingIntent = PendingIntent.getActivity(
            context,
            REQUEST_CODE_OPEN,
            openIntent,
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

        val stopLabel = AppStrings.tr("Arrêter", "Stop")

        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_weather)
            .setContentTitle(title)
            .setContentText(subtitle)
            .setContentIntent(openPendingIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(android.R.drawable.ic_media_pause, stopLabel, stopPendingIntent)
            .build()
    }

    companion object {
        private const val TAG = "WeatherSoundscapeSvc"
        const val CHANNEL_ID = "meteo_meru_soundscape"
        const val NOTIFICATION_ID = 41001

        const val ACTION_START = "fr.meteomeru.app.action.SOUNDSCAPE_START"
        const val ACTION_STOP = "fr.meteomeru.app.action.SOUNDSCAPE_STOP"
        const val EXTRA_TITLE = "extra_soundscape_title"
        const val EXTRA_SUBTITLE = "extra_soundscape_subtitle"

        private const val REQUEST_CODE_OPEN = 41002
        private const val REQUEST_CODE_STOP = 41003

        fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val appCtx = context.applicationContext ?: context
            WeatherPreferencesManager.init(appCtx)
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
        }

        fun start(context: Context, title: String, subtitle: String) {
            val appCtx = context.applicationContext ?: context
            val intent = Intent(appCtx, WeatherSoundscapeService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_TITLE, title)
                putExtra(EXTRA_SUBTITLE, subtitle)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                try {
                    ContextCompat.startForegroundService(appCtx, intent)
                } catch (e: ForegroundServiceStartNotAllowedException) {
                    Log.w(TAG, "Unable to start foreground service from background: ${e.message}")
                } catch (e: SecurityException) {
                    Log.w(TAG, "Unable to start foreground service (security): ${e.message}")
                } catch (e: IllegalStateException) {
                    Log.w(TAG, "Unable to start foreground service (state): ${e.message}")
                }
            } else {
                try {
                    ContextCompat.startForegroundService(appCtx, intent)
                } catch (e: SecurityException) {
                    Log.w(TAG, "Unable to start foreground service (security): ${e.message}")
                } catch (e: IllegalStateException) {
                    Log.w(TAG, "Unable to start foreground service (state): ${e.message}")
                }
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
