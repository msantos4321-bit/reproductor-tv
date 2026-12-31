' Buscar: teclado propio a la izquierda, resultados a la derecha mientras se escribe.

sub searchBuild()
    if m.built.search = true then return
    m.built.search = true
    T = m.T
    g = m.pgSearch
    l = tLabel(g, 240, 54, 560, 40, T.txt, "Buscar", true)
    m.kb = g.createChild("KeyPad")
    m.kb.translation = [240, 124]
    m.kb.observeField("text", "onKbText")
    m.sHint = tParrafo(g, 240, 896, 568, 24, T.txt2, 3)
    m.sRows = g.createChild("RowList")
    m.sRows.translation = [864, 54]
    m.sRows.itemComponentName = "CardItem"
    m.sRows.itemSize = [960, 320]
    m.sRows.numRows = 3
    m.sRows.itemSpacing = [0, 4]
    m.sRows.rowItemSpacing = [[26, 0]]
    m.sRows.showRowLabel = [true]
    m.sRows.rowLabelOffset = [[0, 8]]
    m.sRows.rowLabelColor = T.txt
    m.sRows.rowLabelFont = tFont(32, true)
    m.sRows.drawFocusFeedback = false
    m.sRows.vertFocusAnimationStyle = "floatingFocus"
    m.sRows.rowFocusAnimationStyle = "floatingFocus"
    m.sRows.observeField("rowItemSelected", "onSRowSelect")
    m.sRecentTitle = tLabel(g, 864, 128, 700, 32, T.txt, "Búsquedas recientes", true)
    m.sRecent = g.createChild("LabelList")
    m.sRecent.translation = [864, 190]
    m.sRecent.itemSize = [760, 68]
    m.sRecent.itemSpacing = [0, 10]
    m.sRecent.numRows = 8
    m.sRecent.vertFocusAnimationStyle = "floatingFocus"
    m.sRecent.focusBitmapUri = "pkg:/images/round.9.png"
    m.sRecent.focusBitmapBlendColor = T.foco
    m.sRecent.color = T.txt
    m.sRecent.focusedColor = T.oscuro
    m.sRecent.font = tFont(28, false)
    m.sRecent.focusedFont = tFont(28, true)
    m.sRecent.observeField("itemSelected", "onRecentSel")
    m.sState = g.createChild("StateView")
    m.sState.translation = [894, 380]
    m.sState.observeField("action", "onSearchRetry")
end sub

sub searchOpen()
    searchBuild()
    m.pgSearch.visible = true
    b = api("")
    if m.sTask = invalid or m.sBase <> b then searchStart()
    fillRecent()
    onKbText()
end sub

sub searchStart()
    m.sBase = api("")
    if m.sTask <> invalid then
        m.sTask.unobserveField("results")
        m.sTask.unobserveField("status")
        m.sTask.control = "STOP"
    end if
    m.sTask = CreateObject("roSGNode", "SearchTask")
    m.sTask.base = m.sBase
    m.sTask.observeField("results", "onSearchResults")
    m.sTask.observeField("status", "onSearchStatus")
    m.sTask.control = "RUN"
end sub

sub onSearchRetry()
    m.kb.setFocus(true)
    searchStart()
    m.sTask.query = m.kb.text
    onKbText()
end sub

sub onSearchStatus(ev as object)
    if m.sTask = invalid or not ev.getRoSGNode().isSameNode(m.sTask) then return
    if m.sTask.status = "loading" then
        m.sHint.text = "Preparando la búsqueda (solo la primera vez)…"
    else if m.sTask.status = "error" then
        m.sHint.text = ""
    else
        m.sHint.text = "Con 2 letras ya ves resultados. Sin importar acentos."
    end if
    onKbText()
end sub

sub onKbText()
    if m.sTask = invalid then return
    q = m.kb.text
    short = Len(q.Trim()) < 2
    m.sRecentTitle.visible = short
    m.sRecent.visible = short
    if m.sTask.status = "error" then
        m.sRows.content = invalid
        m.sRecentTitle.visible = false
        m.sRecent.visible = false
        m.sState.state = { title: "No se pudo preparar la búsqueda", text: "Tu proveedor no contestó. Revisa el internet de la tele.", button: "Reintentar" }
        return
    end if
    if short then
        m.sRows.content = invalid
        if m.sRecent.content = invalid or m.sRecent.content.getChildCount() = 0 then
            m.sRecentTitle.visible = false
            m.sState.state = { icon: "search", title: "Busca por nombre", text: "Películas, series y canales en vivo, todo junto." }
        else
            m.sState.state = {}
        end if
        return
    end if
    if m.sTask.status <> "ready" then m.sState.state = { load: "Buscando…" }
    m.sTask.query = q
end sub

sub onSearchResults(ev as object)
    if m.sTask = invalid or not ev.getRoSGNode().isSameNode(m.sTask) then return
    r = m.sTask.results
    if r = invalid or r.q <> m.kb.text or Len(r.q.Trim()) < 2 then return
    root = CreateObject("roSGNode", "ContentNode")
    total = 0
    labels = { movie: "Películas", series: "Series", live: "Canales" }
    sizes = [] : heights = []
    for each kind in ["movie", "series", "live"]
        arr = r[kind]
        if arr <> invalid and arr.Count() > 0 then
            row = root.createChild("ContentNode")
            row.title = labels[kind] + " (" + Str(arr.Count()).Trim() + ")"
            shape = "poster"
            if kind = "live" then
                shape = "logo"
                sizes.Push([260, 186])
                heights.Push(240)
            else
                sizes.Push([158, 277])
                heights.Push(330)
            end if
            for each it in arr
                n = row.createChild("ContentNode")
                n.title = it.t
                n.HDPosterUrl = img(it.img)
                ext = ""
                if it.ext <> invalid then ext = it.ext
                n.addFields({ shape: shape, kind: kind, xid: it.id, sid: it.id, ext: ext, num: "" })
                total = total + 1
            end for
        end if
    end for
    if total = 0 then
        m.sRows.content = invalid
        m.sState.state = { icon: "search", title: "Sin resultados", text: "No encontramos «" + Left(m.kb.text, 30) + "». Prueba con otra palabra del título." }
    else
        m.sState.state = {}
        m.sRows.rowItemSize = sizes
        m.sRows.rowHeights = heights
        m.sRows.content = root
    end if
end sub

sub onSRowSelect()
    f = m.sRows.rowItemSelected
    it = m.sRows.content.getChild(f[0]).getChild(f[1])
    if it = invalid then return
    addRecent(m.kb.text.Trim())
    if it.kind = "live" then
        m.playFrom = m.sRows
        playLiveFrom(m.sRows.content.getChild(f[0]), f[1])
    else
        openDetail(it, m.sRows, false)
    end if
end sub

function recentList() as object
    d = ParseJson(rget("recentSearch"))
    if type(d) <> "roArray" then d = []
    return d
end function

sub addRecent(q as string)
    if Len(q) < 2 then return
    d = recentList()
    out = [q]
    for each x in d
        if LCase(x) <> LCase(q) and out.Count() < 8 then out.Push(x)
    end for
    rset("recentSearch", FormatJson(out))
    fillRecent()
end sub

sub fillRecent()
    m.sRecent.content = contentList(recentList())
end sub

sub onRecentSel()
    n = m.sRecent.content.getChild(m.sRecent.itemSelected)
    if n = invalid then return
    m.kb.setFocus(true)
    m.kb.text = n.title
end sub

function searchKey(key as string) as boolean
    hasRows = (m.sRows.content <> invalid and m.sRows.content.getChildCount() > 0)
    if m.kb.isInFocusChain() then
        if key = "right" then
            if hasRows then
                m.sRows.setFocus(true)
            else if m.sState.hasButton then
                m.sState.setFocus(true)
            else if m.sRecent.visible and m.sRecent.content.getChildCount() > 0 then
                m.sRecent.setFocus(true)
            end if
            return true
        else if key = "up" or key = "down" then
            return true
        end if
    else
        if key = "left" or key = "back" then
            m.kb.setFocus(true)
            return true
        end if
    end if
    return false
end function
