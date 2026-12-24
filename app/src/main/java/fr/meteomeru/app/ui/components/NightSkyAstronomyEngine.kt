package fr.meteomeru.app.ui.components

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import fr.meteomeru.app.data.api.NoaaSpaceWeatherService
import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.data.model.CurrentConditions
import fr.meteomeru.app.data.model.HourlyForecast
import fr.meteomeru.app.data.model.SpaceWeatherInfo
import fr.meteomeru.app.data.model.WeatherSource
import fr.meteomeru.app.ui.theme.WeatherAmber
import fr.meteomeru.app.ui.util.WeatherFormatters
import fr.meteomeru.app.util.AppStrings
import fr.meteomeru.app.util.WeatherUnits
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.round
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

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

    private const val DEG2RAD = PI / 180.0
    private const val RAD2DEG = 180.0 / PI

    // Galactic Center (Sagittarius A* J2000): RA = 17h 45m 40s = 266.4168°, Dec = -29.0078°
    private const val GALACTIC_CORE_RA_DEG = 266.4168
    private const val GALACTIC_CORE_DEC_DEG = -29.0078

    // Representative bright Milky Way anchor points (Cygnus / Cassiopeia / Auriga-Orion / Carina-Crux)
    private val MILKY_WAY_ARCH_POINTS = listOf(
        310.35 to 45.28, // Deneb (Cygnus — summer/autumn Milky Way)
        14.18 to 60.72,  // Gamma Cassiopeiae (autumn/winter Milky Way)
        79.17 to 45.99,  // Capella / Auriga (winter Milky Way)
        95.98 to 5.0,    // Monoceros / Orion border (winter Milky Way)
        161.26 to -59.68 // Carina / Southern Cross (southern Milky Way)
    )

    private fun normDeg(deg: Double): Double = ((deg % 360.0) + 360.0) % 360.0

    internal fun julianDay(utcMillis: Long): Double = utcMillis / 86_400_000.0 + 2440587.5

    internal fun gmstDeg(jd: Double): Double {
        val d = jd - 2451545.0
        val t = d / 36525.0
        return normDeg(280.46061837 + 360.98564736629 * d + 0.000387933 * t * t - (t * t * t) / 38710000.0)
    }

    internal fun eclipticToEquatorial(lonDeg: Double, latDeg: Double, tCenturies: Double): Pair<Double, Double> {
        val epsRad = (23.439291 - 0.0130042 * tCenturies) * DEG2RAD
        val lam = lonDeg * DEG2RAD
        val bet = latDeg * DEG2RAD
        val sinDec = (sin(bet) * cos(epsRad) + cos(bet) * sin(epsRad) * sin(lam)).coerceIn(-1.0, 1.0)
        val decDeg = asin(sinDec) * RAD2DEG
        val y = sin(lam) * cos(epsRad) - tan(bet) * sin(epsRad)
        val x = cos(lam)
        val raDeg = normDeg(atan2(y, x) * RAD2DEG)
        return raDeg to decDeg
    }

    /**
     * Converts equatorial (RA°, Dec°) to topocentric horizontal (Altitude°, Azimuth° from North clockwise).
     */
    internal fun equatorialToHorizontal(
        raDeg: Double,
        decDeg: Double,
        latitudeDeg: Double,
        longitudeDeg: Double,
        jd: Double
    ): Pair<Double, Double> {
        val lstDeg = normDeg(gmstDeg(jd) + longitudeDeg)
        val haRad = normDeg(lstDeg - raDeg) * DEG2RAD
        val latRad = latitudeDeg.coerceIn(-89.5, 89.5) * DEG2RAD
        val decRad = decDeg * DEG2RAD

        val sinAlt = (sin(latRad) * sin(decRad) + cos(latRad) * cos(decRad) * cos(haRad)).coerceIn(-1.0, 1.0)
        val altDeg = asin(sinAlt) * RAD2DEG

        val azFromSouthRad = atan2(sin(haRad), cos(haRad) * sin(latRad) - tan(decRad) * cos(latRad))
        val azNorthDeg = normDeg(azFromSouthRad * RAD2DEG + 180.0)
        return altDeg to azNorthDeg
    }

    internal fun sunEclipticLonDeg(jd: Double): Double {
        val t = (jd - 2451545.0) / 36525.0
        val l0 = normDeg(280.46646 + 36000.76983 * t + 0.0003032 * t * t)
        val mRad = normDeg(357.52911 + 35999.05029 * t - 0.0001537 * t * t) * DEG2RAD
        val c = (1.914602 - 0.004817 * t) * sin(mRad) +
            (0.019993 - 0.000101 * t) * sin(2.0 * mRad) +
            0.000289 * sin(3.0 * mRad)
        return normDeg(l0 + c)
    }

    internal fun computeSunAltitudeDeg(latitude: Double, longitude: Double, utcMillis: Long): Double {
        val jd = julianDay(utcMillis)
        val t = (jd - 2451545.0) / 36525.0
        val (ra, dec) = eclipticToEquatorial(sunEclipticLonDeg(jd), 0.0, t)
        return equatorialToHorizontal(ra, dec, latitude, longitude, jd).first
    }

    /**
     * Real Lunar horizontal position (Jean Meeus Ch. 47) corrected for horizontal parallax + refraction.
     * Returns Pair(apparentUpperLimbAltitudeDeg, azimuthNorthDeg).
     * Positive altitude (> 0°) means the Moon is above the horizon.
     */
    internal fun computeMoonHorizontal(latitude: Double, longitude: Double, utcMillis: Long): Pair<Double, Double> {
        val jd = julianDay(utcMillis)
        val t = (jd - 2451545.0) / 36525.0
        val t2 = t * t

        val lPrime = normDeg(218.3164477 + 481267.88123421 * t - 0.0015786 * t2)
        val d = normDeg(297.8501921 + 445267.1114034 * t - 0.0018819 * t2) * DEG2RAD
        val m = normDeg(357.5291092 + 35999.0502909 * t - 0.0001536 * t2) * DEG2RAD
        val mPrime = normDeg(134.9633964 + 477198.8675055 * t + 0.0087414 * t2) * DEG2RAD
        val f = normDeg(93.2720950 + 483202.0175233 * t - 0.0036539 * t2) * DEG2RAD

        val lonDeg = normDeg(
            lPrime +
                6.288774 * sin(mPrime) +
                1.274027 * sin(2.0 * d - mPrime) +
                0.658314 * sin(2.0 * d) +
                0.213618 * sin(2.0 * mPrime) -
                0.185116 * sin(m) -
                0.114332 * sin(2.0 * f) +
                0.058793 * sin(2.0 * d - 2.0 * mPrime) +
                0.057066 * sin(2.0 * d - m - mPrime) +
                0.053322 * sin(2.0 * d + mPrime) +
                0.045758 * sin(2.0 * d - m) -
                0.040923 * sin(m - mPrime) -
                0.034720 * sin(d) -
                0.030383 * sin(m + mPrime)
        )

        val latDeg = 5.128122 * sin(f) +
            0.280602 * sin(mPrime + f) +
            0.277693 * sin(mPrime - f) +
            0.173237 * sin(2.0 * d - f) +
            0.055413 * sin(2.0 * d - mPrime + f) +
            0.046271 * sin(2.0 * d - mPrime - f) +
            0.032573 * sin(2.0 * d + f) +
            0.017198 * sin(2.0 * mPrime + f)

        val (ra, dec) = eclipticToEquatorial(lonDeg, latDeg, t)
        val (geoAlt, az) = equatorialToHorizontal(ra, dec, latitude, longitude, jd)
        // Topocentric parallax (-0.9507° * cos(alt)) + altitude-scaled atmospheric refraction (0.58° horizon -> 0° zenith) + lunar semi-diameter (+0.26°)
        val altClamped = geoAlt.coerceAtLeast(0.0)
        val refractionDeg = if (altClamped >= 89.5) {
            0.0
        } else {
            (0.017 / tan((altClamped + 10.3 / (altClamped + 5.11)) * DEG2RAD)).coerceIn(0.0, 0.58)
        }
        val apparentAlt = geoAlt - 0.9507 * cos(altClamped * DEG2RAD) + refractionDeg + 0.26
        return apparentAlt to az
    }

    internal fun azimuthToFrenchCompass(azDeg: Double): String {
        val norm = normDeg(azDeg)
        return when {
            norm < 22.5 || norm >= 337.5 -> AppStrings.tr("Nord", "North")
            norm < 67.5 -> AppStrings.tr("Nord-Est", "Northeast")
            norm < 112.5 -> AppStrings.tr("Est", "East")
            norm < 157.5 -> AppStrings.tr("Sud-Est", "Southeast")
            norm < 202.5 -> AppStrings.tr("Sud", "South")
            norm < 247.5 -> AppStrings.tr("Sud-Ouest", "Southwest")
            norm < 292.5 -> AppStrings.tr("Ouest", "West")
            else -> AppStrings.tr("Nord-Ouest", "Northwest")
        }
    }

    private data class PlanetOrbitalElements(
        val name: String,
        val hint: String,
        val a0: Double,
        val aDot: Double,
        val e0: Double,
        val eDot: Double,
        val i0: Double,
        val iDot: Double,
        val l0: Double,
        val lDot: Double,
        val wBar0: Double,
        val wBarDot: Double,
        val omega0: Double,
        val omegaDot: Double
    )

    // NASA JPL J2000 Mean Keplerian Elements (Standish 1992, valid 1800–2050 AD)
    private val EARTH_ELEMENTS = PlanetOrbitalElements(
        name = "Terre", hint = "",
        a0 = 1.00000261, aDot = 0.00000562,
        e0 = 0.01671123, eDot = -0.00004392,
        i0 = -0.00001531, iDot = -0.01294668,
        l0 = 100.46457166, lDot = 35999.37244981,
        wBar0 = 102.93768193, wBarDot = 0.32327364,
        omega0 = 0.0, omegaDot = 0.0
    )

    private val NAKED_EYE_PLANETS = listOf(
        PlanetOrbitalElements(
            name = "Vénus", hint = "très brillante (blanc pur)",
            a0 = 0.72333566, aDot = 0.00000390,
            e0 = 0.00677672, eDot = -0.00004107,
            i0 = 3.39467605, iDot = -0.00078890,
            l0 = 181.97909950, lDot = 58517.81538729,
            wBar0 = 131.60246718, wBarDot = 0.00268329,
            omega0 = 76.67984255, omegaDot = -0.27769418
        ),
        PlanetOrbitalElements(
            name = "Mars", hint = "éclat orangé caractéristique",
            a0 = 1.52371034, aDot = 0.00001847,
            e0 = 0.09339410, eDot = 0.00007882,
            i0 = 1.84969142, iDot = -0.00813131,
            l0 = -4.55343205, lDot = 19140.30268499,
            wBar0 = -23.94362959, wBarDot = 0.44441088,
            omega0 = 49.55953891, omegaDot = -0.29257343
        ),
        PlanetOrbitalElements(
            name = "Jupiter", hint = "très brillante, facile à l'œil nu",
            a0 = 5.20288700, aDot = -0.00011607,
            e0 = 0.04838624, eDot = -0.00013253,
            i0 = 1.30439695, iDot = -0.00183714,
            l0 = 34.39644051, lDot = 3034.74612775,
            wBar0 = 14.72847983, wBarDot = 0.21252668,
            omega0 = 100.47390909, omegaDot = 0.20469106
        ),
        PlanetOrbitalElements(
            name = "Saturne", hint = "éclat doré stable",
            a0 = 9.53667594, aDot = -0.00125060,
            e0 = 0.05386179, eDot = -0.00050991,
            i0 = 2.48599187, iDot = 0.00193609,
            l0 = 49.95424423, lDot = 1222.49362201,
            wBar0 = 92.59887831, wBarDot = -0.41897216,
            omega0 = 113.66242448, omegaDot = -0.28867794
        )
    )

    private fun heliocentricEclipticXYZ(el: PlanetOrbitalElements, t: Double): Triple<Double, Double, Double> {
        val a = el.a0 + el.aDot * t
        val e = el.e0 + el.eDot * t
        val incRad = (el.i0 + el.iDot * t) * DEG2RAD
        val lDeg = el.l0 + el.lDot * t
        val wBarDeg = el.wBar0 + el.wBarDot * t
        val omegaDeg = el.omega0 + el.omegaDot * t
        val argPeriRad = (wBarDeg - omegaDeg) * DEG2RAD
        val omegaRad = omegaDeg * DEG2RAD

        var mDeg = normDeg(lDeg - wBarDeg)
        if (mDeg > 180.0) mDeg -= 360.0
        val mRad = mDeg * DEG2RAD

        // Solve Kepler's equation E - e*sin(E) = M via Newton-Raphson
        var eAnom = mRad + e * sin(mRad)
        repeat(6) {
            val dE = (eAnom - e * sin(eAnom) - mRad) / (1.0 - e * cos(eAnom))
            eAnom -= dE
        }

        val xOrb = a * (cos(eAnom) - e)
        val yOrb = a * sqrt((1.0 - e * e).coerceAtLeast(0.0)) * sin(eAnom)

        val cosO = cos(omegaRad)
        val sinO = sin(omegaRad)
        val cosW = cos(argPeriRad)
        val sinW = sin(argPeriRad)
        val cosI = cos(incRad)
        val sinI = sin(incRad)

        val xEcl = (cosW * cosO - sinW * sinO * cosI) * xOrb + (-sinW * cosO - cosW * sinO * cosI) * yOrb
        val yEcl = (cosW * sinO + sinW * cosO * cosI) * xOrb + (-sinW * sinO + cosW * cosO * cosI) * yOrb
        val zEcl = (sinW * sinI) * xOrb + (cosW * sinI) * yOrb
        return Triple(xEcl, yEcl, zEcl)
    }

    /**
     * Computes which bright naked-eye planets (Venus, Mars, Jupiter, Saturn) are genuinely visible
     * during tonight's dark window [nightStartUtcMs, nightEndUtcMs] at (latitude, longitude).
     */
    internal fun computeVisiblePlanetsTonight(
        latitude: Double,
        longitude: Double,
        nightStartUtcMs: Long,
        nightEndUtcMs: Long
    ): List<VisiblePlanetInfo> {
        val midNightMs = (nightStartUtcMs + nightEndUtcMs) / 2L
        val midJd = julianDay(midNightMs)
        val t = (midJd - 2451545.0) / 36525.0
        val (ex, ey, ez) = heliocentricEclipticXYZ(EARTH_ELEMENTS, t)
        val sunLon = sunEclipticLonDeg(midJd)
        val spanMs = (nightEndUtcMs - nightStartUtcMs).coerceAtLeast(3_600_000L)

        val visible = mutableListOf<VisiblePlanetInfo>()
        for (planet in NAKED_EYE_PLANETS) {
            val (px, py, pz) = heliocentricEclipticXYZ(planet, t)
            val dx = px - ex
            val dy = py - ey
            val dz = pz - ez
            val dist = sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(1e-9)
            val geoLonDeg = normDeg(atan2(dy, dx) * RAD2DEG)
            val geoLatDeg = asin((dz / dist).coerceIn(-1.0, 1.0)) * RAD2DEG

            // Angular elongation from Sun along the ecliptic
            val diff = abs(geoLonDeg - sunLon)
            val elongDeg = minOf(diff, 360.0 - diff)
            if (elongDeg < 15.0) continue // Too close to Sun glare

            val (ra, dec) = eclipticToEquatorial(geoLonDeg, geoLatDeg, t)

            // Sample planet altitude across tonight's dark hours (Sun < -6°)
            var bestAlt = -90.0
            var bestAz = 180.0
            var visibleEarly = false
            var visibleMid = false
            var visibleLate = false
            val steps = 24
            for (s in 0..steps) {
                val frac = s.toDouble() / steps.toDouble()
                val sampleMs = nightStartUtcMs + (spanMs * frac).toLong()
                val sunAlt = computeSunAltitudeDeg(latitude, longitude, sampleMs)
                if (sunAlt > -5.5) continue
                val (alt, az) = equatorialToHorizontal(ra, dec, latitude, longitude, julianDay(sampleMs))
                if (alt >= 10.0) {
                    if (frac < 0.34) visibleEarly = true
                    else if (frac < 0.67) visibleMid = true
                    else visibleLate = true
                }
                if (alt > bestAlt) {
                    bestAlt = alt
                    bestAz = az
                }
            }

            if (bestAlt >= 10.0) {
                val periodLabel = when {
                    visibleEarly && visibleMid && visibleLate -> AppStrings.tr("Toute la nuit", "All night")
                    visibleEarly && visibleMid -> AppStrings.tr("Soirée et milieu de nuit", "Evening & midnight")
                    visibleMid && visibleLate -> AppStrings.tr("2ᵉ moitié de nuit", "Late night")
                    visibleEarly -> AppStrings.tr("En soirée", "Evening")
                    visibleLate -> AppStrings.tr("Avant l'aube", "Before dawn")
                    else -> AppStrings.tr("Milieu de nuit", "Around midnight")
                }
                val localizedName = when (planet.name) {
                    "Vénus" -> AppStrings.tr("Vénus", "Venus")
                    "Saturne" -> AppStrings.tr("Saturne", "Saturn")
                    else -> planet.name
                }
                val localizedHint = when (planet.name) {
                    "Vénus" -> AppStrings.tr("très brillante (blanc pur)", "very bright (pure white)")
                    "Mars" -> AppStrings.tr("éclat orangé caractéristique", "distinctive orange glow")
                    "Jupiter" -> AppStrings.tr("très brillante, facile à l'œil nu", "very bright, easy naked-eye")
                    "Saturne" -> AppStrings.tr("éclat doré stable", "steady golden glow")
                    else -> planet.hint
                }
                visible.add(
                    VisiblePlanetInfo(
                        name = localizedName,
                        periodLabel = periodLabel,
                        compassDirection = azimuthToFrenchCompass(bestAz),
                        maxAltitudeDeg = bestAlt.roundToInt(),
                        elongationDeg = elongDeg.roundToInt(),
                        hint = localizedHint
                    )
                )
            }
        }
        return visible
    }

    /**
     * Computes tonight's exact night span in UTC milliseconds (sunset -> next sunrise),
     * handling post-midnight hours cleanly (e.g. at 02h00, tonight started yesterday evening).
     */
    internal fun resolveTonightSpanUtcMs(
        latitude: Double,
        longitude: Double,
        timezoneId: String,
        nowMillis: Long = System.currentTimeMillis()
    ): Pair<Long, Long> {
        val tz = try { TimeZone.getTimeZone(timezoneId) } catch (_: Exception) { TimeZone.getTimeZone("Europe/Paris") }
        val cal = Calendar.getInstance(tz).apply { timeInMillis = nowMillis }
        val twToday = SolarTwilightCalculator.computeTwilights(latitude, longitude, timezoneId, nowMillis)
        val nowLocalMins = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        val sunriseMinsToday = twToday.sunriseMins

        // Only step back to yesterday evening when strictly before today's astronomical sunrise (or noon in polar night)
        val isBeforeMorningReset = when {
            sunriseMinsToday != null -> nowLocalMins < sunriseMinsToday
            twToday.isPolarNight -> nowLocalMins < 12 * 60
            else -> false
        }
        val anchorDayCal = Calendar.getInstance(tz).apply {
            timeInMillis = nowMillis
            if (isBeforeMorningReset) {
                add(Calendar.DAY_OF_YEAR, -1)
            }
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val eveningNoonMs = (anchorDayCal.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, 12)
        }.timeInMillis
        val morningNoonMs = (anchorDayCal.clone() as Calendar).apply {
            add(Calendar.DAY_OF_YEAR, 1)
            set(Calendar.HOUR_OF_DAY, 12)
        }.timeInMillis
        val twEvening = SolarTwilightCalculator.computeTwilights(latitude, longitude, timezoneId, eveningNoonMs)
        val twMorning = SolarTwilightCalculator.computeTwilights(latitude, longitude, timezoneId, morningNoonMs)

        // Polar Midnight Sun: no night exists around this meridian date (return 0-minute span at solar midnight)
        if (twEvening.isMidnightSun && twMorning.isMidnightSun) {
            val midnightCal = (anchorDayCal.clone() as Calendar).apply {
                add(Calendar.DAY_OF_YEAR, 1)
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
            }.timeInMillis
            return midnightCal to midnightCal
        }

        // Polar Night: continuous twilight/darkness from 12h00 today to 12h00 tomorrow (DST-safe Calendar step)
        if (twEvening.isPolarNight && twMorning.isPolarNight) {
            return eveningNoonMs to morningNoonMs
        }

        val sunsetMin = twEvening.sunsetMins ?: (19 * 60)
        val sunriseMin = twMorning.sunriseMins ?: (7 * 60)

        // DST-safe: set local wall-clock HOUR_OF_DAY/MINUTE directly so spring-forward/fall-back
        // transitions never shift sunrise/sunset by ±1 hour.
        val sunsetDayShift = kotlin.math.floor(sunsetMin / 1440.0).toInt()
        val normSunsetMin = ((sunsetMin % 1440) + 1440) % 1440
        val nightStartMs = (anchorDayCal.clone() as Calendar).apply {
            add(Calendar.DAY_OF_YEAR, sunsetDayShift)
            set(Calendar.HOUR_OF_DAY, normSunsetMin / 60)
            set(Calendar.MINUTE, normSunsetMin % 60)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val sunriseDayShift = 1 + kotlin.math.floor(sunriseMin / 1440.0).toInt()
        val normSunriseMin = ((sunriseMin % 1440) + 1440) % 1440
        val nightEndMs = (anchorDayCal.clone() as Calendar).apply {
            add(Calendar.DAY_OF_YEAR, sunriseDayShift)
            set(Calendar.HOUR_OF_DAY, normSunriseMin / 60)
            set(Calendar.MINUTE, normSunriseMin % 60)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis.coerceAtLeast(nightStartMs + 60L * 60_000L)
        return nightStartMs to nightEndMs
    }

    private fun formatUtcMsInTz(utcMillis: Long, tz: TimeZone): String {
        val c = Calendar.getInstance(tz).apply { timeInMillis = utcMillis }
        val h = c.get(Calendar.HOUR_OF_DAY)
        val m = c.get(Calendar.MINUTE)
        return if (AppStrings.isEn) String.format(AppStrings.locale, "%02d:%02d", h, m)
        else String.format(AppStrings.locale, "%02dh%02d", h, m)
    }

    private fun frTowardDirection(dir: String): String = when {
        dir.startsWith("E", ignoreCase = true) || dir.startsWith("O", ignoreCase = true) -> "vers l'$dir"
        else -> "vers le $dir"
    }

    private fun frAtDirection(dir: String): String = when {
        dir.startsWith("E", ignoreCase = true) || dir.startsWith("O", ignoreCase = true) -> "à l'$dir"
        else -> "au $dir"
    }

    private fun extractHourFromSlot(item: HourlyForecast): Int {
        val tIdx = item.timeFormatted.indexOf('T')
        if (tIdx >= 0 && tIdx + 3 <= item.timeFormatted.length) {
            item.timeFormatted.substring(tIdx + 1, tIdx + 3).toIntOrNull()?.let { return it.coerceIn(0, 23) }
        }
        return item.hourLabel
            .substringBefore('h')
            .substringBefore(':')
            .filter { it.isDigit() }
            .toIntOrNull()
            ?.coerceIn(0, 23) ?: 23
    }

    private fun magnusDewPointC(tempC: Double, humidityPct: Int): Double {
        val rh = humidityPct.coerceIn(5, 100) / 100.0
        val a = 17.625
        val b = 243.04
        val alpha = ln(rh) + (a * tempC) / (b + tempC)
        return (b * alpha) / (a - alpha)
    }

    private fun effectiveSlotOpacity(slot: HourlyForecast): Int {
        val low = slot.cloudCoverLowPercent
        val mid = slot.cloudCoverMidPercent
        val high = slot.cloudCoverHighPercent
        val total = slot.cloudCoverPercent
        if (low != null || mid != null || high != null) {
            val l = (low ?: 0).toDouble()
            val m = (mid ?: 0) * 0.90
            val h = (high ?: 0) * 0.45 // High thin cirrus attenuates faint deep-sky less than low stratus
            val t = (total ?: 0) * 0.85
            return maxOf(maxOf(l, m), maxOf(h, t)).roundToInt().coerceIn(0, 100)
        }
        if (total != null) return total.coerceIn(0, 100)
        return when (slot.weatherCode) {
            0 -> 5
            1 -> 20
            2 -> 48
            3 -> 85
            else -> 95
        }
    }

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
        atlasPending: Boolean = false
    ): CompleteNightSkyReport {
        val tz = try { TimeZone.getTimeZone(timezoneId) } catch (_: Exception) { TimeZone.getTimeZone("Europe/Paris") }
        val bortle = resolveBortleProfile(city, atlasSample, atlasPending)
        val (nightStartMs, nightEndMs) = resolveTonightSpanUtcMs(city.latitude, city.longitude, timezoneId, nowMillis)
        val rawSpanMs = (nightEndMs - nightStartMs).coerceAtLeast(0L)
        val twilights = SolarTwilightCalculator.computeTwilights(city.latitude, city.longitude, timezoneId, nightStartMs)
        val isMidnightSunTonight = rawSpanMs == 0L || twilights.isMidnightSun
        val nightSpanMs = rawSpanMs.coerceAtLeast(1L)
        val midNightMs = (nightStartMs + nightEndMs) / 2L

        // Evaluate Moon phase at tonight's mid-night (exact Jean Meeus Ch. 47–48)
        val moonInfo = MoonCalculator.calculateCurrentMoon(midNightMs)

        // 1. Collect upcoming contiguous night hourly slots (!isDay), capped at 24h for polar winters
        val upcomingNightHours = run {
            val list = mutableListOf<HourlyForecast>()
            var started = false
            for (item in hourly) {
                if (!item.isDay) {
                    started = true
                    list.add(item)
                    if (list.size >= 24) break
                } else if (started) {
                    break
                }
            }
            list
        }
        val hourSlotByHourOfDay = HashMap<Int, HourlyForecast>(upcomingNightHours.size)
        upcomingNightHours.forEach { slot ->
            val h = extractHourFromSlot(slot)
            if (!hourSlotByHourOfDay.containsKey(h)) {
                hourSlotByHourOfDay[h] = slot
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
                val slot = hourSlotByHourOfDay[sampleCal.get(Calendar.HOUR_OF_DAY)]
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
                        GALACTIC_CORE_RA_DEG, GALACTIC_CORE_DEC_DEG, city.latitude, city.longitude, jd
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
                    for ((aRa, aDec) in MILKY_WAY_ARCH_POINTS) {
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
        val hourCount = ((nightSpanMs + 1_800_000L) / 3_600_000L).toInt().coerceIn(5, 16)
        val slices = ArrayList<NightTimelineSlice>(hourCount)
        for (hIdx in 0 until hourCount) {
            val sFrac = hIdx.toFloat() / hourCount.toFloat()
            val eFrac = (hIdx + 1).toFloat() / hourCount.toFloat()
            val midMs = nightStartMs + (nightSpanMs * ((sFrac + eFrac) * 0.5f)).toLong()
            sampleCal.timeInMillis = midMs
            val h = sampleCal.get(Calendar.HOUR_OF_DAY)
            val sunAlt = computeSunAltitudeDeg(city.latitude, city.longitude, midMs)
            val (moonAlt, _) = computeMoonHorizontal(city.latitude, city.longitude, midMs)
            val slot = hourSlotByHourOfDay[h]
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
        val cloudSamples = upcomingNightHours.mapNotNull { it.cloudCoverPercent }
        val lowSamples = upcomingNightHours.mapNotNull { it.cloudCoverLowPercent }
        val midSamples = upcomingNightHours.mapNotNull { it.cloudCoverMidPercent }
        val highSamples = upcomingNightHours.mapNotNull { it.cloudCoverHighPercent }

        val avgTotal = cloudSamples.takeIf { it.isNotEmpty() }?.average()?.roundToInt()?.coerceIn(0, 100)
        val avgLow = lowSamples.takeIf { it.isNotEmpty() }?.average()?.roundToInt()?.coerceIn(0, 100)
        val avgMid = midSamples.takeIf { it.isNotEmpty() }?.average()?.roundToInt()?.coerceIn(0, 100)
        val avgHigh = highSamples.takeIf { it.isNotEmpty() }?.average()?.roundToInt()?.coerceIn(0, 100)
        val effectiveOpacity = if (upcomingNightHours.isNotEmpty()) {
            upcomingNightHours.map { effectiveSlotOpacity(it) }.average().roundToInt().coerceIn(0, 100)
        } else {
            when (current.weatherCode) {
                0 -> 5; 1 -> 20; 2 -> 50; 3 -> 85; else -> 95
            }
        }
        val minSlotOpacity = if (upcomingNightHours.isNotEmpty()) {
            upcomingNightHours.minOf { effectiveSlotOpacity(it) }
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

        val clouds = NightCloudBreakdown(
            avgTotalPct = avgTotal,
            avgLowPct = avgLow,
            avgMidPct = avgMid,
            avgHighPct = avgHigh,
            effectiveOpacityPct = effectiveOpacity,
            plainSummary = cloudPlainSummary,
            layersDetail = layersDetail
        )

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
        var score = when {
            effectiveOpacity <= 10 -> 9.6
            effectiveOpacity <= 25 -> 8.5
            effectiveOpacity <= 45 -> 6.4
            effectiveOpacity <= 65 -> 4.0
            else -> 1.8
        }
        // Only penalize Moon if Moon is actually up for a major portion of astronomical night!
        val moonUpRatio = (moonUpSteps.toDouble() / (totalSteps + 1).toDouble()).coerceIn(0.0, 1.0)
        val effectiveMoonGlare = moonInfo.illuminationPercent * moonUpRatio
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
        score -= bortle.scorePenalty
        val finalScore = if (isMidnightSunTonight) {
            0.0
        } else {
            val capped = if (!hasAstroNight) score.coerceAtMost(4.5) else score
            (round(capped * 10.0) / 10.0).coerceIn(1.0, 9.9)
        }

        // 6. Real Milky Way Verdict (Honest 4-Gate Analysis: Clouds + Bortle + True Dark + Galactic Core Season)
        val coreWindowLabel = if (coreBestStartMs != null && coreBestEndMs != null && (coreBestEndMs - coreBestStartMs) >= 30L * 60_000L) {
            "${formatUtcMsInTz(coreBestStartMs, tz)} – ${formatUtcMsInTz(coreBestEndMs, tz)}"
        } else null
        val coreDir = if (coreMaxAltDeg >= 5.0) azimuthToFrenchCompass(coreBestAzDeg) else null
        val isCoreSeasonTonight = coreMaxAltDeg >= 8.0

        val milkyWay = evaluateMilkyWay(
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
            cityName = city.name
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
                summary = AppStrings.tr(
                    "Kp ${String.format(AppStrings.locale, "%.1f", spaceWeather.kpIndex)} : aurore probable au $auroraHorizonDir !",
                    "Kp ${String.format(AppStrings.locale, "%.1f", spaceWeather.kpIndex)}: aurora likely to the $auroraHorizonDir!"
                ),
                color = Color(0xFFEC4899)
            )
            isAuroraPhoto -> NightTargetVerdict(
                title = AppStrings.tr("Météores & Aurores", "Meteors & Aurora"),
                badge = AppStrings.tr("Aurore photo", "Photo aurora"),
                status = ObservationStatus.GOOD,
                summary = AppStrings.tr(
                    "Kp ${String.format(AppStrings.locale, "%.1f", spaceWeather.kpIndex)} : pose longue possible horizon $auroraHorizonDir.",
                    "Kp ${String.format(AppStrings.locale, "%.1f", spaceWeather.kpIndex)}: long exposure possible on the $auroraHorizonDir horizon."
                ),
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
                    AppStrings.tr(
                        "Kp ${String.format(AppStrings.locale, "%.1f", spaceWeather.kpIndex)} calme • pas d'essaim majeur.",
                        "Kp ${String.format(AppStrings.locale, "%.1f", spaceWeather.kpIndex)} quiet • no major shower."
                    )
                } else {
                    AppStrings.tr(
                        "Pas d'essaim majeur • NOAA hors-ligne.",
                        "No major shower • NOAA offline."
                    )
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
                AppStrings.tr(
                    "Ciel exploitable, mais la pollution lumineuse de ${city.name} (Bortle ${bortle.bortleClass}) masque la Voie lactée.",
                    "Clear enough, but light pollution in ${city.name} (Bortle ${bortle.bortleClass}) washes out the Milky Way."
                ),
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
            val astro = if (hasAstroNight) formatUtcMsInTz(firstAstroDarkMs!!, tz) else AppStrings.tr("Absente (> -18°)", "None (> -18°)")
            AppStrings.tr(
                "Heure dorée $golden • Civil $civil • Nautique $nautical • Nuit noire $astro",
                "Golden hour $golden • Civil $civil • Nautical $nautical • True dark $astro"
            )
        }

        val primeWindowResult = if (!isMidnightSunTonight) {
            buildPrimeNightWindowScores(
                city = city,
                tz = tz,
                nightStartMs = nightStartMs,
                moonIlluminationPct = moonInfo.illuminationPercent,
                hourSlotByHourOfDay = hourSlotByHourOfDay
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
                "Sun, Moon, Milky Way & Planets: spherical astronomy (NOAA, Jean Meeus & NASA JPL J2000)",
                "Aurora & solar wind: live NOAA SWPC (${if (spaceWeather.isLiveData) "connected" else "offline, not simulated"})",
                "Meteor showers: official IMO calendar (International Meteor Organization)",
                "Light pollution: " + when (bortle.source) {
                    BortleSource.ATLAS -> "D. Lorenz world atlas ${bortle.atlasYear ?: ""} (NOAA VIIRS satellite, Colorado School of Mines) • zenith brightness, indicative Bortle"
                    BortleSource.ESTIMATE -> "local estimate (Falchi et al., 2016) pending satellite reading"
                    BortleSource.PENDING -> "loading satellite reading"
                    BortleSource.UNAVAILABLE -> "satellite atlas unavailable (offline)"
                    BortleSource.FICTIONAL -> "fictional location (easter egg)"
                }
            )
        } else {
            listOf(
                "Nuages, humidité & visibilité : modèle ${activeSource.localizedShortName()} via Open-Meteo",
                "Soleil, Lune, Voie lactée & Planètes : calcul astronomique réel (NOAA, Jean Meeus & NASA JPL J2000)",
                "Aurores & vent solaire : NOAA SWPC en direct (${if (spaceWeather.isLiveData) "connecté" else "hors-ligne, non simulé"})",
                "Étoiles filantes : calendrier officiel IMO (International Meteor Organization)",
                "Pollution lumineuse : " + when (bortle.source) {
                    BortleSource.ATLAS -> "atlas mondial D. Lorenz ${bortle.atlasYear ?: ""} (satellite NOAA VIIRS, Colorado School of Mines) • luminosité au zénith, équivalent Bortle indicatif"
                    BortleSource.ESTIMATE -> "estimation locale (atlas Falchi et al., 2016) en attendant la mesure satellite"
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

        private val rawPrimeHours = intArrayOf(21, 22, 23, 0, 1, 2, 3, 4, 5)
        private fun buildPrimeNightWindowScores(
            city: CityLocation,
            tz: TimeZone,
            nightStartMs: Long,
            moonIlluminationPct: Int,
            hourSlotByHourOfDay: Map<Int, HourlyForecast>
        ): Pair<List<HourlyNightWindowScore>, String> {
            val baseCal = Calendar.getInstance(tz).apply {
                timeInMillis = nightStartMs
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            val tempScores = ArrayList<HourlyNightWindowScore>(rawPrimeHours.size)
            for (h in rawPrimeHours) {
                val slotCal = (baseCal.clone() as Calendar).apply {
                    val baseHour = baseCal.get(Calendar.HOUR_OF_DAY)
                    set(Calendar.HOUR_OF_DAY, h)
                    if (h < 12 && baseHour >= 12) {
                        add(Calendar.DAY_OF_YEAR, 1)
                    } else if (h >= 12 && baseHour < 12) {
                        add(Calendar.DAY_OF_YEAR, -1)
                    }
                }
                val slotMs = slotCal.timeInMillis
                val sunAlt = computeSunAltitudeDeg(city.latitude, city.longitude, slotMs)
                val (moonAlt, _) = computeMoonHorizontal(city.latitude, city.longitude, slotMs)
                val isMoonUp = moonAlt > 0.0 && moonIlluminationPct > 12

                val slot = hourSlotByHourOfDay[h]
                val hLabel = if (AppStrings.isEn) {
                    String.format(AppStrings.locale, "%02d", h)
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
                val effectiveCloud = effectiveSlotOpacity(slot)
                val low = slot.cloudCoverLowPercent
                val mid = slot.cloudCoverMidPercent
                val high = slot.cloudCoverHighPercent
                val dewSpread = run {
                    val td = slot.dewPoint ?: magnusDewPointC(slot.temperature, slot.humidity)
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
                bestItems.isEmpty() -> AppStrings.tr(
                    "Aucune fenêtre favorable entre 21h et 05h (nuages ou buée).",
                    "No favorable window between 21:00 and 05:00 (clouds or dew)."
                )
                bestItems.size == 1 -> {
                    val only = bestItems.first()
                    val scoreFmt = String.format(AppStrings.locale, "%.1f", only.score)
                    val dewNote = if (only.isDewRisk) AppStrings.tr(" • risque de buée", " • dew risk") else ""
                    AppStrings.tr(
                        "Pic d'observation vers ${only.hourLabel} ($scoreFmt/10)$dewNote",
                        "Best viewing around ${only.hourLabel}:00 ($scoreFmt/10)$dewNote"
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
                        "Best window: ${first.hourLabel}:00 – ${last.hourLabel}:00 (up to $scoreFmt/10)$dewNote"
                    )
                }
            }
            return finalList to summary
        }

        private fun evaluateMilkyWay(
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
        cityName: String
    ): MilkyWayForecast {
        val red = Color(0xFFEF4444)
        val amber = WeatherAmber
        val cyan = Color(0xFF06B6D4)
        val green = Color(0xFF10B981)
        val defaultCoreDir = if (latitude >= 0.0) AppStrings.tr("Sud", "South") else AppStrings.tr("Nord", "North")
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
                detail = AppStrings.tr(
                    "La nébulosité nocturne (~$avgOpacity%) bloque la faible lueur galactique.",
                    "Nighttime cloud cover (~$avgOpacity%) blocks the faint galactic glow."
                ),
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
                headline = AppStrings.tr(
                    "Invisible à l'œil nu à $cityName (Bortle ${bortle.bortleClass})",
                    "Invisible naked-eye in $cityName (Bortle ${bortle.bortleClass})"
                ),
                detail = AppStrings.tr(
                    "Le halo lumineux urbain efface complètement la Voie lactée. Il faut rejoindre un site rural sombre (Bortle ≤ 4).",
                    "Urban light pollution completely washes out the Milky Way. Travel to a dark rural site (Bortle ≤ 4)."
                ),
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
                headline = AppStrings.tr("Quasi invisible à l'œil nu (Bortle 6)", "Barely visible naked-eye (Bortle 6)"),
                detail = if (isCoreSeasonTonight && coreWindowLabel != null) {
                    val resolvedDir = coreDirection ?: defaultCoreDir
                    AppStrings.tr(
                        "Le cœur galactique passe ${frAtDirection(resolvedDir)} ($coreWindowLabel), accessible surtout en photo pose longue hors lampadaires.",
                        "The galactic core crosses the $resolvedDir ($coreWindowLabel), best captured with long-exposure photography away from streetlights."
                    )
                } else {
                    AppStrings.tr(
                        "En cette saison le cœur galactique est caché ; sous Bortle 6 seule l'astrophoto pose longue révèle l'arche ($offCoreBandDesc).",
                        "The galactic core is below the horizon this season; under Bortle 6 only long-exposure photos reveal the arch ($offCoreBandDesc)."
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
                        "Le cœur galactique culmine ${frTowardDirection(resolvedDir)} ($coreWindowLabel, max ${coreMaxAltDeg}°), mais visibilité non vérifiable sans données satellite locales.",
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
                    headline = AppStrings.tr("Visible faiblement au zénith (Bortle 5)", "Faintly visible overhead (Bortle 5)"),
                    detail = buildString {
                        val resolvedDir = coreDirection ?: defaultCoreDir
                        append(AppStrings.tr("Cœur galactique ${frAtDirection(resolvedDir)} ", "Galactic core to the $resolvedDir "))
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
                        append(AppStrings.tr("Regardez ${frTowardDirection(resolvedDir)}", "Look toward the $resolvedDir"))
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
                    detail = AppStrings.tr(
                        "À cette période le cœur (Sagittaire) reste bas ou sous l'horizon ; sous Bortle 5 l'arche ($offCoreBandDesc) reste à peine perceptible à l'œil nu.",
                        "This season the galactic core (Sagittarius) stays low or below the horizon; under Bortle 5 the arch ($offCoreBandDesc) is barely perceptible naked-eye."
                    ),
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
