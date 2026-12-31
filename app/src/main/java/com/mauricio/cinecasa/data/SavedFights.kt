package com.mauricio.cinecasa.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * Peleas guardadas en «Mi espacio». [whenMs] a las 23:59 (hora del aparato) quiere decir
 * que todavía no hay hora confirmada.
 */
data class SavedFight(val id: String, val title: String, val whenMs: Long, val image: String?, val org: String)

/** Se guardan y sincronizan igual que los equipos seguidos (ver [Library]). */
object SavedFights {
    private val _list = MutableStateFlow<List<SavedFight>>(emptyList())
    val list: StateFlow<List<SavedFight>> get() = _list

    fun has(id: String) = _list.value.any { it.id == id }

    fun add(f: SavedFight) {
        _list.value = (_list.value.filterNot { it.id == f.id } + f).sortedBy { it.whenMs }
        Library.fightChanged(f.id, f.toJson())
    }

    fun remove(id: String) {
        if (!has(id)) return
        _list.value = _list.value.filterNot { it.id == id }
        Library.fightChanged(id, null)
    }

    fun toggle(f: SavedFight) = if (has(f.id)) remove(f.id) else add(f)

    /** La fuente cambió la fecha o ya llegó la foto: se pone al día lo guardado. */
    fun update(f: SavedFight) {
        val old = _list.value.firstOrNull { it.id == f.id } ?: return
        val n = f.copy(image = f.image ?: old.image)
        if (n != old) add(n)
    }

    internal fun load(raw: String?) {
        _list.value = try {
            val a = JSONArray(raw ?: "[]")
            (0 until a.length()).mapNotNull { a.optJSONObject(it)?.toFight() }.filter { it.id.isNotBlank() }.sortedBy { it.whenMs }
        } catch (_: Exception) { emptyList() }
    }

    internal fun dump(): String = JSONArray().apply { _list.value.forEach { put(it.toJson()) } }.toString()

    internal fun applyRemote(key: String, data: JSONObject?, deleted: Boolean) {
        val rest = _list.value.filterNot { it.id == key }
        val f = if (deleted || data == null || data.optString("id").isBlank()) null else data.toFight()
        _list.value = if (f == null) rest else (rest + f).sortedBy { it.whenMs }
    }

    internal fun SavedFight.toJson(): JSONObject = JSONObject().put("id", id).put("t", title).put("w", whenMs).put("img", image ?: "").put("o", org)
    private fun JSONObject.toFight() = SavedFight(optString("id"), optString("t"), optLong("w"), optString("img").ifBlank { null }, optString("o"))
}
