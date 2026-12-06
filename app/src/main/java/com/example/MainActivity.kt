package com.example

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
import com.example.ads.GoogleAdsManager
import com.example.ui.screens.WeatherScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.util.AppThemeMode
import com.example.util.DynamicWeatherIconManager
import com.example.util.NetworkConnectivityHelper
import com.example.util.WeatherPreferencesManager
import com.example.util.WeatherSoundscapeManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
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
        com.example.data.api.NetworkClient.initHttpCache(appContext)
        WeatherPreferencesManager.init(appContext)
        DynamicWeatherIconManager.init(appContext)
        WeatherSoundscapeManager.init(appContext)
        com.example.worker.WeatherNotificationPrefs.init(appContext)
        com.example.worker.WeatherNotificationScheduler.syncSchedule(appContext)
        NetworkConnectivityHelper.startMonitoring(appContext)
        GoogleAdsManager.initialize(appContext)
      }
    }
  }

  override fun onStart() {
    super.onStart()
    WeatherSoundscapeManager.onAppForegrounded(applicationContext)
  }

  override fun onStop() {
    super.onStop()
    WeatherSoundscapeManager.onAppBackgrounded()
    DynamicWeatherIconManager.onAppBackgrounded(applicationContext)
  }

  @Suppress("DEPRECATION")
  override fun onTrimMemory(level: Int) {
    super.onTrimMemory(level)
    if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
      com.example.data.api.RainViewerService.clearMemoryCache()
      com.example.ui.components.WeatherIconSceneCache.clear()
      if (!WeatherSoundscapeManager.isSoundEnabledFlow.value || level >= ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) {
        WeatherSoundscapeManager.releaseAllImmediate()
      }
    }
  }

  override fun onDestroy() {
    super.onDestroy()
    WeatherSoundscapeManager.releaseAllImmediate()
  }
}
