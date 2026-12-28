package fr.meteomeru.app.ui.components

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import androidx.core.graphics.createBitmap
import androidx.core.net.toUri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stars
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.meteomeru.app.data.api.LightPollutionAtlasService
import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.ui.theme.LocalExtendedColors
import fr.meteomeru.app.ui.theme.isExpertTerminology
import fr.meteomeru.app.ui.theme.readableOnSurface
import fr.meteomeru.app.util.AppStrings
import fr.meteomeru.app.util.tr
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

private val RADIUS_OPTIONS_KM = intArrayOf(15, 30, 50)
private val RING_DASH_EFFECT = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
private val ROUTE_DASH_EFFECT = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f)

/**
 * Interactive local VIIRS satellite light-pollution map centered on ANY city (within 65°S–75°N):
 * renders real NOAA/Lorenz artificial sky brightness around the city, points directly toward
 * the closest significantly darker observation spot, supports tap-to-probe anywhere on the grid,
 * and launches navigation coordinates to the selected spot.
 */
@Composable
internal fun AstroSpotMapCard(
    city: CityLocation,
    refreshKey: String,
    modifier: Modifier = Modifier
) {
    if (city.id.startsWith("egg_")) return

    val context = LocalContext.current
    val appContext = context.applicationContext
    val ext = LocalExtendedColors.current
    val haptic = LocalHapticFeedback.current
    val isExpert = isExpertTerminology()

    var radiusKm by rememberSaveable(city.id) { mutableIntStateOf(30) }
    var retryCounter by remember(city.id) { mutableIntStateOf(0) }
    var localMap by remember(city.id, city.latitude, city.longitude, radiusKm) {
        mutableStateOf<LightPollutionAtlasService.LocalLightPollutionMap?>(null)
    }
    var isLoading by remember(city.id, city.latitude, city.longitude, radiusKm) {
        mutableStateOf(true)
    }
    var tappedSpot by remember(city.id, city.latitude, city.longitude, radiusKm) {
        mutableStateOf<LightPollutionAtlasService.DarkSkySpot?>(null)
    }

    val isWithinCoverage = city.latitude.isFinite() &&
        city.longitude.isFinite() &&
        city.latitude in -65.0..75.0

    LaunchedEffect(city.id, city.latitude, city.longitude, radiusKm, refreshKey, retryCounter) {
        if (!isWithinCoverage) {
            isLoading = false
            localMap = null
            return@LaunchedEffect
        }
        if (localMap == null) isLoading = true
        val resolved = LightPollutionAtlasService.resolveLocalMap(
            context = appContext,
            latitude = city.latitude,
            longitude = city.longitude,
            radiusKm = radiusKm.toDouble(),
            forceRetry = retryCounter > 0,
            noStore = city.isGps
        )
        if (resolved != null) {
            localMap = resolved
        }
        isLoading = false
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(ext.subtleSurface)
            .border(1.dp, ext.cardBorder, RoundedCornerShape(14.dp))
            .padding(12.dp)
            .testTag("astro_spot_map_card"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Header + Radius Pills (15 / 30 / 50 km)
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
                    imageVector = Icons.Rounded.Explore,
                    contentDescription = null,
                    tint = ext.accentCyan,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Column(modifier = Modifier.weight(1f)) {
                    AutoResizedText(
                        text = if (isExpert) {
                            tr("Carte « Spot Astro » (VIIRS)", "Astro Spot Map (VIIRS)")
                        } else {
                            tr("Carte « Spot Astro » • Pollution lumineuse", "Astro Spot Map • Light pollution")
                        },
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.5.sp
                        ),
                        minFontSize = 9.5.sp,
                        color = ext.textPrimary,
                        maxLines = 1,
                        softWrap = false
                    )
                    Text(
                        text = localMap?.let {
                            tr("Atlas satellite ${it.atlasYear} • Rayon $radiusKm km", "Satellite atlas ${it.atlasYear} • Radius $radiusKm km")
                        } ?: tr("Pollution lumineuse autour de ${city.localizedDisplayName()}", "Light pollution around ${city.localizedDisplayName()}"),
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                        color = ext.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Spacer(modifier = Modifier.width(6.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                RADIUS_OPTIONS_KM.forEach { optionKm ->
                    val isSelectedRadius = radiusKm == optionKm
                    Box(
                        modifier = Modifier
                            .heightIn(min = 44.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .semantics {
                                role = Role.Tab
                                selected = isSelectedRadius
                            }
                            .clickable {
                                if (!isSelectedRadius) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    radiusKm = optionKm
                                    tappedSpot = null
                                }
                            }
                            .testTag("astro_map_radius_$optionKm"),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    if (isSelectedRadius) ext.accentCyan.copy(alpha = 0.22f)
                                    else ext.pillBackground
                                )
                                .border(
                                    width = 1.dp,
                                    color = if (isSelectedRadius) ext.accentCyan.copy(alpha = 0.55f) else ext.cardBorder,
                                    shape = RoundedCornerShape(8.dp)
                                )
                                .padding(horizontal = 9.dp, vertical = 7.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "${optionKm}km",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = if (isSelectedRadius) FontWeight.Bold else FontWeight.Medium,
                                    fontSize = 10.sp
                                ),
                                color = if (isSelectedRadius) ext.accentCyan else ext.textSecondary,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }

        when {
            !isWithinCoverage -> {
                Text(
                    text = if (isExpert) {
                        tr(
                            "L'atlas satellite VIIRS couvre les latitudes 65°S à 75°N (zone polaire hors grille pour ${city.localizedDisplayName()}).",
                            "The VIIRS satellite atlas covers latitudes 65°S to 75°N (polar zone out of grid for ${city.localizedDisplayName()})."
                        )
                    } else {
                        tr(
                            "La carte de pollution lumineuse couvre les latitudes 65°S à 75°N (zone polaire hors grille pour ${city.localizedDisplayName()}).",
                            "The light pollution map covers latitudes 65°S to 75°N (polar zone out of grid for ${city.localizedDisplayName()})."
                        )
                    },
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp, lineHeight = 15.sp),
                    color = ext.textSecondary
                )
            }

            localMap == null && isLoading -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(175.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF070E1F))
                        .border(1.dp, ext.cardBorder, RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            strokeWidth = 2.2.dp,
                            color = ext.accentCyan
                        )
                        Text(
                            text = if (isExpert) {
                                tr("Chargement de la carte VIIRS ($radiusKm km)…", "Loading VIIRS map ($radiusKm km)…")
                            } else {
                                tr("Chargement de la pollution lumineuse ($radiusKm km)…", "Loading light pollution map ($radiusKm km)…")
                            },
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                            color = Color(0xFFCBD5E1)
                        )
                    }
                }
            }

            localMap == null -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(110.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (ext.isDark) Color(0xFF091224) else ext.cardBackground)
                        .border(1.dp, ext.cardBorder, RoundedCornerShape(12.dp))
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            isLoading = true
                            retryCounter++
                        }
                        .padding(12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = if (isExpert) {
                                tr("Réessayer le chargement VIIRS", "Retry loading VIIRS")
                            } else {
                                tr("Réessayer le chargement de la carte", "Retry loading map")
                            },
                            tint = ext.accentCyan,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = tr(
                                "Carte Spot Astro indisponible hors ligne • Toucher pour réessayer",
                                "Astro Spot map unavailable offline • Tap to retry"
                            ),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 10.5.sp
                            ),
                            color = ext.textPrimary
                        )
                    }
                }
            }

            else -> {
                val map = localMap!!
                val activeSpot = tappedSpot ?: map.bestSpot
                val heatmapImage = remember(map) { buildViirsHeatmapBitmap(map)?.asImageBitmap() }
                val candidateSpots = remember(map) { findTopDarkSpotCandidates(map, maxCount = 3) }
                val arrowPath = remember { Path() }

                // Isotropic 1:1 square Heatmap with drawWithCache (hoisted Strokes & geometry, zero per-frame allocs)
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .widthIn(max = 276.dp)
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .border(1.dp, ext.cardBorder, RoundedCornerShape(12.dp))
                            .testTag("astro_spot_map_canvas")
                    ) {
                        val mapSemanticsDesc = if (isExpert) {
                            tr(
                                "Carte de pollution lumineuse VIIRS autour de ${city.localizedDisplayName()}, rayon $radiusKm km",
                                "VIIRS light pollution map around ${city.localizedDisplayName()}, radius $radiusKm km"
                            )
                        } else {
                            tr(
                                "Carte de pollution lumineuse autour de ${city.localizedDisplayName()}, rayon $radiusKm km",
                                "Light pollution map around ${city.localizedDisplayName()}, radius $radiusKm km"
                            )
                        }
                        val mapSemanticsState = activeSpot?.let { spot ->
                            val dir = spot.localizedCompassDirection()
                            val distKm = String.format(AppStrings.locale, "%.1f km", spot.distanceKm)
                            val sqm = String.format(AppStrings.locale, "%.2f", spot.sqm)
                            if (tappedSpot != null) {
                                if (isExpert) {
                                    tr(
                                        "Point sondé $dir à $distKm, Bortle ${spot.bortleClass}, SQM $sqm",
                                        "Sampled point $dir at $distKm, Bortle ${spot.bortleClass}, SQM $sqm"
                                    )
                                } else {
                                    tr(
                                        "Point sondé $dir à $distKm, qualité du ciel ${spot.bortleClass}/9, noirceur du ciel $sqm",
                                        "Sampled point $dir at $distKm, sky quality ${spot.bortleClass}/9, sky darkness $sqm"
                                    )
                                }
                            } else {
                                if (isExpert) {
                                    tr(
                                        "Meilleur spot $dir à $distKm, Bortle ${spot.bortleClass}, SQM $sqm",
                                        "Best spot $dir at $distKm, Bortle ${spot.bortleClass}, SQM $sqm"
                                    )
                                } else {
                                    tr(
                                        "Meilleur spot $dir à $distKm, qualité du ciel ${spot.bortleClass}/9, noirceur du ciel $sqm",
                                        "Best spot $dir at $distKm, sky quality ${spot.bortleClass}/9, sky darkness $sqm"
                                    )
                                }
                            }
                        } ?: if (isExpert) {
                            tr("Bortle ${map.centerSample.bortleClass} au centre", "Bortle ${map.centerSample.bortleClass} at center")
                        } else {
                            tr(
                                "Qualité du ciel ${map.centerSample.bortleClass}/9 au centre",
                                "Sky quality ${map.centerSample.bortleClass}/9 at center"
                            )
                        }
                        val mapActions = buildList {
                            candidateSpots.forEachIndexed { idx, spot ->
                                val dir = spot.localizedCompassDirection()
                                val distStr = String.format(AppStrings.locale, "%.1f km", spot.distanceKm)
                                val label = if (isExpert) {
                                    tr(
                                        "Sélectionner le spot ${idx + 1} ($dir, $distStr, Bortle ${spot.bortleClass})",
                                        "Select spot ${idx + 1} ($dir, $distStr, Bortle ${spot.bortleClass})"
                                    )
                                } else {
                                    tr(
                                        "Sélectionner le spot ${idx + 1} ($dir, $distStr, qualité du ciel ${spot.bortleClass}/9)",
                                        "Select spot ${idx + 1} ($dir, $distStr, sky quality ${spot.bortleClass}/9)"
                                    )
                                }
                                add(
                                    CustomAccessibilityAction(label) {
                                        tappedSpot = spot
                                        true
                                    }
                                )
                            }
                            if (tappedSpot != null) {
                                add(
                                    CustomAccessibilityAction(tr("Réinitialiser au meilleur spot", "Reset to best spot")) {
                                        tappedSpot = null
                                        true
                                    }
                                )
                            }
                        }
                        Spacer(
                            modifier = Modifier
                                .fillMaxSize()
                                .semantics {
                                    contentDescription = mapSemanticsDesc
                                    stateDescription = mapSemanticsState
                                    if (mapActions.isNotEmpty()) {
                                        customActions = mapActions
                                    }
                                }
                                .pointerInput(map, candidateSpots) {
                                    detectTapGestures { offset ->
                                        if (size.width <= 0 || size.height <= 0) return@detectTapGestures
                                        val nx = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                                        val ny = (offset.y / size.height.toFloat()).coerceIn(0f, 1f)
                                        // Snap to a nearby dark spot candidate marker when tapped close to it
                                        val snapped = candidateSpots.minByOrNull { spot ->
                                            hypot(spot.normX - nx, spot.normY - ny)
                                        }?.takeIf { spot ->
                                            hypot(spot.normX - nx, spot.normY - ny) <= 0.085f
                                        }
                                        val probed = snapped ?: LightPollutionAtlasService.sampleGridPoint(map, nx, ny)
                                        if (probed != null) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            tappedSpot = probed
                                        }
                                    }
                                }
                                .drawWithCache {
                                    val w = size.width
                                    val h = size.height
                                    val dstSize = IntSize(w.roundToInt(), h.roundToInt())
                                    val cx = w * 0.5f
                                    val cy = h * 0.5f
                                    val centerOffset = Offset(cx, cy)
                                    val side = minOf(w, h)
                                    val halfRing = side * 0.25f
                                    val outerRing = side * 0.495f
                                    val crosshairStrokeW = 1.dp.toPx()
                                    val routeStrokeW = 2.dp.toPx()
                                    val ringStroke = Stroke(width = 1.dp.toPx(), pathEffect = RING_DASH_EFFECT)
                                    val arrowLen = 9.dp.toPx()
                                    val arrowHalfW = 4.2.dp.toPx()
                                    val markerOuterR = 14.dp.toPx()
                                    val markerWhiteR = 6.5.dp.toPx()
                                    val markerCoreR = 4.5.dp.toPx()
                                    val cityWhiteR = 6.dp.toPx()
                                    val cityCoreR = 4.dp.toPx()
                                    val candidateHaloR = 8.dp.toPx()
                                    val candidateDotR = 3.8.dp.toPx()
                                    val candidateRingStroke = Stroke(width = 1.2.dp.toPx())

                                    onDrawBehind {
                                        if (w < 1f || h < 1f) return@onDrawBehind
                                        if (heatmapImage != null) {
                                            drawImage(
                                                image = heatmapImage,
                                                dstOffset = IntOffset.Zero,
                                                dstSize = dstSize,
                                                filterQuality = FilterQuality.Medium
                                            )
                                        } else {
                                            drawRect(color = Color(0xFF091224))
                                        }

                                        // Subtle dark contrast scrim for crisp overlays
                                        drawRect(color = Color(0x26040914))

                                        // Crosshair N-S / E-W axes
                                        drawLine(
                                            color = Color.White.copy(alpha = 0.16f),
                                            start = Offset(cx, 0f),
                                            end = Offset(cx, h),
                                            strokeWidth = crosshairStrokeW
                                        )
                                        drawLine(
                                            color = Color.White.copy(alpha = 0.16f),
                                            start = Offset(0f, cy),
                                            end = Offset(w, cy),
                                            strokeWidth = crosshairStrokeW
                                        )

                                        // Concentric range rings at exact R/2 and R bounds (hoisted Stroke)
                                        drawCircle(
                                            color = Color.White.copy(alpha = 0.28f),
                                            radius = halfRing,
                                            center = centerOffset,
                                            style = ringStroke
                                        )
                                        drawCircle(
                                            color = Color.White.copy(alpha = 0.28f),
                                            radius = outerRing,
                                            center = centerOffset,
                                            style = ringStroke
                                        )

                                        // Secondary tappable dark-spot candidate pins
                                        for (cand in candidateSpots) {
                                            val isSelected = activeSpot != null &&
                                                hypot(cand.normX - activeSpot.normX, cand.normY - activeSpot.normY) < 0.02f
                                            if (isSelected) continue
                                            val dx = (cand.normX * w).coerceIn(10f, w - 10f)
                                            val dy = (cand.normY * h).coerceIn(10f, h - 10f)
                                            val pos = Offset(dx, dy)
                                            drawCircle(
                                                color = Color(0xFF10B981).copy(alpha = 0.22f),
                                                radius = candidateHaloR,
                                                center = pos
                                            )
                                            drawCircle(
                                                color = Color.White.copy(alpha = 0.85f),
                                                radius = candidateDotR,
                                                center = pos,
                                                style = candidateRingStroke
                                            )
                                            drawCircle(
                                                color = Color(0xFF10B981),
                                                radius = candidateDotR * 0.72f,
                                                center = pos
                                            )
                                        }

                                        // Active trajectory with bearing arrowhead + spot marker
                                        if (activeSpot != null) {
                                            val sx = (activeSpot.normX * w).coerceIn(8f, w - 8f)
                                            val sy = (activeSpot.normY * h).coerceIn(8f, h - 8f)
                                            val spotCenter = Offset(sx, sy)
                                            val isProbed = tappedSpot != null
                                            val markerColor = if (isProbed) Color(0xFF38BDF8) else Color(0xFF10B981)
                                            drawLine(
                                                color = markerColor.copy(alpha = 0.90f),
                                                start = centerOffset,
                                                end = spotCenter,
                                                strokeWidth = routeStrokeW,
                                                cap = StrokeCap.Round,
                                                pathEffect = ROUTE_DASH_EFFECT
                                            )

                                            // Bearing arrowhead just before the target marker
                                            val segDx = sx - cx
                                            val segDy = sy - cy
                                            val segDist = hypot(segDx, segDy)
                                            if (segDist > markerOuterR * 1.4f) {
                                                val angle = atan2(segDy, segDx)
                                                val tipX = sx - cos(angle) * (markerWhiteR + 2f)
                                                val tipY = sy - sin(angle) * (markerWhiteR + 2f)
                                                val baseX = tipX - cos(angle) * arrowLen
                                                val baseY = tipY - sin(angle) * arrowLen
                                                val perpX = -sin(angle) * arrowHalfW
                                                val perpY = cos(angle) * arrowHalfW
                                                arrowPath.rewind()
                                                arrowPath.moveTo(tipX, tipY)
                                                arrowPath.lineTo(baseX + perpX, baseY + perpY)
                                                arrowPath.lineTo(baseX - perpX, baseY - perpY)
                                                arrowPath.close()
                                                drawPath(path = arrowPath, color = markerColor)
                                            }

                                            drawCircle(
                                                color = markerColor.copy(alpha = 0.28f),
                                                radius = markerOuterR,
                                                center = spotCenter
                                            )
                                            drawCircle(
                                                color = Color.White,
                                                radius = markerWhiteR,
                                                center = spotCenter
                                            )
                                            drawCircle(
                                                color = markerColor,
                                                radius = markerCoreR,
                                                center = spotCenter
                                            )
                                        }

                                        // Center city marker
                                        drawCircle(
                                            color = Color.White,
                                            radius = cityWhiteR,
                                            center = centerOffset
                                        )
                                        drawCircle(
                                            color = Color(0xFF0284C7),
                                            radius = cityCoreR,
                                            center = centerOffset
                                        )
                                    }
                                }
                        )

                    // Cardinal labels (N / S / E / O)
                    CardinalBadge(text = "N", modifier = Modifier.align(Alignment.TopCenter).padding(top = 6.dp))
                    CardinalBadge(text = "S", modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp))
                    CardinalBadge(text = tr("O", "W"), modifier = Modifier.align(Alignment.CenterStart).padding(start = 6.dp))
                    CardinalBadge(text = "E", modifier = Modifier.align(Alignment.CenterEnd).padding(end = 6.dp))

                    // Top-left scale pill
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp)
                            .clip(RoundedCornerShape(7.dp))
                            .background(Color(0xBA091426))
                            .border(0.8.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(7.dp))
                            .padding(horizontal = 7.dp, vertical = 3.dp)
                    ) {
                        val halfRadiusStr = if (radiusKm % 2 == 0) {
                            "${radiusKm / 2}"
                        } else {
                            String.format(AppStrings.locale, "%.1f", radiusKm / 2.0)
                        }
                        Text(
                            text = "$halfRadiusStr / $radiusKm km",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 9.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = Color.White
                        )
                    }

                    // Top-right tap hint or Reset probe button
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .then(
                                if (tappedSpot != null) {
                                    Modifier
                                        .sizeIn(minWidth = 44.dp, minHeight = 44.dp)
                                        .padding(4.dp)
                                        .clip(RoundedCornerShape(9.dp))
                                        .semantics { role = Role.Button }
                                        .clickable {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            tappedSpot = null
                                        }
                                } else {
                                    Modifier.padding(8.dp)
                                }
                            ),
                        contentAlignment = Alignment.TopEnd
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(7.dp))
                                .background(Color(0xBA091426))
                                .border(
                                    0.8.dp,
                                    if (tappedSpot != null) Color(0xFF38BDF8).copy(alpha = 0.60f)
                                    else Color.White.copy(alpha = 0.18f),
                                    RoundedCornerShape(7.dp)
                                )
                                .padding(horizontal = 7.dp, vertical = 3.dp)
                        ) {
                            Text(
                                text = if (tappedSpot != null) tr("Réinitialiser", "Reset") else tr("Toucher pour sonder", "Tap to sample"),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = if (tappedSpot != null) Color(0xFF7DD3FC) else Color(0xFFE2E8F0)
                            )
                        }
                    }
                }
                }

                // Actionable Recommendation / Probed Spot Banner
                val centerBortle = map.centerSample.bortleClass
                if (activeSpot != null) {
                    val isProbed = tappedSpot != null
                    val spotAccent = if (isProbed) ext.accentCyan else Color(0xFF10B981)
                    val spotAccentReadable = spotAccent.readableOnSurface(ext.isDark)
                    val distStr = if (activeSpot.distanceKm < 1.0) {
                        "${(activeSpot.distanceKm * 1000).roundToInt()} m"
                    } else {
                        String.format(AppStrings.locale, "%.1f km", activeSpot.distanceKm)
                    }
                    val sqmStr = String.format(AppStrings.locale, "%.2f", activeSpot.sqm)
                    val deltaSqm = activeSpot.sqm - map.centerSample.sqm
                    val deltaSign = if (deltaSqm >= 0.0) "+" else ""
                    val deltaStr = if (isExpert) {
                        "$deltaSign${String.format(AppStrings.locale, "%.2f", deltaSqm)} mag"
                    } else {
                        "$deltaSign${String.format(AppStrings.locale, "%.2f", deltaSqm)}"
                    }
                    val cautionNote = when {
                        activeSpot.bortleClass >= 8 -> tr(" • Ciel très urbain (Lune/planètes)", " • Very urban sky (Moon/planets)")
                        activeSpot.bortleClass <= 4 -> tr(" • Vérifier accès sol/littoral", " • Check ground/coastal access")
                        else -> ""
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(11.dp))
                            .background(spotAccent.copy(alpha = 0.12f))
                            .border(1.dp, spotAccent.copy(alpha = 0.36f), RoundedCornerShape(11.dp))
                            .padding(horizontal = 10.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = if (isProbed) Icons.Rounded.MyLocation else Icons.Rounded.Stars,
                                contentDescription = null,
                                tint = spotAccentReadable,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                val compassDir = activeSpot.localizedCompassDirection()
                                Text(
                                    text = if (isProbed) {
                                        tr(
                                            "Point sondé • $compassDir ($distStr)",
                                            "Sampled point • $compassDir ($distStr)"
                                        )
                                    } else {
                                        tr(
                                            "Meilleur spot sombre • Cap $compassDir ($distStr)",
                                            "Best dark spot • Bearing $compassDir ($distStr)"
                                        )
                                    },
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.sp
                                    ),
                                    color = spotAccentReadable,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val drivePart = if (activeSpot.estimatedDriveMin > 0) {
                                    "~${activeSpot.estimatedDriveMin} min • "
                                } else ""
                                Text(
                                    text = if (isExpert) {
                                        "${drivePart}Bortle $centerBortle → Bortle ${activeSpot.bortleClass} (SQM $sqmStr, $deltaStr)$cautionNote"
                                    } else {
                                        val skyQualityLabel = tr("Qualité du ciel", "Sky quality")
                                        val skyDarknessLabel = tr("Noirceur du ciel", "Sky darkness")
                                        "${drivePart}$skyQualityLabel $centerBortle/9 → ${activeSpot.bortleClass}/9 ($skyDarknessLabel $sqmStr, $deltaStr)$cautionNote"
                                    },
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontSize = 10.5.sp,
                                        lineHeight = 14.sp
                                    ),
                                    color = ext.textPrimary
                                )
                            }
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        Box(
                            modifier = Modifier
                                .heightIn(min = 44.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .semantics { role = Role.Button }
                                .clickable {
                                    if (!activeSpot.latitude.isFinite() || !activeSpot.longitude.isFinite()) return@clickable
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    val latFmt = String.format(Locale.US, "%.5f", activeSpot.latitude)
                                    val lonFmt = String.format(Locale.US, "%.5f", activeSpot.longitude)
                                    val spotTag = if (AppStrings.isEn) "Astro+Spot" else "Spot+Astro"
                                    val geoUri = "geo:$latFmt,$lonFmt?q=$latFmt,$lonFmt($spotTag)".toUri()
                                    val geoIntent = Intent(Intent.ACTION_VIEW, geoUri).apply {
                                        if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                    runCatching {
                                        context.startActivity(geoIntent)
                                    }.onFailure {
                                        val osmUri = "https://www.openstreetmap.org/?mlat=$latFmt&mlon=$lonFmt#map=13/$latFmt/$lonFmt".toUri()
                                        val webIntent = Intent(Intent.ACTION_VIEW, osmUri).apply {
                                            if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        }
                                        fr.meteomeru.app.util.runSuspendQuietly { context.startActivity(webIntent) }
                                    }
                                }
                                .testTag("astro_spot_directions_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(9.dp))
                                    .background(spotAccent.copy(alpha = 0.22f))
                                    .border(1.dp, spotAccent.copy(alpha = 0.50f), RoundedCornerShape(9.dp))
                                    .padding(horizontal = 11.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Navigation,
                                    contentDescription = tr("Itinéraire vers ce spot astro", "Directions to this astro spot"),
                                    tint = spotAccentReadable,
                                    modifier = Modifier
                                        .size(13.dp)
                                        .graphicsLayer { rotationZ = activeSpot.bearingDeg.toFloat() }
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = tr("Itinéraire", "Directions"),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 10.sp
                                    ),
                                    color = spotAccentReadable,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                } else {
                    val greenColor = Color(0xFF10B981).readableOnSurface(ext.isDark)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(11.dp))
                            .background(Color(0xFF10B981).copy(alpha = 0.12f))
                            .border(1.dp, Color(0xFF10B981).copy(alpha = 0.36f), RoundedCornerShape(11.dp))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Stars,
                            contentDescription = null,
                            tint = greenColor,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        val centerSqmStr = String.format(AppStrings.locale, "%.2f", map.centerSample.sqm)
                        Text(
                            text = if (isExpert) {
                                tr(
                                    "Ciel déjà très sombre sur place à ${city.localizedDisplayName()} (Bortle $centerBortle • SQM $centerSqmStr) — inutile de vous déplacer !",
                                    "Already very dark on site in ${city.localizedDisplayName()} (Bortle $centerBortle • SQM $centerSqmStr) — no need to travel!"
                                )
                            } else {
                                tr(
                                    "Ciel déjà très sombre sur place à ${city.localizedDisplayName()} (Qualité du ciel $centerBortle/9 • Noirceur du ciel $centerSqmStr) — inutile de vous déplacer !",
                                    "Already very dark on site in ${city.localizedDisplayName()} (Sky quality $centerBortle/9 • Sky darkness $centerSqmStr) — no need to travel!"
                                )
                            },
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 10.5.sp,
                                lineHeight = 14.sp
                            ),
                            color = ext.textPrimary
                        )
                    }
                }

                // Compact Bortle Scale Color Key (wraps cleanly on 360dp / large font scaling)
                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    SpotLegendChip(color = Color(0xFF1D4ED8), label = if (isExpert) tr("B1–3 Noir", "B1–3 Dark") else tr("1–3 Noir", "1–3 Dark"))
                    SpotLegendChip(color = Color(0xFF10B981), label = if (isExpert) tr("B4 Rural", "B4 Rural") else tr("4 Rural", "4 Rural"))
                    SpotLegendChip(color = Color(0xFFEAB308), label = if (isExpert) tr("B5 Périurb.", "B5 Suburb") else tr("5 Périurb.", "5 Suburb"))
                    SpotLegendChip(color = Color(0xFFEA580C), label = if (isExpert) tr("B6 Banl.", "B6 Bright") else tr("6 Banl.", "6 Bright"))
                    SpotLegendChip(color = Color(0xFFEF4444), label = if (isExpert) tr("B7–9 Urbain", "B7–9 Urban") else tr("7–9 Urbain", "7–9 Urban"))
                }
            }
        }
    }
}

@Composable
private fun CardinalBadge(text: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(Color(0xB8091426))
            .padding(horizontal = 5.dp, vertical = 1.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 8.5.sp,
                fontWeight = FontWeight.Bold
            ),
            color = Color.White
        )
    }
}

@Composable
private fun SpotLegendChip(color: Color, label: String) {
    val ext = LocalExtendedColors.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(modifier = Modifier.width(3.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.5.sp),
            color = ext.textSecondary,
            maxLines = 1,
            softWrap = false
        )
    }
}

private fun findTopDarkSpotCandidates(
    map: LightPollutionAtlasService.LocalLightPollutionMap,
    maxCount: Int = 3
): List<LightPollutionAtlasService.DarkSkySpot> {
    val n = map.gridSize
    if (n < 5 || map.lpiGrid.size < n * n || map.sqmGrid.size < n * n) return emptyList()
    val denom = (n - 1).toDouble()
    val scored = ArrayList<Pair<Double, Pair<Float, Float>>>()
    for (row in 1 until n - 1) {
        val yNorm = 1.0 - (row * 2.0 / denom)
        val dyKm = yNorm * map.radiusKm
        for (col in 1 until n - 1) {
            val xNorm = (col * 2.0 / denom) - 1.0
            val dxKm = xNorm * map.radiusKm
            val distKm = hypot(dxKm, dyKm)
            if (distKm < 3.0 || distKm > map.radiusKm) continue
            val idx = row * n + col
            val sqm = map.sqmGrid[idx].toDouble()
            if (!sqm.isFinite() || sqm < map.centerSample.sqm + 0.15) continue
            val score = sqm - (distKm / map.radiusKm) * 0.22
            scored.add(score to ((col / denom).toFloat() to (row / denom).toFloat()))
        }
    }
    scored.sortByDescending { it.first }
    val picked = ArrayList<LightPollutionAtlasService.DarkSkySpot>(maxCount)
    for ((_, coords) in scored) {
        val (nx, ny) = coords
        if (picked.any { hypot(it.normX - nx, it.normY - ny) < 0.22f }) continue
        LightPollutionAtlasService.sampleGridPoint(map, nx, ny)?.let { picked.add(it) }
        if (picked.size >= maxCount) break
    }
    return picked
}

internal fun buildViirsHeatmapBitmap(map: LightPollutionAtlasService.LocalLightPollutionMap): Bitmap? {
    val n = map.gridSize
    if (n <= 0) return null
    val expectedLong = n.toLong() * n.toLong()
    if (expectedLong > Int.MAX_VALUE || map.lpiGrid.size < expectedLong) return null
    val expected = expectedLong.toInt()
    val pixels = IntArray(expected) { i ->
        LightPollutionAtlasService.lpiToHeatmapArgb(map.lpiGrid[i])
    }
    return createBitmap(n, n, Bitmap.Config.ARGB_8888).apply {
        setPixels(pixels, 0, n, 0, 0, n, n)
    }
}
