sub init()
    m.T = tema()
    m.g = m.top.createChild("Group")
    m.top.focusable = true
    m.btns = []
    m.top.observeField("focusedChild", "paint")
end sub

sub build()
    tVaciar(m.g)
    m.btns = []
    items = m.top.items
    if items = invalid then return
    x = 0
    for i = 0 to items.Count() - 1
        it = items[i]
        g = m.g.createChild("Group")
        ring = tPanel(g, -8, -8, 10, 80, m.T.foco, "ring")
        bg = tPanel(g, 0, 0, 10, 64, m.T.supAlta)
        ic = invalid
        tx = 28
        if it.icon <> invalid and it.icon <> "" then
            ic = tIcono(g, 24, 16, 32, it.icon, m.T.txt)
            tx = 68
        end if
        l = tLabel(g, tx, 0, 0, 28, m.T.txt, it.t, true)
        w = tAncho(l) + tx + 28
        l.height = 64 : l.vertAlign = "center"
        bg.width = w
        ring.width = w + 16
        g.translation = [x, 0]
        g.scaleRotateCenter = [w / 2, 32]
        m.btns.Push({ g: g, ring: ring, bg: bg, ic: ic, l: l })
        x = x + w + 24
    end for
    if m.top.index >= m.btns.Count() then m.top.index = 0
    paint()
end sub

sub paint()
    foco = m.top.hasFocus()
    for i = 0 to m.btns.Count() - 1
        b = m.btns[i]
        f = foco and i = m.top.index
        col = m.T.txt
        if i = 0 then
            b.bg.blendColor = m.T.foco : col = m.T.oscuro
        else
            b.bg.blendColor = m.T.supAlta
        end if
        b.l.color = col
        if b.ic <> invalid then b.ic.blendColor = col
        b.ring.visible = f
        if f then b.g.scale = [1.06, 1.06] else b.g.scale = [1, 1]
    end for
end sub

function onKeyEvent(key as string, press as boolean) as boolean
    if not press or m.btns.Count() = 0 then return false
    i = m.top.index
    if key = "right" then
        if i < m.btns.Count() - 1 then m.top.index = i + 1
        return true
    else if key = "left" then
        if i > 0 then
            m.top.index = i - 1
            return true
        end if
        return false
    else if key = "OK" then
        m.top.chosen = i
        return true
    end if
    return false
end function
