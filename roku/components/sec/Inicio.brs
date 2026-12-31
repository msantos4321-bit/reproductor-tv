' Inicio: portada del título enfocado y filas.

sub inicioBuild()
    if m.built.inicio = true then return
    m.built.inicio = true
    T = m.T
    g = m.pgHome
    m.heroImg = tPoster(g, 640, 0, 1280, 640, "", "scaleToZoom")
    m.heroShade = tPoster(g, 0, 0, 1920, 640, "pkg:/images/hero_shade.png", "scaleToFill")
    m.heroKicker = tLabel(g, 240, 62, 900, 24, T.acento, "", true)
    m.heroTitle = tParrafo(g, 240, 98, 1000, 64, T.txt, 2)
    m.heroTitle.font = tFont(64, true)
    m.heroTitle.lineSpacing = 0
    m.heroMeta = tLabel(g, 240, 260, 1000, 28, T.txt2, "")
    m.heroPlot = tParrafo(g, 240, 302, 900, 28, T.txt, 3)
    m.heroBtns = g.createChild("ButtonBar")
    m.heroBtns.translation = [240, 446]
    m.heroBtns.observeField("chosen", "onHeroButton")
    m.rows = g.createChild("RowList")
    m.rows.translation = [240, 532]
    m.rows.itemComponentName = "CardItem"
    m.rows.itemSize = [1584, 460]
    m.rows.numRows = 2
    m.rows.itemSpacing = [0, 40]
    m.rows.rowItemSpacing = [[28, 0]]
    m.rows.showRowLabel = [true]
    m.rows.rowLabelOffset = [[0, 16]]
    m.rows.rowLabelColor = T.txt
    m.rows.rowLabelFont = tFont(32, true)
    m.rows.drawFocusFeedback = false
    m.rows.vertFocusAnimationStyle = "fixedFocus"
    m.rows.rowFocusAnimationStyle = "floatingFocus"
    m.rows.observeField("rowItemFocused", "onRowFocus")
    m.rows.observeField("rowItemSelected", "onRowSelect")
    m.homeState = g.createChild("StateView")
    m.homeState.translation = [582, 600]
    m.homeState.observeField("action", "onHomeRetry")
    m.heroTimer = g.createChild("Timer")
    m.heroTimer.duration = 0.25
    m.heroTimer.observeField("fire", "onHeroTimer")
    m.heroItem = invalid
    m.heroKey = ""
end sub

sub inicioOpen()
    inicioBuild()
    m.pgHome.visible = true
    buildRows()
end sub

sub inicioLoading(text as string)
    inicioBuild()
    m.rows.content = invalid
    m.heroItem = invalid
    heroClear()
    m.homeState.state = { load: text }
end sub

sub inicioFocus()
    if m.rows.content <> invalid and m.rows.content.getChildCount() > 0 then
        m.rows.setFocus(true)
    else if m.homeState.hasButton then
        m.homeState.setFocus(true)
    else
        ' mientras carga, el foco espera aquí (con el menú cerrado)
        m.pgHome.focusable = true
        m.pgHome.setFocus(true)
    end if
end sub

sub onHomeRetry()
    m.recentMovies = invalid
    m.recentSeries = invalid
    m.recentErr = false
    buildRows()
    inicioFocus()
end sub

sub heroClear()
    m.heroKicker.text = ""
    m.heroTitle.text = ""
    m.heroMeta.text = ""
    m.heroPlot.text = ""
    m.heroImg.uri = ""
    m.heroBtns.items = []
end sub

function addRow(root as object, title as string) as object
    row = root.createChild("ContentNode")
    row.title = title
    return row
end function

' Vuelve a armar las filas sin perder dónde estaba el foco
sub inicioRefresh()
    had = m.rows.isInFocusChain()
    f = m.rows.rowItemFocused
    key = ""
    if f <> invalid and f.Count() = 2 and m.rows.content <> invalid then
        r = m.rows.content.getChild(f[0])
        if r <> invalid then
            it = r.getChild(f[1])
            if it <> invalid then key = r.title + "|" + it.xid
        end if
    end if
    buildRows()
    if key <> "" and m.rows.content <> invalid then
        for ri = 0 to m.rows.content.getChildCount() - 1
            r = m.rows.content.getChild(ri)
            for ci = 0 to r.getChildCount() - 1
                if r.title + "|" + r.getChild(ci).xid = key then m.rows.jumpToRowItem = [ri, ci]
            end for
        end for
    end if
    if had or (m.pgHome.hasFocus() and m.rows.content.getChildCount() > 0) then inicioFocus()
end sub

sub buildRows()
    root = CreateObject("roSGNode", "ContentNode")
    sizes = []
    heights = []
    arr = continueList()
    if arr.Count() > 0 then
        row = addRow(root, "Seguir viendo")
        for each p in arr
            if row.getChildCount() < 20 then progressNode(row, p)
        end for
        sizes.Push([400, 265]) : heights.Push(326)
    end if
    ml = savedList()
    if ml.Count() > 0 then
        row = addRow(root, "Mi espacio")
        for each s in ml
            if row.getChildCount() < 20 then savedNode(row, s)
        end for
        sizes.Push([232, 388]) : heights.Push(448)
    end if
    if m.recentMovies <> invalid and m.recentMovies.Count() > 0 and rget("homeMovies") <> "0" then
        row = addRow(root, "Películas recién agregadas")
        for each it in m.recentMovies
            n = row.createChild("ContentNode")
            n.title = Str2(it.name)
            n.HDPosterUrl = img(it.stream_icon)
            badge = ""
            if nowSec() - Int(Val(Str2(it.added))) < 7 * 86400 then badge = "NUEVO"
            n.addFields({ shape: "poster", kind: "movie", xid: Str2(it.stream_id), sid: "", frac: 0, note: "", badge: badge, ext: Str2(it.container_extension), name: n.title, year: Str2(it.year) })
        end for
        sizes.Push([232, 388]) : heights.Push(448)
    end if
    if m.recentSeries <> invalid and m.recentSeries.Count() > 0 and rget("homeSeries") <> "0" then
        row = addRow(root, "Series con capítulos nuevos")
        for each it in m.recentSeries
            n = row.createChild("ContentNode")
            n.title = Str2(it.name)
            n.HDPosterUrl = img(it.cover)
            badge = ""
            if nowSec() - Int(Val(Str2(it.last_modified))) < 7 * 86400 then badge = "EP. NUEVO"
            n.addFields({ shape: "poster", kind: "series", xid: Str2(it.series_id), sid: Str2(it.series_id), frac: 0, note: "", badge: badge, ext: "", name: n.title, genre: Str2(it.genre) })
        end for
        sizes.Push([232, 388]) : heights.Push(448)
    end if

    if m.recentMovies = invalid then
        m.recentMovies = []
        m.pendMovies = true
        req("recentMovies", api("get_vod_streams"), { parse: true, sortKey: "added", limit: 25 })
    end if
    if m.recentSeries = invalid then
        m.recentSeries = []
        m.pendSeries = true
        req("recentSeries", api("get_series"), { parse: true, sortKey: "last_modified", limit: 25 })
    end if

    if root.getChildCount() = 0 then
        m.rows.content = root
        heroClear()
        m.heroItem = invalid
        if m.pendMovies = true or m.pendSeries = true then
            m.homeState.state = { load: "Cargando tus películas y series…" }
        else if m.recentErr then
            m.homeState.state = { title: "No se pudo conectar con tu proveedor", text: "Revisa el internet de la tele. Si sigue igual, pregunta a tu proveedor.", button: "Reintentar" }
            if m.section = "inicio" and not m.side.isInFocusChain() then m.homeState.setFocus(true)
        else
            m.homeState.state = { icon: "film", title: "Todavía no hay nada aquí", text: "Cuando tu proveedor agregue películas o series van a aparecer en esta pantalla.", button: "Reintentar" }
        end if
    else
        m.homeState.state = {}
        m.rows.rowItemSize = sizes
        m.rows.rowHeights = heights
        m.rows.content = root
        onRowFocus()
        onHeroTimer()
    end if
end sub

sub onRecent(id as string, code as integer, data as object)
    if type(data) <> "roArray" then
        data = []
        m.recentErr = true
    end if
    if id = "recentMovies" then
        m.recentMovies = data
        m.pendMovies = false
    else
        m.recentSeries = data
        m.pendSeries = false
    end if
    if m.section <> "inicio" or m.mode <> "home" or not m.home.visible then return
    inicioRefresh()
end sub

function focusedHome() as dynamic
    if m.rows.content = invalid then return invalid
    f = m.rows.rowItemFocused
    r = 0 : c = 0
    if f <> invalid and f.Count() = 2 then
        r = f[0] : c = f[1]
    end if
    row = m.rows.content.getChild(r)
    if row = invalid then return invalid
    it = row.getChild(c)
    if it = invalid then return invalid
    return { n: it, row: row.title }
end function

sub onRowFocus()
    m.heroTimer.control = "stop"
    m.heroTimer.control = "start"
end sub

function heroKeyOf(n as object) as string
    if n.kind = "movie" then return "movie:" + n.xid
    sid = n.sid
    if sid = "" then sid = n.xid
    return "series:" + sid
end function

' Se espera 250 ms para no parpadear al recorrer las filas
sub onHeroTimer()
    x = focusedHome()
    if x = invalid then return
    m.heroItem = x.n
    m.heroKicker.text = UCase(x.row)
    m.heroKey = heroKeyOf(x.n)
    paintHero()
    if m.hinfo[m.heroKey] = invalid then
        kind = x.n.kind
        id = Mid(m.heroKey, Instr(1, m.heroKey, ":") + 1)
        if kind = "movie" then
            u = api("get_vod_info") + "&vod_id=" + id
        else
            u = api("get_series_info") + "&series_id=" + id
        end if
        req("hinfo:" + m.heroKey, u, { parse: true, only: ["info", "movie_data"] })
    end if
end sub

sub onHeroInfo(key as string, data as dynamic)
    d = { info: {}, ext: "" }
    if type(data) = "roAssociativeArray" then
        if type(data.info) = "roAssociativeArray" then d.info = data.info
        if type(data.movie_data) = "roAssociativeArray" then d.ext = Str2(data.movie_data.container_extension)
    end if
    m.hinfo[key] = d
    if key = m.heroKey and m.pgHome.visible then paintHero()
end sub

function ratingText(v as dynamic) as string
    r = Str2(v)
    if r = "" or Val(r) <= 0 then return ""
    return "Calificación " + Left(r, 3)
end function

sub paintHero()
    n = m.heroItem
    if n = invalid then return
    title = n.title
    if n.hasField("name") then title = n.name
    m.heroTitle.text = title
    d = m.hinfo[m.heroKey]
    meta = [] : plot = "" : back = ""
    poster = n.HDPosterUrl
    if d <> invalid then
        i = d.info
        yr = Left(Str2(i.releasedate), 4)
        if yr = "" then yr = Left(Str2(i.releaseDate), 4)
        if yr = "" and n.hasField("year") then yr = n.year
        meta = [yr, genTxt(i.genre), durTxt(i.duration), ratingText(i.rating)]
        plot = Str2(i.plot)
        if plot = "" then plot = Str2(i.description)
        if type(i.backdrop_path) = "roArray" and i.backdrop_path.Count() > 0 then back = Str2(i.backdrop_path[0])
        if poster = "pkg:/images/poster.png" and Left(Str2(i.cover), 4) = "http" then poster = Str2(i.cover)
    end if
    if n.kind = "episode" then meta.Unshift(Mid(n.title, Len(title) + 4))
    m.heroMeta.text = joinMeta(meta)
    m.heroPlot.text = plot
    ' título de dos renglones: lo demás baja
    h = m.heroTitle.boundingRect().height
    y = 98 + h + 8
    if y < 186 then y = 186
    m.heroMeta.translation = [240, y]
    m.heroPlot.translation = [240, y + 44]
    lines = 3
    if y > 210 then lines = 2
    m.heroPlot.maxLines = lines
    ' imagen a la derecha, a todo lo alto
    if Left(back, 4) = "http" then
        setImage(m.heroImg, back, 640, 1280, "scaleToZoom")
    else if Left(poster, 4) = "http" then
        setImage(m.heroImg, poster, 1397, 427, "scaleToZoom")
    else
        m.heroImg.uri = ""
    end if
    first = "Ver ahora"
    if m.lib.progress[n.kind + ":" + n.xid] <> invalid then first = "Continuar"
    if m.heroBtnText <> first or m.heroBtns.items = invalid or m.heroBtns.items.Count() = 0 then
        m.heroBtnText = first
        m.heroBtns.items = [{ t: first, icon: "play_full" }, { t: "Más información", icon: "info" }]
    end if
end sub

sub setImage(p as object, uri as string, x as integer, w as integer, modo as string)
    if p.uri = uri and p.translation[0] = x then return
    p.uri = ""
    p.translation = [x, 0]
    p.loadWidth = w
    p.loadHeight = 640
    p.width = w
    p.loadDisplayMode = modo
    p.uri = uri
end sub

sub onRowSelect()
    f = m.rows.rowItemSelected
    it = m.rows.content.getChild(f[0]).getChild(f[1])
    if it <> invalid then openDetail(it, m.rows, false)
end sub

sub onHeroButton()
    n = m.heroItem
    if n = invalid then return
    openDetail(n, m.heroBtns, m.heroBtns.chosen = 0)
end sub

function inicioKey(key as string) as boolean
    if m.rows.isInFocusChain() then
        if key = "up" and m.heroBtns.items.Count() > 0 then
            m.heroBtns.index = 0
            m.heroBtns.setFocus(true)
            return true
        else if key = "back" then
            askExit()
            return true
        else if key = "options" then
            return true
        end if
    else if m.heroBtns.isInFocusChain() then
        if key = "down" then
            m.rows.setFocus(true)
            return true
        else if key = "up" then
            return true
        end if
    end if
    return false
end function
