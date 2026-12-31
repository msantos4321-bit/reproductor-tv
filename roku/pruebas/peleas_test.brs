' brs PeleasLib.brs SportsLib.brs peleas_test.brs  (lo corre peleas_test.py)
function lee(f as string) as object
    return ParseJson(ReadAsciiFile("pkg:/" + f + ".json"))
end function

sub main()
    ufc = lee("ufc") : pfl = lee("pfl") : bx = lee("box-temporada") : w = lee("box-wiki")
    nom = ["Daniel Dubois", "Joseph Parker", "Naoya Inoue", "Janibek Alimkhanuly", "Jaron Ennis", "Jacob Bank"]
    claves = w.Keys()
    claves.Sort()
    fichas = {}
    fichas.SetModeCaseSensitive()
    for i = 0 to claves.Count() - 1
        f = plBoxeador(w[claves[i]], nom[i])
        if f <> invalid then fichas[nom[i]] = f
    end for
    ev = []
    for each e in ufc
        ev.Push(plEvento(e, "UFC"))
    end for
    print "@@card@@"; FormatJson(ev[2])
    print "@@final@@"; FormatJson(ev[1])
    ev.Push(plEvento(pfl, "PFL"))
    cajas = []
    for each e in bx.events
        o = plBox(e, fichas)
        cajas.Push(o)
        ev.Push(o)
    end for
    print "@@box@@"; FormatJson(cajas)
    print "@@otro@@"; plBoxeador(w[claves[0]], "Joseph Parker") = invalid; " "; plBoxeador(w[claves[0]], "Dubois") = invalid; " "; plBoxeador({}, "Daniel Dubois") = invalid
    print "@@board@@"; FormatJson(plTablero(ev, spIso("2026-12-27T07:00:00Z")))
    print "@@pesos@@"; plPeso("Women's Strawweight"); "|"; plPeso("W Flyweight"); "|"; plPeso("Rara"); "|"; plPeso("")
    b2 = plBox({ "idEvent": "9", "strEvent": "Canelo vs. Crawford", "strTimestamp": "2027-01-02T03:00:00", "strTime": "03:00:00" }, {})
    print "@@box2@@"; b2.main.a.name; "|"; b2.main.b.name; "|"; b2.main.a.rec; "|"
    print "@@vacio@@"; plEvento({ "id": 1, "competitions": [] }, "UFC").sections.Count()
end sub
