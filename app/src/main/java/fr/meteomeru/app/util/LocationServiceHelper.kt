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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Request
import org.json.JSONArray
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.abs

/**
 * Robust Geolocation helper that retrieves the user's current GPS location
 * using FusedLocationProviderClient with graceful fallback to LocationManager and Geocoder.
 */
object LocationServiceHelper {

    private const val TAG = "LocationServiceHelper"
    private const val MAX_LOCATION_AGE_MS = 30L * 60_000L
    private const val MAX_LOCATION_ACCURACY_M = 2_000f
    private const val MAX_COARSE_LOCATION_ACCURACY_M = 10_000f
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val legacyGeocoderScope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(2))

    internal fun isFreshReliableLocation(
        latitude: Double,
        longitude: Double,
        timeMs: Long,
        hasAccuracy: Boolean,
        accuracyMeters: Float,
        nowMs: Long = System.currentTimeMillis(),
        coarseOnly: Boolean = false
    ): Boolean {
        if (!latitude.isFinite() || !longitude.isFinite()) return false
        if (latitude !in -90.0..90.0 || longitude !in -180.0..180.0) return false
        if (abs(latitude) < 1e-4 && abs(longitude) < 1e-4) return false
        if (timeMs > 0L && (nowMs - timeMs) > MAX_LOCATION_AGE_MS) return false
        val maxAccuracy = if (coarseOnly) MAX_COARSE_LOCATION_ACCURACY_M else MAX_LOCATION_ACCURACY_M
        if (hasAccuracy && (!accuracyMeters.isFinite() || accuracyMeters > maxAccuracy)) return false
        return true
    }

    private fun isFreshReliableAndroidLocation(
        loc: Location,
        nowMs: Long = System.currentTimeMillis(),
        coarseOnly: Boolean = false
    ): Boolean =
        isFreshReliableLocation(
            latitude = loc.latitude,
            longitude = loc.longitude,
            timeMs = loc.time,
            hasAccuracy = loc.hasAccuracy(),
            accuracyMeters = loc.accuracy,
            nowMs = nowMs,
            coarseOnly = coarseOnly
        )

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
        val hasFine = ContextCompat.checkSelfPermission(
            appCtx,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val coarseOnly = !hasFine
        // Try Google Play Services Fused Location first (bounded 4.5s timeout so OEM GPS never hangs)
        try {
            val fusedClient = LocationServices.getFusedLocationProviderClient(appCtx)
            val cts = CancellationTokenSource()

            val fusedLocation = withTimeoutOrNull(4500L) {
                suspendCancellableCoroutine<Location?> { cont ->
                    fusedClient.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, cts.token)
                        .addOnSuccessListener { loc ->
                            if (loc != null && isFreshReliableAndroidLocation(loc, coarseOnly = coarseOnly)) {
                                if (cont.isActive) cont.resume(loc)
                            } else {
                                // Fallback to last known location
                                fusedClient.lastLocation
                                    .addOnSuccessListener { lastLoc ->
                                        val validLast = lastLoc?.takeIf { isFreshReliableAndroidLocation(it, coarseOnly = coarseOnly) }
                                        if (cont.isActive) cont.resume(validLast)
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
                            Log.w(TAG, "Fused location error: ${e.javaClass.simpleName}")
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
            Log.w(TAG, "FusedLocationProviderClient fallback: ${t.javaClass.simpleName}")
        }

        // Native Android LocationManager fallback executed strictly off Main Thread
        return withContext(Dispatchers.IO) {
            val locManager = appCtx.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return@withContext null
            val providers = buildList {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    add(LocationManager.FUSED_PROVIDER)
                }
                // Only query GPS/PASSIVE providers when ACCESS_FINE_LOCATION is granted (coarse-only can throw or stall)
                if (hasFine) {
                    add(LocationManager.GPS_PROVIDER)
                    add(LocationManager.PASSIVE_PROVIDER)
                }
                add(LocationManager.NETWORK_PROVIDER)
            }
            var bestLocation: Location? = null
            for (p in providers) {
                try {
                    if (locManager.isProviderEnabled(p)) {
                        val loc = locManager.getLastKnownLocation(p)
                        if (loc != null && isFreshReliableAndroidLocation(loc, coarseOnly = coarseOnly) && (bestLocation == null || loc.time > bestLocation.time)) {
                            bestLocation = loc
                        }
                    }
                } catch (ce: kotlinx.coroutines.CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    Log.w(TAG, "LocationManager provider $p failed: ${t.javaClass.simpleName}")
                }
            }
            bestLocation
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
                val geocoder = Geocoder(appCtx, fr.meteomeru.app.util.AppStrings.locale)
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
                    // Run blocking binder IPC on a detached job so withTimeoutOrNull returns immediately at 3.5s
                    withTimeoutOrNull(3500L) {
                        val deferred = legacyGeocoderScope.async {
                            @Suppress("DEPRECATION")
                            try {
                                geocoder.getFromLocation(latitude, longitude, 1)?.firstOrNull()
                            } catch (ce: CancellationException) {
                                throw ce
                            } catch (_: Exception) {
                                null
                            }
                        }
                        try {
                            deferred.await()
                        } finally {
                            deferred.cancel()
                        }
                    }
                }
            } else {
                null
            }
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.w(TAG, "Reverse geocoding failed: ${e.javaClass.simpleName}")
            null
        }

        val inFrenchTerritory = (latitude in 41.0..51.5 && longitude in -5.5..10.0) ||
            (latitude in 14.2..16.7 && longitude in -62.0..-60.7) || // Guadeloupe & Martinique
            (latitude in 2.0..5.9 && longitude in -54.7..-51.5) ||    // Guyane
            (latitude in -21.5..-20.8 && longitude in 55.1..55.9) ||  // La Réunion
            (latitude in -13.1..-12.6 && longitude in 44.9..45.4)     // Mayotte

        if (androidAddress != null) {
            val postalCode = androidAddress.postalCode.orEmpty().trim()
            if (inFrenchTerritory &&
                (androidAddress.countryCode.isNullOrBlank() || androidAddress.countryCode.equals("FR", ignoreCase = true)) &&
                (postalCode.isBlank() || androidAddress.locality.isNullOrBlank())
            ) {
                reverseGeocodeFrenchGouv(latitude, longitude)?.let { return it }
            }
            val cityName = androidAddress.locality
                ?: androidAddress.subAdminArea
                ?: androidAddress.adminArea
                ?: fr.meteomeru.app.util.AppStrings.tr("Ma position", "My location")
            val department = androidAddress.subAdminArea?.takeIf { it.isNotBlank() }
                ?: androidAddress.adminArea?.takeIf { it.isNotBlank() }
                ?: androidAddress.countryName?.takeIf { it.isNotBlank() }
                ?: (if (postalCode.isNotBlank()) "($postalCode)" else fr.meteomeru.app.util.AppStrings.tr("Position GPS", "GPS Location"))
            val region = androidAddress.adminArea?.takeIf { it.isNotBlank() }
                ?: androidAddress.countryName?.takeIf { it.isNotBlank() }
                ?: fr.meteomeru.app.util.AppStrings.tr("En direct", "Live")

            return CityLocation(
                id = "city_gps",
                name = cityName,
                postalCode = postalCode.ifBlank { "GPS" },
                department = department,
                region = region,
                latitude = latitude,
                longitude = longitude,
                isGps = true,
                isDefault = false,
                countryCode = androidAddress.countryCode?.uppercase(Locale.ROOT).orEmpty()
            )
        }

        // Keyless official French reverse-geocoding fallback when Android Geocoder is unavailable
        if (inFrenchTerritory) {
            reverseGeocodeFrenchGouv(latitude, longitude)?.let { return it }
        }

        return CityLocation(
            id = "city_gps",
            name = fr.meteomeru.app.util.AppStrings.tr("Ma position", "My location"),
            postalCode = "GPS",
            department = fr.meteomeru.app.util.AppStrings.tr("Position GPS", "GPS Location"),
            region = fr.meteomeru.app.util.AppStrings.tr("En direct", "Live"),
            latitude = latitude,
            longitude = longitude,
            isGps = true,
            isDefault = false
        )
    }

    private suspend fun reverseGeocodeFrenchGouv(latitude: Double, longitude: Double): CityLocation? {
        return try {
            // Privacy minimization: 3 decimal places (~110 m) suffices for French commune reverse-geocoding
            val latStr = String.format(Locale.US, "%.3f", latitude)
            val lonStr = String.format(Locale.US, "%.3f", longitude)
            val url = "https://geo.api.gouv.fr/communes?lat=$latStr&lon=$lonStr&fields=nom,code,codesPostaux,departement,region&limit=1"
            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .cacheControl(okhttp3.CacheControl.Builder().noStore().noCache().build())
                .build()
            val call = NetworkClient.noStoreOkHttpClient.newCall(req)
            with(NetworkClient) { call.awaitResponse() }.use { resp ->
                if (!resp.isSuccessful) return null
                val body = NetworkClient.readResponseBodyBounded(resp, 256L * 1024L) ?: return null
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
                    isDefault = false,
                    countryCode = "FR"
                )
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Exception) {
            null
        }
    }
}
