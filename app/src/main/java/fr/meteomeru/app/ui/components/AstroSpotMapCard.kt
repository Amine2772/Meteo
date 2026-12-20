package fr.meteomeru.app.ui.components

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.meteomeru.app.data.api.LightPollutionAtlasService
import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.ui.theme.LocalExtendedColors
import fr.meteomeru.app.ui.theme.readableOnSurface
import fr.meteomeru.app.util.AppStrings
import fr.meteomeru.app.util.tr
import java.util.Locale
import kotlin.math.roundToInt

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
            forceRetry = retryCounter > 0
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
                        text = tr("Carte « Spot Astro » (VIIRS)", "Astro Spot Map (VIIRS)"),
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
                        } ?: tr("Pollution lumineuse autour de ${city.name}", "Light pollution around ${city.name}"),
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
                    val selected = radiusKm == optionKm
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(
                                if (selected) ext.accentCyan.copy(alpha = 0.22f)
                                else ext.pillBackground
                            )
                            .border(
                                width = 1.dp,
                                color = if (selected) ext.accentCyan.copy(alpha = 0.55f) else ext.cardBorder,
                                shape = RoundedCornerShape(8.dp)
                            )
                            .clickable {
                                if (!selected) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    radiusKm = optionKm
                                    tappedSpot = null
                                }
                            }
                            .padding(horizontal = 7.dp, vertical = 4.dp)
                            .testTag("astro_map_radius_$optionKm"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "${optionKm}km",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 9.5.sp
                            ),
                            color = if (selected) ext.accentCyan else ext.textSecondary,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }

        when {
            !isWithinCoverage -> {
                Text(
                    text = tr(
                        "L'atlas satellite VIIRS couvre les latitudes 65°S à 75°N (zone polaire hors grille pour ${city.name}).",
                        "The VIIRS satellite atlas covers latitudes 65°S to 75°N (polar zone out of grid for ${city.name})."
                    ),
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
                            text = tr("Chargement de la carte VIIRS ($radiusKm km)…", "Loading VIIRS map ($radiusKm km)…"),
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
                            contentDescription = tr("Réessayer le chargement VIIRS", "Retry loading VIIRS"),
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
                val heatmapImage = remember(map) { buildViirsHeatmapBitmap(map).asImageBitmap() }

                // Isotropic 1:1 square Heatmap Canvas so circular distance rings & bearings match true km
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
                        Canvas(
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(map) {
                                    detectTapGestures { offset ->
                                        if (size.width <= 0 || size.height <= 0) return@detectTapGestures
                                        val nx = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                                        val ny = (offset.y / size.height.toFloat()).coerceIn(0f, 1f)
                                        val probed = LightPollutionAtlasService.sampleGridPoint(map, nx, ny)
                                        if (probed != null) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            tappedSpot = probed
                                        }
                                    }
                                }
                        ) {
                            if (size.width < 1f || size.height < 1f) return@Canvas
                            val dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt())
                            drawImage(
                                image = heatmapImage,
                                dstOffset = IntOffset.Zero,
                                dstSize = dstSize,
                                filterQuality = FilterQuality.Medium
                            )

                            // Subtle dark contrast scrim for crisp overlays
                            drawRect(color = Color(0x26040914))

                            val cx = size.width * 0.5f
                            val cy = size.height * 0.5f
                            val side = minOf(size.width, size.height)

                            // Crosshair N-S / E-W axes
                            drawLine(
                                color = Color.White.copy(alpha = 0.16f),
                                start = Offset(cx, 0f),
                                end = Offset(cx, size.height),
                                strokeWidth = 1.dp.toPx()
                            )
                            drawLine(
                                color = Color.White.copy(alpha = 0.16f),
                                start = Offset(0f, cy),
                                end = Offset(size.width, cy),
                                strokeWidth = 1.dp.toPx()
                            )

                            // Concentric range rings at exact R/2 and R bounds
                            val halfRing = side * 0.25f
                            val outerRing = side * 0.495f
                            drawCircle(
                                color = Color.White.copy(alpha = 0.28f),
                                radius = halfRing,
                                center = Offset(cx, cy),
                                style = Stroke(width = 1.dp.toPx(), pathEffect = RING_DASH_EFFECT)
                            )
                            drawCircle(
                                color = Color.White.copy(alpha = 0.28f),
                                radius = outerRing,
                                center = Offset(cx, cy),
                                style = Stroke(width = 1.dp.toPx(), pathEffect = RING_DASH_EFFECT)
                            )

                        // Active trajectory + spot marker
                        if (activeSpot != null) {
                            val sx = (activeSpot.normX * size.width).coerceIn(8f, size.width - 8f)
                            val sy = (activeSpot.normY * size.height).coerceIn(8f, size.height - 8f)
                            val isProbed = tappedSpot != null
                            val markerColor = if (isProbed) Color(0xFF38BDF8) else Color(0xFF10B981)
                            drawLine(
                                color = markerColor.copy(alpha = 0.90f),
                                start = Offset(cx, cy),
                                end = Offset(sx, sy),
                                strokeWidth = 2.dp.toPx(),
                                cap = StrokeCap.Round,
                                pathEffect = ROUTE_DASH_EFFECT
                            )
                            drawCircle(
                                color = markerColor.copy(alpha = 0.28f),
                                radius = 14.dp.toPx(),
                                center = Offset(sx, sy)
                            )
                            drawCircle(
                                color = Color.White,
                                radius = 6.5.dp.toPx(),
                                center = Offset(sx, sy)
                            )
                            drawCircle(
                                color = markerColor,
                                radius = 4.5.dp.toPx(),
                                center = Offset(sx, sy)
                            )
                        }

                        // Center city marker
                        drawCircle(
                            color = Color.White,
                            radius = 6.dp.toPx(),
                            center = Offset(cx, cy)
                        )
                        drawCircle(
                            color = Color(0xFF0284C7),
                            radius = 4.dp.toPx(),
                            center = Offset(cx, cy)
                        )
                    }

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
                            .padding(8.dp)
                            .clip(RoundedCornerShape(7.dp))
                            .background(Color(0xBA091426))
                            .border(
                                0.8.dp,
                                if (tappedSpot != null) Color(0xFF38BDF8).copy(alpha = 0.60f)
                                else Color.White.copy(alpha = 0.18f),
                                RoundedCornerShape(7.dp)
                            )
                            .clickable(enabled = tappedSpot != null) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                tappedSpot = null
                            }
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
                    val deltaStr = "$deltaSign${String.format(AppStrings.locale, "%.2f", deltaSqm)} mag"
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
                                Text(
                                    val compassDir = activeSpot.localizedCompassDirection()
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
                                    text = "${drivePart}Bortle $centerBortle → Bortle ${activeSpot.bortleClass} (SQM $sqmStr, $deltaStr)$cautionNote",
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
                                .clip(RoundedCornerShape(9.dp))
                                .background(spotAccent.copy(alpha = 0.22f))
                                .border(1.dp, spotAccent.copy(alpha = 0.50f), RoundedCornerShape(9.dp))
                                .clickable {
                                    if (!activeSpot.latitude.isFinite() || !activeSpot.longitude.isFinite()) return@clickable
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    val latFmt = String.format(Locale.US, "%.5f", activeSpot.latitude)
                                    val lonFmt = String.format(Locale.US, "%.5f", activeSpot.longitude)
                                    val spotTag = if (AppStrings.isEn) "Astro+Spot" else "Spot+Astro"
                                    val geoUri = Uri.parse("geo:$latFmt,$lonFmt?q=$latFmt,$lonFmt($spotTag)")
                                    val geoIntent = Intent(Intent.ACTION_VIEW, geoUri).apply {
                                        if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    }
                                    runCatching {
                                        context.startActivity(geoIntent)
                                    }.onFailure {
                                        val osmUri = Uri.parse("https://www.openstreetmap.org/?mlat=$latFmt&mlon=$lonFmt#map=13/$latFmt/$lonFmt")
                                        val webIntent = Intent(Intent.ACTION_VIEW, osmUri).apply {
                                            if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                        }
                                        runCatching { context.startActivity(webIntent) }
                                    }
                                }
                                .padding(horizontal = 9.dp, vertical = 6.dp)
                                .testTag("astro_spot_directions_button")
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.Navigation,
                                    contentDescription = tr("Itinéraire vers ce spot astro", "Directions to this astro spot"),
                                    tint = spotAccentReadable,
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = tr("Y aller", "Go"),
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
                        Text(
                            text = tr(
                                "Ciel déjà très sombre sur place à ${city.name} (Bortle $centerBortle • SQM ${String.format(AppStrings.locale, "%.2f", map.centerSample.sqm)}) — inutile de vous déplacer !",
                                "Already very dark on site in ${city.name} (Bortle $centerBortle • SQM ${String.format(AppStrings.locale, "%.2f", map.centerSample.sqm)}) — no need to travel!"
                            ),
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
                    SpotLegendChip(color = Color(0xFF1D4ED8), label = tr("B1–3 Noir", "B1–3 Dark"))
                    SpotLegendChip(color = Color(0xFF10B981), label = tr("B4 Rural", "B4 Rural"))
                    SpotLegendChip(color = Color(0xFFEAB308), label = tr("B5 Périurb.", "B5 Suburb"))
                    SpotLegendChip(color = Color(0xFFEA580C), label = tr("B6 Banl.", "B6 Bright"))
                    SpotLegendChip(color = Color(0xFFEF4444), label = tr("B7–9 Urbain", "B7–9 Urban"))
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

private fun buildViirsHeatmapBitmap(map: LightPollutionAtlasService.LocalLightPollutionMap): Bitmap {
    val n = map.gridSize
    val expected = n * n
    val pixels = if (map.heatmapPixels.size == expected) {
        map.heatmapPixels
    } else {
        IntArray(expected) { i -> LightPollutionAtlasService.lpiToHeatmapArgb(map.lpiGrid[i]) }
    }
    return Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888).apply {
        setPixels(pixels, 0, n, 0, 0, n, n)
    }
}
