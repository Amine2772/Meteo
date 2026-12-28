package fr.meteomeru.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FilterDrama
import androidx.compose.material.icons.rounded.Opacity
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.animation.core.Animatable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntSize
import fr.meteomeru.app.data.model.CurrentConditions
import fr.meteomeru.app.ui.util.LiquidGlassDragMath
import fr.meteomeru.app.ui.util.LiquidLensRect
import fr.meteomeru.app.ui.util.liquidGlassOpticalLens
import fr.meteomeru.app.ui.util.rememberAreAnimationsAllowed
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.round
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.meteomeru.app.data.model.HourlyForecast
import fr.meteomeru.app.ui.theme.LocalExtendedColors
import fr.meteomeru.app.ui.theme.LocalWeatherUnits
import fr.meteomeru.app.ui.util.IosMotion
import fr.meteomeru.app.ui.util.PremiumHaptics
import fr.meteomeru.app.ui.util.WeatherFormatters
import fr.meteomeru.app.ui.util.bounceClick
import fr.meteomeru.app.util.AppStrings
import fr.meteomeru.app.util.isEnglish
import fr.meteomeru.app.util.tr
import java.util.Locale

private val ActiveHourlyCardBgDark = Color(0xF2152E4A)
private val ActiveHourlyCardBgLight = Color(0xFFE0F2FE)
private val RainPillTint = Color(0xFF0284C7)
private val RainPillTintDark = Color(0xFF38BDF8)

object HourlyForecastHelper {
    /**
     * Returns the index where the 24h strip rolls over to the next calendar day ("00h" after index 0),
     * or -1 if the list starts at midnight or never crosses midnight.
     */
    fun findMidnightRolloverIndex(hourly: List<HourlyForecast>): Int {
        for (i in 1 until hourly.size) {
            if (hourly[i].hourLabel == "00h" || hourly[i].hourLabel == "00:00") return i
        }
        return -1
    }
}

/**
 * Pure projection engine for the interactive "Voyage dans le Temps" (Time-Travel) preview.
 * Morphs [CurrentConditions] (and therefore the Hero card + full-screen AGSL 3D sky) to match
 * any scrubbed hourly slot with zero extra network calls.
 */
object TimeTravelWeatherHelper {
    fun projectConditions(base: CurrentConditions, slot: HourlyForecast): CurrentConditions {
        val vaporPressure = (slot.humidity / 100.0) * 6.105 *
            exp(17.27 * slot.temperature / (237.7 + slot.temperature))
        val apparent = round((slot.temperature + 0.33 * vaporPressure - 0.70 * (slot.windSpeed / 3.6) - 4.0) * 10.0) / 10.0
        return base.copy(
            temperature = slot.temperature,
            apparentTemperature = apparent,
            plateauTemperature = slot.temperature,
            hasLivePlateauProbe = false,
            humidity = slot.humidity,
            windSpeed = slot.windSpeed,
            windGusts = maxOf(slot.windSpeed, slot.windGusts),
            windDirection = slot.windDirection ?: base.windDirection,
            isWindDirectionAvailable = if (slot.windDirection != null) true else base.isWindDirectionAvailable,
            precipitation = slot.precipitationAmount,
            weatherCode = slot.weatherCode,
            surfacePressure = slot.surfacePressure,
            visibilityMeters = slot.visibilityMeters ?: base.visibilityMeters,
            isDay = slot.isDay,
            timeFormatted = slot.timeFormatted,
            dewPoint = minOf(slot.dewPoint ?: base.dewPoint, slot.temperature)
        )
    }
}

private val TIME_TRAVEL_TICKS = intArrayOf(0, 6, 12, 18, 23)

@Composable
fun HourlyForecastRow(
    hourly: List<HourlyForecast>,
    activeTimeTravelIndex: Int? = null,
    sunrise: String? = null,
    sunset: String? = null,
    onSelectTimeTravelIndex: (Int?) -> Unit = {},
    onInteractionActiveChange: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val view = LocalView.current
    val rowListState = rememberLazyListState()
    val latestOnSelectTimeTravel by rememberUpdatedState(onSelectTimeTravelIndex)
    val latestOnInteractionChange by rememberUpdatedState(onInteractionActiveChange)

    val hourlyItems = remember(hourly) {
        if (hourly.size <= 24) hourly else hourly.take(24)
    }

    val firstTimeKey = remember(hourlyItems) {
        hourlyItems.firstOrNull()?.timeFormatted
    }

    val midnightRolloverIdx = remember(hourlyItems) {
        HourlyForecastHelper.findMidnightRolloverIndex(hourlyItems)
    }

    var selectedSlotKey by remember(firstTimeKey) { mutableStateOf<String?>(null) }
    var lastTimeTravelIndex by remember(firstTimeKey) { mutableStateOf<Int?>(null) }
    LaunchedEffect(activeTimeTravelIndex, hourlyItems) {
        if (activeTimeTravelIndex == null) {
            if (lastTimeTravelIndex != null && lastTimeTravelIndex!! > 0) {
                selectedSlotKey = null
                fr.meteomeru.app.util.runSuspendQuietly { rowListState.animateScrollToItem(0) }
            }
        } else if (activeTimeTravelIndex in hourlyItems.indices) {
            val targetKey = "${hourlyItems[activeTimeTravelIndex].timeFormatted}_$activeTimeTravelIndex"
            if (selectedSlotKey != targetKey) {
                selectedSlotKey = targetKey
            }
            if (activeTimeTravelIndex > 0) {
                fr.meteomeru.app.util.runSuspendQuietly { rowListState.animateScrollToItem((activeTimeTravelIndex - 1).coerceAtLeast(0)) }
            }
        }
        lastTimeTravelIndex = activeTimeTravelIndex
    }
    val selectedEntry = remember(hourlyItems, selectedSlotKey) {
        val key = selectedSlotKey ?: return@remember null
        val idx = hourlyItems.indices.firstOrNull { i -> "${hourlyItems[i].timeFormatted}_$i" == key } ?: -1
        if (idx >= 0) idx to hourlyItems[idx] else null
    }
    // Plain non-state ref avoids backwards Compose state writes during composition while preserving exit animation data
    val lastSelectedEntryRef = remember(firstTimeKey) { arrayOfNulls<Pair<Int, HourlyForecast>>(1) }
    if (selectedEntry != null) {
        lastSelectedEntryRef[0] = selectedEntry
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("hourly_forecast_row")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = tr("Prévisions Heure par Heure", "Hourly Forecast"),
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.3.sp
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(8.dp))
            AutoResizedText(
                text = tr("24h • Touchez une heure", "24h • Tap an hour"),
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                minFontSize = 9.sp,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.weight(1f, fill = false)
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        val cardWidth = 78.dp
        val spacing = 8.dp

        LazyRow(
            state = rowListState,
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing),
            contentPadding = PaddingValues(horizontal = 0.dp)
        ) {
            itemsIndexed(
                items = hourlyItems,
                key = { index, item -> "${item.timeFormatted}_$index" },
                contentType = { _, _ -> "hourly_forecast_card" }
            ) { index, item ->
                val slotKey = "${item.timeFormatted}_$index"
                val isSelected = selectedSlotKey == slotKey
                HourlyItemCard(
                    forecast = item,
                    isFirst = index == 0,
                    isSelected = isSelected,
                    isMidnightMarker = index == midnightRolloverIdx,
                    cardWidth = cardWidth,
                    onClick = {
                        PremiumHaptics.tick(view)
                        if (isSelected || index == 0) {
                            selectedSlotKey = if (isSelected) null else slotKey
                            latestOnSelectTimeTravel(null)
                        } else {
                            selectedSlotKey = slotKey
                            latestOnSelectTimeTravel(index)
                        }
                    },
                    modifier = Modifier.testTag("hourly_card_${item.hourLabel}")
                )
            }
        }

        // Interactive Apple iOS 26 Liquid Glass Time-Travel Scrubber (scrub sky + Hero live across 24h)
        if (hourlyItems.size >= 4) {
            Spacer(modifier = Modifier.height(8.dp))
            TimeTravelLiquidScrubber(
                hourlyItems = hourlyItems,
                activeIndex = (activeTimeTravelIndex ?: 0).coerceIn(0, hourlyItems.lastIndex),
                sunrise = sunrise,
                sunset = sunset,
                onScrubIndex = { idx ->
                    if (idx <= 0) {
                        selectedSlotKey = null
                        latestOnSelectTimeTravel(null)
                    } else {
                        selectedSlotKey = "${hourlyItems[idx].timeFormatted}_$idx"
                        latestOnSelectTimeTravel(idx)
                    }
                },
                onInteractionChange = latestOnInteractionChange
            )
        }

        AnimatedVisibility(
            visible = selectedEntry != null,
            enter = IosMotion.AccordionEnter,
            exit = IosMotion.AccordionExit
        ) {
            val detailPair = selectedEntry ?: lastSelectedEntryRef[0]
            if (detailPair != null) {
                val (detailIndex, detailForecast) = detailPair
                val isTomorrow = midnightRolloverIdx > 0 && detailIndex >= midnightRolloverIdx
                HourlyDetailStrip(
                    forecast = detailForecast,
                    isCurrent = detailIndex == 0,
                    isTomorrow = isTomorrow,
                    onClose = {
                        PremiumHaptics.tick(view)
                        selectedSlotKey = null
                        latestOnSelectTimeTravel(null)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                )
            }
        }
    }
}

private fun parseSolarMinutes(raw: String?): Int? {
    if (raw.isNullOrBlank()) return null
    val clean = raw.substringAfter("T", raw).trim().lowercase(Locale.ROOT).replace('h', ':')
    val parts = clean.split(':')
    val h = parts.getOrNull(0)?.toIntOrNull() ?: return null
    val m = parts.getOrNull(1)?.take(2)?.toIntOrNull() ?: 0
    if (h !in 0..23 || m !in 0..59) return null
    return h * 60 + m
}

private fun solarRailColorForSlot(
    slot: HourlyForecast,
    riseMin: Int?,
    setMin: Int?,
    isDark: Boolean
): Color {
    val slotMin = parseSolarMinutes(slot.timeFormatted) ?: parseSolarMinutes(slot.hourLabel)
    val nightColor = if (isDark) Color(0xCC1E2949) else Color(0x40312E81)
    val dawnColor = if (isDark) Color(0xCCF59E0B) else Color(0x66F59E0B)
    val dayColor = if (isDark) Color(0xB80EA5E9) else Color(0x4D0284C7)
    val duskColor = if (isDark) Color(0xCCF97316) else Color(0x66EA580C)

    if (slotMin == null || riseMin == null || setMin == null || riseMin == setMin) {
        return if (slot.isDay) dayColor else nightColor
    }
    if (abs(slotMin - riseMin) <= 45) return dawnColor
    if (abs(slotMin - setMin) <= 45) return duskColor
    val isDaylight = if (riseMin < setMin) {
        slotMin in riseMin..setMin
    } else {
        slotMin >= riseMin || slotMin <= setMin
    }
    return if (isDaylight) dayColor else nightColor
}

@Composable
private fun TimeTravelLiquidScrubber(
    hourlyItems: List<HourlyForecast>,
    activeIndex: Int,
    sunrise: String? = null,
    sunset: String? = null,
    onScrubIndex: (Int) -> Unit,
    onInteractionChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalExtendedColors.current
    val units = LocalWeatherUnits.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val animationsAllowed = rememberAreAnimationsAllowed()
    val density = LocalDensity.current

    val count = hourlyItems.size
    val latestCount by rememberUpdatedState(count)
    val safeActive = activeIndex.coerceIn(0, (count - 1).coerceAtLeast(0))
    val latestSafeActive by rememberUpdatedState(safeActive)
    val latestOnScrub by rememberUpdatedState(onScrubIndex)
    val latestOnInteraction by rememberUpdatedState(onInteractionChange)

    var trackSize by remember { mutableStateOf(IntSize.Zero) }
    var bubbleSize by remember { mutableStateOf(IntSize.Zero) }
    var isScrubbing by remember { mutableStateOf(false) }
    var liveDragFrac by remember { mutableFloatStateOf(safeActive.toFloat()) }
    var dragVelocity by remember { mutableFloatStateOf(0f) }
    var lastHapticIdx by remember { mutableIntStateOf(safeActive) }

    val thumbPos = remember { Animatable(safeActive.toFloat()) }
    val thumbLift = remember { Animatable(0f) }

    LaunchedEffect(safeActive, isScrubbing, animationsAllowed) {
        if (!isScrubbing) {
            if (!animationsAllowed) {
                thumbPos.snapTo(safeActive.toFloat())
            } else if (abs(thumbPos.value - safeActive.toFloat()) > 0.01f) {
                thumbPos.animateTo(safeActive.toFloat(), IosMotion.LiquidMorphSpring)
            }
        }
    }

    val trackBg = ext.subtleSurface
    val trackBorder = ext.cardBorder
    val accent = ext.accentCyan
    val isDark = ext.isDark
    val padPx = with(density) { 4.dp.toPx() }
    val vInsetPx = with(density) { 4.dp.toPx() }
    val thumbWidthPx = with(density) { 54.dp.toPx() }
    val bloomHPx = with(density) { 4.dp.toPx() }
    val bloomWPx = with(density) { 6.dp.toPx() }
    val lensRectProvider: () -> LiquidLensRect = remember(thumbPos, thumbLift, padPx, vInsetPx, thumbWidthPx, bloomHPx, bloomWPx) {
        {
            val totalW = trackSize.width.toFloat()
            val totalH = trackSize.height.toFloat()
            val railH = (totalH - 2f * vInsetPx).coerceAtLeast(1f)
            val usableW = (totalW - 2f * padPx - thumbWidthPx).coerceAtLeast(1f)
            val progressMax = (latestCount - 1).coerceAtLeast(1).toFloat()
            val rawPos = if (isScrubbing) liveDragFrac else thumbPos.value
            val pos = if (rawPos.isFinite()) rawPos.coerceIn(0f, progressMax) else 0f
            val lift = if (thumbLift.value.isFinite()) thumbLift.value.coerceIn(0f, 1f) else 0f
            val thumbX = padPx + (pos / progressMax) * usableW
            val bloomH = bloomHPx * lift
            val bloomW = bloomWPx * lift
            val lLeft = (thumbX - bloomW * 0.5f)
                .coerceIn(1f, (totalW - thumbWidthPx - bloomW - 1f).coerceAtLeast(1f))
            val lTop = vInsetPx + padPx - bloomH * 0.5f
            val lW = thumbWidthPx + bloomW
            val lH = (railH - 2f * padPx).coerceAtLeast(1f) + bloomH
            LiquidLensRect(left = lLeft, top = lTop, width = lW, height = lH)
        }
    }
    val liftProvider: () -> Float = remember(thumbLift) { { thumbLift.value } }
    val velocityProvider: () -> Float = remember { { dragVelocity } }
    val solarRailColors = remember(hourlyItems, sunrise, sunset, isDark) {
        val riseMin = parseSolarMinutes(sunrise)
        val setMin = parseSolarMinutes(sunset)
        val colors = hourlyItems.map { slot -> solarRailColorForSlot(slot, riseMin, setMin, isDark) }
        if (colors.size >= 2) colors else listOf(accent.copy(alpha = 0.25f), accent.copy(alpha = 0.25f))
    }

    val bubbleIndex = if (isScrubbing) {
        liveDragFrac.roundToInt().coerceIn(0, (count - 1).coerceAtLeast(0))
    } else {
        safeActive
    }
    val bubbleSlot = hourlyItems.getOrNull(bubbleIndex)
    val displaySlot = hourlyItems.getOrNull(safeActive)
    val displayLabel = if (safeActive == 0) {
        tr("Direct", "Live")
    } else {
        displaySlot?.hourLabel?.let { WeatherFormatters.formatLocalizedHour(it) } ?: ""
    }
    val scrubberSemanticsDesc = tr(
        "Voyage dans le temps 24 heures",
        "24-hour time travel scrubber"
    )
    val scrubberStateDesc = if (safeActive == 0) {
        tr("En direct", "Live")
    } else {
        tr("Prévision $displayLabel", "Forecast $displayLabel")
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("time_travel_scrubber")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .onSizeChanged { trackSize = it }
                .liquidGlassOpticalLens(
                    lensRect = lensRectProvider,
                    cornerRadius = 17.dp,
                    lift = liftProvider,
                    velocitySlotsPerSec = velocityProvider,
                    isDark = isDark,
                    animationsAllowed = animationsAllowed
                )
                .semantics {
                    contentDescription = scrubberSemanticsDesc
                    stateDescription = scrubberStateDesc
                    setProgress { value ->
                        if (!value.isFinite()) return@setProgress false
                        val maxIdx = (count - 1).coerceAtLeast(1)
                        val target = (value.coerceIn(0f, 1f) * maxIdx).roundToInt()
                        latestOnScrub(target)
                        true
                    }
                }
                .pointerInput(count, padPx, thumbWidthPx, animationsAllowed) {
                    val touchSlop = viewConfiguration.touchSlop
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val usableW = (trackSize.width - 2f * padPx - thumbWidthPx).coerceAtLeast(1f)
                        fun xToIdx(x: Float): Float {
                            val rel = ((x - padPx - thumbWidthPx * 0.5f) / usableW).coerceIn(0f, 1f)
                            return rel * (count - 1).coerceAtLeast(1)
                        }

                        val downX = down.position.x
                        val downY = down.position.y
                        var engaged = false
                        var abortedVert = false
                        var completedNormally = false
                        var lastX = downX
                        var lastEventTimeMs = down.uptimeMillis
                        var smoothedVel = 0f
                        lastHapticIdx = latestSafeActive

                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: event.changes.firstOrNull()
                                if (change == null) break
                                if (!change.pressed) {
                                    completedNormally = !change.isConsumed
                                    break
                                }
                                val dx = change.position.x - downX
                                val dy = change.position.y - downY
                                if (!engaged) {
                                    if (abs(dy) > touchSlop && abs(dy) > abs(dx) * 1.15f) {
                                        abortedVert = true
                                        break
                                    }
                                    if (abs(dx) > touchSlop * 0.75f && abs(dx) > abs(dy) * 1.15f) {
                                        engaged = true
                                        isScrubbing = true
                                        liveDragFrac = xToIdx(change.position.x)
                                        lastX = change.position.x
                                        lastEventTimeMs = change.uptimeMillis
                                        latestOnInteraction(true)
                                        if (animationsAllowed) {
                                            scope.launch { thumbLift.animateTo(1f, IosMotion.PressInSpring) }
                                        } else {
                                            scope.launch { thumbLift.snapTo(1f) }
                                        }
                                    }
                                }
                                if (engaged) {
                                    if (change.positionChange() != Offset.Zero) {
                                        change.consume()
                                    }
                                    val nowMs = change.uptimeMillis
                                    val dtSec = ((nowMs - lastEventTimeMs) / 1000f).coerceAtLeast(0.008f)
                                    val slotStridePx = (usableW / (count - 1).coerceAtLeast(1)).coerceAtLeast(1f)
                                    val instVel = ((change.position.x - lastX) / slotStridePx) / dtSec
                                    smoothedVel = smoothedVel * 0.65f + instVel * 0.35f
                                    dragVelocity = smoothedVel
                                    lastX = change.position.x
                                    lastEventTimeMs = nowMs

                                    val frac = xToIdx(change.position.x)
                                    val idx = LiquidGlassDragMath.fractionToSlotIndex(frac, count)
                                    liveDragFrac = frac
                                    if (idx != lastHapticIdx) {
                                        lastHapticIdx = idx
                                        PremiumHaptics.crystallineTick(view)
                                        latestOnScrub(idx)
                                    }
                                }
                            }
                        } finally {
                            dragVelocity = 0f
                            if (completedNormally && !abortedVert) {
                                val finalIdx = if (engaged) {
                                    lastHapticIdx.coerceIn(0, count - 1)
                                } else {
                                    LiquidGlassDragMath.fractionToSlotIndex(xToIdx(downX), count)
                                }
                                if (!engaged && finalIdx != latestSafeActive) {
                                    PremiumHaptics.crystallineTick(view)
                                    latestOnScrub(finalIdx)
                                } else if (engaged && finalIdx == 0 && latestSafeActive != 0) {
                                    latestOnScrub(0)
                                }
                                isScrubbing = false
                                latestOnInteraction(false)
                                scope.launch {
                                    thumbPos.snapTo(if (engaged) liveDragFrac else thumbPos.value)
                                    if (animationsAllowed) {
                                        thumbPos.animateTo(finalIdx.toFloat(), IosMotion.LiquidMorphSpring)
                                    } else {
                                        thumbPos.snapTo(finalIdx.toFloat())
                                    }
                                }
                                if (animationsAllowed) {
                                    scope.launch { thumbLift.animateTo(0f, IosMotion.PressReleaseSpring) }
                                } else {
                                    scope.launch { thumbLift.snapTo(0f) }
                                }
                            } else if (engaged) {
                                isScrubbing = false
                                latestOnInteraction(false)
                                if (animationsAllowed) {
                                    scope.launch { thumbLift.animateTo(0f, IosMotion.PressReleaseSpring) }
                                    scope.launch {
                                        thumbPos.snapTo(liveDragFrac)
                                        thumbPos.animateTo(latestSafeActive.toFloat(), IosMotion.LiquidMorphSpring)
                                    }
                                } else {
                                    scope.launch { thumbLift.snapTo(0f) }
                                    scope.launch { thumbPos.snapTo(latestSafeActive.toFloat()) }
                                }
                            }
                        }
                    }
                }
                .drawWithCache {
                    val railTop = vInsetPx
                    val railH = (size.height - 2f * vInsetPx).coerceAtLeast(1f)
                    val cr = CornerRadius(railH / 2f)
                    val strokeW = 1.dp.toPx()
                    val stroke = Stroke(width = strokeW)
                    val tickColor = ext.textTertiary.copy(alpha = 0.40f)
                    val usableW = (size.width - 2f * padPx - thumbWidthPx).coerceAtLeast(1f)
                    val progressMax = (count - 1).coerceAtLeast(1).toFloat()
                    val fillBrush = Brush.horizontalGradient(
                        colors = solarRailColors,
                        startX = padPx,
                        endX = size.width - padPx
                    )
                    val solarUnderlayBrush = Brush.horizontalGradient(
                        colors = solarRailColors.map { it.copy(alpha = if (isDark) 0.30f else 0.24f) },
                        startX = padPx,
                        endX = size.width - padPx
                    )
                    val thumbFillColor = if (isDark) Color(0xE6183D5E) else Color(0xF5E0F2FE)
                    val thumbRimHighlightBrush = Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to Color.White.copy(alpha = if (isDark) 0.34f else 0.65f),
                            0.35f to Color.Transparent,
                            1.0f to Color.Transparent
                        ),
                        startY = railTop + padPx,
                        endY = railTop + railH - padPx
                    )

                    onDrawBehind {
                        // Outer glass rail + solar twilight gradient underlay (real sunrise/sunset)
                        drawRoundRect(
                            color = trackBg,
                            topLeft = Offset(0f, railTop),
                            size = Size(size.width, railH),
                            cornerRadius = cr
                        )
                        drawRoundRect(
                            brush = solarUnderlayBrush,
                            topLeft = Offset(padPx, railTop + padPx),
                            size = Size((size.width - 2f * padPx).coerceAtLeast(0f), (railH - 2f * padPx).coerceAtLeast(0f)),
                            cornerRadius = cr
                        )
                        drawRoundRect(
                            color = trackBorder,
                            topLeft = Offset(strokeW / 2f, railTop + strokeW / 2f),
                            size = Size((size.width - strokeW).coerceAtLeast(0f), (railH - strokeW).coerceAtLeast(0f)),
                            cornerRadius = cr,
                            style = stroke
                        )

                        // Subtle 6h landmark ticks
                        for (tick in TIME_TRAVEL_TICKS) {
                            if (tick >= count) continue
                            val tx = padPx + thumbWidthPx * 0.5f + (tick / progressMax) * usableW
                            drawLine(
                                color = tickColor,
                                start = Offset(tx, railTop + railH * 0.34f),
                                end = Offset(tx, railTop + railH * 0.66f),
                                strokeWidth = 1.2.dp.toPx()
                            )
                        }

                        // Active progress fill
                        val rawPos = if (isScrubbing) liveDragFrac else thumbPos.value
                        val pos = rawPos.coerceIn(0f, progressMax)
                        val lift = thumbLift.value.coerceIn(0f, 1f)
                        val frac = pos / progressMax
                        val thumbX = padPx + frac * usableW

                        if (frac > 0.01f) {
                            drawRoundRect(
                                brush = fillBrush,
                                topLeft = Offset(padPx, railTop + padPx),
                                size = Size((thumbX - padPx + thumbWidthPx * 0.5f).coerceAtLeast(0f), (railH - 2f * padPx).coerceAtLeast(0f)),
                                cornerRadius = cr
                            )
                        }

                        // Optical bloom + floating Liquid Glass lens thumb
                        val bloomH = 4.dp.toPx() * lift
                        val bloomW = 6.dp.toPx() * lift
                        val lLeft = (thumbX - bloomW * 0.5f).coerceIn(1f, (size.width - thumbWidthPx - bloomW - 1f).coerceAtLeast(1f))
                        val lTop = railTop + padPx - bloomH * 0.5f
                        val lW = thumbWidthPx + bloomW
                        val lH = (railH - 2f * padPx).coerceAtLeast(1f) + bloomH
                        val lCr = CornerRadius(lH / 2f)

                        if (lift > 0.01f) {
                            drawRoundRect(
                                color = accent.copy(alpha = (if (isDark) 0.25f else 0.18f) * lift),
                                topLeft = Offset(lLeft - 3.dp.toPx() * lift, lTop - 2.dp.toPx() * lift),
                                size = Size(lW + 6.dp.toPx() * lift, lH + 4.dp.toPx() * lift),
                                cornerRadius = CornerRadius(lH / 2f + 3.dp.toPx() * lift)
                            )
                        }
                        drawRoundRect(
                            color = thumbFillColor,
                            topLeft = Offset(lLeft, lTop),
                            size = Size(lW, lH),
                            cornerRadius = lCr
                        )
                        drawRoundRect(
                            color = accent.copy(alpha = (0.76f + 0.22f * lift).coerceAtMost(1f)),
                            topLeft = Offset(lLeft + strokeW / 2f, lTop + strokeW / 2f),
                            size = Size((lW - strokeW).coerceAtLeast(0f), (lH - strokeW).coerceAtLeast(0f)),
                            cornerRadius = lCr,
                            style = stroke
                        )
                        drawRoundRect(
                            brush = thumbRimHighlightBrush,
                            topLeft = Offset(lLeft + strokeW / 2f, lTop + strokeW / 2f),
                            size = Size((lW - strokeW).coerceAtLeast(0f), (lH - strokeW).coerceAtLeast(0f)),
                            cornerRadius = lCr,
                            alpha = (0.72f + 0.28f * lift).coerceAtMost(1f),
                            style = stroke
                        )
                    }
                },
            contentAlignment = Alignment.CenterStart
        ) {
            Box(
                modifier = Modifier
                    .width(54.dp)
                    .graphicsLayer {
                        val usableW = (trackSize.width - 2f * padPx - thumbWidthPx).coerceAtLeast(0f)
                        val progressMax = (count - 1).coerceAtLeast(1).toFloat()
                        val rawPos = if (isScrubbing) liveDragFrac else thumbPos.value
                        translationX = padPx + (rawPos.coerceIn(0f, progressMax) / progressMax) * usableW
                    },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = displayLabel,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = if (safeActive > 0) accent else ext.textPrimary,
                    maxLines = 1,
                    softWrap = false
                )
            }

            // Floating mini weather bubble above the thumb during active drag
            if (bubbleSlot != null && isScrubbing) {
                val bubbleTemp = remember(bubbleSlot.temperature, units.temperature) {
                    WeatherFormatters.formatTemperature(bubbleSlot.temperature, units.temperature, showUnitSymbol = true)
                }
                val bubbleHour = if (bubbleIndex == 0) tr("Direct", "Live") else WeatherFormatters.formatLocalizedHour(bubbleSlot.hourLabel)
                val rainTint = if (isDark) RainPillTintDark else RainPillTint
                val liftPx = with(density) { 42.dp.toPx() }
                Row(
                    modifier = Modifier
                        .onSizeChanged { bubbleSize = it }
                        .graphicsLayer {
                            val lift = thumbLift.value.coerceIn(0f, 1f)
                            val usableW = (trackSize.width - 2f * padPx - thumbWidthPx).coerceAtLeast(0f)
                            val progressMax = (count - 1).coerceAtLeast(1).toFloat()
                            val rawPos = liveDragFrac.coerceIn(0f, progressMax)
                            val thumbCenterX = padPx + (rawPos / progressMax) * usableW + thumbWidthPx * 0.5f
                            val bW = bubbleSize.width.toFloat().coerceAtLeast(1f)
                            val maxX = (trackSize.width - bW).coerceAtLeast(0f)
                            translationX = (thumbCenterX - bW * 0.5f).coerceIn(0f, maxX)
                            translationY = -liftPx - 6f * lift
                            scaleX = 0.90f + 0.10f * lift
                            scaleY = 0.90f + 0.10f * lift
                            alpha = (0.35f + 0.65f * lift).coerceIn(0f, 1f)
                        }
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (isDark) Color(0xF511263B) else Color(0xFAFFFFFF))
                        .padding(horizontal = 9.dp, vertical = 5.dp)
                        .testTag("time_travel_floating_bubble"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    ModernWeatherIcon(
                        weatherCode = bubbleSlot.weatherCode,
                        isDay = bubbleSlot.isDay,
                        size = 18.dp,
                        animated = false
                    )
                    Text(
                        text = bubbleHour,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = accent,
                        maxLines = 1,
                        softWrap = false
                    )
                    Text(
                        text = bubbleTemp,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = ext.textPrimary,
                        maxLines = 1,
                        softWrap = false
                    )
                    if (bubbleSlot.precipitationProbability >= 20) {
                        Text(
                            text = "${bubbleSlot.precipitationProbability}%",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = rainTint,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = tr("Glisser pour voyager dans le ciel (24h)", "Slide to preview sky & weather (24h)"),
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                color = ext.textTertiary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (safeActive > 0) {
                Box(
                    modifier = Modifier
                        .heightIn(min = 44.dp)
                        .widthIn(min = 44.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            PremiumHaptics.snap(view)
                            latestOnScrub(0)
                        }
                        .padding(horizontal = 6.dp),
                    contentAlignment = Alignment.CenterEnd
                ) {
                    Text(
                        text = tr("↺ Direct", "↺ Live"),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = accent,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

@Composable
private fun HourlyDetailStrip(
    forecast: HourlyForecast,
    isCurrent: Boolean,
    isTomorrow: Boolean,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalExtendedColors.current
    val units = LocalWeatherUnits.current
    val cardBg = ext.cardBackground
    val borderColor = ext.accentCyan.copy(alpha = 0.45f)
    val rainColor = if (ext.isDark) RainPillTintDark else RainPillTint
    val humidityColor = if (ext.isDark) Color(0xFF2DD4BF) else Color(0xFF0F766E)

    val dayPrefix = when {
        isCurrent -> tr("Actuel (", "Now (")
        isTomorrow -> tr("Demain • ", "Tomorrow • ")
        else -> tr("Aujourd'hui • ", "Today • ")
    }
    val localizedHour = WeatherFormatters.formatLocalizedHour(forecast.hourLabel)
    val timeTitle = if (isCurrent) "$dayPrefix$localizedHour)" else "$dayPrefix$localizedHour"
    val isEn = isEnglish()
    val conditionDesc = remember(forecast.weatherCode, forecast.isDay, forecast.cloudCoverPercent, isEn) {
        val base = WeatherFormatters.getWeatherDescription(forecast.weatherCode, forecast.isDay)
        val cloudPct = forecast.cloudCoverPercent
        if (cloudPct != null) AppStrings.tr("$base • Nuages $cloudPct%", "$base • Clouds $cloudPct%") else base
    }
    val tempStr = remember(forecast.temperature, units.temperature) {
        WeatherFormatters.formatTemperature(forecast.temperature, units.temperature)
    }
    val gustSpeed = maxOf(forecast.windGusts, forecast.windSpeed)
    val windDetailStr = remember(gustSpeed, units.windSpeed, isEn) {
        WeatherFormatters.formatWindSpeed(gustSpeed, units.windSpeed)
    }
    val pressureStr = remember(forecast.surfacePressure, units.pressure) {
        WeatherFormatters.formatPressure(forecast.surfacePressure, units.pressure)
    }
    val rainStr = remember(forecast.precipitationProbability, forecast.precipitationAmount, isEn) {
        if (forecast.precipitationAmount.isFinite() && forecast.precipitationAmount >= 0.1) {
            "${forecast.precipitationProbability}% (${String.format(AppStrings.locale, "%.1f", forecast.precipitationAmount)} mm)"
        } else {
            "${forecast.precipitationProbability}%"
        }
    }

    Column(
        modifier = modifier
            .drawWithCache {
                val cr = CornerRadius(16.dp.toPx())
                val sw = 1.dp.toPx()
                val hs = sw / 2f
                val borderTopLeft = Offset(hs, hs)
                val borderSize = Size((size.width - sw).coerceAtLeast(0f), (size.height - sw).coerceAtLeast(0f))
                val borderStroke = Stroke(width = sw)
                onDrawBehind {
                    drawRoundRect(color = cardBg, cornerRadius = cr)
                    drawRoundRect(
                        color = borderColor,
                        topLeft = borderTopLeft,
                        size = borderSize,
                        cornerRadius = cr,
                        style = borderStroke
                    )
                }
            }
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag("hourly_detail_strip"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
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
                ModernWeatherIcon(
                    weatherCode = forecast.weatherCode,
                    isDay = forecast.isDay,
                    size = 22.dp,
                    animated = false
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "$timeTitle • $tempStr",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        ),
                        color = ext.accentCyan,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = conditionDesc,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                        color = ext.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onClose)
                    .testTag("hourly_detail_close_button"),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(ext.pillBackground),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = tr("Fermer le détail horaire", "Close hourly detail"),
                        tint = ext.textSecondary,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }

        val isLargeFont = LocalDensity.current.fontScale >= 1.3f
        val gustsLabel = tr("Raf. $windDetailStr", "Gusts $windDetailStr")
        val gustsTint = if (gustSpeed.isFinite() && gustSpeed >= 50.0) ext.accentAmber else ext.accentCyan
        val gustsTextColor = if (gustSpeed.isFinite() && gustSpeed >= 50.0) ext.accentAmber else ext.textPrimary

        if (isLargeFont) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(imageVector = Icons.Rounded.WaterDrop, contentDescription = null, tint = rainColor, modifier = Modifier.size(12.dp))
                        Spacer(modifier = Modifier.width(3.dp))
                        AutoResizedText(
                            text = rainStr,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 10.5.sp),
                            minFontSize = 8.sp,
                            color = rainColor,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(imageVector = Icons.Rounded.Air, contentDescription = null, tint = gustsTint, modifier = Modifier.size(12.dp))
                        Spacer(modifier = Modifier.width(3.dp))
                        AutoResizedText(
                            text = gustsLabel,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold, fontSize = 10.5.sp),
                            minFontSize = 8.sp,
                            color = gustsTextColor,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(imageVector = Icons.Rounded.Opacity, contentDescription = null, tint = humidityColor, modifier = Modifier.size(12.dp))
                        Spacer(modifier = Modifier.width(2.dp))
                        AutoResizedText(
                            text = "${forecast.humidity}%",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold, fontSize = 10.5.sp),
                            minFontSize = 8.sp,
                            color = humidityColor,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(imageVector = Icons.Rounded.FilterDrama, contentDescription = null, tint = ext.textSecondary, modifier = Modifier.size(12.dp))
                        Spacer(modifier = Modifier.width(3.dp))
                        AutoResizedText(
                            text = pressureStr,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium, fontSize = 10.5.sp),
                            minFontSize = 8.sp,
                            color = ext.textSecondary,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WaterDrop,
                        contentDescription = null,
                        tint = rainColor,
                        modifier = Modifier.size(12.dp)
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    AutoResizedText(
                        text = rainStr,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 10.5.sp),
                        minFontSize = 8.sp,
                        color = rainColor,
                        maxLines = 1,
                        softWrap = false
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1.2f, fill = false)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Air,
                        contentDescription = null,
                        tint = gustsTint,
                        modifier = Modifier.size(12.dp)
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    AutoResizedText(
                        text = gustsLabel,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold, fontSize = 10.5.sp),
                        minFontSize = 8.sp,
                        color = gustsTextColor,
                        maxLines = 1,
                        softWrap = false
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Opacity,
                        contentDescription = null,
                        tint = humidityColor,
                        modifier = Modifier.size(12.dp)
                    )
                    Spacer(modifier = Modifier.width(2.dp))
                    AutoResizedText(
                        text = "${forecast.humidity}%",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold, fontSize = 10.5.sp),
                        minFontSize = 8.sp,
                        color = humidityColor,
                        maxLines = 1,
                        softWrap = false
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FilterDrama,
                        contentDescription = null,
                        tint = ext.textSecondary,
                        modifier = Modifier.size(12.dp)
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    AutoResizedText(
                        text = pressureStr,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium, fontSize = 10.5.sp),
                        minFontSize = 8.sp,
                        color = ext.textSecondary,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

@Composable
private fun HourlyItemCard(
    forecast: HourlyForecast,
    isFirst: Boolean,
    isSelected: Boolean,
    isMidnightMarker: Boolean,
    cardWidth: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalExtendedColors.current
    val units = LocalWeatherUnits.current
    val tempLabel = remember(forecast.temperature, units.temperature) {
        WeatherFormatters.formatTemperature(forecast.temperature, units.temperature, showUnitSymbol = false)
    }
    val isEn = isEnglish()
    val windLabel = remember(forecast.windSpeed, units.windSpeed, isEn) {
        WeatherFormatters.formatWindSpeed(forecast.windSpeed, units.windSpeed)
    }
    val precipLabel = remember(forecast.precipitationProbability) { "${forecast.precipitationProbability}%" }
    val hasNotableRain = forecast.precipitationProbability > 20

    val bgColor = if (isSelected || isFirst) {
        if (ext.isDark) ActiveHourlyCardBgDark else ActiveHourlyCardBgLight
    } else {
        ext.cardBackground
    }
    val borderColor = when {
        isSelected -> ext.accentCyan
        isFirst -> ext.accentCyan.copy(alpha = 0.55f)
        isMidnightMarker -> ext.accentAmber.copy(alpha = 0.50f)
        else -> ext.cardBorder
    }
    val borderWidthDp = if (isSelected) 1.6.dp else 1.dp
    val rainTint = if (ext.isDark) RainPillTintDark else RainPillTint
    val rainBg = rainTint.copy(alpha = 0.16f)

    Column(
        modifier = modifier
            .widthIn(min = cardWidth)
            .heightIn(min = 142.dp)
            .clip(RoundedCornerShape(18.dp))
            .semantics {
                role = Role.Button
                selected = isSelected
            }
            .bounceClick(pressedScale = 0.95f, onClick = onClick)
            .drawWithCache {
                val cornerRadius = CornerRadius(18.dp.toPx(), 18.dp.toPx())
                val strokeWidth = borderWidthDp.toPx()
                val halfStroke = strokeWidth / 2f
                val borderStroke = Stroke(width = strokeWidth)
                val borderTopLeft = Offset(halfStroke, halfStroke)
                val borderSize = Size(
                    (size.width - strokeWidth).coerceAtLeast(0f),
                    (size.height - strokeWidth).coerceAtLeast(0f)
                )

                onDrawBehind {
                    drawRoundRect(
                        color = bgColor,
                        cornerRadius = cornerRadius
                    )
                    drawRoundRect(
                        color = borderColor,
                        topLeft = borderTopLeft,
                        size = borderSize,
                        cornerRadius = cornerRadius,
                        style = borderStroke
                    )
                }
            }
            .padding(vertical = 10.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Hour Label (highlights midnight rollover with subtle J+1 cue)
        val headerText = when {
            isFirst -> tr("Actuel", "Now")
            isMidnightMarker -> tr("00h J+1", "00:00 +1d")
            else -> WeatherFormatters.formatLocalizedHour(forecast.hourLabel)
        }
        val headerColor = when {
            isSelected || isFirst -> ext.accentCyan
            isMidnightMarker -> ext.accentAmber
            else -> ext.textSecondary
        }
        Text(
            text = headerText,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = if (isFirst || isSelected || isMidnightMarker) FontWeight.Bold else FontWeight.Medium,
                fontSize = if (isMidnightMarker) 11.sp else 12.sp
            ),
            color = headerColor,
            maxLines = 1,
            softWrap = false,
            textAlign = TextAlign.Center
        )

        // Modern Weather Icon
        ModernWeatherIcon(
            weatherCode = forecast.weatherCode,
            isDay = forecast.isDay,
            size = 30.dp,
            animated = false
        )

        // Temperature
        Text(
            text = tempLabel,
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp
            ),
            color = ext.textPrimary,
            maxLines = 1,
            softWrap = false,
            textAlign = TextAlign.Center
        )

        // Precipitation Probability Pill cached via drawWithCache directly on Row (zero wrapper Box)
        Row(
            modifier = Modifier
                .drawWithCache {
                    val pillRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                    onDrawBehind {
                        if (hasNotableRain) {
                            drawRoundRect(
                                color = rainBg,
                                cornerRadius = pillRadius
                            )
                        }
                    }
                }
                .padding(horizontal = 5.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.WaterDrop,
                contentDescription = tr("Pluie", "Rain"),
                tint = if (hasNotableRain) rainTint else ext.textTertiary.copy(alpha = 0.5f),
                modifier = Modifier.size(10.dp)
            )
            Spacer(modifier = Modifier.width(2.dp))
            Text(
                text = precipLabel,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.sp,
                    fontWeight = if (hasNotableRain) FontWeight.Bold else FontWeight.Normal
                ),
                color = if (hasNotableRain) rainTint else ext.textSecondary,
                maxLines = 1,
                softWrap = false
            )
        }

        // Wind
        Text(
            text = windLabel,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            color = ext.textSecondary,
            maxLines = 1,
            softWrap = false,
            textAlign = TextAlign.Center
        )
    }
}

