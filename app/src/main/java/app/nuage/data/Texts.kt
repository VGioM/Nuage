package app.nuage.data

import java.time.LocalDate

/** Phrases de résumé, partagées par l'écran, le détail d'un jour et la notification du matin. */
object Texts {

    /** Les prochaines heures (« Couvert jusqu'à 18 h, puis averses. Pluie probable vers 21 h. »). */
    fun nextHours(f: Forecast): String {
        val start = f.current.time.withMinute(0)
        val next = f.hourly.filter { !it.time.isBefore(start) }.take(24)
        if (next.isEmpty()) return WeatherCodes.label(f.current.code)
        val firstWet = next.firstOrNull { it.precipProbability >= 50 && WeatherCodes.isWet(it.code) }
        // Point de départ : le temps actuel (le même que l'en-tête)
        val nowKind = WeatherCodes.kind(f.current.code)
        val change = next.drop(1).firstOrNull { WeatherCodes.kind(it.code) != nowKind }
        val gust = next.maxByOrNull { it.windGusts }?.takeIf { it.windGusts >= 50 }
        return buildString {
            append(WeatherCodes.label(f.current.code))
            if (change != null) append(" jusqu'à ${change.time.hour} h, puis ${WeatherCodes.label(change.code).lowercase()}")
            append(". ")
            if (firstWet != null && !WeatherCodes.isWet(f.current.code)) append("Pluie probable vers ${firstWet.time.hour} h. ")
            if (gust != null) append("Rafales jusqu'à ${Units.wind(gust.windGusts)}.")
        }.trim()
    }

    /**
     * Une journée entière (détail d'un jour, résumé du matin) : temps dominant, pluie, vent, UV.
     * [from] : ne regarder les heures qu'à partir de ce moment (aujourd'hui).
     */
    fun day(f: Forecast, date: LocalDate, from: java.time.LocalDateTime? = null): String {
        val d = f.daily.firstOrNull { it.date == date } ?: return ""
        val hours = f.hourly.filter { it.time.toLocalDate() == date && (from == null || !it.time.isBefore(from.withMinute(0))) }
        val wet = hours.filter { it.precipProbability >= 50 && WeatherCodes.isWet(it.code) }
        return buildString {
            append(WeatherCodes.label(d.code))
            append(", de ${Units.tempFull(d.min)} à ${Units.tempFull(d.max)}. ")
            if (wet.isNotEmpty()) {
                val first = wet.first().time.hour
                val last = wet.last().time.hour + 1
                append(if (last - first <= 2) "Pluie probable vers $first h" else "Pluie probable de $first h à $last h")
                if (d.precipitation >= 0.5) append(" (${Units.precipRound(d.precipitation)})")
                append(". ")
            } else if (d.precipProbability >= 30) {
                append("Risque d'averse ${d.precipProbability} %. ")
            }
            if (d.snowfall >= 0.5) append("Neige : ${Units.snow(d.snowfall)}. ")
            if (d.gustsMax >= 50) append("Rafales jusqu'à ${Units.wind(d.gustsMax)}. ")
            if (d.uvMax >= 6) append("UV ${d.uvMax.toInt()} : protection conseillée. ")
        }.trim()
    }
}
