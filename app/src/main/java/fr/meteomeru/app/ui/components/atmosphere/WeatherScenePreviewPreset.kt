package fr.meteomeru.app.ui.components

import androidx.compose.runtime.Immutable
import fr.meteomeru.app.util.AppStrings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Interactive preview presets allowing users to inspect every OpenGL ES 3.0
 * 3D weather background scene live from Settings regardless of current real weather.
 */
@Immutable
enum class WeatherScenePreviewPreset(
    val labelFr: String,
    val labelEn: String,
    val weatherCode: Int,
    val isDay: Boolean,
    val windSpeedKmh: Double,
    val windDirectionDegrees: Int,
    val precipitationMm: Double,
    val timeFormatted: String,
    val cloudCoverLow: Int,
    val cloudCoverMid: Int,
    val cloudCoverHigh: Int,
    val visibilityMeters: Double
) {
    LIVE(
        labelFr = "Réel",
        labelEn = "Live",
        weatherCode = 1,
        isDay = true,
        windSpeedKmh = 12.0,
        windDirectionDegrees = 220,
        precipitationMm = 0.0,
        timeFormatted = "2026-06-21T14:00",
        cloudCoverLow = 20,
        cloudCoverMid = 20,
        cloudCoverHigh = 15,
        visibilityMeters = 15000.0
    ),
    SUNNY(
        labelFr = "Soleil",
        labelEn = "Sunny",
        weatherCode = 0,
        isDay = true,
        windSpeedKmh = 12.0,
        windDirectionDegrees = 210,
        precipitationMm = 0.0,
        timeFormatted = "2026-06-21T14:00",
        cloudCoverLow = 18,
        cloudCoverMid = 22,
        cloudCoverHigh = 15,
        visibilityMeters = 20000.0
    ),
    CLOUDY(
        labelFr = "Nuages 3D",
        labelEn = "3D Clouds",
        weatherCode = 2,
        isDay = true,
        windSpeedKmh = 22.0,
        windDirectionDegrees = 240,
        precipitationMm = 0.0,
        timeFormatted = "2026-06-21T15:30",
        cloudCoverLow = 65,
        cloudCoverMid = 75,
        cloudCoverHigh = 40,
        visibilityMeters = 14000.0
    ),
    RAIN(
        labelFr = "Pluie 3D",
        labelEn = "3D Rain",
        weatherCode = 63,
        isDay = true,
        windSpeedKmh = 28.0,
        windDirectionDegrees = 230,
        precipitationMm = 3.2,
        timeFormatted = "2026-06-21T16:00",
        cloudCoverLow = 90,
        cloudCoverMid = 85,
        cloudCoverHigh = 50,
        visibilityMeters = 6500.0
    ),
    STORM(
        labelFr = "Orage",
        labelEn = "Storm",
        weatherCode = 95,
        isDay = false,
        windSpeedKmh = 48.0,
        windDirectionDegrees = 250,
        precipitationMm = 6.5,
        timeFormatted = "2026-06-21T22:00",
        cloudCoverLow = 95,
        cloudCoverMid = 95,
        cloudCoverHigh = 60,
        visibilityMeters = 4500.0
    ),
    SNOW(
        labelFr = "Neige 3D",
        labelEn = "3D Snow",
        weatherCode = 73,
        isDay = true,
        windSpeedKmh = 18.0,
        windDirectionDegrees = 310,
        precipitationMm = 2.4,
        timeFormatted = "2026-12-21T11:00",
        cloudCoverLow = 80,
        cloudCoverMid = 75,
        cloudCoverHigh = 45,
        visibilityMeters = 5000.0
    ),
    NIGHT(
        labelFr = "Nuit",
        labelEn = "Night",
        weatherCode = 1,
        isDay = false,
        windSpeedKmh = 10.0,
        windDirectionDegrees = 200,
        precipitationMm = 0.0,
        timeFormatted = "2026-12-26T02:00",
        cloudCoverLow = 22,
        cloudCoverMid = 28,
        cloudCoverHigh = 15,
        visibilityMeters = 18000.0
    );

    fun localizedLabel(): String = AppStrings.tr(labelFr, labelEn)
}

/**
 * In-memory reactive state controller for live 3D weather scene previews.
 * Never persisted across launches so real weather always resumes on cold start.
 */
object WeatherScenePreviewController {
    private val _activePreset = MutableStateFlow(WeatherScenePreviewPreset.LIVE)
    val activePreset: StateFlow<WeatherScenePreviewPreset> = _activePreset.asStateFlow()

    fun select(preset: WeatherScenePreviewPreset) {
        _activePreset.value = preset
    }

    fun reset() {
        _activePreset.value = WeatherScenePreviewPreset.LIVE
    }
}

/**
 * Lightweight runtime diagnostics exposing whether the primary OpenGL ES 3.0
 * engine rendered successfully or fell back to the 2D Canvas path.
 */
object WeatherGlEngineStatus {
    private val _isOpenGlActive = MutableStateFlow(false)
    val isOpenGlActive: StateFlow<Boolean> = _isOpenGlActive.asStateFlow()

    private val _lastFailureReason = MutableStateFlow<String?>(null)
    val lastFailureReason: StateFlow<String?> = _lastFailureReason.asStateFlow()

    fun reportActive() {
        _isOpenGlActive.value = true
        _lastFailureReason.value = null
    }

    fun reportFallback(reason: String) {
        _isOpenGlActive.value = false
        _lastFailureReason.value = reason
    }

    fun reset() {
        _isOpenGlActive.value = false
        _lastFailureReason.value = null
    }
}
