package fr.meteomeru.app.data.repository

import fr.meteomeru.app.data.api.AirQualityResponseDto
import fr.meteomeru.app.data.api.ForecastResponseDto
import fr.meteomeru.app.data.api.MeteoFranceVigilanceService
import fr.meteomeru.app.data.api.Minutely15WeatherDto
import fr.meteomeru.app.data.model.AirQuality
import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.data.model.ClimateArchiveSummary
import fr.meteomeru.app.data.model.CurrentConditions
import fr.meteomeru.app.data.model.DailyForecast
import fr.meteomeru.app.data.model.HourlyForecast
import fr.meteomeru.app.data.model.MeruWeatherReport
import fr.meteomeru.app.data.model.MinutelyRainSlot
import fr.meteomeru.app.data.model.SpaceWeatherInfo
import fr.meteomeru.app.data.model.VigilanceLevel
import fr.meteomeru.app.data.model.WeatherAlert
import fr.meteomeru.app.data.model.WeatherSource
import fr.meteomeru.app.util.AppStrings
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.round
import kotlin.math.roundToInt

/**
 * Pure report assembly, hourly/daily mapping, consensus & model-fusion logic
 * extracted from [WeatherRepository].
 */
internal object WeatherReportAssembler {

    val PARIS_TZ: TimeZone = TimeZone.getTimeZone("Europe/Paris")
    private val CRITICAL_PRECIP_CODES = setOf(56, 57, 66, 67, 71, 73, 75, 77, 85, 86, 95, 96, 99)

    private val FRENCH_DAYS_OF_WEEK = arrayOf(
        "Dimanche", "Lundi", "Mardi", "Mercredi", "Jeudi", "Vendredi", "Samedi"
    )
    private val ENGLISH_DAYS_OF_WEEK = arrayOf(
        "Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday"
    )
    private val FRENCH_MONTHS_SHORT = arrayOf(
        "janv.", "févr.", "mars", "avr.", "mai", "juin",
        "juil.", "août", "sept.", "oct.", "nov.", "déc."
    )
    private val ENGLISH_MONTHS_SHORT = arrayOf(
        "Jan", "Feb", "Mar", "Apr", "May", "Jun",
        "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"
    )

    fun resolveCityTimeZone(location: CityLocation, apiTimezone: String?): TimeZone {
        if (!apiTimezone.isNullOrBlank()) {
            val parsed = TimeZone.getTimeZone(apiTimezone)
            if (parsed.id.equals(apiTimezone, ignoreCase = true) || apiTimezone.equals("GMT", ignoreCase = true) || apiTimezone.equals("UTC", ignoreCase = true)) {
                return parsed
            }
        }
        if (isMetropolitanFrance(location)) {
            return PARIS_TZ
        }
        val approxOffsetHours = round(location.longitude / 15.0).toInt().coerceIn(-12, 14)
        val sign = if (approxOffsetHours >= 0) "+" else ""
        return TimeZone.getTimeZone("GMT$sign$approxOffsetHours")
    }

    fun resolveDailyModelName(
        source: WeatherSource,
        dayIndex: Int,
        isMetropolitanFrance: Boolean,
        usedProbFallback: Boolean = false
    ): String = when (source) {
        WeatherSource.AROME_HD -> {
            if (isMetropolitanFrance) {
                if (usedProbFallback || dayIndex >= 4) AppStrings.tr("Multi-Sources", "Best Match")
                else if (dayIndex <= 1) "AROME HD 1.3 km"
                else "ARPEGE 10 km"
            } else {
                AppStrings.tr("Multi-Sources Global", "Best Match Global")
            }
        }
        WeatherSource.BEST_MATCH -> AppStrings.tr("Multi-Sources", "Best Match")
        WeatherSource.ECMWF -> if (usedProbFallback) AppStrings.tr("Multi-Sources", "Best Match") else "ECMWF IFS 25 km"
    }

    fun computeMagnusDewPoint(tempC: Double, relativeHumidity: Int): Double {
        val rh = relativeHumidity.coerceIn(1, 100) / 100.0
        val a = 17.27
        val b = 237.7
        val gamma = ((a * tempC) / (b + tempC)) + ln(rh)
        val dewPoint = (b * gamma) / (a - gamma)
        return (round(dewPoint * 10.0) / 10.0).coerceAtMost(tempC)
    }

    fun resolveAstronomicalIsDay(
        sunriseIso: String?,
        sunsetIso: String?,
        liveLocalHhMm: String,
        apiIsDay: Int?,
        cityTz: TimeZone = PARIS_TZ
    ): Boolean {
        val astroIsDay = computeIsDayFromSunTimesStatic(sunriseIso, sunsetIso, liveLocalHhMm, cityTz)
        return when {
            astroIsDay != null -> astroIsDay
            apiIsDay != null -> apiIsDay == 1
            else -> {
                val cal = Calendar.getInstance(cityTz)
                cal.get(Calendar.HOUR_OF_DAY) in 7..19
            }
        }
    }

    private fun computeIsDayFromSunTimesStatic(
        sunriseIso: String?,
        sunsetIso: String?,
        localHhMm: String,
        cityTz: TimeZone = PARIS_TZ
    ): Boolean? {
        if (sunriseIso.isNullOrBlank() || sunsetIso.isNullOrBlank()) return null
        val riseMin = parseMinutesFromIsoStatic(sunriseIso, cityTz) ?: return null
        val setMin = parseMinutesFromIsoStatic(sunsetIso, cityTz) ?: return null
        val clean = localHhMm.trim().lowercase().replace('h', ':')
        val parts = clean.split(':')
        val nowH = parts.getOrNull(0)?.toIntOrNull() ?: return null
        val nowM = parts.getOrNull(1)?.take(2)?.toIntOrNull() ?: return null
        if (nowH !in 0..23 || nowM !in 0..59) return null
        val nowMin = nowH * 60 + nowM
        if (riseMin == setMin) return null // Polar day/night: defer to model apiIsDay
        return if (riseMin <= setMin) {
            nowMin in riseMin..setMin
        } else {
            nowMin >= riseMin || nowMin <= setMin
        }
    }

    fun parseMinutesFromIsoStatic(iso: String, cityTz: TimeZone = PARIS_TZ): Int? {
        val trimmed = iso.trim()
        val tIdx = trimmed.indexOf('T')
        if (tIdx >= 0 && tIdx + 6 <= trimmed.length) {
            val h = ((trimmed[tIdx + 1] - '0') * 10) + (trimmed[tIdx + 2] - '0')
            val m = ((trimmed[tIdx + 4] - '0') * 10) + (trimmed[tIdx + 5] - '0')
            if (h in 0..23 && m in 0..59) return h * 60 + m
        }
        val colonOrH = trimmed.lowercase().replace('h', ':')
        if (colonOrH.length >= 4 && colonOrH.contains(':')) {
            val parts = colonOrH.split(':')
            val h = parts.getOrNull(0)?.toIntOrNull()
            val m = parts.getOrNull(1)?.take(2)?.toIntOrNull()
            if (h != null && m != null && h in 0..23 && m in 0..59) return h * 60 + m
        }
        val epochSec = trimmed.toLongOrNull()
        if (epochSec != null && epochSec > 100_000_000L) {
            val offsetMs = cityTz.getOffset(epochSec * 1000L)
            val localSec = ((epochSec + offsetMs / 1000L) % 86400L + 86400L) % 86400L
            return (localSec / 60L).toInt()
        }
        return null
    }

    fun isMetropolitanFrance(location: CityLocation): Boolean {
        if (location.isDefault) return true
        val cc = location.countryCode.trim().uppercase(Locale.ROOT)
        if (cc.isNotEmpty() && cc !in setOf("FR", "MC", "AD")) return false
        if (location.id.startsWith("int_") || location.region == "Outre-Mer") return false
        val deptLower = "${location.department} ${location.region}".lowercase(Locale.FRANCE)
        val nonFrenchMarkers = listOf(
            "royaume-uni", "angleterre", "england", "united kingdom",
            "belgique", "belgium", "suisse", "switzerland",
            "italie", "italy", "espagne", "spain", "allemagne", "germany",
            "luxembourg", "pays-bas", "netherlands"
        )
        if (nonFrenchMarkers.any { deptLower.contains(it) }) return false
        val inFranceBounds = location.latitude in 41.2..51.3 && location.longitude in -5.3..9.8
        if (!inFranceBounds) return false
        if (location.isGps && location.latitude > 50.1 && location.longitude < 1.5) return false
        val hasFrenchDept = MeteoFranceVigilanceService.resolveDepartmentCode(location)
            ?.let { !it.startsWith("97") && it != "AND" } == true
        if (hasFrenchDept) return true
        val hasFrenchPostal = location.postalCode.length == 5 &&
            location.postalCode.all { it.isDigit() } &&
            !location.postalCode.startsWith("97")
        return hasFrenchPostal || location.isGps
    }

    fun buildReportFromDtos(
        location: CityLocation,
        source: WeatherSource,
        lat: Double,
        lon: Double,
        forecastDto: ForecastResponseDto,
        probDto: ForecastResponseDto?,
        plateauDto: ForecastResponseDto? = null,
        aqiDto: AirQualityResponseDto?,
        isFromCache: Boolean,
        cacheTimestamp: Long?,
        remoteOfficialAlerts: List<WeatherAlert>? = null,
        spaceWeather: SpaceWeatherInfo = SpaceWeatherInfo(),
        climateArchive: ClimateArchiveSummary? = null
    ): MeruWeatherReport {
        val currentDto = forecastDto.current
        val hourlyDto = forecastDto.hourly
        val dailyDto = forecastDto.daily

        val isFrenchCity = isMetropolitanFrance(location)
        val cityTz = resolveCityTimeZone(location, forecastDto.timezone ?: probDto?.timezone)
        val timeColonFmt = SimpleDateFormat("HH:mm", Locale.ROOT).apply { timeZone = cityTz }
        val timeHFmt = SimpleDateFormat(if (AppStrings.isEn) "HH:mm" else "HH'h'mm", AppStrings.locale).apply { timeZone = cityTz }
        val isoHourFmt = SimpleDateFormat("yyyy-MM-dd'T'HH", Locale.US).apply { timeZone = cityTz }

        val liveDate = Date()
        val effectiveDate = if (isFromCache && cacheTimestamp != null) Date(cacheTimestamp) else liveDate
        val liveLocalHhMm = timeColonFmt.format(liveDate)
        val todayIsoDate = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = cityTz }.format(liveDate)
        val nowTimeFormatted = liveLocalHhMm

        val liveCityIsoHour = isoHourFmt.format(liveDate)
        val dtoIsoHour = currentDto?.time?.substringBefore(":") ?: ""
        val probHourlyIdxByTime = HashMap<String, Int>(probDto?.hourly?.time?.size ?: 0)
        val pHourlyTimesInit = probDto?.hourly?.time
        if (pHourlyTimesInit != null) {
            for (pIdx in pHourlyTimesInit.indices) {
                val pt = pHourlyTimesInit.getOrNull(pIdx) ?: continue
                probHourlyIdxByTime.putIfAbsent(pt, pIdx)
            }
        }
        val hourlyTimesList = hourlyDto?.time ?: emptyList()
        val liveIdx = hourlyTimesList.indexOfFirst { it?.startsWith(liveCityIsoHour) == true }

        val startHourIndex = if (liveIdx >= 0) {
            liveIdx
        } else if (dtoIsoHour.isNotEmpty()) {
            val foundDto = hourlyTimesList.indexOfFirst { it?.startsWith(dtoIsoHour) == true }
            if (foundDto >= 0) foundDto else 0
        } else {
            0
        }
        val startHourIso = hourlyTimesList.getOrNull(startHourIndex)
        val startProbIdx = startHourIso?.let { probHourlyIdxByTime[it] } ?: startHourIndex

        val useHourlyForStaleCache = isFromCache && cacheTimestamp != null &&
            (System.currentTimeMillis() - cacheTimestamp) > 45L * 60_000L && liveIdx >= 0

        val tempVal = (if (useHourlyForStaleCache) hourlyDto?.temperature?.getOrNull(startHourIndex) else null)
            ?: currentDto?.temperature ?: probDto?.current?.temperature ?: 15.0
        val humVal = (if (useHourlyForStaleCache) hourlyDto?.relativeHumidity?.getOrNull(startHourIndex) else null)
            ?: currentDto?.relativeHumidity ?: probDto?.current?.relativeHumidity ?: 65
        val rawDewPoint = (if (useHourlyForStaleCache) hourlyDto?.dewPoint?.getOrNull(startHourIndex) ?: probDto?.hourly?.dewPoint?.getOrNull(startProbIdx) else null)
            ?: currentDto?.dewPoint
            ?: probDto?.current?.dewPoint
            ?: computeMagnusDewPoint(tempVal, humVal)
        val calculatedDewPoint = rawDewPoint.coerceAtMost(tempVal)
        val rawVisibility = (if (useHourlyForStaleCache) hourlyDto?.visibility?.getOrNull(startHourIndex) ?: probDto?.hourly?.visibility?.getOrNull(startProbIdx) else null)
            ?: currentDto?.visibility
            ?: probDto?.current?.visibility
            ?: hourlyDto?.visibility?.getOrNull(startHourIndex)
            ?: probDto?.hourly?.visibility?.getOrNull(startProbIdx)
        val isVisibilityAvailable = rawVisibility != null && rawVisibility > 0.0
        val visibilityVal = rawVisibility?.takeIf { it > 0.0 } ?: 10000.0
        val windSpeedVal = (if (useHourlyForStaleCache) hourlyDto?.windSpeed?.getOrNull(startHourIndex) else null)
            ?: currentDto?.windSpeed ?: probDto?.current?.windSpeed ?: 0.0
        val windGustsVal = maxOf(
            windSpeedVal,
            (if (useHourlyForStaleCache) hourlyDto?.windGusts?.getOrNull(startHourIndex) else null)
                ?: currentDto?.windGusts ?: probDto?.current?.windGusts ?: windSpeedVal
        )
        val resolvedApparentTemp = if (useHourlyForStaleCache) {
            val vaporPressure = (humVal / 100.0) * 6.105 * exp(17.27 * tempVal / (237.7 + tempVal))
            round((tempVal + 0.33 * vaporPressure - 0.70 * (windSpeedVal / 3.6) - 4.0) * 10.0) / 10.0
        } else {
            currentDto?.apparentTemperature ?: probDto?.current?.apparentTemperature ?: tempVal
        }
        val resolvedStationSurfacePressure = (if (useHourlyForStaleCache) hourlyDto?.surfacePressure?.getOrNull(startHourIndex) ?: probDto?.hourly?.surfacePressure?.getOrNull(startProbIdx) else null)
            ?: currentDto?.surfacePressure
            ?: probDto?.current?.surfacePressure
        val resolvedSeaLevelPressure = (if (useHourlyForStaleCache) hourlyDto?.pressureMsl?.getOrNull(startHourIndex) ?: probDto?.hourly?.pressureMsl?.getOrNull(startProbIdx) else null)
            ?: currentDto?.pressureMsl
            ?: probDto?.current?.pressureMsl
            ?: resolvedStationSurfacePressure
            ?: 1015.0
        val resolvedSurfacePressure = resolvedSeaLevelPressure

        val todayDailyIndex = run {
            val times = dailyDto?.time ?: probDto?.daily?.time ?: emptyList()
            val match = times.indexOfFirst { it?.startsWith(todayIsoDate) == true }
            if (match >= 0) match else 0
        }
        val todaySunriseIso = dailyDto?.sunrise?.getOrNull(todayDailyIndex)?.takeIf { it.isNotBlank() }
            ?: probDto?.daily?.sunrise?.getOrNull(todayDailyIndex)?.takeIf { it.isNotBlank() }
            ?: dailyDto?.sunrise?.firstOrNull { !it.isNullOrBlank() }
            ?: probDto?.daily?.sunrise?.firstOrNull { !it.isNullOrBlank() }
        val todaySunsetIso = dailyDto?.sunset?.getOrNull(todayDailyIndex)?.takeIf { it.isNotBlank() }
            ?: probDto?.daily?.sunset?.getOrNull(todayDailyIndex)?.takeIf { it.isNotBlank() }
            ?: dailyDto?.sunset?.firstOrNull { !it.isNullOrBlank() }
            ?: probDto?.daily?.sunset?.firstOrNull { !it.isNullOrBlank() }

        val resolvedIsDay = run {
            val hourlyIsDayAtStart = hourlyDto?.isDay?.getOrNull(startHourIndex)
                ?: probDto?.hourly?.isDay?.getOrNull(startProbIdx)
            val apiCurrentIsDay = if (isFromCache && hourlyIsDayAtStart != null) {
                hourlyIsDayAtStart
            } else {
                currentDto?.isDay ?: probDto?.current?.isDay ?: hourlyIsDayAtStart
            }
            resolveAstronomicalIsDay(
                sunriseIso = todaySunriseIso,
                sunsetIso = todaySunsetIso,
                liveLocalHhMm = liveLocalHhMm,
                apiIsDay = apiCurrentIsDay,
                cityTz = cityTz
            )
        }

        val hourlyStartPrecip = hourlyDto?.precipitation?.getOrNull(startHourIndex)
            ?: probDto?.hourly?.precipitation?.getOrNull(startProbIdx)
            ?: 0.0
        val rawCurrentPrecip = if (useHourlyForStaleCache) {
            hourlyStartPrecip
        } else {
            currentDto?.precipitation ?: probDto?.current?.precipitation ?: hourlyStartPrecip
        }
        val hourlyStartCode = hourlyDto?.weatherCode?.getOrNull(startHourIndex)
            ?: probDto?.hourly?.weatherCode?.getOrNull(startProbIdx)
        val rawCurrentCode = if (useHourlyForStaleCache && hourlyStartCode != null) {
            hourlyStartCode
        } else {
            val cCode = currentDto?.weatherCode ?: probDto?.current?.weatherCode ?: 1
            if (cCode in 0..3 && hourlyStartCode != null && (hourlyStartCode in 51..67 || hourlyStartCode in 80..82) && rawCurrentPrecip >= 0.1) {
                hourlyStartCode
            } else {
                cCode
            }
        }
        val currentStartProbRaw = probDto?.hourly?.precipitationProbability?.getOrNull(startProbIdx)
            ?: hourlyDto?.precipitationProbability?.getOrNull(startHourIndex)
        val currentStartProb = currentStartProbRaw ?: 0
        val coherentCurrentCode = harmonizeWeatherCodeWithRain(
            rawCode = rawCurrentCode,
            precipMm = rawCurrentPrecip,
            probPercent = currentStartProb,
            hasProbData = currentStartProbRaw != null || source != WeatherSource.ECMWF,
            temperatureC = tempVal
        )

        val rawSoilTemp = currentDto?.soilTemperature0to7cm
            ?: probDto?.current?.soilTemperature0to7cm
            ?: probDto?.hourly?.soilTemperature0to7cm?.getOrNull(startProbIdx)
            ?: hourlyDto?.soilTemperature0to7cm?.getOrNull(startHourIndex)
        val soilTempVal = rawSoilTemp ?: round((tempVal - 1.1) * 10.0) / 10.0

        val todayPrecipSum = dailyDto?.precipitationSum?.getOrNull(todayDailyIndex)
            ?: probDto?.daily?.precipitationSum?.getOrNull(todayDailyIndex)
            ?: dailyDto?.precipitationSum?.firstOrNull()
            ?: probDto?.daily?.precipitationSum?.firstOrNull()
            ?: 0.0

        val rawSoilMoisture = currentDto?.soilMoisture0to7cm
            ?: probDto?.current?.soilMoisture0to7cm
            ?: probDto?.hourly?.soilMoisture0to7cm?.getOrNull(startProbIdx)
            ?: hourlyDto?.soilMoisture0to7cm?.getOrNull(startHourIndex)
        val isSoilTelemetryEstimated = rawSoilTemp == null || rawSoilMoisture == null
        val soilMoistureVal = rawSoilMoisture ?: when {
            todayPrecipSum >= 12.0 || rawCurrentPrecip >= 1.5 -> 0.39
            todayPrecipSum >= 3.0 || rawCurrentPrecip >= 0.3 || humVal >= 88 -> 0.29
            humVal >= 72 -> 0.23
            else -> 0.16
        }

        val past12hStart = (startHourIndex - 12).coerceAtLeast(0)
        val recentHourlyMaxGust = ((past12hStart..startHourIndex).mapNotNull { idx ->
            val hIso = hourlyTimesList.getOrNull(idx)
            val pIdx = hIso?.let { probHourlyIdxByTime[it] } ?: idx
            maxOf(
                hourlyDto?.windGusts?.getOrNull(idx) ?: 0.0,
                probDto?.hourly?.windGusts?.getOrNull(pIdx) ?: 0.0
            )
        }.maxOrNull() ?: 0.0)
        val past12hMaxGustsVal = maxOf(windGustsVal, recentHourlyMaxGust)

        val valleyElev = (forecastDto.elevation?.toInt() ?: if (location.isDefault) 100 else 0).coerceAtLeast(0)
        val apiPlateauTemp = plateauDto?.current?.temperature
        val rawPlateauElev = plateauDto?.elevation?.toInt()
        val hasLivePlateauProbe = apiPlateauTemp != null && rawPlateauElev != null && rawPlateauElev > valleyElev + 20
        val plateauElev = if (hasLivePlateauProbe) rawPlateauElev else valleyElev
        val resolvedPlateauTemp = if (hasLivePlateauProbe && apiPlateauTemp != null) {
            round(apiPlateauTemp * 10.0) / 10.0
        } else {
            tempVal
        }
        val resolvedPlateauVisibility = if (hasLivePlateauProbe) {
            plateauDto?.current?.visibility ?: visibilityVal
        } else {
            visibilityVal
        }

        val rawWindDirection = (if (useHourlyForStaleCache) hourlyDto?.windDirection?.getOrNull(startHourIndex) ?: probDto?.hourly?.windDirection?.getOrNull(startProbIdx) else null)
            ?: currentDto?.windDirection
            ?: probDto?.current?.windDirection
            ?: hourlyDto?.windDirection?.getOrNull(startHourIndex)
            ?: probDto?.hourly?.windDirection?.getOrNull(startProbIdx)
        val isWindDirectionAvailable = rawWindDirection != null

        val currentConditions = CurrentConditions(
            temperature = tempVal,
            apparentTemperature = resolvedApparentTemp,
            humidity = humVal,
            windSpeed = windSpeedVal,
            windGusts = windGustsVal,
            windDirection = rawWindDirection ?: 0,
            precipitation = rawCurrentPrecip,
            weatherCode = coherentCurrentCode,
            surfacePressure = resolvedSurfacePressure,
            isDay = resolvedIsDay,
            timeFormatted = nowTimeFormatted,
            dewPoint = calculatedDewPoint,
            visibilityMeters = visibilityVal,
            soilTemperature0to7cm = soilTempVal,
            soilMoisture0to7cm = soilMoistureVal,
            past12hMaxGusts = past12hMaxGustsVal,
            valleyElevationMeters = valleyElev,
            plateauElevationMeters = plateauElev,
            plateauTemperature = resolvedPlateauTemp,
            plateauVisibilityMeters = resolvedPlateauVisibility,
            hasLivePlateauProbe = hasLivePlateauProbe,
            isSoilTelemetryEstimated = isSoilTelemetryEstimated,
            isVisibilityAvailable = isVisibilityAvailable,
            isWindDirectionAvailable = isWindDirectionAvailable,
            stationElevationM = valleyElev,
            stationSurfacePressureHpa = resolvedStationSurfacePressure ?: resolvedSurfacePressure
        )

        val airQuality = if (aqiDto?.current != null && aqiDto.current.europeanAqi != null) {
            val curAqi = aqiDto.current
            val isStaleDaytimeUv = useHourlyForStaleCache && resolvedIsDay
            val isUvAvailable = !resolvedIsDay || (!isStaleDaytimeUv && curAqi.uvIndex != null)
            val effectiveUv = if (resolvedIsDay && isUvAvailable) (curAqi.uvIndex ?: 0.0) else 0.0
            AirQuality.fromEaqi(
                eaqi = curAqi.europeanAqi,
                pm25 = curAqi.pm25 ?: 0.0,
                pm10 = curAqi.pm10 ?: 0.0,
                no2 = curAqi.no2 ?: 0.0,
                o3 = curAqi.o3 ?: 0.0,
                so2 = curAqi.so2 ?: 0.0,
                uv = effectiveUv,
                alderPollen = curAqi.alderPollen,
                birchPollen = curAqi.birchPollen,
                grassPollen = curAqi.grassPollen,
                mugwortPollen = curAqi.mugwortPollen,
                olivePollen = curAqi.olivePollen,
                ragweedPollen = curAqi.ragweedPollen,
                isAvailable = true,
                isUvAvailable = isUvAvailable
            )
        } else {
            val curAqi = aqiDto?.current
            val isStaleDaytimeUv = useHourlyForStaleCache && resolvedIsDay
            val rawUv = if (!resolvedIsDay) 0.0 else if (isStaleDaytimeUv) null else curAqi?.uvIndex
            val isUvAvailable = !resolvedIsDay || rawUv != null
            val fallbackUv = rawUv ?: 0.0
            AirQuality.unavailable().copy(
                uvIndex = fallbackUv,
                isUvAvailable = isUvAvailable,
                alderPollen = curAqi?.alderPollen,
                birchPollen = curAqi?.birchPollen,
                grassPollen = curAqi?.grassPollen,
                mugwortPollen = curAqi?.mugwortPollen,
                olivePollen = curAqi?.olivePollen,
                ragweedPollen = curAqi?.ragweedPollen
            )
        }

        val hourlyList = mutableListOf<HourlyForecast>()
        val hourlyByDate = HashMap<String, MutableList<HourlyForecast>>(4)
        val hourlyTimes = hourlyDto?.time ?: emptyList()
        val probHourlyList = probDto?.hourly?.precipitationProbability ?: hourlyDto?.precipitationProbability

        val probHourlyByTime = HashMap<String, Int>(hourlyTimes.size)
        val probIsDayByTime = HashMap<String, Int>(hourlyTimes.size)
        val probCloudByTime = HashMap<String, Int>(hourlyTimes.size)
        val probCloudLowByTime = HashMap<String, Int>(hourlyTimes.size)
        val probCloudMidByTime = HashMap<String, Int>(hourlyTimes.size)
        val probCloudHighByTime = HashMap<String, Int>(hourlyTimes.size)
        val probDewPointByTime = HashMap<String, Double>(hourlyTimes.size)
        val probVisibilityByTime = HashMap<String, Double>(hourlyTimes.size)
        val probPressureMslByTime = HashMap<String, Double>(hourlyTimes.size)
        val probWindDirectionByTime = HashMap<String, Int>(hourlyTimes.size)
        val probTimes = probDto?.hourly?.time
        val probValues = probDto?.hourly?.precipitationProbability
        val probIsDayValues = probDto?.hourly?.isDay
        val probCloudValues = probDto?.hourly?.cloudCover
        val probCloudLowValues = probDto?.hourly?.cloudCoverLow
        val probCloudMidValues = probDto?.hourly?.cloudCoverMid
        val probCloudHighValues = probDto?.hourly?.cloudCoverHigh
        val probDewPointValues = probDto?.hourly?.dewPoint
        val probVisibilityValues = probDto?.hourly?.visibility
        val probPressureMslValues = probDto?.hourly?.pressureMsl
        val probWindDirectionValues = probDto?.hourly?.windDirection
        if (probTimes != null) {
            for (idx in probTimes.indices) {
                val t = probTimes.getOrNull(idx) ?: continue
                probValues?.getOrNull(idx)?.let { probHourlyByTime[t] = it }
                probIsDayValues?.getOrNull(idx)?.let { probIsDayByTime[t] = it }
                probCloudValues?.getOrNull(idx)?.let { probCloudByTime[t] = it }
                probCloudLowValues?.getOrNull(idx)?.let { probCloudLowByTime[t] = it }
                probCloudMidValues?.getOrNull(idx)?.let { probCloudMidByTime[t] = it }
                probCloudHighValues?.getOrNull(idx)?.let { probCloudHighByTime[t] = it }
                probDewPointValues?.getOrNull(idx)?.let { probDewPointByTime[t] = it }
                probVisibilityValues?.getOrNull(idx)?.let { probVisibilityByTime[t] = it }
                probPressureMslValues?.getOrNull(idx)?.let { probPressureMslByTime[t] = it }
                probWindDirectionValues?.getOrNull(idx)?.let { probWindDirectionByTime[t] = it }
            }
        }

        val riseMin = todaySunriseIso?.let { parseMinutesFromIsoStatic(it, cityTz) }
        val setMin = todaySunsetIso?.let { parseMinutesFromIsoStatic(it, cityTz) }
        val hasValidTodaySun = riseMin != null && setMin != null && riseMin != setMin

        val sunDateSource = dailyDto?.time ?: probDto?.daily?.time ?: emptyList()
        val sunTimesByDate = HashMap<String, Pair<Int, Int>>(sunDateSource.size)
        for (dIdx in sunDateSource.indices) {
            val dKey = sunDateSource.getOrNull(dIdx)?.take(10) ?: continue
            val sr = (dailyDto?.sunrise?.getOrNull(dIdx) ?: probDto?.daily?.sunrise?.getOrNull(dIdx))
                ?.let { parseMinutesFromIsoStatic(it, cityTz) }
            val ss = (dailyDto?.sunset?.getOrNull(dIdx) ?: probDto?.daily?.sunset?.getOrNull(dIdx))
                ?.let { parseMinutesFromIsoStatic(it, cityTz) }
            if (sr != null && ss != null && sr != ss) {
                sunTimesByDate[dKey] = sr to ss
            }
        }

        for (i in startHourIndex until hourlyTimes.size) {
            if (i - startHourIndex >= 72) break
            val isoTime = hourlyTimes.getOrNull(i) ?: continue
            val hourLabel = formatHourLabel(isoTime, cityTz)
            val rawProbNullable = probHourlyByTime[isoTime] ?: probHourlyList?.getOrNull(i)
            val rawProb = rawProbNullable ?: 0
            val precip = hourlyDto?.precipitation?.getOrNull(i) ?: 0.0
            val temp = hourlyDto?.temperature?.getOrNull(i) ?: 15.0
            val rawCode = hourlyDto?.weatherCode?.getOrNull(i) ?: 1
            val wind = hourlyDto?.windSpeed?.getOrNull(i) ?: 12.0
            val gusts = maxOf(wind, hourlyDto?.windGusts?.getOrNull(i) ?: (wind * 1.3))
            val hum = hourlyDto?.relativeHumidity?.getOrNull(i) ?: 65
            val rawHourIsDay = hourlyDto?.isDay?.getOrNull(i) ?: probIsDayByTime[isoTime]
            val hourMin = parseMinutesFromIsoStatic(isoTime, cityTz)
            val slotSun = sunTimesByDate[isoTime.take(10)]
                ?: if (hasValidTodaySun && riseMin != null && setMin != null) riseMin to setMin else null
            val astroHourIsDay = if (slotSun != null && hourMin != null) {
                val (slotRise, slotSet) = slotSun
                if (slotSet > slotRise) {
                    hourMin in slotRise..slotSet
                } else {
                    hourMin >= slotRise || hourMin <= slotSet
                }
            } else null

            val isDay = when {
                astroHourIsDay != null -> astroHourIsDay
                rawHourIsDay != null -> rawHourIsDay == 1
                else -> {
                    val hNum = hourLabel.substringBefore("h").substringBefore(":").toIntOrNull() ?: 12
                    hNum in 8..18
                }
            }

            val code = harmonizeWeatherCodeWithRain(
                rawCode = rawCode,
                precipMm = precip,
                probPercent = rawProb,
                hasProbData = rawProbNullable != null || source != WeatherSource.ECMWF,
                temperatureC = temp
            )
            val prob = harmonizeRainProbability(
                rawProb = rawProb,
                precipMm = precip,
                effectiveCode = code
            )

            val surfPressure = hourlyDto?.pressureMsl?.getOrNull(i)
                ?: probPressureMslByTime[isoTime]
                ?: hourlyDto?.surfacePressure?.getOrNull(i)
                ?: probHourlyIdxByTime[isoTime]?.let { probDto?.hourly?.surfacePressure?.getOrNull(it) }
                ?: currentConditions.surfacePressure

            val cloudCoverVal = hourlyDto?.cloudCover?.getOrNull(i)
                ?: probCloudByTime[isoTime]
                ?: probDto?.hourly?.cloudCover?.getOrNull(i)
            val cloudLowVal = hourlyDto?.cloudCoverLow?.getOrNull(i) ?: probCloudLowByTime[isoTime]
            val cloudMidVal = hourlyDto?.cloudCoverMid?.getOrNull(i) ?: probCloudMidByTime[isoTime]
            val cloudHighVal = hourlyDto?.cloudCoverHigh?.getOrNull(i) ?: probCloudHighByTime[isoTime]
            val dewPointVal = hourlyDto?.dewPoint?.getOrNull(i) ?: probDewPointByTime[isoTime]
            val slotVisVal = hourlyDto?.visibility?.getOrNull(i) ?: probVisibilityByTime[isoTime]
            val windDirVal = hourlyDto?.windDirection?.getOrNull(i) ?: probWindDirectionByTime[isoTime]

            val slot = HourlyForecast(
                timeFormatted = isoTime,
                hourLabel = hourLabel,
                temperature = temp,
                precipitationProbability = prob,
                precipitationAmount = precip,
                weatherCode = code,
                windSpeed = wind,
                windGusts = gusts,
                humidity = hum,
                isDay = isDay,
                surfacePressure = surfPressure,
                cloudCoverPercent = cloudCoverVal?.coerceIn(0, 100),
                cloudCoverLowPercent = cloudLowVal?.coerceIn(0, 100),
                cloudCoverMidPercent = cloudMidVal?.coerceIn(0, 100),
                cloudCoverHighPercent = cloudHighVal?.coerceIn(0, 100),
                dewPoint = dewPointVal,
                visibilityMeters = slotVisVal?.takeIf { it > 0.0 },
                windDirection = windDirVal
            )
            if (hourlyList.size < 28) {
                hourlyList.add(slot)
            }
            if (isoTime.length >= 10) {
                val dateKey = isoTime.substring(0, 10)
                hourlyByDate.getOrPut(dateKey) { ArrayList(24) }.add(slot)
            }
        }

        val dailyList = mutableListOf<DailyForecast>()
        val dailyTimes = if ((dailyDto?.time?.size ?: 0) >= 7) {
            dailyDto?.time ?: emptyList()
        } else {
            probDto?.daily?.time ?: dailyDto?.time ?: emptyList()
        }
        val dailyIdxByDate = HashMap<String, Int>(dailyDto?.time?.size ?: 0)
        val dTimes = dailyDto?.time
        if (dTimes != null) {
            for (idx in dTimes.indices) {
                val d = dTimes.getOrNull(idx) ?: continue
                dailyIdxByDate.putIfAbsent(d, idx)
            }
        }
        val probDailyIdxByDate = HashMap<String, Int>(dailyTimes.size)
        val pDailyTimes = probDto?.daily?.time
        if (pDailyTimes != null) {
            for (idx in pDailyTimes.indices) {
                val d = pDailyTimes.getOrNull(idx) ?: continue
                probDailyIdxByDate.putIfAbsent(d, idx)
            }
        }

        val hTimesAll = hourlyDto?.time ?: probDto?.hourly?.time ?: emptyList()
        val hourlyIdxByIsoPrefix = HashMap<String, Int>(hTimesAll.size)
        for (hIdx in hTimesAll.indices) {
            val ht = hTimesAll[hIdx]
            if (ht != null && ht.length >= 16) {
                hourlyIdxByIsoPrefix.putIfAbsent(ht.substring(0, 16), hIdx)
            }
        }

        val dailyLoopStart = todayDailyIndex.coerceIn(0, (dailyTimes.size - 1).coerceAtLeast(0))
        for (i in dailyLoopStart until dailyTimes.size) {
            if (dailyList.size >= 7) break
            val dayOffset = i - dailyLoopStart
            val isoDate = dailyTimes.getOrNull(i) ?: continue
            val (dayOfWeek, dateLabel) = formatDailyDate(isoDate, cityTz)
            val dIdx = dailyIdxByDate[isoDate]
            val pIdx = probDailyIdxByDate[isoDate]
            val dayHours = hourlyByDate[isoDate]
            val rawDailyTMax = dIdx?.let { dailyDto?.temperatureMax?.getOrNull(it) }
            val rawTMax = rawDailyTMax
                ?: pIdx?.let { probDto?.daily?.temperatureMax?.getOrNull(it) }
                ?: dayHours?.maxOfOrNull { it.temperature }
                ?: tempVal
            val rawTMin = dIdx?.let { dailyDto?.temperatureMin?.getOrNull(it) }
                ?: pIdx?.let { probDto?.daily?.temperatureMin?.getOrNull(it) }
                ?: dayHours?.minOfOrNull { it.temperature }
                ?: tempVal
            val tMax = maxOf(rawTMax, rawTMin)
            val tMin = minOf(rawTMax, rawTMin)
            val rawProbMax = pIdx?.let { probDto?.daily?.precipitationProbabilityMax?.getOrNull(it) }
                ?: dIdx?.let { dailyDto?.precipitationProbabilityMax?.getOrNull(it) }
                ?: dayHours?.maxOfOrNull { it.precipitationProbability }
                ?: 0
            val precipSum = dIdx?.let { dailyDto?.precipitationSum?.getOrNull(it) }
                ?: pIdx?.let { probDto?.daily?.precipitationSum?.getOrNull(it) }
                ?: dayHours?.sumOf { it.precipitationAmount }
                ?: 0.0
            val wMax = dIdx?.let { dailyDto?.windSpeedMax?.getOrNull(it) }
                ?: pIdx?.let { probDto?.daily?.windSpeedMax?.getOrNull(it) }
                ?: dayHours?.maxOfOrNull { it.windSpeed }
                ?: windSpeedVal
            val gMax = dIdx?.let { dailyDto?.windGustsMax?.getOrNull(it) }
                ?: pIdx?.let { probDto?.daily?.windGustsMax?.getOrNull(it) }
                ?: dayHours?.maxOfOrNull { it.windGusts }
                ?: (wMax * 1.4)
            val rawCode = dIdx?.let { dailyDto?.weatherCode?.getOrNull(it) }
                ?: pIdx?.let { probDto?.daily?.weatherCode?.getOrNull(it) }
                ?: dayHours?.maxByOrNull { it.precipitationAmount }?.weatherCode
                ?: 3
            val sunrise = formatTimeFromIso(
                dIdx?.let { dailyDto?.sunrise?.getOrNull(it)?.takeIf { s -> s.isNotBlank() } }
                    ?: pIdx?.let { probDto?.daily?.sunrise?.getOrNull(it) }
                    ?: "",
                cityTz
            )
            val sunset = formatTimeFromIso(
                dIdx?.let { dailyDto?.sunset?.getOrNull(it)?.takeIf { s -> s.isNotBlank() } }
                    ?: pIdx?.let { probDto?.daily?.sunset?.getOrNull(it) }
                    ?: "",
                cityTz
            )
            val rawUv = dIdx?.let { dailyDto?.uvIndexMax?.getOrNull(it) }
                ?: pIdx?.let { probDto?.daily?.uvIndexMax?.getOrNull(it) }
            val isUvMaxAvailable = rawUv != null
            val uv = rawUv ?: 0.0

            val isCriticalDailyCode = rawCode in CRITICAL_PRECIP_CODES
            val isSnowCode = rawCode in 71..77 || rawCode in 85..86
            val isRainCode = rawCode in 51..67 || rawCode in 80..82 || rawCode in 95..99
            val isPrecipCode = isRainCode || isSnowCode
            val hasDailyPopData = pIdx?.let { probDto?.daily?.precipitationProbabilityMax?.getOrNull(it) } != null ||
                dIdx?.let { dailyDto?.precipitationProbabilityMax?.getOrNull(it) } != null ||
                source != WeatherSource.ECMWF
            val (effectiveCode, effectiveProbMax) = when {
                !isCriticalDailyCode && hasDailyPopData && isPrecipCode && rawProbMax < 25 && precipSum < 0.25 -> 3 to rawProbMax
                isPrecipCode || precipSum >= 0.3 -> {
                    val coherentProb = maxOf(
                        rawProbMax,
                        when {
                            precipSum >= 5.0 -> 80
                            precipSum >= 2.0 -> 60
                            precipSum >= 0.5 -> 40
                            else -> 25
                        }
                    )
                    val promotedCode = when {
                        isPrecipCode -> rawCode
                        tMax <= 0.5 -> 71
                        else -> 61
                    }
                    promotedCode to coherentProb
                }
                else -> rawCode to rawProbMax
            }

            val mIdx = hourlyIdxByIsoPrefix["${isoDate}T08:00"] ?: -1
            val aIdx = hourlyIdxByIsoPrefix["${isoDate}T14:00"] ?: -1
            val eIdx = hourlyIdxByIsoPrefix["${isoDate}T20:00"] ?: -1

            fun resolveSlotTemp(hIdx: Int): Double? {
                if (hIdx < 0) return null
                val iso = hTimesAll.getOrNull(hIdx)
                return hourlyDto?.temperature?.getOrNull(hIdx)
                    ?: iso?.let { probHourlyIdxByTime[it] }?.let { probDto?.hourly?.temperature?.getOrNull(it) }
            }
            fun resolveSlotHarmonizedCode(hIdx: Int): Int? {
                if (hIdx < 0) return null
                val iso = hTimesAll.getOrNull(hIdx)
                val pHIdx = iso?.let { probHourlyIdxByTime[it] } ?: hIdx
                val c = hourlyDto?.weatherCode?.getOrNull(hIdx)
                    ?: probDto?.hourly?.weatherCode?.getOrNull(pHIdx)
                    ?: return null
                val pMm = hourlyDto?.precipitation?.getOrNull(hIdx)
                    ?: probDto?.hourly?.precipitation?.getOrNull(pHIdx)
                    ?: 0.0
                val pPctRaw = iso?.let { probHourlyByTime[it] }
                    ?: probDto?.hourly?.precipitationProbability?.getOrNull(pHIdx)
                    ?: hourlyDto?.precipitationProbability?.getOrNull(hIdx)
                val slotTemp = hourlyDto?.temperature?.getOrNull(hIdx)
                    ?: iso?.let { probHourlyIdxByTime[it] }?.let { probDto?.hourly?.temperature?.getOrNull(it) }
                return harmonizeWeatherCodeWithRain(
                    rawCode = c,
                    precipMm = pMm,
                    probPercent = pPctRaw ?: 0,
                    hasProbData = pPctRaw != null,
                    temperatureC = slotTemp
                )
            }

            val mTemp = resolveSlotTemp(mIdx)
            val aTemp = resolveSlotTemp(aIdx)
            val eTemp = resolveSlotTemp(eIdx)

            val mCode = resolveSlotHarmonizedCode(mIdx)
            val aCode = resolveSlotHarmonizedCode(aIdx)
            val eCode = resolveSlotHarmonizedCode(eIdx)

            val baseReliability = when (source) {
                WeatherSource.AROME_HD -> when (dayOffset) {
                    0 -> 96
                    1 -> 92
                    2 -> 86
                    3 -> 80
                    4 -> 74
                    5 -> 69
                    else -> 64
                }
                WeatherSource.ECMWF -> when (dayOffset) {
                    0 -> 94
                    1 -> 91
                    2 -> 88
                    3 -> 84
                    4 -> 79
                    5 -> 74
                    else -> 69
                }
                WeatherSource.BEST_MATCH -> when (dayOffset) {
                    0 -> 95
                    1 -> 91
                    2 -> 87
                    3 -> 82
                    4 -> 77
                    5 -> 72
                    else -> 67
                }
            }
            val regimePenalty = when {
                effectiveCode in 95..99 -> 8
                effectiveCode in CRITICAL_PRECIP_CODES || effectiveCode in 80..86 -> 5
                effectiveCode in 51..65 -> 2
                else -> 0
            } + when {
                gMax >= 65.0 -> 4
                gMax >= 45.0 -> 2
                else -> 0
            } + if (effectiveProbMax in 30..70) 3 else 0

            val pDailyTMax = pIdx?.let { probDto?.daily?.temperatureMax?.getOrNull(it) }
            val pDailyPrecip = pIdx?.let { probDto?.daily?.precipitationSum?.getOrNull(it) }
            val dDailyPrecip = dIdx?.let { dailyDto?.precipitationSum?.getOrNull(it) }
            val tempSpreadPenalty = if (rawDailyTMax != null && pDailyTMax != null) {
                (abs(rawDailyTMax - pDailyTMax) * 2.5).roundToInt().coerceAtMost(10)
            } else {
                0
            }
            val precipSpreadPenalty = if (dDailyPrecip != null && pDailyPrecip != null) {
                (abs(dDailyPrecip - pDailyPrecip) * 1.2).roundToInt().coerceAtMost(8)
            } else {
                0
            }
            val reliability = (baseReliability - regimePenalty - tempSpreadPenalty - precipSpreadPenalty)
                .coerceIn(0, 100)
            val usedDailyProbFallback = rawDailyTMax == null && pIdx != null
            val modelLabel = resolveDailyModelName(
                source = source,
                dayIndex = dayOffset,
                isMetropolitanFrance = isFrenchCity,
                usedProbFallback = usedDailyProbFallback
            )

            dailyList.add(
                DailyForecast(
                    dateLabel = dateLabel,
                    dayOfWeek = dayOfWeek,
                    tempMax = tMax,
                    tempMin = tMin,
                    precipitationProbability = effectiveProbMax,
                    precipitationSum = precipSum,
                    windSpeedMax = wMax,
                    windGustsMax = gMax,
                    weatherCode = effectiveCode,
                    sunrise = sunrise,
                    sunset = sunset,
                    uvIndexMax = uv,
                    morningCode = mCode ?: effectiveCode,
                    afternoonCode = aCode ?: effectiveCode,
                    eveningCode = eCode ?: effectiveCode,
                    morningTemp = mTemp ?: (tMin * 0.75 + tMax * 0.25),
                    afternoonTemp = aTemp ?: tMax,
                    eveningTemp = eTemp ?: (tMin * 0.45 + tMax * 0.55),
                    reliabilityPercent = reliability,
                    modelName = modelLabel,
                    hourlyBreakdown = dayHours?.toList().orEmpty(),
                    isUvMaxAvailable = isUvMaxAvailable,
                    hasRealSubDaySlots = (mIdx >= 0 && aIdx >= 0 && eIdx >= 0)
                )
            )
        }

        // Synchronize the first hourly step ("Actuel") with currentConditions
        if (hourlyList.isNotEmpty()) {
            val first = hourlyList[0]
            val syncedFirst = first.copy(
                temperature = currentConditions.temperature,
                weatherCode = currentConditions.weatherCode,
                windSpeed = currentConditions.windSpeed,
                windGusts = maxOf(first.windGusts, currentConditions.windGusts),
                humidity = currentConditions.humidity,
                precipitationAmount = maxOf(first.precipitationAmount, currentConditions.precipitation),
                isDay = currentConditions.isDay,
                windDirection = if (currentConditions.isWindDirectionAvailable) currentConditions.windDirection else first.windDirection
            )
            hourlyList[0] = syncedFirst
            if (dailyList.isNotEmpty() && dailyList[0].hourlyBreakdown.isNotEmpty() &&
                dailyList[0].hourlyBreakdown[0].timeFormatted == syncedFirst.timeFormatted
            ) {
                val updatedBreakdown = dailyList[0].hourlyBreakdown.toMutableList()
                updatedBreakdown[0] = syncedFirst
                dailyList[0] = dailyList[0].copy(hourlyBreakdown = updatedBreakdown)
            }
        }

        // Harmonize today's min/max with actual current observed temperature
        if (dailyList.isNotEmpty()) {
            val today = dailyList[0]
            dailyList[0] = today.copy(
                tempMax = maxOf(today.tempMax, currentConditions.temperature),
                tempMin = minOf(today.tempMin, currentConditions.temperature)
            )
        }

        val alerts = evaluateAlerts(
            current = currentConditions,
            hourly = hourlyList,
            aqi = airQuality,
            location = location,
            daily = dailyList,
            remoteOfficialAlerts = remoteOfficialAlerts
        )
        val officialVigilance = MeteoFranceVigilanceService.computeOfficialVigilanceLevel(alerts)
        val generalVigilance = when {
            alerts.any { it.level == VigilanceLevel.ROUGE } -> VigilanceLevel.ROUGE
            alerts.any { it.level == VigilanceLevel.ORANGE } -> VigilanceLevel.ORANGE
            alerts.any { it.level == VigilanceLevel.JAUNE } -> VigilanceLevel.JAUNE
            else -> VigilanceLevel.VERT
        }

        val lastUpdatedString = timeHFmt.format(effectiveDate)
        val officialDeptLabel = MeteoFranceVigilanceService.formatOfficialDepartmentLabel(location)
        val minutely15Slots = parseMinutely15Rain(
            dto = forecastDto.minutely15 ?: probDto?.minutely15,
            cityTz = cityTz
        )

        return MeruWeatherReport(
            cityName = location.localizedDisplayName(),
            postalCode = location.postalCode,
            department = officialDeptLabel,
            region = location.localizedRegion(),
            latitude = lat,
            longitude = lon,
            elevationMeters = forecastDto.elevation?.toInt() ?: if (location.isDefault) 90 else 100,
            activeSource = source,
            lastUpdated = lastUpdatedString,
            current = currentConditions,
            hourly = hourlyList,
            daily = dailyList,
            airQuality = airQuality,
            alerts = alerts,
            generalVigilance = generalVigilance,
            officialVigilance = officialVigilance,
            isFromCache = isFromCache,
            cacheTimestamp = cacheTimestamp,
            spaceWeather = spaceWeather,
            climateArchive = climateArchive,
            timezoneId = cityTz.id,
            minutely15Rain = minutely15Slots
        )
    }

    fun parseMinutely15Rain(
        dto: Minutely15WeatherDto?,
        cityTz: TimeZone,
        nowMs: Long = System.currentTimeMillis()
    ): List<MinutelyRainSlot> {
        val times = dto?.time ?: return emptyList()
        val precips = dto.precipitation ?: return emptyList()
        if (times.isEmpty() || precips.isEmpty()) return emptyList()

        val isoFmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm", Locale.US).apply { timeZone = cityTz }
        var startIdx = -1
        for (i in times.indices) {
            val raw = times[i] ?: continue
            val parsedMs = try { isoFmt.parse(raw)?.time } catch (_: Exception) { null }
            if (parsedMs != null && parsedMs >= nowMs - 14L * 60_000L) {
                startIdx = i
                break
            }
        }
        if (startIdx < 0) return emptyList()

        val nowLabel = AppStrings.tr("Maint.", "Now")
        val labels = arrayOf(nowLabel, "+15m", "+30m", "+45m", "+1h", "+1h15", "+1h30", "+1h45")
        val slots = ArrayList<MinutelyRainSlot>(8)
        for (offset in 0 until 8) {
            val idx = startIdx + offset
            if (idx >= times.size) break
            val iso = times[idx] ?: continue
            val mm = (precips.getOrNull(idx) ?: 0.0).coerceAtLeast(0.0)
            slots.add(
                MinutelyRainSlot(
                    timeIso = iso,
                    label = labels[offset],
                    minutesFromNow = offset * 15,
                    precipitationMm = mm
                )
            )
        }
        return slots
    }

    fun evaluateAlerts(
        current: CurrentConditions,
        hourly: List<HourlyForecast>,
        aqi: AirQuality,
        location: CityLocation = CityLocation.MERU,
        daily: List<DailyForecast> = emptyList(),
        remoteOfficialAlerts: List<WeatherAlert>? = null
    ): List<WeatherAlert> {
        return MeteoFranceVigilanceService.evaluateOfficialAndPhysicalAlertsSync(
            location = location,
            current = current,
            hourly = hourly,
            daily = daily,
            aqi = aqi,
            remoteOfficialAlerts = remoteOfficialAlerts
        )
    }

    private fun formatHourLabel(iso: String, cityTz: TimeZone = PARIS_TZ): String {
        val isEn = AppStrings.isEn
        val tIdx = iso.indexOf('T')
        if (tIdx >= 0 && tIdx + 3 <= iso.length) {
            val colonIdx = iso.indexOf(':', tIdx + 1)
            val end = if (colonIdx > tIdx) colonIdx else (tIdx + 3)
            val hourStr = iso.substring(tIdx + 1, end)
            return if (isEn) "$hourStr:00" else "${hourStr}h"
        }
        val epochSec = iso.toLongOrNull()
        if (epochSec != null && epochSec > 100_000_000L) {
            val offsetMs = cityTz.getOffset(epochSec * 1000L)
            val localHour = (((epochSec + offsetMs / 1000L) / 3600L) % 24L + 24L) % 24L
            val padded = if (localHour < 10L) "0$localHour" else "$localHour"
            return if (isEn) "$padded:00" else "${padded}h"
        }
        return iso
    }

    private fun formatDailyDate(isoDate: String, cityTz: TimeZone = PARIS_TZ): Pair<String, String> {
        return try {
            val cal = Calendar.getInstance(cityTz)
            val epochSec = isoDate.toLongOrNull()
            if (epochSec != null && epochSec > 100_000_000L) {
                cal.timeInMillis = epochSec * 1000L
            } else if (isoDate.length >= 10 && isoDate[4] == '-' && isoDate[7] == '-') {
                val y = isoDate.substring(0, 4).toInt()
                val m = isoDate.substring(5, 7).toInt() - 1
                val d = isoDate.substring(8, 10).toInt()
                cal.set(y, m, d, 12, 0, 0)
            } else {
                val isoParser = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = cityTz }
                cal.time = isoParser.parse(isoDate) ?: Date()
            }
            val dowIdx = (cal.get(Calendar.DAY_OF_WEEK) - Calendar.SUNDAY).coerceIn(0, 6)
            val monthIdx = cal.get(Calendar.MONTH).coerceIn(0, 11)
            val dayNum = cal.get(Calendar.DAY_OF_MONTH)
            if (AppStrings.isEn) {
                ENGLISH_DAYS_OF_WEEK[dowIdx] to "${ENGLISH_MONTHS_SHORT[monthIdx]} $dayNum"
            } else {
                FRENCH_DAYS_OF_WEEK[dowIdx] to "$dayNum ${FRENCH_MONTHS_SHORT[monthIdx]}"
            }
        } catch (_: Exception) {
            isoDate to isoDate
        }
    }

    private fun formatTimeFromIso(iso: String, cityTz: TimeZone = PARIS_TZ): String {
        val isEn = AppStrings.isEn
        val tIdx = iso.indexOf('T')
        if (tIdx >= 0 && tIdx + 6 <= iso.length) {
            val h = iso.substring(tIdx + 1, tIdx + 3)
            val m = iso.substring(tIdx + 4, tIdx + 6)
            return if (isEn) "${h}:${m}" else "${h}h${m}"
        }
        val epochSec = iso.toLongOrNull()
        if (epochSec != null && epochSec > 100_000_000L) {
            val pattern = if (isEn) "HH:mm" else "HH'h'mm"
            val fmt = SimpleDateFormat(pattern, Locale.US).apply { timeZone = cityTz }
            return fmt.format(Date(epochSec * 1000L))
        }
        return iso
    }

    fun harmonizeWeatherCodeWithRain(
        rawCode: Int,
        precipMm: Double,
        probPercent: Int,
        hasProbData: Boolean = true,
        temperatureC: Double? = null
    ): Int {
        val isCritical = rawCode in CRITICAL_PRECIP_CODES
        val isLightRainOrDrizzle = rawCode in 51..55 || rawCode in 61..65 || rawCode in 80..82
        val isColdPrecip = temperatureC != null && temperatureC <= 0.5
        return when {
            !isCritical && hasProbData && isLightRainOrDrizzle && precipMm < 0.1 && probPercent < 25 -> 3
            rawCode in 51..55 && precipMm >= 1.2 -> 63
            rawCode in 51..55 && (precipMm >= 0.25 || (hasProbData && probPercent >= 55)) -> 61
            rawCode == 55 && (precipMm >= 0.1 || (hasProbData && probPercent >= 40)) -> 61
            rawCode in 0..3 && precipMm >= 1.5 -> if (isColdPrecip) 73 else 63
            rawCode in 0..3 && precipMm >= 0.15 -> if (isColdPrecip) 71 else 61
            else -> rawCode
        }
    }

    private fun harmonizeRainProbability(
        rawProb: Int,
        precipMm: Double,
        effectiveCode: Int
    ): Int {
        val isRainCode = effectiveCode in 51..67 || effectiveCode in 80..82 || effectiveCode in 95..99
        return when {
            precipMm >= 2.0 -> maxOf(rawProb, 80)
            precipMm >= 0.5 -> maxOf(rawProb, 60)
            precipMm >= 0.15 -> maxOf(rawProb, 40)
            isRainCode && rawProb < 25 -> 25
            else -> rawProb.coerceIn(0, 100)
        }
    }
}
