package app.nuage.data

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Réglages et lieux enregistrés, uniquement sur le téléphone. */
class Store(context: Context) {

    private val sp = context.getSharedPreferences("nuage", Context.MODE_PRIVATE)
    private val cacheDir = File(context.filesDir, "forecasts").apply { mkdirs() }

    // ---------------------------------------------------------------- Lieux

    private val _places = MutableStateFlow(readPlaces())
    /** Villes enregistrées, dans l'ordre choisi (sans « Ma position »). */
    val places: StateFlow<List<Place>> = _places.asStateFlow()

    fun addPlace(p: Place) {
        if (_places.value.any { it.id == p.id || (near(it, p)) }) return
        savePlaces(_places.value + p.copy(isCurrent = false))
    }

    fun removePlace(id: String) {
        savePlaces(_places.value.filterNot { it.id == id })
        File(cacheDir, safe(id) + ".json").delete()
    }

    fun movePlace(id: String, delta: Int) {
        val list = _places.value.toMutableList()
        val i = list.indexOfFirst { it.id == id }
        val j = i + delta
        if (i < 0 || j !in list.indices) return
        list.add(j, list.removeAt(i))
        savePlaces(list)
    }

    private fun near(a: Place, b: Place) = kotlin.math.abs(a.lat - b.lat) < 0.01 && kotlin.math.abs(a.lon - b.lon) < 0.01

    private fun savePlaces(list: List<Place>) {
        sp.edit { putString(KEY_PLACES, JSONArray().apply { list.forEach { put(encode(it)) } }.toString()) }
        _places.value = list
    }

    private fun readPlaces(): List<Place> = runCatching {
        val a = JSONArray(sp.getString(KEY_PLACES, "[]"))
        (0 until a.length()).mapNotNull { a.optJSONObject(it)?.let(::decode) }
    }.getOrDefault(emptyList())

    // ---------------------------------------------------------------- Ma position

    private val _current = MutableStateFlow(sp.getString(KEY_CURRENT, null)?.let { runCatching { decode(JSONObject(it)) }.getOrNull() })
    /** Dernière position connue (« Ma position »), null si jamais obtenue. */
    val current: StateFlow<Place?> = _current.asStateFlow()

    fun setCurrent(p: Place) {
        val c = p.copy(id = Place.CURRENT_ID, isCurrent = true)
        sp.edit { putString(KEY_CURRENT, encode(c).toString()) }
        _current.value = c
    }

    // ---------------------------------------------------------------- Réglages

    private val _useLocation = MutableStateFlow(sp.getBoolean(KEY_USE_LOCATION, true))
    /** Afficher la météo de l'endroit où l'on se trouve. */
    val useLocation: StateFlow<Boolean> = _useLocation.asStateFlow()
    fun setUseLocation(on: Boolean) { sp.edit { putBoolean(KEY_USE_LOCATION, on) }; _useLocation.value = on }

    private val _backgroundLocation = MutableStateFlow(sp.getBoolean(KEY_BG_LOCATION, false))
    /** Mettre la position à jour aussi en arrière-plan (widget, alertes en déplacement). */
    val backgroundLocation: StateFlow<Boolean> = _backgroundLocation.asStateFlow()
    fun setBackgroundLocation(on: Boolean) { sp.edit { putBoolean(KEY_BG_LOCATION, on) }; _backgroundLocation.value = on }

    private val _interval = MutableStateFlow(sp.getInt(KEY_INTERVAL, 15).let { if (it in setOf(15, 30, 60)) it else 15 })
    /** Fréquence de la mise à jour de fond, en minutes (15 au minimum, imposé par Android). */
    val refreshInterval: StateFlow<Int> = _interval.asStateFlow()
    fun setRefreshInterval(min: Int) { sp.edit { putInt(KEY_INTERVAL, min) }; _interval.value = min }

    private val _alerts = MutableStateFlow(sp.getBoolean(KEY_ALERTS, true))
    /** Notifications d'alerte (orage, forte pluie, vent, neige, gel, canicule). */
    val alerts: StateFlow<Boolean> = _alerts.asStateFlow()
    fun setAlerts(on: Boolean) { sp.edit { putBoolean(KEY_ALERTS, on) }; _alerts.value = on }

    private val _rainSoon = MutableStateFlow(sp.getBoolean(KEY_RAIN_SOON, true))
    /** Notification « pluie dans l'heure ». */
    val rainSoon: StateFlow<Boolean> = _rainSoon.asStateFlow()
    fun setRainSoon(on: Boolean) { sp.edit { putBoolean(KEY_RAIN_SOON, on) }; _rainSoon.value = on }

    private val _autoUpdate = MutableStateFlow(sp.getBoolean(KEY_AUTO_UPDATE, true))
    val autoCheckUpdates: StateFlow<Boolean> = _autoUpdate.asStateFlow()
    fun setAutoCheckUpdates(on: Boolean) { sp.edit { putBoolean(KEY_AUTO_UPDATE, on) }; _autoUpdate.value = on }

    /** Alertes déjà notifiées (pour ne pas répéter la même). */
    fun notifiedAlerts(): Set<String> = sp.getStringSet(KEY_NOTIFIED, emptySet()).orEmpty()
    fun setNotifiedAlerts(keys: Set<String>) = sp.edit { putStringSet(KEY_NOTIFIED, keys) }

    var askedPermissions: Boolean
        get() = sp.getBoolean(KEY_ASKED, false)
        set(v) = sp.edit { putBoolean(KEY_ASKED, v) }

    // ---------------------------------------------------------------- Cache des prévisions

    /** Dernières prévisions d'un lieu (JSON brut d'Open-Meteo et date), pour un affichage immédiat. */
    fun cached(placeId: String): Pair<String, Long>? = runCatching {
        val f = File(cacheDir, safe(placeId) + ".json")
        if (!f.exists()) null else f.readText() to f.lastModified()
    }.getOrNull()

    fun cache(placeId: String, raw: String) = runCatching {
        val tmp = File(cacheDir, safe(placeId) + ".tmp")
        tmp.writeText(raw)
        val f = File(cacheDir, safe(placeId) + ".json")
        if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
    }

    private fun safe(id: String) = id.replace(Regex("[^A-Za-z0-9_-]"), "_")

    private fun encode(p: Place) = JSONObject().put("id", p.id).put("name", p.name).put("detail", p.detail)
        .put("lat", p.lat).put("lon", p.lon).put("current", p.isCurrent)

    private fun decode(o: JSONObject) = Place(o.getString("id"), o.optString("name"), o.optString("detail"),
        o.getDouble("lat"), o.getDouble("lon"), o.optBoolean("current"))

    private companion object {
        const val KEY_PLACES = "places"
        const val KEY_CURRENT = "current_place"
        const val KEY_USE_LOCATION = "use_location"
        const val KEY_BG_LOCATION = "background_location"
        const val KEY_ALERTS = "alerts"
        const val KEY_INTERVAL = "refresh_interval"
        const val KEY_RAIN_SOON = "rain_soon"
        const val KEY_AUTO_UPDATE = "auto_update"
        const val KEY_NOTIFIED = "notified_alerts"
        const val KEY_ASKED = "asked_permissions"
    }
}
