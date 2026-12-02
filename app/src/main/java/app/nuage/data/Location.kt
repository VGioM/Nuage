package app.nuage.data

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.os.CancellationSignal
import app.nuage.net.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlin.coroutines.resume
import kotlin.math.roundToInt

/** Pourquoi la position n'a pas pu être obtenue. */
enum class LocationProblem { NO_PERMISSION, DISABLED, NOT_FOUND }

/**
 * Position du téléphone avec les services d'Android seuls (GPS, réseau s'il existe) :
 * rien ne passe par Google, ce qui marche sur GrapheneOS. Le nom du lieu vient
 * d'OpenStreetMap (Nominatim), le service de Google n'étant pas disponible.
 */
object Locator {

    fun hasPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun hasBackgroundPermission(context: Context): Boolean =
        android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.Q ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED

    /** Localisation du téléphone activée (réglage rapide « Localisation »). */
    fun isEnabled(context: Context): Boolean = runCatching {
        LocationManagerCompat.isLocationEnabled(context.getSystemService(LocationManager::class.java))
    }.getOrDefault(true)

    private val executor = Executors.newSingleThreadExecutor()

    /** Dernière position connue du téléphone (même ancienne), sans réveiller le GPS. */
    @SuppressLint("MissingPermission")
    fun lastKnown(context: Context): Location? {
        if (!hasPermission(context)) return null
        val lm = context.getSystemService(LocationManager::class.java) ?: return null
        return listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER, LocationManager.PASSIVE_PROVIDER)
            .mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }
            .maxByOrNull { it.time }
    }

    /**
     * Nouvelle position : le réseau s'il existe (rapide), sinon le GPS. Sur GrapheneOS il n'y a
     * souvent que le GPS : à l'intérieur, il peut mettre plus d'une minute (ou ne rien trouver).
     */
    @SuppressLint("MissingPermission")
    suspend fun freshLocation(context: Context, gpsTimeoutMs: Long = 90_000): Location? {
        if (!hasPermission(context) || !isEnabled(context)) return null
        val lm = context.getSystemService(LocationManager::class.java) ?: return null
        val providers = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER)
            .filter { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) }
        for (p in providers) {
            val timeout = if (p == LocationManager.NETWORK_PROVIDER) 10_000L else gpsTimeoutMs
            val l = withTimeoutOrNull(timeout) { single(lm, p) }
            if (l != null) return l
        }
        return null
    }

    @SuppressLint("MissingPermission")
    private suspend fun single(lm: LocationManager, provider: String): Location? = suspendCancellableCoroutine { cont ->
        val signal = CancellationSignal()
        cont.invokeOnCancellation { signal.cancel() }
        runCatching {
            LocationManagerCompat.getCurrentLocation(lm, provider, signal, executor) { loc ->
                if (cont.isActive) cont.resume(loc)
            }
        }.onFailure { if (cont.isActive) cont.resume(null) }
    }

    // ---------------------------------------------------------------- Suivi en déplacement

    /**
     * En déplacement (option) : Android prévient Nuage quand le téléphone a bougé d'au moins
     * [minDistanceM], en réutilisant les positions déjà calculées pour d'autres applis (fournisseur
     * « passif ») : aucun GPS réveillé exprès, presque aucune batterie.
     */
    @SuppressLint("MissingPermission")
    fun startPassiveTracking(context: Context, minDistanceM: Float = 1500f) {
        if (!hasPermission(context) || !hasBackgroundPermission(context)) return
        val lm = context.getSystemService(LocationManager::class.java) ?: return
        runCatching { lm.requestLocationUpdates(LocationManager.PASSIVE_PROVIDER, 2 * 60_000L, minDistanceM, passiveIntent(context)) }
    }

    fun stopPassiveTracking(context: Context) {
        val lm = context.getSystemService(LocationManager::class.java) ?: return
        runCatching { lm.removeUpdates(passiveIntent(context)) }
    }

    private fun passiveIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context, 7, Intent(context, app.nuage.work.MovedReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
    )

    // ---------------------------------------------------------------- Nom du lieu

    private val nominatimLock = kotlinx.coroutines.sync.Mutex()
    private var lastNominatim = 0L

    /** Requête OpenStreetMap (Nominatim) : jamais plus d'une par seconde, comme le demande le service. */
    suspend fun nominatim(url: String): String = nominatimLock.withLock {
        val wait = lastNominatim + 1100 - System.currentTimeMillis()
        if (wait > 0) kotlinx.coroutines.delay(wait)
        try { Http.get(url) } finally { lastNominatim = System.currentTimeMillis() }
    }

    /** Cache par position arrondie (~1 km) : on n'interroge OpenStreetMap qu'en changeant vraiment d'endroit. */
    private val names = ConcurrentHashMap<String, Pair<String, String>>()

    /** (nom court, détail) d'une position, ex. (« Lyon 3e », « Auvergne-Rhône-Alpes, France »). */
    suspend fun placeName(lat: Double, lon: Double): Pair<String, String>? = withContext(Dispatchers.IO) {
        val key = "${(lat * 100).roundToInt()},${(lon * 100).roundToInt()}"
        names[key]?.let { return@withContext it }
        val url = "https://nominatim.openstreetmap.org/reverse".toHttpUrl().newBuilder()
            .addQueryParameter("format", "jsonv2")
            .addQueryParameter("lat", "%.4f".format(java.util.Locale.ROOT, lat))
            .addQueryParameter("lon", "%.4f".format(java.util.Locale.ROOT, lon))
            .addQueryParameter("zoom", "12")
            .addQueryParameter("accept-language", java.util.Locale.getDefault().language.ifBlank { "fr" })
            .build()
        val result = runCatching {
            val o = JSONObject(nominatim(url.toString()))
            val a = o.optJSONObject("address") ?: JSONObject()
            val city = listOf("city", "town", "village", "municipality", "hamlet").map { a.optString(it) }.firstOrNull { it.isNotBlank() }
            val name = listOf(a.optString("suburb").takeIf { it.isNotBlank() && city != null && it.contains(city) }, city, o.optString("name"))
                .firstOrNull { !it.isNullOrBlank() } ?: return@runCatching null
            name to listOf(a.optString("state"), a.optString("country")).filter { it.isNotBlank() }.joinToString(", ")
        }.getOrNull()
        result?.also { names[key] = it }
    }
}
