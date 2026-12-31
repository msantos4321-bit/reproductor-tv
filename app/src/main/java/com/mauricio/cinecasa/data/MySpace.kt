package com.mauricio.cinecasa.data

import kotlin.random.Random

/** Un título guardado, ya con lo que se sabe de él (género, duración, si ya se vio). */
data class SpaceItem(
    val kind: String, // "movie" | "series"
    val id: Int,
    val title: String,
    val image: String,
    val added: Long,
    val genre: String = MySpace.OTHER,
    val rating: Float = 0f,
    val minutes: Int = 0, // 0 = no se sabe
    val year: Int = 0,
    val seen: Boolean = false,
    /** Todas las versiones guardadas del mismo título (LAT, SUB…): al quitarlo se quitan juntas. */
    val ids: List<Int> = listOf(id),
) {
    val key: String get() = "$kind:$id"
    internal val same: String get() = "$kind|${TextUtil.norm(TextUtil.cleanTitle(title)).ifBlank { key }}|$year"
}

/** Una fila de un bloque. Título vacío = el bloque no se partió (basta el encabezado del bloque). */
data class SpaceRow(val id: String, val title: String, val items: List<SpaceItem>)

data class SpaceLayout(
    val series: List<SpaceRow>,
    val movies: List<SpaceRow>,
    val seen: List<SpaceItem>,
    /** Películas que el filtro de tiempo dejó fuera porque no se sabe cuánto duran. */
    val unknownMinutes: Int = 0,
)

enum class SpaceSort(val label: String) { ADDED("Agregado"), NAME("Nombre"), RATING("Calificación") }

/** El acomodo de «Mi espacio». Funciones puras: se prueban sin aparato. */
object MySpace {
    const val OTHER = "Otros"
    /** Un bloque se parte por género solo desde este tamaño… */
    const val SPLIT_FROM = 8
    /** …y un género tiene fila propia desde este. */
    const val ROW_MIN = 3

    val genres = listOf(
        "Acción y aventura", "Comedia", "Drama", "Suspenso y crimen", "Terror", "Ciencia ficción y fantasía",
        "Romance", "Animación", "Familia", "Documental", "Música", OTHER,
    )

    // Palabras (sin acentos) con las que el proveedor o TMDB nombran cada género, mezcladas en español e inglés
    private val words = listOf(
        "Acción y aventura" to "action|accion|adventure|aventuras?|war|belic[ao]|guerra|western|artes marciales",
        "Comedia" to "comedy|comedia|comedias|comic[ao]",
        "Drama" to "drama|dramas|soap|telenovelas?|history|historia|biography|biografia",
        "Suspenso y crimen" to "thriller|suspenso|suspense|crime|crimen|mystery|misterio|polici[a-z]*",
        "Terror" to "horror|terror",
        "Ciencia ficción y fantasía" to "sci fi|science fiction|ciencia ficcion|fantasy|fantasia",
        "Romance" to "romance|romantic[ao]?|romanticas",
        "Animación" to "animation|animacion|animad[ao]s?|anime|cartoons?|caricaturas?|dibujos",
        "Familia" to "family|familia|familiar|kids|infantil(es)?|ninos",
        "Documental" to "documentary|documental(es)?|docu",
        "Música" to "music|musica|musical(es)?|conciertos?",
    ).map { it.first to Regex("\\b(${it.second})\\b") }

    private fun find(text: String): String? {
        val n = TextUtil.norm(text)
        if (n.isEmpty()) return null
        // «Comedia romántica»: manda la palabra que va primero
        return words.mapNotNull { (g, re) -> re.find(n)?.let { g to it.range.first } }.minByOrNull { it.second }?.first
    }

    /** El género principal en español: el primero que se reconozca; si no trae, se intenta con la categoría. */
    fun genre(raw: String, category: String = ""): String =
        raw.split(',', '/', '|', ';', '&').firstNotNullOfOrNull { find(it) } ?: find(category) ?: OTHER

    /** Junta las repetidas (mismo título guardado dos veces o en dos versiones): cada una aparece una sola vez. */
    fun unique(items: List<SpaceItem>): List<SpaceItem> =
        items.groupBy { it.same }.values.map { g ->
            val first = g.maxBy { it.added }
            first.copy(
                ids = g.flatMap { it.ids }.distinct(),
                seen = g.any { it.seen },
                genre = g.firstOrNull { it.genre != OTHER }?.genre ?: OTHER,
                minutes = if (first.minutes > 0) first.minutes else g.maxOf { it.minutes },
            )
        }

    fun sorted(items: List<SpaceItem>, sort: SpaceSort): List<SpaceItem> = when (sort) {
        SpaceSort.ADDED -> items.sortedByDescending { it.added }
        SpaceSort.NAME -> items.sortedBy { TextUtil.norm(it.title) }
        SpaceSort.RATING -> items.sortedByDescending { if (it.rating > 10) it.rating / 10 else it.rating }
    }

    /** Un bloque (series o películas): una sola fila con menos de 8; si no, filas por género y el resto junto. */
    fun block(items: List<SpaceItem>, kind: String, sort: SpaceSort = SpaceSort.ADDED): List<SpaceRow> {
        if (items.isEmpty()) return emptyList()
        val all = sorted(items, sort)
        if (all.size < SPLIT_FROM) return listOf(SpaceRow("$kind/todo", "", all))
        val big = all.groupBy { it.genre }.filter { it.key != OTHER && it.value.size >= ROW_MIN }.entries
            .sortedWith(compareByDescending<Map.Entry<String, List<SpaceItem>>> { it.value.size }.thenBy { genres.indexOf(it.key) })
        if (big.isEmpty()) return listOf(SpaceRow("$kind/todo", "", all))
        val inRows = big.map { it.key }.toSet()
        val rows = big.map { SpaceRow("$kind/${it.key}", it.key, it.value) }
        val rest = all.filter { it.genre !in inRows }
        return if (rest.isEmpty()) rows else rows + SpaceRow("$kind/mas", if (kind == "series") "Más series" else "Más películas", rest)
    }

    /** [maxMinutes] > 0: solo películas que duran eso o menos (las de duración desconocida se cuentan aparte). */
    fun arrange(items: List<SpaceItem>, sort: SpaceSort = SpaceSort.ADDED, maxMinutes: Int = 0): SpaceLayout {
        val all = unique(items)
        val pending = all.filter { !it.seen }
        var movies = pending.filter { it.kind == "movie" }
        var unknown = 0
        if (maxMinutes > 0) {
            unknown = movies.count { it.minutes <= 0 }
            movies = movies.filter { it.minutes in 1..maxMinutes }
        }
        return SpaceLayout(
            block(pending.filter { it.kind == "series" }, "series", sort),
            block(movies, "movie", sort),
            sorted(all.filter { it.seen }, SpaceSort.ADDED),
            unknown,
        )
    }

    /** «Elige por mí»: uno sin empezar que no se haya propuesto ya; cuando se acaban, se vuelve a empezar. */
    fun pick(items: List<SpaceItem>, started: Set<String>, shown: List<String>, random: Random = Random): SpaceItem? {
        val can = unique(items).filter { i -> !i.seen && i.ids.none { "${i.kind}:$it" in started } }
        val fresh = can.filter { it.key !in shown }
        val pool = fresh.ifEmpty { can.filter { it.key != shown.lastOrNull() }.ifEmpty { can } }
        return if (pool.isEmpty()) null else pool[random.nextInt(pool.size)]
    }

    /** ¿La serie cambió (episodios nuevos) después de lo último que viste? El proveedor manda segundos o milisegundos. */
    fun hasNews(lastModified: Long, lastSeen: Long): Boolean =
        lastSeen > 0 && lastModified > 0 && (if (lastModified < 10_000_000_000L) lastModified * 1000 else lastModified) > lastSeen
}
