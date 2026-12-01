package app.nuage.work

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.nuage.MainActivity
import app.nuage.NuageApp
import app.nuage.R
import app.nuage.data.Alerts
import app.nuage.data.Forecast
import app.nuage.data.Locator
import app.nuage.data.Place
import app.nuage.widget.NuageWidget
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

/**
 * Tâche de fond, toutes les 30 min environ (quand Android le permet, avec Internet) :
 * position si l'option est active, prévisions du lieu principal, widget et alertes.
 * Rien d'autre ne tourne en permanence.
 */
class RefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as NuageApp
        val store = app.store
        // Position en arrière-plan : seulement si l'utilisateur l'a choisi et autorisé
        val current = if (store.useLocation.value && store.backgroundLocation.value && Locator.hasBackgroundPermission(applicationContext)) {
            runCatching { app.repo.locate() }.getOrNull()
        } else null
        val place = Background.primaryPlace(app) ?: return Result.success()
        val forecast = (if (current != null && current.id == place.id) app.repo.states.value[place.id]?.forecast else null)
            ?: app.repo.refresh(place)
        if (forecast != null) {
            NuageWidget.updateAll(applicationContext, place, forecast)
            Background.notifyAlerts(applicationContext, place, forecast)
        }
        return Result.success()
    }
}

object Background {

    private const val PERIODIC = "nuage-refresh"
    private const val NOW = "nuage-refresh-now"
    const val CHANNEL_ALERTS = "alerts"
    const val CHANNEL_RAIN = "rain"

    /** Mise à jour régulière (Android regroupe ces réveils avec ceux des autres applis : peu de batterie). */
    fun schedule(context: Context) {
        val request = PeriodicWorkRequestBuilder<RefreshWorker>(30, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    /** Mise à jour tout de suite (ajout du widget, changement de lieu). */
    fun refreshNow(context: Context) {
        val request = OneTimeWorkRequestBuilder<RefreshWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(NOW, ExistingWorkPolicy.REPLACE, request)
    }

    /** Lieu du widget et des alertes : « Ma position » si elle est utilisée, sinon la première ville. */
    fun primaryPlace(app: NuageApp): Place? =
        (if (app.store.useLocation.value) app.store.current.value else null) ?: app.store.places.value.firstOrNull()
            ?: app.store.current.value

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel(CHANNEL_ALERTS, context.getString(R.string.channel_alerts), NotificationManager.IMPORTANCE_DEFAULT))
        nm.createNotificationChannel(NotificationChannel(CHANNEL_RAIN, context.getString(R.string.channel_rain), NotificationManager.IMPORTANCE_DEFAULT))
    }

    /** Notifie les nouvelles alertes (une seule fois chacune) et la pluie dans l'heure. */
    fun notifyAlerts(context: Context, place: Place, f: Forecast) {
        val app = context.applicationContext as NuageApp
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            android.os.Build.VERSION.SDK_INT >= 33) return
        val notified = app.store.notifiedAlerts().toMutableSet()
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val nm = NotificationManagerCompat.from(context)
        if (app.store.alerts.value) {
            Alerts.upcoming(f).filter { "${place.id}|${it.key}" !in notified }.forEach { a ->
                notified += "${place.id}|${a.key}"
                runCatching {
                    nm.notify(("alert" + a.key).hashCode(), NotificationCompat.Builder(context, CHANNEL_ALERTS)
                        .setSmallIcon(R.drawable.ic_stat_cloud)
                        .setContentTitle("${a.emoji} ${a.title} · ${place.name}")
                        .setContentText(a.detail)
                        .setStyle(NotificationCompat.BigTextStyle().bigText(a.detail))
                        .setContentIntent(open).setAutoCancel(true).build())
                }
            }
        }
        if (app.store.rainSoon.value) {
            Alerts.rainSoon(f)?.let { (time, _) ->
                val key = "${place.id}|rain-${time}"
                if (key !in notified) {
                    notified += key
                    val text = context.getString(R.string.rain_soon_text, time.format(DateTimeFormatter.ofPattern("HH:mm")))
                    runCatching {
                        nm.notify(RAIN_ID, NotificationCompat.Builder(context, CHANNEL_RAIN)
                            .setSmallIcon(R.drawable.ic_stat_cloud)
                            .setContentTitle("☔ ${context.getString(R.string.rain_soon_title)} · ${place.name}")
                            .setContentText(text)
                            .setContentIntent(open).setAutoCancel(true)
                            .setTimeoutAfter(90 * 60_000L)
                            .build())
                    }
                }
            }
        }
        // On oublie les alertes de plus de 3 jours (chaque clé contient sa date « AAAA-MM-JJ »)
        val limit = java.time.LocalDate.now().minusDays(3).toString()
        app.store.setNotifiedAlerts(notified.filterTo(HashSet()) { key ->
            Regex("""\d{4}-\d{2}-\d{2}""").find(key)?.value?.let { it >= limit } ?: false
        })
    }

    private const val RAIN_ID = 4242
}
