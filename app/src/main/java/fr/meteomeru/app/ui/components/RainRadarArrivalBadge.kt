package fr.meteomeru.app.ui.components

import fr.meteomeru.app.data.model.MinutelyRainSlot
import fr.meteomeru.app.util.AppStrings
import kotlin.math.abs
import kotlin.math.roundToInt

@androidx.compose.runtime.Immutable
internal data class RadarArrivalBadge(
    val label: String,
    val isWet: Boolean
)

@androidx.compose.runtime.Immutable
internal data class RadarTimelineSyncState(
    val offsetMinutes: Int,
    val offsetLabel: String,
    val isInPredictedRainWindow: Boolean,
    val hasPredictedRain: Boolean,
    val syncedLabel: String
)

internal fun formatRadarTimelineOffsetLabel(offsetMinutes: Int): String = when {
    abs(offsetMinutes) <= 4 -> AppStrings.tr("Maint.", "Now")
    offsetMinutes > 0 -> "+${offsetMinutes} min"
    else -> "${offsetMinutes} min"
}

internal fun isOffsetInPredictedRainWindow(
    offsetMinutes: Int,
    minutely15Rain: List<MinutelyRainSlot>,
    currentPrecipMm: Double,
    wetThresholdMm: Double = 0.08
): Boolean {
    if (offsetMinutes < -7) return false
    val window = minutely15Rain.take(8)
    if (abs(offsetMinutes) <= 7) {
        return currentPrecipMm >= 0.1 ||
            window.any { it.minutesFromNow in -5..10 && it.precipitationMm >= wetThresholdMm }
    }
    val matchingSlot = window.firstOrNull { slot ->
        offsetMinutes in (slot.minutesFromNow - 7)..(slot.minutesFromNow + 8)
    }
    return matchingSlot != null && matchingSlot.precipitationMm >= wetThresholdMm
}

/**
 * Synchronizes the rain-arrival badge visually and textually with the active radar timeline
 * scrubber timestamp, indicating temporal offset, whether the cursor sits inside the predicted
 * rain window, and a bilingual FR/EN status line.
 */
internal fun computeRadarTimelineSyncState(
    activeFrameTimestampSec: Long?,
    nowSec: Long,
    minutely15Rain: List<MinutelyRainSlot>,
    currentPrecipMm: Double
): RadarTimelineSyncState {
    val badge = computeRadarArrivalBadge(minutely15Rain, currentPrecipMm)
    val offsetMinutes = if (activeFrameTimestampSec != null) {
        ((activeFrameTimestampSec - nowSec) / 60.0).roundToInt()
    } else {
        0
    }
    val offsetLabel = formatRadarTimelineOffsetLabel(offsetMinutes)
    val inRain = isOffsetInPredictedRainWindow(
        offsetMinutes = offsetMinutes,
        minutely15Rain = minutely15Rain,
        currentPrecipMm = currentPrecipMm
    )
    val syncedLabel = when {
        activeFrameTimestampSec == null -> badge.label
        inRain && abs(offsetMinutes) <= 4 -> AppStrings.tr(
            "Maint. • Pluie en cours ici",
            "Now • Raining here"
        )
        inRain && offsetMinutes > 0 -> AppStrings.tr(
            "$offsetLabel • Pluie prévue ici",
            "$offsetLabel • Rain expected here"
        )
        inRain -> AppStrings.tr(
            "$offsetLabel • Pluie observée",
            "$offsetLabel • Rain observed"
        )
        badge.isWet -> "$offsetLabel • ${badge.label}"
        else -> AppStrings.tr(
            "$offsetLabel • Zone sèche (2h)",
            "$offsetLabel • Dry zone (2h)"
        )
    }
    return RadarTimelineSyncState(
        offsetMinutes = offsetMinutes,
        offsetLabel = offsetLabel,
        isInPredictedRainWindow = inRain,
        hasPredictedRain = badge.isWet,
        syncedLabel = syncedLabel
    )
}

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

