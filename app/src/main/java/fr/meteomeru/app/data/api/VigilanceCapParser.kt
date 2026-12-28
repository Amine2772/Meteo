package fr.meteomeru.app.data.api

import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.data.model.VigilanceLevel
import fr.meteomeru.app.data.model.WeatherAlert
import fr.meteomeru.app.util.AppStrings
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader
import java.text.Normalizer
import fr.meteomeru.app.util.DateFormatCache
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Pure CAP Atom XML parser, OpenDataSoft JSON parser, and French/English text & department
 * normalization utilities extracted from [MeteoFranceVigilanceService].
 */
internal object VigilanceCapParser {

    const val MAX_OPENDATA_PRODUCT_AGE_MS = 48L * 60L * 60L * 1000L // 48 hours
    internal const val MAX_CAP_SUMMARY_CHARS = 2048
    internal const val MAX_CAP_FIELD_CHARS = 256
    internal const val MAX_PARSED_ALERTS = 20
    internal const val MAX_OPENDATA_RECORDS = 200
    private val VALID_MF_PHENOMENON_IDS = 1..9
    private val WIND_RAIN_OR_STORM_PHENOM_IDS = setOf("1", "2", "3", "9")

    private fun appendBounded(sb: StringBuilder, text: String, maxChars: Int) {
        val remaining = maxChars - sb.length
        if (remaining <= 0) return
        if (text.length <= remaining) {
            sb.append(text)
        } else {
            sb.append(text, 0, remaining)
        }
    }

    internal fun canonicalPhenomenonFamilyKey(phenomenon: String): String {
        val norm = normalizeText(phenomenon)
        val isRainFlood = norm.contains("pluie") || norm.contains("rain")
        return when {
            norm.contains("vent") || norm.contains("wind") || norm.contains("tornad") -> "family_wind"
            isRainFlood -> "family_rain_flood"
            norm.contains("crue") || norm.contains("inond") || norm.contains("flood") -> "family_river_flood"
            norm.contains("orage") || norm.contains("thunder") -> "family_storm"
            norm.contains("neige") || norm.contains("verglas") || norm.contains("snow") || norm.contains("ice") -> "family_snow_ice"
            norm.contains("canicule") || norm.contains("heat") -> "family_heat"
            norm.contains("froid") || norm.contains("cold") -> "family_cold"
            else -> "other_$norm"
        }
    }

    private val DIACRITICS_REGEX = Regex("\\p{InCombiningDiacriticalMarks}+")
    private val PARENS_CODE_REGEX = Regex("\\((\\d{2,3}|2[abAB])\\)")
    // Case-insensitive ONLY for the weather prefix; the storm/tornado proper name must start with an uppercase letter
    private val STORM_NAME_REGEX = Regex(
        "(?i:\\b(temp[eê]te|storm|d[eé]pression|depression|ouragan|hurricane|cyclone|tornade|tornado|ph[eé]nom[eè]ne tourbillonnaire))\\s+([A-ZÉÈÊÀÂÎÏÔÙÛÇ][a-zéèêàâîïôùûç'-]{2,18})(?:\\s*\\(EF[0-5]\\))?"
    )
    private val HTML_TAG_REGEX = Regex("<[^>]*>")
    private val MULTI_SPACE_REGEX = Regex("\\s+")
    private val ISO_TZ_OFFSET_REGEX = Regex("([+-])(\\d{2}):?(\\d{2})$")
    private val CAP_RED_WORD_REGEX = Regex("\\b(red|rouge|extr[eê]me)\\b")
    private val CAP_ORANGE_WORD_REGEX = Regex("\\b(orange|severe|s[eé]v[eè]re)\\b")
    private val CAP_YELLOW_WORD_REGEX = Regex("\\b(yellow|jaune|moderate|mod[eé]r[eé])\\b")
    private val CAP_WIND_WORD_REGEX = Regex("\\b(wind|winds|vent|vents)\\b")
    private val CAP_THUNDER_WORD_REGEX = Regex("\\b(thunder\\w*|orage\\w*)\\b")
    private val CAP_RAIN_WORD_REGEX = Regex("\\b(rain|rainfall|pluie|pluies)\\b")
    private val CAP_SNOW_ICE_WORD_REGEX = Regex("\\b(snow\\w*|ice|icy|neige\\w*|verglas)\\b")
    private val CAP_HEAT_WORD_REGEX = Regex("\\b(high-temperature|heat\\w*|canicule)\\b")
    private val CAP_COLD_WORD_REGEX = Regex("\\b(low-temperature|cold|froid)\\b")
    private val CAP_FOG_WORD_REGEX = Regex("\\b(fog|brouillard)\\b")

    private val FORBIDDEN_STORM_WORDS_NORMALIZED = setOf(
        "moderee", "forte", "violente", "locale", "possible", "prevue",
        "attendue", "active", "orange", "rouge", "jaune", "meteo", "france",
        "hivernale", "automnale", "estivale", "tropicale", "commune",
        "majeure", "severe", "intense", "generale", "brutale"
    )

    private val CAP_ENGLISH_BOILERPLATE_REGEX = Regex(
        "(?i)\\b(warning|awareness|valid from|yellow|orange|red|moderate|severe|extreme|thunderstorm|wind|wind gusts|rain|flood|heat|cold|snow/ice)\\b"
    )
    val UNIT_METRIC_REGEX = Regex("\\b(?:km/h|mm)\\b", RegexOption.IGNORE_CASE)
    private val SPACE_BEFORE_PUNCT_REGEX = Regex("\\s+([.,!?;:])")
    private val MULTI_PERIOD_REGEX = Regex("\\.{2,}")
    private val XML_FORBIDDEN_DECL_REGEX = Regex("<!\\s*(?:DOCTYPE|ENTITY)\\b", RegexOption.IGNORE_CASE)

    private val SENTENCE_END_CHARS = charArrayOf('.', '!', '?')
    private val VOWEL_ELISION_CHARS = charArrayOf('a', 'e', 'i', 'o', 'u', 'y', 'à', 'â', 'é', 'è', 'ê', 'ë', 'î', 'ï', 'ô', 'ù', 'û', 'ü', 'œ', 'æ', 'h')

    val CODE_TO_FRENCH_DEPT_NAME = mapOf(
        "01" to "Ain", "02" to "Aisne", "03" to "Allier", "04" to "Alpes-de-Haute-Provence",
        "05" to "Hautes-Alpes", "06" to "Alpes-Maritimes", "07" to "Ardèche", "08" to "Ardennes",
        "09" to "Ariège", "10" to "Aube", "11" to "Aude", "12" to "Aveyron",
        "13" to "Bouches-du-Rhône", "14" to "Calvados", "15" to "Cantal", "16" to "Charente",
        "17" to "Charente-Maritime", "18" to "Cher", "19" to "Corrèze", "2A" to "Corse-du-Sud",
        "2B" to "Haute-Corse", "21" to "Côte-d'Or", "22" to "Côtes-d'Armor", "23" to "Creuse",
        "24" to "Dordogne", "25" to "Doubs", "26" to "Drôme", "27" to "Eure",
        "28" to "Eure-et-Loir", "29" to "Finistère", "30" to "Gard", "31" to "Haute-Garonne",
        "32" to "Gers", "33" to "Gironde", "34" to "Hérault", "35" to "Ille-et-Vilaine",
        "36" to "Indre", "37" to "Indre-et-Loire", "38" to "Isère", "39" to "Jura",
        "40" to "Landes", "41" to "Loir-et-Cher", "42" to "Loire", "43" to "Haute-Loire",
        "44" to "Loire-Atlantique", "45" to "Loiret", "46" to "Lot", "47" to "Lot-et-Garonne",
        "48" to "Lozère", "49" to "Maine-et-Loire", "50" to "Manche", "51" to "Marne",
        "52" to "Haute-Marne", "53" to "Mayenne", "54" to "Meurthe-et-Moselle", "55" to "Meuse",
        "56" to "Morbihan", "57" to "Moselle", "58" to "Nièvre", "59" to "Nord",
        "60" to "Oise", "61" to "Orne", "62" to "Pas-de-Calais", "63" to "Puy-de-Dôme",
        "64" to "Pyrénées-Atlantiques", "65" to "Hautes-Pyrénées", "66" to "Pyrénées-Orientales",
        "67" to "Bas-Rhin", "68" to "Haut-Rhin", "69" to "Rhône", "70" to "Haute-Saône",
        "71" to "Saône-et-Loire", "72" to "Sarthe", "73" to "Savoie", "74" to "Haute-Savoie",
        "75" to "Paris", "76" to "Seine-Maritime", "77" to "Seine-et-Marne", "78" to "Yvelines",
        "79" to "Deux-Sèvres", "80" to "Somme", "81" to "Tarn", "82" to "Tarn-et-Garonne",
        "83" to "Var", "84" to "Vaucluse", "85" to "Vendée", "86" to "Vienne",
        "87" to "Haute-Vienne", "88" to "Vosges", "89" to "Yonne", "90" to "Territoire de Belfort",
        "91" to "Essonne", "92" to "Hauts-de-Seine", "93" to "Seine-Saint-Denis",
        "94" to "Val-de-Marne", "95" to "Val-d'Oise", "971" to "Guadeloupe",
        "972" to "Martinique", "973" to "Guyane", "974" to "La Réunion", "976" to "Mayotte"
    )

    // Derived lazily from CODE_TO_FRENCH_DEPT_NAME (single source of truth, zero duplicate 100-entry map)
    private val FRENCH_DEPT_NAME_TO_CODE: Map<String, String> by lazy {
        buildMap(CODE_TO_FRENCH_DEPT_NAME.size + 4) {
            for ((code, name) in CODE_TO_FRENCH_DEPT_NAME) {
                put(normalizeText(name), code)
            }
            put("reunion", "974")
            put("andorre", "AND")
            put("monaco", "99")
        }
    }

    private val FRENCH_DEPT_NAME_ENTRIES_BY_LENGTH by lazy {
        FRENCH_DEPT_NAME_TO_CODE.entries.sortedByDescending { it.key.length }
    }

    private val FRENCH_VIGILANCE_COUNTRIES = setOf("FR", "MC", "AD", "RE", "MQ", "GP", "GF", "YT", "PM", "BL", "MF")

    fun vigilanceLevelTitle(level: VigilanceLevel): String = when (level) {
        VigilanceLevel.ROUGE -> AppStrings.tr("Vigilance Rouge", "Red Alert")
        VigilanceLevel.ORANGE -> AppStrings.tr("Vigilance Orange", "Orange Alert")
        VigilanceLevel.JAUNE -> AppStrings.tr("Vigilance Jaune", "Yellow Alert")
        VigilanceLevel.VERT -> AppStrings.tr("Vigilance Verte", "Green Level")
    }

    /**
     * Guarantees every displayed alert sentence starts with a proper uppercase letter
     * and ends with clean punctuation without stray spaces or double periods.
     */
    fun polishAlertSentence(raw: String): String {
        val cleaned = raw
            .replace(HTML_TAG_REGEX, " ")
            .replace(MULTI_SPACE_REGEX, " ")
            .replace(SPACE_BEFORE_PUNCT_REGEX, "$1")
            .replace(MULTI_PERIOD_REGEX, ".")
            .trim()
            .trimStart('-', '•', ':', ';', ',', ' ')
        if (cleaned.isEmpty()) return ""
        val capitalized = cleaned.replaceFirstChar { ch ->
            if (ch.isLowerCase()) ch.titlecase(AppStrings.locale) else ch.toString()
        }
        return if (capitalized.last() in SENTENCE_END_CHARS) capitalized else "$capitalized."
    }

    fun formatDePlace(place: String): String {
        val trimmed = place.trim()
        if (trimmed.isEmpty()) return "de votre secteur"
        val lower = trimmed.lowercase(Locale.FRANCE)
        val firstChar = lower.firstOrNull()
        val isAspiratedH = lower.startsWith("haut") || lower.startsWith("havre")
        return when {
            lower.startsWith("le ") -> "du ${trimmed.substring(3)}"
            lower.startsWith("les ") -> "des ${trimmed.substring(4)}"
            firstChar != null && firstChar in VOWEL_ELISION_CHARS && !isAspiratedH -> "d'$trimmed"
            else -> "de $trimmed"
        }
    }

    fun formatAreaWithOptionalCity(areaDisplay: String, cityName: String): String {
        val cleanCity = cityName.trim()
        if (cleanCity.isBlank() || areaDisplay.contains(cleanCity, ignoreCase = true)) {
            return areaDisplay
        }
        return "$areaDisplay ($cleanCity)"
    }

    private fun isLikelyEnglishCapSummary(text: String): Boolean {
        val matches = CAP_ENGLISH_BOILERPLATE_REGEX.findAll(text).count()
        return matches >= 2 && !text.contains("Vigilance", ignoreCase = true) && !text.contains("prév", ignoreCase = true)
    }

    private fun isFrenchGeoRegion(latitude: Double, longitude: Double): Boolean {
        return (latitude in 41.2..51.3 && longitude in -5.3..9.8) || // Metropolitan France + Monaco + Andorra
            (latitude in 15.7..16.6 && longitude in -61.9..-60.9) || // Guadeloupe
            (latitude in 14.3..14.9 && longitude in -61.3..-60.7) || // Martinique
            (latitude in 2.0..5.9 && longitude in -54.7..-51.5) ||    // Guyane
            (latitude in -21.5..-20.8 && longitude in 55.1..55.9) ||  // La Réunion
            (latitude in -13.1..-12.6 && longitude in 44.9..45.4)     // Mayotte
    }

    /**
     * Resolves the official French 2-digit or 3-digit department code (e.g. "60" for Oise, "95" for Val-d'Oise)
     * from any CityLocation (via department string, 5-digit French postal code, or name).
     * Never misclassifies foreign 5-digit postal codes (e.g. Chicago 60601, Dallas 75201) as French departments.
     */
    fun resolveDepartmentCode(location: CityLocation): String? {
        val cc = location.countryCode.trim().uppercase(Locale.ROOT)
        if (cc.isNotEmpty() && cc !in FRENCH_VIGILANCE_COUNTRIES) {
            return null
        }
        if (!location.isDefault && !isFrenchGeoRegion(location.latitude, location.longitude)) {
            return null
        }

        // 1. Check explicit "(60)" or "(95)" in location.department
        val parensMatch = PARENS_CODE_REGEX.find(location.department)
        if (parensMatch != null) {
            return parensMatch.groupValues[1].uppercase(Locale.FRANCE)
        }

        // 2. Match normalized department name before trusting raw 5-digit postcodes near European borders
        val normDept = normalizeText(location.department.substringBefore("•").substringBefore("("))
        if (normDept.isNotBlank()) {
            FRENCH_DEPT_NAME_TO_CODE[normDept]?.let { return it }
            val padded = " $normDept "
            FRENCH_DEPT_NAME_ENTRIES_BY_LENGTH.firstOrNull { (k, _) -> padded.contains(" $k ") }?.let { return it.value }
        }

        // 3. Check 5-digit French postal code only when location has verified French provenance
        val hasVerifiedFrenchOrigin = cc in FRENCH_VIGILANCE_COUNTRIES ||
            location.isDefault ||
            (location.id.startsWith("city_") && !location.isGps) ||
            location.id.startsWith("pop_") ||
            location.id.startsWith("fr_")
        val postal = location.postalCode.trim()
        if (hasVerifiedFrenchOrigin && postal.length == 5 && postal.all { it.isDigit() }) {
            return when {
                postal.startsWith("980") -> "99" // Monaco
                postal.startsWith("97") || postal.startsWith("98") -> postal.substring(0, 3)
                postal.startsWith("200") || postal.startsWith("201") -> "2A"
                postal.startsWith("202") || postal.startsWith("206") -> "2B"
                else -> postal.substring(0, 2)
            }
        }

        // 4. Narrow coordinate fallback strictly for unnamed GPS fixes inside the Méru / South-Oise basin
        if (location.department.isBlank() && location.postalCode.isBlank() &&
            location.latitude in 49.18..49.55 && location.longitude in 1.90..2.50
        ) {
            return "60"
        }

        return null
    }

    fun formatOfficialDepartmentLabel(location: CityLocation): String {
        val code = resolveDepartmentCode(location) ?: return location.localizedDepartment().ifBlank { location.localizedDisplayName() }
        val name = CODE_TO_FRENCH_DEPT_NAME[code]
        return if (name != null) "$name ($code)" else location.localizedDepartment().ifBlank { AppStrings.tr("Département $code", "Department $code") }
    }

    fun isOpenDataSoftPayloadStale(
        records: JSONArray,
        deptCode: String,
        nowMillis: Long
    ): Boolean {
        val coastalDomain = "${deptCode}10"
        var matchingCount = 0
        var withEndTimeCount = 0
        var expiredCount = 0
        var withProductTimeCount = 0
        var freshProductTimeCount = 0

        val recordCount = records.length().coerceAtMost(MAX_OPENDATA_RECORDS)
        for (i in 0 until recordCount) {
            val rec = records.optJSONObject(i) ?: continue
            val domain = rec.optString("domain_id")
            if (!domain.equals(deptCode, ignoreCase = true) && !domain.equals(coastalDomain, ignoreCase = true)) {
                continue
            }
            matchingCount++

            val productIso = if (rec.isNull("product_datetime")) null else {
                rec.optString("product_datetime", "").takeUnless { it.isBlank() || it.equals("null", ignoreCase = true) }
            }
            val productMs = parseIsoTimestampToEpochMillis(productIso)
            if (productMs != null) {
                withProductTimeCount++
                if (nowMillis - productMs <= MAX_OPENDATA_PRODUCT_AGE_MS) {
                    freshProductTimeCount++
                }
            }

            val endIso = if (rec.isNull("end_time")) null else {
                rec.optString("end_time", "").takeUnless { it.isBlank() || it.equals("null", ignoreCase = true) }
            }
            val endMs = parseIsoTimestampToEpochMillis(endIso)
            if (endMs != null) {
                withEndTimeCount++
                if (endMs < nowMillis) {
                    expiredCount++
                }
            }
        }

        if (matchingCount == 0) return false
        val allProductTimesStale = withProductTimeCount > 0 && freshProductTimeCount == 0
        val allEndTimesExpired = withEndTimeCount > 0 && expiredCount == withEndTimeCount
        return allProductTimesStale || allEndTimesExpired
    }

    fun parseMeteoFranceOpenDataJson(
        jsonStr: String,
        deptCode: String,
        deptName: String,
        cityName: String,
        liveStormName: String?,
        nowMillis: Long? = System.currentTimeMillis()
    ): List<WeatherAlert> {
        val results = mutableListOf<WeatherAlert>()
        val coastalDomain = "${deptCode}10"
        try {
            val root = JSONObject(jsonStr)
            val records = root.optJSONArray("results") ?: return emptyList()
            val areaDisplay = if (deptName.isNotBlank()) "$deptName ($deptCode)" else AppStrings.tr("Département $deptCode", "Department $deptCode")

            data class PhenomenonRecord(
                val phenomId: String,
                val maxColorId: Int,
                val hasToday: Boolean,
                val hasTomorrow: Boolean,
                val beginIso: String?,
                val endIso: String?
            )

            val byPhenom = LinkedHashMap<String, PhenomenonRecord>()
            val recordCount = records.length().coerceAtMost(MAX_OPENDATA_RECORDS)
            for (i in 0 until recordCount) {
                val rec = records.optJSONObject(i) ?: continue
                val domain = rec.optString("domain_id")
                if (!domain.equals(deptCode, ignoreCase = true) && !domain.equals(coastalDomain, ignoreCase = true)) continue
                val colorId = rec.optInt("color_id", 1)
                if (colorId <= 1) continue // 1 = Vert

                val phenomInt = rec.optInt("phenomenon_id", 0)
                if (phenomInt !in VALID_MF_PHENOMENON_IDS) continue
                val phenomId = phenomInt.toString()
                val echeance = if (rec.isNull("echeance")) "J" else rec.optString("echeance", "J")
                val beginIso = if (rec.isNull("begin_time")) null else {
                    rec.optString("begin_time", "").takeUnless { it.isBlank() || it.equals("null", ignoreCase = true) }
                }
                val endIso = if (rec.isNull("end_time")) null else {
                    rec.optString("end_time", "").takeUnless { it.isBlank() || it.equals("null", ignoreCase = true) }
                }
                val endMs = parseIsoTimestampToEpochMillis(endIso)
                if (nowMillis != null && endMs != null && endMs < nowMillis) {
                    continue
                }

                val existing = byPhenom[phenomId]
                if (existing == null) {
                    byPhenom[phenomId] = PhenomenonRecord(
                        phenomId = phenomId,
                        maxColorId = colorId,
                        hasToday = echeance.equals("J", ignoreCase = true),
                        hasTomorrow = echeance.equals("J1", ignoreCase = true),
                        beginIso = beginIso,
                        endIso = endIso
                    )
                } else {
                    val earlierBegin = pickEarlierIso(existing.beginIso, beginIso)
                    val laterEnd = pickLaterIso(existing.endIso, endIso)
                    byPhenom[phenomId] = existing.copy(
                        maxColorId = maxOf(existing.maxColorId, colorId),
                        hasToday = existing.hasToday || echeance.equals("J", ignoreCase = true),
                        hasTomorrow = existing.hasTomorrow || echeance.equals("J1", ignoreCase = true),
                        beginIso = earlierBegin,
                        endIso = laterEnd
                    )
                }
            }

            for ((phenomId, rec) in byPhenom) {
                val level = mapMfColorIdToVigilanceLevel(rec.maxColorId)
                val phenomenonTitle = mapMfPhenomenonIdToName(phenomId)
                val isWindRainOrStorm = phenomId in WIND_RAIN_OR_STORM_PHENOM_IDS
                val eventBadge = if (isWindRainOrStorm) liveStormName else null
                val windowLabel = formatOfficialValidityWindow(rec.beginIso, rec.endIso, rec.hasToday, rec.hasTomorrow)
                val areaWithCity = formatAreaWithOptionalCity(areaDisplay, cityName)
                val levelTitle = vigilanceLevelTitle(level)
                val timeSpanLabel = when {
                    rec.hasToday && rec.hasTomorrow -> AppStrings.tr("Aujourd'hui & Demain", "Today & Tomorrow")
                    rec.hasTomorrow && !rec.hasToday -> AppStrings.tr("Demain", "Tomorrow")
                    else -> AppStrings.tr("Aujourd'hui", "Today")
                }

                val desc = polishAlertSentence(
                    buildString {
                        if (!eventBadge.isNullOrBlank()) {
                            append("$eventBadge — ")
                        }
                        if (AppStrings.isEn) {
                            append("Météo-France $levelTitle for \"$phenomenonTitle\" active in $areaWithCity")
                            if (windowLabel.isNotBlank()) {
                                append(" (official window: $windowLabel)")
                            }
                            append(
                                when (level) {
                                    VigilanceLevel.ROUGE -> ". Major danger: stay indoors and follow official authority instructions."
                                    VigilanceLevel.ORANGE -> ". Dangerous weather: limit travel and follow safety guidance."
                                    else -> ". Stay attentive if engaging in weather-sensitive outdoor activities."
                                }
                            )
                        } else {
                            append("$levelTitle Météo-France « $phenomenonTitle » en vigueur sur le département $areaWithCity")
                            if (windowLabel.isNotBlank()) {
                                append(" (créneau officiel : $windowLabel)")
                            }
                            append(
                                when (level) {
                                    VigilanceLevel.ROUGE -> ". Danger majeur : restez impérativement à l'abri et suivez les consignes des autorités."
                                    VigilanceLevel.ORANGE -> ". Phénomène dangereux : limitez vos déplacements et suivez les consignes de sécurité."
                                    else -> ". Soyez attentif si vous pratiquez des activités sensibles au risque météorologique."
                                }
                            )
                        }
                    }
                )

                results.add(
                    WeatherAlert(
                        id = "mf_opendata_${deptCode}_$phenomId",
                        level = level,
                        phenomenon = phenomenonTitle,
                        description = desc,
                        timeSpan = timeSpanLabel,
                        recommendations = getOfficialRecommendationsForPhenomenon(phenomenonTitle, level, cityName),
                        eventName = eventBadge,
                        sourceLabel = if (AppStrings.isEn) "Météo-France Official Warning ($deptCode)" else "Météo-France Vigilance Officielle ($deptCode)",
                        metricBadge = windowLabel.takeIf { it.isNotBlank() }
                    )
                )
            }
        } catch (_: Exception) {}
        return results
    }

    fun pickEarlierIso(a: String?, b: String?): String? {
        if (a == null) return b
        if (b == null) return a
        val ta = parseIsoTimestampToEpochMillis(a) ?: return a
        val tb = parseIsoTimestampToEpochMillis(b) ?: return a
        return if (tb < ta) b else a
    }

    fun pickLaterIso(a: String?, b: String?): String? {
        if (a == null) return b
        if (b == null) return a
        val ta = parseIsoTimestampToEpochMillis(a) ?: return a
        val tb = parseIsoTimestampToEpochMillis(b) ?: return a
        return if (tb > ta) b else a
    }

    fun formatOfficialValidityWindow(
        beginIso: String?,
        endIso: String?,
        hasToday: Boolean,
        hasTomorrow: Boolean
    ): String {
        val startHour = parseIsoUtcToParisHour(beginIso)
        val endHour = parseIsoUtcToParisHour(endIso)
        val dayPrefix = when {
            hasToday && hasTomorrow -> AppStrings.tr("Aujourd'hui & Demain", "Today & Tomorrow")
            hasTomorrow && !hasToday -> AppStrings.tr("Demain", "Tomorrow")
            else -> AppStrings.tr("Aujourd'hui", "Today")
        }
        return if (startHour != null && endHour != null) {
            if (startHour == endHour) "$dayPrefix (${AppStrings.tr("toute la journée", "all day")})" else "$dayPrefix ($startHour–$endHour)"
        } else {
            dayPrefix
        }
    }

    /**
     * Parses ISO-8601 timestamps honoring explicit offsets (`Z`, `+01:00`, `+02:00`, `+0100`, etc.)
     * without stripping the timezone offset to UTC.
     */
    fun parseIsoTimestampToEpochMillis(iso: String?): Long? {
        if (iso.isNullOrBlank()) return null
        return try {
            val trimmed = iso.trim()
            val tzOffsetMs: Long
            val baseDateTime: String
            when {
                trimmed.endsWith("Z", ignoreCase = true) -> {
                    tzOffsetMs = 0L
                    baseDateTime = trimmed.dropLast(1)
                }
                else -> {
                    val tzMatch = ISO_TZ_OFFSET_REGEX.find(trimmed)
                    if (tzMatch != null) {
                        val sign = if (tzMatch.groupValues[1] == "-") -1L else 1L
                        val hours = tzMatch.groupValues[2].toLongOrNull() ?: 0L
                        val mins = tzMatch.groupValues[3].toLongOrNull() ?: 0L
                        tzOffsetMs = sign * (hours * 3_600_000L + mins * 60_000L)
                        baseDateTime = trimmed.substring(0, tzMatch.range.first)
                    } else {
                        tzOffsetMs = 0L
                        baseDateTime = trimmed
                    }
                }
            }
            val noMillis = baseDateTime.substringBefore(".")
            val pattern = if (noMillis.length == 16) "yyyy-MM-dd'T'HH:mm" else "yyyy-MM-dd'T'HH:mm:ss"
            val parsedUtcMs = DateFormatCache.parse(pattern, noMillis, Locale.US, "UTC")?.time ?: return null
            parsedUtcMs - tzOffsetMs
        } catch (_: Exception) {
            null
        }
    }

    private fun parseIsoUtcToParisHour(iso: String?): String? {
        val epochMs = parseIsoTimestampToEpochMillis(iso) ?: return null
        return try {
            val pattern = if (AppStrings.isEn) "HH:00" else "HH'h'"
            DateFormatCache.format(pattern, Date(epochMs), AppStrings.locale, "Europe/Paris")
        } catch (_: Exception) {
            null
        }
    }

    internal fun containsForbiddenXmlDeclarations(xml: String): Boolean =
        xml.contains("<!DOCTYPE", ignoreCase = true) ||
            xml.contains("<!ENTITY", ignoreCase = true) ||
            XML_FORBIDDEN_DECL_REGEX.containsMatchIn(xml)

    fun parseMeteoAlarmFranceAtomXml(
        xml: String,
        deptCode: String,
        deptName: String,
        cityName: String,
        liveStormName: String? = null,
        nowMillis: Long = System.currentTimeMillis()
    ): List<WeatherAlert> {
        if (xml.isBlank() || containsForbiddenXmlDeclarations(xml)) return emptyList()
        val dedupedByFamily = LinkedHashMap<String, WeatherAlert>()
        val normTargetDept = normalizeText(deptName)
        if (normTargetDept.isBlank() && deptCode.isBlank()) return emptyList()
        val seenCapIds = HashSet<String>()
        val parisTz = TimeZone.getTimeZone("Europe/Paris")
        val parisDateFmt = DateFormatCache.get("yyyy-MM-dd", Locale.US, "Europe/Paris")
        val tomorrowIsoDate = Calendar.getInstance(parisTz).apply {
            timeInMillis = nowMillis
            add(Calendar.DAY_OF_YEAR, 1)
        }.let { parisDateFmt.format(it.time) }

        try {
            val factory = XmlPullParserFactory.newInstance()
            factory.isNamespaceAware = false
            val docDeclDisabled = try {
                factory.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false)
                !factory.getFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL)
            } catch (_: Exception) {
                false
            }
            if (!docDeclDisabled) return emptyList()
            val parser = factory.newPullParser()
            val parserDocDeclDisabled = try {
                parser.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false)
                !parser.getFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL)
            } catch (_: Exception) {
                false
            }
            if (!parserDocDeclDisabled) return emptyList()
            parser.setInput(StringReader(xml))

            var inEntry = false
            val entryIdBuf = StringBuilder()
            val titleBuf = StringBuilder()
            val summaryBuf = StringBuilder()
            val areaDescBuf = StringBuilder()
            val eventBuf = StringBuilder()
            val onsetIsoBuf = StringBuilder()
            val effectiveIsoBuf = StringBuilder()
            val expiresIsoBuf = StringBuilder()
            val statusBuf = StringBuilder()
            val msgTypeBuf = StringBuilder()
            val awarenessLevelBuf = StringBuilder()
            val awarenessTypeBuf = StringBuilder()
            val paramNameBuf = StringBuilder()
            val paramValueBuf = StringBuilder()
            var currentTag = ""

            var eventType = parser.eventType
            while (eventType != XmlPullParser.END_DOCUMENT) {
                when (eventType) {
                    XmlPullParser.START_TAG -> {
                        currentTag = parser.name.substringAfter(':')
                        if (currentTag.equals("entry", ignoreCase = true)) {
                            inEntry = true
                            entryIdBuf.setLength(0)
                            titleBuf.setLength(0)
                            summaryBuf.setLength(0)
                            areaDescBuf.setLength(0)
                            eventBuf.setLength(0)
                            onsetIsoBuf.setLength(0)
                            effectiveIsoBuf.setLength(0)
                            expiresIsoBuf.setLength(0)
                            statusBuf.setLength(0)
                            msgTypeBuf.setLength(0)
                            awarenessLevelBuf.setLength(0)
                            awarenessTypeBuf.setLength(0)
                            paramNameBuf.setLength(0)
                            paramValueBuf.setLength(0)
                        } else if (inEntry && currentTag.equals("parameter", ignoreCase = true)) {
                            paramNameBuf.setLength(0)
                            paramValueBuf.setLength(0)
                        } else if (inEntry && currentTag.equals("valueName", ignoreCase = true)) {
                            paramNameBuf.setLength(0)
                        } else if (inEntry && currentTag.equals("value", ignoreCase = true)) {
                            paramValueBuf.setLength(0)
                        }
                    }
                    XmlPullParser.TEXT -> {
                        if (inEntry) {
                            val text = parser.text
                            if (!text.isNullOrEmpty()) {
                                when (currentTag.lowercase(Locale.ROOT)) {
                                    "id", "identifier" -> appendBounded(entryIdBuf, text, MAX_CAP_FIELD_CHARS)
                                    "title" -> appendBounded(titleBuf, text, MAX_CAP_FIELD_CHARS)
                                    "summary", "description" -> appendBounded(summaryBuf, text, MAX_CAP_SUMMARY_CHARS)
                                    "areadesc" -> appendBounded(areaDescBuf, text, MAX_CAP_FIELD_CHARS)
                                    "event" -> appendBounded(eventBuf, text, MAX_CAP_FIELD_CHARS)
                                    "onset" -> appendBounded(onsetIsoBuf, text, MAX_CAP_FIELD_CHARS)
                                    "effective" -> appendBounded(effectiveIsoBuf, text, MAX_CAP_FIELD_CHARS)
                                    "expires" -> appendBounded(expiresIsoBuf, text, MAX_CAP_FIELD_CHARS)
                                    "status" -> appendBounded(statusBuf, text, MAX_CAP_FIELD_CHARS)
                                    "msgtype", "message_type" -> appendBounded(msgTypeBuf, text, MAX_CAP_FIELD_CHARS)
                                    "valuename" -> appendBounded(paramNameBuf, text, MAX_CAP_FIELD_CHARS)
                                    "value" -> appendBounded(paramValueBuf, text, MAX_CAP_FIELD_CHARS)
                                }
                            }
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        val endTag = parser.name.substringAfter(':')
                        if (inEntry) {
                            when {
                                endTag.equals("value", ignoreCase = true) -> {
                                    val pName = paramNameBuf.toString().trim()
                                    val pVal = paramValueBuf.toString().trim()
                                    if (pName.contains("awareness_level", ignoreCase = true)) {
                                        appendBounded(awarenessLevelBuf, pVal, MAX_CAP_FIELD_CHARS)
                                    } else if (pName.contains("awareness_type", ignoreCase = true)) {
                                        appendBounded(awarenessTypeBuf, pVal, MAX_CAP_FIELD_CHARS)
                                    }
                                    paramValueBuf.setLength(0)
                                }
                                endTag.equals("parameter", ignoreCase = true) -> {
                                    paramNameBuf.setLength(0)
                                    paramValueBuf.setLength(0)
                                }
                                endTag.equals("entry", ignoreCase = true) -> {
                                    inEntry = false
                                    val entryId = entryIdBuf.toString().trim()
                                    val title = titleBuf.toString().trim()
                                    val summary = summaryBuf.toString().trim()
                                    val areaDesc = areaDescBuf.toString().trim()
                                    val event = eventBuf.toString().trim()
                                    val onsetIso = onsetIsoBuf.toString().trim().ifEmpty { effectiveIsoBuf.toString().trim() }
                                    val expiresIso = expiresIsoBuf.toString().trim()
                                    val status = statusBuf.toString().trim()
                                    val msgType = msgTypeBuf.toString().trim()
                                    val awarenessLevel = awarenessLevelBuf.toString().trim()
                                    val awarenessType = awarenessTypeBuf.toString().trim()

                                    val isCancelledOrNonActual = msgType.equals("Cancel", ignoreCase = true) ||
                                        msgType.equals("Error", ignoreCase = true) ||
                                        status.equals("Test", ignoreCase = true) ||
                                        status.equals("Exercise", ignoreCase = true) ||
                                        status.equals("Draft", ignoreCase = true)

                                    // Strict exact match on <cap:areaDesc> so "Oise" (60) NEVER matches "Val-d'Oise" (95)
                                    val normAreaDesc = normalizeText(areaDesc)
                                    val matchesDept = (normTargetDept.isNotBlank() && normAreaDesc == normTargetDept) ||
                                        normAreaDesc == deptCode.lowercase(Locale.ROOT) ||
                                        normAreaDesc == "${deptCode}10".lowercase(Locale.ROOT)

                                    val isExpired = isCapEntryExpired(expiresIso, nowMillis)
                                    val isDuplicateEntryId = matchesDept && entryId.isNotEmpty() && !seenCapIds.add(entryId)

                                    if (!isCancelledOrNonActual && !isDuplicateEntryId && matchesDept && !isExpired) {
                                        val level = parseCapAwarenessLevel(awarenessLevel, title, summary, event)
                                        if (level != VigilanceLevel.VERT) {
                                            val phenomLocalized = translateCapEventToFrench(event, awarenessType, title)
                                            val familyKey = canonicalPhenomenonFamilyKey(phenomLocalized)
                                            val existingAlert = dedupedByFamily[familyKey]
                                            val canInsertOrUpgrade = if (existingAlert != null) {
                                                level.ordinal > existingAlert.level.ordinal
                                            } else {
                                                dedupedByFamily.size < MAX_PARSED_ALERTS
                                            }
                                            if (canInsertOrUpgrade) {
                                                val isWindRainOrStorm = isWindRainOrStormPhenomenon(phenomLocalized)
                                                val namedStorm = extractNamedStormOrTornado("$title $summary $event")
                                                    ?: (if (isWindRainOrStorm) liveStormName else null)
                                                val cleanSummary = polishAlertSentence(summary)
                                                val areaLabel = if (deptName.isNotBlank()) "$deptName ($deptCode)" else cityName
                                                val finalDesc = if (!AppStrings.isEn && cleanSummary.length >= 25 && !isLikelyEnglishCapSummary(cleanSummary)) {
                                                    cleanSummary
                                                } else {
                                                    buildOfficialMfDescription(phenomLocalized, level, areaLabel, cityName, namedStorm, null)
                                                }
                                                val onsetMs = parseIsoTimestampToEpochMillis(onsetIso)
                                                val timeSpanLabel = if (onsetMs != null && parisDateFmt.format(Date(onsetMs)) >= tomorrowIsoDate) {
                                                    AppStrings.tr("Demain", "Tomorrow")
                                                } else {
                                                    AppStrings.tr("Aujourd'hui", "Today")
                                                }

                                                dedupedByFamily[familyKey] = WeatherAlert(
                                                    id = "cap_${deptCode}_${normalizeText(phenomLocalized).replace(' ', '_')}_${level.name}",
                                                    level = level,
                                                    phenomenon = phenomLocalized,
                                                    description = finalDesc,
                                                    timeSpan = timeSpanLabel,
                                                    recommendations = getOfficialRecommendationsForPhenomenon(phenomLocalized, level, cityName),
                                                    eventName = namedStorm,
                                                    sourceLabel = if (AppStrings.isEn) "Météo-France • Official CAP Feed" else "Météo-France • Flux CAP Officiel"
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        currentTag = ""
                    }
                }
                eventType = parser.next()
            }
        } catch (_: Exception) {}

        return dedupedByFamily.values.toList()
    }

    private fun isCapEntryExpired(expiresIso: String, nowMillis: Long): Boolean {
        val expMs = parseIsoTimestampToEpochMillis(expiresIso) ?: return false
        return expMs < nowMillis
    }

    fun isWindRainOrStormPhenomenon(phenomenon: String): Boolean {
        val norm = normalizeText(phenomenon)
        return norm.contains("vent") ||
            norm.contains("wind") ||
            norm.contains("pluie") ||
            norm.contains("rain") ||
            norm.contains("orage") ||
            norm.contains("thunder") ||
            norm.contains("storm") ||
            norm.contains("tempete") ||
            norm.contains("tornad")
    }

    fun isSamePhenomenonFamily(a: String, b: String): Boolean {
        val na = normalizeText(a)
        val nb = normalizeText(b)
        if (na == nb) return true
        val isWindA = na.contains("vent") || na.contains("wind") || na.contains("tornad")
        val isWindB = nb.contains("vent") || nb.contains("wind") || nb.contains("tornad")
        if (isWindA && isWindB) return true
        val isRainFloodA = na.contains("pluie") || na.contains("rain")
        val isRainFloodB = nb.contains("pluie") || nb.contains("rain")
        if (isRainFloodA && isRainFloodB) return true
        val isRiverFloodA = !isRainFloodA && (na.contains("crue") || na.contains("inond") || na.contains("flood"))
        val isRiverFloodB = !isRainFloodB && (nb.contains("crue") || nb.contains("inond") || nb.contains("flood"))
        if (isRiverFloodA && isRiverFloodB) return true
        val isStormA = na.contains("orage") || na.contains("thunder")
        val isStormB = nb.contains("orage") || nb.contains("thunder")
        if (isStormA && isStormB) return true
        val isSnowA = na.contains("neige") || na.contains("verglas") || na.contains("snow") || na.contains("ice")
        val isSnowB = nb.contains("neige") || nb.contains("verglas") || nb.contains("snow") || nb.contains("ice")
        if (isSnowA && isSnowB) return true
        val isHeatA = na.contains("canicule") || na.contains("heat")
        val isHeatB = nb.contains("canicule") || nb.contains("heat")
        if (isHeatA && isHeatB) return true
        val isColdA = na.contains("froid") || na.contains("cold")
        val isColdB = nb.contains("froid") || nb.contains("cold")
        if (isColdA && isColdB) return true
        return false
    }

    /**
     * Extracts official named storms or tornadoes from Météo-France / MeteoAlarm bulletin text
     * (e.g., "Tempête Benjamin", "Tempête Austen", "Tornade EF2 d'Ermont", "Dépression Claudia").
     */
    fun extractNamedStormOrTornado(rawText: String): String? {
        if (rawText.isBlank()) return null

        val match = STORM_NAME_REGEX.find(rawText)
        if (match != null) {
            val kindRaw = match.groupValues.getOrNull(1)?.lowercase(Locale.FRANCE).orEmpty()
            val candidateName = match.groupValues.getOrNull(2)?.trim().orEmpty()
            if (candidateName.isNotEmpty() && normalizeText(candidateName) !in FORBIDDEN_STORM_WORDS_NORMALIZED) {
                val prefix = when {
                    kindRaw.contains("tornade") || kindRaw.contains("tornado") || kindRaw.contains("tourbillon") -> AppStrings.tr("Tornade", "Tornado")
                    kindRaw.contains("ouragan") || kindRaw.contains("hurricane") -> AppStrings.tr("Ouragan", "Hurricane")
                    kindRaw.contains("depression") || kindRaw.contains("dépression") -> AppStrings.tr("Dépression", "Depression")
                    else -> AppStrings.tr("Tempête", "Storm")
                }
                return "$prefix $candidateName"
            }
        }
        return null
    }

    private fun mapMfColorIdToVigilanceLevel(colorId: Int): VigilanceLevel {
        return when (colorId) {
            4 -> VigilanceLevel.ROUGE
            3 -> VigilanceLevel.ORANGE
            2 -> VigilanceLevel.JAUNE
            else -> VigilanceLevel.VERT
        }
    }

    private fun mapMfPhenomenonIdToName(phenomId: String): String {
        return when (phenomId.trim()) {
            "1" -> AppStrings.tr("Vent violent", "Severe Wind")
            "2" -> AppStrings.tr("Pluie-Inondation", "Rain-Flood")
            "3" -> AppStrings.tr("Orages", "Thunderstorms")
            "4" -> AppStrings.tr("Crues", "River Flooding")
            "5" -> AppStrings.tr("Neige-Verglas", "Snow-Ice")
            "6" -> AppStrings.tr("Canicule", "Heatwave")
            "7" -> AppStrings.tr("Grand Froid", "Extreme Cold")
            "8" -> AppStrings.tr("Avalanches", "Avalanches")
            "9" -> AppStrings.tr("Vagues-Submersion", "Coastal Flooding")
            else -> AppStrings.tr("Vigilance Météo", "Weather Warning")
        }
    }

    private fun parseCapAwarenessLevel(
        awarenessLevel: String,
        title: String,
        summary: String,
        event: String = ""
    ): VigilanceLevel {
        val trimmedLevel = awarenessLevel.trim()
        when {
            trimmedLevel.startsWith("4") -> return VigilanceLevel.ROUGE
            trimmedLevel.startsWith("3") -> return VigilanceLevel.ORANGE
            trimmedLevel.startsWith("2") -> return VigilanceLevel.JAUNE
            trimmedLevel.startsWith("1") -> return VigilanceLevel.VERT
        }

        val blob = "$trimmedLevel $title $event $summary".lowercase(Locale.ROOT)
        return when {
            CAP_RED_WORD_REGEX.containsMatchIn(blob) -> VigilanceLevel.ROUGE
            CAP_ORANGE_WORD_REGEX.containsMatchIn(blob) -> VigilanceLevel.ORANGE
            CAP_YELLOW_WORD_REGEX.containsMatchIn(blob) -> VigilanceLevel.JAUNE
            else -> VigilanceLevel.VERT
        }
    }

    private fun translateCapEventToFrench(
        event: String,
        awarenessType: String,
        title: String
    ): String {
        val typeCode = awarenessType.trim().substringBefore(";").trim()
        when (typeCode) {
            "1" -> return AppStrings.tr("Vent violent", "Severe Wind")
            "2" -> return AppStrings.tr("Neige-Verglas", "Snow-Ice")
            "3" -> return AppStrings.tr("Orages", "Thunderstorms")
            "4" -> return AppStrings.tr("Brouillard dense", "Dense Fog")
            "5" -> return AppStrings.tr("Canicule", "Heatwave")
            "6" -> return AppStrings.tr("Grand Froid", "Extreme Cold")
            "7" -> return AppStrings.tr("Vagues-Submersion", "Coastal Flooding")
            "9" -> return AppStrings.tr("Avalanches", "Avalanches")
            "10" -> return AppStrings.tr("Pluie-Inondation", "Rain-Flood")
            "12" -> return AppStrings.tr("Crues & Inondations", "River & Flash Flooding")
        }

        val blob = "$event $awarenessType $title".lowercase(Locale.ROOT)
        return when {
            blob.contains("tornad") -> AppStrings.tr("Tornade & Vent violent", "Tornado & Severe Wind")
            CAP_WIND_WORD_REGEX.containsMatchIn(blob) -> AppStrings.tr("Vent violent", "Severe Wind")
            CAP_THUNDER_WORD_REGEX.containsMatchIn(blob) -> AppStrings.tr("Orages", "Thunderstorms")
            CAP_RAIN_WORD_REGEX.containsMatchIn(blob) -> AppStrings.tr("Pluie-Inondation", "Rain-Flood")
            blob.contains("flood") || blob.contains("crue") || blob.contains("inond") -> AppStrings.tr("Crues & Inondations", "River & Flash Flooding")
            CAP_SNOW_ICE_WORD_REGEX.containsMatchIn(blob) -> AppStrings.tr("Neige-Verglas", "Snow-Ice")
            CAP_HEAT_WORD_REGEX.containsMatchIn(blob) -> AppStrings.tr("Canicule", "Heatwave")
            CAP_COLD_WORD_REGEX.containsMatchIn(blob) -> AppStrings.tr("Grand Froid", "Extreme Cold")
            blob.contains("coastal") || blob.contains("vague") || blob.contains("submersion") -> AppStrings.tr("Vagues-Submersion", "Coastal Flooding")
            blob.contains("avalanche") -> AppStrings.tr("Avalanches", "Avalanches")
            CAP_FOG_WORD_REGEX.containsMatchIn(blob) -> AppStrings.tr("Brouillard dense", "Dense Fog")
            else -> event.ifBlank { AppStrings.tr("Vigilance Météo-France", "Météo-France Weather Warning") }
        }
    }

    private fun buildOfficialMfDescription(
        phenomenonTitle: String,
        level: VigilanceLevel,
        areaDisplay: String,
        cityName: String,
        eventName: String?,
        bulletinText: String?
    ): String {
        if (!bulletinText.isNullOrBlank()) {
            return polishAlertSentence(bulletinText)
        }
        val levelLabel = vigilanceLevelTitle(level)
        val eventPrefix = if (!eventName.isNullOrBlank()) "$eventName — " else ""
        val areaWithCity = formatAreaWithOptionalCity(areaDisplay, cityName)
        return polishAlertSentence(
            if (AppStrings.isEn) {
                "${eventPrefix}Météo-France $levelLabel for \"$phenomenonTitle\" active in $areaWithCity. Follow hourly updates and safety precautions."
            } else {
                "${eventPrefix}$levelLabel Météo-France pour « $phenomenonTitle » en vigueur sur le secteur $areaWithCity. Suivez l'évolution horaire et respectez les consignes de prudence."
            }
        )
    }

    fun getOfficialRecommendationsForPhenomenon(
        phenomenon: String,
        level: VigilanceLevel,
        cityName: String
    ): List<String> {
        val norm = normalizeText(phenomenon)
        val enArea = cityName.trim().ifBlank { "your area" }
        val deCity = formatDePlace(cityName)
        val sectorPlace = if (cityName.isBlank()) "votre secteur" else "le secteur $deCity"
        return when {
            norm.contains("vent") || norm.contains("wind") || norm.contains("tempete") || norm.contains("storm") || norm.contains("tornad") -> {
                if (level == VigilanceLevel.ORANGE || level == VigilanceLevel.ROUGE) {
                    if (AppStrings.isEn) {
                        listOf(
                            "Limit travel and strictly avoid parks, forests, and wooded areas around $enArea (high risk of falling trees and branches).",
                            "Bring indoors or securely anchor wind-sensitive objects (garden furniture, scaffolding, temporary structures).",
                            "Never climb onto rooftops and never touch downed power lines."
                        )
                    } else {
                        listOf(
                            "Limitez vos déplacements et évitez impérativement les parcs, forêts et zones boisées autour $deCity (risque élevé de chutes d'arbres et de branches).",
                            "Mettez à l'abri ou fixez solidement les objets sensibles au vent (mobilier de jardin, échafaudages, grues).",
                            "N'intervenez en aucun cas sur les toitures et ne touchez jamais aux câbles électriques tombés au sol."
                        )
                    }
                } else {
                    if (AppStrings.isEn) {
                        listOf(
                            "Watch out for falling branches and flying debris in $enArea, especially in parks and wooded areas.",
                            "Take extra care against sudden crosswinds when riding a two-wheeler or driving on exposed roads."
                        )
                    } else {
                        listOf(
                            "Prenez garde aux chutes de branches et d'objets sur $sectorPlace, en particulier dans les parcs et zones boisées.",
                            "Soyez vigilant face aux écarts de trajectoire en deux-roues ou en véhicule sur les axes exposés."
                        )
                    }
                }
            }
            norm.contains("orage") || norm.contains("thunder") -> if (AppStrings.isEn) {
                listOf(
                    "As the storm approaches, secure belongings exposed to wind or hail and avoid unnecessary travel.",
                    "Never shelter under an isolated tree or carry an umbrella in open terrain around $enArea.",
                    "Avoid using wired phones or plugged-in electrical appliances during nearby lightning strikes."
                )
            } else {
                listOf(
                    "À l'approche de l'orage, mettez en sécurité vos biens exposés au vent ou à la grêle et évitez les déplacements.",
                    "Ne vous abritez jamais sous un arbre isolé ou sous un parapluie en zone dégagée autour $deCity.",
                    "Évitez d'utiliser le téléphone filaire et les appareils électriques branchés pendant les impacts de foudre proches."
                )
            }
            norm.contains("pluie") || norm.contains("rain") || norm.contains("crue") || norm.contains("inond") || norm.contains("flood") -> if (AppStrings.isEn) {
                listOf(
                    "Never enter, on foot or by car, a flooded road or underpass around $enArea.",
                    "Slow down, increase braking distance, and monitor rising local rivers and streams.",
                    "In flood-prone areas, move valuables and important documents out of basements and ground floors."
                )
            } else {
                listOf(
                    "Ne vous engagez en aucun cas, à pied ou en voiture, sur une voie immergée ou un passage souterrain autour $deCity.",
                    "Réduisez votre vitesse, augmentez les distances de sécurité et surveillez la montée des cours d'eau.",
                    "Dans les zones inondables, mettez hors d'eau les biens et documents situés en sous-sol."
                )
            }
            norm.contains("neige") || norm.contains("verglas") || norm.contains("snow") || norm.contains("ice") -> if (AppStrings.isEn) {
                listOf(
                    "Exercise extreme caution if you must travel around $enArea.",
                    "Plan your route in advance, equip your vehicle for winter conditions, and obey road closures and detours."
                )
            } else {
                listOf(
                    "Soyez très prudent et vigilant si vous devez absolument vous déplacer autour $deCity.",
                    "Préparez votre itinéraire, équipez votre véhicule et respectez les restrictions de circulation et déviations."
                )
            }
            norm.contains("canicule") || norm.contains("heat") -> if (AppStrings.isEn) {
                listOf(
                    "Drink water regularly without waiting to feel thirsty and keep your home cool.",
                    "Avoid outdoor activity and intense exertion during the hottest hours (11:00–17:00) and check on vulnerable relatives."
                )
            } else {
                listOf(
                    "Buvez régulièrement de l'eau sans attendre d'avoir soif et maintenez votre logement frais.",
                    "Évitez les sorties et efforts physiques aux heures les plus chaudes (11h–17h) et prenez des nouvelles de vos proches vulnérables."
                )
            }
            norm.contains("froid") || norm.contains("cold") -> if (AppStrings.isEn) {
                listOf(
                    "Cover your extremities well and limit intense outdoor physical exertion in severe cold.",
                    "Ensure proper ventilation when using supplemental heating appliances (carbon monoxide risk)."
                )
            } else {
                listOf(
                    "Couvrez-vous particulièrement les extrémités et limitez les efforts physiques intenses en extérieur par grand froid.",
                    "Assurez-vous de la bonne ventilation de vos appareils de chauffage d'appoint (risque de monoxyde de carbone)."
                )
            }
            norm.contains("vague") || norm.contains("submersion") || norm.contains("coastal") || norm.contains("wave") -> if (AppStrings.isEn) {
                listOf(
                    "Stay well away from coastlines, seawalls, piers, and estuaries exposed to heavy waves.",
                    "Avoid going out to sea or water sports and watch rising tide levels."
                )
            } else {
                listOf(
                    "Tenez-vous éloigné des côtes, digues, jetées et estuaires exposés aux fortes vagues.",
                    "Évitez toute sortie en mer ou activité nautique et surveillez la montée de la marée."
                )
            }
            norm.contains("avalanche") -> if (AppStrings.isEn) {
                listOf(
                    "Stay off-piste and strictly obey ski area closures and ski patrol instructions.",
                    "Check the official avalanche bulletin before any mountain travel."
                )
            } else {
                listOf(
                    "Ne pratiquez pas le hors-piste et respectez strictement les fermetures de domaines et consignes des pisteurs.",
                    "Consultez le Bulletin d'Estimation du Risque d'Avalanche (BERA) avant tout déplacement en montagne."
                )
            }
            norm.contains("brouillard") || norm.contains("fog") -> if (AppStrings.isEn) {
                listOf(
                    "Slow down significantly, turn on dipped headlights and fog lights, and increase following distances.",
                    "Avoid overtaking on secondary roads around $enArea while visibility remains reduced."
                )
            } else {
                listOf(
                    "Réduisez nettement votre vitesse, allumez vos feux de croisement et de brouillard et augmentez les distances de sécurité.",
                    "Évitez les dépassements sur le réseau secondaire autour $deCity tant que la visibilité reste réduite."
                )
            }
            else -> if (AppStrings.isEn) {
                listOf(
                    "Stay updated on how weather conditions evolve in $enArea.",
                    "Adapt your travel and outdoor activities to the forecast conditions."
                )
            } else {
                listOf(
                    "Tenez-vous informé de l'évolution de la situation météorologique sur $sectorPlace.",
                    "Adaptez vos déplacements et vos activités extérieures aux conditions annoncées."
                )
            }
        }
    }

    fun normalizeText(input: String): String {
        if (input.isBlank()) return ""
        val decomposed = Normalizer.normalize(input.trim(), Normalizer.Form.NFD)
        return DIACRITICS_REGEX.replace(decomposed, "")
            .lowercase(Locale.FRANCE)
            .replace('-', ' ')
            .replace('\'', ' ')
            .replace('’', ' ')
            .replace(MULTI_SPACE_REGEX, " ")
            .trim()
    }
}
