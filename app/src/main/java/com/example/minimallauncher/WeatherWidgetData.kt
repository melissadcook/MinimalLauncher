package com.example.minimallauncher

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.CancellationSignal
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Immutable
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URISyntaxException
import java.util.Locale
import java.util.TimeZone
import kotlin.coroutines.coroutineContext
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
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
    val fetchedAtMillis: Long
)

@Immutable
sealed interface WeatherUiState {
    data object Loading : WeatherUiState
    data class Ready(val snapshot: WeatherSnapshot, val isRefreshing: Boolean = false) : WeatherUiState
    data object Unavailable : WeatherUiState
}

internal data class WeatherCoordinates(
    val latitude: Double,
    val longitude: Double,
    val fallbackCity: String
)

/**
 * Parses Environment and Climate Change Canada (api.weather.gc.ca) realtime citypage GeoJSON
 * and Open-Meteo's Environment Canada GEM model fallback JSON.
 */
object EnvironmentCanadaWeatherParser {

    fun parseCitypageGeoJson(
        json: String,
        targetLat: Double,
        targetLon: Double,
        nowMillis: Long = System.currentTimeMillis()
    ): WeatherSnapshot? {
        return try {
            val root = JSONObject(json)
            val features = root.optJSONArray("features") ?: return null
            var bestSnapshot: WeatherSnapshot? = null
            var bestDistSq = Double.MAX_VALUE

            for (i in 0 until features.length()) {
                val feature = features.optJSONObject(i) ?: continue
                val properties = feature.optJSONObject("properties") ?: continue
                val current = properties.optJSONObject("currentConditions") ?: continue
                val tempObj = current.optJSONObject("temperature") ?: continue
                val tempValueObj = tempObj.optJSONObject("value")
                val rawTemp = when {
                    tempValueObj != null -> tempValueObj.optDouble("en", Double.NaN)
                    tempObj.has("value") -> tempObj.optDouble("value", Double.NaN)
                    else -> tempObj.optDouble("en", Double.NaN)
                }
                if (rawTemp.isNaN() || !rawTemp.isFinite()) continue

                val coords = feature.optJSONObject("geometry")?.optJSONArray("coordinates")
                val distSq = distanceSquared(coords, targetLat, targetLon)
                if (distSq >= bestDistSq) continue

                val city = properties.optJSONObject("name")?.optString("en").orEmpty().trim()
                val rawCondition = current.optJSONObject("condition")?.optString("en").orEmpty().trim()
                val iconCode = current.optJSONObject("iconCode")?.optInt("value", -1)
                    ?.takeIf { it >= 0 }
                val conditionType = mapEcccIconCode(iconCode)
                val condition = rawCondition.ifBlank { defaultConditionLabel(conditionType) }

                bestDistSq = distSq
                bestSnapshot = WeatherSnapshot(
                    temperatureC = rawTemp.roundToInt(),
                    condition = condition,
                    locationName = city,
                    conditionType = conditionType,
                    fetchedAtMillis = nowMillis
                )
            }
            bestSnapshot
        } catch (_: JSONException) {
            null
        } catch (_: RuntimeException) {
            null
        }
    }

    fun parseOpenMeteoJson(
        json: String,
        fallbackCity: String,
        nowMillis: Long = System.currentTimeMillis()
    ): WeatherSnapshot? {
        return try {
            val root = JSONObject(json)
            val current = root.optJSONObject("current") ?: return null
            val temp = current.optDouble("temperature_2m", Double.NaN)
            if (temp.isNaN() || !temp.isFinite()) return null
            val wmoCode = current.optInt("weather_code", 0)
            val (condition, type) = mapWmoCode(wmoCode)
            WeatherSnapshot(
                temperatureC = temp.roundToInt(),
                condition = condition,
                locationName = fallbackCity,
                conditionType = type,
                fetchedAtMillis = nowMillis
            )
        } catch (_: JSONException) {
            null
        } catch (_: RuntimeException) {
            null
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
}

/**
 * Fetches and caches live weather from Environment and Climate Change Canada (api.weather.gc.ca),
 * with an automatic fallback to Open-Meteo's Environment Canada GEM model.
 */
object WeatherRepository {

    private const val PREFS_NAME = "minimal_launcher_weather"
    private const val KEY_TEMP_C = "temp_c"
    private const val KEY_CONDITION = "condition"
    private const val KEY_LOCATION = "location"
    private const val KEY_TYPE = "condition_type"
    private const val KEY_FETCHED_AT = "fetched_at"

    internal const val STALE_MS = 5L * 60L * 1000L
    internal const val FAILURE_RETRY_COOLDOWN_MS = 30L * 1000L
    private const val LOCATION_MAX_AGE_MS = 10L * 60L * 1000L
    private const val CONNECT_TIMEOUT_MS = 6000
    private const val READ_TIMEOUT_MS = 6000
    private const val MAX_RESPONSE_BYTES = 512 * 1024

    fun hasLocationPermission(context: Context): Boolean {
        return runCatching {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.ACCESS_COARSE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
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
                fetchedAtMillis = prefs.getLong(KEY_FETCHED_AT, 0L)
            )
        }.getOrNull()
    }

    fun isStale(snapshot: WeatherSnapshot?, nowMillis: Long = System.currentTimeMillis()): Boolean {
        if (snapshot == null) return true
        return abs(nowMillis - snapshot.fetchedAtMillis) >= STALE_MS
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
            }
        }
    }

    suspend fun fetchLiveWeather(context: Context): WeatherSnapshot? {
        val appContext = context.applicationContext
        if (!hasActiveInternet(appContext)) {
            return null
        }

        val snapshot = withContext(Dispatchers.IO) {
            val coords = resolveCoordinates(appContext)
            coroutineContext.ensureActive()
            val eccc = fetchFromEnvironmentCanada(coords)
            if (eccc != null) {
                eccc
            } else {
                coroutineContext.ensureActive()
                fetchFromOpenMeteoGem(coords)
            }
        }
        if (snapshot != null) {
            withContext(Dispatchers.IO) {
                saveCached(appContext, snapshot)
            }
        }
        return snapshot
    }

    private suspend fun fetchFromEnvironmentCanada(coords: WeatherCoordinates): WeatherSnapshot? {
        val deltas = doubleArrayOf(0.6, 1.8)
        for (delta in deltas) {
            coroutineContext.ensureActive()
            val minLon = (coords.longitude - delta).coerceIn(-180.0, 180.0)
            val minLat = (coords.latitude - delta).coerceIn(-90.0, 90.0)
            val maxLon = (coords.longitude + delta).coerceIn(-180.0, 180.0)
            val maxLat = (coords.latitude + delta).coerceIn(-90.0, 90.0)
            val url = String.format(
                Locale.US,
                "https://api.weather.gc.ca/collections/citypageweather-realtime/items" +
                    "?bbox=%.4f,%.4f,%.4f,%.4f&limit=10&f=json",
                minLon,
                minLat,
                maxLon,
                maxLat
            )
            val body = httpGet(url) ?: continue
            val parsed = EnvironmentCanadaWeatherParser.parseCitypageGeoJson(
                json = body,
                targetLat = coords.latitude,
                targetLon = coords.longitude
            )
            if (parsed != null) return parsed
        }
        return null
    }

    private fun fetchFromOpenMeteoGem(coords: WeatherCoordinates): WeatherSnapshot? {
        val url = String.format(
            Locale.US,
            "https://api.open-meteo.com/v1/forecast" +
                "?latitude=%.4f&longitude=%.4f&current=temperature_2m,weather_code&models=gem_seamless",
            coords.latitude,
            coords.longitude
        )
        val body = httpGet(url) ?: return null
        return EnvironmentCanadaWeatherParser.parseOpenMeteoJson(body, coords.fallbackCity)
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
                setRequestProperty("User-Agent", "MinimalLauncher/1.0 (Android)")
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
            return WeatherCoordinates(
                latitude = bestLastKnown.latitude,
                longitude = bestLastKnown.longitude,
                fallbackCity = fallback.fallbackCity
            )
        }

        val fresh = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            requestCurrentLocationApi30(context, locationManager)
                ?.takeIf { isValidCoordinates(it.latitude, it.longitude) }
        } else {
            null
        }

        val chosen = fresh ?: bestLastKnown
        return if (chosen != null) {
            WeatherCoordinates(
                latitude = chosen.latitude,
                longitude = chosen.longitude,
                fallbackCity = fallback.fallbackCity
            )
        } else {
            fallback
        }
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
        val provider = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                isProviderEnabledSafe(locationManager, LocationManager.FUSED_PROVIDER) ->
                LocationManager.FUSED_PROVIDER
            isProviderEnabledSafe(locationManager, LocationManager.NETWORK_PROVIDER) ->
                LocationManager.NETWORK_PROVIDER
            isProviderEnabledSafe(locationManager, LocationManager.GPS_PROVIDER) ->
                LocationManager.GPS_PROVIDER
            else -> return null
        }

        return withTimeoutOrNull(4500L) {
            suspendCancellableCoroutine { cont ->
                val signal = CancellationSignal()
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
    }

    internal fun fallbackCoordinatesForTimeZone(timeZoneId: String): WeatherCoordinates =
        when (timeZoneId) {
            "America/Regina", "America/Swift_Current" ->
                WeatherCoordinates(50.4452, -104.6189, "Regina")
            "America/Winnipeg" ->
                WeatherCoordinates(49.8951, -97.1384, "Winnipeg")
            "America/Edmonton" ->
                WeatherCoordinates(53.5461, -113.4938, "Edmonton")
            "America/Vancouver" ->
                WeatherCoordinates(49.2827, -123.1207, "Vancouver")
            "America/Toronto" ->
                WeatherCoordinates(43.6532, -79.3832, "Toronto")
            "America/Montreal" ->
                WeatherCoordinates(45.5017, -73.5673, "Montreal")
            "America/Halifax" ->
                WeatherCoordinates(44.6488, -63.5752, "Halifax")
            "America/St_Johns" ->
                WeatherCoordinates(47.5615, -52.7126, "St. John's")
            "America/Whitehorse" ->
                WeatherCoordinates(60.7212, -135.0568, "Whitehorse")
            "America/Yellowknife" ->
                WeatherCoordinates(62.4540, -114.3718, "Yellowknife")
            "America/Iqaluit" ->
                WeatherCoordinates(63.7467, -68.5170, "Iqaluit")
            else ->
                WeatherCoordinates(45.4215, -75.6972, "Ottawa")
        }
}
