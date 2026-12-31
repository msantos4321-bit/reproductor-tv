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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.LocalContentColor

import androidx.tv.material3.Text
import com.mauricio.cinecasa.data.LangFilter
import com.mauricio.cinecasa.data.Library
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Translate
import com.mauricio.cinecasa.data.Repo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private const val ALL = "__all"

@Composable
fun BrowseScreen(isSeries: Boolean, initialCat: String?) {
    val nav = LocalNav.current
    val c by Repo.catalog.collectAsState()
    val prog by Library.progress.collectAsState()
    val kind = if (isSeries) "series" else "movies"
    val mem = remember { nav.memory("browse_$kind") }
    var cat by remember { mutableStateOf(initialCat ?: (nav.state["cat_$kind"] as? String) ?: ALL) }
    var pendingCat by remember { mutableStateOf(cat) }
    var sort by remember { mutableStateOf((nav.state["sort_$kind"] as? String) ?: "new") }
    val catState = remember { nav.state.getOrPut("cats_$kind") { LazyListState() } as LazyListState }
    val firstFr = remember { FocusRequester() }

    LaunchedEffect(pendingCat) {
        if (pendingCat != cat) {
            delay(280)
            cat = pendingCat
            nav.state["cat_$kind"] = cat
        }
    }

    val cats = if (isSeries) c.visSeriesCats else c.visVodCats
    val lf = LangFilter.current
    // Contar, ordenar y quitar repetidos va fuera del hilo principal; mientras, se queda la rejilla anterior
    var shown by remember {
        mutableStateOf((nav.state["browse_$kind"] as? BrowseList)?.takeIf { it.c === c && it.lang == lf.id && it.cat == cat && it.sort == sort })
    }
    LaunchedEffect(c, cat, sort, lf) {
        val old = shown
        if (old != null && old.c === c && old.lang == lf.id && old.cat == cat && old.sort == sort) return@LaunchedEffect
        val r = withContext(Dispatchers.Default) {
            c.warm()
            val n = if (old?.c === c) old.counts else if (isSeries) c.showsByCat.mapValues { it.value.size } else c.moviesByCat.mapValues { it.value.size }
            BrowseList(c, lf.id, cat, sort, browseTiles(c, cat, sort, isSeries), n)
        }
        nav.state["browse_$kind"] = r
        shown = r
    }
    val tiles = shown?.tiles.orEmpty()
    val counts = shown?.counts.orEmpty()
    // La posición y el título corresponden a lo que ya se ve, no a lo que viene en camino
    val shownCat = shown?.cat ?: cat
    val shownSort = shown?.sort ?: sort
    val gridState = remember(shownCat, shownSort) {
        nav.state.getOrPut("grid_${kind}_${shownCat}_$shownSort") { LazyGridState() } as LazyGridState
    }
    // OK sobre una categoría entra a la rejilla; si todavía se está armando, entra en cuanto esté
    var enterGrid by remember { mutableStateOf(false) }
    LaunchedEffect(shown, enterGrid) {
        if (enterGrid && shown?.cat == cat && shown?.sort == sort) { delay(50); enterGrid = false; runCatching { firstFr.requestFocus() } }
    }
    val catName = if (shownCat == ALL) (if (isSeries) "Todas las series" else "Todas las películas")
    else (if (isSeries) c.seriesCatName[shownCat] else c.vodCatName[shownCat]).orEmpty()

    if (LocalCompact.current) {
        // Celular: título grande, categorías y orden en carriles que se deslizan, rejilla de 3 columnas
        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Adaptive(104.dp),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    PhoneTopBar(if (isSeries) "Series" else "Películas")
                    androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item { Pill("Todas", cat == ALL, { cat = ALL; pendingCat = ALL; nav.state["cat_$kind"] = ALL }) }
                        items(cats.filter { (counts[it.id] ?: 0) > 0 }, key = { it.id }) { k ->
                            Pill(k.name, cat == k.id, { cat = k.id; pendingCat = k.id; nav.state["cat_$kind"] = k.id },
                                leading = platformLogo(k.name)?.let { u -> { PlatformIcon(u, 18.dp) } })
                        }
                    }
                    androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item { Pill(lf.label, lf.id != "all", { LangFilter.next() }, icon = Icons.Filled.Translate) }
                        for ((k, label) in listOf("new" to "Recientes", "year" to "Año", "rating" to "Calificación", "az" to "A–Z")) {
                            item { Pill(label, sort == k, { sort = k; nav.state["sort_$kind"] = k }) }
                        }
                    }
                    Text(if (shown == null) "Preparando la lista…" else "$catName · ${"%,d".format(tiles.size)} títulos", color = C.Low, fontSize = 12.sp)
                }
            }
            items(tiles, key = { it.key }) { t ->
                when (t) {
                    is Tile.M -> PosterCard(t.v.title, t.v.icon, { nav.go(Route.MovieDetail(t.v)) }, Modifier, width = 110.dp,
                        progress = prog["movie:${t.v.id}"]?.fraction, badge = c.movieLangs(t.v).ifBlank { null })
                    is Tile.S -> PosterCard(t.s.title, t.s.cover, { nav.go(Route.ShowDetail(t.s)) }, Modifier, width = 110.dp,
                        badge = c.showLangs(t.s).ifBlank { null })
                    else -> {}
                }
            }
        }
        return
    }

    Row(Modifier.fillMaxSize()) {
        // Categorías
        LazyColumn(
            state = catState,
            modifier = Modifier.width(210.dp).fillMaxHeight().background(C.Panel.copy(alpha = 0.75f)),
            contentPadding = PaddingValues(start = 14.dp, end = 10.dp, top = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            item {
                Text(if (isSeries) "Series" else "Películas", color = C.Hi, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 10.dp, bottom = 10.dp))
            }
            item(key = ALL) {
                CatItem(if (isSeries) "Todas" else "Todas", if (isSeries) c.visShows.size else c.visMovies.size, cat == ALL,
                    Modifier.rememberFocus(mem, "cat:$ALL")) { pendingCat = ALL; cat = ALL; nav.state["cat_$kind"] = ALL; enterGrid = true }
            }
            items(cats, key = { it.id }) { k ->
                val n = counts[k.id] ?: 0
                if (n > 0) CatItem(k.name, n, cat == k.id, Modifier.rememberFocus(mem, "cat:${k.id}").onFocusChanged { if (it.isFocused) { pendingCat = k.id; enterGrid = false } }) {
                    pendingCat = k.id; cat = k.id; nav.state["cat_$kind"] = k.id; enterGrid = true
                }
            }
        }
        // Rejilla
        Column(Modifier.fillMaxSize().padding(top = 22.dp)) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(end = 70.dp)) { // a la derecha va el reloj
                    Text(catName, color = C.Hi, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    Text("${"%,d".format(tiles.size)} ${if (tiles.size == 1) "título" else "títulos"}", color = C.Low, fontSize = 13.sp, maxLines = 1, modifier = Modifier.padding(start = 12.dp))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                    Pill(lf.label, lf.id != "all", { LangFilter.next() }, icon = Icons.Filled.Translate)
                    for ((k, label) in listOf("new" to "Recientes", "year" to "Año", "rating" to "Calificación", "az" to "A–Z")) {
                        Pill(label, sort == k, { sort = k; nav.state["sort_$kind"] = k })
                    }
                }
            }
            Spacer(Modifier.padding(top = 4.dp))
            if (shown == null) {
                CenterMessage("Preparando la lista…", loading = true)
            } else if (tiles.isEmpty()) {
                CenterMessage("Sin títulos en esta categoría")
            } else {
                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Adaptive(104.dp),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 14.dp, bottom = 40.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    items(tiles, key = { it.key }) { t ->
                        val m = Modifier.rememberFocus(mem, "g:${t.key}").then(if (t === tiles.first()) Modifier.focusRequester(firstFr) else Modifier)
                        when (t) {
                            is Tile.M -> PosterCard(t.v.title, t.v.icon, { nav.go(Route.MovieDetail(t.v)) }, m, width = 104.dp,
                                progress = prog["movie:${t.v.id}"]?.fraction, badge = if (shownSort == "year" && t.v.year > 0) t.v.year.toString() else c.movieLangs(t.v).ifBlank { null })
                            is Tile.S -> PosterCard(t.s.title, t.s.cover, { nav.go(Route.ShowDetail(t.s)) }, m, width = 104.dp,
                                badge = if (shownSort == "year" && t.s.year > 0) t.s.year.toString() else c.showLangs(t.s).ifBlank { null })
                            else -> {}
                        }
                    }
                }
            }
        }
    }
    RestoreFocus(mem, firstFr, ready = shown != null)
}

private class BrowseList(val c: com.mauricio.cinecasa.data.Catalog, val lang: String, val cat: String, val sort: String, val tiles: List<Tile>, val counts: Map<String, Int>)

/** Títulos de una categoría, en orden y sin repetidos (pesado: fuera del hilo principal). */
private fun browseTiles(c: com.mauricio.cinecasa.data.Catalog, cat: String, sort: String, isSeries: Boolean): List<Tile> =
    if (isSeries) {
        val l = if (cat == ALL) c.visShows else c.showsByCat[cat].orEmpty()
        when (sort) {
            "az" -> l.sortedBy { it.title.lowercase() }
            "rating" -> l.sortedByDescending { if (it.rating > 10) it.rating / 10 else it.rating }
            "year" -> l.sortedWith(compareByDescending<com.mauricio.cinecasa.data.Show> { it.year }.thenByDescending { it.lastMod })
            else -> l.sortedByDescending { it.lastMod }
        }.let { c.dedupeShows(it) }.map { Tile.S(it) }
    } else {
        val l = if (cat == ALL) c.visMovies else c.moviesByCat[cat].orEmpty()
        when (sort) {
            "az" -> l.sortedBy { it.title.lowercase() }
            "rating" -> l.sortedByDescending { if (it.rating > 10) it.rating / 10 else it.rating }
            "year" -> l.sortedWith(compareByDescending<com.mauricio.cinecasa.data.Vod> { it.year }.thenByDescending { it.added })
            else -> l.sortedByDescending { it.added }
        }.let { c.dedupeMovies(it) }.map { Tile.M(it) }
    }

@Composable
private fun CatItem(name: String, count: Int, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = ClickableSurfaceDefaults.shape(shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) C.AccentSoft else Color.Transparent,
            contentColor = if (selected) C.Accent else C.Mid,
            focusedContainerColor = C.Accent,
            focusedContentColor = C.OnAccent,
        ),
    ) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            platformLogo(name)?.let { PlatformIcon(it, 22.dp); Spacer(Modifier.width(9.dp)) }
            Text(name, Modifier.weight(1f), fontSize = 13.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(count.toString(), fontSize = 12.sp, color = LocalContentColor.current)
        }
    }
}
