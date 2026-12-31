sub init()
    m.T = tema()
    m.g = m.top.createChild("Group")
    m.shadow = m.g.createChild("Poster")
    m.shadow.uri = "pkg:/images/shadow.9.png"
    m.body = m.g.createChild("Group")
    m.ring = m.g.createChild("Poster")
    m.ring.uri = "pkg:/images/ring.9.png"
    m.name = tLabel(m.top, 0, 0, 100, 24, m.T.txt, "", true)
    m.name.horizAlign = "center"
    m.sig = ""
end sub

sub onContent()
    c = m.top.itemContent
    if c = invalid then return
    if m.obs <> invalid and m.obs.isSameNode(c) then
    else
        if m.obs <> invalid and m.obs.hasField("rev") then m.obs.unobserveFieldScoped("rev")
        m.obs = c
        if c.hasField("rev") then c.observeFieldScoped("rev", "draw")
    end if
    draw()
end sub

function fv(c as object, k as string, d as dynamic) as dynamic
    if c.hasField(k) then
        v = c.getField(k)
        if v <> invalid then return v
    end if
    return d
end function

sub draw()
    c = m.top.itemContent
    w = m.top.width : h = m.top.height
    if c = invalid or w <= 0 or h <= 0 then return
    T = m.T
    shape = fv(c, "shape", "poster")
    ih = h - 40
    if shape = "ep" then ih = h - 76
    if shape = "setting" then ih = h
    m.ih = ih
    tVaciar(m.body)
    m.shadow.translation = [-22, -14]
    m.shadow.width = w + 44 : m.shadow.height = ih + 40
    m.ring.translation = [-8, -8]
    m.ring.width = w + 16 : m.ring.height = ih + 16
    m.g.scaleRotateCenter = [w / 2, ih / 2]
    bg = tRect(m.body, 0, 0, w, ih, T.sup)
    frac = fv(c, "frac", 0)
    if shape = "setting" then
        bg.color = "0x00000000"
        tPanel(m.body, 0, 0, w, h, T.sup)
        tIcono(m.body, 24, 24, 40, fv(c, "icon", "settings"), T.acento)
        l = tParrafo(m.body, 24, 76, w - 48, 28, T.txt, 2)
        l.text = c.title
        l.font = tFont(28, true)
        l.lineSpacing = 0
        v = tLabel(m.body, 24, h - 42, w - 48, 24, T.txt2, fv(c, "meta", ""))
        m.name.visible = false
        onFocus()
        return
    end if
    uri = c.HDPosterUrl
    if shape = "logo" then
        if uri = "" or uri = "pkg:/images/poster.png" then
            l = tParrafo(m.body, 14, 14, w - 28, 28, T.txt, 3)
            l.height = ih - 28
            l.horizAlign = "center" : l.vertAlign = "center"
            l.text = c.title
        else
            p = tPoster(m.body, 20, 16, w - 40, ih - 32, uri)
        end if
    else
        ' cartel con su relleno mientras carga o si falla
        p = tPoster(m.body, 0, 0, w, ih, "", "scaleToZoom")
        p.loadingBitmapUri = "pkg:/images/poster.png"
        p.failedBitmapUri = "pkg:/images/poster.png"
        if uri = "" then uri = "pkg:/images/poster.png"
        p.uri = uri
        ' sin imagen propia: el título dentro del cartel para saber qué es
        if uri = "pkg:/images/poster.png" then
            l = tParrafo(m.body, 14, ih - 116, w - 28, 24, T.txt2, 3)
            l.height = 104 : l.horizAlign = "center" : l.vertAlign = "bottom"
            l.text = c.title
        end if
    end if
    note = fv(c, "note", "")
    if note <> "" then
        tRect(m.body, 0, ih - 46, w, 46, "0x000000B8")
        tLabel(m.body, 14, ih - 43, w - 28, 24, T.txt, note)
    end if
    if frac > 0 then
        if frac > 1 then frac = 1
        tRect(m.body, 0, ih - 6, w, 6, "0x000000CC")
        tRect(m.body, 0, ih - 6, w * frac, 6, T.acento)
    end if
    badge = fv(c, "badge", "")
    if badge <> "" then
        bl = tLabel(m.body, 0, 0, 0, 24, T.oscuro, badge, true)
        bw = tAncho(bl) + 24
        bp = tPanel(m.body, w - bw - 8, 8, bw, 36, T.nuevo)
        m.body.removeChild(bl) : m.body.appendChild(bl)
        bl.translation = [w - bw + 4, 11]
    end if
    if fv(c, "seen", false) = true then
        tPoster(m.body, w - 50, 8, 42, 42, "pkg:/images/circ.png").blendColor = "0x000000CC"
        tIcono(m.body, w - 43, 15, 28, "check", T.verde)
    end if
    if fv(c, "fav", false) = true then tIcono(m.body, w - 40, ih - 40, 30, "star_full", T.nuevo)
    m.name.width = w
    if shape = "ep" then
        m.name.horizAlign = "left"
        m.name.translation = [0, ih + 10]
        m.name.text = c.title
        tLabel(m.body, 0, ih + 42, w, 24, T.txt2, fv(c, "meta", ""))
    else
        m.name.horizAlign = "center"
        m.name.translation = [0, ih + 16]
        m.name.text = c.title
    end if
    onFocus()
end sub

sub onFocus()
    c = m.top.itemContent
    if c = invalid then return
    f = 0.0
    if m.top.gridHasFocus or m.top.rowListHasFocus then
        f = m.top.focusPercent
        if m.top.rowFocusPercent >= 0 then f = f * m.top.rowFocusPercent
    end if
    s = 1.0 + 0.06 * f
    m.g.scale = [s, s]
    m.ring.opacity = f
    m.shadow.opacity = f
    shape = fv(c, "shape", "poster")
    if shape = "ep" then
        m.name.visible = true
    else if shape <> "setting" then
        m.name.visible = f > 0.6
    end if
end sub
