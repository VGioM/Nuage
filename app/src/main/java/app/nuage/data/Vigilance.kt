package app.nuage.data

import app.nuage.net.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONArray
import org.json.JSONObject
import java.text.Normalizer
import java.time.OffsetDateTime
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/** Une vigilance officielle (Météo-France et les autres services européens, via MeteoAlarm). */
data class Vigilance(
    /** Clé stable de l'épisode (type + niveau + début) : notifié une seule fois. */
    val key: String,
    /** 2 = jaune, 3 = orange, 4 = rouge. */
    val level: Int,
    val type: String,
    val title: String,
    val description: String,
    val instruction: String,
    val onset: OffsetDateTime?,
    val expires: OffsetDateTime,
    val sender: String,
    val area: String,
) {
    val color: String get() = when (level) { 4 -> "rouge"; 3 -> "orange"; else -> "jaune" }
    val dot: String get() = when (level) { 4 -> "🔴"; 3 -> "🟠"; else -> "🟡" }
    val emoji: String get() = when (type) {
        "wind" -> "💨"
        "snow-ice" -> "❄️"
        "thunderstorm" -> "⛈️"
        "fog" -> "🌫️"
        "high-temperature" -> "🥵"
        "low-temperature" -> "🥶"
        "coastalevent" -> "🌊"
        "forest-fire" -> "🔥"
        "avalanches" -> "🏔️"
        "rain", "rain-flood" -> "🌧️"
        "flooding" -> "🌊"
        else -> "⚠️"
    }
}

/**
 * Vigilances officielles via les flux publics de MeteoAlarm (gratuits, sans clé), pour 38 pays d'Europe.
 * On retrouve la zone d'un lieu (département en France) grâce à OpenStreetMap, une seule fois par lieu.
 */
object Vigilances {

    private val FEEDS = mapOf(
        "at" to "austria", "be" to "belgium", "ba" to "bosnia-herzegovina", "bg" to "bulgaria", "hr" to "croatia",
        "cy" to "cyprus", "cz" to "czechia", "dk" to "denmark", "ee" to "estonia", "fi" to "finland", "fr" to "france",
        "de" to "germany", "gr" to "greece", "hu" to "hungary", "is" to "iceland", "ie" to "ireland", "il" to "israel",
        "it" to "italy", "lv" to "latvia", "lt" to "lithuania", "lu" to "luxembourg", "mt" to "malta", "md" to "moldova",
        "me" to "montenegro", "nl" to "netherlands", "mk" to "republic-of-north-macedonia", "no" to "norway", "pl" to "poland",
        "pt" to "portugal", "ro" to "romania", "rs" to "serbia", "sk" to "slovakia", "si" to "slovenia", "es" to "spain",
        "se" to "sweden", "ch" to "switzerland", "gb" to "united-kingdom", "ua" to "ukraine",
    )

    /** Zone d'un lieu : code pays et noms administratifs (département, région…). */
    data class Region(val country: String, val names: List<String>)

    private val feedLock = Mutex()
    /** Les vigilances changent quelques fois par jour : 1 h 30 de cache (le flux France pèse ~180 Ko, non compressé). */
    private const val FEED_TTL = 90 * 60_000L
    /** Même en forçant (glisser pour actualiser), pas plus d'un téléchargement toutes les 5 min. */
    private const val FEED_MIN = 5 * 60_000L
    /** Certains pays publient des flux énormes (Allemagne ~10 Mo) : trop lourd pour un téléphone, on s'abstient. */
    private const val FEED_MAX_BYTES = 3_000_000L
    private val tooBig = ConcurrentHashMap<String, Boolean>()

    /** Zone d'un lieu, mise en cache dans les réglages (null si OpenStreetMap ne répond pas). */
    suspend fun region(store: Store, lat: Double, lon: Double): Region? {
        // Cellules d'environ 5 km (0,05°) : assez fin pour les limites de départements
        val key = "%.2f,%.2f".format(Locale.ROOT, Math.round(lat * 20) / 20.0, Math.round(lon * 20) / 20.0)
        store.region(key)?.let { return it }
        val url = "https://nominatim.openstreetmap.org/reverse".toHttpUrl().newBuilder()
            .addQueryParameter("format", "jsonv2")
            .addQueryParameter("lat", "%.4f".format(Locale.ROOT, lat))
            .addQueryParameter("lon", "%.4f".format(Locale.ROOT, lon))
            .addQueryParameter("zoom", "10")
            .addQueryParameter("addressdetails", "1")
            // Noms dans la langue du pays (« Sicilia », pas « Sicile ») : ceux qu'emploient les services météo
            .build()
        val a = runCatching { JSONObject(Locator.nominatim(url.toString())).optJSONObject("address") }.getOrNull() ?: return null
        val country = a.optString("country_code").lowercase()
        if (country.isBlank()) return null
        val names = listOf("county", "state_district", "state", "region", "province", "city", "town", "municipality")
            .map { a.optString(it) }.filter { it.isNotBlank() }.distinct()
        return Region(country, names).also { store.setRegion(key, it) }
    }

    fun supported(country: String) = country in FEEDS && tooBig[FEEDS[country]] != true

    /**
     * Vigilances jaunes, orange et rouges en cours ou à venir pour cette zone, une par type de phénomène
     * (le niveau le plus fort). Liste vide = aucune ; exception si le flux est inaccessible.
     */
    suspend fun forRegion(region: Region, cacheDir: java.io.File, force: Boolean = false): List<Vigilance>? {
        val feed = FEEDS[region.country] ?: return null
        if (tooBig[feed] == true) return null
        val raw = feedLock.withLock {
            withContext(Dispatchers.IO) {
                val file = java.io.File(java.io.File(cacheDir, "vigilances").apply { mkdirs() }, "$feed.json")
                val age = if (file.exists()) System.currentTimeMillis() - file.lastModified() else Long.MAX_VALUE
                if (age < (if (force) FEED_MIN else FEED_TTL)) return@withContext file.readText()
                val url = "https://feeds.meteoalarm.org/api/v1/warnings/feeds-$feed"
                // Taille annoncée d'abord (requête HEAD, quelques octets)
                val size = runCatching {
                    Http.client.newCall(okhttp3.Request.Builder().url(url).head().header("User-Agent", Http.userAgent).build()).execute()
                        .use { it.header("Content-Length")?.toLongOrNull() }
                }.getOrNull()
                if (size != null && size > FEED_MAX_BYTES) { tooBig[feed] = true; return@withContext null }
                val text = Http.get(url)
                runCatching {
                    val tmp = java.io.File(file.parentFile, "$feed.tmp")
                    tmp.writeText(text)
                    if (!tmp.renameTo(file)) { file.delete(); tmp.renameTo(file) }
                }
                text
            }
        } ?: return null
        return withContext(Dispatchers.Default) { parse(raw, region) }
    }

    fun normalize(s: String): String {
        val n = Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").lowercase(Locale.ROOT)
            .replace(Regex("[-'’.,/()]"), " ").replace(Regex("\\s+"), " ").trim()
        val prefixes = listOf("departement de ", "departement du ", "departement des ", "departement ", "landkreis ", "kreis ",
            "stadt ", "province of ", "provincia di ", "provincia de ", "provincia ", "county ", "comunidad de ", "region de ")
        return prefixes.firstOrNull { n.startsWith(it) }?.let { n.removePrefix(it) } ?: n
    }

    fun parse(raw: String, region: Region, now: OffsetDateTime = OffsetDateTime.now()): List<Vigilance> {
        val wanted = region.names.map(::normalize).filter { it.length >= 3 }.toSet()
        if (wanted.isEmpty()) return emptyList()
        val lang = Locale.getDefault().language
        val found = mutableListOf<Vigilance>()
        val warnings = JSONObject(raw).optJSONArray("warnings") ?: return emptyList()
        for (i in 0 until warnings.length()) {
            val alert = warnings.optJSONObject(i)?.optJSONObject("alert") ?: continue
            if (alert.optString("msgType").equals("Cancel", ignoreCase = true)) continue
            val infos = alert.optJSONArray("info") ?: continue
            val list = (0 until infos.length()).mapNotNull { infos.optJSONObject(it) }
            val info = list.firstOrNull { it.optString("language").startsWith(lang) }
                ?: list.firstOrNull { it.optString("language").startsWith("en") } ?: list.firstOrNull() ?: continue
            val areas = info.optJSONArray("area") ?: continue
            val area = (0 until areas.length()).mapNotNull { areas.optJSONObject(it)?.optString("areaDesc") }
                .firstOrNull { normalize(it) in wanted } ?: continue
            val params = info.optJSONArray("parameter") ?: JSONArray()
            fun param(name: String) = (0 until params.length()).mapNotNull { params.optJSONObject(it) }
                .firstOrNull { it.optString("valueName") == name }?.optString("value")
            val level = param("awareness_level")?.substringBefore(";")?.trim()?.toIntOrNull() ?: continue
            if (level < 2) continue
            val type = param("awareness_type")?.substringAfter(";", "")?.trim()?.lowercase(Locale.ROOT).orEmpty()
            val expires = runCatching { OffsetDateTime.parse(info.optString("expires")) }.getOrNull() ?: continue
            if (!expires.isAfter(now)) continue
            val onset = runCatching { OffsetDateTime.parse(info.optString("onset")) }.getOrNull()
                ?: runCatching { OffsetDateTime.parse(info.optString("effective")) }.getOrNull()
            val title = info.optString("headline").ifBlank { info.optString("event") }
            found += Vigilance(
                key = "vig-$type-$level-${(onset ?: expires).toLocalDate()}",
                level = level, type = type, title = title,
                description = info.optString("description"), instruction = info.optString("instruction"),
                onset = onset, expires = expires, sender = info.optString("senderName"), area = area,
            )
        }
        // Un même phénomène peut apparaître plusieurs fois (mises à jour) : on garde le plus fort, sur toute sa durée
        return found.groupBy { it.type }.values.map { same ->
            val top = same.maxWith(compareBy<Vigilance> { it.level }.thenBy { it.expires })
            top.copy(onset = same.filter { it.level == top.level }.mapNotNull { it.onset }.minOrNull() ?: top.onset,
                expires = same.filter { it.level == top.level }.maxOf { it.expires })
        }.sortedWith(compareByDescending<Vigilance> { it.level }.thenBy { it.onset })
    }
}
