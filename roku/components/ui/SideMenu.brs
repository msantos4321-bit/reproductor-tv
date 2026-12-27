sub init()
    m.T = tema()
    T = m.T
    m.top.focusable = true
    m.shade = tPoster(m.top, T.menu, 0, 80, 1080, "pkg:/images/menu_shadow.png", "scaleToFill")
    m.bg = tRect(m.top, 0, 0, T.menu, 1080, "0x151517F2")
    m.av = tPoster(m.top, 122, 54, 60, 60, "pkg:/images/circ.png")
    m.av.blendColor = T.supAlta
    m.ini = tLabel(m.top, 122, 54, 60, 28, T.txt, "", true)
    m.ini.height = 60 : m.ini.horizAlign = "center" : m.ini.vertAlign = "center"
    m.who = tLabel(m.top, 208, 54, 170, 24, T.txt2, "")
    m.who.height = 60 : m.who.vertAlign = "center"
    m.who.visible = false
    m.g = m.top.createChild("Group")
    m.rows = []
    m.top.observeField("focusedChild", "onFocusChange")
end sub

sub onProfile()
    p = m.top.profile
    m.who.text = p
    if p = "" then
        m.ini.text = ""
        if m.avIc = invalid then m.avIc = tIcono(m.top, 136, 68, 32, "user", m.T.txt)
        m.avIc.visible = true
        m.av.blendColor = m.T.supAlta
    else
        m.ini.text = UCase(Left(p, 1))
        if m.avIc <> invalid then m.avIc.visible = false
        m.av.blendColor = perfilColor(p)
    end if
end sub

function perfilColor(n as string) as string
    cols = ["0x4C9BFFFF", "0xBF5AF2FF", "0xFF9F0AFF", "0x32D74BFF", "0xFF375FFF", "0x64D2FFFF"]
    s = 0
    for i = 1 to Len(n)
        s = s + Asc(Mid(n, i, 1))
    end for
    return cols[s mod cols.Count()]
end function

sub build()
    tVaciar(m.g)
    m.rows = []
    items = m.top.items
    for i = 0 to items.Count() - 1
        y = 146 + i * 84
        g = m.g.createChild("Group")
        g.translation = [0, y]
        pill = tPanel(g, 112, 6, 80, 68, m.T.acento, "pill")
        ic = tIcono(g, 130, 18, 44, items[i].icon, m.T.txt2)
        l = tLabel(g, 204, 6, 180, 28, m.T.txt, items[i].t)
        l.height = 68 : l.vertAlign = "center"
        l.visible = false
        m.rows.Push({ g: g, pill: pill, ic: ic, l: l })
    end for
    paint()
end sub

sub onFocusChange()
    open = m.top.hasFocus()
    if open <> m.top.opened then
        m.top.opened = open
        if open then m.top.index = m.top.current
        w = m.T.menu
        if open then w = m.T.menuAbierto
        m.bg.width = w
        m.shade.translation = [w, 0]
        m.shade.width = 80
        if open then m.bg.color = "0x151517FF" else m.bg.color = "0x151517F2"
        m.who.visible = open
    end if
    paint()
end sub

sub paint()
    open = m.top.hasFocus()
    for i = 0 to m.rows.Count() - 1
        r = m.rows[i]
        r.l.visible = open
        cur = (i = m.top.current)
        foc = open and i = m.top.index
        r.pill.visible = cur or foc
        if open then
            r.pill.width = 272
        else
            r.pill.width = 80
        end if
        r.l.font = tFont(28, cur or foc)
        if foc then
            r.pill.blendColor = m.T.foco : r.ic.blendColor = m.T.oscuro : r.l.color = m.T.oscuro
        else if cur then
            r.pill.blendColor = m.T.acento : r.ic.blendColor = m.T.oscuro : r.l.color = m.T.oscuro
        else
            r.ic.blendColor = m.T.txt2 : r.l.color = m.T.txt
        end if
    end for
end sub

function onKeyEvent(key as string, press as boolean) as boolean
    if not press then return false
    i = m.top.index
    if key = "up" then
        if i > 0 then m.top.index = i - 1
        return true
    else if key = "down" then
        if i < m.rows.Count() - 1 then m.top.index = i + 1
        return true
    else if key = "OK" then
        m.top.chosen = i
        return true
    end if
    return false
end function
