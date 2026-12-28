package fr.meteomeru.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.meteomeru.app.ui.util.LiquidGlassSegmentedBar
import fr.meteomeru.app.ui.theme.LocalExtendedColors
import fr.meteomeru.app.ui.theme.LocalWeatherUnits
import fr.meteomeru.app.ui.theme.term
import fr.meteomeru.app.ui.util.WeatherFormatters
import fr.meteomeru.app.util.AudioAcousticsMode
import fr.meteomeru.app.util.DynamicWeatherIconManager
import fr.meteomeru.app.util.WeatherAmbianceType
import fr.meteomeru.app.util.WeatherIconType
import fr.meteomeru.app.util.WeatherSoundscapeManager
import fr.meteomeru.app.util.isEnglish
import fr.meteomeru.app.util.tr
import kotlin.math.roundToInt

private fun WeatherIconType.toPreviewWeather(
    fallbackCode: Int,
    fallbackIsDay: Boolean
): Pair<Int, Boolean> = when (this) {
    WeatherIconType.SUNNY -> 0 to true
    WeatherIconType.NIGHT_CLEAR -> 0 to false
    WeatherIconType.NIGHT_CLOUDY -> 1 to false
    WeatherIconType.NIGHT_RAINY -> 61 to false
    WeatherIconType.DEFAULT -> fallbackCode to fallbackIsDay
    WeatherIconType.CLOUDY -> 3 to fallbackIsDay
    WeatherIconType.RAINY -> 61 to fallbackIsDay
    WeatherIconType.STORMY -> 95 to fallbackIsDay
    WeatherIconType.SNOWY -> 71 to fallbackIsDay
}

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
                    dynamicIcon.toPreviewWeather(
                        fallbackCode = currentWeatherCode,
                        fallbackIsDay = currentIsDay
                    )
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
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .toggleable(
                        value = isAutoSync,
                        role = Role.Switch,
                        onValueChange = { enabled ->
                            DynamicWeatherIconManager.setAutoSyncEnabled(context, enabled)
                            if (enabled) {
                                DynamicWeatherIconManager.updateIconForWeather(
                                    context = context,
                                    weatherCode = currentWeatherCode,
                                    isDay = currentIsDay
                                )
                            }
                        }
                    ),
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
                    onCheckedChange = null,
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
                items(WeatherIconType.entries, key = { it.name }) { iconType ->
                    val isSelected = !isAutoSync && dynamicIcon == iconType
                    val (chipCode, chipIsDay) = iconType.toPreviewWeather(
                        fallbackCode = 1,
                        fallbackIsDay = true
                    )
                    Box(
                        modifier = Modifier
                            .heightIn(min = 44.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .semantics {
                                role = Role.Button
                                selected = isSelected
                            }
                            .clickable {
                                DynamicWeatherIconManager.selectManualIcon(context, iconType)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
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
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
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
    val mixWithMusic by WeatherSoundscapeManager.mixWithMusicFlow.collectAsStateWithLifecycle()
    val backgroundPlayback by WeatherSoundscapeManager.backgroundPlaybackFlow.collectAsStateWithLifecycle()
    val sleepTimerRemainingSec by WeatherSoundscapeManager.sleepTimerRemainingSecFlow.collectAsStateWithLifecycle()
    val layerMix by WeatherSoundscapeManager.layerMixFlow.collectAsStateWithLifecycle()
    var isMixerExpanded by remember { mutableStateOf(false) }

    val isEn = isEnglish()
    val windUnit = LocalWeatherUnits.current.windSpeed
    val activeLayersSummary = remember(mixProfile, isEn, windUnit) { mixProfile.activeLayersSummary(windUnit) }
    val sleepTimerOptions = remember { listOf(0, 15, 30, 60) }
    var chosenSleepPresetMin by rememberSaveable {
        mutableIntStateOf(
            when {
                sleepTimerRemainingSec <= 0 -> 0
                sleepTimerRemainingSec <= 15 * 60 -> 15
                sleepTimerRemainingSec <= 30 * 60 -> 30
                else -> 60
            }
        )
    }
    LaunchedEffect(sleepTimerRemainingSec) {
        if (sleepTimerRemainingSec <= 0) {
            chosenSleepPresetMin = 0
        } else if (chosenSleepPresetMin == 0) {
            chosenSleepPresetMin = when {
                sleepTimerRemainingSec <= 15 * 60 -> 15
                sleepTimerRemainingSec <= 30 * 60 -> 30
                else -> 60
            }
        }
    }
    val selectedSleepIndex = remember(chosenSleepPresetMin, sleepTimerRemainingSec) {
        if (sleepTimerRemainingSec <= 0) 0
        else sleepTimerOptions.indexOf(chosenSleepPresetMin).coerceAtLeast(1)
    }
    val sleepCountdownLabel = remember(sleepTimerRemainingSec, isEn) {
        if (sleepTimerRemainingSec <= 0) {
            null
        } else {
            val mins = sleepTimerRemainingSec / 60
            val secs = sleepTimerRemainingSec % 60
            String.format(if (isEn) java.util.Locale.ENGLISH else java.util.Locale.FRENCH, "%d:%02d", mins, secs)
        }
    }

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
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .toggleable(
                        value = isSoundEnabled,
                        role = Role.Switch,
                        onValueChange = { enabled ->
                            WeatherSoundscapeManager.setSoundEnabled(context, enabled)
                        }
                    )
                    .testTag("toggle_sound_ambiance_switch"),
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
                        val statusSubtitle = if (isSoundEnabled && soundVolume <= 0.005f) {
                            tr("Volume à 0 % (muet)", "Volume at 0% (muted)")
                        } else {
                            playbackStatus.localizedLabel()
                        }
                        Text(
                            text = "${activeAmbiance.emoji} $statusSubtitle",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                            color = if (isSoundEnabled) accentAmber else accentCyan
                        )
                    }
                }
                Switch(
                    checked = isSoundEnabled,
                    onCheckedChange = null,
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
                text = term(
                    "Ambiance 4 couches continue sans coupure • Fondu doux & respecte vos autres apps audio",
                    "Seamless 4-layer ambient audio • Smooth fade & respects your other audio apps",
                    "Moteur DSP 4 couches • 32 kHz continu sans boucle • Fondu 50 ms & AudioFocus Android",
                    "4-layer DSP engine • Seamless 32 kHz synthesis • 50 ms fade & Android AudioFocus"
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
                Box(
                    modifier = Modifier
                        .heightIn(min = 44.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .semantics { role = Role.Button }
                        .clickable {
                            WeatherSoundscapeManager.setVolume(
                                context,
                                WeatherSoundscapeManager.DEFAULT_DISCREET_VOLUME
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = tr("Réinitialiser (30%)", "Reset (30%)"),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = accentCyan
                        ),
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            // Keep value-driven Slider overload for live DSP StateFlow synchronization.
            @Suppress("DEPRECATION")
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
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .toggleable(
                        value = isSoundAutoSync,
                        role = Role.Switch,
                        onValueChange = { auto ->
                            WeatherSoundscapeManager.setAutoSync(context, auto)
                        }
                    ),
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
                    onCheckedChange = null,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = accentCyan,
                        checkedTrackColor = accentCyan.copy(alpha = 0.35f)
                    )
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .toggleable(
                        value = mixWithMusic,
                        role = Role.Switch,
                        onValueChange = { enabled ->
                            WeatherSoundscapeManager.setMixWithMusic(context, enabled)
                        }
                    )
                    .testTag("toggle_mix_with_music_switch"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("Mixer avec ma musique", "Mix with my music"),
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = tr(
                            "Laisse Spotify, YouTube ou podcasts jouer simultanément",
                            "Lets Spotify, YouTube or podcasts play simultaneously"
                        ),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = mixWithMusic,
                    onCheckedChange = null,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = accentCyan,
                        checkedTrackColor = accentCyan.copy(alpha = 0.35f)
                    )
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .toggleable(
                        value = backgroundPlayback,
                        role = Role.Switch,
                        onValueChange = { enabled ->
                            WeatherSoundscapeManager.setBackgroundPlayback(context, enabled)
                        }
                    )
                    .testTag("toggle_background_playback_switch"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("Lecture écran éteint", "Play with screen off"),
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = tr(
                            "Maintient l'ambiance en arrière-plan via une notification discrète",
                            "Keeps playback running in the background with a quiet notification"
                        ),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = backgroundPlayback,
                    onCheckedChange = null,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = accentAmber,
                        checkedTrackColor = accentAmber.copy(alpha = 0.35f)
                    )
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = tr("Minuterie sommeil :", "Sleep timer:"),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                )
                if (sleepCountdownLabel != null) {
                    Text(
                        text = tr("Arrêt dans $sleepCountdownLabel", "Stops in $sleepCountdownLabel"),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = accentAmber
                        ),
                        modifier = Modifier.testTag("sleep_timer_countdown")
                    )
                }
            }

            LiquidGlassSegmentedBar(
                items = sleepTimerOptions,
                selectedIndex = selectedSleepIndex,
                onSelect = { idx ->
                    sleepTimerOptions.getOrNull(idx)?.let { mins ->
                        chosenSleepPresetMin = mins
                        WeatherSoundscapeManager.setSleepTimerMinutes(context, mins)
                    }
                },
                cornerRadius = 12.dp,
                innerCornerRadius = 9.dp,
                trackPadding = 3.dp,
                itemSpacing = 4.dp,
                itemMinHeight = 44.dp,
                accentColor = accentAmber,
                itemTestTag = { _, mins -> "sleep_timer_${mins}" }
            ) { _, mins, isHighlighted ->
                Text(
                    text = if (mins == 0) tr("Off", "Off") else "${mins}m",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 11.sp,
                        fontWeight = if (isHighlighted) FontWeight.Bold else FontWeight.Medium
                    ),
                    color = if (isHighlighted) accentAmber else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(vertical = 4.dp, horizontal = 6.dp)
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

            LiquidGlassSegmentedBar(
                items = AudioAcousticsMode.entries,
                selectedIndex = AudioAcousticsMode.entries.indexOf(acousticsMode).coerceAtLeast(0),
                onSelect = { idx ->
                    AudioAcousticsMode.entries.getOrNull(idx)?.let {
                        WeatherSoundscapeManager.setAcousticsMode(context, it)
                    }
                },
                cornerRadius = 12.dp,
                innerCornerRadius = 9.dp,
                trackPadding = 3.dp,
                itemSpacing = 4.dp,
                itemMinHeight = 46.dp,
                accentColor = accentCyan,
                itemTestTag = { _, mode -> "acoustics_mode_${mode.name.lowercase()}" }
            ) { _, mode, isHighlighted ->
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(vertical = 5.dp, horizontal = 4.dp)
                ) {
                    Text(
                        text = when (mode) {
                            AudioAcousticsMode.EXTERIOR -> tr("Extérieur", "Outdoors")
                            AudioAcousticsMode.WINDOW -> tr("Fenêtre", "Window")
                            AudioAcousticsMode.SHELTERED -> tr("Sous abri", "Sheltered")
                        },
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.5.sp,
                            fontWeight = if (isHighlighted) FontWeight.Bold else FontWeight.Medium
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        color = if (isHighlighted) accentCyan else MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = when (mode) {
                            AudioAcousticsMode.EXTERIOR -> tr("Air libre", "Open air")
                            AudioAcousticsMode.WINDOW -> tr("Sur vitre", "On glass")
                            AudioAcousticsMode.SHELTERED -> tr("Feutré", "Muffled")
                        },
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        color = if (isHighlighted) accentCyan.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Accordéon pliable : Mini-mixeur 4 couches
            val mixerStateDesc = if (isMixerExpanded) tr("Déplié", "Expanded") else tr("Replié", "Collapsed")
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(ext.subtleSurface)
                    .border(1.dp, ext.subtleBorder, RoundedCornerShape(12.dp))
                    .testTag("soundscape_mixer_accordion")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 44.dp)
                        .semantics {
                            role = Role.Button
                            stateDescription = mixerStateDesc
                        }
                        .clickable { isMixerExpanded = !isMixerExpanded }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = tr("Mixeur 4 couches (avancé)", "4-layer mixer (advanced)"),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.sp
                        ),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Icon(
                        imageVector = if (isMixerExpanded) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown,
                        contentDescription = if (isMixerExpanded) tr("Replier le mixeur", "Collapse mixer") else tr("Ouvrir le mixeur", "Expand mixer"),
                        tint = accentCyan,
                        modifier = Modifier.size(18.dp)
                    )
                }

                AnimatedVisibility(
                    visible = isMixerExpanded,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 10.dp, end = 10.dp, bottom = 10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            Box(
                                modifier = Modifier
                                    .heightIn(min = 44.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .semantics { role = Role.Button }
                                    .clickable {
                                        WeatherSoundscapeManager.resetLayerMix(context)
                                    }
                                    .testTag("mixer_reset_button"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = tr("Réinitialiser (100%)", "Reset (100%)"),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = accentCyan
                                    ),
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }

                        MixerLayerSlider(
                            label = tr("Pluie / Précipitations", "Rain / Precipitation"),
                            value = layerMix.precipLevel,
                            accentColor = accentCyan,
                            trackColor = ext.trackBackground,
                            testTag = "mixer_slider_precip",
                            onLiveChange = { WeatherSoundscapeManager.setLayerMixLive(WeatherSoundscapeManager.layerMixFlow.value.copy(precipLevel = it)) },
                            onFinishChange = { WeatherSoundscapeManager.setLayerMix(context, WeatherSoundscapeManager.layerMixFlow.value) }
                        )
                        MixerLayerSlider(
                            label = tr("Vent & Rafales", "Wind & Gusts"),
                            value = layerMix.windLevel,
                            accentColor = accentCyan,
                            trackColor = ext.trackBackground,
                            testTag = "mixer_slider_wind",
                            onLiveChange = { WeatherSoundscapeManager.setLayerMixLive(WeatherSoundscapeManager.layerMixFlow.value.copy(windLevel = it)) },
                            onFinishChange = { WeatherSoundscapeManager.setLayerMix(context, WeatherSoundscapeManager.layerMixFlow.value) }
                        )
                        MixerLayerSlider(
                            label = tr("Fond atmosphérique", "Atmospheric bed"),
                            value = layerMix.bedLevel,
                            accentColor = accentAmber,
                            trackColor = ext.trackBackground,
                            testTag = "mixer_slider_bed",
                            onLiveChange = { WeatherSoundscapeManager.setLayerMixLive(WeatherSoundscapeManager.layerMixFlow.value.copy(bedLevel = it)) },
                            onFinishChange = { WeatherSoundscapeManager.setLayerMix(context, WeatherSoundscapeManager.layerMixFlow.value) }
                        )
                        MixerLayerSlider(
                            label = tr("Événements (tonnerre, oiseaux)", "Events (thunder, birds)"),
                            value = layerMix.eventsLevel,
                            accentColor = accentAmber,
                            trackColor = ext.trackBackground,
                            testTag = "mixer_slider_events",
                            onLiveChange = { WeatherSoundscapeManager.setLayerMixLive(WeatherSoundscapeManager.layerMixFlow.value.copy(eventsLevel = it)) },
                            onFinishChange = { WeatherSoundscapeManager.setLayerMix(context, WeatherSoundscapeManager.layerMixFlow.value) }
                        )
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
                items(WeatherAmbianceType.entries, key = { it.name }) { ambType ->
                    val isSelected = activeAmbiance == ambType && (!isSoundAutoSync || isSoundEnabled)
                    Box(
                        modifier = Modifier
                            .heightIn(min = 44.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .semantics {
                                role = Role.Button
                                selected = isSelected
                            }
                            .clickable {
                                WeatherSoundscapeManager.selectManualAmbiance(
                                    context = context,
                                    type = ambType,
                                    autoEnableSound = true
                                )
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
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
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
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

@Composable
private fun MixerLayerSlider(
    label: String,
    value: Float,
    accentColor: androidx.compose.ui.graphics.Color,
    trackColor: androidx.compose.ui.graphics.Color,
    testTag: String,
    onLiveChange: (Float) -> Unit,
    onFinishChange: () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "${(value * 100f).roundToInt()}%",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold
                ),
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        // Keep value-driven Slider overload for live DSP layer mix synchronization.
        @Suppress("DEPRECATION")
        Slider(
            value = value.coerceIn(0f, 1.5f),
            onValueChange = onLiveChange,
            onValueChangeFinished = onFinishChange,
            valueRange = 0f..1.5f,
            colors = SliderDefaults.colors(
                thumbColor = accentColor,
                activeTrackColor = accentColor,
                inactiveTrackColor = trackColor
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp)
                .testTag(testTag)
        )
    }
}
