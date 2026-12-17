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
                shortLabel = "Radar Pluie",
                longLabel = "Ouvrir le radar de précipitations",
                sectionKey = AppNavigationBus.SECTION_RADAR
            )
        )
        specs.add(
            ShortcutSpec(
                id = "shortcut_astro",
                shortLabel = "Ciel Nocturne",
                longLabel = "Conditions Astro, Voie lactée & Bortle",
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
                val shortLabel = if (tempLabel != null) "${city.name} • $tempLabel" else city.name
                specs.add(
                    ShortcutSpec(
                        id = "shortcut_city_${city.id}",
                        shortLabel = shortLabel.take(24),
                        longLabel = if (tempLabel != null) {
                            "${city.name} ($tempLabel)"
                        } else {
                            "Météo ${city.name}"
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
        val sig = specs.joinToString("|") { "${it.id}:${it.shortLabel}:${it.cityId}:${it.sectionKey}" }
        if (sig == lastPublishedSignature) return
        lastPublishedSignature = sig

        ioScope.launch {
            runCatching {
                val shortcuts = specs.map { spec ->
                    val intent = Intent(appCtx, MainActivity::class.java).apply {
                        action = Intent.ACTION_VIEW
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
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
            }
        }
    }
}
