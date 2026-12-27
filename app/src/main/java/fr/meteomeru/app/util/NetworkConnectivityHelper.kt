package fr.meteomeru.app.util

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicReference

/**
 * Ultra-reliable Network Connectivity Monitor:
 * Accurately tracks actual Internet availability using system ConnectivityManager callbacks.
 * Features:
 * - Anti-flapping / Handover debounce: prevents false offline notifications during Wi-Fi/Cellular handover.
 * - Confirmed live hook: called directly when live weather data is downloaded (markOnline).
 * - Zero false positives: the app will never mistakenly report "hors-ligne" when internet is working.
 */
object NetworkConnectivityHelper {
    private const val TAG = "NetConnectivityHelper"

    private val _isOnline = MutableStateFlow(true)
    val isOnline: StateFlow<Boolean> = _isOnline.asStateFlow()

    private val monitorLock = Any()
    @Volatile
    internal var lostDebounceMsForTest: Long = 1500L
    @Volatile
    private var shouldMonitor = false
    @Volatile
    private var isMonitoringStarted = false
    private var activeCallback: ConnectivityManager.NetworkCallback? = null
    private val pendingLostJob = AtomicReference<Job?>(null)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val monitorControlScope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

    /**
     * Actively verifies if the system has an active internet-capable network.
     */
    fun checkIsOnline(context: Context): Boolean {
        return try {
            val appCtx = context.applicationContext ?: context
            val cm = appCtx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return true
            val network = cm.activeNetwork ?: return false
            val capabilities = cm.getNetworkCapabilities(network) ?: return false
            val hasInternet = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            val isCaptivePortal = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL)
            val isValidated = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            hasInternet && !isCaptivePortal && isValidated
        } catch (_: Exception) {
            true // Optimistic default to avoid flickering on sandbox/permission edge-cases
        }
    }

    /**
     * Explicit confirmation called directly by WeatherRepository upon receiving valid HTTP data.
     * If live weather data is successfully downloaded, internet is 100% operational.
     */
    fun markOnline() {
        val flipped = synchronized(monitorLock) {
            pendingLostJob.getAndSet(null)?.cancel()
            if (!_isOnline.value) {
                _isOnline.value = true
                true
            } else {
                false
            }
        }
        if (flipped) {
            Log.d(TAG, "Network confirmed ONLINE via successful live API response")
        }
    }

    internal fun setOnlineForTest(online: Boolean) {
        synchronized(monitorLock) {
            _isOnline.value = online
        }
    }

    internal fun hasPendingLostJobForTest(): Boolean =
        synchronized(monitorLock) { pendingLostJob.get()?.isActive == true }

    private fun scheduleDebouncedOffline(
        cb: ConnectivityManager.NetworkCallback,
        appContext: Context,
        logReason: String
    ) {
        var jobToStart: Job? = null
        synchronized(monitorLock) {
            if (!isMonitoringStarted || activeCallback !== cb) return
            val debounceMs = lostDebounceMsForTest
            val newJob = scope.launch(start = CoroutineStart.LAZY) {
                delay(debounceMs)
                if (!checkIsOnline(appContext)) {
                    val curJob = this.coroutineContext[Job]
                    val wentOffline = synchronized(monitorLock) {
                        if (isMonitoringStarted && activeCallback === cb && pendingLostJob.get() === curJob) {
                            pendingLostJob.compareAndSet(curJob, null)
                            _isOnline.value = false
                            true
                        } else {
                            false
                        }
                    }
                    if (wentOffline) {
                        Log.d(TAG, logReason)
                    }
                }
            }
            pendingLostJob.getAndSet(newJob)?.cancel()
            jobToStart = newJob
        }
        jobToStart?.start()
    }

    /**
     * Start monitoring network state changes with debounced handover detection off the caller thread.
     */
    fun startMonitoring(context: Context) {
        val appContext = context.applicationContext ?: context
        shouldMonitor = true
        monitorControlScope.launch {
            synchronized(monitorLock) {
                if (!shouldMonitor || isMonitoringStarted) return@synchronized
                try {
                    val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                        ?: return@synchronized

                    // Reflect actual initial connectivity (including Airplane Mode cold starts)
                    _isOnline.value = checkIsOnline(appContext)

                    val callback = object : ConnectivityManager.NetworkCallback() {
                        override fun onAvailable(network: Network) {
                            val cb = this
                            val caps = try {
                                cm.getNetworkCapabilities(network)
                            } catch (_: Exception) {
                                null
                            }
                            val validNow = caps != null &&
                                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                                !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL) &&
                                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                            if (validNow) {
                                synchronized(monitorLock) {
                                    if (!isMonitoringStarted || activeCallback !== cb) return
                                    pendingLostJob.getAndSet(null)?.cancel()
                                    _isOnline.value = true
                                }
                                Log.d(TAG, "Network onAvailable -> ONLINE")
                            }
                        }

                        override fun onLost(network: Network) {
                            // Debounce offline declaration to allow Wi-Fi <-> Cellular handover (typically 500-1200ms)
                            scheduleDebouncedOffline(
                                cb = this,
                                appContext = appContext,
                                logReason = "Network onLost confirmed after debounce -> OFFLINE"
                            )
                        }

                        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                            val cb = this
                            val hasInternet = networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                            val isCaptivePortal = networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL)
                            val isValidated = networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                            if (hasInternet && !isCaptivePortal && isValidated) {
                                synchronized(monitorLock) {
                                    if (!isMonitoringStarted || activeCallback !== cb) return
                                    pendingLostJob.getAndSet(null)?.cancel()
                                    _isOnline.value = true
                                }
                            } else {
                                // Wi-Fi router lost upstream connectivity or entered a captive portal: debounce before offline
                                scheduleDebouncedOffline(
                                    cb = cb,
                                    appContext = appContext,
                                    logReason = "Network capabilities lost internet after debounce -> OFFLINE"
                                )
                            }
                        }
                    }

                    cm.registerDefaultNetworkCallback(callback)
                    activeCallback = callback
                    isMonitoringStarted = true
                } catch (e: Exception) {
                    Log.w(TAG, "Error registering network callback: ${e.message}")
                    activeCallback = null
                    isMonitoringStarted = false
                    _isOnline.value = true
                }
            }
        }
    }

    /**
     * Unregisters the system NetworkCallback off the main thread when the UI enters background.
     */
    fun stopMonitoring(context: Context) {
        val appContext = context.applicationContext ?: context
        shouldMonitor = false
        // Lock-free cancel so MainActivity.onStop() never blocks on ConnectivityManager IPC
        pendingLostJob.getAndSet(null)?.cancel()
        monitorControlScope.launch {
            synchronized(monitorLock) {
                pendingLostJob.getAndSet(null)?.cancel()
                if (shouldMonitor) return@synchronized
                val callback = activeCallback ?: run {
                    isMonitoringStarted = false
                    return@synchronized
                }
                activeCallback = null
                isMonitoringStarted = false
                try {
                    val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                    cm?.unregisterNetworkCallback(callback)
                } catch (_: Exception) {
                    // Ignore if already unregistered by OS
                }
            }
        }
    }
}
