' Tema «Grafito»: colores, letra y ayudas para dibujar. Todo lo de estilo se cambia aquí.
' Zona segura de Roku: nada importante fuera de x 96–1824 y 54–1026.

function tema() as object
    return {
        bg: "0x1C1C1EFF", sup: "0x2C2C2EFF", supAlta: "0x3A3A3CFF",
        txt: "0xF5F5F7FF", txt2: "0xAEAEB2FF", acento: "0x4C9BFFFF",
        vivo: "0xFF453AFF", nuevo: "0xFFD60AFF", oscuro: "0x1C1C1EFF", foco: "0xFFFFFFFF",
        verde: "0x32D74BFF",
        ' medidas: X0 es donde empieza el contenido (a la derecha del menú) y X1 el borde seguro
        x0: 240, x1: 1824, ancho: 1584, menu: 208, menuAbierto: 400
    }
end function

function tFont(size as integer, bold = false as boolean) as object
    f = CreateObject("roSGNode", "Font")
    if bold then f.uri = "font:BoldSystemFontFile" else f.uri = "font:SystemFontFile"
    f.size = size
    return f
end function

function tLabel(parent as object, x as float, y as float, w as float, size as integer, color as string, text = "" as string, bold = false as boolean) as object
    l = parent.createChild("Label")
    l.translation = [x, y]
    if w > 0 then l.width = w
    l.font = tFont(size, bold)
    l.color = color
    l.text = text
    return l
end function

function tParrafo(parent as object, x as float, y as float, w as float, size as integer, color as string, lineas as integer) as object
    l = tLabel(parent, x, y, w, size, color)
    l.wrap = true
    l.maxLines = lineas
    l.lineSpacing = 6
    return l
end function

function tRect(parent as object, x as float, y as float, w as float, h as float, color as string) as object
    r = parent.createChild("Rectangle")
    r.translation = [x, y]
    r.width = w
    r.height = h
    r.color = color
    return r
end function

' Imagen: siempre con tamaño de carga, para no gastar memoria de texturas
function tPoster(parent as object, x as float, y as float, w as float, h as float, uri = "" as string, modo = "scaleToFit" as string) as object
    p = parent.createChild("Poster")
    p.translation = [x, y]
    p.loadWidth = Int(w)
    p.loadHeight = Int(h)
    p.loadDisplayMode = modo
    p.width = w
    p.height = h
    if uri <> "" then p.uri = uri
    return p
end function

' Panel con esquinas redondas (imagen 9-patch blanca teñida)
function tPanel(parent as object, x as float, y as float, w as float, h as float, color as string, forma = "round" as string) as object
    p = parent.createChild("Poster")
    p.translation = [x, y]
    p.width = w
    p.height = h
    p.uri = "pkg:/images/" + forma + ".9.png"
    p.blendColor = color
    return p
end function

function tIcono(parent as object, x as float, y as float, tam as integer, nombre as string, color as string) as object
    p = tPoster(parent, x, y, tam, tam, "pkg:/images/ic_" + nombre + ".png")
    p.blendColor = color
    return p
end function

sub tVaciar(g as object)
    n = g.getChildCount()
    if n > 0 then g.removeChildrenIndex(n, 0)
end sub

' Ancho que ocupa un texto ya puesto en una etiqueta sin ancho fijo
function tAncho(l as object) as float
    return l.boundingRect().width
end function
