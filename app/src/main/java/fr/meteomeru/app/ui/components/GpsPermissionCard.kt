package fr.meteomeru.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.meteomeru.app.ui.theme.LocalExtendedColors
import fr.meteomeru.app.util.tr

@Composable
fun GpsPermissionCard(
    onRequestPermission: () -> Unit,
    modifier: Modifier = Modifier,
    isPermanentlyDenied: Boolean = false,
    onOpenAppSettings: (() -> Unit)? = null
) {
    val ext = LocalExtendedColors.current
    val cardBg = ext.cardBackground
    val accentAmber = ext.accentAmber
    Box(
        modifier = modifier
            .fillMaxWidth()
            .drawWithCache {
                val cr = CornerRadius(20.dp.toPx())
                val sw = 1.dp.toPx()
                val hs = sw / 2f
                val border = accentAmber.copy(alpha = 0.45f)
                val borderTopLeft = Offset(hs, hs)
                val borderSize = Size((size.width - sw).coerceAtLeast(0f), (size.height - sw).coerceAtLeast(0f))
                val borderStroke = Stroke(width = sw)
                onDrawBehind {
                    drawRoundRect(color = cardBg, cornerRadius = cr)
                    drawRoundRect(
                        color = border,
                        topLeft = borderTopLeft,
                        size = borderSize,
                        cornerRadius = cr,
                        style = borderStroke
                    )
                }
            }
            .testTag("gps_permission_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(accentAmber.copy(alpha = 0.20f))
                    .border(1.dp, accentAmber.copy(alpha = 0.45f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.MyLocation,
                    contentDescription = null,
                    tint = accentAmber,
                    modifier = Modifier.size(24.dp)
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = tr("Activer la Géolocalisation", "Enable Location"),
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                ),
                color = ext.textPrimary
            )

            Spacer(modifier = Modifier.height(4.dp))

            val settingsAction = if (isPermanentlyDenied) onOpenAppSettings else null
            Text(
                text = if (settingsAction != null) {
                    tr(
                        "La permission de localisation a été refusée dans Android. Ouvrez les paramètres de l'application pour l'activer.",
                        "Location permission was denied in Android. Open app settings to enable it."
                    )
                } else {
                    tr(
                        "Autorisez l'accès à votre position pour afficher automatiquement les observations et prévisions météo ultra-locales où que vous soyez.",
                        "Allow location access to automatically show hyper-local weather observations and forecasts wherever you are."
                    )
                },
                style = MaterialTheme.typography.bodySmall.copy(
                    fontSize = 12.sp,
                    lineHeight = 17.sp
                ),
                color = ext.textSecondary,
                modifier = Modifier.padding(horizontal = 8.dp)
            )

            Spacer(modifier = Modifier.height(14.dp))

            Button(
                onClick = { if (settingsAction != null) settingsAction() else onRequestPermission() },
                colors = ButtonDefaults.buttonColors(containerColor = accentAmber),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.testTag("request_gps_button")
            ) {
                Text(
                    text = if (settingsAction != null) tr("Ouvrir les paramètres", "Open settings") else tr("Autoriser ma position", "Allow location"),
                    color = if (ext.isDark) Color(0xFF0F172A) else Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
            }
        }
    }
}
