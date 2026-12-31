package com.mauricio.cinecasa.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Text
import com.mauricio.cinecasa.data.Alerts
import com.mauricio.cinecasa.data.Channel
import com.mauricio.cinecasa.data.Guide
import com.mauricio.cinecasa.data.GuideBlock
import com.mauricio.cinecasa.data.GuideLoader
import com.mauricio.cinecasa.data.GuideProg
import com.mauricio.cinecasa.data.Library
import com.mauricio.cinecasa.data.PlayItem
import com.mauricio.cinecasa.data.Prefs
import com.mauricio.cinecasa.data.Recorder
import com.mauricio.cinecasa.data.Repo
import com.mauricio.cinecasa.data.TextUtil
import kotlinx.coroutines.delay

/** Lo que dura visible el ancho de la rejilla. */
private const val SPAN_TV = 150 * 60_000L
private const val SPAN_PHONE = 90 * 60_000L

@Composable
fun GuideScreen(loader: GuideLoader = GuideLoader.default) {
    val nav = LocalNav.current
    val compact = LocalCompact.current
    val c by Repo.catalog.collectAsState()
    val favs by Library.favChannels.collectAsState()
    val recent by Library.recentChannels.collectAsState()
    var cat by remember {
        mutableStateOf((nav.state["guide_cat"] as? String) ?: if (favs.isNotEmpty()) FAVS else c.visLiveCats.firstOrNull()?.id ?: ALLCH)
    }
    val list = remember(c, cat, favs, recent) { channelsFor(cat, c, favs, recent).ifEmpty { c.visChannels } }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(30_000); now = System.currentTimeMillis() } }
    val past = remember(list) { list.any { it.archiveDays > 0 } }
    val (from, to) = Guide.window(now, past)
    val span = if (compact) SPAN_PHONE else SPAN_TV
    // Horas después ya no sirve dónde se dejó: se abre en «ahora»
    val back = remember { Guide.samePlace(nav.state["guide_at"] as? Long, now) }
    var view by remember { mutableLongStateOf((nav.state["guide_view"] as? Long)?.takeIf { back } ?: Guide.floorHalf(now)) }
    var row by remember(cat) { mutableStateOf(if ((nav.state["guide_row_cat"] as? String) == cat) (nav.state["guide_row"] as? Int) ?: 0 else 0) }
    var time by remember { mutableLongStateOf((nav.state["guide_time"] as? Long)?.takeIf { back } ?: now) }
    var focused by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf<Pair<Channel, GuideProg>?>(null) }
    val loaded = remember { mutableStateMapOf<Int, List<GuideProg>>() }
    val failed = remember { mutableStateMapOf<Int, Boolean>() }
    val rows = remember(cat) { nav.state.getOrPut("guide_list_$cat") { LazyListState() } as LazyListState }
    val gridFr = remember { FocusRequester() }

    val r = row.coerceIn(0, maxOf(0, list.size - 1))
    val v = view.coerceIn(from, to - span)
    val t = time.coerceIn(v, v + span - 1)
    val ch = list.getOrNull(r)
    val blocks = ch?.let { Guide.blocks(loaded[it.id].orEmpty(), from, to) }.orEmpty()
    val block = blocks.getOrNull(Guide.indexAt(blocks, t))

    fun keepPlace() {
        nav.state["guide_view"] = view; nav.state["guide_row"] = row; nav.state["guide_row_cat"] = cat; nav.state["guide_time"] = time
        nav.state["guide_at"] = System.currentTimeMillis()
    }
    fun select(k: Channel, b: GuideBlock) {
        val p = b.prog
        if (p == null) { keepPlace(); nav.playLive(list, list.indexOf(k).coerceAtLeast(0)) } else open = k to p
    }
    // Las teclas leen siempre lo último que se está viendo
    val cur by rememberUpdatedState(Triple(r, v, t))
    fun move(dir: Int): Boolean {
        val (cr, cv, ct) = cur
        val k = list.getOrNull(cr) ?: return false
        val bl = Guide.blocks(loaded[k.id].orEmpty(), from, to)
        val i = Guide.indexAt(bl, ct)
        val b = bl.getOrNull(i) ?: return false
        if (dir > 0) {
            val n = bl.getOrNull(i + 1) ?: return true
            view = if (n.start >= cv + span - 15 * 60_000L) Guide.floorHalf(n.start) - Guide.HALF else cv
            time = n.start
        } else {
            val p = bl.getOrNull(i - 1) ?: return false // al principio, el control sale al menú
            val nv = if (p.start < cv) Guide.floorHalf(maxOf(p.start, b.start - 2 * Guide.HALF)) else cv
            view = nv
            time = maxOf(p.start, nv)
        }
        return true
    }

    // El renglón elegido siempre a la vista
    LaunchedEffect(r, cat) {
        val info = rows.layoutInfo
        val vis = info.visibleItemsInfo.filter { it.offset >= 0 && it.offset + it.size <= info.viewportEndOffset }.map { it.index }
        if (vis.isNotEmpty() && r !in vis) rows.scrollToItem(if (r < vis.first()) r else maxOf(0, r - vis.size + 1))
    }

    if (c.channels.isEmpty()) { CenterMessage("Guía", "Tu cuenta no tiene canales en vivo"); return }

    val cats = remember(c, favs, recent) {
        buildList {
            if (favs.isNotEmpty()) add(FAVS to "★ Favoritos")
            if (recent.isNotEmpty()) add(RECENT to "Recientes")
            c.visLiveCats.forEach { k -> if ((c.channelCounts[k.id] ?: 0) > 0) add(k.id to k.name) }
            add(ALLCH to "Todos")
        }
    }
    val side = if (compact) 8.dp else 16.dp
    val rowH = if (compact) 60.dp else 52.dp
    val chanW = if (compact) 108.dp else 180.dp

    Column(Modifier.fillMaxSize().padding(horizontal = side)) {
        // ---------- Información de lo elegido ----------
        Column(Modifier.fillMaxWidth().height(if (compact) 112.dp else 104.dp).padding(top = if (compact) 6.dp else 14.dp)) {
            Text("Guía", color = C.Hi, fontSize = if (compact) 28.sp else 22.sp, fontWeight = FontWeight.Bold)
            val p = block?.prog
            if (ch != null && block != null) {
                Text(p?.title?.ifBlank { null } ?: if (loaded[ch.id] == null) "Cargando la guía…" else if (failed[ch.id] == true) "No se pudo cargar la guía. Se vuelve a intentar solo." else "Sin información de este horario", color = C.Hi, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val s = p?.start ?: block.start
                val e = p?.end ?: block.end
                Text("${ch.name} · ${Guide.label(s)} a ${TextUtil.hhmm(e)}", color = C.Accent, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (!p?.desc.isNullOrBlank()) Text(p!!.desc, color = C.Mid, fontSize = 12.sp, maxLines = if (compact) 2 else 1, overflow = TextOverflow.Ellipsis)
            }
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
            item("now") { Pill("Ahora", false, { view = Guide.floorHalf(now); time = now }) }
            items(cats, key = { it.first }) { (id, name) -> Pill(name, cat == id, { cat = id; nav.state["guide_cat"] = id }) }
        }
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            val lineW = maxWidth - chanW
            val perMs = lineW.value / span
            fun x(at: Long): Dp = ((at - v) * perMs).dp
            val pxPerMs = with(LocalDensity.current) { lineW.toPx() } / span
            val drag = rememberDraggableState { d -> view = (view.coerceIn(from, to - span) - (d / pxPerMs).toLong()).coerceIn(from, to - span); time = view }
            Column(Modifier.fillMaxSize()) {
                // ---------- Horas ----------
                Row(Modifier.height(22.dp)) {
                    Spacer(Modifier.width(chanW))
                    Box(Modifier.width(lineW).fillMaxHeight().clipToBounds()) {
                        var h = Guide.floorHalf(v)
                        while (h < v + span) {
                            if (x(h) >= 0.dp) Text(Guide.label(h), color = C.Low, fontSize = 12.sp, maxLines = 1, modifier = Modifier.offset(x = x(h) + 4.dp))
                            h += Guide.HALF
                        }
                    }
                }
                // ---------- Canales y programas ----------
                Box(
                    Modifier.fillMaxSize().testTag("rejilla").draggable(drag, Orientation.Horizontal)
                        .focusRequester(gridFr).onFocusChanged { focused = it.isFocused }
                        .onKeyEvent { e ->
                            val ok = e.key == Key.DirectionCenter || e.key == Key.Enter || e.key == Key.NumPadEnter
                            // OK se atiende al soltar: así no se va también a la ventana que abre
                            if (ok) {
                                if (e.type == KeyEventType.KeyUp) {
                                    val k = list.getOrNull(cur.first)
                                    if (k != null) {
                                        val bl = Guide.blocks(loaded[k.id].orEmpty(), from, to)
                                        bl.getOrNull(Guide.indexAt(bl, cur.third))?.let { select(k, it) }
                                    }
                                }
                                return@onKeyEvent true
                            }
                            if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
                            when (e.key) {
                                Key.DirectionDown -> { row = minOf(cur.first + 1, list.lastIndex); true }
                                Key.DirectionUp -> if (cur.first > 0) { row = cur.first - 1; true } else false
                                Key.DirectionRight -> move(1)
                                Key.DirectionLeft -> move(-1)
                                else -> false
                            }
                        }
                        .focusable(),
                ) {
                    LazyColumn(state = rows, verticalArrangement = Arrangement.spacedBy(3.dp), contentPadding = PaddingValues(bottom = 8.dp)) {
                        itemsIndexed(list, key = { _, k -> k.id }) { i, k ->
                            LaunchedEffect(k.id, now / (10 * 60_000L)) {
                                loader.cached(k)?.let { loaded[k.id] = it }
                                delay(250) // si se pasa de largo, ni se pide
                                while (true) {
                                    loaded[k.id] = loader.load(k)
                                    failed[k.id] = loader.failed(k)
                                    if (failed[k.id] != true) break
                                    delay(GuideLoader.RETRY)
                                }
                            }
                            val bl = Guide.blocks(loaded[k.id].orEmpty(), from, to)
                            val sel = if (i == r && focused) Guide.indexAt(bl, t) else -1
                            // Celular: si a lo que pasa ahora le queda poco, su cuadro no alcanza para el título y se escribe junto al canal
                            val tight = if (!compact) null else bl.firstOrNull { it.start <= now && it.end > now }?.takeIf {
                                it.prog != null && it.end > v && it.start < v + span && x(minOf(it.end, v + span)) - x(maxOf(it.start, v)) < 84.dp
                            }?.prog
                            Row(Modifier.fillMaxWidth().height(rowH)) {
                                Row(
                                    Modifier.width(chanW).fillMaxHeight().padding(end = 3.dp).background(if (i == r && focused) C.AccentSoft else C.Panel, RoundedCornerShape(8.dp))
                                        .pointerInput(k.id, list) { detectTapGestures { keepPlace(); nav.playLive(list, i) } }.padding(horizontal = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    if (!compact && k.icon.isNotBlank()) {
                                        Img(k.icon, Modifier.size(30.dp), ContentScale.Fit)
                                        Spacer(Modifier.width(8.dp))
                                    }
                                    Column {
                                        Text(k.name, color = C.Hi, fontSize = 12.sp, lineHeight = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = if (tight != null) 1 else if (compact) 3 else 2, overflow = TextOverflow.Ellipsis)
                                        if (tight != null) Text(tight.title, color = C.Mid, fontSize = 12.sp, lineHeight = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                                Box(Modifier.width(lineW).fillMaxHeight().clipToBounds()) {
                                    bl.forEachIndexed { bi, b ->
                                        if (b.end <= v || b.start >= v + span) return@forEachIndexed
                                        // Lo que empezó antes se enseña desde la orilla, para que se lea el título
                                        val left = x(maxOf(b.start, v))
                                        val width = x(minOf(b.end, v + span)) - left
                                        val on = bi == sel
                                        val airing = b.start <= now && b.end > now
                                        Box(
                                            Modifier.offset(x = left).width(width).fillMaxHeight().padding(end = 3.dp)
                                                .background(if (on) C.Accent else if (airing) C.Panel2 else C.Panel, RoundedCornerShape(8.dp))
                                                .then(if (airing && !on) Modifier.border(1.dp, C.Line, RoundedCornerShape(8.dp)) else Modifier)
                                                .pointerInput(k.id, b) { detectTapGestures { row = i; time = maxOf(b.start, v); select(k, b) } },
                                            contentAlignment = Alignment.CenterStart,
                                        ) {
                                            if (width > 46.dp) Column(Modifier.padding(horizontal = 7.dp)) {
                                                Text(
                                                    b.prog?.title?.ifBlank { null } ?: if (loaded[k.id] == null) "Cargando…" else if (failed[k.id] == true) "No cargó" else if (loaded[k.id].isNullOrEmpty()) "Sin guía" else "Sin datos",
                                                    color = if (on) C.OnAccent else if (b.prog == null || b.end <= now) C.Low else C.Hi,
                                                    fontSize = 13.sp, fontWeight = if (airing) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                                )
                                                if (b.prog != null && width > 70.dp) Text(TextUtil.hhmm(b.prog.start), color = if (on) C.OnAccent else C.Low, fontSize = 12.sp, maxLines = 1)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    // Línea de «ahora»
                    if (now >= v && now < v + span) Box(Modifier.offset(x = chanW + x(now)).width(1.5.dp).fillMaxHeight().background(Live.copy(alpha = 0.5f)))
                }
            }
        }
    }
    LaunchedEffect(Unit) { delay(80); if (!compact) runCatching { gridFr.requestFocus() } }

    open?.let { (k, p) ->
        ProgramDialog(k, p, onDismiss = { open = null }, onLive = { open = null; keepPlace(); nav.playLive(list, list.indexOf(k).coerceAtLeast(0)) }, onReplay = {
            val a = Prefs.account.value
            val url = a?.let { Guide.replayUrl(it.base, it.user, it.pass, k.id, p) }
            open = null
            if (url != null) {
                keepPlace()
                nav.play(listOf(PlayItem("catchup:${k.id}:${p.start}", "catchup", k.id, 0, url, p.title, "${k.name} · ${whenLabel(p.start)}", k.icon)), 0, 0)
            }
        })
    }
}

/** Información de un programa: ver, repetir, grabar y avisar. */
@Composable
fun ProgramDialog(ch: Channel, p: GuideProg, onDismiss: () -> Unit, onLive: () -> Unit, onReplay: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val now = System.currentTimeMillis()
    val ended = p.end <= now
    val future = p.start > now
    val replay = Guide.canReplay(ch.archiveDays, p, now)
    val key = "epg:${ch.id}:${p.start}"
    val recs by Recorder.list.collectAsState()
    val rec = recs.firstOrNull { it.covers(key) && (it.scheduled || it.recording) }
    val alerts by Alerts.list.collectAsState()
    val alerted = alerts.any { it.id == key }
    var note by remember { mutableStateOf("") }
    var needPermit by remember { mutableStateOf(false) }
    val askNotify = rememberAskNotify()
    val fr = remember { FocusRequester() }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.cardWidth(560.dp).heightIn(max = 500.dp).background(C.Panel, RoundedCornerShape(16.dp)).verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(p.title.ifBlank { ch.name }, color = C.Hi, fontSize = 21.sp, fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Text("${ch.name} · ${whenLabel(p.start)} a ${TextUtil.hhmm(p.end)}", color = C.Accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            if (p.desc.isNotBlank()) Text(p.desc, color = C.Mid, fontSize = 14.sp, maxLines = 6, overflow = TextOverflow.Ellipsis)
            if (ended && !replay) Text("Este programa ya terminó y el canal no lo guardó.", color = C.Mid, fontSize = 13.sp)
            Wrap(gap = 10.dp) {
                if (replay) ActionButton("Ver programa", onReplay, Modifier.focusRequester(fr), primary = true, icon = Icons.Filled.PlayArrow)
                ActionButton(if (ended || future) "Ver el canal en vivo" else "Ver canal", onLive, if (!replay) Modifier.focusRequester(fr) else Modifier, primary = !replay, icon = Icons.Filled.PlayArrow)
                if (rec != null) ActionButton(if (rec.recording) "Detener grabación" else "Cancelar grabación", { Recorder.stop(rec.id); note = ""; needPermit = false }, icon = Icons.Filled.FiberManualRecord)
                else if (!ended) ActionButton("Grabar", {
                    val start = maxOf(System.currentTimeMillis(), p.start - 2 * 60_000L)
                    val x = Recorder.schedule(ch, p.title.ifBlank { ch.name }, start, p.end + 5 * 60_000L, key, ch.icon)
                    val later = x.start > System.currentTimeMillis() + 20_000
                    needPermit = later && !Recorder.canExact()
                    note = if (!later) "Ya está grabando. Lo encuentras en Descargas → Grabaciones."
                    else if (needPermit) "Quedó anotada, pero falta el permiso «Alarmas y recordatorios»: así como está, solo grabará con CineCasa abierta."
                    else "Listo, se grabará ${whenLabel(x.start)}."
                }, icon = Icons.Filled.FiberManualRecord)
                if (future) ActionButton(if (alerted) "Quitar aviso" else "Avisarme", {
                    note = if (alerted) { Alerts.remove(key); "Aviso quitado." }
                    else if (Alerts.add(key, p.title.ifBlank { ch.name }, p.start, true)) { note = "Aviso puesto."; askNotify { ok -> note = alertNote(true, ok) }; note }
                    else "Ya no da tiempo de avisarte."
                }, icon = Icons.Filled.NotificationsNone)
                ActionButton("Cerrar", onDismiss)
            }
            if (note.isNotBlank()) Text(note, color = if (needPermit) C.Warn else C.Mid, fontSize = 13.sp)
            if (needPermit) ActionButton("Permitir alarmas", { if (!Recorder.openExactSettings(ctx)) note = "Este aparato no deja abrir ese ajuste. Deja CineCasa abierta a la hora de grabar." })
        }
    }
    LaunchedEffect(Unit) { delay(120); runCatching { fr.requestFocus() } }
}
