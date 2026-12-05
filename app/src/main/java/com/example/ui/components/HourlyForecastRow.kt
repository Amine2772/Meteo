package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.HourlyForecast
import com.example.ui.theme.LocalExtendedColors
import com.example.ui.theme.LocalWeatherUnits
import com.example.ui.theme.WeatherCyan
import com.example.ui.util.WeatherFormatters

private val ActiveHourlyCardBgDark = Color(0xF2152E4A)
private val ActiveHourlyCardBgLight = Color(0xFFE0F2FE)
private val RainPillTint = Color(0xFF0284C7)
private val RainPillTintDark = Color(0xFF38BDF8)

@Composable
fun HourlyForecastRow(
    hourly: List<HourlyForecast>,
    modifier: Modifier = Modifier
) {
    val rowListState = rememberLazyListState()

    val hourlyItems by remember(hourly) {
        derivedStateOf {
            if (hourly.size <= 24) hourly else hourly.take(24)
        }
    }

    val firstTimeKey by remember(hourlyItems) {
        derivedStateOf { hourlyItems.firstOrNull()?.timeFormatted }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("hourly_forecast_row")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Prévisions Heure par Heure",
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.3.sp
                ),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "Prochaines 24h",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        val cardWidth = 78.dp
        val spacing = 8.dp

        LazyRow(
            state = rowListState,
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing),
            contentPadding = PaddingValues(horizontal = 0.dp)
        ) {
            items(
                items = hourlyItems,
                key = { it.timeFormatted },
                contentType = { "hourly_forecast_card" }
            ) { item ->
                HourlyItemCard(
                    forecast = item,
                    isFirst = item.timeFormatted == firstTimeKey,
                    cardWidth = cardWidth,
                    modifier = Modifier.testTag("hourly_card_${item.hourLabel}")
                )
            }
        }
    }
}

@Composable
private fun HourlyItemCard(
    forecast: HourlyForecast,
    isFirst: Boolean,
    cardWidth: Dp,
    modifier: Modifier = Modifier
) {
    val ext = LocalExtendedColors.current
    val units = LocalWeatherUnits.current
    val tempLabel = remember(forecast.temperature, units.temperature) {
        WeatherFormatters.formatTemperature(forecast.temperature, units.temperature, showUnitSymbol = false)
    }
    val windLabel = remember(forecast.windSpeed, units.windSpeed) {
        WeatherFormatters.formatWindSpeed(forecast.windSpeed, units.windSpeed)
    }
    val precipLabel = remember(forecast.precipitationProbability) { "${forecast.precipitationProbability}%" }
    val hasNotableRain = forecast.precipitationProbability > 20

    val bgColor = if (isFirst) {
        if (ext.isDark) ActiveHourlyCardBgDark else ActiveHourlyCardBgLight
    } else {
        ext.cardBackground
    }
    val borderColor = if (isFirst) ext.accentCyan.copy(alpha = 0.55f) else ext.cardBorder
    val rainTint = if (ext.isDark) RainPillTintDark else RainPillTint
    val rainBg = rainTint.copy(alpha = 0.16f)

    Column(
        modifier = modifier
            .width(cardWidth)
            .height(142.dp)
            .drawWithCache {
                val cornerRadius = CornerRadius(18.dp.toPx(), 18.dp.toPx())
                val strokeWidth = 1.dp.toPx()
                val halfStroke = strokeWidth / 2f
                val borderStroke = Stroke(width = strokeWidth)
                val borderTopLeft = Offset(halfStroke, halfStroke)
                val borderSize = Size(size.width - strokeWidth, size.height - strokeWidth)

                onDrawBehind {
                    drawRoundRect(
                        color = bgColor,
                        cornerRadius = cornerRadius
                    )
                    drawRoundRect(
                        color = borderColor,
                        topLeft = borderTopLeft,
                        size = borderSize,
                        cornerRadius = cornerRadius,
                        style = borderStroke
                    )
                }
            }
            .padding(vertical = 10.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Hour Label
        Text(
            text = if (isFirst) "Actuel" else forecast.hourLabel,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = if (isFirst) FontWeight.Bold else FontWeight.Medium,
                fontSize = 12.sp
            ),
            color = if (isFirst) ext.accentCyan else ext.textSecondary,
            maxLines = 1,
            softWrap = false,
            textAlign = TextAlign.Center
        )

        // Modern Weather Icon
        ModernWeatherIcon(
            weatherCode = forecast.weatherCode,
            isDay = forecast.isDay,
            size = 30.dp,
            animated = false
        )

        // Temperature
        Text(
            text = tempLabel,
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp
            ),
            color = ext.textPrimary,
            maxLines = 1,
            softWrap = false,
            textAlign = TextAlign.Center
        )

        // Precipitation Probability Pill cached via drawWithCache directly on Row (zero wrapper Box)
        Row(
            modifier = Modifier
                .drawWithCache {
                    val pillRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                    onDrawBehind {
                        if (hasNotableRain) {
                            drawRoundRect(
                                color = rainBg,
                                cornerRadius = pillRadius
                            )
                        }
                    }
                }
                .padding(horizontal = 5.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.WaterDrop,
                contentDescription = "Pluie",
                tint = if (hasNotableRain) rainTint else ext.textTertiary.copy(alpha = 0.5f),
                modifier = Modifier.size(10.dp)
            )
            Spacer(modifier = Modifier.width(2.dp))
            Text(
                text = precipLabel,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.sp,
                    fontWeight = if (hasNotableRain) FontWeight.Bold else FontWeight.Normal
                ),
                color = if (hasNotableRain) rainTint else ext.textSecondary,
                maxLines = 1,
                softWrap = false
            )
        }

        // Wind
        Text(
            text = windLabel,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            color = ext.textSecondary,
            maxLines = 1,
            softWrap = false,
            textAlign = TextAlign.Center
        )
    }
}

