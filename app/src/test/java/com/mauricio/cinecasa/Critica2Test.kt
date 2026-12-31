package com.mauricio.cinecasa

import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.mauricio.cinecasa.data.Alert
import com.mauricio.cinecasa.data.AlertReceiver
import com.mauricio.cinecasa.data.Alerts
import com.mauricio.cinecasa.data.Catalog
import com.mauricio.cinecasa.data.CatalogView
import com.mauricio.cinecasa.data.Category
import com.mauricio.cinecasa.data.Channel
import com.mauricio.cinecasa.data.Cloud
import com.mauricio.cinecasa.data.FightParse
import com.mauricio.cinecasa.data.Fights
import com.mauricio.cinecasa.data.Guide
import com.mauricio.cinecasa.data.GuideLoader
import com.mauricio.cinecasa.data.GuideProg
import com.mauricio.cinecasa.data.Profile
import com.mauricio.cinecasa.data.Profiles
import com.mauricio.cinecasa.data.Repo
import com.mauricio.cinecasa.data.SpEvent
import com.mauricio.cinecasa.data.SpTeam
import com.mauricio.cinecasa.data.Sports
import com.mauricio.cinecasa.data.SportsCats
import com.mauricio.cinecasa.data.TextUtil
import com.mauricio.cinecasa.data.Vod
import com.mauricio.cinecasa.ui.Route
import com.mauricio.cinecasa.ui.alertNote
import com.mauricio.cinecasa.ui.menuFor
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Lo que encontró la segunda crítica, sin pantallas. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class Critica2Test {
    private val ctx: Application get() = ApplicationProvider.getApplicationContext()
    private val alarmas get() = shadowOf(ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager).scheduledAlarms.size
    private val nm get() = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    private val avisos get() = shadowOf(nm).allNotifications.size
    private val MIN = 60_000L

    @Before fun setUp() {
        Cloud.debugRpc = { _, _ -> throw java.io.IOException("sin nube en las pruebas") }
        Repo.init(ctx)
        Fights.init(ctx)
        Fights.debugReset()
        Alerts.init(ctx)
    }

    @After fun tearDown() { Fights.debugReset(); Profiles.signOut(); Repo.logout() }

    // ---------- 1. «Avisarme» ----------
    private fun guardar(a: Alert) = ctx.getSharedPreferences("avisos_app", Context.MODE_PRIVATE).edit().putString("list", JSONArray().put(
        JSONObject().put("id", a.id).put("t", a.title).put("at", a.at).put("ev", a.event).put("timed", a.timed).put("shown", a.shown)).toString()).commit()

    private fun suena(id: String) = AlertReceiver().onReceive(ctx, Intent(ctx, AlertReceiver::class.java).setAction(Alerts.ACTION).putExtra("id", id))

    @Test fun trasRecibirLaAlarmaNoQuedaOtraProgramada() {
        assertTrue(Alerts.add("fight:1", "A vs. B", System.currentTimeMillis() + 10 * MIN, true))
        assertEquals("se programó", 1, alarmas)
        suena("fight:1")
        assertEquals("no se vuelve a programar", 0, alarmas)
        assertEquals(1, avisos)
        // Otra alarma repetida, abrir la app o prender el aparato: ni suena ni se programa
        nm.cancelAll()
        suena("fight:1"); Alerts.init(ctx); AlertReceiver().onReceive(ctx, Intent(Intent.ACTION_BOOT_COMPLETED))
        assertEquals(0, alarmas)
        assertEquals("solo avisó una vez", 0, avisos)
        assertEquals("dentro de la app sigue pendiente (en la tele es el único que se ve)", listOf("fight:1"), Alerts.due(System.currentTimeMillis() + MIN).map { it.id })
    }

    @Test fun siLaHoraYaPasoAvisaUnaSolaVez() {
        val now = System.currentTimeMillis()
        guardar(Alert("fight:2", "C vs. D", now - 5 * MIN, now + 25 * MIN, true))
        // La alarma llega con la app cerrada: el proceso arranca (init) y luego la recibe
        Alerts.init(ctx); suena("fight:2")
        assertEquals(1, avisos)
        assertEquals(0, alarmas)
        nm.cancelAll()
        Alerts.init(ctx); suena("fight:2")
        assertEquals(0, avisos)
        assertEquals(0, alarmas)
    }

    @Test fun loQueFaltaSiSeVuelveAProgramar() {
        val now = System.currentTimeMillis()
        guardar(Alert("fight:3", "E vs. F", now + 60 * MIN, now + 90 * MIN, true))
        Alerts.init(ctx)
        assertEquals(1, alarmas)
        assertEquals(0, avisos)
    }

    // ---------- 2. Perfiles ----------
    @Test fun cadaPerfilVeLoSuyoSinReiniciar() {
        fun v(id: Int, cat: String) = Vod(id, "Título $id", "", 5f, 1, cat, "mp4", "", 2020)
        val adulto = Profile("a", "Ana", created = 1); val nino = Profile("n", "Leo", kids = true, created = 2)
        Repo.debugSetCatalog(Catalog(movies = listOf(v(1, "a"), v(2, "k")), vodCats = listOf(Category("a", "ACCIÓN"), Category("k", "INFANTIL"))))
        fun ve(kids: Boolean): List<Int> {
            val fin = System.currentTimeMillis() + 10_000
            while (Repo.catalog.value.view.kids != kids && System.currentTimeMillis() < fin) Thread.sleep(20)
            return Repo.catalog.value.visMovies.map { it.id }
        }
        Profiles.select(adulto)
        assertEquals(listOf(1, 2), ve(false))
        Profiles.select(nino)
        assertEquals(listOf(2), ve(true))
        assertEquals("buscar también", listOf(2), Repo.searchLocal("titulo").movies.map { it.id })
        Profiles.select(adulto)
        assertEquals(listOf(1, 2), ve(false))
        // El administrador lo vuelve infantil mientras está en uso
        Profiles.save(adulto.copy(kids = true))
        assertEquals(listOf(2), ve(true))
    }

    @Test fun elFiltroDeUnCatalogoNoCambiaAMedias() {
        val c = Catalog(movies = listOf(Vod(1, "Uno", "", 5f, 1, "a", "mp4", "", 2020)), vodCats = listOf(Category("a", "ACCIÓN"), Category("k", "INFANTIL")), view = CatalogView(kids = true, adult = false))
        assertTrue("aunque el perfil activo sea otro", c.visMovies.isEmpty())
        assertFalse("dos vistas no son iguales: la pantalla sí se entera", c == c.copy(view = CatalogView(kids = false, adult = false)))
    }

    // ---------- 6. Canal de una pelea ----------
    private fun canales(vararg n: String) = Catalog(
        channels = n.mapIndexed { i, x -> Channel(i + 1, i + 1, x, "", "", "10", 0) }, liveCats = listOf(Category("10", "DEPORTES")),
    )
    private fun pelea(a: String, b: String, vararg tv: String) =
        SpEvent("p-$a-$b", "peleas", "mma", "UFC", System.currentTimeMillis() + 3600_000, "pre", "", SpTeam("1", a.substringAfterLast(' '), a, "", "", ""), SpTeam("2", b.substringAfterLast(' '), b, "", "", ""), tv.toList(), null, "", null)
    private fun orden(e: SpEvent, c: Catalog) = Sports.channelsFor(e, c, SportsCats.auto(c)).map { it.name }

    @Test fun unApellidoComunNoLeGanaALaEmpresa() {
        val c = canales("TD MAX Costa Rica", "Santos Laguna TV", "Cruz Azul TV", "Costanera Deportes", "ESPN 2 MX", "UFC Fight Pass")
        val l = orden(pelea("Paulo Costa", "Daniel Santos", "ESPN", "UFC"), c)
        assertEquals(setOf("ESPN 2 MX", "UFC Fight Pass"), l.take(2).toSet())
        assertFalse("un pedazo de palabra no cuenta", "Costanera Deportes" in l)
        assertEquals("UFC Fight Pass", orden(pelea("Dominick Cruz", "Rob Font", "UFC"), c).first())
        assertEquals("con la cadena y un apellido por casualidad, gana la cadena sola", listOf("ESPN 2", "ESPN Costa Rica"), orden(pelea("Paulo Costa", "Rob Font", "ESPN"), canales("ESPN Costa Rica", "ESPN 2")))
    }

    @Test fun losDosApellidosOElNombreCompletoSiGanan() {
        val c = canales("UFC Fight Pass", "PPV 4: Costa vs Santos", "Evento: Paulo Costa", "Santos TV")
        val l = orden(pelea("Paulo Costa", "Daniel Santos", "UFC"), c)
        assertEquals(setOf("PPV 4: Costa vs Santos", "Evento: Paulo Costa"), l.take(2).toSet())
        assertEquals("UFC Fight Pass", l[2])
        assertEquals("también con apellidos cortos", "PPV: Pantoja vs. Van", orden(pelea("Alexandre Pantoja", "Joshua Van", "UFC"), canales("UFC Fight Pass", "PPV: Pantoja vs. Van")).first())
    }

    // ---------- 7 y 15. Guía ----------
    @Test fun laGuiaSoloRegresaALaMismaHoraSiFueHacePoco() {
        val now = 1_000_000_000_000L
        assertTrue(Guide.samePlace(now - 9 * MIN, now))
        assertFalse(Guide.samePlace(now - 11 * MIN, now))
        assertFalse(Guide.samePlace(null, now))
        assertFalse("el reloj se movió para atrás", Guide.samePlace(now + MIN, now))
    }

    @Test fun unCorteNoEsSinGuiaYSeVuelveAPedirALosTreintaSegundos() = runBlocking {
        var cae = true; var pedidos = 0
        val l = GuideLoader({ pedidos++; if (cae) throw java.io.IOException("corte") else listOf(GuideProg("Noticias", "", 1, 2)) })
        val ch = Channel(1, 1, "Uno", "", "", "1", 0)
        assertTrue(l.load(ch, 1000).isEmpty())
        assertTrue(l.failed(ch))
        cae = false
        l.load(ch, 1000 + 29_000); assertEquals("todavía no", 1, pedidos)
        assertEquals("Noticias", l.load(ch, 1000 + GuideLoader.RETRY).first().title)
        assertFalse(l.failed(ch))
    }

    // ---------- 9. Peleas sin repetir ----------
    @Test fun cadaFuncionSaleUnaSolaVez() {
        val r = FightParse.rows(Peleas.all(), Peleas.AHORA)
        val hero = FightParse.featured(r, Peleas.AHORA)!!
        val o = FightParse.once(r, hero)
        val ids = (listOf(hero) + o.live + o.thisWeek + o.weeks.flatMap { it.second } + o.important + o.results).map { it.id }
        assertEquals(ids.distinct(), ids)
        val antes = (r.live + r.thisWeek + r.weeks.flatMap { it.second } + r.important + r.results).map { it.id }.toSet()
        assertEquals("y ninguna se pierde", antes, ids.toSet())
        assertTrue(o.weeks.none { it.second.isEmpty() })
    }

    // ---------- 16. Box por año ----------
    @Test fun siFallaUnAnoSusPeleasSeQuedan() {
        fun ev(id: Int, f: String, n: String) = """{"idEvent":"$id","strEvent":"$n","dateEvent":"$f","strTime":"00:00:00","strStatus":"NS"}"""
        var cae = ""
        Fights.debugGet = { u ->
            when {
                "thesportsdb" !in u -> throw java.io.IOException("sin red")
                cae.isNotEmpty() && u.endsWith("s=$cae") -> throw java.io.IOException("caída")
                u.endsWith("s=2026") -> """{"events":[${ev(1, "2026-12-30", "Juan Uno vs Luis Dos")}]}"""
                u.endsWith("s=2027") -> """{"events":[${ev(2, "2027-01-20", "Pedro Tres vs Raul Cuatro")}]}"""
                else -> """{"events":null}"""
            }
        }
        fun ids(now: Long) = runBlocking { Fights.refresh(true, now); Fights.state.value.events.map { it.id }.sorted() }
        assertEquals(listOf("b1", "b2"), ids(Peleas.AHORA))
        cae = "2027"; assertEquals("falla el que entra", listOf("b1", "b2"), ids(Peleas.AHORA))
        cae = "2026"; assertEquals("falla el que se va", listOf("b1", "b2"), ids(Peleas.AHORA))
        // En enero siguen los resultados de diciembre
        cae = ""; assertEquals(listOf("b1", "b2"), ids(Sports.parseTime("2027-01-05T12:00:00Z")))
    }

    // ---------- Textos ----------
    @Test fun quedaEnSingularYSinCeroMinutos() {
        assertEquals("Queda 1 h", TextUtil.left(60 * MIN))
        assertEquals("Queda 1 h", TextUtil.left(60 * MIN + 40_000))
        assertEquals("Queda 1 min", TextUtil.left(MIN))
        assertEquals("Quedan 2 h", TextUtil.left(120 * MIN))
        assertEquals("Quedan 1 h 20 min", TextUtil.left(80 * MIN))
        assertEquals("Quedan 35 min", TextUtil.left(35 * MIN))
        assertEquals("Queda menos de 1 min", TextUtil.left(20_000))
        assertEquals("", TextUtil.left(0))
        assertEquals("2 h", TextUtil.duration(7200))
    }

    @Test fun elAvisoNoPrometeSinPermiso() {
        assertTrue(alertNote(true, true, exact = true).startsWith("Te avisaremos 30 minutos antes"))
        assertTrue(alertNote(true, true, exact = false).startsWith("Te avisaremos antes de que empiece"))
        assertTrue("sin permiso", alertNote(true, false).contains("sin permiso de notificaciones"))
    }

    @Test fun elPerfilInfantilNoTienePeleas() {
        assertTrue(menuFor(false).any { it.route == Route.Fights })
        assertEquals(menuFor(false).map { it.label } - "Peleas", menuFor(true).map { it.label })
    }

    @Test fun elPerfilInfantilNoVeDescargasNiGrabacionesDeAdultos() {
        fun dl(id: Int, kids: Boolean = false) = com.mauricio.cinecasa.data.Downloads.Dl("movie:$id", "movie", id, 0, "T$id", "", "", 0, 0, id.toLong(), "/x/$id", kids = kids)
        fun v(id: Int, cat: String) = Vod(id, "T$id", "", 5f, 1, cat, "mp4", "", 2020)
        val cats = listOf(Category("a", "ACCIÓN"), Category("k", "INFANTIL"))
        val infantil = Catalog(movies = listOf(v(1, "a"), v(2, "k"), v(3, "a")), vodCats = cats, view = CatalogView(kids = true, adult = false))
        val adulto = infantil.copy(view = CatalogView(kids = false, adult = false))
        val l = listOf(dl(1), dl(2), dl(3, kids = true))
        val d = com.mauricio.cinecasa.data.Downloads
        assertEquals(l, d.forProfile(l, false, adulto))
        assertEquals(listOf(2, 3), d.forProfile(l, true, infantil).map { it.id })
        // Mientras el catálogo sigue siendo el del adulto, o sin internet, solo las que bajó un perfil infantil
        assertEquals(listOf(3), d.forProfile(l, true, adulto).map { it.id })
        assertEquals(listOf(3), d.forProfile(l, true, null).map { it.id })

        fun rec(id: Int, ch: Int, kids: Boolean = false) = com.mauricio.cinecasa.data.Recorder.Rec(id, ch, "C$ch", "G$id", 0, 1, kids = kids)
        val r = listOf(rec(1, 10), rec(2, 11, kids = true))
        assertEquals(2, com.mauricio.cinecasa.data.Recorder.forProfile(r, false, adulto).size)
        assertEquals(listOf(2), com.mauricio.cinecasa.data.Recorder.forProfile(r, true, infantil).map { it.id })
    }

    @Test fun sinAlarmasExactasElAvisoSePideAntes() {
        val h = 60 * MIN
        val a = Alert("x", "A vs B", at = 10 * h - 30 * MIN, event = 10 * h, timed = true)
        assertEquals(a.at, Alerts.ringAt(a, true, 0))
        assertEquals("aunque Android se tarde una hora, llega antes de empezar", 9 * h, Alerts.ringAt(a, false, 0))
        assertEquals("si ya casi empieza, en seguida", a.at - 5 * MIN + 5_000, Alerts.ringAt(a, false, a.at - 5 * MIN))
        assertEquals("sin hora, a las 5 pm", a.at, Alerts.ringAt(a.copy(timed = false), false, 0))
    }
}
