package fr.meteomeru.app.util

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import fr.meteomeru.app.data.model.CityLocation
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.coroutines.resume

/**
 * Robust Geolocation helper that retrieves the user's current GPS location
 * using FusedLocationProviderClient with graceful fallback to LocationManager and Geocoder.
 */
object LocationServiceHelper {

    private const val TAG = "LocationServiceHelper"

    fun hasLocationPermission(context: Context): Boolean {
        val fine = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    @SuppressLint("MissingPermission")
    suspend fun getCurrentLocation(context: Context): CityLocation? {
        if (!hasLocationPermission(context)) {
            Log.d(TAG, "Location permission not granted.")
            return null
        }

        val location = fetchRawLocation(context) ?: return null
        return kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            resolveCityLocation(context, location.latitude, location.longitude)
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun fetchRawLocation(context: Context): Location? {
        // Try Google Play Services Fused Location first (bounded 4.5s timeout so OEM GPS never hangs)
        try {
            val fusedClient = LocationServices.getFusedLocationProviderClient(context)
            val cts = CancellationTokenSource()

            val fusedLocation = withTimeoutOrNull(4500L) {
                suspendCancellableCoroutine<Location?> { cont ->
                    fusedClient.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, cts.token)
                        .addOnSuccessListener { loc ->
                            if (loc != null) {
                                if (cont.isActive) cont.resume(loc)
                            } else {
                                // Fallback to last known location
                                fusedClient.lastLocation
                                    .addOnSuccessListener { lastLoc ->
                                        if (cont.isActive) cont.resume(lastLoc)
                                    }
                                    .addOnFailureListener {
                                        if (cont.isActive) cont.resume(null)
                                    }
                                    .addOnCanceledListener {
                                        if (cont.isActive) cont.resume(null)
                                    }
                            }
                        }
                        .addOnFailureListener { e ->
                            Log.w(TAG, "Fused location error: ${e.message}")
                            if (cont.isActive) cont.resume(null)
                        }
                        .addOnCanceledListener {
                            if (cont.isActive) cont.resume(null)
                        }

                    cont.invokeOnCancellation {
                        cts.cancel()
                    }
                }
            }

            if (fusedLocation != null) return fusedLocation
            cts.cancel()
        } catch (t: Throwable) {
            if (t is kotlinx.coroutines.CancellationException) throw t
            Log.w(TAG, "FusedLocationProviderClient fallback: ${t.message}")
        }

        // Native Android LocationManager fallback executed strictly off Main Thread
        return withContext(Dispatchers.IO) {
            try {
                val locManager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
                if (locManager != null) {
                    val providers = listOf(
                        LocationManager.GPS_PROVIDER,
                        LocationManager.NETWORK_PROVIDER,
                        LocationManager.PASSIVE_PROVIDER
                    )
                    for (p in providers) {
                        if (locManager.isProviderEnabled(p)) {
                            val loc = locManager.getLastKnownLocation(p)
                            if (loc != null) return@withContext loc
                        }
                    }
                }
            } catch (t: Throwable) {
                Log.w(TAG, "LocationManager fallback failed: ${t.message}")
            }
            null
        }
    }

    fun resolveCityLocation(context: Context, latitude: Double, longitude: Double): CityLocation {
        var cityName = "Ma position"
        var postalCode = ""
        var department = "Position GPS"
        var region = "En direct"

        try {
            val geocoder = Geocoder(context, Locale.FRANCE)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                // Async geocoding not required for immediate single address resolution fallback
                @Suppress("DEPRECATION")
                val addresses = geocoder.getFromLocation(latitude, longitude, 1)
                val address = addresses?.firstOrNull()
                if (address != null) {
                    cityName = address.locality ?: address.subAdminArea ?: address.adminArea ?: "Ma position"
                    postalCode = address.postalCode ?: ""
                    department = address.subAdminArea ?: (if (postalCode.isNotBlank()) "($postalCode)" else "Position GPS")
                    region = address.adminArea ?: "France"
                }
            } else {
                @Suppress("DEPRECATION")
                val addresses = geocoder.getFromLocation(latitude, longitude, 1)
                val address = addresses?.firstOrNull()
                if (address != null) {
                    cityName = address.locality ?: address.subAdminArea ?: address.adminArea ?: "Ma position"
                    postalCode = address.postalCode ?: ""
                    department = address.subAdminArea ?: (if (postalCode.isNotBlank()) "($postalCode)" else "Position GPS")
                    region = address.adminArea ?: "France"
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Reverse geocoding fallback: ${e.message}")
        }

        return CityLocation(
            id = "city_gps",
            name = cityName,
            postalCode = postalCode.ifBlank { "GPS" },
            department = department,
            region = region,
            latitude = latitude,
            longitude = longitude,
            isGps = true,
            isDefault = false
        )
    }
}
