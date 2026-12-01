package app.nuage.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.widget.RemoteViews
import app.nuage.MainActivity
import app.nuage.NuageApp
import app.nuage.R
import app.nuage.data.Alerts
import app.nuage.data.Forecast
import app.nuage.data.Place
import app.nuage.data.WeatherCodes
import app.nuage.ui.SkyMood
import app.nuage.ui.moodOf
import app.nuage.work.Background
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Widget d'écran d'accueil, avec le ciel du temps qu'il fait en fond. Plus il est grand,
 * plus il montre de choses : petit (temps, température), moyen (+ min/max, pluie),
 * grand (+ 5 prochaines heures et 4 prochains jours). Mis à jour par la tâche de fond.
 */
class NuageWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        // Affichage immédiat depuis le cache, puis mise à jour en arrière-plan
        refreshFromCache(context)
        Background.refreshNow(context)
    }

    /** Taille changée (Android 8 à 11 : on choisit nous-mêmes la disposition). */
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) {
        refreshFromCache(context)
    }

    private fun refreshFromCache(context: Context) {
        val app = context.applicationContext as NuageApp
        val place = Background.primaryPlace(app) ?: return
        val forecast = app.repo.loadCached(place) ?: return
        updateAll(context, place, forecast)
    }

    companion object {
        private enum class Size { SMALL, MEDIUM, LARGE }

        fun updateAll(context: Context, place: Place, f: Forecast) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, NuageWidget::class.java))
            if (ids.isEmpty()) return
            ids.forEach { id ->
                val views = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    // Android 12+ : le lanceur choisit la disposition selon la place disponible
                    RemoteViews(mapOf(
                        SizeF(60f, 50f) to build(context, Size.SMALL, place, f),
                        SizeF(180f, 50f) to build(context, Size.MEDIUM, place, f),
                        SizeF(220f, 180f) to build(context, Size.LARGE, place, f),
                    ))
                } else {
                    val o = manager.getAppWidgetOptions(id)
                    val w = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 180)
                    val h = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 80)
                    build(context, when {
                        h >= 180 && w >= 220 -> Size.LARGE
                        w >= 180 -> Size.MEDIUM
                        else -> Size.SMALL
                    }, place, f)
                }
                runCatching { manager.updateAppWidget(id, views) }
            }
        }

        private fun build(context: Context, size: Size, place: Place, f: Forecast): RemoteViews {
            val layout = when (size) {
                Size.SMALL -> R.layout.widget_small
                Size.MEDIUM -> R.layout.widget_nuage
                Size.LARGE -> R.layout.widget_large
            }
            val v = RemoteViews(context.packageName, layout)
            val c = f.current
            val today = f.daily.firstOrNull { it.date == c.time.toLocalDate() }
            v.setInt(R.id.widget_root, "setBackgroundResource", background(moodOf(f)))
            v.setTextViewText(R.id.widget_emoji, WeatherCodes.emoji(c.code, c.isDay))
            v.setTextViewText(R.id.widget_place, (if (place.isCurrent) "📍 " else "") + place.name)
            v.setTextViewText(R.id.widget_temp, "${c.temperature.roundToInt()}°")
            if (size != Size.SMALL) {
                val minMax = today?.let { " · ${it.max.roundToInt()}° / ${it.min.roundToInt()}°" }.orEmpty()
                val rain = Alerts.rainSoon(f)?.let { (t, _) -> " · " + context.getString(R.string.widget_rain_at, t.format(HM)) }.orEmpty()
                v.setTextViewText(R.id.widget_detail, if (size == Size.LARGE) WeatherCodes.label(c.code) + minMax else WeatherCodes.label(c.code) + minMax + rain)
            }
            if (size == Size.LARGE) {
                val start = c.time.withMinute(0)
                val hours = f.hourly.filter { it.time.isAfter(start) }.take(5)
                val hourIds = listOf(
                    Triple(R.id.widget_h0_time, R.id.widget_h0_emoji, R.id.widget_h0_temp),
                    Triple(R.id.widget_h1_time, R.id.widget_h1_emoji, R.id.widget_h1_temp),
                    Triple(R.id.widget_h2_time, R.id.widget_h2_emoji, R.id.widget_h2_temp),
                    Triple(R.id.widget_h3_time, R.id.widget_h3_emoji, R.id.widget_h3_temp),
                    Triple(R.id.widget_h4_time, R.id.widget_h4_emoji, R.id.widget_h4_temp),
                )
                hourIds.forEachIndexed { i, (time, emoji, temp) ->
                    val h = hours.getOrNull(i)
                    v.setTextViewText(time, h?.let { "${it.time.hour} h" } ?: "")
                    v.setTextViewText(emoji, h?.let { WeatherCodes.emoji(it.code, it.isDay) } ?: "")
                    v.setTextViewText(temp, h?.let { "${it.temperature.roundToInt()}°" } ?: "")
                }
                val days = f.daily.filter { it.date.isAfter(c.time.toLocalDate()) }.take(4)
                val dayIds = listOf(
                    Triple(R.id.widget_d0_name, R.id.widget_d0_emoji, R.id.widget_d0_temps),
                    Triple(R.id.widget_d1_name, R.id.widget_d1_emoji, R.id.widget_d1_temps),
                    Triple(R.id.widget_d2_name, R.id.widget_d2_emoji, R.id.widget_d2_temps),
                    Triple(R.id.widget_d3_name, R.id.widget_d3_emoji, R.id.widget_d3_temps),
                )
                dayIds.forEachIndexed { i, (name, emoji, temps) ->
                    val d = days.getOrNull(i)
                    v.setTextViewText(name, d?.date?.dayOfWeek?.getDisplayName(TextStyle.FULL, Locale.getDefault())?.replaceFirstChar { it.uppercase() } ?: "")
                    v.setTextViewText(emoji, d?.let { WeatherCodes.emoji(it.code) } ?: "")
                    v.setTextViewText(temps, d?.let { "${it.max.roundToInt()}°  ${it.min.roundToInt()}°" } ?: "")
                }
            }
            val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            v.setOnClickPendingIntent(R.id.widget_root, open)
            return v
        }

        /** Fond du widget selon le ciel (mêmes couleurs que dans l'appli). */
        private fun background(m: SkyMood): Int {
            val k = m.kind
            val grey = k in setOf(WeatherCodes.Kind.CLOUDY, WeatherCodes.Kind.FOG, WeatherCodes.Kind.DRIZZLE, WeatherCodes.Kind.RAIN,
                WeatherCodes.Kind.SHOWERS, WeatherCodes.Kind.FREEZING, WeatherCodes.Kind.SNOW)
            return when {
                k == WeatherCodes.Kind.STORM -> R.drawable.widget_bg_storm
                m.phase == SkyMood.Phase.NIGHT && grey -> R.drawable.widget_bg_grey_night
                m.phase == SkyMood.Phase.NIGHT -> R.drawable.widget_bg_clear_night
                m.phase == SkyMood.Phase.GOLDEN && grey -> R.drawable.widget_bg_golden_grey
                m.phase == SkyMood.Phase.GOLDEN -> R.drawable.widget_bg_golden
                k == WeatherCodes.Kind.SNOW -> R.drawable.widget_bg_snow_day
                grey -> R.drawable.widget_bg_grey_day
                k == WeatherCodes.Kind.PARTLY -> R.drawable.widget_bg_partly_day
                else -> R.drawable.widget_bg_clear_day
            }
        }

        private val HM = DateTimeFormatter.ofPattern("HH:mm")
    }
}
