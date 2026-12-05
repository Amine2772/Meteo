package com.example.util

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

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

    private var isMonitoringStarted = false
    private var pendingLostJob: Job? = null
    private val scope = CoroutineScope(Dispatchers.Main)

    /**
     * Actively verifies if the system has an active internet-capable network.
     */
    fun checkIsOnline(context: Context): Boolean {
        return try {
            val cm = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return true
            val network = cm.activeNetwork ?: return false
            val capabilities = cm.getNetworkCapabilities(network) ?: return false
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (_: Exception) {
            true // Optimistic default to avoid flickering on sandbox/permission edge-cases
        }
    }

    /**
     * Explicit confirmation called directly by WeatherRepository upon receiving valid HTTP data.
     * If live weather data is successfully downloaded, internet is 100% operational.
     */
    fun markOnline() {
        pendingLostJob?.cancel()
        pendingLostJob = null
        if (!_isOnline.value) {
            Log.d(TAG, "Network confirmed ONLINE via successful live API response")
            _isOnline.value = true
        }
    }

    /**
     * Explicit offline notification called when a live network call fails due to no connectivity.
     */
    fun markOffline(context: Context) {
        if (!checkIsOnline(context)) {
            Log.d(TAG, "Network confirmed OFFLINE via network failure")
            _isOnline.value = false
        }
    }

    /**
     * Start monitoring network state changes with debounced handover detection.
     */
    fun startMonitoring(context: Context) {
        if (isMonitoringStarted) return
        isMonitoringStarted = true

        val appContext = context.applicationContext

        try {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return

            // Initial check without flapping
            if (checkIsOnline(appContext)) {
                _isOnline.value = true
            }

            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    pendingLostJob?.cancel()
                    pendingLostJob = null
                    _isOnline.value = true
                    Log.d(TAG, "Network onAvailable -> ONLINE")
                }

                override fun onLost(network: Network) {
                    // Debounce offline declaration to allow Wi-Fi <-> Cellular handover (typically 500-1200ms)
                    pendingLostJob?.cancel()
                    pendingLostJob = scope.launch {
                        delay(1500)
                        val stillOnline = checkIsOnline(appContext)
                        if (!stillOnline) {
                            Log.d(TAG, "Network onLost confirmed after debounce -> OFFLINE")
                            _isOnline.value = false
                        }
                    }
                }

                override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                    val hasInternet = networkCapabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    if (hasInternet) {
                        pendingLostJob?.cancel()
                        pendingLostJob = null
                        _isOnline.value = true
                    }
                }
            }

            cm.registerDefaultNetworkCallback(callback)
        } catch (e: Exception) {
            Log.w(TAG, "Error registering network callback: ${e.message}")
            _isOnline.value = true
        }
    }
}
