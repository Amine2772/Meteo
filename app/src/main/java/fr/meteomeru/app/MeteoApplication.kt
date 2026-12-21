package fr.meteomeru.app

import android.app.Application
import fr.meteomeru.app.data.api.NetworkClient
import fr.meteomeru.app.util.WeatherPreferencesManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Custom Application entry point ensuring:
 * 1. OkHttp HTTP disk cache directory is registered synchronously before any lazy client access
 *    from MainActivity, WorkManager, Glance widgets, or Quick Settings tile.
 * 2. User preferences (theme, language, units) begin loading off-main immediately on process start
 *    to reduce Frame 0 theme/language flash.
 */
class MeteoApplication : Application() {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        runCatching { NetworkClient.initHttpCache(this) }
        appScope.launch {
            runCatching { WeatherPreferencesManager.init(this@MeteoApplication) }
        }
    }
}
