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
import fr.meteomeru.app.ui.theme.LocalExtendedColors
import fr.meteomeru.app.ui.theme.LocalWeatherUnits
import fr.meteomeru.app.ui.theme.WeatherAmber
import fr.meteomeru.app.ui.theme.WeatherCyan
import fr.meteomeru.app.ui.util.WeatherFormatters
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
        val feelsC = current.apparentTemperature
        val next12h = hourly.take(12)
        val maxRainProb12h = next12h.maxOfOrNull { it.precipitationProbability } ?: 0
        val maxGust12h = maxOf(current.windGusts, next12h.maxOfOrNull { it.windGusts } ?: 0.0)
        val effectiveUv = maxOf(uvIndex, today?.uvIndexMax ?: 0.0)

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
        if (current.precipitation >= 0.1 || maxRainProb12h >= 40) {
            badges.add(SmartOutfitBadge(AppStrings.tr("Parapluie", "Umbrella"), Icons.Rounded.Umbrella, isAlertTone = true))
        }

        // 3. Windbreaker for strong gusts
        if (badges.size < 3 && maxGust12h >= 42.0) {
            badges.add(SmartOutfitBadge(AppStrings.tr("Coupe-vent", "Windbreaker"), Icons.Rounded.Air, isAlertTone = maxGust12h >= 55.0))
        }

        // 4. Sun / UV protection during daytime
        if (badges.size < 3 && current.isDay && (effectiveUv >= 3.5 || (current.weatherCode in 0..1 && current.temperature >= 18.0))) {
            badges.add(SmartOutfitBadge(AppStrings.tr("Lunettes UV", "Sunglasses"), Icons.Rounded.WbSunny))
        }

        // 5. Large daily thermal swing warning (cold morning -> mild afternoon or vice versa)
        if (badges.size < 3 && today != null) {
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
    val advice = remember(current, hourly, todayForecast, cityName, uvIndex, units, isEn) {
        computeSmartWeatherAdvice(current, hourly, todayForecast, cityName, units, uvIndex)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .drawWithCache {
                val cornerRadius = CornerRadius(22.dp.toPx(), 22.dp.toPx())
                val strokeWidth = 1.dp.toPx()
                val halfStroke = strokeWidth / 2f
                val stroke = Stroke(width = strokeWidth)
                val borderTopLeft = Offset(halfStroke, halfStroke)
                val borderSize = Size(size.width - strokeWidth, size.height - strokeWidth)
                onDrawBehind {
                    drawRoundRect(color = cardBg, cornerRadius = cornerRadius)
                    drawRoundRect(
                        color = cardBorder,
                        topLeft = borderTopLeft,
                        size = borderSize,
                        cornerRadius = cornerRadius,
                        style = stroke
                    )
                }
            }
            .testTag("smart_daily_briefing_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(15.dp)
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
                            val bSize = Size(size.width - strokeW, size.height - strokeW)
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
                        text = if (isFromCache) tr("Hors-ligne", "Cached") else tr("Synthèse live", "Live briefing"),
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
                            val bSize = Size(size.width - sw, size.height - sw)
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
                            val bSize = Size(size.width - sw, size.height - sw)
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
    uvIndex: Double = 0.0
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
    val isWindyNow = current.windSpeed >= 26.0 || currentGustInt >= 44
    val isFrostRisk = current.temperature <= 1.2

    val rainAdvice = when {
        current.precipitation >= 0.1 -> {
            val rainFmt = String.format(AppStrings.locale, "%.1f", current.precipitation)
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

    val activityAdvice = when {
        currentGustInt >= 50 || current.windSpeed >= 35.0 -> {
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
        temp >= 26 -> {
            AppStrings.tr("Chaud, s'hydrater", "Warm, stay hydrated")
        }
        temp in 16..25 && !isWindyNow && (nextRainHour == null || nextRainHour.precipitationProbability < 30) -> {
            AppStrings.tr("Idéal pour sortir", "Great time to go out")
        }
        temp in 8..15 -> {
            AppStrings.tr("Frais, veste légère", "Crisp, light jacket")
        }
        temp < 8 -> {
            AppStrings.tr("Froid, manteau chaud", "Cold, warm coat")
        }
        else -> {
            AppStrings.tr("Conditions stables", "Steady conditions")
        }
    }

    val headline = buildString {
        val descLower = WeatherFormatters.getWeatherDescription(current.weatherCode, current.isDay)
            .lowercase(AppStrings.locale)
        val firstSentence = when (current.weatherCode) {
            0 -> when {
                isWindyNow && current.isDay -> AppStrings.tr("Plein soleil accompagné d'un vent vif (rafales $currentGustFmt).", "Bright sunshine with brisk winds (gusts $currentGustFmt).")
                isWindyNow -> AppStrings.tr("Nuit claire balayée par un vent sensible ($currentGustFmt).", "Clear night swept by noticeable winds ($currentGustFmt).")
                isFrostRisk && !current.isDay -> AppStrings.tr("Nuit claire et glaciale ($tempFmt), risque de gelée blanche.", "Crisp, frosty clear night ($tempFmt) with ground frost risk.")
                current.isDay -> AppStrings.tr("Atmosphère calme sous un plein soleil.", "Calm atmosphere under bright sunshine.")
                else -> AppStrings.tr("Atmosphère calme sous une nuit claire.", "Calm conditions under a clear night sky.")
            }
            1 -> when {
                isWindyNow && current.isDay -> AppStrings.tr("Beau temps peu nuageux mais venté (rafales $currentGustFmt).", "Mainly sunny and breezy (gusts $currentGustFmt).")
                isWindyNow -> AppStrings.tr("Nuit peu nuageuse sous un flux dynamique ($currentGustFmt).", "Mostly clear night with a brisk breeze ($currentGustFmt).")
                current.isDay -> AppStrings.tr("Beau temps agréable avec quelques nuages.", "Pleasant, mostly clear weather with light clouds.")
                else -> AppStrings.tr("Nuit étoilée calme et peu nuageuse.", "Calm starry night with a few clouds.")
            }
            2 -> when {
                isWindyNow && current.isDay -> AppStrings.tr("Belles éclaircies sous un vent soutenu ($currentGustFmt).", "Sunny breaks under steady wind (gusts $currentGustFmt).")
                isWindyNow -> AppStrings.tr("Ciel nocturne partagé et venté (rafales $currentGustFmt).", "Partly cloudy and breezy night (gusts $currentGustFmt).")
                current.isDay -> AppStrings.tr("Temps lumineux avec de belles éclaircies.", "Bright weather with pleasant sunny breaks.")
                else -> AppStrings.tr("Ciel nocturne partiellement nuageux et calme.", "Calm, partly cloudy night sky.")
            }
            3 -> when {
                isWindyNow && current.isDay -> AppStrings.tr("Ciel couvert balayé par des rafales à $currentGustFmt.", "Overcast sky with wind gusts up to $currentGustFmt.")
                isWindyNow -> AppStrings.tr("Nuit couverte et ventée (rafales $currentGustFmt).", "Overcast and gusty night ($currentGustFmt).")
                current.isDay -> AppStrings.tr("Ciel couvert et ambiance paisible.", "Overcast sky and calm conditions.")
                else -> AppStrings.tr("Nuit couverte et calme.", "Calm overcast night.")
            }
            45, 48 -> AppStrings.tr("Visibilité réduite par du $descLower.", "Reduced visibility with $descLower.")
            56, 57, 66, 67 -> AppStrings.tr("Vigilance verglas : $descLower.", "Black ice caution: $descLower.")
            51, 53, 55, 61, 63, 65, 80, 81, 82 -> AppStrings.tr("Temps humide : $descLower.", "Wet weather with $descLower.")
            71, 73, 75, 77, 85, 86 -> AppStrings.tr("Conditions hivernales : $descLower.", "Wintry conditions with $descLower.")
            95, 96, 99 -> AppStrings.tr("Temps instable et électrique : $descLower.", "Unsettled stormy conditions: $descLower.")
            else -> AppStrings.tr("Conditions actuelles : $descLower.", "Current conditions: $descLower.")
        }

        append(firstSentence)
        if (current.precipitation >= 0.1) {
            if (peak12hWindGustInt >= 55) {
                append(
                    AppStrings.tr(
                        " Chaussée humide et rafales jusqu'à $peak12hGustFmt attendues.",
                        " Wet roads and wind gusts up to $peak12hGustFmt expected."
                    )
                )
            } else {
                val pFmt = String.format(AppStrings.locale, "%.1f", current.precipitation)
                append(
                    AppStrings.tr(
                        " Précipitations actives en cours ($pFmt mm).",
                        " Active precipitation falling ($pFmt mm)."
                    )
                )
            }
        } else if (nextRainHour != null) {
            val formattedHour = WeatherFormatters.formatLocalizedHour(nextRainHour.hourLabel)
            append(
                AppStrings.tr(
                    " Risque d'averse attendu vers $formattedHour (${nextRainHour.precipitationProbability}%).",
                    " Shower risk expected around $formattedHour (${nextRainHour.precipitationProbability}%)."
                )
            )
        } else if (!current.isDay) {
            when {
                max24hRainProb >= 40 -> append(
                    AppStrings.tr(
                        " Temps sec ce soir (${next6hMaxProb}%), passage plus humide demain (${max24hRainProb}% sur 24h).",
                        " Dry tonight (${next6hMaxProb}%), turning wetter tomorrow (${max24hRainProb}% over 24h)."
                    )
                )
                isWindyNow -> append(AppStrings.tr(" Maintien d'un temps sec cette nuit malgré le vent.", " Staying dry overnight despite the breeze."))
                else -> append(AppStrings.tr(" Nuit paisible et sèche.", " Calm and dry night ahead."))
            }
        } else {
            when {
                max24hRainProb >= 40 -> append(
                    AppStrings.tr(
                        " Temps sec dans l'immédiat (${next6hMaxProb}%), évolution à ${max24hRainProb}% sur 24h.",
                        " Dry for now (${next6hMaxProb}%), rain chance rises to ${max24hRainProb}% over 24h."
                    )
                )
                isWindyNow -> append(AppStrings.tr(" Temps sec maintenu sur les prochaines heures.", " Expected to stay dry over the next few hours."))
                else -> append(AppStrings.tr(" Ciel serein, journée sèche.", " Serene skies and a dry day ahead."))
            }
        }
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
