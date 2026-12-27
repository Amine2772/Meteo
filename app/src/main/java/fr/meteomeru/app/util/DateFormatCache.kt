package fr.meteomeru.app.util

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Thread-local cache for [SimpleDateFormat] instances keyed by pattern, locale tag, and timezone ID.
 * Eliminates repeated [SimpleDateFormat] allocations and pattern compilation on hot parsing/formatting paths.
 */
object DateFormatCache {
    internal const val MAX_ENTRIES_PER_THREAD = 32

    private fun createBoundedMap(): MutableMap<String, SimpleDateFormat> =
        object : LinkedHashMap<String, SimpleDateFormat>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, SimpleDateFormat>?): Boolean =
                size > MAX_ENTRIES_PER_THREAD
        }

    private val cache = object : ThreadLocal<MutableMap<String, SimpleDateFormat>>() {
        override fun initialValue(): MutableMap<String, SimpleDateFormat> = createBoundedMap()
    }

    internal fun currentThreadCacheSize(): Int = cache.get()?.size ?: 0

    internal fun clearCurrentThreadCache() {
        cache.get()?.clear()
    }

    fun get(
        pattern: String,
        locale: Locale = Locale.US,
        timeZoneId: String = "UTC"
    ): SimpleDateFormat {
        val map = cache.get() ?: createBoundedMap().also { cache.set(it) }
        val key = "$pattern|${locale.toLanguageTag()}|$timeZoneId"
        val existing = map[key]
        if (existing != null) return existing
        return SimpleDateFormat(pattern, locale).apply {
            timeZone = TimeZone.getTimeZone(timeZoneId)
        }.also { map[key] = it }
    }

    fun format(
        pattern: String,
        date: Date,
        locale: Locale = Locale.US,
        timeZoneId: String = "UTC"
    ): String = get(pattern, locale, timeZoneId).format(date)

    fun parse(
        pattern: String,
        source: String,
        locale: Locale = Locale.US,
        timeZoneId: String = "UTC"
    ): Date? = try {
        get(pattern, locale, timeZoneId).parse(source)
    } catch (_: Exception) {
        null
    }

    /**
     * Zero-allocation extraction of the local hour (0..23) from an ISO-8601 timestamp string
     * such as `"2026-12-25T14:30"` or `"2026-12-25T09"`.
     */
    fun parseIsoLocalHour(iso: String): Int? {
        val tIdx = iso.indexOf('T')
        if (tIdx < 0 || tIdx + 2 >= iso.length) return null
        val d1 = iso[tIdx + 1] - '0'
        val d2 = iso[tIdx + 2] - '0'
        if (d1 !in 0..9 || d2 !in 0..9) return null
        val hour = d1 * 10 + d2
        return if (hour in 0..23) hour else null
    }

    /**
     * Zero-allocation extraction of the `yyyy-MM-dd` date prefix from an ISO-8601 timestamp string.
     * Returns an empty string if the input is shorter than 10 characters or does not match `????-??-??`.
     */
    fun extractIsoDate(iso: String): String {
        if (iso.length < 10 || iso[4] != '-' || iso[7] != '-') return ""
        return iso.substring(0, 10)
    }
}
