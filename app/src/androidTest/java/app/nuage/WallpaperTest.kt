package app.nuage

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.nuage.data.CurrentWeather
import app.nuage.data.DayWeather
import app.nuage.data.Forecast
import app.nuage.data.HourWeather
import app.nuage.data.WeatherCodes
import app.nuage.ui.SkyMood
import app.nuage.wallpaper.Globe
import app.nuage.wallpaper.SpaceScene
import app.nuage.wallpaper.WeatherNow
import app.nuage.wallpaper.WeatherScene
import app.nuage.wallpaper.weatherNow
import app.nuage.widget.NuageWidget
import app.nuage.ui.drawMoonPhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime

/** Fond d'écran : calculs astronomiques, météo de l'heure, et rendu de chaque scène (images à vérifier à l'œil). */
@RunWith(AndroidJUnit4::class)
class WallpaperTest {

    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val outDir get() = File(context.getExternalFilesDir(null), "wallpaper-test").apply { mkdirs() }

    @Test fun subSolarPointIsRight() {
        // Solstice de juin à midi UTC : soleil au zénith sur le tropique du Cancer, vers le méridien de Greenwich
        val s = Globe.subSolar(Instant.parse("2026-06-21T12:00:00Z"))
        assertEquals(23.44, s.lat, 0.1)
        assertEquals(0.0, s.lon, 1.0)
        // Équinoxe de mars à 18 h UTC : équateur, 90° ouest
        val e = Globe.subSolar(Instant.parse("2026-03-20T18:00:00Z"))
        assertEquals(0.0, e.lat, 0.3)
        assertEquals(-90.0, e.lon, 2.5)
        // Paris : soleil haut à midi l'été, sous l'horizon à minuit
        assertTrue(Globe.sunAltitude(48.85, 2.35, Instant.parse("2026-06-21T12:00:00Z")) > 60)
        assertTrue(Globe.sunAltitude(48.85, 2.35, Instant.parse("2026-06-21T23:00:00Z")) < 0)
    }

    @Test fun projectionPutsCenterInMiddle() {
        val c = Globe.project(45.0, 4.0, 45.0, 4.0)!!
        assertEquals(0.0, c.first, 1e-9)
        assertEquals(0.0, c.second, 1e-9)
        // Plus au nord : plus haut ; de l'autre côté de la Terre : caché
        assertTrue(Globe.project(60.0, 4.0, 45.0, 4.0)!!.second > 0)
        assertNull(Globe.project(-45.0, -176.0, 45.0, 4.0))
    }

    private fun forecast(currentAt: LocalDateTime, codeNow: Int, hourly: List<Pair<LocalDateTime, Int>>, day: LocalDate): Forecast {
        val cur = CurrentWeather(currentAt, 10.0, 9.0, 80, true, 0.0, codeNow, 1015.0, 10.0, 200, 20.0, 1.0)
        val hours = hourly.map { (t, code) -> HourWeather(t, 10.0, 50, if (code >= 61) 2.0 else 0.0, code, 10.0, 20.0, t.hour in 8..17, 0.0) }
        val d = DayWeather(day, codeNow, 12.0, 4.0, 0.0, 0, 0.0, day.atTime(8, 0), day.atTime(17, 0), 2.0, 10.0, 20.0)
        return Forecast(cur, hours, listOf(d), emptyList(), "Europe/Paris", System.currentTimeMillis())
    }

    @Test fun weatherFollowsTheHourWithoutNetwork() {
        val zone = ZoneId.of("Europe/Paris")
        val day = LocalDate.of(2026, 12, 3)
        // Données téléchargées à 9 h (ciel bleu) ; à 14 h il pleut d'après la prévision horaire
        val f = forecast(day.atTime(9, 0), 0, (0..23).map { day.atTime(it, 0) to (if (it >= 13) 63 else 0) }, day)
        val at9 = weatherNow(f, ZonedDateTime.of(day.atTime(9, 20), zone).toInstant())
        assertEquals(WeatherCodes.Kind.CLEAR, at9.mood.kind)
        val at14 = weatherNow(f, ZonedDateTime.of(day.atTime(14, 10), zone).toInstant())
        assertEquals(WeatherCodes.Kind.RAIN, at14.mood.kind)
        assertEquals(2.0, at14.precipitation, 0.0)
        // Course du soleil : lever 8 h, coucher 17 h ; à 14 h 10, 370 min sur 540
        assertEquals(370f / 540f, at14.dayProgress!!, 0.01f)
        // Doré près du coucher, nuit ensuite
        assertEquals(SkyMood.Phase.GOLDEN, weatherNow(f, ZonedDateTime.of(day.atTime(16, 40), zone).toInstant()).mood.phase)
        assertEquals(SkyMood.Phase.NIGHT, weatherNow(f, ZonedDateTime.of(day.atTime(21, 0), zone).toInstant()).mood.phase)
        assertNull(weatherNow(f, ZonedDateTime.of(day.atTime(21, 0), zone).toInstant()).dayProgress)
    }

    private fun save(name: String, w: Int, h: Int, draw: (Canvas) -> Unit) {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        draw(Canvas(bmp))
        File(outDir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun rendersEveryWeather() {
        val scene = WeatherScene()
        val moon = Globe.renderMoon(context, 220, Instant.now(), southern = false)
        val w = 540; val h = 1170
        val cases = listOf(
            "clair_matin" to WeatherNow(SkyMood(WeatherCodes.Kind.CLEAR, SkyMood.Phase.DAY), 0.0, 0.2f),
            "clair_midi" to WeatherNow(SkyMood(WeatherCodes.Kind.CLEAR, SkyMood.Phase.DAY), 0.0, 0.5f),
            "coucher" to WeatherNow(SkyMood(WeatherCodes.Kind.CLEAR, SkyMood.Phase.GOLDEN), 0.0, 0.97f),
            "nuit_claire" to WeatherNow(SkyMood(WeatherCodes.Kind.CLEAR, SkyMood.Phase.NIGHT), 0.0, null),
            "eclaircies" to WeatherNow(SkyMood(WeatherCodes.Kind.PARTLY, SkyMood.Phase.DAY), 0.0, 0.4f),
            "couvert" to WeatherNow(SkyMood(WeatherCodes.Kind.CLOUDY, SkyMood.Phase.DAY), 0.0, 0.5f),
            "brouillard" to WeatherNow(SkyMood(WeatherCodes.Kind.FOG, SkyMood.Phase.DAY), 0.0, 0.5f),
            "pluie_faible" to WeatherNow(SkyMood(WeatherCodes.Kind.RAIN, SkyMood.Phase.DAY), 0.3, 0.5f),
            "forte_pluie" to WeatherNow(SkyMood(WeatherCodes.Kind.RAIN, SkyMood.Phase.DAY), 4.0, 0.5f),
            "orage" to WeatherNow(SkyMood(WeatherCodes.Kind.STORM, SkyMood.Phase.DAY), 3.0, 0.5f),
            "neige" to WeatherNow(SkyMood(WeatherCodes.Kind.SNOW, SkyMood.Phase.DAY), 1.0, 0.5f),
            "nuit_nuageuse" to WeatherNow(SkyMood(WeatherCodes.Kind.PARTLY, SkyMood.Phase.NIGHT), 0.0, null),
        )
        cases.forEach { (name, now) -> save("meteo_$name", w, h) { scene.draw(it, w.toFloat(), h.toFloat(), now, 0.42f, moon) } }
        assertEquals(cases.size, outDir.listFiles()!!.count { it.name.startsWith("meteo_") })
    }

    @Test fun rendersEarthAndMoonQuickly() {
        val space = SpaceScene(context)
        val w = 1080; val h = 2340
        val size = space.renderSize(false, w, h)
        val t0 = System.nanoTime()
        val earth = Globe.renderEarth(context, size, 27.4, 4.39, Instant.now())
        val earthMs = (System.nanoTime() - t0) / 1_000_000
        val t1 = System.nanoTime()
        val moon = Globe.renderMoon(context, space.renderSize(true, w, h), Instant.now(), southern = false)
        val moonMs = (System.nanoTime() - t1) / 1_000_000
        android.util.Log.i("NuageTest", "Terre $size px : $earthMs ms ; Lune : $moonMs ms")
        assertNotNull(earth)
        // Calculé toutes les 5 minutes au plus : doit rester bref
        assertTrue("Terre : $earthMs ms", earthMs < 5000)
        // Midi à Saint-Étienne en été : le centre de la Terre est éclairé
        val noon = Globe.renderEarth(context, 200, 45.4, 4.39, Instant.parse("2026-06-21T11:00:00Z"))
        val midnight = Globe.renderEarth(context, 200, 45.4, 4.39, Instant.parse("2026-06-21T23:00:00Z"))
        // Luminosité moyenne de toute la face visible (les villes éclairées comptent peu)
        fun lum(b: android.graphics.Bitmap): Long {
            var sum = 0L
            for (y in 0 until b.height) for (x in 0 until b.width) { val p = b.getPixel(x, y); sum += (p shr 16 and 255) + (p shr 8 and 255) + (p and 255) }
            return sum
        }
        val day = lum(noon); val night = lum(midnight)
        // À minuit en juin, le nord de la face visible est déjà au jour (soleil de minuit) : rapport ~2,7
        assertTrue("jour $day / nuit $night", day > 2 * night)
        save("terre_verrouille", w / 2, h / 2) { space.draw(it, w / 2f, h / 2f, 0f, earth, false, Globe.project(45.4, 4.39, 27.4, 4.39)) }
        save("lune_accueil", w / 2, h / 2) { space.draw(it, w / 2f, h / 2f, 1f, moon, true, null) }
    }

    @Test fun rendersEveryIcon() {
        app.nuage.ui.Glyph.entries.forEach { g ->
            val b = app.nuage.ui.glyphBitmap(g, 192)
            File(outDir, "glyph_${g.name.lowercase()}.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        listOf(0.06 to 0.03, 0.18 to 0.25, 0.25 to 0.5, 0.37 to 0.8, 0.5 to 1.0, 0.62 to 0.8, 0.75 to 0.5, 0.88 to 0.2).forEachIndexed { i, (p, f) ->
            save("moon_$i", 128, 128) { c ->
                androidx.compose.ui.graphics.drawscope.CanvasDrawScope().draw(androidx.compose.ui.unit.Density(1f),
                    androidx.compose.ui.unit.LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(c),
                    androidx.compose.ui.geometry.Size(128f, 128f)) { drawMoonPhaseForTest(p, f) }
            }
        }
        assertEquals(app.nuage.ui.Glyph.entries.size, outDir.listFiles()!!.count { it.name.startsWith("glyph_") })
    }

    private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawMoonPhaseForTest(p: Double, f: Double) { drawMoonPhase(p, f) }

    /** Chaque variante du widget, avec les vraies prévisions de « Ma position », dessinée dans une image. */
    @Test fun rendersEveryWidget() {
        val nuage = context.applicationContext as NuageApp
        val place = nuage.store.current.value ?: return
        val f = nuage.repo.loadCached(place) ?: return
        val d = context.resources.displayMetrics.density
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            NuageWidget.allVariants(context, place, f).forEachIndexed { i, (size, rv) ->
                val w = ((size.width + 60) * d).toInt(); val h = ((size.height + 40) * d).toInt()
                val parent = android.widget.FrameLayout(context)
                val view = rv.apply(context, parent)
                view.measure(android.view.View.MeasureSpec.makeMeasureSpec(w, android.view.View.MeasureSpec.EXACTLY),
                    android.view.View.MeasureSpec.makeMeasureSpec(h, android.view.View.MeasureSpec.EXACTLY))
                view.layout(0, 0, w, h)
                val tv = view.findViewById<android.widget.TextView>(app.nuage.R.id.widget_place)
                assertNotNull("épingle de « Ma position »", tv?.compoundDrawables?.get(0))
                save("widget_$i", w, h) { c -> view.draw(c) }
            }
        }
    }
}
