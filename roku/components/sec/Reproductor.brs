' Reproductor con barra propia: pausa, saltos acumulados, audio y subtítulos,
' siguiente episodio y cambio de canal en vivo.

sub playerInit()
    m.video.observeField("state", "onVideoState")
    m.video.observeField("position", "onVideoPos")
    m.osdBuilt = false
    m.playFrom = invalid
    m.returnFocus = invalid
    m.seekTo = invalid
    m.nextOn = false
    m.nextCancel = false
    m.lastPlay = invalid
end sub

sub osdBuild()
    if m.osdBuilt then return
    m.osdBuilt = true
    T = m.T
    g = m.osd
    m.bar = g.createChild("Group")
    tRect(m.bar, 0, 760, 1920, 320, "0x000000B8")
    m.oTitle = tLabel(m.bar, 96, 800, 1400, 40, T.txt, "", true)
    m.oSub = tLabel(m.bar, 96, 856, 1400, 28, T.txt2, "")
    m.oState = tLabel(m.bar, 1500, 800, 324, 32, T.txt, "", true)
    m.oState.horizAlign = "right"
    m.oTrack = tRect(m.bar, 96, 924, 1728, 10, "0xFFFFFF55")
    m.oFill = tRect(m.bar, 96, 924, 0, 10, T.acento)
    m.oKnob = tPoster(m.bar, 82, 915, 28, 28, "pkg:/images/circ.png")
    m.oPos = tLabel(m.bar, 96, 948, 300, 28, T.txt, "")
    m.oDur = tLabel(m.bar, 1524, 948, 300, 28, T.txt, "")
    m.oDur.horizAlign = "right"
    m.oHint = tLabel(m.bar, 420, 950, 1080, 24, T.txt2, "")
    m.oHint.horizAlign = "center"
    m.ban = g.createChild("Group")
    tPanel(m.ban, 96, 820, 1100, 196, "0x2C2C2EF2")
    m.bNum = tLabel(m.ban, 120, 820, 160, 52, T.acento, "", true)
    m.bNum.height = 196 : m.bNum.vertAlign = "center" : m.bNum.horizAlign = "center"
    m.bName = tLabel(m.ban, 300, 838, 870, 40, T.txt, "", true)
    m.bNow = tLabel(m.ban, 300, 900, 870, 28, T.txt, "")
    m.bNext = tLabel(m.ban, 300, 946, 870, 24, T.txt2, "")
    m.nx = g.createChild("Group")
    tPanel(m.nx, 1180, 740, 644, 240, "0x2C2C2EF8")
    m.nxTitle = tLabel(m.nx, 1212, 764, 580, 32, T.txt, "", true)
    m.nxName = tLabel(m.nx, 1212, 816, 580, 28, T.txt2, "")
    tPanel(m.nx, 1212, 880, 300, 64, T.foco)
    tIcono(m.nx, 1232, 896, 32, "skip-forward", T.oscuro)
    l = tLabel(m.nx, 1276, 880, 220, 28, T.oscuro, "OK: ver ya", true)
    l.height = 64 : l.vertAlign = "center"
    l = tLabel(m.nx, 1532, 880, 270, 24, T.txt2, "Atrás: cancelar")
    l.height = 64 : l.vertAlign = "center"
    m.wait = g.createChild("Spinner")
    m.wait.translation = [920, 500]
    m.osdTimer = g.createChild("Timer")
    m.osdTimer.duration = 4
    m.osdTimer.observeField("fire", "onOsdHide")
    m.seekTimer = g.createChild("Timer")
    m.seekTimer.duration = 0.8
    m.seekTimer.observeField("fire", "onSeekApply")
    m.nextTimer = g.createChild("Timer")
    m.nextTimer.duration = 1
    m.nextTimer.repeat = true
    m.nextTimer.observeField("fire", "onNextTick")
end sub

' Guarda los canales de esa lista para cambiar con Arriba y Abajo mientras se ve
sub playLiveFrom(parent as object, idx as integer)
    list = []
    want = idx
    idx = 0
    for i = 0 to parent.getChildCount() - 1
        n = parent.getChild(i)
        if n.kind = "live" then
            if i = want then idx = list.Count()
            num = ""
            if n.hasField("num") then num = n.num
            list.Push({ title: n.title, xid: n.xid, num: num })
        end if
    end for
    if list.Count() = 0 then return
    m.live = { list: list, idx: idx, fmt: 0, tries: 0 }
    playLiveNow()
end sub

sub playLiveNow()
    ch = m.live.list[m.live.idx]
    exts = ["m3u8", "ts"]
    formats = ["hls", "ts"]
    k = m.live.fmt mod 2
    play(ch.title, "", streamUrl("live", ch.xid, exts[k]), formats[k], true, invalid, 0)
    if m.live.tries = 0 then
        spMiniFor(ch.title)
        showBanner()
        ' el programa del canal, si todavía no se sabe
        n = CreateObject("roSGNode", "ContentNode")
        c = n.createChild("ContentNode")
        c.addFields({ xid: ch.xid, now: "", sig: "", frac: -1.0, rev: 0 })
        epgNeed(n, 0, 0, false)
    end if
end sub

sub liveStep(d as integer)
    n = m.live.list.Count()
    m.live.idx = (m.live.idx + d + n) mod n
    m.live.tries = 0
    playLiveNow()
end sub

sub play(title as string, subtitle as string, url as string, format as string, live as boolean, meta as dynamic, startSec as integer)
    osdBuild()
    if not live then m.live = invalid
    c = CreateObject("roSGNode", "ContentNode")
    c.title = title
    c.url = url
    c.streamFormat = format
    c.live = live
    c.HttpHeaders = ["User-Agent: IPTVSmartersPro"]
    if startSec > 5 then c.PlayStart = startSec - 3
    if not m.video.visible then
        m.returnFocus = m.playFrom
        if m.returnFocus = invalid then m.returnFocus = focusedNode()
    end if
    m.playFrom = invalid
    m.playMeta = meta
    m.lastPlay = { title: title, subtitle: subtitle, url: url, format: format, live: live, meta: meta, start: startSec }
    m.seekTo = invalid
    m.seekTimer.control = "stop"
    nextHide()
    m.nextCancel = false
    m.oTitle.text = title
    m.oSub.text = subtitle
    m.video.content = c
    m.video.visible = true
    m.osd.visible = true
    m.bar.visible = false
    m.ban.visible = false
    m.wait.active = true
    m.video.control = "play"
    m.video.setFocus(true)
    if meta <> invalid then m.progTimer.control = "start"
    if not live then showBar()
end sub

sub showBar()
    if m.live <> invalid then
        showBanner()
        return
    end if
    paintBar()
    m.bar.visible = true
    m.osdTimer.control = "stop"
    m.osdTimer.control = "start"
end sub

sub paintBar()
    dur = m.video.duration
    ps = m.video.position
    if m.seekTo <> invalid then ps = m.seekTo
    if dur = invalid then dur = 0
    if ps = invalid then ps = 0
    f = 0.0
    if dur > 0 then f = ps / dur
    if f > 1 then f = 1
    m.oFill.width = 1728 * f
    m.oKnob.translation = [82 + 1728 * f, 915]
    m.oPos.text = reloj(ps)
    if dur > 0 then m.oDur.text = reloj(dur) else m.oDur.text = ""
    st = ""
    if m.video.state = "paused" then st = "En pausa"
    if m.seekTo <> invalid then
        d = Int(m.seekTo - m.video.position)
        if d >= 0 then st = "Adelantar " + reloj(d) else st = "Regresar " + reloj(-d)
    end if
    m.oState.text = st
    m.oHint.text = "OK: pausa   ·   Izquierda y derecha: saltar 10 segundos   ·   Abajo: audio y subtítulos"
end sub

sub showBanner()
    if m.live = invalid then return
    ch = m.live.list[m.live.idx]
    m.bNum.text = ch.num
    m.bName.text = ch.title
    x = epgNow(ch.xid)
    if x.cur <> invalid then
        m.bNow.text = x.cur.t + "   ·   " + spHHMM(x.cur.s) + " a " + spHHMM(x.cur.e)
    else
        m.bNow.text = "Arriba y Abajo cambian de canal"
    end if
    if x.sig <> invalid then m.bNext.text = "Sigue " + spHHMM(x.sig.s) + ": " + x.sig.t else m.bNext.text = ""
    m.ban.visible = true
    m.bar.visible = false
    m.osdTimer.control = "stop"
    m.osdTimer.control = "start"
end sub

sub onOsdHide()
    if m.video.state = "paused" or m.seekTo <> invalid then return
    m.bar.visible = false
    m.ban.visible = false
end sub

sub seekBy(secs as integer)
    dur = m.video.duration
    desde = m.seekTo
    if desde = invalid then desde = m.video.position
    if desde = invalid then desde = 0
    t = desde + secs
    if t < 0 then t = 0
    if dur <> invalid and dur > 0 and t > dur - 5 then t = dur - 5
    m.seekTo = t
    showBar()
    m.seekTimer.control = "stop"
    m.seekTimer.control = "start"
end sub

sub onSeekApply()
    if m.seekTo = invalid or not m.video.visible then return
    m.video.seek = m.seekTo
    m.seekTo = invalid
    showBar()
end sub

sub togglePause()
    if m.video.state = "paused" then
        m.video.control = "resume"
    else
        m.video.control = "pause"
    end if
    showBar()
end sub

sub onVideoPos()
    if not m.video.visible or m.live <> invalid then return
    if m.bar.visible then paintBar()
    mt = m.playMeta
    if mt = invalid or mt.kind <> "episode" or m.nextOn or m.nextCancel or rget("autoNext") = "0" then return
    dur = m.video.duration
    ps = m.video.position
    if dur = invalid or dur < 120 or ps = invalid then return
    if dur - ps <= 30 and dur - ps > 0 then nextShow()
end sub

sub nextShow()
    f = followingEpisode(Str(m.playMeta.id).Trim())
    if f = invalid then return
    m.nextOn = true
    m.nextN = 10
    t = Str2(f.ep.title)
    m.nxName.text = "T" + f.season + " E" + Str2(f.ep.episode_num) + " · " + t
    m.nxTitle.text = "Siguiente episodio en 10"
    m.bar.visible = false
    m.nx.visible = true
    m.nextTimer.control = "start"
end sub

sub nextHide()
    m.nextOn = false
    if m.osdBuilt then
        m.nx.visible = false
        m.nextTimer.control = "stop"
    end if
end sub

sub onNextTick()
    if not m.nextOn or m.video.state = "paused" then return
    m.nextN = m.nextN - 1
    m.nxTitle.text = "Siguiente episodio en " + Str(m.nextN).Trim()
    if m.nextN <= 0 then playNext()
end sub

sub playNext()
    mt = m.playMeta
    if mt = invalid then return
    f = followingEpisode(Str(mt.id).Trim())
    nextHide()
    if f = invalid then
        stopVideo()
        return
    end if
    ' el que se estaba viendo queda como visto
    if m.lib.progress["episode:" + Str(mt.id).Trim()] <> invalid then libPut("progress", "episode:" + Str(mt.id).Trim(), invalid, true)
    libPut("watched", Str(mt.id).Trim(), { w: true }, false)
    m.playMeta = invalid
    m.video.control = "stop"
    playEpisode(f.ep, f.season, 0)
end sub

sub onProgTick()
    saveProgress()
end sub

sub saveProgress()
    mt = m.playMeta
    if mt = invalid then return
    ps = m.video.position
    dur = m.video.duration
    if dur = invalid or dur <= 0 or ps = invalid then return
    key = mt.kind + ":" + Str(mt.id).Trim()
    finished = (ps >= dur * 0.92) or (dur - ps < 90 and dur > 600)
    if finished then
        if m.lib.progress[key] <> invalid then libPut("progress", key, invalid, true)
        if mt.kind = "episode" then libPut("watched", Str(mt.id).Trim(), { w: true }, false)
        if mt.kind = "movie" then setSeen("movie", Str(mt.id).Trim(), mt.t, mt.img, true)
    else if ps > 15 then
        if mt.kind = "episode" then
            old = []
            for each k in m.lib.progress
                p = m.lib.progress[k]
                if k <> key and p <> invalid and Str2(p.kind) = "episode" and Str2(p.sid) = Str(mt.sid).Trim() then old.Push(k)
            end for
            for each k in old
                libPut("progress", k, invalid, true)
            end for
        end if
        data = { kind: mt.kind, id: mt.id, sid: mt.sid, t: mt.t, st: mt.st, img: mt.img, pos: Int(ps * 1000), dur: Int(dur * 1000), up: nowMs(), s: mt.s, e: mt.e }
        libPut("progress", key, data, false)
    end if
end sub

sub stopVideo()
    spMiniStop()
    saveProgress()
    m.progTimer.control = "stop"
    m.playMeta = invalid
    m.video.control = "stop"
    m.video.visible = false
    sheetClose(false)
    if m.osdBuilt then
        m.osdTimer.control = "stop"
        m.seekTimer.control = "stop"
        m.seekTo = invalid
        nextHide()
        m.wait.active = false
        m.osd.visible = false
    end if
    detailRefresh()
    if m.mode = "home" and m.section = "inicio" then inicioRefresh()
    if m.mode = "home" and m.section = "espacio" then spaceBuild()
    if m.returnFocus <> invalid then
        m.returnFocus.setFocus(true)
    else if m.mode = "home" then
        focusContent()
    end if
end sub

sub onVideoState()
    s = m.video.state
    if not m.video.visible then return
    if s = "playing" then
        m.wait.active = false
        if m.live <> invalid then m.live.tries = 0
        if m.bar.visible then paintBar()
    else if s = "buffering" then
        m.wait.active = true
    else if s = "paused" then
        m.wait.active = false
    end if
    if s = "error" and m.live <> invalid and m.live.tries < 4 then
        ' en vivo: prueba el otro formato y reintenta antes de rendirse
        m.live.tries = m.live.tries + 1
        m.live.fmt = m.live.fmt + 1
        playLiveNow()
        return
    end if
    if s = "error" then
        last = m.lastPlay
        back = m.returnFocus
        stopVideo()
        m.errPlay = last
        m.errBack = back
        sheetOpen("error", "No se pudo reproducir", "El canal o el video no contestó. Puede ser el internet de la tele o tu proveedor.", ["Reintentar", "Cerrar"], invalid)
    else if s = "finished" then
        mt = m.playMeta
        if mt <> invalid and mt.kind = "episode" and not m.nextCancel and rget("autoNext") <> "0" then
            playNext()
        else
            stopVideo()
        end if
    end if
end sub

sub retryPlay()
    p = m.errPlay
    if p = invalid then return
    m.playFrom = m.errBack
    if p.live and m.live <> invalid then
        m.live.tries = 0
        playLiveNow()
    else
        play(p.title, p.subtitle, p.url, p.format, p.live, p.meta, p.start)
    end if
end sub

sub openTracks()
    opts = [] : data = []
    subs = m.video.availableSubtitleTracks
    if subs <> invalid and subs.Count() > 0 then
        opts.Push("Sin subtítulos") : data.Push({ k: "off", id: "" })
        for each s in subs
            nm = Str2(s.Description)
            if nm = "" then nm = idioma(Str2(s.Language))
            opts.Push("Subtítulos: " + nm) : data.Push({ k: "sub", id: Str2(s.TrackName) })
        end for
    end if
    aud = m.video.availableAudioTracks
    if aud <> invalid and aud.Count() > 1 then
        for each a in aud
            nm = Str2(a.Name)
            if nm = "" then nm = idioma(Str2(a.Language))
            opts.Push("Audio: " + nm) : data.Push({ k: "aud", id: Str2(a.Track) })
        end for
    end if
    if opts.Count() = 0 then
        showBar()
        m.oState.text = "Sin subtítulos ni otro audio"
        return
    end if
    sheetOpen("tracks", "Audio y subtítulos", "", opts, data)
end sub

function idioma(c as string) as string
    n = { "spa": "Español", "es": "Español", "eng": "Inglés", "en": "Inglés", "por": "Portugués", "pt": "Portugués", "fre": "Francés", "fra": "Francés", "fr": "Francés" }
    v = n[LCase(c)]
    if v = invalid then
        if c = "" then return "Otro"
        return UCase(c)
    end if
    return v
end function

sub playerTrack(i as integer, data as object)
    d = data[i]
    if d.k = "off" then
        m.video.globalCaptionMode = "Off"
    else if d.k = "sub" then
        m.video.globalCaptionMode = "On"
        m.video.subtitleTrack = d.id
    else
        m.video.audioTrack = d.id
    end if
end sub

function playerKey(key as string) as boolean
    if m.nextOn then
        if key = "OK" then
            playNext()
            return true
        else if key = "back" then
            m.nextCancel = true
            nextHide()
            return true
        end if
    end if
    if key = "back" then
        m.live = invalid
        stopVideo()
    else if key = "options" then
        spMiniShow()
    else if m.live <> invalid then
        if key = "up" or key = "channelup" then
            liveStep(1)
        else if key = "down" or key = "channeldown" then
            liveStep(-1)
        else if key = "OK" then
            showBanner()
        end if
    else if key = "OK" or key = "play" then
        togglePause()
    else if key = "left" or key = "rewind" or key = "replay" then
        seekBy(-10)
    else if key = "right" or key = "fastforward" then
        seekBy(10)
    else if key = "down" then
        openTracks()
    else if key = "up" then
        showBar()
    end if
    return true
end function
