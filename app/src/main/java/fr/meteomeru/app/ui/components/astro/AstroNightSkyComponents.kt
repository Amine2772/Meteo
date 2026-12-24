package fr.meteomeru.app.ui.components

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
import androidx.compose.material.icons.rounded.NightlightRound
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.meteomeru.app.ui.theme.LocalExtendedColors
import fr.meteomeru.app.ui.theme.WeatherAmber
import fr.meteomeru.app.ui.theme.readableOnSurface
import fr.meteomeru.app.ui.util.WeatherFormatters
import fr.meteomeru.app.util.AppStrings
import fr.meteomeru.app.util.tr

@Composable
internal fun AstroVerdictTile(
    icon: ImageVector,
    verdict: NightTargetVerdict,
    modifier: Modifier = Modifier
) {
    val ext = LocalExtendedColors.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(ext.subtleSurface)
            .border(1.dp, verdict.color.copy(alpha = 0.28f), RoundedCornerShape(12.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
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
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = verdict.color.readableOnSurface(ext.isDark),
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = verdict.title,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp
                    ),
                    color = ext.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(verdict.color.copy(alpha = 0.16f))
                .padding(horizontal = 6.dp, vertical = 2.dp)
        ) {
            Text(
                text = verdict.badge,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 9.5.sp
                ),
                color = verdict.color.readableOnSurface(ext.isDark),
                maxLines = 1,
                softWrap = false
            )
        }
        Text(
            text = verdict.summary,
            style = MaterialTheme.typography.bodySmall.copy(
                fontSize = 10.5.sp,
                lineHeight = 14.sp
            ),
            color = ext.textSecondary,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
internal fun AstroConditionRow(
    icon: ImageVector,
    iconTint: Color,
    label: String,
    value: String,
    subValue: String? = null,
    valueColor: Color? = null
) {
    val ext = LocalExtendedColors.current
    val resolvedValueColor = valueColor ?: ext.textPrimary
    Row(verticalAlignment = Alignment.Top) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(iconTint.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = iconTint,
                modifier = Modifier.size(15.dp)
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                color = ext.textSecondary
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.5.sp,
                    lineHeight = 15.5.sp
                ),
                color = resolvedValueColor
            )
            if (subValue != null) {
                Text(
                    text = subValue,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = ext.textTertiary
                )
            }
        }
    }
}

/**
 * Compact 21h -> 05h hourly night timeline combining low/mid/high cloud opacity,
 * Moon presence, and optical dew risk to pinpoint the single best viewing window.
 */
@Composable
internal fun AstroPrimeWindowTimelineCard(
    timeline: RealNightTimeline,
    modifier: Modifier = Modifier
) {
    val scores = timeline.primeWindowScores
    if (scores.isEmpty()) return

    val ext = LocalExtendedColors.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(ext.subtleSurface)
            .border(1.dp, ext.cardBorder, RoundedCornerShape(14.dp))
            .padding(12.dp)
            .testTag("astro_prime_window_timeline"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Schedule,
                    contentDescription = null,
                    tint = ext.accentCyan,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = tr("Créneau idéal (21h → 05h)", "Best Window (21:00 → 05:00)"),
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.5.sp
                    ),
                    color = ext.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = tr("Nuages • Lune • Buée", "Clouds • Moon • Dew"),
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                color = ext.textTertiary,
                maxLines = 1,
                softWrap = false
            )
        }

        if (timeline.bestViewingWindowSummary.isNotBlank()) {
            Text(
                text = timeline.bestViewingWindowSummary,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp
                ),
                color = ext.accentCyan
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            scores.forEach { slot ->
                val barColor = when {
                    !slot.hasForecastData -> ext.cardBorder.copy(alpha = 0.5f)
                    slot.score >= 7.5 -> Color(0xFF10B981)
                    slot.score >= 5.2 -> Color(0xFF06B6D4)
                    slot.score >= 3.2 -> WeatherAmber
                    else -> Color(0xFFEF4444)
                }
                val barHeightDp = if (!slot.hasForecastData) {
                    8.dp
                } else {
                    (10f + (slot.score.toFloat() / 10f) * 28f).dp
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            if (slot.isBestHour) barColor.copy(alpha = 0.14f)
                            else Color.Transparent
                        )
                        .border(
                            width = if (slot.isBestHour) 1.dp else 0.dp,
                            color = if (slot.isBestHour) barColor.copy(alpha = 0.55f) else Color.Transparent,
                            shape = RoundedCornerShape(8.dp)
                        )
                        .padding(vertical = 4.dp, horizontal = 1.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = if (slot.hasForecastData) {
                            String.format(AppStrings.locale, "%.0f", slot.score)
                        } else {
                            "—"
                        },
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 8.5.sp,
                            fontWeight = if (slot.isBestHour) FontWeight.Bold else FontWeight.Medium
                        ),
                        color = if (slot.hasForecastData) {
                            barColor.readableOnSurface(ext.isDark)
                        } else {
                            ext.textTertiary.copy(alpha = 0.65f)
                        },
                        maxLines = 1,
                        softWrap = false
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.68f)
                            .height(38.dp),
                        contentAlignment = Alignment.BottomCenter
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(barHeightDp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(
                                    if (!slot.hasForecastData) ext.cardBorder.copy(alpha = 0.35f)
                                    else barColor.copy(alpha = if (slot.isBestHour) 0.92f else 0.65f)
                                )
                        )
                    }
                    // Status icons: Moon glare / Dew risk
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(1.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.height(10.dp)
                    ) {
                        if (slot.isMoonUp) {
                            Icon(
                                imageVector = Icons.Rounded.NightlightRound,
                                contentDescription = tr("Lune levée", "Moon up"),
                                tint = if (ext.isDark) Color(0xFFFDE047) else Color(0xFFB45309),
                                modifier = Modifier.size(8.dp)
                            )
                        }
                        if (slot.isDewRisk) {
                            Icon(
                                imageVector = Icons.Rounded.WaterDrop,
                                contentDescription = tr("Risque de buée", "Dew risk"),
                                tint = Color(0xFF38BDF8),
                                modifier = Modifier.size(8.dp)
                            )
                        }
                    }
                    Text(
                        text = WeatherFormatters.formatLocalizedHour(slot.hourLabel),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 8.5.sp,
                            fontWeight = if (slot.isBestHour) FontWeight.Bold else FontWeight.Normal
                        ),
                        color = when {
                            !slot.hasForecastData -> ext.textTertiary.copy(alpha = 0.7f)
                            slot.isBestHour -> ext.textPrimary
                            else -> ext.textSecondary
                        },
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        // Compact legend
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.NightlightRound,
                    contentDescription = null,
                    tint = if (ext.isDark) Color(0xFFFDE047) else Color(0xFFB45309),
                    modifier = Modifier.size(10.dp)
                )
                Spacer(modifier = Modifier.width(3.dp))
                Text(
                    text = tr("Lune levée", "Moon up"),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp),
                    color = ext.textTertiary
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.WaterDrop,
                    contentDescription = null,
                    tint = Color(0xFF38BDF8),
                    modifier = Modifier.size(10.dp)
                )
                Spacer(modifier = Modifier.width(3.dp))
                Text(
                    text = tr("Buée optique", "Optical dew"),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp),
                    color = ext.textTertiary
                )
            }
        }
    }
}

internal fun planetDotColor(planetName: String): Color = when {
    planetName.contains("Vénus", ignoreCase = true) || planetName.contains("Venus", ignoreCase = true) -> Color(0xFFFEF08A)
    planetName.contains("Mars", ignoreCase = true) -> Color(0xFFFB923C)
    planetName.contains("Jupiter", ignoreCase = true) -> Color(0xFFFDE68A)
    planetName.contains("Saturn", ignoreCase = true) -> Color(0xFFFBBF24)
    else -> Color(0xFF93C5FD)
}

/**
 * Procedural 3D Moon Sphere with realistic crater textures and accurate convex/concave terminator.
 * For Gibbeuse Croissante (> 50% illumination, fraction < 0.5f), the illuminated yellow surface
 * is strongly convex (bulging to the left) so it never looks like a crescent or straight half-moon.
 */
internal fun DrawScope.drawSculptedMoonCached(
    center: Offset,
    radius: Float,
    illumination: Int,
    crescentPath: Path,
    auraBrush: Brush,
    darkBrush: Brush,
    fullLitBrush: Brush,
    phaseLitBrush: Brush,
    newMoonStroke: Stroke
) {
    // Ambient Lunar Aura Glow
    drawCircle(
        brush = auraBrush,
        radius = radius * 1.55f,
        center = center
    )

    // Dark unlit side of the moon (subtle cosmic slate)
    drawCircle(
        brush = darkBrush,
        radius = radius,
        center = center
    )

    when {
        illumination >= 94 -> {
            drawCircle(
                brush = fullLitBrush,
                radius = radius,
                center = center
            )
        }
        illumination <= 6 -> {
            drawCircle(
                color = Color(0xFFE2E8F0).copy(alpha = 0.25f),
                radius = radius,
                center = center,
                style = newMoonStroke
            )
        }
        else -> {
            drawPath(
                path = crescentPath,
                brush = phaseLitBrush
            )
        }
    }

    // Subtle Crater Shadows on the surface
    drawCircle(
        color = Color(0xFF0F172A).copy(alpha = 0.10f),
        radius = radius * 0.18f,
        center = Offset(center.x - radius * 0.22f, center.y - radius * 0.12f)
    )
    drawCircle(
        color = Color(0xFF0F172A).copy(alpha = 0.09f),
        radius = radius * 0.15f,
        center = Offset(center.x + radius * 0.18f, center.y + radius * 0.24f)
    )
    drawCircle(
        color = Color(0xFF0F172A).copy(alpha = 0.08f),
        radius = radius * 0.11f,
        center = Offset(center.x + radius * 0.26f, center.y - radius * 0.20f)
    )
}
