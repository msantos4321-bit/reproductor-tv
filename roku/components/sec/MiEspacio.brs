' Mi espacio: lo del perfil. Para seguir hoy, seguir viendo, series y películas por género,
' canales, equipos y peleas, y al final lo ya visto.

sub spaceBuildOnce()
    if m.built.space = true then return
    m.built.space = true
    T = m.T
    g = m.pgSpace
    genInit()
    m.spHead = g.createChild("Group")
    m.meAv = tPoster(m.spHead, 240, 50, 64, 64, "pkg:/images/circ.png")
    m.meIni = tLabel(m.spHead, 240, 50, 64, 32, T.oscuro, "", true)
    m.meIni.height = 64 : m.meIni.horizAlign = "center" : m.meIni.vertAlign = "center"
    m.meName = tLabel(m.spHead, 324, 50, 700, 40, T.txt, "Mi espacio", true)
    m.meName.height = 64 : m.meName.vertAlign = "center"
    m.meSub = tLabel(m.spHead, 1024, 50, 800, 24, T.txt2, "")
    m.meSub.height = 64 : m.meSub.vertAlign = "center" : m.meSub.horizAlign = "right"
    ' destacado
    m.feat = g.createChild("Group")
    tPanel(m.feat, 240, 128, 1584, 320, T.sup)
    m.ftImg = tPoster(m.feat, 260, 148, 187, 280, "", "scaleToZoom")
    m.ftImg.failedBitmapUri = "pkg:/images/poster.png"
    m.ftKick = tLabel(m.feat, 480, 150, 1310, 24, T.acento, "", true)
    m.ftTitle = tLabel(m.feat, 480, 184, 1310, 40, T.txt, "", true)
    m.ftMeta = tLabel(m.feat, 480, 238, 600, 24, T.txt2, "")
    m.ftTrack = tRect(m.feat, 480, 278, 480, 8, T.supAlta)
    m.ftBar = tRect(m.feat, 480, 278, 0, 8, T.acento)
    m.ftPlot = tParrafo(m.feat, 480, 296, 1300, 24, T.txt2, 2)
    m.ftBtns = m.feat.createChild("ButtonBar")
    m.ftBtns.translation = [480, 368]
    m.ftBtns.observeField("chosen", "onFeatButton")
    m.spChips = g.createChild("ChipBar")
    m.spChips.maxW = 1584
    m.spChips.items = ["Todo", "Series", "Películas", "Canales", "Deportes y peleas"]
    m.spChips.observeField("chosen", "onSpaceChip")
    m.meRows = g.createChild("RowList")
    m.meRows.itemComponentName = "CardItem"
    m.meRows.itemSize = [1584, 460]
    m.meRows.numRows = 2
    m.meRows.itemSpacing = [0, 26]
    m.meRows.rowItemSpacing = [[28, 0]]
    m.meRows.showRowLabel = [true]
    m.meRows.rowLabelOffset = [[0, 16]]
    m.meRows.rowLabelColor = T.txt
    m.meRows.rowLabelFont = tFont(32, true)
    m.meRows.drawFocusFeedback = false
    m.meRows.vertFocusAnimationStyle = "fixedFocus"
    m.meRows.rowFocusAnimationStyle = "floatingFocus"
    m.meRows.observeField("rowItemFocused", "spaceCollapse")
    m.meRows.observeField("rowItemSelected", "onSpaceSelect")
    m.spEmpty = g.createChild("StateView")
    m.spEmpty.translation = [582, 340]
    m.spEmpty.observeField("action", "onSpaceEmpty")
    m.spFilterI = 0
    m.featMode = ""
    m.suggest = invalid
    m.favNode = invalid
    m.favAsked = false
end sub

sub spaceOpen()
    spaceBuildOnce()
    m.pgSpace.visible = true
    m.suggest = invalid
    m.spFilterI = 0
    m.spChips.selected = 0
    m.spChips.index = 0
    m.favAsked = false
    m.favNode = invalid
    if m.teams.Count() > 0 and not m.sp.loaded then spLoadBoard()
    spaceBuild()
    m.meRows.jumpToRowItem = [0, 0]
    spaceCollapsed(false)
end sub

sub spaceFocus()
    if m.spEmpty.state <> invalid and m.spEmpty.state.Count() > 0 and m.spEmpty.hasButton then
        m.spEmpty.setFocus(true)
    else if m.meRows.content <> invalid and m.meRows.content.getChildCount() > 0 and (m.spWasRows = true or m.feat.visible = false or m.ftBtns.items.Count() = 0) then
        m.meRows.setFocus(true)
    else if m.ftBtns.items.Count() > 0 and m.feat.visible then
        m.ftBtns.setFocus(true)
    else
        m.spChips.setFocus(true)
    end if
end sub

sub onSpaceEmpty()
    openSection("peliculas", true)
end sub

' canales favoritos con su programa: se arman con la lista completa del proveedor
sub spaceNeedFavs()
    if m.lib.favch.Count() = 0 or m.favAsked then return
    m.favAsked = true
    req("chsp", api("get_live_streams"), { parse: true, nodes: "live", keep: m.lib.favch, favs: m.lib.favch, limit: 24 })
end sub

sub onSpaceChannels(r as object)
    if r.ok <> true then return
    m.favNode = r.node
    if m.section = "espacio" and m.pgSpace.visible and m.mode = "home" then
        spaceBuild()
        epgNeed(m.favNode, 0, 11, false)
    end if
end sub

sub spaceBoard()
    if m.teams.Count() > 0 then spaceBuild()
end sub

' Géneros ya sabidos de este proveedor y esta cuenta (guardados en la tele)
sub genInit()
    m.genres = {}
    m.genAsked = {}
    m.genTasks = []
    s = ParseJson("{""g"":{}}")
    t = rget("gen")
    if t <> "" then s = ParseJson(t)
    if type(s) = "roAssociativeArray" and s.q = m.server + "|" + m.user and type(s.g) = "roAssociativeArray" then
        for each k in s.g
            m.genres[k] = { genre: s.g[k], plot: "", back: "", cached: true }
        end for
    end if
end sub

sub genSave()
    g = {}
    g.SetModeCaseSensitive()
    n = 0
    for each k in m.genres
        if n >= 160 then exit for
        g[k] = m.genres[k].genre
        n = n + 1
    end for
    rset("gen", FormatJson({ q: m.server + "|" + m.user, g: g }))
end sub

' Solo se pide lo que falta (force: también lo guardado, para traer la sinopsis)
sub spaceNeedGenres(list as object, force = false as boolean)
    items = []
    for each s in list
        kind = Str2(s.kind) : id = Str2(s.id)
        k = kind + ":" + id
        x = m.genres[k]
        if (x = invalid or (force and x.cached = true)) and not m.genAsked.DoesExist(k) then
            m.genAsked[k] = true
            items.Push({ kind: kind, id: id })
        end if
    end for
    if items.Count() = 0 then return
    t = CreateObject("roSGNode", "GenreTask")
    t.base = api("")
    t.items = items
    t.observeField("res", "onGenres")
    m.genTasks.Push(t)   ' se guardan todas: ninguna se pierde
    t.control = "RUN"
end sub

sub onGenres(e as object)
    r = e.getData()
    if r = invalid or m.genres = invalid then return
    for each k in r
        m.genres[k] = r[k]
    end for
    genSave()
    if m.section = "espacio" and m.pgSpace.visible and m.mode = "home" then spaceBuild()
end sub

' Un bloque (series o películas): con 8 o más se parte por género; si no, una sola fila
function genreRows(list as object, nombre as string) as object
    if list.Count() = 0 then return []
    if list.Count() < 8 then return [{ t: nombre, items: list }]
    by = {}
    by.SetModeCaseSensitive()
    orden = []
    for each s in list
        g = "Otros"
        x = m.genres[Str2(s.kind) + ":" + Str2(s.id)]
        ' mientras no se sabe el género, todo junto
        if x <> invalid then g = x.genre
        if by[g] = invalid then
            by[g] = []
            orden.Push(g)
        end if
        by[g].Push(s)
    end for
    big = []
    for each g in orden
        if g <> "Otros" and by[g].Count() >= 3 then big.Push({ g: g, n: by[g].Count() })
    end for
    big.SortBy("n", "r")
    out = []
    used = {}
    used.SetModeCaseSensitive()
    for each b in big
        out.Push({ t: nombre + " · " + b.g, items: by[b.g] })
        used[b.g] = true
    end for
    rest = []
    for each s in list
        x = m.genres[Str2(s.kind) + ":" + Str2(s.id)]
        g = "Otros"
        if x <> invalid then g = x.genre
        if not used.DoesExist(g) then rest.Push(s)
    end for
    if rest.Count() > 0 then
        t = "Más " + LCase(Left(nombre, 1)) + Mid(nombre, 2)
        if out.Count() = 0 then t = nombre
        out.Push({ t: t, items: rest })
    end if
    return out
end function

sub spaceRow(root as object, sizes as object, heights as object, title as string, size as object, height as integer)
    addRow(root, title)
    sizes.Push(size)
    heights.Push(height)
end sub

sub spaceBuild()
    spaceBuildOnce()
    if m.genres = invalid then genInit()
    T = m.T
    nm = m.profName
    m.meName.text = "Mi espacio"
    if nm <> "" then
        m.meName.text = "El espacio de " + nm
        m.meIni.text = UCase(Left(nm, 1))
    else
        m.meIni.text = "Yo"
    end if
    m.meAv.blendColor = T.acento

    cont = continueList()
    saved = savedList()
    series = [] : movies = []
    for each s in saved
        if Str2(s.kind) = "series" then
            series.Push(s)
        else if seenIndex("movie", Str2(s.id)) < 0 then
            movies.Push(s)
        end if
    end for
    m.meSub.text = joinMeta([spPlural(series.Count(), "serie", "series"), spPlural(movies.Count(), "película", "películas"), spPlural(m.lib.favch.Count(), "canal", "canales")])
    spaceNeedGenres(saved)
    spaceNeedFavs()

    ' dónde estaba el foco
    keepRow = "" : keepR = 0 : keepC = 0
    had = m.meRows.isInFocusChain()
    f = m.meRows.rowItemFocused
    if f <> invalid and f.Count() = 2 and m.meRows.content <> invalid then
        keepR = f[0] : keepC = f[1]
        r = m.meRows.content.getChild(keepR)
        if r <> invalid then keepRow = r.title
    end if

    root = CreateObject("roSGNode", "ContentNode")
    sizes = [] : heights = []
    fi = m.spFilterI
    if cont.Count() > 0 and fi = 0 then
        spaceRow(root, sizes, heights, "Seguir viendo", [400, 265], 326)
        row = root.getChild(root.getChildCount() - 1)
        for each p in cont
            if row.getChildCount() >= 20 then exit for
            n = progressNode(row, p)
            n.addFields({ act: "open", rm: "progress" })
        end for
    end if
    blocks = []
    if fi = 0 or fi = 1 then blocks.Append(genreRows(series, "Series"))
    if fi = 0 or fi = 2 then blocks.Append(genreRows(movies, "Películas"))
    for each b in blocks
        spaceRow(root, sizes, heights, b.t, [232, 388], 448)
        row = root.getChild(root.getChildCount() - 1)
        for each s in b.items
            n = savedNode(row, s)
            n.addFields({ act: "open", rm: "mylist" })
        end for
    end for
    if (fi = 0 or fi = 3) and m.favNode <> invalid and m.lib.favch.Count() > 0 then
        cards = []
        for i = 0 to m.favNode.getChildCount() - 1
            c = m.favNode.getChild(i)
            if m.lib.favch[c.xid] = true then cards.Push(c)
        end for
        if cards.Count() > 0 then
            spaceRow(root, sizes, heights, "Mis canales", [320, 225], 290)
            row = root.getChild(root.getChildCount() - 1)
            for each c in cards
                x = epgNow(c.xid)
                note = ""
                if x.cur <> invalid then note = x.cur.t
                n = row.createChild("ContentNode")
                n.title = c.title
                n.HDPosterUrl = c.HDPosterUrl
                n.addFields({ shape: "logo", kind: "live", xid: c.xid, sid: "", num: c.num, note: note, act: "live", rm: "favch", rev: 0 })
            end for
        end if
    end if
    if fi = 0 or fi = 4 then
        cards = []
        for each eq in spTeamList()
            e = spTeamEvent(eq.lg + ":" + eq.id)
            meta = "Sin partidos en estos días"
            if e <> invalid then
                rival = e.h
                if spS(e.h.id) = eq.id then rival = e.a
                if e.st = "in" then
                    meta = "En vivo ahora"
                else if e.st = "pre" then
                    meta = spWhen(e.t) + " · vs " + spS(rival.n)
                else
                    meta = "Último: vs " + spS(rival.n)
                end if
            end if
            cards.Push({ title: spS(eq.n), meta: meta, icon: "trophy", act: "team", lg: eq.lg, id: eq.id })
        end for
        for each p in m.fights
            cuando = p.date
            cards.Push({ title: p.name, meta: p.org + " · " + pelFecha(cuando, p.timed, false), icon: "swords", act: "fight", lg: "", id: p.id })
        end for
        if cards.Count() > 0 then
            spaceRow(root, sizes, heights, "Mis equipos y peleas", [400, 180], 244)
            row = root.getChild(root.getChildCount() - 1)
            for each c in cards
                n = row.createChild("ContentNode")
                n.title = c.title
                n.addFields({ shape: "setting", meta: c.meta, icon: c.icon, act: c.act, rm: c.act, xid: c.id, lg: c.lg, kind: c.act })
            end for
        end if
    end if
    if m.seen.Count() > 0 and (fi = 0 or fi = 2) then
        spaceRow(root, sizes, heights, "Ya vistas", [232, 388], 448)
        row = root.getChild(root.getChildCount() - 1)
        for each s in m.seen
            n = savedNode(row, s)
            n.setFields({ badge: "" })
            n.addFields({ seen: true, act: "open", rm: "seen" })
        end for
    end if

    nothing = (cont.Count() = 0 and saved.Count() = 0 and m.seen.Count() = 0 and m.lib.favch.Count() = 0 and m.teams.Count() = 0 and m.fights.Count() = 0)
    m.spChips.visible = not nothing
    if root.getChildCount() > 0 then
        m.meRows.rowItemSize = sizes
        m.meRows.rowHeights = heights
    end if
    m.meRows.content = root
    if nothing then
        m.feat.visible = false
        m.spEmpty.translation = [582, 340]
        m.spEmpty.state = { icon: "bookmark", title: "Todavía está vacío", text: "Aquí vive lo tuyo: las series, películas, canales, equipos y peleas que guardes.", button: "Ver películas", bicon: "film" }
        if had then m.spEmpty.setFocus(true)
        return
    end if
    if root.getChildCount() = 0 then
        m.spEmpty.translation = [582, 640]
        if fi = 3 and m.lib.favch.Count() > 0 and m.favNode = invalid then
            m.spEmpty.state = { load: "Cargando tus canales…" }
        else
            txt = ["", "En una serie elige «Agregar a Mi espacio».", "En una película elige «Agregar a Mi espacio».", "En En vivo presiona el botón * sobre un canal.", "Sigue equipos en Deportes o guarda peleas en Peleas."]
            m.spEmpty.state = { title: "Nada por aquí todavía", text: txt[fi] }
        end if
        if had then m.spChips.setFocus(true)
    else
        m.spEmpty.state = {}
    end if
    ' regresa el foco al mismo lugar
    if keepRow <> "" and root.getChildCount() > 0 then
        r = -1
        for i = 0 to root.getChildCount() - 1
            if root.getChild(i).title = keepRow then r = i
        end for
        if r < 0 then r = keepR
        if r > root.getChildCount() - 1 then r = root.getChildCount() - 1
        c = keepC
        if c > root.getChild(r).getChildCount() - 1 then c = root.getChild(r).getChildCount() - 1
        m.meRows.jumpToRowItem = [r, c]
        if had then m.meRows.setFocus(true)
    end if
    featPaint()
    spaceCollapse()
end sub

' Destacado «Para seguir hoy» (o la sugerencia de «Elige por mí»)
sub featPaint()
    had = m.ftBtns.isInFocusChain()
    it = invalid
    kick = "PARA SEGUIR HOY"
    btn = "Continuar"
    frac = -1.0
    meta = ""
    cont = continueList()
    if m.suggest <> invalid then
        s = m.suggest
        kick = "TE PROPONGO"
        it = { kind: s.kind, xid: s.id, sid: s.id, title: s.title, poster: img(s.image) }
        btn = "Ver"
        if s.kind = "series" then meta = "Serie" else meta = "Película"
    else if cont.Count() > 0 then
        p = cont[0]
        it = { kind: Str2(p.kind), xid: Str2(p.id), sid: Str2(p.sid), title: Str2(p.t), poster: img(p.img) }
        if p.dur > 0 then frac = p.pos / p.dur
        meta = "Quedan " + mins(p.dur - p.pos)
        if it.kind = "episode" then meta = "T" + Str2(p.s) + " E" + Str2(p.e) + " · " + meta
    else
        for each s in savedList()
            if seenIndex(Str2(s.kind), Str2(s.id)) < 0 then
                it = { kind: Str2(s.kind), xid: Str2(s.id), sid: Str2(s.id), title: Str2(s.title), poster: img(s.image) }
                btn = "Ver"
                if it.kind = "series" then meta = "Serie sin empezar" else meta = "Película sin empezar"
                exit for
            end if
        end for
    end if
    m.featItem = it
    if it = invalid then
        m.featVisible = false
        m.ftBtns.items = []
        m.feat.visible = false
        return
    end if
    m.featVisible = true
    m.ftKick.text = kick
    m.ftTitle.text = it.title
    m.ftImg.uri = it.poster
    plot = ""
    key = it.kind + ":" + it.xid
    if it.kind = "episode" then key = "series:" + it.sid
    x = m.genres[key]
    if x <> invalid then
        plot = x.plot
        if x.genre <> "Otros" then meta = joinMeta([meta, x.genre])
    end if
    if x = invalid or x.cached = true then
        if it.kind <> "episode" then spaceNeedGenres([{ kind: it.kind, id: it.xid }], true) else spaceNeedGenres([{ kind: "series", id: it.sid }], true)
    end if
    m.ftMeta.text = meta
    m.ftPlot.text = plot
    m.ftTrack.visible = frac >= 0
    m.ftBar.visible = frac >= 0
    if frac >= 0 then m.ftBar.width = 480 * frac
    if m.suggest <> invalid then
        m.ftBtns.items = [{ t: btn, icon: "play_full" }, { t: "Otra opción", icon: "refresh-cw" }, { t: "Volver", icon: "rotate-ccw" }]
    else
        m.ftBtns.items = [{ t: btn, icon: "play_full" }, { t: "Elige por mí", icon: "star" }]
    end if
    if had then m.ftBtns.setFocus(true)
end sub

' Al bajar a las filas de abajo, el destacado se guarda para dar espacio
sub spaceCollapse()
    f = m.meRows.rowItemFocused
    r = 0
    if f <> invalid and f.Count() = 2 then r = f[0]
    spaceCollapsed(r > 0 and m.meRows.isInFocusChain())
end sub

sub spaceCollapsed(on as boolean)
    show = (not on) and m.featVisible = true and m.spChips.visible
    m.feat.visible = show
    y = 134
    if show then y = 466
    m.spChips.translation = [240, y]
    m.meRows.translation = [240, y + 66]
end sub

sub spaceElige()
    cands = []
    started = {}
    for each p in continueList()
        if Str2(p.kind) = "episode" then started["series:" + Str2(p.sid)] = true else started["movie:" + Str2(p.id)] = true
    end for
    for each s in savedList()
        k = Str2(s.kind) + ":" + Str2(s.id)
        if not started.DoesExist(k) and seenIndex(Str2(s.kind), Str2(s.id)) < 0 then cands.Push({ kind: Str2(s.kind), id: Str2(s.id), title: Str2(s.title), image: Str2(s.image) })
    end for
    ' si no hay guardados sin empezar, de lo recién agregado
    if cands.Count() < 2 and m.recentMovies <> invalid then
        for each it in m.recentMovies
            id = Str2(it.stream_id)
            if not started.DoesExist("movie:" + id) and seenIndex("movie", id) < 0 and m.lib.mylist["movie:" + id] = invalid then cands.Push({ kind: "movie", id: id, title: Str2(it.name), image: Str2(it.stream_icon) })
        end for
    end if
    if cands.Count() = 0 then
        sheetOpen("info", "Nada nuevo que proponer", "Ya empezaste todo lo que tienes guardado. Agrega algo más a Mi espacio.", ["Entendido"], invalid)
        return
    end if
    i = Rnd(cands.Count()) - 1
    if m.suggest <> invalid and cands.Count() > 1 and cands[i].id = m.suggest.id then i = (i + 1) mod cands.Count()
    m.suggest = cands[i]
    featPaint()
    m.ftBtns.index = 0
    m.ftBtns.setFocus(true)
end sub

sub onFeatButton()
    i = m.ftBtns.chosen
    if i = 0 then
        it = m.featItem
        if it = invalid then return
        n = CreateObject("roSGNode", "ContentNode")
        n.title = it.title
        n.HDPosterUrl = it.poster
        n.addFields({ kind: it.kind, xid: it.xid, sid: it.sid, ext: "" })
        m.spWasRows = false
        openDetail(n, m.ftBtns, true)
    else if i = 1 then
        spaceElige()
    else
        m.suggest = invalid
        featPaint()
        m.ftBtns.index = 0
        m.ftBtns.setFocus(true)
    end if
end sub

sub onSpaceChip()
    m.spFilterI = m.spChips.chosen
    m.spChips.selected = m.spFilterI
    spaceBuild()
    m.meRows.jumpToRowItem = [0, 0]
end sub

function spaceFocused() as dynamic
    f = m.meRows.rowItemFocused
    if f = invalid or f.Count() <> 2 or m.meRows.content = invalid then return invalid
    r = m.meRows.content.getChild(f[0])
    if r = invalid then return invalid
    return r.getChild(f[1])
end function

sub onSpaceSelect()
    it = spaceFocused()
    if it = invalid then return
    m.spWasRows = true
    if it.act = "open" then
        openDetail(it, m.meRows, false)
    else if it.act = "live" then
        m.playFrom = m.meRows
        playLiveFrom(it.getParent(), m.meRows.rowItemSelected[1])
    else if it.act = "team" then
        t = m.teams[it.lg + ":" + it.xid]
        openSection("deportes", false)
        m.spFilters.setFocus(true)
        if t <> invalid then ipOpen({ kind: "team", lg: it.lg, id: it.xid, t: t, tab: "" }, false)
    else if it.act = "fight" then
        m.pelOpenId = it.xid
        openSection("peleas", true)
    end if
end sub

' Botón * : quitar sin perder el foco
sub spaceRemove()
    it = spaceFocused()
    if it = invalid then return
    if it.rm = "progress" then
        key = it.kind + ":" + it.xid
        libPut("progress", key, invalid, true)
    else if it.rm = "mylist" then
        libPut("mylist", it.kind + ":" + it.xid, invalid, true)
    else if it.rm = "seen" then
        setSeen(it.kind, it.xid, "", "", false)
    else if it.rm = "favch" then
        libPut("favch", it.xid, invalid, true)
        m.liveCache.Delete("fav")
    else if it.rm = "fight" then
        i = fightIndex(it.xid)
        if i >= 0 then m.fights.Delete(i)
        saveExtras()
    else if it.rm = "team" then
        t = m.teams[it.lg + ":" + it.xid]
        if t <> invalid then spToggleTeam(it.lg, t)
    end if
    spaceBuild()
end sub

function spaceKey(key as string) as boolean
    hasRows = (m.meRows.content <> invalid and m.meRows.content.getChildCount() > 0)
    m.spWasRows = false
    if m.meRows.isInFocusChain() then
        if key = "up" or key = "back" then
            m.meRows.jumpToRowItem = [0, 0]
            m.spChips.setFocus(true)
            spaceCollapsed(false)
            return true
        else if key = "options" then
            spaceRemove()
            return true
        end if
    else if m.spChips.isInFocusChain() then
        if key = "down" then
            if hasRows then
                m.meRows.setFocus(true)
                spaceCollapse()
            end if
            return true
        else if key = "up" then
            if m.feat.visible then m.ftBtns.setFocus(true)
            return true
        end if
    else if m.ftBtns.isInFocusChain() then
        if key = "down" then
            m.spChips.setFocus(true)
            return true
        else if key = "up" then
            return true
        end if
    end if
    return false
end function

' llegó la guía de un canal favorito: solo se cambia su tarjeta
sub spaceEpg(id as string)
    if m.meRows.content = invalid then return
    for ri = 0 to m.meRows.content.getChildCount() - 1
        row = m.meRows.content.getChild(ri)
        if row.title = "Mis canales" then
            for i = 0 to row.getChildCount() - 1
                c = row.getChild(i)
                if c.xid = id then
                    x = epgNow(id)
                    if x.cur <> invalid then
                        c.note = x.cur.t
                        c.rev = c.rev + 1
                    end if
                end if
            end for
        end if
    end for
end sub
