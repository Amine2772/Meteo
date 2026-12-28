package fr.meteomeru.app.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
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
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.meteomeru.app.data.model.AppVersionInfo
import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.data.model.WeatherSource
import fr.meteomeru.app.ui.theme.LocalExtendedColors
import fr.meteomeru.app.ui.theme.readableOnSurface
import fr.meteomeru.app.ui.theme.term
import fr.meteomeru.app.ui.util.IosLiquidModal
import fr.meteomeru.app.ui.util.IosMotion
import fr.meteomeru.app.ui.util.LiquidGlassSegmentedBar
import fr.meteomeru.app.util.DashboardModulesConfig
import fr.meteomeru.app.util.WeatherPreferencesManager
import fr.meteomeru.app.util.tr
import java.util.Locale

private enum class SettingsTab(val labelFr: String, val labelEn: String) {
    DISPLAY("Affichage", "Display"),
    ALERTS_AUDIO("Alertes & Audio", "Alerts & Audio"),
    ABOUT("À propos", "About")
}

@Composable
fun SettingsDialog(
    onDismiss: () -> Unit,
    onClearCache: () -> Unit,
    effects3DEnabled: Boolean = true,
    onToggleEffects3D: (Boolean) -> Unit = {},
    currentWeatherCode: Int = 1,
    currentIsDay: Boolean = true,
    activeCity: CityLocation = CityLocation.MERU,
    selectedSource: WeatherSource = WeatherSource.AROME_HD,
    cities: List<CityLocation> = CityLocation.DEFAULT_PRESETS,
    onWidgetCitySelected: ((String?) -> Unit)? = null,
    onReplayOnboarding: (() -> Unit)? = null
) {
    val ext = LocalExtendedColors.current
    val accentCyan = ext.accentCyan
    val languageMode by WeatherPreferencesManager.languageFlow.collectAsStateWithLifecycle()
    val terminologyMode by WeatherPreferencesManager.terminologyModeFlow.collectAsStateWithLifecycle()
    val themeMode by WeatherPreferencesManager.themeModeFlow.collectAsStateWithLifecycle()
    val weatherUnits by WeatherPreferencesManager.unitsFlow.collectAsStateWithLifecycle()
    val modulesConfig by WeatherPreferencesManager.dashboardModulesFlow.collectAsStateWithLifecycle()

    var activeTab by rememberSaveable { mutableStateOf(SettingsTab.DISPLAY) }
    var showCacheConfirmation by remember { mutableStateOf(false) }
    var expandedVersion by rememberSaveable { mutableStateOf<String?>(AppVersionInfo.currentVersionName) }
    var showAllReleases by rememberSaveable { mutableStateOf(false) }
    var showPrivacyPolicyDialog by rememberSaveable { mutableStateOf(false) }
    var easterEggDevTaps by remember { mutableIntStateOf(0) }
    var showDevEasterEggDialog by remember { mutableStateOf(false) }

    IosLiquidModal(
        onDismissRequest = onDismiss,
        dismissOnBackPress = true,
        dismissOnClickOutside = true
    ) { requestDismiss ->
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .widthIn(max = 620.dp)
                .fillMaxHeight(0.88f)
                .systemBarsPadding()
                .displayCutoutPadding()
                .imePadding()
                .padding(vertical = 8.dp)
                .clip(RoundedCornerShape(24.dp))
                .border(1.dp, ext.cardBorder, RoundedCornerShape(24.dp))
                .testTag("settings_dialog"),
            shape = RoundedCornerShape(24.dp),
            color = ext.dialogSurface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 16.dp)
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
                                .background(accentCyan.copy(alpha = 0.2f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = null,
                                tint = accentCyan,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = tr("Paramètres", "Settings"),
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 18.sp
                                ),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = tr(
                                    "Météo Méru • v${AppVersionInfo.currentVersionName}",
                                    "Meteo Meru • v${AppVersionInfo.currentVersionName}"
                                ),
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    IconButton(
                        onClick = requestDismiss,
                        modifier = Modifier.testTag("close_settings_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = tr("Fermer", "Close"),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // 3-Tab Apple iOS 26 hold-and-drag Liquid Glass Segmented Control (Affichage / Alertes & Audio / À propos)
                val tabs = remember { SettingsTab.entries }
                LiquidGlassSegmentedBar(
                    items = tabs,
                    selectedIndex = activeTab.ordinal,
                    onSelect = { idx ->
                        tabs.getOrNull(idx)?.let { tab ->
                            if (activeTab != tab) activeTab = tab
                        }
                    },
                    cornerRadius = 14.dp,
                    innerCornerRadius = 11.dp,
                    trackPadding = 4.dp,
                    itemSpacing = 4.dp,
                    itemMinHeight = 36.dp,
                    accentColor = accentCyan,
                    itemTestTag = { _, tab -> "settings_tab_${tab.name.lowercase()}" }
                ) { _, tab, isHighlighted ->
                    AutoResizedText(
                        text = tr(tab.labelFr, tab.labelEn),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = if (isHighlighted) FontWeight.Bold else FontWeight.Medium,
                            fontSize = 11.5.sp
                        ),
                        minFontSize = 9.sp,
                        color = if (isHighlighted) accentCyan else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Scrollable Tab Body with iOS 26 directional horizontal slide + depth scale
                AnimatedContent(
                    targetState = activeTab,
                    transitionSpec = {
                        IosMotion.directionalTabTransition(
                            goingRight = targetState.ordinal >= initialState.ordinal,
                            animateSize = false
                        )
                    },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    label = "settings_tab_content"
                ) { tab ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        when (tab) {
                            SettingsTab.DISPLAY -> {
                                SettingsCategoryHeader(
                                    icon = Icons.Rounded.AutoAwesome,
                                    title = tr("Langue, Apparence & Unités", "Language, Appearance & Units")
                                )
                                SettingsLanguageCard(languageMode = languageMode)
                                SettingsTerminologyCard(terminologyMode = terminologyMode)
                                SettingsThemeCard(themeMode = themeMode)
                                SettingsUnitsCard(weatherUnits = weatherUnits)
                                Settings3DEffectsCard(
                                    effects3DEnabled = effects3DEnabled,
                                    onToggleEffects3D = onToggleEffects3D,
                                    onPreviewSceneSelected = requestDismiss
                                )
                                SettingsDynamicIconCard(
                                    currentWeatherCode = currentWeatherCode,
                                    currentIsDay = currentIsDay
                                )

                                Spacer(modifier = Modifier.height(4.dp))
                                SettingsCategoryHeader(
                                    icon = Icons.Rounded.Tune,
                                    title = tr("Cartes du Tableau de Bord", "Dashboard Cards")
                                )
                                SettingsDashboardModulesCard(config = modulesConfig)
                            }

                            SettingsTab.ALERTS_AUDIO -> {
                                SettingsCategoryHeader(
                                    icon = Icons.Rounded.NotificationsActive,
                                    title = tr("Alertes & Widget Écran d'Accueil", "Alerts & Home Screen Widget")
                                )
                                SettingsWidgetCityCard(
                                    cities = cities,
                                    onWidgetCitySelected = onWidgetCitySelected
                                )
                                SettingsAlertsNotificationCard()

                                Spacer(modifier = Modifier.height(4.dp))
                                SettingsCategoryHeader(
                                    icon = Icons.Rounded.AutoAwesome,
                                    title = term(
                                        "Ambiance Sonore",
                                        "Ambient Soundscape",
                                        "Ambiance Sonore DSP",
                                        "DSP Ambient Soundscape"
                                    )
                                )
                                SettingsSoundscapeCard()
                            }

                            SettingsTab.ABOUT -> {
                                // Compact Version & Ad-Free Hero Banner
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(18.dp))
                                        .background(ext.subtleSurface)
                                        .border(1.dp, accentCyan.copy(alpha = 0.35f), RoundedCornerShape(18.dp))
                                        .padding(14.dp)
                                ) {
                                    Column(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        AppBrandLogoBadge(
                                            weatherCode = currentWeatherCode,
                                            isDay = currentIsDay,
                                            badgeSize = 50.dp,
                                            iconSize = 32.dp,
                                            cornerRadius = 15.dp
                                        )
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Text(
                                            text = tr("Météo Méru", "Meteo Meru"),
                                            style = MaterialTheme.typography.titleMedium.copy(
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 19.sp
                                            ),
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(accentCyan.copy(alpha = 0.2f))
                                                .padding(horizontal = 12.dp, vertical = 4.dp)
                                        ) {
                                            Text(
                                                text = "Version ${AppVersionInfo.currentVersionName} (Build ${AppVersionInfo.currentVersionCode})",
                                                style = MaterialTheme.typography.labelMedium.copy(
                                                    fontWeight = FontWeight.Bold,
                                                    color = accentCyan
                                                )
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                imageVector = Icons.Rounded.CheckCircle,
                                                contentDescription = null,
                                                tint = Color(0xFF10B981).readableOnSurface(ext.isDark),
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(
                                                text = tr(
                                                    "100 % gratuit • Sans publicité • AROME HD & ECMWF",
                                                    "100% Free • Ad-Free • AROME HD & ECMWF"
                                                ),
                                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }

                                SettingsCategoryHeader(
                                    icon = Icons.Rounded.LocationCity,
                                    title = tr("Station & Cache Local", "Station & Local Cache")
                                )
                                StationAndCacheCard(
                                    activeCity = activeCity,
                                    selectedSource = selectedSource,
                                    showCacheConfirmation = showCacheConfirmation,
                                    onClearCache = {
                                        onClearCache()
                                        showCacheConfirmation = true
                                    }
                                )

                                if (onReplayOnboarding != null) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(ext.subtleSurface)
                                            .border(1.dp, ext.subtleBorder, RoundedCornerShape(14.dp))
                                            .clickable {
                                                requestDismiss()
                                                onReplayOnboarding()
                                            }
                                            .padding(12.dp)
                                            .testTag("replay_onboarding_button")
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.AutoAwesome,
                                                contentDescription = null,
                                                tint = accentCyan,
                                                modifier = Modifier.size(20.dp)
                                            )
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Column {
                                                Text(
                                                    text = tr("Revoir l'écran de bienvenue", "Replay Welcome Setup"),
                                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                                Text(
                                                    text = tr(
                                                        "Reconfigurer langue, unités et villes principales",
                                                        "Reconfigure language, units and starter cities"
                                                    ),
                                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }

                                // Lightweight GitHub Releases Update Checker
                                SettingsUpdateCheckerRow()

                                // Privacy Policy
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(ext.subtleSurface)
                                        .border(1.dp, ext.subtleBorder, RoundedCornerShape(14.dp))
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
                                            tint = accentCyan,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column {
                                            Text(
                                                text = tr("Politique de Confidentialité", "Privacy Policy"),
                                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = tr(
                                                    "Zéro compte, zéro pub & conformité RGPD / Google Play",
                                                    "Zero account, zero ads & GDPR / Google Play compliant"
                                                ),
                                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }

                                SettingsCategoryHeader(
                                    icon = Icons.Rounded.History,
                                    title = tr("Versions Récentes", "Recent Releases"),
                                    onClick = {
                                        easterEggDevTaps++
                                        if (easterEggDevTaps >= 5) {
                                            easterEggDevTaps = 0
                                            showDevEasterEggDialog = true
                                        }
                                    }
                                )
                                SettingsChangelogSection(
                                    expandedVersion = expandedVersion,
                                    onToggleVersion = { version ->
                                        expandedVersion = if (expandedVersion == version) null else version
                                    },
                                    showAllReleases = showAllReleases,
                                    onToggleShowAll = { showAllReleases = !showAllReleases }
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Button(
                    onClick = requestDismiss,
                    colors = ButtonDefaults.buttonColors(containerColor = accentCyan),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("dismiss_settings_button")
                ) {
                    Text(
                        text = tr("Fermer", "Close"),
                        color = MaterialTheme.colorScheme.onPrimary,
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
private fun SettingsDashboardModulesCard(
    config: DashboardModulesConfig
) {
    val context = LocalContext.current
    val ext = LocalExtendedColors.current
    val accentCyan = ext.accentCyan

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(ext.subtleSurface)
            .border(1.dp, ext.subtleBorder, RoundedCornerShape(16.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .testTag("settings_dashboard_modules_card"),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = tr(
                "Affichez uniquement les modules utiles au quotidien",
                "Show only the modules useful for your daily routine"
            ),
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 4.dp)
        )

        val isEssential = config == DashboardModulesConfig.ESSENTIAL
        val isAll = config == DashboardModulesConfig.ALL
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (isEssential) accentCyan.copy(alpha = 0.20f) else ext.pillBackground)
                    .border(
                        1.dp,
                        if (isEssential) accentCyan.copy(alpha = 0.72f) else ext.subtleBorder,
                        RoundedCornerShape(10.dp)
                    )
                    .semantics {
                        role = Role.Tab
                        selected = isEssential
                    }
                    .clickable {
                        WeatherPreferencesManager.updateDashboardModules(context) { DashboardModulesConfig.ESSENTIAL }
                    }
                    .padding(vertical = 8.dp)
                    .testTag("modules_preset_essential"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = tr("Essentiel", "Essential"),
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = if (isEssential) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 11.5.sp
                    ),
                    color = if (isEssential) accentCyan else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (isAll) accentCyan.copy(alpha = 0.20f) else ext.pillBackground)
                    .border(
                        1.dp,
                        if (isAll) accentCyan.copy(alpha = 0.72f) else ext.subtleBorder,
                        RoundedCornerShape(10.dp)
                    )
                    .semantics {
                        role = Role.Tab
                        selected = isAll
                    }
                    .clickable {
                        WeatherPreferencesManager.updateDashboardModules(context) { DashboardModulesConfig.ALL }
                    }
                    .padding(vertical = 8.dp)
                    .testTag("modules_preset_all"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = tr("Complet", "Full"),
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = if (isAll) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 11.5.sp
                    ),
                    color = if (isAll) accentCyan else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        ModuleToggleRow(
            title = tr("Pluie dans l'heure (15 min)", "Rain in Next Hour (15m)"),
            subtitle = tr("Bandeau contextuel si averse sous 2h", "Contextual banner if rain expected within 2h"),
            checked = config.showRainNextHour,
            accentColor = accentCyan,
            onCheckedChange = { checked ->
                WeatherPreferencesManager.updateDashboardModules(context) { it.copy(showRainNextHour = checked) }
            }
        )
        ModuleToggleRow(
            title = tr("Radar Pluie en Direct", "Live Rain Radar"),
            subtitle = tr("Carte RainViewer + ArcGIS interactive", "Interactive RainViewer + ArcGIS map"),
            checked = config.showRadar,
            accentColor = accentCyan,
            onCheckedChange = { checked ->
                WeatherPreferencesManager.updateDashboardModules(context) { it.copy(showRadar = checked) }
            }
        )
        ModuleToggleRow(
            title = term("Archives Climatiques", "Climate Archive", "Archives Climatiques ERA5", "ERA5 Climate Archive"),
            subtitle = tr("Normales 1991–2020 & records datés", "1991–2020 normals & dated extremes"),
            checked = config.showClimateArchive,
            accentColor = accentCyan,
            onCheckedChange = { checked ->
                WeatherPreferencesManager.updateDashboardModules(context) { it.copy(showClimateArchive = checked) }
            }
        )
        ModuleToggleRow(
            title = tr("Créneaux & Activités (12h)", "Time Slots & Activities (12h)"),
            subtitle = tr("Meilleur créneau course, vélo, linge, jardin & photo", "Best windows for running, cycling, laundry, garden & photo"),
            checked = config.showActivityPlanner,
            accentColor = accentCyan,
            onCheckedChange = { checked ->
                WeatherPreferencesManager.updateDashboardModules(context) { it.copy(showActivityPlanner = checked) }
            }
        )
        ModuleToggleRow(
            title = term("Froid & Brouillard de vallée", "Valley Cold & Fog", "Inversion Thermique", "Thermal Inversion"),
            subtitle = term(
                "Détection froid en vallée & brouillard",
                "Valley cold & fog detection",
                "Détection vallée / plateau & brouillard",
                "Valley / plateau thermal fog detection"
            ),
            checked = config.showThermalInversion,
            accentColor = accentCyan,
            onCheckedChange = { checked ->
                WeatherPreferencesManager.updateDashboardModules(context) { it.copy(showThermalInversion = checked) }
            }
        )
        ModuleToggleRow(
            title = term("Aération Maison & Sentiers Forêt", "Home Airing & Forest Trails", "Maison (VMC) & Sentiers Forêt", "Home Ventilation & Forest Trails"),
            subtitle = tr("Aération, fenêtres de toit & état des sols", "Air exchange, roof windows & ground/mud status"),
            checked = config.showHomeAndForest,
            accentColor = accentCyan,
            onCheckedChange = { checked ->
                WeatherPreferencesManager.updateDashboardModules(context) { it.copy(showHomeAndForest = checked) }
            }
        )
        ModuleToggleRow(
            title = term("Astronomie, Lune 3D & Aurores", "Astronomy, 3D Moon & Auroras", "Astronomie, Lune 3D & NOAA", "Astronomy, 3D Moon & NOAA"),
            subtitle = term("Éphéméride, nuit noire & aurores", "Ephemeris, dark sky & auroras", "Éphéméride, nuit noire, Bortle & aurores", "Ephemeris, dark sky, Bortle & aurora kp"),
            checked = config.showAstroSpace,
            accentColor = accentCyan,
            onCheckedChange = { checked ->
                WeatherPreferencesManager.updateDashboardModules(context) { it.copy(showAstroSpace = checked) }
            }
        )
        ModuleToggleRow(
            title = term("Allergies & Pollens", "Allergies & Pollen", "Allergies & Pollens CAMS", "Allergies & CAMS Pollen"),
            subtitle = term("Risque allergique et suivi des 6 pollens", "Allergy risk & 6-pollen tracking", "Indice RAEP et suivi des 6 taxons", "Allergy index & 6-taxon pollen tracking"),
            checked = config.showPollen,
            accentColor = accentCyan,
            onCheckedChange = { checked ->
                WeatherPreferencesManager.updateDashboardModules(context) { it.copy(showPollen = checked) }
            }
        )
    }
}

@Composable
private fun ModuleToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    accentColor: Color,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .toggleable(
                value = checked,
                role = Role.Switch,
                onValueChange = onCheckedChange
            )
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.5.sp
                ),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = accentColor,
                checkedTrackColor = accentColor.copy(alpha = 0.30f)
            )
        )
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
        val cityDisplayName = activeCity.localizedDisplayName()
        val stationTitle = if (activeCity.postalCode.isNotBlank()) {
            tr(
                "Station $cityDisplayName (${activeCity.postalCode})",
                "Station $cityDisplayName (${activeCity.postalCode})"
            )
        } else {
            tr("Station $cityDisplayName", "Station $cityDisplayName")
        }
        val latDir = if (activeCity.latitude >= 0) "N" else "S"
        val lonDir = if (activeCity.longitude >= 0) "E" else tr("O", "W")
        val coordsLabel = String.format(
            Locale.US,
            "%.4f°%s, %.4f°%s",
            kotlin.math.abs(activeCity.latitude),
            latDir,
            kotlin.math.abs(activeCity.longitude),
            lonDir
        )
        val stationSubtitle = listOf(activeCity.localizedDepartment(), activeCity.localizedRegion(), coordsLabel)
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
            title = tr("Modèle Actif", "Active Model"),
            subtitle = tr(
                "${selectedSource.localizedDisplayName()} (Maille ${selectedSource.localizedResolution()})",
                "${selectedSource.localizedDisplayName()} (Grid ${selectedSource.localizedResolution()})"
            )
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
                .heightIn(min = 44.dp)
                .clip(RoundedCornerShape(10.dp))
                .semantics { role = Role.Button }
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
                    tint = if (showCacheConfirmation) Color(0xFF10B981).readableOnSurface(ext.isDark) else ext.accentCyan,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column {
                    Text(
                        text = tr("Vider le cache des données", "Clear Data Cache"),
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (showCacheConfirmation) tr("Cache nettoyé avec succès !", "Cache cleared successfully!") else tr("Forcer une réactualisation immédiate", "Force an immediate refresh"),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        color = if (showCacheConfirmation) Color(0xFF10B981).readableOnSurface(ext.isDark) else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
