' Foto redonda de un peleador: círculo de fondo, foto (o iniciales) y máscara del color de la tarjeta
function caraIniciales(n as string) as string
    out = ""
    for each w in n.Split(" ")
        if w <> "" and Len(out) < 2 then out = out + Left(w, 1)
    end for
    return UCase(out)
end function

sub caraRedonda(parent as object, x as float, y as float, d as integer, p as object, fondo as string, gano = false as boolean)
    circ = tPoster(parent, x, y, d, d, "pkg:/images/circ.png")
    circ.blendColor = "0x3A3A3CFF"
    nombre = ""
    foto = ""
    if p <> invalid then
        nombre = p.name
        foto = p.photo
    end if
    ini = tLabel(parent, x, y, d, Int(d / 3), "0xF5F5F7FF", caraIniciales(nombre), true)
    ini.height = d : ini.horizAlign = "center" : ini.vertAlign = "center"
    if foto <> invalid and foto <> "" then
        ph = tPoster(parent, x, y, d, d, "", "scaleToZoom")
        m.caraIni.Push({ ph: ph, ini: ini })
        ph.observeFieldScoped("loadStatus", "caraLista")
        ph.uri = foto
        tPoster(parent, x, y, d, d, "pkg:/images/circ_mask.png").blendColor = fondo
    end if
    if gano then tPoster(parent, x - 4, y - 4, d + 8, d + 8, "pkg:/images/circ_ring.png").blendColor = "0x32D74BFF"
end sub

' si la foto cargó, se quitan las iniciales de atrás (las fotos de ESPN son transparentes)
sub caraLista()
    for each c in m.caraIni
        if c.ph.loadStatus = "ready" then c.ini.visible = false
    end for
end sub
