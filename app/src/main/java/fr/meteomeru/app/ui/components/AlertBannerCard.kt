package fr.meteomeru.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.meteomeru.app.data.model.VigilanceLevel
import fr.meteomeru.app.data.model.WeatherAlert
import fr.meteomeru.app.ui.theme.LocalExtendedColors
import fr.meteomeru.app.ui.theme.LocalWeatherUnits
import fr.meteomeru.app.ui.util.IosMotion
import fr.meteomeru.app.util.isEnglish
import fr.meteomeru.app.util.tr

@Composable
fun AlertBannerCard(
    generalVigilance: VigilanceLevel,
    alerts: List<WeatherAlert>,
    department: String = "Oise (60)",
    cityName: String = "Méru",
    isFrenchLocation: Boolean = true,
    officialVigilance: VigilanceLevel = generalVigilance,
    isOfficialMfCovered: Boolean = isFrenchLocation,
    modifier: Modifier = Modifier
) {
    val alertsKey = remember(cityName, generalVigilance, alerts) {
        "$cityName:${generalVigilance.name}:${alerts.size}:${alerts.joinToString(",") { "${it.phenomenon}:${it.level.name}" }}"
    }
    var isExpanded by rememberSaveable(alertsKey) { mutableStateOf(alerts.isNotEmpty()) }

    val ext = LocalExtendedColors.current
    val cardBg = ext.cardBackground
    val hasAlerts = alerts.isNotEmpty()
    val bannerColor = remember(generalVigilance, ext.isDark) {
        when (generalVigilance) {
            VigilanceLevel.VERT -> if (ext.isDark) Color(0xFF10B981) else Color(0xFF047857)
            VigilanceLevel.JAUNE -> if (ext.isDark) Color(0xFFF59E0B) else Color(0xFFB45309)
            VigilanceLevel.ORANGE -> if (ext.isDark) Color(0xFFF97316) else Color(0xFFC2410C)
            VigilanceLevel.ROUGE -> if (ext.isDark) Color(0xFFEF4444) else Color(0xFFDC2626)
        }
    }

    // Deferred to GPU draw/graphicsLayer phases -> 0 recompositions of AlertBannerCard during expand/collapse
    val arrowRotationState = animateFloatAsState(
        targetValue = if (isExpanded) 180f else 0f,
        animationSpec = IosMotion.SnappyFloatSpring,
        label = "alert_arrow_rotation"
    )
    val borderIntensityState = animateFloatAsState(
        targetValue = if (isExpanded || hasAlerts) 1f else 0.66f,
        animationSpec = IosMotion.FluidFloatSpring,
        label = "alert_border_top_alpha"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .drawWithCache {
                val cr = CornerRadius(22.dp.toPx())
                val sw = 1.dp.toPx()
                val hs = sw / 2f
                val borderTopLeft = Offset(hs, hs)
                val borderSize = Size((size.width - sw).coerceAtLeast(0f), (size.height - sw).coerceAtLeast(0f))
                val borderStroke = Stroke(width = sw)
                val fillBrush = Brush.verticalGradient(
                    colors = listOf(
                        bannerColor.copy(alpha = if (hasAlerts) 0.22f else 0.14f),
                        bannerColor.copy(alpha = if (hasAlerts) 0.08f else 0.03f)
                    )
                )
                val borderBrush = Brush.verticalGradient(
                    colors = listOf(
                        bannerColor.copy(alpha = 0.68f),
                        bannerColor.copy(alpha = if (hasAlerts) 0.28f else 0.22f)
                    )
                )
                onDrawBehind {
                    drawRoundRect(color = cardBg, cornerRadius = cr)
                    drawRoundRect(brush = fillBrush, cornerRadius = cr)
                    drawRoundRect(
                        brush = borderBrush,
                        topLeft = borderTopLeft,
                        size = borderSize,
                        cornerRadius = cr,
                        alpha = borderIntensityState.value,
                        style = borderStroke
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
                                    contentDescription = tr("Statut Vigilance Vert", "Green Warning Status"),
                                    tint = bannerColor,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            AutoResizedText(
                                text = if (isOfficialMfCovered) {
                                    tr("Vigilance $deptBadge • Niveau Vert", "Weather Alert $deptBadge • Green Level")
                                } else {
                                    tr("Suivi météo $deptBadge • Calme", "Weather Monitor $deptBadge • Calm")
                                },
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
                                    text = tr("Calme", "Calm"),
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
                                    contentDescription = if (isExpanded) tr("Réduire", "Collapse") else tr("Détails vigilance", "Warning details"),
                                    tint = bannerColor,
                                    modifier = Modifier
                                        .size(16.dp)
                                        .graphicsLayer { rotationZ = arrowRotationState.value }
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
                                    imageVector = if (hasAlerts || generalVigilance != VigilanceLevel.VERT) Icons.Rounded.WarningAmber else Icons.Rounded.CheckCircle,
                                    contentDescription = tr("Statut Vigilance", "Warning Status"),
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
                                            .weight(1f, fill = false)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(bannerColor.copy(alpha = 0.18f))
                                            .border(1.dp, bannerColor.copy(alpha = 0.38f), RoundedCornerShape(8.dp))
                                            .padding(horizontal = 7.dp, vertical = 2.dp)
                                    ) {
                                        val hasOfficialMfAlert = remember(alerts, officialVigilance) {
                                            officialVigilance != VigilanceLevel.VERT ||
                                                alerts.any { it.sourceLabel.contains("Météo-France", ignoreCase = true) }
                                        }
                                        AutoResizedText(
                                            text = when {
                                                hasOfficialMfAlert -> tr("Vigilance Météo-France • $deptBadge", "Météo-France Warning • $deptBadge")
                                                hasAlerts -> tr("Suivi prévisionnel • $deptBadge", "Forecast Advisory • $deptBadge")
                                                isOfficialMfCovered -> tr("Vigilance Météo-France • $deptBadge", "Météo-France Warning • $deptBadge")
                                                else -> tr("Seuils météo • $deptBadge", "Weather Thresholds • $deptBadge")
                                            },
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
                                    text = when {
                                        alerts.size == 1 -> tr("1 alerte active : ${alerts.first().phenomenon}", "1 active alert: ${alerts.first().phenomenon}")
                                        alerts.size > 1 -> tr("${alerts.size} alertes actives : ${alerts.joinToString(" • ") { it.phenomenon }}", "${alerts.size} active alerts: ${alerts.joinToString(" • ") { it.phenomenon }}")
                                        generalVigilance != VigilanceLevel.VERT -> tr("Vigilance ${generalVigilance.localizedShortColor()} en cours • $cityName", "${generalVigilance.localizedShortColor()} warning in effect • $cityName")
                                        else -> tr("Niveau Vert • Situation calme à $cityName", "Green Level • Calm conditions in $cityName")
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
                                contentDescription = if (isExpanded) tr("Réduire", "Collapse") else tr("Détails alertes", "Alert details"),
                                tint = bannerColor,
                                modifier = Modifier
                                    .size(20.dp)
                                    .graphicsLayer { rotationZ = arrowRotationState.value }
                            )
                        }
                    }
                }

                // Expanded vigilance / alert details with smooth iOS spring physics
                AnimatedVisibility(
                    visible = isExpanded,
                    enter = IosMotion.AccordionEnter,
                    exit = IosMotion.AccordionExit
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
                                    text = when {
                                        officialVigilance != VigilanceLevel.VERT && isOfficialMfCovered ->
                                            tr(
                                                "Vigilance ${officialVigilance.localizedShortColor()} en cours sur le département $deptBadge à $cityName • Détail bulletin temporairement indisponible.",
                                                "${officialVigilance.localizedShortColor()} warning active for $deptBadge ($cityName) • Detailed bulletin temporarily unavailable."
                                            )
                                        generalVigilance != VigilanceLevel.VERT ->
                                            tr(
                                                "Seuils prévisionnels ${generalVigilance.localizedShortColor()} détectés pour $cityName • Consultez le suivi horaire.",
                                                "Forecast threshold alert (${generalVigilance.localizedShortColor()}) detected for $cityName • Check hourly telemetry."
                                            )
                                        isOfficialMfCovered ->
                                            tr(
                                                "Aucune vigilance météorologique particulière en vigueur sur le département $deptBadge. Conditions atmosphériques calmes pour les prochaines 24 heures à $cityName.",
                                                "No active severe weather warning for $deptBadge. Calm conditions expected over the next 24 hours in $cityName."
                                            )
                                        isFrenchLocation ->
                                            tr(
                                                "Aucun phénomène météo intense détecté sur les prochaines 24 heures à $cityName d'après les seuils prévisionnels Open-Meteo. (La vigilance départementale OpenData couvre la France métropolitaine.)",
                                                "No severe weather detected over the next 24 hours in $cityName from Open-Meteo forecast thresholds. (Departmental bulletins cover metropolitan France.)"
                                            )
                                        else ->
                                            tr(
                                                "Aucun phénomène météo intense détecté sur les prochaines 24 heures à $cityName d'après les seuils prévisionnels Open-Meteo. (La vigilance officielle Météo-France couvre uniquement la France.)",
                                                "No severe weather hazard detected over the next 24 hours in $cityName based on Open-Meteo forecast thresholds."
                                            )
                                    },
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontSize = 11.5.sp,
                                        lineHeight = 16.sp
                                    ),
                                    color = ext.textPrimary
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = if (isOfficialMfCovered) {
                                        tr(
                                            "Sources : Vigilance Officielle Météo-France ($deptBadge) & suivi modèle prévisionnel",
                                            "Sources: Official Météo-France Warnings ($deptBadge) & forecast threshold monitor"
                                        )
                                    } else {
                                        tr(
                                            "Source : Analyse locale des seuils prévisionnels Open-Meteo",
                                            "Source: Local Open-Meteo forecast threshold analysis"
                                        )
                                    },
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
    val ext = LocalExtendedColors.current
    val units = LocalWeatherUnits.current
    val isEn = isEnglish()
    val localizedBadge = remember(alert, units, isEn) { alert.localizedMetricBadge(units) }
    val localizedDesc = remember(alert, units, isEn) { alert.localizedDescription(units) }
    val alertColor = remember(alert.level, ext.isDark) {
        when (alert.level) {
            VigilanceLevel.VERT -> if (ext.isDark) Color(0xFF10B981) else Color(0xFF047857)
            VigilanceLevel.JAUNE -> if (ext.isDark) Color(0xFFF59E0B) else Color(0xFFB45309)
            VigilanceLevel.ORANGE -> if (ext.isDark) Color(0xFFF97316) else Color(0xFFC2410C)
            VigilanceLevel.ROUGE -> if (ext.isDark) Color(0xFFEF4444) else Color(0xFFDC2626)
        }
    }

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
                    text = alert.level.localizedShortColor(),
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

        if (!alert.eventName.isNullOrBlank() || localizedBadge.isNotBlank()) {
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
                if (localizedBadge.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .clip(RoundedCornerShape(6.dp))
                            .background(alertColor.copy(alpha = 0.16f))
                            .border(1.dp, alertColor.copy(alpha = 0.38f), RoundedCornerShape(6.dp))
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    ) {
                        AutoResizedText(
                            text = localizedBadge,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 10.5.sp
                            ),
                            minFontSize = 8.5.sp,
                            color = ext.textPrimary,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        val displayDescription = remember(localizedDesc, isEn) {
            val trimmed = localizedDesc.trim()
            val loc = if (isEn) java.util.Locale.US else java.util.Locale.FRANCE
            if (trimmed.isEmpty()) "" else trimmed.replaceFirstChar { ch ->
                if (ch.isLowerCase()) ch.titlecase(loc) else ch.toString()
            }
        }
        Text(
            text = displayDescription,
            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp),
            color = ext.textPrimary
        )

        if (alert.recommendations.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = tr("Consignes de comportement :", "Safety Guidance:"),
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
            text = tr("Source : ${alert.sourceLabel}", "Source: ${alert.sourceLabel}"),
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 9.5.sp,
                fontWeight = FontWeight.Medium
            ),
            color = ext.textTertiary
        )
    }
}
