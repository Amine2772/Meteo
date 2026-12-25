package fr.meteomeru.app.ui.components

import fr.meteomeru.app.data.model.MinutelyRainSlot
import fr.meteomeru.app.util.AppStrings

@androidx.compose.runtime.Immutable
internal data class RadarArrivalBadge(
    val label: String,
    val isWet: Boolean
)

/**
 * Computes a concise live rain-arrival probe badge for the active radar location
 * from Open-Meteo 15-minute precipitation slots and current precipitation.
 */
internal fun computeRadarArrivalBadge(
    minutely15Rain: List<MinutelyRainSlot>,
    currentPrecipMm: Double
): RadarArrivalBadge {
    val wetThreshold = 0.08
    val window = minutely15Rain.take(8)
    val firstWetIdx = window.indexOfFirst { it.precipitationMm >= wetThreshold }
    val lastWetIdx = window.indexOfLast { it.precipitationMm >= wetThreshold }
    val wetCount = window.count { it.precipitationMm >= wetThreshold }
    return when {
        window.size >= 2 && firstWetIdx == 0 && wetCount >= window.size - 1 -> RadarArrivalBadge(
            label = AppStrings.tr("Pluie continue sur ta zone", "Continuous rain at your location"),
            isWet = true
        )
        firstWetIdx == 0 -> {
            val endMin = (lastWetIdx + 1) * 15
            RadarArrivalBadge(
                label = AppStrings.tr("Pluie en cours • Accalmie ~$endMin min", "Raining now • Clearing ~$endMin min"),
                isWet = true
            )
        }
        firstWetIdx > 0 -> {
            val startMin = firstWetIdx * 15
            RadarArrivalBadge(
                label = AppStrings.tr("Pluie dans ~$startMin min ici", "Rain here in ~$startMin min"),
                isWet = true
            )
        }
        currentPrecipMm >= 0.1 -> RadarArrivalBadge(
            label = AppStrings.tr("Pluie active sur la zone", "Active rain on your zone"),
            isWet = true
        )
        else -> RadarArrivalBadge(
            label = AppStrings.tr("Zone sèche (2h)", "Dry zone (2h)"),
            isWet = false
        )
    }
}

