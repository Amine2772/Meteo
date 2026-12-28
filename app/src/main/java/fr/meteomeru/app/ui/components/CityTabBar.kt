package fr.meteomeru.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.NearMe
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.firstOrNull
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.data.model.MeruWeatherReport
import fr.meteomeru.app.ui.theme.LocalExtendedColors
import fr.meteomeru.app.ui.theme.LocalWeatherUnits
import fr.meteomeru.app.ui.util.IosMotion
import fr.meteomeru.app.ui.util.WeatherFormatters
import fr.meteomeru.app.ui.util.bounceClick
import fr.meteomeru.app.util.tr
import kotlin.math.abs

/**
 * Modern horizontal carousel tab bar displaying favorite cities and GPS status.
 * - Uses LazyRow + rememberLazyListState and ONLY scrolls if the selected tab is genuinely
 *   outside the visible viewport, guaranteeing that the "GPS" pill (index 0) is never clipped
 *   when "Méru" (index 1) is selected at startup.
 * - Live finger-tracking worm indicator via [livePageOffsetProvider] read strictly inside `onDrawBehind`.
 */
@Composable
fun CityTabBar(
    cities: List<CityLocation>,
    selectedCityIndex: Int,
    onSelectCity: (Int) -> Unit,
    onOpenCityManager: () -> Unit,
    cityReports: Map<String, MeruWeatherReport> = emptyMap(),
    isCompact: Boolean = false,
    enableTestTags: Boolean = true,
    livePageOffsetProvider: (() -> Float)? = null,
    modifier: Modifier = Modifier
) {
    val ext = LocalExtendedColors.current
    val units = LocalWeatherUnits.current
    val listState = rememberLazyListState()

    val selectedTabBg = if (ext.isDark) Color(0xF2152842) else Color(0xF5E0F2FE)
    val idleTabBg = if (ext.isDark) Color(0xE60F1E33) else Color(0xEBFFFFFF)
    val idleTabBorder = if (ext.isDark) Color.White.copy(alpha = 0.14f) else Color(0x240F172A)
    val addCityBg = if (ext.isDark) Color(0xE6132A46) else Color(0xF0E0F2FE)
    val addCityBorder = ext.accentCyan.copy(alpha = 0.45f)
    val inactiveDotColor = if (ext.isDark) {
        ext.onCardPrimary.copy(alpha = 0.50f)
    } else {
        ext.onCardPrimary.copy(alpha = 0.36f)
    }
    val dotsCapsuleBg = ext.pillBackground.copy(alpha = if (ext.isDark) 0.62f else 0.78f)
    val dotsCapsuleBorder = if (ext.isDark) Color.White.copy(alpha = 0.18f) else Color(0x280F172A)

    // Scroll ONLY if the selected tab is actually outside the visible viewport so index 0 ("GPS") stays 100% visible
    LaunchedEffect(selectedCityIndex, cities.size) {
        if (selectedCityIndex in cities.indices) {
            if (listState.layoutInfo.visibleItemsInfo.isEmpty()) {
                snapshotFlow { listState.layoutInfo.visibleItemsInfo.isNotEmpty() }.firstOrNull { it }
            }
            val layoutInfo = listState.layoutInfo
            val visibleItems = layoutInfo.visibleItemsInfo
            if (visibleItems.isEmpty()) return@LaunchedEffect

            val targetItem = visibleItems.firstOrNull { it.index == selectedCityIndex }
            val viewportStart = layoutInfo.viewportStartOffset
            val viewportEnd = layoutInfo.viewportEndOffset
            val isFullyVisible = targetItem != null &&
                targetItem.offset >= viewportStart &&
                (targetItem.offset + targetItem.size) <= viewportEnd

            if (!isFullyVisible) {
                if (selectedCityIndex <= 1) {
                    listState.animateScrollToItem(0)
                } else {
                    listState.animateScrollToItem(selectedCityIndex)
                }
            }
        }
    }

    // Fallback iOS spring float state ONLY when livePageOffsetProvider is not supplied (skips 120 Hz spring otherwise)
    val animatedSelectedPage = if (livePageOffsetProvider == null) {
        animateFloatAsState(
            targetValue = selectedCityIndex.toFloat(),
            animationSpec = IosMotion.SnappyFloatSpring,
            label = "city_dots_indicator"
        )
    } else null

    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(if (enableTestTags) Modifier.testTag("city_tab_bar") else Modifier)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LazyRow(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 44.dp)
                    .selectableGroup()
                    .clip(RoundedCornerShape(12.dp)),
                contentPadding = PaddingValues(horizontal = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                itemsIndexed(
                    items = cities,
                    key = { _, city -> city.id }
                ) { index, city ->
                    val isSelected = index == selectedCityIndex
                    val bgColor = if (isSelected) selectedTabBg else idleTabBg
                    val borderColor = if (isSelected) ext.accentCyan else idleTabBorder
                    val liveTempLabel = cityReports[city.id]?.let { rep ->
                        WeatherFormatters.formatTemperature(
                            tempC = rep.current.temperature,
                            unit = units.temperature,
                            showUnitSymbol = false
                        )
                    }

                    if (city.isGps) {
                        Box(
                            modifier = Modifier
                                .heightIn(min = 44.dp)
                                .widthIn(min = 44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .semantics(mergeDescendants = true) {
                                    role = Role.Tab
                                    selected = isSelected
                                }
                                .bounceClick(pressedScale = 0.95f) { onSelectCity(index) }
                                .then(if (enableTestTags) Modifier.testTag("city_tab_$index") else Modifier),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .drawWithCache {
                                        val cr = CornerRadius(12.dp.toPx())
                                        val sw = 1.dp.toPx()
                                        val hs = sw / 2f
                                        val stroke = Stroke(width = sw)
                                        val bTopLeft = Offset(hs, hs)
                                        val bSize = Size(
                                            (size.width - sw).coerceAtLeast(0f),
                                            (size.height - sw).coerceAtLeast(0f)
                                        )
                                        onDrawBehind {
                                            drawRoundRect(color = bgColor, cornerRadius = cr)
                                            drawRoundRect(
                                                color = borderColor,
                                                topLeft = bTopLeft,
                                                size = bSize,
                                                cornerRadius = cr,
                                                style = stroke
                                            )
                                        }
                                    }
                                    .padding(horizontal = 9.dp, vertical = if (isCompact) 4.dp else 5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.NearMe,
                                    contentDescription = tr("Ma position actuelle (GPS)", "My current location (GPS)"),
                                    tint = if (isSelected) ext.accentAmber else ext.onCardPrimary.copy(alpha = 0.85f),
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "GPS",
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.SemiBold,
                                        fontSize = if (isCompact) 11.sp else 11.5.sp
                                    ),
                                    color = if (isSelected) ext.accentAmber else ext.onCardPrimary.copy(alpha = 0.85f),
                                    maxLines = 1,
                                    softWrap = false
                                )
                                if (liveTempLabel != null) {
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = liveTempLabel,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = FontWeight.Bold,
                                            fontSize = if (isCompact) 10.sp else 10.5.sp
                                        ),
                                        color = if (isSelected) ext.accentAmber else ext.onCardSecondary,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .heightIn(min = 44.dp)
                                .widthIn(min = 44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .semantics(mergeDescendants = true) {
                                    role = Role.Tab
                                    selected = isSelected
                                }
                                .bounceClick(pressedScale = 0.95f) { onSelectCity(index) }
                                .then(if (enableTestTags) Modifier.testTag("city_tab_$index") else Modifier),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .drawWithCache {
                                        val cr = CornerRadius(12.dp.toPx())
                                        val sw = 1.dp.toPx()
                                        val hs = sw / 2f
                                        val stroke = Stroke(width = sw)
                                        val bTopLeft = Offset(hs, hs)
                                        val bSize = Size(
                                            (size.width - sw).coerceAtLeast(0f),
                                            (size.height - sw).coerceAtLeast(0f)
                                        )
                                        onDrawBehind {
                                            drawRoundRect(color = bgColor, cornerRadius = cr)
                                            drawRoundRect(
                                                color = borderColor,
                                                topLeft = bTopLeft,
                                                size = bSize,
                                                cornerRadius = cr,
                                                style = stroke
                                            )
                                        }
                                    }
                                    .padding(horizontal = 9.dp, vertical = if (isCompact) 4.dp else 5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.LocationOn,
                                    contentDescription = null,
                                    tint = if (isSelected) ext.accentCyan else ext.onCardMuted,
                                    modifier = Modifier.size(12.dp)
                                )
                                Spacer(modifier = Modifier.width(3.dp))
                                Text(
                                    text = city.localizedDisplayName(),
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        fontSize = if (isCompact) 11.sp else 11.5.sp
                                    ),
                                    color = if (isSelected) ext.onCardPrimary else ext.onCardSecondary,
                                    maxLines = 1,
                                    softWrap = false
                                )
                                if (liveTempLabel != null) {
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = liveTempLabel,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = FontWeight.Bold,
                                            fontSize = if (isCompact) 10.sp else 10.5.sp
                                        ),
                                        color = if (isSelected) ext.accentCyan else ext.onCardMuted,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.width(6.dp))

            // Pinned Add / Search City Button (>= 44 dp touch wrapper preserving compact pill look)
            Box(
                modifier = Modifier
                    .heightIn(min = 44.dp)
                    .widthIn(min = 44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .bounceClick(pressedScale = 0.95f) { onOpenCityManager() }
                    .then(if (enableTestTags) Modifier.testTag("add_city_button") else Modifier),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .drawWithCache {
                            val cr = CornerRadius(12.dp.toPx())
                            val sw = 1.dp.toPx()
                            val hs = sw / 2f
                            val stroke = Stroke(width = sw)
                            val bTopLeft = Offset(hs, hs)
                            val bSize = Size(
                                (size.width - sw).coerceAtLeast(0f),
                                (size.height - sw).coerceAtLeast(0f)
                            )
                            onDrawBehind {
                                drawRoundRect(color = addCityBg, cornerRadius = cr)
                                drawRoundRect(
                                    color = addCityBorder,
                                    topLeft = bTopLeft,
                                    size = bSize,
                                    cornerRadius = cr,
                                    style = stroke
                                )
                            }
                        }
                        .padding(horizontal = 10.dp, vertical = if (isCompact) 4.dp else 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = tr("Ajouter une ville", "Add city"),
                        tint = ext.accentCyan,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = tr("Villes", "Cities"),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = if (isCompact) 11.sp else 11.5.sp
                        ),
                        color = ext.accentCyan,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        // Zero-layout-pass, zero-recomposition Canvas worm/pill dots indicator with high-contrast glass capsule
        AnimatedVisibility(
            visible = !isCompact && cities.isNotEmpty(),
            enter = IosMotion.AccordionEnter,
            exit = IosMotion.AccordionExit
        ) {
            val activeDotColor = if (ext.isDark) ext.accentCyan else MaterialTheme.colorScheme.primary
            Spacer(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 5.dp)
                    .height(12.dp)
                    .drawWithCache {
                        val baseDotW = 5.dp.toPx()
                        val activeExtraW = 13.dp.toPx()
                        val dotH = 4.5.dp.toPx()
                        val gap = 6.dp.toPx()
                        val corner = CornerRadius(dotH / 2f, dotH / 2f)
                        val capsulePadH = 8.dp.toPx()
                        val capsulePadV = 3.dp.toPx()
                        val capsuleStrokeW = 0.75.dp.toPx()
                        val capsuleStroke = Stroke(width = capsuleStrokeW)
                        val count = cities.size
                        val totalW = if (count > 0) (count - 1) * gap + count * baseDotW + activeExtraW else 0f
                        val topY = (size.height - dotH) / 2f
                        val capsuleW = totalW + capsulePadH * 2f
                        val capsuleH = dotH + capsulePadV * 2f
                        val capsuleX = (size.width - totalW) / 2f - capsulePadH
                        val capsuleY = (size.height - capsuleH) / 2f
                        val capsuleCorner = CornerRadius(capsuleH / 2f, capsuleH / 2f)
                        val capsuleTopLeft = Offset(capsuleX, capsuleY)
                        val capsuleSize = Size(capsuleW, capsuleH)
                        val capsuleBorderTopLeft = Offset(capsuleX + capsuleStrokeW / 2f, capsuleY + capsuleStrokeW / 2f)
                        val capsuleBorderSize = Size(
                            (capsuleW - capsuleStrokeW).coerceAtLeast(0f),
                            (capsuleH - capsuleStrokeW).coerceAtLeast(0f)
                        )

                        onDrawBehind {
                            if (count <= 0) return@onDrawBehind
                            val currentPos = (livePageOffsetProvider?.invoke() ?: animatedSelectedPage?.value ?: selectedCityIndex.toFloat())
                                .coerceIn(0f, (count - 1).coerceAtLeast(0).toFloat())
                            var cursorX = (size.width - totalW) / 2f

                            // Subtle translucent capsule backing guarantees legibility over any sky (day/night, light/dark)
                            drawRoundRect(
                                color = dotsCapsuleBg,
                                topLeft = capsuleTopLeft,
                                size = capsuleSize,
                                cornerRadius = capsuleCorner
                            )
                            drawRoundRect(
                                color = dotsCapsuleBorder,
                                topLeft = capsuleBorderTopLeft,
                                size = capsuleBorderSize,
                                cornerRadius = capsuleCorner,
                                style = capsuleStroke
                            )

                            for (i in 0 until count) {
                                val closeness = (1f - abs(currentPos - i)).coerceIn(0f, 1f)
                                val w = baseDotW + activeExtraW * closeness
                                val color = lerp(inactiveDotColor, activeDotColor, closeness)
                                drawRoundRect(
                                    color = color,
                                    topLeft = Offset(cursorX, topY),
                                    size = Size(w, dotH),
                                    cornerRadius = corner
                                )
                                cursorX += w + gap
                            }
                        }
                    }
            )
        }
    }
}
