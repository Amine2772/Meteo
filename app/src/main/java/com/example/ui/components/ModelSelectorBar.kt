package com.example.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.WeatherSource
import com.example.ui.theme.LocalExtendedColors
import com.example.ui.theme.WeatherCyan
import com.example.ui.theme.WeatherCyanLight
import com.example.ui.util.bounceClick

private val DarkSegmentSelectedBgTop = Color(0xFF163D5E)
private val DarkSegmentSelectedBgBottom = Color(0xFF0E2942)
private val LightSegmentSelectedBgTop = Color(0xFFE0F2FE)
private val LightSegmentSelectedBgBottom = Color(0xFFBAE6FD)

@Composable
fun ModelSelectorBar(
    currentSource: WeatherSource,
    onSelectSource: (WeatherSource) -> Unit,
    cityName: String = "Méru",
    modifier: Modifier = Modifier
) {
    val ext = LocalExtendedColors.current
    val haptic = LocalHapticFeedback.current
    val dockBg = ext.cardBackground
    val dockBorder = ext.cardBorder
    val idleBorder = ext.divider
    val segTop = if (ext.isDark) DarkSegmentSelectedBgTop else LightSegmentSelectedBgTop
    val segBottom = if (ext.isDark) DarkSegmentSelectedBgBottom else LightSegmentSelectedBgBottom
    val segSelectedBorder = ext.accentCyan.copy(alpha = 0.80f)

    var showExplanationDialog by remember { mutableStateOf(false) }
    val sources = remember { WeatherSource.entries }

    // Smooth sliding spring indicator index read strictly inside onDrawBehind (0 layout passes!)
    val animatedSegmentIndex = animateFloatAsState(
        targetValue = currentSource.ordinal.toFloat(),
        animationSpec = spring(
            dampingRatio = 0.80f,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "model_sliding_pill"
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("model_selector_bar")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(ext.accentCyan.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Radar,
                        contentDescription = null,
                        tint = ext.accentCyan,
                        modifier = Modifier.size(14.dp)
                    )
                }
                Spacer(modifier = Modifier.width(7.dp))
                Text(
                    text = "Modèle Météorologique",
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.5.sp
                    ),
                    color = ext.textPrimary
                )
            }

            IconButton(
                onClick = { showExplanationDialog = true },
                modifier = Modifier
                    .size(44.dp)
                    .testTag("model_info_button")
            ) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(ext.accentCyan.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = "Informations sur les modèles",
                        tint = if (ext.isDark) WeatherCyanLight else ext.accentCyan,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Full-width 3-segment precision glass dock with sliding spring active pill
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .drawWithCache {
                    val dockRadius = CornerRadius(16.dp.toPx(), 16.dp.toPx())
                    val segRadius = CornerRadius(12.dp.toPx(), 12.dp.toPx())
                    val strokeW = 1.dp.toPx()
                    val halfStroke = strokeW / 2f
                    val stroke = Stroke(width = strokeW)
                    val topLeft = Offset(halfStroke, halfStroke)
                    val borderSize = Size(size.width - strokeW, size.height - strokeW)

                    val padPx = 4.dp.toPx()
                    val gapPx = 5.dp.toPx()
                    val count = sources.size.coerceAtLeast(1)
                    val segWidth = ((size.width - 2f * padPx - (count - 1) * gapPx) / count).coerceAtLeast(1f)
                    val segHeight = (size.height - 2f * padPx).coerceAtLeast(1f)
                    val activeBrush = Brush.verticalGradient(
                        colors = listOf(segTop, segBottom),
                        startY = padPx,
                        endY = padPx + segHeight
                    )

                    onDrawBehind {
                        // Outer glass dock
                        drawRoundRect(color = dockBg, cornerRadius = dockRadius)
                        drawRoundRect(
                            color = dockBorder,
                            topLeft = topLeft,
                            size = borderSize,
                            cornerRadius = dockRadius,
                            style = stroke
                        )

                        // Subtle idle slot outlines
                        for (i in 0 until count) {
                            val slotX = padPx + i * (segWidth + gapPx)
                            drawRoundRect(
                                color = idleBorder,
                                topLeft = Offset(slotX + halfStroke, padPx + halfStroke),
                                size = Size(segWidth - strokeW, segHeight - strokeW),
                                cornerRadius = segRadius,
                                style = stroke
                            )
                        }

                        // Sliding luminous active segment pill
                        val slidingX = padPx + animatedSegmentIndex.value * (segWidth + gapPx)
                        drawRoundRect(
                            brush = activeBrush,
                            topLeft = Offset(slidingX, padPx),
                            size = Size(segWidth, segHeight),
                            cornerRadius = segRadius
                        )
                        drawRoundRect(
                            color = segSelectedBorder,
                            topLeft = Offset(slidingX + halfStroke, padPx + halfStroke),
                            size = Size(segWidth - strokeW, segHeight - strokeW),
                            cornerRadius = segRadius,
                            style = stroke
                        )
                    }
                }
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            sources.forEach { source ->
                val isSelected = source == currentSource
                val resolutionSubtitle = when (source) {
                    WeatherSource.AROME_HD -> "Maille 1,3 km"
                    WeatherSource.BEST_MATCH -> "Hybride radar"
                    WeatherSource.ECMWF -> "IFS 9–25 km"
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .bounceClick(pressedScale = 0.96f) {
                            if (source != currentSource) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            onSelectSource(source)
                        }
                        .padding(horizontal = 6.dp, vertical = 8.dp)
                        .testTag("model_chip_${source.name.lowercase()}"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    AutoResizedText(
                        text = source.shortName,
                        maxLines = 1,
                        minFontSize = 10.sp,
                        softWrap = false,
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                            fontSize = 12.5.sp
                        ),
                        color = if (isSelected) ext.textPrimary else ext.textSecondary
                    )
                    Spacer(modifier = Modifier.height(1.dp))
                    AutoResizedText(
                        text = resolutionSubtitle,
                        maxLines = 1,
                        minFontSize = 8.5.sp,
                        softWrap = false,
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                        ),
                        color = if (isSelected) {
                            if (ext.isDark) WeatherCyanLight else ext.accentCyan
                        } else ext.textTertiary
                    )
                }
            }
        }
    }

    if (showExplanationDialog) {
        AlertDialog(
            onDismissRequest = { showExplanationDialog = false },
            title = {
                Text(
                    text = "Modèles Haute Précision ($cityName)",
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp
                    )
                )
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    SourceExplanationCard(
                        title = "AROME HD 1.3 km",
                        badge = "Recommandé (Météo-France)",
                        description = "Modèle haute résolution développé par Météo-France. Sa maille ultra-fine de 1.3 km capture fidèlement le relief et les microclimats locaux, les lignes de grains et les averses."
                    )
                    SourceExplanationCard(
                        title = "Fusion Multi-Sources",
                        badge = "Hybride (Open-Meteo)",
                        description = "Agrège en temps réel les données AROME, ECMWF et radars pour lisser les prévisions et fiabiliser les probabilités horaires de précipitations."
                    )
                    SourceExplanationCard(
                        title = "ECMWF IFS",
                        badge = "Moyenne échéance (Europe)",
                        description = "Le modèle mondial de référence du Centre Européen (maille ~9-25 km), idéal pour la fiabilité des dépressions atlantiques et les tendances à 7 jours."
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { showExplanationDialog = false },
                    modifier = Modifier.testTag("close_model_info_dialog")
                ) {
                    Text("Compris", color = ext.accentCyan, fontWeight = FontWeight.Bold)
                }
            },
            containerColor = ext.dialogBackground,
            shape = RoundedCornerShape(22.dp)
        )
    }
}

@Composable
private fun SourceExplanationCard(
    title: String,
    badge: String,
    description: String
) {
    val ext = LocalExtendedColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(ext.subtleSurface)
            .padding(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .padding(end = 8.dp)
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(WeatherCyan.copy(alpha = 0.2f))
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(
                    text = badge,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = WeatherCyan
                    ),
                    maxLines = 1
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = description,
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 16.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
