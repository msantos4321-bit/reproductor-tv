' Caja de texto arriba y teclas abajo. Mide 568 x 784.
sub init()
    m.T = tema()
    m.top.focusable = true
    tPanel(m.top, 0, 0, 568, 76, m.T.sup)
    tIcono(m.top, 22, 22, 32, "search", m.T.txt2)
    m.txt = tLabel(m.top, 70, 0, 480, 32, m.T.txt2, "Escribe aquí", false)
    m.txt.height = 76 : m.txt.vertAlign = "center"
    chars = "abcdefghijklmnñopqrstuvwxyz1234567890"
    m.keys = []
    n = Len(chars)
    for i = 0 to n - 1
        r = Int(i / 6) : c = i mod 6
        ch = Mid(chars, i + 1, 1)
        addKey(c * 96, 92 + r * 80, 88, ch, UCase(ch), r, c, 1)
    end for
    rows = Int((n - 1) / 6) + 1
    y = 92 + rows * 80 + 8
    addKey(0, y, 184, " ", "Espacio", rows, 0, 2)
    addKey(192, y, 184, "del", "Borrar", rows, 2, 2)
    addKey(384, y, 184, "clr", "Limpiar", rows, 4, 2)
    m.cur = 0
    m.top.observeField("focusedChild", "paint")
    paint()
end sub

sub addKey(x as integer, y as integer, w as integer, v as string, t as string, r as integer, c as integer, span as integer)
    bg = tPanel(m.top, x, y, w, 72, m.T.sup)
    l = tLabel(m.top, x, y, w, 28, m.T.txt, t, false)
    l.height = 72 : l.horizAlign = "center" : l.vertAlign = "center"
    m.keys.Push({ bg: bg, l: l, v: v, r: r, c: c, span: span })
end sub

sub onText()
    t = m.top.text
    if t = "" then
        m.txt.text = "Escribe aquí" : m.txt.color = m.T.txt2
    else
        ' si no cabe, se ve el final (lo que se está escribiendo)
        if Len(t) > 24 then t = "…" + Right(t, 23)
        m.txt.text = t : m.txt.color = m.T.txt
    end if
end sub

sub paint()
    foco = m.top.hasFocus()
    for i = 0 to m.keys.Count() - 1
        k = m.keys[i]
        if foco and i = m.cur then
            k.bg.blendColor = m.T.foco : k.l.color = m.T.oscuro
        else
            k.bg.blendColor = m.T.sup : k.l.color = m.T.txt
        end if
    end for
end sub

function findKey(r as integer, c as integer) as integer
    for i = 0 to m.keys.Count() - 1
        k = m.keys[i]
        if k.r = r and c >= k.c and c < k.c + k.span then return i
    end for
    return -1
end function

function onKeyEvent(key as string, press as boolean) as boolean
    if not press then return false
    k = m.keys[m.cur]
    n = -1
    if key = "OK" then
        t = m.top.text
        if k.v = "del" then
            if Len(t) > 0 then t = Left(t, Len(t) - 1)
        else if k.v = "clr" then
            t = ""
        else if Len(t) < 60 then
            t = t + k.v
        end if
        m.top.text = t
        return true
    else if key = "replay" then
        t = m.top.text
        if Len(t) > 0 then m.top.text = Left(t, Len(t) - 1)
        return true
    else if key = "left" then
        if k.c = 0 then return false
        n = findKey(k.r, k.c - 1)
    else if key = "right" then
        if k.c + k.span > 5 then return false
        n = findKey(k.r, k.c + k.span)
    else if key = "up" then
        n = findKey(k.r - 1, k.c)
        if n < 0 then return true
    else if key = "down" then
        n = findKey(k.r + 1, k.c)
        ' la última fila de letras no llena las 6 columnas
        if n < 0 then
            for c = k.c to 0 step -1
                if n < 0 then n = findKey(k.r + 1, c)
            end for
        end if
        if n < 0 then return true
    else
        return false
    end if
    if n >= 0 then
        m.cur = n
        paint()
    end if
    return true
end function
