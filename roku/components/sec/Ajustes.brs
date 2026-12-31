' Ajustes por grupos, y las pantallas de «Mi cuenta» (también se usan si la activación está detenida).

sub settingsBuild()
    if m.built.settings = true then return
    m.built.settings = true
    T = m.T
    g = m.pgSettings
    tLabel(g, 240, 54, 600, 40, T.txt, "Ajustes", true)
    m.setMsg = tLabel(g, 620, 62, 1204, 28, T.nuevo, "")
    m.setMsg.horizAlign = "right"
    m.setRows = g.createChild("RowList")
    m.setRows.translation = [240, 112]
    m.setRows.itemComponentName = "CardItem"
    m.setRows.itemSize = [1584, 250]
    m.setRows.numRows = 3
    m.setRows.itemSpacing = [0, 26]
    m.setRows.rowItemSize = [[372, 164]]
    m.setRows.rowItemSpacing = [[32, 0]]
    m.setRows.showRowLabel = [true]
    m.setRows.rowLabelOffset = [[0, 18]]
    m.setRows.rowLabelColor = T.txt2
    m.setRows.rowLabelFont = tFont(32, true)
    m.setRows.drawFocusFeedback = false
    m.setRows.vertFocusAnimationStyle = "floatingFocus"
    m.setRows.rowFocusAnimationStyle = "floatingFocus"
    m.setRows.observeField("rowItemSelected", "onSetSelect")
    m.setVer = tLabel(g, 240, 992, 1584, 24, T.txt2, "")
    m.setVer.horizAlign = "right"
end sub

sub settingsOpen(msg as string)
    settingsBuild()
    m.pgSettings.visible = true
    m.setMsg.text = msg
    settingsFill()
end sub

function siNo(on as boolean) as string
    if on then return "Activado"
    return "Desactivado"
end function

sub setItem(row as object, key as string, title as string, value as string, icon as string)
    n = row.createChild("ContentNode")
    n.title = title
    n.addFields({ shape: "setting", meta: value, icon: icon, act: key })
end sub

sub settingsFill()
    root = CreateObject("roSGNode", "ContentNode")
    r = addRow(root, "Mi cuenta")
    setItem(r, "unir", "Unir a mi cuenta", "Con tu celular o tablet", "smartphone")
    c = m.code
    if c = "" then c = "Sin código"
    setItem(r, "codigo", "Código de activación", c, "key-round")
    if m.profiles.Count() > 0 then setItem(r, "perfil", "Cambiar de perfil", m.profName, "user")
    setItem(r, "proveedor", "Datos del proveedor", "Cambiar", "server")
    r = addRow(root, "Reproducción")
    setItem(r, "autoNext", "Siguiente episodio solo", siNo(rget("autoNext") <> "0"), "skip-forward")
    setItem(r, "miniScore", "Marcador en la esquina", siNo(spPref("miniScore")), "monitor-play")
    r = addRow(root, "Deportes")
    setItem(r, "showOdds", "Mostrar momios", siNo(spPref("showOdds")), "trophy")
    setItem(r, "sportAlerts", "Avisos de mis equipos", siNo(spPref("sportAlerts")), "bell")
    setItem(r, "sportsHide", "Deportes en En vivo", siNo(not spPref("sportsHide")), "tv")
    r = addRow(root, "Pantalla de inicio")
    setItem(r, "homeMovies", "Películas en Inicio", siNo(rget("homeMovies") <> "0"), "film")
    setItem(r, "homeSeries", "Series en Inicio", siNo(rget("homeSeries") <> "0"), "clapperboard")
    setItem(r, "borrar", "Búsquedas recientes", "Borrar", "trash-2")
    r = addRow(root, "Ayuda")
    if m.code <> "" then setItem(r, "ayuda", "Ayuda del vendedor", "Por WhatsApp", "message-circle")
    setItem(r, "control", "Botones del control", "Ver cuáles hacen qué", "circle-help")
    f = m.setRows.rowItemFocused
    m.setRows.content = root
    if f <> invalid and f.Count() = 2 then m.setRows.jumpToRowItem = f
    m.setVer.text = "CineCasa 2.0.0"
end sub

sub onSetSelect()
    f = m.setRows.rowItemSelected
    it = m.setRows.content.getChild(f[0]).getChild(f[1])
    if it = invalid then return
    a = it.act
    m.setMsg.text = ""
    if a = "unir" then
        startHousePair()
    else if a = "codigo" then
        showAccountForm("")
        ask("Tu código (ej. CC-7F3K-92QD)", "", "code")
    else if a = "perfil" then
        showProfilePicker()
    else if a = "proveedor" then
        sheetOpen("prov", "¿Cambiar los datos del proveedor?", "Se borran de esta tele la liga, el usuario y la contraseña, y habrá que escribirlos otra vez.", ["No, dejarlos", "Sí, cambiarlos"], invalid)
    else if a = "ayuda" then
        showAccountForm("")
        askHelp()
    else if a = "control" then
        sheetOpen("info", "Botones del control", "Botón *: guardar canales favoritos y quitar de Mi espacio. Viendo en vivo, Arriba y Abajo cambian de canal y OK muestra el canal y el marcador. Viendo una película, Izquierda y Derecha saltan 10 segundos (si mantienes, avanza cada vez más rápido) y Abajo abre audio y subtítulos.", ["Entendido"], invalid)
    else if a = "borrar" then
        rset("recentSearch", "[]")
        m.setMsg.text = "Búsquedas recientes borradas."
    else
        ' interruptores (guardados como "0" = apagado)
        if rget(a) <> "0" then rset(a, "0") else rset(a, "1")
        if a = "sportsHide" then
            m.liveCats = invalid
            m.liveCache = {}
            m.liveCat = 0
            m.guideCat = 0
        end if
        settingsFill()
        m.setMsg.text = "Listo, se guardó."
    end if
end sub

function settingsKey(key as string) as boolean
    if key = "options" then return true
    return false
end function

' ---------------- Mi cuenta ----------------
sub showAccount(msg as string)
    if m.blockedMode = "" and m.section <> "" then
        backToHome()
        if m.section = "ajustes" then m.setMsg.text = msg
    else
        showAccountForm(msg)
    end if
end sub

sub showAccountForm(msg as string)
    m.home.visible = false
    m.brand.visible = true
    m.sub.visible = true
    m.sub.text = "Mi cuenta"
    cur = "Esta tele tiene el código " + m.code + "."
    if m.code = "" then cur = "Esta tele todavía no tiene código."
    items = ["Unir a mi cuenta (desde mi celular o tablet)", "Escribir mi código de activación"]
    if m.profiles.Count() > 0 then items.Push("Cambiar de perfil")
    items.Push("Cambiar datos del proveedor")
    if m.code <> "" then items.Push("Pedir ayuda a mi vendedor (WhatsApp)")
    items.Push("Volver")
    m.accItems = items
    showForm("Mi cuenta", cur + " Para usar tu misma cuenta, tu espacio y lo que estabas viendo en tu celular, tablet o tele Android, elige «Unir a mi cuenta».", items, "account")
    m.formMsg.text = msg
end sub

sub onAccountSelect(i as integer)
    t = m.accItems[i]
    if Left(t, 4) = "Unir" then
        startHousePair()
    else if Left(t, 8) = "Escribir" then
        ask("Tu código (ej. CC-7F3K-92QD)", "", "code")
    else if t = "Cambiar de perfil" then
        showProfilePicker()
    else if Left(t, 14) = "Cambiar datos " then
        clearProvider()
    else if Left(t, 5) = "Pedir" then
        askHelp()
    else
        backToHome()
    end if
end sub

sub showSportsSettings(msg as string, idx as integer)
    showAccount(msg)
end sub
