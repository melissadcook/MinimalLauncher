package com.example.minimallauncher

import java.time.ZoneId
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
    fun infersConditionTypeFromTextWhenEcccOmitsIconCode() {
        assertEquals(
            WeatherConditionType.SNOW,
            EnvironmentCanadaWeatherParser.inferConditionTypeFromText("Snow and blowing snow")
        )
        assertEquals(
            WeatherConditionType.STORM,
            EnvironmentCanadaWeatherParser.inferConditionTypeFromText("Severe Thunderstorm")
        )
        assertEquals(
            WeatherConditionType.RAIN,
            EnvironmentCanadaWeatherParser.inferConditionTypeFromText("Light rain showers")
        )
        assertEquals(
            WeatherConditionType.FOG,
            EnvironmentCanadaWeatherParser.inferConditionTypeFromText("Smoke and haze")
        )
        assertEquals(
            WeatherConditionType.CLEAR,
            EnvironmentCanadaWeatherParser.inferConditionTypeFromText("Sunny")
        )
    }

    @Test
    fun mapsWmoWeatherCodesToLabelsAndCategories() {
        assertEquals("Clear" to WeatherConditionType.CLEAR, EnvironmentCanadaWeatherParser.mapWmoCode(0))
        assertEquals("Snow" to WeatherConditionType.SNOW, EnvironmentCanadaWeatherParser.mapWmoCode(73))
        assertEquals("Rain" to WeatherConditionType.RAIN, EnvironmentCanadaWeatherParser.mapWmoCode(61))
        assertEquals("Thunderstorm" to WeatherConditionType.STORM, EnvironmentCanadaWeatherParser.mapWmoCode(95))
    }

    @Test
    fun resolvesCanadianTimeZonesToFallbackCoordinatesWithStationIds() {
        val regina = WeatherRepository.fallbackCoordinatesForTimeZone("America/Regina")
        assertEquals("Regina", regina.fallbackCity)
        assertEquals("sk-32", regina.stationId)

        val toronto = WeatherRepository.fallbackCoordinatesForTimeZone("America/Toronto")
        assertEquals("Toronto", toronto.fallbackCity)
        assertEquals("on-143", toronto.stationId)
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

    @Test
    fun searchesOfflineCanadianCitiesAccentInsensitivelyAndManagesSavedList() {
        val montreal = CanadianCitiesCatalog.searchOffline("montreal")
        assertTrue(montreal.any { it.id == "qc-147" && it.name == "Montréal" })

        val sask = CanadianCitiesCatalog.searchOffline("saskatchewan")
        assertTrue(sask.any { it.id == "sk-32" })
        assertTrue(sask.any { it.id == "sk-40" })

        val regina = CanadianCitiesCatalog.CITIES.first { it.id == "sk-32" }
        val saskatoon = CanadianCitiesCatalog.CITIES.first { it.id == "sk-40" }
        val added = WeatherLocationsRepository.addCity(
            WeatherLocationsRepository.addCity(emptyList(), regina),
            saskatoon
        )
        assertEquals(listOf("sk-40", "sk-32"), added.map { it.id })
        val removed = WeatherLocationsRepository.removeCity(added, saskatoon)
        assertEquals(listOf("sk-32"), removed.map { it.id })
    }

    @Test
    fun classifiesAqhiRiskAndCompassDirectionAccurately() {
        assertEquals("2", AqhiReading(2.17, "Regina").displayNumber)
        assertEquals("Low", AqhiReading(2.17, "Regina").riskLabel)
        assertEquals("Moderate", AqhiReading(5.2, "Regina").riskLabel)
        assertEquals("High", AqhiReading(8.0, "Regina").riskLabel)
        assertEquals("10+", AqhiReading(11.4, "Regina").displayNumber)
        assertEquals("Very High", AqhiReading(11.4, "Regina").riskLabel)

        assertEquals("N", EnvironmentCanadaWeatherParser.compassDirectionFromDegrees(0.0))
        assertEquals("E", EnvironmentCanadaWeatherParser.compassDirectionFromDegrees(90.0))
        assertEquals("SW", EnvironmentCanadaWeatherParser.compassDirectionFromDegrees(225.0))
    }

    @Test
    fun formatsIsoHourAndRelativeAgeDeterministically() {
        val utc = ZoneId.of("UTC")
        assertEquals(
            "04:00",
            EnvironmentCanadaWeatherParser.formatIsoHour("2026-12-22T04:00:00Z", use24Hour = true, zoneId = utc)
        )
        assertEquals("Just now", EnvironmentCanadaWeatherParser.formatRelativeUpdateAge(100_000L, 120_000L))
        assertEquals("5m ago", EnvironmentCanadaWeatherParser.formatRelativeUpdateAge(100_000L, 400_000L))
        assertEquals("2h ago", EnvironmentCanadaWeatherParser.formatRelativeUpdateAge(0L, 2L * 3600_000L))
        assertEquals(
            "20:00",
            EnvironmentCanadaWeatherParser.formatIsoClockTime(
                "2026-12-22T14:00:00-06:00",
                use24Hour = true,
                zoneId = utc
            )
        )
    }

    @Test
    fun mergeAlertDetailsDoesNotCrossAttachUnrelatedAlerts() {
        val cityAlerts = listOf(
            WeatherAlert("WIND WARNING", "warning"),
            WeatherAlert("FREEZING RAIN WARNING", "warning")
        )
        val detailed = listOf(
            WeatherAlert("WIND WARNING", "warning", detailText = "Gusts to 90 km/h.")
        )
        val merged = EnvironmentCanadaWeatherParser.mergeAlertDetails(cityAlerts, detailed)
        assertEquals("Gusts to 90 km/h.", merged[0].detailText)
        assertEquals(null, merged[1].detailText)
    }
}
