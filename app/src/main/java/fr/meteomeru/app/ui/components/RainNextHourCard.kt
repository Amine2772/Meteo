package fr.meteomeru.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Umbrella
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.meteomeru.app.data.model.MinutelyRainSlot
import fr.meteomeru.app.ui.theme.LocalExtendedColors
import fr.meteomeru.app.ui.util.IosMotion
import fr.meteomeru.app.ui.util.rememberAreAnimationsAllowed
import fr.meteomeru.app.util.AppStrings
import fr.meteomeru.app.util.isEnglish
import fr.meteomeru.app.util.tr

@Immutable
data class RainNextHourSummary(
    val headline: String,
    val subtitle: String,
    val peakMmPerHour: Double,
    val slots: List<MinutelyRainSlot>
)

object RainNextHourAnalyzer {
    private const val WET_THRESHOLD_MM = 0.08

    /**
     * Evaluates up to 8 15-minute precipitation slots (next 2 hours).
     * Returns `null` when no measurable rain is expected so the card remains hidden on dry weather.
     */
    fun analyze(slots: List<MinutelyRainSlot>): RainNextHourSummary? {
        val window = slots.take(8)
        if (window.isEmpty()) return null
        val firstWetIdx = window.indexOfFirst { it.precipitationMm >= WET_THRESHOLD_MM }
        if (firstWetIdx < 0) return null

        val lastWetIdx = window.indexOfLast { it.precipitationMm >= WET_THRESHOLD_MM }
        val peak15m = window.maxOfOrNull { it.precipitationMm } ?: 0.0
        val peakPerHour = peak15m * 4.0

        val intensityLabel = when {
            peakPerHour >= 7.5 -> AppStrings.tr("Forte averse", "Heavy shower")
            peakPerHour >= 2.5 -> AppStrings.tr("Pluie modérée", "Moderate rain")
            peakPerHour >= 0.8 -> AppStrings.tr("Averse", "Rain shower")
            else -> AppStrings.tr("Bruine légère", "Light drizzle")
        }

        val wetCount = window.count { it.precipitationMm >= WET_THRESHOLD_MM }
        val isContinuous = wetCount >= (window.size - 1).coerceAtLeast(1)
        val totalMinutes = window.size * 15
        val durationLabelFr = if (totalMinutes % 60 == 0) {
            "${totalMinutes / 60}h"
        } else if (totalMinutes > 60) {
            "${totalMinutes / 60}h${String.format(AppStrings.locale, "%02d", totalMinutes % 60)}"
        } else {
            "$totalMinutes min"
        }
        val durationLabelEn = if (totalMinutes % 60 == 0) {
            "${totalMinutes / 60}h"
        } else if (totalMinutes > 60) {
            "${totalMinutes / 60}h ${totalMinutes % 60}m"
        } else {
            "$totalMinutes min"
        }

        val headline = when {
            firstWetIdx == 0 && lastWetIdx == window.lastIndex && isContinuous -> {
                AppStrings.tr(
                    "$intensityLabel continue sur les $durationLabelFr à venir",
                    "Continuous ${intensityLabel.lowercase(AppStrings.locale)} over the next $durationLabelEn"
                )
            }
            firstWetIdx == 0 && lastWetIdx == window.lastIndex -> {
                AppStrings.tr(
                    "$intensityLabel par intermittence sur les $durationLabelFr à venir",
                    "Intermittent ${intensityLabel.lowercase(AppStrings.locale)} over the next $durationLabelEn"
                )
            }
            firstWetIdx == 0 -> {
                val endMin = (lastWetIdx + 1) * 15
                AppStrings.tr(
                    "$intensityLabel en cours • Accalmie dans ~$endMin min",
                    "$intensityLabel now • Clearing in ~$endMin min"
                )
            }
            else -> {
                val startMin = firstWetIdx * 15
                val durationMin = (lastWetIdx - firstWetIdx + 1) * 15
                AppStrings.tr(
                    "$intensityLabel dans $startMin min pendant ~$durationMin min",
                    "$intensityLabel in $startMin min for ~$durationMin min"
                )
            }
        }

        val totalMm = window.sumOf { it.precipitationMm }
        val peakFmt = String.format(AppStrings.locale, "%.1f", peakPerHour)
        val totalFmt = String.format(AppStrings.locale, "%.1f", totalMm)
        val subtitle = AppStrings.tr(
            "Pic $peakFmt mm/h • Cumul $durationLabelFr : $totalFmt mm",
            "Peak $peakFmt mm/h • $durationLabelEn total: $totalFmt mm"
        )

        return RainNextHourSummary(
            headline = headline,
            subtitle = subtitle,
            peakMmPerHour = peakPerHour,
            slots = window
        )
    }
}

/**
 * Contextual "Rain in the next hour" card powered by Open-Meteo 15-minute precipitation forecasts.
 * Renders strictly when precipitation is forecast within the next 2 hours.
 */
@Composable
fun RainNextHourCard(
    slots: List<MinutelyRainSlot>,
    modifier: Modifier = Modifier
) {
    val isEn = isEnglish()
    val summary = remember(slots, isEn) { RainNextHourAnalyzer.analyze(slots) } ?: return
    val ext = LocalExtendedColors.current
    val cardBg = ext.cardBackground
    val accentBlue = if (ext.isDark) Color(0xFF38BDF8) else Color(0xFF0284C7)
    val borderColor = accentBlue.copy(alpha = 0.50f)
    val trackBg = if (ext.isDark) Color.White.copy(alpha = 0.08f) else Color(0xFFE2E8F0)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .drawWithCache {
                val cr = CornerRadius(20.dp.toPx())
                val sw = 1.dp.toPx()
                val hs = sw / 2f
                val borderTopLeft = Offset(hs, hs)
                val borderSize = Size(size.width - sw, size.height - sw)
                val borderStroke = Stroke(width = sw)
                val bgTint = Brush.verticalGradient(
                    listOf(
                        accentBlue.copy(alpha = if (ext.isDark) 0.16f else 0.10f),
                        Color.Transparent
                    )
                )
                onDrawBehind {
                    drawRoundRect(color = cardBg, cornerRadius = cr)
                    drawRoundRect(brush = bgTint, cornerRadius = cr)
                    drawRoundRect(
                        color = borderColor,
                        topLeft = borderTopLeft,
                        size = borderSize,
                        cornerRadius = cr,
                        style = borderStroke
                    )
                }
            }
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .testTag("rain_next_hour_card"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(accentBlue.copy(alpha = 0.20f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Umbrella,
                        contentDescription = tr("Pluie dans l'heure", "Rain in next hour"),
                        tint = accentBlue,
                        modifier = Modifier.size(17.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = summary.headline,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        ),
                        color = ext.textPrimary
                    )
                    Text(
                        text = summary.subtitle,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                        color = ext.textSecondary
                    )
                }
            }

            Spacer(modifier = Modifier.width(6.dp))

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(accentBlue.copy(alpha = 0.18f))
                    .border(0.8.dp, accentBlue.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 7.dp, vertical = 3.dp)
            ) {
                Text(
                    text = "15 min",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp
                    ),
                    color = accentBlue,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }

        // 8-bar 15-minute intensity timeline (single-node GPU Canvas + spring reveal)
        val maxMm = remember(summary.slots) {
            summary.slots.maxOfOrNull { it.precipitationMm }?.coerceAtLeast(0.6) ?: 1.0
        }
        val animationsAllowed = rememberAreAnimationsAllowed()
        val barReveal = remember { Animatable(if (animationsAllowed) 0.15f else 1f) }
        LaunchedEffect(summary.headline, animationsAllowed) {
            if (animationsAllowed) {
                barReveal.snapTo(0.15f)
                barReveal.animateTo(1f, animationSpec = IosMotion.FluidFloatSpring)
            } else {
                barReveal.snapTo(1f)
            }
        }
        val barMeta = remember(summary.slots, maxMm, accentBlue) {
            val safeMax = if (maxMm.isFinite() && maxMm > 0.0) maxMm else 1.0
            summary.slots.map { slot ->
                val precip = if (slot.precipitationMm.isFinite()) slot.precipitationMm.coerceAtLeast(0.0) else 0.0
                val ratio = (precip / safeMax).toFloat().let { if (it.isFinite()) it.coerceIn(0f, 1f) else 0f }
                val color = when {
                    precip >= 2.0 -> Color(0xFFEF4444)
                    precip >= 0.8 -> Color(0xFFF59E0B)
                    precip >= 0.08 -> accentBlue
                    else -> Color.Transparent
                }
                ratio to color
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(32.dp)
            ) {
                val count = barMeta.size.coerceAtLeast(1)
                val gap = 5.dp.toPx()
                val barW = ((size.width - gap * (count - 1)) / count).coerceAtLeast(2f)
                val cr = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                val minFillH = 5.dp.toPx()
                val reveal = barReveal.value
                for (i in 0 until count) {
                    val left = i * (barW + gap)
                    drawRoundRect(
                        color = trackBg,
                        topLeft = Offset(left, 0f),
                        size = Size(barW, size.height),
                        cornerRadius = cr
                    )
                    val (ratio, color) = barMeta[i]
                    if (ratio > 0f && color != Color.Transparent) {
                        val barH = (size.height * ratio * reveal).coerceAtLeast(minFillH)
                        drawRoundRect(
                            color = color,
                            topLeft = Offset(left, size.height - barH),
                            size = Size(barW, barH),
                            cornerRadius = cr
                        )
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                summary.slots.forEachIndexed { idx, slot ->
                    val showLabel = idx == 0 || idx == 2 || idx == 4 || idx == 6 || idx == summary.slots.lastIndex
                    Text(
                        text = if (showLabel) slot.localizedLabel(idx) else "",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 9.sp,
                            fontWeight = if (idx == 0) FontWeight.Bold else FontWeight.Medium
                        ),
                        color = if (idx == 0) accentBlue else ext.textTertiary,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Visible,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}
