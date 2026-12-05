package com.example.ui.components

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
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.WeatherSource
import com.example.ui.theme.LocalExtendedColors

/**
 * Footer card providing transparency on scientific forecasting models,
 * municipality data and developer credits.
 */
@Composable
fun FooterInfoCard(
    source: WeatherSource,
    cityName: String,
    department: String,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalExtendedColors.current
    val cardBg = ext.cardBackground
    val cardBorder = ext.cardBorder
    Box(
        modifier = modifier
            .fillMaxWidth()
            .drawWithCache {
                val cr = CornerRadius(22.dp.toPx())
                val sw = 1.dp.toPx()
                val hs = sw / 2f
                onDrawBehind {
                    drawRoundRect(color = cardBg, cornerRadius = cr)
                    drawRoundRect(
                        color = cardBorder,
                        topLeft = Offset(hs, hs),
                        size = Size(size.width - sw, size.height - sw),
                        cornerRadius = cr,
                        style = Stroke(width = sw)
                    )
                }
            }
            .padding(18.dp)
            .testTag("footer_info_card")
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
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
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(ext.accentCyan.copy(alpha = 0.20f))
                            .border(1.dp, ext.accentCyan.copy(alpha = 0.40f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Verified,
                            contentDescription = null,
                            tint = ext.accentCyan,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (department.isNotBlank()) "$cityName • $department" else cityName,
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.5.sp
                            ),
                            color = ext.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val modelHorizonLabel = when (source) {
                            WeatherSource.AROME_HD -> "AROME HD (0–48h) + ARPEGE (J+2–7)"
                            else -> "Modèle : ${source.shortName} (${source.resolution})"
                        }
                        AutoResizedText(
                            text = modelHorizonLabel,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                            minFontSize = 8.sp,
                            color = ext.accentCyan,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                // Settings & Sources button
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(ext.pillBackground)
                        .border(1.dp, ext.cardBorder, RoundedCornerShape(10.dp))
                        .clickable { onOpenSettings() }
                        .padding(horizontal = 9.dp, vertical = 6.dp)
                        .testTag("footer_settings_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = "Paramètres",
                            tint = ext.textPrimary,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Options",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.sp
                            ),
                            color = ext.textPrimary,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }

            Text(
                text = "Échéances 0–48h calculées via AROME HD (1.3 km, Météo-France) et tendance J+2 à J+7 via ARPEGE / Centre Européen (ECMWF). Qualité de l'air & pollens via Copernicus CAMS / Atmo France.",
                style = MaterialTheme.typography.bodySmall.copy(
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp
                ),
                color = ext.textSecondary
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Météo $cityName • v${com.example.data.model.AppVersionInfo.currentVersionName}",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = ext.textTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Sans pistage GPS distant",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = ext.textTertiary,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}
