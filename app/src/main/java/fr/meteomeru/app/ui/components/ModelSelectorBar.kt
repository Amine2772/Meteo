package fr.meteomeru.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoGraph
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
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
import fr.meteomeru.app.data.model.ModelConsensusSummary
import fr.meteomeru.app.data.model.WeatherSource
import fr.meteomeru.app.ui.theme.LocalExtendedColors
import fr.meteomeru.app.ui.theme.LocalWeatherUnits
import fr.meteomeru.app.ui.theme.WeatherCyanLight
import fr.meteomeru.app.ui.theme.readableOnSurface
import fr.meteomeru.app.ui.util.IosLiquidAlertDialog
import fr.meteomeru.app.ui.util.IosMotion
import fr.meteomeru.app.ui.util.WeatherFormatters
import fr.meteomeru.app.ui.util.bounceClick
import fr.meteomeru.app.util.AppStrings
import fr.meteomeru.app.util.tr
import java.util.Locale

private val DarkSegmentSelectedBgTop = Color(0xFF163D5E)
private val DarkSegmentSelectedBgBottom = Color(0xFF0E2942)
private val LightSegmentSelectedBgTop = Color(0xFFE0F2FE)
private val LightSegmentSelectedBgBottom = Color(0xFFBAE6FD)

@Composable
fun ModelSelectorBar(
    currentSource: WeatherSource,
    onSelectSource: (WeatherSource) -> Unit,
    cityName: String = "Méru",
    modelComparison: ModelConsensusSummary? = null,
    isLoadingComparison: Boolean = false,
    onRequestCompare: () -> Unit = {},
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
    var showComparisonDrawer by remember(cityName) { mutableStateOf(false) }
    val sources = remember { WeatherSource.entries }

    // Smooth sliding iOS spring indicator index read strictly inside onDrawBehind (0 layout passes!)
    val animatedSegmentIndex = animateFloatAsState(
        targetValue = currentSource.ordinal.toFloat(),
        animationSpec = IosMotion.LiquidMorphSpring,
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
                    text = tr("Modèle Météorologique", "Forecast Model"),
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.5.sp
                    ),
                    color = ext.textPrimary
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            if (showComparisonDrawer) ext.accentCyan.copy(alpha = 0.22f)
                            else ext.pillBackground
                        )
                        .border(
                            1.dp,
                            if (showComparisonDrawer) ext.accentCyan.copy(alpha = 0.60f) else ext.cardBorder,
                            RoundedCornerShape(10.dp)
                        )
                        .bounceClick(pressedScale = 0.95f) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            val opening = !showComparisonDrawer
                            showComparisonDrawer = opening
                            if (opening && modelComparison == null && !isLoadingComparison) {
                                onRequestCompare()
                            }
                        }
                        .padding(horizontal = 9.dp, vertical = 5.dp)
                        .testTag("model_compare_button")
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.AutoGraph,
                            contentDescription = tr("Comparer les 3 modèles", "Compare all 3 models"),
                            tint = if (showComparisonDrawer) ext.accentCyan else ext.textSecondary,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = tr("Comparer", "Compare"),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.5.sp
                            ),
                            color = if (showComparisonDrawer) ext.accentCyan else ext.textSecondary,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                IconButton(
                    onClick = { showExplanationDialog = true },
                    modifier = Modifier
                        .size(40.dp)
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
                            contentDescription = tr("Informations sur les modèles", "Model information"),
                            tint = if (ext.isDark) WeatherCyanLight else ext.accentCyan,
                            modifier = Modifier.size(16.dp)
                        )
                    }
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

                        // Sliding luminous liquid-stretch active segment pill
                        val curSegPos = animatedSegmentIndex.value
                        val (slidingX, slidingW) = IosMotion.computeLiquidPillLeftAndWidth(
                            currentPos = curSegPos,
                            targetPos = currentSource.ordinal.toFloat(),
                            slotWidth = segWidth,
                            gap = gapPx,
                            pad = padPx,
                            totalWidth = size.width
                        )
                        drawRoundRect(
                            brush = activeBrush,
                            topLeft = Offset(slidingX, padPx),
                            size = Size(slidingW, segHeight),
                            cornerRadius = segRadius
                        )
                        drawRoundRect(
                            color = segSelectedBorder,
                            topLeft = Offset(slidingX + halfStroke, padPx + halfStroke),
                            size = Size((slidingW - strokeW).coerceAtLeast(0f), segHeight - strokeW),
                            cornerRadius = segRadius,
                            style = stroke
                        )
                        drawLine(
                            color = Color.White.copy(alpha = 0.24f),
                            start = Offset(slidingX + 12.dp.toPx(), padPx + strokeW * 1.15f),
                            end = Offset((slidingX + slidingW - 12.dp.toPx()).coerceAtLeast(slidingX + 12.dp.toPx()), padPx + strokeW * 1.15f),
                            strokeWidth = strokeW * 0.8f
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
                    WeatherSource.AROME_HD -> tr("Maille 1,3 km", "1.3 km Grid")
                    WeatherSource.BEST_MATCH -> tr("Sélection auto", "Auto Select")
                    WeatherSource.ECMWF -> "IFS 25 km"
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
                        text = source.localizedShortName(),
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

        // Expandable 3-Model Side-by-Side Comparison & Consensus Drawer
        AnimatedVisibility(
            visible = showComparisonDrawer,
            enter = IosMotion.AccordionEnter,
            exit = IosMotion.AccordionExit
        ) {
            ModelComparisonDrawer(
                comparison = modelComparison,
                isLoading = isLoadingComparison,
                activeSource = currentSource,
                onSelectSource = { src ->
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSelectSource(src)
                },
                onRetry = onRequestCompare,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
            )
        }
    }

    if (showExplanationDialog) {
        IosLiquidAlertDialog(
            onDismissRequest = { showExplanationDialog = false },
            title = {
                Text(
                    text = tr("Modèles Haute Précision ($cityName)", "High-Precision Models ($cityName)"),
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp
                    )
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    SourceExplanationCard(
                        title = "AROME HD / ARPEGE",
                        badge = "France (Météo-France)",
                        description = tr(
                            "Modèle haute résolution Météo-France servi via Open-Meteo : maille fine AROME 1,3 km sur 0–48h relayée par ARPEGE (J+2–J+3), puis Multi-Sources au-delà de J+3 en France métropolitaine. Hors France, bascule automatique sur Open-Meteo Multi-Sources.",
                            "High-resolution Météo-France model via Open-Meteo: fine 1.3 km AROME grid (0–48h) followed by ARPEGE (days 2–3), then Multi-Source beyond day 3 in metropolitan France. Outside France, automatically switches to Open-Meteo Multi-Source."
                        )
                    )
                    SourceExplanationCard(
                        title = tr("Sélection Multi-Sources", "Multi-Source Auto"),
                        badge = tr("Automatique (Open-Meteo)", "Automatic (Open-Meteo)"),
                        description = tr(
                            "Mode best_match d'Open-Meteo : sélectionne automatiquement le modèle numérique le plus adapté selon la zone géographique et l'échéance (AROME, ICON, GFS, ECMWF…).",
                            "Open-Meteo best_match mode: automatically chooses the highest-skill weather model for your region and lead time (AROME, ICON, GFS, ECMWF, NOAA HRRR…)."
                        )
                    )
                    SourceExplanationCard(
                        title = "ECMWF IFS 0.25°",
                        badge = tr("Mondial (25 km)", "Global (25 km)"),
                        description = tr(
                            "Modèle mondial Open Data du Centre Européen (maille 0,25° ≈ 25 km via Open-Meteo), référence pour la trajectoire des dépressions et les tendances à 7 jours.",
                            "European Centre global open-data model (0.25° ≈ 25 km grid via Open-Meteo), benchmark for storm tracks and 7-day synoptic trends."
                        )
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { showExplanationDialog = false },
                    modifier = Modifier.testTag("close_model_info_dialog")
                ) {
                    Text(tr("Compris", "Got it"), color = ext.accentCyan, fontWeight = FontWeight.Bold)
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
                    .background(ext.accentCyan.copy(alpha = 0.18f))
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(
                    text = badge,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = ext.accentCyan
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

@Composable
private fun ModelComparisonDrawer(
    comparison: ModelConsensusSummary?,
    isLoading: Boolean,
    activeSource: WeatherSource,
    onSelectSource: (WeatherSource) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalExtendedColors.current
    val units = LocalWeatherUnits.current

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(ext.cardBackground)
            .border(1.dp, ext.accentCyan.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
            .padding(12.dp)
            .testTag("model_comparison_drawer"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (isLoading && comparison == null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                CircularProgressIndicator(
                    color = ext.accentCyan,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = tr(
                        "Calcul du consensus AROME • Multi-Sources • ECMWF…",
                        "Computing AROME • Multi-Source • ECMWF consensus…"
                    ),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                    color = ext.textSecondary
                )
            }
        } else if (comparison == null || comparison.entries.isEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = tr("Comparaison indisponible hors-ligne", "Model comparison unavailable offline"),
                    style = MaterialTheme.typography.labelSmall,
                    color = ext.textSecondary
                )
                TextButton(onClick = onRetry) {
                    Text(tr("Réessayer", "Retry"), color = ext.accentCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        } else {
            val scoreColor = when {
                comparison.consensusScore >= 82 -> Color(0xFF10B981)
                comparison.consensusScore >= 62 -> ext.accentAmber
                else -> Color(0xFFEF4444)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("Comparateur du jour", "Today's Model Comparison"),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        ),
                        color = ext.textPrimary
                    )
                    val tempSpreadLabel = WeatherFormatters.formatTemperatureDelta(
                        comparison.tempSpreadC,
                        units.temperature,
                        decimals = 1
                    ).removePrefix("+")
                    val rainSpreadFmt = String.format(AppStrings.locale, "%.1f", comparison.rainSpreadMm)
                    Text(
                        text = tr(
                            "Écart : $tempSpreadLabel • Pluie $rainSpreadFmt mm",
                            "Spread: $tempSpreadLabel • Rain $rainSpreadFmt mm"
                        ),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = ext.textSecondary
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(scoreColor.copy(alpha = 0.18f))
                        .border(0.8.dp, scoreColor.copy(alpha = 0.50f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "${comparison.consensusScore}% • ${comparison.localizedConsensusLabel()}",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp
                        ),
                        color = scoreColor.readableOnSurface(ext.isDark),
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                comparison.entries.forEach { entry ->
                    val isSelected = entry.source == activeSource
                    val maxStr = WeatherFormatters.formatTemperature(entry.todayMaxTemp, units.temperature, showUnitSymbol = false)
                    val minStr = WeatherFormatters.formatTemperature(entry.todayMinTemp, units.temperature, showUnitSymbol = false)
                    val rainStr = "${String.format(AppStrings.locale, "%.1f", entry.todayPrecipMm)} mm"
                    val gustsStr = WeatherFormatters.formatWindSpeed(entry.todayWindGustsMax, units.windSpeed)

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (isSelected) ext.accentCyan.copy(alpha = 0.14f) else ext.subtleSurface
                            )
                            .border(
                                width = if (isSelected) 1.2.dp else 0.8.dp,
                                color = if (isSelected) ext.accentCyan else ext.cardBorder,
                                shape = RoundedCornerShape(12.dp)
                            )
                            .bounceClick(pressedScale = 0.96f) { onSelectSource(entry.source) }
                            .padding(horizontal = 6.dp, vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        AutoResizedText(
                            text = entry.source.localizedShortName(),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.5.sp
                            ),
                            minFontSize = 8.5.sp,
                            color = if (isSelected) ext.accentCyan else ext.textPrimary,
                            maxLines = 1,
                            softWrap = false
                        )
                        ModernWeatherIcon(
                            weatherCode = entry.weatherCode,
                            isDay = entry.isDay,
                            size = 22.dp,
                            animated = false
                        )
                        AutoResizedText(
                            text = "$minStr / $maxStr",
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.5.sp
                            ),
                            minFontSize = 8.5.sp,
                            color = ext.textPrimary,
                            maxLines = 1,
                            softWrap = false
                        )
                        AutoResizedText(
                            text = "$rainStr (${entry.todayPrecipProb}%)",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                            minFontSize = 7.5.sp,
                            color = if (entry.todayPrecipMm >= 0.5) ext.accentCyan else ext.textSecondary,
                            maxLines = 1,
                            softWrap = false
                        )
                        AutoResizedText(
                            text = tr("Raf. $gustsStr", "Gusts $gustsStr"),
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                            minFontSize = 7.5.sp,
                            color = ext.textTertiary,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
    }
}
