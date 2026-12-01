package app.nuage.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap

/** Météo d'un lieu à l'écran : dernières prévisions connues, chargement, erreur. */
data class PlaceWeather(
    val forecast: Forecast? = null,
    val loading: Boolean = false,
    val error: String? = null,
)

/**
 * Prévisions de chaque lieu : affichées tout de suite depuis le cache, puis rafraîchies
 * (au plus une requête à la fois par lieu, et pas plus d'une fois par quart d'heure sauf demande).
 */
class WeatherRepo(private val context: Context, private val store: Store) {

    private val _states = MutableStateFlow<Map<String, PlaceWeather>>(emptyMap())
    val states: StateFlow<Map<String, PlaceWeather>> = _states.asStateFlow()

    private val locks = ConcurrentHashMap<String, Mutex>()
    private val locateLock = Mutex()

    private val _locating = MutableStateFlow(false)
    val locating: StateFlow<Boolean> = _locating.asStateFlow()

    private fun set(id: String, f: (PlaceWeather) -> PlaceWeather) =
        _states.update { it + (id to f(it[id] ?: PlaceWeather())) }

    /** Prévisions en cache (affichage immédiat, même hors ligne). */
    fun loadCached(place: Place): Forecast? {
        _states.value[place.id]?.forecast?.let { return it }
        val (raw, at) = store.cached(place.id) ?: return null
        val f = OpenMeteo.parse(raw, at) ?: return null
        set(place.id) { it.copy(forecast = f) }
        return f
    }

    /** Rafraîchit un lieu ; [force] ignore le délai d'un quart d'heure. Renvoie les prévisions connues. */
    suspend fun refresh(place: Place, force: Boolean = false): Forecast? {
        val lock = locks.getOrPut(place.id) { Mutex() }
        // Déjà en cours pour ce lieu : on attend le résultat plutôt que de refaire la requête
        return lock.withLock {
            val known = loadCached(place)
            if (!force && known != null && System.currentTimeMillis() - known.fetchedAt < FRESH_MS) return@withLock known
            set(place.id) { it.copy(loading = true, error = null) }
            try {
                val raw = OpenMeteo.fetchRaw(place.lat, place.lon)
                val now = System.currentTimeMillis()
                val f = OpenMeteo.parse(raw, now) ?: error("Réponse illisible")
                store.cache(place.id, raw)
                set(place.id) { PlaceWeather(forecast = f) }
                f
            } catch (t: Throwable) {
                if (t is kotlinx.coroutines.CancellationException) throw t
                set(place.id) { it.copy(loading = false, error = describe(t)) }
                known
            }
        }
    }

    /**
     * « Ma position » : nouvelle position, nom du lieu, puis prévisions. Si l'on n'a presque
     * pas bougé (moins de 2 km), on garde le même nom sans interroger OpenStreetMap.
     */
    suspend fun locate(force: Boolean = false): Place? = locateLock.withLock {
        _locating.value = true
        try {
            val loc = Locator.currentLocation(context) ?: return@withLock store.current.value
            val previous = store.current.value
            val moved = previous == null || distanceKm(previous.lat, previous.lon, loc.latitude, loc.longitude) > 2.0
            val place = if (!moved && previous != null) previous.copy(lat = loc.latitude, lon = loc.longitude) else {
                val (name, detail) = Locator.placeName(loc.latitude, loc.longitude)
                    ?: ("%.2f, %.2f".format(loc.latitude, loc.longitude) to "")
                Place(Place.CURRENT_ID, name, detail, loc.latitude, loc.longitude, isCurrent = true)
            }
            store.setCurrent(place)
            refresh(place, force = force || moved)
            place
        } finally {
            _locating.value = false
        }
    }

    private fun describe(t: Throwable): String = when (t) {
        is java.net.UnknownHostException, is java.net.ConnectException, is java.net.SocketTimeoutException -> "Pas de connexion Internet"
        else -> t.message ?: "Erreur"
    }

    companion object {
        /** Prévisions de moins d'un quart d'heure : pas besoin de redemander. */
        const val FRESH_MS = 15L * 60 * 1000

        fun distanceKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
            val r = 6371.0
            val dLat = Math.toRadians(lat2 - lat1)
            val dLon = Math.toRadians(lon2 - lon1)
            val a = Math.sin(dLat / 2).let { it * it } +
                Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) * Math.sin(dLon / 2).let { it * it }
            return 2 * r * Math.asin(Math.sqrt(a))
        }
    }
}
