package fr.meteomeru.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.LocalFlorist
import androidx.compose.material.icons.rounded.SelfImprovement
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.Visibility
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.meteomeru.app.ui.theme.readableOnSurface
import fr.meteomeru.app.data.model.AirQuality
import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.data.model.CurrentConditions
import fr.meteomeru.app.data.model.HourlyForecast
import fr.meteomeru.app.data.repository.WeatherReportAssembler
import fr.meteomeru.app.ui.theme.LocalExtendedColors
import fr.meteomeru.app.ui.theme.LocalWeatherUnits
import fr.meteomeru.app.ui.theme.isExpertTerminology
import fr.meteomeru.app.ui.util.IosLiquidAlertDialog
import fr.meteomeru.app.ui.util.IosMotion
import fr.meteomeru.app.ui.util.WeatherFormatters
import fr.meteomeru.app.ui.util.liquidGlassCard
import fr.meteomeru.app.ui.util.roundedCardSurface
import fr.meteomeru.app.util.AppStrings
import fr.meteomeru.app.util.WeatherUnits
import fr.meteomeru.app.util.isEnglish
import fr.meteomeru.app.util.tr
import java.util.Calendar
import java.util.Locale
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
    val simpleExplanation: String,
    val isMeasured: Boolean = true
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
        units: WeatherUnits = WeatherUnits(),
        timezoneId: String = "Europe/Paris",
        isExpert: Boolean = true
    ): PollenSituationAssessment {
        val tz = WeatherReportAssembler.resolveCityTimeZone(city, timezoneId)
        val cal = Calendar.getInstance(tz)
        val month = monthOverride ?: (cal.get(Calendar.MONTH) + 1)
        val dayOfMonth = if (monthOverride != null) 15 else cal.get(Calendar.DAY_OF_MONTH)

        val isInCamsEuropeZone = city.latitude in 30.0..72.0 && city.longitude in -25.0..45.0
        val isRainingNow = current.precipitation > 0.2 || current.weatherCode in listOf(51, 53, 55, 61, 63, 65, 80, 81, 82)
        val isThunderstorm = current.weatherCode in listOf(95, 96, 99) || hourly.take(6).any { it.weatherCode in listOf(95, 96, 99) }

        val hasNonNullCams = isInCamsEuropeZone && listOf(
            airQuality.grassPollen,
            airQuality.birchPollen,
            airQuality.alderPollen,
            airQuality.mugwortPollen,
            airQuality.olivePollen,
            airQuality.ragweedPollen
        ).any { it != null }

        // Strictly trust real Copernicus CAMS measurements (0.0 grains/m³ IS a valid measurement; never fabricate French baselines!)
        val isOutOfSummerHerbSeason = month in listOf(11, 12, 1, 2, 3) || (month == 10 && dayOfMonth >= 5)
        val isWinterOffSeason = month in listOf(11, 12, 1)

        val grassGrains = roundCams(airQuality.grassPollen)
        val birchGrains = roundCams(airQuality.birchPollen)
        val ragweedGrains = roundCams(airQuality.ragweedPollen)
        val alderGrains = roundCams(airQuality.alderPollen)
        val mugwortGrains = roundCams(airQuality.mugwortPollen)
        val oliveAshGrains = roundCams(airQuality.olivePollen)

        val taxa = listOf(
            buildTaxonReading(
                id = "grass",
                nameFr = AppStrings.tr("Graminées", "Grass"),
                simpleCategory = AppStrings.tr("Herbes & prés", "Grasses & meadows"),
                grains = grassGrains,
                isMeasured = airQuality.grassPollen != null,
                lowThreshold = 4.0,
                modThreshold = 18.0,
                highThreshold = 50.0,
                veryHighThreshold = 100.0,
                simpleExplanation = AppStrings.tr(
                    "Pollen majeur du « rhume des foins » (prairies, herbes et jardins, pic mai-juillet).",
                    "Primary cause of hay fever (meadows, lawns, and gardens; peak May–July)."
                )
            ),
            buildTaxonReading(
                id = "birch",
                nameFr = AppStrings.tr("Bouleau", "Birch"),
                simpleCategory = AppStrings.tr("Arbres & Parcs", "Trees & parks"),
                grains = birchGrains,
                isMeasured = airQuality.birchPollen != null,
                lowThreshold = 8.0,
                modThreshold = 35.0,
                highThreshold = 90.0,
                veryHighThreshold = 180.0,
                simpleExplanation = AppStrings.tr(
                    "Très allergisant au printemps (mars-mai) près des parcs et zones boisées.",
                    "Highly allergenic in spring (March–May) near parks and wooded areas."
                )
            ),
            buildTaxonReading(
                id = "ragweed",
                nameFr = AppStrings.tr("Ambroisie", "Ragweed"),
                simpleCategory = AppStrings.tr("Plantes d'été", "Summer weeds"),
                grains = ragweedGrains,
                isMeasured = airQuality.ragweedPollen != null,
                lowThreshold = 1.5,
                modThreshold = 5.0,
                highThreshold = 15.0,
                veryHighThreshold = 40.0,
                simpleExplanation = if (isOutOfSummerHerbSeason) {
                    AppStrings.tr(
                        "Hors saison de pollinisation (active principalement en août et septembre).",
                        "Off-season (mainly active in August and September)."
                    )
                } else {
                    AppStrings.tr(
                        "Très allergisant en fin d'été (août-septembre), même à faible concentration.",
                        "Highly allergenic in late summer (August–September), even at low levels."
                    )
                }
            ),
            buildTaxonReading(
                id = "mugwort",
                nameFr = AppStrings.tr("Armoise", "Mugwort"),
                simpleCategory = AppStrings.tr("Herbes d'été", "Summer herbs"),
                grains = mugwortGrains,
                isMeasured = airQuality.mugwortPollen != null,
                lowThreshold = 3.0,
                modThreshold = 12.0,
                highThreshold = 30.0,
                veryHighThreshold = 60.0,
                simpleExplanation = if (isOutOfSummerHerbSeason) {
                    AppStrings.tr(
                        "Hors saison de pollinisation (active principalement de juillet à septembre).",
                        "Off-season (mainly active from July to September)."
                    )
                } else {
                    AppStrings.tr(
                        "Plante des chemins et bords de champs, active de juillet à septembre.",
                        "Common along paths and field edges, active from July to September."
                    )
                }
            ),
            buildTaxonReading(
                id = "alder",
                nameFr = AppStrings.tr("Aulne", "Alder"),
                simpleCategory = AppStrings.tr("Arbres précoces", "Early trees"),
                grains = alderGrains,
                isMeasured = airQuality.alderPollen != null,
                lowThreshold = 10.0,
                modThreshold = 40.0,
                highThreshold = 100.0,
                veryHighThreshold = 200.0,
                simpleExplanation = AppStrings.tr(
                    "Parmi les premiers pollens de l'année en fin d'hiver (janvier-mars).",
                    "Among the first pollens of the year in late winter (January–March)."
                )
            ),
            buildTaxonReading(
                id = "olive_ash",
                nameFr = AppStrings.tr("Olivier", "Olive"),
                simpleCategory = AppStrings.tr("Arbres méditerranéens", "Mediterranean trees"),
                grains = oliveAshGrains,
                isMeasured = airQuality.olivePollen != null,
                lowThreshold = 10.0,
                modThreshold = 45.0,
                highThreshold = 110.0,
                veryHighThreshold = 220.0,
                simpleExplanation = AppStrings.tr(
                    "Surtout présent dans les régions méditerranéennes au printemps (avril-juin).",
                    "Mainly present in Mediterranean regions during spring (April–June)."
                )
            )
        )

        val eyesSummary = AppStrings.tr(
            "Les Yeux : pourquoi ça pique et ça pleure ?",
            "Eyes: why do they itch and water?"
        )
        val eyesSymptoms = if (AppStrings.isEn) {
            listOf(
                "Pollen sticks to eye moisture: eyes can sting, itch, redden, or water to flush it out.",
                "Simple tip: avoid rubbing your eyes (it spreads pollen and worsens irritation); rinse with clean water or saline drops instead."
            )
        } else {
            listOf(
                "Le pollen se colle sur l'humidité de l'œil : les yeux piquent, grattent, deviennent rouges ou pleurent tout seuls pour essayer de se rincer.",
                "Conseil simple : évitez de vous frotter les yeux (ça écrase le pollen et gratte encore plus), rincez-les plutôt à l'eau claire ou au sérum."
            )
        }

        val respiratorySummary = AppStrings.tr(
            "Le Nez & la Gorge : pourquoi on éternue ?",
            "Nose & Throat: why do we sneeze?"
        )
        val respiratorySymptoms = if (AppStrings.isEn) {
            listOf(
                "Your nose acts as a filter: when it traps pollen, it triggers repeated sneezing, a runny nose, or congestion.",
                "The back of the throat and palate may tickle, sometimes with a dry cough when breathing hard outdoors."
            )
        } else {
            listOf(
                "Le nez sert de filtre : dès qu'il capte du pollen, il déclenche des éternuements en série, le nez qui coule clair ou qui se bouche.",
                "Le fond de la gorge et le palais peuvent chatouiller, avec parfois une petite toux sèche quand on respire fort dehors."
            )
        }

        val bodySummary = AppStrings.tr(
            "Le Corps & la Forme : pourquoi ça fatigue ?",
            "Body & Energy: why does it cause fatigue?"
        )
        val bodySymptoms = if (AppStrings.isEn) {
            listOf(
                "When your body reacts to allergens, it expends energy, leaving you feeling sluggish or foggy-headed.",
                "Nasal congestion at night also disrupts sleep, making you feel less rested in the morning."
            )
        } else {
            listOf(
                "Quand le corps se défend contre les allergènes, il dépense de l'énergie : on peut ressentir un vrai « coup de barre » ou avoir la tête lourde.",
                "Le nez bouché la nuit gêne aussi le sommeil, ce qui donne l'impression d'être moins reposé au réveil."
            )
        }

        val bestVentilation = when {
            isRainingNow -> AppStrings.tr("Maintenant (la pluie nettoie l'air)", "Now (rain is washing the air)")
            current.isDay -> AppStrings.tr(
                "Tôt le matin (avant 9h) ou le soir (après 20h30)",
                "Early morning (before 9 AM) or evening (after 8:30 PM)"
            )
            else -> AppStrings.tr("Maintenant (air nocturne calme)", "Now (calm night air)")
        }

        val simpleTips = if (AppStrings.isEn) {
            listOf(
                "Wear sunglasses outdoors on windy days: they act as a shield to protect your eyes.",
                "Rinse your hair in the evening before bed during pollen season.",
                "Air out your home at the best time: $bestVentilation.",
                "If your eyes itch, a few cool saline eye drops provide quick relief."
            )
        } else {
            listOf(
                "Portez des lunettes dehors par temps venteux : elles font écran et protègent vos yeux des allergènes.",
                "Rincez vos cheveux le soir avant de dormir en période pollinique.",
                "Aérez la maison au bon moment : $bestVentilation.",
                "Si vos yeux grattent, quelques gouttes de sérum physiologique frais soulagent immédiatement."
            )
        }

        val cityDisplayName = city.localizedDisplayName()
        if (!hasNonNullCams) {
            val outOfCoverageTitle = if (!isInCamsEuropeZone) {
                AppStrings.tr(
                    "Données polliniques non couvertes hors Europe ($cityDisplayName)",
                    "Pollen data not covered outside Europe ($cityDisplayName)"
                )
            } else {
                AppStrings.tr(
                    "Données polliniques momentanément indisponibles pour $cityDisplayName",
                    "Pollen data temporarily unavailable for $cityDisplayName"
                )
            }
            val outOfCoverageExplain = if (!isInCamsEuropeZone) {
                if (isExpert) {
                    AppStrings.tr(
                        "Le modèle Copernicus CAMS (Open-Meteo) ne fournit les concentrations polliniques que sur la zone européenne. Aucune valeur estimée n'est inventée pour éviter toute information erronée.",
                        "The Copernicus CAMS model (Open-Meteo) only covers pollen concentrations within Europe. No estimated values are fabricated."
                    )
                } else {
                    AppStrings.tr(
                        "Le service européen de suivi des pollens ne couvre que l'Europe. Aucune estimation n'est inventée pour éviter toute erreur.",
                        "The European pollen monitoring service only covers Europe. No estimated values are fabricated."
                    )
                }
            } else {
                if (isExpert) {
                    AppStrings.tr(
                        "Le flux aérobiologique Copernicus CAMS (Open-Meteo) n'a pas renvoyé de mesure pour cet emplacement ou est actuellement hors saison.",
                        "The Copernicus CAMS aerobiological feed (Open-Meteo) returned no reading for this location or it is currently off-season."
                    )
                } else {
                    AppStrings.tr(
                        "Le service de suivi des pollens n'a pas renvoyé de mesure pour ce lieu ou la saison est terminée.",
                        "The pollen monitoring service returned no reading for this location or the season is over."
                    )
                }
            }
            return PollenSituationAssessment(
                overallRaepIndex = 0,
                overallRiskLabel = AppStrings.tr("Indisponible", "Unavailable"),
                overallColor = Color(0xFF94A3B8),
                dominantAllergenName = if (!isInCamsEuropeZone) {
                    AppStrings.tr("Hors zone Europe", "Outside Europe")
                } else {
                    AppStrings.tr("Indisponible", "Unavailable")
                },
                dominantGrains = 0.0,
                isLiveCamsData = false,
                sourceName = if (!isInCamsEuropeZone) {
                    if (isExpert) AppStrings.tr("Hors zone CAMS Europe", "Outside CAMS Europe")
                    else AppStrings.tr("Hors zone Europe", "Outside Europe")
                } else {
                    if (isExpert) AppStrings.tr("Copernicus CAMS (indisponible)", "Copernicus CAMS (unavailable)")
                    else AppStrings.tr("Service européen (indisponible)", "European service (unavailable)")
                },
                sourceSubtitle = if (!isInCamsEuropeZone) {
                    if (isExpert) {
                        AppStrings.tr(
                            "Couverture Copernicus CAMS limitée à l'Europe (Open-Meteo)",
                            "Copernicus CAMS coverage limited to Europe (Open-Meteo)"
                        )
                    } else {
                        AppStrings.tr(
                            "Couverture pollen limitée à l'Europe",
                            "Pollen coverage limited to Europe"
                        )
                    }
                } else {
                    if (isExpert) {
                        AppStrings.tr(
                            "Modèle aérobiologique européen Copernicus CAMS via Open-Meteo",
                            "European Copernicus CAMS aerobiological model via Open-Meteo"
                        )
                    } else {
                        AppStrings.tr(
                            "Service européen de suivi des pollens via Open-Meteo",
                            "European pollen monitoring service via Open-Meteo"
                        )
                    }
                },
                taxa = taxa,
                situationHeadline = outOfCoverageTitle,
                weatherSimpleExplanation = outOfCoverageExplain,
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

        val dominantTaxon = taxa.maxByOrNull { it.riskScore * 1000.0 + it.grainsPerM3 } ?: taxa.first()
        val maxTaxonRaep = taxa.maxOf { it.riskScore }

        val hasMoldWeather = month in 9..11 && current.humidity >= 75 && current.temperature >= 8.0
        val rawOverallRaep = max(maxTaxonRaep, 1)
        val hasPollutionAmplification = airQuality.isAvailable && (airQuality.o3 >= 80.0 || airQuality.pm25 >= 20.0) && maxTaxonRaep >= 2
        val overallRaep = if (hasPollutionAmplification && rawOverallRaep in 2..4) {
            (rawOverallRaep + 1).coerceAtMost(5)
        } else {
            rawOverallRaep.coerceIn(1, 5)
        }

        val (overallLabel, overallColor) = when {
            maxTaxonRaep == 0 -> AppStrings.tr("Nul", "None") to Color(0xFF10B981)
            overallRaep == 1 -> AppStrings.tr("Très faible", "Very low") to Color(0xFF10B981)
            overallRaep == 2 -> AppStrings.tr("Faible", "Low") to Color(0xFF38BDF8)
            overallRaep == 3 -> AppStrings.tr("Moyen", "Moderate") to Color(0xFFFBBF24)
            overallRaep == 4 -> AppStrings.tr("Élevé", "High") to Color(0xFFF97316)
            else -> AppStrings.tr("Très élevé", "Very high") to Color(0xFFEF4444)
        }

        val isAmplifiedByPollution = hasPollutionAmplification && rawOverallRaep in 2..4
        val situationHeadline = when {
            isThunderstorm && maxTaxonRaep >= 2 -> AppStrings.tr(
                "Temps orageux à $cityDisplayName : l'humidité fragmente le pollen en fines particules",
                "Stormy weather in $cityDisplayName: humidity breaks pollen into finer particles"
            )
            isRainingNow && maxTaxonRaep >= 1 -> AppStrings.tr(
                "Bonne nouvelle à $cityDisplayName : la pluie plaque les grains de pollen au sol",
                "Good news in $cityDisplayName: rain settles pollen grains to the ground"
            )
            isAmplifiedByPollution -> if (isExpert) {
                AppStrings.tr(
                    "Pollen (${dominantTaxon.nameFr}) + pollution (O₃ / PM2.5) : gêne amplifiée à $cityDisplayName",
                    "Pollen (${dominantTaxon.nameFr}) + pollution (O₃ / PM2.5): amplified irritation in $cityDisplayName"
                )
            } else {
                AppStrings.tr(
                    "Pollen (${dominantTaxon.nameFr}) + pollution de l'air : gêne amplifiée à $cityDisplayName",
                    "Pollen (${dominantTaxon.nameFr}) + air pollution: amplified irritation in $cityDisplayName"
                )
            }
            overallRaep >= 4 -> AppStrings.tr(
                "Forte concentration de pollen à $cityDisplayName (${dominantTaxon.nameFr})",
                "High pollen concentration in $cityDisplayName (${dominantTaxon.nameFr})"
            )
            overallRaep == 3 -> AppStrings.tr(
                "Présence notable de pollen à $cityDisplayName : gêne possible si vous êtes sensible",
                "Notable pollen levels in $cityDisplayName: possible discomfort if sensitive"
            )
            overallRaep == 2 -> AppStrings.tr(
                "Niveau de pollen modéré à $cityDisplayName : air plutôt calme sauf pour les personnes très allergiques",
                "Moderate pollen in $cityDisplayName: fairly calm except for very allergic people"
            )
            isWinterOffSeason -> AppStrings.tr(
                "Hors saison pollinique à $cityDisplayName : concentration mesurée nulle à très faible",
                "Off pollen season in $cityDisplayName: measured levels are zero to very low"
            )
            else -> AppStrings.tr(
                "Très peu de pollen détecté à $cityDisplayName aujourd'hui",
                "Very little pollen detected in $cityDisplayName today"
            )
        }

        val isAdverseForGoingOut = hasActiveAlert || !current.isDay || current.windSpeed >= 35.0 || current.windGusts >= 40.0
        val weatherSimpleExplanation = when {
            isThunderstorm && maxTaxonRaep >= 2 -> AppStrings.tr(
                "Avant et pendant un orage, le vent soulève le pollen et l'humidité le fragmente en particules plus fines.",
                "Before and during a thunderstorm, wind lifts pollen and moisture breaks it into finer particles."
            )
            isRainingNow && isAdverseForGoingOut -> AppStrings.tr(
                "La pluie alourdit les grains de pollen et les fait retomber au sol : bon moment pour aérer brièvement.",
                "Rain weighs down pollen grains and washes them out: a good time to air out briefly."
            )
            isRainingNow -> AppStrings.tr(
                "La pluie plaque les grains de pollen au sol et assainit temporairement l'air extérieur.",
                "Rain keeps pollen grains pinned to the ground and temporarily clears the outdoor air."
            )
            hasMoldWeather && maxTaxonRaep <= 1 -> if (isExpert) {
                AppStrings.tr(
                    "Les concentrations polliniques CAMS sont très faibles. L'humidité automnale (${current.humidity}%) peut toutefois favoriser les spores de moisissures en sous-bois.",
                    "CAMS pollen levels are very low. Autumn humidity (${current.humidity}%) may still encourage mold spores in wooded areas."
                )
            } else {
                AppStrings.tr(
                    "Les niveaux de pollen sont très faibles. L'humidité automnale (${current.humidity}%) peut toutefois favoriser les moisissures en sous-bois.",
                    "Pollen levels are very low. Autumn humidity (${current.humidity}%) may still encourage mold spores in wooded areas."
                )
            }
            current.windSpeed >= 22.0 && maxTaxonRaep >= 2 -> AppStrings.tr(
                "Avec ${WeatherFormatters.formatWindSpeed(current.windSpeed, units.windSpeed)} de vent, les grains de pollen restent facilement en suspension dans l'air.",
                "With ${WeatherFormatters.formatWindSpeed(current.windSpeed, units.windSpeed)} winds, pollen grains stay airborne easily."
            )
            else -> {
                val riskPhrase = if (maxTaxonRaep == 0) {
                    AppStrings.tr("risque pollinique nul", "no pollen risk")
                } else {
                    AppStrings.tr(
                        "risque pollinique ${overallLabel.lowercase(AppStrings.locale)}",
                        "${overallLabel.lowercase(AppStrings.locale)} pollen risk"
                    )
                }
                if (isExpert) {
                    AppStrings.tr(
                        "Mesure Copernicus CAMS en temps réel (${WeatherFormatters.formatTemperature(current.temperature, units.temperature, showUnitSymbol = true)}, vent ${WeatherFormatters.formatWindSpeed(current.windSpeed, units.windSpeed)}) : $riskPhrase.",
                        "Live Copernicus CAMS reading (${WeatherFormatters.formatTemperature(current.temperature, units.temperature, showUnitSymbol = true)}, wind ${WeatherFormatters.formatWindSpeed(current.windSpeed, units.windSpeed)}): $riskPhrase."
                    )
                } else {
                    AppStrings.tr(
                        "Mesure en temps réel (${WeatherFormatters.formatTemperature(current.temperature, units.temperature, showUnitSymbol = true)}, vent ${WeatherFormatters.formatWindSpeed(current.windSpeed, units.windSpeed)}) : $riskPhrase.",
                        "Live reading (${WeatherFormatters.formatTemperature(current.temperature, units.temperature, showUnitSymbol = true)}, wind ${WeatherFormatters.formatWindSpeed(current.windSpeed, units.windSpeed)}): $riskPhrase."
                    )
                }
            }
        }

        val dominantDisplay = when {
            maxTaxonRaep == 0 && isWinterOffSeason -> AppStrings.tr("Aucun (hors saison)", "None (off-season)")
            maxTaxonRaep == 0 -> AppStrings.tr("Aucun détecté", "None detected")
            isExpert -> "${dominantTaxon.nameFr} (${formatGrains(dominantTaxon.grainsPerM3)} ${AppStrings.tr("gr/m³", "grains/m³")})"
            else -> "${dominantTaxon.nameFr} (${formatGrains(dominantTaxon.grainsPerM3)} ${AppStrings.tr("grains", "grains")})"
        }

        return PollenSituationAssessment(
            overallRaepIndex = if (maxTaxonRaep == 0) 0 else overallRaep,
            overallRiskLabel = overallLabel,
            overallColor = overallColor,
            dominantAllergenName = dominantDisplay,
            dominantGrains = dominantTaxon.grainsPerM3,
            isLiveCamsData = true,
            sourceName = if (isExpert) "Copernicus CAMS (Europe)" else AppStrings.tr("Suivi européen (pollens)", "European pollen tracker"),
            sourceSubtitle = if (isExpert) {
                AppStrings.tr(
                    "Modèle aérobiologique européen Copernicus CAMS (~10 km via Open-Meteo)",
                    "European Copernicus CAMS aerobiological model (~10 km via Open-Meteo)"
                )
            } else {
                AppStrings.tr(
                    "Service européen de suivi des pollens via Open-Meteo",
                    "European pollen monitoring service via Open-Meteo"
                )
            },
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

    private fun roundCams(camsValue: Double?): Double {
        val raw = camsValue ?: 0.0
        val v = if (raw.isFinite()) raw.coerceAtLeast(0.0) else 0.0
        return (v * 10.0).roundToInt() / 10.0
    }

    private fun buildTaxonReading(
        id: String,
        nameFr: String,
        simpleCategory: String,
        grains: Double,
        isMeasured: Boolean = true,
        lowThreshold: Double,
        modThreshold: Double,
        highThreshold: Double,
        veryHighThreshold: Double,
        simpleExplanation: String
    ): PollenTaxonReading {
        val (score, label, color) = if (!isMeasured) {
            Triple(0, AppStrings.tr("Non mesuré", "Not measured"), Color(0xFF94A3B8))
        } else when {
            grains < 0.3 -> Triple(0, AppStrings.tr("Aucun", "None"), Color(0xFF10B981))
            grains < lowThreshold -> Triple(1, AppStrings.tr("Très faible", "Very low"), Color(0xFF10B981))
            grains < modThreshold -> Triple(2, AppStrings.tr("Faible", "Low"), Color(0xFF38BDF8))
            grains < highThreshold -> Triple(3, AppStrings.tr("Moyen", "Moderate"), Color(0xFFFBBF24))
            grains < veryHighThreshold -> Triple(4, AppStrings.tr("Élevé", "High"), Color(0xFFF97316))
            else -> Triple(5, AppStrings.tr("Très élevé", "Very high"), Color(0xFFEF4444))
        }
        return PollenTaxonReading(
            id = id,
            nameFr = nameFr,
            simpleCategory = simpleCategory,
            grainsPerM3 = grains,
            riskScore = score,
            riskLabel = label,
            color = color,
            simpleExplanation = simpleExplanation,
            isMeasured = isMeasured
        )
    }

    fun formatGrains(grains: Double): String {
        if (!grains.isFinite()) return "--"
        val safe = grains.coerceAtLeast(0.0)
        return if (safe >= 10.0 || safe == safe.roundToInt().toDouble()) {
            safe.roundToInt().toString()
        } else {
            String.format(AppStrings.locale, "%.1f", safe)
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
    timezoneId: String = "Europe/Paris",
    modifier: Modifier = Modifier
) {
    val units = LocalWeatherUnits.current
    val ext = LocalExtendedColors.current
    val cardBg = ext.cardBackground
    val cardBorder = ext.cardBorder
    val summaryTailBg = if (ext.isDark) Color(0xFF0F1E36).copy(alpha = 0.72f) else ext.cardElevated

    val isEn = isEnglish()
    val isExpert = isExpertTerminology()
    val assessment = remember(airQuality, current, hourly, city, hasActiveAlert, units, timezoneId, isEn, isExpert) {
        PollenHealthAnalyzer.analyze(
            airQuality = airQuality,
            current = current,
            hourly = hourly,
            city = city,
            hasActiveAlert = hasActiveAlert,
            units = units,
            timezoneId = timezoneId,
            isExpert = isExpert
        )
    }

    val isOutOfSeasonLowRisk = !assessment.isLiveCamsData || assessment.overallRaepIndex <= 1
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
            .liquidGlassCard(
                backgroundColor = cardBg,
                borderColor = cardBorder,
                isDark = ext.isDark,
                cornerRadius = 22.dp
            )
            .testTag("pollen_allergy_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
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
                            contentDescription = tr("Pollens et Allergies", "Pollen and Allergies"),
                            tint = assessment.overallColor,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        AutoResizedText(
                            text = tr("Pollens & Allergies", "Pollen & Allergies"),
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
                                contentDescription = tr("Source fiable", "Verified source"),
                                tint = ext.accentCyan,
                                modifier = Modifier.size(12.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            AutoResizedText(
                                text = assessment.sourceName,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Medium
                                ),
                                minFontSize = 10.sp,
                                color = if (assessment.isLiveCamsData) ext.accentCyan else ext.textSecondary,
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
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("pollen_details_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        AutoResizedText(
                            text = tr("Tous les pollens", "All pollen"),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 10.5.sp
                            ),
                            minFontSize = 10.sp,
                            color = ext.accentCyan,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                        )
                    }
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
                        val borderStroke = Stroke(width = sw)
                        onDrawBehind {
                            drawRoundRect(brush = summaryBrush, cornerRadius = cr)
                            drawRoundRect(color = borderColor, topLeft = tl, size = sz, cornerRadius = cr, style = borderStroke)
                        }
                    }
                    .padding(14.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f, fill = false)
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
                                text = if (assessment.isLiveCamsData) {
                                    if (assessment.overallRaepIndex == 0) {
                                        tr("Risque nul", "No risk")
                                    } else {
                                        tr("Risque ${assessment.overallRiskLabel}", "${assessment.overallRiskLabel} risk")
                                    }
                                } else {
                                    assessment.overallRiskLabel
                                },
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                ),
                                color = assessment.overallColor.readableOnSurface(ext.isDark),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Text(
                            text = tr("Principal : ", "Primary: ") + assessment.dominantAllergenName,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.5.sp
                            ),
                            color = ext.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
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
                        val lowSeasonChevronRotation = animateFloatAsState(
                            targetValue = if (isExpandedInLowSeason) 180f else 0f,
                            animationSpec = IosMotion.SnappyFloatSpring,
                            label = "pollen_low_season_chevron"
                        )
                        val lowSeasonStateDesc = if (isExpandedInLowSeason) tr("Déplié", "Expanded") else tr("Replié", "Collapsed")
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(ext.pillBackground)
                                .semantics {
                                    role = Role.Button
                                    stateDescription = lowSeasonStateDesc
                                }
                                .clickable { isExpandedInLowSeason = !isExpandedInLowSeason }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            AutoResizedText(
                                text = if (isExpandedInLowSeason) {
                                    tr("Mode détaillé actif • Replier", "Detailed mode • Collapse")
                                } else if (!assessment.isLiveCamsData) {
                                    tr("Voir les fiches allergènes & conseils généraux", "View allergen guide & general tips")
                                } else {
                                    tr("Mode compact (risque faible) • Voir les 3 familles & conseils", "Compact mode (low risk) • View top 3 & tips")
                                },
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                minFontSize = 10.sp,
                                color = ext.accentCyan,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Icon(
                                imageVector = Icons.Rounded.ExpandMore,
                                contentDescription = if (isExpandedInLowSeason) tr("Replier", "Collapse") else tr("Déplier", "Expand"),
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
                enter = IosMotion.AccordionEnter,
                exit = IosMotion.AccordionExit
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(13.dp)) {
                    // 3. LES 3 GRANDES FAMILLES DU MOMENT EN UN COUP D'ŒIL (uniquement si mesures CAMS disponibles)
                    if (assessment.isLiveCamsData) {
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
                    }

            // 4. COMMENT VOS YEUX ET VOTRE CORPS PEUVENT RÉAGIR (ACCORDÉON REPLIÉ PAR DÉFAUT AVEC ANIMATION MODERNE)
            val bodyEffectsArrowRotationState = animateFloatAsState(
                targetValue = if (showBodyEffects) 180f else 0f,
                animationSpec = IosMotion.SnappyFloatSpring,
                label = "body_effects_arrow_rotation"
            )
            val bodyEffectsBgState = animateColorAsState(
                targetValue = if (showBodyEffects) ext.accentCyan.copy(alpha = 0.10f) else ext.subtleSurface,
                animationSpec = IosMotion.ColorSpring,
                label = "body_effects_bg"
            )
            val bodyEffectsBorderState = animateColorAsState(
                targetValue = if (showBodyEffects) ext.accentCyan.copy(alpha = 0.42f) else ext.divider,
                animationSpec = IosMotion.ColorSpring,
                label = "body_effects_border"
            )

            val bodyEffectsStateDesc = if (showBodyEffects) tr("Déplié", "Expanded") else tr("Replié", "Collapsed")
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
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
                    .semantics {
                        role = Role.Button
                        stateDescription = bodyEffectsStateDesc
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
                                text = tr("Effets possibles sur les yeux et le corps", "Possible effects on eyes & body"),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                ),
                                minFontSize = 10.sp,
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
                                contentDescription = if (showBodyEffects) tr("Réduire", "Collapse") else tr("Ouvrir", "Open"),
                                tint = ext.accentCyan,
                                modifier = Modifier
                                    .size(18.dp)
                                    .graphicsLayer { rotationZ = bodyEffectsArrowRotationState.value }
                            )
                        }
                    }

                    AnimatedVisibility(
                        visible = showBodyEffects,
                        enter = IosMotion.AccordionEnter,
                        exit = IosMotion.AccordionExit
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
                animationSpec = IosMotion.SnappyFloatSpring,
                label = "tips_arrow_rotation"
            )
            val tipsBgState = animateColorAsState(
                targetValue = if (showSimpleTips) Color(0xFF10B981).copy(alpha = 0.10f) else ext.subtleSurface,
                animationSpec = IosMotion.ColorSpring,
                label = "tips_bg"
            )
            val tipsBorderState = animateColorAsState(
                targetValue = if (showSimpleTips) Color(0xFF10B981).copy(alpha = 0.42f) else ext.divider,
                animationSpec = IosMotion.ColorSpring,
                label = "tips_border"
            )

            val tipsStateDesc = if (showSimpleTips) tr("Déplié", "Expanded") else tr("Replié", "Collapsed")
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
                    .heightIn(min = 48.dp)
                    .semantics {
                        role = Role.Button
                        stateDescription = tipsStateDesc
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
                                text = tr("Conseils simples pour vous protéger", "Simple tips to protect yourself"),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                ),
                                minFontSize = 10.sp,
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
                                contentDescription = if (showSimpleTips) tr("Réduire", "Collapse") else tr("Ouvrir", "Open"),
                                tint = if (showSimpleTips) Color(0xFF10B981) else ext.accentCyan,
                                modifier = Modifier
                                    .size(18.dp)
                                    .graphicsLayer { rotationZ = tipsArrowRotationState.value }
                            )
                        }
                    }

                    AnimatedVisibility(
                        visible = showSimpleTips,
                        enter = IosMotion.AccordionEnter,
                        exit = IosMotion.AccordionExit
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
            cityName = city.localizedDisplayName(),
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
            .roundedCardSurface(pillBg, taxon.color.copy(alpha = 0.28f), cornerRadius = 12.dp)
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
                minFontSize = 10.sp,
                color = ext.textPrimary,
                maxLines = 1,
                softWrap = false
            )
            AutoResizedText(
                text = taxon.simpleCategory,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                minFontSize = 10.sp,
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
                    minFontSize = 10.sp,
                    color = taxon.color.readableOnSurface(ext.isDark),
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
            .roundedCardSurface(rowBg, accentColor.copy(alpha = 0.25f), cornerRadius = 14.dp)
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
                        tint = accentColor.readableOnSurface(ext.isDark),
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
                    color = accentColor.readableOnSurface(ext.isDark)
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
    val isExpert = isExpertTerminology()
    IosLiquidAlertDialog(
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
                        text = tr("Pollens à $cityName", "Pollen in $cityName"),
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
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (assessment.isLiveCamsData && taxon.isMeasured) {
                                        val unitLabel = if (isExpert) tr("gr/m³", "grains/m³") else tr("grains", "grains")
                                        "${taxon.riskLabel} • ${PollenHealthAnalyzer.formatGrains(taxon.grainsPerM3)} $unitLabel"
                                    } else {
                                        tr("Non mesuré", "Not measured")
                                    },
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                                    color = if (assessment.isLiveCamsData) taxon.color.readableOnSurface(ext.isDark) else ext.textSecondary,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                            LinearProgressIndicator(
                                progress = {
                                    if (!assessment.isLiveCamsData || taxon.riskScore <= 0) 0f
                                    else (taxon.riskScore / 5f).coerceIn(0.10f, 1f)
                                },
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
                Text(tr("Fermer", "Close"), color = ext.accentCyan, fontWeight = FontWeight.Bold)
            }
        },
        containerColor = ext.dialogBackground,
        shape = RoundedCornerShape(24.dp)
    )
}
