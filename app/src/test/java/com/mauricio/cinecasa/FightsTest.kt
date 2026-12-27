package com.mauricio.cinecasa

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.mauricio.cinecasa.data.Alerts
import com.mauricio.cinecasa.data.Bout
import com.mauricio.cinecasa.data.FightEvent
import com.mauricio.cinecasa.data.FightParse
import com.mauricio.cinecasa.data.Fighter
import com.mauricio.cinecasa.data.Fights
import com.mauricio.cinecasa.data.Library
import com.mauricio.cinecasa.data.Repo
import com.mauricio.cinecasa.data.SavedFight
import com.mauricio.cinecasa.data.SavedFights
import com.mauricio.cinecasa.data.Sports
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Los ejemplos crudos de ESPN, TheSportsDB y Wikipedia, y lo que la transformación original saca de ellos. */
object Peleas {
    fun text(n: String) = Peleas::class.java.classLoader!!.getResourceAsStream("peleas/$n.json")!!.bufferedReader().readText()
    fun list(a: JSONArray) = (0 until a.length()).map { a.getJSONObject(it) }
    val NAMES = listOf("Daniel Dubois", "Joseph Parker", "Naoya Inoue", "Janibek Alimkhanuly", "Jaron Ennis", "Jacob Bank")
    val AHORA = Sports.parseTime("2026-12-27T07:00:00Z")

    fun wiki(): Map<String, JSONObject> = JSONObject(text("box-wiki")).let { w -> w.keys().asSequence().toList().sorted().mapIndexed { i, k -> NAMES[i] to w.getJSONObject(k) }.toMap() }
    fun fichas(): Map<String, Fighter?> = wiki().mapValues { (n, w) -> FightParse.boxeador(w, n) }
    fun ufc() = list(JSONArray(text("ufc"))).map { FightParse.evento(it, "UFC") }
    fun pfl() = FightParse.evento(JSONObject(text("pfl")), "PFL")
    fun box() = list(JSONObject(text("box-temporada")).getJSONArray("events")).map { FightParse.box(it, fichas()) }
    fun all() = ufc() + pfl() + box()
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class FightsTest {
    private val ctx: Application get() = ApplicationProvider.getApplicationContext()

    @Before fun setUp() {
        Repo.init(ctx)
        Fights.init(ctx)
        Fights.debugReset()
    }

    // ---------- Comparación campo por campo con lo que da la transformación original ----------
    private fun plain(v: Any?): Any? = when (v) {
        null, JSONObject.NULL -> null
        is JSONObject -> v.keys().asSequence().associateWith { plain(v.get(it)) }
        is JSONArray -> (0 until v.length()).map { plain(v.get(it)) }
        is Number -> v.toLong()
        else -> v
    }

    private fun arr(l: List<Any>) = JSONArray().apply { l.forEach { put(it) } }
    private fun j(f: Fighter, box: Boolean) = JSONObject().put("id", f.id).put("name", f.name).put("short", f.short).put("rec", f.rec)
        .put("country", f.country).put("flag", f.flag).put("photo", f.photo).put("win", f.win)
        .apply { if (box) put("ko", f.ko ?: JSONObject.NULL).put("stance", f.stance) }
    private fun j(b: Bout, box: Boolean) = JSONObject().put("id", b.id).put("date", b.date).put("weight", b.weight).put("rounds", b.rounds).put("st", b.st)
        .put("a", j(b.a, box)).put("b", j(b.b, box))
        .put("live", b.live?.let { JSONObject().put("round", it.round).put("clock", it.clock) } ?: JSONObject.NULL)
        .put("result", b.result?.let { JSONObject().put("method", it.method).put("round", it.round).put("time", it.time) } ?: JSONObject.NULL)
    private fun j(e: FightEvent, sections: Boolean = true): JSONObject {
        val box = e.org == "BOX"
        val o = JSONObject().put("id", e.id).put("org", e.org).put("name", e.name).put("short", e.short).put("date", e.date).put("first", e.first)
            .put("st", e.st).put("venue", e.venue).put("city", e.city).put("tv", arr(e.tv)).put("poster", e.poster).put("bouts", e.bouts)
            .put("main", e.main?.let { j(it, box) } ?: JSONObject.NULL)
        if (box) o.put("series", e.series).put("timed", e.timed)
        if (sections) o.put("sections", arr(e.sections.map { s -> JSONObject().put("name", s.name).put("date", s.date).put("bouts", arr(s.bouts.map { j(it, box) })) }))
        return o
    }

    @Test fun laCarteleraProximaSaleIgualQueEnElOriginal() = assertEquals(plain(JSONObject(Peleas.text("peleas-card"))), plain(j(Peleas.ufc()[2])))

    @Test fun laCarteleraTerminadaSaleIgualQueEnElOriginal() = assertEquals(plain(JSONObject(Peleas.text("peleas-card-final"))), plain(j(Peleas.ufc()[1])))

    @Test fun elBoxConRecordsSaleIgualQueEnElOriginal() = assertEquals(plain(JSONArray(Peleas.text("peleas-box"))), plain(arr(Peleas.box().map { j(it) })))

    @Test fun elTableroSaleIgualQueEnElOriginal() {
        val t = FightParse.tablero(Peleas.all(), Peleas.AHORA)
        val e = JSONObject(Peleas.text("peleas-board"))
        assertEquals(plain(e.getJSONArray("next")), plain(arr(t.next.map { j(it, false) })))
        assertEquals(plain(e.getJSONArray("past")), plain(arr(t.past.map { j(it, false) })))
        assertEquals(plain(e.getJSONArray("now")), plain(arr(t.now.map { j(it, false) })))
        assertEquals(e.getBoolean("live"), t.live)
    }

    @Test fun recordsPesosYNombres() {
        val f = Peleas.fichas()
        assertEquals("24-3/23,36-4/24,33-0/27,17-0/12,36-0/32,20-0/11", Peleas.NAMES.joinToString(",") { "${f[it]?.rec}/${f[it]?.ko}" })
        val w = Peleas.wiki()
        assertNull(FightParse.boxeador(w["Daniel Dubois"], "Joseph Parker"))
        assertNull(FightParse.boxeador(w["Daniel Dubois"], "Dubois"))
        assertNull(FightParse.boxeador(JSONObject(), "Daniel Dubois"))
        assertEquals("Peso paja femenino", FightParse.peso("Women's Strawweight"))
        assertEquals("Peso mosca femenino", FightParse.peso("W Flyweight"))
        assertEquals("Rara", FightParse.peso("Rara"))
        assertEquals("Nasukawa", FightParse.nombresBox("Prime Video Boxing 17 Nasukawa vs Vargas")?.a)
        assertEquals("Raul Curiel", FightParse.nombresBox("Alexis Rocha vs Raul Curiel II")?.b)
        assertNull(FightParse.nombresBox("U-Next Boxing 8"))
        assertTrue(FightParse.evento(JSONObject("""{"id":1,"competitions":[]}"""), "UFC").sections.isEmpty())
    }

    @Test fun lasFilasSeAcomodanYNoHayCarterasVacias() {
        val vacia = FightParse.evento(JSONObject("""{"id":"9","date":"2027-01-02T01:00Z","name":"Vacía","competitions":[]}"""), "UFC")
        val r = FightParse.rows(Peleas.all() + vacia, Peleas.AHORA)
        val todo = r.thisWeek + r.weeks.flatMap { it.second } + r.results + r.important
        assertFalse(todo.any { it.id == "9" })
        assertTrue(r.weeks.isNotEmpty())
        val later = r.weeks.flatMap { it.second }.map { it.whenMs }
        assertEquals(later.sorted(), later)
        assertTrue(r.important.all { it.important })
        assertTrue(r.results.any { it.name.startsWith("UFC 335") })
        assertTrue(FightParse.rows(Peleas.all(), Peleas.AHORA, "BOX").weeks.flatMap { it.second }.all { it.org == "BOX" })
        assertEquals("La semana que entra", FightParse.weekLabel(FightParse.weekStart(Peleas.AHORA + 2 * 86400_000L), Peleas.AHORA))
    }

    /** Una pelea de box sin hora sigue saliendo todo su día, aunque en UTC ya haya «pasado». */
    @Test fun sinHoraNoDesapareceElMismoDia() {
        val e = Peleas.box().first { !it.timed }
        val tarde = Fights.endOfDay(e.date) - 3600_000L
        val r = FightParse.rows(listOf(e), tarde)
        assertEquals(1, (r.thisWeek + r.weeks.flatMap { it.second }).size)
    }

    @Test fun pideAWikipediaDeDosEnDosYLoRecuerda() {
        val wiki = Peleas.wiki()
        val calls = java.util.concurrent.atomic.AtomicInteger()
        val at = java.util.concurrent.atomic.AtomicInteger()
        val peak = java.util.concurrent.atomic.AtomicInteger()
        fun serve(url: String): String = when {
            "wikipedia" in url -> {
                calls.incrementAndGet()
                peak.accumulateAndGet(at.incrementAndGet()) { a, b -> maxOf(a, b) }
                Thread.sleep(30)
                at.decrementAndGet()
                val q = java.net.URLDecoder.decode(url.substringAfter("gsrsearch="), "UTF-8").removeSuffix(" boxer")
                wiki[q]?.toString() ?: "{}"
            }
            "/ufc/" in url -> JSONObject().put("events", JSONArray(Peleas.text("ufc"))).toString()
            "/pfl/" in url -> throw java.io.IOException("caída")
            "s=2027" in url -> Peleas.text("box-temporada")
            else -> """{"events":null}"""
        }
        Fights.debugGet = ::serve
        kotlinx.coroutines.runBlocking { Fights.refresh(true, Peleas.AHORA) }
        val dubois = Fights.state.value.events.first { it.org == "BOX" && "Dubois" in it.name }
        assertEquals("24-3", dubois.main?.a?.rec)
        assertTrue("una fuente caída no tumba a las demás", Fights.state.value.events.any { it.org == "UFC" })
        assertNull(Fights.state.value.error)
        assertTrue("máximo 2 a la vez: ${peak.get()}", peak.get() <= 2)
        val first = calls.get()
        kotlinx.coroutines.runBlocking { Fights.refresh(true, Peleas.AHORA) }
        assertEquals(first, calls.get())
        // Sin internet se queda lo que había
        Fights.debugGet = { throw java.io.IOException("sin red") }
        kotlinx.coroutines.runBlocking { Fights.refresh(true, Peleas.AHORA) }
        assertTrue(Fights.state.value.events.isNotEmpty())
        assertTrue(Fights.state.value.error != null)
    }

    @Test fun elAvisoEsMediaHoraAntesOALasCinco() {
        val t = Sports.parseTime("2027-01-17T01:00Z")
        assertEquals(t - 30 * 60_000L, Alerts.alertTime(t, true))
        val fin = Fights.endOfDay("2027-01-30")
        val c = java.util.Calendar.getInstance().apply { timeInMillis = Alerts.alertTime(fin, false) }
        assertEquals(30, c.get(java.util.Calendar.DAY_OF_MONTH))
        assertEquals(17, c.get(java.util.Calendar.HOUR_OF_DAY))
        Alerts.init(ctx)
        assertFalse(Alerts.add("x", "Pasada", t, true, now = t + 1))
        assertTrue(Alerts.add("y", "Próxima", t, true, now = t - 86400_000L))
        Alerts.init(ctx)
        assertTrue("el aviso sigue al volver a abrir", Alerts.list.value.any { it.id == "y" } || t < System.currentTimeMillis())
        assertEquals(listOf("y"), Alerts.due(t - 20 * 60_000L).map { it.id })
        Alerts.markShown("y")
        assertTrue(Alerts.due(t - 20 * 60_000L).isEmpty())
        Alerts.remove("y")
        assertFalse(Alerts.has("y"))
    }

    @Test fun lasPeleasGuardadasSonDeCadaPerfil() {
        Library.switchTo("a", persist = true, sync = false)
        val f = SavedFight("1", "A vs. B", 100L, null, "UFC")
        SavedFights.add(f)
        SavedFights.add(f)
        Library.switchTo("b", persist = true, sync = false)
        assertTrue(SavedFights.list.value.isEmpty())
        Library.switchTo("a", persist = true, sync = false)
        assertEquals(listOf(f), SavedFights.list.value)
        // Llega de otro aparato
        Library.applyRemote("fight", "2", JSONObject().put("id", "2").put("t", "C vs. D").put("w", 50L).put("img", "").put("o", "BOX"), false)
        assertEquals(listOf("2", "1"), SavedFights.list.value.map { it.id })
        Library.applyRemote("fight", "2", null, true)
        SavedFights.remove("1")
        assertTrue(SavedFights.list.value.isEmpty())
    }
}
