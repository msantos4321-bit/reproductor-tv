package com.mauricio.cinecasa.data

import android.content.Context
import android.util.JsonReader
import android.util.JsonToken
import android.util.JsonWriter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

sealed interface LoadState {
    data object Idle : LoadState
    data class Loading(val msg: String) : LoadState
    data object Ready : LoadState
    data class Error(val msg: String) : LoadState
}

/** Con qué filtro se armó un catálogo: perfil infantil y «mostrar adultos». */
data class CatalogView(val kids: Boolean, val adult: Boolean) {
    companion object {
        // Antes de abrir los ajustes no hay nada que consultar: lo más cerrado
        fun now() = CatalogView(Profiles.current.value?.kids == true, runCatching { Prefs.showAdult }.getOrDefault(false))
    }
}

data class Catalog(
    val movies: List<Vod> = emptyList(),
    val shows: List<Show> = emptyList(),
    val channels: List<Channel> = emptyList(),
    val vodCats: List<Category> = emptyList(),
    val seriesCats: List<Category> = emptyList(),
    val liveCats: List<Category> = emptyList(),
    /** Fijo desde que se crea: las listas se calculan después y no deben mezclar dos perfiles. */
    val view: CatalogView = CatalogView.now(),
) {
    // Con un título en dos categorías, gana la copia visible para este perfil
    val movieById: Map<Int, Vod> by lazy { movies.associateBy { it.id } + visMovies.associateBy { it.id } }
    val showById: Map<Int, Show> by lazy { shows.associateBy { it.id } + visShows.associateBy { it.id } }
    val channelById: Map<Int, Channel> by lazy { channels.associateBy { it.id } + visChannels.associateBy { it.id } }
    val vodCatName: Map<String, String> by lazy { vodCats.associate { it.id to it.name } }
    val seriesCatName: Map<String, String> by lazy { seriesCats.associate { it.id to it.name } }
    val liveCatName: Map<String, String> by lazy { liveCats.associate { it.id to it.name } }
    private val adultIds: Set<String> by lazy {
        (vodCats + seriesCats + liveCats).filter { TextUtil.isAdult(it.name) }.map { it.id }.toSet()
    }

    private val kidsRe = Regex("(infantil|niñ|nin[oa]s|kids|anim|cartoon|caricatura|disney|pixar|familia|family|junior)", RegexOption.IGNORE_CASE)
    private val kidIds: Set<String> by lazy { (vodCats + seriesCats + liveCats).filter { kidsRe.containsMatchIn(it.name) }.map { it.id }.toSet() }
    private val vodIds by lazy { vodCats.map { it.id }.toSet() }
    private val seriesIds by lazy { seriesCats.map { it.id }.toSet() }
    private val kidsVod by lazy { vodIds.any { it in kidIds } }
    private val kidsSeries by lazy { seriesIds.any { it in kidIds } }
    private val kidsLive by lazy { liveCats.any { it.id in kidIds } }

    fun visibleCat(id: String): Boolean {
        if (view.kids) {
            if (id in adultIds) return false
            if (id in kidIds) return true
            // Si el proveedor no tiene categorías infantiles de ese tipo, se muestra todo lo que no es de adultos
            return when (id) { in vodIds -> !kidsVod; in seriesIds -> !kidsSeries; else -> !kidsLive }
        }
        return view.adult || id !in adultIds
    }

    /** Si una copia está en una categoría que este perfil no ve (adultos), no se muestra ninguna. */
    private fun <T> allowed(all: List<T>, id: (T) -> Int, cat: (T) -> String): List<T> {
        val hidden = all.filter { cat(it) in adultIds && !visibleCat(cat(it)) }.map(id).toSet()
        return all.filter { visibleCat(cat(it)) && id(it) !in hidden }
    }
    // Todas las copias (para cada categoría) y, sin repetidos, para «Todo», Buscar y favoritos
    private val movieCopies: List<Vod> by lazy { allowed(movies, { it.id }, { it.cat }) }
    private val showCopies: List<Show> by lazy { allowed(shows, { it.id }, { it.cat }) }
    private val channelCopies: List<Channel> by lazy { allowed(channels, { it.id }, { it.cat }) }
    val visMovies: List<Vod> by lazy { movieCopies.distinctBy { it.id } }
    val visShows: List<Show> by lazy { showCopies.distinctBy { it.id } }
    val visChannels: List<Channel> by lazy { channelCopies.distinctBy { it.id } }
    val moviesByCat: Map<String, List<Vod>> by lazy { movieCopies.groupBy { it.cat } }
    val showsByCat: Map<String, List<Show>> by lazy { showCopies.groupBy { it.cat } }
    private val channelsByCat: Map<String, List<Channel>> by lazy { channelCopies.groupBy { it.cat } }
    val channelCounts: Map<String, Int> by lazy { channelsByCat.mapValues { it.value.size } }
    fun channelsIn(cat: String): List<Channel> = channelsByCat[cat].orEmpty()
    private val catsOfChannel: Map<Int, List<String>> by lazy { channelCopies.groupBy({ it.id }, { it.cat }) }
    /** ¿El canal está en alguna de estas categorías, sea cual sea la copia que se tenga a la mano? */
    fun channelInAny(id: Int, cats: Set<String>): Boolean = catsOfChannel[id].orEmpty().any { it in cats }
    /** Canales de varias categorías (las deportivas), cada uno una sola vez. */
    fun channelsIn(cats: Set<String>): List<Channel> = channelCopies.filter { it.cat in cats }.distinctBy { it.id }
    fun channelsOutside(cats: Set<String>): List<Channel> = channelCopies.filter { it.cat !in cats }.distinctBy { it.id }
    val visVodCats: List<Category> by lazy { vodCats.filter { visibleCat(it.id) } }
    val visSeriesCats: List<Category> by lazy { seriesCats.filter { visibleCat(it.id) } }
    val visLiveCats: List<Category> by lazy { liveCats.filter { visibleCat(it.id) } }

    /** Índice por id de TMDB y por título normalizado, para cruzar con TMDB. */
    val movieByTmdb: Map<String, List<Vod>> by lazy { visMovies.filter { it.tmdb.isNotBlank() && it.tmdb != "0" }.groupBy { it.tmdb } }
    val showByTmdb: Map<String, List<Show>> by lazy { visShows.filter { it.tmdb.isNotBlank() && it.tmdb != "0" }.groupBy { it.tmdb } }
    val movieByNorm: Map<String, List<Vod>> by lazy { visMovies.groupBy { it.norm } }
    val showByNorm: Map<String, List<Show>> by lazy { visShows.groupBy { it.norm } }

    val empty: Boolean get() = movies.isEmpty() && shows.isEmpty() && channels.isEmpty()

    /** Prepara los índices pesados. Se llama fuera del hilo principal para que las pantallas no se congelen. */
    fun warm() {
        movieById; showById; channelById; visChannels
        visMovies.firstOrNull()?.let { movieVariants(it) }
        visShows.firstOrNull()?.let { showVariants(it) }
    }

    // ---------- Versiones (mismo título en distintos idiomas o calidades) ----------
    init {
        val vm = vodCats.associate { it.id to it.name }
        val sm = seriesCats.associate { it.id to it.name }
        for (v in movies) if (v.lang == null) {
            val cn = vm[v.cat].orEmpty()
            v.lang = LangDetect.lang(v.name, cn); v.quality = LangDetect.quality(v.name, cn)
        }
        for (v in shows) if (v.lang == null) {
            val cn = sm[v.cat].orEmpty()
            v.lang = LangDetect.lang(v.name, cn); v.quality = LangDetect.quality(v.name, cn)
        }
        // Las copias de un mismo título comparten el idioma que alguna de sus categorías sí diga
        val ml = movies.filter { it.lang != Lang.NONE }.associate { it.id to it.lang }
        for (v in movies) if (v.lang == Lang.NONE) v.lang = ml[v.id] ?: Lang.NONE
        val sl = shows.filter { it.lang != Lang.NONE }.associate { it.id to it.lang }
        for (v in shows) if (v.lang == Lang.NONE) v.lang = sl[v.id] ?: Lang.NONE
    }

    /** Clave de grupo: mismo título normalizado; si dos tienen años distintos (remakes), se separan. */
    private fun <T> groupKeys(items: List<T>, norm: (T) -> String, year: (T) -> Int, id: (T) -> Int): Map<Int, String> {
        val out = HashMap<Int, String>(items.size * 2)
        for ((n, list) in items.groupBy(norm)) {
            val years = list.map(year).filter { it > 0 }.groupingBy { it }.eachCount()
            if (years.size <= 1) { list.forEach { out[id(it)] = n }; continue }
            val main = years.maxBy { it.value }.key
            for (it in list) {
                val y = year(it)
                val near = years.keys.firstOrNull { k -> y > 0 && kotlin.math.abs(k - y) <= 1 }
                out[id(it)] = "$n|${if (y == 0) main else (near ?: y)}"
            }
        }
        return out
    }

    private val movieKey: Map<Int, String> by lazy { groupKeys(visMovies, { it.norm }, { it.year }, { it.id }) }
    private val showKey: Map<Int, String> by lazy { groupKeys(visShows, { it.norm }, { it.year }, { it.id }) }
    private val movieGroups: Map<String, List<Vod>> by lazy { visMovies.groupBy { movieKey[it.id] ?: it.norm } }
    private val showGroups: Map<String, List<Show>> by lazy { visShows.groupBy { showKey[it.id] ?: it.norm } }

    private fun vodRank(v: Vod) = LangFilter.rank(v.lang ?: Lang.NONE) * 10 + LangFilter.rankQuality(v.quality)
    private fun showRank(v: Show) = LangFilter.rank(v.lang ?: Lang.NONE) * 10 + LangFilter.rankQuality(v.quality)

    /** Todas las versiones de esta película (idiomas y calidades), la preferida primero. */
    fun movieVariants(v: Vod): List<Vod> =
        movieGroups[movieKey[v.id] ?: v.norm].orEmpty().ifEmpty { listOf(v) }.sortedBy { vodRank(it) }

    fun showVariants(s: Show): List<Show> =
        showGroups[showKey[s.id] ?: s.norm].orEmpty().ifEmpty { listOf(s) }.sortedBy { showRank(it) }

    /** Idiomas disponibles de una película, para la etiqueta de la tarjeta ("LAT · SUB"). */
    fun movieLangs(v: Vod): String = movieVariants(v).mapNotNull { it.lang?.short?.ifBlank { null } }.distinct().joinToString(" · ")
    fun showLangs(s: Show): String = showVariants(s).mapNotNull { it.lang?.short?.ifBlank { null } }.distinct().joinToString(" · ")

    /** Una sola tarjeta por título, respetando el filtro de idioma y escogiendo la mejor versión. */
    fun dedupeMovies(list: List<Vod>): List<Vod> {
        val out = ArrayList<Vod>(list.size)
        val pos = HashMap<String, Int>()
        for (v in list) {
            if (!LangFilter.allows(v.lang ?: Lang.NONE)) continue
            val k = movieKey[v.id] ?: v.norm
            val i = pos[k]
            if (i == null) { pos[k] = out.size; out.add(v) }
            else if (vodRank(v) < vodRank(out[i])) out[i] = v
        }
        return out
    }

    fun dedupeShows(list: List<Show>): List<Show> {
        val out = ArrayList<Show>(list.size)
        val pos = HashMap<String, Int>()
        for (v in list) {
            if (!LangFilter.allows(v.lang ?: Lang.NONE)) continue
            val k = showKey[v.id] ?: v.norm
            val i = pos[k]
            if (i == null) { pos[k] = out.size; out.add(v) }
            else if (showRank(v) < showRank(out[i])) out[i] = v
        }
        return out
    }

    /** Cuántas películas trae cada idioma (para revisar en Ajustes que la detección funcione). */
    val langStats: Map<Lang, Int> by lazy { visMovies.groupingBy { it.lang ?: Lang.NONE }.eachCount() }
}

object Repo {
    private lateinit var dir: File
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + kotlinx.coroutines.CoroutineExceptionHandler { _, e -> android.util.Log.w("CineCasa", "error en segundo plano", e) })

    private val _catalog = MutableStateFlow(Catalog())
    val catalog: StateFlow<Catalog> get() = _catalog

    private val _state = MutableStateFlow<LoadState>(LoadState.Idle)
    val state: StateFlow<LoadState> get() = _state

    private val vodInfos = ConcurrentHashMap<Int, VodInfo>()
    private val seriesInfos = object : LinkedHashMap<Int, SeriesInfo>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, SeriesInfo>?) = size > 40
    }
    private class Epg(val at: Long, val list: List<EpgItem>, val ttl: Long)
    private val epgCache = ConcurrentHashMap<Int, Epg>()
    /** Cuida que un catálogo de la cuenta anterior no se publique ni se guarde después de cambiar de cuenta. */
    private val catalogLock = Any()
    private var saveJob: Job? = null
    private var refreshJob: Job? = null
    private var refreshFor: Account? = null

    fun init(ctx: Context) {
        dir = File(ctx.filesDir, "catalog").apply { mkdirs() }
        Prefs.init(ctx)
        Library.init(ctx)
        Cloud.init(ctx)
        Profiles.init(ctx)
        Downloads.init(ctx)
        Quiniela.init(ctx)
        Recorder.init(ctx)
        Translate.init(ctx)
    }

    fun xtream(): Xtream? = Prefs.account.value?.let { Xtream(it) }

    /** Solo para pruebas. */
    internal fun debugSetCatalog(c: Catalog) { _catalog.value = c }

    // ---------------- Catálogo ----------------
    fun start(force: Boolean = false) {
        val acc = Prefs.account.value
        if (refreshJob?.isActive == true && refreshFor == acc) return
        refreshJob?.cancel() // era de otra cuenta o servidor
        refreshFor = acc
        refreshJob = scope.launch {
            val hadCache = !_catalog.value.empty || readCache()?.let { publish(honest(it, acc), acc) } == true
            if (hadCache) {
                _state.value = LoadState.Ready
                loadVodInfoCache()
                _catalog.value.warm()
            }
            val stale = System.currentTimeMillis() - Prefs.lastRefresh > 8 * 3600_000L
            if (force || !hadCache || stale) refresh(showProgress = force || !hadCache)
        }
    }

    /** ¿Este trabajo sigue siendo para la cuenta actual? */
    private fun CoroutineScope.current(acc: Account?) = isActive && Prefs.account.value == acc

    private fun CoroutineScope.publish(c: Catalog, acc: Account?): Boolean = synchronized(catalogLock) {
        // Pudo cambiar el perfil mientras se bajaba
        if (current(acc)) { val v = CatalogView.now(); _catalog.value = if (c.view == v) c else c.copy(view = v); true } else false
    }

    private class AccountDenied(val status: String) : Exception("cuenta rechazada")
    private class EmptyAnswer : Exception("sin contenido")

    /**
     * Junta lo recién bajado con lo que ya había: una lista que llega vacía no borra la buena.
     * El segundo valor dice si llegó completo (si no, se vuelve a intentar la próxima vez).
     */
    internal fun merge(old: Catalog, new: Catalog): Pair<Catalog, Boolean> {
        var complete = true
        fun <T> pick(n: List<T>, o: List<T>): List<T> = if (n.isEmpty() && o.isNotEmpty()) { complete = false; o } else n
        val c = Catalog(
            pick(new.movies, old.movies), pick(new.shows, old.shows), pick(new.channels, old.channels),
            pick(new.vodCats, old.vodCats), pick(new.seriesCats, old.seriesCats), pick(new.liveCats, old.liveCats),
        )
        return c to complete
    }

    /** La demostración solo enseña títulos que de verdad reproducen lo que dicen. */
    private fun honest(c: Catalog, acc: Account?) = if (acc?.server == Prefs.DEMO_SERVER) DemoCatalog.honest(c) else c

    private suspend fun <T> retrying(times: Int = 3, block: () -> T): T {
        var last: Exception? = null
        repeat(times) { i ->
            try { return block() } catch (e: Exception) { last = e; kotlinx.coroutines.delay(1500L * (i + 1)) }
        }
        throw last ?: java.io.IOException("sin respuesta")
    }

    private suspend fun refresh(showProgress: Boolean) = withContext<Unit>(Dispatchers.IO) {
        val acc = Prefs.account.value ?: return@withContext
        val x = Xtream(acc)
        // Las descargas no se pueden interrumpir a la mitad: después de cada una se revisa que la cuenta no haya cambiado
        fun check() { if (!current(acc)) throw kotlinx.coroutines.CancellationException("cambió la cuenta") }
        try {
            if (showProgress) _state.value = LoadState.Loading("Conectando con tu servidor…")
            val info = try { x.accountInfo() } catch (_: Exception) { null }
            check()
            if (info != null) {
                if (info.denied) throw AccountDenied(info.status)
                if (info.ok) { Prefs.serverFormats = info.formats; Prefs.maxCons = info.maxCons }
            }
            // Uno por uno y con reintentos: si el servidor corta la conexión, no debe cerrar la app
            val vc = retrying { x.categories("get_vod_categories") }
            val sc = retrying { x.categories("get_series_categories") }
            val lc = retrying { x.categories("get_live_categories") }
            check()
            if (showProgress) _state.value = LoadState.Loading("Descargando películas…")
            val movies = retrying { x.vods() }
            check()
            if (showProgress) _state.value = LoadState.Loading("Descargando series… (${"%,d".format(movies.size)} películas listas)")
            val shows = retrying { x.shows() }
            check()
            if (showProgress) _state.value = LoadState.Loading("Descargando canales…")
            val channels = retrying { x.channels() }
            check()
            if (movies.isEmpty() && shows.isEmpty() && channels.isEmpty()) throw EmptyAnswer()
            val (c, complete) = merge(_catalog.value, Catalog(movies, shows, channels, vc, sc, lc))
            val shown = honest(c, acc)
            if (!publish(shown, acc)) return@withContext
            if (complete) Prefs.lastRefresh = System.currentTimeMillis()
            _state.value = LoadState.Ready
            saveCache(shown) { current(acc) }
            shown.warm()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Throwable) {
            if (!current(acc)) return@withContext
            if (_catalog.value.empty) {
                _state.value = LoadState.Error(friendlyError(e))
            } else {
                _state.value = LoadState.Ready
            }
        }
    }

    /** Explica en palabras sencillas por qué no se pudo bajar el catálogo. */
    private fun friendlyError(e: Throwable): String {
        val host = runCatching { java.net.URI(Prefs.account.value?.base.orEmpty()).host }.getOrNull().orEmpty()
        val who = if (Prefs.vendorServer) "Avísale a quien te vendió CineCasa para que la cambie en su panel; tu app la toma sola."
            else "Pide la liga nueva a tu proveedor."
        val code = Regex("HTTP (\\d{3})").find(e.message.orEmpty())?.groupValues?.get(1)?.toIntOrNull()
        return when {
            e is AccountDenied && Regex("expired|vencid", RegexOption.IGNORE_CASE).containsMatchIn(e.status) ->
                "Tu cuenta con tu proveedor está vencida. Renuévala con quien te vende el servicio (no es falla de CineCasa)."
            e is AccountDenied -> "Tu proveedor rechazó tu cuenta: puede estar vencida, bloqueada o con la contraseña cambiada. Habla con quien te vende el servicio."
            e is EmptyAnswer -> "Tu proveedor contestó, pero no mandó películas, series ni canales. Puede estar saturado o tu cuenta puede estar vencida. Intenta en unos minutos."
            e is OutOfMemoryError -> "Tu lista es demasiado grande para la memoria de esta tele. Cierra otras apps o reinicia la tele e intenta de nuevo."
            e is java.net.UnknownHostException -> "La liga de tu servidor («$host») no existe o ya no funciona. $who"
            e is java.net.SocketTimeoutException -> "Tu proveedor no contestó a tiempo. Puede estar saturado o caído, o tu internet está lento. Intenta en unos minutos."
            e is java.net.ConnectException -> "No se pudo conectar con tu proveedor («$host»). Revisa tu internet; si sigue igual, tu proveedor puede estar caído."
            code == 401 || code == 403 -> "Tu proveedor rechazó la conexión: tu cuenta puede estar vencida, bloqueada o con la contraseña cambiada. Habla con quien te vende el servicio."
            code != null && code >= 500 -> "El servidor de tu proveedor tiene una falla (código $code). No es la app: intenta más tarde o avísale a tu proveedor."
            code == 404 -> "La liga de tu servidor está mal o cambió. $who"
            else -> "No se pudo descargar tu lista de canales y películas. Toca «Revisar mi servicio» para ver qué falla."
        }
    }

    /**
     * Vuelve a filtrar al cambiar de perfil o «mostrar adultos». La copia se arma y se calienta fuera del hilo
     * principal; mientras no se publique, las pantallas del perfil nuevo esperan (ver CatalogGate).
     */
    fun refilter() {
        scope.launch(Dispatchers.Default) {
            while (true) {
                val c = _catalog.value
                val want = CatalogView.now()
                if (c.view == want) return@launch
                val n = c.copy(view = want)
                runCatching { n.warm() }
                val done = synchronized(catalogLock) {
                    // Si entre tanto llegó otro catálogo u otro perfil, se hace de nuevo
                    if (_catalog.value === c && CatalogView.now() == want) { _catalog.value = n; true } else false
                }
                if (done) return@launch
            }
        }
    }

    /** Sin internet: deja pasar a la app (p. ej. para ver descargas) aunque no haya catálogo. */
    fun markOffline() { if (_state.value is LoadState.Error) _state.value = LoadState.Ready }

    fun logout() {
        clearAll()
        Prefs.setAccount(null)
    }

    fun clearAll() {
        refreshJob?.cancel()
        synchronized(catalogLock) {
            _catalog.value = Catalog()
            dir.listFiles()?.forEach { it.delete() }
        }
        _state.value = LoadState.Idle
        vodInfos.clear()
        synchronized(seriesInfos) { seriesInfos.clear() }
        epgCache.clear()
        Prefs.lastRefresh = 0
    }

    // ---------------- Caché en disco ----------------
    private fun saveCache(c: Catalog, valid: () -> Boolean) {
        fun <T> writeList(f: File, items: List<T>, write: (JsonWriter, T) -> Unit) = Repo.writeList(f, items, valid, write)
        try {
            writeList(File(dir, "movies.json"), c.movies) { w, v ->
                w.name("stream_id").value(v.id.toLong()); w.name("name").value(v.name); w.name("stream_icon").value(v.icon)
                w.name("rating").value(v.rating.toString()); w.name("added").value(v.added.toString()); w.name("category_id").value(v.cat)
                w.name("container_extension").value(v.ext); w.name("tmdb").value(v.tmdb); w.name("year").value(v.year.toString())
            }
            writeList(File(dir, "shows.json"), c.shows) { w, s ->
                w.name("series_id").value(s.id.toLong()); w.name("name").value(s.name); w.name("cover").value(s.cover)
                w.name("backdrop_path").value(s.backdrop); w.name("plot").value(s.plot); w.name("cast").value(s.cast)
                w.name("director").value(s.director); w.name("genre").value(s.genre); w.name("releaseDate").value(s.release)
                w.name("rating").value(s.rating.toString()); w.name("last_modified").value(s.lastMod.toString())
                w.name("category_id").value(s.cat); w.name("youtube_trailer").value(s.trailer); w.name("tmdb").value(s.tmdb)
            }
            writeList(File(dir, "channels.json"), c.channels) { w, ch ->
                w.name("stream_id").value(ch.id.toLong()); w.name("num").value(ch.num.toLong()); w.name("name").value(ch.name)
                w.name("stream_icon").value(ch.icon); w.name("epg_channel_id").value(ch.epgId); w.name("category_id").value(ch.cat)
                w.name("tv_archive").value(if (ch.archiveDays > 0) "1" else "0"); w.name("tv_archive_duration").value(ch.archiveDays.toString())
            }
            for ((name, list) in listOf("vodcats" to c.vodCats, "seriescats" to c.seriesCats, "livecats" to c.liveCats)) {
                writeList(File(dir, "$name.json"), list) { w, cat -> w.name("category_id").value(cat.id); w.name("category_name").value(cat.name) }
            }
        } catch (_: Exception) {}
    }

    private fun <T> writeList(f: File, items: List<T>, valid: () -> Boolean, write: (JsonWriter, T) -> Unit) {
        val tmp = File(f.path + ".tmp")
        JsonWriter(tmp.bufferedWriter()).use { w ->
            w.beginArray()
            for (it in items) { w.beginObject(); write(w, it); w.endObject() }
            w.endArray()
        }
        synchronized(catalogLock) { if (valid()) tmp.renameTo(f) else tmp.delete() }
    }

    private fun <T> readList(f: File, map: (Map<String, String>) -> T?): List<T> {
        if (!f.exists()) return emptyList()
        val out = ArrayList<T>()
        JsonReader(f.bufferedReader()).use { r ->
            r.beginArray()
            while (r.hasNext()) map(r.readFlat())?.let(out::add)
            r.endArray()
        }
        return out
    }

    private fun readCache(): Catalog? = try {
        val movies = readList(File(dir, "movies.json")) { Xtream.vodFrom(it) }.distinctBy { it.id to it.cat }
        val shows = readList(File(dir, "shows.json")) { Xtream.showFrom(it) }.distinctBy { it.id to it.cat }
        val channels = readList(File(dir, "channels.json")) { Xtream.channelFrom(it) }.distinctBy { it.id to it.cat }
        fun cats(n: String) = readList(File(dir, "$n.json")) { m -> m["category_id"]?.let { Category(it, m["category_name"].orEmpty()) } }.distinctBy { it.id }
        if (movies.isEmpty() && shows.isEmpty() && channels.isEmpty()) null
        else Catalog(movies, shows, channels, cats("vodcats"), cats("seriescats"), cats("livecats"))
    } catch (e: Exception) { null }

    // ---------------- Detalles con caché ----------------
    fun cachedVodInfo(id: Int): VodInfo? = vodInfos[id]

    suspend fun vodInfo(id: Int): VodInfo? = vodInfos[id] ?: withContext(Dispatchers.IO) {
        try {
            xtream()?.vodInfo(id)?.also { vodInfos[id] = it; scheduleSaveInfos() }
        } catch (e: Exception) { null }
    }

    suspend fun seriesInfo(id: Int): SeriesInfo? {
        synchronized(seriesInfos) { seriesInfos[id] }?.let { return it }
        return withContext(Dispatchers.IO) {
            try {
                xtream()?.seriesInfo(id)?.also { synchronized(seriesInfos) { seriesInfos[id] = it } }
            } catch (e: Exception) { null }
        }
    }

    suspend fun epg(ch: Int): List<EpgItem> {
        val now = System.currentTimeMillis()
        val old = epgCache[ch]
        if (old != null && now - old.at < old.ttl && (old.list.isEmpty() || old.list.first().end > now)) return old.list.filter { it.end > now }
        return withContext(Dispatchers.IO) {
            try {
                val l = xtream()?.shortEpg(ch) ?: emptyList()
                epgCache[ch] = Epg(now, l, 10 * 60_000)
                l
            } catch (e: Exception) {
                // Un corte no es «sin guía»: se conserva lo vigente y se vuelve a preguntar pronto
                val keep = old?.list.orEmpty().filter { it.end > now }
                epgCache[ch] = Epg(now, keep, 30_000)
                keep
            }
        }
    }

    suspend fun accountInfo(): AccountInfo? = withContext(Dispatchers.IO) {
        try { xtream()?.accountInfo(quick = true)?.also { if (it.ok) Prefs.maxCons = it.maxCons } } catch (e: Exception) { null }
    }

    /** Guarda reparto/dirección de las películas ya consultadas: así la búsqueda por actor mejora con el uso. */
    private fun scheduleSaveInfos() {
        saveJob?.cancel()
        saveJob = scope.launch {
            delay(4000)
            try {
                val f = File(dir, "vodinfo.json")
                val tmp = File(dir, "vodinfo.json.tmp")
                JsonWriter(tmp.bufferedWriter()).use { w ->
                    w.beginArray()
                    vodInfos.forEach { (id, i) ->
                        w.beginObject()
                        w.name("id").value(id.toLong()); w.name("plot").value(i.plot.take(600)); w.name("cast").value(i.cast)
                        w.name("director").value(i.director); w.name("genre").value(i.genre); w.name("release").value(i.release)
                        w.name("dur").value(i.durationSecs.toLong()); w.name("rating").value(i.rating.toString())
                        w.name("backdrop").value(i.backdrop); w.name("poster").value(i.poster); w.name("trailer").value(i.trailer)
                        w.name("tmdb").value(i.tmdb)
                        w.endObject()
                    }
                    w.endArray()
                }
                tmp.renameTo(f)
            } catch (_: Exception) {}
        }
    }

    private fun loadVodInfoCache() {
        if (vodInfos.isNotEmpty()) return
        try {
            readList(File(dir, "vodinfo.json")) { m ->
                val id = m["id"]?.toIntOrNull() ?: return@readList null
                id to VodInfo(
                    plot = m["plot"].orEmpty(), cast = m["cast"].orEmpty(), director = m["director"].orEmpty(),
                    genre = m["genre"].orEmpty(), release = m["release"].orEmpty(), durationSecs = m["dur"]?.toIntOrNull() ?: 0,
                    rating = m["rating"]?.toFloatOrNull() ?: 0f, backdrop = m["backdrop"].orEmpty(), poster = m["poster"].orEmpty(),
                    trailer = m["trailer"].orEmpty(), tmdb = m["tmdb"].orEmpty(),
                )
            }.forEach { vodInfos[it.first] = it.second }
        } catch (_: Exception) {}
    }

    // ---------------- Búsqueda ----------------
    fun searchLocal(raw: String): SearchResults {
        val q = SearchEngine.Query(raw)
        if (!q.valid) return SearchResults(raw)
        val c = _catalog.value
        val movies = c.visMovies.asSequence()
            .map { it to SearchEngine.scoreTitle(q, it.norm, it.year) }
            .filter { it.second > 0 }
            .sortedWith(compareByDescending<Pair<Vod, Int>> { it.second }.thenByDescending { it.first.added })
            .map { it.first }.toList().let { c.dedupeMovies(it) }.take(60)
        val shows = c.visShows.asSequence()
            .map { it to SearchEngine.scoreTitle(q, it.norm, it.year) }
            .filter { it.second > 0 }
            .sortedWith(compareByDescending<Pair<Show, Int>> { it.second }.thenByDescending { it.first.lastMod })
            .map { it.first }.toList().let { c.dedupeShows(it) }.take(60)
        val channels = if (q.year > 0) emptyList() else c.visChannels.asSequence()
            .map { it to SearchEngine.scoreTitle(q, it.norm, 0) }
            .filter { it.second > 0 }
            .sortedByDescending { it.second }
            .map { it.first }.take(40).toList()
        val peopleShows = c.dedupeShows(c.visShows.filter { SearchEngine.matchPeople(q, it.normPeople) }).take(40)
        val peopleMovies = vodInfos.entries.asSequence()
            .filter { SearchEngine.matchPeople(q, it.value.normPeople) }
            .mapNotNull { c.movieById[it.key] }.filter { c.visibleCat(it.cat) }.toList().let { c.dedupeMovies(it) }.take(40)
        return SearchResults(raw, movies, shows, channels, peopleMovies, peopleShows)
    }

    /** Búsqueda de actor/director con TMDB y cruce contra tu catálogo. */
    fun searchPerson(raw: String): Triple<Tmdb.Person, List<Vod>, List<Show>>? {
        if (!Tmdb.enabled || raw.trim().length < 4) return null
        return try {
            val q = SearchEngine.Query(raw)
            val person = Tmdb.searchPeople(raw.trim()).firstOrNull { SearchEngine.matchPeople(q, TextUtil.norm(it.name)) } ?: return null
            val credits = Tmdb.credits(person.id)
            val c = _catalog.value
            val movies = LinkedHashSet<Vod>()
            val shows = LinkedHashSet<Show>()
            for (cr in credits) {
                if (cr.mediaType == "tv") {
                    val hit = c.showByTmdb[cr.tmdbId] ?: listOf(cr.title, cr.original).flatMap { t ->
                        c.showByNorm[TextUtil.norm(t)].orEmpty().filter { cr.year == 0 || it.year == 0 || kotlin.math.abs(it.year - cr.year) <= 1 }
                    }
                    hit.firstOrNull()?.let(shows::add)
                } else {
                    val hit = c.movieByTmdb[cr.tmdbId] ?: listOf(cr.title, cr.original).flatMap { t ->
                        c.movieByNorm[TextUtil.norm(t)].orEmpty().filter { cr.year == 0 || it.year == 0 || kotlin.math.abs(it.year - cr.year) <= 1 }
                    }
                    hit.firstOrNull()?.let(movies::add)
                }
            }
            Triple(person, c.dedupeMovies(movies.toList()), c.dedupeShows(shows.toList()))
        } catch (e: Exception) { null }
    }
}
