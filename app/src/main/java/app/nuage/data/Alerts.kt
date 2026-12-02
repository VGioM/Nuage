package app.nuage.data

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Une alerte tirée des prévisions (pas une vigilance officielle). */
data class WeatherAlert(
    /** Clé stable (type + jour) : une alerte n'est notifiée qu'une fois. */
    val key: String,
    val emoji: String,
    val title: String,
    val detail: String,
    /** Début de l'épisode. */
    val start: LocalDateTime,
)

/**
 * Alertes pour les prochaines 24 h d'après les prévisions : orage, forte pluie, vent
 * violent, neige, verglas, gel, forte chaleur, UV. Elles complètent, sans les remplacer,
 * les vigilances officielles (Météo-France…).
 */
object Alerts {

    private val hourFmt = DateTimeFormatter.ofPattern("EEEE HH'h'", Locale.getDefault())

    fun upcoming(f: Forecast): List<WeatherAlert> {
        val now = f.current.time
        val next = f.hourly.filter { !it.time.isBefore(now.withMinute(0)) && it.time.isBefore(now.plusHours(24)) }
        if (next.isEmpty()) return emptyList()
        val out = mutableListOf<WeatherAlert>()
        fun at(t: LocalDateTime) = t.format(hourFmt).replaceFirstChar { it.uppercase() }

        next.firstOrNull { WeatherCodes.kind(it.code) == WeatherCodes.Kind.STORM }?.let {
            out += WeatherAlert("storm-${it.time.toLocalDate()}", "⛈️", "Orages", "À partir de ${at(it.time)}.", it.time)
        }
        next.firstOrNull { it.precipitation >= 7.0 }?.let { h ->
            val total = next.filter { !it.time.isBefore(h.time) && it.time.isBefore(h.time.plusHours(6)) }.sumOf { it.precipitation }
            out += WeatherAlert("rain-${h.time.toLocalDate()}", "🌧️", "Fortes pluies",
                "À partir de ${at(h.time)} : environ ${Units.precipRound(total)} en 6 h.", h.time)
        }
        next.filter { it.windGusts >= 70 }.maxByOrNull { it.windGusts }?.let {
            out += WeatherAlert("wind-${it.time.toLocalDate()}", "💨", "Vent violent", "Rafales jusqu'à ${Units.wind(it.windGusts)} vers ${at(it.time)}.", it.time)
        }
        next.firstOrNull { it.snowfall >= 1.0 }?.let { h ->
            val total = next.filter { !it.time.isBefore(h.time) }.sumOf { it.snowfall }
            out += WeatherAlert("snow-${h.time.toLocalDate()}", "🌨️", "Neige", "À partir de ${at(h.time)} : environ ${Units.snow(total)}.", h.time)
        }
        next.firstOrNull { WeatherCodes.kind(it.code) == WeatherCodes.Kind.FREEZING }?.let {
            out += WeatherAlert("ice-${it.time.toLocalDate()}", "🧊", "Verglas possible", "Pluie ou bruine verglaçante vers ${at(it.time)}.", it.time)
        }
        next.minByOrNull { it.temperature }?.takeIf { it.temperature <= -5 }?.let {
            out += WeatherAlert("frost-${it.time.toLocalDate()}", "🥶", "Grand froid", "Jusqu'à ${Units.tempFull(it.temperature)} vers ${at(it.time)}.", it.time)
        }
        next.maxByOrNull { it.temperature }?.takeIf { it.temperature >= 35 }?.let {
            out += WeatherAlert("heat-${it.time.toLocalDate()}", "🥵", "Forte chaleur", "Jusqu'à ${Units.tempFull(it.temperature)} vers ${at(it.time)}.", it.time)
        }
        f.daily.firstOrNull { it.date == now.toLocalDate() }?.takeIf { it.uvMax >= 8 }?.let {
            out += WeatherAlert("uv-${it.date}", "🕶️", "UV très forts", "Indice UV ${it.uvMax.toInt()} aujourd'hui : protège-toi entre 12 h et 16 h.", now)
        }
        return out.sortedBy { it.start }
    }

    /**
     * « Pluie dans l'heure » : premier quart d'heure de pluie dans les 60 prochaines minutes
     * (s'il ne pleut pas déjà). Null sinon.
     */
    fun rainSoon(f: Forecast): Pair<LocalDateTime, Double>? {
        if (f.current.precipitation > 0.1) return null
        val now = f.current.time
        return f.nextHours.firstOrNull { it.precipitation >= 0.2 && !it.time.isBefore(now) && it.time.isBefore(now.plusMinutes(60)) }
            ?.let { it.time to it.precipitation }
    }
}
