package fr.meteomeru.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.WbTwilight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.meteomeru.app.data.api.NoaaSpaceWeatherService
import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.data.model.SpaceWeatherInfo
import fr.meteomeru.app.data.repository.WeatherReportAssembler
import fr.meteomeru.app.ui.theme.LocalExtendedColors
import fr.meteomeru.app.ui.theme.WeatherAmber
import fr.meteomeru.app.ui.theme.isExpertTerminology
import fr.meteomeru.app.ui.theme.readableOnSurface
import fr.meteomeru.app.ui.theme.term
import fr.meteomeru.app.util.AppStrings
import fr.meteomeru.app.util.tr
import java.util.Calendar
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Module 3 (Astro & Ciel Nocturne Avancé) :
 * 1. Frise réelle de la nuit (Soleil < -18°, position réelle de la Lune Jean Meeus & nuages horaires)
 * 2. Indice Géomagnétique (Kp) & Vent Solaire (NOAA SWPC) + Seuil d'aurores adapté à la latitude exacte
 * 3. Crépuscules astronomiques (civil, nautique, heure dorée) & Essaims d'étoiles filantes actifs (calendrier IMO)
 */
@Composable
fun DeepSkyAndSpaceWeatherPanel(
    nightReport: CompleteNightSkyReport,
    spaceWeather: SpaceWeatherInfo,
    city: CityLocation,
    modifier: Modifier = Modifier
) {
    val ext = LocalExtendedColors.current
    val isExpert = isExpertTerminology()
    val timeline = nightReport.timeline
    val showMoonGlareBand = timeline.hasAstronomicalNight && nightReport.moonInfo.illuminationPercent > 12
    val nightTimelineDesc = if (timeline.hasAstronomicalNight) {
        tr(
            "Frise de la nuit du coucher ${timeline.sunsetLabel} au lever ${timeline.sunriseLabel}, nuit astronomique ${timeline.astroDuskLabel} à ${timeline.astroDawnLabel}, ${timeline.trueDarkWindowLabel}",
            "Night timeline from sunset ${timeline.sunsetLabel} to sunrise ${timeline.sunriseLabel}, astronomical night ${timeline.astroDuskLabel} to ${timeline.astroDawnLabel}, ${timeline.trueDarkWindowLabel}"
        )
    } else {
        tr(
            "Frise de la nuit du coucher ${timeline.sunsetLabel} au lever ${timeline.sunriseLabel}, crépuscule persistant, ${timeline.trueDarkWindowLabel}",
            "Night timeline from sunset ${timeline.sunsetLabel} to sunrise ${timeline.sunriseLabel}, persistent twilight, ${timeline.trueDarkWindowLabel}"
        )
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // =====================================================================
        // 1. FRISE RÉELLE DE LA NUIT (CRÉPUSCULES -18°, LUNE MEEUS & NUAGES HORAIRES)
        // =====================================================================
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(ext.subtleSurface)
                .border(1.dp, ext.cardBorder, RoundedCornerShape(14.dp))
                .padding(12.dp)
                .testTag("true_dark_sky_timeline"),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                AutoResizedText(
                    text = tr("Frise de la nuit (Lune & Nuages)", "Night Timeline (Moon & Clouds)"),
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.5.sp
                    ),
                    minFontSize = 10.sp,
                    color = ext.textPrimary,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(6.dp))
                AutoResizedText(
                    text = timeline.trueDarkWindowLabel,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp
                    ),
                    minFontSize = 10.sp,
                    color = ext.accentCyan,
                    maxLines = 1,
                    softWrap = false
                )
            }

            // Dual-Track Visual Night Bar (Upper: Astronomical dark / twilight / real Moon; Lower: Hourly clouds)
            Spacer(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(26.dp)
                    .semantics { contentDescription = nightTimelineDesc }
                    .clip(RoundedCornerShape(7.dp))
                    .border(1.dp, ext.cardBorder, RoundedCornerShape(7.dp))
                    .drawWithCache {
                        val w = size.width
                        val h = size.height
                        val upperH = h * 0.62f
                        val gapH = 1.5.dp.toPx()
                        val lowerTop = upperH + gapH
                        val lowerH = (h - lowerTop).coerceAtLeast(3f)
                        val barCorner = CornerRadius(7.dp.toPx(), 7.dp.toPx())
                        val eveWidth = w * timeline.eveningTwilightEndFraction
                        val mornStartX = w * timeline.morningTwilightStartFraction
                        val moonIntervals = timeline.moonLitIntervals
                        val slices = timeline.slices

                        onDrawBehind {
                            // Full container dark background
                            drawRoundRect(
                                color = if (timeline.hasAstronomicalNight) Color(0xFF02040A) else Color(0xFF1E3A8A),
                                size = Size(w, h),
                                cornerRadius = barCorner
                            )

                            // Upper track: Real Meeus Moon-up intervals (when Moon illumination > 12%)
                            if (showMoonGlareBand) {
                                for ((mStartFrac, mEndFrac) in moonIntervals) {
                                    val mX = w * mStartFrac
                                    val mW = (w * (mEndFrac - mStartFrac)).coerceAtLeast(0f)
                                    if (mW > 0.5f) {
                                        drawRect(
                                            color = Color(0xFFFDE047).copy(alpha = 0.80f),
                                            topLeft = Offset(mX, 0f),
                                            size = Size(mW, upperH)
                                        )
                                    }
                                }
                            }

                            // Upper track: Evening & Morning astronomical twilight (> -18°)
                            drawRect(
                                color = Color(0xFF1D4ED8),
                                topLeft = Offset(0f, 0f),
                                size = Size(eveWidth, upperH)
                            )
                            drawRect(
                                color = Color(0xFF1D4ED8),
                                topLeft = Offset(mornStartX, 0f),
                                size = Size((w - mornStartX).coerceAtLeast(0f), upperH)
                            )

                            // Thin separator between astronomical sky track and hourly cloud track
                            drawRect(
                                color = Color(0xFF0F172A),
                                topLeft = Offset(0f, upperH),
                                size = Size(w, gapH)
                            )

                            // Lower track: Real hourly cloud opacity slices across tonight
                            for (slice in slices) {
                                val sx = w * slice.startFraction
                                val sw = (w * (slice.endFraction - slice.startFraction)).coerceAtLeast(1f)
                                val cloudColor = when (slice.cloudCoverPct) {
                                    null -> Color(0xFF334155).copy(alpha = 0.30f)
                                    in 0..20 -> Color(0xFF10B981).copy(alpha = 0.78f)
                                    in 21..50 -> Color(0xFF94A3B8).copy(alpha = 0.75f)
                                    else -> Color(0xFFE2E8F0).copy(alpha = 0.90f)
                                }
                                drawRect(
                                    color = cloudColor,
                                    topLeft = Offset(sx, lowerTop),
                                    size = Size(sw, lowerH)
                                )
                                if (sx > 1f) {
                                    drawLine(
                                        color = Color(0xFF02040A).copy(alpha = 0.55f),
                                        start = Offset(sx, lowerTop),
                                        end = Offset(sx, h),
                                        strokeWidth = 1f
                                    )
                                }
                            }
                        }
                    }
            )

            // Time markers under timeline bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AutoResizedText(
                    text = tr("Coucher ", "Sunset ") + timeline.sunsetLabel,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    minFontSize = 10.sp,
                    color = ext.textSecondary,
                    maxLines = 1,
                    softWrap = false
                )
                AutoResizedText(
                    text = if (timeline.hasAstronomicalNight) {
                        tr(
                            "Nuit astro ${timeline.astroDuskLabel} – ${timeline.astroDawnLabel}",
                            "Astro night ${timeline.astroDuskLabel} – ${timeline.astroDawnLabel}"
                        )
                    } else {
                        tr("Crépuscule persistant (> -18°)", "Persistent twilight (> -18°)")
                    },
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.Medium),
                    minFontSize = 10.sp,
                    color = ext.textPrimary,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.weight(1f)
                )
                AutoResizedText(
                    text = tr("Lever ", "Sunrise ") + timeline.sunriseLabel,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    minFontSize = 10.sp,
                    color = ext.textSecondary,
                    maxLines = 1,
                    softWrap = false
                )
            }

            // Compact 2-row legend (zero wrapping/clipping on narrow screens)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TimelineLegendDot(color = Color(0xFF1D4ED8), label = tr("Crépuscule", "Twilight"))
                    TimelineLegendDot(color = Color(0xFFFDE047), label = tr("Lune levée", "Moon up"))
                    TimelineLegendDot(color = Color(0xFF02040A), label = tr("Nuit noire", "Dark night"), hasBorder = true)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TimelineLegendDot(color = Color(0xFF10B981), label = tr("Ciel clair", "Clear sky"))
                    TimelineLegendDot(color = Color(0xFF94A3B8), label = tr("Passages", "Scattered"))
                    TimelineLegendDot(color = Color(0xFFE2E8F0), label = tr("Couvert", "Overcast"), hasBorder = true)
                }
            }
        }

        // =====================================================================
        // 2. INDICE GÉOMAGNÉTIQUE (Kp) & VENT SOLAIRE (NOAA SWPC — SEUIL PAR LATITUDE)
        // =====================================================================
        // Unified Aurora criteria shared with NightSkyAstronomyEngine (single source of truth)
        val photoThreshold = NoaaSpaceWeatherService.requiredKpForPhotoHorizonAurora(city.latitude, city.longitude)
        val probableThreshold = NoaaSpaceWeatherService.requiredKpForProbableAurora(city.latitude, city.longitude)
        val isAuroraProbableHere = nightReport.isAuroraProbable
        val isAuroraPhotoHere = nightReport.isAuroraPhoto
        val horizonDir = if (city.latitude >= 0.0) tr("Nord", "North") else tr("Sud", "South")
        val latDisplay = "${abs(city.latitude).roundToInt()}°${if (city.latitude >= 0.0) "N" else "S"}"

        val kpColor = when {
            !spaceWeather.isLiveData -> ext.textSecondary
            isAuroraProbableHere -> Color(0xFFEC4899)
            spaceWeather.kpIndex >= 5.0 -> Color(0xFFF97316)
            spaceWeather.kpIndex >= 4.0 -> ext.accentAmber
            else -> Color(0xFF10B981)
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(ext.subtleSurface)
                .border(
                    width = 1.dp,
                    color = if (isAuroraProbableHere || isAuroraPhotoHere) Color(0xFFEC4899).copy(alpha = 0.55f) else ext.cardBorder,
                    shape = RoundedCornerShape(14.dp)
                )
                .padding(12.dp)
                .testTag("noaa_kp_space_weather_box"),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Public,
                        contentDescription = term(
                            "Activité solaire",
                            "Solar activity",
                            "Activité solaire NOAA",
                            "NOAA solar activity"
                        ),
                        tint = kpColor.readableOnSurface(ext.isDark),
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    val kpFormatted = String.format(AppStrings.locale, "%.1f", spaceWeather.kpIndex)
                    Text(
                        text = if (spaceWeather.isLiveData) {
                            term(
                                "Aurores : intensité $kpFormatted / 9",
                                "Aurora: intensity $kpFormatted / 9",
                                "Aurores & NOAA : Kp $kpFormatted / 9",
                                "Aurora & NOAA: Kp $kpFormatted / 9"
                            )
                        } else {
                            term(
                                "Aurores : hors-ligne",
                                "Aurora: offline",
                                "Aurores & NOAA : Hors-ligne",
                                "Aurora & NOAA: Offline"
                            )
                        },
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.5.sp
                        ),
                        color = ext.textPrimary
                    )
                }

                if (spaceWeather.isLiveData && spaceWeather.solarWindSpeedKms > 0) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(kpColor.copy(alpha = 0.16f))
                            .padding(horizontal = 7.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = tr("Vent ", "Wind ") + "${spaceWeather.solarWindSpeedKms} km/s",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp
                            ),
                            color = kpColor.readableOnSurface(ext.isDark)
                        )
                    }
                }
            }

            if (spaceWeather.isLiveData) {
                // 9-step Kp scale bar (1 to 9)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val activeStep = spaceWeather.kpIndex.roundToInt().coerceIn(0, 9)
                    for (step in 1..9) {
                        val stepColor = when {
                            step >= 7 -> Color(0xFFEF4444)
                            step >= 5 -> Color(0xFFEC4899)
                            step == 4 -> WeatherAmber
                            else -> Color(0xFF10B981)
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(5.dp)
                                .clip(CircleShape)
                                .background(
                                    if (step <= activeStep) stepColor else ext.divider
                                )
                        )
                    }
                }
            }

            val bortleClass = nightReport.bortle.bortleClass
            val bortleLabel = term(
                "ciel niveau $bortleClass/9",
                "sky level $bortleClass/9",
                "Bortle $bortleClass",
                "Bortle $bortleClass"
            )
            val bortleNote = if (bortleClass in 1..9) " ($bortleLabel)" else ""
            val geomagLabel = spaceWeather.localizedGeomagStatus()
            val auroraText = when {
                !spaceWeather.isLiveData -> term(
                    "Données d'aurores momentanément indisponibles (aucune valeur simulée). Reconnectez-vous pour l'indice en direct.",
                    "Aurora data temporarily unavailable (no simulated values). Reconnect for live index.",
                    "Données NOAA SWPC momentanément inaccessibles (aucune valeur simulée). Reconnectez-vous pour l'indice Kp en direct.",
                    "NOAA SWPC data temporarily unreachable (no simulated values). Reconnect for live Kp index."
                )
                probableThreshold == null -> tr(
                    "Activité : $geomagLabel • Latitude $latDisplay trop basse pour voir des aurores (hors tempête historique).",
                    "Activity: $geomagLabel • Latitude $latDisplay is too low for aurora visibility (outside historic storms)."
                )
                isAuroraProbableHere -> tr(
                    "Alerte aurore à $latDisplay : activité forte ($geomagLabel) ! Regardez vers l'horizon $horizonDir sous ciel dégagé$bortleNote.",
                    "Aurora alert at $latDisplay: strong activity ($geomagLabel)! Look toward the $horizonDir horizon under clear skies$bortleNote."
                )
                isAuroraPhotoHere -> tr(
                    "Activité élevée ($geomagLabel) : faible aurore potentiellement visible en photo pose longue vers le $horizonDir ($latDisplay).",
                    "Elevated activity ($geomagLabel): faint aurora may be visible in long-exposure photos toward $horizonDir ($latDisplay)."
                )
                else -> {
                    fun fmtKp(v: Double): String = if (v % 1.0 == 0.0) {
                        String.format(AppStrings.locale, "%.0f", v)
                    } else {
                        String.format(AppStrings.locale, "%.1f", v)
                    }
                    val pStr = fmtKp(probableThreshold)
                    val phStr = fmtKp(photoThreshold ?: probableThreshold)
                    val kpMaxStr = String.format(AppStrings.locale, "%.1f", spaceWeather.kpMax24h)
                    val thresholdDetail = if (photoThreshold != null && photoThreshold < probableThreshold) {
                        term(
                            "À $latDisplay, il faut une intensité ≥ $pStr/9 à l'œil nu (ou ≥ $phStr/9 en photo au $horizonDir).",
                            "At $latDisplay, intensity ≥ $pStr/9 is needed naked-eye (or ≥ $phStr/9 on camera toward $horizonDir).",
                            "À $latDisplay, il faut Kp ≥ $pStr à l'œil nu (ou Kp ≥ $phStr en photo au $horizonDir).",
                            "At $latDisplay, Kp ≥ $pStr is needed naked-eye (or Kp ≥ $phStr on camera toward $horizonDir)."
                        )
                    } else {
                        term(
                            "À $latDisplay, il faut une intensité ≥ $pStr/9 vers l'horizon $horizonDir.",
                            "At $latDisplay, intensity ≥ $pStr/9 is needed toward the $horizonDir horizon.",
                            "À $latDisplay, il faut Kp ≥ $pStr vers l'horizon $horizonDir.",
                            "At $latDisplay, Kp ≥ $pStr is needed toward the $horizonDir horizon."
                        )
                    }
                    term(
                        "Activité solaire : $geomagLabel (max 24h : $kpMaxStr/9) • $thresholdDetail",
                        "Solar activity: $geomagLabel (24h max: $kpMaxStr/9) • $thresholdDetail",
                        "Activité géomagnétique : $geomagLabel (max 24h : Kp $kpMaxStr) • $thresholdDetail",
                        "Geomagnetic activity: $geomagLabel (24h max: Kp $kpMaxStr) • $thresholdDetail"
                    )
                }
            }
            Text(
                text = auroraText,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    fontWeight = if (isAuroraProbableHere || isAuroraPhotoHere) FontWeight.Bold else FontWeight.Normal
                ),
                color = (if (isAuroraProbableHere || isAuroraPhotoHere) Color(0xFFEC4899) else ext.textSecondary).readableOnSurface(ext.isDark)
            )
        }

        // =====================================================================
        // 3. CRÉPUSCULES SOLAIRES (EXACT) & ÉTOILES FILANTES (CALENDRIER IMO)
        // =====================================================================
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(ext.subtleSurface)
                .border(1.dp, ext.cardBorder, RoundedCornerShape(14.dp))
                .padding(12.dp)
                .testTag("iss_meteor_radar_box"),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(ext.accentCyan.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WbTwilight,
                        contentDescription = tr("Crépuscules solaires", "Solar twilights"),
                        tint = ext.accentCyan,
                        modifier = Modifier.size(15.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tr("Crépuscules & Heure dorée", "Twilights & Golden Hour"),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                        color = ext.textSecondary
                    )
                    Text(
                        text = nightReport.twilightSummary,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.5.sp,
                            lineHeight = 15.sp
                        ),
                        color = ext.textPrimary
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(ext.accentAmber.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = tr("Étoiles filantes", "Meteor showers"),
                        tint = ext.accentAmber,
                        modifier = Modifier.size(15.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = term(
                            "Étoiles filantes",
                            "Meteor Showers",
                            "Étoiles filantes (Calendrier IMO)",
                            "Meteor Showers (IMO Calendar)"
                        ),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                        color = ext.textSecondary
                    )
                    val simpleRatePrefix = tr("env. ", "about ")
                    val displayMeteorSummary = if (isExpert) {
                        nightReport.meteorShowerSummary
                    } else {
                        nightReport.meteorShowerSummary.replace(ZHR_REGEX) { match ->
                            "$simpleRatePrefix${match.groupValues[1]}"
                        }
                    }
                    Text(
                        text = displayMeteorSummary,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.5.sp,
                            lineHeight = 15.sp
                        ),
                        color = ext.accentAmber
                    )
                }
            }
        }
    }
}

@Composable
private fun TimelineLegendDot(
    color: Color,
    label: String,
    hasBorder: Boolean = false
) {
    val ext = LocalExtendedColors.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
                .then(
                    if (hasBorder) Modifier.border(1.dp, ext.textTertiary, CircleShape)
                    else Modifier
                )
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
            color = ext.textSecondary
        )
    }
}

private val ZHR_REGEX = Regex("""ZHR\s*~?\s*([\d–-]+/h)""")

private data class MeteorShowerSpec(
    val label: String,
    val radiantDecDeg: Double,
    val peakScore: Int
)

/**
 * Official International Meteor Organization (IMO) annual visual meteor shower active date windows.
 * Never fabricates activity outside official IMO date bounds and explicitly states peak date & peak ZHR.
 */
internal fun computeActiveMeteorShower(
    timezoneId: String = "Europe/Paris",
    monthOverride: Int? = null,
    dayOverride: Int? = null,
    latitude: Double = 49.2372
): String {
    val tz = WeatherReportAssembler.resolveCityTimeZone(
        CityLocation(id = "astro", name = "", latitude = latitude, longitude = 0.0),
        timezoneId
    )
    val cal = Calendar.getInstance(tz)
    val month = monthOverride ?: (cal.get(Calendar.MONTH) + 1) // 1..12
    val day = dayOverride ?: cal.get(Calendar.DAY_OF_MONTH)

    val active = mutableListOf<MeteorShowerSpec>()
    fun isRadiantReachable(decDeg: Double): Boolean = (90.0 - abs(latitude - decDeg)) >= 12.0

    if ((month == 12 && day >= 28) || (month == 1 && day <= 12)) {
        active += MeteorShowerSpec(
            AppStrings.tr(
                "Quadrantides (actif 28 déc.–12 janv. • pic 3–4 janv., ZHR ~80–120/h)",
                "Quadrantids (active Dec 28–Jan 12 • peak Jan 3–4, ZHR ~80–120/h)"
            ),
            49.0,
            if (month == 1 && day in 2..5) 10 else 6
        )
    }
    if (month == 4 && day in 16..25) {
        active += MeteorShowerSpec(
            AppStrings.tr(
                "Lyrides (actif 16–25 avr. • pic 22 avr., ZHR ~18/h)",
                "Lyrids (active Apr 16–25 • peak Apr 22, ZHR ~18/h)"
            ),
            34.0,
            if (day in 21..23) 9 else 5
        )
    }
    if ((month == 4 && day >= 19) || (month == 5 && day <= 28)) {
        active += MeteorShowerSpec(
            AppStrings.tr(
                "Êta Aquarides (actif 19 avr.–28 mai • pic 5–6 mai, ZHR ~40–50/h à l'aube)",
                "Eta Aquariids (active Apr 19–May 28 • peak May 5–6, ZHR ~40–50/h at dawn)"
            ),
            -1.0,
            if (month == 5 && day in 4..8) 9 else 5
        )
    }
    if ((month == 7 && day >= 17) || (month == 8 && day <= 24)) {
        active += MeteorShowerSpec(
            AppStrings.tr(
                "Perséides (actif 17 juil.–24 août • pic 12–13 août, ZHR ~100/h)",
                "Perseids (active Jul 17–Aug 24 • peak Aug 12–13, ZHR ~100/h)"
            ),
            58.0,
            if (month == 8 && day in 10..15) 10 else 6
        )
    }
    if ((month == 7 && day >= 12) || (month == 8 && day <= 23)) {
        active += MeteorShowerSpec(
            AppStrings.tr(
                "Delta Aquarides Sud (actif 12 juil.–23 août • pic 29–30 juil., ZHR ~25/h)",
                "Southern Delta Aquariids (active Jul 12–Aug 23 • peak Jul 29–30, ZHR ~25/h)"
            ),
            -16.0,
            if (month == 7 && day in 28..31) 11 else 4
        )
    }
    if (month == 10 && day in 6..10) {
        active += MeteorShowerSpec(
            AppStrings.tr(
                "Draconides (actif 6–10 oct. • pic 8–9 oct., ZHR ~10/h)",
                "Draconids (active Oct 6–10 • peak Oct 8–9, ZHR ~10/h)"
            ),
            54.0,
            7
        )
    }
    if ((month == 10 && day >= 2) || (month == 11 && day <= 7)) {
        active += MeteorShowerSpec(
            AppStrings.tr(
                "Orionides (actif 2 oct.–7 nov. • pic 21–22 oct., ZHR ~20/h)",
                "Orionids (active Oct 2–Nov 7 • peak Oct 21–22, ZHR ~20/h)"
            ),
            16.0,
            if (month == 10 && day in 20..23) 9 else 5
        )
    }
    if (month == 11 && day in 6..30) {
        active += MeteorShowerSpec(
            AppStrings.tr(
                "Léonides (actif 6–30 nov. • pic 17–18 nov., ZHR ~15/h)",
                "Leonids (active Nov 6–30 • peak Nov 17–18, ZHR ~15/h)"
            ),
            22.0,
            if (day in 16..19) 9 else 5
        )
    }
    if (month == 12 && day in 4..17) {
        active += MeteorShowerSpec(
            AppStrings.tr(
                "Géminides (actif 4–17 déc. • pic 13–14 déc., ZHR ~120–150/h)",
                "Geminids (active Dec 4–17 • peak Dec 13–14, ZHR ~120–150/h)"
            ),
            33.0,
            if (day in 12..15) 10 else 6
        )
    }
    if (month == 12 && day in 17..26) {
        active += MeteorShowerSpec(
            AppStrings.tr(
                "Ursides (actif 17–26 déc. • pic 22–23 déc., ZHR ~10/h)",
                "Ursids (active Dec 17–26 • peak Dec 22–23, ZHR ~10/h)"
            ),
            76.0,
            if (day in 21..23) 8 else 4
        )
    }

    val reachable = active.filter { isRadiantReachable(it.radiantDecDeg) }.sortedByDescending { it.peakScore }
    return when {
        reachable.isEmpty() -> AppStrings.tr(
            "Aucun essaim majeur actif • Météores sporadiques (~5 à 10/h sous ciel noir)",
            "No major shower active • Sporadic meteors (~5–10/h under dark skies)"
        )
        reachable.size == 1 -> reachable.first().label
        else -> "${reachable[0].label} + ${reachable[1].label.substringBefore("(").trim()}"
    }
}
