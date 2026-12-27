sub init()
    T = tema()
    m.T = T
    m.bg = tPanel(m.top, 0, 0, 760, 124, T.sup)
    m.num = tLabel(m.top, 8, 0, 68, 24, T.txt2, "")
    m.num.height = 124 : m.num.horizAlign = "center" : m.num.vertAlign = "center"
    m.logoBg = tPanel(m.top, 80, 26, 104, 72, T.supAlta)
    m.ini = tLabel(m.top, 80, 26, 104, 28, T.txt2, "", true)
    m.ini.height = 72 : m.ini.horizAlign = "center" : m.ini.vertAlign = "center"
    m.logo = tPoster(m.top, 86, 30, 92, 64)
    m.name = tLabel(m.top, 200, 8, 540, 28, T.txt, "", true)
    m.now = tLabel(m.top, 200, 46, 540, 24, T.txt2, "")
    m.track = tRect(m.top, 200, 79, 240, 6, T.supAlta)
    m.bar = tRect(m.top, 200, 79, 0, 6, T.acento)
    m.next = tLabel(m.top, 200, 89, 540, 24, T.txt2, "")
    m.fav = tIcono(m.top, 0, 14, 28, "star_full", T.nuevo)
end sub

sub onContent()
    c = m.top.itemContent
    if c = invalid then return
    if m.obs = invalid or not m.obs.isSameNode(c) then
        if m.obs <> invalid then m.obs.unobserveFieldScoped("rev")
        m.obs = c
        c.observeFieldScoped("rev", "draw")
    end if
    draw()
end sub

sub draw()
    c = m.top.itemContent
    w = m.top.width
    if c = invalid or w <= 0 then return
    m.bg.width = w
    m.num.text = c.num
    m.name.text = c.title
    m.name.width = w - 256
    m.fav.translation = [w - 46, 12]
    m.fav.visible = c.fav
    hasLogo = (Left(c.logo, 4) = "http")
    m.logo.visible = hasLogo
    m.ini.visible = not hasLogo
    if hasLogo then m.logo.uri = c.logo else m.logo.uri = ""
    m.ini.text = UCase(Left(c.title, 3))
    m.now.width = w - 216
    m.next.width = w - 216
    m.now.text = c.now
    m.next.text = c.sig
    f = c.frac
    m.track.visible = f >= 0
    m.bar.visible = f >= 0
    if f > 1 then f = 1
    if f >= 0 then m.bar.width = 240 * f
    onFocus()
end sub

sub onFocus()
    T = m.T
    if m.top.itemHasFocus and m.top.listHasFocus then
        m.bg.blendColor = T.foco
        a = T.oscuro : b = "0x3A3A3CFF"
    else
        m.bg.blendColor = T.sup
        a = T.txt : b = T.txt2
    end if
    m.name.color = a
    m.now.color = b
    m.next.color = b
    m.num.color = b
end sub
