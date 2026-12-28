package fr.meteomeru.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.OpenInFull
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.data.model.DailyForecast
import fr.meteomeru.app.data.model.HourlyForecast
import androidx.compose.ui.graphics.graphicsLayer
import fr.meteomeru.app.ui.theme.LocalExtendedColors
import fr.meteomeru.app.ui.theme.LocalWeatherUnits
import fr.meteomeru.app.ui.theme.readableOnSurface
import fr.meteomeru.app.ui.util.IosMotion
import fr.meteomeru.app.ui.util.WeatherFormatters
import fr.meteomeru.app.ui.util.liquidGlassCard
import fr.meteomeru.app.util.AppStrings
import fr.meteomeru.app.util.isEnglish
import fr.meteomeru.app.util.tr
import java.util.Locale

private val DailyBarGradientColors = listOf(Color(0xFF38BDF8), Color(0xFFF59E0B))

private fun formatShortModelBadge(modelName: String): String {
    return when {
        modelName.startsWith("AROME HD", ignoreCase = true) -> "AROME HD"
        modelName.startsWith("ARPEGE", ignoreCase = true) -> "ARPEGE"
        modelName.startsWith("ECMWF", ignoreCase = true) -> "ECMWF"
        modelName.startsWith("Multi-Sources", ignoreCase = true) ||
            modelName.startsWith("Best Match", ignoreCase = true) -> AppStrings.tr("Multi-Sources", "Best Match")
        else -> modelName.substringBefore(" ")
    }
}

@Composable
fun DailyForecastSection(
    daily: List<DailyForecast>,
    cityName: String = "Méru",
    modifier: Modifier = Modifier,
    city: CityLocation? = null,
    timezoneId: String = "Europe/Paris",
    onPreviewDayIn3D: ((DailyForecast, Int) -> Unit)? = null
) {
    val dailyItems = remember(daily) {
        if (daily.size <= 7) daily else daily.take(7)
    }

    val tempBounds = remember(dailyItems) {
        val min = dailyItems.map { it.tempMin }.filter { it.isFinite() }.minOrNull() ?: 0.0
        val max = dailyItems.map { it.tempMax }.filter { it.isFinite() }.maxOrNull() ?: 25.0
        val span = (max - min).coerceAtLeast(1.0)
        Triple(min, max, span)
    }
    val (globalMin, globalMax, range) = tempBounds

    val barGradient = remember {
        Brush.horizontalGradient(DailyBarGradientColors)
    }

    var expandedDayIndex by androidx.compose.runtime.saveable.rememberSaveable(cityName) { mutableStateOf<Int?>(null) }
    var detailModalDayIndex by androidx.compose.runtime.saveable.rememberSaveable(cityName) { mutableStateOf<Int?>(null) }
    val haptic = LocalHapticFeedback.current

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("daily_forecast_section")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = tr("Prévisions 7 Jours", "7-Day Forecast"),
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.3.sp
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false
            )
            Spacer(modifier = Modifier.width(8.dp))
            AutoResizedText(
                text = tr("Tendance $cityName • Touchez un jour pour le détail", "$cityName trend • Tap any day for details"),
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                minFontSize = 8.5.sp,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.weight(1f, fill = false)
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        val ext = LocalExtendedColors.current
        val cardBg = ext.cardBackground
        val cardBorder = ext.cardBorder
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .liquidGlassCard(
                    backgroundColor = cardBg,
                    borderColor = cardBorder,
                    isDark = ext.isDark,
                    cornerRadius = 22.dp
                )
                .padding(vertical = 8.dp, horizontal = 12.dp)
        ) {
            dailyItems.forEachIndexed { index, item ->
                key("${item.dateLabel}_$index") {
                    val isExpanded = expandedDayIndex == index
                    val showBottomDivider = index < dailyItems.size - 1
                    DailyItemRow(
                        forecast = item,
                        isFirst = index == 0,
                        isExpanded = isExpanded,
                        showBottomDivider = showBottomDivider,
                        onToggleExpand = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            expandedDayIndex = if (isExpanded) null else index
                        },
                        onOpenFullDetail = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            detailModalDayIndex = index
                        },
                        dayIndex = index,
                        globalMin = globalMin,
                        range = range,
                        barGradient = barGradient,
                        modifier = Modifier.testTag("daily_row_$index")
                    )
                }
            }
        }

        val modalIdx = detailModalDayIndex
        val modalForecast = modalIdx?.let { dailyItems.getOrNull(it) }
        if (modalIdx != null && modalForecast != null) {
            DailyDetailModal(
                forecast = modalForecast,
                dayIndex = modalIdx,
                city = city,
                timezoneId = timezoneId,
                onDismiss = { detailModalDayIndex = null },
                onPreviewDayIn3D = onPreviewDayIn3D
            )
        }
    }
}

private class DailyRowMetrics(
    val minTempLabel: String,
    val maxTempLabel: String,
    val rainProbLabel: String,
    val startRatio: Float,
    val endRatio: Float,
    val cumulLabel: String,
    val gustsLabel: String,
    val relLabel: String
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DailyItemRow(
    forecast: DailyForecast,
    isFirst: Boolean,
    isExpanded: Boolean,
    showBottomDivider: Boolean,
    onToggleExpand: () -> Unit,
    onOpenFullDetail: () -> Unit,
    dayIndex: Int,
    globalMin: Double,
    range: Double,
    barGradient: Brush,
    modifier: Modifier = Modifier
) {
    val ext = LocalExtendedColors.current
    val units = LocalWeatherUnits.current
    val isEn = isEnglish()
    val rowMetrics = remember(forecast, globalMin, range, units, isEn) {
        val precFinite = forecast.precipitationSum.isFinite()
        val precStr = if (precFinite) String.format(AppStrings.locale, "%.1f", forecast.precipitationSum) else "--"
        val gustsStr = WeatherFormatters.formatWindSpeed(forecast.windGustsMax, units.windSpeed)
        val rawStart = if (forecast.tempMin.isFinite() && range.isFinite() && range > 0.0) {
            ((forecast.tempMin - globalMin) / range).toFloat()
        } else 0f
        val rawEnd = if (forecast.tempMax.isFinite() && range.isFinite() && range > 0.0) {
            ((forecast.tempMax - globalMin) / range).toFloat()
        } else 1f
        val safeStart = if (rawStart.isFinite()) rawStart.coerceIn(0f, 1f) else 0f
        val safeEnd = if (rawEnd.isFinite()) rawEnd.coerceIn(safeStart, 1f) else safeStart
        DailyRowMetrics(
            minTempLabel = WeatherFormatters.formatTemperature(forecast.tempMin, units.temperature, showUnitSymbol = false),
            maxTempLabel = WeatherFormatters.formatTemperature(forecast.tempMax, units.temperature, showUnitSymbol = false),
            rainProbLabel = "${forecast.precipitationProbability}%",
            startRatio = safeStart,
            endRatio = safeEnd,
            cumulLabel = if (precFinite) AppStrings.tr("Cumul : $precStr mm", "Total: $precStr mm") else AppStrings.tr("Cumul : --", "Total: --"),
            gustsLabel = AppStrings.tr("Rafales : $gustsStr", "Gusts: $gustsStr"),
            relLabel = "${formatShortModelBadge(forecast.modelName)} ${forecast.reliabilityPercent}%"
        )
    }
    val minTempLabel = rowMetrics.minTempLabel
    val maxTempLabel = rowMetrics.maxTempLabel
    val rainProbLabel = rowMetrics.rainProbLabel
    val startRatio = rowMetrics.startRatio
    val endRatio = rowMetrics.endRatio
    val cumulLabel = rowMetrics.cumulLabel
    val gustsLabel = rowMetrics.gustsLabel
    val relLabel = rowMetrics.relLabel

    // GPU-only iOS spring chevron rotation & draw-phase range bar ratios (0 layout passes!)
    val chevronRotation = animateFloatAsState(
        targetValue = if (isExpanded) 180f else 0f,
        animationSpec = IosMotion.SnappyFloatSpring,
        label = "daily_chevron_rot"
    )
    val animatedStartRatio = animateFloatAsState(
        targetValue = startRatio,
        animationSpec = IosMotion.FluidFloatSpring,
        label = "daily_bar_start"
    )
    val animatedEndRatio = animateFloatAsState(
        targetValue = endRatio,
        animationSpec = IosMotion.FluidFloatSpring,
        label = "daily_bar_end"
    )

    val rowDividerColor = ext.divider
    val trackBgColor = if (ext.isDark) Color.White.copy(alpha = 0.08f) else Color(0xFFE2E8F0)
    val detailBgColor = ext.subtleSurface
    val detailBorderColor = ext.cardBorder
    val rowStateDesc = if (isExpanded) tr("Déplié", "Expanded") else tr("Replié", "Collapsed")
    val isLargeFont = LocalDensity.current.fontScale >= 1.3f

    Column(
        modifier = modifier
            .fillMaxWidth()
            .drawWithCache {
                val dividerH = 1.dp.toPx()
                val dividerY = size.height - dividerH / 2f
                val startOffset = Offset(0f, dividerY)
                val endOffset = Offset(size.width, dividerY)
                onDrawBehind {
                    if (showBottomDivider) {
                        drawLine(
                            color = rowDividerColor,
                            start = startOffset,
                            end = endOffset,
                            strokeWidth = dividerH
                        )
                    }
                }
            }
            .clip(RoundedCornerShape(12.dp))
            .semantics {
                role = Role.Button
                stateDescription = rowStateDesc
            }
            .clickable(onClick = onToggleExpand)
            .padding(vertical = 9.dp, horizontal = 2.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Bounded day column prevents starving the temperature bar at 320dp / largeFont
            Column(modifier = Modifier.widthIn(min = if (isLargeFont) 72.dp else 82.dp, max = 96.dp)) {
                Text(
                    text = if (isFirst) tr("Aujourd'hui", "Today") else forecast.dayOfWeek,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = if (isFirst) FontWeight.Bold else FontWeight.SemiBold,
                        fontSize = 13.sp
                    ),
                    color = if (isFirst) ext.accentCyan else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = forecast.dateLabel,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Weather Icon & Rain Prob: Guarantee 100% coherence between rain icon and percentage badge
            val isRainOrShowerIcon = forecast.weatherCode in 51..67 ||
                forecast.weatherCode in 71..77 ||
                forecast.weatherCode in 80..86 ||
                forecast.weatherCode in 95..99
            val showRainProb = forecast.precipitationProbability >= 20 || (isRainOrShowerIcon && forecast.precipitationProbability > 0)
            val displayWeatherCode = if (isRainOrShowerIcon && !showRainProb) 3 else forecast.weatherCode

            Row(
                modifier = Modifier.width(56.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ModernWeatherIcon(
                    weatherCode = displayWeatherCode,
                    isDay = true,
                    size = 26.dp,
                    animated = false
                )
                if (showRainProb) {
                    val rainTint = if (ext.isDark) Color(0xFF38BDF8) else Color(0xFF0284C7)
                    Spacer(modifier = Modifier.width(2.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WaterDrop,
                            contentDescription = tr("Pluie", "Rain"),
                            tint = rainTint,
                            modifier = Modifier.size(9.dp)
                        )
                        val rainFontSize = if (forecast.precipitationProbability >= 100) 9.sp else 9.5.sp
                        Text(
                            text = rainProbLabel,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = rainFontSize,
                                fontWeight = FontWeight.Bold
                            ),
                            color = rainTint,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(4.dp))

            // Temperature Slider Bar cached via Modifier.drawWithCache
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AutoResizedText(
                    text = minTempLabel,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = FontWeight.Medium,
                        fontSize = 12.5.sp
                    ),
                    minFontSize = 9.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.width(34.dp)
                )

                Spacer(
                    modifier = Modifier
                        .weight(1f)
                        .height(6.dp)
                        .padding(horizontal = 4.dp)
                        .drawWithCache {
                            val trackCorner = CornerRadius(size.height / 2f, size.height / 2f)

                            onDrawBehind {
                                val rawSr = animatedStartRatio.value
                                val rawEr = animatedEndRatio.value
                                val sr = if (rawSr.isFinite()) rawSr.coerceIn(0f, 1f) else 0f
                                val er = if (rawEr.isFinite()) rawEr.coerceIn(sr, 1f) else sr
                                val barWidth = (size.width * (er - sr)).coerceAtLeast(size.height)
                                val safeStart = (size.width * sr).coerceAtMost((size.width - barWidth).coerceAtLeast(0f))
                                drawRoundRect(
                                    color = trackBgColor,
                                    size = size,
                                    cornerRadius = trackCorner
                                )
                                drawRoundRect(
                                    brush = barGradient,
                                    topLeft = Offset(safeStart, 0f),
                                    size = Size(barWidth, size.height),
                                    cornerRadius = trackCorner
                                )
                            }
                        }
                )

                AutoResizedText(
                    text = maxTempLabel,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.5.sp
                    ),
                    minFontSize = 9.5.sp,
                    color = ext.textPrimary,
                    modifier = Modifier.width(34.dp),
                    maxLines = 1,
                    softWrap = false
                )

                Icon(
                    imageVector = Icons.Rounded.ExpandMore,
                    contentDescription = if (isExpanded) tr("Replier le détail", "Collapse details") else tr("Déplier le détail", "Expand details"),
                    tint = if (isExpanded) ext.accentCyan else ext.textTertiary,
                    modifier = Modifier
                        .size(16.dp)
                        .graphicsLayer { rotationZ = chevronRotation.value }
                )
            }
        }

        // Expandable Daily Detail Block with smooth iOS spring physics
        AnimatedVisibility(
            visible = isExpanded,
            enter = IosMotion.AccordionEnter,
            exit = IosMotion.AccordionExit
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp)
                    .drawWithCache {
                        val corner = CornerRadius(14.dp.toPx(), 14.dp.toPx())
                        val strokeW = 1.dp.toPx()
                        val halfStroke = strokeW / 2f
                        val borderStroke = Stroke(width = strokeW)
                        val borderTopLeft = Offset(halfStroke, halfStroke)
                        val borderSize = Size(
                            (size.width - strokeW).coerceAtLeast(0f),
                            (size.height - strokeW).coerceAtLeast(0f)
                        )
                        onDrawBehind {
                            drawRoundRect(
                                color = detailBgColor,
                                cornerRadius = corner
                            )
                            drawRoundRect(
                                color = detailBorderColor,
                                topLeft = borderTopLeft,
                                size = borderSize,
                                cornerRadius = corner,
                                style = borderStroke
                            )
                        }
                    }
                    .padding(12.dp)
            ) {
                // 3-period evolution: Matin / Après-midi / Soir
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val sunriseMin = WeatherFormatters.parseClockMinutes(forecast.sunrise)
                    val sunsetMin = WeatherFormatters.parseClockMinutes(forecast.sunset)
                    val hasValidSunSpan = sunriseMin != null && sunsetMin != null && sunriseMin != sunsetMin
                    val morningIsDay = if (hasValidSunSpan) {
                        val target = 8 * 60
                        if (sunriseMin < sunsetMin) target in sunriseMin until sunsetMin else (target >= sunriseMin || target < sunsetMin)
                    } else true
                    val eveningIsDay = if (hasValidSunSpan) {
                        val target = 20 * 60
                        if (sunriseMin < sunsetMin) target in sunriseMin until sunsetMin else (target >= sunriseMin || target < sunsetMin)
                    } else false
                    val slotPrefix = if (forecast.hasRealSubDaySlots) "" else "~"

                    DayPeriodMiniTile(
                        periodLabel = if (forecast.hasRealSubDaySlots) {
                            tr("Matin (08h)", "Morning (08:00)")
                        } else {
                            tr("Matin (est.)", "Morning (est.)")
                        },
                        weatherCode = forecast.morningCode,
                        temp = forecast.morningTemp,
                        isDay = morningIsDay,
                        modifier = Modifier.weight(1f)
                    )
                    DayPeriodMiniTile(
                        periodLabel = if (forecast.hasRealSubDaySlots) {
                            tr("Après-midi", "Afternoon")
                        } else {
                            "${slotPrefix}${tr("Après-midi", "Afternoon")}"
                        },
                        weatherCode = forecast.afternoonCode,
                        temp = forecast.afternoonTemp,
                        isDay = true,
                        modifier = Modifier.weight(1f)
                    )
                    DayPeriodMiniTile(
                        periodLabel = if (forecast.hasRealSubDaySlots) {
                            tr("Soir (20h)", "Evening (20:00)")
                        } else {
                            tr("Soir (est.)", "Evening (est.)")
                        },
                        weatherCode = forecast.eveningCode,
                        temp = forecast.eveningTemp,
                        isDay = eveningIsDay,
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Telemetry badges: Rain sum (mm), Max wind gusts (km/h), and Model reliability (%)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.Start),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.WaterDrop,
                            contentDescription = null,
                            tint = ext.accentCyan,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = cumulLabel,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = ext.textPrimary
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Air,
                            contentDescription = null,
                            tint = if (forecast.windGustsMax.isFinite() && forecast.windGustsMax >= 60.0) ext.accentAmber else ext.textSecondary,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = gustsLabel,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = if (forecast.windGustsMax.isFinite() && forecast.windGustsMax >= 60.0) ext.accentAmber else ext.textPrimary
                        )
                    }

                    val relColor = when {
                        forecast.reliabilityPercent >= 85 -> Color(0xFF10B981)
                        forecast.reliabilityPercent >= 75 -> ext.accentCyan
                        else -> ext.accentAmber
                    }
                    Row(
                        modifier = Modifier
                            .drawWithCache {
                                val corner = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                                val strokeW = 0.5.dp.toPx()
                                val halfStroke = strokeW / 2f
                                val borderStroke = Stroke(width = strokeW)
                                val borderTopLeft = Offset(halfStroke, halfStroke)
                                val borderSize = Size(
                                    (size.width - strokeW).coerceAtLeast(0f),
                                    (size.height - strokeW).coerceAtLeast(0f)
                                )
                                val bg = relColor.copy(alpha = 0.16f)
                                val border = relColor.copy(alpha = 0.40f)
                                onDrawBehind {
                                    drawRoundRect(color = bg, cornerRadius = corner)
                                    drawRoundRect(
                                        color = border,
                                        topLeft = borderTopLeft,
                                        size = borderSize,
                                        cornerRadius = corner,
                                        style = borderStroke
                                    )
                                }
                            }
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Verified,
                            contentDescription = null,
                            tint = relColor.readableOnSurface(ext.isDark),
                            modifier = Modifier.size(11.dp)
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = relLabel,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = relColor.readableOnSurface(ext.isDark)
                        )
                    }
                }

                // Solar ephemeris & max UV summary for the selected day
                if (forecast.sunrise.isNotBlank() && forecast.sunset.isNotBlank()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.WbSunny,
                                contentDescription = null,
                                tint = ext.accentAmber,
                                modifier = Modifier.size(12.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            val sunriseDisplay = WeatherFormatters.formatLocalizedClock(forecast.sunrise, isEn)
                            val sunsetDisplay = WeatherFormatters.formatLocalizedClock(forecast.sunset, isEn)
                            val sunText = if (forecast.sunrise == forecast.sunset) {
                                tr("Jour / nuit polaire (pas de lever/coucher)", "Polar day / night (no rise/set)")
                            } else {
                                tr(
                                    "Lever $sunriseDisplay • Coucher $sunsetDisplay",
                                    "Sunrise $sunriseDisplay • Sunset $sunsetDisplay"
                                )
                            }
                            Text(
                                text = sunText,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                color = ext.textSecondary,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        val uvAvailable = forecast.isUvMaxAvailable && forecast.uvIndexMax.isFinite()
                        val uvLabel = remember(forecast.uvIndexMax, uvAvailable, isEn) {
                            if (uvAvailable) {
                                val uvStr = String.format(AppStrings.locale, "%.1f", forecast.uvIndexMax)
                                AppStrings.tr("UV max $uvStr", "Peak UV $uvStr")
                            } else {
                                AppStrings.tr("UV max N/D", "Peak UV N/A")
                            }
                        }
                        Text(
                            text = uvLabel,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = if (uvAvailable && forecast.uvIndexMax >= 6.0) ext.accentAmber else ext.textSecondary,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                // Detailed hourly curve & hour-by-hour strip for days with 72h forecast coverage (J0, J+1, J+2)
                if (forecast.hourlyBreakdown.size >= 4) {
                    Spacer(modifier = Modifier.height(10.dp))
                    DayHourlyBreakdownStrip(
                        hourly = forecast.hourlyBreakdown,
                        dayLabel = if (isFirst) tr("Aujourd'hui", "Today") else forecast.dayOfWeek
                    )
                }

                // Full detail Liquid Glass modal trigger (>= 44 dp touch target)
                Spacer(modifier = Modifier.height(10.dp))
                val fullDetailLabel = tr("Fiche complète", "Full details")
                val fullDetailCd = tr(
                    "Ouvrir la fiche détaillée de ${if (isFirst) "aujourd'hui" else forecast.dayOfWeek}",
                    "Open full details for ${if (isFirst) "today" else forecast.dayOfWeek}"
                )
                val fullDetailBg = ext.accentCyan.copy(alpha = if (ext.isDark) 0.16f else 0.12f)
                val fullDetailBorder = ext.accentCyan.copy(alpha = 0.42f)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .drawWithCache {
                            val corner = CornerRadius(12.dp.toPx(), 12.dp.toPx())
                            val strokeW = 1.dp.toPx()
                            val halfStroke = strokeW / 2f
                            val borderStroke = Stroke(width = strokeW)
                            val topLeft = Offset(halfStroke, halfStroke)
                            val bSize = Size(
                                (size.width - strokeW).coerceAtLeast(0f),
                                (size.height - strokeW).coerceAtLeast(0f)
                            )
                            onDrawBehind {
                                drawRoundRect(color = fullDetailBg, cornerRadius = corner)
                                drawRoundRect(
                                    color = fullDetailBorder,
                                    topLeft = topLeft,
                                    size = bSize,
                                    cornerRadius = corner,
                                    style = borderStroke
                                )
                            }
                        }
                        .semantics {
                            role = Role.Button
                            contentDescription = fullDetailCd
                        }
                        .clickable(onClick = onOpenFullDetail)
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .testTag("daily_open_detail_$dayIndex"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.OpenInFull,
                        contentDescription = null,
                        tint = ext.accentCyan.readableOnSurface(ext.isDark),
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = fullDetailLabel,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = ext.accentCyan.readableOnSurface(ext.isDark)
                    )
                }
            }
        }
    }
}

@Composable
private fun DayPeriodMiniTile(
    periodLabel: String,
    weatherCode: Int,
    temp: Double,
    isDay: Boolean,
    modifier: Modifier = Modifier
) {
    val ext = LocalExtendedColors.current
    val units = LocalWeatherUnits.current
    val isEn = isEnglish()
    val tempStr = remember(temp, units.temperature) {
        WeatherFormatters.formatTemperature(temp, units.temperature)
    }
    val descStr = remember(weatherCode, isDay, isEn) {
        WeatherFormatters.getWeatherDescription(weatherCode, isDay)
    }
    val tileBg = ext.pillBackground

    Column(
        modifier = modifier
            .drawWithCache {
                val corner = CornerRadius(10.dp.toPx(), 10.dp.toPx())
                onDrawBehind {
                    drawRoundRect(
                        color = tileBg,
                        cornerRadius = corner
                    )
                }
            }
            .padding(vertical = 7.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = periodLabel,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium
            ),
            color = ext.textSecondary,
            maxLines = 1
        )
        Spacer(modifier = Modifier.height(4.dp))
        ModernWeatherIcon(
            weatherCode = weatherCode,
            isDay = isDay,
            size = 24.dp,
            animated = false
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = tempStr,
            style = MaterialTheme.typography.labelMedium.copy(
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold
            ),
            color = ext.textPrimary
        )
        Text(
            text = descStr,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
            color = ext.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun DayHourlyBreakdownStrip(
    hourly: List<HourlyForecast>,
    dayLabel: String
) {
    val ext = LocalExtendedColors.current
    val units = LocalWeatherUnits.current
    val sparkColor = ext.accentAmber
    val rainTint = if (ext.isDark) Color(0xFF38BDF8) else Color(0xFF0284C7)
    val chipBg = ext.pillBackground

    // Sample cleanly every 2 hours if > 14 hours so the strip stays snappy and readable
    val sampledHours = remember(hourly) {
        if (hourly.size <= 12) hourly
        else hourly.filterIndexed { idx, _ -> idx % 2 == 0 || idx == hourly.lastIndex }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("daily_hourly_breakdown"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = tr("Évolution heure par heure • $dayLabel", "Hour-by-hour trend • $dayLabel"),
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 10.5.sp
                ),
                color = ext.accentCyan
            )
            Text(
                text = "${hourly.size}h",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = ext.textTertiary
            )
        }

        // Smooth cached mini temperature sparkline + rain bars
        Spacer(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .drawWithCache {
                    val finiteTemps = hourly.map { it.temperature }.filter { it.isFinite() }
                    val minT = finiteTemps.minOrNull() ?: 0.0
                    val maxT = finiteTemps.maxOrNull() ?: 20.0
                    val span = (maxT - minT).coerceAtLeast(1.0)
                    val padX = 6.dp.toPx()
                    val padY = 5.dp.toPx()
                    val plotW = (size.width - padX * 2f).coerceAtLeast(1f)
                    val plotH = (size.height - padY * 2f).coerceAtLeast(1f)

                    fun safeNormY(t: Double): Float {
                        if (!t.isFinite()) return 0.5f
                        val raw = ((t - minT) / span).toFloat()
                        return if (raw.isFinite()) raw.coerceIn(0f, 1f) else 0.5f
                    }

                    val curvePath = Path()
                    val stepX = if (hourly.size > 1) plotW / (hourly.size - 1) else 0f
                    hourly.forEachIndexed { idx, h ->
                        val x = padX + idx * stepX
                        val normY = safeNormY(h.temperature)
                        val y = padY + plotH * (1f - normY)
                        if (idx == 0) {
                            curvePath.moveTo(x, y)
                        } else {
                            val prevX = padX + (idx - 1) * stepX
                            val prevNormY = safeNormY(hourly[idx - 1].temperature)
                            val prevY = padY + plotH * (1f - prevNormY)
                            val midX = (prevX + x) / 2f
                            curvePath.cubicTo(midX, prevY, midX, y, x, y)
                        }
                    }
                    val stroke = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                    val barW = (stepX * 0.45f).coerceIn(2.dp.toPx(), 6.dp.toPx())

                    onDrawBehind {
                        hourly.forEachIndexed { idx, h ->
                            if (h.precipitationProbability >= 20) {
                                val x = padX + idx * stepX - barW / 2f
                                val barH = (plotH * (h.precipitationProbability / 100f)).coerceAtLeast(3.dp.toPx())
                                drawRoundRect(
                                    color = rainTint.copy(alpha = 0.28f),
                                    topLeft = Offset(x, size.height - barH),
                                    size = Size(barW, barH),
                                    cornerRadius = CornerRadius(2.dp.toPx())
                                )
                            }
                        }
                        drawPath(path = curvePath, color = sparkColor, style = stroke)
                    }
                }
        )

        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            itemsIndexed(items = sampledHours, key = { idx, slot -> "${slot.timeFormatted}_$idx" }) { _, slot ->
                val slotTemp = remember(slot.temperature, units.temperature) {
                    WeatherFormatters.formatTemperature(slot.temperature, units.temperature, showUnitSymbol = false)
                }
                Column(
                    modifier = Modifier
                        .widthIn(min = 52.dp)
                        .drawWithCache {
                            val cr = CornerRadius(10.dp.toPx())
                            onDrawBehind {
                                drawRoundRect(color = chipBg, cornerRadius = cr)
                            }
                        }
                        .padding(vertical = 6.dp, horizontal = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = WeatherFormatters.formatLocalizedHour(slot.hourLabel),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        color = ext.textSecondary,
                        maxLines = 1,
                        softWrap = false
                    )
                    ModernWeatherIcon(
                        weatherCode = slot.weatherCode,
                        isDay = slot.isDay,
                        size = 18.dp,
                        animated = false
                    )
                    Text(
                        text = slotTemp,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = ext.textPrimary,
                        maxLines = 1,
                        softWrap = false
                    )
                    if (slot.precipitationProbability >= 20) {
                        Text(
                            text = "${slot.precipitationProbability}%",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 8.5.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = rainTint,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
    }
}
