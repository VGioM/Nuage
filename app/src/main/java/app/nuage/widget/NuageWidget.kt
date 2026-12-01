package app.nuage.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import app.nuage.MainActivity
import app.nuage.NuageApp
import app.nuage.R
import app.nuage.data.Alerts
import app.nuage.data.Forecast
import app.nuage.data.Place
import app.nuage.data.WeatherCodes
import app.nuage.work.Background
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

/**
 * Widget d'écran d'accueil : lieu, temps, température, min/max et prochaine pluie.
 * Mis à jour par la tâche de fond (et à chaque ouverture de l'appli), sans réveil propre.
 */
class NuageWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        // Affichage immédiat depuis le cache, puis mise à jour en arrière-plan
        val app = context.applicationContext as NuageApp
        val place = Background.primaryPlace(app)
        val forecast = place?.let { app.repo.loadCached(it) }
        if (place != null && forecast != null) updateAll(context, place, forecast)
        Background.refreshNow(context)
    }

    companion object {
        fun updateAll(context: Context, place: Place, f: Forecast) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, NuageWidget::class.java))
            if (ids.isEmpty()) return
            val views = RemoteViews(context.packageName, R.layout.widget_nuage)
            val c = f.current
            val today = f.daily.firstOrNull { it.date == c.time.toLocalDate() }
            views.setTextViewText(R.id.widget_emoji, WeatherCodes.emoji(c.code, c.isDay))
            views.setTextViewText(R.id.widget_place, (if (place.isCurrent) "📍 " else "") + place.name)
            views.setTextViewText(R.id.widget_temp, "${c.temperature.roundToInt()}°")
            val rain = Alerts.rainSoon(f)?.let { (t, _) -> " · " + context.getString(R.string.widget_rain_at, t.format(DateTimeFormatter.ofPattern("HH:mm"))) }.orEmpty()
            val minMax = today?.let { " · ${it.max.roundToInt()}° / ${it.min.roundToInt()}°" }.orEmpty()
            views.setTextViewText(R.id.widget_detail, WeatherCodes.label(c.code) + minMax + rain)
            val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            views.setOnClickPendingIntent(R.id.widget_root, open)
            manager.updateAppWidget(ids, views)
        }
    }
}
