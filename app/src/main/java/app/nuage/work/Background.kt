package app.nuage.work

import app.nuage.ui.Glyph
import app.nuage.ui.glyphBitmap
import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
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
import app.nuage.data.Texts
import app.nuage.data.Units
import app.nuage.data.Vigilance
import app.nuage.data.WeatherCodes
import app.nuage.widget.NuageWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Tâche de fond (toutes les 15, 30 ou 60 min selon le réglage, quand Android le permet, avec Internet) :
 * position si l'option est active, prévisions des lieux affichés par les widgets et du lieu principal,
 * widgets, alertes et vigilances. Rien d'autre ne tourne en permanence.
 */
class RefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as NuageApp
        val store = app.store
        // Position en arrière-plan : seulement si l'utilisateur l'a choisi et autorisé
        if (store.useLocation.value && store.backgroundLocation.value && Locator.hasBackgroundPermission(applicationContext)) {
            runCatching { app.repo.locate() }
        }
        val primary = Background.primaryPlace(app)
        val places = (NuageWidget.places(applicationContext) + listOfNotNull(primary)).distinctBy { it.id }
        places.forEach { runCatching { app.repo.refresh(it) } }
        NuageWidget.updateAll(applicationContext)
        if (primary != null) Background.notifyAlerts(applicationContext, primary)
        return Result.success()
    }
}

object Background {

    private const val PERIODIC = "nuage-refresh"
    private const val NOW = "nuage-refresh-now"
    const val CHANNEL_ALERTS = "alerts"
    const val CHANNEL_RAIN = "rain"
    const val CHANNEL_VIGILANCE = "vigilance"
    const val CHANNEL_MORNING = "morning"

    /**
     * Mise à jour régulière (Android regroupe ces réveils avec ceux des autres applis : peu de batterie).
     * [replace] : appliquer une nouvelle fréquence.
     */
    fun schedule(context: Context, replace: Boolean = false) {
        val minutes = (context.applicationContext as NuageApp).store.refreshInterval.value.toLong()
        val request = PeriodicWorkRequestBuilder<RefreshWorker>(minutes, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(PERIODIC,
            if (replace) ExistingPeriodicWorkPolicy.UPDATE else ExistingPeriodicWorkPolicy.KEEP, request)
    }

    /** Suivi des déplacements (option « position en arrière-plan ») : activé ou coupé selon le réglage. */
    fun applyTracking(context: Context) {
        val store = (context.applicationContext as NuageApp).store
        if (store.useLocation.value && store.backgroundLocation.value && Locator.hasBackgroundPermission(context)) {
            Locator.startPassiveTracking(context)
        } else {
            Locator.stopPassiveTracking(context)
        }
    }

    /** Mise à jour tout de suite (ajout du widget, changement de lieu). */
    fun refreshNow(context: Context) {
        val request = OneTimeWorkRequestBuilder<RefreshWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        // KEEP : une mise à jour déjà en cours n'est jamais annulée (sinon des déplacements répétés
        // la relanceraient sans fin) ; la demande suivante attend simplement la fin de celle-ci
        WorkManager.getInstance(context).enqueueUniqueWork(NOW, ExistingWorkPolicy.KEEP, request)
    }

    /** Lieu des alertes et des widgets « automatiques » : « Ma position » si elle est utilisée, sinon la première ville. */
    fun primaryPlace(app: NuageApp): Place? =
        (if (app.store.useLocation.value) app.store.current.value else null) ?: app.store.places.value.firstOrNull()
            ?: app.store.current.value

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel(CHANNEL_ALERTS, context.getString(R.string.channel_alerts), NotificationManager.IMPORTANCE_DEFAULT))
        nm.createNotificationChannel(NotificationChannel(CHANNEL_RAIN, context.getString(R.string.channel_rain), NotificationManager.IMPORTANCE_DEFAULT))
        nm.createNotificationChannel(NotificationChannel(CHANNEL_VIGILANCE, context.getString(R.string.channel_vigilance), NotificationManager.IMPORTANCE_HIGH))
        nm.createNotificationChannel(NotificationChannel(CHANNEL_MORNING, context.getString(R.string.channel_morning), NotificationManager.IMPORTANCE_LOW))
    }

    private fun canNotify(context: Context) = android.os.Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun openIntent(context: Context, place: Place) = PendingIntent.getActivity(context, place.id.hashCode(),
        Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_PLACE, place.id),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    /** Notifie les nouvelles alertes, vigilances orange et rouges (une seule fois chacune) et la pluie dans l'heure. */
    @android.annotation.SuppressLint("MissingPermission") // vérifiée par canNotify(), refus rattrapé par runCatching
    fun notifyAlerts(context: Context, place: Place) {
        val app = context.applicationContext as NuageApp
        val state = app.repo.states.value[place.id] ?: return
        val f = state.forecast ?: return
        if (!canNotify(context)) return
        val notified = app.store.notifiedAlerts().toMutableSet()
        val open = openIntent(context, place)
        val nm = NotificationManagerCompat.from(context)
        if (app.store.vigilanceAlerts.value) {
            state.vigilances.orEmpty().filter { it.level >= 3 && "${place.id}|${it.key}" !in notified }.forEach { v ->
                notified += "${place.id}|${v.key}"
                runCatching {
                    nm.notify(("vig" + v.key).hashCode(), NotificationCompat.Builder(context, CHANNEL_VIGILANCE)
                        .setSmallIcon(R.drawable.ic_stat_cloud)
                        .setContentTitle("${v.title} · ${place.shownName(app.store.locationName.value)}")
                        .setLargeIcon(largeIcon(context, Glyph.vigilance(v)))
                        .setContentText(period(v))
                        .setStyle(NotificationCompat.BigTextStyle().bigText(period(v) + "\n" + v.instruction.ifBlank { v.description }))
                        .setContentIntent(open).setAutoCancel(true).build())
                }
            }
        }
        if (app.store.alerts.value) {
            Alerts.upcoming(f).filter { "${place.id}|${it.key}" !in notified }.forEach { a ->
                notified += "${place.id}|${a.key}"
                runCatching {
                    nm.notify(("alert" + a.key).hashCode(), NotificationCompat.Builder(context, CHANNEL_ALERTS)
                        .setSmallIcon(R.drawable.ic_stat_cloud)
                        .setContentTitle("${a.title} · ${place.shownName(app.store.locationName.value)}")
                        .setLargeIcon(largeIcon(context, Glyph.alert(a)))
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
                            .setContentTitle("${context.getString(R.string.rain_soon_title)} · ${place.shownName(app.store.locationName.value)}")
                            .setLargeIcon(largeIcon(context, Glyph.RAIN))
                            .setContentText(text)
                            .setContentIntent(open).setAutoCancel(true)
                            .setTimeoutAfter(90 * 60_000L)
                            .build())
                    }
                }
            }
        }
        // On oublie les alertes de plus de 3 jours (chaque clé contient sa date « AAAA-MM-JJ »)
        val limit = LocalDate.now().minusDays(3).toString()
        app.store.setNotifiedAlerts(notified.filterTo(HashSet()) { key ->
            Regex("""\d{4}-\d{2}-\d{2}""").find(key)?.value?.let { it >= limit } ?: false
        })
    }

    /** « Jusqu'à 18 h », « Jusqu'à demain 6 h », « Aujourd'hui de 7 h à 13 h », « Mercredi 16 h → jeudi 6 h ». */
    fun period(v: Vigilance): String {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        fun local(t: java.time.OffsetDateTime) = t.atZoneSameInstant(zone).toLocalDateTime()
        fun hour(l: LocalDateTime) = "${l.hour} h" + (if (l.minute != 0) " %02d".format(l.minute) else "")
        fun day(d: LocalDate) = when (d) {
            today -> "aujourd'hui"
            today.plusDays(1) -> "demain"
            else -> d.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault())
        }
        val end = local(v.expires)
        val started = v.onset == null || !v.onset.isAfter(java.time.OffsetDateTime.now())
        if (started) return "Jusqu'à " + (if (end.toLocalDate() == today) "" else day(end.toLocalDate()) + " ") + hour(end)
        val start = local(v.onset!!)
        return if (start.toLocalDate() == end.toLocalDate()) "${day(start.toLocalDate()).replaceFirstChar { it.uppercase() }} de ${hour(start)} à ${hour(end)}"
        else "${day(start.toLocalDate()).replaceFirstChar { it.uppercase() }} ${hour(start)} → ${day(end.toLocalDate())} ${hour(end)}"
    }

    // ---------------------------------------------------------------- Résumé du matin

    private fun morningIntent(context: Context) = PendingIntent.getBroadcast(context, 11,
        Intent(context, MorningReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    /**
     * Programme (ou annule) le prochain résumé du matin. Alarme « autorisée en veille » : elle sonne
     * même téléphone endormi, et Android accorde alors quelques secondes de réseau pour les prévisions.
     */
    fun scheduleMorning(context: Context) {
        val app = context.applicationContext as NuageApp
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = morningIntent(context)
        am.cancel(pi)
        if (!app.store.morning.value) return
        val minutes = app.store.morningTime.value
        val now = LocalDateTime.now()
        var next = now.toLocalDate().atTime(minutes / 60, minutes % 60)
        if (!next.isAfter(now.plusSeconds(30))) next = next.plusDays(1)
        val at = next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        // Alarme exacte si Android l'accorde (permission automatique pour ce genre d'usage) ;
        // sinon alarme approchée, qu'Android peut décaler jusqu'à une heure
        val exact = android.os.Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
        runCatching {
            if (exact) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        }.onFailure { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi) }
    }

    /** Envoie le résumé du jour : prévisions fraîches si possible (8 s au plus), sinon les dernières connues. */
    @android.annotation.SuppressLint("MissingPermission") // vérifiée par canNotify(), refus rattrapé par runCatching
    suspend fun sendMorning(context: Context) {
        val app = context.applicationContext as NuageApp
        if (!app.store.morning.value || !canNotify(context)) return
        val place = primaryPlace(app) ?: return
        withTimeoutOrNull(8_000) { runCatching { app.repo.refresh(place, force = true) } }
        val f: Forecast = app.repo.states.value[place.id]?.forecast ?: app.repo.loadCached(place) ?: return
        // Des prévisions de plus de 18 h ne disent plus grand-chose d'aujourd'hui
        if (System.currentTimeMillis() - f.fetchedAt > 18 * 3600_000L) return
        val today = f.daily.firstOrNull { it.date == f.current.time.toLocalDate() } ?: f.daily.firstOrNull() ?: return
        val vig = app.repo.states.value[place.id]?.vigilances.orEmpty().filter { it.level >= 2 }
        val body = buildString {
            append(Texts.day(f, today.date, from = f.current.time))
            vig.forEach { append("\n• ${it.title} (${period(it).replaceFirstChar { c -> c.lowercase() }})") }
        }
        runCatching {
            NotificationManagerCompat.from(context).notify(MORNING_ID, NotificationCompat.Builder(context, CHANNEL_MORNING)
                .setSmallIcon(R.drawable.ic_stat_cloud)
                .setContentTitle("${place.shownName(app.store.locationName.value)} : ${Units.temp(today.min)} → ${Units.temp(today.max)}")
                .setLargeIcon(largeIcon(context, Glyph.weather(today.code)))
                .setContentText(body.lineSequence().first())
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setContentIntent(openIntent(context, place)).setAutoCancel(true)
                .setTimeoutAfter(14 * 3600_000L)
                .build())
        }
    }

    /** Icône de la notification (à droite), dessinée comme dans l'appli. */
    private fun largeIcon(context: Context, g: Glyph): android.graphics.Bitmap =
        glyphBitmap(g, (64 * context.resources.displayMetrics.density).toInt())

    private const val RAIN_ID = 4242
    private const val MORNING_ID = 4343
}

/** Alarme du matin : envoie le résumé, puis programme celui du lendemain. */
class MorningReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                runCatching { Background.sendMorning(context) }
            } finally {
                Background.scheduleMorning(context)
                pending.finish()
            }
        }
    }
}

/** Après un redémarrage ou une mise à jour de Nuage : alarme du matin et suivi des déplacements à reprogrammer. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        Background.scheduleMorning(context)
        Background.applyTracking(context)
    }
}

/**
 * Le téléphone a bougé (suivi « passif », option en déplacement) : mise à jour immédiate
 * de la position, du widget et des alertes, sans attendre la prochaine mise à jour régulière.
 */
class MovedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Background.refreshNow(context)
    }
}
