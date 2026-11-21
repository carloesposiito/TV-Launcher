package it.tvlauncher.home.weather

import it.tvlauncher.home.data.TempUnit
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Open-Meteo: free, no API key. Forecast and city search. */
object WeatherClient {
    private const val FORECAST = "https://api.open-meteo.com/v1/forecast"
    private const val GEOCODING = "https://geocoding-api.open-meteo.com/v1/search"

    /** Raw forecast JSON for [place]; parse it with [WeatherParser]. */
    suspend fun forecastJson(place: Place, unit: TempUnit): String {
        val url = String.format(
            Locale.US,
            "%s?latitude=%.4f&longitude=%.4f&current=temperature_2m,weather_code,is_day" +
                "&daily=weather_code,temperature_2m_max,temperature_2m_min" +
                "&timezone=auto&forecast_days=5&temperature_unit=%s",
            FORECAST, place.latitude, place.longitude, unit.apiName,
        )
        return get(url)
    }

    suspend fun search(query: String): List<Place> {
        val name = URLEncoder.encode(query, "UTF-8")
        return GeocodingParser.parse(get("$GEOCODING?name=$name&count=8&language=it&format=json"))
    }

    private suspend fun get(url: String): String = withContext(Dispatchers.IO) {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 10_000
            conn.readTimeout = 15_000
            if (conn.responseCode !in 200..299) throw IOException("HTTP ${conn.responseCode}")
            conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }
}
