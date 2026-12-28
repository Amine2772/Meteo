package fr.meteomeru.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.Forest
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.WarningAmber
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.meteomeru.app.data.model.CurrentConditions
import fr.meteomeru.app.data.model.DailyForecast
import fr.meteomeru.app.data.model.HourlyForecast
import fr.meteomeru.app.ui.theme.LocalExtendedColors
import fr.meteomeru.app.ui.theme.LocalWeatherUnits
import fr.meteomeru.app.ui.theme.WeatherAmber
import fr.meteomeru.app.ui.theme.isExpertTerminology
import fr.meteomeru.app.ui.theme.readableOnSurface
import fr.meteomeru.app.ui.theme.term
import fr.meteomeru.app.ui.util.WeatherFormatters
import fr.meteomeru.app.ui.util.liquidGlassCard
import fr.meteomeru.app.util.isEnglish
import fr.meteomeru.app.util.tr
import kotlin.math.roundToInt


@Composable
fun ForestTrailsCard(
    current: CurrentConditions,
    hourly: List<HourlyForecast>,
    todayForecast: DailyForecast?,
    modifier: Modifier = Modifier
) {
    val units = LocalWeatherUnits.current
    val ext = LocalExtendedColors.current
    val cardBg = ext.cardBackground
    val cardBorder = ext.cardBorder
    val subtleBg = ext.subtleSurface
    val subtleBorder = ext.divider

    val isEn = isEnglish()
    val isExpert = isExpertTerminology()
    val forestTelemetry = remember(current, hourly, todayForecast, units, isEn, isExpert) {
        computeForestAndSoilTelemetry(current, hourly, todayForecast, units, isExpert = isExpert)
    }
    // =========================================================================
    // CARTE 2 : SENTIERS, SOUS-BOIS & SOLS (OPEN-METEO 0–7 CM)
    // =========================================================================
    Box(
        modifier = modifier
            .fillMaxWidth()
            .liquidGlassCard(
                backgroundColor = cardBg,
                borderColor = cardBorder,
                isDark = ext.isDark,
                cornerRadius = 22.dp
            )
            .testTag("forest_trails_card")
    ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Header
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
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(forestTelemetry.trailBadgeColor.copy(alpha = 0.18f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Forest,
                                contentDescription = tr("Sentiers et sous-bois", "Trails and woodlands"),
                                tint = forestTelemetry.trailBadgeColor.readableOnSurface(ext.isDark),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = term(
                                    "Sentiers & état du sol",
                                    "Trails & Ground Condition",
                                    "Sentiers, Sous-Bois & Sols (0–7 cm)",
                                    "Trails, Woodlands & Soil (0–7 cm)"
                                ),
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.5.sp
                                ),
                                color = ext.textPrimary
                            )
                            Text(
                                text = if (forestTelemetry.isSoilTelemetryEstimated) {
                                    term(
                                        "Estimation météo locale (humidité du sol)",
                                        "Local weather estimate (ground moisture)",
                                        "Estimation météo locale (données sol 0–7 cm non fournies)",
                                        "Local weather estimate (0–7 cm soil data unavailable)"
                                    )
                                } else {
                                    term(
                                        "Humidité du sol & meilleur créneau balade",
                                        "Ground moisture & best walk window",
                                        "Modèle sol 0–7 cm (Open-Meteo) & créneau balade",
                                        "0–7 cm soil model (Open-Meteo) & walk window"
                                    )
                                },
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .drawWithCache {
                                val cr = CornerRadius(8.dp.toPx())
                                val bg = forestTelemetry.trailBadgeColor.copy(alpha = 0.18f)
                                val border = forestTelemetry.trailBadgeColor.copy(alpha = 0.45f)
                                val sw = 1.dp.toPx()
                                val hs = sw / 2f
                                val tl = androidx.compose.ui.geometry.Offset(hs, hs)
                                val sz = androidx.compose.ui.geometry.Size((size.width - sw).coerceAtLeast(0f), (size.height - sw).coerceAtLeast(0f))
                                val borderStroke = Stroke(width = sw)
                                onDrawBehind {
                                    drawRoundRect(color = bg, cornerRadius = cr)
                                    drawRoundRect(color = border, topLeft = tl, size = sz, cornerRadius = cr, style = borderStroke)
                                }
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        val soilPct = if (forestTelemetry.soilMoistureM3.isFinite()) {
                            (forestTelemetry.soilMoistureM3 * 100.0).roundToInt().coerceIn(0, 100)
                        } else 0
                        Text(
                            text = if (isExpert) {
                                if (forestTelemetry.isSoilTelemetryEstimated) "Est. ~${soilPct}% vol." else "${soilPct}% vol."
                            } else {
                                if (forestTelemetry.isSoilTelemetryEstimated) "Est. ~${soilPct}%" else "${soilPct}%"
                            },
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp
                            ),
                            color = forestTelemetry.trailBadgeColor.readableOnSurface(ext.isDark)
                        )
                    }
                }

                // 1. État réel des sentiers & sous-bois (soil_moisture_0_to_7cm & soil_temperature_0_to_7cm)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .drawWithCache {
                            val cr = CornerRadius(12.dp.toPx())
                            val bg = forestTelemetry.trailBadgeColor.copy(alpha = 0.10f)
                            val border = forestTelemetry.trailBadgeColor.copy(alpha = 0.35f)
                            val sw = 1.dp.toPx()
                            val hs = sw / 2f
                            val tl = androidx.compose.ui.geometry.Offset(hs, hs)
                            val sz = androidx.compose.ui.geometry.Size((size.width - sw).coerceAtLeast(0f), (size.height - sw).coerceAtLeast(0f))
                            val borderStroke = Stroke(width = sw)
                            onDrawBehind {
                                drawRoundRect(color = bg, cornerRadius = cr)
                                drawRoundRect(color = border, topLeft = tl, size = sz, cornerRadius = cr, style = borderStroke)
                            }
                        }
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = tr("État des sentiers : ", "Trail status: ") + forestTelemetry.trailStatusBadge,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.5.sp
                            ),
                            color = forestTelemetry.trailBadgeColor.readableOnSurface(ext.isDark),
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (forestTelemetry.isSoilTelemetryEstimated) {
                                tr("Sol ~", "Soil ~") + WeatherFormatters.formatTemperature(forestTelemetry.soilTempC, units.temperature, showUnitSymbol = true, decimals = 1) + tr(" (est.)", " (est.)")
                            } else {
                                tr("Sol ", "Soil ") + WeatherFormatters.formatTemperature(forestTelemetry.soilTempC, units.temperature, showUnitSymbol = true, decimals = 1)
                            },
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.5.sp
                            ),
                            color = ext.textPrimary
                        )
                    }
                    Text(
                        text = forestTelemetry.trailStatusDetail,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = 11.sp,
                            lineHeight = 14.5.sp
                        ),
                        color = ext.textSecondary
                    )
                }

                // 2. Détecteur du créneau « Accalmie après la pluie »
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .drawWithCache {
                            val cr = CornerRadius(12.dp.toPx())
                            val sw = 1.dp.toPx()
                            val hs = sw / 2f
                            val tl = androidx.compose.ui.geometry.Offset(hs, hs)
                            val sz = androidx.compose.ui.geometry.Size((size.width - sw).coerceAtLeast(0f), (size.height - sw).coerceAtLeast(0f))
                            val borderStroke = Stroke(width = sw)
                            onDrawBehind {
                                drawRoundRect(color = subtleBg, cornerRadius = cr)
                                drawRoundRect(color = subtleBorder, topLeft = tl, size = sz, cornerRadius = cr, style = borderStroke)
                            }
                        }
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Schedule,
                            contentDescription = null,
                            tint = forestTelemetry.calmWindowColor.readableOnSurface(ext.isDark),
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = forestTelemetry.calmWindowTitle,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            ),
                            color = forestTelemetry.calmWindowColor.readableOnSurface(ext.isDark)
                        )
                    }
                    Text(
                        text = forestTelemetry.calmWindowSubtitle,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = 11.sp,
                            lineHeight = 14.5.sp
                        ),
                        color = ext.textSecondary
                    )
                }

                // 3. Risque résiduel en sous-bois (12h après fortes rafales)
                val riskBg = if (forestTelemetry.hasResidualForestRisk) Color(0xFFF59E0B).copy(alpha = 0.14f) else subtleBg
                val riskBorder = if (forestTelemetry.hasResidualForestRisk) WeatherAmber.copy(alpha = 0.50f) else subtleBorder
                val riskTextColor = if (forestTelemetry.hasResidualForestRisk) WeatherAmber else Color(0xFF10B981)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .drawWithCache {
                            val cr = CornerRadius(12.dp.toPx())
                            val sw = 1.dp.toPx()
                            val hs = sw / 2f
                            val tl = androidx.compose.ui.geometry.Offset(hs, hs)
                            val sz = androidx.compose.ui.geometry.Size((size.width - sw).coerceAtLeast(0f), (size.height - sw).coerceAtLeast(0f))
                            val borderStroke = Stroke(width = sw)
                            onDrawBehind {
                                drawRoundRect(color = riskBg, cornerRadius = cr)
                                drawRoundRect(color = riskBorder, topLeft = tl, size = sz, cornerRadius = cr, style = borderStroke)
                            }
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (forestTelemetry.hasResidualForestRisk) Icons.Rounded.WarningAmber else Icons.Rounded.Air,
                        contentDescription = null,
                        tint = riskTextColor.readableOnSurface(ext.isDark),
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = forestTelemetry.residualRiskBadge,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.5.sp,
                            lineHeight = 15.sp
                        ),
                        color = riskTextColor.readableOnSurface(ext.isDark)
                    )
                }
            }
        }
}
