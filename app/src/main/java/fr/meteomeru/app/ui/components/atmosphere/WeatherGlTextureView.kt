package fr.meteomeru.app.ui.components

import android.graphics.SurfaceTexture
import android.view.TextureView
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.viewinterop.AndroidView

/**
 * Hosts the dedicated OpenGL ES 3.0 weather background engine inside a [TextureView] so it
 * composes seamlessly inside the Android View hierarchy underneath Liquid Glass Compose cards
 * and modal blur layers.
 *
 * Lifecycle guarantees:
 * - Pauses the GL thread completely (0% CPU/GPU) whenever [isActive] becomes `false`.
 * - Tears down all GL programs, FBOs, textures, VBOs, VAOs, EGLSurface, and EGLContext cleanly
 *   on [TextureView.SurfaceTextureListener.onSurfaceTextureDestroyed] or composition disposal.
 * - Calls [onGlUnavailable] on the main thread if EGL 3.0 / GLES 3.0 initialization fails so
 *   [WeatherAtmosphere3DView] falls back seamlessly to Compose Canvas.
 */
@Composable
internal fun WeatherGlTextureView(
    sceneState: WeatherGlSceneState,
    parallaxXY: FloatArray,
    isActive: Boolean,
    isReducedRate: Boolean = false,
    blurFraction: Float = 0f,
    onGlUnavailable: () -> Unit,
    onFirstFrameRendered: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current.density.coerceIn(0.75f, 5.0f)
    val latestOnUnavailable = rememberUpdatedState(onGlUnavailable)
    val latestOnFirstFrame = rememberUpdatedState(onFirstFrameRendered)

    val controller = remember(parallaxXY, density) {
        WeatherGlTextureController(
            initialState = sceneState,
            parallaxXY = parallaxXY,
            density = density,
            initialActive = isActive,
            initialReducedRate = isReducedRate,
            initialBlurFraction = blurFraction,
            onGlUnavailable = { latestOnUnavailable.value.invoke() },
            onFirstFrameRendered = { latestOnFirstFrame.value.invoke() }
        )
    }

    SideEffect {
        controller.updateState(sceneState)
        controller.setActive(isActive)
        controller.setReducedRate(isReducedRate)
        controller.setBlurFraction(blurFraction)
    }

    DisposableEffect(controller) {
        onDispose {
            controller.release()
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            TextureView(ctx).apply {
                isOpaque = true
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                surfaceTextureListener = controller
            }
        },
        update = { view ->
            if (view.surfaceTextureListener !== controller) {
                view.surfaceTextureListener = controller
            }
            controller.updateState(sceneState)
            controller.setActive(isActive)
            controller.setReducedRate(isReducedRate)
            controller.setBlurFraction(blurFraction)
        },
        onRelease = { view ->
            view.surfaceTextureListener = null
            controller.release()
        }
    )
}

private class WeatherGlTextureController(
    initialState: WeatherGlSceneState,
    private val parallaxXY: FloatArray,
    private val density: Float,
    initialActive: Boolean,
    initialReducedRate: Boolean,
    initialBlurFraction: Float,
    private val onGlUnavailable: () -> Unit,
    private val onFirstFrameRendered: () -> Unit
) : TextureView.SurfaceTextureListener {

    @Volatile
    private var latestState: WeatherGlSceneState = initialState

    @Volatile
    private var latestActive: Boolean = initialActive

    @Volatile
    private var latestReducedRate: Boolean = initialReducedRate

    @Volatile
    private var latestBlurFraction: Float = initialBlurFraction

    private var renderThread: WeatherGlRenderThread? = null

    fun updateState(state: WeatherGlSceneState) {
        latestState = state
        renderThread?.updateSceneState(state)
    }

    fun setActive(active: Boolean) {
        latestActive = active
        renderThread?.setActive(active)
    }

    fun setReducedRate(reduced: Boolean) {
        latestReducedRate = reduced
        renderThread?.setReducedRate(reduced)
    }

    fun setBlurFraction(fraction: Float) {
        val clamped = if (fraction.isFinite()) fraction.coerceIn(0f, 1f) else 0f
        latestBlurFraction = clamped
        renderThread?.setBlurFraction(clamped)
    }

    fun release() {
        val thread = renderThread
        renderThread = null
        thread?.requestStopAsync(releaseSurfaceOnExit = false)
    }

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
        release()
        val thread = WeatherGlRenderThread(
            surfaceTexture = surface,
            initialWidth = width,
            initialHeight = height,
            density = density,
            initialState = latestState,
            parallaxXY = parallaxXY,
            initialActive = latestActive,
            onGlUnavailable = onGlUnavailable,
            onFirstFrameRendered = onFirstFrameRendered
        )
        thread.setReducedRate(latestReducedRate)
        thread.setBlurFraction(latestBlurFraction)
        renderThread = thread
        thread.start()
    }

    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
        renderThread?.updateViewportSize(width, height)
    }

    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
        val thread = renderThread
        renderThread = null
        if (thread != null) {
            thread.requestStopAsync(releaseSurfaceOnExit = true)
            return false
        }
        return true
    }

    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
}
