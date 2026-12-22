package com.example.minimallauncher

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.CancellationSignal
import androidx.annotation.DrawableRes
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Immutable
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URISyntaxException
import java.net.URLEncoder
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale
import java.util.TimeZone
import kotlin.coroutines.coroutineContext
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

enum class WeatherConditionType(@param:DrawableRes val iconRes: Int) {
    CLEAR(R.drawable.ic_weather_clear),
    PARTLY_CLOUDY(R.drawable.ic_boring_weather),
    CLOUDY(R.drawable.ic_weather_cloudy),
    RAIN(R.drawable.ic_weather_rain),
    SNOW(R.drawable.ic_weather_snow),
    STORM(R.drawable.ic_weather_storm),
    FOG(R.drawable.ic_weather_fog)
}

@Immutable
data class WeatherSnapshot(
    val temperatureC: Int,
    val condition: String,
    val locationName: String,
    val conditionType: WeatherConditionType,
    val fetchedAtMillis: Long,
    val activeAlertCount: Int = 0,
    val stationId: String? = null
)

@Immutable
data class WeatherAlert(
    val title: String,
    val type: String,
    val severityColor: String? = null,
    val issuedAtIso: String? = null,
    val expiresAtIso: String? = null,
    val detailText: String? = null,
    val impact: String? = null,
    val confidence: String? = null,
    val url: String? = null
)

@Immutable
data class HourlyForecastItem(
    val timestampIso: String,
    val temperatureC: Int,
    val condition: String,
    val conditionType: WeatherConditionType,
    val precipChancePercent: Int? = null,
    val windSpeedKmh: Int? = null,
    val windDirection: String? = null,
    val feelsLikeC: Int? = null
)

@Immutable
data class ForecastPeriod(
    val name: String,
    val shortSummary: String,
    val fullSummary: String,
    val conditionType: WeatherConditionType,
    val temperatureC: Int? = null,
    val isHigh: Boolean = true,
    val lowTemperatureC: Int? = null,
    val precipChancePercent: Int? = null,
    val precipSummary: String? = null,
    val uvIndex: Int? = null
)

@Immutable
data class AqhiReading(
    val value: Double,
    val locationName: String,
    val observedAtIso: String? = null
) {
    val displayNumber: String
        get() {
            val rounded = value.roundToInt().coerceAtLeast(1)
            return if (rounded > 10) "10+" else rounded.toString()
        }

    val riskLabel: String
        get() = when {
            value < 3.5 -> "Low"
            value < 6.5 -> "Moderate"
            value <= 10.0 -> "High"
            else -> "Very High"
        }
}

@Immutable
data class WeatherDetailReport(
    val snapshot: WeatherSnapshot,
    val stationId: String? = null,
    val stationName: String? = null,
    val regionName: String? = null,
    val provinceCode: String? = null,
    val latitude: Double = Double.NaN,
    val longitude: Double = Double.NaN,
    val observedAtIso: String? = null,
    val feelsLikeC: Int? = null,
    val feelsLikeLabel: String? = null,
    val windSpeedKmh: Int? = null,
    val windGustKmh: Int? = null,
    val windDirection: String? = null,
    val humidityPercent: Int? = null,
    val dewpointC: Double? = null,
    val pressureKpa: Double? = null,
    val pressureTendency: String? = null,
    val sunriseIso: String? = null,
    val sunsetIso: String? = null,
    val normalHighC: Int? = null,
    val normalLowC: Int? = null,
    val alerts: List<WeatherAlert> = emptyList(),
    val hourly: List<HourlyForecastItem> = emptyList(),
    val periods: List<ForecastPeriod> = emptyList(),
    val aqhi: AqhiReading? = null,
    val sourceName: String = "Environment Canada",
    val usedDeviceGps: Boolean = false
) {
    val todayHighC: Int?
        get() = periods.firstOrNull { it.isHigh && it.temperatureC != null }?.temperatureC
            ?: hourly.maxOfOrNull { it.temperatureC }

    val todayLowC: Int?
        get() = periods.firstOrNull { !it.isHigh && it.temperatureC != null }?.temperatureC
            ?: periods.firstOrNull { it.lowTemperatureC != null }?.lowTemperatureC
            ?: hourly.minOfOrNull { it.temperatureC }
}

@Immutable
sealed interface WeatherUiState {
    data object Loading : WeatherUiState
    data class Ready(val snapshot: WeatherSnapshot, val isRefreshing: Boolean = false) : WeatherUiState
    data object Unavailable : WeatherUiState
}

@Immutable
sealed interface WeatherDetailUiState {
    data object Loading : WeatherDetailUiState
    data class Ready(
        val report: WeatherDetailReport,
        val isRefreshing: Boolean = false,
        val isOfflineFallback: Boolean = false
    ) : WeatherDetailUiState
    data object Unavailable : WeatherDetailUiState
}

internal data class WeatherCoordinates(
    val latitude: Double,
    val longitude: Double,
    val fallbackCity: String,
    val stationId: String? = null,
    val isFromDeviceGps: Boolean = false
)

/**
 * Parses Environment and Climate Change Canada (api.weather.gc.ca) realtime citypage GeoJSON,
 * AQHI observations, weather-alerts bulletins, and Open-Meteo's Environment Canada GEM fallback JSON.
 */
object EnvironmentCanadaWeatherParser {

    fun parseCitypageGeoJson(
        json: String,
        targetLat: Double,
        targetLon: Double,
        nowMillis: Long = System.currentTimeMillis()
    ): WeatherSnapshot? {
        return parseCitypageDetailGeoJson(
            json = json,
            targetLat = targetLat,
            targetLon = targetLon,
            nowMillis = nowMillis
        )?.snapshot
    }

    fun parseCitypageDetailGeoJson(
        json: String,
        targetLat: Double,
        targetLon: Double,
        nowMillis: Long = System.currentTimeMillis()
    ): WeatherDetailReport? {
        return try {
            val root = JSONObject(json)
            val features = root.optJSONArray("features")
            if (features != null) {
                var bestReport: WeatherDetailReport? = null
                var bestDistSq = Double.MAX_VALUE
                for (i in 0 until features.length()) {
                    val feature = features.optJSONObject(i) ?: continue
                    val coords = feature.optJSONObject("geometry")?.optJSONArray("coordinates")
                    val distSq = distanceSquared(coords, targetLat, targetLon)
                    if (distSq >= bestDistSq) continue
                    val parsed = parseSingleCitypageFeature(feature, nowMillis) ?: continue
                    bestDistSq = distSq
                    bestReport = parsed
                }
                bestReport
            } else if (root.has("properties")) {
                parseSingleCitypageFeature(root, nowMillis)
            } else {
                null
            }
        } catch (_: JSONException) {
            null
        } catch (_: RuntimeException) {
            null
        }
    }

    private fun parseSingleCitypageFeature(
        feature: JSONObject,
        nowMillis: Long
    ): WeatherDetailReport? {
        val properties = feature.optJSONObject("properties") ?: return null
        val current = properties.optJSONObject("currentConditions")
        val tempObj = current?.optJSONObject("temperature")
        var rawTemp = extractLocalizedDouble(tempObj)

        val hourlyList = parseHourlyForecasts(properties.optJSONObject("hourlyForecastGroup"))
        if (rawTemp.isNaN() || !rawTemp.isFinite()) {
            // Some rural stations occasionally omit currentConditions.temperature; fall back to first hourly value.
            val firstHourly = hourlyList.firstOrNull() ?: return null
            rawTemp = firstHourly.temperatureC.toDouble()
        }

        val coords = feature.optJSONObject("geometry")?.optJSONArray("coordinates")
        val lon = coords?.optDouble(0, Double.NaN) ?: Double.NaN
        val lat = coords?.optDouble(1, Double.NaN) ?: Double.NaN

        val stationId = properties.optString("identifier").trim()
            .ifBlank { feature.optString("id").trim() }
            .takeIf { it.isNotEmpty() }
        val city = extractLocalizedString(properties.opt("name")).orEmpty()
        val region = extractLocalizedString(properties.opt("region"))
        val provinceCode = CanadianCitiesCatalog.provinceCodeFromStationId(stationId)
            .takeIf { it.isNotEmpty() }

        val rawCondition = extractLocalizedString(current?.opt("condition")).orEmpty()
        val iconCode = extractIconCode(current?.optJSONObject("iconCode"))
        val conditionType = when {
            iconCode != null -> mapEcccIconCode(iconCode)
            rawCondition.isNotBlank() -> inferConditionTypeFromText(rawCondition)
            hourlyList.isNotEmpty() -> hourlyList.first().conditionType
            else -> WeatherConditionType.PARTLY_CLOUDY
        }
        val condition = rawCondition.ifBlank {
            hourlyList.firstOrNull()?.condition?.takeIf { it.isNotBlank() }
                ?: defaultConditionLabel(conditionType)
        }

        val alerts = parseWarnings(properties.optJSONArray("warnings"))
        val periods = parseForecastPeriods(properties.optJSONObject("forecastGroup"))
        val (normalHigh, normalLow) = parseRegionalNormals(properties.optJSONObject("forecastGroup"))

        val windChill = extractLocalizedDouble(current?.optJSONObject("windChill"))
        val humidex = extractLocalizedDouble(current?.optJSONObject("humidex"))
        val feelsLikeC: Int?
        val feelsLikeLabel: String?
        when {
            windChill.isFinite() -> {
                feelsLikeC = windChill.roundToInt()
                feelsLikeLabel = "Wind Chill"
            }
            humidex.isFinite() -> {
                feelsLikeC = humidex.roundToInt()
                feelsLikeLabel = "Humidex"
            }
            else -> {
                feelsLikeC = null
                feelsLikeLabel = null
            }
        }

        val windObj = current?.optJSONObject("wind")
        val windSpeed = extractLocalizedDouble(windObj?.optJSONObject("speed"))
            .takeIf { it.isFinite() }?.roundToInt()
        val windGust = extractLocalizedDouble(windObj?.optJSONObject("gust"))
            .takeIf { it.isFinite() }?.roundToInt()
        val windDir = extractLocalizedString(windObj?.optJSONObject("direction")?.opt("value"))
            ?: extractLocalizedString(windObj?.opt("direction"))

        val humidity = extractLocalizedDouble(current?.optJSONObject("relativeHumidity"))
            .takeIf { it.isFinite() }?.roundToInt()
        val dewpoint = extractLocalizedDouble(current?.optJSONObject("dewpoint"))
            .takeIf { it.isFinite() }

        val pressureObj = current?.optJSONObject("pressure")
        val pressureKpa = extractLocalizedDouble(pressureObj).takeIf { it.isFinite() }
        val pressureTendency = extractLocalizedString(pressureObj?.opt("tendency"))
            ?.replaceFirstChar { it.uppercase(Locale.US) }

        val stationName = extractLocalizedString(current?.optJSONObject("station")?.opt("value"))
        val observedAtIso = extractLocalizedString(current?.opt("timestamp"))

        val riseSet = properties.optJSONObject("riseSet")
        val sunriseIso = extractLocalizedString(riseSet?.opt("sunrise"))
        val sunsetIso = extractLocalizedString(riseSet?.opt("sunset"))

        val snapshot = WeatherSnapshot(
            temperatureC = rawTemp.roundToInt(),
            condition = condition,
            locationName = city,
            conditionType = conditionType,
            fetchedAtMillis = nowMillis,
            activeAlertCount = alerts.size,
            stationId = stationId
        )

        return WeatherDetailReport(
            snapshot = snapshot,
            stationId = stationId,
            stationName = stationName,
            regionName = region,
            provinceCode = provinceCode,
            latitude = lat,
            longitude = lon,
            observedAtIso = observedAtIso,
            feelsLikeC = feelsLikeC,
            feelsLikeLabel = feelsLikeLabel,
            windSpeedKmh = windSpeed,
            windGustKmh = windGust,
            windDirection = windDir,
            humidityPercent = humidity,
            dewpointC = dewpoint,
            pressureKpa = pressureKpa,
            pressureTendency = pressureTendency,
            sunriseIso = sunriseIso,
            sunsetIso = sunsetIso,
            normalHighC = normalHigh,
            normalLowC = normalLow,
            alerts = alerts,
            hourly = hourlyList,
            periods = periods,
            sourceName = "Environment Canada"
        )
    }

    private fun parseWarnings(array: JSONArray?): List<WeatherAlert> {
        if (array == null || array.length() == 0) return emptyList()
        val seen = HashSet<String>()
        return buildList {
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val description = extractLocalizedString(obj.opt("description")).orEmpty()
                if (description.isEmpty()) continue
                val key = description.lowercase(Locale.US)
                if (!seen.add(key)) continue
                val type = extractLocalizedString(obj.opt("type")) ?: "alert"
                val color = extractLocalizedString(obj.opt("alertColourLevel"))
                val issued = extractLocalizedString(obj.opt("eventIssue"))
                val expires = extractLocalizedString(obj.opt("expiryTime"))
                val url = extractLocalizedString(obj.opt("url"))
                add(
                    WeatherAlert(
                        title = description,
                        type = type,
                        severityColor = color,
                        issuedAtIso = issued,
                        expiresAtIso = expires,
                        url = url
                    )
                )
            }
        }
    }

    private fun parseHourlyForecasts(group: JSONObject?): List<HourlyForecastItem> {
        val array = group?.optJSONArray("hourlyForecasts") ?: return emptyList()
        return buildList {
            val count = minOf(array.length(), 24)
            for (i in 0 until count) {
                val obj = array.optJSONObject(i) ?: continue
                val timestamp = obj.optString("timestamp").trim()
                if (timestamp.isEmpty()) continue
                val temp = extractLocalizedDouble(obj.optJSONObject("temperature"))
                if (!temp.isFinite()) continue

                val condition = extractLocalizedString(obj.opt("condition")).orEmpty()
                val iconCode = extractIconCode(obj.optJSONObject("iconCode"))
                val conditionType = when {
                    iconCode != null -> mapEcccIconCode(iconCode)
                    condition.isNotBlank() -> inferConditionTypeFromText(condition)
                    else -> WeatherConditionType.PARTLY_CLOUDY
                }
                val lop = extractLocalizedDouble(obj.optJSONObject("lop"))
                    .takeIf { it.isFinite() }?.roundToInt()?.coerceIn(0, 100)
                val windObj = obj.optJSONObject("wind")
                val windSpeed = extractLocalizedDouble(windObj?.optJSONObject("speed"))
                    .takeIf { it.isFinite() }?.roundToInt()
                val windDir = extractLocalizedString(windObj?.optJSONObject("direction")?.opt("value"))
                val feelsLike = extractLocalizedDouble(obj.optJSONObject("windChill"))
                    .takeIf { it.isFinite() }?.roundToInt()
                    ?: extractLocalizedDouble(obj.optJSONObject("humidex"))
                        .takeIf { it.isFinite() }?.roundToInt()

                add(
                    HourlyForecastItem(
                        timestampIso = timestamp,
                        temperatureC = temp.roundToInt(),
                        condition = condition.ifBlank { defaultConditionLabel(conditionType) },
                        conditionType = conditionType,
                        precipChancePercent = lop,
                        windSpeedKmh = windSpeed,
                        windDirection = windDir,
                        feelsLikeC = feelsLike
                    )
                )
            }
        }
    }

    private fun parseForecastPeriods(group: JSONObject?): List<ForecastPeriod> {
        val array = group?.optJSONArray("forecasts") ?: return emptyList()
        return buildList {
            val count = minOf(array.length(), 14)
            for (i in 0 until count) {
                val obj = array.optJSONObject(i) ?: continue
                val periodObj = obj.optJSONObject("period")
                val periodName = extractLocalizedString(periodObj?.opt("textForecastName"))
                    ?: extractLocalizedString(periodObj?.opt("value"))
                    ?: continue

                val abbrev = obj.optJSONObject("abbreviatedForecast")
                val shortSummary = extractLocalizedString(abbrev?.opt("textSummary"))
                    ?: extractLocalizedString(obj.opt("cloudPrecip"))
                    ?: ""
                val fullSummary = extractLocalizedString(obj.opt("textSummary"))
                    ?: shortSummary

                val iconCode = extractIconCode(abbrev?.optJSONObject("icon"))
                val conditionType = when {
                    iconCode != null -> mapEcccIconCode(iconCode)
                    shortSummary.isNotBlank() -> inferConditionTypeFromText(shortSummary)
                    else -> WeatherConditionType.PARTLY_CLOUDY
                }

                val pop = extractLocalizedDouble(abbrev?.optJSONObject("pop"))
                    .takeIf { it.isFinite() }?.roundToInt()?.coerceIn(0, 100)

                val tempsArray = obj.optJSONObject("temperatures")?.optJSONArray("temperature")
                var tempC: Int? = null
                var isHigh = !periodName.contains("night", ignoreCase = true)
                if (tempsArray != null && tempsArray.length() > 0) {
                    val tObj = tempsArray.optJSONObject(0)
                    val tVal = extractLocalizedDouble(tObj)
                    if (tVal.isFinite()) {
                        tempC = tVal.roundToInt()
                    }
                    val tClass = extractLocalizedString(tObj?.opt("class")).orEmpty()
                    if (tClass.equals("low", ignoreCase = true)) {
                        isHigh = false
                    } else if (tClass.equals("high", ignoreCase = true)) {
                        isHigh = true
                    }
                }

                val precipSummary = extractLocalizedString(
                    obj.optJSONObject("precipitation")?.opt("textSummary")
                )
                val uvIndex = extractLocalizedDouble(obj.optJSONObject("uv")?.optJSONObject("index"))
                    .takeIf { it.isFinite() }?.roundToInt()

                add(
                    ForecastPeriod(
                        name = periodName,
                        shortSummary = shortSummary.ifBlank { defaultConditionLabel(conditionType) },
                        fullSummary = fullSummary.ifBlank { shortSummary },
                        conditionType = conditionType,
                        temperatureC = tempC,
                        isHigh = isHigh,
                        precipChancePercent = pop,
                        precipSummary = precipSummary,
                        uvIndex = uvIndex
                    )
                )
            }
        }
    }

    private fun parseRegionalNormals(group: JSONObject?): Pair<Int?, Int?> {
        val temps = group?.optJSONObject("regionalNormals")?.optJSONArray("temperature")
            ?: return null to null
        var high: Int? = null
        var low: Int? = null
        for (i in 0 until temps.length()) {
            val obj = temps.optJSONObject(i) ?: continue
            val value = extractLocalizedDouble(obj).takeIf { it.isFinite() }?.roundToInt() ?: continue
            val tClass = extractLocalizedString(obj.opt("class")).orEmpty()
            if (tClass.equals("high", ignoreCase = true)) high = value
            if (tClass.equals("low", ignoreCase = true)) low = value
        }
        return high to low
    }

    fun parseAqhiGeoJson(
        json: String,
        targetLat: Double,
        targetLon: Double
    ): AqhiReading? {
        return try {
            val root = JSONObject(json)
            val features = root.optJSONArray("features") ?: return null
            var best: AqhiReading? = null
            var bestDistSq = Double.MAX_VALUE
            for (i in 0 until features.length()) {
                val feature = features.optJSONObject(i) ?: continue
                val props = feature.optJSONObject("properties") ?: continue
                val aqhiVal = props.optDouble("aqhi", Double.NaN)
                if (!aqhiVal.isFinite() || aqhiVal <= 0.0) continue
                val coords = feature.optJSONObject("geometry")?.optJSONArray("coordinates")
                val distSq = distanceSquared(coords, targetLat, targetLon)
                if (distSq >= bestDistSq) continue
                bestDistSq = distSq
                best = AqhiReading(
                    value = aqhiVal,
                    locationName = props.optString("location_name_en").trim(),
                    observedAtIso = props.optString("observation_datetime").trim().takeIf { it.isNotEmpty() }
                )
            }
            best
        } catch (_: JSONException) {
            null
        } catch (_: RuntimeException) {
            null
        }
    }

    fun parseWeatherAlertsGeoJson(json: String): List<WeatherAlert> {
        return try {
            val root = JSONObject(json)
            val features = root.optJSONArray("features") ?: return emptyList()
            val seen = HashSet<String>()
            buildList {
                for (i in 0 until features.length()) {
                    val props = features.optJSONObject(i)?.optJSONObject("properties") ?: continue
                    val name = props.optString("alert_name_en").trim()
                        .ifBlank { props.optString("alert_short_name_en").trim() }
                    val body = props.optString("alert_text_en").trim()
                    if (name.isEmpty() && body.isEmpty()) continue
                    val key = "${name.lowercase(Locale.US)}|${body.take(80)}"
                    if (!seen.add(key)) continue
                    val riskColor = props.optString("risk_colour_en").trim().takeIf { it.isNotEmpty() }
                    val formattedTitle = buildString {
                        if (!riskColor.isNullOrBlank()) {
                            append(riskColor.uppercase(Locale.US))
                            append(" ")
                        }
                        append(name.uppercase(Locale.US))
                    }.trim()
                    add(
                        WeatherAlert(
                            title = formattedTitle.ifBlank { "WEATHER ALERT" },
                            type = props.optString("alert_type").trim().ifBlank { "alert" },
                            severityColor = riskColor,
                            issuedAtIso = props.optString("publication_datetime").trim().takeIf { it.isNotEmpty() },
                            expiresAtIso = props.optString("expiration_datetime").trim().takeIf { it.isNotEmpty() },
                            detailText = body.takeIf { it.isNotEmpty() },
                            impact = props.optString("impact_en").trim().takeIf { it.isNotEmpty() },
                            confidence = props.optString("confidence_en").trim().takeIf { it.isNotEmpty() }
                        )
                    )
                }
            }
        } catch (_: JSONException) {
            emptyList()
        } catch (_: RuntimeException) {
            emptyList()
        }
    }

    private val CITY_PARENS_REGEX = Regex("\\s*\\([^)]*\\)$")

    internal fun mergeAlertDetails(
        cityAlerts: List<WeatherAlert>,
        detailedAlerts: List<WeatherAlert>
    ): List<WeatherAlert> {
        if (detailedAlerts.isEmpty()) return cityAlerts
        if (cityAlerts.isEmpty()) return detailedAlerts
        val allowTypeOnlyFallback = cityAlerts.size == 1 && detailedAlerts.size == 1
        return cityAlerts.map { base ->
            val baseLower = base.title.lowercase(Locale.US)
            val matched = detailedAlerts.firstOrNull { detail ->
                val detailLower = detail.title.lowercase(Locale.US)
                detailLower.contains(baseLower) ||
                    baseLower.contains(detailLower) ||
                    (allowTypeOnlyFallback && base.type.equals(detail.type, ignoreCase = true))
            }
            if (matched != null) {
                base.copy(
                    detailText = matched.detailText ?: base.detailText,
                    impact = matched.impact ?: base.impact,
                    confidence = matched.confidence ?: base.confidence,
                    expiresAtIso = base.expiresAtIso ?: matched.expiresAtIso
                )
            } else {
                base
            }
        }
    }

    fun parseCitySearchGeoJson(json: String): List<WeatherLocation> {
        return try {
            val root = JSONObject(json)
            val features = root.optJSONArray("features") ?: return emptyList()
            val seen = HashSet<String>()
            buildList {
                for (i in 0 until features.length()) {
                    val feature = features.optJSONObject(i) ?: continue
                    val props = feature.optJSONObject("properties") ?: continue
                    val id = props.optString("identifier").trim()
                        .ifBlank { feature.optString("id").trim() }
                        .takeIf { it.isNotEmpty() } ?: continue
                    if (!seen.add(id.lowercase(Locale.US))) continue
                    val rawName = extractLocalizedString(props.opt("name")).orEmpty()
                    if (rawName.isEmpty()) continue
                    val cleanName = rawName.replace(CITY_PARENS_REGEX, "").trim().ifEmpty { rawName }
                    val coords = feature.optJSONObject("geometry")?.optJSONArray("coordinates")
                    val lon = coords?.optDouble(0, Double.NaN) ?: Double.NaN
                    val lat = coords?.optDouble(1, Double.NaN) ?: Double.NaN
                    if (!lat.isFinite() || !lon.isFinite()) continue
                    add(
                        WeatherLocation(
                            id = id,
                            name = cleanName,
                            province = CanadianCitiesCatalog.provinceCodeFromStationId(id),
                            latitude = lat,
                            longitude = lon,
                            isCurrentLocation = false
                        )
                    )
                }
            }
        } catch (_: JSONException) {
            emptyList()
        } catch (_: RuntimeException) {
            emptyList()
        }
    }

    fun parseOpenMeteoJson(
        json: String,
        fallbackCity: String,
        nowMillis: Long = System.currentTimeMillis()
    ): WeatherSnapshot? {
        return parseOpenMeteoDetailJson(json, fallbackCity, Double.NaN, Double.NaN, nowMillis)?.snapshot
    }

    fun parseOpenMeteoDetailJson(
        json: String,
        fallbackCity: String,
        latitude: Double = Double.NaN,
        longitude: Double = Double.NaN,
        nowMillis: Long = System.currentTimeMillis()
    ): WeatherDetailReport? {
        return try {
            val root = JSONObject(json)
            val current = root.optJSONObject("current") ?: return null
            val temp = current.optDouble("temperature_2m", Double.NaN)
            if (temp.isNaN() || !temp.isFinite()) return null
            val wmoCode = current.optInt("weather_code", 0)
            val (condition, type) = mapWmoCode(wmoCode)

            val apparent = current.optDouble("apparent_temperature", Double.NaN)
                .takeIf { it.isFinite() }?.roundToInt()
            val humidity = current.optDouble("relative_humidity_2m", Double.NaN)
                .takeIf { it.isFinite() }?.roundToInt()
            val windSpeed = current.optDouble("wind_speed_10m", Double.NaN)
                .takeIf { it.isFinite() }?.roundToInt()
            val windGust = current.optDouble("wind_gusts_10m", Double.NaN)
                .takeIf { it.isFinite() }?.roundToInt()
            val windDirDeg = current.optDouble("wind_direction_10m", Double.NaN)
                .takeIf { it.isFinite() }
            val pressureHpa = current.optDouble("surface_pressure", Double.NaN)
                .takeIf { it.isFinite() }

            val hourlyObj = root.optJSONObject("hourly")
            val hourlyTimes = hourlyObj?.optJSONArray("time")
            val hourlyTemps = hourlyObj?.optJSONArray("temperature_2m")
            val hourlyCodes = hourlyObj?.optJSONArray("weather_code")
            val hourlyPrecip = hourlyObj?.optJSONArray("precipitation_probability")
            val hourlyWind = hourlyObj?.optJSONArray("wind_speed_10m")

            val currentIsoHourPrefix = current.optString("time").trim().take(13)
            val hourlyItems = buildList {
                if (hourlyTimes != null && hourlyTemps != null) {
                    val total = minOf(hourlyTimes.length(), hourlyTemps.length())
                    var startIndex = 0
                    if (currentIsoHourPrefix.length == 13) {
                        for (i in 0 until total) {
                            val ts = hourlyTimes.optString(i).trim()
                            if (ts.length >= 13 && ts.substring(0, 13) >= currentIsoHourPrefix) {
                                startIndex = i
                                break
                            }
                        }
                    }
                    val endExclusive = minOf(total, startIndex + 24)
                    for (i in startIndex until endExclusive) {
                        val ts = hourlyTimes.optString(i).trim()
                        val hTemp = hourlyTemps.optDouble(i, Double.NaN)
                        if (ts.isEmpty() || !hTemp.isFinite()) continue
                        val hCode = hourlyCodes?.optInt(i, 0) ?: 0
                        val (hCond, hType) = mapWmoCode(hCode)
                        val pop = hourlyPrecip?.optDouble(i, Double.NaN)
                            ?.takeIf { it.isFinite() }?.roundToInt()?.coerceIn(0, 100)
                        val wSpd = hourlyWind?.optDouble(i, Double.NaN)
                            ?.takeIf { it.isFinite() }?.roundToInt()
                        add(
                            HourlyForecastItem(
                                timestampIso = ts,
                                temperatureC = hTemp.roundToInt(),
                                condition = hCond,
                                conditionType = hType,
                                precipChancePercent = pop,
                                windSpeedKmh = wSpd
                            )
                        )
                    }
                }
            }

            val dailyObj = root.optJSONObject("daily")
            val dailyTimes = dailyObj?.optJSONArray("time")
            val dailyCodes = dailyObj?.optJSONArray("weather_code")
            val dailyMax = dailyObj?.optJSONArray("temperature_2m_max")
            val dailyMin = dailyObj?.optJSONArray("temperature_2m_min")
            val dailyPop = dailyObj?.optJSONArray("precipitation_probability_max")
            val sunriseIso = dailyObj?.optJSONArray("sunrise")?.optString(0)?.takeIf { it.isNotBlank() }
            val sunsetIso = dailyObj?.optJSONArray("sunset")?.optString(0)?.takeIf { it.isNotBlank() }

            val periods = buildList {
                if (dailyTimes != null && dailyMax != null) {
                    val limit = minOf(dailyTimes.length(), dailyMax.length(), 7)
                    for (i in 0 until limit) {
                        val dateStr = dailyTimes.optString(i).trim()
                        val maxT = dailyMax.optDouble(i, Double.NaN).takeIf { it.isFinite() }?.roundToInt()
                        val minT = dailyMin?.optDouble(i, Double.NaN)?.takeIf { it.isFinite() }?.roundToInt()
                        val dCode = dailyCodes?.optInt(i, 0) ?: 0
                        val (dCond, dType) = mapWmoCode(dCode)
                        val pop = dailyPop?.optDouble(i, Double.NaN)
                            ?.takeIf { it.isFinite() }?.roundToInt()?.coerceIn(0, 100)
                        val dayLabel = formatDailyDateLabel(dateStr, i)
                        val summary = buildString {
                            append(dCond)
                            if (maxT != null && minT != null) {
                                append(". High $maxT°, Low $minT°.")
                            }
                            if (pop != null && pop > 0) {
                                append(" Chance of precipitation $pop%.")
                            }
                        }
                        add(
                            ForecastPeriod(
                                name = dayLabel,
                                shortSummary = dCond,
                                fullSummary = summary,
                                conditionType = dType,
                                temperatureC = maxT,
                                isHigh = true,
                                lowTemperatureC = minT,
                                precipChancePercent = pop
                            )
                        )
                    }
                }
            }

            val snapshot = WeatherSnapshot(
                temperatureC = temp.roundToInt(),
                condition = condition,
                locationName = fallbackCity,
                conditionType = type,
                fetchedAtMillis = nowMillis
            )

            WeatherDetailReport(
                snapshot = snapshot,
                latitude = latitude,
                longitude = longitude,
                feelsLikeC = apparent,
                feelsLikeLabel = if (apparent != null) "Feels like" else null,
                windSpeedKmh = windSpeed,
                windGustKmh = windGust,
                windDirection = windDirDeg?.let { compassDirectionFromDegrees(it) },
                humidityPercent = humidity,
                pressureKpa = pressureHpa?.let { it / 10.0 },
                sunriseIso = sunriseIso,
                sunsetIso = sunsetIso,
                hourly = hourlyItems,
                periods = periods,
                sourceName = "Open-Meteo GEM"
            )
        } catch (_: JSONException) {
            null
        } catch (_: RuntimeException) {
            null
        }
    }

    internal fun compassDirectionFromDegrees(degrees: Double): String {
        val dirs = arrayOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")
        val normalized = ((degrees % 360.0) + 360.0) % 360.0
        val idx = ((normalized + 22.5) / 45.0).toInt() % 8
        return dirs[idx]
    }

    private fun formatDailyDateLabel(isoDate: String, index: Int): String {
        if (index == 0) return "Today"
        if (index == 1) return "Tomorrow"
        return runCatching {
            val date = LocalDate.parse(isoDate)
            date.format(ClockFormatterCache.formatter("EEEE", Locale.getDefault()))
        }.getOrDefault(isoDate)
    }

    private fun extractIconCode(iconObj: JSONObject?): Int? {
        if (iconObj == null) return null
        val direct = iconObj.optInt("value", -1)
        if (direct >= 0) return direct
        val nested = iconObj.optJSONObject("value")?.optInt("en", -1) ?: -1
        return nested.takeIf { it >= 0 }
    }

    private fun extractLocalizedString(raw: Any?): String? {
        return when (raw) {
            is JSONObject -> {
                val en = raw.opt("en")
                when (en) {
                    is String -> en.trim().takeIf { it.isNotEmpty() }
                    is Number -> en.toString()
                    else -> {
                        val v = raw.opt("value")
                        if (v != null && v !== raw) extractLocalizedString(v) else null
                    }
                }
            }
            is String -> raw.trim().takeIf { it.isNotEmpty() }
            is Number -> raw.toString()
            else -> null
        }
    }

    private fun extractLocalizedDouble(obj: JSONObject?): Double {
        if (obj == null) return Double.NaN
        val valueObj = obj.optJSONObject("value")
        if (valueObj != null) {
            val d = valueObj.optDouble("en", Double.NaN)
            if (d.isFinite()) return d
        }
        val directValue = obj.optDouble("value", Double.NaN)
        if (directValue.isFinite()) return directValue
        val directEn = obj.optDouble("en", Double.NaN)
        if (directEn.isFinite()) return directEn
        return Double.NaN
    }

    internal fun inferConditionTypeFromText(text: String): WeatherConditionType {
        val lower = text.lowercase(Locale.US)
        return when {
            lower.contains("thunder") || lower.contains("storm") || lower.contains("lightning") ->
                WeatherConditionType.STORM
            lower.contains("snow") || lower.contains("flurr") || lower.contains("blizzard") ||
                lower.contains("ice pellet") || lower.contains("freezing") ->
                WeatherConditionType.SNOW
            lower.contains("rain") || lower.contains("shower") || lower.contains("drizzle") ->
                WeatherConditionType.RAIN
            lower.contains("fog") || lower.contains("mist") || lower.contains("haze") ||
                lower.contains("smoke") ->
                WeatherConditionType.FOG
            lower.contains("partly") || lower.contains("mix") || lower.contains("a few clouds") ||
                lower.contains("mainly sunny") || lower.contains("mainly clear") ->
                WeatherConditionType.PARTLY_CLOUDY
            lower.contains("cloud") || lower.contains("overcast") ->
                WeatherConditionType.CLOUDY
            lower.contains("clear") || lower.contains("sunny") ->
                WeatherConditionType.CLEAR
            else -> WeatherConditionType.PARTLY_CLOUDY
        }
    }

    internal fun mapEcccIconCode(code: Int?): WeatherConditionType = when (code) {
        0, 1, 30, 31 -> WeatherConditionType.CLEAR
        2, 3, 4, 5, 22, 32, 33, 34, 35 -> WeatherConditionType.PARTLY_CLOUDY
        10 -> WeatherConditionType.CLOUDY
        6, 7, 8, 9, 11, 12, 13, 28, 36, 37, 38 -> WeatherConditionType.RAIN
        14, 15, 16, 17, 18, 25, 26, 27, 40 -> WeatherConditionType.SNOW
        19, 39, 46, 47 -> WeatherConditionType.STORM
        20, 21, 23, 24, 44 -> WeatherConditionType.FOG
        else -> WeatherConditionType.PARTLY_CLOUDY
    }

    internal fun mapWmoCode(code: Int): Pair<String, WeatherConditionType> = when (code) {
        0 -> "Clear" to WeatherConditionType.CLEAR
        1 -> "Mainly Clear" to WeatherConditionType.CLEAR
        2 -> "Partly Cloudy" to WeatherConditionType.PARTLY_CLOUDY
        3 -> "Cloudy" to WeatherConditionType.CLOUDY
        45, 48 -> "Fog" to WeatherConditionType.FOG
        51, 53, 55, 56, 57 -> "Drizzle" to WeatherConditionType.RAIN
        61, 63, 65, 66, 67, 80, 81, 82 -> "Rain" to WeatherConditionType.RAIN
        71, 73, 75, 77, 85, 86 -> "Snow" to WeatherConditionType.SNOW
        95, 96, 99 -> "Thunderstorm" to WeatherConditionType.STORM
        else -> "Cloudy" to WeatherConditionType.PARTLY_CLOUDY
    }

    private fun defaultConditionLabel(type: WeatherConditionType): String = when (type) {
        WeatherConditionType.CLEAR -> "Clear"
        WeatherConditionType.PARTLY_CLOUDY -> "Partly Cloudy"
        WeatherConditionType.CLOUDY -> "Cloudy"
        WeatherConditionType.RAIN -> "Rain"
        WeatherConditionType.SNOW -> "Snow"
        WeatherConditionType.STORM -> "Storm"
        WeatherConditionType.FOG -> "Fog"
    }

    internal fun coordinateDistanceSquared(
        lat: Double,
        lon: Double,
        targetLat: Double,
        targetLon: Double
    ): Double {
        val dLat = lat - targetLat
        val dLon = (lon - targetLon) * cos(Math.toRadians(targetLat))
        return dLat * dLat + dLon * dLon
    }

    private fun distanceSquared(coords: JSONArray?, targetLat: Double, targetLon: Double): Double {
        if (coords == null || coords.length() < 2) return 1e6
        val lon = coords.optDouble(0, Double.NaN)
        val lat = coords.optDouble(1, Double.NaN)
        if (lat.isNaN() || lon.isNaN() || !lat.isFinite() || !lon.isFinite()) return 1e6
        return coordinateDistanceSquared(lat, lon, targetLat, targetLon)
    }

    fun formatIsoHour(
        iso: String,
        use24Hour: Boolean,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): String {
        val instant = parseIsoToZoned(iso, zoneId) ?: return iso.takeLast(5)
        val pattern = if (use24Hour) "HH:mm" else "h a"
        return instant.format(ClockFormatterCache.formatter(pattern, Locale.getDefault()))
    }

    fun formatIsoClockTime(
        iso: String?,
        use24Hour: Boolean,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): String? {
        if (iso.isNullOrBlank()) return null
        val zoned = parseIsoToZoned(iso, zoneId) ?: return null
        val pattern = if (use24Hour) "HH:mm" else "h:mm a"
        return zoned.format(ClockFormatterCache.formatter(pattern, Locale.getDefault()))
    }

    fun formatRelativeUpdateAge(fetchedAtMillis: Long, nowMillis: Long = System.currentTimeMillis()): String {
        val diffMinutes = ((nowMillis - fetchedAtMillis) / 60_000L).coerceAtLeast(0L)
        return when {
            diffMinutes < 1L -> "Just now"
            diffMinutes < 60L -> "${diffMinutes}m ago"
            diffMinutes < 24L * 60L -> "${diffMinutes / 60L}h ago"
            else -> "${diffMinutes / (24L * 60L)}d ago"
        }
    }

    private fun parseIsoToZoned(iso: String, zoneId: ZoneId): ZonedDateTime? =
        runCatching { OffsetDateTime.parse(iso).atZoneSameInstant(zoneId) }.getOrNull()
            ?: runCatching { Instant.parse(iso).atZone(zoneId) }.getOrNull()
            ?: runCatching { LocalDateTime.parse(iso).atZone(zoneId) }.getOrNull()
}

/**
 * Fetches and caches live weather from Environment and Climate Change Canada (api.weather.gc.ca),
 * using cached station IDs for fast (~390 ms) single-city lookups, plus parallel AQHI and alert
 * bulletin enrichment, and an automatic Open-Meteo Environment Canada GEM fallback.
 */
object WeatherRepository {

    private const val PREFS_NAME = "minimal_launcher_weather"
    private const val KEY_TEMP_C = "temp_c"
    private const val KEY_CONDITION = "condition"
    private const val KEY_LOCATION = "location"
    private const val KEY_TYPE = "condition_type"
    private const val KEY_FETCHED_AT = "fetched_at"
    private const val KEY_ALERT_COUNT = "alert_count"
    private const val KEY_STATION_ID = "station_id"
    private const val KEY_GPS_STATION_ID = "gps_station_id"
    private const val KEY_STATION_LAT = "station_lat"
    private const val KEY_STATION_LON = "station_lon"
    private const val KEY_LAST_GPS_LAT = "last_gps_lat"
    private const val KEY_LAST_GPS_LON = "last_gps_lon"
    private const val KEY_LOCATION_PROMPTED = "location_permission_prompted_v1"

    private val SAFE_KEY_REGEX = Regex("[^a-zA-Z0-9_-]")
    private const val DIRECT_STATION_MAX_DIST_SQ = 1.0

    internal const val STALE_MS = 5L * 60L * 1000L
    internal const val FAILURE_RETRY_COOLDOWN_MS = 30L * 1000L
    private const val LOCATION_MAX_AGE_MS = 5L * 60L * 1000L
    private const val STATION_REUSE_THRESHOLD_DEG = 0.10
    private const val CONNECT_TIMEOUT_MS = 7000
    private const val READ_TIMEOUT_MS = 8000
    private const val MAX_RESPONSE_BYTES = 1024 * 1024

    fun hasLocationPermission(context: Context): Boolean {
        return runCatching {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_COARSE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.ACCESS_FINE_LOCATION
                ) == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
    }

    fun hasPromptedLocationPermission(context: Context): Boolean {
        return runCatching {
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_LOCATION_PROMPTED, false)
        }.getOrDefault(false)
    }

    fun markLocationPermissionPrompted(context: Context) {
        runCatching {
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit { putBoolean(KEY_LOCATION_PROMPTED, true) }
        }
    }

    fun hasActiveInternet(context: Context): Boolean {
        return runCatching {
            val cm = context.getSystemService(ConnectivityManager::class.java) ?: return true
            val network = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        }.getOrDefault(true)
    }

    fun loadCached(context: Context): WeatherSnapshot? {
        return runCatching {
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            if (!prefs.contains(KEY_TEMP_C)) return null
            val typeName = prefs.getString(KEY_TYPE, null) ?: return null
            val conditionType = WeatherConditionType.entries.firstOrNull { it.name == typeName }
                ?: WeatherConditionType.PARTLY_CLOUDY
            WeatherSnapshot(
                temperatureC = prefs.getInt(KEY_TEMP_C, 0),
                condition = prefs.getString(KEY_CONDITION, "").orEmpty(),
                locationName = prefs.getString(KEY_LOCATION, "").orEmpty(),
                conditionType = conditionType,
                fetchedAtMillis = prefs.getLong(KEY_FETCHED_AT, 0L),
                activeAlertCount = prefs.getInt(KEY_ALERT_COUNT, 0),
                stationId = prefs.getString(KEY_STATION_ID, null)?.takeIf { it.isNotBlank() }
            )
        }.getOrNull()
    }

    fun isStale(snapshot: WeatherSnapshot?, nowMillis: Long = System.currentTimeMillis()): Boolean {
        if (snapshot == null) return true
        return abs(nowMillis - snapshot.fetchedAtMillis) >= STALE_MS
    }

    fun loadCachedDetail(context: Context, location: WeatherLocation): WeatherDetailReport? {
        return runCatching {
            val file = detailCacheFile(context, location.cacheKey)
            if (!file.exists()) return null
            val raw = file.readText(Charsets.UTF_8)
            deserializeDetailReport(raw)
        }.getOrNull()
    }

    private fun saveCached(context: Context, snapshot: WeatherSnapshot) {
        runCatching {
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs.edit {
                putInt(KEY_TEMP_C, snapshot.temperatureC)
                putString(KEY_CONDITION, snapshot.condition)
                putString(KEY_LOCATION, snapshot.locationName)
                putString(KEY_TYPE, snapshot.conditionType.name)
                putLong(KEY_FETCHED_AT, snapshot.fetchedAtMillis)
                putInt(KEY_ALERT_COUNT, snapshot.activeAlertCount)
                if (!snapshot.stationId.isNullOrBlank()) {
                    putString(KEY_STATION_ID, snapshot.stationId)
                } else {
                    remove(KEY_STATION_ID)
                }
            }
        }
    }

    private fun saveCachedStationBinding(
        context: Context,
        stationId: String,
        lat: Double,
        lon: Double
    ) {
        runCatching {
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs.edit {
                putString(KEY_GPS_STATION_ID, stationId)
                putString(KEY_STATION_LAT, lat.toString())
                putString(KEY_STATION_LON, lon.toString())
            }
        }
    }

    private fun loadCachedStationIdForCoords(context: Context, lat: Double, lon: Double): String? {
        return runCatching {
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val id = prefs.getString(KEY_GPS_STATION_ID, null)?.takeIf { it.isNotBlank() } ?: return null
            val savedLat = prefs.getString(KEY_STATION_LAT, null)?.toDoubleOrNull() ?: return null
            val savedLon = prefs.getString(KEY_STATION_LON, null)?.toDoubleOrNull() ?: return null
            if (abs(savedLat - lat) <= STATION_REUSE_THRESHOLD_DEG &&
                abs(savedLon - lon) <= STATION_REUSE_THRESHOLD_DEG
            ) {
                id
            } else {
                null
            }
        }.getOrNull()
    }

    private fun saveCachedDetail(
        context: Context,
        locationKey: String,
        report: WeatherDetailReport
    ) {
        runCatching {
            val file = detailCacheFile(context, locationKey)
            val json = serializeDetailReport(report)
            val tmp = File.createTempFile("weather_", ".tmp", file.parentFile)
            try {
                tmp.writeText(json, Charsets.UTF_8)
                if (!tmp.renameTo(file)) {
                    file.writeText(json, Charsets.UTF_8)
                }
            } finally {
                if (tmp.exists()) tmp.delete()
            }
        }
    }

    private fun detailCacheFile(context: Context, cacheKey: String): File {
        val safeKey = cacheKey.replace(SAFE_KEY_REGEX, "_").take(48)
        return File(context.applicationContext.filesDir, "weather_detail_$safeKey.json")
    }

    /**
     * Refreshes live weather for the active location (or current GPS/timezone location),
     * updating both the lightweight home-widget snapshot and the full WeatherDetailReport cache.
     */
    suspend fun fetchLiveWeather(context: Context): WeatherSnapshot? {
        val appContext = context.applicationContext
        val activeLocation = withContext(Dispatchers.IO) {
            val savedCities = WeatherLocationsRepository.loadSavedCities(appContext)
            WeatherLocationsRepository.loadActiveLocation(appContext, savedCities)
        }
        val report = fetchWeatherDetail(
            context = appContext,
            location = activeLocation,
            includeSecondaryFeeds = false
        ) ?: return null
        return report.snapshot
    }

    /**
     * Fetches a full WeatherDetailReport for [location] from Environment Canada (with Open-Meteo GEM
     * fallback), optionally enriching with AQHI and full alert bulletin text in parallel.
     */
    suspend fun fetchWeatherDetail(
        context: Context,
        location: WeatherLocation,
        includeSecondaryFeeds: Boolean = true
    ): WeatherDetailReport? {
        val appContext = context.applicationContext
        val report = withContext(Dispatchers.IO) {
            if (!hasActiveInternet(appContext)) {
                return@withContext null
            }
            val coords = if (location.isCurrentLocation) {
                val resolved = resolveCoordinates(appContext)
                val cachedStation = loadCachedStationIdForCoords(
                    appContext,
                    resolved.latitude,
                    resolved.longitude
                )
                resolved.copy(stationId = cachedStation ?: resolved.stationId)
            } else {
                WeatherCoordinates(
                    latitude = location.latitude,
                    longitude = location.longitude,
                    fallbackCity = location.name,
                    stationId = location.id,
                    isFromDeviceGps = false
                )
            }

            coroutineContext.ensureActive()

            val primary = fetchDetailFromEnvironmentCanada(coords)
            val baseReport = if (primary != null) {
                if (location.isCurrentLocation && !primary.stationId.isNullOrBlank()) {
                    saveCachedStationBinding(
                        appContext,
                        primary.stationId,
                        coords.latitude,
                        coords.longitude
                    )
                }
                primary.copy(usedDeviceGps = coords.isFromDeviceGps)
            } else {
                coroutineContext.ensureActive()
                val resolvedCityName = if (coords.isFromDeviceGps) {
                    withTimeoutOrNull(3000L) {
                        resolveCityNameViaGeocoder(appContext, coords.latitude, coords.longitude)
                    } ?: coords.fallbackCity
                } else {
                    coords.fallbackCity
                }
                fetchDetailFromOpenMeteoGem(coords.copy(fallbackCity = resolvedCityName))
                    ?.copy(usedDeviceGps = coords.isFromDeviceGps)
            } ?: return@withContext null

            if (!includeSecondaryFeeds || baseReport.sourceName != "Environment Canada") {
                return@withContext baseReport
            }

            val queryLat = baseReport.latitude.takeIf { it.isFinite() } ?: coords.latitude
            val queryLon = baseReport.longitude.takeIf { it.isFinite() } ?: coords.longitude

            coroutineScope {
                val aqhiDeferred = async { fetchAqhiNear(queryLat, queryLon) }
                val alertDetailsDeferred = if (baseReport.alerts.isNotEmpty()) {
                    async { fetchAlertBulletinsNear(queryLat, queryLon) }
                } else {
                    null
                }
                val aqhi = aqhiDeferred.await()
                val detailedAlerts = alertDetailsDeferred?.await().orEmpty()
                val mergedAlerts = EnvironmentCanadaWeatherParser.mergeAlertDetails(
                    baseReport.alerts,
                    detailedAlerts
                )
                baseReport.copy(
                    alerts = mergedAlerts,
                    aqhi = aqhi
                )
            }
        } ?: return null

        withContext(Dispatchers.IO) {
            saveCachedDetail(appContext, location.cacheKey, report)
            val savedCities = WeatherLocationsRepository.loadSavedCities(appContext)
            val activeLocation = WeatherLocationsRepository.loadActiveLocation(appContext, savedCities)
            if (WeatherLocationsRepository.isSameLocation(location, activeLocation)) {
                saveCached(appContext, report.snapshot)
            }
        }
        return report
    }

    suspend fun searchCanadianCitiesOnline(query: String): List<WeatherLocation> {
        val trimmed = query.trim()
        if (trimmed.length < 2) return emptyList()
        return withContext(Dispatchers.IO) {
            val encoded = runCatching { URLEncoder.encode(trimmed, "UTF-8") }.getOrNull()
                ?: return@withContext emptyList()
            val url = "https://api.weather.gc.ca/collections/citypageweather-realtime/items" +
                "?f=json&q=$encoded&limit=8"
            val body = httpGet(url) ?: return@withContext emptyList()
            EnvironmentCanadaWeatherParser.parseCitySearchGeoJson(body)
        }
    }

    private suspend fun fetchDetailFromEnvironmentCanada(coords: WeatherCoordinates): WeatherDetailReport? {
        // Fast path (~390 ms, 38 KB): fetch the known ECCC citypage station directly by ID.
        if (!coords.stationId.isNullOrBlank()) {
            coroutineContext.ensureActive()
            val safeId = coords.stationId.replace(SAFE_KEY_REGEX, "")
            if (safeId.isNotEmpty()) {
                val directUrl = "https://api.weather.gc.ca/collections/citypageweather-realtime/items/$safeId?f=json"
                val directBody = httpGet(directUrl)
                if (directBody != null) {
                    val parsed = EnvironmentCanadaWeatherParser.parseCitypageDetailGeoJson(
                        json = directBody,
                        targetLat = coords.latitude,
                        targetLon = coords.longitude
                    )
                    val isNearTarget = parsed != null && (
                        !coords.isFromDeviceGps ||
                            !parsed.latitude.isFinite() ||
                            !parsed.longitude.isFinite() ||
                            EnvironmentCanadaWeatherParser.coordinateDistanceSquared(
                                parsed.latitude,
                                parsed.longitude,
                                coords.latitude,
                                coords.longitude
                            ) <= DIRECT_STATION_MAX_DIST_SQ
                        )
                    if (isNearTarget) return parsed
                }
            }
        }

        // Spatial discovery fallback when station ID is unknown or user moved to a new city.
        val deltas = doubleArrayOf(0.55, 1.8)
        for (delta in deltas) {
            coroutineContext.ensureActive()
            val minLon = (coords.longitude - delta).coerceIn(-180.0, 180.0)
            val minLat = (coords.latitude - delta).coerceIn(-90.0, 90.0)
            val maxLon = (coords.longitude + delta).coerceIn(-180.0, 180.0)
            val maxLat = (coords.latitude + delta).coerceIn(-90.0, 90.0)
            val url = String.format(
                Locale.US,
                "https://api.weather.gc.ca/collections/citypageweather-realtime/items" +
                    "?bbox=%.4f,%.4f,%.4f,%.4f&limit=12&f=json",
                minLon,
                minLat,
                maxLon,
                maxLat
            )
            val body = httpGet(url) ?: continue
            val parsed = EnvironmentCanadaWeatherParser.parseCitypageDetailGeoJson(
                json = body,
                targetLat = coords.latitude,
                targetLon = coords.longitude
            )
            if (parsed != null) return parsed
        }
        return null
    }

    private fun fetchAqhiNear(lat: Double, lon: Double): AqhiReading? {
        if (!isValidCoordinates(lat, lon)) return null
        val delta = 1.0
        val minLon = (lon - delta).coerceIn(-180.0, 180.0)
        val minLat = (lat - delta).coerceIn(-90.0, 90.0)
        val maxLon = (lon + delta).coerceIn(-180.0, 180.0)
        val maxLat = (lat + delta).coerceIn(-90.0, 90.0)
        val url = String.format(
            Locale.US,
            "https://api.weather.gc.ca/collections/aqhi-observations-realtime/items" +
                "?bbox=%.4f,%.4f,%.4f,%.4f&sortby=-observation_datetime&limit=5&f=json",
            minLon,
            minLat,
            maxLon,
            maxLat
        )
        val body = httpGet(url) ?: return null
        return EnvironmentCanadaWeatherParser.parseAqhiGeoJson(body, lat, lon)
    }

    private fun fetchAlertBulletinsNear(lat: Double, lon: Double): List<WeatherAlert> {
        if (!isValidCoordinates(lat, lon)) return emptyList()
        val delta = 0.6
        val minLon = (lon - delta).coerceIn(-180.0, 180.0)
        val minLat = (lat - delta).coerceIn(-90.0, 90.0)
        val maxLon = (lon + delta).coerceIn(-180.0, 180.0)
        val maxLat = (lat + delta).coerceIn(-90.0, 90.0)
        val url = String.format(
            Locale.US,
            "https://api.weather.gc.ca/collections/weather-alerts/items" +
                "?bbox=%.4f,%.4f,%.4f,%.4f&limit=6&f=json",
            minLon,
            minLat,
            maxLon,
            maxLat
        )
        val body = httpGet(url) ?: return emptyList()
        return EnvironmentCanadaWeatherParser.parseWeatherAlertsGeoJson(body)
    }

    private fun fetchDetailFromOpenMeteoGem(coords: WeatherCoordinates): WeatherDetailReport? {
        val url = String.format(
            Locale.US,
            "https://api.open-meteo.com/v1/forecast" +
                "?latitude=%.4f&longitude=%.4f" +
                "&current=temperature_2m,apparent_temperature,relative_humidity_2m,weather_code,wind_speed_10m,wind_gusts_10m,wind_direction_10m,surface_pressure" +
                "&hourly=temperature_2m,precipitation_probability,weather_code,wind_speed_10m" +
                "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max,sunrise,sunset" +
                "&forecast_days=7&timezone=auto&models=gem_seamless",
            coords.latitude,
            coords.longitude
        )
        val body = httpGet(url) ?: return null
        return EnvironmentCanadaWeatherParser.parseOpenMeteoDetailJson(
            json = body,
            fallbackCity = coords.fallbackCity,
            latitude = coords.latitude,
            longitude = coords.longitude
        )
    }

    private fun httpGet(urlString: String): String? {
        var connection: HttpURLConnection? = null
        return try {
            val url = URI(urlString).toURL()
            connection = (url.openConnection() as? HttpURLConnection ?: return null).apply {
                requestMethod = "GET"
                useCaches = false
                instanceFollowRedirects = true
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Cache-Control", "no-cache")
                setRequestProperty("User-Agent", "MinimalLauncher/1.1 (Android)")
            }
            if (connection.responseCode !in 200..299) return null
            if (connection.contentLength > MAX_RESPONSE_BYTES) return null

            connection.inputStream.use { input ->
                val buffer = ByteArray(8192)
                val out = ByteArrayOutputStream()
                var total = 0
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    total += read
                    if (total > MAX_RESPONSE_BYTES) return null
                    out.write(buffer, 0, read)
                }
                out.toString(Charsets.UTF_8.name())
            }
        } catch (_: IOException) {
            null
        } catch (_: URISyntaxException) {
            null
        } catch (_: RuntimeException) {
            null
        } finally {
            connection?.disconnect()
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun resolveCoordinates(context: Context): WeatherCoordinates {
        val fallback = fallbackCoordinatesForTimeZone(TimeZone.getDefault().id)
        if (!hasLocationPermission(context)) {
            return fallback
        }

        val locationManager = runCatching {
            context.getSystemService(LocationManager::class.java)
        }.getOrNull() ?: return fallback

        val bestLastKnown = findBestLastKnownLocation(locationManager)
        if (bestLastKnown != null &&
            abs(System.currentTimeMillis() - bestLastKnown.time) < LOCATION_MAX_AGE_MS
        ) {
            saveLastKnownGpsCoords(context, bestLastKnown.latitude, bestLastKnown.longitude)
            return WeatherCoordinates(
                latitude = bestLastKnown.latitude,
                longitude = bestLastKnown.longitude,
                fallbackCity = fallback.fallbackCity,
                stationId = null,
                isFromDeviceGps = true
            )
        }

        val fresh = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            requestCurrentLocationApi30(context, locationManager)
                ?.takeIf { isValidCoordinates(it.latitude, it.longitude) }
        } else {
            null
        }

        val chosen = fresh ?: bestLastKnown
        if (chosen != null) {
            saveLastKnownGpsCoords(context, chosen.latitude, chosen.longitude)
            return WeatherCoordinates(
                latitude = chosen.latitude,
                longitude = chosen.longitude,
                fallbackCity = fallback.fallbackCity,
                stationId = null,
                isFromDeviceGps = true
            )
        }

        // If location providers temporarily return null (e.g. cold boot indoors), reuse our last
        // real GPS coordinates instead of snapping back to the timezone capital city.
        val persistedGps = loadLastKnownGpsCoords(context)
        return if (persistedGps != null) {
            WeatherCoordinates(
                latitude = persistedGps.first,
                longitude = persistedGps.second,
                fallbackCity = fallback.fallbackCity,
                stationId = null,
                isFromDeviceGps = true
            )
        } else {
            fallback
        }
    }

    private fun saveLastKnownGpsCoords(context: Context, lat: Double, lon: Double) {
        if (!isValidCoordinates(lat, lon)) return
        runCatching {
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit {
                    putString(KEY_LAST_GPS_LAT, lat.toString())
                    putString(KEY_LAST_GPS_LON, lon.toString())
                }
        }
    }

    private fun loadLastKnownGpsCoords(context: Context): Pair<Double, Double>? {
        return runCatching {
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val lat = prefs.getString(KEY_LAST_GPS_LAT, null)?.toDoubleOrNull() ?: return null
            val lon = prefs.getString(KEY_LAST_GPS_LON, null)?.toDoubleOrNull() ?: return null
            if (isValidCoordinates(lat, lon)) lat to lon else null
        }.getOrNull()
    }

    @Suppress("DEPRECATION")
    private fun resolveCityNameViaGeocoder(context: Context, lat: Double, lon: Double): String? {
        if (!isValidCoordinates(lat, lon)) return null
        if (!Geocoder.isPresent()) return null
        return runCatching {
            val geocoder = Geocoder(context, Locale.getDefault())
            val addresses = geocoder.getFromLocation(lat, lon, 1)
            val addr = addresses?.firstOrNull()
            addr?.locality?.takeIf { it.isNotBlank() }
                ?: addr?.subAdminArea?.takeIf { it.isNotBlank() }
                ?: addr?.adminArea?.takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    internal fun isValidCoordinates(latitude: Double, longitude: Double): Boolean {
        if (!latitude.isFinite() || !longitude.isFinite()) return false
        if (latitude !in -90.0..90.0 || longitude !in -180.0..180.0) return false
        // Reject uninitialized (0, 0) Null Island fixes returned by cold budget GPS/network providers.
        if (abs(latitude) < 0.0001 && abs(longitude) < 0.0001) return false
        return true
    }

    private fun isProviderEnabledSafe(locationManager: LocationManager, provider: String): Boolean {
        return runCatching {
            locationManager.isProviderEnabled(provider)
        }.getOrDefault(false)
    }

    @SuppressLint("MissingPermission")
    private fun findBestLastKnownLocation(locationManager: LocationManager): Location? {
        val providers = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(LocationManager.FUSED_PROVIDER)
            }
            add(LocationManager.NETWORK_PROVIDER)
            add(LocationManager.GPS_PROVIDER)
            add(LocationManager.PASSIVE_PROVIDER)
        }

        var best: Location? = null
        for (provider in providers) {
            val loc = runCatching {
                if (isProviderEnabledSafe(locationManager, provider)) {
                    locationManager.getLastKnownLocation(provider)
                } else {
                    null
                }
            }.getOrNull()
            if (loc != null &&
                isValidCoordinates(loc.latitude, loc.longitude) &&
                (best == null || loc.time > best.time)
            ) {
                best = loc
            }
        }
        return best
    }

    @SuppressLint("MissingPermission")
    private suspend fun requestCurrentLocationApi30(
        context: Context,
        locationManager: LocationManager
    ): Location? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val hasFine = runCatching {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)

        val candidates = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                isProviderEnabledSafe(locationManager, LocationManager.FUSED_PROVIDER)
            ) {
                add(LocationManager.FUSED_PROVIDER)
            }
            if (isProviderEnabledSafe(locationManager, LocationManager.NETWORK_PROVIDER)) {
                add(LocationManager.NETWORK_PROVIDER)
            }
            if (hasFine && isProviderEnabledSafe(locationManager, LocationManager.GPS_PROVIDER)) {
                add(LocationManager.GPS_PROVIDER)
            }
        }
        if (candidates.isEmpty()) return null

        // Race all enabled providers in parallel and cancel the rest the instant the first valid
        // fix arrives, so indoor Wi-Fi/cell and rural/emulator GPS both succeed quickly.
        return withTimeoutOrNull(5500L) {
            coroutineScope {
                val winner = CompletableDeferred<Location?>()
                val signals = mutableListOf<CancellationSignal>()
                val jobs = candidates.map { provider ->
                    val signal = CancellationSignal()
                    signals.add(signal)
                    launch {
                        val loc = requestSingleProviderApi30(context, locationManager, provider, signal)
                        if (loc != null && isValidCoordinates(loc.latitude, loc.longitude)) {
                            winner.complete(loc)
                        }
                    }
                }
                launch {
                    jobs.forEach { it.join() }
                    winner.complete(null)
                }
                try {
                    winner.await()
                } finally {
                    signals.forEach { runCatching { it.cancel() } }
                    jobs.forEach { it.cancel() }
                }
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.R)
    @SuppressLint("MissingPermission")
    private suspend fun requestSingleProviderApi30(
        context: Context,
        locationManager: LocationManager,
        provider: String,
        signal: CancellationSignal
    ): Location? {
        return suspendCancellableCoroutine { cont ->
            cont.invokeOnCancellation { runCatching { signal.cancel() } }
            try {
                locationManager.getCurrentLocation(
                    provider,
                    signal,
                    context.mainExecutor
                ) { location ->
                    if (cont.isActive) {
                        cont.resume(location)
                    }
                }
            } catch (_: SecurityException) {
                if (cont.isActive) cont.resume(null)
            } catch (_: RuntimeException) {
                if (cont.isActive) cont.resume(null)
            }
        }
    }

    internal fun fallbackCoordinatesForTimeZone(timeZoneId: String): WeatherCoordinates =
        when (timeZoneId) {
            "America/Regina", "America/Swift_Current" ->
                WeatherCoordinates(50.4452, -104.6189, "Regina", "sk-32")
            "America/Winnipeg" ->
                WeatherCoordinates(49.8951, -97.1384, "Winnipeg", "mb-38")
            "America/Edmonton" ->
                WeatherCoordinates(53.5461, -113.4938, "Edmonton", "ab-50")
            "America/Vancouver" ->
                WeatherCoordinates(49.2827, -123.1207, "Vancouver", "bc-74")
            "America/Toronto" ->
                WeatherCoordinates(43.6532, -79.3832, "Toronto", "on-143")
            "America/Montreal" ->
                WeatherCoordinates(45.5017, -73.5673, "Montréal", "qc-147")
            "America/Halifax" ->
                WeatherCoordinates(44.6488, -63.5752, "Halifax", "ns-19")
            "America/St_Johns" ->
                WeatherCoordinates(47.5615, -52.7126, "St. John's", "nl-24")
            "America/Whitehorse" ->
                WeatherCoordinates(60.7212, -135.0568, "Whitehorse", "yt-16")
            "America/Yellowknife" ->
                WeatherCoordinates(62.4540, -114.3718, "Yellowknife", "nt-24")
            "America/Iqaluit" ->
                WeatherCoordinates(63.7467, -68.5170, "Iqaluit", "nu-21")
            else ->
                WeatherCoordinates(45.4215, -75.6972, "Ottawa", "on-118")
        }

    internal fun serializeDetailReport(report: WeatherDetailReport): String {
        val root = JSONObject().apply {
            put("tempC", report.snapshot.temperatureC)
            put("cond", report.snapshot.condition)
            put("loc", report.snapshot.locationName)
            put("type", report.snapshot.conditionType.name)
            put("fetchedAt", report.snapshot.fetchedAtMillis)
            put("stationId", report.stationId.orEmpty())
            put("stationName", report.stationName.orEmpty())
            put("regionName", report.regionName.orEmpty())
            put("provinceCode", report.provinceCode.orEmpty())
            if (report.latitude.isFinite()) put("lat", report.latitude)
            if (report.longitude.isFinite()) put("lon", report.longitude)
            put("observedAtIso", report.observedAtIso.orEmpty())
            report.feelsLikeC?.let { put("feelsLikeC", it) }
            put("feelsLikeLabel", report.feelsLikeLabel.orEmpty())
            report.windSpeedKmh?.let { put("windSpeedKmh", it) }
            report.windGustKmh?.let { put("windGustKmh", it) }
            put("windDirection", report.windDirection.orEmpty())
            report.humidityPercent?.let { put("humidityPercent", it) }
            report.dewpointC?.let { put("dewpointC", it) }
            report.pressureKpa?.let { put("pressureKpa", it) }
            put("pressureTendency", report.pressureTendency.orEmpty())
            put("sunriseIso", report.sunriseIso.orEmpty())
            put("sunsetIso", report.sunsetIso.orEmpty())
            report.normalHighC?.let { put("normalHighC", it) }
            report.normalLowC?.let { put("normalLowC", it) }
            put("sourceName", report.sourceName)
            put("usedDeviceGps", report.usedDeviceGps)
        }

        report.aqhi?.let { aqhi ->
            root.put(
                "aqhi",
                JSONObject().apply {
                    put("value", aqhi.value)
                    put("locationName", aqhi.locationName)
                    put("observedAtIso", aqhi.observedAtIso.orEmpty())
                }
            )
        }

        val alertsArr = JSONArray()
        report.alerts.forEach { alert ->
            alertsArr.put(
                JSONObject().apply {
                    put("title", alert.title)
                    put("type", alert.type)
                    put("severityColor", alert.severityColor.orEmpty())
                    put("issuedAtIso", alert.issuedAtIso.orEmpty())
                    put("expiresAtIso", alert.expiresAtIso.orEmpty())
                    put("detailText", alert.detailText.orEmpty())
                    put("impact", alert.impact.orEmpty())
                    put("confidence", alert.confidence.orEmpty())
                    put("url", alert.url.orEmpty())
                }
            )
        }
        root.put("alerts", alertsArr)

        val hourlyArr = JSONArray()
        report.hourly.forEach { h ->
            hourlyArr.put(
                JSONObject().apply {
                    put("ts", h.timestampIso)
                    put("tempC", h.temperatureC)
                    put("cond", h.condition)
                    put("type", h.conditionType.name)
                    h.precipChancePercent?.let { put("pop", it) }
                    h.windSpeedKmh?.let { put("wind", it) }
                    put("windDir", h.windDirection.orEmpty())
                    h.feelsLikeC?.let { put("feels", it) }
                }
            )
        }
        root.put("hourly", hourlyArr)

        val periodsArr = JSONArray()
        report.periods.forEach { p ->
            periodsArr.put(
                JSONObject().apply {
                    put("name", p.name)
                    put("short", p.shortSummary)
                    put("full", p.fullSummary)
                    put("type", p.conditionType.name)
                    p.temperatureC?.let { put("tempC", it) }
                    put("isHigh", p.isHigh)
                    p.lowTemperatureC?.let { put("lowC", it) }
                    p.precipChancePercent?.let { put("pop", it) }
                    put("precip", p.precipSummary.orEmpty())
                    p.uvIndex?.let { put("uv", it) }
                }
            )
        }
        root.put("periods", periodsArr)

        return root.toString()
    }

    internal fun deserializeDetailReport(raw: String): WeatherDetailReport? {
        return try {
            val root = JSONObject(raw)
            if (!root.has("tempC")) return null
            val type = WeatherConditionType.entries.firstOrNull { it.name == root.optString("type") }
                ?: WeatherConditionType.PARTLY_CLOUDY
            val stationId = root.optString("stationId").takeIf { it.isNotBlank() }

            val alerts = buildList {
                val arr = root.optJSONArray("alerts")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val title = obj.optString("title").trim()
                        if (title.isEmpty()) continue
                        add(
                            WeatherAlert(
                                title = title,
                                type = obj.optString("type").ifBlank { "alert" },
                                severityColor = obj.optString("severityColor").takeIf { it.isNotBlank() },
                                issuedAtIso = obj.optString("issuedAtIso").takeIf { it.isNotBlank() },
                                expiresAtIso = obj.optString("expiresAtIso").takeIf { it.isNotBlank() },
                                detailText = obj.optString("detailText").takeIf { it.isNotBlank() },
                                impact = obj.optString("impact").takeIf { it.isNotBlank() },
                                confidence = obj.optString("confidence").takeIf { it.isNotBlank() },
                                url = obj.optString("url").takeIf { it.isNotBlank() }
                            )
                        )
                    }
                }
            }

            val hourly = buildList {
                val arr = root.optJSONArray("hourly")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val hType = WeatherConditionType.entries.firstOrNull {
                            it.name == obj.optString("type")
                        } ?: WeatherConditionType.PARTLY_CLOUDY
                        add(
                            HourlyForecastItem(
                                timestampIso = obj.optString("ts"),
                                temperatureC = obj.optInt("tempC", 0),
                                condition = obj.optString("cond"),
                                conditionType = hType,
                                precipChancePercent = if (obj.has("pop")) obj.optInt("pop") else null,
                                windSpeedKmh = if (obj.has("wind")) obj.optInt("wind") else null,
                                windDirection = obj.optString("windDir").takeIf { it.isNotBlank() },
                                feelsLikeC = if (obj.has("feels")) obj.optInt("feels") else null
                            )
                        )
                    }
                }
            }

            val periods = buildList {
                val arr = root.optJSONArray("periods")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val pType = WeatherConditionType.entries.firstOrNull {
                            it.name == obj.optString("type")
                        } ?: WeatherConditionType.PARTLY_CLOUDY
                        add(
                            ForecastPeriod(
                                name = obj.optString("name"),
                                shortSummary = obj.optString("short"),
                                fullSummary = obj.optString("full"),
                                conditionType = pType,
                                temperatureC = if (obj.has("tempC")) obj.optInt("tempC") else null,
                                isHigh = obj.optBoolean("isHigh", true),
                                lowTemperatureC = if (obj.has("lowC")) obj.optInt("lowC") else null,
                                precipChancePercent = if (obj.has("pop")) obj.optInt("pop") else null,
                                precipSummary = obj.optString("precip").takeIf { it.isNotBlank() },
                                uvIndex = if (obj.has("uv")) obj.optInt("uv") else null
                            )
                        )
                    }
                }
            }

            val aqhiObj = root.optJSONObject("aqhi")
            val aqhi = if (aqhiObj != null && aqhiObj.has("value")) {
                val v = aqhiObj.optDouble("value", Double.NaN)
                if (v.isFinite()) {
                    AqhiReading(
                        value = v,
                        locationName = aqhiObj.optString("locationName"),
                        observedAtIso = aqhiObj.optString("observedAtIso").takeIf { it.isNotBlank() }
                    )
                } else {
                    null
                }
            } else {
                null
            }

            val snapshot = WeatherSnapshot(
                temperatureC = root.optInt("tempC", 0),
                condition = root.optString("cond"),
                locationName = root.optString("loc"),
                conditionType = type,
                fetchedAtMillis = root.optLong("fetchedAt", 0L),
                activeAlertCount = alerts.size,
                stationId = stationId
            )

            WeatherDetailReport(
                snapshot = snapshot,
                stationId = stationId,
                stationName = root.optString("stationName").takeIf { it.isNotBlank() },
                regionName = root.optString("regionName").takeIf { it.isNotBlank() },
                provinceCode = root.optString("provinceCode").takeIf { it.isNotBlank() },
                latitude = root.optDouble("lat", Double.NaN),
                longitude = root.optDouble("lon", Double.NaN),
                observedAtIso = root.optString("observedAtIso").takeIf { it.isNotBlank() },
                feelsLikeC = if (root.has("feelsLikeC")) root.optInt("feelsLikeC") else null,
                feelsLikeLabel = root.optString("feelsLikeLabel").takeIf { it.isNotBlank() },
                windSpeedKmh = if (root.has("windSpeedKmh")) root.optInt("windSpeedKmh") else null,
                windGustKmh = if (root.has("windGustKmh")) root.optInt("windGustKmh") else null,
                windDirection = root.optString("windDirection").takeIf { it.isNotBlank() },
                humidityPercent = if (root.has("humidityPercent")) root.optInt("humidityPercent") else null,
                dewpointC = root.optDouble("dewpointC", Double.NaN).takeIf { it.isFinite() },
                pressureKpa = root.optDouble("pressureKpa", Double.NaN).takeIf { it.isFinite() },
                pressureTendency = root.optString("pressureTendency").takeIf { it.isNotBlank() },
                sunriseIso = root.optString("sunriseIso").takeIf { it.isNotBlank() },
                sunsetIso = root.optString("sunsetIso").takeIf { it.isNotBlank() },
                normalHighC = if (root.has("normalHighC")) root.optInt("normalHighC") else null,
                normalLowC = if (root.has("normalLowC")) root.optInt("normalLowC") else null,
                alerts = alerts,
                hourly = hourly,
                periods = periods,
                aqhi = aqhi,
                sourceName = root.optString("sourceName").ifBlank { "Environment Canada" },
                usedDeviceGps = root.optBoolean("usedDeviceGps", false)
            )
        } catch (_: JSONException) {
            null
        } catch (_: RuntimeException) {
            null
        }
    }
}
