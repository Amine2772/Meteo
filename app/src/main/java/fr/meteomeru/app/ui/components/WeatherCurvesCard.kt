package fr.meteomeru.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoGraph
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.meteomeru.app.data.model.HourlyForecast
import fr.meteomeru.app.data.model.ModelConsensusSummary
import fr.meteomeru.app.data.model.WeatherSource
import fr.meteomeru.app.ui.theme.LocalExtendedColors
import fr.meteomeru.app.ui.theme.LocalWeatherUnits
import fr.meteomeru.app.ui.theme.WeatherAmber
import fr.meteomeru.app.ui.theme.isExpertTerminology
import fr.meteomeru.app.ui.theme.readableOnSurface
import fr.meteomeru.app.ui.util.LiquidGlassSegmentedBar
import fr.meteomeru.app.ui.util.liquidGlassCard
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

@Composable
fun WeatherCurvesCard(
    hourly: List<HourlyForecast>,
    activeSource: WeatherSource = WeatherSource.AROME_HD,
    timeTravelHourIndex: Int? = null,
    onInteractionActiveChange: (Boolean) -> Unit = {},
    modelComparison: ModelConsensusSummary? = null,
    isLoadingComparison: Boolean = false,
    onRequestCompare: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val ext = LocalExtendedColors.current
    val units = LocalWeatherUnits.current
    val density = LocalDensity.current
    val isEn = isEnglish()
    val isExpert = isExpertTerminology()
    val isLargeFont = density.fontScale >= 1.3f
    val animationsAllowed = rememberAreAnimationsAllowed()
    val latestOnInteractionChange by rememberUpdatedState(onInteractionActiveChange)
    // Take 25 points (H to H+24 inclusive) so the 7 X-axis ticks (0, 4, 8, 12, 16, 20, 24) have 100% regular 4-hour intervals
    val data24h = remember(hourly) {
        if (hourly.size <= 25) hourly else hourly.take(25)
    }
    DisposableEffect(data24h) {
        onDispose { latestOnInteractionChange(false) }
    }
    if (data24h.isEmpty()) return

    var selectedMode by remember { mutableStateOf(CurveMode.COMBINED) }
    var selectedIndex by remember { mutableStateOf<Int?>(null) }
    var syncedFromTimeTravel by remember { mutableStateOf(false) }
    var showModelOverlay by remember(modelComparison?.cityId) { mutableStateOf(true) }
    val hasEnvelope = modelComparison != null &&
        modelComparison.hourlyEnvelope.size >= 2 &&
        modelComparison.modelHourlyCurves.size >= 2
    val overlayActive = hasEnvelope && showModelOverlay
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
    val axis = remember(stats, overlayActive, modelComparison?.hourlyEnvelope) {
        if (overlayActive) {
            WeatherCurvesMath.computeAxisBoundsWithEnvelope(stats, modelComparison.hourlyEnvelope)
        } else {
            WeatherCurvesMath.computeAxisBounds(stats)
        }
    }
    val activeItem = remember(data24h, selectedIndex) {
        selectedIndex?.let { data24h.getOrNull(it) } ?: data24h.firstOrNull()
    }
    val activeEnvelopePoint = remember(overlayActive, modelComparison?.hourlyEnvelope, selectedIndex) {
        if (overlayActive) {
            modelComparison.hourlyEnvelope.getOrNull(selectedIndex ?: 0)
        } else {
            null
        }
    }

    // Zero-Path-rebuild left-to-right sweep reveal when switching curve modes
    val curveRevealProgress = remember { Animatable(1f) }
    var hasRenderedInitialCurve by remember { mutableStateOf(false) }
    LaunchedEffect(selectedMode, animationsAllowed) {
        if (!hasRenderedInitialCurve) {
            hasRenderedInitialCurve = true
        } else if (animationsAllowed) {
            curveRevealProgress.snapTo(0.0f)
            curveRevealProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 380, easing = FastOutSlowInEasing)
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

    val humidityLabelColor = if (ext.isDark) CURVES_HUMIDITY_COLOR else CURVES_HUMIDITY_COLOR_LIGHT
    val rainLabelColor = if (ext.isDark) CURVES_RAIN_BAR_COLOR else Color(0xFF1D4ED8)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .liquidGlassCard(
                backgroundColor = ext.cardBackground,
                borderColor = ext.cardBorder,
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

            WeatherCurvesConfidenceBanner(
                modelComparison = modelComparison,
                isLoadingComparison = isLoadingComparison,
                showModelOverlay = showModelOverlay,
                onToggleModelOverlay = { showModelOverlay = !showModelOverlay },
                onRequestCompare = onRequestCompare,
                isExpert = isExpert
            )

            Spacer(modifier = Modifier.height(8.dp))

            WeatherCurvesLegendBar(
                selectedMode = selectedMode,
                onSelectMode = { selectedMode = it },
                humidityLabelColor = humidityLabelColor,
                rainLabelColor = rainLabelColor,
                isLargeFont = isLargeFont,
                units = units
            )

            if (overlayActive && selectedMode != CurveMode.HUMIDITY) {
                Spacer(modifier = Modifier.height(6.dp))
                WeatherCurvesModelsLegend(
                    curves = modelComparison.modelHourlyCurves,
                    selectedMode = selectedMode
                )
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
                        CurveMode.PRECIPITATION -> CURVES_RAIN_BAR_COLOR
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
                    CurveMode.PRECIPITATION -> CURVES_RAIN_BAR_COLOR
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
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 2.dp)
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            activeItem?.let { item ->
                WeatherCurvesScrubTooltip(
                    item = item,
                    isScrubbing = selectedIndex != null,
                    onResetScrub = { selectedIndex = null },
                    humidityLabelColor = humidityLabelColor,
                    isEn = isEn,
                    units = units,
                    envelopePoint = activeEnvelopePoint,
                    selectedMode = selectedMode
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            WeatherCurvesChartCanvas(
                data24h = data24h,
                axis = axis,
                minTemp = stats.minTemp,
                maxTemp = stats.maxTemp,
                maxHumidity = stats.maxHumidity,
                maxPrecipProb = stats.maxPrecipProb,
                selectedMode = selectedMode,
                selectedIndex = selectedIndex,
                onSelectedIndexChange = { selectedIndex = it },
                onInteractionActiveChange = latestOnInteractionChange,
                curveRevealProgressProvider = { curveRevealProgress.value },
                animatedCursorIndex = animatedCursorIndex,
                humidityLabelColor = humidityLabelColor,
                isEn = isEn,
                isLargeFont = isLargeFont,
                units = units,
                modelEnvelope = modelComparison?.hourlyEnvelope.orEmpty(),
                modelCurves = modelComparison?.modelHourlyCurves.orEmpty(),
                showModelOverlay = overlayActive
            )

            Spacer(modifier = Modifier.height(14.dp))

            WeatherCurvesFooterSummary(
                minTemp = stats.minTemp,
                maxTemp = stats.maxTemp,
                minHumidity = stats.minHumidity,
                maxHumidity = stats.maxHumidity,
                maxPrecipProb = stats.maxPrecipProb,
                humidityLabelColor = humidityLabelColor,
                units = units
            )
        }
    }
}
