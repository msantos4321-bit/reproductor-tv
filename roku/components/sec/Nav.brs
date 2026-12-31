' Menú lateral, cambio de sección, control remoto, hoja de opciones y estados.

sub navInit()
    m.secs = [
        { id: "buscar", t: "Buscar", icon: "search" },
        { id: "inicio", t: "Inicio", icon: "house" },
        { id: "envivo", t: "En vivo", icon: "tv" },
        { id: "guia", t: "Guía", icon: "calendar-days" },
        { id: "peliculas", t: "Películas", icon: "film" },
        { id: "series", t: "Series", icon: "clapperboard" },
        { id: "deportes", t: "Deportes", icon: "trophy" },
        { id: "peleas", t: "Peleas", icon: "swords" },
        { id: "espacio", t: "Mi espacio", icon: "bookmark" },
        { id: "ajustes", t: "Ajustes", icon: "settings" }
    ]
    m.side.items = m.secs
    m.side.observeField("chosen", "onSectionSelect")
    m.section = ""
    m.built = {}
    m.sheetNode = invalid
    m.pgDetail.visible = false
    navReset()
end sub

' Lo que depende del proveedor se olvida al entrar de nuevo
sub navReset()
    m.recentMovies = invalid
    m.recentSeries = invalid
    m.recentErr = false
    m.hinfo = {}
    m.catSt = { movie: { cats: invalid, cat: 0, ord: 0, key: "", node: invalid }, series: { cats: invalid, cat: 0, ord: 0, key: "", node: invalid } }
    m.liveCats = invalid
    m.liveCache = {}
    m.epg = {}
    m.epgWait = {}
    ' las tareas viejas se detienen de verdad y dejan de avisar
    if m.epgTask <> invalid then
        m.epgTask.unobserveField("res")
        m.epgTask.control = "STOP"
    end if
    if m.sTask <> invalid then
        m.sTask.unobserveField("results")
        m.sTask.unobserveField("status")
        m.sTask.control = "STOP"
    end if
    m.epgTask = invalid
    m.sTask = invalid
    m.moreTasks = {}
    m.genres = invalid
    m.liveCat = 0
    m.guideCat = 0
end sub

sub onSectionSelect()
    openSection(m.secs[m.side.chosen].id, true)
end sub

sub hidePages()
    for each p in [m.pgHome, m.pgCat, m.pgSearch, m.pgLive, m.pgGuide, m.pgSpace, m.pgPeleas, m.pgSettings, m.pgDetail, m.pgSports, m.pgInfo]
        p.visible = false
    end for
end sub

sub openSection(id as string, focus as boolean)
    sheetClose(false)
    m.section = id
    for i = 0 to m.secs.Count() - 1
        if m.secs[i].id = id then
            m.side.current = i
            m.side.index = i
        end if
    end for
    m.mode = "home"
    m.side.visible = true
    hidePages()
    if id = "inicio" then
        inicioOpen()
    else if id = "buscar" then
        searchOpen()
    else if id = "envivo" then
        liveOpen()
    else if id = "guia" then
        guideOpen()
    else if id = "peliculas" then
        catOpen("movie")
    else if id = "series" then
        catOpen("series")
    else if id = "deportes" then
        spOpen(false)
    else if id = "peleas" then
        peleasOpen()
    else if id = "espacio" then
        spaceOpen()
    else if id = "ajustes" then
        settingsOpen("")
    end if
    if focus then focusContent()
end sub

sub focusContent()
    id = m.section
    if id = "inicio" then
        inicioFocus()
    else if id = "buscar" then
        m.kb.setFocus(true)
    else if id = "envivo" then
        liveFocus()
    else if id = "guia" then
        guideFocus()
    else if id = "peliculas" or id = "series" then
        catFocus()
    else if id = "deportes" then
        if m.spRows.content <> invalid and m.spRows.content.getChildCount() > 0 then m.spRows.setFocus(true) else m.spFilters.setFocus(true)
    else if id = "peleas" then
        peleasFocus()
    else if id = "espacio" then
        spaceFocus()
    else if id = "ajustes" then
        m.setRows.setFocus(true)
    end if
end sub

' Cuando cambian Mi espacio, el avance o los ajustes desde otra parte
sub refreshSection()
    if m.mode <> "home" or not m.home.visible then return
    if m.section = "inicio" then
        inicioRefresh()
    else if m.section = "espacio" then
        spaceBuild()
    else if m.section = "envivo" then
        liveFavs()
    else if m.section = "deportes" then
        m.spFilterSig = ""
        spRender(true)
    end if
end sub

' ---------------- entrar a la app ----------------
sub showHome()
    stopPairing()
    m.form.visible = false
    m.brand.visible = false
    m.sub.visible = false
    m.pgProfiles.visible = false
    m.home.visible = true
    m.mode = "home"
    m.hh = rget("hh")
    m.hs = rget("hs")
    navReset()
    if m.hh <> "" and m.hs <> "" then
        openSection("inicio", false)
        inicioLoading("Cargando tu cuenta…")
        inicioFocus()
        rpc("prof", "cc_get", { p_h: m.hh, p_s: m.hs, p_since: "1970-01-01T00:00:00Z", p_scopes: ["_"] })
    else
        m.scope = ""
        m.kids = false
        m.side.profile = ""
        loadLocalLib()
        openSection("inicio", true)
    end if
end sub

' Regresa a la app sin volver a cargar todo (desde las pantallas de cuenta)
sub backToHome()
    if m.blockedMode <> "" then
        ' vencido o sin poder revisar: no se regresa al inicio
        if m.blockedMode = "expired" then showExpired("") else ping("check")
        return
    end if
    m.form.visible = false
    m.brand.visible = false
    m.sub.visible = false
    m.pgProfiles.visible = false
    m.home.visible = true
    m.mode = "home"
    if m.section = "" then
        openSection("inicio", true)
    else
        focusContent()
    end if
end sub

' ---------------- foco ----------------
function focusedNode() as dynamic
    n = m.top.focusedChild
    while n <> invalid
        if n.hasFocus() then return n
        c = n.focusedChild
        if c = invalid or c.isSameNode(n) then return n
        n = c
    end while
    return invalid
end function

' ---------------- hoja de opciones (avisos, elegir canal, confirmar) ----------------
sub sheetOpen(kind as string, title as string, text as string, options as object, data as dynamic)
    prev = focusedNode()
    if m.sheetNode <> invalid then prev = m.sheetPrev
    sheetClose(false)
    T = m.T
    g = m.pgOver.createChild("Group")
    if m.video.visible then g = m.osd.createChild("Group")
    m.sheetNode = g
    m.sheetPrev = prev
    m.sheetKind = kind
    m.sheetData = data
    rows = options.Count()
    if rows > 6 then rows = 6
    tRect(g, 0, 0, 1920, 1080, "0x000000B0")
    panel = tPanel(g, 510, 0, 900, 100, T.sup)
    inner = g.createChild("Group")
    y = 40
    l = tParrafo(inner, 550, y, 820, 40, T.txt, 2)
    l.font = tFont(40, true)
    l.text = title
    y = y + l.boundingRect().height + 16
    if text <> "" then
        l = tParrafo(inner, 550, y, 820, 28, T.txt2, 6)
        l.text = text
        y = y + l.boundingRect().height + 24
    end if
    list = inner.createChild("LabelList")
    list.translation = [550, y]
    list.itemSize = [820, 68]
    list.itemSpacing = [0, 8]
    list.numRows = rows
    list.vertFocusAnimationStyle = "floatingFocus"
    list.focusBitmapUri = "pkg:/images/round.9.png"
    list.focusBitmapBlendColor = T.foco
    list.color = T.txt
    list.focusedColor = T.oscuro
    list.font = tFont(28, false)
    list.focusedFont = tFont(28, true)
    list.content = contentList(options)
    list.observeField("itemSelected", "onSheet")
    m.sheetList = list
    y = y + rows * 76 + 32
    panel.height = y
    top = Int((1080 - y) / 2)
    panel.translation = [510, top]
    inner.translation = [0, top]
    list.setFocus(true)
end sub

sub sheetClose(restore as boolean)
    if m.sheetNode = invalid then return
    m.sheetNode.getParent().removeChild(m.sheetNode)
    m.sheetNode = invalid
    if restore then
        if m.video.visible then
            m.video.setFocus(true)
        else if m.sheetPrev <> invalid then
            m.sheetPrev.setFocus(true)
        end if
    end if
end sub

sub onSheet()
    i = m.sheetList.itemSelected
    k = m.sheetKind
    d = m.sheetData
    sheetClose(true)
    if k = "exit" then
        if i = 1 then m.top.exitApp = true
    else if k = "prog" then
        if i = 0 then guidePlay()
    else if k = "chans" then
        if d <> invalid and i < d.Count() then spPlayList(d, i)
    else if k = "tracks" then
        playerTrack(i, d)
    else if k = "prov" then
        if i = 1 then
            m.section = ""
            clearProvider()
        end if
    else if k = "error" then
        if i = 0 then retryPlay()
    end if
end sub

sub askExit()
    sheetOpen("exit", "¿Salir de CineCasa?", "", ["Quedarme", "Salir"], invalid)
end sub

' ---------------- control remoto ----------------
function onKeyEvent(key as string, press as boolean) as boolean
    if not press then
        if m.video.visible then playerRelease(key)
        return false
    end if
    if m.sheetNode <> invalid then
        if key = "back" then sheetClose(true)
        return true
    end if
    if m.video.visible then return playerKey(key)
    if key = "back" and m.mode = "spset" then
        showAccount("")
        return true
    end if
    if key = "back" and (m.mode = "account" or m.mode = "hpair") then
        stopHousePair()
        if m.code = "" then
            showActivation("")
        else
            backToHome()
        end if
        return true
    end if
    if key = "back" and m.mode = "help" then
        if m.helpFrom = "login" then showLogin("") else showAccount("")
        return true
    end if
    if key = "back" and m.mode = "srvpick" then
        showLogin("")
        return true
    end if
    if m.mode = "profiles" then return profilesKey(key)
    if m.mode = "detail" then return detailKey(key)
    if m.mode = "info" then
        if key = "back" then
            ipBack()
            return true
        else if key = "left" and m.ipList.hasFocus() and m.ipTabs.visible then
            m.ipTabs.setFocus(true)
            return true
        else if key = "right" and m.ipTabs.hasFocus() then
            m.ipList.setFocus(true)
            return true
        end if
        return false
    end if
    if m.mode <> "home" then return false

    if m.side.hasFocus() then
        if key = "right" then
            focusContent()
        else if key = "back" then
            if m.section = "inicio" then
                askExit()
            else
                openSection("inicio", false)
                m.side.setFocus(true)
            end if
        end if
        return true
    end if

    id = m.section
    used = false
    if id = "inicio" then
        used = inicioKey(key)
    else if id = "buscar" then
        used = searchKey(key)
    else if id = "envivo" then
        used = liveKey(key)
    else if id = "guia" then
        used = guideKey(key)
    else if id = "peliculas" or id = "series" then
        used = catKey(key)
    else if id = "deportes" then
        used = sportsKey(key)
    else if id = "peleas" then
        used = peleasKey(key)
    else if id = "espacio" then
        used = spaceKey(key)
    else if id = "ajustes" then
        used = settingsKey(key)
    end if
    if used then return true
    if key = "left" then
        m.side.setFocus(true)
        return true
    else if key = "back" then
        if id = "inicio" then askExit() else m.side.setFocus(true)
        return true
    end if
    return false
end function

function sportsKey(key as string) as boolean
    hasRows = (m.spRows.content <> invalid and m.spRows.content.getChildCount() > 0)
    if m.spRows.hasFocus() then
        if key = "up" or key = "back" then
            m.spFilters.setFocus(true)
            return true
        end if
    else if m.spFilters.isInFocusChain() then
        if key = "down" then
            if hasRows then m.spRows.setFocus(true)
            return true
        else if key = "up" then
            return true
        end if
    end if
    return false
end function
