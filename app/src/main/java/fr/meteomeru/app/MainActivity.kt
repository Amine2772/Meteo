package fr.meteomeru.app

import android.content.ComponentCallbacks2
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import fr.meteomeru.app.ui.screens.WeatherScreen
import fr.meteomeru.app.ui.theme.MyApplicationTheme
import fr.meteomeru.app.ui.util.MotionPolicyMonitor
import fr.meteomeru.app.util.AppThemeMode
import fr.meteomeru.app.util.DynamicWeatherIconManager
import fr.meteomeru.app.util.MainThreadFreezeWatchdog
import fr.meteomeru.app.util.NetworkConnectivityHelper
import fr.meteomeru.app.util.WeatherPreferencesManager
import fr.meteomeru.app.util.WeatherSoundscapeManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    MainThreadFreezeWatchdog.start(applicationContext)
    MainThreadFreezeWatchdog.recordEvent("Lifecycle:onCreate")
    enableEdgeToEdge(
      statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
      navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
    )

    // Render WeatherScreen directly without an opaque intermediate Surface to eliminate 100% root overdraw
    setContent {
      val themeMode by WeatherPreferencesManager.themeModeFlow.collectAsStateWithLifecycle()
      val units by WeatherPreferencesManager.unitsFlow.collectAsStateWithLifecycle()
      val systemDark = isSystemInDarkTheme()
      val isDarkTheme = when (themeMode) {
        AppThemeMode.DARK -> true
        AppThemeMode.LIGHT -> false
        AppThemeMode.SYSTEM -> systemDark
      }

      LaunchedEffect(isDarkTheme) {
        val barStyle = if (isDarkTheme) {
          SystemBarStyle.dark(Color.TRANSPARENT)
        } else {
          SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        }
        enableEdgeToEdge(
          statusBarStyle = barStyle,
          navigationBarStyle = barStyle
        )
      }

      MyApplicationTheme(
        darkTheme = isDarkTheme,
        units = units
      ) {
        WeatherScreen(modifier = Modifier.fillMaxSize())
      }
    }

    // Defer disk/IPC-backed managers until after the initial surface frame is committed
    val appContext = applicationContext
    window.decorView.post {
      lifecycleScope.launch(Dispatchers.IO) {
        fr.meteomeru.app.data.api.NetworkClient.initHttpCache(appContext)
        WeatherPreferencesManager.init(appContext)
        DynamicWeatherIconManager.init(appContext)
        WeatherSoundscapeManager.init(appContext)
        fr.meteomeru.app.worker.WeatherNotificationPrefs.init(appContext)
        fr.meteomeru.app.worker.WeatherNotificationScheduler.syncSchedule(appContext)
        NetworkConnectivityHelper.startMonitoring(appContext)
      }
    }
  }

  override fun onStart() {
    super.onStart()
    MainThreadFreezeWatchdog.onForeground()
    WeatherSoundscapeManager.onAppForegrounded(applicationContext)
  }

  override fun onResume() {
    super.onResume()
    MainThreadFreezeWatchdog.recordEvent("Lifecycle:onResume")
    MotionPolicyMonitor.onAppResumed(applicationContext)
  }

  override fun onPause() {
    MainThreadFreezeWatchdog.recordEvent("Lifecycle:onPause")
    MotionPolicyMonitor.onAppPaused()
    super.onPause()
  }

  override fun onStop() {
    super.onStop()
    MainThreadFreezeWatchdog.onBackground()
    WeatherSoundscapeManager.onAppBackgrounded()
    DynamicWeatherIconManager.onAppBackgrounded(applicationContext)
  }

  @Suppress("DEPRECATION")
  override fun onTrimMemory(level: Int) {
    super.onTrimMemory(level)
    MainThreadFreezeWatchdog.recordEvent("Lifecycle:onTrimMemory($level)")
    if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
      fr.meteomeru.app.data.api.RainViewerService.clearMemoryCache()
      fr.meteomeru.app.ui.components.WeatherIconSceneCache.clear()
      if (!WeatherSoundscapeManager.isSoundEnabledFlow.value || level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) {
        WeatherSoundscapeManager.releaseAllImmediate()
      }
    }
  }

  override fun onDestroy() {
    MainThreadFreezeWatchdog.recordEvent("Lifecycle:onDestroy")
    super.onDestroy()
    WeatherSoundscapeManager.releaseAllImmediate()
  }
}
