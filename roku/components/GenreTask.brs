' Géneros y sinopsis de lo guardado en Mi espacio, tal como los da el proveedor.
'   items = [{kind, id}]   res = { "movie:12": {genre, plot, back} }
sub init()
    m.top.functionName = "genreMain"
end sub

function getJson(url as string) as dynamic
    x = CreateObject("roUrlTransfer")
    port = CreateObject("roMessagePort")
    x.SetMessagePort(port)
    x.SetUrl(url)
    x.SetCertificatesFile("common:/certs/ca-bundle.crt")
    x.InitClientCertificates()
    x.EnableEncodings(true)
    x.AddHeader("User-Agent", "IPTVSmartersPro")
    if not x.AsyncGetToString() then return invalid
    msg = wait(12000, port)
    if type(msg) <> "roUrlEvent" then
        x.AsyncCancel()
        return invalid
    end if
    if msg.GetResponseCode() <> 200 then return invalid
    return ParseJson(msg.GetString())
end function

function gs(v as dynamic) as string
    if v = invalid then return ""
    t = type(v)
    if t = "roString" or t = "String" then return v
    if t = "roInteger" or t = "roInt" or t = "Integer" or t = "LongInteger" or t = "roLongInteger" then return Str(v).Trim()
    return ""
end function

function back(info as object) as string
    b = info.backdrop_path
    if type(b) = "roArray" and b.Count() > 0 then return gs(b[0])
    return ""
end function

sub genreMain()
    out = {}
    out.SetModeCaseSensitive()
    series = invalid
    movies = 0
    nuevos = 0
    for each it in m.top.items
        ' se avisa de a poco, para que las filas se vayan acomodando
        if nuevos >= 8 then
            m.top.res = out
            out = {}
            out.SetModeCaseSensitive()
            nuevos = 0
        end if
        nuevos = nuevos + 1
        k = it.kind + ":" + it.id
        if it.kind = "series" then
            if series = invalid then
                series = {}
                d = getJson(m.top.base + "&action=get_series")
                if type(d) = "roArray" then
                    for each x in d
                        series[gs(x.series_id)] = x
                    end for
                end if
            end if
            x = series[it.id]
            if x <> invalid then out[k] = { genre: generoNorm(gs(x.genre)), plot: gs(x.plot), back: back(x) }
        else if it.kind = "movie" and movies < 80 then
            movies = movies + 1
            d = getJson(m.top.base + "&action=get_vod_info&vod_id=" + it.id)
            if type(d) = "roAssociativeArray" and type(d.info) = "roAssociativeArray" then
                i = d.info
                p = gs(i.plot)
                if p = "" then p = gs(i.description)
                out[k] = { genre: generoNorm(gs(i.genre)), plot: p, back: back(i) }
            end if
        end if
    end for
    m.top.res = out
end sub
