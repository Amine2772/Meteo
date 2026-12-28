package fr.meteomeru.app.data.model

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import fr.meteomeru.app.util.AppStrings

enum class WeatherSource(
    val id: String,
    val displayName: String,
    val shortName: String,
    val description: String,
    val resolution: String
) {
    AROME_HD(
        id = "meteofrance",
        displayName = "AROME HD (Météo-France)",
        shortName = "AROME HD",
        description = "Modèle à maille fine de Météo-France (AROME 0–48h, ARPEGE J+2–J+3) relayé par Multi-Sources Open-Meteo au-delà de J+3, référence pour la France métropolitaine",
        resolution = "1.3 km"
    ),
    BEST_MATCH(
        id = "best_match",
        displayName = "Sélection Auto Multi-Sources (Open-Meteo)",
        shortName = "Multi-Sources",
        description = "Sélection automatique Open-Meteo combinant le modèle numérique le plus adapté selon la zone géographique et l'échéance",
        resolution = "Multi-modèle"
    ),
    ECMWF(
        id = "ecmwf_ifs025",
        displayName = "IFS 0.25° (ECMWF)",
        shortName = "ECMWF",
        description = "Modèle mondial de référence du Centre Européen (ECMWF IFS Open Data 0,25° ≈ 25 km via Open-Meteo) pour les tendances à 7 jours",
        resolution = "25 km"
    );

    fun localizedDisplayName(): String = when (this) {
        AROME_HD -> "AROME HD (Météo-France)"
        BEST_MATCH -> AppStrings.tr("Sélection Auto Multi-Sources (Open-Meteo)", "Best Match Multi-Source (Open-Meteo)")
        ECMWF -> "IFS 0.25° (ECMWF)"
    }

    fun localizedShortName(): String = when (this) {
        AROME_HD -> "AROME HD"
        BEST_MATCH -> AppStrings.tr("Multi-Sources", "Best Match")
        ECMWF -> "ECMWF"
    }

    fun localizedDescription(): String = when (this) {
        AROME_HD -> AppStrings.tr(description, "High-resolution Météo-France model (AROME 0–48h, ARPEGE Days 2–3) with Open-Meteo Best Match beyond Day 3, reference for metropolitan France")
        BEST_MATCH -> AppStrings.tr(description, "Open-Meteo automatic blend selecting the highest-precision numerical weather model for each region and lead time")
        ECMWF -> AppStrings.tr(description, "Global flagship model from ECMWF (IFS Open Data 0.25° ≈ 25 km via Open-Meteo) for 7-day trends")
    }

    fun localizedResolution(): String = when (this) {
        AROME_HD -> AppStrings.tr("1,3 km", "1.3 km")
        BEST_MATCH -> AppStrings.tr("Multi-modèle", "Multi-model")
        ECMWF -> "25 km"
    }
}

enum class VigilanceLevel(val label: String, val color: Color, val hexCode: String) {
    VERT("Verte (Normale)", Color(0xFF22C55E), "#22C55E"),
    JAUNE("Jaune (Soyez attentif)", Color(0xFFEAB308), "#EAB308"),
    ORANGE("Orange (Soyez très vigilant)", Color(0xFFF97316), "#F97316"),
    ROUGE("Rouge (Vigilance absolue)", Color(0xFFEF4444), "#EF4444");

    fun localizedLabel(): String = when (this) {
        VERT -> AppStrings.tr("Verte (Normale)", "Green (Normal)")
        JAUNE -> AppStrings.tr("Jaune (Soyez attentif)", "Yellow (Be aware)")
        ORANGE -> AppStrings.tr("Orange (Soyez très vigilant)", "Orange (Be prepared)")
        ROUGE -> AppStrings.tr("Rouge (Vigilance absolue)", "Red (Take action)")
    }

    fun localizedShortColor(): String = when (this) {
        VERT -> AppStrings.tr("Verte", "Green")
        JAUNE -> AppStrings.tr("Jaune", "Yellow")
        ORANGE -> AppStrings.tr("Orange", "Orange")
        ROUGE -> AppStrings.tr("Rouge", "Red")
    }

    fun localizedShortTitle(): String = when (this) {
        VERT -> AppStrings.tr("Vigilance Verte", "Green Alert")
        JAUNE -> AppStrings.tr("Vigilance Jaune", "Yellow Alert")
        ORANGE -> AppStrings.tr("Vigilance Orange", "Orange Alert")
        ROUGE -> AppStrings.tr("Vigilance Rouge", "Red Alert")
    }
}

@Immutable
data class WeatherAlert(
    val id: String,
    val level: VigilanceLevel,
    val phenomenon: String,
    val description: String,
    val timeSpan: String,
    val recommendations: List<String>,
    val eventName: String? = null,
    val sourceLabel: String = "Météo-France Vigilance",
    val metricBadge: String? = null,
    val windGustKmh: Double? = null,
    val tempMinC: Double? = null,
    val tempMaxC: Double? = null,
    val pressureHpa: Double? = null,
    val thresholdKind: String? = null,
    val peakTimeLabel: String? = null,
    val areaLabel: String? = null
) {
    /**
     * Dynamically formats the alert metric badge using the active [units] when structured
     * metric values are present (physical threshold alerts), falling back to [metricBadge]
     * for official CAP bulletins.
     */
    fun localizedMetricBadge(units: fr.meteomeru.app.util.WeatherUnits): String {
        val fmtGust = { kmh: Double ->
            fr.meteomeru.app.ui.util.WeatherFormatters.formatWindSpeed(kmh, units.windSpeed)
        }
        val fmtTemp = { tempC: Double ->
            fr.meteomeru.app.ui.util.WeatherFormatters.formatTemperature(tempC, units.temperature, showUnitSymbol = true)
        }
        return when (thresholdKind) {
            THRESHOLD_WIND_RED, THRESHOLD_WIND_ORANGE, THRESHOLD_WIND_YELLOW -> {
                val gust = windGustKmh ?: return metricBadge.orEmpty()
                val formatted = fmtGust(gust)
                AppStrings.tr("Rafales $formatted", "Gusts $formatted")
            }
            THRESHOLD_SNOW_ICE, THRESHOLD_COLD -> {
                val minT = tempMinC ?: return metricBadge.orEmpty()
                "Min ${fmtTemp(minT)}"
            }
            THRESHOLD_HEAT -> {
                val maxT = tempMaxC ?: return metricBadge.orEmpty()
                "Max ${fmtTemp(maxT)}"
            }
            else -> metricBadge.orEmpty()
        }
    }

    /**
     * Dynamically formats the alert description using the active [units] when structured
     * metric values are present (physical threshold alerts), falling back to [description]
     * for official CAP bulletins.
     */
    fun localizedDescription(units: fr.meteomeru.app.util.WeatherUnits): String {
        val fmtGust = { kmh: Double ->
            fr.meteomeru.app.ui.util.WeatherFormatters.formatWindSpeed(kmh, units.windSpeed)
        }
        val fmtTemp = { tempC: Double ->
            fr.meteomeru.app.ui.util.WeatherFormatters.formatTemperature(tempC, units.temperature, showUnitSymbol = true)
        }
        val fmtPressure = { hpa: Double ->
            fr.meteomeru.app.ui.util.WeatherFormatters.formatPressure(hpa, units.pressure)
        }
        val area = areaLabel?.takeIf { it.isNotBlank() } ?: return description
        val timeClause = peakTimeLabel?.takeIf { it.isNotBlank() }
        return when (thresholdKind) {
            THRESHOLD_WIND_RED -> {
                val gust = windGustKmh ?: return description
                val pressure = pressureHpa ?: return description
                val tag = eventName ?: AppStrings.tr("Tempête majeure", "Major storm")
                val whenStr = timeClause ?: AppStrings.tr("dans les prochaines 24h", "over the next 24h")
                if (AppStrings.isEn) {
                    "Extreme storm threshold ($tag): very violent gusts reaching ${fmtGust(gust)} expected $whenStr in $area (pressure ${fmtPressure(pressure)})."
                } else {
                    "Seuil tempête extrême ($tag) : rafales très violentes atteignant ${fmtGust(gust)} prévues $whenStr sur $area (pression ${fmtPressure(pressure)})."
                }
            }
            THRESHOLD_WIND_ORANGE -> {
                val gust = windGustKmh ?: return description
                val tag = eventName ?: AppStrings.tr("Fort coup de vent", "Strong gale")
                val whenStr = timeClause ?: AppStrings.tr("dans les prochaines 24h", "over the next 24h")
                if (AppStrings.isEn) {
                    "Strong wind warning ($tag): heavy gusts up to ${fmtGust(gust)} expected $whenStr in $area."
                } else {
                    "Alerte vent fort ($tag) : fortes rafales jusqu'à ${fmtGust(gust)} prévues $whenStr sur le secteur $area."
                }
            }
            THRESHOLD_WIND_YELLOW -> {
                val gust = windGustKmh ?: return description
                val whenStr = timeClause ?: AppStrings.tr("dans les prochaines 24h", "over the next 24h")
                if (AppStrings.isEn) {
                    val prefix = if (!eventName.isNullOrBlank()) "$eventName: s" else "S"
                    "${prefix}trong gusts reaching ${fmtGust(gust)} expected $whenStr in $area. Watch for falling branches and wind-sensitive objects."
                } else {
                    val prefix = if (!eventName.isNullOrBlank()) "$eventName : r" else "R"
                    "${prefix}afales soutenues atteignant ${fmtGust(gust)} prévues $whenStr sur $area. Attention aux chutes de branches et aux objets sensibles au vent."
                }
            }
            THRESHOLD_STORM_SEVERE -> {
                val gust = windGustKmh ?: return description
                val fromStr = timeClause ?: AppStrings.tr("en cours", "ongoing")
                if (AppStrings.isEn) {
                    "Significant thunderstorm activity expected in $area from $fromStr with strong convective gusts (up to ${fmtGust(gust)}) and hail risk."
                } else {
                    "Activité orageuse marquée prévue sur $area dès $fromStr avec fortes rafales sous grains (jusqu'à ${fmtGust(gust)}) et risque de grêle."
                }
            }
            THRESHOLD_STORM_MODERATE -> {
                val gust = windGustKmh ?: return description
                val fromStr = timeClause ?: AppStrings.tr("en cours", "ongoing")
                if (AppStrings.isEn) {
                    "Thunderstorm activity expected in $area (from $fromStr) with locally heavy showers, lightning, and squalls (${fmtGust(gust)})."
                } else {
                    "Activité orageuse prévue sur $area (dès $fromStr) avec averses localement intenses, activité électrique et bourrasques (${fmtGust(gust)})."
                }
            }
            THRESHOLD_SNOW_ICE -> {
                val minT = tempMinC ?: return description
                val fromStr = timeClause ?: AppStrings.tr("en cours", "ongoing")
                if (AppStrings.isEn) {
                    "Slippery winter road conditions in $area from $fromStr (low ${fmtTemp(minT)}). Risk of black ice or snow accumulation on secondary roads."
                } else {
                    "Conditions hivernales glissantes sur $area dès $fromStr (minimale ${fmtTemp(minT)}). Risque de verglas ou de tenue neigeuse sur le réseau routier secondaire."
                }
            }
            THRESHOLD_HEAT -> {
                val maxT = tempMaxC ?: return description
                val minT = tempMinC ?: return description
                if (AppStrings.isEn) {
                    "Extreme heat in $area with highs reaching ${fmtTemp(maxT)} (overnight low ${fmtTemp(minT)})."
                } else {
                    "Forte chaleur sur $area avec des maximales atteignant ${fmtTemp(maxT)} (minimale nocturne ${fmtTemp(minT)})."
                }
            }
            THRESHOLD_COLD -> {
                val minT = tempMinC ?: return description
                if (AppStrings.isEn) {
                    "Bitter cold in $area with low temperatures dropping to ${fmtTemp(minT)}."
                } else {
                    "Froid vif sur $area avec une température minimale descendant à ${fmtTemp(minT)}."
                }
            }
            else -> description
        }
    }

    companion object {
        const val THRESHOLD_WIND_RED = "wind_red"
        const val THRESHOLD_WIND_ORANGE = "wind_orange"
        const val THRESHOLD_WIND_YELLOW = "wind_yellow"
        const val THRESHOLD_STORM_SEVERE = "storm_severe"
        const val THRESHOLD_STORM_MODERATE = "storm_moderate"
        const val THRESHOLD_SNOW_ICE = "snow_ice"
        const val THRESHOLD_HEAT = "heat"
        const val THRESHOLD_COLD = "cold"
    }
}

@Immutable
data class AirQuality(
    val eaqi: Int,
    val levelName: String,
    val badgeColor: Color,
    val advice: String,
    val pm25: Double,
    val pm10: Double,
    val no2: Double,
    val o3: Double,
    val so2: Double,
    val uvIndex: Double,
    val alderPollen: Double? = null,
    val birchPollen: Double? = null,
    val grassPollen: Double? = null,
    val mugwortPollen: Double? = null,
    val olivePollen: Double? = null,
    val ragweedPollen: Double? = null,
    val isAvailable: Boolean = true,
    val isUvAvailable: Boolean = true
) {
    fun localizedLevelName(): String {
        if (!isAvailable) return AppStrings.tr("Indisponible", "Unavailable")
        val safeEaqi = eaqi.coerceAtLeast(0)
        return when {
            safeEaqi <= 20 -> AppStrings.tr("Bonne", "Good")
            safeEaqi <= 40 -> AppStrings.tr("Moyenne", "Fair")
            safeEaqi <= 60 -> AppStrings.tr("Dégradée", "Moderate")
            safeEaqi <= 80 -> AppStrings.tr("Mauvaise", "Poor")
            safeEaqi <= 100 -> AppStrings.tr("Très mauvaise", "Very poor")
            else -> AppStrings.tr("Extrêmement mauvaise", "Extremely poor")
        }
    }

    fun localizedAdvice(): String {
        if (!isAvailable) {
            return AppStrings.tr(
                "Mesures qualité de l'air momentanément indisponibles (Copernicus CAMS via Open-Meteo).",
                "Air quality measurements temporarily unavailable (Copernicus CAMS via Open-Meteo)."
            )
        }
        val safeEaqi = eaqi.coerceAtLeast(0)
        return when {
            safeEaqi <= 20 -> AppStrings.tr(
                "Qualité de l'air idéale pour toutes vos activités extérieures.",
                "Ideal air quality for all outdoor activities."
            )
            safeEaqi <= 40 -> AppStrings.tr(
                "Air convenable. Aucune restriction particulière pour la population générale.",
                "Acceptable air quality. No restrictions for the general public."
            )
            safeEaqi <= 60 -> AppStrings.tr(
                "Les personnes sensibles aux voies respiratoires peuvent ressentir une légère gêne.",
                "Sensitive individuals may experience mild respiratory discomfort."
            )
            safeEaqi <= 80 -> AppStrings.tr(
                "Évitez les efforts physiques intenses prolongés en extérieur.",
                "Avoid prolonged intense outdoor physical exertion."
            )
            safeEaqi <= 100 -> AppStrings.tr(
                "Alerte pollution active. Privilégiez les activités calmes en intérieur.",
                "Pollution alert active. Prefer calm indoor activities."
            )
            else -> AppStrings.tr(
                "Épisode de pollution sévère. Évitez tout effort physique en extérieur.",
                "Severe pollution episode. Avoid all outdoor physical exertion."
            )
        }
    }

    /**
     * Returns a WCAG-readable badge tint tailored for Dark or Light surfaces
     * (avoids low-contrast bright yellow text over white Light-Mode cards/dialogs).
     */
    fun readableBadgeColor(isDark: Boolean): Color = if (isDark) {
        badgeColor
    } else if (!isAvailable) {
        Color(0xFF64748B)
    } else {
        when {
            eaqi <= 20 -> Color(0xFF059669)
            eaqi <= 40 -> Color(0xFF1D4ED8)
            eaqi <= 60 -> Color(0xFFB45309)
            eaqi <= 80 -> Color(0xFFC2410C)
            else -> Color(0xFFDC2626)
        }
    }

    companion object {
        fun unavailable(): AirQuality = AirQuality(
            eaqi = 0,
            levelName = AppStrings.tr("Indisponible", "Unavailable"),
            badgeColor = Color(0xFF94A3B8),
            advice = AppStrings.tr(
                "Mesures qualité de l'air momentanément indisponibles (Copernicus CAMS via Open-Meteo).",
                "Air quality measurements temporarily unavailable (Copernicus CAMS via Open-Meteo)."
            ),
            pm25 = 0.0,
            pm10 = 0.0,
            no2 = 0.0,
            o3 = 0.0,
            so2 = 0.0,
            uvIndex = 0.0,
            isAvailable = false,
            isUvAvailable = false
        )

        /**
         * Official European Environment Agency (EEA) European Air Quality Index (EAQI) bands:
         * 0–20: Good (Bonne), 21–40: Fair (Moyenne), 41–60: Moderate (Dégradée),
         * 61–80: Poor (Mauvaise), 81–100: Very poor (Très mauvaise), >100: Extremely poor.
         */
        fun fromEaqi(
            eaqi: Int,
            pm25: Double = 0.0,
            pm10: Double = 0.0,
            no2: Double = 0.0,
            o3: Double = 0.0,
            so2: Double = 0.0,
            uv: Double = 0.0,
            alderPollen: Double? = null,
            birchPollen: Double? = null,
            grassPollen: Double? = null,
            mugwortPollen: Double? = null,
            olivePollen: Double? = null,
            ragweedPollen: Double? = null,
            isAvailable: Boolean = true,
            isUvAvailable: Boolean = true
        ): AirQuality {
            val safeEaqi = eaqi.coerceAtLeast(0)
            val (name, color, advice) = when {
                safeEaqi <= 20 -> Triple(
                    AppStrings.tr("Bonne", "Good"),
                    Color(0xFF10B981),
                    AppStrings.tr(
                        "Qualité de l'air idéale pour toutes vos activités extérieures.",
                        "Ideal air quality for all outdoor activities."
                    )
                )
                safeEaqi <= 40 -> Triple(
                    AppStrings.tr("Moyenne", "Fair"),
                    Color(0xFF3B82F6),
                    AppStrings.tr(
                        "Air convenable. Aucune restriction particulière pour la population générale.",
                        "Acceptable air quality. No restrictions for the general public."
                    )
                )
                safeEaqi <= 60 -> Triple(
                    AppStrings.tr("Dégradée", "Moderate"),
                    Color(0xFFEAB308),
                    AppStrings.tr(
                        "Les personnes sensibles aux voies respiratoires peuvent ressentir une légère gêne.",
                        "Sensitive individuals may experience mild respiratory discomfort."
                    )
                )
                safeEaqi <= 80 -> Triple(
                    AppStrings.tr("Mauvaise", "Poor"),
                    Color(0xFFF97316),
                    AppStrings.tr(
                        "Évitez les efforts physiques intenses prolongés en extérieur.",
                        "Avoid prolonged intense outdoor physical exertion."
                    )
                )
                safeEaqi <= 100 -> Triple(
                    AppStrings.tr("Très mauvaise", "Very poor"),
                    Color(0xFFEF4444),
                    AppStrings.tr(
                        "Alerte pollution active. Privilégiez les activités calmes en intérieur.",
                        "Pollution alert active. Prefer calm indoor activities."
                    )
                )
                else -> Triple(
                    AppStrings.tr("Extrêmement mauvaise", "Extremely poor"),
                    Color(0xFF991B1B),
                    AppStrings.tr(
                        "Épisode de pollution sévère. Évitez tout effort physique en extérieur.",
                        "Severe pollution episode. Avoid all outdoor physical exertion."
                    )
                )
            }
            return AirQuality(
                eaqi = safeEaqi,
                levelName = name,
                badgeColor = color,
                advice = advice,
                pm25 = pm25,
                pm10 = pm10,
                no2 = no2,
                o3 = o3,
                so2 = so2,
                uvIndex = uv,
                alderPollen = alderPollen,
                birchPollen = birchPollen,
                grassPollen = grassPollen,
                mugwortPollen = mugwortPollen,
                olivePollen = olivePollen,
                ragweedPollen = ragweedPollen,
                isAvailable = isAvailable,
                isUvAvailable = isUvAvailable
            )
        }
    }
}

@Immutable
data class CurrentConditions(
    val temperature: Double,
    val apparentTemperature: Double,
    val humidity: Int,
    val windSpeed: Double,
    val windGusts: Double,
    val windDirection: Int,
    val precipitation: Double,
    val weatherCode: Int,
    val surfacePressure: Double,
    val isDay: Boolean,
    val timeFormatted: String,
    val dewPoint: Double = 10.0,
    val visibilityMeters: Double = 10000.0,
    val soilTemperature0to7cm: Double = (temperature - 1.2),
    val soilMoisture0to7cm: Double = 0.26,
    val past12hMaxGusts: Double = windGusts,
    val valleyElevationMeters: Int = 100,
    val plateauElevationMeters: Int = 200,
    val plateauTemperature: Double = temperature,
    val plateauVisibilityMeters: Double = 10000.0,
    val hasLivePlateauProbe: Boolean = false,
    val isSoilTelemetryEstimated: Boolean = false,
    val isVisibilityAvailable: Boolean = true,
    val isWindDirectionAvailable: Boolean = true,
    val stationElevationM: Int = valleyElevationMeters,
    val stationSurfacePressureHpa: Double = surfacePressure
)

@Immutable
data class SpaceWeatherInfo(
    val kpIndex: Double = 0.0,
    val kpMax24h: Double = 0.0,
    val solarWindSpeedKms: Int = 0,
    val geomagStatus: String = AppStrings.tr("Indisponible", "Unavailable"),
    val auroraBortle4Alert: Boolean = false,
    val sourceLabel: String = "NOAA SWPC",
    val isLiveData: Boolean = false,
    val observedTimeUtc: String? = null
) {
    fun localizedGeomagStatus(): String {
        if (!isLiveData) return AppStrings.tr("Indisponible", "Unavailable")
        return fr.meteomeru.app.data.api.NoaaSpaceWeatherService.formatGeomagStatus(kpIndex)
    }

    companion object {
        fun unavailable(): SpaceWeatherInfo = SpaceWeatherInfo(
            kpIndex = 0.0,
            kpMax24h = 0.0,
            solarWindSpeedKms = 0,
            geomagStatus = AppStrings.tr("Indisponible", "Unavailable"),
            auroraBortle4Alert = false,
            sourceLabel = AppStrings.tr("NOAA SWPC (hors-ligne)", "NOAA SWPC (offline)"),
            isLiveData = false,
            observedTimeUtc = null
        )
    }
}

@Immutable
data class ClimateArchiveSummary(
    val dayMonthLabel: String,
    val recordHighTemp: Double,
    val recordHighYear: Int,
    val recordLowTemp: Double,
    val recordLowYear: Int,
    val monthName: String,
    val monthRainAccumulatedMm: Double,
    val monthRainNormalMm: Double,
    val monthSunshineAccumulatedHours: Double,
    val monthSunshineNormalHours: Double,
    val hasLocalNormals: Boolean = true,
    val hasHistoricalRecords: Boolean = false,
    val normalsSourceLabel: String = "Météo-France 1991-2020",
    val observedHighDateLabel: String? = null,
    val observedLowDateLabel: String? = null,
    val observedDaysCount: Int = 0,
    val daysInMonth: Int = 30,
    val monthIndex: Int = -1,
    val observedRainDaysCount: Int = observedDaysCount,
    val observedSunDaysCount: Int = observedDaysCount
) {
    fun localizedMonthName(): String {
        val idx = monthIndex
        if (idx !in 0..11) return monthName
        return if (fr.meteomeru.app.util.AppStrings.isEn) {
            EN_MONTH_NAMES[idx]
        } else {
            FR_MONTH_NAMES[idx]
        }
    }

    fun localizedNormalsSourceLabel(isExpert: Boolean = false): String {
        val raw = normalsSourceLabel
        val isEn = fr.meteomeru.app.util.AppStrings.isEn
        return when {
            raw.contains("(Paris)") -> if (isEn) {
                "ERA5 & Météo-France 1991-2020 Normals (Paris)"
            } else {
                "ERA5 & Normales Météo-France 1991-2020 (Paris)"
            }
            raw.contains("(Oise)") -> if (isEn) {
                "ERA5 & Météo-France 1991-2020 Normals (Oise)"
            } else {
                "ERA5 & Normales Météo-France 1991-2020 (Oise)"
            }
            raw.contains("Référence ERA5 locale") ||
                raw.contains("Local ERA5 reference") ||
                raw.contains("Normales climatiques locales") ||
                raw.contains("Local climate normals") -> {
                val year = raw.substringAfter("(", "").substringBefore(")", "")
                if (isExpert) {
                    if (year.isNotEmpty()) {
                        if (isEn) "Local ERA5 reference ($year)" else "Référence ERA5 locale ($year)"
                    } else {
                        if (isEn) "Local ERA5 reference" else "Référence ERA5 locale"
                    }
                } else {
                    if (year.isNotEmpty()) {
                        if (isEn) "Local climate normals ($year)" else "Normales climatiques locales ($year)"
                    } else {
                        if (isEn) "Local climate normals" else "Normales climatiques locales"
                    }
                }
            }
            else -> raw
        }
    }

    companion object {
        private val FR_MONTH_NAMES = arrayOf(
            "janvier", "février", "mars", "avril", "mai", "juin",
            "juillet", "août", "septembre", "octobre", "novembre", "décembre"
        )
        private val EN_MONTH_NAMES = arrayOf(
            "January", "February", "March", "April", "May", "June",
            "July", "August", "September", "October", "November", "December"
        )
    }
}

@Immutable
data class HourlyForecast(
    val timeFormatted: String,
    val hourLabel: String,
    val temperature: Double,
    val precipitationProbability: Int,
    val precipitationAmount: Double,
    val weatherCode: Int,
    val windSpeed: Double,
    val windGusts: Double,
    val humidity: Int,
    val isDay: Boolean,
    val surfacePressure: Double = 1015.0,
    val cloudCoverPercent: Int? = null,
    val cloudCoverLowPercent: Int? = null,
    val cloudCoverMidPercent: Int? = null,
    val cloudCoverHighPercent: Int? = null,
    val dewPoint: Double? = null,
    val visibilityMeters: Double? = null,
    val windDirection: Int? = null
)

@Immutable
data class MinutelyRainSlot(
    val timeIso: String,
    val label: String,
    val minutesFromNow: Int,
    val precipitationMm: Double
) {
    fun localizedLabel(index: Int = if (minutesFromNow == 0) 0 else 1): String {
        if (index == 0 || minutesFromNow == 0) return AppStrings.tr("Maint.", "Now")
        return when {
            minutesFromNow < 60 -> "+${minutesFromNow}m"
            minutesFromNow % 60 == 0 -> "+${minutesFromNow / 60}h"
            AppStrings.isEn -> "+${minutesFromNow / 60}h ${minutesFromNow % 60}m"
            else -> "+${minutesFromNow / 60}h${minutesFromNow % 60}"
        }
    }
}

@Immutable
data class ModelComparisonEntry(
    val source: WeatherSource,
    val currentTemp: Double,
    val todayMinTemp: Double,
    val todayMaxTemp: Double,
    val todayPrecipMm: Double,
    val todayPrecipProb: Int,
    val todayWindGustsMax: Double,
    val weatherCode: Int,
    val isDay: Boolean,
    val hasPopData: Boolean = true
)

@Immutable
data class HourlyModelEnvelopePoint(
    val hourLabel: String,
    val minTemp: Double,
    val maxTemp: Double,
    val meanTemp: Double,
    val minPrecipMm: Double,
    val maxPrecipMm: Double,
    val minPrecipProb: Int,
    val maxPrecipProb: Int
)

@Immutable
data class ModelHourlyCurve(
    val source: WeatherSource,
    val temps24h: List<Double>,
    val precipMm24h: List<Double>,
    val precipProb24h: List<Int>
)

@Immutable
data class ModelConsensusSummary(
    val cityId: String,
    val entries: List<ModelComparisonEntry>,
    val consensusScore: Int,
    val consensusLabel: String,
    val tempSpreadC: Double,
    val rainSpreadMm: Double,
    val probSpreadPercent: Int? = null,
    val hourlyEnvelope: List<HourlyModelEnvelopePoint> = emptyList(),
    val modelHourlyCurves: List<ModelHourlyCurve> = emptyList()
) {
    fun localizedConsensusLabel(): String = when {
        entries.size < 2 -> AppStrings.tr("Modèle unique", "Single model")
        consensusScore >= 82 -> AppStrings.tr("Consensus élevé", "High consensus")
        consensusScore >= 62 -> AppStrings.tr("Consensus modéré", "Moderate consensus")
        else -> AppStrings.tr("Modèles divergents", "Models diverge")
    }

    fun localizedConfidenceHeadline(isExpert: Boolean = false): String {
        if (entries.size < 2) {
            return AppStrings.tr("Modèle unique", "Single model")
        }
        val isEn = AppStrings.isEn
        val locale = AppStrings.locale
        val tempImpact = (tempSpreadC * 9.0).coerceAtMost(45.0)
        val rainImpact = (rainSpreadMm * 3.5 + (probSpreadPercent ?: 0) * 0.25).coerceAtMost(45.0)
        val rainDominant = rainImpact > tempImpact && (rainSpreadMm >= 0.5 || (probSpreadPercent ?: 0) >= 15)

        val tempFmt = String.format(locale, "%.1f", tempSpreadC)
        val rainFmt = String.format(locale, "%.1f", rainSpreadMm)
        val tempExpertMetric = if (isEn) "±$tempFmt°C" else "±$tempFmt °C"
        val rainExpertMetric = if (rainSpreadMm >= 0.1 || probSpreadPercent == null) {
            "±$rainFmt mm"
        } else {
            if (isEn) "±$probSpreadPercent%" else "±$probSpreadPercent %"
        }

        return when {
            consensusScore >= 82 -> {
                val base = if (isEn) {
                    "Confidence $consensusScore% — models agree"
                } else {
                    "Fiabilité $consensusScore % — modèles unanimes"
                }
                if (isExpert) "$base ($tempExpertMetric • ±$rainFmt mm)" else base
            }
            consensusScore >= 62 -> {
                if (rainDominant) {
                    val base = if (isEn) {
                        "Confidence $consensusScore% — slight rain spread"
                    } else {
                        "Fiabilité $consensusScore % — léger écart sur la pluie"
                    }
                    if (isExpert) "$base ($rainExpertMetric)" else base
                } else {
                    val base = if (isEn) {
                        "Confidence $consensusScore% — slight temperature spread"
                    } else {
                        "Fiabilité $consensusScore % — léger écart sur la température"
                    }
                    if (isExpert) "$base ($tempExpertMetric)" else base
                }
            }
            else -> {
                if (rainDominant) {
                    val base = if (isEn) {
                        "Uncertain ($consensusScore%) — strong rain divergence"
                    } else {
                        "Incertain ($consensusScore %) — forte divergence sur la pluie"
                    }
                    if (isExpert) "$base ($rainExpertMetric)" else base
                } else {
                    val base = if (isEn) {
                        "Uncertain ($consensusScore%) — strong temperature divergence"
                    } else {
                        "Incertain ($consensusScore %) — forte divergence sur la température"
                    }
                    if (isExpert) "$base ($tempExpertMetric)" else base
                }
            }
        }
    }

    companion object {
        /**
         * Computes a meteorological consensus index (0..100%) from temperature max spread
         * and precipitation accumulation agreement across available weather models.
         */
        fun compute(cityId: String, reports: Map<WeatherSource, MeruWeatherReport>): ModelConsensusSummary {
            val orderedSources = listOf(WeatherSource.AROME_HD, WeatherSource.BEST_MATCH, WeatherSource.ECMWF)
            val byEffectiveSource = linkedMapOf<WeatherSource, MeruWeatherReport>()
            for (src in orderedSources) {
                val rep = reports[src] ?: continue
                byEffectiveSource.putIfAbsent(rep.activeSource, rep)
            }
            val entries = orderedSources.mapNotNull { src ->
                val rep = byEffectiveSource[src] ?: return@mapNotNull null
                val today = rep.daily.firstOrNull()
                ModelComparisonEntry(
                    source = rep.activeSource,
                    currentTemp = rep.current.temperature,
                    todayMinTemp = today?.tempMin ?: rep.current.temperature,
                    todayMaxTemp = today?.tempMax ?: rep.current.temperature,
                    todayPrecipMm = today?.precipitationSum ?: rep.current.precipitation,
                    todayPrecipProb = today?.precipitationProbability ?: 0,
                    todayWindGustsMax = today?.windGustsMax ?: rep.current.windGusts,
                    weatherCode = rep.current.weatherCode,
                    isDay = rep.current.isDay,
                    hasPopData = today != null && (rep.activeSource != WeatherSource.ECMWF || today.precipitationProbability > 0)
                )
            }
            if (entries.size < 2) {
                return ModelConsensusSummary(
                    cityId = cityId,
                    entries = entries,
                    consensusScore = 100,
                    consensusLabel = fr.meteomeru.app.util.AppStrings.tr("Modèle unique", "Single model"),
                    tempSpreadC = 0.0,
                    rainSpreadMm = 0.0,
                    probSpreadPercent = null,
                    hourlyEnvelope = emptyList(),
                    modelHourlyCurves = emptyList()
                )
            }
            val maxTemps = entries.map { it.todayMaxTemp }.filter { it.isFinite() }
            val tempSpread = if (maxTemps.size >= 2) {
                ((maxTemps.maxOrNull() ?: 0.0) - (maxTemps.minOrNull() ?: 0.0)).coerceAtLeast(0.0)
            } else {
                0.0
            }
            val rains = entries.map { it.todayPrecipMm }.filter { it.isFinite() }
            val rainSpread = if (rains.size >= 2) {
                ((rains.maxOrNull() ?: 0.0) - (rains.minOrNull() ?: 0.0)).coerceAtLeast(0.0)
            } else {
                0.0
            }
            val popEntries = entries.filter { it.hasPopData }
            val probSpread: Int? = if (popEntries.size >= 2) {
                val probs = popEntries.map { it.todayPrecipProb }
                (probs.maxOrNull() ?: 0) - (probs.minOrNull() ?: 0)
            } else {
                null
            }

            val tempPenalty = (tempSpread * 9.0).coerceAtMost(45.0)
            val rainPenalty = (rainSpread * 3.5 + (probSpread ?: 0) * 0.25).coerceAtMost(45.0)
            val score = (100.0 - tempPenalty - rainPenalty).toInt().coerceIn(20, 100)
            val label = when {
                score >= 82 -> fr.meteomeru.app.util.AppStrings.tr("Consensus élevé", "High consensus")
                score >= 62 -> fr.meteomeru.app.util.AppStrings.tr("Consensus modéré", "Moderate consensus")
                else -> fr.meteomeru.app.util.AppStrings.tr("Modèles divergents", "Models diverge")
            }

            val hourlyByModel = orderedSources.mapNotNull { src ->
                val rep = byEffectiveSource[src] ?: return@mapNotNull null
                val h25 = rep.hourly.take(25)
                if (h25.isEmpty()) null else rep.activeSource to h25
            }
            val alignedHourlyByModel: List<Pair<WeatherSource, List<HourlyForecast>>> = if (hourlyByModel.size >= 2) {
                val keySets = hourlyByModel.map { (_, hours) ->
                    val keys = hours.map { it.timeFormatted.take(13) }
                    if (keys.all { it.length == 13 && it[10] == 'T' } && keys.toSet().size == keys.size) {
                        keys.toSet()
                    } else {
                        null
                    }
                }
                if (keySets.all { it != null }) {
                    val commonKeys = keySets.filterNotNull().reduce { acc, s -> acc intersect s }
                    val orderedCommonKeys = hourlyByModel.first().second
                        .map { it.timeFormatted.take(13) }
                        .filter { it in commonKeys }
                        .take(25)
                    if (orderedCommonKeys.isNotEmpty()) {
                        hourlyByModel.map { (source, hours) ->
                            val byKey = hours.associateBy { it.timeFormatted.take(13) }
                            source to orderedCommonKeys.mapNotNull { byKey[it] }
                        }
                    } else {
                        val fallbackCount = hourlyByModel.minOf { it.second.size }.coerceAtMost(25)
                        hourlyByModel.map { (source, hours) -> source to hours.take(fallbackCount) }
                    }
                } else {
                    val fallbackCount = hourlyByModel.minOf { it.second.size }.coerceAtMost(25)
                    hourlyByModel.map { (source, hours) -> source to hours.take(fallbackCount) }
                }
            } else {
                emptyList()
            }
            val alignedCount = if (alignedHourlyByModel.size >= 2) {
                alignedHourlyByModel.minOf { it.second.size }.coerceAtMost(25)
            } else {
                0
            }
            val modelHourlyCurves = if (alignedCount > 0) {
                alignedHourlyByModel.map { (source, hours) ->
                    val slice = hours.take(alignedCount)
                    ModelHourlyCurve(
                        source = source,
                        temps24h = slice.map { if (it.temperature.isFinite()) it.temperature else 0.0 },
                        precipMm24h = slice.map {
                            if (it.precipitationAmount.isFinite()) it.precipitationAmount.coerceAtLeast(0.0) else 0.0
                        },
                        precipProb24h = slice.map { it.precipitationProbability.coerceIn(0, 100) }
                    )
                }
            } else {
                emptyList()
            }
            val hourlyEnvelope = if (alignedCount > 0 && modelHourlyCurves.size >= 2) {
                val referenceHours = alignedHourlyByModel.first().second
                List(alignedCount) { idx ->
                    var minT = Double.POSITIVE_INFINITY
                    var maxT = Double.NEGATIVE_INFINITY
                    var sumT = 0.0
                    var minMm = Double.POSITIVE_INFINITY
                    var maxMm = Double.NEGATIVE_INFINITY
                    var minProb = Int.MAX_VALUE
                    var maxProb = Int.MIN_VALUE
                    for (curve in modelHourlyCurves) {
                        val t = curve.temps24h[idx]
                        if (t < minT) minT = t
                        if (t > maxT) maxT = t
                        sumT += t
                        val mm = curve.precipMm24h[idx]
                        if (mm < minMm) minMm = mm
                        if (mm > maxMm) maxMm = mm
                        val p = curve.precipProb24h[idx]
                        if (p < minProb) minProb = p
                        if (p > maxProb) maxProb = p
                    }
                    HourlyModelEnvelopePoint(
                        hourLabel = referenceHours[idx].hourLabel,
                        minTemp = minT,
                        maxTemp = maxT,
                        meanTemp = sumT / modelHourlyCurves.size,
                        minPrecipMm = minMm,
                        maxPrecipMm = maxMm,
                        minPrecipProb = minProb,
                        maxPrecipProb = maxProb
                    )
                }
            } else {
                emptyList()
            }

            return ModelConsensusSummary(
                cityId = cityId,
                entries = entries,
                consensusScore = score,
                consensusLabel = label,
                tempSpreadC = kotlin.math.round(tempSpread * 10.0) / 10.0,
                rainSpreadMm = kotlin.math.round(rainSpread * 10.0) / 10.0,
                probSpreadPercent = probSpread,
                hourlyEnvelope = hourlyEnvelope,
                modelHourlyCurves = modelHourlyCurves
            )
        }
    }
}

@Immutable
data class DailyForecast(
    val dateLabel: String,
    val dayOfWeek: String,
    val tempMax: Double,
    val tempMin: Double,
    val precipitationProbability: Int,
    val precipitationSum: Double,
    val windSpeedMax: Double,
    val windGustsMax: Double,
    val weatherCode: Int,
    val sunrise: String,
    val sunset: String,
    val uvIndexMax: Double,
    val morningCode: Int = weatherCode,
    val afternoonCode: Int = weatherCode,
    val eveningCode: Int = weatherCode,
    val morningTemp: Double = (tempMin * 0.7 + tempMax * 0.3),
    val afternoonTemp: Double = tempMax,
    val eveningTemp: Double = (tempMin * 0.45 + tempMax * 0.55),
    val reliabilityPercent: Int = 92,
    val modelName: String = "AROME HD / ARPEGE",
    val hourlyBreakdown: List<HourlyForecast> = emptyList(),
    val isUvMaxAvailable: Boolean = true,
    val hasRealSubDaySlots: Boolean = true
)

@Immutable
data class MeruWeatherReport(
    val cityName: String = "Méru",
    val postalCode: String = "60110",
    val department: String = "Oise (60)",
    val region: String = "Hauts-de-France",
    val latitude: Double = 49.2372,
    val longitude: Double = 2.1350,
    val elevationMeters: Int = 90,
    val activeSource: WeatherSource = WeatherSource.AROME_HD,
    val lastUpdated: String,
    val current: CurrentConditions,
    val hourly: List<HourlyForecast>,
    val daily: List<DailyForecast>,
    val airQuality: AirQuality,
    val alerts: List<WeatherAlert>,
    val generalVigilance: VigilanceLevel,
    val isFromCache: Boolean = false,
    val cacheTimestamp: Long? = null,
    val spaceWeather: SpaceWeatherInfo = SpaceWeatherInfo(),
    val climateArchive: ClimateArchiveSummary? = null,
    val timezoneId: String = "Europe/Paris",
    val minutely15Rain: List<MinutelyRainSlot> = emptyList(),
    val officialVigilance: VigilanceLevel = generalVigilance
)
