package fr.meteomeru.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface WeatherCacheDao {
    @Query("SELECT * FROM weather_cache WHERE cacheKey = :key LIMIT 1")
    suspend fun getCacheByKey(key: String): WeatherCacheEntity?

    @Query("SELECT * FROM weather_cache WHERE cityId = :cityId ORDER BY fetchedAtTimestamp DESC LIMIT 1")
    suspend fun getLatestForCity(cityId: String): WeatherCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdate(entity: WeatherCacheEntity)

    @Query("DELETE FROM weather_cache WHERE fetchedAtTimestamp < :expiryTimestamp")
    suspend fun clearExpired(expiryTimestamp: Long)

    @Query("DELETE FROM weather_cache WHERE cityId = :cityId")
    suspend fun deleteByCityId(cityId: String)

    @Query("DELETE FROM weather_cache WHERE cityId LIKE 'city_gps%'")
    suspend fun deleteGpsRows()

    @Query("DELETE FROM weather_cache")
    suspend fun clearAll()
}
