package com.mauricio.cinecasa.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.layout.size
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.mauricio.cinecasa.data.Account
import com.mauricio.cinecasa.data.Prefs
import com.mauricio.cinecasa.data.Repo
import com.mauricio.cinecasa.data.Xtream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun LoginScreen(onPair: () -> Unit = {}) {
    var server by remember { mutableStateOf("") }
    var user by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    var detail by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val first = remember { FocusRequester() }
    val userFr = remember { FocusRequester() }
    val passFr = remember { FocusRequester() }
    // Servidor que puso el vendedor en el Centro de control: el cliente solo escribe usuario y contraseña
    val vendorSrv by com.mauricio.cinecasa.data.License.server.collectAsState()
    val vendorList by com.mauricio.cinecasa.data.License.servers.collectAsState()
    var custom by remember { mutableStateOf(false) }
    var pick by remember { mutableStateOf<com.mauricio.cinecasa.data.License.Server?>(null) }
    LaunchedEffect(Unit) { runCatching { com.mauricio.cinecasa.data.License.loadServer() } }
    val chosen = if (custom) null else (pick ?: vendorSrv)
    val useVendor = chosen != null

    fun submit(demo: Boolean = false, typed: String? = null) {
        val own = demo || typed != null
        val srvUrl = typed ?: if (useVendor && !demo) chosen!!.url else server
        if (srvUrl.isBlank() || user.isBlank() || pass.isBlank()) { error = if (useVendor) "Escribe tu usuario y contraseña." else "Llena los tres datos."; detail = ""; return }
        busy = true; error = ""; detail = ""
        val vendor = useVendor && !own
        scope.launch {
            val acc = Account(srvUrl.trim(), user.trim(), pass.trim())
            val result = withContext(Dispatchers.IO) { runCatching { Xtream.Login.login(acc) } }
            busy = false
            result.onSuccess { (okAcc, info) ->
                Prefs.serverFormats = info.formats
                Repo.clearAll()
                Prefs.setAccount(okAcc, vendor = vendor)
            }.onFailure { e ->
                if (e is Xtream.Login.LoginException) { error = e.title; detail = e.detail }
                else { error = "No se pudo conectar con el servidor."; detail = "${e.javaClass.simpleName}: ${e.message}" }
            }
        }
    }

    Box(
        Modifier.fillMaxSize().background(Brush.radialGradient(listOf(C.Panel2, C.Bg), radius = 1400f)),
        contentAlignment = Alignment.Center,
    ) {
        AdaptivePane(56.dp) {
            Column(Modifier.paneWidth(300.dp)) {
                Text("CineCasa", color = C.Hi, fontSize = 40.sp, fontWeight = FontWeight.Black)
                Spacer(Modifier.height(10.dp))
                if (DeviceUi.isTv) {
                    PhoneSetup(known = useVendor) { s, u, p ->
                        user = u; pass = p
                        if (s.isNotBlank() && (!useVendor || s.trim() != chosen?.url)) { custom = true; server = s; submit(typed = s) } else submit()
                    }
                } else {
                    Text(if (useVendor) "Escribe el usuario y la contraseña que te dio tu proveedor. Solo se guardan en este aparato." else "Escribe los datos que te dio tu proveedor. Solo se guardan en este aparato.", color = C.Mid, fontSize = 15.sp)
                }
            }
            Column(
                Modifier.paneWidth(420.dp).background(C.Panel, RoundedCornerShape(18.dp)).padding(28.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (useVendor) {
                    Column(Modifier.fillMaxWidth().background(C.Panel2, RoundedCornerShape(12.dp)).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Servidor: ${chosen!!.name}", color = C.Hi, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        Text("Ya viene puesto por quien te vendió CineCasa.", color = C.Low, fontSize = 12.sp)
                        if (vendorList.size > 1) Wrap {
                            vendorList.forEach { v -> Pill(v.name, v.id == chosen.id, { pick = v }) }
                        }
                        Pill("Usar otro servidor", false, { custom = true; server = "" })
                    }
                } else {
                    TvTextField(server, { server = it }, "Servidor (ej. http://servidor.com:8080)", Modifier.fillMaxWidth(),
                        keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next, leading = Icons.Filled.Dns, boxRequester = first,
                        onImeAction = { runCatching { userFr.requestFocus() } })
                    if (vendorSrv != null) Pill("Usar el servidor de mi vendedor (${vendorSrv!!.name})", false, { custom = false; pick = null })
                }
                TvTextField(user, { user = it }, "Usuario", Modifier.fillMaxWidth(), imeAction = ImeAction.Next,
                    leading = Icons.Filled.Person, boxRequester = if (useVendor) first else userFr, onImeAction = { runCatching { passFr.requestFocus() } })
                TvTextField(pass, { pass = it }, "Contraseña", Modifier.fillMaxWidth(), keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Go,
                    leading = Icons.Filled.Lock, boxRequester = passFr, onImeAction = { submit() })
                if (error.isNotEmpty()) Text(error, color = C.Accent, fontSize = 13.sp)
                if (detail.isNotEmpty()) {
                    var showDetail by remember { mutableStateOf(false) }
                    if (showDetail) Text("Detalle técnico:\n$detail", color = C.Low, fontSize = 12.sp, lineHeight = 15.sp)
                    else Pill("Ver detalle técnico", false, { showDetail = true })
                }
                Spacer(Modifier.height(4.dp))
                if (busy) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Spinner(size = 28.dp); Text("Conectando…", color = C.Mid, fontSize = 14.sp)
                } else ActionButton("Entrar", { submit() }, Modifier.fillMaxWidth(), primary = true)
                ActionButton("Tengo CineCasa en otro aparato", onPair, Modifier.fillMaxWidth())
                ActionButton("Ver demostración", {
                    custom = true; server = "https://wnwecaapchcfhcljsvli.supabase.co/functions/v1/demo"; user = "demo"; pass = "demo"; submit(demo = true)
                }, Modifier.fillMaxWidth())
            }
        }
    }
    LaunchedEffect(useVendor) { kotlinx.coroutines.delay(60); runCatching { first.requestFocus() } }
}


/** En la tele: QR para escribir los datos desde el celular (sin batallar con el control). */
@Composable
private fun PhoneSetup(known: Boolean, onData: (String, String, String) -> Unit) {
    var code by remember { mutableStateOf<String?>(null) }
    var failed by remember { mutableStateOf(false) }
    var offer by remember { mutableStateOf<com.mauricio.cinecasa.data.Cloud.PairOffer?>(null) }
    val send by androidx.compose.runtime.rememberUpdatedState(onData)
    // Al mismo tiempo: si un celular de la casa ya tiene CineCasa, puede aprobar esta tele con el mismo QR
    LaunchedEffect(Unit) {
        while (true) {
            val o = com.mauricio.cinecasa.data.Cloud.pairRequest()
            if (o == null) { kotlinx.coroutines.delay(10_000); continue }
            offer = o
            val until = System.currentTimeMillis() + 14 * 60_000
            while (System.currentTimeMillis() < until) {
                kotlinx.coroutines.delay(3_000)
                val p = com.mauricio.cinecasa.data.Cloud.pairPoll(o) ?: continue
                finishPair(p) {}
                return@LaunchedEffect
            }
        }
    }
    LaunchedEffect(Unit) {
        while (true) {
            val tp = com.mauricio.cinecasa.data.Cloud.pairNew()
            if (tp == null) { failed = true; kotlinx.coroutines.delay(10_000); continue }
            failed = false; code = tp.code
            val until = System.currentTimeMillis() + 14 * 60_000
            var done = false
            while (System.currentTimeMillis() < until && !done) {
                kotlinx.coroutines.delay(3_000)
                val r = com.mauricio.cinecasa.data.Cloud.pairGet(tp) ?: continue
                when (r.optString("status")) {
                    "ok" -> {
                        // Si venía un dato mal escrito, el cliente lo corrige y lo manda otra vez: hace falta un código nuevo.
                        // Si entró bien, esta pantalla se va sola y aquí se cancela.
                        done = true; code = null
                        send(r.optString("server"), r.optString("user"), r.optString("pass"))
                    }
                    "expired" -> break
                }
            }
        }
    }
    Text("Escanea con tu celular", color = C.Hi, fontSize = 18.sp, fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(4.dp))
    Text(if (known) "Si ya usas CineCasa en tu celular, la tele se agrega sola a tu cuenta. Si no, escribe ahí tu usuario y contraseña (la liga del servidor ya está puesta)." else "Si ya usas CineCasa en tu celular, la tele se agrega sola a tu cuenta. Si no, escribe ahí los datos de tu proveedor.", color = C.Mid, fontSize = 14.sp)
    Spacer(Modifier.height(12.dp))
    val c = code
    if (c != null) {
        val url = "https://msantos4321-bit.github.io/reproductor-tv/tv/?c=$c" + (offer?.code?.let { "&p=$it" } ?: "") + (if (known) "&k=1" else "")
        val bmp = remember(url) { qrBitmap(url, 480) }
        Box(Modifier.size(190.dp).background(androidx.compose.ui.graphics.Color.White, RoundedCornerShape(14.dp)).padding(10.dp)) {
            androidx.compose.foundation.Image(bmp.asImageBitmap(), "Código QR", Modifier.fillMaxSize())
        }
        Spacer(Modifier.height(10.dp))
        Text("O entra a msantos4321-bit.github.io/reproductor-tv/tv", color = C.Low, fontSize = 12.sp)
        Text("y escribe el código  ${c.chunked(3).joinToString(" ")}", color = C.Hi, fontSize = 20.sp, fontWeight = FontWeight.Bold)
    } else Text(if (failed) "Sin conexión para el QR. Escribe tus datos a la derecha." else "Preparando el código…", color = C.Low, fontSize = 13.sp)
    Spacer(Modifier.height(10.dp))
    Text("También puedes escribirlos aquí con el control.", color = C.Low, fontSize = 12.sp)
}
