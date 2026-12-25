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
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.meteomeru.app.data.model.AirQuality
import fr.meteomeru.app.ui.theme.LocalExtendedColors
import fr.meteomeru.app.ui.theme.isExpertTerminology
import fr.meteomeru.app.ui.theme.term
import fr.meteomeru.app.ui.util.IosLiquidAlertDialog
import fr.meteomeru.app.ui.util.LocalModalMorphOrigin
import fr.meteomeru.app.util.AppStrings
import fr.meteomeru.app.util.tr
import java.util.Locale

@Composable
fun AirQualityDetailDialog(
    airQuality: AirQuality,
    cityName: String = "Méru",
    onDismiss: () -> Unit,
    morphOrigin: TransformOrigin = LocalModalMorphOrigin.current
) {
    val ext = LocalExtendedColors.current
    val aqiColor = airQuality.readableBadgeColor(ext.isDark)
    IosLiquidAlertDialog(
        onDismissRequest = onDismiss,
        morphOrigin = morphOrigin,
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
                        text = tr("Qualité de l'Air à $cityName", "Air Quality in $cityName"),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = ext.textPrimary
                    )
                    Text(
                        text = term(
                            "Qualité de l'air extérieur • Modèle européen",
                            "Outdoor air quality • European model",
                            "Indice Européen EEA (EAQI) • Copernicus CAMS",
                            "European Air Quality Index (EAQI) • Copernicus CAMS"
                        ),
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
                                tr(
                                    "Indice : ${airQuality.eaqi} • ${airQuality.localizedLevelName()}",
                                    "Index: ${airQuality.eaqi} • ${airQuality.localizedLevelName()}"
                                )
                            } else {
                                tr("Données temporairement indisponibles", "Data temporarily unavailable")
                            },
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                color = aqiColor
                            )
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = airQuality.localizedAdvice(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (airQuality.isAvailable) {
                    // Pollutant details with verified WHO 2021 short-term guideline references
                    Text(
                        text = term(
                            "Mesures de qualité de l'air",
                            "Air quality measurements",
                            "Concentrations horaires (Copernicus CAMS)",
                            "Hourly concentrations (Copernicus CAMS)"
                        ),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    // Uniform WHO 2021 short-term guideline normalization:
                    // ratio 0.50 = 100% of WHO limit; Amber > 0.40 (80% WHO); Red > 0.70 (140% WHO)
                    val isExpert = isExpertTerminology()
                    PollutantRow(
                        label = term("Particules fines", "Fine particles", "Particules fines (PM2.5)", "Fine particles (PM2.5)"),
                        value = if (isExpert) {
                            String.format(AppStrings.locale, "%.1f µg/m³", airQuality.pm25)
                        } else {
                            plainPollutantReading(airQuality.pm25, 15.0)
                        },
                        reference = term(
                            "Seuil OMS (24h) : moins de 15",
                            "WHO limit (24h): below 15",
                            "Seuil OMS 2021 (24h) : < 15 µg/m³",
                            "WHO 2021 limit (24h): < 15 µg/m³"
                        ),
                        ratio = (airQuality.pm25 / 30.0).toFloat().coerceIn(0f, 1f)
                    )

                    PollutantRow(
                        label = term("Poussières", "Dust particles", "Particules (PM10)", "Coarse particles (PM10)"),
                        value = if (isExpert) {
                            String.format(AppStrings.locale, "%.1f µg/m³", airQuality.pm10)
                        } else {
                            plainPollutantReading(airQuality.pm10, 45.0)
                        },
                        reference = term(
                            "Seuil OMS (24h) : moins de 45",
                            "WHO limit (24h): below 45",
                            "Seuil OMS 2021 (24h) : < 45 µg/m³",
                            "WHO 2021 limit (24h): < 45 µg/m³"
                        ),
                        ratio = (airQuality.pm10 / 90.0).toFloat().coerceIn(0f, 1f)
                    )

                    PollutantRow(
                        label = term("Gaz trafic", "Traffic gas", "Dioxyde d'azote (NO₂)", "Nitrogen dioxide (NO₂)"),
                        value = if (isExpert) {
                            String.format(AppStrings.locale, "%.1f µg/m³", airQuality.no2)
                        } else {
                            plainPollutantReading(airQuality.no2, 25.0)
                        },
                        reference = term(
                            "Seuil OMS (24h) : moins de 25 • Trafic & combustion",
                            "WHO limit (24h): below 25 • Traffic & combustion",
                            "Seuil OMS 2021 (24h) : < 25 µg/m³ • Trafic & combustion",
                            "WHO 2021 limit (24h): < 25 µg/m³ • Traffic & combustion"
                        ),
                        ratio = (airQuality.no2 / 50.0).toFloat().coerceIn(0f, 1f)
                    )

                    PollutantRow(
                        label = term("Ozone (air d'été)", "Ozone (summer air)", "Ozone (O₃)", "Ozone (O₃)"),
                        value = if (isExpert) {
                            String.format(AppStrings.locale, "%.1f µg/m³", airQuality.o3)
                        } else {
                            plainPollutantReading(airQuality.o3, 100.0)
                        },
                        reference = term(
                            "Seuil OMS (8h) : moins de 100 • Formé sous ensoleillement",
                            "WHO limit (8h): below 100 • Forms in sunlight",
                            "Seuil OMS 2021 (8h) : < 100 µg/m³ • Formé sous ensoleillement",
                            "WHO 2021 limit (8h): < 100 µg/m³ • Forms in sunlight"
                        ),
                        ratio = (airQuality.o3 / 200.0).toFloat().coerceIn(0f, 1f)
                    )

                    PollutantRow(
                        label = term("Soufre (chauffage & industrie)", "Sulfur (heating & industry)", "Dioxyde de soufre (SO₂)", "Sulfur dioxide (SO₂)"),
                        value = if (isExpert) {
                            String.format(AppStrings.locale, "%.1f µg/m³", airQuality.so2)
                        } else {
                            plainPollutantReading(airQuality.so2, 40.0)
                        },
                        reference = term(
                            "Seuil OMS (24h) : moins de 40 • Industrie & chauffage",
                            "WHO limit (24h): below 40 • Industry & heating",
                            "Seuil OMS 2021 (24h) : < 40 µg/m³ • Industrie & chauffage",
                            "WHO 2021 limit (24h): < 40 µg/m³ • Industry & heating"
                        ),
                        ratio = (airQuality.so2 / 80.0).toFloat().coerceIn(0f, 1f)
                    )
                }

                // Recommendations section
                Text(
                    text = tr("Recommandations sanitaires", "Health recommendations"),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )

                HealthAdviceItem(
                    icon = Icons.AutoMirrored.Rounded.DirectionsRun,
                    title = tr("Sport en extérieur", "Outdoor exercise"),
                    text = when {
                        !airQuality.isAvailable -> tr(
                            "Consultez l'indice local avant un effort prolongé à $cityName.",
                            "Check the local index before prolonged exercise in $cityName."
                        )
                        airQuality.eaqi <= 40 -> tr(
                            "Aucune restriction, conditions favorables pour le sport en plein air à $cityName.",
                            "No restrictions — great conditions for outdoor exercise in $cityName."
                        )
                        airQuality.eaqi <= 60 -> tr(
                            "Personnes sensibles : privilégiez des séances modérées loin des axes routiers.",
                            "Sensitive groups: favor moderate sessions away from major roads."
                        )
                        else -> tr(
                            "Qualité de l'air dégradée : réduisez l'intensité et la durée des efforts en extérieur.",
                            "Poor air quality: reduce the intensity and duration of outdoor exercise."
                        )
                    }
                )

                HealthAdviceItem(
                    icon = Icons.Rounded.Home,
                    title = tr("Aération du domicile", "Home ventilation"),
                    text = tr(
                        "Aérez votre logement au moins 10 minutes par jour à $cityName, idéalement hors heures de pointe routière.",
                        "Ventilate your home for at least 10 minutes a day in $cityName, ideally outside peak traffic hours."
                    )
                )

                val uvAvailable = airQuality.isUvAvailable && airQuality.uvIndex.isFinite()
                val uvFormatted = if (uvAvailable) {
                    String.format(AppStrings.locale, "%.1f", airQuality.uvIndex.coerceAtLeast(0.0))
                } else {
                    tr("N/D", "N/A")
                }
                val uvAdvice = if (!uvAvailable) {
                    tr(
                        "Indice UV momentanément indisponible.",
                        "UV index temporarily unavailable."
                    )
                } else when {
                    airQuality.uvIndex < 0.5 -> tr(
                        "Rayonnement UV nul (nuit ou soleil très bas).",
                        "No UV radiation (night or very low sun)."
                    )
                    airQuality.uvIndex < 3.0 -> tr(
                        "Rayonnement UV faible : aucune protection particulière requise.",
                        "Low UV radiation: no special protection required."
                    )
                    airQuality.uvIndex < 6.0 -> tr(
                        "Rayonnement UV modéré : lunettes de soleil et chapeau conseillés à la mi-journée.",
                        "Moderate UV radiation: sunglasses and a hat recommended at midday."
                    )
                    airQuality.uvIndex < 8.0 -> tr(
                        "Indice UV élevé : protection solaire (SPF 30+) recommandée entre 12h et 16h.",
                        "High UV index: sunscreen (SPF 30+) recommended between 12 PM and 4 PM."
                    )
                    airQuality.uvIndex < 11.0 -> tr(
                        "Indice UV très élevé : SPF 50+, ombre et vêtements couvrants indispensables.",
                        "Very high UV index: SPF 50+, shade, and protective clothing essential."
                    )
                    else -> tr(
                        "Indice UV extrême : évitez toute exposition directe au soleil.",
                        "Extreme UV index: avoid all direct sun exposure."
                    )
                }
                HealthAdviceItem(
                    icon = Icons.Rounded.WbSunny,
                    title = tr("Indice UV : $uvFormatted", "UV Index: $uvFormatted"),
                    text = uvAdvice
                )

                Text(
                    text = term(
                        "Source : Service européen de surveillance de l'air via Open-Meteo • Repères santé OMS 2021.",
                        "Source: European air monitoring service via Open-Meteo • WHO 2021 health guidelines.",
                        "Source : Modèle Copernicus CAMS via Open-Meteo • Échelle officielle EEA (EAQI) & lignes directrices OMS 2021.",
                        "Source: Copernicus CAMS model via Open-Meteo • Official EEA scale (EAQI) & WHO 2021 guidelines."
                    ),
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
                Text(tr("Fermer", "Close"), color = ext.accentCyan, fontWeight = FontWeight.Bold)
            }
        },
        containerColor = ext.dialogBackground,
        shape = RoundedCornerShape(24.dp)
    )
}

@Composable
private fun plainPollutantReading(value: Double, whoLimit: Double): String {
    val formatted = String.format(AppStrings.locale, "%.1f", value)
    val level = when {
        value > whoLimit * 1.4 -> tr("Élevé", "High")
        value > whoLimit * 0.8 -> tr("Modéré", "Moderate")
        else -> tr("Faible", "Low")
    }
    return "$formatted • $level"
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
