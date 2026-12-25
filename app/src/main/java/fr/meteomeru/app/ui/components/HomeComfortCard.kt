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
fun HomeComfortCard(
    current: CurrentConditions,
    hourly: List<HourlyForecast>,
    modifier: Modifier = Modifier
) {
    val units = LocalWeatherUnits.current
    val ext = LocalExtendedColors.current
    val cardBg = ext.cardBackground
    val cardBorder = ext.cardBorder
    val subtleBg = ext.subtleSurface
    val subtleBorder = ext.divider

    val isEn = isEnglish()
    val homeComfort = remember(current, hourly, units, isEn) {
        computeVentilationAndHomeComfort(current, hourly, units)
    }
    // =========================================================================
    // CARTE 1 : CONFORT DOMESTIQUE & ENVELOPPE DU LOGEMENT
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
            .testTag("home_comfort_card")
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
                                .background(ext.accentCyan.copy(alpha = 0.18f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Home,
                                contentDescription = tr("Confort domestique", "Home comfort"),
                                tint = ext.accentCyan,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = term(
                                    "Aération & confort maison",
                                    "Home Ventilation & Comfort",
                                    "Habitat, Aération & Toiture",
                                    "Home, Ventilation & Roof"
                                ),
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.5.sp
                                ),
                                color = ext.textPrimary
                            )
                            Text(
                                text = term(
                                    "Meilleur moment pour aérer & fenêtre de toit",
                                    "Best time to air out & roof window advice",
                                    "Humidité absolue (g/m³), Velux & thermique éolienne",
                                    "Absolute humidity (g/m³), skylights & wind chill loss"
                                ),
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .drawWithCache {
                                val cr = CornerRadius(8.dp.toPx())
                                val bg = homeComfort.badgeColor.copy(alpha = 0.16f)
                                val border = homeComfort.badgeColor.copy(alpha = 0.45f)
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
                            text = "${String.format(AppStrings.locale, "%.1f", homeComfort.absoluteHumidityGm3)} g/m³",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp
                            ),
                            color = homeComfort.badgeColor.readableOnSurface(ext.isDark)
                        )
                    }
                }

                // 1. Conseiller d'aération par Humidité Absolue (g/m³) projeté à 19°C
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .drawWithCache {
                            val cr = CornerRadius(12.dp.toPx())
                            val border = homeComfort.badgeColor.copy(alpha = 0.30f)
                            val sw = 1.dp.toPx()
                            val hs = sw / 2f
                            val tl = androidx.compose.ui.geometry.Offset(hs, hs)
                            val sz = androidx.compose.ui.geometry.Size((size.width - sw).coerceAtLeast(0f), (size.height - sw).coerceAtLeast(0f))
                            val borderStroke = Stroke(width = sw)
                            onDrawBehind {
                                drawRoundRect(color = subtleBg, cornerRadius = cr)
                                drawRoundRect(color = border, topLeft = tl, size = sz, cornerRadius = cr, style = borderStroke)
                            }
                        }
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.WaterDrop,
                            contentDescription = null,
                            tint = homeComfort.badgeColor.readableOnSurface(ext.isDark),
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (current.temperature < 24.0) {
                                tr(
                                    "Conseiller d'aération (Projection à ${WeatherFormatters.formatTemperature(19.0, units.temperature, showUnitSymbol = true)})",
                                    "Ventilation advisor (Projected at ${WeatherFormatters.formatTemperature(19.0, units.temperature, showUnitSymbol = true)})"
                                )
                            } else {
                                tr(
                                    "Conseiller d'aération (Gestion chaleur estivale)",
                                    "Ventilation advisor (Summer heat management)"
                                )
                            },
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 10.5.sp
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = homeComfort.verdictTitle,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.5.sp
                        ),
                        color = homeComfort.badgeColor.readableOnSurface(ext.isDark)
                    )
                    Text(
                        text = homeComfort.verdictDetail,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = 11.sp,
                            lineHeight = 14.5.sp
                        ),
                        color = ext.textSecondary
                    )
                }

                // 2. Alerte Fenêtres de toit & Impact sonore nocturne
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
                            imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                            contentDescription = null,
                            tint = homeComfort.roofWindowColor.readableOnSurface(ext.isDark),
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = tr("Fenêtres de toit & Impact sonore nocturne", "Skylights & overnight rain noise"),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 10.5.sp
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = homeComfort.roofWindowLabel,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.5.sp
                        ),
                        color = homeComfort.roofWindowColor.readableOnSurface(ext.isDark)
                    )
                    Text(
                        text = homeComfort.roofWindowDetail,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = 11.sp,
                            lineHeight = 14.5.sp
                        ),
                        color = ext.textSecondary
                    )
                }

                // 3. Indice de Déperdition Thermique Éolienne
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .drawWithCache {
                            val cr = CornerRadius(12.dp.toPx())
                            val bg = homeComfort.thermalLossColor.copy(alpha = 0.10f)
                            val border = homeComfort.thermalLossColor.copy(alpha = 0.35f)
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
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Thermostat,
                            contentDescription = null,
                            tint = homeComfort.thermalLossColor.readableOnSurface(ext.isDark),
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = homeComfort.thermalLossBadge,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            ),
                            color = homeComfort.thermalLossColor.readableOnSurface(ext.isDark)
                        )
                    }
                    Text(
                        text = homeComfort.thermalLossDetail,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = 11.sp,
                            lineHeight = 14.5.sp
                        ),
                        color = ext.textSecondary
                    )
                }
            }
        }
}

