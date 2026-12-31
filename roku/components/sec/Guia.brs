' Guía: rejilla de 2 horas, canales de la categoría elegida, hasta 24 h adelante.

sub guideBuild()
    if m.built.guide = true then return
    m.built.guide = true
    T = m.T
    g = m.pgGuide
    tLabel(g, 240, 54, 220, 40, T.txt, "Guía", true)
    m.gdTitle = tLabel(g, 480, 54, 1344, 32, T.txt, "", true)
    m.gdTime = tLabel(g, 480, 96, 1344, 24, T.acento, "")
    m.gdDesc = tParrafo(g, 480, 128, 1344, 24, T.txt2, 1)
    m.gdBar = g.createChild("ChipBar")
    m.gdBar.translation = [240, 172]
    m.gdBar.maxW = 1584
    m.gdBar.observeField("chosen", "onGuideChip")
    m.gdGrid = g.createChild("Group")
    m.gdState = invalid
    m.gdRows = invalid
    m.guideState = g.createChild("StateView")
    m.guideState.translation = [712, 480]
    m.guideState.w = 640
    m.guideState.observeField("action", "onGuideRetry")
    m.gdArea = g.createChild("Group")
    m.gdArea.focusable = true
    m.gdArea.observeField("focusedChild", "guideDraw")
    m.guideDirty = g.createChild("Timer")
    m.guideDirty.duration = 0.25
    m.guideDirty.observeField("fire", "guideDraw")
    m.gdTick = g.createChild("Timer")
    m.gdTick.duration = 30
    m.gdTick.repeat = true
    m.gdTick.observeField("fire", "guideDraw")
    m.gdTick.control = "start"
    m.gdNode = invalid
end sub

sub guideOpen()
    guideBuild()
    m.pgGuide.visible = true
    now = nowSec()
    m.gT = now - (now mod 1800)
    m.gCur = now
    m.gRow = 0
    m.gTop = 0
    m.gdNode = invalid
    m.gdGrid.visible = false
    m.gdTitle.text = "" : m.gdTime.text = "" : m.gdDesc.text = ""
    if m.liveCats = invalid then
        m.gdBar.items = []
        m.guideState.state = { load: "Cargando canales…" }
        liveLoadCats()
    else
        guideChips()
        guideLoad()
    end if
end sub

sub guideChips()
    names = []
    for each c in m.liveCats
        names.Push(c.name)
    end for
    ' de entrada, la primera categoría del proveedor (más útil que la lista completa)
    if m.guideCat = 0 and m.guideSet <> true and names.Count() > 2 then m.guideCat = 2
    if m.guideCat >= names.Count() then m.guideCat = 0
    m.gdBar.selected = m.guideCat
    m.gdBar.items = names
end sub

sub guideLoad()
    cat = m.liveCats[m.guideCat].id
    node = m.liveCache[cat]
    if node <> invalid then
        guideShow(node)
        return
    end if
    m.gdNode = invalid
    m.gdGrid.visible = false
    m.gdTitle.text = "" : m.gdTime.text = "" : m.gdDesc.text = ""
    m.guideState.state = { load: "Cargando canales…" }
    chRequest(cat)
end sub

sub guideShow(node as dynamic)
    m.gdNode = node
    m.gRow = 0
    m.gTop = 0
    if node = invalid then
        m.gdGrid.visible = false
        m.guideState.state = { title: "No se pudieron cargar los canales", text: "Tu proveedor no contestó.", button: "Reintentar" }
        if liveWaiting(m.pgGuide) then m.guideState.setFocus(true)
        return
    end if
    if node.getChildCount() = 0 then
        m.gdGrid.visible = false
        m.gdTitle.text = "" : m.gdTime.text = "" : m.gdDesc.text = ""
        m.guideState.state = { icon: "tv", title: "No hay canales aquí", text: "Elige otra categoría arriba." }
        return
    end if
    m.guideState.state = {}
    guideDraw()
end sub

sub onGuideRetry()
    m.gdBar.setFocus(true)
    if m.liveCats = invalid then
        m.guideState.state = { load: "Cargando canales…" }
        liveLoadCats()
    else
        guideLoad()
    end if
end sub

sub onGuideChip()
    m.guideSet = true
    m.guideCat = m.gdBar.chosen
    m.gdBar.selected = m.guideCat
    guideLoad()
end sub

sub guideFocus()
    if m.gdNode <> invalid and m.gdNode.getChildCount() > 0 then
        m.gdArea.setFocus(true)
    else if m.guideState.hasButton then
        m.guideState.setFocus(true)
    else
        m.gdBar.setFocus(true)
    end if
end sub

' programa que contiene el momento t (o invalid)
function progAt(id as string, t as integer) as dynamic
    e = m.epg[id]
    if e = invalid then return invalid
    for each p in e.list
        if p.s <= t and p.e > t then return p
    end for
    return invalid
end function

' el tramo sin programa que contiene t
function hueco(id as string, t as integer) as object
    a = nowSec() - (nowSec() mod 1800)
    z = a + 26 * 3600
    e = m.epg[id]
    if e <> invalid then
        for each p in e.list
            if p.e <= t and p.e > a then a = p.e
            if p.s > t and p.s < z then z = p.s
        end for
    end if
    t0 = t - (t mod 1800)
    if t0 > a then a = t0
    if t0 + 1800 < z then z = t0 + 1800
    return { s: a, e: z }
end function

' La rejilla se arma una sola vez; después solo se cambian textos, lugares y colores
sub guideNodes()
    if m.gdRows <> invalid then return
    th = m.T
    g = m.gdGrid
    m.gdHeads = []
    for i = 0 to 3
        x = 570 + i * 30 * (1254 / 120.0)
        m.gdHeads.Push(tLabel(g, x + 8, 244, 200, 24, th.txt2, "", true))
        tRect(g, x, 242, 2, 30, th.supAlta)
    end for
    m.gdRows = []
    for r = 0 to 6
        rg = g.createChild("Group")
        rg.translation = [0, 280 + r * 106]
        o = { g: rg, cells: [] }
        o.bg = tPanel(rg, 240, 0, 322, 100, th.sup)
        o.num = tLabel(rg, 246, 0, 66, 24, th.txt2, "")
        o.num.height = 100 : o.num.vertAlign = "center" : o.num.horizAlign = "center"
        o.logo = tPoster(rg, 316, 22, 74, 56, "")
        o.name = tParrafo(rg, 398, 0, 158, 24, th.txt, 2)
        o.name.height = 100 : o.name.vertAlign = "center" : o.name.lineSpacing = 0
        m.gdRows.Push(o)
    end for
    m.gdLine = tRect(g, 0, 272, 4, 0, th.vivo)
end sub

' la celda k del renglón (se crea la primera vez que hace falta)
function guideCell(o as object, k as integer) as object
    while o.cells.Count() <= k
        c = { g: o.g.createChild("Group") }
        c.bg = tPanel(c.g, 0, 0, 10, 100, m.T.sup)
        c.t = tLabel(c.g, 12, 14, 10, 24, m.T.txt, "", true)
        c.h = tLabel(c.g, 12, 56, 10, 24, m.T.txt, "")
        o.cells.Push(c)
    end while
    return o.cells[k]
end function

sub guideDraw()
    if m.section <> "guia" or not m.pgGuide.visible or m.gdNode = invalid then return
    n = m.gdNode.getChildCount()
    if n = 0 then return
    th = m.T
    guideNodes()
    m.gdGrid.visible = true
    now = nowSec()
    if m.gCur < now then m.gCur = now
    if m.gT + 7200 <= now then m.gT = now - (now mod 1800)
    ROWS = 7
    if m.gRow < m.gTop then m.gTop = m.gRow
    if m.gRow > m.gTop + ROWS - 1 then m.gTop = m.gRow - ROWS + 1
    epgNeed(m.gdNode, m.gTop, m.gTop + ROWS - 1, true)
    X = 570 : W = 1254
    ppm = W / 120.0
    for i = 0 to 3
        m.gdHeads[i].text = spHHMM(m.gT + i * 1800)
    end for
    foco = m.gdArea.hasFocus()
    for r = 0 to ROWS - 1
        o = m.gdRows[r]
        idx = m.gTop + r
        o.g.visible = (idx < n)
        if idx < n then
            c = m.gdNode.getChild(idx)
            sel = (idx = m.gRow)
            if sel then o.bg.blendColor = th.supAlta else o.bg.blendColor = th.sup
            o.num.text = c.num
            hasLogo = (Left(c.logo, 4) = "http")
            o.logo.visible = hasLogo
            if hasLogo and o.logo.uri <> c.logo then o.logo.uri = c.logo
            nameX = 316
            if hasLogo then nameX = 398
            o.name.translation = [nameX, 0]
            o.name.width = 556 - nameX
            o.name.text = c.title
            t = m.gT
            k = 0
            while t < m.gT + 7200 and k < 24
                p = progAt(c.xid, t)
                title = ""
                if p <> invalid then
                    s = p.s : e = p.e : title = p.t
                else
                    h = hueco(c.xid, t)
                    s = h.s : e = h.e
                    ' junta los huecos seguidos
                    while e < m.gT + 7200 and progAt(c.xid, e) = invalid
                        e = hueco(c.xid, e).e
                    end while
                    if m.epg[c.xid] = invalid then title = "Cargando…" else title = "Sin información"
                end if
                a = s
                if a < m.gT then a = m.gT
                z = e
                if z > m.gT + 7200 then z = m.gT + 7200
                cx = X + (a - m.gT) / 60.0 * ppm
                cw = (z - a) / 60.0 * ppm - 4
                esFoco = sel and m.gCur >= s and m.gCur < e
                if cw > 2 then
                    col = th.sup
                    if s <= now and e > now then col = th.supAlta
                    txtCol = th.txt
                    if p = invalid then txtCol = th.txt2
                    if esFoco and foco then
                        col = th.foco : txtCol = th.oscuro
                    else if esFoco then
                        col = th.acento : txtCol = th.oscuro
                    end if
                    q = guideCell(o, k)
                    k = k + 1
                    q.g.visible = true
                    q.g.translation = [cx, 0]
                    q.bg.width = cw
                    q.bg.blendColor = col
                    q.t.visible = (cw >= 70)
                    if cw >= 70 then
                        q.t.width = cw - 24
                        q.t.color = txtCol
                        q.t.text = title
                    end if
                    q.h.visible = (cw >= 230 and p <> invalid)
                    if q.h.visible then
                        q.h.width = cw - 24
                        q.h.color = txtCol
                        q.h.text = spHHMM(s) + " a " + spHHMM(e)
                    end if
                end if
                if esFoco then guideInfo(c, p, s, e)
                t = e
            end while
            for j = k to o.cells.Count() - 1
                o.cells[j].g.visible = false
            end for
        end if
    end for
    ' línea de ahora
    m.gdLine.visible = (now >= m.gT and now < m.gT + 7200)
    if m.gdLine.visible then
        h = ROWS
        if n - m.gTop < h then h = n - m.gTop
        m.gdLine.translation = [X + (now - m.gT) / 60.0 * ppm, 272]
        m.gdLine.height = h * 106 + 4
    end if
end sub

sub guideInfo(c as object, p as dynamic, s as integer, e as integer)
    m.gdSel = { c: c, p: p, s: s, e: e }
    if p = invalid then
        if m.epg[c.xid] = invalid then m.gdTitle.text = "Cargando la guía…" else m.gdTitle.text = "Sin información del programa"
        m.gdTime.text = c.title
        m.gdDesc.text = ""
    else
        m.gdTitle.text = p.t
        m.gdTime.text = c.title + "   ·   " + spWhen(p.s) + " a " + spHHMM(p.e)
        m.gdDesc.text = p.d
    end if
end sub

sub guidePlay()
    if m.gdSel = invalid or m.gdNode = invalid then return
    m.playFrom = m.gdArea
    playLiveFrom(m.gdNode, m.gRow)
end sub

function guideKey(key as string) as boolean
    has = (m.gdNode <> invalid and m.gdNode.getChildCount() > 0)
    if m.gdBar.isInFocusChain() then
        if key = "down" then
            guideFocus()
            return true
        else if key = "up" then
            return true
        end if
        return false
    end if
    if m.guideState.isInFocusChain() then
        if key = "up" or key = "back" then
            m.gdBar.setFocus(true)
            return true
        end if
        return false
    end if
    if not m.gdArea.isInFocusChain() or not has then return false
    now = nowSec()
    c = m.gdNode.getChild(m.gRow)
    sel = m.gdSel
    if key = "up" then
        if m.gRow = 0 then
            m.gdBar.setFocus(true)
            return true
        end if
        m.gRow = m.gRow - 1
    else if key = "down" then
        if m.gRow < m.gdNode.getChildCount() - 1 then m.gRow = m.gRow + 1
    else if key = "right" then
        if sel <> invalid and sel.e < now - (now mod 1800) + 24 * 3600 then m.gCur = sel.e
    else if key = "left" then
        ' desde lo de ahora, Izquierda abre el menú
        if sel = invalid or sel.s <= now then return false
        prev = sel.s - 1
        p = progAt(c.xid, prev)
        if p <> invalid then
            m.gCur = p.s
        else
            m.gCur = hueco(c.xid, prev).s
        end if
        if m.gCur < now then m.gCur = now
    else if key = "fastforward" then
        if m.gCur + 7200 < now + 24 * 3600 then m.gCur = m.gCur + 7200
    else if key = "rewind" then
        m.gCur = m.gCur - 7200
        if m.gCur < now then m.gCur = now
    else if key = "OK" then
        if sel = invalid or sel.p = invalid or (sel.p.s <= now and sel.p.e > now) then
            guidePlay()
        else
            t = spWhen(sel.p.s) + " a " + spHHMM(sel.p.e) + " · " + sel.c.title
            d = sel.p.d
            if d = "" then d = "Sin descripción."
            sheetOpen("prog", sel.p.t, t + Chr(10) + d, ["Ver el canal ahora", "Cerrar"], invalid)
        end if
        return true
    else
        return false
    end if
    ' la ventana de 2 horas sigue al programa elegido
    while m.gCur >= m.gT + 7200
        m.gT = m.gT + 1800
    end while
    while m.gCur < m.gT and m.gT > now - (now mod 1800)
        m.gT = m.gT - 1800
    end while
    guideDraw()
    return true
end function
