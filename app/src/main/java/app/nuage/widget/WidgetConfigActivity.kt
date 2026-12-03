package app.nuage.widget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.nuage.NuageApp
import app.nuage.data.Place
import app.nuage.ui.Nuage
import app.nuage.ui.NuageTheme
import app.nuage.work.Background

/**
 * Choix du lieu d'un widget : automatique (Ma position, sinon la première ville), Ma position, ou une ville.
 * Ouvert à l'ajout du widget, et ensuite par appui long sur le widget › Configurer (Android 12+).
 */
class WidgetConfigActivity : ComponentActivity() {

    private var widgetId = AppWidgetManager.INVALID_APPWIDGET_ID

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        widgetId = intent?.extras?.getInt(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
        // Quitter sans choisir annule l'ajout du widget (règle d'Android)
        setResult(Activity.RESULT_CANCELED, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) { finish(); return }
        val store = (application as NuageApp).store
        val current = store.widgetPlace(widgetId)
        val options = buildList {
            add(Triple<String?, String, String>(null, "Automatique", "Ma position si elle est activée, sinon la première ville"))
            if (store.useLocation.value) add(Triple(Place.CURRENT_ID, "Ma position", store.current.value?.takeIf { store.locationName.value == 0 }?.name ?: "Suit l'endroit où tu es"))
            store.places.value.forEach { add(Triple(it.id, it.name, it.detail)) }
        }
        setContent { NuageTheme { Screen(options, current) { choose(it) } } }
    }

    private fun choose(placeId: String?) {
        (application as NuageApp).store.setWidgetPlace(widgetId, placeId)
        NuageWidget.updateAll(this)
        Background.refreshNow(this)
        setResult(Activity.RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
        finish()
    }

    @Composable
    private fun Screen(options: List<Triple<String?, String, String>>, current: String?, onChoose: (String?) -> Unit) {
        val c = Nuage.colors
        LazyColumn(Modifier.fillMaxSize().background(c.background), contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                Text("Lieu du widget", color = c.text, fontSize = 26.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.statusBarsPadding().padding(start = 20.dp, top = 20.dp, bottom = 4.dp))
                Text("Pour ajouter une ville, ouvre Nuage › liste des villes.", color = c.textSecondary, fontSize = 14.sp,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 12.dp))
            }
            items(options, key = { it.first ?: "auto" }) { (id, name, detail) ->
                Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp))
                    .background(c.surface).clickable { onChoose(id) }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(name, color = c.text, fontSize = 17.sp)
                        if (detail.isNotBlank()) Text(detail, color = c.textSecondary, fontSize = 13.sp)
                    }
                    if (id == current) Icon(Icons.Rounded.Check, "Choisi", tint = c.accent)
                }
            }
            item { Text("", modifier = Modifier.navigationBarsPadding()) }
        }
    }
}
