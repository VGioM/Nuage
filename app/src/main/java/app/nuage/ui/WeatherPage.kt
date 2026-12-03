package app.nuage.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Grass
import androidx.compose.material.icons.rounded.Masks
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.Umbrella
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.WbTwilight
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nuage.data.Alerts
import app.nuage.data.DayWeather
import app.nuage.data.Forecast
import app.nuage.data.HourWeather
import app.nuage.data.LocationProblem
import app.nuage.data.Place
import app.nuage.data.PlaceWeather
import app.nuage.data.WeatherAlert
import app.nuage.data.WeatherCodes
import app.nuage.data.windDirectionLabel
import app.nuage.data.AirQuality
import app.nuage.data.Moon
import app.nuage.data.Pollen
import app.nuage.data.Texts
import app.nuage.data.Units
import app.nuage.data.Vigilance
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sin

private val White = Color.White
private val Dim = Color.White.copy(alpha = 0.68f)
private val Faint = Color.White.copy(alpha = 0.18f)
private val Glass = Color(0x2E0A1A2E)
private val Blue = Color(0xFF8FD0FF)
private val hm = DateTimeFormatter.ofPattern("HH:mm")

/** Couleur d'une température, du froid (violet, bleu) au chaud (orange, rouge). */
fun tempColor(t: Double): Color {
    val stops = listOf(-10.0 to Color(0xFF8E7CFF), 0.0 to Color(0xFF5AB4FF), 10.0 to Color(0xFF5FE0D0),
        16.0 to Color(0xFF9BE57A), 22.0 to Color(0xFFF7D64A), 28.0 to Color(0xFFFF9F43), 35.0 to Color(0xFFFF5A4E))
    if (t <= stops.first().first) return stops.first().second
    if (t >= stops.last().first) return stops.last().second
    val i = stops.indexOfFirst { it.first >= t } - 1
    val (t0, c0) = stops[i]
    val (t1, c1) = stops[i + 1]
    val f = ((t - t0) / (t1 - t0)).toFloat()
    return Color(c0.red + (c1.red - c0.red) * f, c0.green + (c1.green - c0.green) * f, c0.blue + (c1.blue - c0.blue) * f)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WeatherPage(
    place: Place,
    weather: PlaceWeather?,
    locating: Boolean,
    problem: LocationProblem?,
    onRefresh: () -> Unit,
    onFixLocation: (LocationProblem) -> Unit,
    onOpenDay: (java.time.LocalDate) -> Unit,
    onOpenRadar: () -> Unit,
    bottomPadding: Dp,
) {
    val f = weather?.forecast
    // Recherche GPS en arrière-plan : pas de roue qui tourne si la météo est déjà affichée
    val refreshing = weather?.loading == true || (place.isCurrent && locating && f == null)
    val pullState = rememberPullToRefreshState()
    val list = rememberLazyListState()
    // Défilement du grand en-tête (0 = déplié, 1 = replié)
    val collapse by remember {
        derivedStateOf { if (list.firstVisibleItemIndex > 0) 1f else (list.firstVisibleItemScrollOffset / 420f).coerceIn(0f, 1f) }
    }
    Box(Modifier.fillMaxSize()) {
        PullToRefreshBox(
            isRefreshing = refreshing, onRefresh = onRefresh, state = pullState, modifier = Modifier.fillMaxSize(),
            indicator = {
                PullToRefreshDefaults.Indicator(state = pullState, isRefreshing = refreshing,
                    modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 70.dp))
            },
        ) {
            LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(bottom = bottomPadding + 16.dp)) {
                item { BigHeader(place, f, collapse) }
                if (place.isCurrent && problem != null) item { ProblemCard(problem, hasWeather = f != null, onFixLocation) }
                if (f == null) {
                    item {
                        Column(Modifier.fillMaxWidth().padding(40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            when {
                                weather?.error != null -> {
                                    Text(weather.error, color = White, fontSize = 16.sp, textAlign = TextAlign.Center)
                                    TextButton(onClick = onRefresh) { Text("Réessayer", color = White, fontWeight = FontWeight.SemiBold) }
                                }
                                problem == null -> {
                                    CircularProgressIndicator(color = White, strokeWidth = 2.dp)
                                    if (place.isCurrent) Text("Recherche de ta position…", color = Dim, fontSize = 14.sp, modifier = Modifier.padding(top = 10.dp))
                                }
                            }
                        }
                    }
                    return@LazyColumn
                }
                weather.vigilances?.takeIf { it.isNotEmpty() }?.let { v -> item { VigilanceCard(v) } }
                val alerts = Alerts.upcoming(f)
                if (alerts.isNotEmpty()) item { AlertsCard(alerts) }
                item { HourlyCard(f) }
                if (f.nextHours.any { it.precipitation >= 0.1 } || f.current.precipitation >= 0.1) item { RainCard(f) }
                item { RadarCard(onOpenRadar) }
                item { DailyCard(f, onOpenDay) }
                item { TileGrid(f, weather.air) }
                item { MoonCard(place, f) }
                item {
                    Text("Prévisions et air Open-Meteo · lieux OpenStreetMap · vigilances MeteoAlarm" + (weather.error?.let { " · $it" } ?: ""), color = Dim, fontSize = 11.sp,
                        modifier = Modifier.fillMaxWidth().padding(16.dp), textAlign = TextAlign.Center)
                }
            }
        }
        // En-tête compact qui apparaît quand on fait défiler (ville · température · temps)
        if (f != null && collapse > 0.85f) {
            // Bandeau à la couleur du haut du ciel : le contenu qui défile passe dessous sans se mélanger au texte
            val top = skyGradient(moodOf(f)).first()
            Column(Modifier.fillMaxWidth().alpha(((collapse - 0.85f) / 0.15f).coerceIn(0f, 1f))
                .background(Brush.verticalGradient(0f to top, 0.78f to top, 1f to top.copy(alpha = 0f)))
                .statusBarsPadding().padding(top = 8.dp, bottom = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Text(place.name, color = White, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${Units.temp(f.current.temperature)}  |  ${WeatherCodes.label(f.current.code)}", color = Dim, fontSize = 15.sp)
            }
        }
    }
}

@Composable
private fun BigHeader(place: Place, f: Forecast?, collapse: Float) {
    val today = f?.let { fc -> fc.daily.firstOrNull { it.date == fc.current.time.toLocalDate() } }
    Column(
        Modifier.fillMaxWidth().statusBarsPadding().padding(top = 36.dp, bottom = 28.dp).alpha(1f - collapse),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (place.isCurrent && place.name != Place.CURRENT_LABEL) Text("MA POSITION", color = Dim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.5.sp)
        Text(place.name, color = White, fontSize = 34.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 24.dp))
        if (f == null) return@Column
        Text(Units.temp(f.current.temperature), color = White, fontSize = 102.sp, fontWeight = FontWeight.Thin, modifier = Modifier.offset(x = 12.dp))
        Text(WeatherCodes.label(f.current.code), color = Dim, fontSize = 20.sp, fontWeight = FontWeight.Medium)
        if (today != null) Text("Max. ${Units.temp(today.max)}  Min. ${Units.temp(today.min)}", color = White, fontSize = 19.sp,
            fontWeight = FontWeight.Medium, modifier = Modifier.padding(top = 2.dp))
    }
}

@Composable
private fun GlassCard(title: String?, icon: ImageVector?, content: @Composable () -> Unit) {
    Column(
        Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Glass)
            .border(0.5.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(18.dp)).padding(14.dp),
    ) {
        if (title != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (icon != null) Icon(icon, null, tint = Dim, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(6.dp))
                Text(title.uppercase(), color = Dim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.6.sp)
            }
            Spacer(Modifier.height(10.dp))
        }
        content()
    }
}

@Composable
private fun ProblemCard(problem: LocationProblem, hasWeather: Boolean, onFix: (LocationProblem) -> Unit) {
    val (text, action) = when (problem) {
        LocationProblem.DISABLED -> "La localisation du téléphone est coupée." to "Activer la localisation"
        LocationProblem.NO_PERMISSION -> "Nuage n'a pas accès à la position." to "Autoriser"
        LocationProblem.NOT_FOUND -> ("Position introuvable pour l'instant : sans carte SIM ni position par réseau, le GPS seul peut mettre " +
            "plusieurs minutes, surtout à l'intérieur. Essaie près d'une fenêtre.") to "Réessayer"
    }
    GlassCard(if (hasWeather) "Dernière position connue" else "Position", Icons.Rounded.Warning) {
        Text(text, color = White, fontSize = 15.sp)
        TextButton(onClick = { onFix(problem) }) { Text(action, color = Blue, fontWeight = FontWeight.SemiBold) }
    }
}

@Composable
private fun AlertsCard(alerts: List<WeatherAlert>) {
    GlassCard("Alertes (d'après les prévisions)", Icons.Rounded.Warning) {
        alerts.forEachIndexed { i, a ->
            if (i > 0) Box(Modifier.fillMaxWidth().padding(vertical = 8.dp).height(0.5.dp).background(Faint))
            Row(verticalAlignment = Alignment.CenterVertically) {
                GlyphIcon(Glyph.alert(a), 22.dp)
                Spacer(Modifier.width(8.dp))
                Text(a.title, color = White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }
            Text(a.detail, color = Dim, fontSize = 14.sp)
        }
    }
}

/** Une case de la frise horaire : une heure, ou un lever/coucher de soleil glissé entre deux heures. */
private sealed interface HourItem { val time: LocalDateTime }
private data class HourSlot(val h: HourWeather, override val time: LocalDateTime = h.time) : HourItem
private data class SunSlot(override val time: LocalDateTime, val sunrise: Boolean) : HourItem

@Composable
private fun HourlyCard(f: Forecast) {
    val start = f.current.time.withMinute(0)
    val items = remember(f) {
        val hours = f.hourly.filter { !it.time.isBefore(start) }.take(25).map { HourSlot(it) }
        val sun = f.daily.flatMap { d -> listOfNotNull(d.sunrise?.let { SunSlot(it, true) }, d.sunset?.let { SunSlot(it, false) }) }
            .filter { it.time.isAfter(f.current.time) && it.time.isBefore(start.plusHours(25)) }
        (hours + sun).sortedBy { it.time }
    }
    GlassCard(null, null) {
        Text(Texts.nextHours(f), color = White, fontSize = 15.sp)
        Box(Modifier.fillMaxWidth().padding(vertical = 10.dp).height(0.5.dp).background(Faint))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(items.size) { i ->
                when (val c = items[i]) {
                    is HourSlot -> HourCell(c.h, isNow = c.h.time == start)
                    is SunSlot -> SunCell(c.time, c.sunrise)
                }
            }
        }
    }
}

@Composable
private fun HourCell(h: HourWeather, isNow: Boolean) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(52.dp)) {
        Text(if (isNow) "Maint." else "${h.time.hour} h", color = White, fontSize = 14.sp, fontWeight = if (isNow) FontWeight.Bold else FontWeight.Medium)
        Box(Modifier.height(46.dp), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                GlyphIcon(Glyph.weather(h.code, h.isDay), 28.dp)
                if (h.precipProbability >= 20) Text("${h.precipProbability} %", color = Blue, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        Text(Units.temp(h.temperature), color = White, fontSize = 18.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun SunCell(t: LocalDateTime, sunrise: Boolean) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(52.dp)) {
        Text(t.format(hm), color = White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        Box(Modifier.height(46.dp), contentAlignment = Alignment.Center) { GlyphIcon(if (sunrise) Glyph.SUNRISE else Glyph.SUNSET, 28.dp) }
        Text(if (sunrise) "Lever" else "Coucher", color = White, fontSize = 13.sp)
    }
}

/** Pluie des deux prochaines heures, au quart d'heure (une seule série ; toucher une barre pour sa valeur). */
@Composable
private fun RainCard(f: Forecast) {
    val q = f.nextHours.filter { !it.time.isBefore(f.current.time.minusMinutes(14)) }.take(8)
    if (q.isEmpty()) return
    GlassCard("Pluie dans les 2 heures", Icons.Rounded.Umbrella) {
        val first = q.firstOrNull { it.precipitation >= 0.1 }
        val raining = f.current.precipitation >= 0.1
        Text(when {
            raining && q.all { it.precipitation >= 0.1 } -> "Il pleut, et ça continue au moins 2 h."
            raining -> "Il pleut ; fin vers ${q.first { it.precipitation < 0.1 }.time.format(hm)}."
            first != null -> "Pluie vers ${first.time.format(hm)}."
            else -> "Pas de pluie dans les 2 prochaines heures."
        }, color = White, fontSize = 16.sp, fontWeight = FontWeight.Medium)
        val max = q.maxOf { it.precipitation }.coerceAtLeast(0.5)
        var selected by remember(q) { mutableIntStateOf(q.indices.maxBy { q[it].precipitation }) }
        Spacer(Modifier.height(8.dp))
        Text("${q[selected].time.format(hm)} : ${Units.precip(q[selected].precipitation)}", color = Dim, fontSize = 12.sp)
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth().height(64.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            q.forEachIndexed { i, r ->
                Box(Modifier.weight(1f).fillMaxHeight().clickable { selected = i }, contentAlignment = Alignment.BottomCenter) {
                    Box(Modifier.fillMaxWidth().fillMaxHeight((r.precipitation / max).toFloat().coerceIn(if (r.precipitation > 0) 0.08f else 0f, 1f))
                        .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                        .background(Blue.copy(alpha = if (i == selected) 1f else 0.6f)))
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Faint))
        BoxWithConstraints(Modifier.fillMaxWidth().height(16.dp).padding(top = 2.dp)) {
            val cell = (maxWidth - 2.dp * (q.size - 1)) / q.size
            q.indices.filter { it % 2 == 0 }.forEach { i ->
                Text(q[i].time.format(hm), color = Dim, fontSize = 10.sp, textAlign = TextAlign.Center,
                    modifier = Modifier.width(44.dp).offset(x = (cell + 2.dp) * i + cell / 2 - 22.dp))
            }
        }
    }
}

/** 10 jours : barre de l'écart min–max, colorée selon la température, sur l'échelle de toute la période. */
@Composable
private fun DailyCard(f: Forecast, onOpenDay: (java.time.LocalDate) -> Unit) {
    val days = f.daily
    if (days.isEmpty()) return
    val lo = days.minOf { it.min }
    val hi = days.maxOf { it.max }
    GlassCard("Prévisions sur ${days.size} jours", Icons.Rounded.CalendarMonth) {
        days.forEachIndexed { i, d ->
            if (i > 0) Box(Modifier.fillMaxWidth().height(0.5.dp).background(Faint))
            Box(Modifier.clickable { onOpenDay(d.date) }) {
                DayRow(d, if (d.date == f.current.time.toLocalDate()) f.current.temperature else null, lo, hi)
            }
        }
        Text("Touche un jour pour voir son détail heure par heure.", color = Dim, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
    }
}

@Composable
private fun DayRow(d: DayWeather, now: Double?, lo: Double, hi: Double) {
    val locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
    val name = if (now != null) "Auj." else d.date.dayOfWeek.getDisplayName(TextStyle.SHORT, locale).replaceFirstChar { it.uppercase() }
    Row(Modifier.fillMaxWidth().height(50.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(name, color = White, fontSize = 17.sp, fontWeight = FontWeight.Medium, modifier = Modifier.width(56.dp))
        Column(Modifier.width(40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            GlyphIcon(Glyph.weather(d.code), 26.dp)
            if (d.precipProbability >= 30) Text("${d.precipProbability} %", color = Blue, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
        }
        Text(Units.temp(d.min), color = Dim, fontSize = 17.sp, modifier = Modifier.width(44.dp), textAlign = TextAlign.End)
        Canvas(Modifier.weight(1f).height(6.dp).padding(horizontal = 10.dp)) {
            val span = (hi - lo).coerceAtLeast(1.0)
            val r = size.height / 2
            drawRoundRect(Color.Black.copy(alpha = 0.22f), cornerRadius = CornerRadius(r))
            val x0 = ((d.min - lo) / span * size.width).toFloat()
            val x1 = ((d.max - lo) / span * size.width).toFloat().coerceAtLeast(x0 + size.height)
            drawRoundRect(Brush.horizontalGradient(listOf(tempColor(d.min), tempColor(d.max)), startX = x0, endX = x1),
                topLeft = Offset(x0, 0f), size = Size(x1 - x0, size.height), cornerRadius = CornerRadius(r))
            if (now != null) {
                val xn = ((now - lo) / span * size.width).toFloat().coerceIn(x0, x1)
                drawCircle(Color.Black.copy(alpha = 0.35f), radius = r + 2.5f, center = Offset(xn, r))
                drawCircle(Color.White, radius = r + 0.5f, center = Offset(xn, r))
            }
        }
        Text(Units.temp(d.max), color = White, fontSize = 17.sp, modifier = Modifier.width(44.dp))
    }
}

// ---------------------------------------------------------------- Tuiles

@Composable
private fun TileGrid(f: Forecast, air: AirQuality?) {
    val c = f.current
    val today = f.daily.firstOrNull { it.date == c.time.toLocalDate() }
    val tomorrow = f.daily.firstOrNull { it.date == c.time.toLocalDate().plusDays(1) }
    val tiles: List<@Composable (Modifier) -> Unit> = listOf(
        { m -> UvTile(c.uvIndex, today?.uvMax ?: c.uvIndex, m) },
        { m -> SunTile(f, m) },
        { m -> WindTile(c.windSpeed, c.windGusts, c.windDirection, m) },
        { m -> RainTodayTile(today, tomorrow, m) },
        { m -> FeelsTile(c.feelsLike, c.temperature, c.windSpeed, c.humidity, m) },
        { m -> HumidityTile(c.humidity, c.temperature, m) },
        { m -> AirTile(air, m) },
        { m -> PollenTile(air, m) },
        { m -> PressureTile(c.pressure, m) },
        { m -> VisibilityTile(c.visibilityKm, m) },
    )
    Column(Modifier.padding(horizontal = 10.dp)) {
        tiles.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth()) { row.forEach { tile -> tile(Modifier.weight(1f)) } }
        }
    }
}

@Composable
private fun Tile(title: String, icon: ImageVector, modifier: Modifier, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Column(
        modifier.padding(6.dp).aspectRatio(1f).clip(RoundedCornerShape(18.dp)).background(Glass)
            .border(0.5.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(18.dp)).padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = Dim, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(5.dp))
            Text(title.uppercase(), color = Dim, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        }
        Spacer(Modifier.height(6.dp))
        Column(Modifier.fillMaxSize(), content = content)
    }
}

@Composable
private fun BigValue(text: String) = Text(text, color = White, fontSize = 30.sp, fontWeight = FontWeight.Medium, maxLines = 1)

@Composable
private fun Note(text: String) = Text(text, color = White, fontSize = 13.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)

@Composable
private fun UvTile(now: Double, max: Double, modifier: Modifier) {
    val level = when {
        now < 3 -> "Faible"
        now < 6 -> "Modéré"
        now < 8 -> "Élevé"
        now < 11 -> "Très élevé"
        else -> "Extrême"
    }
    Tile("Indice UV", Icons.Rounded.WbSunny, modifier) {
        BigValue("${now.roundToInt()}")
        Text(level, color = White, fontSize = 18.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(8.dp))
        Canvas(Modifier.fillMaxWidth().height(6.dp)) {
            drawRoundRect(Brush.horizontalGradient(listOf(Color(0xFF6BD46B), Color(0xFFF7D64A), Color(0xFFFF9F43), Color(0xFFFF5A4E), Color(0xFFB76CFF))),
                cornerRadius = CornerRadius(size.height / 2))
            val x = (now / 11.0).toFloat().coerceIn(0f, 1f) * size.width
            drawCircle(Color.Black.copy(alpha = 0.4f), radius = size.height * 0.85f, center = Offset(x, size.height / 2))
            drawCircle(Color.White, radius = size.height * 0.6f, center = Offset(x, size.height / 2))
        }
        Spacer(Modifier.weight(1f))
        Note(if (max >= 3) "Jusqu'à ${max.roundToInt()} aujourd'hui." else "Faible toute la journée.")
    }
}

@Composable
private fun SunTile(f: Forecast, modifier: Modifier) {
    val today = f.daily.firstOrNull { it.date == f.current.time.toLocalDate() }
    val rise = today?.sunrise
    val set = today?.sunset
    val now = f.current.time
    val nextIsSet = rise != null && set != null && now.isAfter(rise) && now.isBefore(set)
    Tile(if (nextIsSet) "Coucher du soleil" else "Lever du soleil", Icons.Rounded.WbTwilight, modifier) {
        val main = if (nextIsSet) set else (if (rise != null && now.isBefore(rise)) rise else f.daily.getOrNull(1)?.sunrise)
        BigValue(main?.format(hm) ?: "—")
        // Courbe du soleil, avec sa position actuelle entre lever et coucher
        Canvas(Modifier.fillMaxWidth().weight(1f).padding(vertical = 6.dp)) {
            val w = size.width
            val h = size.height
            fun yAt(u: Float) = h * 0.55f - sin(u * 2 * PI.toFloat() - PI.toFloat() / 2) * h * 0.35f
            val path = Path()
            for (i in 0..60) {
                val u = i / 60f
                if (i == 0) path.moveTo(0f, yAt(0f)) else path.lineTo(w * u, yAt(u))
            }
            drawPath(path, Color.White.copy(alpha = 0.45f), style = Stroke(2f))
            drawLine(Color.White.copy(alpha = 0.3f), Offset(0f, h * 0.55f), Offset(w, h * 0.55f), 1f)
            if (rise != null && set != null) {
                val dayLen = java.time.Duration.between(rise, set).toMinutes().toFloat().coerceAtLeast(1f)
                val p = (java.time.Duration.between(rise, now).toMinutes() / dayLen).coerceIn(-0.25f, 1.25f)
                val u = 0.25f + p * 0.5f
                drawCircle(Color.White, radius = 6f, center = Offset(w * u, yAt(u)))
            }
        }
        Note(if (nextIsSet) "Lever : ${rise?.format(hm) ?: "—"}" else "Coucher : ${set?.format(hm) ?: "—"}")
    }
}

@Composable
private fun WindTile(speed: Double, gusts: Double, direction: Int, modifier: Modifier) {
    Tile("Vent", Icons.Rounded.Air, modifier) {
        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val r = size.minDimension / 2
                val c = Offset(size.width / 2, size.height / 2)
                for (i in 0 until 72) {
                    val a = i * 5f * PI.toFloat() / 180f
                    val l = if (i % 18 == 0) 9f else 5f
                    drawLine(Color.White.copy(alpha = if (i % 18 == 0) 0.75f else 0.28f),
                        Offset(c.x + cos(a) * (r - l), c.y + sin(a) * (r - l)), Offset(c.x + cos(a) * r, c.y + sin(a) * r), 1.2f)
                }
                // Flèche : le vent souffle vers l'opposé de la direction d'où il vient
                val a = (direction + 90f) * PI.toFloat() / 180f
                val tail = Offset(c.x - cos(a) * (r - 12f), c.y - sin(a) * (r - 12f))
                val head = Offset(c.x + cos(a) * (r - 12f), c.y + sin(a) * (r - 12f))
                drawLine(Color.White, tail, head, 3f, StrokeCap.Round)
                drawCircle(Color.White, 5f, head)
                drawCircle(Color(0x660A1A2E), r * 0.42f, c)
            }
            // Points cardinaux
            Text("N", color = Dim, fontSize = 10.sp, modifier = Modifier.align(Alignment.TopCenter).offset(y = 10.dp))
            Text("S", color = Dim, fontSize = 10.sp, modifier = Modifier.align(Alignment.BottomCenter).offset(y = (-10).dp))
            Text("O", color = Dim, fontSize = 10.sp, modifier = Modifier.align(Alignment.CenterStart).offset(x = 22.dp))
            Text("E", color = Dim, fontSize = 10.sp, modifier = Modifier.align(Alignment.CenterEnd).offset(x = (-22).dp))
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(Units.windNumber(speed), color = White, fontSize = 22.sp, fontWeight = FontWeight.Medium)
                Text(Units.settings.wind.label, color = White, fontSize = 11.sp)
            }
        }
        Note(windDirectionLabel(direction) + if (gusts > speed + 5) " · rafales ${Units.wind(gusts)}" else "")
    }
}

@Composable
private fun RainTodayTile(today: DayWeather?, tomorrow: DayWeather?, modifier: Modifier) {
    Tile("Précipitations", Icons.Rounded.Umbrella, modifier) {
        BigValue(Units.precip(today?.precipitation ?: 0.0))
        Text("aujourd'hui", color = White, fontSize = 16.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.weight(1f))
        Note(tomorrow?.let { "${Units.precip(it.precipitation)} prévus demain." } ?: "")
    }
}

@Composable
private fun FeelsTile(feels: Double, temp: Double, wind: Double, humidity: Int, modifier: Modifier) {
    Tile("Ressenti", Icons.Rounded.Thermostat, modifier) {
        BigValue(Units.temp(feels))
        Spacer(Modifier.weight(1f))
        Note(when {
            feels < temp - 1.5 && wind >= 15 -> "Le vent rend la température plus fraîche."
            feels < temp - 1.5 -> "Plus frais que la température réelle."
            feels > temp + 1.5 && humidity >= 60 -> "L'humidité rend la température plus chaude."
            feels > temp + 1.5 -> "Plus chaud que la température réelle."
            else -> "Proche de la température réelle."
        })
    }
}

@Composable
private fun HumidityTile(humidity: Int, temp: Double, modifier: Modifier) {
    // Point de rosée (formule de Magnus)
    val a = 17.62
    val b = 243.12
    val g = ln(humidity.coerceAtLeast(1) / 100.0) + a * temp / (b + temp)
    val dew = b * g / (a - g)
    Tile("Humidité", Icons.Rounded.WaterDrop, modifier) {
        BigValue("$humidity %")
        Spacer(Modifier.weight(1f))
        Note("Le point de rosée est de ${Units.temp(dew)} actuellement.")
    }
}

@Composable
private fun PressureTile(pressure: Double, modifier: Modifier) {
    Tile("Pression", Icons.Rounded.Compress, modifier) {
        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val r = size.minDimension / 2
                val c = Offset(size.width / 2, size.height / 2)
                // Cadran de 960 à 1060 hPa sur 270°
                for (i in 0..54) {
                    val ang = (135f + i * 5f) * PI.toFloat() / 180f
                    drawLine(Color.White.copy(alpha = 0.3f), Offset(c.x + cos(ang) * (r - 8f), c.y + sin(ang) * (r - 8f)),
                        Offset(c.x + cos(ang) * r, c.y + sin(ang) * r), 1.2f)
                }
                val p = ((pressure - 960) / 100).toFloat().coerceIn(0f, 1f)
                val ang = (135f + p * 270f) * PI.toFloat() / 180f
                drawLine(Color.White, Offset(c.x + cos(ang) * (r - 16f), c.y + sin(ang) * (r - 16f)),
                    Offset(c.x + cos(ang) * r, c.y + sin(ang) * r), 4f, StrokeCap.Round)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(Units.pressureNumber(pressure), color = White, fontSize = 22.sp, fontWeight = FontWeight.Medium)
                Text(Units.settings.pressure.label, color = White, fontSize = 11.sp)
            }
        }
        Note(when {
            pressure >= 1020 -> "Haute pression : temps plutôt stable."
            pressure <= 1000 -> "Basse pression : temps plutôt instable."
            else -> "Pression normale."
        })
    }
}

@Composable
private fun VisibilityTile(km: Double?, modifier: Modifier) {
    Tile("Visibilité", Icons.Rounded.Visibility, modifier) {
        BigValue(if (km == null) "—" else Units.distance(km))
        Spacer(Modifier.weight(1f))
        Note(when {
            km == null -> ""
            km < 1 -> "Brouillard : visibilité très réduite."
            km < 5 -> "Visibilité réduite."
            km < 15 -> "Visibilité correcte."
            else -> "Excellente visibilité."
        })
    }
}

@Composable
private fun AirTile(air: AirQuality?, modifier: Modifier) {
    Tile("Qualité de l'air", Icons.Rounded.Masks, modifier) {
        val aqi = air?.aqi
        val level = air?.level
        BigValue(aqi?.toString() ?: "—")
        Text(level?.let { AirQuality.LEVELS[it] } ?: "Indisponible", color = White, fontSize = 18.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        Spacer(Modifier.height(8.dp))
        // Indice européen : 0 à 100 et plus, du vert au violet
        Canvas(Modifier.fillMaxWidth().height(6.dp)) {
            drawRoundRect(Brush.horizontalGradient(listOf(Color(0xFF50F0E6), Color(0xFF50CCAA), Color(0xFFF0E641), Color(0xFFFF5050),
                Color(0xFF960032), Color(0xFF7D2181))), cornerRadius = CornerRadius(size.height / 2))
            if (aqi != null) {
                val x = (aqi / 110f).coerceIn(0f, 1f) * size.width
                drawCircle(Color.Black.copy(alpha = 0.4f), radius = size.height * 0.85f, center = Offset(x, size.height / 2))
                drawCircle(Color.White, radius = size.height * 0.6f, center = Offset(x, size.height / 2))
            }
        }
        Spacer(Modifier.weight(1f))
        Note(when {
            air == null || aqi == null -> "Pas de données pour l'instant."
            air.pm25 != null && level != null && level >= 2 -> "Particules fines : ${air.pm25.roundToInt()} µg/m³."
            level != null && level <= 1 -> "Air de bonne qualité."
            else -> "Indice européen (EAQI)."
        })
    }
}

@Composable
private fun PollenTile(air: AirQuality?, modifier: Modifier) {
    Tile("Pollens", Icons.Rounded.Grass, modifier) {
        val pollen = air?.pollenToday
        val worst = pollen?.entries?.maxByOrNull { it.key.level(it.value) * 100000 + it.value }
        val level = worst?.let { it.key.level(it.value) } ?: 0
        BigValue(if (pollen == null) "—" else Pollen.LEVELS[level])
        Spacer(Modifier.weight(1f))
        Note(when {
            air == null -> "Pas de données pour l'instant."
            pollen == null -> "Pas de prévision de pollens ici (Europe seulement)."
            level == 0 -> "Pas de pollen notable aujourd'hui."
            else -> pollen.entries.filter { it.key.level(it.value) > 0 }.sortedByDescending { it.key.level(it.value) }.take(2)
                .joinToString(", ") { "${it.key.label} : ${Pollen.LEVELS[it.key.level(it.value)].lowercase()}" } + " (aujourd'hui)."
        })
    }
}

/** Vigilances officielles (Météo-France et services européens, via MeteoAlarm). Toucher pour lire les conseils. */
@Composable
private fun VigilanceCard(list: List<Vigilance>) {
    GlassCard("Vigilances officielles", Icons.Rounded.Warning) {
        list.forEachIndexed { i, v ->
            var open by remember(v.key) { androidx.compose.runtime.mutableStateOf(false) }
            if (i > 0) Box(Modifier.fillMaxWidth().padding(vertical = 8.dp).height(0.5.dp).background(Faint))
            Column(Modifier.fillMaxWidth().clickable { open = !open }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // Pastille de couleur du niveau, puis le phénomène
                    Box(Modifier.size(10.dp).clip(androidx.compose.foundation.shape.CircleShape).background(vigilanceColor(v.level)))
                    Spacer(Modifier.width(8.dp))
                    GlyphIcon(Glyph.vigilance(v), 22.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(v.title, color = White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                }
                Text(app.nuage.work.Background.period(v) + " · " + v.area, color = Dim, fontSize = 14.sp)
                val text = listOf(v.description, v.instruction).filter { it.isNotBlank() }.joinToString("\n\n")
                if (text.isNotBlank()) Text(text, color = White, fontSize = 14.sp, maxLines = if (open) Int.MAX_VALUE else 2,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
            }
        }
        Text("Source : ${list.first().sender.ifBlank { "service météo national" }}, via MeteoAlarm.", color = Dim, fontSize = 11.sp,
            modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun RadarCard(onOpen: () -> Unit) {
    Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Glass)
        .border(0.5.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(18.dp)).clickable(onClick = onOpen).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.Map, null, tint = White, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text("Radar de pluie", color = White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Text("La pluie des 2 dernières heures, sur la carte", color = Dim, fontSize = 13.sp)
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Dim)
    }
}

/** Lune : phase, part éclairée, lever et coucher, prochaine pleine lune (calculés sur le téléphone). */
@Composable
private fun MoonCard(place: Place, f: Forecast) {
    val zone = remember(f.timezone) { runCatching { java.time.ZoneId.of(f.timezone) }.getOrDefault(java.time.ZoneId.systemDefault()) }
    val date = f.current.time.toLocalDate()
    val info = remember(date, place.lat, place.lon, zone) {
        val phase = Moon.phase(f.current.time.atZone(zone).toInstant())
        Triple(phase, Moon.times(date, place.lat, place.lon, zone), Moon.nextFullMoon(date, zone))
    }
    val (phase, times, full) = info
    GlassCard("Lune", Icons.Rounded.DarkMode) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            MoonPhaseIcon(phase.phase, phase.fraction, 52.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(phase.name, color = White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Text("Éclairée à ${(phase.fraction * 100).roundToInt()} %", color = Dim, fontSize = 14.sp)
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth()) {
            listOf(
                "Lever" to (times.rise?.format(hm) ?: if (times.alwaysUp) "toute la nuit" else "—"),
                "Coucher" to (times.set?.format(hm) ?: "—"),
                "Pleine lune" to (full?.let { if (it == date) "aujourd'hui" else it.format(DateTimeFormatter.ofPattern("d MMM", Locale.getDefault())) } ?: "—"),
            ).forEach { (k, v) ->
                Column(Modifier.weight(1f)) {
                    Text(k, color = Dim, fontSize = 12.sp)
                    Text(v, color = White, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}
