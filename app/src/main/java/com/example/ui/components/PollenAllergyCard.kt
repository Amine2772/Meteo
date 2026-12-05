package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.LocalFlorist
import androidx.compose.material.icons.rounded.SelfImprovement
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.AirQuality
import com.example.data.model.CityLocation
import com.example.data.model.CurrentConditions
import com.example.data.model.HourlyForecast
import com.example.ui.theme.LocalExtendedColors
import com.example.ui.theme.LocalWeatherUnits
import com.example.ui.theme.WeatherCyan
import com.example.ui.util.WeatherFormatters
import com.example.util.WeatherUnits
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.max
import kotlin.math.roundToInt

@Immutable
data class PollenTaxonReading(
    val id: String,
    val nameFr: String,
    val simpleCategory: String,
    val grainsPerM3: Double,
    val riskScore: Int, // 0 to 5
    val riskLabel: String,
    val color: Color,
    val simpleExplanation: String
)

@Immutable
data class PollenSituationAssessment(
    val overallRaepIndex: Int, // 1 to 5
    val overallRiskLabel: String,
    val overallColor: Color,
    val dominantAllergenName: String,
    val dominantGrains: Double,
    val isLiveCamsData: Boolean,
    val sourceName: String,
    val sourceSubtitle: String,
    val taxa: List<PollenTaxonReading>,
    val situationHeadline: String,
    val weatherSimpleExplanation: String,
    val eyesSummary: String,
    val eyesSymptoms: List<String>,
    val respiratorySummary: String,
    val respiratorySymptoms: List<String>,
    val bodySummary: String,
    val bodySymptoms: List<String>,
    val simpleTips: List<String>,
    val bestVentilationWindow: String
)

object PollenHealthAnalyzer {

    fun analyze(
        airQuality: AirQuality,
        current: CurrentConditions,
        hourly: List<HourlyForecast>,
        city: CityLocation = CityLocation.MERU,
        monthOverride: Int? = null,
        hasActiveAlert: Boolean = false,
        units: WeatherUnits = WeatherUnits()
    ): PollenSituationAssessment {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("Europe/Paris"))
        val month = monthOverride ?: (cal.get(Calendar.MONTH) + 1)
        val dayOfMonth = if (monthOverride != null) 15 else cal.get(Calendar.DAY_OF_MONTH)

        val isRainingNow = current.precipitation > 0.2 || current.weatherCode in listOf(51, 53, 55, 61, 63, 65, 80, 81, 82)
        val isThunderstorm = current.weatherCode in listOf(95, 96, 99) || hourly.take(6).any { it.weatherCode in listOf(95, 96, 99) }
        val weatherFactor = when {
            isRainingNow && !isThunderstorm -> 0.35
            current.humidity > 85 && current.windSpeed < 10.0 -> 0.60
            current.windSpeed >= 25.0 && !isRainingNow -> 1.35
            current.temperature >= 18.0 && current.humidity < 65 -> 1.20
            else -> 1.0
        }

        val hasNonNullCams = listOf(
            airQuality.grassPollen,
            airQuality.birchPollen,
            airQuality.alderPollen,
            airQuality.mugwortPollen,
            airQuality.olivePollen,
            airQuality.ragweedPollen
        ).any { it != null }

        val rawCamsSum = (airQuality.grassPollen ?: 0.0) +
            (airQuality.birchPollen ?: 0.0) +
            (airQuality.alderPollen ?: 0.0) +
            (airQuality.mugwortPollen ?: 0.0) +
            (airQuality.olivePollen ?: 0.0) +
            (airQuality.ragweedPollen ?: 0.0)

        val seasonalBase = getSeasonalBaselineForFrance(month, dayOfMonth, city.latitude)
        // Out of pollination season (mid-October through January), cap residual summer herb pollen (Ambroisie & Armoise)
        val isOutOfSummerHerbSeason = month in listOf(11, 12, 1, 2, 3) || (month == 10 && dayOfMonth >= 5)

        val grassGrains = resolveTaxonGrains(airQuality.grassPollen, seasonalBase.grass, rawCamsSum, weatherFactor)
            .let { if (month in listOf(10, 11, 12, 1)) it.coerceAtMost(2.0) else it }
        val birchGrains = resolveTaxonGrains(airQuality.birchPollen, seasonalBase.birch, rawCamsSum, weatherFactor)
        val ragweedGrains = resolveTaxonGrains(airQuality.ragweedPollen, seasonalBase.ragweed, rawCamsSum, weatherFactor)
            .let { if (isOutOfSummerHerbSeason) it.coerceAtMost(0.2) else it }
        val alderGrains = resolveTaxonGrains(airQuality.alderPollen, seasonalBase.alder, rawCamsSum, weatherFactor)
        val mugwortGrains = resolveTaxonGrains(airQuality.mugwortPollen, seasonalBase.mugwort, rawCamsSum, weatherFactor)
            .let { if (isOutOfSummerHerbSeason) it.coerceAtMost(0.2) else it }
        val oliveAshGrains = resolveTaxonGrains(airQuality.olivePollen, seasonalBase.oliveAsh, rawCamsSum, weatherFactor)

        val taxa = listOf(
            buildTaxonReading(
                id = "grass",
                nameFr = "Graminées",
                simpleCategory = "Herbes & prés",
                grains = grassGrains,
                lowThreshold = 4.0,
                modThreshold = 18.0,
                highThreshold = 50.0,
                veryHighThreshold = 100.0,
                simpleExplanation = "Le pollen n°1 du « rhume des foins » (hautes herbes, prairies et jardins)."
            ),
            buildTaxonReading(
                id = "birch",
                nameFr = "Bouleau",
                simpleCategory = "Arbres & Parcs",
                grains = birchGrains,
                lowThreshold = 8.0,
                modThreshold = 35.0,
                highThreshold = 90.0,
                veryHighThreshold = 180.0,
                simpleExplanation = "Très présent au printemps près des bois, fait vite piquer les yeux et le nez."
            ),
            buildTaxonReading(
                id = "ragweed",
                nameFr = "Ambroisie",
                simpleCategory = "Plantes d'été",
                grains = ragweedGrains,
                lowThreshold = 1.5,
                modThreshold = 5.0,
                highThreshold = 15.0,
                veryHighThreshold = 40.0,
                simpleExplanation = if (isOutOfSummerHerbSeason) {
                    "Saison de pollinisation terminée en octobre (active en août et septembre)."
                } else {
                    "Très allergisant en fin d'été (août-septembre), même en petite quantité."
                }
            ),
            buildTaxonReading(
                id = "mugwort",
                nameFr = "Armoise",
                simpleCategory = "Herbes d'été",
                grains = mugwortGrains,
                lowThreshold = 3.0,
                modThreshold = 12.0,
                highThreshold = 30.0,
                veryHighThreshold = 60.0,
                simpleExplanation = if (isOutOfSummerHerbSeason) {
                    "Saison de pollinisation terminée à cette période de l'automne."
                } else {
                    "Plante des chemins et bords de champs, active de juillet à septembre."
                }
            ),
            buildTaxonReading(
                id = "alder",
                nameFr = "Aulne & Noisetier",
                simpleCategory = "Arbres précoces",
                grains = alderGrains,
                lowThreshold = 10.0,
                modThreshold = 40.0,
                highThreshold = 100.0,
                veryHighThreshold = 200.0,
                simpleExplanation = "Les premiers pollens de l'année dès la fin de l'hiver (janvier-mars)."
            ),
            buildTaxonReading(
                id = "olive_ash",
                nameFr = "Frêne & Olivier",
                simpleCategory = "Arbres & Forêts",
                grains = oliveAshGrains,
                lowThreshold = 10.0,
                modThreshold = 45.0,
                highThreshold = 110.0,
                veryHighThreshold = 220.0,
                simpleExplanation = "Fréquent dans les forêts et parcs au printemps."
            )
        )

        val dominantTaxon = taxa.maxByOrNull { it.riskScore * 1000.0 + it.grainsPerM3 } ?: taxa.first()
        val maxTaxonRaep = taxa.maxOf { it.riskScore }

        val hasMoldWeather = month in 9..11 && current.humidity >= 75 && current.temperature >= 8.0
        val rawOverallRaep = max(maxTaxonRaep, 1)
        val hasPollutionAmplification = (airQuality.o3 >= 80.0 || airQuality.pm25 >= 20.0) && maxTaxonRaep >= 2
        val overallRaep = if (hasPollutionAmplification && rawOverallRaep in 2..4) {
            (rawOverallRaep + 1).coerceAtMost(5)
        } else {
            rawOverallRaep.coerceIn(1, 5)
        }

        val (overallLabel, overallColor) = when (overallRaep) {
            1 -> "Faible" to Color(0xFF10B981)
            2 -> "Modéré" to Color(0xFF38BDF8)
            3 -> "Moyen" to Color(0xFFFBBF24)
            4 -> "Élevé" to Color(0xFFF97316)
            else -> "Très élevé" to Color(0xFFEF4444)
        }

        val situationHeadline = when {
            isThunderstorm && maxTaxonRaep >= 2 -> "Temps orageux à ${city.name} : l'humidité fragmente le pollen en fines particules"
            isRainingNow -> "Bonne nouvelle à ${city.name} : la pluie nettoie l'air et plaque les particules au sol"
            overallRaep >= 4 -> "Beaucoup de pollen dans l'air à ${city.name} (${dominantTaxon.nameFr})"
            overallRaep == 3 -> "Présence notable de pollen à ${city.name} : gêne possible si vous êtes sensible"
            overallRaep == 2 -> "Niveau de pollen modéré à ${city.name} : air plutôt calme sauf pour les personnes très allergiques"
            else -> "Fin de saison pollinique à ${city.name} : très peu de pollen dans l'air aujourd'hui"
        }

        val isAdverseForGoingOut = hasActiveAlert || !current.isDay || current.windSpeed >= 35.0 || current.windGusts >= 40.0
        val weatherSimpleExplanation = when {
            isThunderstorm && maxTaxonRaep >= 2 -> "Avant et pendant un orage, le vent soulève le pollen et l'humidité le casse en minuscules morceaux plus faciles à respirer."
            isRainingNow && isAdverseForGoingOut -> "L'eau de pluie alourdit les grains de pollen et les fait tomber au sol : c'est un bon moment pour aérer brièvement votre intérieur sans faire entrer de pollen."
            isRainingNow -> "L'eau de pluie alourdit les grains de pollen et les fait tomber au sol : c'est le moment où l'air est le plus agréable pour sortir ou aérer."
            hasMoldWeather && maxTaxonRaep <= 1 -> "La saison des pollens d'été (armoise, ambroisie) est terminée. Seule l'humidité d'automne (${current.humidity}%) favorise les spores de moisissures (feuilles mortes, sous-bois)."
            current.windSpeed >= 22.0 && maxTaxonRaep >= 2 -> "Avec ${WeatherFormatters.formatWindSpeed(current.windSpeed, units.windSpeed)} de vent aujourd'hui, les grains de pollen volent facilement et restent en suspension dans l'air."
            else -> "Avec ${WeatherFormatters.formatTemperature(current.temperature, units.temperature, showUnitSymbol = true)} et un vent de ${WeatherFormatters.formatWindSpeed(current.windSpeed, units.windSpeed)}, la concentration de pollen reste ${overallLabel.lowercase(Locale.FRANCE)}."
        }

        val eyesSummary = "Les Yeux : pourquoi ça pique et ça pleure ?"
        val eyesSymptoms = listOf(
            "Le pollen se colle sur l'humidité de l'œil : les yeux piquent, grattent, deviennent rouges ou pleurent tout seuls pour essayer de se rincer.",
            "Conseil simple : évitez de vous frotter les yeux (ça écrase le pollen et gratte encore plus), rincez-les plutôt à l'eau claire ou au sérum."
        )

        val respiratorySummary = "Le Nez & la Gorge : pourquoi on éternue ?"
        val respiratorySymptoms = listOf(
            "Le nez sert de filtre : dès qu'il capte du pollen, il déclenche des éternuements en série, le nez qui coule clair ou qui se bouche.",
            "Le fond de la gorge et le palais peuvent chatouiller, avec parfois une petite toux sèche quand on respire fort dehors."
        )

        val bodySummary = "Le Corps & la Forme : pourquoi ça fatigue ?"
        val bodySymptoms = listOf(
            "Quand le corps se défend contre les allergènes, il dépense de l'énergie : on peut ressentir un vrai « coup de barre » ou avoir la tête lourde.",
            "Le nez bouché la nuit gêne aussi le sommeil, ce qui donne l'impression d'être moins reposé au réveil."
        )

        val bestVentilation = when {
            isRainingNow -> "Maintenant (la pluie nettoie l'air)"
            current.isDay -> "Tôt le matin (avant 9h) ou le soir (après 20h30)"
            else -> "Maintenant (air nocturne calme)"
        }

        val simpleTips = listOf(
            "Portez des lunettes dehors par temps venteux : elles font écran et protègent vos yeux des allergènes.",
            "Rincez vos cheveux le soir avant de dormir en période pollinique.",
            "Aérez la maison au bon moment : $bestVentilation.",
            "Si vos yeux grattent, quelques gouttes de sérum physiologique frais soulagent immédiatement."
        )

        return PollenSituationAssessment(
            overallRaepIndex = overallRaep,
            overallRiskLabel = overallLabel,
            overallColor = overallColor,
            dominantAllergenName = if (maxTaxonRaep == 0) "Aucun (fin de saison)" else dominantTaxon.nameFr,
            dominantGrains = dominantTaxon.grainsPerM3,
            isLiveCamsData = hasNonNullCams,
            sourceName = "Copernicus CAMS & Atmo France",
            sourceSubtitle = "Surveillance aérobiologique européenne Copernicus CAMS & Atmo France",
            taxa = taxa,
            situationHeadline = situationHeadline,
            weatherSimpleExplanation = weatherSimpleExplanation,
            eyesSummary = eyesSummary,
            eyesSymptoms = eyesSymptoms,
            respiratorySummary = respiratorySummary,
            respiratorySymptoms = respiratorySymptoms,
            bodySummary = bodySummary,
            bodySymptoms = bodySymptoms,
            simpleTips = simpleTips,
            bestVentilationWindow = bestVentilation
        )
    }

    private data class SeasonalBaseline(
        val grass: Double,
        val birch: Double,
        val ragweed: Double,
        val mugwort: Double,
        val alder: Double,
        val oliveAsh: Double
    )

    private fun getSeasonalBaselineForFrance(month: Int, dayOfMonth: Int, latitude: Double): SeasonalBaseline {
        val southFactor = if (latitude < 45.5) 1.25 else 1.0
        return when (month) {
            1 -> SeasonalBaseline(0.2, 0.0, 0.0, 0.0, 14.0 * southFactor, 0.5)
            2 -> SeasonalBaseline(0.5, 4.0, 0.0, 0.0, 38.0 * southFactor, 6.0)
            3 -> SeasonalBaseline(3.0, 42.0, 0.0, 0.0, 28.0, 32.0)
            4 -> SeasonalBaseline(16.0, 85.0, 0.0, 0.0, 6.0, 55.0)
            5 -> SeasonalBaseline(64.0, 18.0, 0.0, 0.5, 1.0, 28.0 * southFactor)
            6 -> SeasonalBaseline(82.0, 3.0, 0.5, 4.0, 0.0, 12.0 * southFactor)
            7 -> SeasonalBaseline(36.0, 0.5, 4.0 * southFactor, 18.0, 0.0, 1.0)
            8 -> SeasonalBaseline(14.0, 0.0, 19.0 * southFactor, 24.0, 0.0, 0.0)
            9 -> SeasonalBaseline(5.0, 0.0, 12.0 * southFactor, 8.0, 0.0, 0.0)
            10 -> if (dayOfMonth < 5) {
                SeasonalBaseline(1.8, 0.0, 0.8 * southFactor, 0.8, 0.0, 0.0)
            } else {
                // Mid & late October: ragweed and mugwort pollination is over across France
                SeasonalBaseline(1.2, 0.0, 0.0, 0.0, 0.0, 0.0)
            }
            11 -> SeasonalBaseline(0.4, 0.0, 0.0, 0.0, 0.0, 0.0)
            else -> SeasonalBaseline(0.2, 0.0, 0.0, 0.0, 2.0 * southFactor, 0.0)
        }
    }

    private fun resolveTaxonGrains(
        camsValue: Double?,
        seasonalBaseline: Double,
        rawCamsSum: Double,
        weatherFactor: Double
    ): Double {
        return when {
            camsValue != null && camsValue > 0.05 -> (camsValue * 10.0).roundToInt() / 10.0
            camsValue != null && rawCamsSum > 0.5 -> (camsValue * 10.0).roundToInt() / 10.0
            else -> ((seasonalBaseline * weatherFactor) * 10.0).roundToInt() / 10.0
        }
    }

    private fun buildTaxonReading(
        id: String,
        nameFr: String,
        simpleCategory: String,
        grains: Double,
        lowThreshold: Double,
        modThreshold: Double,
        highThreshold: Double,
        veryHighThreshold: Double,
        simpleExplanation: String
    ): PollenTaxonReading {
        val (score, label, color) = when {
            grains < 0.3 -> Triple(0, "Aucun", Color(0xFF10B981))
            grains < lowThreshold -> Triple(1, "Faible", Color(0xFF10B981))
            grains < modThreshold -> Triple(2, "Modéré", Color(0xFF38BDF8))
            grains < highThreshold -> Triple(3, "Moyen", Color(0xFFFBBF24))
            grains < veryHighThreshold -> Triple(4, "Élevé", Color(0xFFF97316))
            else -> Triple(5, "Fort", Color(0xFFEF4444))
        }
        return PollenTaxonReading(
            id = id,
            nameFr = nameFr,
            simpleCategory = simpleCategory,
            grainsPerM3 = grains,
            riskScore = score,
            riskLabel = label,
            color = color,
            simpleExplanation = simpleExplanation
        )
    }

    fun formatGrains(grains: Double): String {
        return if (grains >= 10.0 || grains == grains.roundToInt().toDouble()) {
            grains.roundToInt().toString()
        } else {
            String.format(Locale.FRANCE, "%.1f", grains)
        }
    }
}

@Composable
fun PollenAllergyCard(
    airQuality: AirQuality,
    current: CurrentConditions,
    hourly: List<HourlyForecast>,
    city: CityLocation,
    hasActiveAlert: Boolean = false,
    modifier: Modifier = Modifier
) {
    val units = LocalWeatherUnits.current
    val ext = LocalExtendedColors.current
    val cardBg = ext.cardBackground
    val cardBorder = ext.cardBorder
    val summaryTailBg = if (ext.isDark) Color(0xFF0F1E36).copy(alpha = 0.65f) else ext.cardElevated.copy(alpha = 0.85f)

    val assessment = remember(airQuality, current, hourly, city, hasActiveAlert, units) {
        PollenHealthAnalyzer.analyze(
            airQuality = airQuality,
            current = current,
            hourly = hourly,
            city = city,
            hasActiveAlert = hasActiveAlert,
            units = units
        )
    }

    val isOutOfSeasonLowRisk = assessment.overallRaepIndex <= 1
    var isExpandedInLowSeason by androidx.compose.runtime.saveable.rememberSaveable(city.id, isOutOfSeasonLowRisk) { mutableStateOf(!isOutOfSeasonLowRisk) }
    var showDetailDialog by remember { mutableStateOf(false) }
    var showBodyEffects by androidx.compose.runtime.saveable.rememberSaveable(city.id) { mutableStateOf(false) }
    var showSimpleTips by androidx.compose.runtime.saveable.rememberSaveable(city.id) { mutableStateOf(false) }

    // Top 3 most relevant pollens to keep the card super clean & mainstream
    val mainTaxa = remember(assessment.taxa) {
        assessment.taxa.sortedByDescending { it.riskScore * 100.0 + it.grainsPerM3 }.take(3)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .drawWithCache {
                val cornerRadius = CornerRadius(22.dp.toPx())
                val strokeWidth = 1.dp.toPx()
                val hs = strokeWidth / 2f
                val tl = androidx.compose.ui.geometry.Offset(hs, hs)
                val sz = androidx.compose.ui.geometry.Size(size.width - strokeWidth, size.height - strokeWidth)
                onDrawBehind {
                    drawRoundRect(color = cardBg, cornerRadius = cornerRadius)
                    drawRoundRect(
                        color = cardBorder,
                        topLeft = tl,
                        size = sz,
                        cornerRadius = cornerRadius,
                        style = Stroke(width = strokeWidth)
                    )
                }
            }
            .testTag("pollen_allergy_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(13.dp)
        ) {
            // 1. HEADER SIMPLE & CLAIR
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
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(assessment.overallColor.copy(alpha = 0.18f))
                            .border(1.dp, assessment.overallColor.copy(alpha = 0.45f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.LocalFlorist,
                            contentDescription = "Pollens et Allergies",
                            tint = assessment.overallColor,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        AutoResizedText(
                            text = "Pollens & Allergies",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp
                            ),
                            minFontSize = 12.sp,
                            color = ext.textPrimary
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.Verified,
                                contentDescription = "Source fiable",
                                tint = ext.accentCyan,
                                modifier = Modifier.size(12.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            AutoResizedText(
                                text = "Copernicus CAMS & Atmo",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Medium
                                ),
                                minFontSize = 8.sp,
                                color = ext.accentCyan,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.width(6.dp))

                Surface(
                    onClick = { showDetailDialog = true },
                    shape = RoundedCornerShape(10.dp),
                    color = ext.pillBackground,
                    modifier = Modifier.testTag("pollen_details_button")
                ) {
                    AutoResizedText(
                        text = "Tous les pollens",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 10.5.sp
                        ),
                        minFontSize = 8.5.sp,
                        color = ext.accentCyan,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                    )
                }
            }

            // 2. RÉSUMÉ DE LA SITUATION DU JOUR (SIMPLE & VISUEL)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .drawWithCache {
                        val cr = CornerRadius(16.dp.toPx())
                        val sw = 1.dp.toPx()
                        val hs = sw / 2f
                        val tl = androidx.compose.ui.geometry.Offset(hs, hs)
                        val sz = androidx.compose.ui.geometry.Size(size.width - sw, size.height - sw)
                        val summaryBrush = Brush.horizontalGradient(
                            colors = listOf(
                                assessment.overallColor.copy(alpha = 0.18f),
                                summaryTailBg
                            )
                        )
                        val borderColor = assessment.overallColor.copy(alpha = 0.35f)
                        onDrawBehind {
                            drawRoundRect(brush = summaryBrush, cornerRadius = cr)
                            drawRoundRect(color = borderColor, topLeft = tl, size = sz, cornerRadius = cr, style = Stroke(width = sw))
                        }
                    }
                    .padding(14.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Box(
                            modifier = Modifier
                                .drawWithCache {
                                    val cr = CornerRadius(8.dp.toPx())
                                    val bg = assessment.overallColor.copy(alpha = 0.24f)
                                    onDrawBehind {
                                        drawRoundRect(color = bg, cornerRadius = cr)
                                    }
                                }
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = "Risque ${assessment.overallRiskLabel}",
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                ),
                                color = assessment.overallColor
                            )
                        }

                        Text(
                            text = "Principal : ${assessment.dominantAllergenName}",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.5.sp
                            ),
                            color = ext.textPrimary
                        )
                    }

                    Text(
                        text = assessment.situationHeadline,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            lineHeight = 18.sp
                        ),
                        color = ext.textPrimary
                    )

                    Text(
                        text = assessment.weatherSimpleExplanation,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = 12.sp,
                            lineHeight = 16.5.sp
                        ),
                        color = ext.textSecondary
                    )

                    if (isOutOfSeasonLowRisk) {
                        val lowSeasonChevronRotation = androidx.compose.animation.core.animateFloatAsState(
                            targetValue = if (isExpandedInLowSeason) 180f else 0f,
                            animationSpec = androidx.compose.animation.core.spring(
                                dampingRatio = 0.80f,
                                stiffness = androidx.compose.animation.core.Spring.StiffnessMedium
                            ),
                            label = "pollen_low_season_chevron"
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(ext.pillBackground)
                                .clickable { isExpandedInLowSeason = !isExpandedInLowSeason }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            AutoResizedText(
                                text = if (isExpandedInLowSeason) {
                                    "Mode détaillé actif • Replier hors saison"
                                } else {
                                    "Mode compact hors saison • Voir les 3 familles & conseils"
                                },
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                minFontSize = 8.5.sp,
                                color = ext.accentCyan,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Icon(
                                imageVector = Icons.Rounded.ExpandMore,
                                contentDescription = if (isExpandedInLowSeason) "Replier" else "Déplier",
                                tint = ext.accentCyan,
                                modifier = Modifier
                                    .size(16.dp)
                                    .graphicsLayer { rotationZ = lowSeasonChevronRotation.value }
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = isExpandedInLowSeason,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(13.dp)) {
                    // 3. LES 3 GRANDES FAMILLES DU MOMENT EN UN COUP D'ŒIL
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        mainTaxa.forEach { taxon ->
                            SimplePollenPill(
                                taxon = taxon,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

            // 4. COMMENT VOS YEUX ET VOTRE CORPS PEUVENT RÉAGIR (ACCORDÉON REPLIÉ PAR DÉFAUT AVEC ANIMATION MODERNE)
            val bodyEffectsArrowRotationState = animateFloatAsState(
                targetValue = if (showBodyEffects) 180f else 0f,
                animationSpec = spring(
                    dampingRatio = 0.80f,
                    stiffness = Spring.StiffnessMedium
                ),
                label = "body_effects_arrow_rotation"
            )
            val bodyEffectsBgState = animateColorAsState(
                targetValue = if (showBodyEffects) Color(0xFF38BDF8).copy(alpha = 0.10f) else ext.subtleSurface,
                animationSpec = tween(200),
                label = "body_effects_bg"
            )
            val bodyEffectsBorderState = animateColorAsState(
                targetValue = if (showBodyEffects) Color(0xFF38BDF8).copy(alpha = 0.42f) else ext.divider,
                animationSpec = tween(200),
                label = "body_effects_border"
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .drawWithCache {
                        val cr = CornerRadius(14.dp.toPx(), 14.dp.toPx())
                        val sw = 1.dp.toPx()
                        val hs = sw / 2f
                        val stroke = Stroke(width = sw)
                        val tl = androidx.compose.ui.geometry.Offset(hs, hs)
                        val sz = androidx.compose.ui.geometry.Size(size.width - sw, size.height - sw)
                        onDrawBehind {
                            drawRoundRect(color = bodyEffectsBgState.value, cornerRadius = cr)
                            drawRoundRect(
                                color = bodyEffectsBorderState.value,
                                topLeft = tl,
                                size = sz,
                                cornerRadius = cr,
                                style = stroke
                            )
                        }
                    }
                    .clickable { showBodyEffects = !showBodyEffects }
                    .testTag("toggle_pollen_body_effects_button")
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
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
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF38BDF8).copy(alpha = if (showBodyEffects) 0.25f else 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Visibility,
                                    contentDescription = null,
                                    tint = ext.accentCyan,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            AutoResizedText(
                                text = "Effets possibles sur les yeux et le corps",
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                ),
                                minFontSize = 9.5.sp,
                                color = ext.textPrimary,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(
                                    if (showBodyEffects) ext.accentCyan.copy(alpha = 0.22f)
                                    else ext.pillBackground
                                )
                                .border(
                                    width = 1.dp,
                                    color = if (showBodyEffects) ext.accentCyan.copy(alpha = 0.50f) else ext.cardBorder,
                                    shape = CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ExpandMore,
                                contentDescription = if (showBodyEffects) "Réduire" else "Ouvrir",
                                tint = ext.accentCyan,
                                modifier = Modifier
                                    .size(18.dp)
                                    .graphicsLayer { rotationZ = bodyEffectsArrowRotationState.value }
                            )
                        }
                    }

                    AnimatedVisibility(
                        visible = showBodyEffects,
                        enter = fadeIn(animationSpec = tween(180)) +
                                expandVertically(
                                    animationSpec = tween(180, easing = androidx.compose.animation.core.FastOutSlowInEasing),
                                    expandFrom = Alignment.Top
                                ),
                        exit = fadeOut(animationSpec = tween(130)) +
                               shrinkVertically(
                                   animationSpec = tween(150, easing = androidx.compose.animation.core.FastOutSlowInEasing),
                                   shrinkTowards = Alignment.Top
                               )
                    ) {
                        Column(
                            modifier = Modifier.padding(top = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SimpleBodyReactionRow(
                                icon = Icons.Rounded.Visibility,
                                accentColor = Color(0xFF38BDF8),
                                title = assessment.eyesSummary,
                                lines = assessment.eyesSymptoms
                            )

                            SimpleBodyReactionRow(
                                icon = Icons.Rounded.HealthAndSafety,
                                accentColor = Color(0xFFFBBF24),
                                title = assessment.respiratorySummary,
                                lines = assessment.respiratorySymptoms
                            )

                            SimpleBodyReactionRow(
                                icon = Icons.Rounded.SelfImprovement,
                                accentColor = Color(0xFFA78BFA),
                                title = assessment.bodySummary,
                                lines = assessment.bodySymptoms
                            )
                        }
                    }
                }
            }

            // 5. BONS RÉFLEXES DU JOUR (DÉPLIABLE AVEC ANIMATION MODERNE)
            val tipsArrowRotationState = animateFloatAsState(
                targetValue = if (showSimpleTips) 180f else 0f,
                animationSpec = spring(
                    dampingRatio = 0.80f,
                    stiffness = Spring.StiffnessMedium
                ),
                label = "tips_arrow_rotation"
            )
            val tipsBgState = animateColorAsState(
                targetValue = if (showSimpleTips) Color(0xFF10B981).copy(alpha = 0.10f) else ext.subtleSurface,
                animationSpec = tween(200),
                label = "tips_bg"
            )
            val tipsBorderState = animateColorAsState(
                targetValue = if (showSimpleTips) Color(0xFF10B981).copy(alpha = 0.42f) else ext.divider,
                animationSpec = tween(200),
                label = "tips_border"
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .drawWithCache {
                        val cr = CornerRadius(14.dp.toPx(), 14.dp.toPx())
                        val sw = 1.dp.toPx()
                        val hs = sw / 2f
                        val stroke = Stroke(width = sw)
                        val tl = androidx.compose.ui.geometry.Offset(hs, hs)
                        val sz = androidx.compose.ui.geometry.Size(size.width - sw, size.height - sw)
                        onDrawBehind {
                            drawRoundRect(color = tipsBgState.value, cornerRadius = cr)
                            drawRoundRect(
                                color = tipsBorderState.value,
                                topLeft = tl,
                                size = sz,
                                cornerRadius = cr,
                                style = stroke
                            )
                        }
                    }
                    .clickable { showSimpleTips = !showSimpleTips }
                    .testTag("toggle_pollen_tips_button")
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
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
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF10B981).copy(alpha = if (showSimpleTips) 0.25f else 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Shield,
                                    contentDescription = null,
                                    tint = Color(0xFF10B981),
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            AutoResizedText(
                                text = "Conseils simples pour vous protéger",
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                ),
                                minFontSize = 9.5.sp,
                                color = ext.textPrimary,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(
                                    if (showSimpleTips) Color(0xFF10B981).copy(alpha = 0.22f)
                                    else ext.pillBackground
                                )
                                .border(
                                    width = 1.dp,
                                    color = if (showSimpleTips) Color(0xFF10B981).copy(alpha = 0.50f) else ext.cardBorder,
                                    shape = CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ExpandMore,
                                contentDescription = if (showSimpleTips) "Réduire" else "Ouvrir",
                                tint = if (showSimpleTips) Color(0xFF10B981) else ext.accentCyan,
                                modifier = Modifier
                                    .size(18.dp)
                                    .graphicsLayer { rotationZ = tipsArrowRotationState.value }
                            )
                        }
                    }

                    AnimatedVisibility(
                        visible = showSimpleTips,
                        enter = fadeIn(animationSpec = tween(180)) +
                                expandVertically(
                                    animationSpec = tween(180, easing = androidx.compose.animation.core.FastOutSlowInEasing),
                                    expandFrom = Alignment.Top
                                ),
                        exit = fadeOut(animationSpec = tween(130)) +
                               shrinkVertically(
                                   animationSpec = tween(150, easing = androidx.compose.animation.core.FastOutSlowInEasing),
                                   shrinkTowards = Alignment.Top
                               )
                    ) {
                        Column(
                            modifier = Modifier.padding(top = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            assessment.simpleTips.forEach { tip ->
                                Row(verticalAlignment = Alignment.Top) {
                                    Text(
                                        text = "• ",
                                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                                        color = Color(0xFF10B981)
                                    )
                                    Text(
                                        text = tip,
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontSize = 11.5.sp,
                                            lineHeight = 16.sp
                                        ),
                                        color = ext.textSecondary
                                    )
                                }
                            }
                        }
                    }
                }
            }
                }
            }
        }
    }

    if (showDetailDialog) {
        PollenDetailDialog(
            assessment = assessment,
            cityName = city.name,
            onDismiss = { showDetailDialog = false }
        )
    }
}

@Composable
private fun SimplePollenPill(
    taxon: PollenTaxonReading,
    modifier: Modifier = Modifier
) {
    val ext = LocalExtendedColors.current
    val pillBg = ext.subtleSurface
    Box(
        modifier = modifier
            .drawWithCache {
                val cr = CornerRadius(12.dp.toPx())
                val border = taxon.color.copy(alpha = 0.28f)
                val sw = 1.dp.toPx()
                onDrawBehind {
                    drawRoundRect(color = pillBg, cornerRadius = cr)
                    drawRoundRect(color = border, cornerRadius = cr, style = Stroke(width = sw))
                }
            }
            .padding(horizontal = 8.dp, vertical = 10.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            AutoResizedText(
                text = taxon.nameFr,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.5.sp
                ),
                minFontSize = 9.sp,
                color = ext.textPrimary,
                maxLines = 1,
                softWrap = false
            )
            AutoResizedText(
                text = taxon.simpleCategory,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                minFontSize = 7.5.sp,
                color = ext.textSecondary,
                maxLines = 1,
                softWrap = false
            )
            Box(
                modifier = Modifier
                    .drawWithCache {
                        val cr = CornerRadius(6.dp.toPx())
                        val bg = taxon.color.copy(alpha = 0.18f)
                        onDrawBehind {
                            drawRoundRect(color = bg, cornerRadius = cr)
                        }
                    }
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            ) {
                AutoResizedText(
                    text = taxon.riskLabel,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.5.sp
                    ),
                    minFontSize = 8.5.sp,
                    color = taxon.color,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

@Composable
private fun SimpleBodyReactionRow(
    icon: ImageVector,
    accentColor: Color,
    title: String,
    lines: List<String>
) {
    val ext = LocalExtendedColors.current
    val rowBg = ext.subtleSurface
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .drawWithCache {
                val cr = CornerRadius(14.dp.toPx())
                val border = accentColor.copy(alpha = 0.25f)
                val sw = 1.dp.toPx()
                onDrawBehind {
                    drawRoundRect(color = rowBg, cornerRadius = cr)
                    drawRoundRect(color = border, cornerRadius = cr, style = Stroke(width = sw))
                }
            }
            .padding(12.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(accentColor.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(14.dp)
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.5.sp
                    ),
                    color = accentColor
                )
            }

            lines.forEach { line ->
                Text(
                    text = line,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp
                    ),
                    color = ext.textSecondary
                )
            }
        }
    }
}

@Composable
fun PollenDetailDialog(
    assessment: PollenSituationAssessment,
    cityName: String,
    onDismiss: () -> Unit
) {
    val ext = LocalExtendedColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(assessment.overallColor.copy(alpha = 0.2f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.LocalFlorist,
                        contentDescription = null,
                        tint = assessment.overallColor,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = "Pollens à $cityName",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = ext.textPrimary
                    )
                    Text(
                        text = assessment.sourceSubtitle,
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
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                assessment.taxa.forEach { taxon ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(ext.subtleSurface)
                            .border(1.dp, taxon.color.copy(alpha = 0.3f), RoundedCornerShape(12.dp))
                            .padding(11.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${taxon.nameFr} (${taxon.simpleCategory})",
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = taxon.riskLabel,
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                                    color = taxon.color
                                )
                            }
                            LinearProgressIndicator(
                                progress = { (taxon.riskScore / 5f).coerceIn(0.08f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(CircleShape),
                                color = taxon.color,
                                trackColor = ext.divider
                            )
                            Text(
                                text = taxon.simpleExplanation,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontSize = 11.sp,
                                    lineHeight = 15.sp
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("close_pollen_dialog")
            ) {
                Text("Fermer", color = ext.accentCyan, fontWeight = FontWeight.Bold)
            }
        },
        containerColor = ext.dialogBackground,
        shape = RoundedCornerShape(24.dp)
    )
}
