package fr.meteomeru.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.WbTwilight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.meteomeru.app.data.api.NoaaSpaceWeatherService
import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.data.model.ClimateArchiveSummary
import fr.meteomeru.app.data.model.SpaceWeatherInfo
import fr.meteomeru.app.data.repository.WeatherReportAssembler
import fr.meteomeru.app.ui.theme.LocalExtendedColors
import fr.meteomeru.app.ui.theme.isExpertTerminology
import fr.meteomeru.app.ui.theme.term
import fr.meteomeru.app.ui.util.IosMotion
import fr.meteomeru.app.ui.theme.LocalWeatherUnits
import fr.meteomeru.app.ui.theme.WeatherAmber
import fr.meteomeru.app.ui.theme.readableOnSurface
import fr.meteomeru.app.ui.util.WeatherFormatters
import fr.meteomeru.app.ui.util.liquidGlassCard
import fr.meteomeru.app.util.AppStrings
import fr.meteomeru.app.util.tr
import java.util.Calendar
import kotlin.math.roundToInt

/**
 * Module 4: Archives Climatiques ERA5 & Bilan Mensuel Glissant (Pluviométrie & Ensoleillement).
 */
@Composable
fun ClimateArchiveCard(
    archive: ClimateArchiveSummary,
    cityName: String,
    modifier: Modifier = Modifier
) {
    val ext = LocalExtendedColors.current
    val units = LocalWeatherUnits.current
    val observedDays = archive.observedDaysCount.coerceAtLeast(0)
    val observedRainDays = archive.observedRainDaysCount.coerceAtLeast(0)
    val observedSunDays = archive.observedSunDaysCount.coerceAtLeast(0)
    val totalDays = archive.daysInMonth.coerceAtLeast(28)
    val hasProratedWindow = observedDays > 0
    val hasRainProratedWindow = observedRainDays > 0
    val hasSunProratedWindow = observedSunDays > 0
    val rainProrateRatio = if (hasRainProratedWindow) (observedRainDays.toDouble() / totalDays.toDouble()).coerceIn(1.0 / 31.0, 1.0) else 1.0
    val sunProrateRatio = if (hasSunProratedWindow) (observedSunDays.toDouble() / totalDays.toDouble()).coerceIn(1.0 / 31.0, 1.0) else 1.0
    val safeRainAcc = if (archive.monthRainAccumulatedMm.isFinite()) archive.monthRainAccumulatedMm.coerceAtLeast(0.0) else 0.0
    val safeRainNorm = if (archive.monthRainNormalMm.isFinite()) archive.monthRainNormalMm.coerceAtLeast(0.0) else 0.0
    val safeSunAcc = if (archive.monthSunshineAccumulatedHours.isFinite()) archive.monthSunshineAccumulatedHours.coerceAtLeast(0.0) else 0.0
    val safeSunNorm = if (archive.monthSunshineNormalHours.isFinite()) archive.monthSunshineNormalHours.coerceAtLeast(0.0) else 0.0

    val expectedRainToDate = if (safeRainNorm > 0.0) safeRainNorm * rainProrateRatio else 0.0
    val expectedSunToDate = if (safeSunNorm > 0.0) safeSunNorm * sunProrateRatio else 0.0
    val canJudgeRainAnomaly = if (hasProratedWindow) observedRainDays >= 5 else true
    val canJudgeSunAnomaly = if (hasProratedWindow) observedSunDays >= 5 else true

    val rainDeltaPct = remember(safeRainAcc, expectedRainToDate) {
        if (expectedRainToDate > 0.5) {
            (((safeRainAcc - expectedRainToDate) / expectedRainToDate) * 100.0).let {
                if (it.isFinite()) it.roundToInt() else 0
            }
        } else 0
    }
    val isMultiYearNormal = !(archive.normalsSourceLabel.contains("Référence ERA5 locale", ignoreCase = true) ||
        archive.normalsSourceLabel.contains("Local ERA5 reference", ignoreCase = true))
    val rainQualif = if (isMultiYearNormal) {
        when {
            rainDeltaPct >= 15 -> tr("Excédentaire à date", "Above normal to date")
            rainDeltaPct <= -15 -> tr("Déficitaire à date", "Below normal to date")
            else -> tr("Proche normale", "Near normal")
        }
    } else {
        when {
            rainDeltaPct >= 15 -> tr("Plus humide vs an dernier", "Wetter vs last year")
            rainDeltaPct <= -15 -> tr("Plus sec vs an dernier", "Drier vs last year")
            else -> tr("Proche de l'an dernier", "Near last year")
        }
    }
    val rainSign = if (rainDeltaPct > 0) "+" else ""
    val rainTarget = if (hasRainProratedWindow && observedRainDays < totalDays && expectedRainToDate > 0.0) {
        expectedRainToDate
    } else {
        safeRainNorm
    }
    val rainFraction = if (safeRainAcc <= 0.0) {
        0f
    } else {
        (safeRainAcc / (rainTarget * 1.4).coerceAtLeast(1.0))
            .toFloat()
            .let { if (it.isFinite()) it.coerceIn(0f, 1f) else 0f }
    }

    val sunDeltaPct = remember(safeSunAcc, expectedSunToDate) {
        if (expectedSunToDate > 1.0) {
            (((safeSunAcc - expectedSunToDate) / expectedSunToDate) * 100.0).let {
                if (it.isFinite()) it.roundToInt() else 0
            }
        } else 0
    }
    val sunQualif = if (isMultiYearNormal) {
        when {
            sunDeltaPct >= 12 -> tr("Excédentaire à date", "Above normal to date")
            sunDeltaPct <= -12 -> tr("Déficitaire à date", "Below normal to date")
            else -> tr("Proche normale", "Near normal")
        }
    } else {
        when {
            sunDeltaPct >= 12 -> tr("Plus ensoleillé vs an dernier", "Sunnier vs last year")
            sunDeltaPct <= -12 -> tr("Moins ensoleillé vs an dernier", "Cloudier vs last year")
            else -> tr("Proche de l'an dernier", "Near last year")
        }
    }
    val sunSign = if (sunDeltaPct > 0) "+" else ""
    val sunTarget = if (hasSunProratedWindow && observedSunDays < totalDays && expectedSunToDate > 0.0) {
        expectedSunToDate
    } else {
        safeSunNorm
    }
    val sunFraction = if (safeSunAcc <= 0.0) {
        0f
    } else {
        (safeSunAcc / (sunTarget * 1.25).coerceAtLeast(1.0))
            .toFloat()
            .let { if (it.isFinite()) it.coerceIn(0f, 1f) else 0f }
    }

    val cardBg = ext.cardBackground
    val cardBorder = ext.cardBorder
    val subtleBg = ext.subtleSurface
    val trackBg = if (ext.isDark) Color.White.copy(alpha = 0.10f) else Color(0xFFE2E8F0)
    val isExpert = isExpertTerminology()
    var isExpanded by rememberSaveable(cityName, isExpert) { mutableStateOf(isExpert) }
    val toggleStateDesc = if (isExpanded) tr("Déplié", "Expanded") else tr("Replié", "Collapsed")
    val toggleClickLabel = if (isExpanded) {
        tr("Réduire le bilan climatique", "Collapse climate balance")
    } else {
        tr("Afficher le bilan climatique", "Expand climate balance")
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .liquidGlassCard(
                backgroundColor = cardBg,
                borderColor = cardBorder,
                isDark = ext.isDark,
                cornerRadius = 22.dp
            )
            .testTag("climate_archive_card")
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(if (isExpanded) 12.dp else 0.dp)
    ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .semantics {
                        role = Role.Button
                        stateDescription = toggleStateDesc
                    }
                    .clickable(
                        role = Role.Button,
                        onClickLabel = toggleClickLabel
                    ) { isExpanded = !isExpanded }
                    .testTag("climate_archive_compact_toggle"),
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
                            .clip(CircleShape)
                            .background(ext.accentAmber.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.History,
                            contentDescription = term("Normales de saison", "Seasonal normals", "Archives climatiques ERA5", "ERA5 climate archives"),
                            tint = ext.accentAmber,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = term("Normales de saison", "Seasonal Normals", "Archives ERA5 & Bilan du Mois", "ERA5 Archives & Monthly Balance"),
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.5.sp
                            ),
                            color = ext.textPrimary
                        )
                        Text(
                            text = if (isExpanded) {
                                "${archive.localizedNormalsSourceLabel()} • $cityName"
                            } else if (archive.hasLocalNormals && safeRainNorm > 0.0 && canJudgeRainAnomaly) {
                                "${tr("Pluie", "Rain")} $rainSign$rainDeltaPct% • $rainQualif"
                            } else {
                                val headerDays = if (observedRainDays > 0) observedRainDays else observedDays
                                tr(
                                    "Début de mois (${headerDays}j) • ${safeRainAcc.roundToInt()} mm",
                                    "Early month (${headerDays}d) • ${safeRainAcc.roundToInt()} mm"
                                )
                            },
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                            color = ext.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(ext.accentCyan.copy(alpha = 0.15f))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = if (hasProratedWindow) {
                                term("30 ans • ${observedDays}j/${totalDays}j", "30-yr • ${observedDays}d/${totalDays}d", "ERA5 • ${observedDays}j/${totalDays}j", "ERA5 • ${observedDays}d/${totalDays}d")
                            } else {
                                term("Moy. 30 ans", "30-yr avg", "ERA5 Réel", "Live ERA5")
                            },
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp
                            ),
                            color = ext.accentCyan
                        )
                    }
                    Icon(
                        imageVector = if (isExpanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                        contentDescription = null,
                        tint = ext.textSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            AnimatedVisibility(
                visible = isExpanded,
                enter = IosMotion.AccordionEnter,
                exit = IosMotion.AccordionExit
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {

            // 1. Extrêmes réellement observés ce mois-ci via l'archive ERA5
            if (archive.hasHistoricalRecords) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(subtleBg)
                        .border(1.dp, cardBorder, RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val monthName = archive.localizedMonthName()
                    Text(
                        text = term(
                            "Extrêmes observés en $monthName (données récentes)",
                            "Observed extremes in $monthName (recent data)",
                            "Extrêmes observés en $monthName (ERA5, latence 2–5j)",
                            "Observed extremes in $monthName (ERA5, 2–5d lag)"
                        ),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 10.5.sp
                        ),
                        color = ext.textSecondary
                    )
                    val recordHotStr = WeatherFormatters.formatTemperature(archive.recordHighTemp, units.temperature, decimals = 1)
                    val recordColdStr = WeatherFormatters.formatTemperature(archive.recordLowTemp, units.temperature, decimals = 1)
                    val highMeta = archive.observedHighDateLabel ?: "${archive.recordHighYear}"
                    val lowMeta = archive.observedLowDateLabel ?: "${archive.recordLowYear}"
                    AutoResizedText(
                        text = "Max $recordHotStr ($highMeta) • Min $recordColdStr ($lowMeta)",
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.5.sp
                        ),
                        minFontSize = 10.sp,
                        color = ext.textPrimary,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            // 2. Bilan mensuel glissant : Pluviométrie & Ensoleillement
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(subtleBg)
                    .border(1.dp, cardBorder, RoundedCornerShape(12.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Progress Bar 1 : Pluviométrie du mois
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.WaterDrop,
                                contentDescription = null,
                                tint = ext.accentCyan,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            val isSingleYearEra5Ref = archive.normalsSourceLabel.contains("Référence ERA5 locale", ignoreCase = true) ||
                                archive.normalsSourceLabel.contains("Local ERA5 reference", ignoreCase = true)
                            val monthName = archive.localizedMonthName()
                            val rainAccInt = safeRainAcc.roundToInt()
                            val rainExpInt = expectedRainToDate.roundToInt()
                            val rainNormInt = safeRainNorm.roundToInt()
                            val rainSummary = if (archive.hasLocalNormals && safeRainNorm > 0.0) {
                                if (hasRainProratedWindow && observedRainDays < totalDays) {
                                    if (isSingleYearEra5Ref) {
                                        term(
                                            "Cumul ${observedRainDays}j : $rainAccInt mm (att. ~$rainExpInt mm • an dernier)",
                                            "${observedRainDays}d total: $rainAccInt mm (exp. ~$rainExpInt mm • last yr)",
                                            "Cumul ${observedRainDays}j : $rainAccInt mm (att. ~$rainExpInt mm • réf. N-1)",
                                            "${observedRainDays}d total: $rainAccInt mm (exp. ~$rainExpInt mm • prev. yr)"
                                        )
                                    } else {
                                        tr(
                                            "Cumul ${observedRainDays}j : $rainAccInt mm (att. ~$rainExpInt / $rainNormInt mm)",
                                            "${observedRainDays}d total: $rainAccInt mm (exp. ~$rainExpInt / $rainNormInt mm)"
                                        )
                                    }
                                } else {
                                    if (isSingleYearEra5Ref) {
                                        term(
                                            "Cumul $monthName : $rainAccInt mm (an dernier : $rainNormInt mm)",
                                            "$monthName total: $rainAccInt mm (last yr: $rainNormInt mm)",
                                            "Cumul $monthName : $rainAccInt mm (réf. N-1 : $rainNormInt mm)",
                                            "$monthName total: $rainAccInt mm (prev. yr: $rainNormInt mm)"
                                        )
                                    } else {
                                        tr(
                                            "Cumul $monthName : $rainAccInt mm (normale $rainNormInt mm)",
                                            "$monthName total: $rainAccInt mm (normal $rainNormInt mm)"
                                        )
                                    }
                                }
                            } else {
                                term(
                                    "Cumul $monthName : $rainAccInt mm",
                                    "$monthName total: $rainAccInt mm",
                                    "Cumul $monthName (ERA5) : $rainAccInt mm",
                                    "$monthName total (ERA5): $rainAccInt mm"
                                )
                            }
                            AutoResizedText(
                                text = rainSummary,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.5.sp
                                ),
                                minFontSize = 10.sp,
                                color = ext.textPrimary,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        if (archive.hasLocalNormals && safeRainNorm > 0.0) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (canJudgeRainAnomaly) {
                                    "${rainSign}${rainDeltaPct}% • $rainQualif"
                                } else {
                                    val displayRainDays = if (observedRainDays > 0) observedRainDays else observedDays
                                    tr("Début de mois (${displayRainDays}j)", "Early month (${displayRainDays}d)")
                                },
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 10.sp
                                ),
                                color = (if (!canJudgeRainAnomaly) ext.textSecondary else if (rainDeltaPct >= 15) ext.accentCyan else if (rainDeltaPct <= -15) ext.accentAmber else Color(0xFF10B981)).readableOnSurface(ext.isDark),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    if (archive.hasLocalNormals && safeRainNorm > 0.0) {
                        Spacer(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(7.dp)
                                .drawWithCache {
                                    val corner = CornerRadius(size.height / 2f, size.height / 2f)
                                    val fillSize = Size(size.width * rainFraction, size.height)
                                    onDrawBehind {
                                        drawRoundRect(
                                            color = trackBg,
                                            size = size,
                                            cornerRadius = corner
                                        )
                                        if (rainFraction > 0f) {
                                            drawRoundRect(
                                                color = Color(0xFF38BDF8),
                                                size = fillSize,
                                                cornerRadius = corner
                                            )
                                        }
                                    }
                                }
                        )
                    }
                }

                // Progress Bar 2 : Ensoleillement du mois
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.WbSunny,
                                contentDescription = null,
                                tint = ext.accentAmber,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            val isSingleYearEra5Ref = archive.normalsSourceLabel.contains("Référence ERA5 locale", ignoreCase = true) ||
                                archive.normalsSourceLabel.contains("Local ERA5 reference", ignoreCase = true)
                            val monthName = archive.localizedMonthName()
                            val sunAccInt = safeSunAcc.roundToInt()
                            val sunExpInt = expectedSunToDate.roundToInt()
                            val sunNormInt = safeSunNorm.roundToInt()
                            val sunSummary = if (archive.hasLocalNormals && safeSunNorm > 0.0) {
                                if (hasSunProratedWindow && observedSunDays < totalDays) {
                                    if (isSingleYearEra5Ref) {
                                        term(
                                            "Soleil ${observedSunDays}j : $sunAccInt h (att. ~$sunExpInt h • an dernier)",
                                            "Sun ${observedSunDays}d: $sunAccInt h (exp. ~$sunExpInt h • last yr)",
                                            "Soleil ${observedSunDays}j : $sunAccInt h (att. ~$sunExpInt h • réf. N-1)",
                                            "Sun ${observedSunDays}d: $sunAccInt h (exp. ~$sunExpInt h • prev. yr)"
                                        )
                                    } else {
                                        tr(
                                            "Soleil ${observedSunDays}j : $sunAccInt h (att. ~$sunExpInt / $sunNormInt h)",
                                            "Sun ${observedSunDays}d: $sunAccInt h (exp. ~$sunExpInt / $sunNormInt h)"
                                        )
                                    }
                                } else {
                                    if (isSingleYearEra5Ref) {
                                        term(
                                            "Ensoleillement $monthName : $sunAccInt h (an dernier : $sunNormInt h)",
                                            "$monthName sunshine: $sunAccInt h (last yr: $sunNormInt h)",
                                            "Ensoleillement $monthName : $sunAccInt h (réf. N-1 : $sunNormInt h)",
                                            "$monthName sunshine: $sunAccInt h (prev. yr: $sunNormInt h)"
                                        )
                                    } else {
                                        tr(
                                            "Ensoleillement $monthName : $sunAccInt h (normale $sunNormInt h)",
                                            "$monthName sunshine: $sunAccInt h (normal $sunNormInt h)"
                                        )
                                    }
                                }
                            } else {
                                term(
                                    "Ensoleillement $monthName : $sunAccInt h",
                                    "$monthName sunshine: $sunAccInt h",
                                    "Ensoleillement $monthName (ERA5) : $sunAccInt h",
                                    "$monthName sunshine (ERA5): $sunAccInt h"
                                )
                            }
                            AutoResizedText(
                                text = sunSummary,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.5.sp
                                ),
                                minFontSize = 10.sp,
                                color = ext.textPrimary,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                        if (archive.hasLocalNormals && safeSunNorm > 0.0) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (canJudgeSunAnomaly) {
                                    "${sunSign}${sunDeltaPct}% • $sunQualif"
                                } else {
                                    val displaySunDays = if (observedSunDays > 0) observedSunDays else observedDays
                                    tr("Début de mois (${displaySunDays}j)", "Early month (${displaySunDays}d)")
                                },
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 10.sp
                                ),
                                color = (if (!canJudgeSunAnomaly) ext.textSecondary else if (sunDeltaPct >= 12) ext.accentAmber else if (sunDeltaPct <= -12) ext.textSecondary else Color(0xFF10B981)).readableOnSurface(ext.isDark),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    if (archive.hasLocalNormals && safeSunNorm > 0.0) {
                        Spacer(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(7.dp)
                                .drawWithCache {
                                    val corner = CornerRadius(size.height / 2f, size.height / 2f)
                                    val fillSize = Size(size.width * sunFraction, size.height)
                                    onDrawBehind {
                                        drawRoundRect(
                                            color = trackBg,
                                            size = size,
                                            cornerRadius = corner
                                        )
                                        if (sunFraction > 0f) {
                                            drawRoundRect(
                                                color = WeatherAmber,
                                                size = fillSize,
                                                cornerRadius = corner
                                            )
                                        }
                                    }
                                }
                        )
                    }
                }
            }
                }
            }
        }
}

/**
 * Module 3 (Astro & Ciel Nocturne Avancé) :
 * 1. Frise réelle de la nuit (Soleil < -18°, position réelle de la Lune Jean Meeus & nuages horaires)
 * 2. Indice Géomagnétique (Kp) & Vent Solaire (NOAA SWPC) + Seuil d'aurores adapté à la latitude exacte
 * 3. Crépuscules astronomiques (civil, nautique, heure dorée) & Essaims d'étoiles filantes actifs (calendrier IMO)
 */
@Composable
fun DeepSkyAndSpaceWeatherPanel(
    nightReport: CompleteNightSkyReport,
    spaceWeather: SpaceWeatherInfo,
    city: CityLocation,
    modifier: Modifier = Modifier
) {
    val ext = LocalExtendedColors.current
    val isExpert = isExpertTerminology()
    val timeline = nightReport.timeline
    val showMoonGlareBand = timeline.hasAstronomicalNight && nightReport.moonInfo.illuminationPercent > 12
    val nightTimelineDesc = if (timeline.hasAstronomicalNight) {
        tr(
            "Frise de la nuit du coucher ${timeline.sunsetLabel} au lever ${timeline.sunriseLabel}, nuit astronomique ${timeline.astroDuskLabel} à ${timeline.astroDawnLabel}, ${timeline.trueDarkWindowLabel}",
            "Night timeline from sunset ${timeline.sunsetLabel} to sunrise ${timeline.sunriseLabel}, astronomical night ${timeline.astroDuskLabel} to ${timeline.astroDawnLabel}, ${timeline.trueDarkWindowLabel}"
        )
    } else {
        tr(
            "Frise de la nuit du coucher ${timeline.sunsetLabel} au lever ${timeline.sunriseLabel}, crépuscule persistant, ${timeline.trueDarkWindowLabel}",
            "Night timeline from sunset ${timeline.sunsetLabel} to sunrise ${timeline.sunriseLabel}, persistent twilight, ${timeline.trueDarkWindowLabel}"
        )
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // =====================================================================
        // 1. FRISE RÉELLE DE LA NUIT (CRÉPUSCULES -18°, LUNE MEEUS & NUAGES HORAIRES)
        // =====================================================================
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(ext.subtleSurface)
                .border(1.dp, ext.cardBorder, RoundedCornerShape(14.dp))
                .padding(12.dp)
                .testTag("true_dark_sky_timeline"),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                AutoResizedText(
                    text = tr("Frise de la nuit (Lune & Nuages)", "Night Timeline (Moon & Clouds)"),
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.5.sp
                    ),
                    minFontSize = 10.sp,
                    color = ext.textPrimary,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(6.dp))
                AutoResizedText(
                    text = timeline.trueDarkWindowLabel,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp
                    ),
                    minFontSize = 10.sp,
                    color = ext.accentCyan,
                    maxLines = 1,
                    softWrap = false
                )
            }

            // Dual-Track Visual Night Bar (Upper: Astronomical dark / twilight / real Moon; Lower: Hourly clouds)
            Spacer(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(26.dp)
                    .semantics { contentDescription = nightTimelineDesc }
                    .clip(RoundedCornerShape(7.dp))
                    .border(1.dp, ext.cardBorder, RoundedCornerShape(7.dp))
                    .drawWithCache {
                        val w = size.width
                        val h = size.height
                        val upperH = h * 0.62f
                        val gapH = 1.5.dp.toPx()
                        val lowerTop = upperH + gapH
                        val lowerH = (h - lowerTop).coerceAtLeast(3f)
                        val barCorner = CornerRadius(7.dp.toPx(), 7.dp.toPx())
                        val eveWidth = w * timeline.eveningTwilightEndFraction
                        val mornStartX = w * timeline.morningTwilightStartFraction
                        val moonIntervals = timeline.moonLitIntervals
                        val slices = timeline.slices

                        onDrawBehind {
                            // Full container dark background
                            drawRoundRect(
                                color = if (timeline.hasAstronomicalNight) Color(0xFF02040A) else Color(0xFF1E3A8A),
                                size = Size(w, h),
                                cornerRadius = barCorner
                            )

                            // Upper track: Real Meeus Moon-up intervals (when Moon illumination > 12%)
                            if (showMoonGlareBand) {
                                for ((mStartFrac, mEndFrac) in moonIntervals) {
                                    val mX = w * mStartFrac
                                    val mW = (w * (mEndFrac - mStartFrac)).coerceAtLeast(0f)
                                    if (mW > 0.5f) {
                                        drawRect(
                                            color = Color(0xFFFDE047).copy(alpha = 0.80f),
                                            topLeft = Offset(mX, 0f),
                                            size = Size(mW, upperH)
                                        )
                                    }
                                }
                            }

                            // Upper track: Evening & Morning astronomical twilight (> -18°)
                            drawRect(
                                color = Color(0xFF1D4ED8),
                                topLeft = Offset(0f, 0f),
                                size = Size(eveWidth, upperH)
                            )
                            drawRect(
                                color = Color(0xFF1D4ED8),
                                topLeft = Offset(mornStartX, 0f),
                                size = Size((w - mornStartX).coerceAtLeast(0f), upperH)
                            )

                            // Thin separator between astronomical sky track and hourly cloud track
                            drawRect(
                                color = Color(0xFF0F172A),
                                topLeft = Offset(0f, upperH),
                                size = Size(w, gapH)
                            )

                            // Lower track: Real hourly cloud opacity slices across tonight
                            for (slice in slices) {
                                val sx = w * slice.startFraction
                                val sw = (w * (slice.endFraction - slice.startFraction)).coerceAtLeast(1f)
                                val cloudColor = when (slice.cloudCoverPct) {
                                    null -> Color(0xFF334155).copy(alpha = 0.30f)
                                    in 0..20 -> Color(0xFF10B981).copy(alpha = 0.78f)
                                    in 21..50 -> Color(0xFF94A3B8).copy(alpha = 0.75f)
                                    else -> Color(0xFFE2E8F0).copy(alpha = 0.90f)
                                }
                                drawRect(
                                    color = cloudColor,
                                    topLeft = Offset(sx, lowerTop),
                                    size = Size(sw, lowerH)
                                )
                                if (sx > 1f) {
                                    drawLine(
                                        color = Color(0xFF02040A).copy(alpha = 0.55f),
                                        start = Offset(sx, lowerTop),
                                        end = Offset(sx, h),
                                        strokeWidth = 1f
                                    )
                                }
                            }
                        }
                    }
            )

            // Time markers under timeline bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AutoResizedText(
                    text = tr("Coucher ", "Sunset ") + timeline.sunsetLabel,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    minFontSize = 10.sp,
                    color = ext.textSecondary,
                    maxLines = 1,
                    softWrap = false
                )
                AutoResizedText(
                    text = if (timeline.hasAstronomicalNight) {
                        tr(
                            "Nuit astro ${timeline.astroDuskLabel} – ${timeline.astroDawnLabel}",
                            "Astro night ${timeline.astroDuskLabel} – ${timeline.astroDawnLabel}"
                        )
                    } else {
                        tr("Crépuscule persistant (> -18°)", "Persistent twilight (> -18°)")
                    },
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.Medium),
                    minFontSize = 10.sp,
                    color = ext.textPrimary,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.weight(1f)
                )
                AutoResizedText(
                    text = tr("Lever ", "Sunrise ") + timeline.sunriseLabel,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    minFontSize = 10.sp,
                    color = ext.textSecondary,
                    maxLines = 1,
                    softWrap = false
                )
            }

            // Compact 2-row legend (zero wrapping/clipping on narrow screens)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TimelineLegendDot(color = Color(0xFF1D4ED8), label = tr("Crépuscule", "Twilight"))
                    TimelineLegendDot(color = Color(0xFFFDE047), label = tr("Lune levée", "Moon up"))
                    TimelineLegendDot(color = Color(0xFF02040A), label = tr("Nuit noire", "Dark night"), hasBorder = true)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TimelineLegendDot(color = Color(0xFF10B981), label = tr("Ciel clair", "Clear sky"))
                    TimelineLegendDot(color = Color(0xFF94A3B8), label = tr("Passages", "Scattered"))
                    TimelineLegendDot(color = Color(0xFFE2E8F0), label = tr("Couvert", "Overcast"), hasBorder = true)
                }
            }
        }

        // =====================================================================
        // 2. INDICE GÉOMAGNÉTIQUE (Kp) & VENT SOLAIRE (NOAA SWPC — SEUIL PAR LATITUDE)
        // =====================================================================
        // Unified Aurora criteria shared with NightSkyAstronomyEngine (single source of truth)
        val photoThreshold = NoaaSpaceWeatherService.requiredKpForPhotoHorizonAurora(city.latitude, city.longitude)
        val probableThreshold = NoaaSpaceWeatherService.requiredKpForProbableAurora(city.latitude, city.longitude)
        val isAuroraProbableHere = nightReport.isAuroraProbable
        val isAuroraPhotoHere = nightReport.isAuroraPhoto
        val horizonDir = if (city.latitude >= 0.0) tr("Nord", "North") else tr("Sud", "South")
        val latDisplay = "${kotlin.math.abs(city.latitude).roundToInt()}°${if (city.latitude >= 0.0) "N" else "S"}"

        val kpColor = when {
            !spaceWeather.isLiveData -> ext.textSecondary
            isAuroraProbableHere -> Color(0xFFEC4899)
            spaceWeather.kpIndex >= 5.0 -> Color(0xFFF97316)
            spaceWeather.kpIndex >= 4.0 -> ext.accentAmber
            else -> Color(0xFF10B981)
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(ext.subtleSurface)
                .border(
                    width = 1.dp,
                    color = if (isAuroraProbableHere || isAuroraPhotoHere) Color(0xFFEC4899).copy(alpha = 0.55f) else ext.cardBorder,
                    shape = RoundedCornerShape(14.dp)
                )
                .padding(12.dp)
                .testTag("noaa_kp_space_weather_box"),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Public,
                        contentDescription = term(
                            "Activité solaire",
                            "Solar activity",
                            "Activité solaire NOAA",
                            "NOAA solar activity"
                        ),
                        tint = kpColor.readableOnSurface(ext.isDark),
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    val kpFormatted = String.format(AppStrings.locale, "%.1f", spaceWeather.kpIndex)
                    Text(
                        text = if (spaceWeather.isLiveData) {
                            term(
                                "Aurores : intensité $kpFormatted / 9",
                                "Aurora: intensity $kpFormatted / 9",
                                "Aurores & NOAA : Kp $kpFormatted / 9",
                                "Aurora & NOAA: Kp $kpFormatted / 9"
                            )
                        } else {
                            term(
                                "Aurores : hors-ligne",
                                "Aurora: offline",
                                "Aurores & NOAA : Hors-ligne",
                                "Aurora & NOAA: Offline"
                            )
                        },
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.5.sp
                        ),
                        color = ext.textPrimary
                    )
                }

                if (spaceWeather.isLiveData && spaceWeather.solarWindSpeedKms > 0) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(kpColor.copy(alpha = 0.16f))
                            .padding(horizontal = 7.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = tr("Vent ", "Wind ") + "${spaceWeather.solarWindSpeedKms} km/s",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp
                            ),
                            color = kpColor.readableOnSurface(ext.isDark)
                        )
                    }
                }
            }

            if (spaceWeather.isLiveData) {
                // 9-step Kp scale bar (1 to 9)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val activeStep = spaceWeather.kpIndex.roundToInt().coerceIn(0, 9)
                    for (step in 1..9) {
                        val stepColor = when {
                            step >= 7 -> Color(0xFFEF4444)
                            step >= 5 -> Color(0xFFEC4899)
                            step == 4 -> WeatherAmber
                            else -> Color(0xFF10B981)
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(5.dp)
                                .clip(CircleShape)
                                .background(
                                    if (step <= activeStep) stepColor else ext.divider
                                )
                        )
                    }
                }
            }

            val bortleClass = nightReport.bortle.bortleClass
            val bortleLabel = term(
                "ciel niveau $bortleClass/9",
                "sky level $bortleClass/9",
                "Bortle $bortleClass",
                "Bortle $bortleClass"
            )
            val bortleNote = if (bortleClass in 1..9) " ($bortleLabel)" else ""
            val geomagLabel = spaceWeather.localizedGeomagStatus()
            val auroraText = when {
                !spaceWeather.isLiveData -> term(
                    "Données d'aurores momentanément indisponibles (aucune valeur simulée). Reconnectez-vous pour l'indice en direct.",
                    "Aurora data temporarily unavailable (no simulated values). Reconnect for live index.",
                    "Données NOAA SWPC momentanément inaccessibles (aucune valeur simulée). Reconnectez-vous pour l'indice Kp en direct.",
                    "NOAA SWPC data temporarily unreachable (no simulated values). Reconnect for live Kp index."
                )
                probableThreshold == null -> tr(
                    "Activité : $geomagLabel • Latitude $latDisplay trop basse pour voir des aurores (hors tempête historique).",
                    "Activity: $geomagLabel • Latitude $latDisplay is too low for aurora visibility (outside historic storms)."
                )
                isAuroraProbableHere -> tr(
                    "Alerte aurore à $latDisplay : activité forte ($geomagLabel) ! Regardez vers l'horizon $horizonDir sous ciel dégagé$bortleNote.",
                    "Aurora alert at $latDisplay: strong activity ($geomagLabel)! Look toward the $horizonDir horizon under clear skies$bortleNote."
                )
                isAuroraPhotoHere -> tr(
                    "Activité élevée ($geomagLabel) : faible aurore potentiellement visible en photo pose longue vers le $horizonDir ($latDisplay).",
                    "Elevated activity ($geomagLabel): faint aurora may be visible in long-exposure photos toward $horizonDir ($latDisplay)."
                )
                else -> {
                    fun fmtKp(v: Double): String = if (v % 1.0 == 0.0) {
                        String.format(AppStrings.locale, "%.0f", v)
                    } else {
                        String.format(AppStrings.locale, "%.1f", v)
                    }
                    val pStr = fmtKp(probableThreshold)
                    val phStr = fmtKp(photoThreshold ?: probableThreshold)
                    val kpMaxStr = String.format(AppStrings.locale, "%.1f", spaceWeather.kpMax24h)
                    val thresholdDetail = if (photoThreshold != null && photoThreshold < probableThreshold) {
                        term(
                            "À $latDisplay, il faut une intensité ≥ $pStr/9 à l'œil nu (ou ≥ $phStr/9 en photo au $horizonDir).",
                            "At $latDisplay, intensity ≥ $pStr/9 is needed naked-eye (or ≥ $phStr/9 on camera toward $horizonDir).",
                            "À $latDisplay, il faut Kp ≥ $pStr à l'œil nu (ou Kp ≥ $phStr en photo au $horizonDir).",
                            "At $latDisplay, Kp ≥ $pStr is needed naked-eye (or Kp ≥ $phStr on camera toward $horizonDir)."
                        )
                    } else {
                        term(
                            "À $latDisplay, il faut une intensité ≥ $pStr/9 vers l'horizon $horizonDir.",
                            "At $latDisplay, intensity ≥ $pStr/9 is needed toward the $horizonDir horizon.",
                            "À $latDisplay, il faut Kp ≥ $pStr vers l'horizon $horizonDir.",
                            "At $latDisplay, Kp ≥ $pStr is needed toward the $horizonDir horizon."
                        )
                    }
                    term(
                        "Activité solaire : $geomagLabel (max 24h : $kpMaxStr/9) • $thresholdDetail",
                        "Solar activity: $geomagLabel (24h max: $kpMaxStr/9) • $thresholdDetail",
                        "Activité géomagnétique : $geomagLabel (max 24h : Kp $kpMaxStr) • $thresholdDetail",
                        "Geomagnetic activity: $geomagLabel (24h max: Kp $kpMaxStr) • $thresholdDetail"
                    )
                }
            }
            Text(
                text = auroraText,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    fontWeight = if (isAuroraProbableHere || isAuroraPhotoHere) FontWeight.Bold else FontWeight.Normal
                ),
                color = (if (isAuroraProbableHere || isAuroraPhotoHere) Color(0xFFEC4899) else ext.textSecondary).readableOnSurface(ext.isDark)
            )
        }

        // =====================================================================
        // 3. CRÉPUSCULES SOLAIRES (EXACT) & ÉTOILES FILANTES (CALENDRIER IMO)
        // =====================================================================
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(ext.subtleSurface)
                .border(1.dp, ext.cardBorder, RoundedCornerShape(14.dp))
                .padding(12.dp)
                .testTag("iss_meteor_radar_box"),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(ext.accentCyan.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WbTwilight,
                        contentDescription = tr("Crépuscules solaires", "Solar twilights"),
                        tint = ext.accentCyan,
                        modifier = Modifier.size(15.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("Crépuscules & Heure dorée", "Twilights & Golden Hour"),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                        color = ext.textSecondary
                    )
                    Text(
                        text = nightReport.twilightSummary,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.5.sp,
                            lineHeight = 15.sp
                        ),
                        color = ext.textPrimary
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(ext.accentAmber.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = tr("Étoiles filantes", "Meteor showers"),
                        tint = ext.accentAmber,
                        modifier = Modifier.size(15.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = term(
                            "Étoiles filantes",
                            "Meteor Showers",
                            "Étoiles filantes (Calendrier IMO)",
                            "Meteor Showers (IMO Calendar)"
                        ),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                        color = ext.textSecondary
                    )
                    val simpleRatePrefix = tr("env. ", "about ")
                    val displayMeteorSummary = if (isExpert) {
                        nightReport.meteorShowerSummary
                    } else {
                        nightReport.meteorShowerSummary.replace(ZHR_REGEX) { match ->
                            "$simpleRatePrefix${match.groupValues[1]}"
                        }
                    }
                    Text(
                        text = displayMeteorSummary,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.5.sp,
                            lineHeight = 15.sp
                        ),
                        color = ext.accentAmber
                    )
                }
            }
        }
    }
}

@Composable
private fun TimelineLegendDot(
    color: Color,
    label: String,
    hasBorder: Boolean = false
) {
    val ext = LocalExtendedColors.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
                .then(
                    if (hasBorder) Modifier.border(1.dp, ext.textTertiary, CircleShape)
                    else Modifier
                )
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
            color = ext.textSecondary
        )
    }
}

private val ZHR_REGEX = Regex("""ZHR\s*~?\s*([\d–-]+/h)""")

/**
 * Official International Meteor Organization (IMO) annual visual meteor shower active date windows.
 * Never fabricates activity outside official IMO date bounds and explicitly states peak date & peak ZHR.
 */
internal fun computeActiveMeteorShower(
    timezoneId: String = "Europe/Paris",
    monthOverride: Int? = null,
    dayOverride: Int? = null,
    latitude: Double = 49.2372
): String {
    val tz = WeatherReportAssembler.resolveCityTimeZone(
        CityLocation(id = "astro", name = "", latitude = latitude, longitude = 0.0),
        timezoneId
    )
    val cal = Calendar.getInstance(tz)
    val month = monthOverride ?: (cal.get(Calendar.MONTH) + 1) // 1..12
    val day = dayOverride ?: cal.get(Calendar.DAY_OF_MONTH)

    data class ShowerSpec(val label: String, val radiantDecDeg: Double, val peakScore: Int)
    val active = mutableListOf<ShowerSpec>()
    fun isRadiantReachable(decDeg: Double): Boolean = (90.0 - kotlin.math.abs(latitude - decDeg)) >= 12.0

    if ((month == 12 && day >= 28) || (month == 1 && day <= 12)) {
        active += ShowerSpec(
            AppStrings.tr(
                "Quadrantides (actif 28 déc.–12 janv. • pic 3–4 janv., ZHR ~80–120/h)",
                "Quadrantids (active Dec 28–Jan 12 • peak Jan 3–4, ZHR ~80–120/h)"
            ),
            49.0,
            if (month == 1 && day in 2..5) 10 else 6
        )
    }
    if (month == 4 && day in 16..25) {
        active += ShowerSpec(
            AppStrings.tr(
                "Lyrides (actif 16–25 avr. • pic 22 avr., ZHR ~18/h)",
                "Lyrids (active Apr 16–25 • peak Apr 22, ZHR ~18/h)"
            ),
            34.0,
            if (day in 21..23) 9 else 5
        )
    }
    if ((month == 4 && day >= 19) || (month == 5 && day <= 28)) {
        active += ShowerSpec(
            AppStrings.tr(
                "Êta Aquarides (actif 19 avr.–28 mai • pic 5–6 mai, ZHR ~40–50/h à l'aube)",
                "Eta Aquariids (active Apr 19–May 28 • peak May 5–6, ZHR ~40–50/h at dawn)"
            ),
            -1.0,
            if (month == 5 && day in 4..8) 9 else 5
        )
    }
    if ((month == 7 && day >= 17) || (month == 8 && day <= 24)) {
        active += ShowerSpec(
            AppStrings.tr(
                "Perséides (actif 17 juil.–24 août • pic 12–13 août, ZHR ~100/h)",
                "Perseids (active Jul 17–Aug 24 • peak Aug 12–13, ZHR ~100/h)"
            ),
            58.0,
            if (month == 8 && day in 10..15) 10 else 6
        )
    }
    if ((month == 7 && day >= 12) || (month == 8 && day <= 23)) {
        active += ShowerSpec(
            AppStrings.tr(
                "Delta Aquarides Sud (actif 12 juil.–23 août • pic 29–30 juil., ZHR ~25/h)",
                "Southern Delta Aquariids (active Jul 12–Aug 23 • peak Jul 29–30, ZHR ~25/h)"
            ),
            -16.0,
            if (month == 7 && day in 28..31) 11 else 4
        )
    }
    if (month == 10 && day in 6..10) {
        active += ShowerSpec(
            AppStrings.tr(
                "Draconides (actif 6–10 oct. • pic 8–9 oct., ZHR ~10/h)",
                "Draconids (active Oct 6–10 • peak Oct 8–9, ZHR ~10/h)"
            ),
            54.0,
            7
        )
    }
    if ((month == 10 && day >= 2) || (month == 11 && day <= 7)) {
        active += ShowerSpec(
            AppStrings.tr(
                "Orionides (actif 2 oct.–7 nov. • pic 21–22 oct., ZHR ~20/h)",
                "Orionids (active Oct 2–Nov 7 • peak Oct 21–22, ZHR ~20/h)"
            ),
            16.0,
            if (month == 10 && day in 20..23) 9 else 5
        )
    }
    if (month == 11 && day in 6..30) {
        active += ShowerSpec(
            AppStrings.tr(
                "Léonides (actif 6–30 nov. • pic 17–18 nov., ZHR ~15/h)",
                "Leonids (active Nov 6–30 • peak Nov 17–18, ZHR ~15/h)"
            ),
            22.0,
            if (day in 16..19) 9 else 5
        )
    }
    if (month == 12 && day in 4..17) {
        active += ShowerSpec(
            AppStrings.tr(
                "Géminides (actif 4–17 déc. • pic 13–14 déc., ZHR ~120–150/h)",
                "Geminids (active Dec 4–17 • peak Dec 13–14, ZHR ~120–150/h)"
            ),
            33.0,
            if (day in 12..15) 10 else 6
        )
    }
    if (month == 12 && day in 17..26) {
        active += ShowerSpec(
            AppStrings.tr(
                "Ursides (actif 17–26 déc. • pic 22–23 déc., ZHR ~10/h)",
                "Ursids (active Dec 17–26 • peak Dec 22–23, ZHR ~10/h)"
            ),
            76.0,
            if (day in 21..23) 8 else 4
        )
    }

    val reachable = active.filter { isRadiantReachable(it.radiantDecDeg) }.sortedByDescending { it.peakScore }
    return when {
        reachable.isEmpty() -> AppStrings.tr(
            "Aucun essaim majeur actif • Météores sporadiques (~5 à 10/h sous ciel noir)",
            "No major shower active • Sporadic meteors (~5–10/h under dark skies)"
        )
        reachable.size == 1 -> reachable.first().label
        else -> "${reachable[0].label} + ${reachable[1].label.substringBefore("(").trim()}"
    }
}
