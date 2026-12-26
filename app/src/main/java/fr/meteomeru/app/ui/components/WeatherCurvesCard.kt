package fr.meteomeru.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.AutoGraph
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeviceThermostat
import androidx.compose.material.icons.rounded.Opacity
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.meteomeru.app.data.model.HourlyForecast
import fr.meteomeru.app.data.model.WeatherSource
import fr.meteomeru.app.ui.theme.LocalExtendedColors
import fr.meteomeru.app.ui.theme.LocalWeatherUnits
import fr.meteomeru.app.ui.theme.WeatherAmber
import fr.meteomeru.app.ui.theme.readableOnSurface
import fr.meteomeru.app.ui.util.liquidGlassCard
import fr.meteomeru.app.ui.util.LiquidGlassSegmentedBar
import fr.meteomeru.app.ui.util.PremiumHaptics
import fr.meteomeru.app.ui.util.WeatherFormatters
import fr.meteomeru.app.ui.util.rememberAreAnimationsAllowed
import fr.meteomeru.app.util.AppStrings
import fr.meteomeru.app.util.isEnglish
import fr.meteomeru.app.util.tr

enum class CurveMode(val label: String) {
    COMBINED("Combinée"),
    TEMPERATURE("Température"),
    HUMIDITY("Humidité"),
    PRECIPITATION("Pluie");

    fun localizedLabel(): String = when (this) {
        COMBINED -> AppStrings.tr("Combinée", "Combined")
        TEMPERATURE -> AppStrings.tr("Température", "Temperature")
        HUMIDITY -> AppStrings.tr("Humidité", "Humidity")
        PRECIPITATION -> AppStrings.tr("Pluie", "Rain")
    }
}

private val GRID_FRACTIONS = floatArrayOf(0.0f, 0.5f, 1.0f)
private val HUMIDITY_COLOR = Color(0xFFC084FC)
private val HUMIDITY_COLOR_LIGHT = Color(0xFF7E22CE)
private val RAIN_BAR_COLOR = Color(0xFF60A5FA)
private val HUMIDITY_FILL_COLORS = listOf(
    HUMIDITY_COLOR.copy(alpha = 0.25f),
    HUMIDITY_COLOR.copy(alpha = 0.02f)
)
private val PRECIP_FILL_COLORS = listOf(
    RAIN_BAR_COLOR.copy(alpha = 0.30f),
    RAIN_BAR_COLOR.copy(alpha = 0.02f)
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WeatherCurvesCard(
    hourly: List<HourlyForecast>,
    activeSource: WeatherSource = WeatherSource.AROME_HD,
    timeTravelHourIndex: Int? = null,
    onInteractionActiveChange: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val ext = LocalExtendedColors.current
    val units = LocalWeatherUnits.current
    val view = LocalView.current
    val density = LocalDensity.current
    val isEn = isEnglish()
    val isLargeFont = density.fontScale >= 1.3f
    val animationsAllowed = rememberAreAnimationsAllowed()
    val latestOnInteractionChange by rememberUpdatedState(onInteractionActiveChange)
    // Take 25 points (H to H+24 inclusive) so the 7 X-axis ticks (0, 4, 8, 12, 16, 20, 24) have 100% regular 4-hour intervals
    val data24h = remember(hourly) {
        if (hourly.size <= 25) hourly else hourly.take(25)
    }
    val latestData24h by rememberUpdatedState(data24h)
    DisposableEffect(data24h) {
        onDispose { latestOnInteractionChange(false) }
    }
    if (data24h.isEmpty()) return

    var selectedMode by remember { mutableStateOf(CurveMode.COMBINED) }
    var selectedIndex by remember { mutableStateOf<Int?>(null) }
    var syncedFromTimeTravel by remember { mutableStateOf(false) }
    var chartSize by remember { mutableStateOf(IntSize.Zero) }
    var magnetBubbleSize by remember { mutableStateOf(IntSize.Zero) }
    LaunchedEffect(timeTravelHourIndex, data24h.size) {
        val tt = timeTravelHourIndex
        if (tt != null && tt in 1 until data24h.size) {
            selectedIndex = tt
            syncedFromTimeTravel = true
        } else if (syncedFromTimeTravel) {
            selectedIndex = null
            syncedFromTimeTravel = false
        }
    }
    LaunchedEffect(data24h.size) {
        val currentIdx = selectedIndex
        if (currentIdx != null && currentIdx !in data24h.indices) {
            selectedIndex = null
        }
    }

    val stats = remember(data24h) { WeatherCurvesMath.computeStats(data24h) }
    val axis = remember(stats) { WeatherCurvesMath.computeAxisBounds(stats) }
    val minTemp = stats.minTemp
    val maxTemp = stats.maxTemp
    val axisCenterTemp = axis.axisCenterTemp
    val axisMinTemp = axis.axisMinTemp
    val axisMaxTemp = axis.axisMaxTemp
    val minHumidity = stats.minHumidity
    val maxHumidity = stats.maxHumidity
    val maxPrecipProb = stats.maxPrecipProb

    val activeItem = remember(data24h, selectedIndex) {
        selectedIndex?.let { data24h.getOrNull(it) } ?: data24h.firstOrNull()
    }

    // Pre-allocated paths reused inside drawWithCache
    val precipPath = remember { Path() }
    val precipFillPath = remember { Path() }
    val tempPath = remember { Path() }
    val tempFillPath = remember { Path() }
    val humidityPath = remember { Path() }
    val humidityFillPath = remember { Path() }
    val dashedEffect = remember { PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f) }
    val humidityDashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(10f, 6f), 0f) }

    // Zero-Path-rebuild left-to-right sweep reveal when switching curve modes
    val curveRevealProgress = remember { Animatable(1f) }
    var hasRenderedInitialCurve by remember { mutableStateOf(false) }
    LaunchedEffect(selectedMode, animationsAllowed) {
        if (!hasRenderedInitialCurve) {
            hasRenderedInitialCurve = true
        } else if (animationsAllowed) {
            curveRevealProgress.snapTo(0.12f)
            curveRevealProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing)
            )
        } else {
            curveRevealProgress.snapTo(1f)
        }
    }

    // Smooth spring-gliding scrubbing cursor index read strictly inside Layer 2's onDrawBehind
    val cursorTarget = (selectedIndex ?: 0).toFloat()
    val animatedCursorIndex = if (animationsAllowed) {
        animateFloatAsState(
            targetValue = cursorTarget,
            animationSpec = spring(dampingRatio = 0.88f, stiffness = 1400f),
            label = "curve_cursor_glide"
        )
    } else {
        rememberUpdatedState(cursorTarget)
    }

    val cardBg = ext.cardBackground
    val cardBorder = ext.cardBorder
    val gridLineColor = ext.divider
    val tickLineColor = ext.textTertiary.copy(alpha = 0.45f)
    val cursorLineColor = ext.textPrimary.copy(alpha = 0.55f)
    val dotHaloBg = if (ext.isDark) Color.White else Color(0xFF0F172A)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .liquidGlassCard(
                backgroundColor = cardBg,
                borderColor = cardBorder,
                isDark = ext.isDark,
                cornerRadius = 22.dp
            )
            .testTag("weather_curves_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            // Header Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(ext.accentCyan.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoGraph,
                            contentDescription = tr("Courbes prévisionnelles", "Forecast charts"),
                            tint = ext.accentCyan,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = tr("Courbes des Prochaines 24 Heures", "Next 24-Hour Trends"),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp
                            ),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = tr(
                                "Modèle ${activeSource.localizedShortName()} (${activeSource.localizedResolution()}) • Glissez pour explorer",
                                "${activeSource.localizedShortName()} (${activeSource.localizedResolution()}) • Drag chart to inspect"
                            ),
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // REPERES VISUELS / LEGENDE INTERACTIVE (Toucher un repère isole ou rétablit la vue combinée)
            val humidityLabelColor = if (ext.isDark) HUMIDITY_COLOR else HUMIDITY_COLOR_LIGHT
            val rainLabelColor = if (ext.isDark) RAIN_BAR_COLOR else Color(0xFF1D4ED8)
            val thermalLegendBrush = remember {
                Brush.horizontalGradient(WeatherCurvesMath.THERMAL_LEGEND_COLORS)
            }
            val legendChips: @Composable () -> Unit = {
                // Repère Température (Dégradé thermique 7 nuances)
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(7.dp))
                        .clickable {
                            PremiumHaptics.tick(view)
                            selectedMode = if (selectedMode == CurveMode.TEMPERATURE) CurveMode.COMBINED else CurveMode.TEMPERATURE
                        }
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .width(14.dp)
                            .height(3.5.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(thermalLegendBrush)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    AutoResizedText(
                        text = tr("Température (${units.temperature.symbol})", "Temperature (${units.temperature.symbol})"),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp
                        ),
                        minFontSize = 8.5.sp,
                        color = ext.accentAmber,
                        maxLines = 1,
                        softWrap = false
                    )
                }

                // Repère Humidité (Violet / Lavande pointillé en vue combinée)
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(7.dp))
                        .clickable {
                            PremiumHaptics.tick(view)
                            selectedMode = if (selectedMode == CurveMode.HUMIDITY) CurveMode.COMBINED else CurveMode.HUMIDITY
                        }
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .width(5.dp)
                                .height(3.dp)
                                .clip(RoundedCornerShape(1.5.dp))
                                .background(humidityLabelColor)
                        )
                        Box(
                            modifier = Modifier
                                .width(5.dp)
                                .height(3.dp)
                                .clip(RoundedCornerShape(1.5.dp))
                                .background(humidityLabelColor)
                        )
                    }
                    Spacer(modifier = Modifier.width(5.dp))
                    AutoResizedText(
                        text = tr("Humidité (%)", "Humidity (%)"),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp
                        ),
                        minFontSize = 8.5.sp,
                        color = humidityLabelColor,
                        maxLines = 1,
                        softWrap = false
                    )
                }

                // Repère Pluie (Histogramme bleu azur)
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(7.dp))
                        .clickable {
                            PremiumHaptics.tick(view)
                            selectedMode = if (selectedMode == CurveMode.PRECIPITATION) CurveMode.COMBINED else CurveMode.PRECIPITATION
                        }
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(rainLabelColor)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    AutoResizedText(
                        text = tr("Pluie (%)", "Rain (%)"),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp
                        ),
                        minFontSize = 8.5.sp,
                        color = rainLabelColor,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
            if (isLargeFont) {
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(ext.subtleSurface)
                        .border(1.dp, ext.cardBorder, RoundedCornerShape(12.dp))
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    legendChips()
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(ext.subtleSurface)
                        .border(1.dp, ext.cardBorder, RoundedCornerShape(10.dp))
                        .padding(horizontal = 6.dp, vertical = 3.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    legendChips()
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Mode Selector Tabs — Apple iOS 26 hold-and-drag Liquid Glass bar
            val modes = remember { CurveMode.entries }
            LiquidGlassSegmentedBar(
                items = modes,
                selectedIndex = selectedMode.ordinal,
                onSelect = { idx ->
                    modes.getOrNull(idx)?.let { selectedMode = it }
                },
                cornerRadius = 13.dp,
                innerCornerRadius = 11.dp,
                trackPadding = 3.dp,
                itemSpacing = 5.dp,
                itemMinHeight = 32.dp,
                activeColorForIndex = { idx ->
                    when (modes.getOrNull(idx)) {
                        CurveMode.TEMPERATURE -> WeatherAmber
                        CurveMode.HUMIDITY -> humidityLabelColor
                        CurveMode.PRECIPITATION -> RAIN_BAR_COLOR
                        else -> Color(0xFF818CF8)
                    }
                },
                drawIdleSlotBorders = true,
                onInteractionChange = latestOnInteractionChange,
                itemTestTag = { _, mode -> "curve_mode_${mode.name.lowercase()}" }
            ) { _, mode, isHighlighted ->
                val activeAccent = when (mode) {
                    CurveMode.TEMPERATURE -> WeatherAmber
                    CurveMode.HUMIDITY -> humidityLabelColor
                    CurveMode.PRECIPITATION -> RAIN_BAR_COLOR
                    CurveMode.COMBINED -> Color(0xFF818CF8)
                }
                AutoResizedText(
                    text = mode.localizedLabel(),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = if (isHighlighted) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 10.sp,
                        letterSpacing = (-0.15).sp
                    ),
                    minFontSize = 8.5.sp,
                    color = if (isHighlighted) activeAccent.readableOnSurface(ext.isDark) else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 2.dp)
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Interactive Scrubbing Tooltip Card (Haptic-synced, displays Temp, Humidity, Rain %/mm & Wind)
            val item = activeItem
            if (item != null) {
                val isScrubbing = selectedIndex != null
                val tooltipBg = if (isScrubbing) ext.accentCyan.copy(alpha = if (ext.isDark) 0.14f else 0.10f) else ext.subtleSurface
                val tooltipBorder = if (isScrubbing) ext.accentCyan.copy(alpha = 0.58f) else ext.cardBorder
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .drawWithCache {
                            val cr = CornerRadius(12.dp.toPx())
                            val sw = 1.dp.toPx()
                            val hs = sw / 2f
                            val borderTopLeft = Offset(hs, hs)
                            val borderSize = Size(size.width - sw, size.height - sw)
                            val borderStroke = Stroke(width = sw)
                            onDrawBehind {
                                drawRoundRect(color = tooltipBg, cornerRadius = cr)
                                drawRoundRect(
                                    color = tooltipBorder,
                                    topLeft = borderTopLeft,
                                    size = borderSize,
                                    cornerRadius = cr,
                                    style = borderStroke
                                )
                            }
                        }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                        .testTag("curves_scrub_tooltip"),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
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
                                weatherCode = item.weatherCode,
                                isDay = item.isDay,
                                size = 20.dp,
                                animated = false
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            val localizedItemHour = WeatherFormatters.formatLocalizedHour(item.hourLabel)
                            Text(
                                text = if (!isScrubbing) tr("Actuel ($localizedItemHour)", "Now ($localizedItemHour)") else localizedItemHour,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.5.sp
                                ),
                                color = if (isScrubbing) ext.accentCyan else ext.textPrimary,
                                maxLines = 1,
                                softWrap = false
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            AutoResizedText(
                                text = WeatherFormatters.getWeatherDescription(item.weatherCode, item.isDay),
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 10.5.sp),
                                minFontSize = 8.5.sp,
                                color = ext.textSecondary,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        if (isScrubbing) {
                            Spacer(modifier = Modifier.width(4.dp))
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .clickable { selectedIndex = null }
                                    .testTag("curves_scrub_reset_button"),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .background(ext.cardBackground),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = tr("Revenir à l'heure actuelle", "Reset to current hour"),
                                        tint = ext.textSecondary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Detailed metrics strip: Temp • Humidity • Rain (% + mm) • Wind
                    val activeTempColor = WeatherCurvesMath.thermalColorForTempC(item.temperature).readableOnSurface(ext.isDark)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.DeviceThermostat,
                                contentDescription = null,
                                tint = activeTempColor,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(modifier = Modifier.width(2.dp))
                            Text(
                                text = WeatherFormatters.formatTemperature(item.temperature, units.temperature),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.5.sp,
                                    color = activeTempColor
                                )
                            )
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.Opacity,
                                contentDescription = null,
                                tint = humidityLabelColor,
                                modifier = Modifier.size(12.dp)
                            )
                            Spacer(modifier = Modifier.width(2.dp))
                            Text(
                                text = "${item.humidity}%",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp,
                                    color = humidityLabelColor
                                )
                            )
                        }

                        val rainColor = RAIN_BAR_COLOR.readableOnSurface(ext.isDark)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.WaterDrop,
                                contentDescription = null,
                                tint = rainColor,
                                modifier = Modifier.size(12.dp)
                            )
                            Spacer(modifier = Modifier.width(2.dp))
                            val rainLabel = WeatherCurvesMath.formatRainLabel(
                                probability = item.precipitationProbability,
                                amountMm = item.precipitationAmount,
                                isEn = isEn
                            )
                            Text(
                                text = rainLabel,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp,
                                    color = rainColor
                                ),
                                maxLines = 1,
                                softWrap = false
                            )
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.Air,
                                contentDescription = null,
                                tint = ext.accentCyan,
                                modifier = Modifier.size(12.dp)
                            )
                            Spacer(modifier = Modifier.width(2.dp))
                            Text(
                                text = WeatherFormatters.formatWindSpeed(item.windSpeed, units.windSpeed),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp,
                                    color = ext.accentCyan
                                ),
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Main Interactive Bezier Curves Box:
            // Layer 1 (Static cached curves & histogram) is completely decoupled from Layer 2 (Tactile scrubbing cursor overlay)
            // so dragging the finger across the 24h chart never invalidates or redraws the Bezier curves!
            val minTempFmt = WeatherFormatters.formatTemperature(minTemp, units.temperature)
            val maxTempFmt = WeatherFormatters.formatTemperature(maxTemp, units.temperature)
            val chartSummaryDesc = tr(
                "Graphique 24 heures : température entre $minTempFmt et $maxTempFmt, humidité jusqu'à $maxHumidity %, pluie max $maxPrecipProb %.",
                "24-hour chart: temperature from $minTempFmt to $maxTempFmt, humidity up to $maxHumidity%, max rain chance $maxPrecipProb%."
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(180.dp)
                    .semantics {
                        contentDescription = chartSummaryDesc
                    }
                    .onSizeChanged { chartSize = it }
                    .pointerInput(Unit) {
                        detectTapGestures { offset ->
                            val points = latestData24h
                            if (points.isNotEmpty()) {
                                val idx = WeatherCurvesMath.resolveIndexFromX(
                                    x = offset.x,
                                    canvasWidth = size.width.toFloat(),
                                    padLeft = 44.dp.toPx(),
                                    padRight = 44.dp.toPx(),
                                    pointCount = points.size
                                )
                                selectedIndex = if (selectedIndex == idx) null else idx
                                PremiumHaptics.tick(view)
                            }
                        }
                    }
                    .pointerInput(Unit) {
                        try {
                            detectHorizontalDragGestures(
                                onDragStart = { startOffset ->
                                    val points = latestData24h
                                    if (points.isNotEmpty()) {
                                        latestOnInteractionChange(true)
                                        val idx = WeatherCurvesMath.resolveIndexFromX(
                                            x = startOffset.x,
                                            canvasWidth = size.width.toFloat(),
                                            padLeft = 44.dp.toPx(),
                                            padRight = 44.dp.toPx(),
                                            pointCount = points.size
                                        )
                                        if (selectedIndex != idx) {
                                            selectedIndex = idx
                                            PremiumHaptics.tick(view)
                                        }
                                    }
                                },
                                onDragEnd = { latestOnInteractionChange(false) },
                                onDragCancel = { latestOnInteractionChange(false) },
                                onHorizontalDrag = { change, _ ->
                                    val points = latestData24h
                                    if (points.isNotEmpty()) {
                                        change.consume()
                                        val idx = WeatherCurvesMath.resolveIndexFromX(
                                            x = change.position.x,
                                            canvasWidth = size.width.toFloat(),
                                            padLeft = 44.dp.toPx(),
                                            padRight = 44.dp.toPx(),
                                            pointCount = points.size
                                        )
                                        if (selectedIndex != idx) {
                                            selectedIndex = idx
                                            PremiumHaptics.tick(view)
                                        }
                                    }
                                }
                            )
                        } finally {
                            latestOnInteractionChange(false)
                        }
                    }
                    .testTag("curves_canvas_box")
            ) {
                // LAYER 1: Static 24h Bezier Curves, Histogram & Grid (Rendered ONCE per data24h or selectedMode change)
                Spacer(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp)
                        .graphicsLayer()
                        .drawWithCache {
                            val w = size.width
                            val h = size.height - 24.dp.toPx()
                            val count = data24h.size

                            val padLeft = 44.dp.toPx()
                            val padRight = 44.dp.toPx()
                            val padTop = 20.dp.toPx()
                            val padBottom = 20.dp.toPx()

                            val innerW = (w - padLeft - padRight).coerceAtLeast(1f)
                            val innerH = (h - padTop - padBottom).coerceAtLeast(1f)
                            val baselineY = padTop + innerH

                            val stepX = if (count >= 2) innerW / (count - 1) else innerW
                            fun getX(i: Int): Float = padLeft + i * stepX

                            // Pre-build Bezier paths once per data24h or canvas size change inside drawWithCache
                            WeatherCurvesMath.populateCubicPaths(
                                data = data24h,
                                axis = axis,
                                padLeft = padLeft,
                                padTop = padTop,
                                innerH = innerH,
                                stepX = stepX,
                                baselineY = baselineY,
                                humidityPath = humidityPath,
                                humidityFillPath = humidityFillPath,
                                precipPath = precipPath,
                                precipFillPath = precipFillPath,
                                tempPath = tempPath,
                                tempFillPath = tempFillPath
                            )

                            val humidityBrush = Brush.verticalGradient(
                                colors = HUMIDITY_FILL_COLORS,
                                startY = padTop,
                                endY = baselineY
                            )
                            val precipBrush = Brush.verticalGradient(
                                colors = PRECIP_FILL_COLORS,
                                startY = padTop,
                                endY = baselineY
                            )
                            val tempStrokeStops = WeatherCurvesMath.buildThermalGradientStops(axis, steps = 8)
                            val tempFillStops = Array(tempStrokeStops.size) { i ->
                                val (frac, color) = tempStrokeStops[i]
                                frac to color.copy(alpha = 0.42f * (1f - frac) + 0.02f * frac)
                            }
                            val tempSubtleFillStops = Array(tempStrokeStops.size) { i ->
                                val (frac, color) = tempStrokeStops[i]
                                frac to color.copy(alpha = 0.22f * (1f - frac) + 0.01f * frac)
                            }
                            val tempBrush = Brush.verticalGradient(
                                colorStops = tempFillStops,
                                startY = padTop,
                                endY = baselineY
                            )
                            val tempBrushSubtle = Brush.verticalGradient(
                                colorStops = tempSubtleFillStops,
                                startY = padTop,
                                endY = baselineY
                            )
                            val tempStrokeBrush = Brush.verticalGradient(
                                colorStops = tempStrokeStops,
                                startY = padTop,
                                endY = baselineY
                            )

                            val humidityStrokePrimary = Stroke(width = 2.8.dp.toPx(), cap = StrokeCap.Round)
                            val humidityStrokeCombined = Stroke(
                                width = 2.0.dp.toPx(),
                                cap = StrokeCap.Round,
                                pathEffect = humidityDashEffect
                            )
                            val precipStroke = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
                            val tempStrokePrimary = Stroke(width = 3.2.dp.toPx(), cap = StrokeCap.Round)
                            val tempStrokeCombined = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round)

                            val barWidth = (stepX * 0.56f).coerceIn(4.dp.toPx(), 10.dp.toPx())
                            val barCorner = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                            val capCorner = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                            val capMaxH = 2.dp.toPx()
                            val gridLinePad = 6.dp.toPx()
                            val gridStrokeW = 1.dp.toPx()
                            val tickStrokeW = 1.5.dp.toPx()
                            val tickLen = 4.dp.toPx()
                            val mode = selectedMode

                            onDrawBehind {
                                if (count < 2) return@onDrawBehind

                                // 1. Repères de grille horizontaux
                                for (fraction in GRID_FRACTIONS) {
                                    val y = padTop + innerH * fraction
                                    drawLine(
                                        color = gridLineColor,
                                        start = Offset(padLeft - gridLinePad, y),
                                        end = Offset(w - padRight + gridLinePad, y),
                                        strokeWidth = gridStrokeW,
                                        pathEffect = dashedEffect
                                    )
                                }

                                // 2–5. Hardware clipRect progressive sweep when switching modes (0 Path rebuilds!)
                                val revealRight = padLeft - barWidth + (innerW + 2f * barWidth) * curveRevealProgress.value
                                clipRect(
                                    left = 0f,
                                    top = 0f,
                                    right = revealRight.coerceAtMost(w),
                                    bottom = size.height
                                ) {
                                    // 2. Precipitation Histogram Bars in COMBINED & PRECIPITATION modes
                                    if (mode == CurveMode.COMBINED || mode == CurveMode.PRECIPITATION) {
                                        for (i in 0 until count) {
                                            val prob = data24h[i].precipitationProbability
                                            if (prob > 0) {
                                                val x = getX(i)
                                                val barH = (prob / 100f).coerceIn(0.03f, 1f) * innerH
                                                drawRoundRect(
                                                    color = RAIN_BAR_COLOR.copy(alpha = 0.30f),
                                                    topLeft = Offset(x - barWidth / 2f, baselineY - barH),
                                                    size = Size(barWidth, barH),
                                                    cornerRadius = barCorner
                                                )
                                                drawRoundRect(
                                                    color = RAIN_BAR_COLOR,
                                                    topLeft = Offset(x - barWidth / 2f, baselineY - barH),
                                                    size = Size(barWidth, capMaxH.coerceAtMost(barH)),
                                                    cornerRadius = capCorner
                                                )
                                            }
                                        }
                                    }

                                    // 3. Humidité Curve (Violet/Lavande pointillé en vue combinée, plein en vue dédiée)
                                    if (mode == CurveMode.HUMIDITY || mode == CurveMode.COMBINED) {
                                        if (mode == CurveMode.HUMIDITY) {
                                            drawPath(path = humidityFillPath, brush = humidityBrush)
                                        }
                                        drawPath(
                                            path = humidityPath,
                                            color = humidityLabelColor,
                                            style = if (mode == CurveMode.HUMIDITY) humidityStrokePrimary else humidityStrokeCombined
                                        )
                                    }

                                    // 4. Precipitation Curve (in dedicated PRECIPITATION mode)
                                    if (mode == CurveMode.PRECIPITATION) {
                                        drawPath(path = precipFillPath, brush = precipBrush)
                                        drawPath(path = precipPath, color = RAIN_BAR_COLOR, style = precipStroke)
                                    }

                                    // 5. Temperature Curve with 7-stop Thermal Gradient (Deep Blue -> Sky -> Green -> Gold -> Orange -> Red)
                                    if (mode == CurveMode.TEMPERATURE || mode == CurveMode.COMBINED) {
                                        drawPath(
                                            path = tempFillPath,
                                            brush = if (mode == CurveMode.TEMPERATURE) tempBrush else tempBrushSubtle
                                        )
                                        drawPath(
                                            path = tempPath,
                                            brush = tempStrokeBrush,
                                            style = if (mode == CurveMode.TEMPERATURE) tempStrokePrimary else tempStrokeCombined
                                        )
                                    }
                                }

                                // 6. Time axis ticks (aligned with bottom xLabelIndices including final point if < 25)
                                for (idx in 0 until count step 4) {
                                    val x = getX(idx)
                                    drawLine(
                                        color = tickLineColor,
                                        start = Offset(x, baselineY),
                                        end = Offset(x, baselineY + tickLen),
                                        strokeWidth = tickStrokeW
                                    )
                                }
                                if (count > 1 && (count - 1) % 4 != 0) {
                                    val x = getX(count - 1)
                                    drawLine(
                                        color = tickLineColor,
                                        start = Offset(x, baselineY),
                                        end = Offset(x, baselineY + tickLen),
                                        strokeWidth = tickStrokeW
                                    )
                                }
                            }
                        }
                )

                // LAYER 2: Independent Spring-Gliding Tactile Scrubbing Cursor Overlay
                Spacer(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp)
                        .drawWithCache {
                            val w = size.width
                            val h = size.height - 24.dp.toPx()
                            val count = data24h.size
                            val padLeft = 44.dp.toPx()
                            val padRight = 44.dp.toPx()
                            val padTop = 20.dp.toPx()
                            val padBottom = 20.dp.toPx()
                            val innerW = (w - padLeft - padRight).coerceAtLeast(1f)
                            val innerH = (h - padTop - padBottom).coerceAtLeast(1f)
                            val baselineY = padTop + innerH
                            val stepX = if (count >= 2) innerW / (count - 1) else innerW

                            val cursorStrokeW = 1.5.dp.toPx()
                            val haloDotR = 8.5.dp.toPx()
                            val outerDotR = 5.dp.toPx()
                            val innerDotR = 3.5.dp.toPx()
                            val humidityHaloColor = humidityLabelColor.copy(alpha = 0.25f)
                            val rainHaloColor = RAIN_BAR_COLOR.copy(alpha = 0.25f)

                            onDrawBehind {
                                val activeIdx = selectedIndex
                                if (activeIdx != null && activeIdx in 0 until count) {
                                    val smoothIdx = animatedCursorIndex.value.coerceIn(0f, (count - 1).coerceAtLeast(0).toFloat())
                                    val exactX = padLeft + smoothIdx * stepX

                                    drawLine(
                                        color = cursorLineColor,
                                        start = Offset(exactX, padTop),
                                        end = Offset(exactX, baselineY),
                                        strokeWidth = cursorStrokeW,
                                        pathEffect = dashedEffect
                                    )

                                    if (selectedMode == CurveMode.TEMPERATURE || selectedMode == CurveMode.COMBINED) {
                                        val ptY = WeatherCurvesMath.interpolateTempY(data24h, smoothIdx, axis, padTop, innerH)
                                        val dotTempColor = WeatherCurvesMath.thermalColorForTempC(data24h[activeIdx].temperature)
                                            .readableOnSurface(ext.isDark)
                                        drawCircle(color = dotTempColor.copy(alpha = 0.25f), radius = haloDotR, center = Offset(exactX, ptY))
                                        drawCircle(color = dotHaloBg, radius = outerDotR, center = Offset(exactX, ptY))
                                        drawCircle(color = dotTempColor, radius = innerDotR, center = Offset(exactX, ptY))
                                    }
                                    if (selectedMode == CurveMode.HUMIDITY || selectedMode == CurveMode.COMBINED) {
                                        val ptY = WeatherCurvesMath.interpolateHumidityY(data24h, smoothIdx, padTop, innerH)
                                        drawCircle(color = humidityHaloColor, radius = haloDotR, center = Offset(exactX, ptY))
                                        drawCircle(color = dotHaloBg, radius = outerDotR, center = Offset(exactX, ptY))
                                        drawCircle(color = humidityLabelColor, radius = innerDotR, center = Offset(exactX, ptY))
                                    }
                                    if (selectedMode == CurveMode.PRECIPITATION) {
                                        val ptY = WeatherCurvesMath.interpolatePrecipY(data24h, smoothIdx, padTop, innerH)
                                        drawCircle(color = rainHaloColor, radius = haloDotR, center = Offset(exactX, ptY))
                                        drawCircle(color = dotHaloBg, radius = outerDotR, center = Offset(exactX, ptY))
                                        drawCircle(color = RAIN_BAR_COLOR, radius = innerDotR, center = Offset(exactX, ptY))
                                    }
                                }
                            }
                        }
                )

                // Edge-clamped magnetic inspection bubble tracking active cursor
                val magnetIdx = selectedIndex
                val magnetItem = if (magnetIdx != null) data24h.getOrNull(magnetIdx) else null
                if (magnetItem != null && magnetIdx != null) {
                    val tempMagnetStr = WeatherFormatters.formatTemperature(magnetItem.temperature, units.temperature)
                    val padLeftPx = with(density) { 44.dp.toPx() }
                    val padRightPx = with(density) { 44.dp.toPx() }
                    val edgePadPx = with(density) { 4.dp.toPx() }
                    val count = data24h.size
                    Row(
                        modifier = Modifier
                            .onSizeChanged { magnetBubbleSize = it }
                            .graphicsLayer {
                                val innerW = (chartSize.width - padLeftPx - padRightPx).coerceAtLeast(1f)
                                val stepX = if (count >= 2) innerW / (count - 1) else innerW
                                val smoothIdx = animatedCursorIndex.value.coerceIn(0f, (count - 1).coerceAtLeast(0).toFloat())
                                val cursorX = padLeftPx + smoothIdx * stepX
                                val bW = magnetBubbleSize.width.toFloat().coerceAtLeast(1f)
                                val maxX = (chartSize.width - bW - edgePadPx).coerceAtLeast(edgePadPx)
                                translationX = (cursorX - bW * 0.5f).coerceIn(edgePadPx, maxX)
                                translationY = 2.dp.toPx()
                            }
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (ext.isDark) Color(0xEC0F2740) else Color(0xF5FFFFFF))
                            .border(1.dp, ext.accentCyan.copy(alpha = 0.60f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                            .testTag("curves_magnetic_bubble"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = WeatherFormatters.formatLocalizedHour(magnetItem.hourLabel),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 9.5.sp),
                            color = ext.accentCyan,
                            maxLines = 1,
                            softWrap = false
                        )
                        Text(
                            text = tempMagnetStr,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 9.5.sp),
                            color = WeatherCurvesMath.thermalColorForTempC(magnetItem.temperature).readableOnSurface(ext.isDark),
                            maxLines = 1,
                            softWrap = false
                        )
                        Text(
                            text = "${magnetItem.precipitationProbability}%",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold, fontSize = 9.sp),
                            color = RAIN_BAR_COLOR.readableOnSurface(ext.isDark),
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                // Time labels (step 6 in EN or large font to prevent overlap, step 4 otherwise)
                val xStep = if (isEn || isLargeFont) 6 else 4
                val xLabelIndices = remember(data24h.size, xStep) {
                    WeatherCurvesMath.buildXLabelIndices(data24h.size, xStep)
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .padding(start = 44.dp, end = 44.dp, bottom = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    xLabelIndices.forEach { idx ->
                        Text(
                            text = WeatherFormatters.formatLocalizedHour(data24h[idx].hourLabel),
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }

                // Left Y-Axis Scale Indicator (aligned with canvas padTop=20dp..baseline=136dp)
                Column(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = 4.dp, top = 14.dp, bottom = 38.dp)
                        .height(128.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = WeatherFormatters.formatTemperature(axisMaxTemp, units.temperature),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 9.5.sp
                        ),
                        color = ext.accentAmber
                    )
                    Text(
                        text = WeatherFormatters.formatTemperature(axisCenterTemp, units.temperature),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Normal,
                            fontSize = 8.5.sp
                        ),
                        color = ext.accentAmber.copy(alpha = 0.85f)
                    )
                    Text(
                        text = WeatherFormatters.formatTemperature(axisMinTemp, units.temperature),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 9.5.sp
                        ),
                        color = ext.accentAmber
                    )
                }

                // Right Y-Axis Scale Indicator (% - aligned with canvas padTop=20dp..baseline=136dp)
                Column(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(end = 4.dp, top = 14.dp, bottom = 38.dp)
                        .height(128.dp),
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "100%",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 9.5.sp
                        ),
                        color = ext.accentCyan
                    )
                    Text(
                        text = "50%",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Normal,
                            fontSize = 8.5.sp
                        ),
                        color = ext.accentCyan.copy(alpha = 0.85f)
                    )
                    Text(
                        text = "0%",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 9.5.sp
                        ),
                        color = ext.accentCyan
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Footer Highlights
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(ext.subtleSurface)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceAround
            ) {
                MetricHighlight(
                    label = tr("Températures", "Temperatures"),
                    value = tr(
                        "${WeatherFormatters.formatTemperature(minTemp, units.temperature, showUnitSymbol = false)} à ${WeatherFormatters.formatTemperature(maxTemp, units.temperature, showUnitSymbol = true)}",
                        "${WeatherFormatters.formatTemperature(minTemp, units.temperature, showUnitSymbol = false)} to ${WeatherFormatters.formatTemperature(maxTemp, units.temperature, showUnitSymbol = true)}"
                    ),
                    accent = ext.accentAmber
                )
                Box(modifier = Modifier.width(1.dp).height(24.dp).background(ext.divider))
                MetricHighlight(
                    label = tr("Humidité", "Humidity"),
                    value = "$minHumidity% - $maxHumidity%",
                    accent = humidityLabelColor
                )
                Box(modifier = Modifier.width(1.dp).height(24.dp).background(ext.divider))
                MetricHighlight(
                    label = tr("Risque pluie max", "Peak rain chance"),
                    value = "$maxPrecipProb%",
                    accent = RAIN_BAR_COLOR.readableOnSurface(ext.isDark)
                )
            }
        }
    }
}

@Composable
private fun MetricHighlight(
    label: String,
    value: String,
    accent: Color
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            softWrap = false
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            color = accent,
            maxLines = 1,
            softWrap = false
        )
    }
}
