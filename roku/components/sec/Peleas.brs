' Peleas: destacado, filas por semana, eventos importantes, resultados y la cartelera completa.

sub peleasBuild()
    if m.built.peleas = true then return
    m.built.peleas = true
    T = m.T
    g = m.pgPeleas
    m.pel = invalid
    m.pelTask = invalid
    m.pelOrg = 0
    m.pelView = "board"
    ' ---- tablero
    b = g.createChild("Group")
    m.pbBoard = b
    tLabel(b, 240, 54, 400, 40, T.txt, "Peleas", true)
    m.pbChips = b.createChild("ChipBar")
    m.pbChips.translation = [1330, 46]
    m.pbChips.maxW = 494
    m.pbChips.items = ["Todo", "UFC", "PFL", "Box"]
    m.pbChips.observeField("chosen", "onPelChip")
    m.pbHero = b.createChild("Group")
    tPanel(m.pbHero, 240, 120, 1584, 344, T.sup)
    m.pbFaces = m.pbHero.createChild("Group")
    m.pbBtns = m.pbHero.createChild("ButtonBar")
    m.pbBtns.translation = [240, 486]
    m.pbBtns.observeField("chosen", "onPelHeroButton")
    m.pbRows = b.createChild("RowList")
    m.pbRows.itemComponentName = "FightItem"
    m.pbRows.itemSize = [1584, 340]
    m.pbRows.numRows = 2
    m.pbRows.itemSpacing = [0, 26]
    m.pbRows.rowItemSize = [[440, 272]]
    m.pbRows.rowItemSpacing = [[28, 0]]
    m.pbRows.showRowLabel = [true]
    m.pbRows.rowLabelOffset = [[0, 16]]
    m.pbRows.rowLabelColor = T.txt
    m.pbRows.rowLabelFont = tFont(32, true)
    m.pbRows.drawFocusFeedback = false
    m.pbRows.vertFocusAnimationStyle = "fixedFocus"
    m.pbRows.rowFocusAnimationStyle = "floatingFocus"
    m.pbRows.observeField("rowItemFocused", "pelCollapse")
    m.pbRows.observeField("rowItemSelected", "onPelSelect")
    ' ---- cartelera
    c = g.createChild("Group")
    m.pbCard = c
    m.pcOrg = tLabel(c, 240, 54, 1584, 24, T.acento, "", true)
    m.pcTitle = tLabel(c, 240, 86, 1584, 40, T.txt, "", true)
    m.pcMeta = tLabel(c, 240, 142, 1584, 28, T.txt2, "")
    m.pcMeta2 = tLabel(c, 240, 182, 1584, 24, T.txt2, "")
    m.pcBtns = c.createChild("ButtonBar")
    m.pcBtns.translation = [240, 232]
    m.pcBtns.observeField("chosen", "onPelCardButton")
    m.pcList = c.createChild("MarkupList")
    m.pcList.translation = [240, 332]
    m.pcList.itemComponentName = "BoutItem"
    m.pcList.itemSize = [1584, 144]
    m.pcList.itemSpacing = [0, 12]
    m.pcList.numRows = 4
    m.pcList.drawFocusFeedback = false
    m.pcList.vertFocusAnimationStyle = "floatingFocus"
    m.pcNone = tParrafo(c, 240, 420, 1584, 28, T.txt2, 3)
    m.pcNone.horizAlign = "center"
    m.pcFoot = tLabel(c, 240, 990, 1584, 24, T.txt2, "")
    m.pcFoot.horizAlign = "right"
    m.pbState = g.createChild("StateView")
    m.pbState.translation = [712, 420]
    m.pbState.w = 640
    m.pbState.observeField("action", "onPelRetry")
    m.pbTimer = g.createChild("Timer")
    m.pbTimer.duration = 25
    m.pbTimer.repeat = true
    m.pbTimer.observeField("fire", "onPelTick")
    m.pbTimer.control = "start"
end sub

sub peleasOpen()
    peleasBuild()
    m.pgPeleas.visible = true
    m.pelView = "board"
    m.pbCard.visible = false
    m.pbChips.selected = m.pelOrg
    if m.pel = invalid then
        m.pbBoard.visible = false
        m.pbState.state = { load: "Buscando las próximas peleas…" }
        pelLoad()
    else
        pelPaint()
        m.pbRows.jumpToRowItem = [0, 0]
        if pelStale() then pelLoad()
        pelOpenPending()
    end if
end sub

function pelStale() as boolean
    if m.pel = invalid then return true
    ttl = 300
    if m.pel.board.live then ttl = 25
    return nowSec() - m.pel.at >= ttl
end function

sub pelLoad()
    if m.pelTask <> invalid then return
    m.pelTask = CreateObject("roSGNode", "PeleasTask")
    m.pelTask.observeField("res", "onPeleas")
    m.pelTask.control = "RUN"
end sub

sub onPelTick()
    if m.section = "peleas" and m.pgPeleas.visible and not m.video.visible and pelStale() and m.pel <> invalid then pelLoad()
end sub

sub onPeleas()
    r = m.pelTask.res
    m.pelTask = invalid
    if r = invalid then return
    if r.ok <> true then
        if m.pel = invalid and m.section = "peleas" then
            m.pbState.state = { title: "No se pudieron cargar las peleas", text: "Revisa que la tele tenga internet e inténtalo de nuevo.", button: "Reintentar" }
            if liveWaiting(m.pgPeleas) then m.pbState.setFocus(true)
        end if
        return
    end if
    first = (m.pel = invalid)
    m.pel = r
    if m.section <> "peleas" or not m.pgPeleas.visible then return
    inside = m.pgPeleas.isInFocusChain()
    if m.pelView = "board" then
        pelPaint()
        if first and inside then peleasFocus()
    end if
    pelOpenPending()
end sub

sub onPelRetry()
    m.side.setFocus(true)
    m.pbState.state = { load: "Buscando las próximas peleas…" }
    pelLoad()
end sub

sub pelOpenPending()
    if m.pelOpenId = invalid or m.pelOpenId = "" or m.pel = invalid then return
    id = m.pelOpenId
    m.pelOpenId = ""
    if m.pel.events[id] <> invalid then
        pelCard(id)
    else
        sheetOpen("info", "Ya no está en la lista", "Ese evento ya pasó o la fuente lo quitó.", ["Entendido"], invalid)
    end if
end sub

sub peleasFocus()
    if m.pelView = "card" then
        m.pcBtns.setFocus(true)
    else if m.pbState.hasButton and m.pel = invalid then
        m.pbState.setFocus(true)
    else if m.pel = invalid then
        m.pgPeleas.focusable = true
        m.pgPeleas.setFocus(true)
    else if m.pbHero.visible and m.pbBtns.items.Count() > 0 then
        m.pbBtns.setFocus(true)
    else if m.pbRows.content <> invalid and m.pbRows.content.getChildCount() > 0 then
        m.pbRows.setFocus(true)
    else
        m.pbChips.setFocus(true)
    end if
end sub

' ---------------- hora de Tijuana ----------------
function domingo(y as integer, mo as integer, nth as integer) as integer
    d = CreateObject("roDateTime")
    d.FromISO8601String(Str(y).Trim() + "-" + Right("0" + Str(mo).Trim(), 2) + "-01T00:00:00Z")
    first = 1 + ((7 - d.GetDayOfWeek()) mod 7)
    return d.AsSeconds() + (first - 1 + 7 * (nth - 1)) * 86400
end function

' segundos UTC -> reloj de Tijuana (verano de marzo a noviembre)
function tj(t as integer) as object
    d = CreateObject("roDateTime")
    d.FromSeconds(t)
    y = d.GetYear()
    off = -8 * 3600
    if t >= domingo(y, 3, 2) + 10 * 3600 and t < domingo(y, 11, 1) + 9 * 3600 then off = -7 * 3600
    d.FromSeconds(t + off)
    return d
end function

function mesLargo(i as integer) as string
    return ["", "enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre"][i]
end function

' «sáb 16 de enero · 17:00». Sin hora confirmada se muestra el día que da la fuente
function pelFecha(iso as string, timed as dynamic, largo as boolean) as string
    t = spIso(iso)
    if t <= 0 then return ""
    if timed = false then
        d = CreateObject("roDateTime")
        d.FromSeconds(t)
    else
        d = tj(t)
    end if
    dias = ["dom", "lun", "mar", "mié", "jue", "vie", "sáb"]
    m2 = mesLargo(d.GetMonth())
    if not largo then m2 = Left(m2, 3)
    out = dias[d.GetDayOfWeek()] + " " + Str(d.GetDayOfMonth()).Trim() + " de " + m2
    if timed = false then
        if largo then out = out + " · Hora por confirmar"
    else
        out = out + " · " + Right("0" + Str(d.GetHours()).Trim(), 2) + ":" + Right("0" + Str(d.GetMinutes()).Trim(), 2)
    end if
    return out
end function

' lunes de la semana (en días desde 1970)
function semanaDe(e as object) as integer
    t = spIso(e.date)
    if e.timed <> false then
        d = tj(t)
        t = d.AsSeconds()
    end if
    dia = Int(t / 86400)
    return dia - ((dia + 3) mod 7)
end function

function semanaTitulo(lunes as integer) as string
    a = CreateObject("roDateTime")
    a.FromSeconds(lunes * 86400)
    z = CreateObject("roDateTime")
    z.FromSeconds((lunes + 6) * 86400)
    if a.GetMonth() = z.GetMonth() then return "Semana del " + Str(a.GetDayOfMonth()).Trim() + " al " + Str(z.GetDayOfMonth()).Trim() + " de " + mesLargo(z.GetMonth())
    return "Semana del " + Str(a.GetDayOfMonth()).Trim() + " de " + mesLargo(a.GetMonth()) + " al " + Str(z.GetDayOfMonth()).Trim() + " de " + mesLargo(z.GetMonth())
end function

function pelFalta(e as object) as string
    if e.st = "in" then return "EN VIVO"
    if e.st = "post" then return "Finalizado"
    t = spIso(e.date)
    if e.timed = false then
        d = Int(t / 86400) - Int(tj(nowSec()).AsSeconds() / 86400)
        if d <= 0 then return "Es hoy"
        if d = 1 then return "Falta 1 día"
        return "Faltan " + Str(d).Trim() + " días"
    end if
    s = t - nowSec()
    if s <= 0 then return "Por empezar"
    if s >= 172800 then return "Faltan " + Str(Int(s / 86400)).Trim() + " días"
    return "Empieza " + spCountdown(t)
end function

function pelImportante(e as object) as boolean
    if e.org = "UFC" and CreateObject("roRegex", "UFC\s+\d+", "i").IsMatch(e.name) then return true
    return e.main <> invalid and e.main.rounds = 5
end function

' ---------------- tablero ----------------
function pelFiltra(arr as object) as object
    orgs = ["", "UFC", "PFL", "BOX"]
    o = orgs[m.pelOrg]
    if o = "" then return arr
    out = []
    for each e in arr
        if e.org = o then out.Push(e)
    end for
    return out
end function

sub pelRow(root as object, title as string, evs as object)
    if evs.Count() = 0 then return
    row = root.createChild("ContentNode")
    row.title = title
    for each e in evs
        n = row.createChild("ContentNode")
        n.title = e.name
        cuando = pelFecha(e.date, e.timed, false)
        n.addFields({ ev: e, cuando: cuando, guardado: fightIndex(e.id) >= 0 })
    end for
end sub

sub pelPaint()
    b = m.pel.board
    m.pbBoard.visible = true
    viva = pelFiltra(b.now)
    prox = pelFiltra(b.next)
    pas = pelFiltra(b.past)
    ' destacado: en vivo, o la próxima pelea importante, o la próxima con peleadores
    hero = invalid
    if viva.Count() > 0 then
        hero = viva[0]
    else
        for each e in prox
            if e.main <> invalid then
                if hero = invalid then hero = e
                if pelImportante(e) and spIso(e.date) < nowSec() + 30 * 86400 then
                    hero = e
                    exit for
                end if
            end if
        end for
        if hero = invalid and prox.Count() > 0 then hero = prox[0]
    end if
    m.pelHero = hero
    paintHeroFight()

    root = CreateObject("roSGNode", "ContentNode")
    pelRow(root, "En vivo", viva)
    hoy = semanaDe({ date: Left(isoNow(), 20), timed: true })
    esta = [] : semanas = [] : grupos = {}
    for each e in prox
        s = semanaDe(e)
        if s <= hoy then
            esta.Push(e)
        else
            k = Str(s).Trim()
            if grupos[k] = invalid then
                grupos[k] = []
                semanas.Push({ s: s, k: k })
            end if
            grupos[k].Push(e)
        end if
    end for
    semanas.SortBy("s")
    pelRow(root, "Esta semana", esta)
    imp = []
    for each e in prox
        if pelImportante(e) then imp.Push(e)
    end for
    pelRow(root, "Eventos importantes", imp)
    n = 0
    for each w in semanas
        t = semanaTitulo(w.s)
        if n = 0 then t = "Próximas semanas · " + t
        pelRow(root, t, grupos[w.k])
        n = n + 1
    end for
    pelRow(root, "Resultados", pas)

    had = m.pbRows.isInFocusChain()
    f = m.pbRows.rowItemFocused
    keep = ""
    if f <> invalid and f.Count() = 2 and m.pbRows.content <> invalid then
        r = m.pbRows.content.getChild(f[0])
        if r <> invalid and r.getChild(f[1]) <> invalid then keep = r.title + "|" + r.getChild(f[1]).ev.id
    end if
    m.pbRows.content = root
    if keep <> "" then
        for ri = 0 to root.getChildCount() - 1
            r = root.getChild(ri)
            for ci = 0 to r.getChildCount() - 1
                if r.title + "|" + r.getChild(ci).ev.id = keep then m.pbRows.jumpToRowItem = [ri, ci]
            end for
        end for
    end if
    if root.getChildCount() = 0 then
        m.pbState.state = { icon: "swords", title: "No hay eventos anunciados", text: "La fuente no tiene peleas en estas fechas. Prueba con otra organización arriba." }
    else
        m.pbState.state = {}
    end if
    if had and root.getChildCount() = 0 then m.pbChips.setFocus(true)
    pelCollapse()
end sub

function isoNow() as string
    d = CreateObject("roDateTime")
    return Left(d.ToISOString(), 19) + "Z"
end function

sub paintHeroFight()
    T = m.T
    e = m.pelHero
    g = m.pbFaces
    tVaciar(g)
    m.caraIni = []
    if e = invalid then
        m.pbBtns.items = []
        return
    end if
    p = e.main
    kick = e.org + "  ·  " + pelFalta(e)
    col = T.acento
    if e.st = "in" then col = T.vivo
    cx = 600 : cw = 864
    if p <> invalid then
        caraRedonda(g, 310, 144, 200, p.a, T.sup, p.a.win)
        caraRedonda(g, 1554, 144, 200, p.b, T.sup, p.b.win)
        lado = [{ f: p.a, x: 252 }, { f: p.b, x: 1496 }]
        for each s in lado
            l = tLabel(g, s.x, 352, 316, 28, T.txt, s.f.name, true)
            l.horizAlign = "center"
            rc = s.f.rec
            if rc <> "" and s.f.ko <> invalid then rc = rc + " (" + Str(s.f.ko).Trim() + " KO)"
            if s.f.stance <> invalid and s.f.stance <> "" then rc = rc + " · " + s.f.stance
            l = tLabel(g, s.x, 388, 316, 24, T.txt2, rc)
            l.horizAlign = "center"
            l = tLabel(g, s.x, 420, 316, 24, T.txt2, s.f.country)
            l.horizAlign = "center"
        end for
    else
        cx = 280 : cw = 1504
    end if
    l = tLabel(g, cx, 144, cw, 24, col, kick, true)
    l.horizAlign = "center"
    l = tParrafo(g, cx, 180, cw, 40, T.txt, 2)
    l.font = tFont(40, true)
    l.horizAlign = "center"
    l.height = 116 : l.vertAlign = "center"
    l.text = e.name
    y = 304
    if p <> invalid then
        w = p.weight
        if p.rounds > 0 then w = joinMeta([w, Str(p.rounds).Trim() + " asaltos"])
        l = tLabel(g, cx, y, cw, 28, T.txt, w)
        l.horizAlign = "center"
        y = y + 44
    end if
    l = tLabel(g, cx, y, cw, 28, T.txt2, pelFecha(e.date, e.timed, true))
    l.horizAlign = "center"
    l = tLabel(g, cx, y + 42, cw, 24, T.txt2, joinMeta([e.venue, e.city]))
    l.horizAlign = "center"
    had = m.pbBtns.isInFocusChain()
    i = m.pbBtns.index
    m.pbBtns.items = [{ t: "Ver cartelera", icon: "list-video" }, { t: "Dónde verla", icon: "tv" }, saveButton(e.id)]
    m.pbBtns.index = i
    if had then m.pbBtns.setFocus(true)
end sub

function saveButton(id as string) as object
    if fightIndex(id) >= 0 then return { t: "Quitar de Mi espacio", icon: "check" }
    return { t: "Guardar en Mi espacio", icon: "plus" }
end function

sub pelSave(e as object)
    i = fightIndex(e.id)
    if i >= 0 then
        m.fights.Delete(i)
    else
        m.fights.Unshift({ id: e.id, org: e.org, name: Left(e.name, 60), date: e.date, timed: e.timed <> false })
    end if
    saveExtras()
end sub

sub pelCollapse()
    f = m.pbRows.rowItemFocused
    r = 0
    if f <> invalid and f.Count() = 2 then r = f[0]
    hide = (m.pbRows.isInFocusChain() and r > 0) or m.pelHero = invalid
    m.pbHero.visible = not hide
    if hide then m.pbRows.translation = [240, 116] else m.pbRows.translation = [240, 562]
end sub

sub onPelChip()
    m.pelOrg = m.pbChips.chosen
    m.pbChips.selected = m.pelOrg
    pelPaint()
    m.pbRows.jumpToRowItem = [0, 0]
    pelCollapse()
end sub

sub onPelHeroButton()
    e = m.pelHero
    if e = invalid then return
    i = m.pbBtns.chosen
    if i = 0 then
        pelCard(e.id)
    else if i = 1 then
        pelWhere(e)
    else
        pelSave(e)
        pelPaint()
        m.pbBtns.setFocus(true)
    end if
end sub

sub onPelSelect()
    f = m.pbRows.rowItemSelected
    n = m.pbRows.content.getChild(f[0]).getChild(f[1])
    if n <> invalid then pelCard(n.ev.id)
end sub

' ---------------- cartelera ----------------
sub pelCard(id as string)
    e = m.pel.events[id]
    if e = invalid then return
    m.pelFrom = focusedNode()
    m.pelEv = e
    m.pelView = "card"
    m.pbBoard.visible = false
    m.pbCard.visible = true
    m.pbState.state = {}
    m.pcOrg.text = e.org + "  ·  " + pelFalta(e)
    m.pcTitle.text = e.name
    m.pcMeta.text = pelFecha(e.date, e.timed, true)
    tv = ""
    if e.tv.Count() > 0 then tv = "Transmite: " + spJoin(e.tv, ", ")
    m.pcMeta2.text = joinMeta([e.venue, e.city, tv])
    m.pcBtns.items = [{ t: "Dónde verla", icon: "tv" }, saveButton(e.id)]
    m.pcBtns.index = 0

    root = CreateObject("roSGNode", "ContentNode")
    secs = e.sections
    if secs.Count() = 0 and e.main <> invalid then secs = [{ name: "Pelea estelar", date: e.date, bouts: [e.main] }]
    for each s in secs
        n = root.createChild("ContentNode")
        hora = ""
        if e.timed <> false then
            d = tj(spIso(s.date))
            hora = "Desde las " + Right("0" + Str(d.GetHours()).Trim(), 2) + ":" + Right("0" + Str(d.GetMinutes()).Trim(), 2)
        end if
        n.addFields({ header: s.name, hora: hora, bout: {} })
        for each b in s.bouts
            n = root.createChild("ContentNode")
            n.addFields({ header: "", hora: "", bout: b })
        end for
    end for
    m.pcList.content = root
    if root.getChildCount() = 0 then
        m.pcNone.text = "La fuente todavía no publica los peleadores de este evento."
    else
        m.pcNone.text = ""
    end if
    if e.org = "BOX" then
        m.pcFoot.text = ""
        if e.main <> invalid then
            if e.main.a.rec <> "" or e.main.b.rec <> "" then m.pcFoot.text = "Récords: Wikipedia"
        end if
    else
        m.pcFoot.text = "Datos: ESPN   ·   Horas de Tijuana"
    end if
    if root.getChildCount() > 0 then m.pcList.jumpToItem = 0
    m.pcBtns.setFocus(true)
end sub

sub pelBack()
    m.pelView = "board"
    m.pbCard.visible = false
    pelPaint()
    if m.pelFrom <> invalid and m.pelFrom.isSameNode(m.pbRows) then
        m.pbRows.setFocus(true)
        pelCollapse()
    else if m.pbHero.visible then
        m.pbBtns.setFocus(true)
    else
        peleasFocus()
    end if
end sub

sub onPelCardButton()
    if m.pcBtns.chosen = 0 then
        pelWhere(m.pelEv)
    else
        pelSave(m.pelEv)
        m.pcBtns.items = [{ t: "Dónde verla", icon: "tv" }, saveButton(m.pelEv.id)]
        m.pcBtns.index = 1
        m.pcBtns.setFocus(true)
    end if
end sub

' Dónde verla: busca entre los canales del cliente, igual que Deportes
sub pelWhere(e as object)
    spEnsureChan()
    tv = []
    for each x in e.tv
        tv.Push(x)
    end for
    if e.org = "UFC" then
        tv.Push("UFC")
    else if e.org = "PFL" then
        tv.Push("PFL")
    else
        tv.Push("box")
        tv.Push("boxeo")
    end if
    tv.Push("PPV")
    nm = CreateObject("roRegex", ":.*$", "").Replace(e.name, "")
    if CreateObject("roRegex", "\d", "").IsMatch(nm) then tv.Push(nm)
    h = { n: "", full: "" } : a = { n: "", full: "" }
    if e.main <> invalid then
        h = { n: apellido(e.main.a.name), full: e.main.a.name }
        a = { n: apellido(e.main.b.name), full: e.main.b.name }
    end if
    m.pelWait = "pl:" + e.id
    sheetOpen("info", "Buscando en tus canales…", "Se revisan los nombres de los canales de tu proveedor.", ["Cancelar"], invalid)
    spChanCmd({ op: "chans", ev: { key: m.pelWait, h: h, a: a, tv: tv, t: spIso(e.date), sp: "mma", lg: "ufc" } })
end sub

function apellido(n as string) as string
    p = n.Split(" ")
    if p.Count() = 0 then return n
    return p[p.Count() - 1]
end function

sub peleasChans(key as string, list as object)
    ' si cerró la búsqueda o ya está en otra cosa, no se le interrumpe
    if m.pelWait <> key or m.section <> "peleas" or m.sheetNode = invalid or m.video.visible then return
    m.pelWait = ""
    sheetClose(true)
    if list = invalid or list.Count() = 0 then
        sheetOpen("info", "No encontramos el canal", "Ningún canal de tu proveedor trae ese nombre. Cerca de la hora suele aparecer en los canales de pago por evento.", ["Entendido"], invalid)
        return
    end if
    names = []
    for each c in list
        names.Push(spS(c.t))
    end for
    sheetOpen("chans", "Dónde verla", "Canales de tu proveedor que probablemente la pasan:", names, list)
end sub

function peleasKey(key as string) as boolean
    if m.pelView = "card" then
        if key = "back" then
            pelBack()
            return true
        else if key = "down" and m.pcBtns.isInFocusChain() then
            if m.pcList.content <> invalid and m.pcList.content.getChildCount() > 1 then
                m.pcList.setFocus(true)
                m.pcList.jumpToItem = 1
            end if
            return true
        else if key = "up" and m.pcList.isInFocusChain() then
            m.pcBtns.setFocus(true)
            return true
        else if key = "up" or key = "down" then
            return true
        end if
        return false
    end if
    hasRows = (m.pbRows.content <> invalid and m.pbRows.content.getChildCount() > 0)
    if m.pbRows.isInFocusChain() then
        if key = "up" or key = "back" then
            m.pbRows.jumpToRowItem = [0, 0]
            m.pbHero.visible = m.pelHero <> invalid
            m.pbRows.translation = [240, 562]
            if m.pbHero.visible then m.pbBtns.setFocus(true) else m.pbChips.setFocus(true)
            return true
        else if key = "options" then
            f = m.pbRows.rowItemFocused
            n = m.pbRows.content.getChild(f[0]).getChild(f[1])
            if n <> invalid then
                pelSave(n.ev)
                pelPaint()
            end if
            return true
        end if
    else if m.pbBtns.isInFocusChain() then
        if key = "down" then
            if hasRows then
                m.pbRows.setFocus(true)
                pelCollapse()
            end if
            return true
        else if key = "up" then
            m.pbChips.setFocus(true)
            return true
        end if
    else if m.pbChips.isInFocusChain() then
        if key = "down" then
            if m.pbHero.visible then
                m.pbBtns.setFocus(true)
            else if hasRows then
                m.pbRows.setFocus(true)
            end if
            return true
        else if key = "up" then
            return true
        end if
    end if
    return false
end function
