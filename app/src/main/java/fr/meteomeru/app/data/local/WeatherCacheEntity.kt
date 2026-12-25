package fr.meteomeru.app.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "weather_cache",
    indices = [
        Index(value = ["cityId"]),
        Index(value = ["fetchedAtTimestamp"])
    ]
)
data class WeatherCacheEntity(
    @PrimaryKey
    val cacheKey: String, // e.g. "meru_meteofrance" or "${cityId}_${sourceId}"
    val cityId: String,
    val sourceId: String,
    val cityName: String,
    val forecastJson: String,
    val probJson: String?,
    val aqiJson: String?,
    val fetchedAtTimestamp: Long,
    val officialVigilanceJson: String? = null,
    val officialVigilanceTimestampMs: Long = 0L
)
