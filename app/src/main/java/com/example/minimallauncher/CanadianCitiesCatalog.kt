package com.example.minimallauncher

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.core.content.edit
import java.text.Normalizer
import java.util.Locale
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

@Immutable
data class WeatherLocation(
    val id: String?,
    val name: String,
    val province: String,
    val latitude: Double,
    val longitude: Double,
    val isCurrentLocation: Boolean = false
) {
    val cacheKey: String = when {
        isCurrentLocation -> "current"
        !id.isNullOrBlank() -> id.lowercase(Locale.US).replace(CACHE_KEY_ID_REGEX, "_")
        else -> "${name.lowercase(Locale.US).replace(CACHE_KEY_NAME_REGEX, "_")}_${province.lowercase(Locale.US)}"
    }

    val displaySubtitle: String
        get() = if (isCurrentLocation) "Current Location" else province

    companion object {
        private val CACHE_KEY_ID_REGEX = Regex("[^a-z0-9_-]")
        private val CACHE_KEY_NAME_REGEX = Regex("[^a-z0-9]")

        val CURRENT_LOCATION = WeatherLocation(
            id = null,
            name = "Current Location",
            province = "",
            latitude = Double.NaN,
            longitude = Double.NaN,
            isCurrentLocation = true
        )
    }
}

/**
 * Curated offline catalog of major Canadian forecast cities with verified
 * Environment and Climate Change Canada (api.weather.gc.ca) station identifiers.
 */
object CanadianCitiesCatalog {

    val CITIES: List<WeatherLocation> = listOf(
        // Saskatchewan
        WeatherLocation("sk-32", "Regina", "SK", 50.4500, -104.6200),
        WeatherLocation("sk-40", "Saskatoon", "SK", 52.1300, -106.6600),
        WeatherLocation("sk-24", "Moose Jaw", "SK", 50.4000, -105.5300),
        WeatherLocation("sk-27", "Prince Albert", "SK", 53.2000, -105.7600),
        WeatherLocation("sk-41", "Swift Current", "SK", 50.2800, -107.7900),
        // Alberta
        WeatherLocation("ab-52", "Calgary", "AB", 51.0500, -114.0600),
        WeatherLocation("ab-50", "Edmonton", "AB", 53.5400, -113.4900),
        WeatherLocation("ab-29", "Red Deer", "AB", 52.2700, -113.8100),
        WeatherLocation("ab-30", "Lethbridge", "AB", 49.6900, -112.8400),
        WeatherLocation("ab-49", "Banff", "AB", 51.1800, -115.5700),
        // British Columbia
        WeatherLocation("bc-74", "Vancouver", "BC", 49.2400, -123.1200),
        WeatherLocation("bc-85", "Victoria", "BC", 48.4300, -123.3600),
        WeatherLocation("bc-48", "Kelowna", "BC", 49.8800, -119.4800),
        WeatherLocation("bc-79", "Prince George", "BC", 53.9100, -122.7800),
        // Manitoba
        WeatherLocation("mb-38", "Winnipeg", "MB", 49.8900, -97.1300),
        WeatherLocation("mb-52", "Brandon", "MB", 49.8500, -99.9500),
        // Ontario
        WeatherLocation("on-143", "Toronto", "ON", 43.6500, -79.3800),
        WeatherLocation("on-118", "Ottawa", "ON", 45.4000, -75.6900),
        WeatherLocation("on-77", "Hamilton", "ON", 43.2600, -79.8700),
        WeatherLocation("on-137", "London", "ON", 42.9800, -81.2500),
        WeatherLocation("on-82", "Kitchener-Waterloo", "ON", 43.4500, -80.4900),
        WeatherLocation("on-94", "Windsor", "ON", 42.2900, -83.0500),
        WeatherLocation("on-100", "Thunder Bay", "ON", 48.4100, -89.2400),
        WeatherLocation("on-174", "Sudbury", "ON", 46.4900, -81.0000),
        // Quebec
        WeatherLocation("qc-147", "Montréal", "QC", 45.5100, -73.5500),
        WeatherLocation("qc-133", "Québec", "QC", 46.8100, -71.2100),
        WeatherLocation("qc-126", "Gatineau", "QC", 45.4900, -75.6600),
        WeatherLocation("qc-136", "Sherbrooke", "QC", 45.4000, -71.8900),
        // Atlantic
        WeatherLocation("ns-19", "Halifax", "NS", 44.6500, -63.5900),
        WeatherLocation("ns-31", "Sydney", "NS", 46.1400, -60.2000),
        WeatherLocation("nb-36", "Moncton", "NB", 46.0900, -64.7900),
        WeatherLocation("nb-29", "Fredericton", "NB", 45.9600, -66.6500),
        WeatherLocation("nb-23", "Saint John", "NB", 45.2800, -66.0800),
        WeatherLocation("pe-5", "Charlottetown", "PE", 46.2400, -63.1300),
        WeatherLocation("nl-24", "St. John's", "NL", 47.5600, -52.7200),
        // Territories
        WeatherLocation("yt-16", "Whitehorse", "YT", 60.7200, -135.0600),
        WeatherLocation("nt-24", "Yellowknife", "NT", 62.4500, -114.3700),
        WeatherLocation("nu-21", "Iqaluit", "NU", 63.7500, -68.5200)
    )

    private val PROVINCE_NAMES = mapOf(
        "SK" to "saskatchewan",
        "AB" to "alberta",
        "BC" to "british columbia",
        "MB" to "manitoba",
        "ON" to "ontario",
        "QC" to "quebec",
        "NS" to "nova scotia",
        "NB" to "new brunswick",
        "PE" to "prince edward island",
        "NL" to "newfoundland labrador",
        "YT" to "yukon",
        "NT" to "northwest territories",
        "NU" to "nunavut"
    )

    fun provinceCodeFromStationId(stationId: String?): String {
        val prefix = stationId?.substringBefore('-')?.uppercase(Locale.US).orEmpty()
        return if (prefix in PROVINCE_NAMES) prefix else ""
    }

    private data class IndexedCity(
        val location: WeatherLocation,
        val normalizedName: String,
        val provinceLower: String,
        val fullProvince: String
    )

    private val INDEXED_CITIES: List<IndexedCity> by lazy {
        CITIES.map { city ->
            IndexedCity(
                location = city,
                normalizedName = normalizeForSearch(city.name),
                provinceLower = city.province.lowercase(Locale.US),
                fullProvince = PROVINCE_NAMES[city.province].orEmpty()
            )
        }
    }

    fun searchOffline(query: String): List<WeatherLocation> {
        val normalized = normalizeForSearch(query)
        if (normalized.isEmpty()) return CITIES
        return INDEXED_CITIES.filter { entry ->
            entry.normalizedName.contains(normalized) ||
                entry.provinceLower == normalized ||
                entry.fullProvince.contains(normalized)
        }.sortedWith(
            compareByDescending<IndexedCity> { it.normalizedName.startsWith(normalized) }
                .thenBy { it.normalizedName }
        ).map { it.location }
    }

    internal fun normalizeForSearch(input: String): String {
        val trimmed = input.trim().lowercase(Locale.US)
        if (trimmed.isEmpty()) return ""
        val decomposed = Normalizer.normalize(trimmed, Normalizer.Form.NFD)
        return decomposed.replace(DIACRITICS_REGEX, "")
    }

    private val DIACRITICS_REGEX = Regex("\\p{InCombiningDiacriticalMarks}+")
}

object WeatherLocationsRepository {
    private const val PREFS_NAME = "minimal_launcher_weather"
    private const val KEY_SAVED_CITIES = "saved_cities_v1"
    private const val KEY_ACTIVE_CITY_ID = "active_city_id_v1"
    const val MAX_SAVED_CITIES = 6

    fun loadSavedCities(context: Context): List<WeatherLocation> {
        return runCatching {
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val raw = prefs.getString(KEY_SAVED_CITIES, null) ?: return emptyList()
            deserializeLocations(raw)
        }.getOrDefault(emptyList())
    }

    fun saveCities(context: Context, cities: List<WeatherLocation>) {
        runCatching {
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs.edit {
                putString(KEY_SAVED_CITIES, serializeLocations(cities.take(MAX_SAVED_CITIES)))
            }
        }
    }

    fun addCity(existing: List<WeatherLocation>, city: WeatherLocation): List<WeatherLocation> {
        if (city.isCurrentLocation) return existing
        val deduped = existing.filterNot { isSameLocation(it, city) }
        return (listOf(city.copy(isCurrentLocation = false)) + deduped).take(MAX_SAVED_CITIES)
    }

    fun removeCity(existing: List<WeatherLocation>, city: WeatherLocation): List<WeatherLocation> {
        return existing.filterNot { isSameLocation(it, city) }
    }

    fun loadActiveLocation(context: Context, savedCities: List<WeatherLocation>): WeatherLocation {
        return runCatching {
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val activeId = prefs.getString(KEY_ACTIVE_CITY_ID, null)?.takeIf { it.isNotBlank() }
                ?: return WeatherLocation.CURRENT_LOCATION
            savedCities.firstOrNull { it.id.equals(activeId, ignoreCase = true) }
                ?: CanadianCitiesCatalog.CITIES.firstOrNull { it.id.equals(activeId, ignoreCase = true) }
                ?: WeatherLocation.CURRENT_LOCATION
        }.getOrDefault(WeatherLocation.CURRENT_LOCATION)
    }

    fun saveActiveLocation(context: Context, location: WeatherLocation) {
        runCatching {
            val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs.edit {
                if (location.isCurrentLocation || location.id.isNullOrBlank()) {
                    remove(KEY_ACTIVE_CITY_ID)
                } else {
                    putString(KEY_ACTIVE_CITY_ID, location.id)
                }
            }
        }
    }

    internal fun isSameLocation(a: WeatherLocation, b: WeatherLocation): Boolean {
        if (a.isCurrentLocation && b.isCurrentLocation) return true
        if (!a.id.isNullOrBlank() && !b.id.isNullOrBlank()) {
            return a.id.equals(b.id, ignoreCase = true)
        }
        return a.name.equals(b.name, ignoreCase = true) && a.province.equals(b.province, ignoreCase = true)
    }

    internal fun serializeLocations(cities: List<WeatherLocation>): String {
        val arr = JSONArray()
        cities.forEach { city ->
            arr.put(
                JSONObject().apply {
                    put("id", city.id.orEmpty())
                    put("name", city.name)
                    put("province", city.province)
                    put("lat", city.latitude)
                    put("lon", city.longitude)
                }
            )
        }
        return arr.toString()
    }

    internal fun deserializeLocations(raw: String): List<WeatherLocation> {
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id").trim().takeIf { it.isNotEmpty() }
                    val name = obj.optString("name").trim()
                    val province = obj.optString("province").trim()
                    val lat = obj.optDouble("lat", Double.NaN)
                    val lon = obj.optDouble("lon", Double.NaN)
                    if (name.isNotEmpty() && lat.isFinite() && lon.isFinite()) {
                        add(WeatherLocation(id, name, province, lat, lon, isCurrentLocation = false))
                    }
                }
            }.take(MAX_SAVED_CITIES)
        } catch (_: JSONException) {
            emptyList()
        } catch (_: RuntimeException) {
            emptyList()
        }
    }
}
