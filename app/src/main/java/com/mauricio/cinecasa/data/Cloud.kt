package com.mauricio.cinecasa.data

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID

/**
 * Nube de CineCasa (Supabase): guarda perfiles y lo de cada perfil para que se vea igual en todos los aparatos.
 * Todo va protegido con el "secreto del hogar", que solo tienen los aparatos emparejados.
 * Si no hay internet, los cambios esperan en una cola y se suben después.
 */
object Cloud {
    private const val URL = "https://wnwecaapchcfhcljsvli.supabase.co/rest/v1/rpc/"
    private const val KEY = "sb_publishable_vnkSLd5EzN53_LBv76YxUA_QRo2u8ok"

    /** Sube uno cada vez que se agrega un tipo de dato que las versiones anteriores ignoran. */
    private const val SCHEMA = 2

    private lateinit var sp: SharedPreferences
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO + kotlinx.coroutines.CoroutineExceptionHandler { _, e -> android.util.Log.w("CineCasa", "error en segundo plano", e) })
    private val mutex = Mutex()
    private val syncMutex = Mutex()
    /** Hubo un corte (o la app acaba de abrir): antes de subir hay que ver si la nube tiene algo más nuevo. */
    @Volatile private var pullFirst = true
    private val outbox = LinkedHashMap<String, JSONObject>()
    private var flushJob: Job? = null
    private var loopJob: Job? = null

    private val _online = MutableStateFlow(false)
    val online: StateFlow<Boolean> get() = _online

    /** Se dispara cuando el administrador quitó este aparato. */
    private val _revoked = MutableStateFlow(false)
    val revoked: StateFlow<Boolean> get() = _revoked

    internal val prefs: SharedPreferences get() = sp

    /** Huella del aparato que sobrevive a desinstalar (Android la da por app y aparato). */
    var hardwareId: String = ""
        private set

    fun init(ctx: Context) {
        sp = ctx.getSharedPreferences("cloud", Context.MODE_PRIVATE)
        hardwareId = try {
            val raw = android.provider.Settings.Secure.getString(ctx.contentResolver, android.provider.Settings.Secure.ANDROID_ID).orEmpty()
            if (raw.isBlank()) "" else java.security.MessageDigest.getInstance("SHA-256").digest("cinecasa:$raw".toByteArray()).joinToString("") { "%02x".format(it) }
        } catch (_: Exception) { "" }
        // El mismo aparato conserva su identidad aunque se desinstale la app
        if (deviceId.isBlank()) sp.edit().putString("deviceId", hardwareId.take(32).ifBlank { UUID.randomUUID().toString() }).apply()

        // Una versión que no conocía «fight» y «seen» los bajó, los ignoró y anotó la fecha: se baja todo otra vez, una sola vez.
        // Al abrir la app siempre se baja antes de subir (pullFirst), así que lo viejo no pisa nada.
        if (sp.getInt("syncSchema", 1) < SCHEMA) sp.edit().remove("since").putInt("syncSchema", SCHEMA).apply()

        try {
            val a = JSONArray(sp.getString("outbox", "[]"))
            for (i in 0 until a.length()) a.optJSONObject(i)?.let { outbox[itemKey(it)] = it }
        } catch (_: Exception) {}
    }

    val householdId: String get() = sp.getString("hhId", "") ?: ""
    val householdSecret: String get() = sp.getString("hhSecret", "") ?: ""
    val deviceId: String get() = sp.getString("deviceId", "") ?: ""
    var deviceName: String
        get() = sp.getString("deviceName", "")?.ifBlank { null } ?: (Build.MODEL ?: "Aparato")
        set(v) { sp.edit().putString("deviceName", v.trim()).apply(); registerDevice() }
    val hasHousehold: Boolean get() = householdId.isNotBlank() && householdSecret.isNotBlank()

    /** joined = este aparato se unió a un hogar que ya existía (sus perfiles vienen de la nube). */
    fun setHousehold(id: String, secret: String, joined: Boolean = false) {
        sp.edit().putString("hhId", id).putString("hhSecret", secret).remove("since")
            .putBoolean("hhJoined", joined).putBoolean("hhAnnounce", joined).apply()
        _revoked.value = false
    }

    /** Al volver a una casa, la nube aún puede tener a este aparato como «quitado»: primero hay que avisar que regresó. */
    private var mustAnnounce: Boolean
        get() = sp.getBoolean("hhAnnounce", false)
        set(v) = sp.edit().putBoolean("hhAnnounce", v).apply()

    /** Se unió a un hogar y todavía no ha bajado sus perfiles. */
    var joinedPending: Boolean
        get() = sp.getBoolean("hhJoined", false)
        set(v) = sp.edit().putBoolean("hhJoined", v).apply()

    fun forgetHousehold() {
        sp.edit().remove("hhId").remove("hhSecret").remove("since").remove("outbox").apply()
        synchronized(outbox) { outbox.clear() }
        _revoked.value = false
    }

    fun sha(s: String): String = MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

    private fun randomSecret(): String {
        val b = ByteArray(24); SecureRandom().nextBytes(b)
        return android.util.Base64.encodeToString(b, android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP or android.util.Base64.NO_PADDING)
    }

    // ---------------- Llamadas ----------------
    /** Envía el motivo de un cierre inesperado para poder corregirlo. */
    fun reportCrash(text: String): Boolean = try {
        rpc("cc_crash", JSONObject().put("p_device", deviceId).put("p_text", clean(text))); true
    } catch (_: Throwable) { false }

    /** Quita usuario y contraseña del proveedor de cualquier texto que se mande a la nube. */
    fun clean(t: String): String = t
        .replace(Regex("/(live|movie|series|timeshift)/[^/\\s]+/[^/\\s]+/"), "/$1/***/***/")
        .replace(Regex("(username|password)=[^&\\s\"]*", RegexOption.IGNORE_CASE), "$1=***")

    /** Solo para pruebas: contesta en lugar de la nube. */
    @Volatile internal var debugRpc: ((String, JSONObject) -> String)? = null

    private fun rpc(fn: String, body: JSONObject): String {
        debugRpc?.let { return it(fn, body) }
        val req = Request.Builder().url(URL + fn)
            .header("apikey", KEY)
            .header("Content-Type", "application/json")
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()
        Net.quick.newCall(req).execute().use { r ->
            val t = r.body?.string().orEmpty()
            if (!r.isSuccessful) throw java.io.IOException("Nube ${r.code}: ${t.take(120)}")
            return t
        }
    }

    /** Crea el hogar la primera vez (un aparato). */
    suspend fun ensureHousehold(): Boolean = withContext(Dispatchers.IO) {
        if (hasHousehold) return@withContext true
        try {
            val s = randomSecret()
            val id = rpc("cc_create_household", JSONObject().put("p_s", s)).trim().trim('"')
            if (id.length < 30) return@withContext false
            setHousehold(id, s)
            _online.value = true
            true
        } catch (e: Exception) { _online.value = false; false }
    }

    // ---------------- Subir cambios ----------------
    private fun itemKey(o: JSONObject) = o.optString("scope") + "|" + o.optString("kind") + "|" + o.optString("key")

    fun enqueue(scope: String, kind: String, key: String, data: JSONObject?, deleted: Boolean = false) {
        val o = JSONObject().put("scope", scope).put("kind", kind).put("key", key).put("deleted", deleted)
        if (data != null) o.put("data", data)
        synchronized(outbox) {
            outbox[itemKey(o)] = o
            persistOutbox()
        }
        scheduleFlush()
    }

    private fun persistOutbox() {
        val a = JSONArray(); outbox.values.forEach { a.put(it) }
        sp.edit().putString("outbox", a.toString()).apply()
    }

    private fun scheduleFlush(delayMs: Long = 3000) {
        flushJob?.cancel()
        flushJob = io.launch { delay(delayMs); if (pullFirst && hasHousehold) syncNow() else flush() }
    }

    suspend fun flush(): Boolean = mutex.withLock {
        if (!hasHousehold) return false
        val batch = synchronized(outbox) { outbox.values.toList() }
        if (batch.isEmpty()) return true
        return withContext(Dispatchers.IO) {
            try {
                val arr = JSONArray(); batch.take(300).forEach { arr.put(it) }
                rpc("cc_put", JSONObject().put("p_h", householdId).put("p_s", householdSecret).put("p_items", arr))
                synchronized(outbox) {
                    batch.take(300).forEach { sent -> if (outbox[itemKey(sent)]?.toString() == sent.toString()) outbox.remove(itemKey(sent)) }
                    persistOutbox()
                }
                _online.value = true
                true
            } catch (e: Exception) { _online.value = false; pullFirst = true; false }
        }
    }

    // ---------------- Bajar cambios ----------------
    private fun since(scope: String): String = try { JSONObject(sp.getString("since", "{}") ?: "{}").optString(scope, "1970-01-01T00:00:00Z") } catch (_: Exception) { "1970-01-01T00:00:00Z" }
    private fun setSince(scope: String, ts: String) {
        val o = try { JSONObject(sp.getString("since", "{}") ?: "{}") } catch (_: Exception) { JSONObject() }
        sp.edit().putString("since", o.put(scope, ts).toString()).apply()
    }
    fun resetSince(scope: String) { setSince(scope, "1970-01-01T00:00:00Z") }

    /** Lo que llegó de la nube y hasta qué fecha cubre. La fecha se guarda DESPUÉS de aplicar los cambios. */
    class Pulled(val items: List<JSONObject>, val upTo: String?)

    /** Trae los cambios de un "scope" (el hogar '_' o un perfil). */
    suspend fun pull(scope: String): Pulled? = withContext(Dispatchers.IO) {
        if (!hasHousehold) return@withContext null
        try {
            val body = JSONObject().put("p_h", householdId).put("p_s", householdSecret)
                .put("p_since", since(scope)).put("p_scopes", JSONArray().put(scope))
            val a = JSONArray(rpc("cc_get", body))
            val out = (0 until a.length()).mapNotNull { a.optJSONObject(it) }
            _online.value = true
            Pulled(out, out.lastOrNull()?.optString("updated_at")?.takeIf { it.isNotBlank() })
        } catch (e: Exception) { _online.value = false; null }
    }

    suspend fun wipeScope(scope: String) = withContext(Dispatchers.IO) {
        try { rpc("cc_wipe_scope", JSONObject().put("p_h", householdId).put("p_s", householdSecret).put("p_scope", scope)) } catch (_: Exception) {}
    }

    /** Avisa a la nube que este aparato está activo (al volver a unirse a una casa). */
    private suspend fun announce(): Boolean = withContext(Dispatchers.IO) {
        try {
            rpc("cc_put", JSONObject().put("p_h", householdId).put("p_s", householdSecret).put("p_items", JSONArray().put(deviceItem())))
            mustAnnounce = false
            true
        } catch (e: Exception) { _online.value = false; false }
    }

    /** Fecha (ms) de un avance que viene de la nube; los borrados de versiones anteriores solo traen la del servidor. */
    private fun changedAt(o: JSONObject): Long {
        o.optJSONObject("data")?.optLong("up")?.takeIf { it > 0 }?.let { return it }
        return try {
            java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US)
                .apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }.parse(o.optString("updated_at").take(19))?.time ?: 0L
        } catch (_: Exception) { 0L }
    }

    /**
     * ¿Se aplica este cambio de la nube? Si aquí hay uno sin subir de lo mismo, manda el de aquí,
     * salvo que sea un avance de reproducción más viejo: ese se quita de la cola para no pisar el nuevo.
     */
    private fun remoteWins(o: JSONObject): Boolean = synchronized(outbox) {
        val k = itemKey(o)
        val mine = outbox[k] ?: return true
        if (o.optString("kind") != "progress") return false
        if (changedAt(o) <= (mine.optJSONObject("data")?.optLong("up") ?: 0L)) return false
        outbox.remove(k)
        persistOutbox()
        true
    }

    /**
     * Sincroniza: baja lo del hogar y del perfil activo, y luego sube lo pendiente.
     * Primero se baja para que un aparato que estuvo sin internet no pise lo nuevo con lo viejo.
     */
    suspend fun syncNow() {
        if (!hasHousehold && !ensureHousehold()) return
        syncMutex.withLock {
            if (mustAnnounce && !announce()) return
            val home = householdId
            val gen = Library.generation
            val cur = Profiles.current.value?.takeIf { !it.guest }

            val shared = pull("_") ?: return
            // Lo que ya llegó se aplica completo aunque la pantalla que lo pidió se haya cerrado
            withContext(NonCancellable) {
                if (householdId != home) return@withContext
                shared.items.forEach { o ->
                    val kind = o.optString("kind"); val key = o.optString("key"); val del = o.optBoolean("deleted")
                    if (kind == "device" && key == deviceId && del) { _revoked.value = true; return@forEach }
                    if (!remoteWins(o)) return@forEach
                    when (kind) {
                        "profile" -> Profiles.applyRemote(key, o.optJSONObject("data"), del)
                        "device" -> Devices.applyRemote(key, o.optJSONObject("data"), del)
                        "pick" -> Quiniela.applyRemote(key, o.optJSONObject("data"), del)
                    }
                }
                if (!_revoked.value) shared.upTo?.let { setSince("_", it) }
            }
            if (_revoked.value || householdId != home) return

            if (cur != null) {
                val mine = pull(cur.id) ?: return
                withContext(NonCancellable) {
                    // Si cambió el perfil mientras bajaba, no se guarda la fecha: se vuelve a pedir la próxima vez
                    val all = mine.items.all { o -> Library.applyRemoteIf(gen, cur.id) { if (remoteWins(o)) Library.applyRemote(o.optString("kind"), o.optString("key"), o.optJSONObject("data"), o.optBoolean("deleted")) } }
                    if (all) Library.applyRemoteIf(gen, cur.id) { mine.upTo?.let { setSince(cur.id, it) } }
                }
            }
            // Avances en espera de otro perfil: solo se revisa cuál es más nuevo, sin aplicar nada
            val others = synchronized(outbox) { outbox.values.filter { it.optString("kind") == "progress" }.map { it.optString("scope") }.toSet() } - setOfNotNull(cur?.id)
            for (s in others) (pull(s) ?: return).items.forEach { if (it.optString("kind") == "progress") remoteWins(it) }
            pullFirst = false
        }
        flush()
    }

    /** Ciclo en segundo plano mientras la app está abierta. */
    fun startLoop() {
        if (loopJob?.isActive == true) return
        loopJob = io.launch {
            registerDevice()
            var n = 0
            while (true) {
                try { syncNow() } catch (_: Exception) {}
                // Cada 3 minutos: así un aparato quitado deja de funcionar pronto y el panel sabe si está en uso
                if (n++ % 4 == 0) try { License.verify(quiet = true) } catch (_: Exception) {}
                delay(45_000)
            }
        }
    }

    private fun deviceItem() = JSONObject().put("scope", "_").put("kind", "device").put("key", deviceId).put("deleted", false).put("data", deviceData())

    private fun deviceData() = JSONObject().put("name", deviceName).put("model", Build.MODEL ?: "").put("seen", System.currentTimeMillis())
        .put("version", com.mauricio.cinecasa.BuildConfig.VERSION_NAME)

    fun registerDevice() {
        if (!::sp.isInitialized) return
        enqueue("_", "device", deviceId, deviceData())
    }

    fun removeDevice(id: String) = enqueue("_", "device", id, null, true)

    // ---------------- Licencias ----------------
    /** true/false, o null si no se pudo preguntar (sin internet). */
    suspend fun isOwner(): Boolean? = withContext(Dispatchers.IO) {
        if (!hasHousehold) return@withContext false
        try { rpc("cc_is_owner", JSONObject().put("p_h", householdId).put("p_s", householdSecret)).trim() == "true" } catch (_: Exception) { null }
    }

    suspend fun licActivate(code: String): String? = withContext(Dispatchers.IO) {
        try { rpc("cc_lic_activate2", JSONObject().put("p_code", code).put("p_device", deviceId).put("p_name", deviceName).put("p_fp", hardwareId)).trim().trim('"') } catch (_: Exception) { null }
    }


    /** Prueba gratis automática: el servidor crea el código y activa este aparato. */
    suspend fun trialAuto(ref: String): JSONObject? = withContext(Dispatchers.IO) {
        try { JSONObject(rpc("cc_trial_auto", JSONObject().put("p_device", deviceId).put("p_name", deviceName).put("p_fp", hardwareId).put("p_ref", ref.trim().uppercase()))) } catch (_: Exception) { null }
    }

    /** Configurar la tele desde el celular: código de 6 números para el QR, protegido con una llave que solo conoce esta tele. */
    data class TvPair(val code: String, val token: String)
    suspend fun pairNew(): TvPair? = withContext(Dispatchers.IO) {
        val token = randomSecret()
        try {
            rpc("cc_pair_new2", JSONObject().put("p_token", token)).trim().trim('"').takeIf { it.length == 6 }?.let { TvPair(it, token) }
        } catch (_: Exception) {
            // Si la nube aún no tiene la función nueva, la de siempre
            try { rpc("cc_pair_new", JSONObject()).trim().trim('"').takeIf { it.length == 6 }?.let { TvPair(it, "") } } catch (_: Exception) { null }
        }
    }

    /** Revisa si el celular ya mandó servidor/usuario/contraseña para ese código. */
    suspend fun pairGet(p: TvPair): JSONObject? = withContext(Dispatchers.IO) {
        try {
            if (p.token.isEmpty()) JSONObject(rpc("cc_pair_get", JSONObject().put("p_code", p.code)))
            else JSONObject(rpc("cc_pair_get2", JSONObject().put("p_code", p.code).put("p_token", p.token)))
        } catch (_: Exception) { null }
    }

    /** A quién pagar y escribir, aunque el código esté vencido o este aparato se haya quitado. */
    suspend fun licHelp(code: String): JSONObject? = withContext(Dispatchers.IO) {
        try { jsonOrNull(rpc("cc_lic_help", JSONObject().put("p_code", code).put("p_device", deviceId))) } catch (_: Exception) { null }
    }

    /** WhatsApp, liga de pago y precio generales (para quien no tiene código). */
    suspend fun salesContact(): JSONObject? = withContext(Dispatchers.IO) {
        try { jsonOrNull(rpc("cc_sales_contact", JSONObject())) } catch (_: Exception) { null }
    }

    /** Registra quién recomendó a este cliente. */
    suspend fun setRef(code: String, ref: String): String? = withContext(Dispatchers.IO) {
        try { rpc("cc_lic_set_ref", JSONObject().put("p_code", code).put("p_device", deviceId).put("p_ref", ref.trim().uppercase())).trim().trim('"') } catch (_: Exception) { null }
    }

    /** Enlace de un solo uso para entrar al Centro de control (solo el hogar dueño). */
    suspend fun mgrLink(): String? = withContext(Dispatchers.IO) {
        try { rpc("cc_mgr_link", JSONObject().put("p_h", householdId).put("p_s", householdSecret)).trim().trim('"').takeIf { it.length >= 20 } } catch (_: Exception) { null }
    }

    /** Tipo de activación, vencimiento y quién la vendió (para Ajustes). */
    suspend fun licInfo(code: String): JSONObject? = withContext(Dispatchers.IO) {
        try { rpc("cc_lic_info", JSONObject().put("p_code", code).put("p_device", deviceId)).trim().let { if (it.isEmpty() || it == "null") null else JSONObject(it) } } catch (_: Exception) { null }
    }

    suspend fun licCheck(code: String): String? = withContext(Dispatchers.IO) {
        try { rpc("cc_lic_check", JSONObject().put("p_code", code).put("p_device", deviceId)).trim().trim('"') } catch (_: Exception) { null }
    }

    /**
     * Revisión periódica: estado de la activación + servidor (liga) que puso el vendedor.
     * Avisa si se está reproduciendo (sin decir qué) para que el panel muestre «en uso ahora».
     */
    suspend fun licPing(code: String, playing: Boolean): JSONObject? = withContext(Dispatchers.IO) {
        try {
            JSONObject(rpc("cc_lic_ping", JSONObject().put("p_code", code).put("p_device", deviceId).put("p_playing", playing)
                .put("p_model", listOf(Build.MANUFACTURER, Build.MODEL).filterNotNull().distinct().joinToString(" ").take(60))
                .put("p_version", com.mauricio.cinecasa.BuildConfig.VERSION_NAME)))
        } catch (_: Exception) {
            // Si la nube aún no tiene la función nueva, la revisión de siempre
            try { rpc("cc_lic_check", JSONObject().put("p_code", code).put("p_device", deviceId)).trim().trim('"').let { JSONObject().put("status", it) } } catch (_: Exception) { null }
        }
    }

    private fun jsonOrNull(t: String): JSONObject? = t.trim().let { if (it.isEmpty() || it == "null") null else JSONObject(it) }

    /** Servidor del vendedor para la pantalla de entrar (cliente con código). */
    suspend fun licServer(code: String): JSONObject? = withContext(Dispatchers.IO) {
        try { jsonOrNull(rpc("cc_lic_server", JSONObject().put("p_code", code).put("p_device", deviceId))) } catch (_: Exception) { null }
    }

    /** Servidor por defecto del dueño (sus aparatos no tienen código). */
    suspend fun ownerServer(): JSONObject? = withContext(Dispatchers.IO) {
        if (!hasHousehold) return@withContext null
        try { jsonOrNull(rpc("cc_owner_server", JSONObject().put("p_h", householdId).put("p_s", householdSecret))) } catch (_: Exception) { null }
    }

    /** «Mis aparatos»: los aparatos activados con el mismo código. */
    suspend fun licDevices(code: String): JSONObject? = withContext(Dispatchers.IO) {
        try { jsonOrNull(rpc("cc_lic_devices", JSONObject().put("p_code", code).put("p_device", deviceId))) } catch (_: Exception) { null }
    }

    suspend fun licDeviceRemove(code: String, key: String): String? = withContext(Dispatchers.IO) {
        try { rpc("cc_lic_device_remove", JSONObject().put("p_code", code).put("p_device", deviceId).put("p_key", key)).trim().trim('"') } catch (_: Exception) { null }
    }

    suspend fun licDeviceAllow(code: String, key: String): String? = withContext(Dispatchers.IO) {
        try { rpc("cc_lic_device_allow", JSONObject().put("p_code", code).put("p_device", deviceId).put("p_key", key)).trim().trim('"') } catch (_: Exception) { null }
    }

    suspend fun licDeviceRename(code: String, key: String, name: String): String? = withContext(Dispatchers.IO) {
        try { rpc("cc_lic_device_rename", JSONObject().put("p_code", code).put("p_device", deviceId).put("p_key", key).put("p_name", name.trim())).trim().trim('"') } catch (_: Exception) { null }
    }

    /** Llave corta del aparato (la misma que calcula la nube) para reconocerlo en las listas. */
    fun deviceKey(id: String = deviceId): String =
        MessageDigest.getInstance("MD5").digest(id.toByteArray()).joinToString("") { "%02x".format(it) }.take(10)

    suspend fun licCreate(note: String, devices: Int): String? = withContext(Dispatchers.IO) {
        try { rpc("cc_lic_create", JSONObject().put("p_h", householdId).put("p_s", householdSecret).put("p_note", note).put("p_devices", devices)).trim().trim('"') } catch (_: Exception) { null }
    }

    suspend fun licList(): JSONArray? = withContext(Dispatchers.IO) {
        try { JSONArray(rpc("cc_lic_list", JSONObject().put("p_h", householdId).put("p_s", householdSecret))) } catch (_: Exception) { null }
    }

    suspend fun licSet(code: String, revoked: Boolean, reset: Boolean): Boolean = withContext(Dispatchers.IO) {
        try { rpc("cc_lic_set", JSONObject().put("p_h", householdId).put("p_s", householdSecret).put("p_code", code).put("p_revoked", revoked).put("p_reset", reset)); true } catch (_: Exception) { false }
    }

    // ---------------- Emparejar aparatos ----------------
    data class PairOffer(val code: String, val token: String)

    /** La tele nueva pide un código de 6 números. */
    suspend fun pairRequest(): PairOffer? = withContext(Dispatchers.IO) {
        repeat(4) {
            val code = (100000 + SecureRandom().nextInt(900000)).toString()
            val token = randomSecret()
            try {
                rpc("cc_pair_request", JSONObject().put("p_code", code).put("p_token", token))
                return@withContext PairOffer(code, token)
            } catch (_: Exception) {}
        }
        null
    }

    /** La tele nueva pregunta si ya la aprobaron. Devuelve los datos cuando llegan. */
    suspend fun pairPoll(o: PairOffer): JSONObject? = withContext(Dispatchers.IO) {
        try {
            val t = rpc("cc_pair_poll", JSONObject().put("p_code", o.code).put("p_token", o.token)).trim()
            if (t == "null" || t.isBlank()) null else JSONObject(t)
        } catch (_: Exception) { null }
    }

    /** Un aparato ya configurado aprueba el código y le manda cuenta + hogar. */
    suspend fun pairApprove(code: String): Boolean = withContext(Dispatchers.IO) {
        val acc = Prefs.account.value ?: return@withContext false
        if (!hasHousehold && !ensureHousehold()) return@withContext false
        try {
            val payload = JSONObject()
                .put("server", acc.server).put("user", acc.user).put("pass", acc.pass).put("ua", Net.UA)
                .put("hh", householdId).put("hs", householdSecret).put("lic", License.code)
            rpc("cc_pair_approve", JSONObject().put("p_h", householdId).put("p_s", householdSecret)
                .put("p_code", code.trim()).put("p_payload", payload)).trim() == "true"
        } catch (_: Exception) { false }
    }
}

/** Lista de aparatos del hogar (solo la ve el administrador). */
object Devices {
    data class Device(val id: String, val name: String, val model: String, val seen: Long, val version: String)

    private val _list = MutableStateFlow<Map<String, Device>>(emptyMap())
    val list: StateFlow<Map<String, Device>> get() = _list

    fun applyRemote(key: String, d: JSONObject?, deleted: Boolean) {
        _list.value = if (deleted || d == null) _list.value - key
        else _list.value + (key to Device(key, d.optString("name"), d.optString("model"), d.optLong("seen"), d.optString("version")))
    }
}
