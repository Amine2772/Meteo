package fr.meteomeru.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.meteomeru.app.ui.util.LiquidGlassSegmentedBar
import fr.meteomeru.app.ui.theme.LocalExtendedColors
import fr.meteomeru.app.util.AppLanguage
import fr.meteomeru.app.util.AppThemeMode
import fr.meteomeru.app.util.PressureUnit
import fr.meteomeru.app.util.TemperatureUnit
import fr.meteomeru.app.util.WeatherPreferencesManager
import fr.meteomeru.app.util.WeatherTerminologyMode
import fr.meteomeru.app.util.WeatherUnits
import fr.meteomeru.app.util.WindSpeedUnit
import fr.meteomeru.app.util.tr

@Composable
internal fun SettingsCategoryHeader(
    icon: ImageVector,
    title: String,
    onClick: (() -> Unit)? = null
) {
    val ext = LocalExtendedColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (onClick != null) {
                    Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onClick() }
                } else Modifier
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(ext.accentCyan.copy(alpha = 0.15f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = ext.accentCyan,
                modifier = Modifier.size(15.dp)
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall.copy(
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp
            ),
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
internal fun SettingsInfoRow(
    icon: ImageVector,
    title: String,
    subtitle: String
) {
    val ext = LocalExtendedColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = ext.accentCyan,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
internal fun SettingsLanguageCard(languageMode: AppLanguage) {
    val context = LocalContext.current
    val ext = LocalExtendedColors.current
    val accentCyan = ext.accentCyan

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(ext.subtleSurface)
            .border(1.dp, ext.subtleBorder, RoundedCornerShape(16.dp))
            .padding(14.dp)
            .testTag("language_settings_card")
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column {
                Text(
                    text = tr("Langue de l'application", "App Language"),
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = tr(
                        "Suivez la langue du système ou forcez le français / anglais",
                        "Follow system language or force French / English"
                    ),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            LiquidGlassSegmentedBar(
                items = AppLanguage.entries,
                selectedIndex = AppLanguage.entries.indexOf(languageMode).coerceAtLeast(0),
                onSelect = { idx ->
                    AppLanguage.entries.getOrNull(idx)?.let { WeatherPreferencesManager.setAppLanguage(context, it) }
                },
                cornerRadius = 12.dp,
                innerCornerRadius = 9.dp,
                trackPadding = 3.dp,
                itemSpacing = 4.dp,
                itemMinHeight = 36.dp,
                accentColor = accentCyan,
                itemTestTag = { _, lang -> "language_mode_${lang.name}" }
            ) { _, lang, isHighlighted ->
                val label = when (lang) {
                    AppLanguage.SYSTEM -> tr("Auto", "Auto")
                    AppLanguage.FRENCH -> "Français"
                    AppLanguage.ENGLISH -> "English"
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = if (isHighlighted) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 12.sp
                    ),
                    color = if (isHighlighted) accentCyan else MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
internal fun SettingsTerminologyCard(terminologyMode: WeatherTerminologyMode) {
    val context = LocalContext.current
    val ext = LocalExtendedColors.current
    val accentCyan = ext.accentCyan

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(ext.subtleSurface)
            .border(1.dp, ext.subtleBorder, RoundedCornerShape(16.dp))
            .padding(14.dp)
            .testTag("terminology_settings_card")
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column {
                Text(
                    text = tr("Vocabulaire météo", "Weather Terminology"),
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = terminologyMode.localizedSubtitle(),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            LiquidGlassSegmentedBar(
                items = WeatherTerminologyMode.entries,
                selectedIndex = WeatherTerminologyMode.entries.indexOf(terminologyMode).coerceAtLeast(0),
                onSelect = { idx ->
                    WeatherTerminologyMode.entries.getOrNull(idx)?.let {
                        WeatherPreferencesManager.setTerminologyMode(context, it)
                    }
                },
                cornerRadius = 12.dp,
                innerCornerRadius = 9.dp,
                trackPadding = 3.dp,
                itemSpacing = 4.dp,
                itemMinHeight = 36.dp,
                accentColor = accentCyan,
                itemTestTag = { _, mode -> "terminology_mode_${mode.name.lowercase()}" }
            ) { _, mode, isHighlighted ->
                Text(
                    text = mode.localizedLabel(),
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = if (isHighlighted) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 12.sp
                    ),
                    color = if (isHighlighted) accentCyan else MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
internal fun SettingsThemeCard(themeMode: AppThemeMode) {
    val context = LocalContext.current
    val ext = LocalExtendedColors.current
    val accentCyan = ext.accentCyan

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(ext.subtleSurface)
            .border(1.dp, ext.subtleBorder, RoundedCornerShape(16.dp))
            .padding(14.dp)
            .testTag("theme_settings_card")
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column {
                Text(
                    text = tr("Thème de l'interface", "Interface Theme"),
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = tr(
                        "Sombre glassmorphique par défaut, Clair haute lisibilité ou Système",
                        "Glassmorphic dark by default, high-contrast light or System"
                    ),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            LiquidGlassSegmentedBar(
                items = AppThemeMode.entries,
                selectedIndex = AppThemeMode.entries.indexOf(themeMode).coerceAtLeast(0),
                onSelect = { idx ->
                    AppThemeMode.entries.getOrNull(idx)?.let { WeatherPreferencesManager.setThemeMode(context, it) }
                },
                cornerRadius = 12.dp,
                innerCornerRadius = 9.dp,
                trackPadding = 3.dp,
                itemSpacing = 4.dp,
                itemMinHeight = 36.dp,
                accentColor = accentCyan,
                itemTestTag = { _, mode -> "theme_mode_${mode.name}" }
            ) { _, mode, isHighlighted ->
                Text(
                    text = mode.localizedLabel(),
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = if (isHighlighted) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 12.sp
                    ),
                    color = if (isHighlighted) accentCyan else MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
internal fun SettingsUnitsCard(weatherUnits: WeatherUnits) {
    val context = LocalContext.current
    val ext = LocalExtendedColors.current

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(ext.subtleSurface)
            .border(1.dp, ext.subtleBorder, RoundedCornerShape(16.dp))
            .padding(14.dp)
            .testTag("units_settings_card")
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column {
                Text(
                    text = tr("Unités de mesure", "Measurement Units"),
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = tr(
                        "Appliquées instantanément sur toutes les cartes et graphiques",
                        "Applied instantly across all cards and charts"
                    ),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            SettingsUnitRow(
                label = tr("Température", "Temperature"),
                options = TEMP_UNIT_OPTIONS,
                selectedKey = weatherUnits.temperature.name,
                testTagPrefix = "unit_temp",
                onSelect = { key ->
                    WeatherPreferencesManager.setTemperatureUnit(context, TemperatureUnit.fromKey(key))
                }
            )

            SettingsUnitRow(
                label = tr("Vent & rafales", "Wind & gusts"),
                options = WIND_UNIT_OPTIONS,
                selectedKey = weatherUnits.windSpeed.name,
                testTagPrefix = "unit_wind",
                onSelect = { key ->
                    WeatherPreferencesManager.setWindSpeedUnit(context, WindSpeedUnit.fromKey(key))
                }
            )

            SettingsUnitRow(
                label = tr("Pression", "Pressure"),
                options = PRESSURE_UNIT_OPTIONS,
                selectedKey = weatherUnits.pressure.name,
                testTagPrefix = "unit_pressure",
                onSelect = { key ->
                    WeatherPreferencesManager.setPressureUnit(context, PressureUnit.fromKey(key))
                }
            )
        }
    }
}

private val TEMP_UNIT_OPTIONS = TemperatureUnit.entries.map { it.symbol to it.name }
private val WIND_UNIT_OPTIONS = WindSpeedUnit.entries.map { it.symbol to it.name }
private val PRESSURE_UNIT_OPTIONS = PressureUnit.entries.map { it.symbol to it.name }

@Composable
private fun SettingsUnitRow(
    label: String,
    options: List<Pair<String, String>>,
    selectedKey: String,
    testTagPrefix: String,
    onSelect: (String) -> Unit
) {
    val ext = LocalExtendedColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(0.9f)
        )
        val selectedIdx = options.indexOfFirst { it.second == selectedKey }.coerceAtLeast(0)
        LiquidGlassSegmentedBar(
            items = options,
            selectedIndex = selectedIdx,
            onSelect = { idx ->
                options.getOrNull(idx)?.let { onSelect(it.second) }
            },
            modifier = Modifier.weight(1.3f),
            cornerRadius = 10.dp,
            innerCornerRadius = 8.dp,
            trackPadding = 3.dp,
            itemSpacing = 3.dp,
            itemMinHeight = 32.dp,
            accentColor = ext.accentCyan,
            itemTestTag = { _, (_, key) -> "${testTagPrefix}_$key" }
        ) { _, (symbol, _), isHighlighted ->
            Text(
                text = symbol,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = if (isHighlighted) FontWeight.Bold else FontWeight.Medium,
                    fontSize = 11.5.sp
                ),
                color = if (isHighlighted) ext.accentCyan else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Settings3DEffectsCard(
    effects3DEnabled: Boolean,
    onToggleEffects3D: (Boolean) -> Unit,
    onPreviewSceneSelected: (() -> Unit)? = null
) {
    val ext = LocalExtendedColors.current
    val activePreview by WeatherScenePreviewController.activePreset.collectAsStateWithLifecycle()
    val isGlActive by WeatherGlEngineStatus.isOpenGlActive.collectAsStateWithLifecycle()
    val glError by WeatherGlEngineStatus.lastFailureReason.collectAsStateWithLifecycle()
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(ext.subtleSurface)
            .border(1.dp, ext.subtleBorder, RoundedCornerShape(16.dp))
            .padding(14.dp)
            .testTag("toggle_3d_effects_item")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .toggleable(
                        value = effects3DEnabled,
                        role = Role.Switch,
                        onValueChange = onToggleEffects3D
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ViewInAr,
                        contentDescription = null,
                        tint = ext.accentCyan,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = tr("Effets météo 2.5D / 3D", "2.5D / 3D Weather Effects"),
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = when {
                                !effects3DEnabled -> tr("Effets désactivés (mode statique)", "Effects disabled (static mode)")
                                isGlActive -> tr(
                                    "OpenGL ES 3.0 actif • Nuages 3D, pluie 3D, gouttes & éclairs",
                                    "OpenGL ES 3.0 active • 3D clouds, 3D rain, droplets & lightning"
                                )
                                glError != null -> tr("Fallback 2D ($glError)", "2D Fallback ($glError)")
                                else -> tr(
                                    "Nuages volumétriques 3D, pluie 3D, gouttes sur vitre & éclairs",
                                    "3D volumetric clouds, 3D rain, glass droplets & lightning"
                                )
                            },
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                            color = if (effects3DEnabled) ext.accentCyan else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Switch(
                    checked = effects3DEnabled,
                    onCheckedChange = null,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = ext.accentCyan,
                        checkedTrackColor = ext.accentCyan.copy(alpha = 0.35f)
                    )
                )
            }

            if (effects3DEnabled) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = tr("Aperçu scène 3D en direct", "Live 3D Scene Preview"),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(6.dp))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    WeatherScenePreviewPreset.entries.forEach { preset ->
                        val isSelected = activePreview == preset
                        val label = preset.localizedLabel()
                        Box(
                            modifier = Modifier
                                .heightIn(min = 44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (isSelected) ext.accentCyan.copy(alpha = if (ext.isDark) 0.24f else 0.16f)
                                    else ext.subtleSurface
                                )
                                .border(
                                    width = 1.dp,
                                    color = if (isSelected) ext.accentCyan else ext.subtleBorder,
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .semantics {
                                    role = Role.Button
                                    selected = isSelected
                                }
                                .clickable {
                                    WeatherScenePreviewController.select(preset)
                                    if (preset != WeatherScenePreviewPreset.LIVE) {
                                        onPreviewSceneSelected?.invoke()
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                                .testTag("preview_3d_${preset.name.lowercase()}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    fontSize = 11.5.sp
                                ),
                                color = if (isSelected) ext.accentCyan else MaterialTheme.colorScheme.onSurfaceVariant,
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
