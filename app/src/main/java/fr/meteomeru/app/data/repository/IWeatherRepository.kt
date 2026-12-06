package fr.meteomeru.app.data.repository

import fr.meteomeru.app.data.model.AirQuality
import fr.meteomeru.app.data.model.CityLocation
import fr.meteomeru.app.data.model.MeruWeatherReport
import fr.meteomeru.app.data.model.WeatherSource

/**
 * Interface defining the Weather Repository contract for Méru and multi-city locations.
 * Facilitates Clean Architecture, testability, and constructor dependency injection.
 */
interface IWeatherRepository {
    /**
     * Fetches real-time weather observations, forecasts, air quality indices,
     * and evaluates meteorological vigilance alerts for Méru.
     *
     * @param source The meteorological forecasting model requested (e.g. AROME HD, Best Match, ECMWF).
     * @return [MeruWeatherReport] containing comprehensive live weather data.
     */
    suspend fun getMeruWeather(source: WeatherSource): MeruWeatherReport

    /**
     * Fetches weather report for any specified [CityLocation] coordinates.
     */
    suspend fun getWeatherForLocation(location: CityLocation, source: WeatherSource): MeruWeatherReport

    /**
     * Retrieves the cached report from local Room storage for an explicit location and source.
     */
    suspend fun getCachedReportForLocation(location: CityLocation, source: WeatherSource): MeruWeatherReport?

    /**
     * Clears local and in-memory weather cache.
     */
    suspend fun clearCache() {}
}
