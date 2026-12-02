package app.nuage.wallpaper

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.ui.Modifier
import app.nuage.NuageApp
import app.nuage.ui.Nuage
import app.nuage.ui.NuageTheme
import app.nuage.ui.WallpaperSection

/** Ouvert depuis le sélecteur de fonds d'écran d'Android (« Paramètres »). */
class WallpaperSettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val store = (application as NuageApp).store
        setContent {
            NuageTheme {
                LazyColumn(Modifier.fillMaxSize().background(Nuage.colors.background).statusBarsPadding()) {
                    item { WallpaperSection(store) }
                }
            }
        }
    }
}
