' Guardado en la tele, red y utilidades.

' ---------------- almacenamiento ----------------
function rget(k as string) as string
    if m.reg.Exists(k) then return m.reg.Read(k)
    return ""
end function

sub rset(k as string, v as string)
    m.reg.Write(k, v)
    m.reg.Flush()
end sub

' ---------------- red ----------------
sub request(id as string, url as string, method as string, body as string, headers as object)
    m.reqN = m.reqN + 1
    t = CreateObject("roSGNode", "HttpTask")
    t.request = { id: id, url: url, method: method, body: body, headers: headers }
    t.observeField("response", "onResponse")
    m.tasks[id] = t   ' se guarda para que no se libere antes de terminar
    t.control = "RUN"
end sub

sub rpc(id as string, fn as string, args as object)
    request(id, m.cloud + fn, "POST", FormatJson(args), { apikey: m.key })
end sub

function base() as string
    s = m.server.Trim()
    if Left(LCase(s), 4) <> "http" then s = "http://" + s
    i = Instr(1, LCase(s), "/player_api.php")
    if i > 0 then s = Left(s, i - 1)
    while Right(s, 1) = "/"
        s = Left(s, Len(s) - 1)
    end while
    return s
end function

' Liga de un video del proveedor (usuario y contraseña codificados por si traen símbolos)
function streamUrl(kind as string, id as string, ext as string) as string
    return base() + "/" + kind + "/" + m.user.EncodeUriComponent() + "/" + m.pass.EncodeUriComponent() + "/" + id + "." + ext
end function

function api(action as string) as string
    u = base() + "/player_api.php?username=" + m.user.EncodeUriComponent() + "&password=" + m.pass.EncodeUriComponent()
    if action <> "" then u = u + "&action=" + action
    return u
end function

' Petición GET al proveedor que ya llega convertida (y opcionalmente ordenada, filtrada y recortada)
sub req(id as string, url as string, opts as object)
    m.reqN = m.reqN + 1
    t = CreateObject("roSGNode", "HttpTask")
    r = { id: id, url: url, method: "GET", body: "", headers: invalid }
    r.Append(opts)
    t.request = r
    t.observeField("response", "onResponse")
    m.tasks[id] = t
    t.control = "RUN"
end sub

sub onResponse(e as object)
    r = e.getData()
    id = r.id
    data = r.data
    if data = invalid and r.body <> invalid and r.body <> "" then data = ParseJson(r.body)
    m.tasks.Delete(id)
    if Left(id, 3) = "sp:" then
        spOnResponse(id, r.code, data)
    else if id = "login" then
        onLogin(r.code, data)
    else if id = "check" or id = "ping" then
        onPing(id = "check", r.code, data)
    else if id = "owner" then
        onOwner(r.body)
    else if id = "lsrv" then
        onLsrv(data)
    else if id = "help" then
        onHelp(data)
    else if id = "trial" then
        onTrial(data)
    else if id = "activate" then
        onActivate(r.body)
    else if id = "prof" then
        onProfiles(data)
    else if id = "lib" then
        onLib(data)
    else if id = "recentMovies" or id = "recentSeries" then
        onRecent(id, r.code, data)
    else if Left(id, 6) = "hinfo:" then
        onHeroInfo(Mid(id, 7), data)
    else if Left(id, 5) = "cats:" then
        onCats(Mid(id, 6), r.code, data)
    else if Left(id, 6) = "items:" then
        onItems(Mid(id, 7), r)
    else if id = "lcats" then
        onLiveCats(r.code, data)
    else if id = "chsp" then
        onSpaceChannels(r)
    else if Left(id, 3) = "ch:" then
        onChannels(Mid(id, 4), r)
    else if id = "vinfo" then
        onVodInfo(data)
    else if id = "sinfo" then
        onSeriesInfo(data)
    else if id = "pairNew" then
        onPairNew(r.body)
    else if id = "pairGet" then
        onPairGet(data)
    else if id = "hpPoll" then
        onHpPoll(r.body)
    end if
end sub

' ---------------- utilidades ----------------
function nowMs() as longinteger
    s& = CreateObject("roDateTime").AsSeconds()
    return s& * 1000&
end function

function mins(ms as dynamic) as string
    s = Int(ms / 1000)
    h = Int(s / 3600)
    mm = Int((s - h * 3600) / 60)
    if h > 0 then return Str(h).Trim() + " h " + Str(mm).Trim() + " min"
    return Str(mm).Trim() + " min"
end function

' 4:05 o 1:02:33
function reloj(sec as dynamic) as string
    s = Int(sec)
    if s < 0 then s = 0
    h = Int(s / 3600)
    mm = Int((s - h * 3600) / 60)
    ss = s mod 60
    out = Str(mm).Trim()
    if h > 0 then out = Str(h).Trim() + ":" + Right("0" + out, 2)
    return out + ":" + Right("0" + Str(ss).Trim(), 2)
end function

function joinMeta(parts as object) as string
    out = ""
    for each p in parts
        if p <> invalid and p <> "" and p <> "0" then
            if out <> "" then out = out + "   ·   "
            out = out + p
        end if
    end for
    return out
end function

function img(v as dynamic) as string
    s = Str2(v)
    if Left(s, 4) <> "http" then return "pkg:/images/poster.png"
    return s
end function

function contentList(titles as object) as object
    c = CreateObject("roSGNode", "ContentNode")
    for each t in titles
        n = c.createChild("ContentNode")
        n.title = t
    end for
    return c
end function
function Str2(v as dynamic) as string
    if v = invalid then return ""
    t = type(v)
    if t = "roString" or t = "String" then return v
    if t = "roInteger" or t = "roInt" or t = "Integer" or t = "roFloat" or t = "Float" or t = "Double" or t = "roDouble" or t = "LongInteger" or t = "roLongInteger" then return Str(v).Trim()
    if t = "roBoolean" or t = "Boolean" then
        if v then return "1"
        return "0"
    end if
    return ""
end function

function fmt(ext as string) as string
    e = LCase(ext)
    if e = "m3u8" then return "hls"
    if e = "mkv" then return "mkv"
    if e = "ts" then return "ts"
    return "mp4"
end function
