package fr.meteomeru.app

import android.app.Application
import android.content.ComponentCallbacks2
import fr.meteomeru.app.data.api.LightPollutionAtlasService
import fr.meteomeru.app.data.api.NetworkClient
import fr.meteomeru.app.data.api.RainViewerService
import fr.meteomeru.app.data.local.AppDatabase
import fr.meteomeru.app.ui.components.WeatherIconSceneCache
import fr.meteomeru.app.util.WeatherPreferencesManager
import fr.meteomeru.app.util.WeatherSoundscapeManager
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
 * 3. Application-wide memory trimming releases tile/icon caches and idle audio resources even when
 *    MainActivity is not in the foreground.
 */
class MeteoApplication : Application() {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        fr.meteomeru.app.util.runSuspendQuietly { NetworkClient.initHttpCache(this) }
        appScope.launch {
            fr.meteomeru.app.util.runSuspendQuietly { WeatherPreferencesManager.init(this@MeteoApplication) }
            fr.meteomeru.app.util.runSuspendQuietly { AppDatabase.getInstance(this@MeteoApplication) }
            fr.meteomeru.app.util.runSuspendQuietly {
                NetworkClient.moshi
                NetworkClient.okHttpClient
            }
            fr.meteomeru.app.util.runSuspendQuietly {
                val shareDir = java.io.File(cacheDir, "shared_weather")
                if (shareDir.isDirectory) {
                    val cutoffMs = System.currentTimeMillis() - 3_600_000L
                    shareDir.listFiles()?.forEach { file ->
                        if (file.isFile && file.extension.equals("png", ignoreCase = true) && file.lastModified() < cutoffMs) {
                            file.delete()
                        }
                    }
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            RainViewerService.clearMemoryCache()
            LightPollutionAtlasService.clearMemoryCache()
            WeatherIconSceneCache.clear()
            val keepBackgroundAudio = WeatherSoundscapeManager.isSoundEnabledFlow.value &&
                WeatherSoundscapeManager.backgroundPlaybackFlow.value
            if (!keepBackgroundAudio && (!WeatherSoundscapeManager.isSoundEnabledFlow.value || level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND)) {
                WeatherSoundscapeManager.releaseAllImmediate()
            }
        }
    }
}
