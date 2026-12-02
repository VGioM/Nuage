package app.nuage.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import app.nuage.data.Vigilance
import app.nuage.data.WeatherAlert
import app.nuage.data.WeatherCodes
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Icônes de Nuage, dessinées (pas d'emojis) : nettes à toutes les tailles, mêmes couleurs
 * partout (appli, widgets, notifications), avec une ombre légère pour rester lisibles sur le ciel.
 */
enum class Glyph {
    SUN, MOON, PARTLY_DAY, PARTLY_NIGHT, CLOUD, FOG, DRIZZLE, RAIN, FREEZING, SNOW, STORM,
    WIND, SUNRISE, SUNSET, HOT, COLD, UV, ICE, PIN, WAVES, FIRE, MOUNTAIN, WARNING;

    companion object {
        fun weather(code: Int, isDay: Boolean = true): Glyph = when (WeatherCodes.kind(code)) {
            WeatherCodes.Kind.CLEAR -> if (isDay) SUN else MOON
            WeatherCodes.Kind.PARTLY -> if (isDay) PARTLY_DAY else PARTLY_NIGHT
            WeatherCodes.Kind.CLOUDY -> CLOUD
            WeatherCodes.Kind.FOG -> FOG
            WeatherCodes.Kind.DRIZZLE -> DRIZZLE
            WeatherCodes.Kind.RAIN, WeatherCodes.Kind.SHOWERS -> RAIN
            WeatherCodes.Kind.FREEZING -> FREEZING
            WeatherCodes.Kind.SNOW -> SNOW
            WeatherCodes.Kind.STORM -> STORM
        }

        /** Alertes tirées des prévisions (d'après leur clé : « storm-2026-12-03 »…). */
        fun alert(a: WeatherAlert): Glyph = when (a.key.substringBefore('-')) {
            "storm" -> STORM
            "rain" -> RAIN
            "wind" -> WIND
            "snow" -> SNOW
            "ice" -> ICE
            "frost" -> COLD
            "heat" -> HOT
            "uv" -> UV
            else -> WARNING
        }

        fun vigilance(v: Vigilance): Glyph = when (v.type) {
            "wind" -> WIND
            "snow-ice" -> ICE
            "thunderstorm" -> STORM
            "fog" -> FOG
            "high-temperature" -> HOT
            "low-temperature" -> COLD
            "coastalevent", "flooding" -> WAVES
            "forest-fire" -> FIRE
            "avalanches" -> MOUNTAIN
            "rain", "rain-flood" -> RAIN
            else -> WARNING
        }
    }
}

/** Couleur d'un niveau de vigilance (jaune, orange, rouge). */
fun vigilanceColor(level: Int): Color = when (level) {
    4 -> Color(0xFFFF3B30)
    3 -> Color(0xFFFF9500)
    else -> Color(0xFFFFCC00)
}

@Composable
fun GlyphIcon(glyph: Glyph, size: Dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) { drawGlyph(glyph) }
}

/** La Lune dans sa phase ([phase] : 0 = nouvelle, 0,5 = pleine), part éclairée [fraction]. */
@Composable
fun MoonPhaseIcon(phase: Double, fraction: Double, size: Dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) { drawMoonPhase(phase, fraction) }
}

/** Icône en image (widgets, notifications), [px] pixels de côté. */
fun glyphBitmap(glyph: Glyph, px: Int): Bitmap {
    val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(android.graphics.Canvas(bmp)),
        Size(px.toFloat(), px.toFloat())) { drawGlyph(glyph) }
    return bmp
}

// ---------------------------------------------------------------- Dessin

private val SUN_IN = Color(0xFFFFE27A)
private val SUN_OUT = Color(0xFFFFB800)
private val MOON = Color(0xFFF4EFD8)
private val CLOUD_TOP = Color(0xFFFFFFFF)
private val CLOUD_BOTTOM = Color(0xFFDCE4EE)
private val DARK_TOP = Color(0xFFB4BECB)
private val DARK_BOTTOM = Color(0xFF7D8999)
private val DROP = Color(0xFF4FB3FF)
private val ICE_BLUE = Color(0xFF8FD3FF)
private val SHADOW = Color(0x33000000)

/** Dessine [glyph] dans la zone (carrée) du DrawScope, avec une ombre légère. */
fun DrawScope.drawGlyph(glyph: Glyph) {
    val s = minOf(size.width, size.height)
    // Ombre : la même forme en sombre, décalée vers le bas
    translate(0f, s * 0.035f) { glyphShapes(glyph, s, shadow = true) }
    glyphShapes(glyph, s, shadow = false)
}

private fun DrawScope.glyphShapes(g: Glyph, s: Float, shadow: Boolean) {
    fun c(color: Color) = if (shadow) SHADOW else color
    fun p(x: Float, y: Float) = Offset(x * s, y * s)
    when (g) {
        Glyph.SUN -> sun(p(0.5f, 0.5f), s * 0.2f, s, shadow)
        Glyph.UV -> sun(p(0.5f, 0.5f), s * 0.2f, s, shadow, Color(0xFFFFB340), Color(0xFFFF7A00))
        Glyph.MOON -> crescent(p(0.5f, 0.5f), s * 0.3f, c(MOON))
        Glyph.PARTLY_DAY -> { sun(p(0.36f, 0.36f), s * 0.14f, s * 0.72f, shadow); cloud(0.6f, 0.66f, 0.68f, s, shadow) }
        Glyph.PARTLY_NIGHT -> { crescent(p(0.38f, 0.34f), s * 0.2f, c(MOON)); cloud(0.6f, 0.66f, 0.68f, s, shadow) }
        Glyph.CLOUD -> cloud(0.5f, 0.56f, 0.84f, s, shadow)
        Glyph.FOG -> {
            cloud(0.5f, 0.42f, 0.7f, s, shadow)
            listOf(0.70f to 0.62f, 0.81f to 0.48f, 0.92f to 0.56f).forEachIndexed { i, (y, len) ->
                val x0 = 0.5f - len / 2 + (if (i == 1) 0.06f else 0f)
                drawLine(c(Color(0xFFD5DCE4)), p(x0, y), p(x0 + len, y), strokeWidth = s * 0.06f, cap = StrokeCap.Round)
            }
        }
        Glyph.DRIZZLE -> {
            cloud(0.5f, 0.42f, 0.8f, s, shadow)
            listOf(0.34f, 0.52f, 0.70f).forEachIndexed { i, x ->
                val y = 0.76f + (i % 2) * 0.08f
                drawLine(c(DROP), p(x, y), p(x - 0.02f, y + 0.06f), strokeWidth = s * 0.06f, cap = StrokeCap.Round)
            }
        }
        Glyph.RAIN -> {
            cloud(0.5f, 0.42f, 0.8f, s, shadow)
            listOf(0.33f, 0.51f, 0.69f).forEach { x ->
                drawLine(c(DROP), p(x, 0.72f), p(x - 0.06f, 0.9f), strokeWidth = s * 0.06f, cap = StrokeCap.Round)
            }
        }
        Glyph.FREEZING -> {
            cloud(0.5f, 0.42f, 0.8f, s, shadow)
            drawLine(c(DROP), p(0.36f, 0.72f), p(0.31f, 0.88f), strokeWidth = s * 0.06f, cap = StrokeCap.Round)
            drawCircle(c(Color.White), s * 0.045f, p(0.52f, 0.82f))
            drawLine(c(DROP), p(0.70f, 0.72f), p(0.65f, 0.88f), strokeWidth = s * 0.06f, cap = StrokeCap.Round)
        }
        Glyph.SNOW -> {
            cloud(0.5f, 0.42f, 0.8f, s, shadow)
            listOf(0.33f to 0.78f, 0.51f to 0.88f, 0.69f to 0.78f).forEach { (x, y) -> flake(p(x, y), s * 0.06f, c(Color.White), s) }
        }
        Glyph.STORM -> {
            cloud(0.5f, 0.42f, 0.8f, s, shadow, dark = true)
            val bolt = Path().apply {
                moveTo(0.54f * s, 0.58f * s); lineTo(0.38f * s, 0.8f * s); lineTo(0.5f * s, 0.8f * s)
                lineTo(0.43f * s, 0.97f * s); lineTo(0.64f * s, 0.72f * s); lineTo(0.52f * s, 0.72f * s); lineTo(0.6f * s, 0.58f * s); close()
            }
            drawPath(bolt, c(Color(0xFFFFD60A)))
        }
        Glyph.WIND -> {
            val st = Stroke(width = s * 0.065f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            fun gust(y: Float, end: Float, curl: Float) = Path().apply {
                moveTo(0.12f * s, y * s); lineTo(end * s, y * s)
                quadraticTo((end + curl) * s, y * s, (end + curl) * s, (y - curl) * s)
                quadraticTo((end + curl) * s, (y - 2 * curl) * s, end * s, (y - 2 * curl) * s)
            }
            drawPath(gust(0.38f, 0.62f, 0.09f), c(Color(0xFFDDEBFF)), style = st)
            drawPath(gust(0.55f, 0.76f, 0.08f), c(Color(0xFFDDEBFF)), style = st)
            drawLine(c(Color(0xFFDDEBFF)), p(0.2f, 0.72f), p(0.6f, 0.72f), strokeWidth = s * 0.065f, cap = StrokeCap.Round)
        }
        Glyph.SUNRISE, Glyph.SUNSET -> {
            val horizon = 0.7f
            // Demi-soleil posé sur l'horizon, rayons au-dessus
            drawArc(if (shadow) Brush.linearGradient(listOf(SHADOW, SHADOW)) else Brush.verticalGradient(listOf(SUN_IN, SUN_OUT),
                startY = (horizon - 0.2f) * s, endY = horizon * s),
                startAngle = 180f, sweepAngle = 180f, useCenter = true, topLeft = p(0.3f, horizon - 0.2f), size = Size(0.4f * s, 0.4f * s))
            for (i in 0..4) {
                val a = PI.toFloat() * (1f + i / 4f)
                drawLine(c(SUN_OUT), Offset(0.5f * s + cos(a) * 0.27f * s, horizon * s + sin(a) * 0.27f * s),
                    Offset(0.5f * s + cos(a) * 0.35f * s, horizon * s + sin(a) * 0.35f * s), strokeWidth = s * 0.055f, cap = StrokeCap.Round)
            }
            drawLine(c(Color.White), p(0.1f, horizon), p(0.9f, horizon), strokeWidth = s * 0.06f, cap = StrokeCap.Round)
            // Flèche : vers le haut au lever, vers le bas au coucher
            val up = g == Glyph.SUNRISE
            val tip = if (up) 0.80f else 0.95f
            val base = if (up) 0.95f else 0.80f
            val arrow = Path().apply { moveTo(0.42f * s, base * s); lineTo(0.5f * s, tip * s); lineTo(0.58f * s, base * s) }
            drawPath(arrow, c(Color.White), style = Stroke(width = s * 0.055f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        Glyph.HOT, Glyph.COLD -> {
            val fill = c(if (g == Glyph.HOT) Color(0xFFFF5A36) else Color(0xFF5AC8FA))
            drawRoundRect(c(Color.White), topLeft = p(0.41f, 0.1f), size = Size(0.18f * s, 0.62f * s), cornerRadius = CornerRadius(0.09f * s))
            drawCircle(c(Color.White), 0.17f * s, p(0.5f, 0.74f))
            drawCircle(fill, 0.12f * s, p(0.5f, 0.74f))
            val level = if (g == Glyph.HOT) 0.2f else 0.5f
            drawRoundRect(fill, topLeft = p(0.455f, level), size = Size(0.09f * s, (0.72f - level) * s), cornerRadius = CornerRadius(0.045f * s))
        }
        Glyph.ICE -> flake(p(0.5f, 0.5f), s * 0.34f, c(ICE_BLUE), s, branches = true)
        Glyph.PIN -> {
            val pin = Path().apply {
                addOval(androidx.compose.ui.geometry.Rect(p(0.24f, 0.08f), Size(0.52f * s, 0.52f * s)))
                val tri = Path().apply { moveTo(0.27f * s, 0.43f * s); lineTo(0.5f * s, 0.92f * s); lineTo(0.73f * s, 0.43f * s); close() }
                op(this, tri, PathOperation.Union)
            }
            drawPath(pin, c(Color(0xFFFF453A)))
            if (!shadow) drawCircle(Color.White, 0.1f * s, p(0.5f, 0.34f))
        }
        Glyph.WAVES -> {
            val st = Stroke(width = s * 0.07f, cap = StrokeCap.Round)
            listOf(0.42f, 0.64f).forEach { y ->
                val w = Path().apply {
                    moveTo(0.1f * s, y * s)
                    for (i in 0 until 4) {
                        val x0 = 0.1f + i * 0.2f
                        quadraticTo((x0 + 0.05f) * s, (y - 0.08f) * s, (x0 + 0.1f) * s, y * s)
                        quadraticTo((x0 + 0.15f) * s, (y + 0.08f) * s, (x0 + 0.2f) * s, y * s)
                    }
                }
                drawPath(w, c(DROP), style = st)
            }
        }
        Glyph.FIRE -> {
            val flame = Path().apply {
                moveTo(0.5f * s, 0.06f * s)
                cubicTo(0.62f * s, 0.28f * s, 0.84f * s, 0.42f * s, 0.8f * s, 0.66f * s)
                cubicTo(0.76f * s, 0.86f * s, 0.62f * s, 0.94f * s, 0.5f * s, 0.94f * s)
                cubicTo(0.34f * s, 0.94f * s, 0.2f * s, 0.84f * s, 0.2f * s, 0.64f * s)
                cubicTo(0.2f * s, 0.5f * s, 0.3f * s, 0.42f * s, 0.34f * s, 0.32f * s)
                cubicTo(0.4f * s, 0.42f * s, 0.44f * s, 0.46f * s, 0.46f * s, 0.46f * s)
                cubicTo(0.48f * s, 0.32f * s, 0.48f * s, 0.18f * s, 0.5f * s, 0.06f * s)
                close()
            }
            drawPath(flame, if (shadow) Brush.linearGradient(listOf(SHADOW, SHADOW))
                else Brush.verticalGradient(listOf(Color(0xFFFFB340), Color(0xFFFF3B30)), startY = 0.06f * s, endY = 0.94f * s))
            if (!shadow) drawOval(Color(0xFFFFE27A), topLeft = p(0.4f, 0.62f), size = Size(0.2f * s, 0.28f * s))
        }
        Glyph.MOUNTAIN -> {
            val m = Path().apply { moveTo(0.06f * s, 0.86f * s); lineTo(0.42f * s, 0.2f * s); lineTo(0.78f * s, 0.86f * s); close() }
            val m2 = Path().apply { moveTo(0.46f * s, 0.86f * s); lineTo(0.68f * s, 0.44f * s); lineTo(0.94f * s, 0.86f * s); close() }
            drawPath(m2, c(Color(0xFF8E9AAB)))
            drawPath(m, c(Color(0xFFB4BECB)))
            if (!shadow) {
                val cap = Path().apply {
                    moveTo(0.42f * s, 0.2f * s); lineTo(0.55f * s, 0.44f * s); lineTo(0.47f * s, 0.4f * s)
                    lineTo(0.41f * s, 0.46f * s); lineTo(0.35f * s, 0.4f * s); lineTo(0.29f * s, 0.44f * s); close()
                }
                drawPath(cap, Color.White)
            }
        }
        Glyph.WARNING -> {
            val tri = Path().apply { moveTo(0.5f * s, 0.1f * s); lineTo(0.92f * s, 0.86f * s); lineTo(0.08f * s, 0.86f * s); close() }
            drawPath(tri, c(Color(0xFFFFCC00)), style = androidx.compose.ui.graphics.drawscope.Fill)
            drawPath(tri, c(Color(0xFFFFCC00)), style = Stroke(width = s * 0.08f, join = StrokeJoin.Round))
            if (!shadow) {
                drawLine(Color(0xFF3A3A3C), p(0.5f, 0.36f), p(0.5f, 0.6f), strokeWidth = s * 0.08f, cap = StrokeCap.Round)
                drawCircle(Color(0xFF3A3A3C), 0.045f * s, p(0.5f, 0.74f))
            }
        }
    }
}

private fun DrawScope.sun(center: Offset, r: Float, span: Float, shadow: Boolean,
                          inner: Color = SUN_IN, outer: Color = SUN_OUT) {
    val ray = if (shadow) SHADOW else outer
    for (i in 0 until 8) {
        val a = i * PI.toFloat() / 4
        drawLine(ray, Offset(center.x + cos(a) * r * 1.4f, center.y + sin(a) * r * 1.4f),
            Offset(center.x + cos(a) * r * 1.85f, center.y + sin(a) * r * 1.85f), strokeWidth = r * 0.28f, cap = StrokeCap.Round)
    }
    if (shadow) drawCircle(SHADOW, r, center)
    else drawCircle(Brush.radialGradient(listOf(inner, outer), center = Offset(center.x - r * 0.3f, center.y - r * 0.3f), radius = r * 1.4f), r, center)
}

private fun DrawScope.crescent(center: Offset, r: Float, color: Color) {
    val disk = Path().apply { addOval(androidx.compose.ui.geometry.Rect(center, r)) }
    val bite = Path().apply { addOval(androidx.compose.ui.geometry.Rect(Offset(center.x + r * 0.5f, center.y - r * 0.35f), r * 0.85f)) }
    drawPath(Path().apply { op(disk, bite, PathOperation.Difference) }, color)
}

/** Nuage centré en ([cx], [cy]) (fractions), de largeur [w] (fraction de [s]). */
private fun DrawScope.cloud(cx: Float, cy: Float, w: Float, s: Float, shadow: Boolean, dark: Boolean = false) {
    val x = cx * s
    val y = cy * s
    val ww = w * s
    val path = Path().apply {
        addOval(androidx.compose.ui.geometry.Rect(Offset(x - 0.25f * ww, y + 0.05f * ww), 0.2f * ww))
        addOval(androidx.compose.ui.geometry.Rect(Offset(x - 0.02f * ww, y - 0.12f * ww), 0.28f * ww))
        addOval(androidx.compose.ui.geometry.Rect(Offset(x + 0.25f * ww, y + 0.05f * ww), 0.2f * ww))
        addRoundRect(RoundRect(x - 0.45f * ww, y + 0.02f * ww, x + 0.45f * ww, y + 0.25f * ww, CornerRadius(0.12f * ww)))
    }
    val brush = when {
        shadow -> Brush.linearGradient(listOf(SHADOW, SHADOW))
        dark -> Brush.verticalGradient(listOf(DARK_TOP, DARK_BOTTOM), startY = y - 0.4f * ww, endY = y + 0.25f * ww)
        else -> Brush.verticalGradient(listOf(CLOUD_TOP, CLOUD_BOTTOM), startY = y - 0.4f * ww, endY = y + 0.25f * ww)
    }
    drawPath(path, brush)
}

/** Flocon : 3 traits croisés (6 branches), avec petites ramures si [branches]. */
private fun DrawScope.flake(center: Offset, r: Float, color: Color, s: Float, branches: Boolean = false) {
    val w = if (branches) s * 0.06f else s * 0.032f
    for (i in 0 until 3) {
        val a = i * PI.toFloat() / 3 + PI.toFloat() / 2
        val dx = cos(a) * r
        val dy = sin(a) * r
        drawLine(color, Offset(center.x - dx, center.y - dy), Offset(center.x + dx, center.y + dy), strokeWidth = w, cap = StrokeCap.Round)
        if (branches) for (sign in listOf(-1f, 1f)) {
            val bx = center.x + sign * dx * 0.6f
            val by = center.y + sign * dy * 0.6f
            for (side in listOf(-1f, 1f)) {
                val b = a + side * PI.toFloat() / 4
                drawLine(color, Offset(bx, by), Offset(bx + sign * cos(b) * r * 0.32f, by + sign * sin(b) * r * 0.32f), strokeWidth = w * 0.8f, cap = StrokeCap.Round)
            }
        }
    }
}

/** Phase de la Lune : face sombre, partie éclairée bornée par la ligne d'ombre (ellipse). */
fun DrawScope.drawMoonPhase(phase: Double, fraction: Double) {
    val s = minOf(size.width, size.height)
    val r = s * 0.42f
    val c = Offset(size.width / 2, size.height / 2)
    drawCircle(Color(0x33000000), r, Offset(c.x, c.y + s * 0.03f))
    drawCircle(Color(0xFF3B4150), r, c)
    val waxing = phase < 0.5
    // Moitié éclairée (droite si croissante), puis ajout ou retrait de l'ellipse de la ligne d'ombre
    val half = Path().apply {
        addArc(androidx.compose.ui.geometry.Rect(c, r), if (waxing) -90f else 90f, 180f)
        close()
    }
    val a = (r * abs(2 * fraction - 1)).toFloat()
    val ellipse = Path().apply { addOval(androidx.compose.ui.geometry.Rect(c.x - a, c.y - r, c.x + a, c.y + r)) }
    val lit = Path().apply { op(half, ellipse, if (fraction >= 0.5) PathOperation.Union else PathOperation.Difference) }
    drawPath(lit, Brush.radialGradient(listOf(Color(0xFFFBF8EA), Color(0xFFE3DCC0)), center = c, radius = r))
}
