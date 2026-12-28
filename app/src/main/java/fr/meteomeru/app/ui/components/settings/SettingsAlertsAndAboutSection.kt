package fr.meteomeru.app.ui.components

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.meteomeru.app.data.model.AppVersionInfo
import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.data.model.VersionRelease
import fr.meteomeru.app.ui.theme.LocalExtendedColors
import fr.meteomeru.app.ui.theme.term
import fr.meteomeru.app.ui.theme.readableOnSurface
import fr.meteomeru.app.ui.util.IosLiquidAlertDialog
import fr.meteomeru.app.ui.util.IosMotion
import fr.meteomeru.app.ui.util.bounceClick
import fr.meteomeru.app.util.WeatherPreferencesManager
import fr.meteomeru.app.util.AppStrings
import fr.meteomeru.app.util.AppUpdateChecker
import fr.meteomeru.app.util.tr
import fr.meteomeru.app.worker.WeatherNotificationPrefs
import fr.meteomeru.app.worker.WeatherNotificationScheduler
import kotlinx.coroutines.launch

@Composable
internal fun SettingsWidgetCityCard(
    cities: List<CityLocation>,
    onWidgetCitySelected: ((String?) -> Unit)? = null
) {
    val context = LocalContext.current
    val ext = LocalExtendedColors.current
    val accentCyan = ext.accentCyan
    val preferredCityId by WeatherPreferencesManager.widgetAlertCityIdFlow.collectAsStateWithLifecycle()
    val selectableCities = remember(cities) { cities.filter { !it.isGps } }
    val resolvedTarget = remember(cities, preferredCityId) {
        WeatherPreferencesManager.resolveWidgetTargetCity(cities, preferredCityId)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(ext.subtleSurface)
            .border(1.dp, ext.subtleBorder, RoundedCornerShape(16.dp))
            .padding(14.dp)
            .testTag("settings_widget_city_card"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Rounded.LocationOn,
                contentDescription = null,
                tint = accentCyan,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Column {
                Text(
                    text = tr("Ville du Widget & des Alertes", "Widget & Alerts City"),
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                val targetDept = resolvedTarget.localizedDepartment()
                val deptSuffix = targetDept.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: ""
                Text(
                    text = tr(
                        "Suivie en arrière-plan : ${resolvedTarget.localizedDisplayName()}$deptSuffix",
                        "Monitored in background: ${resolvedTarget.localizedDisplayName()}$deptSuffix"
                    ),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                    color = accentCyan
                )
            }
        }

        if (selectableCities.isNotEmpty()) {
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(selectableCities, key = { "widget_city_${it.id}" }) { city ->
                    val isSelected = city.id == resolvedTarget.id
                    Box(
                        modifier = Modifier
                            .heightIn(min = 44.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .semantics {
                                role = Role.Button
                                selected = isSelected
                            }
                            .bounceClick(pressedScale = 0.95f) {
                                val nextId = if (city.isDefault) null else city.id
                                if (onWidgetCitySelected != null) {
                                    onWidgetCitySelected(nextId)
                                } else {
                                    WeatherPreferencesManager.setWidgetAlertCityId(context, nextId)
                                }
                            }
                            .testTag("widget_city_option_${city.id}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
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
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (city.isDefault) tr("${city.localizedDisplayName()} (Défaut)", "${city.localizedDisplayName()} (Primary)") else city.localizedDisplayName(),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    fontSize = 11.sp
                                ),
                                color = if (isSelected) accentCyan else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SettingsAlertsNotificationCard() {
    val context = LocalContext.current
    val ext = LocalExtendedColors.current
    val accentCyan = ext.accentCyan
    val accentAmber = ext.accentAmber

    val alertsEnabled by WeatherNotificationPrefs.alertsEnabledFlow.collectAsStateWithLifecycle()
    val vigilanceEnabled by WeatherNotificationPrefs.vigilanceAlertsFlow.collectAsStateWithLifecycle()
    val rainEnabled by WeatherNotificationPrefs.rainNextHourAlertsFlow.collectAsStateWithLifecycle()
    val inversionEnabled by WeatherNotificationPrefs.morningInversionAlertsFlow.collectAsStateWithLifecycle()
    val astroAuroraEnabled by WeatherNotificationPrefs.astroAlertsEnabledFlow.collectAsStateWithLifecycle()
    var permissionDeniedNote by rememberSaveable { mutableStateOf(false) }

    fun checkSystemNotifsAllowed(): Boolean {
        val appEnabled = androidx.core.app.NotificationManagerCompat.from(context).areNotificationsEnabled()
        val permGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        return appEnabled && permGranted
    }

    var systemNotifsAllowed by remember { mutableStateOf(checkSystemNotifsAllowed()) }
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner, context) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                systemNotifsAllowed = checkSystemNotifsAllowed()
                if (systemNotifsAllowed) permissionDeniedNote = false
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            permissionDeniedNote = false
            WeatherNotificationPrefs.setAlertsEnabled(context, true)
            WeatherNotificationScheduler.syncSchedule(context)
        } else {
            permissionDeniedNote = true
            WeatherNotificationPrefs.setAlertsEnabled(context, false)
            WeatherNotificationScheduler.syncSchedule(context)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(ext.subtleSurface)
            .border(
                1.dp,
                if (alertsEnabled) accentCyan.copy(alpha = 0.45f) else ext.subtleBorder,
                RoundedCornerShape(16.dp)
            )
            .padding(14.dp)
            .testTag("notifications_settings_card")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .toggleable(
                        value = alertsEnabled,
                        role = Role.Switch,
                        onValueChange = { enable ->
                            if (enable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                val granted = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.POST_NOTIFICATIONS
                                ) == PackageManager.PERMISSION_GRANTED
                                if (granted) {
                                    permissionDeniedNote = false
                                    WeatherNotificationPrefs.setAlertsEnabled(context, true)
                                    WeatherNotificationScheduler.syncSchedule(context)
                                } else {
                                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            } else {
                                permissionDeniedNote = false
                                WeatherNotificationPrefs.setAlertsEnabled(context, enable)
                                WeatherNotificationScheduler.syncSchedule(context)
                            }
                        }
                    )
                    .testTag("toggle_weather_alerts_switch"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(
                                if (alertsEnabled) accentCyan.copy(alpha = 0.18f) else ext.subtleSurface
                            )
                            .border(
                                1.dp,
                                if (alertsEnabled) accentCyan.copy(alpha = 0.55f) else ext.subtleBorder,
                                CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (alertsEnabled) Icons.Rounded.NotificationsActive else Icons.Rounded.NotificationsOff,
                            contentDescription = null,
                            tint = if (alertsEnabled) accentCyan else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = tr("Alertes Météo Locales (Arrière-plan)", "Local Weather Alerts (Background)"),
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (alertsEnabled) {
                                term(
                                    "Surveillance horaire active en arrière-plan",
                                    "Hourly background monitoring active",
                                    "Surveillance horaire active (WorkManager)",
                                    "Hourly monitoring active (WorkManager)"
                                )
                            } else {
                                tr(
                                    "Vigilance, pluie 1h, brouillard & soirée Astro/Aurores",
                                    "Warnings, 1h rain, fog & evening Astro/Aurora"
                                )
                            },
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                            color = if (alertsEnabled) accentCyan else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Switch(
                    checked = alertsEnabled,
                    onCheckedChange = null,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                        checkedTrackColor = accentCyan
                    )
                )
            }

            val showBlockedNotifBanner = permissionDeniedNote || (alertsEnabled && !systemNotifsAllowed)
            if (showBlockedNotifBanner) {
                Spacer(modifier = Modifier.height(8.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(accentAmber.copy(alpha = 0.14f))
                        .border(1.dp, accentAmber.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = tr(
                            "Notifications bloquées par Android. Activez-les dans les paramètres système de l'application pour recevoir les alertes.",
                            "Notifications are blocked by Android. Enable them in system app settings to receive alerts."
                        ),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                        color = accentAmber
                    )
                    Box(
                        modifier = Modifier
                            .heightIn(min = 44.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .semantics { role = Role.Button }
                            .clickable {
                                val intent = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                                    Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                                        putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName)
                                        if (context !is android.app.Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                } else {
                                    Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                        data = android.net.Uri.fromParts("package", context.packageName, null)
                                        if (context !is android.app.Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                }
                                fr.meteomeru.app.util.runSuspendQuietly { context.startActivity(intent) }
                            },
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Text(
                            text = tr("Ouvrir les paramètres de notifications →", "Open notification settings →"),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = accentCyan,
                            modifier = Modifier.padding(vertical = 2.dp)
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = alertsEnabled,
                enter = IosMotion.AccordionEnter,
                exit = IosMotion.AccordionExit
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    NotificationSubToggleRow(
                        title = tr("Vigilance Météo-France Orange / Rouge", "Official Orange / Red Weather Warnings"),
                        subtitle = tr("Alerte immédiate en cas de phénomène dangereux", "Immediate alert for severe weather hazards"),
                        checked = vigilanceEnabled,
                        testTag = "toggle_alert_vigilance",
                        onCheckedChange = {
                            WeatherNotificationPrefs.setVigilanceAlerts(context, it)
                        }
                    )
                    NotificationSubToggleRow(
                        title = tr("Pluie imminente dans l'heure", "Imminent Rain Next Hour"),
                        subtitle = tr(
                            "Prévient dès qu'une averse (≥ 0,15 mm/15 min ou ≥ 65 %) approche",
                            "Notifies when rain approaches (≥ 0.15 mm/15m or ≥ 65%)"
                        ),
                        checked = rainEnabled,
                        testTag = "toggle_alert_rain",
                        onCheckedChange = {
                            WeatherNotificationPrefs.setRainNextHourAlerts(context, it)
                        }
                    )
                    NotificationSubToggleRow(
                        title = term(
                            "Brouillard matinal",
                            "Morning Fog",
                            "Brouillard d'inversion matinal",
                            "Morning Inversion Fog"
                        ),
                        subtitle = term(
                            "Alerte matinale (05h–09h) si risque de brouillard ou fraîcheur en vallée",
                            "Morning alert (5–9 AM) for fog or valley cold risk",
                            "Alerte matinale (05h–09h) si risque d'inversion thermique ou brouillard",
                            "Morning alert (5–9 AM) for thermal inversion or fog risk"
                        ),
                        checked = inversionEnabled,
                        testTag = "toggle_alert_inversion",
                        onCheckedChange = {
                            WeatherNotificationPrefs.setMorningInversionAlerts(context, it)
                        }
                    )
                    NotificationSubToggleRow(
                        title = tr("Ciel clair / Fenêtre Aurore", "Clear Sky / Aurora Window"),
                        subtitle = term(
                            "Prévient en soirée si ciel dégagé sans Lune ou risque d'aurores",
                            "Evening alert on clear moonless skies or likely auroras",
                            "Prévient en soirée si ciel dégagé sans Lune ou activité aurore (Kp) favorable",
                            "Evening alert on clear moonless skies or favorable aurora (Kp) activity"
                        ),
                        checked = astroAuroraEnabled,
                        testTag = "toggle_alert_astro",
                        onCheckedChange = {
                            WeatherNotificationPrefs.setAstroAlertsEnabled(context, it)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun NotificationSubToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    val ext = LocalExtendedColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(ext.subtleSurface)
            .toggleable(
                value = checked,
                role = Role.Switch,
                onValueChange = onCheckedChange
            )
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = ext.accentCyan,
                checkedTrackColor = ext.accentCyan.copy(alpha = 0.32f)
            )
        )
    }
}

@Composable
internal fun SettingsChangelogSection(
    expandedVersion: String?,
    onToggleVersion: (String) -> Unit,
    showAllReleases: Boolean,
    onToggleShowAll: () -> Unit
) {
    val ext = LocalExtendedColors.current
    val accentCyan = ext.accentCyan
    val recentCount = 4
    val displayedReleases = if (showAllReleases) {
        AppVersionInfo.releaseHistory
    } else {
        AppVersionInfo.releaseHistory.take(recentCount)
    }

    displayedReleases.forEach { release ->
        ChangelogItem(
            release = release,
            isExpanded = expandedVersion == release.version,
            onToggle = { onToggleVersion(release.version) }
        )
        Spacer(modifier = Modifier.height(10.dp))
    }

    if (AppVersionInfo.releaseHistory.size > recentCount) {
        val seeMoreArrowRotationState = animateFloatAsState(
            targetValue = if (showAllReleases) 180f else 0f,
            animationSpec = IosMotion.SnappyFloatSpring,
            label = "see_more_releases_arrow"
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(ext.subtleSurface)
                .border(1.dp, accentCyan.copy(alpha = 0.25f), RoundedCornerShape(12.dp))
                .semantics { role = Role.Button }
                .clickable { onToggleShowAll() }
                .padding(vertical = 10.dp, horizontal = 14.dp)
                .testTag("changelog_toggle_see_more"),
            contentAlignment = Alignment.Center
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = accentCyan,
                    modifier = Modifier
                        .size(18.dp)
                        .graphicsLayer { rotationZ = seeMoreArrowRotationState.value }
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (showAllReleases) {
                        tr(
                            "Afficher uniquement les $recentCount dernières versions",
                            "Show only the latest $recentCount releases"
                        )
                    } else {
                        tr(
                            "Voir les archives (${AppVersionInfo.releaseHistory.size - recentCount} versions antérieures)",
                            "View archive (${AppVersionInfo.releaseHistory.size - recentCount} earlier releases)"
                        )
                    },
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    ),
                    color = accentCyan
                )
            }
        }
        Spacer(modifier = Modifier.height(14.dp))
    }
}

@Composable
private fun ChangelogItem(
    release: VersionRelease,
    isExpanded: Boolean,
    onToggle: () -> Unit
) {
    var showAllChanges by rememberSaveable { mutableStateOf(false) }
    val isCurrent = release.version == AppVersionInfo.currentVersionName
    val maxInitialChanges = if (isCurrent) 3 else 2
    val localizedChanges = release.localizedChanges()
    val displayedChanges = if (showAllChanges || localizedChanges.size <= maxInitialChanges) {
        localizedChanges
    } else {
        localizedChanges.take(maxInitialChanges)
    }

    val ext = LocalExtendedColors.current
    val expandStateDesc = if (isExpanded) {
        tr("Déplié", "Expanded")
    } else {
        tr("Replié", "Collapsed")
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(ext.subtleSurface)
            .border(
                1.dp,
                if (isCurrent) ext.accentCyan.copy(alpha = 0.35f) else ext.subtleBorder,
                RoundedCornerShape(14.dp)
            )
            .semantics {
                role = Role.Button
                stateDescription = expandStateDesc
            }
            .clickable { onToggle() }
            .padding(14.dp)
            .testTag("changelog_item_${release.version}")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(
                            if (isCurrent) ext.accentCyan.copy(alpha = 0.22f)
                            else ext.subtleSurface
                        )
                        .padding(horizontal = 7.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = if (isCurrent) tr("v${release.version} (Actuelle)", "v${release.version} (Current)") else "v${release.version}",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            color = if (isCurrent) ext.accentCyan else MaterialTheme.colorScheme.onSurface
                        )
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Column {
                    Text(
                        text = release.localizedTitle(),
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${release.localizedReleaseDate()} • Build ${release.buildNumber}",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            val itemArrowRotationState = animateFloatAsState(
                targetValue = if (isExpanded) 180f else 0f,
                animationSpec = IosMotion.SnappyFloatSpring,
                label = "changelog_item_arrow_${release.version}"
            )
            Icon(
                imageVector = Icons.Rounded.ExpandMore,
                contentDescription = null,
                tint = if (isCurrent) ext.accentCyan else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .size(20.dp)
                    .graphicsLayer { rotationZ = itemArrowRotationState.value }
            )
        }

        AnimatedVisibility(
            visible = isExpanded,
            enter = IosMotion.AccordionEnter,
            exit = IosMotion.AccordionExit
        ) {
            Column(
                modifier = Modifier.padding(top = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                displayedChanges.forEach { change ->
                    val (badge, badgeColor, cleanText) = parseChangelogEntry(change)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top
                    ) {
                        if (badge != null && badgeColor != null) {
                            Box(
                                modifier = Modifier
                                    .padding(top = 2.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(badgeColor.copy(alpha = 0.18f))
                                    .border(0.8.dp, badgeColor.copy(alpha = 0.4f), RoundedCornerShape(4.dp))
                                    .padding(horizontal = 5.dp, vertical = 1.dp)
                            ) {
                                Text(
                                    text = badge,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 9.sp,
                                        color = badgeColor.readableOnSurface(ext.isDark)
                                    )
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                        } else {
                            Text(
                                text = "•",
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                                color = ext.accentCyan,
                                modifier = Modifier.padding(top = 2.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                        Text(
                            text = cleanText,
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp, lineHeight = 16.5.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                if (localizedChanges.size > maxInitialChanges) {
                    val moreChangesArrowRotationState = animateFloatAsState(
                        targetValue = if (showAllChanges) 180f else 0f,
                        animationSpec = IosMotion.SnappyFloatSpring,
                        label = "more_changes_arrow_${release.version}"
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Box(
                        modifier = Modifier
                            .heightIn(min = 44.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .semantics { role = Role.Button }
                            .clickable { showAllChanges = !showAllChanges },
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(ext.subtleSurface)
                                .padding(vertical = 5.dp, horizontal = 8.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.ExpandMore,
                                    contentDescription = null,
                                    tint = ext.accentCyan,
                                    modifier = Modifier
                                        .size(14.dp)
                                        .graphicsLayer { rotationZ = moreChangesArrowRotationState.value }
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = if (showAllChanges) tr("Voir moins de détails", "Show fewer details") else tr("Voir plus (+${localizedChanges.size - maxInitialChanges} autres)", "Show more (+${localizedChanges.size - maxInitialChanges} more)"),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp,
                                        color = ext.accentCyan
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private val CHANGELOG_TAG_REGEX = Regex("^([^\\[\\n]{0,4})\\[([^\\]]+)]\\s*:?\\s*(.*)$")

private fun parseChangelogEntry(change: String): Triple<String?, Color?, String> {
    val match = CHANGELOG_TAG_REGEX.matchEntire(change.trim()) ?: return Triple(null, null, change)
    val prefix = match.groupValues[1].trim()
    val rawTag = match.groupValues[2].trim()
    val rest = match.groupValues[3].trim()
    val normalizedUpper = rawTag.uppercase()
    val (displayTag, color) = when (normalizedUpper) {
        "CRITIQUE", "CRITICAL" -> AppStrings.tr("CRITIQUE", "CRITICAL") to Color(0xFFEF4444)
        "MAJEUR", "MAJOR" -> AppStrings.tr("MAJEUR", "MAJOR") to Color(0xFFF59E0B)
        "PRÉCISION", "PRECISION", "ACCURACY" -> AppStrings.tr("PRÉCISION", "ACCURACY") to Color(0xFF06B6D4)
        "CORRECTION", "FIX" -> AppStrings.tr("CORRECTIF", "FIX") to Color(0xFF10B981)
        "ERGONOMIE", "UX" -> AppStrings.tr("ERGONOMIE", "UX") to Color(0xFF10B981)
        else -> {
            val badgeColor = when {
                prefix.startsWith("🔴") -> Color(0xFFEF4444)
                prefix.startsWith("🟠") || prefix.startsWith("⚡") -> Color(0xFFF59E0B)
                prefix.startsWith("🔵") -> Color(0xFF06B6D4)
                prefix.startsWith("🟣") -> Color(0xFFA855F7)
                else -> Color(0xFF10B981)
            }
            rawTag to badgeColor
        }
    }
    return Triple(displayTag, color, rest)
}

@Composable
internal fun PrivacyPolicyAlertDialog(onDismiss: () -> Unit) {
    val ext = LocalExtendedColors.current
    val context = LocalContext.current
    IosLiquidAlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = tr("Politique de Confidentialité", "Privacy Policy"),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                )
                val releaseDate = AppVersionInfo.releaseHistory.firstOrNull()?.localizedReleaseDate()
                    ?: tr("25 décembre 2026", "December 25, 2026")
                Text(
                    text = tr(
                        "Mise à jour : $releaseDate • v${AppVersionInfo.currentVersionName}",
                        "Updated: $releaseDate • v${AppVersionInfo.currentVersionName}"
                    ),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                PrivacySectionBlock(
                    title = tr("1. Zéro compte & localisation au premier plan", "1. Zero accounts & foreground-only location"),
                    body = tr(
                        "• Aucun compte utilisateur, aucun serveur personnel et aucun suivi comportemental.\n• L'accès GPS (facultatif, via Play Services / Geocoder) n'est utilisé qu'au premier plan sur l'onglet GPS — jamais en arrière-plan.\n• Vos coordonnées ne sont ni stockées sur nos serveurs ni revendues.",
                        "• No user account, no personal tracking server and no behavioral analytics.\n• GPS location access (optional, via Play Services / Geocoder) is only used in the foreground on the GPS tab — never in the background.\n• Your coordinates are never stored on our servers or sold."
                    ),
                    accentColor = ext.accentCyan
                )
                PrivacySectionBlock(
                    title = tr("2. Services météo & cartes publics (HTTPS)", "2. Public weather & map services (HTTPS)"),
                    body = tr(
                        "• Open-Meteo : prévisions AROME HD / ARPEGE (Météo-France), ECMWF IFS, qualité de l'air & pollens CAMS, archives ERA5 et recherche mondiale.\n• Météo-France (public.opendatasoft.com & feeds.meteoalarm.org) : vigilances départementales officielles.\n• RainViewer & Esri ArcGIS Online : radar pluie et fonds de carte publics (sans clé API).\n• EUMETSAT (view.eumetsat.int) & NASA GIBS (gibs.earthdata.nasa.gov) : couche satellite nuages infrarouge temps réel (sans clé API).\n• API Géo (geo.api.gouv.fr) : recherche et géocodage inverse arrondi (~110 m) des communes françaises.\n• NOAA SWPC : indice géomagnétique Kp & vent solaire.\n• World Atlas VIIRS (djlorenz.github.io) : tuiles statiques 5°×5° de pollution lumineuse (sans persistance des positions GPS).\n• GitHub Releases (api.github.com) : vérification manuelle des mises à jour de l'application (aucun suivi automatique).",
                        "• Open-Meteo: AROME HD / ARPEGE (Météo-France), ECMWF IFS forecasts, CAMS air quality & pollen, ERA5 archive and global city search.\n• Météo-France (public.opendatasoft.com & feeds.meteoalarm.org): official weather warnings.\n• RainViewer & Esri ArcGIS Online: live rain radar and public map tiles (no API key).\n• EUMETSAT (view.eumetsat.int) & NASA GIBS (gibs.earthdata.nasa.gov): live infrared satellite cloud layer (no API key).\n• API Géo (geo.api.gouv.fr): French municipality lookup and rounded (~110 m) reverse geocoding.\n• NOAA SWPC: geomagnetic Kp index & solar wind telemetry.\n• World Atlas VIIRS (djlorenz.github.io): static 5°×5° light pollution tiles (no GPS location persistence).\n• GitHub Releases (api.github.com): manual app update checks (zero background tracking)."
                    ),
                    accentColor = ext.accentCyan
                )
                PrivacySectionBlock(
                    title = term(
                        "3. Stockage local, Sauvegarde, Audio & Widget",
                        "3. Local storage, Backup, Audio & Widget",
                        "3. Stockage local, Auto Backup, Audio DSP & Widget",
                        "3. Local storage, Auto Backup, DSP Audio & Widget"
                    ),
                    body = tr(
                        "• Le cache hors-ligne (Room SQLite) et le cache pollution lumineuse restent exclusivement sur votre appareil et peuvent être effacés via « Vider le cache ».\n• Seules vos préférences non sensibles (favoris manuels non-GPS, unités, thème, modules) peuvent utiliser Android Auto Backup (désactivable dans Android) ; la base Room, les widgets, notifications et coordonnées GPS en sont exclus.\n• L'ambiance sonore météo est synthétisée à 100 % en local (aucun accès microphone).\n• Le widget Glance, les alertes locales WorkManager et le partage PNG (FileProvider) fonctionnent uniquement selon vos actions et réglages.",
                        "• Offline weather cache (Room SQLite) and light pollution cache remain strictly on your device and can be cleared via 'Clear Data Cache'.\n• Only non-sensitive settings (manual cities, units, theme, language, modules) may use Android Auto Backup; the Room database, widgets, notifications and GPS coordinates are excluded.\n• Weather soundscapes are 100% locally synthesized in real time (zero microphone access).\n• The Glance home widget, WorkManager alerts and PNG forecast sharing (FileProvider) operate strictly according to your actions and settings."
                    ),
                    accentColor = ext.accentCyan
                )
                PrivacySectionBlock(
                    title = tr("4. 100 % Sans Publicité, RGPD & Contact", "4. 100% Ad-Free, GDPR & Contact"),
                    body = tr(
                        "• Météo Méru est 100 % gratuite, sans publicité, sans SDK publicitaire tiers et sans collecte d'identifiant publicitaire (AD_ID).\n• Contact développeur : amineaboudrar48@gmail.com",
                        "• Meteo Meru is 100% free, ad-free, contains zero third-party ad SDKs and collects no advertising identifier (AD_ID).\n• Developer contact: amineaboudrar48@gmail.com"
                    ),
                    accentColor = ext.accentCyan
                )
            }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    fr.meteomeru.app.util.runSuspendQuietly {
                        context.startActivity(
                            Intent(
                                Intent.ACTION_VIEW,
                                "https://amine2772.github.io/Meteo/privacy-policy.html".toUri()
                            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }
            ) {
                Text(tr("Version en ligne", "Online version"), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(tr("Compris", "Got it"), color = ext.accentCyan, fontWeight = FontWeight.Bold)
            }
        },
        containerColor = ext.dialogBackground,
        shape = RoundedCornerShape(24.dp)
    )
}

@Composable
private fun PrivacySectionBlock(
    title: String,
    body: String,
    accentColor: Color
) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall.copy(
                fontWeight = FontWeight.Bold,
                fontSize = 12.5.sp,
                color = accentColor
            )
        )
        Text(
            text = body,
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp, lineHeight = 16.5.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
internal fun SettingsUpdateCheckerRow() {
    val context = LocalContext.current
    val ext = LocalExtendedColors.current
    val scope = rememberCoroutineScope()
    var isChecking by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<AppUpdateChecker.UpdateCheckResult?>(null) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(ext.subtleSurface)
            .border(1.dp, ext.subtleBorder, RoundedCornerShape(14.dp))
            .padding(14.dp)
            .testTag("settings_update_checker_row"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(ext.accentCyan.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.SystemUpdate,
                        contentDescription = null,
                        tint = ext.accentCyan,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = tr("Mises à jour (GitHub)", "App updates (GitHub)"),
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    val statusText = when (val r = result) {
                        null -> tr(
                            "Version actuelle : v${AppVersionInfo.currentVersionName} (Build ${AppVersionInfo.currentVersionCode})",
                            "Current version: v${AppVersionInfo.currentVersionName} (Build ${AppVersionInfo.currentVersionCode})"
                        )
                        is AppUpdateChecker.UpdateCheckResult.UpToDate -> tr(
                            "À jour (${r.latestTag})",
                            "Up to date (${r.latestTag})"
                        )
                        is AppUpdateChecker.UpdateCheckResult.UpdateAvailable -> tr(
                            "Version ${r.latestTag} disponible",
                            "Version ${r.latestTag} available"
                        )
                        AppUpdateChecker.UpdateCheckResult.Error -> tr(
                            "Vérification impossible",
                            "Could not check for updates"
                        )
                    }
                    val statusColor = when (result) {
                        is AppUpdateChecker.UpdateCheckResult.UpToDate -> Color(0xFF10B981).readableOnSurface(ext.isDark)
                        is AppUpdateChecker.UpdateCheckResult.UpdateAvailable -> ext.accentCyan
                        AppUpdateChecker.UpdateCheckResult.Error -> Color(0xFFF59E0B).readableOnSurface(ext.isDark)
                        null -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        color = statusColor
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))
            TextButton(
                onClick = {
                    if (!isChecking) {
                        isChecking = true
                        scope.launch {
                            try {
                                result = AppUpdateChecker.checkLatestRelease()
                            } finally {
                                isChecking = false
                            }
                        }
                    }
                },
                enabled = !isChecking,
                modifier = Modifier.testTag("settings_check_updates_button")
            ) {
                if (isChecking) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = ext.accentCyan
                    )
                } else {
                    Text(
                        text = tr("Vérifier", "Check"),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = ext.accentCyan
                    )
                }
            }
        }

        val available = result as? AppUpdateChecker.UpdateCheckResult.UpdateAvailable
        if (available != null) {
            Button(
                onClick = {
                    val targetUrl = (available.apkDownloadUrl ?: available.releaseUrl)
                        .takeIf { it.startsWith("https://") }
                        ?: AppUpdateChecker.DEFAULT_RELEASES_PAGE_URL
                    fr.meteomeru.app.util.runSuspendQuietly {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, targetUrl.toUri())
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = ext.accentCyan),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text(
                    text = tr("Télécharger ${available.latestTag}", "Download ${available.latestTag}"),
                    color = MaterialTheme.colorScheme.onPrimary,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
internal fun DevEasterEggAlertDialog(onDismiss: () -> Unit) {
    val ext = LocalExtendedColors.current
    IosLiquidAlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = tr("Mode Météorologue Secret 🚀", "Secret Meteorologist Mode 🚀"),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = ext.accentCyan
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = tr(
                        "Félicitations ! Vous avez percé le secret de Météo Méru 🌟",
                        "Congrats! You unlocked the secret of Meteo Meru 🌟"
                    ),
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = tr(
                        "• Localisation : Méru (Oise 60110)\n• Surnom : Capitale de la Nacre 🐚\n• Nuages recensés aujourd'hui : 42 ☁️\n• Taux de bugs éliminés : 100% 🎯\n• Scrolling : 100% fluide et optimisé 🚀",
                        "• Origin: Méru, France (Oise 60110)\n• Nickname: Mother-of-Pearl Capital 🐚\n• Clouds counted today: 42 ☁️\n• Bugs squashed: 100% 🎯\n• Scrolling: 120Hz silky smooth 🚀"
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = ext.accentCyan)
            ) {
                Text(text = tr("Super !", "Awesome!"), color = MaterialTheme.colorScheme.onPrimary, fontWeight = FontWeight.Bold)
            }
        },
        containerColor = ext.dialogBackground,
        shape = RoundedCornerShape(24.dp)
    )
}
