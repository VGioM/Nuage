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
import android.view.View
import android.widget.RemoteViews
import app.nuage.MainActivity
import app.nuage.NuageApp
import app.nuage.R
import app.nuage.data.Alerts
import app.nuage.data.Forecast
import app.nuage.data.Place
import app.nuage.data.Units
import app.nuage.data.WeatherCodes
import app.nuage.ui.SkyMood
import app.nuage.ui.moodOf
import app.nuage.work.Background
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Widget d'écran d'accueil, avec le ciel du temps qu'il fait en fond. Il s'adapte à sa taille :
 * petit (temps, température), étroit et haut (+ heures en colonne), moyen (+ min/max, pluie),
 * large et court (+ 4 à 6 heures sur le côté), grand (+ heures et jusqu'à 8 jours selon la hauteur). Mis à jour par la tâche de fond.
 */
class NuageWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        // Affichage immédiat depuis le cache, puis mise à jour en arrière-plan
        updateAll(context)
        Background.refreshNow(context)
    }

    /** Taille changée (Android 8 à 11 : on choisit nous-mêmes la disposition). */
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) {
        updateAll(context)
    }

    override fun onDeleted(context: Context, ids: IntArray) {
        val store = (context.applicationContext as NuageApp).store
        ids.forEach { store.setWidgetPlace(it, null) }
    }

    companion object {
        /** Une disposition et ce qu'elle montre (nombre d'heures, de jours ; noms longs si c'est large). */
        private data class Spec(val layout: Int, val hours: Int = 0, val days: Int = 0, val roomy: Boolean = false)

        /**
         * Tailles minimales (dp) de chaque variante. Android 12+ prend celle qui tient et qui est la plus
         * proche de la taille réelle ; on applique la même règle nous-mêmes avant Android 12.
         */
        private val SPECS: List<Pair<SizeF, Spec>> = buildList {
            add(SizeF(40f, 40f) to Spec(R.layout.widget_small))
            add(SizeF(40f, 150f) to Spec(R.layout.widget_tall, hours = 3))
            add(SizeF(40f, 205f) to Spec(R.layout.widget_tall, hours = 6))
            add(SizeF(140f, 40f) to Spec(R.layout.widget_nuage))
            add(SizeF(230f, 50f) to Spec(R.layout.widget_wide, hours = 4))
            add(SizeF(260f, 50f) to Spec(R.layout.widget_wide, hours = 5))
            // En-tête + heures ≈ 145 dp, puis environ 22 dp par jour. Android accepte 16 variantes au plus.
            fun h(days: Int) = if (days == 0) 140f else 146f + 22f * days
            for (d in listOf(0, 3, 6)) add(SizeF(150f, h(d)) to Spec(R.layout.widget_full, hours = 5, days = d))
            for (d in listOf(0, 2, 3, 4, 5, 6, 8)) add(SizeF(250f, h(d)) to Spec(R.layout.widget_full, hours = 6, days = d, roomy = true))
        }.also { check(it.size <= 16) }

        /** Pour les tests : chaque variante (taille minimale en dp et vue), avec ces prévisions. */
        internal fun allVariants(context: Context, place: Place, f: Forecast): List<Pair<SizeF, RemoteViews>> =
            SPECS.map { (size, spec) -> size to build(context, spec, place, f, 0) }

        private fun pick(w: Float, h: Float): Spec =
            SPECS.filter { (s, _) -> s.width <= w && s.height <= h }
                .minByOrNull { (s, _) -> (w - s.width) * (w - s.width) + (h - s.height) * (h - s.height) }?.second
                ?: SPECS.first().second

        private fun ids(context: Context): IntArray =
            AppWidgetManager.getInstance(context).getAppWidgetIds(ComponentName(context, NuageWidget::class.java))

        /**
         * Lieu d'un widget : la ville choisie pour lui, sinon « automatique » (Ma position si elle est utilisée,
         * sinon la première ville). Une ville retirée entre-temps repasse en automatique.
         */
        fun placeFor(context: Context, widgetId: Int): Place? {
            val app = context.applicationContext as NuageApp
            val chosen = app.store.widgetPlace(widgetId)
            val place = when (chosen) {
                null -> null
                // « Ma position » désactivée depuis : le widget repasse en automatique
                Place.CURRENT_ID -> if (app.store.useLocation.value) app.store.current.value else null
                else -> app.store.places.value.firstOrNull { it.id == chosen }
            }
            return place ?: Background.primaryPlace(app)
        }

        /** Lieux affichés par l'ensemble des widgets (à tenir à jour en arrière-plan). */
        fun places(context: Context): List<Place> = ids(context).toList().mapNotNull { placeFor(context, it) }.distinctBy { it.id }

        fun updateAll(context: Context) {
            val app = context.applicationContext as NuageApp
            val manager = AppWidgetManager.getInstance(context)
            ids(context).forEach { id -> runCatching { update(context, manager, app, id) } }
        }

        private fun update(context: Context, manager: AppWidgetManager, app: NuageApp, id: Int) {
            val place = placeFor(context, id) ?: return
            val f = app.repo.states.value[place.id]?.forecast ?: app.repo.loadCached(place) ?: return
            val views = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                // Android 12+ : le lanceur choisit la variante selon la place réelle, y compris en paysage
                RemoteViews(SPECS.associate { (size, spec) -> size to build(context, spec, place, f, id) })
            } else {
                val o = manager.getAppWidgetOptions(id)
                val w = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250).toFloat()
                val h = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 110).toFloat()
                build(context, pick(w, h), place, f, id)
            }
            manager.updateAppWidget(id, views)
        }

        private val HOUR_IDS = listOf(
            intArrayOf(R.id.widget_h0, R.id.widget_h0_time, R.id.widget_h0_emoji, R.id.widget_h0_temp),
            intArrayOf(R.id.widget_h1, R.id.widget_h1_time, R.id.widget_h1_emoji, R.id.widget_h1_temp),
            intArrayOf(R.id.widget_h2, R.id.widget_h2_time, R.id.widget_h2_emoji, R.id.widget_h2_temp),
            intArrayOf(R.id.widget_h3, R.id.widget_h3_time, R.id.widget_h3_emoji, R.id.widget_h3_temp),
            intArrayOf(R.id.widget_h4, R.id.widget_h4_time, R.id.widget_h4_emoji, R.id.widget_h4_temp),
            intArrayOf(R.id.widget_h5, R.id.widget_h5_time, R.id.widget_h5_emoji, R.id.widget_h5_temp),
        )
        private val DAY_IDS = listOf(
            intArrayOf(R.id.widget_d0, R.id.widget_d0_name, R.id.widget_d0_prob, R.id.widget_d0_emoji, R.id.widget_d0_min, R.id.widget_d0_max),
            intArrayOf(R.id.widget_d1, R.id.widget_d1_name, R.id.widget_d1_prob, R.id.widget_d1_emoji, R.id.widget_d1_min, R.id.widget_d1_max),
            intArrayOf(R.id.widget_d2, R.id.widget_d2_name, R.id.widget_d2_prob, R.id.widget_d2_emoji, R.id.widget_d2_min, R.id.widget_d2_max),
            intArrayOf(R.id.widget_d3, R.id.widget_d3_name, R.id.widget_d3_prob, R.id.widget_d3_emoji, R.id.widget_d3_min, R.id.widget_d3_max),
            intArrayOf(R.id.widget_d4, R.id.widget_d4_name, R.id.widget_d4_prob, R.id.widget_d4_emoji, R.id.widget_d4_min, R.id.widget_d4_max),
            intArrayOf(R.id.widget_d5, R.id.widget_d5_name, R.id.widget_d5_prob, R.id.widget_d5_emoji, R.id.widget_d5_min, R.id.widget_d5_max),
            intArrayOf(R.id.widget_d6, R.id.widget_d6_name, R.id.widget_d6_prob, R.id.widget_d6_emoji, R.id.widget_d6_min, R.id.widget_d6_max),
            intArrayOf(R.id.widget_d7, R.id.widget_d7_name, R.id.widget_d7_prob, R.id.widget_d7_emoji, R.id.widget_d7_min, R.id.widget_d7_max),
        )

        private fun build(context: Context, spec: Spec, place: Place, f: Forecast, widgetId: Int): RemoteViews {
            val v = RemoteViews(context.packageName, spec.layout)
            val c = f.current
            val today = f.daily.firstOrNull { it.date == c.time.toLocalDate() }
            val rain = Alerts.rainSoon(f)?.let { (t, _) -> context.getString(R.string.widget_rain_at, t.format(HM)).replaceFirstChar { it.uppercase() } }
            // Icônes dessinées (une image par icône et par taille, partagée entre les cases)
            val density = context.resources.displayMetrics.density
            val icons = HashMap<Pair<app.nuage.ui.Glyph, Int>, android.graphics.Bitmap>()
            fun icon(g: app.nuage.ui.Glyph, dp: Int) = icons.getOrPut(g to dp) { app.nuage.ui.glyphBitmap(g, (dp * density).toInt().coerceAtLeast(8)) }
            val minMax = today?.let { "${Units.temp(it.max)} / ${Units.temp(it.min)}" }
            val label = WeatherCodes.label(c.code)
            v.setInt(R.id.widget_root, "setBackgroundResource", background(moodOf(f)))
            v.setImageViewBitmap(R.id.widget_emoji, icon(app.nuage.ui.Glyph.weather(c.code, c.isDay), 48))
            v.setTextViewText(R.id.widget_place, place.shownName((context.applicationContext as NuageApp).store.locationName.value, widget = true))
            v.setTextViewCompoundDrawables(R.id.widget_place, if (place.isCurrent) R.drawable.ic_widget_pin else 0, 0, 0, 0)
            // Goutte devant « Pluie vers… » (le petit widget n'a pas de ligne de détail)
            if (spec.layout != R.layout.widget_small) {
                v.setTextViewCompoundDrawables(R.id.widget_detail, if (rain != null) R.drawable.ic_widget_drop else 0, 0, 0, 0)
            }
            v.setTextViewText(R.id.widget_temp, Units.temp(c.temperature))
            // Ligne de détail : la pluie qui arrive passe avant tout le reste
            when (spec.layout) {
                R.layout.widget_tall -> v.setTextViewText(R.id.widget_detail, rain ?: minMax ?: label)
                R.layout.widget_nuage, R.layout.widget_wide ->
                    v.setTextViewText(R.id.widget_detail, rain ?: listOfNotNull(minMax, label).joinToString(" · "))
                R.layout.widget_full -> {
                    v.setTextViewText(R.id.widget_detail, rain ?: label)
                    v.setTextViewText(R.id.widget_minmax, today?.let { "Max. ${Units.temp(it.max)}  Min. ${Units.temp(it.min)}" } ?: "")
                }
            }
            // Prochaines heures
            val start = c.time.withMinute(0)
            val hours = f.hourly.filter { it.time.isAfter(start) }.take(spec.hours)
            if (spec.layout != R.layout.widget_small && spec.layout != R.layout.widget_nuage) {
                HOUR_IDS.forEachIndexed { i, (box, time, emoji, temp) ->
                    val h = hours.getOrNull(i)
                    v.setViewVisibility(box, if (h == null) View.GONE else View.VISIBLE)
                    if (h != null) {
                        v.setTextViewText(time, "${h.time.hour} h")
                        v.setImageViewBitmap(emoji, icon(app.nuage.ui.Glyph.weather(h.code, h.isDay), 24))
                        v.setTextViewText(temp, Units.temp(h.temperature))
                    }
                }
            }
            // Prochains jours
            if (spec.layout == R.layout.widget_full) {
                val days = f.daily.filter { it.date.isAfter(c.time.toLocalDate()) }.take(spec.days)
                v.setViewVisibility(R.id.widget_days, if (days.isEmpty()) View.GONE else View.VISIBLE)
                DAY_IDS.forEachIndexed { i, (box, name, prob, emoji, min, max) ->
                    val d = days.getOrNull(i)
                    v.setViewVisibility(box, if (d == null) View.GONE else View.VISIBLE)
                    if (d != null) {
                        val style = if (spec.roomy) TextStyle.FULL else TextStyle.SHORT
                        val dayName = if (i == 0) "Demain" else d.date.dayOfWeek.getDisplayName(style, Locale.getDefault()).replaceFirstChar { it.uppercase() }
                        v.setTextViewText(name, dayName)
                        // Risque de pluie seulement s'il compte, et seulement si on a la place
                        val p = d.precipProbability.takeIf { spec.roomy && it >= 20 }
                        v.setViewVisibility(prob, if (p == null) View.GONE else View.VISIBLE)
                        v.setTextViewText(prob, p?.let { "$it %" } ?: "")
                        v.setImageViewBitmap(emoji, icon(app.nuage.ui.Glyph.weather(d.code), 24))
                        v.setTextViewText(min, Units.temp(d.min))
                        v.setTextViewText(max, Units.temp(d.max))
                    }
                }
            }
            // Toucher le widget ouvre l'appli sur son lieu (une demande par widget, sinon Android les confond)
            val open = PendingIntent.getActivity(context, 1000 + widgetId,
                Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_PLACE, place.id),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            v.setOnClickPendingIntent(R.id.widget_root, open)
            return v
        }

        private operator fun IntArray.component6() = this[5]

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
