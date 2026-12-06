package fr.meteomeru.app.ui.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal val FLAKE_COS = FloatArray(3) { i -> cos((i * 60f) * (PI / 180f).toFloat()) }
internal val FLAKE_SIN = FloatArray(3) { i -> sin((i * 60f) * (PI / 180f).toFloat()) }

internal enum class CloudTone {
    PEARL_DAY,
    SILVER_NIGHT,
    SLATE_RAIN,
    VELVET_STORM
}

internal class CachedSun(
    val center: Offset,
    val radius: Float,
    val haloRadius: Float,
    val haloBrush: Brush,
    val orbBrush: Brush,
    val specCenter: Offset,
    val specRadius: Float,
    val specBrush: Brush
)

internal class CachedStar(
    val path: Path,
    val center: Offset,
    val glowRadius: Float,
    val glowBrush: Brush,
    val fillColor: Color
)

internal class CachedMoon(
    val center: Offset,
    val haloRadius: Float,
    val haloBrush: Brush,
    val crescentPath: Path,
    val bodyBrush: Brush,
    val rimBrush: Brush,
    val rimStroke: Stroke,
    val shadowPath: Path?,
    val shadowColor: Color,
    val stars: List<CachedStar>
)

internal class CachedCloud(
    val bodyPath: Path,
    val bodyBrush: Brush,
    val shadowPath: Path,
    val shadowBrush: Brush,
    val rimPath: Path,
    val rimColor: Color,
    val rimStroke: Stroke,
    val innerGlowCenter: Offset,
    val innerGlowRadius: Float,
    val innerGlowBrush: Brush?,
    val lightOutlineColor: Color?,
    val lightOutlineStroke: Stroke?
)

internal class CachedDrop(
    val pivot: Offset,
    val path: Path,
    val brush: Brush,
    val highlightStart: Offset,
    val highlightEnd: Offset,
    val highlightStroke: Stroke
)

internal class CachedBolt(
    val path: Path,
    val bodyBrush: Brush,
    val glowColor: Color,
    val glowStroke: Stroke
)

internal class CachedSnowflake(
    val cx: Float,
    val cy: Float,
    val radius: Float,
    val color: Color,
    val coreColor: Color,
    val strokeWidth: Float,
    val detailed: Boolean
)

internal class CachedMistRibbon(
    val start: Offset,
    val end: Offset,
    val brush: Brush,
    val strokeWidth: Float
)

internal class CachedWeatherScene(
    val sun: CachedSun? = null,
    val moon: CachedMoon? = null,
    val backCloud: CachedCloud? = null,
    val frontCloud: CachedCloud? = null,
    val drops: List<CachedDrop> = emptyList(),
    val bolt: CachedBolt? = null,
    val flakes: List<CachedSnowflake> = emptyList(),
    val mistRibbons: List<CachedMistRibbon> = emptyList()
)
