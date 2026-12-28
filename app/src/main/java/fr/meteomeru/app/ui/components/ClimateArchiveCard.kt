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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material.icons.rounded.WbSunny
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.meteomeru.app.data.model.ClimateArchiveSummary
import fr.meteomeru.app.ui.theme.LocalExtendedColors
import fr.meteomeru.app.ui.theme.isExpertTerminology
import fr.meteomeru.app.ui.theme.term
import fr.meteomeru.app.ui.util.IosMotion
import fr.meteomeru.app.ui.theme.LocalWeatherUnits
import fr.meteomeru.app.ui.theme.WeatherAmber
import fr.meteomeru.app.ui.theme.readableOnSurface
import fr.meteomeru.app.ui.util.WeatherFormatters
import fr.meteomeru.app.ui.util.liquidGlassCard
import fr.meteomeru.app.util.tr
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
            .padding(16.dp)
    ) {
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 44.dp)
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
                                "${archive.localizedNormalsSourceLabel(isExpert = isExpert)} • $cityName"
                            } else if (archive.hasLocalNormals && safeRainNorm > 0.0 && canJudgeRainAnomaly) {
                                "${tr("Pluie", "Rain")} $rainSign$rainDeltaPct% • $rainQualif"
                            } else {
                                val headerDays = if (observedRainDays > 0) observedRainDays else observedDays
                                if (headerDays > 0) {
                                    tr(
                                        "Début de mois (${headerDays}j) • ${safeRainAcc.roundToInt()} mm",
                                        "Early month (${headerDays}d) • ${safeRainAcc.roundToInt()} mm"
                                    )
                                } else {
                                    tr(
                                        "Début de mois • ${safeRainAcc.roundToInt()} mm",
                                        "Early month • ${safeRainAcc.roundToInt()} mm"
                                    )
                                }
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
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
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
                                    if (displayRainDays > 0) {
                                        tr("Début de mois (${displayRainDays}j)", "Early month (${displayRainDays}d)")
                                    } else {
                                        tr("Début de mois", "Early month")
                                    }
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
                                    if (displaySunDays > 0) {
                                        tr("Début de mois (${displaySunDays}j)", "Early month (${displaySunDays}d)")
                                    } else {
                                        tr("Début de mois", "Early month")
                                    }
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
