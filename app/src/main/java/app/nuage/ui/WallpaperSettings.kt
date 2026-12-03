package app.nuage.ui

import android.app.WallpaperManager
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nuage.NuageApp
import app.nuage.data.Store
import app.nuage.wallpaper.Globe
import app.nuage.wallpaper.NuageWallpaperService
import app.nuage.wallpaper.SpaceScene
import app.nuage.wallpaper.WeatherScene
import app.nuage.wallpaper.weatherNow
import app.nuage.work.Background
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant

/** Réglages du fond d'écran : ce qu'il montre, aperçu, et bouton pour l'appliquer. */
@Composable
fun WallpaperSection(store: Store, title: String = "Fond d'écran") {
    val c = Nuage.colors
    val context = LocalContext.current
    val app = context.applicationContext as NuageApp
    val mode by store.wallpaperMode.collectAsStateWithLifecycle()
    val motion by store.wallpaperMotion.collectAsStateWithLifecycle()
    var active by remember { mutableStateOf(NuageWallpaperService.isActive(context)) }
    LifecycleResumeEffect(Unit) { active = NuageWallpaperService.isActive(context); onPauseOrDispose { } }

    Section(title,
        "Le temps qu'il fait là où tu es, la Terre éclairée comme en ce moment (lumières des villes côté nuit, ta position " +
            "en vert) ou la Lune dans sa phase du jour. Il utilise les prévisions et la position que Nuage a déjà : aucune " +
            "requête ni recherche de position en plus, et rien n'est dessiné quand il est caché (appli ouverte, écran éteint). " +
            "La Terre et la Lune ne bougent qu'une fois toutes les quelques minutes ; le ciel animé se fige en économie " +
            "de batterie. Pour qu'il suive tes " +
            "déplacements, active « Position en arrière-plan ». Images de la Terre et de la Lune : NASA.") {
        ChoiceRow("Afficher", listOf(Store.WallpaperMode.WEATHER to "Météo", Store.WallpaperMode.EARTH to "Terre",
            Store.WallpaperMode.MOON to "Lune"), mode) { store.setWallpaperMode(it) }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally)) {
            if (mode == Store.WallpaperMode.WEATHER) {
                Preview("Maintenant") { WeatherPreview(app) }
            } else {
                Preview("Verrouillé") { SpacePreview(app, mode == Store.WallpaperMode.MOON, progress = 0f) }
                Preview("Accueil") { SpacePreview(app, mode == Store.WallpaperMode.MOON, progress = 1f) }
            }
        }
        if (mode == Store.WallpaperMode.WEATHER) {
            ChoiceRow("Animation", listOf(Store.WallpaperMotion.BRIEF to "5 s", Store.WallpaperMotion.ALWAYS to "Continue",
                Store.WallpaperMotion.STILL to "Fixe"), motion) { store.setWallpaperMotion(it) }
            Text(when (motion) {
                Store.WallpaperMotion.BRIEF -> "Le ciel s'anime 5 secondes quand tu allumes l'écran, déverrouilles ou reviens à l'accueil, " +
                    "puis se fige : presque rien en batterie."
                Store.WallpaperMotion.ALWAYS -> "Pluie, neige et nuages bougent tant que le fond est visible."
                Store.WallpaperMotion.STILL -> "Image fixe, mise à jour chaque minute : le plus économe."
            }, color = c.textSecondary, fontSize = 13.sp, modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 6.dp))
        }
        Button(
            onClick = {
                val intent = Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
                    .putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, NuageWallpaperService.component(context))
                runCatching { context.startActivity(intent) }
                    .recoverCatching { context.startActivity(Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER)) }
            },
            colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent),
            modifier = Modifier.fillMaxWidth().padding(16.dp),
        ) { Text(if (active) "Fond d'écran actif · Modifier" else "Utiliser comme fond d'écran") }
    }
}

@Composable
private fun Preview(label: String, content: @Composable () -> Unit) {
    val c = Nuage.colors
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.width(130.dp).aspectRatio(9f / 19.5f).clip(RoundedCornerShape(16.dp)).background(androidx.compose.ui.graphics.Color.Black)) { content() }
        Text(label, color = c.textSecondary, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun WeatherPreview(app: NuageApp) {
    val now = remember {
        Background.primaryPlace(app)?.let { app.repo.loadCached(it) }?.let { weatherNow(it) }
    }
    val scene = remember { WeatherScene() }
    val moon by produceState<Bitmap?>(null) {
        val lat = Background.primaryPlace(app)?.lat ?: 46.6
        value = withContext(Dispatchers.Default) { runCatching { Globe.renderMoon(app, 120, Instant.now(), lat < 0) }.getOrNull() }
    }
    Canvas(Modifier.fillMaxSize()) {
        drawIntoCanvas { scene.draw(it.nativeCanvas, size.width, size.height, now, 0.35f, moon) }
    }
}

@Composable
private fun SpacePreview(app: NuageApp, moon: Boolean, progress: Float) {
    val scene = remember { SpaceScene(app) }
    val place = remember { Background.primaryPlace(app) }
    val lat = place?.lat ?: 46.6
    val lon = place?.lon ?: 2.4
    val centerLat = (lat - 18).coerceIn(-60.0, 60.0)
    val widthPx = with(LocalDensity.current) { 130.dp.toPx() }
    val heightPx = widthPx * 19.5f / 9f
    val body by produceState<Bitmap?>(null, moon) {
        val size = scene.renderSize(moon, widthPx.toInt(), heightPx.toInt())
        value = withContext(Dispatchers.Default) {
            runCatching {
                if (moon) Globe.renderMoon(app, size, Instant.now(), lat < 0) else Globe.renderEarth(app, size, centerLat, lon, Instant.now())
            }.getOrNull()
        }
    }
    Canvas(Modifier.fillMaxSize()) {
        val here = if (moon) null else Globe.project(lat, lon, centerLat, lon)
        drawIntoCanvas { scene.draw(it.nativeCanvas, size.width, size.height, progress, body, moon, here) }
    }
}
