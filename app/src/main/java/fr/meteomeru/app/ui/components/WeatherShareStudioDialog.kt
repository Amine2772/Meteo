package fr.meteomeru.app.ui.components

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.data.model.MeruWeatherReport
import fr.meteomeru.app.ui.theme.LocalExtendedColors
import fr.meteomeru.app.ui.theme.LocalTerminologyMode
import fr.meteomeru.app.ui.util.IosLiquidAlertDialog
import fr.meteomeru.app.ui.util.LiquidGlassSegmentedBar
import fr.meteomeru.app.ui.util.LocalModalMorphOrigin
import fr.meteomeru.app.util.ShareCardTemplate
import fr.meteomeru.app.util.WeatherShareHelper
import fr.meteomeru.app.util.WeatherTerminologyMode
import fr.meteomeru.app.util.WeatherUnits
import fr.meteomeru.app.util.tr
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

private val shareStudioRecycleHandler: Handler by lazy { Handler(Looper.getMainLooper()) }

/**
 * Defers [Bitmap.recycle] past in-flight Compose recomposition and HWUI RenderThread frames
 * so the GPU DisplayList never reads a recycled bitmap during template switch or dialog dismissal.
 */
private fun scheduleSafeBitmapRecycle(bitmap: Bitmap?) {
    if (bitmap == null || bitmap.isRecycled) return
    shareStudioRecycleHandler.postDelayed({
        if (!bitmap.isRecycled) {
            bitmap.recycle()
        }
    }, 180L)
}

/**
 * Interactive Liquid Glass Share Studio dialog allowing users to preview and pick among the
 * 3 postcard formats (Story 9:16, Compact Card, Night & Astro) before sharing.
 *
 * Previews are rendered asynchronously off the Main Thread and recycled safely to prevent leaks.
 */
@Composable
fun WeatherShareStudioDialog(
    city: CityLocation,
    report: MeruWeatherReport,
    units: WeatherUnits,
    onDismiss: () -> Unit,
    onShare: (ShareCardTemplate) -> Unit,
    modifier: Modifier = Modifier,
    initialTemplate: ShareCardTemplate = ShareCardTemplate.COMPACT_CARD,
    terminologyMode: WeatherTerminologyMode = LocalTerminologyMode.current,
    morphOrigin: TransformOrigin = LocalModalMorphOrigin.current
) {
    val ext = LocalExtendedColors.current
    val templates = remember { ShareCardTemplate.entries }
    var selectedTemplate by remember { mutableStateOf(initialTemplate) }
    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var isRendering by remember { mutableStateOf(true) }

    // Pre-extract localized strings outside non-composable lambdas (semantics / etc.)
    val dialogTitle = tr("Studio de Partage", "Share Studio")
    val dialogSubtitle = tr("Carte Postale Liquid Glass", "Liquid Glass Postcard")
    val closeLabel = tr("Fermer", "Close")
    val shareLabel = tr("Partager", "Share")
    val previewCd = tr(
        "Aperçu de la carte météo ${selectedTemplate.localizedLabel()} pour ${city.localizedDisplayName()}",
        "Preview of ${selectedTemplate.localizedLabel()} weather card for ${city.localizedDisplayName()}"
    )

    // Render preview bitmap asynchronously off the Main Thread with leak-free cancellation
    // and HWUI-safe deferred recycling of replaced bitmaps.
    LaunchedEffect(city, report, units, terminologyMode, selectedTemplate) {
        isRendering = true
        val oldBitmap = previewBitmap
        var createdBitmap: Bitmap? = null
        var delivered = false
        try {
            val rendered = withContext(Dispatchers.Default) {
                try {
                    val bm = WeatherShareHelper.renderWeatherPreviewBitmap(
                        city = city,
                        report = report,
                        units = units,
                        terminologyMode = terminologyMode,
                        template = selectedTemplate,
                        previewScale = 0.42f
                    )
                    if (!coroutineContext.isActive) {
                        if (!bm.isRecycled) bm.recycle()
                        null
                    } else {
                        bm
                    }
                } catch (ce: CancellationException) {
                    throw ce
                } catch (_: Throwable) {
                    null
                }
            }
            createdBitmap = rendered
            if (rendered != null) {
                previewBitmap = rendered
                delivered = true
            }
            isRendering = false
            if (delivered && oldBitmap != null && oldBitmap !== rendered) {
                scheduleSafeBitmapRecycle(oldBitmap)
            }
        } finally {
            if (!delivered && createdBitmap != null && !createdBitmap.isRecycled) {
                createdBitmap.recycle()
            }
        }
    }

    // Defer recycling of active bitmap past HWUI closing frames when dialog leaves composition
    DisposableEffect(Unit) {
        onDispose {
            val bm = previewBitmap
            previewBitmap = null
            scheduleSafeBitmapRecycle(bm)
        }
    }

    IosLiquidAlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ext.dialogBackground,
        morphOrigin = morphOrigin,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = modifier.testTag("share_studio_dialog")
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(ext.accentCyan.copy(alpha = 0.18f))
                        .border(1.dp, ext.accentCyan.copy(alpha = 0.4f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Share,
                        contentDescription = null,
                        tint = ext.accentCyan,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = dialogTitle,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = ext.textPrimary
                    )
                    Text(
                        text = dialogSubtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                LiquidGlassSegmentedBar(
                    items = templates,
                    selectedIndex = templates.indexOf(selectedTemplate).coerceAtLeast(0),
                    onSelect = { idx -> selectedTemplate = templates[idx] },
                    itemMinHeight = 40.dp,
                    itemTestTag = { _, tpl -> "share_studio_tpl_${tpl.name}" },
                    itemContentDescription = { _, tpl -> tpl.localizedLabel() }
                ) { _, tpl, isHighlighted ->
                    Text(
                        text = tpl.localizedLabel(),
                        fontSize = 11.5.sp,
                        fontWeight = if (isHighlighted) FontWeight.Bold else FontWeight.Medium,
                        color = if (isHighlighted) ext.textPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Live Preview Glass Container
                val targetAspect = selectedTemplate.width.toFloat() / selectedTemplate.height.toFloat()
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 210.dp, max = 330.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(ext.subtleSurface)
                        .border(1.dp, ext.cardBorder, RoundedCornerShape(22.dp))
                        .padding(10.dp)
                        .semantics { contentDescription = previewCd },
                    contentAlignment = Alignment.Center
                ) {
                    val activeBitmap = previewBitmap
                    val activeImageBitmap = remember(activeBitmap) {
                        if (activeBitmap != null && !activeBitmap.isRecycled) {
                            activeBitmap.asImageBitmap()
                        } else {
                            null
                        }
                    }
                    if (activeImageBitmap != null && activeBitmap != null && !activeBitmap.isRecycled) {
                        Image(
                            bitmap = activeImageBitmap,
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .aspectRatio(targetAspect)
                                .clip(RoundedCornerShape(16.dp))
                        )
                    }
                    if (isRendering) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = if (activeBitmap != null) 0.22f else 0f)),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(
                                color = ext.accentCyan,
                                strokeWidth = 2.5.dp,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .heightIn(min = 44.dp)
                    .testTag("share_studio_close_btn")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = closeLabel,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.Medium
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onShare(selectedTemplate) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = ext.accentCyan,
                    contentColor = Color(0xFF041322)
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .heightIn(min = 44.dp)
                    .testTag("share_studio_share_btn")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Share,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = shareLabel,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    )
}
