package com.mauricio.cinecasa

import android.app.Application
import androidx.activity.compose.setContent
import androidx.test.core.app.ApplicationProvider
import com.mauricio.cinecasa.data.Account
import com.mauricio.cinecasa.data.Catalog
import com.mauricio.cinecasa.data.Category
import com.mauricio.cinecasa.data.Channel
import com.mauricio.cinecasa.data.Cloud
import com.mauricio.cinecasa.data.EpgItem
import com.mauricio.cinecasa.data.Library
import com.mauricio.cinecasa.data.LoadState
import com.mauricio.cinecasa.data.PlayItem
import com.mauricio.cinecasa.data.Prefs
import com.mauricio.cinecasa.data.Recorder
import com.mauricio.cinecasa.data.Repo
import com.mauricio.cinecasa.data.Sports
import com.mauricio.cinecasa.data.SportsCats
import com.mauricio.cinecasa.data.Xtream
import com.mauricio.cinecasa.data.nowPlaying
import com.mauricio.cinecasa.data.upNext
import com.mauricio.cinecasa.ui.LiveCut
import com.mauricio.cinecasa.ui.LiveRetry
import com.mauricio.cinecasa.ui.PauseInBackground
import com.mauricio.cinecasa.ui.bufferBytes
import com.mauricio.cinecasa.ui.neighborKey
import kotlinx.coroutines.runBlocking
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
import java.net.ServerSocket
import java.net.URLDecoder

/** Proveedor de mentira en este mismo equipo: contesta lo que diga [answer] según la acción pedida. */
class ProveedorFalso(var answer: (String) -> Pair<Int, String>) {
    private val s = ServerSocket(0)
    val url = "http://127.0.0.1:${s.localPort}"

    init {
        Thread {
            while (!s.isClosed) {
                val c = try { s.accept() } catch (_: Exception) { break }
                Thread {
                    c.use {
                        val r = it.getInputStream().bufferedReader()
                        val line = r.readLine() ?: return@use
                        while (!r.readLine().isNullOrEmpty()) { /* encabezados */ }
                        val action = Regex("action=([^& ]+)").find(line)?.groupValues?.get(1).orEmpty()
                        val (code, body) = answer(URLDecoder.decode(action, "UTF-8"))
                        val b = body.toByteArray()
                        it.getOutputStream().apply {
                            write("HTTP/1.1 $code X\r\nContent-Length: ${b.size}\r\nConnection: close\r\n\r\n".toByteArray()); write(b); flush()
                        }
                    }
                }.start()
            }
        }.apply { isDaemon = true }.start()
    }
    fun close() = s.close()
}

/** Arreglos del bloque 1 que se pueden comprobar sin aparato. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class Bloque1Test {
    private val ok = """{"user_info":{"auth":1,"status":"Active","max_connections":"1","allowed_output_formats":["ts"]}}"""
    private var prov: ProveedorFalso? = null

    @Before fun setUp() {
        Cloud.debugRpc = { _, _ -> throw java.io.IOException("sin nube en las pruebas") }
        Repo.init(ApplicationProvider.getApplicationContext<Application>())
        Repo.logout()
        Recorder.debugSet(emptyList())
    }

    @After fun tearDown() { Repo.logout(); prov?.close(); Recorder.debugSet(emptyList()) }

    private fun bueno(a: String): Pair<Int, String> = 200 to when (a) {
        "" -> ok
        "get_vod_streams" -> """[{"stream_id":1,"name":"Una","category_id":"1"},{"stream_id":1,"name":"Una","category_id":"2"},{"stream_id":2,"name":"Dos","category_id":"1"}]"""
        "get_series" -> """[{"series_id":5,"name":"Serie","category_id":"3"}]"""
        "get_live_streams" -> """[{"stream_id":9,"name":"Canal","category_id":"4"},{"stream_id":9,"name":"Canal","category_id":"5"}]"""
        else -> """[{"category_id":"1","category_name":"A"},{"category_id":"1","category_name":"A"}]"""
    }

    private fun proveedor(f: (String) -> Pair<Int, String>) = ProveedorFalso(f).also { prov?.close(); prov = it }

    private fun espera(que: String, cond: () -> Boolean) {
        val fin = System.currentTimeMillis() + 25_000
        while (!cond()) { if (System.currentTimeMillis() > fin) throw AssertionError("No pasó: $que (estado ${Repo.state.value})"); Thread.sleep(30) }
    }

    // ---------- 1, 7 y 12: reintentos ----------
    @Test fun reintentosDeUnCorte() {
        val r = LiveRetry()
        r.onReady()
        assertEquals(300L, r.next(LiveCut.SIGNAL))
        assertEquals("se estaba viendo: el formato sirve", 0, r.format)
        val esperas = (2..6).map { r.next(LiveCut.SIGNAL) }
        assertEquals(listOf(1500L, 3000L, 4500L, 6000L, 7500L), esperas)
        assertNull("no insiste para siempre", r.next(LiveCut.SIGNAL))
        assertTrue("si no abre, prueba el otro formato", r.format > 0)
    }

    @Test fun soloVuelveACeroTrasDiezSegundosBien() {
        val r = LiveRetry()
        repeat(6) { r.next(LiveCut.SIGNAL) }
        r.onReady(); repeat(9) { r.tick(true) }
        assertNull("abrir un instante no cuenta", r.next(LiveCut.SIGNAL))
        repeat(9) { r.tick(true) }; r.tick(false); repeat(9) { r.tick(true) }
        assertNull(r.next(LiveCut.SIGNAL))
        repeat(10) { r.tick(true) }
        assertEquals(300L, r.next(LiveCut.SIGNAL))
    }

    @Test fun pantallaOcupadaEsperaAntesDeCadaIntento() {
        val r = LiveRetry()
        assertEquals(listOf(1000L, 2000L, 3000L, 4000L, null), (1..5).map { r.next(LiveCut.BUSY) })
        r.reset()
        assertEquals(listOf(0L, 0L, null), (1..3).map { r.next(LiveCut.OTHER) })
    }

    // ---------- 2: al fondo ----------
    @Test fun avisaAlIrseAlFondoYAlRegresar() {
        var paro = 0; var sigue = 0
        val a = org.robolectric.Robolectric.buildActivity(androidx.activity.ComponentActivity::class.java).setup()
        a.get().setContent { PauseInBackground({ paro++ }, { sigue++ }) }
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(500))
        assertEquals("al abrir no cuenta como regresar", 0, sigue)
        a.pause().stop()
        assertEquals(1, paro)
        a.restart().start().resume()
        assertEquals(1, sigue)
    }

    // ---------- 4, 14 y 22: catálogo ----------
    @Test fun respuestaVaciaOVencidaNoBorraElCatalogo() {
        val p = proveedor(::bueno)
        Prefs.setAccount(Account(p.url, "u", "p"))
        Repo.start(force = true)
        espera("bajar el catálogo") { Repo.state.value == LoadState.Ready && !Repo.catalog.value.empty && Prefs.lastRefresh > 0 }
        assertEquals("sin repetidos en «Todo»", listOf(1, 2), Repo.catalog.value.visMovies.map { it.id })
        assertEquals("y en cada categoría donde venga", 2, Repo.catalog.value.moviesByCat.getValue("1").size)
        assertEquals(1, Repo.catalog.value.visChannels.size)
        assertEquals(1, Repo.catalog.value.vodCats.size)
        assertEquals("se recuerda cuántas pantallas permite", 1, Prefs.maxCons)

        fun otraVez(f: (String) -> Pair<Int, String>) {
            Prefs.lastRefresh = 0
            var pidio = false
            p.answer = { a -> pidio = true; f(a) }
            espera("terminar lo anterior") { Repo.start(force = true); pidio }
            espera("terminar") { Repo.state.value == LoadState.Ready }
            Thread.sleep(300)
        }
        otraVez { 200 to """{"user_info":{"auth":0,"status":"Expired"}}""" }
        assertEquals(2, Repo.catalog.value.visMovies.size)
        assertEquals("no se marca como actualizado", 0L, Prefs.lastRefresh)
        otraVez { a -> if (a.isEmpty()) 200 to ok else 200 to "[]" }
        assertEquals(2, Repo.catalog.value.visMovies.size)
        assertEquals(0L, Prefs.lastRefresh)
    }

    @Test fun soloLaListaVaciaSeConserva() {
        fun canal(id: Int) = Channel(id, id, "C$id", "", "", "1", 0)
        val viejo = Catalog(channels = listOf(canal(1)), liveCats = listOf(Category("1", "A")))
        val (c, completo) = Repo.merge(viejo, Catalog(liveCats = listOf(Category("2", "B"))))
        assertEquals(1, c.channels.size); assertEquals("B", c.liveCats.first().name); assertFalse(completo)
        val (n, bien) = Repo.merge(viejo, Catalog(channels = listOf(canal(2)), liveCats = listOf(Category("2", "B"))))
        assertEquals(2, n.channels.first().id); assertTrue(bien)
    }

    @Test fun cuentaVencidaSinCatalogoLoExplica() {
        val p = proveedor { 200 to """{"user_info":{"auth":0,"status":"Expired"}}""" }
        Prefs.setAccount(Account(p.url, "u", "p"))
        Repo.start(force = true)
        espera("avisar") { Repo.state.value is LoadState.Error }
        assertTrue((Repo.state.value as LoadState.Error).msg.contains("vencida"))
    }

    @Test fun cambiarDeCuentaAMediaBajadaNoMezcla() {
        val lento = proveedor { a -> if (a == "get_live_streams") Thread.sleep(1500); bueno(a) }
        Prefs.setAccount(Account(lento.url, "vieja", "p"))
        Repo.start(force = true)
        espera("llegar a los canales") { (Repo.state.value as? LoadState.Loading)?.msg?.contains("canales") == true }
        Repo.clearAll()
        val otro = ProveedorFalso { a -> if (a == "get_vod_streams") 200 to """[{"stream_id":77,"name":"Nueva","category_id":"1"}]""" else bueno(a) }
        try {
            Prefs.setAccount(Account(otro.url, "nueva", "p"))
            Repo.start(force = true)
            espera("bajar la nueva") { Repo.state.value == LoadState.Ready && !Repo.catalog.value.empty }
            Thread.sleep(2000) // la vieja termina de contestar
            assertEquals(listOf(77), Repo.catalog.value.movies.map { it.id })
        } finally { otro.close() }
    }

    // ---------- 16: guía ----------
    @Test fun huecoEnLaGuiaNoEsAhora() {
        val l = listOf(EpgItem("A", "", 0, 100), EpgItem("B", "", 200, 300))
        assertEquals("A", l.nowPlaying(50)?.title)
        assertNull(l.nowPlaying(150))
        assertEquals("B", l.upNext(150)?.title)
        assertEquals("B", l.nowPlaying(200)?.title)
    }

    @Test fun unCorteNoBorraLaGuiaVigente() = runBlocking {
        val t = System.currentTimeMillis() / 1000
        var cae = false
        val p = proveedor { a -> if (a == "get_short_epg" && !cae) 200 to """{"epg_listings":[
            {"title":"Uno","start_timestamp":"${t - 60}","stop_timestamp":"${t + 2}"},{"title":"Dos","start_timestamp":"${t + 2}","stop_timestamp":"${t + 3600}"}]}""" else 500 to "" }
        Prefs.setAccount(Account(p.url, "u", "p"))
        assertEquals(2, Repo.epg(9).size)
        cae = true
        Thread.sleep(2300) // termina el primero: se vuelve a pedir y falla
        assertEquals(listOf("Dos"), Repo.epg(9).map { it.title })
    }

    // ---------- 17 ----------
    @Test fun memoriaDeVideoSegunElAparato() {
        val mb = 1024 * 1024
        assertEquals(32 * mb, bufferBytes(lowMemory = true, small = false))
        assertEquals(12 * mb, bufferBytes(lowMemory = true, small = true))
        assertEquals(64 * mb, bufferBytes(lowMemory = false, small = false))
        assertEquals(20 * mb, bufferBytes(lowMemory = false, small = true))
    }

    // ---------- 21: series ----------
    private fun ep(id: Int, n: Int) = PlayItem("episode:$id", "episode", id, 50, "http://x", "Serie", "T1:E$n · x", "", 1, n)

    @Test fun alTerminarOfreceElSiguiente() {
        Library.switchTo("p", persist = false, sync = false)
        Library.saveProgress(ep(1, 1), 20 * 60_000, 40 * 60_000, ep(2, 2))
        assertEquals("episode:1", Library.latestForSeries(50)?.key)
        // Se sale en los créditos
        Library.saveProgress(ep(1, 1), 39 * 60_000, 40 * 60_000, ep(2, 2))
        val s = Library.continueWatching().single()
        assertEquals("episode:2", s.key); assertEquals(0L, s.pos)
        assertTrue(1 in Library.watched.value)
        // El último no deja nada pendiente
        Library.saveProgress(ep(2, 2), 40 * 60_000, 40 * 60_000, null)
        assertTrue(Library.continueWatching().isEmpty())
    }

    @Test fun losEspecialesVanAlFinal() = assertEquals(listOf(1, 2, 10, 0), Xtream.sortSeasons(setOf(0, 10, 2, 1)))

    // ---------- 8: foco ----------
    @Test fun alQuitarUnaTarjetaSigueLaVecina() {
        val l = listOf("a", "b", "c")
        assertEquals("b", neighborKey(l, "a")); assertEquals("b", neighborKey(l, "c"))
        assertNull(neighborKey(listOf("a"), "a")); assertNull(neighborKey(l, "z"))
    }

    // ---------- 10 ----------
    @Test fun buscarCanalesFueraDelHiloPrincipalDaLoMismo() = runBlocking {
        val c = Muestra.catalog(); val ids = SportsCats.auto(c)
        val ev = Muestra.events().first { it.id == "401873090" }
        assertNull(Sports.channelsReady(ev, c, ids))
        val l = Sports.findChannels(ev, c, ids)
        assertEquals(Sports.channelsFor(ev, c, ids).map { it.id }, l.map { it.id })
        assertTrue("se recuerda", Sports.channelsReady(ev, c, ids) === l)
        assertNull("con otro catálogo se busca de nuevo", Sports.channelsReady(ev, Muestra.catalog(), ids))
    }

    // ---------- 23: grabaciones ----------
    @Test fun dosPartidosSeguidosConservanLosDosNombres() {
        val ch = Channel(3, 3, "ESPN", "", "", "1", 0)
        val t = System.currentTimeMillis() + 3 * 3600_000L
        val a = Recorder.schedule(ch, "Uno vs Dos", t, t + 3 * 3600_000L, "nfl:1")
        val b = Recorder.schedule(ch, "Tres vs Cuatro", t + 2 * 3600_000L, t + 6 * 3600_000L, "nfl:2")
        assertEquals("una sola grabación", a.id, b.id)
        assertEquals("Uno vs Dos + Tres vs Cuatro", b.title)
        assertEquals(b.id, Recorder.forEvent("nfl:1")?.id)
        assertEquals(b.id, Recorder.forEvent("nfl:2")?.id)
        assertNull(Recorder.forEvent("nfl:22"))
        // Volver a programar el mismo no repite el nombre
        assertEquals(b.title, Recorder.schedule(ch, "Tres vs Cuatro", t + 2 * 3600_000L, t + 6 * 3600_000L, "nfl:2").title)
    }

    @Test fun alPararseAntesGuardaElMotivo() {
        val f = java.io.File.createTempFile("grab", ".ts").apply { writeBytes(ByteArray(2_500_000)) }
        val now = System.currentTimeMillis()
        val r = Recorder.Rec(1, 1, "Canal", "Partido", now - 3600_000, now + 3600_000, Recorder.RECORDING, f.path)
        Recorder.debugSet(listOf(r))
        Recorder.closeFile(r, "Android llegó al límite.")
        val n = Recorder.get(1)!!
        assertEquals(Recorder.DONE, n.status); assertTrue(n.err.contains("límite"))
        f.delete()
    }
}
