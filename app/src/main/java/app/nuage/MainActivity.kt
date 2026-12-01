package app.nuage

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nuage.ui.MainViewModel
import app.nuage.ui.NuageTheme
import app.nuage.ui.PlacesScreen
import app.nuage.ui.SettingsScreen
import app.nuage.ui.WeatherPage
import app.nuage.ui.skyColors

class MainActivity : ComponentActivity() {

    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent { NuageTheme { Root() } }
    }

    override fun onResume() {
        super.onResume()
        // Retour dans l'appli (souvent après un déplacement) : position et prévisions à jour
        vm.refreshAll()
    }

    private enum class Screen { WEATHER, PLACES, SETTINGS }

    @Composable
    private fun Root() {
        var screen by rememberSaveable { mutableStateOf(Screen.WEATHER) }
        val pages by vm.pages.collectAsStateWithLifecycle()
        val states by vm.states.collectAsStateWithLifecycle()
        val locating by vm.locating.collectAsStateWithLifecycle()

        // Premier lancement : position (approximative suffit), puis notifications
        val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
        val locationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            vm.onLocationPermissionResult()
            if (Build.VERSION.SDK_INT >= 33) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        LaunchedEffect(Unit) {
            if (!vm.store.askedPermissions) {
                vm.store.askedPermissions = true
                locationLauncher.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION))
            }
        }

        when (screen) {
            Screen.PLACES -> {
                BackHandler { screen = Screen.WEATHER }
                PlacesScreen(vm, onBack = { screen = Screen.WEATHER },
                    onAskLocation = { locationLauncher.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION)) })
                return
            }
            Screen.SETTINGS -> {
                BackHandler { screen = Screen.WEATHER }
                SettingsScreen(vm, onBack = { screen = Screen.WEATHER })
                return
            }
            Screen.WEATHER -> Unit
        }

        if (pages.isEmpty()) {
            // Ni position ni ville : on invite à en ajouter une
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(skyColors(null))), contentAlignment = Alignment.Center) {
                androidx.compose.foundation.layout.Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("☁️", fontSize = 56.sp)
                    Text("Ajoute une ville pour voir sa météo.", color = Color.White, fontSize = 16.sp)
                    androidx.compose.material3.TextButton(onClick = { screen = Screen.PLACES }) {
                        Text("Ajouter une ville", color = Color.White, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            return
        }

        val pager = rememberPagerState(pageCount = { pages.size })
        val currentPage = pages.getOrNull(pager.currentPage) ?: pages.first()
        val sky = skyColors(states[currentPage.id]?.forecast)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(sky))) {
            HorizontalPager(pager, Modifier.fillMaxSize(), key = { pages.getOrNull(it)?.id ?: it }) { i ->
                val place = pages.getOrNull(i) ?: return@HorizontalPager
                WeatherPage(place, states[place.id], locating, onRefresh = { vm.refresh(place) }, topPadding = 96.dp)
            }
            // Barre du haut : lieu, points des pages, villes et réglages
            // Fond opaque (couleur du ciel) : le contenu qui défile passe dessous sans chevaucher le nom du lieu
            Box(Modifier.fillMaxWidth().background(sky.first()).statusBarsPadding().padding(horizontal = 8.dp, vertical = 4.dp)) {
                IconButton(onClick = { screen = Screen.PLACES }, modifier = Modifier.align(Alignment.CenterStart)) {
                    Icon(Icons.AutoMirrored.Rounded.List, "Villes", tint = Color.White)
                }
                androidx.compose.foundation.layout.Column(Modifier.align(Alignment.Center).padding(horizontal = 56.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Text((if (currentPage.isCurrent) "📍 " else "") + currentPage.name, color = Color.White, fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (pages.size > 1) {
                        Row(Modifier.padding(top = 4.dp)) {
                            pages.indices.forEach { i ->
                                Box(Modifier.padding(horizontal = 3.dp).size(6.dp).clip(CircleShape)
                                    .background(Color.White.copy(alpha = if (i == pager.currentPage) 1f else 0.4f)))
                            }
                        }
                    }
                }
                IconButton(onClick = { screen = Screen.SETTINGS }, modifier = Modifier.align(Alignment.CenterEnd)) {
                    Icon(Icons.Rounded.Settings, "Réglages", tint = Color.White)
                }
            }
        }
    }
}
