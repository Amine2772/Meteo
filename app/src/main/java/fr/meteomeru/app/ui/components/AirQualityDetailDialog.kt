package fr.meteomeru.app.ui.components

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
import androidx.compose.material.icons.automirrored.rounded.DirectionsRun
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.meteomeru.app.data.model.AirQuality
import fr.meteomeru.app.ui.theme.LocalExtendedColors
import java.util.Locale

@Composable
fun AirQualityDetailDialog(
    airQuality: AirQuality,
    cityName: String = "Méru",
    onDismiss: () -> Unit
) {
    val ext = LocalExtendedColors.current
    val aqiColor = airQuality.readableBadgeColor(ext.isDark)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(aqiColor.copy(alpha = 0.2f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.HealthAndSafety,
                        contentDescription = null,
                        tint = aqiColor,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = "Qualité de l'Air à $cityName",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    )
                    Text(
                        text = "Indice Européen EEA (EAQI) • Copernicus CAMS",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Main Score Box
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(ext.subtleSurface)
                        .border(1.dp, aqiColor.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
                        .padding(16.dp)
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = if (airQuality.isAvailable) {
                                "Indice : ${airQuality.eaqi} • ${airQuality.levelName}"
                            } else {
                                "Données temporairement indisponibles"
                            },
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                color = aqiColor
                            )
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = airQuality.advice,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (airQuality.isAvailable) {
                    // Pollutant details with verified WHO 2021 short-term guideline references
                    Text(
                        text = "Concentrations horaires (Copernicus CAMS)",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    // Uniform WHO 2021 short-term guideline normalization:
                    // ratio 0.50 = 100% of WHO limit; Amber > 0.40 (80% WHO); Red > 0.70 (140% WHO)
                    PollutantRow(
                        label = "Particules fines (PM2.5)",
                        value = String.format(Locale.FRANCE, "%.1f µg/m³", airQuality.pm25),
                        reference = "Seuil OMS 2021 (24h) : < 15 µg/m³",
                        ratio = (airQuality.pm25 / 30.0).toFloat().coerceIn(0f, 1f)
                    )

                    PollutantRow(
                        label = "Particules (PM10)",
                        value = String.format(Locale.FRANCE, "%.1f µg/m³", airQuality.pm10),
                        reference = "Seuil OMS 2021 (24h) : < 45 µg/m³",
                        ratio = (airQuality.pm10 / 90.0).toFloat().coerceIn(0f, 1f)
                    )

                    PollutantRow(
                        label = "Dioxyde d'azote (NO₂)",
                        value = String.format(Locale.FRANCE, "%.1f µg/m³", airQuality.no2),
                        reference = "Seuil OMS 2021 (24h) : < 25 µg/m³ • Trafic & combustion",
                        ratio = (airQuality.no2 / 50.0).toFloat().coerceIn(0f, 1f)
                    )

                    PollutantRow(
                        label = "Ozone (O₃)",
                        value = String.format(Locale.FRANCE, "%.1f µg/m³", airQuality.o3),
                        reference = "Seuil OMS 2021 (8h) : < 100 µg/m³ • Formé sous ensoleillement",
                        ratio = (airQuality.o3 / 200.0).toFloat().coerceIn(0f, 1f)
                    )

                    PollutantRow(
                        label = "Dioxyde de soufre (SO₂)",
                        value = String.format(Locale.FRANCE, "%.1f µg/m³", airQuality.so2),
                        reference = "Seuil OMS 2021 (24h) : < 40 µg/m³ • Industrie & chauffage",
                        ratio = (airQuality.so2 / 80.0).toFloat().coerceIn(0f, 1f)
                    )
                }

                // Recommendations section
                Text(
                    text = "Recommandations sanitaires",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )

                HealthAdviceItem(
                    icon = Icons.AutoMirrored.Rounded.DirectionsRun,
                    title = "Sport en extérieur",
                    text = when {
                        !airQuality.isAvailable -> "Consultez l'indice local avant un effort prolongé à $cityName."
                        airQuality.eaqi <= 40 -> "Aucune restriction, conditions favorables pour le sport en plein air à $cityName."
                        airQuality.eaqi <= 60 -> "Personnes sensibles : privilégiez des séances modérées loin des axes routiers."
                        else -> "Qualité de l'air dégradée : réduisez l'intensité et la durée des efforts en extérieur."
                    }
                )

                HealthAdviceItem(
                    icon = Icons.Rounded.Home,
                    title = "Aération du domicile",
                    text = "Aérez votre logement au moins 10 minutes par jour à $cityName, idéalement hors heures de pointe routière."
                )

                val uvFormatted = String.format(Locale.FRANCE, "%.1f", airQuality.uvIndex.coerceAtLeast(0.0))
                val uvAdvice = when {
                    airQuality.uvIndex < 0.5 -> "Rayonnement UV nul (nuit ou soleil très bas)."
                    airQuality.uvIndex < 3.0 -> "Rayonnement UV faible : aucune protection particulière requise."
                    airQuality.uvIndex < 6.0 -> "Rayonnement UV modéré : lunettes de soleil et chapeau conseillés à la mi-journée."
                    airQuality.uvIndex < 8.0 -> "Indice UV élevé : protection solaire (SPF 30+) recommandée entre 12h et 16h."
                    airQuality.uvIndex < 11.0 -> "Indice UV très élevé : SPF 50+, ombre et vêtements couvrants indispensables."
                    else -> "Indice UV extrême : évitez toute exposition directe au soleil."
                }
                HealthAdviceItem(
                    icon = Icons.Rounded.WbSunny,
                    title = "Indice UV : $uvFormatted",
                    text = uvAdvice
                )

                Text(
                    text = "Source : Modèle Copernicus CAMS via Open-Meteo • Échelle officielle EEA (EAQI) & lignes directrices OMS 2021.",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("close_aqi_dialog")
            ) {
                Text("Fermer", color = ext.accentCyan, fontWeight = FontWeight.Bold)
            }
        },
        containerColor = ext.dialogBackground,
        shape = RoundedCornerShape(24.dp)
    )
}

@Composable
private fun PollutantRow(
    label: String,
    value: String,
    reference: String,
    ratio: Float
) {
    val ext = LocalExtendedColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(ext.subtleSurface)
            .padding(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.primary
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        LinearProgressIndicator(
            progress = { ratio },
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(CircleShape),
            color = if (ratio > 0.7f) Color(0xFFEF4444) else if (ratio > 0.4f) Color(0xFFF59E0B) else Color(0xFF10B981),
            trackColor = ext.trackBackground
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = reference,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun HealthAdviceItem(
    icon: ImageVector,
    title: String,
    text: String
) {
    val ext = LocalExtendedColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(ext.subtleSurface)
            .padding(10.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = ext.accentCyan,
            modifier = Modifier
                .size(20.dp)
                .padding(top = 2.dp)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column {
            Text(
                text = title,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
