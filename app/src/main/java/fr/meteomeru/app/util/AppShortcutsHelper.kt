package fr.meteomeru.app.util

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Immutable
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import fr.meteomeru.app.MainActivity
import fr.meteomeru.app.R
import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.data.model.MeruWeatherReport
import fr.meteomeru.app.ui.util.WeatherFormatters
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Publishes up to 4 Android long-press launcher shortcuts off the UI thread:
 * Radar Pluie, Ciel Nocturne & Astro, and up to 2 saved favorite non-GPS cities with live temps.
 */
object AppShortcutsHelper {

    @OptIn(ExperimentalCoroutinesApi::class)
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

    @Volatile
    private var lastPublishedSignature: String? = null

    internal fun invalidatePublishedSignature() {
        lastPublishedSignature = null
    }

    @Immutable
    data class ShortcutSpec(
        val id: String,
        val shortLabel: String,
        val longLabel: String,
        val cityId: String? = null,
        val sectionKey: String? = null
    )

    internal fun buildShortcutSpecs(
        cities: List<CityLocation>,
        reports: Map<String, MeruWeatherReport>,
        units: WeatherUnits
    ): List<ShortcutSpec> {
        val specs = ArrayList<ShortcutSpec>(4)
        specs.add(
            ShortcutSpec(
                id = "shortcut_radar",
                shortLabel = AppStrings.tr("Radar Pluie", "Rain Radar"),
                longLabel = AppStrings.tr("Ouvrir le radar de précipitations", "Open live precipitation radar"),
                sectionKey = AppNavigationBus.SECTION_RADAR
            )
        )
        specs.add(
            ShortcutSpec(
                id = "shortcut_astro",
                shortLabel = AppStrings.tr("Ciel Nocturne", "Night Sky"),
                longLabel = AppStrings.tr("Conditions Astro, Voie lactée & Bortle", "Astro, Milky Way & Bortle conditions"),
                sectionKey = AppNavigationBus.SECTION_ASTRO
            )
        )
        cities.asSequence()
            .filter { !it.isGps }
            .take(2)
            .forEach { city ->
                val report = reports[city.id]
                val tempLabel = report?.let {
                    WeatherFormatters.formatTemperature(it.current.temperature, units.temperature)
                }
                val displayName = city.localizedDisplayName()
                val shortLabel = if (tempLabel != null) {
                    val suffix = " • $tempLabel"
                    "${displayName.take((24 - suffix.length).coerceAtLeast(4))}$suffix"
                } else {
                    displayName.take(24)
                }
                specs.add(
                    ShortcutSpec(
                        id = "shortcut_city_${city.id}",
                        shortLabel = shortLabel,
                        longLabel = if (tempLabel != null) {
                            "$displayName ($tempLabel)"
                        } else {
                            AppStrings.tr("Météo $displayName", "$displayName weather")
                        },
                        cityId = city.id
                    )
                )
            }
        return specs
    }

    fun syncShortcutsAsync(
        context: Context,
        cities: List<CityLocation>,
        reports: Map<String, MeruWeatherReport>,
        units: WeatherUnits
    ) {
        val appCtx = context.applicationContext ?: context
        val specs = buildShortcutSpecs(cities, reports, units)
        val activeAliasKey = DynamicWeatherIconManager.getInstalledLauncherAliasKey(appCtx)
        val sig = "$activeAliasKey|" + specs.joinToString("|") { "${it.id}:${it.shortLabel}:${it.longLabel}:${it.cityId}:${it.sectionKey}" }
        if (sig == lastPublishedSignature) return

        ioScope.launch {
            fr.meteomeru.app.util.runSuspendQuietly {
                val shortcuts = specs.map { spec ->
                    val intent = (appCtx.packageManager.getLaunchIntentForPackage(appCtx.packageName)?.apply {
                        if (action.isNullOrBlank()) action = Intent.ACTION_VIEW
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    } ?: Intent(appCtx, MainActivity::class.java).apply {
                        action = Intent.ACTION_VIEW
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    }).apply {
                        spec.cityId?.let { putExtra(AppNavigationBus.EXTRA_OPEN_CITY_ID, it) }
                        spec.sectionKey?.let { putExtra(AppNavigationBus.EXTRA_OPEN_SECTION, it) }
                    }
                    ShortcutInfoCompat.Builder(appCtx, spec.id)
                        .setShortLabel(spec.shortLabel)
                        .setLongLabel(spec.longLabel)
                        .setIcon(IconCompat.createWithResource(appCtx, R.mipmap.ic_launcher_round))
                        .setIntent(intent)
                        .build()
                }
                ShortcutManagerCompat.setDynamicShortcuts(appCtx, shortcuts)
                lastPublishedSignature = sig
            }
        }
    }
}
