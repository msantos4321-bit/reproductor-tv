' El proveedor manda los géneros en inglés, español o mezclados («Action & Adventure, Drama»).
' Se toma el PRIMERO que se reconoce (el principal) y se devuelve con un nombre en español.
function generoNorm(s as string) as string
    if s = "" then return "Otros"
    t = LCase(s)
    for each p in [["á", "a"], ["é", "e"], ["í", "i"], ["ó", "o"], ["ú", "u"], ["Á", "a"], ["É", "e"], ["Í", "i"], ["Ó", "o"], ["Ú", "u"]]
        t = t.Replace(p[0], p[1])
    end for
    reglas = [
        ["sci-?fi|science.?fiction|ciencia.?ficcion|fantas", "Ciencia ficción y fantasía"],
        ["action|accion|adventure|aventura|western|guerra|war", "Acción y aventura"],
        ["comed", "Comedia"],
        ["terror|horror", "Terror"],
        ["thriller|suspens|crim|mystery|misterio|policiac", "Suspenso y crimen"],
        ["animat|animac|anime|cartoon|caricatur", "Animación"],
        ["famil|kids|infantil|ninos", "Familia"],
        ["document|docu", "Documental"],
        ["music", "Música"],
        ["roman", "Romance"],
        ["drama|soap|telenovela|historia|history", "Drama"]
    ]
    for each parte in CreateObject("roRegex", "\s*[,/|;]\s*", "").Split(t)
        for each r in reglas
            if CreateObject("roRegex", r[0], "").IsMatch(parte) then return r[1]
        end for
    end for
    return "Otros"
end function
