package fr.meteomeru.app.ui.components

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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.meteomeru.app.ui.theme.LocalExtendedColors
import fr.meteomeru.app.ui.theme.LocalWeatherUnits
import fr.meteomeru.app.ui.util.WeatherFormatters
import fr.meteomeru.app.util.AudioAcousticsMode
import fr.meteomeru.app.util.DynamicWeatherIconManager
import fr.meteomeru.app.util.WeatherAmbianceType
import fr.meteomeru.app.util.WeatherIconType
import fr.meteomeru.app.util.WeatherSoundscapeManager
import fr.meteomeru.app.util.isEnglish
import fr.meteomeru.app.util.tr
import kotlin.math.roundToInt

@Composable
internal fun SettingsDynamicIconCard(
    currentWeatherCode: Int,
    currentIsDay: Boolean
) {
    val context = LocalContext.current
    val ext = LocalExtendedColors.current
    val accentCyan = ext.accentCyan

    val dynamicIcon by DynamicWeatherIconManager.currentIconFlow.collectAsStateWithLifecycle()
    val isAutoSync by DynamicWeatherIconManager.isAutoSyncFlow.collectAsStateWithLifecycle()
    val isEn = isEnglish()
    val liveConditionName = remember(currentWeatherCode, currentIsDay, isEn) {
        WeatherFormatters.getWeatherDescription(currentWeatherCode, currentIsDay)
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(ext.subtleSurface)
            .border(1.dp, accentCyan.copy(alpha = 0.25f), RoundedCornerShape(16.dp))
            .padding(14.dp)
            .testTag("dynamic_icon_settings_card")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val isLivePreview = isAutoSync || dynamicIcon == WeatherIconType.DEFAULT
                val (previewCode, previewIsDay) = if (isLivePreview) {
                    currentWeatherCode to currentIsDay
                } else {
                    when (dynamicIcon) {
                        WeatherIconType.SUNNY -> 0 to true
                        WeatherIconType.NIGHT_CLEAR -> 0 to false
                        WeatherIconType.NIGHT_CLOUDY -> 1 to false
                        WeatherIconType.NIGHT_RAINY -> 61 to false
                        WeatherIconType.DEFAULT -> currentWeatherCode to currentIsDay
                        WeatherIconType.CLOUDY -> 3 to currentIsDay
                        WeatherIconType.RAINY -> 61 to currentIsDay
                        WeatherIconType.STORMY -> 95 to currentIsDay
                        WeatherIconType.SNOWY -> 71 to currentIsDay
                    }
                }
                AppBrandLogoBadge(
                    weatherCode = previewCode,
                    isDay = previewIsDay,
                    badgeSize = 42.dp,
                    iconSize = 27.dp,
                    cornerRadius = 12.dp
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("Icône & Badge Météo Dynamique", "Dynamic Weather Icon & Badge"),
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = when {
                            isAutoSync -> tr(
                                "$liveConditionName • Badge + icône d'accueil synchronisés",
                                "$liveConditionName • Badge + home icon synced"
                            )
                            dynamicIcon == WeatherIconType.DEFAULT -> tr(
                                "$liveConditionName • Badge live (icône d'accueil stable)",
                                "$liveConditionName • Live badge (static home icon)"
                            )
                            else -> "${dynamicIcon.localizedDisplayName()} • ${dynamicIcon.localizedDescription()}"
                        },
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        color = accentCyan
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("Synchroniser l'icône d'accueil", "Sync Home Screen Icon"),
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = tr(
                            "Optionnel : modifie l'icône sur l'écran d'accueil en arrière-plan (le badge dans l'app reste toujours dynamique)",
                            "Optional: updates launcher icon in the background (in-app badge always stays live)"
                        ),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = isAutoSync,
                    onCheckedChange = { enabled ->
                        DynamicWeatherIconManager.setAutoSyncEnabled(context, enabled)
                        if (enabled) {
                            DynamicWeatherIconManager.updateIconForWeather(
                                context = context,
                                weatherCode = currentWeatherCode,
                                isDay = currentIsDay
                            )
                        }
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = accentCyan,
                        checkedTrackColor = accentCyan.copy(alpha = 0.35f)
                    )
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = tr("Choisir manuellement :", "Select manually:"),
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                ),
                modifier = Modifier.padding(bottom = 6.dp)
            )

            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(WeatherIconType.entries) { iconType ->
                    val isSelected = !isAutoSync && dynamicIcon == iconType
                    val (chipCode, chipIsDay) = when (iconType) {
                        WeatherIconType.SUNNY -> 0 to true
                        WeatherIconType.NIGHT_CLEAR -> 0 to false
                        WeatherIconType.NIGHT_CLOUDY -> 1 to false
                        WeatherIconType.NIGHT_RAINY -> 61 to false
                        WeatherIconType.DEFAULT -> 1 to true
                        WeatherIconType.CLOUDY -> 3 to true
                        WeatherIconType.RAINY -> 61 to true
                        WeatherIconType.STORMY -> 95 to true
                        WeatherIconType.SNOWY -> 71 to true
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (isSelected) accentCyan.copy(alpha = 0.22f)
                                else ext.subtleSurface
                            )
                            .border(
                                width = 1.dp,
                                color = if (isSelected) accentCyan else ext.subtleBorder,
                                shape = RoundedCornerShape(10.dp)
                            )
                            .clickable {
                                DynamicWeatherIconManager.selectManualIcon(context, iconType)
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ModernWeatherIcon(
                                weatherCode = chipCode,
                                isDay = chipIsDay,
                                size = 18.dp,
                                animated = false
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = iconType.localizedDisplayName(),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                    fontSize = 11.sp
                                ),
                                color = if (isSelected) ext.onCardPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SettingsSoundscapeCard() {
    val context = LocalContext.current
    val ext = LocalExtendedColors.current
    val accentCyan = ext.accentCyan
    val accentAmber = ext.accentAmber

    val isSoundEnabled by WeatherSoundscapeManager.isSoundEnabledFlow.collectAsStateWithLifecycle()
    val soundVolume by WeatherSoundscapeManager.volumeFlow.collectAsStateWithLifecycle()
    val isSoundAutoSync by WeatherSoundscapeManager.isAutoSyncFlow.collectAsStateWithLifecycle()
    val activeAmbiance by WeatherSoundscapeManager.activeAmbianceFlow.collectAsStateWithLifecycle()
    val acousticsMode by WeatherSoundscapeManager.acousticsModeFlow.collectAsStateWithLifecycle()
    val mixProfile by WeatherSoundscapeManager.mixProfileFlow.collectAsStateWithLifecycle()
    val playbackStatus by WeatherSoundscapeManager.playbackStatusFlow.collectAsStateWithLifecycle()

    val isEn = isEnglish()
    val windUnit = LocalWeatherUnits.current.windSpeed
    val activeLayersSummary = remember(mixProfile, isEn, windUnit) { mixProfile.activeLayersSummary(windUnit) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(ext.subtleSurface)
            .border(
                1.dp,
                if (isSoundEnabled) accentAmber.copy(alpha = 0.45f) else ext.subtleBorder,
                RoundedCornerShape(16.dp)
            )
            .padding(14.dp)
            .testTag("soundscape_settings_card")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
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
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(ext.subtleSurface)
                            .border(
                                1.dp,
                                if (isSoundEnabled) accentAmber.copy(alpha = 0.65f) else accentCyan.copy(alpha = 0.35f),
                                CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isSoundEnabled) {
                                Icons.AutoMirrored.Rounded.VolumeUp
                            } else {
                                Icons.AutoMirrored.Rounded.VolumeOff
                            },
                            contentDescription = if (isSoundEnabled) tr("Son météo actif", "Weather sound active") else tr("Son météo désactivé", "Weather sound muted"),
                            tint = if (isSoundEnabled) accentAmber else accentCyan,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = tr("Ambiance Météo Temps Réel", "Real-Time Weather Soundscape"),
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${activeAmbiance.emoji} ${playbackStatus.localizedLabel()}",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                            color = if (isSoundEnabled) accentAmber else accentCyan
                        )
                    }
                }
                Switch(
                    checked = isSoundEnabled,
                    onCheckedChange = { enabled ->
                        WeatherSoundscapeManager.setSoundEnabled(context, enabled)
                    },
                    modifier = Modifier.testTag("toggle_sound_ambiance_switch"),
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = accentAmber,
                        checkedTrackColor = accentAmber.copy(alpha = 0.35f)
                    )
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Indicateur temps réel des couches DSP actives
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(
                        if (isSoundEnabled) accentAmber.copy(alpha = 0.12f)
                        else accentCyan.copy(alpha = 0.09f)
                    )
                    .border(
                        1.dp,
                        if (isSoundEnabled) accentAmber.copy(alpha = 0.35f) else accentCyan.copy(alpha = 0.25f),
                        RoundedCornerShape(10.dp)
                    )
                    .padding(horizontal = 10.dp, vertical = 8.dp)
                    .testTag("soundscape_active_layers_badge")
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = if (isSoundEnabled) tr("Couches actives en direct", "Active live sound layers") else tr("Profil prêt pour la météo actuelle", "Profile ready for current weather"),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = if (isSoundEnabled) accentAmber else accentCyan
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = activeLayersSummary,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.5.sp
                        ),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            Text(
                text = tr(
                    "Moteur 4 couches continu sans boucle répétitive • Fondu fluide & AudioFocus Android",
                    "Seamless 4-layer continuous synthesis • Smooth crossfade & Android AudioFocus"
                ),
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 9.5.sp,
                    fontWeight = FontWeight.Medium
                ),
                color = accentCyan.copy(alpha = 0.85f),
                modifier = Modifier.padding(top = 6.dp)
            )

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = tr("Volume ambiance : ${(soundVolume * 100f).roundToInt()}%", "Ambient volume: ${(soundVolume * 100f).roundToInt()}%"),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = tr("Réinitialiser (30%)", "Reset (30%)"),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = accentCyan
                    ),
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable {
                            WeatherSoundscapeManager.setVolume(
                                context,
                                WeatherSoundscapeManager.DEFAULT_DISCREET_VOLUME
                            )
                        }
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }

            Slider(
                value = soundVolume,
                onValueChange = { newVol ->
                    // Update DSP gain smoothly in memory without writing SharedPreferences XML on every drag pixel
                    WeatherSoundscapeManager.setVolumeLive(newVol)
                },
                onValueChangeFinished = {
                    WeatherSoundscapeManager.setVolume(context, WeatherSoundscapeManager.volumeFlow.value)
                },
                valueRange = 0.0f..1.0f,
                colors = SliderDefaults.colors(
                    thumbColor = accentAmber,
                    activeTrackColor = accentAmber,
                    inactiveTrackColor = ext.trackBackground
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(34.dp)
                    .testTag("sound_volume_slider")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("Synchronisation météo continue", "Continuous weather sync"),
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = tr(
                            "Ajuste en continu pluie, vent, rafales, température et orage",
                            "Continuously adapts rain, wind, gusts, temperature & thunder"
                        ),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = isSoundAutoSync,
                    onCheckedChange = { auto ->
                        WeatherSoundscapeManager.setAutoSync(context, auto)
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = accentCyan,
                        checkedTrackColor = accentCyan.copy(alpha = 0.35f)
                    )
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = tr("Acoustique & perspective d'écoute :", "Acoustics & listening perspective:"),
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                ),
                modifier = Modifier.padding(bottom = 6.dp)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AudioAcousticsMode.entries.forEach { mode ->
                    val isSelected = acousticsMode == mode
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (isSelected) accentCyan.copy(alpha = 0.22f)
                                else ext.subtleSurface
                            )
                            .border(
                                1.dp,
                                if (isSelected) accentCyan else ext.subtleBorder,
                                RoundedCornerShape(10.dp)
                            )
                            .clickable {
                                WeatherSoundscapeManager.setAcousticsMode(context, mode)
                            }
                            .padding(vertical = 8.dp, horizontal = 8.dp)
                            .testTag("acoustics_mode_${mode.name.lowercase()}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = mode.localizedLabel(),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 11.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                ),
                                color = if (isSelected) accentCyan else MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = mode.localizedSubtitle(),
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                                color = if (isSelected) accentCyan.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = tr("Écouter / choisir un préréglage météo :", "Preview / choose a weather preset:"),
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                ),
                modifier = Modifier.padding(bottom = 6.dp)
            )

            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(WeatherAmbianceType.entries) { ambType ->
                    val isSelected = activeAmbiance == ambType && (!isSoundAutoSync || isSoundEnabled)
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (isSelected) accentAmber.copy(alpha = 0.22f)
                                else ext.subtleSurface
                            )
                            .border(
                                width = 1.dp,
                                color = if (isSelected) accentAmber else ext.subtleBorder,
                                shape = RoundedCornerShape(10.dp)
                            )
                            .clickable {
                                WeatherSoundscapeManager.selectManualAmbiance(
                                    context = context,
                                    type = ambType,
                                    autoEnableSound = true
                                )
                            }
                            .padding(horizontal = 10.dp, vertical = 7.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(text = ambType.emoji, fontSize = 14.sp)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = ambType.localizedTitle(),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                    fontSize = 11.sp
                                ),
                                color = if (isSelected) ext.onCardPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}
