package com.mauricio.cinecasa

import android.app.Application
import android.graphics.Bitmap
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.mauricio.cinecasa.data.Catalog
import com.mauricio.cinecasa.data.Category
import com.mauricio.cinecasa.data.Channel
import com.mauricio.cinecasa.data.Cloud
import com.mauricio.cinecasa.data.Library
import com.mauricio.cinecasa.data.PlayItem
import com.mauricio.cinecasa.data.Profile
import com.mauricio.cinecasa.data.Profiles
import com.mauricio.cinecasa.data.Repo
import com.mauricio.cinecasa.data.SavedFight
import com.mauricio.cinecasa.data.SavedFights
import com.mauricio.cinecasa.data.Show
import com.mauricio.cinecasa.data.SpaceItem
import com.mauricio.cinecasa.data.Sports
import com.mauricio.cinecasa.data.SubSize
import com.mauricio.cinecasa.data.Teams
import com.mauricio.cinecasa.data.Vod
import com.mauricio.cinecasa.ui.C
import com.mauricio.cinecasa.ui.CineTheme
import com.mauricio.cinecasa.ui.FocusMemory
import com.mauricio.cinecasa.ui.HomeScreen
import com.mauricio.cinecasa.ui.LocalCompact
import com.mauricio.cinecasa.ui.LocalNav
import com.mauricio.cinecasa.ui.MySpaceScreen
import com.mauricio.cinecasa.ui.Nav
import com.mauricio.cinecasa.ui.NextEpisodeCard
import com.mauricio.cinecasa.ui.Img
import com.mauricio.cinecasa.ui.PickCard
import com.mauricio.cinecasa.ui.SearchScreen
import com.mauricio.cinecasa.ui.TrackOption
import com.mauricio.cinecasa.ui.TracksCard
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Capturas de «Mi espacio», la portada de Inicio y los controles nuevos del reproductor. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = Application::class, qualifiers = "w1000dp-h1500dp-mdpi")
class Shots2Test {
    private val out = File("build/capturas").apply { mkdirs() }
    private val nav = Nav({}, {}, { _, _, _ -> }, { _, _ -> }, { FocusMemory() }, HashMap())

    @get:Rule val rule = androidx.compose.ui.test.junit4.createAndroidComposeRule<androidx.activity.ComponentActivity>()

    @Before fun setUp() {
        Cloud.debugRpc = { _, _ -> throw java.io.IOException("sin nube en las pruebas") }
        Repo.init(ApplicationProvider.getApplicationContext<Application>())
        C.dark = true
        Fotos.poner(ApplicationProvider.getApplicationContext<Application>())
        Profiles.applyRemote("ana", Profile("ana", "Ana", 4, created = 1L).toJson(), false)
        Profiles.select(Profiles.list.value.first { it.id == "ana" })
        Library.switchTo("s2", persist = false, sync = false)
        val now = System.currentTimeMillis() / 1000
        val titulos = listOf("El último viaje", "Noches de Tijuana", "La casa del lago", "Código rojo", "Risas en familia", "Sombras", "Más allá del sol",
            "Corazón de barrio", "El golpe perfecto", "Luna de octubre", "Fuego cruzado", "Mi vecino el espía")
        val cats = listOf("Comedia", "Comedia", "Terror", "Acción", "Comedia", "Terror", "Drama", "Drama", "Acción", "Drama", "Acción", "Romance")
        Repo.debugSetCatalog(Catalog(
            movies = titulos.mapIndexed { i, t -> Vod(i + 1, t, "foto://p/m$i", 7.4f, now - i * 90_000L, cats[i], "mp4", "", 2026) },
            shows = (1..4).map { Show(it, listOf("La oficina del norte", "Frontera", "Los Robles", "Turno de noche")[it - 1], "foto://p/s$it", "foto://w/s$it", "Una historia de gente común que se mete en problemas poco comunes.", "", "", "Drama", "2025", 8f, now + 90_000, "Drama", "", "") },
            channels = listOf(Channel(1, 101, "MX: TUDN HD", "foto://c/1", "", "10", 0), Channel(2, 102, "Las Estrellas", "foto://c/2", "", "10", 0)),
            vodCats = cats.distinct().map { Category(it, it.uppercase()) },
            seriesCats = listOf(Category("Drama", "DRAMA")),
            liveCats = listOf(Category("10", "NACIONALES")),
        ))
    }

    @After fun tearDown() { Teams.load("[]", "[]"); Profiles.signOut(); Fotos.quitar(); Repo.logout() }

    private fun llenar() {
        for (i in 1..12) Library.toggleList("movie", i, "Película $i", "foto://p/m${i - 1}")
        for (i in 1..4) Library.toggleList("series", i, "Serie $i", "foto://p/s$i")
        Library.saveProgress(PlayItem("movie:4", "movie", 4, 0, "", "Código rojo", "2026", "foto://w/m4"), 2_400_000, 6_000_000)
        Library.saveProgress(PlayItem("episode:40", "episode", 40, 2, "", "Frontera", "T1:E3 · El cruce", "foto://w/s2", 1, 3), 600_000, 2_400_000)
        Library.saveProgress(PlayItem("movie:2", "movie", 2, 0, "", "Noches de Tijuana", "", ""), 5_990_000, 6_000_000)
        Library.toggleFavChannel(1); Library.toggleFavChannel(2)
        Sports.debugSet(Sports.Board(Muestra.events(), System.currentTimeMillis()))
        Teams.load("""[{"lg":"nfl","id":"12","n":"Chiefs","full":"Kansas City Chiefs","ab":"KC","logo":"","col":"e31837"}]""", "[]")
        SavedFights.add(SavedFight("u1", "Pantoja vs. Van", System.currentTimeMillis() + 5 * 86400_000L, "foto://w/pelea", "UFC"))
    }

    private fun shoot(name: String, compact: Boolean = false, w: Int = 960, h: Int = 540, content: @Composable () -> Unit) {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            CompositionLocalProvider(LocalNav provides nav, LocalCompact provides compact, LocalInspectionMode provides false) {
                CineTheme { Box(Modifier.size(w.dp, h.dp).background(C.Bg), contentAlignment = Alignment.TopStart) { content() } }
            }
        }
        rule.mainClock.advanceTimeBy(1500)
        repeat(4) { Thread.sleep(500); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); rule.mainClock.advanceTimeBy(400) }
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        rule.mainClock.advanceTimeBy(100)
        val v = rule.activity.window.decorView
        val full = Bitmap.createBitmap(maxOf(1, v.width), maxOf(1, v.height), Bitmap.Config.ARGB_8888)
        v.draw(android.graphics.Canvas(full))
        File(out, "$name.png").outputStream().use { Bitmap.createBitmap(full, 0, 0, minOf(w, full.width), minOf(h, full.height)).compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun espacioTele() { llenar(); shoot("e1_espacio_tele", w = 888) { MySpaceScreen() } }
    @Config(sdk = [34], application = Application::class, qualifiers = "w1000dp-h2600dp-mdpi")
    @Test fun espacioTeleCompleto() { llenar(); shoot("e2_espacio_tele_largo", w = 888, h = 2500) { MySpaceScreen() } }
    @Test fun espacioClaro() { llenar(); C.dark = false; shoot("e3_espacio_claro", w = 888) { MySpaceScreen() } }
    @Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h1500dp-mdpi")
    @Test fun espacioCelular() { llenar(); shoot("e4_espacio_celular", compact = true, w = 360, h = 1500) { MySpaceScreen() } }
    @Test fun espacioVacio() = shoot("e5_espacio_vacio", compact = true, w = 360, h = 640) { MySpaceScreen() }
    @Test fun inicioTele() { llenar(); shoot("i1_inicio_tele", w = 888) { HomeScreen() } }
    @Test fun inicioTeleClaro() { llenar(); C.dark = false; shoot("i2_inicio_claro", w = 888) { HomeScreen() } }
    @Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h740dp-mdpi")
    @Test fun inicioCelular() { llenar(); shoot("i3_inicio_celular", compact = true, w = 360, h = 740) { HomeScreen() } }

    @Test fun reproductorNuevo() = shoot("r1_reproductor", w = 960, h = 540) {
        Box(Modifier.size(960.dp, 540.dp).background(androidx.compose.ui.graphics.Color.Black)) {
            Img("foto://w/video", Modifier.size(960.dp, 540.dp))
            NextEpisodeCard("T1:E4 · La llamada que nadie esperaba", 8, {}, {}, Modifier.align(Alignment.BottomEnd))
            TracksCard(
                listOf(TrackOption("Español", "es", true, 0, 0), TrackOption("Inglés", "en", false, 1, 0)),
                listOf(TrackOption("Español", "es", true, 2, 0)), false, SubSize.NORMAL, 1f, {}, {}, {}, {}, {},
            )
        }
    }

    @Config(sdk = [34], application = Application::class, qualifiers = "w740dp-h360dp-mdpi")
    @Test fun reproductorCelular() = shoot("r3_reproductor_celular", compact = true, w = 740, h = 360) {
        Img("foto://w/video", Modifier.size(740.dp, 360.dp))
        Box(Modifier.size(740.dp, 360.dp)) { NextEpisodeCard("T1:E4 · La llamada que nadie esperaba", 8, {}, {}, Modifier.align(Alignment.BottomEnd)) }
    }

    @Test fun buscarTele() { nav.state["search_q"] = "el"; shoot("s1_buscar_tele", w = 888) { SearchScreen("") } }
    @Config(sdk = [34], application = Application::class, qualifiers = "w360dp-h740dp-mdpi")
    @Test fun buscarCelular() { nav.state["search_q"] = "el"; shoot("s2_buscar_celular", compact = true, w = 360, h = 740) { SearchScreen("") } }

    @Test fun eligePorMi() = shoot("r2_elige_por_mi", compact = true, w = 360, h = 420) {
        PickCard(SpaceItem("movie", 1, "El último viaje de los hermanos Robles", "foto://p/m0", 0, "Comedia", 7.4f, 104), {}, {}, {})
    }
}
