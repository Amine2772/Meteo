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
import fr.meteomeru.app.ui.theme.WeatherAmber
import fr.meteomeru.app.ui.theme.WeatherCyan
import fr.meteomeru.app.ui.theme.readableOnSurface
import fr.meteomeru.app.ui.util.roundedCardSurface
import fr.meteomeru.app.ui.util.WeatherFormatters
import fr.meteomeru.app.util.WeatherUnits
import java.util.Locale
import kotlin.math.exp
import kotlin.math.roundToInt

@androidx.compose.runtime.Immutable
data class VentilationAdviceData(
    val absoluteHumidityGm3: Double,
    val projectedIndoorRh19C: Int,
    val verdictTitle: String,
    val verdictDetail: String,
    val badgeColor: Color,
    val roofWindowLabel: String,
    val roofWindowDetail: String,
    val roofWindowColor: Color,
    val thermalLossBadge: String,
    val thermalLossDetail: String,
    val thermalLossColor: Color
)

@androidx.compose.runtime.Immutable
data class ForestTrailTelemetryData(
    val soilMoistureM3: Double,
    val soilTempC: Double,
    val trailStatusBadge: String,
    val trailStatusDetail: String,
    val trailBadgeColor: Color,
    val calmWindowTitle: String,
    val calmWindowSubtitle: String,
    val calmWindowColor: Color,
    val hasResidualForestRisk: Boolean,
    val residualRiskPeakGustKmh: Int,
    val residualRiskBadge: String,
    val isSoilTelemetryEstimated: Boolean = false
)

@androidx.compose.runtime.Immutable
data class ThermalInversionTelemetryData(
    val isInversionActive: Boolean,
    val valleyTempC: Double,
    val plateauTempC: Double,
    val deltaTempC: Double,
    val valleyElevationM: Int,
    val plateauElevationM: Int,
    val statusTitle: String,
    val statusHeadline: String,
    val detailExplanation: String,
    val subtitleLocation: String,
    val lowPointLabel: String,
    val highPointLabel: String,
    val badgeColor: Color,
    val hasValleyFogRisk: Boolean,
    val hasValleyFrostRisk: Boolean,
    val isMeasuredProbe: Boolean = false
)

fun computeThermalInversionTelemetry(
    current: CurrentConditions,
    hourly: List<HourlyForecast>,
    city: CityLocation = CityLocation.MERU,
    units: WeatherUnits = WeatherUnits()
): ThermalInversionTelemetryData {
    val valleyTemp = current.temperature
    val valleyElev = current.valleyElevationMeters
    val plateauElev = current.plateauElevationMeters

    val isMeruOrEsches = city.id.contains("meru", ignoreCase = true) ||
        city.name.contains("Méru", ignoreCase = true) ||
        city.name.contains("Meru", ignoreCase = true) ||
        city.postalCode == "60110" ||
        (city.latitude in 49.15..49.32 && city.longitude in 2.02..2.25)

    // True only when a real secondary plateau probe measurement was fetched (or explicitly provided in tests)
    val rawDelta = current.plateauTemperature - valleyTemp
    val hasMeasuredProbe = current.hasLivePlateauProbe || kotlin.math.abs(rawDelta) > 0.01

    val valleyName = if (isMeruOrEsches) "la vallée de l'Esches" else "la cuvette de ${city.name}"
    val plateauName = if (isMeruOrEsches) "le plateau du Pays de Thelle" else "les hauteurs voisines"
    val subtitleLoc = if (hasMeasuredProbe) {
        if (isMeruOrEsches) {
            "Cuvette de l'Esches (~${valleyElev} m) vs Plateau du Thelle (~${plateauElev} m, +3 km N)"
        } else {
            "Point bas ${city.name} (~${valleyElev} m) vs Plateau (~${plateauElev} m)"
        }
    } else {
        "Analyse radiative locale • ${city.name} (alt. ~${valleyElev} m)"
    }
    val lowLabel = if (hasMeasuredProbe) {
        if (isMeruOrEsches) "Fond de vallée (~${valleyElev} m)" else "Basse altitude (~${valleyElev} m)"
    } else {
        "Air au sol (~${valleyElev} m)"
    }
    val highLabel = if (hasMeasuredProbe) {
        if (isMeruOrEsches) "Plateau Thelle (~${plateauElev} m)" else "Plateau (~${plateauElev} m)"
    } else {
        "Brassage & Visibilité"
    }

    val dewSpread = (valleyTemp - current.dewPoint).coerceAtLeast(0.0)
    val isCalmWind = current.windSpeed <= 12.0
    val hasActiveFogCode = current.weatherCode == 45 || current.weatherCode == 48 || current.visibilityMeters < 1500.0
    val isNearSaturation = current.humidity >= 88 && dewSpread <= 2.0
    val isHighHumidityOrFog = hasActiveFogCode || isNearSaturation || (current.visibilityMeters < 4500.0 && current.humidity >= 84)
    val nextNightMinWind = hourly.take(12).filter { !it.isDay }.minOfOrNull { it.windSpeed } ?: current.windSpeed
    val nextNightMaxHum = hourly.take(12).filter { !it.isDay }.maxOfOrNull { it.humidity } ?: current.humidity

    // Strictly real telemetry: NEVER fabricate an artificial +2.4°C katabatic boost!
    val isInversionNow = if (hasMeasuredProbe) {
        rawDelta >= 0.8 || (rawDelta >= 0.4 && !current.isDay && isCalmWind && isHighHumidityOrFog)
    } else {
        !current.isDay && isCalmWind && current.precipitation < 0.2 && (hasActiveFogCode || isNearSaturation)
    }
    val effectivePlateauTemp = current.plateauTemperature
    val delta = if (hasMeasuredProbe) rawDelta else 0.0
    val hasFog = isInversionNow && (hasActiveFogCode || isNearSaturation)
    val isPlateauClear = current.plateauVisibilityMeters >= 4000.0
    val hasFrost = valleyTemp <= 2.0 && isCalmWind && (!current.isDay || dewSpread <= 2.0)

    val valleyFmt = WeatherFormatters.formatTemperature(valleyTemp, units.temperature, showUnitSymbol = true, decimals = 1)
    val plateauFmt = WeatherFormatters.formatTemperature(effectivePlateauTemp, units.temperature, showUnitSymbol = true, decimals = 1)
    val deltaFormatted = WeatherFormatters.formatTemperatureDelta(delta, units.temperature, decimals = 1, includeSign = true)
    val dewSpreadFormatted = WeatherFormatters.formatTemperatureDelta(dewSpread, units.temperature, decimals = 1, includeSign = false)
    val windFmt = WeatherFormatters.formatWindSpeed(current.windSpeed, units.windSpeed)
    val nightWindFmt = WeatherFormatters.formatWindSpeed(nextNightMinWind, units.windSpeed)

    val (title, headline, detail, color) = when {
        isInversionNow && hasFog && hasMeasuredProbe -> Quadruple(
            "Micro-climat : Inversion thermique active",
            if (isMeruOrEsches && isPlateauClear) {
                "Brouillard dense plaqué dans la vallée de l'Esches • Plateaux dégagés au-dessus de la couche"
            } else if (isMeruOrEsches) {
                "Brouillard d'inversion actif dans la vallée de l'Esches"
            } else {
                "Brouillard d'inversion plaqué sur $valleyName • Hauteurs plus douces au-dessus de la couche"
            },
            "Mesure double point Open-Meteo : $valleyFmt en point bas (~${valleyElev} m) contre $plateauFmt sur $plateauName (~${plateauElev} m, écart réel $deltaFormatted). L'air froid et humide stagne près du sol.",
            WeatherAmber
        )
        isInversionNow && hasFog -> Quadruple(
            "Micro-climat : Inversion radiative & brouillard",
            "Air froid et brouillard radiatif plaqués au sol à ${city.name}",
            "Vent calme ($windFmt), air quasi saturé (${current.humidity}%, écart rosée $dewSpreadFormatted) : refroidissement radiatif actif près du sol à ${city.name}.",
            WeatherAmber
        )
        isInversionNow && hasMeasuredProbe -> Quadruple(
            "Micro-climat : Inversion thermique active",
            when {
                hasFrost && isMeruOrEsches -> "Air froid piégé dans la vallée de l'Esches • Risque de gelée blanche en fond de cuvette"
                isMeruOrEsches -> "Inversion thermique mesurée : air plus frais dans la vallée de l'Esches que sur le plateau"
                hasFrost -> "Air froid piégé dans $valleyName • Risque de gelée blanche au sol"
                else -> "Inversion thermique mesurée entre $valleyName et les hauteurs"
            },
            "Écart thermique mesuré entre le point bas (~${valleyElev} m : $valleyFmt) et $plateauName (~${plateauElev} m : $plateauFmt, écart $deltaFormatted).",
            WeatherCyan
        )
        isInversionNow -> Quadruple(
            "Micro-climat : Inversion radiative favorable",
            if (hasFrost) "Refroidissement nocturne marqué à ${city.name} • Risque de gelée blanche au sol"
            else "Refroidissement nocturne près du sol à ${city.name} (air calme et humide)",
            "Nuit calme ($windFmt) et humidité élevée (${current.humidity}%, rosée à ${WeatherFormatters.formatTemperature(current.dewPoint, units.temperature, showUnitSymbol = true, decimals = 1)}) propices à la stagnation d'air frais près du sol.",
            WeatherCyan
        )
        nextNightMinWind <= 10.0 && nextNightMaxHum >= 86 -> Quadruple(
            if (isMeruOrEsches) {
                "Micro-climat : Risque d'inversion nocturne (Vallée de l'Esches)"
            } else {
                "Micro-climat : Risque d'inversion nocturne (${city.name})"
            },
            if (isMeruOrEsches) {
                "Conditions favorables aux brumes de vallée cette nuit dans la cuvette de l'Esches"
            } else {
                "Conditions favorables au refroidissement radiatif et aux brumes cette nuit à ${city.name}"
            },
            if (hasMeasuredProbe) {
                "Air actuellement brassé ($valleyFmt à ${valleyElev} m vs $plateauFmt à ${plateauElev} m), mais l'accalmie prévue cette nuit (vent < $nightWindFmt, hum. ${nextNightMaxHum}%) favorisera la fraîcheur en point bas."
            } else {
                "Air actuellement brassé ($windFmt), mais le vent faiblira cette nuit (< $nightWindFmt, hum. ${nextNightMaxHum}%) en favorisant la condensation près du sol."
            },
            WeatherCyan
        )
        else -> Quadruple(
            if (isMeruOrEsches && hasMeasuredProbe) {
                "Micro-climat : Vallée de l'Esches (${valleyElev} m) vs Plateau (${plateauElev} m)"
            } else {
                "Micro-climat & Stabilité • ${city.name}"
            },
            "Brassage atmosphérique actif • Pas d'inversion thermique détectée",
            if (hasMeasuredProbe) {
                "Le vent ($windFmt) homogénéise la masse d'air entre $valleyName (~${valleyElev} m : $valleyFmt) et $plateauName (~${plateauElev} m : $plateauFmt)."
            } else {
                "Le vent ($windFmt) et l'écart au point de rosée ($dewSpreadFormatted) assurent un brassage normal de l'air près du sol à ${city.name}."
            },
            Color(0xFF10B981)
        )
    }

    return ThermalInversionTelemetryData(
        isInversionActive = isInversionNow,
        valleyTempC = valleyTemp,
        plateauTempC = effectivePlateauTemp,
        deltaTempC = delta,
        valleyElevationM = valleyElev,
        plateauElevationM = plateauElev,
        statusTitle = title,
        statusHeadline = headline,
        detailExplanation = detail,
        subtitleLocation = subtitleLoc,
        lowPointLabel = lowLabel,
        highPointLabel = highLabel,
        badgeColor = color,
        hasValleyFogRisk = hasFog,
        hasValleyFrostRisk = hasFrost,
        isMeasuredProbe = hasMeasuredProbe
    )
}

private data class Quadruple<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

fun computeVentilationAndHomeComfort(
    current: CurrentConditions,
    hourly: List<HourlyForecast>,
    units: WeatherUnits = WeatherUnits()
): VentilationAdviceData {
    // 1. Outdoor Absolute Humidity (g/m³) & Projection into a 19°C heated room
    val tExt = current.temperature
    val rhExt = current.humidity.coerceIn(1, 100)
    // Magnus saturation vapor pressure (hPa)
    val pSatExt = 6.112 * exp((17.67 * tExt) / (tExt + 243.5))
    val vaporPressureHpa = pSatExt * (rhExt / 100.0)
    val absHumidityGm3 = (216.7 * vaporPressureHpa) / (273.15 + tExt)

    // Saturation vapor pressure at 19.0°C indoor reference temperature (21.964 hPa)
    val pSat19C = 6.112 * exp((17.67 * 19.0) / (19.0 + 243.5))
    val projectedRh19C = ((vaporPressureHpa / pSat19C) * 100.0).roundToInt().coerceIn(15, 100)
    val absFormatted = String.format(Locale.FRANCE, "%.1f", absHumidityGm3)
    val tExtFmt = WeatherFormatters.formatTemperature(tExt, units.temperature, showUnitSymbol = true)
    val ref19Fmt = WeatherFormatters.formatTemperature(19.0, units.temperature, showUnitSymbol = true)

    val (verdictTitle, verdictDetail, ventColor) = when {
        tExt >= 28.0 -> Triple(
            "Évitez d'aérer en journée : forte chaleur extérieure ($tExtFmt)",
            "Humidité absolue ext. : $absFormatted g/m³ (${current.humidity}% à $tExtFmt) → Gardez fenêtres et volets fermés ; aérez la nuit ou tôt le matin.",
            Color(0xFFF97316)
        )
        tExt >= 24.0 -> Triple(
            "Aération limitée : air extérieur chaud ($tExtFmt)",
            "Humidité absolue ext. : $absFormatted g/m³ (${current.humidity}% à $tExtFmt) → Privilégiez l'aération matinale ou en soirée pour conserver la fraîcheur.",
            WeatherAmber
        )
        projectedRh19C < 35 -> Triple(
            "Aérer 5 min (air très sec ~${projectedRh19C}% une fois chauffé)",
            "Humidité absolue ext. basse ($absFormatted g/m³ à $tExtFmt) → Renouvelez l'air brièvement mais évitez de trop assécher l'intérieur à $ref19Fmt (< 35%).",
            WeatherCyan
        )
        projectedRh19C <= 60 -> Triple(
            "Aérer 10 min fera passer l'air intérieur à ~${projectedRh19C}% d'humidité (Air sain)",
            "Humidité absolue ext. : $absFormatted g/m³ (${current.humidity}% à $tExtFmt) → Air sec et sain une fois chauffé à $ref19Fmt.",
            Color(0xFF10B981)
        )
        projectedRh19C <= 68 -> Triple(
            "Aérer 5 à 10 min stabilisera l'air intérieur à ~${projectedRh19C}% d'humidité (Confortable)",
            "Humidité absolue ext. : $absFormatted g/m³ → Renouvellement d'air bénéfique sans excès d'humidité à $ref19Fmt.",
            WeatherCyan
        )
        else -> Triple(
            "Air extérieur humide : privilégiez une aération courte (~${projectedRh19C}% à $ref19Fmt)",
            "Humidité absolue ext. élevée ($absFormatted g/m³) : une aération flash de 3 à 5 min suffit pour renouveler l'air sans humidifier le logement.",
            WeatherAmber
        )
    }

    // 2. Alerte Fenêtres de toit & Impact sonore nocturne (pluie instantanée x rafales)
    val next8h = hourly.take(8)
    val maxGustNext8h = maxOf(current.windGusts, next8h.maxOfOrNull { it.windGusts } ?: current.windGusts)
    val maxRainNext8h = maxOf(current.precipitation, next8h.maxOfOrNull { it.precipitationAmount } ?: 0.0)
    val isRainingNowOrSoon = current.precipitation >= 0.1 || maxRainNext8h >= 0.2 || current.weatherCode in 51..82
    val maxGust8hFmt = WeatherFormatters.formatWindSpeed(maxGustNext8h, units.windSpeed)
    val curGustFmt = WeatherFormatters.formatWindSpeed(current.windGusts, units.windSpeed)
    val curWindFmt = WeatherFormatters.formatWindSpeed(current.windSpeed, units.windSpeed)

    val (roofLabel, roofDetail, roofColor) = when {
        (isRainingNowOrSoon && maxGustNext8h >= 50.0) || current.precipitation >= 2.0 || maxRainNext8h >= 2.5 -> Triple(
            "Fermeture complète requise (pluie battante sous rafales)",
            "Pluie oblique sous rafales ($maxGust8hFmt) : fort bruit de tambourinement & risque d'infiltration sur fenêtres de toit.",
            Color(0xFFEF4444)
        )
        maxGustNext8h >= 55.0 || current.weatherCode in listOf(95, 96, 99) -> Triple(
            "Fermeture préventive (fortes rafales / orage)",
            "Bourrasques attendues ($maxGust8hFmt) : verrouillez les fenêtres de toit pour éviter tout arrachement ou entrée brutale d'air.",
            Color(0xFFEF4444)
        )
        current.precipitation >= 0.35 || maxRainNext8h >= 0.5 || (isRainingNowOrSoon && maxGustNext8h >= 32.0) -> Triple(
            "Bruit d'impact modéré sur vitrages",
            "Pluie modérée & rafales à $maxGust8hFmt : passez les fenêtres de toit en position ventilation sécurisée.",
            WeatherAmber
        )
        isRainingNowOrSoon -> Triple(
            "Pluie fine silencieuse",
            "Gouttes fines sans vent fort ($curGustFmt) : impact acoustique très faible sur les vitrages.",
            WeatherCyan
        )
        else -> Triple(
            if (current.isDay) "Vitrages au sec • Aucune précipitation (0,0 mm)"
            else "Nuit calme sur vitrages • Aucune précipitation (0,0 mm)",
            "Temps sec • Rafales $curGustFmt : ${if (current.isDay) "ouverture et aération sereines." else "entrebâillement nocturne possible."}",
            Color(0xFF10B981)
        )
    }

    // 3. Indice de Déperdition Thermique Éolienne (uniquement pertinent en contexte frais T <= 15°C)
    val isColdOrWet = current.temperature <= 13.5 || (current.temperature <= 15.0 && current.precipitation >= 0.1)
    val (thermalBadge, thermalDetail, thermalColor) = when {
        current.temperature > 15.0 -> Triple(
            "Déperdition chauffage : Nulle ($tExtFmt extérieur)",
            "Température extérieure douce ($tExtFmt) : aucune perte thermique hivernale significative des parois.",
            Color(0xFF10B981)
        )
        (current.windSpeed >= 25.0 || current.windGusts >= 45.0) && isColdOrWet -> Triple(
            "Déperdition thermique : Élevée (vent + pluie froide)",
            "Le vent ($curWindFmt, raf. $curGustFmt) accélère le refroidissement des combles et murs par infiltration d'air.",
            Color(0xFFF97316)
        )
        current.windSpeed >= 16.0 || current.windGusts >= 30.0 || current.temperature <= 7.0 -> Triple(
            "Déperdition thermique : Modérée (infiltration éolienne)",
            "Refroidissement éolien sensible sur les façades exposées ($curWindFmt à $tExtFmt).",
            WeatherAmber
        )
        else -> Triple(
            "Déperdition thermique : Faible (enveloppe stable)",
            "Vent faible ($curWindFmt) : inertie thermique du logement préservée.",
            Color(0xFF10B981)
        )
    }

    return VentilationAdviceData(
        absoluteHumidityGm3 = absHumidityGm3,
        projectedIndoorRh19C = projectedRh19C,
        verdictTitle = verdictTitle,
        verdictDetail = verdictDetail,
        badgeColor = ventColor,
        roofWindowLabel = roofLabel,
        roofWindowDetail = roofDetail,
        roofWindowColor = roofColor,
        thermalLossBadge = thermalBadge,
        thermalLossDetail = thermalDetail,
        thermalLossColor = thermalColor
    )
}

fun computeForestAndSoilTelemetry(
    current: CurrentConditions,
    hourly: List<HourlyForecast>,
    todayForecast: DailyForecast?,
    units: WeatherUnits = WeatherUnits()
): ForestTrailTelemetryData {
    val soilMoist = current.soilMoisture0to7cm.coerceIn(0.05, 0.55)
    val soilTemp = current.soilTemperature0to7cm
    val soilTempFmt = WeatherFormatters.formatTemperature(soilTemp, units.temperature, showUnitSymbol = true, decimals = 1)
    val slice24 = hourly.take(24)
    val rain24hSum = maxOf(
        slice24.sumOf { it.precipitationAmount },
        todayForecast?.precipitationSum ?: 0.0
    )

    // 1. État réel des sentiers & sous-bois (soil_moisture_0_to_7cm & soil_temperature_0_to_7cm)
    val (trailBadge, trailDetail, trailColor) = when {
        soilTemp <= 0.0 || (current.temperature <= 0.0 && soilTemp <= 0.6) -> Triple(
            "Croûte gelée",
            "Sol gelé en surface ($soilTempFmt à 0–7 cm) : sentiers durs et glissants par endroits.",
            Color(0xFF38BDF8)
        )
        soilMoist >= 0.33 || rain24hSum >= 10.0 || (current.precipitation >= 1.0 && soilMoist >= 0.27) -> Triple(
            "Sols saturés / Boueux",
            "Humidité volumétrique élevée (${String.format(Locale.FRANCE, "%.2f", soilMoist)} m³/m³ • cumul ${String.format(Locale.FRANCE, "%.1f", rain24hSum)} mm) : chemins forestiers gorgés d'eau.",
            Color(0xFFF97316)
        )
        soilMoist >= 0.21 || rain24hSum >= 1.5 || current.humidity >= 84 -> Triple(
            "Terre souple (humide en surface)",
            "Humidité du sol à 0–7 cm : ${String.format(Locale.FRANCE, "%.2f", soilMoist)} m³/m³ ($soilTempFmt) • Bonne accroche en sous-bois.",
            WeatherAmber
        )
        else -> Triple(
            "Sol sec & porteur",
            "Humidité du sol à 0–7 cm : ${String.format(Locale.FRANCE, "%.2f", soilMoist)} m³/m³ ($soilTempFmt) • Sentiers fermes et praticables.",
            Color(0xFF10B981)
        )
    }

    // 2. Détecteur du créneau « Accalmie après la pluie » (priorité heures de jour dans les 24h)
    val hadOrWillHaveRain = rain24hSum >= 0.2 || current.precipitation > 0.0 || slice24.any { it.precipitationProbability >= 35 }
    val walkCandidateHours = slice24.filter { it.isDay }.ifEmpty { slice24 }
    var strictCalmRun = mutableListOf<HourlyForecast>()
    var bestStrictRun = emptyList<HourlyForecast>()

    for (h in walkCandidateHours) {
        val isZeroRain = h.precipitationProbability == 0 || (h.precipitationAmount == 0.0 && h.precipitationProbability <= 10)
        val isLightWind = h.windSpeed < 15.0
        if (isZeroRain && isLightWind) {
            strictCalmRun.add(h)
            if (strictCalmRun.size > bestStrictRun.size) {
                bestStrictRun = strictCalmRun.toList()
            }
        } else {
            strictCalmRun = mutableListOf()
        }
    }

    val windThresholdFmt = WeatherFormatters.formatWindSpeed(15.0, units.windSpeed)
    val (calmTitle, calmSubtitle, calmColor) = if (bestStrictRun.isNotEmpty()) {
        val startLbl = bestStrictRun.first().hourLabel
        val lastH = bestStrictRun.last().hourLabel.removeSuffix("h").toIntOrNull() ?: 18
        val endLbl = String.format(Locale.FRANCE, "%02dh", (lastH + 1) % 24)
        val minW = bestStrictRun.minOf { it.windSpeed }
        if (hadOrWillHaveRain) {
            Triple(
                "Créneau « Accalmie après la pluie » : $startLbl – $endLbl (Pluie 0% • Vent ${WeatherFormatters.formatWindSpeed(minW, units.windSpeed)})",
                "Fenêtre diurne sèche et calme (vent < $windThresholdFmt) : conditions agréables en sous-bois.",
                Color(0xFF10B981)
            )
        } else {
            Triple(
                "Créneau balade le plus calme : $startLbl – $endLbl (Pluie 0% • Vent ${WeatherFormatters.formatWindSpeed(minW, units.windSpeed)})",
                "Temps sec de jour et vent faible (< $windThresholdFmt) : conditions paisibles pour marcher en sous-bois.",
                Color(0xFF10B981)
            )
        }
    } else {
        // Find the calmest relative hour in the next 24h daytime slots
        val bestFallback = walkCandidateHours.minByOrNull { it.precipitationProbability * 1.5 + it.windSpeed }
        if (bestFallback != null && bestFallback.precipitationAmount == 0.0 && bestFallback.windSpeed <= 20.0) {
            val hStart = bestFallback.hourLabel
            val hNum = hStart.removeSuffix("h").toIntOrNull() ?: 14
            val hEnd = String.format(Locale.FRANCE, "%02dh", (hNum + 2) % 24)
            Triple(
                "Créneau d'accalmie relative : $hStart – $hEnd (Pluie ${bestFallback.precipitationProbability}% • Vent ${WeatherFormatters.formatWindSpeed(bestFallback.windSpeed, units.windSpeed)})",
                if (hadOrWillHaveRain) "Fenêtre la plus calme de jour après l'humidité : conditions plus favorables en sous-bois."
                else "Fenêtre diurne la plus paisible des prochaines 24h pour une sortie nature.",
                WeatherCyan
            )
        } else {
            Triple(
                "Pas d'accalmie franche (0% pluie & < $windThresholdFmt) sur 24h",
                "Le flux reste soutenu ou humide sur les prochaines 24 heures : privilégiez les allées dégagées.",
                WeatherAmber
            )
        }
    }

    // 3. Risque résiduel en sous-bois : séparer rafales passées (-12h) et rafales prévues (+12h)
    val pastPeakGust = maxOf(current.past12hMaxGusts, current.windGusts).roundToInt()
    val futurePeakGust = (slice24.take(12).maxOfOrNull { it.windGusts } ?: current.windGusts).roundToInt()
    val peakGust12h = maxOf(pastPeakGust, futurePeakGust)
    val hasResidualRisk = peakGust12h >= 55
    val pastGustFmt = WeatherFormatters.formatWindSpeed(pastPeakGust.toDouble(), units.windSpeed)
    val futureGustFmt = WeatherFormatters.formatWindSpeed(futurePeakGust.toDouble(), units.windSpeed)
    val peakGust12hFmt = WeatherFormatters.formatWindSpeed(peakGust12h.toDouble(), units.windSpeed)

    val residualBadge = when {
        pastPeakGust >= 55 -> "Prudence sous-bois : branches fragilisées par les rafales récentes ($pastGustFmt)"
        futurePeakGust >= 55 -> "Rafales fortes prévues ($futureGustFmt) : évitez les secteurs boisés"
        else -> "Sous-bois sécurisés : rafales modérées (max $peakGust12hFmt sur 24h)"
    }

    return ForestTrailTelemetryData(
        soilMoistureM3 = soilMoist,
        soilTempC = soilTemp,
        trailStatusBadge = trailBadge,
        trailStatusDetail = trailDetail,
        trailBadgeColor = trailColor,
        calmWindowTitle = calmTitle,
        calmWindowSubtitle = calmSubtitle,
        calmWindowColor = calmColor,
        hasResidualForestRisk = hasResidualRisk,
        residualRiskPeakGustKmh = peakGust12h,
        residualRiskBadge = residualBadge,
        isSoilTelemetryEstimated = current.isSoilTelemetryEstimated
    )
}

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

    val thermalInversion = remember(current, hourly, city, units) {
        computeThermalInversionTelemetry(current, hourly, city, units)
    }
    // =========================================================================
    // CARTE 0 : DÉTECTEUR D'INVERSION THERMIQUE & BROUILLARD DE VALLÉE (MÉRU / ESCHES)
    // =========================================================================
    Box(
            modifier = modifier
                .fillMaxWidth()
                .roundedCardSurface(
                    backgroundColor = cardBg,
                    borderColor = if (thermalInversion.isInversionActive) {
                        thermalInversion.badgeColor.copy(alpha = 0.45f)
                    } else {
                        cardBorder
                    },
                    cornerRadius = 20.dp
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
                                contentDescription = "Micro-climat & Inversion thermique",
                                tint = thermalInversion.badgeColor.readableOnSurface(ext.isDark),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            AutoResizedText(
                                text = thermalInversion.statusTitle,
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
                                "${WeatherFormatters.formatTemperatureDelta(thermalInversion.deltaTempC, units.temperature, decimals = 1, includeSign = true)} plateau"
                            } else if (thermalInversion.isInversionActive) {
                                "Risque radiatif"
                            } else {
                                "Air brassé"
                            },
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.5.sp
                            ),
                            color = thermalInversion.badgeColor.readableOnSurface(ext.isDark).readableOnSurface(ext.isDark),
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
                            text = if (thermalInversion.hasValleyFogRisk) "Brouillard / Rosée $dewFmt"
                            else "Rosée $dewFmt",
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
                            "${WeatherFormatters.formatTemperature(thermalInversion.plateauTempC, units.temperature, showUnitSymbol = true, decimals = 1)} • Sonde Nord"
                        } else {
                            val visKm = current.visibilityMeters / 1000.0
                            val visStr = if (visKm >= 1.0) "${String.format(Locale.FRANCE, "%.1f", visKm)} km" else "${current.visibilityMeters.roundToInt()} m"
                            "Vent ${WeatherFormatters.formatWindSpeed(current.windSpeed, units.windSpeed)} • Vis. $visStr"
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
                                if (thermalInversion.isInversionActive) "Couche supérieure mesurée" else "Gradient normal mesuré"
                            } else {
                                if (thermalInversion.isInversionActive) "Stagnation d'air frais au sol" else "Brassage atmosphérique normal"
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

    val homeComfort = remember(current, hourly, units) {
        computeVentilationAndHomeComfort(current, hourly, units)
    }
    // =========================================================================
    // CARTE 1 : CONFORT DOMESTIQUE & ENVELOPPE DU LOGEMENT
    // =========================================================================
    Box(
        modifier = modifier
            .fillMaxWidth()
            .roundedCardSurface(cardBg, cardBorder, cornerRadius = 20.dp)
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
                                contentDescription = "Confort domestique",
                                tint = ext.accentCyan,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "Habitat, Aération & Toiture",
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.5.sp
                                ),
                                color = ext.textPrimary
                            )
                            Text(
                                text = "Humidité absolue (g/m³), Velux & thermique éolienne",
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
                            text = "${String.format(Locale.FRANCE, "%.1f", homeComfort.absoluteHumidityGm3)} g/m³",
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
                                "Conseiller d'aération (Projection à ${WeatherFormatters.formatTemperature(19.0, units.temperature, showUnitSymbol = true)})"
                            } else {
                                "Conseiller d'aération (Gestion chaleur estivale)"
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
                            text = "Fenêtres de toit & Impact sonore nocturne",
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

    val forestTelemetry = remember(current, hourly, todayForecast, units) {
        computeForestAndSoilTelemetry(current, hourly, todayForecast, units)
    }
    // =========================================================================
    // CARTE 2 : SENTIERS, SOUS-BOIS & SOLS (OPEN-METEO 0–7 CM)
    // =========================================================================
    Box(
        modifier = modifier
            .fillMaxWidth()
            .roundedCardSurface(cardBg, cardBorder, cornerRadius = 20.dp)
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
                                contentDescription = "Sentiers et sous-bois",
                                tint = forestTelemetry.trailBadgeColor.readableOnSurface(ext.isDark),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "Sentiers, Sous-Bois & Sols (0–7 cm)",
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.5.sp
                                ),
                                color = ext.textPrimary
                            )
                            Text(
                                text = if (forestTelemetry.isSoilTelemetryEstimated) {
                                    "Estimation météo locale (données sol 0–7 cm non fournies)"
                                } else {
                                    "Modèle sol 0–7 cm (Open-Meteo) & créneau balade"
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
                        Text(
                            text = if (forestTelemetry.isSoilTelemetryEstimated) {
                                "Est. ~${(forestTelemetry.soilMoistureM3 * 100).roundToInt()}% vol."
                            } else {
                                "${(forestTelemetry.soilMoistureM3 * 100).roundToInt()}% vol."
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
                            text = "État des sentiers : ${forestTelemetry.trailStatusBadge}",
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
                                "Sol ~${WeatherFormatters.formatTemperature(forestTelemetry.soilTempC, units.temperature, showUnitSymbol = true, decimals = 1)} (est.)"
                            } else {
                                "Sol ${WeatherFormatters.formatTemperature(forestTelemetry.soilTempC, units.temperature, showUnitSymbol = true, decimals = 1)}"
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
