sub init()
    m.T = tema()
    m.ring = tPanel(m.top, -6, -6, 10, 10, m.T.foco, "ring")
    m.body = m.top.createChild("Group")
    m.caraIni = []
end sub

sub onContent()
    c = m.top.itemContent
    w = m.top.width : h = m.top.height
    if c = invalid or w <= 0 or h <= 0 then return
    T = m.T
    tVaciar(m.body)
    m.caraIni = []
    m.ring.width = w + 12 : m.ring.height = h + 12
    if c.header <> "" then
        tLabel(m.body, 4, h - 58, w - 340, 32, T.txt, c.header, true)
        r = tLabel(m.body, w - 320, h - 52, 316, 24, T.txt2, c.hora)
        r.horizAlign = "right"
        onFocus()
        return
    end if
    p = c.bout
    tPanel(m.body, 0, 0, w, h, T.sup)
    caraRedonda(m.body, 24, 18, 108, p.a, T.sup, p.a.win)
    caraRedonda(m.body, w - 132, 18, 108, p.b, T.sup, p.b.win)
    lado = 440
    nom(p.a, 156, lado, "left")
    nom(p.b, w - 156 - lado, lado, "right")
    cx = 156 + lado + 12
    cw = w - 2 * cx
    info = p.weight
    if p.rounds > 0 then
        if info <> "" then info = info + " · "
        info = info + Str(p.rounds).Trim() + " asaltos"
    end if
    l = tLabel(m.body, cx, 22, cw, 24, T.txt2, info)
    l.horizAlign = "center"
    mid = "vs"
    col = T.txt
    sub2 = ""
    if p.st = "in" and p.live <> invalid then
        mid = "EN VIVO"
        col = T.vivo
        sub2 = "Asalto " + Str(p.live.round).Trim() + " · " + p.live.clock
    else if p.result <> invalid then
        mid = p.result.method
        if mid = "" then mid = "Final"
        if p.result.round > 0 then
            sub2 = "Asalto " + Str(p.result.round).Trim()
            if p.result.time <> "" then sub2 = sub2 + " · " + p.result.time
        end if
    end if
    l = tLabel(m.body, cx, 56, cw, 32, col, mid, true)
    l.horizAlign = "center"
    l = tLabel(m.body, cx, 102, cw, 24, T.txt2, sub2)
    l.horizAlign = "center"
    onFocus()
end sub

sub nom(x as object, px as integer, w as integer, al as string)
    T = m.T
    col = T.txt
    if x.win then col = T.verde
    n = tLabel(m.body, px, 30, w, 32, col, x.name, true)
    n.horizAlign = al
    s = x.rec
    if s <> "" and x.ko <> invalid then s = s + " (" + Str(x.ko).Trim() + " KO)"
    if x.stance <> invalid and x.stance <> "" then
        if s <> "" then s = s + " · "
        s = s + x.stance
    end if
    r = tLabel(m.body, px, 70, w, 24, T.txt2, s)
    r.horizAlign = al
    s3 = ""
    if x.country <> "" then s3 = x.country
    if x.wt <> invalid and m.top.itemContent.bout.weight = "" then
        if s3 <> "" then s3 = s3 + " · "
        s3 = s3 + x.wt
    end if
    if x.win then
        if s3 <> "" then s3 = " · " + s3
        s3 = "Ganó" + s3
    end if
    g = tLabel(m.body, px, 102, w, 24, col, s3)
    if not x.win then g.color = T.txt2
    g.horizAlign = al
end sub

sub onFocus()
    f = 0.0
    if m.top.listHasFocus then f = m.top.focusPercent
    if m.top.itemHasFocus and m.top.listHasFocus then f = 1.0
    m.ring.opacity = f
end sub
