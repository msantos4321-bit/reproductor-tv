sub init()
    m.a = m.top.findNode("a")
    m.top.visible = false
end sub

sub onActive()
    m.top.visible = m.top.active
    if m.top.active then m.a.control = "start" else m.a.control = "stop"
end sub
