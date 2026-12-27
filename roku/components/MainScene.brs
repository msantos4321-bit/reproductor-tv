' CineCasa para Roku 2.0. Arranque; cada sección vive en su archivo (carpeta sec/).

sub init()
    m.T = tema()
    m.cloud = "https://wnwecaapchcfhcljsvli.supabase.co/rest/v1/rpc/"
    m.key = "sb_publishable_vnkSLd5EzN53_LBv76YxUA_QRo2u8ok"
    m.demo = "https://wnwecaapchcfhcljsvli.supabase.co/functions/v1/demo"
    m.reg = CreateObject("roRegistrySection", "cinecasa")
    m.tasks = {}
    m.reqN = 0

    ids = ["brand", "sub", "form", "formTitle", "formText", "formList", "formMsg", "home", "video", "qrBox", "qr", "qrCode", "qrTitle", "qrText", "qrUrl",
        "pairTimer", "pingTimer", "progTimer", "side", "pgHome", "pgCat", "pgSearch", "pgLive", "pgGuide", "pgSpace", "pgPeleas", "pgSettings", "pgDetail", "pgOver", "pgProfiles", "osd"]
    for each id in ids
        m[id] = m.top.findNode(id)
    end for
    m.sections = m.side
    m.pairTimer.observeField("fire", "onPairTick")
    m.pingTimer.observeField("fire", "onPingTick")
    m.progTimer.observeField("fire", "onProgTick")
    m.owner = false
    m.ownerAsked = false
    m.vsrv = invalid        ' servidor que puso el vendedor (url, name)
    m.vsrvAll = []
    m.vsrvAsked = false
    m.customSrv = false
    m.formItems = []
    m.profiles = []
    m.pairCode = ""
    m.hpCode = ""
    m.pairTok = ""
    m.pairOld = false
    m.httpsTried = false
    m.live = invalid
    m.helpFrom = ""
    m.blockedMode = ""
    m.mode = ""

    m.formList.observeField("itemSelected", "onFormSelect")
    spInit()
    navInit()
    libInit()
    playerInit()

    di = CreateObject("roDeviceInfo")
    m.deviceId = "roku-" + di.GetChannelClientId()
    m.deviceName = "Roku " + di.GetModelDisplayName()
    d = CreateObject("roEVPDigest")
    d.Setup("sha256")
    ba = CreateObject("roByteArray")
    ba.FromAsciiString("cinecasa:roku:" + di.GetChannelClientId())
    m.fp = d.Process(ba)

    m.server = rget("server")
    m.user = rget("user")
    m.pass = rget("pass")
    m.code = rget("code")
    start()
end sub
