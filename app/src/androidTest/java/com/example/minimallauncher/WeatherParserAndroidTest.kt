package com.example.minimallauncher

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

/**
 * Instrumented tests verifying Environment Canada GeoJSON, AQHI, weather-alerts,
 * Open-Meteo GEM fallback, and disk cache serialization against Android's real org.json runtime.
 */
class WeatherParserAndroidTest {

    @Test
    fun parsesFullEcccSingleFeatureDetailReportIncludingWarningsHourlyAndPeriods() {
        val json = """
            {
              "id": "sk-32",
              "geometry": {"type": "Point", "coordinates": [-104.62, 50.45]},
              "properties": {
                "identifier": "sk-32",
                "name": {"en": "Regina", "fr": "Regina"},
                "region": {"en": "City of Regina"},
                "currentConditions": {
                  "temperature": {"value": {"en": -4.8}},
                  "condition": {"en": "Drifting Snow"},
                  "iconCode": {"format": "gif", "value": 25},
                  "windChill": {"value": {"en": -14}},
                  "relativeHumidity": {"value": {"en": 85}},
                  "dewpoint": {"value": {"en": -7.0}},
                  "pressure": {"value": {"en": 99.8}, "tendency": {"en": "falling"}},
                  "wind": {
                    "speed": {"value": {"en": 42}},
                    "gust": {"value": {"en": 55}},
                    "direction": {"value": {"en": "ESE"}}
                  },
                  "station": {"value": {"en": "Regina Int'l Airport"}},
                  "timestamp": {"en": "2026-12-22T03:00:00Z"}
                },
                "warnings": [
                  {
                    "type": {"en": "warning"},
                    "alertColourLevel": {"en": "orange"},
                    "description": {"en": "ORANGE WARNING - WINTER STORM"},
                    "expiryTime": {"en": "2026-12-22T08:15:31Z"}
                  }
                ],
                "hourlyForecastGroup": {
                  "hourlyForecasts": [
                    {
                      "timestamp": "2026-12-22T04:00:00Z",
                      "temperature": {"value": {"en": -5}},
                      "condition": {"en": "Periods of snow"},
                      "iconCode": {"value": 16},
                      "lop": {"value": {"en": 100}},
                      "wind": {"speed": {"value": {"en": 40}}, "direction": {"value": {"en": "E"}}}
                    }
                  ]
                },
                "forecastGroup": {
                  "regionalNormals": {
                    "temperature": [
                      {"class": {"en": "high"}, "value": {"en": -7}},
                      {"class": {"en": "low"}, "value": {"en": -18}}
                    ]
                  },
                  "forecasts": [
                    {
                      "period": {"textForecastName": {"en": "Tonight"}},
                      "abbreviatedForecast": {
                        "textSummary": {"en": "Periods of snow"},
                        "icon": {"value": 16}
                      },
                      "textSummary": {"en": "Periods of snow. Amount 2 to 4 cm. Low minus 10."},
                      "temperatures": {
                        "temperature": [{"class": {"en": "low"}, "value": {"en": -10}}]
                      },
                      "precipitation": {"textSummary": {"en": "Amount 2 to 4 cm."}}
                    },
                    {
                      "period": {"textForecastName": {"en": "Tuesday"}},
                      "abbreviatedForecast": {
                        "textSummary": {"en": "Cloudy"},
                        "icon": {"value": 10}
                      },
                      "textSummary": {"en": "Cloudy. High minus 9."},
                      "temperatures": {
                        "temperature": [{"class": {"en": "high"}, "value": {"en": -9}}]
                      }
                    }
                  ]
                },
                "riseSet": {
                  "sunrise": {"en": "2026-12-22T15:00:00Z"},
                  "sunset": {"en": "2026-12-22T23:01:00Z"}
                }
              }
            }
        """.trimIndent()

        val report = EnvironmentCanadaWeatherParser.parseCitypageDetailGeoJson(
            json = json,
            targetLat = 50.45,
            targetLon = -104.62,
            nowMillis = 123456L
        )
        assertNotNull(report)
        report!!
        assertEquals("sk-32", report.stationId)
        assertEquals("SK", report.provinceCode)
        assertEquals("Regina", report.snapshot.locationName)
        assertEquals(-5, report.snapshot.temperatureC)
        assertEquals(WeatherConditionType.SNOW, report.snapshot.conditionType)
        assertEquals(1, report.snapshot.activeAlertCount)
        assertEquals(-14, report.feelsLikeC)
        assertEquals("Wind Chill", report.feelsLikeLabel)
        assertEquals(42, report.windSpeedKmh)
        assertEquals(55, report.windGustKmh)
        assertEquals("ESE", report.windDirection)
        assertEquals(85, report.humidityPercent)
        assertEquals("Falling", report.pressureTendency)
        assertEquals(-7, report.normalHighC)
        assertEquals(-18, report.normalLowC)
        assertEquals(1, report.alerts.size)
        assertEquals("ORANGE WARNING - WINTER STORM", report.alerts[0].title)
        assertEquals(1, report.hourly.size)
        assertEquals(100, report.hourly[0].precipChancePercent)
        assertEquals(2, report.periods.size)
        assertEquals(-10, report.todayLowC)
        assertEquals(-9, report.todayHighC)
    }

    @Test
    fun parsesEcccFeatureWithMissingIconCodeUsingConditionTextFallback() {
        val json = """
            {
              "id": "sk-24",
              "geometry": {"type": "Point", "coordinates": [-105.53, 50.40]},
              "properties": {
                "identifier": "sk-24",
                "name": {"en": "Moose Jaw"},
                "currentConditions": {
                  "temperature": {"value": {"en": -4.2}},
                  "condition": {"en": "Snow and blowing snow"},
                  "iconCode": {"format": "gif"}
                }
              }
            }
        """.trimIndent()

        val report = EnvironmentCanadaWeatherParser.parseCitypageDetailGeoJson(json, 50.4, -105.53, 1L)
        assertNotNull(report)
        assertEquals(WeatherConditionType.SNOW, report!!.snapshot.conditionType)
        assertEquals("Moose Jaw", report.snapshot.locationName)
    }

    @Test
    fun parsesAqhiMergesAlertBulletinsAndRoundTripsCacheJson() {
        val aqhiJson = """
            {
              "features": [
                {
                  "geometry": {"coordinates": [-104.62, 50.45]},
                  "properties": {
                    "aqhi": 2.17,
                    "location_name_en": "Regina",
                    "observation_datetime": "2026-12-22T03:00:00Z"
                  }
                }
              ]
            }
        """.trimIndent()
        val aqhi = EnvironmentCanadaWeatherParser.parseAqhiGeoJson(aqhiJson, 50.45, -104.62)
        assertNotNull(aqhi)
        assertEquals("2", aqhi!!.displayNumber)

        val alertJson = """
            {
              "features": [
                {
                  "properties": {
                    "alert_name_en": "winter storm warning",
                    "alert_type": "warning",
                    "risk_colour_en": "orange",
                    "alert_text_en": "Heavy snow and blowing snow expected.",
                    "impact_en": "High",
                    "confidence_en": "High"
                  }
                }
              ]
            }
        """.trimIndent()
        val detailed = EnvironmentCanadaWeatherParser.parseWeatherAlertsGeoJson(alertJson)
        val merged = EnvironmentCanadaWeatherParser.mergeAlertDetails(
            cityAlerts = listOf(WeatherAlert("ORANGE WARNING - WINTER STORM", "warning")),
            detailedAlerts = detailed
        )
        assertEquals("Heavy snow and blowing snow expected.", merged[0].detailText)
        assertEquals("High", merged[0].impact)

        val report = WeatherDetailReport(
            snapshot = WeatherSnapshot(-5, "Drifting Snow", "Regina", WeatherConditionType.SNOW, 999L, 1, "sk-32"),
            stationId = "sk-32",
            stationName = "Regina Int'l Airport",
            provinceCode = "SK",
            feelsLikeC = -14,
            feelsLikeLabel = "Wind Chill",
            windSpeedKmh = 42,
            windGustKmh = 55,
            windDirection = "ESE",
            humidityPercent = 85,
            pressureKpa = 99.8,
            pressureTendency = "Falling",
            alerts = merged,
            hourly = listOf(HourlyForecastItem("2026-12-22T04:00:00Z", -5, "Snow", WeatherConditionType.SNOW, 80)),
            periods = listOf(ForecastPeriod("Tonight", "Snow", "Heavy snow tonight.", WeatherConditionType.SNOW, -10, false)),
            aqhi = aqhi,
            usedDeviceGps = true
        )
        val serialized = WeatherRepository.serializeDetailReport(report)
        val restored = WeatherRepository.deserializeDetailReport(serialized)
        assertNotNull(restored)
        assertEquals(report.snapshot, restored!!.snapshot)
        assertEquals(report.feelsLikeC, restored.feelsLikeC)
        assertEquals("Heavy snow and blowing snow expected.", restored.alerts[0].detailText)
        assertEquals("2", restored.aqhi?.displayNumber)
        assertEquals(true, restored.usedDeviceGps)
    }

    @Test
    fun handlesNullDewpointInCacheAndSlicesOpenMeteoFromCurrentHour() {
        val corruptCache = """
            {"tempC":-5,"cond":"Clear","loc":"Regina","type":"CLEAR","fetchedAt":100,"dewpointC":null,"pressureKpa":"bad"}
        """.trimIndent()
        val restored = WeatherRepository.deserializeDetailReport(corruptCache)
        assertNotNull(restored)
        assertEquals(null, restored!!.dewpointC)
        assertEquals(null, restored.pressureKpa)

        val openMeteo = """
            {
              "current": {"time": "2026-12-22T20:15", "temperature_2m": -6.0, "weather_code": 71},
              "hourly": {
                "time": ["2026-12-22T00:00", "2026-12-22T19:00", "2026-12-22T20:00", "2026-12-22T21:00"],
                "temperature_2m": [-10.0, -7.0, -6.0, -5.0],
                "weather_code": [0, 3, 71, 71]
              }
            }
        """.trimIndent()
        val parsed = EnvironmentCanadaWeatherParser.parseOpenMeteoDetailJson(openMeteo, "Regina", 50.45, -104.62, 1L)
        assertNotNull(parsed)
        assertEquals(2, parsed!!.hourly.size)
        assertEquals("2026-12-22T20:00", parsed.hourly[0].timestampIso)
    }
}
