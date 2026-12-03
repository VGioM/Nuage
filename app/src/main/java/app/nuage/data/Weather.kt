package app.nuage.data

import java.time.LocalDate
import java.time.LocalDateTime

/** Un lieu : la position actuelle, ou une ville enregistrée. */
data class Place(
    val id: String,
    val name: String,
    /** Région, pays (affichage). */
    val detail: String,
    val lat: Double,
    val lon: Double,
    /** Vrai pour « Ma position » (mise à jour selon l'endroit où l'on se trouve). */
    val isCurrent: Boolean = false,
) {
    companion object {
        const val CURRENT_ID = "current"
        /** Nom affiché à la place de la ville quand elle est masquée. */
        const val CURRENT_LABEL = "Ma position"
    }

    /**
     * Nom à afficher selon le réglage « Nom de la ville » : 0 = la ville, 1 = « Ma position »,
     * 2 = rien sur le widget (« Ma position » ailleurs). Les villes enregistrées gardent leur nom.
     */
    fun shownName(mode: Int, widget: Boolean = false): String = when {
        !isCurrent || mode == 0 -> name
        mode == 2 && widget -> ""
        else -> CURRENT_LABEL
    }
}

data class CurrentWeather(
    val time: LocalDateTime,
    val temperature: Double,
    val feelsLike: Double,
    val humidity: Int,
    val isDay: Boolean,
    val precipitation: Double,
    val code: Int,
    val pressure: Double,
    val windSpeed: Double,
    val windDirection: Int,
    val windGusts: Double,
    val uvIndex: Double,
    /** Visibilité en km (null si inconnue). */
    val visibilityKm: Double? = null,
)

data class HourWeather(
    val time: LocalDateTime,
    val temperature: Double,
    val precipProbability: Int,
    val precipitation: Double,
    val code: Int,
    val windSpeed: Double,
    val windGusts: Double,
    val isDay: Boolean,
    val snowfall: Double,
    val feelsLike: Double = temperature,
    val humidity: Int = 0,
    val uvIndex: Double = 0.0,
)

data class DayWeather(
    val date: LocalDate,
    val code: Int,
    val max: Double,
    val min: Double,
    val precipitation: Double,
    val precipProbability: Int,
    val snowfall: Double,
    val sunrise: LocalDateTime?,
    val sunset: LocalDateTime?,
    val uvMax: Double,
    val windMax: Double,
    val gustsMax: Double,
)

/** Pluie par quart d'heure pour les deux prochaines heures (si le modèle la fournit). */
data class QuarterRain(val time: LocalDateTime, val precipitation: Double)

data class Forecast(
    val current: CurrentWeather,
    val hourly: List<HourWeather>,
    val daily: List<DayWeather>,
    val nextHours: List<QuarterRain>,
    /** Fuseau du lieu (ex. Europe/Paris). */
    val timezone: String,
    /** Heure du téléchargement (millisecondes), pour afficher « mis à jour il y a… ». */
    val fetchedAt: Long,
)

/** Codes météo de l'OMM (ceux d'Open-Meteo) : libellé, emoji et familles utiles. */
object WeatherCodes {

    enum class Kind { CLEAR, PARTLY, CLOUDY, FOG, DRIZZLE, RAIN, FREEZING, SNOW, SHOWERS, STORM }

    fun kind(code: Int): Kind = when (code) {
        0 -> Kind.CLEAR
        1, 2 -> Kind.PARTLY
        3 -> Kind.CLOUDY
        45, 48 -> Kind.FOG
        51, 53, 55 -> Kind.DRIZZLE
        56, 57, 66, 67 -> Kind.FREEZING
        61, 63, 65 -> Kind.RAIN
        71, 73, 75, 77, 85, 86 -> Kind.SNOW
        80, 81, 82 -> Kind.SHOWERS
        95, 96, 99 -> Kind.STORM
        else -> Kind.CLOUDY
    }

    fun label(code: Int): String = when (code) {
        0 -> "Ciel dégagé"
        1 -> "Plutôt dégagé"
        2 -> "Partiellement nuageux"
        3 -> "Couvert"
        45 -> "Brouillard"
        48 -> "Brouillard givrant"
        51 -> "Bruine légère"
        53 -> "Bruine"
        55 -> "Bruine forte"
        56, 57 -> "Bruine verglaçante"
        61 -> "Pluie faible"
        63 -> "Pluie"
        65 -> "Forte pluie"
        66, 67 -> "Pluie verglaçante"
        71 -> "Neige faible"
        73 -> "Neige"
        75 -> "Forte neige"
        77 -> "Grains de neige"
        80 -> "Averses"
        81 -> "Averses modérées"
        82 -> "Fortes averses"
        85 -> "Averses de neige"
        86 -> "Fortes averses de neige"
        95 -> "Orage"
        96, 99 -> "Orage avec grêle"
        else -> "—"
    }

    fun emoji(code: Int, isDay: Boolean = true): String = when (kind(code)) {
        Kind.CLEAR -> if (isDay) "☀️" else "🌙"
        Kind.PARTLY -> if (isDay) "⛅" else if (code == 1) "🌙" else "☁️"
        Kind.CLOUDY -> "☁️"
        Kind.FOG -> "🌫️"
        Kind.DRIZZLE -> "🌦️"
        Kind.RAIN, Kind.SHOWERS -> "🌧️"
        Kind.FREEZING -> "🧊"
        Kind.SNOW -> "🌨️"
        Kind.STORM -> "⛈️"
    }

    fun isWet(code: Int) = kind(code) in setOf(Kind.DRIZZLE, Kind.RAIN, Kind.SHOWERS, Kind.FREEZING, Kind.SNOW, Kind.STORM)
}

/** Direction du vent en lettres (N, NE…) d'après l'angle d'où il vient. */
fun windDirectionLabel(deg: Int): String {
    val names = listOf("N", "NE", "E", "SE", "S", "SO", "O", "NO")
    return names[(((deg % 360) + 360) % 360 + 22) / 45 % 8]
}
