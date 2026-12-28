package fr.meteomeru.app.data.api

import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.data.model.ClimateArchiveSummary
import fr.meteomeru.app.data.repository.InFlightRequestDeduplicator
import fr.meteomeru.app.util.AppStrings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import fr.meteomeru.app.util.DateFormatCache
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.round

/**
 * Provides Open-Meteo ERA5 Historical Weather Archive & Month-to-date Rolling Climate Balance.
 * - Uses strictly real ERA5 archive observations for the city's exact coordinates and local timezone.
 * - Uses verified Météo-France 1991-2020 monthly normals strictly for Oise / Bassin Parisien.
 * - Never fabricates synthetic "1950" records or fallback rainfall percentages when ERA5 is unreachable.
 */
object ClimateArchiveService {

    private val PARIS_TZ: TimeZone = TimeZone.getTimeZone("Europe/Paris")
    private const val MAX_ARCHIVE_CACHE_ENTRIES = 32
    private const val ERA5_FAILURE_BACKOFF_MS = 2L * 60_000L
    private val archiveCacheLock = Any()
    private val monthCache = object : LinkedHashMap<String, ArchiveResponseDto>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ArchiveResponseDto>?): Boolean =
            size > MAX_ARCHIVE_CACHE_ENTRIES
    }
    private val era5CityNormalsCache = object : LinkedHashMap<String, Pair<Double, Double>>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<Double, Double>>?): Boolean =
            size > MAX_ARCHIVE_CACHE_ENTRIES
    }
    private val era5FailureBackoffMs = object : LinkedHashMap<String, Long>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?): Boolean =
            size > MAX_ARCHIVE_CACHE_ENTRIES
    }
    private val archiveDeduplicator = InFlightRequestDeduplicator<String, ArchiveResponseDto?>()
    private val normalsDeduplicator = InFlightRequestDeduplicator<String, Pair<Double, Double>?>()

    fun clearCache() {
        synchronized(archiveCacheLock) {
            monthCache.clear()
            era5CityNormalsCache.clear()
            era5FailureBackoffMs.clear()
        }
    }

    private val OISE_BASSIN_PARISIEN_PREFIXES = setOf(
        "60", "95", "75", "77", "78", "91", "92", "93", "94", "80", "02"
    )
    private val PARIS_PETITE_COURONNE_PREFIXES = setOf("75", "92", "93", "94")

    // Verified Météo-France 1991-2020 Monthly Normals strictly for Oise / Bassin Parisien (Beauvais-Tillé / Méru):
    // Pair(Monthly normal rainfall in mm, Monthly normal sunshine in hours)
    private val MONTHLY_NORMALS_OISE = arrayOf(
        56.0 to 64.0,   // Janvier
        46.0 to 79.0,   // Février
        48.0 to 128.0,  // Mars
        47.0 to 171.0,  // Avril
        60.0 to 196.0,  // Mai
        55.0 to 206.0,  // Juin
        59.0 to 218.0,  // Juillet
        55.0 to 208.0,  // Août
        51.0 to 164.0,  // Septembre
        62.0 to 112.0,  // Octobre
        60.0 to 69.0,   // Novembre
        67.0 to 56.0    // Décembre
    )

    // Verified Météo-France 1991-2020 Monthly Normals for Paris-Montsouris & Petite Couronne:
    private val MONTHLY_NORMALS_PARIS = arrayOf(
        47.6 to 62.5,   // Janvier
        41.8 to 79.2,   // Février
        45.2 to 128.9,  // Mars
        45.8 to 166.0,  // Avril
        69.0 to 193.8,  // Mai
        54.3 to 202.1,  // Juin
        59.4 to 212.2,  // Juillet
        58.0 to 212.1,  // Août
        44.7 to 167.9,  // Septembre
        55.2 to 117.8,  // Octobre
        54.3 to 67.7,   // Novembre
        62.6 to 51.4    // Décembre
    )

    // Verified monthly mean temperatures (°C) 1991-2020 strictly for Oise / Nord-Bassin Parisien
    val MONTHLY_MEAN_TEMP_OISE = doubleArrayOf(
        4.1, 4.7, 7.6, 10.3, 13.8, 16.9, 19.0, 18.8, 15.6, 11.9, 7.4, 4.7
    )

    // Verified monthly mean temperatures (°C) 1991-2020 for Paris-Montsouris / Petite Couronne (urban heat island)
    val MONTHLY_MEAN_TEMP_PARIS = doubleArrayOf(
        5.4, 6.0, 9.2, 12.2, 15.7, 18.8, 20.9, 20.8, 17.2, 13.3, 8.8, 5.9
    )

    fun isParisPetiteCouronne(location: CityLocation): Boolean {
        if (location.id.startsWith("int_") || location.region == "Outre-Mer") return false
        val inParisCore = location.latitude in 48.72..48.98 && location.longitude in 2.18..2.54
        if (!inParisCore) return false
        val cpPrefix = location.postalCode.take(2)
        return cpPrefix in PARIS_PETITE_COURONNE_PREFIXES ||
            location.department.contains("Paris", ignoreCase = true) ||
            (location.latitude in 48.80..48.91 && location.longitude in 2.24..2.43)
    }

    /**
     * Computes daily linearly-interpolated 1991-2020 normal mean temperature (°C) between mid-month nodes
     * so seasonal deviation never jumps abruptly on the 1st of each month, and separates Paris vs Oise.
     */
    fun computeDailyNormalMeanTemp(
        location: CityLocation,
        monthZeroBased: Int? = null,
        dayOfMonth: Int? = null
    ): Double {
        val cal = if (monthZeroBased == null || dayOfMonth == null) {
            Calendar.getInstance(PARIS_TZ)
        } else {
            null
        }
        val m = (monthZeroBased ?: cal!!.get(Calendar.MONTH)).coerceIn(0, 11)
        val d = (dayOfMonth ?: cal!!.get(Calendar.DAY_OF_MONTH)).coerceIn(1, 31)
        val table = if (isParisPetiteCouronne(location)) MONTHLY_MEAN_TEMP_PARIS else MONTHLY_MEAN_TEMP_OISE
        return if (d == 15) {
            table[m]
        } else if (d < 15) {
            val prevIdx = (m + 11) % 12
            val t = (d + 15.0) / 30.0
            round((table[prevIdx] + (table[m] - table[prevIdx]) * t) * 10.0) / 10.0
        } else {
            val nextIdx = (m + 1) % 12
            val t = (d - 15.0) / 30.0
            round((table[m] + (table[nextIdx] - table[m]) * t) * 10.0) / 10.0
        }
    }

    private val MONTH_NAMES_FR = arrayOf(
        "Janvier", "Février", "Mars", "Avril", "Mai", "Juin",
        "Juillet", "Août", "Septembre", "Octobre", "Novembre", "Décembre"
    )

    private val MONTH_NAMES_EN = arrayOf(
        "January", "February", "March", "April", "May", "June",
        "July", "August", "September", "October", "November", "December"
    )

    private val SHORT_MONTH_FR = arrayOf(
        "janv.", "févr.", "mars", "avr.", "mai", "juin",
        "juil.", "août", "sept.", "oct.", "nov.", "déc."
    )

    private val SHORT_MONTH_EN = arrayOf(
        "Jan", "Feb", "Mar", "Apr", "May", "Jun",
        "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"
    )

    private fun monthName(idx: Int): String = if (AppStrings.isEn) MONTH_NAMES_EN[idx] else MONTH_NAMES_FR[idx]
    private fun shortMonth(idx: Int): String = if (AppStrings.isEn) SHORT_MONTH_EN[idx] else SHORT_MONTH_FR[idx]

    /**
     * Returns true ONLY when the city lies in Oise / Nord-Bassin Parisien where the
     * Beauvais-Tillé / Méru 1991-2020 Météo-France normals are climatologically valid.
     * Coordinates are ALWAYS checked first so foreign 5-digit postal codes (e.g. Chicago 60601)
     * never inherit Île-de-France / Oise climate normals.
     */
    fun isOiseOrBassinParisien(location: CityLocation): Boolean {
        if (location.isDefault) return true
        if (location.id.startsWith("int_") || location.region == "Outre-Mer") return false
        val inBassinParisienBounds = location.latitude in 48.2..50.2 && location.longitude in 1.2..3.8
        if (!inBassinParisienBounds) return false
        val cpPrefix = location.postalCode.take(2)
        if (cpPrefix.length == 2 && cpPrefix in OISE_BASSIN_PARISIEN_PREFIXES) {
            return true
        }
        return location.latitude in 48.55..49.70 && location.longitude in 1.55..3.15
    }

    private fun formatIsoDate(cal: Calendar, tz: TimeZone): String =
        DateFormatCache.format("yyyy-MM-dd", cal.time, Locale.US, tz.id)

    /**
     * Prefetches the ERA5 month-to-date daily archive in parallel with primary forecast requests
     * using the city's local timezone so Tokyo / New York / Montréal align with their own calendar date.
     */
    suspend fun prefetchHistoricalMonthArchive(
        location: CityLocation,
        cityTimeZone: TimeZone = TimeZone.getTimeZone("Europe/Paris")
    ): ArchiveResponseDto? = withContext(Dispatchers.IO) {
        val cal = Calendar.getInstance(cityTimeZone)
        val dayOfMonth = cal.get(Calendar.DAY_OF_MONTH)
        if (dayOfMonth <= 1) return@withContext null

        val startOfMonthCal = (cal.clone() as Calendar).apply { set(Calendar.DAY_OF_MONTH, 1) }
        val yesterdayCal = (cal.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, -1) }
        val startDateStr = formatIsoDate(startOfMonthCal, cityTimeZone)
        val endDateStr = formatIsoDate(yesterdayCal, cityTimeZone)

        val lat = round(location.latitude * 100.0) / 100.0
        val lon = round(location.longitude * 100.0) / 100.0
        val cacheKey = "${lat}_${lon}_${startDateStr}_${endDateStr}"

        synchronized(archiveCacheLock) { monthCache[cacheKey] }?.let { return@withContext it }

        archiveDeduplicator.execute(cacheKey) {
            synchronized(archiveCacheLock) { monthCache[cacheKey] }?.let { return@execute it }
            try {
                val archiveApi = if (location.isGps) NetworkClient.noStoreArchiveApi else NetworkClient.archiveApi
                val fetched = archiveApi.getHistoricalDaily(
                    latitude = lat,
                    longitude = lon,
                    startDate = startDateStr,
                    endDate = endDateStr,
                    timezone = "auto"
                )
                synchronized(archiveCacheLock) {
                    monthCache[cacheKey] = fetched
                }
                fetched
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (_: Exception) {
                null
            }
        }
    }

    /**
     * Fetches a real coordinate-specific ERA5 reference (prior year same calendar month)
     * for cities outside Oise/Bassin Parisien instead of extrapolating from Oise constants.
     */
    internal suspend fun prefetchCoordinateEra5Normal(
        location: CityLocation,
        cityTimeZone: TimeZone = TimeZone.getTimeZone("Europe/Paris")
    ): Pair<Double, Double>? = withContext(Dispatchers.IO) {
        if (isOiseOrBassinParisien(location)) return@withContext null
        val monthIdx = Calendar.getInstance(cityTimeZone).get(Calendar.MONTH).coerceIn(0, 11)
        fetchCoordinateEra5Normal(location, monthIdx, cityTimeZone)
    }

    private suspend fun fetchCoordinateEra5Normal(
        location: CityLocation,
        monthIdx: Int,
        cityTimeZone: TimeZone
    ): Pair<Double, Double>? {
        val lat = round(location.latitude * 100.0) / 100.0
        val lon = round(location.longitude * 100.0) / 100.0
        val cal = Calendar.getInstance(cityTimeZone)
        val refYear = cal.get(Calendar.YEAR) - 1
        val cacheKey = "norm_${lat}_${lon}_${refYear}_${monthIdx}"
        synchronized(archiveCacheLock) {
            era5CityNormalsCache[cacheKey]?.let { return it }
            val lastFailAt = era5FailureBackoffMs[cacheKey]
            if (lastFailAt != null && (System.currentTimeMillis() - lastFailAt) in 0L until ERA5_FAILURE_BACKOFF_MS) {
                return null
            }
        }
        val startCal = Calendar.getInstance(cityTimeZone).apply {
            set(refYear, monthIdx, 1, 0, 0, 0)
        }
        val maxDay = startCal.getActualMaximum(Calendar.DAY_OF_MONTH)
        val endCal = Calendar.getInstance(cityTimeZone).apply {
            set(refYear, monthIdx, maxDay, 0, 0, 0)
        }
        val startStr = formatIsoDate(startCal, cityTimeZone)
        val endStr = formatIsoDate(endCal, cityTimeZone)

        return normalsDeduplicator.execute(cacheKey) {
            synchronized(archiveCacheLock) {
                era5CityNormalsCache[cacheKey]?.let { return@execute it }
                val lastFailAt = era5FailureBackoffMs[cacheKey]
                if (lastFailAt != null && (System.currentTimeMillis() - lastFailAt) in 0L until ERA5_FAILURE_BACKOFF_MS) {
                    return@execute null
                }
            }
            try {
                val archiveApi = if (location.isGps) NetworkClient.noStoreArchiveApi else NetworkClient.archiveApi
                val dto = archiveApi.getHistoricalDaily(
                    latitude = lat,
                    longitude = lon,
                    startDate = startStr,
                    endDate = endStr,
                    timezone = "auto"
                )
                val rainList = dto.daily?.precipitationSum?.take(366)?.filterNotNull()
                    ?.filter { it.isFinite() && it >= 0.0 && it <= 1000.0 }
                val sunList = dto.daily?.sunshineDuration?.take(366)?.filterNotNull()
                    ?.filter { it.isFinite() && it >= 0.0 && it <= 86_400.0 }
                val rainSum = rainList?.sum()?.takeIf { it.isFinite() }
                val sunSecSum = sunList?.sum()?.takeIf { it.isFinite() }
                if (rainSum != null && sunSecSum != null && (rainSum > 0.0 || sunSecSum > 0.0)) {
                    val pair = (round(rainSum * 10.0) / 10.0) to (round((sunSecSum / 3600.0) * 10.0) / 10.0)
                    synchronized(archiveCacheLock) {
                        era5CityNormalsCache[cacheKey] = pair
                        era5FailureBackoffMs.remove(cacheKey)
                    }
                    pair
                } else {
                    synchronized(archiveCacheLock) {
                        era5FailureBackoffMs[cacheKey] = System.currentTimeMillis()
                    }
                    null
                }
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (_: Exception) {
                synchronized(archiveCacheLock) {
                    era5FailureBackoffMs[cacheKey] = System.currentTimeMillis()
                }
                null
            }
        }
    }

    /**
     * Extracts real observed month-to-date maximum and minimum temperatures directly from the ERA5 daily arrays.
     */
    private fun extractRealMonthExtremes(
        archiveDaily: ArchiveDailyDto?,
        monthIdx: Int
    ): ObservedMonthExtremes? {
        if (archiveDaily == null) return null
        val times = archiveDaily.time ?: return null
        val maxTemps = archiveDaily.temperatureMax ?: return null
        val minTemps = archiveDaily.temperatureMin ?: return null

        var bestHigh = Double.NEGATIVE_INFINITY
        var bestHighDay = ""
        var bestLow = Double.POSITIVE_INFINITY
        var bestLowDay = ""

        val count = minOf(times.size, maxTemps.size, minTemps.size, 366)
        for (i in 0 until count) {
            val iso = times[i] ?: continue
            val isoParts = iso.split('-')
            val isoMonthIdx = isoParts.getOrNull(1)?.toIntOrNull()?.minus(1)?.coerceIn(0, 11) ?: monthIdx
            val dayPart = isoParts.getOrNull(2)?.take(2)?.toIntOrNull()
            val dayLabel = if (dayPart != null) {
                if (AppStrings.isEn) "${shortMonth(isoMonthIdx)} $dayPart" else "le $dayPart ${shortMonth(isoMonthIdx)}"
            } else {
                iso.take(32)
            }
            val tMax = maxTemps[i]?.takeIf { it.isFinite() && it in -100.0..70.0 }
            val tMin = minTemps[i]?.takeIf { it.isFinite() && it in -100.0..70.0 }
            if (tMax != null && tMax > bestHigh) {
                bestHigh = tMax
                bestHighDay = dayLabel
            }
            if (tMin != null && tMin < bestLow) {
                bestLow = tMin
                bestLowDay = dayLabel
            }
        }
        if (bestHigh == Double.NEGATIVE_INFINITY || bestLow == Double.POSITIVE_INFINITY) return null
        return ObservedMonthExtremes(
            highTemp = round(bestHigh * 10.0) / 10.0,
            highDateLabel = bestHighDay,
            lowTemp = round(bestLow * 10.0) / 10.0,
            lowDateLabel = bestLowDay
        )
    }

    suspend fun fetchClimateArchiveSummary(
        location: CityLocation,
        forecastDto: ForecastResponseDto?,
        probDto: ForecastResponseDto?,
        cityTimeZone: TimeZone = PARIS_TZ,
        prefetchedArchive: ArchiveResponseDto? = null,
        prefetchedEra5Normal: Pair<Double, Double>? = null,
        usePrefetchedEra5Normal: Boolean = false
    ): ClimateArchiveSummary? = withContext(Dispatchers.IO) {
        val cal = Calendar.getInstance(cityTimeZone)
        val monthIdx = cal.get(Calendar.MONTH).coerceIn(0, 11)
        val dayOfMonth = cal.get(Calendar.DAY_OF_MONTH)
        val currentYear = cal.get(Calendar.YEAR)
        val isLocalOise = isOiseOrBassinParisien(location)

        val archiveDto = prefetchedArchive ?: prefetchHistoricalMonthArchive(location, cityTimeZone)
        // Strict real-data rule: if past day 1 and ERA5 archive is unreachable, do NOT synthesize fake rainfall/sunshine!
        if (dayOfMonth > 1 && archiveDto?.daily == null) {
            return@withContext null
        }

        val todayIsoDate = DateFormatCache.format("yyyy-MM-dd", cal.time, Locale.US, cityTimeZone.id)
        val forecastTodayIdx = forecastDto?.daily?.time?.indexOf(todayIsoDate)?.takeIf { it >= 0 }
        val probTodayIdx = probDto?.daily?.time?.indexOf(todayIsoDate)?.takeIf { it >= 0 }
        val todayRainMm = (forecastTodayIdx?.let { forecastDto.daily.precipitationSum?.getOrNull(it) }
            ?: probTodayIdx?.let { probDto.daily.precipitationSum?.getOrNull(it) }
            ?: forecastDto?.daily?.precipitationSum?.firstOrNull()
            ?: probDto?.daily?.precipitationSum?.firstOrNull()
            ?: 0.0).takeIf { it.isFinite() && it >= 0.0 && it <= 1000.0 } ?: 0.0
        val todaySunSec = (probTodayIdx?.let { probDto.daily.sunshineDuration?.getOrNull(it) }
            ?: forecastTodayIdx?.let { forecastDto.daily.sunshineDuration?.getOrNull(it) }
            ?: probDto?.daily?.sunshineDuration?.firstOrNull()
            ?: forecastDto?.daily?.sunshineDuration?.firstOrNull()
            ?: 0.0).takeIf { it.isFinite() && it >= 0.0 && it <= 86_400.0 } ?: 0.0

        val daysInMonth = cal.getActualMaximum(Calendar.DAY_OF_MONTH).coerceAtLeast(28)
        val pastRainList = archiveDto?.daily?.precipitationSum?.take(366)?.filterNotNull()
            ?.filter { it.isFinite() && it >= 0.0 && it <= 1000.0 }.orEmpty()
        val pastSunList = archiveDto?.daily?.sunshineDuration?.take(366)?.filterNotNull()
            ?.filter { it.isFinite() && it >= 0.0 && it <= 86_400.0 }.orEmpty()
        val pastRain = pastRainList.sum().takeIf { it.isFinite() } ?: 0.0
        val pastSunSec = pastSunList.sum().takeIf { it.isFinite() } ?: 0.0
        // Account for Open-Meteo ERA5 ~2–5 day publication lag cleanly using independent non-null observation counts
        val hasTodayRain = forecastTodayIdx?.let { forecastDto.daily.precipitationSum?.getOrNull(it) } != null ||
            probTodayIdx?.let { probDto.daily.precipitationSum?.getOrNull(it) } != null ||
            forecastDto?.daily?.precipitationSum?.firstOrNull() != null ||
            probDto?.daily?.precipitationSum?.firstOrNull() != null
        val hasTodaySun = probTodayIdx?.let { probDto.daily.sunshineDuration?.getOrNull(it) } != null ||
            forecastTodayIdx?.let { forecastDto.daily.sunshineDuration?.getOrNull(it) } != null ||
            probDto?.daily?.sunshineDuration?.firstOrNull() != null ||
            forecastDto?.daily?.sunshineDuration?.firstOrNull() != null
        val observedRainDaysCount = (pastRainList.size + if (hasTodayRain) 1 else 0).coerceIn(0, dayOfMonth)
        val observedSunDaysCount = (pastSunList.size + if (hasTodaySun) 1 else 0).coerceIn(0, dayOfMonth)
        val observedDaysCount = maxOf(observedRainDaysCount, observedSunDaysCount).coerceIn(1, dayOfMonth)
        val accumulatedRainMm = round((pastRain + todayRainMm) * 10.0) / 10.0
        val accumulatedSunHours = round(((pastSunSec + todaySunSec) / 3600.0) * 10.0) / 10.0

        val observedExtremes = extractRealMonthExtremes(archiveDto?.daily, monthIdx)

        if (!isLocalOise) {
            val era5Ref = if (usePrefetchedEra5Normal) {
                prefetchedEra5Normal
            } else {
                prefetchedEra5Normal ?: fetchCoordinateEra5Normal(location, monthIdx, cityTimeZone)
            }
            val hasRef = era5Ref != null && (era5Ref.first > 0.0 || era5Ref.second > 0.0)
            return@withContext ClimateArchiveSummary(
                dayMonthLabel = if (AppStrings.isEn) "${shortMonth(monthIdx)} $dayOfMonth" else "$dayOfMonth ${shortMonth(monthIdx)}",
                recordHighTemp = observedExtremes?.highTemp ?: 0.0,
                recordHighYear = currentYear,
                recordLowTemp = observedExtremes?.lowTemp ?: 0.0,
                recordLowYear = currentYear,
                monthName = monthName(monthIdx),
                monthRainAccumulatedMm = accumulatedRainMm,
                monthRainNormalMm = era5Ref?.first ?: 0.0,
                monthSunshineAccumulatedHours = accumulatedSunHours,
                monthSunshineNormalHours = era5Ref?.second ?: 0.0,
                hasLocalNormals = hasRef,
                hasHistoricalRecords = observedExtremes != null,
                normalsSourceLabel = AppStrings.tr(
                    "Référence ERA5 locale (${currentYear - 1})",
                    "Local ERA5 reference (${currentYear - 1})"
                ),
                observedHighDateLabel = observedExtremes?.highDateLabel,
                observedLowDateLabel = observedExtremes?.lowDateLabel,
                observedDaysCount = observedDaysCount,
                daysInMonth = daysInMonth,
                monthIndex = monthIdx,
                observedRainDaysCount = observedRainDaysCount,
                observedSunDaysCount = observedSunDaysCount
            )
        }

        // Oise / Bassin Parisien: real ERA5 month-to-date accumulation compared to verified Météo-France 1991-2020 normals
        val isParisStation = isParisPetiteCouronne(location)
        val (normalRainMm, normalSunHours) = if (isParisStation) MONTHLY_NORMALS_PARIS[monthIdx] else MONTHLY_NORMALS_OISE[monthIdx]
        val regionalLabel = if (isParisStation) {
            AppStrings.tr(
                "ERA5 & Normales Météo-France 1991-2020 (Paris)",
                "ERA5 & Météo-France 1991-2020 Normals (Paris)"
            )
        } else {
            AppStrings.tr(
                "ERA5 & Normales Météo-France 1991-2020 (Oise)",
                "ERA5 & Météo-France 1991-2020 Normals (Oise)"
            )
        }

        ClimateArchiveSummary(
            dayMonthLabel = if (AppStrings.isEn) "${shortMonth(monthIdx)} $dayOfMonth" else "$dayOfMonth ${shortMonth(monthIdx)}",
            recordHighTemp = observedExtremes?.highTemp ?: 0.0,
            recordHighYear = currentYear,
            recordLowTemp = observedExtremes?.lowTemp ?: 0.0,
            recordLowYear = currentYear,
            monthName = monthName(monthIdx),
            monthRainAccumulatedMm = accumulatedRainMm,
            monthRainNormalMm = normalRainMm,
            monthSunshineAccumulatedHours = accumulatedSunHours,
            monthSunshineNormalHours = normalSunHours,
            hasLocalNormals = true,
            hasHistoricalRecords = observedExtremes != null,
            normalsSourceLabel = regionalLabel,
            observedHighDateLabel = observedExtremes?.highDateLabel,
            observedLowDateLabel = observedExtremes?.lowDateLabel,
            observedDaysCount = observedDaysCount,
            daysInMonth = daysInMonth,
            monthIndex = monthIdx,
            observedRainDaysCount = observedRainDaysCount,
            observedSunDaysCount = observedSunDaysCount
        )
    }

    private data class ObservedMonthExtremes(
        val highTemp: Double,
        val highDateLabel: String,
        val lowTemp: Double,
        val lowDateLabel: String
    )
}
