package app.nuage.wallpaper

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import app.nuage.data.Moon
import java.time.Instant
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * La Terre et la Lune vues de l'espace, calculées sur le téléphone à partir des images de la
 * NASA (Blue Marble, Black Marble, LRO ; domaine public) : jour et nuit à la minute près,
 * lumières des villes côté nuit, phase réelle de la Lune.
 */
object Globe {

    /** Point de la Terre où le soleil est au zénith (degrés). */
    data class SubSolar(val lat: Double, val lon: Double)

    /** Position du soleil (formules de l'Almanach astronomique, précises à ~0,01°). */
    fun subSolar(at: Instant): SubSolar {
        val n = (at.toEpochMilli() - J2000_MS) / 86_400_000.0
        val l = Math.toRadians((280.460 + 0.9856474 * n).mod(360.0))
        val g = Math.toRadians((357.528 + 0.9856003 * n).mod(360.0))
        val lambda = l + Math.toRadians(1.915) * sin(g) + Math.toRadians(0.020) * sin(2 * g)
        val eps = Math.toRadians(23.439 - 0.0000004 * n)
        val dec = asin(sin(eps) * sin(lambda))
        val ra = atan2(cos(eps) * sin(lambda), cos(lambda))
        val gmst = (280.46061837 + 360.98564736629 * n).mod(360.0)
        val lon = (Math.toDegrees(ra) - gmst + 540.0).mod(360.0) - 180.0
        return SubSolar(Math.toDegrees(dec), lon)
    }

    /** Hauteur du soleil (degrés) vue d'un lieu. */
    fun sunAltitude(lat: Double, lon: Double, at: Instant): Double {
        val s = subSolar(at)
        val p = Math.toRadians(lat)
        val d = Math.toRadians(s.lat)
        val h = Math.toRadians(lon - s.lon)
        return Math.toDegrees(asin((sin(p) * sin(d) + cos(p) * cos(d) * cos(h)).coerceIn(-1.0, 1.0)))
    }

    private class Texture(val w: Int, val h: Int, val px: IntArray)

    private fun load(context: Context, name: String): Texture {
        val bmp = context.assets.open("wallpaper/$name").use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.ARGB_8888 })
        } ?: error("Image manquante : $name")
        val px = IntArray(bmp.width * bmp.height)
        bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
        val t = Texture(bmp.width, bmp.height, px)
        bmp.recycle()
        return t
    }

    /**
     * La Terre (disque de [size] pixels, fond transparent), centrée sur ([lat0], [lon0]),
     * éclairée comme à l'instant [at]. Les images sont relues à chaque fois puis libérées :
     * le calcul n'a lieu que toutes les quelques minutes, autant ne pas garder 16 Mo en mémoire.
     */
    fun renderEarth(context: Context, size: Int, lat0: Double, lon0: Double, at: Instant): Bitmap {
        val day = load(context, "earth_day.jpg")
        val night = load(context, "earth_night.jpg")
        val sun = subSolar(at)
        val sinD = sin(Math.toRadians(sun.lat))
        val cosD = cos(Math.toRadians(sun.lat))
        val ls = Math.toRadians(sun.lon)
        val p0 = Math.toRadians(lat0)
        val sinP0 = sin(p0)
        val cosP0 = cos(p0)
        val l0 = Math.toRadians(lon0)
        val out = IntArray(size * size)
        val half = size / 2.0
        for (j in 0 until size) {
            val y = -((j + 0.5) - half) / half
            for (i in 0 until size) {
                val x = ((i + 0.5) - half) / half
                val r2 = x * x + y * y
                if (r2 > 1.0) continue
                val z = sqrt(1.0 - r2)
                val sinLat = (z * sinP0 + y * cosP0).coerceIn(-1.0, 1.0)
                val lat = asin(sinLat)
                val cosLat = cos(lat)
                val lon = l0 + atan2(x, z * cosP0 - y * sinP0)
                // Coordonnées dans les images (équirectangulaires, -180° à gauche)
                val uf = (lon / (2 * PI) + 0.5).mod(1.0)
                val vf = 0.5 - lat / PI
                val dayPx = day.px[(vf * day.h).toInt().coerceIn(0, day.h - 1) * day.w + (uf * day.w).toInt().coerceIn(0, day.w - 1)]
                val nightPx = night.px[(vf * night.h).toInt().coerceIn(0, night.h - 1) * night.w + (uf * night.w).toInt().coerceIn(0, night.w - 1)]
                val cosZ = sinLat * sinD + cosLat * cosD * cos(lon - ls)
                // Crépuscule : passage doux sur ~9° autour de la limite jour/nuit
                var k = ((cosZ + 0.08) / 0.16).coerceIn(0.0, 1.0)
                k = k * k * (3 - 2 * k)
                val light = 0.25 + 0.75 * sqrt(cosZ.coerceAtLeast(0.0))
                val dr = (dayPx shr 16 and 255) / 255.0
                val dg = (dayPx shr 8 and 255) / 255.0
                val db = (dayPx and 255) / 255.0
                val nr = (nightPx shr 16 and 255) / 255.0
                val ng = (nightPx shr 8 and 255) / 255.0
                val nb = (nightPx and 255) / 255.0
                // Lumières des villes : jaunes (le sol éclairé par la lune, lui, est bleuté)
                val lights = Math.pow(((nr - 0.6 * nb - 0.02) * 3.2).coerceIn(0.0, 1.0), 1.2)
                val nightR = nr * 0.18 + lights
                val nightG = ng * 0.20 + lights * 0.80
                val nightB = nb * 0.30 + lights * 0.48
                // Atmosphère : liseré bleu sur le bord, plus vif côté jour
                val rim = (1 - z).let { it * it * it } * (0.3 + 0.7 * k)
                val r = dr * light * k + nightR * (1 - k) + rim * 0.25
                val g = dg * light * k + nightG * (1 - k) + rim * 0.45
                val b = db * light * k + nightB * (1 - k) + rim * 0.90
                // Bord du disque adouci (pas d'escalier)
                val edge = ((1.0 - sqrt(r2)) * half / 1.5).coerceIn(0.0, 1.0)
                out[j * size + i] = argb(edge, r, g, b)
            }
        }
        return Bitmap.createBitmap(out, size, size, Bitmap.Config.ARGB_8888)
    }

    /**
     * La Lune dans sa phase réelle (disque de [size] pixels). Vue de l'hémisphère sud
     * ([southern]), elle apparaît retournée. La partie sombre garde un léger reflet de la Terre.
     */
    fun renderMoon(context: Context, size: Int, at: Instant, southern: Boolean): Bitmap {
        val tex = load(context, "moon.jpg")
        val phase = Moon.phase(at)
        // Angle de phase : 0 = pleine lune (éclairée de face), π = nouvelle lune
        val inc = acos((2 * phase.fraction - 1).coerceIn(-1.0, 1.0))
        // Dans l'hémisphère nord, la lune croissante est éclairée à droite
        val side = (if (phase.phase < 0.5) 1.0 else -1.0) * (if (southern) -1.0 else 1.0)
        val lx = side * sin(inc)
        val lz = cos(inc)
        val out = IntArray(size * size)
        val half = size / 2.0
        for (j in 0 until size) {
            val y = -((j + 0.5) - half) / half
            for (i in 0 until size) {
                val x = ((i + 0.5) - half) / half
                val r2 = x * x + y * y
                if (r2 > 1.0) continue
                val z = sqrt(1.0 - r2)
                // Image vue depuis le sud : tournée de 180°
                val tx = if (southern) -x else x
                val ty = if (southern) -y else y
                val lat = asin(ty.coerceIn(-1.0, 1.0))
                val lon = atan2(tx, z)
                val uf = (lon / (2 * PI) + 0.5).mod(1.0)
                val vf = 0.5 - lat / PI
                val p = tex.px[(vf * tex.h).toInt().coerceIn(0, tex.h - 1) * tex.w + (uf * tex.w).toInt().coerceIn(0, tex.w - 1)]
                val lambert = x * lx + z * lz
                var k = ((lambert + 0.03) / 0.08).coerceIn(0.0, 1.0)
                k = k * k * (3 - 2 * k)
                val shade = k * (0.35 + 0.75 * sqrt(lambert.coerceAtLeast(0.0))) + 0.035
                val r = (p shr 16 and 255) / 255.0 * shade
                val g = (p shr 8 and 255) / 255.0 * shade
                val b = (p and 255) / 255.0 * shade * 1.04
                val edge = ((1.0 - sqrt(r2)) * half / 1.5).coerceIn(0.0, 1.0)
                out[j * size + i] = argb(edge, r, g, b)
            }
        }
        return Bitmap.createBitmap(out, size, size, Bitmap.Config.ARGB_8888)
    }

    /**
     * Où tombe le point ([lat], [lon]) sur la Terre centrée en ([lat0], [lon0]) : x, y entre -1 et 1
     * (y vers le haut), ou null s'il est sur la face cachée.
     */
    fun project(lat: Double, lon: Double, lat0: Double, lon0: Double): Pair<Double, Double>? {
        val p = Math.toRadians(lat)
        val p0 = Math.toRadians(lat0)
        val dl = Math.toRadians(lon - lon0)
        val z = sin(p0) * sin(p) + cos(p0) * cos(p) * cos(dl)
        if (z < 0) return null
        return cos(p) * sin(dl) to (cos(p0) * sin(p) - sin(p0) * cos(p) * cos(dl))
    }

    private fun argb(a: Double, r: Double, g: Double, b: Double): Int {
        // Bitmap.createBitmap(IntArray) attend des couleurs non prémultipliées
        val ai = (a * 255).toInt().coerceIn(0, 255)
        fun c(v: Double) = (v.coerceIn(0.0, 1.0) * 255).toInt().coerceIn(0, 255)
        return (ai shl 24) or (c(r) shl 16) or (c(g) shl 8) or c(b)
    }

    private const val J2000_MS = 946_728_000_000L // 2000-01-01 12:00 UTC
}
