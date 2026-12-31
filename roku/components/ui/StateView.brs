sub init()
    m.T = tema()
    m.g = m.top.createChild("Group")
    m.top.focusable = true
    m.top.observeField("focusedChild", "onFocusChange")
    m.bar = invalid
end sub

' state = {} (nada) | {load: texto} | {title, text, button, icon}
sub build()
    had = m.top.isInFocusChain()
    tVaciar(m.g)
    m.bar = invalid
    s = m.top.state
    m.top.hasButton = false
    if s = invalid or s.Count() = 0 then
        m.top.visible = false
        return
    end if
    m.top.visible = true
    w = m.top.w
    if s.load <> invalid then
        sp = m.g.createChild("Spinner")
        sp.translation = [w / 2 - 40, 0]
        sp.active = true
        l = tParrafo(m.g, 0, 110, w, 28, m.T.txt2, 2)
        l.horizAlign = "center"
        l.text = s.load
        return
    end if
    y = 0
    if s.icon <> invalid then
        tIcono(m.g, w / 2 - 44, 0, 88, s.icon, m.T.txt2)
        y = 112
    end if
    if s.title <> invalid then
        l = tParrafo(m.g, 0, y, w, 40, m.T.txt, 2)
        l.font = tFont(40, true)
        l.horizAlign = "center"
        l.text = s.title
        y = y + l.boundingRect().height + 16
    end if
    if s.text <> invalid then
        l = tParrafo(m.g, 0, y, w, 28, m.T.txt2, 5)
        l.horizAlign = "center"
        l.text = s.text
        y = y + l.boundingRect().height + 36
    end if
    if s.button <> invalid then
        m.bar = m.g.createChild("ButtonBar")
        icon = "refresh-cw"
        if s.bicon <> invalid then icon = s.bicon
        m.bar.items = [{ t: s.button, icon: icon }]
        br = m.bar.boundingRect()
        m.bar.translation = [(w - br.width) / 2, y + 8]
        m.bar.observeField("chosen", "onChosen")
        m.top.hasButton = true
        if had then m.bar.setFocus(true)
    end if
end sub

sub onFocusChange()
    if m.top.hasFocus() and m.bar <> invalid then m.bar.setFocus(true)
end sub

sub onChosen()
    m.top.action = true
end sub
