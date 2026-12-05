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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LocationCity
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Policy
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.AppVersionInfo
import com.example.data.model.CityLocation
import com.example.data.model.WeatherSource
import com.example.ui.theme.LocalExtendedColors
import com.example.ui.theme.WeatherCyan
import com.example.util.WeatherPreferencesManager
import java.util.Locale

@Composable
fun SettingsDialog(
    onDismiss: () -> Unit,
    onClearCache: () -> Unit,
    effects3DEnabled: Boolean = true,
    onToggleEffects3D: (Boolean) -> Unit = {},
    currentWeatherCode: Int = 1,
    currentIsDay: Boolean = true,
    activeCity: CityLocation = CityLocation.MERU,
    selectedSource: WeatherSource = WeatherSource.AROME_HD
) {
    val ext = LocalExtendedColors.current
    val accentCyan = ext.accentCyan
    val isAdFree by com.example.ads.GoogleAdsManager.adFreeFlow.collectAsStateWithLifecycle()
    val themeMode by WeatherPreferencesManager.themeModeFlow.collectAsStateWithLifecycle()
    val weatherUnits by WeatherPreferencesManager.unitsFlow.collectAsStateWithLifecycle()
    var showCacheConfirmation by remember { mutableStateOf(false) }
    var expandedVersion by remember { mutableStateOf<String?>(AppVersionInfo.currentVersionName) }
    var showAllReleases by remember { mutableStateOf(false) }
    var showPrivacyPolicyDialog by remember { mutableStateOf(false) }
    var easterEggDevTaps by remember { mutableIntStateOf(0) }
    var showDevEasterEggDialog by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .systemBarsPadding()
                .imePadding()
                .padding(vertical = 12.dp)
                .clip(RoundedCornerShape(26.dp))
                .border(1.dp, ext.cardBorder, RoundedCornerShape(26.dp))
                .testTag("settings_dialog"),
            shape = RoundedCornerShape(26.dp),
            color = ext.dialogSurface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(WeatherCyan.copy(alpha = 0.2f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = null,
                                tint = WeatherCyan,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "Paramètres & À propos",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp
                            ),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("close_settings_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Fermer",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                // App Version Card
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(ext.subtleSurface)
                        .border(1.dp, accentCyan.copy(alpha = 0.35f), RoundedCornerShape(18.dp))
                        .padding(16.dp)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        AppBrandLogoBadge(
                            weatherCode = currentWeatherCode,
                            isDay = currentIsDay,
                            badgeSize = 54.dp,
                            iconSize = 36.dp,
                            cornerRadius = 16.dp
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Météo Méru",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 20.sp
                            ),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(WeatherCyan.copy(alpha = 0.2f))
                                .padding(horizontal = 12.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = "Version ${AppVersionInfo.currentVersionName} (Build ${AppVersionInfo.currentVersionCode})",
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    color = WeatherCyan
                                )
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = Color(0xFF10B981),
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Version à jour • Météo-France AROME HD",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                // SECTION 1: STATION & MODÈLE MÉTÉO
                SettingsCategoryHeader(
                    icon = Icons.Rounded.LocationCity,
                    title = "Station & Données Météo"
                )
                Spacer(modifier = Modifier.height(10.dp))
                StationAndCacheCard(
                    activeCity = activeCity,
                    selectedSource = selectedSource,
                    showCacheConfirmation = showCacheConfirmation,
                    onClearCache = {
                        onClearCache()
                        showCacheConfirmation = true
                    }
                )

                Spacer(modifier = Modifier.height(20.dp))

                // SECTION 2: ALERTES & NOTIFICATIONS LOCALES
                SettingsCategoryHeader(
                    icon = Icons.Rounded.NotificationsActive,
                    title = "Alertes & Notifications"
                )
                Spacer(modifier = Modifier.height(10.dp))
                SettingsAlertsNotificationCard()

                Spacer(modifier = Modifier.height(20.dp))

                // SECTION 3: PERSONNALISATION & AFFICHAGE
                SettingsCategoryHeader(
                    icon = Icons.Rounded.AutoAwesome,
                    title = "Personnalisation & Affichage"
                )
                Spacer(modifier = Modifier.height(10.dp))
                SettingsThemeCard(themeMode = themeMode)
                Spacer(modifier = Modifier.height(10.dp))
                SettingsUnitsCard(weatherUnits = weatherUnits)
                Spacer(modifier = Modifier.height(10.dp))
                SettingsDynamicIconCard(
                    currentWeatherCode = currentWeatherCode,
                    currentIsDay = currentIsDay
                )
                Spacer(modifier = Modifier.height(10.dp))
                SettingsSoundscapeCard()
                Spacer(modifier = Modifier.height(10.dp))
                Settings3DEffectsCard(
                    effects3DEnabled = effects3DEnabled,
                    onToggleEffects3D = onToggleEffects3D
                )

                Spacer(modifier = Modifier.height(20.dp))

                // SECTION 4: ABONNEMENTS & ANNONCES
                SettingsCategoryHeader(
                    icon = Icons.Rounded.Star,
                    title = "Abonnements & Annonces"
                )
                Spacer(modifier = Modifier.height(10.dp))
                SettingsAdFreeCard(isAdFree = isAdFree)

                Spacer(modifier = Modifier.height(20.dp))

                // SECTION 5: HISTORIQUE DES VERSIONS
                SettingsCategoryHeader(
                    icon = Icons.Rounded.History,
                    title = "Historique des Versions & Mises à jour",
                    onClick = {
                        easterEggDevTaps++
                        if (easterEggDevTaps >= 5) {
                            easterEggDevTaps = 0
                            showDevEasterEggDialog = true
                        }
                    }
                )
                Spacer(modifier = Modifier.height(10.dp))
                SettingsChangelogSection(
                    expandedVersion = expandedVersion,
                    onToggleVersion = { version ->
                        expandedVersion = if (expandedVersion == version) null else version
                    },
                    showAllReleases = showAllReleases,
                    onToggleShowAll = { showAllReleases = !showAllReleases }
                )

                // Privacy Policy
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(ext.subtleSurface)
                        .clickable { showPrivacyPolicyDialog = true }
                        .padding(12.dp)
                        .testTag("privacy_policy_button")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Policy,
                            contentDescription = null,
                            tint = WeatherCyan,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "Politique de Confidentialité",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Protection des données & conformité Google Play",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Button(
                    onClick = onDismiss,
                    colors = ButtonDefaults.buttonColors(containerColor = WeatherCyan),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dismiss_settings_button")
                ) {
                    Text(
                        text = "Fermer",
                        color = Color(0xFF003544),
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }

    if (showPrivacyPolicyDialog) {
        PrivacyPolicyAlertDialog(onDismiss = { showPrivacyPolicyDialog = false })
    }

    if (showDevEasterEggDialog) {
        DevEasterEggAlertDialog(onDismiss = { showDevEasterEggDialog = false })
    }
}

@Composable
private fun StationAndCacheCard(
    activeCity: CityLocation,
    selectedSource: WeatherSource,
    showCacheConfirmation: Boolean,
    onClearCache: () -> Unit
) {
    val ext = LocalExtendedColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(ext.subtleSurface)
            .border(1.dp, ext.subtleBorder, RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        val stationTitle = if (activeCity.postalCode.isNotBlank()) {
            "Station ${activeCity.name} (${activeCity.postalCode})"
        } else {
            "Station ${activeCity.name}"
        }
        val latDir = if (activeCity.latitude >= 0) "N" else "S"
        val lonDir = if (activeCity.longitude >= 0) "E" else "O"
        val coordsLabel = String.format(
            Locale.US,
            "%.4f°%s, %.4f°%s",
            kotlin.math.abs(activeCity.latitude),
            latDir,
            kotlin.math.abs(activeCity.longitude),
            lonDir
        )
        val stationSubtitle = listOf(activeCity.department, activeCity.region, coordsLabel)
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString(" • ")

        SettingsInfoRow(
            icon = Icons.Rounded.LocationCity,
            title = stationTitle,
            subtitle = stationSubtitle
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(ext.subtleBorder)
        )
        SettingsInfoRow(
            icon = Icons.Rounded.Sensors,
            title = "Modèle Actif",
            subtitle = "${selectedSource.displayName} (Maille ${selectedSource.resolution})"
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(ext.subtleBorder)
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .clickable { onClearCache() }
                .padding(vertical = 4.dp)
                .testTag("clear_cache_button"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Rounded.CleaningServices,
                    contentDescription = null,
                    tint = if (showCacheConfirmation) Color(0xFF10B981) else WeatherCyan,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = "Vider le cache des données",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (showCacheConfirmation) "Cache nettoyé avec succès !" else "Forcer une réactualisation immédiate",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        color = if (showCacheConfirmation) Color(0xFF10B981) else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
