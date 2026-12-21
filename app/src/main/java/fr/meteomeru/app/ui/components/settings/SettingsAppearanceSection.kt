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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.meteomeru.app.ui.theme.LocalExtendedColors
import fr.meteomeru.app.util.AppLanguage
import fr.meteomeru.app.util.AppThemeMode
import fr.meteomeru.app.util.PressureUnit
import fr.meteomeru.app.util.TemperatureUnit
import fr.meteomeru.app.util.WeatherPreferencesManager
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AppLanguage.entries.forEach { lang ->
                    val isSelected = languageMode == lang
                    val label = when (lang) {
                        AppLanguage.SYSTEM -> tr("Auto", "Auto")
                        AppLanguage.FRENCH -> "Français"
                        AppLanguage.ENGLISH -> "English"
                    }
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
                            .clickable { WeatherPreferencesManager.setAppLanguage(context, lang) }
                            .padding(vertical = 8.dp)
                            .testTag("language_mode_${lang.name}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 12.sp
                            ),
                            color = if (isSelected) accentCyan else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AppThemeMode.entries.forEach { mode ->
                    val isSelected = themeMode == mode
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
                            .clickable { WeatherPreferencesManager.setThemeMode(context, mode) }
                            .padding(vertical = 8.dp)
                            .testTag("theme_mode_${mode.name}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = mode.localizedLabel(),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 12.sp
                            ),
                            color = if (isSelected) accentCyan else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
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
        Row(
            modifier = Modifier.weight(1.3f),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            options.forEach { (symbol, key) ->
                val isSelected = selectedKey == key
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(
                            if (isSelected) ext.accentCyan.copy(alpha = 0.22f)
                            else ext.subtleSurface
                        )
                        .border(
                            1.dp,
                            if (isSelected) ext.accentCyan else ext.subtleBorder,
                            RoundedCornerShape(8.dp)
                        )
                        .clickable { onSelect(key) }
                        .padding(vertical = 6.dp)
                        .testTag("${testTagPrefix}_$key"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = symbol,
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

@Composable
internal fun Settings3DEffectsCard(
    effects3DEnabled: Boolean,
    onToggleEffects3D: (Boolean) -> Unit
) {
    val ext = LocalExtendedColors.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(ext.subtleSurface)
            .border(1.dp, ext.subtleBorder, RoundedCornerShape(16.dp))
            .padding(14.dp)
            .testTag("toggle_3d_effects_item")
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
                        text = if (effects3DEnabled) {
                            tr(
                                "Pluie, gouttes d'eau sur vitre, éclairs & rayons solaires actifs",
                                "Rain, glass droplets, lightning & sunbeams active"
                            )
                        } else {
                            tr("Effets désactivés (mode statique)", "Effects disabled (static mode)")
                        },
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        color = if (effects3DEnabled) ext.accentCyan else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Switch(
                checked = effects3DEnabled,
                onCheckedChange = onToggleEffects3D,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = ext.accentCyan,
                    checkedTrackColor = ext.accentCyan.copy(alpha = 0.35f)
                )
            )
        }
    }
}
