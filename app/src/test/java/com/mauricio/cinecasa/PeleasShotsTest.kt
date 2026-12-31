package com.mauricio.cinecasa

import android.app.Application
import android.graphics.Bitmap
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.mauricio.cinecasa.data.Catalog
import com.mauricio.cinecasa.data.Category
import com.mauricio.cinecasa.data.Channel
import com.mauricio.cinecasa.data.FightEvent
import com.mauricio.cinecasa.data.Fights
import com.mauricio.cinecasa.data.GuideLoader
import com.mauricio.cinecasa.data.GuideProg
import com.mauricio.cinecasa.data.Guide
import com.mauricio.cinecasa.data.Repo
import com.mauricio.cinecasa.data.Sports
import com.mauricio.cinecasa.ui.C
import com.mauricio.cinecasa.ui.CineTheme
import com.mauricio.cinecasa.ui.FightCardBody
import com.mauricio.cinecasa.ui.FightsScreen
import com.mauricio.cinecasa.ui.FocusMemory
import com.mauricio.cinecasa.ui.GuideScreen
import com.mauricio.cinecasa.ui.LocalCompact
import com.mauricio.cinecasa.ui.LocalNav
import com.mauricio.cinecasa.ui.Nav
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Capturas de Peleas y Guía. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w1000dp-h1500dp-mdpi")
class PeleasShotsTest {
    private val out = File("build/capturas").apply { mkdirs() }
    private val nav = Nav({}, {}, { _, _, _ -> }, { _, _ -> }, { FocusMemory() }, HashMap())
    @get:Rule val rule = androidx.compose.ui.test.junit4.createAndroidComposeRule<androidx.activity.ComponentActivity>()

    /** Los ejemplos, recorridos en el tiempo para que «hoy» sea el día en que se hicieron. */
    private fun events(): List<FightEvent> {
        val d = System.currentTimeMillis() - Peleas.AHORA
        val days = Math.floorDiv(d, 86_400_000L) * 86_400_000L
        val f = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm'Z'", java.util.Locale.US).apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }
        fun move(s: String) = f.format(java.util.Date(Sports.parseTime(s) + days))
        return Peleas.all().map { it.copy(date = move(it.date)) }
    }

    @Before fun setUp() {
        Repo.init(ApplicationProvider.getApplicationContext<Application>())
        C.dark = true
        Fotos.poner(ApplicationProvider.getApplicationContext<Application>())
        Repo.debugSetCatalog(Catalog(
            channels = (1..30).map { Channel(it, it, listOf("Canal 5", "Las Estrellas", "ESPN 2 MX", "UFC Fight Pass", "Azteca 7", "TUDN HD")[(it - 1) % 6], "foto://c/$it", "", "1", if (it == 2) 3 else 0) },
            liveCats = listOf(Category("1", "MÉXICO NACIONALES")),
        ))
        Fights.debugGet = { throw java.io.IOException("sin red en las pruebas") }
        Fights.debugSet(Fights.State(events(), System.currentTimeMillis()))
    }

    @org.junit.After fun tearDown() = Fotos.quitar()

    private fun shoot(name: String, compact: Boolean = false, w: Int = 960, h: Int = 540, content: @Composable () -> Unit) {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            CompositionLocalProvider(LocalNav provides nav, LocalCompact provides compact, LocalInspectionMode provides false) {
                CineTheme { Box(Modifier.size(w.dp, h.dp).background(C.Bg)) { content() } }
            }
        }
        rule.mainClock.advanceTimeBy(1500)
        repeat(4) { Thread.sleep(400); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); rule.mainClock.advanceTimeBy(400) }
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        rule.mainClock.advanceTimeBy(100)
        val v = rule.activity.window.decorView
        val full = Bitmap.createBitmap(maxOf(1, v.width), maxOf(1, v.height), Bitmap.Config.ARGB_8888)
        v.draw(android.graphics.Canvas(full))
        val b = Bitmap.createBitmap(full, 0, 0, minOf(w, full.width), minOf(h, full.height))
        File(out, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    // El ancho de la tele sin el menú lateral
    @Test fun p1PeleasTele() = shoot("p1_peleas_tele", w = 888) { FightsScreen() }
    @Test fun p2PeleasTeleCompleta() = shoot("p2_peleas_tele_completa", w = 888, h = 1500) { FightsScreen() }
    @Test fun p3PeleasCelular() = shoot("p3_peleas_celular", compact = true, w = 360, h = 1400) { FightsScreen() }
    @Test fun p4PeleasClaro() { C.dark = false; shoot("p4_peleas_claro", w = 888) { FightsScreen() } }
    @Test fun p5Cartelera() = shoot("p5_cartelera_tele", w = 888, h = 1000) { FightCardBody(events()[2]) }
    @Test fun p6Resultados() = shoot("p6_resultados_celular", compact = true, w = 360, h = 1100) { FightCardBody(events()[1]) }
    @Test fun p7BoxCelular() = shoot("p7_box_celular", compact = true, w = 360, h = 700) { FightCardBody(events().first { it.org == "BOX" && "Dubois" in it.name }) }

    private val guia = GuideLoader({ ch ->
        val s = Guide.floorHalf(System.currentTimeMillis())
        if (ch.id % 5 == 0) emptyList() else (-2..10).map { i ->
            val a = s + i * 2 * Guide.HALF + (ch.id % 3) * Guide.HALF / 2
            GuideProg(listOf("Noticiero de la noche", "Película: El regreso", "Fútbol en vivo", "La hora de la comedia")[Math.floorMod(i + ch.id, 4)], "Una descripción del programa para ver cómo se acomoda.", a, a + (if (i % 4 == 0) Guide.HALF else 2 * Guide.HALF))
        }
    })

    @Test fun q1GuiaTele() = shoot("q1_guia_tele", w = 888) { GuideScreen(guia) }
    @Test fun q2GuiaCelular() = shoot("q2_guia_celular", compact = true, w = 360, h = 700) { GuideScreen(guia) }
    @Test fun q3GuiaClaro() { C.dark = false; shoot("q3_guia_claro", w = 888) { GuideScreen(guia) } }
}
