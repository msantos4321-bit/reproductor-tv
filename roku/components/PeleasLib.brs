' Peleas: convierte lo que da ESPN (UFC, PFL) y TheSportsDB (box) a lo que pinta la tele.
' Es la traducción de supabase/functions/peleas/transforma.ts (misma salida). Usa spS/spIso de SportsLib.

function plAA(v as dynamic) as object
    if type(v) = "roAssociativeArray" then return v
    return {}
end function

function plArr(v as dynamic) as object
    if type(v) = "roArray" then return v
    return []
end function

function plPesos() as object
    return { "strawweight": "Peso paja", "flyweight": "Peso mosca", "bantamweight": "Peso gallo", "featherweight": "Peso pluma", "lightweight": "Peso ligero", "welterweight": "Peso wélter", "middleweight": "Peso mediano", "light heavyweight": "Peso semicompleto", "heavyweight": "Peso completo", "catchweight": "Peso pactado", "openweight": "Peso libre" }
end function

function plPeso(t as string) as string
    if t = "" then return ""
    b = t.Trim()
    fem = false
    r = CreateObject("roRegex", "^(women'?s|w)\s+(.+)$", "i")
    mm = r.Match(b)
    if mm.Count() > 2 then
        b = mm[2]
        fem = true
    end if
    v = plPesos()[LCase(b)]
    if v = invalid then return t.Trim()
    if fem then v = v + " femenino"
    return v
end function

function plMetodo(d as string) as string
    pares = [["kotko|ko\/tko|knockout", "KO/TKO"], ["submission", "Sumisión"], ["decision", "Decisión"], ["disqual", "Descalificación"], ["no contest", "Sin resultado"], ["draw", "Empate"]]
    for each p in pares
        if CreateObject("roRegex", p[0], "i").IsMatch(d) then return p[1]
    end for
    return ""
end function

function plRec(r as string) as string
    mm = CreateObject("roRegex", "^(\d+)-(\d+)-0$", "").Match(r)
    if mm.Count() > 2 then return mm[1] + "-" + mm[2]
    return r
end function

function plPais(p as string) as string
    t = { "USA": "Estados Unidos", "Brazil": "Brasil", "Mexico": "México", "Russia": "Rusia", "England": "Inglaterra", "Ireland": "Irlanda", "New Zealand": "Nueva Zelanda", "Spain": "España", "France": "Francia", "Germany": "Alemania", "Canada": "Canadá", "Poland": "Polonia", "Japan": "Japón", "South Korea": "Corea del Sur", "Netherlands": "Países Bajos", "Italy": "Italia", "Sweden": "Suecia", "Peru": "Perú", "Kazakhstan": "Kazajistán", "Kyrgyzstan": "Kirguistán", "Uzbekistan": "Uzbekistán", "Saudi Arabia": "Arabia Saudita", "Czech Republic": "República Checa", "Scotland": "Escocia", "Wales": "Gales", "South Africa": "Sudáfrica", "Morocco": "Marruecos", "Dominican Republic": "República Dominicana" }
    v = t[p]
    if v = invalid then return p
    return v
end function

function plPeleador(c as object) as object
    a = plAA(c.athlete)
    id = spS(c.id)
    if id = "" then id = spS(a.id)
    nm = spS(a.displayName)
    if nm = "" then nm = "Por anunciar"
    sh = spS(a.shortName)
    if sh = "" then sh = nm
    rec = ""
    recs = plArr(c.records)
    if recs.Count() > 0 then rec = plRec(spS(plAA(recs[0]).summary))
    flag = plAA(a.flag)
    photo = ""
    if CreateObject("roRegex", "^\d+$", "").IsMatch(id) then photo = "https://a.espncdn.com/i/headshots/mma/players/full/" + id + ".png"
    win = false
    if type(c.winner) = "roBoolean" or type(c.winner) = "Boolean" then win = c.winner
    return { "id": id, "name": nm, "short": sh, "rec": rec, "country": plPais(spS(flag.alt)), "flag": spS(flag.href), "photo": photo, "win": win }
end function

function plPelea(c as object) as object
    status = plAA(c.status)
    st = spS(plAA(status.type).state)
    if st = "" then st = "pre"
    cs = []
    for each x in plArr(c.competitors)
        o = 0
        if x.order <> invalid then o = x.order
        cs.Push({ o: o, c: x })
    end for
    cs.SortBy("o")
    ca = {} : cb = {}
    if cs.Count() > 0 then ca = cs[0].c
    if cs.Count() > 1 then cb = cs[1].c
    a = plPeleador(ca)
    b = plPeleador(cb)
    d = ""
    re = CreateObject("roRegex", "winner|draw|no contest|disqual", "i")
    for each x in plArr(c.details)
        t = spS(plAA(plAA(x).type).text)
        if re.IsMatch(t) then
            d = t
            exit for
        end if
    end for
    met = plMetodo(d)
    hay = a.win or b.win
    ty = plAA(c.type)
    w = spS(ty.abbreviation)
    if w = "" then w = spS(ty.text)
    rounds = 3
    reg = plAA(plAA(c.format).regulation)
    if reg.periods <> invalid then rounds = reg.periods
    per = 0
    if status.period <> invalid then per = status.period
    clk = spS(status.displayClock)
    liv = invalid
    res = invalid
    if st = "in" then liv = { "round": per, "clock": clk }
    if st = "post" then
        if met = "" and not hay then met = "Sin ganador"
        res = { "method": met, "round": per, "time": clk }
    end if
    return { "id": spS(c.id), "date": spS(c.date), "weight": plPeso(w), "rounds": rounds, "st": st, "a": a, "b": b, "live": liv, "result": res }
end function

' ESPN no dice «estelar» o «preliminar»: se sabe por la hora de inicio de cada bloque
function plBloques(comps as object) as object
    seen = {}
    h = []
    for each c in comps
        d = spS(c.date)
        if not seen.DoesExist(d) then
            seen[d] = true
            h.Push(d)
        end if
    end for
    h.Sort("r")
    nombres = ["Cartelera estelar", "Preliminares", "Primeras peleas"]
    out = []
    for i = 0 to h.Count() - 1
        bouts = []
        for j = comps.Count() - 1 to 0 step -1
            if spS(comps[j].date) = h[i] then bouts.Push(plPelea(comps[j]))
        end for
        k = i
        if k > 2 then k = 2
        out.Push({ "name": nombres[k], "date": h[i], "bouts": bouts })
    end for
    return out
end function

function plLugar(v as object) as string
    a = plAA(v.address)
    out = spS(a.city)
    r = ""
    if spS(a.state) <> "" and spS(a.country) = "USA" then r = spS(a.state) else r = plPais(spS(a.country))
    if r <> "" then
        if out <> "" then out = out + ", "
        out = out + r
    end if
    return out
end function

function plEvento(e as object, org as string) as object
    cs = plArr(e.competitions)
    mc = {}
    if cs.Count() > 0 then mc = cs[cs.Count() - 1]
    p = plPelea(mc)
    tv = []
    seen = {}
    for each c in cs
        for each b in plArr(c.broadcasts)
            for each n in plArr(b.names)
                if not seen.DoesExist(n) and tv.Count() < 4 then
                    seen[n] = true
                    tv.Push(n)
                end if
            end for
        end for
    end for
    nm = spS(e.name)
    short = spS(e.shortName)
    if not CreateObject("roRegex", "\d", "").IsMatch(short) then
        s2 = CreateObject("roRegex", "^UFC Fight Night:\s*", "i").Replace(nm, "")
        if s2 <> "" then short = s2
    end if
    dt = spS(mc.date)
    if dt = "" then dt = spS(e.date)
    st = spS(plAA(plAA(e.status).type).state)
    if st = "" then st = "pre"
    venue = plAA(mc.venue)
    sections = []
    if cs.Count() > 1 or p.a.id <> "" then sections = plBloques(cs)
    return { "id": spS(e.id), "org": org, "name": nm, "short": short, "date": dt, "first": spS(e.date), "st": st, "venue": spS(venue.fullName), "city": plLugar(venue), "tv": tv, "poster": "", "bouts": cs.Count(), "main": p, "sections": sections }
end function

function plSinDatos(n as string) as object
    return { "id": "", "name": n, "short": n, "rec": "", "country": "", "flag": "", "photo": "", "win": false }
end function

' «Zuffa Boxing 1 Walsh vs Ocampo», «Prime Video Boxing 17 Nasukawa vs Vargas» -> función y peleadores
function plNombresBox(s as string) as dynamic
    mm = CreateObject("roRegex", "^(.*?)\s+vs\.?\s+(.*?)(?:\s+(?:I{1,3}|IV|V))?$", "i").Match(s.Trim())
    if mm.Count() < 3 then return invalid
    pm = CreateObject("roRegex", "^(.*\b(?:Boxing|Fight Night|Night)\s*\d*)\s+(\S.*)$", "i").Match(mm[1])
    serie = ""
    a = mm[1]
    if pm.Count() > 2 then
        serie = pm[1].Trim()
        a = pm[2]
    end if
    return { "serie": serie, "a": a.Trim(), "b": mm[2].Trim() }
end function

function plPesoBox(s as string) as string
    t = { "minimumweight": "Peso paja", "light flyweight": "Peso minimosca", "flyweight": "Peso mosca", "super flyweight": "Peso supermosca", "bantamweight": "Peso gallo", "super bantamweight": "Peso supergallo", "featherweight": "Peso pluma", "super featherweight": "Peso superpluma", "lightweight": "Peso ligero", "light welterweight": "Peso superligero", "super lightweight": "Peso superligero", "welterweight": "Peso wélter", "light middleweight": "Peso superwélter", "super welterweight": "Peso superwélter", "middleweight": "Peso mediano", "super middleweight": "Peso supermediano", "light heavyweight": "Peso semicompleto", "cruiserweight": "Peso crucero", "bridgerweight": "Peso bridger", "heavyweight": "Peso completo" }
    v = t[LCase(s).Trim()]
    if v = invalid then return ""
    return v
end function

' Minúsculas, sin acentos y solo letras (para comparar el nombre con el título del artículo)
function plLlano(s as string) as string
    s = LCase(s)
    for each p in [["áàâäãåāăą", "a"], ["éèêëēėęě", "e"], ["íìîïīį", "i"], ["óòôöõøōő", "o"], ["úùûüūůű", "u"], ["ñńň", "n"], ["çćč", "c"], ["šśş", "s"], ["žźż", "z"], ["ýÿ", "y"], ["ř", "r"], ["ď", "d"], ["ť", "t"], ["ľĺ", "l"], ["ğ", "g"], ["ÁÀÂÄÃÅ", "a"], ["ÉÈÊË", "e"], ["ÍÌÎÏ", "i"], ["ÓÒÔÖÕØ", "o"], ["ÚÙÛÜ", "u"], ["ÑŃ", "n"], ["ÇĆČ", "c"], ["ŠŚŞ", "s"], ["ŽŹŻ", "z"]]
        for i = 1 to Len(p[0])
            s = s.Replace(Mid(p[0], i, 1), p[1])
        end for
    end for
    s = CreateObject("roRegex", "[^a-z ]", "").ReplaceAll(s, " ")
    return CreateObject("roRegex", "\s+", "").ReplaceAll(s, " ").Trim()
end function

function plCampo(z as string, k as string) as string
    mm = CreateObject("roRegex", "\|\s*" + k + "\s*=([^\n]*)", "i").Match(z)
    if mm.Count() < 2 then return ""
    v = CreateObject("roRegex", "<ref[\s\S]*?(</ref>|/>)", "").ReplaceAll(mm[1], "")
    v = CreateObject("roRegex", "\{\{[^}]*\}\}", "").ReplaceAll(v, "")
    v = CreateObject("roRegex", "\[\[(?:[^\]|]*\|)?([^\]]*)\]\]", "").ReplaceAll(v, "\1")
    return v.Trim()
end function

function plNum(z as string, k as string) as dynamic
    mm = CreateObject("roRegex", "^\d+", "").Match(plCampo(z, k))
    if mm.Count() = 0 then return invalid
    return Int(Val(mm[0]))
end function

' Ficha de un boxeador desde la caja de datos de su artículo. Si no es seguro que es él, invalid.
function plBoxeador(w as object, nombre as string) as dynamic
    q = plAA(plAA(w).query)
    pages = plArr(q.pages)
    if pages.Count() = 0 then return invalid
    p = plAA(pages[0])
    t = ""
    revs = plArr(p.revisions)
    if revs.Count() > 0 then t = spS(plAA(plAA(plAA(revs[0]).slots).main).content)
    partes = []
    for each x in plLlano(nombre).Split(" ")
        if Len(x) > 1 then partes.Push(x)
    end for
    tit = " " + plLlano(CreateObject("roRegex", "\(.*?\)", "").ReplaceAll(spS(p.title), "")) + " "
    if partes.Count() < 2 then return invalid
    for each x in partes
        if Instr(1, tit, " " + x + " ") = 0 then return invalid
    end for
    hit = CreateObject("roRegex", "\{\{\s*Infobox[ _]*(boxer|martial artist)", "i").Match(t)
    if hit.Count() = 0 then return invalid
    z = Mid(t, Instr(1, t, hit[0]), 6000)
    g = plNum(z, "wins")
    total = plNum(z, "total")
    if g = invalid or total = invalid or total = 0 then return invalid
    pe = plNum(z, "losses")
    if pe = invalid then pe = 0
    em = plNum(z, "draws")
    if em = invalid then em = 0
    nc = plNum(z, "no[ _]contests?")
    if nc = invalid then nc = plNum(z, "nc")
    if nc = invalid then nc = 0
    ' si las cuentas no cuadran, mejor nada
    if g + pe + em + nc <> total then return invalid
    zurdo = plCampo(z, "stance")
    partsL = plCampo(z, "birth_place").Split(",")
    lugar = ""
    if partsL.Count() > 0 then lugar = CreateObject("roRegex", "[.\]]", "").ReplaceAll(partsL[partsL.Count() - 1], "").Trim()
    ' si peleó en varias divisiones, la última de la lista es la actual
    bloque = ""
    wm = CreateObject("roRegex", "\|\s*weight\s*=([\s\S]{0,900}?)\n\s*\|\s*(?:height|reach|birth|nationality|stance|realname|nickname|total)\w*\s*=", "i").Match(z)
    if wm.Count() > 1 then bloque = wm[1] else bloque = plCampo(z, "weight")
    pl = ""
    for each mw in CreateObject("roRegex", "([a-z ]*weight)\b", "i").MatchAll(bloque)
        x = mw[1].Trim()
        if plPesoBox(x) <> "" then pl = x
    end for
    extra = { "England": "Inglaterra", "UK": "Reino Unido", "US": "Estados Unidos", "U S": "Estados Unidos", "Denmark": "Dinamarca", "Kazakhstan": "Kazajistán", "Ukraine": "Ucrania", "Philippines": "Filipinas", "Cuba": "Cuba", "Puerto Rico": "Puerto Rico" }
    k = CreateObject("roRegex", "\s+", "").ReplaceAll(lugar, " ")
    country = extra[k]
    if country = invalid then
        country = plPais(k)
        if country = k then
            if CreateObject("roRegex", "U\.S\.|USA", "").IsMatch(plCampo(z, "birth_place")) then country = "Estados Unidos" else country = lugar
        end if
    end if
    r = Str(g).Trim() + "-" + Str(pe).Trim()
    if em > 0 then r = r + "-" + Str(em).Trim()
    ko = plNum(z, "KO")
    if ko = invalid then ko = 0
    stance = ""
    if CreateObject("roRegex", "southpaw", "i").IsMatch(zurdo) then
        stance = "Zurdo"
    else if CreateObject("roRegex", "orthodox", "i").IsMatch(zurdo) then
        stance = "Diestro"
    end if
    photo = spS(plAA(p.thumbnail).source)
    return { "name": CreateObject("roRegex", "\s*\(.*?\)", "").Replace(spS(p.title), ""), "rec": r, "ko": ko, "stance": stance, "weight": plPesoBox(pl), "country": country, "photo": photo, "src": "Wikipedia" }
end function

function plBoxPeleador(x as string, fichas as object) as object
    w = fichas[x]
    if w = invalid then return { "id": "", "name": x, "short": x, "rec": "", "ko": invalid, "stance": "", "country": "", "flag": "", "photo": "", "win": false }
    out = { "id": "", "name": w.name, "short": x, "rec": w.rec, "ko": w.ko, "stance": w.stance, "country": w.country, "flag": "", "photo": w.photo, "win": false }
    if spS(w.weight) <> "" then out["wt"] = w.weight
    return out
end function

function plBox(e as object, fichas as object) as object
    hora = spS(e.strTime) <> "" and spS(e.strTime) <> "00:00:00"
    t = ""
    if hora and spS(e.strTimestamp) <> "" then
        t = spS(e.strTimestamp)
    else
        hh = "00:00:00"
        if hora then hh = spS(e.strTime)
        t = spS(e.dateEvent) + "T" + hh
    end if
    if Right(t, 1) <> "Z" then t = t + "Z"
    n = plNombresBox(spS(e.strEvent))
    st = "pre"
    if CreateObject("roRegex", "finish|FT|after", "i").IsMatch(spS(e.strStatus)) then st = "post"
    city = spS(e.strCity)
    co = spS(e.strCountry)
    extra = { "United Kingdom": "Reino Unido", "United States": "Estados Unidos", "Denmark": "Dinamarca" }
    es = plPais(co)
    if es = co and extra[co] <> invalid then es = extra[co]
    if es <> "" then
        if city <> "" then city = city + ", "
        city = city + es
    end if
    poster = spS(e.strPoster)
    if poster = "" then poster = spS(e.strThumb)
    nm = spS(e.strEvent)
    serie = ""
    pm = invalid
    bouts = 0
    if n <> invalid then
        nm = n.a + " vs. " + n.b
        serie = n.serie
        bouts = 1
        w = ""
        if fichas[n.a] <> invalid and fichas[n.b] <> invalid then
            if fichas[n.a].weight = fichas[n.b].weight then w = fichas[n.a].weight
        end if
        pm = { "id": "", "date": t, "weight": w, "rounds": 0, "st": st, "a": plBoxPeleador(n.a, fichas), "b": plBoxPeleador(n.b, fichas), "live": invalid, "result": invalid }
    end if
    return { "id": "b" + spS(e.idEvent), "org": "BOX", "name": nm, "short": nm, "series": serie, "date": t, "first": t, "timed": hora, "st": st, "venue": spS(e.strVenue), "city": city, "tv": [], "poster": poster, "bouts": bouts, "main": pm, "sections": [] }
end function

' Tablero: en vivo primero, luego lo próximo por fecha, luego resultados de los últimos 30 días
function plTablero(ev as object, ahora as integer) as object
    viva = [] : prox = [] : pas = []
    for each e in ev
        t = spIso(e.date)
        ligero = {}
        ligero.SetModeCaseSensitive()
        for each k in e
            if k <> "sections" then ligero[k] = e[k]
        end for
        if e.st = "in" then viva.Push(ligero)
        if e.st = "pre" and t > ahora - 8 * 3600 then prox.Push({ t: t, e: ligero })
        if e.st = "post" and t > ahora - 30 * 86400 then pas.Push({ t: t, e: ligero })
    end for
    prox.SortBy("t")
    pas.SortBy("t", "r")
    nx = [] : ps = []
    for each x in prox
        if nx.Count() < 24 then nx.Push(x.e)
    end for
    for each x in pas
        if ps.Count() < 12 then ps.Push(x.e)
    end for
    d = CreateObject("roDateTime")
    d.FromSeconds(ahora)
    at = Left(d.ToISOString(), 19) + ".000Z"
    return { "at": at, "live": viva.Count() > 0, "now": viva, "next": nx, "past": ps }
end function
