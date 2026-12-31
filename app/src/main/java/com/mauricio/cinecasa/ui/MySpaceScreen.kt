package com.mauricio.cinecasa.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.tv.material3.Text
import com.mauricio.cinecasa.data.Catalog
import com.mauricio.cinecasa.data.Channel
import com.mauricio.cinecasa.data.Library
import com.mauricio.cinecasa.data.MySpace
import com.mauricio.cinecasa.data.Profiles
import com.mauricio.cinecasa.data.Progress
import com.mauricio.cinecasa.data.Repo
import com.mauricio.cinecasa.data.Saved
import com.mauricio.cinecasa.data.SavedFight
import com.mauricio.cinecasa.data.SavedFights
import com.mauricio.cinecasa.data.SpaceItem
import com.mauricio.cinecasa.data.SpaceRow
import com.mauricio.cinecasa.data.SpaceSort
import com.mauricio.cinecasa.data.Sports
import com.mauricio.cinecasa.data.Teams
import com.mauricio.cinecasa.data.TextUtil
import com.mauricio.cinecasa.data.nowPlaying
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class SpaceTab(val label: String) { ALL("Todo"), SERIES("Series"), MOVIES("Películas"), CHANNELS("Canales"), SPORTS("Deportes y peleas") }

/** Junta lo guardado con lo que se sabe del catálogo (género, duración, si ya se vio). */
internal fun spaceItems(c: Catalog, saved: List<Saved>, seen: Map<String, Long>, progress: Map<String, Progress>): List<SpaceItem> {
    val inProgress = progress.values.map { if (it.kind == "episode") "series:${it.seriesId}" else "movie:${it.id}" }.toSet()
    fun finished(key: String) = key in seen && key !in inProgress
    val out = ArrayList<SpaceItem>()
    val have = HashSet<String>()
    fun movie(id: Int, title: String, image: String, added: Long) {
        val v = c.movieById[id]
        if (v != null && !c.visibleCat(v.cat)) return
        val i = Repo.cachedVodInfo(id)
        have += "movie:$id"
        out += SpaceItem(
            "movie", id, v?.title ?: title, v?.icon?.ifBlank { null } ?: image, added,
            MySpace.genre(i?.genre.orEmpty(), v?.let { c.vodCatName[it.cat] }.orEmpty()),
            i?.rating?.takeIf { it > 0 } ?: v?.rating ?: 0f, (i?.durationSecs ?: 0) / 60, v?.year ?: 0, finished("movie:$id"),
        )
    }
    fun show(id: Int, title: String, image: String, added: Long) {
        val s = c.showById[id]
        if (s != null && !c.visibleCat(s.cat)) return
        have += "series:$id"
        // Si salieron episodios después de terminarla, deja de estar «vista»
        val done = finished("series:$id") && (s == null || !MySpace.hasNews(s.lastMod, seen.getValue("series:$id")))
        out += SpaceItem(
            "series", id, s?.title ?: title, s?.cover?.ifBlank { null } ?: image, added,
            MySpace.genre(s?.genre.orEmpty(), s?.let { c.seriesCatName[it.cat] }.orEmpty()), s?.rating ?: 0f, 0, s?.year ?: 0, done,
        )
    }
    for (s in saved) if (s.kind == "movie") movie(s.id, s.title, s.image, s.added) else show(s.id, s.title, s.image, s.added)
    // «Ya vistas» también incluye lo que terminaste sin haberlo guardado (si sigue en el catálogo)
    for ((key, at) in seen) {
        if (key in have || !finished(key)) continue
        val id = key.substringAfter(':').toIntOrNull() ?: continue
        if (key.startsWith("movie:")) c.movieById[id]?.let { movie(id, it.title, it.icon, at) }
        else c.showById[id]?.let { show(id, it.title, it.cover, at) }
    }
    return out
}

/** Series guardadas o a medias con episodios agregados después de lo último que viste. */
internal fun spaceNews(c: Catalog, saved: List<Saved>, seen: Map<String, Long>, progress: Map<String, Progress>): List<Int> {
    val ids = saved.filter { it.kind == "series" }.map { it.id } + progress.values.filter { it.kind == "episode" }.map { it.seriesId } +
        seen.keys.filter { it.startsWith("series:") }.mapNotNull { it.substringAfter(':').toIntOrNull() }
    return ids.distinct().mapNotNull { id ->
        val s = c.showById[id]?.takeIf { c.visibleCat(it.cat) } ?: return@mapNotNull null
        val last = maxOf(seen["series:$id"] ?: 0L, progress.values.filter { it.kind == "episode" && it.seriesId == id }.maxOfOrNull { it.updated } ?: 0L)
        if (MySpace.hasNews(s.lastMod, last)) s else null
    }.sortedByDescending { it.lastMod }.map { it.id }
}

@Composable
fun MySpaceScreen() {
    val nav = LocalNav.current
    val c by Repo.catalog.collectAsState()
    val saved by Library.myList.collectAsState()
    val progress by Library.progress.collectAsState()
    val seen by Library.seen.collectAsState()
    val favs by Library.favChannels.collectAsState()
    val teams by Teams.list.collectAsState()
    val allFights by SavedFights.list.collectAsState()
    val board by Sports.board.collectAsState()
    val me by Profiles.current.collectAsState()
    // En un perfil infantil no hay Peleas
    val kids = me?.kids == true
    val fights = if (kids) emptyList() else allFights
    val compact = LocalCompact.current
    val side = if (compact) 16.dp else 28.dp
    val mem = remember { nav.memory("mylist") }
    val colState = remember { nav.state.getOrPut("space_col") { LazyListState() } as LazyListState }
    val firstFr = remember { FocusRequester() }
    val tabFr = remember { FocusRequester() }

    var tab by remember { mutableStateOf(nav.state["space_tab"] as? SpaceTab ?: SpaceTab.ALL) }
    var sort by remember { mutableStateOf(nav.state["space_sort"] as? SpaceSort ?: SpaceSort.ADDED) }
    var maxMin by remember { mutableIntStateOf(nav.state["space_min"] as? Int ?: 0) }
    var infoTick by remember { mutableIntStateOf(0) }
    var picked by remember { mutableStateOf<SpaceItem?>(null) }
    var inside by remember { mutableStateOf(false) }
    val shownPicks = remember { ArrayList<String>() }
    var dropFight by remember { mutableStateOf<SavedFight?>(null) }

    // La duración y el género de una película vienen en su ficha: se piden una por una (quedan guardados en el aparato)
    LaunchedEffect(saved, c) {
        val missing = saved.filter { it.kind == "movie" && c.movieById[it.id] != null && Repo.cachedVodInfo(it.id) == null }.take(80)
        var got = false
        for (s in missing) if (Repo.vodInfo(s.id) != null) got = true
        if (got) {
            val was = inside // si ya se fue al menú, no se le regresa
            infoTick++
            // Si la tarjeta enfocada cambió de fila, el foco la sigue
            delay(120)
            if (was) mem.focus(mem.key)
        }
    }
    DisposableEffect(teams.isNotEmpty()) {
        val on = teams.isNotEmpty()
        if (on) Sports.subscribe()
        onDispose { if (on) Sports.unsubscribe() }
    }

    val mine = remember(c, saved, seen, progress, infoTick) { spaceItems(c, saved, seen, progress) }
    val layout = remember(mine, sort, maxMin, tab) { MySpace.arrange(mine, sort, if (tab == SpaceTab.MOVIES) maxMin else 0) }
    val watching = remember(progress, c) {
        Library.continueWatching().filter { p ->
            val cat = if (p.kind == "movie") c.movieById[p.id]?.cat else c.showById[p.seriesId]?.cat
            cat == null || c.visibleCat(cat)
        }
    }
    val news = remember(c, saved, seen, progress) { spaceNews(c, saved, seen, progress) }
    val channels = remember(c, favs) { favs.mapNotNull { c.channelById[it] }.filter { c.visibleCat(it.cat) } }
    val games = remember(board, teams, kids) {
        board.events.filter { e -> !e.done && !(kids && e.sp == "mma") && teams.any { e.has(it.key) } }.sortedBy { it.start }.take(20)
    }
    val nextFights = remember(fights) { val t = System.currentTimeMillis() - 6 * 3600_000L; fights.filter { it.whenMs >= t } }
    val started = remember(progress) { progress.values.map { if (it.kind == "episode") "series:${it.seriesId}" else "movie:${it.id}" }.toSet() }
    val today = watching.firstOrNull()
    val firstNew = if (today == null) mine.filter { !it.seen && it.key !in started }.maxByOrNull { it.added } else null

    val canPick = remember(mine, started) { MySpace.pick(mine, started, emptyList()) != null }

    fun open(i: SpaceItem) {
        val route = if (i.kind == "movie") c.movieById[i.id]?.let { Route.MovieDetail(it) } else c.showById[i.id]?.let { Route.ShowDetail(it) }
        if (route != null) nav.go(route)
        else titleGone(c, i.title, "Quitar de Mi espacio") { i.ids.forEach { if (Library.inList(i.kind, it)) Library.toggleList(i.kind, it, i.title, i.image) } }
    }

    /** Quita de Mi espacio sin perder el foco: pasa a la vecina aunque las filas se vuelvan a acomodar. */
    fun remove(i: SpaceItem, keys: List<String>, fk: String) {
        if (i.ids.none { Library.inList(i.kind, it) }) return
        val next = neighborKey(keys, fk)
        mem.removing(keys, fk, tabFr) { i.ids.forEach { if (Library.inList(i.kind, it)) Library.toggleList(i.kind, it, i.title, i.image) } }
        uiScope.launch { delay(150); if (!mem.focus(next)) runCatching { tabFr.requestFocus() } }
    }

    val nothing = saved.isEmpty() && watching.isEmpty() && favs.isEmpty() && teams.isEmpty() && fights.isEmpty() && mine.isEmpty()
    if (nothing) {
        val goFr = remember { FocusRequester() }
        CenterMessage("Tu espacio está por estrenarse", "Entra a una película o serie y elige «Agregar a Mi espacio». Aquí aparecerá ordenado, junto con lo que vas viendo, tus canales y tus equipos.") {
            ActionButton("Ir a Películas", { nav.go(Route.Movies()) }, Modifier.focusRequester(goFr), primary = true)
        }
        LaunchedEffect(Unit) { delay(60); runCatching { goFr.requestFocus() } }
        return
    }

    val posterKeys = (layout.series + layout.movies).flatMap { r -> r.items.map { "t/${it.key}" } }

    @Composable
    fun posters(rowId: String, list: List<SpaceItem>, keys: List<String>, prefix: String) {
        val state = remember(rowId) { nav.state.getOrPut("space_row_$rowId") { LazyListState() } as LazyListState }
        LazyRow(state = state, contentPadding = PaddingValues(horizontal = side, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            items(list, key = { it.key }) { i ->
                val fk = "$prefix/${i.key}"
                PosterCard(i.title, i.image, { open(i) }, Modifier.rememberFocus(mem, fk), width = 100.dp,
                    watched = i.seen, onLongClick = { remove(i, keys, fk) })
            }
        }
    }

    @Composable
    fun sortPill() {
        Pill("Orden: ${sort.label}", false, {
            sort = SpaceSort.entries[(sort.ordinal + 1) % SpaceSort.entries.size]; nav.state["space_sort"] = sort
        }, Modifier.rememberFocus(mem, "sort"))
    }

    fun blockItems(scope: androidx.compose.foundation.lazy.LazyListScope, title: String, rows: List<SpaceRow>) {
        if (rows.isEmpty()) return
        scope.item(key = "h_$title") {
            Text("$title (${rows.sumOf { it.items.size }})", color = C.Hi, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = side, top = 4.dp))
        }
        for (r in rows) scope.item(key = r.id) {
            Column {
                if (r.title.isNotEmpty()) SectionTitle(r.title, Modifier.padding(start = side))
                posters(r.id, r.items, posterKeys, "t")
            }
        }
    }

    LazyColumn(state = colState, modifier = Modifier.fillMaxSize().onFocusChanged { inside = it.hasFocus }, contentPadding = PaddingValues(top = if (compact) 8.dp else 12.dp, bottom = 40.dp),
        verticalArrangement = Arrangement.spacedBy(if (compact) 16.dp else 10.dp)) {
        item(key = "head") {
            Row(Modifier.padding(start = side, end = side), verticalAlignment = Alignment.CenterVertically) {
                me?.let { Avatar(it, 44.dp); Spacer(Modifier.width(12.dp)) }
                Column {
                    Text("Mi espacio", color = C.Hi, fontSize = if (compact) 26.sp else 22.sp, fontWeight = FontWeight.Bold)
                    me?.name?.takeIf { it.isNotBlank() }?.let { Text(it, color = C.Mid, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1) }
                }
            }
        }
        fun todayItem() {
            item(key = "today") {
                SpaceToday(
                    c, today, firstNew, side,
                    playModifier = Modifier.rememberFocus(mem, "today").focusRequester(firstFr),
                    onOpen = { open(it) },
                    canPick = canPick,
                    onPick = { picked = MySpace.pick(mine, started, shownPicks)?.also { shownPicks.add(it.key) } },
                    pickFocus = if (today == null && firstNew == null) Modifier.focusRequester(firstFr) else Modifier,
                )
            }
        }
        fun watchingItem() {
            if (watching.isNotEmpty() && tab != SpaceTab.CHANNELS && tab != SpaceTab.SPORTS) {
                // Lo que ya está en «Para seguir hoy» no se repite
                val list = watching.filter { it.key != today?.key }.filter { tab == SpaceTab.ALL || (tab == SpaceTab.MOVIES) == (it.kind == "movie") }
                if (list.isNotEmpty()) item(key = "cw") {
                    Column {
                        SectionTitle("Seguir viendo", Modifier.padding(start = side))
                        LazyRow(contentPadding = PaddingValues(horizontal = side, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            items(list, key = { it.key }) { p ->
                                val t = Tile.P(p)
                                val fk = "cw/${p.key}"
                                TileCard(t, true, Modifier.rememberFocus(mem, fk), c,
                                    onLongClick = { mem.removing(list.map { "cw/${it.key}" }, fk, tabFr) { Library.clearProgress(p.key) } },
                                    onClick = { openTile(t, nav, c) })
                            }
                        }
                    }
                }
            }
        }
        fun tabsItem() {
            item(key = "tabs") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LazyRow(contentPadding = PaddingValues(horizontal = side, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(SpaceTab.entries.toList(), key = { it.name }) { t ->
                            Pill(if (kids && t == SpaceTab.SPORTS) "Deportes" else t.label, t == tab, { tab = t; nav.state["space_tab"] = t },
                                Modifier.rememberFocus(mem, "tab/${t.name}").then(if (t == tab) Modifier.focusRequester(tabFr) else Modifier)
                                    .then(if (t == tab && today == null && firstNew == null && !canPick) Modifier.focusRequester(firstFr) else Modifier))
                        }
                        if (tab == SpaceTab.ALL || tab == SpaceTab.SERIES) item(key = "sort") { sortPill() }
                    }
                    if (tab == SpaceTab.MOVIES) {
                        LazyRow(contentPadding = PaddingValues(horizontal = side, vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(listOf(0 to "Cualquier duración", 89 to "Menos de 90 min", 120 to "Hasta 2 horas"), key = { it.first }) { (m, label) ->
                                Pill(label, maxMin == m, { maxMin = m; nav.state["space_min"] = m }, Modifier.rememberFocus(mem, "min/$m"))
                            }
                            item(key = "sort") { sortPill() }
                        }
                    }
                }
            }
        }
        // En la tele las pestañas van arriba y lo que ibas viendo, después de tus series: así tu colección se ve sin bajar
        if (compact) { todayItem(); watchingItem(); tabsItem() } else { tabsItem(); todayItem() }
        val showSeries = tab == SpaceTab.ALL || tab == SpaceTab.SERIES
        val showMovies = tab == SpaceTab.ALL || tab == SpaceTab.MOVIES
        if (showSeries) blockItems(this, "Series", layout.series)
        if (!compact && tab == SpaceTab.ALL) watchingItem()
        if (showMovies) blockItems(this, "Películas", layout.movies)
        if (!compact && tab != SpaceTab.ALL) watchingItem()
        if (tab == SpaceTab.MOVIES && maxMin > 0 && layout.unknownMinutes > 0) item(key = "unknown") {
            SpaceNote("${layout.unknownMinutes} sin duración conocida no se muestran con este filtro.", side)
        }
        if ((tab == SpaceTab.SERIES && layout.series.isEmpty()) || (tab == SpaceTab.MOVIES && layout.movies.isEmpty())) item(key = "none") {
            SpaceEmpty(
                if (tab == SpaceTab.MOVIES && maxMin > 0) "No tienes películas guardadas de esa duración." else "Todavía no tienes ${if (tab == SpaceTab.SERIES) "series" else "películas"} por ver aquí.",
                "Ir a ${tab.label}", side,
            ) { nav.go(if (tab == SpaceTab.SERIES) Route.Series() else Route.Movies()) }
        }
        if (showSeries && news.isNotEmpty()) item(key = "news") {
            Column {
                SectionTitle("Novedades en tus series", Modifier.padding(start = side))
                LazyRow(contentPadding = PaddingValues(horizontal = side, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(news, key = { it }) { id ->
                        val s = c.showById[id] ?: return@items
                        PosterCard(s.title, s.cover, { nav.go(Route.ShowDetail(s)) }, Modifier.rememberFocus(mem, "news/$id"), width = 100.dp, badge = "EP. NUEVO")
                    }
                }
            }
        }
        if (tab == SpaceTab.ALL || tab == SpaceTab.CHANNELS) {
            if (channels.isNotEmpty()) item(key = "ch") {
                Column {
                    SectionTitle("Mis canales", Modifier.padding(start = side))
                    LazyRow(contentPadding = PaddingValues(horizontal = side, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        items(channels, key = { it.id }) { ch ->
                            val fk = "ch/${ch.id}"
                            SpaceChannel(ch, c.liveCatName[ch.cat].orEmpty(), Modifier.rememberFocus(mem, fk),
                                onClick = { nav.playLive(channels, channels.indexOf(ch)) },
                                onLongClick = { mem.removing(channels.map { "ch/${it.id}" }, fk, tabFr) { Library.toggleFavChannel(ch.id) } })
                        }
                    }
                }
            } else if (tab == SpaceTab.CHANNELS) item(key = "noch") {
                SpaceEmpty("Marca canales como favoritos (mantén OK sobre un canal) y aquí verás qué están pasando.", "Ir a TV en vivo", side) { nav.go(Route.Live) }
            }
        }
        if (tab == SpaceTab.ALL || tab == SpaceTab.SPORTS) {
            if (teams.isNotEmpty() || nextFights.isNotEmpty()) item(key = "sport") {
                Column {
                    SectionTitle(if (kids) "Mis equipos" else "Mis equipos y peleas", Modifier.padding(start = side))
                    if (games.isEmpty() && nextFights.isEmpty()) SpaceNote(if (board.at == 0L && board.error == null) "Buscando los próximos partidos…" else board.error ?: "Tus equipos no tienen partidos en los próximos días.", side)
                    else LazyRow(contentPadding = PaddingValues(horizontal = side, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        items(games, key = { it.key }) { ev ->
                            ScoreCard(ev, Modifier.rememberFocus(mem, "game/${ev.key}"), width = 250.dp) { nav.go(Route.Game(ev)) }
                        }
                        items(nextFights, key = { "f/${it.id}" }) { f ->
                            WideCard(f.title, listOf(f.org, fightWhen(f.whenMs)).filter { it.isNotBlank() }.joinToString(" · "), art(f.image.orEmpty()),
                                { nav.go(Route.FightCard(f.id)) }, Modifier.rememberFocus(mem, "fight/${f.id}"), width = 220.dp,
                                onLongClick = { dropFight = f })
                        }
                    }
                }
            } else if (tab == SpaceTab.SPORTS) item(key = "nosport") {
                SpaceEmpty("Sigue a tus equipos en Deportes y aquí verás sus próximos partidos.", "Ir a Deportes", side) { nav.go(Route.Sports) }
            }
        }
        val old = layout.seen.filter { tab == SpaceTab.ALL || (tab == SpaceTab.SERIES && it.kind == "series") || (tab == SpaceTab.MOVIES && it.kind == "movie") }
        if (old.isNotEmpty()) item(key = "seen") {
            Column {
                SectionTitle("Ya vistas", Modifier.padding(start = side))
                posters("seen", old.take(40), old.take(40).map { "seen/${it.key}" }, "seen")
            }
        }
        if (saved.isNotEmpty()) item(key = "hint") { SpaceNote("Mantén OK sobre un título para quitarlo de Mi espacio.", side) }
    }

    picked?.let { p ->
        PickDialog(p, onOpen = { picked = null; open(p) },
            onOther = { picked = MySpace.pick(mine, started, shownPicks)?.also { shownPicks.add(it.key) } },
            onClose = { picked = null })
    }
    dropFight?.let { f ->
        ConfirmDialog(f.title, listOf(f.org, fightWhen(f.whenMs)).filter { it.isNotBlank() }.joinToString(" · "), "Quitar de Mi espacio",
            { SavedFights.remove(f.id); dropFight = null; uiScope.launch { delay(150); runCatching { tabFr.requestFocus() } } },
            { dropFight = null }, cancel = "Cerrar")
    }
    // En el celular no se pide el foco: deslizaría la pantalla sola
    if (!compact) RestoreFocus(mem, firstFr)
}

internal fun fightWhen(ms: Long): String =
    if (ms <= 0) "" else {
        // 23:59 = la fuente todavía no dice la hora
        val cal = java.util.Calendar.getInstance().apply { timeInMillis = ms }
        val noHour = cal.get(java.util.Calendar.HOUR_OF_DAY) == 23 && cal.get(java.util.Calendar.MINUTE) == 59
        java.text.SimpleDateFormat("EEE d MMM", java.util.Locale("es", "MX")).format(java.util.Date(ms)) + if (noHour) "" else " · " + TextUtil.hhmm(ms)
    }

/** «Para seguir hoy»: lo último que veías o, si no hay, el primero que no has empezado. */
@Composable
private fun SpaceToday(
    c: Catalog, watching: Progress?, fresh: SpaceItem?, side: androidx.compose.ui.unit.Dp,
    playModifier: Modifier, onOpen: (SpaceItem) -> Unit, canPick: Boolean, onPick: () -> Unit, pickFocus: Modifier,
) {
    val nav = LocalNav.current
    val compact = LocalCompact.current
    if (watching == null && fresh == null) {
        if (canPick) Box(Modifier.padding(start = side)) { ActionButton("Elige por mí", onPick, pickFocus, icon = Icons.Filled.Casino) }
        return
    }
    val title = watching?.title ?: fresh!!.title
    val sub = when {
        watching != null && watching.pos <= 0 -> "Siguiente: ${watching.subtitle}"
        watching != null -> listOf(watching.subtitle, TextUtil.left(watching.dur - watching.pos)).filter { it.isNotBlank() }.joinToString(" · ")
        else -> listOf(if (fresh!!.kind == "series") "Serie" else "Película", fresh.genre.takeIf { it != MySpace.OTHER }.orEmpty(), TextUtil.duration(fresh.minutes * 60)).filter { it.isNotBlank() }.joinToString(" · ")
    }
    val image = when {
        watching == null -> if (fresh!!.kind == "series") c.showById[fresh.id]?.backdrop?.ifBlank { null } ?: fresh.image else Repo.cachedVodInfo(fresh.id)?.backdrop?.ifBlank { null } ?: fresh.image
        watching.kind == "movie" -> Repo.cachedVodInfo(watching.id)?.backdrop?.ifBlank { null } ?: watching.image
        else -> c.showById[watching.seriesId]?.backdrop?.ifBlank { null } ?: watching.image
    }
    fun info() {
        if (watching == null) onOpen(fresh!!)
        else if (watching.kind == "movie") c.movieById[watching.id]?.let { nav.go(Route.MovieDetail(it)) } ?: openTile(Tile.P(watching), nav, c)
        else c.showById[watching.seriesId]?.let { nav.go(Route.ShowDetail(it)) } ?: openTile(Tile.P(watching), nav, c)
    }
    fun play() {
        if (watching != null) resumeProgress(watching, nav, c)
        else if (fresh!!.kind == "movie") c.movieById[fresh.id]?.let { v -> movieItem(v)?.let { nav.play(listOf(it), 0, 0L) } } ?: onOpen(fresh)
        else onOpen(fresh)
    }

    Box(Modifier.padding(horizontal = side).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(C.Panel)) {
        if (!compact) Box(Modifier.align(Alignment.CenterEnd).fillMaxWidth(0.55f).height(146.dp)) {
            Img(image, Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to C.Panel, 0.6f to Color.Transparent)))
        }
        Column(if (compact) Modifier.fillMaxWidth() else Modifier.fillMaxWidth(0.62f).height(146.dp)) {
            if (compact) Box(Modifier.fillMaxWidth().height(150.dp)) { Img(image, Modifier.fillMaxSize()) }
            Column(if (compact) Modifier.padding(16.dp) else Modifier.padding(horizontal = 16.dp, vertical = 9.dp), verticalArrangement = Arrangement.spacedBy(if (compact) 7.dp else 3.dp)) {
                Text("PARA SEGUIR HOY", color = C.Accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Text(title, color = C.Hi, fontSize = if (compact) 22.sp else 20.sp, fontWeight = FontWeight.Bold, maxLines = if (compact) 2 else 1, overflow = TextOverflow.Ellipsis)
                Text(sub, color = C.Mid, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (watching != null && watching.pos > 0) ProgressBar(watching.fraction, Modifier.fillMaxWidth(0.6f), 4.dp)
                Spacer(Modifier.height(if (compact) 2.dp else 5.dp))
                Wrap(gap = 10.dp) {
                    ActionButton(if (watching != null) "Continuar" else "Ver", { play() }, playModifier, icon = Icons.Filled.PlayArrow, primary = true)
                    ActionButton(if (compact) "Detalles" else "Información", { info() }, icon = Icons.Filled.Info)
                    if (canPick) ActionButton("Elige por mí", onPick, icon = Icons.Filled.Casino)
                }
            }
        }
    }
}

@Composable
private fun SpaceChannel(ch: Channel, cat: String, modifier: Modifier, onClick: () -> Unit, onLongClick: () -> Unit) {
    val epg = rememberEpg(ch)
    WideCard(ch.name, epg.nowPlaying()?.title?.let { "Ahora: $it" } ?: cat, ch.icon, onClick, modifier, width = 190.dp, fit = true, onLongClick = onLongClick)
}

@Composable
private fun SpaceNote(text: String, side: androidx.compose.ui.unit.Dp) {
    Text(text, color = C.Low, fontSize = 13.sp, modifier = Modifier.padding(horizontal = side))
}

@Composable
private fun SpaceEmpty(text: String, action: String, side: androidx.compose.ui.unit.Dp, onClick: () -> Unit) {
    Column(Modifier.padding(horizontal = side), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(text, color = C.Mid, fontSize = 14.sp)
        ActionButton(action, onClick)
    }
}

@Composable
private fun PickDialog(p: SpaceItem, onOpen: () -> Unit, onOther: () -> Unit, onClose: () -> Unit) {
    val fr = remember { FocusRequester() }
    Dialog(onDismissRequest = onClose) { PickCard(p, onOpen, onOther, onClose, Modifier.focusRequester(fr)) }
    LaunchedEffect(Unit) { delay(80); runCatching { fr.requestFocus() } }
}

/** La propuesta de «Elige por mí» (aparte del diálogo para poder dibujarla en las pruebas). */
@Composable
fun PickCard(p: SpaceItem, onOpen: () -> Unit, onOther: () -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        Modifier.cardWidth(460.dp).background(C.Panel, RoundedCornerShape(16.dp)).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("¿Qué tal esta?", color = C.Accent, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        Row {
            Box(Modifier.width(96.dp).height(144.dp).clip(RoundedCornerShape(8.dp)).background(C.Panel2)) { Img(p.image, Modifier.fillMaxSize()) }
            Spacer(Modifier.width(16.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(p.title, color = C.Hi, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 4, overflow = TextOverflow.Ellipsis)
                Text(
                    listOf(if (p.kind == "series") "Serie" else "Película", p.genre.takeIf { it != MySpace.OTHER }.orEmpty(), TextUtil.duration(p.minutes * 60), stars(p.rating))
                        .filter { it.isNotBlank() }.joinToString(" · "), color = C.Mid, fontSize = 14.sp,
                )
            }
        }
        Wrap(gap = 10.dp) {
            ActionButton("Verla", onOpen, modifier, icon = Icons.Filled.PlayArrow, primary = true)
            ActionButton("Otra", onOther, icon = Icons.Filled.Casino)
            ActionButton("Cerrar", onClose)
        }
    }
}
