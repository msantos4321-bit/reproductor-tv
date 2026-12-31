' Ficha de película o serie.

sub fichaBuild()
    if m.built.ficha = true then return
    m.built.ficha = true
    T = m.T
    g = m.pgDetail
    tRect(g, 0, 0, 1920, 1080, T.bg)
    m.dBack = tPoster(g, 0, 0, 1920, 1080, "", "scaleToZoom")
    tPoster(g, 0, 0, 1920, 1080, "pkg:/images/detail_shade.png", "scaleToFill")
    m.dPoster = tPoster(g, 1464, 96, 360, 540, "", "scaleToZoom")
    m.dPoster.failedBitmapUri = "pkg:/images/poster.png"
    m.dTitle = tParrafo(g, 96, 78, 1240, 56, T.txt, 2)
    m.dTitle.font = tFont(56, true)
    m.dTitle.lineSpacing = 0
    m.dMeta = tLabel(g, 96, 230, 1240, 28, T.txt2, "")
    m.dPlot = tParrafo(g, 96, 280, 1160, 28, T.txt, 3)
    m.dCast = tLabel(g, 96, 420, 1240, 24, T.txt2, "")
    m.dButtons = g.createChild("ButtonBar")
    m.dButtons.translation = [96, 484]
    m.dButtons.observeField("chosen", "onDetailButton")
    m.dSeries = g.createChild("Group")
    m.dSeasons = m.dSeries.createChild("ChipBar")
    m.dSeasons.translation = [96, 588]
    m.dSeasons.maxW = 1728
    m.dSeasons.observeField("focusedChip", "onSeasonFocus")
    m.dSeasons.observeField("chosen", "onSeasonChosen")
    m.dEps = m.dSeries.createChild("RowList")
    m.dEps.translation = [96, 676]
    m.dEps.itemComponentName = "CardItem"
    m.dEps.itemSize = [1728, 290]
    m.dEps.numRows = 1
    m.dEps.rowItemSize = [[360, 279]]
    m.dEps.rowItemSpacing = [[30, 0]]
    m.dEps.showRowLabel = [false]
    m.dEps.drawFocusFeedback = false
    m.dEps.rowFocusAnimationStyle = "floatingFocus"
    m.dEps.observeField("rowItemSelected", "onEpSelect")
    m.dEps.observeField("rowItemFocused", "onEpFocus")
    m.dEpPlot = tParrafo(g, 96, 966, 1500, 24, T.txt2, 2)
    m.dSpin = g.createChild("Spinner")
    m.dSpin.translation = [96, 484]
end sub

' it = tarjeta (ContentNode) ; from = dónde estaba el foco ; auto = reproducir en cuanto cargue
sub openDetail(it as object, from as object, auto as boolean)
    fichaBuild()
    title = it.title
    if it.hasField("name") then title = it.name
    ext = ""
    if it.hasField("ext") then ext = it.ext
    m.dItem = { kind: it.kind, xid: it.xid, sid: it.sid, title: title, poster: it.HDPosterUrl, ext: ext, year: "" }
    m.dFrom = from
    m.dAuto = auto
    m.mode = "detail"
    m.side.visible = false
    hidePages()
    m.pgDetail.visible = true
    m.dBack.uri = ""
    m.dPoster.uri = img(it.HDPosterUrl)
    m.dPoster.visible = true
    m.dTitle.text = title
    m.dMeta.text = ""
    m.dPlot.text = ""
    m.dCast.text = ""
    m.dEpPlot.text = ""
    m.dSeries.visible = false
    m.sEps = invalid
    m.sKeys = invalid
    m.sCont = invalid
    m.curEps = invalid
    m.epSel = 0
    m.dActions = []
    m.dButtons.items = []
    m.dSpin.active = true
    fichaLayout()
    m.pgDetail.focusable = true
    m.pgDetail.setFocus(true)
    if it.kind = "movie" then
        req("vinfo", api("get_vod_info") + "&vod_id=" + it.xid, { parse: true })
    else
        sid = it.sid
        if sid = "" then sid = it.xid
        m.dItem.kind = "series"
        m.dItem.xid = sid
        m.dItem.sid = sid
        req("sinfo", api("get_series_info") + "&series_id=" + sid, { parse: true })
    end if
end sub

sub closeDetail()
    m.pgDetail.visible = false
    m.side.visible = true
    m.mode = "home"
    s = m.section
    if s = "inicio" then
        m.pgHome.visible = true
        inicioRefresh()
    else if s = "buscar" then
        m.pgSearch.visible = true
    else if s = "espacio" then
        m.pgSpace.visible = true
        spaceBuild()
    else if s = "peliculas" or s = "series" then
        m.pgCat.visible = true
    end if
    f = m.dFrom
    if s = "espacio" then
        spaceFocus()
    else if f <> invalid then
        f.setFocus(true)
    else
        focusContent()
    end if
end sub

sub fichaLayout()
    h = m.dTitle.boundingRect().height
    y = 78 + h + 14
    m.dMeta.translation = [96, y]
    m.dPlot.translation = [96, y + 50]
    lines = 3
    if h > 100 then lines = 2
    m.dPlot.maxLines = lines
    ph = m.dPlot.boundingRect().height
    if m.dPlot.text = "" then ph = 0
    m.dCast.translation = [96, y + 62 + ph]
end sub

function castText(info as object) as string
    c = Str2(info.cast)
    if c = "" then c = Str2(info.actors)
    if c = "" then return ""
    return "Reparto: " + c
end function

sub fichaError(text as string)
    m.dSpin.active = false
    m.dMeta.text = text
    if m.dItem.kind = "movie" then
        if m.dItem.ext = "" then m.dItem.ext = "mp4"
        m.dActions = []
        refreshMovieButtons()
        acts = m.dActions
        items = m.dButtons.items
        acts.Push("retry")
        items.Push({ t: "Reintentar", icon: "refresh-cw" })
        setButtons(items, acts)
        m.dButtons.index = 0
    else
        m.dActions = ["retry"]
        m.dButtons.items = [{ t: "Reintentar", icon: "refresh-cw" }]
    end if
    fichaLayout()
    if m.mode = "detail" then m.dButtons.setFocus(true)
end sub

sub onVodInfo(d as object)
    if m.mode <> "detail" or m.dItem.kind <> "movie" then return
    if type(d) <> "roAssociativeArray" then
        fichaError("No se pudo cargar la información. Revisa el internet de la tele.")
        return
    end if
    m.dSpin.active = false
    info = d.info
    if type(info) <> "roAssociativeArray" then info = {}
    md = d.movie_data
    if type(md) = "roAssociativeArray" then
        if Str2(md.container_extension) <> "" then m.dItem.ext = Str2(md.container_extension)
    end if
    if m.dItem.ext = "" then m.dItem.ext = "mp4"
    yr = Left(Str2(info.releasedate), 4)
    m.dItem.year = yr
    m.dMeta.text = joinMeta([yr, durTxt(info.duration), genTxt(info.genre), ratingText(info.rating)])
    plot = Str2(info.plot)
    if plot = "" then plot = Str2(info.description)
    m.dPlot.text = plot
    m.dCast.text = castText(info)
    fichaImages(info, Str2(info.movie_image))
    fichaLayout()
    refreshMovieButtons()
    m.dButtons.index = 0
    m.dButtons.setFocus(true)
    if m.dAuto then
        m.dAuto = false
        detailAction(m.dActions[0])
    end if
end sub

sub fichaImages(info as object, poster as string)
    bd = ""
    if type(info.backdrop_path) = "roArray" and info.backdrop_path.Count() > 0 then bd = Str2(info.backdrop_path[0])
    if Left(poster, 4) = "http" then
        m.dPoster.uri = poster
        if m.dItem.kind = "series" then m.dItem.poster = poster
    end if
    ' con imagen de fondo, el cartel sobra
    if Left(bd, 4) = "http" then
        m.dBack.uri = bd
        m.dPoster.visible = false
    end if
end sub

function listKey() as string
    return m.dItem.kind + ":" + m.dItem.xid
end function

function listButton() as object
    if m.lib.mylist[listKey()] <> invalid then return { t: "Quitar de Mi espacio", icon: "check" }
    return { t: "Agregar a Mi espacio", icon: "plus" }
end function

sub setButtons(items as object, actions as object)
    i = m.dButtons.index
    m.dActions = actions
    m.dButtons.items = items
    if i < items.Count() then m.dButtons.index = i
end sub

sub refreshMovieButtons()
    p = m.lib.progress["movie:" + m.dItem.xid]
    items = [] : acts = []
    if p <> invalid then
        items.Push({ t: "Continuar en " + reloj(p.pos / 1000), icon: "play_full" }) : acts.Push("resume")
        items.Push({ t: "Desde el principio", icon: "rotate-ccw" }) : acts.Push("start")
    else
        items.Push({ t: "Ver", icon: "play_full" }) : acts.Push("start")
    end if
    items.Push(listButton()) : acts.Push("list")
    if seenIndex("movie", m.dItem.xid) >= 0 then
        items.Push({ t: "Quitar visto", icon: "eye" })
    else
        items.Push({ t: "Marcar visto", icon: "eye" })
    end if
    acts.Push("seen")
    setButtons(items, acts)
end sub

sub onSeriesInfo(d as object)
    if m.mode <> "detail" or m.dItem.kind <> "series" then return
    if type(d) <> "roAssociativeArray" or type(d.episodes) <> "roAssociativeArray" then
        ' algunos proveedores mandan las temporadas como lista
        if type(d) = "roAssociativeArray" and type(d.episodes) = "roArray" then
            o = {}
            n = 1
            for each s in d.episodes
                o[Str(n).Trim()] = s
                n = n + 1
            end for
            d.episodes = o
        else
            fichaError("No se pudo cargar la serie. Revisa el internet de la tele.")
            return
        end if
    end if
    m.dSpin.active = false
    info = d.info
    if type(info) <> "roAssociativeArray" then info = {}
    m.sInfo = info
    m.dMeta.text = joinMeta([Left(Str2(info.releaseDate), 4), genTxt(info.genre), ratingText(info.rating)])
    m.dPlot.text = Str2(info.plot)
    m.dCast.text = castText(info)
    fichaImages(info, Str2(info.cover))
    fichaLayout()
    ' temporadas en orden
    keys = []
    for each s in d.episodes
        if type(d.episodes[s]) = "roArray" and d.episodes[s].Count() > 0 then keys.Push({ k: s, n: Val(s) })
    end for
    keys.SortBy("n")
    m.sEps = d.episodes
    m.sKeys = []
    names = []
    for each o in keys
        m.sKeys.Push(o.k)
        names.Push("Temporada " + o.k)
    end for
    if m.sKeys.Count() = 0 then
        fichaError("Esta serie todavía no tiene episodios.")
        return
    end if
    findContinue()
    si = 0
    ei = 0
    if m.sCont <> invalid then
        f = findEpisode(Str2(m.sCont.id))
        if f <> invalid then
            for i = 0 to m.sKeys.Count() - 1
                if m.sKeys[i] = f.season then si = i
            end for
            ei = f.i
        end if
    end if
    m.dSeries.visible = true
    m.dSeasons.selected = si
    m.dSeasons.items = names
    m.curSeason = invalid
    fillEps(si)
    m.epSel = ei
    if ei > 0 then m.dEps.jumpToRowItem = [0, ei]
    refreshSeriesButtons()
    m.dButtons.index = 0
    m.dButtons.setFocus(true)
    if m.dAuto then
        m.dAuto = false
        detailAction(m.dActions[0])
    end if
end sub

' episodio en curso de esta serie (el más reciente)
sub findContinue()
    best = invalid
    for each k in m.lib.progress
        p = m.lib.progress[k]
        if p <> invalid and Str2(p.kind) = "episode" and Str2(p.sid) = m.dItem.sid then
            if best = invalid or p.up > best.up then best = p
        end if
    end for
    m.sCont = best
end sub

function selEpisode() as dynamic
    if m.curEps = invalid or m.epSel < 0 or m.epSel >= m.curEps.Count() then return invalid
    return m.curEps[m.epSel]
end function

sub refreshSeriesButtons()
    items = [] : acts = []
    if m.sCont <> invalid then
        items.Push({ t: "Continuar T" + Str2(m.sCont.s) + " E" + Str2(m.sCont.e) + " en " + reloj(m.sCont.pos / 1000), icon: "play_full" }) : acts.Push("resumeEp")
        items.Push({ t: "Desde el principio", icon: "rotate-ccw" }) : acts.Push("firstEp")
    else
        items.Push({ t: "Ver el primer episodio", icon: "play_full" }) : acts.Push("firstEp")
    end if
    items.Push(listButton()) : acts.Push("list")
    ep = selEpisode()
    if ep <> invalid then
        t = "Marcar visto E"
        if m.lib.watched[Str2(ep.id)] = true then t = "Quitar visto E"
        items.Push({ t: t + Str2(ep.episode_num), icon: "eye" }) : acts.Push("seen")
    end if
    setButtons(items, acts)
end sub

sub onSeasonFocus()
    if not m.dSeries.visible then return
    fillEps(m.dSeasons.index)
    m.epSel = 0
    m.dEps.jumpToRowItem = [0, 0]
    refreshSeriesButtons()
end sub

sub onSeasonChosen()
    m.dSeasons.selected = m.dSeasons.chosen
    onSeasonFocus()
    m.dEps.setFocus(true)
end sub

sub fillEps(si as integer)
    if m.sKeys = invalid or si < 0 or si >= m.sKeys.Count() then return
    m.curSeason = m.sKeys[si]
    eps = m.sEps[m.curSeason]
    m.curEps = eps
    root = CreateObject("roSGNode", "ContentNode")
    row = root.createChild("ContentNode")
    cover = img(m.dItem.poster)
    for each ep in eps
        n = row.createChild("ContentNode")
        num = Str2(ep.episode_num)
        t = Str2(ep.title)
        if t = "" then t = "Episodio " + num
        n.title = num + ". " + t
        id = Str2(ep.id)
        info = ep.info
        if type(info) <> "roAssociativeArray" then info = {}
        pic = Str2(info.movie_image)
        if Left(pic, 4) <> "http" then pic = cover
        n.HDPosterUrl = pic
        dur = durTxt(info.duration)
        frac = 0
        seen = false
        meta = dur
        p = m.lib.progress["episode:" + id]
        if p <> invalid and p.dur > 0 then
            frac = p.pos / p.dur
            meta = "Quedan " + mins(p.dur - p.pos)
        else if m.lib.watched[id] = true then
            seen = true
            meta = joinMeta([dur, "Visto"])
        end if
        n.addFields({ shape: "ep", meta: meta, frac: frac, seen: seen })
    end for
    m.dEps.content = root
    m.dEpPlot.text = ""
end sub

sub onEpFocus()
    f = m.dEps.rowItemFocused
    if f = invalid or f.Count() <> 2 then return
    m.epSel = f[1]
    ep = selEpisode()
    if ep = invalid then return
    plot = ""
    if type(ep.info) = "roAssociativeArray" then plot = Str2(ep.info.plot)
    m.dEpPlot.text = plot
    if not m.dButtons.isInFocusChain() then refreshSeriesButtons()
end sub

function epStart(ep as object) as integer
    p = m.lib.progress["episode:" + Str2(ep.id)]
    if p <> invalid then return Int(p.pos / 1000)
    return 0
end function

sub onEpSelect()
    f = m.dEps.rowItemSelected
    m.epSel = f[1]
    ep = selEpisode()
    if ep = invalid then return
    m.playFrom = m.dEps
    playEpisode(ep, m.curSeason, epStart(ep))
end sub

sub playEpisode(ep as object, season as dynamic, startSec as integer)
    ext = Str2(ep.container_extension)
    if ext = "" then ext = "mp4"
    num = Int(Val(Str2(ep.episode_num)))
    s = Int(Val(Str2(season)))
    t = Str2(ep.title)
    tag = "T" + Str(s).Trim() + " E" + Str(num).Trim()
    meta = { kind: "episode", id: Int(Val(Str2(ep.id))), sid: Int(Val(m.dItem.sid)), t: m.dItem.title, st: tag + " · " + t, img: m.dItem.poster, s: s, e: num }
    play(m.dItem.title, tag + " · " + t, streamUrl("series", Str2(ep.id), ext), fmt(ext), false, meta, startSec)
end sub

function findEpisode(epId as string) as object
    if m.sKeys = invalid then return invalid
    for each k in m.sKeys
        eps = m.sEps[k]
        for i = 0 to eps.Count() - 1
            if Str2(eps[i].id) = epId then return { ep: eps[i], season: k, i: i }
        end for
    end for
    return invalid
end function

' el episodio que sigue al que se está viendo (también de la temporada siguiente)
function followingEpisode(epId as string) as dynamic
    f = findEpisode(epId)
    if f = invalid then return invalid
    eps = m.sEps[f.season]
    if f.i + 1 < eps.Count() then return { ep: eps[f.i + 1], season: f.season }
    for i = 0 to m.sKeys.Count() - 2
        if m.sKeys[i] = f.season then
            k = m.sKeys[i + 1]
            return { ep: m.sEps[k][0], season: k }
        end if
    end for
    return invalid
end function

sub onDetailButton()
    a = m.dActions[m.dButtons.chosen]
    if a <> invalid then detailAction(a)
end sub

sub detailAction(a as string)
    m.playFrom = m.dButtons
    if a = "retry" then
        it = CreateObject("roSGNode", "ContentNode")
        it.title = m.dItem.title
        it.HDPosterUrl = m.dItem.poster
        it.addFields({ kind: m.dItem.kind, xid: m.dItem.xid, sid: m.dItem.sid, ext: m.dItem.ext })
        openDetail(it, m.dFrom, false)
    else if a = "list" then
        k = listKey()
        if m.lib.mylist[k] <> invalid then
            libPut("mylist", k, invalid, true)
        else
            libPut("mylist", k, { kind: m.dItem.kind, id: Int(Val(m.dItem.xid)), title: m.dItem.title, image: m.dItem.poster, added: nowMs() }, false)
        end if
        if m.dItem.kind = "movie" then refreshMovieButtons() else refreshSeriesButtons()
    else if a = "seen" then
        if m.dItem.kind = "movie" then
            on = seenIndex("movie", m.dItem.xid) < 0
            setSeen("movie", m.dItem.xid, m.dItem.title, m.dItem.poster, on)
            if on and m.lib.progress["movie:" + m.dItem.xid] <> invalid then libPut("progress", "movie:" + m.dItem.xid, invalid, true)
            refreshMovieButtons()
        else
            ep = selEpisode()
            if ep = invalid then return
            id = Str2(ep.id)
            if m.lib.watched[id] = true then
                libPut("watched", id, invalid, true)
            else
                libPut("watched", id, { w: true }, false)
                if m.lib.progress["episode:" + id] <> invalid then libPut("progress", "episode:" + id, invalid, true)
            end if
            detailRefresh()
        end if
    else if a = "start" or a = "resume" then
        st = 0
        p = m.lib.progress["movie:" + m.dItem.xid]
        if a = "resume" and p <> invalid then st = Int(p.pos / 1000)
        ext = m.dItem.ext
        if ext = "" then ext = "mp4"
        meta = { kind: "movie", id: Int(Val(m.dItem.xid)), sid: 0, t: m.dItem.title, st: Str2(m.dItem.year), img: m.dItem.poster, s: 0, e: 0 }
        play(m.dItem.title, m.dItem.year, streamUrl("movie", m.dItem.xid, ext), fmt(ext), false, meta, st)
    else if a = "resumeEp" and m.sCont <> invalid then
        f = findEpisode(Str2(m.sCont.id))
        if f <> invalid then playEpisode(f.ep, f.season, Int(m.sCont.pos / 1000))
    else if a = "firstEp" then
        if m.sKeys <> invalid and m.sKeys.Count() > 0 then
            eps = m.sEps[m.sKeys[0]]
            if eps <> invalid and eps.Count() > 0 then playEpisode(eps[0], m.sKeys[0], 0)
        end if
    end if
end sub

' Después de ver o marcar: episodio en curso, avance y marcas al día
sub detailRefresh()
    if m.mode <> "detail" or m.dItem = invalid then return
    if m.dItem.kind = "movie" then
        refreshMovieButtons()
    else if m.sKeys <> invalid and m.sKeys.Count() > 0 then
        findContinue()
        i = m.epSel
        si = m.dSeasons.index
        if m.sCont <> invalid then
            f = findEpisode(Str2(m.sCont.id))
            if f <> invalid then
                i = f.i
                for k = 0 to m.sKeys.Count() - 1
                    if m.sKeys[k] = f.season then si = k
                end for
                m.dSeasons.selected = si
            end if
        end if
        fillEps(si)
        m.epSel = i
        m.dEps.jumpToRowItem = [0, i]
        refreshSeriesButtons()
    end if
end sub

function detailKey(key as string) as boolean
    if key = "back" then
        closeDetail()
        return true
    end if
    series = m.dSeries.visible
    if key = "down" then
        if m.dButtons.isInFocusChain() and series then
            m.dSeasons.setFocus(true)
        else if m.dSeasons.isInFocusChain() then
            m.dEps.setFocus(true)
        end if
        return true
    else if key = "up" then
        if m.dEps.isInFocusChain() then
            m.dSeasons.setFocus(true)
        else if m.dSeasons.isInFocusChain() then
            m.dButtons.setFocus(true)
        end if
        return true
    end if
    return true
end function
