' Películas y Series: categorías en chips, orden y rejilla de 6 carteles.

sub catBuild()
    if m.built.cat = true then return
    m.built.cat = true
    T = m.T
    g = m.pgCat
    m.catTitle = tLabel(g, 240, 54, 600, 40, T.txt, "", true)
    m.catTitle.height = 56 : m.catTitle.vertAlign = "center"
    m.ordLbl = tLabel(g, 1010, 54, 170, 24, T.txt2, "Ordenar por")
    m.ordLbl.height = 56 : m.ordLbl.vertAlign = "center" : m.ordLbl.horizAlign = "right"
    m.ordBar = g.createChild("ChipBar")
    m.ordBar.translation = [1196, 54]
    m.ordBar.maxW = 628
    m.ordBar.items = ["Recientes", "A–Z", "Calificación"]
    m.ordBar.observeField("chosen", "onCatOrder")
    m.catBar = g.createChild("ChipBar")
    m.catBar.translation = [240, 134]
    m.catBar.maxW = 1584
    m.catBar.observeField("chosen", "onCatChip")
    m.grid = g.createChild("MarkupGrid")
    m.grid.translation = [240, 224]
    m.grid.itemComponentName = "CardItem"
    m.grid.itemSize = [232, 388]
    m.grid.itemSpacing = [38, 18]
    m.grid.numColumns = 6
    m.grid.numRows = 2
    m.grid.drawFocusFeedback = false
    m.grid.vertFocusAnimationStyle = "floatingFocus"
    m.grid.observeField("itemSelected", "onGridSelect")
    m.grid.observeField("itemFocused", "onGridFocus")
    m.catCount = tLabel(g, 540, 68, 560, 24, m.T.txt2, "")
    m.catState = g.createChild("StateView")
    m.catState.translation = [582, 420]
    m.catState.observeField("action", "onCatRetry")
end sub

sub catOpen(kind as string)
    catBuild()
    m.catKind = kind
    m.pgCat.visible = true
    if kind = "movie" then m.catTitle.text = "Películas" else m.catTitle.text = "Series"
    st = m.catSt[kind]
    m.ordBar.selected = st.ord
    if st.cats = invalid then
        m.catBar.items = []
        m.grid.content = invalid
        catLoadCats()
    else
        catChips()
        catLoad()
    end if
end sub

sub catLoadCats()
    m.catState.state = { load: "Cargando categorías…" }
    a = "get_vod_categories"
    if m.catKind = "series" then a = "get_series_categories"
    req("cats:" + m.catKind, api(a), { parse: true })
end sub

sub onCats(kind as string, code as integer, data as object)
    st = m.catSt[kind]
    if type(data) <> "roArray" then
        if m.catKind = kind then
            m.catState.state = { title: "No se pudieron cargar las categorías", text: "Tu proveedor no contestó. Revisa el internet de la tele e inténtalo de nuevo.", button: "Reintentar" }
            if catWaiting() then m.catState.setFocus(true)
        end if
        return
    end if
    cats = [{ id: "", name: "Todo" }]
    for each it in data
        cats.Push({ id: Str2(it.category_id), name: Str2(it.category_name) })
    end for
    st.cats = cats
    if m.catKind = kind and m.pgCat.visible then
        catChips()
        catLoad()
    end if
end sub

' el foco está dentro de la sección (o esperando entrar)
function catWaiting() as boolean
    return m.pgCat.visible and m.mode = "home" and not m.side.isInFocusChain() and m.sheetNode = invalid
end function

sub catChips()
    st = m.catSt[m.catKind]
    names = []
    for each c in st.cats
        names.Push(c.name)
    end for
    m.catBar.selected = st.cat
    m.catBar.items = names
end sub

sub catLoad()
    st = m.catSt[m.catKind]
    if st.cats = invalid then return
    orden = ["added", "name", "rating"]
    if m.catKind = "series" then orden[0] = "last_modified"
    a = "get_vod_streams"
    if m.catKind = "series" then a = "get_series"
    cat = st.cats[st.cat].id
    key = cat + "|" + Str(st.ord).Trim()
    if st.node <> invalid and st.key = key then
        catShow()
        return
    end if
    st.key = key
    st.node = invalid
    m.grid.content = invalid
    m.catCount.text = ""
    st.more = false
    had = m.grid.isInFocusChain()
    if had then m.catBar.setFocus(true)
    m.catState.state = { load: "Cargando…" }
    u = api(a)
    if cat <> "" then u = u + "&category_id=" + cat
    req("items:" + m.catKind + "|" + key, u, { parse: true, sortKey: orden[st.ord], limit: 600, nodes: m.catKind })
end sub

sub onItems(rest as string, r as object)
    i = Instr(1, rest, "|")
    kind = Left(rest, i - 1)
    key = Mid(rest, i + 1)
    st = m.catSt[kind]
    if st.key <> key then return
    if r.ok <> true then
        st.key = ""
        if m.catKind = kind and m.pgCat.visible then
            m.catState.state = { title: "No se pudo cargar", text: "Tu proveedor no contestó. Revisa el internet de la tele e inténtalo de nuevo.", button: "Reintentar" }
            if catWaiting() then m.catState.setFocus(true)
        end if
        return
    end if
    st.node = r.node
    st.total = r.total
    st.more = false
    if m.catKind = kind and m.pgCat.visible then catShow()
end sub

sub catShow()
    st = m.catSt[m.catKind]
    m.grid.content = st.node
    catCounter()
    if st.node.getChildCount() = 0 then
        t = "películas"
        if m.catKind = "series" then t = "series"
        m.catState.state = { icon: "film", title: "No hay " + t + " aquí", text: "Elige otra categoría arriba." }
    else
        m.catState.state = {}
    end if
end sub

' 600 a la vez; al acercarse al final llegan los siguientes, hasta el último
sub catCounter()
    st = m.catSt[m.catKind]
    m.catCount.text = ""
    if st.node = invalid or st.total = invalid then return
    n = st.node.getChildCount()
    if st.total > n then m.catCount.text = miles(n) + " de " + miles(st.total) + "  ·  baja para ver más"
    if st.total <= n and st.total > 600 then m.catCount.text = miles(st.total) + " títulos"
end sub

function miles(n as integer) as string
    s = Str(n).Trim()
    if Len(s) > 3 then s = Left(s, Len(s) - 3) + "," + Right(s, 3)
    return s
end function

sub onGridFocus()
    st = m.catSt[m.catKind]
    if st.node = invalid or st.total = invalid or st.more = true or st.cats = invalid then return
    n = st.node.getChildCount()
    if n >= st.total or m.grid.itemFocused < n - 18 then return
    st.more = true
    orden = ["added", "name", "rating"]
    a = "get_vod_streams"
    if m.catKind = "series" then
        orden[0] = "last_modified"
        a = "get_series"
    end if
    u = api(a)
    cat = st.cats[st.cat].id
    if cat <> "" then u = u + "&category_id=" + cat
    req("mas:" + m.catKind + "|" + st.key, u, { parse: true, sortKey: orden[st.ord], offset: n, limit: 600, nodes: m.catKind })
end sub

sub onMoreItems(rest as string, r as object)
    i = Instr(1, rest, "|")
    kind = Left(rest, i - 1)
    st = m.catSt[kind]
    if st.key <> Mid(rest, i + 1) or st.node = invalid then return
    st.more = false
    if r.ok <> true or r.node.getChildCount() = 0 then return
    st.node.appendChildren(r.node.getChildren(-1, 0))
    st.total = r.total
    if m.catKind = kind then catCounter()
end sub

sub onCatRetry()
    m.catBar.setFocus(true)
    if m.catSt[m.catKind].cats = invalid then catLoadCats() else catLoad()
end sub

sub onCatChip()
    st = m.catSt[m.catKind]
    st.cat = m.catBar.chosen
    m.catBar.selected = st.cat
    catLoad()
end sub

sub onCatOrder()
    st = m.catSt[m.catKind]
    st.ord = m.ordBar.chosen
    m.ordBar.selected = st.ord
    catLoad()
end sub

sub catFocus()
    if m.grid.content <> invalid and m.grid.content.getChildCount() > 0 then
        m.grid.setFocus(true)
    else if m.catState.hasButton then
        m.catState.setFocus(true)
    else
        m.catBar.setFocus(true)
    end if
end sub

sub onGridSelect()
    it = m.grid.content.getChild(m.grid.itemSelected)
    if it <> invalid then openDetail(it, m.grid, false)
end sub

function catKey(key as string) as boolean
    has = (m.grid.content <> invalid and m.grid.content.getChildCount() > 0)
    if m.grid.isInFocusChain() then
        if key = "up" or key = "back" then
            m.catBar.setFocus(true)
            return true
        end if
    else if m.catBar.isInFocusChain() then
        if key = "down" then
            if has then
                m.grid.setFocus(true)
            else if m.catState.hasButton then
                m.catState.setFocus(true)
            end if
            return true
        else if key = "up" then
            m.ordBar.setFocus(true)
            return true
        end if
    else if m.ordBar.isInFocusChain() then
        if key = "down" or key = "back" then
            m.catBar.setFocus(true)
            return true
        else if key = "up" then
            return true
        end if
    else if m.catState.isInFocusChain() then
        if key = "up" then
            m.catBar.setFocus(true)
            return true
        end if
    end if
    return false
end function
