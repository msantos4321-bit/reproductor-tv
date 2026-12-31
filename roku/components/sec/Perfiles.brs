' Perfiles de la cuenta: «¿Quién está viendo?»

sub onProfiles(data as object)
    latest = {}
    if type(data) = "roArray" then
        for each o in data
            if o.kind = "profile" then
                latest[o.key] = o
            else if o.kind = "pick" then
                spApplyRemote("pick", Str2(o.key), o.data, o.deleted = true)
            end if
        end for
    end if
    profs = []
    for each k in latest
        o = latest[k]
        if o.deleted <> true and o.data <> invalid then
            nm = Str2(o.data.name)
            if nm = "" then nm = "Perfil"
            profs.Push({ id: k, name: nm, kids: (o.data.kids = true) })
        end if
    end for
    profs.SortBy("name")
    m.profiles = profs
    saved = rget("prof")
    for each p in profs
        if p.id = saved then
            useProfile(p)
            return
        end if
    end for
    if profs.Count() = 0 then
        m.scope = ""
        loadLocalLib()
        openSection("inicio", true)
    else if profs.Count() = 1 then
        useProfile(profs[0])
    else
        showProfilePicker()
    end if
end sub

sub showProfilePicker()
    T = m.T
    m.home.visible = false
    m.form.visible = false
    m.brand.visible = true
    m.sub.visible = false
    m.mode = "profiles"
    g = m.pgProfiles
    tVaciar(g)
    g.visible = true
    g.focusable = true
    l = tLabel(g, 96, 220, 1728, 52, T.txt, "¿Quién está viendo?", true)
    l.horizAlign = "center"
    items = []
    for each p in m.profiles
        items.Push({ t: p.name, p: p })
    end for
    items.Push({ t: "Invitado", p: invalid })
    n = items.Count()
    perRow = 6
    m.profItems = items
    m.profNodes = []
    cols = ["0x4C9BFFFF", "0xBF5AF2FF", "0xFF9F0AFF", "0x32D74BFF", "0xFF375FFF", "0x64D2FFFF"]
    cur = 0
    for i = 0 to n - 1
        r = Int(i / perRow)
        inRow = n - r * perRow
        if inRow > perRow then inRow = perRow
        x0 = Int((1920 - (inRow * 220 + (inRow - 1) * 60)) / 2)
        x = x0 + (i mod perRow) * 280
        y = 360 + r * 310
        if n > perRow then y = 330 + r * 310
        c = g.createChild("Group")
        c.translation = [x, y]
        c.scaleRotateCenter = [110, 110]
        ring = tPoster(c, -10, -10, 240, 240, "pkg:/images/circ_ring.png")
        disc = tPoster(c, 0, 0, 220, 220, "pkg:/images/circ.png")
        it = items[i]
        if it.p = invalid then
            disc.blendColor = T.supAlta
            tIcono(c, 66, 66, 88, "user", T.txt)
        else
            s = 0
            for j = 1 to Len(it.t)
                s = s + Asc(Mid(it.t, j, 1))
            end for
            disc.blendColor = cols[s mod cols.Count()]
            a = tLabel(c, 0, 0, 220, 96, T.oscuro, UCase(Left(it.t, 1)), true)
            a.height = 220 : a.horizAlign = "center" : a.vertAlign = "center"
            if it.p.id = rget("prof") then cur = i
        end if
        nm = tLabel(c, -20, 244, 260, 28, T.txt2, it.t)
        nm.horizAlign = "center"
        m.profNodes.Push({ g: c, ring: ring, nm: nm })
    end for
    l = tLabel(g, 96, 966, 1728, 24, T.txt2, "Cada perfil tiene su propio espacio y lo que estaba viendo, igual que en tu celular y tus otras teles.")
    l.horizAlign = "center"
    m.profCur = cur
    paintProfiles()
    g.setFocus(true)
end sub

sub paintProfiles()
    for i = 0 to m.profNodes.Count() - 1
        x = m.profNodes[i]
        f = (i = m.profCur)
        x.ring.visible = f
        if f then
            x.g.scale = [1.08, 1.08]
            x.nm.color = m.T.txt
            x.nm.font = tFont(32, true)
        else
            x.g.scale = [1, 1]
            x.nm.color = m.T.txt2
            x.nm.font = tFont(28, false)
        end if
    end for
end sub

function profilesKey(key as string) as boolean
    n = m.profNodes.Count()
    i = m.profCur
    if key = "right" then
        if i < n - 1 then i = i + 1
    else if key = "left" then
        if i > 0 then i = i - 1
    else if key = "down" then
        if i + 6 < n then i = i + 6 else i = n - 1
    else if key = "up" then
        if i - 6 >= 0 then i = i - 6
    else if key = "OK" then
        it = m.profItems[i]
        if it.p = invalid then useGuest() else useProfile(it.p)
        return true
    else if key = "back" then
        ' sin perfil elegido todavía, Atrás sale de la app
        if m.section <> "" and (m.scope <> "" or m.guest) then
            backToHome()
            return true
        end if
        return false
    else
        return true
    end if
    m.profCur = i
    paintProfiles()
    return true
end function

sub enterProfile()
    m.pgProfiles.visible = false
    m.form.visible = false
    m.brand.visible = false
    m.sub.visible = false
    m.home.visible = true
    m.mode = "home"
end sub

sub useProfile(p as object)
    m.guest = false
    m.scope = p.id
    m.kids = (p.kids = true)
    m.teams = {}
    m.nospoil = {}
    m.alertLast = {}
    rset("prof", p.id)
    m.side.profile = p.name
    m.profName = p.name
    m.lib = emptyLib()
    loadExtras()
    enterProfile()
    openSection("inicio", false)
    inicioLoading("Cargando tu espacio…")
    inicioFocus()
    rpc("lib", "cc_get", { p_h: m.hh, p_s: m.hs, p_since: "1970-01-01T00:00:00Z", p_scopes: [p.id] })
end sub

sub useGuest()
    m.guest = true
    m.scope = ""
    m.kids = false
    m.teams = {}
    m.nospoil = {}
    m.side.profile = "Invitado"
    m.profName = "Invitado"
    m.lib = emptyLib()
    loadExtras()
    enterProfile()
    openSection("inicio", true)
end sub
