package com.mauricio.cinecasa

import android.app.Application
import android.view.KeyEvent as AKeyEvent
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
import com.mauricio.cinecasa.data.Catalog
import com.mauricio.cinecasa.data.Category
import com.mauricio.cinecasa.data.Cloud
import com.mauricio.cinecasa.data.Library
import com.mauricio.cinecasa.data.Repo
import com.mauricio.cinecasa.data.Vod
import com.mauricio.cinecasa.ui.CineTheme
import com.mauricio.cinecasa.ui.FocusMemory
import com.mauricio.cinecasa.ui.HomeScreen
import com.mauricio.cinecasa.ui.LocalCompact
import com.mauricio.cinecasa.ui.LocalNav
import com.mauricio.cinecasa.ui.MySpaceScreen
import com.mauricio.cinecasa.ui.Nav
import com.mauricio.cinecasa.ui.Route
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Con el control: quitar de «Mi espacio» no pierde el foco, y la portada de Inicio tiene sus botones. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w1000dp-h900dp-mdpi")
class EspacioFocoTest {
    @get:Rule val rule = createComposeRule()

    private val rutas = ArrayList<Route>()
    private val mems = HashMap<String, FocusMemory>()
    private val nav = Nav({ rutas += it }, {}, { _, _, _ -> }, { _, _ -> }, { mems.getOrPut(it) { FocusMemory() } }, HashMap())

    @Before fun setUp() {
        Cloud.debugRpc = { _, _ -> throw java.io.IOException("sin nube en las pruebas") }
        Repo.init(ApplicationProvider.getApplicationContext<Application>())
        Library.switchTo("f", persist = false, sync = false)
        Repo.debugSetCatalog(Catalog(
            movies = (1..3).map { Vod(it, "Película $it", "", 5f, it.toLong(), "1", "mp4", "", 2020) },
            vodCats = listOf(Category("1", "ACCIÓN")),
        ))
    }

    @After fun tearDown() { Repo.logout() }

    private fun poner(content: @Composable () -> Unit) = rule.setContent {
        CompositionLocalProvider(LocalNav provides nav, LocalCompact provides false) {
            CineTheme { Box(Modifier.size(888.dp, 900.dp)) { content() } }
        }
    }

    private fun tecla(action: Int, repeat: Int = 0) =
        rule.onRoot().performKeyPress(KeyEvent(AKeyEvent(0L, 0L, action, AKeyEvent.KEYCODE_DPAD_CENTER, repeat)))

    @Test fun quitarDeMiEspacioPasaALaVecina() {
        (1..3).forEach { Library.toggleList("movie", it, "Película $it", ""); Thread.sleep(5) }
        poner { MySpaceScreen() }
        rule.waitUntil(15_000) { mems["mylist"]?.key == "today" }
        rule.runOnUiThread { mems.getValue("mylist").focus("t/movie:2") }
        rule.waitForIdle()
        assertEquals("t/movie:2", mems.getValue("mylist").key)
        tecla(AKeyEvent.ACTION_DOWN); tecla(AKeyEvent.ACTION_DOWN, 1); tecla(AKeyEvent.ACTION_DOWN, 2); tecla(AKeyEvent.ACTION_UP)
        rule.waitForIdle()
        Thread.sleep(300); rule.waitForIdle()
        assertEquals(listOf(3, 1), Library.myList.value.map { it.id })
        assertEquals("t/movie:1", mems.getValue("mylist").key)
        assertEquals("soltar OK no abre la vecina", emptyList<Route>(), rutas)
    }

    @Test fun laPortadaTieneBotonesDesdeQueEntras() {
        poner { HomeScreen() }
        rule.waitUntil(15_000) { rule.onAllNodes(hasText("Más información")).fetchSemanticsNodes().isNotEmpty() }
        rule.waitUntil(5_000) { rule.onAllNodes(hasText("Ver ahora")).fetchSemanticsNodes().isNotEmpty() }
    }
}
