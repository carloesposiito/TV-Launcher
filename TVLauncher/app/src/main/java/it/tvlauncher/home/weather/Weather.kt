package it.tvlauncher.home.weather

import java.time.LocalDate
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

class WeatherParseException(message: String, cause: Throwable? = null) : Exception(message, cause)

enum class Condition(val label: String) {
    CLEAR("Sereno"),
    PARTLY("Poco nuvoloso"),
    CLOUDY("Nuvoloso"),
    FOG("Nebbia"),
    DRIZZLE("Pioggerella"),
    RAIN("Pioggia"),
    SNOW("Neve"),
    STORM("Temporale"),
}

/** WMO weather interpretation codes as returned by Open-Meteo. */
object Wmo {
    fun condition(code: Int): Condition = when (code) {
        0, 1 -> Condition.CLEAR
        2 -> Condition.PARTLY
        3 -> Condition.CLOUDY
        45, 48 -> Condition.FOG
        51, 53, 55, 56, 57 -> Condition.DRIZZLE
        61, 63, 65, 66, 67, 80, 81, 82 -> Condition.RAIN
        71, 73, 75, 77, 85, 86 -> Condition.SNOW
        95, 96, 99 -> Condition.STORM
        else -> Condition.CLOUDY
    }
}

data class DayForecast(val date: LocalDate, val condition: Condition, val max: Double, val min: Double)

data class Weather(
    val temperature: Double,
    val condition: Condition,
    val isDay: Boolean,
    val days: List<DayForecast>,
    val fetchedAt: Long,
) {
    val todayMax: Double get() = days.firstOrNull()?.max ?: temperature
    val todayMin: Double get() = days.firstOrNull()?.min ?: temperature
}

object WeatherParser {
    fun parse(json: String, now: Long): Weather {
        try {
            val root = JSONObject(json)
            if (root.optBoolean("error", false)) {
                throw WeatherParseException("Risposta di errore: ${root.optString("reason")}")
            }
            val current = root.optJSONObject("current")
                ?: throw WeatherParseException("Risposta senza dati attuali")
            val daily = root.optJSONObject("daily")
            return Weather(
                temperature = current.getDouble("temperature_2m"),
                condition = Wmo.condition(current.getInt("weather_code")),
                isDay = current.optInt("is_day", 1) != 0,
                days = daily?.let(::parseDays) ?: emptyList(),
                fetchedAt = now,
            )
        } catch (e: JSONException) {
            throw WeatherParseException("JSON non valido", e)
        }
    }

    private fun parseDays(daily: JSONObject): List<DayForecast> {
        val dates = daily.optJSONArray("time") ?: return emptyList()
        val codes = daily.optJSONArray("weather_code") ?: return emptyList()
        val maxes = daily.optJSONArray("temperature_2m_max") ?: return emptyList()
        val mins = daily.optJSONArray("temperature_2m_min") ?: return emptyList()
        val n = minOf(dates.length(), codes.length(), maxes.length(), mins.length())
        val out = ArrayList<DayForecast>(n)
        for (i in 0 until n) {
            // The API pads missing values with null: stop at the first incomplete day.
            if (codes.isNull(i) || maxes.isNull(i) || mins.isNull(i)) break
            out += DayForecast(
                date = LocalDate.parse(dates.getString(i)),
                condition = Wmo.condition(codes.getInt(i)),
                max = maxes.getDouble(i),
                min = mins.getDouble(i),
            )
        }
        return out
    }
}

data class Place(
    val name: String,
    val region: String?,
    val country: String?,
    val latitude: Double,
    val longitude: Double,
) {
    val display: String get() = listOfNotNull(name, region, country).joinToString(", ")
}

object GeocodingParser {
    fun parse(json: String): List<Place> {
        try {
            val results = JSONObject(json).optJSONArray("results") ?: return emptyList()
            return results.objects().mapNotNull { o ->
                if (!o.has("latitude") || !o.has("longitude") || !o.has("name")) return@mapNotNull null
                Place(
                    name = o.getString("name"),
                    region = o.optString("admin1").ifBlank { null },
                    country = o.optString("country").ifBlank { null },
                    latitude = o.getDouble("latitude"),
                    longitude = o.getDouble("longitude"),
                )
            }
        } catch (e: JSONException) {
            throw WeatherParseException("JSON non valido", e)
        }
    }

    private fun JSONArray.objects(): List<JSONObject> = (0 until length()).mapNotNull { optJSONObject(it) }
}
