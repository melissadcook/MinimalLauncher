package com.example.minimallauncher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WeatherParserTest {

    @Test
    fun mapsEnvironmentCanadaIconCodesToCategories() {
        assertEquals(WeatherConditionType.CLEAR, EnvironmentCanadaWeatherParser.mapEcccIconCode(0))
        assertEquals(WeatherConditionType.CLEAR, EnvironmentCanadaWeatherParser.mapEcccIconCode(31))
        assertEquals(WeatherConditionType.PARTLY_CLOUDY, EnvironmentCanadaWeatherParser.mapEcccIconCode(2))
        assertEquals(WeatherConditionType.CLOUDY, EnvironmentCanadaWeatherParser.mapEcccIconCode(10))
        assertEquals(WeatherConditionType.RAIN, EnvironmentCanadaWeatherParser.mapEcccIconCode(12))
        assertEquals(WeatherConditionType.SNOW, EnvironmentCanadaWeatherParser.mapEcccIconCode(16))
        assertEquals(WeatherConditionType.STORM, EnvironmentCanadaWeatherParser.mapEcccIconCode(19))
        assertEquals(WeatherConditionType.FOG, EnvironmentCanadaWeatherParser.mapEcccIconCode(24))
    }

    @Test
    fun mapsWmoWeatherCodesToLabelsAndCategories() {
        assertEquals("Clear" to WeatherConditionType.CLEAR, EnvironmentCanadaWeatherParser.mapWmoCode(0))
        assertEquals("Snow" to WeatherConditionType.SNOW, EnvironmentCanadaWeatherParser.mapWmoCode(73))
        assertEquals("Rain" to WeatherConditionType.RAIN, EnvironmentCanadaWeatherParser.mapWmoCode(61))
        assertEquals("Thunderstorm" to WeatherConditionType.STORM, EnvironmentCanadaWeatherParser.mapWmoCode(95))
    }

    @Test
    fun resolvesCanadianTimeZonesToFallbackCoordinates() {
        val regina = WeatherRepository.fallbackCoordinatesForTimeZone("America/Regina")
        assertEquals("Regina", regina.fallbackCity)

        val toronto = WeatherRepository.fallbackCoordinatesForTimeZone("America/Toronto")
        assertEquals("Toronto", toronto.fallbackCity)
    }

    @Test
    fun stalenessThresholdIsFiveMinutes() {
        val fetchedAt = 1_000_000L
        val snapshot = WeatherSnapshot(
            temperatureC = -5,
            condition = "Clear",
            locationName = "Regina",
            conditionType = WeatherConditionType.CLEAR,
            fetchedAtMillis = fetchedAt
        )
        assertFalse(WeatherRepository.isStale(snapshot, nowMillis = fetchedAt + 4L * 60L * 1000L))
        assertTrue(WeatherRepository.isStale(snapshot, nowMillis = fetchedAt + 5L * 60L * 1000L))
    }

    @Test
    fun highLatitudeDistanceScalesLongitudeByCosine() {
        // At 60°N, cos(60°) = 0.5, so 1.0° east (~55 km) is closer than 0.8° north (~89 km).
        val eastDistSq = EnvironmentCanadaWeatherParser.coordinateDistanceSquared(
            lat = 60.0,
            lon = -113.0,
            targetLat = 60.0,
            targetLon = -114.0
        )
        val northDistSq = EnvironmentCanadaWeatherParser.coordinateDistanceSquared(
            lat = 60.8,
            lon = -114.0,
            targetLat = 60.0,
            targetLon = -114.0
        )
        assertTrue(eastDistSq < northDistSq)
    }

    @Test
    fun rejectsNullIslandAndOutOfRangeCoordinates() {
        assertFalse(WeatherRepository.isValidCoordinates(0.0, 0.0))
        assertFalse(WeatherRepository.isValidCoordinates(Double.NaN, -104.6))
        assertFalse(WeatherRepository.isValidCoordinates(95.0, -104.6))
        assertFalse(WeatherRepository.isValidCoordinates(50.4, 200.0))
        assertTrue(WeatherRepository.isValidCoordinates(50.4452, -104.6189))
    }
}
