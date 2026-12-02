package app.nuage.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import app.nuage.data.Forecast
import app.nuage.data.WeatherCodes
import java.time.LocalDateTime
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

/** Ambiance du ciel : moment de la journée et temps qu'il fait. */
data class SkyMood(val kind: WeatherCodes.Kind, val phase: Phase) {
    enum class Phase { DAY, GOLDEN, NIGHT }
}

fun moodOf(f: Forecast?): SkyMood {
    if (f == null) return SkyMood(WeatherCodes.Kind.CLOUDY, SkyMood.Phase.DAY)
    val c = f.current
    val today = f.daily.firstOrNull { it.date == c.time.toLocalDate() }
    fun near(t: LocalDateTime?) = t != null && abs(java.time.Duration.between(t, c.time).toMinutes()) <= 50
    val phase = when {
        near(today?.sunrise) || near(today?.sunset) -> SkyMood.Phase.GOLDEN
        c.isDay -> SkyMood.Phase.DAY
        else -> SkyMood.Phase.NIGHT
    }
    return SkyMood(WeatherCodes.kind(c.code), phase)
}

/** Dégradé du ciel (haut → bas). */
fun skyGradient(m: SkyMood): List<Color> {
    val k = m.kind
    val grey = k in setOf(WeatherCodes.Kind.CLOUDY, WeatherCodes.Kind.FOG, WeatherCodes.Kind.DRIZZLE, WeatherCodes.Kind.RAIN,
        WeatherCodes.Kind.SHOWERS, WeatherCodes.Kind.FREEZING, WeatherCodes.Kind.SNOW)
    return when {
        k == WeatherCodes.Kind.STORM -> listOf(Color(0xFF2C2A3E), Color(0xFF3D3852), Color(0xFF1A1824))
        m.phase == SkyMood.Phase.NIGHT && grey -> listOf(Color(0xFF1C2330), Color(0xFF2A3342), Color(0xFF151A23))
        m.phase == SkyMood.Phase.NIGHT -> listOf(Color(0xFF0B1230), Color(0xFF1A2550), Color(0xFF2B3466))
        m.phase == SkyMood.Phase.GOLDEN && !grey -> listOf(Color(0xFF3B4E8C), Color(0xFFB0679A), Color(0xFFF2A066))
        m.phase == SkyMood.Phase.GOLDEN -> listOf(Color(0xFF4A5470), Color(0xFF8C7484), Color(0xFFB99382))
        k == WeatherCodes.Kind.SNOW -> listOf(Color(0xFF7D93AD), Color(0xFF9DB0C6), Color(0xFFC3D0DE))
        grey -> listOf(Color(0xFF55687F), Color(0xFF71849A), Color(0xFF8A9BAE))
        k == WeatherCodes.Kind.PARTLY -> listOf(Color(0xFF2E6CB5), Color(0xFF4F8FD3), Color(0xFF80B4E6))
        else -> listOf(Color(0xFF1F63C2), Color(0xFF3D86DA), Color(0xFF6FAFEC))
    }
}

/**
 * Ciel animé : nuages qui dérivent, pluie, neige, étoiles, éclairs. Rien n'est calculé quand
 * l'écran n'est pas affiché (les animations Compose s'arrêtent avec lui).
 */
@Composable
fun SkyBackground(mood: SkyMood, modifier: Modifier = Modifier, animated: Boolean = true) {
    val colors = skyGradient(mood)
    // Ciel figé (cartes de la liste des villes) : aucune animation, aucun calcul en continu
    val t = if (!animated) 0.35f else {
        val v by rememberInfiniteTransition(label = "sky").animateFloat(
            initialValue = 0f, targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(60_000, easing = LinearEasing), RepeatMode.Restart), label = "t",
        )
        v
    }
    // Positions des particules tirées une seule fois
    val seeds = remember { List(90) { Triple(Random.nextFloat(), Random.nextFloat(), Random.nextFloat()) } }
    Box(modifier.fillMaxSize().background(Brush.verticalGradient(colors))) {
        Canvas(Modifier.fillMaxSize()) { skyLayers(mood, seeds, t) }
    }
}

/**
 * Couches du ciel (étoiles, soleil, nuages, pluie…) par-dessus le dégradé. Partagées avec le
 * fond d'écran. [sun] : position du soleil (sinon un halo fixe en haut à droite) ;
 * [rainCount] : nombre de gouttes (selon l'intensité de la pluie).
 */
internal fun DrawScope.skyLayers(
    mood: SkyMood, seeds: List<Triple<Float, Float, Float>>, t: Float,
    sun: Offset? = null, rainCount: Int? = null, starsFrac: Float = 0.6f,
) {
    val k = mood.kind
    if (mood.phase == SkyMood.Phase.NIGHT && k in setOf(WeatherCodes.Kind.CLEAR, WeatherCodes.Kind.PARTLY)) stars(seeds, t, starsFrac)
    if (k in setOf(WeatherCodes.Kind.CLEAR, WeatherCodes.Kind.PARTLY) && mood.phase != SkyMood.Phase.NIGHT) {
        if (sun != null) sunDisk(sun, t, golden = mood.phase == SkyMood.Phase.GOLDEN, veiled = k == WeatherCodes.Kind.PARTLY)
        else if (k == WeatherCodes.Kind.CLEAR) sunGlow(t)
    }
    val cloudAlpha = when (k) {
        WeatherCodes.Kind.CLEAR -> 0f
        WeatherCodes.Kind.PARTLY -> 0.20f
        WeatherCodes.Kind.FOG -> 0.30f
        else -> 0.16f
    }
    if (cloudAlpha > 0f) clouds(t, cloudAlpha, if (mood.phase == SkyMood.Phase.NIGHT) Color(0xFFB8C4D8) else Color.White)
    when (k) {
        WeatherCodes.Kind.FOG -> mist(t)
        WeatherCodes.Kind.DRIZZLE -> rain(seeds, t, 0.45f, rainCount ?: 40)
        WeatherCodes.Kind.RAIN, WeatherCodes.Kind.SHOWERS, WeatherCodes.Kind.FREEZING -> rain(seeds, t, 0.6f, rainCount ?: 80)
        WeatherCodes.Kind.STORM -> { rain(seeds, t, 0.6f, rainCount ?: 80); lightning(t) }
        WeatherCodes.Kind.SNOW -> snow(seeds, t)
        else -> Unit
    }
}

/** Soleil à sa place dans le ciel : halo large, puis disque doux (voilé s'il y a des nuages). */
private fun DrawScope.sunDisk(c: Offset, t: Float, golden: Boolean, veiled: Boolean) {
    val pulse = 1f + 0.03f * sin(t * 2 * PI.toFloat() * 6)
    val glow = if (golden) Color(0xFFFFC27A) else Color(0xFFFFF3C4)
    val r = size.width * 0.6f * pulse
    drawCircle(Brush.radialGradient(listOf(glow.copy(alpha = if (veiled) 0.30f else 0.45f), glow.copy(alpha = 0f)), center = c, radius = r), radius = r, center = c)
    val d = size.width * 0.075f
    drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = if (veiled) 0.7f else 0.95f), glow.copy(alpha = if (veiled) 0.4f else 0.8f), glow.copy(alpha = 0f)),
        center = c, radius = d * 1.6f), radius = d * 1.6f, center = c)
}

private fun DrawScope.stars(seeds: List<Triple<Float, Float, Float>>, t: Float, frac: Float) {
    seeds.take(70).forEachIndexed { i, (x, y, s) ->
        val twinkle = 0.35f + 0.65f * (0.5f + 0.5f * sin((t * 40 + i) * 2 * PI.toFloat() * (0.3f + s)))
        drawCircle(Color.White.copy(alpha = 0.55f * twinkle), radius = 1.2f + s * 1.8f, center = Offset(x * size.width, y * size.height * frac))
    }
}

private fun DrawScope.sunGlow(t: Float) {
    val pulse = 1f + 0.04f * sin(t * 2 * PI.toFloat() * 6)
    val c = Offset(size.width * 0.82f, size.height * 0.08f)
    drawCircle(Brush.radialGradient(listOf(Color(0x66FFF3C4), Color(0x00FFF3C4)), center = c, radius = size.width * 0.55f * pulse),
        radius = size.width * 0.55f * pulse, center = c)
}

private fun DrawScope.clouds(t: Float, alpha: Float, tint: Color) {
    // Quelques nappes floues qui traversent lentement l'écran, à des vitesses différentes
    listOf(Triple(0.10f, 0.35f, 1f), Triple(0.22f, 0.55f, 0.6f), Triple(0.05f, 0.75f, 0.8f), Triple(0.30f, 0.15f, 0.45f)).forEach { (y, w, speed) ->
        val width = size.width * (0.9f + w)
        val x = ((t * speed * 2f + w) % 1f) * (size.width + width) - width
        val center = Offset(x + width / 2, size.height * y)
        drawOval(Brush.radialGradient(listOf(tint.copy(alpha = alpha), tint.copy(alpha = 0f)), center = center, radius = width / 2),
            topLeft = Offset(x, center.y - width * 0.18f), size = Size(width, width * 0.36f))
    }
}

private fun DrawScope.rain(seeds: List<Triple<Float, Float, Float>>, t: Float, alpha: Float, count: Int) {
    val len = size.height * 0.035f
    // Gouttes regroupées en 3 niveaux de transparence : 3 dessins au lieu d'un par goutte
    // (même rendu, beaucoup moins de travail par image)
    val groups = List(3) { ArrayList<Offset>(count * 2 / 3 + 2) }
    seeds.take(count).forEach { (x, y, s) ->
        val speed = 18f + s * 10f
        val yy = ((y + t * speed) % 1f) * (size.height + len) - len
        val xx = x * size.width - (yy / size.height) * 30f
        val g = groups[(s * 3).toInt().coerceIn(0, 2)]
        g += Offset(xx, yy)
        g += Offset(xx - 4f, yy + len)
    }
    groups.forEachIndexed { i, pts ->
        if (pts.isNotEmpty()) drawPoints(pts, androidx.compose.ui.graphics.PointMode.Lines,
            Color(0xFFCFE3FF).copy(alpha = alpha * (0.5f + (i + 0.5f) / 3f * 0.5f)), strokeWidth = 1.6f, cap = StrokeCap.Round)
    }
}

private fun DrawScope.snow(seeds: List<Triple<Float, Float, Float>>, t: Float) {
    seeds.take(70).forEachIndexed { i, (x, y, s) ->
        val speed = 3f + s * 3f
        val yy = ((y + t * speed) % 1f) * size.height
        val xx = x * size.width + sin((t * 30 + i) * 2 * PI.toFloat() * 0.2f) * 14f
        drawCircle(Color.White.copy(alpha = 0.55f + 0.35f * s), radius = 2f + s * 3f, center = Offset(xx, yy))
    }
}

/** Brouillard : longues nappes horizontales qui glissent lentement, à plusieurs hauteurs. */
private fun DrawScope.mist(t: Float) {
    listOf(0.30f to 0.6f, 0.48f to -0.4f, 0.64f to 0.5f, 0.80f to -0.3f, 0.92f to 0.35f).forEachIndexed { i, (y, speed) ->
        val w = size.width * 1.8f
        val x = (((t * speed * 3f) + i * 0.27f) % 1f + 1f) % 1f * (size.width + w) - w
        val cy = size.height * y
        val h = size.height * 0.16f
        drawOval(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.22f), Color.White.copy(alpha = 0f)),
            center = Offset(x + w / 2, cy), radius = w / 2), topLeft = Offset(x, cy - h / 2), size = Size(w, h))
    }
}

private fun DrawScope.lightning(t: Float) {
    // Un éclair bref toutes les ~12 s
    val phase = (t * 5f) % 1f
    if (phase in 0.40f..0.43f || phase in 0.45f..0.46f) drawRect(Color.White.copy(alpha = 0.18f))
}
