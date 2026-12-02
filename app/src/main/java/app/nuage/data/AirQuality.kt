package app.nuage.data

import app.nuage.net.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONObject
import java.time.LocalDateTime

/** Pollens suivis par Open-Meteo (modèle européen CAMS : Europe seulement, en saison). */
enum class Pollen(val key: String, val label: String, val group: Group) {
    ALDER("alder_pollen", "Aulne", Group.TREE),
    BIRCH("birch_pollen", "Bouleau", Group.TREE),
    OLIVE("olive_pollen", "Olivier", Group.TREE),
    GRASS("grass_pollen", "Graminées", Group.GRASS),
    MUGWORT("mugwort_pollen", "Armoise", Group.WEED),
    RAGWEED("ragweed_pollen", "Ambroisie", Group.WEED);

    /** Seuils en grains/m³ (faible, modéré, élevé, très élevé), d'après le National Allergy Bureau. */
    enum class Group(val thresholds: DoubleArray) {
        TREE(doubleArrayOf(1.0, 15.0, 90.0, 1500.0)),
        GRASS(doubleArrayOf(1.0, 5.0, 20.0, 200.0)),
        WEED(doubleArrayOf(1.0, 10.0, 50.0, 500.0)),
    }

    /** 0 = aucun, 1 = faible, 2 = modéré, 3 = élevé, 4 = très élevé. */
    fun level(grains: Double): Int = group.thresholds.count { grains >= it }

    companion object {
        val LEVELS = listOf("Aucun", "Faible", "Modéré", "Élevé", "Très élevé")
    }
}

data class AirQuality(
    /** Indice européen de qualité de l'air (EAQI). */
    val aqi: Int?,
    val pm25: Double?,
    val pm10: Double?,
    val ozone: Double?,
    val no2: Double?,
    /** Maximum d'aujourd'hui pour chaque pollen ; null s'il n'y a pas de données ici (hors Europe). */
    val pollenToday: Map<Pollen, Double>?,
) {
    val level: Int?
        get() = aqi?.let { when { it < 20 -> 0; it < 40 -> 1; it < 60 -> 2; it < 80 -> 3; it < 100 -> 4; else -> 5 } }

    companion object {
        val LEVELS = listOf("Bonne", "Correcte", "Moyenne", "Médiocre", "Très mauvaise", "Extrêmement mauvaise")
    }
}

/** Qualité de l'air et pollens (Open-Meteo, gratuit, sans clé). */
object AirQualityApi {

    private const val URL = "https://air-quality-api.open-meteo.com/v1/air-quality"

    suspend fun fetchRaw(lat: Double, lon: Double): String = withContext(Dispatchers.IO) {
        val url = URL.toHttpUrl().newBuilder()
            .addQueryParameter("latitude", "%.4f".format(java.util.Locale.ROOT, lat))
            .addQueryParameter("longitude", "%.4f".format(java.util.Locale.ROOT, lon))
            .addQueryParameter("timezone", "auto")
            .addQueryParameter("forecast_days", "1")
            .addQueryParameter("current", "european_aqi,pm2_5,pm10,ozone,nitrogen_dioxide")
            .addQueryParameter("hourly", Pollen.entries.joinToString(",") { it.key })
            .build()
        Http.get(url.toString())
    }

    fun parse(raw: String): AirQuality? = runCatching {
        val o = JSONObject(raw)
        if (o.optBoolean("error")) return null
        val c = o.optJSONObject("current") ?: JSONObject()
        fun num(key: String) = c.opt(key).let { if (it is Number) it.toDouble() else null }
        val today = c.optString("time").takeIf { it.isNotBlank() }?.let { LocalDateTime.parse(it).toLocalDate() }
        val h = o.optJSONObject("hourly")
        val times = h?.optJSONArray("time")
        val pollen = if (h == null || times == null) null else {
            val map = Pollen.entries.associateWith { p ->
                val a = h.optJSONArray(p.key)
                var max: Double? = null
                if (a != null) for (i in 0 until minOf(a.length(), times.length())) {
                    if (today != null && LocalDateTime.parse(times.getString(i)).toLocalDate() != today) continue
                    val v = a.opt(i)
                    if (v is Number) max = maxOf(max ?: 0.0, v.toDouble())
                }
                max
            }
            // Aucune valeur du tout : le modèle ne couvre pas ce lieu
            if (map.values.all { it == null }) null else map.mapValues { it.value ?: 0.0 }
        }
        AirQuality(num("european_aqi")?.toInt(), num("pm2_5"), num("pm10"), num("ozone"), num("nitrogen_dioxide"), pollen)
    }.getOrNull()
}
