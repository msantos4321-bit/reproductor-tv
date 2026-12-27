package com.mauricio.cinecasa.data

import android.content.Context

enum class SubSize(val label: String, val fraction: Float) { SMALL("Chico", 0.04f), NORMAL("Normal", 0.0533f), LARGE("Grande", 0.07f) }

/** Lo elegido en el menú de subtítulos y audio. Idioma vacío = automático; subtítulos "off" = apagados. */
data class SubPrefs(val size: SubSize = SubSize.NORMAL, val audio: String = "", val text: String = "") {
    fun encode() = "${size.name}|$audio|$text"

    companion object {
        fun decode(s: String?): SubPrefs? {
            val p = s?.split('|') ?: return null
            if (p.size != 3) return null
            return SubPrefs(SubSize.entries.firstOrNull { it.name == p[0] } ?: SubSize.NORMAL, p[1], p[2])
        }
    }
}

/**
 * Se recuerda por perfil y por serie (las películas comparten una). Para una serie nueva vale el último tamaño usado.
 * Invitado y perfiles privados: solo en memoria, sin dejar rastro en el aparato.
 */
object PlayerPrefs {
    private val memory = HashMap<String, String>()

    private fun store(ctx: Context) = ctx.getSharedPreferences("subtitulos", Context.MODE_PRIVATE)
    private fun persist() = Profiles.current.value?.let { !it.guest && !it.private } ?: true
    private fun key(seriesId: Int) = "${Profiles.current.value?.id.orEmpty()}/$seriesId"

    fun load(ctx: Context, seriesId: Int): SubPrefs {
        val read = { k: String -> SubPrefs.decode(memory[k] ?: if (persist()) store(ctx).getString(k, null) else null) }
        return read(key(seriesId)) ?: SubPrefs(size = read(key(-1))?.size ?: SubSize.NORMAL)
    }

    fun save(ctx: Context, seriesId: Int, p: SubPrefs) {
        for (k in listOf(key(seriesId), key(-1))) {
            memory[k] = p.encode()
            if (persist()) store(ctx).edit().putString(k, p.encode()).apply()
        }
    }
}

/** Botón «Saltar 85 s»: solo en los primeros 5 minutos de un episodio y si todavía queda suficiente. */
fun canSkipIntro(kind: String, pos: Long, dur: Long): Boolean =
    kind == "episode" && pos in 0L until 5 * 60_000L && dur > pos + 100_000L

/** Segundos que faltan para el siguiente episodio, o null si todavía no toca avisar (últimos 10 s). */
fun nextCountdown(kind: String, hasNext: Boolean, remaining: Long): Int? =
    if (kind == "episode" && hasNext && remaining in 1L..10_000L) ((remaining + 999) / 1000).toInt() else null

/** ◀ ▶ sostenido: 10 s, luego 30 y 60. Devuelve 0 en las repeticiones que no deben mover nada. */
fun seekStep(repeat: Int): Long = when {
    repeat == 0 -> 10_000L
    repeat % 5 != 0 -> 0L
    repeat < 20 -> 10_000L
    repeat < 45 -> 30_000L
    else -> 60_000L
}
