package com.mauricio.cinecasa

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.mauricio.cinecasa.data.Account
import com.mauricio.cinecasa.data.Catalog
import com.mauricio.cinecasa.data.Category
import com.mauricio.cinecasa.data.Channel
import com.mauricio.cinecasa.data.Cloud
import com.mauricio.cinecasa.data.DemoCatalog
import com.mauricio.cinecasa.data.Library
import com.mauricio.cinecasa.data.MySpace
import com.mauricio.cinecasa.data.PlayItem
import com.mauricio.cinecasa.data.PlayerPrefs
import com.mauricio.cinecasa.data.Prefs
import com.mauricio.cinecasa.data.Repo
import com.mauricio.cinecasa.data.SavedFight
import com.mauricio.cinecasa.data.SavedFights
import com.mauricio.cinecasa.data.SpaceItem
import com.mauricio.cinecasa.data.SpaceSort
import com.mauricio.cinecasa.data.SubPrefs
import com.mauricio.cinecasa.data.SubSize
import com.mauricio.cinecasa.data.Vod
import com.mauricio.cinecasa.data.canSkipIntro
import com.mauricio.cinecasa.data.nextCountdown
import com.mauricio.cinecasa.data.seekStep
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.random.Random

/** El acomodo de «Mi espacio», lo que se guarda con él, las categorías repetidas y el reproductor. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class MySpaceTest {
    private val ctx get() = ApplicationProvider.getApplicationContext<Application>()

    @Before fun setUp() {
        Cloud.debugRpc = { _, _ -> throw java.io.IOException("sin nube en las pruebas") }
        Repo.init(ctx)
        Library.switchTo("espacio", persist = true, sync = false)
    }

    @After fun tearDown() { Repo.logout() }

    private fun peli(i: Int, genre: String = MySpace.OTHER, minutes: Int = 0, seen: Boolean = false) =
        SpaceItem("movie", i, "Película $i", "", i.toLong(), genre, minutes = minutes, seen = seen)

    private fun todos(n: Int, kind: String = "movie") = (1..n).map {
        SpaceItem(kind, it, "Título $it", "", it.toLong(), listOf("Comedia", "Drama", "Terror", "Romance", MySpace.OTHER)[it % 5])
    }

    @Test fun generosEnEspanolAunqueVenganMezclados() {
        assertEquals("Acción y aventura", MySpace.genre("Action & Adventure, Drama"))
        assertEquals("Ciencia ficción y fantasía", MySpace.genre("Sci-Fi & Fantasy"))
        assertEquals("Comedia", MySpace.genre("Comedia romántica"))
        assertEquals("Suspenso y crimen", MySpace.genre("CRIMEN / Acción"))
        assertEquals("Terror", MySpace.genre("", "PELÍCULAS | TERROR"))
        assertEquals("Animación", MySpace.genre("Animación, Familia"))
        assertEquals("Música", MySpace.genre("Musical"))
        assertEquals("Lo que no se reconoce no inventa", "Otros", MySpace.genre("Varios", "ESTRENOS 2026"))
        // «ar» de Argentina o «warner» no son guerra
        assertEquals("Otros", MySpace.genre("", "WARNER"))
    }

    @Test fun conCeroYConCinco() {
        val vacio = MySpace.arrange(emptyList())
        assertTrue(vacio.series.isEmpty() && vacio.movies.isEmpty() && vacio.seen.isEmpty())
        val cinco = MySpace.arrange(todos(5))
        assertEquals(1, cinco.movies.size)
        assertEquals("", cinco.movies[0].title)
        assertEquals("lo último agregado va primero", listOf(5, 4, 3, 2, 1), cinco.movies[0].items.map { it.id })
    }

    @Test fun conOchoSeParteSiHayGeneros() {
        val l = listOf(1, 2, 3).map { peli(it, "Drama") } + listOf(4, 5, 6, 7).map { peli(it, "Comedia") } + peli(8, "Terror")
        val r = MySpace.arrange(l).movies
        assertEquals(listOf("Comedia", "Drama", "Más películas"), r.map { it.title })
        assertEquals(listOf(8), r.last().items.map { it.id })
        // Sin ningún género con 3, una sola fila
        val sueltas = MySpace.arrange((1..8).map { peli(it, MySpace.genres[it]) }).movies
        assertEquals(listOf(""), sueltas.map { it.title })
        // Sin género: todo junto, sin fila «Otros»
        assertEquals(listOf(""), MySpace.arrange((1..20).map { peli(it) }).movies.map { it.title })
    }

    @Test fun nadaApareceDosVecesNiSePierde() {
        for (n in listOf(0, 5, 8, 60, 500)) {
            val l = todos(n) + todos(n, "series")
            for (sort in SpaceSort.entries) {
                val r = MySpace.arrange(l + l, sort) // con repetidos
                val salen = (r.series + r.movies).flatMap { it.items }.map { it.key } + r.seen.map { it.key }
                assertEquals("con $n", l.map { it.key }.toSet(), salen.toSet())
                assertEquals("con $n", l.size, salen.size)
                for (row in r.movies) if (row.title.isNotEmpty() && row.title != "Más películas") {
                    assertTrue(row.items.size >= 3)
                    assertTrue(row.items.all { it.genre == row.title })
                }
                val tam = r.movies.filter { it.title != "Más películas" }.map { it.items.size }
                assertEquals("de mayor a menor", tam.sortedDescending(), tam)
            }
        }
    }

    @Test fun dosVersionesDelMismoTituloSonUna() {
        val a = SpaceItem("movie", 1, "Duna", "", 1, year = 2021)
        val b = SpaceItem("movie", 2, "LAT | Duna (2021) 4K", "", 2, genre = "Drama", year = 2021)
        val otra = SpaceItem("movie", 3, "Duna", "", 3, year = 1984)
        val u = MySpace.unique(listOf(a, b, otra))
        assertEquals(2, u.size)
        val duna = u.first { it.year == 2021 }
        assertEquals(setOf(1, 2), duna.ids.toSet())
        assertEquals("Drama", duna.genre)
    }

    @Test fun filtroDeTiempoYYaVistas() {
        val l = listOf(peli(1, minutes = 85), peli(2, minutes = 110), peli(3, minutes = 150), peli(4), peli(5, minutes = 80, seen = true))
        val corto = MySpace.arrange(l, maxMinutes = 89)
        assertEquals(listOf(1), corto.movies.flatMap { it.items }.map { it.id })
        assertEquals(1, corto.unknownMinutes)
        assertEquals(listOf(2, 1), MySpace.arrange(l, maxMinutes = 120).movies.flatMap { it.items }.map { it.id })
        assertEquals("las vistas van aparte", listOf(5), corto.seen.map { it.id })
    }

    @Test fun eligePorMiNoRepiteNiProponeLoEmpezado() {
        val l = listOf(peli(1), peli(2), peli(3), peli(4, seen = true))
        val ya = ArrayList<String>()
        repeat(2) { ya += MySpace.pick(l, setOf("movie:3"), ya, Random(it))!!.key }
        assertEquals(setOf("movie:1", "movie:2"), ya.toSet())
        assertTrue("se acaban y vuelve a empezar, sin dar la misma seguida", MySpace.pick(l, setOf("movie:3"), ya)!!.key != ya.last())
        assertNull(MySpace.pick(listOf(peli(4, seen = true)), emptySet(), emptyList()))
    }

    @Test fun novedadesDeSerie() {
        assertTrue(MySpace.hasNews(2_000_000_000, 1_999_999_999_000))
        assertFalse(MySpace.hasNews(1_000_000_000, 1_999_999_999_000))
        assertFalse("si nunca la viste no es novedad", MySpace.hasNews(2_000_000_000, 0))
    }

    @Test fun lasPeleasSeGuardanPorPerfil() {
        SavedFights.add(SavedFight("b2", "B vs C", 200, null, "BOX"))
        SavedFights.add(SavedFight("u1", "A vs D", 100, "http://x/a.png", "UFC"))
        assertEquals(listOf("u1", "b2"), SavedFights.list.value.map { it.id })
        Library.switchTo("otro", persist = true, sync = false)
        assertTrue(SavedFights.list.value.isEmpty())
        Library.switchTo("espacio", persist = true, sync = false)
        assertEquals("http://x/a.png", SavedFights.list.value.first().image)
        assertNull(SavedFights.list.value.last().image)
        SavedFights.toggle(SavedFights.list.value.first())
        assertEquals(listOf("b2"), SavedFights.list.value.map { it.id })
        // Y llega de otro aparato
        Library.applyRemote("fight", "p9", JSONObject().put("id", "p9").put("title", "E vs F").put("when", 50).put("org", "PFL"), false)
        assertEquals("p9", SavedFights.list.value.first().id)
        Library.applyRemote("fight", "p9", null, true)
        assertEquals(listOf("b2"), SavedFights.list.value.map { it.id })
        SavedFights.remove("b2")
    }

    @Test fun terminarDejaElTituloEnYaVistas() {
        Library.saveProgress(PlayItem("movie:9", "movie", 9, 0, "", "Nueve", "", ""), 5_900_000, 6_000_000)
        Library.saveProgress(PlayItem("episode:1", "episode", 1, 70, "", "Serie", "", ""), 100, 100)
        assertEquals(setOf("movie:9"), Library.seen.value.keys)
        Library.saveProgress(PlayItem("episode:2", "episode", 2, 70, "", "Serie", "", "", last = true), 100, 100)
        assertEquals(setOf("movie:9", "series:70"), Library.seen.value.keys)
        Library.switchTo("espacio", persist = true, sync = false)
        assertEquals(2, Library.seen.value.size)
    }

    @Test fun enDosCategoriasSeVeEnLasDosSinRepetirseEnTodo() {
        fun v(id: Int, cat: String) = Vod(id, "Título $id", "", 5f, 1, cat, "mp4", "", 2020)
        fun ch(id: Int, cat: String) = Channel(id, id, "Canal $id", "", "", cat, 0)
        Repo.debugSetCatalog(Catalog(
            movies = listOf(v(1, "a"), v(1, "b"), v(2, "a"), v(3, "a"), v(3, "x")),
            channels = listOf(ch(7, "a"), ch(7, "b")),
            vodCats = listOf(Category("a", "ACCIÓN"), Category("b", "ESTRENOS LATINO"), Category("x", "ADULTOS XXX")),
            liveCats = listOf(Category("a", "UNO"), Category("b", "DOS")),
        ))
        val showAdult = Prefs.showAdult
        Prefs.showAdult = false
        val c = Repo.catalog.value
        assertEquals(listOf(1, 2), c.moviesByCat.getValue("a").map { it.id })
        assertEquals(listOf(1), c.moviesByCat.getValue("b").map { it.id })
        assertEquals("una sola vez en «Todo»; lo que también está en adultos no sale", listOf(1, 2), c.visMovies.map { it.id })
        assertEquals(listOf(7), c.channelsIn("a").map { it.id })
        assertEquals(listOf(7), c.channelsIn("b").map { it.id })
        assertEquals(listOf(7), c.channelsIn(setOf("a", "b")).map { it.id })
        assertEquals(listOf(7), c.visChannels.map { it.id })
        assertEquals(mapOf("a" to 1, "b" to 1), c.channelCounts)
        assertTrue(c.channelInAny(7, setOf("b")))
        val r = Repo.searchLocal("titulo")
        assertEquals("sin repetidos al buscar", listOf(1, 2), r.movies.map { it.id }.sorted())
        assertEquals(listOf(7), Repo.searchLocal("canal").channels.map { it.id })
        Prefs.showAdult = showAdult
    }

    @Test fun demostracionSinTitulosQueReproducenOtraCosa() {
        val c = DemoCatalog.honest(Catalog(
            movies = listOf(101, 105, 108, 201, 504).map { Vod(it, "t$it", "", 1f, 1, if (it < 200) "1" else "5", "mp4", "", 2000) },
            channels = listOf(9001, 9006).map { Channel(it, 0, "c", "", "", if (it == 9001) "20" else "22", 0) },
            vodCats = listOf(Category("1", "Animación"), Category("5", "Comedia clásica")),
            liveCats = listOf(Category("20", "Cine"), Category("22", "Clásicos")),
        ))
        assertEquals(listOf(101, 105), c.movies.map { it.id })
        assertEquals(listOf("1"), c.vodCats.map { it.id })
        assertEquals(listOf(9001), c.channels.map { it.id })
        assertEquals(listOf("20"), c.liveCats.map { it.id })
    }

    @Test fun reglasDelReproductor() {
        assertEquals(10, nextCountdown("episode", true, 10_000))
        assertEquals(1, nextCountdown("episode", true, 400))
        assertNull(nextCountdown("episode", true, 11_000))
        assertNull(nextCountdown("episode", false, 5_000))
        assertNull(nextCountdown("movie", true, 5_000))
        assertTrue(canSkipIntro("episode", 30_000, 2_400_000))
        assertFalse(canSkipIntro("episode", 301_000, 2_400_000))
        assertFalse(canSkipIntro("movie", 30_000, 2_400_000))
        assertFalse(canSkipIntro("episode", 30_000, 0))
        assertEquals(10_000L, seekStep(0))
        assertEquals(0L, seekStep(3))
        assertEquals(30_000L, seekStep(25))
        assertEquals(60_000L, seekStep(50))
    }

    @Test fun elTamanoDeSubtitulosSeRecuerdaPorSerie() {
        PlayerPrefs.save(ctx, 5, SubPrefs(SubSize.LARGE, "es", "off"))
        assertEquals(SubPrefs(SubSize.LARGE, "es", "off"), PlayerPrefs.load(ctx, 5))
        assertEquals("serie nueva: solo el tamaño", SubPrefs(SubSize.LARGE), PlayerPrefs.load(ctx, 6))
        PlayerPrefs.save(ctx, 6, SubPrefs(SubSize.SMALL, "en", "es"))
        assertEquals(SubSize.LARGE, PlayerPrefs.load(ctx, 5).size)
        assertNull(SubPrefs.decode("basura"))
    }
}
