package fr.meteomeru.app.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.rounded.BeachAccess
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.meteomeru.app.data.model.AirQuality
import fr.meteomeru.app.data.model.DailyForecast
import fr.meteomeru.app.ui.theme.LocalExtendedColors
import fr.meteomeru.app.ui.theme.readableOnSurface
import fr.meteomeru.app.ui.util.IosMotion
import java.util.Locale

@androidx.compose.runtime.Immutable
data class UvCategory(
    val levelName: String,
    val color: Color,
    val advice: String,
    val protectionItems: List<Pair<ImageVector, String>>
)

object UvIndexHelper {
    fun getCategory(uvValue: Double, isDay: Boolean = true, isAvailable: Boolean = true): UvCategory {
        if (isDay && !isAvailable) {
            return UvCategory(
                levelName = "Indisponible",
                color = Color(0xFF94A3B8),
                advice = "Indice UV momentanément non publié pour cette source.",
                protectionItems = emptyList()
            )
        }
        if (!isDay) {
            return UvCategory(
                levelName = "Nul (Nuit)",
                color = Color(0xFF818CF8),
                advice = "Le soleil est couché. Aucun rayonnement ultraviolet n'atteint la surface.",
                protectionItems = listOf(
                    Pair(Icons.Rounded.Bedtime, "Aucun rayonnement UV (Nuit)")
                )
            )
        }
        return when {
            uvValue < 1.0 -> UvCategory(
                levelName = "Nul à très faible",
                color = Color(0xFF10B981),
                advice = "Rayonnement UV quasi nul. Aucune protection solaire nécessaire.",
                protectionItems = listOf(
                    Pair(Icons.Rounded.WbSunny, "Aucune protection requise")
                )
            )
            uvValue < 3.0 -> UvCategory(
                levelName = "Faible",
                color = Color(0xFF10B981),
                advice = "Risque minime. Profitez du plein air en toute sérénité.",
                protectionItems = listOf(
                    Pair(Icons.Rounded.WbSunny, "Lunettes si besoin")
                )
            )
            uvValue < 6.0 -> UvCategory(
                levelName = "Modéré",
                color = Color(0xFFF59E0B),
                advice = "Exposition modérée. Chapeau et lunettes recommandés en milieu de journée.",
                protectionItems = listOf(
                    Pair(Icons.Rounded.Security, "SPF 15-30"),
                    Pair(Icons.Rounded.WbSunny, "Chapeau & Lunettes")
                )
            )
            uvValue < 8.0 -> UvCategory(
                levelName = "Élevé",
                color = Color(0xFFFB923C),
                advice = "Protection nécessaire. Réduisez l'exposition entre 12h et 16h.",
                protectionItems = listOf(
                    Pair(Icons.Rounded.Security, "SPF 30+"),
                    Pair(Icons.Rounded.BeachAccess, "Rechercher l'ombre"),
                    Pair(Icons.Rounded.Schedule, "Éviter 12h-16h")
                )
            )
            uvValue < 11.0 -> UvCategory(
                levelName = "Très élevé",
                color = Color(0xFFEF4444),
                advice = "Protection maximale obligatoire. Peau vulnérable aux coups de soleil.",
                protectionItems = listOf(
                    Pair(Icons.Rounded.Security, "SPF 50+"),
                    Pair(Icons.Rounded.BeachAccess, "Ombre obligatoire"),
                    Pair(Icons.Rounded.Schedule, "Repos en intérieur")
                )
            )
            else -> UvCategory(
                levelName = "Extrême",
                color = Color(0xFF8B5CF6),
                advice = "Danger extrême. Évitez toute sortie au soleil direct.",
                protectionItems = listOf(
                    Pair(Icons.Rounded.Security, "Protection totale"),
                    Pair(Icons.Rounded.BeachAccess, "Rester à l'abri")
                )
            )
        }
    }
}

/**
 * Modern data card displaying current UV index.
 * At night (`!isDay`), collapses automatically into a sleek single-line compact strip
 * so nocturnal astronomy & lunar cards take center stage.
 */
@Composable
fun UvIndexCard(
    airQuality: AirQuality,
    todayForecast: DailyForecast? = null,
    isDay: Boolean = true,
    modifier: Modifier = Modifier
) {
    val ext = LocalExtendedColors.current
    val cardBg = ext.cardBackground
    val cardBorder = ext.cardBorder
    val uvAvailable = !isDay || airQuality.isUvAvailable
    val uvValue = if (!isDay) 0.0 else airQuality.uvIndex
    val maxUvAvailable = todayForecast?.isUvMaxAvailable ?: false
    val maxUv = todayForecast?.uvIndexMax ?: 0.0
    val category = remember(uvValue, isDay, uvAvailable) { UvIndexHelper.getCategory(uvValue, isDay, uvAvailable) }
    var expandedAtNight by androidx.compose.runtime.saveable.rememberSaveable(isDay) { mutableStateOf(false) }
    val showCompactNight = !isDay && !expandedAtNight

    AnimatedContent(
        targetState = showCompactNight,
        transitionSpec = { IosMotion.ContentSwapTransition },
        label = "uv_night_expand_transition",
        modifier = modifier.fillMaxWidth()
    ) { isCompact ->
    if (isCompact) {
        // Smart Nocturnal Compact 1-Line Strip
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .drawWithCache {
                    val cr = CornerRadius(16.dp.toPx())
                    val sw = 1.dp.toPx()
                    val hs = sw / 2f
                    val borderTopLeft = Offset(hs, hs)
                    val borderSize = Size(size.width - sw, size.height - sw)
                    val borderStroke = Stroke(width = sw)
                    onDrawBehind {
                        drawRoundRect(color = cardBg, cornerRadius = cr)
                        drawRoundRect(
                            color = cardBorder,
                            topLeft = borderTopLeft,
                            size = borderSize,
                            cornerRadius = cr,
                            style = borderStroke
                        )
                    }
                }
                .clickable { expandedAtNight = true }
                .testTag("uv_index_metric_card")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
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
                            .background(category.color.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Bedtime,
                            contentDescription = "UV Nuit",
                            tint = category.color,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "UV ${String.format(Locale.FRANCE, "%.1f", uvValue)} — ${category.levelName}",
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        ),
                        color = ext.textPrimary,
                        maxLines = 1
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (maxUvAvailable && maxUv > 0.0) {
                        Text(
                            text = "Pic jour : ${String.format(Locale.FRANCE, "%.1f", maxUv)}",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Icon(
                        imageVector = Icons.Rounded.ExpandMore,
                        contentDescription = "Déplier l'indice UV",
                        tint = ext.textTertiary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    } else {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .drawWithCache {
                val cr = CornerRadius(20.dp.toPx())
                val sw = 1.dp.toPx()
                val hs = sw / 2f
                val borderTopLeft = Offset(hs, hs)
                val borderSize = Size(size.width - sw, size.height - sw)
                val borderStroke = Stroke(width = sw)
                onDrawBehind {
                    drawRoundRect(color = cardBg, cornerRadius = cr)
                    drawRoundRect(
                        color = cardBorder,
                        topLeft = borderTopLeft,
                        size = borderSize,
                        cornerRadius = cr,
                        style = borderStroke
                    )
                }
            }
            .then(if (!isDay) Modifier.clickable { expandedAtNight = false } else Modifier)
            .testTag("uv_index_metric_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(category.color.copy(alpha = 0.15f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.WbSunny,
                            contentDescription = "Indice UV",
                            tint = category.color,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    AutoResizedText(
                        text = "Indice UV (Rayonnement)",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        minFontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                }

                if (maxUvAvailable && maxUv > 0.0) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(ext.pillBackground)
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        AutoResizedText(
                            text = "Max jour : ${String.format(Locale.FRANCE, "%.1f", maxUv)}",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            minFontSize = 9.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (!isDay) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Icon(
                        imageVector = Icons.Rounded.ExpandLess,
                        contentDescription = "Réduire",
                        tint = ext.textTertiary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(category.color.copy(alpha = 0.18f))
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = if (uvAvailable) "UV ${String.format(Locale.FRANCE, "%.1f", uvValue)}" else "UV N/D",
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 24.sp
                        ),
                        color = category.color.readableOnSurface(ext.isDark)
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column {
                    Text(
                        text = category.levelName,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Échelle OMS (0-11+)",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            val animatedUvRatio = animateFloatAsState(
                targetValue = if (uvAvailable) (uvValue.toFloat() / 12f).coerceIn(0f, 1f) else 0f,
                animationSpec = IosMotion.FluidFloatSpring,
                label = "uv_spectrum_pin"
            )
            val pinColor = category.color
            Spacer(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(20.dp)
                    .drawWithCache {
                        val trackH = 8.dp.toPx()
                        val trackY = (size.height - trackH) / 2f
                        val corner = CornerRadius(trackH / 2f, trackH / 2f)
                        val trackTopLeft = Offset(0f, trackY)
                        val trackSize = Size(size.width, trackH)
                        val spectrumBrush = Brush.horizontalGradient(
                            listOf(
                                Color(0xFF10B981),
                                Color(0xFFF59E0B),
                                Color(0xFFFB923C),
                                Color(0xFFEF4444),
                                Color(0xFF8B5CF6)
                            )
                        )
                        val pinRadius = 7.dp.toPx()
                        val innerPinRadius = pinRadius - 1.dp.toPx()
                        val usableWidth = (size.width - pinRadius * 2f).coerceAtLeast(0f)
                        val centerY = size.height / 2f
                        val pinStroke = Stroke(width = 2.dp.toPx())

                        onDrawBehind {
                            drawRoundRect(
                                brush = spectrumBrush,
                                topLeft = trackTopLeft,
                                size = trackSize,
                                cornerRadius = corner
                            )
                            val pinCenter = Offset(pinRadius + usableWidth * animatedUvRatio.value, centerY)
                            drawCircle(
                                color = Color.White,
                                radius = pinRadius,
                                center = pinCenter
                            )
                            drawCircle(
                                color = pinColor,
                                radius = innerPinRadius,
                                center = pinCenter,
                                style = pinStroke
                            )
                        }
                    }
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "0 (Nul)",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "3 (Modéré)",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "6 (Élevé)",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "8 (Très élevé)",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "11+",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = category.advice,
                style = MaterialTheme.typography.bodySmall.copy(lineHeight = 16.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (category.protectionItems.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    category.protectionItems.forEach { (icon, label) ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(ext.subtleSurface)
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = category.color.readableOnSurface(ext.isDark),
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium
                                ),
                                color = MaterialTheme.colorScheme.onSurface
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
