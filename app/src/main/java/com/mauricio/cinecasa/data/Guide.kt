package com.mauricio.cinecasa.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.Calendar

// ======================================================================
// Guía en rejilla. Todo va en milisegundos: así la medianoche y el cambio de horario no rompen nada.
// ======================================================================
/** [serverStart] = hora como la escribe el proveedor (la necesita para repetir un programa). */
data class GuideProg(val title: String, val desc: String, val start: Long, val end: Long, val serverStart: String = "")

/** Un bloque de un renglón; sin programa es un hueco. */
data class GuideBlock(val start: Long, val end: Long, val prog: GuideProg?)

object Guide {
    const val HALF = 30 * 60_000L
    const val DAY = 24 * 3600_000L
    private const val GAP = 2 * 3600_000L

    /** Al volver de un canal se regresa a la misma hora de la rejilla; pasado un rato, a «ahora». */
    fun samePlace(leftAt: Long?, now: Long): Boolean = leftAt != null && now - leftAt in 0 until 10 * 60_000L

    fun floorHalf(t: Long): Long = t - Math.floorMod(t, HALF)

    /** De dónde a dónde llega la rejilla: 24 h adelante y, si hay canales que guardan, un día atrás. */
    fun window(now: Long, past: Boolean): Pair<Long, Long> = (floorHalf(now) - if (past) DAY else 0L) to (floorHalf(now) + DAY + HALF)

    /** Bloques que cubren [from, to) sin huecos ni encimados. */
    fun blocks(progs: List<GuideProg>, from: Long, to: Long): List<GuideBlock> {
        val out = ArrayList<GuideBlock>()
        var cur = from
        fun gap(until: Long) {
            while (cur < until) {
                val e = minOf(until, cur - Math.floorMod(cur, GAP) + GAP)
                out += GuideBlock(cur, e, null)
                cur = e
            }
        }
        for (p in progs.sortedBy { it.start }) {
            val e = minOf(p.end, to)
            if (e <= cur || p.start >= to) continue
            var s = maxOf(p.start, cur)
            if (s - cur < 60_000) s = cur // rendijas de segundos no son un hueco
            gap(s)
            out += GuideBlock(s, e, p)
            cur = e
        }
        gap(to)
        return out
    }

    fun indexAt(blocks: List<GuideBlock>, t: Long): Int = blocks.indexOfFirst { t < it.end }.let { if (it < 0) blocks.lastIndex else it }

    /** «19:00»; a la medianoche, además el día. */
    fun label(t: Long): String {
        val c = Calendar.getInstance().apply { timeInMillis = t }
        val h = TextUtil.hhmm(t)
        return if (c.get(Calendar.HOUR_OF_DAY) == 0 && c.get(Calendar.MINUTE) == 0) listOf("Dom", "Lun", "Mar", "Mié", "Jue", "Vie", "Sáb")[c.get(Calendar.DAY_OF_WEEK) - 1] + " $h" else h
    }

    fun canReplay(archiveDays: Int, p: GuideProg, now: Long): Boolean =
        archiveDays > 0 && p.end <= now && p.start >= now - archiveDays * DAY && SERVER.containsMatchIn(p.serverStart)

    private val SERVER = Regex("^(\\d{4}-\\d{2}-\\d{2})[ :T](\\d{2})[:-](\\d{2})")

    /** Liga de Xtream para repetir un programa; la hora va como la da el proveedor, no como la del aparato. */
    fun replayUrl(base: String, user: String, pass: String, id: Int, p: GuideProg): String? {
        val m = SERVER.find(p.serverStart) ?: return null
        val minutes = ((p.end - p.start + 59_999) / 60_000).toInt()
        return "$base/timeshift/$user/$pass/$minutes/${m.groupValues[1]}:${m.groupValues[2]}-${m.groupValues[3]}/$id.ts"
    }
}

/**
 * Pide la guía solo de los canales que se ven, de 4 en 4, y la recuerda 10 minutos.
 * [fetch] se cambia en las pruebas.
 */
class GuideLoader(private val fetch: (Channel) -> List<GuideProg>, private val max: Int = 300) {
    private class Entry(val at: Long, val list: List<GuideProg>, val ttl: Long, val failed: Boolean = false)
    private val cache = object : LinkedHashMap<String, Entry>(64, 0.75f, true) {
        override fun removeEldestEntry(e: MutableMap.MutableEntry<String, Entry>) = size > max
    }
    private val gate = Semaphore(4)
    private fun key(ch: Channel) = "${Prefs.account.value?.let { it.base + it.user }.orEmpty()}|${ch.id}"

    fun cached(ch: Channel): List<GuideProg>? = synchronized(cache) { cache[key(ch)]?.list }

    /** La última vez no se pudo pedir (no es lo mismo que «este canal no trae guía»). */
    fun failed(ch: Channel): Boolean = synchronized(cache) { cache[key(ch)]?.failed == true }

    suspend fun load(ch: Channel, now: Long = System.currentTimeMillis()): List<GuideProg> {
        val k = key(ch)
        synchronized(cache) { cache[k] }?.let { if (now - it.at < it.ttl) return it.list }
        return gate.withPermit {
            withContext(Dispatchers.IO) {
                val e = try { Entry(now, fetch(ch), 10 * 60_000L) }
                catch (_: Exception) { Entry(now, synchronized(cache) { cache[k]?.list }.orEmpty(), RETRY, failed = true) } // un corte no borra lo que había
                synchronized(cache) { cache[k] = e }
                e.list
            }
        }
    }

    companion object {
        /** Cuánto se espera para volver a pedir lo que falló. */
        const val RETRY = 30_000L
        val default = GuideLoader({ ch -> Repo.xtream()?.guide(ch.id, ch.archiveDays > 0) ?: emptyList() })
    }
}
