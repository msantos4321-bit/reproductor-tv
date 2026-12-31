' Hace una petición HTTP(S) fuera del hilo de la interfaz.
' request = { id, url, method ("GET"|"POST"), body (cadena JSON), headers (assocarray),
'             parse (bool: devuelve data ya convertido), sortKey ("added"|"last_modified"), limit (int),
'             filter (texto en minúsculas a buscar en "name") }
sub init()
    m.top.functionName = "doRequest"
end sub

sub doRequest()
    r = m.top.request
    port = CreateObject("roMessagePort")
    x = CreateObject("roUrlTransfer")
    x.SetMessagePort(port)
    x.SetUrl(r.url)
    x.SetCertificatesFile("common:/certs/ca-bundle.crt")
    x.InitClientCertificates()
    x.EnableEncodings(true)
    x.RetainBodyOnError(true)
    ua = "CineCasaRoku/2.0"
    ' Algunos proveedores solo aceptan apps conocidas: con ellos se presenta como las más comunes
    if Instr(1, r.url, "supabase.co") = 0 then ua = "IPTVSmartersPro"
    x.AddHeader("User-Agent", ua)
    if r.headers <> invalid then
        for each k in r.headers
            x.AddHeader(k, r.headers[k])
        end for
    end if
    ok = false
    if r.method = "POST" then
        x.AddHeader("Content-Type", "application/json")
        ok = x.AsyncPostFromString(r.body)
    else
        ok = x.AsyncGetToString()
    end if
    res = { id: r.id, code: -1, body: "" }
    if ok then
        msg = wait(45000, port)
        if type(msg) = "roUrlEvent" then
            res.code = msg.GetResponseCode()
            res.body = msg.GetString()
        else
            x.AsyncCancel()
        end if
    end if
    if r.parse = true then
        d = invalid
        if res.body <> "" then d = ParseJson(res.body)
        if type(d) = "roArray" then
            if r.filter <> invalid and r.filter <> "" then
                out = []
                for each it in d
                    if it.name <> invalid and type(it.name) = "roString" and Instr(1, LCase(it.name), r.filter) > 0 then out.Push(it)
                    if out.Count() >= 120 then exit for
                end for
                d = out
            end if
            if r.sortKey = "name" then
                orderByName(d)
            else if r.sortKey <> invalid and r.sortKey <> "" then
                k = r.sortKey
                for each it in d
                    v = it[k]
                    n = 0
                    if v <> invalid then
                        if type(v) = "roString" or type(v) = "String" then
                            if k = "rating" then n = Val(v) else n = v.ToInt()
                        else
                            n = v
                        end if
                    end if
                    it["_s"] = n
                end for
                d.SortBy("_s", "r")
            end if
            if r.keep <> invalid then
                out = []
                for each it in d
                    if r.keep[txt(it.stream_id)] <> invalid then out.Push(it)
                end for
                d = out
            end if
            res.total = d.Count()
            desde = 0
            if r.offset <> invalid then desde = r.offset
            if r.limit <> invalid and r.limit > 0 and (desde > 0 or d.Count() > r.limit) then
                out = []
                fin = desde + r.limit - 1
                if fin > d.Count() - 1 then fin = d.Count() - 1
                for i = desde to fin
                    out.Push(d[i])
                end for
                d = out
            end if
        end if
        if r.only <> invalid and type(d) = "roAssociativeArray" then
            o = {}
            for each k in r.only
                if d[k] <> invalid then o[k] = d[k]
            end for
            d = o
        end if
        if r.nodes <> invalid then
            res.ok = (type(d) = "roArray")
            if r.chunk = true and res.ok and d.Count() > 300 then
                ' lo primero se entrega ya; el resto llega por partes
                res.node = buildNodes(d, r, 0, 199)
                res.body = ""
                m.top.response = res
                i = 200
                while i < d.Count()
                    m.top.more = buildNodes(d, r, i, i + 499)
                    i = i + 500
                end while
                return
            end if
            res.node = buildNodes(d, r, 0, -1)
            d = invalid
        end if
        res.data = d
        res.body = ""
    end if
    m.top.response = res
end sub

sub orderByName(d as object)
    for each it in d
        n = ""
        if it.name <> invalid and (type(it.name) = "roString" or type(it.name) = "String") then n = LCase(it.name)
        it["_s"] = n
    end for
    d.SortBy("_s")
end sub

function txt(v as dynamic) as string
    if v = invalid then return ""
    t = type(v)
    if t = "roString" or t = "String" then return v
    if t = "roInteger" or t = "roInt" or t = "Integer" or t = "roFloat" or t = "Float" or t = "Double" or t = "roDouble" or t = "LongInteger" or t = "roLongInteger" then return Str(v).Trim()
    return ""
end function

function picture(v as dynamic) as string
    s = txt(v)
    if Left(s, 4) <> "http" then return "pkg:/images/poster.png"
    return s
end function

' Arma la lista completa aquí, fuera del hilo de la pantalla
function buildNodes(d as dynamic, r as object, desde as integer, hasta as integer) as object
    root = CreateObject("roSGNode", "ContentNode")
    if type(d) <> "roArray" then return root
    kind = r.nodes
    nowS = CreateObject("roDateTime").AsSeconds()
    list = []
    if hasta < 0 or hasta > d.Count() - 1 then hasta = d.Count() - 1
    num = desde
    for k = desde to hasta
        it = d[k]
        n = CreateObject("roSGNode", "ContentNode")
        nm = txt(it.name)
        if nm = "" then nm = txt(it.title)
        num = num + 1
        if kind = "live" then
            c = txt(it.num)
            if c = "" then c = Str(num).Trim()
            logo = txt(it.stream_icon)
            n.addFields({ kind: "live", xid: txt(it.stream_id), sid: "", ext: "", num: c, logo: logo, now: "", sig: "", frac: -1.0, fav: (r.favs <> invalid and r.favs[txt(it.stream_id)] <> invalid), rev: 0, shape: "logo", cat: txt(it.category_id) })
            n.title = nm
            n.HDPosterUrl = picture(logo)
        else if kind = "series" then
            id = txt(it.series_id)
            badge = ""
            if nowS - txt(it.last_modified).ToInt() < 7 * 86400 then badge = "EP. NUEVO"
            n.addFields({ kind: "series", xid: id, sid: id, ext: "", badge: badge, shape: "poster" })
            n.title = nm
            n.HDPosterUrl = picture(it.cover)
        else
            badge = ""
            if nowS - txt(it.added).ToInt() < 7 * 86400 then badge = "NUEVO"
            n.addFields({ kind: "movie", xid: txt(it.stream_id), sid: "", ext: txt(it.container_extension), badge: badge, shape: "poster" })
            n.title = nm
            n.HDPosterUrl = picture(it.stream_icon)
        end if
        list.Push(n)
    end for
    if list.Count() > 0 then root.appendChildren(list)
    return root
end function
