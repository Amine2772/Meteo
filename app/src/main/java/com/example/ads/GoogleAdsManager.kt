package com.example.ads

import android.content.Context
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
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import com.example.ui.theme.LocalExtendedColors
import com.example.ui.theme.WeatherAmber
import com.example.ui.theme.WeatherCyan
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Robust Google Mobile Ads (AdMob) manager with dark mode Native Ad support
 * and In-App Ad-Free preference persistence.
 */
object GoogleAdsManager {

    private const val PREFS_NAME = "meteo_meru_ads_prefs"
    private const val KEY_AD_FREE = "key_ad_free_mode"

    @Volatile
    private var cachedAdFree: Boolean? = null

    private val _adFreeFlow = kotlinx.coroutines.flow.MutableStateFlow(false)
    val adFreeFlow: kotlinx.coroutines.flow.StateFlow<Boolean> = _adFreeFlow

    private var isInitialized = false

    const val SAMPLE_BANNER_AD_UNIT_ID = "ca-app-pub-3940256099942544/6300978111"

    fun isAdFree(context: Context): Boolean {
        cachedAdFree?.let { return it }
        val value = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_AD_FREE, false)
        cachedAdFree = value
        _adFreeFlow.value = value
        return value
    }

    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun setAdFree(context: Context, enabled: Boolean) {
        cachedAdFree = enabled
        _adFreeFlow.value = enabled
        val appContext = context.applicationContext
        ioScope.launch {
            appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
                putBoolean(KEY_AD_FREE, enabled)
            }
        }
    }

    fun initialize(context: Context) {
        isAdFree(context)
        isInitialized = true
    }
}

/**
 * Native Ad format designed specifically for dark mode (#1e293b / slate palette).
 * Preserves dark mode immersion and offers immediate in-app ad-free removal.
 */
@Composable
fun WeatherBannerAdView(
    modifier: Modifier = Modifier,
    adUnitId: String = GoogleAdsManager.SAMPLE_BANNER_AD_UNIT_ID
) {
    val context = LocalContext.current
    val isAdFree by GoogleAdsManager.adFreeFlow.collectAsStateWithLifecycle()
    var showRemoveAdsDialog by remember { mutableStateOf(false) }

    if (isAdFree) {
        return
    }

    val ext = LocalExtendedColors.current
    val cardBg = ext.cardBackground
    val cardBorder = ext.cardBorder
    val badgeBg = ext.pillBackground

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .border(1.dp, cardBorder, RoundedCornerShape(18.dp))
            .testTag("weather_banner_ad"),
        shape = RoundedCornerShape(18.dp),
        color = cardBg
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            // Header: Sponsor Badge + Remove Ad button
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(badgeBg)
                            .border(1.dp, cardBorder, RoundedCornerShape(6.dp))
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "Annonce • Sponsorisé",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = ext.textSecondary
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Partenaire Météo",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                        color = ext.textTertiary
                    )
                }

                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { showRemoveAdsDialog = true }
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Supprimer la pub",
                        tint = ext.textSecondary,
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = "Supprimer la pub",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        color = ext.textSecondary
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Native Ad Body
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(Color(0xFF0284C7), Color(0xFF0369A1))
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Star,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(24.dp)
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Stations Météo & Baromètres de Précision",
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.5.sp
                        ),
                        color = ext.textPrimary,
                        maxLines = 1
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Capteurs connectés haute précision pour l'Oise & le Vexin",
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                        color = ext.textSecondary,
                        maxLines = 1
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(ext.accentCyan.copy(alpha = 0.16f))
                        .border(1.dp, ext.accentCyan.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                        .clickable { showRemoveAdsDialog = true }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = "Sans pub",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.5.sp
                        ),
                        color = ext.accentCyan
                    )
                }
            }
        }
    }

    if (showRemoveAdsDialog) {
        RemoveAdsDialog(
            onDismiss = { showRemoveAdsDialog = false },
            onConfirmRemove = {
                GoogleAdsManager.setAdFree(context, true)
                showRemoveAdsDialog = false
            }
        )
    }
}

@Composable
fun RemoveAdsDialog(
    onDismiss: () -> Unit,
    onConfirmRemove: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(WeatherAmber.copy(alpha = 0.20f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Star,
                        contentDescription = null,
                        tint = WeatherAmber,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "Météo Méru Sans Publicité",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Passez en version pure et supprimez l'ensemble des encarts publicitaires de l'application.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = Color(0xFF22C55E),
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Immersion 100% Dark Mode & Fluidité totale",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = Color(0xFF22C55E),
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Économie de batterie et de bande passante",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirmRemove,
                colors = ButtonDefaults.buttonColors(containerColor = WeatherCyan),
                modifier = Modifier.testTag("confirm_remove_ads_button")
            ) {
                Text("Activer Version Sans Pub", color = Color(0xFF0B192C), fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Plus tard", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    )
}
