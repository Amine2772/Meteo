package fr.meteomeru.app.util

import android.content.Context
import androidx.core.content.edit
import fr.meteomeru.app.data.model.CityLocation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/**
 * Manages persistence of favorite cities using SharedPreferences and JSON.
 */
object CityFavoritesManager {

    private const val PREFS_NAME = "meteo_meru_city_favorites"
    private const val KEY_CITIES = "saved_favorite_cities"
    private const val KEY_LAST_SELECTED_INDEX = "last_selected_city_index"

    private val lock = Any()
    @OptIn(ExperimentalCoroutinesApi::class)
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

    @Volatile
    private var cachedCities: List<CityLocation>? = null

    @Volatile
    private var cachedLastIndex: Int? = null

    fun getFavoriteCities(context: Context): List<CityLocation> {
        cachedCities?.let { return it }

        synchronized(lock) {
            cachedCities?.let { return it }
            val appCtx = context.applicationContext ?: context
            val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val jsonStr = prefs.getString(KEY_CITIES, null) ?: run {
                cachedCities = CityLocation.DEFAULT_PRESETS
                return CityLocation.DEFAULT_PRESETS
            }

            val result = try {
                val jsonArray = JSONArray(jsonStr)
                val list = mutableListOf<CityLocation>()
                for (i in 0 until jsonArray.length()) {
                    val obj = jsonArray.getJSONObject(i)
                    val lat = obj.optDouble("latitude", Double.NaN)
                    val lon = obj.optDouble("longitude", Double.NaN)
                    if (!lat.isFinite() || !lon.isFinite() || lat !in -90.0..90.0 || lon !in -180.0..180.0) continue
                    list.add(
                        CityLocation(
                            id = obj.getString("id"),
                            name = obj.getString("name"),
                            postalCode = obj.optString("postalCode", ""),
                            department = obj.optString("department", ""),
                            region = obj.optString("region", ""),
                            latitude = lat,
                            longitude = lon,
                            isGps = obj.optBoolean("isGps", false),
                            isDefault = obj.optBoolean("isDefault", false),
                            countryCode = obj.optString("countryCode", "")
                        )
                    )
                }
                if (list.isEmpty()) CityLocation.DEFAULT_PRESETS else list
            } catch (_: Exception) {
                CityLocation.DEFAULT_PRESETS
            }
            cachedCities = result
            return result
        }
    }

    fun saveFavoriteCities(context: Context, cities: List<CityLocation>) {
        val snapshot = cities.toList()
        synchronized(lock) {
            cachedCities = snapshot
            persistFavoriteCitiesLocked(context, snapshot)
        }
    }

    /**
     * Updates the in-memory favorite cache synchronously and persists XML sequentially on a
     * single-lane IO dispatcher so rapid consecutive mutations never reorder on disk.
     */
    fun saveFavoriteCitiesAsync(context: Context, cities: List<CityLocation>) {
        val snapshot = cities.toList()
        synchronized(lock) {
            cachedCities = snapshot
        }
        val appCtx = context.applicationContext ?: context
        ioScope.launch {
            runSuspendQuietly {
                synchronized(lock) {
                    persistFavoriteCitiesLocked(appCtx, cachedCities ?: snapshot)
                }
            }
        }
    }

    private fun persistFavoriteCitiesLocked(context: Context, cities: List<CityLocation>) {
        val appCtx = context.applicationContext ?: context
        val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val jsonArray = JSONArray()
        cities.forEach { city ->
            // Privacy: never persist live GPS coordinates to SharedPreferences XML (backed up by Android)
            val persistedCity = if (city.isGps) CityLocation.GPS_LOCATION else city
            val safeLat = persistedCity.latitude.takeIf { it.isFinite() && it in -90.0..90.0 } ?: CityLocation.MERU.latitude
            val safeLon = persistedCity.longitude.takeIf { it.isFinite() && it in -180.0..180.0 } ?: CityLocation.MERU.longitude
            val obj = JSONObject().apply {
                put("id", persistedCity.id)
                put("name", persistedCity.name)
                put("postalCode", persistedCity.postalCode)
                put("department", persistedCity.department)
                put("region", persistedCity.region)
                put("latitude", safeLat)
                put("longitude", safeLon)
                put("isGps", persistedCity.isGps)
                put("isDefault", persistedCity.isDefault)
                put("countryCode", persistedCity.countryCode)
            }
            jsonArray.put(obj)
        }
        prefs.edit { putString(KEY_CITIES, jsonArray.toString()) }
    }

    fun isSameCity(a: CityLocation, b: CityLocation): Boolean {
        if (a.isGps || b.isGps) return a.isGps && b.isGps
        if (a.id == b.id) return true
        val sameName = a.name.trim().equals(b.name.trim(), ignoreCase = true)
        val closeCoords = kotlin.math.abs(a.latitude - b.latitude) < 0.08 &&
                kotlin.math.abs(a.longitude - b.longitude) < 0.08
        return sameName && closeCoords
    }

    fun addFavoriteCity(context: Context, city: CityLocation): List<CityLocation> = synchronized(lock) {
        val current = getFavoriteCities(context).toMutableList()
        if (current.none { isSameCity(it, city) }) {
            current.add(city)
            saveFavoriteCities(context, current)
        }
        current
    }

    fun removeFavoriteCity(context: Context, cityId: String): List<CityLocation> = synchronized(lock) {
        val current = getFavoriteCities(context).toMutableList()
        if (current.count { !it.isGps } <= 1) return current
        // Keep GPS fixed and prevent deleting the last remaining city
        val filtered = current.filterNot { it.id == cityId && !it.isGps }
        if (filtered.none { !it.isGps }) return current
        saveFavoriteCities(context, filtered)
        filtered
    }

    /**
     * Pure list reorder helper (unit-testable without Android Context).
     * Keeps the GPS slot pinned at index 0 while allowing all favorite cities to be freely reordered.
     */
    fun reorderListPreservingGps(
        cities: List<CityLocation>,
        fromIndex: Int,
        toIndex: Int
    ): List<CityLocation> {
        if (fromIndex !in cities.indices || toIndex !in cities.indices || fromIndex == toIndex) {
            return cities
        }
        if (cities[fromIndex].isGps || cities[toIndex].isGps) {
            return cities
        }
        val mutable = cities.toMutableList()
        val moved = mutable.removeAt(fromIndex)
        mutable.add(toIndex, moved)
        return mutable
    }

    fun getLastSelectedCityIndex(context: Context): Int {
        cachedLastIndex?.let { return it }
        synchronized(lock) {
            cachedLastIndex?.let { return it }
            val appContext = context.applicationContext ?: context
            val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val idx = prefs.getInt(KEY_LAST_SELECTED_INDEX, 1) // Defaults to Méru (index 1)
            cachedLastIndex = idx
            return idx
        }
    }

    fun setLastSelectedCityIndex(context: Context, index: Int) {
        val appContext = context.applicationContext ?: context
        synchronized(lock) {
            cachedLastIndex = index
            val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs.edit { putInt(KEY_LAST_SELECTED_INDEX, index) }
        }
    }

    /**
     * Updates [cachedLastIndex] synchronously and persists the latest cached index sequentially on a
     * single-lane IO dispatcher so rapid city swipes never write older indices out of order.
     */
    fun setLastSelectedCityIndexAsync(context: Context, index: Int) {
        synchronized(lock) {
            cachedLastIndex = index
        }
        val appContext = context.applicationContext ?: context
        ioScope.launch {
            runSuspendQuietly {
                synchronized(lock) {
                    val latestIndex = cachedLastIndex ?: index
                    val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    prefs.edit { putInt(KEY_LAST_SELECTED_INDEX, latestIndex) }
                }
            }
        }
    }
}
