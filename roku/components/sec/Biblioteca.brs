' Avance, Mi espacio (guardados), vistos y canales favoritos; se sincronizan con la cuenta.
' Las películas vistas y las peleas guardadas se quedan solo en esta tele.

sub libInit()
    m.lib = emptyLib()
    m.scope = ""
    m.guest = false
    m.kids = false
    m.profName = ""
    m.seen = []
    m.fights = []
    m.playMeta = invalid
    m.hh = rget("hh")
    m.hs = rget("hs")
end sub

function emptyLib() as object
    return { progress: {}, mylist: {}, watched: {}, favch: {} }
end function

' Solo de esta tele
sub loadExtras()
    m.seen = []
    m.fights = []
    if m.guest then return
    d = ParseJson(rget("vistas_" + m.scope))
    if type(d) = "roArray" then m.seen = d
    d = ParseJson(rget("peleasg_" + m.scope))
    if type(d) = "roArray" then m.fights = d
end sub

sub saveExtras()
    if m.guest then return
    while m.seen.Count() > 30
        m.seen.Pop()
    end while
    while m.fights.Count() > 12
        m.fights.Pop()
    end while
    rset("vistas_" + m.scope, FormatJson(m.seen))
    rset("peleasg_" + m.scope, FormatJson(m.fights))
end sub

function seenIndex(kind as string, id as string) as integer
    for i = 0 to m.seen.Count() - 1
        if m.seen[i].kind = kind and m.seen[i].id = id then return i
    end for
    return -1
end function

sub setSeen(kind as string, id as string, title as string, image as string, on as boolean)
    i = seenIndex(kind, id)
    if i >= 0 then m.seen.Delete(i)
    if on then m.seen.Unshift({ kind: kind, id: id, title: Left(title, 60), image: image })
    saveExtras()
end sub

function fightIndex(id as string) as integer
    for i = 0 to m.fights.Count() - 1
        if m.fights[i].id = id then return i
    end for
    return -1
end function

sub onLib(data as object)
    m.lib = emptyLib()
    m.teams = {}
    m.nospoil = {}
    if type(data) = "roArray" then
        for each o in data
            k = Str2(o.key)
            del = (o.deleted = true) or (o.data = invalid)
            if o.kind = "progress" then
                if del then m.lib.progress.Delete(k) else m.lib.progress[k] = o.data
            else if o.kind = "mylist" then
                if del then m.lib.mylist.Delete(k) else m.lib.mylist[k] = o.data
            else if o.kind = "watched" then
                if del then m.lib.watched.Delete(k) else m.lib.watched[k] = true
            else if o.kind = "favch" then
                if del then m.lib.favch.Delete(k) else m.lib.favch[k] = true
            else if o.kind = "team" or o.kind = "nospoil" then
                spApplyRemote(o.kind, k, o.data, del)
            end if
        end for
    end if
    refreshSection()
end sub

sub loadLocalLib()
    spLoadLocal()
    loadExtras()
    m.lib = emptyLib()
    t = rget("lib_local")
    if t <> "" then
        d = ParseJson(t)
        if d <> invalid and d.progress <> invalid then
            m.lib = d
            if m.lib.favch = invalid then m.lib.favch = {}
        end if
    end if
end sub

' Guarda un cambio (avance, guardado, visto, favorito) aquí y en la nube del perfil
sub libPut(kind as string, key as string, data as dynamic, deleted as boolean)
    bucket = m.lib.progress
    if kind = "mylist" then bucket = m.lib.mylist
    if kind = "watched" then bucket = m.lib.watched
    if kind = "favch" then bucket = m.lib.favch
    if deleted then
        bucket.Delete(key)
    else if kind = "watched" or kind = "favch" then
        bucket[key] = true
    else
        bucket[key] = data
    end if
    if m.scope <> "" and m.hh <> "" then
        it = { scope: m.scope, kind: kind, key: key, deleted: deleted }
        if data <> invalid and not deleted then it.data = data
        rpc("put" + Str(m.reqN + 1).Trim(), "cc_put", { p_h: m.hh, p_s: m.hs, p_items: [it] })
    else if not m.guest then
        rset("lib_local", FormatJson(m.lib))
    end if
end sub

' Lo que estás viendo, lo más reciente primero
function continueList() as object
    arr = []
    for each k in m.lib.progress
        p = m.lib.progress[k]
        if p <> invalid then arr.Push(p)
    end for
    arr.SortBy("up", "r")
    return arr
end function

function savedList() as object
    arr = []
    for each k in m.lib.mylist
        s = m.lib.mylist[k]
        if s <> invalid then arr.Push(s)
    end for
    arr.SortBy("added", "r")
    return arr
end function

' Tarjeta 16:9 de «Seguir viendo»
function progressNode(parent as object, p as object) as object
    f = 0
    if p.dur <> invalid and p.dur > 0 then f = p.pos / p.dur
    kind = Str2(p.kind)
    title = Str2(p.t)
    if kind = "episode" then title = title + " · T" + Str2(p.s) + " E" + Str2(p.e)
    n = parent.createChild("ContentNode")
    n.title = title
    n.HDPosterUrl = img(p.img)
    n.addFields({ shape: "wide", kind: kind, xid: Str2(p.id), sid: Str2(p.sid), ext: "", name: Str2(p.t), frac: f, note: "Quedan " + mins(p.dur - p.pos), badge: "" })
    return n
end function

function savedNode(parent as object, s as object) as object
    n = parent.createChild("ContentNode")
    kind = Str2(s.kind)
    n.title = Str2(s.title)
    n.HDPosterUrl = img(s.image)
    n.addFields({ shape: "poster", kind: kind, xid: Str2(s.id), sid: Str2(s.id), ext: "", name: Str2(s.title), frac: 0, note: "", badge: "" })
    return n
end function
