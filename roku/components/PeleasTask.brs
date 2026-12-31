' Peleas: se piden directo desde la tele (ESPN para UFC y PFL, TheSportsDB para box) y se
' convierten aquí, fuera del hilo de la pantalla.
'   res = { ok, at, board, events: { id: evento completo } }
sub init()
    m.top.functionName = "peleasMain"
end sub

function ymd(t as integer) as string
    d = CreateObject("roDateTime")
    d.FromSeconds(t)
    s = d.ToISOString()
    return Left(s, 4) + Mid(s, 6, 2) + Mid(s, 9, 2)
end function

'
' ---------- box en sus propias funciones: si hay una fuente mejor, solo se cambia esto ----------
function urlsBox(now as integer) as object
    d = CreateObject("roDateTime")
    d.FromSeconds(now)
    base = "https://www.thesportsdb.com/api/v1/json/123/eventsseason.php?id=4445&s="
    return [base + Str(d.GetYear()).Trim(), base + Str(d.GetYear() + 1).Trim()]
end function

function getText(url as string) as string
    port = CreateObject("roMessagePort")
    x = CreateObject("roUrlTransfer")
    x.SetMessagePort(port)
    x.SetUrl(url)
    x.SetCertificatesFile("common:/certs/ca-bundle.crt")
    x.InitClientCertificates()
    x.EnableEncodings(true)
    x.AddHeader("User-Agent", "CineCasaRoku/2.0")
    if not x.AsyncGetToString() then return ""
    msg = wait(10000, port)
    if type(msg) <> "roUrlEvent" then
        x.AsyncCancel()
        return ""
    end if
    if msg.GetResponseCode() <> 200 then return ""
    return msg.GetString()
end function

'--- récords de box: primero lo guardado (7 días); lo que falta se pide después, de uno en uno
function fichasGuardadas(eventos as object, now as integer) as object
    reg = CreateObject("roRegistrySection", "cinecasabox")
    memo = invalid
    if reg.Exists("f") then memo = ParseJson(reg.Read("f"))
    if type(memo) <> "roArray" then memo = []
    have = {}
    have.SetModeCaseSensitive()
    for each x in memo
        if x.at > now - 7 * 86400 then have[x.n] = x
    end for
    prox = []
    for each e in eventos
        t = spIso(spS(e.dateEvent) + "T00:00:00Z")
        if t > now - 86400 then prox.Push({ t: t, e: e })
    end for
    prox.SortBy("t")
    fichas = {}
    fichas.SetModeCaseSensitive()
    usados = []
    faltan = []
    for i = 0 to prox.Count() - 1
        if i >= 10 then exit for
        n = plNombresBox(spS(prox[i].e.strEvent))
        if n <> invalid then
            for each nombre in [n.a, n.b]
                ' solo con nombre y apellido
                if Instr(1, nombre, " ") > 0 then
                    x = have[nombre]
                    if x <> invalid then
                        usados.Push(x)
                        if x.f <> invalid then fichas[nombre] = x.f
                    else if faltan.Count() < 20 then
                        faltan.Push(nombre)
                    end if
                end if
            end for
        end if
    end for
    return { fichas: fichas, usados: usados, faltan: faltan }
end function

function pideFicha(nombre as string, now as integer) as dynamic
    body = getText("https://en.wikipedia.org/w/api.php?action=query&format=json&formatversion=2&generator=search&gsrlimit=1&gsrsearch=" + (nombre + " boxer").EncodeUriComponent() + "&prop=revisions%7Cpageimages&rvprop=content&rvslots=main&rvsection=0&piprop=thumbnail&pithumbsize=400")
    if body = "" then return invalid
    d = ParseJson(body)
    if d = invalid then return invalid
    return { "n": nombre, "at": now, "f": plBoxeador(d, nombre) }
end function

sub guardaFichas(usados as object)
    ' el registro de la tele es chico: se guarda lo justo
    lista = []
    lista.Append(usados)
    out = FormatJson(lista)
    while Len(out) > 5000 and lista.Count() > 0
        lista.Pop()
        out = FormatJson(lista)
    end while
    reg = CreateObject("roRegistrySection", "cinecasabox")
    reg.Write("f", out)
    reg.Flush()
end sub

sub entrega(ev as object, full as object, boxEv as object, fichas as object, now as integer, parcial as boolean, fin as boolean)
    todos = []
    todos.Append(ev)
    all = {}
    all.SetModeCaseSensitive()
    for each k in full
        all[k] = full[k]
    end for
    for each o in leeBox(boxEv, fichas)
        todos.Push(o)
        all[o.id] = o
    end for
    m.top.res = { ok: true, at: now, board: plTablero(todos, now), events: all, parcial: parcial, fin: fin }
end sub

function leeBox(eventos as object, fichas as object) as object
    out = []
    for each e in eventos
        out.Push(plBox(e, fichas))
    end for
    return out
end function

function leeMma(d as object, org as string) as object
    out = []
    if type(d.events) = "roArray" then
        for each e in d.events
            out.Push(plEvento(e, org))
        end for
    end if
    return out
end function

sub peleasMain()
    now = CreateObject("roDateTime").AsSeconds()
    rango = "?limit=100&dates=" + ymd(now - 30 * 86400) + "-" + ymd(now + 90 * 86400)
    urls = [
        { org: "UFC", u: "https://site.api.espn.com/apis/site/v2/sports/mma/ufc/scoreboard" + rango },
        { org: "PFL", u: "https://site.api.espn.com/apis/site/v2/sports/mma/pfl/scoreboard" + rango }
    ]
    for each u in urlsBox(now)
        urls.Push({ org: "BOX", u: u })
    end for
    port = CreateObject("roMessagePort")
    jobs = {}
    for each q in urls
        x = CreateObject("roUrlTransfer")
        x.SetMessagePort(port)
        x.SetUrl(q.u)
        x.SetCertificatesFile("common:/certs/ca-bundle.crt")
        x.InitClientCertificates()
        x.EnableEncodings(true)
        if x.AsyncGetToString() then jobs[Str(x.GetIdentity()).Trim()] = { x: x, org: q.org }
    end for
    ev = []
    full = {}
    full.SetModeCaseSensitive()
    good = 0
    boxEv = []
    pend = jobs.Count()
    while pend > 0
        msg = wait(20000, port)
        if type(msg) <> "roUrlEvent" then exit while
        j = jobs[Str(msg.GetSourceIdentity()).Trim()]
        if j <> invalid then
            pend = pend - 1
            d = invalid
            if msg.GetResponseCode() = 200 then d = ParseJson(msg.GetString())
            if type(d) = "roAssociativeArray" then
                good = good + 1
                if j.org = "BOX" then
                    if type(d.events) = "roArray" then boxEv.Append(d.events)
                else
                    for each o in leeMma(d, j.org)
                        ev.Push(o)
                        full[o.id] = o
                    end for
                end if
            end if
        end if
    end while
    if good = 0 then
        m.top.res = { ok: false, at: now, fin: true }
        return
    end if
    ' lo que ya hay se pinta de inmediato; los récords que faltan van llegando
    parcial = good < urls.Count()
    g = fichasGuardadas(boxEv, now)
    entrega(ev, full, boxEv, g.fichas, now, parcial, g.faltan.Count() = 0)
    if g.faltan.Count() = 0 then return
    nuevos = 0
    for i = 0 to g.faltan.Count() - 1
        x = pideFicha(g.faltan[i], now)
        if x <> invalid then
            g.usados.Push(x)
            if x.f <> invalid then
                g.fichas[x.n] = x.f
                nuevos = nuevos + 1
            end if
        end if
        if nuevos >= 4 and i < g.faltan.Count() - 1 then
            entrega(ev, full, boxEv, g.fichas, now, parcial, false)
            nuevos = 0
        end if
    end for
    guardaFichas(g.usados)
    entrega(ev, full, boxEv, g.fichas, now, parcial, true)
end sub
