package fr.meteomeru.app.data.api

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class CurrentWeatherDto(
    @param:Json(name = "time") val time: String? = null,
    @param:Json(name = "temperature_2m") val temperature: Double? = null,
    @param:Json(name = "apparent_temperature") val apparentTemperature: Double? = null,
    @param:Json(name = "relative_humidity_2m") val relativeHumidity: Int? = null,
    @param:Json(name = "precipitation") val precipitation: Double? = null,
    @param:Json(name = "weather_code") val weatherCode: Int? = null,
    @param:Json(name = "wind_speed_10m") val windSpeed: Double? = null,
    @param:Json(name = "wind_direction_10m") val windDirection: Int? = null,
    @param:Json(name = "wind_gusts_10m") val windGusts: Double? = null,
    @param:Json(name = "surface_pressure") val surfacePressure: Double? = null,
    @param:Json(name = "pressure_msl") val pressureMsl: Double? = null,
    @param:Json(name = "dew_point_2m") val dewPoint: Double? = null,
    @param:Json(name = "visibility") val visibility: Double? = null,
    @param:Json(name = "is_day") val isDay: Int? = null,
    @param:Json(name = "soil_temperature_0_to_7cm") val soilTemperature0to7cm: Double? = null,
    @param:Json(name = "soil_moisture_0_to_7cm") val soilMoisture0to7cm: Double? = null
)

@JsonClass(generateAdapter = true)
data class HourlyWeatherDto(
    @param:Json(name = "time") val time: List<String?>? = null,
    @param:Json(name = "temperature_2m") val temperature: List<Double?>? = null,
    @param:Json(name = "relative_humidity_2m") val relativeHumidity: List<Int?>? = null,
    @param:Json(name = "precipitation_probability") val precipitationProbability: List<Int?>? = null,
    @param:Json(name = "precipitation") val precipitation: List<Double?>? = null,
    @param:Json(name = "weather_code") val weatherCode: List<Int?>? = null,
    @param:Json(name = "wind_speed_10m") val windSpeed: List<Double?>? = null,
    @param:Json(name = "wind_direction_10m") val windDirection: List<Int?>? = null,
    @param:Json(name = "wind_gusts_10m") val windGusts: List<Double?>? = null,
    @param:Json(name = "surface_pressure") val surfacePressure: List<Double?>? = null,
    @param:Json(name = "pressure_msl") val pressureMsl: List<Double?>? = null,
    @param:Json(name = "cloud_cover") val cloudCover: List<Int?>? = null,
    @param:Json(name = "cloud_cover_low") val cloudCoverLow: List<Int?>? = null,
    @param:Json(name = "cloud_cover_mid") val cloudCoverMid: List<Int?>? = null,
    @param:Json(name = "cloud_cover_high") val cloudCoverHigh: List<Int?>? = null,
    @param:Json(name = "dew_point_2m") val dewPoint: List<Double?>? = null,
    @param:Json(name = "visibility") val visibility: List<Double?>? = null,
    @param:Json(name = "is_day") val isDay: List<Int?>? = null,
    @param:Json(name = "soil_temperature_0_to_7cm") val soilTemperature0to7cm: List<Double?>? = null,
    @param:Json(name = "soil_moisture_0_to_7cm") val soilMoisture0to7cm: List<Double?>? = null
)

@JsonClass(generateAdapter = true)
data class DailyWeatherDto(
    @param:Json(name = "time") val time: List<String?>? = null,
    @param:Json(name = "weather_code") val weatherCode: List<Int?>? = null,
    @param:Json(name = "temperature_2m_max") val temperatureMax: List<Double?>? = null,
    @param:Json(name = "temperature_2m_min") val temperatureMin: List<Double?>? = null,
    @param:Json(name = "precipitation_probability_max") val precipitationProbabilityMax: List<Int?>? = null,
    @param:Json(name = "precipitation_sum") val precipitationSum: List<Double?>? = null,
    @param:Json(name = "wind_speed_10m_max") val windSpeedMax: List<Double?>? = null,
    @param:Json(name = "wind_gusts_10m_max") val windGustsMax: List<Double?>? = null,
    @param:Json(name = "sunrise") val sunrise: List<String?>? = null,
    @param:Json(name = "sunset") val sunset: List<String?>? = null,
    @param:Json(name = "uv_index_max") val uvIndexMax: List<Double?>? = null,
    @param:Json(name = "sunshine_duration") val sunshineDuration: List<Double?>? = null
)

@JsonClass(generateAdapter = true)
data class Minutely15WeatherDto(
    @param:Json(name = "time") val time: List<String?>? = null,
    @param:Json(name = "precipitation") val precipitation: List<Double?>? = null
)

@JsonClass(generateAdapter = true)
data class ForecastResponseDto(
    @param:Json(name = "latitude") val latitude: Double? = null,
    @param:Json(name = "longitude") val longitude: Double? = null,
    @param:Json(name = "elevation") val elevation: Double? = null,
    @param:Json(name = "timezone") val timezone: String? = null,
    @param:Json(name = "current") val current: CurrentWeatherDto? = null,
    @param:Json(name = "minutely_15") val minutely15: Minutely15WeatherDto? = null,
    @param:Json(name = "hourly") val hourly: HourlyWeatherDto? = null,
    @param:Json(name = "daily") val daily: DailyWeatherDto? = null
)

@JsonClass(generateAdapter = true)
data class ArchiveDailyDto(
    @param:Json(name = "time") val time: List<String?>? = null,
    @param:Json(name = "temperature_2m_max") val temperatureMax: List<Double?>? = null,
    @param:Json(name = "temperature_2m_min") val temperatureMin: List<Double?>? = null,
    @param:Json(name = "precipitation_sum") val precipitationSum: List<Double?>? = null,
    @param:Json(name = "sunshine_duration") val sunshineDuration: List<Double?>? = null
)

@JsonClass(generateAdapter = true)
data class ArchiveResponseDto(
    @param:Json(name = "latitude") val latitude: Double? = null,
    @param:Json(name = "longitude") val longitude: Double? = null,
    @param:Json(name = "daily") val daily: ArchiveDailyDto? = null
)

@JsonClass(generateAdapter = true)
data class AirQualityCurrentDto(
    @param:Json(name = "time") val time: String? = null,
    @param:Json(name = "european_aqi") val europeanAqi: Int? = null,
    @param:Json(name = "pm10") val pm10: Double? = null,
    @param:Json(name = "pm2_5") val pm25: Double? = null,
    @param:Json(name = "nitrogen_dioxide") val no2: Double? = null,
    @param:Json(name = "ozone") val o3: Double? = null,
    @param:Json(name = "sulphur_dioxide") val so2: Double? = null,
    @param:Json(name = "uv_index") val uvIndex: Double? = null,
    @param:Json(name = "alder_pollen") val alderPollen: Double? = null,
    @param:Json(name = "birch_pollen") val birchPollen: Double? = null,
    @param:Json(name = "grass_pollen") val grassPollen: Double? = null,
    @param:Json(name = "mugwort_pollen") val mugwortPollen: Double? = null,
    @param:Json(name = "olive_pollen") val olivePollen: Double? = null,
    @param:Json(name = "ragweed_pollen") val ragweedPollen: Double? = null
)

@JsonClass(generateAdapter = true)
data class AirQualityResponseDto(
    @param:Json(name = "latitude") val latitude: Double? = null,
    @param:Json(name = "longitude") val longitude: Double? = null,
    @param:Json(name = "current") val current: AirQualityCurrentDto? = null
)

@JsonClass(generateAdapter = true)
data class GeocodingResultDto(
    @param:Json(name = "id") val id: Long? = null,
    @param:Json(name = "name") val name: String? = null,
    @param:Json(name = "latitude") val latitude: Double? = null,
    @param:Json(name = "longitude") val longitude: Double? = null,
    @param:Json(name = "country_code") val countryCode: String? = null,
    @param:Json(name = "country") val country: String? = null,
    @param:Json(name = "admin1") val admin1: String? = null,
    @param:Json(name = "admin2") val admin2: String? = null,
    @param:Json(name = "postcodes") val postcodes: List<String>? = null,
    @param:Json(name = "population") val population: Int? = null
)

@JsonClass(generateAdapter = true)
data class GeocodingResponseDto(
    @param:Json(name = "results") val results: List<GeocodingResultDto>? = null
)
