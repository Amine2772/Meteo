package fr.meteomeru.app.ui.components

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import fr.meteomeru.app.data.api.NoaaSpaceWeatherService
import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.data.repository.WeatherReportAssembler
import fr.meteomeru.app.data.model.CurrentConditions
import fr.meteomeru.app.data.model.HourlyForecast
import fr.meteomeru.app.data.model.SpaceWeatherInfo
import fr.meteomeru.app.data.model.WeatherSource
import fr.meteomeru.app.ui.components.astro.NightSkyPhysicsCalculator
import fr.meteomeru.app.ui.components.astro.NightSkyWindowScorer
import fr.meteomeru.app.ui.theme.WeatherAmber
import fr.meteomeru.app.ui.util.WeatherFormatters
import fr.meteomeru.app.util.AppStrings
import fr.meteomeru.app.util.WeatherUnits
import java.util.Calendar
import java.util.TimeZone
import kotlin.math.roundToInt

/**
 * Pure spherical-astronomy & nighttime meteorological analysis engine for Astro & Ciel Nocturne.
 *
 * Scientific references:
 * - Sun & Twilights: NOAA Solar Equations / Jean Meeus, Astronomical Algorithms (Ch. 25)
 * - Moon Phase, Geocentric Position & Rise/Set: Jean Meeus (Ch. 47–48)
 * - Naked-eye Planets (Venus, Mars, Jupiter, Saturn): NASA JPL J2000 Mean Elements (Standish, 1992)
 * - Galactic Core (Sagittarius A*: RA 17h45m40s, Dec -29°00') & Winter Milky Way band (Cygnus/Cassiopeia/Orion)
 * - Light Pollution: Bortle Dark-Sky Scale (J. E. Bortle, 2001) & VIIRS World Atlas (Falchi et al., 2016)
 * - Nighttime Clouds & Transparency: Open-Meteo (AROME HD / ARPEGE / ECMWF / Best Match)
 * - Geomagnetic Kp & Auroras: NOAA Space Weather Prediction Center (SWPC)
 * - Meteor Showers: International Meteor Organization (IMO) Visual Meteor Calendar
 */

enum class ObservationStatus {
    IDEAL,
    GOOD,
    FAINT_OR_PARTIAL,
    UNAVAILABLE
}

@Immutable
data class NightTargetVerdict(
    val title: String,
    val badge: String,
    val status: ObservationStatus,
    val summary: String,
    val color: Color
)

@Immutable
data class VisiblePlanetInfo(
    val name: String,
    val periodLabel: String,     // e.g. "En soirée", "Fin de nuit", "Toute la nuit", "À l'aube"
    val compassDirection: String, // e.g. "Sud-Ouest", "Est"
    val maxAltitudeDeg: Int,
    val elongationDeg: Int,
    val hint: String
)

@Immutable
data class MilkyWayForecast(
    val status: ObservationStatus,
    val badge: String,
    val headline: String,
    val detail: String,
    val isCoreSeasonTonight: Boolean,
    val coreMaxAltitudeDeg: Int,
    val coreWindowLabel: String?,
    val coreDirection: String?,
    val color: Color
)

@Immutable
data class NightCloudBreakdown(
    val avgTotalPct: Int?,
    val avgLowPct: Int?,
    val avgMidPct: Int?,
    val avgHighPct: Int?,
    val effectiveOpacityPct: Int,
    val plainSummary: String,
    val layersDetail: String?
)

@Immutable
data class NightTimelineSlice(
    val startFraction: Float,
    val endFraction: Float,
    val hourLabel: String,
    val isTwilight: Boolean,
    val isMoonUp: Boolean,
    val cloudCoverPct: Int?
)

@Immutable
data class HourlyNightWindowScore(
    val hourLabel: String,
    val hourOfDay: Int,
    val score: Double, // 0.0..10.0
    val cloudLowPct: Int?,
    val cloudMidPct: Int?,
    val cloudHighPct: Int?,
    val effectiveCloudPct: Int,
    val isMoonUp: Boolean,
    val dewSpreadC: Double?,
    val isDewRisk: Boolean,
    val isBestHour: Boolean = false,
    val hasForecastData: Boolean = true
)

@Immutable
data class RealNightTimeline(
    val sunsetLabel: String,
    val sunriseLabel: String,
    val astroDuskLabel: String,
    val astroDawnLabel: String,
    val hasAstronomicalNight: Boolean,
    val eveningTwilightEndFraction: Float,
    val morningTwilightStartFraction: Float,
    val moonLitIntervals: List<Pair<Float, Float>>,
    val moonPresenceSummary: String,
    val trueDarkWindowLabel: String,
    val bestClearDarkWindowLabel: String,
    val slices: List<NightTimelineSlice>,
    val darkMoonlessMinutes: Int,
    val primeWindowScores: List<HourlyNightWindowScore> = emptyList(),
    val bestViewingWindowSummary: String = ""
)

@Immutable
data class CompleteNightSkyReport(
    val score: Double,
    val verdictTitle: String,
    val verdictSubtitle: String,
    val verdictColor: Color,
    val bestWindowLabel: String,
    val starsVerdict: NightTargetVerdict,
    val milkyWay: MilkyWayForecast,
    val planetsVerdict: NightTargetVerdict,
    val eventsVerdict: NightTargetVerdict,
    val visiblePlanets: List<VisiblePlanetInfo>,
    val timeline: RealNightTimeline,
    val clouds: NightCloudBreakdown,
    val moonInfo: MoonPhaseInfo,
    val moonTonightSummary: String,
    val airTransparencySummary: String,
    val dewMarginC: Double,
    val nightHumidityPct: Int,
    val nightVisibilityKm: Double?,
    val isDewRisk: Boolean,
    val bortle: BortleProfile,
    val bortlePlainGuide: String,
    val twilights: SolarTwilightInfo,
    val twilightSummary: String,
    val meteorShowerSummary: String,
    val sourcesLines: List<String>,
    val isMidnightSunTonight: Boolean = false,
    val isAuroraProbable: Boolean = false,
    val isAuroraPhoto: Boolean = false
)

object NightSkyAstronomyEngine {

    internal fun julianDay(utcMillis: Long): Double = NightSkyPhysicsCalculator.julianDay(utcMillis)

    internal fun gmstDeg(jd: Double): Double = NightSkyPhysicsCalculator.gmstDeg(jd)

    internal fun eclipticToEquatorial(lonDeg: Double, latDeg: Double, tCenturies: Double): Pair<Double, Double> =
        NightSkyPhysicsCalculator.eclipticToEquatorial(lonDeg, latDeg, tCenturies)

    internal fun equatorialToHorizontal(
        raDeg: Double,
        decDeg: Double,
        latitudeDeg: Double,
        longitudeDeg: Double,
        jd: Double
    ): Pair<Double, Double> =
        NightSkyPhysicsCalculator.equatorialToHorizontal(raDeg, decDeg, latitudeDeg, longitudeDeg, jd)

    internal fun sunEclipticLonDeg(jd: Double): Double = NightSkyPhysicsCalculator.sunEclipticLonDeg(jd)

    internal fun computeSunAltitudeDeg(latitude: Double, longitude: Double, utcMillis: Long): Double =
        NightSkyPhysicsCalculator.computeSunAltitudeDeg(latitude, longitude, utcMillis)

    internal fun computeMoonHorizontal(latitude: Double, longitude: Double, utcMillis: Long): Pair<Double, Double> =
        NightSkyPhysicsCalculator.computeMoonHorizontal(latitude, longitude, utcMillis)

    internal fun azimuthToFrenchCompass(azDeg: Double): String =
        NightSkyPhysicsCalculator.azimuthToFrenchCompass(azDeg)

    internal fun computeVisiblePlanetsTonight(
        latitude: Double,
        longitude: Double,
        nightStartUtcMs: Long,
        nightEndUtcMs: Long
    ): List<VisiblePlanetInfo> =
        NightSkyPhysicsCalculator.computeVisiblePlanetsTonight(latitude, longitude, nightStartUtcMs, nightEndUtcMs)

    internal fun resolveTonightSpanUtcMs(
        latitude: Double,
        longitude: Double,
        timezoneId: String,
        nowMillis: Long = System.currentTimeMillis()
    ): Pair<Long, Long> =
        NightSkyPhysicsCalculator.resolveTonightSpanUtcMs(latitude, longitude, timezoneId, nowMillis)

    private fun formatUtcMsInTz(utcMillis: Long, tz: TimeZone): String =
        NightSkyPhysicsCalculator.formatUtcMsInTz(utcMillis, tz)

    private fun extractHourFromSlot(item: HourlyForecast): Int =
        NightSkyPhysicsCalculator.extractHourFromSlot(item)

    private fun magnusDewPointC(tempC: Double, humidityPct: Int): Double =
        NightSkyPhysicsCalculator.magnusDewPointC(tempC, humidityPct)

    private fun effectiveSlotOpacity(slot: HourlyForecast): Int =
        NightSkyPhysicsCalculator.effectiveSlotOpacity(slot)

    /**
     * Builds the complete, scientifically accurate and plain-French night sky analysis for tonight.
     */
    fun analyzeTonight(
        current: CurrentConditions,
        hourly: List<HourlyForecast>,
        city: CityLocation,
        spaceWeather: SpaceWeatherInfo,
        timezoneId: String = "Europe/Paris",
        activeSource: WeatherSource = WeatherSource.AROME_HD,
        units: WeatherUnits = WeatherUnits(),
        nowMillis: Long = System.currentTimeMillis(),
        atlasSample: fr.meteomeru.app.data.api.LightPollutionAtlasService.SkyBrightnessSample? = null,
        atlasPending: Boolean = false,
        isExpert: Boolean = false
    ): CompleteNightSkyReport {
        val tz = WeatherReportAssembler.resolveCityTimeZone(city, timezoneId)
        val bortle = resolveBortleProfile(city, atlasSample, atlasPending, isExpert = isExpert)
        val (nightStartMs, nightEndMs) = resolveTonightSpanUtcMs(city.latitude, city.longitude, timezoneId, nowMillis)
        val rawSpanMs = (nightEndMs - nightStartMs).coerceAtLeast(0L)
        val twilights = SolarTwilightCalculator.computeTwilights(city.latitude, city.longitude, timezoneId, nightStartMs)
        val isMidnightSunTonight = rawSpanMs == 0L || twilights.isMidnightSun
        val nightSpanMs = rawSpanMs.coerceAtLeast(1L)
        val midNightMs = (nightStartMs + nightEndMs) / 2L

        // Evaluate Moon phase at tonight's mid-night (exact Jean Meeus Ch. 47–48)
        val moonInfo = MoonCalculator.calculateCurrentMoon(midNightMs)

        // 1. Collect upcoming contiguous night hourly slots (!isDay), capped at 25h for polar winters & fall-back DST
        val upcomingNightHours = run {
            val list = mutableListOf<HourlyForecast>()
            var started = false
            for (item in hourly) {
                if (!item.isDay) {
                    started = true
                    list.add(item)
                    if (list.size >= 25) break
                } else if (started) {
                    break
                }
            }
            list
        }
        val hourSlotByEpochHour = NightSkyPhysicsCalculator.indexNightSlotsByEpochHour(upcomingNightHours, tz)
        val hourSlotByHourOfDay = HashMap<Int, HourlyForecast>(upcomingNightHours.size)
        upcomingNightHours.forEach { slot ->
            val h = extractHourFromSlot(slot)
            if (!hourSlotByHourOfDay.containsKey(h)) {
                hourSlotByHourOfDay[h] = slot
            }
        }
        val useEpochLookup = hourSlotByEpochHour.keys.any { eh ->
            val ms = eh * 3_600_000L
            ms in (nightStartMs - 3_600_000L)..(nightEndMs + 3_600_000L)
        }
        fun resolveNightSlotAt(utcMs: Long, localHour: Int): HourlyForecast? {
            return if (useEpochLookup) {
                hourSlotByEpochHour[Math.floorDiv(utcMs, 3_600_000L)]
            } else {
                hourSlotByHourOfDay[localHour]
            }
        }

        // 2. Scan tonight every 10 minutes with REAL Sun altitude, REAL Moon altitude, REAL Galactic Core altitude & REAL hourly clouds!
        val stepMs = 10L * 60_000L
        val totalSteps = if (isMidnightSunTonight) 0 else (nightSpanMs / stepMs).toInt().coerceIn(18, 120)

        var firstAstroDarkMs: Long? = null
        var lastAstroDarkMs: Long? = null
        var moonRiseInNightMs: Long? = null
        var moonSetInNightMs: Long? = null
        var prevMoonUp: Boolean? = null
        var moonUpSteps = 0

        val moonIntervals = mutableListOf<Pair<Float, Float>>()
        var curMoonIntervalStart: Float? = null

        var bestDarkNoMoonStartMs: Long? = null
        var bestDarkNoMoonEndMs: Long? = null
        var curDarkNoMoonStartMs: Long? = null
        var darkMoonlessSteps = 0

        var bestClearDarkStartMs: Long? = null
        var bestClearDarkEndMs: Long? = null
        var curClearDarkStartMs: Long? = null

        var coreMaxAltDeg = -90.0
        var coreBestAzDeg = 180.0
        var coreBestStartMs: Long? = null
        var coreBestEndMs: Long? = null
        var curCoreStartMs: Long? = null
        var archMaxAltDeg = -90.0

        val sampleCal = Calendar.getInstance(tz)
        val hasHourlyNightSlots = hourSlotByHourOfDay.isNotEmpty()
        if (!isMidnightSunTonight && totalSteps > 0) {
            for (step in 0..totalSteps) {
                val frac = step.toFloat() / totalSteps.toFloat()
                val sampleMs = nightStartMs + (nightSpanMs * frac).toLong()
                val sunAlt = computeSunAltitudeDeg(city.latitude, city.longitude, sampleMs)
                val isAstroDark = sunAlt <= -18.0
                val (moonAlt, _) = computeMoonHorizontal(city.latitude, city.longitude, sampleMs)
                val isMoonUp = moonAlt > 0.0
                val isMoonGlare = isMoonUp && moonInfo.illuminationPercent > 12

                if (isAstroDark) {
                    if (firstAstroDarkMs == null) firstAstroDarkMs = sampleMs
                    lastAstroDarkMs = sampleMs
                }

                if (isMoonUp) {
                    moonUpSteps++
                    if (curMoonIntervalStart == null) curMoonIntervalStart = frac
                } else if (curMoonIntervalStart != null) {
                    moonIntervals.add(curMoonIntervalStart to frac)
                    curMoonIntervalStart = null
                }
                if (prevMoonUp != null) {
                    if (!prevMoonUp && isMoonUp && moonRiseInNightMs == null) moonRiseInNightMs = sampleMs
                    if (prevMoonUp && !isMoonUp && moonSetInNightMs == null) moonSetInNightMs = sampleMs
                }
                prevMoonUp = isMoonUp

                // True astronomical dark + no strong Moon glare
                val isTrueDark = isAstroDark && !isMoonGlare
                if (isTrueDark) {
                    darkMoonlessSteps++
                    if (curDarkNoMoonStartMs == null) curDarkNoMoonStartMs = sampleMs
                    val curDur = sampleMs - curDarkNoMoonStartMs
                    val bestDur = if (bestDarkNoMoonStartMs != null && bestDarkNoMoonEndMs != null) {
                        bestDarkNoMoonEndMs - bestDarkNoMoonStartMs
                    } else -1L
                    if (curDur > bestDur) {
                        bestDarkNoMoonStartMs = curDarkNoMoonStartMs
                        bestDarkNoMoonEndMs = sampleMs
                    }
                } else {
                    curDarkNoMoonStartMs = null
                }

                // Combine with real hourly clouds for Best Clear Observation Window (Sun < -12° nautical/astro + real forecast slot)
                sampleCal.timeInMillis = sampleMs
                val slot = resolveNightSlotAt(sampleMs, sampleCal.get(Calendar.HOUR_OF_DAY))
                val isClearObserving = if (hasHourlyNightSlots) {
                    if (slot != null) {
                        val opacity = effectiveSlotOpacity(slot)
                        val isPrecip = slot.precipitationProbability >= 35 || slot.precipitationAmount >= 0.1
                        sunAlt <= -12.0 && opacity <= 35 && !isPrecip
                    } else {
                        false
                    }
                } else {
                    false
                }
                if (isClearObserving) {
                    if (curClearDarkStartMs == null) curClearDarkStartMs = sampleMs
                    val curDur = sampleMs - curClearDarkStartMs
                    val bestDur = if (bestClearDarkStartMs != null && bestClearDarkEndMs != null) {
                        bestClearDarkEndMs - bestClearDarkStartMs
                    } else -1L
                    if (curDur > bestDur) {
                        bestClearDarkStartMs = curClearDarkStartMs
                        bestClearDarkEndMs = sampleMs
                    }
                } else {
                    curClearDarkStartMs = null
                }

                // Galactic Core & Milky Way Arch altitude strictly during astronomical dark (or nautical if summer solstice)
                if (sunAlt <= -15.0) {
                    val jd = julianDay(sampleMs)
                    val (coreAlt, coreAz) = equatorialToHorizontal(
                        NightSkyPhysicsCalculator.GALACTIC_CORE_RA_DEG,
                        NightSkyPhysicsCalculator.GALACTIC_CORE_DEC_DEG,
                        city.latitude,
                        city.longitude,
                        jd
                    )
                    if (coreAlt > coreMaxAltDeg) {
                        coreMaxAltDeg = coreAlt
                        coreBestAzDeg = coreAz
                    }
                    if (coreAlt >= 8.0 && !isMoonGlare) {
                        if (curCoreStartMs == null) curCoreStartMs = sampleMs
                        val curDur = sampleMs - curCoreStartMs
                        val bestDur = if (coreBestStartMs != null && coreBestEndMs != null) {
                            coreBestEndMs - coreBestStartMs
                        } else -1L
                        if (curDur > bestDur) {
                            coreBestStartMs = curCoreStartMs
                            coreBestEndMs = sampleMs
                        }
                    } else {
                        curCoreStartMs = null
                    }
                    for ((aRa, aDec) in NightSkyPhysicsCalculator.MILKY_WAY_ARCH_POINTS) {
                        val (alt, _) = equatorialToHorizontal(aRa, aDec, city.latitude, city.longitude, jd)
                        if (alt > archMaxAltDeg) archMaxAltDeg = alt
                    }
                } else {
                    curCoreStartMs = null
                }
            }
            if (curMoonIntervalStart != null) {
                moonIntervals.add(curMoonIntervalStart to 1f)
            }
        }

        // Build hourly visual slices across sunset -> sunrise for the unified Night Timeline Bar
        val hourCount = ((nightSpanMs + 1_800_000L) / 3_600_000L).toInt().coerceIn(5, 25)
        val slices = ArrayList<NightTimelineSlice>(hourCount)
        for (hIdx in 0 until hourCount) {
            val sFrac = hIdx.toFloat() / hourCount.toFloat()
            val eFrac = (hIdx + 1).toFloat() / hourCount.toFloat()
            val midMs = nightStartMs + (nightSpanMs * ((sFrac + eFrac) * 0.5f)).toLong()
            sampleCal.timeInMillis = midMs
            val h = sampleCal.get(Calendar.HOUR_OF_DAY)
            val sunAlt = computeSunAltitudeDeg(city.latitude, city.longitude, midMs)
            val (moonAlt, _) = computeMoonHorizontal(city.latitude, city.longitude, midMs)
            val slot = resolveNightSlotAt(midMs, h)
            slices.add(
                NightTimelineSlice(
                    startFraction = sFrac,
                    endFraction = eFrac,
                    hourLabel = if (AppStrings.isEn) "${String.format(AppStrings.locale, "%02d", h)}:00" else "${String.format(AppStrings.locale, "%02d", h)}h",
                    isTwilight = sunAlt > -18.0,
                    isMoonUp = moonAlt > 0.0 && moonInfo.illuminationPercent > 12,
                    cloudCoverPct = slot?.let { effectiveSlotOpacity(it) }
                )
            )
        }

        val hasAstroNight = firstAstroDarkMs != null && lastAstroDarkMs != null
        val eveEndFrac = if (firstAstroDarkMs != null) {
            ((firstAstroDarkMs - nightStartMs).toFloat() / nightSpanMs.toFloat()).coerceIn(0.06f, 0.45f)
        } else 0.5f
        val mornStartFrac = if (lastAstroDarkMs != null) {
            ((lastAstroDarkMs - nightStartMs).toFloat() / nightSpanMs.toFloat()).coerceIn(eveEndFrac + 0.05f, 0.94f)
        } else 0.5f

        val moonPresenceSummary = when {
            isMidnightSunTonight -> AppStrings.tr("Soleil de minuit (pas de nuit noire)", "Midnight sun (no dark night)")
            moonUpSteps == 0 -> AppStrings.tr("Lune couchée toute la nuit", "Moon down all night")
            moonUpSteps >= totalSteps -> AppStrings.tr(
                "Lune levée toute la nuit (${moonInfo.illuminationPercent}%)",
                "Moon up all night (${moonInfo.illuminationPercent}%)"
            )
            moonSetInNightMs != null && moonRiseInNightMs == null ->
                AppStrings.tr(
                    "Lune se couche à ${formatUtcMsInTz(moonSetInNightMs, tz)}",
                    "Moon sets at ${formatUtcMsInTz(moonSetInNightMs, tz)}"
                )
            moonRiseInNightMs != null && moonSetInNightMs == null ->
                AppStrings.tr(
                    "Lune se lève à ${formatUtcMsInTz(moonRiseInNightMs, tz)}",
                    "Moon rises at ${formatUtcMsInTz(moonRiseInNightMs, tz)}"
                )
            moonRiseInNightMs != null && moonSetInNightMs != null ->
                if (moonRiseInNightMs < moonSetInNightMs) {
                    AppStrings.tr(
                        "Lune visible ${formatUtcMsInTz(moonRiseInNightMs, tz)} – ${formatUtcMsInTz(moonSetInNightMs, tz)}",
                        "Moon visible ${formatUtcMsInTz(moonRiseInNightMs, tz)} – ${formatUtcMsInTz(moonSetInNightMs, tz)}"
                    )
                } else {
                    AppStrings.tr(
                        "Lune couchée de ${formatUtcMsInTz(moonSetInNightMs, tz)} à ${formatUtcMsInTz(moonRiseInNightMs, tz)}",
                        "Moon down ${formatUtcMsInTz(moonSetInNightMs, tz)} – ${formatUtcMsInTz(moonRiseInNightMs, tz)}"
                    )
                }
            else -> AppStrings.tr("Lune à ${moonInfo.illuminationPercent}%", "Moon at ${moonInfo.illuminationPercent}%")
        }

        val darkMoonlessMinutes = if (totalSteps > 0) {
            val actualStepMin = (nightSpanMs.toDouble() / totalSteps.toDouble()) / 60_000.0
            ((darkMoonlessSteps - 1).coerceAtLeast(0) * actualStepMin).roundToInt()
        } else {
            0
        }
        val trueDarkWindowLabel = when {
            !hasAstroNight -> AppStrings.tr("Pas de nuit astro (Soleil > -18°)", "No astro night (Sun > -18°)")
            bestDarkNoMoonStartMs != null && bestDarkNoMoonEndMs != null && darkMoonlessMinutes >= 30 ->
                AppStrings.tr(
                    "Nuit noire : ${formatUtcMsInTz(bestDarkNoMoonStartMs, tz)} – ${formatUtcMsInTz(bestDarkNoMoonEndMs, tz)}",
                    "Dark sky: ${formatUtcMsInTz(bestDarkNoMoonStartMs, tz)} – ${formatUtcMsInTz(bestDarkNoMoonEndMs, tz)}"
                )
            else -> AppStrings.tr(
                "Lune présente toute la nuit (${moonInfo.illuminationPercent}%)",
                "Moon up all night (${moonInfo.illuminationPercent}%)"
            )
        }

        // 3. Nighttime Cloud Layers & Atmospheric Transparency (computed strictly on tonight's hours!)
        val (clouds, minSlotOpacity) = NightSkyWindowScorer.computeCloudBreakdown(upcomingNightHours, current)
        val avgTotal = clouds.avgTotalPct
        val effectiveOpacity = clouds.effectiveOpacityPct

        // Nighttime dew margin, humidity & visibility (from tonight's slots, fallback to current)
        val evalSlots = upcomingNightHours.ifEmpty { null }
        val nightHumidity = evalSlots?.map { it.humidity }?.average()?.roundToInt() ?: current.humidity
        val nightDewMargin = evalSlots?.map { slot ->
            val td = slot.dewPoint ?: magnusDewPointC(slot.temperature, slot.humidity)
            (slot.temperature - td).coerceAtLeast(0.0)
        }?.average() ?: (current.temperature - current.dewPoint).coerceAtLeast(0.0)
        val nightVisMeters = evalSlots?.mapNotNull { it.visibilityMeters }?.takeIf { it.isNotEmpty() }?.average()
            ?: if (current.isVisibilityAvailable) current.visibilityMeters.takeIf { it > 0.0 } else null
        val nightVisKm = nightVisMeters?.div(1000.0)
        val isDewRisk = nightDewMargin <= 2.5 || nightHumidity >= 85
        val formattedDewSpread = WeatherFormatters.formatTemperatureDelta(nightDewMargin, units.temperature, decimals = 1, includeSign = false)
        val visPart = nightVisKm?.let { AppStrings.tr("Visibilité ~", "Visibility ~") + "${String.format(AppStrings.locale, "%.0f", it)} km" }
        val airTransparencySummary = buildString {
            if (visPart != null) append("$visPart • ")
            append(AppStrings.tr("Humidité $nightHumidity% • ", "Humidity $nightHumidity% • "))
            if (isDewRisk) {
                append(AppStrings.tr("Risque de brume/buée (écart $formattedDewSpread)", "Mist/dew risk (spread $formattedDewSpread)"))
            } else {
                append(AppStrings.tr("Air clair sans buée (écart $formattedDewSpread)", "Clear dry air (spread $formattedDewSpread)"))
            }
        }

        // 4. Best Clear Observation Window Label
        val bestClearWindowLabel = when {
            isMidnightSunTonight -> AppStrings.tr("Soleil de minuit (pas de nuit)", "Midnight sun (no night)")
            bestClearDarkStartMs != null && bestClearDarkEndMs != null && (bestClearDarkEndMs - bestClearDarkStartMs) >= 30L * 60_000L -> {
                val startStr = formatUtcMsInTz(bestClearDarkStartMs, tz)
                val endStr = formatUtcMsInTz(bestClearDarkEndMs, tz)
                AppStrings.tr("Meilleur créneau : $startStr – $endStr", "Best window: $startStr – $endStr")
            }
            minSlotOpacity <= 55 && upcomingNightHours.isNotEmpty() -> {
                val bestSlot = upcomingNightHours.minByOrNull { effectiveSlotOpacity(it) + it.precipitationProbability }
                val h = bestSlot?.let { extractHourFromSlot(it) } ?: 23
                val hFmt = if (AppStrings.isEn) "%02d:00" else "%02dh"
                AppStrings.tr(
                    "Courte éclaircie possible vers ${String.format(AppStrings.locale, hFmt, h)}",
                    "Brief break possible around ${String.format(AppStrings.locale, hFmt, h)}"
                )
            }
            upcomingNightHours.isEmpty() -> AppStrings.tr("Prévisions nocturnes non disponibles", "Night forecast unavailable")
            else -> AppStrings.tr("Ciel bouché toute la nuit", "Overcast all night")
        }

        // 5. Real Stargazing Score (/10) using REAL night clouds, REAL Moon-free darkness, nighttime visibility & Bortle
        val finalScore = NightSkyWindowScorer.computeStargazingScore(
            effectiveOpacity = effectiveOpacity,
            moonIlluminationPct = moonInfo.illuminationPercent,
            moonUpSteps = moonUpSteps,
            totalSteps = totalSteps,
            isDewRisk = isDewRisk,
            nightDewMargin = nightDewMargin,
            nightVisKm = nightVisKm,
            bortlePenalty = bortle.scorePenalty,
            isMidnightSunTonight = isMidnightSunTonight,
            hasAstroNight = hasAstroNight
        )

        // 6. Real Milky Way Verdict (Honest 4-Gate Analysis: Clouds + Bortle + True Dark + Galactic Core Season)
        val coreWindowLabel = if (coreBestStartMs != null && coreBestEndMs != null && (coreBestEndMs - coreBestStartMs) >= 30L * 60_000L) {
            "${formatUtcMsInTz(coreBestStartMs, tz)} – ${formatUtcMsInTz(coreBestEndMs, tz)}"
        } else null
        val coreDir = if (coreMaxAltDeg >= 5.0) azimuthToFrenchCompass(coreBestAzDeg) else null
        val isCoreSeasonTonight = coreMaxAltDeg >= 8.0

        val milkyWay = NightSkyWindowScorer.evaluateMilkyWay(
            minOpacity = minSlotOpacity,
            avgOpacity = effectiveOpacity,
            bortle = bortle,
            hasAstroNight = hasAstroNight,
            isMidnightSun = isMidnightSunTonight,
            darkMoonlessMinutes = darkMoonlessMinutes,
            moonIllum = moonInfo.illuminationPercent,
            isCoreSeasonTonight = isCoreSeasonTonight,
            coreMaxAltDeg = coreMaxAltDeg.roundToInt(),
            coreWindowLabel = coreWindowLabel,
            coreDirection = coreDir,
            archMaxAltDeg = archMaxAltDeg.roundToInt(),
            latitude = city.latitude,
            cityName = city.name,
            isExpert = isExpert
        )

        // 7. Real Visible Naked-Eye Planets Tonight (Keplerian J2000)
        val visiblePlanets = computeVisiblePlanetsTonight(city.latitude, city.longitude, nightStartMs, nightEndMs)

        // 8. Build the 4 Clear Everyday Verdicts ("Que peut-on voir cette nuit ?")
        val starsVerdict = when {
            isMidnightSunTonight -> NightTargetVerdict(
                title = AppStrings.tr("Étoiles", "Stars"),
                badge = AppStrings.tr("Jour polaire", "Polar day"),
                status = ObservationStatus.UNAVAILABLE,
                summary = AppStrings.tr(
                    "Soleil au-dessus de l'horizon toute la nuit : observation impossible.",
                    "Sun stays above the horizon all night: observation impossible."
                ),
                color = Color(0xFFF59E0B)
            )
            minSlotOpacity > 65 -> NightTargetVerdict(
                title = AppStrings.tr("Étoiles", "Stars"),
                badge = AppStrings.tr("Bouché", "Overcast"),
                status = ObservationStatus.UNAVAILABLE,
                summary = AppStrings.tr(
                    "Trop de nuages cette nuit (~${avgTotal ?: effectiveOpacity}%).",
                    "Too cloudy tonight (~${avgTotal ?: effectiveOpacity}%)."
                ),
                color = Color(0xFFEF4444)
            )
            minSlotOpacity > 35 -> NightTargetVerdict(
                title = AppStrings.tr("Étoiles", "Stars"),
                badge = AppStrings.tr("Partiel", "Partial"),
                status = ObservationStatus.FAINT_OR_PARTIAL,
                summary = AppStrings.tr(
                    "Étoiles principales visibles lors des éclaircies.",
                    "Main stars visible during clear breaks."
                ),
                color = WeatherAmber
            )
            bortle.bortleClass >= 8 -> NightTargetVerdict(
                title = AppStrings.tr("Étoiles", "Stars"),
                badge = AppStrings.tr("Étoiles vives", "Bright only"),
                status = ObservationStatus.FAINT_OR_PARTIAL,
                summary = AppStrings.tr(
                    "Ciel dégagé, mais pollution urbaine : grandes constellations uniquement.",
                    "Clear sky, but urban glow: major constellations only."
                ),
                color = WeatherAmber
            )
            darkMoonlessMinutes >= 60 && effectiveOpacity <= 25 -> NightTargetVerdict(
                title = AppStrings.tr("Étoiles", "Stars"),
                badge = AppStrings.tr("Excellent", "Excellent"),
                status = ObservationStatus.IDEAL,
                summary = AppStrings.tr(
                    "Ciel dégagé et sombre : des centaines d'étoiles bien visibles.",
                    "Clear, dark sky: hundreds of stars easily visible."
                ),
                color = Color(0xFF10B981)
            )
            else -> NightTargetVerdict(
                title = AppStrings.tr("Étoiles", "Stars"),
                badge = AppStrings.tr("Bien visibles", "Visible"),
                status = ObservationStatus.GOOD,
                summary = if (moonInfo.illuminationPercent >= 50 && moonUpSteps > 0) {
                    AppStrings.tr(
                        "Constellations nettes à l'œil nu malgré la Lune.",
                        "Clear constellations naked-eye despite the Moon."
                    )
                } else {
                    AppStrings.tr(
                        "Constellations nettes à l'œil nu.",
                        "Clear constellations visible to the naked eye."
                    )
                },
                color = Color(0xFF06B6D4)
            )
        }

        val planetsVerdict = run {
            val planetNames = visiblePlanets.joinToString(", ") { it.name }
            when {
                isMidnightSunTonight -> NightTargetVerdict(
                    title = AppStrings.tr("Lune & Planètes", "Moon & Planets"),
                    badge = AppStrings.tr("Jour polaire", "Polar day"),
                    status = ObservationStatus.UNAVAILABLE,
                    summary = AppStrings.tr(
                        "Soleil au-dessus de l'horizon toute la nuit : planètes masquées par le jour.",
                        "Sun stays above the horizon all night: planets washed out by daylight."
                    ),
                    color = Color(0xFFF59E0B)
                )
                minSlotOpacity > 70 -> NightTargetVerdict(
                    title = AppStrings.tr("Lune & Planètes", "Moon & Planets"),
                    badge = AppStrings.tr("Masquées", "Hidden"),
                    status = ObservationStatus.UNAVAILABLE,
                    summary = AppStrings.tr(
                        "Couverture nuageuse trop épaisse cette nuit.",
                        "Cloud cover is too thick tonight."
                    ),
                    color = Color(0xFFEF4444)
                )
                visiblePlanets.isEmpty() -> NightTargetVerdict(
                    title = AppStrings.tr("Lune & Planètes", "Moon & Planets"),
                    badge = if (moonUpSteps > 0) AppStrings.tr("Lune seule", "Moon only") else AppStrings.tr("Discret", "Low"),
                    status = ObservationStatus.FAINT_OR_PARTIAL,
                    summary = if (moonUpSteps > 0) {
                        AppStrings.tr(
                            "Lune visible (${moonInfo.illuminationPercent}%), peu de planètes hautes.",
                            "Moon visible (${moonInfo.illuminationPercent}%), few high planets."
                        )
                    } else {
                        AppStrings.tr(
                            "Aucune planète brillante bien placée ce soir.",
                            "No bright planets well placed tonight."
                        )
                    },
                    color = WeatherAmber
                )
                minSlotOpacity <= 35 -> NightTargetVerdict(
                    title = AppStrings.tr("Lune & Planètes", "Moon & Planets"),
                    badge = AppStrings.tr("Très bien", "Great"),
                    status = ObservationStatus.IDEAL,
                    summary = AppStrings.tr("Visibles à l'œil nu : $planetNames.", "Visible naked-eye: $planetNames."),
                    color = Color(0xFF10B981)
                )
                else -> NightTargetVerdict(
                    title = AppStrings.tr("Lune & Planètes", "Moon & Planets"),
                    badge = AppStrings.tr("Entre nuages", "Partly clear"),
                    status = ObservationStatus.FAINT_OR_PARTIAL,
                    summary = AppStrings.tr(
                        "$planetNames repérables entre les éclaircies.",
                        "$planetNames visible between clouds."
                    ),
                    color = WeatherAmber
                )
            }
        }

        sampleCal.timeInMillis = midNightMs
        val meteorSummary = computeActiveMeteorShower(
            timezoneId = timezoneId,
            monthOverride = sampleCal.get(Calendar.MONTH) + 1,
            dayOverride = sampleCal.get(Calendar.DAY_OF_MONTH),
            latitude = city.latitude
        )
        val hasActiveMeteorShower = !meteorSummary.startsWith("Aucun essaim") && !meteorSummary.startsWith("No major shower")
        val auroraHorizonDir = if (city.latitude >= 0.0) AppStrings.tr("Nord", "North") else AppStrings.tr("Sud", "South")
        val probAuroraKp = NoaaSpaceWeatherService.requiredKpForProbableAurora(city.latitude, city.longitude)
        val photoAuroraKp = NoaaSpaceWeatherService.requiredKpForPhotoHorizonAurora(city.latitude, city.longitude)
        val auroraSkyUsable = !isMidnightSunTonight && minSlotOpacity <= 65
        val isAuroraProbable = spaceWeather.isLiveData && probAuroraKp != null &&
            auroraSkyUsable && spaceWeather.kpIndex >= probAuroraKp
        val isAuroraPhoto = spaceWeather.isLiveData && photoAuroraKp != null &&
            auroraSkyUsable && spaceWeather.kpIndex >= photoAuroraKp

        val eventsVerdict = when {
            isAuroraProbable -> NightTargetVerdict(
                title = AppStrings.tr("Météores & Aurores", "Meteors & Aurora"),
                badge = AppStrings.tr("Alerte Aurore", "Aurora Alert"),
                status = ObservationStatus.IDEAL,
                summary = if (isExpert) {
                    AppStrings.tr(
                        "Kp ${String.format(AppStrings.locale, "%.1f", spaceWeather.kpIndex)} : aurore probable au $auroraHorizonDir !",
                        "Kp ${String.format(AppStrings.locale, "%.1f", spaceWeather.kpIndex)}: aurora likely to the $auroraHorizonDir!"
                    )
                } else {
                    AppStrings.tr(
                        "Forte activité solaire : aurore probable au $auroraHorizonDir !",
                        "Strong solar activity: aurora likely to the $auroraHorizonDir!"
                    )
                },
                color = Color(0xFFEC4899)
            )
            isAuroraPhoto -> NightTargetVerdict(
                title = AppStrings.tr("Météores & Aurores", "Meteors & Aurora"),
                badge = AppStrings.tr("Aurore photo", "Photo aurora"),
                status = ObservationStatus.GOOD,
                summary = if (isExpert) {
                    AppStrings.tr(
                        "Kp ${String.format(AppStrings.locale, "%.1f", spaceWeather.kpIndex)} : pose longue possible horizon $auroraHorizonDir.",
                        "Kp ${String.format(AppStrings.locale, "%.1f", spaceWeather.kpIndex)}: long exposure possible on the $auroraHorizonDir horizon."
                    )
                } else {
                    AppStrings.tr(
                        "Activité solaire soutenue : photo pose longue possible horizon $auroraHorizonDir.",
                        "Elevated solar activity: long exposure possible on the $auroraHorizonDir horizon."
                    )
                },
                color = Color(0xFFEC4899)
            )
            hasActiveMeteorShower && minSlotOpacity <= 35 -> NightTargetVerdict(
                title = AppStrings.tr("Météores & Aurores", "Meteors & Aurora"),
                badge = AppStrings.tr("Essaim actif", "Active shower"),
                status = ObservationStatus.GOOD,
                summary = AppStrings.tr(
                    "${meteorSummary.substringBefore("(").trim()} actives cette nuit !",
                    "${meteorSummary.substringBefore("(").trim()} active tonight!"
                ),
                color = Color(0xFF06B6D4)
            )
            hasActiveMeteorShower -> NightTargetVerdict(
                title = AppStrings.tr("Météores & Aurores", "Meteors & Aurora"),
                badge = AppStrings.tr("Gêné nuages", "Cloudy"),
                status = ObservationStatus.FAINT_OR_PARTIAL,
                summary = AppStrings.tr(
                    "${meteorSummary.substringBefore("(").trim()} actives, mais ciel nuageux.",
                    "${meteorSummary.substringBefore("(").trim()} active, but cloudy sky."
                ),
                color = WeatherAmber
            )
            else -> NightTargetVerdict(
                title = AppStrings.tr("Météores & Aurores", "Meteors & Aurora"),
                badge = AppStrings.tr("Calme", "Quiet"),
                status = ObservationStatus.FAINT_OR_PARTIAL,
                summary = if (spaceWeather.isLiveData) {
                    if (isExpert) {
                        AppStrings.tr(
                            "Kp ${String.format(AppStrings.locale, "%.1f", spaceWeather.kpIndex)} calme • pas d'essaim majeur.",
                            "Kp ${String.format(AppStrings.locale, "%.1f", spaceWeather.kpIndex)} quiet • no major shower."
                        )
                    } else {
                        AppStrings.tr(
                            "Activité solaire calme • pas d'essaim majeur.",
                            "Quiet solar activity • no major shower."
                        )
                    }
                } else {
                    if (isExpert) {
                        AppStrings.tr(
                            "Pas d'essaim majeur • NOAA hors-ligne.",
                            "No major shower • NOAA offline."
                        )
                    } else {
                        AppStrings.tr(
                            "Pas d'essaim majeur • météo spatiale hors-ligne.",
                            "No major shower • space weather offline."
                        )
                    }
                },
                color = Color(0xFF94A3B8)
            )
        }

        // 9. Overall Plain-Language Verdict Headline
        val (verdictTitle, verdictSubtitle, verdictColor) = when {
            isMidnightSunTonight -> Triple(
                AppStrings.tr("Soleil de minuit (jour polaire)", "Midnight sun (polar day)"),
                AppStrings.tr(
                    "Le Soleil ne se couche pas à ${city.name} à cette date : l'observation des étoiles ou des aurores est impossible.",
                    "The Sun does not set in ${city.name} on this date: stargazing and aurora viewing are impossible."
                ),
                WeatherAmber
            )
            minSlotOpacity > 65 -> Triple(
                AppStrings.tr("Ciel bouché cette nuit", "Overcast sky tonight"),
                AppStrings.tr(
                    "Les nuages empêchent l'observation des étoiles et de la Voie lactée.",
                    "Clouds block visibility of the stars and Milky Way."
                ),
                Color(0xFFEF4444)
            )
            bortle.bortleClass >= 8 && effectiveOpacity <= 45 -> Triple(
                AppStrings.tr("Bon pour la Lune et les planètes", "Good for Moon & planets"),
                if (isExpert) {
                    AppStrings.tr(
                        "Ciel exploitable, mais la pollution lumineuse de ${city.name} (Bortle ${bortle.bortleClass}) masque la Voie lactée.",
                        "Clear enough, but light pollution in ${city.name} (Bortle ${bortle.bortleClass}) washes out the Milky Way."
                    )
                } else {
                    AppStrings.tr(
                        "Ciel exploitable, mais la forte pollution lumineuse de ${city.name} masque la Voie lactée.",
                        "Clear enough, but heavy light pollution in ${city.name} washes out the Milky Way."
                    )
                },
                WeatherAmber
            )
            finalScore >= 7.8 -> Triple(
                AppStrings.tr("Très belle nuit pour observer le ciel", "Great night for stargazing"),
                if (milkyWay.status == ObservationStatus.IDEAL || milkyWay.status == ObservationStatus.GOOD) {
                    if (bortle.bortleClass in 1..4) {
                        AppStrings.tr(
                            "Étoiles nettes et Voie lactée accessible à l'œil nu.",
                            "Crisp stars and the Milky Way visible to the naked eye."
                        )
                    } else {
                        AppStrings.tr(
                            "Étoiles nettes et Voie lactée accessible loin des lampadaires.",
                            "Crisp stars and the Milky Way visible away from streetlights."
                        )
                    }
                } else {
                    AppStrings.tr(
                        "Étoiles, constellations et planètes très bien visibles ce soir.",
                        "Stars, constellations, and planets are easily visible tonight."
                    )
                },
                Color(0xFF10B981)
            )
            finalScore >= 5.8 -> Triple(
                AppStrings.tr("Nuit correcte pour les étoiles et planètes", "Decent night for stars & planets"),
                if (moonInfo.illuminationPercent >= 50 && moonUpSteps > 0) {
                    AppStrings.tr(
                        "Les constellations et planètes restent bien visibles malgré la clarté de la Lune.",
                        "Constellations and planets remain visible despite the bright Moon."
                    )
                } else {
                    AppStrings.tr(
                        "Belles éclaircies pour observer les constellations et les planètes.",
                        "Good clear spells to observe constellations and planets."
                    )
                },
                Color(0xFF06B6D4)
            )
            else -> Triple(
                AppStrings.tr("Observation limitée cette nuit", "Limited stargazing tonight"),
                AppStrings.tr(
                    "Nuages, humidité ou halo urbain réduisent fortement le contraste du ciel.",
                    "Clouds, humidity, or urban glow strongly reduce sky contrast."
                ),
                WeatherAmber
            )
        }

        val bortleBaseGuide = when (bortle.bortleClass) {
            1, 2, 3 -> AppStrings.tr(
                "Ciel très sombre : la Voie lactée est évidente à l'œil nu dès que le ciel est dégagé et sans Lune.",
                "Very dark sky: the Milky Way is obvious naked-eye on clear, moonless nights."
            )
            4 -> AppStrings.tr(
                "Campagne : la Voie lactée se distingue au-dessus de la tête par nuit claire sans Lune (léger halo à l'horizon).",
                "Rural sky: the Milky Way stands out overhead on clear, moonless nights (slight glow on the horizon)."
            )
            5 -> AppStrings.tr(
                "Périurbain : on voit bien les constellations, mais la Voie lactée reste très pâle au zénith ; mieux vaut s'éloigner de 10–15 km des lumières.",
                "Suburban sky: constellations are clear, but the Milky Way is very faint overhead; drive 10–15 km from lights."
            )
            6 -> AppStrings.tr(
                "Banlieue éclairée : étoiles principales et planètes faciles, mais la Voie lactée est presque effacée à l'œil nu.",
                "Bright suburb: main stars and planets are easy, but the Milky Way is nearly washed out naked-eye."
            )
            7 -> AppStrings.tr(
                "Zone urbaine : halo lumineux fort ; on voit la Lune, les planètes et les étoiles les plus brillantes.",
                "Urban sky: strong light dome; the Moon, planets, and brightest stars remain visible."
            )
            8, 9 -> AppStrings.tr(
                "Centre-ville très éclairé : la Voie lactée est invisible ; concentrez-vous sur la Lune et les planètes brillantes.",
                "Inner city: the Milky Way is invisible; focus on the Moon and bright planets."
            )
            else -> if (bortle.source == BortleSource.PENDING) {
                AppStrings.tr(
                    "Mesure satellite de la pollution lumineuse de ${city.name} en cours de chargement…",
                    "Loading satellite light-pollution reading for ${city.name}…"
                )
            } else {
                AppStrings.tr(
                    "Pollution lumineuse indisponible hors connexion pour ${city.name} : éloignez-vous des lampadaires pour voir la Voie lactée.",
                    "Light-pollution data unavailable offline for ${city.name}: move away from streetlights to see the Milky Way."
                )
            }
        }
        val bortlePlainGuide = bortle.lightPollutionIndex?.let { lpi ->
            val lpiText = if (lpi < 10.0) String.format(AppStrings.locale, "%.1f", lpi) else lpi.roundToInt().toString()
            val ratioSentence = if (lpi < 1.0) {
                AppStrings.tr(
                    "Mesure satellite : l'éclairage artificiel reste plus faible que la lueur naturelle du ciel (≈ ${lpiText}×).",
                    "Satellite reading: artificial light is weaker than natural skyglow (≈ ${lpiText}×)."
                )
            } else {
                AppStrings.tr(
                    "Mesure satellite : le ciel est ≈ ${lpiText}× plus éclairé par les lumières artificielles que par sa lueur naturelle.",
                    "Satellite reading: the sky is ≈ ${lpiText}× brighter from artificial lights than natural skyglow."
                )
            }
            "$ratioSentence $bortleBaseGuide"
        } ?: bortleBaseGuide

        val twilightSummary = run {
            val golden = SolarTwilightCalculator.formatMinutes(twilights.goldenHourEveningStartMins)
            val civil = SolarTwilightCalculator.formatMinutes(twilights.civilDuskMins)
            val nautical = SolarTwilightCalculator.formatMinutes(twilights.nauticalDuskMins)
            val astro = if (hasAstroNight) formatUtcMsInTz(firstAstroDarkMs, tz) else AppStrings.tr("Absente (> -18°)", "None (> -18°)")
            AppStrings.tr(
                "Heure dorée $golden • Civil $civil • Nautique $nautical • Nuit noire $astro",
                "Golden hour $golden • Civil $civil • Nautical $nautical • True dark $astro"
            )
        }

        val primeWindowResult = if (!isMidnightSunTonight) {
            NightSkyWindowScorer.buildPrimeNightWindowScores(
                city = city,
                tz = tz,
                nightStartMs = nightStartMs,
                nightEndMs = nightEndMs,
                moonIlluminationPct = moonInfo.illuminationPercent,
                hourSlotByHourOfDay = hourSlotByHourOfDay,
                hourSlotByEpochHour = hourSlotByEpochHour
            )
        } else {
            emptyList<HourlyNightWindowScore>() to AppStrings.tr(
                "Soleil de minuit : pas de fenêtre nocturne.",
                "Midnight sun: no night viewing window."
            )
        }

        val timeline = RealNightTimeline(
            sunsetLabel = if (isMidnightSunTonight) "—" else formatUtcMsInTz(nightStartMs, tz),
            sunriseLabel = if (isMidnightSunTonight) "—" else formatUtcMsInTz(nightEndMs, tz),
            astroDuskLabel = firstAstroDarkMs?.let { formatUtcMsInTz(it, tz) } ?: "—",
            astroDawnLabel = lastAstroDarkMs?.let { formatUtcMsInTz(it, tz) } ?: "—",
            hasAstronomicalNight = hasAstroNight,
            eveningTwilightEndFraction = eveEndFrac,
            morningTwilightStartFraction = mornStartFrac,
            moonLitIntervals = moonIntervals,
            moonPresenceSummary = moonPresenceSummary,
            trueDarkWindowLabel = trueDarkWindowLabel,
            bestClearDarkWindowLabel = bestClearWindowLabel,
            slices = slices,
            darkMoonlessMinutes = darkMoonlessMinutes,
            primeWindowScores = primeWindowResult.first,
            bestViewingWindowSummary = primeWindowResult.second
        )

        val moonTonightSummary = "${moonInfo.phaseName} (${moonInfo.illuminationPercent}%) • $moonPresenceSummary"

        val sourcesLines = if (AppStrings.isEn) {
            listOf(
                "Clouds, humidity & visibility: ${activeSource.localizedShortName()} model via Open-Meteo",
                if (isExpert) {
                    "Sun, Moon, Milky Way & Planets: spherical astronomy (NOAA, Jean Meeus & NASA JPL J2000)"
                } else {
                    "Sun, Moon, Milky Way & Planets: real-time astronomical calculations"
                },
                if (isExpert) {
                    "Aurora & solar wind: live NOAA SWPC (${if (spaceWeather.isLiveData) "connected" else "offline, not simulated"})"
                } else {
                    "Aurora & solar activity: live space weather (${if (spaceWeather.isLiveData) "connected" else "offline, not simulated"})"
                },
                "Meteor showers: official IMO calendar (International Meteor Organization)",
                "Light pollution: " + when (bortle.source) {
                    BortleSource.ATLAS -> if (isExpert) {
                        "D. Lorenz world atlas ${bortle.atlasYear ?: ""} (NOAA VIIRS satellite, Colorado School of Mines) • zenith brightness, indicative Bortle"
                    } else {
                        "satellite light-pollution atlas ${bortle.atlasYear ?: ""} • zenith sky darkness"
                    }
                    BortleSource.ESTIMATE -> if (isExpert) {
                        "local estimate (Falchi et al., 2016) pending satellite reading"
                    } else {
                        "local estimate pending satellite reading"
                    }
                    BortleSource.PENDING -> "loading satellite reading"
                    BortleSource.UNAVAILABLE -> "satellite atlas unavailable (offline)"
                    BortleSource.FICTIONAL -> "fictional location (easter egg)"
                }
            )
        } else {
            listOf(
                "Nuages, humidité & visibilité : modèle ${activeSource.localizedShortName()} via Open-Meteo",
                if (isExpert) {
                    "Soleil, Lune, Voie lactée & Planètes : calcul astronomique réel (NOAA, Jean Meeus & NASA JPL J2000)"
                } else {
                    "Soleil, Lune, Voie lactée & Planètes : calculs astronomiques en temps réel"
                },
                if (isExpert) {
                    "Aurores & vent solaire : NOAA SWPC en direct (${if (spaceWeather.isLiveData) "connecté" else "hors-ligne, non simulé"})"
                } else {
                    "Aurores & activité solaire : météo spatiale en direct (${if (spaceWeather.isLiveData) "connecté" else "hors-ligne, non simulé"})"
                },
                "Étoiles filantes : calendrier officiel IMO (International Meteor Organization)",
                "Pollution lumineuse : " + when (bortle.source) {
                    BortleSource.ATLAS -> if (isExpert) {
                        "atlas mondial D. Lorenz ${bortle.atlasYear ?: ""} (satellite NOAA VIIRS, Colorado School of Mines) • luminosité au zénith, équivalent Bortle indicatif"
                    } else {
                        "atlas satellite de pollution lumineuse ${bortle.atlasYear ?: ""} • noirceur du ciel au zénith"
                    }
                    BortleSource.ESTIMATE -> if (isExpert) {
                        "estimation locale (atlas Falchi et al., 2016) en attendant la mesure satellite"
                    } else {
                        "estimation locale en attendant la mesure satellite"
                    }
                    BortleSource.PENDING -> "mesure satellite en cours de chargement"
                    BortleSource.UNAVAILABLE -> "atlas satellite indisponible (hors connexion)"
                    BortleSource.FICTIONAL -> "lieu fictif (easter egg)"
                }
            )
        }

        return CompleteNightSkyReport(
            score = finalScore,
            verdictTitle = verdictTitle,
            verdictSubtitle = verdictSubtitle,
            verdictColor = verdictColor,
            bestWindowLabel = bestClearWindowLabel,
            starsVerdict = starsVerdict,
            milkyWay = milkyWay,
            planetsVerdict = planetsVerdict,
            eventsVerdict = eventsVerdict,
            visiblePlanets = visiblePlanets,
            timeline = timeline,
            clouds = clouds,
            moonInfo = moonInfo,
            moonTonightSummary = moonTonightSummary,
            airTransparencySummary = airTransparencySummary,
            dewMarginC = nightDewMargin,
            nightHumidityPct = nightHumidity,
            nightVisibilityKm = nightVisKm,
            isDewRisk = isDewRisk,
            bortle = bortle,
            bortlePlainGuide = bortlePlainGuide,
            twilights = twilights,
            twilightSummary = twilightSummary,
            meteorShowerSummary = meteorSummary,
            sourcesLines = sourcesLines,
            isMidnightSunTonight = isMidnightSunTonight,
            isAuroraProbable = isAuroraProbable,
            isAuroraPhoto = isAuroraPhoto
        )
    }
}
