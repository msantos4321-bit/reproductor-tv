package com.mauricio.cinecasa

import android.app.Application
import android.view.KeyEvent as AKeyEvent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyPress
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.mauricio.cinecasa.data.Account
import com.mauricio.cinecasa.data.Catalog
import com.mauricio.cinecasa.data.Category
import com.mauricio.cinecasa.data.Channel
import com.mauricio.cinecasa.data.Cloud
import com.mauricio.cinecasa.data.Guide
import com.mauricio.cinecasa.data.GuideLoader
import com.mauricio.cinecasa.data.GuideProg
import com.mauricio.cinecasa.data.Library
import com.mauricio.cinecasa.data.Prefs
import com.mauricio.cinecasa.data.Profile
import com.mauricio.cinecasa.data.Profiles
import com.mauricio.cinecasa.data.Repo
import com.mauricio.cinecasa.ui.CineTheme
import com.mauricio.cinecasa.ui.FocusMemory
import com.mauricio.cinecasa.ui.GuideScreen
import com.mauricio.cinecasa.ui.LocalCompact
import com.mauricio.cinecasa.ui.LocalNav
import com.mauricio.cinecasa.ui.Nav
import com.mauricio.cinecasa.ui.Route
import com.mauricio.cinecasa.ui.Sidebar
import com.mauricio.cinecasa.ui.navItems
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Calendar
import java.util.TimeZone

private const val H = 3600_000L

class GuideLogicTest {
    private fun p(s: Long, e: Long, t: String = "p") = GuideProg(t, "", s, e)

    /** Los bloques cubren todo el tramo, sin huecos ni encimados. */
    private fun entero(l: List<com.mauricio.cinecasa.data.GuideBlock>, from: Long, to: Long) {
        assertEquals(from, l.first().start)
        assertEquals(to, l.last().end)
        l.zipWithNext().forEach { (a, b) -> assertEquals(a.end, b.start) }
        assertTrue(l.all { it.end > it.start })
    }

    @Test fun losHuecosSeRellenan() {
        val l = Guide.blocks(listOf(p(1 * H, 2 * H, "a"), p(5 * H, 6 * H, "b")), 0, 8 * H)
        entero(l, 0, 8 * H)
        assertEquals(listOf("a", "b"), l.mapNotNull { it.prog?.title })
        assertTrue(l.any { it.prog == null && it.start == 2 * H })
    }

    @Test fun losEncimadosYLosQueSalenDelTramoSeRecortan() {
        val l = Guide.blocks(listOf(p(-H, H, "antes"), p(H / 2, 2 * H, "encimado"), p(9 * H, 10 * H, "fuera")), 0, 4 * H)
        entero(l, 0, 4 * H)
        assertEquals(listOf(0L to H, H to 2 * H), l.filter { it.prog != null }.map { it.start to it.end })
    }

    @Test fun unCanalSinGuiaEsUnHuecoEntero() {
        val l = Guide.blocks(emptyList(), H / 2, 24 * H)
        entero(l, H / 2, 24 * H)
        assertTrue(l.all { it.prog == null })
    }

    @Test fun cruzaLaMedianocheYElCambioDeHorario() {
        val old = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("America/Tijuana"))
        try {
            fun at(y: Int, m: Int, d: Int, h: Int, min: Int = 0) = Calendar.getInstance().apply { clear(); set(y, m, d, h, min) }.timeInMillis
            val from = at(2027, Calendar.MARCH, 13, 23)
            val pel = p(at(2027, Calendar.MARCH, 13, 23, 30), at(2027, Calendar.MARCH, 14, 3, 30), "noche")
            val l = Guide.blocks(listOf(pel), from, from + 24 * H)
            entero(l, from, from + 24 * H)
            // Ese domingo las 2:00 no existen: el programa dura 3 horas reales, no 4
            assertEquals(3 * H, l.first { it.prog != null }.let { it.end - it.start })
            assertEquals("Dom 00:00", Guide.label(at(2027, Calendar.MARCH, 14, 0)))
            assertEquals("03:00", Guide.label(at(2027, Calendar.MARCH, 14, 1, 30) + H / 2))
        } finally { TimeZone.setDefault(old) }
    }

    @Test fun repetirUsaLaHoraDelProveedor() {
        val now = 100 * 24 * H
        val a = GuideProg("x", "", now - 2 * H, now - H, "2026-12-26 20:00:00")
        assertTrue(Guide.canReplay(3, a, now))
        assertFalse(Guide.canReplay(0, a, now))
        assertFalse("todavía no termina", Guide.canReplay(3, a.copy(end = now + 1), now))
        assertFalse("sin hora del proveedor no se adivina", Guide.canReplay(3, a.copy(serverStart = ""), now))
        assertEquals("http://x/timeshift/u/c/60/2026-12-26:20-00/7.ts", Guide.replayUrl("http://x", "u", "c", 7, a))
        assertNull(Guide.replayUrl("http://x", "u", "c", 7, a.copy(serverStart = "raro")))
        assertEquals(now - now % Guide.HALF - Guide.DAY, Guide.window(now, past = true).first)
    }
}

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w1000dp-h700dp-mdpi")
class GuideScreenTest {
    @get:Rule val rule = createComposeRule()

    private val vivos = ArrayList<Int>()
    private val mems = HashMap<String, FocusMemory>()
    private val nav = Nav({ }, {}, { _, _, _ -> }, { l, i -> vivos += l[i].id }, { mems.getOrPut(it) { FocusMemory() } }, HashMap())
    private val pedidos = java.util.Collections.synchronizedList(ArrayList<Int>())
    private val loader = GuideLoader({ ch ->
        pedidos += ch.id
        val s = Guide.floorHalf(System.currentTimeMillis())
        listOf(GuideProg("Ahora en ${ch.id}", "", s - Guide.HALF, s + 2 * Guide.HALF), GuideProg("Luego en ${ch.id}", "", s + 2 * Guide.HALF, s + 4 * Guide.HALF))
    })

    @Before fun setUp() {
        Cloud.debugRpc = { _, _ -> throw java.io.IOException("sin nube en las pruebas") }
        Repo.init(ApplicationProvider.getApplicationContext<Application>())
        Prefs.setAccount(Account("http://127.0.0.1:1", "u", "p"))
        Library.switchTo("p", persist = false, sync = false)
        Repo.debugSetCatalog(Catalog(
            channels = (1..3000).map { Channel(it, it, "Canal $it", "", "", "1", 0) },
            liveCats = listOf(Category("1", "GENERAL")),
        ))
    }

    @After fun tearDown() { Repo.logout() }

    private fun aparece(t: String) = rule.waitUntil(15_000) { rule.onAllNodes(hasText(t, substring = true)).fetchSemanticsNodes().isNotEmpty() }

    private fun tecla(code: Int) {
        rule.onNodeWithTag("rejilla").performKeyPress(KeyEvent(AKeyEvent(AKeyEvent.ACTION_DOWN, code)))
        rule.onNodeWithTag("rejilla").performKeyPress(KeyEvent(AKeyEvent(AKeyEvent.ACTION_UP, code)))
        rule.waitForIdle()
    }

    private fun poner() = rule.setContent {
        CompositionLocalProvider(LocalNav provides nav, LocalCompact provides false) {
            CineTheme { Box(Modifier.size(888.dp, 540.dp)) { GuideScreen(loader) } }
        }
    }

    @Test fun conTresMilCanalesSoloPideLosQueSeVen() {
        poner()
        aparece("Ahora en 1")
        Thread.sleep(800); rule.waitForIdle()
        assertTrue("pidió ${pedidos.size}", pedidos.size in 1..16)
    }

    @Test fun seRecorreConElControl() {
        poner()
        aparece("Ahora en 1")
        tecla(AKeyEvent.KEYCODE_DPAD_DOWN)
        aparece("Canal 2 · ")
        tecla(AKeyEvent.KEYCODE_DPAD_RIGHT)
        aparece("Luego en 2")
        repeat(12) { tecla(AKeyEvent.KEYCODE_DPAD_DOWN) }
        aparece("Canal 14 · ")
        rule.waitUntil(15_000) { 14 in pedidos }
    }

    @Test fun elMenuCabeEnteroEnLaTele() {
        Profiles.applyRemote("m", Profile("m", "Mauricio", 0, created = 1L).toJson(), false)
        Profiles.select(Profiles.list.value.first { it.id == "m" })
        rule.setContent {
            CompositionLocalProvider(LocalNav provides nav, LocalCompact provides false) {
                CineTheme { Box(Modifier.size(960.dp, 540.dp)) { Sidebar(Route.Home) {} } }
            }
        }
        rule.waitForIdle()
        assertEquals(listOf("Buscar", "Inicio", "En vivo", "Guía", "Películas", "Series", "Deportes", "Peleas", "Mi espacio", "Descargas", "Ajustes"), navItems.map { it.label })
        var bottom = 0f
        (listOf("menu:perfil") + navItems.map { "menu:${it.label}" }).forEach {
            val b = rule.onNodeWithTag(it, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            assertTrue("$it cortado: $b", b.top >= 0f && b.bottom <= 540f && b.height >= 30f)
            assertTrue("$it encimado", b.top >= bottom)
            bottom = b.bottom
        }
    }
}
