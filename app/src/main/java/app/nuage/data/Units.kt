package app.nuage.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.roundToInt

/**
 * Unités d'affichage. Les données restent en métrique (°C, km/h, mm, hPa, km) partout dans l'appli ;
 * on ne convertit qu'au moment d'écrire. Réglage observable par Compose : changer d'unité
 * redessine aussitôt les écrans.
 */
object Units {
    enum class Temp(val label: String) { C("°C"), F("°F") }
    enum class Wind(val label: String) { KMH("km/h"), MS("m/s"), MPH("mph"), KN("nœuds") }
    enum class Precip(val label: String) { MM("mm"), IN("in") }
    enum class Pressure(val label: String) { HPA("hPa"), MMHG("mmHg"), INHG("inHg") }
    enum class Distance(val label: String) { KM("km"), MI("mi") }

    data class Settings(
        val temp: Temp = Temp.C,
        val wind: Wind = Wind.KMH,
        val precip: Precip = Precip.MM,
        val pressure: Pressure = Pressure.HPA,
        val distance: Distance = Distance.KM,
    )

    var settings by mutableStateOf(Settings())

    // ---------------------------------------------------------------- Température

    fun tempValue(c: Double): Double = if (settings.temp == Temp.F) c * 9.0 / 5.0 + 32.0 else c

    /** « 12° » (unité implicite, comme dans les applis météo). */
    fun temp(c: Double): String = "${tempValue(c).roundToInt()}°"

    /** « 12 °C » (dans les phrases et les notifications). */
    fun tempFull(c: Double): String = "${tempValue(c).roundToInt()} ${settings.temp.label}"

    // ---------------------------------------------------------------- Vent

    fun windValue(kmh: Double): Double = when (settings.wind) {
        Wind.KMH -> kmh
        Wind.MS -> kmh / 3.6
        Wind.MPH -> kmh / 1.609344
        Wind.KN -> kmh / 1.852
    }

    fun windNumber(kmh: Double): String = "${windValue(kmh).roundToInt()}"
    fun wind(kmh: Double): String = "${windNumber(kmh)} ${settings.wind.label}"

    // ---------------------------------------------------------------- Pluie, neige

    fun precip(mm: Double): String = if (settings.precip == Precip.IN) "%.2f in".format(mm / 25.4) else "%.1f mm".format(mm)

    /** Quantité arrondie pour une phrase (« environ 12 mm »). */
    fun precipRound(mm: Double): String = if (settings.precip == Precip.IN) "%.1f in".format(mm / 25.4) else "${mm.roundToInt()} mm"

    fun snow(cm: Double): String = if (settings.precip == Precip.IN) "%.1f in".format(cm / 2.54) else "${cm.roundToInt()} cm"

    // ---------------------------------------------------------------- Pression, distance

    fun pressureNumber(hpa: Double): String = when (settings.pressure) {
        Pressure.HPA -> "${hpa.roundToInt()}"
        Pressure.MMHG -> "${(hpa * 0.750062).roundToInt()}"
        Pressure.INHG -> "%.2f".format(hpa * 0.0295300)
    }

    fun distance(km: Double): String {
        val v = if (settings.distance == Distance.MI) km / 1.609344 else km
        return (if (v >= 10) "${v.roundToInt()}" else "%.1f".format(v)) + " " + settings.distance.label
    }
}
