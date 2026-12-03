package app.nuage.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.setValue
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nuage.BuildConfig
import app.nuage.data.Locator
import app.nuage.data.Place
import app.nuage.data.Units
import app.nuage.data.WeatherCodes
import app.nuage.update.Updater

/** Un sous-menu des réglages. */
private class SettingsPage(val id: String, val icon: androidx.compose.ui.graphics.vector.ImageVector, val title: String, val subtitle: String)

private val SETTINGS_PAGES = listOf(
    SettingsPage("location", Icons.Rounded.MyLocation, "Position et actualisation", "En arrière-plan, fréquence des mises à jour"),
    SettingsPage("units", Icons.Rounded.Straighten, "Unités", ""),
    SettingsPage("alerts", Icons.Rounded.Notifications, "Notifications", ""),
    SettingsPage("wallpaper", Icons.Rounded.Wallpaper, "Fond d'écran", "Météo, Terre ou Lune en direct"),
    SettingsPage("widgets", Icons.Rounded.Widgets, "Widgets", "Les ajouter et choisir leur lieu"),
    SettingsPage("updates", Icons.Rounded.SystemUpdate, "Mises à jour de Nuage", ""),
    SettingsPage("about", Icons.Rounded.Info, "À propos", "Sources des données, vie privée"),
)

@Composable
private fun CategoryRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, subtitle: String,
    highlight: Boolean, last: Boolean, onClick: () -> Unit,
) {
    val c = Nuage.colors
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = c.accent, modifier = Modifier.size(26.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = c.text, fontSize = 17.sp)
            if (subtitle.isNotEmpty()) Text(subtitle, color = if (highlight) c.accent else c.textSecondary, fontSize = 13.sp, maxLines = 2)
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = c.textSecondary)
    }
    if (!last) HorizontalDivider(Modifier.padding(start = 56.dp), thickness = 0.5.dp, color = c.separator)
}

@Composable
private fun TopBar(title: String, onBack: () -> Unit) {
    val c = Nuage.colors
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, top = 4.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Retour", tint = c.accent) }
        Text(title, color = c.text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
internal fun Section(title: String, footer: String? = null, content: @Composable () -> Unit) {
    val c = Nuage.colors
    Column(Modifier.padding(top = 20.dp)) {
        if (title.isNotEmpty()) Text(title.uppercase(), color = c.textSecondary, fontSize = 13.sp, modifier = Modifier.padding(start = 32.dp, bottom = 6.dp))
        Column(Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(c.surface)) { content() }
        if (footer != null) Text(footer, color = c.textSecondary, fontSize = 13.sp, modifier = Modifier.padding(start = 32.dp, end = 32.dp, top = 6.dp))
    }
}

@Composable
private fun SwitchRow(title: String, subtitle: String?, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    val c = Nuage.colors
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = if (enabled) c.text else c.textSecondary, fontSize = 16.sp)
            if (subtitle != null) Text(subtitle, color = c.textSecondary, fontSize = 13.sp)
        }
        Switch(checked, onChange, enabled = enabled, colors = SwitchDefaults.colors(checkedTrackColor = c.accent, checkedThumbColor = c.onAccent))
    }
}

/** Rangée de choix exclusifs (pastilles), avec un titre au-dessus. */
@Composable
internal fun <T> ChoiceRow(title: String, options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    val c = Nuage.colors
    Text(title, color = c.text, fontSize = 16.sp, modifier = Modifier.padding(start = 16.dp, top = 12.dp))
    Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
        options.forEach { (value, label) ->
            val on = value == selected
            Box(Modifier.weight(1f).height(38.dp).clip(RoundedCornerShape(10.dp))
                .background(if (on) c.accent else c.background).clickable { onSelect(value) }, contentAlignment = Alignment.Center) {
                Text(label, color = if (on) c.onAccent else c.text, fontSize = 14.sp, maxLines = 1)
            }
        }
    }
}

// ---------------------------------------------------------------- Villes

@Composable
fun PlacesScreen(vm: MainViewModel, onBack: () -> Unit, onAskLocation: () -> Unit, onOpen: (Int) -> Unit) {
    val context = LocalContext.current
    val places by vm.store.places.collectAsStateWithLifecycle()
    val pages by vm.pages.collectAsStateWithLifecycle()
    val useLocation by vm.store.useLocation.collectAsStateWithLifecycle()
    val states by vm.states.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val results by vm.results.collectAsStateWithLifecycle()
    val searchError by vm.searchError.collectAsStateWithLifecycle()
    var editing by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    val hasPermission = Locator.hasPermission(context)
    val white = androidx.compose.ui.graphics.Color.White

    LazyColumn(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xFF05070D)).statusBarsPadding(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Row(Modifier.fillMaxWidth().padding(start = 4.dp, top = 4.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Retour", tint = white) }
                Text("Météo", color = white, fontSize = 32.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                if (places.isNotEmpty()) TextButton(onClick = { editing = !editing }) {
                    Text(if (editing) "OK" else "Modifier", color = white, fontWeight = FontWeight.SemiBold)
                }
            }
            OutlinedTextField(query, vm::setQuery, singleLine = true, placeholder = { Text("Rechercher une ville") },
                colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(
                    focusedTextColor = white, unfocusedTextColor = white, focusedBorderColor = white.copy(alpha = 0.5f),
                    unfocusedBorderColor = white.copy(alpha = 0.2f), cursorColor = white,
                    focusedPlaceholderColor = white.copy(alpha = 0.5f), unfocusedPlaceholderColor = white.copy(alpha = 0.5f)),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp))
        }
        val found = results
        if (found != null) {
            if (searchError) item { Text("Recherche impossible : vérifie ta connexion.", color = white.copy(alpha = 0.6f), modifier = Modifier.padding(20.dp)) }
            else if (found.isEmpty()) item { Text("Aucune ville trouvée.", color = white.copy(alpha = 0.6f), modifier = Modifier.padding(20.dp)) }
            items(found, key = { "r-" + it.id }) { p ->
                Row(Modifier.fillMaxWidth().clickable { vm.addPlace(p) }.padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(p.name, color = white, fontSize = 17.sp)
                        Text(p.detail, color = white.copy(alpha = 0.6f), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Icon(Icons.Rounded.Add, "Ajouter", tint = white)
                }
            }
            return@LazyColumn
        }
        // « Ma position » : carte (ou invitation à l'activer)
        if (!useLocation || !hasPermission) item {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(18.dp))
                .background(white.copy(alpha = 0.08f)).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Météo de l'endroit où je suis", color = white, fontSize = 16.sp, modifier = Modifier.weight(1f))
                Switch(useLocation && hasPermission, { on ->
                    vm.store.setUseLocation(on)
                    if (on && !hasPermission) onAskLocation() else if (on) vm.refreshAll(force = true)
                })
            }
        }
        items(pages.size, key = { pages[it].id }) { i ->
            val p = pages[i]
            val f = states[p.id]?.forecast
            Box(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().height(118.dp).clip(RoundedCornerShape(18.dp))
                .clickable(enabled = !editing) { onOpen(i) }) {
                SkyBackground(moodOf(f), animated = false)
                Row(Modifier.fillMaxSize().padding(16.dp)) {
                    Column(Modifier.weight(1f).fillMaxHeight()) {
                        Text(if (p.isCurrent) "Ma position" else p.name, color = white, fontSize = 22.sp, fontWeight = FontWeight.Bold,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(if (p.isCurrent && p.name != Place.CURRENT_LABEL) p.name else localTime(f), color = white, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.weight(1f))
                        Text(f?.let { WeatherCodes.label(it.current.code) } ?: "", color = white.copy(alpha = 0.85f), fontSize = 14.sp)
                    }
                    if (editing && !p.isCurrent) {
                        val idx = places.indexOfFirst { it.id == p.id }
                        Column(horizontalAlignment = Alignment.End) {
                            Row {
                                IconButton(onClick = { vm.movePlace(p.id, -1) }, enabled = idx > 0) { Icon(Icons.Rounded.KeyboardArrowUp, "Monter", tint = white) }
                                IconButton(onClick = { vm.movePlace(p.id, 1) }, enabled = idx < places.lastIndex) { Icon(Icons.Rounded.KeyboardArrowDown, "Descendre", tint = white) }
                            }
                            IconButton(onClick = { vm.removePlace(p.id) }) { Icon(Icons.Rounded.Close, "Retirer", tint = white) }
                        }
                    } else if (f != null) {
                        val today = f.daily.firstOrNull { it.date == f.current.time.toLocalDate() }
                        Column(Modifier.fillMaxHeight(), horizontalAlignment = Alignment.End) {
                            Text(Units.temp(f.current.temperature), color = white, fontSize = 44.sp, fontWeight = FontWeight.Light)
                            Spacer(Modifier.weight(1f))
                            if (today != null) Text("Max. ${Units.temp(today.max)}  Min. ${Units.temp(today.min)}", color = white, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }
        }
        if (useLocation && hasPermission) item {
            TextButton(onClick = { vm.store.setUseLocation(false) }, modifier = Modifier.padding(start = 12.dp)) {
                Text("Ne plus afficher « Ma position »", color = white.copy(alpha = 0.6f), fontSize = 13.sp)
            }
        }
    }
}

/** Heure locale du lieu (d'après son fuseau). */
private fun localTime(f: app.nuage.data.Forecast?): String {
    if (f == null || f.timezone.isBlank()) return ""
    return runCatching {
        java.time.ZonedDateTime.now(java.time.ZoneId.of(f.timezone)).format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))
    }.getOrDefault("")
}

// ---------------------------------------------------------------- Réglages

@Composable
fun SettingsScreen(vm: MainViewModel, onBack: () -> Unit) {
    val c = Nuage.colors
    val context = LocalContext.current
    val useLocation by vm.store.useLocation.collectAsStateWithLifecycle()
    val background by vm.store.backgroundLocation.collectAsStateWithLifecycle()
    val alerts by vm.store.alerts.collectAsStateWithLifecycle()
    val rainSoon by vm.store.rainSoon.collectAsStateWithLifecycle()
    val autoUpdate by vm.store.autoCheckUpdates.collectAsStateWithLifecycle()
    val vigilance by vm.store.vigilanceAlerts.collectAsStateWithLifecycle()
    val morning by vm.store.morning.collectAsStateWithLifecycle()
    val morningTime by vm.store.morningTime.collectAsStateWithLifecycle()
    var pickTime by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
    val units = Units.settings
    val update by vm.updater.state.collectAsStateWithLifecycle()
    // Sous-menu ouvert (null = liste des catégories)
    var page by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf<String?>(null) }
    if (page != null) androidx.activity.compose.BackHandler { page = null }

    // Position en arrière-plan : Android demande « Toujours autoriser » dans ses propres réglages
    val interval by vm.store.refreshInterval.collectAsStateWithLifecycle()
    val locationName by vm.store.locationName.collectAsStateWithLifecycle()
    val bgLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        vm.store.setBackgroundLocation(granted)
        app.nuage.work.Background.applyTracking(context)
    }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    LazyColumn(Modifier.fillMaxSize().background(c.background).statusBarsPadding(), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            val title = SETTINGS_PAGES.firstOrNull { it.id == page }?.title ?: "Réglages"
            TopBar(title) { if (page != null) page = null else onBack() }
        }
        if (page == null) item {
            val available = update is Updater.State.Available
            Column(Modifier.padding(top = 12.dp).padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(c.surface)) {
                SETTINGS_PAGES.forEachIndexed { i, p ->
                    val subtitle = when (p.id) {
                        "updates" -> if (update is Updater.State.Available) "Version ${(update as Updater.State.Available).release.version} disponible"
                            else "Version ${BuildConfig.VERSION_NAME}"
                        "units" -> "${if (units.temp == Units.Temp.C) "°C" else "°F"} · ${units.wind.label} · ${if (units.precip == Units.Precip.MM) "mm" else "pouces"}"
                        "alerts" -> listOfNotNull("Vigilances".takeIf { vigilance }, "Alertes".takeIf { alerts }, "Pluie".takeIf { rainSoon },
                            "Résumé à %02d:%02d".format(morningTime / 60, morningTime % 60).takeIf { morning }).joinToString(" · ").ifEmpty { "Aucune" }
                        else -> p.subtitle
                    }
                    CategoryRow(p.icon, p.title, subtitle, highlight = p.id == "updates" && available, last = i == SETTINGS_PAGES.lastIndex) { page = p.id }
                }
            }
            Spacer(Modifier.height(8.dp).navigationBarsPadding())
        }
        if (page == "location") item {
            Section("",
                "Le widget et les alertes suivent l'endroit où tu es, même appli fermée : dès que le téléphone a bougé d'environ " +
                    "1,5 km (en réutilisant les positions déjà calculées pour d'autres applis, sans réveiller le GPS), et au plus tard " +
                    "à chaque mise à jour régulière. Android demande « Toujours autoriser » la position.") {
                SwitchRow("Position en arrière-plan", null, background && Locator.hasBackgroundPermission(context), enabled = useLocation) { on ->
                    if (!on) { vm.store.setBackgroundLocation(false); app.nuage.work.Background.applyTracking(context) }
                    else if (Locator.hasBackgroundPermission(context)) { vm.store.setBackgroundLocation(true); app.nuage.work.Background.applyTracking(context) }
                    else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) bgLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                }
                HorizontalDivider(Modifier.padding(start = 16.dp), thickness = 0.5.dp, color = c.separator)
                ChoiceRow("Nom de la ville", listOf(0 to "Afficher", 1 to "« Ma position »", 2 to "Masquer"), locationName) { m ->
                    vm.store.setLocationName(m); app.nuage.widget.NuageWidget.updateAll(context)
                }
                Text("Pour les captures d'écran : « Ma position » remplace le nom de ta ville dans l'appli, le widget et les notifications. " +
                    "« Masquer » ne laisse que l'icône de position sur le widget. Les villes que tu as ajoutées gardent leur nom.",
                    color = c.textSecondary, fontSize = 12.sp, modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp))
                HorizontalDivider(Modifier.padding(start = 16.dp), thickness = 0.5.dp, color = c.separator)
                ChoiceRow("Mise à jour régulière (widgets, alertes)", listOf(15 to "15 min", 30 to "30 min", 60 to "1 h"), interval) { m ->
                    vm.store.setRefreshInterval(m); app.nuage.work.Background.schedule(context, replace = true)
                }
                Text("15 min est le plus court qu'Android autorise pour une appli en arrière-plan.", color = c.textSecondary, fontSize = 12.sp,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp))
            }
        }
        if (page == "units") item {
            Section("") {
                ChoiceRow("Température", listOf(Units.Temp.C to "°C", Units.Temp.F to "°F"), units.temp) { vm.setUnits(units.copy(temp = it)) }
                ChoiceRow("Vent", Units.Wind.entries.map { it to it.label }, units.wind) { vm.setUnits(units.copy(wind = it)) }
                ChoiceRow("Pluie", listOf(Units.Precip.MM to "mm", Units.Precip.IN to "pouces"), units.precip) { vm.setUnits(units.copy(precip = it)) }
                ChoiceRow("Pression", Units.Pressure.entries.map { it to it.label }, units.pressure) { vm.setUnits(units.copy(pressure = it)) }
                ChoiceRow("Distance", listOf(Units.Distance.KM to "km", Units.Distance.MI to "miles"), units.distance) { vm.setUnits(units.copy(distance = it)) }
            }
        }
        if (page == "alerts") item {
            Section("Résumé du matin", "Chaque jour à l'heure choisie : le temps de la journée, les températures, la pluie, le vent et " +
                "les vigilances, pour ta position (ou ta première ville). Il arrive à l'heure, même téléphone en veille.") {
                SwitchRow("Résumé du matin", null, morning) { on ->
                    vm.store.setMorning(on)
                    app.nuage.work.Background.scheduleMorning(context)
                    if (on && Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
                HorizontalDivider(Modifier.padding(start = 16.dp), thickness = 0.5.dp, color = c.separator)
                Row(Modifier.fillMaxWidth().clickable(enabled = morning) { pickTime = true }.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("Heure", color = if (morning) c.text else c.textSecondary, fontSize = 16.sp, modifier = Modifier.weight(1f))
                    Text("%02d:%02d".format(morningTime / 60, morningTime % 60), color = if (morning) c.accent else c.textSecondary, fontSize = 16.sp)
                }
            }
        }
        if (page == "alerts") item {
            Section("Notifications", "Les vigilances officielles viennent de Météo-France (et des services des autres pays d'Europe) via " +
                "MeteoAlarm ; on te prévient pour l'orange et le rouge. Les alertes météo sont tirées des prévisions (orages, fortes pluies, " +
                "vent violent, neige, verglas, grand froid, forte chaleur, UV).") {
                SwitchRow("Vigilances officielles", "Orange et rouge", vigilance) { on ->
                    vm.store.setVigilanceAlerts(on)
                    if (on && Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
                HorizontalDivider(Modifier.padding(start = 16.dp), thickness = 0.5.dp, color = c.separator)
                SwitchRow("Alertes météo", null, alerts) { on ->
                    vm.store.setAlerts(on)
                    if (on && Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
                HorizontalDivider(Modifier.padding(start = 16.dp), thickness = 0.5.dp, color = c.separator)
                SwitchRow("Pluie dans l'heure", "Prévenu quand la pluie arrive", rainSoon) { on ->
                    vm.store.setRainSoon(on)
                    if (on && Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
        }
        if (page == "widgets") item {
            Section("", "Appui long sur l'écran d'accueil › Widgets › Nuage. Chaque widget affiche le lieu de ton choix : par défaut " +
                "« Ma position » (ou ta première ville) ; pour en changer, appui long sur le widget › Configurer. Tu peux en mettre plusieurs, " +
                "un par ville, et leur donner la taille que tu veux.") {}
        }
        if (page == "wallpaper") item { WallpaperSection(vm.store, title = "") }
        if (page == "updates") item {
            Section("", when (val u = update) {
                Updater.State.UpToDate -> "Nuage est à jour."
                is Updater.State.Error -> "Mise à jour impossible : ${u.message}"
                is Updater.State.Available -> u.note ?: u.release.notes.replace(Regex("(?m)^- "), "• ")
                else -> "Les nouvelles versions viennent des releases GitHub du projet."
            }) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Version ${BuildConfig.VERSION_NAME}", color = c.text, fontSize = 16.sp, modifier = Modifier.weight(1f))
                    when (val u = update) {
                        Updater.State.Checking, Updater.State.Installing -> CircularProgressIndicator(Modifier.width(20.dp).height(20.dp), color = c.accent, strokeWidth = 2.dp)
                        is Updater.State.Downloading -> Text("${(u.progress * 100).toInt()} %", color = c.accent)
                        is Updater.State.Available -> TextButton(onClick = { vm.installUpdate(u.release) }) { Text("Installer la ${u.release.version}", color = c.accent) }
                        else -> TextButton(onClick = vm::checkUpdate) { Text("Rechercher", color = c.accent) }
                    }
                }
                // Où en est l'installation : barre et pourcentage, puis confirmation d'Android
                when (val u = update) {
                    is Updater.State.Downloading -> Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                        Text("Téléchargement de la version ${u.release.version} : ${(u.progress * 100).toInt()} %", fontSize = 13.sp, color = c.accent)
                        androidx.compose.material3.LinearProgressIndicator({ u.progress }, Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 8.dp), color = c.accent)
                    }
                    Updater.State.Installing -> Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.width(16.dp).height(16.dp), color = c.accent, strokeWidth = 2.dp)
                        Text("  Installation… confirme dans la fenêtre d'Android si elle s'affiche.", fontSize = 13.sp, color = c.accent)
                    }
                    else -> {}
                }
                HorizontalDivider(Modifier.padding(start = 16.dp), thickness = 0.5.dp, color = c.separator)
                SwitchRow("Vérifier à l'ouverture", null, autoUpdate, onChange = vm.store::setAutoCheckUpdates)
            }
        }
        if (page == "about") item {
            Section("", null) {
                Text("Prévisions, qualité de l'air et pollens : Open-Meteo (gratuit, sans compte, modèles nationaux comme Météo-France).\n" +
                    "Vigilances : MeteoAlarm. Radar : RainViewer. Cartes et noms des lieux : OpenStreetMap.\n" +
                    "Aucun compte, aucune publicité, aucun pistage : tes lieux restent sur le téléphone ; seules les coordonnées des lieux " +
                    "affichés sont envoyées à ces services.",
                    color = c.textSecondary, fontSize = 14.sp, modifier = Modifier.padding(16.dp))
            }
            Spacer(Modifier.height(8.dp).navigationBarsPadding())
        }
        if (page != null && page != "about") item { Spacer(Modifier.height(16.dp).navigationBarsPadding()) }
    }
    if (pickTime) MorningTimeDialog(morningTime, onDismiss = { pickTime = false }) { minutes ->
        vm.store.setMorningTime(minutes)
        app.nuage.work.Background.scheduleMorning(context)
        pickTime = false
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun MorningTimeDialog(minutes: Int, onDismiss: () -> Unit, onConfirm: (Int) -> Unit) {
    val state = androidx.compose.material3.rememberTimePickerState(initialHour = minutes / 60, initialMinute = minutes % 60, is24Hour = true)
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = { onConfirm(state.hour * 60 + state.minute) }) { Text("OK") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
        title = { Text("Heure du résumé") },
        text = { androidx.compose.material3.TimePicker(state) },
    )
}
