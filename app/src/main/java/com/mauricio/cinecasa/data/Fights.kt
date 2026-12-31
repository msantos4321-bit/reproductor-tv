package com.mauricio.cinecasa.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Calendar
import java.util.concurrent.atomic.AtomicInteger

// ======================================================================
// Peleas: UFC y PFL (ESPN), box (TheSportsDB) y récords de box (Wikipedia).
// Traducción fiel de supabase/functions/peleas/transforma.ts; si cambia allá, cambia aquí.
// ======================================================================
data class Fighter(
    val id: String = "", val name: String, val short: String = name, val rec: String = "", val ko: Int? = null,
    val stance: String = "", val country: String = "", val flag: String = "", val photo: String = "", val win: Boolean = false,
    /** Peso que dice su ficha (solo box; el de la pelea se saca de los dos). */
    val boxWeight: String = "",
) {
    val known get() = name.isNotBlank() && name != TBA
    val initials: String get() = if (!known) "?" else name.split(' ').filter { it.isNotBlank() }.let { p ->
        (p.first().take(1) + if (p.size > 1) p.last().take(1) else "").uppercase()
    }
    companion object { const val TBA = "Por anunciar" }
}

data class BoutLive(val round: Int, val clock: String)
data class BoutResult(val method: String, val round: Int, val time: String)
data class Bout(
    val id: String, val date: String, val weight: String, val rounds: Int, val st: String,
    val a: Fighter, val b: Fighter, val live: BoutLive?, val result: BoutResult?,
)
data class FightSection(val name: String, val date: String, val bouts: List<Bout>)

data class FightEvent(
    val id: String, val org: String, val name: String, val short: String, val series: String = "",
    val date: String, val first: String, val timed: Boolean = true, val st: String,
    val venue: String, val city: String, val tv: List<String>, val poster: String,
    val bouts: Int, val main: Bout?, val sections: List<FightSection>,
) {
    /** Momento del evento. Sin hora confirmada: el final de ese día en el aparato (así no «pasa» antes de tiempo). */
    val whenMs: Long get() = if (timed) Sports.parseTime(date) else Fights.endOfDay(date)
    val live get() = st == "in"
    val done get() = st == "post"
    /** Hay algo que enseñar: al menos un peleador con nombre. */
    val useful get() = main != null && (main.a.known || main.b.known)
    val title: String get() = main?.takeIf { it.a.known && it.b.known }?.let { "${it.a.name} vs. ${it.b.name}" } ?: short.ifBlank { name }
    val orgName get() = if (org == "BOX") "Box" else org
    /** UFC numerado, estelar a 5 asaltos o box con los dos récords. */
    val important: Boolean get() = Regex("^UFC \\d+").containsMatchIn(name) || (main?.rounds ?: 0) >= 5 ||
        (org == "BOX" && main != null && main.a.rec.isNotBlank() && main.b.rec.isNotBlank())
}

data class FightBoard(val at: Long, val live: Boolean, val now: List<FightEvent>, val next: List<FightEvent>, val past: List<FightEvent>)

/** Las filas de la pantalla. */
data class FightRows(
    val live: List<FightEvent>, val thisWeek: List<FightEvent>, val weeks: List<Pair<String, List<FightEvent>>>,
    val important: List<FightEvent>, val results: List<FightEvent>,
) {
    val empty get() = live.isEmpty() && thisWeek.isEmpty() && weeks.isEmpty() && important.isEmpty() && results.isEmpty()
}

/** La traducción, sin red ni memoria: se prueba con los mismos ejemplos que la de la nube. */
object FightParse {
    private val PESO = mapOf(
        "Strawweight" to "Peso paja", "Flyweight" to "Peso mosca", "Bantamweight" to "Peso gallo", "Featherweight" to "Peso pluma",
        "Lightweight" to "Peso ligero", "Welterweight" to "Peso wélter", "Middleweight" to "Peso mediano",
        "Light Heavyweight" to "Peso semicompleto", "Heavyweight" to "Peso completo", "Catchweight" to "Peso pactado", "Openweight" to "Peso libre",
    )

    fun peso(t: String): String {
        if (t.isEmpty()) return ""
        val m = Regex("^(women'?s|w)\\s+(.+)$", RegexOption.IGNORE_CASE).find(t.trim())
        val b = m?.groupValues?.get(2) ?: t.trim()
        val k = PESO.keys.firstOrNull { it.equals(b, ignoreCase = true) } ?: return t.trim()
        return PESO.getValue(k) + if (m != null) " femenino" else ""
    }

    private val METODO = listOf(
        "kotko|ko/tko|knockout" to "KO/TKO", "submission" to "Sumisión", "decision" to "Decisión",
        "disqual" to "Descalificación", "no contest" to "Sin resultado", "draw" to "Empate",
    ).map { Regex(it.first, RegexOption.IGNORE_CASE) to it.second }

    /** 24-7-0 → 24-7; con empates se queda completo. */
    private fun rec(r: String) = Regex("^(\\d+)-(\\d+)-0$").find(r)?.let { "${it.groupValues[1]}-${it.groupValues[2]}" } ?: r

    private val pais = mapOf(
        "USA" to "Estados Unidos", "Brazil" to "Brasil", "Mexico" to "México", "Russia" to "Rusia", "England" to "Inglaterra",
        "Ireland" to "Irlanda", "New Zealand" to "Nueva Zelanda", "Spain" to "España", "France" to "Francia", "Germany" to "Alemania",
        "Canada" to "Canadá", "Poland" to "Polonia", "Japan" to "Japón", "South Korea" to "Corea del Sur", "Netherlands" to "Países Bajos",
        "Italy" to "Italia", "Sweden" to "Suecia", "Peru" to "Perú", "Kazakhstan" to "Kazajistán", "Kyrgyzstan" to "Kirguistán",
        "Uzbekistan" to "Uzbekistán", "Saudi Arabia" to "Arabia Saudita", "Czech Republic" to "República Checa", "Scotland" to "Escocia",
        "Wales" to "Gales", "South Africa" to "Sudáfrica", "Morocco" to "Marruecos", "Dominican Republic" to "República Dominicana",
    )

    // org.json devuelve "null" (texto) para un null: aquí cuenta como que no está
    private fun JSONObject?.s(k: String): String? = if (this == null || isNull(k)) null else optString(k)
    private fun JSONObject?.o(k: String): JSONObject? = this?.optJSONObject(k)
    private fun JSONObject?.a(k: String): List<JSONObject> = this?.optJSONArray(k).let { x -> if (x == null) emptyList() else (0 until x.length()).mapNotNull { x.optJSONObject(it) } }

    private fun peleador(c: JSONObject?): Fighter {
        val at = c.o("athlete")
        val id = c.s("id") ?: at.s("id") ?: ""
        val flag = at.o("flag")
        return Fighter(
            id = id, name = at.s("displayName") ?: Fighter.TBA, short = at.s("shortName") ?: at.s("displayName") ?: Fighter.TBA,
            rec = rec(c.a("records").firstOrNull().s("summary") ?: ""),
            country = flag.s("alt")?.let { pais[it] ?: it } ?: "", flag = flag.s("href") ?: "",
            photo = if (Regex("^\\d+$").matches(id)) "https://a.espncdn.com/i/headshots/mma/players/full/$id.png" else "",
            win = c?.optBoolean("winner") == true,
        )
    }

    fun pelea(c: JSONObject?): Bout {
        val status = c.o("status")
        val st = status.o("type").s("state") ?: "pre"
        val cs = c.a("competitors").sortedBy { it.optInt("order") }
        val a = peleador(cs.getOrNull(0)); val b = peleador(cs.getOrNull(1))
        val d = c.a("details").map { it.o("type").s("text") ?: "" }
            .firstOrNull { Regex("winner|draw|no contest|disqual", RegexOption.IGNORE_CASE).containsMatchIn(it) } ?: ""
        val met = METODO.firstOrNull { it.first.containsMatchIn(d) }?.second ?: ""
        val hay = a.win || b.win
        val period = status?.optInt("period") ?: 0
        val clock = status.s("displayClock") ?: ""
        return Bout(
            id = c.s("id") ?: "", date = c.s("date") ?: "",
            weight = peso(c.o("type").s("abbreviation") ?: c.o("type").s("text") ?: ""),
            rounds = c.o("format").o("regulation")?.optInt("periods", 3) ?: 3, st = st, a = a, b = b,
            live = if (st == "in") BoutLive(period, clock) else null,
            result = if (st == "post") BoutResult(met.ifEmpty { if (hay) "" else "Sin ganador" }, period, clock) else null,
        )
    }

    /** ESPN no dice «estelar» o «preliminar»: se sabe por la hora de inicio de cada bloque. */
    fun bloques(comps: List<JSONObject>): List<FightSection> {
        val horas = comps.map { it.s("date") ?: "" }.distinct().sortedDescending()
        val n = listOf("Cartelera estelar", "Preliminares", "Primeras peleas")
        return horas.mapIndexed { i, t -> FightSection(n[minOf(i, 2)], t, comps.filter { (it.s("date") ?: "") == t }.map { pelea(it) }.reversed()) }
    }

    private fun lugar(v: JSONObject?): String {
        val ad = v.o("address")
        val country = ad.s("country")
        val state = ad.s("state")
        val second = if (!state.isNullOrEmpty() && country == "USA") state else country?.let { pais[it] ?: it }
        return listOfNotNull(ad.s("city"), second).filter { it.isNotEmpty() }.joinToString(", ")
    }

    fun evento(e: JSONObject, org: String): FightEvent {
        val cs = e.a("competitions")
        val m = cs.lastOrNull()
        val p = pelea(m)
        val tv = cs.flatMap { c -> c.a("broadcasts").flatMap { b -> b.optJSONArray("names").let { x -> if (x == null) emptyList() else (0 until x.length()).map { x.optString(it) } } } }.distinct().take(4)
        val name = e.s("name") ?: ""
        val sn = e.s("shortName") ?: ""
        val short = if (Regex("\\d").containsMatchIn(sn)) sn else name.replace(Regex("^UFC Fight Night:\\s*", RegexOption.IGNORE_CASE), "").ifEmpty { sn }
        val venue = m.o("venue")
        return FightEvent(
            id = e.s("id") ?: "", org = org, name = name, short = short, date = m.s("date") ?: e.s("date") ?: "", first = e.s("date") ?: "",
            st = e.o("status").o("type").s("state") ?: "pre", venue = venue.s("fullName") ?: "", city = lugar(venue), tv = tv, poster = "",
            bouts = cs.size, main = p, sections = if (cs.size > 1 || p.a.id.isNotEmpty()) bloques(cs) else emptyList(),
        )
    }

    // ---------- Box ----------
    data class BoxName(val serie: String, val a: String, val b: String)

    /** «Zuffa Boxing 1 Walsh vs Ocampo» → el nombre de la función y los dos peleadores. */
    fun nombresBox(s: String): BoxName? {
        val m = Regex("^(.*?)\\s+vs\\.?\\s+(.*?)(?:\\s+(?:I{1,3}|IV|V))?$", RegexOption.IGNORE_CASE).find(s.trim()) ?: return null
        val p = Regex("^(.*\\b(?:Boxing|Fight Night|Night)\\s*\\d*)\\s+(\\S.*)$", RegexOption.IGNORE_CASE).find(m.groupValues[1])
        return BoxName(p?.groupValues?.get(1)?.trim() ?: "", (p?.groupValues?.get(2) ?: m.groupValues[1]).trim(), m.groupValues[2].trim())
    }

    private val PB = mapOf(
        "minimumweight" to "Peso paja", "light flyweight" to "Peso minimosca", "flyweight" to "Peso mosca", "super flyweight" to "Peso supermosca",
        "bantamweight" to "Peso gallo", "super bantamweight" to "Peso supergallo", "featherweight" to "Peso pluma", "super featherweight" to "Peso superpluma",
        "lightweight" to "Peso ligero", "light welterweight" to "Peso superligero", "super lightweight" to "Peso superligero", "welterweight" to "Peso wélter",
        "light middleweight" to "Peso superwélter", "super welterweight" to "Peso superwélter", "middleweight" to "Peso mediano",
        "super middleweight" to "Peso supermediano", "light heavyweight" to "Peso semicompleto", "cruiserweight" to "Peso crucero",
        "bridgerweight" to "Peso bridger", "heavyweight" to "Peso completo",
    )

    fun pesoBox(s: String): String = PB[s.lowercase().trim()] ?: ""

    private fun plano(s: String) = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD)
        .replace(Regex("[\\u0300-\\u036f]"), "").lowercase().replace(Regex("[^a-z ]"), " ").replace(Regex("\\s+"), " ").trim()

    /** Ficha de un boxeador desde Wikipedia. Solo se acepta si de verdad es él y es boxeador; si no, null y no se enseña récord. */
    fun boxeador(w: JSONObject?, nombre: String): Fighter? {
        val p = w.o("query").a("pages").firstOrNull()
        val t = p.a("revisions").firstOrNull().o("slots").o("main").s("content") ?: ""
        val partes = plano(nombre).split(" ").filter { it.length > 1 }
        val tit = plano((p.s("title") ?: "").replace(Regex("\\(.*?\\)"), "")).split(" ")
        if (partes.size < 2 || !partes.all { it in tit }) return null
        // En Android las llaves de cierre también se escapan
        val c = Regex("\\{\\{\\s*Infobox[ _]*(boxer|martial artist)", RegexOption.IGNORE_CASE).find(t)?.range?.first ?: return null
        val z = t.substring(c, minOf(t.length, c + 6000))
        fun campo(k: String): String {
            val m = Regex("\\|\\s*$k\\s*=([^\\n]*)", RegexOption.IGNORE_CASE).find(z) ?: return ""
            return m.groupValues[1].replace(Regex("<ref[\\s\\S]*?(</ref>|/>)"), "").replace(Regex("\\{\\{[^\\}]*\\}\\}"), "")
                .replace(Regex("\\[\\[(?:[^\\]|]*\\|)?([^\\]]*)\\]\\]"), "$1").trim()
        }
        fun num(k: String): Int? = Regex("^\\d+").find(campo(k))?.value?.toIntOrNull()
        val g = num("wins") ?: return null
        val total = num("total") ?: return null
        if (total == 0) return null
        val pe = num("losses") ?: 0
        val em = num("draws") ?: 0
        val nc = num("no[ _]contests?") ?: num("nc") ?: 0
        if (g + pe + em + nc != total) return null // si las cuentas no cuadran, mejor nada
        val zurdo = campo("stance")
        val lugar = campo("birth_place").split(",").last().replace(Regex("[.\\]]"), "").trim()
        val pp = pais + mapOf(
            "England" to "Inglaterra", "UK" to "Reino Unido", "US" to "Estados Unidos", "U S" to "Estados Unidos", "Denmark" to "Dinamarca",
            "Kazakhstan" to "Kazajistán", "Ukraine" to "Ucrania", "Philippines" to "Filipinas", "Cuba" to "Cuba", "Puerto Rico" to "Puerto Rico",
        )
        // Si peleó en varias divisiones, la última de la lista es la actual
        val bloque = Regex("\\|\\s*weight\\s*=([\\s\\S]{0,900}?)\\n\\s*\\|\\s*(?:height|reach|birth|nationality|stance|realname|nickname|total)\\w*\\s*=", RegexOption.IGNORE_CASE)
            .find(z)?.groupValues?.get(1) ?: campo("weight")
        val pl = Regex("([a-z ]*weight)\\b", RegexOption.IGNORE_CASE).findAll(bloque).map { it.groupValues[1].trim() }.filter { pesoBox(it).isNotEmpty() }.lastOrNull() ?: ""
        val name = (p.s("title") ?: "").replaceFirst(Regex("\\s*\\(.*?\\)"), "")
        return Fighter(
            name = name, rec = "$g-$pe" + if (em != 0) "-$em" else "", ko = num("KO") ?: 0,
            stance = if (zurdo.contains("southpaw", true)) "Zurdo" else if (zurdo.contains("orthodox", true)) "Diestro" else "",
            country = pp[lugar.replace(Regex("\\s+"), " ")] ?: if (Regex("U\\.S\\.|USA").containsMatchIn(campo("birth_place"))) "Estados Unidos" else lugar,
            photo = p.o("thumbnail").s("source") ?: "",
            boxWeight = pesoBox(pl),
        )
    }

    fun box(e: JSONObject, fichas: Map<String, Fighter?> = emptyMap()): FightEvent {
        val strTime = e.s("strTime") ?: ""
        val hora = strTime.isNotEmpty() && strTime != "00:00:00"
        val stamp = e.s("strTimestamp") ?: ""
        val raw = if (hora && stamp.isNotEmpty()) stamp else "${e.s("dateEvent") ?: ""}T${if (hora) strTime else "00:00:00"}"
        val t = if (raw.endsWith("Z")) raw else raw + "Z"
        val ev = e.s("strEvent") ?: ""
        val n = nombresBox(ev)
        fun f(x: String): Fighter {
            val w = fichas[x]
            return Fighter(name = w?.name ?: x, short = x, rec = w?.rec ?: "", ko = w?.ko, stance = w?.stance ?: "", country = w?.country ?: "", photo = w?.photo ?: "")
        }
        val st = if (Regex("finish|FT|after", RegexOption.IGNORE_CASE).containsMatchIn(e.s("strStatus") ?: "")) "post" else "pre"
        val wa = n?.let { fichas[it.a]?.boxWeight } ?: ""
        val wb = n?.let { fichas[it.b]?.boxWeight } ?: ""
        val name = if (n != null) "${n.a} vs. ${n.b}" else ev
        val country = e.s("strCountry") ?: ""
        val paisBox = pais[country] ?: mapOf("United Kingdom" to "Reino Unido", "United States" to "Estados Unidos", "Denmark" to "Dinamarca")[country] ?: country
        return FightEvent(
            id = "b" + (e.s("idEvent") ?: ""), org = "BOX", name = name, short = name, series = n?.serie ?: "", date = t, first = t, timed = hora, st = st,
            venue = e.s("strVenue") ?: "", city = listOf(e.s("strCity") ?: "", paisBox).filter { it.isNotEmpty() }.joinToString(", "),
            tv = emptyList(), poster = (e.s("strPoster") ?: "").ifEmpty { e.s("strThumb") ?: "" }, bouts = if (n != null) 1 else 0,
            main = n?.let { Bout("", t, if (wa.isNotEmpty() && wa == wb) wa else "", 0, st, f(it.a), f(it.b), null, null) },
            sections = emptyList(),
        )
    }

    /** En vivo primero, luego lo próximo por fecha, luego resultados de los últimos 30 días. */
    fun tablero(ev: List<FightEvent>, ahora: Long, maxNext: Int = 24, maxPast: Int = 12): FightBoard {
        fun ligero(e: FightEvent) = e.copy(sections = emptyList())
        fun t(e: FightEvent) = Sports.parseTime(e.date)
        val viva = ev.filter { it.st == "in" }
        val prox = ev.filter { it.st == "pre" && t(it) > ahora - 8 * 3600_000L }.sortedBy { t(it) }
        val pas = ev.filter { it.st == "post" && t(it) > ahora - 30 * 86400_000L }.sortedByDescending { t(it) }
        return FightBoard(ahora, viva.isNotEmpty(), viva.map(::ligero), prox.take(maxNext).map(::ligero), pas.take(maxPast).map(::ligero))
    }

    // ---------- Filas de la pantalla ----------
    private val MESES = listOf("enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre")

    /** Lunes a las 0:00 de la semana de [t]. */
    fun weekStart(t: Long): Long = Calendar.getInstance().apply {
        timeInMillis = t
        add(Calendar.DAY_OF_MONTH, -((get(Calendar.DAY_OF_WEEK) + 5) % 7))
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    private fun addDays(t: Long, d: Int) = Calendar.getInstance().apply { timeInMillis = t; add(Calendar.DAY_OF_MONTH, d) }.timeInMillis

    fun weekLabel(start: Long, now: Long): String {
        if (start == addDays(weekStart(now), 7)) return "La semana que entra"
        val a = Calendar.getInstance().apply { timeInMillis = start }
        val b = Calendar.getInstance().apply { timeInMillis = addDays(start, 6) }
        val ma = MESES[a.get(Calendar.MONTH)]; val mb = MESES[b.get(Calendar.MONTH)]
        val da = a.get(Calendar.DAY_OF_MONTH); val db = b.get(Calendar.DAY_OF_MONTH)
        return if (ma == mb) "Semana del $da al $db de $mb" else "Semana del $da de $ma al $db de $mb"
    }

    fun rows(events: List<FightEvent>, now: Long, org: String? = null): FightRows {
        val l = events.filter { it.useful && (org == null || it.org == org) && it.whenMs > 0 }.distinctBy { it.id }
        val live = l.filter { it.live }.sortedBy { it.whenMs }
        // Sin resultado publicado, se quita 8 h después de empezar
        val next = l.filter { it.st == "pre" && it.whenMs > now - (if (it.timed) 8 * 3600_000L else 0) && it.whenMs < addDays(now, 91) }.sortedBy { it.whenMs }
        val nextWeek = addDays(weekStart(now), 7)
        val later = next.filter { it.whenMs >= nextWeek }.groupBy { weekStart(it.whenMs) }.toSortedMap()
        return FightRows(
            live, next.filter { it.whenMs < nextWeek }, later.map { (k, v) -> weekLabel(k, now) to v },
            next.filter { it.important },
            l.filter { it.done && it.whenMs > now - 30 * 86400_000L }.sortedByDescending { it.whenMs },
        )
    }

    /** Lo que se dibuja: cada función una sola vez. La destacada no se repite abajo y las importantes llevan etiqueta, no otra fila. */
    fun once(r: FightRows, hero: FightEvent?): FightRows {
        fun List<FightEvent>.rest() = filter { it.id != hero?.id }
        return FightRows(
            r.live.rest(), r.thisWeek.rest(), r.weeks.map { (t, l) -> t to l.rest() }.filter { it.second.isNotEmpty() },
            emptyList(), r.results.rest(),
        )
    }

    /** La pelea que se destaca arriba. */
    fun featured(r: FightRows, now: Long): FightEvent? {
        val next = r.thisWeek + r.weeks.flatMap { it.second }
        val pronto = next.filter { it.whenMs < now + 28 * 86400_000L }
        fun rich(e: FightEvent) = e.main != null && e.main.a.rec.isNotBlank() && e.main.b.rec.isNotBlank()
        return r.live.firstOrNull() ?: pronto.firstOrNull { it.important && rich(it) } ?: next.firstOrNull { rich(it) } ?: next.firstOrNull() ?: r.results.firstOrNull()
    }
}

// ======================================================================
// Datos: directo desde el aparato, sin nube nuestra
// ======================================================================
object Fights {
    private const val ESPN = "https://site.api.espn.com/apis/site/v2/sports/mma"
    private const val BOX = "https://www.thesportsdb.com/api/v1/json/123/eventsseason.php?id=4445&s="
    private const val WIKI = "https://en.wikipedia.org/w/api.php?action=query&format=json&formatversion=2&generator=search&gsrlimit=1" +
        "&prop=revisions%7Cpageimages&rvprop=content&rvslots=main&rvsection=0&piprop=thumbnail&pithumbsize=400&gsrsearch="
    private const val UA = "CineCasa/2 (app de Android para ver television)"

    data class State(val events: List<FightEvent> = emptyList(), val at: Long = 0, val error: String? = null, val loading: Boolean = false)

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> get() = _state

    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO + kotlinx.coroutines.CoroutineExceptionHandler { _, e -> android.util.Log.w("CineCasa", "peleas", e) })
    private val users = AtomicInteger(0)
    private var loop: Job? = null
    private val lock = Mutex()
    private var dir: File? = null
    private val wikiMemo = java.util.concurrent.ConcurrentHashMap<String, String>()

    /** Solo para pruebas: contesta en lugar de internet. */
    @Volatile internal var debugGet: ((String) -> String)? = null
    internal fun debugSet(s: State) { _state.value = s }
    internal fun debugReset() { _state.value = State(); wikiMemo.clear(); dir?.deleteRecursively(); debugGet = null }

    fun init(ctx: Context) { dir = File(ctx.cacheDir, "peleas") }

    fun subscribe() { if (users.incrementAndGet() == 1 || loop?.isActive != true) startLoop() }
    fun unsubscribe() { if (users.decrementAndGet() <= 0) { users.set(0); loop?.cancel(); loop = null } }

    private fun startLoop() {
        loop?.cancel()
        loop = io.launch {
            while (true) {
                refresh()
                val s = _state.value
                delay(if (s.events.any { it.live } || s.error != null) 30_000 else 5 * 60_000)
            }
        }
    }

    fun find(id: String): FightEvent? = _state.value.events.firstOrNull { it.id == id }

    /** Fin del día (hora del aparato) de una fecha «AAAA-MM-DD…». */
    fun endOfDay(date: String): Long {
        val p = date.take(10).split('-').mapNotNull { it.toIntOrNull() }
        if (p.size != 3) return 0
        return Calendar.getInstance().apply { clear(); set(p[0], p[1] - 1, p[2], 23, 59, 0) }.timeInMillis
    }

    private fun get(url: String): String {
        debugGet?.let { return it(url) }
        val req = Request.Builder().url(url).header("User-Agent", UA).build()
        Net.quick.newCall(req).execute().use { r ->
            if (!r.isSuccessful) throw java.io.IOException("peleas ${r.code}")
            return r.body?.string().orEmpty()
        }
    }

    private fun list(a: JSONArray?): List<JSONObject> = if (a == null) emptyList() else (0 until a.length()).mapNotNull { a.optJSONObject(it) }

    private fun espn(org: String, now: Long): List<FightEvent> {
        val f = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }
        val range = f.format(java.util.Date(now - 30 * 86400_000L)) + "-" + f.format(java.util.Date(now + 90 * 86400_000L))
        val o = JSONObject(get("$ESPN/${org.lowercase()}/scoreboard?limit=100&dates=$range"))
        return list(o.optJSONArray("events")).map { FightParse.evento(it, org) }
    }

    /** Lo que llegó y los años que no contestaron. */
    private class BoxAnswer(val list: List<JSONObject>, val failed: Set<Int>)

    private fun boxRaw(now: Long): BoxAnswer {
        fun year(t: Long) = Calendar.getInstance().apply { timeInMillis = t }.get(Calendar.YEAR)
        // Los años de la ventana: en enero todavía hacen falta los resultados de diciembre
        val years = (year(now - 30 * 86400_000L)..year(now + 92 * 86400_000L)).toList()
        val failed = HashSet<Int>()
        val l = years.flatMap { y ->
            runCatching { list(JSONObject(get(BOX + y)).optJSONArray("events")) }.getOrElse { failed += y; emptyList() }
        }
        if (failed.size == years.size) throw java.io.IOException("sin box")
        // Solo lo de la ventana: no se consulta a Wikipedia por peleas que no se van a enseñar
        return BoxAnswer(l.distinctBy { it.optString("idEvent") }.filter {
            val t = endOfDay(it.optString("dateEvent"))
            t > now - 30 * 86400_000L && t < now + 92 * 86400_000L
        }, failed)
    }

    /** Ficha guardada 7 días en disco; null si no es él o no se pudo consultar. */
    private fun ficha(name: String): Fighter? {
        val key = java.net.URLEncoder.encode(name, "UTF-8")
        val file = dir?.let { File(it, "w_" + key.take(80) + ".json") }
        val saved = file?.takeIf { it.exists() && System.currentTimeMillis() - it.lastModified() < 7 * 86400_000L }
        val text = wikiMemo[key] ?: saved?.let { runCatching { it.readText() }.getOrNull() }
            ?: runCatching {
                get(WIKI + java.net.URLEncoder.encode("$name boxer", "UTF-8").replace("+", "%20")).also { t ->
                    JSONObject(t) // una respuesta a medias no se guarda
                    runCatching { file?.parentFile?.mkdirs(); file?.writeText(t) }
                }
            }.getOrNull()
            // Sin internet sirve la ficha vieja
            ?: file?.let { runCatching { it.readText() }.getOrNull() } ?: return null
        wikiMemo[key] = text
        return runCatching { FightParse.boxeador(JSONObject(text), name) }.getOrNull()
    }

    suspend fun refresh(force: Boolean = false, now: Long = System.currentTimeMillis()) = lock.withLock {
        withContext(Dispatchers.IO) {
            val old = _state.value
            val ttl = if (old.events.any { it.live }) 30_000L else 5 * 60_000L
            if (!force && old.error == null && old.at > 0 && now - old.at < ttl - 1000) return@withContext
            _state.value = old.copy(loading = true)
            coroutineScope {
                val ufc = async { runCatching { espn("UFC", now) }.getOrNull() }
                val pfl = async { runCatching { espn("PFL", now) }.getOrNull() }
                val box = async { runCatching { boxRaw(now) }.getOrNull() }
                val u = ufc.await(); val p = pfl.await(); val ans = box.await(); val raw = ans?.list
                if (u == null && p == null && raw == null) {
                    _state.value = old.copy(loading = false, error = "No se pudieron cargar las peleas. Revisa tu internet.")
                    return@coroutineScope
                }
                // Lo que falló se queda como estaba
                fun keep(org: String) = old.events.filter { it.org == org }
                val mma = (u ?: keep("UFC")) + (p ?: keep("PFL"))
                val prevBox = keep("BOX").associateBy { it.id }
                // Si solo falló un año, sus peleas se quedan como estaban
                val stale = if (ans == null) emptyList() else prevBox.values.filter { e -> e.date.take(4).toIntOrNull() in ans.failed && ans.list.none { "b" + it.optString("idEvent") == e.id } }
                val plain = raw?.map { e -> FightParse.box(e).let { n -> prevBox[n.id]?.takeIf { it.date == n.date && it.st == n.st } ?: n } } ?: keep("BOX")
                _state.value = State(mma + plain + stale, now, null, false)
                if (raw == null) return@coroutineScope
                // Primero se enseña la cartelera; los récords de box llegan después
                val names = raw.flatMap { e -> FightParse.nombresBox(e.optString("strEvent"))?.let { listOf(it.a, it.b) } ?: emptyList() }
                    .filter { it.trim().contains(' ') }.distinct()
                val gate = Semaphore(2)
                val fichas = names.map { n -> async { n to gate.withPermit { ficha(n) } } }.awaitAll().toMap()
                _state.value = State(mma + raw.map { FightParse.box(it, fichas) } + stale, now, null, false)
            }
        }
    }
}
