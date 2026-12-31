package com.mauricio.cinecasa

import android.app.Application
import android.view.KeyEvent as AKeyEvent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyPress
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.test.core.app.ApplicationProvider
import com.mauricio.cinecasa.data.Alerts
import com.mauricio.cinecasa.data.Catalog
import com.mauricio.cinecasa.data.Category
import com.mauricio.cinecasa.data.Channel
import com.mauricio.cinecasa.data.Cloud
import com.mauricio.cinecasa.data.Fights
import com.mauricio.cinecasa.data.Guide
import com.mauricio.cinecasa.data.GuideLoader
import com.mauricio.cinecasa.data.GuideProg
import com.mauricio.cinecasa.data.Library
import com.mauricio.cinecasa.data.PlayItem
import com.mauricio.cinecasa.data.Profile
import com.mauricio.cinecasa.data.Profiles
import com.mauricio.cinecasa.data.Repo
import com.mauricio.cinecasa.data.SavedFight
import com.mauricio.cinecasa.data.SavedFights
import com.mauricio.cinecasa.data.Show
import com.mauricio.cinecasa.data.Vod
import com.mauricio.cinecasa.ui.AlertWatcher
import com.mauricio.cinecasa.ui.CatalogGate
import com.mauricio.cinecasa.ui.CineTheme
import com.mauricio.cinecasa.ui.FightCardScreen
import com.mauricio.cinecasa.ui.FocusMemory
import com.mauricio.cinecasa.ui.GuideScreen
import com.mauricio.cinecasa.ui.HomeScreen
import com.mauricio.cinecasa.ui.LocalCompact
import com.mauricio.cinecasa.ui.LocalNav
import com.mauricio.cinecasa.ui.MySpaceScreen
import com.mauricio.cinecasa.ui.Nav
import com.mauricio.cinecasa.ui.SearchScreen
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Lo que encontró la segunda crítica, ya en pantalla: foco, perfiles, avisos y acomodo. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w1000dp-h700dp-mdpi")
class Critica2PantallasTest {
    @get:Rule val rule = createComposeRule()

    private val mems = HashMap<String, FocusMemory>()
    private val nav = Nav({}, {}, { _, _, _ -> }, { _, _ -> }, { mems.getOrPut(it) { FocusMemory() } }, HashMap())

    @Before fun setUp() {
        Cloud.debugRpc = { _, _ -> throw java.io.IOException("sin nube en las pruebas") }
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        Repo.init(ctx)
        Fights.init(ctx); Fights.debugReset()
        Alerts.init(ctx)
        Profiles.signOut()
        Library.switchTo("c2", persist = false, sync = false)
        Repo.debugSetCatalog(Catalog(
            movies = (1..30).map { Vod(it, if (it % 2 == 0) "Película $it" else "Cuento $it", "", 5f, it.toLong(), if (it % 2 == 0) "1" else "2", "mp4", "", 2020) },
            shows = (1..4).map { Show(it, "Serie $it", "", "", "", "", "", "Drama", "2025", 8f, 1, "3", "", "") },
            vodCats = listOf(Category("1", "ACCIÓN"), Category("2", "INFANTIL")),
            seriesCats = listOf(Category("3", "DRAMA")),
        ))
    }

    @After fun tearDown() { Alerts.list.value.forEach { Alerts.remove(it.id) }; Fights.debugReset(); Profiles.signOut(); Repo.logout() }

    private fun poner(content: @Composable () -> Unit) = rule.setContent {
        CompositionLocalProvider(LocalNav provides nav, LocalCompact provides false) {
            CineTheme { Box(Modifier.size(888.dp, 540.dp)) { content() } }
        }
    }

    private fun hay(t: String) = rule.onAllNodes(hasText(t, substring = true)).fetchSemanticsNodes().isNotEmpty()
    private fun aparece(t: String) = rule.waitUntil(15_000) { hay(t) }
    private fun ok() { for (a in listOf(AKeyEvent.ACTION_DOWN, AKeyEvent.ACTION_UP)) rule.onRoot().performKeyPress(KeyEvent(AKeyEvent(0L, 0L, a, AKeyEvent.KEYCODE_DPAD_CENTER, 0))) }

    // 3. Buscar → tocar un resultado → volver al campo → escribir: el foco se queda en el campo
    @Test fun alSeguirEscribiendoEnBuscarElFocoNoBrinca() {
        nav.state["search_q"] = "pelicula"
        poner { SearchScreen("") }
        aparece("Películas (")
        rule.runOnUiThread { assertTrue(mems.getValue("search").focus("m/m30")) }
        rule.waitForIdle()
        assertEquals("m/m30", mems.getValue("search").key)
        rule.onNode(hasText("pelicula")).performSemanticsAction(SemanticsActions.RequestFocus)
        rule.waitForIdle()
        ok()
        rule.waitUntil(5_000) { rule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() }
        rule.waitUntil(5_000) { runCatching { rule.onNode(hasSetTextAction()).assertIsFocused() }.isSuccess }
        rule.onNode(hasSetTextAction()).performTextReplacement("pelicula 3")
        rule.mainClock.advanceTimeBy(1000)
        rule.waitForIdle()
        rule.onNode(hasSetTextAction()).assertIsFocused()
        rule.onNode(hasSetTextAction()).performTextReplacement("pelicula 30")
        rule.mainClock.advanceTimeBy(1000)
        rule.waitForIdle()
        rule.onNode(hasSetTextAction()).assertIsFocused()
    }

    // 2. Al pasar al perfil infantil no se dibuja ni una vez algo del adulto
    @Test fun elInfantilNoVeNiUnCuadroDelAdulto() {
        val vistos = java.util.Collections.synchronizedSet(HashSet<String>())
        Profiles.select(Profile("a", "Ana", created = 1))
        poner {
            val cur by Profiles.current.collectAsState()
            cur?.let { p ->
                CatalogGate(p.kids) {
                    key(p.id) {
                        val c by Repo.catalog.collectAsState()
                        if (p.kids) vistos += c.visMovies.map { it.title }
                        HomeScreen()
                    }
                }
            }
        }
        aparece("Película 30")
        rule.runOnUiThread { Profiles.select(Profile("n", "Leo", kids = true, created = 2)) }
        aparece("Cuento 29")
        assertFalse(hay("Película ")) // con espacio: «Películas agregadas…» es el título de la fila
        assertTrue(vistos.isNotEmpty())
        assertTrue("$vistos", vistos.none { it.startsWith("Película") })
        rule.runOnUiThread { Profiles.select(Profile("a", "Ana", created = 1)) }
        aparece("Película 30")
    }

    // 5. En segundo plano el aviso no se gasta
    @Test fun elAvisoEsperaAQueLaAppEsteALaVista() {
        val owner = object : LifecycleOwner {
            val reg = LifecycleRegistry(this)
            override val lifecycle: Lifecycle get() = reg
        }
        rule.runOnUiThread { owner.reg.currentState = Lifecycle.State.CREATED }
        Alerts.add("fight:9", "Uno vs. Dos", System.currentTimeMillis() + 60_000, true, now = System.currentTimeMillis() - 10_000)
        poner { CompositionLocalProvider(androidx.compose.ui.platform.LocalLifecycleOwner provides owner) { Box { AlertWatcher() } } }
        rule.mainClock.advanceTimeBy(30_000)
        rule.waitForIdle()
        assertFalse(hay("Uno vs. Dos"))
        assertEquals("sigue pendiente", 1, Alerts.due().size)
        rule.runOnUiThread { owner.reg.currentState = Lifecycle.State.STARTED }
        aparece("Uno vs. Dos")
        rule.mainClock.advanceTimeBy(3_000)
        rule.waitUntil(5_000) { Alerts.due().isEmpty() }
    }

    // 7 y 14. Guía
    private val guia = GuideLoader({ ch ->
        val s = Guide.floorHalf(System.currentTimeMillis())
        listOf(GuideProg("Ahora en ${ch.id}", "", s - Guide.HALF, s + 2 * Guide.HALF), GuideProg("Muy tarde en ${ch.id}", "", s + 12 * Guide.HALF, s + 16 * Guide.HALF))
    })

    private fun guiaDejada(hace: Long) {
        fun ch(id: Int, cat: String) = Channel(id, id, "Canal $id", "", "", cat, 1)
        Repo.debugSetCatalog(Catalog(channels = listOf(ch(1, "x"), ch(2, "x"), ch(2, "y")), liveCats = listOf(Category("x", "PRIMERA"), Category("y", "REPETIDA"))))
        val luego = Guide.floorHalf(System.currentTimeMillis()) + 12 * Guide.HALF
        nav.state["guide_view"] = luego; nav.state["guide_time"] = luego; nav.state["guide_at"] = System.currentTimeMillis() - hace
        poner { GuideScreen(guia) }
    }

    @Test fun horasDespuesLaGuiaAbreEnAhora() {
        guiaDejada(3 * 3600_000L)
        aparece("Ahora en 1")
        assertFalse(hay("Muy tarde en 1"))
        assertTrue("una categoría con canales repetidos sí sale", hay("REPETIDA"))
    }

    @Test fun alVolverDeInmediatoLaGuiaSigueDondeEstaba() {
        guiaDejada(60_000L)
        aparece("Muy tarde en 1")
        assertFalse(hay("Ahora en 1"))
    }

    // 8. Tele: pestañas arriba, primera fila de Series completa sin bajar y nada repetido
    @Test fun enMiEspacioLasSeriesSeVenSinBajar() {
        Profiles.applyRemote("a", Profile("a", "Ana", created = 1L).toJson(), false)
        Profiles.select(Profile("a", "Ana", created = 1L))
        Library.switchTo("c2", persist = false, sync = false)
        (1..4).forEach { Library.toggleList("series", it, "Serie $it", "") }
        Library.saveProgress(PlayItem("movie:4", "movie", 4, 0, "", "Película 4", "", ""), 2_400_000, 6_000_000)
        poner { MySpaceScreen() }
        aparece("PARA SEGUIR HOY")
        val serie = rule.onAllNodes(hasText("Serie 1"), useUnmergedTree = true).fetchSemanticsNodes()
        assertTrue(serie.isNotEmpty())
        assertTrue("cabe entera: ${serie.map { it.boundsInRoot }}", serie.all { it.boundsInRoot.bottom <= 540f && it.boundsInRoot.height > 5f })
        fun y(t: String) = rule.onAllNodes(hasText(t), useUnmergedTree = true).fetchSemanticsNodes().first().boundsInRoot.top
        assertTrue("las pestañas van arriba", y("Canales") < y("PARA SEGUIR HOY"))
        assertTrue("con el nombre del perfil", hay("Ana"))
        assertTrue(hay("Queda 1 h"))
        assertFalse("lo único que ibas viendo ya está arriba", hay("Seguir viendo"))
    }

    // 17. Sin internet, una pelea guardada dice qué es y deja reintentar
    @Test fun peleaGuardadaSinInternet() {
        Fights.debugGet = { throw java.io.IOException("sin red") }
        SavedFights.add(SavedFight("77", "Uno vs. Dos", System.currentTimeMillis() + 86400_000L, null, "UFC"))
        poner { FightCardScreen("77") }
        aparece("Reintentar")
        assertTrue(hay("Uno vs. Dos"))
    }
}
