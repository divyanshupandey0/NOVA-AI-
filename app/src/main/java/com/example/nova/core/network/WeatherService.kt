package com.example.nova.core.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject
import java.net.URLEncoder

data class WeatherReport(
    val city: String,
    val country: String,
    val temperatureCelsius: Double,
    val apparentCelsius: Double,
    val humidityPercent: Int,
    val windKmh: Double,
    val condition: String
)

class WeatherService {
    suspend fun fetchWeather(cityQuery: String): Result<WeatherReport> = withContext(Dispatchers.IO) {
        runCatching {
            val encodedCity = URLEncoder.encode(cityQuery.trim(), "UTF-8")
            val geoUrl = "https://geocoding-api.open-meteo.com/v1/search?name=$encodedCity&count=1&language=en&format=json"
            val geoJson = executeGet(geoUrl)
            val results = geoJson.optJSONArray("results")
                ?: throw IllegalStateException("Could not find location \"$cityQuery\".")
            if (results.length() == 0) {
                throw IllegalStateException("No matching city found for \"$cityQuery\".")
            }
            val place = results.getJSONObject(0)
            val lat = place.getDouble("latitude")
            val lon = place.getDouble("longitude")
            val cityName = place.optString("name", cityQuery)
            val country = place.optString("country", "")

            val forecastUrl =
                "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
                    "&current=temperature_2m,relative_humidity_2m,apparent_temperature,weather_code,wind_speed_10m"
            val forecastJson = executeGet(forecastUrl)
            val current = forecastJson.getJSONObject("current")
            val code = current.optInt("weather_code", 0)

            WeatherReport(
                city = cityName,
                country = country,
                temperatureCelsius = current.getDouble("temperature_2m"),
                apparentCelsius = current.optDouble("apparent_temperature", current.getDouble("temperature_2m")),
                humidityPercent = current.optInt("relative_humidity_2m", 0),
                windKmh = current.optDouble("wind_speed_10m", 0.0),
                condition = weatherCodeToLabel(code)
            )
        }
    }

    private fun executeGet(url: String): JSONObject {
        val request = Request.Builder().url(url).get().build()
        NetworkModule.okHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("Weather API returned HTTP ${response.code}")
            }
            val body = response.body?.string() ?: throw IllegalStateException("Empty weather response")
            return JSONObject(body)
        }
    }

    private fun weatherCodeToLabel(code: Int): String = when (code) {
        0 -> "Clear sky"
        1, 2, 3 -> "Partly cloudy"
        45, 48 -> "Foggy"
        51, 53, 55 -> "Drizzle"
        61, 63, 65 -> "Rain"
        71, 73, 75 -> "Snow"
        80, 81, 82 -> "Rain showers"
        95, 96, 99 -> "Thunderstorm"
        else -> "Variable conditions"
    }
}
