package fr.meteomeru.app.ui.components.astro

import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.data.model.HourlyForecast
import fr.meteomeru.app.data.repository.WeatherReportAssembler
import fr.meteomeru.app.ui.components.SolarTwilightCalculator
import fr.meteomeru.app.ui.components.VisiblePlanetInfo
import fr.meteomeru.app.util.AppStrings
import java.util.Calendar
import java.util.TimeZone
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Pure spherical-astronomy, ephemeris, and nighttime sky-opacity calculations
 * extracted from [fr.meteomeru.app.ui.components.NightSkyAstronomyEngine].
 */
internal object NightSkyPhysicsCalculator {

    private const val DEG2RAD = PI / 180.0
    private const val RAD2DEG = 180.0 / PI

    // Galactic Center (Sagittarius A* J2000): RA = 17h 45m 40s = 266.4168°, Dec = -29.0078°
    const val GALACTIC_CORE_RA_DEG = 266.4168
    const val GALACTIC_CORE_DEC_DEG = -29.0078

    // Representative bright Milky Way anchor points (Cygnus / Cassiopeia / Auriga-Orion / Carina-Crux)
    val MILKY_WAY_ARCH_POINTS = listOf(
        310.35 to 45.28, // Deneb (Cygnus — summer/autumn Milky Way)
        14.18 to 60.72,  // Gamma Cassiopeiae (autumn/winter Milky Way)
        79.17 to 45.99,  // Capella / Auriga (winter Milky Way)
        95.98 to 5.0,    // Monoceros / Orion border (winter Milky Way)
        161.26 to -59.68 // Carina / Southern Cross (southern Milky Way)
    )

    fun normDeg(deg: Double): Double = ((deg % 360.0) + 360.0) % 360.0

    fun julianDay(utcMillis: Long): Double = utcMillis / 86_400_000.0 + 2440587.5

    fun gmstDeg(jd: Double): Double {
        val d = jd - 2451545.0
        val t = d / 36525.0
        return normDeg(280.46061837 + 360.98564736629 * d + 0.000387933 * t * t - (t * t * t) / 38710000.0)
    }

    fun eclipticToEquatorial(lonDeg: Double, latDeg: Double, tCenturies: Double): Pair<Double, Double> {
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
    fun equatorialToHorizontal(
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

    fun sunEclipticLonDeg(jd: Double): Double {
        val t = (jd - 2451545.0) / 36525.0
        val l0 = normDeg(280.46646 + 36000.76983 * t + 0.0003032 * t * t)
        val mRad = normDeg(357.52911 + 35999.05029 * t - 0.0001537 * t * t) * DEG2RAD
        val c = (1.914602 - 0.004817 * t) * sin(mRad) +
            (0.019993 - 0.000101 * t) * sin(2.0 * mRad) +
            0.000289 * sin(3.0 * mRad)
        return normDeg(l0 + c)
    }

    fun computeSunAltitudeDeg(latitude: Double, longitude: Double, utcMillis: Long): Double {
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
    fun computeMoonHorizontal(latitude: Double, longitude: Double, utcMillis: Long): Pair<Double, Double> {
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

    fun azimuthToFrenchCompass(azDeg: Double): String {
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
    fun computeVisiblePlanetsTonight(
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
    fun resolveTonightSpanUtcMs(
        latitude: Double,
        longitude: Double,
        timezoneId: String,
        nowMillis: Long = System.currentTimeMillis()
    ): Pair<Long, Long> {
        val tz = WeatherReportAssembler.resolveCityTimeZone(
            location = CityLocation(id = "coord", name = "", latitude = latitude, longitude = longitude),
            apiTimezone = timezoneId
        )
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

        // Polar Midnight Sun (including entry/exit transition days where sunset or sunrise is absent):
        // return a 0-minute span at solar midnight instead of fabricating a synthetic 7h night.
        if ((twEvening.isMidnightSun && twMorning.isMidnightSun) ||
            ((twEvening.isMidnightSun || twMorning.isMidnightSun) &&
                (twEvening.sunsetMins == null || twMorning.sunriseMins == null))
        ) {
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

        val sunsetMin = twEvening.sunsetMins ?: if (twEvening.isPolarNight) 12 * 60 else 19 * 60
        val sunriseMin = twMorning.sunriseMins ?: if (twMorning.isPolarNight) 12 * 60 else 7 * 60

        // DST-safe: set local wall-clock HOUR_OF_DAY/MINUTE directly so spring-forward/fall-back
        // transitions never shift sunrise/sunset by ±1 hour.
        val sunsetDayShift = floor(sunsetMin / 1440.0).toInt()
        val normSunsetMin = ((sunsetMin % 1440) + 1440) % 1440
        val nightStartMs = (anchorDayCal.clone() as Calendar).apply {
            add(Calendar.DAY_OF_YEAR, sunsetDayShift)
            set(Calendar.HOUR_OF_DAY, normSunsetMin / 60)
            set(Calendar.MINUTE, normSunsetMin % 60)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val sunriseDayShift = 1 + floor(sunriseMin / 1440.0).toInt()
        val normSunriseMin = ((sunriseMin % 1440) + 1440) % 1440
        val nightEndCal = (anchorDayCal.clone() as Calendar).apply {
            add(Calendar.DAY_OF_YEAR, sunriseDayShift)
            set(Calendar.HOUR_OF_DAY, normSunriseMin / 60)
            set(Calendar.MINUTE, normSunriseMin % 60)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        var nightEndMs = nightEndCal.timeInMillis
        if (nightEndMs <= nightStartMs) {
            // Check real solar altitude at the crossing midpoint: if the Sun stays above -0.833°
            // (high-latitude summer midnight-sun grazing), return a 0-span; otherwise advance +1 day.
            val midAlt = computeSunAltitudeDeg(latitude, longitude, (nightStartMs + nightEndMs) / 2L)
            if (midAlt > -0.833) {
                return nightStartMs to nightStartMs
            }
            nightEndCal.add(Calendar.DAY_OF_YEAR, 1)
            nightEndMs = nightEndCal.timeInMillis
        }
        return nightStartMs to nightEndMs.coerceAtLeast(nightStartMs + 60L * 60_000L)
    }

    /**
     * Indexes contiguous hourly slots by real UTC epoch-hour (`utcMillis / 3_600_000L`),
     * preserving both occurrences of repeated local hours during fall-back DST (25h night)
     * and distinguishing full 24h polar-night slots.
     */
    fun indexNightSlotsByEpochHour(
        slots: List<HourlyForecast>,
        tz: TimeZone
    ): Map<Long, HourlyForecast> {
        if (slots.isEmpty()) return emptyMap()
        val result = LinkedHashMap<Long, HourlyForecast>(slots.size)
        val cal = Calendar.getInstance(tz)
        var prevEpochHour: Long? = null
        for (slot in slots) {
            val raw = slot.timeFormatted
            val tIdx = raw.indexOf('T')
            if (tIdx < 10 || tIdx + 3 > raw.length) continue
            val year = raw.substring(0, 4).toIntOrNull() ?: continue
            val month = raw.substring(5, 7).toIntOrNull() ?: continue
            val day = raw.substring(8, 10).toIntOrNull() ?: continue
            val hour = raw.substring(tIdx + 1, tIdx + 3).toIntOrNull() ?: continue
            if (month !in 1..12 || day !in 1..31 || hour !in 0..23) continue
            cal.clear()
            cal.set(year, month - 1, day, hour, 0, 0)
            cal.set(Calendar.MILLISECOND, 0)
            var epochHour = Math.floorDiv(cal.timeInMillis, 3_600_000L)
            val prev = prevEpochHour
            if (prev != null && epochHour <= prev) {
                // Fall-back DST: second occurrence of the same local wall-clock hour (e.g. 02:00 CET after 02:00 CEST)
                epochHour = prev + 1L
            }
            result[epochHour] = slot
            prevEpochHour = epochHour
        }
        return result
    }

    fun formatUtcMsInTz(utcMillis: Long, tz: TimeZone): String {
        val c = Calendar.getInstance(tz).apply { timeInMillis = utcMillis }
        val h = c.get(Calendar.HOUR_OF_DAY)
        val m = c.get(Calendar.MINUTE)
        return if (AppStrings.isEn) String.format(AppStrings.locale, "%02d:%02d", h, m)
        else String.format(AppStrings.locale, "%02dh%02d", h, m)
    }

    fun frTowardDirection(dir: String): String = when {
        dir.startsWith("E", ignoreCase = true) || dir.startsWith("O", ignoreCase = true) -> "vers l'$dir"
        else -> "vers le $dir"
    }

    fun frAtDirection(dir: String): String = when {
        dir.startsWith("E", ignoreCase = true) || dir.startsWith("O", ignoreCase = true) -> "à l'$dir"
        else -> "au $dir"
    }

    fun extractHourFromSlot(item: HourlyForecast): Int {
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

    fun magnusDewPointC(tempC: Double, humidityPct: Int): Double {
        val rh = humidityPct.coerceIn(5, 100) / 100.0
        val a = 17.625
        val b = 243.04
        val alpha = ln(rh) + (a * tempC) / (b + tempC)
        return (b * alpha) / (a - alpha)
    }

    fun effectiveSlotOpacity(slot: HourlyForecast): Int {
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
}
