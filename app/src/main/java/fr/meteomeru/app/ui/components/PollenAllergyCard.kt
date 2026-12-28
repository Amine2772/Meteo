package fr.meteomeru.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.LocalFlorist
import androidx.compose.material.icons.rounded.SelfImprovement
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.meteomeru.app.ui.theme.readableOnSurface
import fr.meteomeru.app.data.model.AirQuality
import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.data.model.CurrentConditions
import fr.meteomeru.app.data.model.HourlyForecast
import fr.meteomeru.app.ui.theme.LocalExtendedColors
import fr.meteomeru.app.ui.theme.LocalWeatherUnits
import fr.meteomeru.app.ui.theme.isExpertTerminology
import fr.meteomeru.app.ui.util.IosLiquidAlertDialog
import fr.meteomeru.app.ui.util.IosMotion
import fr.meteomeru.app.ui.util.liquidGlassCard
import fr.meteomeru.app.ui.util.roundedCardSurface
import fr.meteomeru.app.util.isEnglish
import fr.meteomeru.app.util.tr

@Composable
fun PollenAllergyCard(
    airQuality: AirQuality,
    current: CurrentConditions,
    hourly: List<HourlyForecast>,
    city: CityLocation,
    hasActiveAlert: Boolean = false,
    timezoneId: String = "Europe/Paris",
    modifier: Modifier = Modifier
) {
    val units = LocalWeatherUnits.current
    val ext = LocalExtendedColors.current
    val cardBg = ext.cardBackground
    val cardBorder = ext.cardBorder
    val summaryTailBg = if (ext.isDark) Color(0xFF0F1E36).copy(alpha = 0.72f) else ext.cardElevated

    val isEn = isEnglish()
    val isExpert = isExpertTerminology()
    val isLargeFont = LocalDensity.current.fontScale >= 1.3f
    val assessment = remember(airQuality, current, hourly, city, hasActiveAlert, units, timezoneId, isEn, isExpert) {
        PollenHealthAnalyzer.analyze(
            airQuality = airQuality,
            current = current,
            hourly = hourly,
            city = city,
            hasActiveAlert = hasActiveAlert,
            units = units,
            timezoneId = timezoneId,
            isExpert = isExpert
        )
    }

    val isOutOfSeasonLowRisk = !assessment.isLiveCamsData || assessment.overallRaepIndex <= 1
    var isExpandedInLowSeason by androidx.compose.runtime.saveable.rememberSaveable(city.id, isOutOfSeasonLowRisk) { mutableStateOf(!isOutOfSeasonLowRisk) }
    var showDetailDialog by remember { mutableStateOf(false) }
    var showBodyEffects by androidx.compose.runtime.saveable.rememberSaveable(city.id) { mutableStateOf(false) }
    var showSimpleTips by androidx.compose.runtime.saveable.rememberSaveable(city.id) { mutableStateOf(false) }

    // Top 3 most relevant pollens to keep the card super clean & mainstream
    val mainTaxa = remember(assessment.taxa) {
        assessment.taxa.sortedByDescending { it.riskScore * 100.0 + it.grainsPerM3 }.take(3)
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
            .testTag("pollen_allergy_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. HEADER SIMPLE & CLAIR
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
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(assessment.overallColor.copy(alpha = 0.18f))
                            .border(1.dp, assessment.overallColor.copy(alpha = 0.45f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.LocalFlorist,
                            contentDescription = tr("Pollens et Allergies", "Pollen and Allergies"),
                            tint = assessment.overallColor,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        AutoResizedText(
                            text = tr("Pollens & Allergies", "Pollen & Allergies"),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp
                            ),
                            minFontSize = 12.sp,
                            color = ext.textPrimary
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.Verified,
                                contentDescription = tr("Source fiable", "Verified source"),
                                tint = ext.accentCyan,
                                modifier = Modifier.size(12.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            AutoResizedText(
                                text = assessment.sourceName,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.Medium
                                ),
                                minFontSize = 10.sp,
                                color = if (assessment.isLiveCamsData) ext.accentCyan else ext.textSecondary,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.width(6.dp))

                Box(
                    modifier = Modifier
                        .heightIn(min = 44.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .semantics { role = Role.Button }
                        .clickable { showDetailDialog = true }
                        .testTag("pollen_details_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(ext.pillBackground),
                        contentAlignment = Alignment.Center
                    ) {
                        AutoResizedText(
                            text = tr("Tous les pollens", "All pollen"),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 10.5.sp
                            ),
                            minFontSize = 10.sp,
                            color = ext.accentCyan,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            // 2. RÉSUMÉ DE LA SITUATION DU JOUR (SIMPLE & VISUEL)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .drawWithCache {
                        val cr = CornerRadius(16.dp.toPx())
                        val sw = 1.dp.toPx()
                        val hs = sw / 2f
                        val tl = androidx.compose.ui.geometry.Offset(hs, hs)
                        val sz = androidx.compose.ui.geometry.Size(size.width - sw, size.height - sw)
                        val summaryBrush = Brush.horizontalGradient(
                            colors = listOf(
                                assessment.overallColor.copy(alpha = 0.18f),
                                summaryTailBg
                            )
                        )
                        val borderColor = assessment.overallColor.copy(alpha = 0.35f)
                        val borderStroke = Stroke(width = sw)
                        onDrawBehind {
                            drawRoundRect(brush = summaryBrush, cornerRadius = cr)
                            drawRoundRect(color = borderColor, topLeft = tl, size = sz, cornerRadius = cr, style = borderStroke)
                        }
                    }
                    .padding(14.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .drawWithCache {
                                    val cr = CornerRadius(8.dp.toPx())
                                    val bg = assessment.overallColor.copy(alpha = 0.24f)
                                    onDrawBehind {
                                        drawRoundRect(color = bg, cornerRadius = cr)
                                    }
                                }
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = if (assessment.isLiveCamsData) {
                                    if (assessment.overallRaepIndex == 0) {
                                        tr("Risque nul", "No risk")
                                    } else {
                                        tr("Risque ${assessment.overallRiskLabel}", "${assessment.overallRiskLabel} risk")
                                    }
                                } else {
                                    assessment.overallRiskLabel
                                },
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                ),
                                color = assessment.overallColor.readableOnSurface(ext.isDark),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Text(
                            text = tr("Principal : ", "Primary: ") + assessment.dominantAllergenName,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.5.sp
                            ),
                            color = ext.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                    }

                    Text(
                        text = assessment.situationHeadline,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            lineHeight = 18.sp
                        ),
                        color = ext.textPrimary
                    )

                    Text(
                        text = assessment.weatherSimpleExplanation,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = 12.sp,
                            lineHeight = 16.5.sp
                        ),
                        color = ext.textSecondary
                    )

                    if (isOutOfSeasonLowRisk) {
                        val lowSeasonChevronRotation = animateFloatAsState(
                            targetValue = if (isExpandedInLowSeason) 180f else 0f,
                            animationSpec = IosMotion.SnappyFloatSpring,
                            label = "pollen_low_season_chevron"
                        )
                        val lowSeasonStateDesc = if (isExpandedInLowSeason) tr("Déplié", "Expanded") else tr("Replié", "Collapsed")
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 44.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .semantics {
                                    role = Role.Button
                                    stateDescription = lowSeasonStateDesc
                                }
                                .clickable { isExpandedInLowSeason = !isExpandedInLowSeason },
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(ext.pillBackground)
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                AutoResizedText(
                                    text = if (isExpandedInLowSeason) {
                                        tr("Mode détaillé actif • Replier", "Detailed mode • Collapse")
                                    } else if (!assessment.isLiveCamsData) {
                                        tr("Voir les fiches allergènes & conseils généraux", "View allergen guide & general tips")
                                    } else {
                                        tr("Mode compact (risque faible) • Voir les 3 familles & conseils", "Compact mode (low risk) • View top 3 & tips")
                                    },
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    minFontSize = 10.sp,
                                    color = ext.accentCyan,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Icon(
                                    imageVector = Icons.Rounded.ExpandMore,
                                    contentDescription = if (isExpandedInLowSeason) tr("Replier", "Collapse") else tr("Déplier", "Expand"),
                                    tint = ext.accentCyan,
                                    modifier = Modifier
                                        .size(16.dp)
                                        .graphicsLayer { rotationZ = lowSeasonChevronRotation.value }
                                )
                            }
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = isExpandedInLowSeason,
                enter = IosMotion.AccordionEnter,
                exit = IosMotion.AccordionExit
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(13.dp)) {
                    // 3. LES 3 GRANDES FAMILLES DU MOMENT EN UN COUP D'ŒIL (uniquement si mesures CAMS disponibles)
                    if (assessment.isLiveCamsData) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            mainTaxa.forEach { taxon ->
                                SimplePollenPill(
                                    taxon = taxon,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

            // 4. COMMENT VOS YEUX ET VOTRE CORPS PEUVENT RÉAGIR (ACCORDÉON REPLIÉ PAR DÉFAUT AVEC ANIMATION MODERNE)
            val bodyEffectsArrowRotationState = animateFloatAsState(
                targetValue = if (showBodyEffects) 180f else 0f,
                animationSpec = IosMotion.SnappyFloatSpring,
                label = "body_effects_arrow_rotation"
            )
            val bodyEffectsBgState = animateColorAsState(
                targetValue = if (showBodyEffects) ext.accentCyan.copy(alpha = 0.10f) else ext.subtleSurface,
                animationSpec = IosMotion.ColorSpring,
                label = "body_effects_bg"
            )
            val bodyEffectsBorderState = animateColorAsState(
                targetValue = if (showBodyEffects) ext.accentCyan.copy(alpha = 0.42f) else ext.divider,
                animationSpec = IosMotion.ColorSpring,
                label = "body_effects_border"
            )

            val bodyEffectsStateDesc = if (showBodyEffects) tr("Déplié", "Expanded") else tr("Replié", "Collapsed")
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = if (isLargeFont) 48.dp else 44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .drawWithCache {
                        val cr = CornerRadius(14.dp.toPx(), 14.dp.toPx())
                        val sw = 1.dp.toPx()
                        val hs = sw / 2f
                        val stroke = Stroke(width = sw)
                        val tl = androidx.compose.ui.geometry.Offset(hs, hs)
                        val sz = androidx.compose.ui.geometry.Size(size.width - sw, size.height - sw)
                        onDrawBehind {
                            drawRoundRect(color = bodyEffectsBgState.value, cornerRadius = cr)
                            drawRoundRect(
                                color = bodyEffectsBorderState.value,
                                topLeft = tl,
                                size = sz,
                                cornerRadius = cr,
                                style = stroke
                            )
                        }
                    }
                    .semantics {
                        role = Role.Button
                        stateDescription = bodyEffectsStateDesc
                    }
                    .clickable { showBodyEffects = !showBodyEffects }
                    .testTag("toggle_pollen_body_effects_button")
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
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
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF38BDF8).copy(alpha = if (showBodyEffects) 0.25f else 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Visibility,
                                    contentDescription = null,
                                    tint = ext.accentCyan,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            AutoResizedText(
                                text = tr("Effets possibles sur les yeux et le corps", "Possible effects on eyes & body"),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                ),
                                minFontSize = 10.sp,
                                color = ext.textPrimary,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(
                                    if (showBodyEffects) ext.accentCyan.copy(alpha = 0.22f)
                                    else ext.pillBackground
                                )
                                .border(
                                    width = 1.dp,
                                    color = if (showBodyEffects) ext.accentCyan.copy(alpha = 0.50f) else ext.cardBorder,
                                    shape = CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ExpandMore,
                                contentDescription = if (showBodyEffects) tr("Réduire", "Collapse") else tr("Ouvrir", "Open"),
                                tint = ext.accentCyan,
                                modifier = Modifier
                                    .size(18.dp)
                                    .graphicsLayer { rotationZ = bodyEffectsArrowRotationState.value }
                            )
                        }
                    }

                    AnimatedVisibility(
                        visible = showBodyEffects,
                        enter = IosMotion.AccordionEnter,
                        exit = IosMotion.AccordionExit
                    ) {
                        Column(
                            modifier = Modifier.padding(top = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SimpleBodyReactionRow(
                                icon = Icons.Rounded.Visibility,
                                accentColor = Color(0xFF38BDF8),
                                title = assessment.eyesSummary,
                                lines = assessment.eyesSymptoms
                            )

                            SimpleBodyReactionRow(
                                icon = Icons.Rounded.HealthAndSafety,
                                accentColor = Color(0xFFFBBF24),
                                title = assessment.respiratorySummary,
                                lines = assessment.respiratorySymptoms
                            )

                            SimpleBodyReactionRow(
                                icon = Icons.Rounded.SelfImprovement,
                                accentColor = Color(0xFFA78BFA),
                                title = assessment.bodySummary,
                                lines = assessment.bodySymptoms
                            )
                        }
                    }
                }
            }

            // 5. BONS RÉFLEXES DU JOUR (DÉPLIABLE AVEC ANIMATION MODERNE)
            val tipsArrowRotationState = animateFloatAsState(
                targetValue = if (showSimpleTips) 180f else 0f,
                animationSpec = IosMotion.SnappyFloatSpring,
                label = "tips_arrow_rotation"
            )
            val tipsBgState = animateColorAsState(
                targetValue = if (showSimpleTips) Color(0xFF10B981).copy(alpha = 0.10f) else ext.subtleSurface,
                animationSpec = IosMotion.ColorSpring,
                label = "tips_bg"
            )
            val tipsBorderState = animateColorAsState(
                targetValue = if (showSimpleTips) Color(0xFF10B981).copy(alpha = 0.42f) else ext.divider,
                animationSpec = IosMotion.ColorSpring,
                label = "tips_border"
            )

            val tipsStateDesc = if (showSimpleTips) tr("Déplié", "Expanded") else tr("Replié", "Collapsed")
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .drawWithCache {
                        val cr = CornerRadius(14.dp.toPx(), 14.dp.toPx())
                        val sw = 1.dp.toPx()
                        val hs = sw / 2f
                        val stroke = Stroke(width = sw)
                        val tl = androidx.compose.ui.geometry.Offset(hs, hs)
                        val sz = androidx.compose.ui.geometry.Size(size.width - sw, size.height - sw)
                        onDrawBehind {
                            drawRoundRect(color = tipsBgState.value, cornerRadius = cr)
                            drawRoundRect(
                                color = tipsBorderState.value,
                                topLeft = tl,
                                size = sz,
                                cornerRadius = cr,
                                style = stroke
                            )
                        }
                    }
                    .heightIn(min = if (isLargeFont) 48.dp else 44.dp)
                    .semantics {
                        role = Role.Button
                        stateDescription = tipsStateDesc
                    }
                    .clickable { showSimpleTips = !showSimpleTips }
                    .testTag("toggle_pollen_tips_button")
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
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
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF10B981).copy(alpha = if (showSimpleTips) 0.25f else 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Shield,
                                    contentDescription = null,
                                    tint = Color(0xFF10B981),
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            AutoResizedText(
                                text = tr("Conseils simples pour vous protéger", "Simple tips to protect yourself"),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                ),
                                minFontSize = 10.sp,
                                color = ext.textPrimary,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(
                                    if (showSimpleTips) Color(0xFF10B981).copy(alpha = 0.22f)
                                    else ext.pillBackground
                                )
                                .border(
                                    width = 1.dp,
                                    color = if (showSimpleTips) Color(0xFF10B981).copy(alpha = 0.50f) else ext.cardBorder,
                                    shape = CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ExpandMore,
                                contentDescription = if (showSimpleTips) tr("Réduire", "Collapse") else tr("Ouvrir", "Open"),
                                tint = if (showSimpleTips) Color(0xFF10B981) else ext.accentCyan,
                                modifier = Modifier
                                    .size(18.dp)
                                    .graphicsLayer { rotationZ = tipsArrowRotationState.value }
                            )
                        }
                    }

                    AnimatedVisibility(
                        visible = showSimpleTips,
                        enter = IosMotion.AccordionEnter,
                        exit = IosMotion.AccordionExit
                    ) {
                        Column(
                            modifier = Modifier.padding(top = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            assessment.simpleTips.forEach { tip ->
                                Row(verticalAlignment = Alignment.Top) {
                                    Text(
                                        text = "• ",
                                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                                        color = Color(0xFF10B981)
                                    )
                                    Text(
                                        text = tip,
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontSize = 11.5.sp,
                                            lineHeight = 16.sp
                                        ),
                                        color = ext.textSecondary
                                    )
                                }
                            }
                        }
                    }
                }
            }
                }
            }
        }
    }

    if (showDetailDialog) {
        PollenDetailDialog(
            assessment = assessment,
            cityName = city.localizedDisplayName(),
            onDismiss = { showDetailDialog = false }
        )
    }
}

@Composable
private fun SimplePollenPill(
    taxon: PollenTaxonReading,
    modifier: Modifier = Modifier
) {
    val ext = LocalExtendedColors.current
    val pillBg = ext.subtleSurface
    Box(
        modifier = modifier
            .roundedCardSurface(pillBg, taxon.color.copy(alpha = 0.28f), cornerRadius = 12.dp)
            .padding(horizontal = 8.dp, vertical = 10.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            AutoResizedText(
                text = taxon.nameFr,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.5.sp
                ),
                minFontSize = 10.sp,
                color = ext.textPrimary,
                maxLines = 1,
                softWrap = false
            )
            AutoResizedText(
                text = taxon.simpleCategory,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                minFontSize = 10.sp,
                color = ext.textSecondary,
                maxLines = 1,
                softWrap = false
            )
            Box(
                modifier = Modifier
                    .drawWithCache {
                        val cr = CornerRadius(6.dp.toPx())
                        val bg = taxon.color.copy(alpha = 0.18f)
                        onDrawBehind {
                            drawRoundRect(color = bg, cornerRadius = cr)
                        }
                    }
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            ) {
                AutoResizedText(
                    text = taxon.riskLabel,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.5.sp
                    ),
                    minFontSize = 10.sp,
                    color = taxon.color.readableOnSurface(ext.isDark),
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

@Composable
private fun SimpleBodyReactionRow(
    icon: ImageVector,
    accentColor: Color,
    title: String,
    lines: List<String>
) {
    val ext = LocalExtendedColors.current
    val rowBg = ext.subtleSurface
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .roundedCardSurface(rowBg, accentColor.copy(alpha = 0.25f), cornerRadius = 14.dp)
            .padding(12.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(accentColor.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accentColor.readableOnSurface(ext.isDark),
                        modifier = Modifier.size(14.dp)
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.5.sp
                    ),
                    color = accentColor.readableOnSurface(ext.isDark)
                )
            }

            lines.forEach { line ->
                Text(
                    text = line,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp
                    ),
                    color = ext.textSecondary
                )
            }
        }
    }
}

@Composable
fun PollenDetailDialog(
    assessment: PollenSituationAssessment,
    cityName: String,
    onDismiss: () -> Unit
) {
    val ext = LocalExtendedColors.current
    val isExpert = isExpertTerminology()
    IosLiquidAlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(assessment.overallColor.copy(alpha = 0.2f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.LocalFlorist,
                        contentDescription = null,
                        tint = assessment.overallColor,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = tr("Pollens à $cityName", "Pollen in $cityName"),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = ext.textPrimary
                    )
                    Text(
                        text = assessment.sourceSubtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                assessment.taxa.forEach { taxon ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(ext.subtleSurface)
                            .border(1.dp, taxon.color.copy(alpha = 0.3f), RoundedCornerShape(12.dp))
                            .padding(11.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${taxon.nameFr} (${taxon.simpleCategory})",
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (assessment.isLiveCamsData && taxon.isMeasured) {
                                        val unitLabel = if (isExpert) tr("gr/m³", "grains/m³") else tr("grains", "grains")
                                        "${taxon.riskLabel} • ${PollenHealthAnalyzer.formatGrains(taxon.grainsPerM3)} $unitLabel"
                                    } else {
                                        tr("Non mesuré", "Not measured")
                                    },
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                                    color = if (assessment.isLiveCamsData) taxon.color.readableOnSurface(ext.isDark) else ext.textSecondary,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                            LinearProgressIndicator(
                                progress = {
                                    if (!assessment.isLiveCamsData || taxon.riskScore <= 0) 0f
                                    else (taxon.riskScore / 5f).coerceIn(0.10f, 1f)
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(CircleShape),
                                color = taxon.color,
                                trackColor = ext.divider
                            )
                            Text(
                                text = taxon.simpleExplanation,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontSize = 11.sp,
                                    lineHeight = 15.sp
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("close_pollen_dialog")
            ) {
                Text(tr("Fermer", "Close"), color = ext.accentCyan, fontWeight = FontWeight.Bold)
            }
        },
        containerColor = ext.dialogBackground,
        shape = RoundedCornerShape(24.dp)
    )
}
