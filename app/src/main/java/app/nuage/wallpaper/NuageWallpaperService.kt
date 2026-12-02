package app.nuage.wallpaper

import android.app.KeyguardManager
import android.app.WallpaperManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.service.wallpaper.WallpaperService
import android.view.SurfaceHolder
import app.nuage.NuageApp
import app.nuage.data.Store
import app.nuage.work.Background
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant

/**
 * Fond d'écran animé de Nuage : le temps qu'il fait là où tu es, la Terre vue de l'espace ou
 * la Lune. Il lit les prévisions et la position que Nuage a déjà (aucune requête ni recherche
 * de position en plus) et ne dessine rien quand il n'est pas visible.
 */
class NuageWallpaperService : WallpaperService() {

    override fun onCreateEngine(): Engine = SceneEngine()

    private inner class SceneEngine : Engine() {

        private val app get() = applicationContext as NuageApp
        private val handler = Handler(Looper.getMainLooper())
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        private val weatherScene = WeatherScene()
        private val spaceScene = SpaceScene(applicationContext)

        private var visible = false
        private var width = 0
        private var height = 0
        private var mode = Store.WallpaperMode.WEATHER

        private var weather: WeatherNow? = null
        private var lat = DEFAULT_LAT
        private var lon = DEFAULT_LON
        private var lastData = 0L
        private var lastRefreshAsk = 0L

        // Terre / Lune : image calculée en arrière-plan, refaite quand l'heure ou le lieu changent
        private var body: Bitmap? = null
        private var bodyKey = ""
        private var bodyAt = 0L
        private var rendering: Job? = null
        private var smallMoon: Bitmap? = null
        private var smallMoonAt = 0L

        // 0 = vue de l'écran verrouillé, 1 = écran d'accueil
        private var progress = 1f
        private var animFrom = 1f
        private var animTo = 1f
        private var animStart = 0L

        // Temps de l'animation du ciel : n'avance que pendant l'animation (figé ensuite, sans saut)
        private var skyTime = 0L
        private var lastFrameAt = SystemClock.uptimeMillis()
        // Mode « quelques secondes » : fin de l'animation en cours
        private var briefEnd = 0L
        // Ciel météo vu sur l'écran verrouillé : il rejouera son animation au déverrouillage
        private var weatherLocked = false

        private val screenReceiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                when (intent.action) {
                    // Déverrouillé : la Terre s'éloigne pour laisser la place aux icônes
                    Intent.ACTION_USER_PRESENT -> animateTo(1f)
                    // Écran éteint : la prochaine fois, on repart de la vue rapprochée
                    Intent.ACTION_SCREEN_OFF -> { progress = targetForState(); animFrom = progress; animTo = progress }
                }
            }
        }

        override fun onCreate(surfaceHolder: SurfaceHolder) {
            super.onCreate(surfaceHolder)
            setOffsetNotificationsEnabled(false)
            val filter = IntentFilter().apply { addAction(Intent.ACTION_USER_PRESENT); addAction(Intent.ACTION_SCREEN_OFF) }
            androidx.core.content.ContextCompat.registerReceiver(applicationContext, screenReceiver, filter,
                androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED)
            scope.launch {
                app.store.wallpaperMotion.collect { if (visible) { startBrief(); handler.removeCallbacks(frame); drawFrame() } }
            }
            scope.launch {
                app.store.wallpaperMode.collect { m ->
                    mode = m
                    bodyKey = ""
                    if (visible) { refreshData(force = true); drawFrame() }
                }
            }
        }

        override fun onDestroy() {
            runCatching { applicationContext.unregisterReceiver(screenReceiver) }
            handler.removeCallbacksAndMessages(null)
            scope.cancel()
            super.onDestroy()
        }

        override fun onSurfaceChanged(holder: SurfaceHolder, format: Int, w: Int, h: Int) {
            super.onSurfaceChanged(holder, format, w, h)
            width = w
            height = h
            bodyKey = ""
            drawFrame()
        }

        override fun onSurfaceDestroyed(holder: SurfaceHolder) {
            visible = false
            handler.removeCallbacksAndMessages(null)
            super.onSurfaceDestroyed(holder)
        }

        override fun onVisibilityChanged(v: Boolean) {
            visible = v
            handler.removeCallbacksAndMessages(null)
            if (v) {
                // Pas d'animation en cours : on se place directement sur la bonne vue
                if (animFrom == animTo) { progress = targetForState(); animFrom = progress; animTo = progress }
                weatherLocked = isLocked()
                lastFrameAt = SystemClock.uptimeMillis()
                startBrief()
                refreshData(force = false)
                drawFrame()
            }
        }

        private fun isLocked() = getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true

        /** Relance la courte animation (à chaque apparition du fond, et au déverrouillage). */
        private fun startBrief() { briefEnd = SystemClock.uptimeMillis() + BRIEF_MS }

        /**
         * Vitesse de l'animation du ciel (0 = figé) : en mode « quelques secondes », elle ralentit
         * pendant la dernière seconde pour s'arrêter en douceur.
         */
        private fun skySpeed(now: Long): Float = when {
            powerSave() -> 0f
            else -> when (app.store.wallpaperMotion.value) {
                Store.WallpaperMotion.ALWAYS -> 1f
                Store.WallpaperMotion.STILL -> 0f
                Store.WallpaperMotion.BRIEF -> ((briefEnd - now) / SLOW_DOWN_MS.toFloat()).coerceIn(0f, 1f)
            }
        }

        /** Vue attendue : verrouillé ou non (et fonds séparés écran verrouillé / accueil, Android 14+). */
        private fun targetForState(): Float {
            if (Build.VERSION.SDK_INT >= 34) {
                val flags = wallpaperFlags
                if (flags == WallpaperManager.FLAG_LOCK) return 0f
                if (flags == WallpaperManager.FLAG_SYSTEM) return 1f
            }
            if (isPreview) return 1f
            val km = getSystemService(KeyguardManager::class.java)
            return if (km?.isKeyguardLocked == true) 0f else 1f
        }

        private fun animateTo(target: Float) {
            // Fonds séparés (écran verrouillé seul, ou accueil seul) : pas de transition, juste la bonne vue
            if (Build.VERSION.SDK_INT >= 34 && wallpaperFlags != (WallpaperManager.FLAG_LOCK or WallpaperManager.FLAG_SYSTEM)) {
                progress = targetForState(); animFrom = progress; animTo = progress
                if (visible) { handler.removeCallbacksAndMessages(null); drawFrame() }
                return
            }
            animFrom = progress
            animTo = target
            animStart = SystemClock.uptimeMillis()
            if (visible) { handler.removeCallbacksAndMessages(null); drawFrame() }
        }

        /** Prévisions et position du lieu principal (celui des widgets), relues au plus une fois par minute. */
        private fun refreshData(force: Boolean) {
            val now = System.currentTimeMillis()
            if (!force && now - lastData < 60_000) return
            lastData = now
            val place = Background.primaryPlace(app)
            if (place != null) { lat = place.lat; lon = place.lon }
            val f = place?.let { app.repo.loadCached(it) }
            weather = f?.let { weatherNow(it) }
            // Prévisions anciennes (téléphone resté hors ligne, mise à jour retardée) : on en redemande,
            // une fois par demi-heure au plus, par la même mise à jour que les widgets
            if (place != null && (f == null || now - f.fetchedAt > 2 * 3_600_000L) && now - lastRefreshAsk > 30 * 60_000L) {
                lastRefreshAsk = now
                Background.refreshNow(applicationContext)
            }
        }

        private val frame = Runnable { drawFrame() }

        /** Écran verrouillé (Terre, Lune) : déverrouillé ? Sans rien redessiner tant que ce n'est pas le cas. */
        private val unlockCheck: Runnable = object : Runnable {
            override fun run() {
                if (!visible) return
                if (mode == Store.WallpaperMode.WEATHER) {
                    // Déverrouillé : le ciel rejoue son animation sur l'écran d'accueil
                    if (!weatherLocked) return
                    if (isLocked()) { handler.postDelayed(this, 330L); return }
                    weatherLocked = false
                    startBrief()
                    lastFrameAt = SystemClock.uptimeMillis()
                    handler.removeCallbacks(frame)
                    drawFrame()
                    return
                }
                if (animFrom != animTo || progress != 0f) return
                if (targetForState() == 1f) animateTo(1f) else handler.postDelayed(this, 330L)
            }
        }

        private fun drawFrame() {
            if (width == 0 || height == 0) return
            refreshData(force = false)
            val nowMs = SystemClock.uptimeMillis()
            val animating = animFrom != animTo
            if (animating) {
                val p = ((nowMs - animStart) / ANIM_MS.toFloat()).coerceIn(0f, 1f)
                progress = animFrom + (animTo - animFrom) * p
                if (p >= 1f) animFrom = animTo
            }
            val space = mode != Store.WallpaperMode.WEATHER
            if (space) ensureBody() else ensureSmallMoon()

            val holder = surfaceHolder
            val canvas = runCatching {
                if (Build.VERSION.SDK_INT >= 26) holder.lockHardwareCanvas() else holder.lockCanvas()
            }.getOrNull() ?: return
            try {
                if (space) {
                    val moon = mode == Store.WallpaperMode.MOON
                    val here = if (moon) null else Globe.project(lat, lon, centerLat(), lon)
                    spaceScene.draw(canvas, width.toFloat(), height.toFloat(), progress, body, moon, here)
                } else {
                    val speed = skySpeed(nowMs)
                    skyTime += ((nowMs - lastFrameAt).coerceIn(0L, 200L) * speed).toLong()
                    val t = (skyTime % 60_000L) / 60_000f
                    weatherScene.draw(canvas, width.toFloat(), height.toFloat(), weather, t, smallMoon)
                }
            } finally {
                runCatching { holder.unlockCanvasAndPost(canvas) }
            }
            lastFrameAt = nowMs

            if (!visible) return
            // Vue de l'écran verrouillé : on guette le déverrouillage (Android n'envoie pas toujours
            // « déverrouillé » au fond d'écran) ; une simple question au système, 3 fois par seconde
            val watchUnlock = (space && animFrom == animTo && progress == 0f) ||
                (!space && weatherLocked && app.store.wallpaperMotion.value == Store.WallpaperMotion.BRIEF)
            handler.removeCallbacks(unlockCheck)
            if (watchUnlock) handler.postDelayed(unlockCheck, 330L)
            // Prochaine image : fluide pendant une transition ou pour la pluie, sinon rare
            val delay = when {
                animFrom != animTo -> 16L
                space -> 60_000L
                // Ciel figé (fin des quelques secondes, ciel fixe, économie de batterie) : une image par minute
                skySpeed(nowMs) == 0f -> 60_000L
                else -> 1000L / weatherScene.fps(weather)
            }
            handler.postDelayed(frame, delay)
        }

        private fun powerSave(): Boolean = getSystemService(PowerManager::class.java)?.isPowerSaveMode == true

        /** Latitude du centre de la Terre affichée : un peu au sud, pour que ta position soit dans la partie visible. */
        private fun centerLat() = (lat - 18).coerceIn(-60.0, 60.0)

        /** Image de la Terre ou de la Lune : refaite toutes les 5 min (Terre) ou 30 min (Lune), ou si le lieu change. */
        private fun ensureBody() {
            val moon = mode == Store.WallpaperMode.MOON
            val size = spaceScene.renderSize(moon, width, height)
            val key = "$mode|$size|${"%.1f".format(lat)}|${"%.1f".format(lon)}"
            val maxAge = if (moon) 30 * 60_000L else 5 * 60_000L
            if (key == bodyKey && System.currentTimeMillis() - bodyAt < maxAge) return
            if (rendering?.isActive == true) return
            val southern = lat < 0
            val la = centerLat()
            val lo = lon
            rendering = scope.launch {
                val bmp = withContext(Dispatchers.Default) {
                    runCatching {
                        if (moon) Globe.renderMoon(applicationContext, size, Instant.now(), southern)
                        else Globe.renderEarth(applicationContext, size, la, lo, Instant.now())
                    }.getOrNull()
                }
                if (bmp != null) {
                    body = bmp
                    bodyKey = key
                    bodyAt = System.currentTimeMillis()
                    if (visible) { handler.removeCallbacks(frame); drawFrame() }
                }
            }
        }

        /** Petite lune du ciel de nuit (mode Météo), refaite toutes les heures. */
        private fun ensureSmallMoon() {
            if (smallMoon != null && System.currentTimeMillis() - smallMoonAt < 3_600_000L) return
            if (rendering?.isActive == true) return
            val southern = lat < 0
            rendering = scope.launch {
                val bmp = withContext(Dispatchers.Default) {
                    runCatching { Globe.renderMoon(applicationContext, 220, Instant.now(), southern) }.getOrNull()
                }
                if (bmp != null) { smallMoon = bmp; smallMoonAt = System.currentTimeMillis() }
            }
        }
    }

    companion object {
        private const val ANIM_MS = 700L
        // Animation courte : 5 s, dont la dernière seconde au ralenti
        private const val BRIEF_MS = 5_000L
        private const val SLOW_DOWN_MS = 1_200L
        // Centre de la France, tant qu'aucun lieu n'est connu
        private const val DEFAULT_LAT = 46.6
        private const val DEFAULT_LON = 2.4

        fun component(context: Context) = ComponentName(context, NuageWallpaperService::class.java)

        /** Le fond d'écran de Nuage est-il celui du téléphone ? */
        fun isActive(context: Context): Boolean =
            runCatching { WallpaperManager.getInstance(context).wallpaperInfo?.component == component(context) }.getOrDefault(false)
    }
}
