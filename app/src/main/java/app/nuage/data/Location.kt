package app.nuage.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.os.CancellationSignal
import app.nuage.net.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlin.coroutines.resume
import kotlin.math.roundToInt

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

    private val executor = Executors.newSingleThreadExecutor()

    /**
     * Position actuelle : un relevé frais (30 s au plus), sinon la dernière connue.
     * Une position approximative suffit pour la météo (et consomme moins).
     */
    @SuppressLint("MissingPermission")
    suspend fun currentLocation(context: Context, timeoutMs: Long = 30_000): Location? {
        if (!hasPermission(context)) return null
        val lm = context.getSystemService(LocationManager::class.java) ?: return null
        val providers = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER, LocationManager.PASSIVE_PROVIDER)
            .filter { runCatching { lm.isProviderEnabled(it) }.getOrDefault(false) }
        val lastKnown = providers.mapNotNull { runCatching { lm.getLastKnownLocation(it) }.getOrNull() }.maxByOrNull { it.time }
        // Dernière position de moins de 10 min : on s'en contente (pas de GPS à réveiller)
        if (lastKnown != null && System.currentTimeMillis() - lastKnown.time < 10 * 60_000) return lastKnown
        val fresh = withTimeoutOrNull(timeoutMs) {
            // Le réseau répond vite s'il existe ; le GPS sinon
            for (p in providers.filter { it != LocationManager.PASSIVE_PROVIDER }) {
                val l = withTimeoutOrNull(if (p == LocationManager.NETWORK_PROVIDER) 8_000 else timeoutMs) { single(lm, p) }
                if (l != null) return@withTimeoutOrNull l
            }
            null
        }
        return fresh ?: lastKnown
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

    // ---------------------------------------------------------------- Nom du lieu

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
            val o = JSONObject(Http.get(url.toString()))
            val a = o.optJSONObject("address") ?: JSONObject()
            val city = listOf("city", "town", "village", "municipality", "hamlet").map { a.optString(it) }.firstOrNull { it.isNotBlank() }
            val name = listOf(a.optString("suburb").takeIf { it.isNotBlank() && city != null && it.contains(city) }, city, o.optString("name"))
                .firstOrNull { !it.isNullOrBlank() } ?: return@runCatching null
            name to listOf(a.optString("state"), a.optString("country")).filter { it.isNotBlank() }.joinToString(", ")
        }.getOrNull()
        result?.also { names[key] = it }
    }
}
