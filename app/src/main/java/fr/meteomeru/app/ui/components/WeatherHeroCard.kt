package fr.meteomeru.app.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Sensors
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.meteomeru.app.data.api.ClimateArchiveService
import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.data.model.CurrentConditions
import fr.meteomeru.app.data.model.DailyForecast
import fr.meteomeru.app.data.model.WeatherSource
import fr.meteomeru.app.ui.theme.LocalExtendedColors
import fr.meteomeru.app.ui.theme.LocalWeatherUnits
import fr.meteomeru.app.ui.theme.isExpertTerminology
import fr.meteomeru.app.ui.theme.readableOnSurface
import fr.meteomeru.app.ui.theme.term
import fr.meteomeru.app.ui.util.IosMotion
import fr.meteomeru.app.ui.util.WeatherFormatters
import fr.meteomeru.app.ui.util.bounceClick
import fr.meteomeru.app.ui.util.glassSheenSweep
import fr.meteomeru.app.ui.util.rememberAreAnimationsAllowed
import fr.meteomeru.app.util.AppStrings
import fr.meteomeru.app.util.isEnglish
import fr.meteomeru.app.util.tr
import kotlin.math.roundToInt

@Composable
private fun AnimatedHeroTemperatureText(
    temperature: Double,
    fontSize: androidx.compose.ui.unit.TextUnit,
    color: Color,
    modifier: Modifier = Modifier
) {
    val isFiniteTemp = temperature.isFinite()
    val targetTempInt = if (isFiniteTemp) temperature.roundToInt() else null
    val animationsAllowed = rememberAreAnimationsAllowed()
    val heroStyle = MaterialTheme.typography.displayLarge.copy(
        fontSize = fontSize,
        lineHeight = (fontSize.value * 1.08f).sp,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = (-2.5).sp
    )

    if (!animationsAllowed || targetTempInt == null) {
        AutoResizedText(
            text = targetTempInt?.toString() ?: "--",
            style = heroStyle,
            minFontSize = 40.sp,
            color = color,
            maxLines = 1,
            softWrap = false,
            modifier = modifier
        )
    } else {
        AnimatedContent(
            targetState = targetTempInt,
            transitionSpec = {
                IosMotion.rollingNumberTransition(goingUp = targetState >= initialState)
            },
            label = "hero_temp_odometer",
            modifier = modifier
        ) { tempVal ->
            AutoResizedText(
                text = "$tempVal",
                style = heroStyle,
                minFontSize = 40.sp,
                color = color,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
fun WeatherHeroCard(
    current: CurrentConditions,
    todayForecast: DailyForecast?,
    activeSource: WeatherSource,
    lastUpdated: String,
    effects3DEnabled: Boolean = true,
    freezeHeroMotion: Boolean = false,
    city: CityLocation = CityLocation.MERU,
    isGpsPermissionGranted: Boolean = true,
    timeTravelLabel: String? = null,
    onExitTimeTravel: (() -> Unit)? = null,
    onRefresh: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val ext = LocalExtendedColors.current
    val units = LocalWeatherUnits.current
    val haptic = LocalHapticFeedback.current
    val isEn = isEnglish()
    val weatherDesc = remember(current.weatherCode, current.isDay, isEn) {
        WeatherFormatters.getWeatherDescription(current.weatherCode, current.isDay)
    }

    var eggTapCount by remember { mutableIntStateOf(0) }
    var showEggMessage by remember { mutableStateOf(false) }
    var eggMessageText by remember { mutableStateOf("") }

    val iconHaloBrush = remember(current.weatherCode, current.isDay, ext.isDark) {
        val isSunny = (current.weatherCode == 0 || current.weatherCode == 1) && current.isDay
        val haloTint = if (isSunny) ext.accentAmber else ext.accentCyan
        Brush.radialGradient(
            colors = if (ext.isDark) {
                listOf(
                    haloTint.copy(alpha = 0.24f),
                    ext.cardHighlight,
                    Color.Transparent
                )
            } else {
                listOf(
                    haloTint.copy(alpha = 0.18f),
                    Color(0x160F172A),
                    Color.Transparent
                )
            }
        )
    }

    val cardBg = ext.cardBackground
    val cardBorder = ext.cardBorder
    val sheenTop = if (ext.isDark) Color.White.copy(alpha = 0.10f) else Color.White.copy(alpha = 0.55f)
    val sheenBottom = if (ext.isDark) Color.White.copy(alpha = 0.02f) else Color.White.copy(alpha = 0.05f)
    val sweepSheenColor = if (ext.isDark) Color.White.copy(alpha = 0.09f) else Color.White.copy(alpha = 0.34f)

    // One-shot diagonal specular glass sweep strictly on city change or live refresh (0% idle cost)
    val animationsAllowed = rememberAreAnimationsAllowed()
    val glassSweepProgress = remember { Animatable(1f) }
    var hasPlayedInitialSweep by remember { mutableStateOf(false) }
    LaunchedEffect(city.id, lastUpdated, activeSource) {
        if (!hasPlayedInitialSweep) {
            hasPlayedInitialSweep = true
        } else if (animationsAllowed && !freezeHeroMotion) {
            glassSweepProgress.snapTo(0f)
            glassSweepProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 760, easing = FastOutSlowInEasing)
            )
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .drawWithCache {
                val cornerRadius = CornerRadius(28.dp.toPx())
                val strokeWidth = 1.dp.toPx()
                val halfStroke = strokeWidth / 2f
                val borderTopLeft = Offset(halfStroke, halfStroke)
                val borderSize = Size(
                    (size.width - strokeWidth).coerceAtLeast(0f),
                    (size.height - strokeWidth).coerceAtLeast(0f)
                )
                val borderStroke = Stroke(width = strokeWidth)
                val sheenBrush = Brush.verticalGradient(
                    colors = listOf(sheenTop, sheenBottom)
                )
                onDrawBehind {
                    drawRoundRect(color = cardBg, cornerRadius = cornerRadius)
                    drawRoundRect(brush = sheenBrush, cornerRadius = cornerRadius)
                    drawRoundRect(
                        color = cardBorder,
                        topLeft = borderTopLeft,
                        size = borderSize,
                        cornerRadius = cornerRadius,
                        style = borderStroke
                    )
                }
            }
            .glassSheenSweep(
                progressProvider = { glassSweepProgress.value },
                cornerDp = 28.dp,
                sheenColor = sweepSheenColor
            )
            .testTag("weather_hero_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp)
        ) {
            val density = LocalDensity.current
            val screenWidthDp = with(density) { LocalWindowInfo.current.containerSize.width.toDp().value.toInt() }
            val heroIconBoxSize = if (screenWidthDp in 1..359) 92.dp else 112.dp
            val heroIconSize = if (screenWidthDp in 1..359) 74.dp else 90.dp
            val currentFontScale = density.fontScale.coerceAtLeast(1f)
            val tempTargetFontSize = (72f / currentFontScale.coerceAtMost(1.35f)).coerceIn(50f, 72f).sp
            // Header: Location Badge and Model Pill with adaptive Row/Column weights
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(ext.accentCyan.copy(alpha = 0.20f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.LocationOn,
                                contentDescription = tr("Localisation ${city.localizedDisplayName()}", "Location ${city.localizedDisplayName()}"),
                                tint = ext.accentCyan,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AutoResizedText(
                                    text = city.localizedDisplayName(),
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 18.5.sp,
                                        letterSpacing = 0.1.sp
                                    ),
                                    minFontSize = 12.sp,
                                    color = ext.textPrimary,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                val badgeLabel = when {
                                    city.isGps && isGpsPermissionGranted -> "GPS Live"
                                    city.isGps -> tr("Position par défaut", "Default location")
                                    city.postalCode.isNotBlank() -> city.postalCode
                                    else -> ""
                                }
                                if (badgeLabel.isNotBlank()) {
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(ext.pillBackground)
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        Text(
                                            text = badgeLabel,
                                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                            color = ext.textPrimary.copy(alpha = 0.90f),
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                            }
                            val subtitle = remember(city.department, city.region, isEn) {
                                val parts = listOf(city.localizedDepartment().trim(), city.localizedRegion().trim())
                                    .filter { it.isNotBlank() }
                                    .distinctBy { it.lowercase() }
                                parts.joinToString(" • ")
                            }
                            if (subtitle.isNotBlank()) {
                                AutoResizedText(
                                    text = subtitle,
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp),
                                    minFontSize = 9.5.sp,
                                    color = ext.textSecondary,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    // Time-Travel Preview Pill or Model Badge
                    if (timeTravelLabel != null && onExitTimeTravel != null) {
                        Box(
                            modifier = Modifier
                                .heightIn(min = 44.dp)
                                .widthIn(min = 44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onExitTimeTravel()
                                }
                                .testTag("hero_time_travel_badge"),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(ext.accentCyan.copy(alpha = 0.24f))
                                    .border(1.2.dp, ext.accentCyan.copy(alpha = 0.80f), RoundedCornerShape(12.dp))
                                    .padding(horizontal = 10.dp, vertical = 5.dp)
                            ) {
                                Text(
                                    text = "⏱ $timeTravelLabel • ↺",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 10.5.sp
                                    ),
                                    color = ext.accentCyan,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(ext.accentCyan.copy(alpha = 0.16f))
                                .border(1.dp, ext.accentCyan.copy(alpha = 0.42f), RoundedCornerShape(12.dp))
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.Sensors,
                                    contentDescription = tr("Modèle météo", "Weather model"),
                                    tint = ext.accentCyan,
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = activeSource.localizedShortName(),
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 11.5.sp,
                                        letterSpacing = 0.3.sp
                                    ),
                                    color = ext.accentCyan,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                // Hero Center: Majestic Big Temperature & Atmospheric Icon with dynamic resizing
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    val latestCurrent by rememberUpdatedState(current)
                    val latestUnits by rememberUpdatedState(units)
                    val latestCity by rememberUpdatedState(city)
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .pointerInput(Unit) {
                                detectTapGestures(onTap = {
                                    eggTapCount++
                                    if (eggTapCount % 3 == 0) {
                                        val activeTempLabel = WeatherFormatters.formatTemperature(
                                            tempC = latestCurrent.temperature,
                                            unit = latestUnits.temperature,
                                            showUnitSymbol = true
                                        )
                                        val kelvinStr = if (latestCurrent.temperature.isFinite()) {
                                            String.format(AppStrings.locale, "%.1f", latestCurrent.temperature + 273.15)
                                        } else {
                                            "--"
                                        }
                                        val cName = latestCity.localizedDisplayName()
                                        eggMessageText = AppStrings.tr(
                                            "✨ Easter Egg : $activeTempLabel = $kelvinStr K ! Climat optimal à $cName ☕",
                                            "✨ Easter Egg: $activeTempLabel = $kelvinStr K! Prime conditions in $cName ☕"
                                        )
                                        showEggMessage = true
                                    }
                                })
                            }
                    ) {
                        Row(verticalAlignment = Alignment.Top) {
                            AnimatedHeroTemperatureText(
                                temperature = WeatherFormatters.convertTemperature(current.temperature, units.temperature),
                                fontSize = tempTargetFontSize,
                                color = ext.textPrimary,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Text(
                                text = units.temperature.symbol,
                                style = MaterialTheme.typography.headlineMedium.copy(
                                    fontWeight = FontWeight.Light,
                                    fontSize = 26.sp
                                ),
                                color = ext.accentCyan,
                                modifier = Modifier.padding(top = 10.dp),
                                maxLines = 1,
                                softWrap = false
                            )
                        }

                        AutoResizedText(
                            text = weatherDesc,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 17.sp
                            ),
                            minFontSize = 12.5.sp,
                            color = ext.textPrimary,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Spacer(modifier = Modifier.height(4.dp))

                        val feelsAndWind = remember(current.apparentTemperature, current.windSpeed, units, isEn) {
                            val fStr = WeatherFormatters.formatTemperature(current.apparentTemperature, units.temperature)
                            val wStr = WeatherFormatters.formatWindSpeed(current.windSpeed, units.windSpeed)
                            AppStrings.tr("Ressenti $fStr • Vent $wStr", "Feels like $fStr • Wind $wStr")
                        }
                        AutoResizedText(
                            text = feelsAndWind,
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.5.sp),
                            minFontSize = 10.5.sp,
                            color = ext.textSecondary,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    // Modern High-Fidelity 2.5D Weather Icon with static cached halo
                    val heroIconDesc = tr(
                        "Icône météo : $weatherDesc. Toucher pour un message surprise",
                        "Weather icon: $weatherDesc. Tap for a surprise message"
                    )
                    Box(
                        modifier = Modifier
                            .size(heroIconBoxSize)
                            .clip(CircleShape)
                            .background(iconHaloBrush)
                            .border(1.dp, ext.cardBorder, CircleShape)
                            .semantics {
                                contentDescription = heroIconDesc
                            }
                            .bounceClick(pressedScale = 0.94f, role = Role.Button) {
                                val cName = city.localizedDisplayName()
                                eggMessageText = when {
                                    city.id.contains("atlantide") -> AppStrings.tr("🧜‍♂️ Easter Egg : Atlantide retrouvée sous les flots ! Pression sous-marine stable 🌊", "🧜‍♂️ Easter Egg: Atlantis found beneath the waves! Subsea pressure steady 🌊")
                                    city.id.contains("poudlard") -> AppStrings.tr("⚡ Easter Egg : Sortilège Meteojinx Recanto actif sur Poudlard ! 🪄", "⚡ Easter Egg: Meteojinx Recanto spell active over Hogwarts! 🪄")
                                    city.id.contains("polenord") -> AppStrings.tr("🎅 Easter Egg : Les rennes s'entraînent dans la neige polaire ! 🦌✨", "🎅 Easter Egg: Reindeer flight practice underway in the polar snow! 🦌✨")
                                    city.id.contains("meru3000") -> AppStrings.tr("🚀 Easter Egg : Méru An 3000 sous dôme bioclimatique futuriste ! 🛸", "🚀 Easter Egg: Méru Year 3000 beneath a futuristic bioclimatic dome! 🛸")
                                    city.id.contains("paris") -> AppStrings.tr("🗼 Easter Egg : Paris sous les nuages, la Tour Eiffel veille au grain ! 🥐", "🗼 Easter Egg: Above the clouds of Paris, the Eiffel Tower keeps watch! 🥐")
                                    city.id == "city_meru" -> AppStrings.tr("🐚 Easter Egg : Méru est fièrement surnommée la « Capitale de la Nacre » ! ✨", "🐚 Easter Egg: Méru is proudly known as the 'Mother-of-Pearl Capital'! ✨")
                                    else -> AppStrings.tr("✨ Easter Egg : Météo haute précision calculée avec passion pour $cName ! 🌤️", "✨ Easter Egg: High-precision weather crunched with care for $cName! 🌤️")
                                }
                                showEggMessage = true
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        ModernWeatherIcon(
                            weatherCode = current.weatherCode,
                            isDay = current.isDay,
                            size = heroIconSize,
                            animated = effects3DEnabled,
                            freezeMotion = freezeHeroMotion
                        )
                    }
                }

                // Easter egg gentle feedback banner
                AnimatedVisibility(
                    visible = showEggMessage,
                    enter = IosMotion.AccordionEnter,
                    exit = IosMotion.AccordionExit
                ) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 14.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { showEggMessage = false },
                        shape = RoundedCornerShape(14.dp),
                        color = ext.accentCyan.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, ext.accentCyan.copy(alpha = 0.55f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = eggMessageText,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium
                                ),
                                color = ext.textPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = tr("Fermer", "Close"),
                                tint = ext.textSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                // Micro-climat : Détecteur d'Inversion Thermique & Brouillard de Vallée (Vallée de l'Esches ~100m vs Plateau ~200m)
                val isExpert = isExpertTerminology()
                val inversionInfo = remember(current, city, units, isEn, isExpert) {
                    computeThermalInversionTelemetry(current, emptyList(), city, units, isExpert = isExpert)
                }
                if (inversionInfo.isInversionActive) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp)
                            .drawWithCache {
                                val cr = CornerRadius(12.dp.toPx())
                                val bg = inversionInfo.badgeColor.copy(alpha = 0.14f)
                                val border = inversionInfo.badgeColor.copy(alpha = 0.42f)
                                val sw = 1.dp.toPx()
                                val hs = sw / 2f
                                val bTopLeft = Offset(hs, hs)
                                val bSize = Size((size.width - sw).coerceAtLeast(0f), (size.height - sw).coerceAtLeast(0f))
                                val bStroke = Stroke(width = sw)
                                onDrawBehind {
                                    drawRoundRect(color = bg, cornerRadius = cr)
                                    drawRoundRect(
                                        color = border,
                                        topLeft = bTopLeft,
                                        size = bSize,
                                        cornerRadius = cr,
                                        style = bStroke
                                    )
                                }
                            }
                            .padding(horizontal = 11.dp, vertical = 7.dp)
                            .testTag("hero_thermal_inversion_badge"),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            AutoResizedText(
                                text = inversionInfo.statusTitle,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp
                                ),
                                minFontSize = 9.sp,
                                color = inversionInfo.badgeColor.readableOnSurface(ext.isDark),
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(inversionInfo.badgeColor.copy(alpha = 0.20f))
                                    .padding(horizontal = 6.dp, vertical = 1.5.dp)
                            ) {
                                Text(
                                    text = if (inversionInfo.isMeasuredProbe) {
                                        tr(
                                            "${WeatherFormatters.formatTemperatureDelta(inversionInfo.deltaTempC.coerceAtLeast(0.0), units.temperature)} plateau",
                                            "${WeatherFormatters.formatTemperatureDelta(inversionInfo.deltaTempC.coerceAtLeast(0.0), units.temperature)} ridge"
                                        )
                                    } else {
                                        term(
                                            simpleFr = "Air froid en vallée",
                                            simpleEn = "Cold air in valley",
                                            expertFr = "Inversion radiative",
                                            expertEn = "Radiative inversion"
                                        )
                                    },
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = inversionInfo.badgeColor.readableOnSurface(ext.isDark),
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                        Text(
                            text = inversionInfo.statusHeadline,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.5.sp,
                                lineHeight = 14.sp
                            ),
                            color = ext.textPrimary.copy(alpha = 0.90f)
                        )
                    }
                }

                // Footer Row: Min/Max of the day, Seasonal Normal Deviation (strictly Oise/Bassin Parisien), and Last updated timestamp
                val footerBg = ext.subtleSurface
                val footerBorder = ext.cardBorder
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .drawWithCache {
                            val cr = CornerRadius(14.dp.toPx())
                            val sw = 1.dp.toPx()
                            val hs = sw / 2f
                            val bTopLeft = Offset(hs, hs)
                            val bSize = Size((size.width - sw).coerceAtLeast(0f), (size.height - sw).coerceAtLeast(0f))
                            val bStroke = Stroke(width = sw)
                            onDrawBehind {
                                drawRoundRect(color = footerBg, cornerRadius = cr)
                                drawRoundRect(
                                    color = footerBorder,
                                    topLeft = bTopLeft,
                                    size = bSize,
                                    cornerRadius = cr,
                                    style = bStroke
                                )
                            }
                        }
                        .padding(horizontal = 12.dp, vertical = if (onRefresh != null) 2.dp else 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f, fill = false)
                    ) {
                        if (todayForecast != null) {
                            // Normales Météo-France 1991-2020 Oise / Nord-Bassin Parisien appliquées uniquement dans leur zone climatique
                            val isOiseClimateZone = remember(city.id, city.latitude, city.longitude, city.postalCode) {
                                ClimateArchiveService.isOiseOrBassinParisien(city)
                            }
                            val seasonalDeviation = remember(todayForecast.tempMax, todayForecast.tempMin, isOiseClimateZone, city.postalCode, city.latitude, city.longitude) {
                                if (!isOiseClimateZone) return@remember null
                                if (!todayForecast.tempMax.isFinite() || !todayForecast.tempMin.isFinite()) return@remember null
                                val normalMean = ClimateArchiveService.computeDailyNormalMeanTemp(city)
                                if (!normalMean.isFinite()) return@remember null
                                val todayMean = (todayForecast.tempMax + todayForecast.tempMin) / 2.0
                                todayMean - normalMean
                            }

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.ArrowUpward,
                                    contentDescription = tr("Max", "High"),
                                    tint = ext.accentAmber,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = WeatherFormatters.formatTemperature(todayForecast.tempMax, units.temperature, showUnitSymbol = false),
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = ext.textPrimary,
                                    maxLines = 1,
                                    softWrap = false
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Icon(
                                    imageVector = Icons.Rounded.ArrowDownward,
                                    contentDescription = tr("Min", "Low"),
                                    tint = ext.accentCyan,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = WeatherFormatters.formatTemperature(todayForecast.tempMin, units.temperature, showUnitSymbol = false),
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = ext.textPrimary,
                                    maxLines = 1,
                                    softWrap = false
                                )
                                if (seasonalDeviation != null) {
                                    val deviationText = remember(seasonalDeviation, units.temperature, isEn) {
                                        val delta = WeatherFormatters.formatTemperatureDelta(seasonalDeviation, units.temperature)
                                        AppStrings.tr("$delta vs normale mens.", "$delta vs monthly avg")
                                    }
                                    val deviationColor = when {
                                        seasonalDeviation <= -0.8 -> ext.accentCyan
                                        seasonalDeviation >= 0.8 -> ext.accentAmber
                                        else -> ext.textSecondary
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Box(
                                        modifier = Modifier
                                            .weight(1f, fill = false)
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(deviationColor.copy(alpha = 0.16f))
                                            .border(0.5.dp, deviationColor.copy(alpha = 0.40f), RoundedCornerShape(6.dp))
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    ) {
                                        AutoResizedText(
                                            text = deviationText,
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.SemiBold
                                            ),
                                            minFontSize = 8.5.sp,
                                            color = deviationColor,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.width(6.dp))

                    Row(
                        modifier = Modifier
                            .then(if (onRefresh != null) Modifier.heightIn(min = 44.dp).widthIn(min = 44.dp) else Modifier)
                            .clip(RoundedCornerShape(8.dp))
                            .then(
                                if (onRefresh != null) {
                                    Modifier.bounceClick(pressedScale = 0.94f, role = Role.Button) {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onRefresh()
                                    }
                                } else Modifier
                            )
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (onRefresh != null) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = tr("Actualiser", "Refresh"),
                                tint = ext.accentCyan.copy(alpha = 0.85f),
                                modifier = Modifier.size(11.dp)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                        }
                        val updatedDisplay = remember(lastUpdated, isEn) {
                            WeatherFormatters.formatLocalizedClock(lastUpdated, isEn)
                        }
                        Text(
                            text = tr("MAJ $updatedDisplay", "Updated $updatedDisplay"),
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                            color = ext.textTertiary,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
    }
}
