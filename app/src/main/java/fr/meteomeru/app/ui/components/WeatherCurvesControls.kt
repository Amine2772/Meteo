package fr.meteomeru.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.AutoGraph
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeviceThermostat
import androidx.compose.material.icons.rounded.Opacity
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.meteomeru.app.data.model.HourlyForecast
import fr.meteomeru.app.data.model.HourlyModelEnvelopePoint
import fr.meteomeru.app.data.model.ModelConsensusSummary
import fr.meteomeru.app.data.model.ModelHourlyCurve
import fr.meteomeru.app.ui.theme.LocalExtendedColors
import fr.meteomeru.app.ui.theme.readableOnSurface
import fr.meteomeru.app.ui.theme.term
import fr.meteomeru.app.ui.util.PremiumHaptics
import fr.meteomeru.app.ui.util.WeatherFormatters
import fr.meteomeru.app.util.WeatherUnits
import fr.meteomeru.app.util.tr

internal val CURVES_GRID_FRACTIONS = floatArrayOf(0.0f, 0.5f, 1.0f)
internal val CURVES_HUMIDITY_COLOR = Color(0xFFC084FC)
internal val CURVES_HUMIDITY_COLOR_LIGHT = Color(0xFF7E22CE)
internal val CURVES_RAIN_BAR_COLOR = Color(0xFF60A5FA)
internal val CURVES_HUMIDITY_FILL_COLORS = listOf(
    CURVES_HUMIDITY_COLOR.copy(alpha = 0.25f),
    CURVES_HUMIDITY_COLOR.copy(alpha = 0.02f)
)
internal val CURVES_PRECIP_FILL_COLORS = listOf(
    CURVES_RAIN_BAR_COLOR.copy(alpha = 0.30f),
    CURVES_RAIN_BAR_COLOR.copy(alpha = 0.02f)
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WeatherCurvesLegendBar(
    selectedMode: CurveMode,
    onSelectMode: (CurveMode) -> Unit,
    humidityLabelColor: Color,
    rainLabelColor: Color,
    isLargeFont: Boolean,
    units: WeatherUnits
) {
    val ext = LocalExtendedColors.current
    val view = LocalView.current
    val thermalLegendBrush = remember {
        Brush.horizontalGradient(WeatherCurvesMath.THERMAL_LEGEND_COLORS)
    }
    val legendChips: @Composable () -> Unit = {
        // Repère Température (Dégradé thermique 7 nuances)
        Box(
            modifier = Modifier
                .heightIn(min = 44.dp)
                .clip(RoundedCornerShape(7.dp))
                .semantics {
                    role = Role.Button
                    selected = selectedMode == CurveMode.TEMPERATURE
                }
                .clickable {
                    PremiumHaptics.tick(view)
                    onSelectMode(if (selectedMode == CurveMode.TEMPERATURE) CurveMode.COMBINED else CurveMode.TEMPERATURE)
                },
            contentAlignment = Alignment.Center
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .width(14.dp)
                        .height(3.5.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(thermalLegendBrush)
                )
                Spacer(modifier = Modifier.width(5.dp))
                AutoResizedText(
                    text = tr("Température (${units.temperature.symbol})", "Temperature (${units.temperature.symbol})"),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp
                    ),
                    minFontSize = 8.5.sp,
                    color = ext.accentAmber,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }

        // Repère Humidité (Violet / Lavande pointillé en vue combinée)
        Box(
            modifier = Modifier
                .heightIn(min = 44.dp)
                .clip(RoundedCornerShape(7.dp))
                .semantics {
                    role = Role.Button
                    selected = selectedMode == CurveMode.HUMIDITY
                }
                .clickable {
                    PremiumHaptics.tick(view)
                    onSelectMode(if (selectedMode == CurveMode.HUMIDITY) CurveMode.COMBINED else CurveMode.HUMIDITY)
                },
            contentAlignment = Alignment.Center
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .width(5.dp)
                            .height(3.dp)
                            .clip(RoundedCornerShape(1.5.dp))
                            .background(humidityLabelColor)
                    )
                    Box(
                        modifier = Modifier
                            .width(5.dp)
                            .height(3.dp)
                            .clip(RoundedCornerShape(1.5.dp))
                            .background(humidityLabelColor)
                    )
                }
                Spacer(modifier = Modifier.width(5.dp))
                AutoResizedText(
                    text = tr("Humidité (%)", "Humidity (%)"),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp
                    ),
                    minFontSize = 8.5.sp,
                    color = humidityLabelColor,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }

        // Repère Pluie (Histogramme bleu azur)
        Box(
            modifier = Modifier
                .heightIn(min = 44.dp)
                .clip(RoundedCornerShape(7.dp))
                .semantics {
                    role = Role.Button
                    selected = selectedMode == CurveMode.PRECIPITATION
                }
                .clickable {
                    PremiumHaptics.tick(view)
                    onSelectMode(if (selectedMode == CurveMode.PRECIPITATION) CurveMode.COMBINED else CurveMode.PRECIPITATION)
                },
            contentAlignment = Alignment.Center
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(rainLabelColor)
                )
                Spacer(modifier = Modifier.width(5.dp))
                AutoResizedText(
                    text = tr("Pluie (%)", "Rain (%)"),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp
                    ),
                    minFontSize = 8.5.sp,
                    color = rainLabelColor,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }

    if (isLargeFont) {
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(ext.subtleSurface)
                .border(1.dp, ext.cardBorder, RoundedCornerShape(12.dp))
                .padding(horizontal = 8.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            legendChips()
        }
    } else {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(ext.subtleSurface)
                .border(1.dp, ext.cardBorder, RoundedCornerShape(10.dp))
                .padding(horizontal = 6.dp, vertical = 3.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            legendChips()
        }
    }
}

@Composable
internal fun WeatherCurvesConfidenceBanner(
    modelComparison: ModelConsensusSummary?,
    isLoadingComparison: Boolean,
    showModelOverlay: Boolean,
    onToggleModelOverlay: () -> Unit,
    onRequestCompare: () -> Unit,
    isExpert: Boolean
) {
    val ext = LocalExtendedColors.current
    val view = LocalView.current

    if (modelComparison != null && modelComparison.entries.size >= 2) {
        val scoreColor = when {
            modelComparison.consensusScore >= 82 -> Color(0xFF10B981)
            modelComparison.consensusScore >= 62 -> ext.accentAmber
            else -> Color(0xFFEF4444)
        }
        val readableScoreColor = scoreColor.readableOnSurface(ext.isDark)
        val hasEnvelope = modelComparison.hourlyEnvelope.size >= 2 && modelComparison.modelHourlyCurves.size >= 2
        val headline = modelComparison.localizedConfidenceHeadline(isExpert)
        val toggleLabel = term("Modèles", "Models", "Enveloppe", "Envelope")
        val toggleStateDesc = if (showModelOverlay) {
            tr("Affiché", "Shown")
        } else {
            tr("Masqué", "Hidden")
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(scoreColor.copy(alpha = if (ext.isDark) 0.14f else 0.10f))
                .border(1.dp, scoreColor.copy(alpha = 0.42f), RoundedCornerShape(12.dp))
                .padding(horizontal = 10.dp, vertical = 7.dp)
                .testTag("curves_confidence_banner"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(scoreColor)
                )
                Spacer(modifier = Modifier.width(7.dp))
                Text(
                    text = headline,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp,
                        lineHeight = 14.sp
                    ),
                    color = readableScoreColor,
                    maxLines = 2,
                    modifier = Modifier.testTag("curves_confidence_headline")
                )
            }

            if (hasEnvelope) {
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .heightIn(min = 44.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .semantics {
                            role = Role.Switch
                            stateDescription = toggleStateDesc
                        }
                        .clickable {
                            PremiumHaptics.tick(view)
                            onToggleModelOverlay()
                        }
                        .testTag("curves_models_overlay_toggle"),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(9.dp))
                            .background(
                                if (showModelOverlay) ext.accentCyan.copy(alpha = if (ext.isDark) 0.24f else 0.16f)
                                else ext.subtleSurface
                            )
                            .border(
                                width = 1.dp,
                                color = if (showModelOverlay) ext.accentCyan.copy(alpha = 0.65f) else ext.cardBorder,
                                shape = RoundedCornerShape(9.dp)
                            )
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = toggleLabel,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp
                            ),
                            color = if (showModelOverlay) ext.accentCyan.readableOnSurface(ext.isDark) else ext.textSecondary,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
    } else if (isLoadingComparison) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(ext.subtleSurface)
                .border(1.dp, ext.cardBorder, RoundedCornerShape(12.dp))
                .padding(horizontal = 10.dp, vertical = 7.dp)
                .testTag("curves_compare_loading"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            CircularProgressIndicator(
                color = ext.accentCyan,
                strokeWidth = 2.dp,
                modifier = Modifier.size(13.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = tr("Comparaison des modèles en cours…", "Comparing weather models…"),
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.Medium,
                    fontSize = 11.sp
                ),
                color = ext.textSecondary,
                maxLines = 1
            )
        }
    } else {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp)
                .clip(RoundedCornerShape(12.dp))
                .semantics { role = Role.Button }
                .clickable {
                    PremiumHaptics.tick(view)
                    onRequestCompare()
                }
                .testTag("curves_compare_models_button"),
            contentAlignment = Alignment.Center
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(ext.accentCyan.copy(alpha = if (ext.isDark) 0.12f else 0.08f))
                    .border(1.dp, ext.accentCyan.copy(alpha = 0.36f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoGraph,
                    contentDescription = null,
                    tint = ext.accentCyan.readableOnSurface(ext.isDark),
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = tr("Comparer les modèles", "Compare models"),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp
                    ),
                    color = ext.accentCyan.readableOnSurface(ext.isDark),
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WeatherCurvesModelsLegend(
    curves: List<ModelHourlyCurve>,
    selectedMode: CurveMode
) {
    val ext = LocalExtendedColors.current
    val envelopeTint = if (selectedMode == CurveMode.PRECIPITATION) {
        if (ext.isDark) Color(0xFF38BDF8) else Color(0xFF2563EB)
    } else {
        if (ext.isDark) Color(0xFFFBBF24) else Color(0xFFD97706)
    }
    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(ext.subtleSurface.copy(alpha = 0.85f))
            .border(0.8.dp, ext.cardBorder, RoundedCornerShape(10.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp)
            .testTag("curves_models_legend"),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .width(12.dp)
                    .height(7.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(envelopeTint.copy(alpha = 0.25f))
                    .border(0.8.dp, envelopeTint.copy(alpha = 0.55f), RoundedCornerShape(3.dp))
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = term("Min–max", "Min–max", "Enveloppe min–max", "Min–max envelope"),
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp, fontWeight = FontWeight.Medium),
                color = ext.textSecondary,
                maxLines = 1,
                softWrap = false
            )
        }
        curves.forEach { curve ->
            val color = WeatherCurvesMath.modelCurveColor(curve.source, ext.isDark)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .width(10.dp)
                        .height(2.5.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(color)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = curve.source.localizedShortName(),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = color.readableOnSurface(ext.isDark),
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

@Composable
internal fun WeatherCurvesScrubTooltip(
    item: HourlyForecast,
    isScrubbing: Boolean,
    onResetScrub: () -> Unit,
    humidityLabelColor: Color,
    isEn: Boolean,
    units: WeatherUnits,
    envelopePoint: HourlyModelEnvelopePoint? = null,
    selectedMode: CurveMode = CurveMode.COMBINED
) {
    val ext = LocalExtendedColors.current
    val tooltipBg = if (isScrubbing) ext.accentCyan.copy(alpha = if (ext.isDark) 0.14f else 0.10f) else ext.subtleSurface
    val tooltipBorder = if (isScrubbing) ext.accentCyan.copy(alpha = 0.58f) else ext.cardBorder
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .drawWithCache {
                val cr = CornerRadius(12.dp.toPx())
                val sw = 1.dp.toPx()
                val hs = sw / 2f
                val borderTopLeft = Offset(hs, hs)
                val borderSize = Size(size.width - sw, size.height - sw)
                val borderStroke = Stroke(width = sw)
                onDrawBehind {
                    drawRoundRect(color = tooltipBg, cornerRadius = cr)
                    drawRoundRect(
                        color = tooltipBorder,
                        topLeft = borderTopLeft,
                        size = borderSize,
                        cornerRadius = cr,
                        style = borderStroke
                    )
                }
            }
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .testTag("curves_scrub_tooltip"),
        verticalArrangement = Arrangement.spacedBy(4.dp)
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
                ModernWeatherIcon(
                    weatherCode = item.weatherCode,
                    isDay = item.isDay,
                    size = 20.dp,
                    animated = false
                )
                Spacer(modifier = Modifier.width(6.dp))
                val localizedItemHour = WeatherFormatters.formatLocalizedHour(item.hourLabel)
                Text(
                    text = if (!isScrubbing) tr("Actuel ($localizedItemHour)", "Now ($localizedItemHour)") else localizedItemHour,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.5.sp
                    ),
                    color = if (isScrubbing) ext.accentCyan else ext.textPrimary,
                    maxLines = 1,
                    softWrap = false
                )
                Spacer(modifier = Modifier.width(6.dp))
                AutoResizedText(
                    text = WeatherFormatters.getWeatherDescription(item.weatherCode, item.isDay),
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 10.5.sp),
                    minFontSize = 8.5.sp,
                    color = ext.textSecondary,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.weight(1f)
                )
            }

            if (isScrubbing) {
                Spacer(modifier = Modifier.width(4.dp))
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .semantics { role = Role.Button }
                        .clickable(onClick = onResetScrub)
                        .testTag("curves_scrub_reset_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(ext.cardBackground),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = tr("Revenir à l'heure actuelle", "Reset to current hour"),
                            tint = ext.textSecondary,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }

        val activeTempColor = WeatherCurvesMath.thermalColorForTempC(item.temperature).readableOnSurface(ext.isDark)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.DeviceThermostat,
                    contentDescription = null,
                    tint = activeTempColor,
                    modifier = Modifier.size(13.dp)
                )
                Spacer(modifier = Modifier.width(2.dp))
                Text(
                    text = WeatherFormatters.formatTemperature(item.temperature, units.temperature),
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.5.sp,
                        color = activeTempColor
                    )
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Opacity,
                    contentDescription = null,
                    tint = humidityLabelColor,
                    modifier = Modifier.size(12.dp)
                )
                Spacer(modifier = Modifier.width(2.dp))
                Text(
                    text = "${item.humidity}%",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        color = humidityLabelColor
                    )
                )
            }

            val rainColor = CURVES_RAIN_BAR_COLOR.readableOnSurface(ext.isDark)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.WaterDrop,
                    contentDescription = null,
                    tint = rainColor,
                    modifier = Modifier.size(12.dp)
                )
                Spacer(modifier = Modifier.width(2.dp))
                val rainLabel = WeatherCurvesMath.formatRainLabel(
                    probability = item.precipitationProbability,
                    amountMm = item.precipitationAmount,
                    isEn = isEn
                )
                Text(
                    text = rainLabel,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        color = rainColor
                    ),
                    maxLines = 1,
                    softWrap = false
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Air,
                    contentDescription = null,
                    tint = ext.accentCyan,
                    modifier = Modifier.size(12.dp)
                )
                Spacer(modifier = Modifier.width(2.dp))
                Text(
                    text = WeatherFormatters.formatWindSpeed(item.windSpeed, units.windSpeed),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        color = ext.accentCyan
                    ),
                    maxLines = 1,
                    softWrap = false
                )
            }
        }

        if (envelopePoint != null && selectedMode != CurveMode.HUMIDITY) {
            val minTempStr = WeatherFormatters.formatTemperature(envelopePoint.minTemp, units.temperature)
            val maxTempStr = WeatherFormatters.formatTemperature(envelopePoint.maxTemp, units.temperature)
            val rainRangeStr = WeatherCurvesMath.formatEnvelopePrecipRange(envelopePoint, isEn)
            val rangeLine = when (selectedMode) {
                CurveMode.PRECIPITATION -> tr(
                    "Fourchette modèles : Pluie $rainRangeStr",
                    "Model range: Rain $rainRangeStr"
                )
                CurveMode.TEMPERATURE -> tr(
                    "Fourchette modèles : $minTempStr–$maxTempStr",
                    "Model range: $minTempStr–$maxTempStr"
                )
                else -> tr(
                    "Modèles : $minTempStr–$maxTempStr • Pluie $rainRangeStr",
                    "Models: $minTempStr–$maxTempStr • Rain $rainRangeStr"
                )
            }
            Text(
                text = rangeLine,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.Medium,
                    fontSize = 10.sp
                ),
                color = ext.textSecondary,
                maxLines = 1,
                modifier = Modifier.testTag("curves_scrub_envelope_row")
            )
        }
    }
}

@Composable
internal fun WeatherCurvesFooterSummary(
    minTemp: Double,
    maxTemp: Double,
    minHumidity: Int,
    maxHumidity: Int,
    maxPrecipProb: Int,
    humidityLabelColor: Color,
    units: WeatherUnits
) {
    val ext = LocalExtendedColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(ext.subtleSurface)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceAround
    ) {
        MetricHighlight(
            label = tr("Températures", "Temperatures"),
            value = tr(
                "${WeatherFormatters.formatTemperature(minTemp, units.temperature, showUnitSymbol = false)} à ${WeatherFormatters.formatTemperature(maxTemp, units.temperature, showUnitSymbol = true)}",
                "${WeatherFormatters.formatTemperature(minTemp, units.temperature, showUnitSymbol = false)} to ${WeatherFormatters.formatTemperature(maxTemp, units.temperature, showUnitSymbol = true)}"
            ),
            accent = ext.accentAmber
        )
        Box(modifier = Modifier.width(1.dp).height(24.dp).background(ext.divider))
        MetricHighlight(
            label = tr("Humidité", "Humidity"),
            value = "$minHumidity% - $maxHumidity%",
            accent = humidityLabelColor
        )
        Box(modifier = Modifier.width(1.dp).height(24.dp).background(ext.divider))
        MetricHighlight(
            label = tr("Risque pluie max", "Peak rain chance"),
            value = "$maxPrecipProb%",
            accent = CURVES_RAIN_BAR_COLOR.readableOnSurface(ext.isDark)
        )
    }
}

@Composable
private fun MetricHighlight(
    label: String,
    value: String,
    accent: Color
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            softWrap = false
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            color = accent,
            maxLines = 1,
            softWrap = false
        )
    }
}
