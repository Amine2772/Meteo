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
    units: WeatherUnits = WeatherUnits(),
    isExpert: Boolean = false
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

    val cityDisplayName = city.localizedDisplayName()
    val valleyName = if (isMeruOrEsches) {
        AppStrings.tr("la vallée de l'Esches", "the Esches valley")
    } else {
        AppStrings.tr("la cuvette de $cityDisplayName", "the $cityDisplayName basin")
    }
    val plateauName = if (isMeruOrEsches) {
        AppStrings.tr("le plateau du Pays de Thelle", "the Pays de Thelle plateau")
    } else {
        AppStrings.tr("les hauteurs voisines", "nearby higher ground")
    }
    val subtitleLoc = if (hasMeasuredProbe) {
        if (isMeruOrEsches) {
            AppStrings.tr(
                "Cuvette de l'Esches (~${valleyElev} m) vs Plateau du Thelle (~${plateauElev} m, +3 km N)",
                "Esches valley (~${valleyElev} m) vs Thelle plateau (~${plateauElev} m, +3 km N)"
            )
        } else {
            AppStrings.tr(
                "Point bas $cityDisplayName (~${valleyElev} m) vs Plateau (~${plateauElev} m)",
                "$cityDisplayName low point (~${valleyElev} m) vs Plateau (~${plateauElev} m)"
            )
        }
    } else {
        AppStrings.tr(
            "Analyse radiative locale • $cityDisplayName (alt. ~${valleyElev} m)",
            "Local radiative analysis • $cityDisplayName (elev. ~${valleyElev} m)"
        )
    }
    val lowLabel = if (hasMeasuredProbe) {
        if (isMeruOrEsches) {
            AppStrings.tr("Fond de vallée (~${valleyElev} m)", "Valley floor (~${valleyElev} m)")
        } else {
            AppStrings.tr("Basse altitude (~${valleyElev} m)", "Low ground (~${valleyElev} m)")
        }
    } else {
        AppStrings.tr("Air au sol (~${valleyElev} m)", "Surface air (~${valleyElev} m)")
    }
    val highLabel = if (hasMeasuredProbe) {
        if (isMeruOrEsches) {
            AppStrings.tr("Plateau Thelle (~${plateauElev} m)", "Thelle plateau (~${plateauElev} m)")
        } else {
            AppStrings.tr("Plateau (~${plateauElev} m)", "Plateau (~${plateauElev} m)")
        }
    } else {
        AppStrings.tr("Brassage & Visibilité", "Mixing & Visibility")
    }

    val dewSpread = (valleyTemp - current.dewPoint).coerceAtLeast(0.0)
    val isCalmWind = current.windSpeed <= 12.0
    val hasActiveFogCode = current.weatherCode == 45 || current.weatherCode == 48 ||
        (current.isVisibilityAvailable && current.visibilityMeters < 1500.0)
    val isNearSaturation = current.humidity >= 88 && dewSpread <= 2.0
    val isHighHumidityOrFog = hasActiveFogCode || isNearSaturation ||
        (current.isVisibilityAvailable && current.visibilityMeters < 4500.0 && current.humidity >= 84)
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
            AppStrings.tr("Micro-climat : Inversion thermique active", "Microclimate: Active thermal inversion"),
            if (isMeruOrEsches && isPlateauClear) {
                AppStrings.tr(
                    "Brouillard dense plaqué dans la vallée de l'Esches • Plateaux dégagés au-dessus de la couche",
                    "Dense fog trapped in the Esches valley • Clear plateaus above the layer"
                )
            } else if (isMeruOrEsches) {
                AppStrings.tr(
                    "Brouillard d'inversion actif dans la vallée de l'Esches",
                    "Active inversion fog in the Esches valley"
                )
            } else {
                AppStrings.tr(
                    "Brouillard d'inversion plaqué sur $valleyName • Hauteurs plus douces au-dessus de la couche",
                    "Inversion fog trapped over $valleyName • Milder air above the layer"
                )
            },
            AppStrings.tr(
                "Mesure double point Open-Meteo : $valleyFmt en point bas (~${valleyElev} m) contre $plateauFmt sur $plateauName (~${plateauElev} m, écart réel $deltaFormatted). L'air froid et humide stagne près du sol.",
                "Open-Meteo dual-probe reading: $valleyFmt at the low point (~${valleyElev} m) vs $plateauFmt on $plateauName (~${plateauElev} m, measured delta $deltaFormatted). Cold, humid air is stagnating near the ground."
            ),
            WeatherAmber
        )
        isInversionNow && hasFog -> Quadruple(
            AppStrings.tr("Micro-climat : Inversion radiative & brouillard", "Microclimate: Radiative inversion & fog"),
            AppStrings.tr(
                "Air froid et brouillard radiatif plaqués au sol à $cityDisplayName",
                "Cold air and radiative fog trapped at ground level in $cityDisplayName"
            ),
            if (isExpert) {
                AppStrings.tr(
                    "Vent calme ($windFmt), air quasi saturé (${current.humidity}%, écart rosée $dewSpreadFormatted) : refroidissement radiatif actif près du sol à $cityDisplayName.",
                    "Calm wind ($windFmt), near-saturated air (${current.humidity}%, dew spread $dewSpreadFormatted): active radiative cooling near the ground in $cityDisplayName."
                )
            } else {
                AppStrings.tr(
                    "Vent calme ($windFmt) et air très humide (${current.humidity}%) : l'air se refroidit vite près du sol à $cityDisplayName.",
                    "Calm wind ($windFmt) and very humid air (${current.humidity}%): air is cooling rapidly near the ground in $cityDisplayName."
                )
            },
            WeatherAmber
        )
        isInversionNow && hasMeasuredProbe -> Quadruple(
            AppStrings.tr("Micro-climat : Inversion thermique active", "Microclimate: Active thermal inversion"),
            when {
                hasFrost && isMeruOrEsches -> AppStrings.tr(
                    "Air froid piégé dans la vallée de l'Esches • Risque de gelée blanche en fond de cuvette",
                    "Cold air trapped in the Esches valley • Risk of ground frost on the valley floor"
                )
                isMeruOrEsches -> AppStrings.tr(
                    "Inversion thermique mesurée : air plus frais dans la vallée de l'Esches que sur le plateau",
                    "Measured thermal inversion: cooler air in the Esches valley than on the plateau"
                )
                hasFrost -> AppStrings.tr(
                    "Air froid piégé dans $valleyName • Risque de gelée blanche au sol",
                    "Cold air trapped in $valleyName • Risk of ground frost"
                )
                else -> AppStrings.tr(
                    "Inversion thermique mesurée entre $valleyName et les hauteurs",
                    "Measured thermal inversion between $valleyName and higher ground"
                )
            },
            AppStrings.tr(
                "Écart thermique mesuré entre le point bas (~${valleyElev} m : $valleyFmt) et $plateauName (~${plateauElev} m : $plateauFmt, écart $deltaFormatted).",
                "Measured temperature gap between the low point (~${valleyElev} m: $valleyFmt) and $plateauName (~${plateauElev} m: $plateauFmt, delta $deltaFormatted)."
            ),
            WeatherCyan
        )
        isInversionNow -> Quadruple(
            AppStrings.tr("Micro-climat : Inversion radiative favorable", "Microclimate: Radiative inversion likely"),
            if (hasFrost) {
                AppStrings.tr(
                    "Refroidissement nocturne marqué à $cityDisplayName • Risque de gelée blanche au sol",
                    "Sharp overnight cooling in $cityDisplayName • Risk of ground frost"
                )
            } else {
                AppStrings.tr(
                    "Refroidissement nocturne près du sol à $cityDisplayName (air calme et humide)",
                    "Overnight cooling near the ground in $cityDisplayName (calm, humid air)"
                )
            },
            if (isExpert) {
                AppStrings.tr(
                    "Nuit calme ($windFmt) et humidité élevée (${current.humidity}%, rosée à ${WeatherFormatters.formatTemperature(current.dewPoint, units.temperature, showUnitSymbol = true, decimals = 1)}) propices à la stagnation d'air frais près du sol.",
                    "Calm night ($windFmt) and high humidity (${current.humidity}%, dew point ${WeatherFormatters.formatTemperature(current.dewPoint, units.temperature, showUnitSymbol = true, decimals = 1)}) favor stagnant cool air near the ground."
                )
            } else {
                AppStrings.tr(
                    "Nuit calme ($windFmt) et air humide (${current.humidity}%) : l'air frais a tendance à stagner près du sol.",
                    "Calm night ($windFmt) and humid air (${current.humidity}%): cool air tends to linger near the ground."
                )
            },
            WeatherCyan
        )
        nextNightMinWind <= 10.0 && nextNightMaxHum >= 86 -> Quadruple(
            if (isMeruOrEsches) {
                AppStrings.tr(
                    "Micro-climat : Risque d'inversion nocturne (Vallée de l'Esches)",
                    "Microclimate: Overnight inversion risk (Esches valley)"
                )
            } else {
                AppStrings.tr(
                    "Micro-climat : Risque d'inversion nocturne ($cityDisplayName)",
                    "Microclimate: Overnight inversion risk ($cityDisplayName)"
                )
            },
            if (isMeruOrEsches) {
                AppStrings.tr(
                    "Conditions favorables aux brumes de vallée cette nuit dans la cuvette de l'Esches",
                    "Conditions favorable for valley mist tonight in the Esches valley"
                )
            } else {
                AppStrings.tr(
                    "Conditions favorables au refroidissement radiatif et aux brumes cette nuit à $cityDisplayName",
                    "Conditions favorable for radiative cooling and mist tonight in $cityDisplayName"
                )
            },
            if (hasMeasuredProbe) {
                AppStrings.tr(
                    "Air actuellement brassé ($valleyFmt à ${valleyElev} m vs $plateauFmt à ${plateauElev} m), mais l'accalmie prévue cette nuit (vent < $nightWindFmt, hum. ${nextNightMaxHum}%) favorisera la fraîcheur en point bas.",
                    "Air is currently mixed ($valleyFmt at ${valleyElev} m vs $plateauFmt at ${plateauElev} m), but lighter winds overnight (< $nightWindFmt, humidity ${nextNightMaxHum}%) will cool the low point."
                )
            } else {
                AppStrings.tr(
                    "Air actuellement brassé ($windFmt), mais le vent faiblira cette nuit (< $nightWindFmt, hum. ${nextNightMaxHum}%) en favorisant la condensation près du sol.",
                    "Air is currently mixed ($windFmt), but wind will ease overnight (< $nightWindFmt, humidity ${nextNightMaxHum}%), promoting surface condensation."
                )
            },
            WeatherCyan
        )
        else -> Quadruple(
            if (isMeruOrEsches && hasMeasuredProbe) {
                AppStrings.tr(
                    "Micro-climat : Vallée de l'Esches (${valleyElev} m) vs Plateau (${plateauElev} m)",
                    "Microclimate: Esches valley (${valleyElev} m) vs Plateau (${plateauElev} m)"
                )
            } else {
                AppStrings.tr(
                    "Micro-climat & Stabilité • $cityDisplayName",
                    "Microclimate & Stability • $cityDisplayName"
                )
            },
            AppStrings.tr(
                "Brassage atmosphérique actif • Pas d'inversion thermique détectée",
                "Active atmospheric mixing • No thermal inversion detected"
            ),
            if (hasMeasuredProbe) {
                AppStrings.tr(
                    "Le vent ($windFmt) homogénéise la masse d'air entre $valleyName (~${valleyElev} m : $valleyFmt) et $plateauName (~${plateauElev} m : $plateauFmt).",
                    "Wind ($windFmt) is mixing the air mass evenly between $valleyName (~${valleyElev} m: $valleyFmt) and $plateauName (~${plateauElev} m: $plateauFmt)."
                )
            } else {
                if (isExpert) {
                    AppStrings.tr(
                        "Le vent ($windFmt) et l'écart au point de rosée ($dewSpreadFormatted) assurent un brassage normal de l'air près du sol à $cityDisplayName.",
                        "Wind ($windFmt) and dew point spread ($dewSpreadFormatted) maintain normal surface air mixing in $cityDisplayName."
                    )
                } else {
                    AppStrings.tr(
                        "Le vent ($windFmt) et une humidité équilibrée (${current.humidity}%) assurent un brassage normal de l'air à $cityDisplayName.",
                        "Wind ($windFmt) and balanced humidity (${current.humidity}%) keep surface air well mixed in $cityDisplayName."
                    )
                }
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
    val absFormatted = String.format(AppStrings.locale, "%.1f", absHumidityGm3)
    val tExtFmt = WeatherFormatters.formatTemperature(tExt, units.temperature, showUnitSymbol = true)
    val ref19Fmt = WeatherFormatters.formatTemperature(19.0, units.temperature, showUnitSymbol = true)

    val (verdictTitle, verdictDetail, ventColor) = when {
        tExt >= 28.0 -> Triple(
            AppStrings.tr(
                "Évitez d'aérer en journée : forte chaleur extérieure ($tExtFmt)",
                "Avoid airing out during the day: outdoor heat ($tExtFmt)"
            ),
            AppStrings.tr(
                "Humidité absolue ext. : $absFormatted g/m³ (${current.humidity}% à $tExtFmt) → Gardez fenêtres et volets fermés ; aérez la nuit ou tôt le matin.",
                "Outdoor abs. humidity: $absFormatted g/m³ (${current.humidity}% at $tExtFmt) → Keep windows and shutters closed; ventilate at night or early morning."
            ),
            Color(0xFFF97316)
        )
        tExt >= 24.0 -> Triple(
            AppStrings.tr(
                "Aération limitée : air extérieur chaud ($tExtFmt)",
                "Limited ventilation: warm outdoor air ($tExtFmt)"
            ),
            AppStrings.tr(
                "Humidité absolue ext. : $absFormatted g/m³ (${current.humidity}% à $tExtFmt) → Privilégiez l'aération matinale ou en soirée pour conserver la fraîcheur.",
                "Outdoor abs. humidity: $absFormatted g/m³ (${current.humidity}% at $tExtFmt) → Ventilate in the morning or evening to keep indoor air cool."
            ),
            WeatherAmber
        )
        tExt >= 19.0 -> {
            when {
                rhExt < 35 -> Triple(
                    AppStrings.tr(
                        "Aérer 5 min (air extérieur sec : ${rhExt}%)",
                        "Air out 5 min (dry outdoor air: ${rhExt}%)"
                    ),
                    AppStrings.tr(
                        "Humidité absolue ext. basse ($absFormatted g/m³ à $tExtFmt) → Renouvelez l'air brièvement pour éviter de trop assécher l'intérieur.",
                        "Low outdoor abs. humidity ($absFormatted g/m³ at $tExtFmt) → Refresh briefly to avoid over-drying indoor air."
                    ),
                    WeatherCyan
                )
                rhExt <= 60 -> Triple(
                    AppStrings.tr(
                        "Aérer 10 min (air extérieur sain : ${rhExt}% à $tExtFmt)",
                        "Air out 10 min (healthy outdoor air: ${rhExt}% at $tExtFmt)"
                    ),
                    AppStrings.tr(
                        "Humidité absolue ext. : $absFormatted g/m³ → Conditions agréables sans chauffage nécessaire.",
                        "Outdoor abs. humidity: $absFormatted g/m³ → Pleasant conditions with no heating needed."
                    ),
                    Color(0xFF10B981)
                )
                else -> Triple(
                    AppStrings.tr(
                        "Air extérieur humide (${rhExt}% à $tExtFmt) : aération courte",
                        "Humid outdoor air (${rhExt}% at $tExtFmt): brief airing"
                    ),
                    AppStrings.tr(
                        "Humidité absolue ext. élevée ($absFormatted g/m³) : une aération flash de 3 à 5 min suffit pour renouveler l'air.",
                        "High outdoor abs. humidity ($absFormatted g/m³): a quick 3–5 min airing refreshes indoor air."
                    ),
                    WeatherAmber
                )
            }
        }
        projectedRh19C < 35 -> Triple(
            AppStrings.tr(
                "Aérer 5 min (air très sec ~${projectedRh19C}% une fois chauffé)",
                "Air out 5 min (very dry air ~${projectedRh19C}% when heated)"
            ),
            AppStrings.tr(
                "Humidité absolue ext. basse ($absFormatted g/m³ à $tExtFmt) → Renouvelez l'air brièvement mais évitez de trop assécher l'intérieur à $ref19Fmt (< 35%).",
                "Low outdoor abs. humidity ($absFormatted g/m³ at $tExtFmt) → Refresh briefly without over-drying indoor air at $ref19Fmt (< 35%)."
            ),
            WeatherCyan
        )
        projectedRh19C <= 60 -> Triple(
            AppStrings.tr(
                "Aérer 10 min fera passer l'air intérieur à ~${projectedRh19C}% d'humidité (Air sain)",
                "Air out 10 min to bring indoor air to ~${projectedRh19C}% humidity (Healthy)"
            ),
            AppStrings.tr(
                "Humidité absolue ext. : $absFormatted g/m³ (${current.humidity}% à $tExtFmt) → Air sec et sain une fois chauffé à $ref19Fmt.",
                "Outdoor abs. humidity: $absFormatted g/m³ (${current.humidity}% at $tExtFmt) → Dry, healthy air once warmed to $ref19Fmt."
            ),
            Color(0xFF10B981)
        )
        projectedRh19C <= 68 -> Triple(
            AppStrings.tr(
                "Aérer 5 à 10 min stabilisera l'air intérieur à ~${projectedRh19C}% d'humidité (Confortable)",
                "Air out 5–10 min to stabilize indoor air at ~${projectedRh19C}% humidity (Comfortable)"
            ),
            AppStrings.tr(
                "Humidité absolue ext. : $absFormatted g/m³ → Renouvellement d'air bénéfique sans excès d'humidité à $ref19Fmt.",
                "Outdoor abs. humidity: $absFormatted g/m³ → Beneficial air exchange without excess humidity at $ref19Fmt."
            ),
            WeatherCyan
        )
        else -> Triple(
            AppStrings.tr(
                "Air extérieur humide : privilégiez une aération courte (~${projectedRh19C}% à $ref19Fmt)",
                "Humid outdoor air: keep airing brief (~${projectedRh19C}% at $ref19Fmt)"
            ),
            AppStrings.tr(
                "Humidité absolue ext. élevée ($absFormatted g/m³) : une aération flash de 3 à 5 min suffit pour renouveler l'air sans humidifier le logement.",
                "High outdoor abs. humidity ($absFormatted g/m³): a quick 3–5 min airing refreshes the room without trapping moisture."
            ),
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
            AppStrings.tr(
                "Fermeture complète requise (pluie battante sous rafales)",
                "Keep fully closed (driving rain & gusts)"
            ),
            AppStrings.tr(
                "Pluie oblique sous rafales ($maxGust8hFmt) : fort bruit de tambourinement & risque d'infiltration sur fenêtres de toit.",
                "Wind-driven rain ($maxGust8hFmt): heavy drumming noise & leak risk on skylights."
            ),
            Color(0xFFEF4444)
        )
        maxGustNext8h >= 55.0 || current.weatherCode in listOf(95, 96, 99) -> Triple(
            AppStrings.tr(
                "Fermeture préventive (fortes rafales / orage)",
                "Close preventively (strong gusts / storm)"
            ),
            AppStrings.tr(
                "Bourrasques attendues ($maxGust8hFmt) : verrouillez les fenêtres de toit pour éviter tout arrachement ou entrée brutale d'air.",
                "Gusts expected ($maxGust8hFmt): lock skylights to prevent slamming or sudden drafts."
            ),
            Color(0xFFEF4444)
        )
        current.precipitation >= 0.35 || maxRainNext8h >= 0.5 || (isRainingNowOrSoon && maxGustNext8h >= 32.0) -> Triple(
            AppStrings.tr(
                "Bruit d'impact modéré sur vitrages",
                "Moderate rain noise on glass"
            ),
            AppStrings.tr(
                "Pluie modérée & rafales à $maxGust8hFmt : passez les fenêtres de toit en position ventilation sécurisée.",
                "Moderate rain & gusts at $maxGust8hFmt: switch skylights to trickle-vent position."
            ),
            WeatherAmber
        )
        isRainingNowOrSoon -> Triple(
            AppStrings.tr("Pluie fine silencieuse", "Quiet light rain"),
            AppStrings.tr(
                "Gouttes fines sans vent fort ($curGustFmt) : impact acoustique très faible sur les vitrages.",
                "Fine drops without strong wind ($curGustFmt): very low noise impact on roof windows."
            ),
            WeatherCyan
        )
        else -> Triple(
            if (current.isDay) {
                AppStrings.tr(
                    "Vitrages au sec • Aucune précipitation (0,0 mm)",
                    "Dry glass • No precipitation (0.0 mm)"
                )
            } else {
                AppStrings.tr(
                    "Nuit calme sur vitrages • Aucune précipitation (0,0 mm)",
                    "Quiet night on glass • No precipitation (0.0 mm)"
                )
            },
            if (current.isDay) {
                AppStrings.tr(
                    "Temps sec • Rafales $curGustFmt : ouverture et aération sereines.",
                    "Dry weather • Gusts $curGustFmt: safe to open and ventilate."
                )
            } else {
                AppStrings.tr(
                    "Temps sec • Rafales $curGustFmt : entrebâillement nocturne possible.",
                    "Dry weather • Gusts $curGustFmt: night crack ventilation possible."
                )
            },
            Color(0xFF10B981)
        )
    }

    // 3. Indice de Déperdition Thermique Éolienne (uniquement pertinent en contexte frais T <= 15°C)
    val isColdOrWet = current.temperature <= 13.5 || (current.temperature <= 15.0 && current.precipitation >= 0.1)
    val (thermalBadge, thermalDetail, thermalColor) = when {
        current.temperature > 15.0 -> Triple(
            AppStrings.tr(
                "Déperdition chauffage : Nulle ($tExtFmt extérieur)",
                "Heating loss: None ($tExtFmt outdoors)"
            ),
            AppStrings.tr(
                "Température extérieure douce ($tExtFmt) : aucune perte thermique hivernale significative des parois.",
                "Mild outdoor temperature ($tExtFmt): no significant winter heat loss through walls."
            ),
            Color(0xFF10B981)
        )
        (current.windSpeed >= 25.0 || current.windGusts >= 45.0) && isColdOrWet -> Triple(
            AppStrings.tr(
                "Déperdition thermique : Élevée (vent + pluie froide)",
                "Heat loss: High (wind + cold rain)"
            ),
            AppStrings.tr(
                "Le vent ($curWindFmt, raf. $curGustFmt) accélère le refroidissement des combles et murs par infiltration d'air.",
                "Wind ($curWindFmt, gusts $curGustFmt) accelerates attic and wall cooling via air infiltration."
            ),
            Color(0xFFF97316)
        )
        current.windSpeed >= 16.0 || current.windGusts >= 30.0 || current.temperature <= 7.0 -> Triple(
            AppStrings.tr(
                "Déperdition thermique : Modérée (infiltration éolienne)",
                "Heat loss: Moderate (wind draft)"
            ),
            AppStrings.tr(
                "Refroidissement éolien sensible sur les façades exposées ($curWindFmt à $tExtFmt).",
                "Noticeable wind chill on exposed facades ($curWindFmt at $tExtFmt)."
            ),
            WeatherAmber
        )
        else -> Triple(
            AppStrings.tr(
                "Déperdition thermique : Faible (enveloppe stable)",
                "Heat loss: Low (stable envelope)"
            ),
            AppStrings.tr(
                "Vent faible ($curWindFmt) : inertie thermique du logement préservée.",
                "Light wind ($curWindFmt): home thermal inertia is well preserved."
            ),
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
            AppStrings.tr("Croûte gelée", "Frozen crust"),
            AppStrings.tr(
                "Sol gelé en surface ($soilTempFmt à 0–7 cm) : sentiers durs et glissants par endroits.",
                "Frozen surface soil ($soilTempFmt at 0–7 cm): hard trails with slippery patches."
            ),
            Color(0xFF38BDF8)
        )
        soilMoist >= 0.33 || rain24hSum >= 10.0 || (current.precipitation >= 1.0 && soilMoist >= 0.27) -> Triple(
            AppStrings.tr("Sols saturés / Boueux", "Saturated / Muddy"),
            AppStrings.tr(
                "Humidité volumétrique élevée (${String.format(AppStrings.locale, "%.2f", soilMoist)} m³/m³ • cumul ${String.format(AppStrings.locale, "%.1f", rain24hSum)} mm) : chemins forestiers gorgés d'eau.",
                "High soil moisture (${String.format(AppStrings.locale, "%.2f", soilMoist)} m³/m³ • total ${String.format(AppStrings.locale, "%.1f", rain24hSum)} mm): waterlogged forest trails."
            ),
            Color(0xFFF97316)
        )
        soilMoist >= 0.21 || rain24hSum >= 1.5 || current.humidity >= 84 -> Triple(
            AppStrings.tr("Terre souple (humide en surface)", "Soft ground (damp surface)"),
            AppStrings.tr(
                "Humidité du sol à 0–7 cm : ${String.format(AppStrings.locale, "%.2f", soilMoist)} m³/m³ ($soilTempFmt) • Bonne accroche en sous-bois.",
                "Soil moisture 0–7 cm: ${String.format(AppStrings.locale, "%.2f", soilMoist)} m³/m³ ($soilTempFmt) • Good grip under trees."
            ),
            WeatherAmber
        )
        else -> Triple(
            AppStrings.tr("Sol sec & porteur", "Dry & firm"),
            AppStrings.tr(
                "Humidité du sol à 0–7 cm : ${String.format(AppStrings.locale, "%.2f", soilMoist)} m³/m³ ($soilTempFmt) • Sentiers fermes et praticables.",
                "Soil moisture 0–7 cm: ${String.format(AppStrings.locale, "%.2f", soilMoist)} m³/m³ ($soilTempFmt) • Firm, dry trails."
            ),
            Color(0xFF10B981)
        )
    }

    // 2. Détecteur du créneau « Accalmie après la pluie » (priorité heures de jour contiguës dans les 24h)
    val hadOrWillHaveRain = rain24hSum >= 0.2 || current.precipitation > 0.0 || slice24.any { it.precipitationProbability >= 35 }
    val requireDaytime = slice24.any { it.isDay }
    val walkCandidateHours = if (requireDaytime) slice24.filter { it.isDay } else slice24
    var strictCalmRun = mutableListOf<HourlyForecast>()
    var bestStrictRun = emptyList<HourlyForecast>()

    // Iterate over contiguous slice24 so today's evening never merges across darkness with tomorrow morning
    for (h in slice24) {
        val isZeroRain = h.precipitationAmount == 0.0 && h.precipitationProbability <= 10
        val isLightWind = h.windSpeed < 15.0
        if ((!requireDaytime || h.isDay) && isZeroRain && isLightWind) {
            strictCalmRun.add(h)
            if (strictCalmRun.size > bestStrictRun.size) {
                bestStrictRun = strictCalmRun.toList()
            }
        } else {
            strictCalmRun = mutableListOf()
        }
    }

    val windThresholdFmt = WeatherFormatters.formatWindSpeed(15.0, units.windSpeed)
    val hourFmt = if (AppStrings.isEn) "%02d:00" else "%02dh"
    val (calmTitle, calmSubtitle, calmColor) = if (bestStrictRun.isNotEmpty()) {
        val startLbl = WeatherFormatters.formatLocalizedHour(bestStrictRun.first().hourLabel)
        val lastH = bestStrictRun.last().hourLabel.substringBefore("h").substringBefore(":").toIntOrNull() ?: 18
        val endLbl = String.format(AppStrings.locale, hourFmt, (lastH + 1) % 24)
        val minW = bestStrictRun.minOf { it.windSpeed }
        val minWFmt = WeatherFormatters.formatWindSpeed(minW, units.windSpeed)
        if (hadOrWillHaveRain) {
            Triple(
                AppStrings.tr(
                    "Créneau « Accalmie après la pluie » : $startLbl – $endLbl (Pluie 0% • Vent $minWFmt)",
                    "Post-rain calm window: $startLbl – $endLbl (Rain 0% • Wind $minWFmt)"
                ),
                AppStrings.tr(
                    "Fenêtre diurne sèche et calme (vent < $windThresholdFmt) : conditions agréables en sous-bois.",
                    "Dry, calm daytime window (wind < $windThresholdFmt): pleasant conditions in the woods."
                ),
                Color(0xFF10B981)
            )
        } else {
            Triple(
                AppStrings.tr(
                    "Créneau balade le plus calme : $startLbl – $endLbl (Pluie 0% • Vent $minWFmt)",
                    "Calmest walk window: $startLbl – $endLbl (Rain 0% • Wind $minWFmt)"
                ),
                AppStrings.tr(
                    "Temps sec de jour et vent faible (< $windThresholdFmt) : conditions paisibles pour marcher en sous-bois.",
                    "Dry daytime weather and light wind (< $windThresholdFmt): peaceful conditions for a forest walk."
                ),
                Color(0xFF10B981)
            )
        }
    } else {
        // Find the calmest relative hour in the next 24h daytime slots
        val bestFallback = walkCandidateHours.minByOrNull { it.precipitationProbability * 1.5 + it.windSpeed }
        if (bestFallback != null && bestFallback.precipitationAmount == 0.0 && bestFallback.windSpeed <= 20.0) {
            val hStart = WeatherFormatters.formatLocalizedHour(bestFallback.hourLabel)
            val hNum = bestFallback.hourLabel.substringBefore("h").substringBefore(":").toIntOrNull() ?: 14
            val hEnd = String.format(AppStrings.locale, hourFmt, (hNum + 2) % 24)
            val fbWindFmt = WeatherFormatters.formatWindSpeed(bestFallback.windSpeed, units.windSpeed)
            Triple(
                AppStrings.tr(
                    "Créneau d'accalmie relative : $hStart – $hEnd (Pluie ${bestFallback.precipitationProbability}% • Vent $fbWindFmt)",
                    "Relative lull window: $hStart – $hEnd (Rain ${bestFallback.precipitationProbability}% • Wind $fbWindFmt)"
                ),
                if (hadOrWillHaveRain) {
                    AppStrings.tr(
                        "Fenêtre la plus calme de jour après l'humidité : conditions plus favorables en sous-bois.",
                        "Calmest daytime window after moisture: better conditions under the canopy."
                    )
                } else {
                    AppStrings.tr(
                        "Fenêtre diurne la plus paisible des prochaines 24h pour une sortie nature.",
                        "Calmest daytime window over the next 24h for a nature outing."
                    )
                },
                WeatherCyan
            )
        } else {
            Triple(
                AppStrings.tr(
                    "Pas d'accalmie franche (0% pluie & < $windThresholdFmt) sur 24h",
                    "No clear calm window (0% rain & < $windThresholdFmt) in 24h"
                ),
                AppStrings.tr(
                    "Le flux reste soutenu ou humide sur les prochaines 24 heures : privilégiez les allées dégagées.",
                    "Conditions remain breezy or damp over the next 24 hours: stick to open paths."
                ),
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
        pastPeakGust >= 55 -> AppStrings.tr(
            "Prudence sous-bois : branches fragilisées par les rafales récentes ($pastGustFmt)",
            "Woodland caution: branches weakened by recent gusts ($pastGustFmt)"
        )
        futurePeakGust >= 55 -> AppStrings.tr(
            "Rafales fortes prévues ($futureGustFmt) : évitez les secteurs boisés",
            "Strong gusts forecast ($futureGustFmt): avoid wooded areas"
        )
        else -> AppStrings.tr(
            "Sous-bois sécurisés : rafales modérées (max $peakGust12hFmt sur 24h)",
            "Wooded trails safe: moderate gusts (max $peakGust12hFmt in 24h)"
        )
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
    val forestTelemetry = remember(current, hourly, todayForecast, units, isEn) {
        computeForestAndSoilTelemetry(current, hourly, todayForecast, units)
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
                                    tr(
                                        "Estimation météo locale (données sol 0–7 cm non fournies)",
                                        "Local weather estimate (0–7 cm soil data unavailable)"
                                    )
                                } else {
                                    tr(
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
