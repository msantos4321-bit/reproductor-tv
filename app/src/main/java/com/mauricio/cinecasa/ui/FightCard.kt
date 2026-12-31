package com.mauricio.cinecasa.ui

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Tv
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.tv.material3.Text
import com.mauricio.cinecasa.data.Alerts
import com.mauricio.cinecasa.data.Bout
import com.mauricio.cinecasa.data.Catalog
import com.mauricio.cinecasa.data.Channel
import com.mauricio.cinecasa.data.FightEvent
import com.mauricio.cinecasa.data.Fighter
import com.mauricio.cinecasa.data.Fights
import com.mauricio.cinecasa.data.Profiles
import com.mauricio.cinecasa.data.Recorder
import com.mauricio.cinecasa.data.Repo
import com.mauricio.cinecasa.data.SavedFights
import com.mauricio.cinecasa.data.SpEvent
import com.mauricio.cinecasa.data.SpTeam
import com.mauricio.cinecasa.data.Sports
import com.mauricio.cinecasa.data.SportsCats
import com.mauricio.cinecasa.data.TextUtil
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** La función como «partido», para buscar canal y grabar igual que en Deportes. */
fun fightAsEvent(e: FightEvent): SpEvent {
    fun side(f: Fighter?) = SpTeam(
        f?.id.orEmpty(), f?.takeIf { it.known }?.name?.substringAfterLast(' ').orEmpty(), f?.takeIf { it.known }?.name.orEmpty(), "", "", "",
    )
    return SpEvent(
        e.id, "peleas", "mma", if (e.org == "BOX") "Box: ${e.title}" else e.name, e.whenMs, e.st, "", side(e.main?.a), side(e.main?.b),
        e.tv + if (e.org == "BOX") emptyList() else listOf(e.org), null, "", null,
    )
}

/**
 * Android 13 o más pide permiso para las notificaciones; en la tele no hay.
 * Contesta si de verdad se van a poder enseñar, para no prometer de más.
 */
@Composable
fun rememberAskNotify(): ((Boolean) -> Unit) -> Unit {
    val ctx = LocalContext.current
    val answer = remember { arrayOf<(Boolean) -> Unit>({}) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { answer[0](it) }
    return { reply ->
        if (DeviceUi.realTv) reply(true)
        else if (Build.VERSION.SDK_INT >= 33 && ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            answer[0] = reply
            if (runCatching { ask.launch(Manifest.permission.POST_NOTIFICATIONS) }.isFailure) reply(false)
        } else reply((ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).areNotificationsEnabled())
    }
}

/** Lo que se dice al poner un aviso, ya sabiendo si hay permiso de notificaciones. */
fun alertNote(timed: Boolean, allowed: Boolean, exact: Boolean = Alerts.exact()): String =
    if (allowed) alertPromise(timed, exact)
    else "Aviso puesto, pero sin permiso de notificaciones solo lo verás con CineCasa abierta. Puedes darlo en los ajustes de tu celular."

/** Lo que se le promete al cliente al poner un aviso. */
fun alertPromise(timed: Boolean, exact: Boolean = Alerts.exact()): String {
    val t = if (!timed) "ese día en la tarde" else if (exact) "30 minutos antes" else "antes de que empiece"
    return if (DeviceUi.realTv) "Te avisaremos $t, en pantalla y con CineCasa abierta." else "Te avisaremos $t."
}

/** Los botones de una función: ver, dónde, avisar, grabar y guardar. */
@Composable
fun FightActions(e: FightEvent, mem: FocusMemory?, first: FocusRequester?, showCard: Boolean, modifier: Modifier = Modifier) {
    val nav = LocalNav.current
    val c by Repo.catalog.collectAsState()
    val cats = remember(c) { SportsCats.ids(c) }
    val sp = remember(e) { fightAsEvent(e) }
    val chans = rememberChannels(sp, c, cats).orEmpty()
    val alerts by Alerts.list.collectAsState()
    val saved by SavedFights.list.collectAsState()
    val recs by Recorder.list.collectAsState()
    val alertId = "fight:${e.id}"
    val alerted = alerts.any { it.id == alertId }
    val kept = saved.any { it.id == e.id }
    val rec = recs.firstOrNull { it.covers(sp.key) && (it.scheduled || it.recording) }
    var sheet by remember { mutableStateOf(false) }
    var recDlg by remember { mutableStateOf(false) }
    var note by remember(e.id) { mutableStateOf("") }
    val askNotify = rememberAskNotify()
    val soon = e.live || (e.st == "pre" && e.timed && e.whenMs - System.currentTimeMillis() < 30 * 60_000)

    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Wrap(gap = 10.dp) {
            var n = 0
            // El primer botón que salga recibe el foco al entrar
            fun fm(k: String): Modifier = Modifier.rememberFocus(mem, "btn:$k").then(if (n++ == 0 && first != null) Modifier.focusRequester(first) else Modifier)
            if (soon && chans.isNotEmpty()) ActionButton("Ver en vivo", { nav.playLive(chans, 0) }, fm("live"), primary = true, icon = Icons.Filled.PlayArrow)
            if (showCard) ActionButton("Ver cartelera", { nav.go(Route.FightCard(e.id)) }, fm("card"), primary = !soon)
            if (!e.done) {
                ActionButton("Dónde verla", { sheet = true }, fm("where"), icon = Icons.Filled.Tv)
                if (!e.live) ActionButton(if (alerted) "Aviso puesto" else "Avisarme", {
                    note = if (alerted) { Alerts.remove(alertId); "Aviso quitado." }
                    else if (Alerts.add(alertId, e.title, e.whenMs, e.timed)) { note = "Aviso puesto."; askNotify { ok -> note = alertNote(e.timed, ok) }; note }
                    else "Ya no da tiempo de avisarte."
                }, fm("alert"), icon = if (alerted) Icons.Filled.NotificationsActive else Icons.Filled.NotificationsNone)
                // Sin hora confirmada no se puede programar: se grabaría a ciegas
                if (rec != null) ActionButton(if (rec.recording) "Detener grabación" else "Cancelar grabación", { Recorder.stop(rec.id) }, fm("rec"), icon = Icons.Filled.FiberManualRecord)
                else if (e.timed) ActionButton("Grabar", { recDlg = true }, fm("rec"), icon = Icons.Filled.FiberManualRecord)
            }
            ActionButton(if (kept) "En Mi espacio" else "Guardar en Mi espacio", { SavedFights.toggle(savedFight(e)) }, fm("save"), icon = if (kept) Icons.Filled.Star else Icons.Filled.StarBorder)
        }
        if (note.isNotBlank()) Text(note, color = C.Mid, fontSize = 13.sp)
    }
    if (sheet) FightWhereDialog(e, c, cats) { sheet = false }
    if (recDlg) RecordEventDialog(sp, chans, c, cats) { recDlg = false }
}

/** «Dónde verla»: quién la transmite y en cuál de tus canales. */
@Composable
fun FightWhereDialog(e: FightEvent, c: Catalog, cats: Set<String>, onDone: () -> Unit) {
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    val sp = remember(e) { fightAsEvent(e) }
    val byName = rememberChannels(sp, c, cats)
    var guide by remember(e.id) { mutableStateOf(emptyList<Channel>()) }
    var scanning by remember { mutableStateOf(false) }
    var scanned by remember { mutableStateOf(false) }
    val chans = (guide + byName.orEmpty()).distinctBy { it.id }
    val fr = remember { FocusRequester() }
    Dialog(onDismissRequest = onDone, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.cardWidth(580.dp).heightIn(max = 500.dp).background(C.Panel, RoundedCornerShape(16.dp)).verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(e.title, color = C.Hi, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 2)
            Text(fightDate(e), color = C.Accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            if (e.tv.isNotEmpty()) Text("En Estados Unidos la transmite: ${e.tv.joinToString(", ")}", color = C.Mid, fontSize = 14.sp)
            if (chans.isEmpty()) Text(
                if (byName == null) "Buscando en tus canales…"
                else if (scanned) "No la encontré en la guía de tus canales de deportes. Revísalos cerca de la hora."
                else "No encontré el canal por su nombre.",
                color = C.Mid, fontSize = 14.sp,
            )
            Wrap(gap = 10.dp) {
                chans.take(5).forEachIndexed { i, ch ->
                    ActionButton("Ver en ${ch.name}", { onDone(); nav.playLive(chans, i) }, if (i == 0) Modifier.focusRequester(fr) else Modifier, primary = i == 0, icon = Icons.Filled.PlayArrow)
                }
                if (!scanned) ActionButton(if (scanning) "Buscando en la guía…" else "Buscar en la guía", {
                    if (!scanning) { scanning = true; scope.launch { guide = Sports.scanEpg(sp, c, cats); scanning = false; scanned = true } }
                }, if (chans.isEmpty()) Modifier.focusRequester(fr) else Modifier)
                ActionButton("Canales de deportes", { onDone(); nav.go(Route.SportsLive) })
                ActionButton("Cerrar", onDone)
            }
        }
    }
    LaunchedEffect(byName != null) { delay(120); runCatching { fr.requestFocus() } }
}

// ======================================================================
// Cartelera completa
// ======================================================================
@Composable
fun FightCardScreen(id: String) {
    val s = rememberFights()
    val e = s.events.firstOrNull { it.id == id }
    if (e == null && s.error != null) {
        // Sin internet: al menos lo que se guardó de ella
        val kept = SavedFights.list.collectAsState().value.firstOrNull { it.id == id }
        val scope = rememberCoroutineScope()
        val fr = remember { FocusRequester() }
        CenterMessage(
            kept?.title ?: "Cartelera",
            listOfNotNull(kept?.let { k -> listOf(if (k.org == "BOX") "Box" else k.org, fightWhen(k.whenMs)).filter { it.isNotBlank() }.joinToString(" · ") }, s.error).joinToString("\n"),
        ) {
            ActionButton(if (s.loading) "Reintentando…" else "Reintentar", { if (!s.loading) scope.launch { Fights.refresh(true) } }, Modifier.focusRequester(fr), primary = true)
        }
        LaunchedEffect(Unit) { delay(80); runCatching { fr.requestFocus() } }
        return
    }
    if (e == null) {
        CenterMessage("Cartelera", if (s.at == 0L) "Cargando…" else "Esta función ya no aparece anunciada.", loading = s.at == 0L)
        return
    }
    FightCardBody(e)
}

@Composable
fun FightCardBody(e: FightEvent) {
    val nav = LocalNav.current
    val compact = LocalCompact.current
    val side = if (compact) 16.dp else 28.dp
    val mem = remember { nav.memory("fight:${e.id}") }
    val fr = remember { FocusRequester() }
    // El box gratis solo trae la pelea principal
    val sections = e.sections.map { s -> s.name to s.bouts.filter { it.a.known || it.b.known } }.filter { it.second.isNotEmpty() }
        .ifEmpty { listOfNotNull(e.main?.takeIf { e.useful }?.let { "Pelea estelar" to listOf(it) }) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = side, end = side, bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item("hero") {
            Column {
                Spacer(Modifier.height(8.dp))
                FightHero(e)
                Spacer(Modifier.height(10.dp))
                FightActions(e, mem, fr, showCard = false)
            }
        }
        sections.forEach { (name, bouts) ->
            item("s:$name") { SectionTitle(name, Modifier.padding(top = 8.dp)) }
            bouts.forEachIndexed { i, b ->
                item("b:$name:$i") { BoutRow(b, Modifier.rememberFocus(mem, "b:$name:$i")) }
            }
        }
        item("foot") {
            val rec = sections.any { s -> s.second.any { it.a.rec.isNotBlank() || it.b.rec.isNotBlank() } }
            val notes = listOfNotNull(
                if (!e.timed) "Hora por confirmar." else null,
                if (e.org == "BOX") if (rec) "Récords: Wikipedia." else null else "Datos: ESPN. La cartelera puede cambiar.",
            )
            if (notes.isNotEmpty()) Text(notes.joinToString(" "), color = C.Low, fontSize = 12.sp)
        }
    }
    RestoreFocus(mem, fr)
}

@Composable
private fun BoutSide(f: Fighter, color: Color, lost: Boolean, right: Boolean, modifier: Modifier) {
    val compact = LocalCompact.current
    val photo: @Composable () -> Unit = { FighterPhoto(f, if (compact) 40.dp else 52.dp, color) }
    Row(modifier.alpha(if (lost) 0.55f else 1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = if (right) Arrangement.End else Arrangement.Start) {
        if (!right) { photo(); Spacer(Modifier.width(if (compact) 8.dp else 12.dp)) }
        Column(Modifier.weight(1f, fill = false), horizontalAlignment = if (right) Alignment.End else Alignment.Start) {
            val align = if (right) TextAlign.End else TextAlign.Start
            Text(f.name, color = C.Hi, fontSize = if (compact) 13.sp else 16.sp, lineHeight = if (compact) 17.sp else 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = align)
            if (f.win) Text("✓ Ganó", color = C.Good, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            if (f.rec.isNotBlank()) Text(f.rec, color = C.Mid, fontSize = 12.sp, textAlign = align)
            if (f.country.isNotBlank()) Text(paisUi(f.country), color = C.Low, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = align)
        }
        if (right) { Spacer(Modifier.width(if (compact) 8.dp else 12.dp)); photo() }
    }
}

/** Lo del centro: resultado, asalto en vivo o peso y asaltos. */
@Composable
private fun BoutInfo(b: Bout) {
    val r = b.result
    val compact = LocalCompact.current
    val lines = ArrayList<String>()
    if (b.live != null) LiveDot("Asalto ${b.live.round} · ${b.live.clock}", 12)
    else if (r != null) {
        val how = listOfNotNull(r.method.ifBlank { null }, r.round.takeIf { it > 0 }?.let { "Asalto $it" }, r.time.takeIf { it.isNotBlank() && it != "0:00" })
        if (how.isNotEmpty()) Text(how.joinToString(if (compact) " · " else "\n"), color = C.Hi, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
    } else if (!compact) Text("vs", color = C.Low, fontSize = 15.sp, fontWeight = FontWeight.Bold)
    if (b.weight.isNotBlank()) lines += pesoUi(b.weight)
    if (r == null && b.rounds > 0) lines += "${b.rounds} asaltos"
    if (lines.isNotEmpty()) Text(lines.joinToString(if (compact) " · " else "\n"), color = C.Low, fontSize = 12.sp, lineHeight = 16.sp, textAlign = TextAlign.Center)
}

@Composable
fun BoutRow(b: Bout, modifier: Modifier = Modifier) {
    val compact = LocalCompact.current
    FocusCard(modifier.fillMaxWidth(), pad = if (compact) 10.dp else 14.dp) {
        // En el celular lo del centro va arriba: en medio no caben los nombres
        if (compact) {
            Column(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) { BoutInfo(b) }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BoutSide(b.a, RedCorner, lost = b.b.win, right = false, Modifier.weight(1f))
                BoutSide(b.b, BlueCorner, lost = b.a.win, right = true, Modifier.weight(1f))
            }
        } else Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            BoutSide(b.a, RedCorner, lost = b.b.win, right = false, Modifier.weight(1f))
            Column(Modifier.width(180.dp).padding(horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) { BoutInfo(b) }
            BoutSide(b.b, BlueCorner, lost = b.a.win, right = true, Modifier.weight(1f))
        }
    }
}

// ======================================================================
// Aviso dentro de la app (en la tele es el único que se ve)
// ======================================================================
@Composable
fun BoxScope.AlertWatcher() {
    var banner by remember { mutableStateOf<Pair<String, String>?>(null) }
    val owner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    LaunchedEffect(owner) {
        // Solo con la app a la vista: en segundo plano nadie lo ve. Lo pendiente sale al volver.
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            try {
                while (true) {
                    // Un perfil infantil no ve avisos de peleas; quedan pendientes para quien los puso
                    val kids = Profiles.current.value?.kids == true
                    val a = Alerts.due().firstOrNull { !kids || !it.id.startsWith("fight:") }
                    if (a != null) {
                        banner = a.title to Alerts.text(a)
                        delay(2_000) // si se fue antes de alcanzar a leerlo, no cuenta como visto
                        Alerts.markShown(a.id)
                        delay(10_000)
                        banner = null
                    }
                    delay(if (a != null) 1_000 else 20_000)
                }
            } finally { banner = null }
        }
    }
    banner?.let { (title, body) ->
        Box(Modifier.align(Alignment.TopCenter).padding(18.dp)) {
            Column(Modifier.widthIn(max = 440.dp).background(Color(0xF0202022), RoundedCornerShape(12.dp)).padding(horizontal = 18.dp, vertical = 12.dp)) {
                Text(title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(body, color = Color(0xFFD1D1D6), fontSize = 13.sp)
            }
        }
    }
}
