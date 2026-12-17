package fr.meteomeru.app.worker

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import fr.meteomeru.app.MainActivity
import fr.meteomeru.app.R

object WeatherNotificationHelper {

    const val CHANNEL_VIGILANCE = "meteo_meru_vigilance"
    const val CHANNEL_RAIN = "meteo_meru_rain"
    const val CHANNEL_INVERSION = "meteo_meru_inversion"
    const val CHANNEL_ASTRO = "meteo_meru_astro"
    const val CHANNEL_AURORA = "meteo_meru_aurora"

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

        val channels = listOf(
            NotificationChannel(
                CHANNEL_VIGILANCE,
                "Vigilance Météo-France",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Alertes officielles Vigilance Orange et Rouge"
            },
            NotificationChannel(
                CHANNEL_RAIN,
                "Pluie imminente (1h)",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Notification avant l'arrivée d'une averse ou pluie"
            },
            NotificationChannel(
                CHANNEL_INVERSION,
                "Inversion thermique matinale",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Alerte brouillard et risque d'inversion thermique le matin"
            },
            NotificationChannel(
                CHANNEL_ASTRO,
                "Soirée Astro",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Alerte ciel nocturne clair favorable à l'observation des étoiles"
            },
            NotificationChannel(
                CHANNEL_AURORA,
                "Alerte Aurores boréales",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Alerte prioritaire en cas d'orage géomagnétique NOAA (Kp) favorable"
            }
        )
        channels.forEach { nm.createNotificationChannel(it) }
    }

    fun showAlertNotification(
        context: Context,
        channelId: String,
        notificationId: Int,
        title: String,
        message: String,
        highPriority: Boolean = false,
        cityId: String? = null,
        sectionKey: String? = null
    ): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }
        // Check system-level app notification toggle on ALL API levels (24+) so disabled notifications never burn cooldowns
        val nmCompat = NotificationManagerCompat.from(context)
        if (!nmCompat.areNotificationsEnabled()) return false

        ensureChannels(context)

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            cityId?.takeIf { it.isNotBlank() }?.let {
                putExtra(fr.meteomeru.app.util.AppNavigationBus.EXTRA_OPEN_CITY_ID, it)
            }
            sectionKey?.takeIf { it.isNotBlank() }?.let {
                putExtra(fr.meteomeru.app.util.AppNavigationBus.EXTRA_OPEN_SECTION, it)
            }
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_stat_weather)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setPriority(if (highPriority) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)

        return try {
            NotificationManagerCompat.from(context).notify(notificationId, builder.build())
            true
        } catch (_: SecurityException) {
            // Permission revoked concurrently
            false
        }
    }
}
