package fr.meteomeru.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.meteomeru.app.ui.theme.LocalExtendedColors
import fr.meteomeru.app.ui.theme.WeatherAmber
import fr.meteomeru.app.ui.theme.readableOnSurface
import fr.meteomeru.app.ui.util.WeatherFormatters
import fr.meteomeru.app.util.AppStrings
import fr.meteomeru.app.util.tr
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
internal fun AstroVerdictTile(
    icon: ImageVector? = null,
    verdict: NightTargetVerdict,
    modifier: Modifier = Modifier,
    leadingIcon: (@Composable () -> Unit)? = null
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
                if (leadingIcon != null) {
                    leadingIcon()
                } else if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = verdict.color.readableOnSurface(ext.isDark),
                        modifier = Modifier.size(14.dp)
                    )
                }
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
    icon: ImageVector? = null,
    iconTint: Color,
    label: String,
    value: String,
    subValue: String? = null,
    valueColor: Color? = null,
    leadingIcon: (@Composable () -> Unit)? = null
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
            if (leadingIcon != null) {
                leadingIcon()
            } else if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = iconTint,
                    modifier = Modifier.size(15.dp)
                )
            }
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
 * Compact dynamic hourly night timeline combining low/mid/high cloud opacity,
 * Moon presence, and optical dew risk to pinpoint the single best viewing window.
 */
@Composable
internal fun AstroPrimeWindowTimelineCard(
    timeline: RealNightTimeline,
    modifier: Modifier = Modifier,
    northernHemisphere: Boolean = true
) {
    val scores = timeline.primeWindowScores
    if (scores.isEmpty()) return

    val ext = LocalExtendedColors.current
    val windowRange = "${scores.first().hourLabel} → ${scores.last().hourLabel}"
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
                    text = tr("Créneau idéal ($windowRange)", "Best Window ($windowRange)"),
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

        val needsHorizontalScroll = scores.size > 10
        val timelineScrollState = rememberScrollState()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (needsHorizontalScroll) Modifier.horizontalScroll(timelineScrollState) else Modifier),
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
                        .then(if (needsHorizontalScroll) Modifier.width(34.dp) else Modifier.weight(1f))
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
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.height(10.dp)
                    ) {
                        if (slot.isMoonUp) {
                            MiniSculptedMoonBadge(
                                size = 9.dp,
                                phaseFraction = 0.24f,
                                northernHemisphere = northernHemisphere,
                                contentDescription = tr("Lune levée", "Moon up")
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
                        text = if (AppStrings.isEn) {
                            WeatherFormatters.formatLocalizedHour(slot.hourLabel).removeSuffix(":00")
                        } else {
                            WeatherFormatters.formatLocalizedHour(slot.hourLabel)
                        },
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
                MiniSculptedMoonBadge(
                    size = 11.dp,
                    phaseFraction = 0.24f,
                    northernHemisphere = northernHemisphere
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
 * Photorealistic miniature 3D silver-pearl Moon phase badge replacing flat Material crescent icons.
 * Caches all [Brush] and [Path] objects inside [drawWithCache] for zero per-frame allocations.
 */
@Composable
internal fun MiniSculptedMoonBadge(
    size: Dp = 20.dp,
    phaseFraction: Float = 0.25f,
    illuminationPercent: Int? = null,
    northernHemisphere: Boolean = true,
    contentDescription: String? = null,
    modifier: Modifier = Modifier
) {
    val discPath = remember { Path() }
    val crescentPath = remember { Path() }
    val semanticModifier = if (contentDescription != null) {
        val desc = contentDescription
        Modifier.semantics { this.contentDescription = desc }
    } else {
        Modifier
    }
    val resolvedIllumination = illuminationPercent ?: run {
        val f = phaseFraction.coerceIn(0f, 1f)
        (((1f - cos(2f * PI.toFloat() * f)) * 0.5f) * 100f).toInt().coerceIn(0, 100)
    }

    Box(
        modifier = modifier
            .then(semanticModifier)
            .size(size)
            .drawWithCache {
                val center = Offset(this.size.width * 0.5f, this.size.height * 0.5f)
                val radius = this.size.minDimension * 0.39f
                val fraction = phaseFraction.coerceIn(0f, 1f)

                discPath.rewind()
                discPath.addOval(
                    Rect(
                        left = center.x - radius,
                        top = center.y - radius,
                        right = center.x + radius,
                        bottom = center.y + radius
                    )
                )

                val auraBrush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFFA5B4FC).copy(alpha = 0.38f),
                        Color(0xFF6366F1).copy(alpha = 0.12f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = radius * 1.48f
                )
                val darkBrush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF334155),
                        Color(0xFF1E293B),
                        Color(0xFF0F172A)
                    ),
                    center = Offset(center.x - radius * 0.15f, center.y - radius * 0.15f),
                    radius = radius * 1.15f
                )
                val litColors = listOf(
                    Color(0xFFF8FAFC),
                    Color(0xFFE2E8F0),
                    Color(0xFFCBD5E1),
                    Color(0xFF94A3B8)
                )
                val fullLitBrush = Brush.radialGradient(
                    colors = litColors,
                    center = Offset(center.x - radius * 0.22f, center.y - radius * 0.22f),
                    radius = radius * 1.35f
                )
                val hemisphereSign = if (northernHemisphere) 1f else -1f
                val phaseLitBrush = Brush.radialGradient(
                    colors = litColors,
                    center = Offset(
                        center.x + (if (fraction <= 0.5f) radius * 0.15f else -radius * 0.15f) * hemisphereSign,
                        center.y - radius * 0.18f
                    ),
                    radius = radius * 1.45f
                )
                val limbDarkeningBrush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.0f to Color.Transparent,
                        0.68f to Color.Transparent,
                        1.0f to Color(0xFF0F172A).copy(alpha = 0.36f)
                    ),
                    center = center,
                    radius = radius
                )
                val newMoonStroke = Stroke(width = (radius * 0.14f).coerceAtLeast(1f))
                val rimStroke = Stroke(width = (radius * 0.03f).coerceAtLeast(0.75f))
                val craterStroke = Stroke(width = (radius * 0.025f).coerceAtLeast(0.6f))

                if (resolvedIllumination in 7..93) {
                    val isWaxing = fraction <= 0.5f
                    val steps = 20
                    val terminatorFactor = ((resolvedIllumination - 50f) / 50f).coerceIn(-1f, 1f)
                    val limbSign = (if (isWaxing) 1f else -1f) * hemisphereSign

                    crescentPath.rewind()
                    for (i in 0..steps) {
                        val theta = (i.toFloat() / steps) * PI.toFloat()
                        val x = center.x + limbSign * radius * sin(theta)
                        val y = center.y - radius * cos(theta)
                        if (i == 0) crescentPath.moveTo(x, y) else crescentPath.lineTo(x, y)
                    }
                    for (i in steps downTo 0) {
                        val theta = (i.toFloat() / steps) * PI.toFloat()
                        val x = center.x - limbSign * terminatorFactor * radius * sin(theta)
                        val y = center.y - radius * cos(theta)
                        crescentPath.lineTo(x, y)
                    }
                    crescentPath.close()
                }

                onDrawBehind {
                    drawSculptedMoonCached(
                        center = center,
                        radius = radius,
                        illumination = resolvedIllumination,
                        crescentPath = crescentPath,
                        auraBrush = auraBrush,
                        darkBrush = darkBrush,
                        fullLitBrush = fullLitBrush,
                        phaseLitBrush = phaseLitBrush,
                        newMoonStroke = newMoonStroke,
                        discPath = discPath,
                        limbDarkeningBrush = limbDarkeningBrush,
                        rimStroke = rimStroke,
                        craterStroke = craterStroke
                    )
                }
            }
    )
}

/**
 * Photorealistic procedural 3D silver-pearl Moon sphere with cool lunar earthshine,
 * multi-tone lunar maria (Oceanus Procellarum, Mare Imbrium, Serenitatis, Tranquillitatis,
 * Crisium), subtle rim-lit craters, spherical 3D limb darkening, and accurate phase terminator.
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
    newMoonStroke: Stroke,
    discPath: Path? = null,
    limbDarkeningBrush: Brush? = null,
    rimStroke: Stroke? = null,
    craterStroke: Stroke? = null
) {
    // 1. Soft lunar atmospheric aura glow
    drawCircle(
        brush = auraBrush,
        radius = radius * 1.55f,
        center = center
    )

    val drawMoonBody: DrawScope.() -> Unit = {
        // 2. Dark unlit side with cool lunar earthshine
        drawCircle(
            brush = darkBrush,
            radius = radius,
            center = center
        )

        // 3. Illuminated silver-pearl face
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
                    color = Color(0xFFE2E8F0).copy(alpha = 0.28f),
                    radius = radius * 0.96f,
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

        // 4. Multi-tone near-side lunar maria (subtle slate-blue basaltic basins)
        val mareDark = Color(0xFF475569).copy(alpha = 0.16f)
        val mareMid = Color(0xFF64748B).copy(alpha = 0.12f)
        val mareSoft = Color(0xFF334155).copy(alpha = 0.10f)

        // Oceanus Procellarum (broad western dark plain)
        drawOval(
            color = mareDark,
            topLeft = Offset(center.x - radius * 0.78f, center.y - radius * 0.42f),
            size = Size(radius * 0.62f, radius * 0.80f)
        )
        // Mare Imbrium (upper-left prominent basin)
        drawCircle(
            color = mareDark,
            radius = radius * 0.26f,
            center = Offset(center.x - radius * 0.26f, center.y - radius * 0.26f)
        )
        // Mare Serenitatis (upper-right rounded basin)
        drawCircle(
            color = mareMid,
            radius = radius * 0.19f,
            center = Offset(center.x + radius * 0.18f, center.y - radius * 0.22f)
        )
        // Mare Tranquillitatis (mid-right basin)
        drawOval(
            color = mareDark,
            topLeft = Offset(center.x + radius * 0.08f, center.y - radius * 0.08f),
            size = Size(radius * 0.42f, radius * 0.30f)
        )
        // Mare Crisium (far-right oval basin)
        drawOval(
            color = mareMid,
            topLeft = Offset(center.x + radius * 0.50f, center.y - radius * 0.20f),
            size = Size(radius * 0.22f, radius * 0.28f)
        )
        // Mare Nubium & Humorum (southern lower-left basin)
        drawCircle(
            color = mareSoft,
            radius = radius * 0.22f,
            center = Offset(center.x - radius * 0.22f, center.y + radius * 0.32f)
        )

        // 5. Subtle rim-lit craters (only drawn when moon is large enough to resolve detail)
        if (radius >= 14f) {
            val craterShadow = Color(0xFF0F172A).copy(alpha = 0.14f)
            val craterRimLight = Color(0xFFF8FAFC).copy(alpha = 0.30f)
            val resolvedCraterStroke = craterStroke ?: Stroke(width = (radius * 0.025f).coerceAtLeast(0.6f))

            // Tycho-style bright southern crater
            val tychoCenter = Offset(center.x - radius * 0.08f, center.y + radius * 0.58f)
            val tychoR = radius * 0.075f
            drawCircle(color = craterShadow, radius = tychoR, center = tychoCenter)
            drawCircle(
                color = craterRimLight,
                radius = tychoR * 1.15f,
                center = Offset(tychoCenter.x + tychoR * 0.18f, tychoCenter.y - tychoR * 0.12f),
                style = resolvedCraterStroke
            )

            // Copernicus-style crater
            val copernicusCenter = Offset(center.x - radius * 0.28f, center.y + radius * 0.06f)
            val copernicusR = radius * 0.095f
            drawCircle(color = craterShadow, radius = copernicusR, center = copernicusCenter)
            drawCircle(
                color = craterRimLight,
                radius = copernicusR * 1.05f,
                center = Offset(copernicusCenter.x + copernicusR * 0.16f, copernicusCenter.y - copernicusR * 0.16f),
                style = resolvedCraterStroke
            )

            // Small highland craters
            val small1 = Offset(center.x + radius * 0.24f, center.y + radius * 0.34f)
            drawCircle(color = craterShadow, radius = radius * 0.06f, center = small1)
            drawCircle(
                color = craterRimLight,
                radius = radius * 0.065f,
                center = Offset(small1.x + radius * 0.01f, small1.y - radius * 0.01f),
                style = resolvedCraterStroke
            )
            val small2 = Offset(center.x + radius * 0.32f, center.y - radius * 0.38f)
            drawCircle(color = craterShadow, radius = radius * 0.048f, center = small2)
        }

        // 6. Spherical 3D limb darkening gradient
        if (limbDarkeningBrush != null) {
            drawCircle(
                brush = limbDarkeningBrush,
                radius = radius,
                center = center
            )
        }

        // 7. Crisp subtle silver glass rim highlight
        val resolvedRimStroke = rimStroke ?: Stroke(width = (radius * 0.03f).coerceAtLeast(0.75f))
        drawCircle(
            color = Color(0xFFF8FAFC).copy(alpha = 0.22f),
            radius = radius - 0.5f,
            center = center,
            style = resolvedRimStroke
        )
    }

    if (discPath != null) {
        clipPath(discPath) {
            drawMoonBody()
        }
    } else {
        drawMoonBody()
    }
}
