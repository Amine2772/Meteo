package fr.meteomeru.app

import android.app.Activity
import android.app.Application
import android.content.ComponentCallbacks2
import android.os.Bundle
import fr.meteomeru.app.data.api.LightPollutionAtlasService
import fr.meteomeru.app.data.api.MeteoFranceVigilanceService
import fr.meteomeru.app.data.api.NetworkClient
import fr.meteomeru.app.data.api.RainViewerService
import fr.meteomeru.app.data.local.AppDatabase
import fr.meteomeru.app.ui.components.WeatherIconSceneCache
import fr.meteomeru.app.util.DynamicWeatherIconManager
import fr.meteomeru.app.util.LocalBarometerSensorHelper
import fr.meteomeru.app.util.NetworkConnectivityHelper
import fr.meteomeru.app.util.WeatherPreferencesManager
import fr.meteomeru.app.util.WeatherSoundscapeManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicInteger

/**
 * Custom Application entry point ensuring:
 * 1. OkHttp HTTP disk cache directory, user preferences, and database initialize off-main on process start.
 * 2. Process-wide foreground/background transitions are tracked via ActivityLifecycleCallbacks
 *    (`0 -> 1` foreground, `1 -> 0` background, ignoring config changes) so stacked aliases/activities
 *    never prematurely tear down network, audio, barometer, or dynamic icon singletons.
 * 3. Application-wide memory trimming releases tile/icon caches and idle audio resources even when
 *    MainActivity is not in the foreground.
 */
class MeteoApplication : Application() {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val startedActivityCount = AtomicInteger(0)

    internal fun hasStartedActivities(): Boolean = startedActivityCount.get() > 0

    internal fun launchBackgroundWork(block: suspend CoroutineScope.() -> Unit) {
        appScope.launch(block = block)
    }

    override fun onCreate() {
        super.onCreate()
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            private var isChangingConfigurations = false

            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit

            override fun onActivityStarted(activity: Activity) {
                val count = startedActivityCount.incrementAndGet()
                val wasChangingConfig = isChangingConfigurations
                isChangingConfigurations = false
                if (count == 1 && !wasChangingConfig) {
                    WeatherSoundscapeManager.onAppForegrounded(this@MeteoApplication)
                    NetworkConnectivityHelper.startMonitoring(this@MeteoApplication)
                    LocalBarometerSensorHelper.sampleOnceAsync(this@MeteoApplication)
                }
            }

            override fun onActivityResumed(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit

            override fun onActivityStopped(activity: Activity) {
                val changingConfig = activity.isChangingConfigurations
                isChangingConfigurations = changingConfig
                val remaining = startedActivityCount.updateAndGet { (it - 1).coerceAtLeast(0) }
                if (remaining == 0 && !changingConfig) {
                    WeatherSoundscapeManager.onAppBackgrounded()
                    DynamicWeatherIconManager.onAppBackgrounded(this@MeteoApplication)
                    NetworkConnectivityHelper.stopMonitoring(this@MeteoApplication)
                    LocalBarometerSensorHelper.cancelPendingSample()
                }
            }

            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })

        appScope.launch {
            fr.meteomeru.app.util.runSuspendQuietly { NetworkClient.initHttpCache(this@MeteoApplication) }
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
            if (level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) {
                MeteoFranceVigilanceService.trimMemory()
            }
            val keepBackgroundAudio = WeatherSoundscapeManager.isSoundEnabledFlow.value &&
                WeatherSoundscapeManager.backgroundPlaybackFlow.value
            if (!keepBackgroundAudio && (!WeatherSoundscapeManager.isSoundEnabledFlow.value || level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND)) {
                WeatherSoundscapeManager.releaseAllImmediate()
            }
        }
    }
}
