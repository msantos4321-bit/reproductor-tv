package com.mauricio.cinecasa.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.filled.ScreenLockRotation
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.mauricio.cinecasa.data.Catalog
import com.mauricio.cinecasa.data.Channel
import com.mauricio.cinecasa.data.Library
import com.mauricio.cinecasa.data.Progress
import com.mauricio.cinecasa.data.Repo
import com.mauricio.cinecasa.data.Saved
import com.mauricio.cinecasa.data.Show
import com.mauricio.cinecasa.data.TextUtil
import com.mauricio.cinecasa.data.Vod
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Calendar

data class Hero(val key: String, val title: String, val meta: List<String>, val rating: Float, val plot: String, val image: String, val fallback: String = "")

sealed interface Tile {
    val key: String
    data class M(val v: Vod) : Tile { override val key = "m${v.id}" }
    data class S(val s: Show) : Tile { override val key = "s${s.id}" }
    data class P(val p: Progress) : Tile { override val key = "p${p.key}" }
    data class L(val s: Saved) : Tile { override val key = "l${s.kind}${s.id}" }
    data class Ch(val ch: Channel, val list: List<Channel>) : Tile { override val key = "c${ch.id}" }
}

data class HomeRow(val id: String, val title: String, val tiles: List<Tile>, val wide: Boolean = false, val top10: Boolean = false)

fun heroFor(t: Tile, c: Catalog): Hero = when (t) {
    is Tile.Ch -> Hero(t.key, t.ch.name, listOf("En vivo", c.liveCatName[t.ch.cat].orEmpty()), 0f, "Presiona OK para volver a este canal.", "")
    is Tile.M -> {
        val i = Repo.cachedVodInfo(t.v.id)
        Hero(t.key, t.v.title, listOf(yearStr(t.v.year), TextUtil.duration(i?.durationSecs ?: 0), i?.genre.orEmpty(), c.vodCatName[t.v.cat].orEmpty()),
            i?.rating?.takeIf { it > 0 } ?: t.v.rating, i?.plot.orEmpty(), i?.backdrop?.ifBlank { null } ?: t.v.icon, t.v.icon)
    }
    is Tile.S -> Hero(t.key, t.s.title, listOf(yearStr(t.s.year), t.s.genre, c.seriesCatName[t.s.cat].orEmpty()), t.s.rating, t.s.plot,
        t.s.backdrop.ifBlank { t.s.cover }, t.s.cover)
    is Tile.P -> {
        val bg = if (t.p.kind == "movie") Repo.cachedVodInfo(t.p.id)?.backdrop.orEmpty() else c.showById[t.p.seriesId]?.backdrop.orEmpty()
        Hero(t.key, t.p.title, listOf(t.p.subtitle, if (t.p.pos <= 0) "Siguiente episodio" else "Quedan ${TextUtil.duration(((t.p.dur - t.p.pos) / 1000).toInt())}"), 0f, "", bg.ifBlank { t.p.image }, t.p.image)
    }
    is Tile.L -> when (t.s.kind) {
        "movie" -> c.movieById[t.s.id]?.let { heroFor(Tile.M(it), c) }
        else -> c.showById[t.s.id]?.let { heroFor(Tile.S(it), c) }
    } ?: Hero(t.key, t.s.title, emptyList(), 0f, "", t.s.image)
}

fun yearStr(y: Int) = if (y > 0) y.toString() else ""

/** Abre lo que representa la tarjeta. */
fun openTile(t: Tile, nav: Nav, c: Catalog) {
    when (t) {
        is Tile.M -> nav.go(Route.MovieDetail(t.v))
        is Tile.S -> nav.go(Route.ShowDetail(t.s))
        is Tile.L -> (if (t.s.kind == "movie") c.movieById[t.s.id]?.let { Route.MovieDetail(it) } else c.showById[t.s.id]?.let { Route.ShowDetail(it) })
            ?.let { nav.go(it) } ?: titleGone(c, t.s.title, "Quitar de mi lista") { if (Library.inList(t.s.kind, t.s.id)) Library.toggleList(t.s.kind, t.s.id, t.s.title, t.s.image) }
        is Tile.P -> resumeProgress(t.p, nav, c)
        is Tile.Ch -> nav.playLive(t.list, t.list.indexOf(t.ch).coerceAtLeast(0))
    }
}

@Composable
fun HomeScreen() {
    val nav = LocalNav.current
    val c by Repo.catalog.collectAsState()
    val progress by Library.progress.collectAsState()
    val myList by Library.myList.collectAsState()
    val mem = remember { nav.memory("home") }
    val colState = remember { nav.state.getOrPut("home_col") { LazyListState() } as LazyListState }
    val firstFr = remember { FocusRequester() }

    val lf = com.mauricio.cinecasa.data.LangFilter.current
    val favCh by Library.favChannels.collectAsState()
    val recentCh by Library.recentChannels.collectAsState()
    val who by com.mauricio.cinecasa.data.Profiles.current.collectAsState()
    // Top 10 de la semana (solo si hay clave de TMDB): lo más visto que sí está en tu catálogo
    val savedTop = remember { nav.state["home_top"] as? HomeTop }
    val trending by androidx.compose.runtime.produceState(savedTop?.ids ?: Pair(emptyList<String>(), emptyList<String>()), c.movies.size) {
        if (!com.mauricio.cinecasa.data.Tmdb.enabled || (savedTop != null && System.currentTimeMillis() - savedTop.at < 6 * 3600_000L)) return@produceState
        val t = withContext(Dispatchers.IO) { com.mauricio.cinecasa.data.Tmdb.trending("movie") to com.mauricio.cinecasa.data.Tmdb.trending("tv") }
        if (t.first.isNotEmpty() || t.second.isNotEmpty()) { nav.state["home_top"] = HomeTop(System.currentTimeMillis(), t); value = t }
    }
    // Las filas del catálogo se arman fuera del hilo principal y se recuerdan: con miles de títulos, congelaban la tele
    // al entrar, al regresar y con cada cambio que llegaba de la nube
    val savedRows = remember { nav.state["home_rows"] as? HomeRows }
    var catalogRows by remember { mutableStateOf(savedRows?.takeIf { it.c === c && it.lang == lf.id }) }
    LaunchedEffect(c, lf, trending) {
        if (catalogRows?.let { it.c === c && it.lang == lf.id && it.top == trending } == true) return@LaunchedEffect
        val r = withContext(Dispatchers.Default) { c.warm(); HomeRows(c, lf.id, trending, buildCatalogRows(c, trending)) }
        nav.state["home_rows"] = r
        catalogRows = r
    }
    // Lo de cada persona es poco: se calcula aparte y va primero
    val mine = remember(c, progress, myList, favCh, recentCh, who) { buildMyRows(c) }
    val rows = remember(mine, catalogRows) { mine + catalogRows?.rows.orEmpty() }
    var hero by remember { mutableStateOf<Hero?>(null) }
    var focusedTile by remember { mutableStateOf<Tile?>(null) }

    // Al detenerse en una película, se pide su ficha para mostrar sinopsis y fondo
    LaunchedEffect(focusedTile) {
        val t = focusedTile ?: return@LaunchedEffect
        hero = heroFor(t, c)
        delay(450)
        val id = when (t) {
            is Tile.M -> t.v.id
            is Tile.P -> if (t.p.kind == "movie") t.p.id else 0
            is Tile.L -> if (t.s.kind == "movie") t.s.id else 0
            else -> 0
        }
        if (id > 0 && Repo.cachedVodInfo(id) == null) {
            Repo.vodInfo(id)
            if (focusedTile == t) hero = heroFor(t, c)
        }
    }

    val compact = LocalCompact.current
    val side = if (compact) 16.dp else 28.dp
    Box(Modifier.fillMaxSize()) {
        // Fondo del destacado
        if (!compact) AnimatedContent(hero, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "bg",
            modifier = Modifier.fillMaxWidth(0.72f).fillMaxHeight(0.62f).align(Alignment.TopEnd)) { hh ->
            Box(Modifier.fillMaxSize()) {
                Img(hh?.image, Modifier.fillMaxSize(), fallback = hh?.fallback)
                Scrim()
            }
        }
        Column(Modifier.fillMaxSize()) {
            // Texto del destacado
            if (!compact) Column(Modifier.fillMaxWidth(0.55f).height(196.dp).padding(start = 28.dp, top = 30.dp)) {
                val h = hero
                if (h != null) {
                    Text(h.title, color = C.Hi, fontSize = 30.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(8.dp))
                    MetaLine(h.meta, rating = h.rating)
                    Spacer(Modifier.height(10.dp))
                    Text(h.plot, color = C.Mid, fontSize = 14.sp, maxLines = 4, overflow = TextOverflow.Ellipsis, lineHeight = 20.sp)
                }
            }
            LazyColumn(
                state = colState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 40.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                if (compact) item(key = "phone_header") { PhoneHomeHeader(rows, c) }
                rows.forEachIndexed { ri, row ->
                    item(key = row.id) {
                        val rowState = remember { nav.state.getOrPut("home_row_${row.id}") { LazyListState() } as LazyListState }
                        Column {
                            SectionTitle(row.title, Modifier.padding(start = side))
                            LazyRow(
                                state = rowState,
                                contentPadding = PaddingValues(horizontal = side, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                items(row.tiles, key = { it.key }) { t ->
                                    val fk = "${row.id}/${t.key}"
                                    val m = Modifier
                                        .rememberFocus(mem, fk)
                                        .then(if (ri == 0 && t === row.tiles.first()) Modifier.focusRequester(firstFr) else Modifier)
                                    if (row.top10) Row(verticalAlignment = Alignment.Bottom) {
                                        // Número grande al estilo de los «Top 10»
                                        Text("${row.tiles.indexOf(t) + 1}", color = C.Line, fontSize = 92.sp, fontWeight = FontWeight.Black,
                                            modifier = Modifier.padding(end = 2.dp), lineHeight = 92.sp)
                                        TileCard(t, false, m, c, onFocused = { focusedTile = t }) { openTile(t, nav, c) }
                                    } else TileCard(t, row.wide, m, c, onFocused = { focusedTile = t },
                                        onLongClick = if (t is Tile.P) ({
                                            mem.removing(row.tiles.map { "${row.id}/${it.key}" }, fk, firstFr) { Library.clearProgress(t.p.key) }
                                        }) else null) { openTile(t, nav, c) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    if (rows.isEmpty()) {
        if (catalogRows == null) CenterMessage("Preparando tu inicio…", loading = true)
        else if (!compact) CenterMessage("No hay títulos para este perfil")
    }
    RestoreFocus(mem, firstFr, ready = rows.isNotEmpty())
}

@Composable
fun TileCard(t: Tile, wide: Boolean, modifier: Modifier, c: Catalog, onFocused: () -> Unit = {}, onLongClick: (() -> Unit)? = null, onClick: () -> Unit) {
    when (t) {
        is Tile.Ch -> WideCard(t.ch.name, c.liveCatName[t.ch.cat].orEmpty(), t.ch.icon, onClick, modifier, width = 170.dp, fit = true, onFocused = onFocused)
        is Tile.P -> {
            val img = if (t.p.kind == "movie") Repo.cachedVodInfo(t.p.id)?.backdrop?.ifBlank { null } ?: t.p.image
            else c.showById[t.p.seriesId]?.backdrop?.ifBlank { null } ?: t.p.image
            WideCard(t.p.title, if (t.p.pos <= 0) "Siguiente: ${t.p.subtitle}" else t.p.subtitle, img, onClick, modifier, progress = t.p.fraction, onFocused = onFocused, onLongClick = onLongClick)
        }
        is Tile.M -> PosterCard(t.v.title, t.v.icon, onClick, modifier, onFocused = onFocused,
            badge = listOfNotNull(if (isRecent(t.v.added)) "NUEVO" else null, c.movieLangs(t.v).ifBlank { null }).joinToString(" · ").ifBlank { null },
            progress = Library.progressOf("movie:${t.v.id}")?.fraction, onLongClick = onLongClick)
        is Tile.S -> PosterCard(t.s.title, t.s.cover, onClick, modifier, onFocused = onFocused, onLongClick = onLongClick,
            badge = listOfNotNull(if (isRecent(t.s.lastMod)) "EP. NUEVO" else null, c.showLangs(t.s).ifBlank { null }).joinToString(" · ").ifBlank { null })
        is Tile.L -> PosterCard(t.s.title, t.s.image, onClick, modifier, onFocused = onFocused)
    }
}

/** Agregado en los últimos 7 días (el proveedor manda segundos o milisegundos). */
fun isRecent(t: Long): Boolean {
    if (t <= 0) return false
    val ms = if (t < 10_000_000_000L) t * 1000 else t
    return System.currentTimeMillis() - ms in 0..7L * 86400_000
}

private class HomeTop(val at: Long, val ids: Pair<List<String>, List<String>>)
private class HomeRows(val c: Catalog, val lang: String, val top: Pair<List<String>, List<String>>, val rows: List<HomeRow>)

/** Lo de cada persona: lo que va viendo, su lista y sus canales. */
private fun buildMyRows(c: Catalog): List<HomeRow> {
    val rows = ArrayList<HomeRow>()
    val who = com.mauricio.cinecasa.data.Profiles.current.value?.name?.takeIf { it.isNotBlank() && it != "Invitado" }
    val cw = Library.continueWatching()
    if (cw.isNotEmpty()) rows += HomeRow("cw", if (who != null) "Continuar viendo, $who" else "Continuar viendo", cw.map { Tile.P(it) }, wide = true)
    val ml = Library.myList.value
    if (ml.isNotEmpty()) rows += HomeRow("ml", if (who != null) "La lista de $who" else "Mi lista", ml.map { Tile.L(it) })
    val favCh = Library.favChannels.value.mapNotNull { c.channelById[it] }.filter { c.visibleCat(it.cat) }
    if (favCh.isNotEmpty()) rows += HomeRow("fch", "Tus canales favoritos", favCh.map { Tile.Ch(it, favCh) }, wide = true)
    val recentCh = Library.recentChannels.value.mapNotNull { c.channelById[it] }.filter { c.visibleCat(it.cat) && it !in favCh }.take(15)
    if (recentCh.isNotEmpty()) rows += HomeRow("rch", "Canales que viste", recentCh.map { Tile.Ch(it, recentCh) }, wide = true)
    return rows
}

/** Filas que salen del catálogo (pesado: se llama fuera del hilo principal). */
private fun buildCatalogRows(c: Catalog, trending: Pair<List<String>, List<String>>): List<HomeRow> {
    val rows = ArrayList<HomeRow>()
    val movies = c.visMovies
    val shows = c.visShows
    val year = Calendar.getInstance().get(Calendar.YEAR)
    fun List<Vod>.uniq() = c.dedupeMovies(this)
    fun List<Show>.uniqS() = c.dedupeShows(this)
    run {
        val tm = trending.first.mapNotNull { id -> c.movieByTmdb[id]?.firstOrNull() }.map { Tile.M(it) as Tile }
        val ts = trending.second.mapNotNull { id -> c.showByTmdb[id]?.firstOrNull() }.map { Tile.S(it) as Tile }
        // Intercala películas y series y deja las 10 primeras
        val mix = ArrayList<Tile>()
        for (i in 0 until maxOf(tm.size, ts.size)) { tm.getOrNull(i)?.let { mix += it }; ts.getOrNull(i)?.let { mix += it } }
        if (mix.size >= 5) rows += HomeRow("top10", "Top 10 de la semana", mix.distinctBy { it.key }.take(10), top10 = true)
    }
    if (movies.isNotEmpty()) {
        rows += HomeRow("newm", "Películas agregadas recientemente", movies.sortedByDescending { it.added }.uniq().take(40).map { Tile.M(it) })
        val estrenos = movies.filter { it.year >= year - 1 }.sortedWith(compareByDescending<Vod> { it.year }.thenByDescending { it.added }).uniq().take(40)
        if (estrenos.size >= 6) rows += HomeRow("est", "Estrenos ${year - 1}–$year", estrenos.map { Tile.M(it) })
    }
    if (shows.isNotEmpty()) {
        rows += HomeRow("news", "Series con episodios nuevos", shows.sortedByDescending { it.lastMod }.uniqS().take(40).map { Tile.S(it) })
    }
    if (movies.isNotEmpty()) {
        val top = movies.filter { r -> val x = if (r.rating > 10) r.rating / 10 else r.rating; x >= 7.5f && x < 9.8f }
            .sortedByDescending { it.added }.uniq().take(40)
        if (top.size >= 6) rows += HomeRow("top", "Muy bien calificadas", top.map { Tile.M(it) })
    }
    val showsTop = shows.filter { val x = if (it.rating > 10) it.rating / 10 else it.rating; x >= 7.8f && x < 9.8f }.sortedByDescending { it.lastMod }.uniqS().take(40)
    if (showsTop.size >= 6) rows += HomeRow("tops", "Series muy bien calificadas", showsTop.map { Tile.S(it) })

    // Filas por categoría (las más grandes primero, alternando películas y series)
    val byCatM = movies.groupBy { it.cat }
    val byCatS = shows.groupBy { it.cat }
    val mc = c.visVodCats.filter { (byCatM[it.id]?.size ?: 0) >= 8 }.take(8)
    val sc = c.visSeriesCats.filter { (byCatS[it.id]?.size ?: 0) >= 8 }.take(5)
    val n = maxOf(mc.size, sc.size)
    for (i in 0 until n) {
        mc.getOrNull(i)?.let { cat ->
            rows += HomeRow("cm${cat.id}", cat.name, byCatM[cat.id].orEmpty().sortedByDescending { it.added }.uniq().take(30).map { Tile.M(it) })
        }
        sc.getOrNull(i)?.let { cat ->
            rows += HomeRow("cs${cat.id}", "Series · ${cat.name}", byCatS[cat.id].orEmpty().sortedByDescending { it.lastMod }.uniqS().take(30).map { Tile.S(it) })
        }
    }
    return rows.filter { it.tiles.isNotEmpty() }
}



/** Celular: encabezado tipo iPhone (título grande, accesos rápidos y un destacado grande). */
@Composable
private fun PhoneHomeHeader(rows: List<HomeRow>, c: Catalog) {
    val nav = LocalNav.current
    val featured = remember(rows) { rows.firstOrNull { it.id == "est" || it.id == "newm" }?.tiles?.firstOrNull() ?: rows.firstOrNull { !it.wide }?.tiles?.firstOrNull() }
    var hero by remember(featured) { mutableStateOf(featured?.let { heroFor(it, c) }) }
    LaunchedEffect(featured) {
        val t = featured as? Tile.M ?: return@LaunchedEffect
        if (Repo.cachedVodInfo(t.v.id) == null) { Repo.vodInfo(t.v.id); hero = heroFor(t, c) }
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        PhoneTopBar("CineCasa")
        androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item { Pill("Películas", false, { nav.go(Route.Movies()) }) }
            item { Pill("Series", false, { nav.go(Route.Series()) }) }
            item { Pill("Mi lista", false, { nav.go(Route.MyList) }) }
            item { Pill("En vivo", false, { nav.go(Route.Live) }) }
        }
        val h = hero
        if (featured != null && h != null) {
            Box(
                Modifier.fillMaxWidth().height(run {
                    // En el celular acostado el destacado no debe tapar toda la pantalla
                    val cfg = androidx.compose.ui.platform.LocalConfiguration.current
                    minOf((cfg.screenWidthDp - 32) / 1.6f, cfg.screenHeightDp * 0.5f).dp
                }).clip(RoundedCornerShape(16.dp)).background(C.Panel2)
                    .clickable { openTile(featured, nav, c) },
            ) {
                Img(h.image, Modifier.fillMaxSize(), fallback = h.fallback)
                Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Brush.verticalGradient(0.45f to androidx.compose.ui.graphics.Color.Transparent, 1f to androidx.compose.ui.graphics.Color(0xE6000000))))
                Column(Modifier.align(Alignment.BottomStart).padding(16.dp)) {
                    Text(h.title, color = androidx.compose.ui.graphics.Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(h.meta.filter { it.isNotBlank() }.distinct().take(3).joinToString(" · "), color = androidx.compose.ui.graphics.Color(0xFFD1D1D6), fontSize = 13.sp, maxLines = 1)
                }
            }
        }
    }
}

/** Título grande a la izquierda; perfil y candado de rotación a la derecha (como en iPhone). */
@Composable
fun PhoneTopBar(title: String) {
    val me by com.mauricio.cinecasa.data.Profiles.current.collectAsState()
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = C.Hi, fontSize = 30.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        androidx.tv.material3.Icon(
            if (DeviceUi.rotationLocked) androidx.compose.material.icons.Icons.Filled.ScreenLockRotation else androidx.compose.material.icons.Icons.Filled.ScreenRotation,
            "Candado de rotación", tint = if (DeviceUi.rotationLocked) C.Accent else C.Low,
            modifier = Modifier.size(36.dp).clip(RoundedCornerShape(18.dp)).clickable { DeviceUi.toggleRotationLock() }.padding(7.dp),
        )
        Spacer(Modifier.width(8.dp))
        me?.let { p -> Box(Modifier.clip(RoundedCornerShape(50)).clickable { com.mauricio.cinecasa.data.Profiles.signOut() }) { Avatar(p, 34.dp) } }
    }
}
