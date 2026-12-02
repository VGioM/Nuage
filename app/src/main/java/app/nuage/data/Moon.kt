package app.nuage.data

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Lune : phase, éclairement, lever et coucher. Calculé sur le téléphone (aucune requête),
 * d'après les formules de « SunCalc » (V. Agafonkin, d'après les Astronomy Answers de Jan Meeus) :
 * précis à quelques minutes près, largement assez pour la météo.
 */
object Moon {

    data class Phase(
        /** 0 = nouvelle lune, 0,25 = premier quartier, 0,5 = pleine lune, 0,75 = dernier quartier. */
        val phase: Double,
        /** Part éclairée, de 0 à 1. */
        val fraction: Double,
    ) {
        val index: Int get() = ((phase * 8 + 0.5).toInt()) % 8
        val name: String get() = NAMES[index]
        val emoji: String get() = EMOJIS[index]
    }

    data class Times(val rise: LocalDateTime?, val set: LocalDateTime?, val alwaysUp: Boolean, val alwaysDown: Boolean)

    private val NAMES = listOf("Nouvelle lune", "Premier croissant", "Premier quartier", "Gibbeuse croissante",
        "Pleine lune", "Gibbeuse décroissante", "Dernier quartier", "Dernier croissant")
    private val EMOJIS = listOf("🌑", "🌒", "🌓", "🌔", "🌕", "🌖", "🌗", "🌘")

    private const val RAD = PI / 180
    private const val DAY_MS = 86_400_000.0
    private const val J1970 = 2440588.0
    private const val J2000 = 2451545.0
    private const val E = RAD * 23.4397

    private fun toDays(ms: Double) = ms / DAY_MS - 0.5 + J1970 - J2000
    private fun rightAscension(l: Double, b: Double) = atan2(sin(l) * cos(E) - tan(b) * sin(E), cos(l))
    private fun declination(l: Double, b: Double) = asin(sin(b) * cos(E) + cos(b) * sin(E) * sin(l))
    private fun altitude(h: Double, phi: Double, dec: Double) = asin(sin(phi) * sin(dec) + cos(phi) * cos(dec) * cos(h))
    private fun siderealTime(d: Double, lw: Double) = RAD * (280.16 + 360.9856235 * d) - lw
    private fun refraction(h0: Double): Double {
        val h = if (h0 < 0) 0.0 else h0
        return 0.0002967 / tan(h + 0.00312536 / (h + 0.08901179))
    }

    private class Coords(val ra: Double, val dec: Double, val dist: Double)

    private fun sunCoords(d: Double): Coords {
        val m = RAD * (357.5291 + 0.98560028 * d)
        val c = RAD * (1.9148 * sin(m) + 0.02 * sin(2 * m) + 0.0003 * sin(3 * m))
        val l = m + c + RAD * 102.9372 + PI
        return Coords(rightAscension(l, 0.0), declination(l, 0.0), 149598000.0)
    }

    private fun moonCoords(d: Double): Coords {
        val l0 = RAD * (218.316 + 13.176396 * d)
        val m = RAD * (134.963 + 13.064993 * d)
        val f = RAD * (93.272 + 13.229350 * d)
        val l = l0 + RAD * 6.289 * sin(m)
        val b = RAD * 5.128 * sin(f)
        return Coords(rightAscension(l, b), declination(l, b), 385001 - 20905 * cos(m))
    }

    private fun moonAltitude(ms: Double, lat: Double, lon: Double): Double {
        val lw = RAD * -lon
        val phi = RAD * lat
        val d = toDays(ms)
        val c = moonCoords(d)
        val h = siderealTime(d, lw) - c.ra
        val alt = altitude(h, phi, c.dec)
        return alt + refraction(alt)
    }

    fun phase(at: Instant): Phase {
        val d = toDays(at.toEpochMilli().toDouble())
        val s = sunCoords(d)
        val m = moonCoords(d)
        val phi = acos((sin(s.dec) * sin(m.dec) + cos(s.dec) * cos(m.dec) * cos(s.ra - m.ra)).coerceIn(-1.0, 1.0))
        val inc = atan2(s.dist * sin(phi), m.dist - s.dist * cos(phi))
        val angle = atan2(cos(s.dec) * sin(s.ra - m.ra), sin(s.dec) * cos(m.dec) - cos(s.dec) * sin(m.dec) * cos(s.ra - m.ra))
        return Phase(phase = 0.5 + 0.5 * inc * (if (angle < 0) -1 else 1) / PI, fraction = (1 + cos(inc)) / 2)
    }

    /** Lever et coucher de la lune pour un jour local [date] du fuseau [zone]. */
    fun times(date: LocalDate, lat: Double, lon: Double, zone: ZoneId): Times {
        val t = date.atStartOfDay(zone).toInstant().toEpochMilli().toDouble()
        fun later(h: Double) = t + h * DAY_MS / 24
        val hc = 0.133 * RAD
        var h0 = moonAltitude(t, lat, lon) - hc
        var rise: Double? = null
        var set: Double? = null
        var ye = 0.0
        var i = 1
        while (i <= 24) {
            val h1 = moonAltitude(later(i.toDouble()), lat, lon) - hc
            val h2 = moonAltitude(later(i + 1.0), lat, lon) - hc
            val a = (h0 + h2) / 2 - h1
            val b = (h2 - h0) / 2
            val xe = -b / (2 * a)
            ye = (a * xe + b) * xe + h1
            val disc = b * b - 4 * a * h1
            var roots = 0
            var x1 = 0.0
            var x2 = 0.0
            if (disc >= 0) {
                val dx = sqrt(disc) / (abs(a) * 2)
                x1 = xe - dx
                x2 = xe + dx
                if (abs(x1) <= 1) roots++
                if (abs(x2) <= 1) roots++
                if (x1 < -1) x1 = x2
            }
            if (roots == 1) {
                if (h0 < 0) rise = i + x1 else set = i + x1
            } else if (roots == 2) {
                rise = i + (if (ye < 0) x2 else x1)
                set = i + (if (ye < 0) x1 else x2)
            }
            if (rise != null && set != null) break
            h0 = h2
            i += 2
        }
        fun local(h: Double?) = h?.let { LocalDateTime.ofInstant(Instant.ofEpochMilli(later(it).toLong()), zone) }
        return Times(local(rise), local(set), alwaysUp = rise == null && set == null && ye > 0, alwaysDown = rise == null && set == null && ye <= 0)
    }

    /** Prochaine pleine lune (jour local), en cherchant jour par jour à midi. */
    fun nextFullMoon(from: LocalDate, zone: ZoneId): LocalDate? {
        var prev = phase(from.atTime(12, 0).atZone(zone).toInstant()).phase
        for (i in 1..31) {
            val day = from.plusDays(i.toLong())
            val p = phase(day.atTime(12, 0).atZone(zone).toInstant()).phase
            // La phase passe 0,5 entre hier midi et aujourd'hui midi : on garde le jour le plus proche
            if (prev < 0.5 && p >= 0.5) return if (0.5 - prev < p - 0.5) day.minusDays(1) else day
            prev = p
        }
        return null
    }
}
