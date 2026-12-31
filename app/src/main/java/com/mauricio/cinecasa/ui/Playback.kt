package com.mauricio.cinecasa.ui

import androidx.compose.runtime.mutableStateOf
import com.mauricio.cinecasa.data.Catalog
import com.mauricio.cinecasa.data.Episode
import com.mauricio.cinecasa.data.Library
import com.mauricio.cinecasa.data.PlayItem
import com.mauricio.cinecasa.data.Progress
import com.mauricio.cinecasa.data.Repo
import com.mauricio.cinecasa.data.SeriesInfo
import com.mauricio.cinecasa.data.Show
import com.mauricio.cinecasa.data.Vod
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

private val sxe = Regex("(?i)^.*?\\bS\\d{1,2}\\s*E\\d{1,3}\\b\\s*[-:|]?\\s*")

/** "Breaking Bad - S01E03 - Título" -> "Título" */
fun episodeName(e: Episode, showTitle: String): String {
    var t = e.title.replace(sxe, "").trim()
    if (t.startsWith(showTitle, ignoreCase = true)) t = t.substring(showTitle.length).trim(' ', '-', ':', '|')
    return if (t.isBlank() || t.equals(showTitle, true)) "Episodio ${e.num}" else t
}

fun movieItem(v: Vod): PlayItem? {
    val x = Repo.xtream() ?: return null
    val info = Repo.cachedVodInfo(v.id)
    return PlayItem(
        key = "movie:${v.id}", kind = "movie", id = v.id, seriesId = 0, url = x.movieUrl(v.id, v.ext),
        title = v.title, subtitle = listOf(yearStr(v.year)).filter { it.isNotBlank() }.joinToString(" · "),
        image = info?.backdrop?.ifBlank { null } ?: v.icon,
    )
}

fun episodeItems(showId: Int, showTitle: String, fallbackImage: String, info: SeriesInfo): List<PlayItem> {
    val x = Repo.xtream() ?: return emptyList()
    val lastId = (info.allEpisodes.lastOrNull { it.season > 0 } ?: info.allEpisodes.lastOrNull())?.id
    return info.allEpisodes.map { e ->
        PlayItem(
            key = "episode:${e.id}", kind = "episode", id = e.id, seriesId = showId, url = x.episodeUrl(e.id, e.ext),
            title = showTitle, subtitle = "T${e.season}:E${e.num} · ${episodeName(e, showTitle)}",
            image = e.image.ifBlank { fallbackImage }, season = e.season, ep = e.num, last = e.id == lastId,
        )
    }
}

fun playShow(show: Show, info: SeriesInfo, episodeId: Int, pos: Long, nav: Nav) {
    val items = episodeItems(show.id, show.title, info.backdrop.ifBlank { show.backdrop.ifBlank { show.cover } }, info)
    val idx = items.indexOfFirst { it.id == episodeId }.coerceAtLeast(0)
    if (items.isNotEmpty()) nav.play(items, idx, pos)
}

/** Aviso cuando algo no se pudo abrir, con una acción que sí sirve. */
class OpenNotice(val title: String, val text: String, val action: String, val run: () -> Unit)
val openNotice = mutableStateOf<OpenNotice?>(null)
/** Se están pidiendo los episodios de una serie para continuarla. */
val opening = mutableStateOf(false)

/** El título ya no está en el catálogo: se dice claro y se ofrece quitarlo. */
fun titleGone(c: Catalog, title: String, action: String, remove: () -> Unit) {
    openNotice.value = if (c.empty) OpenNotice("No se pudo abrir", "Tu catálogo todavía no carga. Revisa tu internet.", "Reintentar") { Repo.start(force = true) }
    else OpenNotice("Ya no está disponible", "Tu proveedor ya no tiene «$title».", action, remove)
}

/** Reanuda desde "Continuar viendo". */
fun resumeProgress(p: Progress, nav: Nav, c: Catalog) {
    val gone = { titleGone(c, p.title, "Quitar de «Continuar viendo»") { Library.clearProgress(p.key) } }
    if (p.kind == "movie") {
        val v = c.movieById[p.id] ?: return gone()
        movieItem(v)?.let { nav.play(listOf(it), 0, p.pos) }
    } else {
        val show = c.showById[p.seriesId] ?: return gone()
        if (opening.value) return // otro OK mientras carga abriría dos reproductores
        opening.value = true
        val from = nav.top()
        uiScope.launch {
            try {
                // La petición no se puede cortar a la mitad: se deja de esperar a los 20 s
                val ask = uiScope.async { Repo.seriesInfo(show.id) }
                val info = withTimeoutOrNull(20_000) { ask.await() }
                if (nav.top() != from) return@launch // ya se fue a otra pantalla
                if (info == null || info.allEpisodes.isEmpty()) openNotice.value = OpenNotice("No se pudo abrir", "Revisa tu internet e intenta otra vez.", "Reintentar") { resumeProgress(p, nav, c) }
                else playShow(show, info, p.id, p.pos, nav)
            } finally { opening.value = false }
        }
    }
}
