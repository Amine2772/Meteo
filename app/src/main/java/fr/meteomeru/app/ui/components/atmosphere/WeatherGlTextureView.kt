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
    parallaxState: ParallaxState,
    isActive: Boolean,
    isReducedRate: Boolean = false,
    blurFraction: Float = 0f,
    onGlUnavailable: () -> Unit,
    onFirstFrameRendered: () -> Unit = {},
    onGlSurfaceLost: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current.density.coerceIn(0.75f, 5.0f)
    val latestOnUnavailable = rememberUpdatedState(onGlUnavailable)
    val latestOnFirstFrame = rememberUpdatedState(onFirstFrameRendered)
    val latestOnSurfaceLost = rememberUpdatedState(onGlSurfaceLost)

    val controller = remember(parallaxState) {
        WeatherGlTextureController(
            initialState = sceneState,
            parallaxState = parallaxState,
            initialDensity = density,
            initialActive = isActive,
            initialReducedRate = isReducedRate,
            initialBlurFraction = blurFraction,
            onGlUnavailable = { latestOnUnavailable.value.invoke() },
            onFirstFrameRendered = { latestOnFirstFrame.value.invoke() },
            onGlSurfaceLost = { latestOnSurfaceLost.value.invoke() }
        )
    }

    SideEffect {
        controller.updateState(sceneState)
        controller.setDensity(density)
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
        },
        onRelease = { view ->
            val allThreadsStopped = controller.releaseAndJoin()
            // Keep surfaceTextureListener attached if any GL thread is still alive so
            // onSurfaceTextureDestroyed can transfer SurfaceTexture release ownership safely.
            if (allThreadsStopped && view.surfaceTextureListener === controller) {
                view.surfaceTextureListener = null
            }
        }
    )
}

private class WeatherGlTextureController(
    initialState: WeatherGlSceneState,
    private val parallaxState: ParallaxState,
    initialDensity: Float,
    initialActive: Boolean,
    initialReducedRate: Boolean,
    initialBlurFraction: Float,
    private val onGlUnavailable: () -> Unit,
    private val onFirstFrameRendered: () -> Unit,
    private val onGlSurfaceLost: () -> Unit
) : TextureView.SurfaceTextureListener {

    private val lifecycleLock = Any()

    @Volatile
    private var latestState: WeatherGlSceneState = initialState

    @Volatile
    private var latestDensity: Float = initialDensity

    @Volatile
    private var latestActive: Boolean = initialActive

    @Volatile
    private var latestReducedRate: Boolean = initialReducedRate

    @Volatile
    private var latestBlurFraction: Float = initialBlurFraction

    private var renderThread: WeatherGlRenderThread? = null
    private val stoppingThreads = ArrayList<WeatherGlRenderThread>()

    fun updateState(state: WeatherGlSceneState) {
        latestState = state
        synchronized(lifecycleLock) { renderThread }?.updateSceneState(state)
    }

    fun setDensity(density: Float) {
        latestDensity = density
        synchronized(lifecycleLock) { renderThread }?.setDensity(density)
    }

    fun setActive(active: Boolean) {
        latestActive = active
        synchronized(lifecycleLock) { renderThread }?.setActive(active)
    }

    fun setReducedRate(reduced: Boolean) {
        latestReducedRate = reduced
        synchronized(lifecycleLock) { renderThread }?.setReducedRate(reduced)
    }

    fun setBlurFraction(fraction: Float) {
        val clamped = if (fraction.isFinite()) fraction.coerceIn(0f, 1f) else 0f
        latestBlurFraction = clamped
        synchronized(lifecycleLock) { renderThread }?.setBlurFraction(clamped)
    }

    fun release() {
        val thread = synchronized(lifecycleLock) {
            val active = renderThread
            renderThread = null
            if (active != null && active.isAlive) {
                stoppingThreads.add(active)
            }
            stoppingThreads.removeAll { !it.isAlive }
            active
        }
        thread?.requestStopAsync()
    }

    fun releaseAndJoin(timeoutMs: Long = 220L): Boolean {
        val toJoin: List<WeatherGlRenderThread>
        synchronized(lifecycleLock) {
            val active = renderThread
            renderThread = null
            if (active != null && active.isAlive) {
                stoppingThreads.add(active)
            }
            stoppingThreads.removeAll { !it.isAlive }
            toJoin = stoppingThreads.toList()
        }
        for (t in toJoin) {
            if (t.isAlive) {
                t.requestStopAndJoin(timeoutMs)
            }
        }
        return synchronized(lifecycleLock) {
            stoppingThreads.removeAll { !it.isAlive }
            renderThread == null && stoppingThreads.isEmpty()
        }
    }

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
        release()
        val thread = WeatherGlRenderThread(
            surfaceTexture = surface,
            initialWidth = width,
            initialHeight = height,
            initialDensity = latestDensity,
            initialState = latestState,
            parallaxState = parallaxState,
            initialActive = latestActive,
            onGlUnavailable = onGlUnavailable,
            onFirstFrameRendered = onFirstFrameRendered,
            onGlSurfaceLost = onGlSurfaceLost
        )
        thread.setReducedRate(latestReducedRate)
        thread.setBlurFraction(latestBlurFraction)
        synchronized(lifecycleLock) {
            renderThread = thread
        }
        thread.start()
    }

    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
        synchronized(lifecycleLock) { renderThread }?.updateViewportSize(width, height)
    }

    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
        val ownerThread: WeatherGlRenderThread?
        val otherStopping: List<WeatherGlRenderThread>
        synchronized(lifecycleLock) {
            stoppingThreads.removeAll { !it.isAlive }
            val active = renderThread
            if (active != null && active.ownsSurface(surface)) {
                renderThread = null
                ownerThread = active
            } else {
                val idx = stoppingThreads.indexOfFirst { it.ownsSurface(surface) }
                ownerThread = if (idx >= 0) stoppingThreads.removeAt(idx) else null
            }
            otherStopping = stoppingThreads.toList()
        }

        if (ownerThread != null) {
            val glOwnsSurface = ownerThread.requestStopAndTakeSurfaceOwnership()
            if (glOwnsSurface) {
                return false
            }
        }

        for (t in otherStopping) {
            if (t.isAlive) {
                t.requestStopAndJoin(120L)
            }
        }
        return true
    }

    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
}
