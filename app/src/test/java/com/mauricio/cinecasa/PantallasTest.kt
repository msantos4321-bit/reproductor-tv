package com.mauricio.cinecasa

import android.app.Application
import android.view.KeyEvent as AKeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyPress
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.mauricio.cinecasa.data.Account
import com.mauricio.cinecasa.data.Catalog
import com.mauricio.cinecasa.data.Category
import com.mauricio.cinecasa.data.Cloud
import com.mauricio.cinecasa.data.Library
import com.mauricio.cinecasa.data.PlayItem
import com.mauricio.cinecasa.data.Prefs
import com.mauricio.cinecasa.data.Repo
import com.mauricio.cinecasa.data.Vod
import com.mauricio.cinecasa.ui.BrowseScreen
import com.mauricio.cinecasa.ui.C
import com.mauricio.cinecasa.ui.CineTheme
import com.mauricio.cinecasa.ui.FocusMemory
import com.mauricio.cinecasa.ui.HomeScreen
import com.mauricio.cinecasa.ui.LocalCompact
import com.mauricio.cinecasa.ui.LocalNav
import com.mauricio.cinecasa.ui.Nav
import com.mauricio.cinecasa.ui.Route
import com.mauricio.cinecasa.ui.SearchScreen
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Las pantallas que ahora calculan fuera del hilo principal sí muestran su contenido, y el foco no se pierde. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w1000dp-h700dp-mdpi")
class PantallasTest {
    @get:Rule val rule = createComposeRule()

    private val vistos = ArrayList<String>()
    private val rutas = ArrayList<Route>()
    private val mems = HashMap<String, FocusMemory>()
    private val nav = Nav({ rutas += it }, {}, { l, i, _ -> vistos += l[i].key }, { _, _ -> }, { mems.getOrPut(it) { FocusMemory() } }, HashMap())

    @Before fun setUp() {
        Cloud.debugRpc = { _, _ -> throw java.io.IOException("sin nube en las pruebas") }
        Repo.init(ApplicationProvider.getApplicationContext<Application>())
        Prefs.setAccount(Account("http://127.0.0.1:1", "u", "p"))
        Library.switchTo("p", persist = false, sync = false)
        Repo.debugSetCatalog(Catalog(
            movies = (1..30).map { Vod(it, "Película $it", "", 5f, it.toLong(), "1", "mp4", "", 2020) },
            vodCats = listOf(Category("1", "ACCIÓN")),
        ))
    }

    @After fun tearDown() { Repo.logout() }

    private fun poner(content: @Composable () -> Unit) = rule.setContent {
        CompositionLocalProvider(LocalNav provides nav, LocalCompact provides false) {
            CineTheme { Box(Modifier.size(960.dp, 540.dp).background(C.Bg)) { content() } }
        }
    }

    private fun aparece(t: String) = rule.waitUntil(15_000) { rule.onAllNodes(hasText(t, substring = true)).fetchSemanticsNodes().isNotEmpty() }

    private fun tecla(action: Int, repeat: Int = 0) =
        rule.onRoot().performKeyPress(KeyEvent(AKeyEvent(0L, 0L, action, AKeyEvent.KEYCODE_DPAD_CENTER, repeat)))

    private fun viendo(id: Int) = Library.saveProgress(PlayItem("movie:$id", "movie", id, 0, "", "Película $id", "", ""), 600_000, 6_000_000)

    @Test fun inicioMuestraSusFilas() { poner { HomeScreen() }; aparece("agregadas recientemente") }

    @Test fun peliculasMuestraLaRejilla() { poner { BrowseScreen(false, null) }; aparece("30 títulos"); aparece("Película 30") }

    @Test fun quitarDeContinuarViendoPasaALaVecinaYNoLaAbre() {
        viendo(1); Thread.sleep(5); viendo(2); Thread.sleep(5); viendo(3) // quedan 3, 2, 1
        poner { HomeScreen() }
        rule.waitUntil(15_000) { mems["home"]?.key == "cw/pmovie:3" }
        tecla(AKeyEvent.ACTION_DOWN); tecla(AKeyEvent.ACTION_DOWN, 1); tecla(AKeyEvent.ACTION_DOWN, 2); tecla(AKeyEvent.ACTION_UP)
        rule.waitForIdle()
        assertEquals(listOf("movie:2", "movie:1"), Library.continueWatching().map { it.key })
        assertEquals("cw/pmovie:2", mems["home"]?.key)
        assertTrue("soltar OK no abre la vecina", vistos.isEmpty())
        // Un OK nuevo sí abre
        tecla(AKeyEvent.ACTION_DOWN); tecla(AKeyEvent.ACTION_UP)
        rule.waitForIdle()
        assertEquals(listOf("movie:2"), vistos)
    }

    @Test fun alVolverABuscarSigueAhiLoEncontrado() {
        nav.state["search_q"] = "pelicula 7"
        val ver = androidx.compose.runtime.mutableStateOf(true)
        poner { if (ver.value) SearchScreen("") }
        aparece("Películas (")
        ver.value = false
        rule.waitForIdle()
        mems.getValue("search").key = "m/m7"
        ver.value = true
        rule.waitForIdle()
        aparece("Películas (")
        rule.waitUntil(5_000) { runCatching { mems.getValue("search").focus("m/m7") }.getOrDefault(false) }
    }
}
