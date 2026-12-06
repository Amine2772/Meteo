package fr.meteomeru.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface WeatherCacheDao {
    @Query("SELECT * FROM weather_cache WHERE cacheKey = :key LIMIT 1")
    suspend fun getCacheByKey(key: String): WeatherCacheEntity?

    @Query("SELECT * FROM weather_cache WHERE cityId = :cityId ORDER BY fetchedAtTimestamp DESC LIMIT 1")
    suspend fun getLatestForCity(cityId: String): WeatherCacheEntity?

    @Query("SELECT * FROM weather_cache ORDER BY fetchedAtTimestamp DESC LIMIT 1")
    suspend fun getAnyLatest(): WeatherCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdate(entity: WeatherCacheEntity)

    @Query("SELECT * FROM weather_cache")
    fun getAllCachedReports(): Flow<List<WeatherCacheEntity>>

    @Query("DELETE FROM weather_cache WHERE fetchedAtTimestamp < :expiryTimestamp")
    suspend fun clearExpired(expiryTimestamp: Long)

    @Query("DELETE FROM weather_cache")
    suspend fun clearAll()
}
