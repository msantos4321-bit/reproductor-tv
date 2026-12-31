' Cuenta: activación, prueba, licencia, vencido, inicio de sesión, emparejar con QR.
' Es el mismo código de la 1.4 (solo se movió de archivo).
' ---------------- flujo ----------------
' Orden: 1) activación (código o prueba)  2) usuario y contraseña (la liga la pone el vendedor)  3) inicio
sub start()
    if m.code = "" and not m.owner then
        hh = rget("hh") : hs = rget("hs")
        if hh <> "" and hs <> "" and not m.ownerAsked then
            m.ownerAsked = true
            m.sub.text = "Revisando tu cuenta…"
            rpc("owner", "cc_is_owner", { p_h: hh, p_s: hs })
            return
        end if
        showActivation("")
    else if m.server = "" or m.user = "" or m.pass = "" then
        loginStart("")
    else if m.owner then
        showHome()
        loadVendorServer()
    else
        m.sub.text = "Revisando tu activación…"
        ping("check")
    end if
end sub

sub onOwner(body as string)
    if body.Trim() = "true" then m.owner = true
    start()
end sub

' ---------- revisión periódica (cada 3 min): activación, servidor del vendedor y «en uso ahora» ----------
sub ping(id as string)
    rpc(id, "cc_lic_ping", { p_code: m.code, p_device: m.deviceId, p_playing: m.video.visible, p_model: m.deviceName, p_version: "2.0.0" })
end sub

sub onPingTick()
    if m.code <> "" and not m.owner then ping("ping")
end sub

function nowSec() as integer
    return CreateObject("roDateTime").AsSeconds()
end function

' Se guarda cuándo fue la última revisión buena: sin poder revisar se sigue viendo hasta 7 días
sub markOk()
    rset("okAt", Str(nowSec()).Trim())
end sub

function recentOk() as boolean
    t = rget("okAt")
    if t = "" then return false
    return nowSec() - Int(Val(t)) < 7 * 24 * 3600
end function

sub onPing(first as boolean, code as integer, data as object)
    st = ""
    if data <> invalid and type(data) = "roAssociativeArray" then st = Str2(data.status)
    if code <> 200 or st = "" then
        ' sin internet hacia la nube: deja ver hasta 7 días desde la última revisión buena
        if recentOk() then
            if first then
                showHome()
                m.pingTimer.control = "start"
            end if
        else
            m.pingTimer.control = "stop"
            if m.video.visible then stopVideo()
            m.blockedMode = "offline"
            showForm("Sin conexión", "No se pudo revisar tu activación desde hace varios días. Revisa que la tele tenga internet e inténtalo de nuevo.", ["Reintentar", "Mi cuenta"], "offline")
        end if
        return
    end if
    if st = "ok" then
        markOk()
        m.blockedMode = ""
        followServer(data.server)
        if data.server <> invalid then m.vsrv = data.server
        if data.servers <> invalid then m.vsrvAll = data.servers
        if first then
            showHome()
            m.pingTimer.control = "start"
        end if
        return
    end if
    if st = "removed" then
        ' se liberaron los aparatos del código: intenta volver a entrar
        m.pendingCode = m.code
        rpc("activate", "cc_lic_activate2", { p_code: m.code, p_device: m.deviceId, p_name: m.deviceName, p_fp: m.fp })
        return
    end if
    m.pingTimer.control = "stop"
    if m.video.visible then stopVideo()
    if st = "expired" then
        ' el código se conserva: al renovar sigue funcionando sin escribir nada
        showExpired("")
        return
    end if
    msg = "Tu activación ya no es válida."
    if st = "revoked" then msg = "Tu código fue desactivado."
    if st = "blocked" then
        msg = "Esta tele se quitó de la cuenta desde otro aparato o por tu vendedor. Si fue un error, pide que la permitan otra vez."
        ' se borran aquí los datos de la cuenta
        m.reg.Delete("server") : m.reg.Delete("user") : m.reg.Delete("pass") : m.reg.Delete("vs")
        m.server = "" : m.user = "" : m.pass = ""
    end if
    if m.code <> "" then rset("lastCode", m.code)
    m.code = "" : m.reg.Delete("code") : m.reg.Flush()
    showActivation(msg)
end sub

' ---------- vencido: QR para pagar o escribir al vendedor ----------
sub showExpired(msg as string)
    m.helpFrom = "expired"
    m.blockedMode = "expired"
    items = ["Ya pagué, revisar otra vez", "Escribir otro código", "Unir a mi cuenta (desde mi celular o tablet)"]
    m.formItems = items
    showForm("Tu CineCasa venció", "Renuévala y sigue viendo: tu código " + m.code + " es el mismo, no tienes que reinstalar nada.", items, "expired")
    m.formMsg.text = msg
    rpc("help", "cc_lic_help", { p_code: m.code, p_device: m.deviceId })
end sub

' Si la cuenta usa el servidor del vendedor y él cambió la liga, se toma sola
sub followServer(srv as dynamic)
    if srv = invalid or rget("vs") <> "1" then return
    u = Str2(srv.url)
    if u = "" or m.server = "" then return
    if u <> m.server then
        m.server = u
        rset("server", u)
    end if
end sub

sub loadVendorServer()
    if m.vsrvAsked then return
    m.vsrvAsked = true
    if m.owner then
        rpc("lsrv", "cc_owner_server", { p_h: rget("hh"), p_s: rget("hs") })
    else if m.code <> "" then
        rpc("lsrv", "cc_lic_server", { p_code: m.code, p_device: m.deviceId })
    end if
end sub

sub onLsrv(data as object)
    if data <> invalid and type(data) = "roAssociativeArray" then
        if data.server <> invalid and type(data.server) = "roAssociativeArray" then m.vsrv = data.server
        if data.servers <> invalid then m.vsrvAll = data.servers
    end if
    if m.mode = "login" then showLogin(m.formMsg.text)
end sub

function useVendor() as boolean
    return m.vsrv <> invalid and not m.customSrv and Str2(m.vsrv.url) <> ""
end function

sub loginStart(msg as string)
    loadVendorServer()
    showLogin(msg)
end sub

' ---------- ayuda del vendedor por WhatsApp (QR en la tele) ----------
sub askHelp()
    m.helpFrom = m.mode
    m.formMsg.text = "Buscando el WhatsApp de tu vendedor…"
    c = m.code
    if c = "" then c = rget("lastCode")
    rpc("help", "cc_lic_help", { p_code: c, p_device: m.deviceId })
end sub

sub onHelp(data as object)
    ph = ""
    if data <> invalid and type(data) = "roAssociativeArray" then ph = Str2(data.help_phone)
    digits = ""
    for k = 1 to Len(ph)
        ch = Mid(ph, k, 1)
        if ch >= "0" and ch <= "9" then digits = digits + ch
    end for
    pay = ""
    price = ""
    seller = ""
    if data <> invalid and type(data) = "roAssociativeArray" then
        pay = Str2(data.pay_link)
        if data.price <> invalid then price = Str2(data.price)
        seller = Str2(data.seller)
    end if
    if Left(pay, 4) <> "http" then pay = ""
    expired = (m.helpFrom = "expired")
    if Len(digits) < 10 and pay = "" then
        if expired then
            m.formMsg.text = "Pide tu renovación a quien te vendió CineCasa."
        else
            m.formMsg.text = "Tu vendedor todavía no puso su WhatsApp. Escríbele por donde te vendió CineCasa."
        end if
        return
    end if
    wa = digits
    if Len(wa) = 10 then wa = "52" + wa
    c = m.code
    if c = "" then c = rget("lastCode")
    if expired then
        txt = "Hola, quiero renovar mi CineCasa. Mi código es " + c + "."
    else
        txt = "Hola, necesito ayuda con CineCasa en mi tele Roku. Mi código es " + c + "."
    end if
    if not expired then showForm("Ayuda de tu vendedor", "Escanea el código con tu celular para escribirle por WhatsApp, o márcale al " + digits + ". Ya va tu código en el mensaje.", ["Volver"], "help")
    if expired then
        t = "Renuévala y sigue viendo: tu código " + c + " es el mismo, no tienes que reinstalar nada."
        if price <> "" and price <> "0" then t = t + " Renovación: $" + price + "."
        if seller <> "" then t = t + " Te atiende: " + seller + "."
        if pay <> "" then t = t + " Para pagar en línea entra a: " + pay
        m.formText.text = t
    end if
    if Len(digits) >= 10 then
        m.qrTitle.text = "Escríbele por WhatsApp"
        m.qrText.text = "Abre la cámara de tu celular y apunta al código. Ya va tu código en el mensaje."
        m.qrUrl.text = digits
        u = "https://wa.me/" + wa + "?text=" + txt.EncodeUriComponent()
    else
        m.qrTitle.text = "Paga desde tu celular"
        m.qrText.text = "Abre la cámara de tu celular y apunta al código."
        m.qrUrl.text = ""
        u = pay
    end if
    m.qrCode.text = ""
    m.qr.uri = "https://api.qrserver.com/v1/create-qr-code/?size=320x320&margin=0&data=" + u.EncodeUriComponent()
    m.qrBox.visible = true
end sub

' ---------- datos que manda el celular al instalar ----------
sub onLaunchArgs()
    a = m.top.launchArgs
    if a = invalid then return
    hh = Str2(a.hh) : hs = Str2(a.hs)
    if hh <> "" and hs <> "" then
        rset("hh", hh) : rset("hs", hs)
        m.ownerAsked = false
    end if
    srv = Str2(a.srv) : usr = Str2(a.usr) : pwd = Str2(a.pwd)
    if srv <> "" and usr <> "" and pwd <> "" then
        m.server = srv : m.user = usr : m.pass = pwd
        rset("server", srv) : rset("user", usr) : rset("pass", pwd)
        if Str2(a.vs) = "1" then rset("vs", "1") else rset("vs", "0")
    end if
    lic = UCase(Str2(a.lic))
    if lic <> "" and lic <> m.code then
        m.pendingCode = lic
        showForm("Configurando con tu celular…", "Tu tele está recibiendo los datos de tu celular. Espera unos segundos.", ["Esperar"], "wait")
        m.formMsg.text = "Activando…"
        rpc("activate", "cc_lic_activate2", { p_code: lic, p_device: m.deviceId, p_name: m.deviceName, p_fp: m.fp })
    else
        start()
    end if
end sub

sub showForm(title as string, text as string, items as object, mode as string)
    if m.video.visible then
        m.live = invalid
        stopVideo()
    end if
    m.mode = mode
    if m.brand <> invalid then m.brand.visible = true
    m.sub.visible = true
    if mode <> "login" then stopPairing()
    m.home.visible = false
    m.pgProfiles.visible = false
    m.video.visible = false
    m.osd.visible = false
    m.form.visible = true
    m.formTitle.text = title
    m.formText.text = text
    c = CreateObject("roSGNode", "ContentNode")
    for each it in items
        n = c.createChild("ContentNode")
        n.title = it
    end for
    m.formList.content = c
    m.formList.setFocus(true)
end sub

sub showLogin(msg as string)
    m.sub.text = "Reproductor para tu tele"
    usr = m.user
    if usr = "" then usr = "(toca para escribir)"
    pw = "(toca para escribir)"
    if m.pass <> "" then pw = "••••••"
    items = []
    if useVendor() then
        items.Push("Usuario: " + usr)
        items.Push("Contraseña: " + pw)
        items.Push("Entrar")
        items.Push("Servidor: " + Str2(m.vsrv.name) + " (cambiar)")
        title = "Escribe tu usuario y contraseña"
        txt = "La liga del servidor ya viene puesta por quien te vendió CineCasa. Solo escribe el usuario y la contraseña de tu servicio."
    else
        srv = m.server
        if srv = "" then srv = "(toca para escribir)"
        items.Push("Servidor: " + srv)
        items.Push("Usuario: " + usr)
        items.Push("Contraseña: " + pw)
        items.Push("Entrar")
        if m.vsrv <> invalid then items.Push("Usar el servidor de mi vendedor")
        title = "Escribe los datos que te dio tu proveedor"
        txt = "CineCasa es un reproductor: funciona con el servicio que tú ya tienes. Tus datos solo se guardan en esta tele."
    end if
    items.Push("Ver demostración")
    if m.code <> "" then items.Push("Pedir ayuda a mi vendedor")
    m.formItems = items
    startPairing()
    showForm(title, txt, items, "login")
    m.formMsg.text = msg
end sub

' Elegir entre los servidores del vendedor o escribir otro
sub showServerPick()
    items = []
    for each v in m.vsrvAll
        items.Push(Str2(v.name))
    end for
    items.Push("Escribir otro servidor")
    items.Push("Volver")
    m.formItems = items
    showForm("Elige el servidor", "Son los servidores que tiene guardados tu vendedor. Si tu proveedor te dio otra liga, elige «Escribir otro servidor».", items, "srvpick")
end sub

sub showActivation(msg as string)
    m.sub.text = "Activa este aparato"
    ref = rget("ref")
    refTxt = "¿Quién te recomendó? (opcional)"
    if ref <> "" then refTxt = "Te recomendó: " + ref
    showForm("Pruébala gratis 21 días", "Sin pedir código: tu prueba se activa al momento en hasta 5 aparatos. Si alguien te recomendó, escribe su código para que reciba su regalo cuando contrates.", ["Empezar prueba gratis", refTxt, "Ya tengo un código", "Unir a mi cuenta (desde mi celular o tablet)"], "activation")
    m.formMsg.text = msg
end sub

sub onFormSelect()
    i = m.formList.itemSelected
    if m.mode = "login" then
        t = m.formItems[i]
        if Left(t, 9) = "Servidor:" then
            if useVendor() then showServerPick() else ask("Servidor (ej. http://servidor.com:8080)", m.server, "server")
        else if Left(t, 8) = "Usuario:" then
            ask("Usuario", m.user, "user")
        else if Left(t, 11) = "Contraseña:" then
            ask("Contraseña", "", "pass")
        else if t = "Entrar" then
            doLogin()
        else if Left(t, 9) = "Usar el s" then
            m.customSrv = false : showLogin("")
        else if Left(t, 5) = "Pedir" then
            askHelp()
        else if Left(t, 3) = "Ver" then
            m.customSrv = true
            m.server = m.demo : m.user = "demo" : m.pass = "demo"
            doLogin()
        end if
    else if m.mode = "srvpick" then
        if i < m.vsrvAll.Count() then
            m.vsrv = m.vsrvAll[i] : m.customSrv = false : showLogin("")
        else if m.formItems[i] = "Escribir otro servidor" then
            m.customSrv = true : m.server = "" : showLogin("")
            ask("Servidor (ej. http://servidor.com:8080)", "", "server")
        else
            showLogin("")
        end if
    else if m.mode = "offline" then
        if i = 0 then
            m.formMsg.text = "Revisando…"
            ping("check")
        else
            showAccount("")
        end if
    else if m.mode = "expired" then
        if i = 0 then
            m.formMsg.text = "Revisando…"
            ping("check")
        else if i = 1 then
            ask("Tu código (ej. CC-7F3K-92QD)", "", "code")
        else if i = 2 then
            startHousePair()
        end if
    else if m.mode = "help" then
        if m.helpFrom = "login" then showLogin("") else showAccount("")
    else if m.mode = "wait" then
        return
    else if m.mode = "activation" then
        if i = 0 then
            m.formMsg.text = "Activando tu prueba…"
            rpc("trial", "cc_trial_auto", { p_device: m.deviceId, p_name: m.deviceName, p_fp: m.fp, p_ref: rget("ref") })
        else if i = 1 then
            ask("Código de quien te recomendó", rget("ref"), "ref")
        else if i = 2 then
            ask("Tu código (ej. CC-7F3K-92QD)", "", "code")
        else if i = 3 then
            startHousePair()
        else if i = 4 then
            clearProvider()
        end if
    else if m.mode = "account" then
        onAccountSelect(i)
    else if m.mode = "spset" then
        if i < m.spSetKeys.Count() then
            k = m.spSetKeys[i]
            if spPref(k) then rset(k, "0") else rset(k, "1")
            showSportsSettings("Listo, se guardó.", i)
        else
            showAccount("")
        end if
    else if m.mode = "profiles" then
        if i < m.profiles.Count() then useProfile(m.profiles[i]) else useGuest()
    else if m.mode = "hpair" then
        stopHousePair()
        if m.code = "" then showActivation("") else showHome()
    end if
end sub

sub clearProvider()
    m.reg.Delete("server") : m.reg.Delete("user") : m.reg.Delete("pass") : m.reg.Delete("vs") : m.reg.Flush()
    m.server = "" : m.user = "" : m.pass = ""
    m.pingTimer.control = "stop"
    loginStart("")
end sub

' ---------- Mi cuenta: unir esta tele a la cuenta de otro aparato ----------


sub newHp()
    m.hpCode = Str(100000 + Rnd(899999)).Trim()
    m.hpToken = CreateObject("roDeviceInfo").GetRandomUUID() + CreateObject("roDeviceInfo").GetRandomUUID()
    rpc("hpReq", "cc_pair_request", { p_code: m.hpCode, p_token: m.hpToken })
    m.hpStarted = CreateObject("roDateTime").AsSeconds()
end sub

sub startHousePair()
    m.qrTitle.text = "Más fácil: escanea con tu celular"
    m.qrText.text = "Si ya usas CineCasa en tu celular, al escanear toca «Agregar esta tele a mi cuenta» y entra sola."
    m.qrUrl.text = "msantos4321-bit.github.io/reproductor-tv/tv"
    newHp()
    hp = m.hpCode
    code = Left(m.hpCode, 3) + " " + Right(m.hpCode, 3)
    showForm("Código: " + code, "Escanea el QR con tu celular, o abre CineCasa en tu celular o tablet → Más → «Agregar otra tele o celular», escribe " + code + " y toca «Aprobar».", ["Cancelar"], "hpair")
    m.hpCode = hp ' showForm limpia el código al cerrar lo anterior
    m.formMsg.text = "Esperando la aprobación… (el código dura 15 minutos)"
    url = "https://msantos4321-bit.github.io/reproductor-tv/tv/?p=" + m.hpCode
    m.qr.uri = "https://api.qrserver.com/v1/create-qr-code/?size=320x320&margin=0&data=" + url.EncodeUriComponent()
    m.qrCode.text = code
    m.qrBox.visible = true
    m.pairTimer.control = "start"
end sub

sub stopHousePair()
    m.hpCode = ""
    m.pairTimer.control = "stop"
end sub

sub onHpPoll(body as string)
    if m.mode <> "hpair" and m.mode <> "login" then return
    t = body.Trim()
    if t = "" or t = "null" then return
    p = ParseJson(t)
    if p = invalid or p.server = invalid then return
    stopHousePair()
    stopPairing()
    m.server = Str2(p.server) : m.user = Str2(p.user) : m.pass = Str2(p.pass)
    rset("server", m.server) : rset("user", m.user) : rset("pass", m.pass)
    if p.hh <> invalid then rset("hh", Str2(p.hh))
    if p.hs <> invalid then rset("hs", Str2(p.hs))
    lic = ""
    if p.lic <> invalid then lic = Str2(p.lic)
    if lic <> "" then
        m.pendingCode = UCase(lic)
        m.formMsg.text = "¡Aprobado! Activando tu suscripción…"
        rpc("activate", "cc_lic_activate2", { p_code: m.pendingCode, p_device: m.deviceId, p_name: m.deviceName, p_fp: m.fp })
    else
        m.formMsg.text = "¡Aprobado! Entrando…"
        start()
    end if
end sub

sub ask(title as string, value as string, field as string)
    m.askField = field
    d = CreateObject("roSGNode", "StandardKeyboardDialog")
    d.title = title
    d.text = value
    d.buttons = ["Listo", "Cancelar"]
    if field = "pass" then d.textEditBox.secureMode = true
    d.observeField("buttonSelected", "onAsk")
    d.observeField("wasClosed", "onAskClosed")
    m.top.dialog = d
end sub

sub onAsk()
    d = m.top.dialog
    if d = invalid then return
    v = d.text.Trim()
    ok = (d.buttonSelected = 0)
    d.close = true
    m.top.dialog = invalid
    if not ok then
        if m.mode = "home" then m.sections.setFocus(true) else m.formList.setFocus(true)
        return
    end if
    f = m.askField
    if f = "server" then
        m.server = v : showLogin("")
    else if f = "user" then
        m.user = v : showLogin("")
    else if f = "pass" then
        m.pass = v : showLogin("")
    else if f = "ref" then
        rset("ref", UCase(v)) : showActivation("")
    else if f = "code" then
        c = UCase(v.Replace(" ", ""))
        if c = "" then return
        m.pendingCode = c
        m.formMsg.text = "Activando…"
        rpc("activate", "cc_lic_activate2", { p_code: c, p_device: m.deviceId, p_name: m.deviceName, p_fp: m.fp })
    end if
end sub

sub onAskClosed()
    m.top.dialog = invalid
    if m.mode = "home" then m.sections.setFocus(true) else m.formList.setFocus(true)
end sub

sub doLogin()
    if useVendor() then m.server = Str2(m.vsrv.url)
    if m.server = "" or m.user = "" or m.pass = "" then
        if useVendor() then m.formMsg.text = "Escribe tu usuario y contraseña." else m.formMsg.text = "Llena los tres datos."
        return
    end if
    m.formMsg.text = "Conectando…"
    m.httpsTried = false
    request("login", api(""), "GET", "", invalid)
end sub

' ---------------- configurar desde el celular (QR) ----------------
sub startPairing()
    m.qrTitle.text = "Más fácil: escanea con tu celular"
    m.qrText.text = "Si ya usas CineCasa en tu celular, al escanear toca «Agregar esta tele a mi cuenta» y entra sola."
    m.qrUrl.text = "msantos4321-bit.github.io/reproductor-tv/tv"
    m.qrBox.visible = true
    if m.pairCode <> "" then return
    newHp()   ' el QR también trae un código para unir la tele a la cuenta del celular
    pairNewReq()
end sub

' Código para el QR protegido con una llave que solo conoce esta tele
sub pairNewReq()
    m.pairTok = CreateObject("roDeviceInfo").GetRandomUUID()
    if m.pairOld then
        m.pairTok = ""
        rpc("pairNew", "cc_pair_new", {})
    else
        rpc("pairNew", "cc_pair_new2", { p_token: m.pairTok })
    end if
end sub

sub stopPairing()
    m.qrBox.visible = false
    m.pairTimer.control = "stop"
    m.pairCode = ""
    m.hpCode = ""
end sub

sub onPairNew(body as string)
    c = body.Replace(Chr(34), "").Trim()
    if Len(c) <> 6 then
        ' la nube todavía no tiene la función con llave: usa la de antes
        if not m.pairOld then
            m.pairOld = true
            pairNewReq()
        end if
        return
    end if
    m.pairCode = c
    m.pairStarted = CreateObject("roDateTime").AsSeconds()
    url = "https://msantos4321-bit.github.io/reproductor-tv/tv/?c=" + c
    if m.hpCode <> "" then url = url + "&p=" + m.hpCode
    if useVendor() then url = url + "&k=1"
    m.qr.uri = "https://api.qrserver.com/v1/create-qr-code/?size=320x320&margin=0&data=" + url.EncodeUriComponent()
    m.qrCode.text = Left(c, 3) + " " + Right(c, 3)
    m.pairTimer.control = "start"
end sub

sub onPairTick()
    if m.mode = "hpair" and m.hpCode <> "" then
        if CreateObject("roDateTime").AsSeconds() - m.hpStarted > 840 then
            startHousePair()
        else
            rpc("hpPoll", "cc_pair_poll", { p_code: m.hpCode, p_token: m.hpToken })
        end if
        return
    end if
    if m.pairCode = "" or m.mode <> "login" then return
    if CreateObject("roDateTime").AsSeconds() - m.pairStarted > 840 then
        m.pairCode = ""
        m.pairTimer.control = "stop"
        newHp()
        pairNewReq()
        return
    end if
    if m.pairTok <> "" then
        rpc("pairGet", "cc_pair_get2", { p_code: m.pairCode, p_token: m.pairTok })
    else
        rpc("pairGet", "cc_pair_get", { p_code: m.pairCode })
    end if
    if m.hpCode <> "" then rpc("hpPoll", "cc_pair_poll", { p_code: m.hpCode, p_token: m.hpToken })
end sub

sub onPairGet(data as object)
    if data = invalid or data.status = invalid then return
    if data.status = "ok" then
        stopPairing()
        if Str2(data.server) <> "" then
            m.server = Str2(data.server) : m.customSrv = true
        end if
        m.user = Str2(data.user) : m.pass = Str2(data.pass)
        m.formMsg.text = "¡Datos recibidos! Entrando…"
        doLogin()
    else if data.status = "expired" then
        m.pairCode = ""
        m.pairTimer.control = "stop"
        newHp()
        pairNewReq()
    end if
end sub

sub onLogin(code as integer, data as object)
    if code <= 0 and not m.httpsTried and Left(LCase(m.server.Trim()), 7) = "http://" then
        m.httpsTried = true
        m.server = "https://" + Mid(m.server.Trim(), 8)
        request("login", api(""), "GET", "", invalid)
        return
    end if
    m.httpsTried = false
    if code = 200 and data <> invalid and data.user_info <> invalid and Str2(data.user_info.auth) = "1" then
        rset("server", m.server) : rset("user", m.user) : rset("pass", m.pass)
        if useVendor() then rset("vs", "1") else rset("vs", "0")
        start()
    else if code = 200 then
        showLogin("Usuario o contraseña incorrectos. Revísalos con tu proveedor.")
    else
        showLogin("No se pudo conectar con el servidor (" + Str(code).Trim() + "). Si la liga dejó de funcionar, pide la nueva a tu vendedor.")
    end if
end sub


sub onTrial(data as object)
    if data = invalid then
        m.formMsg.text = "Sin conexión. Revisa tu internet."
        return
    end if
    e = ""
    if data.error <> invalid then e = data.error
    res = ""
    if data.result <> invalid then res = data.result
    if e = "" and res = "ok" then
        m.code = data.code : rset("code", m.code) : markOk()
        m.vsrvAsked = false
        start()
    else if e = "trial_used" or res = "trial_used" then
        m.formMsg.text = "Este aparato ya usó su prueba gratis. Para seguir, pide tu plan anual."
    else if e = "bad_ref" then
        m.formMsg.text = "Ese código de recomendación no existe. Revísalo o bórralo."
    else if e = "off" then
        m.formMsg.text = "Las pruebas gratis no están disponibles ahora. Pide tu código a quien te compartió la app."
    else
        m.formMsg.text = "No se pudo activar la prueba. Intenta de nuevo."
    end if
end sub

sub onActivate(body as string)
    r = body.Replace(Chr(34), "").Trim()
    if r = "ok" then
        m.code = m.pendingCode : rset("code", m.code) : markOk()
        m.vsrvAsked = false
        if not m.video.visible then start()   ' si está viendo algo, no se le mueve
    else if r <> "full" and r <> "blocked" and m.mode <> "activation" and m.mode <> "login" then
        ' venía de la revisión o del celular: muestra la pantalla de activación con el motivo
        showActivation("No se pudo activar esta tele (" + r + "). Revisa tu internet o pide ayuda a tu vendedor.")
    else if r = "full" then
        showActivation("Ese código ya está en todos los aparatos que permite. Desde tu celular quita uno en Ajustes → Tu suscripción → Mis aparatos, o pide un aparato más a tu vendedor.")
    else if r = "blocked" then
        showActivation("Esta tele se quitó de ese código. Pide a tu vendedor que la permita otra vez.")
    else if r = "expired" then
        m.formMsg.text = "Ese código ya venció."
    else if r = "revoked" then
        m.formMsg.text = "Ese código está desactivado."
    else if r = "trial_used" then
        m.formMsg.text = "Este aparato ya usó su prueba gratis."
    else if r = "unknown" then
        m.formMsg.text = "Ese código no existe. Revísalo letra por letra."
    else
        m.formMsg.text = "No se pudo activar. Revisa tu internet."
    end if
end sub

