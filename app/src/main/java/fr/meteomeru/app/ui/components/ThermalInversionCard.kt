package fr.meteomeru.app.ui.components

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.Forest
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.WarningAmber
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.data.model.CurrentConditions
import fr.meteomeru.app.data.model.DailyForecast
import fr.meteomeru.app.data.model.HourlyForecast
import fr.meteomeru.app.ui.theme.LocalExtendedColors
import fr.meteomeru.app.ui.theme.LocalWeatherUnits
import fr.meteomeru.app.ui.theme.isExpertTerminology
import fr.meteomeru.app.ui.theme.term
import fr.meteomeru.app.ui.theme.WeatherAmber
import fr.meteomeru.app.ui.theme.WeatherCyan
import fr.meteomeru.app.ui.theme.readableOnSurface
import fr.meteomeru.app.ui.util.liquidGlassCard
import fr.meteomeru.app.ui.util.WeatherFormatters
import fr.meteomeru.app.util.AppStrings
import fr.meteomeru.app.util.WeatherUnits
import fr.meteomeru.app.util.isEnglish
import fr.meteomeru.app.util.tr
import java.util.Locale
import kotlin.math.exp
import kotlin.math.roundToInt


@Composable
fun ThermalInversionCard(
    current: CurrentConditions,
    hourly: List<HourlyForecast>,
    city: CityLocation = CityLocation.MERU,
    modifier: Modifier = Modifier
) {
    val units = LocalWeatherUnits.current
    val ext = LocalExtendedColors.current
    val cardBg = ext.cardBackground
    val cardBorder = ext.cardBorder
    val subtleBg = ext.subtleSurface
    val subtleBorder = ext.divider

    val isEn = isEnglish()
    val isExpert = fr.meteomeru.app.ui.theme.isExpertTerminology()
    val thermalInversion = remember(current, hourly, city, units, isEn, isExpert) {
        computeThermalInversionTelemetry(current, hourly, city, units, isExpert = isExpert)
    }
    // =========================================================================
    // CARTE 0 : DÉTECTEUR D'INVERSION THERMIQUE & BROUILLARD DE VALLÉE (MÉRU / ESCHES)
    // =========================================================================
    Box(
            modifier = modifier
                .fillMaxWidth()
                .liquidGlassCard(
                    backgroundColor = cardBg,
                    borderColor = if (thermalInversion.isInversionActive) {
                        thermalInversion.badgeColor.copy(alpha = 0.45f)
                    } else {
                        cardBorder
                    },
                    isDark = ext.isDark,
                    cornerRadius = 22.dp
                )
                .testTag("thermal_inversion_card")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(11.dp)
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
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(thermalInversion.badgeColor.copy(alpha = 0.18f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (thermalInversion.isInversionActive) Icons.Rounded.WarningAmber else Icons.Rounded.Thermostat,
                                contentDescription = term(
                                    "Brouillard & froid de vallée",
                                    "Valley fog & cold pool",
                                    "Micro-climat & Inversion thermique",
                                    "Microclimate & Thermal inversion"
                                ),
                                tint = thermalInversion.badgeColor.readableOnSurface(ext.isDark),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            val isExpert = isExpertTerminology()
                            val displayInversionTitle = if (isExpert) {
                                thermalInversion.statusTitle
                            } else if (thermalInversion.isInversionActive) {
                                tr("Froid & brouillard en vallée", "Valley cold & fog")
                            } else {
                                tr("Température homogène", "Even temperature")
                            }
                            AutoResizedText(
                                text = displayInversionTitle,
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp
                                ),
                                minFontSize = 11.sp,
                                color = ext.textPrimary,
                                maxLines = 1,
                                softWrap = false
                            )
                            AutoResizedText(
                                text = thermalInversion.subtitleLocation,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                minFontSize = 8.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(6.dp))

                    Box(
                        modifier = Modifier
                            .drawWithCache {
                                val cr = CornerRadius(8.dp.toPx())
                                val bg = thermalInversion.badgeColor.copy(alpha = 0.18f)
                                val border = thermalInversion.badgeColor.copy(alpha = 0.48f)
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
                        Text(
                            text = if (thermalInversion.isMeasuredProbe) {
                                "${WeatherFormatters.formatTemperatureDelta(thermalInversion.deltaTempC, units.temperature, decimals = 1, includeSign = true)} " + tr("plateau", "plateau")
                            } else if (thermalInversion.isInversionActive) {
                                tr("Risque radiatif", "Radiative risk")
                            } else {
                                tr("Air brassé", "Mixed air")
                            },
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.5.sp
                            ),
                            color = thermalInversion.badgeColor.readableOnSurface(ext.isDark),
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                // Bandeau d'état de l'inversion thermique & brouillard de vallée
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .drawWithCache {
                            val cr = CornerRadius(12.dp.toPx())
                            val bg = thermalInversion.badgeColor.copy(alpha = 0.11f)
                            val border = thermalInversion.badgeColor.copy(alpha = 0.35f)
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
                    Text(
                        text = thermalInversion.statusHeadline,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.5.sp,
                            lineHeight = 16.5.sp
                        ),
                        color = thermalInversion.badgeColor.readableOnSurface(ext.isDark)
                    )
                    Text(
                        text = thermalInversion.detailExplanation,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = 11.sp,
                            lineHeight = 14.5.sp
                        ),
                        color = ext.textSecondary
                    )
                }

                // Comparatif double sonde Open-Meteo : Fond de vallée (~100 m) vs Plateau (~200 m)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .drawWithCache {
                                val cr = CornerRadius(10.dp.toPx())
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
                            .padding(10.dp)
                    ) {
                        AutoResizedText(
                            text = thermalInversion.lowPointLabel,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            minFontSize = 8.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false
                        )
                        AutoResizedText(
                            text = "${WeatherFormatters.formatTemperature(thermalInversion.valleyTempC, units.temperature, showUnitSymbol = true, decimals = 1)} • Hum. ${current.humidity}%",
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.5.sp
                            ),
                            minFontSize = 10.sp,
                            color = ext.accentCyan,
                            maxLines = 1,
                            softWrap = false
                        )
                        val dewFmt = WeatherFormatters.formatTemperature(current.dewPoint, units.temperature, showUnitSymbol = true, decimals = 1)
                        AutoResizedText(
                            text = if (thermalInversion.hasValleyFogRisk) {
                                tr("Brouillard / Rosée $dewFmt", "Fog / Dew $dewFmt")
                            } else {
                                tr("Rosée $dewFmt", "Dew $dewFmt")
                            },
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                            minFontSize = 8.sp,
                            color = ext.textSecondary,
                            maxLines = 1,
                            softWrap = false
                        )
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .drawWithCache {
                                val cr = CornerRadius(10.dp.toPx())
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
                            .padding(10.dp)
                    ) {
                        AutoResizedText(
                            text = thermalInversion.highPointLabel,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            minFontSize = 8.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false
                        )
                        val rightPrimaryText = if (thermalInversion.isMeasuredProbe) {
                            "${WeatherFormatters.formatTemperature(thermalInversion.plateauTempC, units.temperature, showUnitSymbol = true, decimals = 1)} • " + tr("Sonde Nord", "North Probe")
                        } else {
                            val visStr = if (current.isVisibilityAvailable) {
                                val visKm = current.visibilityMeters / 1000.0
                                if (visKm >= 1.0) "${String.format(AppStrings.locale, "%.1f", visKm)} km" else "${current.visibilityMeters.roundToInt()} m"
                            } else {
                                tr("N/D", "N/A")
                            }
                            tr("Vent ", "Wind ") + "${WeatherFormatters.formatWindSpeed(current.windSpeed, units.windSpeed)} • " + tr("Vis. ", "Vis. ") + visStr
                        }
                        AutoResizedText(
                            text = rightPrimaryText,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.5.sp
                            ),
                            minFontSize = 10.sp,
                            color = (if (thermalInversion.isInversionActive) WeatherAmber else Color(0xFF10B981)).readableOnSurface(ext.isDark),
                            maxLines = 1,
                            softWrap = false
                        )
                        AutoResizedText(
                            text = if (thermalInversion.isMeasuredProbe) {
                                if (thermalInversion.isInversionActive) {
                                    tr("Couche supérieure mesurée", "Upper layer measured")
                                } else {
                                    tr("Gradient normal mesuré", "Normal lapse rate measured")
                                }
                            } else {
                                if (thermalInversion.isInversionActive) {
                                    tr("Stagnation d'air frais au sol", "Cool air pooling at surface")
                                } else {
                                    tr("Brassage atmosphérique normal", "Normal atmospheric mixing")
                                }
                            },
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                            minFontSize = 8.sp,
                            color = ext.textSecondary,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
}

