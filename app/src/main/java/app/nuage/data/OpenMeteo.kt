package app.nuage.data

import app.nuage.net.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * Prévisions Open-Meteo (gratuit, sans compte ni clé, sans pistage). Le modèle
 * « best match » prend les meilleurs modèles du pays (Météo-France AROME en France…).
 */
object OpenMeteo {

    private const val FORECAST = "https://api.open-meteo.com/v1/forecast"
    private const val GEOCODING = "https://geocoding-api.open-meteo.com/v1/search"

    /** Prévisions brutes (JSON), à garder en cache tel quel. */
    suspend fun fetchRaw(lat: Double, lon: Double): String = withContext(Dispatchers.IO) {
        val url = FORECAST.toHttpUrl().newBuilder()
            .addQueryParameter("latitude", "%.4f".format(java.util.Locale.ROOT, lat))
            .addQueryParameter("longitude", "%.4f".format(java.util.Locale.ROOT, lon))
            .addQueryParameter("timezone", "auto")
            .addQueryParameter("forecast_days", "10")
            .addQueryParameter("wind_speed_unit", "kmh")
            .addQueryParameter("current", "temperature_2m,apparent_temperature,relative_humidity_2m,is_day,precipitation," +
                "weather_code,pressure_msl,wind_speed_10m,wind_direction_10m,wind_gusts_10m,uv_index,visibility")
            .addQueryParameter("hourly", "temperature_2m,precipitation_probability,precipitation,weather_code," +
                "wind_speed_10m,wind_gusts_10m,is_day,snowfall,apparent_temperature,relative_humidity_2m,uv_index")
            .addQueryParameter("daily", "weather_code,temperature_2m_max,temperature_2m_min,precipitation_sum," +
                "precipitation_probability_max,snowfall_sum,sunrise,sunset,uv_index_max,wind_speed_10m_max,wind_gusts_10m_max")
            .addQueryParameter("minutely_15", "precipitation")
            .addQueryParameter("forecast_minutely_15", "8")
            .build()
        Http.get(url.toString())
    }

    /** Lecture des prévisions (null si la réponse est inutilisable). */
    fun parse(raw: String, fetchedAt: Long): Forecast? = runCatching {
        val o = JSONObject(raw)
        if (o.optBoolean("error")) return null
        val c = o.getJSONObject("current")
        val current = CurrentWeather(
            time = LocalDateTime.parse(c.getString("time")),
            temperature = c.optDouble("temperature_2m"),
            feelsLike = c.optDouble("apparent_temperature"),
            humidity = c.optInt("relative_humidity_2m"),
            isDay = c.optInt("is_day", 1) == 1,
            precipitation = c.optDouble("precipitation", 0.0),
            code = c.optInt("weather_code"),
            pressure = c.optDouble("pressure_msl"),
            windSpeed = c.optDouble("wind_speed_10m"),
            windDirection = c.optInt("wind_direction_10m"),
            windGusts = c.optDouble("wind_gusts_10m"),
            uvIndex = c.optDouble("uv_index", 0.0),
            visibilityKm = c.optDouble("visibility").takeIf { !it.isNaN() }?.let { it / 1000.0 },
        )
        val h = o.getJSONObject("hourly")
        val ht = h.getJSONArray("time")
        val hourly = (0 until ht.length()).map { i ->
            HourWeather(
                time = LocalDateTime.parse(ht.getString(i)),
                temperature = h.num("temperature_2m", i),
                precipProbability = h.num("precipitation_probability", i).toInt(),
                precipitation = h.num("precipitation", i),
                code = h.num("weather_code", i).toInt(),
                windSpeed = h.num("wind_speed_10m", i),
                windGusts = h.num("wind_gusts_10m", i),
                isDay = h.num("is_day", i, 1.0) == 1.0,
                snowfall = h.num("snowfall", i),
                feelsLike = h.num("apparent_temperature", i, h.num("temperature_2m", i)),
                humidity = h.num("relative_humidity_2m", i).toInt(),
                uvIndex = h.num("uv_index", i),
            )
        }
        val d = o.getJSONObject("daily")
        val dt = d.getJSONArray("time")
        val daily = (0 until dt.length()).map { i ->
            DayWeather(
                date = LocalDate.parse(dt.getString(i)),
                code = d.num("weather_code", i).toInt(),
                max = d.num("temperature_2m_max", i),
                min = d.num("temperature_2m_min", i),
                precipitation = d.num("precipitation_sum", i),
                precipProbability = d.num("precipitation_probability_max", i).toInt(),
                snowfall = d.num("snowfall_sum", i),
                sunrise = d.optJSONArray("sunrise")?.optString(i)?.takeIf { it.isNotBlank() && it != "null" }?.let(LocalDateTime::parse),
                sunset = d.optJSONArray("sunset")?.optString(i)?.takeIf { it.isNotBlank() && it != "null" }?.let(LocalDateTime::parse),
                uvMax = d.num("uv_index_max", i),
                windMax = d.num("wind_speed_10m_max", i),
                gustsMax = d.num("wind_gusts_10m_max", i),
            )
        }
        val m = o.optJSONObject("minutely_15")
        val quarters = m?.optJSONArray("time")?.let { mt ->
            (0 until mt.length()).mapNotNull { i ->
                val p = m.optJSONArray("precipitation")?.opt(i)
                if (p == null || p == JSONObject.NULL) null else QuarterRain(LocalDateTime.parse(mt.getString(i)), (p as Number).toDouble())
            }
        }.orEmpty()
        Forecast(current, hourly, daily, quarters, o.optString("timezone"), fetchedAt)
    }.getOrNull()

    /** Valeur numérique d'une série (les trous « null » valent [default]). */
    private fun JSONObject.num(key: String, i: Int, default: Double = 0.0): Double {
        val a: JSONArray = optJSONArray(key) ?: return default
        val v = a.opt(i)
        return if (v == null || v == JSONObject.NULL) default else (v as Number).toDouble()
    }

    /** Recherche de villes par leur nom. */
    suspend fun searchPlaces(query: String): List<Place> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        val url = GEOCODING.toHttpUrl().newBuilder()
            .addQueryParameter("name", query.trim())
            .addQueryParameter("count", "15")
            .addQueryParameter("language", java.util.Locale.getDefault().language.ifBlank { "fr" })
            .addQueryParameter("format", "json")
            .build()
        val o = JSONObject(Http.get(url.toString()))
        val arr = o.optJSONArray("results") ?: return@withContext emptyList()
        (0 until arr.length()).mapNotNull { i ->
            val r = arr.optJSONObject(i) ?: return@mapNotNull null
            val name = r.optString("name").ifBlank { return@mapNotNull null }
            Place(
                id = "om:" + r.optLong("id"),
                name = name,
                detail = listOf(r.optString("admin1"), r.optString("country")).filter { it.isNotBlank() }.distinct().joinToString(", "),
                lat = r.optDouble("latitude"),
                lon = r.optDouble("longitude"),
            )
        }
    }
}
