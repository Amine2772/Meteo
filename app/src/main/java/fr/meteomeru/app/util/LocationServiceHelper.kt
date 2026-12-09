package fr.meteomeru.app.util

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Address
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import fr.meteomeru.app.data.api.NetworkClient
import fr.meteomeru.app.data.model.CityLocation
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Request
import org.json.JSONArray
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
        val appCtx = context.applicationContext ?: context
        if (!hasLocationPermission(appCtx)) {
            Log.d(TAG, "Location permission not granted.")
            return null
        }

        val location = fetchRawLocation(appCtx) ?: return null
        return withContext(Dispatchers.IO) {
            resolveCityLocationAsync(appCtx, location.latitude, location.longitude)
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun fetchRawLocation(context: Context): Location? {
        val appCtx = context.applicationContext ?: context
        // Try Google Play Services Fused Location first (bounded 4.5s timeout so OEM GPS never hangs)
        try {
            val fusedClient = LocationServices.getFusedLocationProviderClient(appCtx)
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
            val locManager = appCtx.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return@withContext null
            val hasFine = ContextCompat.checkSelfPermission(
                appCtx,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
            val providers = buildList {
                // Only query GPS_PROVIDER when ACCESS_FINE_LOCATION is granted (coarse-only throws SecurityException)
                if (hasFine) add(LocationManager.GPS_PROVIDER)
                add(LocationManager.NETWORK_PROVIDER)
                add(LocationManager.PASSIVE_PROVIDER)
            }
            for (p in providers) {
                try {
                    if (locManager.isProviderEnabled(p)) {
                        val loc = locManager.getLastKnownLocation(p)
                        if (loc != null) return@withContext loc
                    }
                } catch (ce: kotlinx.coroutines.CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    Log.w(TAG, "LocationManager provider $p failed: ${t.message}")
                }
            }
            null
        }
    }

    /**
     * Modern non-blocking reverse geocoding:
     * 1. Uses Android 13+ `Geocoder.GeocodeListener` (bounded 3.5s timeout) or legacy Geocoder on API < 33.
     * 2. Falls back to the official keyless French `geo.api.gouv.fr` reverse-commune API when in France
     *    so GPS always resolves the real commune, 5-digit postal code, and department (required for Météo-France Vigilance).
     */
    suspend fun resolveCityLocationAsync(
        context: Context,
        latitude: Double,
        longitude: Double
    ): CityLocation {
        val appCtx = context.applicationContext ?: context
        val androidAddress: Address? = try {
            if (Geocoder.isPresent()) {
                val geocoder = Geocoder(appCtx, Locale.FRANCE)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    withTimeoutOrNull(3500L) {
                        suspendCancellableCoroutine<Address?> { cont ->
                            geocoder.getFromLocation(
                                latitude,
                                longitude,
                                1,
                                object : Geocoder.GeocodeListener {
                                    override fun onGeocode(addresses: MutableList<Address>) {
                                        if (cont.isActive) cont.resume(addresses.firstOrNull())
                                    }

                                    override fun onError(errorMessage: String?) {
                                        if (cont.isActive) cont.resume(null)
                                    }
                                }
                            )
                        }
                    }
                } else {
                    withTimeoutOrNull(3500L) {
                        withContext(Dispatchers.IO) {
                            @Suppress("DEPRECATION")
                            geocoder.getFromLocation(latitude, longitude, 1)?.firstOrNull()
                        }
                    }
                }
            } else {
                null
            }
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.w(TAG, "Reverse geocoding failed: ${e.message}")
            null
        }

        if (androidAddress != null) {
            val cityName = androidAddress.locality
                ?: androidAddress.subAdminArea
                ?: androidAddress.adminArea
                ?: "Ma position"
            val postalCode = androidAddress.postalCode.orEmpty().trim()
            val department = androidAddress.subAdminArea?.takeIf { it.isNotBlank() }
                ?: androidAddress.adminArea?.takeIf { it.isNotBlank() }
                ?: androidAddress.countryName?.takeIf { it.isNotBlank() }
                ?: (if (postalCode.isNotBlank()) "($postalCode)" else "Position GPS")
            val region = androidAddress.adminArea?.takeIf { it.isNotBlank() }
                ?: androidAddress.countryName?.takeIf { it.isNotBlank() }
                ?: "En direct"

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

        // Keyless official French reverse-geocoding fallback when Android Geocoder is unavailable
        if (latitude in 41.0..51.5 && longitude in -5.5..10.0) {
            reverseGeocodeFrenchGouv(latitude, longitude)?.let { return it }
        }

        return CityLocation(
            id = "city_gps",
            name = "Ma position",
            postalCode = "GPS",
            department = "Position GPS",
            region = "En direct",
            latitude = latitude,
            longitude = longitude,
            isGps = true,
            isDefault = false
        )
    }

    private fun reverseGeocodeFrenchGouv(latitude: Double, longitude: Double): CityLocation? {
        return try {
            val latStr = String.format(Locale.US, "%.5f", latitude)
            val lonStr = String.format(Locale.US, "%.5f", longitude)
            val url = "https://geo.api.gouv.fr/communes?lat=$latStr&lon=$lonStr&fields=nom,code,codesPostaux,departement,region&limit=1"
            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .build()
            NetworkClient.okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val respBody = resp.body ?: return null
                if (respBody.contentLength() > 256L * 1024L) return null
                val body = respBody.string()
                val arr = JSONArray(body)
                if (arr.length() == 0) return null
                val obj = arr.optJSONObject(0) ?: return null
                val name = obj.optString("nom", "").trim().ifBlank { return null }
                val codesPostaux = obj.optJSONArray("codesPostaux")
                val postal = if (codesPostaux != null && codesPostaux.length() > 0) {
                    codesPostaux.optString(0, "")
                } else {
                    ""
                }
                val deptObj = obj.optJSONObject("departement")
                val deptName = deptObj?.optString("nom", "").orEmpty()
                val deptCode = deptObj?.optString("code", "").orEmpty()
                val dept = when {
                    deptName.isNotBlank() && deptCode.isNotBlank() -> "$deptName ($deptCode)"
                    deptName.isNotBlank() -> deptName
                    else -> "France"
                }
                val region = obj.optJSONObject("region")?.optString("nom", "")?.takeIf { it.isNotBlank() } ?: "France"
                CityLocation(
                    id = "city_gps",
                    name = name,
                    postalCode = postal.ifBlank { "GPS" },
                    department = dept,
                    region = region,
                    latitude = latitude,
                    longitude = longitude,
                    isGps = true,
                    isDefault = false
                )
            }
        } catch (_: Exception) {
            null
        }
    }

    fun resolveCityLocation(context: Context, latitude: Double, longitude: Double): CityLocation {
        var cityName = "Ma position"
        var postalCode = ""
        var department = "Position GPS"
        var region = "En direct"

        try {
            if (Geocoder.isPresent()) {
                val geocoder = Geocoder(context, Locale.FRANCE)
                @Suppress("DEPRECATION")
                val addresses = geocoder.getFromLocation(latitude, longitude, 1)
                val address = addresses?.firstOrNull()
                if (address != null) {
                    cityName = address.locality ?: address.subAdminArea ?: address.adminArea ?: "Ma position"
                    postalCode = address.postalCode ?: ""
                    department = address.subAdminArea?.takeIf { it.isNotBlank() }
                        ?: address.adminArea?.takeIf { it.isNotBlank() }
                        ?: address.countryName?.takeIf { it.isNotBlank() }
                        ?: (if (postalCode.isNotBlank()) "($postalCode)" else "Position GPS")
                    region = address.adminArea?.takeIf { it.isNotBlank() }
                        ?: address.countryName?.takeIf { it.isNotBlank() }
                        ?: "En direct"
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
