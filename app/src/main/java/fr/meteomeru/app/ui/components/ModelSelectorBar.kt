package fr.meteomeru.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoGraph
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Radar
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.meteomeru.app.data.model.ModelConsensusSummary
import fr.meteomeru.app.data.model.WeatherSource
import fr.meteomeru.app.ui.theme.LocalExtendedColors
import fr.meteomeru.app.ui.theme.isExpertTerminology
import fr.meteomeru.app.ui.theme.term
import fr.meteomeru.app.ui.theme.LocalWeatherUnits
import fr.meteomeru.app.ui.theme.WeatherCyanLight
import fr.meteomeru.app.ui.theme.readableOnSurface
import fr.meteomeru.app.ui.util.IosLiquidAlertDialog
import fr.meteomeru.app.ui.util.IosMotion
import fr.meteomeru.app.ui.util.LiquidGlassSegmentedBar
import fr.meteomeru.app.ui.util.WeatherFormatters
import fr.meteomeru.app.ui.util.bounceClick
import fr.meteomeru.app.util.AppStrings
import fr.meteomeru.app.util.tr
import java.util.Locale

@Composable
fun ModelSelectorBar(
    currentSource: WeatherSource,
    onSelectSource: (WeatherSource) -> Unit,
    cityName: String = "Méru",
    modelComparison: ModelConsensusSummary? = null,
    isLoadingComparison: Boolean = false,
    onRequestCompare: () -> Unit = {},
    onInteractionChange: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val ext = LocalExtendedColors.current
    val haptic = LocalHapticFeedback.current
    val dockBg = ext.cardBackground
    val dockBorder = ext.cardBorder

    var showExplanationDialog by remember { mutableStateOf(false) }
    var showComparisonDrawer by remember(cityName) { mutableStateOf(false) }
    val isExpert = isExpertTerminology()
    var isExpanded by rememberSaveable(cityName, isExpert) { mutableStateOf(isExpert) }
    val sources = remember { WeatherSource.entries }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("model_selector_bar")
    ) {
        if (!isExpert) {
            val headerStateDesc = if (isExpanded) {
                tr("Développé", "Expanded")
            } else {
                tr("Réduit", "Collapsed")
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(dockBg)
                    .border(1.dp, dockBorder, RoundedCornerShape(16.dp))
                    .semantics {
                        role = Role.Button
                        stateDescription = headerStateDesc
                    }
                    .bounceClick(pressedScale = 0.98f) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        isExpanded = !isExpanded
                    }
                    .padding(horizontal = 12.dp, vertical = 10.dp)
                    .testTag("model_selector_compact_toggle"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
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
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "${tr("Source auto", "Auto source")} • ${currentSource.localizedShortName()}",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.5.sp
                        ),
                        color = ext.textPrimary,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (modelComparison != null && modelComparison.entries.size >= 2) {
                        Spacer(modifier = Modifier.width(6.dp))
                        val scoreColor = when {
                            modelComparison.consensusScore >= 82 -> Color(0xFF10B981)
                            modelComparison.consensusScore >= 62 -> ext.accentAmber
                            else -> Color(0xFFEF4444)
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(scoreColor.copy(alpha = 0.16f))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "${modelComparison.consensusScore}%",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 9.5.sp
                                ),
                                color = scoreColor.readableOnSurface(ext.isDark)
                            )
                        }
                    }
                }
                Icon(
                    imageVector = if (isExpanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                    contentDescription = if (isExpanded) {
                        tr("Masquer les sources météo", "Hide forecast sources")
                    } else {
                        tr("Choisir la source météo", "Choose forecast source")
                    },
                    tint = ext.textSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        AnimatedVisibility(
            visible = isExpanded,
            enter = IosMotion.AccordionEnter,
            exit = IosMotion.AccordionExit
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = if (isExpert) 0.dp else 8.dp)
            ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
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
                Column(modifier = Modifier.weight(1f, fill = false)) {
                    AutoResizedText(
                        text = term("Source des prévisions", "Forecast Source", "Modèle Météorologique", "Forecast Model"),
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.5.sp
                        ),
                        minFontSize = 11.sp,
                        color = ext.textPrimary,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (modelComparison != null && modelComparison.entries.size >= 2) {
                        val reliabilityColor = when {
                            modelComparison.consensusScore >= 82 -> Color(0xFF10B981)
                            modelComparison.consensusScore >= 62 -> ext.accentAmber
                            else -> Color(0xFFEF4444)
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier
                                .padding(top = 1.dp)
                                .testTag("model_reliability_badge")
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(reliabilityColor)
                            )
                            AutoResizedText(
                                text = modelComparison.localizedConfidenceHeadline(isExpert),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 10.sp
                                ),
                                minFontSize = 9.sp,
                                color = reliabilityColor.readableOnSurface(ext.isDark),
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .heightIn(min = 44.dp)
                        .widthIn(min = 44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .bounceClick(pressedScale = 0.95f) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            val opening = !showComparisonDrawer
                            showComparisonDrawer = opening
                            if (opening && modelComparison == null && !isLoadingComparison) {
                                onRequestCompare()
                            }
                        }
                        .testTag("model_compare_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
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
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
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
                            contentDescription = tr("Informations sur les modèles", "Model information"),
                            tint = if (ext.isDark) WeatherCyanLight else ext.accentCyan,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Full-width 3-segment Apple iOS 26 hold-and-drag Liquid Glass dock
        LiquidGlassSegmentedBar(
            items = sources,
            selectedIndex = currentSource.ordinal,
            onSelect = { idx ->
                val target = sources.getOrNull(idx) ?: return@LiquidGlassSegmentedBar
                onSelectSource(target)
            },
            cornerRadius = 16.dp,
            innerCornerRadius = 12.dp,
            trackPadding = 4.dp,
            itemSpacing = 5.dp,
            itemMinHeight = 44.dp,
            accentColor = ext.accentCyan,
            drawIdleSlotBorders = true,
            onInteractionChange = onInteractionChange,
            itemTestTag = { _, source -> "model_chip_${source.name.lowercase()}" }
        ) { _, source, isHighlighted ->
            val resolutionSubtitle = when (source) {
                WeatherSource.AROME_HD -> tr("Maille 1,3 km", "1.3 km Grid")
                WeatherSource.BEST_MATCH -> tr("Sélection auto", "Auto Select")
                WeatherSource.ECMWF -> "IFS 25 km"
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 8.dp),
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
                        fontWeight = if (isHighlighted) FontWeight.Bold else FontWeight.SemiBold,
                        fontSize = 12.5.sp
                    ),
                    color = if (isHighlighted) ext.textPrimary else ext.textSecondary
                )
                Spacer(modifier = Modifier.height(1.dp))
                AutoResizedText(
                    text = resolutionSubtitle,
                    maxLines = 1,
                    minFontSize = 10.sp,
                    softWrap = false,
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.sp,
                        fontWeight = if (isHighlighted) FontWeight.SemiBold else FontWeight.Normal
                    ),
                    color = if (isHighlighted) {
                        if (ext.isDark) WeatherCyanLight else ext.accentCyan
                    } else ext.textTertiary
                )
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
            confirmButtonWithDismiss = { requestDismiss ->
                TextButton(
                    onClick = requestDismiss,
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
            val isExpert = isExpertTerminology()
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
                    Text(
                        text = comparison.localizedConfidenceHeadline(isExpert),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 10.sp
                        ),
                        color = scoreColor.readableOnSurface(ext.isDark)
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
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

            val stackComparison = LocalDensity.current.fontScale >= 1.3f
            if (stackComparison) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    comparison.entries.forEach { entry ->
                        ModelComparisonEntryCard(
                            entry = entry,
                            isSelected = entry.source == activeSource,
                            onSelectSource = onSelectSource,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    comparison.entries.forEach { entry ->
                        ModelComparisonEntryCard(
                            entry = entry,
                            isSelected = entry.source == activeSource,
                            onSelectSource = onSelectSource,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ModelComparisonEntryCard(
    entry: fr.meteomeru.app.data.model.ModelComparisonEntry,
    isSelected: Boolean,
    onSelectSource: (WeatherSource) -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalExtendedColors.current
    val units = LocalWeatherUnits.current
    val maxStr = WeatherFormatters.formatTemperature(entry.todayMaxTemp, units.temperature, showUnitSymbol = false)
    val minStr = WeatherFormatters.formatTemperature(entry.todayMinTemp, units.temperature, showUnitSymbol = false)
    val rainFinite = entry.todayPrecipMm.isFinite()
    val rainStr = if (rainFinite) "${String.format(AppStrings.locale, "%.1f", entry.todayPrecipMm)} mm" else "--"
    val gustsStr = WeatherFormatters.formatWindSpeed(entry.todayWindGustsMax, units.windSpeed)

    Column(
        modifier = modifier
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
            minFontSize = 8.sp,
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
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            minFontSize = 8.sp,
            color = if (rainFinite && entry.todayPrecipMm >= 0.5) ext.accentCyan else ext.textSecondary,
            maxLines = 1,
            softWrap = false
        )
        AutoResizedText(
            text = tr("Raf. $gustsStr", "Gusts $gustsStr"),
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            minFontSize = 8.sp,
            color = ext.textTertiary,
            maxLines = 1,
            softWrap = false
        )
    }
}
