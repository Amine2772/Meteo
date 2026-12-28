package fr.meteomeru.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.Checkroom
import androidx.compose.material.icons.rounded.DeviceThermostat
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.Park
import androidx.compose.material.icons.rounded.Umbrella
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.meteomeru.app.data.model.CurrentConditions
import fr.meteomeru.app.data.model.DailyForecast
import fr.meteomeru.app.data.model.HourlyForecast
import fr.meteomeru.app.data.model.MinutelyRainSlot
import fr.meteomeru.app.data.model.VigilanceLevel
import fr.meteomeru.app.data.model.WeatherAlert
import fr.meteomeru.app.ui.theme.LocalExtendedColors
import fr.meteomeru.app.ui.theme.LocalWeatherUnits
import fr.meteomeru.app.ui.theme.WeatherAmber
import fr.meteomeru.app.ui.theme.WeatherCyan
import fr.meteomeru.app.ui.util.WeatherFormatters
import fr.meteomeru.app.ui.util.liquidGlassCard
import fr.meteomeru.app.util.AppStrings
import fr.meteomeru.app.util.WeatherUnits
import fr.meteomeru.app.util.isEnglish
import fr.meteomeru.app.util.tr
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt

@Immutable
data class SmartOutfitBadge(
    val label: String,
    val icon: ImageVector,
    val isAlertTone: Boolean = false
)

@Immutable
data class SmartWeatherAdvice(
    val greeting: String,
    val headline: String,
    val rainAdvice: String,
    val activityAdvice: String,
    val accentColor: Color,
    val icon: ImageVector,
    val rainIcon: ImageVector = Icons.Rounded.Umbrella,
    val activityIcon: ImageVector = Icons.Rounded.Checkroom,
    val activityAccentColor: Color = WeatherAmber,
    val outfitBadges: List<SmartOutfitBadge> = emptyList()
)

/**
 * Pure deterministic wardrobe & comfort advisor computing 2–4 concise micro-badges
 * from apparent temperature, 12h rain risk, gusts, UV index, and daily thermal amplitude.
 */
object SmartOutfitAdvisor {
    fun compute(
        current: CurrentConditions,
        hourly: List<HourlyForecast>,
        today: DailyForecast?,
        uvIndex: Double = 0.0,
        units: WeatherUnits = WeatherUnits()
    ): List<SmartOutfitBadge> {
        val badges = ArrayList<SmartOutfitBadge>(4)
        val feelsC = if (current.apparentTemperature.isFinite()) current.apparentTemperature else 15.0
        val safePrecip = if (current.precipitation.isFinite()) current.precipitation else 0.0
        val safeTemp = if (current.temperature.isFinite()) current.temperature else 15.0
        val next12h = hourly.take(12)
        val maxRainProb12h = next12h.maxOfOrNull { it.precipitationProbability } ?: 0
        val curGust = if (current.windGusts.isFinite()) current.windGusts else 0.0
        val hourlyMaxGust = next12h.map { it.windGusts }.filter { it.isFinite() }.maxOrNull() ?: 0.0
        val maxGust12h = maxOf(curGust, hourlyMaxGust)
        val safeUv = if (uvIndex.isFinite()) uvIndex else 0.0
        val safeTodayUv = if (today != null && today.uvIndexMax.isFinite()) today.uvIndexMax else 0.0
        val effectiveUv = maxOf(safeUv, safeTodayUv)

        // 1. Primary clothing layer based on apparent temperature (concise labels for 360dp+ screens)
        badges.add(
            when {
                feelsC <= 2.0 -> SmartOutfitBadge(AppStrings.tr("Grand froid", "Freezing cold"), Icons.Rounded.AcUnit, isAlertTone = true)
                feelsC <= 9.5 -> SmartOutfitBadge(AppStrings.tr("Manteau", "Warm coat"), Icons.Rounded.Checkroom)
                feelsC <= 16.5 -> SmartOutfitBadge(AppStrings.tr("Veste légère", "Light jacket"), Icons.Rounded.Checkroom)
                feelsC <= 24.5 -> SmartOutfitBadge(AppStrings.tr("Tenue légère", "Light layers"), Icons.Rounded.Checkroom)
                else -> SmartOutfitBadge(AppStrings.tr("Tenue respirante", "Breathable wear"), Icons.Rounded.WbSunny, isAlertTone = true)
            }
        )

        // 2. Rain gear if raining or significant rain risk within 12h
        if (safePrecip >= 0.1 || maxRainProb12h >= 40) {
            badges.add(SmartOutfitBadge(AppStrings.tr("Parapluie", "Umbrella"), Icons.Rounded.Umbrella, isAlertTone = true))
        }

        // 3. Windbreaker for strong gusts
        if (badges.size < 3 && maxGust12h >= 42.0) {
            badges.add(SmartOutfitBadge(AppStrings.tr("Coupe-vent", "Windbreaker"), Icons.Rounded.Air, isAlertTone = maxGust12h >= 55.0))
        }

        // 4. Sun / UV protection during daytime
        if (badges.size < 3 && current.isDay && (effectiveUv >= 3.5 || (current.weatherCode in 0..1 && safeTemp >= 18.0))) {
            badges.add(SmartOutfitBadge(AppStrings.tr("Lunettes UV", "Sunglasses"), Icons.Rounded.WbSunny))
        }

        // 5. Large daily thermal swing warning (cold morning -> mild afternoon or vice versa)
        if (badges.size < 3 && today != null && today.tempMax.isFinite() && today.tempMin.isFinite()) {
            val swingC = (today.tempMax - today.tempMin).coerceAtLeast(0.0)
            if (swingC >= 10.0) {
                val swingStr = WeatherFormatters.formatTemperatureDelta(
                    deltaC = swingC,
                    unit = units.temperature,
                    decimals = 0,
                    includeSign = false
                )
                badges.add(SmartOutfitBadge(AppStrings.tr("Écart $swingStr", "$swingStr swing"), Icons.Rounded.DeviceThermostat))
            }
        }

        return badges.take(3)
    }
}

/**
 * Natural conversational weather briefing localized to the active city.
 * Uses cached rounded-rect drawing for zero-allocation scrolling performance.
 */
@Composable
fun SmartDailyBriefingCard(
    current: CurrentConditions,
    hourly: List<HourlyForecast>,
    todayForecast: DailyForecast?,
    cityName: String = "Méru",
    uvIndex: Double = 0.0,
    isFromCache: Boolean = false,
    isOnline: Boolean = true,
    alerts: List<WeatherAlert> = emptyList(),
    minutely15Rain: List<MinutelyRainSlot> = emptyList(),
    todaySunrise: String? = null,
    todaySunset: String? = null,
    modifier: Modifier = Modifier
) {
    val units = LocalWeatherUnits.current
    val ext = LocalExtendedColors.current
    val cardBg = ext.cardBackground
    val cardBorder = ext.cardBorder
    val subPillBg = ext.pillBackground
    val subPillBorder = ext.divider
    val tagBadgeBg = ext.accentCyan.copy(alpha = 0.16f)
    val tagBadgeBorder = ext.accentCyan.copy(alpha = 0.36f)

    val isEn = isEnglish()
    val advice = remember(current, hourly, todayForecast, cityName, uvIndex, units, isEn, alerts, minutely15Rain, todaySunrise, todaySunset) {
        computeSmartWeatherAdvice(
            current = current,
            hourly = hourly,
            today = todayForecast,
            cityName = cityName,
            units = units,
            uvIndex = uvIndex,
            alerts = alerts,
            minutely15Rain = minutely15Rain,
            todaySunrise = todaySunrise ?: todayForecast?.sunrise,
            todaySunset = todaySunset ?: todayForecast?.sunset
        )
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .liquidGlassCard(
                backgroundColor = cardBg,
                borderColor = cardBorder,
                isDark = ext.isDark,
                cornerRadius = 22.dp
            )
            .testTag("smart_daily_briefing_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            // Header Row: Greeting + Contextual badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(ext.pillBackground),
                        contentAlignment = Alignment.Center
                    ) {
                        ModernWeatherIcon(
                            weatherCode = current.weatherCode,
                            isDay = current.isDay,
                            size = 24.dp,
                            animated = false
                        )
                    }
                    Spacer(modifier = Modifier.width(9.dp))
                    AutoResizedText(
                        text = advice.greeting,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.5.sp
                        ),
                        minFontSize = 11.5.sp,
                        color = ext.textPrimary,
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                Box(
                    modifier = Modifier
                        .drawWithCache {
                            val pillRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx())
                            val strokeW = 1.dp.toPx()
                            val half = strokeW / 2f
                            val stroke = Stroke(width = strokeW)
                            val topLeft = Offset(half, half)
                            val bSize = Size((size.width - strokeW).coerceAtLeast(0f), (size.height - strokeW).coerceAtLeast(0f))
                            onDrawBehind {
                                drawRoundRect(color = tagBadgeBg, cornerRadius = pillRadius)
                                drawRoundRect(
                                    color = tagBadgeBorder,
                                    topLeft = topLeft,
                                    size = bSize,
                                    cornerRadius = pillRadius,
                                    style = stroke
                                )
                            }
                        }
                        .padding(horizontal = 9.dp, vertical = 4.dp)
                ) {
                    AutoResizedText(
                        text = when {
                            !isOnline && isFromCache -> tr("Hors-ligne", "Offline")
                            isFromCache -> tr("En cache", "Cached")
                            else -> tr("Synthèse live", "Live briefing")
                        },
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp
                        ),
                        minFontSize = 9.sp,
                        color = ext.accentCyan
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Main conversational headline
            Text(
                text = advice.headline,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = FontWeight.Medium,
                    fontSize = 14.2.sp,
                    lineHeight = 20.5.sp
                ),
                color = ext.textPrimary
            )

            Spacer(modifier = Modifier.height(11.dp))

            // Integrated subtle pills (Rain status + Activity advice)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .drawWithCache {
                            val r = CornerRadius(10.dp.toPx(), 10.dp.toPx())
                            val sw = 0.75.dp.toPx()
                            val half = sw / 2f
                            val stroke = Stroke(width = sw)
                            val topLeft = Offset(half, half)
                            val bSize = Size((size.width - sw).coerceAtLeast(0f), (size.height - sw).coerceAtLeast(0f))
                            onDrawBehind {
                                drawRoundRect(color = subPillBg, cornerRadius = r)
                                drawRoundRect(
                                    color = subPillBorder,
                                    topLeft = topLeft,
                                    size = bSize,
                                    cornerRadius = r,
                                    style = stroke
                                )
                            }
                        }
                        .padding(horizontal = 9.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = advice.rainIcon,
                        contentDescription = null,
                        tint = ext.accentCyan,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    AutoResizedText(
                        text = advice.rainAdvice,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        minFontSize = 9.sp,
                        color = ext.textPrimary,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .drawWithCache {
                            val r = CornerRadius(10.dp.toPx(), 10.dp.toPx())
                            val sw = 0.75.dp.toPx()
                            val half = sw / 2f
                            val stroke = Stroke(width = sw)
                            val topLeft = Offset(half, half)
                            val bSize = Size((size.width - sw).coerceAtLeast(0f), (size.height - sw).coerceAtLeast(0f))
                            onDrawBehind {
                                drawRoundRect(color = subPillBg, cornerRadius = r)
                                drawRoundRect(
                                    color = subPillBorder,
                                    topLeft = topLeft,
                                    size = bSize,
                                    cornerRadius = r,
                                    style = stroke
                                )
                            }
                        }
                        .padding(horizontal = 9.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val adaptedActivityTint = remember(advice.activityAccentColor, ext.isDark) {
                        when {
                            ext.isDark -> advice.activityAccentColor
                            advice.activityAccentColor == WeatherAmber -> ext.accentAmber
                            advice.activityAccentColor == WeatherCyan || advice.activityAccentColor == Color(0xFF38BDF8) -> ext.accentCyan
                            else -> advice.activityAccentColor
                        }
                    }
                    Icon(
                        imageVector = advice.activityIcon,
                        contentDescription = null,
                        tint = adaptedActivityTint,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    AutoResizedText(
                        text = advice.activityAdvice,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        minFontSize = 9.sp,
                        color = ext.textPrimary,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Smart Outfit & Comfort Micro-Badges (2–4 glanceable contextual chips)
            if (advice.outfitBadges.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("smart_outfit_badges_row"),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    advice.outfitBadges.forEach { badge ->
                        val tint = if (badge.isAlertTone) ext.accentAmber else ext.accentCyan
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(9.dp))
                                .background(tint.copy(alpha = if (ext.isDark) 0.12f else 0.10f))
                                .padding(horizontal = 7.dp, vertical = 4.5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = badge.icon,
                                contentDescription = null,
                                tint = tint,
                                modifier = Modifier.size(12.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            AutoResizedText(
                                text = badge.label,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                minFontSize = 8.sp,
                                color = ext.textPrimary.copy(alpha = 0.92f),
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }
    }
}

internal fun computeSmartWeatherAdvice(
    current: CurrentConditions,
    hourly: List<HourlyForecast>,
    today: DailyForecast?,
    cityName: String = "Méru",
    units: WeatherUnits = WeatherUnits(),
    uvIndex: Double = 0.0,
    alerts: List<WeatherAlert> = emptyList(),
    minutely15Rain: List<MinutelyRainSlot> = emptyList(),
    todaySunrise: String? = null,
    todaySunset: String? = null
): SmartWeatherAdvice {
    // Parse the city's local hour from current.timeFormatted ("HH:mm", "HHhMM", or ISO "YYYY-MM-DDTHH:mm") before falling back to Paris TZ
    val parsedLocalHour = current.timeFormatted
        .substringAfter("T", current.timeFormatted)
        .substringBefore(":")
        .substringBefore("h")
        .trim()
        .toIntOrNull()
        ?.takeIf { it in 0..23 }
    val hourOfDay = parsedLocalHour ?: Calendar.getInstance(TimeZone.getTimeZone("Europe/Paris")).get(Calendar.HOUR_OF_DAY)

    // Natural French clock-based greeting so winter early mornings (7h30) or late afternoons (16h55–17h59)
    // never display "Bonne nuit" or premature "Bonsoir" solely because winter sunset occurs at ~16h53.
    val baseGreeting = when (hourOfDay) {
        in 5..11 -> AppStrings.tr("Bonjour", "Good morning")
        in 12..17 -> AppStrings.tr("Bon après-midi", "Good afternoon")
        in 18..22 -> AppStrings.tr("Bonsoir", "Good evening")
        else -> AppStrings.tr("Bonne nuit", "Good night")
    }
    val greeting = if (cityName.isNotBlank()) "$baseGreeting • $cityName" else AppStrings.tr("$baseGreeting !", "$baseGreeting!")

    val temp = if (current.temperature.isFinite()) current.temperature.roundToInt() else 0
    val tempFmt = WeatherFormatters.formatTemperature(current.temperature, units.temperature, showUnitSymbol = true)
    val upcoming6h = hourly.take(6)
    val next6hMaxProb = upcoming6h.maxOfOrNull { it.precipitationProbability } ?: 0
    val nextRainHour = upcoming6h.drop(1).firstOrNull {
        it.precipitationProbability >= 30 || it.precipitationAmount >= 0.1
    } ?: upcoming6h.firstOrNull {
        it.precipitationProbability >= 30 && current.precipitation < 0.1
    }
    val max24hRainProb = hourly.take(24).maxOfOrNull { it.precipitationProbability }
        ?: today?.precipitationProbability
        ?: 0
    val currentGustInt = if (current.windGusts.isFinite()) current.windGusts.roundToInt() else 0
    val peak12hWindGustInt = maxOf(
        currentGustInt,
        hourly.take(12).maxOfOrNull { if (it.windGusts.isFinite()) it.windGusts.roundToInt() else 0 } ?: 0
    )
    val currentGustFmt = WeatherFormatters.formatWindSpeed(current.windGusts, units.windSpeed)
    val peak12hGustFmt = WeatherFormatters.formatWindSpeed(peak12hWindGustInt.toDouble(), units.windSpeed)
    val peak12hGustNoUnit = WeatherFormatters.formatWindSpeed(peak12hWindGustInt.toDouble(), units.windSpeed, includeUnit = false)
    val safePrecip = if (current.precipitation.isFinite()) current.precipitation else 0.0
    val safeWindSpeed = if (current.windSpeed.isFinite()) current.windSpeed else 0.0
    val isWindyNow = safeWindSpeed >= 26.0 || currentGustInt >= 44
    val isFrostRisk = current.temperature.isFinite() && current.temperature <= 1.2

    val rainAdvice = when {
        safePrecip >= 0.1 -> {
            val rainFmt = String.format(AppStrings.locale, "%.1f", safePrecip)
            AppStrings.tr("Pluie en cours ($rainFmt mm)", "Raining now ($rainFmt mm)")
        }
        nextRainHour != null -> {
            val formattedHour = WeatherFormatters.formatLocalizedHour(nextRainHour.hourLabel)
            AppStrings.tr(
                "Averse à $formattedHour (${nextRainHour.precipitationProbability}%)",
                "Rain at $formattedHour (${nextRainHour.precipitationProbability}%)"
            )
        }
        !current.isDay -> {
            AppStrings.tr(
                "Pluie 6h (nuit) : ${next6hMaxProb}%",
                "6h rain (night): ${next6hMaxProb}%"
            )
        }
        max24hRainProb < 30 -> {
            AppStrings.tr(
                "Risque pluie (6h) : ${next6hMaxProb}%",
                "Rain risk (6h): ${next6hMaxProb}%"
            )
        }
        else -> {
            AppStrings.tr(
                "Pluie 6h : ${next6hMaxProb}% (24h : ${max24hRainProb}%)",
                "6h rain: ${next6hMaxProb}% (24h: ${max24hRainProb}%)"
            )
        }
    }

    val feelsC = if (current.apparentTemperature.isFinite()) current.apparentTemperature else 15.0
    val activityAdvice = when {
        currentGustInt >= 50 || safeWindSpeed >= 35.0 -> {
            if (peak12hWindGustInt > currentGustInt + 4) {
                AppStrings.tr(
                    "Rafales : $currentGustFmt (max $peak12hGustNoUnit)",
                    "Gusts: $currentGustFmt (peak $peak12hGustNoUnit)"
                )
            } else {
                AppStrings.tr("Rafales : $currentGustFmt", "Gusts: $currentGustFmt")
            }
        }
        peak12hWindGustInt >= 55 -> {
            AppStrings.tr("Rafales max : $peak12hGustFmt", "Peak gusts: $peak12hGustFmt")
        }
        isFrostRisk -> {
            AppStrings.tr("Risque de gel ($tempFmt)", "Frost risk ($tempFmt)")
        }
        feelsC > 24.5 -> {
            AppStrings.tr("Chaud, s'hydrater", "Warm, stay hydrated")
        }
        feelsC > 16.5 && !isWindyNow && (nextRainHour == null || nextRainHour.precipitationProbability < 30) -> {
            AppStrings.tr("Idéal pour sortir", "Great time to go out")
        }
        feelsC > 9.5 -> {
            AppStrings.tr("Frais, veste légère", "Crisp, light jacket")
        }
        feelsC > 2.0 -> {
            AppStrings.tr("Froid, manteau chaud", "Cold, warm coat")
        }
        else -> {
            AppStrings.tr("Grand froid, bien se couvrir", "Freezing, bundle up")
        }
    }

    val safeUvInput = if (uvIndex.isFinite()) uvIndex else 0.0
    val safeTodayUvMax = if (current.isDay && today != null && today.uvIndexMax.isFinite()) today.uvIndexMax else 0.0
    val effectiveUv = maxOf(safeUvInput, safeTodayUvMax)
    val topAlert = alerts
        .filter { it.level != VigilanceLevel.VERT }
        .maxByOrNull { it.level.ordinal }
    val imminentRainSlot = minutely15Rain.firstOrNull { it.precipitationMm.isFinite() && it.precipitationMm >= 0.1 }
    val hasClearNightWindow = hourly.take(12).any { !it.isDay && (it.cloudCoverPercent ?: 100) <= 30 && it.precipitationProbability < 25 }

    // Sharp 2-sentence contextual synthesis (vigilance, 15m rain, gusts, UV & astro window) WITHOUT repeating Hero temp/condition
    val headline = buildString {
        val sentence1 = when {
            topAlert != null -> {
                val lvl = topAlert.level.localizedShortColor()
                val phenom = topAlert.phenomenon
                if (imminentRainSlot != null && imminentRainSlot.minutesFromNow > 0) {
                    AppStrings.tr(
                        "Vigilance $lvl ($phenom) active : précipitations attendues dans ${imminentRainSlot.minutesFromNow} min.",
                        "$lvl alert ($phenom) active: precipitation expected within ${imminentRainSlot.minutesFromNow} min."
                    )
                } else if (peak12hWindGustInt >= 45) {
                    AppStrings.tr(
                        "Vigilance $lvl ($phenom) active avec des rafales attendues jusqu'à $peak12hGustFmt.",
                        "$lvl alert ($phenom) active with gusts expected up to $peak12hGustFmt."
                    )
                } else {
                    AppStrings.tr(
                        "Vigilance $lvl ($phenom) en cours : restez attentif à l'évolution sur les prochaines heures.",
                        "$lvl alert ($phenom) in effect: monitor conditions closely over the next few hours."
                    )
                }
            }
            imminentRainSlot != null -> {
                val mmFmt = String.format(AppStrings.locale, "%.1f", imminentRainSlot.precipitationMm)
                if (imminentRainSlot.minutesFromNow == 0) {
                    AppStrings.tr(
                        "Pluie immédiate détectée (${mmFmt} mm/15 min) : prévoyez un abri ou un parapluie.",
                        "Immediate rainfall detected (${mmFmt} mm/15 min): bring an umbrella."
                    )
                } else {
                    AppStrings.tr(
                        "Front pluvieux imminent dans ${imminentRainSlot.minutesFromNow} min (${mmFmt} mm/15 min).",
                        "Incoming rain expected in ${imminentRainSlot.minutesFromNow} min (${mmFmt} mm/15 min)."
                    )
                }
            }
            peak12hWindGustInt >= 45 -> AppStrings.tr(
                "Pointes de vent sensibles jusqu'à $peak12hGustFmt attendues au cours des 12 prochaines heures.",
                "Notable wind gusts up to $peak12hGustFmt expected over the next 12 hours."
            )
            nextRainHour != null -> {
                val formattedHour = WeatherFormatters.formatLocalizedHour(nextRainHour.hourLabel)
                AppStrings.tr(
                    "Risque d'averse ciblé vers $formattedHour (${nextRainHour.precipitationProbability}%), sec avant ce créneau.",
                    "Localized shower risk around $formattedHour (${nextRainHour.precipitationProbability}%), dry ahead of it."
                )
            }
            isFrostRisk -> AppStrings.tr(
                "Risque de gelée au sol sur les prochaines heures : prudence sur les axes exposés.",
                "Ground frost risk over the coming hours: use caution on exposed roads."
            )
            max24hRainProb >= 40 -> AppStrings.tr(
                "Séquence sèche sur les 6 prochaines heures (${next6hMaxProb}%), mais un passage humide se dessine (${max24hRainProb}% sur 24h).",
                "Dry stretch over the next 6 hours (${next6hMaxProb}%), with wetter weather building later (${max24hRainProb}% / 24h)."
            )
            current.weatherCode == 0 && current.isDay -> AppStrings.tr(
                "Atmosphère calme et sèche sous un plein soleil (${next6hMaxProb}% de pluie sur 6h).",
                "Calm, dry atmosphere under bright sunshine (${next6hMaxProb}% rain risk / 6h)."
            )
            else -> AppStrings.tr(
                "Dynamique calme et sèche sans menace de pluie marquée sur les 6 prochaines heures (${next6hMaxProb}%).",
                "Calm, dry pattern with no significant rain threat over the next 6 hours (${next6hMaxProb}%)."
            )
        }

        val rawRiseClean = todaySunrise?.takeIf { it.isNotBlank() && it != "—" }
        val rawSetClean = todaySunset?.takeIf { it.isNotBlank() && it != "—" }
        val isPolarEqual = rawRiseClean != null && rawSetClean != null && rawRiseClean == rawSetClean
        val riseClean = if (isPolarEqual) null else rawRiseClean?.let { WeatherFormatters.formatLocalizedClock(it) }
        val setClean = if (isPolarEqual) null else rawSetClean?.let { WeatherFormatters.formatLocalizedClock(it) }
        val sentence2 = when {
            current.isDay && effectiveUv >= 5.5 -> {
                val uvFmt = String.format(AppStrings.locale, "%.0f", effectiveUv)
                if (setClean != null) {
                    AppStrings.tr(
                        "Protection solaire conseillée (pic UV $uvFmt) avant le coucher du soleil à $setClean.",
                        "Sun protection advised (peak UV $uvFmt) ahead of sunset at $setClean."
                    )
                } else {
                    AppStrings.tr(
                        "Pic UV marqué à $uvFmt aujourd'hui : privilégiez l'ombre en milieu de journée.",
                        "Strong peak UV of $uvFmt today: seek shade around midday."
                    )
                }
            }
            current.isDay && effectiveUv >= 3.0 -> {
                val uvFmt = String.format(AppStrings.locale, "%.0f", effectiveUv)
                if (setClean != null) {
                    AppStrings.tr(
                        "UV modéré ($uvFmt) en journée, fenêtre crépusculaire vers $setClean.",
                        "Moderate UV ($uvFmt) during daylight, twilight window around $setClean."
                    )
                } else {
                    AppStrings.tr(
                        "Indice UV modéré (pic à $uvFmt) : lunettes conseillées lors des sorties prolongées.",
                        "Moderate UV index (peak $uvFmt): sunglasses advised for longer outings."
                    )
                }
            }
            hasClearNightWindow -> {
                if (riseClean != null && !current.isDay) {
                    AppStrings.tr(
                        "Créneau astronomique dégagé cette nuit avant l'aube à $riseClean.",
                        "Clear stargazing window tonight before dawn at $riseClean."
                    )
                } else if (setClean != null) {
                    AppStrings.tr(
                        "Belle fenêtre d'observation céleste à envisager après le coucher à $setClean.",
                        "Favorable stargazing window to watch for after sunset at $setClean."
                    )
                } else {
                    AppStrings.tr(
                        "Éclaircies nocturnes propices à l'observation du ciel dans les prochaines heures.",
                        "Clear night breaks ahead favor stargazing over the coming hours."
                    )
                }
            }
            today != null && today.tempMax.isFinite() && today.tempMin.isFinite() && (today.tempMax - today.tempMin) >= 10.0 -> {
                val swingStr = WeatherFormatters.formatTemperatureDelta(
                    deltaC = today.tempMax - today.tempMin,
                    unit = units.temperature,
                    decimals = 0,
                    includeSign = false
                )
                AppStrings.tr(
                    "Forte amplitude thermique de $swingStr aujourd'hui : superposez les couches.",
                    "Wide $swingStr temperature swing today: dress in layers."
                )
            }
            current.isDay && setClean != null -> AppStrings.tr(
                "Lumière du jour jusqu'à $setClean avant la bascule nocturne.",
                "Daylight lasts until $setClean before nightfall."
            )
            !current.isDay && riseClean != null -> AppStrings.tr(
                "Prochain lever du soleil prévu à $riseClean.",
                "Next sunrise expected at $riseClean."
            )
            else -> AppStrings.tr(
                "Évolution régulière : consultez la frise 24h pour anticiper chaque créneau.",
                "Steady evolution ahead: scrub the 24h bar to inspect each hour."
            )
        }

        append(sentence1)
        append(' ')
        append(sentence2)
    }

    val accentColor = when {
        current.weatherCode in listOf(95, 96, 99) -> Color(0xFFF59E0B)
        current.precipitation > 0.2 || (nextRainHour != null && nextRainHour.precipitationProbability >= 30) -> WeatherCyan
        isWindyNow -> Color(0xFF38BDF8)
        current.weatherCode in listOf(0, 1) && current.isDay -> WeatherAmber
        !current.isDay -> Color(0xFFA5B4FC)
        else -> Color(0xFF38BDF8)
    }

    val icon = when {
        current.precipitation > 0.2 || (nextRainHour != null && nextRainHour.precipitationProbability >= 30) -> Icons.Rounded.WaterDrop
        isWindyNow -> Icons.Rounded.Air
        !current.isDay -> Icons.Rounded.NightsStay
        current.weatherCode in listOf(0, 1) -> Icons.Rounded.WbSunny
        else -> Icons.Rounded.LightMode
    }

    val rainIcon = if (current.precipitation >= 0.1 || nextRainHour != null || next6hMaxProb >= 30) {
        Icons.Rounded.Umbrella
    } else {
        Icons.Rounded.WaterDrop
    }

    val (activityIcon, activityAccentColor) = when {
        currentGustInt >= 50 || current.windSpeed >= 35.0 || peak12hWindGustInt >= 55 ->
            Icons.Rounded.Air to Color(0xFF38BDF8)
        isFrostRisk ->
            Icons.Rounded.AcUnit to Color(0xFF38BDF8)
        temp >= 26 ->
            Icons.Rounded.WbSunny to WeatherAmber
        temp in 16..25 && !isWindyNow && (nextRainHour == null || nextRainHour.precipitationProbability < 30) ->
            Icons.Rounded.Park to Color(0xFF10B981)
        temp in 8..15 ->
            Icons.Rounded.Checkroom to WeatherAmber
        temp < 8 ->
            Icons.Rounded.Checkroom to Color(0xFF60A5FA)
        else ->
            Icons.Rounded.Verified to WeatherCyan
    }

    return SmartWeatherAdvice(
        greeting = greeting,
        headline = headline,
        rainAdvice = rainAdvice,
        activityAdvice = activityAdvice,
        accentColor = accentColor,
        icon = icon,
        rainIcon = rainIcon,
        activityIcon = activityIcon,
        activityAccentColor = activityAccentColor,
        outfitBadges = SmartOutfitAdvisor.compute(current, hourly, today, uvIndex, units)
    )
}
