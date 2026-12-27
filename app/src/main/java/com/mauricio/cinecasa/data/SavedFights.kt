package com.mauricio.cinecasa.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

/** Una pelea guardada en «Mi espacio». */
data class SavedFight(val id: String, val title: String, val whenMs: Long, val image: String?, val org: String)

/** Peleas guardadas del perfil: se guardan y sincronizan igual que los equipos seguidos (tipo «fight»). */
object SavedFights {
    private val _list = MutableStateFlow<List<SavedFight>>(emptyList())
    val list: StateFlow<List<SavedFight>> get() = _list

    fun has(id: String) = _list.value.any { it.id == id }

    /** Agrega o actualiza (si cambió la fecha o la foto). */
    fun add(f: SavedFight) {
        _list.value = sorted(_list.value.filterNot { it.id == f.id } + f)
        Library.fightChanged(f.id, f.toJson())
    }

    fun remove(id: String) {
        if (!has(id)) return
        _list.value = _list.value.filterNot { it.id == id }
        Library.fightChanged(id, null)
    }

    fun toggle(f: SavedFight) = if (has(f.id)) remove(f.id) else add(f)

    private fun sorted(l: List<SavedFight>) = l.sortedBy { it.whenMs }

    internal fun load(raw: String?) {
        _list.value = try {
            val a = JSONArray(raw ?: "[]")
            sorted((0 until a.length()).mapNotNull { a.optJSONObject(it)?.let(::from) })
        } catch (_: Exception) { emptyList() }
    }

    internal fun dump(): String = JSONArray().apply { _list.value.forEach { put(it.toJson()) } }.toString()

    internal fun applyRemote(key: String, data: JSONObject?, deleted: Boolean) {
        val rest = _list.value.filterNot { it.id == key }
        val f = if (deleted || data == null) null else from(data)
        _list.value = if (f == null) rest else sorted(rest + f)
    }

    internal fun SavedFight.toJson(): JSONObject = JSONObject().put("id", id).put("title", title).put("when", whenMs).put("image", image ?: "").put("org", org)

    private fun from(o: JSONObject): SavedFight? {
        val id = o.optString("id").ifBlank { return null }
        return SavedFight(id, o.optString("title"), o.optLong("when"), o.optString("image").ifBlank { null }, o.optString("org"))
    }
}
