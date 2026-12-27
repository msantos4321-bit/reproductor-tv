package com.mauricio.cinecasa.data

import android.util.JsonReader
import android.util.JsonToken
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStreamReader
import java.text.SimpleDateFormat
import java.util.Locale

/** Cliente del API "Xtream Codes" (player_api.php) que usan casi todos los proveedores IPTV. */
class Xtream(private val acc: Account) {

    private fun api(action: String?, vararg params: Pair<String, String>): String {
        val b = "${acc.base}/player_api.php".toHttpUrl().newBuilder()
            .addQueryParameter("username", acc.user)
            .addQueryParameter("password", acc.pass)
        if (action != null) b.addQueryParameter("action", action)
        params.forEach { b.addQueryParameter(it.first, it.second) }
        return b.build().toString()
    }

    // ---------- URLs de reproducción ----------
    fun liveUrl(id: Int, fmt: String) = "${acc.base}/live/${acc.user}/${acc.pass}/$id.$fmt"
    fun movieUrl(id: Int, ext: String) = "${acc.base}/movie/${acc.user}/${acc.pass}/$id.${ext.ifBlank { "mp4" }}"
    fun episodeUrl(id: Int, ext: String) = "${acc.base}/series/${acc.user}/${acc.pass}/$id.${ext.ifBlank { "mp4" }}"

    // ---------- Cuenta ----------
    fun accountInfo(quick: Boolean = false): AccountInfo {
        val txt = Net.get(api(null), if (quick) Net.quick else Net.client)
        return Login.parseAccount(Login.parseObj(txt))
    }

    object Login {
        class LoginException(val title: String, val detail: String) : Exception(title)

        /** Agentes con los que se presentan las apps más comunes; algunos paneles solo aceptan ciertas apps. */
        private val agents = listOf(
            "IPTVSmartersPro",
            "IPTV Smarters Pro",
            "okhttp/4.12.0",
            "VLC/3.0.20 LibVLC/3.0.20",
            "Mozilla/5.0 (Linux; Android 12; Smart TV) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0 Safari/537.36",
        )

        /**
         * Prueba la cuenta con varias combinaciones (agente, http/https) y devuelve la que funcionó.
         * Si nada funciona, explica por qué con el detalle técnico de cada intento.
         */
        fun login(acc: Account): Pair<Account, AccountInfo> {
            val bases = buildList {
                add(acc.base)
                if (acc.base.startsWith("http://")) add("https://" + acc.base.removePrefix("http://"))
            }
            val attempts = ArrayList<String>()
            var authFailed = false
            var status = ""          // lo que dijo el proveedor de la cuenta (Expired, Banned…)
            var dnsFailed = 0; var timeouts = 0; var tries = 0
            for (base in bases) {
                val a = acc.copy(server = base)
                for (ua in agents) {
                    tries++
                    try {
                        val url = "${a.base}/player_api.php".toHttpUrl().newBuilder()
                            .addQueryParameter("username", a.user).addQueryParameter("password", a.pass).build()
                        val req = Request.Builder().url(url).header("User-Agent", ua).build()
                        Net.quick.newCall(req).execute().use { r ->
                            val body = r.body?.string().orEmpty()
                            if (!r.isSuccessful) {
                                attempts += "${base.substringBefore("://")} · ${ua.take(18)} → HTTP ${r.code}"
                                if (r.code == 401 || r.code == 403) authFailed = true
                                return@use
                            }
                            val obj = try { parseObj(body) } catch (e: Exception) {
                                attempts += "${base.substringBefore("://")} · ${ua.take(18)} → respuesta rara: ${body.take(60).replace('\n', ' ')}"
                                return@use
                            }
                            val info = parseAccount(obj)
                            if (!info.ok) {
                                authFailed = true
                                if (info.status.isNotBlank()) status = info.status
                                attempts += "${base.substringBefore("://")} · ${ua.take(18)} → usuario/contraseña rechazados (estado: ${info.status.ifBlank { "sin datos" }})"
                                return@use
                            }
                            Net.UA = ua
                            return a to info
                        }
                    } catch (e: java.net.UnknownHostException) {
                        attempts += "No se encontró el servidor «${java.net.URI(base).host}» (revisa que esté bien escrito)."
                        dnsFailed++
                        break
                    } catch (e: java.net.SocketTimeoutException) {
                        // Si no contesta, cambiar de «agente» no ayuda: se pasa a la otra forma (http/https)
                        timeouts++
                        attempts += "${base.substringBefore("://")} · ${ua.take(18)} → el servidor no respondió a tiempo"
                        break
                    } catch (e: java.net.ConnectException) {
                        timeouts++
                        attempts += "${base.substringBefore("://")} → no aceptó la conexión (${e.message?.take(60)})"
                        break
                    } catch (e: javax.net.ssl.SSLException) {
                        attempts += "${base.substringBefore("://")} → error de conexión segura (${e.message?.take(60)})"
                        break
                    } catch (e: Exception) {
                        attempts += "${base.substringBefore("://")} · ${ua.take(18)} → ${e.javaClass.simpleName}: ${e.message?.take(80)}"
                    }
                }
            }
            val host = runCatching { java.net.URI(acc.base).host }.getOrNull() ?: acc.base
            val st = status.lowercase()
            val title = when {
                authFailed && (st.contains("expired") || st.contains("vencid")) ->
                    "Tu cuenta con tu proveedor está vencida. Renuévala con quien te vende el servicio (no es falla de CineCasa)."
                authFailed && (st.contains("banned") || st.contains("disabled") || st.contains("inactive")) ->
                    "Tu proveedor desactivó esta cuenta (estado: $status). Habla con quien te vende el servicio."
                authFailed -> "El servidor respondió, pero rechazó el usuario o la contraseña. Revísalos letra por letra (mayúsculas y minúsculas cuentan)."
                dnsFailed > 0 && dnsFailed >= bases.size ->
                    "La liga del servidor «$host» no existe o ya no funciona. Pide la liga nueva a quien te vende el servicio. Si tu vendedor te la configuró, avísale para que la cambie en su panel."
                timeouts > 0 && timeouts + dnsFailed >= bases.size ->
                    "El servidor «$host» no contestó. Puede estar saturado o caído, o tu internet está lento. Intenta en unos minutos."
                else -> "No se pudo conectar con el servidor «$host». Revisa la liga y tu internet."
            }
            throw LoginException(title, attempts.distinct().take(8).joinToString("\n"))
        }

        /** Algunos paneles agregan avisos de PHP antes del JSON: tomamos desde la primera llave. */
        fun parseObj(txt: String): JSONObject {
            val i = txt.indexOf('{')
            if (i < 0) throw org.json.JSONException("sin JSON")
            return JSONObject(txt.substring(i))
        }

        fun parseAccount(root: JSONObject): AccountInfo {
            val ui = root.optJSONObject("user_info") ?: JSONObject()
            val auth = ui.str("auth")
            val formats = ui.optJSONArray("allowed_output_formats")?.let { a -> List(a.length()) { a.optString(it) } }.orEmpty()
            return AccountInfo(
                ok = auth == "1" || auth.equals("true", true),
                status = ui.str("status"),
                expires = ui.str("exp_date").toLongOrNull()?.times(1000),
                maxCons = ui.str("max_connections").toIntOrNull() ?: 0,
                activeCons = ui.str("active_cons").toIntOrNull() ?: 0,
                formats = formats,
                trial = ui.str("is_trial") == "1",
                denied = auth == "0" || auth.equals("false", true),
            )
        }
    }

    // ---------- Listas (lectura en streaming para no agotar memoria en la tele) ----------
    private fun <T> streamList(url: String, map: (Map<String, String>) -> T?): List<T> {
        val out = ArrayList<T>()
        Net.client.newCall(Request.Builder().url(url).build()).execute().use { r ->
            if (!r.isSuccessful) throw java.io.IOException("HTTP ${r.code}")
            val body = r.body ?: return out
            JsonReader(InputStreamReader(body.byteStream(), Charsets.UTF_8)).use { jr ->
                jr.isLenient = true
                when (jr.peek()) {
                    JsonToken.BEGIN_ARRAY -> {
                        jr.beginArray()
                        while (jr.hasNext()) {
                            if (jr.peek() == JsonToken.BEGIN_OBJECT) map(jr.readFlat())?.let(out::add) else jr.skipValue()
                        }
                        jr.endArray()
                    }
                    JsonToken.BEGIN_OBJECT -> { // algunos paneles responden {"0":{...},"1":{...}}
                        jr.beginObject()
                        while (jr.hasNext()) {
                            jr.nextName()
                            if (jr.peek() == JsonToken.BEGIN_OBJECT) map(jr.readFlat())?.let(out::add) else jr.skipValue()
                        }
                        jr.endObject()
                    }
                    else -> {}
                }
            }
        }
        return out
    }

    fun categories(action: String): List<Category> = streamList(api(action)) { m ->
        val id = m["category_id"] ?: return@streamList null
        Category(id, m["category_name"].orEmpty().trim())
    }.distinctBy { it.id }

    // Algunos paneles ponen el mismo título o canal en dos categorías: se guarda en las dos (llave = id + categoría)
    fun vods(): List<Vod> = streamList(api("get_vod_streams")) { m -> vodFrom(m) }.distinctBy { it.id to it.cat }
    fun shows(): List<Show> = streamList(api("get_series")) { m -> showFrom(m) }.distinctBy { it.id to it.cat }
    fun channels(): List<Channel> = streamList(api("get_live_streams")) { m -> channelFrom(m) }.distinctBy { it.id to it.cat }

    // ---------- Detalles ----------
    fun vodInfo(id: Int): VodInfo {
        val root = JSONObject(Net.get(api("get_vod_info", "vod_id" to id.toString())))
        val i = root.optJSONObject("info") ?: JSONObject()
        val secs = i.str("duration_secs").toIntOrNull() ?: parseDuration(i.str("duration"))
        return VodInfo(
            plot = i.str("plot").ifEmpty { i.str("description") },
            cast = i.str("cast").ifEmpty { i.str("actors") },
            director = i.str("director"),
            genre = i.str("genre"),
            release = i.str("releasedate").ifEmpty { i.str("release_date") },
            durationSecs = secs,
            rating = i.str("rating").toFloatOrNull() ?: 0f,
            backdrop = i.str("backdrop_path"),
            poster = i.str("movie_image").ifEmpty { i.str("cover_big") },
            trailer = TextUtil.youtubeId(i.str("youtube_trailer")),
            tmdb = i.str("tmdb_id"),
            country = i.str("country"),
        )
    }

    fun seriesInfo(id: Int): SeriesInfo {
        val root = JSONObject(Net.get(api("get_series_info", "series_id" to id.toString())))
        val i = root.optJSONObject("info") ?: JSONObject()
        val eps = HashMap<Int, MutableList<Episode>>()
        fun addEp(o: JSONObject, seasonKey: Int) {
            val inf = o.optJSONObject("info") ?: JSONObject()
            val season = o.str("season").toIntOrNull() ?: seasonKey
            val e = Episode(
                id = o.str("id").toIntOrNull() ?: return,
                season = season,
                num = o.str("episode_num").toIntOrNull() ?: 0,
                title = o.str("title"),
                ext = o.str("container_extension").ifEmpty { "mp4" },
                plot = inf.str("plot"),
                image = inf.str("movie_image"),
                durationSecs = inf.str("duration_secs").toIntOrNull() ?: parseDuration(inf.str("duration")),
            )
            eps.getOrPut(season) { mutableListOf() }.add(e)
        }
        when (val e = root.opt("episodes")) {
            is JSONObject -> e.keys().forEach { k ->
                val arr = e.optJSONArray(k) ?: return@forEach
                for (n in 0 until arr.length()) arr.optJSONObject(n)?.let { addEp(it, k.toIntOrNull() ?: 0) }
            }
            is JSONArray -> for (n in 0 until e.length()) {
                when (val x = e.opt(n)) {
                    is JSONArray -> for (m in 0 until x.length()) x.optJSONObject(m)?.let { addEp(it, n + 1) }
                    is JSONObject -> addEp(x, 0)
                }
            }
        }
        eps.values.forEach { l -> l.sortWith(compareBy({ it.num }, { it.id })) }
        return SeriesInfo(
            plot = i.str("plot"),
            cast = i.str("cast"),
            director = i.str("director"),
            genre = i.str("genre"),
            release = i.str("releaseDate").ifEmpty { i.str("release_date") },
            backdrop = i.str("backdrop_path"),
            cover = i.str("cover"),
            trailer = TextUtil.youtubeId(i.str("youtube_trailer")),
            rating = i.str("rating").toFloatOrNull() ?: 0f,
            seasons = sortSeasons(eps.keys),
            episodes = eps,
        )
    }

    fun shortEpg(streamId: Int, limit: Int = 4): List<EpgItem> {
        val root = JSONObject(Net.get(api("get_short_epg", "stream_id" to streamId.toString(), "limit" to limit.toString()), Net.quick))
        val arr = root.optJSONArray("epg_listings") ?: return emptyList()
        val out = ArrayList<EpgItem>()
        for (n in 0 until arr.length()) {
            val o = arr.optJSONObject(n) ?: continue
            val start = o.str("start_timestamp").toLongOrNull()?.times(1000) ?: parseDate(o.str("start"))
            val end = o.str("stop_timestamp").toLongOrNull()?.times(1000) ?: parseDate(o.str("end"))
            if (start <= 0 || end <= 0) continue
            out.add(EpgItem(TextUtil.maybeB64(o.str("title")).trim(), TextUtil.maybeB64(o.str("description")).trim(), start, end))
        }
        val now = System.currentTimeMillis()
        return out.filter { it.end > now }.sortedBy { it.start }
    }

    /**
     * Guía para la rejilla: con [full] trae también lo que ya pasó (canales que guardan programas).
     * Si el panel no tiene la tabla completa, se usa la corta.
     */
    fun guide(streamId: Int, full: Boolean, now: Long = System.currentTimeMillis()): List<GuideProg> {
        fun read(action: String, vararg p: Pair<String, String>): List<GuideProg> {
            val arr = JSONObject(Net.get(api(action, "stream_id" to streamId.toString(), *p), Net.quick)).optJSONArray("epg_listings") ?: return emptyList()
            return (0 until arr.length()).mapNotNull { n ->
                val o = arr.optJSONObject(n) ?: return@mapNotNull null
                val start = o.str("start_timestamp").toLongOrNull()?.times(1000) ?: parseDate(o.str("start"))
                val end = o.str("stop_timestamp").toLongOrNull()?.times(1000) ?: parseDate(o.str("end"))
                if (start <= 0 || end <= start || end < now - 25 * 3600_000L || start > now + 26 * 3600_000L) null
                else GuideProg(TextUtil.maybeB64(o.str("title")).trim(), TextUtil.maybeB64(o.str("description")).trim(), start, end, o.str("start"))
            }.sortedBy { it.start }
        }
        if (full) runCatching { read("get_simple_data_table") }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { return it }
        return read("get_short_epg", "limit" to "48")
    }

    companion object {
        /** La temporada 0 son especiales: va al final, no antes de la 1. */
        fun sortSeasons(s: Collection<Int>): List<Int> = s.sortedBy { if (it == 0) Int.MAX_VALUE else it }

        fun vodFrom(m: Map<String, String>): Vod? {
            val id = m.int("stream_id") ?: return null
            return Vod(
                id = id,
                name = m["name"].orEmpty().trim(),
                icon = m["stream_icon"].orEmpty(),
                rating = m["rating"]?.toFloatOrNull() ?: 0f,
                added = m["added"]?.toLongOrNull() ?: 0L,
                cat = m["category_id"].orEmpty(),
                ext = m["container_extension"].orEmpty().ifEmpty { "mp4" },
                tmdb = (m["tmdb"] ?: m["tmdb_id"]).orEmpty(),
                yearField = m["year"]?.toIntOrNull() ?: 0,
            )
        }

        fun showFrom(m: Map<String, String>): Show? {
            val id = m.int("series_id") ?: return null
            return Show(
                id = id,
                name = m["name"].orEmpty().trim(),
                cover = m["cover"].orEmpty(),
                backdrop = m["backdrop_path"].orEmpty(),
                plot = m["plot"].orEmpty(),
                cast = m["cast"].orEmpty(),
                director = m["director"].orEmpty(),
                genre = m["genre"].orEmpty(),
                release = (m["releaseDate"] ?: m["release_date"]).orEmpty(),
                rating = m["rating"]?.toFloatOrNull() ?: 0f,
                lastMod = m["last_modified"]?.toLongOrNull() ?: 0L,
                cat = m["category_id"].orEmpty(),
                trailer = TextUtil.youtubeId(m["youtube_trailer"].orEmpty()),
                tmdb = (m["tmdb"] ?: m["tmdb_id"]).orEmpty(),
            )
        }

        fun channelFrom(m: Map<String, String>): Channel? {
            val id = m.int("stream_id") ?: return null
            return Channel(
                id = id,
                num = m.int("num") ?: 0,
                name = m["name"].orEmpty().trim(),
                icon = m["stream_icon"].orEmpty(),
                epgId = m["epg_channel_id"].orEmpty(),
                cat = m["category_id"].orEmpty(),
                archiveDays = if (m["tv_archive"] == "1") (m.int("tv_archive_duration") ?: 0) else 0,
            )
        }

        private fun Map<String, String>.int(k: String): Int? = this[k]?.toDoubleOrNull()?.toInt()

        private fun parseDuration(s: String): Int {
            val p = s.split(':').mapNotNull { it.trim().toIntOrNull() }
            return when (p.size) {
                3 -> p[0] * 3600 + p[1] * 60 + p[2]
                2 -> p[0] * 60 + p[1]
                else -> 0
            }
        }

        private fun parseDate(s: String): Long = try {
            SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).parse(s)?.time ?: 0L
        } catch (e: Exception) { 0L }
    }
}

/** Lee un objeto JSON "plano": textos y números; de un arreglo toma el primer texto. */
fun JsonReader.readFlat(): Map<String, String> {
    val m = HashMap<String, String>(24)
    beginObject()
    while (hasNext()) {
        val k = nextName()
        when (peek()) {
            JsonToken.STRING, JsonToken.NUMBER -> m[k] = nextString()
            JsonToken.BOOLEAN -> m[k] = if (nextBoolean()) "1" else "0"
            JsonToken.NULL -> nextNull()
            JsonToken.BEGIN_ARRAY -> {
                beginArray()
                var first: String? = null
                while (hasNext()) {
                    if (first == null && peek() == JsonToken.STRING) first = nextString() else skipValue()
                }
                endArray()
                if (first != null) m[k] = first
            }
            else -> skipValue()
        }
    }
    endObject()
    return m
}

/** Lee un campo que puede venir como texto, número o arreglo. */
fun JSONObject.str(k: String): String = when (val v = opt(k)) {
    null, JSONObject.NULL -> ""
    is JSONArray -> if (v.length() > 0) v.optString(0, "") else ""
    is JSONObject -> ""
    else -> v.toString().let { if (it == "null") "" else it.trim() }
}
