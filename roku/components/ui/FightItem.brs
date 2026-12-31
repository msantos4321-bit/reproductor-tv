sub init()
    m.T = tema()
    m.g = m.top.createChild("Group")
    m.ring = tPanel(m.g, -8, -8, 10, 10, m.T.foco, "ring")
    m.body = m.g.createChild("Group")
    m.caraIni = []
end sub

sub onContent()
    c = m.top.itemContent
    w = m.top.width : h = m.top.height
    if c = invalid or w <= 0 or h <= 0 then return
    T = m.T
    e = c.ev
    tVaciar(m.body)
    m.caraIni = []
    m.ring.width = w + 16 : m.ring.height = h + 16
    m.g.scaleRotateCenter = [w / 2, h / 2]
    tPanel(m.body, 0, 0, w, h, T.sup)
    live = e.st = "in"
    cab = e.org + "  ·  " + c.cuando
    if live then cab = e.org + "  ·  EN VIVO"
    l = tLabel(m.body, 20, 14, w - 40, 24, T.acento, cab, true)
    if live then l.color = T.vivo
    if c.guardado then tIcono(m.body, w - 44, 12, 28, "star_full", T.nuevo) : l.width = w - 76
    p = e.main
    if p = invalid then
        n = tParrafo(m.body, 20, 62, w - 40, 32, T.txt, 3)
        n.text = e.name
        n.font = tFont(32, true)
        tLabel(m.body, 20, h - 46, w - 40, 24, T.txt2, e.city)
    else
        caraRedonda(m.body, 20, 56, 96, p.a, T.sup, p.a.win)
        caraRedonda(m.body, w - 116, 56, 96, p.b, T.sup, p.b.win)
        vs = tLabel(m.body, 130, 80, w - 260, 40, T.txt2, "vs", true)
        vs.horizAlign = "center"
        half = Int((w - 52) / 2)
        a = tLabel(m.body, 20, 162, half, 28, T.txt, p.a.short, true)
        b = tLabel(m.body, w - 20 - half, 162, half, 28, T.txt, p.b.short, true)
        b.horizAlign = "right"
        if p.a.win then a.color = T.verde
        if p.b.win then b.color = T.verde
        tLabel(m.body, 20, 198, half, 24, T.txt2, p.a.rec)
        r = tLabel(m.body, w - 20 - half, 198, half, 24, T.txt2, p.b.rec)
        r.horizAlign = "right"
        s = tLabel(m.body, 20, h - 36, w - 40, 24, T.txt2, e.short)
        s.horizAlign = "center"
    end if
    onFocus()
end sub

sub onFocus()
    f = 0.0
    if m.top.rowListHasFocus then
        f = m.top.focusPercent
        if m.top.rowFocusPercent >= 0 then f = f * m.top.rowFocusPercent
    end if
    m.g.scale = [1 + 0.04 * f, 1 + 0.04 * f]
    m.ring.opacity = f
end sub
