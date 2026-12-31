' En vivo: categorías, canales con el programa de ahora y vista del canal enfocado.
' Aquí también están los canales por categoría y la guía (EPG) que usa la pantalla Guía.

' ---------------- categorías y canales (compartidos con Guía) ----------------
sub liveLoadCats()
    req("lcats", api("get_live_categories"), { parse: true })
end sub

sub onLiveCats(code as integer, data as object)
    if type(data) <> "roArray" then
        s = { title: "No se pudieron cargar los canales", text: "Tu proveedor no contestó. Revisa el internet de la tele e inténtalo de nuevo.", button: "Reintentar" }
        if m.section = "envivo" then
            m.liveState.state = s
            if liveWaiting(m.pgLive) then m.liveState.setFocus(true)
        else if m.section = "guia" then
            m.guideState.state = s
            if liveWaiting(m.pgGuide) then m.guideState.setFocus(true)
        end if
        return
    end if
    cats = [{ id: "", name: "Todos" }, { id: "fav", name: "Favoritos" }]
    hideSports = rget("sportsHide") <> "0"
    sportRe = spSportRe()
    adultRe = spAdultRe()
    for each it in data
        nm = Str2(it.category_name)
        if not (hideSports and spIsSportCat(nm, sportRe, adultRe)) then cats.Push({ id: Str2(it.category_id), name: nm })
    end for
    m.liveCats = cats
    ' abre en la última categoría que usó; la primera vez, en la primera del proveedor
    m.liveCat = 0
    if cats.Count() > 2 then m.liveCat = 2
    last = rget("liveCat")
    for i = 0 to cats.Count() - 1
        if "=" + cats[i].id = last then m.liveCat = i
    end for
    if m.section = "envivo" then
        liveChips()
        liveLoad()
    else if m.section = "guia" then
        guideChips()
        guideLoad()
    end if
end sub

function liveWaiting(page as object) as boolean
    return page.visible and m.mode = "home" and not m.side.isInFocusChain() and m.sheetNode = invalid and not m.video.visible
end function

sub chRequest(cat as string)
    u = api("get_live_streams")
    if cat <> "" and cat <> "fav" then u = u + "&category_id=" + cat
    opts = { parse: true, nodes: "live", chunk: true, favs: m.lib.favch }
    if cat = "fav" then
        opts.keep = m.lib.favch
        opts.chunk = false
    end if
    req("ch:" + cat, u, opts)
end sub

sub onChannels(cat as string, r as object)
    node = invalid
    if r.ok = true then
        node = r.node
        m.liveCache[cat] = node
    end if
    if m.section = "envivo" and m.liveCats <> invalid and m.liveCats[m.liveCat].id = cat then liveShow(node)
    if m.section = "guia" and m.liveCats <> invalid and m.liveCats[m.guideCat].id = cat then guideShow(node)
end sub

' solo los canales que están a la vista: la lista puede tener miles
sub markFavs(node as object, desde as integer, hasta as integer)
    if desde < 0 then desde = 0
    if hasta > node.getChildCount() - 1 then hasta = node.getChildCount() - 1
    for i = desde to hasta
        c = node.getChild(i)
        si = (m.lib.favch[c.xid] = true)
        if c.fav <> si then
            c.fav = si
            c.rev = c.rev + 1
        end if
    end for
end sub

sub toggleFav(c as object)
    on = not (m.lib.favch[c.xid] = true)
    if on then
        libPut("favch", c.xid, { f: true }, false)
    else
        libPut("favch", c.xid, invalid, true)
    end if
    c.fav = on
    c.rev = c.rev + 1
    m.liveCache.Delete("fav")
end sub

sub liveFavs()
    if m.liveCats = invalid then return
    node = m.liveCache[m.liveCats[m.liveCat].id]
    if node <> invalid and m.chList.content <> invalid then epgVisible()
end sub

' ---------------- guía de programas ----------------
' Pide solo lo que está a la vista y recuerda lo ya pedido (10 minutos)
sub epgNeed(node as object, desde as integer, hasta as integer, day as boolean)
    if node = invalid then return
    if desde < 0 then desde = 0
    if hasta > node.getChildCount() - 1 then hasta = node.getChildCount() - 1
    ids = []
    now = nowSec()
    for i = desde to hasta
        c = node.getChild(i)
        e = m.epg[c.xid]
        stale = (e = invalid or now - e.at > 600 or (day and not e.day))
        w = m.epgWait[c.xid]
        if stale and (w = invalid or now - w.at > 25 or (day and not w.day)) then
            ids.Push(c.xid)
            m.epgWait[c.xid] = { at: now, day: day }
        else if e <> invalid then
            epgApply(c)
        end if
    end for
    if ids.Count() = 0 then return
    if m.epgTask = invalid then
        m.epgTask = CreateObject("roSGNode", "EpgTask")
        m.epgTask.base = api("")
        m.epgTask.observeField("res", "onEpg")
        m.epgTask.ask = { ids: ids, day: day }
        m.epgTask.control = "RUN"
    else
        m.epgTask.ask = { ids: ids, day: day }
    end if
end sub

sub onEpg(ev as object)
    if m.epgTask = invalid or not ev.getRoSGNode().isSameNode(m.epgTask) then return
    r = m.epgTask.res
    if r = invalid or r.id = invalid then return
    old = m.epg[r.id]
    ' una consulta corta no borra la guía del día
    if not (old <> invalid and old.day and not r.day and nowSec() - old.at < 600) then
        m.epg[r.id] = { at: nowSec(), list: r.list, day: r.day }
    end if
    m.epgWait.Delete(r.id)
    if m.video.visible and m.live <> invalid and m.ban.visible and liveCh().xid = r.id then showBanner()
    if m.section = "espacio" and m.pgSpace.visible and m.mode = "home" then spaceEpg(r.id)
    if m.section = "envivo" and m.pgLive.visible then
        epgRefreshVisible()
    else if m.section = "guia" and m.pgGuide.visible then
        m.guideDirty.control = "start"
    end if
end sub

' programa de ahora y el que sigue
function epgNow(id as string) as object
    out = { cur: invalid, sig: invalid }
    e = m.epg[id]
    if e = invalid then return out
    now = nowSec()
    for each p in e.list
        if p.s <= now and p.e > now then
            out.cur = p
        else if p.s > now then
            out.sig = p
            exit for
        end if
    end for
    return out
end function

sub epgApply(c as object)
    if m.epg[c.xid] = invalid then return
    x = epgNow(c.xid)
    nowT = "Sin información del programa"
    sig = ""
    frac = -1.0
    if x.cur <> invalid then
        nowT = x.cur.t
        frac = (nowSec() - x.cur.s) / (x.cur.e - x.cur.s)
    end if
    if x.sig <> invalid then sig = "Sigue " + spHHMM(x.sig.s) + "  " + x.sig.t
    if c.now <> nowT or c.sig <> sig or Abs(c.frac - frac) > 0.01 then
        c.setFields({ now: nowT, sig: sig, frac: frac })
        c.rev = c.rev + 1
    end if
end sub

' ---------------- pantalla En vivo ----------------
sub liveBuild()
    if m.built.live = true then return
    m.built.live = true
    T = m.T
    g = m.pgLive
    tLabel(g, 240, 54, 600, 40, T.txt, "En vivo", true)
    m.liveHint = tLabel(g, 864, 66, 960, 24, T.txt2, "Botón * del control: agregar o quitar de Favoritos")
    m.liveHint.horizAlign = "right"
    m.liveCatList = g.createChild("LabelList")
    m.liveCatList.translation = [240, 140]
    m.liveCatList.itemSize = [296, 62]
    m.liveCatList.itemSpacing = [0, 8]
    m.liveCatList.numRows = 12
    m.liveCatList.vertFocusAnimationStyle = "floatingFocus"
    m.liveCatList.focusBitmapUri = "pkg:/images/round.9.png"
    m.liveCatList.focusBitmapBlendColor = T.foco
    m.liveCatList.focusFootprintBitmapUri = "pkg:/images/round.9.png"
    m.liveCatList.focusFootprintBlendColor = T.supAlta
    m.liveCatList.color = T.txt
    m.liveCatList.focusedColor = T.oscuro
    m.liveCatList.font = tFont(28, false)
    m.liveCatList.focusedFont = tFont(28, true)
    m.liveCatList.observeField("itemFocused", "onLiveCatFocus")
    m.liveCatList.observeField("itemSelected", "onLiveCatSelect")
    m.chList = g.createChild("MarkupList")
    m.chList.translation = [564, 140]
    m.chList.itemComponentName = "LiveItem"
    m.chList.itemSize = [780, 124]
    m.chList.itemSpacing = [0, 12]
    m.chList.numRows = 6
    m.chList.drawFocusFeedback = false
    m.chList.vertFocusAnimationStyle = "floatingFocus"
    m.chList.observeField("itemFocused", "onChFocus")
    m.chList.observeField("itemSelected", "onChSelect")
    p = g.createChild("Group")
    p.translation = [1376, 140]
    m.pv = p
    tPanel(p, 0, 0, 448, 868, T.sup)
    tPanel(p, 24, 24, 400, 200, T.supAlta)
    m.pvIni = tLabel(p, 24, 24, 400, 56, T.txt2, "", true)
    m.pvIni.height = 200 : m.pvIni.horizAlign = "center" : m.pvIni.vertAlign = "center"
    m.pvLogo = tPoster(p, 44, 40, 360, 168)
    m.pvName = tParrafo(p, 24, 244, 400, 32, T.txt, 2)
    m.pvName.font = tFont(32, true)
    m.pvTitle = tParrafo(p, 24, 344, 400, 28, T.txt, 3)
    m.pvTime = tLabel(p, 24, 468, 400, 24, T.acento, "")
    m.pvDesc = tParrafo(p, 24, 508, 400, 24, T.txt2, 7)
    m.pvNext = tParrafo(p, 24, 772, 400, 24, T.txt2, 2)
    m.liveState = g.createChild("StateView")
    m.liveState.translation = [640, 400]
    m.liveState.w = 640
    m.liveState.observeField("action", "onLiveRetry")
    m.liveTimer = g.createChild("Timer")
    m.liveTimer.duration = 0.3
    m.liveTimer.observeField("fire", "epgVisible")
    m.liveCatTimer = g.createChild("Timer")
    m.liveCatTimer.duration = 0.45
    m.liveCatTimer.observeField("fire", "onLiveCatSelectFocused")
    m.liveClock = g.createChild("Timer")
    m.liveClock.duration = 30
    m.liveClock.repeat = true
    m.liveClock.observeField("fire", "epgVisible")
    m.liveClock.control = "start"
end sub

sub liveOpen()
    liveBuild()
    m.pgLive.visible = true
    if m.liveCats = invalid then
        m.pv.visible = false
        m.liveCatList.content = invalid
        m.chList.content = invalid
        m.liveState.state = { load: "Cargando canales…" }
        liveLoadCats()
    else
        liveChips()
        liveLoad()
    end if
end sub

sub liveChips()
    names = []
    for each c in m.liveCats
        names.Push(c.name)
    end for
    i = m.liveCat
    if i >= names.Count() then i = 0
    m.liveCat = i
    m.liveCatList.content = contentList(names)
    m.liveCatList.jumpToItem = i
end sub

sub liveLoad()
    cat = m.liveCats[m.liveCat].id
    if cat <> "fav" then rset("liveCat", "=" + cat)
    node = m.liveCache[cat]
    if node <> invalid then
        liveShow(node)
        return
    end if
    m.chList.content = invalid
    m.pv.visible = false
    m.liveState.state = { load: "Cargando canales…" }
    chRequest(cat)
end sub

sub liveShow(node as dynamic)
    if node = invalid then
        m.chList.content = invalid
        m.pv.visible = false
        m.liveState.state = { title: "No se pudieron cargar los canales", text: "Tu proveedor no contestó.", button: "Reintentar" }
        if liveWaiting(m.pgLive) then m.liveState.setFocus(true)
        return
    end if
    if node.getChildCount() = 0 then
        m.chList.content = invalid
        m.pv.visible = false
        if m.liveCats[m.liveCat].id = "fav" then
            m.liveState.state = { icon: "star", title: "Sin favoritos", text: "En un canal presiona el botón * del control para guardarlo aquí." }
        else
            m.liveState.state = { icon: "tv", title: "No hay canales aquí", text: "Elige otra categoría." }
        end if
        return
    end if
    m.liveState.state = {}
    m.pv.visible = true
    if m.chList.content = invalid or not m.chList.content.isSameNode(node) then m.chList.content = node
    paintPreview()
    m.liveTimer.control = "stop"
    m.liveTimer.control = "start"
end sub

sub onLiveRetry()
    m.liveCatList.setFocus(true)
    if m.liveCats = invalid then
        m.liveState.state = { load: "Cargando canales…" }
        liveLoadCats()
    else
        liveLoad()
    end if
end sub

sub onLiveCatFocus()
    if m.liveCats = invalid or m.liveCatList.itemFocused = m.liveCat then return
    m.liveCatTimer.control = "stop"
    m.liveCatTimer.control = "start"
end sub

sub onLiveCatSelectFocused()
    i = m.liveCatList.itemFocused
    if m.liveCats = invalid or i < 0 or i = m.liveCat then return
    m.liveCat = i
    liveLoad()
end sub

sub onLiveCatSelect()
    m.liveCatTimer.control = "stop"
    onLiveCatSelectFocused()
    if m.chList.content <> invalid then m.chList.setFocus(true)
end sub

sub liveFocus()
    if m.chList.content <> invalid and m.chList.content.getChildCount() > 0 then
        m.chList.setFocus(true)
    else if m.liveState.hasButton then
        m.liveState.setFocus(true)
    else
        m.liveCatList.setFocus(true)
    end if
end sub

function focusedChannel() as dynamic
    if m.chList.content = invalid then return invalid
    i = m.chList.itemFocused
    if i < 0 then i = 0
    return m.chList.content.getChild(i)
end function

sub onChFocus()
    paintPreview()
    m.liveTimer.control = "stop"
    m.liveTimer.control = "start"
end sub

sub epgVisible()
    if m.section <> "envivo" or not m.pgLive.visible or m.chList.content = invalid then return
    i = m.chList.itemFocused
    if i < 0 then i = 0
    markFavs(m.chList.content, i - 6, i + 7)
    epgNeed(m.chList.content, i - 5, i + 6, false)
    paintPreview()
end sub

sub epgRefreshVisible()
    if m.chList.content = invalid then return
    i = m.chList.itemFocused
    if i < 0 then i = 0
    for k = i - 6 to i + 7
        if k >= 0 and k < m.chList.content.getChildCount() then epgApply(m.chList.content.getChild(k))
    end for
    paintPreview()
end sub

sub paintPreview()
    c = focusedChannel()
    if c = invalid then return
    m.pvName.text = c.title
    hasLogo = Left(c.logo, 4) = "http"
    if hasLogo then
        if m.pvLogo.uri <> c.logo then m.pvLogo.uri = c.logo
    else
        m.pvLogo.uri = ""
    end if
    if hasLogo then m.pvIni.text = "" else m.pvIni.text = UCase(Left(c.title, 3))
    x = epgNow(c.xid)
    if x.cur <> invalid then
        m.pvTitle.text = x.cur.t
        m.pvTime.text = "Ahora · " + spHHMM(x.cur.s) + " a " + spHHMM(x.cur.e)
        m.pvDesc.text = x.cur.d
    else
        if m.epg[c.xid] = invalid then m.pvTitle.text = "Cargando la guía…" else m.pvTitle.text = "Sin información del programa"
        m.pvTime.text = ""
        m.pvDesc.text = ""
    end if
    if x.sig <> invalid then m.pvNext.text = "Sigue " + spHHMM(x.sig.s) + ": " + x.sig.t else m.pvNext.text = ""
end sub

sub onChSelect()
    m.playFrom = m.chList
    playLiveFrom(m.chList.content, m.chList.itemSelected)
end sub

function liveKey(key as string) as boolean
    has = (m.chList.content <> invalid and m.chList.content.getChildCount() > 0)
    if m.chList.isInFocusChain() then
        if key = "left" or key = "back" then
            m.liveCatList.setFocus(true)
            return true
        else if key = "options" then
            c = focusedChannel()
            if c <> invalid then toggleFav(c)
            return true
        end if
    else if m.liveCatList.isInFocusChain() then
        if key = "right" then
            m.liveCatTimer.control = "stop"
            i = m.liveCatList.itemFocused
            if m.liveCats <> invalid and i <> m.liveCat then
                onLiveCatSelectFocused()
            else if has then
                m.chList.setFocus(true)
            else if m.liveState.hasButton then
                m.liveState.setFocus(true)
            end if
            return true
        end if
    else if m.liveState.isInFocusChain() then
        if key = "left" or key = "back" then
            m.liveCatList.setFocus(true)
            return true
        end if
    end if
    return false
end function
