package fr.meteomeru.app

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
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
import fr.meteomeru.app.util.AppNavigationBus
import fr.meteomeru.app.util.AppThemeMode
import fr.meteomeru.app.util.DynamicWeatherIconManager
import fr.meteomeru.app.util.WeatherPreferencesManager
import fr.meteomeru.app.util.WeatherSoundscapeManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

class MainActivity : ComponentActivity() {

  companion object {
    private val hasScheduledProcessWarmup = AtomicBoolean(false)
  }

  private fun consumeDeepLinkIntent(targetIntent: Intent?) {
    if (targetIntent == null) return
    fr.meteomeru.app.util.AppShortcutsHelper.reportShortcutUsedFromIntent(applicationContext, targetIntent)
    AppNavigationBus.dispatchFromIntent(targetIntent)
    fr.meteomeru.app.util.runQuietly {
      targetIntent.removeExtra(AppNavigationBus.EXTRA_OPEN_CITY_ID)
      targetIntent.removeExtra(AppNavigationBus.EXTRA_OPEN_SECTION)
    }
  }

  override fun onCreate(savedInstanceState: Bundle?) {
    val splashScreen = installSplashScreen()
    val splashStartMs = SystemClock.uptimeMillis()
    splashScreen.setKeepOnScreenCondition {
      !WeatherPreferencesManager.isInitialized && (SystemClock.uptimeMillis() - splashStartMs) < 250L
    }
    super.onCreate(savedInstanceState)
    if (savedInstanceState == null) {
      consumeDeepLinkIntent(intent)
    }
    val appContext = applicationContext
    enableEdgeToEdge(
      statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
      navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
    )

    // Render WeatherScreen directly without an opaque intermediate Surface to eliminate 100% root overdraw
    setContent {
      val themeMode by WeatherPreferencesManager.themeModeFlow.collectAsStateWithLifecycle()
      val units by WeatherPreferencesManager.unitsFlow.collectAsStateWithLifecycle()
      val appLanguage by WeatherPreferencesManager.languageFlow.collectAsStateWithLifecycle()
      val terminologyMode by WeatherPreferencesManager.terminologyModeFlow.collectAsStateWithLifecycle()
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
          SystemBarStyle.light(Color.TRANSPARENT, Color.argb(0x80, 0x1B, 0x1B, 0x1B))
        }
        enableEdgeToEdge(
          statusBarStyle = barStyle,
          navigationBarStyle = barStyle
        )
      }

      MyApplicationTheme(
        darkTheme = isDarkTheme,
        units = units,
        language = appLanguage,
        terminologyMode = terminologyMode
      ) {
        WeatherScreen(modifier = Modifier.fillMaxSize())
      }
    }

    // Defer disk/IPC-backed managers until after the initial surface frame is committed (once per process)
    if (!hasScheduledProcessWarmup.get()) {
      window.decorView.post {
        if (hasScheduledProcessWarmup.compareAndSet(false, true)) {
          fr.meteomeru.app.data.api.NetworkClient.prewarmDnsAsync()
          val warmupBlock: suspend kotlinx.coroutines.CoroutineScope.() -> Unit = {
            DynamicWeatherIconManager.init(appContext)
            WeatherSoundscapeManager.init(appContext)
            fr.meteomeru.app.worker.WeatherNotificationPrefs.init(appContext)
            fr.meteomeru.app.worker.WeatherNotificationScheduler.syncSchedule(appContext)
          }
          val app = application as? MeteoApplication
          if (app != null) {
            app.launchBackgroundWork(warmupBlock)
          } else {
            lifecycleScope.launch(Dispatchers.IO, block = warmupBlock)
          }
        }
      }
    }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    consumeDeepLinkIntent(intent)
  }

  override fun onResume() {
    super.onResume()
    MotionPolicyMonitor.onAppResumed(applicationContext)
  }

  override fun onPause() {
    MotionPolicyMonitor.onAppPaused()
    super.onPause()
  }

  override fun onDestroy() {
    super.onDestroy()
    val keepBackgroundAudio = WeatherSoundscapeManager.isSoundEnabledFlow.value &&
      WeatherSoundscapeManager.backgroundPlaybackFlow.value
    val hasOtherStartedActivity = (application as? MeteoApplication)?.hasStartedActivities() == true
    if (!isChangingConfigurations && !keepBackgroundAudio && !hasOtherStartedActivity) {
      WeatherSoundscapeManager.releaseAllImmediate()
    }
  }
}
