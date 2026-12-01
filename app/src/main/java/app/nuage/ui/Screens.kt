package app.nuage.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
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
import app.nuage.data.WeatherCodes
import app.nuage.update.Updater
import kotlin.math.roundToInt

@Composable
private fun TopBar(title: String, onBack: () -> Unit) {
    val c = Nuage.colors
    Row(Modifier.fillMaxWidth().statusBarsPadding().padding(start = 4.dp, top = 4.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Retour", tint = c.accent) }
        Text(title, color = c.text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun Section(title: String, footer: String? = null, content: @Composable () -> Unit) {
    val c = Nuage.colors
    Column(Modifier.padding(top = 20.dp)) {
        Text(title.uppercase(), color = c.textSecondary, fontSize = 13.sp, modifier = Modifier.padding(start = 32.dp, bottom = 6.dp))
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

// ---------------------------------------------------------------- Villes

@Composable
fun PlacesScreen(vm: MainViewModel, onBack: () -> Unit, onAskLocation: () -> Unit) {
    val c = Nuage.colors
    val context = LocalContext.current
    val places by vm.store.places.collectAsStateWithLifecycle()
    val current by vm.store.current.collectAsStateWithLifecycle()
    val useLocation by vm.store.useLocation.collectAsStateWithLifecycle()
    val states by vm.states.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val results by vm.results.collectAsStateWithLifecycle()
    val searchError by vm.searchError.collectAsStateWithLifecycle()
    val hasPermission = Locator.hasPermission(context)

    LazyColumn(Modifier.fillMaxSize().background(c.background), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            TopBar("Villes", onBack)
            OutlinedTextField(query, vm::setQuery, singleLine = true, placeholder = { Text("Rechercher une ville") },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp))
        }
        val found = results
        if (found != null) {
            if (searchError) item { Text("Recherche impossible : vérifie ta connexion.", color = c.textSecondary, modifier = Modifier.padding(20.dp)) }
            else if (found.isEmpty()) item { Text("Aucune ville trouvée.", color = c.textSecondary, modifier = Modifier.padding(20.dp)) }
            items(found, key = { "r-" + it.id }) { p ->
                Row(Modifier.fillMaxWidth().clickable { vm.addPlace(p) }.padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(p.name, color = c.text, fontSize = 16.sp)
                        Text(p.detail, color = c.textSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Icon(Icons.Rounded.Add, "Ajouter", tint = c.accent)
                }
            }
            return@LazyColumn
        }
        item {
            Section("Ma position", if (useLocation && !hasPermission) "Nuage n'a pas encore accès à la position." else
                "Une position approximative suffit. Rien n'est envoyé à Google : le nom du lieu vient d'OpenStreetMap.") {
                SwitchRow("Météo de l'endroit où je suis", current?.takeIf { useLocation }?.name, useLocation) { on ->
                    vm.store.setUseLocation(on)
                    if (on && !hasPermission) onAskLocation() else if (on) vm.refreshAll(force = true)
                }
                if (useLocation && !hasPermission) {
                    TextButton(onClick = onAskLocation, modifier = Modifier.padding(start = 8.dp)) { Text("Autoriser la position", color = c.accent) }
                }
            }
        }
        item {
            Section("Villes enregistrées", if (places.isEmpty()) "Cherche une ville ci-dessus pour l'ajouter." else null) {
                places.forEachIndexed { i, p ->
                    val f = states[p.id]?.forecast
                    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(p.name, color = c.text, fontSize = 16.sp)
                            Text(p.detail, color = c.textSecondary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (f != null) Text("${WeatherCodes.emoji(f.current.code, f.current.isDay)} ${f.current.temperature.roundToInt()}°",
                            color = c.text, fontSize = 15.sp, modifier = Modifier.padding(end = 4.dp))
                        IconButton(onClick = { vm.movePlace(p.id, -1) }, enabled = i > 0) {
                            Icon(Icons.Rounded.KeyboardArrowUp, "Monter", tint = if (i > 0) c.accent else c.iconMuted)
                        }
                        IconButton(onClick = { vm.movePlace(p.id, 1) }, enabled = i < places.lastIndex) {
                            Icon(Icons.Rounded.KeyboardArrowDown, "Descendre", tint = if (i < places.lastIndex) c.accent else c.iconMuted)
                        }
                        IconButton(onClick = { vm.removePlace(p.id) }) { Icon(Icons.Rounded.Close, "Retirer", tint = c.iconMuted) }
                    }
                    if (i < places.lastIndex) HorizontalDivider(Modifier.padding(start = 16.dp), thickness = 0.5.dp, color = c.separator)
                }
            }
        }
    }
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
    val update by vm.updater.state.collectAsStateWithLifecycle()

    // Position en arrière-plan : Android demande « Toujours autoriser » dans ses propres réglages
    val bgLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        vm.store.setBackgroundLocation(granted)
    }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

    LazyColumn(Modifier.fillMaxSize().background(c.background), contentPadding = PaddingValues(bottom = 24.dp)) {
        item { TopBar("Réglages", onBack) }
        item {
            Section("En déplacement",
                "Le widget et les alertes suivent l'endroit où tu es, même appli fermée (environ toutes les 30 min). " +
                    "Android demande alors « Toujours autoriser » la position. Désactivé : la position est mise à jour à chaque ouverture de Nuage.") {
                SwitchRow("Position en arrière-plan", null, background && Locator.hasBackgroundPermission(context), enabled = useLocation) { on ->
                    if (!on) vm.store.setBackgroundLocation(false)
                    else if (Locator.hasBackgroundPermission(context)) vm.store.setBackgroundLocation(true)
                    else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) bgLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                }
            }
        }
        item {
            Section("Notifications", "Alertes tirées des prévisions (orages, fortes pluies, vent violent, neige, verglas, grand froid, forte chaleur, UV). " +
                "Elles ne remplacent pas les vigilances officielles.") {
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
        item {
            Section("Widget", "Appui long sur l'écran d'accueil › Widgets › Nuage. Il affiche « Ma position », ou la première ville enregistrée.") {}
        }
        item {
            Section("Mises à jour de Nuage", when (val u = update) {
                Updater.State.UpToDate -> "Nuage est à jour."
                is Updater.State.Error -> "Mise à jour impossible : ${u.message}"
                is Updater.State.Available -> u.note ?: u.release.notes.take(300)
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
                HorizontalDivider(Modifier.padding(start = 16.dp), thickness = 0.5.dp, color = c.separator)
                SwitchRow("Vérifier à l'ouverture", null, autoUpdate, onChange = vm.store::setAutoCheckUpdates)
            }
        }
        item {
            Section("À propos", null) {
                Text("Prévisions : Open-Meteo (gratuit, sans compte, modèles nationaux comme Météo-France).\n" +
                    "Noms des lieux : OpenStreetMap.\nAucun compte, aucune publicité, aucun pistage : tes lieux restent sur le téléphone.",
                    color = c.textSecondary, fontSize = 14.sp, modifier = Modifier.padding(16.dp))
            }
            Spacer(Modifier.height(8.dp).navigationBarsPadding())
        }
    }
}
