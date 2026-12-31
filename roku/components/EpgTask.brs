' Guía de los canales que están a la vista: hasta 6 a la vez, y solo lo que se pide.
'   ask = { ids: [..], day: bool }   res = { id, day, list: [{s, e, t, d}] }
sub init()
    m.top.functionName = "epgMain"
end sub

sub epgMain()
    port = CreateObject("roMessagePort")
    m.top.observeField("ask", port)
    queue = []
    busy = {}
    a = m.top.ask
    if a <> invalid and a.ids <> invalid then
        for each id in a.ids
            queue.Push({ id: id, day: a.day = true, full: false })
        end for
    end if
    while true
        while queue.Count() > 0 and busy.Count() < 6
            j = queue.Shift()
            u = m.top.base + "&action=get_short_epg&stream_id=" + j.id
            if j.full then
                u = m.top.base + "&action=get_simple_data_table&stream_id=" + j.id
            else if j.day then
                u = u + "&limit=48"
            else
                u = u + "&limit=4"
            end if
            x = CreateObject("roUrlTransfer")
            x.SetMessagePort(port)
            x.SetUrl(u)
            x.SetCertificatesFile("common:/certs/ca-bundle.crt")
            x.InitClientCertificates()
            x.EnableEncodings(true)
            x.AddHeader("User-Agent", "IPTVSmartersPro")
            if x.AsyncGetToString() then
                j.x = x
                j.at = CreateObject("roDateTime").AsSeconds()
                busy[Str(x.GetIdentity()).Trim()] = j
            else
                m.top.res = { id: j.id, day: j.day, list: [], err: true }
            end if
        end while
        msg = wait(1000, port)
        if type(msg) = "roSGNodeEvent" then
            a = msg.getData()
            if a <> invalid and a.ids <> invalid then
                ' lo último que se pidió es lo que está a la vista: va primero
                nueva = []
                for each id in a.ids
                    nueva.Push({ id: id, day: a.day = true, full: false })
                end for
                for each j in queue
                    if nueva.Count() < 40 then nueva.Push(j)
                end for
                queue = nueva
            end if
        else if type(msg) = "roUrlEvent" then
            k = Str(msg.GetSourceIdentity()).Trim()
            j = busy[k]
            if j <> invalid then
                busy.Delete(k)
                list = []
                if msg.GetResponseCode() = 200 then list = parseList(msg.GetString())
                if list.Count() = 0 and j.day and not j.full and msg.GetResponseCode() = 200 then
                    queue.Unshift({ id: j.id, day: true, full: true })
                else
                    m.top.res = { id: j.id, day: j.day, list: list, err: msg.GetResponseCode() <> 200 }
                end if
            end if
        end if
        now = CreateObject("roDateTime").AsSeconds()
        for each k in busy.Keys()
            j = busy[k]
            if now - j.at > 20 then
                j.x.AsyncCancel()
                busy.Delete(k)
                m.top.res = { id: j.id, day: j.day, list: [], err: true }
            end if
        end for
    end while
end sub

function num(v as dynamic) as integer
    if v = invalid then return 0
    t = type(v)
    if t = "roString" or t = "String" then return v.ToInt()   ' Val() es Float y corre hasta 64 s las fechas
    if t = "roInteger" or t = "roInt" or t = "Integer" or t = "LongInteger" or t = "roLongInteger" then return v
    return Int(v)
end function

function dec(s as dynamic) as string
    if s = invalid or (type(s) <> "roString" and type(s) <> "String") or s = "" then return ""
    ba = CreateObject("roByteArray")
    ba.FromBase64String(s)
    out = ba.ToAsciiString()
    if out = "" then return s
    return out
end function

function parseList(body as string) as object
    out = []
    d = ParseJson(body)
    if type(d) <> "roAssociativeArray" or type(d.epg_listings) <> "roArray" then return out
    now = CreateObject("roDateTime").AsSeconds()
    for each p in d.epg_listings
        s = num(p.start_timestamp)
        e = num(p.stop_timestamp)
        if e > now - 3600 and s < now + 26 * 3600 and e > s then
            out.Push({ s: s, e: e, t: dec(p.title).Trim(), d: dec(p.description).Trim() })
        end if
    end for
    out.SortBy("s")
    return out
end function
