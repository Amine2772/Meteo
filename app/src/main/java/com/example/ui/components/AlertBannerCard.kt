package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Cyclone
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.VigilanceLevel
import com.example.data.model.WeatherAlert
import com.example.ui.theme.LocalExtendedColors

@Composable
fun AlertBannerCard(
    generalVigilance: VigilanceLevel,
    alerts: List<WeatherAlert>,
    department: String = "Oise (60)",
    cityName: String = "Méru",
    modifier: Modifier = Modifier
) {
    val alertsKey = remember(cityName, alerts) {
        "$cityName:${alerts.size}:${alerts.joinToString(",") { it.phenomenon }}"
    }
    var isExpanded by rememberSaveable(alertsKey) { mutableStateOf(alerts.isNotEmpty()) }

    val hasAlerts = alerts.isNotEmpty()
    val bannerColor = remember(generalVigilance) {
        when (generalVigilance) {
            VigilanceLevel.VERT -> Color(0xFF10B981)
            VigilanceLevel.JAUNE -> Color(0xFFF59E0B)
            VigilanceLevel.ORANGE -> Color(0xFFF97316)
            VigilanceLevel.ROUGE -> Color(0xFFEF4444)
        }
    }

    val arrowRotation by animateFloatAsState(
        targetValue = if (isExpanded) 180f else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "alert_arrow_rotation"
    )
    val animatedBorderTopAlpha by animateFloatAsState(
        targetValue = if (isExpanded || hasAlerts) 0.68f else 0.45f,
        animationSpec = tween(250),
        label = "alert_border_top_alpha"
    )

    val ext = LocalExtendedColors.current
    val cardBg = ext.cardBackground

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .drawWithCache {
                val cr = CornerRadius(22.dp.toPx())
                val sw = 1.dp.toPx()
                val hs = sw / 2f
                val fillBrush = Brush.verticalGradient(
                    colors = listOf(
                        bannerColor.copy(alpha = if (hasAlerts) 0.22f else 0.14f),
                        bannerColor.copy(alpha = if (hasAlerts) 0.08f else 0.03f)
                    )
                )
                val borderBrush = Brush.verticalGradient(
                    colors = listOf(
                        bannerColor.copy(alpha = animatedBorderTopAlpha),
                        bannerColor.copy(alpha = if (hasAlerts) 0.28f else 0.16f)
                    )
                )
                onDrawBehind {
                    drawRoundRect(color = cardBg, cornerRadius = cr)
                    drawRoundRect(brush = fillBrush, cornerRadius = cr)
                    drawRoundRect(
                        brush = borderBrush,
                        topLeft = Offset(hs, hs),
                        size = Size(size.width - sw, size.height - sw),
                        cornerRadius = cr,
                        style = Stroke(width = sw)
                    )
                }
            }
            .clickable {
                isExpanded = !isExpanded
            }
            .testTag("alert_banner_card")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = if (hasAlerts) 13.dp else 9.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                val deptBadge = department.ifBlank { cityName }
                if (!hasAlerts && generalVigilance == VigilanceLevel.VERT) {
                    // Compact single-line banner when Level Green (RAS) with animated chevron arrow to unfold details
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
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(bannerColor.copy(alpha = 0.22f))
                                    .border(1.dp, bannerColor.copy(alpha = 0.48f), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = "Statut Vigilance Vert",
                                    tint = bannerColor,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            AutoResizedText(
                                text = "Vigilance $deptBadge • Niveau Vert",
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.5.sp
                                ),
                                minFontSize = 9.5.sp,
                                color = ext.textPrimary,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(bannerColor.copy(alpha = 0.16f))
                                    .border(1.dp, bannerColor.copy(alpha = 0.35f), RoundedCornerShape(8.dp))
                                    .padding(horizontal = 8.dp, vertical = 3.dp)
                            ) {
                                Text(
                                    text = "Calme",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 10.sp
                                    ),
                                    color = bannerColor,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isExpanded) bannerColor.copy(alpha = 0.24f)
                                        else bannerColor.copy(alpha = 0.14f)
                                    )
                                    .border(1.dp, bannerColor.copy(alpha = 0.38f), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ExpandMore,
                                    contentDescription = if (isExpanded) "Réduire" else "Détails vigilance",
                                    tint = bannerColor,
                                    modifier = Modifier
                                        .size(16.dp)
                                        .graphicsLayer { rotationZ = arrowRotation }
                                )
                            }
                        }
                    }
                } else {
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
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(bannerColor.copy(alpha = 0.22f))
                                    .border(1.dp, bannerColor.copy(alpha = 0.48f), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (hasAlerts) Icons.Rounded.WarningAmber else Icons.Rounded.CheckCircle,
                                    contentDescription = "Statut Vigilance",
                                    tint = bannerColor,
                                    modifier = Modifier.size(20.dp)
                                )
                            }

                            Spacer(modifier = Modifier.width(12.dp))

                            val activeEventName = remember(alerts) {
                                alerts.firstNotNullOfOrNull { it.eventName?.takeIf { name -> name.isNotBlank() } }
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(bannerColor.copy(alpha = 0.18f))
                                            .border(1.dp, bannerColor.copy(alpha = 0.38f), RoundedCornerShape(8.dp))
                                            .padding(horizontal = 7.dp, vertical = 2.dp)
                                    ) {
                                        AutoResizedText(
                                            text = "Météo-France • $deptBadge",
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                letterSpacing = 0.2.sp,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 10.5.sp
                                            ),
                                            minFontSize = 8.5.sp,
                                            color = bannerColor,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }

                                    if (activeEventName != null) {
                                        val stormTextColor = if (ext.isDark) Color(0xFFFECACA) else Color(0xFFB91C1C)
                                        Row(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(Color(0xFFEF4444).copy(alpha = 0.22f))
                                                .border(1.dp, Color(0xFFF87171).copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                                                .padding(horizontal = 7.dp, vertical = 2.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Cyclone,
                                                contentDescription = null,
                                                tint = stormTextColor,
                                                modifier = Modifier.size(12.dp)
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = activeEventName,
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontWeight = FontWeight.ExtraBold,
                                                    fontSize = 10.sp
                                                ),
                                                color = stormTextColor,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                softWrap = false
                                            )
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                AutoResizedText(
                                    text = if (hasAlerts) {
                                        "${alerts.size} alerte(s) active(s) : ${alerts.joinToString { it.phenomenon }}"
                                    } else {
                                        "Niveau Vert • Situation calme à $cityName"
                                    },
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.5.sp
                                    ),
                                    minFontSize = 11.sp,
                                    color = ext.textPrimary,
                                    maxLines = 2,
                                    softWrap = true
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(bannerColor.copy(alpha = if (isExpanded) 0.26f else 0.18f))
                                .border(1.dp, bannerColor.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                                .padding(4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ExpandMore,
                                contentDescription = if (isExpanded) "Réduire" else "Détails alertes",
                                tint = bannerColor,
                                modifier = Modifier
                                    .size(20.dp)
                                    .graphicsLayer { rotationZ = arrowRotation }
                            )
                        }
                    }
                }

                // Expanded vigilance / alert details with spring + scale + fade animation
                AnimatedVisibility(
                    visible = isExpanded,
                    enter = fadeIn(animationSpec = tween(250)) +
                            expandVertically(
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioLowBouncy,
                                    stiffness = Spring.StiffnessMediumLow
                                ),
                                expandFrom = Alignment.Top
                            ) +
                            scaleIn(
                                initialScale = 0.95f,
                                transformOrigin = TransformOrigin(0.5f, 0f),
                                animationSpec = spring(
                                    dampingRatio = Spring.DampingRatioLowBouncy,
                                    stiffness = Spring.StiffnessMediumLow
                                )
                            ),
                    exit = fadeOut(animationSpec = tween(180)) +
                           shrinkVertically(
                               animationSpec = tween(220),
                               shrinkTowards = Alignment.Top
                           ) +
                           scaleOut(
                               targetScale = 0.95f,
                               transformOrigin = TransformOrigin(0.5f, 0f),
                               animationSpec = tween(180)
                           )
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp)
                    ) {
                        if (hasAlerts) {
                            alerts.forEachIndexed { index, alert ->
                                if (index > 0) {
                                    Spacer(modifier = Modifier.height(10.dp))
                                }
                                AlertDetailItem(alert = alert)
                            }
                        } else {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (ext.isDark) Color(0xD9081220) else ext.cardElevated)
                                    .border(1.dp, bannerColor.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                                    .padding(11.dp)
                            ) {
                                Text(
                                    text = "Aucune vigilance météorologique particulière en vigueur sur le département $deptBadge. Conditions atmosphériques calmes pour les prochaines 24 heures à $cityName.",
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontSize = 11.5.sp,
                                        lineHeight = 16.sp
                                    ),
                                    color = ext.textPrimary
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "Source officielle : Vigilance Météo-France ($deptBadge) & AROME HD 1.3 km",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = bannerColor.copy(alpha = 0.9f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AlertDetailItem(alert: WeatherAlert) {
    val alertColor = alert.level.color
    val ext = LocalExtendedColors.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (ext.isDark) Color(0xE6081220) else ext.cardElevated)
            .border(1.dp, alertColor.copy(alpha = 0.40f), RoundedCornerShape(14.dp))
            .padding(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(alertColor.copy(alpha = 0.25f))
                    .border(1.dp, alertColor.copy(alpha = 0.50f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            ) {
                Text(
                    text = alert.level.label,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = alertColor,
                    maxLines = 1,
                    softWrap = false
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            AutoResizedText(
                text = alert.phenomenon,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                minFontSize = 11.sp,
                color = ext.textPrimary,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = alert.timeSpan,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                color = ext.textSecondary,
                maxLines = 1,
                softWrap = false
            )
        }

        if (!alert.eventName.isNullOrBlank() || !alert.metricBadge.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(7.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (!alert.eventName.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFFEF4444).copy(alpha = 0.20f))
                            .border(1.dp, Color(0xFFF87171).copy(alpha = 0.50f), RoundedCornerShape(6.dp))
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "🌪️ ${alert.eventName}",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.5.sp
                            ),
                            color = if (ext.isDark) Color(0xFFFECACA) else Color(0xFFB91C1C),
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
                if (!alert.metricBadge.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(alertColor.copy(alpha = 0.16f))
                            .border(1.dp, alertColor.copy(alpha = 0.38f), RoundedCornerShape(6.dp))
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = alert.metricBadge,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 10.5.sp
                            ),
                            color = ext.textPrimary,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = alert.description,
            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
            color = ext.textPrimary
        )

        if (alert.recommendations.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Consignes de comportement Météo-France :",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = alertColor
            )
            alert.recommendations.forEach { recommendation ->
                Text(
                    text = "• $recommendation",
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp, lineHeight = 16.sp),
                    color = ext.textSecondary,
                    modifier = Modifier.padding(top = 2.dp, start = 4.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Source : ${alert.sourceLabel}",
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 9.5.sp,
                fontWeight = FontWeight.Medium
            ),
            color = ext.textTertiary
        )
    }
}
