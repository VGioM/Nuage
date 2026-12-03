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
        File(cacheDir, safe("air_$id") + ".json").delete()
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

    private val _locationName = MutableStateFlow(sp.getInt(KEY_LOCATION_NAME, 0).coerceIn(0, 2))
    /** Nom de la ville de « Ma position » : 0 = affiché, 1 = remplacé par « Ma position », 2 = masqué sur le widget. */
    val locationName: StateFlow<Int> = _locationName.asStateFlow()
    fun setLocationName(mode: Int) { sp.edit { putInt(KEY_LOCATION_NAME, mode) }; _locationName.value = mode }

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

    private val _vigilanceAlerts = MutableStateFlow(sp.getBoolean(KEY_VIGILANCE, true))
    /** Notification des vigilances officielles orange et rouges. */
    val vigilanceAlerts: StateFlow<Boolean> = _vigilanceAlerts.asStateFlow()
    fun setVigilanceAlerts(on: Boolean) { sp.edit { putBoolean(KEY_VIGILANCE, on) }; _vigilanceAlerts.value = on }

    private val _morning = MutableStateFlow(sp.getBoolean(KEY_MORNING, false))
    /** Résumé de la journée chaque matin. */
    val morning: StateFlow<Boolean> = _morning.asStateFlow()
    fun setMorning(on: Boolean) { sp.edit { putBoolean(KEY_MORNING, on) }; _morning.value = on }

    private val _morningTime = MutableStateFlow(sp.getInt(KEY_MORNING_TIME, 7 * 60).coerceIn(0, 24 * 60 - 1))
    /** Heure du résumé du matin, en minutes depuis minuit. */
    val morningTime: StateFlow<Int> = _morningTime.asStateFlow()
    fun setMorningTime(minutes: Int) { sp.edit { putInt(KEY_MORNING_TIME, minutes) }; _morningTime.value = minutes }

    // ---------------------------------------------------------------- Unités

    private fun loadUnits() {
        fun <T : Enum<T>> read(key: String, values: Array<T>, def: T) = values.firstOrNull { it.name == sp.getString(key, null) } ?: def
        Units.settings = Units.Settings(
            temp = read(KEY_U_TEMP, Units.Temp.entries.toTypedArray(), Units.Temp.C),
            wind = read(KEY_U_WIND, Units.Wind.entries.toTypedArray(), Units.Wind.KMH),
            precip = read(KEY_U_PRECIP, Units.Precip.entries.toTypedArray(), Units.Precip.MM),
            pressure = read(KEY_U_PRESSURE, Units.Pressure.entries.toTypedArray(), Units.Pressure.HPA),
            distance = read(KEY_U_DISTANCE, Units.Distance.entries.toTypedArray(), Units.Distance.KM),
        )
    }

    fun setUnits(u: Units.Settings) {
        sp.edit {
            putString(KEY_U_TEMP, u.temp.name); putString(KEY_U_WIND, u.wind.name); putString(KEY_U_PRECIP, u.precip.name)
            putString(KEY_U_PRESSURE, u.pressure.name); putString(KEY_U_DISTANCE, u.distance.name)
        }
        Units.settings = u
    }

    // ---------------------------------------------------------------- Widgets

    /** Lieu choisi pour un widget : id d'une ville, [Place.CURRENT_ID], ou null = automatique. */
    fun widgetPlace(widgetId: Int): String? = sp.getString("$KEY_WIDGET$widgetId", null)
    fun setWidgetPlace(widgetId: Int, placeId: String?) = sp.edit {
        if (placeId == null) remove("$KEY_WIDGET$widgetId") else putString("$KEY_WIDGET$widgetId", placeId)
    }

    // ---------------------------------------------------------------- Fond d'écran

    /** Ce que montre le fond d'écran animé de Nuage. */
    enum class WallpaperMode { WEATHER, EARTH, MOON }

    private val _wallpaperMode = MutableStateFlow(
        runCatching { WallpaperMode.valueOf(sp.getString(KEY_WALLPAPER, null) ?: "") }.getOrDefault(WallpaperMode.WEATHER))
    val wallpaperMode: StateFlow<WallpaperMode> = _wallpaperMode.asStateFlow()
    fun setWallpaperMode(m: WallpaperMode) { sp.edit { putString(KEY_WALLPAPER, m.name) }; _wallpaperMode.value = m }

    /**
     * Animation du ciel météo : en continu ; quelques secondes à chaque apparition puis figée
     * (comme sur iPhone, le plus joli pour presque rien) ; ou image fixe redessinée chaque minute.
     */
    enum class WallpaperMotion { ALWAYS, BRIEF, STILL }

    private val _wallpaperMotion = MutableStateFlow(
        runCatching { WallpaperMotion.valueOf(sp.getString(KEY_WALLPAPER_MOTION, null) ?: "") }.getOrElse {
            // 1.1.0 : simple interrupteur « Ciel animé » (désactivé = fixe)
            if (sp.getBoolean(KEY_WALLPAPER_ANIM, true)) WallpaperMotion.BRIEF else WallpaperMotion.STILL
        })
    val wallpaperMotion: StateFlow<WallpaperMotion> = _wallpaperMotion.asStateFlow()
    fun setWallpaperMotion(m: WallpaperMotion) { sp.edit { putString(KEY_WALLPAPER_MOTION, m.name) }; _wallpaperMotion.value = m }

    // ---------------------------------------------------------------- Zones (vigilances)

    fun region(key: String): Vigilances.Region? = sp.getString(KEY_REGION + key, null)?.let { s ->
        runCatching {
            val o = JSONObject(s)
            val a = o.getJSONArray("names")
            Vigilances.Region(o.getString("country"), (0 until a.length()).map { a.getString(it) })
        }.getOrNull()
    }

    fun setRegion(key: String, r: Vigilances.Region) {
        // En voyage, une zone par ~5 km : on borne le cache (il se reconstitue tout seul)
        val old = sp.all.keys.filter { it.startsWith(KEY_REGION) }
        sp.edit {
            if (old.size >= 300) old.forEach { remove(it) }
            putString(KEY_REGION + key, JSONObject().put("country", r.country).put("names", JSONArray(r.names)).toString())
        }
    }

    /** Alertes déjà notifiées (pour ne pas répéter la même). */
    fun notifiedAlerts(): Set<String> = sp.getStringSet(KEY_NOTIFIED, emptySet()).orEmpty()
    fun setNotifiedAlerts(keys: Set<String>) = sp.edit { putStringSet(KEY_NOTIFIED, keys) }

    var askedPermissions: Boolean
        get() = sp.getBoolean(KEY_ASKED, false)
        set(v) = sp.edit { putBoolean(KEY_ASKED, v) }

    init { loadUnits() }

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
        const val KEY_LOCATION_NAME = "location_name_mode"
        const val KEY_ALERTS = "alerts"
        const val KEY_INTERVAL = "refresh_interval"
        const val KEY_RAIN_SOON = "rain_soon"
        const val KEY_AUTO_UPDATE = "auto_update"
        const val KEY_NOTIFIED = "notified_alerts"
        const val KEY_ASKED = "asked_permissions"
        const val KEY_VIGILANCE = "vigilance_alerts"
        const val KEY_MORNING = "morning"
        const val KEY_MORNING_TIME = "morning_time"
        const val KEY_U_TEMP = "unit_temp"
        const val KEY_U_WIND = "unit_wind"
        const val KEY_U_PRECIP = "unit_precip"
        const val KEY_U_PRESSURE = "unit_pressure"
        const val KEY_U_DISTANCE = "unit_distance"
        const val KEY_WIDGET = "widget_place_"
        const val KEY_REGION = "region_"
        const val KEY_WALLPAPER = "wallpaper_mode"
        const val KEY_WALLPAPER_ANIM = "wallpaper_animated"
        const val KEY_WALLPAPER_MOTION = "wallpaper_motion"
    }
}
