package app.nuage.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nuage.data.Alerts
import app.nuage.data.DayWeather
import app.nuage.data.Forecast
import app.nuage.data.HourWeather
import app.nuage.data.Place
import app.nuage.data.PlaceWeather
import app.nuage.data.WeatherCodes
import app.nuage.data.windDirectionLabel
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

/** Texte blanc sur les fonds colorés de la météo (le fond reste toujours assez sombre). */
private val White = Color.White
private val Dim = Color.White.copy(alpha = 0.72f)
private val Card = Color.White.copy(alpha = 0.12f)

/** Fond selon le temps et le moment de la journée. */
fun skyColors(f: Forecast?): List<Color> {
    if (f == null) return listOf(Color(0xFF2B4C73), Color(0xFF16263A))
    val day = f.current.isDay
    return when (WeatherCodes.kind(f.current.code)) {
        WeatherCodes.Kind.CLEAR, WeatherCodes.Kind.PARTLY ->
            if (day) listOf(Color(0xFF2F7FCF), Color(0xFF1B4F8A)) else listOf(Color(0xFF1B2547), Color(0xFF0B1024))
        WeatherCodes.Kind.STORM -> listOf(Color(0xFF3A3550), Color(0xFF17151F))
        WeatherCodes.Kind.SNOW, WeatherCodes.Kind.FREEZING ->
            if (day) listOf(Color(0xFF5B7590), Color(0xFF2E4258)) else listOf(Color(0xFF2B3647), Color(0xFF141B26))
        else -> if (day) listOf(Color(0xFF4F6A85), Color(0xFF2A3B4F)) else listOf(Color(0xFF253142), Color(0xFF10161F))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WeatherPage(place: Place, weather: PlaceWeather?, locating: Boolean, onRefresh: () -> Unit, topPadding: androidx.compose.ui.unit.Dp) {
    val f = weather?.forecast
    val refreshing = weather?.loading == true || (place.isCurrent && locating)
    val pullState = androidx.compose.material3.pulltorefresh.rememberPullToRefreshState()
    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = onRefresh,
        modifier = Modifier.fillMaxSize(),
        state = pullState,
        // Sous la barre du haut (sinon l'indicateur cache le nom du lieu)
        indicator = {
            androidx.compose.material3.pulltorefresh.PullToRefreshDefaults.Indicator(
                state = pullState, isRefreshing = refreshing,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = topPadding - 24.dp),
            )
        },
    ) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = topPadding, bottom = 32.dp)) {
            if (f == null) {
                item {
                    Column(Modifier.fillMaxWidth().padding(40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        if (weather?.error != null) {
                            Text("😶‍🌫️", fontSize = 48.sp)
                            Spacer(Modifier.height(8.dp))
                            Text(weather.error, color = White, fontSize = 16.sp, textAlign = TextAlign.Center)
                            Text("Glisse vers le bas pour réessayer.", color = Dim, fontSize = 14.sp, textAlign = TextAlign.Center)
                        } else {
                            CircularProgressIndicator(color = White)
                            if (place.isCurrent) {
                                Spacer(Modifier.height(10.dp))
                                Text("Recherche de ta position…", color = Dim, fontSize = 14.sp)
                            }
                        }
                    }
                }
                return@LazyColumn
            }
            item { Header(place, f, weather.error) }
            val alerts = Alerts.upcoming(f)
            if (alerts.isNotEmpty()) item { AlertsCard(alerts) }
            item { RainCard(f) }
            item { HourlyCard(f) }
            item { DailyCard(f) }
            item { DetailsCard(f) }
            item {
                Text("Prévisions Open-Meteo · lieux OpenStreetMap", color = Dim, fontSize = 11.sp,
                    modifier = Modifier.fillMaxWidth().padding(16.dp), textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun Header(place: Place, f: Forecast, error: String?) {
    val c = f.current
    val today = f.daily.firstOrNull { it.date == c.time.toLocalDate() }
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (place.detail.isNotBlank()) Text(place.detail, color = Dim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(WeatherCodes.emoji(c.code, c.isDay), fontSize = 64.sp)
        Text("${c.temperature.roundToInt()}°", color = White, fontSize = 84.sp, fontWeight = FontWeight.Light)
        Text(WeatherCodes.label(c.code), color = White, fontSize = 20.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(4.dp))
        val minMax = today?.let { "  ·  Max ${it.max.roundToInt()}°  Min ${it.min.roundToInt()}°" }.orEmpty()
        Text("Ressenti ${c.feelsLike.roundToInt()}°$minMax", color = Dim, fontSize = 15.sp)
        val minutes = ((System.currentTimeMillis() - f.fetchedAt) / 60_000).toInt()
        val updated = when {
            minutes < 1 -> "Mis à jour à l'instant"
            minutes < 60 -> "Mis à jour il y a $minutes min"
            else -> "Mis à jour il y a ${minutes / 60} h"
        }
        Text(if (error != null) "$updated · $error" else updated, color = Dim, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
    }
}

@Composable
private fun CardBox(title: String?, content: @Composable () -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Card).padding(14.dp)) {
        if (title != null) {
            Text(title.uppercase(), color = Dim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
        }
        content()
    }
}

@Composable
private fun AlertsCard(alerts: List<app.nuage.data.WeatherAlert>) {
    CardBox("Alertes (d'après les prévisions)") {
        alerts.forEach { a ->
            Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.Top) {
                Text(a.emoji, fontSize = 20.sp, modifier = Modifier.width(32.dp))
                Column {
                    Text(a.title, color = White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Text(a.detail, color = Dim, fontSize = 13.sp)
                }
            }
        }
    }
}

/**
 * Pluie des deux prochaines heures, par quart d'heure : une seule série, barres fines
 * posées sur la ligne de base ; toucher une barre affiche sa valeur.
 */
@Composable
private fun RainCard(f: Forecast) {
    val q = f.nextHours.filter { !it.time.isBefore(f.current.time.minusMinutes(14)) }.take(8)
    val hm = DateTimeFormatter.ofPattern("HH:mm")
    CardBox("Pluie dans les 2 heures") {
        if (q.isEmpty()) {
            Text("Pas de détail au quart d'heure pour ce lieu.", color = Dim, fontSize = 14.sp); return@CardBox
        }
        val first = q.firstOrNull { it.precipitation >= 0.1 }
        val raining = f.current.precipitation >= 0.1
        Text(
            when {
                raining && q.all { it.precipitation >= 0.1 } -> "Il pleut, et ça continue au moins 2 h."
                raining -> "Il pleut ; fin vers ${q.first { it.precipitation < 0.1 }.time.format(hm)}."
                first != null -> "Pluie vers ${first.time.format(hm)}."
                else -> "Pas de pluie prévue dans les 2 prochaines heures."
            },
            color = White, fontSize = 15.sp,
        )
        if (q.any { it.precipitation >= 0.1 }) {
            Spacer(Modifier.height(10.dp))
            // Échelle : au moins 0,5 mm, pour qu'une petite pluie reste visible sans paraître forte
            val max = q.maxOf { it.precipitation }.coerceAtLeast(0.5)
            var selected by remember(q) { mutableIntStateOf(q.indices.maxBy { q[it].precipitation }) }
            Text("${q[selected].time.format(hm)} : ${"%.1f".format(q[selected].precipitation)} mm", color = Dim, fontSize = 12.sp)
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth().height(60.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                q.forEachIndexed { i, r ->
                    Box(Modifier.weight(1f).fillMaxHeight().clickable { selected = i }, contentAlignment = Alignment.BottomCenter) {
                        Box(Modifier.fillMaxWidth().fillMaxHeight((r.precipitation / max).toFloat().coerceIn(if (r.precipitation > 0) 0.08f else 0f, 1f))
                            .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                            .background(Color(0xFF9FD3FF).copy(alpha = if (i == selected) 1f else 0.6f)))
                    }
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Dim.copy(alpha = 0.4f)))
            BoxWithConstraints(Modifier.fillMaxWidth().height(16.dp).padding(top = 2.dp)) {
                val cell = (maxWidth - 2.dp * (q.size - 1)) / q.size
                q.indices.filter { it % 2 == 0 }.forEach { i ->
                    Text(q[i].time.format(hm), color = Dim, fontSize = 10.sp, textAlign = TextAlign.Center,
                        modifier = Modifier.width(44.dp).offset(x = (cell + 2.dp) * i + cell / 2 - 22.dp))
                }
            }
        }
    }
}

@Composable
private fun HourlyCard(f: Forecast) {
    val start = f.current.time.withMinute(0)
    val hours = f.hourly.filter { !it.time.isBefore(start) }.take(25)
    CardBox("Heure par heure") {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            items(hours, key = { it.time.toString() }) { h -> HourCell(h, isNow = h.time == start) }
        }
    }
}

@Composable
private fun HourCell(h: HourWeather, isNow: Boolean) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(48.dp)) {
        Text(if (isNow) "Maint." else "${h.time.hour} h", color = if (isNow) White else Dim, fontSize = 13.sp,
            fontWeight = if (isNow) FontWeight.SemiBold else FontWeight.Normal)
        Text(WeatherCodes.emoji(h.code, h.isDay), fontSize = 22.sp, modifier = Modifier.padding(vertical = 4.dp))
        Text("${h.temperature.roundToInt()}°", color = White, fontSize = 16.sp, fontWeight = FontWeight.Medium)
        Text(if (h.precipProbability >= 10) "${h.precipProbability} %" else " ", color = Color(0xFF9FD3FF), fontSize = 11.sp)
    }
}

/** 10 jours : la barre montre l'écart min-max du jour sur l'échelle de toute la période. */
@Composable
private fun DailyCard(f: Forecast) {
    val days = f.daily
    if (days.isEmpty()) return
    val lo = days.minOf { it.min }
    val hi = days.maxOf { it.max }
    val span = (hi - lo).coerceAtLeast(1.0)
    CardBox("10 jours") {
        days.forEachIndexed { i, d -> DayRow(d, i == 0, lo, span) }
    }
}

@Composable
private fun DayRow(d: DayWeather, today: Boolean, lo: Double, span: Double) {
    val name = if (today) "Auj." else d.date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()).replaceFirstChar { it.uppercase() }
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(name, color = White, fontSize = 15.sp, modifier = Modifier.width(52.dp))
        Text(WeatherCodes.emoji(d.code), fontSize = 20.sp, modifier = Modifier.width(34.dp))
        Text(if (d.precipProbability >= 20) "${d.precipProbability} %" else "", color = Color(0xFF9FD3FF), fontSize = 12.sp, modifier = Modifier.width(42.dp))
        Text("${d.min.roundToInt()}°", color = Dim, fontSize = 15.sp, modifier = Modifier.width(36.dp), textAlign = TextAlign.End)
        BoxWithConstraints(Modifier.weight(1f).height(6.dp).padding(horizontal = 8.dp).clip(RoundedCornerShape(3.dp)).background(Color.White.copy(alpha = 0.15f))) {
            val start = ((d.min - lo) / span).toFloat()
            val width = ((d.max - d.min) / span).toFloat().coerceAtLeast(0.04f)
            Box(Modifier.offset(x = maxWidth * start).width(maxWidth * width).fillMaxHeight().clip(RoundedCornerShape(3.dp))
                .background(Color(0xFFFFC46B)))
        }
        Text("${d.max.roundToInt()}°", color = White, fontSize = 15.sp, modifier = Modifier.width(36.dp))
    }
}

@Composable
private fun DetailsCard(f: Forecast) {
    val c = f.current
    val today = f.daily.firstOrNull { it.date == c.time.toLocalDate() }
    val hm = DateTimeFormatter.ofPattern("HH:mm")
    val tiles = buildList {
        add("💧 Humidité" to "${c.humidity} %")
        add("💨 Vent" to "${c.windSpeed.roundToInt()} km/h ${windDirectionLabel(c.windDirection)}")
        add("🌬️ Rafales" to "${c.windGusts.roundToInt()} km/h")
        add("🧭 Pression" to "${c.pressure.roundToInt()} hPa")
        add("🕶️ UV" to "${c.uvIndex.roundToInt()}" + (today?.let { " (max ${it.uvMax.roundToInt()})" } ?: ""))
        today?.let { d ->
            add("☔ Pluie du jour" to "${"%.1f".format(d.precipitation)} mm")
            d.sunrise?.let { add("🌅 Lever" to it.format(hm)) }
            d.sunset?.let { add("🌇 Coucher" to it.format(hm)) }
        }
    }
    CardBox("Détails") {
        tiles.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                row.forEach { (label, value) ->
                    Column(Modifier.weight(1f)) {
                        Text(label, color = Dim, fontSize = 12.sp)
                        Text(value, color = White, fontSize = 17.sp, fontWeight = FontWeight.Medium)
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}
