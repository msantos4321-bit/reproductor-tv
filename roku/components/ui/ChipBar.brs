sub init()
    m.T = tema()
    m.g = m.top.createChild("Group")
    m.top.focusable = true
    m.chips = []
    m.first = 0
    m.top.observeField("focusedChild", "paint")
    m.dir = ""
    m.hold = m.top.createChild("Timer")
    m.hold.observeField("fire", "onHold")
end sub

sub build()
    tVaciar(m.g)
    m.chips = []
    x = 0
    items = m.top.items
    if items = invalid then return
    for i = 0 to items.Count() - 1
        g = m.g.createChild("Group")
        bg = tPanel(g, 0, 0, 10, 56, m.T.sup, "pill")
        l = tLabel(g, 0, 0, 0, 28, m.T.txt, items[i])
        w = tAncho(l) + 56
        if w > 420 then
            w = 420
            l.width = w - 56
        end if
        bg.width = w
        l.translation = [28, 0]
        l.height = 56
        l.vertAlign = "center"
        m.chips.Push({ g: g, bg: bg, l: l, x: x, w: w })
        x = x + w + 14
    end for
    i = m.top.selected
    if i >= m.chips.Count() then i = 0
    m.top.index = i
    m.first = 0
    paint()
end sub

sub onJump()
    m.top.index = m.top.jump
    paint()
end sub

sub onSelected()
    if m.top.selected >= 0 and m.top.selected < m.chips.Count() then m.top.index = m.top.selected
    paint()
end sub

sub paint()
    if m.chips.Count() = 0 then return
    i = m.top.index
    if i < 0 then i = 0
    if i >= m.chips.Count() then i = m.chips.Count() - 1
    ' recorre para que el chip enfocado quede a la vista
    if i < m.first then m.first = i
    while m.first < i and m.chips[i].x + m.chips[i].w - m.chips[m.first].x > m.top.maxW
        m.first = m.first + 1
    end while
    off = m.chips[m.first].x
    foco = m.top.hasFocus()
    for k = 0 to m.chips.Count() - 1
        c = m.chips[k]
        x = c.x - off
        c.g.translation = [x, 0]
        c.g.visible = (x >= 0 and x + c.w <= m.top.maxW + 1)
        if foco and k = i then
            c.bg.blendColor = m.T.foco : c.l.color = m.T.oscuro
        else if k = m.top.selected then
            c.bg.blendColor = m.T.acento : c.l.color = m.T.oscuro
        else
            c.bg.blendColor = m.T.sup : c.l.color = m.T.txt
        end if
    end for
end sub

function move(d as integer) as boolean
    i = m.top.index + d
    if i < 0 or i >= m.chips.Count() then return false
    m.top.index = i
    paint()
    m.top.focusedChip = i
    return true
end function

' tecla mantenida: corre sola hasta soltarla
sub onHold()
    d = 1
    if m.dir = "left" then d = -1
    if m.dir = "" or not m.top.hasFocus() or not move(d) then
        holdStop()
        return
    end if
    if m.hold.duration > 0.2 then
        m.hold.control = "stop"
        m.hold.duration = 0.12
        m.hold.repeat = true
        m.hold.control = "start"
    end if
end sub

sub holdStop()
    m.dir = ""
    m.hold.control = "stop"
end sub

function onKeyEvent(key as string, press as boolean) as boolean
    if not press then
        if key = m.dir then holdStop()
        return false
    end if
    holdStop()
    if m.chips.Count() = 0 then return false
    if key = "right" or key = "left" then
        d = 1
        if key = "left" then d = -1
        if not move(d) then return key = "right"
        m.dir = key
        m.hold.duration = 0.5
        m.hold.repeat = false
        m.hold.control = "start"
        return true
    else if key = "OK" then
        m.top.chosen = m.top.index
        return true
    end if
    return false
end function
