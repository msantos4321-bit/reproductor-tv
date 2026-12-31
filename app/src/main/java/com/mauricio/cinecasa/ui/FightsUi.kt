package com.mauricio.cinecasa.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.mauricio.cinecasa.BuildConfig
import com.mauricio.cinecasa.data.Alerts
import com.mauricio.cinecasa.data.FightEvent
import com.mauricio.cinecasa.data.FightParse
import com.mauricio.cinecasa.data.Fighter
import com.mauricio.cinecasa.data.Fights
import com.mauricio.cinecasa.data.SavedFight
import com.mauricio.cinecasa.data.SavedFights
import com.mauricio.cinecasa.data.TextUtil
import kotlinx.coroutines.launch
import java.util.Calendar

// ======================================================================
// Piezas compartidas
// ======================================================================
val RedCorner = Color(0xFF8E2A2A)
val BlueCorner = Color(0xFF24467F)

private val DIAS = listOf("dom", "lun", "mar", "mié", "jue", "vie", "sáb")
private val MES = listOf("ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "sep", "oct", "nov", "dic")

// ESPN manda algunos países y pesos en inglés que la traducción base no trae
private val PAISES = mapOf(
    "Croatia" to "Croacia", "Türkiye" to "Turquía", "Turkey" to "Turquía", "Switzerland" to "Suiza", "Belgium" to "Bélgica",
    "Norway" to "Noruega", "Denmark" to "Dinamarca", "Finland" to "Finlandia", "Austria" to "Austria", "Czechia" to "República Checa",
    "Slovakia" to "Eslovaquia", "Slovenia" to "Eslovenia", "Hungary" to "Hungría", "Romania" to "Rumania", "Greece" to "Grecia",
    "Ukraine" to "Ucrania", "Belarus" to "Bielorrusia", "Lithuania" to "Lituania", "Latvia" to "Letonia", "Estonia" to "Estonia",
    "Moldova" to "Moldavia", "Azerbaijan" to "Azerbaiyán", "Tajikistan" to "Tayikistán", "Turkmenistan" to "Turkmenistán",
    "Northern Ireland" to "Irlanda del Norte", "United Kingdom" to "Reino Unido", "Thailand" to "Tailandia", "Philippines" to "Filipinas",
    "Egypt" to "Egipto", "Cameroon" to "Camerún", "Iran" to "Irán", "Iraq" to "Irak", "Lebanon" to "Líbano", "Jordan" to "Jordania",
    "Afghanistan" to "Afganistán", "Iceland" to "Islandia", "Cyprus" to "Chipre", "Bosnia and Herzegovina" to "Bosnia y Herzegovina",
)
fun paisUi(p: String) = PAISES[p] ?: p
fun pesoUi(p: String) = p.replace("Catch Weight", "Peso pactado")

/** «sáb 16 ene · 17:00»; sin hora confirmada lo dice. */
fun fightDate(e: FightEvent): String {
    val c = Calendar.getInstance().apply { timeInMillis = e.whenMs }
    val day = "${DIAS[c.get(Calendar.DAY_OF_WEEK) - 1]} ${c.get(Calendar.DAY_OF_MONTH)} ${MES[c.get(Calendar.MONTH)]}"
    return "$day · " + if (e.timed) TextUtil.hhmm(e.whenMs) else "Hora por confirmar"
}

/** Cuánto falta. Se cuenta por días del calendario para que «mañana» sea mañana. */
fun fightCountdown(e: FightEvent, now: Long = System.currentTimeMillis()): String {
    if (e.live) return "En vivo"
    if (e.done) return "Terminó"
    fun midnight(t: Long) = Calendar.getInstance().apply { timeInMillis = t; set(Calendar.HOUR_OF_DAY, 12); set(Calendar.MINUTE, 0) }.timeInMillis
    val days = Math.round((midnight(e.whenMs) - midnight(now)) / 86_400_000.0).toInt()
    return when {
        e.timed && e.whenMs - now < 24 * 3600_000L -> countdown(e.whenMs, now).replaceFirstChar { it.uppercase() }
        days <= 0 -> "Es hoy"
        days == 1 -> "Es mañana"
        else -> "Faltan $days días"
    }
}

/** En la versión de Google Play no se enseñan fotos ni carteles (traen marcas). */
internal fun art(url: String): String? = url.takeIf { it.isNotBlank() && !BuildConfig.PLAY }

fun savedFight(e: FightEvent) = SavedFight(e.id, e.title, e.whenMs, art(e.main?.a?.photo.orEmpty()) ?: art(e.poster), e.org)

/** Las pantallas de peleas se «suscriben»; los avisos y lo guardado siguen las fechas nuevas. */
@Composable
fun rememberFights(): Fights.State {
    DisposableEffect(Unit) { Fights.subscribe(); onDispose { Fights.unsubscribe() } }
    val s by Fights.state.collectAsState()
    LaunchedEffect(s.events) {
        s.events.filter { it.st == "pre" && it.useful }.forEach {
            Alerts.move("fight:${it.id}", it.whenMs, it.timed)
            SavedFights.update(savedFight(it))
        }
    }
    return s
}

/** Foto redonda; mientras no carga (o si no hay), las iniciales sobre el color de su esquina. */
@Composable
fun FighterPhoto(f: Fighter, size: Dp, color: Color, modifier: Modifier = Modifier) {
    val url = if (LocalInspectionMode.current) null else art(f.photo)
    var ok by remember(url) { mutableStateOf(false) }
    Box(modifier.size(size).clip(CircleShape).background(Brush.verticalGradient(listOf(color, color.copy(alpha = 0.65f)))), contentAlignment = Alignment.Center) {
        if (!ok) Text(f.initials, color = Color.White, fontSize = (size.value * 0.32f).sp, fontWeight = FontWeight.Bold, maxLines = 1)
        if (url != null) AsyncImage(
            model = url, contentDescription = null, contentScale = ContentScale.Crop, alignment = Alignment.TopCenter,
            modifier = Modifier.fillMaxSize(), onSuccess = { ok = true }, onError = { ok = false },
        )
    }
}

private fun recLine(f: Fighter) = listOfNotNull(f.rec.ifBlank { null }, f.ko?.takeIf { f.rec.isNotBlank() && it > 0 }?.let { "$it KO" }).joinToString(" · ")

@Composable
private fun HeroFighter(f: Fighter, color: Color, lost: Boolean, winner: Boolean, modifier: Modifier) {
    val compact = LocalCompact.current
    Column(modifier.alpha(if (lost) 0.55f else 1f), horizontalAlignment = Alignment.CenterHorizontally) {
        FighterPhoto(f, if (compact) 84.dp else 88.dp, color)
        Spacer(Modifier.height(6.dp))
        Text(f.name, color = Color.White, fontSize = if (compact) 16.sp else 21.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        if (winner) Text("GANÓ", color = Color(0xFF30D158), fontSize = 13.sp, fontWeight = FontWeight.Bold)
        val rec = recLine(f)
        if (rec.isNotBlank()) Text(rec, color = Color(0xFFF2F2F7), fontSize = if (compact) 13.sp else 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        val country = paisUi(f.country)
        if (country.isNotBlank()) Row(verticalAlignment = Alignment.CenterVertically) {
            if (f.flag.isNotBlank() && !LocalInspectionMode.current) {
                AsyncImage(f.flag, null, Modifier.size(16.dp))
                Spacer(Modifier.width(5.dp))
            }
            Text(country, color = Color(0xFFD1D1D6), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (f.stance.isNotBlank()) Text(f.stance, color = Color(0xFFD1D1D6), fontSize = 12.sp)
    }
}

/** El destacado: los dos frente a frente. Siempre sobre fondo oscuro, en cualquier tema. */
@Composable
fun FightHero(e: FightEvent, modifier: Modifier = Modifier) {
    val m = e.main ?: return
    val compact = LocalCompact.current
    Box(modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Brush.horizontalGradient(listOf(RedCorner, Color(0xFF17171A), BlueCorner)))) {
        val poster = art(e.poster)
        if (poster != null && !LocalInspectionMode.current) AsyncImage(poster, null, Modifier.matchParentSize().alpha(0.18f), contentScale = ContentScale.Crop)
        Column(Modifier.fillMaxWidth().padding(horizontal = if (compact) 10.dp else 22.dp, vertical = if (compact) 14.dp else 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                e.name.takeIf { e.org != "BOX" } ?: listOf("Box", e.series).filter { it.isNotBlank() }.joinToString(" · "),
                color = Color(0xFFD1D1D6), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                HeroFighter(m.a, RedCorner, lost = m.b.win, winner = m.a.win, Modifier.weight(1f))
                Column(Modifier.width(if (compact) 104.dp else 220.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("VS", color = Color.White, fontSize = if (compact) 24.sp else 34.sp, fontWeight = FontWeight.Black)
                    if (e.live) LiveDot(m.live?.takeIf { it.round > 0 }?.let { "Asalto ${it.round}" } ?: "EN VIVO", 14)
                    else Text(fightCountdown(e), color = Color(0xFFFFD60A), fontSize = if (compact) 13.sp else 17.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                    Text(if (compact) fightDate(e).replace(" · ", "\n") else fightDate(e), color = Color.White, fontSize = 13.sp, lineHeight = 17.sp, textAlign = TextAlign.Center)
                    val extra = listOfNotNull(pesoUi(m.weight).ifBlank { null }, m.rounds.takeIf { it > 0 }?.let { "$it asaltos" })
                    if (extra.isNotEmpty()) Text(extra.joinToString(if (compact) "\n" else " · "), color = Color(0xFFD1D1D6), fontSize = 12.sp, lineHeight = 16.sp, textAlign = TextAlign.Center)
                    m.result?.method?.takeIf { it.isNotBlank() }?.let { Text(it, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
                }
                HeroFighter(m.b, BlueCorner, lost = m.a.win, winner = m.b.win, Modifier.weight(1f))
            }
            val place = listOf(e.venue, e.city).filter { it.isNotBlank() }.joinToString(" · ")
            if (place.isNotBlank()) Text(place, color = Color(0xFFD1D1D6), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

/** «sáb 16 ene», y la hora solo si ya está confirmada. */
private fun tileDate(e: FightEvent) = if (e.timed && !e.done) fightDate(e) else fightDate(e).substringBefore(" · ")

/** Tarjeta de una función en las filas. */
@Composable
fun FightTile(e: FightEvent, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val m = e.main ?: return
    val compact = LocalCompact.current
    FocusCard(modifier.width(if (compact) 260.dp else 280.dp).height(if (compact) 168.dp else 152.dp), pad = if (compact) 12.dp else 10.dp, onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(e.orgName, color = C.Accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Text("  ·  ${tileDate(e)}", color = C.Hi, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (e.live) LiveDot("EN VIVO", 12)
            else if (e.done) Text("Final", color = C.Low, fontSize = 12.sp, maxLines = 1)
            else if (e.important) Text("Importante", color = C.Gold, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            FighterPhoto(m.a, 52.dp, RedCorner, Modifier.alpha(if (m.b.win) 0.45f else 1f))
            Text("vs", color = C.Low, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 14.dp))
            FighterPhoto(m.b, 52.dp, BlueCorner, Modifier.alpha(if (m.a.win) 0.45f else 1f))
        }
        Spacer(Modifier.height(6.dp))
        Text(e.title, color = C.Hi, fontSize = 14.sp, lineHeight = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = if (e.done) 1 else 2, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.weight(1f))
        val winner = listOf(m.a, m.b).firstOrNull { it.win }
        if (e.done) {
            Text(winner?.let { "Ganó ${it.name}" } ?: m.result?.method.orEmpty(), color = C.Good, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val how = listOfNotNull(m.result?.method?.takeIf { winner != null && it.isNotBlank() }, m.result?.round?.takeIf { it > 0 }?.let { "Asalto $it" }, m.result?.time?.takeIf { it.isNotBlank() && it != "0:00" })
            Text(how.joinToString(" · "), color = C.Low, fontSize = 12.sp, maxLines = 1)
        } else {
            val place = e.city.ifBlank { e.venue }.ifBlank { pesoUi(m.weight) }
            Text(listOf(if (e.live) "" else fightCountdown(e), if (e.timed) "" else "Sin hora aún", place).filter { it.isNotBlank() }.joinToString(" · "), color = C.Mid, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

// ======================================================================
// Pantalla Peleas
// ======================================================================
@Composable
fun FightsScreen() {
    val nav = LocalNav.current
    val s = rememberFights()
    val compact = LocalCompact.current
    val side = if (compact) 16.dp else 28.dp
    var filter by remember { mutableStateOf((nav.state["fight_filter"] as? String) ?: "") }
    val mem = remember { nav.memory("fights") }
    val firstFr = remember { FocusRequester() }
    val col = remember { nav.state.getOrPut("fight_col") { LazyListState() } as LazyListState }
    val scope = rememberCoroutineScope()
    val all = remember(s.events, filter) { FightParse.rows(s.events, System.currentTimeMillis(), filter.ifBlank { null }) }
    val hero = remember(all) { FightParse.featured(all, System.currentTimeMillis()) }
    val rows = remember(all, hero) { FightParse.once(all, hero) }

    if (s.events.isEmpty()) {
        if (s.error != null) CenterMessage("Peleas", s.error) { ActionButton("Reintentar", { scope.launch { Fights.refresh(true) } }, primary = true) }
        else if (s.at == 0L) CenterMessage("Peleas", "Cargando las carteleras…", loading = true)
        else CenterMessage("Peleas", "Todavía no hay carteleras anunciadas. Vuelve pronto.") { ActionButton("Actualizar", { scope.launch { Fights.refresh(true) } }) }
        return
    }

    fun open(e: FightEvent) = nav.go(Route.FightCard(e.id))

    LazyColumn(state = col, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item("hero") {
            Column(Modifier.padding(horizontal = side).padding(top = if (compact) 0.dp else 12.dp)) {
                val filters: @Composable () -> Unit = {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("" to "Todo", "UFC" to "UFC", "PFL" to "PFL", "BOX" to "Box").forEach { (k, t) ->
                            Pill(t, filter == k, { filter = k; nav.state["fight_filter"] = k }, Modifier.rememberFocus(mem, "f:$k"))
                        }
                    }
                }
                // En la tele el título y los filtros van en un solo renglón, para que se vea más abajo
                if (compact) { PhoneTopBar("Peleas"); Spacer(Modifier.height(6.dp)); filters() }
                else Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Peleas", color = C.Hi, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(20.dp))
                    filters()
                }
                Spacer(Modifier.height(10.dp))
                if (hero != null) {
                    FightHero(hero)
                    Spacer(Modifier.height(10.dp))
                    FightActions(hero, mem, firstFr, showCard = true, modifier = Modifier.onFocusChanged { if (it.hasFocus && !compact) scope.launch { col.animateScrollToItem(0) } })
                } else Text("No hay peleas de ${if (filter == "BOX") "box" else filter} anunciadas por ahora.", color = C.Mid, fontSize = 14.sp)
            }
        }
        if (s.error != null) item("err") { Text(s.error, color = C.Warn, fontSize = 13.sp, modifier = Modifier.padding(horizontal = side)) }

        fun row(id: String, title: String, list: List<FightEvent>) {
            if (list.isEmpty()) return
            item(id) {
                val rs = remember { nav.state.getOrPut("fight_row_$id") { LazyListState() } as LazyListState }
                Column {
                    SectionTitle(title, Modifier.padding(start = side))
                    LazyRow(state = rs, contentPadding = PaddingValues(horizontal = side, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        items(list, key = { it.id }) { e -> FightTile(e, Modifier.rememberFocus(mem, "$id/${e.id}")) { open(e) } }
                    }
                }
            }
        }
        row("live", "En vivo", rows.live)
        row("week", "Esta semana", rows.thisWeek)
        // Una sola fila, con cada semana y su rótulo: así no quedan renglones casi vacíos
        if (rows.weeks.isNotEmpty()) item("later") {
            val rs = remember { nav.state.getOrPut("fight_row_later") { LazyListState() } as LazyListState }
            Column {
                SectionTitle("Próximas semanas", Modifier.padding(start = side))
                LazyRow(state = rs, contentPadding = PaddingValues(horizontal = side, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(30.dp)) {
                    items(rows.weeks, key = { it.first }) { (label, list) ->
                        Column {
                            Text(label, color = C.Mid, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                list.forEach { e -> FightTile(e, Modifier.rememberFocus(mem, "later/${e.id}")) { open(e) } }
                            }
                        }
                    }
                }
            }
        }
        row("results", "Resultados", rows.results)
        item("foot") {
            Text("Carteleras de UFC y PFL: ESPN. Box: TheSportsDB; récords: Wikipedia. Los horarios pueden cambiar.", color = C.Low, fontSize = 12.sp, modifier = Modifier.padding(horizontal = side))
        }
    }
    RestoreFocus(mem, firstFr, ready = hero != null)
}
