package fr.meteomeru.app

import fr.meteomeru.app.data.model.AirQuality
import fr.meteomeru.app.data.model.WeatherSource
import fr.meteomeru.app.data.repository.WeatherRepository

internal fun createTestSampleReport(
    source: WeatherSource = WeatherSource.AROME_HD
  ): fr.meteomeru.app.data.model.MeruWeatherReport {
    val current = fr.meteomeru.app.data.model.CurrentConditions(
      temperature = 16.0,
      apparentTemperature = 15.2,
      humidity = 68,
      windSpeed = 14.0,
      windGusts = 24.0,
      windDirection = 225,
      precipitation = 0.0,
      weatherCode = 2,
      surfacePressure = 1016.0,
      isDay = true,
      timeFormatted = "14:00",
      dewPoint = 10.1,
      visibilityMeters = 10000.0
    )
    val hourly = (0 until 25).map { idx ->
      val h = (14 + idx) % 24
      fr.meteomeru.app.data.model.HourlyForecast(
        timeFormatted = "2026-10-10T${String.format("%02d", h)}:00",
        hourLabel = "${String.format("%02d", h)}h",
        temperature = 14.0 + (idx % 5),
        precipitationProbability = if (idx == 4) 30 else 10,
        precipitationAmount = 0.0,
        weatherCode = 2,
        windSpeed = 14.0,
        windGusts = 22.0,
        humidity = 68,
        isDay = h in 7..19,
        surfacePressure = 1016.0
      )
    }
    val dayNames = listOf("Aujourd'hui", "Demain", "Mercredi", "Jeudi", "Vendredi", "Samedi", "Dimanche")
    val daily = dayNames.mapIndexed { idx, name ->
      fr.meteomeru.app.data.model.DailyForecast(
        dateLabel = "${10 + idx} oct.",
        dayOfWeek = name,
        tempMax = 18.0 - idx * 0.4,
        tempMin = 9.5 + idx * 0.2,
        precipitationProbability = 15,
        precipitationSum = 0.2,
        windSpeedMax = 18.0,
        windGustsMax = 28.0,
        weatherCode = 2,
        sunrise = "07h58",
        sunset = "19h12",
        uvIndexMax = 3.5,
        modelName = WeatherRepository.resolveDailyModelName(source, idx, isMetropolitanFrance = true)
      )
    }
    return fr.meteomeru.app.data.model.MeruWeatherReport(
      cityName = "Méru",
      postalCode = "60110",
      department = "Oise (60)",
      region = "Hauts-de-France",
      latitude = 49.2372,
      longitude = 2.1350,
      elevationMeters = 90,
      activeSource = source,
      lastUpdated = "14:00",
      current = current,
      hourly = hourly,
      daily = daily,
      airQuality = AirQuality.fromEaqi(18, pm25 = 6.0, pm10 = 12.0, no2 = 14.0, o3 = 42.0, uv = 3.5),
      alerts = emptyList(),
      generalVigilance = fr.meteomeru.app.data.model.VigilanceLevel.VERT,
      timezoneId = "Europe/Paris"
    )
  }
