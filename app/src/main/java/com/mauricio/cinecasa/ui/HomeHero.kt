package com.mauricio.cinecasa.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.mauricio.cinecasa.data.Catalog
import com.mauricio.cinecasa.data.Library
import com.mauricio.cinecasa.data.Repo
import com.mauricio.cinecasa.data.Show
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** «Ver ahora»: reproduce de una vez lo que muestra la portada. */
fun playTile(t: Tile, nav: Nav, c: Catalog) {
    when (t) {
        is Tile.M -> movieItem(t.v)?.let { nav.play(listOf(it), 0, Library.progressOf("movie:${t.v.id}")?.pos ?: 0L) }
        is Tile.S -> Library.latestForSeries(t.s.id)?.let { resumeProgress(it, nav, c) } ?: startShow(t.s, nav)
        is Tile.P -> resumeProgress(t.p, nav, c)
        is Tile.L -> (if (t.s.kind == "movie") c.movieById[t.s.id]?.let { Tile.M(it) } else c.showById[t.s.id]?.let { Tile.S(it) })
            ?.let { playTile(it, nav, c) } ?: openTile(t, nav, c)
        is Tile.Ch -> openTile(t, nav, c)
    }
}

/** Empieza una serie sin avance guardado: el episodio que sigue al último visto o el primero. */
private fun startShow(show: Show, nav: Nav) {
    if (opening.value) return
    opening.value = true
    val from = nav.top()
    uiScope.launch {
        try {
            val ask = uiScope.async { Repo.seriesInfo(show.id) }
            val info = withTimeoutOrNull(20_000) { ask.await() }
            if (nav.top() != from) return@launch
            val all = info?.allEpisodes.orEmpty()
            if (info == null || all.isEmpty()) openNotice.value = OpenNotice("No se pudo abrir", "Revisa tu internet e intenta otra vez.", "Reintentar") { startShow(show, nav) }
            else {
                val last = all.indexOfLast { it.id in Library.watched.value }
                val next = if (last >= 0 && last < all.lastIndex) all[last + 1] else all.first()
                playShow(show, info, next.id, 0L, nav)
            }
        } finally { opening.value = false }
    }
}

private fun playLabel(t: Tile): String = when {
    t is Tile.P -> "Continuar"
    t is Tile.M && Library.progressOf("movie:${t.v.id}") != null -> "Continuar"
    t is Tile.S && Library.latestForSeries(t.s.id) != null -> "Continuar"
    else -> "Ver ahora"
}

/** «Más información»: la ficha (un canal no tiene). */
private fun infoRoute(t: Tile, c: Catalog): Route? = when (t) {
    is Tile.M -> Route.MovieDetail(t.v)
    is Tile.S -> Route.ShowDetail(t.s)
    is Tile.P -> if (t.p.kind == "movie") c.movieById[t.p.id]?.let { Route.MovieDetail(it) } else c.showById[t.p.seriesId]?.let { Route.ShowDetail(it) }
    is Tile.L -> if (t.s.kind == "movie") c.movieById[t.s.id]?.let { Route.MovieDetail(it) } else c.showById[t.s.id]?.let { Route.ShowDetail(it) }
    is Tile.Ch -> null
}

@Composable
private fun HeroButtons(t: Tile, c: Catalog) {
    val nav = LocalNav.current
    val compact = LocalCompact.current
    Wrap(gap = 10.dp) {
        ActionButton(playLabel(t), { playTile(t, nav, c) }, icon = Icons.Filled.PlayArrow, primary = true)
        infoRoute(t, c)?.let { r -> ActionButton(if (compact) "Detalles" else "Más información", { nav.go(r) }, icon = Icons.Filled.Info) }
    }
}

/** Tele: imagen a la derecha a todo lo alto, con degradados hacia el texto y hacia las filas. */
@Composable
fun TvHeroBackground(hero: Hero?, modifier: Modifier = Modifier) {
    AnimatedContent(hero, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "bg", modifier = modifier) { h ->
        Box(Modifier.fillMaxSize()) {
            if (h != null) {
                // Un canal no tiene foto: se enseña su logo, sin estirarlo
                if (h.image.isBlank()) Box(Modifier.align(Alignment.TopEnd).fillMaxWidth(0.45f).fillMaxHeight(0.42f).padding(36.dp)) {
                    Img(h.fallback, Modifier.fillMaxSize(), ContentScale.Fit)
                } else Img(h.image, Modifier.fillMaxSize(), fallback = h.fallback)
            }
            Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to C.Bg, 0.35f to C.Bg.copy(alpha = 0.85f), 0.75f to Color.Transparent)))
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.3f to Color.Transparent, 0.62f to C.Bg.copy(alpha = 0.85f), 0.9f to C.Bg)))
        }
    }
}

/** Tele: título grande, datos, reseña de 3 renglones y dos botones. */
@Composable
fun TvHero(tile: Tile?, hero: Hero?, c: Catalog) {
    Column(Modifier.fillMaxWidth(0.58f).height(252.dp).padding(start = 28.dp, top = 22.dp)) {
        if (tile == null || hero == null) return@Column
        val long = hero.title.length > 26
        Text(hero.title, color = C.Hi, fontSize = if (long) 24.sp else 34.sp, lineHeight = if (long) 29.sp else 40.sp,
            fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(6.dp))
        MetaLine(hero.meta.filter { it.isNotBlank() }.take(3), rating = hero.rating)
        Spacer(Modifier.height(8.dp))
        Box(Modifier.height(60.dp)) {
            Text(rememberSpanish(hero.plot).ifBlank { if (tile is Tile.P) "Sigue justo donde te quedaste." else "Sin reseña por ahora." }, color = C.Mid, fontSize = 14.sp, maxLines = 3, overflow = TextOverflow.Ellipsis, lineHeight = 20.sp)
        }
        Spacer(Modifier.height(10.dp))
        HeroButtons(tile, c)
    }
}

/** Celular: la misma portada en vertical (imagen con título y, abajo, reseña y botones). */
@Composable
fun PhoneHero(tile: Tile, hero: Hero, c: Catalog) {
    val nav = LocalNav.current
    val cfg = LocalConfiguration.current
    // En el celular acostado no debe tapar toda la pantalla
    val h = minOf((cfg.screenWidthDp - 32) / 1.7f, cfg.screenHeightDp * 0.45f).dp
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(C.Panel)) {
        Box(Modifier.fillMaxWidth().height(h).background(Color(0xFF2C2C2E)).clickable { openTile(tile, nav, c) }) {
            if (hero.image.isBlank()) Img(hero.fallback, Modifier.fillMaxSize().padding(24.dp), ContentScale.Fit)
            else Img(hero.image, Modifier.fillMaxSize(), fallback = hero.fallback)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.4f to Color.Transparent, 1f to Color(0xE6000000))))
            Column(Modifier.align(Alignment.BottomStart).padding(14.dp)) {
                Text(hero.title, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(hero.meta.filter { it.isNotBlank() }.distinct().take(3).joinToString(" · "), color = Color(0xFFD1D1D6), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (hero.plot.isNotBlank()) Text(rememberSpanish(hero.plot), color = C.Mid, fontSize = 13.sp, maxLines = 3, overflow = TextOverflow.Ellipsis, lineHeight = 19.sp)
            HeroButtons(tile, c)
        }
    }
}
