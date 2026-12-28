package fr.meteomeru.app.ui.components.astro

import androidx.compose.ui.graphics.Color
import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.data.model.CurrentConditions
import fr.meteomeru.app.data.model.HourlyForecast
import fr.meteomeru.app.ui.components.BortleProfile
import fr.meteomeru.app.ui.components.BortleSource
import fr.meteomeru.app.ui.components.HourlyNightWindowScore
import fr.meteomeru.app.ui.components.MilkyWayForecast
import fr.meteomeru.app.ui.components.NightCloudBreakdown
import fr.meteomeru.app.ui.components.ObservationStatus
import fr.meteomeru.app.ui.theme.WeatherAmber
import fr.meteomeru.app.util.AppStrings
import java.util.Calendar
import java.util.TimeZone
import kotlin.math.round
import kotlin.math.roundToInt

/**
 * Pure scoring and deep-sky target evaluation helpers extracted from NightSkyAstronomyEngine.
 */
internal object NightSkyWindowScorer {

    fun computeCloudBreakdown(
        upcomingNightHours: List<HourlyForecast>,
        current: CurrentConditions
    ): Pair<NightCloudBreakdown, Int> {
        val cloudSamples = upcomingNightHours.mapNotNull { it.cloudCoverPercent }
        val lowSamples = upcomingNightHours.mapNotNull { it.cloudCoverLowPercent }
        val midSamples = upcomingNightHours.mapNotNull { it.cloudCoverMidPercent }
        val highSamples = upcomingNightHours.mapNotNull { it.cloudCoverHighPercent }

        val avgTotal = cloudSamples.takeIf { it.isNotEmpty() }?.average()?.roundToInt()?.coerceIn(0, 100)
        val avgLow = lowSamples.takeIf { it.isNotEmpty() }?.average()?.roundToInt()?.coerceIn(0, 100)
        val avgMid = midSamples.takeIf { it.isNotEmpty() }?.average()?.roundToInt()?.coerceIn(0, 100)
        val avgHigh = highSamples.takeIf { it.isNotEmpty() }?.average()?.roundToInt()?.coerceIn(0, 100)
        val effectiveOpacity = if (upcomingNightHours.isNotEmpty()) {
            upcomingNightHours.map { NightSkyPhysicsCalculator.effectiveSlotOpacity(it) }.average().roundToInt().coerceIn(0, 100)
        } else {
            when (current.weatherCode) {
                0 -> 5; 1 -> 20; 2 -> 50; 3 -> 85; else -> 95
            }
        }
        val minSlotOpacity = if (upcomingNightHours.isNotEmpty()) {
            upcomingNightHours.minOf { NightSkyPhysicsCalculator.effectiveSlotOpacity(it) }
        } else effectiveOpacity

        val isThinHighCirrusOnly = (avgHigh ?: 0) >= 35 && (avgLow ?: 0) <= 15 && (avgMid ?: 0) <= 20
        val cloudPlainSummary = when {
            avgTotal == null -> when {
                effectiveOpacity <= 20 -> AppStrings.tr("Ciel dégagé prévu cette nuit", "Clear sky expected tonight")
                effectiveOpacity <= 50 -> AppStrings.tr("Éclaircies et passages nuageux", "Partly cloudy with clear spells")
                else -> AppStrings.tr("Ciel couvert prévu cette nuit", "Overcast sky expected tonight")
            }
            avgTotal <= 12 -> AppStrings.tr("Ciel très dégagé (~$avgTotal% de nuages)", "Very clear sky (~$avgTotal% clouds)")
            isThinHighCirrusOnly -> AppStrings.tr(
                "Voile d'altitude (~$avgTotal% • étoiles brillantes visibles)",
                "Thin high veil (~$avgTotal% • bright stars visible)"
            )
            avgTotal <= 35 -> AppStrings.tr("Ciel peu nuageux (~$avgTotal% en moyenne)", "Mostly clear (~$avgTotal% avg)")
            avgTotal <= 65 -> AppStrings.tr("Ciel partagé (~$avgTotal% • éclaircies possibles)", "Partly cloudy (~$avgTotal% • clear breaks possible)")
            else -> AppStrings.tr("Ciel très couvert (~$avgTotal% de nuages)", "Heavy cloud cover (~$avgTotal% clouds)")
        }
        val layersDetail = if (avgLow != null && avgMid != null && avgHigh != null) {
            AppStrings.tr(
                "Nuages bas $avgLow% • moyens $avgMid% • hauts $avgHigh%",
                "Low clouds $avgLow% • mid $avgMid% • high $avgHigh%"
            )
        } else null

        val breakdown = NightCloudBreakdown(
            avgTotalPct = avgTotal,
            avgLowPct = avgLow,
            avgMidPct = avgMid,
            avgHighPct = avgHigh,
            effectiveOpacityPct = effectiveOpacity,
            plainSummary = cloudPlainSummary,
            layersDetail = layersDetail
        )
        return breakdown to minSlotOpacity
    }

    fun computeStargazingScore(
        effectiveOpacity: Int,
        moonIlluminationPct: Int,
        moonUpSteps: Int,
        totalSteps: Int,
        isDewRisk: Boolean,
        nightDewMargin: Double,
        nightVisKm: Double?,
        bortlePenalty: Double,
        isMidnightSunTonight: Boolean,
        hasAstroNight: Boolean
    ): Double {
        var score = when {
            effectiveOpacity <= 10 -> 9.6
            effectiveOpacity <= 25 -> 8.5
            effectiveOpacity <= 45 -> 6.4
            effectiveOpacity <= 65 -> 4.0
            else -> 1.8
        }
        // Only penalize Moon if Moon is actually up for a major portion of astronomical night!
        val moonUpRatio = (moonUpSteps.toDouble() / (totalSteps + 1).toDouble()).coerceIn(0.0, 1.0)
        val effectiveMoonGlare = moonIlluminationPct * moonUpRatio
        score -= when {
            effectiveMoonGlare <= 12.0 -> 0.0
            effectiveMoonGlare <= 35.0 -> 0.4
            effectiveMoonGlare <= 65.0 -> 1.1
            else -> 1.8
        }
        if (isDewRisk) score -= 0.7 else if (nightDewMargin >= 4.0) score += 0.3
        if (nightVisKm != null) {
            if (nightVisKm >= 15.0) score += 0.3 else if (nightVisKm < 5.0) score -= 1.4
        }
        score -= bortlePenalty
        return if (isMidnightSunTonight) {
            0.0
        } else {
            val capped = if (!hasAstroNight) score.coerceAtMost(4.5) else score
            (round(capped * 10.0) / 10.0).coerceIn(1.0, 9.9)
        }
    }

    fun buildPrimeNightWindowScores(
        city: CityLocation,
        tz: TimeZone,
        nightStartMs: Long,
        nightEndMs: Long,
        moonIlluminationPct: Int,
        hourSlotByHourOfDay: Map<Int, HourlyForecast>,
        hourSlotByEpochHour: Map<Long, HourlyForecast> = emptyMap()
    ): Pair<List<HourlyNightWindowScore>, String> {
        // Step forward by real UTC hours (+3_600_000L) across [nightStartMs..nightEndMs]
        // so winter dark hours (18h-20h), 25h fall-back DST nights, and 24h polar nights are preserved.
        val startHourUtcMs = ((nightStartMs + 1_800_000L) / 3_600_000L) * 3_600_000L
        val endHourUtcMs = (nightEndMs / 3_600_000L) * 3_600_000L
        val candidateSlotMs = ArrayList<Long>()
        var cursorMs = startHourUtcMs
        while (cursorMs <= endHourUtcMs && candidateSlotMs.size < 25) {
            candidateSlotMs.add(cursorMs)
            cursorMs += 3_600_000L
        }
        if (candidateSlotMs.isEmpty()) {
            val baseHourMs = (nightStartMs / 3_600_000L) * 3_600_000L
            for (offset in 0 until 9) {
                candidateSlotMs.add(baseHourMs + offset * 3_600_000L)
            }
        }
        val useEpochLookup = hourSlotByEpochHour.keys.any { eh ->
            val ms = eh * 3_600_000L
            ms in (nightStartMs - 3_600_000L)..(nightEndMs + 3_600_000L)
        }
        val slotCal = Calendar.getInstance(tz)
        val tempScores = ArrayList<HourlyNightWindowScore>(candidateSlotMs.size)
        for (slotMs in candidateSlotMs) {
            slotCal.timeInMillis = slotMs
            val h = slotCal.get(Calendar.HOUR_OF_DAY)
            val sunAlt = NightSkyPhysicsCalculator.computeSunAltitudeDeg(city.latitude, city.longitude, slotMs)
            val (moonAlt, _) = NightSkyPhysicsCalculator.computeMoonHorizontal(city.latitude, city.longitude, slotMs)
            val isMoonUp = moonAlt > 0.0 && moonIlluminationPct > 12

            val epochHour = Math.floorDiv(slotMs, 3_600_000L)
            val slot = if (useEpochLookup) hourSlotByEpochHour[epochHour] else hourSlotByHourOfDay[h]
            val hLabel = if (AppStrings.isEn) {
                String.format(AppStrings.locale, "%02d:00", h)
            } else {
                String.format(AppStrings.locale, "%02dh", h)
            }
            if (slot == null) {
                tempScores.add(
                    HourlyNightWindowScore(
                        hourLabel = hLabel,
                        hourOfDay = h,
                        score = 0.0,
                        cloudLowPct = null,
                        cloudMidPct = null,
                        cloudHighPct = null,
                        effectiveCloudPct = 0,
                        isMoonUp = isMoonUp,
                        dewSpreadC = null,
                        isDewRisk = false,
                        isBestHour = false,
                        hasForecastData = false
                    )
                )
                continue
            }
            val effectiveCloud = NightSkyPhysicsCalculator.effectiveSlotOpacity(slot)
            val low = slot.cloudCoverLowPercent
            val mid = slot.cloudCoverMidPercent
            val high = slot.cloudCoverHighPercent
            val dewSpread = run {
                val td = slot.dewPoint ?: NightSkyPhysicsCalculator.magnusDewPointC(slot.temperature, slot.humidity)
                (slot.temperature - td).coerceAtLeast(0.0)
            }
            val isDewRisk = (dewSpread <= 2.5 || slot.humidity >= 85)
            val isPrecip = (slot.precipitationProbability >= 35 || slot.precipitationAmount >= 0.1)

            var s = when {
                effectiveCloud <= 10 -> 9.6
                effectiveCloud <= 25 -> 8.3
                effectiveCloud <= 45 -> 6.1
                effectiveCloud <= 65 -> 3.8
                else -> 1.5
            }
            if (low != null && low >= 50) s -= 1.0
            if (mid != null && mid >= 60) s -= 0.6
            if (high != null && high >= 60 && (low ?: 0) < 20) s -= 0.3
            if (isPrecip) s -= 2.0
            if (isMoonUp) {
                s -= when {
                    moonIlluminationPct >= 75 -> 1.8
                    moonIlluminationPct >= 45 -> 1.1
                    else -> 0.5
                }
            }
            if (isDewRisk) s -= 0.9 else if (dewSpread >= 4.0) s += 0.2
            when {
                sunAlt > 0.0 -> s = minOf(s, 1.0) // Full daylight: impossible to stargaze
                sunAlt > -6.0 -> s = minOf(s, 2.5) // Civil twilight: only brightest stars/planets
                sunAlt > -12.0 -> s -= 2.2 // Nautical twilight
                sunAlt > -18.0 -> s -= 0.7 // Astronomical twilight
            }

            val clamped = (round(s.coerceIn(0.5, 9.9) * 10.0) / 10.0)
            tempScores.add(
                HourlyNightWindowScore(
                    hourLabel = hLabel,
                    hourOfDay = h,
                    score = clamped,
                    cloudLowPct = low,
                    cloudMidPct = mid,
                    cloudHighPct = high,
                    effectiveCloudPct = effectiveCloud,
                    isMoonUp = isMoonUp,
                    dewSpreadC = dewSpread,
                    isDewRisk = isDewRisk,
                    isBestHour = false,
                    hasForecastData = true
                )
            )
        }

        val bestScore = tempScores.filter { it.hasForecastData }.maxOfOrNull { it.score } ?: 0.0
        val finalList = tempScores.map { item ->
            item.copy(isBestHour = item.hasForecastData && bestScore >= 4.0 && item.score >= bestScore - 0.25)
        }
        val bestItems = finalList.filter { it.isBestHour }
        val summary = when {
            bestItems.isEmpty() -> {
                val firstLbl = finalList.firstOrNull()?.hourLabel ?: if (AppStrings.isEn) "21:00" else "21h"
                val lastLbl = finalList.lastOrNull()?.hourLabel ?: if (AppStrings.isEn) "05:00" else "05h"
                AppStrings.tr(
                    "Aucune fenêtre favorable entre $firstLbl et $lastLbl (nuages ou buée).",
                    "No favorable window between $firstLbl and $lastLbl (clouds or dew)."
                )
            }
            bestItems.size == 1 -> {
                val only = bestItems.first()
                val scoreFmt = String.format(AppStrings.locale, "%.1f", only.score)
                val dewNote = if (only.isDewRisk) AppStrings.tr(" • risque de buée", " • dew risk") else ""
                AppStrings.tr(
                    "Pic d'observation vers ${only.hourLabel} ($scoreFmt/10)$dewNote",
                    "Best viewing around ${only.hourLabel} ($scoreFmt/10)$dewNote"
                )
            }
            else -> {
                val first = bestItems.first()
                val last = bestItems.last()
                val scoreFmt = String.format(AppStrings.locale, "%.1f", bestScore)
                val anyDew = bestItems.any { it.isDewRisk }
                val dewNote = if (anyDew) AppStrings.tr(" • buée possible", " • possible dew") else ""
                AppStrings.tr(
                    "Meilleur créneau : ${first.hourLabel} – ${last.hourLabel} (jusqu'à $scoreFmt/10)$dewNote",
                    "Best window: ${first.hourLabel} – ${last.hourLabel} (up to $scoreFmt/10)$dewNote"
                )
            }
        }
        return finalList to summary
    }

    fun evaluateMilkyWay(
        minOpacity: Int,
        avgOpacity: Int,
        bortle: BortleProfile,
        hasAstroNight: Boolean,
        isMidnightSun: Boolean = false,
        darkMoonlessMinutes: Int,
        moonIllum: Int,
        isCoreSeasonTonight: Boolean,
        coreMaxAltDeg: Int,
        coreWindowLabel: String?,
        coreDirection: String?,
        archMaxAltDeg: Int,
        latitude: Double = 49.2372,
        cityName: String,
        isExpert: Boolean = false
    ): MilkyWayForecast {
        val red = Color(0xFFEF4444)
        val amber = WeatherAmber
        val cyan = Color(0xFF06B6D4)
        val green = Color(0xFF10B981)
        val defaultCoreDir = if (latitude >= -29.0) AppStrings.tr("Sud", "South") else AppStrings.tr("Nord", "North")
        val offCoreBandDesc = if (latitude >= 0.0) {
            AppStrings.tr("Cassiopée → Orion", "Cassiopeia → Orion")
        } else {
            AppStrings.tr("Carène → Croix du Sud → Grand Chien", "Carina → Southern Cross → Canis Major")
        }

        if (isMidnightSun) {
            return MilkyWayForecast(
                status = ObservationStatus.UNAVAILABLE,
                badge = AppStrings.tr("Jour polaire", "Polar day"),
                headline = AppStrings.tr("Soleil de minuit continu", "Continuous midnight sun"),
                detail = AppStrings.tr(
                    "Le Soleil reste au-dessus de l'horizon toute la nuit à cette latitude.",
                    "The Sun stays above the horizon all night at this latitude."
                ),
                isCoreSeasonTonight = isCoreSeasonTonight,
                coreMaxAltitudeDeg = coreMaxAltDeg,
                coreWindowLabel = coreWindowLabel,
                coreDirection = coreDirection,
                color = amber
            )
        }

        // Gate 1: Clouds
        if (minOpacity > 45 || avgOpacity > 65) {
            return MilkyWayForecast(
                status = ObservationStatus.UNAVAILABLE,
                badge = AppStrings.tr("Non (nuages)", "No (clouds)"),
                headline = AppStrings.tr("Voie lactée masquée par les nuages", "Milky Way blocked by clouds"),
                detail = if (isExpert) {
                    AppStrings.tr(
                        "La nébulosité nocturne (~$avgOpacity%) bloque la faible lueur galactique.",
                        "Nighttime cloud cover (~$avgOpacity%) blocks the faint galactic glow."
                    )
                } else {
                    AppStrings.tr(
                        "Les nuages cette nuit (~$avgOpacity%) bloquent la faible lueur galactique.",
                        "Tonight's clouds (~$avgOpacity%) block the faint galactic glow."
                    )
                },
                isCoreSeasonTonight = isCoreSeasonTonight,
                coreMaxAltitudeDeg = coreMaxAltDeg,
                coreWindowLabel = coreWindowLabel,
                coreDirection = coreDirection,
                color = red
            )
        }

        // Gate 2: Severe urban light pollution (Bortle 7–9)
        if (bortle.bortleClass >= 7) {
            return MilkyWayForecast(
                status = ObservationStatus.UNAVAILABLE,
                badge = AppStrings.tr("Non (ville)", "No (city glow)"),
                headline = if (isExpert) {
                    AppStrings.tr(
                        "Invisible à l'œil nu à $cityName (Bortle ${bortle.bortleClass})",
                        "Invisible naked-eye in $cityName (Bortle ${bortle.bortleClass})"
                    )
                } else {
                    AppStrings.tr(
                        "Invisible à l'œil nu à $cityName (ciel urbain)",
                        "Invisible naked-eye in $cityName (urban sky)"
                    )
                },
                detail = if (isExpert) {
                    AppStrings.tr(
                        "Le halo lumineux urbain efface complètement la Voie lactée. Il faut rejoindre un site rural sombre (Bortle ≤ 4).",
                        "Urban light pollution completely washes out the Milky Way. Travel to a dark rural site (Bortle ≤ 4)."
                    )
                } else {
                    AppStrings.tr(
                        "Le halo lumineux urbain efface complètement la Voie lactée. Il faut rejoindre un site rural sombre loin des villes.",
                        "Urban light pollution completely washes out the Milky Way. Travel to a dark rural site far from city lights."
                    )
                },
                isCoreSeasonTonight = isCoreSeasonTonight,
                coreMaxAltitudeDeg = coreMaxAltDeg,
                coreWindowLabel = coreWindowLabel,
                coreDirection = coreDirection,
                color = red
            )
        }

        // Gate 3: No astronomical dark or bright Moon up all night
        if (!hasAstroNight) {
            return MilkyWayForecast(
                status = ObservationStatus.UNAVAILABLE,
                badge = AppStrings.tr("Non (été)", "No (summer)"),
                headline = AppStrings.tr("Ciel trop clair (pas de vraie nuit noire)", "Sky too bright (no true darkness)"),
                detail = AppStrings.tr(
                    "Le Soleil ne descend pas sous -18° cette nuit à cette latitude : le fond de ciel reste bleuté.",
                    "The Sun stays above -18° tonight at this latitude, leaving a twilight glow."
                ),
                isCoreSeasonTonight = isCoreSeasonTonight,
                coreMaxAltitudeDeg = coreMaxAltDeg,
                coreWindowLabel = coreWindowLabel,
                coreDirection = coreDirection,
                color = amber
            )
        }
        if ((darkMoonlessMinutes < 30 && moonIllum >= 45) || (darkMoonlessMinutes < 60 && moonIllum >= 70)) {
            return MilkyWayForecast(
                status = ObservationStatus.UNAVAILABLE,
                badge = AppStrings.tr("Non (Lune)", "No (Moon)"),
                headline = AppStrings.tr("Effacée par la clarté de la Lune ($moonIllum%)", "Washed out by moonlight ($moonIllum%)"),
                detail = AppStrings.tr(
                    "La Lune reste levée durant toute la nuit astronomique et blanchit le fond du ciel.",
                    "The Moon remains up through astronomical night and brightens the sky background."
                ),
                isCoreSeasonTonight = isCoreSeasonTonight,
                coreMaxAltitudeDeg = coreMaxAltDeg,
                coreWindowLabel = coreWindowLabel,
                coreDirection = coreDirection,
                color = amber
            )
        }

        // Gate 4: Bortle 6 (bright suburbs)
        if (bortle.bortleClass == 6) {
            return MilkyWayForecast(
                status = ObservationStatus.FAINT_OR_PARTIAL,
                badge = AppStrings.tr("Très faible", "Very faint"),
                headline = if (isExpert) {
                    AppStrings.tr("Quasi invisible à l'œil nu (Bortle 6)", "Barely visible naked-eye (Bortle 6)")
                } else {
                    AppStrings.tr("Quasi invisible à l'œil nu (banlieue éclairée)", "Barely visible naked-eye (bright suburbs)")
                },
                detail = if (isCoreSeasonTonight && coreWindowLabel != null) {
                    val resolvedDir = coreDirection ?: defaultCoreDir
                    AppStrings.tr(
                        "Le cœur galactique passe ${NightSkyPhysicsCalculator.frAtDirection(resolvedDir)} ($coreWindowLabel), accessible surtout en photo pose longue hors lampadaires.",
                        "The galactic core crosses the $resolvedDir ($coreWindowLabel), best captured with long-exposure photography away from streetlights."
                    )
                } else if (isExpert) {
                    AppStrings.tr(
                        "En cette saison le cœur galactique est caché ; sous Bortle 6 seule l'astrophoto pose longue révèle l'arche ($offCoreBandDesc).",
                        "The galactic core is below the horizon this season; under Bortle 6 only long-exposure photos reveal the arch ($offCoreBandDesc)."
                    )
                } else {
                    AppStrings.tr(
                        "En cette saison le cœur galactique est caché ; sous un ciel de banlieue éclairée seule la photo pose longue révèle l'arche ($offCoreBandDesc).",
                        "The galactic core is below the horizon this season; under bright suburban skies only long-exposure photos reveal the arch ($offCoreBandDesc)."
                    )
                },
                isCoreSeasonTonight = isCoreSeasonTonight,
                coreMaxAltitudeDeg = coreMaxAltDeg,
                coreWindowLabel = coreWindowLabel,
                coreDirection = coreDirection,
                color = amber
            )
        }

        // Gate 5: Unmapped / Pending vs Bortle 5 (peri-urban like Méru) vs Bortle 1–4 (dark rural)
        if (bortle.bortleClass == 0) {
            return MilkyWayForecast(
                status = ObservationStatus.FAINT_OR_PARTIAL,
                badge = if (bortle.source == BortleSource.PENDING) AppStrings.tr("Analyse…", "Loading…") else AppStrings.tr("Selon lumières", "Light-dep."),
                headline = if (bortle.source == BortleSource.PENDING) {
                    AppStrings.tr("Analyse de la pollution lumineuse en cours", "Analyzing local light pollution")
                } else {
                    AppStrings.tr("Voie lactée incertaine (carte lumineuse indisponible)", "Uncertain Milky Way (atlas unavailable)")
                },
                detail = if (isCoreSeasonTonight && coreWindowLabel != null) {
                    val resolvedDir = coreDirection ?: defaultCoreDir
                    AppStrings.tr(
                        "Le cœur galactique culmine ${NightSkyPhysicsCalculator.frTowardDirection(resolvedDir)} ($coreWindowLabel, max ${coreMaxAltDeg}°), mais visibilité non vérifiable sans données satellite locales.",
                        "The galactic core peaks toward the $resolvedDir ($coreWindowLabel, max ${coreMaxAltDeg}°), but visibility cannot be verified without local satellite data."
                    )
                } else {
                    AppStrings.tr(
                        "La bande galactique ($offCoreBandDesc) culmine vers ${archMaxAltDeg}° cette nuit, mais la pollution lumineuse locale n'est pas encore mesurée.",
                        "The galactic band ($offCoreBandDesc) reaches ${archMaxAltDeg}° tonight, but local light pollution is not yet measured."
                    )
                },
                isCoreSeasonTonight = isCoreSeasonTonight,
                coreMaxAltitudeDeg = coreMaxAltDeg,
                coreWindowLabel = coreWindowLabel,
                coreDirection = coreDirection,
                color = if (bortle.source == BortleSource.PENDING) Color(0xFF94A3B8) else cyan
            )
        }
        return if (isCoreSeasonTonight) {
            if (bortle.bortleClass == 5) {
                MilkyWayForecast(
                    status = ObservationStatus.FAINT_OR_PARTIAL,
                    badge = AppStrings.tr("Faible au zénith", "Faint overhead"),
                    headline = if (isExpert) {
                        AppStrings.tr("Visible faiblement au zénith (Bortle 5)", "Faintly visible overhead (Bortle 5)")
                    } else {
                        AppStrings.tr("Visible faiblement au zénith (ciel périurbain)", "Faintly visible overhead (suburban sky)")
                    },
                    detail = buildString {
                        val resolvedDir = coreDirection ?: defaultCoreDir
                        append(AppStrings.tr("Cœur galactique ${NightSkyPhysicsCalculator.frAtDirection(resolvedDir)} ", "Galactic core to the $resolvedDir "))
                        if (coreWindowLabel != null) append("($coreWindowLabel, max ${coreMaxAltDeg}°) ")
                        append(AppStrings.tr(
                            "mais atténué par le halo urbain : bien plus net en campagne à 15 min.",
                            "but muted by suburban glow: much clearer 15 min outside town."
                        ))
                    },
                    isCoreSeasonTonight = true,
                    coreMaxAltitudeDeg = coreMaxAltDeg,
                    coreWindowLabel = coreWindowLabel,
                    coreDirection = coreDirection,
                    color = cyan
                )
            } else {
                MilkyWayForecast(
                    status = ObservationStatus.IDEAL,
                    badge = AppStrings.tr("Visible !", "Visible!"),
                    headline = AppStrings.tr("Voie lactée & Cœur galactique visibles", "Milky Way & Galactic Core visible"),
                    detail = buildString {
                        val resolvedDir = coreDirection ?: defaultCoreDir
                        append(AppStrings.tr("Regardez ${NightSkyPhysicsCalculator.frTowardDirection(resolvedDir)}", "Look toward the $resolvedDir"))
                        if (coreWindowLabel != null) append(AppStrings.tr(" entre $coreWindowLabel", " between $coreWindowLabel"))
                        append(AppStrings.tr(" (hauteur max ${coreMaxAltDeg}°, ciel noir sans Lune).", " (max altitude ${coreMaxAltDeg}°, dark moonless sky)."))
                    },
                    isCoreSeasonTonight = true,
                    coreMaxAltitudeDeg = coreMaxAltDeg,
                    coreWindowLabel = coreWindowLabel,
                    coreDirection = coreDirection,
                    color = green
                )
            }
        } else {
            // Winter / non-core season: Galactic Core is below the horizon during astronomical night!
            if (bortle.bortleClass == 5) {
                MilkyWayForecast(
                    status = ObservationStatus.FAINT_OR_PARTIAL,
                    badge = AppStrings.tr("Très discrète", "Very faint"),
                    headline = AppStrings.tr("Arche galactique très pâle (cœur caché)", "Very faint galactic arch (core hidden)"),
                    detail = if (isExpert) {
                        AppStrings.tr(
                            "À cette période le cœur (Sagittaire) reste bas ou sous l'horizon ; sous Bortle 5 l'arche ($offCoreBandDesc) reste à peine perceptible à l'œil nu.",
                            "This season the galactic core (Sagittarius) stays low or below the horizon; under Bortle 5 the arch ($offCoreBandDesc) is barely perceptible naked-eye."
                        )
                    } else {
                        AppStrings.tr(
                            "À cette période le cœur (Sagittaire) reste bas ou sous l'horizon ; sous un ciel périurbain l'arche ($offCoreBandDesc) reste à peine perceptible à l'œil nu.",
                            "This season the galactic core (Sagittarius) stays low or below the horizon; under a suburban sky the arch ($offCoreBandDesc) is barely perceptible naked-eye."
                        )
                    },
                    isCoreSeasonTonight = false,
                    coreMaxAltitudeDeg = coreMaxAltDeg,
                    coreWindowLabel = null,
                    coreDirection = null,
                    color = amber
                )
            } else {
                MilkyWayForecast(
                    status = ObservationStatus.GOOD,
                    badge = AppStrings.tr("Arche visible", "Arch visible"),
                    headline = AppStrings.tr("Arche de la Voie lactée visible au zénith", "Milky Way arch visible overhead"),
                    detail = AppStrings.tr(
                        "Le cœur du Sagittaire reste hors de vue cette saison, mais l'arche ($offCoreBandDesc, max ${archMaxAltDeg}°) traverse le ciel noir sans Lune.",
                        "The Sagittarius core is hidden this season, but the arch ($offCoreBandDesc, max ${archMaxAltDeg}°) spans the dark moonless sky."
                    ),
                    isCoreSeasonTonight = false,
                    coreMaxAltitudeDeg = coreMaxAltDeg,
                    coreWindowLabel = null,
                    coreDirection = null,
                    color = cyan
                )
            }
        }
    }
}
