package app.nuage

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.NearMe
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nuage.data.LocationProblem
import app.nuage.ui.DayDetailSheet
import app.nuage.ui.MainViewModel
import app.nuage.ui.RadarScreen
import app.nuage.ui.NuageTheme
import app.nuage.ui.PlacesScreen
import app.nuage.ui.SettingsScreen
import app.nuage.ui.SkyBackground
import app.nuage.ui.WeatherPage
import app.nuage.ui.moodOf

class MainActivity : ComponentActivity() {

    private val vm: MainViewModel by viewModels()

    /** Localisation réactivée depuis les réglages rapides : on relance la recherche aussitôt. */
    private val locationSwitch = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = vm.refreshAll(force = true)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) vm.requestPlace(intent?.getStringExtra(EXTRA_PLACE))
        setContent { NuageTheme { Root() } }
    }

    /** Ouvert depuis un widget ou une notification alors que l'appli tournait déjà. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        vm.requestPlace(intent.getStringExtra(EXTRA_PLACE))
    }

    companion object {
        /** Lieu à afficher à l'ouverture (id). */
        const val EXTRA_PLACE = "app.nuage.PLACE"
    }

    override fun onStart() {
        super.onStart()
        // Diffusion du système : reçue même en « non exportée »
        androidx.core.content.ContextCompat.registerReceiver(this, locationSwitch,
            IntentFilter(LocationManager.PROVIDERS_CHANGED_ACTION), androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    override fun onStop() {
        runCatching { unregisterReceiver(locationSwitch) }
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        // Retour dans l'appli (souvent après un déplacement) : position et prévisions à jour
        vm.refreshAll()
        // Confirmation d'installation fermée sans installer : « Installer » revient au lieu de tourner 45 s
        vm.updater.onAppVisible()
    }

    override fun onPause() {
        super.onPause()
        vm.updater.onAppHidden()
    }

    private enum class Screen { WEATHER, PLACES, SETTINGS, RADAR }

    @Composable
    private fun Root() {
        var screen by rememberSaveable { mutableStateOf(Screen.WEATHER) }
        var targetPage by rememberSaveable { mutableIntStateOf(-1) }
        val pages by vm.pages.collectAsStateWithLifecycle()
        val states by vm.states.collectAsStateWithLifecycle()
        val locating by vm.locating.collectAsStateWithLifecycle()
        val problem by vm.locationProblem.collectAsStateWithLifecycle()
        val openPlace by vm.openPlace.collectAsStateWithLifecycle()
        var radarPlace by rememberSaveable { mutableStateOf<String?>(null) }
        var dayDetail by rememberSaveable { mutableStateOf<String?>(null) } // « idDuLieu|2026-12-03 »

        // Premier lancement : position (approximative suffit), puis notifications
        val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
        val locationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            vm.onLocationPermissionResult()
            if (Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        val askLocation = { locationLauncher.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION)) }
        LaunchedEffect(Unit) {
            if (!vm.store.askedPermissions) {
                vm.store.askedPermissions = true
                askLocation()
            }
        }

        when (screen) {
            Screen.PLACES -> {
                BackHandler { screen = Screen.WEATHER }
                PlacesScreen(vm, onBack = { screen = Screen.WEATHER }, onAskLocation = askLocation,
                    onOpen = { index -> targetPage = index; screen = Screen.WEATHER })
                return
            }
            Screen.SETTINGS -> {
                BackHandler { screen = Screen.WEATHER }
                SettingsScreen(vm, onBack = { screen = Screen.WEATHER })
                return
            }
            Screen.RADAR -> {
                val place = pages.firstOrNull { it.id == radarPlace } ?: pages.firstOrNull()
                BackHandler { screen = Screen.WEATHER }
                if (place != null) { RadarScreen(place, onBack = { screen = Screen.WEATHER }); return }
                screen = Screen.WEATHER
            }
            Screen.WEATHER -> Unit
        }

        if (pages.isEmpty()) {
            // Ni position ni ville : on invite à en ajouter une
            Box(Modifier.fillMaxSize()) {
                SkyBackground(moodOf(null))
                Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                    app.nuage.ui.GlyphIcon(app.nuage.ui.Glyph.CLOUD, 72.dp)
                    Text("Ajoute une ville pour voir sa météo.", color = Color.White, fontSize = 16.sp)
                    TextButton(onClick = { screen = Screen.PLACES }) { Text("Ajouter une ville", color = Color.White, fontWeight = FontWeight.SemiBold) }
                }
            }
            return
        }

        val pager = rememberPagerState(pageCount = { pages.size })
        LaunchedEffect(targetPage, pages.size) {
            if (targetPage in pages.indices) { pager.scrollToPage(targetPage); targetPage = -1 }
        }
        // Ouverture depuis un widget ou une notification : page de ce lieu
        LaunchedEffect(openPlace, pages) {
            val id = openPlace ?: return@LaunchedEffect
            val i = pages.indexOfFirst { it.id == id }
            if (i >= 0) { screen = Screen.WEATHER; pager.scrollToPage(i); vm.consumeOpenPlace() }
            else if (pages.isNotEmpty() && id != app.nuage.data.Place.CURRENT_ID) vm.consumeOpenPlace()
        }
        val current = pages.getOrNull(pager.currentPage) ?: pages.first()
        val mood = moodOf(states[current.id]?.forecast)
        Box(Modifier.fillMaxSize()) {
            // Ciel animé selon le temps du lieu affiché (fondu en changeant de page)
            Crossfade(mood, animationSpec = tween(600), label = "ciel") { m -> SkyBackground(m) }
            HorizontalPager(pager, Modifier.fillMaxSize(), key = { pages.getOrNull(it)?.id ?: it }) { i ->
                val place = pages.getOrNull(i) ?: return@HorizontalPager
                WeatherPage(
                    place, states[place.id], locating, if (place.isCurrent) problem else null,
                    onRefresh = { vm.refresh(place) },
                    onFixLocation = { p ->
                        when (p) {
                            LocationProblem.DISABLED -> runCatching { startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }
                            LocationProblem.NO_PERMISSION -> askLocation()
                            LocationProblem.NOT_FOUND -> vm.refresh(place)
                        }
                    },
                    onOpenDay = { d -> dayDetail = "${place.id}|$d" },
                    onOpenRadar = { radarPlace = place.id; screen = Screen.RADAR },
                    bottomPadding = 64.dp,
                )
            }
            // Barre du bas : villes, pages (flèche pour « Ma position »), réglages
            Row(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(0x00000000), Color(0xCC000000).copy(alpha = 0.55f), Color(0xE6000000).copy(alpha = 0.75f))))
                    .navigationBarsPadding().padding(start = 8.dp, end = 8.dp, top = 14.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { radarPlace = current.id; screen = Screen.RADAR }) { Icon(Icons.Rounded.Map, "Radar de pluie", tint = Color.White) }
                IconButton(onClick = { screen = Screen.PLACES }) { Icon(Icons.AutoMirrored.Rounded.List, "Villes", tint = Color.White) }
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    pages.forEachIndexed { i, p ->
                        val on = i == pager.currentPage
                        val tint = Color.White.copy(alpha = if (on) 1f else 0.4f)
                        Box(Modifier.padding(horizontal = 4.dp).size(14.dp), contentAlignment = Alignment.Center) {
                            if (p.isCurrent) Icon(Icons.Rounded.NearMe, null, tint = tint, modifier = Modifier.size(12.dp))
                            else Box(Modifier.size(7.dp).clip(CircleShape).background(tint))
                        }
                    }
                }
                Box(Modifier.size(48.dp))
                IconButton(onClick = { screen = Screen.SETTINGS }) { Icon(Icons.Rounded.Settings, "Réglages", tint = Color.White) }
            }
        }
        // Détail d'un jour (feuille par-dessus la page)
        dayDetail?.let { key ->
            val (id, date) = key.split("|").let { it[0] to it.getOrNull(1) }
            val place = pages.firstOrNull { it.id == id }
            val f = place?.let { states[it.id]?.forecast }
            val day = runCatching { java.time.LocalDate.parse(date) }.getOrNull()
            if (place == null || f == null || day == null || f.daily.isEmpty()) { dayDetail = null; return@let }
            DayDetailSheet(place, f, day, onDismiss = { dayDetail = null })
        }
    }
}
