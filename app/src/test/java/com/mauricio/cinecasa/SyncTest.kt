package com.mauricio.cinecasa

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.mauricio.cinecasa.data.Cloud
import com.mauricio.cinecasa.data.Library
import com.mauricio.cinecasa.data.Profile
import com.mauricio.cinecasa.data.Profiles
import com.mauricio.cinecasa.data.Repo
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Nube de mentira: guarda y contesta igual que cc_put y cc_get (sin internet). */
class NubeFalsa {
    val rows = LinkedHashMap<String, JSONObject>()
    private var n = 0
    var offline = false
    /** Se llama cuando la respuesta de un scope ya salió, antes de que la app la aplique. */
    var onGet: (String) -> Unit = {}

    private fun stamp() = "2026-01-01T00:00:00.%06d+00:00".format(++n)

    @Synchronized fun put(scope: String, kind: String, key: String, data: JSONObject?, deleted: Boolean = false) {
        rows["$scope|$kind|$key"] = JSONObject().put("scope", scope).put("kind", kind).put("key", key)
            .put("data", data ?: JSONObject.NULL).put("deleted", deleted).put("updated_at", stamp())
    }

    fun row(scope: String, kind: String, key: String) = rows["$scope|$kind|$key"]

    fun rpc(fn: String, b: JSONObject): String {
        if (offline) throw java.io.IOException("sin internet")
        return when (fn) {
            "cc_put" -> {
                val a = b.getJSONArray("p_items")
                for (i in 0 until a.length()) a.getJSONObject(i).let { put(it.getString("scope"), it.getString("kind"), it.getString("key"), it.optJSONObject("data"), it.optBoolean("deleted")) }
                "\"ok\""
            }
            "cc_get" -> {
                val sc = b.getJSONArray("p_scopes").getString(0)
                val out = synchronized(this) {
                    rows.values.filter { it.getString("scope") == sc && it.getString("updated_at") > b.getString("p_since") }
                        .sortedBy { it.getString("updated_at") }.fold(JSONArray()) { a, o -> a.put(o) }.toString()
                }
                onGet(sc)
                out
            }
            else -> "null"
        }
    }
}

/** Sincronización: cambiar de perfil no pierde nada, un aparato que vuelve no se saca solo y lo viejo no pisa lo nuevo. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SyncTest {
    private val nube = NubeFalsa()
    private val ana = Profile("ana", "Ana", admin = true, created = 1)
    private val beto = Profile("beto", "Beto", created = 2)

    @Before fun setUp() {
        Cloud.debugRpc = nube::rpc
        Repo.init(ApplicationProvider.getApplicationContext<Application>())
        Cloud.forgetHousehold()
        Profiles.signOut()
        Cloud.setHousehold("casa-de-prueba", "secreto-de-prueba")
    }

    @After fun tearDown() {
        Cloud.forgetHousehold()
        Profiles.signOut()
        // Un envío que quedó en espera no debe salir a la nube de verdad
        Cloud.debugRpc = { _, _ -> throw java.io.IOException("prueba terminada") }
    }

    private fun lista(id: Int) = JSONObject().put("kind", "movie").put("id", id).put("title", "Peli $id").put("image", "").put("added", id)
    private fun avance(id: Int, pos: Long, up: Long) = JSONObject().put("kind", "movie").put("id", id).put("sid", 0).put("t", "Peli").put("st", "")
        .put("img", "").put("pos", pos).put("dur", 6_000_000).put("up", up).put("s", 0).put("e", 0)

    @Test fun cambiarDePerfilAMediaBajadaNoPierdeNada() = runBlocking {
        nube.put("ana", "mylist", "movie:7", lista(7))
        Profiles.select(ana)
        nube.onGet = { sc -> if (sc == "ana") { nube.onGet = {}; Profiles.select(beto) } }
        Cloud.syncNow()
        assertTrue("lo de Ana no cae en Beto", Library.myList.value.isEmpty())
        Profiles.select(ana)
        Cloud.syncNow()
        assertEquals("lo de Ana se vuelve a pedir", listOf(7), Library.myList.value.map { it.id })
    }

    @Test fun siVenceElLimiteSeVuelveAPedir() = runBlocking {
        nube.put("_", "profile", "ana", ana.toJson())
        nube.onGet = { nube.onGet = {}; Thread.sleep(700) }
        withTimeoutOrNull(200) { Cloud.syncNow() }
        Cloud.syncNow()
        assertEquals(listOf("ana"), Profiles.list.value.map { it.id }.filter { it == "ana" })
    }

    @Test fun aparatoQueVuelveAUnirseNoSeSacaSolo() = runBlocking {
        // El administrador lo quita: debe salir
        nube.put("_", "device", Cloud.deviceId, null, deleted = true)
        Cloud.syncNow()
        assertTrue("quitarlo sí lo saca", Cloud.revoked.value)
        Cloud.forgetHousehold()
        assertFalse("al salir se olvida el aviso", Cloud.revoked.value)
        // Lo vuelven a agregar a la misma casa
        Cloud.setHousehold("casa-de-prueba", "secreto-de-prueba", joined = true)
        Cloud.syncNow()
        assertFalse("ya no se saca solo", Cloud.revoked.value)
        assertFalse("la nube lo tiene como activo", nube.row("_", "device", Cloud.deviceId)!!.getBoolean("deleted"))
        // Y si lo quitan otra vez, sí sale
        nube.put("_", "device", Cloud.deviceId, null, deleted = true)
        Cloud.syncNow()
        assertTrue(Cloud.revoked.value)
    }

    @Test fun avanceViejoNoPisaUnoNuevo() = runBlocking {
        Profiles.select(ana)
        // El celular vio un poco sin internet (hora 1000); la tele siguió después (hora 2000)
        Cloud.enqueue("ana", "progress", "movie:1", avance(1, 60_000, 1000))
        nube.put("ana", "progress", "movie:1", avance(1, 3_000_000, 2000))
        Cloud.syncNow()
        assertEquals(3_000_000, nube.row("ana", "progress", "movie:1")!!.getJSONObject("data").getLong("pos"))
        assertEquals(3_000_000L, Library.progressOf("movie:1")?.pos)
    }

    @Test fun avanceNuevoSiSube() = runBlocking {
        Profiles.select(ana)
        nube.put("ana", "progress", "movie:1", avance(1, 60_000, 1000))
        Library.applyRemote("progress", "movie:1", avance(1, 3_000_000, 2000), false)
        Cloud.enqueue("ana", "progress", "movie:1", avance(1, 3_000_000, 2000))
        Cloud.syncNow()
        assertEquals(3_000_000, nube.row("ana", "progress", "movie:1")!!.getJSONObject("data").getLong("pos"))
        assertEquals("lo viejo de la nube no regresa el avance", 3_000_000L, Library.progressOf("movie:1")?.pos)
    }

    @Test fun borradoViejoNoQuitaUnAvanceNuevo() = runBlocking {
        Profiles.select(ana)
        Library.applyRemote("progress", "movie:1", avance(1, 60_000, 1000), false)
        Library.clearProgress("movie:1") // sin internet: se queda en espera
        nube.put("ana", "progress", "movie:1", avance(1, 3_000_000, System.currentTimeMillis() + 60_000))
        Cloud.syncNow()
        assertFalse(nube.row("ana", "progress", "movie:1")!!.getBoolean("deleted"))
        assertEquals(3_000_000L, Library.progressOf("movie:1")?.pos)
    }

    @Test fun borradoNuevoSiQuitaElViejo() = runBlocking {
        Profiles.select(ana)
        nube.put("ana", "progress", "movie:1", avance(1, 60_000, 1000))
        Cloud.syncNow()
        Library.clearProgress("movie:1")
        Cloud.syncNow()
        assertTrue(nube.row("ana", "progress", "movie:1")!!.getBoolean("deleted"))
        assertNull(Library.progressOf("movie:1"))
    }

    /** La versión anterior bajó «fight» y «seen», los ignoró y anotó la fecha: al actualizar se piden otra vez. */
    @Test fun alActualizarSeBajaLoQueLaVersionViejaIgnoro() = runBlocking {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        nube.put("ana", "fight", "f1", JSONObject().put("id", "f1").put("t", "A vs. B").put("w", 5L).put("img", "").put("o", "UFC"))
        nube.put("ana", "seen", "movie:3", JSONObject().put("at", 9L))
        val fecha = JSONObject().put("ana", nube.row("ana", "seen", "movie:3")!!.getString("updated_at")).toString()
        Cloud.prefs.edit().putString("since", fecha).remove("syncSchema").commit()
        Library.switchTo("ana", persist = false, sync = false)
        Cloud.init(ctx)
        Profiles.select(ana)
        Cloud.syncNow()
        assertEquals(listOf("f1"), com.mauricio.cinecasa.data.SavedFights.list.value.map { it.id })
        assertTrue("movie:3" in Library.seen.value)
        // Solo una vez: después ya no se baja todo en cada arranque
        val marca = Cloud.prefs.getString("since", null)
        assertTrue(marca != null && marca.contains("ana"))
        Cloud.init(ctx)
        assertEquals(marca, Cloud.prefs.getString("since", null))
    }
}
