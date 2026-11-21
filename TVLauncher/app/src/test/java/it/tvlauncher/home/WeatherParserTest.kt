package it.tvlauncher.home

import it.tvlauncher.home.weather.Condition
import it.tvlauncher.home.weather.GeocodingParser
import it.tvlauncher.home.weather.WeatherParseException
import it.tvlauncher.home.weather.WeatherParser
import it.tvlauncher.home.weather.Wmo
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WeatherParserTest {
    private val sample = """
        {"latitude":41.9,"longitude":12.5,
         "current":{"time":"2026-11-21T10:00","temperature_2m":14.3,"weather_code":2,"is_day":1},
         "daily":{"time":["2026-11-21","2026-11-22","2026-11-23"],
                  "weather_code":[2,61,95],
                  "temperature_2m_max":[17.1,15.0,13.4],
                  "temperature_2m_min":[9.2,8.8,7.0]}}
    """.trimIndent()

    @Test
    fun parsesCurrentAndDays() {
        val w = WeatherParser.parse(sample, now = 1234L)
        assertEquals(14.3, w.temperature, 0.001)
        assertEquals(Condition.PARTLY, w.condition)
        assertTrue(w.isDay)
        assertEquals(1234L, w.fetchedAt)
        assertEquals(3, w.days.size)
        assertEquals(LocalDate.of(2026, 11, 21), w.days[0].date)
        assertEquals(Condition.RAIN, w.days[1].condition)
        assertEquals(Condition.STORM, w.days[2].condition)
        assertEquals(17.1, w.days[0].max, 0.001)
        assertEquals(7.0, w.days[2].min, 0.001)
    }

    @Test
    fun todayHelpersUseFirstDay() {
        val w = WeatherParser.parse(sample, now = 0L)
        assertEquals(17.1, w.todayMax, 0.001)
        assertEquals(9.2, w.todayMin, 0.001)
    }

    @Test
    fun nightWhenIsDayIsZero() {
        val night = sample.replace("\"is_day\":1", "\"is_day\":0")
        assertFalse(WeatherParser.parse(night, 0L).isDay)
    }

    @Test
    fun missingIsDayDefaultsToDay() {
        val noFlag = sample.replace(",\"is_day\":1", "")
        assertTrue(WeatherParser.parse(noFlag, 0L).isDay)
    }

    @Test
    fun ignoresTrailingNullsInDaily() {
        val withNull = sample.replace("[17.1,15.0,13.4]", "[17.1,15.0,null]")
        val w = WeatherParser.parse(withNull, 0L)
        assertEquals(2, w.days.size)
    }

    @Test(expected = WeatherParseException::class)
    fun garbageThrows() {
        WeatherParser.parse("not json", 0L)
    }

    @Test(expected = WeatherParseException::class)
    fun missingCurrentThrows() {
        WeatherParser.parse("""{"daily":{}}""", 0L)
    }

    @Test(expected = WeatherParseException::class)
    fun errorPayloadThrows() {
        WeatherParser.parse("""{"error":true,"reason":"bad"}""", 0L)
    }

    @Test
    fun wmoCodesMapToConditions() {
        assertEquals(Condition.CLEAR, Wmo.condition(0))
        assertEquals(Condition.CLEAR, Wmo.condition(1))
        assertEquals(Condition.PARTLY, Wmo.condition(2))
        assertEquals(Condition.CLOUDY, Wmo.condition(3))
        assertEquals(Condition.FOG, Wmo.condition(45))
        assertEquals(Condition.DRIZZLE, Wmo.condition(53))
        assertEquals(Condition.RAIN, Wmo.condition(65))
        assertEquals(Condition.RAIN, Wmo.condition(82))
        assertEquals(Condition.SNOW, Wmo.condition(73))
        assertEquals(Condition.SNOW, Wmo.condition(86))
        assertEquals(Condition.STORM, Wmo.condition(99))
        assertEquals(Condition.CLOUDY, Wmo.condition(1234)) // unknown: neutral fallback
    }
}

class GeocodingParserTest {
    @Test
    fun parsesPlaces() {
        val json = """
            {"results":[
              {"id":1,"name":"Roma","latitude":41.89193,"longitude":12.51133,"country":"Italia","admin1":"Lazio"},
              {"id":2,"name":"Roma","latitude":-26.57,"longitude":148.79,"country":"Australia"}
            ],"generationtime_ms":0.5}
        """.trimIndent()
        val places = GeocodingParser.parse(json)
        assertEquals(2, places.size)
        assertEquals("Roma", places[0].name)
        assertEquals("Lazio", places[0].region)
        assertNull(places[1].region)
        assertEquals("Roma, Lazio, Italia", places[0].display)
        assertEquals("Roma, Australia", places[1].display)
        assertEquals(41.89193, places[0].latitude, 0.00001)
    }

    @Test
    fun noResultsKeyMeansEmpty() {
        assertTrue(GeocodingParser.parse("""{"generationtime_ms":0.2}""").isEmpty())
    }

    @Test(expected = WeatherParseException::class)
    fun garbageThrows() {
        GeocodingParser.parse("<html>")
    }

    @Test
    fun skipsEntriesWithoutCoordinates() {
        val json = """{"results":[{"name":"X"},{"name":"Y","latitude":1.0,"longitude":2.0}]}"""
        assertEquals(listOf("Y"), GeocodingParser.parse(json).map { it.name })
    }
}
