package fr.meteomeru.app.ui.components

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.data.model.CurrentConditions
import fr.meteomeru.app.data.model.DailyForecast
import fr.meteomeru.app.data.model.HourlyForecast
import fr.meteomeru.app.ui.theme.WeatherAmber
import fr.meteomeru.app.ui.theme.WeatherCyan
import fr.meteomeru.app.ui.util.WeatherFormatters
import fr.meteomeru.app.util.AppStrings
import fr.meteomeru.app.util.WeatherUnits
import kotlin.math.exp
import kotlin.math.roundToInt


@Immutable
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

@Immutable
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

@Immutable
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

    val isMeruOrEsches = city.isDefault ||
        city.id == "city_meru" ||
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
        if (isExpert) {
            AppStrings.tr(
                "Analyse radiative locale • $cityDisplayName (alt. ~${valleyElev} m)",
                "Local radiative analysis • $cityDisplayName (elev. ~${valleyElev} m)"
            )
        } else {
            AppStrings.tr(
                "Air frais & brouillard local • $cityDisplayName (alt. ~${valleyElev} m)",
                "Local cool air & fog • $cityDisplayName (elev. ~${valleyElev} m)"
            )
        }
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
            if (isExpert) {
                AppStrings.tr(
                    "Air froid et brouillard radiatif plaqués au sol à $cityDisplayName",
                    "Cold air and radiative fog trapped at ground level in $cityDisplayName"
                )
            } else {
                AppStrings.tr(
                    "Air froid et brouillard plaqués au sol à $cityDisplayName",
                    "Cold air and fog trapped at ground level in $cityDisplayName"
                )
            },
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
                isMeruOrEsches -> if (isExpert) {
                    AppStrings.tr(
                        "Inversion thermique mesurée : air plus frais dans la vallée de l'Esches que sur le plateau",
                        "Measured thermal inversion: cooler air in the Esches valley than on the plateau"
                    )
                } else {
                    AppStrings.tr(
                        "Air plus frais dans la vallée de l'Esches que sur le plateau",
                        "Cooler air in the Esches valley than on the plateau"
                    )
                }
                hasFrost -> AppStrings.tr(
                    "Air froid piégé dans $valleyName • Risque de gelée blanche au sol",
                    "Cold air trapped in $valleyName • Risk of ground frost"
                )
                else -> if (isExpert) {
                    AppStrings.tr(
                        "Inversion thermique mesurée entre $valleyName et les hauteurs",
                        "Measured thermal inversion between $valleyName and higher ground"
                    )
                } else {
                    AppStrings.tr(
                        "Air plus frais dans $valleyName que sur les hauteurs",
                        "Cooler air in $valleyName than on higher ground"
                    )
                }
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
                if (isExpert) {
                    AppStrings.tr(
                        "Conditions favorables au refroidissement radiatif et aux brumes cette nuit à $cityDisplayName",
                        "Conditions favorable for radiative cooling and mist tonight in $cityDisplayName"
                    )
                } else {
                    AppStrings.tr(
                        "Conditions favorables à la fraîcheur au sol et aux brumes cette nuit à $cityDisplayName",
                        "Conditions favorable for ground cooling and mist tonight in $cityDisplayName"
                    )
                }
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
            if (isExpert) {
                AppStrings.tr(
                    "Brassage atmosphérique actif • Pas d'inversion thermique détectée",
                    "Active atmospheric mixing • No thermal inversion detected"
                )
            } else {
                AppStrings.tr(
                    "Air bien brassé • Température homogène au sol",
                    "Well-mixed air • Even ground temperature"
                )
            },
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
    units: WeatherUnits = WeatherUnits(),
    isExpert: Boolean = false
): VentilationAdviceData {
    // 1. Outdoor Absolute Humidity (g/m³) & Projection into a 19°C heated room
    val safeTExt = if (current.temperature.isFinite()) current.temperature else 15.0
    val tExt = safeTExt
    val rhExt = current.humidity.coerceIn(1, 100)
    // Magnus saturation vapor pressure (hPa)
    val pSatExt = 6.112 * exp((17.67 * tExt) / (tExt + 243.5))
    val vaporPressureHpa = pSatExt * (rhExt / 100.0)
    val rawAbsHumidity = (216.7 * vaporPressureHpa) / (273.15 + tExt)
    val absHumidityGm3 = if (rawAbsHumidity.isFinite()) rawAbsHumidity else 0.0

    // Saturation vapor pressure at 19.0°C indoor reference temperature (21.964 hPa)
    val pSat19C = 6.112 * exp((17.67 * 19.0) / (19.0 + 243.5))
    val rawProjectedRh = (vaporPressureHpa / pSat19C) * 100.0
    val projectedRh19C = if (rawProjectedRh.isFinite()) rawProjectedRh.roundToInt().coerceIn(15, 100) else 50
    val absFormatted = String.format(AppStrings.locale, "%.1f", absHumidityGm3)
    val tExtFmt = WeatherFormatters.formatTemperature(tExt, units.temperature, showUnitSymbol = true)
    val ref19Fmt = WeatherFormatters.formatTemperature(19.0, units.temperature, showUnitSymbol = true)

    val (verdictTitle, verdictDetail, ventColor) = when {
        tExt >= 28.0 -> Triple(
            AppStrings.tr(
                "Évitez d'aérer en journée : forte chaleur extérieure ($tExtFmt)",
                "Avoid airing out during the day: outdoor heat ($tExtFmt)"
            ),
            if (isExpert) {
                AppStrings.tr(
                    "Humidité absolue ext. : $absFormatted g/m³ (${current.humidity}% à $tExtFmt) → Gardez fenêtres et volets fermés ; aérez la nuit ou tôt le matin.",
                    "Outdoor abs. humidity: $absFormatted g/m³ (${current.humidity}% at $tExtFmt) → Keep windows and shutters closed; ventilate at night or early morning."
                )
            } else {
                AppStrings.tr(
                    "Air extérieur chaud (${current.humidity}% à $tExtFmt) → Gardez fenêtres et volets fermés ; aérez la nuit ou tôt le matin.",
                    "Hot outdoor air (${current.humidity}% at $tExtFmt) → Keep windows and shutters closed; ventilate at night or early morning."
                )
            },
            Color(0xFFF97316)
        )
        tExt >= 24.0 -> Triple(
            AppStrings.tr(
                "Aération limitée : air extérieur chaud ($tExtFmt)",
                "Limited ventilation: warm outdoor air ($tExtFmt)"
            ),
            if (isExpert) {
                AppStrings.tr(
                    "Humidité absolue ext. : $absFormatted g/m³ (${current.humidity}% à $tExtFmt) → Privilégiez l'aération matinale ou en soirée pour conserver la fraîcheur.",
                    "Outdoor abs. humidity: $absFormatted g/m³ (${current.humidity}% at $tExtFmt) → Ventilate in the morning or evening to keep indoor air cool."
                )
            } else {
                AppStrings.tr(
                    "Air extérieur doux (${current.humidity}% à $tExtFmt) → Privilégiez l'aération matinale ou en soirée pour conserver la fraîcheur.",
                    "Warm outdoor air (${current.humidity}% at $tExtFmt) → Ventilate in the morning or evening to keep indoor air cool."
                )
            },
            WeatherAmber
        )
        tExt >= 19.0 -> {
            when {
                rhExt < 35 -> Triple(
                    AppStrings.tr(
                        "Aérer 5 min (air extérieur sec : ${rhExt}%)",
                        "Air out 5 min (dry outdoor air: ${rhExt}%)"
                    ),
                    if (isExpert) {
                        AppStrings.tr(
                            "Humidité absolue ext. basse ($absFormatted g/m³ à $tExtFmt) → Renouvelez l'air brièvement pour éviter de trop assécher l'intérieur.",
                            "Low outdoor abs. humidity ($absFormatted g/m³ at $tExtFmt) → Refresh briefly to avoid over-drying indoor air."
                        )
                    } else {
                        AppStrings.tr(
                            "Air extérieur sec (${rhExt}% à $tExtFmt) → Renouvelez l'air brièvement pour éviter de trop assécher l'intérieur.",
                            "Dry outdoor air (${rhExt}% at $tExtFmt) → Refresh briefly to avoid over-drying indoor air."
                        )
                    },
                    WeatherCyan
                )
                rhExt <= 60 -> Triple(
                    AppStrings.tr(
                        "Aérer 10 min (air extérieur sain : ${rhExt}% à $tExtFmt)",
                        "Air out 10 min (healthy outdoor air: ${rhExt}% at $tExtFmt)"
                    ),
                    if (isExpert) {
                        AppStrings.tr(
                            "Humidité absolue ext. : $absFormatted g/m³ → Conditions agréables sans chauffage nécessaire.",
                            "Outdoor abs. humidity: $absFormatted g/m³ → Pleasant conditions with no heating needed."
                        )
                    } else {
                        AppStrings.tr(
                            "Air extérieur équilibré (${rhExt}% à $tExtFmt) → Conditions agréables sans chauffage nécessaire.",
                            "Balanced outdoor air (${rhExt}% at $tExtFmt) → Pleasant conditions with no heating needed."
                        )
                    },
                    Color(0xFF10B981)
                )
                else -> Triple(
                    AppStrings.tr(
                        "Air extérieur humide (${rhExt}% à $tExtFmt) : aération courte",
                        "Humid outdoor air (${rhExt}% at $tExtFmt): brief airing"
                    ),
                    if (isExpert) {
                        AppStrings.tr(
                            "Humidité absolue ext. élevée ($absFormatted g/m³) : une aération flash de 3 à 5 min suffit pour renouveler l'air.",
                            "High outdoor abs. humidity ($absFormatted g/m³): a quick 3–5 min airing refreshes indoor air."
                        )
                    } else {
                        AppStrings.tr(
                            "Air extérieur humide (${rhExt}%) : une aération rapide de 3 à 5 min suffit pour renouveler l'air.",
                            "Humid outdoor air (${rhExt}%): a quick 3–5 min airing refreshes indoor air."
                        )
                    },
                    WeatherAmber
                )
            }
        }
        projectedRh19C < 35 -> Triple(
            AppStrings.tr(
                "Aérer 5 min (air très sec ~${projectedRh19C}% une fois chauffé)",
                "Air out 5 min (very dry air ~${projectedRh19C}% when heated)"
            ),
            if (isExpert) {
                AppStrings.tr(
                    "Humidité absolue ext. basse ($absFormatted g/m³ à $tExtFmt) → Renouvelez l'air brièvement mais évitez de trop assécher l'intérieur à $ref19Fmt (< 35%).",
                    "Low outdoor abs. humidity ($absFormatted g/m³ at $tExtFmt) → Refresh briefly without over-drying indoor air at $ref19Fmt (< 35%)."
                )
            } else {
                AppStrings.tr(
                    "Air extérieur sec (${current.humidity}% à $tExtFmt) → Renouvelez l'air brièvement sans trop assécher l'intérieur à $ref19Fmt (< 35%).",
                    "Dry outdoor air (${current.humidity}% at $tExtFmt) → Refresh briefly without over-drying indoor air at $ref19Fmt (< 35%)."
                )
            },
            WeatherCyan
        )
        projectedRh19C <= 60 -> Triple(
            AppStrings.tr(
                "Aérer 10 min fera passer l'air intérieur à ~${projectedRh19C}% d'humidité (Air sain)",
                "Air out 10 min to bring indoor air to ~${projectedRh19C}% humidity (Healthy)"
            ),
            if (isExpert) {
                AppStrings.tr(
                    "Humidité absolue ext. : $absFormatted g/m³ (${current.humidity}% à $tExtFmt) → Air sec et sain une fois chauffé à $ref19Fmt.",
                    "Outdoor abs. humidity: $absFormatted g/m³ (${current.humidity}% at $tExtFmt) → Dry, healthy air once warmed to $ref19Fmt."
                )
            } else {
                AppStrings.tr(
                    "Air extérieur (${current.humidity}% à $tExtFmt) → Air sec et sain une fois réchauffé à $ref19Fmt.",
                    "Outdoor air (${current.humidity}% at $tExtFmt) → Dry, healthy air once warmed to $ref19Fmt."
                )
            },
            Color(0xFF10B981)
        )
        projectedRh19C <= 68 -> Triple(
            AppStrings.tr(
                "Aérer 5 à 10 min stabilisera l'air intérieur à ~${projectedRh19C}% d'humidité (Confortable)",
                "Air out 5–10 min to stabilize indoor air at ~${projectedRh19C}% humidity (Comfortable)"
            ),
            if (isExpert) {
                AppStrings.tr(
                    "Humidité absolue ext. : $absFormatted g/m³ → Renouvellement d'air bénéfique sans excès d'humidité à $ref19Fmt.",
                    "Outdoor abs. humidity: $absFormatted g/m³ → Beneficial air exchange without excess humidity at $ref19Fmt."
                )
            } else {
                AppStrings.tr(
                    "Air extérieur (${current.humidity}% à $tExtFmt) → Renouvellement d'air bénéfique sans excès d'humidité à $ref19Fmt.",
                    "Outdoor air (${current.humidity}% at $tExtFmt) → Beneficial air exchange without excess humidity at $ref19Fmt."
                )
            },
            WeatherCyan
        )
        else -> Triple(
            AppStrings.tr(
                "Air extérieur humide : privilégiez une aération courte (~${projectedRh19C}% à $ref19Fmt)",
                "Humid outdoor air: keep airing brief (~${projectedRh19C}% at $ref19Fmt)"
            ),
            if (isExpert) {
                AppStrings.tr(
                    "Humidité absolue ext. élevée ($absFormatted g/m³) : une aération flash de 3 à 5 min suffit pour renouveler l'air sans humidifier le logement.",
                    "High outdoor abs. humidity ($absFormatted g/m³): a quick 3–5 min airing refreshes the room without trapping moisture."
                )
            } else {
                AppStrings.tr(
                    "Air extérieur très humide (${current.humidity}%) : une aération rapide de 3 à 5 min suffit sans humidifier le logement.",
                    "Very humid outdoor air (${current.humidity}%): a quick 3–5 min airing refreshes the room without trapping moisture."
                )
            },
            WeatherAmber
        )
    }

    // 2. Alerte Fenêtres de toit & Impact sonore nocturne (pluie instantanée x rafales)
    val next8h = hourly.take(8)
    val safeCurGust = if (current.windGusts.isFinite()) current.windGusts.coerceAtLeast(0.0) else 0.0
    val safeCurWind = if (current.windSpeed.isFinite()) current.windSpeed.coerceAtLeast(0.0) else 0.0
    val safeCurPrecip = if (current.precipitation.isFinite()) current.precipitation.coerceAtLeast(0.0) else 0.0
    val maxGustNext8h = maxOf(
        safeCurGust,
        next8h.map { it.windGusts }.filter { it.isFinite() }.maxOrNull() ?: safeCurGust
    )
    val maxRainNext8h = maxOf(
        safeCurPrecip,
        next8h.map { it.precipitationAmount }.filter { it.isFinite() }.maxOrNull() ?: 0.0
    )
    val isRainingNowOrSoon = safeCurPrecip >= 0.1 || maxRainNext8h >= 0.2 || current.weatherCode in 51..82
    val maxGust8hFmt = WeatherFormatters.formatWindSpeed(maxGustNext8h, units.windSpeed)
    val curGustFmt = WeatherFormatters.formatWindSpeed(safeCurGust, units.windSpeed)
    val curWindFmt = WeatherFormatters.formatWindSpeed(safeCurWind, units.windSpeed)

    val (roofLabel, roofDetail, roofColor) = when {
        (isRainingNowOrSoon && maxGustNext8h >= 50.0) || safeCurPrecip >= 2.0 || maxRainNext8h >= 2.5 -> Triple(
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
        safeCurPrecip >= 0.35 || maxRainNext8h >= 0.5 || (isRainingNowOrSoon && maxGustNext8h >= 32.0) -> Triple(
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
    val isColdOrWet = safeTExt <= 13.5 || (safeTExt <= 15.0 && safeCurPrecip >= 0.1)
    val (thermalBadge, thermalDetail, thermalColor) = when {
        safeTExt > 15.0 -> Triple(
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
        (safeCurWind >= 25.0 || safeCurGust >= 45.0) && isColdOrWet -> Triple(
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
        safeCurWind >= 16.0 || safeCurGust >= 30.0 || safeTExt <= 7.0 -> Triple(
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
    units: WeatherUnits = WeatherUnits(),
    isExpert: Boolean = false
): ForestTrailTelemetryData {
    val soilMoist = if (current.soilMoisture0to7cm.isFinite()) current.soilMoisture0to7cm.coerceIn(0.05, 0.55) else 0.20
    val safeCurTemp = if (current.temperature.isFinite()) current.temperature else 10.0
    val soilTemp = if (current.soilTemperature0to7cm.isFinite()) current.soilTemperature0to7cm else safeCurTemp
    val safeCurPrecip = if (current.precipitation.isFinite()) current.precipitation.coerceAtLeast(0.0) else 0.0
    val soilTempFmt = WeatherFormatters.formatTemperature(soilTemp, units.temperature, showUnitSymbol = true, decimals = 1)
    val soilPct = (soilMoist * 100.0).roundToInt().coerceIn(0, 100)
    val slice24 = hourly.take(24)
    val hourlyRain24h = slice24.map { it.precipitationAmount }.filter { it.isFinite() }.sumOf { it.coerceAtLeast(0.0) }
    val todayRainSum = todayForecast?.precipitationSum?.takeIf { it.isFinite() }?.coerceAtLeast(0.0) ?: 0.0
    val rain24hSum = maxOf(hourlyRain24h, todayRainSum)

    // 1. État réel des sentiers & sous-bois (soil_moisture_0_to_7cm & soil_temperature_0_to_7cm)
    val (trailBadge, trailDetail, trailColor) = when {
        soilTemp <= 0.0 || (safeCurTemp <= 0.0 && soilTemp <= 0.6) -> Triple(
            AppStrings.tr("Croûte gelée", "Frozen crust"),
            if (isExpert) {
                AppStrings.tr(
                    "Sol gelé en surface ($soilTempFmt à 0–7 cm) : sentiers durs et glissants par endroits.",
                    "Frozen surface soil ($soilTempFmt at 0–7 cm): hard trails with slippery patches."
                )
            } else {
                AppStrings.tr(
                    "Sol gelé en surface ($soilTempFmt) : sentiers durs et glissants par endroits.",
                    "Frozen surface soil ($soilTempFmt): hard trails with slippery patches."
                )
            },
            Color(0xFF38BDF8)
        )
        soilMoist >= 0.33 || rain24hSum >= 10.0 || (safeCurPrecip >= 1.0 && soilMoist >= 0.27) -> Triple(
            AppStrings.tr("Sols saturés / Boueux", "Saturated / Muddy"),
            if (isExpert) {
                AppStrings.tr(
                    "Humidité volumétrique élevée (${String.format(AppStrings.locale, "%.2f", soilMoist)} m³/m³ • cumul ${String.format(AppStrings.locale, "%.1f", rain24hSum)} mm) : chemins forestiers gorgés d'eau.",
                    "High soil moisture (${String.format(AppStrings.locale, "%.2f", soilMoist)} m³/m³ • total ${String.format(AppStrings.locale, "%.1f", rain24hSum)} mm): waterlogged forest trails."
                )
            } else {
                AppStrings.tr(
                    "Sol très humide ($soilPct% • pluie ${String.format(AppStrings.locale, "%.1f", rain24hSum)} mm) : chemins forestiers gorgés d'eau.",
                    "Very wet ground ($soilPct% • rain ${String.format(AppStrings.locale, "%.1f", rain24hSum)} mm): waterlogged forest trails."
                )
            },
            Color(0xFFF97316)
        )
        soilMoist >= 0.21 || rain24hSum >= 1.5 || current.humidity >= 84 -> Triple(
            AppStrings.tr("Terre souple (humide en surface)", "Soft ground (damp surface)"),
            if (isExpert) {
                AppStrings.tr(
                    "Humidité du sol à 0–7 cm : ${String.format(AppStrings.locale, "%.2f", soilMoist)} m³/m³ ($soilTempFmt) • Bonne accroche en sous-bois.",
                    "Soil moisture 0–7 cm: ${String.format(AppStrings.locale, "%.2f", soilMoist)} m³/m³ ($soilTempFmt) • Good grip under trees."
                )
            } else {
                AppStrings.tr(
                    "Humidité du sol : $soilPct% ($soilTempFmt) • Bonne accroche en sous-bois.",
                    "Ground moisture: $soilPct% ($soilTempFmt) • Good grip under trees."
                )
            },
            WeatherAmber
        )
        else -> Triple(
            AppStrings.tr("Sol sec & porteur", "Dry & firm"),
            if (isExpert) {
                AppStrings.tr(
                    "Humidité du sol à 0–7 cm : ${String.format(AppStrings.locale, "%.2f", soilMoist)} m³/m³ ($soilTempFmt) • Sentiers fermes et praticables.",
                    "Soil moisture 0–7 cm: ${String.format(AppStrings.locale, "%.2f", soilMoist)} m³/m³ ($soilTempFmt) • Firm, dry trails."
                )
            } else {
                AppStrings.tr(
                    "Humidité du sol : $soilPct% ($soilTempFmt) • Sentiers fermes et praticables.",
                    "Ground moisture: $soilPct% ($soilTempFmt) • Firm, dry trails."
                )
            },
            Color(0xFF10B981)
        )
    }

    // 2. Détecteur du créneau « Accalmie après la pluie » (priorité heures de jour contiguës dans les 24h)
    val hadOrWillHaveRain = rain24hSum >= 0.2 || safeCurPrecip > 0.0 || slice24.any { it.precipitationProbability >= 35 }
    val requireDaytime = slice24.any { it.isDay }
    val walkCandidateHours = if (requireDaytime) slice24.filter { it.isDay } else slice24
    var strictCalmRun = mutableListOf<HourlyForecast>()
    var bestStrictRun = emptyList<HourlyForecast>()

    // Iterate over contiguous slice24 so today's evening never merges across darkness with tomorrow morning
    for (h in slice24) {
        val isZeroRain = h.precipitationAmount.isFinite() && h.precipitationAmount == 0.0 && h.precipitationProbability <= 10
        val isLightWind = h.windSpeed.isFinite() && h.windSpeed < 15.0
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
        val minW = bestStrictRun.map { it.windSpeed }.filter { it.isFinite() }.minOrNull() ?: 0.0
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
        val bestFallback = walkCandidateHours
            .filter { it.precipitationAmount.isFinite() && it.windSpeed.isFinite() }
            .minByOrNull { it.precipitationProbability * 1.5 + it.windSpeed }
        if (bestFallback != null && bestFallback.precipitationAmount == 0.0 && bestFallback.windSpeed <= 20.0) {
            val hStart = WeatherFormatters.formatLocalizedHour(bestFallback.hourLabel)
            val hNum = bestFallback.hourLabel.substringBefore("h").substringBefore(":").toIntOrNull() ?: 14
            val hEnd = String.format(AppStrings.locale, hourFmt, (hNum + 1) % 24)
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
    val safePastGust = if (current.past12hMaxGusts.isFinite()) current.past12hMaxGusts else 0.0
    val safeCurGust = if (current.windGusts.isFinite()) current.windGusts else 0.0
    val pastPeakGust = maxOf(safePastGust, safeCurGust).roundToInt()
    val rawFutureGust = slice24.take(12).map { it.windGusts }.filter { it.isFinite() }.maxOrNull() ?: safeCurGust
    val futurePeakGust = if (rawFutureGust.isFinite()) rawFutureGust.roundToInt() else 0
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

