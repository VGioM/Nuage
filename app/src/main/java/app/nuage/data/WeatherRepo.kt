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

    private val _locationProblem = MutableStateFlow<LocationProblem?>(null)
    /** Pourquoi « Ma position » n'a pas pu être obtenue (null = tout va bien). */
    val locationProblem: StateFlow<LocationProblem?> = _locationProblem.asStateFlow()

    /**
     * « Ma position » en deux temps, pour ne pas faire attendre :
     * 1. la dernière position connue du téléphone (même ancienne) : météo affichée tout de suite ;
     * 2. une nouvelle position (GPS, parfois plus d'une minute sur GrapheneOS sans position réseau),
     *    qui ne relance les prévisions que si l'on a bougé de plus de 2 km.
     */
    suspend fun locate(force: Boolean = false): Place? = locateLock.withLock {
        _locating.value = true
        try {
            if (!Locator.hasPermission(context)) { _locationProblem.value = LocationProblem.NO_PERMISSION; return@withLock store.current.value }
            if (!Locator.isEnabled(context)) { _locationProblem.value = LocationProblem.DISABLED; return@withLock store.current.value }
            _locationProblem.value = null
            // 1. Tout de suite : dernière position connue (si on n'a encore rien, ou si elle est plus récente)
            Locator.lastKnown(context)?.let { last ->
                val previous = store.current.value
                if (previous == null || distanceKm(previous.lat, previous.lon, last.latitude, last.longitude) > 2.0) {
                    usePosition(last.latitude, last.longitude, force)
                }
            }
            if (store.current.value != null) refresh(store.current.value!!, force)
            // 2. Puis une position fraîche
            val fresh = Locator.freshLocation(context)
            if (fresh != null) {
                usePosition(fresh.latitude, fresh.longitude, force)
            } else if (store.current.value == null) {
                _locationProblem.value = if (Locator.isEnabled(context)) LocationProblem.NOT_FOUND else LocationProblem.DISABLED
            }
            store.current.value
        } finally {
            _locating.value = false
        }
    }

    /** Nouvelle position : même nom si l'on a peu bougé (pas de requête OpenStreetMap), prévisions à jour. */
    private suspend fun usePosition(lat: Double, lon: Double, force: Boolean) {
        val previous = store.current.value
        val moved = previous == null || distanceKm(previous.lat, previous.lon, lat, lon) > 2.0
        val place = if (!moved && previous != null) previous.copy(lat = lat, lon = lon) else {
            val (name, detail) = Locator.placeName(lat, lon) ?: ("%.2f, %.2f".format(lat, lon) to "")
            Place(Place.CURRENT_ID, name, detail, lat, lon, isCurrent = true)
        }
        store.setCurrent(place)
        refresh(place, force = force || moved)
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
